package minepiece.noah.client.bomu;

import minepiece.noah.network.BomuFxPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;

/** Bomu Bomu no Mi, côté client : effets 3D (BomuFx), fissures incandescentes du corps (BomuLayer). Poses : BomuAnim. */
public final class BomuClient {
	private BomuClient() {}

	public static void init() {
		BomuGlowModel.register();
		ClientPlayNetworking.registerGlobalReceiver(BomuFxPayload.TYPE, (payload, context) -> BomuFx.receive(payload));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (!mc.isPaused()) {
				BomuFx.tick(mc);
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(BomuFx::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> BomuFx.clear());
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, entityRenderer, helper, context) -> {
			if (entityRenderer instanceof AvatarRenderer avatarRenderer) {
				helper.register(new BomuLayer(avatarRenderer, context));
			}
		});
	}
}
