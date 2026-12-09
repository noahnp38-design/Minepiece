import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;
import javax.imageio.ImageIO;

/**
 * Gamma Knife (Ope Ope no Mi) : éclairs qui courent DANS le corps de la cible. 6 images (shock_0..5), chacune avec
 * d'autres éclairs : le jeu en change à chaque tick, l'électricité crépite et saute d'un endroit à l'autre. Disposition
 * d'un skin 64 x 64 (joueur, zombie, husk...) : des éclairs brisés (segments droits, coudes secs, petites branches)
 * surtout dans le sens des membres ; ils passent d'une face à l'autre d'une même pièce (ils font le tour du bras).
 * Pas sur le chapeau (coque qui flotte autour de la tête du husk). Sur un autre modèle, ce n'est qu'un motif d'éclairs.
 * Pixels : cœur blanc-vert opaque, halo vert léger (peu de pixels : sinon la peau ressemble à un camouflage) (calque « eyes » en jeu : l'alpha = l'éclat).
 *   java tools/ope/MakeOpeShock.java src/client/resources/assets/minepiece/textures/entity/ope [aperçu.png]
 */
public class MakeOpeShock {
	static final int S = 64, FRAMES = 6;
	static final int CORE = 0xFFEAFFF2, HALO = (85 << 24) | 0x3CFF78;

	/** Bandes du skin (les faces d'une pièce, côte à côte) : x, y, largeur, hauteur, nombre d'éclairs. */
	static final int[][] STRIPS = {
			{0, 8, 32, 8, 1},      // tête (4 côtés)
			{16, 20, 24, 12, 3},   // corps
			{40, 20, 16, 12, 2},   // bras droit
			{32, 52, 16, 12, 2},   // bras gauche
			{0, 20, 16, 12, 2},    // jambe droite
			{16, 52, 16, 12, 2},   // jambe gauche
			{16, 36, 24, 12, 2},   // veste
			{40, 36, 16, 12, 1},   // manche droite
			{48, 52, 16, 12, 1},   // manche gauche
			{0, 36, 16, 12, 1},    // pantalon droit
			{0, 52, 16, 12, 1},    // pantalon gauche
	};

	public static void main(String[] args) throws Exception {
		File out = new File(args[0]);
		out.mkdirs();
		BufferedImage prev = new BufferedImage(S * 4 * 3, S * 4 * 2, BufferedImage.TYPE_INT_RGB);
		for (int f = 0; f < FRAMES; f++) {
			Random rng = new Random(0x5EED00L + f * 7919L);
			int[][] px = new int[S][S];
			for (int[] st : STRIPS) {
				for (int i = 0; i < st[4]; i++) {
					double x = st[0] + rng.nextDouble() * st[2], y = st[1] + rng.nextDouble() * st[3];
					double a = Math.PI * 0.5 + (rng.nextDouble() - 0.5) * 1.2 + (rng.nextBoolean() ? 0 : Math.PI);   // surtout le long du membre
					bolt(px, st, rng, x, y, a, 7 + rng.nextInt(6), 0);
				}
			}
			BufferedImage img = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
			for (int y = 0; y < S; y++) {
				for (int x = 0; x < S; x++) {
					img.setRGB(x, y, px[y][x]);
				}
			}
			ImageIO.write(img, "png", new File(out, "shock_" + f + ".png"));
			int ox = (f % 3) * S * 4, oy = (f / 3) * S * 4;
			for (int y = 0; y < S * 4; y++) {
				for (int x = 0; x < S * 4; x++) {
					int p = px[y / 4][x / 4];
					double al = (p >>> 24) / 255.0;
					int base = 0x26262C;
					prev.setRGB(ox + x, oy + y, blend(base, p & 0xFFFFFF, al));
				}
			}
		}
		if (args.length > 1) {
			ImageIO.write(prev, "png", new File(args[1]));
		}
	}

	/** Éclair brisé : segments droits de 2 à 4 px, coudes secs, une branche de temps en temps. */
	static void bolt(int[][] px, int[] st, Random rng, double x, double y, double a, int len, int depth) {
		int done = 0;
		while (done < len) {
			int seg = 2 + rng.nextInt(3);
			double na = a + (rng.nextDouble() - 0.5) * 2.4;   // coude sec (jusqu'à ~70° de chaque côté)
			double dx = Math.cos(na), dy = Math.sin(na);
			for (int k = 0; k < seg && done < len; k++, done++) {
				x += dx;
				y += dy;
				// on fait le tour de la pièce : sortie d'un côté de la bande, retour de l'autre
				if (x < st[0]) x += st[2];
				if (x >= st[0] + st[2]) x -= st[2];
				if (y < st[1] || y >= st[1] + st[3]) return;
				plot(px, st, (int) Math.floor(x), (int) Math.floor(y));
			}
			if (depth < 1 && rng.nextDouble() < 0.25) {
				double b = na + (rng.nextBoolean() ? 1 : -1) * (0.7 + rng.nextDouble() * 0.6);
				bolt(px, st, rng, x, y, b, 3 + rng.nextInt(4), depth + 1);
			}
		}
	}

	static void plot(int[][] px, int[] st, int x, int y) {
		px[y][x] = CORE;
		for (int[] o : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
			int gx = x + o[0], gy = y + o[1];
			if (gx >= st[0] && gx < st[0] + st[2] && gy >= st[1] && gy < st[1] + st[3] && px[gy][gx] != CORE) {
				px[gy][gx] = HALO;
			}
		}
	}

	static int blend(int a, int b, double t) {
		int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
		int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
		int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
		return (r << 16) | (g << 8) | bl;
	}
}
