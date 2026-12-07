import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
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
 * Île de Shells Town (East Blue, base de la Marine du capitaine Morgan) : construit toute l'île bloc par bloc et l'écrit
 * au format des îles pré-construites du mod (minepiece/structures/shells_town.bin : palette + une colonne de chunk
 * compressée par tuile 16 x 16, indices sur 16 bits). Le jeu la pose chunk par chunk en pleine mer (ShellsTownFeature).
 *
 *   java tools/MakeShellsTown.java [aperçu.png]        (depuis la racine du projet)
 *
 * D'après les images officielles (tools/shells_town/reference) :
 *  - la base de la Marine au sommet de la colline : deux tours coniques évasées, blanc bleuté à rayures bleu-gris,
 *    la grande avec « MARINE » et la mouette, balcon, tourelle, drapeau et canons ; la petite avec son gros canon ;
 *    bâtiments carrés blancs à toits plats et canons ; grand mur d'enceinte avec le portail « MARINE » à la mouette et
 *    deux petites portes ; grande cour en terre battue (poteau de Zoro, mât du drapeau) ;
 *  - la ville en terrasses sur la pente : avenue droite du port au portail qui finit en grand escalier, rues en
 *    terrasses autour de la colline reliées par des ruelles à marches, maisons blanches aux toits rouges, verts, jaunes
 *    et bruns, marché à étals et auvents rayés, restaurant de Rika sur l'avenue ;
 *  - le port au nord (quais, pontons, phare sur le cap est), falaises rocheuses autour de l'île, bois derrière la base.
 *
 * Repère du fichier : x d'ouest en est, z du nord au sud, y = 0 au fond ; eau jusqu'à y = W (niveau de la mer - 1).
 * Points utilisés par les quêtes (quest/StoryPlaces) et gardés : Rika sur l'avenue (133, 16, 118) ; cour de la base au
 * sol y = 30 (Morgan 133, 31, 182 ; soldats 100/170, 31, 190 ; 162, 31, 172 ; 133, 31, 210) ; centre (136, 152).
 */
public class MakeShellsTown {
	static final Path ROOT = Path.of(System.getProperty("user.dir"));
	static final Path OUT = ROOT.resolve("src/main/resources/minepiece/structures/shells_town.bin");
	/** Taille de l'île en blocs (17 x 19 chunks), hauteur stockée, dernière couche d'eau. */
	static final int NX = 272, NZ = 304, H = 112, W = 5;
	/** Hauteurs (bloc du dessus) : quai, plateau de la base, terrasses de la ville. */
	static final int Q = W + 2, B = 30, L1 = 19, L2 = 14, L3 = 10;
	/** Plateau de la base (rectangle) : la ville est en terrasses autour, à distance (Tchebychev) croissante. */
	static final int PX0 = 80, PX1 = 188, PZ0 = 150, PZ1 = 268;
	/** Avenue du port au portail. */
	static final int AX0 = 129, AX1 = 137, AC = 133;
	/** Fin des rangées de maisons sur les côtés est et ouest (au-delà : nature). */
	static final int SIDE_END = 240;
	/** Mur d'enceinte (faces extérieures) et portail. */
	static final int WX0 = 84, WX1 = 184, WZ0 = 158, WZ1 = 264, WTOP = B + 10;
	static final int GX0 = 119, GX1 = 147, GTOP = B + 15;
	/** Tours : grande (à gauche vue de la ville = à l'est), petite (à l'ouest). */
	static final int T1X = 152, T1Z = 238, T1Y = B + 62;
	static final double T1RB = 20, T1RT = 8;
	static final int T2X = 110, T2Z = 242, T2Y = B + 42;
	static final double T2RB = 15, T2RT = 6.5;

	final short[] vox = new short[NX * NZ * H];
	final List<String> pal = new ArrayList<>();
	final Map<String, Short> ids = new HashMap<>();
	final boolean[] occupied = new boolean[NX * NZ];
	final int[] ground = new int[NX * NZ];
	final boolean[] isLand = new boolean[NX * NZ];

	MakeShellsTown() {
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
		return x >= 0 && z >= 0 && y >= 0 && x < NX && z < NZ && y < H;
	}

	static boolean inXZ(int x, int z) {
		return x >= 0 && z >= 0 && x < NX && z < NZ;
	}

	void set(int x, int y, int z, String b) {
		if (in(x, y, z)) vox[(y * NZ + z) * NX + x] = id(b.contains(":") ? b : "minecraft:" + b);
	}

	String get(int x, int y, int z) {
		return in(x, y, z) ? pal.get(vox[(y * NZ + z) * NX + x]) : "minecraft:air";
	}

	boolean air(int x, int y, int z) {
		String s = get(x, y, z);
		return s.equals("minecraft:air") || s.equals("minecraft:water");
	}

	boolean empty(int x, int y, int z) {
		return get(x, y, z).equals("minecraft:air");
	}

	void fill(int x0, int y0, int z0, int x1, int y1, int z1, String b) {
		for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++)
			for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++)
				for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++) set(x, y, z, b);
	}

	int top(int x, int z) {
		return inXZ(x, z) ? ground[z * NX + x] : -1;
	}

	boolean land(int x, int z) {
		return inXZ(x, z) && isLand[z * NX + x];
	}

	boolean occ(int x, int z) {
		return !inXZ(x, z) || occupied[z * NX + x];
	}

	void occupy(int x0, int z0, int x1, int z1) {
		for (int z = Math.max(0, Math.min(z0, z1)); z <= Math.min(NZ - 1, Math.max(z0, z1)); z++)
			for (int x = Math.max(0, Math.min(x0, x1)); x <= Math.min(NX - 1, Math.max(x0, x1)); x++) occupied[z * NX + x] = true;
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

	static String door(String wood, String facing, boolean upper, boolean right) {
		return wood + "_door[facing=" + facing + ",half=" + (upper ? "upper" : "lower") + ",hinge=" + (right ? "right" : "left") + ",open=false,powered=false]";
	}

	static String trapdoor(String wood, String facing, boolean open) {
		return wood + "_trapdoor[facing=" + facing + ",half=bottom,open=" + open + ",powered=false,waterlogged=false]";
	}

	static final String LANTERN = "lantern[hanging=false,waterlogged=false]";
	static final String HANGING = "lantern[hanging=true,waterlogged=false]";
	static final String GRASS = "grass_block[snowy=false]";
	/** Bleu de la Marine : lettres, mouettes (portail, grande tour). */
	static final String MARINE_BLUE = "blue_concrete";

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

	static final String[] DIRS = {"north", "east", "south", "west"};
	static final int[][] DD = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

	static String opposite(String f) {
		return switch (f) {
			case "north" -> "south";
			case "south" -> "north";
			case "east" -> "west";
			default -> "east";
		};
	}

	static String facing(char side) {
		return switch (side) {
			case 'N' -> "north";
			case 'S' -> "south";
			case 'W' -> "west";
			default -> "east";
		};
	}

	static int[] normal(char side) {
		return switch (side) {
			case 'N' -> new int[] {0, -1};
			case 'S' -> new int[] {0, 1};
			case 'W' -> new int[] {-1, 0};
			default -> new int[] {1, 0};
		};
	}

	/** Case de façade : côté (N, S, E, O), position le long du côté -> x, z. */
	static int[] cell(char side, int a, int x0, int z0, int x1, int z1) {
		return switch (side) {
			case 'N' -> new int[] {x0 + a, z0};
			case 'S' -> new int[] {x0 + a, z1};
			case 'W' -> new int[] {x0, z0 + a};
			default -> new int[] {x1, z0 + a};
		};
	}

	// =================================================================================================== forme et relief

	/** Distance (Tchebychev) au plateau de la base : 0 dessus. */
	static int dP(int x, int z) {
		return Math.max(0, Math.max(Math.max(PX0 - x, x - PX1), Math.max(PZ0 - z, z - PZ1)));
	}

	/** Contour de l'île (< 1 : terre), un peu carré, avec deux caps au nord qui abritent le port. */
	static double shape(int x, int z) {
		double dx = (x - 136) / 121.0, dz = (z - 157) / 141.0;
		double p = 2.5;
		double e = Math.pow(Math.pow(Math.abs(dx), p) + Math.pow(Math.abs(dz), p), 1 / p);
		double a = Math.atan2(dz, dx);
		e += 0.07 * (noise(3 + 2.2 * Math.cos(a), 3 + 2.2 * Math.sin(a), 1) - 0.5) + 0.025 * (noise(x / 7.0, z / 7.0, 2) - 0.5);
		for (int cx : new int[] {70, 202}) e -= 0.10 * Math.exp(-((x - cx) * (x - cx) / 260.0 + (z - 34) * (z - 34) / 420.0));
		return e;
	}

	/** Bassin du port (eau, bordé par le quai au sud). */
	static boolean bay(int x, int z) {
		if (x < 78 || x > 194) return false;
		double k = Math.max(0, Math.max(90 - x, x - 182));
		return z < 48 - k * k / 9.0;
	}

	/** Premier z hors du bassin pour cette colonne. */
	static int bayEdge(int x) {
		double k = Math.max(0, Math.max(90 - x, x - 182));
		return (int) Math.ceil(48 - k * k / 9.0);
	}

	/** Hauteur des terrasses de la ville selon la distance au plateau. */
	static int terrace(int d) {
		if (d <= 0) return B;
		if (d < 12) return (int) Math.round(B - d / 12.0 * (B - L1));
		if (d <= 27) return L1;
		if (d <= 53) return L2;
		if (d <= 79) return L3;
		return Q;
	}

	/** Relief naturel (derrière la base, au sud) : pente douce qui finit en falaise sur la mer. */
	static double natural(int x, int z, int d) {
		return B - Math.min(d, 10) * 0.9 - Math.max(0, d - 10) * 0.33 + 3 * (noise(x / 13.0, z / 13.0, 4) - 0.5);
	}

	void terrain() {
		for (int z = 0; z < NZ; z++)
			for (int x = 0; x < NX; x++) {
				int i = z * NX + x;
				double e = shape(x, z);
				if (e >= 1 || bay(x, z)) {
					ground[i] = e < 1.07 && !bay(x, z) && z > 40 ? (int) Math.round(W - 1 - (e - 1) / 0.07 * 4) : -1;
					continue;
				}
				int d = dP(x, z);
				double h;
				double tr = terrace(d), nt = natural(x, z, d);
				double k = smooth(SIDE_END + 4, SIDE_END + 22, z);
				h = d <= 0 ? B : tr * (1 - k) + nt * k;
				// caps du nord : collines rocheuses
				for (int cx : new int[] {68, 204}) {
					double r = Math.hypot((x - cx) / 1.2, z - 36) / 26.0;
					if (r < 1) h = Math.max(h, Q + 1 + 10 * Math.pow(1 - r, 0.7) + 3 * (noise(x / 5.0, z / 5.0, 7) - 0.5));
				}
				// rive : la terre descend à la mer (falaise si elle est haute, plage sinon)
				if (e > 0.985) h = Math.min(h, W + 2);
				isLand[i] = true;
				ground[i] = Math.max(W + 1, (int) Math.round(h));
			}
		for (int z = 0; z < NZ; z++)
			for (int x = 0; x < NX; x++) {
				int i = z * NX + x, t = ground[i];
				if (!isLand[i]) {
					for (int y = 0; y <= W; y++) set(x, y, z, y <= t ? (y >= t - 1 ? "sand" : "sandstone") : "water");
					continue;
				}
				int minN = t;
				for (int[] dd : DD) {
					int n = inXZ(x + dd[0], z + dd[1]) && isLand[(z + dd[1]) * NX + x + dd[0]] ? ground[(z + dd[1]) * NX + x + dd[0]] : W - 1;
					minN = Math.min(minN, n);
				}
				int d = dP(x, z);
				boolean town = z <= SIDE_END + 6 && d >= 12;
				boolean beach = t <= W + 2;
				for (int y = 0; y <= t; y++) {
					String b;
					if (beach) b = y >= t - 2 ? "sand" : "sandstone";
					else if (t - minN >= (town ? 2 : 3) && y > minN) b = town ? wallStone(x, y, z) : rock(x, y, z);
					else if (y == t) b = GRASS;
					else if (y >= t - 3) b = "dirt";
					else b = "stone";
					set(x, y, z, b);
				}
				if (!beach && t - minN >= 2 && town) set(x, t, z, "stone_bricks");
			}
	}

	static String rock(int x, int y, int z) {
		double r = hash(x * 3 + y, z, 21);
		double band = noise(y / 3.0, (x + z) / 9.0, 22);
		if (band > 0.72) return "calcite";
		return r < 0.32 ? "stone" : r < 0.56 ? "andesite" : r < 0.72 ? "tuff" : r < 0.86 ? "cobblestone" : r < 0.94 ? "stone" : "gravel";
	}

	static String wallStone(int x, int y, int z) {
		double r = hash(x + y * 7, z, 23);
		return r < 0.55 ? "stone_bricks" : r < 0.75 ? "cobblestone" : r < 0.9 ? "mossy_stone_bricks" : "cracked_stone_bricks";
	}

	/** Colonne posée à la hauteur t : remblai (ou déblai) puis bloc du dessus. */
	void column(int x, int z, int t, String topBlock, String fillBlock) {
		if (!inXZ(x, z)) return;
		int i = z * NX + x, g = ground[i];
		for (int y = Math.max(0, Math.min(g + 1, t)); y < t; y++) set(x, y, z, fillBlock);
		set(x, t, z, topBlock);
		for (int y = t + 1; y <= Math.max(g, t) + 2; y++) if (y > W) set(x, y, z, "air");
		ground[i] = t;
		isLand[i] = true;
	}

	static String pave(int x, int z) {
		double r = hash(x, z, 41);
		return r < 0.36 ? "polished_diorite" : r < 0.62 ? "smooth_stone" : r < 0.86 ? "stone_bricks" : r < 0.95 ? "polished_andesite" : "andesite";
	}

	// =================================================================================================== rues

	/** Rues en terrasses autour de la colline (même niveau tout du long). */
	static final int[][] RINGS = {{12, 16, L1}, {39, 43, L2}, {65, 69, L3}};

	void streets() {
		for (int[] r : RINGS)
			for (int z = 0; z < NZ; z++)
				for (int x = 0; x < NX; x++) {
					int d = dP(x, z);
					if (d < r[0] || d > r[1] || z > SIDE_END + 2 || !land(x, z) || shape(x, z) > 0.965) continue;
					boolean curb = d == r[0] || d == r[1];
					column(x, z, r[2], curb ? "polished_andesite" : pave(x, z), "stone");
					occupied[z * NX + x] = true;
				}
		avenue();
		// ruelles à marches entre les terrasses : deux au nord, deux de chaque côté
		alleyZ(93, 96, 59, PZ0 - 12);
		alleyZ(170, 173, 59, PZ0 - 12);
		for (int z : new int[] {176, 216}) {
			alleyX(z, z + 3, 10, PX0 - 12, true);
			alleyX(z, z + 3, NX - 11, PX1 + 12, false);
		}
	}

	/** Profil de l'avenue (bloc du dessus) selon z : port, terrasses, marché, palier du restaurant, grand escalier. */
	static final double[][] AVE = {{40, Q}, {64, Q}, {70, L3}, {86, L3}, {94, L2}, {111, L2}, {113, 15}, {124, 15}, {132, L1}, {138, L1}, {149, B},
			{157, B}};

	static int aveLevel(int z) {
		for (int i = 0; i + 1 < AVE.length; i++)
			if (z >= AVE[i][0] && z <= AVE[i + 1][0]) {
				double t = (z - AVE[i][0]) / (AVE[i + 1][0] - AVE[i][0]);
				return (int) Math.round(AVE[i][1] + (AVE[i + 1][1] - AVE[i][1]) * t);
			}
		return z < AVE[0][0] ? Q : B;
	}

	void avenue() {
		for (int z = 48; z <= 157; z++) {
			int a = aveLevel(z), prev = aveLevel(z - 1);
			boolean step = a > prev;
			for (int x = AX0 - (z >= 139 ? 1 : 0); x <= AX1 + (z >= 139 ? 1 : 0); x++) {
				boolean curb = x <= AX0 || x >= AX1;
				column(x, z, a, step ? "stone_bricks" : curb && z < 139 ? "polished_andesite" : pave(x, z), "stone");
				if (step) set(x, a + 1 - 1, z, stairs(z >= 139 ? "polished_andesite" : "stone_brick", "south", false));
				occupied[z * NX + x] = true;
			}
			// grand escalier : rampes de pierre et lanternes
			if (z >= 139 && z <= 149)
				for (int x : new int[] {AX0 - 2, AX1 + 2}) {
					column(x, z, a, "stone_bricks", "stone_bricks");
					set(x, a + 1, z, (z & 1) == 0 ? "stone_brick_wall[up=true,north=low,south=low,east=none,west=none,waterlogged=false]" : "stone_brick_wall[up=false,north=low,south=low,east=none,west=none,waterlogged=false]");
					if (z == 141 || z == 147) set(x, a + 2, z, LANTERN);
					occupied[z * NX + x] = true;
				}
		}
		// palier de la porte : la place devant le portail
		for (int z = PZ0; z <= WZ0 - 1; z++)
			for (int x = 104; x <= 162; x++) {
				column(x, z, B, (x + z) % 7 == 0 ? "polished_andesite" : pave(x, z), "stone");
				occupied[z * NX + x] = true;
			}
	}

	/** Ruelle nord-sud qui monte vers le sud (z0 en bas, z1 en haut), marches du côté bas de chaque terrasse. */
	void alleyZ(int xa, int xb, int z0, int z1) {
		int n = z1 - z0 + 1;
		int[] s = new int[n];
		for (int i = 0; i < n; i++) s[i] = terrace(dP((xa + xb) / 2, z0 + i));
		for (int i = n - 2; i >= 0; i--) s[i] = Math.max(s[i], s[i + 1] - 1);
		for (int i = 0; i < n; i++) {
			int z = z0 + i;
			for (int x = xa; x <= xb; x++) {
				if (!land(x, z) || bay(x, z)) continue;
				boolean stp = i > 0 && s[i] > s[i - 1];
				column(x, z, s[i], stp ? stairs("stone_brick", "south", false) : (x == xa || x == xb ? "polished_andesite" : "gravel"), "stone_bricks");
				occupied[z * NX + x] = true;
			}
		}
	}

	/** Ruelle est-ouest qui monte vers le plateau (de xLow vers xHigh). */
	void alleyX(int za, int zb, int xLow, int xHigh, boolean east) {
		int n = Math.abs(xHigh - xLow) + 1, dir = east ? 1 : -1;
		int[] s = new int[n];
		for (int i = 0; i < n; i++) s[i] = terrace(dP(xLow + dir * i, (za + zb) / 2));
		for (int i = n - 2; i >= 0; i--) s[i] = Math.max(s[i], s[i + 1] - 1);
		for (int i = 0; i < n; i++) {
			int x = xLow + dir * i;
			for (int z = za; z <= zb; z++) {
				if (!land(x, z) || shape(x, z) > 0.97) continue;
				boolean stp = i > 0 && s[i] > s[i - 1];
				column(x, z, s[i], stp ? stairs("stone_brick", east ? "east" : "west", false) : (z == za || z == zb ? "polished_andesite" : "gravel"), "stone_bricks");
				occupied[z * NX + x] = true;
			}
		}
	}

	// =================================================================================================== port

	void harbor() {
		// quai : de la rive du bassin à la rangée de maisons du port (il suit les bords arrondis du bassin)
		for (int z = 26; z <= 58; z++)
			for (int x = 75; x <= 197; x++) {
				if (bay(x, z) || z < (x < 78 || x > 194 ? 30 : bayEdge(x))) continue;
				boolean edge = bay(x, z - 1) || bay(x - 1, z) || bay(x + 1, z) || bay(x, z + 1);
				for (int y = 0; y < Q; y++) set(x, y, z, "stone");
				column(x, z, Q, edge ? "smooth_stone" : (hash(x, z, 81) < 0.55 ? "stone_bricks" : hash(x, z, 82) < 0.6 ? "polished_andesite" : "andesite"), "stone");
				if (edge) for (int y = 1; y < Q; y++) set(x, y, z, hash(x, y, 83) < 0.8 ? "stone_bricks" : "mossy_stone_bricks");
				if (edge && (x * 7 + z * 3) % 11 == 0) set(x, Q + 1, z, "stone_brick_wall[up=true,north=none,south=none,east=none,west=none,waterlogged=false]");
				occupied[z * NX + x] = true;
			}
		// pontons de bois sur pilotis
		pier(95, 18, 98, 47);
		pier(131, 12, 135, 47);
		pier(168, 20, 171, 47);
		pier(110, 30, 128, 32);
		pier(138, 26, 158, 28);
		// caisses, tonneaux, filets
		for (int i = 0; i < 60; i++) {
			int x = 80 + (int) (hash(i, 1, 91) * 112), z = 49 + (int) (hash(i, 2, 91) * 9);
			if (!occ(x, z) || !empty(x, Q + 1, z) || x >= AX0 - 1 && x <= AX1 + 1 || top(x, z) != Q) continue;
			String b = hash(i, 3, 91) < 0.4 ? "barrel[facing=up,open=false]" : hash(i, 3, 91) < 0.7 ? "spruce_planks" : "hay_block[axis=y]";
			set(x, Q + 1, z, b);
			if (hash(i, 5, 91) < 0.3) set(x, Q + 2, z, "barrel[facing=up,open=false]");
		}
		for (int x = 84; x <= 188; x += 13) if (empty(x, Q + 1, 57) && top(x, 57) == Q) {
			fill(x, Q + 1, 57, x, Q + 3, 57, "dark_oak_fence");
			set(x, Q + 4, 57, LANTERN);
		}
		boat(116, 20, false);
		boat(150, 16, true);
		// phare sur le cap est
		int lx = 206, lz = 30;
		while (lz < 60 && !land(lx, lz)) lz++;
		lighthouse(lx, lz + 3);
	}

	void pier(int x0, int z0, int x1, int z1) {
		for (int z = z0; z <= z1; z++)
			for (int x = x0; x <= x1; x++) {
				if (!bay(x, z) && top(x, z) >= Q) continue;
				set(x, Q, z, "spruce_planks");
				fill(x, Q + 1, z, x, Q + 6, z, "air");
				occupied[z * NX + x] = true;
			}
		boolean alongZ = z1 - z0 > x1 - x0;
		int n = alongZ ? z1 - z0 : x1 - x0;
		for (int k = 0; k <= n; k += 4) {
			int[][] posts = alongZ ? new int[][] {{x0, z0 + k}, {x1, z0 + k}} : new int[][] {{x0 + k, z0}, {x0 + k, z1}};
			for (int[] p : posts) {
				if (!bay(p[0], p[1])) continue;
				fill(p[0], 0, p[1], p[0], Q + 1, p[1], "spruce_log[axis=y]");
				if (k % 8 == 0) set(p[0], Q + 2, p[1], LANTERN);
			}
		}
	}

	/** Barque de pêche amarrée (coque de bois, banc, mât court). */
	void boat(int x, int z, boolean alongX) {
		int len = 9, wid = 3;
		for (int a = 0; a < len; a++)
			for (int b = -1; b <= 1; b++) {
				int px = alongX ? x + a : x + b, pz = alongX ? z + b : z + a;
				boolean end = a == 0 || a == len - 1;
				if (end && b != 0) continue;
				set(px, W, pz, "spruce_planks");
				boolean side = b != 0 || end;
				if (side) set(px, W + 1, pz, a == 0 ? stairs("spruce", alongX ? "east" : "south", false) : a == len - 1 ? stairs("spruce", alongX ? "west" : "north", false)
						: slab("spruce", false));
			}
		int mx = alongX ? x + 4 : x, mz = alongX ? z : z + 4;
		fill(mx, W + 1, mz, mx, W + 5, mz, "spruce_fence");
		set(alongX ? x + 2 : x, W + 1, alongX ? z : z + 2, slab("spruce", false));
		set(alongX ? x + 6 : x, W + 1, alongX ? z : z + 6, "barrel[facing=up,open=false]");
	}

	/** Phare blanc à bandes rouges, galerie, lanterne vitrée et feu, toit rouge. */
	void lighthouse(int cx, int cz) {
		int base = Math.max(Q, top(cx, cz)), topY = base + 22;
		for (int y = 0; y <= topY; y++)
			for (int z = cz - 4; z <= cz + 4; z++)
				for (int x = cx - 4; x <= cx + 4; x++) {
					double d = Math.hypot(x - cx, z - cz);
					if (d > 4.2) continue;
					if (y <= base) { set(x, y, z, y == base ? "polished_andesite" : "stone"); continue; }
					if (d > 2.9) set(x, y, z, ((y - base) / 4) % 2 == 1 ? "red_concrete" : "white_concrete");
					else set(x, y, z, "air");
				}
		for (int z = cz - 6; z <= cz + 6; z++)
			for (int x = cx - 6; x <= cx + 6; x++) {
				double d = Math.hypot(x - cx, z - cz);
				if (d <= 5.6) set(x, topY + 1, z, "polished_andesite");
				if (d > 4.6 && d <= 5.6) set(x, topY + 2, z, "iron_bars");
				if (d <= 2.6) for (int y = topY + 2; y <= topY + 5; y++) set(x, y, z, d > 1.6 ? (y == topY + 5 ? "red_concrete" : "glass") : "air");
			}
		set(cx, topY + 2, cz, "sea_lantern");
		set(cx, topY + 3, cz, "glowstone");
		for (int k = 0; k <= 3; k++)
			for (int z = cz - 3; z <= cz + 3; z++)
				for (int x = cx - 3; x <= cx + 3; x++)
					if (Math.hypot(x - cx, z - cz) <= 3.2 - k) set(x, topY + 6 + k, z, "red_concrete");
		for (int y = base + 1; y <= topY; y++) set(cx, y, cz + 2, "ladder[facing=north,waterlogged=false]");
		set(cx, base + 1, cz - 3, door("spruce", "north", false, false));
		set(cx, base + 2, cz - 3, door("spruce", "north", true, false));
		set(cx, base + 1, cz - 4, "air");
		set(cx, base + 2, cz - 4, "air");
		occupy(cx - 5, cz - 5, cx + 5, cz + 5);
	}

	// =================================================================================================== maisons

	record Style(String wall, String trim, String trimFull, String band, String shutter, String door) {}

	static final Style WHITE = new Style("calcite", "stone_brick", "stone_bricks", "calcite", "spruce", "spruce");
	static final Style WHITE2 = new Style("calcite", "polished_andesite", "polished_andesite", "polished_andesite", "bamboo", "oak");
	static final Style BRICKWHITE = new Style("quartz_bricks", "stone_brick", "stone_bricks", "quartz_bricks", "dark_oak", "dark_oak");
	static final Style PLASTER = new Style("white_concrete", "smooth_quartz", "smooth_quartz", "calcite", "mangrove", "spruce");
	static final Style STONE = new Style("polished_diorite", "stone_brick", "stone_bricks", "stone_bricks", "spruce", "spruce");
	static final Style ROSE = new Style("white_terracotta", "smooth_quartz", "smooth_quartz", "smooth_quartz", "warped", "dark_oak");
	static final Style TIMBER = new Style("calcite", "spruce", "stripped_spruce_log[axis=y]", "stripped_spruce_log[axis=x]", "spruce", "spruce");
	static final Style PALE = new Style("pale_oak_planks", "stone_brick", "stone_bricks", "stone_bricks", "birch", "birch");
	static final Style WARE = new Style("spruce_planks", "stone_brick", "stone_bricks", "stripped_spruce_log[axis=x]", null, "spruce");
	static final Style MARINE = new Style("white_concrete", "smooth_quartz", "smooth_quartz", "clay", null, "dark_oak");

	static final Style[] HOMES = {WHITE, WHITE, WHITE2, BRICKWHITE, PLASTER, STONE, STONE, ROSE, TIMBER, PALE, WHITE, PLASTER};
	static final String[] ROOFS = {"red", "red", "red", "green", "green", "yellow", "yellow", "brown", "red", "slate", "orange", "green"};

	/** Toits : base des marches, bloc plein, base des dalles. */
	static String[] roof(String r) {
		return switch (r) {
			case "red" -> new String[] {"cinnabar_brick", "cinnabar_bricks", "cinnabar_brick"};
			case "green" -> new String[] {"waxed_oxidized_cut_copper", "waxed_oxidized_cut_copper", "waxed_oxidized_cut_copper"};
			case "yellow" -> new String[] {"sulfur_brick", "sulfur_bricks", "sulfur_brick"};
			case "brown" -> new String[] {"brick", "bricks", "brick"};
			case "orange" -> new String[] {"resin_brick", "resin_bricks", "resin_brick"};
			case "slate" -> new String[] {"deepslate_tile", "deepslate_tiles", "deepslate_tile"};
			default -> new String[] {"spruce", "spruce_planks", "spruce"};
		};
	}

	static int[] windows(int len) {
		int n = Math.max(1, (len - 2) / 3);
		int start = (len - 1 - 3 * (n - 1)) / 2;
		int[] a = new int[n];
		for (int i = 0; i < n; i++) a[i] = start + 3 * i;
		return a;
	}

	static final String[] FURNITURE = {"barrel[facing=up,open=false]", "bookshelf", "crafting_table", "cauldron", "potted_fern", "bookshelf",
			"potted_oxeye_daisy", "barrel[facing=up,open=false]", "loom[facing=north]", "composter[level=0]"};
	static final String[] AWNINGS = {"red_wool", "green_wool", "blue_wool", "orange_wool", "light_blue_wool", "yellow_wool", "cyan_wool"};

	/**
	 * Maison x0..x0+w-1, z0..z0+d-1, rez-de-chaussée au niveau y0 (fondations jusqu'au terrain) : murs, bandeaux, angles,
	 * fenêtres à volets, porte et vitrine sur la rue (auvent rayé si boutique), échelle, lanternes, meubles ; toit : 0 en
	 * croupe, 1 en terrasse, 2 à pignons.
	 */
	void house(int x0, int z0, int w, int d, int floors, int y0, Style st, String roofKey, char face, int roofType, boolean shop, int seed) {
		int x1 = x0 + w - 1, z1 = z0 + d - 1;
		int top = y0 + 4 * floors;
		String[] rf = roof(roofKey);
		occupy(x0, z0, x1, z1);
		for (int x = x0; x <= x1; x++)
			for (int z = z0; z <= z1; z++) {
				boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
				int g = top(x, z);
				for (int y = Math.max(0, Math.min(g + 1, y0)); y < y0; y++) set(x, y, z, edge ? wallStone(x, y, z) : "dirt");
				set(x, y0, z, edge ? st.trimFull() : "spruce_planks");
				fill(x, y0 + 1, z, x, top + 14, z, "air");
				ground[z * NX + x] = y0;
			}
		for (int y = y0 + 1; y <= top; y++) {
			int ry = (y - y0 - 1) % 4;
			for (int x = x0; x <= x1; x++)
				for (int z = z0; z <= z1; z++) {
					boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
					if (!edge) {
						if (ry == 3) set(x, y, z, y == top ? "smooth_stone" : "spruce_planks");
						continue;
					}
					boolean corner = (x == x0 || x == x1) && (z == z0 || z == z1);
					set(x, y, z, corner ? st.trimFull() : (ry == 3 ? st.band() : st.wall()));
				}
		}
		// fenêtres (volets sur la façade de la rue)
		for (char side : new char[] {'N', 'S', 'E', 'W'}) {
			int len = (side == 'N' || side == 'S') ? w : d;
			int[] nn = normal(side);
			int[] al = (side == 'N' || side == 'S') ? new int[] {1, 0} : new int[] {0, 1};
			for (int f = 0; f < floors; f++) {
				if (f == 0 && side == face) continue;
				for (int a : windows(len)) {
					if (a <= 0 || a >= len - 1) continue;
					int[] p = cell(side, a, x0, z0, x1, z1);
					int y = y0 + 4 * f + 2;
					set(p[0], y, p[1], "glass_pane");
					set(p[0], y + 1, p[1], "glass_pane");
					if (side == face || hash(p[0], p[1], seed) < 0.5) set(p[0] + nn[0], y - 1, p[1] + nn[1], slab(st.trim(), true));
					if (st.shutter() != null && side == face)
						for (int s = -1; s <= 1; s += 2) {
							if (a + s <= 0 || a + s >= len - 1) continue;
							for (int dy = 0; dy <= 1; dy++) set(p[0] + al[0] * s + nn[0], y + dy, p[1] + al[1] * s + nn[1], trapdoor(st.shutter(), facing(side), true));
						}
				}
			}
		}
		// rez-de-chaussée sur rue : porte, fenêtres ou vitrine à auvent
		int len = (face == 'N' || face == 'S') ? w : d;
		int[] nn = normal(face);
		int[] al = (face == 'N' || face == 'S') ? new int[] {1, 0} : new int[] {0, 1};
		String fdir = facing(face);
		int mid = len / 2;
		String awn = AWNINGS[(int) (hash(z0, x0, seed + 5) * AWNINGS.length)];
		for (int a = 1; a < len - 1; a++) {
			int[] p = cell(face, a, x0, z0, x1, z1);
			if (a == mid) continue;
			boolean win = shop ? Math.abs(a - mid) > 1 && a % 4 != 0 : (a % 3 == mid % 3 && Math.abs(a - mid) > 1);
			if (win) {
				set(p[0], y0 + 2, p[1], "glass_pane");
				if (shop) set(p[0], y0 + 1, p[1], "glass_pane");
				set(p[0], y0 + 3, p[1], shop ? "glass_pane" : st.wall());
				if (!shop && st.shutter() != null)
					for (int s = -1; s <= 1; s += 2)
						if (a + s > 0 && a + s < len - 1 && a + s != mid) set(p[0] + al[0] * s + nn[0], y0 + 2, p[1] + al[1] * s + nn[1], trapdoor(st.shutter(), fdir, true));
			}
			if (shop) {
				int ox = p[0] + nn[0], oz = p[1] + nn[1];
				if (air(ox, y0 + 4, oz)) set(ox, y0 + 4, oz, (a & 1) == 0 ? awn : "white_wool");
			}
		}
		int[] dp = cell(face, mid, x0, z0, x1, z1);
		set(dp[0], y0 + 1, dp[1], door(st.door(), fdir, false, false));
		set(dp[0], y0 + 2, dp[1], door(st.door(), fdir, true, false));
		// marche devant la porte si la rue est plus basse
		int sx = dp[0] + nn[0], sz = dp[1] + nn[1];
		if (inXZ(sx, sz) && top(sx, sz) < y0 && top(sx, sz) >= y0 - 2 && empty(sx, y0, sz)) set(sx, y0, sz, stairs(st.trim(), opposite(fdir), false));
		if (shop) {
			int ox = dp[0] + nn[0], oz = dp[1] + nn[1];
			if (air(ox, y0 + 4, oz)) set(ox, y0 + 4, oz, (mid & 1) == 0 ? awn : "white_wool");
			if (air(ox + al[0], y0 + 3, oz + al[1])) set(ox + al[0], y0 + 3, oz + al[1], HANGING);
		} else if (hash(x0, z0, seed + 9) < 0.5 && air(dp[0] + nn[0] + al[0], y0 + 3, dp[1] + nn[1] + al[1])) {
			set(dp[0] + nn[0] + al[0], y0 + 3, dp[1] + nn[1] + al[1], "lantern[hanging=true,waterlogged=false]");
			set(dp[0] + al[0], y0 + 4, dp[1] + al[1], st.wall());
		}
		// intérieur : échelle au coin du fond, lanternes, meubles
		int lx, lz;
		String ld;
		switch (face) {
			case 'N' -> { lx = x0 + 1; lz = z1 - 1; ld = "east"; }
			case 'S' -> { lx = x0 + 1; lz = z0 + 1; ld = "east"; }
			case 'W' -> { lx = x1 - 1; lz = z0 + 1; ld = "south"; }
			default -> { lx = x0 + 1; lz = z0 + 1; ld = "south"; }
		}
		if (floors > 1) for (int y = y0 + 1; y <= y0 + 4 * (floors - 1); y++) set(lx, y, lz, "ladder[facing=" + ld + ",waterlogged=false]");
		int cx = (x0 + x1) / 2, cz = (z0 + z1) / 2;
		for (int f = 0; f < floors; f++) {
			int fy = y0 + 4 * f;
			set(cx, fy + 3, cz, HANGING);
			char back = face == 'N' ? 'S' : face == 'S' ? 'N' : face == 'E' ? 'W' : 'E';
			int blen = (back == 'N' || back == 'S') ? w : d;
			int[] bn = normal(back);
			for (int a = 2; a < blen - 2; a += 2) {
				if (hash(a, fy, seed + 7) < 0.45) continue;
				int[] p = cell(back, a, x0, z0, x1, z1);
				int ix = p[0] - bn[0], iz = p[1] - bn[1];
				if (ix == lx && iz == lz || !empty(ix, fy + 1, iz)) continue;
				set(ix, fy + 1, iz, FURNITURE[(int) (hash(ix, iz, fy + seed) * FURNITURE.length)]);
			}
		}
		// toit
		if (roofType == 1) {
			for (int x = x0 - 1; x <= x1 + 1; x++)
				for (int z = z0 - 1; z <= z1 + 1; z++) {
					boolean out = x == x0 - 1 || x == x1 + 1 || z == z0 - 1 || z == z1 + 1;
					boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
					if (out) {
						boolean corner = (x == x0 - 1 || x == x1 + 1) && (z == z0 - 1 || z == z1 + 1);
						String f = z == z0 - 1 ? "south" : z == z1 + 1 ? "north" : x == x0 - 1 ? "east" : "west";
						if (air(x, top, z)) set(x, top, z, corner ? slab(st.trim(), true) : stairs(st.trim(), f, true));
					} else if (edge) set(x, top + 1, z, slab(st.trim(), false));
				}
			if (hash(x0, z0, seed + 11) < 0.6) {
				fill(x0 + 2, top + 1, z0 + 2, x0 + 2, top + 3, z0 + 2, "bricks");
			}
		} else {
			for (int x = x0 - 1; x <= x1 + 1; x++)
				for (int z = z0 - 1; z <= z1 + 1; z++) {
					boolean out = x == x0 - 1 || x == x1 + 1 || z == z0 - 1 || z == z1 + 1;
					if (!out || !air(x, top, z)) continue;
					boolean corner = (x == x0 - 1 || x == x1 + 1) && (z == z0 - 1 || z == z1 + 1);
					String f = z == z0 - 1 ? "south" : z == z1 + 1 ? "north" : x == x0 - 1 ? "east" : "west";
					set(x, top, z, corner ? slab(st.trim(), true) : stairs(st.trim(), f, true));
				}
			int ridge;
			if (roofType == 0) ridge = hipRoof(x0 - 1, z0 - 1, x1 + 1, z1 + 1, top + 1, rf);
			else ridge = gableRoof(x0, z0, x1, z1, top + 1, rf, st.wall(), face, seed);
			if (hash(x0, z0, seed + 13) < 0.6) {
				int chx = hash(x0, z0, seed + 14) < 0.5 ? x1 - 2 : x0 + 2, chz = hash(z0, x0, seed + 15) < 0.5 ? z1 - 2 : z0 + 2;
				fill(chx, top + 1, chz, chx, ridge + 1, chz, "bricks");
				set(chx, ridge + 2, chz, hash(x0, z0, seed + 16) < 0.35 ? "campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]" : "brick_slab[type=bottom,waterlogged=false]");
			}
		}
	}

	/** Toit en croupe ; rend la hauteur du faîte. */
	int hipRoof(int ax0, int az0, int ax1, int az1, int y, String[] rf) {
		for (;; ax0++, ax1--, az0++, az1--, y++) {
			if (ax1 - ax0 < 2 || az1 - az0 < 2) {
				if (ax1 >= ax0 && az1 >= az0) fill(ax0, y, az0, ax1, y, az1, slab(rf[2], false));
				return y;
			}
			for (int x = ax0; x <= ax1; x++) {
				set(x, y, az0, stairs(rf[0], "south", false));
				set(x, y, az1, stairs(rf[0], "north", false));
			}
			for (int z = az0 + 1; z <= az1 - 1; z++) {
				set(ax0, y, z, stairs(rf[0], "east", false));
				set(ax1, y, z, stairs(rf[0], "west", false));
			}
			fill(ax0 + 1, y, az0 + 1, ax1 - 1, y, az1 - 1, rf[1]);
		}
	}

	/** Toit à deux pans (faîtage dans le sens de la longueur), pignons maçonnés, lucarne côté rue ; rend la hauteur du faîte. */
	int gableRoof(int x0, int z0, int x1, int z1, int y, String[] rf, String wall, char face, int seed) {
		boolean alongX = (x1 - x0) >= (z1 - z0);
		int a0 = alongX ? z0 - 1 : x0 - 1, a1 = alongX ? z1 + 1 : x1 + 1;
		int ridge = y;
		for (int k = 0;; k++) {
			int p = a0 + k, q = a1 - k, yy = y + k;
			if (p > q) break;
			ridge = yy;
			if (alongX) {
				for (int x = x0 - 1; x <= x1 + 1; x++) {
					if (p == q) set(x, yy, p, slab(rf[2], false));
					else {
						set(x, yy, p, stairs(rf[0], "south", false));
						set(x, yy, q, stairs(rf[0], "north", false));
					}
				}
				for (int z = p + 1; z <= q - 1; z++) {
					set(x0, yy, z, wall);
					set(x1, yy, z, wall);
				}
				if (q - p == 4) { set(x0, yy, (p + q) / 2, "glass_pane"); set(x1, yy, (p + q) / 2, "glass_pane"); }
			} else {
				for (int z = z0 - 1; z <= z1 + 1; z++) {
					if (p == q) set(p, yy, z, slab(rf[2], false));
					else {
						set(p, yy, z, stairs(rf[0], "east", false));
						set(q, yy, z, stairs(rf[0], "west", false));
					}
				}
				for (int x = p + 1; x <= q - 1; x++) {
					set(x, yy, z0, wall);
					set(x, yy, z1, wall);
				}
				if (q - p == 4) { set((p + q) / 2, yy, z0, "glass_pane"); set((p + q) / 2, yy, z1, "glass_pane"); }
			}
			if (p == q || q - p == 1) break;
		}
		// lucarne sur le pan de la façade (toit long tourné vers la rue)
		boolean frontLong = alongX ? (face == 'N' || face == 'S') : (face == 'E' || face == 'W');
		int span = alongX ? x1 - x0 : z1 - z0;
		if (frontLong && span >= 8 && hash(x0, z0, seed + 21) < 0.55) {
			int c = alongX ? (x0 + x1) / 2 : (z0 + z1) / 2;
			int[] nn = normal(face);
			// la lucarne est posée sur le 2e rang du pan, côté rue
			int edgeA = alongX ? (face == 'N' ? z0 - 1 : z1 + 1) : (face == 'W' ? x0 - 1 : x1 + 1);
			int inward = -(alongX ? nn[1] : nn[0]);
			int row = edgeA + inward * 2, yy = y + 2;
			String fd = facing(face);
			for (int s = -1; s <= 1; s++) {
				int ax = alongX ? c + s : row, az = alongX ? row : c + s;
				int bx = alongX ? c + s : row + inward, bz = alongX ? row + inward : c + s;
				set(ax, yy, az, s == 0 ? "glass_pane" : wall);
				set(bx, yy, bz, s == 0 ? "air" : wall);
				set(ax, yy + 1, az, s == 0 ? slab(rf[2], false) : stairs(rf[0], alongX ? (s < 0 ? "east" : "west") : (s < 0 ? "south" : "north"), false));
				set(bx, yy + 1, bz, rf[1]);
			}
			set(alongX ? c : row - inward, yy - 1, alongX ? row - inward : c, stairs(rf[0], opposite(fd), false));
		}
		return ridge;
	}

	/** L'emprise est-elle libre, sur la terre ferme, loin de la rive, sans trop d'écart avec le niveau prévu ? */
	boolean fits(int x0, int z0, int x1, int z1, int y0) {
		for (int z = z0; z <= z1; z++)
			for (int x = x0; x <= x1; x++) {
				if (!land(x, z) || occ(x, z) || shape(x, z) > 0.94 || bay(x, z) || Math.abs(top(x, z) - y0) > 6) return false;
			}
		return true;
	}

	record Row(int a, int b, int pad, boolean inward, int minF, int maxF) {}

	/** Rangées de maisons : de chaque côté des rues en terrasses (porte sur la rue), dos à dos entre deux rues. */
	static final Row[] ROWS = {new Row(17, 26, L1, true, 2, 3), new Row(29, 38, L2, false, 2, 3), new Row(44, 53, L2, true, 2, 3),
			new Row(55, 64, L3, false, 2, 3), new Row(70, 79, L3, true, 2, 3), new Row(82, 91, Q, false, 2, 2)};

	int houses = 0;

	void rows() {
		int ri = 0;
		for (Row r : ROWS) {
			ri++;
			// nord (rangées le long de x)
			for (int x = PX0 - r.b; x <= PX1 + r.b;) {
				int w = 7 + (int) (hash(x, r.a, 31) * 5), dd = 8 + (int) (hash(x, r.b, 33) * 3);
				int z0 = r.inward ? PZ0 - r.a - dd + 1 : PZ0 - r.b;
				if (place(x, z0, w, dd, r, r.inward ? 'S' : 'N', ri)) x += w + gap(x, ri);
				else x++;
			}
			// ouest et est (rangées le long de z)
			for (int side = 0; side < 2; side++)
				for (int z = PZ0 - r.a + 1; z <= SIDE_END;) {
					int w = 7 + (int) (hash(z, r.a + side, 35) * 5), dd = 8 + (int) (hash(z, r.b + side, 37) * 3);
					int x0;
					char f;
					if (side == 0) { x0 = r.inward ? PX0 - r.a - dd + 1 : PX0 - r.b; f = r.inward ? 'E' : 'W'; }
					else { x0 = r.inward ? PX1 + r.a : PX1 + r.b - dd + 1; f = r.inward ? 'W' : 'E'; }
					if (z + w - 1 > SIDE_END + 4) break;
					if (placeSide(x0, z, dd, w, r, f, ri)) z += w + gap(z, ri + 7);
					else z++;
				}
		}
	}

	static int gap(int a, int s) {
		double r = hash(a, s, 39);
		return r < 0.35 ? 0 : r < 0.8 ? 1 : 2;
	}

	boolean place(int x0, int z0, int w, int d, Row r, char face, int seed) {
		if (!fits(x0, z0, x0 + w - 1, z0 + d - 1, r.pad)) return false;
		build(x0, z0, w, d, r, face, seed);
		return true;
	}

	boolean placeSide(int x0, int z0, int dx, int dz, Row r, char face, int seed) {
		if (!fits(x0, z0, x0 + dx - 1, z0 + dz - 1, r.pad)) return false;
		build(x0, z0, dx, dz, r, face, seed);
		return true;
	}

	void build(int x0, int z0, int w, int d, Row r, char face, int seed) {
		double h = hash(x0, z0, seed + 101);
		int floors = r.minF + (int) (hash(z0, x0, seed + 103) * (r.maxF - r.minF + 1));
		boolean nearAvenue = x0 + w >= AX0 - 3 && x0 <= AX1 + 3;
		boolean quay = r.pad == Q;
		Style st = quay && h < 0.4 ? WARE : HOMES[(int) (h * 977) % HOMES.length];
		String rk = ROOFS[(int) (hash(x0 * 3, z0, seed + 105) * ROOFS.length)];
		int rt = hash(x0, z0 * 5, seed + 107) < 0.72 ? 2 : (hash(x0, z0, seed + 109) < 0.75 ? 0 : 1);
		boolean shop = nearAvenue || quay || hash(z0, x0, seed + 111) < 0.22;
		house(x0, z0, w, d, floors, r.pad, st, rk, face, rt, shop && floors > 1, seed * 31 + houses);
		houses++;
	}

	// =================================================================================================== marché et restaurant

	static final int MX0 = 104, MX1 = 162, MZ0 = 97, MZ1 = 111;

	void market() {
		for (int z = MZ0; z <= MZ1; z++)
			for (int x = MX0; x <= MX1; x++) {
				if (x >= AX0 && x <= AX1) continue;
				boolean border = x == MX0 || x == MX1 || z == MZ0;
				column(x, z, L2, border ? "polished_andesite" : ((x / 3 + z / 3) & 1) == 0 ? "smooth_stone" : "polished_diorite", "stone");
				occupied[z * NX + x] = true;
			}
		well(117, 104);
		well(149, 104);
		String[] colors = {"red_wool", "green_wool", "yellow_wool", "light_blue_wool", "orange_wool", "cyan_wool", "lime_wool", "pink_wool"};
		int i = 0;
		for (int x : new int[] {108, 125, 141, 158})
			for (int z : new int[] {100, 108}) stall(x, L2, z, colors[i++ % colors.length], z == 100 ? 'S' : 'N', i);
		for (int x : new int[] {MX0 + 1, MX1 - 1}) for (int z = MZ0 + 2; z <= MZ1; z += 6) lamp(x, L2, z);
	}

	/** Puits de pierre à toit de bois. */
	void well(int cx, int cz) {
		int y = L2;
		for (int dx = -1; dx <= 1; dx++)
			for (int dz = -1; dz <= 1; dz++) {
				boolean c = dx == 0 && dz == 0;
				set(cx + dx, y, cz + dz, c ? "water" : "stone_bricks");
				set(cx + dx, y + 1, cz + dz, c ? "air" : "cobblestone_wall[up=true,north=none,south=none,east=none,west=none,waterlogged=false]");
			}
		for (int y2 = y - 4; y2 < y; y2++) set(cx, y2, cz, "water");
		for (int[] p : new int[][] {{-1, -1}, {1, -1}, {-1, 1}, {1, 1}}) fill(cx + p[0], y + 2, cz + p[1], cx + p[0], y + 3, cz + p[1], "spruce_fence");
		hipRoof(cx - 2, cz - 2, cx + 2, cz + 2, y + 4, roof("brown"));
		set(cx, y + 3, cz, "iron_chain[axis=y,waterlogged=false]");
	}

	/** Étal du marché : poteaux, comptoir, auvent de laine rayée, marchandises (face = côté du client). */
	void stall(int x, int y, int z, String color, char face, int seed) {
		int[] nn = normal(face);
		for (int[] p : new int[][] {{x - 2, z - 1}, {x + 2, z - 1}, {x - 2, z + 1}, {x + 2, z + 1}}) fill(p[0], y + 1, p[1], p[0], y + 3, p[1], "spruce_fence");
		for (int dx = -3; dx <= 3; dx++)
			for (int dz = -2; dz <= 2; dz++) {
				if (Math.abs(dz) == 2 && dz != 2 * nn[1]) continue;
				set(x + dx, y + 4, z + dz, ((dx + 3) & 1) == 0 ? color : "white_wool");
			}
		String[] goods = {"melon", "pumpkin", "hay_block[axis=y]", "barrel[facing=up,open=false]", "decorated_pot[facing=north,cracked=false,waterlogged=false]",
				"flower_pot", "potted_red_tulip", "potted_cornflower", "cake[bites=0]", "composter[level=0]"};
		for (int dx = -1; dx <= 1; dx++) {
			set(x + dx, y + 1, z + nn[1], "spruce_planks");
			set(x + dx, y + 2, z + nn[1], goods[(int) (hash(x + dx, z, seed) * goods.length)]);
			set(x + dx, y + 1, z - nn[1], hash(x + dx, z, seed + 1) < 0.5 ? "barrel[facing=up,open=false]" : "air");
		}
		set(x, y + 3, z, HANGING);
		set(x - 3, y + 1, z + nn[1] * 2, "decorated_pot[facing=north,cracked=false,waterlogged=false]");
		for (int dx = -1; dx <= 1; dx++) set(x + dx, y + 1, z + nn[1] * 3, dx == 0 ? "red_carpet" : "air");
	}

	void lamp(int x, int y, int z) {
		fill(x, y + 1, z, x, y + 3, z, "dark_oak_fence");
		set(x, y + 4, z, LANTERN);
	}

	/** Restaurant de Rika (sur l'avenue, au palier où elle attend) : salle à tables, comptoir, cuisine, terrasse. */
	void restaurant() {
		int x0 = 139, z0 = 112, w = 12, d = 11, y0 = 15;
		// trottoir entre l'avenue et la façade
		for (int z = z0 - 1; z <= z0 + d; z++) {
			column(AX1 + 1, z, y0, "polished_andesite", "stone");
			occupied[z * NX + AX1 + 1] = true;
		}
		house(x0, z0, w, d, 2, y0, new Style("calcite", "smooth_quartz", "smooth_quartz", "smooth_quartz", "mangrove", "dark_oak"), "red", 'W', 2, true, 777);
		int x1 = x0 + w - 1, z1 = z0 + d - 1;
		// salle : tables et chaises
		for (int[] t : new int[][] {{x0 + 3, z0 + 3}, {x0 + 3, z1 - 3}, {x0 + 6, z0 + 3}, {x0 + 6, z1 - 3}}) {
			set(t[0], y0 + 1, t[1], "spruce_fence");
			set(t[0], y0 + 2, t[1], "spruce_pressure_plate[powered=false]");
			set(t[0], y0 + 1, t[1] - 1, stairs("spruce", "north", false));
			set(t[0], y0 + 1, t[1] + 1, stairs("spruce", "south", false));
		}
		set(x0 + 3, y0 + 1, z0 + 5, "white_carpet");
		// comptoir et cuisine au fond
		for (int z = z0 + 2; z <= z1 - 2; z++) set(x1 - 3, y0 + 1, z, z == z0 + 5 ? "spruce_fence_gate[facing=east,in_wall=false,open=false,powered=false]" : "smooth_quartz");
		set(x1 - 3, y0 + 2, z0 + 3, "cake[bites=0]");
		set(x1 - 3, y0 + 2, z1 - 3, "flower_pot");
		set(x1 - 1, y0 + 1, z0 + 2, "smoker[facing=west,lit=true]");
		set(x1 - 1, y0 + 1, z0 + 3, "furnace[facing=west,lit=false]");
		set(x1 - 1, y0 + 1, z0 + 4, "cauldron");
		set(x1 - 1, y0 + 1, z1 - 3, "barrel[facing=up,open=false]");
		set(x1 - 1, y0 + 1, z1 - 2, "barrel[facing=up,open=false]");
		set(x1 - 1, y0 + 2, z1 - 2, "barrel[facing=up,open=false]");
		// enseigne : planche et lanternes au-dessus de la porte
		int dz = z0 + d / 2;
		for (int z = dz - 2; z <= dz + 2; z++) set(x0 - 1, y0 + 5, z, z == dz ? "white_concrete" : "red_concrete");
		set(x0 - 1, y0 + 6, dz, "cake[bites=0]");
		// terrasse de l'autre côté de la porte : deux tables sous parasol
		for (int z : new int[] {z0 + 1, z1 - 1}) {
			set(AX1 + 1, y0 + 1, z, "spruce_fence");
			set(AX1 + 1, y0 + 2, z, "spruce_fence");
			set(AX1 + 1, y0 + 3, z, "red_wool");
		}
	}

	// =================================================================================================== base de la Marine

	void base() {
		// plateau autour du mur : herbe et allée de pierre au pied du mur
		for (int z = PZ0; z <= PZ1; z++)
			for (int x = PX0; x <= PX1; x++) {
				boolean insideWalls = x >= WX0 && x <= WX1 && z >= WZ0 && z <= WZ1;
				if (insideWalls || occ(x, z)) continue;
				boolean path = x >= WX0 - 2 && x <= WX1 + 2 && z >= WZ0 - 2 && z <= WZ1 + 2;
				column(x, z, B, path ? pave(x, z) : GRASS, "stone");
			}
		// cour : sable tassé (grès), plaques de terre battue
		for (int z = WZ0 + 2; z <= WZ1 - 2; z++)
			for (int x = WX0 + 2; x <= WX1 - 2; x++) {
				double r = hash(x, z, 61), n = noise(x / 7.0, z / 7.0, 62);
				column(x, z, B, n > 0.66 ? (r < 0.55 ? "packed_mud" : r < 0.85 ? "coarse_dirt" : "dirt") : r < 0.04 ? "smooth_sandstone" : "sandstone", "stone");
				occupied[z * NX + x] = true;
			}
		// allées pavées : du portail aux deux tours, aux petites portes et aux bâtiments
		courtPath(AC - 2, WZ0 + 2, AC + 2, 202);
		courtPath(108, 198, T1X + 2, 202);
		courtPath(T1X - 2, 198, T1X + 2, T1Z - 18);
		courtPath(T2X - 2, 198, T2X + 2, T2Z - 13);
		courtPath(GX0 - 12, WZ0 + 2, GX0 - 10, 198);
		courtPath(GX1 + 10, WZ0 + 2, GX1 + 12, 198);
		courtPath(96 - 1, 178, GX0 - 10, 180);
		courtPath(GX1 + 10, 178, 171 + 1, 180);
		courtPath(96, 207, GX0 - 12, 209);
		courtPath(GX1 + 12, 203, 173, 205);
		walls();
		gate();
		// bâtiments carrés (toits plats, canons)
		marineBlock(88, 161, 18, 17, 4, 'S', true);
		marineBlock(163, 161, 18, 17, 4, 'S', true);
		marineBlock(87, 192, 9, 34, 3, 'E', false);
		marineBlock(174, 192, 8, 26, 3, 'W', false);
		tower(T2X, T2Z, T2RB, T2RT, B + 1, T2Y, false);
		tower(T1X, T1Z, T1RB, T1RT, B + 1, T1Y, true);
		bridge();
		zoroPost(117, 174);
		flagpole(147, 169, 16);
		// lanternes de la cour
		for (int[] p : new int[][] {{110, 162}, {156, 162}, {105, 196}, {161, 196}, {124, 214}, {142, 214}}) lamp(p[0], B, p[1]);
		trainingYard(113, 184, 127, 194);
		// deux canons de cour pointés vers le portail, de part et d'autre de l'allée
		cannon(AC - 6, B + 1, WZ0 + 7, 0, -1);
		cannon(AC + 6, B + 1, WZ0 + 7, 0, -1);
		// tas de boulets et râteliers de bois au pied des bâtiments
		for (int[] p : new int[][] {{98, 181}, {168, 181}, {100, 200}, {168, 224}}) {
			set(p[0], B + 1, p[1], "barrel[facing=up,open=false]");
			set(p[0] + 1, B + 1, p[1], "spruce_planks");
			set(p[0] + 1, B + 2, p[1], "polished_blackstone_button[face=floor,facing=north,powered=false]");
			set(p[0] - 1, B + 1, p[1], "barrel[facing=up,open=false]");
		}
		// râteliers et caisses le long du mur
		for (int x = 110; x <= 156; x += 5) if (Math.abs(x - AC) > 4) set(x, B + 1, WZ0 + 2, hash(x, 3, 63) < 0.5 ? "barrel[facing=up,open=false]" : "spruce_planks");
		occupy(PX0, PZ0, PX1, PZ1);
	}

	/** Allée pavée de la cour (rectangle x0..x1, z0..z1) : dalles de pierre mêlées. */
	void courtPath(int x0, int z0, int x1, int z1) {
		for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++)
			for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++) {
				double r = hash(x, z, 64);
				set(x, B, z, r < 0.45 ? "stone_bricks" : r < 0.62 ? "cracked_stone_bricks" : r < 0.88 ? "polished_andesite" : "smooth_stone");
			}
	}

	/** Terrain d'entraînement des soldats : bordure de pierre, cibles sur bottes de paille, râtelier, sacs de sable. */
	void trainingYard(int x0, int z0, int x1, int z1) {
		for (int z = z0; z <= z1; z++)
			for (int x = x0; x <= x1; x++) {
				boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
				set(x, B, z, edge ? "polished_andesite" : hash(x, z, 65) < 0.3 ? "coarse_dirt" : "packed_mud");
			}
		// cibles au fond (côté sud), face au nord
		for (int x = x0 + 3; x <= x1 - 3; x += 4) {
			set(x, B + 1, z1 - 1, "hay_block[axis=y]");
			set(x, B + 2, z1 - 1, "target[power=0]");
		}
		// râtelier d'armes : piquets, épées (boutons) et lances (paratonnerres)
		for (int z = z0 + 2; z <= z0 + 5; z++) {
			set(x0 + 1, B + 1, z, "spruce_fence");
			set(x0 + 1, B + 2, z, "lightning_rod[facing=up,powered=false,waterlogged=false]");
		}
		// sacs de sable le long du côté est
		for (int z = z0 + 2; z <= z1 - 2; z++) set(x1 - 1, B + 1, z, "mud_brick_slab[type=bottom,waterlogged=false]");
	}

	/** Mur d'enceinte : briques blanches, soubassement gris, corniche, deux petites portes cintrées au nord. */
	void walls() {
		for (int z = WZ0; z <= WZ1; z++)
			for (int x = WX0; x <= WX1; x++) {
				boolean w = x <= WX0 + 1 || x >= WX1 - 1 || z <= WZ0 + 1 || z >= WZ1 - 1;
				if (!w) continue;
				set(x, B, z, "polished_andesite");
				for (int y = B + 1; y <= WTOP; y++) {
					String b = y <= B + 2 ? "polished_andesite" : y == WTOP ? "smooth_quartz" : y == WTOP - 1 ? "clay" : "quartz_bricks";
					set(x, y, z, b);
				}
				boolean outer = x == WX0 || x == WX1 || z == WZ0 || z == WZ1;
				if (outer) {
					String f = z == WZ0 ? "north" : z == WZ1 ? "south" : x == WX0 ? "west" : "east";
					set(x, WTOP + 1, z, ((x + z) & 1) == 0 ? "smooth_quartz" : slab("smooth_quartz", false));
					if (!(x == WX0 || x == WX1) || !(z == WZ0 || z == WZ1)) {
						int ox = x + (f.equals("west") ? -1 : f.equals("east") ? 1 : 0), oz = z + (f.equals("north") ? -1 : f.equals("south") ? 1 : 0);
						if (air(ox, WTOP, oz)) set(ox, WTOP, oz, stairs("smooth_quartz", opposite(f), true));
					}
				}
				ground[z * NX + x] = B;
				occupied[z * NX + x] = true;
			}
		// tours d'angle (rondes, basses)
		for (int[] c : new int[][] {{WX0 + 1, WZ0 + 1}, {WX1 - 1, WZ0 + 1}, {WX0 + 1, WZ1 - 1}, {WX1 - 1, WZ1 - 1}})
			for (int z = c[1] - 3; z <= c[1] + 3; z++)
				for (int x = c[0] - 3; x <= c[0] + 3; x++) {
					double d = Math.hypot(x - c[0], z - c[1]);
					if (d > 3.3) continue;
					for (int y = B - 2; y <= WTOP + 3; y++) set(x, y, z, y <= B + 2 ? "polished_andesite" : y == WTOP + 1 ? "clay" : "quartz_bricks");
					if (d > 2.4) set(x, WTOP + 4, z, ((x + z) & 1) == 0 ? "smooth_quartz" : "air");
					else set(x, WTOP + 3, z, "smooth_quartz");
				}
		// petites portes cintrées dans le mur nord
		for (int cx : new int[] {GX0 - 11, GX1 + 11}) {
			for (int z = WZ0; z <= WZ0 + 1; z++) {
				fill(cx - 1, B + 1, z, cx + 1, B + 4, z, "air");
				set(cx - 1, B + 4, z, stairs("quartz", "east", true));
				set(cx + 1, B + 4, z, stairs("quartz", "west", true));
				for (int x = cx - 1; x <= cx + 1; x++) set(x, B, z, "polished_andesite");
			}
			for (int y = B + 1; y <= B + 5; y++) {
				set(cx - 2, y, WZ0 - 1, y == B + 5 ? "air" : "quartz_pillar[axis=y]");
				set(cx + 2, y, WZ0 - 1, y == B + 5 ? "air" : "quartz_pillar[axis=y]");
			}
			fill(cx - 2, B + 5, WZ0 - 1, cx + 2, B + 5, WZ0 - 1, "clay");
			set(cx, B + 6, WZ0 - 1, LANTERN);
		}
	}

	/** Portail : deux grands battants fermés avec la mouette et « MARINE », colonnes et linteau. */
	void gate() {
		int z = WZ0;
		// la corniche du mur ne passe pas devant les battants (elle cacherait la mouette)
		for (int x = GX0 - 2; x <= GX1 + 2; x++) fill(x, B + 1, z - 1, x, GTOP + 1, z - 1, "air");
		for (int x = GX0 - 2; x <= GX1 + 2; x++)
			for (int y = B + 1; y <= GTOP + 2; y++) {
				boolean col = x < GX0 || x > GX1;
				boolean lintel = y > GTOP;
				String b;
				if (col) b = y == GTOP + 2 || y == B + 1 ? "smooth_quartz" : (x == GX0 - 2 || x == GX1 + 2) ? "quartz_pillar[axis=y]" : "clay";
				else if (lintel) b = y == GTOP + 2 ? "smooth_quartz" : "clay";
				else b = x == AC ? "light_blue_terracotta" : (y == B + 1 || y == GTOP) ? "light_blue_terracotta" : "white_concrete";
				set(x, y, z, b);
				set(x, y, z + 1, col || lintel ? b : (x == AC ? "light_blue_terracotta" : "white_concrete"));
			}
		// chapiteaux et lanternes
		for (int x : new int[] {GX0 - 2, GX1 + 2}) {
			set(x, GTOP + 3, z, "smooth_quartz_slab[type=bottom,waterlogged=false]");
			set(x, GTOP + 4, z, LANTERN);
		}
		for (int x = GX0 - 3; x <= GX1 + 3; x++) set(x, GTOP + 2, z - 1, stairs("smooth_quartz", "south", true));
		// clous des battants
		for (int x = GX0 + 1; x <= GX1 - 1; x += 3) if (x != AC) set(x, B + 2, z - 1, "polished_blackstone_button[face=wall,facing=north,powered=false]");
		// dessin : mouette en haut, MARINE au milieu (lisibles depuis la place)
		String[] gull = GULL_SMALL;
		int gw = gull[0].length();
		for (int r = 0; r < gull.length; r++)
			for (int c = 0; c < gw; c++)
				if (gull[r].charAt(c) == '#') set(AC + gw / 2 - c, GTOP - 1 - r, z, MARINE_BLUE);
		textOnPlane("MARINE", AC, GTOP - 8, z, MARINE_BLUE);
	}

	/** Mouette de la Marine : deux ailes en arc qui s'enroulent aux bouts, le corps au milieu (17 x 6). */
	static final String[] GULL_SMALL = {
			".###.........###.",
			"#...##.....##...#",
			"#.#...##.##...#.#",
			"#..#....#....#..#",
			".##.....#.....##.",
			".......###......."};

	/** Même mouette, plus grande, sur la grande tour (21 x 7 : pas trop large pour la paroi courbe). */
	static final String[] GULL_BIG = {
			".###.............###.",
			"#...##.........##...#",
			"#.#...##.....##...#.#",
			"#..#....##.##....#..#",
			".##.......#.......##.",
			"..........#..........",
			".........###........."};

	/** Drapeau de la Marine : mouette en « W » bleue sur fond blanc (9 x 5). */
	static final String[] FLAG = {
			"#########",
			"#.#####.#",
			"##.#.#.##",
			"###.#.###",
			"#########"};

	static final Map<Character, String[]> FONT = new HashMap<>();
	static {
		FONT.put('M', new String[] {"#...#", "##.##", "#.#.#", "#...#", "#...#"});
		FONT.put('A', new String[] {".#.", "#.#", "###", "#.#", "#.#"});
		FONT.put('R', new String[] {"##.", "#.#", "##.", "#.#", "#.#"});
		FONT.put('I', new String[] {"###", ".#.", ".#.", ".#.", "###"});
		FONT.put('N', new String[] {"#..#", "##.#", "#.##", "#..#", "#..#"});
		FONT.put('E', new String[] {"###", "#..", "##.", "#..", "###"});
	}

	static int textWidth(String s) {
		int w = 0;
		for (char c : s.toCharArray()) w += FONT.get(c)[0].length() + 1;
		return w - 1;
	}

	/** Bitmap du texte (lignes de '#' et '.'). */
	static String[] textBitmap(String s) {
		int w = textWidth(s);
		StringBuilder[] rows = new StringBuilder[5];
		for (int r = 0; r < 5; r++) rows[r] = new StringBuilder(".".repeat(w));
		int x = 0;
		for (char c : s.toCharArray()) {
			String[] g = FONT.get(c);
			for (int r = 0; r < 5; r++)
				for (int k = 0; k < g[r].length(); k++) if (g[r].charAt(k) == '#') rows[r].setCharAt(x + k, '#');
			x += g[0].length() + 1;
		}
		String[] out = new String[5];
		for (int r = 0; r < 5; r++) out[r] = rows[r].toString();
		return out;
	}

	/** Texte sur la face nord d'un mur (lu depuis le nord : l'est est à gauche), première ligne à y. */
	void textOnPlane(String s, int cx, int y, int z, String block) {
		String[] bm = textBitmap(s);
		int w = bm[0].length();
		for (int r = 0; r < 5; r++)
			for (int c = 0; c < w; c++) if (bm[r].charAt(c) == '#') set(cx + w / 2 - c, y - r, z, block);
	}

	/** Bâtiment carré de la Marine : murs blancs, bandeau bleu-gris, fenêtres cintrées, toit plat à créneaux, canons. */
	void marineBlock(int x0, int z0, int w, int d, int floors, char face, boolean cannons) {
		int x1 = x0 + w - 1, z1 = z0 + d - 1, top = B + 4 * floors;
		occupy(x0, z0, x1, z1);
		for (int x = x0; x <= x1; x++)
			for (int z = z0; z <= z1; z++) {
				boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
				boolean corner = (x == x0 || x == x1) && (z == z0 || z == z1);
				set(x, B, z, edge ? "polished_andesite" : "smooth_stone");
				for (int y = B + 1; y <= top; y++) {
					int ry = (y - B - 1) % 4;
					if (!edge) { set(x, y, z, ry == 3 ? "smooth_stone" : "air"); continue; }
					set(x, y, z, corner ? "smooth_quartz" : y <= B + 1 ? "polished_andesite" : ry == 3 ? "clay" : "white_concrete");
				}
				// toit : parapet à créneaux
				set(x, top + 1, z, edge ? "white_concrete" : "smooth_stone_slab[type=bottom,waterlogged=false]");
				if (edge && ((x + z) & 1) == 0) set(x, top + 2, z, "smooth_quartz");
			}
		// fenêtres cintrées sur les quatre côtés
		for (char side : new char[] {'N', 'S', 'E', 'W'}) {
			int len = (side == 'N' || side == 'S') ? w : d;
			for (int f = 0; f < floors; f++)
				for (int a = 2; a < len - 2; a += 3) {
					int[] p = cell(side, a, x0, z0, x1, z1);
					int y = B + 4 * f + 2;
					if (f == 0 && side == face && Math.abs(a - len / 2) <= 1) continue;
					set(p[0], y, p[1], "glass_pane");
					set(p[0], y + 1, p[1], "glass_pane");
				}
		}
		int[] dp = cell(face, ((face == 'N' || face == 'S') ? w : d) / 2, x0, z0, x1, z1);
		String fd = facing(face);
		set(dp[0], B + 1, dp[1], door("dark_oak", fd, false, false));
		set(dp[0], B + 2, dp[1], door("dark_oak", fd, true, false));
		int[] nn = normal(face);
		set(dp[0] + nn[0], B + 3, dp[1] + nn[1], HANGING);
		set(dp[0], B + 3, dp[1], "clay");
		// échelle intérieure jusqu'au toit
		int lx = x0 + 1, lz = z0 + 1;
		for (int y = B + 1; y <= top; y++) set(lx, y, lz, "ladder[facing=south,waterlogged=false]");
		set(lx, top + 1, lz, "air");
		set(lx, top + 1, lz, trapdoor("spruce", "south", false).replace("half=bottom", "half=top"));
		if (cannons) {
			cannon(x0 + 4, top + 1, z0 + 2, 0, -1);
			cannon(x1 - 4, top + 1, z0 + 2, 0, -1);
			cannon((x0 + x1) / 2, top + 1, z0 + 2, 0, -1);
			smallFlag((x0 + x1) / 2, top + 1, z1 - 2);
		}
		for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) ground[z * NX + x] = B;
	}

	/** Canon : affût de bois sombre, roues, fût noir pointé vers (dx, dz). */
	void cannon(int x, int y, int z, int dx, int dz) {
		int px = dz != 0 ? 1 : 0, pz = dx != 0 ? 1 : 0;
		String along = dx != 0 ? "x" : "z";
		set(x, y, z, "dark_oak_planks");
		set(x - dx, y, z - dz, "dark_oak_planks");
		for (int s = -1; s <= 1; s += 2) {
			String f = dx != 0 ? (s < 0 ? "north" : "south") : (s < 0 ? "west" : "east");
			set(x + px * s, y, z + pz * s, "dark_oak_trapdoor[facing=" + f + ",half=bottom,open=true,powered=false,waterlogged=false]");
		}
		for (int k = -1; k <= 2; k++) set(x + dx * k, y + 1, z + dz * k, k == 2 ? "polished_blackstone_wall[up=true,north=none,south=none,east=none,west=none,waterlogged=false]" : "polished_basalt[axis=" + along + "]");
		set(x - dx * 2, y + 1, z - dz * 2, "polished_blackstone_button[face=wall,facing=" + (dx > 0 ? "west" : dx < 0 ? "east" : dz > 0 ? "north" : "south") + ",powered=false]");
	}

	/** Gros canon de tour : affût 3 x 3, fût épais (en croix) vers l'est (dir = 1) ou l'ouest (dir = -1). */
	void bigCannon(int x, int y, int z, int dir, boolean wheels) {
		for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) set(x + dx, y, z + dz, "dark_oak_planks");
		for (int k = -1; k <= 5; k++) {
			set(x + dir * k, y + 1, z, k == 5 ? "polished_blackstone_wall[up=true,north=none,south=none,east=none,west=none,waterlogged=false]" : "polished_basalt[axis=x]");
			if (k >= 0 && k <= 3) {
				set(x + dir * k, y + 1, z - 1, "polished_basalt[axis=x]");
				set(x + dir * k, y + 1, z + 1, "polished_basalt[axis=x]");
				set(x + dir * k, y + 2, z, "polished_basalt[axis=x]");
			}
		}
		if (wheels) for (int s = -1; s <= 1; s += 2) set(x, y, z + 2 * s, "dark_oak_trapdoor[facing=" + (s < 0 ? "north" : "south") + ",half=bottom,open=true,powered=false,waterlogged=false]");
	}

	/** Petit drapeau de la Marine (blanc, mouette bleue) sur un mât. */
	void smallFlag(int x, int y, int z) {
		fill(x, y, z, x, y + 5, z, "dark_oak_fence");
		for (int dx = 1; dx <= 4; dx++)
			for (int dy = 3; dy <= 5; dy++) set(x + dx, y + dy, z, (dx == 2 || dx == 3) && dy == 4 ? "blue_wool" : "white_wool");
	}

	/** Grand mât de la cour avec le drapeau de la Marine. */
	void flagpole(int x, int z, int h) {
		set(x, B + 1, z, "stone_bricks");
		for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (dx != 0 || dz != 0) set(x + dx, B + 1, z + dz, slab("stone_brick", false));
		fill(x, B + 2, z, x, B + 2 + h, z, "iron_bars");
		set(x, B + 3 + h, z, "lightning_rod[facing=up,powered=false,waterlogged=false]");
		String[] flag = FLAG;
		for (int r = 0; r < flag.length; r++)
			for (int c = 0; c < flag[r].length(); c++) set(x + 1 + c, B + 2 + h - r, z, flag[r].charAt(c) == '#' ? "white_wool" : "blue_wool");
		occupy(x - 1, z - 1, x + 1, z + 1);
	}

	/** Poteau où Zoro était attaché : croix de bois, cordes, enclos de piquets. */
	void zoroPost(int cx, int cz) {
		for (int dx = -4; dx <= 4; dx++)
			for (int dz = -4; dz <= 4; dz++) {
				boolean ring = Math.max(Math.abs(dx), Math.abs(dz)) == 4;
				if (ring) set(cx + dx, B + 1, cz + dz, dx == 0 && dz == -4 ? "spruce_fence_gate[facing=north,in_wall=false,open=true,powered=false]" : "spruce_fence");
				else set(cx + dx, B, cz + dz, "coarse_dirt");
			}
		fill(cx, B + 1, cz, cx, B + 5, cz, "stripped_dark_oak_log[axis=y]");
		for (int dx = -2; dx <= 2; dx++) if (dx != 0) set(cx + dx, B + 4, cz, "stripped_dark_oak_log[axis=x]");
		set(cx - 2, B + 3, cz, "iron_chain[axis=y,waterlogged=false]");
		set(cx + 2, B + 3, cz, "iron_chain[axis=y,waterlogged=false]");
		set(cx, B + 2, cz - 1, "tripwire[attached=false,disarmed=false,east=false,north=false,powered=false,south=false,west=false]");
		occupy(cx - 4, cz - 4, cx + 4, cz + 4);
	}

	/**
	 * Tour conique évasée (en cloche), creuse, blanc bleuté à rayures bleu-gris en biais, fenêtres cintrées, porte vers la
	 * cour ; la grande : balcon en anneau, « MARINE » et la mouette côté ville, tourelle à coupole, drapeau, trois canons ;
	 * la petite : gros canon et petits drapeaux.
	 */
	void tower(int cx, int cz, double rb, double rt, int y0, int y1, boolean big) {
		int seed = big ? 1 : 2;
		String[] text = textBitmap("MARINE");
		int textTop = y0 + 26, gullTop = textTop + 9;
		for (int y = y0 - 1; y <= y1; y++) {
			double r = radius(rb, rt, y0, y1, y), rUp = y < y1 ? radius(rb, rt, y0, y1, y + 1) : -1;
			int R = (int) Math.ceil(r) + 1;
			for (int dz = -R; dz <= R; dz++)
				for (int dx = -R; dx <= R; dx++) {
					double d = Math.hypot(dx, dz);
					if (d > r + 0.4) continue;
					int x = cx + dx, z = cz + dz;
					if (y == y0 - 1 || y == y1) { set(x, y, z, d > r - 1 ? "white_concrete" : "smooth_stone"); continue; }
					if (d <= r - 2.4) {
						int fl = (y - y0) % 6;
						set(x, y, z, fl == 0 && y > y0 ? "spruce_planks" : "air");
						continue;
					}
					boolean outer = d > r - 0.9 || Math.hypot(dx + Integer.signum(dx), dz) > r + 0.4 || Math.hypot(dx, dz + Integer.signum(dz)) > r + 0.4 || d > rUp + 0.4;
					String b = "white_concrete";
					if (outer) {
						double th = Math.atan2(dx, -dz);   // 0 au nord (vers la ville), positif vers l'est
						double u = th * r;                  // abscisse le long de la paroi (blocs)
						int col = (int) Math.floor(text[0].length() / 2.0 - u + 0.5);
						int gcol = (int) Math.floor(GULL_BIG[0].length() / 2.0 - u + 0.5);
						boolean clear = big && Math.abs(u) < 17 && y >= textTop - 7 && y <= gullTop + 2;
						if (big && y <= textTop && y > textTop - 5 && col >= 0 && col < text[0].length() && text[textTop - y].charAt(col) == '#') b = MARINE_BLUE;
						else if (big && y <= gullTop && y > gullTop - GULL_BIG.length && gcol >= 0 && gcol < GULL_BIG[0].length()
								&& GULL_BIG[gullTop - y].charAt(gcol) == '#') b = MARINE_BLUE;
						else if (!clear && stroke(u, y, seed)) b = "light_blue_terracotta";
					}
					set(x, y, z, b);
				}
		}
		occupy(cx - (int) rb - 1, cz - (int) rb - 1, cx + (int) rb + 1, cz + (int) rb + 1);
		// fenêtres cintrées (rangées décalées), percées dans la paroi
		int rowsN = big ? 8 : 5;
		for (int k = 0; k < rowsN; k++) {
			int wy = y0 + 4 + k * 7;
			if (wy + 2 >= y1) break;
			double r = radius(rb, rt, y0, y1, wy);
			int n = Math.max(5, (int) (2 * Math.PI * r / 7));
			for (int i = 0; i < n; i++) {
				double th = 2 * Math.PI * (i + (k % 2) * 0.5) / n;
				double u = (th > Math.PI ? th - 2 * Math.PI : th) * r;
				if (big && Math.abs(u) < 17 && wy + 2 >= textTop - 7 && wy <= gullTop + 2) continue;
				window(cx, cz, th, wy, rb, rt, y0, y1);
			}
		}
		// porte vers la cour (au nord)
		double r0 = radius(rb, rt, y0, y1, y0);
		for (int dz = -(int) r0 - 1; dz <= -(int) r0 + 3; dz++)
			for (int dx = -1; dx <= 1; dx++) {
				fill(cx + dx, y0, cz + dz, cx + dx, y0 + 3, cz + dz, "air");
				set(cx + dx, y0 - 1, cz + dz, "polished_andesite");
			}
		int fz = cz - (int) r0;
		for (int dx = -1; dx <= 1; dx++) set(cx + dx, y0 + 4, fz, "clay");
		set(cx - 1, y0 + 3, fz, stairs("quartz", "east", true));
		set(cx + 1, y0 + 3, fz, stairs("quartz", "west", true));
		set(cx, y0 + 3, fz - 1, HANGING);
		// pilier central et échelle droite (côté nord du pilier) jusqu'au sommet
		for (int y = y0; y <= y1; y++) {
			set(cx, y, cz, "white_concrete");
			set(cx, y, cz - 1, "ladder[facing=north,waterlogged=false]");
		}
		// sommet : terrasse, parapet
		for (int dz = -(int) rt - 1; dz <= (int) rt + 1; dz++)
			for (int dx = -(int) rt - 1; dx <= (int) rt + 1; dx++) {
				double d = Math.hypot(dx, dz);
				if (d > rt + 0.4) continue;
				if (d > rt - 0.6) {
					set(cx + dx, y1 + 1, cz + dz, "white_concrete");
					if (((dx + dz) & 1) == 0) set(cx + dx, y1 + 2, cz + dz, "clay");
				}
			}
		if (big) {
			// balcon en anneau (garde-corps de fer) au tiers de la hauteur
			int by = y0 + 12;
			double r = radius(rb, rt, y0, y1, by);
			for (int dz = -(int) r - 3; dz <= (int) r + 3; dz++)
				for (int dx = -(int) r - 3; dx <= (int) r + 3; dx++) {
					double d = Math.hypot(dx, dz);
					if (d > r + 0.4 && d <= r + 2.4) set(cx + dx, by, cz + dz, "smooth_quartz");
					if (d > r + 1.5 && d <= r + 2.4) set(cx + dx, by + 1, cz + dz, "iron_bars");
				}
			// porte-fenêtre sur le balcon, côté ville
			for (int dz = -(int) r - 1; dz <= -(int) r + 3; dz++) fill(cx, by + 1, cz + dz, cx, by + 2, cz + dz, "air");
			set(cx, by + 1, cz - (int) Math.round(r), "glass_pane");
			set(cx, by + 2, cz - (int) Math.round(r), "glass_pane");
			// tourelle à coupole, drapeau
			int ty = y1 + 1;
			for (int y = ty; y <= ty + 6; y++)
				for (int dz = -3; dz <= 3; dz++)
					for (int dx = -3; dx <= 3; dx++) {
						double d = Math.hypot(dx, dz);
						if (d > 3.3) continue;
						set(cx + dx, y, cz + dz, d > 2.3 ? (y == ty + 5 ? "terracotta" : "white_terracotta") : "air");
					}
			// (tourelle beige à coupole brune, comme dans l'animé) porte côté échelle, fenêtres sur les trois autres faces
			for (int dx = -1; dx <= 1; dx++) for (int y = ty; y <= ty + 1; y++) set(cx + dx, y, cz - 3, "air");
			for (int[] w : new int[][] {{0, -3}, {3, 0}, {-3, 0}, {0, 3}}) {
				set(cx + w[0], ty + 3, cz + w[1], "glass_pane");
				if (w[1] != -3) set(cx + w[0], ty + 2, cz + w[1], "glass_pane");
			}
			for (int dy = 0; dy <= 3; dy++)
				for (int dz = -4; dz <= 4; dz++)
					for (int dx = -4; dx <= 4; dx++) {
						double d = Math.sqrt(dx * dx + dz * dz + dy * dy * 1.6);
						if (d <= 3.6 && (dy > 0 || Math.hypot(dx, dz) <= 3.6)) set(cx + dx, ty + 7 + dy, cz + dz, d > 2.6 || dy == 0 ? "terracotta" : "white_terracotta");
					}
			fill(cx, ty + 10, cz, cx, ty + 17, cz, "iron_bars");
			set(cx, ty + 18, cz, "lightning_rod[facing=up,powered=false,waterlogged=false]");
			String[] flag = FLAG;
			for (int r2 = 0; r2 < flag.length; r2++)
				for (int c = 0; c < flag[r2].length(); c++) set(cx + 1 + c, ty + 17 - r2, cz, flag[r2].charAt(c) == '#' ? "white_wool" : "blue_wool");
			// trois gros canons sur la terrasse, côté est (à gauche vu de la ville, comme dans l'animé)
			for (int dz : new int[] {-4, 0, 4}) bigCannon(cx + 5, y1 + 1, cz + dz, 1, false);
		} else {
			// gros canon vers l'ouest (au sud de la sortie de l'échelle), petits drapeaux sur le rebord
			bigCannon(cx, y1 + 1, cz + 2, -1, true);
			smallFlag(cx + 3, y1 + 2, cz - 3);
			smallFlag(cx - 4, y1 + 2, cz - 2);
			smallFlag(cx + 2, y1 + 2, cz + 4);
		}
	}

	/** Passerelle couverte entre les deux tours, au niveau du balcon de la grande. */
	void bridge() {
		int y = B + 13, z = (T1Z + T2Z) / 2;
		double r1 = radius(T1RB, T1RT, B + 1, T1Y, y + 1), r2 = radius(T2RB, T2RT, B + 1, T2Y, y + 1);
		for (int x = T2X + 4; x <= T1X - 4; x++) {
			double d1 = Math.hypot(x - T1X, z - T1Z), d2 = Math.hypot(x - T2X, z - T2Z);
			boolean gap = d1 > r1 + 0.4 && d2 > r2 + 0.4;
			for (int dz = -1; dz <= 1; dz++) {
				if (!gap && dz != 0) continue;
				if (gap || empty(x, y, z + dz) || !get(x, y, z + dz).contains("planks")) set(x, y, z + dz, "smooth_quartz");
				if (gap && dz != 0) set(x, y + 1, z + dz, "iron_bars");
				if (gap && dz != 0) set(x, y + 4, z + dz, slab("smooth_quartz", false));
			}
			fill(x, y + 1, z, x, y + 2, z, "air");
			if (gap) set(x, y + 4, z, slab("smooth_quartz", false));
		}
	}

	/**
	 * Profil en cloche des tours (animé) : corps large qui se resserre en épaules arrondies vers le sommet, pied
	 * légèrement évasé. rb = rayon au sol (pied compris), rt = rayon de la terrasse du sommet.
	 */
	static double radius(double rb, double rt, int y0, int y1, int y) {
		double t = Math.max(0, Math.min(1, (y - y0) / (double) (y1 - y0)));
		double flare = Math.min(2.5, rb * 0.12);
		return rt + (rb - flare - rt) * (1 - Math.pow(t, 1.5)) + flare * Math.pow(1 - t, 6);
	}

	/**
	 * Rayures des tours (manga, animé) : traits de pinceau en biais, effilés aux deux bouts, bien séparés les uns des
	 * autres. (u, y) : position sur la paroi déroulée (u en blocs le long de la paroi, vers l'est).
	 */
	static boolean stroke(double u, double y, int seed) {
		double a = Math.toRadians(28), ca = Math.cos(a), sa = Math.sin(a);
		double s = u * ca + y * sa, t = -u * sa + y * ca;   // s le long du trait, t en travers
		double rowH = 6.5, cell = 19;
		int k = (int) Math.floor(t / rowH);
		double ft = t - k * rowH;
		double s2 = s + hash(k, seed, 5) * cell;
		int m = (int) Math.floor(s2 / cell);
		double fs = s2 - m * cell;
		if (hash(k, m, seed + 7) < 0.14) return false;
		double len = cell * (0.6 + 0.3 * hash(k, m, seed + 9));
		double along = (fs - (cell - len) * hash(m, k, seed + 11)) / len;
		if (along < 0 || along > 1) return false;
		double thick = 2.4 + 1.6 * hash(k, m, seed + 13);
		double taper = Math.pow(Math.sin(Math.PI * along), 0.75);
		double mid = rowH / 2 + (hash(k, m, seed + 15) - 0.5) * 2;
		return Math.abs(ft - mid) < thick * taper / 2;
	}

	/** Fenêtre cintrée : percée de la paroi à l'angle th, vitre en façade, linteau en arc. */
	void window(int cx, int cz, double th, int wy, double rb, double rt, int y0, int y1) {
		double sx = Math.sin(th), sz = -Math.cos(th);
		for (int dy = 0; dy <= 1; dy++) {
			double r = radius(rb, rt, y0, y1, wy + dy);
			int lastX = 0, lastZ = 0;
			boolean any = false;
			for (double k = r - 3.0; k <= r + 0.3; k += 0.35) {
				int x = cx + (int) Math.round(sx * k), z = cz + (int) Math.round(sz * k);
				if (Math.hypot(x - cx, z - cz) > r + 0.4) continue;
				set(x, wy + dy, z, "air");
				lastX = x;
				lastZ = z;
				any = true;
			}
			if (any) set(lastX, wy + dy, lastZ, "glass_pane");
			if (any && dy == 1) set(lastX, wy + 2, lastZ, "light_blue_terracotta");
		}
	}

	// =================================================================================================== nature

	void tree(int x, int z, int y, String kind) {
		int h = 4 + (int) (hash(x, 8, z) * 3);
		fill(x, y, z, x, y + h, z, kind + "_log[axis=y]");
		double r = 2.2 + hash(x, 10, z) * 1.2;
		for (int dx = -4; dx <= 4; dx++)
			for (int dz = -4; dz <= 4; dz++)
				for (int dy = -2; dy <= 2; dy++) {
					double d = Math.hypot(dx, dz) / r + Math.abs(dy) / 2.2;
					if (d <= 1 && air(x + dx, y + h + dy, z + dz)) set(x + dx, y + h + dy, z + dz, leaves(kind));
				}
	}

	void bushAt(int x, int z, int y) {
		String l = hash(x, z, 71) < 0.5 ? leaves("azalea") : leaves("flowering_azalea");
		for (int dx = -1; dx <= 1; dx++)
			for (int dz = -1; dz <= 1; dz++) {
				if (Math.abs(dx) + Math.abs(dz) == 2 && hash(x + dx, z + dz, 72) < 0.6) continue;
				if (air(x + dx, y, z + dz)) set(x + dx, y, z + dz, l);
			}
		if (air(x, y + 1, z)) set(x, y + 1, z, l);
	}

	boolean freeAround(int x, int z, int r) {
		for (int dz = -r; dz <= r; dz++) for (int dx = -r; dx <= r; dx++) if (occ(x + dx, z + dz)) return false;
		return true;
	}

	void nature() {
		for (int z = 2; z < NZ - 2; z++)
			for (int x = 2; x < NX - 2; x++) {
				if (!land(x, z) || occ(x, z)) continue;
				int t = top(x, z);
				if (!get(x, t, z).startsWith("minecraft:grass_block") || !empty(x, t + 1, z)) continue;
				int d = dP(x, z);
				double r = hash(x, 12, z);
				boolean south = z > SIDE_END + 10 || d < 12 && z > PZ0 + 20;
				boolean slope = d > 0 && d < 12;
				double forest = noise(x / 14.0, z / 14.0, 13);
				double pTree = south ? (forest > 0.45 ? 0.05 : 0.012) : slope ? 0.022 : 0.012;
				if (r < pTree && freeAround(x, z, 2)) {
					double k = hash(x, 15, z);
					tree(x, z, t + 1, k < 0.25 ? "birch" : k < 0.4 ? "dark_oak" : k < 0.5 ? "cherry" : "oak");
				} else if (r > 0.9 && r < 0.93 && (slope || south)) bushAt(x, z, t + 1);
				else if (r > 0.94 && r < 0.97) set(x, t + 1, z, "short_grass");
				else if (r > 0.97 && r < 0.985) set(x, t + 1, z, new String[] {"poppy", "dandelion", "oxeye_daisy", "azure_bluet", "cornflower"}[(int) (hash(x, 16, z) * 5)]);
				else if (r > 0.985 && r < 0.99) set(x, t + 1, z, "bush");
			}
		// lampadaires le long des rues en terrasses
		for (int[] rg : RINGS)
			for (int z = 0; z < NZ; z++)
				for (int x = 0; x < NX; x++) {
					if (dP(x, z) != rg[1] || !land(x, z) || top(x, z) != rg[2] || (x * 5 + z * 3) % 17 != 0) continue;
					if (!empty(x, rg[2] + 1, z) || x >= AX0 - 1 && x <= AX1 + 1) continue;
					lamp(x, rg[2], z);
				}
		for (int z = 60; z <= 136; z += 11)
			for (int x : new int[] {AX0, AX1}) if (empty(x, aveLevel(z) + 1, z) && aveLevel(z) == aveLevel(z + 1) && aveLevel(z) == aveLevel(z - 1)) lamp(x, aveLevel(z), z);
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
		for (String k : new String[] {"stairs", "slab", "fence", "pane", "bars", "door", "lantern", "leaves", "ladder", "grass", "poppy", "dandelion",
				"potted", "wall[", "barrel", "carpet", "torch", "flower", "tulip", "bluet", "cornflower", "daisy", "banner", "chain", "candle", "rod", "lectern",
				"cauldron", "loom", "trapdoor", "button", "bush", "campfire", "cake", "pot", "tripwire", "pressure_plate", "composter"}) {
			if (s.contains(k) && !s.contains("grass_block")) return false;
		}
		return true;
	}

	/** Barrières et vitres : liaisons calculées (le jeu ne met pas à jour les voisins pendant la génération). */
	void connect() {
		for (int y = 0; y < H; y++)
			for (int z = 0; z < NZ; z++)
				for (int x = 0; x < NX; x++) {
					String s = get(x, y, z);
					boolean f = fenceLike(s), p = paneLike(s);
					if (!f && !p) continue;
					String base = s.contains("[") ? s.substring(0, s.indexOf('[')) : s;
					StringBuilder b = new StringBuilder(base).append('[');
					for (int i = 0; i < 4; i++) {
						String n = get(x + DD[i][0], y, z + DD[i][1]);
						boolean c = solid(n) || (f ? fenceLike(n) || n.contains("fence_gate") : paneLike(n));
						b.append(DIRS[i]).append('=').append(c).append(',');
					}
					b.append("waterlogged=false]");
					set(x, y, z, b.toString());
				}
	}

	// =================================================================================================== écriture

	void write() throws Exception {
		int TX = NX / 16, TZ = NZ / 16;
		ByteArrayOutputStream bo = new ByteArrayOutputStream();
		DataOutputStream out = new DataOutputStream(bo);
		out.writeBytes("MPSK");
		out.writeInt(2);
		out.writeInt(TX);
		out.writeInt(TZ);
		out.writeInt(0);
		out.writeInt(H);
		out.writeInt(pal.size());
		for (String s : pal) out.writeUTF(s);
		short water = id("minecraft:water"), airId = 0;
		int used = 0;
		for (int tz = 0; tz < TZ; tz++)
			for (int tx = 0; tx < TX; tx++) {
				boolean any = false;
				byte[] raw = new byte[16 * 16 * H * 2];
				for (int y = 0; y < H; y++)
					for (int z = 0; z < 16; z++)
						for (int x = 0; x < 16; x++) {
							short v = vox[(y * NZ + tz * 16 + z) * NX + tx * 16 + x];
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
		System.out.printf("Shells Town : %d x %d chunks (%d non vides), %d blocs de haut, %d états de blocs, %d maisons, %d Ko -> %s%n", TX, TZ, used, H,
				pal.size(), houses, bo.size() / 1024, OUT);
	}

	/** Vue de dessus (couleur du bloc le plus haut, ombrage selon la hauteur). */
	void preview(Path png) throws Exception {
		int S = 3;
		BufferedImage img = new BufferedImage(NX * S, NZ * S, BufferedImage.TYPE_INT_RGB);
		for (int z = 0; z < NZ; z++)
			for (int x = 0; x < NX; x++) {
				int y = H - 1;
				while (y > 0 && get(x, y, z).equals("minecraft:air")) y--;
				int c = color(get(x, y, z));
				double sh = 0.7 + 0.6 * (y - W) / 60.0;
				int rr = Math.min(255, (int) (((c >> 16) & 255) * sh)), gg = Math.min(255, (int) (((c >> 8) & 255) * sh)), bb = Math.min(255, (int) ((c & 255) * sh));
				for (int k = 0; k < S * S; k++) img.setRGB(x * S + k % S, z * S + k / S, rr << 16 | gg << 8 | bb);
			}
		ImageIO.write(img, "png", png.toFile());
	}

	static int color(String s) {
		String n = s.replace("minecraft:", "");
		if (n.contains("[")) n = n.substring(0, n.indexOf('['));
		if (n.equals("water")) return 0x2F6FD8;
		if (n.startsWith("grass_block") || n.equals("short_grass") || n.equals("bush")) return 0x5DA03A;
		if (n.contains("leaves")) return 0x2E7E2E;
		if (n.equals("sand")) return 0xE2D59A;
		if (n.startsWith("cinnabar")) return 0xA03A36;
		if (n.contains("oxidized_cut_copper")) return 0x4F997E;
		if (n.startsWith("sulfur")) return 0xBAA75B;
		if (n.startsWith("resin")) return 0xCD5818;
		if (n.startsWith("brick")) return 0x966153;
		if (n.startsWith("deepslate_tile")) return 0x404044;
		if (n.equals("light_blue_terracotta")) return 0x716C89;
		if (n.equals("blue_terracotta")) return 0x4A3B5B;
		if (n.equals("clay")) return 0xA0A6B3;
		if (n.contains("white_concrete") || n.contains("calcite") || n.contains("quartz")) return 0xE4E6E6;
		if (n.equals("packed_mud") || n.equals("coarse_dirt") || n.equals("dirt")) return 0x8E6B50;
		if (n.equals("gravel")) return 0x8A8480;
		if (n.contains("spruce") || n.contains("oak")) return 0x6E4E2E;
		if (n.contains("diorite") || n.contains("smooth_stone")) return 0xC8C8C8;
		if (n.contains("andesite") || n.contains("stone_brick") || n.equals("cobblestone") || n.equals("stone") || n.equals("tuff")) return 0x8C8C8C;
		if (n.contains("wool")) return 0xE0E0E0;
		return 0x9C9C9C;
	}

	public static void main(String[] args) throws Exception {
		MakeShellsTown m = new MakeShellsTown();
		m.terrain();
		m.harbor();
		m.base();
		m.streets();
		m.market();
		m.restaurant();
		m.rows();
		m.nature();
		m.connect();
		m.write();
		if (args.length > 0) m.preview(Path.of(args[0]));
		System.out.printf("Rika : 133 %d 118 (avenue %d) ; cour : sol %d%n", aveLevel(118) + 1, aveLevel(118), B);
	}
}
