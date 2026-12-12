package io.github.hex00.modsoundsreactions.mixin;

import io.github.hex00.modsoundsreactions.SoundEmitter;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AnvilBlock.class)
public abstract class AnvilMixin {

    @Inject(
            method = "onLand(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/entity/item/FallingBlockEntity;)V",
            at = @At("TAIL")
    )
    private void onAnvilLand(
            Level level,
            BlockPos pos,
            BlockState state,
            BlockState replacedBlock,
            FallingBlockEntity entity,
            CallbackInfo ci
    ) {
        if (level instanceof ServerLevel serverLevel) {
            SoundEmitter.emitWorldSound(serverLevel, pos, 28.0);
        }
    }

    @Inject(
            method = "onBrokenAfterFall(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/item/FallingBlockEntity;)V",
            at = @At("TAIL")
    )
    private void onAnvilBreakOnFall(Level level, BlockPos pos, FallingBlockEntity entity, CallbackInfo ci) {
        if (level instanceof ServerLevel serverLevel) {
            SoundEmitter.emitWorldSound(serverLevel, pos, 28.0);
        }
    }
}