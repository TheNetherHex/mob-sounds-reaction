package io.github.hex00.modsoundsreactions;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.VibrationParticleOption;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.gameevent.EntityPositionSource;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.LivingEntity;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class SoundDebug {

    private static final long WALL_LOG_COOLDOWN_TICKS = 20L;
    private static final Map<UUID, Long> WALL_LOG_THROTTLE = new HashMap<>();
    private static final Set<UUID> DEBUG_ENABLED_PLAYERS = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Long> VOICE_LOG_THROTTLE = new HashMap<>();

    private SoundDebug() {
    }

    public static void setPlayerDebug(UUID playerId, boolean enabled) {
        if (playerId == null) {
            return;
        }
        if (enabled) {
            DEBUG_ENABLED_PLAYERS.add(playerId);
        } else {
            DEBUG_ENABLED_PLAYERS.remove(playerId);
        }
    }

    public static void logVoice(ServerPlayer player, double db, double strength, boolean whispering) {
        if (!isDebugFor(player)) {
            return;
        }
        long gameTime = player.level().getGameTime();
        Long last = VOICE_LOG_THROTTLE.get(player.getUUID());
        if (last != null && (gameTime - last) < 20L) {
            return;
        }
        VOICE_LOG_THROTTLE.put(player.getUUID(), gameTime);

        String key = whispering
                ? "message.mob-sounds-reaction.debug.voice_whisper"
                : "message.mob-sounds-reaction.debug.voice";

        player.sendSystemMessage(
                Component.translatable(
                        key,
                        String.format(Locale.ROOT, "%.1f", db),
                        String.format(Locale.ROOT, "%.1f", strength)
                ).withStyle(ChatFormatting.AQUA)
        );
    }

    public static boolean togglePlayerDebug(UUID playerId) {
        if (playerId == null) {
            return false;
        }
        boolean next = !DEBUG_ENABLED_PLAYERS.contains(playerId);
        setPlayerDebug(playerId, next);
        return next;
    }

    public static void removePlayer(UUID playerId) {
        if (playerId != null) {
            DEBUG_ENABLED_PLAYERS.remove(playerId);
        }
    }

    public static boolean isDebugFor(ServerPlayer player) {
        return player != null && DEBUG_ENABLED_PLAYERS.contains(player.getUUID());
    }

    public static boolean isDebug() {
        return !DEBUG_ENABLED_PLAYERS.isEmpty();
    }

    public static void registerCommand() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(Commands.literal("mobsounds")
                        .then(Commands.literal("debug")
                                .executes(context -> {
                                    ServerPlayer player = context.getSource().getPlayer();
                                    if (player == null) {
                                        return 0;
                                    }

                                    boolean enabled = togglePlayerDebug(player.getUUID());
                                    ServerPlayNetworking.send(player, new DebugModePayload(enabled));

                                    Component stateComp = Component.translatable(
                                            enabled
                                                    ? "message.mob-sounds-reaction.debug.on"
                                                    : "message.mob-sounds-reaction.debug.off"
                                    ).withStyle(enabled ? ChatFormatting.GREEN : ChatFormatting.RED);

                                    context.getSource().sendSuccess(
                                            () -> Component.translatable(
                                                    "message.mob-sounds-reaction.debug.toggled",
                                                    stateComp
                                            ),
                                            false
                                    );
                                    return 1;
                                })
                        )
                )
        );
    }

    public static void onStateChange(
            ServerLevel level,
            Monster monster,
            InvestigateSoundGoal.State state,
            BlockPos soundPos
    ) {
        if (DEBUG_ENABLED_PLAYERS.isEmpty() || level == null || monster == null) {
            return;
        }

        if (soundPos != null && (state == InvestigateSoundGoal.State.ALERT
                || state == InvestigateSoundGoal.State.INVESTIGATE
                || state == InvestigateSoundGoal.State.RUSH
                || state == InvestigateSoundGoal.State.HUNT)) {
            Vec3 origin = Vec3.atCenterOf(soundPos);
            double dist = origin.distanceTo(monster.getEyePosition());
            int arrivalTicks = Math.clamp((int) Math.round(dist * 1.5), 4, 20);
            VibrationParticleOption vibration = new VibrationParticleOption(
                    new EntityPositionSource(monster, monster.getEyeHeight()),
                    arrivalTicks
            );
            sendParticlesToViewers(level, vibration, origin.x, origin.y, origin.z, 1, 0.0, 0.0, 0.0, 0.0);
        }

        double y = monster.getY() + monster.getBbHeight() + 0.45;
        ParticleOptions particle = switch (state) {
            case CALM_GLANCE, ALERT, BLOCKED -> ParticleTypes.SMOKE;
            case INVESTIGATE -> ParticleTypes.NOTE;
            case RUSH -> ParticleTypes.FLAME;
            case HUNT -> ParticleTypes.SOUL_FIRE_FLAME;
            case SEARCH -> ParticleTypes.CLOUD;
            case FLEE -> ParticleTypes.LARGE_SMOKE;
        };

        int count = (state == InvestigateSoundGoal.State.INVESTIGATE || state == InvestigateSoundGoal.State.CALM_GLANCE)
                ? 1
                : (state == InvestigateSoundGoal.State.RUSH
                || state == InvestigateSoundGoal.State.HUNT
                || state == InvestigateSoundGoal.State.FLEE ? 6 : 4);
        double speed = state == InvestigateSoundGoal.State.INVESTIGATE ? 1.0 : 0.02;
        sendParticlesToViewers(level, particle, monster.getX(), y, monster.getZ(), count, 0.2, 0.1, 0.2, speed);
    }

    public static void onSearchTick(ServerLevel level, Monster monster, int stateTicks) {
        if (DEBUG_ENABLED_PLAYERS.isEmpty() || level == null || monster == null || stateTicks % 8 != 0) {
            return;
        }
        sendParticlesToViewers(
                level,
                ParticleTypes.CLOUD,
                monster.getX(),
                monster.getY() + monster.getBbHeight() + 0.35,
                monster.getZ(),
                2,
                0.2, 0.1, 0.2,
                0.01
        );
    }

    public static void onSpottedPlayer(ServerLevel level, Monster monster) {
        if (DEBUG_ENABLED_PLAYERS.isEmpty() || level == null || monster == null) {
            return;
        }
        sendParticlesToViewers(
                level,
                ParticleTypes.ANGRY_VILLAGER,
                monster.getX(),
                monster.getY() + monster.getBbHeight() + 0.4,
                monster.getZ(),
                4,
                0.3, 0.2, 0.3,
                0.0
        );
    }

    public static void logSoundCheck(
            ServerLevel level,
            ServerPlayer targetPlayer,
            Monster monster,
            double rawStrength,
            double rFinal,
            double dist,
            double chance,
            boolean heard,
            boolean borderline,
            boolean isFlee
    ) {
        if (DEBUG_ENABLED_PLAYERS.isEmpty()) {
            return;
        }
        if (targetPlayer != null && !isDebugFor(targetPlayer)) {
            return;
        }

        int chancePercent = (int) Math.round(chance * 100.0);
        String resultKey;
        ChatFormatting resultColor;

        if (isFlee) {
            resultKey = "message.mob-sounds-reaction.debug.result.flee";
            resultColor = ChatFormatting.LIGHT_PURPLE;
        } else if (!heard) {
            resultKey = "message.mob-sounds-reaction.debug.result.imagined";
            resultColor = ChatFormatting.YELLOW;
        } else if (rawStrength >= 17.0) {
            resultKey = "message.mob-sounds-reaction.debug.result.rush";
            resultColor = ChatFormatting.RED;
        } else if (rawStrength <= 8.0 || borderline) {
            resultKey = "message.mob-sounds-reaction.debug.result.alert";
            resultColor = ChatFormatting.AQUA;
        } else {
            resultKey = "message.mob-sounds-reaction.debug.result.investigate";
            resultColor = ChatFormatting.GREEN;
        }

        MutableComponent msg = Component.translatable(
                        "message.mob-sounds-reaction.debug.noise_tag",
                        String.format(Locale.ROOT, "%.1f", rawStrength)
                ).withStyle(ChatFormatting.GOLD)
                .append(monster.getName().copy().append(" #" + monster.getId()).withStyle(ChatFormatting.WHITE))
                .append(Component.translatable(
                        "message.mob-sounds-reaction.debug.sound_details",
                        String.format(Locale.ROOT, "%.1f", rFinal),
                        String.format(Locale.ROOT, "%.1f", dist),
                        chancePercent
                ).withStyle(ChatFormatting.GRAY))
                .append(Component.translatable(resultKey).withStyle(resultColor));

        sendToDebugViewers(level, targetPlayer, monster.position(), msg);
    }

    public static void logWallBlocked(
            ServerLevel level,
            ServerPlayer targetPlayer,
            Monster monster,
            double rawStrength,
            double rFinal,
            double dist
    ) {
        if (DEBUG_ENABLED_PLAYERS.isEmpty()) {
            return;
        }
        if (targetPlayer != null && !isDebugFor(targetPlayer)) {
            return;
        }

        long gameTime = level.getGameTime();
        Long lastTime = WALL_LOG_THROTTLE.get(monster.getUUID());
        if (lastTime != null && (gameTime - lastTime) < WALL_LOG_COOLDOWN_TICKS) {
            return;
        }
        WALL_LOG_THROTTLE.put(monster.getUUID(), gameTime);

        MutableComponent msg = Component.translatable(
                        "message.mob-sounds-reaction.debug.noise_tag",
                        String.format(Locale.ROOT, "%.1f", rawStrength)
                ).withStyle(ChatFormatting.GOLD)
                .append(monster.getName().copy().append(" #" + monster.getId()).withStyle(ChatFormatting.WHITE))
                .append(Component.translatable(
                        "message.mob-sounds-reaction.debug.wall_details",
                        String.format(Locale.ROOT, "%.1f", Math.max(0.0, rFinal)),
                        String.format(Locale.ROOT, "%.1f", dist)
                ).withStyle(ChatFormatting.GRAY))
                .append(Component.translatable("message.mob-sounds-reaction.debug.result.blocked")
                        .withStyle(ChatFormatting.DARK_GRAY));

        sendToDebugViewers(level, targetPlayer, monster.position(), msg);
    }

    public static void logConsole(String message) {
        if (ModConfig.get().debugMode) {
            System.out.println("[MobSounds Debug] " + message);
        }
    }

    public static void logBackstab(
            ServerPlayer player,
            LivingEntity monster,
            float baseAmount,
            float boostedAmount,
            float multiplier
    ) {
        if (!isDebugFor(player)) {
            return;
        }
        Component msg = Component.translatable(
                        "message.mob-sounds-reaction.backstab.prefix",
                        String.format(Locale.ROOT, "%.2f", multiplier)
                ).withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD)
                .append(Component.translatable(
                        "message.mob-sounds-reaction.backstab.details",
                        monster.getName(),
                        String.format(Locale.ROOT, "%.1f", baseAmount),
                        String.format(Locale.ROOT, "%.1f", boostedAmount)
                ).withStyle(ChatFormatting.GOLD));
        player.sendSystemMessage(msg);
    }

    private static <T extends ParticleOptions> void sendParticlesToViewers(
            ServerLevel level,
            T particle,
            double x,
            double y,
            double z,
            int count,
            double dx,
            double dy,
            double dz,
            double speed
    ) {
        for (ServerPlayer viewer : level.players()) {
            if (!DEBUG_ENABLED_PLAYERS.contains(viewer.getUUID())) {
                continue;
            }
            if (viewer.distanceToSqr(x, y, z) > 64.0 * 64.0) {
                continue;
            }
            level.sendParticles(viewer, particle, true, false, x, y, z, count, dx, dy, dz, speed);
        }
    }

    private static void sendToDebugViewers(ServerLevel level, ServerPlayer targetPlayer, Vec3 pos, Component msg) {
        if (targetPlayer != null) {
            if (isDebugFor(targetPlayer)) {
                targetPlayer.sendSystemMessage(msg);
            }
            return;
        }
        for (ServerPlayer viewer : level.players()) {
            if (isDebugFor(viewer) && viewer.distanceToSqr(pos) <= 48.0 * 48.0) {
                viewer.sendSystemMessage(msg);
            }
        }
    }
}