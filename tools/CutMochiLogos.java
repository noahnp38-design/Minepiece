import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

/**
 * Détoure les logos d'attaques du Mochi Mochi no Mi fournis par l'utilisateur et les installe comme icônes du HUD
 * (textures/gui/fruit/mochi_0..3.png, 64 x 64) ; garde aussi les versions détourées en grand (tools/mochi/logos).
 *  - planche de trois logos sur fond blanc (Poing, Rivière, Fusillade) : le fond est retiré depuis les bords (il suit
 *    exactement le cadre doré en pixel-art), puis chaque logo est découpé ;
 *  - logo seul sur fond violet foncé (Buzz Cut) : masque rond juste au bord extérieur de l'anneau doré.
 * Usage : java tools/CutMochiLogos.java planche.png buzzcut.png
 */
public class CutMochiLogos {
	static final File ICONS = new File("src/client/resources/assets/minepiece/textures/gui/fruit");
	static final File BIG = new File("tools/mochi/logos");
	static final int SIZE = 64;

	public static void main(String[] a) throws Exception {
		BIG.mkdirs();
		BufferedImage sheet = argb(ImageIO.read(new File(a[0])));
		removeWhite(sheet);
		List<int[]> boxes = components(sheet);
		if (boxes.size() != 3) {
			throw new IllegalStateException("3 logos attendus sur la planche, trouvés : " + boxes.size());
		}
		String[] names = {"poing", "riviere", "fusillade"};
		for (int i = 0; i < 3; i++) {
			BufferedImage big = square(sheet, boxes.get(i));
			ImageIO.write(big, "png", new File(BIG, "mochi_" + i + "_" + names[i] + ".png"));
			ImageIO.write(shrink(big, SIZE), "png", new File(ICONS, "mochi_" + i + ".png"));
			System.out.println("logo " + i + " (" + names[i] + ") : " + big.getWidth() + " px -> mochi_" + i + ".png");
		}
		BufferedImage buzz = argb(ImageIO.read(new File(a[1])));
		BufferedImage cut = circle(buzz);
		ImageIO.write(cut, "png", new File(BIG, "mochi_3_buzz_cut.png"));
		ImageIO.write(shrink(cut, SIZE), "png", new File(ICONS, "mochi_3.png"));
		System.out.println("logo 3 (buzz cut) : " + cut.getWidth() + " px -> mochi_3.png");
	}

	static BufferedImage argb(BufferedImage src) {
		BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
		out.getGraphics().drawImage(src, 0, 0, null);
		return out;
	}

	/** Fond blanc (ou presque) relié aux bords de l'image : rendu transparent ; les pixels de transition gardent une transparence partielle. */
	static void removeWhite(BufferedImage im) {
		int w = im.getWidth(), h = im.getHeight();
		boolean[] bg = new boolean[w * h];
		ArrayDeque<int[]> q = new ArrayDeque<>();
		for (int x = 0; x < w; x++) {
			q.add(new int[] {x, 0});
			q.add(new int[] {x, h - 1});
		}
		for (int y = 0; y < h; y++) {
			q.add(new int[] {0, y});
			q.add(new int[] {w - 1, y});
		}
		while (!q.isEmpty()) {
			int[] p = q.poll();
			int x = p[0], y = p[1];
			if (x < 0 || y < 0 || x >= w || y >= h || bg[y * w + x] || whiteness(im.getRGB(x, y)) < 0.80) {
				continue;
			}
			bg[y * w + x] = true;
			q.add(new int[] {x + 1, y});
			q.add(new int[] {x - 1, y});
			q.add(new int[] {x, y + 1});
			q.add(new int[] {x, y - 1});
		}
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int c = im.getRGB(x, y);
				if (bg[y * w + x]) {
					im.setRGB(x, y, 0);
				} else if (touches(bg, w, h, x, y)) {
					// liseré entre le fond et le cadre : plus il est blanc, plus il est transparent
					double k = Math.max(0, Math.min(1, (whiteness(c) - 0.45) / 0.35));
					int al = (int) Math.round(255 * (1 - k));
					im.setRGB(x, y, al << 24 | (c & 0xFFFFFF));
				}
			}
		}
	}

	/** 1 pour un blanc pur, moins pour les couleurs saturées ou sombres. */
	static double whiteness(int c) {
		int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
		int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
		return (mn / 255.0) * (1 - (mx - mn) / 255.0);
	}

	static boolean touches(boolean[] bg, int w, int h, int x, int y) {
		for (int dy = -1; dy <= 1; dy++) {
			for (int dx = -1; dx <= 1; dx++) {
				int xx = x + dx, yy = y + dy;
				if (xx >= 0 && yy >= 0 && xx < w && yy < h && bg[yy * w + xx]) {
					return true;
				}
			}
		}
		return false;
	}

	/** Boîtes englobantes des logos (groupes de colonnes non vides), de gauche à droite. */
	static List<int[]> components(BufferedImage im) {
		int w = im.getWidth(), h = im.getHeight();
		List<int[]> out = new ArrayList<>();
		int start = -1;
		for (int x = 0; x <= w; x++) {
			boolean any = false;
			if (x < w) {
				for (int y = 0; y < h && !any; y++) {
					any = (im.getRGB(x, y) >>> 24) > 40;
				}
			}
			if (any && start < 0) {
				start = x;
			} else if (!any && start >= 0) {
				if (x - start > 50) {
					int y0 = h, y1 = -1;
					for (int xx = start; xx < x; xx++) {
						for (int y = 0; y < h; y++) {
							if ((im.getRGB(xx, y) >>> 24) > 40) {
								y0 = Math.min(y0, y);
								y1 = Math.max(y1, y);
							}
						}
					}
					out.add(new int[] {start, y0, x - 1, y1});
				}
				start = -1;
			}
		}
		return out;
	}

	/** Le logo recentré dans un carré transparent (côté = sa plus grande dimension). */
	static BufferedImage square(BufferedImage im, int[] b) {
		int bw = b[2] - b[0] + 1, bh = b[3] - b[1] + 1, s = Math.max(bw, bh);
		BufferedImage out = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
		int ox = (s - bw) / 2, oy = (s - bh) / 2;
		for (int y = 0; y < bh; y++) {
			for (int x = 0; x < bw; x++) {
				out.setRGB(ox + x, oy + y, im.getRGB(b[0] + x, b[1] + y));
			}
		}
		return out;
	}

	/** Buzz Cut : masque rond juste au bord extérieur de l'anneau doré (le halo et le fond sont retirés), recadré sur l'anneau. */
	static BufferedImage circle(BufferedImage im) {
		int w = im.getWidth(), h = im.getHeight();
		double cx = (w - 1) / 2.0, cy = (h - 1) / 2.0;
		// rayon extérieur de l'anneau : sur des rayons partant du centre, dernier pixel doré (médiane des directions)
		List<Double> radii = new ArrayList<>();
		for (int k = 0; k < 72; k++) {
			double ang = k * Math.PI * 2 / 72;
			double last = -1;
			for (double r = Math.min(w, h) * 0.35; r < Math.min(w, h) * 0.5; r += 0.5) {
				int x = (int) Math.round(cx + Math.cos(ang) * r), y = (int) Math.round(cy + Math.sin(ang) * r);
				if (x < 0 || y < 0 || x >= w || y >= h) {
					break;
				}
				if (gold(im.getRGB(x, y))) {
					last = r;
				}
			}
			if (last > 0) {
				radii.add(last);
			}
		}
		radii.sort(Double::compare);
		double R = radii.get(radii.size() / 2) + 0.5;
		System.out.printf("anneau doré : rayon extérieur %.1f px (%d directions)%n", R, radii.size());
		int s = (int) Math.ceil(R * 2) + 2;
		BufferedImage out = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
		double ox = cx - s / 2.0 + 0.5, oy = cy - s / 2.0 + 0.5;
		for (int y = 0; y < s; y++) {
			for (int x = 0; x < s; x++) {
				int sx = (int) Math.round(ox + x), sy = (int) Math.round(oy + y);
				if (sx < 0 || sy < 0 || sx >= w || sy >= h) {
					continue;
				}
				double d = Math.hypot(sx - cx, sy - cy);
				double al = Math.max(0, Math.min(1, R - d + 0.5));   // bord net et lissé
				if (al > 0) {
					int c = im.getRGB(sx, sy);
					out.setRGB(x, y, (int) Math.round(255 * al) << 24 | (c & 0xFFFFFF));
				}
			}
		}
		return out;
	}

	static boolean gold(int c) {
		int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
		return r > 150 && g > 90 && b < 110 && r - b > 90 && r >= g;
	}

	/** Réduction de qualité (moyenne de toute la surface couverte, alpha prémultiplié : pas de liseré sombre). */
	static BufferedImage shrink(BufferedImage im, int n) {
		int w = im.getWidth(), h = im.getHeight();
		BufferedImage out = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		double sx = (double) w / n, sy = (double) h / n;
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				double a = 0, r = 0, g = 0, b = 0, cnt = 0;
				int x0 = (int) Math.floor(x * sx), x1 = (int) Math.ceil((x + 1) * sx), y0 = (int) Math.floor(y * sy), y1 = (int) Math.ceil((y + 1) * sy);
				for (int yy = y0; yy < Math.min(h, y1); yy++) {
					for (int xx = x0; xx < Math.min(w, x1); xx++) {
						int c = im.getRGB(xx, yy);
						double al = (c >>> 24) / 255.0;
						a += al;
						r += al * (c >> 16 & 255);
						g += al * (c >> 8 & 255);
						b += al * (c & 255);
						cnt++;
					}
				}
				if (a <= 1.0E-6) {
					continue;
				}
				int A = (int) Math.round(255 * a / cnt);
				out.setRGB(x, y, A << 24 | (int) Math.round(r / a) << 16 | (int) Math.round(g / a) << 8 | (int) Math.round(b / a));
			}
		}
		return out;
	}
}
