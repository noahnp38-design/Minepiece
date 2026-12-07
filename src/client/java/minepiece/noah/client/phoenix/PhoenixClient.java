package minepiece.noah.client.phoenix;

import minepiece.noah.network.PhoenixFxPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;

/** Tori Tori no Mi, modèle Phénix, côté client : rendu des formes, effets, contrôleur de vol, particules. */
public final class PhoenixClient {
	private PhoenixClient() {}

	@SuppressWarnings({"rawtypes", "unchecked"})
	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(PhoenixFxPayload.TYPE, (payload, context) -> PhoenixFx.receive(payload));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (!mc.isPaused()) {
				PhoenixUltClient.tick(mc);
				PhoenixFlightClient.tick(mc);
				PhoenixFx.tick(mc);
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(PhoenixFx::render);
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			PhoenixModels.reload();
			PhoenixFlightClient.reset();
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			PhoenixFx.clear();
			PhoenixUltClient.clear();
			PhoenixView.forget();
			PhoenixFlightClient.reset();
		});
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, entityRenderer, helper, context) -> {
			if (entityRenderer instanceof AvatarRenderer avatarRenderer) {
				helper.register(new PhoenixLayer(avatarRenderer));
			}
		});
		var particles = ParticleProviderRegistry.getInstance();
		particles.register(minepiece.noah.particle.ModParticles.PHOENIX_FEATHER, net.minecraft.client.particle.EndRodParticle.Provider::new);
		particles.register(minepiece.noah.particle.ModParticles.PHOENIX_SPARK, net.minecraft.client.particle.EndRodParticle.Provider::new);
	}
}
