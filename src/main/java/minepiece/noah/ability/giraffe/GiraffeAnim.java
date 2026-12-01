package minepiece.noah.ability.giraffe;

import net.minecraft.world.phys.Vec3;

/**
 * Durées et géométrie PARTAGÉES par le serveur (dégâts, collisions) et le client (rendu) du Ushi Ushi no Mi (Kaku).
 * Tout se calcule à partir du temps de jeu et de GiraffeState (visée figée au lancement) : le cou que voit chaque client
 * est exactement celui qui frappe côté serveur, sans paquet à chaque tick.
 *
 * Repère « local » d'un joueur : origine aux pieds, x = sa droite, y = le haut, z = l'avant (lacet du corps), en blocs
 * (taille du joueur comprise). Le modèle du joueur mesure 32 px pour 1,875 bloc : 1 px = PX bloc avant la taille (SCALE).
 */
public final class GiraffeAnim {
	public static final int HUMAN = 0;
	public static final int HYBRID = 1;
	public static final int GIRAFFE = 2;

	public static final int ANIM_NONE = 0;
	/** W : Rankyaku « Sen » (toutes les formes). */
	public static final int ANIM_SEN = 1;
	/** X : Kirin Hōdai puis Kyoku Bigan « Kirimanjaro ». */
	public static final int ANIM_BIGAN = 2;
	/** C : Henchikirin (rafale de coups de tête) puis Mōchikirin. */
	public static final int ANIM_HENCHI = 3;
	/** V : Rankyaku « Amane Dachi » (rotation sur une main, cercle de Rankyaku). */
	public static final int ANIM_AMANE = 4;

	/** Taille d'un pixel du modèle du joueur, en blocs (modèle dessiné à 15/16). */
	public static final double PX = 0.9375 / 16.0;

	// ---- Transformations (ticks)
	public static final int T_TO_HYBRID = 30;
	public static final int T_TO_GIRAFFE = 40;
	public static final int T_TO_HUMAN = 24;

	// ---- Cou (pixels du modèle)
	public static final double HYBRID_NECK_PX = 26.0;
	public static final double GIRAFFE_NECK_PX = 26.0;
	public static final double HYBRID_NECK_W_PX = 5.0;
	public static final double GIRAFFE_NECK_W_PX = 6.5;
	/** Girafe complète : point d'attache du cou sur le garrot (pixels du modèle : y vers le bas depuis la tête, z vers l'arrière). */
	public static final double G_NECK_Y_PX = -2.0;
	public static final double G_NECK_Z_PX = -9.0;
	/** Membres du joueur (12 px) : hauteur du torse à quatre pattes. */
	private static final double LIMB = 12.0 * PX;
	private static final double TORSO_TOP = 24.0 * PX;

	// ---- W Rankyaku « Sen » : la jambe monte (élan) puis frappe le sol, la lame part droit devant
	public static final int SEN_FIRE = 6;
	public static final int SEN_TICKS = 15;
	public static final double SEN_SPEED = 2.4;
	public static final double SEN_RANGE = 36.0;

	// ---- X Kirimanjaro : Kirin Hōdai (cou rentré dans le corps), détente, tenue, retour
	public static final int BIGAN_HODAI = 12;
	public static final int BIGAN_FLY = 5;
	public static final int BIGAN_HOLD = 4;
	public static final int BIGAN_RETRACT = 9;
	public static final int BIGAN_TICKS = BIGAN_HODAI + BIGAN_FLY + BIGAN_HOLD + BIGAN_RETRACT;
	public static final double BIGAN_RANGE_HYBRID = 12.0;
	public static final double BIGAN_RANGE_GIRAFFE = 14.0;

	// ---- C Henchikirin : 5 coups de tête en fouet, puis Mōchikirin (coup de tête droit devant)
	public static final int HENCHI_PREP = 6;
	public static final int[] HENCHI_STRIKES = {9, 13, 17, 21, 25};
	public static final int HENCHI_THRUST = 30;
	public static final int HENCHI_TICKS = 42;
	/** Points d'impact des coups de tête (repère local, forme hybride ; ×1,25 pour la girafe complète) : x latéral, z devant. */
	private static final double[] HENCHI_X = {-2.0, 1.9, 0.0, -1.1, 1.3};
	private static final double[] HENCHI_Z = {4.8, 5.3, 4.2, 5.9, 5.0};
	public static final double HENCHI_THRUST_LEN = 7.0;

	// ---- V Amane Dachi : bascule sur une main, rotation de plus en plus rapide, cercle de Rankyaku, retour
	public static final int AMANE_FLIP = 10;
	public static final int AMANE_RELEASE = 34;
	public static final int AMANE_RING = 12;
	public static final int AMANE_TICKS = 58;
	public static final double AMANE_RADIUS = 22.0;
	public static final double AMANE_RING_Y = 1.0;
	/** Vitesse maximale de rotation (degrés par tick). */
	private static final double AMANE_W = 60.0;

	private GiraffeAnim() {}

	// ================================================================== transitions de forme

	public static int transitionTicks(int from, int to) {
		if (to == HUMAN) {
			return T_TO_HUMAN;
		}
		return to == GIRAFFE ? T_TO_GIRAFFE : T_TO_HYBRID;
	}

	/** Avancement 0..1 (brut, non lissé) de la transition en cours ; 1 = terminée. */
	public static float rawTransition(GiraffeState s, float now) {
		float t = (now - s.formStart()) / transitionTicks(s.prev(), s.form());
		return Math.max(0.0F, Math.min(1.0F, t));
	}

	/** Avancement 0..1 (lissé) de la transition en cours ; 1 = terminée. */
	public static float transition(GiraffeState s, float now) {
		float t = rawTransition(s, now);
		return t * t * (3.0F - 2.0F * t);
	}

	/** Poids (0..1) d'une forme dans le mélange visuel : monte pour la forme visée, descend pour la forme quittée. */
	public static float weight(GiraffeState s, int form, float now) {
		float p = transition(s, now);
		if (s.form() == s.prev()) {
			return s.form() == form ? 1.0F : 0.0F;
		}
		if (form == s.form()) {
			return p;
		}
		if (form == s.prev()) {
			return 1.0F - p;
		}
		return 0.0F;
	}

	public static boolean transitioning(GiraffeState s, float now) {
		return s.form() != s.prev() && now - s.formStart() < transitionTicks(s.prev(), s.form());
	}

	/** Durée totale d'une attaque, en ticks. */
	public static int animTicks(int anim) {
		return switch (anim) {
			case ANIM_SEN -> SEN_TICKS;
			case ANIM_BIGAN -> BIGAN_TICKS;
			case ANIM_HENCHI -> HENCHI_TICKS;
			case ANIM_AMANE -> AMANE_TICKS;
			default -> 0;
		};
	}

	/** Temps écoulé (ticks, fractionnaire) dans l'attaque en cours, ou -1 si aucune n'est en cours. */
	public static float animTime(GiraffeState s, float now) {
		if (s.anim() == ANIM_NONE) {
			return -1.0F;
		}
		float t = now - s.animStart();
		return t < 0.0F || t > animTicks(s.anim()) ? -1.0F : t;
	}

	// ================================================================== petits outils

	public static double smooth(double a, double b, double x) {
		double t = Math.max(0.0, Math.min(1.0, (x - a) / (b - a)));
		return t * t * (3.0 - 2.0 * t);
	}

	private static double easeOutCubic(double t) {
		t = Math.max(0.0, Math.min(1.0, t));
		double u = 1.0 - t;
		return 1.0 - u * u * u;
	}

	private static Vec3 lerp(Vec3 a, Vec3 b, double t) {
		return a.add(b.subtract(a).scale(t));
	}

	private static Vec3 norm(Vec3 v, Vec3 fallback) {
		double l = v.length();
		return l < 1.0E-6 ? fallback : v.scale(1.0 / l);
	}

	/** Avant (unitaire, horizontal) pour un lacet en degrés. */
	public static Vec3 forward(float yaw) {
		double r = Math.toRadians(yaw);
		return new Vec3(-Math.sin(r), 0.0, Math.cos(r));
	}

	/** Droite (unitaire, horizontale) pour un lacet en degrés. */
	public static Vec3 right(float yaw) {
		double r = Math.toRadians(yaw);
		return new Vec3(-Math.cos(r), 0.0, -Math.sin(r));
	}

	/** Repère local (pieds, lacet) -> monde. */
	public static Vec3 toWorld(Vec3 feet, float yaw, Vec3 local) {
		Vec3 f = forward(yaw);
		Vec3 r = right(yaw);
		return new Vec3(feet.x + r.x * local.x + f.x * local.z, feet.y + local.y, feet.z + r.z * local.x + f.z * local.z);
	}

	/** Direction de visée dans le repère local (tangage en degrés, positif = vers le bas). */
	public static Vec3 aimLocal(float pitch) {
		double p = Math.toRadians(pitch);
		return new Vec3(0.0, -Math.sin(p), Math.cos(p));
	}

	public static double idleNeck(int form, float scale) {
		return (form == GIRAFFE ? GIRAFFE_NECK_PX : HYBRID_NECK_PX) * PX * scale;
	}

	public static double neckWidth(int form, float scale) {
		return (form == GIRAFFE ? GIRAFFE_NECK_W_PX : HYBRID_NECK_W_PX) * PX * scale;
	}

	// ================================================================== poses du corps (hybride)

	/** Hybride à quatre pattes (Kirin Hōdai) : 0 debout, 1 torse à l'horizontale, les quatre membres au sol. */
	public static float allFours(GiraffeState s, float now) {
		float t = animTime(s, now);
		if (s.anim() == ANIM_BIGAN && t >= 0.0F && s.form() == HYBRID) {
			return (float) (smooth(0, 6, t) * (1.0 - smooth(BIGAN_TICKS - 6, BIGAN_TICKS, t)));
		}
		// Hybride -> girafe : le corps se met à quatre pattes avant le « pouf » ; l'inverse au retour.
		if (s.form() == GIRAFFE && s.prev() == HYBRID && transitioning(s, now)) {
			return (float) smooth(0.0, 0.32, rawTransition(s, now));
		}
		if (s.form() == HYBRID && s.prev() == GIRAFFE && transitioning(s, now)) {
			return (float) (1.0 - smooth(0.45, 0.85, rawTransition(s, now)));
		}
		return 0.0F;
	}

	/** Amane Dachi : 0 debout, 1 en équilibre sur la main droite, tête en bas. */
	public static float handstand(float t) {
		if (t < 0.0F) {
			return 0.0F;
		}
		return (float) (smooth(0, AMANE_FLIP, t) * (1.0 - smooth(AMANE_TICKS - 10, AMANE_TICKS, t)));
	}

	/** Amane Dachi : angle de rotation du corps (degrés), de plus en plus vite jusqu'au lâcher, puis ralentit (4 tours en tout). */
	public static float amaneSpin(float t) {
		double w = AMANE_W;
		if (t <= 6.0F) {
			return 0.0F;
		}
		if (t <= 30.0F) {
			double u = (t - 6.0) / 24.0;
			return (float) (w * 24.0 * (u * u * u - u * u * u * u / 2.0));
		}
		if (t <= 34.0F) {
			return (float) (w * 12.0 + w * (t - 30.0));
		}
		if (t <= 50.0F) {
			double v = (t - 34.0) / 16.0;
			return (float) (w * 16.0 + w * 16.0 * (v - v * v * v + v * v * v * v / 2.0));
		}
		return (float) (w * 24.0);
	}

	/** Amane Dachi : rayon du cercle de Rankyaku (blocs), ou -1 avant le lâcher / après sa fin. */
	public static double amaneRadius(float t, int form) {
		double tau = (t - AMANE_RELEASE) / (double) AMANE_RING;
		if (tau < 0.0 || tau > 1.0) {
			return -1.0;
		}
		double max = form == GIRAFFE ? AMANE_RADIUS * 1.2 : AMANE_RADIUS;
		return 1.0 + (max - 1.0) * (1.0 - (1.0 - tau) * (1.0 - tau));
	}

	/**
	 * Base du cou de l'hybride (repère local) : debout en haut du torse ; à quatre pattes (k4) le torse pivote vers l'avant
	 * autour des hanches ; en équilibre sur la main (kh) le corps bascule sur le côté droit autour du milieu du corps.
	 * Mêmes nombres que AvatarRendererMixin (poses du corps entier).
	 */
	public static Vec3 hybridBase(float scale, double k4, double kh) {
		if (kh > 0.0) {
			double a = Math.PI * kh;
			return new Vec3((0.406 * Math.sin(a) + 0.293 * kh) * scale, (1.0 + 0.406 * Math.cos(a) - 0.008 * kh) * scale, 0.0);
		}
		double a = Math.PI / 2.0 * k4;
		return new Vec3(0.0, (LIMB + (TORSO_TOP - LIMB) * Math.cos(a)) * scale, (TORSO_TOP - LIMB) * Math.sin(a) * scale);
	}

	/** Direction du torse (base du cou) de l'hybride. */
	public static Vec3 hybridBaseDir(double k4, double kh) {
		if (kh > 0.0) {
			Vec3 torso = new Vec3(Math.sin(Math.PI * kh), Math.cos(Math.PI * kh), 0.0);
			return norm(lerp(torso, new Vec3(1.0, 0.0, 0.0), smooth(0.3, 0.9, kh)), new Vec3(1, 0, 0));
		}
		double a = Math.PI / 2.0 * k4;
		return new Vec3(0.0, Math.cos(a), Math.sin(a));
	}

	public static Vec3 giraffeBase(float scale) {
		return new Vec3(0.0, (24.0 - G_NECK_Y_PX) * PX * scale, -G_NECK_Z_PX * PX * scale);
	}

	public static final Vec3 GIRAFFE_DIR = new Vec3(0.0, 0.88, 0.47).normalize();

	// ================================================================== le cou pendant les attaques

	/**
	 * Le cou à un instant : courbe de Bézier de la base à la tête (points de contrôle base + baseDir * bend * longueur et
	 * tête - headDir * bend * longueur), museau orienté vers face (null = le regard du joueur), largeur en blocs.
	 */
	public record Neck(Vec3 base, Vec3 baseDir, Vec3 head, Vec3 headDir, Vec3 face, double bend, double width) {
		/** Point de la courbe (u de 0 à 1). */
		public Vec3 point(double u) {
			double len = head.subtract(base).length();
			Vec3 p1 = base.add(baseDir.scale(bend * len));
			Vec3 p2 = head.subtract(headDir.scale(bend * len));
			double v = 1.0 - u;
			return base.scale(v * v * v).add(p1.scale(3 * v * v * u)).add(p2.scale(3 * v * u * u)).add(head.scale(u * u * u));
		}
	}

	public static double biganRange(int form) {
		return form == GIRAFFE ? BIGAN_RANGE_GIRAFFE : BIGAN_RANGE_HYBRID;
	}

	/** Base et direction de départ du cou en forme hybride / girafe pendant une attaque. */
	private static Vec3[] baseOf(int form, float scale, double k4, double kh) {
		if (form == GIRAFFE) {
			return new Vec3[] {giraffeBase(scale), GIRAFFE_DIR};
		}
		return new Vec3[] {hybridBase(scale, k4, kh), hybridBaseDir(k4, kh)};
	}

	/** Cou pendant une attaque (repère local), null si l'attaque ne touche pas au cou (Rankyaku « Sen »). */
	public static Neck attackNeck(int form, int anim, float t, float scale, float pitch, float limit) {
		if (form == HUMAN || t < 0.0F) {
			return null;
		}
		double idle = idleNeck(form, scale);
		double w = neckWidth(form, scale);
		switch (anim) {
			case ANIM_BIGAN -> {
				double k4 = form == HYBRID ? smooth(0, 6, t) * (1.0 - smooth(BIGAN_TICKS - 6, BIGAN_TICKS, t)) : 0.0;
				Vec3[] b = baseOf(form, scale, k4, 0.0);
				Vec3 aim = aimLocal(pitch);
				double range = biganRange(form);
				double max = limit > 0.0F ? Math.min(range, limit) : range;
				double rest = 0.05 * scale;
				if (t < BIGAN_HODAI) {
					// Kirin Hōdai : le cou rentre dans le corps (ressort comprimé), la tête regarde déjà la cible
					double l = rest + (idle - rest) * (1.0 - smooth(1, 10, t));
					return new Neck(b[0], b[1], b[0].add(b[1].scale(l)), b[1], aim, 0.25, w);
				}
				if (t < BIGAN_HODAI + BIGAN_FLY + BIGAN_HOLD) {
					double l = rest + (max - rest) * easeOutCubic((t - BIGAN_HODAI) / BIGAN_FLY);
					return new Neck(b[0], aim, b[0].add(aim.scale(l)), aim, aim, 0.0, w);
				}
				double k = smooth(BIGAN_HODAI + BIGAN_FLY + BIGAN_HOLD, BIGAN_TICKS, t);
				Vec3 d = norm(lerp(aim, b[1], k), b[1]);
				double l = max + (idle - max) * k;
				return new Neck(b[0], d, b[0].add(d.scale(l)), d, norm(lerp(aim, new Vec3(0, 0, 1), k), aim), 0.3 * k, w);
			}
			case ANIM_HENCHI -> {
				Vec3[] b = baseOf(form, scale, 0.0, 0.0);
				Vec3 head = henchiHead(form, t, scale, limit);
				Vec3 rel = head.subtract(b[0]);
				double len = rel.length();
				boolean thrust = t >= HENCHI_STRIKES[HENCHI_STRIKES.length - 1] + 3;
				// le cou part vers le haut puis retombe sur la cible (fouet) ; droit pour le coup final
				Vec3 lift = b[0].add(b[1].scale(len * 0.65));
				Vec3 hd = norm(head.subtract(lift), new Vec3(0, 0, 1));
				Vec3 face = henchiFace(form, t, scale, limit);
				return new Neck(b[0], b[1], head, thrust ? norm(rel, hd) : hd, face, thrust ? 0.18 : 0.42, w);
			}
			case ANIM_AMANE -> {
				double kh = form == HYBRID ? handstand(t) : 0.0;
				Vec3[] b = baseOf(form, scale, 0.0, kh);
				// le cou s'allonge à l'horizontale (contrepoids qui donne de l'élan à la rotation)
				double ext = smooth(6, 22, t) * (1.0 - smooth(AMANE_RELEASE + 4, AMANE_TICKS - 6, t));
				Vec3 dir = form == GIRAFFE ? norm(lerp(GIRAFFE_DIR, new Vec3(0.0, 0.08, 1.0), ext), GIRAFFE_DIR) : b[1];
				double l = idle + (3.2 * (form == GIRAFFE ? 1.3 : 1.0) - idle) * ext;
				return new Neck(b[0], dir, b[0].add(dir.scale(l)), dir, form == GIRAFFE && ext < 0.2 ? null : dir, 0.2, w);
			}
			default -> {
				return null;
			}
		}
	}

	/**
	 * Henchikirin : point d'impact du coup de tête i (repère local, au ras du sol). dist = distance de l'ennemi visé au
	 * lancement (GiraffeState.limit, 0 = aucun) : la pluie de coups de tête est recentrée sur lui.
	 */
	public static Vec3 henchiStrike(int form, int i, float dist) {
		double k = form == GIRAFFE ? 1.25 : 1.0;
		double dz = dist > 0.0F ? dist - 5.0 * k : 0.0;
		return new Vec3(HENCHI_X[i] * k, 0.35, Math.max(2.2, HENCHI_Z[i] * k + dz));
	}

	/** Henchikirin : point d'impact de Mōchikirin (bout du cou à l'horizontale). */
	public static Vec3 henchiThrust(int form, float scale) {
		Vec3 base = form == GIRAFFE ? giraffeBase(scale) : hybridBase(scale, 0, 0);
		double k = form == GIRAFFE ? 1.2 : 1.0;
		return new Vec3(0.0, Math.min(base.y, 1.15 * k), HENCHI_THRUST_LEN * k);
	}

	/** Position « levée » de la tête avant de s'abattre sur le point p. */
	private static Vec3 raised(Vec3 base, Vec3 p, float scale, int form) {
		double up = (form == GIRAFFE ? 1.6 : 2.3) * scale;
		Vec3 h = base.add(p.subtract(base).scale(0.38));
		return new Vec3(h.x, base.y + up, h.z);
	}

	/** Henchikirin : position de la tête (repère local). */
	public static Vec3 henchiHead(int form, float t, float scale, float dist) {
		Vec3 base = form == GIRAFFE ? giraffeBase(scale) : hybridBase(scale, 0, 0);
		Vec3 dir = form == GIRAFFE ? GIRAFFE_DIR : new Vec3(0, 1, 0);
		double idle = idleNeck(form, scale);
		Vec3 rest = base.add(dir.scale(idle)).add(0.0, 0.0, 0.15 * scale);
		// préparation : le cou se ramène en arrière et monte
		Vec3 coil = base.add(new Vec3(0.0, idle * 1.15, -0.35 * scale));
		if (t < HENCHI_PREP) {
			return lerp(rest, coil, smooth(0, HENCHI_PREP, t));
		}
		Vec3 prev = coil;
		for (int i = 0; i < HENCHI_STRIKES.length; i++) {
			int ts = HENCHI_STRIKES[i];
			Vec3 s = henchiStrike(form, i, dist);
			Vec3 up = raised(base, s, scale, form);
			if (t < ts - 1) {
				double k = smooth(ts - 3.2, ts - 1, t);
				Vec3 p = lerp(prev, up, k);
				return p.add(0.0, Math.sin(Math.PI * k) * 0.6 * scale, 0.0);
			}
			if (t < ts) {
				double k = (t - (ts - 1));
				return lerp(up, s, k * k);   // s'abat en accélérant
			}
			prev = s;
		}
		int last = HENCHI_STRIKES[HENCHI_STRIKES.length - 1];
		Vec3 cock = base.add(new Vec3(0.0, idle * 0.7, -0.9 * scale));
		Vec3 thrust = henchiThrust(form, scale);
		if (t < last + 3) {
			return lerp(prev, cock, smooth(last, last + 3, t));
		}
		if (t < HENCHI_THRUST) {
			double k = (t - (last + 3)) / (HENCHI_THRUST - (last + 3));
			return lerp(cock, thrust, easeOutCubic(k));
		}
		if (t < HENCHI_THRUST + 4) {
			return thrust;
		}
		return lerp(thrust, rest, smooth(HENCHI_THRUST + 4, HENCHI_TICKS, t));
	}

	/** Henchikirin : direction du museau (vers le bas quand la tête s'abat, devant pour Mōchikirin), null au repos. */
	private static Vec3 henchiFace(int form, float t, float scale, float dist) {
		int last = HENCHI_STRIKES[HENCHI_STRIKES.length - 1];
		if (t < HENCHI_PREP - 2 || t > HENCHI_TICKS - 4) {
			return null;
		}
		if (t >= last + 2) {
			return new Vec3(0, 0, 1);
		}
		Vec3 a = henchiHead(form, t, scale, dist);
		Vec3 b = henchiHead(form, t + 0.5F, scale, dist);
		Vec3 v = b.subtract(a);
		Vec3 fwd = new Vec3(0, -0.35, 1).normalize();
		if (v.lengthSqr() < 1.0E-4) {
			return fwd;
		}
		// museau dans le sens du mouvement quand la tête s'abat, sinon vers l'avant et un peu vers le bas
		return norm(lerp(fwd, v.normalize(), v.y < 0 ? 0.75 : 0.25), fwd);
	}

	// ================================================================== Rankyaku « Sen »

	/** Taille de la lame (1 humain, plus grande en hybride et en girafe). */
	public static double senSize(int form) {
		return form == GIRAFFE ? 1.6 : form == HYBRID ? 1.3 : 1.0;
	}

	/** Départ de la lame (repère local) : à hauteur de poitrine, un peu devant. */
	public static Vec3 senStart(int form, float scale) {
		double y = form == GIRAFFE ? 1.7 : 1.2 * scale;
		return new Vec3(0.0, y, 0.7 * scale);
	}
}
