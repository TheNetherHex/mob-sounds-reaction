package io.github.hex00.modsoundsreactions.mixin;

import io.github.hex00.modsoundsreactions.ModConfig;
import io.github.hex00.modsoundsreactions.SilentBackstabTracker;
import io.github.hex00.modsoundsreactions.SoundDebug;
import io.github.hex00.modsoundsreactions.SoundEmitter;
import io.github.hex00.modsoundsreactions.SoundRules;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

@Mixin(LivingEntity.class)
public abstract class BackstabMixin {

    private static final double BACKSTAB_DOT_THRESHOLD = -0.25;

    @Unique
    private double pendingAttackerFallDistance = 0.0;

    @ModifyVariable(
            method = "hurtServer(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)Z",
            at = @At("HEAD"),
            argsOnly = true
    )
    private float applyBackstabDamage(float amount, ServerLevel level, DamageSource source, float originalAmount) {
        this.pendingAttackerFallDistance = 0.0;

        if (amount <= 0.0F || !(source.getEntity() instanceof ServerPlayer player)) {
            return amount;
        }

        // Сохраняем fallDistance ДО того, как MaceItem сбросит его (нужно даже если бэкстаб выключен)
        this.pendingAttackerFallDistance = player.fallDistance;

        ModConfig cfg = ModConfig.get();
        if (!cfg.enableBackstab) {
            return amount;
        }

        if (!((Object) this instanceof Monster monster)) {
            return amount;
        }
        if (monster.getTarget() != null || monster.isInvulnerableTo(level, source)) {
            return amount;
        }

        boolean isMaceSmash = source.getDirectEntity() == player
                && player.getMainHandItem().is(Items.MACE)
                && this.pendingAttackerFallDistance > 1.5;
        if (isMaceSmash) {
            return amount;
        }

        double dx = player.getX() - monster.getX();
        double dz = player.getZ() - monster.getZ();
        double horizDistSqr = dx * dx + dz * dz;
        if (horizDistSqr < 1e-6) {
            return amount;
        }

        double horizDist = Math.sqrt(horizDistSqr);
        double toPlayerX = dx / horizDist;
        double toPlayerZ = dz / horizDist;

        double headRad = Math.toRadians(monster.getYHeadRot());
        double lookX = -Math.sin(headRad);
        double lookZ = Math.cos(headRad);

        double dot = lookX * toPlayerX + lookZ * toPlayerZ;
        if (dot < BACKSTAB_DOT_THRESHOLD) {
            if (cfg.silentBackstab) {
                SilentBackstabTracker.markSilent(monster.getUUID(), player.getUUID(), level.getGameTime());
            }

            float mult = cfg.backstabMultiplier;
            float boosted = amount * mult;

            level.playSound(
                    null,
                    monster.getX(),
                    monster.getY(),
                    monster.getZ(),
                    SoundEvents.PLAYER_ATTACK_CRIT,
                    SoundSource.PLAYERS,
                    1.0F,
                    1.0F
            );

            level.sendParticles(
                    ParticleTypes.CRIT,
                    monster.getX(),
                    monster.getY() + monster.getBbHeight() * 0.75,
                    monster.getZ(),
                    12,
                    0.3, 0.3, 0.3,
                    0.2
            );

            SoundDebug.logBackstab(player, monster, amount, boosted, mult);
            return boosted;
        }

        return amount;
    }

    @Inject(
            method = "hurtServer(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)Z",
            at = @At("RETURN")
    )
    private void onCombatHurtReturn(
            ServerLevel level,
            DamageSource source,
            float amount,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (!cir.getReturnValueZ() || !(source.getEntity() instanceof ServerPlayer player)) {
            return;
        }

        LivingEntity victim = (LivingEntity) (Object) this;
        if (SilentBackstabTracker.isVictimSilent(victim.getUUID(), level.getGameTime())) {
            return;
        }

        double strength = 0.0;

        if (source.getDirectEntity() instanceof ThrownTrident) {
            strength = 15.0;
        } else if (source.getDirectEntity() == player) {
            if (player.getMainHandItem().is(Items.MACE) && this.pendingAttackerFallDistance > 1.5) {
                strength = Math.min(40.0, 15.0 + (this.pendingAttackerFallDistance - 1.5) * 2.5);
            } else {
                strength = 12.0;
                if (SoundRules.hasMetallicArmor(player) || SoundRules.hasMetallicArmor(victim)) {
                    strength += 4.0;
                }
            }
        }

        if (strength > 0.0) {
            SoundEmitter.emitSound(level, victim.position(), strength, player, false);
        }
    }

    @Inject(
            method = "applyItemBlocking(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)Ljava/util/Optional;",
            at = @At("RETURN")
    )
    private void onShieldBlock(
            ServerLevel level,
            DamageSource source,
            float damage,
            CallbackInfoReturnable<Optional<Float>> cir
    ) {
        Optional<Float> blocked = cir.getReturnValue();
        if (blocked != null && blocked.isPresent() && blocked.get() > 0.0F) {
            LivingEntity blocker = (LivingEntity) (Object) this;
            ServerPlayer player = blocker instanceof ServerPlayer sp
                    ? sp
                    : (source.getEntity() instanceof ServerPlayer attacker ? attacker : null);
            SoundEmitter.emitSound(level, blocker.position(), 18.0, player, false);
        }
    }
}