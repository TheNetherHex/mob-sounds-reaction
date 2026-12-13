package io.github.hex00.modsoundsreactions;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record NoiseHudPayload(
        float noiseStrength,
        float voiceStrength,
        boolean voiceWhispering,
        boolean muffledByRain,
        int maxMobAlertState
) implements CustomPacketPayload {

    public static final Identifier ID = Identifier.fromNamespaceAndPath(MobSoundsReaction.MOD_ID, "noise_hud");
    public static final CustomPacketPayload.Type<NoiseHudPayload> TYPE = new CustomPacketPayload.Type<>(ID);

    public static final StreamCodec<RegistryFriendlyByteBuf, NoiseHudPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.FLOAT, NoiseHudPayload::noiseStrength,
            ByteBufCodecs.FLOAT, NoiseHudPayload::voiceStrength,
            ByteBufCodecs.BOOL, NoiseHudPayload::voiceWhispering,
            ByteBufCodecs.BOOL, NoiseHudPayload::muffledByRain,
            ByteBufCodecs.VAR_INT, NoiseHudPayload::maxMobAlertState,
            NoiseHudPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}