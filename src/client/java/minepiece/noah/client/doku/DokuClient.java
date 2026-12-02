package minepiece.noah.client.doku;

import minepiece.noah.ability.doku.DokuFxPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;

/**
 * Doku Doku no Mi, côté client : poison, têtes d'hydre, Venom Demon (DokuFx), poses (DokuPose), corps du joueur en poison
 * pendant le Venom Demon (DokuLayer).
 */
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
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, entityRenderer, helper, context) -> {
			if (entityRenderer instanceof AvatarRenderer avatarRenderer) {
				helper.register(new DokuLayer(avatarRenderer));
			}
		});
	}
}
