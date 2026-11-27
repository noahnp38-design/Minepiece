package minepiece.noah.ability.moku;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import minepiece.noah.ability.zushi.ZushiDisplay;
import minepiece.noah.ability.zushi.ZushiFx;
import minepiece.noah.particle.ModParticles;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Effets visuels du Moku Moku no Mi, dans l'esprit du Goro Goro no Mi :
 * - particules de fumée dessinées pour le mod (ModParticles.MOKU_*, client : SmokeParticle), envoyées par le serveur ;
 * - modèles 3D temporaires (item_display, voir ZushiDisplay) : bouffées de fumée enchaînées (bras, corps des serpents,
 *   queue de propulsion), poing, têtes de serpent, nuages du White Out, ondes de fumée au sol ;
 * - secousse de caméra (ZushiFx.shake).
 * Réglages communs : densité des particules, secousse et nombre de modèles 3D (config/minepiece-zushi.json).
 * Les modèles temporaires sont comptés ici (TEMP) et avancent avec le monde (rien ne bouge pendant /tick freeze).
 */
final class MokuFx {
	private static final String[] PUFFS = {"moku_puff_a", "moku_puff_b", "moku_puff_c"};
	private static final String[] CLOUDS = {"moku_cloud_a", "moku_cloud_b", "moku_cloud_c"};

	/** Distance (au carré) aux yeux du lanceur en dessous de laquelle il ne reçoit pas la particule. */
	private static final double NEAR_EYE_SQ = 2.5 * 2.5;
	/** Lanceur des effets en cours (voir caster). */
	private static ServerPlayer caster;

	private MokuFx() {}

	/**
	 * Les effets qui suivent appartiennent à ce joueur (null : à personne). Les particules qui naissent tout près de ses
	 * yeux (main, bras, buste) ne lui sont pas envoyées : à la 1re personne elles couvriraient tout l'écran. Les autres
	 * joueurs reçoivent tout (même principe que GoroFx.spare).
	 */
	static void caster(ServerPlayer p) {
		caster = p;
	}

	// ------------------------------------------------------------------ particules

	/** Envoi d'un paquet de particules (count déjà ajusté par la densité), sans celles qui gêneraient le lanceur. */
	private static void send(ServerLevel level, ParticleOptions type, boolean far, double x, double y, double z, int count,
			double dx, double dy, double dz, double speed) {
		ServerPlayer c = caster;
		if (c == null || MokuAbilities.spectatorView || c.level() != level || c.getEyePosition().distanceToSqr(x, y, z) >= NEAR_EYE_SQ) {
			level.sendParticles(type, false, far, x, y, z, count, dx, dy, dz, speed);
			return;
		}
		for (ServerPlayer viewer : level.players()) {
			if (viewer != c) {
				level.sendParticles(viewer, type, false, far, x, y, z, count, dx, dy, dz, speed);
			}
		}
	}

	private static void sendN(ServerLevel level, ParticleOptions type, boolean far, Vec3 at, int count, double dx, double dy, double dz,
			double speed) {
		int n = ZushiFx.n(count);
		if (n > 0) {
			send(level, type, far, at.x, at.y, at.z, n, dx, dy, dz, speed);
		}
	}

	static void smoke(ServerLevel level, Vec3 at, int count, double spread, double speed) {
		sendN(level, ModParticles.MOKU_SMOKE, false, at, count, spread, spread, spread, speed);
	}

	static void smokeFar(ServerLevel level, Vec3 at, int count, double spreadH, double spreadV, double speed) {
		sendN(level, ModParticles.MOKU_SMOKE, true, at, count, spreadH, spreadV, spreadH, speed);
	}

	static void trail(ServerLevel level, Vec3 at, int count, double spread) {
		sendN(level, ModParticles.MOKU_TRAIL, false, at, count, spread, spread, spread, 0.01);
	}

	static void puff(ServerLevel level, Vec3 at, int count, double spread, double speed) {
		sendN(level, ModParticles.MOKU_PUFF, false, at, count, spread, spread, spread, speed);
	}

	/** Paquet de particules d'un type quelconque (densité et lanceur pris en compte). */
	static void spread(ServerLevel level, ParticleOptions type, Vec3 at, int count, double spread, double speed, boolean far) {
		sendN(level, type, far, at, count, spread, spread, spread, speed);
	}

	/** Une particule avec une vitesse précise. */
	static void velocity(ServerLevel level, ParticleOptions type, Vec3 at, Vec3 v, boolean far) {
		send(level, type, far, at.x, at.y, at.z, 0, v.x, v.y, v.z, 1.0);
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

	/** Bouffées projetées dans toutes les directions depuis un point (impacts, éruptions). */
	static void burst(ServerLevel level, Vec3 at, int count, double speed, boolean far) {
		RandomSource r = level.getRandom();
		for (int i = 0, n = ZushiFx.n(count); i < n; i++) {
			Vec3 v = new Vec3(r.nextDouble() - 0.5, r.nextDouble() * 0.7 - 0.2, r.nextDouble() - 0.5).normalize()
					.scale(speed * (0.5 + r.nextDouble() * 0.6));
			velocity(level, ModParticles.MOKU_PUFF, at, v, far);
		}
	}

	/** Fumée aspirée vers "to" depuis une sphère de rayon "radius" (charge des techniques). */
	static void charge(ServerLevel level, Vec3 to, double radius, int count, boolean far) {
		RandomSource r = level.getRandom();
		for (int i = 0, n = ZushiFx.n(count); i < n; i++) {
			Vec3 off = new Vec3(r.nextDouble() - 0.5, (r.nextDouble() - 0.5) * 0.8, r.nextDouble() - 0.5).normalize()
					.scale(radius * (0.6 + r.nextDouble() * 0.4));
			velocity(level, ModParticles.MOKU_CHARGE, to, off, far);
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

	/** Volutes enroulées en hélice autour du segment a -> b (fumée qui s'enroule autour d'un bras). */
	static void helix(ServerLevel level, Vec3 a, Vec3 b, double radius, int age, int points) {
		Vec3 axis = b.subtract(a);
		double len = axis.length();
		if (len < 1.0E-4) {
			return;
		}
		Vec3 dir = axis.scale(1.0 / len);
		Vec3 u = Math.abs(dir.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
		u = u.subtract(dir.scale(u.dot(dir))).normalize();
		Vec3 w = dir.cross(u);
		for (int i = 0; i < points; i++) {
			double t = (i + 0.5) / points;
			double ang = age * 0.9 + t * Math.PI * 4.0;
			Vec3 p = a.add(axis.scale(t)).add(u.scale(Math.cos(ang) * radius)).add(w.scale(Math.sin(ang) * radius));
			velocity(level, ModParticles.MOKU_WISP, p, dir.scale(0.02), false);
		}
	}

	/** Fumée enroulée autour d'une entité : spirale à deux brins qui tourne avec le temps. */
	static void coil(ServerLevel level, LivingEntity e, int age, int points) {
		double r = e.getBbWidth() * 0.75 + 0.25;
		double h = e.getBbHeight();
		for (int k = 0; k < 2; k++) {
			for (int i = 0; i < points; i++) {
				double t = (i + 0.5) / points;
				double a = age * 0.45 + k * Math.PI + t * Math.PI * 3.0;
				Vec3 p = new Vec3(e.getX() + Math.cos(a) * r, e.getY() + 0.1 + t * h * 0.95, e.getZ() + Math.sin(a) * r);
				velocity(level, ModParticles.MOKU_TRAIL, p, new Vec3(-Math.sin(a) * 0.03, 0.01, Math.cos(a) * 0.03), false);
			}
		}
	}

	/** Centre du corps d'une entité. */
	static Vec3 center(LivingEntity e) {
		return e.position().add(0, e.getBbHeight() * 0.5, 0);
	}

	static void sound(ServerLevel level, Vec3 at, SoundEvent s, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, volume, pitch);
	}

	static void shake(ServerLevel level, Vec3 at, double range, int intensity, int ticks) {
		ZushiFx.shake(level, at, range, intensity, ticks);
	}

	static float yawOf(Vec3 d) {
		return (float) Math.toDegrees(Math.atan2(-d.x, d.z));
	}

	static float pitchOf(Vec3 d) {
		double len = d.length();
		return len < 1.0E-6 ? 0.0F : (float) Math.toDegrees(-Math.asin(Math.max(-1.0, Math.min(1.0, d.y / len))));
	}

	// ------------------------------------------------------------------ modèles 3D

	/** Bouffée de fumée 3D (une des trois formes au hasard), orientée au hasard. */
	static ZushiDisplay puffModel(ServerLevel level, Vec3 pos, double scale, int teleportTicks) {
		RandomSource r = level.getRandom();
		return ZushiDisplay.create(level, PUFFS[r.nextInt(PUFFS.length)], pos, r.nextFloat() * 360.0F, (r.nextFloat() - 0.5F) * 60.0F,
				scale, 0.0, teleportTicks, 1.5F, false);
	}

	static ZushiDisplay model(ServerLevel level, String name, Vec3 pos, float yaw, float pitch, double scale, int teleportTicks) {
		return ZushiDisplay.create(level, name, pos, yaw, pitch, scale, 0.0, teleportTicks, 2.0F, false);
	}

	static ZushiDisplay cloudModel(ServerLevel level, Vec3 pos, double scale, int teleportTicks) {
		RandomSource r = level.getRandom();
		return ZushiDisplay.create(level, CLOUDS[r.nextInt(CLOUDS.length)], pos, r.nextFloat() * 360.0F, 0.0F, scale, 0.0,
				teleportTicks, 3.0F, false);
	}

	/**
	 * Onde de fumée : anneau à plat qui s'élargit de startScale à endScale en "ticks" ticks puis disparaît.
	 * L'anneau mesure 3 blocs de diamètre à l'échelle 1. pitch = 90 : anneau vertical, face à la direction yaw.
	 */
	static void ring(ServerLevel level, Vec3 pos, float yaw, float pitch, double startScale, double endScale, int ticks) {
		ZushiDisplay d = ZushiDisplay.create(level, "moku_ring", pos, yaw, pitch, startScale, 0.0, 1, 3.0F, false);
		if (d.isActive()) {
			after(1, () -> d.scaleTo(endScale, 0.0, ticks));
			temporary(d, ticks + 2);
		}
	}

	/** Chaîne de bouffées 3D qui suit une liste de points (bras, corps d'un serpent, queue de propulsion). */
	static final class Chain {
		private final ServerLevel level;
		private final List<ZushiDisplay> parts = new ArrayList<>();
		private final List<Double> scales = new ArrayList<>();
		private final int max;

		Chain(ServerLevel level, int max) {
			this.level = level;
			this.max = max;
		}

		/** Place les bouffées sur les points (scale(i) : taille de la bouffée i) ; ajoute ou retire des bouffées au besoin. */
		void update(List<Vec3> points, java.util.function.IntToDoubleFunction scale) {
			int want = Math.min(max, points.size());
			while (parts.size() < want) {
				int i = parts.size();
				double s = scale.applyAsDouble(i);
				parts.add(puffModel(level, points.get(i), s, 2));
				scales.add(s);
			}
			while (parts.size() > want) {
				int i = parts.size() - 1;
				ZushiDisplay d = parts.remove(i);
				scales.remove(i);
				Vec3 p = d.entity() != null ? d.entity().position() : null;
				d.remove();
				if (p != null) {
					puff(level, p, 2, 0.15, 0.02);
				}
			}
			for (int i = 0; i < parts.size(); i++) {
				ZushiDisplay d = parts.get(i);
				float yaw = (float) (level.getGameTime() * 6 + i * 47) % 360.0F;
				d.move(points.get(i), yaw, 0.0F);
			}
		}

		int size() {
			return parts.size();
		}

		/** Toutes les bouffées éclatent en fumée et disparaissent. */
		void burst() {
			for (ZushiDisplay d : parts) {
				if (d.entity() != null) {
					Vec3 p = d.entity().position();
					puff(level, p, 3, 0.25, 0.04);
					smoke(level, p, 1, 0.2, 0.01);
				}
				d.remove();
			}
			parts.clear();
			scales.clear();
		}

		/** Les bouffées se dissipent doucement (rétrécissent puis disparaissent). */
		void dissolve(int ticks) {
			for (ZushiDisplay d : parts) {
				d.scaleTo(0.0, 0.0, ticks);
				temporary(d, ticks);
			}
			parts.clear();
			scales.clear();
		}

		void remove() {
			for (ZushiDisplay d : parts) {
				d.remove();
			}
			parts.clear();
			scales.clear();
		}
	}

	// ------------------------------------------------------------------ minuteries (avancent avec le monde)

	private record Timed(ZushiDisplay display, int[] left) {}

	private record After(Runnable task, int[] left) {}

	private static final List<Timed> TEMP = new ArrayList<>();
	private static final List<After> AFTER = new ArrayList<>();

	/** Supprime le modèle dans "ticks" ticks. */
	static void temporary(ZushiDisplay d, int ticks) {
		TEMP.add(new Timed(d, new int[] {ticks}));
	}

	/** Exécute la tâche dans "ticks" ticks. */
	static void after(int ticks, Runnable task) {
		AFTER.add(new After(task, new int[] {ticks}));
	}

	static void tick() {
		for (Iterator<Timed> it = TEMP.iterator(); it.hasNext();) {
			Timed t = it.next();
			if (--t.left()[0] <= 0) {
				t.display().remove();
				it.remove();
			}
		}
		if (!AFTER.isEmpty()) {
			List<After> due = new ArrayList<>();
			for (Iterator<After> it = AFTER.iterator(); it.hasNext();) {
				After a = it.next();
				if (--a.left()[0] <= 0) {
					due.add(a);
					it.remove();
				}
			}
			for (After a : due) {
				a.task().run();
			}
		}
	}

	static void cleanupAll() {
		for (Timed t : TEMP) {
			t.display().remove();
		}
		TEMP.clear();
		AFTER.clear();
	}
}
