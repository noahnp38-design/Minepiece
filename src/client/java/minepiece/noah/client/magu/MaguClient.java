package minepiece.noah.client.magu;

import minepiece.noah.ability.magu.MaguFxPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;

/** Magu Magu no Mi, côté client : réception des effets, rendu des projectiles / explosions / flaques, bras de magma. */
public final class MaguClient {
	private MaguClient() {}

	@SuppressWarnings({"rawtypes"})
	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(MaguFxPayload.TYPE, (payload, context) -> MaguFx.receive(payload));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (!mc.isPaused()) {
				MaguFx.tick(mc);
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(MaguFx::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			MaguFx.clear();
			MaguModel.clearCache();
		});
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, entityRenderer, helper, context) -> {
			if (entityRenderer instanceof AvatarRenderer avatarRenderer) {
				helper.register(new MaguLayer(avatarRenderer));
			}
		});
	}
}
