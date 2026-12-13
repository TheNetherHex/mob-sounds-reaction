package io.github.hex00.modsoundsreactions.mixin;

import io.github.hex00.modsoundsreactions.ModConfig;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.monster.Monster;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(TargetingConditions.class)
public abstract class TargetingConditionsMixin {

    // Конус ~140 градусов спереди: cos(70°) ≈ 0.342
    private static final double FOV_COS_HALF_ANGLE = 0.34;
    private static final int RECENT_HURT_TICKS = 100;

    @Inject(
            method = "test(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;)Z",
            at = @At("HEAD"),
            cancellable = true
    )
    private void checkStealthVision(
            ServerLevel level,
            LivingEntity attacker,
            LivingEntity target,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (!(attacker instanceof Monster monster) || !(target instanceof ServerPlayer player)) {
            return;
        }
        ModConfig cfg = ModConfig.get();
        if (!cfg.enableDirectionalVision) {
            return;
        }
        // Если моб уже в бою с этим игроком или только что получил от него урон — видит как обычно
        if (monster.getTarget() == player) {
            return;
        }
        if (monster.getLastHurtByMob() == player
                && (monster.tickCount - monster.getLastHurtByMobTimestamp()) <= RECENT_HURT_TICKS) {
            return;
        }

        boolean isSneaking = player.isShiftKeyDown();
        double dist3D = monster.distanceTo(player);

        double baseClose = cfg.backBlindSpotCloseDist;
        double closeRange = isSneaking ? baseClose * 0.5 : baseClose;
        if (dist3D < closeRange) {
            return;
        }

        // Если игрок крадётся спереди — уменьшаем дистанцию обнаружения на 30%
        if (isSneaking) {
            AttributeInstance followRangeAttr = monster.getAttribute(Attributes.FOLLOW_RANGE);
            if (followRangeAttr != null && dist3D > followRangeAttr.getValue() * 0.7) {
                cir.setReturnValue(false);
                return;
            }
        }

        double dx = player.getX() - monster.getX();
        double dz = player.getZ() - monster.getZ();
        double horizDistSqr = dx * dx + dz * dz;
        if (horizDistSqr < 1e-6) {
            return;
        }

        double horizDist = Math.sqrt(horizDistSqr);
        double toPlayerX = dx / horizDist;
        double toPlayerZ = dz / horizDist;

        // Направление взгляда головы моба в плоскости XZ
        double headRad = Math.toRadians(monster.getYHeadRot());
        double lookX = -Math.sin(headRad);
        double lookZ = Math.cos(headRad);

        double dot = lookX * toPlayerX + lookZ * toPlayerZ;
        if (dot < FOV_COS_HALF_ANGLE) {
            cir.setReturnValue(false);
        }
    }
}