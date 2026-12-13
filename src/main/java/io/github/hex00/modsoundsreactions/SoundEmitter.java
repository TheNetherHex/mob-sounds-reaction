package io.github.hex00.modsoundsreactions;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class SoundEmitter {

    private static final double RAY_STEP = 0.5;
    private static final long STEP_COOLDOWN_TICKS = 30L;
    private static final long ACTION_COOLDOWN_TICKS = 5L;
    private static final long WORLD_POS_COOLDOWN_TICKS = 15L;
    private static final long NEUTRAL_GLANCE_COOLDOWN_TICKS = 140L;
    private static final long PRIORITY_WINDOW_TICKS = 40L;
    private static final double LOUD_THRESHOLD = 17.0;
    private static final double LOUD_JUMP_DELTA = 5.0;
    private static final double ALERT_SCAN_RADIUS = 24.0;
    private static final double NEUTRAL_GLANCE_MAX_DIST = 12.0;

    private static final double HAZARD_FLEE_MAX_DIST = 10.0;
    private static final double HAZARD_FLEE_MAX_WALL_LOSS = 10.0;
    private static final int SHORE_SEARCH_RADIUS = 9; // в пределах < 10 блоков от звука в воде

    private record CooldownEntry(long timestamp, double strength, boolean isStep) {}

    private static final Map<UUID, CooldownEntry> COOLDOWN_CACHE = new HashMap<>();
    private static final Map<BlockPos, Long> WORLD_POS_COOLDOWN = new HashMap<>();
    private static final Map<UUID, Long> NEUTRAL_COOLDOWN_CACHE = new HashMap<>();
    private static final Map<UUID, Integer> LAST_SENT_ALERT = new HashMap<>();
    private static long lastCleanupTick = 0L;

    private SoundEmitter() {
    }

    public static void emitSound(ServerLevel level, Vec3 soundPos, double rawStrength) {
        emitSound(level, soundPos, rawStrength, null, false, false, false);
    }

    public static void emitSound(ServerLevel level, Vec3 soundPos, double rawStrength, ServerPlayer sourcePlayer) {
        emitSound(level, soundPos, rawStrength, sourcePlayer, false, false, false);
    }

    public static void emitSound(ServerLevel level, Vec3 soundPos, double rawStrength, ServerPlayer sourcePlayer, boolean isStep) {
        emitSound(level, soundPos, rawStrength, sourcePlayer, isStep, false, false);
    }

    public static void emitSound(
            ServerLevel level,
            Vec3 soundPos,
            double rawStrength,
            ServerPlayer sourcePlayer,
            boolean isStep,
            boolean ignoreWeather
    ) {
        emitSound(level, soundPos, rawStrength, sourcePlayer, isStep, ignoreWeather, false);
    }

    public static void emitWorldSound(ServerLevel level, BlockPos pos, double rawStrength) {
        if (level == null || pos == null || rawStrength <= 0.0) {
            return;
        }
        long gameTime = level.getGameTime();
        Long lastEmit = WORLD_POS_COOLDOWN.get(pos);
        if (lastEmit != null && (gameTime - lastEmit) >= 0L && (gameTime - lastEmit) < WORLD_POS_COOLDOWN_TICKS) {
            return;
        }
        WORLD_POS_COOLDOWN.put(pos.immutable(), gameTime);
        emitSound(level, Vec3.atCenterOf(pos), rawStrength, null, false, false, false);
    }

    public static void emitVoiceSound(
            ServerLevel level,
            Vec3 soundPos,
            double rawStrength,
            ServerPlayer sourcePlayer,
            boolean isWhispering
    ) {
        emitSound(level, soundPos, rawStrength, sourcePlayer, false, false, false, true, isWhispering);
    }

    public static void emitSound(
            ServerLevel level,
            Vec3 soundPos,
            double rawStrength,
            ServerPlayer sourcePlayer,
            boolean isStep,
            boolean ignoreWeather,
            boolean isHazard
    ) {
        emitSound(level, soundPos, rawStrength, sourcePlayer, isStep, ignoreWeather, isHazard, false, false);
    }

    public static void emitSound(
            ServerLevel level,
            Vec3 soundPos,
            double rawStrength,
            ServerPlayer sourcePlayer,
            boolean isStep,
            boolean ignoreWeather,
            boolean isHazard,
            boolean isVoice,
            boolean isWhispering
    ) {

        ModConfig cfg = ModConfig.get();
        double effectiveStrength = rawStrength * cfg.globalNoiseMultiplier;
        boolean muffledByRain = false;

        if (!ignoreWeather && cfg.enableWeatherDamping) {
            BlockPos weatherPos = BlockPos.containing(soundPos);
            if (level.isRainingAt(weatherPos)) {
                muffledByRain = true;
                effectiveStrength -= level.isThundering() ? 6.0 : 3.0;
            } else if (level.isRaining() && level.canSeeSky(weatherPos)) {
                effectiveStrength -= 1.0;
            }
        }

        if (effectiveStrength <= 0.0) {
            return;
        }

        long gameTime = level.getGameTime();
        cleanupCooldownCaches(gameTime);

        AABB searchBox = new AABB(soundPos, soundPos).inflate(effectiveStrength);
        List<Monster> monsters = level.getEntitiesOfClass(Monster.class, searchBox);
        BlockPos alertPos = BlockPos.containing(soundPos);

        boolean soundInWater = level.getFluidState(alertPos).is(FluidTags.WATER)
                || (level.getBlockState(alertPos).isAir() && level.getFluidState(alertPos.below()).is(FluidTags.WATER));

        for (Monster monster : monsters) {
            if (monster.getTarget() != null) {
                continue;
            }

            Vec3 eyePos = monster.getEyePosition();
            double dist = soundPos.distanceTo(eyePos);
            if (dist > effectiveStrength) {
                continue;
            }

            double rFinal = traceSoundThroughWalls(level, soundPos, eyePos, effectiveStrength);
            if (rFinal <= 0.0 || dist > rFinal) {
                SoundDebug.logWallBlocked(level, sourcePlayer, monster, effectiveStrength, rFinal, dist);
                continue;
            }

            double wallLoss = effectiveStrength - rFinal;
            boolean triggerFlee = isHazard
                    && dist <= HAZARD_FLEE_MAX_DIST
                    && wallLoss < HAZARD_FLEE_MAX_WALL_LOSS;

            UUID monsterId = monster.getUUID();

            if (!triggerFlee) {
                SoundAlert existingAlert = monster.getAttached(MobSoundsReaction.SOUND_TARGET);
                if (existingAlert != null
                        && (existingAlert.hazard() || existingAlert.strength() > effectiveStrength)
                        && (gameTime - existingAlert.timestamp()) < PRIORITY_WINDOW_TICKS) {
                    continue;
                }

                CooldownEntry lastCheck = COOLDOWN_CACHE.get(monsterId);
                if (lastCheck != null) {
                    long elapsed = gameTime - lastCheck.timestamp();
                    long cooldownWindow = isStep ? STEP_COOLDOWN_TICKS : ACTION_COOLDOWN_TICKS;
                    boolean bypassByAction = lastCheck.isStep() && !isStep;
                    boolean sameTickUpgrade = elapsed >= 0L && elapsed <= 1L && effectiveStrength > lastCheck.strength();

                    if (!bypassByAction && !sameTickUpgrade && elapsed >= 0L && elapsed < cooldownWindow) {
                        boolean noticeablyLouder = (effectiveStrength >= lastCheck.strength() + LOUD_JUMP_DELTA)
                                || (effectiveStrength >= LOUD_THRESHOLD && lastCheck.strength() < LOUD_THRESHOLD);
                        if (!noticeablyLouder) {
                            continue;
                        }
                    }
                }
            }
            COOLDOWN_CACHE.put(monsterId, new CooldownEntry(gameTime, effectiveStrength, isStep));

            double nearZone = rFinal * 0.6;
            double chance = 1.0;
            if (!triggerFlee && cfg.enableHearChance && dist > nearZone) {
                double falloffRange = rFinal * 0.4;
                double t = falloffRange > 1e-6 ? Math.clamp((dist - nearZone) / falloffRange, 0.0, 1.0) : 1.0;
                chance = 1.0 - t * 0.75;
            }

            boolean heard = triggerFlee || chance >= 1.0 || level.getRandom().nextDouble() <= chance;
            boolean borderline = !triggerFlee && dist >= rFinal * 0.75;
            SoundDebug.logSoundCheck(level, sourcePlayer, monster, effectiveStrength, rFinal, dist, chance, heard, borderline, triggerFlee);
            if (!heard) {
                continue;
            }

            if (triggerFlee) {
                monster.setAttached(
                        MobSoundsReaction.SOUND_TARGET,
                        new SoundAlert(alertPos, alertPos, effectiveStrength, gameTime, false, true)
                );
                monster.setAttached(MobSoundsReaction.MOB_ALERT_STATE, 2);
                continue;
            }

            if (SoundRules.isCurrentlyNeutral(monster)) {
                Long lastNeutral = NEUTRAL_COOLDOWN_CACHE.get(monsterId);
                boolean onNeutralCooldown = lastNeutral != null
                        && (gameTime - lastNeutral) >= 0L
                        && (gameTime - lastNeutral) < NEUTRAL_GLANCE_COOLDOWN_TICKS;

                if (!onNeutralCooldown
                        && effectiveStrength >= 8.0
                        && dist <= NEUTRAL_GLANCE_MAX_DIST
                        && monster.getAttached(MobSoundsReaction.SOUND_TARGET) == null) {
                    NEUTRAL_COOLDOWN_CACHE.put(monsterId, gameTime);
                    monster.setAttached(
                            MobSoundsReaction.SOUND_TARGET,
                            new SoundAlert(alertPos, alertPos, Math.min(effectiveStrength, 8.0), gameTime, true, false)
                    );
                }
                continue;
            }

            // Для сухопутных мобов при звуке в воде ищем точку берега, но сохраняем actualSoundPos в воде для взгляда
            BlockPos destPos = alertPos;
            if (soundInWater && !SoundRules.isAquaticMonster(monster)) {
                BlockPos shore = findNearestShorePos(level, alertPos, monster.position());
                if (shore != null) {
                    destPos = shore;
                }
            }

            monster.setAttached(
                    MobSoundsReaction.SOUND_TARGET,
                    new SoundAlert(destPos, alertPos, effectiveStrength, gameTime, borderline, false)
            );
            int immediateState = effectiveStrength >= LOUD_THRESHOLD ? 2 : 1;
            Integer oldState = monster.getAttached(MobSoundsReaction.MOB_ALERT_STATE);
            if (oldState == null || immediateState > oldState) {
                monster.setAttached(MobSoundsReaction.MOB_ALERT_STATE, immediateState);
            }

            float confidenceGain;
            if (effectiveStrength <= 8.0) {
                confidenceGain = 25.0F + level.getRandom().nextFloat() * 10.0F;
            } else if (effectiveStrength < 17.0) {
                confidenceGain = 45.0F + level.getRandom().nextFloat() * 10.0F;
            } else {
                confidenceGain = effectiveStrength >= 22.0
                        ? 80.0F + level.getRandom().nextFloat() * 5.0F
                        : 70.0F + level.getRandom().nextFloat() * 14.0F;
            }

            MobMemory memory = monster.getAttached(MobSoundsReaction.MOB_MEMORY);
            if (memory == null) {
                memory = new MobMemory(confidenceGain, destPos, effectiveStrength >= 17.0 ? 180 : 0, gameTime);
                monster.setAttached(MobSoundsReaction.MOB_MEMORY, memory);
            } else {
                memory.addSoundConfidence(confidenceGain, destPos, gameTime, effectiveStrength >= 17.0);
            }
        }

        if (sourcePlayer != null) {
            int maxAlert = computeMaxMobAlertState(level, sourcePlayer);
            LAST_SENT_ALERT.put(sourcePlayer.getUUID(), maxAlert);
            float worldVal = isVoice ? -1.0F : (float) effectiveStrength;
            float voiceVal = isVoice ? (float) effectiveStrength : -1.0F;
            ServerPlayNetworking.send(
                    sourcePlayer,
                    new NoiseHudPayload(worldVal, voiceVal, isVoice && isWhispering, !isVoice && muffledByRain, maxAlert)
            );
        }
    }

    /**
     * Ищет ближайший сухой твёрдый блок берега в радиусе от точки шума на воде (предпочитая сторону моба).
     */
    public static BlockPos findNearestShorePos(ServerLevel level, BlockPos waterPos, Vec3 mobPos) {
        Vec3 waterCenter = Vec3.atCenterOf(waterPos);
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;

        for (int dx = -SHORE_SEARCH_RADIUS; dx <= SHORE_SEARCH_RADIUS; dx++) {
            for (int dz = -SHORE_SEARCH_RADIUS; dz <= SHORE_SEARCH_RADIUS; dz++) {
                if (dx * dx + dz * dz > SHORE_SEARCH_RADIUS * SHORE_SEARCH_RADIUS) {
                    continue;
                }
                int x = waterPos.getX() + dx;
                int z = waterPos.getZ() + dz;
                if (!level.hasChunk(x >> 4, z >> 4)) {
                    continue;
                }

                for (int dy = -2; dy <= 3; dy++) {
                    int y = waterPos.getY() + dy;
                    BlockPos candidate = new BlockPos(x, y, z);
                    if (isValidDryShore(level, candidate)) {
                        Vec3 cPos = Vec3.atBottomCenterOf(candidate);
                        double score = cPos.distanceTo(waterCenter) + cPos.distanceTo(mobPos) * 0.45;
                        if (score < bestScore) {
                            bestScore = score;
                            best = candidate;
                        }
                    }
                }
            }
        }
        return best;
    }

    private static boolean isValidDryShore(ServerLevel level, BlockPos pos) {
        BlockPos below = pos.below();
        BlockPos above = pos.above();

        BlockState ground = level.getBlockState(below);
        if (ground.isAir()
                || level.getFluidState(below).is(FluidTags.WATER)
                || ground.getCollisionShape(level, below).isEmpty()) {
            return false;
        }

        if (!level.getFluidState(pos).isEmpty() || !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
            return false;
        }

        return level.getFluidState(above).isEmpty()
                && level.getBlockState(above).getCollisionShape(level, above).isEmpty();
    }

    public static int computeMaxMobAlertState(ServerLevel level, ServerPlayer player) {
        if (level == null || player == null || player.isSpectator()) {
            return 0;
        }

        AABB box = player.getBoundingBox().inflate(ALERT_SCAN_RADIUS);
        List<Monster> nearby = level.getEntitiesOfClass(Monster.class, box);
        int maxState = 0;

        for (Monster monster : nearby) {
            if (monster.distanceToSqr(player) > ALERT_SCAN_RADIUS * ALERT_SCAN_RADIUS) {
                continue;
            }
            if (monster.getTarget() == player) {
                return 3;
            }
            Integer state = monster.getAttached(MobSoundsReaction.MOB_ALERT_STATE);
            if (state != null && state > maxState) {
                maxState = state;
            }
        }

        return maxState;
    }

    public static void syncAlertStateIfNeeded(ServerPlayer player, int alertState) {
        UUID id = player.getUUID();
        Integer prev = LAST_SENT_ALERT.get(id);
        if (prev == null || prev != alertState || alertState > 0) {
            LAST_SENT_ALERT.put(id, alertState);
            ServerPlayNetworking.send(player, new NoiseHudPayload(-1.0F, -1.0F, false, false, alertState));
        }
    }

    public static void onPlayerDisconnect(UUID playerId) {
        LAST_SENT_ALERT.remove(playerId);
    }

    private static double traceSoundThroughWalls(ServerLevel level, Vec3 start, Vec3 end, double rawStrength) {
        Vec3 delta = end.subtract(start);
        double dist = delta.length();
        if (dist < 1e-6) {
            return rawStrength;
        }

        Vec3 dir = delta.scale(1.0 / dist);
        BlockPos startBlock = BlockPos.containing(start);
        BlockPos prevBlock = startBlock;
        double remainingStrength = rawStrength;

        for (double t = RAY_STEP; t < dist; t += RAY_STEP) {
            Vec3 samplePos = start.add(dir.scale(t));
            BlockPos currentBlock = BlockPos.containing(samplePos);

            if (currentBlock.equals(startBlock) || currentBlock.equals(prevBlock)) {
                continue;
            }
            prevBlock = currentBlock;

            if (!level.hasChunk(currentBlock.getX() >> 4, currentBlock.getZ() >> 4)) {
                return 0.0;
            }

            BlockState state = level.getBlockState(currentBlock);
            remainingStrength -= SoundRules.getWallAbsorption(state) * ModConfig.get().wallAbsorptionMultiplier;
            if (remainingStrength <= 0.0) {
                return 0.0;
            }
        }

        return remainingStrength;
    }

    private static void cleanupCooldownCaches(long gameTime) {
        if (COOLDOWN_CACHE.size() < 64
                && WORLD_POS_COOLDOWN.size() < 64
                && NEUTRAL_COOLDOWN_CACHE.size() < 64
                && (gameTime - lastCleanupTick) < 100L) {
            return;
        }
        lastCleanupTick = gameTime;
        COOLDOWN_CACHE.entrySet().removeIf(entry -> {
            long age = gameTime - entry.getValue().timestamp();
            return age < 0L || age >= STEP_COOLDOWN_TICKS;
        });
        WORLD_POS_COOLDOWN.entrySet().removeIf(entry -> {
            long age = gameTime - entry.getValue();
            return age < 0L || age >= WORLD_POS_COOLDOWN_TICKS;
        });
        NEUTRAL_COOLDOWN_CACHE.entrySet().removeIf(entry -> {
            long age = gameTime - entry.getValue();
            return age < 0L || age >= NEUTRAL_GLANCE_COOLDOWN_TICKS;
        });
    }
}