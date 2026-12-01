package minepiece.noah.client.hie;

import minepiece.noah.network.HieFxPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;

/** Hie Hie no Mi, côté client : réception et rendu des effets de glace, corps de glace qui se brise (HieLayer). */
public final class HieClient {
	private HieClient() {}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(HieFxPayload.TYPE, (payload, context) -> HieFx.receive(payload));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (!mc.isPaused()) {
				HieFx.tick(mc);
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(HieFx::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> HieFx.clear());
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, entityRenderer, helper, context) -> {
			if (entityRenderer instanceof AvatarRenderer avatarRenderer) {
				helper.register(new HieLayer(avatarRenderer));
			}
		});
	}
}
