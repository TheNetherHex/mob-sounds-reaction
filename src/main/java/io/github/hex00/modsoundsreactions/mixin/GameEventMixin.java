package io.github.hex00.modsoundsreactions.mixin;

import io.github.hex00.modsoundsreactions.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.hurtingprojectile.windcharge.AbstractWindCharge;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
public abstract class GameEventMixin {

    @Inject(
            method = "gameEvent(Lnet/minecraft/core/Holder;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/level/gameevent/GameEvent$Context;)V",
            at = @At("TAIL")
    )
    private void onGameEvent(Holder<GameEvent> gameEvent, Vec3 position, GameEvent.Context context, CallbackInfo ci) {
        ServerLevel serverLevel = (ServerLevel) (Object) this;
        if (serverLevel.isClientSide() || context == null) {
            return;
        }

        // 1. Взрывы: AbstractWindCharge = 20.0, ТНТ / крипер / кристаллы = 40.0
        if (gameEvent.is(GameEvent.EXPLODE)) {
            boolean isWindCharge = context.sourceEntity() instanceof AbstractWindCharge;
            double strength = isWindCharge ? 20.0 : 40.0;
            boolean isHazard = !isWindCharge;
            SoundEmitter.emitSound(serverLevel, position, strength, null, false, false, isHazard);
            return;
        }

        // 2. Смерть сущности: пропускаем, если убита тихим бэкстабом, иначе 14.0
        if (gameEvent.is(GameEvent.ENTITY_DIE)) {
            if (context.sourceEntity() instanceof LivingEntity entity) {
                if (SilentBackstabTracker.isVictimSilent(entity.getUUID(), serverLevel.getGameTime())) {
                    return;
                }
                SoundEmitter.emitSound(serverLevel, position, 14.0);
            }
            return;
        }

        // 3. Получение урона: тихий бэкстаб пропускаем (обычные удары обрабатываются в BackstabMixin / PlayerCombatMixin)
        if (gameEvent.is(GameEvent.ENTITY_DAMAGE)) {
            if (context.sourceEntity() != null
                    && SilentBackstabTracker.isVictimSilent(context.sourceEntity().getUUID(), serverLevel.getGameTime())) {
                return;
            }
            return;
        }

        // 4. Приземление снаряда
        if (gameEvent.is(GameEvent.PROJECTILE_LAND)) {
            if (context.sourceEntity() instanceof Projectile projectile) {
                BlockState hitState = getProjectileHitState(serverLevel, position, projectile, context);
                double strength = SoundRules.calculateProjectileSound(hitState, projectile);
                if (strength > 0.0) {
                    SoundEmitter.emitSound(serverLevel, position, strength);
                }
            }
            return;
        }

        // 5. События, исходящие от игрока
        if (!(context.sourceEntity() instanceof ServerPlayer player)) {
            if (gameEvent.is(GameEvent.BLOCK_PLACE)) {
                SoundDebug.logConsole("BLOCK_PLACE fired without ServerPlayer! sourceEntity=" + context.sourceEntity());
            }
            return;
        }
        if (player.isSpectator()) {
            return;
        }

        double strength = 0.0;
        boolean isStep = false;

        if (gameEvent.is(GameEvent.STEP)) {
            BlockState state = getFootBlockState(serverLevel, player, context);
            double armorMult = SoundRules.getArmorNoiseMultiplier(player);
            strength = SoundRules.calculateStepSound(state, player.isSprinting(), player.isShiftKeyDown(), armorMult);
            isStep = true;
        } else if (gameEvent.is(GameEvent.BLOCK_PLACE)) {
            BlockState state = getEventBlockState(serverLevel, position, context);
            strength = SoundRules.applyCarefulness(
                    SoundRules.calculatePlaceSound(state, player.isShiftKeyDown()),
                    player
            );
        } else if (gameEvent.is(GameEvent.BLOCK_DESTROY)) {
            BlockState state = context.affectedState();
            if (state != null && !state.isAir()) {
                strength = SoundRules.applyCarefulness(SoundRules.calculateBreakSound(state), player);
            }
        } else if (gameEvent.is(GameEvent.SPLASH)) {
            double armorMult = SoundRules.getArmorNoiseMultiplier(player);
            strength = SoundRules.calculateSplashSound(armorMult);
        } else if (gameEvent.is(GameEvent.HIT_GROUND)) {
            BlockState state = getFootBlockState(serverLevel, player, context);
            double armorMult = SoundRules.getArmorNoiseMultiplier(player);
            int catsPaws = ModEnchantments.getCatsPawsLevel(player);
            strength = SoundRules.calculateFallSound(
                    state,
                    (float) player.fallDistance,
                    armorMult,
                    player.isShiftKeyDown(),
                    catsPaws
            );
        } else if (gameEvent.is(GameEvent.BLOCK_OPEN) || gameEvent.is(GameEvent.BLOCK_CLOSE)) {
            BlockState state = getEventBlockState(serverLevel, position, context);
            strength = SoundRules.applyCarefulnessInteract(SoundRules.getBaseSound(state) * 0.8, player);
        } else if (gameEvent.is(GameEvent.CONTAINER_OPEN) || gameEvent.is(GameEvent.CONTAINER_CLOSE)) {
            double baseContainer = player.isShiftKeyDown() ? 6.0 : 10.0;
            strength = SoundRules.applyCarefulnessInteract(baseContainer, player);
        } else if (gameEvent.is(GameEvent.BLOCK_ACTIVATE) || gameEvent.is(GameEvent.BLOCK_DEACTIVATE)) {
            BlockState actState = getEventBlockState(serverLevel, position, context);
            if (actState.is(BlockTags.BUTTONS) || actState.is(Blocks.LEVER)) {
                strength = SoundRules.applyCarefulnessInteract(10.0, player);
            } else {
                strength = 10.0;
            }
        } else if (gameEvent.is(GameEvent.EAT) || gameEvent.is(GameEvent.DRINK)) {
            strength = 6.0;
        } else {
            return;
        }

        if (strength > 0.0) {
            SoundEmitter.emitSound(serverLevel, position, strength, player, isStep);
        }
    }

    @Unique
    private static BlockState getProjectileHitState(
            ServerLevel level,
            Vec3 position,
            Projectile projectile,
            GameEvent.Context context
    ) {
        BlockState affected = context.affectedState();
        if (affected != null && !affected.isAir()) {
            return affected;
        }

        BlockState atPos = level.getBlockState(BlockPos.containing(position));
        if (!atPos.isAir()) {
            return atPos;
        }

        BlockState below = level.getBlockState(BlockPos.containing(position.x, position.y - 0.15, position.z));
        if (!below.isAir()) {
            return below;
        }

        Vec3 vel = projectile.getDeltaMovement();
        if (vel.lengthSqr() > 1e-6) {
            Vec3 ahead = position.add(vel.normalize().scale(0.2));
            BlockState aheadState = level.getBlockState(BlockPos.containing(ahead));
            if (!aheadState.isAir()) {
                return aheadState;
            }
        }

        double fx = position.x - Math.floor(position.x);
        double fy = position.y - Math.floor(position.y);
        double fz = position.z - Math.floor(position.z);
        double dx = fx < 0.05 ? -0.1 : (fx > 0.95 ? 0.1 : 0.0);
        double dy = fy < 0.05 ? -0.1 : (fy > 0.95 ? 0.1 : 0.0);
        double dz = fz < 0.05 ? -0.1 : (fz > 0.95 ? 0.1 : 0.0);
        if (dx != 0.0 || dy != 0.0 || dz != 0.0) {
            BlockState faceState = level.getBlockState(BlockPos.containing(position.x + dx, position.y + dy, position.z + dz));
            if (!faceState.isAir()) {
                return faceState;
            }
        }

        return atPos;
    }

    @Unique
    private static BlockState getEventBlockState(ServerLevel level, Vec3 position, GameEvent.Context context) {
        BlockState state = context.affectedState();
        if (state == null || state.isAir()) {
            state = level.getBlockState(BlockPos.containing(position));
        }
        return state;
    }

    @Unique
    private static BlockState getFootBlockState(ServerLevel level, ServerPlayer player, GameEvent.Context context) {
        BlockState affected = context.affectedState();
        if (affected != null && !affected.isAir()) {
            return affected;
        }

        BlockState feetState = level.getBlockState(player.blockPosition());
        if (feetState.is(BlockTags.WOOL_CARPETS)
                || feetState.is(Blocks.MOSS_CARPET)
                || feetState.is(Blocks.PALE_MOSS_CARPET)
                || feetState.is(Blocks.SNOW)) {
            return feetState;
        }

        return level.getBlockState(player.getOnPos());
    }
}