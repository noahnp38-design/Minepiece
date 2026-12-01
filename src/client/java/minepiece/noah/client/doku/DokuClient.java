package minepiece.noah.client.doku;

import minepiece.noah.ability.doku.DokuFxPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;

/** Doku Doku no Mi, côté client : poison, têtes d'hydre, Venom Demon (DokuFx) et poses (DokuPose). */
public final class DokuClient {
	private DokuClient() {}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(DokuFxPayload.TYPE, (payload, context) -> DokuFx.receive(payload));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (!mc.isPaused()) {
				DokuFx.tick(mc);
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(DokuFx::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> DokuFx.clear());
	}
}
