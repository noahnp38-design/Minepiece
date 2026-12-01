package minepiece.noah.ability.hie;

import net.minecraft.world.phys.Vec3;

/**
 * Durées, dispositions et tailles des techniques du Hie Hie no Mi (Aokiji), partagées par le serveur (collisions,
 * dégâts, gel) et le client (animations : client/hie). Unité : ticks (20 = 1 s), blocs.
 */
public final class HieTimes {
	private HieTimes() {}

	// ================================================================== W — Ice Block : Partisan

	/** Nombre de lances. */
	public static final int W_COUNT = 6;
	/** Une lance apparaît tous les W_APPEAR ticks et se forme (cristallise de la pointe vers la hampe) en W_GROW ticks. */
	public static final int W_APPEAR = 1, W_GROW = 6;
	/** Départ de la première lance, écart entre deux départs. */
	public static final int W_FORM = 10, W_GAP = 2;
	/** Ordre des lances (formation et départ) : du centre vers les bords, en alternant. */
	public static final int[] W_ORDER = {2, 3, 1, 4, 0, 5};
	/** Vitesse (blocs par tick), portée, durée d'une lance plantée avant qu'elle ne se brise. */
	public static final double W_SPEED = 2.6, W_RANGE = 46.0;
	public static final int W_STUCK = 44;
	/** Longueur d'une lance (pointe -> bout de la hampe) et rayon de touche. */
	public static final float W_LEN = 2.9F;
	public static final double W_HIT_RADIUS = 0.55;
	/** Fin des départs (le lanceur est libéré). */
	public static final int W_END = W_FORM + (W_COUNT - 1) * W_GAP + 2;

	/** Rang de la lance i dans l'ordre de formation / départ. */
	public static int partisanRank(int i) {
		for (int k = 0; k < W_ORDER.length; k++) {
			if (W_ORDER[k] == i) {
				return k;
			}
		}
		return 0;
	}

	/** Début de la formation de la lance i. */
	public static int partisanAppear(int i) {
		return partisanRank(i) * W_APPEAR;
	}

	/** Départ de la lance i. */
	public static int partisanLaunch(int i) {
		return W_FORM + partisanRank(i) * W_GAP;
	}

	/**
	 * Position de repos de la lance i (centre de la lance) : en éventail au-dessus et un peu derrière le lanceur (pieds
	 * feet, tourné vers yawDeg), comme les lances qu'Aokiji forme autour de lui avant de les lancer.
	 */
	public static Vec3 partisanRest(Vec3 feet, float yawDeg, int i) {
		Vec3 fwd = forward(yawDeg);
		Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
		double a = Math.toRadians(-62.5 + 25.0 * i);
		double r = 1.75 + 0.18 * Math.abs(i - 2.5);
		return feet.add(0, 2.05, 0).add(fwd.scale(-0.45 + 0.1 * Math.abs(i - 2.5))).add(right.scale(Math.sin(a) * r)).add(0, Math.cos(a) * r, 0);
	}

	// ================================================================== X — Ice Time

	/** Fente vers l'avant (main tendue) : durée, vitesse. */
	public static final int X_LUNGE = 7;
	public static final double X_LUNGE_SPEED = 1.25;
	/** Portée de la main depuis le centre du lanceur (une cible plus proche est touchée tout de suite). */
	public static final double X_REACH = 1.7, X_START_RANGE = 3.4;
	/** La glace recouvre la cible depuis la main (le lanceur la tient), puis statue de glace. */
	public static final int X_SPREAD = 16, X_FROZEN = 70;
	/** Raté : la main frappe le sol, le givre court devant (longueur, demi-angle en cosinus), durée de l'effet. */
	public static final double X_MISS_LEN = 7.0, X_MISS_COS = 0.6;
	public static final int X_MISS_TICKS = 40;

	// ================================================================== C — Pheasant Beak

	/** Envergure de l'oiseau (blocs) pour une taille 1. */
	public static final float C_SPAN = 3.0F;

	// ================================================================== gel des créatures, éclats

	/** Durée de l'éclatement d'une statue de glace (éclats qui retombent) côté client. */
	public static final int ENCASE_BREAK = 26;

	// ================================================================== passif : corps de glace qui se brise

	/** Durée d'une brisure du corps (éclats qui partent, flottent puis reviennent se souder), en ticks. */
	public static final int SHATTER_TICKS = 22;
	/** Éclats partis (0..1), puis retour (1..0) à l'âge t d'une brisure. */
	public static float shatterOut(float t) {
		if (t < 0 || t >= SHATTER_TICKS) {
			return 0.0F;
		}
		if (t < 3.0F) {
			float k = t / 3.0F;
			return 1.0F - (1.0F - k) * (1.0F - k) * (1.0F - k);
		}
		if (t < 11.0F) {
			return 1.0F;
		}
		float k = (t - 11.0F) / (SHATTER_TICKS - 11.0F);
		k = Math.min(1.0F, k);
		return 1.0F - k * k * (3.0F - 2.0F * k);
	}

	// ================================================================== outils

	public static Vec3 forward(float yawDeg) {
		double yaw = Math.toRadians(yawDeg);
		return new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
	}
}
