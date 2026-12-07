import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

import javax.imageio.ImageIO;

/**
 * Île d'Arlong Park (East Blue, arc d'Arlong) : construit toute l'île bloc par bloc et l'écrit au format des îles
 * pré-construites du mod (minepiece/structures/arlong_park.bin, même format que Shells Town : palette + une colonne de
 * chunk compressée par tuile 16 x 16, indices sur 16 bits). Le jeu la pose chunk par chunk en pleine mer (ArlongPark).
 *
 *   java tools/MakeArlongPark.java [aperçu.png]        (depuis la racine du projet)
 *
 * Contenu (d'après l'anime et les images de référence) :
 *  - Arlong Park, au sud-ouest, face à la mer : tour pagode jaune à cinq toits rouges, arcade à cinq arches, tête de
 *    requin à la gueule ouverte au sommet et pavillon ; cour pavée (fissurée par endroits) à deux longs bassins bordés
 *    de jaune ; canaux qui descendent jusqu'à la mer sous des portes d'eau grillagées ; murs de pierre à frise de vagues
 *    surmontés de garde-fous ; façade de briques au grand portail en arche (vantaux ouverts) sous l'enseigne
 *    « ARLONG PARK » ; quatre kiosques aux angles (socle de pierre, poteaux blancs, toit rouge, tête de requin) ;
 *  - le village de Cocoyashi, à l'est : maisons blanches à colombages et toits de couleur (rouge, bleu, vert, rose),
 *    place et puits, chemins de terre, moulin à vent, ponton qui s'avance dans la mer ;
 *  - la mandarineraie de Bellemère sur une colline au nord-est (maison, mandariniers chargés de fruits, clôture) ;
 *  - collines et falaises au nord, plages de sable, palmiers, arbres, rochers.
 *
 * Repère du fichier : x d'ouest en est, z du nord au sud, y = 0 au fond ; eau jusqu'à y = W (niveau de la mer - 1).
 */
public class MakeArlongPark {
	static final Path ROOT = Path.of(System.getProperty("user.dir"));
	static final Path OUT = ROOT.resolve("src/main/resources/minepiece/structures/arlong_park.bin");
	/** Taille de l'île en blocs (16 x 16 chunks), hauteur stockée, dernière couche d'eau. */
	static final int N = 256, H = 112, W = 10;
	/** Niveau du sol de la cour d'Arlong Park (bloc du dessus). */
	static final int G = W + 4;

	final short[] vox = new short[N * N * H];
	final List<String> pal = new ArrayList<>();
	final Map<String, Short> ids = new HashMap<>();
	/** Colonnes réservées (bâtiments, chemins, cour) : pas d'arbre ni de rocher. */
	final boolean[] reserved = new boolean[N * N];
	final int[] ground = new int[N * N];

	MakeArlongPark() {
		id("minecraft:air");
	}

	// =================================================================================================== outils

	short id(String b) {
		Short s = ids.get(b);
		if (s == null) {
			s = (short) pal.size();
			pal.add(b);
			ids.put(b, s);
		}
		return s;
	}

	static boolean in(int x, int y, int z) {
		return x >= 0 && z >= 0 && y >= 0 && x < N && z < N && y < H;
	}

	void set(int x, int y, int z, String b) {
		if (in(x, y, z)) vox[(y * N + z) * N + x] = id(b.contains(":") ? b : "minecraft:" + b);
	}

	String get(int x, int y, int z) {
		return in(x, y, z) ? pal.get(vox[(y * N + z) * N + x]) : "minecraft:air";
	}

	boolean air(int x, int y, int z) {
		String s = get(x, y, z);
		return s.equals("minecraft:air") || s.equals("minecraft:water");
	}

	void fill(int x0, int y0, int z0, int x1, int y1, int z1, String b) {
		for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++)
			for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++)
				for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++) set(x, y, z, b);
	}

	void reserve(int x0, int z0, int x1, int z1) {
		for (int z = Math.max(0, Math.min(z0, z1)); z <= Math.min(N - 1, Math.max(z0, z1)); z++)
			for (int x = Math.max(0, Math.min(x0, x1)); x <= Math.min(N - 1, Math.max(x0, x1)); x++) reserved[z * N + x] = true;
	}

	static String stairs(String b, String facing, boolean top) {
		return b + "_stairs[facing=" + facing + ",half=" + (top ? "top" : "bottom") + ",shape=straight,waterlogged=false]";
	}

	static String slab(String b, boolean top) {
		return b + "_slab[type=" + (top ? "top" : "bottom") + ",waterlogged=false]";
	}

	static String leaves(String b) {
		return b + "_leaves[distance=7,persistent=true,waterlogged=false]";
	}

	static double hash(int x, int z, int s) {
		int n = x * 374761393 + z * 668265263 + s * 1442695041;
		n = (n ^ (n >>> 13)) * 1274126177;
		return ((n ^ (n >>> 16)) & 0x7FFFFFFF) / (double) 0x7FFFFFFF;
	}

	static double noise(double x, double z, int s) {
		int xi = (int) Math.floor(x), zi = (int) Math.floor(z);
		double fx = x - xi, fz = z - zi;
		fx = fx * fx * (3 - 2 * fx);
		fz = fz * fz * (3 - 2 * fz);
		double a = hash(xi, zi, s), b = hash(xi + 1, zi, s), c = hash(xi, zi + 1, s), d = hash(xi + 1, zi + 1, s);
		return a + (b - a) * fx + (c - a) * fz + (a - b - c + d) * fx * fz;
	}

	static double smooth(double e0, double e1, double v) {
		double t = Math.max(0, Math.min(1, (v - e0) / (e1 - e0)));
		return t * t * (3 - 2 * t);
	}

	// =================================================================================================== terrain

	/** < 1 : terre ; ellipse bosselée + plateforme d'Arlong Park (jusqu'à la plage) + pointe du ponton. */
	static double shape(int x, int z) {
		double e = Math.pow((x - 128) / 118.0, 2) + Math.pow((z - 126) / 112.0, 2);
		e += 0.09 * (noise(x / 22.0, z / 22.0, 3) - 0.5) + 0.04 * (noise(x / 7.0, z / 7.0, 4) - 0.5);
		// la plateforme d'Arlong Park et sa plage descendent jusqu'à la mer au sud-ouest
		double px = Math.max(0, Math.max(40 - x, x - 136)), pz = Math.max(0, Math.max(108 - z, z - 226));
		double pad = Math.hypot(px, pz) / 10.0;
		return Math.min(e, 0.6 + pad);
	}

	record Hill(double x, double z, double r, double h, boolean flat) {}

	static final Hill[] HILLS = {
			new Hill(66, 48, 44, 30, false), new Hill(150, 36, 50, 40, false), new Hill(108, 70, 26, 16, false),
			new Hill(212, 80, 26, 9, true), new Hill(28, 118, 22, 12, false)};

	void terrain() {
		for (int z = 0; z < N; z++)
			for (int x = 0; x < N; x++) {
				double e = shape(x, z);
				int top;
				if (e < 1) {
					double t = 1 - e;                                   // 0 au rivage, ~1 au centre
					double h = W + 1 + Math.min(1, t / 0.05) * 1.2 + smooth(0.05, 0.22, t) * (2 + 2.2 * noise(x / 16.0, z / 16.0, 5));
					for (Hill hl : HILLS) {
						double d = Math.hypot(x - hl.x, z - hl.z) / hl.r;
						d += 0.25 * (noise(x / 9.0, z / 9.0, 6) - 0.5);
						if (d < 1) {
							double k = hl.flat ? smooth(1.0, 0.55, d) : Math.pow(smooth(1.0, 0.1, d), 0.55);
							h = Math.max(h, W + 3 + hl.h * k + (hl.flat ? 0 : 3 * (noise(x / 6.0, z / 6.0, 7) - 0.5) * k));
						}
					}
					top = (int) Math.round(h);
				} else {
					// fond qui remonte vers la côte (sous l'eau)
					double out = (e - 1) / 0.16;
					top = out < 1 ? (int) Math.round(W - 1 - out * (W - 1)) : -1;
				}
				ground[z * N + x] = top;
			}
		// cour d'Arlong Park et village : nivelés
		for (int z = 108; z <= 226; z++)
			for (int x = 40; x <= 136; x++) {
				int i = z * N + x;
				if (x >= 46 && x <= 130 && z >= 112 && z <= 216) ground[i] = Math.max(ground[i], G);
			}
		for (int z = 112; z <= 212; z++)
			for (int x = 150; x <= 236; x++) {
				int i = z * N + x;
				if (ground[i] > W + 1 && Math.hypot(x - 212, z - 80) > 30) ground[i] = Math.max(W + 3, Math.min(ground[i], W + 4));
			}
		// Arlong Park et ses abords : la cour et les murs exactement au niveau G (rien du terrain d'origine au-dessus des
		// murs) ; dehors, une bande de 8 blocs au niveau de la cour au pied des murs (portail, porte d'eau et canaux de
		// plain-pied, pas de talus de terre juste derrière les murs), puis pente douce vers les collines ; devant la façade,
		// descente régulière jusqu'à la plage.
		for (int z = 0; z < N; z++)
			for (int x = 0; x < N; x++) {
				int i = z * N + x;
				int d = Math.max(Math.max(0, Math.max(46 - x, x - 130)), Math.max(0, Math.max(112 - z, z - 216)));
				if (d == 0) {
					ground[i] = G;
					continue;
				}
				if (ground[i] <= W) continue;
				int cap = G + Math.max(0, (d - 7) / 2);
				if (z > 216 && x >= 40 && x <= 136) cap = Math.min(cap, G - (z - 216) / 3);
				ground[i] = Math.min(ground[i], Math.max(W + 1, cap));
			}
		for (int z = 0; z < N; z++)
			for (int x = 0; x < N; x++) {
				int top = ground[z * N + x];
				boolean beach = top <= W + 2;
				boolean cliff = false;
				for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
					int nx = x + d[0], nz = z + d[1];
					if (nx >= 0 && nz >= 0 && nx < N && nz < N && top - ground[nz * N + nx] >= 3) cliff = true;
				}
				for (int y = 0; y <= Math.max(top, W); y++) {
					String b;
					if (y > top) b = "water";
					else if (top < W) b = y >= top - 2 ? "sand" : "sandstone";
					else if (beach) b = y == top ? "sand" : (y >= top - 3 ? "sand" : "sandstone");
					else if (cliff && y > top - 6) b = hash(x, y, z) < 0.3 ? "andesite" : (hash(x, y + 7, z) < 0.25 ? "tuff" : "stone");
					else if (y == top) b = "grass_block[snowy=false]";
					else if (y >= top - 3) b = "dirt";
					else b = "stone";
					set(x, y, z, b);
				}
			}
	}

	int top(int x, int z) {
		return x < 0 || z < 0 || x >= N || z >= N ? -1 : ground[z * N + x];
	}

	boolean land(int x, int z) {
		return top(x, z) > W;
	}

	// =================================================================================================== Arlong Park

	static final String WALL = "stone_bricks";
	static final String ROOF = "mangrove";        // tuiles rouges
	static final String ROOF_FULL = "red_terracotta";

	/** Mur de pierre (x0..x1, z0..z1) de y0 à y1, frise de vagues (prismarine) au pied, chaperon et garde-fou. */
	void stoneWall(int x0, int z0, int x1, int z1, int y0, int y1, boolean rail) {
		for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++)
			for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++) {
				int base = Math.min(y0, Math.max(0, top(x, z)));
				for (int y = base; y <= y1; y++) {
					// frise de vagues : 3 rangs, motif de vagues sur la longueur du mur
					int along = (x1 - x0 >= z1 - z0) ? x : z;
					int band = y - (y0 + 1);
					String b = WALL;
					if (band >= 0 && band < 3) {
						int k = Math.floorMod(along, 6);
						int crest = k < 3 ? k : 5 - k;     // 0 1 2 2 1 0
						b = band == crest ? "dark_prismarine" : (band < crest ? "prismarine_bricks" : WALL);
					} else if (hash(x, y, z) < 0.12) b = "cracked_stone_bricks";
					else if (hash(x, y + 3, z) < 0.08) b = "mossy_stone_bricks";
					set(x, y, z, b);
				}
				set(x, y1 + 1, z, slab("smooth_stone", false));
				if (rail) set(x, y1 + 1, z, "spruce_fence");
			}
	}

	void arlongPark() {
		int y = G;
		reserve(40, 104, 136, 238);
		// ---- cour pavée (fissurée par endroits)
		for (int z = 117; z <= 211; z++)
			for (int x = 50; x <= 126; x++) {
				for (int yy = Math.max(0, top(x, z) - 1); yy < y; yy++) set(x, yy, z, "stone");
				String b = (x % 5 == 0 || z % 5 == 0) ? "polished_andesite" : "smooth_stone";
				double h = hash(x, 77, z);
				if (h < 0.05) b = "cracked_stone_bricks";
				else if (h < 0.08) b = "andesite";
				set(x, y, z, b);
				fill(x, y + 1, z, x, y + 40, z, "air");
			}
		// ---- murs d'enceinte (pierre à frise de vagues, garde-fou)
		stoneWall(46, 113, 49, 214, y - 6, y, false);
		stoneWall(127, 113, 130, 214, y - 6, y, false);
		stoneWall(46, 113, 130, 116, y - 6, y, false);
		for (int z = 113; z <= 214; z++) {
			set(47, y + 1, z, "spruce_fence");
			set(129, y + 1, z, "spruce_fence");
		}
		for (int x = 47; x <= 129; x++) set(x, y + 1, 114, "spruce_fence");
		// ---- façade de briques au grand portail, enseigne « ARLONG PARK »
		frontWall(y);
		// ---- deux longs bassins bordés de jaune, et canaux qui descendent à la mer
		for (int px : new int[] {58, 104}) {
			int x0 = px, x1 = px + 14, z0 = 160, z1 = 205;
			fill(x0 - 1, y, z0 - 1, x1 + 1, y, z1 + 1, "yellow_terracotta");
			fill(x0, y - 3, z0, x1, y - 3, z1, "light_blue_concrete");
			fill(x0, y - 2, z0, x1, y, z1, "water");
			for (int z = z0 - 1; z <= z1 + 1; z++) {                 // bordure jaune sur les côtés, en relief
				set(x0 - 1, y + 1, z, slab("smooth_sandstone", false));
				set(x1 + 1, y + 1, z, slab("smooth_sandstone", false));
			}
			canal(x0 + 2, x1 - 2);
		}
		// ---- tour pagode
		pagoda(88, 132, y);
		// ---- kiosques aux angles, portes d'eau, palmiers de la cour
		kiosk(48, 115, y);
		kiosk(128, 115, y);
		kiosk(48, 213, y);
		kiosk(128, 213, y);
		sideGate(130, 168, y);
		for (int[] p : new int[][] {{55, 124}, {121, 124}, {55, 150}, {121, 150}, {80, 156}, {96, 156}, {55, 180}, {121, 180}}) palm(p[0], p[1], y + 1, 7 + (int) (hash(p[0], 1, p[1]) * 3));
		// tonneaux et caisses (comme sur les images)
		for (int[] p : new int[][] {{88, 166}, {89, 167}, {87, 167}, {78, 190}, {99, 188}}) {
			set(p[0], y + 1, p[1], hash(p[0], 2, p[1]) < 0.5 ? "barrel[facing=up,open=false]" : "spruce_planks");
		}
	}

	/** Façade de briques (z 210..214) avec créneaux, grand portail en arche aux vantaux ouverts et enseigne. */
	void frontWall(int y) {
		int z0 = 211, z1 = 214, top = y + 8;
		for (int z = z0; z <= z1; z++)
			for (int x = 46; x <= 130; x++) {
				int base = Math.max(0, Math.min(Math.min(top(x, z), y) - 1, W - 3));   // fondation de pierre jusqu'au fond des canaux
				for (int yy = base; yy <= top; yy++) {
					String b = yy <= y - 2 ? WALL : (hash(x, yy, z) < 0.1 ? "mud_bricks" : "bricks");
					set(x, yy, z, b);
				}
				if (z == z1 || z == z0) set(x, top + 1, z, x % 2 == 0 ? "bricks" : slab("brick", false));   // créneaux
				else set(x, top + 1, z, "bricks");
			}
		// portes d'eau au-dessus des canaux : arches grillagées (sous le niveau de la cour)
		for (int cx : new int[] {65, 111}) {
			for (int x = cx - 3; x <= cx + 3; x++)
				for (int yy = W - 2; yy <= y - 1; yy++) {
					boolean inArch = Math.pow((x - cx) / 3.6, 2) + Math.pow(Math.max(0, yy - (y - 3)) / 2.5, 2) <= 1;
					if (inArch) for (int z = z0; z <= z1; z++) set(x, yy, z, z == z0 + 1 ? "iron_bars" : (yy <= W ? "water" : "air"));
				}
		}
		// grand portail : arche de 9 x 10, cadre de pierre, vantaux gris ouverts contre le mur intérieur
		int gx = 88;
		for (int x = gx - 6; x <= gx + 6; x++)
			for (int yy = y + 1; yy <= y + 11; yy++) {
				double r = Math.hypot((x - gx) / 4.6, Math.max(0, yy - (y + 6)) / 5.0);
				for (int z = z0 - 1; z <= z1 + 1; z++) {
					if (r <= 1.0) set(x, yy, z, z < z0 || z > z1 ? get(x, yy, z) : "air");
					else if (r <= 1.32 && z >= z0 && z <= z1) set(x, yy, z, (x + yy) % 2 == 0 ? "stone_bricks" : "polished_andesite");
				}
			}
		for (int side = -1; side <= 1; side += 2) {
			int hx = gx + side * 4;
			for (int yy = y + 1; yy <= y + 9; yy++)
				for (int k = 0; k < 4; k++) {
					int z = z0 - 1 - k;
					set(hx, yy, z, (k == 1 || k == 3) && yy % 2 == 0 ? "iron_block" : "gray_concrete");
				}
		}
		// enseigne « ARLONG PARK » : panneau jaune, lettres noires
		String text = "ARLONG PARK";
		int w = 0;
		for (char c : text.toCharArray()) w += c == ' ' ? 3 : 4;
		w -= 1;
		int sx = gx - w / 2, sy = y + 13;
		fill(sx - 2, sy - 1, z1, sx + w + 1, sy + 5, z1, "smooth_sandstone");
		fill(sx - 2, sy - 1, z1 + 1, sx + w + 1, sy - 1, z1 + 1, slab("red_nether_brick", true));
		int cx = sx;
		for (char c : text.toCharArray()) {
			if (c == ' ') {
				cx += 3;
				continue;
			}
			String[] g = FONT.get(c);
			for (int r = 0; r < 5; r++)
				for (int k = 0; k < 3; k++)
					if (g[r].charAt(k) == '#') set(cx + k, sy + 4 - r, z1 + 1, "black_concrete");   // vu depuis le sud : x (est) vers la droite
			cx += 4;
		}
		fill(sx - 2, sy + 6, z1, sx + w + 1, sy + 6, z1 + 1, stairs(ROOF, "north", false));
	}

	static final Map<Character, String[]> FONT = Map.of(
			'A', new String[] {"###", "#.#", "###", "#.#", "#.#"},
			'R', new String[] {"##.", "#.#", "##.", "#.#", "#.#"},
			'L', new String[] {"#..", "#..", "#..", "#..", "###"},
			'O', new String[] {"###", "#.#", "#.#", "#.#", "###"},
			'N', new String[] {"#.#", "###", "###", "#.#", "#.#"},
			'G', new String[] {"###", "#..", "#.#", "#.#", "###"},
			'P', new String[] {"###", "#.#", "###", "#..", "#.."},
			'K', new String[] {"#.#", "##.", "#..", "##.", "#.#"});

	/** Canal (x0..x1) de la façade jusqu'à la mer, au niveau de la mer, entre deux murs de pierre à frise. */
	void canal(int x0, int x1) {
		for (int z = 215; z <= 242; z++) {
			if (!land(x0 - 1, z) && !land(x1 + 1, z) && z > 222) break;
			for (int x = x0 - 2; x <= x1 + 2; x++) {
				boolean water = x >= x0 && x <= x1;
				if (water) {
					fill(x, W - 3, z, x, W - 3, z, "stone");
					fill(x, W - 2, z, x, W, z, "water");
					fill(x, W + 1, z, x, W + 8, z, "air");
				} else {
					// murs du canal jusqu'au niveau des berges (pas de terre à nu au-dessus)
					int wallTop = Math.max(W + 2, top(x, z));
					fill(x, Math.max(0, Math.min(top(x, z) - 2, W - 3)), z, x, wallTop, z, x == x0 - 2 || x == x1 + 2 ? WALL : "prismarine_bricks");
					set(x, wallTop + 1, z, x == x0 - 1 || x == x1 + 1 ? slab("smooth_stone", false) : "air");
				}
			}
		}
	}

	/** Tour pagode : rez-de-chaussée à arcade, quatre étages jaunes à fenêtres rouges, cinq toits rouges, tête de requin. */
	void pagoda(int cx, int cz, int y) {
		int[][] tiers = {{13, 10, 7}, {10, 8, 5}, {9, 7, 5}, {7, 6, 5}, {5, 5, 4}};   // demi-largeur x, demi-profondeur z, hauteur
		int base = y + 1;
		// socle
		fill(cx - 15, y, cz - 12, cx + 15, y, cz + 13, "polished_andesite");
		for (int t = 0; t < tiers.length; t++) {
			int hw = tiers[t][0], hd = tiers[t][1], h = tiers[t][2];
			int x0 = cx - hw, x1 = cx + hw, z0 = cz - hd, z1 = cz + hd;
			int front = t == 0 ? z1 - 3 : z1;                       // rez-de-chaussée : façade en retrait derrière l'arcade
			for (int yy = base; yy < base + h; yy++)
				for (int z = z0; z <= front; z++)
					for (int x = x0; x <= x1; x++) {
						boolean wall = x == x0 || x == x1 || z == z0 || z == front;
						if (!wall) {
							set(x, yy, z, "air");
							continue;
						}
						boolean corner = (x == x0 || x == x1) && (z == z0 || z == front);
						String b = corner ? "cut_sandstone" : "smooth_sandstone";
						// fenêtres à cadre rouge
						int along = (z == z0 || z == front) ? x - cx : z - cz;
						int ry = yy - base;
						if (!corner && t > 0 && Math.floorMod(along, 3) == 0 && Math.abs(along) < (z == z0 || z == front ? hw : hd) - 1) {
							if (ry == 2 || ry == 3) b = "glass_pane";
							else if (ry == 1 || ry == 4) b = "red_terracotta";
						}
						if (t == 0 && z == front && Math.abs(x - cx) <= 1 && ry < 4) b = "air";   // porte
						if (t == 0 && z == front && Math.floorMod(x - cx, 4) == 2 && ry >= 1 && ry <= 3) b = ry == 1 ? "red_terracotta" : "glass_pane";
						set(x, yy, z, b);
					}
			// plancher
			fill(x0 + 1, base - 1, z0 + 1, x1 - 1, base - 1, front - 1, t == 0 ? "polished_andesite" : "spruce_planks");
			if (t == 0) {
				// arcade : cinq arches devant la façade (piliers de pierre, arcs)
				for (int x = x0; x <= x1; x++) {
					int k = Math.floorMod(x - x0, 5);
					for (int yy = base; yy < base + h; yy++) {
						int ry = yy - base;
						boolean pillar = k == 0;
						boolean arch = !pillar && ry >= 4 && (ry >= 5 || k == 1 || k == 4);
						if (pillar || arch) set(x, yy, z1, pillar ? "polished_andesite" : "stone_bricks");
						if (!pillar && ry == 4 && (k == 1 || k == 4)) set(x, yy, z1, stairs("stone_brick", k == 1 ? "east" : "west", true));
					}
					fill(x, base - 1, z1 - 2, x, base - 1, z1, "polished_andesite");
					fill(x, base + h - 1, z1 - 2, x, base + h - 1, z1 - 1, "smooth_sandstone");
				}
				// salle : trône d'Arlong et tapis
				fill(cx - 1, base - 1, z0 + 2, cx + 1, base - 1, front - 1, "red_wool");
				set(cx, base, z0 + 1, stairs("quartz", "north", false));
				set(cx - 1, base, z0 + 1, stairs("quartz", "east", false));
				set(cx + 1, base, z0 + 1, stairs("quartz", "west", false));
				set(cx - 3, base + 3, z0 + 1, "lantern[hanging=false,waterlogged=false]");
				set(cx + 3, base + 3, z0 + 1, "lantern[hanging=false,waterlogged=false]");
			}
			// échelle intérieure vers l'étage du dessus
			if (t < tiers.length - 1) {
				for (int yy = base; yy < base + h + 2; yy++) set(cx + hw - 2, yy, z0 + 1, "ladder[facing=south,waterlogged=false]");
			}
			// toit à l'avancée de deux rangs
			int ry0 = base + h;
			roofRing(cx, cz, hw + 2, hd + 2, ry0, false);
			roofRing(cx, cz, hw + 1, hd + 1, ry0 + 1, true);
			int nhw = t + 1 < tiers.length ? tiers[t + 1][0] : 3, nhd = t + 1 < tiers.length ? tiers[t + 1][1] : 3;
			fill(cx - hw, ry0 + 1, cz - hd, cx + hw, ry0 + 1, cz + hd, ROOF_FULL);
			fill(cx - hw + 1, ry0 + 1, cz - hd + 1, cx + hw - 1, ry0 + 1, cz + hd - 1, "spruce_planks");
			if (t + 1 < tiers.length) {
				// balcon : garde-fou sur le rebord du toit
				for (int x = cx - hw; x <= cx + hw; x++)
					for (int z = cz - hd; z <= cz + hd; z++)
						if ((x == cx - hw || x == cx + hw || z == cz - hd || z == cz + hd) && (Math.abs(x - cx) > nhw || Math.abs(z - cz) > nhd))
							set(x, ry0 + 2, z, "spruce_fence");
			}
			base = ry0 + 2;
		}
		sharkHead(cx, base, cz, 4, true);
	}

	/** Anneau de toit (tuiles rouges en escalier vers l'extérieur) ; inner : rang supérieur. */
	void roofRing(int cx, int cz, int hw, int hd, int y, boolean inner) {
		for (int x = cx - hw; x <= cx + hw; x++) {
			set(x, y, cz - hd, stairs(ROOF, "south", false));
			set(x, y, cz + hd, stairs(ROOF, "north", false));
		}
		for (int z = cz - hd + 1; z <= cz + hd - 1; z++) {
			set(cx - hw, y, z, stairs(ROOF, "east", false));
			set(cx + hw, y, z, stairs(ROOF, "west", false));
		}
		for (int[] c : new int[][] {{-1, -1}, {1, -1}, {-1, 1}, {1, 1}}) set(cx + c[0] * hw, y, cz + c[1] * hd, slab(ROOF, false));
		if (!inner) {
			// dessous des avancées
			for (int x = cx - hw + 1; x <= cx + hw - 1; x++) {
				set(x, y - 1, cz - hd + 1, stairs(ROOF, "north", true));
				set(x, y - 1, cz + hd - 1, stairs(ROOF, "south", true));
			}
		}
	}

	/** Tête de requin gueule ouverte (vers le sud) sur un socle de rayon r ; big : celle de la tour. */
	void sharkHead(int cx, int y, int cz, int r, boolean big) {
		int h = big ? 11 : 5;
		for (int yy = 0; yy < h; yy++) {
			double rr = r * Math.sqrt(Math.max(0, 1 - Math.pow((double) yy / h, 1.6))) + 0.4;
			for (int x = cx - r; x <= cx + r; x++)
				for (int z = cz - r; z <= cz + r; z++) {
					double d = Math.hypot(x - cx, (z - cz) * 1.1);
					if (d > rr) continue;
					String b = "light_gray_concrete";
					if (z > cz && d > rr - 1.2) {
						// face avant : gueule ouverte (ovale noir), dents blanches en bordure, yeux
						double mx = (x - cx) / (r * 0.75), my = (yy - h * 0.38) / (h * 0.3);
						double m = mx * mx + my * my;
						if (m < 0.75) b = "black_concrete";
						else if (m < 1.15) b = (x + yy) % 2 == 0 ? "white_concrete" : "black_concrete";
						if (yy == (int) (h * 0.75) && Math.abs(Math.abs(x - cx) - Math.max(1, r / 2)) < 0.5) b = "black_concrete";
					} else if (yy < h / 3 && z > cz) b = "white_concrete";
					else if (hash(x, yy, z) < 0.15) b = "light_blue_terracotta";
					set(x, y + yy, z, b);
				}
		}
		if (big) {
			// pavillon des pirates d'Arlong
			fill(cx, y + h, cz, cx, y + h + 5, cz, "spruce_fence");
			fill(cx + 1, y + h + 3, cz, cx + 3, y + h + 5, cz, "red_wool");
			set(cx + 2, y + h + 4, cz, "black_wool");
		}
	}

	/** Kiosque : socle de pierre à frise, garde-fou, poteaux blancs, toit rouge pyramidal, petite tête de requin. */
	void kiosk(int cx, int cz, int y) {
		int r = 4;
		stoneWall(cx - r, cz - r, cx + r, cz + r, y - 6, y + 2, false);
		for (int x = cx - r; x <= cx + r; x++)
			for (int z = cz - r; z <= cz + r; z++) {
				set(x, y + 3, z, "smooth_stone");
				fill(x, y + 4, z, x, y + 12, z, "air");
				if (x == cx - r || x == cx + r || z == cz - r || z == cz + r) set(x, y + 4, z, "spruce_fence");
			}
		for (int[] c : new int[][] {{-3, -3}, {3, -3}, {-3, 3}, {3, 3}}) fill(cx + c[0], y + 4, cz + c[1], cx + c[0], y + 7, cz + c[1], "stripped_birch_log[axis=y]");
		for (int k = 0; k <= 3; k++) roofRing(cx, cz, 4 - k, 4 - k, y + 8 + k, k > 0);
		fill(cx - 3, y + 8, cz - 3, cx + 3, y + 8, cz + 3, ROOF_FULL);
		set(cx, y + 7, cz, "lantern[hanging=true,waterlogged=false]");
		sharkHead(cx, y + 12, cz, 2, false);
	}

	/** Porte latérale (mur est) vers le chemin du village : arche, double porte, marches. */
	void sideGate(int x, int z, int y) {
		for (int dz = -2; dz <= 2; dz++)
			for (int yy = y + 1; yy <= y + 5; yy++)
				for (int dx = -4; dx <= 0; dx++) set(x + dx, yy, z + dz, Math.abs(dz) == 2 || yy == y + 5 ? "polished_andesite" : "air");
		for (int dx = -4; dx <= 0; dx++) for (int dz = -1; dz <= 1; dz++) set(x + dx, y, z + dz, "polished_andesite");
		for (int dz = -1; dz <= 1; dz += 2) {
			String hinge = dz < 0 ? "left" : "right";
			set(x - 2, y + 1, z + dz, "spruce_door[facing=east,half=lower,hinge=" + hinge + ",open=true,powered=false]");
			set(x - 2, y + 2, z + dz, "spruce_door[facing=east,half=upper,hinge=" + hinge + ",open=true,powered=false]");
		}
		// marches jusqu'au sol, dehors
		for (int k = 1; k <= 6; k++) {
			int gx = x + k, gy = y - k + 1;
			if (gy <= top(gx, z)) break;
			for (int dz = -1; dz <= 1; dz++) {
				set(gx, gy, z + dz, stairs("stone_brick", "west", false));
				fill(gx, Math.max(0, top(gx, z + dz)), z + dz, gx, gy - 1, z + dz, "stone_bricks");
			}
		}
	}

	// =================================================================================================== village

	void path(int[][] pts, int width) {
		for (int i = 0; i + 1 < pts.length; i++) {
			int ax = pts[i][0], az = pts[i][1], bx = pts[i + 1][0], bz = pts[i + 1][1];
			int n = Math.max(Math.abs(bx - ax), Math.abs(bz - az));
			for (int k = 0; k <= n; k++) {
				int x = ax + (bx - ax) * k / Math.max(1, n), z = az + (bz - az) * k / Math.max(1, n);
				for (int dx = -width; dx <= width; dx++)
					for (int dz = -width; dz <= width; dz++) {
						int px = x + dx, pz = z + dz;
						if (!land(px, pz) || dx * dx + dz * dz > width * width + 1) continue;
						int t = top(px, pz);
						String cur = get(px, t, pz);
						if (!cur.startsWith("minecraft:grass_block") && !cur.equals("minecraft:sand") && !cur.equals("minecraft:dirt")) continue;
						set(px, t, pz, hash(px, 9, pz) < 0.15 ? "coarse_dirt" : "dirt_path");
						if (air(px, t + 1, pz)) set(px, t + 1, pz, "air");
						reserved[pz * N + px] = true;
					}
			}
		}
	}

	record House(int x, int z, int w, int d, int floors, String roof, String facing) {}

	/** Maison de Cocoyashi : soubassement de pierre, murs blancs à colombages, fenêtres, porte, toit de couleur. */
	void house(House h) {
		int x0 = h.x - h.w / 2, x1 = x0 + h.w - 1, z0 = h.z - h.d / 2, z1 = z0 + h.d - 1;
		int y = Integer.MIN_VALUE;
		for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) y = Math.max(y, top(x, z));
		reserve(x0 - 2, z0 - 2, x1 + 2, z1 + 2);
		// fondations jusqu'au sol, plancher
		for (int x = x0 - 1; x <= x1 + 1; x++)
			for (int z = z0 - 1; z <= z1 + 1; z++) {
				fill(x, Math.max(0, top(x, z) - 1), z, x, y, z, x == x0 - 1 || x == x1 + 1 || z == z0 - 1 || z == z1 + 1 ? "cobblestone" : "spruce_planks");
				fill(x, y + 1, z, x, y + 4 * h.floors + 8, z, "air");
			}
		int wallTop = y + 4 * h.floors;
		for (int yy = y + 1; yy <= wallTop; yy++)
			for (int x = x0; x <= x1; x++)
				for (int z = z0; z <= z1; z++) {
					boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
					if (!edge) {
						if ((yy - y) % 4 == 0) set(x, yy, z, "spruce_planks");   // plancher d'étage
						continue;
					}
					boolean corner = (x == x0 || x == x1) && (z == z0 || z == z1);
					int ry = (yy - y - 1) % 4;
					String b = corner ? "stripped_spruce_log[axis=y]" : (ry == 3 ? "stripped_spruce_log[axis=" + (z == z0 || z == z1 ? "x" : "z") + "]" : "calcite");
					int along = (z == z0 || z == z1) ? x - x0 : z - z0;
					int len = (z == z0 || z == z1) ? h.w : h.d;
					if (!corner && ry >= 1 && ry <= 2 && along % 3 == 2 && along < len - 1) b = "glass_pane";
					set(x, yy, z, b);
				}
		// porte
		int dx = 0, dz = 0, ddx = 0, ddz = 0;
		switch (h.facing) {
			case "south" -> { dx = h.x; dz = z1; ddz = 1; }
			case "north" -> { dx = h.x; dz = z0; ddz = -1; }
			case "east" -> { dx = x1; dz = h.z; ddx = 1; }
			default -> { dx = x0; dz = h.z; ddx = -1; }
		}
		set(dx, y + 1, dz, "spruce_door[facing=" + h.facing + ",half=lower,hinge=left,open=false,powered=false]");
		set(dx, y + 2, dz, "spruce_door[facing=" + h.facing + ",half=upper,hinge=left,open=false,powered=false]");
		set(dx + ddx, y, dz + ddz, slab("spruce", false));
		set(dx + ddx + (ddz != 0 ? 1 : 0), y + 3, dz + ddz + (ddx != 0 ? 1 : 0), "lantern[hanging=false,waterlogged=false]");
		// toit en croupe de la couleur de la maison, débord d'un bloc
		int k = 0;
		for (int hw = h.w / 2 + 1, hd = h.d / 2 + 1; hw >= 1 && hd >= 1; hw--, hd--, k++) {
			int cx = x0 + h.w / 2, cz = z0 + h.d / 2;
			int ax0 = cx - hw, ax1 = x0 + h.w - 1 - (h.w / 2) + hw, az0 = cz - hd, az1 = z0 + h.d - 1 - (h.d / 2) + hd;
			for (int x = ax0; x <= ax1; x++) {
				set(x, wallTop + 1 + k, az0, stairs(h.roof, "south", false));
				set(x, wallTop + 1 + k, az1, stairs(h.roof, "north", false));
			}
			for (int z = az0 + 1; z <= az1 - 1; z++) {
				set(ax0, wallTop + 1 + k, z, stairs(h.roof, "east", false));
				set(ax1, wallTop + 1 + k, z, stairs(h.roof, "west", false));
			}
			if (ax1 - ax0 >= 2 && az1 - az0 >= 2) fill(ax0 + 1, wallTop + 1 + k, az0 + 1, ax1 - 1, wallTop + 1 + k, az1 - 1, roofBlock(h.roof));
			if (ax1 - ax0 < 2 || az1 - az0 < 2) {
				fill(ax0, wallTop + 1 + k, az0, ax1, wallTop + 1 + k, az1, slab(h.roof, false));
				break;
			}
		}
		// intérieur : quelques meubles
		set(x0 + 1, y + 1, z0 + 1, "barrel[facing=up,open=false]");
		set(x1 - 1, y + 1, z0 + 1, "crafting_table");
		set(x0 + 1, y + 1, z1 - 1, "potted_red_tulip");
		set(h.x, y + 3, h.z, "lantern[hanging=true,waterlogged=false]");
	}

	static String roofBlock(String roof) {
		return switch (roof) {
			case "mangrove" -> "mangrove_planks";
			case "cherry" -> "cherry_planks";
			case "warped" -> "warped_planks";
			case "dark_prismarine" -> "dark_prismarine";
			default -> roof + "_planks";
		};
	}

	void village() {
		// chemins : ponton -> place -> mandarineraie ; place -> porte d'Arlong Park
		path(new int[][] {{203, 214}, {200, 196}, {192, 178}, {190, 166}, {196, 140}, {204, 118}, {210, 100}}, 1);
		path(new int[][] {{190, 166}, {170, 168}, {150, 168}, {137, 168}}, 1);
		path(new int[][] {{190, 166}, {222, 156}, {232, 150}}, 1);
		// place et puits
		for (int x = 184; x <= 196; x++)
			for (int z = 160; z <= 172; z++)
				if (Math.hypot(x - 190, z - 166) <= 6.2 && land(x, z)) {
					set(x, top(x, z), z, (x + z) % 3 == 0 ? "cobblestone" : "stone_bricks");
					reserved[z * N + x] = true;
				}
		int wy = top(190, 166);
		for (int x = 189; x <= 191; x++)
			for (int z = 165; z <= 167; z++) {
				boolean c = x == 190 && z == 166;
				set(x, wy + 1, z, c ? "water" : "cobblestone_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]");
				if (!c) set(x, wy, z, "cobblestone");
			}
		set(190, wy, 166, "water");
		for (int[] c : new int[][] {{189, 165}, {191, 165}, {189, 167}, {191, 167}}) fill(c[0], wy + 2, c[1], c[0], wy + 3, c[1], "spruce_fence");
		for (int x = 189; x <= 191; x++) for (int z = 165; z <= 167; z++) set(x, wy + 4, z, slab("spruce", false));
		// maisons (toits : rouge, bleu, vert, rose)
		House[] houses = {
				new House(166, 128, 9, 7, 1, "mangrove", "south"), new House(181, 124, 9, 9, 2, "dark_prismarine", "south"),
				new House(198, 128, 7, 7, 1, "warped", "west"), new House(216, 136, 9, 7, 2, "cherry", "west"),
				new House(168, 150, 11, 9, 2, "mangrove", "east"), new House(205, 152, 9, 7, 1, "dark_prismarine", "west"),
				new House(220, 168, 7, 7, 1, "mangrove", "west"), new House(168, 184, 9, 9, 2, "warped", "east"),
				new House(184, 192, 7, 7, 1, "cherry", "north"), new House(212, 184, 9, 7, 2, "dark_prismarine", "west"),
				new House(156, 200, 7, 7, 1, "dark_prismarine", "north"), new House(224, 196, 7, 7, 1, "warped", "north")};
		for (House h : houses) if (land(h.x - h.w / 2, h.z - h.d / 2) && land(h.x + h.w / 2, h.z + h.d / 2)) house(h);
		windmill(234, 146);
		pier(203, 214);
	}

	/** Moulin à vent : socle de pierre, tour blanche, toit conique, ailes de toile tournées vers l'ouest. */
	void windmill(int cx, int cz) {
		int y = top(cx, cz);
		if (y <= W) return;
		reserve(cx - 6, cz - 6, cx + 6, cz + 6);
		for (int x = cx - 3; x <= cx + 3; x++)
			for (int z = cz - 3; z <= cz + 3; z++) {
				fill(x, Math.max(0, top(x, z) - 1), z, x, y, z, "cobblestone");
				fill(x, y + 1, z, x, y + 22, z, "air");
			}
		for (int yy = y + 1; yy <= y + 13; yy++) {
			double r = 3.2 - (yy - y) * 0.08;
			for (int x = cx - 3; x <= cx + 3; x++)
				for (int z = cz - 3; z <= cz + 3; z++) {
					double d = Math.hypot(x - cx, z - cz);
					if (d <= r && d > r - 1.1) set(x, yy, z, yy - y <= 2 ? "cobblestone" : ((yy - y) % 5 == 0 ? "stripped_spruce_log[axis=y]" : "calcite"));
				}
		}
		set(cx - 3, y + 1, cz, "spruce_door[facing=west,half=lower,hinge=left,open=false,powered=false]");
		set(cx - 3, y + 2, cz, "spruce_door[facing=west,half=upper,hinge=left,open=false,powered=false]");
		for (int k = 0; k <= 4; k++)
			for (int x = cx - 4 + k; x <= cx + 4 - k; x++)
				for (int z = cz - 4 + k; z <= cz + 4 - k; z++)
					if (Math.hypot(x - cx, z - cz) <= 4.2 - k) set(x, y + 14 + k, z, "spruce_planks");
		// moyeu et ailes (croix de toile sur des bras de bois), face à l'ouest
		int hx = cx - 4, hy = y + 11;
		set(hx, hy, cz, "spruce_log[axis=x]");
		for (int k = 1; k <= 9; k++) {
			set(hx - 1, hy + k, cz, "spruce_fence");
			set(hx - 1, hy - k, cz, k <= 10 && hy - k > y ? "spruce_fence" : "air");
			set(hx - 1, hy, cz + k, "spruce_fence");
			set(hx - 1, hy, cz - k, "spruce_fence");
			if (k >= 3) {
				set(hx - 1, hy + k, cz + 1, "white_wool");
				set(hx - 1, hy + k, cz + 2, "white_wool");
				if (hy - k > y) set(hx - 1, hy - k, cz - 1, "white_wool");
				if (hy - k > y) set(hx - 1, hy - k, cz - 2, "white_wool");
				set(hx - 1, hy - 1, cz + k, "white_wool");
				set(hx - 1, hy - 2, cz + k, "white_wool");
				set(hx - 1, hy + 1, cz - k, "white_wool");
				set(hx - 1, hy + 2, cz - k, "white_wool");
			}
		}
	}

	/** Ponton de bois qui part de la plage vers le sud, sur pilotis. */
	void pier(int cx, int z0) {
		int z = z0;
		while (z < N - 6 && land(cx, z)) z++;
		int start = z - 6;
		for (int zz = start; zz <= Math.min(N - 6, z + 28); zz++) {
			for (int x = cx - 1; x <= cx + 1; x++) {
				set(x, W + 2, zz, "spruce_planks");
				fill(x, W + 3, zz, x, W + 8, zz, "air");
				reserved[zz * N + x] = true;
			}
			if ((zz - start) % 4 == 0) {
				for (int x : new int[] {cx - 2, cx + 2}) {
					fill(x, 0, zz, x, W + 3, zz, "spruce_log[axis=y]");
					if ((zz - start) % 8 == 0) set(x, W + 4, zz, "lantern[hanging=false,waterlogged=false]");
				}
			}
		}
		// petite barque amarrée
		int bz = Math.min(N - 10, z + 18);
		for (int dz = -3; dz <= 3; dz++) {
			int half = Math.abs(dz) == 3 ? 0 : 1;
			for (int dx = -half; dx <= half; dx++) set(cx + 4 + dx, W + 1, bz + dz, Math.abs(dx) == half || Math.abs(dz) == 3 ? "spruce_planks" : "air");
			set(cx + 4, W, bz + dz, "spruce_planks");
		}
	}

	// =================================================================================================== mandarineraie

	void orchard() {
		int cx = 212, cz = 80;
		int y = top(cx, cz);
		// maison de Bellemère
		house(new House(cx - 6, cz + 2, 7, 7, 1, "warped", "south"));
		// mandariniers et clôture
		int fence = 15;
		for (int a = 0; a < 360; a++) {
			int x = cx + (int) Math.round(fence * Math.cos(Math.toRadians(a))), z = cz + (int) Math.round(fence * Math.sin(Math.toRadians(a)));
			if (!land(x, z) || reserved[z * N + x]) continue;
			if (a >= 100 && a <= 110) continue;                     // entrée (côté du chemin)
			set(x, top(x, z) + 1, z, "oak_fence");
		}
		for (int i = 0; i < 14; i++) {
			double ang = i * 2.4, rad = 5 + (i % 4) * 2.4;
			int tx = cx + 3 + (int) Math.round(rad * Math.cos(ang)), tz = cz - 2 + (int) Math.round(rad * Math.sin(ang));
			if (!land(tx, tz) || reserved[tz * N + tx]) continue;
			tangerine(tx, tz);
		}
	}

	void tangerine(int x, int z) {
		int y = top(x, z) + 1;
		fill(x, y, z, x, y + 2, z, "oak_log[axis=y]");
		for (int dx = -2; dx <= 2; dx++)
			for (int dz = -2; dz <= 2; dz++)
				for (int dy = 2; dy <= 4; dy++) {
					double d = Math.hypot(dx, dz) + Math.abs(dy - 3) * 0.8;
					if (d > 2.6 || !air(x + dx, y + dy, z + dz)) continue;
					boolean fruit = d > 1.6 && hash(x + dx, y + dy, z + dz) < 0.22;
					set(x + dx, y + dy, z + dz, fruit ? "shroomlight" : leaves("oak"));
				}
		reserved[z * N + x] = true;
	}

	// =================================================================================================== nature

	/** Palmier : tronc incliné, palmes qui retombent, noix de coco. */
	void palm(int x, int z, int y, int h) {
		if (!in(x, y, z)) return;
		int lx = hash(x, 5, z) < 0.5 ? 1 : -1, lz = hash(x, 6, z) < 0.5 ? 1 : -1;
		boolean leanX = hash(x, 7, z) < 0.5;
		int px = x, pz = z;
		for (int k = 0; k < h; k++) {
			if (k > 2 && k % 3 == 0) {
				if (leanX) px += lx;
				else pz += lz;
			}
			set(px, y + k, pz, "jungle_log[axis=y]");
		}
		int ty = y + h;
		set(px, ty, pz, leaves("jungle"));
		int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}};
		for (int[] d : dirs) {
			int len = (d[0] != 0 && d[1] != 0) ? 3 : 4;
			for (int k = 1; k <= len; k++) {
				int dy = k <= 2 ? 0 : -(k - 2);
				set(px + d[0] * k, ty + dy, pz + d[1] * k, leaves("jungle"));
			}
		}
		set(px, ty + 1, pz, leaves("jungle"));
		// noix de coco (cabosses accrochées au haut du tronc)
		set(px + 1, ty - 1, pz, "cocoa[age=2,facing=west]");
		set(px - 1, ty - 1, pz, "cocoa[age=2,facing=east]");
	}

	/** Arbre feuillu (collines) : tronc, branches, houppier arrondi. */
	void tree(int x, int z, int y) {
		int h = 5 + (int) (hash(x, 8, z) * 4);
		String log = hash(x, 9, z) < 0.5 ? "jungle" : "oak";
		fill(x, y, z, x, y + h, z, log + "_log[axis=y]");
		double r = 2.6 + hash(x, 10, z) * 1.6;
		for (int dx = -4; dx <= 4; dx++)
			for (int dz = -4; dz <= 4; dz++)
				for (int dy = -2; dy <= 2; dy++) {
					double d = Math.hypot(dx, dz) / r + Math.abs(dy) / 2.2;
					if (d <= 1 && air(x + dx, y + h + dy, z + dz)) set(x + dx, y + h + dy, z + dz, leaves(log));
				}
	}

	void rock(int x, int z) {
		int y = top(x, z);
		double r = 1.2 + hash(x, 11, z) * 1.8;
		for (int dx = -3; dx <= 3; dx++)
			for (int dz = -3; dz <= 3; dz++)
				for (int dy = 0; dy <= 3; dy++)
					if (Math.hypot(dx, dz) + dy * 0.9 <= r) set(x + dx, y + dy, z + dz, hash(x + dx, dy, z + dz) < 0.5 ? "stone" : "andesite");
	}

	void nature() {
		for (int z = 4; z < N - 4; z++)
			for (int x = 4; x < N - 4; x++) {
				int t = top(x, z);
				if (t <= W || reserved[z * N + x]) continue;
				String s = get(x, t, z);
				double r = hash(x, 12, z);
				boolean beach = s.equals("minecraft:sand");
				boolean grass = s.startsWith("minecraft:grass_block");
				if (beach && r < 0.006) palm(x, z, t + 1, 6 + (int) (hash(x, 13, z) * 4));
				else if (beach && r > 0.997) rock(x, z);
				else if (grass) {
					boolean hill = t >= W + 9;
					if (hill && r < 0.018) tree(x, z, t + 1);
					else if (!hill && r < 0.006) palm(x, z, t + 1, 7 + (int) (hash(x, 14, z) * 4));
					else if (!hill && r > 0.994) tree(x, z, t + 1);
					else if (r > 0.9 && r < 0.93 && air(x, t + 1, z)) set(x, t + 1, z, "short_grass");
					else if (r > 0.93 && r < 0.935 && air(x, t + 1, z)) set(x, t + 1, z, hash(x, 15, z) < 0.5 ? "poppy" : "dandelion");
					else if (r > 0.94 && r < 0.944 && air(x, t + 1, z)) set(x, t + 1, z, leaves("oak"));   // buisson
				}
			}
	}

	// =================================================================================================== connexions

	static boolean fenceLike(String s) {
		return s.contains("_fence") && !s.contains("gate");
	}

	static boolean paneLike(String s) {
		return s.contains("glass_pane") || s.contains("iron_bars");
	}

	static boolean solid(String s) {
		if (s.equals("minecraft:air") || s.equals("minecraft:water")) return false;
		for (String k : new String[] {"stairs", "slab", "fence", "pane", "bars", "door", "lantern", "leaves", "ladder", "cocoa", "grass", "poppy",
				"dandelion", "potted", "wall[", "barrel", "carpet", "torch", "flower"}) {
			if (s.contains(k) && !s.contains("grass_block")) return false;
		}
		return true;
	}

	/** Barrières et vitres : liaisons calculées (le jeu ne met pas à jour les voisins pendant la génération). */
	void connect() {
		String[] dn = {"north", "east", "south", "west"};
		int[][] dd = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
		for (int y = 0; y < H; y++)
			for (int z = 0; z < N; z++)
				for (int x = 0; x < N; x++) {
					String s = get(x, y, z);
					boolean f = fenceLike(s), p = paneLike(s);
					if (!f && !p) continue;
					String base = s.contains("[") ? s.substring(0, s.indexOf('[')) : s;
					StringBuilder b = new StringBuilder(base).append('[');
					for (int i = 0; i < 4; i++) {
						String n = get(x + dd[i][0], y, z + dd[i][1]);
						boolean c = solid(n) || (f ? fenceLike(n) || n.contains("fence_gate") : paneLike(n));
						b.append(dn[i]).append('=').append(c).append(',');
					}
					b.append("waterlogged=false]");
					set(x, y, z, b.toString());
				}
	}

	// =================================================================================================== écriture

	void write() throws Exception {
		int T = N / 16;
		ByteArrayOutputStream bo = new ByteArrayOutputStream();
		DataOutputStream out = new DataOutputStream(bo);
		out.writeBytes("MPSK");
		out.writeInt(2);
		out.writeInt(T);
		out.writeInt(T);
		out.writeInt(0);
		out.writeInt(H);
		out.writeInt(pal.size());
		for (String s : pal) out.writeUTF(s);
		short water = id("minecraft:water"), airId = 0;
		int used = 0;
		for (int tz = 0; tz < T; tz++)
			for (int tx = 0; tx < T; tx++) {
				boolean any = false;
				byte[] raw = new byte[16 * 16 * H * 2];
				for (int y = 0; y < H; y++)
					for (int z = 0; z < 16; z++)
						for (int x = 0; x < 16; x++) {
							short v = vox[(y * N + tz * 16 + z) * N + tx * 16 + x];
							if (v != water && v != airId) any = true;
							int i = ((y * 16 + z) * 16 + x) * 2;
							raw[i] = (byte) (v >> 8);
							raw[i + 1] = (byte) v;
						}
				if (!any) {
					out.writeInt(0);
					continue;
				}
				ByteArrayOutputStream c = new ByteArrayOutputStream();
				try (DeflaterOutputStream d = new DeflaterOutputStream(c, new Deflater(9))) {
					d.write(raw);
				}
				out.writeInt(c.size());
				out.write(c.toByteArray());
				used++;
			}
		out.flush();
		Files.createDirectories(OUT.getParent());
		Files.write(OUT, bo.toByteArray());
		System.out.printf("Arlong Park : %d x %d chunks (%d non vides), %d blocs de haut, %d états de blocs, %d Ko -> %s%n", T, T, used, H,
				pal.size(), bo.size() / 1024, OUT);
	}

	/** Vue de dessus (couleur du bloc le plus haut, ombrage selon la hauteur). */
	void preview(Path png) throws Exception {
		BufferedImage img = new BufferedImage(N * 3, N * 3, BufferedImage.TYPE_INT_RGB);
		for (int z = 0; z < N; z++)
			for (int x = 0; x < N; x++) {
				int y = H - 1;
				while (y > 0 && get(x, y, z).equals("minecraft:air")) y--;
				int c = color(get(x, y, z));
				double sh = 0.75 + 0.5 * (y - W) / 50.0;
				int rr = Math.min(255, (int) (((c >> 16) & 255) * sh)), gg = Math.min(255, (int) (((c >> 8) & 255) * sh)), bb = Math.min(255, (int) ((c & 255) * sh));
				for (int k = 0; k < 9; k++) img.setRGB(x * 3 + k % 3, z * 3 + k / 3, rr << 16 | gg << 8 | bb);
			}
		ImageIO.write(img, "png", png.toFile());
	}

	static int color(String s) {
		String n = s.replace("minecraft:", "");
		if (n.contains("[")) n = n.substring(0, n.indexOf('['));
		if (n.equals("water")) return 0x2F6FD8;
		if (n.startsWith("grass_block") || n.equals("short_grass")) return 0x5DA03A;
		if (n.contains("leaves")) return n.startsWith("jungle") ? 0x3E8C2A : 0x4E9A34;
		if (n.equals("sand")) return 0xE2D59A;
		if (n.contains("mangrove") || n.equals("red_terracotta")) return 0xA83838;
		if (n.contains("cherry")) return 0xE8A0B0;
		if (n.contains("warped")) return 0x2E8C7C;
		if (n.contains("prismarine")) return 0x2E5C70;
		if (n.contains("sandstone")) return 0xE6DCA6;
		if (n.equals("dirt_path") || n.equals("coarse_dirt")) return 0xA88A54;
		if (n.contains("concrete") && n.startsWith("light_gray")) return 0xC0C4C8;
		if (n.contains("yellow")) return 0xD8A830;
		if (n.contains("brick") && !n.contains("stone")) return 0x9C4A3A;
		if (n.contains("spruce") || n.contains("oak") || n.contains("jungle_log")) return 0x6E4E2E;
		if (n.equals("shroomlight")) return 0xF09A40;
		if (n.equals("calcite")) return 0xE8E8E2;
		if (n.contains("wool")) return 0xF0F0F0;
		return 0x8C8C8C;
	}

	public static void main(String[] args) throws Exception {
		MakeArlongPark m = new MakeArlongPark();
		m.terrain();
		m.arlongPark();
		m.village();
		m.orchard();
		m.nature();
		m.connect();
		m.write();
		if (args.length > 0) m.preview(Path.of(args[0]));
	}
}
