package minepiece.noah.client.mera;

import minepiece.noah.network.MeraFxPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;

/** Mera Mera no Mi, côté client : réception des effets, rendu des flammes 3D, flammes sur le corps du lanceur. */
public final class MeraClient {
	private MeraClient() {}

	@SuppressWarnings({"rawtypes", "unchecked"})
	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(MeraFxPayload.TYPE, (payload, context) -> MeraFx.receive(payload));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (!mc.isPaused()) {
				MeraFx.tick(mc);
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(MeraFx::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> MeraFx.clear());
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, entityRenderer, helper, context) -> {
			if (entityRenderer instanceof AvatarRenderer avatarRenderer) {
				helper.register(new MeraLayer(avatarRenderer));
				// corps Logia du Mera (et du Goro) : la partie traversée par un coup devient flammes ou éclairs
				helper.register(new minepiece.noah.client.logia.LogiaBodyLayer(avatarRenderer));
			}
		});
	}
}
