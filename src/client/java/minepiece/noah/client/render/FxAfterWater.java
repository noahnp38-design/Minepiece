package minepiece.noah.client.render;

/**
 * Interrupteur du mixin FxAfterWaterMixin : les effets translucides du mod sont dessinés après l'eau (vrai par défaut).
 * Les tests le coupent pour comparer avec l'ancien rendu, où l'eau disparaissait derrière les flammes.
 */
public final class FxAfterWater {
	public static volatile boolean enabled = true;

	private FxAfterWater() {}
}
