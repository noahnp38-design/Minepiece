import java.awt.image.BufferedImage;
import java.util.*;

/**
 * Peinture pixel art des faces des modèles de magma (MakeMaguAssets) : diffuse (croûte sombre, éclairée par le monde) et
 * images émissives animées (seules les parties incandescentes ; le reste noir, rendu transparent à l'écriture : MakeMaguAssets.toAlpha).
 *  - ROCK / CRUST : roche volcanique noire et brune, bords plus sombres, fissures (rouge très sombre dans la diffuse) ; dans
 *    l'émissif, les fissures brûlent et une impulsion de chaleur les parcourt (le magma circule sous la croûte) ;
 *  - MAGMA / HOT : matière en fusion, plaques de croûte qui dérivent dessus (bruit 3D parcouru en boucle) ;
 *  - DRIP : coulure, chaude en haut, rouge sombre au bout, une goutte lumineuse descend ;
 *  - SEAM / THROAT / EYE / BUBBLE : interstices brûlants, gorge, yeux, bulles ;
 *  - TOOTH_DOWN / TOOTH_UP : crocs de roche à la pointe incandescente.
 */
public final class Paint {
	static final int F = MakeMaguAssets.FRAMES;
	static final int K0 = MakeMaguAssets.K0, K1 = MakeMaguAssets.K1, K2 = MakeMaguAssets.K2, K3 = MakeMaguAssets.K3, K4 = MakeMaguAssets.K4;
	static final int R0 = MakeMaguAssets.R0, R1 = MakeMaguAssets.R1, R2 = MakeMaguAssets.R2, O = MakeMaguAssets.O, Y = MakeMaguAssets.Y,
			W = MakeMaguAssets.W;

	/** Débris de roche (volcanic_fragment) : vraie pierre volcanique ; tout le reste est de la lave en fusion. */
	static boolean solidRock;

	private Paint() {}

	static void face(BufferedImage dif, BufferedImage[] glow, int u, int v, int w, int h, MakeMaguAssets.Role role, int face, int seed) {
		if (w <= 0 || h <= 0) {
			return;
		}
		Random r = new Random(seed * 31L + 7);
		switch (role) {
			// croûte : roche sombre, seuls les joints entre plaques et les fissures brûlent (la lave à nu est MAGMA / HOT)
			case ROCK, CRUST -> rock(dif, glow, u, v, w, h, role == MakeMaguAssets.Role.CRUST, face, r, seed);
			case MAGMA -> lava(dif, glow, u, v, w, h, 0.12, 0.76, seed);
			case HOT -> lava(dif, glow, u, v, w, h, 0.22, 0.84, seed);
			case DRIP -> drip(dif, glow, u, v, w, h, face, seed);
			case SEAM -> seam(dif, glow, u, v, w, h, seed, 1.0);
			case THROAT -> seam(dif, glow, u, v, w, h, seed, 0.62);
			case BUBBLE -> seam(dif, glow, u, v, w, h, seed, 0.9);
			case EYE -> eye(dif, glow, u, v, w, h, seed);
			case TOOTH_DOWN -> tooth(dif, glow, u, v, w, h, face, true, r);
			case TOOTH_UP -> tooth(dif, glow, u, v, w, h, face, false, r);
		}
	}

	// ------------------------------------------------------------------ roche et fissures

	static void rock(BufferedImage dif, BufferedImage[] glow, int u, int v, int w, int h, boolean crust, int face, Random r, int seed) {
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				double n = noise2(seed, (u + x) * 0.45, (v + y) * 0.45) * 0.6 + noise2(seed + 9, (u + x) * 1.3, (v + y) * 1.3) * 0.4;
				int c = n < 0.28 ? K0 : n < 0.52 ? K1 : n < 0.74 ? K2 : n < 0.9 ? K3 : K4;
				if (face == 4 && n > 0.62) {
					c = lerp(c, K4, 0.5);   // dessus un peu plus clair (la lumière vient d'en haut)
				}
				if (face == 5) {
					c = lerp(c, K0, 0.35);
				}
				boolean edge = x == 0 || y == 0 || x == w - 1 || y == h - 1;
				if (edge && w > 2 && h > 2) {
					c = lerp(c, K0, 0.55);
				}
				// veines rouge sombre (roche encore chaude dessous) : la croûte est noire ET rouge sombre, pas grise
				double red = noise2(seed + 17, (u + x) * 0.22, (v + y) * 0.35);
				if (red > 0.66) {
					c = lerp(c, R0, Math.min(0.55, (red - 0.66) * 2.2));
				}
				if (r.nextDouble() < 0.04) {
					c = K0;   // pores
				}
				set(dif, u + x, v + y, c);
				for (BufferedImage g : glow) {
					set(g, u + x, v + y, 0);   // croûte froide : aucune lueur (fond transparent dans la bande émissive)
				}
			}
		}
		// croûte : plaques (cellules) séparées par des joints où le magma affleure ; le joint brille, ses bords rougissent.
		// C'est ce qui fait lire la croûte comme du magma refroidi en surface, et pas comme de la pierre.
		if (w >= 3 && h >= 3) {
			double cell = crust ? 12.0 : 16.0;   // grandes plaques : la croûte reste majoritairement sombre
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					double px = (u + x) / cell, py = (v + y) / cell;
					int gx = (int) Math.floor(px), gy = (int) Math.floor(py);
					double d1 = 9, d2 = 9;
					int id = 0;
					for (int oy = -1; oy <= 1; oy++) {
						for (int ox = -1; ox <= 1; ox++) {
							int cx = gx + ox, cy = gy + oy;
							double fx = cx + 0.15 + 0.7 * hash(seed, cx, cy, 1), fy = cy + 0.15 + 0.7 * hash(seed, cx, cy, 2);
							double d = Math.hypot(px - fx, py - fy);
							if (d < d1) {
								d2 = d1;
								d1 = d;
								id = cx * 7919 + cy;
							} else if (d < d2) {
								d2 = d;
							}
						}
					}
					double edge = (d2 - d1) * cell;   // distance au joint, en pixels
					double heat = (0.55 + 0.35 * hash(seed, id, 0, 3)) * (crust ? 1.0 : 0.85);
					boolean live = hash(seed, id, 0, 5) > 0.3;   // tous les joints ne brûlent pas
					if (!live) {
						continue;
					}
					if (edge < 0.55) {
						set(dif, u + x, v + y, R1);
						for (int f = 0; f < F; f++) {
							double pulse = 0.72 + 0.28 * Math.sin(2 * Math.PI * f / F + hash(seed, id, 1, 4) * 6.28 + (u + x + v + y) * 0.35);
							set(glow[f], u + x, v + y, ramp(heat * pulse + 0.12));
						}
					} else if (edge < 1.25) {
						set(dif, u + x, v + y, lerp(get(dif, u + x, v + y), R0, 0.3));
						for (int f = 0; f < F; f++) {
							double pulse = 0.7 + 0.3 * Math.sin(2 * Math.PI * f / F + hash(seed, id, 1, 4) * 6.28);
							set(glow[f], u + x, v + y, scale(R0, 0.25 * pulse * heat + 0.08));
						}
					}
				}
			}
		}
		// fissures
		int area = w * h;
		int n = crust ? Math.max(1, area / 90) : Math.max(area >= 40 ? 1 : 0, area / 140);
		if (w < 2 || h < 2) {
			n = 0;
		}
		Map<Long, double[]> crack = new HashMap<>();
		if (!solidRock && n == 0 && area >= 30) {
			n = 1;   // petites plaques des modèles : au moins une fissure, sinon elles lisent comme de la pierre froide
		}
		for (int i = 0; i < n; i++) {
			double heat = 0.55 + 0.45 * r.nextDouble();
			double ph = r.nextDouble() * 6.28;
			walk(crack, r, w, h, r.nextInt(w), r.nextInt(h), r.nextDouble() * 6.28, (w + h) * (crust ? 0.6 : 0.5), heat, ph, 0.0, 2);
		}
		for (Map.Entry<Long, double[]> e : crack.entrySet()) {
			int x = (int) (e.getKey() >> 32), y = (int) (long) e.getKey().intValue();
			double[] d = e.getValue();
			set(dif, u + x, v + y, d[0] > 0.8 ? R1 : R0);
			// bords de la fissure assombris (la fissure est creusée)
			for (int[] o : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
				int nx = x + o[0], ny = y + o[1];
				if (nx >= 0 && ny >= 0 && nx < w && ny < h && !crack.containsKey(key(nx, ny))) {
					set(dif, u + nx, v + ny, lerp(get(dif, u + nx, v + ny), K0, 0.5));
				}
			}
			for (int f = 0; f < F; f++) {
				double pulse = 0.58 + 0.42 * Math.sin(2 * Math.PI * f / F - d[1] * 0.55 + d[2]);
				double val = d[0] * pulse;
				set(glow[f], u + x, v + y, ramp(val));
				// lueur qui déborde de la fissure quand l'impulsion passe
				if (val > 0.72) {
					for (int[] o : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
						int nx = x + o[0], ny = y + o[1];
						if (nx >= 0 && ny >= 0 && nx < w && ny < h && !crack.containsKey(key(nx, ny))) {
							int cur = get(glow[f], u + nx, v + ny);
							if ((cur & 0xFFFFFF) == 0) {
								set(glow[f], u + nx, v + ny, scale(R0, 0.55));
							}
						}
					}
				}
			}
		}
	}

	static long key(int x, int y) {
		return ((long) x << 32) | (y & 0xFFFFFFFFL);
	}

	/** Fissure en marche aléatoire : {chaleur, distance le long de la fissure, phase}. */
	static void walk(Map<Long, double[]> out, Random r, int w, int h, double x, double y, double ang, double len, double heat, double ph, double s0, int depth) {
		double s = s0;
		for (int i = 0; i < len; i++) {
			int ix = (int) Math.round(x), iy = (int) Math.round(y);
			if (ix < 0 || iy < 0 || ix >= w || iy >= h) {
				return;
			}
			out.putIfAbsent(key(ix, iy), new double[] {heat * (1.0 - 0.25 * i / Math.max(1, len)), s, ph});
			ang += (r.nextDouble() - 0.5) * 1.1;
			x += Math.cos(ang);
			y += Math.sin(ang);
			s += 1;
			if (depth > 0 && r.nextDouble() < 0.1) {
				walk(out, r, w, h, x, y, ang + (r.nextBoolean() ? 1.2 : -1.2), len * 0.45, heat * 0.85, ph, s, depth - 1);
			}
		}
	}

	// ------------------------------------------------------------------ lave en fusion qui coule

	/**
	 * Lave liquide (référence : le bras d'Akainu qui devient magma) : rouge vif, traînées orange et jaunes étirées dans le
	 * sens de l'écoulement, taches de croûte noire. D'une image à l'autre tout le motif descend de 4 texels (32 par cycle,
	 * motif périodique de 32 en v) : la lave coule. La diffuse est sombre : c'est la lueur qui fait la couleur, et les
	 * taches de croûte (lueur nulle) restent noires. hot : plus chaud (moins de rouge sombre) ; spot : seuil des taches.
	 */
	static void lava(BufferedImage dif, BufferedImage[] glow, int u, int v, int w, int h, double hot, double spot, int seed) {
		int big = 1 << 16;
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int gx = u + x, gy = v + y;
				double n0 = noise2(seed, gx * 0.3, gy * 0.3);
				set(dif, gx, gy, n0 < 0.4 ? 0x2A0C08 : n0 < 0.7 ? 0x3E1209 : 0x52180C);
				for (int f = 0; f < F; f++) {
					double yy = gy - f * 32.0 / F;
					double m = FxTextures.pnoise(seed, gx * 0.25, yy * 0.125, big, 4) * 0.62
							+ FxTextures.pnoise(seed + 1, gx * 0.5, yy * 0.375, big, 12) * 0.38 + hot;
					double s = FxTextures.pnoise(seed + 2, gx * 0.3, yy * 0.25, big, 8);
					int c;
					if (s > spot + 0.05) {
						c = 0x000000;                       // croûte noire emportée par le courant
					} else if (s > spot) {
						c = scale(R0, 0.7);                 // son bord qui rougeoie
					} else if (m < 0.36) {
						c = R1;
					} else if (m < 0.48) {
						c = R2;
					} else if (m < 0.6) {
						c = 0xF04010;
					} else if (m < 0.72) {
						c = O;
					} else if (m < 0.84) {
						c = Y;
					} else {
						c = W;
					}
					set(glow[f], gx, gy, c);
				}
			}
		}
	}

	// ------------------------------------------------------------------ matière en fusion

	static void molten(BufferedImage dif, BufferedImage[] glow, int u, int v, int w, int h, double hot, Random r, int seed) {
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				double n0 = noise2(seed, (u + x) * 0.3, (v + y) * 0.3);
				set(dif, u + x, v + y, n0 < 0.35 ? R0 : n0 < 0.7 ? R1 : R2);
				for (int f = 0; f < F; f++) {
					double th = 2 * Math.PI * f / F;
					double m = noise3(seed, (u + x) * 0.24, (v + y) * 0.24 + 1.7 * Math.cos(th), 1.7 * Math.sin(th)) * 0.7
							+ noise3(seed + 5, (u + x) * 0.55, (v + y) * 0.55 - 2.1 * Math.cos(th), 2.1 * Math.sin(th)) * 0.3 + hot;
					int c;
					if (m < 0.36) {
						c = 0x000000;                 // plaque de croûte qui dérive
					} else if (m < 0.44) {
						c = scale(R0, 0.9);           // bord qui refroidit
					} else if (m < 0.56) {
						c = R2;
					} else if (m < 0.7) {
						c = O;
					} else if (m < 0.84) {
						c = Y;
					} else {
						c = W;
					}
					set(glow[f], u + x, v + y, c);
				}
			}
		}
	}

	static void drip(BufferedImage dif, BufferedImage[] glow, int u, int v, int w, int h, int face, int seed) {
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				double k = h <= 1 ? 0.5 : (double) y / (h - 1);   // 0 en haut, 1 au bout
				if (face == 4) k = 0.0;
				if (face == 5) k = 1.0;
				set(dif, u + x, v + y, k < 0.5 ? R2 : k < 0.85 ? R1 : R0);
				for (int f = 0; f < F; f++) {
					double band = Math.exp(-Math.pow((k - (double) f / F) * 4.5, 2));   // goutte lumineuse qui descend
					double val = 1.0 - 0.6 * k + 0.35 * band;
					set(glow[f], u + x, v + y, ramp(Math.min(1.0, val * 0.95)));
				}
			}
		}
	}

	static void seam(BufferedImage dif, BufferedImage[] glow, int u, int v, int w, int h, int seed, double heat) {
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				set(dif, u + x, v + y, heat > 0.8 ? R2 : R0);
				for (int f = 0; f < F; f++) {
					double th = 2 * Math.PI * f / F;
					double n = noise3(seed, (u + x) * 0.5, (v + y) * 0.5 + Math.cos(th), Math.sin(th));
					set(glow[f], u + x, v + y, ramp(heat * (0.62 + 0.45 * n)));
				}
			}
		}
	}

	static void eye(BufferedImage dif, BufferedImage[] glow, int u, int v, int w, int h, int seed) {
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				boolean border = x == 0 || y == 0 || x == w - 1 || y == h - 1;
				set(dif, u + x, v + y, border ? O : Y);
				for (int f = 0; f < F; f++) {
					double fl = 0.9 + 0.1 * Math.sin(2 * Math.PI * f / F * 2 + x);
					set(glow[f], u + x, v + y, border ? scale(Y, fl) : scale(W, fl));
				}
			}
		}
	}

	static void tooth(BufferedImage dif, BufferedImage[] glow, int u, int v, int w, int h, int face, boolean down, Random r) {
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				double k = h <= 1 ? 1 : (double) y / (h - 1);
				double tip = down ? k : 1 - k;   // 1 à la pointe
				if (face == 4) tip = down ? 0 : 1;
				if (face == 5) tip = down ? 1 : 0;
				int c = tip > 0.75 ? K4 : tip > 0.4 ? K3 : K2;
				set(dif, u + x, v + y, x == 0 ? lerp(c, K0, 0.4) : c);
				for (int f = 0; f < F; f++) {
					double val = tip > 0.6 ? (tip - 0.6) / 0.4 * (0.75 + 0.25 * Math.sin(2 * Math.PI * f / F)) : 0;
					set(glow[f], u + x, v + y, val <= 0.05 ? 0 : ramp(0.35 + 0.6 * val));
				}
			}
		}
	}

	// ------------------------------------------------------------------ couleurs

	/** Rampe de chaleur 0..1 : rouge très sombre -> rouge incandescent -> orange -> jaune -> jaune presque blanc. */
	static int ramp(double t) {
		t = Math.max(0, Math.min(1, t));
		if (t < 0.25) return lerp(scale(R0, 0.6), R0, t / 0.25);
		if (t < 0.5) return lerp(R0, R2, (t - 0.25) / 0.25);
		if (t < 0.72) return lerp(R2, O, (t - 0.5) / 0.22);
		if (t < 0.9) return lerp(O, Y, (t - 0.72) / 0.18);
		return lerp(Y, W, (t - 0.9) / 0.1);
	}

	static int lerp(int a, int b, double t) {
		t = Math.max(0, Math.min(1, t));
		int r = (int) Math.round(((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
		int g = (int) Math.round(((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
		int bl = (int) Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
		return r << 16 | g << 8 | bl;
	}

	static int scale(int c, double k) {
		return lerp(0, c, k);
	}

	static void set(BufferedImage img, int x, int y, int rgb) {
		if (x >= 0 && y >= 0 && x < img.getWidth() && y < img.getHeight()) {
			img.setRGB(x, y, 0xFF000000 | rgb);
		}
	}

	static int get(BufferedImage img, int x, int y) {
		return img.getRGB(x, y) & 0xFFFFFF;
	}

	// ------------------------------------------------------------------ bruit de valeur (2D, 3D)

	static double hash(int seed, int x, int y, int z) {
		long h = seed * 0x9E3779B97F4A7C15L + x * 0xC2B2AE3D27D4EB4FL + y * 0x165667B19E3779F9L + z * 0x27D4EB2F165667C5L;
		h ^= h >>> 29;
		h *= 0xBF58476D1CE4E5B9L;
		h ^= h >>> 32;
		return (h & 0xFFFFFF) / (double) 0xFFFFFF;
	}

	static double smooth(double t) {
		return t * t * (3 - 2 * t);
	}

	static double noise2(int seed, double x, double y) {
		return noise3(seed, x, y, 0.0);
	}

	static double noise3(int seed, double x, double y, double z) {
		int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y), z0 = (int) Math.floor(z);
		double fx = smooth(x - x0), fy = smooth(y - y0), fz = smooth(z - z0);
		double r = 0;
		for (int dz = 0; dz < 2; dz++) {
			for (int dy = 0; dy < 2; dy++) {
				for (int dx = 0; dx < 2; dx++) {
					double wgt = (dx == 0 ? 1 - fx : fx) * (dy == 0 ? 1 - fy : fy) * (dz == 0 ? 1 - fz : fz);
					r += wgt * hash(seed, x0 + dx, y0 + dy, z0 + dz);
				}
			}
		}
		return r;
	}
}
