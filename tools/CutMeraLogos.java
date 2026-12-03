import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

/**
 * Détoure les quatre logos d'attaques du Mera Mera no Mi fournis par l'utilisateur (médaillon rond, anneau doré, halo
 * lumineux sur fond noir) et les installe comme icônes du HUD : textures/gui/fruit/mera_0..3.png (64 x 64) ; garde les
 * versions détourées en grand dans tools/mera/logos.
 * L'anneau doré est repéré sur 180 rayons partant du centre (pic de luminosité près du bord), son centre est recalé sur
 * ces pics, puis l'image est coupée en rond juste au bord extérieur de l'anneau : le halo et le fond noir disparaissent.
 * Ordre : 0 Higan (W), 1 Hibashira (X), 2 Hiken (C), 3 Dai Enkai : Entei (V).
 * Usage :
 *   javac -d <dossier> tools/CutMochiLogos.java tools/CutMeraLogos.java ; java -cp <dossier> CutMeraLogos
 * (lit tools/mera/logos/source_<n>_<nom>.png)
 */
public class CutMeraLogos {
	static final String[] NAMES = {"higan", "hibashira", "hiken", "entei"};
	static final File DIR = new File("tools/mera/logos");

	public static void main(String[] a) throws Exception {
		for (int i = 0; i < NAMES.length; i++) {
			File src = new File(DIR, "source_" + i + "_" + NAMES[i] + ".png");
			if (!src.exists()) {
				System.out.println("absent : " + src);
				continue;
			}
			BufferedImage im = CutMochiLogos.argb(ImageIO.read(src));
			BufferedImage logo = cut(im);
			ImageIO.write(logo, "png", new File(DIR, "mera_" + i + "_" + NAMES[i] + ".png"));
			ImageIO.write(CutMochiLogos.shrink(logo, CutMochiLogos.SIZE), "png", new File(CutMochiLogos.ICONS, "mera_" + i + ".png"));
			System.out.println("logo " + i + " (" + NAMES[i] + ") : " + logo.getWidth() + " px -> mera_" + i + ".png");
		}
	}

	static double lum(int c) {
		return 0.299 * (c >> 16 & 255) + 0.587 * (c >> 8 & 255) + 0.114 * (c & 255);
	}

	/** Pic de luminosité de l'anneau le long d'un rayon (entre 0,38 et 0,5 de la taille), -1 si rien. */
	static double peak(BufferedImage im, double cx, double cy, double ang, double[] outLum) {
		int w = im.getWidth(), h = im.getHeight();
		double size = Math.min(w, h), best = -1, bestR = -1;
		for (double r = size * 0.38; r < size * 0.5; r += 0.5) {
			int x = (int) Math.round(cx + Math.cos(ang) * r), y = (int) Math.round(cy + Math.sin(ang) * r);
			if (x < 0 || y < 0 || x >= w || y >= h) {
				break;
			}
			double l = lum(im.getRGB(x, y));
			if (l > best) {
				best = l;
				bestR = r;
			}
		}
		outLum[0] = best;
		return bestR;
	}

	static BufferedImage cut(BufferedImage im) {
		int w = im.getWidth(), h = im.getHeight();
		double cx = (w - 1) / 2.0, cy = (h - 1) / 2.0;
		int rays = 180;
		double[] l = new double[1];
		// 1) centre recalé : moyenne des pics de l'anneau
		for (int pass = 0; pass < 2; pass++) {
			double sx = 0, sy = 0;
			int n = 0;
			for (int k = 0; k < rays; k++) {
				double ang = k * Math.PI * 2 / rays;
				double r = peak(im, cx, cy, ang, l);
				if (r > 0 && l[0] > 120) {
					sx += cx + Math.cos(ang) * r;
					sy += cy + Math.sin(ang) * r;
					n++;
				}
			}
			if (n > rays / 2) {
				cx = sx / n;
				cy = sy / n;
			}
		}
		// 2) bord extérieur, direction par direction : depuis le pic, première chute de luminosité sous 45 % du pic (le halo
		//    est bien plus sombre) ; lissé (médiane glissante) puis interpolé selon l'angle : le masque suit l'anneau même
		//    s'il n'est pas parfaitement rond
		double[] edge = new double[rays];
		java.util.Arrays.fill(edge, -1);
		for (int k = 0; k < rays; k++) {
			double ang = k * Math.PI * 2 / rays;
			double r0 = peak(im, cx, cy, ang, l);
			if (r0 < 0 || l[0] < 120) {
				continue;
			}
			double pk = l[0];
			for (double r = r0; r < Math.min(w, h) * 0.52; r += 0.5) {
				int x = (int) Math.round(cx + Math.cos(ang) * r), y = (int) Math.round(cy + Math.sin(ang) * r);
				if (x < 0 || y < 0 || x >= w || y >= h) {
					break;
				}
				if (lum(im.getRGB(x, y)) < pk * 0.45) {
					edge[k] = r;
					break;
				}
			}
		}
		List<Double> all = new ArrayList<>();
		for (double e : edge) {
			if (e > 0) all.add(e);
		}
		all.sort(Double::compare);
		double med = all.get(all.size() / 2);
		// cercle ajusté (moindres carrés de Kåsa) sur les points de bord proches de la médiane : centre et rayon réels
		double fx = cx, fy = cy, fr = med;
		for (int it = 0; it < 3; it++) {
			double sx = 0, sy = 0, sxx = 0, syy = 0, sxy = 0, sxz = 0, syz = 0, sz = 0;
			int n = 0;
			for (int k = 0; k < rays; k++) {
				if (edge[k] <= 0) continue;
				double ang = k * Math.PI * 2 / rays;
				double px = cx + Math.cos(ang) * edge[k], py = cy + Math.sin(ang) * edge[k];
				double dd = Math.hypot(px - fx, py - fy) - fr;
				if (Math.abs(dd) > (it == 0 ? med * 0.02 : 4.0)) continue;
				double z = px * px + py * py;
				sx += px; sy += py; sxx += px * px; syy += py * py; sxy += px * py; sxz += px * z; syz += py * z; sz += z;
				n++;
			}
			// résout [sxx sxy sx; sxy syy sy; sx sy n] [a b c] = [sxz syz sz] ; centre (a/2, b/2), r = sqrt(c + cx² + cy²)
			double[][] m = {{sxx, sxy, sx, sxz}, {sxy, syy, sy, syz}, {sx, sy, n, sz}};
			for (int c = 0; c < 3; c++) {
				int p = c;
				for (int r2 = c + 1; r2 < 3; r2++) if (Math.abs(m[r2][c]) > Math.abs(m[p][c])) p = r2;
				double[] tmp = m[c]; m[c] = m[p]; m[p] = tmp;
				for (int r2 = 0; r2 < 3; r2++) {
					if (r2 == c) continue;
					double f = m[r2][c] / m[c][c];
					for (int q = c; q < 4; q++) m[r2][q] -= f * m[c][q];
				}
			}
			double A = m[0][3] / m[0][0], B = m[1][3] / m[1][1], C = m[2][3] / m[2][2];
			fx = A / 2;
			fy = B / 2;
			fr = Math.sqrt(C + fx * fx + fy * fy);
		}
		cx = fx;
		cy = fy;
		double[] sm = new double[rays];
		for (int k = 0; k < rays; k++) {
			// bord mesuré dans ce repère recentré (rayon depuis le nouveau centre), gardé s'il est proche du cercle ajusté
			double ang = k * Math.PI * 2 / rays;
			List<Double> win = new ArrayList<>();
			for (int j = -3; j <= 3; j++) {
				int kk = Math.floorMod(k + j, rays);
				double a2 = kk * Math.PI * 2 / rays;
				double r1 = edgeFrom(im, cx, cy, a2);
				if (r1 > 0 && Math.abs(r1 - fr) < 4.0) win.add(r1);
			}
			win.sort(Double::compare);
			sm[k] = (win.isEmpty() ? fr : win.get(win.size() / 2)) - 2.0;
		}
		double R = 0;
		for (double v : sm) R = Math.max(R, v);
		System.out.printf("  anneau : centre (%.1f, %.1f), cercle ajusté %.1f px, rayon max %.1f px%n", cx, cy, fr, R);
		int s = (int) Math.ceil(R * 2) + 2;
		BufferedImage out = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
		double ox = cx - s / 2.0 + 0.5, oy = cy - s / 2.0 + 0.5;
		for (int y = 0; y < s; y++) {
			for (int x = 0; x < s; x++) {
				int sx = (int) Math.round(ox + x), sy = (int) Math.round(oy + y);
				if (sx < 0 || sy < 0 || sx >= w || sy >= h) {
					continue;
				}
				double dx = ox + x - cx, dy = oy + y - cy;
				double d = Math.hypot(dx, dy);
				double a = Math.atan2(dy, dx);
				if (a < 0) a += Math.PI * 2;
				double fk = a / (Math.PI * 2) * rays;
				int k0 = (int) Math.floor(fk) % rays, k1 = (k0 + 1) % rays;
				double t = fk - Math.floor(fk);
				double Rk = sm[k0] * (1 - t) + sm[k1] * t;
				double al = Math.max(0, Math.min(1, Rk - d + 0.5));   // bord net et lissé
				if (al > 0) {
					int c = im.getRGB(sx, sy);
					out.setRGB(x, y, (int) Math.round(255 * al) << 24 | (c & 0xFFFFFF));
				}
			}
		}
		return out;
	}

	/** Bord extérieur de l'anneau le long d'un rayon depuis (cx, cy) : après le pic, chute sous 45 % du pic ; -1 si rien. */
	static double edgeFrom(BufferedImage im, double cx, double cy, double ang) {
		int w = im.getWidth(), h = im.getHeight();
		double[] l = new double[1];
		double r0 = peak(im, cx, cy, ang, l);
		if (r0 < 0 || l[0] < 120) {
			return -1;
		}
		for (double r = r0; r < Math.min(w, h) * 0.52; r += 0.5) {
			int x = (int) Math.round(cx + Math.cos(ang) * r), y = (int) Math.round(cy + Math.sin(ang) * r);
			if (x < 0 || y < 0 || x >= w || y >= h) {
				return -1;
			}
			if (lum(im.getRGB(x, y)) < l[0] * 0.45) {
				return r;
			}
		}
		return -1;
	}
}
