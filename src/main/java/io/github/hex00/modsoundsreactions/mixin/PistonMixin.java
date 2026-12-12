package io.github.hex00.modsoundsreactions.mixin;

import io.github.hex00.modsoundsreactions.SoundEmitter;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PistonBaseBlock.class)
public abstract class PistonMixin {

    @Inject(
            method = "triggerEvent(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;II)Z",
            at = @At("RETURN")
    )
    private void onPistonTrigger(
            BlockState state,
            Level level,
            BlockPos pos,
            int id,
            int param,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (!level.isClientSide() && cir.getReturnValueZ() && level instanceof ServerLevel serverLevel) {
            SoundEmitter.emitWorldSound(serverLevel, pos, 16.0);
        }
    }
}