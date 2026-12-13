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
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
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

    private static final double BACKSTAB_DOT_MOB = -0.25;
    private static final double BACKSTAB_DOT_PLAYER = -0.40; // В PvP чуть более строгий угол строго за спину
    private static final int COMBAT_COOLDOWN_TICKS = 160;   // 8 секунд после последнего урона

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

        this.pendingAttackerFallDistance = player.fallDistance;

        ModConfig cfg = ModConfig.get();
        if (!cfg.enableBackstab) {
            return amount;
        }

        // Только ближний бой (без выстрелов из лука/арбалета/трезубца на расстоянии)
        if (source.getDirectEntity() != player) {
            return amount;
        }

        LivingEntity victim = (LivingEntity) (Object) this;
        if (victim == player || victim.isInvulnerableTo(level, source)) {
            return amount;
        }

        boolean isMaceSmash = player.getMainHandItem().is(Items.MACE) && this.pendingAttackerFallDistance > 1.5;
        if (isMaceSmash) {
            return amount;
        }

        double dotThreshold;
        if (victim instanceof Monster monster) {
            if (monster.getTarget() != null || (monster instanceof NeutralMob neutral && neutral.isAngry())) {
                return amount;
            }
            if ((monster.tickCount - monster.getLastHurtByMobTimestamp()) <= COMBAT_COOLDOWN_TICKS) {
                return amount;
            }
            dotThreshold = BACKSTAB_DOT_MOB;
        } else if (victim instanceof Mob passiveMob) {
            if (!cfg.enableBackstabPassiveMobs) {
                return amount;
            }
            if (passiveMob.getTarget() != null || (passiveMob instanceof NeutralMob neutral && neutral.isAngry())) {
                return amount;
            }
            // Защита от бесконечных критов по убегающей корове
            if ((passiveMob.tickCount - passiveMob.getLastHurtByMobTimestamp()) <= COMBAT_COOLDOWN_TICKS) {
                return amount;
            }
            dotThreshold = BACKSTAB_DOT_MOB;
        } else if (victim instanceof ServerPlayer targetPlayer) {
            if (!cfg.enableBackstabPlayers || targetPlayer.isCreative() || targetPlayer.isSpectator()) {
                return amount;
            }
            // Защита от случайных бэкстабов в открытом PvP-кружении
            boolean victimInCombat = (targetPlayer.tickCount - targetPlayer.getLastHurtByMobTimestamp()) <= COMBAT_COOLDOWN_TICKS;
            boolean attackerInCombat = (player.tickCount - player.getLastHurtByMobTimestamp()) <= COMBAT_COOLDOWN_TICKS;
            if (victimInCombat || attackerInCombat) {
                return amount;
            }
            dotThreshold = BACKSTAB_DOT_PLAYER;
        } else {
            return amount;
        }

        double dx = player.getX() - victim.getX();
        double dz = player.getZ() - victim.getZ();
        double horizDistSqr = dx * dx + dz * dz;
        if (horizDistSqr < 1e-6) {
            return amount;
        }

        double horizDist = Math.sqrt(horizDistSqr);
        double toPlayerX = dx / horizDist;
        double toPlayerZ = dz / horizDist;

        double headRad = Math.toRadians(victim.getYHeadRot());
        double lookX = -Math.sin(headRad);
        double lookZ = Math.cos(headRad);

        double dot = lookX * toPlayerX + lookZ * toPlayerZ;
        if (dot < dotThreshold) {
            if (cfg.silentBackstab) {
                SilentBackstabTracker.markSilent(victim.getUUID(), player.getUUID(), level.getGameTime());
            }

            float mult = cfg.backstabMultiplier;
            float boosted = amount * mult;

            level.playSound(
                    null,
                    victim.getX(),
                    victim.getY(),
                    victim.getZ(),
                    SoundEvents.PLAYER_ATTACK_CRIT,
                    SoundSource.PLAYERS,
                    1.0F,
                    1.0F
            );

            level.sendParticles(
                    ParticleTypes.CRIT,
                    victim.getX(),
                    victim.getY() + victim.getBbHeight() * 0.75,
                    victim.getZ(),
                    12,
                    0.3, 0.3, 0.3,
                    0.2
            );

            SoundDebug.logBackstab(player, victim, amount, boosted, mult);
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