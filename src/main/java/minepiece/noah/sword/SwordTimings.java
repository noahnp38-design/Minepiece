package minepiece.noah.sword;

/**
 * Durées des animations de dégainage et de rangement, en ticks (20 par seconde). Partagées par le serveur (machine à
 * états) et le client (poses). tools/blender/make_sword_anims.py lit ces constantes (expressions régulières) pour poser
 * les animations à la même durée : après un changement ici, relancer le script Blender.
 */
public final class SwordTimings {
	private SwordTimings() {}

	// Dégainage (0,7 s, 1 s, 1,5 s)
	public static final int DRAW_ITTORYU = 14;
	public static final int DRAW_NITORYU = 20;
	public static final int DRAW_SANTORYU = 30;
	// Rangement : la garde rejoint le fourreau (claquement) à la fin
	public static final int SHEATHE_ITTORYU = 16;
	public static final int SHEATHE_NITORYU = 22;
	public static final int SHEATHE_SANTORYU = 34;
	/** Dégainage éclair des techniques Iai : la lame sort pendant l'attaque elle-même. */
	public static final int DRAW_IAI = 4;

	public static int draw(SwordStyle style, boolean iai) {
		if (iai) return DRAW_IAI;
		return switch (style) {
			case ITTORYU -> DRAW_ITTORYU;
			case NITORYU -> DRAW_NITORYU;
			case SANTORYU -> DRAW_SANTORYU;
		};
	}

	public static int sheathe(SwordStyle style) {
		return switch (style) {
			case ITTORYU -> SHEATHE_ITTORYU;
			case NITORYU -> SHEATHE_NITORYU;
			case SANTORYU -> SHEATHE_SANTORYU;
		};
	}
}
