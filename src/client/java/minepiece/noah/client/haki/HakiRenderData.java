package minepiece.noah.client.haki;

import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;

/** Données de Haki copiées dans l'état de rendu des entités (calculées une fois par image dans extractRenderState). */
public final class HakiRenderData {
	/** Haki de l'Armement : skin durci à utiliser à la place du skin normal (null = skin normal), voir buso/BusoSkin. */
	public static final RenderStateDataKey<net.minecraft.resources.Identifier> BUSO_SKIN = RenderStateDataKey.create(() -> "minepiece buso skin");
	/** Image d'animation des arcs noirs et rouges (imprégnation des Rois), -1 = aucun. */
	public static final RenderStateDataKey<Integer> KING_FRAME = RenderStateDataKey.create(() -> "minepiece haki king frame");
	/** Yeux rouges (Observation). */
	public static final RenderStateDataKey<Boolean> EYES = RenderStateDataKey.create(() -> "minepiece haki eyes");
	/** Pose de Haki (avec le bit PERFECT) et temps écoulé (ticks). */
	public static final RenderStateDataKey<Integer> POSE = RenderStateDataKey.create(() -> "minepiece haki pose");
	public static final RenderStateDataKey<Float> POSE_TIME = RenderStateDataKey.create(() -> "minepiece haki pose time");
	/** KO du Haki des Rois (toutes les entités vivantes) : variante (1..4, +8 = se relève) et temps écoulé. */
	public static final RenderStateDataKey<Integer> KO = RenderStateDataKey.create(() -> "minepiece haki ko");
	public static final RenderStateDataKey<Float> KO_TIME = RenderStateDataKey.create(() -> "minepiece haki ko time");

	private HakiRenderData() {}
}
