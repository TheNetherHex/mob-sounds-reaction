package io.github.hex00.modsoundsreactions.client;

import io.github.hex00.modsoundsreactions.MobSoundsReaction;
import io.github.hex00.modsoundsreactions.NoiseHudPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.resources.Identifier;

public class MobSoundsReactionClient implements ClientModInitializer {

	private static final Identifier NOISE_HUD_ID = Identifier.fromNamespaceAndPath(
			MobSoundsReaction.MOD_ID,
			"noise_hud"
	);

	@Override
	public void onInitializeClient() {
		ClientPlayNetworking.registerGlobalReceiver(NoiseHudPayload.TYPE, (payload, context) ->
				context.client().execute(() -> NoiseHudOverlay.onPacketReceived(payload))
		);

		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> NoiseHudOverlay.reset());

		HudElementRegistry.attachElementAfter(
				VanillaHudElements.HOTBAR,
				NOISE_HUD_ID,
				NoiseHudOverlay::extract
		);
	}
}