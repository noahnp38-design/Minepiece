package minepiece.noah.client.gura;

import minepiece.noah.network.GuraFxPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;

/** Gura Gura no Mi, côté client : réception des effets, particules, rendu des effets 3D dans le monde. */
public final class GuraClient {
	private GuraClient() {}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(GuraFxPayload.TYPE, (payload, context) -> GuraFx.spawn(payload));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (!mc.isPaused()) GuraFx.tick(mc);
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(GuraFx::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> GuraFx.clear());
	}
}
