package minepiece.noah.client.phoenix;

/**
 * Modèles du phénix V2 (tools/blender/make_phoenix_models.py) :
 *  - squelettes et animations : phoenix_hybrid_v2.bbmodel, phoenix_full_v2.bbmodel (os et noms de l'ancien modèle, sans
 *    cubes ; animations de vol et de repos refaites dans Blender, les autres reprises) ;
 *  - maillages lisses : phoenix_hybrid_v2.phx, phoenix_full_v2.phx, phoenix_feathers_v2.phx (PhxMesh).
 * Chargés à la première utilisation ; oubliés à chaque connexion (rechargement des ressources).
 */
public final class PhoenixModels {
	/** Échelle d'affichage du phénix complet (voir PhoenixAnim.FULL_SCALE : envergure ~13 blocs, ~4 blocs de haut). */
	public static final float FULL_SCALE = minepiece.noah.ability.phoenix.PhoenixAnim.FULL_SCALE;
	/** Rapport à la taille d'origine (effets réglés pour l'ancien oiseau de 0,85). */
	public static final float FULL_K = minepiece.noah.ability.phoenix.PhoenixAnim.FULL_GROWTH;

	private static BbModel hybrid, full;
	private static PhxMesh hybridMesh, fullMesh, featherMesh;

	private PhoenixModels() {}

	public static BbModel hybrid() {
		if (hybrid == null) hybrid = BbModel.load("phoenix_hybrid_v2");
		return hybrid;
	}

	public static BbModel full() {
		if (full == null) full = BbModel.load("phoenix_full_v2");
		return full;
	}

	public static PhxMesh hybridMesh() {
		if (hybridMesh == null) hybridMesh = PhxMesh.load("phoenix_hybrid_v2");
		return hybridMesh;
	}

	public static PhxMesh fullMesh() {
		if (fullMesh == null) fullMesh = PhxMesh.load("phoenix_full_v2");
		return fullMesh;
	}

	/** Trois plumes de flamme de la Tempête (os feather_a, feather_b, feather_c ; pointe vers -z, ~11 pixels). */
	public static PhxMesh featherMesh() {
		if (featherMesh == null) featherMesh = PhxMesh.load("phoenix_feathers_v2");
		return featherMesh;
	}

	/** Oublie les modèles (rechargement des ressources). */
	public static void reload() {
		hybrid = full = null;
		hybridMesh = fullMesh = featherMesh = null;
	}
}
