import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.GeneralPath;
import java.awt.geom.Path2D;
import java.awt.geom.QuadCurve2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

import javax.imageio.ImageIO;

/**
 * Textures du Ushi Ushi no Mi (girafe de Kaku), toutes dessinées par ce programme (aucune image copiée) :
 *  - textures/entity/giraffe.png (128x128) : coques de l'hybride, corps de la girafe, tête (rectangles de texture recopiés de
 *    client/render/GiraffeModels.java), pelage réticulé (taches brun-orangé séparées de fines lignes crème) ;
 *  - textures/entity/giraffe_haki.png : idem, sabots et museau noircis (Haki de l'Armement) ;
 *  - textures/entity/giraffe_neck.png (64x64) : 4 faces du cou (raccord vertical et autour du cou) + crinière ;
 *  - textures/fx/ushi/*.png : fuseau de la lame, traits, anneau, cadre carré, entaille, nuage ;
 *  - textures/gui/fruit/ushi_0..3.png : icônes des 4 techniques.
 * Lancer depuis la racine : java tools/giraffe/MakeGiraffe.java
 */
public class MakeGiraffe {
	static final String ROOT = "src/client/resources/assets/minepiece/textures/";

	static final int CREAM = 0xF2E2BC;
	static final int CREAM_D = 0xE3CC9C;
	static final int PATCH = 0xB86A2E;
	static final int PATCH_D = 0x8E4E20;
	static final int HOOF = 0x3B2B22;
	static final int HOOF_L = 0x5A4434;
	static final int CAP = 0x17171D;
	static final int CAP_L = 0x2B2B35;
	static final int HAKI = 0x15101E;
	static final int HAKI_L = 0x4A2F7A;

	public static void main(String[] args) throws Exception {
		BufferedImage tex = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
		paintAtlas(tex, false);
		save(tex, "entity/giraffe.png");
		BufferedImage haki = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
		paintAtlas(haki, true);
		save(haki, "entity/giraffe_haki.png");
		save(neck(), "entity/giraffe_neck.png");
		new File(ROOT + "fx/ushi").mkdirs();
		save(lens(), "fx/ushi/lens.png");
		save(streak(), "fx/ushi/streak.png");
		save(ring(), "fx/ushi/ring.png");
		save(square(), "fx/ushi/square.png");
		save(slash(), "fx/ushi/slash.png");
		save(puff(), "fx/ushi/puff.png");
		for (int i = 0; i < 4; i++) {
			save(icon(i), "gui/fruit/ushi_" + i + ".png");
		}
		System.out.println("Textures du Ushi Ushi no Mi écrites.");
	}

	static void save(BufferedImage img, String path) throws Exception {
		File f = new File(ROOT + path);
		f.getParentFile().mkdirs();
		ImageIO.write(img, "png", f);
	}

	// ================================================================== pelage réticulé

	/** Champ de Voronoï (cellules ~cell px) : renvoie [d1, d2, id] pour le pixel (x, y), raccord tous les wrapX / wrapY pixels. */
	static final class Cells {
		final double[] px, py;
		final int n;
		final double wrapX, wrapY;

		Cells(long seed, double w, double h, double cell, double wrapX, double wrapY) {
			Random r = new Random(seed);
			int nx = Math.max(1, (int) Math.round(w / cell)), ny = Math.max(1, (int) Math.round(h / cell));
			n = nx * ny;
			px = new double[n];
			py = new double[n];
			for (int j = 0; j < ny; j++) {
				for (int i = 0; i < nx; i++) {
					px[j * nx + i] = (i + 0.2 + 0.6 * r.nextDouble()) * w / nx;
					py[j * nx + i] = (j + 0.2 + 0.6 * r.nextDouble()) * h / ny;
				}
			}
			this.wrapX = wrapX;
			this.wrapY = wrapY;
		}

		double[] at(double x, double y) {
			double d1 = 1e9, d2 = 1e9;
			int id = 0;
			for (int k = 0; k < n; k++) {
				double dx = Math.abs(x - px[k]), dy = Math.abs(y - py[k]);
				if (wrapX > 0) {
					dx = Math.min(dx, wrapX - dx);
				}
				if (wrapY > 0) {
					dy = Math.min(dy, wrapY - dy);
				}
				double d = Math.sqrt(dx * dx + dy * dy);
				if (d < d1) {
					d2 = d1;
					d1 = d;
					id = k;
				} else if (d < d2) {
					d2 = d;
				}
			}
			return new double[] {d1, d2, id};
		}
	}

	static int shade(int rgb, double k) {
		int r = (int) Math.max(0, Math.min(255, ((rgb >> 16) & 255) * k));
		int g = (int) Math.max(0, Math.min(255, ((rgb >> 8) & 255) * k));
		int b = (int) Math.max(0, Math.min(255, (rgb & 255) * k));
		return r << 16 | g << 8 | b;
	}

	static int mix(int a, int b, double t) {
		int r = (int) Math.round(((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
		int g = (int) Math.round(((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
		int bl = (int) Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
		return r << 16 | g << 8 | bl;
	}

	/** Couleur du pelage en (x, y) : tache (teinte propre à chaque cellule, bord plus sombre) ou ligne crème. */
	static int hide(Cells c, double x, double y, double line, double light) {
		double[] d = c.at(x, y);
		if (d[1] - d[0] < line) {
			return shade(CREAM, 0.98 + 0.04 * light);
		}
		Random r = new Random((long) d[2] * 7919L);
		int base = mix(PATCH, PATCH_D, r.nextDouble() * 0.6);
		double edge = Math.min(1.0, (d[1] - d[0] - line) / 2.2);
		return shade(base, (0.86 + 0.14 * edge) * (0.95 + 0.1 * light));
	}

	// ================================================================== atlas des modèles

	interface Painter {
		/** Couleur ARGB du pixel (fx, fy) de la face f (0 dessus, 1 dessous, 2 côté droit, 3 avant, 4 côté gauche, 5 arrière), w x h. */
		int paint(int face, int fx, int fy, int w, int h, int ax, int ay);
	}

	static void box(BufferedImage img, int u, int v, int w, int h, int d, Painter p) {
		int[][] rects = {
				{u + d, v, w, d}, {u + d + w, v, w, d},
				{u, v + d, d, h}, {u + d, v + d, w, h}, {u + d + w, v + d, d, h}, {u + d + w + d, v + d, w, h}};
		for (int f = 0; f < 6; f++) {
			int[] r = rects[f];
			for (int y = 0; y < r[3]; y++) {
				for (int x = 0; x < r[2]; x++) {
					img.setRGB(r[0] + x, r[1] + y, p.paint(f, x, y, r[2], r[3], r[0] + x, r[1] + y));
				}
			}
		}
	}

	static int opaque(int rgb) {
		return 0xFF000000 | rgb;
	}

	static void paintAtlas(BufferedImage img, boolean haki) {
		Cells body = new Cells(11, 128, 128, 5.0, 128, 128);
		Cells fine = new Cells(23, 128, 128, 3.4, 128, 128);
		Painter hidePaint = (f, x, y, w, h, ax, ay) -> {
			double light = f == 0 ? 1.0 : f == 1 ? -1.0 : 0.0;
			return opaque(hide(body, ax, ay, 0.95, light));
		};
		Painter finePaint = (f, x, y, w, h, ax, ay) -> {
			double light = f == 0 ? 1.0 : f == 1 ? -1.0 : 0.0;
			return opaque(hide(fine, ax, ay, 0.8, light));
		};
		Painter hoof = (f, x, y, w, h, ax, ay) -> {
			int base = haki ? HAKI : HOOF, hi = haki ? HAKI_L : HOOF_L;
			if (f == 0) {
				return opaque(hi);
			}
			// reflet en haut de chaque face, fente du sabot au milieu de la face avant
			if (y == 0) {
				return opaque(hi);
			}
			if (f == 3 && x == w / 2 && y > 0) {
				return opaque(shade(base, 0.7));
			}
			return opaque(haki && (x + y) % 5 == 0 ? HAKI_L : base);
		};

		// ---- hybride
		box(img, 0, 0, 10, 8, 6, (f, x, y, w, h, ax, ay) -> {
			// torse musclé : pectoraux plus clairs au milieu de la face avant
			int c = hide(body, ax, ay, 0.95, f == 0 ? 1 : 0);
			if (f == 3) {
				boolean pec = y >= 2 && y <= 5 && (x >= 1 && x <= 3 || x >= w - 4 && x <= w - 2);
				if (pec) {
					c = shade(c, 1.08);
				}
				if (x == w / 2 || x == w / 2 - 1) {
					c = shade(c, 0.9);
				}
			}
			return opaque(c);
		});
		box(img, 32, 0, 8, 4, 4, (f, x, y, w, h, ax, ay) -> {
			// ventre clair aux abdominaux bien découpés (face avant), pelage sur les côtés
			if (f == 3 || f == 1) {
				int c = CREAM;
				if (f == 3 && (x == w / 2 || x == w / 2 - 1) && y < h) {
					c = CREAM_D;
				}
				if (f == 3 && y == 1) {
					c = CREAM_D;
				}
				return opaque(c);
			}
			return opaque(hide(body, ax, ay, 0.95, 0));
		});
		box(img, 56, 0, 6, 2, 6, hidePaint);
		box(img, 0, 14, 4, 10, 4, hidePaint);
		box(img, 16, 14, 4, 3, 4, hoof);
		box(img, 32, 14, 4, 10, 4, hidePaint);
		box(img, 48, 14, 4, 2, 4, hoof);
		box(img, 104, 36, 1, 8, 1, (f, x, y, w, h, ax, ay) -> opaque(CREAM_D));
		box(img, 108, 36, 2, 3, 2, (f, x, y, w, h, ax, ay) -> opaque(y == 0 && f != 1 ? 0x4A2A18 : 0x2A1810));

		// ---- girafe complète
		box(img, 0, 30, 10, 10, 20, (f, x, y, w, h, ax, ay) -> {
			if (f == 1) {
				return opaque(CREAM);   // ventre
			}
			int c = hide(body, ax, ay, 0.95, f == 0 ? 1 : 0);
			// le bas des flancs s'éclaircit vers le ventre
			if ((f == 2 || f == 4 || f == 3 || f == 5) && y >= h - 2) {
				c = mix(c, CREAM, 0.5);
			}
			return opaque(c);
		});
		box(img, 60, 30, 9, 3, 8, hidePaint);
		box(img, 0, 60, 4, 9, 4, hidePaint);
		box(img, 16, 60, 3, 8, 3, (f, x, y, w, h, ax, ay) -> {
			// les pattes s'éclaircissent vers le bas (comme une vraie girafe)
			int c = hide(fine, ax, ay, 0.8, 0);
			return opaque(mix(c, CREAM, Math.min(1.0, y / (double) Math.max(1, h)) * 0.75));
		});
		box(img, 28, 60, 3, 2, 3, hoof);

		// ---- tête de Kaku
		box(img, 80, 0, 6, 5, 7, (f, x, y, w, h, ax, ay) -> {
			int c = hide(fine, ax, ay, 0.8, f == 0 ? 1 : 0);
			if (f == 1) {
				return opaque(CREAM);
			}
			if (f == 2 || f == 4) {
				// grands yeux noirs de Kaku sur les côtés (vers l'avant de la face), reflet blanc, cils
				int ex = f == 2 ? 1 : w - 3;
				int dxe = x - ex, dye = y - 1;
				if (dxe >= 0 && dxe <= 1 && dye >= 0 && dye <= 2) {
					return opaque(dxe == (f == 2 ? 1 : 0) && dye == 0 ? 0xFFFFFF : 0x0E0C0C);
				}
				if (y == 0 && x >= ex - 1 && x <= ex + 2) {
					return opaque(0x1A1210);   // cils
				}
				if (y >= 3) {
					return opaque(mix(c, CREAM, 0.55));   // joues claires
				}
			}
			return opaque(c);
		});
		box(img, 64, 14, 5, 4, 7, (f, x, y, w, h, ax, ay) -> {
			int base = haki ? HAKI : 0xEBD3A2;
			if (haki) {
				return opaque((x + 2 * y) % 6 == 0 ? HAKI_L : f == 0 ? shade(HAKI_L, 0.7) : base);
			}
			if (f == 3) {
				// le nez carré : deux narines et la ligne de la bouche
				if (y == 1 && (x == 1 || x == w - 2)) {
					return opaque(0x3A2418);
				}
				if (y == h - 1) {
					return opaque(0x9E7A55);
				}
				return opaque(0xF0DCB0);
			}
			if (f == 0) {
				// quelques petites taches sur le dessus du museau, près des yeux
				return opaque(y > h - 3 ? hide(fine, ax, ay, 0.8, 1) : 0xEFD8AA);
			}
			if ((f == 2 || f == 4) && y == h - 1) {
				return opaque(0x9E7A55);   // commissure
			}
			return opaque(f == 1 ? 0xE4CA97 : base);
		});
		box(img, 112, 30, 1, 4, 1, (f, x, y, w, h, ax, ay) -> opaque(y == 0 ? 0xD9BE86 : 0xE8D2A0));
		box(img, 116, 30, 2, 1, 2, (f, x, y, w, h, ax, ay) -> opaque(f == 0 ? 0x2A221C : 0x14100C));
		box(img, 94, 36, 3, 1, 2, (f, x, y, w, h, ax, ay) -> opaque(f == 1 ? 0xD9A88A : f == 0 ? 0xE9D2A2 : 0xDCC08C));
		box(img, 88, 14, 7, 2, 7, (f, x, y, w, h, ax, ay) -> {
			// casquette noire de CP9 : léger reflet, couture au milieu du dessus
			if (f == 0) {
				return opaque(x == w / 2 ? 0x0E0E12 : (x + y) % 7 == 0 ? CAP_L : CAP);
			}
			return opaque(y == h - 1 ? 0x0E0E12 : y == 0 ? CAP_L : CAP);
		});
		box(img, 94, 30, 6, 1, 3, (f, x, y, w, h, ax, ay) -> opaque(f == 0 ? CAP_L : 0x101015));
	}

	// ================================================================== cou

	static BufferedImage neck() {
		BufferedImage img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
		// les 4 faces forment un tour de 32 px : motif raccordé autour du cou et tous les 64 px de haut
		Cells c = new Cells(37, 32, 64, 4.6, 32, 64);
		for (int y = 0; y < 64; y++) {
			for (int x = 0; x < 32; x++) {
				int face = x / 8;
				int col = hide(c, x + 0.5, y + 0.5, 0.9, face == 0 ? 0.5 : 0.0);
				if (face == 0) {
					col = mix(col, CREAM, 0.25);   // gorge plus claire
				}
				if (face == 2 && (x % 8 == 3 || x % 8 == 4)) {
					col = mix(col, 0x7A4220, 0.6);   // racine de la crinière
				}
				img.setRGB(x, y, opaque(col));
			}
			// crinière : mèches brunes et orangées, pointes plus claires
			for (int x = 32; x < 40; x++) {
				int k = x - 32;
				Random r = new Random(y / 3 * 31L + k);
				int base = (y / 3 + k) % 3 == 0 ? 0xA65A28 : 0x6E3A1C;
				if (k >= 6) {
					base = mix(base, 0xC98A50, 0.5);
				}
				img.setRGB(x, y, opaque(shade(base, 0.9 + 0.2 * r.nextDouble())));
			}
		}
		return img;
	}

	// ================================================================== effets

	static int a(double alpha, int rgb) {
		int al = (int) Math.max(0, Math.min(255, Math.round(alpha * 255)));
		return al << 24 | (rgb & 0xFFFFFF);
	}

	/** Fuseau (lame de vent) : u le long (0 = queue, 1 = pointe), v en travers ; cœur blanc, bord cyan pâle. */
	static BufferedImage lens() {
		int w = 64, h = 32;
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				double u = (x + 0.5) / w, v = Math.abs((y + 0.5) / h - 0.5) * 2;
				double width = Math.pow(Math.sin(Math.PI * Math.pow(u, 0.62)), 0.8);
				if (width <= 0.01) {
					continue;
				}
				double k = v / width;
				if (k >= 1) {
					continue;
				}
				double alpha = Math.pow(1 - k * k, 1.4) * Math.min(1, u * 4);
				int col = mix(0xFFFFFF, 0x9BE8FF, Math.min(1, k * 1.2));
				img.setRGB(x, y, a(alpha, col));
			}
		}
		return img;
	}

	static BufferedImage streak() {
		int w = 32, h = 16;
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				double v = Math.abs((y + 0.5) / h - 0.5) * 2;
				double alpha = Math.exp(-v * v * 7) * Math.min(1, Math.min(x + 1, w - x) / 3.0);
				img.setRGB(x, y, a(alpha, mix(0xFFFFFF, 0xC8F2FF, v)));
			}
		}
		return img;
	}

	static BufferedImage ring() {
		int w = 64, h = 16;
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		Random r = new Random(5);
		double[] noise = new double[w];
		for (int x = 0; x < w; x++) {
			noise[x] = 0.75 + 0.25 * r.nextDouble();
		}
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				double v = (y + 0.5) / h;
				double alpha = Math.exp(-Math.pow((v - 0.7) / 0.18, 2)) * noise[x] + 0.25 * v * v;
				img.setRGB(x, y, a(Math.min(1, alpha), mix(0xDDF6FF, 0xFFFFFF, v)));
			}
		}
		return img;
	}

	/** Cadre carré lumineux (onde de choc du museau carré). */
	static BufferedImage square() {
		int s = 64;
		BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < s; y++) {
			for (int x = 0; x < s; x++) {
				double dx = Math.abs((x + 0.5) / s - 0.5) * 2, dy = Math.abs((y + 0.5) / s - 0.5) * 2;
				double d = Math.max(dx, dy);
				double alpha = Math.exp(-Math.pow((d - 0.86) / 0.07, 2));
				alpha += 0.12 * Math.max(0, d - 0.5) * 2 * (d < 0.95 ? 1 : 0);
				img.setRGB(x, y, a(Math.min(1, alpha), 0xFFFFFF));
			}
		}
		return img;
	}

	static BufferedImage slash() {
		int w = 64, h = 16;
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				double u = (x + 0.5) / w, v = Math.abs((y + 0.5) / h - 0.5) * 2;
				double width = Math.sin(Math.PI * u);
				double k = width <= 0.01 ? 2 : v / width;
				double alpha = k >= 1 ? 0 : Math.pow(1 - k, 1.6);
				img.setRGB(x, y, a(alpha, 0xFFFFFF));
			}
		}
		return img;
	}

	static BufferedImage puff() {
		int s = 32;
		BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
		Random r = new Random(9);
		double[][] blobs = new double[7][3];
		for (double[] b : blobs) {
			b[0] = 0.3 + 0.4 * r.nextDouble();
			b[1] = 0.3 + 0.4 * r.nextDouble();
			b[2] = 0.16 + 0.12 * r.nextDouble();
		}
		for (int y = 0; y < s; y++) {
			for (int x = 0; x < s; x++) {
				double u = (x + 0.5) / s, v = (y + 0.5) / s;
				double alpha = 0;
				for (double[] b : blobs) {
					double d = Math.hypot(u - b[0], v - b[1]) / b[2];
					alpha = Math.max(alpha, Math.max(0, 1 - d * d));
				}
				double edge = Math.max(0, 1 - Math.hypot(u - 0.5, v - 0.5) * 2);
				alpha = Math.min(1, alpha * edge * 1.6);
				int col = mix(0xFFFFFF, 0xE6E0D6, 1 - v);
				img.setRGB(x, y, a(alpha, col));
			}
		}
		return img;
	}

	// ================================================================== icônes (32 x 32)

	static Graphics2D g2(BufferedImage img) {
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		return g;
	}

	static BufferedImage icon(int i) {
		BufferedImage img = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = g2(img);
		Color cyan = new Color(0x7FDFFF), white = new Color(0xF8FEFF), dark = new Color(0x13202B);
		Color cream = new Color(CREAM), patch = new Color(PATCH), hoof = new Color(HOOF);
		switch (i) {
			case 0 -> {
				// Rankyaku « Sen » : fuseau de vent rectiligne et pointes, un sabot qui frappe
				g.rotate(Math.toRadians(-32), 16, 16);
				for (int k = 0; k < 3; k++) {
					g.setColor(new Color(127, 223, 255, 90 - 25 * k));
					g.setStroke(new BasicStroke(1.4F));
					g.drawLine(2, 12 + 4 * k, 14, 12 + 4 * k);
				}
				Path2D lensP = new Path2D.Double();
				lensP.moveTo(4, 16);
				lensP.quadTo(18, 9, 30, 16);
				lensP.quadTo(18, 23, 4, 16);
				g.setColor(new Color(20, 40, 55, 200));
				g.setStroke(new BasicStroke(2.2F));
				g.draw(lensP);
				g.setColor(cyan);
				g.fill(lensP);
				Path2D core = new Path2D.Double();
				core.moveTo(9, 16);
				core.quadTo(20, 13, 29, 16);
				core.quadTo(20, 19, 9, 16);
				g.setColor(white);
				g.fill(core);
				g.setTransform(new java.awt.geom.AffineTransform());
				g.setColor(hoof);
				g.fillRect(3, 24, 6, 5);
				g.setColor(new Color(HOOF_L));
				g.fillRect(3, 24, 6, 1);
			}
			case 1 -> {
				// Kirimanjaro : tête de girafe au museau carré qui fonce, ondes carrées
				for (int k = 0; k < 3; k++) {
					int s = 8 + k * 6;
					g.setColor(new Color(255, 246, 226, 220 - 60 * k));
					g.setStroke(new BasicStroke(1.6F));
					g.drawRect(26 - s / 2 + 2 - k * 2, 16 - s / 2, s, s);
				}
				g.setColor(dark);
				g.fillRect(2, 11, 22, 11);
				g.setColor(cream);
				g.fillRect(3, 12, 20, 9);       // museau carré
				g.setColor(new Color(PATCH));
				g.fillRect(3, 12, 8, 9);        // crâne tacheté
				g.setColor(cream);
				g.fillRect(5, 13, 2, 2);
				g.fillRect(8, 17, 2, 2);
				g.setColor(new Color(0x0E0C0C));
				g.fillRect(9, 13, 2, 3);        // œil
				g.setColor(Color.WHITE);
				g.fillRect(10, 13, 1, 1);
				g.setColor(new Color(0x3A2418));
				g.fillRect(21, 14, 1, 2);       // narine
				g.setColor(new Color(CAP));
				g.fillRect(3, 8, 9, 4);         // casquette
				g.fillRect(11, 10, 4, 2);
				g.setColor(new Color(0x14100C));
				g.fillRect(4, 5, 2, 3);         // ossicône
			}
			case 2 -> {
				// Henchikirin : cou en fouet tacheté, arcs de vitesse
				for (int k = 0; k < 3; k++) {
					g.setColor(new Color(200, 242, 255, 150 - 40 * k));
					g.setStroke(new BasicStroke(1.3F));
					g.draw(new QuadCurve2D.Double(4 + 3 * k, 28, 4 + 3 * k, 6 - 2 * k, 24 - 2 * k, 6 + 3 * k));
				}
				GeneralPath neckP = new GeneralPath();
				neckP.moveTo(6, 30);
				neckP.quadTo(8, 4, 26, 10);
				g.setColor(dark);
				g.setStroke(new BasicStroke(6.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				g.draw(neckP);
				g.setColor(patch);
				g.setStroke(new BasicStroke(4.2F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				g.draw(neckP);
				g.setColor(cream);
				g.setStroke(new BasicStroke(0.9F));
				for (int k = 0; k < 6; k++) {
					double t = 0.12 + k * 0.14;
					double x = (1 - t) * (1 - t) * 6 + 2 * (1 - t) * t * 8 + t * t * 26;
					double y = (1 - t) * (1 - t) * 30 + 2 * (1 - t) * t * 4 + t * t * 10;
					g.draw(new Ellipse2D.Double(x - 1.2, y - 1.2, 2.4, 2.4));
				}
				g.setColor(dark);
				g.fillRect(23, 7, 8, 7);
				g.setColor(cream);
				g.fillRect(24, 8, 6, 5);        // tête carrée au bout
				g.setColor(new Color(CAP));
				g.fillRect(23, 5, 5, 3);
			}
			default -> {
				// Amane Dachi : cercle de Rankyaku autour d'une silhouette en équilibre sur une main
				g.setColor(new Color(20, 40, 55, 160));
				g.setStroke(new BasicStroke(4.0F));
				g.draw(new Ellipse2D.Double(2, 13, 28, 9));
				g.setColor(cyan);
				g.setStroke(new BasicStroke(2.6F));
				g.draw(new Ellipse2D.Double(2, 13, 28, 9));
				g.setColor(white);
				g.setStroke(new BasicStroke(1.0F));
				g.draw(new Ellipse2D.Double(2.5, 13.5, 27, 8));
				// silhouette tête en bas : main au sol, jambes en grand écart
				g.setColor(dark);
				g.setStroke(new BasicStroke(3.2F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				g.drawLine(16, 29, 16, 22);
				g.drawLine(16, 22, 16, 15);
				g.drawLine(16, 15, 9, 6);
				g.drawLine(16, 15, 23, 6);
				g.setColor(patch);
				g.setStroke(new BasicStroke(1.8F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				g.drawLine(16, 29, 16, 22);
				g.drawLine(16, 22, 16, 15);
				g.drawLine(16, 15, 9, 6);
				g.drawLine(16, 15, 23, 6);
				g.setColor(hoof);
				g.fillRect(14, 28, 4, 3);
				g.fillRect(7, 4, 4, 3);
				g.fillRect(21, 4, 4, 3);
				// cou à l'horizontale (contrepoids)
				g.setColor(dark);
				g.setStroke(new BasicStroke(2.6F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				g.drawLine(16, 23, 27, 25);
				g.setColor(cream);
				g.fillRect(26, 23, 4, 4);
			}
		}
		g.dispose();
		return img;
	}
}
