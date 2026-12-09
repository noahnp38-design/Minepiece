package minepiece.noah.client.ope;

import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import minepiece.noah.network.OpeFxPayload;
import minepiece.noah.network.OpeSliceFxPayload;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;

/** Ope Ope no Mi, côté client : dôme de la ROOM (d'après l'état synchronisé), effets des techniques (OpeFxPayload) et
 * découpe au clic gauche maintenu avec une épée dans la ROOM (OpeSlash). */
public final class OpeClient {
	private OpeClient() {}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(OpeFxPayload.TYPE, (payload, context) -> OpeFx.receive(payload));
		ClientPlayNetworking.registerGlobalReceiver(OpeSliceFxPayload.TYPE, (payload, context) -> OpeFx.receiveSlice(payload));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (!mc.isPaused()) {
				OpeFx.tick(mc);
				OpeSlash.tick(mc);
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(OpeFx::render);
		// Gamma Knife : veines vertes et éclairs sous la peau de la cible (tous les modèles) ; la lance-éclair est dessinée
		// dans le monde (OpeGamma.spear)
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, entityRenderer, helper, context) -> {
			helper.register(new OpeGamma.VeinsLayer(entityRenderer));
		});
		// découpe : épée en main dans sa ROOM, le clic gauche maintenu trace la coupe (passif)
		ClientPreAttackCallback.EVENT.register(OpeSlash::onAttack);
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			OpeFx.clear();
			OpeSlash.clear();
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			OpeFx.clear();
			OpeSlash.clear();
		});
	}
}
