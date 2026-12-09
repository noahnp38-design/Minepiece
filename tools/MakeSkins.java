import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;

/**
 * Génère les skins 64 x 64 (disposition d'un skin joueur Minecraft, bras larges) des PNJ / boss Roger, Barbe Blanche,
 * Morgan et Kuro (3 expressions), leurs textures d'accessoires 3D « _extras » 128 x 128 (cape articulée, col évasé,
 * épaulettes, chapeau, muscles, mâchoire, hache, griffes, lunettes…), et des aperçus face / dos dans tools/skins/.
 *
 *   java tools/MakeSkins.java        (depuis la racine du projet)
 *
 * Chaque face est dessinée en ASCII : un caractère = un pixel, couleur donnée par la palette du personnage
 * ('.' = transparent, ou « ne touche pas » pour la couche de base). Pour chaque membre on dessine la « bande » des
 * quatre côtés telle qu'elle est rangée dans le skin : côté droit, devant, côté gauche, dos (vus de l'extérieur).
 * Les grandes surfaces des accessoires (capes) sont peintes par des fonctions (plis, galons, ombres).
 * Les UV des accessoires reprennent exactement ceux de SkinMesh.coat / SkinMesh.muscles et de RogerModels,
 * WhitebeardModels, MorganModels, KuroModels. Références visuelles : apparences des personnages dans l'anime.
 */
public class MakeSkins {
	static final String OUT = "src/client/resources/assets/minepiece/textures/entity/";
	static final String PREVIEW = "tools/skins/";

	/** Un cube : origine UV et dimensions (w = largeur x, h = hauteur y, d = profondeur z). */
	record Part(int u, int v, int w, int h, int d) {}

	static final Part HEAD = new Part(0, 0, 8, 8, 8), HAT = new Part(32, 0, 8, 8, 8);
	static final Part BODY = new Part(16, 16, 8, 12, 4), JACKET = new Part(16, 32, 8, 12, 4);
	static final Part RARM = new Part(40, 16, 4, 12, 4), RSLEEVE = new Part(40, 32, 4, 12, 4);
	static final Part LARM = new Part(32, 48, 4, 12, 4), LSLEEVE = new Part(48, 48, 4, 12, 4);
	static final Part RLEG = new Part(0, 16, 4, 12, 4), RPANTS = new Part(0, 32, 4, 12, 4);
	static final Part LLEG = new Part(16, 48, 4, 12, 4), LPANTS = new Part(0, 48, 4, 12, 4);

	/** Une cape (voir SkinMesh.Coat) : largeur, pans haut / bas, rabats, col. */
	record Coat(int w, int upper, int lower, int wing, int cw, int ch) {
		Part upperP() { return new Part(0, 0, w, upper, 1); }
		Part lowerP() { return new Part(0, 24, w, lower, 1); }
		Part hem() { return new Part(0, 40, w, 1, 2); }
		Part wingR() { return new Part(0, 44, 1, wing, 4); }
		Part wingL() { return new Part(12, 44, 1, wing, 4); }
		Part collar() { return new Part(24, 44, cw, ch, 1); }
		Part collarR() { return new Part(56, 44, 4, ch, 1); }
		Part collarL() { return new Part(68, 44, 4, ch, 1); }
	}

	static final Part PLATE = new Part(80, 44, 5, 1, 5), FRINGE = new Part(80, 51, 5, 2, 5);

	final int size;
	int[] px;
	Map<Character, Integer> pal = new HashMap<>();
	int seed;

	/** Un skin 64 x 64. */
	MakeSkins(int seed, Object... palette) {
		this(64, seed, palette);
	}

	MakeSkins(int size, int seed, Object[] palette) {
		this.size = size;
		this.px = new int[size * size];
		this.seed = seed;
		for (int i = 0; i < palette.length; i += 2) pal.put((Character) palette[i], (Integer) palette[i + 1]);
	}

	/** Une feuille d'accessoires 128 x 128. */
	static MakeSkins extras(int seed, Object... palette) {
		return new MakeSkins(128, seed, palette);
	}

	// ------------------------------------------------------------------ dessin

	void set(int x, int y, char c) {
		if (c == '.' || c == ' ') return;
		Integer col = pal.get(c);
		if (col == null) throw new IllegalArgumentException("couleur inconnue '" + c + "'");
		px[y * size + x] = 0xFF000000 | col;
	}

	void paint(int x0, int y0, String... rows) {
		for (int y = 0; y < rows.length; y++) {
			String r = rows[y];
			for (int x = 0; x < r.length(); x++) set(x0 + x, y0 + y, r.charAt(x));
		}
	}

	interface Shader {
		char at(int x, int y);
	}

	void fill(int x0, int y0, int w, int h, Shader s) {
		for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) set(x0 + x, y0 + y, s.at(x, y));
	}

	void check(String what, int w, int h, String... rows) {
		if (rows.length != h) throw new IllegalArgumentException(what + " : " + rows.length + " lignes au lieu de " + h);
		for (String r : rows) if (r.length() != w) throw new IllegalArgumentException(what + " : « " + r + " » fait " + r.length() + " au lieu de " + w);
	}

	/** Les quatre côtés (droit, devant, gauche, dos), largeur 2 (w + d), hauteur h. */
	void strip(Part p, String... rows) {
		check("bande " + p, 2 * (p.w + p.d), p.h, rows);
		paint(p.u, p.v + p.d, rows);
	}

	/** Dessus (w x d ; dernière ligne = côté du visage). */
	void top(Part p, String... rows) {
		check("dessus " + p, p.w, p.d, rows);
		paint(p.u + p.d, p.v, rows);
	}

	void bottom(Part p, String... rows) {
		check("dessous " + p, p.w, p.d, rows);
		paint(p.u + p.d + p.w, p.v, rows);
	}

	/** Rectangle d'une face : R (droite, -x), F (devant, -z), L (gauche, +x), B (dos, +z), T (dessus), D (dessous). */
	static int[] rect(Part p, char f) {
		return switch (f) {
			case 'R' -> new int[] {p.u, p.v + p.d, p.d, p.h};
			case 'F' -> new int[] {p.u + p.d, p.v + p.d, p.w, p.h};
			case 'L' -> new int[] {p.u + p.d + p.w, p.v + p.d, p.d, p.h};
			case 'B' -> new int[] {p.u + 2 * p.d + p.w, p.v + p.d, p.w, p.h};
			case 'T' -> new int[] {p.u + p.d, p.v, p.w, p.d};
			case 'D' -> new int[] {p.u + p.d + p.w, p.v, p.w, p.d};
			default -> throw new IllegalArgumentException("face " + f);
		};
	}

	void face(Part p, char f, String... rows) {
		int[] r = rect(p, f);
		check("face " + f + " de " + p, r[2], r[3], rows);
		paint(r[0], r[1], rows);
	}

	void face(Part p, char f, Shader s) {
		int[] r = rect(p, f);
		fill(r[0], r[1], r[2], r[3], s);
	}

	/** Toutes les faces avec le même motif (coordonnées locales à chaque face). */
	void all(Part p, Shader s) {
		for (char f : "RFLBTD".toCharArray()) face(p, f, s);
	}

	/** Remplit dessus et dessous d'une même couleur. */
	void caps(Part p, char topC, char bottomC) {
		top(p, rep(topC, p.w, p.d));
		bottom(p, rep(bottomC, p.w, p.d));
	}

	static String[] rep(char c, int w, int h) {
		String[] r = new String[h];
		for (int i = 0; i < h; i++) r[i] = String.valueOf(c).repeat(w);
		return r;
	}

	/** Copie un membre droit sur le membre gauche en miroir (droit <-> gauche, devant / dos retournés). */
	void mirror(Part from, Part to) {
		int w = from.w, d = from.d, h = from.h, n = size;
		for (int y = 0; y < h; y++) {
			int sy = from.v + d + y, ty = to.v + d + y;
			for (int x = 0; x < d; x++) {
				px[ty * n + to.u + x] = px[sy * n + from.u + d + w + (d - 1 - x)];
				px[ty * n + to.u + d + w + x] = px[sy * n + from.u + (d - 1 - x)];
			}
			for (int x = 0; x < w; x++) {
				px[ty * n + to.u + d + x] = px[sy * n + from.u + d + (w - 1 - x)];
				px[ty * n + to.u + 2 * d + w + x] = px[sy * n + from.u + 2 * d + w + (w - 1 - x)];
			}
		}
		for (int y = 0; y < d; y++) {
			for (int x = 0; x < 2 * w; x++) {
				int side = x / w, xx = x % w;
				px[(to.v + y) * n + to.u + d + side * w + xx] = px[(from.v + y) * n + from.u + d + side * w + (w - 1 - xx)];
			}
		}
	}

	/** Bruit léger et déterministe sur chaque pixel opaque. */
	void noise(int amount) {
		for (int i = 0; i < px.length; i++) {
			int c = px[i];
			if ((c >>> 24) == 0) continue;
			int hsh = (i * 73856093) ^ (seed * 19349663);
			hsh ^= hsh >>> 13;
			hsh *= 0x5bd1e995;
			hsh ^= hsh >>> 15;
			int n = Math.floorMod(hsh, 2 * amount + 1) - amount;
			int r = clamp(((c >> 16) & 255) + n), g = clamp(((c >> 8) & 255) + n), b = clamp((c & 255) + n);
			px[i] = 0xFF000000 | r << 16 | g << 8 | b;
		}
	}

	static int clamp(int v) {
		return Math.max(0, Math.min(255, v));
	}

	void write(String name) throws Exception {
		BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		img.setRGB(0, 0, size, size, px, 0, size);
		ImageIO.write(img, "png", new File(OUT + name + ".png"));
	}

	// ------------------------------------------------------------------ cape commune (SkinMesh.coat)

	/**
	 * Peint la cape articulée : pans haut / bas (extérieur à plis profonds, doublure), ourlet, rabats d'épaule, col
	 * évasé (dos + côtés) et épaulettes. Couleurs : out / fold (extérieur, plis), lin / linDark (doublure),
	 * trim (galon, '.' = aucun : bords de la couleur extérieure), cIn (intérieur du col). Il faut 'G', 'g', 'Y' (or).
	 */
	void coat(Coat c, char out, char fold, char lin, char linDark, char trim, char cIn) {
		boolean t = trim != '.';
		char edge = t ? trim : fold;
		int w = c.w;
		int[] folds = {w / 5, 2 * w / 5, w / 2, 3 * w / 5, 4 * w / 5};
		// extérieur (vu de dos) : plis qui s'élargissent vers le bas, galons sur les bords
		Shader outside = (x, y) -> {
			if (x == 0 || x == w - 1) return edge;
			for (int f : folds) if (x == f) return fold;
			return out;
		};
		face(c.upperP(), 'B', (x, y) -> y < 1 ? out : outside.at(x, y));
		face(c.lowerP(), 'B', (x, y) -> {
			for (int f : folds) if (x == f - 1 && y > 3) return fold;
			return outside.at(x, y);
		});
		Shader lining = (x, y) -> x == 0 || x == w - 1 ? edge : (x % 4 == 1 ? linDark : lin);
		face(c.upperP(), 'F', lining);
		face(c.lowerP(), 'F', lining);
		for (Part p : new Part[] {c.upperP(), c.lowerP()}) {
			face(p, 'R', (x, y) -> edge);
			face(p, 'L', (x, y) -> edge);
			face(p, 'T', (x, y) -> out);
			face(p, 'D', (x, y) -> edge);
		}
		// ourlet épais (galon doré, ou repli de la couleur du manteau)
		all(c.hem(), (x, y) -> t ? (x % 3 == 1 ? 'g' : trim) : fold);
		if (t) face(c.hem(), 'B', (x, y) -> x % 4 == 2 ? 'Y' : trim);
		// rabats : extérieur avec galon sur le bord avant, doublure côté bras
		Part wr = c.wingR(), wl = c.wingL();
		face(wr, 'R', (x, y) -> x == 3 || y == c.wing - 1 ? edge : (x == 1 ? fold : out));
		face(wr, 'L', (x, y) -> lin);
		face(wl, 'L', (x, y) -> x == 0 || y == c.wing - 1 ? edge : (x == 2 ? fold : out));
		face(wl, 'R', (x, y) -> lin);
		for (Part p : new Part[] {wr, wl}) {
			face(p, 'F', (x, y) -> edge);
			face(p, 'B', (x, y) -> out);
			face(p, 'T', (x, y) -> out);
			face(p, 'D', (x, y) -> edge);
		}
		// col : extérieur (vu de dos), intérieur côté nuque, liseré en haut
		face(c.collar(), 'B', (x, y) -> y == 0 && t ? trim : (x % 3 == 1 && y > 1 ? fold : out));
		face(c.collar(), 'F', (x, y) -> y == 0 && t ? trim : (y == c.ch - 1 ? linDark : cIn));
		for (Part p : new Part[] {c.collarR(), c.collarL()}) {
			face(p, 'B', (x, y) -> y == 0 && t ? trim : out);
			face(p, 'F', (x, y) -> y == 0 && t ? trim : cIn);
			face(p, 'R', (x, y) -> t ? trim : out);
			face(p, 'L', (x, y) -> t ? trim : out);
			face(p, 'T', (x, y) -> t ? trim : out);
			face(p, 'D', (x, y) -> out);
		}
		face(c.collar(), 'T', (x, y) -> t ? trim : out);
		face(c.collar(), 'R', (x, y) -> out);
		face(c.collar(), 'L', (x, y) -> out);
		face(c.collar(), 'D', (x, y) -> out);
		// épaulette : plaque dorée bombée et franges
		face(PLATE, 'T', "gGGGg", "GGYGG", "GYYYG", "GGYGG", "gGGGg");
		for (char f : "RFLB".toCharArray()) face(PLATE, f, (x, y) -> 'G');
		face(PLATE, 'D', (x, y) -> 'g');
		for (char f : "RFLB".toCharArray()) face(FRINGE, f, (x, y) -> y == 0 ? 'G' : (x % 2 == 0 ? 'Y' : '.'));
	}

	/** Muscles en relief (SkinMesh.muscles) : deltoïde (u, v), biceps (u + 16, v), couleur de peau S / ombre s. */
	void muscles(int u, int v) {
		Part delt = new Part(u, v, 4, 4, 4), bicep = new Part(u + 16, v, 3, 3, 1);
		all(delt, (x, y) -> y == 3 ? 's' : 'S');
		face(delt, 'T', (x, y) -> 'S');
		all(bicep, (x, y) -> y == 2 ? 's' : 'S');
	}

	// ------------------------------------------------------------------ aperçu

	/** Une face d'un accessoire à dessiner dans l'aperçu, à (x, y) en pixels du personnage, devant ou derrière le skin. */
	record Shot(Part part, char face, int x, int y, boolean behind, boolean back) {}

	/** Aperçu face et dos (couche externe et accessoires par-dessus), agrandi x 10. */
	void preview(String name, MakeSkins ex, List<Shot> shots) throws Exception {
		int s = 10, top = 9;
		BufferedImage img = new BufferedImage(44 * s, (36 + top) * s, BufferedImage.TYPE_INT_ARGB);
		java.awt.Graphics2D g = img.createGraphics();
		g.setColor(new java.awt.Color(0x30, 0x33, 0x3A));
		g.fillRect(0, 0, img.getWidth(), img.getHeight());
		for (int view = 0; view < 2; view++) {
			int ox = 3 + view * 22;
			boolean back = view == 1;
			if (ex != null) drawShots(g, ex, shots, ox, top, s, back, true);
			Part[][] parts = {{HEAD, HAT}, {BODY, JACKET}, {back ? LARM : RARM, back ? LSLEEVE : RSLEEVE},
					{back ? RARM : LARM, back ? RSLEEVE : LSLEEVE}, {back ? LLEG : RLEG, back ? LPANTS : RPANTS},
					{back ? RLEG : LLEG, back ? RPANTS : LPANTS}};
			int[][] at = {{4, 0}, {4, 8}, {0, 8}, {12, 8}, {4, 20}, {8, 20}};
			for (int k = 0; k < parts.length; k++) {
				for (Part p : parts[k]) blit(g, this, rect(p, back ? 'B' : 'F'), ox + at[k][0], top + at[k][1], s);
			}
			if (ex != null) drawShots(g, ex, shots, ox, top, s, back, false);
		}
		g.dispose();
		new File(PREVIEW).mkdirs();
		ImageIO.write(img, "png", new File(PREVIEW + name + "_apercu.png"));
	}

	private static void drawShots(java.awt.Graphics2D g, MakeSkins ex, List<Shot> shots, int ox, int top, int s, boolean back, boolean behind) {
		for (Shot sh : shots) {
			if (sh.back != back || sh.behind != behind) continue;
			blit(g, ex, rect(sh.part, sh.face), ox + sh.x, top + sh.y, s);
		}
	}

	private static void blit(java.awt.Graphics2D g, MakeSkins src, int[] r, int x0, int y0, int s) {
		for (int y = 0; y < r[3]; y++) for (int x = 0; x < r[2]; x++) {
			int c = src.px[(r[1] + y) * src.size + r[0] + x];
			if ((c >>> 24) == 0) continue;
			g.setColor(new java.awt.Color(c, true));
			g.fillRect((x0 + x) * s, (y0 + y) * s, s, s);
		}
	}

	/** Vues de la cape, du col et des épaulettes pour l'aperçu (devant : doublure derrière le corps ; dos : extérieur). */
	static void coatShots(List<Shot> l, Coat c) {
		int x0 = 8 - c.w / 2;
		l.add(new Shot(c.upperP(), 'F', x0, 8, true, false));
		l.add(new Shot(c.lowerP(), 'F', x0, 8 + c.upper, true, false));
		l.add(new Shot(c.collar(), 'F', 8 - c.cw / 2, 8 - c.ch, true, false));
		l.add(new Shot(c.wingR(), 'F', x0 - 1, 8, false, false));
		l.add(new Shot(c.wingL(), 'F', x0 + c.w, 8, false, false));
		l.add(new Shot(c.upperP(), 'B', x0, 8, false, true));
		l.add(new Shot(c.lowerP(), 'B', x0, 8 + c.upper, false, true));
		l.add(new Shot(c.hem(), 'B', x0, 8 + c.upper + c.lower - 1, false, true));
		l.add(new Shot(c.collar(), 'B', 8 - c.cw / 2, 8 - c.ch, false, true));
		for (boolean back : new boolean[] {false, true}) {
			for (int x : new int[] {-1, 12}) {
				l.add(new Shot(PLATE, back ? 'B' : 'F', x, 7, false, back));
				l.add(new Shot(FRINGE, back ? 'B' : 'F', x, 8, false, back));
			}
		}
	}

	// ================================================================== personnages

	public static void main(String[] args) throws Exception {
		roger();
		whitebeard();
		morgan();
		kuro();
		System.out.println("Skins generes dans " + OUT + " (apercus : " + PREVIEW + ")");
	}

	// ------------------------------------------------------------------ Gol D. Roger
	static void roger() throws Exception {
		MakeSkins m = new MakeSkins(1,
				'S', 0xD9A070, 's', 0xB98257, 'z', 0x8E5A3A,
				'H', 0x1A1414, 'h', 0x332824,
				'W', 0xF2F2F2, 'e', 0x2B1D14, 'T', 0xF5F1E6, 'm', 0x5A1E18,
				'R', 0xB0202A, 'r', 0x7E141C, 'G', 0xE6B830, 'g', 0xA87C1C,
				'P', 0xD9798C, 'p', 0xAE5468,
				'Y', 0xF2DC7E, 'y', 0xC9AE52, 'K', 0xE9A33A, 'k', 0xBE7C22,
				'B', 0x5A3A24, 'b', 0x3E2716, 'w', 0xF1ECE2, 'v', 0xC9C2B4);
		// tête : cheveux noirs en bataille, sourcils épais, grand sourire, grosse moustache noire relevée
		m.strip(HEAD,
				"HHHHHHHH" + "HHHHHHHH" + "HHHHHHHH" + "HHhHHHHH",
				"HHHHHHHH" + "HHSSSSHH" + "HHHHHHHH" + "HHHHHHhH",
				"HHHHHHHs" + "SHHSSHHS" + "sHHHHHHH" + "HHHHHHHH",
				"HHHHHzSS" + "SWeSSeWS" + "SSzHHHHH" + "HHhHHHHH",
				"HHHHHsSH" + "HSSssSSH" + "HSsHHHHH" + "HHHHHHHH",
				"HHHHHSHH" + "HHHHHHHH" + "HHSHHHHH" + "HHHHHhHH",
				"HHHHSSSs" + "HmTTTTmH" + "sSSSHHHH" + "HHHHHHHH",
				"HHHHSSss" + "SHSzzSHS" + "ssSSHHHH" + "HHHHHHHH");
		m.top(HEAD, "HHHHHHHH", "HHhHHHHH", "HHHHHhHH", "HhHHHHHH", "HHHHHHhH", "HHHhHHHH", "HHHHHHHH", "HHHHHHHH");
		m.bottom(HEAD, rep('s', 8, 8));
		// couche externe : mèches qui dépassent sous le chapeau, pointes de moustache
		m.strip(HAT,
				"........" + "........" + "........" + "........",
				"HHHHHH.H" + "H......H" + "H.HHHHHH" + "HhHHHHHH",
				"HHHHHH.." + "........" + "..HHHHHH" + "HHHHHHhH",
				"HHHHH..." + "........" + "...HHHHH" + "HHHHHHHH",
				"HHHH...." + "H......H" + "....HHHH" + "HHHHHHHH",
				"HHH....." + "........" + ".....HHH" + "HHHHHHHH",
				"H.H....." + "........" + ".....H.H" + "H.HH.HH.",
				"........" + "........" + "........" + "........");
		// corps : chemise rose ouverte, torse musclé, chaîne en or, écharpe jaune nouée
		m.strip(BODY,
				"PPPP" + "PPSSSSPP" + "PPPP" + "PPPPPPPP",
				"PPPP" + "PSGsSGSP" + "PPPP" + "PPPPPPPP",
				"PPPP" + "PSSGGSSP" + "PPPP" + "PPPPpPPP",
				"PPPp" + "PSsSSsSP" + "pPPP" + "PPPPPPPP",
				"PPPP" + "PSSzzSSP" + "PPPP" + "PPpPPPPP",
				"pPPP" + "PPSsSsPP" + "PPPp" + "PPPPPPPP",
				"PPPP" + "PPSzzSPP" + "PPPP" + "PPPPPPPP",
				"YYYY" + "YYYYYYYY" + "YYYY" + "YYYYYYYY",
				"YyYY" + "YyYYYYyY" + "YYyY" + "YyYYYYyY",
				"yYYY" + "YYYYYyYY" + "YYYy" + "YYYYYYYY",
				"KKKK" + "KKKKKKKK" + "KKKK" + "KKKKKKKK",
				"KKkK" + "KKKKkKKK" + "KkKK" + "KKKKKKKK");
		m.caps(BODY, 'P', 'K');
		// veste : le manteau rouge sur les épaules (bords dorés à boutons), nœud de l'écharpe
		m.strip(JACKET,
				"RRRR" + "RG....GR" + "RRRR" + "rRRRRRRr",
				"RRRR" + "RG....GR" + "RRRR" + "RRRRRRRR",
				"RRrR" + "Rg....gR" + "RrRR" + "RRRrRRRR",
				"RRRR" + "RG....GR" + "RRRR" + "RRRRRRRR",
				"RRRR" + "Rg....gR" + "RRRR" + "RRRRRRrR",
				"RrRR" + "RG....GR" + "RRrR" + "RRRRRRRR",
				"RRRR" + "Rg....gR" + "RRRR" + "RrRRRRRR",
				"RRRR" + "RG.YY.GR" + "RRRR" + "RRRRRRRR",
				"RRRR" + "Rg.YyYgR" + "RRRR" + "RRRRrRRR",
				"RRRr" + "RG..yYGR" + "rRRR" + "RRRRRRRR",
				"RRRR" + "Rg...ygR" + "RRRR" + "RRRRRRRR",
				"RRRR" + "RG...YGR" + "RRRR" + "RRRRRRRR");
		m.top(JACKET, "RRRRRRRR", "RRRRRRRR", "RG....GR", "RG....GR");
		// bras : manche rose, revers roulé, avant-bras et main
		m.strip(RARM,
				"PPPP" + "PPPP" + "PPPP" + "PPPP",
				"PPPP" + "PPPP" + "PPPP" + "PPPP",
				"PPpP" + "PPPP" + "PPPP" + "PpPP",
				"PPPP" + "PPPp" + "PPPP" + "PPPP",
				"PPPP" + "PPPP" + "pPPP" + "PPPP",
				"pPPP" + "PPPP" + "PPPP" + "PPPp",
				"pppp" + "pppp" + "pppp" + "pppp",
				"SSSS" + "SSSS" + "SSSs" + "SSSS",
				"SSSS" + "SsSS" + "SSSS" + "SsSS",
				"SsSS" + "SSSS" + "SSSS" + "SSSS",
				"SSSS" + "SSSS" + "SSSS" + "SSSS",
				"sSSs" + "SssS" + "sSSs" + "SSSS");
		m.caps(RARM, 'P', 'S');
		m.strip(RSLEEVE,
				"...." + "...." + "...." + "....",
				"...." + "...." + "...." + "....",
				"...." + "...." + "...." + "....",
				"...." + "...." + "...." + "....",
				"...." + "...." + "...." + "....",
				"...." + "...." + "...." + "....",
				"pPpP" + "PpPp" + "pPpP" + "PpPp",
				"...." + "...." + "...." + "....",
				"...." + "...." + "...." + "....",
				"...." + "...." + "...." + "....",
				"...." + "...." + "...." + "....",
				"...." + "...." + "...." + "....");
		m.mirror(RARM, LARM);
		m.mirror(RSLEEVE, LSLEEVE);
		// jambes : pantalon orangé bouffant, volants blancs sous le genou, bottes marron
		m.strip(RLEG,
				"KKKK" + "KKKK" + "KKKK" + "KKKK",
				"KKkK" + "KKkK" + "KKKK" + "KKKK",
				"KkKK" + "KKKK" + "KKKk" + "KkKK",
				"KKKK" + "KkKK" + "KKKK" + "KKKK",
				"KKKk" + "KKKK" + "kKKK" + "KKKk",
				"KKKK" + "KKKk" + "KKKK" + "KKKK",
				"kKKK" + "KKKK" + "KKkK" + "KKKK",
				"wvwv" + "wvwv" + "wvwv" + "wvwv",
				"BBBB" + "BBBB" + "BBBB" + "BBBB",
				"BBbB" + "BBBB" + "BBBB" + "BbBB",
				"BBBB" + "BbBB" + "BBBB" + "BBBB",
				"bbbb" + "bbbb" + "bbbb" + "bbbb");
		m.caps(RLEG, 'K', 'b');
		// volume du pantalon bouffant, volants en dents de scie, revers des bottes
		m.strip(RPANTS,
				"...." + "...." + "...." + "....",
				"...." + "...." + "...." + "....",
				"...." + "...." + "...." + "....",
				"KKKK" + "KKKK" + "KKKK" + "KKKK",
				"KkKK" + "KKkK" + "KKKK" + "kKKK",
				"KKKK" + "KKKK" + "KkKK" + "KKKK",
				"kKkK" + "KkKk" + "kKkK" + "KkKk",
				"wwww" + "wwww" + "wwww" + "wwww",
				"w.w." + "w.w." + "w.w." + "w.w.",
				"bbbb" + "bbbb" + "bbbb" + "bbbb",
				"...." + "...." + "...." + "....",
				"...." + "...." + "...." + "....");
		m.mirror(RLEG, LLEG);
		m.mirror(RPANTS, LPANTS);
		m.noise(5);
		m.write("roger");

		// accessoires 3D : manteau-cape, col, épaulettes, chapeau à panache, moustache, revers, écharpe
		MakeSkins ex = extras(11, 'R', 0xB0202A, 'r', 0x86161E, 'L', 0x4A0E16, 'l', 0x360A10,
				'G', 0xE6B830, 'g', 0xA87C1C, 'Y', 0xFFE27A, 'F', 0xF8F8F4, 'f', 0xCFCFC8, 'K', 0x1A1414,
				'H', 0x1A1414, 'h', 0x3A2E2A, 'P', 0xD9798C, 'p', 0xAE5468, 'J', 0xF2DC7E, 'j', 0xC9AE52);
		Coat coat = new Coat(18, 12, 11, 9, 12, 5);
		ex.coat(coat, 'R', 'r', 'L', 'l', 'G', 'L');
		// boutons dorés le long des bords extérieurs du manteau
		int[] up = rect(coat.upperP(), 'B');
		for (int y = 2; y < 12; y += 3) {
			ex.set(up[0] + 1, up[1] + y, 'Y');
			ex.set(up[0] + 16, up[1] + y, 'Y');
		}
		Part brim = new Part(0, 60, 14, 1, 13), crown = new Part(56, 60, 9, 3, 9), fold = new Part(56, 74, 12, 4, 1);
		Part p1 = new Part(92, 60, 1, 6, 4), p2 = new Part(104, 60, 1, 5, 3), p3 = new Part(114, 60, 1, 4, 2);
		ex.face(brim, 'T', (x, y) -> x == 0 || y == 0 || x == 13 || y == 12 ? 'G' : (x == 1 || y == 1 || x == 12 || y == 11 ? 'g' : 'R'));
		ex.face(brim, 'D', (x, y) -> x == 0 || y == 0 || x == 13 || y == 12 ? 'g' : 'r');
		for (char f : "RFLB".toCharArray()) ex.face(brim, f, (x, y) -> x % 3 == 1 ? 'Y' : 'G');
		ex.face(crown, 'T', (x, y) -> (x + 2 * y) % 7 == 0 ? 'r' : 'R');
		for (char f : "RFLB".toCharArray()) ex.face(crown, f, (x, y) -> y == 2 ? (x % 2 == 0 ? 'G' : 'Y') : (y == 1 && x % 4 == 0 ? 'r' : 'R'));
		ex.face(crown, 'D', (x, y) -> 'r');
		// rabat relevé : galon doré, tête de mort de la marque de Roger au centre
		ex.face(fold, 'F',
				"GYGYGYGYGYGY",
				"RRRRrFFrRRRR",
				"RRRRFKKFRRRR",
				"RRRRRFFRRRRR");
		ex.face(fold, 'B', (x, y) -> 'r');
		ex.face(fold, 'T', (x, y) -> 'G');
		for (char f : "RLD".toCharArray()) ex.face(fold, f, (x, y) -> 'G');
		// panache : plumes blanches aux barbes grises
		for (Part p : new Part[] {p1, p2, p3}) ex.all(p, (x, y) -> (x + y) % 3 == 0 ? 'f' : 'F');
		// moustache 3D, revers de chemise, nœud et pan de l'écharpe
		ex.all(new Part(0, 76, 2, 1, 1), (x, y) -> (x + y) % 2 == 0 ? 'H' : 'h');
		ex.all(new Part(8, 76, 1, 2, 1), (x, y) -> y == 0 ? 'h' : 'H');
		ex.all(new Part(16, 76, 2, 5, 1), (x, y) -> x == 0 || y == 4 ? 'p' : 'P');
		ex.all(new Part(24, 76, 3, 2, 1), (x, y) -> x == 1 ? 'j' : 'J');
		ex.all(new Part(34, 76, 2, 7, 1), (x, y) -> y == 6 ? (x % 2 == 0 ? 'J' : '.') : (y % 3 == 2 ? 'j' : 'J'));
		ex.noise(4);
		ex.write("roger_extras");
		List<Shot> shots = new ArrayList<>();
		coatShots(shots, coat);
		for (boolean back : new boolean[] {false, true}) {
			shots.add(new Shot(brim, back ? 'B' : 'F', 1, -2, false, back));
			shots.add(new Shot(crown, back ? 'B' : 'F', 3, -5, false, back));
			shots.add(new Shot(p1, back ? 'B' : 'F', back ? 3 : 12, -9, false, back));
		}
		shots.add(new Shot(fold, 'F', 2, -5, false, false));
		shots.add(new Shot(new Part(0, 76, 2, 1, 1), 'F', 2, 4, false, false));
		shots.add(new Shot(new Part(0, 76, 2, 1, 1), 'F', 12, 4, false, false));
		shots.add(new Shot(new Part(8, 76, 1, 2, 1), 'F', 2, 2, false, false));
		shots.add(new Shot(new Part(8, 76, 1, 2, 1), 'F', 13, 2, false, false));
		shots.add(new Shot(new Part(16, 76, 2, 5, 1), 'F', 5, 8, false, false));
		shots.add(new Shot(new Part(16, 76, 2, 5, 1), 'F', 9, 8, false, false));
		shots.add(new Shot(new Part(34, 76, 2, 7, 1), 'F', 9, 17, false, false));
		m.preview("roger", ex, shots);
	}

	// ------------------------------------------------------------------ Barbe Blanche
	static void whitebeard() throws Exception {
		MakeSkins m = new MakeSkins(2,
				'S', 0xC98E5E, 's', 0xA8724A, 'z', 0x7E5236,
				'N', 0x23252E, 'n', 0x15161C, 'M', 0xF4F4F0, 'm', 0xCFCFCA,
				'W', 0xF2F2F2, 'E', 0xD9A62E, 'X', 0x8A3B2E,
				'C', 0xEDEBE3, 'c', 0xCBC7BB, 'L', 0x9E1C26, 'G', 0xE0B030, 'g', 0xA87C1C,
				'K', 0x1E1E22, 'k', 0x34343C, 'U', 0xE2D8B4, 'u', 0xBDB390,
				'B', 0x1A1A1E, 'b', 0x34343A, 'Y', 0xE8D898);
		// tête : bandana sombre, sourcils froncés, yeux dorés, la célèbre moustache en croissant
		m.strip(HEAD,
				"NNNNNNNN" + "NNNNNNNN" + "NNNNNNNN" + "NNNNNNNN",
				"NNNNNNNN" + "NNNNNNNN" + "NNNNNNNN" + "NNNnNNNN",
				"nnnnnnnn" + "nnnnnnnn" + "nnnnnnnn" + "nnnnnnnn",
				"YSSSSSzz" + "zzzSSzzz" + "zzSSSSSY" + "YYSSSSYY",
				"YSSSzsSS" + "SWESSEWS" + "SSszSSSY" + "YSSsSSSY",
				"SSSSssSM" + "MMSssSMM" + "MSssSSSS" + "SSSSSSSS",
				"SSSSSSSs" + "SMMMMMMS" + "sSSSSSSS" + "SSSSSSSS",
				"sSSSSSss" + "SSszzsSS" + "ssSSSSSs" + "ssSSSSss");
		m.top(HEAD, rep('N', 8, 8));
		m.bottom(HEAD, rep('s', 8, 8));
		// bandana (épaisseur) et volume de la moustache
		m.strip(HAT,
				"NNNNNNNN" + "NNNNNNNN" + "NNNNNNNN" + "NNNNNNNN",
				"NNnNNNNN" + "NNNNnNNN" + "NNNNNnNN" + "NNNnnNNN",
				"nnnnnnnn" + "nnnnnnnn" + "nnnnnnnn" + "nnnnnnnn",
				"........" + "........" + "........" + "........",
				"........" + "........" + "........" + "........",
				".......M" + "M......M" + "M......." + "........",
				"........" + ".MMmmMM." + "........" + "........",
				"........" + "........" + "........" + "........");
		m.top(HAT, "NNNNNNNN", "NNNnNNNN", "NNNNNNnN", "NnNNNNNN", "NNNNNNNN", "NNNNnNNN", "NNNNNNNN", "NNNNNNNN");
		// pointes de la moustache (cubes en plus, zone libre 0..8 x 0..8)
		m.paint(0, 0, "MMMMMMMm", "mMMMMMMM", "MMMMMMMm", "mMMMMMMM", "MmMMMMMm", "MMMmMMMM", "MMMMMmMM", "mMMMMMMM");
		// corps : torse nu musclé, cicatrices en croix, large ceinture noire, pantalon crème
		m.strip(BODY,
				"SSSS" + "SSSSSSSS" + "SSSS" + "SSSSSSSS",
				"SSSS" + "SSsSSsSS" + "SSSS" + "SSSsSSSS",
				"SSSS" + "SXSXXSXS" + "SSSS" + "SSSSSSSS",
				"sSSS" + "SSXSSXSS" + "SSSs" + "SSSSsSSS",
				"SSSS" + "SXSXXSXS" + "SSSS" + "SSsSSSSS",
				"SSSs" + "SssSSssS" + "sSSS" + "SSSSSSSS",
				"SSSS" + "SSsSSsSS" + "SSSS" + "SSSSSSSS",
				"KKKK" + "KKKKKKKK" + "KKKK" + "KKKKKKKK",
				"KkKK" + "KkKKKKkK" + "KKkK" + "KKkKKkKK",
				"KKKK" + "KKKkkKKK" + "KKKK" + "KKKKKKKK",
				"UUUU" + "UUUUUUUU" + "UUUU" + "UUUUUUUU",
				"UuUU" + "UUUuUUUU" + "UUuU" + "UUUUuUUU");
		m.caps(BODY, 'S', 'U');
		// manteau blanc posé sur les épaules (doublure rouge)
		m.strip(JACKET,
				"CCCC" + "CL....LC" + "CCCC" + "CCCCCCCC",
				"CCCC" + "CL....LC" + "CCCC" + "CCCCCCCC",
				"CCcC" + "CL....LC" + "CcCC" + "CCCcCCCC",
				"CCCC" + "CL....LC" + "CCCC" + "CCCCCCCC",
				"CCCC" + "CL....LC" + "CCCC" + "CCCCCCcC",
				"CcCC" + "CL....LC" + "CCcC" + "CCCCCCCC",
				"CCCC" + "CL....LC" + "CCCC" + "CcCCCCCC",
				"CCCC" + "CL.KK.LC" + "CCCC" + "CCCCCCCC",
				"CCCC" + "CL.KkKLC" + "CCCC" + "CCCCcCCC",
				"CCCc" + "CL..K.LC" + "cCCC" + "CCCCCCCC",
				"CCCC" + "CL....LC" + "CCCC" + "CCCCCCCC",
				"CCCC" + "CL....LC" + "CCCC" + "CCCCCCCC");
		m.top(JACKET, "CCCCCCCC", "CCCCCCCC", "CL....LC", "CL....LC");
		// bras nus musclés
		m.strip(RARM,
				"SSSS" + "SSSS" + "SSSS" + "SSSS",
				"SSSs" + "SSSS" + "sSSS" + "SSSS",
				"SSSS" + "SsSS" + "SSSS" + "SSsS",
				"SsSS" + "SSSS" + "SSSS" + "SSSS",
				"SSSS" + "SSSS" + "SSsS" + "SSSS",
				"ssss" + "ssss" + "ssss" + "ssss",
				"SSSS" + "SSSS" + "SSSS" + "SSSS",
				"SSsS" + "SSSS" + "SSSS" + "SsSS",
				"SSSS" + "SSsS" + "SSSS" + "SSSS",
				"SSSS" + "SSSS" + "SsSS" + "SSSS",
				"SSSS" + "SSSS" + "SSSS" + "SSSS",
				"sSSs" + "SzzS" + "sSSs" + "SSSS");
		m.caps(RARM, 'S', 's');
		m.mirror(RARM, LARM);
		// jambes : pantalon crème bouffant, hautes bottes noires
		m.strip(RLEG,
				"UUUU" + "UUUU" + "UUUU" + "UUUU",
				"UUuU" + "UUUU" + "UUUU" + "UuUU",
				"UUUU" + "UUuU" + "UuUU" + "UUUU",
				"UuUU" + "UUUU" + "UUUU" + "UUUu",
				"UUUU" + "UuUU" + "UUUU" + "UUUU",
				"UUUu" + "UUUU" + "UUUu" + "UUUU",
				"BBBB" + "BBBB" + "BBBB" + "BBBB",
				"BBBB" + "BBbB" + "BBBB" + "BBBB",
				"BBbB" + "BBBB" + "BBBB" + "BbBB",
				"BBBB" + "BBBB" + "BbBB" + "BBBB",
				"BBBB" + "BBBB" + "BBBB" + "BBBB",
				"bbbb" + "bbbb" + "bbbb" + "bbbb");
		m.caps(RLEG, 'U', 'b');
		m.strip(RPANTS,
				"...." + "...." + "...." + "....",
				"...." + "...." + "...." + "....",
				"UUUU" + "UUUU" + "UUUU" + "UUUU",
				"UuUU" + "UUuU" + "UUUU" + "uUUU",
				"UUUU" + "UUUU" + "UuUU" + "UUUU",
				"uUuU" + "UuUu" + "uUuU" + "UuUu",
				"bbbb" + "bbbb" + "bbbb" + "bbbb",
				"...." + "...." + "...." + "....",
				"...." + "...." + "...." + "....",
				"...." + "...." + "...." + "....",
				"...." + "...." + "...." + "....",
				"...." + "...." + "...." + "....");
		m.mirror(RLEG, LLEG);
		m.mirror(RPANTS, LPANTS);
		m.noise(5);
		m.write("whitebeard");

		// accessoires 3D : immense manteau-cape, très grand col, épaulettes, bandana, ceinture, muscles
		MakeSkins ex = extras(12, 'C', 0xEDEBE3, 'c', 0xC2BDAF, 'L', 0x9E1C26, 'l', 0x76121C,
				'G', 0xE0B030, 'g', 0xA87C1C, 'Y', 0xFFE27A, 'N', 0x23252E, 'n', 0x15161C, 'K', 0x1E1E22, 'k', 0x3A3A44,
				'S', 0xC98E5E, 's', 0xA8724A, 'X', 0x8A3B2E);
		Coat coat = new Coat(20, 13, 10, 10, 14, 7);
		ex.coat(coat, 'C', 'c', 'L', 'l', '.', 'L');
		Part knot = new Part(0, 60, 3, 2, 1), t1 = new Part(8, 60, 1, 6, 1), t2 = new Part(12, 60, 1, 5, 1);
		Part belt = new Part(16, 60, 8, 3, 4), sash = new Part(40, 60, 2, 10, 1), pec = new Part(48, 60, 4, 3, 1);
		for (Part p : new Part[] {knot, t1, t2}) ex.all(p, (x, y) -> (x + y) % 3 == 0 ? 'n' : 'N');
		ex.all(belt, (x, y) -> y == 1 ? 'k' : 'K');
		ex.face(belt, 'F', "KKKkkKKK", "kkkKKkkk", "KKKkkKKK");
		ex.all(sash, (x, y) -> y == 9 ? 'k' : (y % 4 == 3 ? 'k' : 'K'));
		ex.all(pec, (x, y) -> y == 2 ? 's' : 'S');
		ex.face(pec, 'F', "SSSs", "XSXs", "sXss");
		ex.muscles(60, 60);
		ex.noise(4);
		ex.write("whitebeard_extras");
		List<Shot> shots = new ArrayList<>();
		coatShots(shots, coat);
		shots.add(new Shot(belt, 'F', 4, 15, false, false));
		shots.add(new Shot(sash, 'F', 8, 16, false, false));
		shots.add(new Shot(pec, 'F', 4, 9, false, false));
		shots.add(new Shot(pec, 'F', 8, 9, false, false));
		shots.add(new Shot(knot, 'B', 6, 1, false, true));
		shots.add(new Shot(t1, 'B', 8, 3, false, true));
		shots.add(new Shot(t2, 'B', 6, 3, false, true));
		m.preview("whitebeard", ex, shots);
	}

	// ------------------------------------------------------------------ Capitaine Morgan
	// Références : sa tenue dans l'anime sans le manteau (gilet bleu marine à revers et boutons, poitrine visible,
	// pantalon bleu à rayures de tigre rentré dans de hautes bottes lacées), cheveux blond pâle en brosse, sourcils
	// froncés, mâchoire d'acier crénelée « MÖWE », main-hache noire.
	static void morgan() throws Exception {
		MakeSkins m = new MakeSkins(3,
				'U', 0xCF946C, 'S', 0xBA7C5A, 'T', 0xA86D4E, 's', 0x93603F, 'z', 0x6A4030,
				'H', 0xEEE39E, 'h', 0xCDBF78,
				'W', 0xEDEDE8, 'E', 0x2E1E18,
				'N', 0x1E2A50, 'n', 0x131B36, 'm', 0x34477E,
				'K', 0x17171C, 'G', 0xE0B540,
				'P', 0x4069A2, 'p', 0x1A2B55,
				'B', 0xA27A58, 'b', 0x6E4D34, 'X', 0x3A281C,
				'o', 0x1E1E22);
		// tête : cheveux ras sous la brosse, front, oreilles (visage, brosse de cheveux et mâchoire : accessoires 3D)
		m.strip(HEAD,
				"HHhHHHhH" + "HSSSSSSH" + "HhHHHhHH" + "HHhHHHhH",
				"HhHHHhHH" + "hSSSSSSh" + "HHhHHHhH" + "hHHHhHHH",
				"HHHhHHhT" + "SEESSEES" + "ThHHhHHH" + "HHhHHhHH",
				"hHHzsTTS" + "SWEzzEWS" + "STTszHHh" + "HhHHHHhH",
				"TSSzsSST" + "SSSssSSS" + "TSSszSST" + "TSSSSSST",
				"TSSSzSST" + "SSzzzzSS" + "TSSzSSST" + "TSSSSSST",
				"TSSSSSST" + "SSSSSSSS" + "TSSSSSST" + "TSSSSSST",
				"sTTTTTTs" + "sSSSSSSs" + "sTTTTTTs" + "sTTTTTTs");
		m.top(HEAD, "HHHHHHHH", "HhHHHHhH", "HHHHHHHH", "HHHhHHHH", "HHHHHHHH", "HhHHHhHH", "HHHHHHHH", "HHHHHHHH");
		m.bottom(HEAD, "ssssssss", "ssssssss", "ssssssss", "ssssssss", "ssssssss", "ssssssss", "ssssssss", "ssssssss");
		// pas de couche chapeau : la brosse de cheveux est un accessoire 3D à double résolution
		// corps : gilet bleu marine ouvert en V sur la poitrine, couture du dos, plis à la taille ; ceinture ;
		// haut du pantalon tigré
		m.strip(BODY,
				"NNNN" + "NNUSSUNN" + "NNNN" + "NNNNNNNN",
				"NNNN" + "NNNTTNNN" + "NNNN" + "NNNNNNNN",
				"NNNN" + "NNNnnNNN" + "NNNN" + "NNNnnNNN",
				"NNNN" + "NNNnNNNN" + "NNNN" + "NNNnnNNN",
				"NnNN" + "nNNnNNNn" + "NNnN" + "NNNnnNNN",
				"NNNN" + "NNNnNNNN" + "NNNN" + "nNNnnNNn",
				"NNNN" + "nNNnNNNn" + "NNNN" + "NNNnnNNN",
				"nnnn" + "NnNnNNnN" + "nnnn" + "nNNnnNNn",
				"KKKK" + "KKKKKKKK" + "KKKK" + "KKKKKKKK",
				"PPPP" + "PPPPPPPP" + "PPPP" + "PPPpPPPP",
				"pppp" + "pppppppp" + "pPPP" + "PPPPpppp",
				"PPPP" + "PPPPPPPP" + "PpPP" + "PPPPPPPP");
		m.caps(BODY, 'N', 'P');
		// couche externe (en relief) : revers du gilet, boutons dorés, ceinture et sa boucle
		m.strip(JACKET,
				"...." + ".m....m." + "...." + "........",
				"...." + "..m..m.." + "...." + "........",
				"...." + "...mm..." + "...." + "........",
				"...." + "...G...." + "...." + "........",
				"...." + "........" + "...." + "........",
				"...." + "...G...." + "...." + "........",
				"...." + "........" + "...." + "........",
				"...." + "...G...." + "...." + "........",
				"KKKK" + "KKKGGKKK" + "KKKK" + "KKKKKKKK",
				"...." + "........" + "...." + "........",
				"...." + "........" + "...." + "........",
				"...." + "........" + "...." + "........");
		// bras droit (articulé au coude, ligne 6) : bras nu musclé, coude, avant-bras serré par la sangle noire de la
		// prothèse (manchon, manche et lame en 3D) ; le dessous du bras est le coude
		m.strip(RARM,
				"TSSS" + "SUSS" + "SSST" + "TSST",
				"TSST" + "SUUS" + "TSST" + "TSST",
				"TSSS" + "SSSS" + "SSST" + "TSST",
				"ssss" + "ssss" + "ssss" + "ssss",
				"TSST" + "SSUS" + "TSST" + "TSST",
				"TSsT" + "SSSs" + "TsST" + "TSST",
				"sTTs" + "TSSs" + "sTTs" + "sTTs",
				"oooo" + "oooo" + "oooo" + "oooo",
				"oooo" + "oooo" + "oooo" + "oooo",
				"oooo" + "oooo" + "oooo" + "oooo",
				"oooo" + "oooo" + "oooo" + "oooo",
				"oooo" + "oooo" + "oooo" + "oooo");
		m.caps(RARM, 'S', 's');
		// bras gauche : bras nu, avant-bras puissant, poing serré
		m.strip(LARM,
				"TSST" + "SSUS" + "TSST" + "TSST",
				"TSST" + "SUUS" + "TSST" + "TsST",
				"TsST" + "SSSS" + "TsST" + "TSST",
				"ssss" + "ssss" + "ssss" + "ssss",
				"TSST" + "SUSS" + "TSST" + "TSST",
				"TSsT" + "SUSS" + "TSST" + "TSST",
				"TSST" + "SSsS" + "TSST" + "TSST",
				"TSST" + "SSSS" + "TSST" + "TSsT",
				"sSST" + "SSSs" + "TSSs" + "TSST",
				"TSST" + "SSSS" + "TSST" + "TSST",
				"TSST" + "zSzS" + "TSST" + "TSST",
				"sTTs" + "TssT" + "sTTs" + "sTTs");
		m.caps(LARM, 'S', 'S');
		// jambes : pantalon bleu à rayures de tigre (bandes effilées), bouffant au-dessus de hautes bottes lacées
		m.strip(RLEG,
				"Pppp" + "pppp" + "pppp" + "PPPP",
				"PPPP" + "PPPP" + "PPPP" + "pPPP",
				"pppp" + "pppP" + "PPPP" + "Pppp",
				"PPPp" + "PPPp" + "PPPP" + "PPPP",
				"PPPP" + "pppp" + "pppp" + "pppP",
				"PPPP" + "PPPP" + "PPPP" + "PPPp",
				"bbbb" + "bbbb" + "bbbb" + "bbbb",
				"BBBb" + "BXXB" + "bBBB" + "BBBB",
				"BBBb" + "BbbB" + "bBBB" + "BBBB",
				"BBBb" + "BXXB" + "bBBB" + "BBBB",
				"BBBB" + "BbbB" + "BBBB" + "bBBb",
				"bbbb" + "bbbb" + "bbbb" + "bbbb");
		m.caps(RLEG, 'P', 'b');
		m.strip(RPANTS,
				"...." + "...." + "...." + "....",
				"...." + "...." + "...." + "....",
				"...." + "...." + "...." + "....",
				"...." + "...." + "...." + "....",
				"...." + "...." + "...." + "....",
				"PPPP" + "PPPP" + "PPPP" + "PPPp",
				"bbbb" + "bbbb" + "bbbb" + "bbbb",
				"...." + "...." + "...." + "....",
				"...." + "...." + "...." + "....",
				"...." + "...." + "...." + "....",
				"...." + "...." + "...." + "....",
				"...." + "...." + "...." + "....");
		m.mirror(RLEG, LLEG);
		m.mirror(RPANTS, LPANTS);
		m.noise(5);
		m.write("morgan");

		// accessoires 3D : visage détaillé, mâchoire d'acier, main-hache (manchon noir, manche en bois, lame), bouts des
		// bottes, muscles
		MakeSkins ex = extras(13,
				'U', 0xCF946C, 'S', 0xBA7C5A, 'T', 0xA86D4E, 's', 0x93603F, 'z', 0x6A4030,
				'D', 0x3A2620, 'E', 0x1A1210, 'W', 0xEDEDE8, 'g', 0xA8A29E,
				'J', 0x8A8A90, 'j', 0x5A5A60, 'i', 0xB8BAC0, 'o', 0x26262A,
				'K', 0x1E1E22, 'k', 0x34343A, 'R', 0x6A6E76,
				'a', 0x45494F, 'A', 0x7A7F89, 'L', 0x9EA4AE, 'e', 0xC4CCDA, 'Q', 0xEEF2F8,
				'w', 0xA2674C, 'q', 0x7C4A36, 'x', 0x4E3024,
				'B', 0xA27A58, 'b', 0x6E4D34,
				'H', 0xEEE39E, 'h', 0xBFAE68, 'Y', 0xFBF5CF);
		// brosse de cheveux (calotte 17 x 5 x 17 demi-pixels) : blond pâle strié de mèches sombres et de reflets ; la
		// frange est dentelée et laisse le front dégagé (cheveux qui descendent seulement aux tempes), les côtés et la
		// nuque finissent en pointes ; mèches en pointe : un reflet sur l'arête
		Part cap = new Part(44, 0, 17, 5, 17), spike = new Part(112, 0, 2, 2, 2);
		Shader strands = (x, y) -> (x * 5 + (y / 2) * 3) % 7 == 0 ? 'h' : ((x * 3 + y * 7) % 11 == 4 ? 'Y' : 'H');
		ex.face(cap, 'T', (x, y) -> (x * 7 + y * 5) % 9 == 0 ? 'h' : ((x * 3 + y * 11) % 13 == 5 ? 'Y' : 'H'));
		ex.face(cap, 'F', (x, y) -> {
			boolean temple = x <= 1 || x >= 15;
			boolean hair = y < 2 || (y == 2 && (temple || x % 3 != 2)) || (y == 3 && (temple || x == 2 || x == 14)) || (y == 4 && (x == 0 || x == 16));
			return hair ? strands.at(x, y) : '.';
		});
		ex.face(cap, 'B', (x, y) -> y < 4 || x % 2 == 0 ? strands.at(x, y) : '.');
		ex.face(cap, 'R', (x, y) -> y < 3 || (y == 3 && (x % 3 != 1 || x >= 14)) || (y == 4 && (x % 3 == 0 || x >= 15)) ? strands.at(x, y) : '.');
		ex.face(cap, 'L', (x, y) -> y < 3 || (y == 3 && (x % 3 != 1 || x <= 2)) || (y == 4 && (x % 3 == 0 || x <= 1)) ? strands.at(x, y) : '.');
		ex.all(spike, (x, y) -> x == y ? 'Y' : (x + y == 1 ? 'H' : 'h'));
		// prothèse de mâchoire (moitié d'échelle : 17 x 9 pixels sur la largeur du visage) : bord crénelé, bouche
		// gravée en double arc (la mouette), inscription « MÖWE », hachures du menton ; charnières et boulons vers les oreilles
		Part plate = new Part(0, 60, 17, 9, 1), hinge = new Part(40, 60, 1, 10, 2), bolt = new Part(48, 60, 2, 2, 2);
		String[] plateFront = {
				"iJJ..JJ...JJ..JJi",
				"JJJ..JJ...JJ..JJJ",
				"JJJJJJJJJJJJJJJJJ",
				"JJJJJJjjJjjJJJJJJ",
				"JJJJJjJJjJJjJJJJJ",
				"JJJJJJJJJJJJJJJJJ",
				"JJJJJojoJoJooJJJJ",
				"jJJJJJJJJJJJJJJJj",
				"jjojjojjojjojjojj"};
		ex.face(plate, 'F', plateFront);
		ex.face(plate, 'B', (x, y) -> plateFront[y].charAt(16 - x) == '.' ? '.' : 'j');
		ex.face(plate, 'T', (x, y) -> plateFront[0].charAt(x) == '.' ? '.' : 'J');
		ex.face(plate, 'D', (x, y) -> 'j');
		ex.face(plate, 'R', (x, y) -> 'j');
		ex.face(plate, 'L', (x, y) -> 'j');
		ex.all(hinge, (x, y) -> y == 0 || y == 9 ? 'j' : (x == 0 ? 'i' : 'J'));
		ex.all(bolt, (x, y) -> x == y ? 'i' : 'J');
		// attaches latérales : barre d'acier bordée de sombre (liseré clair sur un bord), boulon rond à fente
		Part bracket = new Part(0, 12, 1, 6, 2), pivot = new Part(8, 12, 2, 3, 3);
		ex.all(bracket, (x, y) -> y == 0 || y == 5 ? 'j' : (x == 0 ? 'i' : 'J'));
		ex.all(pivot, (x, y) -> 'j');
		ex.face(pivot, 'R', "jJj", "JoJ", "jJj");
		ex.face(pivot, 'L', "jJj", "JoJ", "jJj");
		// main-hache : manchon noir riveté, collet noir, manche en bois qui dépasse en pointe, lame noire près du
		// manchon puis acier strié, tranchant blanc festonné
		Part socket = new Part(0, 72, 5, 6, 5), neck = new Part(24, 72, 2, 4, 4);
		ex.all(socket, (x, y) -> y == 0 || y == 5 ? 'k' : ((y == 1 || y == 4) && x % 2 == 1 ? 'R' : 'K'));
		ex.face(socket, 'T', (x, y) -> 'k');
		ex.face(socket, 'D', (x, y) -> 'k');
		ex.all(neck, (x, y) -> y == 1 && x == 1 ? 'R' : 'K');
		Part peg = new Part(0, 24, 3, 4, 3), pegTip = new Part(16, 24, 2, 2, 2);
		ex.all(peg, (x, y) -> (x + 2 * y) % 7 == 3 ? 'x' : (x % 2 == 1 ? 'q' : 'w'));
		ex.all(pegTip, (x, y) -> y == 1 ? 'q' : 'w');
		int[][] blade = {{5, 6}, {4, 8}, {3, 10}, {2, 12}, {1, 14}, {0, 16}, {0, 16}, {1, 14}};
		for (int i = 0; i < blade.length; i++) {
			int top = blade[i][0], h = blade[i][1], col = i;
			Part p = new Part(40 + 4 * i, 72, 1, h, 1);
			Shader steel = (x, y) -> {
				int yw = top + y;
				// festons : le dernier rang est creusé deux pixels sur quatre, le rang d'avant devient le fil blanc
				boolean notch = yw >= 1 && yw <= 14 && (yw - 1) % 4 >= 2;
				if (col == 7) return notch ? '.' : 'Q';
				if (col == 6) return notch ? 'Q' : 'e';
				if (col <= 1) return y == 0 || y == h - 1 ? 'K' : (col == 0 ? 'K' : 'a');
				if (y == 0 || y == h - 1) return 'a';
				if ((yw + col) % 5 == 0) return 'L';
				return col == 5 ? 'L' : 'A';
			};
			ex.all(p, steel);
		}
		// bouts des bottes : coque arrondie qui dépasse devant le pied, semelle sombre
		Part toe = new Part(32, 24, 4, 2, 1);
		ex.all(toe, (x, y) -> y == 1 ? 'b' : 'B');
		ex.face(toe, 'T', (x, y) -> x == 0 || x == 3 ? 'b' : 'B');
		ex.face(toe, 'D', (x, y) -> 'b');
		ex.muscles(40, 92);
		ex.noise(4);
		// visage à double résolution (16 x 9, plaqué devant la tête), peint après le bruit pour rester net : front
		// éclairé, rides du lion, sourcils épais qui plongent vers le nez, paupières lourdes, yeux qui fixent, poches
		// sous les yeux, long nez éclairé aux narines sombres, rides des joues ; dents visibles entre les créneaux
		Part face = new Part(0, 0, 16, 9, 0);
		ex.face(face, 'F',
				"TSSSSSUUUUSSSSST",
				"TDDSSSzSSzSSSDDT",
				"TSDDDDSzzSDDDDST",
				"TzzzDDDUUDDDzzzT",
				"TsWWEWsUUsWEWWsT",
				"TzsssTsUUsTssszT",
				"TzTSSTzUUzTSSTzT",
				"TzWWWTWWWWTWWWzT",
				"TzWgWTWgWWTWgWzT");
		ex.write("morgan_extras");
		List<Shot> shots = new ArrayList<>();
		shots.add(new Shot(socket, 'F', -1, 15, false, false));
		shots.add(new Shot(socket, 'B', 12, 15, false, true));
		shots.add(new Shot(peg, 'F', 1, 21, false, false));
		shots.add(new Shot(pegTip, 'F', 1, 25, false, false));
		shots.add(new Shot(peg, 'B', 13, 21, false, true));
		shots.add(new Shot(pegTip, 'B', 13, 25, false, true));
		for (int i = 0; i < blade.length; i++) {
			shots.add(new Shot(new Part(40 + 4 * i, 72, 1, blade[i][1], 1), 'R', -2 - i, 9 + blade[i][0], true, false));
		}
		shots.add(new Shot(toe, 'F', 4, 30, false, false));
		shots.add(new Shot(toe, 'F', 8, 30, false, false));
		m.preview("morgan", ex, shots);
		// gros plan du visage : visage et prothèse à double résolution, l'aperçu plat ne les montre pas
		int cell = 16;
		BufferedImage img = new BufferedImage(18 * cell, 19 * cell, BufferedImage.TYPE_INT_ARGB);
		java.awt.Graphics2D g = img.createGraphics();
		g.setColor(new java.awt.Color(0x30, 0x33, 0x3A));
		g.fillRect(0, 0, img.getWidth(), img.getHeight());
		for (Part p : new Part[] {HEAD, HAT}) {
			int[] r = rect(p, 'F');
			for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
				int c = m.px[(r[1] + y) * 64 + r[0] + x];
				if ((c >>> 24) == 0) continue;
				g.setColor(new java.awt.Color(c, true));
				g.fillRect((1 + 2 * x) * cell, (1 + 2 * y) * cell, 2 * cell, 2 * cell);
			}
		}
		blit(g, ex, rect(face, 'F'), 1, 3, cell);
		blit(g, ex, rect(cap, 'F'), 0, 0, cell);
		blit(g, ex, rect(plate, 'F'), 0, 1 + 10, cell);
		g.dispose();
		ImageIO.write(img, "png", new File(PREVIEW + "morgan_visage_apercu.png"));
	}

	// ------------------------------------------------------------------ Capitaine Kuro
	static void kuro() throws Exception {
		// accessoires 3D : manteau de capitaine, col, épaulettes, lunettes, mèches, griffes recourbées
		MakeSkins ex = extras(15, 'A', 0x1C1C22, 'a', 0x34343E, 'L', 0x8E1820, 'l', 0x6A1018,
				'G', 0xD8A828, 'g', 0x9C761C, 'Y', 0xFFE27A, 'O', 0x101012, 'X', 0xC8CCD4, 'x', 0x7E848E, 'w', 0xF4F8FC,
				'H', 0x1C2620, 'h', 0x34463A);
		Coat coat = new Coat(18, 12, 11, 8, 12, 6);
		ex.coat(coat, 'A', 'a', 'L', 'l', 'G', 'L');
		Part glasses = new Part(0, 60, 9, 2, 9), blade = new Part(40, 60, 1, 7, 1), tip = new Part(44, 60, 1, 5, 1);
		Part hair = new Part(48, 60, 8, 2, 3);
		// monture ronde (verres transparents pour laisser voir les yeux) et branches jusqu'aux oreilles
		ex.face(glasses, 'F', "O..OOO..O", ".OO...OO.");
		ex.face(glasses, 'R', "....OOOOO", "........O");
		ex.face(glasses, 'L', "OOOOO....", "O........");
		ex.all(blade, (x, y) -> y == 0 ? 'x' : (x == 0 ? 'X' : 'x'));
		ex.face(blade, 'F', (x, y) -> y == 0 ? 'x' : 'X');
		ex.all(tip, (x, y) -> y >= 3 ? 'w' : 'X');
		ex.all(hair, (x, y) -> (x + y) % 3 == 0 ? 'h' : 'H');
		ex.noise(3);
		ex.write("kuro_extras");

		for (String face : new String[] {"", "_smile", "_angry"}) {
			MakeSkins m = new MakeSkins(5,
					'S', 0xE8C8A4, 's', 0xC9A584, 'z', 0x8E6E50,
					'H', 0x1C2620, 'h', 0x34463A,
					'O', 0x1A1A1A, 'l', 0xDDE6EE, 'E', 0x22201C, 'T', 0xF5F1E6, 'r', 0x7A1E1E,
					'A', 0x1C1C22, 'a', 0x2C2C36, 'W', 0xF0F0F0, 'w', 0xC8C8CC, 'K', 0x0C0C10,
					'Y', 0xE8C020, 'V', 0x2C2C30, 'X', 0xB8BCC4, 'x', 0x7E848E, 'B', 0xF2F2EE, 'b', 0xBDBDB8, 'N', 0x101014);
			// visage : cheveux plaqués en arrière, yeux plissés derrière les lunettes, expression selon la situation
			String[] front = switch (face) {
				case "_smile" -> new String[] {"HHHHHHHH", "HhHHHHhH", "SSSSSSSS", "SSzSSzSS", "SEESSEES", "SSSssSSS", "SzTTTTzS", "SSzzzzSS"};
				case "_angry" -> new String[] {"HHHHHHHH", "HhHHHHhH", "zzSSSSzz", "SSzSSzSS", "SrESSErS", "SSSssSSS", "STTTTTTS", "SzrrrrzS"};
				default -> new String[] {"HHHHHHHH", "HhHHHHhH", "SSSSSSSS", "SzzSSzzS", "SEsSSsES", "SSSssSSS", "SSSzzSSS", "SSSSSSSS"};
			};
			String[] right = {"HHHHHHHH", "HHHHHHHH", "HHHHHHSS", "HHHHHSSS", "HHHHsSSS", "HHHHzsSS", "HHHHSSSS", "HHHSSSSs"};
			String[] rows = new String[8];
			for (int y = 0; y < 8; y++) {
				String left = new StringBuilder(right[y]).reverse().toString();
				String backRow = y < 7 ? (y % 3 == 1 ? "HHhHHhHH" : "HHHHHHHH") : "SSHHHHSS";
				rows[y] = right[y] + front[y] + left + backRow;
			}
			m.strip(HEAD, rows);
			m.top(HEAD, "HHHHHHHH", "HHhHHhHH", "HHHHHHHH", "HhHHHHhH", "HHHHHHHH", "HHhHHhHH", "HHHHHHHH", "HhHHHHhH");
			m.bottom(HEAD, rep('s', 8, 8));
			m.strip(HAT,
					"HHHHHHHH" + "HHHHHHHH" + "HHHHHHHH" + "HHHHHHHH",
					"HHHHHHH." + "........" + ".HHHHHHH" + "HHHhHHHH",
					"HHHHH..." + "........" + "...HHHHH" + "HHHHHHHH",
					"HHHH...." + "........" + "....HHHH" + "HhHHHHhH",
					"HHH....." + "........" + ".....HHH" + "HHHHHHHH",
					"HH......" + "........" + "......HH" + "HHHHHHHH",
					"........" + "........" + "........" + "HHhHHhHH",
					"........" + "........" + "........" + "........");
			m.top(HAT, "HhHHHHhH", "HHHHHHHH", "HHhHHhHH", "HHHHHHHH", "HhHHHHhH", "HHHHHHHH", "HHHHHHHH", "HHhHHhHH");
			// corps : chemise blanche, cravate jaune rayée de noir, veston noir boutonné
			m.strip(BODY,
					"AAAA" + "AWWYYWWA" + "AAAA" + "AAAAAAAA",
					"AAAA" + "AAWKKWAA" + "AAAA" + "AAAAAAAA",
					"AaAA" + "AAWYYWAA" + "AAaA" + "AAaAAAAA",
					"AAAA" + "AAAKKAAA" + "AAAA" + "AAAAAAAA",
					"AAAA" + "AAAYYAAA" + "AAAA" + "AAAAAaAA",
					"AAAa" + "AAAKKAAA" + "aAAA" + "AAAAAAAA",
					"AAAA" + "AAAYYAAA" + "AAAA" + "AaAAAAAA",
					"AaAA" + "AAXKKXAA" + "AAaA" + "AAAAAAAA",
					"AAAA" + "AAAaaAAA" + "AAAA" + "AAAAAAAA",
					"AAAA" + "AAXaaXAA" + "AAAA" + "AAAaaAAA",
					"AAAA" + "AAAAAAAA" + "AAAA" + "AAAaaAAA",
					"AAaA" + "AAaAAaAA" + "AaAA" + "AAAaaAAA");
			m.caps(BODY, 'A', 'A');
			m.strip(JACKET,
					"aaaa" + "aw....wa" + "aaaa" + "aaaaaaaa",
					"AAAA" + "Aaw..waA" + "AAAA" + "AAAAAAAA",
					"AAAA" + "AAa..aAA" + "AAAA" + "AAAAAAAA",
					"...." + "..a..a.." + "...." + "........",
					"...." + "........" + "...." + "........",
					"...." + "........" + "...." + "........",
					"...." + "........" + "...." + "........",
					"...." + "........" + "...." + "........",
					"AAAA" + "AAAAAAAA" + "AAAA" + "AAAAAAAA",
					"...." + "........" + "...." + "........",
					"...." + "........" + "...." + "........",
					"...." + "........" + "...." + "........");
			m.top(JACKET, "aaaaaaaa", "aaaaaaaa", "........", "........");
			// bras : manche noire, manchette blanche, gant des griffes
			m.strip(RARM,
					"AAAA" + "AAAA" + "AAAA" + "AAAA",
					"AAAA" + "AaAA" + "AAAA" + "AAaA",
					"AaAA" + "AAAA" + "AAaA" + "AAAA",
					"AAAA" + "AAAa" + "AAAA" + "AAAA",
					"AAAa" + "AAAA" + "AAAA" + "aAAA",
					"AAAA" + "AAAA" + "AaAA" + "AAAA",
					"AAAA" + "aAAA" + "AAAA" + "AAAA",
					"AaAA" + "AAAA" + "AAAA" + "AAAa",
					"AAAA" + "AAAA" + "AAAA" + "AAAA",
					"WWWW" + "WWWW" + "WWWW" + "WWWW",
					"VVVV" + "VVVV" + "VVVV" + "VVVV",
					"VVVV" + "XVXV" + "VVVV" + "VVVV");
			m.caps(RARM, 'A', 'V');
			m.strip(RSLEEVE,
					"...." + "...." + "...." + "....",
					"...." + "...." + "...." + "....",
					"...." + "...." + "...." + "....",
					"...." + "...." + "...." + "....",
					"...." + "...." + "...." + "....",
					"...." + "...." + "...." + "....",
					"...." + "...." + "...." + "....",
					"...." + "...." + "...." + "....",
					"aaaa" + "aaaa" + "aaaa" + "aaaa",
					"...." + "...." + "...." + "....",
					"VVVV" + "VVVV" + "VVVV" + "VVVV",
					"VxVV" + "XxXx" + "VVxV" + "VVVV");
			m.mirror(RARM, LARM);
			m.mirror(RSLEEVE, LSLEEVE);
			// jambes : pantalon noir, guêtres blanches sur chaussures noires
			m.strip(RLEG,
					"AAAA" + "AAAA" + "AAAA" + "AAAA",
					"AaAA" + "AAAA" + "AAAA" + "AAaA",
					"AAAA" + "AAaA" + "AaAA" + "AAAA",
					"AAAa" + "AAAA" + "AAAA" + "AAAA",
					"AAAA" + "AAAA" + "AAAa" + "aAAA",
					"AaAA" + "aAAA" + "AAAA" + "AAAA",
					"AAAA" + "AAAA" + "AAAA" + "AAAA",
					"AAAA" + "AAAa" + "AaAA" + "AAAA",
					"AAAA" + "AAAA" + "AAAA" + "AAAA",
					"BBBB" + "BBBB" + "BBBB" + "BBBB",
					"BbBB" + "BBbB" + "BBBb" + "BBBB",
					"NNNN" + "NNNN" + "NNNN" + "NNNN");
			m.caps(RLEG, 'A', 'N');
			m.strip(RPANTS,
					"...." + "...." + "...." + "....",
					"...." + "...." + "...." + "....",
					"...." + "...." + "...." + "....",
					"...." + "...." + "...." + "....",
					"...." + "...." + "...." + "....",
					"...." + "...." + "...." + "....",
					"...." + "...." + "...." + "....",
					"...." + "...." + "...." + "....",
					"...." + "...." + "...." + "....",
					"...." + "...." + "...." + "....",
					"...." + "...." + "...." + "....",
					"NNNN" + "NNNN" + "NNNN" + "NNNN");
			m.mirror(RLEG, LLEG);
			m.mirror(RPANTS, LPANTS);
			m.noise(3);
			m.write("kuro" + face);
			List<Shot> shots = new ArrayList<>();
			coatShots(shots, coat);
			shots.add(new Shot(glasses, 'F', 3, 4, false, false));
			for (int i = 0; i < 4; i++) {
				shots.add(new Shot(blade, 'F', i, 18, false, false));
				shots.add(new Shot(tip, 'F', i, 25, false, false));
				shots.add(new Shot(blade, 'F', 12 + i, 18, false, false));
				shots.add(new Shot(tip, 'F', 12 + i, 25, false, false));
			}
			shots.add(new Shot(hair, 'B', 4, 2, false, true));
			m.preview("kuro" + face, ex, shots);
		}
	}
}
