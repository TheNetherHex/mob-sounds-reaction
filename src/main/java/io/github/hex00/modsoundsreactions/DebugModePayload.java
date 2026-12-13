package io.github.hex00.modsoundsreactions;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Пакет синхронизации личного режима отладки игрока (C2S при входе/смене в меню, S2C при команде /mobsounds debug).
 */
public record DebugModePayload(boolean enabled) implements CustomPacketPayload {

    public static final Identifier ID = Identifier.fromNamespaceAndPath(MobSoundsReaction.MOD_ID, "debug_mode");
    public static final CustomPacketPayload.Type<DebugModePayload> TYPE = new CustomPacketPayload.Type<>(ID);

    public static final StreamCodec<RegistryFriendlyByteBuf, DebugModePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, DebugModePayload::enabled,
            DebugModePayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}