package minepiece.noah.client.haki.buso;

import minepiece.noah.network.BusoImpactPayload;
import minepiece.noah.particle.ModParticles;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * Haki de l'Armement, côté client : particules d'impact, réception des impacts (flash blanc, onde de choc très courte,
 * quelques éclats sombres ; coup critique : anneau de pression + très légère secousse de caméra pour l'attaquant),
 * ménage des textures de skin durci.
 */
public final class BusoClient {
	private static int cleanupTimer;

	private BusoClient() {}

	public static void init() {
		ParticleProviderRegistry particles = ParticleProviderRegistry.getInstance();
		BusoCoatProperty.register();   // recouvrement des armes tenues (items/<arme>.json)
		particles.register(ModParticles.BUSO_FLASH, BusoParticle.Flash::new);
		particles.register(ModParticles.BUSO_WAVE, BusoParticle.Wave::new);
		particles.register(ModParticles.BUSO_SHARD, BusoParticle.Shard::new);
		particles.register(ModParticles.BUSO_RING, BusoParticle.Ring::new);

		ClientPlayNetworking.registerGlobalReceiver(BusoImpactPayload.TYPE, (payload, context) -> impact(context.client(), payload));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (++cleanupTimer >= 200) {
				cleanupTimer = 0;
				BusoVisual.cleanup(mc.level);
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> mc.execute(() -> BusoVisual.cleanup(null)));
	}

	private static void impact(Minecraft mc, BusoImpactPayload p) {
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		RandomSource r = level.getRandom();
		boolean crit = (p.flags() & BusoImpactPayload.CRIT) != 0;
		boolean strong = (p.flags() & BusoImpactPayload.STRONG) != 0;
		Vec3 at = new Vec3(p.x(), p.y(), p.z());
		Vec3 dir = new Vec3(p.dx(), p.dy(), p.dz());
		level.addParticle(ModParticles.BUSO_FLASH, at.x, at.y, at.z, 0, 0, 0);
		if (strong || crit) {
			level.addParticle(ModParticles.BUSO_WAVE, at.x, at.y, at.z, 0, 0, 0);
		}
		int shards = crit ? 7 : strong ? 4 : 2;
		for (int i = 0; i < shards; i++) {
			Vec3 v = dir.scale(-0.06 - r.nextDouble() * 0.05).add((r.nextDouble() - 0.5) * 0.22, 0.04 + r.nextDouble() * 0.12,
					(r.nextDouble() - 0.5) * 0.22);
			level.addParticle(ModParticles.BUSO_SHARD, at.x, at.y, at.z, v.x, v.y, v.z);
		}
		if (crit) {
			level.addParticle(ModParticles.BUSO_RING, at.x, at.y, at.z, 0, 0, 0);
			if (p.shake() > 0) {
				minepiece.noah.client.WadoShake.start(4, p.shake());
			}
		}
	}
}
