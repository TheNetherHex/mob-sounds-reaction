package io.github.hex00.modsoundsreactions.mixin;

import io.github.hex00.modsoundsreactions.SoundEmitter;
import io.github.hex00.modsoundsreactions.SoundRules;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FlintAndSteelItem.class)
public abstract class FlintAndSteelMixin {

    @Inject(method = "useOn", at = @At("RETURN"))
    private void onIgnite(UseOnContext context, CallbackInfoReturnable<InteractionResult> cir) {
        if (!context.getLevel().isClientSide()
                && context.getLevel() instanceof ServerLevel serverLevel
                && cir.getReturnValue().consumesAction()
                && context.getPlayer() instanceof ServerPlayer player) {
            double strength = SoundRules.applyCarefulness(6.0, player);
            if (strength > 0.0) {
                SoundEmitter.emitSound(serverLevel, Vec3.atCenterOf(context.getClickedPos()), strength, player, false);
            }
        }
    }
}