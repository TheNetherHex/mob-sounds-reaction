package io.github.hex00.modsoundsreactions.mixin;

import io.github.hex00.modsoundsreactions.SoundEmitter;
import io.github.hex00.modsoundsreactions.SoundRules;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(CrossbowItem.class)
public abstract class CrossbowMixin {

    @Unique
    private static final ThreadLocal<Boolean> WAS_CHARGED = ThreadLocal.withInitial(() -> false);

    @Inject(method = "releaseUsing", at = @At("HEAD"))
    private void captureChargedState(
            ItemStack itemStack,
            Level level,
            LivingEntity entity,
            int remainingTime,
            CallbackInfoReturnable<Boolean> cir
    ) {
        WAS_CHARGED.set(CrossbowItem.isCharged(itemStack));
    }

    @Inject(method = "releaseUsing", at = @At("RETURN"))
    private void onCrossbowLoaded(
            ItemStack itemStack,
            Level level,
            LivingEntity entity,
            int remainingTime,
            CallbackInfoReturnable<Boolean> cir
    ) {
        boolean wasCharged = WAS_CHARGED.get();
        WAS_CHARGED.remove();

        if (!level.isClientSide()
                && level instanceof ServerLevel serverLevel
                && entity instanceof ServerPlayer player
                && !wasCharged
                && CrossbowItem.isCharged(itemStack)) {
            double strength = SoundRules.applyCarefulness(12.0, player);
            if (strength > 0.0) {
                SoundEmitter.emitSound(serverLevel, player.position(), strength, player, false);
            }
        }
    }

    @Inject(method = "performShooting", at = @At("TAIL"))
    private void onCrossbowShoot(
            Level level,
            LivingEntity shooter,
            InteractionHand hand,
            ItemStack weapon,
            float power,
            float uncertainty,
            LivingEntity targetOverride,
            CallbackInfo ci
    ) {
        if (!level.isClientSide()
                && level instanceof ServerLevel serverLevel
                && shooter instanceof ServerPlayer player) {
            SoundEmitter.emitSound(serverLevel, player.position(), 15.0, player, false);
        }
    }
}