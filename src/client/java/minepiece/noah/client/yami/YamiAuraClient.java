package minepiece.noah.client.yami;

import java.util.HashMap;
import java.util.Map;

import minepiece.noah.data.ModAttachments;
import minepiece.noah.particle.ModParticles;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * Aura de ténèbres du Yami Yami no Mi, dessinée par chaque client (voir ability/yami/YamiAura) : pendant une technique,
 * une fumée noire en lobes s'élève autour du corps du joueur et monte en colonne au-dessus de sa tête, avec quelques
 * flammes noires ; une bouffée jaillit quand l'aura s'allume, elle s'éteint en douceur.
 * Le joueur local à la 1re personne ne reçoit pas les volutes nées tout près de sa caméra (vue dégagée) : il voit la
 * fumée monter autour de lui. Une émission par tick de JEU (rien pendant /tick freeze), moins dense de loin.
 */
public final class YamiAuraClient {
	/** Fin d'aura vue au tick précédent, par entité (détecte l'allumage pour la bouffée). */
	private static final Map<Integer, Long> SEEN = new HashMap<>();
	private static long lastTime = Long.MIN_VALUE;

	private YamiAuraClient() {}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(YamiAuraClient::tick);
	}

	private static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null || mc.player == null) {
			SEEN.clear();
			lastTime = Long.MIN_VALUE;
			return;
		}
		long now = level.getGameTime();
		if (now == lastTime) {
			return;   // monde figé (ou même tick) : pas de nouvelle fumée
		}
		int steps = lastTime == Long.MIN_VALUE ? 1 : (int) Math.max(1, Math.min(3, now - lastTime));
		lastTime = now;
		Vec3 cam = mc.gameRenderer.mainCamera().position();
		for (AbstractClientPlayer p : level.players()) {
			Long end = p.getAttached(ModAttachments.YAMI_AURA);
			if (end == null || end <= now || p.isInvisible() || p.isSpectator()) {
				SEEN.remove(p.getId());
				continue;
			}
			boolean start = !SEEN.containsKey(p.getId());
			SEEN.put(p.getId(), end);
			double dist = p.position().distanceTo(cam);
			if (dist > 96.0) {
				continue;
			}
			float fade = Math.min(1.0F, (end - now) / 16.0F);
			float lod = dist > 40.0 ? 0.5F : 1.0F;
			// joueur local : à la 1re personne, rien ne naît collé à la caméra ; à la 3e personne, rien entre la caméra et
			// lui (la fumée monte derrière lui, là où se trouve la caméra de dos)
			View view = p == mc.player ? new View(cam, p.getEyePosition(), mc.options.getCameraType().isFirstPerson()) : null;
			if (view != null && !view.firstPerson) {
				fade *= 0.7F;
			}
			for (int s = 0; s < steps; s++) {
				emit(level, p, fade * lod, start && s == 0, view);
			}
		}
	}

	private static void emit(ClientLevel level, AbstractClientPlayer p, float k, boolean start, View self) {
		RandomSource r = level.getRandom();
		double h = p.getBbHeight();
		Vec3 base = p.position();
		// la fumée s'élève surtout DERRIÈRE le joueur et sur ses côtés (son corps reste visible de face), puis en
		// colonne au-dessus de lui, comme Barbe Noire dans l'animé
		double yaw = Math.toRadians(p.yBodyRot);
		double backAngle = Math.atan2(-Math.cos(yaw), Math.sin(yaw));   // angle (x, z) de la direction « derrière »
		Vec3 back = new Vec3(Math.sin(yaw), 0, -Math.cos(yaw));
		if (start) {
			// l'aura s'allume : bouffée de fumée noire qui jaillit du dos et des épaules
			for (int i = 0; i < 12; i++) {
				double a = backAngle + (r.nextDouble() - 0.5) * 3.6;
				Vec3 at = base.add(Math.cos(a) * 0.5, 0.3 + r.nextDouble() * h, Math.sin(a) * 0.5);
				Vec3 v = new Vec3(Math.cos(a) * (0.07 + r.nextDouble() * 0.07), 0.07 + r.nextDouble() * 0.08, Math.sin(a) * (0.07 + r.nextDouble() * 0.07));
				add(level, ModParticles.YAMI_SMOKE, at, v, self);
			}
		}
		// volutes qui montent du dos et des côtés
		int body = Math.round(1.5F * k + r.nextFloat() * 0.5F);
		for (int i = 0; i < body; i++) {
			double a = backAngle + (r.nextDouble() - 0.5) * 3.4, rad = 0.55 + r.nextDouble() * 0.45;
			Vec3 at = base.add(Math.cos(a) * rad, 0.15 + r.nextDouble() * h, Math.sin(a) * rad);
			Vec3 v = new Vec3(Math.cos(a) * 0.015, 0.08 + r.nextDouble() * 0.05, Math.sin(a) * 0.015).add(back.scale(0.01));
			add(level, ModParticles.YAMI_SMOKE, at, v, self);
		}
		// colonne : part des épaules, derrière la tête, et monte haut au-dessus du joueur
		int column = k > 0.3F ? 2 : r.nextFloat() < k * 3.0F ? 1 : 0;
		for (int i = 0; i < column; i++) {
			Vec3 at = base.add(back.scale(0.35)).add((r.nextDouble() - 0.5) * 0.9, h * 0.75 + r.nextDouble() * 0.7, (r.nextDouble() - 0.5) * 0.9);
			Vec3 v = new Vec3((r.nextDouble() - 0.5) * 0.025, 0.16 + r.nextDouble() * 0.08, (r.nextDouble() - 0.5) * 0.025).add(back.scale(0.012));
			add(level, ModParticles.YAMI_SMOKE, at, v, self);
		}
		// gouttes de ténèbres qui tombent du corps dans la flaque au sol
		if (r.nextFloat() < 0.6F * k) {
			double a = r.nextDouble() * Math.PI * 2.0;
			Vec3 at = base.add(Math.cos(a) * 0.38, 0.6 + r.nextDouble() * h * 0.5, Math.sin(a) * 0.38);
			add(level, ModParticles.YAMI_DARK, at, new Vec3(0, -0.12, 0), self);
		}
		// quelques flammes noires qui s'échappent du corps
		if (r.nextFloat() < 0.5F * k) {
			double a = backAngle + (r.nextDouble() - 0.5) * 4.0;
			Vec3 at = base.add(Math.cos(a) * 0.4, 0.3 + r.nextDouble() * h * 0.8, Math.sin(a) * 0.4);
			add(level, ModParticles.YAMI_FLAME, at, new Vec3(0, 0.05, 0), self);
		}
	}

	/** Vue du joueur local (null pour les autres joueurs). */
	private record View(Vec3 cam, Vec3 eye, boolean firstPerson) {}

	private static void add(ClientLevel level, net.minecraft.core.particles.SimpleParticleType type, Vec3 at, Vec3 v, View self) {
		if (self != null) {
			if (self.firstPerson()) {
				if (at.distanceToSqr(self.cam()) < 1.7 * 1.7) {
					return;   // vue dégagée à la 1re personne
				}
			} else if (at.distanceToSqr(self.cam()) < 3.0 * 3.0 || segmentDist(at, self.cam(), self.eye()) < 1.4) {
				return;   // 3e personne : rien entre la caméra et le joueur
			}
		}
		level.addParticle(type, at.x, at.y, at.z, v.x, v.y, v.z);
	}

	/** Distance du point p au segment [a, b]. */
	private static double segmentDist(Vec3 p, Vec3 a, Vec3 b) {
		Vec3 ab = b.subtract(a);
		double len2 = ab.lengthSqr();
		double t = len2 < 1.0E-6 ? 0.0 : Math.max(0.0, Math.min(1.0, p.subtract(a).dot(ab) / len2));
		return p.distanceTo(a.add(ab.scale(t)));
	}
}
