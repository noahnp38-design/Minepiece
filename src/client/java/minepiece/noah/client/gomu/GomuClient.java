package minepiece.noah.client.gomu;

import minepiece.noah.ability.gomu.GomuFxPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;

/**
 * Gomu Gomu no Mi, côté client : bras étirés, impacts et vapeur (GomuFx), poses (GomuPose), peau rougie du Gear Second et
 * Boundman du Gear Fourth (GomuLayer).
 */
public final class GomuClient {
	private GomuClient() {}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(GomuFxPayload.TYPE, (payload, context) -> GomuFx.receive(payload));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (!mc.isPaused()) {
				GomuFx.tick(mc);
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(GomuFx::render);
		GomuDebug.init();
		// Gear 5 (éveil du fruit) : corps élastique, terrain déformable, mise en scène, techniques, interface
		minepiece.noah.client.gomu.gear5.Gear5Client.init();
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> GomuFx.clear());
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, entityRenderer, helper, context) -> {
			if (entityRenderer instanceof AvatarRenderer avatarRenderer) {
				helper.register(new GomuLayer(avatarRenderer));
			}
		});
	}
}
