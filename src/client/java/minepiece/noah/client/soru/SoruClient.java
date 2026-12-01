package minepiece.noah.client.soru;

import minepiece.noah.network.SoruFxPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;

/** Soru Soru no Mi, côté client : homies Prometheus et Zeus, feu et foudre (SoruFx). */
public final class SoruClient {
	private SoruClient() {}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(SoruFxPayload.TYPE, (payload, context) -> SoruFx.receive(payload));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (!mc.isPaused()) {
				SoruFx.tick(mc);
				SoruRideClient.tick(mc);
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(SoruFx::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> SoruFx.clear());
	}
}
