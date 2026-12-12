package io.github.hex00.modsoundsreactions.mixin;

import io.github.hex00.modsoundsreactions.SoundEmitter;
import io.github.hex00.modsoundsreactions.SoundRules;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FishingRodItem.class)
public abstract class FishingRodMixin {

    @Inject(method = "use", at = @At("RETURN"))
    private void onFishingRodUse(
            Level level,
            Player player,
            InteractionHand hand,
            CallbackInfoReturnable<InteractionResult> cir
    ) {
        if (!level.isClientSide()
                && level instanceof ServerLevel serverLevel
                && player instanceof ServerPlayer serverPlayer
                && cir.getReturnValue().consumesAction()) {
            double strength = SoundRules.applyCarefulness(4.0, serverPlayer);
            if (strength > 0.0) {
                SoundEmitter.emitSound(serverLevel, serverPlayer.position(), strength, serverPlayer, false);
            }
        }
    }
}