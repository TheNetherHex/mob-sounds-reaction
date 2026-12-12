package io.github.hex00.modsoundsreactions;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * S2C-пакет для клиентского HUD:
 * @param noiseStrength    сила последнего шума игрока (0.0f при фоновом обновлении статуса мобов)
 * @param muffledByRain    было ли заглушено дождём
 * @param maxMobAlertState 0 = спокойно, 1 = насторожены/ищут, 2 = тревога/охота, 3 = заблокированы у стены или в бою
 */
public record NoiseHudPayload(
        float noiseStrength,
        boolean muffledByRain,
        int maxMobAlertState
) implements CustomPacketPayload {

    public static final Identifier ID = Identifier.fromNamespaceAndPath(MobSoundsReaction.MOD_ID, "noise_hud");
    public static final CustomPacketPayload.Type<NoiseHudPayload> TYPE = new CustomPacketPayload.Type<>(ID);

    public static final StreamCodec<RegistryFriendlyByteBuf, NoiseHudPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.FLOAT, NoiseHudPayload::noiseStrength,
            ByteBufCodecs.BOOL, NoiseHudPayload::muffledByRain,
            ByteBufCodecs.VAR_INT, NoiseHudPayload::maxMobAlertState,
            NoiseHudPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}