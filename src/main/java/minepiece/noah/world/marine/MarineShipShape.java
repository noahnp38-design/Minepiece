package minepiece.noah.world.marine;

/**
 * Forme du navire de guerre de la Marine (aucun bloc ici : seulement la géométrie, pour pouvoir la vérifier à part).
 * Repère local : x le long du navire (proue à +x), z en travers (symétrique : tout dépend de |z|), y = 0 premier bloc
 * d'air au-dessus de la mer (l'eau s'arrête en y = -1).
 *
 * La coque est construite par sections horizontales : pour chaque couche y, une demi-largeur réelle
 * {@link #halfWidth(int, int)} = plan(x) * galbe(x, y) ; la quille remonte vers la proue (étrave relevée) et un peu
 * vers la poupe ; le haut du bordé (tonture) monte vers le gaillard d'avant et la dunette.
 */
public final class MarineShipShape {
	private MarineShipShape() {}

	/** Demi-largeur maximale (au maître-bau, en y = 2). */
	public static final double BEAM = 9.0;
	/** Bouts de la coque. */
	public static final int BOW = 31, STERN = -31;

	/** Planchers : cale, faux-pont (équipage), pont principal ; gaillard d'avant ; dunette (pont arrière). */
	public static final int HOLD = -4, CREW = 0, DECK = 4, FORE = 8, POOP = 9;
	/** Début du gaillard d'avant (x >=) et de la superstructure arrière (x <=). */
	public static final int FORE_X = 19, POOP_X = -17;

	/** Demi-largeur en plan, à la couche la plus large : proue effilée, milieu plein, poupe large et arrondie. */
	public static double plan(double x) {
		if (x > BOW + 0.5 || x < STERN - 0.5) return 0;
		if (x >= 6) {
			double t = (x - 6) / 25.5;
			return t >= 1 ? 0 : BEAM * Math.pow(1 - Math.pow(t, 1.9), 0.75);
		}
		if (x <= -12) {
			double t = (-12 - x) / 19.5;
			return t >= 1 ? 0 : BEAM * Math.pow(1 - Math.pow(t, 2.4), 0.42);
		}
		return BEAM;
	}

	/** Bas de la coque (y réel) : quille à -7, l'étrave remonte jusqu'au-dessus de l'eau, la poupe remonte un peu. */
	public static double keel(double x) {
		if (x > 12) {
			double t = Math.min(1, (x - 12) / 19.0);
			return -7 + 7.5 * t * t;
		}
		if (x < -22) {
			double t = Math.min(1, (-22 - x) / 9.5);
			return -7 + 3 * t * t;
		}
		return -7;
	}

	private static double smooth(double t) {
		t = Math.max(0, Math.min(1, t));
		return t * t * (3 - 2 * t);
	}

	/**
	 * Haut du bordé (y du dernier bloc de coque, liseré bleu) : 5 au milieu (un bloc au-dessus du pont), monte à 9 au
	 * gaillard d'avant (jusqu'à l'étrave : le grand canon passe au-dessus) ; monte à 10 à la dunette.
	 */
	public static int top(int x) {
		double t;
		if (x > 11) {
			t = x <= FORE_X ? 5 + 4 * smooth((x - 11) / 8.0) : 9;
		} else if (x < -11) {
			t = 5 + 5 * smooth((-11 - x) / 6.0);
		} else {
			t = 5;
		}
		return (int) Math.round(t);
	}

	/** Galbe vertical : flancs droits à partir de y = 2 (pas de marches en dents de scie), arrondis vers la quille. */
	public static double girth(double x, double y) {
		if (y >= 2) return 1;
		double k = keel(x);
		double d = (2 - y) / (2 - k + 0.7);
		if (d >= 1) return 0;
		return Math.sqrt(1 - Math.pow(d, 2.4));
	}

	/** Demi-largeur réelle de la couche y à l'abscisse x (0 : pas de coque). */
	public static double halfWidth(int x, int y) {
		if (y < Math.ceil(keel(x) - 0.01) || y > top(x)) return 0;
		return plan(x) * girth(x, y);
	}

	/** Demi-largeur entière (dernier |z| plein) de la couche, sans tenir compte du haut du bordé ; -1 : rien. */
	public static int planHalf(int x, int y) {
		if (y < Math.ceil(keel(x) - 0.01)) return -1;
		double p = plan(x);
		if (p <= 0.2) return -1;
		double w = p * girth(x, y);
		if (w <= 0) return -1;
		return w < 0.45 ? 0 : (int) Math.floor(w + 0.45);
	}

	/** Demi-largeur entière (dernier |z| plein) ; -1 : pas de coque à cette couche. */
	public static int half(int x, int y) {
		return y > top(x) ? -1 : planHalf(x, y);
	}

	/** La case (x, y, z) est-elle dans la coque (bordé compris) ? */
	public static boolean inHull(int x, int y, int z) {
		int h = half(x, y);
		return h >= 0 && Math.abs(z) <= h;
	}

	/** Dans la forme en plan de la couche y (sans couper au haut du bordé). */
	public static boolean inPlan(int x, int y, int z) {
		int h = planHalf(x, y);
		return h >= 0 && Math.abs(z) <= h;
	}

	/**
	 * Case de bordé. Sous le pont principal : touche l'extérieur (côtés, bouts, dessous). Au-dessus : seulement les flancs
	 * et les bouts (pavois, murs de la dunette et du gaillard), pas les marches de la tonture.
	 */
	public static boolean shell(int x, int y, int z) {
		if (!inHull(x, y, z)) return false;
		boolean side = !inPlan(x + 1, y, z) || !inPlan(x - 1, y, z) || !inPlan(x, y, z + 1) || !inPlan(x, y, z - 1);
		return y <= DECK ? side || !inHull(x, y - 1, z) : side;
	}

	// ------------------------------------------------------------------ roues à aubes

	/** Roues à aubes : centre (x, y) et plans |z| de la roue (face intérieure, milieu, face extérieure). */
	public static final int WHEEL_X = -6, WHEEL_Y = 1, WHEEL_Z0 = 10, WHEEL_Z1 = 12;

	// ------------------------------------------------------------------ mâts

	/** Mâts sur l'axe : misaine (avant), grand mât, artimon (arrière). */
	public static final int FORE_MAST = 13, MAIN_MAST = 2, MIZZEN_MAST = -11;
}
