package minepiece.noah.ability.mochi;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Durées, dispositions et trajectoires des techniques du Mochi Mochi no Mi, partagées par le serveur (collisions,
 * dégâts, déplacement réel des cibles) et le client (animations : client/mochi). Unité : ticks (20 = 1 s), blocs.
 */
public final class MochiTimes {
	private MochiTimes() {}

	// ================================================================== Z — Poing de Mochi

	/** Élan (le mochi enveloppe le bras et forme le poing), propulsion, poing collé à la cible, rétraction. */
	public static final int Z_WIND = 7, Z_LAUNCH = 4, Z_HOLD = 4, Z_RETRACT = 12;
	/** Tick de l'impact. */
	public static final int Z_HIT = Z_WIND + Z_LAUNCH;
	public static final int Z_TOTAL = Z_HIT + Z_HOLD + Z_RETRACT;
	public static final double Z_RANGE = 15.0;
	/** Taille du poing géant (demi-largeur ~ 0,47 x) : bien plus grand qu'un personnage. */
	public static final float Z_FIST = 2.2F;

	// ================================================================== C — Fusillade de Mochi (constantes V_*)

	public static final int V_RINGS = 6;
	/** Anneaux formés (l'un après l'autre) ; poings formés et armés ; fin de la rafale (un coup par tick avant). */
	public static final int V_FORM = 12, V_COCK = 20, V_BARRAGE_END = 52;
	/** Un poing de la rafale : aller, retour. */
	public static final int V_PUNCH_OUT = 2, V_PUNCH_BACK = 3;
	/** Coup final : grand anneau et poing géant qui se forment, départ (traverse l'anneau), impact ; fin. */
	public static final int V_BIG_FORM = 52, V_FINAL_LAUNCH = 64, V_FINAL_HIT = 68, V_END = 100;
	public static final double V_RANGE = 18.0;
	public static final float V_FIST = 1.0F, V_BIG_FIST = 2.5F;
	/** Anneaux : côté (droite +), hauteur, avant (+) / arrière (-), grand rayon. */
	private static final float[][] RINGS = {
			{2.3F, 1.05F, -0.35F, 1.05F},
			{-2.3F, 1.05F, -0.35F, 1.05F},
			{3.25F, 2.75F, -0.95F, 1.15F},
			{-3.25F, 2.75F, -0.95F, 1.15F},
			{1.45F, 4.05F, -0.85F, 1.0F},
			{-1.45F, 4.05F, -0.85F, 1.0F}};
	/** Grand anneau du coup final, derrière et au-dessus du joueur. */
	private static final float[] BIG_RING = {0.0F, 3.4F, -2.7F, 2.15F};
	/** Ordre des coups : alternance droite / gauche, bas / haut. */
	public static final int[] ORDER = {0, 3, 4, 1, 2, 5};

	/** Centre de l'anneau i (-1 : grand anneau) pour un joueur aux pieds feet, tourné vers yawDeg. */
	public static Vec3 ringPos(Vec3 feet, float yawDeg, int i) {
		float[] r = i < 0 ? BIG_RING : RINGS[i];
		Vec3 fwd = forward(yawDeg);
		Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
		return feet.add(right.scale(r[0])).add(0, r[1], 0).add(fwd.scale(r[2]));
	}

	public static float ringRadius(int i) {
		return i < 0 ? BIG_RING[3] : RINGS[i][3];
	}

	/** Début de la formation de l'anneau i (ils apparaissent l'un après l'autre). */
	public static float ringBirth(int i) {
		return i < 0 ? V_BIG_FORM : i * 1.4F;
	}

	public static Vec3 forward(float yawDeg) {
		double yaw = Math.toRadians(yawDeg);
		return new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
	}

	// ================================================================== X — Rivière de Mochi

	/** Le mochi coule de la main au sol, la rivière s'étale ; une cible est tenue X_HOLD ticks puis frappée. */
	public static final int X_POUR = 5, X_SPREAD = 22, X_HOLD = 14, X_SLAM_RISE = 5, X_RECEDE = 18, X_END = 70;
	public static final double X_LENGTH = 17.0, X_HALF_WIDTH = 2.6;
	public static final int X_MAX_GRABS = 6;

	/** Distance atteinte par le front de la rivière (0 avant que le mochi touche le sol). */
	public static float riverFront(float age) {
		return (float) X_LENGTH * easeOut((age - X_POUR) / X_SPREAD);
	}

	/** Demi-largeur de la rivière à la distance s : s'élargit en avançant, bords ondulés. */
	public static float riverHalfWidth(float s) {
		return (float) X_HALF_WIDTH * (0.55F + 0.45F * Math.min(1.0F, s / 5.0F)) * (1.0F + 0.1F * Mth.sin(s * 0.9F));
	}

	/** Décalage latéral du lit (méandre doux). */
	public static float riverMeander(float s) {
		return 0.55F * Mth.sin(s * 0.33F) * Math.min(1.0F, s / 4.0F);
	}

	// ================================================================== V — Buzz Cut Mochi (constantes C_*)

	/*
	 * Déroulé :
	 *  PREP    élan d'un coup de poing : le bras droit se change en mochi, un gros poing se forme devant l'épaule et recule ;
	 *  REACH   le coup part : le bras s'étire tout droit, le poing file vers l'ennemi et le frappe ;
	 *  STICK   le poing reste collé à l'ennemi (la pâte s'écrase et l'enveloppe), puis gonfle en une énorme masse ovoïde
	 *          hérissée de pointes (noire avec le Haki) : l'ennemi est pris dedans ;
	 *  PULL    le bras ramène l'ennemi, collé au bout de la masse, sur le cercle ;
	 *  SPIN    trois tours complets autour du lanceur, À PLAT et à hauteur constante (la masse et l'ennemi ne montent
	 *          pas) ; le lanceur NE TOURNE PAS : seul le mochi tourne (le bras fait un lasso au-dessus de sa tête) ; à chaque
	 *          tour la masse va plus vite et s'éloigne (le bras s'allonge : spirale) ;
	 *  LIFT    sur son élan, la masse monte petit à petit jusqu'à la verticale, haut dans le ciel, bras tendu droit vers
	 *          le haut ;
	 *  HOLD    temps d'arrêt en haut, bras droit ; le lanceur plante son pied (le sol se fend) et arme le coup (le bras
	 *          bascule un peu en arrière) ;
	 *  SMASH   le bras, raide comme le manche d'un marteau, s'abat vers l'avant : la masse (la tête du marteau) écrase
	 *          l'ennemi au sol ;
	 *  SPLAT   arrêt bref au contact, la masse se comprime puis se détend ; cratère, onde de choc, poussière, roches ;
	 *  RETRACT le bras se rétracte et redevient un bras normal.
	 */
	public static final int C_PREP = 7, C_REACH = 4, C_STICK = 8, C_PULL = 14, C_SPIN = 60, C_LIFT = 22, C_HOLD = 7, C_SMASH = 5, C_SPLAT = 10,
			C_RETRACT = 16;
	/** Tours complets à plat pendant SPIN. */
	public static final int C_TURNS = 3;
	/** Tick de la saisie (depuis le lancement). */
	public static final int C_GRAB = C_PREP + C_REACH;
	/** Débuts des phases, en ticks depuis la saisie. */
	public static final int C_SPIN_AT = C_PULL, C_LIFT_AT = C_SPIN_AT + C_SPIN, C_HOLD_AT = C_LIFT_AT + C_LIFT, C_SMASH_AT = C_HOLD_AT + C_HOLD;
	/** Impact au sol et libération (depuis la saisie). */
	public static final int C_IMPACT = C_SMASH_AT + C_SMASH;
	public static final int C_RELEASE = C_IMPACT + C_SPLAT;
	/** Durée totale si la saisie réussit (depuis le lancement). */
	public static final int C_TOTAL = C_GRAB + C_RELEASE + C_RETRACT;
	public static final double C_RANGE = 11.0;
	/** Distance de l'écrasement devant le lanceur (raccourcie si un mur est plus près). */
	public static final double C_SLAM_DIST = 8.0;
	/**
	 * Rayon de la masse ; épaule (au-dessus des pieds) ; rotation à plat : rayon au premier tour, rayon à la fin du
	 * troisième, hauteur du centre de la masse (constante ; la cible passe au-dessus d'une marche d'un bloc) ; longueur du
	 * bras tendu à la verticale ; bascule en arrière avant le coup (rad).
	 */
	public static final float C_MASS = 1.3F, C_SHOULDER = 1.4F, C_SPIN_R0 = 4.0F, C_SPIN_R1 = 8.5F, C_SPIN_Y = 2.0F, C_TOP = 12.5F,
			C_WINDUP = 0.22F;
	/** Taille du poing qui part frapper et saisir l'ennemi (comme le Poing de Mochi). */
	public static final float C_FIST = 1.1F;
	/** Sens de rotation (vue de dessus) : de la droite vers la gauche en passant devant, comme un coup du bras droit. */
	public static final int C_DIR = -1;

	/**
	 * Trajectoire de Buzz Cut après la saisie, identique sur le serveur (qui déplace réellement la cible) et sur les
	 * clients (qui dessinent la masse et le bras). La cible est collée au bout de la masse : son centre est
	 * {@link #mass} + {@link #attach} x {@link #off}.
	 */
	public static final class BuzzPath {
		public final Vec3 feet, fwd, slam, grabCenter, shoulder;
		/** a0 : angle de départ ; rise : angle encore parcouru pendant la montée ; base, e0 : bras (longueur, élévation) à la fin des tours. */
		public final double a0, rise, off, h, base, e0;

		/**
		 * @param feet pieds du lanceur à la saisie ; slam : point d'écrasement (au sol) ; a0 : angle horizontal (atan2 z, x)
		 *             de la cible vue du lanceur ; dist, dy : position du centre de la cible à la saisie (distance horizontale,
		 *             hauteur au-dessus des pieds du lanceur) ; w, h : taille de la cible.
		 */
		public BuzzPath(Vec3 feet, Vec3 slam, double a0, double dist, double dy, double w, double h) {
			this.feet = feet;
			this.slam = slam;
			this.a0 = a0;
			this.h = h;
			this.off = offset(w);
			this.shoulder = feet.add(0, C_SHOULDER, 0);
			this.grabCenter = feet.add(Math.cos(a0) * dist, dy, Math.sin(a0) * dist);
			Vec3 f = new Vec3(slam.x - feet.x, 0, slam.z - feet.z);
			this.fwd = f.lengthSqr() < 1.0E-6 ? new Vec3(Math.cos(a0), 0, Math.sin(a0)) : f.normalize();
			double dyArm = C_SPIN_Y - C_SHOULDER;
			this.base = Math.sqrt(C_SPIN_R1 * C_SPIN_R1 + dyArm * dyArm);
			this.e0 = Math.atan2(dyArm, C_SPIN_R1);
			// vitesse à la fin des trois tours, reprise au début de la montée (pas d'à-coup), puis freinée jusqu'à l'arrêt en haut
			double v0 = C_TURNS * Math.PI * 2 * (SPIN_A + 2 * SPIN_B + 3 * SPIN_C) / C_SPIN;
			this.rise = v0 * C_LIFT / 3.0;
		}

		/** Distance du centre de la masse au centre de la cible (la cible est à moitié enfoncée dans la pâte, au bout). */
		public static double offset(double w) {
			return C_MASS * 1.1 + w * 0.35;
		}

		/** Avancement des trois tours : lent au début, de plus en plus rapide (A + B + C = 1). */
		private static final double SPIN_A = 0.2, SPIN_B = 0.35, SPIN_C = 0.45;

		private static double progress(double u) {
			u = Math.max(0, Math.min(1, u));
			return SPIN_A * u + SPIN_B * u * u + SPIN_C * u * u * u;
		}

		/** Angle de la masse sur le cercle à plat (u : 0..1) : trois tours complets, de plus en plus vite. */
		public double theta(double u) {
			return a0 + C_DIR * C_TURNS * Math.PI * 2 * progress(u);
		}

		/** Rayon de la rotation (u : 0..1) : la masse s'éloigne à chaque tour (spirale). */
		public static double radius(double u) {
			return C_SPIN_R0 + (C_SPIN_R1 - C_SPIN_R0) * progress(u);
		}

		/** Rotation à plat (u : 0..1) : la masse tourne à hauteur constante, de plus en plus vite et de plus en plus loin. */
		public Vec3 spin(double u) {
			double th = theta(u), r = radius(u);
			return feet.add(Math.cos(th) * r, C_SPIN_Y, Math.sin(th) * r);
		}

		/** Montée (k : 0..1) : angle horizontal de la masse, qui finit son élan en ralentissant jusqu'à l'arrêt. */
		public double riseAngle(double k) {
			k = Math.max(0, Math.min(1, k));
			return theta(1) + C_DIR * rise * (3 * k - 3 * k * k + k * k * k);
		}

		/** Montée (k : 0..1) : élévation du bras, de l'horizontale à la verticale, petit à petit. */
		public double riseElevation(double k) {
			return e0 + (Math.PI * 0.5 - e0) * sm((float) k);
		}

		/** Montée (k : 0..1) : le bras s'allonge pour porter la masse haut dans le ciel. */
		public double riseLength(double k) {
			return base + (C_TOP - base) * sm((float) k);
		}

		/** Point de la sphère du bras (centre : l'épaule) à l'angle horizontal az et à l'élévation el. */
		public Vec3 onArm(double az, double el, double r) {
			return shoulder.add(Math.cos(az) * Math.cos(el) * r, Math.sin(el) * r, Math.sin(az) * Math.cos(el) * r);
		}

		/** Point du plan vertical du coup (vers l'avant) : élévation el (au-delà de pi/2 : en arrière), distance r de l'épaule. */
		public Vec3 inPlane(double el, double r) {
			return shoulder.add(fwd.scale(Math.cos(el) * r)).add(0, Math.sin(el) * r, 0);
		}

		/** Masse à la verticale au-dessus du lanceur, bras tendu droit. */
		public Vec3 apex() {
			return shoulder.add(0, C_TOP, 0);
		}

		/** Centre de la masse au moment de l'impact (posée sur la cible écrasée au sol). */
		public Vec3 slamMass() {
			return slam.add(0, h * 0.5 + off, 0);
		}

		/** Élévation du bras pendant l'arrêt en haut (k : 0..1) : droit, puis il bascule un peu en arrière pour armer le coup. */
		private static double holdElevation(double k) {
			return Math.PI * 0.5 + C_WINDUP * sm((float) ((k - 0.4) / 0.6));
		}

		/** Coup de marteau (k : 0..1, de plus en plus vite). */
		private static double swing(double tau) {
			double k = Math.max(0, Math.min(1, (tau - C_SMASH_AT) / C_SMASH));
			return k * k;
		}

		/** Élévation du bras au moment de l'impact. */
		private double impactElevation() {
			Vec3 d = slamMass().subtract(shoulder);
			return Math.atan2(d.y, horizontal(d));
		}

		/** Centre de la masse tau ticks après la saisie. */
		public Vec3 mass(double tau) {
			if (tau < C_SPIN_AT) {
				Vec3 d0 = grabCenter.subtract(shoulder).normalize();
				Vec3 m0 = grabCenter.subtract(d0.scale(off));
				return m0.lerp(spin(0), pull(tau));
			}
			if (tau < C_LIFT_AT) {
				return spin((tau - C_SPIN_AT) / C_SPIN);
			}
			if (tau < C_HOLD_AT) {
				double k = (tau - C_LIFT_AT) / C_LIFT;
				return onArm(riseAngle(k), riseElevation(k), riseLength(k));
			}
			if (tau < C_SMASH_AT) {
				return inPlane(holdElevation((tau - C_HOLD_AT) / C_HOLD), C_TOP);
			}
			if (tau < C_IMPACT) {
				// le bras reste droit (manche du marteau) et tourne autour de l'épaule jusqu'au sol, de plus en plus vite
				double s = swing(tau);
				double r1 = slamMass().distanceTo(shoulder);
				double el0 = holdElevation(1);
				return inPlane(el0 + (impactElevation() - el0) * s, C_TOP + (r1 - C_TOP) * s);
			}
			return slamMass();
		}

		/** Direction (unitaire) du centre de la masse vers la cible collée au bout. */
		public Vec3 attach(double tau) {
			if (tau < C_SPIN_AT) {
				Vec3 d0 = grabCenter.subtract(shoulder).normalize(), d1 = new Vec3(Math.cos(a0), 0, Math.sin(a0));
				return d0.lerp(d1, pull(tau)).normalize();
			}
			if (tau < C_LIFT_AT) {
				// au bout, vers l'extérieur, à l'horizontale : la cible tourne exactement à la même hauteur
				double th = theta((tau - C_SPIN_AT) / C_SPIN);
				return new Vec3(Math.cos(th), 0, Math.sin(th));
			}
			if (tau < C_HOLD_AT) {
				// au bout du bras, vers l'extérieur (de l'horizontale à la verticale)
				double k = (tau - C_LIFT_AT) / C_LIFT;
				double az = riseAngle(k), el = riseElevation(k) - e0 * (1 - sm((float) k));
				return new Vec3(Math.cos(az) * Math.cos(el), Math.sin(el), Math.sin(az) * Math.cos(el));
			}
			// la cible passe sur la face avant de la masse (la face qui frappe), puis se retrouve dessous au contact
			double phi;
			if (tau < C_SMASH_AT) {
				phi = Math.PI * 0.5 + (C_WINDUP - Math.PI * 0.5) * sm((float) ((tau - C_HOLD_AT) / C_HOLD));
			} else if (tau < C_IMPACT) {
				phi = C_WINDUP + (-Math.PI * 0.5 - C_WINDUP) * swing(tau);
			} else {
				return new Vec3(0, -1, 0);
			}
			return fwd.scale(Math.cos(phi)).add(0, Math.sin(phi), 0).normalize();
		}

		/** Centre de la cible tau ticks après la saisie. */
		public Vec3 target(double tau) {
			return mass(tau).add(attach(tau).scale(off));
		}

		/** Pieds de la cible tau ticks après la saisie (ce que le serveur impose). */
		public Vec3 targetFeet(double tau) {
			return target(tau).subtract(0, h * 0.5, 0);
		}

		/** Orientation du corps du lanceur (lacet Minecraft, degrés) : il reste face à l'avant, seul le mochi tourne. */
		public float yaw(double tau) {
			return (float) Math.toDegrees(Math.atan2(fwd.z, fwd.x)) - 90.0F;
		}

		/** Rotation à plat : avancement (0..1) pour l'étirement de la pâte, -1 en dehors des trois tours. */
		public static float spinPhase(double tau) {
			double u = (tau - C_SPIN_AT) / C_SPIN;
			return u < 0 || u > 1 ? -1.0F : (float) u;
		}

		/** Traction vers le cercle (0..1) : rien tant que le poing colle et gonfle (STICK), puis le bras tire. */
		private static double pull(double tau) {
			return sm((float) ((tau - C_STICK) / (C_PULL - C_STICK)));
		}

		private static double horizontal(Vec3 v) {
			return Math.sqrt(v.x * v.x + v.z * v.z);
		}
	}

	// ================================================================== courbes

	public static Vec3 bezier(Vec3 a, Vec3 c, Vec3 b, double t) {
		double k = 1 - t;
		return a.scale(k * k).add(c.scale(2 * k * t)).add(b.scale(t * t));
	}

	public static float easeOut(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return 1 - (1 - x) * (1 - x) * (1 - x);
	}

	public static float sm(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}
}
