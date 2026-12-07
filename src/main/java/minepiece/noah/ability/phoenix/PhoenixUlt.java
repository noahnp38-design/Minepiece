package minepiece.noah.ability.phoenix;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * ULTIME du phénix (4e technique, touche V) : un combo scénarisé, joué en cinématique pour le lanceur, différent selon la
 * forme. Les trajectoires sont PARTAGÉES par le serveur (coups, cible tenue en l'air) et par le client (pilotage du lanceur,
 * caméra, animations) : tout se calcule à partir du temps écoulé depuis le début (PhoenixState.animStart) et d'un repère
 * fixé au lancement (Frame : départ du lanceur, ancre = pieds de la cible). Rien d'autre à synchroniser.
 *
 * <pre>
 * FORME HYBRIDE (5 s) : « Kakuzume », la griffe de grue de Marco à Wano
 *   0-12    les ailes s'ouvrent, flammes qui jaillissent          12-20  ruée, serres en avant ; 1re griffure (20)
 *   20-30   la cible est projetée en l'air, coup de pied montant (26)
 *   30-52   quatre traversées en croix à travers la cible suspendue, une griffure à chaque passage (32, 38, 44, 50)
 *   52-62   le phénix monte au-dessus d'elle                       62-74  Hoo-in : piqué en météore bleu, coup de pied (68)
 *   74      impact au sol : explosion de flammes bleues, onde, cratère     74-100 rebond en arrière, vol stationnaire
 *
 * PHÉNIX COMPLET (6,5 s) : la tempête, la griffe, l'oiseau bleu et le météore
 *   0-20    le phénix se dresse et s'élève, ailes grandes ouvertes  20     Tempête : les plumes de feu clouent la cible
 *   34-44   ruée qui la traverse, griffe géante (40) : la cible est projetée haut
 *   44-58   demi-tour en montant                                    56-70  Blue Bird : la boule de feu se forme, part (64), explose (70)
 *   70-86   montée dans le ciel                                     86-102 Hoo-in : météore géant, coup de serres (96)
 *   102     impact colossal                                         102-130 le phénix renaît de la colonne de flammes
 * </pre>
 */
public final class PhoenixUlt {
	public static final int HYBRID_TICKS = 100;
	public static final int FULL_TICKS = 130;

	// coups : instants (ticks) ; les derniers sont l'impact final
	public static final int[] HYBRID_SLASHES = {20, 26, 32, 38, 44, 50};
	public static final int HYBRID_KICK = 68;
	public static final int HYBRID_IMPACT = 74;
	public static final int HYBRID_METEOR = 60;
	public static final int FULL_STORM = 20;
	public static final int FULL_SLASH = 40;
	public static final int FULL_BIRD_CHARGE = 56;
	public static final int FULL_BIRD_LAUNCH = 64;
	public static final int FULL_BIRD_HIT = 70;
	public static final int FULL_METEOR = 86;
	public static final int FULL_KICK = 96;
	public static final int FULL_IMPACT = 102;

	private PhoenixUlt() {}

	public static int ticks(boolean full) {
		return full ? FULL_TICKS : HYBRID_TICKS;
	}

	public static boolean isUlt(int anim) {
		return anim == PhoenixAnim.ANIM_ULT_HYBRID || anim == PhoenixAnim.ANIM_ULT_FULL;
	}

	/**
	 * Repère du combo : ancre (sol sous la cible au lancement), départ du lanceur, direction horizontale lanceur -> cible,
	 * droite, hauteur de la cible au-dessus de l'ancre au lancement (créature en vol).
	 */
	public record Frame(Vec3 anchor, Vec3 start, Vec3 dir, Vec3 right, double rise) {
		public static Frame of(Vec3 start, Vec3 anchor, double rise) {
			Vec3 d = anchor.subtract(start).multiply(1, 0, 1);
			d = d.lengthSqr() < 1.0E-4 ? new Vec3(0, 0, 1) : d.normalize();
			return new Frame(anchor, start, d, new Vec3(-d.z, 0, d.x), rise);
		}

		/** Point du repère : fwd vers l'au-delà de la cible, up vers le haut, side à droite du lanceur. */
		public Vec3 at(double fwd, double up, double side) {
			return anchor.add(dir.scale(fwd)).add(right.scale(side)).add(0, up, 0);
		}

		public Vec3 local(Vec3 w) {
			Vec3 r = w.subtract(anchor);
			return new Vec3(r.dot(dir), r.y, r.dot(right));
		}

		/** Cap (degrés, convention Minecraft) de la direction lanceur -> cible. */
		public float yaw() {
			return (float) (Mth.atan2(-dir.x, dir.z) * Mth.RAD_TO_DEG);
		}
	}

	// ------------------------------------------------------------------ trajectoires (repère local : fwd, up, side)

	private static final int LIN = 0, IN = 1, OUT = 2, IN_OUT = 3;

	/** Clé de trajectoire : à l'instant t, position locale (x = fwd, y = up, z = side) atteinte avec l'accélération ease. */
	private record Key(float t, double f, double u, double s, int ease) {}

	private static Key k(float t, double f, double u, double s, int ease) {
		return new Key(t, f, u, s, ease);
	}

	/** Point d'un cercle autour de la cible (angle en degrés depuis fwd vers side). */
	private static Key ring(float t, double deg, double r, double up, int ease) {
		double a = Math.toRadians(deg);
		return new Key(t, Math.cos(a) * r, up, Math.sin(a) * r, ease);
	}

	private static double ease(double x, int e) {
		x = Mth.clamp(x, 0.0, 1.0);
		return switch (e) {
			case IN -> x * x;
			case OUT -> 1.0 - (1.0 - x) * (1.0 - x);
			case IN_OUT -> x * x * (3.0 - 2.0 * x);
			default -> x;
		};
	}

	private static Vec3 sample(Key[] keys, double t) {
		if (t <= keys[0].t) return new Vec3(keys[0].f, keys[0].u, keys[0].s);
		for (int i = 1; i < keys.length; i++) {
			Key b = keys[i];
			if (t <= b.t) {
				Key a = keys[i - 1];
				double x = ease((t - a.t) / Math.max(1.0E-3, b.t - a.t), b.ease);
				return new Vec3(Mth.lerp(x, a.f, b.f), Mth.lerp(x, a.u, b.u), Mth.lerp(x, a.s, b.s));
			}
		}
		Key l = keys[keys.length - 1];
		return new Vec3(l.f, l.u, l.s);
	}

	private static Key[] hybridCaster(Vec3 s) {
		return new Key[] {
				k(0, s.x, s.y, s.z, LIN),
				k(12, s.x, s.y + 1.2, s.z, OUT),                 // les ailes s'ouvrent, il s'élève un peu
				k(20, -1.3, 0.5, 0.0, IN_OUT),                   // ruée jusqu'à la cible : 1re griffure
				k(30, -1.2, 4.4, 0.3, OUT),                      // il l'accompagne en l'air (coup de pied montant à 26)
				ring(34, 20, 1.6, 5.0, LIN), ring(36, 20, 1.9, 5.4, OUT),      // traversées en croix à travers la cible
				ring(40, 220, 1.6, 5.0, LIN), ring(42, 220, 1.9, 5.4, OUT),
				ring(46, 80, 1.6, 5.0, LIN), ring(48, 80, 1.9, 5.4, OUT),
				ring(52, 270, 1.6, 5.0, LIN),
				k(62, -0.6, 12.5, 0.0, OUT),                     // il monte au-dessus d'elle
				k(68, 0.0, 7.5, 0.0, IN),                        // Hoo-in : piqué, coup de pied (cible à 5,6)
				k(74, 0.0, 1.9, 0.0, IN),                        // il l'écrase au sol
				k(90, -4.5, 3.6, 0.0, OUT),                      // rebond en arrière
				k(HYBRID_TICKS, -4.5, 3.6, 0.0, LIN)};
	}

	private static Key[] hybridTarget(double r) {
		return new Key[] {
			k(0, 0, r, 0, LIN), k(20, 0, r, 0, LIN),
			k(30, 0, 5.0, 0, OUT), k(52, 0, 5.0, 0, LIN),
			k(62, 0, 5.6, 0, OUT), k(HYBRID_KICK, 0, 5.6, 0, LIN),
			k(HYBRID_IMPACT, 0, 0, 0, IN)};
	}

	private static Key[] fullCaster(Vec3 s) {
		return new Key[] {
				k(0, s.x, s.y, s.z, LIN),
				k(20, s.x - 0.5, s.y + 4.0, s.z, OUT),           // le phénix se dresse et s'élève
				k(34, s.x - 1.0, s.y + 4.4, s.z, IN_OUT),        // la tempête de plumes cloue la cible
				k(FULL_SLASH, -2.0, 1.4, 0.0, IN),               // ruée : griffe géante en passant
				k(44, 7.0, 2.8, 0.0, LIN),                       // il la traverse
				k(58, 6.0, 13.0, 3.5, OUT),                      // demi-tour en montant
				k(66, 5.6, 13.4, 3.2, LIN),                      // Blue Bird : il vise, la boule part
				k(84, -2.0, 26.0, 0.0, IN_OUT),                  // montée dans le ciel
				k(FULL_METEOR, -2.0, 26.5, 0.0, LIN),
				k(FULL_KICK, 0.0, 11.0, 0.0, IN),                // météore : coup de serres (cible à 9,2)
				k(FULL_IMPACT, 0.0, 1.6, 0.0, IN),               // impact colossal
				k(118, -7.0, 7.5, 0.0, OUT),                     // il renaît de la colonne de flammes
				k(FULL_TICKS, -7.0, 7.5, 0.0, LIN)};
	}

	private static Key[] fullTarget(double r) {
		return new Key[] {
			k(0, 0, r, 0, LIN), k(FULL_SLASH, 0, r, 0, LIN),
			k(54, 0, 8.0, 0, OUT), k(FULL_BIRD_HIT, 0, 8.0, 0, LIN),
			k(78, 0, 9.2, 0, OUT), k(FULL_KICK, 0, 9.2, 0, LIN),
			k(FULL_IMPACT, 0, 0, 0, IN)};
	}

	/** Position (pieds) du lanceur à l'instant t (ticks depuis le début, fractions comprises). */
	public static Vec3 caster(boolean full, Frame f, double t) {
		Vec3 s = f.local(f.start);
		Vec3 l = sample(full ? fullCaster(s) : hybridCaster(s), t);
		return f.at(l.x, l.y, l.z);
	}

	/** Position (pieds) de la cible scénarisée à l'instant t. */
	public static Vec3 target(boolean full, Frame f, double t) {
		Vec3 l = sample(full ? fullTarget(f.rise) : hybridTarget(f.rise), t);
		return f.at(l.x, l.y, l.z);
	}

	/** Jusqu'à quand la cible est tenue (ensuite elle est libre, projetée par l'impact). */
	public static int holdEnd(boolean full) {
		return full ? FULL_IMPACT : HYBRID_IMPACT;
	}

	/** Phases où le phénix vise la cible au lieu de regarder dans le sens de sa course. */
	public static boolean facesTarget(boolean full, double t) {
		return full ? (t < 34 || (t >= 52 && t < 70) || t >= FULL_IMPACT) : (t < 12 || t >= HYBRID_IMPACT);
	}

	/** Phases de chute en météore (pose du piqué, corps qui flambe). */
	public static boolean meteor(boolean full, double t) {
		return full ? t >= FULL_METEOR && t < FULL_IMPACT : t >= 62 && t < HYBRID_IMPACT;
	}

	// ------------------------------------------------------------------ animations du corps (ajoutées à la locomotion)

	/** Animation de technique à jouer (nom dans les _v2.bbmodel) et instant (s), ou null : vol seul. */
	public record Anim(String name, float sec) {}

	public static Anim anim(boolean full, float t) {
		if (full) {
			if (t < 8) return new Anim("takeoff", t / 20.0F);
			if (t < 30) return new Anim("phoenix_storm_cast", (t - 8) / 20.0F);          // plumes lâchées à 20
			if (t >= 34 && t < 46) return new Anim("ongle", 0.5F + (t - 34) / 20.0F);      // griffe à 40
			if (t >= FULL_BIRD_CHARGE && t < FULL_BIRD_LAUNCH) return new Anim("blue_bird_cast", Math.min(0.27F, (t - FULL_BIRD_CHARGE) / 20.0F));
			if (t >= FULL_BIRD_LAUNCH && t < 72) return new Anim("blue_bird_cast", 0.27F + (t - FULL_BIRD_LAUNCH) / 20.0F);
			if (t >= FULL_METEOR - 2 && t < FULL_IMPACT) return new Anim("hoo_in_air", (t - FULL_METEOR + 2) / 20.0F);
			if (t >= FULL_IMPACT && t < 112) return new Anim("hoo_in_ground", 0.4F + (t - FULL_IMPACT) / 20.0F);
			if (t >= 112) return new Anim("wing_spread", Math.min(0.6F, (t - 112) / 20.0F));
			return null;
		}
		if (t < 12) return new Anim("wing_spread", Math.min(0.5F, t / 20.0F));
		if (t < 30) {
			float c = t < 19 ? 0.2F + (t - 12) / 7.0F * 0.55F : t < 26 ? 0.75F + (t - 19) / 20.0F : 0.75F + (t - 26) / 20.0F;
			return new Anim("ongle", c);
		}
		if (t < 52) return new Anim("ongle", 0.65F + ((t - 30) % 6.0F) / 6.0F * 0.45F);       // une griffure par traversée
		if (t < 60) return new Anim("takeoff", 0.3F + (t - 52) / 20.0F);
		if (t < HYBRID_IMPACT) return new Anim("hoo_in_air", (t - 60) / 20.0F);
		if (t < 86) return new Anim("hoo_in_ground", 0.35F + (t - HYBRID_IMPACT) / 20.0F);
		return null;
	}
}
