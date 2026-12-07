package minepiece.noah.ability.neko;

/**
 * GÉNÉRÉ par tools/blender/make_neko_rokuogan.py (ne pas modifier à la main) : Sai Dai Rin : Rokuōgan de l'hybride,
 * cinématique faite dans Blender. Instants (ticks) et centre de la cible tenue par la queue, tick par tick, en pixels du
 * modèle (Blockbench : +X à droite, +Y en haut, -Z devant ; pieds du lanceur en 0).
 */
public final class NekoRokuogan {
	/** Durée de la technique (ticks). */
	public static final int TICKS = 80;
	/** La queue saisit la cible ; l'a tirée devant lui ; l'a enroulée ; soulevée ; poings posés ; onde ; queue rentrée. */
	public static final int GRAB = 6, PULLED = 10, WRAPPED = 18, LIFTED = 34, CONTACT = 42, BLAST = 50, FREE = 64;
	/** Longue queue affichée (la queue du modèle est cachée entre les deux). */
	public static final int TAIL_ON = 3, TAIL_OFF = 66;
	/** Milieu des deux poings au moment de l'onde (pixels du modèle). */
	public static final float FIST_X = 0.00F, FIST_Y = 32.36F, FIST_Z = -30.75F;

	/** Centre de la cible tenue, du tick 0 au tick de l'onde (avant PULLED : position de démonstration, à 4 blocs). */
	private static final float[][] HOLD = {
			{0.00F, 15.60F, -64.00F},
			{0.00F, 15.60F, -64.00F},
			{0.00F, 15.60F, -64.00F},
			{0.00F, 15.60F, -64.00F},
			{0.00F, 15.60F, -64.00F},
			{0.00F, 15.60F, -64.00F},
			{0.00F, 15.60F, -64.00F},
			{0.00F, 15.59F, -60.06F},
			{0.00F, 15.57F, -51.17F},
			{0.00F, 15.56F, -41.69F},
			{0.00F, 15.60F, -36.00F},
			{0.00F, 15.62F, -34.23F},
			{0.00F, 15.59F, -33.43F},
			{0.00F, 15.54F, -33.38F},
			{0.00F, 15.51F, -33.82F},
			{0.00F, 15.54F, -34.54F},
			{0.00F, 15.67F, -35.30F},
			{0.00F, 15.95F, -35.87F},
			{0.00F, 16.40F, -36.00F},
			{0.00F, 17.03F, -35.82F},
			{0.00F, 17.80F, -35.59F},
			{0.00F, 18.67F, -35.34F},
			{0.00F, 19.62F, -35.05F},
			{0.00F, 20.64F, -34.74F},
			{0.00F, 21.70F, -34.43F},
			{0.00F, 22.76F, -34.10F},
			{0.00F, 23.82F, -33.78F},
			{0.00F, 24.84F, -33.47F},
			{0.00F, 25.80F, -33.18F},
			{0.00F, 26.68F, -32.91F},
			{0.00F, 27.45F, -32.68F},
			{0.00F, 28.09F, -32.48F},
			{0.00F, 28.58F, -32.33F},
			{0.00F, 28.89F, -32.23F},
			{0.00F, 29.00F, -32.20F},
			{0.00F, 29.00F, -32.20F},
			{0.00F, 29.00F, -32.20F},
			{0.00F, 29.00F, -32.20F},
			{0.00F, 29.00F, -32.20F},
			{0.00F, 29.00F, -32.20F},
			{0.00F, 29.00F, -32.20F},
			{0.00F, 29.00F, -32.20F},
			{0.00F, 29.00F, -32.20F},
			{0.00F, 29.09F, -32.19F},
			{0.00F, 29.30F, -32.16F},
			{0.00F, 29.51F, -32.16F},
			{0.00F, 29.60F, -32.20F},
			{0.00F, 29.51F, -32.34F},
			{0.00F, 29.30F, -32.54F},
			{0.00F, 29.09F, -32.72F},
			{0.00F, 29.00F, -32.80F}};

	private NekoRokuogan() {}

	/** Centre de la cible tenue au tick t (fractions comprises, borné à [0, BLAST]), pixels du modèle. */
	public static float[] hold(float t) {
		t = Math.max(0.0F, Math.min(BLAST, t));
		int i = (int) Math.floor(t);
		int j = Math.min(BLAST, i + 1);
		float f = t - i;
		float[] a = HOLD[i], b = HOLD[j];
		return new float[] {a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f, a[2] + (b[2] - a[2]) * f};
	}
}
