import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayDeque;
import javax.imageio.ImageIO;

/**
 * Détoure mieux l'emblème Pirate (case 0 de textures/gui/menu/ref_emblems.png) : la découpe de MakeMenuDecor a gardé des
 * traînées rouges et sombres du fond de la référence (au-dessus et au-dessous de la tête de mort, petite marque à droite).
 *
 * Méthode : le « motif » = os et crâne blancs, chapeau jaune ; on protège ses contours sombres (à 2 px du motif) et le rouge
 * du ruban du chapeau (à 4 px du jaune, sous la ligne 10). Tout le reste est « fond » ; on efface le fond relié au bord de la
 * case (remplissage depuis le bord), ce qui garde les creux fermés (orbites, nez, dents). Les autres emblèmes ne bougent pas.
 *
 *   java tools/CleanPirateEmblem.java <entrée.png> <sortie.png>
 * (à relancer après MakeMenuDecor, qui régénère ref_emblems.png depuis la référence)
 */
public class CleanPirateEmblem {
	static final int CW = 108;
	static final int CH = 84;

	public static void main(String[] args) throws Exception {
		BufferedImage img = ImageIO.read(new File(args[0]));
		int w = CW, h = CH;
		int[] c = new int[w * h];
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				c[y * w + x] = img.getRGB(x, y);
			}
		}
		boolean[] white = new boolean[w * h], yellow = new boolean[w * h];
		for (int i = 0; i < w * h; i++) {
			int a = c[i] >>> 24, r = c[i] >> 16 & 255, g = c[i] >> 8 & 255, b = c[i] & 255;
			if (a < 40) continue;
			white[i] = r + g + b > 500;
			yellow[i] = r > 170 && g > 130 && b < 130 && r > b + 60;
		}
		int[] dMotif = distance(white, yellow, w, h, true);
		int[] dYellow = distance(yellow, yellow, w, h, false);

		boolean[] protect = new boolean[w * h];
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int i = y * w + x;
				int a = c[i] >>> 24, r = c[i] >> 16 & 255, g = c[i] >> 8 & 255, b = c[i] & 255;
				if (a == 0) continue;
				boolean reddish = r > 60 && r > g + 35 && r > b + 35;
				if (white[i] || yellow[i]) {
					protect[i] = true;
				} else if (reddish) {
					protect[i] = y > 10 && y < h - 8 && dYellow[i] <= 4;   // ruban et bord du chapeau
				} else {
					protect[i] = dMotif[i] <= 2;                            // contours noirs du motif
				}
			}
		}

		// remplissage depuis le bord de la case, à travers le transparent et le fond non protégé
		boolean[] seen = new boolean[w * h];
		ArrayDeque<Integer> q = new ArrayDeque<>();
		for (int x = 0; x < w; x++) {
			push(q, seen, protect, x, 0, w);
			push(q, seen, protect, x, h - 1, w);
		}
		for (int y = 0; y < h; y++) {
			push(q, seen, protect, 0, y, w);
			push(q, seen, protect, w - 1, y, w);
		}
		int removed = 0;
		while (!q.isEmpty()) {
			int i = q.poll();
			int x = i % w, y = i / w;
			if ((c[i] >>> 24) != 0) {
				c[i] = 0;
				removed++;
			}
			if (x > 0) push(q, seen, protect, x - 1, y, w);
			if (x < w - 1) push(q, seen, protect, x + 1, y, w);
			if (y > 0) push(q, seen, protect, x, y - 1, w);
			if (y < h - 1) push(q, seen, protect, x, y + 1, w);
		}
		// îlots détachés du motif (petite marque rouge à droite du chapeau) : effacés
		int islands = 0;
		boolean[] done = new boolean[w * h];
		for (int s = 0; s < w * h; s++) {
			if (done[s] || (c[s] >>> 24) == 0) continue;
			java.util.List<Integer> comp = new java.util.ArrayList<>();
			ArrayDeque<Integer> cq = new ArrayDeque<>();
			cq.add(s);
			done[s] = true;
			while (!cq.isEmpty()) {
				int i = cq.poll();
				comp.add(i);
				int x = i % w, y = i / w;
				for (int dy = -1; dy <= 1; dy++) {
					for (int dx = -1; dx <= 1; dx++) {
						int nx = x + dx, ny = y + dy;
						if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue;
						int j = ny * w + nx;
						if (!done[j] && (c[j] >>> 24) != 0) {
							done[j] = true;
							cq.add(j);
						}
					}
				}
			}
			if (comp.size() < 40) {
				for (int i : comp) c[i] = 0;
				islands += comp.size();
			}
		}
		// contours des os teintés de rouge par le fond : ramenés au noir (le chapeau, rouge par nature, n'est pas touché)
		int tinted = 0;
		for (int i = 0; i < w * h; i++) {
			int a = c[i] >>> 24, r = c[i] >> 16 & 255, g = c[i] >> 8 & 255, b = c[i] & 255;
			int row = i / w;
			if (a == 0 || white[i] || (dYellow[i] <= 4 && row >= 20 && row <= 44)) continue;   // ruban et bord du chapeau : rouges voulus
			if (r > g + 12 && r > b + 12 && r + g + b < 330) {
				c[i] = a << 24 | Math.max(g, b) << 16 | g << 8 | b;
				tinted++;
			}
		}
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				img.setRGB(x, y, c[y * w + x]);
			}
		}
		ImageIO.write(img, "png", new File(args[1]));
		System.out.println("emblème Pirate : " + removed + " pixels de fond effacés, " + islands + " en îlots, " + tinted + " contours détintés");
	}

	static void push(ArrayDeque<Integer> q, boolean[] seen, boolean[] protect, int x, int y, int w) {
		int i = y * w + x;
		if (!seen[i] && !protect[i]) {
			seen[i] = true;
			q.add(i);
		}
	}

	/** Distance (Tchebychev, en pixels) au plus proche pixel de a (ou de b si both). */
	static int[] distance(boolean[] a, boolean[] b, int w, int h, boolean both) {
		int[] d = new int[w * h];
		java.util.Arrays.fill(d, 999);
		ArrayDeque<Integer> q = new ArrayDeque<>();
		for (int i = 0; i < w * h; i++) {
			if (a[i] || (both && b[i])) {
				d[i] = 0;
				q.add(i);
			}
		}
		while (!q.isEmpty()) {
			int i = q.poll();
			int x = i % w, y = i / w;
			for (int dy = -1; dy <= 1; dy++) {
				for (int dx = -1; dx <= 1; dx++) {
					int nx = x + dx, ny = y + dy;
					if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue;
					int j = ny * w + nx;
					if (d[j] > d[i] + 1) {
						d[j] = d[i] + 1;
						q.add(j);
					}
				}
			}
		}
		return d;
	}
}
