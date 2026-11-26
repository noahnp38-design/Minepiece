import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.imageio.ImageIO;

/**
 * Textures du menu de création de personnage (client/SelectionScreen) : textures/gui/menu/*.png.
 *
 *   java tools/MakeMenu.java        (depuis la racine du projet)
 *
 * Tout est dessiné en pixel art par le code (aucune image externe). Le menu est pensé dans un repère virtuel de 640 x 360 :
 *   - « 1x » = 1 pixel de texture par unité virtuelle (panneaux, boutons, décor) ;
 *   - « 2x » = 2 pixels de texture par unité (icônes, emblèmes, logo : plus de détails).
 * Les tailles ci-dessous doivent rester identiques à celles de SelectionScreen (constantes TEX_*).
 * Le décor (ciel, mer, île, bateau, pont...) et les icônes de races / emblèmes sont découpés dans l'image de référence par
 * tools/MakeMenuDecor.java. Planche des textures d'interface : tools/menu/textures.png.
 */
public class MakeMenu {
	static final String OUT = "src/client/resources/assets/minepiece/textures/gui/menu/";
	static final String PREVIEW = "tools/menu/";
	static final Map<String, Img> ALL = new LinkedHashMap<>();

	public static void main(String[] args) throws Exception {
		new File(OUT).mkdirs();
		new File(PREVIEW).mkdirs();

		// ---- interface
		save("faction_pirate", factionButton(112, 0xD6361F, 0xA9190F, 0x690B07, 11));
		save("faction_marine", factionButton(108, 0x2F69D4, 0x1B45A6, 0x0E276A, 12));
		save("faction_revolutionary", factionButton(140, 0x8E2024, 0x681316, 0x3E0A0C, 13));
		save("logo", logo());
		save("ribbon", ribbon());
		save("wheel", wheel());
		save("sign", sign());
		save("races_panel", racesPanel());
		save("race_button", raceButton());
		save("pointer", pointer());
		save("arrows", arrows());
		save("desc_panel", descPanel());
		save("start_button", startButton());
		save("anchor", anchor());
		save("halo", halo());
		save("rays", rays());
		// effets animés posés sur le décor (le décor lui-même vient de tools/MakeMenuDecor.java)
		save("sparkle", sparkle());
		save("glow", glow());

		preview();
		System.out.println("ok : " + ALL.size() + " textures dans " + OUT);
	}

	// =================================================================================================== outils

	static final class Img {
		final int w, h;
		final int[] p;

		Img(int w, int h) {
			this.w = w;
			this.h = h;
			this.p = new int[w * h];
		}

		boolean in(int x, int y) { return x >= 0 && y >= 0 && x < w && y < h; }
		int get(int x, int y) { return in(x, y) ? p[y * w + x] : 0; }
		int a(int x, int y) { return get(x, y) >>> 24; }
		void set(int x, int y, int c) { if (in(x, y)) p[y * w + x] = c; }
		void put(int x, int y, int c) { if (in(x, y)) p[y * w + x] = over(p[y * w + x], c); }

		void fill(int x, int y, int ww, int hh, int c) {
			for (int j = y; j < y + hh; j++) {
				for (int i = x; i < x + ww; i++) {
					put(i, j, c);
				}
			}
		}

		void draw(Img s, int dx, int dy) {
			for (int j = 0; j < s.h; j++) {
				for (int i = 0; i < s.w; i++) {
					put(dx + i, dy + j, s.p[j * s.w + i]);
				}
			}
		}

		/** Copie mise à l'échelle (plus proche voisin), pour les aperçus. */
		void drawScaled(Img s, double dx, double dy, double sw, double sh) {
			for (int j = (int) Math.floor(dy); j < Math.ceil(dy + sh); j++) {
				for (int i = (int) Math.floor(dx); i < Math.ceil(dx + sw); i++) {
					int u = (int) Math.floor((i + 0.5 - dx) / sw * s.w);
					int v = (int) Math.floor((j + 0.5 - dy) / sh * s.h);
					if (u >= 0 && v >= 0 && u < s.w && v < s.h) {
						put(i, j, s.p[v * s.w + u]);
					}
				}
			}
		}

		Img flipX() {
			Img o = new Img(w, h);
			for (int j = 0; j < h; j++) {
				for (int i = 0; i < w; i++) {
					o.p[j * w + (w - 1 - i)] = p[j * w + i];
				}
			}
			return o;
		}

		Img copy() {
			Img o = new Img(w, h);
			System.arraycopy(p, 0, o.p, 0, p.length);
			return o;
		}
	}

	interface Shape { boolean in(double x, double y); }
	interface Shader { int at(int x, int y); }

	static void save(String name, Img im) throws IOException {
		ALL.put(name, im);
		BufferedImage b = new BufferedImage(im.w, im.h, BufferedImage.TYPE_INT_ARGB);
		b.setRGB(0, 0, im.w, im.h, im.p, 0, im.w);
		ImageIO.write(b, "png", new File(OUT + name + ".png"));
	}

	static int over(int d, int s) {
		int sa = s >>> 24;
		if (sa == 0) return d;
		if (sa == 255) return s;
		int da = d >>> 24;
		double a = sa / 255.0, b = da / 255.0 * (1 - a), oa = a + b;
		if (oa <= 0) return 0;
		int r = (int) Math.round(((s >> 16 & 255) * a + (d >> 16 & 255) * b) / oa);
		int g = (int) Math.round(((s >> 8 & 255) * a + (d >> 8 & 255) * b) / oa);
		int bl = (int) Math.round(((s & 255) * a + (d & 255) * b) / oa);
		return ((int) Math.round(oa * 255) << 24) | (r << 16) | (g << 8) | bl;
	}

	static int C(int rgb) { return 0xFF000000 | rgb; }
	static int A(int rgb, int alpha) { return (Math.max(0, Math.min(255, alpha)) << 24) | (rgb & 0xFFFFFF); }
	static int cl(double v) { return (int) Math.max(0, Math.min(255, Math.round(v))); }

	static int mix(int c1, int c2, double t) {
		t = Math.max(0, Math.min(1, t));
		int a = cl((c1 >>> 24) + ((c2 >>> 24) - (c1 >>> 24)) * t);
		int r = cl((c1 >> 16 & 255) + ((c2 >> 16 & 255) - (c1 >> 16 & 255)) * t);
		int g = cl((c1 >> 8 & 255) + ((c2 >> 8 & 255) - (c1 >> 8 & 255)) * t);
		int b = cl((c1 & 255) + ((c2 & 255) - (c1 & 255)) * t);
		return (a << 24) | (r << 16) | (g << 8) | b;
	}

	static int mul(int c, double f) {
		return (c & 0xFF000000) | (cl((c >> 16 & 255) * f) << 16) | (cl((c >> 8 & 255) * f) << 8) | cl((c & 255) * f);
	}

	static int ramp3(int top, int mid, int bot, double t) {
		return t < 0.5 ? mix(C(top), C(mid), t * 2) : mix(C(mid), C(bot), (t - 0.5) * 2);
	}

	static double hash(int x, int y, int s) {
		int n = x * 73856093 ^ y * 19349663 ^ s * 83492791;
		n = (n << 13) ^ n;
		return ((n * (n * n * 15731 + 789221) + 1376312589) & 0x7fffffff) / 2147483648.0;
	}

	static double vn(double x, double y, int s) {
		int xi = (int) Math.floor(x), yi = (int) Math.floor(y);
		double fx = x - xi, fy = y - yi;
		fx = fx * fx * (3 - 2 * fx);
		fy = fy * fy * (3 - 2 * fy);
		double a = hash(xi, yi, s), b = hash(xi + 1, yi, s), c = hash(xi, yi + 1, s), d = hash(xi + 1, yi + 1, s);
		return a + (b - a) * fx + (c - a) * fy + (a - b - c + d) * fx * fy;
	}

	static void paint(Img im, Shader s) {
		for (int y = 0; y < im.h; y++) {
			for (int x = 0; x < im.w; x++) {
				int c = s.at(x, y);
				if (c != 0) im.put(x, y, c);
			}
		}
	}

	static void shape(Img im, int c, Shape s) {
		for (int y = 0; y < im.h; y++) {
			for (int x = 0; x < im.w; x++) {
				if (s.in(x + 0.5, y + 0.5)) im.put(x, y, c);
			}
		}
	}

	static boolean ell(double x, double y, double cx, double cy, double rx, double ry) {
		double dx = (x - cx) / rx, dy = (y - cy) / ry;
		return dx * dx + dy * dy <= 1.0;
	}

	/** Ellipse tournée de « deg » degrés. */
	static boolean rell(double x, double y, double cx, double cy, double rx, double ry, double deg) {
		double a = Math.toRadians(deg), c = Math.cos(a), s = Math.sin(a);
		double dx = x - cx, dy = y - cy;
		double u = dx * c + dy * s, v = -dx * s + dy * c;
		return (u / rx) * (u / rx) + (v / ry) * (v / ry) <= 1.0;
	}

	static Shape poly(double... xy) {
		Path2D.Double path = new Path2D.Double();
		path.moveTo(xy[0], xy[1]);
		for (int i = 2; i < xy.length; i += 2) {
			path.lineTo(xy[i], xy[i + 1]);
		}
		path.closePath();
		return path::contains;
	}

	static double segDist(double px, double py, double x0, double y0, double x1, double y1) {
		double dx = x1 - x0, dy = y1 - y0;
		double t = ((px - x0) * dx + (py - y0) * dy) / (dx * dx + dy * dy);
		t = Math.max(0, Math.min(1, t));
		double ex = x0 + t * dx - px, ey = y0 + t * dy - py;
		return Math.sqrt(ex * ex + ey * ey);
	}

	static void line(Img im, double x0, double y0, double x1, double y1, double r, int c) {
		shape(im, c, (x, y) -> segDist(x, y, x0, y0, x1, y1) <= r);
	}

	/** Contour : les pixels vides qui touchent un pixel plein (4 voisins) prennent la couleur c. Répété n fois. */
	static void outline(Img im, int c, int n) {
		for (int k = 0; k < n; k++) {
			int[] src = im.p.clone();
			for (int y = 0; y < im.h; y++) {
				for (int x = 0; x < im.w; x++) {
					if ((src[y * im.w + x] >>> 24) > 40) continue;
					boolean touch = false;
					int[][] nb = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
					for (int[] d : nb) {
						int xx = x + d[0], yy = y + d[1];
						if (xx >= 0 && yy >= 0 && xx < im.w && yy < im.h && (src[yy * im.w + xx] >>> 24) >= 128) touch = true;
					}
					if (touch) im.p[y * im.w + x] = c;
				}
			}
		}
	}

	/** Ombre / lumière sur les bords d'une forme : bord haut-gauche éclairci, bord bas-droit assombri. */
	static void bevel(Img im, double light, double dark) {
		int[] src = im.p.clone();
		for (int y = 0; y < im.h; y++) {
			for (int x = 0; x < im.w; x++) {
				int c = src[y * im.w + x];
				if ((c >>> 24) < 128) continue;
				boolean up = y == 0 || (src[(y - 1) * im.w + x] >>> 24) < 128;
				boolean left = x == 0 || (src[y * im.w + x - 1] >>> 24) < 128;
				boolean down = y == im.h - 1 || (src[(y + 1) * im.w + x] >>> 24) < 128;
				boolean right = x == im.w - 1 || (src[y * im.w + x + 1] >>> 24) < 128;
				if (up || left) im.p[y * im.w + x] = mul(c, light);
				else if (down || right) im.p[y * im.w + x] = mul(c, dark);
			}
		}
	}

	/** Veinure de bois : base assombrie / éclaircie par un bruit étiré dans le sens des fibres. */
	static int wood(int base, double along, double across, int seed) {
		double g = vn(across * 0.9, along * 0.07, seed) * 0.55 + vn(across * 0.35, along * 0.025, seed + 7) * 0.45;
		double f = 0.80 + 0.34 * g;
		if (hash((int) across, (int) (along / 3), seed + 3) > 0.985) f *= 0.82;
		return mul(C(base), f);
	}

	// ---- or
	static final int[] GOLD5 = {0x3A2006, 0xFFE58C, 0xF2BE45, 0xD6982B, 0x6E420C};
	static final int[] GOLD4 = {0x3A2006, 0xFFE58C, 0xEDB640, 0x8A5612};
	static final int[] GOLD3 = {0x3A2006, 0xF8D468, 0xA86E1C};
	static final int[] GOLD2 = {0x4A2E08, 0xDCA63A};

	static boolean insideCut(int px, int py, int x, int y, int w, int h, int cut) {
		int dl = px - x, dr = x + w - 1 - px, dt = py - y, db = y + h - 1 - py;
		if (dl < 0 || dr < 0 || dt < 0 || db < 0) return false;
		return dl + dt >= cut && dr + dt >= cut && dl + db >= cut && dr + db >= cut;
	}

	/** Cadre doré biseauté (coins coupés de « cut » pixels). Lumière venant du haut à gauche. */
	static void goldFrame(Img im, int x, int y, int w, int h, int[] ramp, int cut, double bright) {
		int t = ramp.length;
		for (int py = y; py < y + h; py++) {
			for (int px = x; px < x + w; px++) {
				if (!insideCut(px, py, x, y, w, h, cut)) continue;
				int dl = px - x, dr = x + w - 1 - px, dt = py - y, db = y + h - 1 - py;
				int c1 = dl + dt - cut, c2 = dr + dt - cut, c3 = dl + db - cut, c4 = dr + db - cut;
				int d = Math.min(Math.min(Math.min(dl, dr), Math.min(dt, db)), Math.min(Math.min(c1, c2), Math.min(c3, c4)));
				if (d >= t) continue;
				double l;
				if (d == dt || d == c1) l = 1.10;
				else if (d == dl) l = 1.03;
				else if (d == db || d == c4) l = 0.76;
				else if (d == dr) l = 0.86;
				else l = 0.94;
				if (d == 0) l = 1.0;
				int col = mul(C(ramp[d]), d == 0 ? 1.0 : l * bright);
				if (d == 1 && (d == dt || d == c1) && hash(px, py, 77) > 0.86) col = C(0xFFFBE6);
				im.set(px, py, col);
			}
		}
	}

	static void stud(Img im, int x, int y, int size, double bright) {
		// petit carré doré à bord sombre, centre creusé (coins des cadres)
		for (int j = 0; j < size; j++) {
			for (int i = 0; i < size; i++) {
				int c;
				if (i == 0 || j == 0 || i == size - 1 || j == size - 1) c = C(0x3A2006);
				else if (i == 1 || j == 1) c = C(0xFFE58C);
				else if (i == size - 2 || j == size - 2) c = C(0xA86A18);
				else c = C(0xE8B040);
				im.set(x + i, y + j, mul(c, bright));
			}
		}
		if (size >= 7) {
			int m = size / 2;
			for (int j = -1; j <= 1; j++) {
				for (int i = -1; i <= 1; i++) {
					im.set(x + m + i, y + m + j, C(Math.abs(i) + Math.abs(j) == 2 ? 0x8A5612 : 0x5A3608));
				}
			}
			im.set(x + m, y + m, C(0xF2C04A));
		}
	}

	// =================================================================================================== boutons de faction

	/** Bouton de faction w x 38, deux images l'une sous l'autre : normal, sélectionné (plus lumineux). */
	static Img factionButton(int w, int top, int mid, int bot, int seed) {
		Img out = new Img(w, 76);
		for (int frame = 0; frame < 2; frame++) {
			boolean lit = frame == 1;
			Img im = new Img(w, 38);
			int cut = 4;
			paint(im, (x, y) -> {
				if (!insideCut(x, y, 0, 0, w, 38, cut)) return 0;
				double t = y / 37.0;
				int c = ramp3(top, mid, bot, t);
				int d = Math.min(Math.min(x, w - 1 - x), Math.min(y, 37 - y));
				if (d < 10) c = mul(c, 0.80 + 0.02 * d);
				if (y >= 7 && y <= 9) c = mix(c, C(0xFFFFFF), y == 8 ? 0.16 : 0.08);
				c = mul(c, 0.95 + 0.08 * vn(x * 0.45, y * 0.2, seed));
				if (lit) c = mix(mul(c, 1.28), C(0xFFE0A0), 0.06);
				return c;
			});
			goldFrame(im, 0, 0, w, 38, GOLD5, cut, lit ? 1.12 : 1.0);
			// filet intérieur
			for (int x = 6; x < w - 6; x++) {
				im.set(x, 5, mix(im.get(x, 5), C(lit ? 0xFFE7A0 : 0x000000), lit ? 0.5 : 0.35));
				im.set(x, 32, mix(im.get(x, 32), C(0x000000), 0.4));
			}
			for (int y = 6; y < 32; y++) {
				im.set(5, y, mix(im.get(5, y), C(lit ? 0xFFE7A0 : 0x000000), lit ? 0.4 : 0.3));
				im.set(w - 6, y, mix(im.get(w - 6, y), C(0x000000), 0.4));
			}
			// ornements aux coins
			stud(im, 2, 2, 5, lit ? 1.1 : 1.0);
			stud(im, w - 7, 2, 5, lit ? 1.1 : 1.0);
			stud(im, 2, 31, 5, lit ? 1.1 : 1.0);
			stud(im, w - 7, 31, 5, lit ? 1.1 : 1.0);
			out.draw(im, 0, frame * 38);
		}
		return out;
	}

	// =================================================================================================== emblèmes (2x)

	static final int BONE = C(0xF4EFE3);
	static final int BONE_SH = C(0xC9C0AE);
	static final int INK = C(0x17100B);
	static final int HAT = C(0xF4CB45);
	static final int HAT_SH = C(0xD39E2A);
	static final int HAT_RED = C(0xD3261C);

	/** Tête de mort au chapeau de paille et tibias croisés, dessinée dans un carré de « size » pixels. */
	static Img jollyRoger(int size, int outlineColor, boolean bones) {
		double s = size / 64.0;
		Img im = new Img(size, size);
		if (bones) {
			double[][] b = {{11, 17, 53, 55}, {53, 17, 11, 55}};
			for (double[] e : b) {
				line(im, e[0] * s, e[1] * s, e[2] * s, e[3] * s, 3.0 * s, BONE);
				double dx = e[2] - e[0], dy = e[3] - e[1], len = Math.sqrt(dx * dx + dy * dy);
				double nx = -dy / len * 2.6, ny = dx / len * 2.6;
				for (int k = 0; k < 2; k++) {
					double ex = k == 0 ? e[0] : e[2], ey = k == 0 ? e[1] : e[3];
					shape(im, BONE, (x, y) -> ell(x, y, (ex + nx) * s, (ey + ny) * s, 3.7 * s, 3.7 * s)
							|| ell(x, y, (ex - nx) * s, (ey - ny) * s, 3.7 * s, 3.7 * s));
				}
			}
		}
		// crâne + mâchoire
		shape(im, BONE, (x, y) -> ell(x, y, 32 * s, 33 * s, 13.5 * s, 12.8 * s) || ell(x, y, 32 * s, 43.5 * s, 9.2 * s, 6.8 * s));
		paint(im, (x, y) -> {
			double bx = x / s, by = y / s;
			if (im.get(x, y) == BONE && (ell(bx, by, 32, 33, 13.5, 12.8) || ell(bx, by, 32, 43.5, 9.2, 6.8))
					&& (bx > 38.5 || by > 47)) return BONE_SH;
			return 0;
		});
		shape(im, INK, (x, y) -> ell(x, y, 26.8 * s, 34.5 * s, 3.8 * s, 4.3 * s) || ell(x, y, 37.2 * s, 34.5 * s, 3.8 * s, 4.3 * s));
		shape(im, INK, poly(32 * s, 38.6 * s, 30.2 * s, 41.6 * s, 33.8 * s, 41.6 * s));
		shape(im, INK, (x, y) -> {
			double bx = x / s, by = y / s;
			boolean row = Math.abs(by - 46.6) < 0.75 && bx > 25.5 && bx < 38.5;
			boolean teeth = by > 44.5 && by < 49.8 && (Math.abs(bx - 29) < 0.6 || Math.abs(bx - 32) < 0.6 || Math.abs(bx - 35) < 0.6);
			return row || teeth;
		});
		// chapeau de paille
		shape(im, HAT, (x, y) -> ell(x, y, 32 * s, 21 * s, 11.8 * s, 9.5 * s) && y < 25 * s);
		shape(im, HAT_RED, (x, y) -> ell(x, y, 32 * s, 21 * s, 11.8 * s, 9.5 * s) && y >= 20.2 * s && y < 24.6 * s);
		shape(im, HAT, (x, y) -> ell(x, y, 32 * s, 25.6 * s, 22 * s, 4.8 * s) && !(y < 25 * s && ell(x, y, 32 * s, 21 * s, 11.8 * s, 9.5 * s)));
		paint(im, (x, y) -> {
			int c = im.get(x, y);
			if (c != HAT) return 0;
			double bx = x / s, by = y / s;
			if (by > 26.8 || bx > 40.5 && by < 24) return HAT_SH;
			int k = (int) Math.floor((bx + by * 1.6) / 2.2);
			return (k & 3) == 0 ? mul(HAT, 0.9) : 0;
		});
		// reflet sur la calotte
		shape(im, mix(HAT, C(0xFFFFFF), 0.45), (x, y) -> ell(x, y, 28 * s, 15.5 * s, 3.5 * s, 2.0 * s));
		outline(im, outlineColor, Math.max(1, (int) Math.round(1.6 * s)));
		return im;
	}
	// =================================================================================================== logo (2x)

	static Font pickFont(float size) {
		for (String name : new String[] {"Arial Black", "Segoe UI Black", "Impact"}) {
			Font f = new Font(name, Font.PLAIN, Math.round(size));
			if (f.getFamily().equalsIgnoreCase(name)) return f;
		}
		return new Font(Font.SANS_SERIF, Font.BOLD, Math.round(size));
	}

	/** Masque (sans anticrénelage) d'un texte italique dans une image w x h. */
	static double TEXT_SY = 1.0;

	static boolean[] textMask(int w, int h, String text, Font font, double x, double baseline) {
		BufferedImage bi = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = bi.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
		g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
		AffineTransform at = AffineTransform.getScaleInstance(1, TEXT_SY);
		at.concatenate(AffineTransform.getShearInstance(-0.16, 0));
		g.setFont(font.deriveFont(at));
		g.setColor(java.awt.Color.WHITE);
		g.drawString(text, (float) x, (float) baseline);
		g.dispose();
		boolean[] m = new boolean[w * h];
		for (int y = 0; y < h; y++) {
			for (int xx = 0; xx < w; xx++) {
				m[y * w + xx] = (bi.getRGB(xx, y) >>> 24) > 127;
			}
		}
		return m;
	}

	static double textWidth(String text, Font font) {
		BufferedImage bi = new BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = bi.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
		double w = font.getStringBounds(text, g.getFontRenderContext()).getWidth();
		g.dispose();
		return w;
	}

	static boolean m(boolean[] mask, int w, int h, int x, int y) {
		return x >= 0 && y >= 0 && x < w && y < h && mask[y * w + x];
	}

	/** Logo « ShookPiece » 400 x 80 (2x) : tête de mort, lettres à contour, frise dorée avec vagues. */
	static Img logo() {
		int W = 400, H = 80;
		Img im = new Img(W, H);

		// ---- frise dorée sous le texte (dessinée avant les lettres)
		int by = 63;
		shape(im, C(0xE8B040), (x, y) -> y >= by && y < by + 8 && x > 56 && x < 394);
		for (int k = 0; k < 2; k++) {
			double cx = k == 0 ? 56 : 394;
			shape(im, C(0xE8B040), (x, y) -> {
				double d = Math.sqrt((x - cx) * (x - cx) + (y - (by + 2)) * (y - (by + 2)));
				return d < 7.5 && d > 3.2;
			});
		}
		paint(im, (x, y) -> {
			int c = im.get(x, y);
			if (c != C(0xE8B040)) return 0;
			if (y <= by + 1) return C(0xFFE58C);
			if (y >= by + 6) return C(0xA86A18);
			return 0;
		});
		// losange central
		shape(im, C(0xFFE07A), poly(230, by - 5, 237, by + 4, 230, by + 13, 223, by + 4));
		shape(im, C(0xD02A1E), poly(230, by, 233, by + 4, 230, by + 8, 227, by + 4));
		// vagues bleues posées sur la frise
		for (int i = 0; i < 2; i++) {
			int x0 = i == 0 ? 92 : 300, x1 = i == 0 ? 176 : 384;
			shape(im, C(0x2F7FE0), (x, y) -> {
				if (x < x0 || x > x1 || y > by + 1) return false;
				double ph = (x - x0) / 14.0 * Math.PI * 2;
				double top = by - 5 - 3 * Math.sin(ph);
				return y > top;
			});
			paint(im, (x, y) -> {
				if (im.get(x, y) != C(0x2F7FE0)) return 0;
				double ph = (x - x0) / 14.0 * Math.PI * 2;
				double top = by - 5 - 3 * Math.sin(ph);
				return y < top + 1.6 ? C(0xE6F6FF) : y < top + 3 ? C(0x7CC4FF) : 0;
			});
		}
		outline(im, C(0x3A2006), 1);

		// ---- lettres
		String a = "Shook", b = "Piece";
		double x0 = 84, x1 = 396;
		Font font = pickFont(60);
		double full = textWidth(a + b, font);
		font = pickFont((float) (60 * (x1 - x0 - 10) / full));
		double wa = textWidth(a, font);
		double baseline = 60;
		// lettres étirées en hauteur pour remplir le logo (hauteur visée : 46 pixels)
		TEXT_SY = 1.0;
		boolean[] probe = textMask(W, H * 2, a + b, font, x0 + 4, baseline);
		int pt = H * 2, pb = 0;
		for (int i = 0; i < probe.length; i++) if (probe[i]) { pt = Math.min(pt, i / W); pb = Math.max(pb, i / W); }
		TEXT_SY = 46.0 / Math.max(1, pb - pt + 1);
		boolean[] ma = textMask(W, H, a, font, x0 + 4, baseline);
		boolean[] mb = textMask(W, H, b, font, x0 + 4 + wa + 1, baseline);
		boolean[] all = new boolean[W * H];
		int top = H, bot = 0;
		for (int i = 0; i < all.length; i++) {
			all[i] = ma[i] || mb[i];
			if (all[i]) {
				top = Math.min(top, i / W);
				bot = Math.max(bot, i / W);
			}
		}
		// extrusion (relief vers le bas-droite)
		for (int d = 4; d >= 1; d--) {
			for (int y = 0; y < H; y++) {
				for (int x = 0; x < W; x++) {
					if (m(all, W, H, x - d / 2, y - d)) im.set(x, y, C(d >= 3 ? 0x07102C : 0x0C1A44));
				}
			}
		}
		// contour épais
		boolean[] dil = all.clone();
		for (int k = 0; k < 3; k++) {
			boolean[] n = dil.clone();
			for (int y = 0; y < H; y++) {
				for (int x = 0; x < W; x++) {
					if (dil[y * W + x]) continue;
					if (m(dil, W, H, x + 1, y) || m(dil, W, H, x - 1, y) || m(dil, W, H, x, y + 1) || m(dil, W, H, x, y - 1)
							|| (k == 1 && (m(dil, W, H, x + 1, y + 1) || m(dil, W, H, x - 1, y - 1)))) n[y * W + x] = true;
				}
			}
			int col = k == 2 ? 0x081232 : 0x10245C;
			for (int i = 0; i < n.length; i++) {
				if (n[i] && !dil[i]) im.p[i] = C(col);
			}
			dil = n;
		}
		// remplissage en dégradé + liseré clair en haut à gauche, sombre en bas à droite
		int ft = top, fb = bot;
		for (int y = 0; y < H; y++) {
			for (int x = 0; x < W; x++) {
				int i = y * W + x;
				if (!all[i]) continue;
				double t = (y - ft) / (double) Math.max(1, fb - ft);
				int c = ma[i] ? ramp3(0xFFFFFF, 0xDDF0FF, 0x7FBDF5, t) : ramp3(0xFFF0A0, 0xFFC63A, 0xEE7A18, t);
				boolean edgeTL = !m(all, W, H, x - 1, y) || !m(all, W, H, x, y - 1);
				boolean edgeBR = !m(all, W, H, x + 1, y) || !m(all, W, H, x, y + 1);
				if (edgeTL) c = mix(c, C(0xFFFFFF), 0.65);
				else if (edgeBR) c = mul(c, ma[i] ? 0.72 : 0.78);
				if (Math.abs(y - (ft + (fb - ft) * 0.42)) < 0.6) c = mix(c, C(0xFFFFFF), 0.25);
				im.p[i] = c;
			}
		}

		// ---- tête de mort au chapeau de paille (par-dessus le début du texte)
		Img skull = jollyRoger(84, C(0x0B1636), true);
		im.draw(skull, -2, -6);
		return im;
	}

	/** Parchemin sous le logo, 220 x 22 (1x), avec un losange doré à chaque bout. */
	static Img ribbon() {
		Img im = new Img(220, 22);
		int paper = C(0xF2DFB0);
		// queues (en retrait, plus sombres)
		shape(im, C(0xC9A468), poly(10, 6, 24, 6, 24, 21, 10, 21, 15, 13.5));
		shape(im, C(0xC9A468), poly(210, 6, 196, 6, 196, 21, 210, 21, 205, 13.5));
		// corps
		shape(im, paper, (x, y) -> x > 18 && x < 202 && y > 1 + 1.2 * Math.sin(x * 0.07) && y < 18.5 + 1.2 * Math.sin(x * 0.07));
		paint(im, (x, y) -> {
			int c = im.get(x, y);
			if (c != paper) return 0;
			double t = y / 20.0;
			int base = mix(C(0xF7E7BE), C(0xDDBF82), t);
			base = mul(base, 0.95 + 0.08 * vn(x * 0.3, y * 0.5, 31));
			if (x < 24 || x > 196) base = mul(base, 0.9);
			if (hash(x, y, 9) > 0.985) base = mul(base, 0.85);
			return base;
		});
		// plis (rouleaux aux extrémités)
		shape(im, C(0xB88E52), (x, y) -> (Math.abs(x - 22) < 1.5 || Math.abs(x - 198) < 1.5) && y > 2 && y < 20);
		outline(im, C(0x5C3D1C), 1);
		// losanges
		for (int cx : new int[] {4, 215}) {
			shape(im, C(0xF2BE45), poly(cx, 6, cx + 4, 11, cx, 16, cx - 4, 11));
			im.set(cx, 8, C(0xFFF2B0));
			im.set(cx - 1, 9, C(0xFFE58C));
		}
		outline(im, C(0x3A2006), 1);
		return im;
	}

	/** Gouvernail 64 x 64 (2x). */
	static Img wheel() {
		Img im = new Img(64, 64);
		double c = 32;
		int woodC = C(0x8A5428), woodD = C(0x5A3418), gold = C(0xE8B040);
		for (int k = 0; k < 8; k++) {
			double a = k * Math.PI / 4 + Math.PI / 8;
			double ex = c + Math.cos(a) * 26, ey = c + Math.sin(a) * 26;
			line(im, c, c, ex, ey, 1.8, woodC);
			shape(im, woodC, (x, y) -> ell(x, y, c + Math.cos(a) * 28.5, c + Math.sin(a) * 28.5, 3.2, 3.2));
		}
		shape(im, woodC, (x, y) -> {
			double d = Math.hypot(x - c, y - c);
			return d < 22 && d > 16.5;
		});
		shape(im, gold, (x, y) -> {
			double d = Math.hypot(x - c, y - c);
			return (d < 22 && d > 20.6) || (d < 17.9 && d > 16.5);
		});
		shape(im, gold, (x, y) -> ell(x, y, c, c, 7.5, 7.5));
		shape(im, woodD, (x, y) -> ell(x, y, c, c, 3.6, 3.6));
		shape(im, C(0xFFE58C), (x, y) -> ell(x, y, c - 2, c - 2.5, 2, 1.2));
		paint(im, (x, y) -> {
			int col = im.get(x, y);
			if (col == woodC && (x + y) > 66) return woodD;
			if (col == gold && (x + y) > 68) return C(0xB07820);
			return 0;
		});
		outline(im, C(0x2A1606), 2);
		return im;
	}

	/** Planche « Races » 120 x 26 (1x) : bois clair, clous. */
	static Img sign() {
		Img im = new Img(120, 26);
		Shape s = poly(2, 3, 112, 1, 118, 6, 116, 13, 119, 21, 110, 25, 4, 24, 1, 14);
		paint(im, (x, y) -> {
			if (!s.in(x + 0.5, y + 0.5)) return 0;
			int c = wood(0xC89A5C, x, y, 41);
			if (y < 4) c = mix(c, C(0xF2D49A), 0.4);
			if (y > 21) c = mul(c, 0.82);
			if (y == 12) c = mul(c, 0.88);
			return c;
		});
		outline(im, C(0x4A2C12), 2);
		for (int[] n : new int[][] {{8, 7}, {8, 18}, {110, 7}, {109, 18}}) {
			im.set(n[0], n[1], C(0x2A1A10));
			im.set(n[0] + 1, n[1], C(0x5A4636));
			im.set(n[0], n[1] - 1, C(0x8A7A6A));
		}
		return im;
	}

	// =================================================================================================== panneau Races

	static Img racesPanel() {
		int W = 138, H = 166;
		Img im = new Img(W, H);
		// fond : planches verticales sombres
		paint(im, (x, y) -> {
			int plank = x / 23;
			int c = wood(plank % 2 == 0 ? 0x2E1D13 : 0x281910, y, x, 50 + plank);
			if (x % 23 == 0) c = C(0x140C07);
			return c;
		});
		// cadre en poutres
		paint(im, (x, y) -> {
			int d = Math.min(Math.min(x, W - 1 - x), Math.min(y, H - 1 - y));
			int bottom = H - 1 - y;
			int t = bottom < 9 ? 9 : 6;
			if (d >= t && bottom >= 9) return 0;
			if (bottom < 9 && x > 5 && x < W - 6 && d >= 6 && bottom >= 0) {
				int c = wood(0x5C3920, x, y, 61);
				if (bottom == 8) c = C(0xD6982B);
				if (bottom == 7) c = C(0x7A4A12);
				return c;
			}
			int c = wood(0x5A3820, (x == d || W - 1 - x == d) ? y : x, d, 60);
			if (d == 0) c = C(0x1A0E06);
			else if (d == 1) c = mul(c, (y < H / 2 && x < W / 2) ? 1.25 : 1.1);
			else if (d == 5) c = C(0xC08A2A);
			return c;
		});
		// montants dorés des coins
		stud(im, 0, 0, 11, 1.0);
		stud(im, W - 11, 0, 11, 1.0);
		stud(im, 0, H - 11, 11, 1.0);
		stud(im, W - 11, H - 11, 11, 1.0);
		stud(im, W / 2 - 4, H - 9, 9, 1.0);
		return im;
	}

	/** Bouton de race : trois images 124 x 30 (normal, survol, sélectionné). Le bouton occupe 118 x 24 à (3, 3). */
	static Img raceButton() {
		Img out = new Img(124, 90);
		for (int f = 0; f < 3; f++) {
			Img im = new Img(124, 30);
			boolean hover = f == 1, sel = f == 2;
			if (sel) {
				for (int y = 0; y < 30; y++) {
					for (int x = 0; x < 124; x++) {
						int dx = Math.max(0, Math.max(3 - x, x - 120)), dy = Math.max(0, Math.max(3 - y, y - 26));
						double d = Math.hypot(dx, dy);
						if (d > 0 && d <= 3.2) {
							int c = mix(C(0xFFD860), C(0x5AB4FF), d / 3.2);
							im.set(x, y, A(c, (int) (210 * Math.pow(1 - d / 3.4, 1.4))));
						}
					}
				}
			}
			int topC = sel ? 0x214F96 : hover ? 0x2A3350 : 0x1F2332;
			int botC = sel ? 0x0F2448 : hover ? 0x181D2E : 0x111420;
			paint(im, (x, y) -> {
				if (!insideCut(x, y, 3, 3, 118, 24, 2)) return 0;
				double t = (y - 3) / 23.0;
				int c = mix(C(topC), C(botC), t);
				c = mul(c, 0.96 + 0.06 * vn(x * 0.4, y * 0.3, 70 + (sel ? 2 : hover ? 1 : 0)));
				if (y == 5) c = mix(c, C(0xFFFFFF), sel ? 0.18 : 0.07);
				return c;
			});
			int[] ramp = sel ? new int[] {0x6A4208, 0xFFE58A, 0xF2B940} : hover ? new int[] {0x5A380A, 0xF5C850} : GOLD2;
			goldFrame(im, 3, 3, 118, 24, ramp, 2, 1.0);
			if (sel) {
				for (int x = 7; x < 117; x++) {
					im.set(x, 6, mix(im.get(x, 6), C(0x9AD8FF), 0.45));
				}
			}
			out.draw(im, 0, f * 30);
		}
		return out;
	}

	static Img pointer() {
		Img im = new Img(12, 14);
		shape(im, C(0xF2BE45), poly(1, 1, 11, 7, 1, 13));
		paint(im, (x, y) -> {
			if (im.get(x, y) != C(0xF2BE45)) return 0;
			return y < 6 ? C(0xFFE58C) : y > 8 ? C(0xC88A24) : 0;
		});
		outline(im, C(0x3A2006), 1);
		return im;
	}

	// =================================================================================================== flèches

	/** 80 x 76 : [gauche, droite] x [normal, survol]. Chaque flèche fait 40 x 38. */
	static Img arrows() {
		Img out = new Img(80, 76);
		for (int f = 0; f < 2; f++) {
			boolean hov = f == 1;
			Img im = new Img(40, 38);
			int cut = 8;
			paint(im, (x, y) -> {
				if (!insideCut(x, y, 0, 0, 40, 38, cut)) return 0;
				int c = wood(hov ? 0x734628 : 0x5A361E, x, y, 90);
				double t = y / 37.0;
				c = mul(c, 1.12 - 0.25 * t);
				return c;
			});
			goldFrame(im, 0, 0, 40, 38, new int[] {0x3A2006, 0xFFE38A, 0xE2A432, 0x7A4A10}, cut, hov ? 1.15 : 1.0);
			Img chev = new Img(40, 38);
			int g = C(hov ? 0xFFE27A : 0xF6C845);
			line(chev, 24.5, 9.5, 14, 19, 3.4, g);
			line(chev, 14, 19, 24.5, 28.5, 3.4, g);
			paint(chev, (x, y) -> chev.get(x, y) == g && y > 19 ? C(hov ? 0xF5B030 : 0xDE9A26) : 0);
			paint(chev, (x, y) -> chev.get(x, y) == g && (x + y) < 34 ? C(0xFFF2B4) : 0);
			outline(chev, C(0x3A2006), 1);
			im.draw(chev, 0, 0);
			out.draw(im, 0, f * 38);
			out.draw(im.flipX(), 40, f * 38);
		}
		return out;
	}

	// =================================================================================================== description

	static Img descPanel() {
		int W = 248, H = 62;
		Img im = new Img(W, H);
		paint(im, (x, y) -> {
			if (!insideCut(x, y, 0, 0, W, H, 0)) return 0;
			int c = mix(C(0x1E1C24), C(0x111015), y / 61.0);
			c = mul(c, 0.94 + 0.1 * vn(x * 0.3, y * 0.3, 200));
			return c;
		});
		goldFrame(im, 0, 0, W, H, new int[] {0x3A2006, 0xF8D468, 0xC48A2A, 0x6E420C}, 0, 1.0);
		for (int x = 6; x < W - 6; x++) {
			im.set(x, 5, mix(im.get(x, 5), C(0x6A5A40), 0.5));
		}
		// coins ouvragés
		stud(im, 0, 0, 11, 1.0);
		stud(im, W - 11, 0, 11, 1.0);
		stud(im, 0, H - 11, 11, 1.0);
		stud(im, W - 11, H - 11, 11, 1.0);
		// filet sous le titre, avec losange central
		for (int x = 40; x < W - 40; x++) {
			double t = Math.min(1, Math.min(x - 40, W - 40 - x) / 30.0);
			im.set(x, 21, mix(im.get(x, 21), C(0xE0A830), 0.9 * t));
			im.set(x, 22, mix(im.get(x, 22), C(0x5A3608), 0.7 * t));
		}
		shape(im, C(0xF2C04A), poly(124, 18, 127.5, 21.5, 124, 25, 120.5, 21.5));
		im.set(124, 20, C(0xFFF2B0));
		return im;
	}

	// =================================================================================================== bouton Commencer

	/** 182 x 168 : trois images 182 x 56 (normal, survol, désactivé). */
	static Img startButton() {
		int W = 182, H = 56;
		Img out = new Img(W, H * 3);
		for (int f = 0; f < 3; f++) {
			boolean hov = f == 1, off = f == 2;
			Img im = new Img(W, H);
			int cut = 5;
			paint(im, (x, y) -> {
				if (!insideCut(x, y, 0, 0, W, H, cut)) return 0;
				double t = y / (double) (H - 1);
				int c = off ? ramp3(0x5E322A, 0x46221C, 0x2E1410, t) : ramp3(0xE63E26, 0xB81E12, 0x7A0C07, t);
				if (hov) c = mix(mul(c, 1.16), C(0xFF8A40), 0.06);
				if (y > 5 && y < 22) c = mix(c, C(0xFFFFFF), off ? 0.04 : 0.09 * (1 - (y - 5) / 17.0) + 0.03);
				int d = Math.min(Math.min(x, W - 1 - x), Math.min(y, H - 1 - y));
				if (d < 12) c = mul(c, 0.82 + 0.015 * d);
				c = mul(c, 0.96 + 0.07 * vn(x * 0.35, y * 0.2, 300));
				return c;
			});
			int[] ramp = off ? new int[] {0x2A1A08, 0xB49A62, 0x8A6E3A, 0x5A4020} : new int[] {0x3A2006, 0xFFE694, 0xF0BC48, 0xB8781E};
			goldFrame(im, 0, 0, W, H, ramp, cut, hov ? 1.12 : 1.0);
			double sb = off ? 0.7 : hov ? 1.1 : 1.0;
			stud(im, 2, 2, 7, sb);
			stud(im, W - 9, 2, 7, sb);
			stud(im, 2, H - 9, 7, sb);
			stud(im, W - 9, H - 9, 7, sb);
			// séparateur vertical
			for (int y = 12; y < H - 12; y++) {
				double t = Math.min(1, Math.min(y - 12, H - 12 - y) / 6.0);
				im.set(52, y, mix(im.get(52, y), C(off ? 0xA08A60 : 0xFFDC7A), 0.9 * t));
				im.set(53, y, mix(im.get(53, y), C(0x3A0804), 0.6 * t));
			}
			out.draw(im, 0, f * H);
		}
		return out;
	}

	static Img anchor() {
		Img im = new Img(48, 56);
		int g = C(0xF2BE45);
		shape(im, g, (x, y) -> {
			double d = Math.hypot(x - 24, y - 7.5);
			return d < 5.5 && d > 2.6;
		});
		shape(im, g, (x, y) -> Math.abs(x - 24) < 2.6 && y > 11 && y < 48);
		shape(im, g, (x, y) -> Math.abs(y - 15.5) < 2.2 && x > 12 && x < 36);
		shape(im, g, (x, y) -> ell(x, y, 12.5, 15.5, 2.6, 2.6) || ell(x, y, 35.5, 15.5, 2.6, 2.6));
		shape(im, g, (x, y) -> {
			double d = Math.hypot(x - 24, y - 30);
			return d < 19 && d > 14.8 && y > 32;
		});
		shape(im, g, poly(3, 30, 11.5, 34, 5.5, 41));
		shape(im, g, poly(45, 30, 36.5, 34, 42.5, 41));
		shape(im, g, poly(24, 52, 19, 46, 29, 46));
		paint(im, (x, y) -> {
			if (im.get(x, y) != g) return 0;
			if (x < 23 && y < 46 || y < 14) return C(0xFFE58C);
			if (x > 26 || y > 47) return C(0xC88424);
			return 0;
		});
		outline(im, C(0x3A2006), 2);
		return im;
	}

	static Img halo() {
		Img im = new Img(128, 128);
		paint(im, (x, y) -> {
			double r = Math.hypot(x + 0.5 - 64, y + 0.5 - 64) / 64.0;
			if (r >= 1) return 0;
			double a = Math.pow(1 - r, 2.0) * 235;
			return A(mix(C(0xFFF6D6), C(0xBFE6FF), r), (int) a);
		});
		return im;
	}

	static Img rays() {
		Img im = new Img(128, 128);
		paint(im, (x, y) -> {
			double dx = x + 0.5 - 64, dy = y + 0.5 - 64;
			double r = Math.hypot(dx, dy) / 64.0;
			if (r >= 1 || r < 0.05) return 0;
			double a = Math.atan2(dy, dx);
			double ray = Math.cos(a * 9);
			double m = Math.max(0, (ray - 0.25) / 0.75);
			double alpha = m * Math.pow(1 - r, 1.3) * 230 * Math.min(1, r * 6);
			return A(0xFFE27A, (int) alpha);
		});
		return im;
	}

	// =================================================================================================== décor
	static Img sparkle() {
		Img im = new Img(128, 64);
		for (int k = 0; k < 150; k++) {
			int x = (int) (hash(k, 1, 500) * 128), y = (int) (hash(k, 2, 500) * 64);
			int len = 2 + (int) (hash(k, 3, 500) * 6);
			int col = hash(k, 4, 500) > 0.4 ? 0xFFFFFF : 0x9ED8FF;
			int alpha = 80 + (int) (hash(k, 5, 500) * 150);
			for (int i = 0; i < len; i++) {
				im.put((x + i) % 128, y, A(col, i == 0 || i == len - 1 ? alpha / 2 : alpha));
			}
		}
		// crêtes de vagues plus foncées
		for (int k = 0; k < 70; k++) {
			int x = (int) (hash(k, 6, 501) * 128), y = (int) (hash(k, 7, 501) * 64);
			int len = 4 + (int) (hash(k, 8, 501) * 10);
			for (int i = 0; i < len; i++) {
				im.put((x + i) % 128, y, A(0x0A3E8A, 90));
			}
		}
		return im;
	}

	/** Rambarde 60 x 38 (1x), raccordable horizontalement. */
	static Img glow() {
		Img im = new Img(64, 64);
		paint(im, (x, y) -> {
			double r = Math.hypot(x + 0.5 - 32, y + 0.5 - 32) / 32.0;
			if (r >= 1) return 0;
			return A(0xFFB648, (int) (Math.pow(1 - r, 2.2) * 200));
		});
		return im;
	}
	// =================================================================================================== aperçu à plat

	/** Planche de toutes les textures d'interface (tools/menu/textures.png). Le décor est vérifié par MakeMenuDecor (decor_preview.png). */
	static void preview() throws IOException {
		BufferedImage b;
		// planche de toutes les textures
		int sheetW = 1100, x = 4, y = 4, rowH = 0;
		Img sheet = new Img(sheetW, 1400);
		paint(sheet, (xx, yy) -> ((xx / 8 + yy / 8) & 1) == 0 ? C(0x55606E) : C(0x48525E));
		for (Map.Entry<String, Img> e : ALL.entrySet()) {
			Img im = e.getValue();
			int sc = im.w <= 72 ? 3 : im.w <= 140 ? 2 : 1;
			if (x + im.w * sc > sheetW) {
				x = 4;
				y += rowH + 6;
				rowH = 0;
			}
			sheet.drawScaled(im, x, y, im.w * sc, im.h * sc);
			x += im.w * sc + 6;
			rowH = Math.max(rowH, im.h * sc);
		}
		b = new BufferedImage(sheet.w, Math.min(1400, y + rowH + 6), BufferedImage.TYPE_INT_ARGB);
		b.setRGB(0, 0, sheet.w, b.getHeight(), sheet.p, 0, sheet.w);
		ImageIO.write(b, "png", new File(PREVIEW + "textures.png"));
	}
}
