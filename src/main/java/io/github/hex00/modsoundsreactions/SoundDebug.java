package io.github.hex00.modsoundsreactions;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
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

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class SoundDebug {

    private static final long WALL_LOG_COOLDOWN_TICKS = 20L;
    private static final Map<UUID, Long> WALL_LOG_THROTTLE = new HashMap<>();

    private SoundDebug() {
    }

    public static boolean isDebug() {
        return ModConfig.get().debugMode;
    }

    public static void registerCommand() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(Commands.literal("mobsounds")
                        .then(Commands.literal("debug")
                                .executes(context -> {
                                    ModConfig cfg = ModConfig.get();
                                    cfg.debugMode = !cfg.debugMode;
                                    ModConfig.save();

                                    Component stateComp = Component.translatable(
                                            cfg.debugMode
                                                    ? "message.mob-sounds-reaction.debug.on"
                                                    : "message.mob-sounds-reaction.debug.off"
                                    ).withStyle(cfg.debugMode ? ChatFormatting.GREEN : ChatFormatting.RED);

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
        if (!isDebug() || level == null || monster == null) {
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
            level.sendParticles(vibration, origin.x, origin.y, origin.z, 1, 0.0, 0.0, 0.0, 0.0);
        }

        double y = monster.getY() + monster.getBbHeight() + 0.45;
        ParticleOptions particle = switch (state) {
            case ALERT, BLOCKED -> ParticleTypes.SMOKE;
            case INVESTIGATE -> ParticleTypes.NOTE;
            case RUSH -> ParticleTypes.FLAME;
            case HUNT -> ParticleTypes.SOUL_FIRE_FLAME;
            case SEARCH -> ParticleTypes.CLOUD;
        };

        int count = state == InvestigateSoundGoal.State.INVESTIGATE
                ? 1
                : (state == InvestigateSoundGoal.State.RUSH || state == InvestigateSoundGoal.State.HUNT ? 6 : 4);
        double speed = state == InvestigateSoundGoal.State.INVESTIGATE ? 1.0 : 0.02;
        level.sendParticles(particle, monster.getX(), y, monster.getZ(), count, 0.2, 0.1, 0.2, speed);
    }

    public static void onSearchTick(ServerLevel level, Monster monster, int stateTicks) {
        if (!isDebug() || level == null || monster == null || stateTicks % 8 != 0) {
            return;
        }
        level.sendParticles(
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
        if (!isDebug() || level == null || monster == null) {
            return;
        }
        level.sendParticles(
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
            boolean borderline
    ) {
        if (!isDebug()) {
            return;
        }

        int chancePercent = (int) Math.round(chance * 100.0);
        String resultKey;
        ChatFormatting resultColor;

        if (!heard) {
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

        sendToPlayerOrNearby(level, targetPlayer, monster.position(), msg);
    }

    public static void logWallBlocked(
            ServerLevel level,
            ServerPlayer targetPlayer,
            Monster monster,
            double rawStrength,
            double rFinal,
            double dist
    ) {
        if (!isDebug()) {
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

        sendToPlayerOrNearby(level, targetPlayer, monster.position(), msg);
    }

    public static void logConsole(String message) {
        if (!isDebug()) {
            return;
        }
        System.out.println("[MobSounds Debug] " + message);
    }

    public static void logBackstab(
            ServerPlayer player,
            Monster monster,
            float baseAmount,
            float boostedAmount,
            float multiplier
    ) {
        if (!isDebug() || player == null) {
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

    private static void sendToPlayerOrNearby(ServerLevel level, ServerPlayer targetPlayer, Vec3 pos, Component msg) {
        if (targetPlayer != null) {
            targetPlayer.sendSystemMessage(msg);
            return;
        }
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(pos) <= 48.0 * 48.0) {
                player.sendSystemMessage(msg);
            }
        }
    }
}