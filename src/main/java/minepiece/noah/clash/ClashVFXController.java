package minepiece.noah.clash;

import minepiece.noah.ability.goro.GoroFx;
import minepiece.noah.ability.zushi.ZushiDisplay;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Effets visuels et sonores des clashs dans le MONDE (serveur ; particules et modèles 3D synchronisés à tous les joueurs).
 *
 * Au contact, les deux attaques FUSIONNENT en une seule sphère en SURCHARGE (voir ClashSession.layout) : leurs modèles
 * s'interpénètrent au même centre ; autour, un noyau blanc (fx/clash_core) qui bat comme un cœur, les anneaux des deux
 * éléments (anneau électrique du Raigo, anneau de feu de l'Entei) qui orbitent sur des axes croisés, des micro-explosions
 * à la surface, des décharges (éclairs, jets de flammes) qui jaillissent de plus en plus vite, des ondes de pression
 * (fx/clash_ring) qui partent dans toutes les directions. Tout s'accélère avec la surcharge ; la couleur du côté qui
 * domine le QTE prend le dessus. Fin : surcharge finale puis explosion orientée vers le perdant (victoire) ou explosion
 * géante des deux éléments (égalité).
 *
 * LOD : au-delà de lodDistance du spectateur le plus proche, moins de particules ; personne à portée = rien d'envoyé.
 * Les effets d'écran (flash blanc, secousse) sont côté client : ClashClientFx.
 */
public final class ClashVFXController {
	/** Rayon du modèle clash_core à l'échelle 1 (copie de goro_sphere_core). */
	private static final double CORE_R = 0.72;
	/** Demi-largeur du modèle clash_ring à l'échelle 1 (plan de 48 unités). */
	private static final double RING_R = 1.4;

	private ClashVFXController() {}

	/** Effets persistants d'une session : noyau, second noyau (surcharge finale), anneaux orbitaux des deux éléments. */
	static final class SessionFx {
		ZushiDisplay core;
		ZushiDisplay coreB;
		final ZushiDisplay[] rings = new ZushiDisplay[2];
		double fxMul = 1.0;
		long fxTick = Long.MIN_VALUE;
		long nextBurst;
	}

	// ------------------------------------------------------------------ utilitaires

	/** Multiplicateur de particules (réglage + LOD), recalculé une fois par tick. */
	static double fx(ClashSession s) {
		long now = s.level.getGameTime();
		if (s.fx.fxTick == now) {
			return s.fx.fxMul;
		}
		ClashConfig c = ClashConfig.get();
		double best = Double.MAX_VALUE;
		for (ServerPlayer p : s.level.players()) {
			best = Math.min(best, p.position().distanceToSqr(s.contact));
		}
		double d = Math.sqrt(best);
		double mul = d > c.syncRange ? 0.0 : d > c.lodDistance ? 0.45 : 1.0;
		s.fx.fxMul = mul * c.particleDensity;
		s.fx.fxTick = now;
		return s.fx.fxMul;
	}

	private static float yaw(Vec3 d) {
		return (float) Math.toDegrees(Math.atan2(-d.x, d.z));
	}

	private static float pitch(Vec3 d) {
		return (float) Math.toDegrees(-Math.asin(Math.max(-1.0, Math.min(1.0, d.y))));
	}

	private static Vec3 randomDir(RandomSource r) {
		Vec3 d = new Vec3(r.nextDouble() - 0.5, r.nextDouble() - 0.5, r.nextDouble() - 0.5);
		return d.lengthSqr() < 1.0E-6 ? new Vec3(0, 1, 0) : d.normalize();
	}

	/** Anneau de pression perpendiculaire à "axis", qui s'étend puis disparaît. */
	private static void ring(ServerLevel level, Vec3 at, Vec3 axis, double from, double to, int ticks) {
		ZushiDisplay r = ZushiDisplay.create(level, "clash_ring", at, yaw(axis), pitch(axis), from / RING_R, 0.0, 1, 8.0F, true);
		r.scaleTo(to / RING_R, 0.0, ticks);
		GoroFx.temporary(r, ticks + 1);
	}

	/** Boule de lumière blanche qui gonfle puis s'éteint. */
	private static void flash(ServerLevel level, Vec3 at, double from, double to, int ticks) {
		ZushiDisplay f = ZushiDisplay.create(level, "clash_core", at, 0.0F, 0.0F, from / CORE_R, 0.0, 1, 8.0F, true);
		f.setTransform(0.2, 1, 0.1, 50, to / CORE_R, 0.0, ticks);
		GoroFx.temporary(f, ticks + 2);
	}

	private static double radius(ClashSession s, int i) {
		return s.radii[i] * s.scales[i];
	}

	private static boolean pair(ClashSession s, ClashElement a, ClashElement b) {
		ClashElement x = s.attacks[0].profile().element, y = s.attacks[1].profile().element;
		return (x == a && y == b) || (x == b && y == a);
	}

	/** Côté tiré au sort, pondéré par la domination (le côté qui gagne fait plus d'effets). */
	private static int weightedSide(ClashSession s, RandomSource r) {
		double pA = 0.5 + 0.4 * s.balance();
		return r.nextDouble() < pA ? 0 : 1;
	}

	private static void dust(ServerLevel level, int color, float size, Vec3 c, int count, double spread, double speed) {
		if (count > 0) {
			level.sendParticles(new DustParticleOptions(color, size), false, true, c.x, c.y, c.z, count, spread, spread, spread, speed);
		}
	}

	// ------------------------------------------------------------------ impact

	/** Contact : flash blanc, onde de choc, gerbes des deux éléments, son puissant ; la fusion commence. */
	static void impact(ClashSession s) {
		ServerLevel level = s.level;
		double fx = fx(s);
		double rr = s.radii[0] + s.radii[1];
		flash(level, s.contact, 0.3, rr * 0.55, 4);
		ring(level, s.contact, s.axis, 0.5, rr * 1.7, 12);
		ring(level, s.contact, s.perpU, 0.5, rr * 1.2, 10);
		ZushiDisplay shock = ZushiDisplay.create(level, "goro_shock", s.contact, 0.0F, 0.0F, 0.2, 0.0, 1, 8.0F, true);
		shock.scaleTo(rr * 2.2 / 1.5, 0.0, 14);
		GoroFx.temporary(shock, 15);
		for (int i = 0; i < 2; i++) {
			s.attacks[i].profile().behavior.impact(level, s.contact, s.centers[i], s.radii[i], fx);
		}
		Vec3 c = s.contact;
		level.playSound(null, c.x, c.y, c.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 6.0F, 0.5F);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 5.0F, 0.6F);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 5.0F, 0.7F);
		ensureCore(s);
	}

	private static void ensureCore(ClashSession s) {
		if (s.fx.core == null) {
			s.fx.core = ZushiDisplay.create(s.level, "clash_core", s.contact, 0.0F, 0.0F, 0.3, 0.0, 1, 8.0F, true);
		}
	}

	private static void updateCore(ClashSession s, long now, double size, double beat) {
		ensureCore(s);
		s.fx.core.move(s.contact, 0.0F, 0.0F);
		if (now % 2 == 0) {
			double pulse = 1.0 + 0.22 * Math.sin(now * beat);
			s.fx.core.setTransform(0.3, 1, 0.2, now * 23.0, size * pulse / CORE_R, 0.0, 2);
		}
	}

	/** Anneaux des deux éléments qui orbitent autour de la sphère fusionnée (axes croisés, sens opposés). */
	private static void updateRings(ClashSession s, long now, double over) {
		if (now % 2 != 0) {
			return;
		}
		for (int i = 0; i < 2; i++) {
			ClashProfile p = s.attacks[i].profile();
			if (s.fx.rings[i] == null) {
				s.fx.rings[i] = ZushiDisplay.create(s.level, p.ringModel, s.contact, 0.0F, 0.0F, 0.2, 0.0, 1, 8.0F, true);
			}
			ZushiDisplay ring = s.fx.rings[i];
			ring.move(s.contact, 0.0F, 0.0F);
			double sign = i == 0 ? s.balance() : -s.balance();
			double r = s.fusedR * (1.25 + 0.15 * sign + 0.1 * over) * (1.0 + 0.05 * Math.sin(now * 0.6 + i));
			double spin = now * (i == 0 ? 17.0 : -21.0) * (1.0 + over);
			if (i == 0) {
				ring.setTransform(0.35, 1, 0.15, spin, r / p.ringUnit, 0.0, 2);
			} else {
				ring.setTransform(1, 0.3, 0.2, spin + 90, r / p.ringUnit, 0.0, 2);
			}
		}
	}

	// ------------------------------------------------------------------ sphère fusionnée en surcharge

	/** Chaque tick de la fusion et du QTE : surface mélangée, micro-explosions, décharges, ondes de pression. */
	static void confront(ClashSession s, long now, boolean impactPhase) {
		ServerLevel level = s.level;
		double fx = fx(s);
		if (fx <= 0) {
			return;
		}
		double inten = s.intensity(now);
		double over = s.overcharge(now);
		int tick = (int) (now - s.stateStart);
		RandomSource r = level.getRandom();
		double R = s.fusedR;
		Vec3 c = s.contact;
		// surface : chaque élément crépite sur sa propre couche (le dominant à l'extérieur)
		for (int i = 0; i < 2; i++) {
			s.attacks[i].profile().behavior.confront(level, s.centers[i], radius(s, i), c.add(randomDir(r).scale(R * 0.2)), inten, tick, fx * 0.6);
		}
		updateCore(s, now, R * (0.4 + 0.2 * over), 0.9 + 1.2 * over);
		if (!impactPhase) {
			updateRings(s, now, over);
		}
		// micro-explosions à la surface, de plus en plus rapprochées
		int every = Math.max(2, (int) Math.round(8 - 6 * over - 1.5 * Math.abs(s.balance())));
		if (now >= s.fx.nextBurst) {
			s.fx.nextBurst = now + every + r.nextInt(2);
			int side = weightedSide(s, r);
			Vec3 d = randomDir(r);
			Vec3 p = c.add(d.scale(R * (0.85 + 0.2 * r.nextDouble())));
			flash(level, p, 0.2, R * (0.18 + 0.12 * over), 3);
			s.attacks[side].profile().behavior.impact(level, p, c, R * 0.25, fx * 0.3);
			if (r.nextInt(3) == 0) {
				ring(level, p, d, 0.3, R * 0.5, 5);
			}
			level.playSound(null, p.x, p.y, p.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, (float) (1.2 + 1.5 * over),
					(float) (1.1 + 0.6 * r.nextDouble()));
		}
		// décharges qui jaillissent de la sphère (éclairs du Raigo, jets de flammes de l'Entei)
		int discharges = (tick % 2 == 0 ? 1 : 0) + (over > 0.5 && tick % 3 == 0 ? 1 : 0);
		for (int k = 0; k < discharges; k++) {
			int side = weightedSide(s, r);
			Vec3 d = randomDir(r);
			s.attacks[side].profile().behavior.discharge(level, c.add(d.scale(R * 0.95)), d, 2.0 + R * (0.4 + 0.8 * over) * r.nextDouble(),
					inten, fx);
		}
		// Goro contre Mera : des éclairs traversent la sphère de feu de part en part
		if (pair(s, ClashElement.LIGHTNING, ClashElement.FIRE) && tick % 4 == 1) {
			Vec3 d = randomDir(r);
			GoroFx.bolt(level, c.add(d.scale(R * 1.05)), c.subtract(d.scale(R * 1.05)).add(randomDir(r).scale(R * 0.3)),
					0.06 + 0.1 * inten, 2, 2, true);
		}
		// ondes de pression dans toutes les directions
		int ringEvery = over > 0.6 ? 4 : 6;
		if (tick % ringEvery == 0) {
			ring(level, c, randomDir(r), R * 0.9, R * (1.6 + 0.8 * over), 8);
		}
		// étincelles mêlées des deux couleurs, blanc au centre
		ClashProfile pa = s.attacks[0].profile(), pb = s.attacks[1].profile();
		int k = ClashFxCount.n((int) (3 + 5 * inten), fx);
		dust(level, pa.primary, 2.2F, c, k, R * 0.6, 0.08);
		dust(level, pb.primary, 2.2F, c, k, R * 0.6, 0.08);
		dust(level, 0xFFFFFF, 1.6F, c, Math.max(1, k / 2), R * 0.3, 0.05);
		if (tick % 25 == 0 && !impactPhase) {
			level.playSound(null, c.x, c.y, c.z, SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.PLAYERS, (float) (2.0 + inten * 2), 0.5F + (float) over * 0.5F);
		}
		if (tick % 10 == 0) {
			level.playSound(null, c.x, c.y, c.z, SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, (float) (2.0 + 2.0 * over), 0.6F + (float) over);
		}
	}

	/** Particules aux mains des lanceurs (bras tendus vers la sphère), intensité liée au QTE. */
	static void hands(ClashSession s, long now) {
		if (now % 2 != 0) {
			return;
		}
		double fx = fx(s);
		if (fx <= 0) {
			return;
		}
		for (int i = 0; i < 2; i++) {
			LivingEntity o = s.attacks[i].owner();
			if (o == null) {
				continue;
			}
			double side = (i == 0 ? 1 : -1) * s.balance();
			double inten = 0.5 + 0.5 * Math.max(0.0, side) + 0.3 * s.intensity(now);
			Vec3 look = o.getLookAngle();
			Vec3 flat = new Vec3(look.x, 0, look.z);
			flat = flat.lengthSqr() < 1.0E-4 ? new Vec3(0, 0, 1) : flat.normalize();
			Vec3 right = flat.cross(new Vec3(0, 1, 0));
			Vec3 base = o.getEyePosition().add(look.scale(0.65)).add(0, -0.32, 0);
			for (int h = -1; h <= 1; h += 2) {
				Vec3 hand = base.add(right.scale(0.36 * h));
				Vec3 toward = s.contact.subtract(hand);
				toward = toward.lengthSqr() < 1.0E-4 ? look : toward.normalize();
				s.attacks[i].profile().behavior.hands(s.level, o instanceof ServerPlayer sp ? sp : null, hand, toward, inten, fx);
			}
		}
	}

	// ------------------------------------------------------------------ résolution

	static void resolveFlash(ClashSession s) {
		double R = s.fusedR;
		flash(s.level, s.contact, R * 0.4, R * 0.9, 3);
		ring(s.level, s.contact, s.axis, R, R * 2.2, 10);
		s.level.playSound(null, s.contact.x, s.contact.y, s.contact.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 4.0F, 0.8F);
	}

	/** Victoire, phase 1 : la sphère est envahie par la couleur du vainqueur, l'élément du perdant se fissure et s'échappe. */
	static void crack(ClashSession s, int side, double p, int age) {
		double fx = fx(s);
		s.attacks[side].profile().behavior.crack(s.level, s.contact, radius(s, side), p, age, fx);
		s.attacks[1 - side].profile().behavior.absorb(s.level, s.contact, s.fusedR * 1.6, s.contact, p, age, fx);
		updateCore(s, s.level.getGameTime(), s.fusedR * (0.5 + 0.3 * p), 2.5);
		updateRings(s, s.level.getGameTime(), 1.0);
		RandomSource r = s.level.getRandom();
		Vec3 d = randomDir(r);
		s.attacks[1 - side].profile().behavior.discharge(s.level, s.contact.add(d.scale(s.fusedR)), d, 2.0 + s.fusedR * r.nextDouble(),
				1.3, fx);
	}

	static void disperse(ClashSession s, int side) {
		ClashAttack a = s.attacks[side];
		Vec3 c = a.isRemoved() ? s.centers[side] : a.position();
		Vec3 toward = s.centers[1 - side].subtract(c);
		toward = toward.lengthSqr() < 1.0E-4 ? s.axis : toward.normalize();
		a.profile().behavior.disperse(s.level, c, Math.max(1.0, radius(s, side)), toward, fx(s));
		ring(s.level, c, randomDir(s.level.getRandom()), radius(s, side) * 0.5, radius(s, side) * 1.8, 8);
	}

	/** Victoire, phase 2 : la sphère du vainqueur gonfle et se met à battre de plus en plus vite (surcharge finale). */
	static void absorb(ClashSession s, int w, double p, int age) {
		double fx = fx(s);
		RandomSource r = s.level.getRandom();
		updateCore(s, s.level.getGameTime(), s.fusedR * (0.6 + 0.4 * p), 3.0);
		if (age % 2 == 0) {
			Vec3 d = randomDir(r);
			s.attacks[w].profile().behavior.discharge(s.level, s.contact.add(d.scale(radius(s, w))), d, 3.0 + radius(s, w) * r.nextDouble(),
					1.5, fx);
			ring(s.level, s.contact, randomDir(r), radius(s, w), radius(s, w) * 1.9, 6);
		}
	}

	/**
	 * Victoire, fin : la sphère en surcharge EXPLOSE vers le perdant (cône d'énergie de l'élément du vainqueur, onde de
	 * choc, flash), puis l'attaque du vainqueur part vers lui avec ses bonus. Explosion visuelle : les dégâts sont ceux de
	 * l'attaque à l'impact (aucun dégât en double).
	 */
	static void victoryBurst(ClashSession s, int w, ClashBonus bonus, Vec3 toward) {
		ServerLevel level = s.level;
		Vec3 c = s.contact;
		double R = s.fusedR * Math.max(1.0, bonus.size());
		double fx = fx(s) * bonus.particles();
		RandomSource r = level.getRandom();
		ClashProfile p = s.attacks[w].profile();
		removeCore(s);
		flash(level, c, R * 0.6, R * 1.6, 4);
		ring(level, c, toward, R, R * 3.2, 12);
		ring(level, c.add(toward.scale(R)), toward, R * 0.6, R * 2.4, 10);
		if (bonus.shockwave()) {
			ZushiDisplay shock = ZushiDisplay.create(level, "goro_shock", c, 0.0F, 0.0F, 0.2, 0.0, 1, 8.0F, true);
			shock.scaleTo(R * 2.8 / 1.5, 0.0, 12);
			GoroFx.temporary(shock, 13);
		}
		p.behavior.explosion(level, c, R * 1.3, 1.0, fx * 0.7);
		// cône d'énergie dirigé vers le perdant
		for (int i = 0; i < ClashFxCount.n(10, Math.min(1.5, fx)); i++) {
			Vec3 d = toward.add(randomDir(r).scale(0.35)).normalize();
			p.behavior.discharge(level, c.add(d.scale(R * 0.8)), d, R * (1.5 + 1.5 * r.nextDouble()), 1.5, fx);
		}
		float vol = (float) (4.0 * bonus.sound());
		level.playSound(null, c.x, c.y, c.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, vol * 2, 0.5F);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, vol, 0.5F);
		if (p.element == ClashElement.LIGHTNING) {
			level.playSound(null, c.x, c.y, c.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, vol * 1.5F, 0.5F);
		} else {
			level.playSound(null, c.x, c.y, c.z, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, vol, 0.4F);
		}
	}

	/** Égalité : la sphère mélangée devient instable (battements frénétiques, éclatements partout, noyau qui enfle). */
	static void unstable(ClashSession s, double p, int age) {
		ServerLevel level = s.level;
		double fx = fx(s);
		RandomSource r = level.getRandom();
		double R = s.fusedR;
		Vec3 c = s.contact;
		for (int i = 0; i < 2; i++) {
			s.attacks[i].profile().behavior.confront(level, c, radius(s, i), c, 1.5, age, fx * 0.6);
		}
		updateCore(s, level.getGameTime(), R * (0.5 + 0.7 * p), 2.0 + 2.0 * p);
		updateRings(s, level.getGameTime(), 1.0 + p);
		if (s.fx.coreB == null) {
			s.fx.coreB = ZushiDisplay.create(level, "goro_sphere_core", c, 0.0F, 0.0F, 0.3, 0.0, 1, 8.0F, true);
		}
		s.fx.coreB.move(c, 0.0F, 0.0F);
		if (age % 2 == 0) {
			s.fx.coreB.setTransform(1, 0.3, 0, -age * 31.0, R * (0.4 + 0.8 * p) * (1.0 + 0.2 * Math.sin(age * 2.1)) / CORE_R, 0.0, 2);
		}
		// éclatements partout à la surface, des deux éléments
		for (int k = 0; k < 1 + (int) (2 * p); k++) {
			int side = r.nextInt(2);
			Vec3 d = randomDir(r);
			Vec3 at = c.add(d.scale(R * (0.9 + 0.2 * r.nextDouble())));
			flash(level, at, 0.2, R * (0.2 + 0.2 * p), 3);
			s.attacks[side].profile().behavior.discharge(level, at, d, 2.0 + R * r.nextDouble(), 1.5, fx);
		}
		if (age % 3 == 0) {
			ring(level, c, randomDir(r), R * 0.8, R * (1.8 + p), 6);
			level.playSound(null, c.x, c.y, c.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 2.0F, (float) (1.0 + 0.8 * p));
		}
		ClashProfile pa = s.attacks[0].profile(), pb = s.attacks[1].profile();
		int k = ClashFxCount.n((int) (6 + 10 * p), fx);
		dust(level, pa.primary, 2.4F, c, k, R * 0.6, 0.1);
		dust(level, pb.primary, 2.4F, c, k, R * 0.6, 0.1);
		if (age % 5 == 0) {
			level.playSound(null, c.x, c.y, c.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 3.0F, (float) (0.5 + p));
		}
	}

	/** Énorme explosion d'égalité : chaque élément reste reconnaissable (ses éclairs, ses flammes). */
	static void drawExplosion(ClashSession s, Vec3 c, double radius) {
		ServerLevel level = s.level;
		double fx = fx(s);
		RandomSource r = level.getRandom();
		removeCore(s);
		flash(level, c, radius * 0.3, radius * 0.85, 5);
		ring(level, c, s.axis, 1.0, radius * 2.6, 16);
		ring(level, c, s.perpU, 1.0, radius * 2.2, 14);
		ring(level, c, s.perpV, 1.0, radius * 2.0, 12);
		ZushiDisplay shock = ZushiDisplay.create(level, "goro_shock", c, 0.0F, 0.0F, 0.3, 0.0, 1, 8.0F, true);
		shock.scaleTo(radius * 3.0 / 1.5, 0.0, 18);
		GoroFx.temporary(shock, 19);
		for (int i = 0; i < 2; i++) {
			s.attacks[i].profile().behavior.explosion(level, c, radius, 1.2, fx);
			for (int k = 0; k < ClashFxCount.n(6, fx); k++) {
				Vec3 d = randomDir(r);
				s.attacks[i].profile().behavior.discharge(level, c.add(d.scale(radius * 0.3)), d, radius * (0.6 + 0.6 * r.nextDouble()), 1.5, fx);
			}
		}
		// explosions secondaires en couronne
		for (int k = 0; k < 5; k++) {
			Vec3 d = randomDir(r);
			flash(level, c.add(d.scale(radius * 0.6)), radius * 0.1, radius * 0.35, 4);
		}
		level.playSound(null, c.x, c.y, c.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 12.0F, 0.4F);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 8.0F, 0.4F);
	}

	/** Une troisième attaque est entrée dans la sphère : elle est absorbée (dispersée). */
	static void thirdAbsorbed(ClashSession s, ClashAttack a) {
		Vec3 to = s.contact.subtract(a.position());
		a.profile().behavior.disperse(s.level, a.position(), a.radius(), to.lengthSqr() < 1.0E-6 ? s.axis : to.normalize(), fx(s));
		ring(s.level, a.position(), s.axis, a.radius() * 0.5, a.radius() * 1.6, 8);
	}

	static void removeCore(ClashSession s) {
		if (s.fx.core != null) {
			s.fx.core.remove();
			s.fx.core = null;
		}
		if (s.fx.coreB != null) {
			s.fx.coreB.remove();
			s.fx.coreB = null;
		}
		for (int i = 0; i < 2; i++) {
			if (s.fx.rings[i] != null) {
				s.fx.rings[i].remove();
				s.fx.rings[i] = null;
			}
		}
	}

	/** Fin de session : plus rien ne reste dans le monde. */
	static void end(ClashSession s) {
		removeCore(s);
	}

	/** Comptage des particules partagé (même règle que les effets d'éléments). */
	static final class ClashFxCount {
		private ClashFxCount() {}

		static int n(int count, double fx) {
			return count <= 0 || fx <= 0 ? 0 : Math.max(1, (int) Math.round(count * fx));
		}
	}
}
