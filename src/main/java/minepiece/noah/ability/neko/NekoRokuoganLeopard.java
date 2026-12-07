package minepiece.noah.ability.neko;

/**
 * GÉNÉRÉ par tools/blender/make_neko_rokuogan_leopard.py (ne pas modifier à la main) : Sai Dai Rin : Rokuōgan du léopard,
 * cinématique faite dans Blender (mêmes instants que celle de l'hybride, NekoRokuogan). Centre de la cible tenue par la
 * queue, tick par tick, et point des deux pattes à l'onde, en pixels du modèle (Blockbench : +X à droite, +Y en haut,
 * -Z devant ; pieds du lanceur en 0).
 */
public final class NekoRokuoganLeopard {
	/** Durée et instants (les mêmes que NekoRokuogan). */
	public static final int TICKS = 80;
	public static final int GRAB = 6, PULLED = 10, WRAPPED = 18, LIFTED = 34, CONTACT = 42, BLAST = 50, FREE = 64;
	public static final int TAIL_ON = 3, TAIL_OFF = 66;
	/** Milieu des plantes des deux pattes avant au moment de l'onde (pixels du modèle). */
	public static final float PAWS_X = -0.00F, PAWS_Y = 32.01F, PAWS_Z = -15.79F;

	/** Centre de la cible tenue, du tick 0 au tick de l'onde (avant PULLED : position de démonstration, à 4 blocs). */
	private static final float[][] HOLD = {
			{0.00F, 15.60F, -64.00F},
			{0.00F, 15.60F, -64.00F},
			{0.00F, 15.60F, -64.00F},
			{0.00F, 15.60F, -64.00F},
			{0.00F, 15.60F, -64.00F},
			{0.00F, 15.60F, -64.00F},
			{0.00F, 15.60F, -64.00F},
			{0.00F, 15.59F, -61.19F},
			{0.00F, 15.57F, -54.83F},
			{0.00F, 15.56F, -48.06F},
			{0.00F, 15.60F, -44.00F},
			{0.00F, 15.64F, -42.82F},
			{0.00F, 15.65F, -42.45F},
			{0.00F, 15.65F, -42.66F},
			{0.00F, 15.67F, -43.21F},
			{0.00F, 15.72F, -43.85F},
			{0.00F, 15.85F, -44.36F},
			{0.00F, 16.07F, -44.49F},
			{0.00F, 16.40F, -44.00F},
			{0.00F, 16.87F, -42.91F},
			{0.00F, 17.45F, -41.45F},
			{0.00F, 18.13F, -39.71F},
			{0.00F, 18.88F, -37.78F},
			{0.00F, 19.66F, -35.76F},
			{0.00F, 20.46F, -33.72F},
			{0.00F, 21.25F, -31.77F},
			{0.00F, 22.00F, -30.00F},
			{0.00F, 22.77F, -28.28F},
			{0.00F, 23.61F, -26.49F},
			{0.00F, 24.48F, -24.68F},
			{0.00F, 25.35F, -22.91F},
			{0.00F, 26.17F, -21.24F},
			{0.00F, 26.91F, -19.75F},
			{0.00F, 27.53F, -18.48F},
			{0.00F, 28.00F, -17.50F},
			{0.00F, 28.28F, -16.86F},
			{0.00F, 28.40F, -16.52F},
			{0.00F, 28.40F, -16.42F},
			{0.00F, 28.32F, -16.48F},
			{0.00F, 28.21F, -16.64F},
			{0.00F, 28.08F, -16.82F},
			{0.00F, 28.00F, -16.96F},
			{0.00F, 28.00F, -17.00F},
			{0.00F, 28.12F, -16.96F},
			{0.00F, 28.33F, -16.94F},
			{0.00F, 28.52F, -16.94F},
			{0.00F, 28.60F, -17.00F},
			{0.00F, 28.51F, -17.16F},
			{0.00F, 28.30F, -17.39F},
			{0.00F, 28.09F, -17.61F},
			{0.00F, 28.00F, -17.70F}};

	private NekoRokuoganLeopard() {}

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
