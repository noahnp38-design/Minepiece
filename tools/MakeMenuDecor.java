import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.ArrayDeque;
import java.util.Arrays;

import javax.imageio.ImageIO;

/**
 * Décor du menu de création (client/SelectionScreen) découpé dans l'image de référence de l'utilisateur
 * (tools/menu/reference.png, 1672 x 941) pour le reproduire à l'identique, en COUCHES séparées et animées :
 *
 *   deco_sky      dégradé du ciel (une colonne, étirée en largeur)
 *   deco_clouds   nuages seuls (sur fond transparent) : ils dérivent lentement
 *   deco_island   île (arche, tête de mort) ; deco_ship : bateau pirate (il tangue)
 *   deco_sea      bande de mer (des reflets animés sont ajoutés par-dessus)
 *   deco_lower    rambarde + pont + tonneaux + rouleau de corde (les trous de la rambarde laissent voir la mer)
 *   deco_left     voile rouge, cordages, mât et lanterne (haut gauche) ; deco_right : voile, gréement, drapeau
 *   deco_platform plateforme ronde en bois (dessinée sous le personnage)
 *   ref_race_icons / ref_emblems : icônes des races et emblèmes des factions de la référence (fond rendu transparent)
 *
 * Les zones cachées par l'interface de la référence (boutons, panneaux, personnage) sont reconstituées : poteaux de la
 * rambarde recréés, mer et pont recopiés depuis des zones voisines, pieds effacés de la plateforme.
 *
 *   java tools/MakeMenuDecor.java        (depuis la racine du projet)
 *
 * Coordonnées : pixels de la référence. Le menu les place avec un seul facteur d'échelle (voir SelectionScreen.REF_*).
 */
public class MakeMenuDecor {
	static final String OUT = "src/client/resources/assets/minepiece/textures/gui/menu/";
	static final String PREVIEW = "tools/menu/";
	static final int W = 1672, H = 941;

	// ---- repères (pixels de la référence)
	static final int HORIZON = 467;      // haut de la mer
	static final int SEA_BOTTOM = 702;    // la mer continue derrière la rambarde (visible entre les poteaux)
	static final int LOWER_TOP = 550;    // haut de la plaque rambarde + pont
	static final int SKY_BOTTOM = 470;
	static final int CX = 868;           // axe de symétrie de la rambarde

	// rectangles d'interface de la référence (x0, y0, x1, y1) : à reconstituer
	static final int[][] UI = {
			{180, 60, 1145, 205},      // factions + rayons
			{1140, 30, 1672, 205},     // logo + parchemin
			{22, 232, 400, 722},       // panneau Races (gouvernail, panneau, boutons)
			{0, 470, 60, 535},         // flèche dorée de sélection
			{690, 235, 1010, 705},     // personnage + halo
			{550, 440, 660, 545},      // flèche gauche
			{1040, 440, 1155, 545},    // flèche droite
			{478, 730, 1128, 895},     // description
			{1165, 740, 1650, 895},    // bouton Commencer
	};
	static final int[] PLATFORM = {555, 638, 1120, 733};

	// sprites (x0, y0, x1, y1)
	static final int[] ISLAND = {950, 280, 1600, 488};   // le bout droit passe sous la voile (la voile reste dans deco_right)
	static final int[] SHIP = {420, 320, 580, 496};
	static final int[] LEFT = {0, 0, 262, 560};
	static final int[] RIGHT = {1140, 0, 1672, 560};

	static int[] ref;
	static int[] skyRow = new int[SKY_BOTTOM + 1];
	static boolean[] islandMask = new boolean[W * H];
	static boolean[] shipMask = new boolean[W * H];

	public static void main(String[] args) throws Exception {
		BufferedImage src = ImageIO.read(new File(PREVIEW + "reference.png"));
		if (src.getWidth() != W || src.getHeight() != H) {
			throw new IllegalStateException("reference.png doit faire 1672 x 941");
		}
		ref = src.getRGB(0, 0, W, H, null, 0, W);
		new File(OUT).mkdirs();

		sky();
		island();
		ship();
		clouds();
		sea();
		lower();
		side("deco_left", LEFT);
		side("deco_right", RIGHT);
		platform();
		raceIcons();
		emblems();
		preview();
		System.out.println("ok : décor découpé dans " + OUT);
	}

	/** Les couches recomposées (sans interface) : tools/menu/decor_preview.png, à comparer à la référence. */
	static void preview() throws IOException {
		int[] canvas = new int[W * H];
		BufferedImage sky = ImageIO.read(new File(OUT + "deco_sky.png"));
		for (int y = 0; y < H; y++) {
			int c = sky.getRGB(0, Math.min(sky.getHeight() - 1, y));
			for (int x = 0; x < W; x++) canvas[y * W + x] = c;
		}
		layer(canvas, "deco_clouds", 0, 0);
		layer(canvas, "deco_sea", 0, HORIZON);
		layer(canvas, "deco_island", ISLAND[0], ISLAND[1]);
		layer(canvas, "deco_ship", SHIP[0] - 24, SHIP[1]);   // décalé comme dans le menu (SelectionScreen.SHIP_SHIFT)
		layer(canvas, "deco_lower", 0, LOWER_TOP);
		layer(canvas, "deco_left", LEFT[0], LEFT[1]);
		layer(canvas, "deco_right", RIGHT[0], RIGHT[1]);
		layer(canvas, "deco_platform", PLATFORM[0], PLATFORM[1]);
		BufferedImage b = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
		b.setRGB(0, 0, W, H, canvas, 0, W);
		ImageIO.write(b, "png", new File(PREVIEW + "decor_preview.png"));
	}

	static void layer(int[] canvas, String name, int ox, int oy) throws IOException {
		BufferedImage im = ImageIO.read(new File(OUT + name + ".png"));
		for (int y = 0; y < im.getHeight(); y++) {
			for (int x = 0; x < im.getWidth(); x++) {
				int xx = ox + x, yy = oy + y;
				if (xx < 0 || yy < 0 || xx >= W || yy >= H) continue;
				int s = im.getRGB(x, y);
				double a = (s >>> 24) / 255.0;
				if (a <= 0) continue;
				int d = canvas[yy * W + xx];
				int r = (int) (R(s) * a + R(d) * (1 - a)), g = (int) (G(s) * a + G(d) * (1 - a)), bl = (int) (B(s) * a + B(d) * (1 - a));
				canvas[yy * W + xx] = 0xFF000000 | (r << 16) | (g << 8) | bl;
			}
		}
	}

	// =================================================================================================== outils

	static int R(int c) { return c >> 16 & 255; }
	static int G(int c) { return c >> 8 & 255; }
	static int B(int c) { return c & 255; }
	static double lum(int c) { return 0.3 * R(c) + 0.59 * G(c) + 0.11 * B(c); }
	static int px(int x, int y) { return ref[Math.max(0, Math.min(H - 1, y)) * W + Math.max(0, Math.min(W - 1, x))]; }

	static boolean isSky(int c) { return B(c) > 150 && B(c) - R(c) > 55 && G(c) > R(c); }
	static boolean isSea(int c) { return B(c) > 120 && B(c) - R(c) > 80; }

	/** Plus blanc que le ciel de la ligne, et pas chaud (les voiles et le drapeau sont beiges, les nuages bleutés). */
	static boolean isCloud(int c, int y) {
		int s = skyRow[Math.min(SKY_BOTTOM, Math.max(0, y))];
		return lum(c) > lum(s) + 12 && B(c) >= R(c) - 6 && (B(c) - R(c)) < (B(s) - R(s)) - 22;
	}

	static boolean in(int[] r, int x, int y) { return x >= r[0] && x < r[2] && y >= r[1] && y < r[3]; }

	static boolean inUi(int x, int y) {
		for (int[] r : UI) {
			if (in(r, x, y)) return true;
		}
		return false;
	}

	static int argb(int a, int c) { return (Math.max(0, Math.min(255, a)) << 24) | (c & 0xFFFFFF); }

	static void write(String name, int[] p, int w, int h, boolean blur) throws IOException {
		BufferedImage b = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		// pixels transparents : on garde la couleur voisine (le filtrage linéaire ne fait pas de liseré sombre)
		int[] q = bleed(p, w, h);
		b.setRGB(0, 0, w, h, q, 0, w);
		ImageIO.write(b, "png", new File(OUT + name + ".png"));
		if (blur) {
			// clamp : sans lui la texture « boucle » et le filtrage mélange le bord opposé (fine ligne verticale au bord des voiles)
			try (PrintWriter pw = new PrintWriter(OUT + name + ".png.mcmeta")) {
				pw.println("{\n  \"texture\": {\n    \"blur\": true,\n    \"clamp\": true\n  }\n}");
			}
		}
	}

	static int[] bleed(int[] p, int w, int h) {
		int[] q = p.clone();
		for (int pass = 0; pass < 3; pass++) {
			int[] s = q.clone();
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					if ((s[y * w + x] >>> 24) != 0) continue;
					for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
						int xx = x + d[0], yy = y + d[1];
						if (xx >= 0 && yy >= 0 && xx < w && yy < h && (s[yy * w + xx] >>> 24) > 0 && (s[yy * w + xx] & 0xFFFFFF) != 0) {
							q[y * w + x] = s[yy * w + xx] & 0x00FFFFFF;
							break;
						}
					}
				}
			}
		}
		return q;
	}

	static int[] crop(int[] r, boolean[] keep) {
		int w = r[2] - r[0], h = r[3] - r[1];
		int[] out = new int[w * h];
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int gx = r[0] + x, gy = r[1] + y;
				if (keep[gy * W + gx]) out[y * w + x] = 0xFF000000 | ref[gy * W + gx];
			}
		}
		return out;
	}

	/** Enlève les pixels isolés d'un masque (moins de 2 voisins). */
	static void despeckle(boolean[] m, int[] r) {
		boolean[] s = m.clone();
		for (int y = r[1]; y < r[3]; y++) {
			for (int x = r[0]; x < r[2]; x++) {
				if (!s[y * W + x]) continue;
				int n = 0;
				for (int dy = -1; dy <= 1; dy++) {
					for (int dx = -1; dx <= 1; dx++) {
						int xx = x + dx, yy = y + dy;
						if ((dx != 0 || dy != 0) && xx >= 0 && yy >= 0 && xx < W && yy < H && s[yy * W + xx]) n++;
					}
				}
				if (n < 2) m[y * W + x] = false;
			}
		}
	}

	// =================================================================================================== ciel et nuages

	static void sky() throws IOException {
		for (int y = 0; y <= SKY_BOTTOM; y++) {
			int[] rs = new int[W], gs = new int[W], bs = new int[W];
			int n = 0;
			for (int x = 0; x < W; x++) {
				int c = ref[y * W + x];
				if (isSky(c) && !inUi(x, y) && (y < 360 || lum(c) > 150)) {
					rs[n] = R(c);
					gs[n] = G(c);
					bs[n] = B(c);
					n++;
				}
			}
			skyRow[y] = n < 12 ? -1 : (med(rs, n) << 16) | (med(gs, n) << 8) | med(bs, n);
		}
		// trous : interpolation ; puis lissage
		for (int y = 0; y <= SKY_BOTTOM; y++) {
			if (skyRow[y] != -1) continue;
			int a = y, b = y;
			while (a > 0 && skyRow[a] == -1) a--;
			while (b < SKY_BOTTOM && skyRow[b] == -1) b++;
			skyRow[y] = skyRow[a] != -1 ? skyRow[a] : skyRow[b];
		}
		int[] sm = new int[SKY_BOTTOM + 1];
		for (int y = 0; y <= SKY_BOTTOM; y++) {
			int r = 0, g = 0, b = 0, n = 0;
			for (int d = -6; d <= 6; d++) {
				int yy = Math.max(0, Math.min(SKY_BOTTOM, y + d));
				r += R(skyRow[yy]);
				g += G(skyRow[yy]);
				b += B(skyRow[yy]);
				n++;
			}
			sm[y] = (r / n << 16) | (g / n << 8) | b / n;
		}
		skyRow = sm;
		int[] tex = new int[4 * (SKY_BOTTOM + 1)];
		for (int y = 0; y <= SKY_BOTTOM; y++) {
			for (int x = 0; x < 4; x++) tex[y * 4 + x] = 0xFF000000 | skyRow[y];
		}
		write("deco_sky", tex, 4, SKY_BOTTOM + 1, true);
	}

	static int med(int[] v, int n) {
		int[] c = Arrays.copyOf(v, n);
		Arrays.sort(c);
		return c[n / 2];
	}

	static void clouds() throws IOException {
		int h = SKY_BOTTOM;
		boolean[] cloud = new boolean[W * H];
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < W; x++) {
				int c = ref[y * W + x];
				if (isCloud(c, y) && !islandMask[y * W + x] && !shipMask[y * W + x] && !in(SHIP, x, y)) cloud[y * W + x] = true;
			}
		}
		// on retire les nuages coupés par l'interface (ils seraient tronqués en dérivant)
		boolean[] seen = new boolean[W * H];
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < W; x++) {
				int i = y * W + x;
				if (!cloud[i] || seen[i]) continue;
				ArrayDeque<Integer> q = new ArrayDeque<>();
				java.util.List<Integer> comp = new java.util.ArrayList<>();
				q.add(i);
				seen[i] = true;
				boolean touchesUi = false;
				while (!q.isEmpty()) {
					int k = q.poll();
					comp.add(k);
					int kx = k % W, ky = k / W;
					if (inUi(kx, ky)) touchesUi = true;
					for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
						int xx = kx + d[0], yy = ky + d[1];
						if (xx < 0 || yy < 0 || xx >= W || yy >= h) continue;
						int j = yy * W + xx;
						if (cloud[j] && !seen[j]) {
							seen[j] = true;
							q.add(j);
						}
					}
				}
				if (touchesUi || comp.size() < 40) {
					for (int k : comp) cloud[k] = false;
				}
			}
		}
		int[] out = new int[W * h];
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < W; x++) {
				int i = y * W + x;
				if (!cloud[i]) continue;
				int c = ref[i], s = skyRow[y];
				double a = Math.max(0.0, Math.min(1.0, (lum(c) - lum(s) - 4) / 34.0));
				// on « retire » le ciel du mélange pour que le nuage se pose sur n'importe quel ciel
				int r = (int) Math.max(0, Math.min(255, (R(c) - R(s) * (1 - a)) / Math.max(0.05, a)));
				int g = (int) Math.max(0, Math.min(255, (G(c) - G(s) * (1 - a)) / Math.max(0.05, a)));
				int b = (int) Math.max(0, Math.min(255, (B(c) - B(s) * (1 - a)) / Math.max(0.05, a)));
				out[i] = argb((int) (a * 255), (r << 16) | (g << 8) | b);
			}
		}
		write("deco_clouds", out, W, h, true);
	}

	// =================================================================================================== île et bateau

	/**
	 * Silhouette d'un objet posé sur le ciel et la mer : on « remplit » le fond depuis les bords du rectangle (ciel, nuages en
	 * hauteur, mer) ; tout ce qui n'est pas atteint appartient à l'objet (les roches claires de l'île restent donc entières).
	 */
	static void silhouette(int[] r, boolean[] mask, int cloudLimit, java.util.function.BiPredicate<Integer, Integer> hidden) {
		int w = r[2] - r[0], h = r[3] - r[1];
		boolean[] bg = new boolean[w * h];
		ArrayDeque<Integer> q = new ArrayDeque<>();
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				if ((x == 0 || y == 0 || x == w - 1 || y == h - 1) && background(r[0] + x, r[1] + y, cloudLimit)) {
					bg[y * w + x] = true;
					q.add(y * w + x);
				}
			}
		}
		while (!q.isEmpty()) {
			int k = q.poll();
			int x = k % w, y = k / w;
			for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
				int xx = x + d[0], yy = y + d[1];
				if (xx < 0 || yy < 0 || xx >= w || yy >= h || bg[yy * w + xx]) continue;
				if (background(r[0] + xx, r[1] + yy, cloudLimit)) {
					bg[yy * w + xx] = true;
					q.add(yy * w + xx);
				}
			}
		}
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int gx = r[0] + x, gy = r[1] + y;
				mask[gy * W + gx] = !bg[y * w + x] && !hidden.test(gx, gy) && y < h - 1;
			}
		}
		despeckle(mask, r);
	}

	static boolean background(int x, int y, int cloudLimit) {
		int c = ref[y * W + x];
		if (y >= HORIZON - 3) return isSea(c) || (y < HORIZON + 2 && isSky(c));
		int s = skyRow[Math.min(SKY_BOTTOM, y)];
		double d = Math.sqrt(Math.pow(R(c) - R(s), 2) + Math.pow(G(c) - G(s), 2) + Math.pow(B(c) - B(s), 2));
		return d < 30 || ((y < cloudLimit || islandCloudZone(x, y)) && isCloud(c, y));
	}

	/** Nuages collés aux bords de l'île (à gauche, et à droite près de la corde) : ce sont du ciel, pas l'île. */
	static boolean islandCloudZone(int x, int y) {
		return in(ISLAND, x, y) && y < 400 && (x < 1140 || x > 1435);
	}

	/** Halo clair du personnage de la référence, juste à gauche de l'île. */
	static boolean characterGlow(int x, int y) {
		int c = ref[y * W + x];
		return x < 982 && y < 452 && isSky(c) && G(c) > 200;
	}

	// flèche droite de la référence (au plus près) : elle cachait le pied de l'île
	static final int[] ARROW_R = {1045, 441, 1153, 545};

	static void island() throws IOException {
		// le personnage de la référence s'arrête vers x = 966 : au-delà, c'est déjà l'île (pointe gauche)
		silhouette(ISLAND, islandMask, 335, (x, y) -> (x < 969 && in(UI[4], x, y)) || in(ARROW_R, x, y) || characterGlow(x, y)
				|| (x >= 1500 && y < 405) || x >= 1578);   // voile et mât : dans deco_right
		int w = ISLAND[2] - ISLAND[0];
		int[] out = crop(ISLAND, islandMask);
		// pointe gauche : fondu (brume) au lieu d'un bord coupé net
		for (int y = ISLAND[1]; y < ISLAND[3]; y++) {
			for (int x = 969; x < 990; x++) {
				int i = (y - ISLAND[1]) * w + (x - ISLAND[0]);
				if ((out[i] >>> 24) != 0) out[i] = argb((int) (255 * (x - 968) / 22.0), out[i]);
			}
		}
		// pied de l'île sous la flèche : recopié depuis la droite, fondu avec les bords gauche, droit et haut
		for (int y = ARROW_R[1]; y < HORIZON + 4; y++) {
			for (int x = ARROW_R[0]; x < ARROW_R[2]; x++) {
				int sx = x + 108;
				int c = px(sx, y) & 0xFFFFFF;
				boolean m = islandMask[y * W + sx];
				double wl = 1 - (x - ARROW_R[0]) / 12.0;
				if (wl > 0) {
					int mx = 2 * ARROW_R[0] - 1 - x;
					c = mixc(c, px(mx, y), wl);
					m |= islandMask[y * W + mx];
				}
				double wr = 1 - (ARROW_R[2] - 1 - x) / 12.0;
				if (wr > 0) {
					int mx = 2 * ARROW_R[2] - 1 - x;
					c = mixc(c, px(mx, y), wr);
					m |= islandMask[y * W + mx];
				}
				double wt = 1 - (y - ARROW_R[1]) / 6.0;
				if (wt > 0) {
					int my = 2 * ARROW_R[1] - 1 - y;
					c = mixc(c, px(x, my), wt);
					m |= islandMask[my * W + x];
				}
				islandMask[y * W + x] = m;
				out[(y - ISLAND[1]) * w + (x - ISLAND[0])] = m ? 0xFF000000 | c : 0;
			}
		}
		write("deco_island", out, w, ISLAND[3] - ISLAND[1], true);
	}

	static void ship() throws IOException {
		silhouette(SHIP, shipMask, 470, MakeMenuDecor::inUi);
		int w = SHIP[2] - SHIP[0], h = SHIP[3] - SHIP[1];
		int[] out = crop(SHIP, shipMask);
		bow(out, w, h);
		write("deco_ship", out, w, h, true);
	}

	/**
	 * La coque de la référence finit à l'avant par un bord droit puis un creux (on ne voit pas de proue) : on lui dessine
	 * une étrave. Pointe sous le beaupré, bord avant incurvé qui recule jusqu'à la ligne de flottaison, planches prolongées
	 * (couleur moyenne de chaque rangée de la coque), liseré sombre, arête claire, et une petite vague d'étrave.
	 * Coordonnées : pixels du calque du bateau (origine = SHIP[0], SHIP[1]).
	 */
	static void bow(int[] out, int w, int h) {
		final double tipX = 134, tipY = 128, waterX = 110, waterY = 161, deckX = 116, deckY = 134;
		java.util.function.DoubleUnaryOperator stem = y -> {
			double v = Math.max(0, Math.min(1, (y - tipY) / (waterY - tipY)));
			return waterX + (tipX - waterX) * Math.sqrt(1 - v * v);
		};
		// haut de l'étrave : la lisse remonte du pont jusqu'à la pointe
		java.util.function.DoubleUnaryOperator top = x -> deckY + (tipY - deckY) * Math.max(0, Math.min(1, (x - deckX) / (tipX - deckX)));
		for (int y = (int) tipY; y <= (int) waterY; y++) {
			// couleur moyenne de la rangée (planches) prise sur la coque juste avant l'ancien bord
			int x0 = y < 144 ? 112 : 99, x1 = y < 144 ? 121 : 109;
			int rs = 0, gs = 0, bs = 0, n = 0;
			for (int yy = Math.max((int) deckY, y - 1); yy <= Math.min((int) waterY - 1, Math.max((int) deckY, y) + 1); yy++) {
				for (int x = x0; x <= x1; x++) {
					int c = out[yy * w + x];
					if ((c >>> 24) == 0 || isSky(c) || isSea(c)) continue;
					rs += R(c);
					gs += G(c);
					bs += B(c);
					n++;
				}
			}
			int rowAvg = n == 0 ? 0x2A3A5E : (rs / n << 16) | (gs / n << 8) | bs / n;
			// bois : la teinte de la coque à l'ombre, réchauffée ; un peu plus clair en haut, plus sombre vers l'eau
			double vy = Math.max(0, Math.min(1, (y - deckY) / (waterY - deckY)));
			int base = mixc(rowAvg, 0x2A2430, 0.15 + 0.35 * vy);
			double edge = stem.applyAsDouble(y);
			for (int x = 96; x < w && x <= Math.ceil(edge); x++) {
				double ty = top.applyAsDouble(x);
				if (y < ty) continue;
				int i = y * w + x;
				int cur = out[i];
				boolean empty = (cur >>> 24) == 0 || isSky(cur) || isSea(cur) || lum(cur) > 150;
				// l'ancien creux (sous la ligne y = 144) est entièrement repeint ; au-dessus on ne remplit que le vide
				if (!empty && !(y >= 144 && x > 104)) continue;
				double shade = 0.94 + 0.12 * hash(x, y, 7);
				// raccord : teinte de la coque à gauche, bois plus chaud vers l'étrave
				double warm = 0.2 + 0.4 * Math.max(0, Math.min(1, (x - 104) / 22.0));
				int c = mixc(0, mixc(base, 0x6A4A3C, warm), shade);
				// bordages : ils suivent la lisse et se resserrent vers l'étrave
				double spacing = 4.6 - 1.4 * Math.max(0, Math.min(1, (x - 104) / 30.0));
				double f = ((y - ty) / spacing) % 1.0;
				if (f < 0.24) c = mixc(c, 0x14141E, 0.45);
				else if (f > 0.76) c = mixc(c, 0xC09070, 0.12);
				out[i] = 0xFF000000 | c;
			}
			// arête claire puis liseré sombre sur le bord avant
			int ex = (int) Math.round(edge);
			if (ex - 1 >= 0 && ex - 1 < w) out[y * w + ex - 1] = 0xFF000000 | mixc(base, 0xB08060, 0.55);
			if (ex >= 0 && ex < w) out[y * w + ex] = 0xFF161C2C;
		}
		// lisse (haut de l'étrave) sombre, de la pointe au pont
		for (int x = (int) deckX; x <= (int) tipX; x++) {
			int y = (int) Math.round(top.applyAsDouble(x));
			out[y * w + x] = 0xFF1A2032;
			if (y + 1 < h) out[(y + 1) * w + x] = 0xFF000000 | mixc(out[(y + 1) * w + x] & 0xFFFFFF, 0x9A7058, 0.5);
		}
		// vague d'étrave (écume) au pied de la proue
		for (int y = (int) waterY - 5; y <= (int) waterY + 1 && y < h; y++) {
			int ex = (int) Math.round(stem.applyAsDouble(Math.min(y, waterY)));
			for (int k = 1; k <= 3; k++) {
				int x = ex + k + (int) ((y - (waterY - 5)) * 0.6);
				if (x < w && hash(x, y, 3) > 0.25) out[y * w + x] = argb(k == 3 ? 150 : 225, 0xEAF6FF);
			}
		}
		for (int x = 100; x < 132 && x < w; x++) {
			int y = (int) waterY + 1;
			if (hash(x, y, 5) > 0.35 && y < h) out[y * w + x] = argb(200, 0xE6F4FF);
		}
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

	static int mixc(int a, int b, double t) {
		t = Math.max(0, Math.min(1, t));
		return ((int) (R(a) + (R(b) - R(a)) * t) << 16) | ((int) (G(a) + (G(b) - G(a)) * t) << 8) | (int) (B(a) + (B(b) - B(a)) * t);
	}

	// =================================================================================================== mer

	static void sea() throws IOException {
		int y0 = HORIZON, y1 = SEA_BOTTOM;
		int h = y1 - y0;
		int[] out = new int[W * h];
		boolean[] bad = new boolean[W * H];
		for (int y = y0; y < y1; y++) {
			for (int x = 0; x < W; x++) {
				int i = y * W + x;
				bad[i] = inUi(x, y) || islandMask[i] || shipMask[i] || in(PLATFORM, x, y) || x < 24 || (y >= 556 && !isSea(ref[i]))
						|| (x >= 1180 && !isSea(ref[i]) && lum(ref[i]) < 170) || (!isSea(ref[i]) && lum(ref[i]) < 120);
			}
		}
		// zones cachées : mer synthétisée avec les statistiques de chaque ligne (couleur de fond, densité des reflets),
		// fondue sur 6 pixels avec la vraie mer autour
		int[] dist = new int[W * h];
		Arrays.fill(dist, 99);
		for (int y = y0; y < y1; y++) {
			for (int x = 0; x < W; x++) {
				if (bad[y * W + x]) dist[(y - y0) * W + x] = 0;
			}
		}
		for (int pass = 0; pass < 6; pass++) {
			int[] s = dist.clone();
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < W; x++) {
					int m = s[y * W + x];
					if (x > 0) m = Math.min(m, s[y * W + x - 1] + 1);
					if (x < W - 1) m = Math.min(m, s[y * W + x + 1] + 1);
					if (y > 0) m = Math.min(m, s[(y - 1) * W + x] + 1);
					if (y < h - 1) m = Math.min(m, s[(y + 1) * W + x] + 1);
					dist[y * W + x] = m;
				}
			}
		}
		for (int y = y0; y < y1; y++) {
			double[] lums = new double[W];
			int n = 0;
			for (int x = 0; x < W; x++) {
				if (!bad[y * W + x]) lums[n++] = lum(ref[y * W + x]);
			}
			double[] sorted = Arrays.copyOf(lums, Math.max(1, n));
			Arrays.sort(sorted);
			double median = sorted[sorted.length / 2];
			long r = 0, g = 0, b = 0;
			int nb = 0, ns = 0;
			long sr = 0, sg = 0, sb = 0;
			for (int x = 0; x < W; x++) {
				int c = ref[y * W + x];
				if (bad[y * W + x]) continue;
				if (lum(c) < median + 35) {
					r += R(c);
					g += G(c);
					b += B(c);
					nb++;
				} else if (lum(c) > median + 55) {
					sr += R(c);
					sg += G(c);
					sb += B(c);
					ns++;
				}
			}
			int base = nb == 0 ? 0x1E78D0 : (int) (r / nb) << 16 | (int) (g / nb) << 8 | (int) (b / nb);
			int spark = ns == 0 ? 0xE6F4FF : (int) (sr / ns) << 16 | (int) (sg / ns) << 8 | (int) (sb / ns);
			double frac = n == 0 ? 0.05 : ns / (double) n;
			double thr = 1.0 - Math.min(0.5, frac * 1.6);
			for (int x = 0; x < W; x++) {
				int i = y * W + x;
				int d = dist[(y - y0) * W + x];
				int c = ref[i];
				if (d < 6) {
					double n1 = vn(x * 0.04, y * 0.3, 11), n2 = vn(x * 0.11, y * 0.7, 12);
					int syn = mixc(base, n1 > 0.5 ? 0xFFFFFF : 0x000000, Math.abs(n1 - 0.5) * 0.22 + (n2 - 0.5) * 0.06);
					double sp = vn(x * 0.21, y * 1.6, 13) * 0.75 + hash(x / 3, y, 14) * 0.25;
					if (sp > thr) syn = mixc(syn, spark, Math.min(1, (sp - thr) / 0.06));
					c = d == 0 ? syn : mixc(syn, c, d / 6.0);
				}
				out[(y - y0) * W + x] = 0xFF000000 | c;
			}
		}
		write("deco_sea", out, W, h, true);
	}

	// =================================================================================================== rambarde et pont

	/** Poteaux visibles (x0, x1) sur la référence, et poteaux recréés là où l'interface les cache (symétriques). */
	static final int[][] POSTS = {{78, 113}, {196, 231}, {314, 349}, {432, 467}, {547, 579}, {651, 681}, {737, 765},
			{855, 882}, {972, 1002}, {1077, 1109}, {1189, 1231}};

	static int postAt(int x) {
		for (int i = 0; i < POSTS.length; i++) {
			if (x >= POSTS[i][0] && x < POSTS[i][1]) return i;
		}
		return -1;
	}

	static void lower() throws IOException {
		int y0 = LOWER_TOP, h = H - y0;
		int[] img = new int[W * H];
		System.arraycopy(ref, 0, img, 0, ref.length);
		boolean[] bad = new boolean[W * H];
		for (int y = y0; y < H; y++) {
			for (int x = 0; x < W; x++) {
				bad[y * W + x] = inUi(x, y) || in(PLATFORM, x, y);
			}
		}
		// 1) rambarde (y < 700) : on recrée poteaux et lisses colonne par colonne à partir de modèles propres
		int[] cleanPost = {432, 467};
		int[] cleanSpan = {467, 547};
		for (int y = y0; y < 700; y++) {
			for (int x = 22; x < 1160; x++) {
				int i = y * W + x;
				if (!bad[i]) continue;
				boolean underPlatform = in(PLATFORM, x, y) && !inUi(x, y);
				int p = postAt(x);
				int sx;
				if (p >= 0) {
					int w = POSTS[p][1] - POSTS[p][0];
					sx = cleanPost[0] + (int) Math.round((x - POSTS[p][0]) * (cleanPost[1] - cleanPost[0] - 1) / (double) Math.max(1, w - 1));
				} else {
					sx = cleanSpan[0] + Math.floorMod(x - 7, cleanSpan[1] - cleanSpan[0]);
				}
				int c = ref[y * W + sx];
				if (underPlatform && y >= 690) continue;   // laissé au remplissage du pont
				img[i] = c;
				bad[i] = false;
			}
		}
		// 2) pont : recopie le long des lignes de fuite (les planches convergent vers le centre)
		double vx = 836, vy = 380;
		for (int y = 600; y < H; y++) {
			for (int x = 0; x < W; x++) {
				int i = y * W + x;
				if (!bad[i]) continue;
				int c = -1;
				// sous le bouton Commencer : le pont est symétrique, on reprend le côté gauche (hors rouleau de corde)
				int mx = W - x;
				if (x >= 1160 && y >= 735 && mx >= 160 && mx < 478 && !bad[y * W + mx]) c = img[y * W + mx];
				// vers l'extérieur (bas de l'écran), puis vers le point de fuite
				for (int k = 1; k < 90 && c == -1; k++) {
					double tt = 1 + 0.015 * k;
					int sx = (int) Math.round(vx + (x - vx) * tt), sy = (int) Math.round(vy + (y - vy) * tt);
					if (sx < 0 || sx >= W || sy >= H) break;
					if (sy >= 690 && !bad[sy * W + sx] && !inBarrels(sx, sy)) c = img[sy * W + sx];
				}
				for (int k = 1; k < 60 && c == -1; k++) {
					double tt = 1 - 0.015 * k;
					int sx = (int) Math.round(vx + (x - vx) * tt), sy = (int) Math.round(vy + (y - vy) * tt);
					if (sy < 690) break;
					if (!bad[sy * W + sx] && !inBarrels(sx, sy)) c = img[sy * W + sx];
				}
				if (c == -1) {
					for (int k = 1; k < 30 && c == -1; k++) {
						int sx = x - k * 41;
						if (sx >= 0 && !bad[y * W + sx]) c = img[y * W + sx];
					}
				}
				if (c != -1) img[i] = c;
			}
		}
		int[] out = new int[W * h];
		for (int y = y0; y < H; y++) {
			for (int x = 0; x < W; x++) {
				int c = img[y * W + x];
				boolean seaGap = y < 690 && isSea(c) && !inBarrels(x, y);
				out[(y - y0) * W + x] = seaGap ? 0 : 0xFF000000 | c;
			}
		}
		write("deco_lower", out, W, h, true);
	}

	static boolean inBarrels(int x, int y) {
		return x >= 1236 && y >= 430 && y < 770;
	}

	// =================================================================================================== décors latéraux

	static void side(String name, int[] r) throws IOException {
		boolean[] keep = new boolean[W * H];
		for (int y = r[1]; y < r[3]; y++) {
			for (int x = r[0]; x < r[2]; x++) {
				int i = y * W + x, c = ref[i];
				boolean k = !isSky(c) && !isCloud(c, y) && !inUi(x, y) && !islandMask[i] && !shipMask[i];
				if (y >= HORIZON - 2 && isSea(c)) k = false;
				if (y >= HORIZON - 2 && !inBarrels(x, y) && x > 24) k = false;   // sous l'horizon : seulement le mât et les tonneaux
				keep[i] = k;
			}
		}
		despeckle(keep, r);
		write(name, crop(r, keep), r[2] - r[0], r[3] - r[1], true);
	}

	// =================================================================================================== plateforme

	static boolean inPlatform(double x, double y) {
		double cx = 837, top = 671;
		double u = (x - cx) / 248.0;
		if (y < 731 && Math.abs(u) <= 1) {
			double yt = top - 25 * Math.sqrt(1 - u * u);
			if (y >= yt) return true;
		}
		double ub = (x - 838) / 278.0;
		if (Math.abs(ub) <= 1) {
			double yb = 701 - 30 * Math.sqrt(1 - ub * ub);
			if (y >= yb && y < 731) return true;
		}
		return false;
	}

	static void platform() throws IOException {
		int[] r = PLATFORM;
		int w = r[2] - r[0], h = r[3] - r[1];
		int[] out = new int[w * h];
		double cx = 837, cy = 671, rx = 248, ry = 25;
		for (int y = r[1]; y < r[3]; y++) {
			for (int x = r[0]; x < r[2]; x++) {
				if (!inPlatform(x + 0.5, y + 0.5) || y >= 731) continue;
				int c = ref[y * W + x];
				// pieds (et leur ombre) du personnage de la référence : recopiés en tournant autour du disque
				if (x >= 742 && x < 973 && y >= 634 && y < 706) {
					// on suit l'ellipse du disque : même anneau (bord doré, planches en arc), tourné hors des pieds ;
					// le centre est pris sur un anneau intermédiaire ; fondu sur 18 pixels avec l'image d'origine
					int sc;
					if (y <= cy + ry) {
						double u = (x + 0.5 - cx) / rx, v = (y + 0.5 - cy) / ry;
						double rho = Math.min(0.995, Math.hypot(u, v)), th = Math.atan2(v, u);
						if (rho < 0.6) rho = 0.6 + rho * 0.3;
						double th2 = th + (x < 858 ? -1.1 : 1.1);
						int sx = (int) Math.round(cx + rho * Math.cos(th2) * rx), sy = (int) Math.round(cy + rho * Math.sin(th2) * ry);
						sc = ref[sy * W + sx];
					} else {
						// flanc (planches verticales) : même ligne, un peu plus loin
						sc = ref[y * W + (x < 858 ? x - 220 : x + 220)];
					}
					double edge = Math.min(Math.min(x - 742, 972 - x), Math.min(y - 634, 705 - y));
					double wgt = Math.max(0, Math.min(1, edge / 18.0));
					wgt = wgt * wgt * (3 - 2 * wgt);
					c = mixc(c, sc, wgt);
				}
				out[(y - r[1]) * w + (x - r[0])] = 0xFF000000 | c;
			}
		}
		write("deco_platform", out, w, h, true);
	}

	// =================================================================================================== icônes (fond rendu transparent)

	/** Découpe (x0, y0, x1, y1) en retirant le fond du bouton (couleur estimée sur les bords gauche / droit de chaque ligne). */
	static int[] keyed(int[] r, double lo, double hi) {
		int w = r[2] - r[0], h = r[3] - r[1];
		int[] out = new int[w * h];
		for (int y = 0; y < h; y++) {
			int gy = r[1] + y;
			int[] rs = new int[8], gs = new int[8], bs = new int[8];
			int n = 0;
			for (int k = 0; k < 4; k++) {
				for (int gx : new int[] {r[0] + k, r[2] - 1 - k}) {
					int c = px(gx, gy);
					rs[n] = R(c);
					gs[n] = G(c);
					bs[n] = B(c);
					n++;
				}
			}
			int bg = (med(rs, n) << 16) | (med(gs, n) << 8) | med(bs, n);
			for (int x = 0; x < w; x++) {
				int c = px(r[0] + x, gy);
				double d = Math.sqrt(Math.pow(R(c) - R(bg), 2) + Math.pow(G(c) - G(bg), 2) + Math.pow(B(c) - B(bg), 2));
				double a = Math.max(0, Math.min(1, (d - lo) / (hi - lo)));
				if (a <= 0) continue;
				int rr = (int) Math.max(0, Math.min(255, (R(c) - R(bg) * (1 - a)) / a));
				int gg = (int) Math.max(0, Math.min(255, (G(c) - G(bg) * (1 - a)) / a));
				int bb = (int) Math.max(0, Math.min(255, (B(c) - B(bg) * (1 - a)) / a));
				out[y * w + x] = argb((int) Math.round(a * 255), (rr << 16) | (gg << 8) | bb);
			}
		}
		return out;
	}

	/** Variante pour un fond lumineux et dégradé (bouton sélectionné) : seuls les pixels nettement plus clairs que le fond restent. */
	static int[] lumKeyed(int[] r, double lo, double hi) {
		int w = r[2] - r[0], h = r[3] - r[1];
		int[] out = new int[w * h];
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int c = px(r[0] + x, r[1] + y);
				double a = Math.max(0, Math.min(1, (lum(c) - lo) / (hi - lo)));
				if (a > 0 && R(c) < B(c) + 30) out[y * w + x] = argb((int) Math.round(a * 255), c);   // sans la bordure dorée
			}
		}
		return out;
	}

	/** Place une découpe au centre d'une case cw x ch d'un atlas. */
	static void put(int[] atlas, int aw, int cellX, int cw, int ch, int[] img, int iw, int ih) {
		int ox = cellX * cw + (cw - iw) / 2, oy = (ch - ih) / 2;
		for (int y = 0; y < ih; y++) {
			for (int x = 0; x < iw; x++) {
				int xx = ox + x, yy = oy + y;
				if (xx >= cellX * cw && xx < (cellX + 1) * cw && yy >= 0 && yy < ch) atlas[yy * aw + xx] = img[y * iw + x];
			}
		}
	}

	static void raceIcons() throws IOException {
		int[][] rects = {{78, 331, 136, 387}, {68, 405, 152, 457}, {72, 478, 152, 531}, {80, 551, 146, 605}, {72, 624, 159, 681}};
		int cw = 92, ch = 66;
		int[] atlas = new int[cw * 5 * ch];
		for (int i = 0; i < 5; i++) {
			int[] r = rects[i];
			int[] img = i == 2 ? lumKeyed(r, 62, 105) : keyed(r, 30, 70);
			put(atlas, cw * 5, i, cw, ch, img, r[2] - r[0], r[3] - r[1]);
		}
		write("ref_race_icons", atlas, cw * 5, ch, true);
	}

	static void emblems() throws IOException {
		int[][] rects = {{240, 92, 333, 168}, {536, 102, 642, 164}, {828, 104, 902, 166}};
		int cw = 108, ch = 84;
		int[] atlas = new int[cw * 3 * ch];
		for (int i = 0; i < 3; i++) {
			int[] r = rects[i];
			int[] img = keyed(r, 40, 90);
			put(atlas, cw * 3, i, cw, ch, img, r[2] - r[0], r[3] - r[1]);
		}
		write("ref_emblems", atlas, cw * 3, ch, true);
		// puis lancer tools/CleanPirateEmblem.java sur ref_emblems.png : la découpe garde des traînées rouges autour de l'emblème Pirate
	}
}
