package io.github.hex00.modsoundsreactions;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

public class MobSoundsReaction implements ModInitializer {
	public static final String MOD_ID = "mob-sounds-reaction";

	public static final AttachmentType<SoundAlert> SOUND_TARGET = AttachmentRegistry.create(
			Identifier.fromNamespaceAndPath(MOD_ID, "sound_target")
	);

	public static final AttachmentType<Integer> MOB_ALERT_STATE = AttachmentRegistry.create(
			Identifier.fromNamespaceAndPath(MOD_ID, "mob_alert_state")
	);

	public static final AttachmentType<MobMemory> MOB_MEMORY = AttachmentRegistry.create(
			Identifier.fromNamespaceAndPath(MOD_ID, "mob_memory")
	);

	@Override
	public void onInitialize() {
		ModConfig.load();
		PayloadTypeRegistry.clientboundPlay().register(NoiseHudPayload.TYPE, NoiseHudPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(DebugModePayload.TYPE, DebugModePayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(DebugModePayload.TYPE, DebugModePayload.CODEC);

		ServerPlayNetworking.registerGlobalReceiver(DebugModePayload.TYPE, (payload, context) ->
				context.server().execute(() ->
						SoundDebug.setPlayerDebug(context.player().getUUID(), payload.enabled())
				)
		);

		SoundDebug.registerCommand();

		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 10 != 0) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				int alertState = SoundEmitter.computeMaxMobAlertState(player.level(), player);
				SoundEmitter.syncAlertStateIfNeeded(player, alertState);
			}
		});

		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			var playerId = handler.getPlayer().getUUID();
			SoundEmitter.onPlayerDisconnect(playerId);
			SoundDebug.removePlayer(playerId);
		});
	}
}