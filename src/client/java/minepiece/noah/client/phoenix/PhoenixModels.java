package minepiece.noah.client.phoenix;

import minepiece.noah.MinePiece;
import net.minecraft.resources.Identifier;

/**
 * Modèles Blockbench du phénix, lus dans assets/minepiece/phoenix (générés par tools/phoenix/MakePhoenix.java, modifiables
 * dans Blockbench) et la texture commune (atlas). Chargés à la première utilisation ; rechargés avec les ressources (F3+T).
 */
public final class PhoenixModels {
	public static final Identifier ATLAS = MinePiece.id("textures/entity/phoenix/phoenix_atlas.png");
	/**
	 * Surcouche de feu animée des ailes hybrides : 8 images aux mêmes UV que l'atlas (filaments de flamme qui coulent
	 * vers la pointe des flammes), jouées en boucle par-dessus les ailes (générées par tools/phoenix/Atlas.java).
	 */
	public static final Identifier[] FIRE = new Identifier[8];

	/** Texture propre du phénix complet (généré par tools/phoenix/FullAtlas.java) et sa surcouche de feu animée. */
	public static final Identifier FULL_ATLAS = MinePiece.id("textures/entity/phoenix/phoenix_full_atlas.png");
	public static final Identifier[] FULL_FIRE = new Identifier[8];

	static {
		for (int i = 0; i < FIRE.length; i++) FIRE[i] = MinePiece.id("textures/entity/phoenix/phoenix_fire_" + i + ".png");
		for (int i = 0; i < FULL_FIRE.length; i++) FULL_FIRE[i] = MinePiece.id("textures/entity/phoenix/phoenix_full_fire_" + i + ".png");
	}
	/** Échelle d'affichage du phénix complet (envergure ~6 blocs, corps ~3 blocs). */
	public static final float FULL_SCALE = 0.85F;

	private static BbModel hybrid, full, bird, feathers;

	private PhoenixModels() {}

	public static BbModel hybrid() {
		if (hybrid == null) hybrid = BbModel.load("tori_tori_phoenix_hybrid");
		return hybrid;
	}

	public static BbModel full() {
		if (full == null) {
			full = BbModel.load("tori_tori_phoenix_full");
			full.flatFire = true;     // l oiseau entier est du feu : jamais assombri par l éclairage des entités
		}
		return full;
	}

	public static BbModel bird() {
		if (bird == null) bird = BbModel.load("tori_tori_phoenix_blue_bird");
		return bird;
	}

	public static BbModel feathers() {
		if (feathers == null) feathers = BbModel.load("tori_tori_phoenix_feathers");
		return feathers;
	}

	/** Oublie les modèles (rechargement des ressources). */
	public static void reload() {
		hybrid = full = bird = feathers = null;
	}
}
