import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayDeque;

/**
 * Texture d'objet d'un fruit du démon à partir d'un dessin fourni : détoure le fond uni ou déjà transparent (remplissage depuis les bords,
 * le contour sombre du dessin arrête le remplissage), recadre sur le fruit, centre dans un carré et réduit à la taille
 * voulue (moyenne des pixels, transparence comprise : bords lissés).
 *
 *   java tools/MakeFruitIcon.java tools/fruits/moku_moku_source.png white src/.../textures/item/moku_moku_no_mi.png 64
 *   java tools/MakeFruitIcon.java tools/fruits/mochi_mochi_source.png black src/.../textures/item/mochi_mochi_no_mi.png 64
 */
public class MakeFruitIcon {
	public static void main(String[] a) throws Exception {
		BufferedImage src = ImageIO.read(new File(a[0]));
		boolean white = a[1].equals("white");
		int size = Integer.parseInt(a[3]);
		int w = src.getWidth(), h = src.getHeight();
		boolean[] bg = new boolean[w * h];
		ArrayDeque<int[]> q = new ArrayDeque<>();
		for (int x = 0; x < w; x++) { q.add(new int[] {x, 0}); q.add(new int[] {x, h - 1}); }
		for (int y = 0; y < h; y++) { q.add(new int[] {0, y}); q.add(new int[] {w - 1, y}); }
		while (!q.isEmpty()) {
			int[] p = q.poll();
			int x = p[0], y = p[1];
			if (x < 0 || y < 0 || x >= w || y >= h || bg[y * w + x] || !isBg(src.getRGB(x, y), white)) continue;
			bg[y * w + x] = true;
			q.add(new int[] {x + 1, y}); q.add(new int[] {x - 1, y}); q.add(new int[] {x, y + 1}); q.add(new int[] {x, y - 1});
		}
		// recadrage sur le fruit
		int x0 = w, y0 = h, x1 = -1, y1 = -1;
		for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
			if (!bg[y * w + x]) { x0 = Math.min(x0, x); y0 = Math.min(y0, y); x1 = Math.max(x1, x); y1 = Math.max(y1, y); }
		}
		int side = Math.max(x1 - x0 + 1, y1 - y0 + 1);
		int margin = Math.round(side * 0.03F);
		side += 2 * margin;
		int ox = x0 - (side - (x1 - x0 + 1)) / 2, oy = y0 - (side - (y1 - y0 + 1)) / 2;
		// réduction : chaque pixel de sortie = moyenne de la zone source (pondérée par la transparence)
		BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		double k = side / (double) size;
		for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
			int sx0 = ox + (int) Math.floor(x * k), sx1 = ox + (int) Math.floor((x + 1) * k);
			int sy0 = oy + (int) Math.floor(y * k), sy1 = oy + (int) Math.floor((y + 1) * k);
			double A = 0, R = 0, G = 0, B = 0;
			int n = 0;
			for (int sy = sy0; sy < sy1; sy++) for (int sx = sx0; sx < sx1; sx++) {
				n++;
				if (sx < 0 || sy < 0 || sx >= w || sy >= h || bg[sy * w + sx]) continue;
				int c = src.getRGB(sx, sy);
				A += 1;
				R += c >> 16 & 255;
				G += c >> 8 & 255;
				B += c & 255;
			}
			if (A <= 0) continue;
			double al = A / Math.max(1, n);
			al = al < 0.18 ? 0 : Math.min(1, (al - 0.18) / 0.64);   // bord net (rendu découpé de Minecraft)
			out.setRGB(x, y, (int) Math.round(al * 255) << 24 | (int) Math.round(R / A) << 16 | (int) Math.round(G / A) << 8 | (int) Math.round(B / A));
		}
		ImageIO.write(out, "png", new File(a[2]));
		System.out.println(a[2] + " : " + size + "x" + size + " (fruit " + (x1 - x0 + 1) + "x" + (y1 - y0 + 1) + " px dans l'image d'origine)");
	}

	static boolean isBg(int c, boolean white) {
		if ((c >>> 24) < 40) {
			return true;   // fond déjà transparent
		}
		int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
		int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
		return white ? (min > 228 && max - min < 22) : max < 26;
	}
}
