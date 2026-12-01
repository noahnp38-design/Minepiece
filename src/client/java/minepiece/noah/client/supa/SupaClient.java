package minepiece.noah.client.supa;

import minepiece.noah.network.SupaFxPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;

/**
 * Supa Supa no Mi, côté client : lames, doigts-lames, scies et peau d'acier sur le corps (SupaLayer, SupaSteelModel), traits
 * de coupe (SupaFx). Poses : SupaAnim.
 */
public final class SupaClient {
	private SupaClient() {}

	public static void init() {
		SupaSteelModel.register();
		ClientPlayNetworking.registerGlobalReceiver(SupaFxPayload.TYPE, (payload, context) -> SupaFx.receive(payload));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (!mc.isPaused()) {
				SupaFx.tick(mc);
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(SupaFx::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> SupaFx.clear());
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, entityRenderer, helper, context) -> {
			if (entityRenderer instanceof AvatarRenderer avatarRenderer) {
				helper.register(new SupaLayer(avatarRenderer, context));
			}
		});
	}
}
