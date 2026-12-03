import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Logo rond (anneau) sur fond uni (blanc ou noir) -> icône de HUD SIZE x SIZE découpée en disque au bord de l'anneau,
 * fond transparent, bord anti-aliasé.  java tools/CutRoundLogo.java <source.png> <sortie.png> [taille=64] [marge=0.985]
 */
public class CutRoundLogo {
	public static void main(String[] a) throws Exception {
		BufferedImage src = ImageIO.read(new File(a[0]));
		int size = a.length > 2 ? Integer.parseInt(a[2]) : 64;
		double margin = a.length > 3 ? Double.parseDouble(a[3]) : 0.985;
		int w = src.getWidth(), h = src.getHeight();
		int bg = src.getRGB(2, 2);
		int x0 = w, y0 = h, x1 = -1, y1 = -1;
		for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
			if (diff(src.getRGB(x, y), bg) > 90) {
				if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y;
			}
		}
		double cx = (x0 + x1) / 2.0, cy = (y0 + y1) / 2.0, r = Math.min(x1 - x0, y1 - y0) / 2.0 * margin;
		BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		int ss = 6;
		double cell = 2 * r / size;
		for (int oy = 0; oy < size; oy++) for (int ox = 0; ox < size; ox++) {
			double sr = 0, sg = 0, sb = 0; int in = 0, n = 0;
			for (int j = 0; j < ss; j++) for (int i = 0; i < ss; i++) {
				double px = cx - r + (ox + (i + 0.5) / ss) * cell, py = cy - r + (oy + (j + 0.5) / ss) * cell;
				n++;
				if ((px - cx) * (px - cx) + (py - cy) * (py - cy) > r * r) continue;
				int c = src.getRGB(Math.min(w - 1, Math.max(0, (int) px)), Math.min(h - 1, Math.max(0, (int) py)));
				sr += (c >> 16) & 255; sg += (c >> 8) & 255; sb += c & 255; in++;
			}
			if (in == 0) continue;
			int al = (int) Math.round(255.0 * in / n);
			out.setRGB(ox, oy, (al << 24) | ((int) (sr / in) << 16) | ((int) (sg / in) << 8) | (int) (sb / in));
		}
		ImageIO.write(out, "png", new File(a[1]));
		System.out.printf("%s : cercle centre (%.0f, %.0f) rayon %.0f px%n", a[1], cx, cy, r);
	}

	static int diff(int c, int d) {
		return Math.abs(((c >> 16) & 255) - ((d >> 16) & 255)) + Math.abs(((c >> 8) & 255) - ((d >> 8) & 255)) + Math.abs((c & 255) - (d & 255));
	}
}
