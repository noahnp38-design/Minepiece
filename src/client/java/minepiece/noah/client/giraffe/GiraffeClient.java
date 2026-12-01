package minepiece.noah.client.giraffe;

import minepiece.noah.network.GiraffeFxPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;

/** Ushi Ushi no Mi, côté client : réception des effets, cou et tête des joueurs, effets 3D (GiraffeFx). */
public final class GiraffeClient {
	private GiraffeClient() {}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(GiraffeFxPayload.TYPE, (payload, context) -> GiraffeFx.receive(payload));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (!mc.isPaused()) {
				GiraffeFx.tick(mc);
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(GiraffeFx::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> GiraffeFx.clear());
	}
}
