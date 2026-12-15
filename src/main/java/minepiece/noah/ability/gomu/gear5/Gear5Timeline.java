package minepiece.noah.ability.gomu.gear5;

/**
 * Chronologies du Gear 5, partagées par le serveur (gameplay) et les clients (animations, caméra, sons). Toutes les phases
 * se calculent à partir du tick de départ envoyé par le serveur : un témoin qui arrive au milieu voit la bonne phase.
 */
public final class Gear5Timeline {
	private Gear5Timeline() {}

	// ------------------------------------------------------------------ premier éveil (20 s = 400 ticks)
	public static final int AWAKEN_TICKS = 400;
	/** 0-3 s : la chute. */
	public static final int FALL_END = 60;
	/** 3-6 s : le silence, battements de cœur. */
	public static final int SILENCE_END = 120;
	/** 6-10 s : les tambours de la libération (impulsions à 6, 7, 8, 9 et 10 s). */
	public static final int DRUMS_END = 200;
	public static final int[] PULSE_TICKS = {120, 140, 160, 180, 200};
	public static final float[] PULSE_RADII = {1.0F, 2.0F, 3.0F, 5.0F, 8.0F};
	/** Battements de cœur du silence (le dernier se fond dans le premier tambour). */
	public static final int[] HEART_TICKS = {64, 82, 98, 110};
	/** 10-15 s : la transformation (vague blanche des mains à la tête, lévitation). */
	public static final int TRANSFORM_END = 300;
	/** 15-18 s : la libération (aspiration 0,3 s, flash, onde de 15 blocs). */
	public static final int SUCK_END = 306;
	public static final int LIBERATION_END = 360;
	public static final double LIBERATION_RADIUS = 15.0;
	/** 18-20 s : le réveil (atterrissage, rire, soin complet). */
	public static final int LANDING_TICK = 366;
	public static final int HEAL_TICK = 372;

	// ------------------------------------------------------------------ activations suivantes (2,5 s)
	/** 0-0,5 tête baissée ; 0,5-1 compression ; 1-1,5 vapeur et éclairs ; 1,5-2 onde ; 2-2,5 rebond. */
	public static final int[] TRANSITION_MARKS = {10, 20, 30, 40, 50};

	// ------------------------------------------------------------------ phases (Gear5State.phase)
	public static final byte NONE = 0;
	public static final byte AWAKENING = 1;
	public static final byte TRANSITION = 2;
	public static final byte ACTIVE = 3;
	public static final byte EXITING = 4;
	public static final byte EXHAUSTED = 5;

	// ------------------------------------------------------------------ techniques (Gear5State.ability)
	public static final byte AB_NONE = 0;
	public static final byte AB_GIGANT = 1;
	public static final byte AB_KAMINARI = 2;
	public static final byte AB_GATLING = 3;
	public static final byte AB_BAJRANG = 4;
	public static final byte AB_SHIELD = 5;
	public static final byte AB_SUPERJUMP = 6;

	/** Kaminari : le bras se lève, l'éclair descend et se laisse attraper à 0,6 s. */
	public static final int KAMINARI_CATCH = 12;
	/** Lancer : rotation du torse puis départ de l'éclair. */
	public static final int KAMINARI_THROW = 7;
	public static final int KAMINARI_TRAVEL = 5;
	/** Bajrang Gun : descente du poing, compression de l'air avant contact. */
	public static final int BAJRANG_FALL = 14;
	public static final int BAJRANG_RETRACT = 24;
	public static final int GATLING_WINDUP = 6;
	public static final int GATLING_FINISH = 8;
	public static final int GIGANT_DEFLATE = 20;

	/** Vrai si la phase dessine le corps transformé (peau blanche, vapeur). */
	public static boolean transformed(byte phase) {
		return phase == AWAKENING || phase == TRANSITION || phase == ACTIVE || phase == EXITING;
	}

	/** Diamètre visé du Bajrang Gun après t ticks de charge. */
	public static double bajrangDiameter(double[] table, int chargeTicks) {
		double s = chargeTicks / 20.0;
		if (s <= 1.0) {
			return table[0] * Math.max(0.35, s);
		}
		int i = (int) Math.floor(s) - 1;
		if (i >= table.length - 1) {
			return table[table.length - 1];
		}
		double f = s - Math.floor(s);
		return table[i] + (table[i + 1] - table[i]) * f;
	}

	/** Hauteur du super saut après t ticks de charge (0,5 / 1 / 2 / 3 s, interpolé). */
	public static double superJumpHeight(double[] table, int chargeTicks) {
		double s = chargeTicks / 20.0;
		double[] at = {0.5, 1.0, 2.0, 3.0};
		if (s <= at[0]) {
			return table[0] * Math.max(0.4, s / at[0]);
		}
		for (int i = 0; i < at.length - 1; i++) {
			if (s <= at[i + 1]) {
				double f = (s - at[i]) / (at[i + 1] - at[i]);
				return table[i] + (table[i + 1] - table[i]) * f;
			}
		}
		return table[table.length - 1];
	}

	/**
	 * Atterrissage : rayon et profondeur du bol selon la hauteur de chute (2/2/0,25, 5/4/0,5, 10/6/0,85, 20/9/1,25,
	 * 40+/12/2), interpolés. Renvoie {rayon, profondeur}.
	 */
	public static double[] landing(double fall) {
		double[][] t = {{2, 2, 0.25}, {5, 4, 0.50}, {10, 6, 0.85}, {20, 9, 1.25}, {40, 12, 2.0}};
		if (fall <= t[0][0]) {
			double f = Math.max(0.0, fall / t[0][0]);
			return new double[] {t[0][1] * (0.5 + 0.5 * f), t[0][2] * f};
		}
		for (int i = 0; i < t.length - 1; i++) {
			if (fall <= t[i + 1][0]) {
				double f = (fall - t[i][0]) / (t[i + 1][0] - t[i][0]);
				return new double[] {t[i][1] + (t[i + 1][1] - t[i][1]) * f, t[i][2] + (t[i + 1][2] - t[i][2]) * f};
			}
		}
		return new double[] {t[4][1], t[4][2]};
	}
}
