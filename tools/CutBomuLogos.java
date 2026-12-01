import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

/**
 * Installe les logos d'attaques du Bomu Bomu no Mi fournis par l'utilisateur comme icônes du HUD
 * (textures/gui/fruit/bomu_0..3.png, 64 x 64) : Nose Fancy Cannon (W), souffle explosif (X), coup de pied (C), Kibaku (V).
 *  - source_0_nose.png : un logo seul sur fond blanc ;
 *  - source_123_planche.png : les trois autres côte à côte sur un faux damier de transparence (gris 200 / 231 dessiné).
 * Le fond (blanc ou damier : pixels clairs et gris) est retiré par remplissage depuis les bords ; le cadre doré arrête
 * le remplissage. Logos recadrés puis réduits comme dans CutMochiLogos.
 * Usage : java tools/CutBomuLogos.java
 */
public class CutBomuLogos {
	static final File DIR = new File("tools/bomu/logos");

	public static void main(String[] a) throws Exception {
		List<BufferedImage> logos = new ArrayList<>();
		BufferedImage nose = clearBackground(CutMochiLogos.argb(ImageIO.read(new File(DIR, "source_0_nose.png"))));
		logos.add(CutMochiLogos.square(nose, biggest(CutMochiLogos.components(nose))));
		BufferedImage sheet = clearBackground(CutMochiLogos.argb(ImageIO.read(new File(DIR, "source_123_planche.png"))));
		for (int[] b : CutMochiLogos.components(sheet)) {
			logos.add(CutMochiLogos.square(sheet, b));
		}
		if (logos.size() != 4) {
			throw new IllegalStateException("4 logos attendus, trouvés : " + logos.size());
		}
		String[] names = {"nose", "breath", "kick", "kibaku"};
		for (int i = 0; i < 4; i++) {
			BufferedImage logo = logos.get(i);
			ImageIO.write(logo, "png", new File(DIR, "bomu_" + i + "_" + names[i] + ".png"));
			ImageIO.write(CutMochiLogos.shrink(logo, CutMochiLogos.SIZE), "png", new File(CutMochiLogos.ICONS, "bomu_" + i + ".png"));
			System.out.println("logo " + i + " (" + names[i] + ") : " + logo.getWidth() + " px -> bomu_" + i + ".png");
		}
	}

	static int[] biggest(List<int[]> boxes) {
		int[] best = boxes.get(0);
		for (int[] b : boxes) {
			if (b[2] - b[0] > best[2] - best[0]) best = b;
		}
		return best;
	}

	/** Fond clair et gris (blanc, damier) touchant les bords -> transparent. */
	static BufferedImage clearBackground(BufferedImage im) {
		int w = im.getWidth(), h = im.getHeight();
		boolean[] seen = new boolean[w * h];
		ArrayDeque<int[]> q = new ArrayDeque<>();
		for (int x = 0; x < w; x++) { q.add(new int[] {x, 0}); q.add(new int[] {x, h - 1}); }
		for (int y = 0; y < h; y++) { q.add(new int[] {0, y}); q.add(new int[] {w - 1, y}); }
		while (!q.isEmpty()) {
			int[] p = q.poll();
			int x = p[0], y = p[1];
			if (x < 0 || y < 0 || x >= w || y >= h || seen[y * w + x]) continue;
			int c = im.getRGB(x, y);
			int al = c >>> 24, r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
			boolean bg = al < 40 || (Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) < 22 && Math.min(r, Math.min(g, b)) > 165);
			if (!bg) continue;
			seen[y * w + x] = true;
			im.setRGB(x, y, 0);
			q.add(new int[] {x + 1, y}); q.add(new int[] {x - 1, y}); q.add(new int[] {x, y + 1}); q.add(new int[] {x, y - 1});
		}
		return im;
	}
}
