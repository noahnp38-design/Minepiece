import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;
import javax.imageio.ImageIO;

/**
 * Textures des effets du Magu Magu no Mi (assets/minepiece/textures/fx/magu/) : fumée noire (4 variantes), braise, halo,
 * onde de choc, distorsion thermique, éclaboussure (diffuse + émissif), marque de brûlure (diffuse + émissif),
 * indicateur d'impact au sol, fissures de la peau (2 niveaux, disposition de la peau 64 x 64 du joueur), blanc,
 * traînée de vitesse. Tout est en pixel art (paliers d'opacité nets), cohérent avec Minecraft.
 */
public final class FxTextures {
	static final int K0 = MakeMaguAssets.K0, K1 = MakeMaguAssets.K1, K2 = MakeMaguAssets.K2, K3 = MakeMaguAssets.K3;
	static final int R0 = MakeMaguAssets.R0, R1 = MakeMaguAssets.R1, R2 = MakeMaguAssets.R2, O = MakeMaguAssets.O, Y = MakeMaguAssets.Y,
			W = MakeMaguAssets.W;

	private FxTextures() {}

	static void make(String dir) throws Exception {
		Random r = new Random(0x5A0E);
		// ---- fumée noire : 4 bouffées 64 x 64
		BufferedImage smoke = new BufferedImage(256, 64, BufferedImage.TYPE_INT_ARGB);
		for (int i = 0; i < 4; i++) {
			double[][] lobes = new double[7][];
			for (int k = 0; k < lobes.length; k++) {
				double a = r.nextDouble() * 6.28, d = k == 0 ? 0 : 8 + r.nextDouble() * 12;
				lobes[k] = new double[] {32 + Math.cos(a) * d, 32 + Math.sin(a) * d * 0.85, 10 + r.nextDouble() * 9};
			}
			for (int y = 0; y < 64; y++) {
				for (int x = 0; x < 64; x++) {
					double f = 0;
					for (double[] l : lobes) {
						double dx = x - l[0], dy = y - l[1];
						f = Math.max(f, 1.0 - Math.sqrt(dx * dx + dy * dy) / l[2]);
					}
					if (f <= 0.0) continue;   // hors des lobes : rien (pas de bruit parasite autour de la bouffée)
					double n = Paint.noise2(77 + i, x * 0.22, y * 0.22) * 0.5 + Paint.noise2(91 + i, x * 0.6, y * 0.6) * 0.5;
					f = f * 1.25 + (n - 0.5) * 0.55 * Math.min(1.0, f * 2.5);
					if (f <= 0.08) continue;
					int a = f < 0.2 ? 45 : f < 0.34 ? 95 : f < 0.52 ? 150 : 200;
					// volume : haut-gauche plus clair, bas plus sombre
					double light = 0.5 + (32 - y) / 90.0 + (32 - x) / 160.0 + (n - 0.5) * 0.6;
					int c = light > 0.85 ? 0x6E6560 : light > 0.62 ? 0x524A46 : light > 0.4 ? 0x3A3331 : 0x262120;
					smoke.setRGB(i * 64 + x, y, a << 24 | c);
				}
			}
		}
		ImageIO.write(smoke, "png", new File(dir + "smoke.png"));

		// ---- braise 16 x 16
		BufferedImage ember = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 16; y++) {
			for (int x = 0; x < 16; x++) {
				double d = Math.hypot(x - 7.5, y - 7.5) / 7.5;
				if (d > 1) continue;
				int c = d < 0.22 ? W : d < 0.45 ? Y : d < 0.7 ? O : R2;
				int a = d < 0.45 ? 255 : d < 0.7 ? 220 : 120;
				ember.setRGB(x, y, a << 24 | c);
			}
		}
		ImageIO.write(ember, "png", new File(dir + "ember.png"));

		// ---- halo doux 64 x 64 (blanc, teinté par la couleur des sommets)
		BufferedImage glow = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 64; y++) {
			for (int x = 0; x < 64; x++) {
				double d = Math.hypot(x - 31.5, y - 31.5) / 31.5;
				if (d >= 1) continue;
				double a = Math.pow(1 - d, 2.2);
				glow.setRGB(x, y, (int) (a * 255) << 24 | 0xFFFFFF);
			}
		}
		ImageIO.write(glow, "png", new File(dir + "glow.png"));

		// ---- onde de choc : u autour de l'anneau, v de l'intérieur (0) vers l'extérieur (1)
		BufferedImage ring = new BufferedImage(128, 32, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 32; y++) {
			double v = y / 31.0;
			for (int x = 0; x < 128; x++) {
				double streak = Paint.noise2(301, x * 0.18, 0.3) * 0.6 + Paint.noise2(302, x * 0.7, y * 0.2) * 0.4;
				double a = v < 0.22 ? 0 : v < 0.34 ? (v - 0.22) / 0.12 : Math.pow(1 - (v - 0.34) / 0.66, 1.6);
				a *= 0.55 + 0.6 * streak;
				if (a < 0.06) continue;
				int c = v < 0.4 ? W : v < 0.52 ? Y : v < 0.7 ? O : R2;
				int al = a > 0.75 ? 255 : a > 0.5 ? 200 : a > 0.28 ? 140 : 80;
				ring.setRGB(x, y, al << 24 | c);
			}
		}
		ImageIO.write(ring, "png", new File(dir + "ring.png"));

		// ---- distorsion thermique : ondulations très légères
		BufferedImage heat = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 64; y++) {
			for (int x = 0; x < 64; x++) {
				double d = Math.hypot(x - 31.5, y - 31.5) / 31.5;
				if (d >= 1) continue;
				double wave = Math.sin(y * 0.55 + Math.sin(x * 0.2) * 2.2);
				double a = (1 - d) * (wave > 0.55 ? 0.32 : wave > 0.1 ? 0.14 : 0.0);
				if (a <= 0.01) continue;
				heat.setRGB(x, y, (int) (a * 255) << 24 | 0xFFE6C8);
			}
		}
		ImageIO.write(heat, "png", new File(dir + "heat.png"));

		// ---- éclaboussure au sol (diffuse + émissif)
		BufferedImage splat = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB), splatG = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
		double[][] drops = new double[9][];
		for (int k = 0; k < drops.length; k++) {
			double a = r.nextDouble() * 6.28, d = k < 3 ? r.nextDouble() * 4 : 8 + r.nextDouble() * 6;
			drops[k] = new double[] {16 + Math.cos(a) * d, 16 + Math.sin(a) * d, k < 3 ? 7 + r.nextDouble() * 2 : 1.2 + r.nextDouble() * 1.6};
		}
		for (int y = 0; y < 32; y++) {
			for (int x = 0; x < 32; x++) {
				double f = 0;
				for (double[] dd : drops) {
					f = Math.max(f, 1 - Math.hypot(x - dd[0], y - dd[1]) / dd[2]);
				}
				f += (Paint.noise2(55, x * 0.5, y * 0.5) - 0.5) * 0.4;
				if (f <= 0.05) continue;
				splat.setRGB(x, y, 0xFF000000 | (f > 0.5 ? R1 : f > 0.25 ? R0 : K1));
				splatG.setRGB(x, y, 0xFF000000 | (f > 0.6 ? Y : f > 0.4 ? O : f > 0.22 ? R2 : R0));
			}
		}
		ImageIO.write(splat, "png", new File(dir + "splat.png"));
		ImageIO.write(splatG, "png", new File(dir + "splat_glow.png"));

		// ---- marque de brûlure (sol / mur) : centre carbonisé, bord irrégulier, braises
		BufferedImage burn = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB), burnG = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 64; y++) {
			for (int x = 0; x < 64; x++) {
				double a = Math.atan2(y - 31.5, x - 31.5);
				double edge = 24 + 5 * Math.sin(a * 5 + 1) + 3 * Math.sin(a * 11) + (Paint.noise2(12, x * 0.3, y * 0.3) - 0.5) * 8;
				double d = Math.hypot(x - 31.5, y - 31.5);
				if (d > edge) continue;
				double k = d / edge;
				int al = k < 0.6 ? 235 : k < 0.85 ? 170 : 90;
				int c = k < 0.35 ? K0 : k < 0.7 ? K1 : K2;
				burn.setRGB(x, y, al << 24 | c);
				double n = Paint.noise2(44, x * 0.45, y * 0.45);
				if (n > 0.72 && k < 0.8) {
					burnG.setRGB(x, y, 0xFF000000 | (n > 0.82 ? O : R2));
				} else if (k > 0.82 && k < 0.95 && n > 0.45) {
					burnG.setRGB(x, y, 0xFF000000 | R0);
				}
			}
		}
		ImageIO.write(burn, "png", new File(dir + "burn.png"));
		ImageIO.write(burnG, "png", new File(dir + "burn_glow.png"));

		// ---- indicateur d'impact au sol (Ryusei Kazan) : cercle brûlant, anneau intérieur en tirets, fissures en étoile
		BufferedImage ind = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 64; y++) {
			for (int x = 0; x < 64; x++) {
				double d = Math.hypot(x - 31.5, y - 31.5), a = Math.atan2(y - 31.5, x - 31.5);
				int c = -1, al = 0;
				if (d > 28.5 && d < 31.5) {
					c = d > 30 ? R2 : O;
					al = 255;
				} else if (d > 19 && d < 21.2 && Math.sin(a * 10) > -0.1) {
					c = Y;
					al = 230;
				} else if (d < 27 && Math.abs(Math.sin(a * 3 + d * 0.06)) < 0.07 + 0.03 * (1 - d / 27)) {
					c = R2;
					al = 200;
				} else if (d < 28.5) {
					c = R0;
					al = d < 4 ? 160 : 55;
				}
				if (c >= 0) ind.setRGB(x, y, al << 24 | c);
			}
		}
		ImageIO.write(ind, "png", new File(dir + "indicator.png"));

		// ---- fissures de la peau (disposition 64 x 64 du joueur : bras droit 40,16 ; bras gauche 32,48 ; mains comprises)
		BufferedImage ca = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB), cb = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
		int[][] areas = {{40, 20, 16, 12}, {32, 52, 16, 12}};   // côtés des bras (x, y, largeur, hauteur) ; le bas = la main
		for (int[] ar : areas) {
			for (int k = 0; k < 7; k++) {
				crack(ca, r, ar[0] + 1 + r.nextInt(ar[2] - 2), ar[1] + ar[3] - 1, -Math.PI / 2 + (r.nextDouble() - 0.5) * 0.8, ar[3] * (0.6 + r.nextDouble() * 0.5), ar,
						true);
			}
			for (int k = 0; k < 14; k++) {
				crack(cb, r, ar[0] + r.nextInt(ar[2]), ar[1] + r.nextInt(ar[3]), r.nextDouble() * 6.28, 3 + r.nextDouble() * 5, ar, false);
			}
		}
		// bout de la main (face du dessous du bras) et dessus de l'épaule
		int[][] caps = {{48, 16, 4, 4}, {44, 16, 4, 4}, {40, 48, 4, 4}, {36, 48, 4, 4}};
		for (int[] c4 : caps) {
			crack(ca, r, c4[0], c4[1] + 1 + r.nextInt(2), 0.2, 4, c4, true);
			crack(cb, r, c4[0] + 1, c4[1], 1.4, 3, c4, false);
		}
		ImageIO.write(ca, "png", new File(dir + "skin_cracks_a.png"));
		ImageIO.write(cb, "png", new File(dir + "skin_cracks_b.png"));

		// ---- blanc (géométrie colorée par les sommets) et traînée de vitesse
		BufferedImage white = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) white.setRGB(x, y, 0xFFFFFFFF);
		ImageIO.write(white, "png", new File(dir + "white.png"));
		BufferedImage streak = new BufferedImage(32, 8, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 8; y++) {
			for (int x = 0; x < 32; x++) {
				double along = Math.sin(Math.PI * x / 31.0), across = 1 - Math.abs(y - 3.5) / 4.0;
				double a = along * across;
				if (a > 0.08) streak.setRGB(x, y, (int) (Math.min(1, a * 1.3) * 255) << 24 | 0xFFFFFF);
			}
		}
		ImageIO.write(streak, "png", new File(dir + "streak.png"));
		lava(dir);
	}

	/**
	 * Lave en fusion (géométrie dessinée à la volée : corps Logia, coulées, gouttes) :
	 *  - lava_flow : rouge vif, traînées orange et jaunes étirées dans le sens de l'écoulement, taches de croûte noire ;
	 *    32 x 128, deux moitiés identiques (période 64 en v) : on fait défiler v de 0 à 0,5 sans couture ;
	 *  - lava_hot : seulement les filets les plus chauds (jaune, blanc), pour une passe additive qui défile plus vite ;
	 *  - lava_patch : flaque de lave posée sur la peau (contour irrégulier, coulures vers le bas), 64 x 64.
	 */
	static void lava(String dir) throws Exception {
		BufferedImage flow = new BufferedImage(32, 128, BufferedImage.TYPE_INT_ARGB);
		BufferedImage hot = new BufferedImage(32, 128, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 64; y++) {
			for (int x = 0; x < 32; x++) {
				double m = pnoise(401, x * 0.25, y * 0.125, 8, 8) * 0.62 + pnoise(402, x * 0.5, y * 0.375, 16, 24) * 0.38;
				double spot = pnoise(403, x * 0.28125, y * 0.25, 9, 16);
				int c;
				if (spot > 0.7) {
					c = spot > 0.78 ? K0 : 0x2A0C08;            // croûte noire qui dérive
				} else if (spot > 0.66) {
					c = 0x6A1008;                               // bord de la croûte, rouge sombre
				} else if (m < 0.36) {
					c = 0xA8180A;
				} else if (m < 0.5) {
					c = R2;
				} else if (m < 0.62) {
					c = 0xF04010;
				} else if (m < 0.74) {
					c = O;
				} else {
					c = Y;
				}
				flow.setRGB(x, y, 0xFF000000 | c);
				flow.setRGB(x, y + 64, 0xFF000000 | c);
				double h = pnoise(404, x * 0.375, y * 0.125, 12, 8) * 0.7 + pnoise(405, x * 0.75, y * 0.5, 24, 32) * 0.3;
				int hc = spot > 0.64 ? 0 : h > 0.7 ? W : h > 0.6 ? Y : h > 0.52 ? 0x8A4A08 : 0;
				hot.setRGB(x, y, 0xFF000000 | hc);
				hot.setRGB(x, y + 64, 0xFF000000 | hc);
			}
		}
		ImageIO.write(flow, "png", new File(dir + "lava_flow.png"));
		ImageIO.write(MakeMaguAssets.toAlpha(hot), "png", new File(dir + "lava_hot.png"));   // rendu « eyes » : fond transparent
		// flaque sur la peau : disque bosselé, trois coulures vers le bas, bord sombre qui refroidit
		BufferedImage patch = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
		Random r = new Random(0x1A7A);
		double[] dripX = {20 + r.nextInt(6), 31 + r.nextInt(4), 41 + r.nextInt(6)};
		double[] dripL = {14 + r.nextInt(6), 22 + r.nextInt(6), 10 + r.nextInt(6)};
		for (int y = 0; y < 64; y++) {
			for (int x = 0; x < 64; x++) {
				double dx = x - 31.5, dy = y - 26.0;
				double a = Math.atan2(dy, dx);
				double rad = 17 + 2.2 * Math.sin(a * 5 + 0.6) + 1.4 * Math.sin(a * 9 + 2.0) + (Paint.noise2(406, x * 0.3, y * 0.3) - 0.5) * 3;
				double d = Math.hypot(dx, dy);
				double inside = rad - d;
				// coulures : bandes verticales sous le disque, plus fines vers le bout, goutte au bout
				for (int i = 0; i < 3; i++) {
					double t = (y - 30) / dripL[i];
					if (t > 0 && t < 1.15) {
						double w = t < 1 ? 3.2 - 1.6 * t : 2.4;
						double cx = dripX[i] + Math.sin(t * 3 + i) * 0.8;
						double yEnd = 30 + dripL[i];
						double blob = 2.6 - Math.hypot(x - cx, y - yEnd);
						inside = Math.max(inside, Math.max(w - Math.abs(x - cx), blob) * 1.9);   // coulure fine mais brûlante au cœur
					}
				}
				if (inside <= 0) continue;
				double m = Paint.noise2(407, x * 0.18, y * 0.1) * 0.65 + Paint.noise2(408, x * 0.45, y * 0.3) * 0.35;
				int c = inside < 1.2 ? 0x4A0E08 : inside < 2.4 ? 0xA8180A : m < 0.4 ? R2 : m < 0.58 ? 0xF04010 : m < 0.72 ? O : Y;
				if (Paint.noise2(409, x * 0.35, y * 0.35) > 0.74 && inside > 2.4) c = 0x2A0C08;
				patch.setRGB(x, y, 0xFF000000 | c);
			}
		}
		ImageIO.write(patch, "png", new File(dir + "lava_patch.png"));
	}

	/** Bruit de valeur périodique (période px, py en cases) : textures qui se répètent sans couture. */
	static double pnoise(int seed, double x, double y, int px, int py) {
		int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
		double fx = Paint.smooth(x - x0), fy = Paint.smooth(y - y0);
		double r = 0;
		for (int dy = 0; dy < 2; dy++) {
			for (int dx = 0; dx < 2; dx++) {
				double w = (dx == 0 ? 1 - fx : fx) * (dy == 0 ? 1 - fy : fy);
				r += w * Paint.hash(seed, Math.floorMod(x0 + dx, px), Math.floorMod(y0 + dy, py), 0);
			}
		}
		return r;
	}

	/** Fissure de peau : cœur jaune presque blanc, bords orange. */
	static void crack(BufferedImage img, Random r, double x, double y, double ang, double len, int[] area, boolean main) {
		for (int i = 0; i < len; i++) {
			int ix = (int) Math.round(x), iy = (int) Math.round(y);
			if (ix < area[0] || iy < area[1] || ix >= area[0] + area[2] || iy >= area[1] + area[3]) return;
			img.setRGB(ix, iy, 0xFF000000 | (main ? (i < len * 0.5 ? W : Y) : O));
			if (main && r.nextDouble() < 0.5) {
				int nx = ix + (r.nextBoolean() ? 1 : -1);
				if (nx >= area[0] && nx < area[0] + area[2] && (img.getRGB(nx, iy) >>> 24) == 0) img.setRGB(nx, iy, 0xFF000000 | R2);
			}
			ang += (r.nextDouble() - 0.5) * 0.9;
			x += Math.cos(ang);
			y += Math.sin(ang);
			if (main && r.nextDouble() < 0.12) {
				crack(img, r, x, y, ang + (r.nextBoolean() ? 1.1 : -1.1), len * 0.4, area, false);
			}
		}
	}
}
