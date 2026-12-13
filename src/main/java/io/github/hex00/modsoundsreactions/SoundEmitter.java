package io.github.hex00.modsoundsreactions;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
    private static final long PRIORITY_WINDOW_TICKS = 40L;
    private static final double LOUD_THRESHOLD = 17.0;
    private static final double LOUD_JUMP_DELTA = 5.0;
    private static final double ALERT_SCAN_RADIUS = 24.0;
    private static final double NEUTRAL_GLANCE_MAX_DIST = 12.0;

    private record CooldownEntry(long timestamp, double strength, boolean isStep) {}

    private static final long NEUTRAL_GLANCE_COOLDOWN_TICKS = 140L; // 7 секунд между взглядами
    private static final Map<UUID, Long> NEUTRAL_COOLDOWN_CACHE = new HashMap<>();
    private static final Map<UUID, CooldownEntry> COOLDOWN_CACHE = new HashMap<>();
    private static final Map<BlockPos, Long> WORLD_POS_COOLDOWN = new HashMap<>();
    private static final Map<UUID, Integer> LAST_SENT_ALERT = new HashMap<>();
    private static long lastCleanupTick = 0L;

    private SoundEmitter() {
    }

    public static void emitSound(ServerLevel level, Vec3 soundPos, double rawStrength) {
        emitSound(level, soundPos, rawStrength, null, false, false);
    }

    public static void emitSound(ServerLevel level, Vec3 soundPos, double rawStrength, ServerPlayer sourcePlayer) {
        emitSound(level, soundPos, rawStrength, sourcePlayer, false, false);
    }

    public static void emitSound(ServerLevel level, Vec3 soundPos, double rawStrength, ServerPlayer sourcePlayer, boolean isStep) {
        emitSound(level, soundPos, rawStrength, sourcePlayer, isStep, false);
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
        emitSound(level, Vec3.atCenterOf(pos), rawStrength, null, false, false);
    }

    public static void emitSound(
            ServerLevel level,
            Vec3 soundPos,
            double rawStrength,
            ServerPlayer sourcePlayer,
            boolean isStep,
            boolean ignoreWeather
    ) {
        if (level == null || soundPos == null || rawStrength <= 0.0) {
            return;
        }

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

        for (Monster monster : monsters) {
            // 1. Мобы, уже ведущие бой, не отвлекаются на звуки
            if (monster.getTarget() != null) {
                continue;
            }

            Vec3 eyePos = monster.getEyePosition();
            double dist = soundPos.distanceTo(eyePos);
            if (dist > effectiveStrength) {
                continue;
            }

            // 2. Приоритет цели: не перебиваем свежий более громкий звук
            SoundAlert existingAlert = monster.getAttached(MobSoundsReaction.SOUND_TARGET);
            if (existingAlert != null
                    && existingAlert.strength() > effectiveStrength
                    && (gameTime - existingAlert.timestamp()) < PRIORITY_WINDOW_TICKS) {
                continue;
            }

            // 3. Трассировка луча через стены
            double rFinal = traceSoundThroughWalls(level, soundPos, eyePos, effectiveStrength);
            if (rFinal <= 0.0 || dist > rFinal) {
                SoundDebug.logWallBlocked(level, sourcePlayer, monster, effectiveStrength, rFinal, dist);
                continue;
            }

            // 4. Анти-спам кулдаун
            UUID monsterId = monster.getUUID();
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
            COOLDOWN_CACHE.put(monsterId, new CooldownEntry(gameTime, effectiveStrength, isStep));

            // 5. Эффект «показалось» на дальней границе слышимости
            double nearZone = rFinal * 0.6;
            double chance = 1.0;
            if (cfg.enableHearChance && dist > nearZone) {
                double falloffRange = rFinal * 0.4;
                double t = falloffRange > 1e-6 ? Math.clamp((dist - nearZone) / falloffRange, 0.0, 1.0) : 1.0;
                chance = 1.0 - t * 0.75;
            }

            boolean heard = chance >= 1.0 || level.getRandom().nextDouble() <= chance;
            boolean borderline = dist >= rFinal * 0.75;
            SoundDebug.logSoundCheck(level, sourcePlayer, monster, effectiveStrength, rFinal, dist, chance, heard, borderline);
            if (!heard) {
                continue;
            }

            // 6. Нейтральные мобы (эндермены, зомби-пиглины, дневные пауки и т.д.)
            // не копят confidence, не включают тревогу HUD и только спокойно оборачиваются на близкий звук
            // 6. Нейтральные мобы (эндермены, зомби-пиглины, дневные пауки и т.д.)
            // не копят confidence, не включают тревогу HUD и лишь изредка (раз в 7 сек) поворачивают голову на громкий близкий звук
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
                            new SoundAlert(alertPos, Math.min(effectiveStrength, 8.0), gameTime, true)
                    );
                }
                continue;
            }

            // 7. Враждебные (или уже заагренные) мобы: цель, статус для HUD и уверенность
            monster.setAttached(
                    MobSoundsReaction.SOUND_TARGET,
                    new SoundAlert(alertPos, effectiveStrength, gameTime, borderline)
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
                memory = new MobMemory(confidenceGain, alertPos, effectiveStrength >= 17.0 ? 180 : 0, gameTime);
                monster.setAttached(MobSoundsReaction.MOB_MEMORY, memory);
            } else {
                memory.addSoundConfidence(confidenceGain, alertPos, gameTime, effectiveStrength >= 17.0);
            }
        }

        // 8. Отправляем пакет шума и актуального статуса мобов игроку
        if (sourcePlayer != null) {
            int maxAlert = computeMaxMobAlertState(level, sourcePlayer);
            LAST_SENT_ALERT.put(sourcePlayer.getUUID(), maxAlert);
            ServerPlayNetworking.send(
                    sourcePlayer,
                    new NoiseHudPayload((float) effectiveStrength, muffledByRain, maxAlert)
            );
        }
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
            ServerPlayNetworking.send(player, new NoiseHudPayload(0.0F, false, alertState));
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
            remainingStrength -= SoundRules.getWallAbsorption(state);
            if (remainingStrength <= 0.0) {
                return 0.0;
            }
        }

        return remainingStrength;
    }

    private static void cleanupCooldownCaches(long gameTime) {
        if (COOLDOWN_CACHE.size() < 64 && WORLD_POS_COOLDOWN.size() < 64 && (gameTime - lastCleanupTick) < 100L) {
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