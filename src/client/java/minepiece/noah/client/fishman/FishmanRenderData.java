package minepiece.noah.client.fishman;

import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;

/** Données de rendu d'un Homme-Poisson, calculées dans AvatarRendererMixin (extractRenderState). */
public final class FishmanRenderData {
	/** Espèce (null = pas un Homme-Poisson). */
	public static final RenderStateDataKey<FishmanSpecies> SPECIES = RenderStateDataKey.create(() -> "minepiece fishman species");

	/** Vrai : branchies dessinées sur les côtés de la tête du joueur (faux si une transformation remplace la tête). */
	public static final RenderStateDataKey<Boolean> GILLS = RenderStateDataKey.create(() -> "minepiece fishman gills");

	/** Immersion lissée (0 hors de l'eau, 1 dans l'eau) : branchies et ailerons. */
	public static final RenderStateDataKey<Float> WATER = RenderStateDataKey.create(() -> "minepiece fishman water");

	private FishmanRenderData() {}
}
