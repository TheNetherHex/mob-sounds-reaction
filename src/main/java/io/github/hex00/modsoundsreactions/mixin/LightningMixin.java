package io.github.hex00.modsoundsreactions.mixin;

import io.github.hex00.modsoundsreactions.ModConfig;
import io.github.hex00.modsoundsreactions.SoundEmitter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LightningBolt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LightningBolt.class)
public abstract class LightningMixin {

    @Unique
    private boolean soundEmitted = false;

    @Inject(method = "tick", at = @At("TAIL"))
    private void onLightningTick(CallbackInfo ci) {
        if (this.soundEmitted) {
            return;
        }
        LightningBolt bolt = (LightningBolt) (Object) this;
        if (!bolt.level().isClientSide() && bolt.level() instanceof ServerLevel serverLevel) {
            this.soundEmitted = true;
            if (ModConfig.get().enableLightningNoise) {
                SoundEmitter.emitSound(serverLevel, bolt.position(), 35.0, null, false, true, true);
            }
        }
    }
    }
