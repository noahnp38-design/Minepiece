package minepiece.noah.ability.galaxy;

import net.minecraft.util.Mth;

/**
 * Galaxy Impact : chronologie commune (ticks depuis le lancement, 20 par seconde). Le serveur (trajectoire, dégâts, sons),
 * le client (cinématique, effets, pose du joueur) et le script Blender (tools/blender/make_galaxy_style.py, qui lit ce
 * fichier pour poser les clés de l'animation) suivent tous ces mêmes temps.
 * <pre>
 *   0   PREP         jambes écartées, genoux fléchis, bras en arrière ; petits éclairs, pression aux pieds
 *   6   LAUNCH       poussée : propulsion verticale (rapide puis ralentie), onde sous les pieds, débris
 *   16  APEX         sommet : suspendu ; la caméra passe de trois quarts face
 *   30  CONCENTRATE  le Haki de l'Armement gagne le poing puis l'avant-bras ; éclairs du Roi de plus en plus grands
 *   50  PEAK         pression maximale : lumière rouge, anneaux autour du bras, éclairs géants, gros plans
 *   55  SILENCE      suspension dramatique (le son retombe)
 *   58  STRIKE       épaule ramenée, rotation du torse, le bras se déplie
 *   63  RELEASE      extension maximale : décharge, flash, anneau de compression, image d'impact
 *   64  WAVE         l'onde de pression descend du poing vers la zone visée
 *   70  IMPACT       l'onde touche le sol : dégâts, dôme, anneaux, fissures, débris
 *   96  DESCENT      le joueur redescend, bras croisés
 *   115 LAND         atterrissage : flexion, poussière, retour à la pose normale
 *   120 LENGTH       fin : caméra et contrôles rendus
 * </pre>
 */
public final class GalaxyTimeline {
	public static final int PREP = 0;
	public static final int LAUNCH = 6;
	public static final int APEX = 16;
	public static final int CONCENTRATE = 30;
	public static final int PEAK = 50;
	public static final int SILENCE = 55;
	public static final int STRIKE = 58;
	public static final int RELEASE = 63;
	public static final int WAVE = 64;
	public static final int IMPACT = 70;
	public static final int DESCENT = 96;
	public static final int LAND = 115;
	public static final int LENGTH = 120;

	private GalaxyTimeline() {}

	/** Avancement 0..1 de t entre a et b. */
	public static float progress(float t, float a, float b) {
		return Mth.clamp((t - a) / (b - a), 0.0F, 1.0F);
	}

	/** Montée : départ explosif, ralentit à l'approche du sommet (0..1). */
	public static double rise(double t) {
		double s = Mth.clamp((t - LAUNCH) / (double) (APEX - LAUNCH), 0.0, 1.0);
		return 1.0 - Math.pow(1.0 - s, 2.6);
	}

	/** Avancement de l'onde de pression, du poing (0) au sol (1) : très rapide, presque d'un coup. */
	public static float wave(float t) {
		float s = progress(t, WAVE, IMPACT);
		return s * s * (1.6F - 0.6F * s);
	}

	/** Descente : douce au départ, se pose en ralentissant (0..1). */
	public static double descent(double t) {
		double s = Mth.clamp((t - DESCENT) / (double) (LAND - DESCENT), 0.0, 1.0);
		return s * s * (3.0 - 2.0 * s);
	}
}
