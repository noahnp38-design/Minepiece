package minepiece.noah.client.buki;

import minepiece.noah.ability.buki.BukiFxPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;

/**
 * Buki Buki no Mi, côté client : armes, tirs, onde, explosion (BukiFx), poses (BukiPose), armes de jambe sur le modèle
 * du joueur (BukiLayer).
 */
public final class BukiClient {
	private BukiClient() {}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(BukiFxPayload.TYPE, (payload, context) -> BukiFx.receive(payload));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (!mc.isPaused()) {
				BukiFx.tick(mc);
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(BukiFx::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> BukiFx.clear());
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, entityRenderer, helper, context) -> {
			if (entityRenderer instanceof AvatarRenderer avatarRenderer) {
				helper.register(new BukiLayer(avatarRenderer));
			}
		});
	}
}
