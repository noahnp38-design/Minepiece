package minepiece.noah.client;

import minepiece.noah.boss.kuro.KuroEntity;
import minepiece.noah.network.KuroFxPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Effets visuels du boss Kuro reçus du serveur (voir KuroFxPayload). Purement décoratifs, nettoyés automatiquement. */
public final class KuroClientFx {
	private static final DustParticleOptions RED = new DustParticleOptions(0xD02030, 1.4F);
	private static final DustParticleOptions DARK = new DustParticleOptions(0x202028, 1.8F);
	private static final DustParticleOptions SILVER = new DustParticleOptions(0xE8ECF8, 1.0F);

	private KuroClientFx() {}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(KuroFxPayload.TYPE, (p, context) -> handle(p));
	}

	private static void handle(KuroFxPayload p) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) return;
		Entity e = level.getEntity(p.entityId());
		KuroEntity kuro = e instanceof KuroEntity k ? k : null;
		Vec3 a = new Vec3(p.ax(), p.ay(), p.az());
		Vec3 b = new Vec3(p.bx(), p.by(), p.bz());
		var rnd = level.getRandom();
		switch (p.kind()) {
			case KuroFxPayload.TRAIL -> {
				if (kuro != null) kuro.addGhostLine(a, b, 11);
				double d = a.distanceTo(b);
				for (double s = 0; s < d; s += 0.35) {
					Vec3 q = a.lerp(b, s / Math.max(d, 1e-3));
					level.addParticle(DARK, q.x + rnd.nextGaussian() * 0.15, q.y + 0.3 + rnd.nextDouble() * 1.8, q.z + rnd.nextGaussian() * 0.15, 0, 0, 0);
					if (rnd.nextFloat() < 0.4F) level.addParticle(ParticleTypes.LARGE_SMOKE, q.x, q.y + 1.0 + rnd.nextDouble(), q.z, 0, 0.01, 0);
					if (rnd.nextFloat() < 0.5F) level.addParticle(ParticleTypes.CLOUD, q.x, q.y + 0.05, q.z, rnd.nextGaussian() * 0.03, 0.01, rnd.nextGaussian() * 0.03);
				}
			}
			case KuroFxPayload.SLASH -> {
				// cinq traînées argentées en arc (une par griffe)
				Vec3 dir = new Vec3(b.x, 0, b.z);
				if (dir.lengthSqr() < 1e-4) dir = new Vec3(1, 0, 0);
				dir = dir.normalize();
				double base = Math.atan2(dir.z, dir.x);
				double sweep = b.x * dir.x + b.z * dir.z >= 0 ? 1 : -1;
				for (int claw = 0; claw < 5; claw++) {
					double h = (claw - 2) * 0.16;
					for (int i = 0; i <= 16; i++) {
						double ang = base + sweep * Math.toRadians(-75 + i * (150.0 / 16));
						double r = 1.6 + claw * 0.05;
						double x = a.x - dir.x * 1.2 + Math.cos(ang) * r;
						double z = a.z - dir.z * 1.2 + Math.sin(ang) * r;
						level.addParticle(i % 3 == 0 ? ParticleTypes.END_ROD : SILVER, x, a.y + h + (i - 8) * 0.02, z, 0, 0, 0);
					}
				}
				level.addParticle(ParticleTypes.SWEEP_ATTACK, a.x, a.y, a.z, 0, 0, 0);
				for (int i = 0; i < 6; i++) level.addParticle(ParticleTypes.CRIT, a.x, a.y, a.z, rnd.nextGaussian() * 0.4, rnd.nextGaussian() * 0.2, rnd.nextGaussian() * 0.4);
			}
			case KuroFxPayload.CROSS -> {
				Vec3 dir = new Vec3(b.x, 0, b.z).normalize();
				Vec3 right = new Vec3(-dir.z, 0, dir.x);
				for (double s = -1.6; s <= 1.6; s += 0.07) {
					for (int sg = -1; sg <= 1; sg += 2) {
						Vec3 q = a.add(right.scale(s)).add(0, s * sg, 0);
						level.addParticle(Math.abs(s) < 1.2 ? ParticleTypes.END_ROD : SILVER, q.x, q.y, q.z, dir.x * 0.02, 0, dir.z * 0.02);
					}
				}
				for (int i = 0; i < 20; i++) level.addParticle(ParticleTypes.FIREWORK, a.x, a.y, a.z, rnd.nextGaussian() * 0.15, rnd.nextGaussian() * 0.15, rnd.nextGaussian() * 0.15);
			}
			case KuroFxPayload.SHOCKWAVE -> {
				double radius = b.x;
				int n = 72;
				for (int i = 0; i < n; i++) {
					double ang = i * Mth.TWO_PI / n;
					double cx = Math.cos(ang), cz = Math.sin(ang);
					level.addParticle(ParticleTypes.END_ROD, a.x + cx * 0.6, a.y + 0.3, a.z + cz * 0.6, cx * radius * 0.11, 0.01, cz * radius * 0.11);
					level.addParticle(ParticleTypes.CLOUD, a.x + cx, a.y + 0.1, a.z + cz, cx * radius * 0.07, 0.02, cz * radius * 0.07);
				}
			}
			case KuroFxPayload.ZONE -> {
				double radius = b.x;
				int n = (int) (radius * 10);
				for (int i = 0; i < n; i++) {
					double ang = i * Mth.TWO_PI / n;
					level.addParticle(RED, a.x + Math.cos(ang) * radius, a.y + 0.15, a.z + Math.sin(ang) * radius, 0, 0.02, 0);
				}
			}
			case KuroFxPayload.MARK -> {
				for (int i = 0; i < 14; i++) {
					double ang = i * Mth.TWO_PI / 14;
					level.addParticle(RED, a.x + Math.cos(ang) * 0.9, a.y + 0.1, a.z + Math.sin(ang) * 0.9, 0, 0.03, 0);
				}
				level.addParticle(ParticleTypes.CRIT, a.x, a.y + 0.3, a.z, 0, 0.2, 0);
			}
			case KuroFxPayload.SHAKE -> {
				var player = mc.player;
				if (player != null && player.position().distanceTo(a) < 24) WadoShake.start((int) b.y, (int) b.x);
			}
			case KuroFxPayload.GHOST -> {
				if (kuro != null) kuro.addGhost(a, (float) b.x, 16);
			}
			default -> {}
		}
	}
}
