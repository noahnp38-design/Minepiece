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
 * Île de Loguetown (East Blue, « la ville du commencement et de la fin ») : construit toute l'île bloc par bloc et
 * l'écrit au format des îles pré-construites du mod (minepiece/structures/loguetown.bin : palette + une colonne de chunk
 * compressée par tuile 16 x 16, indices sur 16 bits). Le jeu la pose chunk par chunk en pleine mer (Loguetown).
 *
 *   java tools/MakeLoguetown.java [aperçu.png]        (depuis la racine du projet)
 *
 * Contenu (d'après la carte de Loguetown, l'anime et les images de référence) :
 *  - au nord, une montagne : falaises rocheuses, plateau herbeux et bosquets ; forêt sur les collines du nord-ouest ;
 *  - la ville fortifiée au pied de la montagne : muraille crénelée à tours rondes, portes ;
 *  - la base de la Marine : quatre ailes blanches à toits bleus autour d'une cour-jardin à fontaine, pavillon central à
 *    passage voûté et inscription « MARINE », deux tours rondes ;
 *  - la grande place : l'échafaud où Gol D. Roger fut exécuté (plateforme sur pilotis croisillonnés, escalier, carcan),
 *    deux fontaines, étals du marché, réverbères ; immeubles à arcades tout autour ;
 *  - les quartiers : immeubles de 2 à 4 étages (crème, blanc, rose, ocre, bleu pâle, brique ; toits rouges, orange,
 *    bleus, gris), volets, enseignes à auvents rayés, cours intérieures ; église à dôme orange ; quartier ouest à toits
 *    bleus et grosse tour ronde, jardin ;
 *  - le port : quais de pierre, pontons de bois, entrepôts, phare, et l'enseigne « LOGUETOWN » au-dessus de la porte du
 *    port ; à l'est, un chemin côtier qui monte à une tour de guet rouge.
 *
 * Repère du fichier : x d'ouest en est, z du nord au sud, y = 0 au fond ; eau jusqu'à y = W (niveau de la mer - 1).
 */
public class MakeLoguetown {
	static final Path ROOT = Path.of(System.getProperty("user.dir"));
	static final Path OUT = ROOT.resolve("src/main/resources/minepiece/structures/loguetown.bin");
	/** Taille de l'île en blocs (20 x 20 chunks), hauteur stockée, dernière couche d'eau. */
	static final int N = 320, H = 112, W = 10;
	/** Sol de la ville (bloc du dessus) et dessus des quais. */
	static final int G = W + 4, Q = W + 2;

	final short[] vox = new short[N * N * H];
	final List<String> pal = new ArrayList<>();
	final Map<String, Short> ids = new HashMap<>();
	/** Colonnes prises (bâtiments, places, ouvrages) : ni immeuble par-dessus, ni arbre. */
	final boolean[] occupied = new boolean[N * N];
	final int[] ground = new int[N * N];

	MakeLoguetown() {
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

	void occupy(int x0, int z0, int x1, int z1) {
		for (int z = Math.max(0, Math.min(z0, z1)); z <= Math.min(N - 1, Math.max(z0, z1)); z++)
			for (int x = Math.max(0, Math.min(x0, x1)); x <= Math.min(N - 1, Math.max(x0, x1)); x++) occupied[z * N + x] = true;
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

	// =================================================================================================== plan de la ville

	/** Tracé de la muraille (ligne médiane) : la ville est à l'intérieur ; pas de mur au pied de la montagne. */
	static final int[][] POLY = {{40, 120}, {88, 120}, {116, 92}, {236, 92}, {262, 118}, {262, 228}, {232, 258}, {88, 258}, {88, 198}, {40, 198}};
	/** Segments de muraille : le pourtour sauf le pied de la montagne, et le mur du quartier ouest. */
	static final int[][] WALLS = {{40, 120, 88, 120}, {88, 120, 116, 92}, {236, 92, 262, 118}, {262, 118, 262, 228}, {262, 228, 232, 258},
			{232, 258, 88, 258}, {88, 258, 88, 198}, {88, 198, 40, 198}, {40, 198, 40, 120}, {88, 120, 88, 198}};

	record Gate(int x, int z, int half, int h) {}

	/** Portes : du port (grande porte), du quai ouest, de l'ouest, du nord-est (chemin de la tour de guet), du quartier ouest. */
	static final Gate[] GATES = {new Gate(170, 258, 3, 7), new Gate(88, 230, 2, 5), new Gate(40, 176, 2, 5), new Gate(249, 105, 2, 5),
			new Gate(88, 142, 2, 5), new Gate(88, 178, 2, 5)};

	/** Grande place et avenue du port. */
	static final int PX0 = 105, PX1 = 236, PZ0 = 156, PZ1 = 214;
	static final int AX0 = 163, AX1 = 177;
	/** Échafaud de Roger (centre) et fontaines de la place. */
	static final int SCX = 170, SCZ = 167;
	static final int[][] FOUNTAINS = {{136, 192}, {204, 192}};

	static boolean inside(double px, double pz) {
		boolean c = false;
		for (int i = 0, j = POLY.length - 1; i < POLY.length; j = i++) {
			double xi = POLY[i][0], zi = POLY[i][1], xj = POLY[j][0], zj = POLY[j][1];
			if ((zi > pz) != (zj > pz) && px < (xj - xi) * (pz - zi) / (zj - zi) + xi) c = !c;
		}
		return c;
	}

	static boolean inside(int x, int z) {
		return inside(x + 0.5, z + 0.5);
	}

	static double wallDist(int x, int z) {
		double best = 1e9;
		for (int[] s : WALLS) {
			double ax = s[0], az = s[1], bx = s[2], bz = s[3];
			double vx = bx - ax, vz = bz - az, len2 = vx * vx + vz * vz;
			double t = Math.max(0, Math.min(1, ((x - ax) * vx + (z - az) * vz) / len2));
			best = Math.min(best, Math.hypot(x - ax - t * vx, z - az - t * vz));
		}
		return best;
	}

	static boolean town(int x, int z) {
		return inside(x, z) && wallDist(x, z) > 1.6;
	}

	static boolean plaza(int x, int z) {
		return x >= PX0 && x <= PX1 && z >= PZ0 && z <= PZ1;
	}

	static boolean avenue(int x, int z) {
		return x >= AX0 && x <= AX1 && z > PZ1 && z <= 257;
	}

	/** Quais (hors les murs, au niveau Q) : quai ouest, quai sud, et l'angle sud-est. */
	static boolean quay(int x, int z) {
		if (inside(x, z) || wallDist(x, z) <= 1.6) return false;
		return (x >= 62 && x <= 86 && z >= 199 && z <= 282) || (x >= 62 && x <= 252 && z >= 259 && z <= 282) || (x >= 228 && x <= 256 && z >= 232 && z <= 282);
	}

	// =================================================================================================== terrain

	/** < 1 : terre ; ville (rectangle arrondi), montagne au nord, collines du nord-ouest, côte est, butte de la tour de guet. */
	static double shape(int x, int z) {
		double n = 0.08 * (noise(x / 20.0, z / 20.0, 3) - 0.5) + 0.04 * (noise(x / 7.0, z / 7.0, 4) - 0.5);
		double townE = Math.pow(Math.pow(Math.abs(x - 151) / 116.0, 6) + Math.pow(Math.abs(z - 174) / 88.0, 6), 1 / 6.0);
		if (z > 204 && x < 62) townE += (62 - x) / 14.0 * smooth(204, 214, z);   // anse du quai ouest (pontons sur l'eau)
		double mount = Math.hypot((x - 170) / 128.0, (z - 62) / 52.0) + n;
		double nw = Math.hypot((x - 66) / 52.0, (z - 100) / 74.0) + n;
		double east = Math.hypot((x - 274) / 32.0, (z - 150) / 110.0) + n;
		double knoll = Math.hypot((x - 284) / 22.0, (z - 70) / 22.0) + n;
		return Math.min(townE * 0.97, Math.min(Math.min(mount, nw), Math.min(east, knoll)));
	}

	record Hill(double x, double z, double r, double h, boolean flat) {}

	static final Hill[] HILLS = {new Hill(64, 82, 40, 12, false), new Hill(100, 48, 30, 22, false), new Hill(284, 70, 18, 12, true),
			new Hill(26, 150, 18, 5, false)};

	void terrain() {
		for (int z = 0; z < N; z++)
			for (int x = 0; x < N; x++) {
				double e = shape(x, z);
				int top;
				if (e < 1) {
					double t = 1 - e;
					double h = W + 1 + Math.min(1, t / 0.04) + smooth(0.04, 0.2, t) * (1.5 + 2 * noise(x / 16.0, z / 16.0, 5));
					// montagne : falaises abruptes, plateau à ~40 blocs au-dessus de la mer
					double dm = Math.hypot((x - 172) / 98.0, (z - 56) / 38.0) + 0.12 * (noise(x / 11.0, z / 11.0, 6) - 0.5);
					if (dm < 1) {
						double k = smooth(1.0, 0.62, dm);
						double plateau = W + 40 + 4 * (noise(x / 18.0, z / 18.0, 7) - 0.5);
						h = Math.max(h, W + 4 + (plateau - W - 4) * k + 2.5 * (noise(x / 5.0, z / 5.0, 8) - 0.5) * (1 - k) * k * 4);
					}
					for (Hill hl : HILLS) {
						double d = Math.hypot(x - hl.x, z - hl.z) / hl.r + 0.25 * (noise(x / 9.0, z / 9.0, 9) - 0.5);
						if (d < 1) {
							double k = hl.flat ? smooth(1.0, 0.55, d) : Math.pow(smooth(1.0, 0.1, d), 0.55);
							h = Math.max(h, W + 3 + hl.h * k);
						}
					}
					if (inside(x, z) || wallDist(x, z) < 2.2) h = G;   // ville nivelée (et sous la muraille)
					top = (int) Math.round(h);
				} else {
					double out = (e - 1) / 0.14;
					top = out < 1 ? (int) Math.round(W - 1 - out * (W - 1)) : -1;
				}
				ground[z * N + x] = top;
			}
		for (int z = 0; z < N; z++)
			for (int x = 0; x < N; x++) {
				int top = ground[z * N + x];
				boolean townCol = inside(x, z) || wallDist(x, z) < 2.2;
				boolean beach = top <= W + 2 && !townCol;
				boolean cliff = false;
				for (int[] d : DD) {
					int nx = x + d[0], nz = z + d[1];
					if (nx >= 0 && nz >= 0 && nx < N && nz < N && top - ground[nz * N + nx] >= 3) cliff = true;
				}
				double dm = Math.hypot((x - 172) / 98.0, (z - 56) / 38.0) + 0.12 * (noise(x / 11.0, z / 11.0, 6) - 0.5);
				boolean flank = !townCol && dm > 0.58 && dm < 1.0 && top > W + 6 && noise(x / 6.0, z / 6.0, 23) < 0.72;
				if (flank) cliff = true;
				for (int y = 0; y <= Math.max(top, W); y++) {
					String b;
					if (y > top) b = "water";
					else if (top < W) b = y >= top - 2 ? "sand" : "sandstone";
					else if (townCol) b = y == top ? "stone_bricks" : (y >= top - 3 ? "dirt" : "stone");
					else if (beach) b = y >= top - 3 ? "sand" : "sandstone";
					else if (cliff && y > top - 7) b = cliffBlock(x, y, z);
					else if (y == top) b = "grass_block[snowy=false]";
					else if (y >= top - 3) b = "dirt";
					else b = "stone";
					set(x, y, z, b);
				}
			}
	}

	static String cliffBlock(int x, int y, int z) {
		double r = hash(x * 3 + y, z, 21);
		return r < 0.3 ? "terracotta" : r < 0.55 ? "andesite" : r < 0.8 ? "stone" : "tuff";
	}

	int top(int x, int z) {
		return x < 0 || z < 0 || x >= N || z >= N ? -1 : ground[z * N + x];
	}

	// =================================================================================================== muraille

	void walls() {
		for (int z = 0; z < N; z++)
			for (int x = 0; x < N; x++) {
				double d = wallDist(x, z);
				if (d > 1.6) continue;
				boolean in = inside(x, z);
				boolean innerWall = x >= 87 && x <= 89 && z > 121 && z < 197;
				int top = G + 6;
				int base = Math.max(0, Math.min(top(x, z), G) - 3);
				for (int y = base; y <= top; y++) {
					double r = hash(x, y * 7 + z, 31);
					String b = y <= G ? "polished_andesite" : r < 0.7 ? "stone_bricks" : r < 0.85 ? "mossy_stone_bricks" : "cracked_stone_bricks";
					set(x, y, z, b);
				}
				for (int y = top + 1; y <= top + 8; y++) set(x, y, z, "air");
				// créneaux côté extérieur, chemin de ronde dallé
				if (!innerWall && !in && d > 0.55) {
					if (((x + z) & 1) == 0) set(x, top + 1, z, "stone_bricks");
					else set(x, top + 1, z, slab("stone_brick", false));
				} else if (innerWall && Math.abs(x - 88) == 1) set(x, top + 1, z, slab("stone_brick", false));
				occupied[z * N + x] = true;
			}
		// portes : passage voûté
		for (Gate g : GATES) {
			for (int z = g.z - 4; z <= g.z + 4; z++)
				for (int x = g.x - 4; x <= g.x + 4; x++) {
					if (wallDist(x, z) > 1.6) continue;
					double r = Math.hypot(x - g.x, z - g.z);
					boolean ew = Math.abs(WALLDIR(g)) == 0;
					double along = ew ? Math.abs(x - g.x) : Math.abs(z - g.z);
					if (g.x == 249) along = r;   // porte sur un mur en biais
					if (along > g.half + 0.4) continue;
					int h = along > g.half - 0.6 ? g.h - 1 : g.h;
					set(x, G, z, "stone_bricks");
					fill(x, G + 1, z, x, G + h - 1, z, "air");
					if (h < g.h) set(x, G + h, z, stairs("stone_brick", ew ? (x < g.x ? "west" : "east") : (z < g.z ? "north" : "south"), true));
				}
		}
		// tours rondes aux angles et de part et d'autre de la grande porte
		int[][] towers = {{40, 120}, {40, 198}, {88, 258}, {262, 118}, {262, 228}, {232, 258}, {116, 92}, {236, 92}};
		for (int[] t : towers) roundTower(t[0], t[1], 4, Math.max(0, top(t[0], t[1]) - 2), G + 11, G, "stone_bricks", "polished_andesite", null, true);
		roundTower(144, 258, 3, G - 2, G + 12, G, "stone_bricks", "polished_andesite", "blue", false);
		roundTower(196, 258, 3, G - 2, G + 12, G, "stone_bricks", "polished_andesite", "blue", false);
	}

	/** 0 : mur est-ouest à cet endroit (la porte s'ouvre vers le nord / le sud) ; 1 : mur nord-sud. */
	static int WALLDIR(Gate g) {
		return wallDist(g.x - 3, g.z) < 1.6 && wallDist(g.x + 3, g.z) < 1.6 ? 0 : 1;
	}

	/**
	 * Tour ronde : murs (rayon r, épaisseur 1), bandeaux, meurtrières, planchers et échelle ; sommet crénelé
	 * (crenel) ou toit conique (roofKey).
	 */
	void roundTower(int cx, int cz, int r, int y0, int yTop, int floorY, String wall, String band, String roofKey, boolean crenel) {
		occupy(cx - r - 1, cz - r - 1, cx + r + 1, cz + r + 1);
		for (int z = cz - r; z <= cz + r; z++)
			for (int x = cx - r; x <= cx + r; x++) {
				double d = Math.hypot(x - cx, z - cz);
				if (d > r + 0.4) continue;
				boolean shell = d > r - 0.6;
				for (int y = y0; y <= yTop; y++) {
					if (shell) {
						String b = Math.floorMod(y - floorY, 6) == 0 ? band : wall;
						if (y > floorY + 2 && Math.floorMod(y - floorY, 6) == 3 && ((int) Math.round(Math.toDegrees(Math.atan2(z - cz, x - cx)) + 360) % 90) < 12) b = "glass_pane";
						set(x, y, z, b);
					} else set(x, y, z, y <= floorY || (y - floorY) % 6 == 0 ? "spruce_planks" : "air");
				}
				if (crenel) {
					if (shell) set(x, yTop + 1, z, ((x + z) & 1) == 0 ? wall : slab("stone_brick", false));
					else set(x, yTop, z, "stone_bricks");
				}
			}
		// échelle intérieure
		for (int y = floorY + 1; y < yTop; y++) set(cx, y, cz + r - 1, "ladder[facing=north,waterlogged=false]");
		if (roofKey != null) cone(cx, cz, r + 1, yTop + 1, roofKey);
		else if (crenel) set(cx, yTop + 1, cz, "lantern[hanging=false,waterlogged=false]");
	}

	/** Toit conique (marches tournées vers le centre, hauteur ~1,6 x rayon), épi au sommet. */
	void cone(int cx, int cz, int r, int y0, String roofKey) {
		String[] rf = roof(roofKey);
		int ch = (int) Math.round(r * 1.6);
		for (int k = 0; k < ch; k++) {
			double rr = r * (1 - k / (double) ch) + 0.35;
			if (rr < 0.7) break;
			for (int z = cz - r; z <= cz + r; z++)
				for (int x = cx - r; x <= cx + r; x++) {
					double d = Math.hypot(x - cx, z - cz);
					if (d > rr) continue;
					if (d > rr - 1.0) {
						int dx = x - cx, dz = z - cz;
						String f = Math.abs(dx) >= Math.abs(dz) ? (dx > 0 ? "west" : "east") : (dz > 0 ? "north" : "south");
						set(x, y0 + k, z, stairs(rf[0], f, false));
					} else set(x, y0 + k, z, rf[1]);
				}
		}
		set(cx, y0 + ch, cz, "lightning_rod[facing=up,powered=false,waterlogged=false]");
	}

	// =================================================================================================== sol de la ville

	void paving() {
		for (int z = 0; z < N; z++)
			for (int x = 0; x < N; x++) {
				if (!town(x, z)) continue;
				double r = hash(x, z, 41);
				String b;
				if (plaza(x, z) || avenue(x, z)) {
					b = r < 0.62 ? "smooth_stone" : r < 0.88 ? "polished_diorite" : "calcite";
					for (int[] f : FOUNTAINS) {
						double d = Math.hypot(x - f[0], z - f[1]);
						if (Math.abs(d - 8) < 0.6 || Math.abs(d - 10.5) < 0.6) b = "polished_andesite";
					}
					if (avenue(x, z) && (x == AX0 || x == AX1)) b = "polished_andesite";
				} else b = r < 0.45 ? "stone_bricks" : r < 0.65 ? "polished_andesite" : r < 0.8 ? "andesite" : r < 0.9 ? "cracked_stone_bricks" : "cobblestone";
				set(x, G, z, b);
			}
	}

	// =================================================================================================== immeubles

	record Style(String wall, String trim, String band, String roof, String shutter, String door) {}

	static final Style CREAM = new Style("smooth_sandstone", "smooth_sandstone", "cut_sandstone", "red", "dark_oak", "dark_oak");
	static final Style WHITE = new Style("calcite", "smooth_quartz", "smooth_quartz", "orange", "spruce", "spruce");
	static final Style ROSE = new Style("white_terracotta", "smooth_quartz", "smooth_quartz", "granite", "mangrove", "mangrove");
	static final Style PALEBLUE = new Style("light_blue_terracotta", "smooth_quartz", "calcite", "grey", "birch", "birch");
	static final Style BRICK = new Style("bricks", "stone_brick", "stone_bricks", "grey", "spruce", "spruce");
	static final Style OCHRE = new Style("yellow_terracotta", "smooth_quartz", "smooth_quartz", "red", "warped", "oak");
	static final Style STONE = new Style("polished_diorite", "polished_andesite", "polished_andesite", "blue", "spruce", "spruce");
	static final Style SALMON = new Style("pink_terracotta", "smooth_quartz", "smooth_quartz", "orange", "dark_oak", "dark_oak");
	static final Style MARINE = new Style("calcite", "smooth_quartz", "blue_concrete", "blue", null, "dark_oak");
	static final Style WESTBLUE = new Style("calcite", "smooth_quartz", "light_blue_terracotta", "blue", "spruce", "spruce");
	static final Style WARE = new Style("spruce_planks", "stone_brick", "stripped_spruce_wood[axis=y]", "red", null, "spruce");

	static final Style[] PLAZA = {CREAM, WHITE, ROSE, WHITE, CREAM, SALMON, STONE};
	static final Style[] HOMES = {CREAM, WHITE, ROSE, PALEBLUE, BRICK, OCHRE, SALMON, CREAM, WHITE};

	/** Toits : base des marches, bloc plein, base des dalles. */
	static String[] roof(String r) {
		return switch (r) {
			case "red" -> new String[] {"brick", "bricks", "brick"};
			case "orange" -> new String[] {"waxed_cut_copper", "waxed_cut_copper", "waxed_cut_copper"};
			case "granite" -> new String[] {"polished_granite", "polished_granite", "polished_granite"};
			case "blue" -> new String[] {"dark_prismarine", "dark_prismarine", "dark_prismarine"};
			case "grey" -> new String[] {"deepslate_tile", "deepslate_tiles", "deepslate_tile"};
			case "darkred" -> new String[] {"red_nether_brick", "red_nether_bricks", "red_nether_brick"};
			case "brown" -> new String[] {"spruce", "spruce_planks", "spruce"};
			default -> new String[] {"mangrove", "mangrove_planks", "mangrove"};
		};
	}

	static String full(String trim) {
		return switch (trim) {
			case "stone_brick" -> "stone_bricks";
			case "brick" -> "bricks";
			default -> trim;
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

	static int[] normal(char side) {
		return switch (side) {
			case 'N' -> new int[] {0, -1};
			case 'S' -> new int[] {0, 1};
			case 'W' -> new int[] {-1, 0};
			default -> new int[] {1, 0};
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

	/** Positions des fenêtres le long d'un côté de longueur len (espacées de 3, centrées). */
	static int[] windows(int len) {
		int n = Math.max(1, (len - 2) / 3);
		int start = (len - 1 - 3 * (n - 1)) / 2;
		int[] a = new int[n];
		for (int i = 0; i < n; i++) a[i] = start + 3 * i;
		return a;
	}

	static final String[] FURNITURE = {"barrel[facing=up,open=false]", "bookshelf", "crafting_table", "cauldron", "potted_fern", "bookshelf",
			"potted_oxeye_daisy", "lectern[facing=north,has_book=false,powered=false]", "barrel[facing=up,open=false]", "loom[facing=north]"};
	static final String[] AWNINGS = {"red_wool", "green_wool", "blue_wool", "orange_wool", "light_blue_wool"};

	/**
	 * Immeuble x0..x0+w-1, z0..z0+d-1 posé sur le sol y0 : murs, bandeaux d'étage, angles en pierre de taille,
	 * fenêtres à volets, rez-de-chaussée sur rue (porte, vitrines et auvent rayé ; ou arcades), étages, échelle,
	 * lanternes, quelques meubles ; toit : 0 en croupe, 1 en terrasse à parapet, 2 à pignons.
	 */
	void building(int x0, int z0, int w, int d, int floors, int y0, Style st, char face, boolean arcade, int roofType, int seed) {
		int x1 = x0 + w - 1, z1 = z0 + d - 1;
		int top = y0 + 4 * floors;
		String[] rf = roof(st.roof());
		String trimFull = full(st.trim());
		occupy(x0, z0, x1, z1);
		for (int x = x0; x <= x1; x++)
			for (int z = z0; z <= z1; z++) {
				boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
				fill(x, y0 - 2, z, x, y0, z, edge ? trimFull : "spruce_planks");
				fill(x, y0 + 1, z, x, top + 14, z, "air");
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
					set(x, y, z, corner ? trimFull : (ry == 3 ? st.band() : st.wall()));
				}
		}
		// fenêtres (à volets sur la façade de la rue)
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
					set(p[0] + nn[0], y - 1, p[1] + nn[1], slab(st.trim(), true));   // appui
					if (st.shutter() != null && side == face && f > 0)
						for (int s = -1; s <= 1; s += 2) {
							if (a + s <= 0 || a + s >= len - 1) continue;
							for (int dy = 0; dy <= 1; dy++)
								set(p[0] + al[0] * s + nn[0], y + dy, p[1] + al[1] * s + nn[1],
										st.shutter() + "_trapdoor[facing=" + facing(side) + ",half=bottom,open=true,powered=false,waterlogged=false]");
						}
				}
			}
		}
		// rez-de-chaussée sur rue
		int len = (face == 'N' || face == 'S') ? w : d;
		int[] nn = normal(face);
		int[] al = (face == 'N' || face == 'S') ? new int[] {1, 0} : new int[] {0, 1};
		String fdir = facing(face);
		int mid = len / 2;
		if (arcade) {
			for (int a = 0; a < len; a++) {
				int[] p = cell(face, a, x0, z0, x1, z1);
				boolean pillar = a % 3 == 0 || a == len - 1;
				for (int y = y0 + 1; y <= y0 + 3; y++) set(p[0], y, p[1], pillar ? trimFull : "air");
				if (!pillar) {
					boolean left = a % 3 == 1 && a > 0;
					String toward = left ? facing(al[0] != 0 ? 'W' : 'N') : facing(al[0] != 0 ? 'E' : 'S');
					set(p[0], y0 + 3, p[1], stairs(st.trim(), toward, true));
				}
				// galerie continue d'un immeuble à l'autre : passage dans les murs de côté, sous les arcades
				if (a == 0 || a == len - 1) {
					fill(p[0] - nn[0], y0 + 1, p[1] - nn[1], p[0] - nn[0], y0 + 2, p[1] - nn[1], "air");
					set(p[0] - nn[0], y0, p[1] - nn[1], "smooth_stone");
				}
				// sol du portique, mur de fond en retrait de 2
				for (int k = 0; k <= 1; k++) {
					int qx = p[0] - nn[0] * k, qz = p[1] - nn[1] * k;
					if (a > 0 && a < len - 1) {
						set(qx, y0, qz, "smooth_stone");
						if (k == 1) fill(qx, y0 + 1, qz, qx, y0 + 3, qz, "air");
					}
				}
				if (a > 0 && a < len - 1) {
					int rx = p[0] - nn[0] * 2, rz = p[1] - nn[1] * 2;
					boolean glass = a % 2 == 1 && Math.abs(a - mid) > 1;
					for (int y = y0 + 1; y <= y0 + 3; y++) set(rx, y, rz, glass && y < y0 + 3 ? "glass_pane" : st.wall());
					if (a % 6 == 3) set(p[0] - nn[0], y0 + 3, p[1] - nn[1], "lantern[hanging=true,waterlogged=false]");
				}
			}
			int[] dp = cell(face, mid, x0, z0, x1, z1);
			set(dp[0] - nn[0] * 2, y0 + 1, dp[1] - nn[1] * 2, door(st.door(), fdir, false, false));
			set(dp[0] - nn[0] * 2, y0 + 2, dp[1] - nn[1] * 2, door(st.door(), fdir, true, false));
		} else {
			boolean shop = hash(x0, z0, seed + 3) < 0.6 && floors > 1;
			String awn = AWNINGS[(int) (hash(z0, x0, seed + 5) * AWNINGS.length)];
			for (int a = 1; a < len - 1; a++) {
				int[] p = cell(face, a, x0, z0, x1, z1);
				if (a == mid) continue;
				boolean win = shop ? Math.abs(a - mid) > 1 && a % 4 != 0 : (a % 3 == mid % 3 && Math.abs(a - mid) > 1);
				if (win) {
					set(p[0], y0 + 2, p[1], "glass_pane");
					if (shop) set(p[0], y0 + 1, p[1], "glass_pane");
					set(p[0], y0 + 3, p[1], shop ? "glass_pane" : st.wall());
				}
				if (shop) set(p[0] + nn[0], y0 + 4, p[1] + nn[1], (a & 1) == 0 ? awn : "white_wool");
			}
			int[] dp = cell(face, mid, x0, z0, x1, z1);
			set(dp[0], y0 + 1, dp[1], door(st.door(), fdir, false, false));
			set(dp[0], y0 + 2, dp[1], door(st.door(), fdir, true, false));
			if (shop) {
				set(dp[0] + nn[0], y0 + 4, dp[1] + nn[1], (mid & 1) == 0 ? awn : "white_wool");
				set(dp[0] + nn[0] + al[0], y0 + 3, dp[1] + nn[1] + al[1], "lantern[hanging=true,waterlogged=false]");
			}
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
			set(cx, fy + 3, cz, "lantern[hanging=true,waterlogged=false]");
			if (w >= 6 && d >= 6) set(cx, fy + 1, cz + (cz > z0 + 2 ? -1 : 0), hash(cx, fy, seed) < 0.5 ? "red_carpet" : "light_gray_carpet");
			// meubles le long du mur du fond
			char back = face == 'N' ? 'S' : face == 'S' ? 'N' : face == 'E' ? 'W' : 'E';
			int blen = (back == 'N' || back == 'S') ? w : d;
			int[] bn = normal(back);
			for (int a = 2; a < blen - 2; a += 2) {
				if (hash(a, fy, seed + 7) < 0.45) continue;
				int[] p = cell(back, a, x0, z0, x1, z1);
				int ix = p[0] - bn[0], iz = p[1] - bn[1];
				if (ix == lx && iz == lz) continue;
				if (!get(ix, fy + 1, iz).equals("minecraft:air")) continue;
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
						set(x, top, z, corner ? slab(st.trim(), true) : stairs(st.trim(), f, true));
					} else if (edge) {
						boolean corner = (x == x0 || x == x1) && (z == z0 || z == z1);
						set(x, top + 1, z, corner ? trimFull : slab(st.trim(), false));
						if (corner) set(x, top + 2, z, "lantern[hanging=false,waterlogged=false]");
					}
				}
			if (hash(x0, z0, seed + 11) < 0.5) fill(x0 + 2, top + 1, z0 + 2, x0 + 2, top + 3, z0 + 2, "bricks");   // cheminée
		} else {
			// corniche sous l'égout
			for (int x = x0 - 1; x <= x1 + 1; x++)
				for (int z = z0 - 1; z <= z1 + 1; z++) {
					boolean out = x == x0 - 1 || x == x1 + 1 || z == z0 - 1 || z == z1 + 1;
					if (!out) continue;
					boolean corner = (x == x0 - 1 || x == x1 + 1) && (z == z0 - 1 || z == z1 + 1);
					String f = z == z0 - 1 ? "south" : z == z1 + 1 ? "north" : x == x0 - 1 ? "east" : "west";
					set(x, top, z, corner ? slab(st.trim(), true) : stairs(st.trim(), f, true));
				}
			if (roofType == 0) hipRoof(x0 - 1, z0 - 1, x1 + 1, z1 + 1, top + 1, rf);
			else gableRoof(x0, z0, x1, z1, top + 1, rf, st.wall());
			if (hash(x0, z0, seed + 13) < 0.55) {
				int rh = (Math.min(w, d) + 2) / 2;
				fill(x1 - 2, top + 1, z1 - 2, x1 - 2, top + rh + 1, z1 - 2, "bricks");
			}
		}
	}

	/** Toit en croupe sur le rectangle (débord compris) à partir de y. */
	void hipRoof(int ax0, int az0, int ax1, int az1, int y, String[] rf) {
		for (int k = 0; ; k++, ax0++, ax1--, az0++, az1--, y++) {
			if (ax1 - ax0 < 2 || az1 - az0 < 2) {
				if (ax1 >= ax0 && az1 >= az0) fill(ax0, y, az0, ax1, y, az1, slab(rf[2], false));
				break;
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

	/** Toit à deux pans (faîtage dans le sens de la longueur), pignons maçonnés avec un œil-de-bœuf. */
	void gableRoof(int x0, int z0, int x1, int z1, int y, String[] rf, String wall) {
		boolean alongX = (x1 - x0) >= (z1 - z0);
		int a0 = alongX ? z0 - 1 : x0 - 1, a1 = alongX ? z1 + 1 : x1 + 1;
		for (int k = 0; ; k++) {
			int p = a0 + k, q = a1 - k, yy = y + k;
			if (p > q) break;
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
	}

	/** L'emprise (marge d'un bloc) est-elle libre, dans la ville et loin de la muraille ? */
	boolean fits(int x0, int z0, int x1, int z1) {
		for (int z = z0 - 1; z <= z1 + 1; z++)
			for (int x = x0 - 1; x <= x1 + 1; x++) {
				boolean foot = x >= x0 && x <= x1 && z >= z0 && z <= z1;
				if (x < 0 || z < 0 || x >= N || z >= N || (foot && occupied[z * N + x]) || !inside(x, z) || wallDist(x, z) <= 2.4) return false;
			}
		return true;
	}

	record RowStyle(int minF, int maxF, boolean arcade, int roofType, Style[] styles, int depth) {}

	/**
	 * Rangée d'immeubles mitoyens le long d'une rue : façade sur la ligne « fixed », du côté face, de a0 à a1 ;
	 * largeurs de 7 à 12 blocs, quelques ruelles.
	 */
	void row(char face, int fixed, int a0, int a1, RowStyle rs, int seed) {
		int a = a0, i = 0;
		while (a1 - a + 1 >= 6) {
			int w = 7 + (int) (hash(seed, a, 3) * 6);
			int rest = a1 - a + 1;
			if (rest - w < 7) w = rest > 14 ? rest / 2 : rest;
			int floors = rs.minF + (int) (hash(a, seed, 5) * (rs.maxF - rs.minF + 1));
			Style st = rs.styles[(int) (hash(a, seed, 7) * rs.styles.length)];
			int rt = rs.roofType >= 0 ? rs.roofType : (hash(a, seed, 9) < 0.6 ? 0 : 2);
			int bx, bz, bw, bd;
			switch (face) {
				case 'N' -> { bx = a; bz = fixed; bw = w; bd = rs.depth; }
				case 'S' -> { bx = a; bz = fixed - rs.depth + 1; bw = w; bd = rs.depth; }
				case 'W' -> { bx = fixed; bz = a; bw = rs.depth; bd = w; }
				default -> { bx = fixed - rs.depth + 1; bz = a; bw = rs.depth; bd = w; }
			}
			if (fits(bx, bz, bx + bw - 1, bz + bd - 1)) building(bx, bz, bw, bd, floors, G, st, face, rs.arcade, rt, seed + i * 17);
			a += w + (hash(a, seed, 11) < 0.25 ? 2 : 0);
			i++;
		}
	}

	/** Îlot : rangées sur les côtés demandés (N, S, O, E), cour-jardin au milieu. */
	void block(int x0, int z0, int x1, int z1, String sides, char frontSide, RowStyle front, RowStyle rest, int seed) {
		int dp = rest.depth;
		RowStyle n = frontSide == 'N' ? front : rest, s = frontSide == 'S' ? front : rest;
		if (sides.contains("N")) row('N', z0, x0, x1, n, seed);
		if (sides.contains("S")) row('S', z1, x0, x1, s, seed + 101);
		int za = z0 + (sides.contains("N") ? n.depth + 1 : 0), zb = z1 - (sides.contains("S") ? s.depth + 1 : 0);
		if (sides.contains("W")) row('W', x0, za, zb, rest, seed + 202);
		if (sides.contains("E")) row('E', x1, za, zb, rest, seed + 303);
		int gx0 = x0 + dp + 1, gx1 = x1 - dp - 1;
		if (gx1 - gx0 >= 13 && zb - za >= 13) {
			int hw = Math.min(14, gx1 - gx0 - 5), hd = Math.min(12, zb - za - 5);
			int hx = (gx0 + gx1) / 2 - hw / 2, hz = (za + zb) / 2 - hd / 2;
			if (fits(hx, hz, hx + hw - 1, hz + hd - 1)) building(hx, hz, hw, hd, 2, G, HOMES[(int) (hash(hx, hz, seed) * HOMES.length)], 'S', false, 0, seed + 77);
		}
		garden(gx0, za, gx1, zb, seed);
	}

	/** Cour-jardin : herbe, fleurs, un arbre, banc. */
	void garden(int x0, int z0, int x1, int z1, int seed) {
		if (x1 - x0 < 3 || z1 - z0 < 3) return;
		for (int z = z0; z <= z1; z++)
			for (int x = x0; x <= x1; x++) {
				if (!town(x, z) || occupied[z * N + x]) continue;
				set(x, G, z, "grass_block[snowy=false]");
				double r = hash(x, z, seed + 51);
				if (r < 0.08) set(x, G + 1, z, "short_grass");
				else if (r < 0.11) set(x, G + 1, z, r < 0.095 ? "poppy" : "azure_bluet");
			}
		int cx = (x0 + x1) / 2, cz = (z0 + z1) / 2;
		if (!occupied[cz * N + cx] && town(cx, cz)) tree(cx, cz, G + 1, "oak");
		occupy(x0, z0, x1, z1);
	}

	// =================================================================================================== base de la Marine

	void marineBase() {
		int y = G;
		building(134, 96, 73, 12, 3, y, MARINE, 'S', false, 0, 1);         // aile nord
		building(134, 108, 12, 32, 3, y, MARINE, 'E', false, 0, 2);        // aile ouest
		building(195, 108, 12, 32, 3, y, MARINE, 'W', false, 0, 3);        // aile est
		building(134, 140, 13, 13, 3, y, MARINE, 'E', false, 0, 4);        // angle sud-ouest
		building(194, 140, 13, 13, 3, y, MARINE, 'W', false, 0, 5);        // angle sud-est
		building(156, 136, 29, 17, 5, y, MARINE, 'S', false, 1, 6);        // pavillon central
		// passage voûté vers la cour
		for (int z = 136; z <= 152; z++)
			for (int x = 166; x <= 174; x++) {
				set(x, G, z, "polished_andesite");
				int h = Math.abs(x - 170) == 4 ? 5 : 6;
				fill(x, G + 1, z, x, G + h, z, "air");
				if (h == 5 && (z == 136 || z == 152)) set(x, G + 6, z, stairs("smooth_quartz", x < 170 ? "west" : "east", true));
				if (z % 4 == 0 && x == 170) set(x, G + 6, z, "lantern[hanging=true,waterlogged=false]");
			}
		// inscription MARINE (bleu marine sur la façade blanche) et bannières
		for (int yy = G + 13; yy <= G + 20; yy++) for (int x = 157; x <= 183; x++) set(x, yy, 152, "calcite");
		text("MARINE", 170, G + 18, 152, 'S', "blue_concrete");
		for (int x = 156; x <= 184; x++) { set(x, G + 12, 152, "blue_concrete"); set(x, G + 20, 152, "blue_concrete"); }
		for (int x : new int[] {161, 179}) {
			set(x, G + 10, 153, "blue_wall_banner[facing=south]");
			set(x, G + 9, 153, "air");
		}
		// mât et pavillon de la Marine sur la terrasse
		fill(170, G + 21, 144, 170, G + 30, 144, "spruce_fence");
		set(171, G + 29, 144, "white_wall_banner[facing=east]");
		set(171, G + 28, 144, "air");
		// tours rondes de part et d'autre du pavillon
		roundTower(151, 146, 4, G - 2, G + 16, G, "calcite", "blue_concrete", "blue", false);
		roundTower(189, 146, 4, G - 2, G + 16, G, "calcite", "blue_concrete", "blue", false);
		// cour-jardin : allées en croix, anneau autour de la fontaine, haies, arbres
		for (int z = 108; z <= 135; z++)
			for (int x = 146; x <= 194; x++) {
				if (occupied[z * N + x] && !(x >= 147 && x <= 193 && z >= 109 && z <= 134)) continue;
				double dc = Math.hypot(x - 170, z - 121);
				boolean pathX = Math.abs(x - 170) <= 1, pathZ = Math.abs(z - 121) <= 1;
				boolean ring = dc >= 6.5 && dc <= 8.5;
				String b = pathX || pathZ || ring ? "smooth_stone" : "grass_block[snowy=false]";
				set(x, G, z, b);
				fill(x, G + 1, z, x, G + 6, z, "air");
				if (b.startsWith("grass")) {
					if (dc > 8.5 && dc < 9.6) set(x, G + 1, z, leaves("azalea"));
					else if (hash(x, z, 61) < 0.06) set(x, G + 1, z, hash(x, z, 62) < 0.5 ? "cornflower" : "white_tulip");
				}
			}
		fountain(170, 121, 4);
		for (int[] t : new int[][] {{150, 112}, {190, 112}, {150, 131}, {190, 131}, {160, 112}, {180, 112}}) tree(t[0], t[1], G + 1, "oak");
		for (int[] b : new int[][] {{163, 121, 'E'}, {177, 121, 'W'}, {170, 114, 'S'}, {170, 128, 'N'}}) bench(b[0], b[1], (char) b[2]);
		occupy(134, 96, 206, 152);
	}

	// =================================================================================================== grande place

	/** Échafaud de Roger : plateforme sur pilotis croisillonnés, escalier à l'est, garde-corps, carcan à l'avant. */
	void scaffold(int cx, int cz) {
		int hx = 5, hz = 4, deck = G + 10;
		occupy(cx - hx - 1, cz - hz - 1, cx + hx + 11, cz + hz + 1);
		String post = "dark_oak_log[axis=y]";
		int[] xs = {cx - hx, cx, cx + hx}, zs = {cz - hz, cz, cz + hz};
		for (int x : xs) for (int z : zs) if (x != cx || z != cz) fill(x, G + 1, z, x, deck - 1, z, post);
		// croisillons en X sur les quatre faces, lisse à mi-hauteur
		for (int side = 0; side < 4; side++) {
			boolean alongX = side < 2;
			int fixed = side == 0 ? cz - hz : side == 1 ? cz + hz : side == 2 ? cx - hx : cx + hx;
			int[] ps = alongX ? xs : zs;
			for (int s = 0; s < 2; s++) {
				int a = ps[s], b = ps[s + 1];
				int ya = G + 1, yb = deck - 1;
				for (int yy = ya; yy <= yb; yy++) {
					int u = a + (int) Math.round((yy - ya) * (b - a) / (double) (yb - ya));
					int v = b - (int) Math.round((yy - ya) * (b - a) / (double) (yb - ya));
					for (int q : new int[] {u, v}) {
						if (q == a || q == b) continue;
						if (alongX) set(q, yy, fixed, "stripped_dark_oak_log[axis=y]");
						else set(fixed, yy, q, "stripped_dark_oak_log[axis=y]");
					}
				}
				for (int q = a + 1; q < b; q++) {
					if (alongX) set(q, G + 5, fixed, "dark_oak_log[axis=x]");
					else set(fixed, G + 5, q, "dark_oak_log[axis=z]");
				}
			}
		}
		// plancher, bordure, garde-corps
		for (int x = cx - hx; x <= cx + hx; x++)
			for (int z = cz - hz; z <= cz + hz; z++) {
				boolean edge = x == cx - hx || x == cx + hx || z == cz - hz || z == cz + hz;
				set(x, deck, z, edge ? "dark_oak_log[axis=" + (z == cz - hz || z == cz + hz ? "x" : "z") + "]" : "spruce_planks");
				if (edge && !(x == cx + hx && (z == cz - 1 || z == cz))) set(x, deck + 1, z, "dark_oak_fence");
			}
		for (int[] c : new int[][] {{cx - hx, cz - hz}, {cx + hx, cz - hz}, {cx - hx, cz + hz}, {cx + hx, cz + hz}})
			set(c[0], deck + 2, c[1], "lantern[hanging=false,waterlogged=false]");
		// escalier (côté est), sur poteaux
		for (int s = 0; s <= 8; s++) {
			int x = cx + hx + 9 - s, y = G + 1 + s;
			for (int z = cz - 1; z <= cz; z++) {
				set(x, y, z, stairs("dark_oak", "west", false));
				if (s > 0 && (s & 1) == 0) fill(x, G + 1, z, x, y - 1, z, "dark_oak_fence");
			}
			set(x, y + 1, cz - 2, "dark_oak_fence");
			set(x, y + 1, cz + 1, "dark_oak_fence");
			if (s > 0) { set(x, y, cz - 2, "dark_oak_planks"); set(x, y, cz + 1, "dark_oak_planks"); }
		}
		// carcan (là où Roger, puis Luffy, furent attachés), face à la place
		int fz = cz + hz - 1;
		fill(cx - 2, deck + 1, fz, cx - 2, deck + 4, fz, "spruce_log[axis=y]");
		fill(cx + 2, deck + 1, fz, cx + 2, deck + 4, fz, "spruce_log[axis=y]");
		fill(cx - 1, deck + 4, fz, cx + 1, deck + 4, fz, "spruce_log[axis=x]");
		fill(cx - 1, deck + 2, fz, cx + 1, deck + 2, fz, slab("spruce", true));
	}

	/** Fontaine ronde : margelle, bassin d'eau sur fond de prismarine, colonne et vasque. */
	void fountain(int cx, int cz, int r) {
		occupy(cx - r - 1, cz - r - 1, cx + r + 1, cz + r + 1);
		for (int z = cz - r - 1; z <= cz + r + 1; z++)
			for (int x = cx - r - 1; x <= cx + r + 1; x++) {
				double d = Math.hypot(x - cx, z - cz);
				if (d > r + 0.5) continue;
				fill(x, G + 1, z, x, G + 6, z, "air");
				if (d > r - 0.5) {
					set(x, G, z, "polished_andesite");
					set(x, G + 1, z, "smooth_quartz");
				} else {
					set(x, G - 1, z, "prismarine_bricks");
					set(x, G, z, "water");
					set(x, G + 1, z, "water");
				}
			}
		fill(cx, G, cz, cx, G + 3, cz, "quartz_pillar[axis=y]");
		for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) set(cx + dx, G + 4, cz + dz, dx == 0 && dz == 0 ? "water" : "smooth_quartz");
		set(cx, G + 3, cz, "sea_lantern");
	}

	void bench(int x, int z, char face) {
		String f = facing(face);
		int[] al = (face == 'N' || face == 'S') ? new int[] {1, 0} : new int[] {0, 1};
		for (int k = -1; k <= 1; k++) set(x + al[0] * k, G + 1, z + al[1] * k, stairs("spruce", opposite(f), false));
	}

	void lamp(int x, int z) {
		if (occupied[z * N + x] || !town(x, z)) return;
		fill(x, G + 1, z, x, G + 3, z, "dark_oak_fence");
		set(x, G + 4, z, "lantern[hanging=false,waterlogged=false]");
	}

	/** Étal du marché : poteaux, comptoir, auvent de laine rayée, marchandises. */
	void stall(int x, int z, String color, int seed) {
		occupy(x - 2, z - 2, x + 2, z + 1);
		for (int[] p : new int[][] {{x - 1, z - 1}, {x + 1, z - 1}, {x - 1, z + 1}, {x + 1, z + 1}}) fill(p[0], G + 1, p[1], p[0], G + 3, p[1], "spruce_fence");
		for (int dx = -2; dx <= 2; dx++)
			for (int dz = -1; dz <= 1; dz++) set(x + dx, G + 4, z + dz, ((dx + 2) & 1) == 0 ? color : "white_wool");
		String[] goods = {"melon", "pumpkin", "hay_block", "barrel[facing=up,open=false]", "carved_pumpkin[facing=north]"};
		for (int dx = -1; dx <= 1; dx++) {
			set(x + dx, G + 1, z - 1 + 1, slab("spruce", true));
			set(x + dx, G + 2, z, dx == 0 ? goods[(int) (hash(x, z, seed) * goods.length)] : "air");
		}
		set(x, G + 1, z + 1, "barrel[facing=up,open=false]");
	}

	void plazaFeatures() {
		scaffold(SCX, SCZ);
		for (int[] f : FOUNTAINS) {
			fountain(f[0], f[1], 5);
			for (int[] b : new int[][] {{f[0], f[1] - 8, 'S'}, {f[0], f[1] + 8, 'N'}, {f[0] - 8, f[1], 'E'}, {f[0] + 8, f[1], 'W'}}) bench(b[0], b[1], (char) b[2]);
		}
		String[] colors = {"red_wool", "blue_wool", "green_wool", "orange_wool", "yellow_wool", "light_blue_wool"};
		int[][] stalls = {{118, 168}, {124, 206}, {150, 205}, {190, 205}, {216, 206}, {222, 168}, {150, 176}, {190, 176}, {118, 186}, {222, 186}};
		for (int i = 0; i < stalls.length; i++) stall(stalls[i][0], stalls[i][1], colors[i % colors.length], i);
		// arbres en bac aux angles de la place
		for (int[] t : new int[][] {{108, 159}, {233, 159}, {108, 211}, {233, 211}, {160, 211}, {180, 211}}) {
			set(t[0], G, t[1], "grass_block[snowy=false]");
			for (int[] d : DD) set(t[0] + d[0], G + 1, t[1] + d[1], slab("smooth_stone", false));
			tree(t[0], t[1], G + 1, "oak");
			occupy(t[0] - 1, t[1] - 1, t[0] + 1, t[1] + 1);
		}
		// réverbères : grille sur la place, deux files sur l'avenue
		for (int z = PZ0 + 2; z <= PZ1 - 2; z += 12)
			for (int x = PX0 + 2; x <= PX1 - 2; x += 12) lamp(x, z);
		for (int z = PZ1 + 6; z <= 254; z += 8) { lamp(AX0, z); lamp(AX1, z); }
	}

	// =================================================================================================== quartiers

	void districts() {
		RowStyle plazaRow = new RowStyle(3, 4, true, 1, PLAZA, 11);
		RowStyle plazaRowDeep = new RowStyle(3, 4, true, 1, PLAZA, 13);
		RowStyle homes = new RowStyle(2, 3, false, -1, HOMES, 10);
		RowStyle homesDeep = new RowStyle(2, 3, false, -1, HOMES, 11);
		// immeubles à arcades autour de la place
		row('E', 101, PZ0, PZ1 + 2, new RowStyle(3, 4, true, 1, PLAZA, 10), 900);
		row('W', 242, PZ0 - 2, 222, plazaRowDeep, 910);
		// îlots au nord, de part et d'autre de la base
		block(92, 98, 128, 152, "NSWE", 'S', plazaRow, homes, 1000);
		block(212, 98, 258, 152, "NSWE", 'S', plazaRow, homes, 1100);
		// îlots au sud de la place
		block(93, 218, 120, 254, "NSWE", 'N', plazaRow, homesDeep, 1200);
		block(128, 218, 161, 254, "NSWE", 'N', plazaRow, homesDeep, 1300);
		block(218, 218, 258, 254, "NSWE", 'N', plazaRow, homesDeep, 1400);
		church(184, 220);
		// quartier ouest : tour ronde, maisons à toits bleus, jardin
		roundTower(58, 136, 7, G - 2, G + 14, G, "calcite", "light_blue_terracotta", "blue", false);
		set(65, G + 1, 136, door("spruce", "east", false, false));
		set(65, G + 2, 136, door("spruce", "east", true, false));
		building(44, 150, 14, 18, 3, G, WESTBLUE, 'E', false, 0, 3000);
		building(62, 186, 22, 9, 2, G, WESTBLUE, 'N', false, 0, 3002);
		building(44, 186, 14, 9, 2, G, PALEBLUE, 'N', false, 2, 3003);
		occupy(41, 173, 87, 179);   // rue de la porte ouest
		occupy(66, 139, 87, 145);   // allée de la porte du quartier
		garden(64, 124, 85, 182, 3100);
		for (int[] t : new int[][] {{70, 130}, {80, 132}, {70, 154}, {80, 162}, {74, 170}}) tree(t[0], t[1], G + 1, "birch");
		// réverbères dans les rues
		for (int z = 100; z <= 254; z += 10)
			for (int x = 92; x <= 258; x += 10) if (!plaza(x, z) && hash(x, z, 77) < 0.7) lamp(x, z);
	}

	/** Église à dôme orange : nef, transept, tambour à fenêtres, dôme et lanterneau, façade à rosace face à la place. */
	void church(int x0, int z0) {
		int nx0 = x0 + 4, nx1 = x0 + 20, nz0 = z0, nz1 = z0 + 32;       // nef
		int tx0 = x0, tx1 = x0 + 24, tz0 = z0 + 12, tz1 = z0 + 24;      // transept
		int cx = x0 + 12, cz = z0 + 18, wallTop = G + 12;
		occupy(tx0 - 1, nz0 - 3, tx1 + 1, nz1 + 1);
		for (int z = nz0; z <= nz1; z++)
			for (int x = tx0; x <= tx1; x++) {
				boolean inN = x >= nx0 && x <= nx1, inT = z >= tz0 && z <= tz1;
				if (!inN && !inT) continue;
				boolean edgeN = inN && (x == nx0 || x == nx1 || z == nz0 || z == nz1) && !(inT && (x == nx0 || x == nx1));
				boolean edgeT = inT && (x == tx0 || x == tx1 || z == tz0 || z == tz1) && !(inN && (z == tz0 || z == tz1));
				boolean edge = edgeN || edgeT;
				set(x, G, z, edge ? "smooth_quartz" : (x == cx ? "red_terracotta" : "polished_diorite"));
				for (int y = G + 1; y <= wallTop; y++) {
					if (!edge) { set(x, y, z, "air"); continue; }
					boolean corner = (x == nx0 || x == nx1 || x == tx0 || x == tx1) && (z == nz0 || z == nz1 || z == tz0 || z == tz1);
					String b = corner ? "smooth_quartz" : (y - G) % 6 == 0 ? "cut_sandstone" : "smooth_sandstone";
					int along = (z == nz0 || z == nz1 || z == tz0 || z == tz1) ? x : z;
					if (!corner && y >= G + 3 && y <= G + 9 && Math.floorMod(along - 1, 4) == 0) b = y == G + 9 ? stairs("smooth_quartz", "north", true) : "glass_pane";
					if (!corner && y >= G + 3 && y <= G + 9 && Math.floorMod(along - 1, 4) == 0 && y == G + 9) b = "smooth_quartz";
					set(x, y, z, b);
				}
			}
		// toits à deux pans (orange) sur la nef et le transept
		String[] rf = roof("orange");
		gableRoof(nx0, nz0, nx1, nz1, wallTop + 1, rf, "smooth_sandstone");
		gableRoof(tx0, tz0, tx1, tz1, wallTop + 1, rf, "smooth_sandstone");
		// façade : pignon haussé, portail, rosace
		for (int y = wallTop + 1; y <= wallTop + 10; y++)
			for (int x = nx0; x <= nx1; x++) {
				int half = (nx1 - nx0) / 2 - (y - wallTop - 1);
				if (Math.abs(x - cx) <= half) set(x, y, nz0, "smooth_sandstone");
			}
		for (int y = G + 1; y <= wallTop + 6; y++)
			for (int x = nx0; x <= nx1; x++) {
				double dr = Math.hypot(x - cx, y - (G + 14));
				if (dr <= 2.6) set(x, y, nz0, dr <= 1.2 ? "orange_stained_glass" : "yellow_stained_glass");
				else if (dr <= 3.3) set(x, y, nz0, "smooth_quartz");
			}
		for (int x = cx - 1; x <= cx + 1; x++) {
			fill(x, G + 1, nz0, x, G + 4, nz0, "air");
			set(x, G + 5, nz0, x == cx ? "smooth_quartz" : stairs("smooth_quartz", x < cx ? "west" : "east", true));
		}
		set(cx - 1, G + 1, nz0, door("spruce", "north", false, false));
		set(cx - 1, G + 2, nz0, door("spruce", "north", true, false));
		set(cx + 1, G + 1, nz0, door("spruce", "north", false, true));
		set(cx + 1, G + 2, nz0, door("spruce", "north", true, true));
		for (int x : new int[] {cx - 3, cx + 3}) fill(x, G + 1, nz0 - 1, x, G + 6, nz0 - 1, "quartz_pillar[axis=y]");
		for (int x = cx - 4; x <= cx + 4; x++) { set(x, G + 7, nz0 - 1, slab("smooth_quartz", false)); set(x, G, nz0 - 1, "smooth_quartz"); set(x, G, nz0 - 2, "smooth_quartz"); }
		// tambour et dôme
		int r = 7, drumTop = wallTop + 12;
		for (int z = cz - r; z <= cz + r; z++)
			for (int x = cx - r; x <= cx + r; x++) {
				double d = Math.hypot(x - cx, z - cz);
				if (d > r + 0.4) continue;
				boolean shell = d > r - 0.6;
				for (int y = wallTop + 1; y <= drumTop; y++) {
					if (!shell) { set(x, y, z, "air"); continue; }
					boolean win = y >= wallTop + 3 && y <= wallTop + 6 && ((int) Math.round(Math.toDegrees(Math.atan2(z - cz, x - cx)) + 360) % 30) < 9;
					set(x, y, z, win ? "glass_pane" : y == drumTop ? "smooth_quartz" : "smooth_sandstone");
				}
			}
		for (int z = cz - r - 1; z <= cz + r + 1; z++)
			for (int x = cx - r - 1; x <= cx + r + 1; x++)
				for (int dy = 0; dy <= r + 1; dy++) {
					double d = Math.sqrt(Math.pow(x - cx, 2) + Math.pow(z - cz, 2) + Math.pow(dy * 1.15, 2));
					if (d <= r + 0.5 && d > r - 0.7) set(x, drumTop + 1 + dy, z, ((x - cx + 64) % 4 == 0 || (z - cz + 64) % 4 == 0) && dy < r - 1 ? "waxed_exposed_cut_copper" : "waxed_cut_copper");
				}
		int ly = drumTop + 1 + (int) Math.round(r / 1.15);
		for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
			set(cx + dx, ly, cz + dz, dx == 0 && dz == 0 ? "gold_block" : "smooth_quartz");
			if (Math.abs(dx) + Math.abs(dz) == 1) set(cx + dx, ly + 1, cz + dz, "glass_pane");
		}
		set(cx, ly + 1, cz, "sea_lantern");
		set(cx, ly + 2, cz, "gold_block");
		set(cx, ly + 3, cz, "lightning_rod[facing=up,powered=false,waterlogged=false]");
		// intérieur : bancs, allée, autel, lustre
		for (int z = nz0 + 3; z <= nz1 - 6; z += 2) {
			if (z >= tz0 && z <= tz1) continue;
			for (int x = nx0 + 2; x <= nx1 - 2; x++) if (Math.abs(x - cx) > 1) set(x, G + 1, z, stairs("spruce", "north", false));
		}
		for (int z = nz0 + 1; z <= nz1 - 4; z++) set(cx, G + 1, z, "red_carpet");
		fill(cx - 2, G + 1, nz1 - 3, cx + 2, G + 1, nz1 - 3, "smooth_quartz");
		set(cx, G + 2, nz1 - 3, "candle[candles=3,lit=true,waterlogged=false]");
		set(cx, wallTop + 2, cz, "lantern[hanging=true,waterlogged=false]");
		fill(cx, wallTop + 3, cz, cx, ly - 1, cz, "iron_chain[axis=y,waterlogged=false]");
	}

	// =================================================================================================== port

	void harbor() {
		// quais
		for (int z = 0; z < N; z++)
			for (int x = 0; x < N; x++) {
				if (!quay(x, z)) continue;
				fill(x, 0, z, x, Q - 1, z, "stone");
				boolean edge = false;
				for (int[] d : DD) if (!quay(x + d[0], z + d[1]) && top(x + d[0], z + d[1]) < Q && !inside(x + d[0], z + d[1]) && wallDist(x + d[0], z + d[1]) > 1.6) edge = true;
				double r = hash(x, z, 81);
				set(x, Q, z, edge ? "smooth_stone" : r < 0.5 ? "stone_bricks" : r < 0.8 ? "polished_andesite" : "andesite");
				fill(x, Q + 1, z, x, Q + 16, z, "air");
				ground[z * N + x] = Q;
				if (edge && (x * 7 + z * 3) % 9 == 0) set(x, Q + 1, z, "stone_brick_wall[up=true,waterlogged=false]");
				occupied[z * N + x] = true;
			}
		// marches des portes vers les quais
		for (int x = 167; x <= 173; x++) { set(x, G, 260, stairs("stone_brick", "north", false)); set(x, G - 1, 260, "stone_bricks"); set(x, Q + 1, 261, stairs("stone_brick", "north", false)); }
		for (int z = 228; z <= 232; z++) { set(86, G, z, stairs("stone_brick", "east", false)); set(86, G - 1, z, "stone_bricks"); set(85, Q + 1, z, stairs("stone_brick", "east", false)); }
		// entrepôts contre la muraille
		building(96, 261, 22, 10, 2, Q, WARE, 'S', false, 2, 4000);
		building(124, 261, 26, 10, 2, Q, BRICK, 'S', false, 2, 4001);
		building(188, 261, 26, 10, 2, Q, WARE, 'S', false, 2, 4002);
		building(216, 261, 10, 10, 2, Q, BRICK, 'S', false, 2, 4003);
		building(73, 201, 12, 24, 2, Q, WARE, 'W', false, 2, 4004);
		building(73, 236, 12, 17, 2, Q, BRICK, 'W', false, 2, 4005);
		// pontons de bois sur pilotis
		pier(146, 283, 149, 312);
		pier(167, 283, 173, 316);
		pier(198, 283, 201, 310);
		pier(34, 214, 61, 217);
		pier(36, 240, 61, 243);
		// caisses, tonneaux et ballots sur les quais
		for (int i = 0; i < 70; i++) {
			int x = 62 + (int) (hash(i, 1, 91) * 192), z = 200 + (int) (hash(i, 2, 91) * 82);
			if (!quay(x, z) || !get(x, Q + 1, z).equals("minecraft:air") || z < 272 && x > 90 && z > 258) continue;
			String b = hash(i, 3, 91) < 0.4 ? "barrel[facing=up,open=false]" : hash(i, 3, 91) < 0.7 ? "spruce_planks" : "hay_block[axis=y]";
			set(x, Q + 1, z, b);
			if (hash(i, 4, 91) < 0.4 && quay(x + 1, z)) set(x + 1, Q + 1, z, b);
			if (hash(i, 5, 91) < 0.3) set(x, Q + 2, z, "barrel[facing=up,open=false]");
		}
		// lampadaires du quai
		for (int x = 92; x <= 250; x += 12) if (get(x, Q + 1, 279).equals("minecraft:air")) { fill(x, Q + 1, 279, x, Q + 3, 279, "dark_oak_fence"); set(x, Q + 4, 279, "lantern[hanging=false,waterlogged=false]"); }
		lighthouse(68, 276);
	}

	void pier(int x0, int z0, int x1, int z1) {
		for (int z = z0; z <= z1; z++)
			for (int x = x0; x <= x1; x++) {
				set(x, Q, z, "spruce_planks");
				fill(x, Q + 1, z, x, Q + 8, z, "air");
				occupied[z * N + x] = true;
			}
		boolean alongZ = z1 - z0 > x1 - x0;
		int n = alongZ ? z1 - z0 : x1 - x0;
		for (int k = 0; k <= n; k += 4) {
			int[][] posts = alongZ ? new int[][] {{x0, z0 + k}, {x1, z0 + k}} : new int[][] {{x0 + k, z0}, {x0 + k, z1}};
			for (int[] p : posts) {
				fill(p[0], 0, p[1], p[0], Q + 1, p[1], "spruce_log[axis=y]");
				if (k % 8 == 0) set(p[0], Q + 2, p[1], "lantern[hanging=false,waterlogged=false]");
			}
		}
	}

	/** Phare : tour de pierre à bandeaux, galerie à garde-corps, lanterne vitrée et feu, coupole orange. */
	void lighthouse(int cx, int cz) {
		int top = Q + 28;
		roundTower(cx, cz, 4, 0, top, Q, "stone_bricks", "calcite", null, false);
		for (int z = cz - 6; z <= cz + 6; z++)
			for (int x = cx - 6; x <= cx + 6; x++) {
				double d = Math.hypot(x - cx, z - cz);
				if (d <= 5.6) set(x, top + 1, z, "polished_andesite");
				if (d > 4.6 && d <= 5.6) set(x, top + 2, z, "iron_bars");
				if (d <= 2.5) {
					boolean shell = d > 1.6;
					for (int y = top + 2; y <= top + 5; y++) set(x, y, z, shell ? (y == top + 5 ? "smooth_quartz" : "glass") : "air");
				}
			}
		set(cx, top + 2, cz, "sea_lantern");
		set(cx, top + 3, cz, "glowstone");
		cone(cx, cz, 3, top + 6, "orange");
		for (int y = 0; y <= Q; y++) for (int z = cz - 5; z <= cz + 5; z++) for (int x = cx - 5; x <= cx + 5; x++) if (Math.hypot(x - cx, z - cz) <= 5.2 && get(x, y, z).equals("minecraft:water")) set(x, y, z, "stone");
		set(cx, Q + 1, cz - 4, door("spruce", "north", false, false));
		set(cx, Q + 2, cz - 4, door("spruce", "north", true, false));
	}

	/** Enseigne « LOGUETOWN » (lettres blanches sur panneau rose) au-dessus de la grande porte, côté port. */
	void sign() {
		String s = "LOGUETOWN";
		int width = textWidth(s);
		int x0 = 170 - width / 2 - 2, x1 = x0 + width + 3, y0 = G + 13, y1 = G + 19;
		for (int y = y0; y <= y1; y++)
			for (int x = x0; x <= x1; x++) {
				boolean frame = y == y0 || y == y1 || x == x0 || x == x1;
				set(x, y, 259, frame ? "magenta_concrete" : "pink_concrete");
				set(x, y, 258, frame ? "magenta_concrete" : "pink_concrete");
			}
		for (int x : new int[] {x0 + 2, x1 - 2, 170 - 8, 170 + 8}) fill(x, G + 7, 258, x, y0 - 1, 258, "dark_oak_log[axis=y]");
		text(s, 170, y1 - 1, 259, 'S', "white_concrete");
	}

	// =================================================================================================== écriture de lettres

	static final Map<Character, String[]> FONT = new HashMap<>();
	static {
		FONT.put('L', new String[] {"#..", "#..", "#..", "#..", "###"});
		FONT.put('O', new String[] {"###", "#.#", "#.#", "#.#", "###"});
		FONT.put('G', new String[] {"####", "#...", "#.##", "#..#", "####"});
		FONT.put('U', new String[] {"#.#", "#.#", "#.#", "#.#", "###"});
		FONT.put('E', new String[] {"###", "#..", "##.", "#..", "###"});
		FONT.put('T', new String[] {"###", ".#.", ".#.", ".#.", ".#."});
		FONT.put('W', new String[] {"#...#", "#...#", "#.#.#", "##.##", "#...#"});
		FONT.put('N', new String[] {"#..#", "##.#", "#.##", "#..#", "#..#"});
		FONT.put('M', new String[] {"#...#", "##.##", "#.#.#", "#...#", "#...#"});
		FONT.put('A', new String[] {".#.", "#.#", "###", "#.#", "#.#"});
		FONT.put('R', new String[] {"##.", "#.#", "##.", "#.#", "#.#"});
		FONT.put('I', new String[] {"###", ".#.", ".#.", ".#.", "###"});
	}

	static int textWidth(String s) {
		int w = 0;
		for (char c : s.toCharArray()) w += FONT.get(c)[0].length() + 1;
		return w - 1;
	}

	/** Texte centré en cx, première ligne à y (vers le bas), sur le plan z (façade tournée vers le sud). */
	void text(String s, int cx, int y, int z, char face, String block) {
		int x = cx - textWidth(s) / 2;
		for (char c : s.toCharArray()) {
			String[] g = FONT.get(c);
			for (int row = 0; row < g.length; row++)
				for (int col = 0; col < g[row].length(); col++)
					if (g[row].charAt(col) == '#') set(x + col, y - row, z, block);
			x += g[0].length() + 1;
		}
	}

	// =================================================================================================== dehors

	/** Tour de guet rouge sur la butte de la côte est, et le chemin côtier depuis la porte nord-est. */
	void watchtower() {
		int cx = 284, cz = 70, y = top(cx, cz);
		roundTower(cx, cz, 4, y - 3, y + 16, y, "bricks", "red_nether_bricks", "darkred", false);
		set(cx, y + 1, cz - 4, door("spruce", "north", false, false));
		set(cx, y + 2, cz - 4, door("spruce", "north", true, false));
		path(new int[][] {{252, 102}, {262, 100}, {270, 92}, {276, 84}, {282, 76}, {284, 75}});
		path(new int[][] {{36, 176}, {28, 178}, {20, 184}});
	}

	void path(int[][] pts) {
		for (int i = 0; i + 1 < pts.length; i++) {
			int[] a = pts[i], b = pts[i + 1];
			int n = (int) Math.ceil(Math.hypot(b[0] - a[0], b[1] - a[1]));
			for (int k = 0; k <= n; k++) {
				int x = (int) Math.round(a[0] + (b[0] - a[0]) * k / (double) n), z = (int) Math.round(a[1] + (b[1] - a[1]) * k / (double) n);
				for (int dx = -1; dx <= 1; dx++)
					for (int dz = -1; dz <= 1; dz++) {
						int px = x + dx, pz = z + dz, t = top(px, pz);
						if (t <= W || occupied[Math.max(0, Math.min(N * N - 1, pz * N + px))] || !get(px, t, pz).startsWith("minecraft:grass")) continue;
						set(px, t, pz, "dirt_path");
						set(px, t + 1, pz, "air");
					}
			}
		}
	}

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

	/** Sapin (plateau de la montagne). */
	void fir(int x, int z, int y) {
		int h = 7 + (int) (hash(x, 18, z) * 4);
		fill(x, y, z, x, y + h, z, "spruce_log[axis=y]");
		for (int k = 2; k <= h + 1; k++) {
			double r = (h + 1 - k) * 0.45 + 0.5;
			if ((k & 1) == 1) r *= 0.75;
			for (int dx = -3; dx <= 3; dx++)
				for (int dz = -3; dz <= 3; dz++)
					if (Math.hypot(dx, dz) <= r && air(x + dx, y + k, z + dz)) set(x + dx, y + k, z + dz, leaves("spruce"));
		}
		set(x, y + h + 1, z, leaves("spruce"));
	}

	void nature() {
		for (int z = 4; z < N - 4; z++)
			for (int x = 4; x < N - 4; x++) {
				int t = top(x, z);
				if (t <= W || occupied[z * N + x] || inside(x, z) || wallDist(x, z) < 4) continue;
				String s = get(x, t, z);
				if (!s.startsWith("minecraft:grass_block") || !air(x, t + 1, z)) continue;
				double r = hash(x, 12, z);
				double forest = noise(x / 14.0, z / 14.0, 13);
				boolean high = t >= W + 24;
				double p = forest > 0.58 ? 0.07 : 0.008;
				if (r < p) {
					if (high && hash(x, 14, z) < 0.6) fir(x, z, t + 1);
					else tree(x, z, t + 1, hash(x, 15, z) < 0.3 ? "birch" : hash(x, 15, z) < 0.5 ? "dark_oak" : "oak");
				} else if (r > 0.9 && r < 0.95) set(x, t + 1, z, "short_grass");
				else if (r > 0.95 && r < 0.957) set(x, t + 1, z, hash(x, 16, z) < 0.5 ? "poppy" : "dandelion");
				else if (r > 0.96 && r < 0.964) set(x, t + 1, z, leaves("oak"));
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
		for (String k : new String[] {"stairs", "slab", "fence", "pane", "bars", "door", "lantern", "leaves", "ladder", "grass", "poppy", "dandelion",
				"potted", "wall[", "barrel", "carpet", "torch", "flower", "tulip", "bluet", "cornflower", "banner", "chain", "candle", "rod", "lectern",
				"cauldron", "loom", "trapdoor"}) {
			if (s.contains(k) && !s.contains("grass_block")) return false;
		}
		return true;
	}

	/** Barrières et vitres : liaisons calculées (le jeu ne met pas à jour les voisins pendant la génération). */
	void connect() {
		for (int y = 0; y < H; y++)
			for (int z = 0; z < N; z++)
				for (int x = 0; x < N; x++) {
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
		System.out.printf("Loguetown : %d x %d chunks (%d non vides), %d blocs de haut, %d états de blocs, %d Ko -> %s%n", T, T, used, H, pal.size(),
				bo.size() / 1024, OUT);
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
		if (n.contains("leaves")) return n.startsWith("spruce") ? 0x2E5E2E : 0x4E9A34;
		if (n.equals("sand")) return 0xE2D59A;
		if (n.contains("exposed_cut_copper")) return 0xA87A60;
		if (n.contains("cut_copper")) return 0xD07A48;
		if (n.contains("dark_prismarine")) return 0x2E5C70;
		if (n.contains("deepslate_tile")) return 0x505058;
		if (n.contains("polished_granite")) return 0xB06850;
		if (n.contains("red_nether")) return 0x701818;
		if (n.equals("bricks") || n.startsWith("brick")) return 0x9C4A3A;
		if (n.contains("sandstone")) return 0xE6DCA6;
		if (n.equals("dirt_path") || n.equals("coarse_dirt")) return 0xA88A54;
		if (n.contains("terracotta") && n.startsWith("white")) return 0xD0B0A0;
		if (n.equals("terracotta")) return 0x985A44;
		if (n.contains("smooth_stone") || n.contains("diorite") || n.equals("calcite") || n.contains("quartz")) return 0xD8D8D4;
		if (n.contains("andesite") || n.contains("stone_brick") || n.equals("cobblestone") || n.equals("stone") || n.equals("tuff")) return 0x8C8C8C;
		if (n.contains("spruce") || n.contains("oak")) return 0x6E4E2E;
		if (n.contains("wool")) return 0xF0F0F0;
		if (n.contains("pink") || n.contains("magenta")) return 0xE070A8;
		return 0x9C9C9C;
	}

	public static void main(String[] args) throws Exception {
		MakeLoguetown m = new MakeLoguetown();
		m.terrain();
		m.harbor();
		m.walls();
		m.paving();
		m.marineBase();
		m.plazaFeatures();
		m.districts();
		m.sign();
		m.watchtower();
		m.nature();
		m.connect();
		m.write();
		if (args.length > 0) m.preview(Path.of(args[0]));
		System.out.printf("Smoker : %d %d %d ; échafaud : %d %d %d%n", 170, G + 1, 128, SCX, G + 11, SCZ);
	}
}
