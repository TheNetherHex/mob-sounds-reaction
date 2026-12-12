package io.github.hex00.modsoundsreactions.mixin;

import io.github.hex00.modsoundsreactions.SilentBackstabTracker;
import io.github.hex00.modsoundsreactions.SoundEmitter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Player.class)
public abstract class PlayerCombatMixin {

    @Inject(method = "tick", at = @At("TAIL"))
    private void onPlayerBowDrawTick(CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer player
                && player.level() instanceof ServerLevel serverLevel
                && player.isUsingItem()
                && player.getUseItem().getItem() instanceof BowItem) {
            int usedTicks = player.getTicksUsingItem();
            if (usedTicks > 0 && usedTicks % 20 == 1) {
                SoundEmitter.emitSound(serverLevel, player.position(), 2.0, player, false);
            }
        }
    }

    @Inject(method = "crit", at = @At("TAIL"))
    private void onPlayerCrit(Entity entity, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer player && player.level() instanceof ServerLevel serverLevel) {
            if (SilentBackstabTracker.isAttackerSilent(player.getUUID(), serverLevel.getGameTime())) {
                return;
            }
            SoundEmitter.emitSound(serverLevel, entity.position(), 16.0, player, false);
        }
    }

    @Inject(method = "doSweepAttack", at = @At("HEAD"))
    private void onPlayerSweep(CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer player && player.level() instanceof ServerLevel serverLevel) {
            if (SilentBackstabTracker.isAttackerSilent(player.getUUID(), serverLevel.getGameTime())) {
                return;
            }
            SoundEmitter.emitSound(serverLevel, player.position(), 16.0, player, false);
        }
    }
}