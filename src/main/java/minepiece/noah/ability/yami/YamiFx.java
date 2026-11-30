package minepiece.noah.ability.yami;

import minepiece.noah.ability.zushi.ZushiFx;
import minepiece.noah.particle.ModParticles;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * Effets visuels du Yami Yami no Mi : ténèbres d'un noir profond aux reflets violets.
 * - particules dessinées pour le mod (ModParticles.YAMI_*, client : DarkParticle), envoyées par le serveur :
 *   YAMI_DARK (masse de ténèbres qui gonfle puis s'efface), YAMI_CHARGE (aspirée vers un point), YAMI_SPARK (éclat violet) ;
 * - modèles 3D temporaires (ZushiDisplay) : tourbillon du Kurouzu, flaque de ténèbres au sol (aura), débris de Liberation ;
 * - secousse de caméra (ZushiFx.shake).
 * Les particules qui naissent tout près des yeux du lanceur ne lui sont pas envoyées (vue dégagée à la 1re personne).
 * Réglages communs : densité des particules et secousse (config/minepiece-zushi.json).
 */
final class YamiFx {
	private static final double NEAR_EYE_SQ = 2.2 * 2.2;
	private static ServerPlayer caster;

	private YamiFx() {}

	/** Les effets qui suivent appartiennent à ce joueur (null : à personne). */
	static void caster(ServerPlayer p) {
		caster = p;
	}

	// ------------------------------------------------------------------ particules

	private static void send(ServerLevel level, ParticleOptions type, boolean far, double x, double y, double z, int count,
			double dx, double dy, double dz, double speed) {
		send(level, type, far, x, y, z, count, dx, dy, dz, speed, NEAR_EYE_SQ);
	}

	/** nearEyeSq : en dessous de cette distance (au carré) aux yeux du lanceur, il ne reçoit pas la particule. */
	private static void send(ServerLevel level, ParticleOptions type, boolean far, double x, double y, double z, int count,
			double dx, double dy, double dz, double speed, double nearEyeSq) {
		ServerPlayer c = caster;
		if (c == null || YamiAbilities.spectatorView || c.level() != level || c.getEyePosition().distanceToSqr(x, y, z) >= nearEyeSq) {
			level.sendParticles(type, false, far, x, y, z, count, dx, dy, dz, speed);
			return;
		}
		for (ServerPlayer viewer : level.players()) {
			if (viewer != c) {
				level.sendParticles(viewer, type, false, far, x, y, z, count, dx, dy, dz, speed);
			}
		}
	}

	private static void sendN(ServerLevel level, ParticleOptions type, boolean far, Vec3 at, int count, double dx, double dy,
			double dz, double speed) {
		int n = ZushiFx.n(count);
		if (n > 0) {
			send(level, type, far, at.x, at.y, at.z, n, dx, dy, dz, speed);
		}
	}

	/** Masse de ténèbres (nuage noir qui gonfle lentement). */
	static void dark(ServerLevel level, Vec3 at, int count, double spread, double speed, boolean far) {
		sendN(level, ModParticles.YAMI_DARK, far, at, count, spread, spread, spread, speed);
	}

	/** Masse de ténèbres étalée (horizontal / vertical différents). */
	static void darkFlat(ServerLevel level, Vec3 at, int count, double spreadH, double spreadV, double speed, boolean far) {
		sendN(level, ModParticles.YAMI_DARK, far, at, count, spreadH, spreadV, spreadH, speed);
	}

	/** Éclats violets. */
	static void spark(ServerLevel level, Vec3 at, int count, double spread, double speed, boolean far) {
		sendN(level, ModParticles.YAMI_SPARK, far, at, count, spread, spread, spread, speed);
	}

	/** Flammes noires qui montent (ténèbres qui s'échappent du corps). */
	static void flame(ServerLevel level, Vec3 at, int count, double spread, boolean far) {
		RandomSource r = level.getRandom();
		for (int i = 0, n = ZushiFx.n(count); i < n; i++) {
			Vec3 p = at.add((r.nextDouble() - 0.5) * 2 * spread, (r.nextDouble() - 0.5) * spread, (r.nextDouble() - 0.5) * 2 * spread);
			Vec3 v = new Vec3((r.nextDouble() - 0.5) * 0.02, 0.03 + r.nextDouble() * 0.03, (r.nextDouble() - 0.5) * 0.02);
			send(level, ModParticles.YAMI_FLAME, far, p.x, p.y, p.z, 0, v.x, v.y, v.z, 1.0);
		}
	}

	/**
	 * Le bras droit du lanceur couvert de ténèbres : flammes noires le long du bras, de la main (fraction 1) à l'épaule
	 * (fraction 0), sur la partie couverte (from..1). Le lanceur les voit aussi, sauf tout près de ses yeux (1re personne).
	 */
	static void armFlames(ServerLevel level, Vec3 shoulder, Vec3 hand, double from, int count) {
		RandomSource r = level.getRandom();
		for (int i = 0, n = ZushiFx.n(count); i < n; i++) {
			double f = from + (1.0 - from) * r.nextDouble();
			Vec3 p = shoulder.add(hand.subtract(shoulder).scale(f)).add((r.nextDouble() - 0.5) * 0.22, (r.nextDouble() - 0.5) * 0.16, (r.nextDouble() - 0.5) * 0.22);
			Vec3 v = new Vec3((r.nextDouble() - 0.5) * 0.02, 0.035 + r.nextDouble() * 0.035, (r.nextDouble() - 0.5) * 0.02);
			send(level, r.nextInt(4) == 0 ? ModParticles.YAMI_SPARK : ModParticles.YAMI_FLAME, false, p.x, p.y, p.z, 0, v.x, v.y, v.z, 1.0, 0.75 * 0.75);
		}
	}

	/** Une particule avec une vitesse précise. */
	static void velocity(ServerLevel level, ParticleOptions type, Vec3 at, Vec3 v, boolean far) {
		send(level, type, far, at.x, at.y, at.z, 0, v.x, v.y, v.z, 1.0);
	}

	/** Ténèbres aspirées vers "to" depuis une sphère de rayon "radius" (charge des techniques). */
	static void charge(ServerLevel level, Vec3 to, double radius, int count, boolean far) {
		RandomSource r = level.getRandom();
		for (int i = 0, n = ZushiFx.n(count); i < n; i++) {
			Vec3 off = new Vec3(r.nextDouble() - 0.5, (r.nextDouble() - 0.5) * 0.8, r.nextDouble() - 0.5).normalize()
					.scale(radius * (0.6 + r.nextDouble() * 0.4));
			velocity(level, ModParticles.YAMI_CHARGE, to, off, far);
		}
	}

	/** Cercle de particules (vy : vitesse verticale, outward : vitesse vers l'extérieur, négative = vers le centre). */
	static void circle(ServerLevel level, ParticleOptions type, Vec3 c, double radius, int count, double vy, double outward, boolean far) {
		RandomSource r = level.getRandom();
		int total = ZushiFx.n(count);
		for (int i = 0; i < total; i++) {
			double a = (i + r.nextDouble() * 0.5) / total * Math.PI * 2.0;
			double cos = Math.cos(a), sin = Math.sin(a);
			velocity(level, type, c.add(cos * radius, 0, sin * radius), new Vec3(cos * outward, vy, sin * outward), far);
		}
	}

	/**
	 * Tourbillon : particules en spirale qui tournent autour de "c" en se rapprochant du centre (vortex de ténèbres).
	 * La vitesse donnée à chaque particule est tangentielle + vers le centre ; "phase" fait tourner le motif.
	 */
	static void vortex(ServerLevel level, Vec3 c, double radius, double height, int count, double phase, boolean far) {
		RandomSource r = level.getRandom();
		int total = ZushiFx.n(count);
		for (int i = 0; i < total; i++) {
			double a = phase + i * (Math.PI * 2.0 / Math.max(1, total)) + r.nextDouble() * 0.3;
			double rad = radius * (0.35 + r.nextDouble() * 0.65);
			double cos = Math.cos(a), sin = Math.sin(a);
			Vec3 at = c.add(cos * rad, (r.nextDouble() - 0.5) * height, sin * rad);
			Vec3 v = new Vec3(-sin * 0.16 - cos * 0.07, 0.0, cos * 0.16 - sin * 0.07).scale(Math.max(0.6, rad / Math.max(1.0, radius)) * 1.6);
			velocity(level, r.nextInt(3) == 0 ? ModParticles.YAMI_SPARK : ModParticles.YAMI_DARK, at, v, far);
		}
	}

	/** Particules le long du segment a -> b, une tous les "step" blocs. */
	static void line(ServerLevel level, ParticleOptions type, Vec3 a, Vec3 b, double step, double spread) {
		Vec3 d = b.subtract(a);
		int n = Math.max(1, (int) Math.ceil(d.length() / step));
		for (int i = 0; i <= n; i++) {
			Vec3 p = a.add(d.scale(i / (double) n));
			sendN(level, type, false, p, 1, spread, spread, spread, 0.004);
		}
	}

	/** Spirale de ténèbres enroulée autour du segment a -> b (vortex du Kurouzu). */
	static void helix(ServerLevel level, Vec3 a, Vec3 b, double radius, int age, int points) {
		Vec3 d = b.subtract(a);
		double len = d.length();
		if (len < 1.0E-4) {
			return;
		}
		Vec3 f = d.scale(1.0 / len);
		Vec3 up = Math.abs(f.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
		Vec3 s = f.cross(up).normalize();
		Vec3 u = s.cross(f).normalize();
		int n = Math.max(2, points);
		for (int k = 0; k < 2; k++) {
			for (int i = 0; i <= n; i++) {
				double t = i / (double) n;
				double ang = age * 0.55 + t * len * 1.4 + k * Math.PI;
				double rr = radius * (0.4 + 0.6 * t);
				Vec3 p = a.add(d.scale(t)).add(s.scale(Math.cos(ang) * rr)).add(u.scale(Math.sin(ang) * rr));
				sendN(level, k == 0 ? ModParticles.YAMI_DARK : ModParticles.YAMI_SPARK, false, p, 1, 0.04, 0.04, 0.04, 0.003);
			}
		}
	}

	/** Le fruit d'un joueur est scellé : les ténèbres jaillissent puis l'enserrent. */
	static void sealBurst(ServerLevel level, ServerPlayer p) {
		Vec3 c = YamiSeal.chest(p);
		RandomSource r = level.getRandom();
		for (int i = 0, n = ZushiFx.n(18); i < n; i++) {
			Vec3 v = new Vec3(r.nextDouble() - 0.5, r.nextDouble() * 0.6 - 0.2, r.nextDouble() - 0.5).normalize().scale(0.18);
			velocity(level, ModParticles.YAMI_DARK, c, v, false);
		}
		spark(level, c, 10, 0.4, 0.06, false);
		circle(level, ModParticles.YAMI_SPARK, p.position().add(0, 0.1, 0), 0.9, 14, 0.02, -0.03, false);
	}

	/** Chaînes de ténèbres qui tournent autour d'un joueur scellé. */
	static void sealAura(ServerLevel level, ServerPlayer p, int phase) {
		double h = p.getBbHeight();
		for (int k = 0; k < 2; k++) {
			double a = phase * 0.32 + k * Math.PI;
			double y = p.getY() + h * (0.2 + 0.6 * ((phase / 40.0 + k * 0.5) % 1.0));
			Vec3 at = new Vec3(p.getX() + Math.cos(a) * 0.55, y, p.getZ() + Math.sin(a) * 0.55);
			velocity(level, ModParticles.YAMI_DARK, at, new Vec3(0, 0.005, 0), false);
			velocity(level, ModParticles.YAMI_SPARK, at, new Vec3(0, 0.01, 0), false);
		}
	}

	// ------------------------------------------------------------------ son, secousse

	static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch);
	}

	static void shake(ServerLevel level, Vec3 center, double range, int intensity, int ticks) {
		ZushiFx.shake(level, center, range, intensity, ticks);
	}
}
