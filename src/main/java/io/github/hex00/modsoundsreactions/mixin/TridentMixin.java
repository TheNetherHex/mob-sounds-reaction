package io.github.hex00.modsoundsreactions.mixin;

import io.github.hex00.modsoundsreactions.SoundEmitter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(TridentItem.class)
public abstract class TridentMixin {

    @Inject(method = "releaseUsing", at = @At("RETURN"))
    private void onTridentThrow(
            ItemStack stack,
            Level level,
            LivingEntity entity,
            int timeLeft,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (!level.isClientSide()
                && level instanceof ServerLevel serverLevel
                && entity instanceof ServerPlayer player
                && cir.getReturnValueZ()) {
            SoundEmitter.emitSound(serverLevel, player.position(), 15.0, player, false);
        }
    }
}