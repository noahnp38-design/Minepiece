import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;

/**
 * Texture des attributs de lapin des Minks (race jouable) : textures/entity/mink/rabbit.png, 256 x 256.
 *
 *   java tools/MakeMink.java        (depuis la racine du projet)
 *
 * Le modèle (client/mink/MinkModels) déclare 64 x 64 « unités » : 4 x 4 pixels par unité ici.
 * Mêmes conventions que tools/MakeFishman.java : chaque cube est peint par un « shader » qui reçoit le point 3D de chaque
 * pixel (coordonnées locales de la partie), donc ombrages et fourrure continuent d'une face à l'autre.
 * Disposition des faces (UV u, v ; w, h, d) identique à ModelPart.Cube :
 *   dessus (u+d, v) w x d ; dessous (u+d+w, v) w x d ; côté -x (u, v+d) d x h ; devant (u+d, v+d) w x h ;
 *   côté +x (u+d+w, v+d) d x h ; dos (u+2d+w, v+d) w x h.
 * IMPORTANT : tailles et UV identiques à MinkModels.
 */
public class MakeMink {
	static final int S = 4;
	static final int SIZE = 64 * S;
	static final String OUT = "src/client/resources/assets/minepiece/textures/entity/mink/";
	static final String PREVIEW = "tools/mink/";

	static int[] px = new int[SIZE * SIZE];

	// ------------------------------------------------------------------ palette (lapin blanc, intérieur des oreilles rose)
	static final int FUR = 0xF6F2EE;
	static final int FUR_SH = 0xD8CFC9;
	static final int FUR_DK = 0xB9ADA8;
	static final int PINK = 0xF4A9B8;
	static final int PINK_DK = 0xD9788F;
	static final int PINK_TAIL = 0xF1D3D8;   // reflet rosé sous la queue

	public static void main(String[] args) throws Exception {
		new File(OUT).mkdirs();
		new File(PREVIEW).mkdirs();

		// ---- oreilles (partagées par les deux oreilles) : base, milieu, pointe — de plus en plus fines
		box(0, 0, -1.25, -4, -0.5, 2.5, 4, 1, (x, y, z, f, c, r) -> ear(x, y, z, f, 1.25, 0));
		box(8, 0, -1.0, -3.5, -0.5, 2.0, 3.5, 1, (x, y, z, f, c, r) -> ear(x, y, z, f, 1.0, 1));
		box(16, 0, -0.625, -1.5, -0.5, 1.25, 1.5, 1, (x, y, z, f, c, r) -> ear(x, y, z, f, 0.625, 2));

		// ---- queue en pompon : noyau + 3 « croix » qui arrondissent la boule (coordonnées locales, centre en (0, 0, 1.75))
		box(0, 8, -1.75, -1.75, 0.0, 3.5, 3.5, 3.5, MakeMink::tail);
		box(16, 8, -2.25, -1.25, 0.5, 4.5, 2.5, 2.5, MakeMink::tail);
		box(32, 8, -1.25, -2.25, 0.5, 2.5, 4.5, 2.5, MakeMink::tail);
		box(0, 16, -1.25, -1.25, -0.375, 2.5, 2.5, 4.25, MakeMink::tail);

		BufferedImage img = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
		img.setRGB(0, 0, SIZE, SIZE, px, 0, SIZE);
		ImageIO.write(img, "png", new File(OUT + "rabbit.png"));
		preview(img);
		System.out.println("ok : " + OUT + "rabbit.png");
	}

	// ------------------------------------------------------------------ oreilles

	/**
	 * Oreille : fourrure blanche, face avant creusée d'un intérieur rose (bord blanc, ligne plus foncée au centre),
	 * dos et côtés légèrement ombrés. seg : 0 base, 1 milieu, 2 pointe ; hw : demi-largeur du segment.
	 */
	static int ear(double x, double y, double z, char f, double hw, int seg) {
		int col = FUR;
		if (f == 'S') {
			col = mix(FUR, FUR_SH, 0.35);
		} else if (f == 'W' || f == 'E') {
			col = mix(FUR, FUR_SH, 0.55);
		} else if (f == 'D') {
			col = FUR_SH;
		}
		if (f == 'N') {
			double border = seg == 2 ? 0.3 : 0.5;
			boolean inner = Math.abs(x) < hw - border && (seg != 0 || y < -0.5) && (seg != 2 || y > -1.2);
			if (inner) {
				col = Math.abs(x) < 0.25 ? mix(PINK, PINK_DK, 0.6) : PINK;   // creux plus foncé au centre
				// le rose s'éclaircit vers le haut de l'oreille
				if (seg == 2 || seg == 1 && y < -2.5) {
					col = mix(col, FUR, 0.25);
				}
			}
		}
		// pointe arrondie : coins supérieurs du dernier segment légèrement ombrés
		if (seg == 2 && y < -1.0 && Math.abs(x) > hw - 0.3) {
			col = mix(col, FUR_SH, 0.6);
		}
		return opaque(grain(col, x, y, z));
	}

	// ------------------------------------------------------------------ queue

	/** Pompon : plus sombre loin du centre (effet de boule), dessous rosé, mèches claires. */
	static int tail(double x, double y, double z, char f, int c, int r) {
		double dx = x, dy = y, dz = z - 1.75;
		double d = Math.sqrt(dx * dx + dy * dy + dz * dz) / 2.6;
		int col = mix(FUR, FUR_SH, smooth(0.65, 1.15, d));
		if (y > 0.6) {
			col = mix(col, PINK_TAIL, 0.45 * smooth(0.6, 2.0, y));
		}
		if (y < -0.8) {
			col = mix(col, 0xFFFFFF, 0.5);   // dessus éclairé
		}
		double n = hash(x, y, z);
		if (n > 0.86) {
			col = mix(col, 0xFFFFFF, 0.6);   // mèches
		} else if (n < 0.1) {
			col = mix(col, FUR_DK, 0.35);
		}
		return opaque(col);
	}

	// ------------------------------------------------------------------ peinture des cubes

	interface Shader {
		int color(double x, double y, double z, char face, int c, int r);
	}

	interface Map3 {
		double[] at(int c, int r);
	}

	static void box(int u, int v, double x0, double y0, double z0, double w, double h, double d, Shader sh) {
		int W = (int) Math.round(w * S), H = (int) Math.round(h * S), D = (int) Math.round(d * S);
		int U = u * S, V = v * S;
		face(U + D, V, W, D, sh, 'U', (c, r) -> new double[] {x0 + (c + .5) / S, y0, z0 + d - (r + .5) / S});
		face(U + D + W, V, W, D, sh, 'D', (c, r) -> new double[] {x0 + (c + .5) / S, y0 + h, z0 + d - (r + .5) / S});
		face(U, V + D, D, H, sh, 'W', (c, r) -> new double[] {x0, y0 + (r + .5) / S, z0 + d - (c + .5) / S});
		face(U + D, V + D, W, H, sh, 'N', (c, r) -> new double[] {x0 + (c + .5) / S, y0 + (r + .5) / S, z0});
		face(U + D + W, V + D, D, H, sh, 'E', (c, r) -> new double[] {x0 + w, y0 + (r + .5) / S, z0 + (c + .5) / S});
		face(U + 2 * D + W, V + D, W, H, sh, 'S', (c, r) -> new double[] {x0 + w - (c + .5) / S, y0 + (r + .5) / S, z0 + d});
	}

	static void face(int fx, int fy, int fw, int fh, Shader sh, char f, Map3 m) {
		for (int r = 0; r < fh; r++) {
			for (int c = 0; c < fw; c++) {
				double[] p = m.at(c, r);
				int X = fx + c, Y = fy + r;
				if (X >= 0 && Y >= 0 && X < SIZE && Y < SIZE) {
					px[Y * SIZE + X] = sh.color(p[0], p[1], p[2], f, c, r);
				}
			}
		}
	}

	// ------------------------------------------------------------------ outils couleur

	static int opaque(int rgb) {
		return 0xFF000000 | (rgb & 0xFFFFFF);
	}

	static int mix(int a, int b, double k) {
		k = Math.max(0, Math.min(1, k));
		int r = (int) Math.round(((a >> 16) & 255) * (1 - k) + ((b >> 16) & 255) * k);
		int g = (int) Math.round(((a >> 8) & 255) * (1 - k) + ((b >> 8) & 255) * k);
		int bl = (int) Math.round((a & 255) * (1 - k) + (b & 255) * k);
		return (r << 16) | (g << 8) | bl;
	}

	static double smooth(double a, double b, double x) {
		double t = Math.max(0, Math.min(1, (x - a) / (b - a)));
		return t * t * (3 - 2 * t);
	}

	static double hash(double x, double y, double z) {
		long a = (long) Math.floor(x * S + 1000), b = (long) Math.floor(y * S + 1000), c = (long) Math.floor(z * S + 1000);
		long h = a * 73856093L ^ b * 19349663L ^ c * 83492791L;
		h ^= h >>> 13;
		h *= 0x5bd1e995L;
		h ^= h >>> 15;
		return (h & 0xFFFF) / 65535.0;
	}

	/** Fourrure : fines variations de luminosité. */
	static int grain(int c, double x, double y, double z) {
		double n = hash(x, y, z);
		int r = (int) Math.min(255, ((c >> 16) & 255) * (0.96 + 0.05 * n));
		int g = (int) Math.min(255, ((c >> 8) & 255) * (0.96 + 0.05 * n));
		int b = (int) Math.min(255, (c & 255) * (0.96 + 0.05 * n));
		return (r << 16) | (g << 8) | b;
	}

	// ------------------------------------------------------------------ aperçu (faces avant des oreilles, queue)

	static void preview(BufferedImage t) throws Exception {
		int k = 8;
		BufferedImage out = new BufferedImage(40 * k, 40 * k, BufferedImage.TYPE_INT_ARGB);
		java.awt.Graphics2D g = out.createGraphics();
		g.setColor(new java.awt.Color(0x2B, 0x30, 0x38));
		g.fillRect(0, 0, out.getWidth(), out.getHeight());
		g.dispose();
		// oreille vue de face : pointe, milieu, base empilés
		blit(out, t, 16 * S + 4, 0 * S + 4, 5, 6, 3 * k + (10 - 5) * k / 2, 1 * k, k);
		blit(out, t, 8 * S + 4, 0 * S + 4, 8, 14, 3 * k + (10 - 8) * k / 2, 7 * k, k);
		blit(out, t, 0 * S + 4, 0 * S + 4, 10, 16, 3 * k, 21 * k, k);
		// queue : face arrière du noyau + croix
		blit(out, t, (0 + 7) * S + 14 * 0 + 14, 8 * S + 14, 14, 14, 18 * k, 4 * k, k);
		blit(out, t, 16 * S + 10 + 18 + 10, 8 * S + 10, 18, 10, 17 * k, 6 * k, k);
		ImageIO.write(out, "png", new File(PREVIEW + "rabbit_preview.png"));
	}

	static void blit(BufferedImage dst, BufferedImage src, int sx, int sy, int w, int h, int dx, int dy, int k) {
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int c = src.getRGB(sx + x, sy + y);
				if ((c >>> 24) < 128) {
					continue;
				}
				for (int j = 0; j < k; j++) {
					for (int i = 0; i < k; i++) {
						int X = dx + x * k + i, Y = dy + y * k + j;
						if (X < dst.getWidth() && Y < dst.getHeight()) {
							dst.setRGB(X, Y, c);
						}
					}
				}
			}
		}
	}
}
