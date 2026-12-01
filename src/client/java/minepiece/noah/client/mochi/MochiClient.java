package minepiece.noah.client.mochi;

import minepiece.noah.network.MochiFxPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;

/** Mochi Mochi no Mi, côté client : réception et rendu des effets de mochi, trou dans le torse (MochiLayer). */
public final class MochiClient {
	private MochiClient() {}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(MochiFxPayload.TYPE, (payload, context) -> MochiFx.receive(payload));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (!mc.isPaused()) {
				MochiFx.tick(mc);
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(MochiFx::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> MochiFx.clear());
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, entityRenderer, helper, context) -> {
			if (entityRenderer instanceof AvatarRenderer avatarRenderer) {
				helper.register(new MochiLayer(avatarRenderer));
			}
		});
	}
}
