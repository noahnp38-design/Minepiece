/*
 * Pièces de forge supplémentaires : 20 styles de sabre originaux, chacun avec sa lame, sa garde et son manche (60 pièces
 * toutes différentes), construits comme les sabres de tools/MakeSwordModels.java (cubes au format libre, texture peinte
 * ici, intégrée au .bbmodel) et dans le même repère : garde en y = 0, lame vers +y (dos côté -x, tranchant côté +x, plat
 * face à ±z), poignée vers -y à partir de y = -1.45. Groupes « Lame », « Garde » / « Habaki et tsuba » et « Poignée » :
 * tools/MakeForgeParts.java les découpe en pièces comme les autres sabres.
 *
 * Pour que n'importe quelle pièce s'emboîte avec n'importe quelle autre (y compris Yoru, Wado...) et que l'échelle commune
 * de la forge ne change pas : lame longue de 66 au plus, large de 3,4 au plus à la base ; poignée de 30 au plus, large de
 * 1,45 au plus près de la garde ; garde comprise entre y = -1.65 et la base de la lame, à moins de 15 du centre.
 *
 *   java tools/MakeForgeCustom.java [styles...] [--apercu <dossier>]   (depuis la racine du projet ; sans style : tous)
 *
 * Écrit pour chaque style <s> :
 *   - tools/forge/custom/forge_<s>.bbmodel (s'ouvre dans Blockbench)
 *   - textures/item/forge_<s>.png, et le Haki : textures/item/haki/forge_<s>_koka_1..12.png, forge_<s>_king.png (+ .mcmeta)
 * Ensuite : java tools/MakeForgeParts.java  (modèles des pièces et du sabre forgé).
 */
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.DoubleUnaryOperator;
import javax.imageio.ImageIO;

public class MakeForgeCustom extends MakeSwordModels {
	/** Clé (objets lame_<clé>...) et nom affiché. Même ordre que minepiece.noah.forge.ForgeSword. */
	static final String[][] STYLES = {
			{"corail", "Corail"}, {"tempete", "Tempête"}, {"kraken", "Kraken"}, {"sakura", "Sakura"}, {"lune", "Lune"},
			{"braise", "Braise"}, {"givre", "Givre"}, {"jade", "Jade"}, {"obsidienne", "Obsidienne"}, {"os", "Os"},
			{"marine", "Marine"}, {"pirate", "Pirate"}, {"tigre", "Tigre"}, {"dragon", "Dragon"}, {"soleil", "Soleil"},
			{"abysse", "Abysse"}, {"tonnerre", "Tonnerre"}, {"rose_des_vents", "Rose des vents"}, {"bambou", "Bambou"},
			{"crepuscule", "Crépuscule"}};

	static Path bbmodelOf(String nom) { return ROOT.resolve("tools/forge/custom/" + nom + ".bbmodel"); }

	// =================================================================================================== palettes

	static final int[] SILVER = {hex(0xEEF1F4), hex(0xAEB5BD), hex(0x4A5058)};
	static final int[] IRON = {hex(0x8C9096), hex(0x55595F), hex(0x222428)};
	static final int[] BRONZE = {hex(0xDDA56A), hex(0x9C6A3A), hex(0x452A14)};
	static final int[] CORAL = {hex(0xFFA592), hex(0xD5554A), hex(0x6A1C18)};
	static final int[] JADE = {hex(0xA6E6BC), hex(0x3E9E6A), hex(0x154A2E)};
	static final int[] OBS = {hex(0x9A78C8), hex(0x3A2A52), hex(0x0E0A16)};
	static final int[] BONE = {hex(0xF7F1E0), hex(0xD8CCA8), hex(0x7A6C4C)};
	static final int[] NAVY = {hex(0x6A8AD0), hex(0x22386E), hex(0x0A1430)};
	static final int[] ICE = {hex(0xF0FAFF), hex(0x9CCDEC), hex(0x3A6A92)};
	static final int[] BAMB = {hex(0xD4E096), hex(0x8AA048), hex(0x3A4A18)};
	static final int[] TEAL = {hex(0x86DCD2), hex(0x2A7A74), hex(0x0C2E2C)};
	static final int[] RED = {hex(0xF27060), hex(0xA81E22), hex(0x460A0C)};
	static final int[] SUN = {hex(0xFFE28A), hex(0xE2A530), hex(0x7A4A0C)};
	static final int[] VIOLET = {hex(0xD8A6EC), hex(0x7A3E9A), hex(0x2C1040)};
	static final int[] RUBIS = {hex(0xFF9AA4), hex(0xC0182C), hex(0x480610)};
	static final int[] AMETHYSTE = {hex(0xE6B8FF), hex(0x8A3ED0), hex(0x2E0C56)};
	static final int[] TOPAZE = {hex(0xFFF0A0), hex(0xF0B020), hex(0x6A4404)};
	static final int[] AIGUE = {hex(0xB8FFF6), hex(0x20C8C0), hex(0x045450)};
	static final int[] PERLE = {hex(0xFFFFFF), hex(0xE4E0EC), hex(0x8E88A0)};

	// =================================================================================================== outils

	/** Lame quelconque : dos en x = back(t), largeur width(t) vers +x (t de 0 à 1, longueur L). */
	void blade(double L, int n, DoubleUnaryOperator back, DoubleUnaryOperator width, BladePaint bp, int edge, int spine, int tip, double BZ) {
		group = "Lame";
		double[] T = slices(width, n, L);
		int N = T.length - 1;
		for (int i = 0; i < N; i++) {
			double ta = T[i], tb = T[i + 1], tm = (ta + tb) / 2;
			double[] A = {back.applyAsDouble(ta), ta * L}, B = {back.applyAsDouble(tb), tb * L};
			double dx = B[0] - A[0], dy = B[1] - A[1], len = Math.hypot(dx, dy);
			double wm = width.applyAsDouble(tm);
			if (wm < 0.05) continue;
			double nx = dy / len, ny = -dx / len;
			double cx = (A[0] + B[0]) / 2 + nx * wm / 2, cy = (A[1] + B[1]) / 2 + ny * wm / 2;
			double half = len / 2 + (i == 0 ? 0.6 : 0.12);
			double s0 = ta * L, s1 = tb * L;
			final double fw = wm;
			Box b = cbox(String.format(Locale.ROOT, "Lame %02d", i + 1), cx, cy, 0, wm / 2, half, BZ - 0.01 * (i % 3));
			b.rot(0, 0, -Math.toDegrees(Math.atan2(dx, dy)));
			b.ns((u, v, w, h) -> bp.at(u, v, w, h, fw, s1 - v * (s1 - s0) / h));
			b.face("east", (u, v, w, h) -> grain(edge, u, v, 0.06, 3));
			b.face("west", (u, v, w, h) -> grain(spine, u, v, 0.1, 4));
			if (i == N - 1) b.face("up", (u, v, w, h) -> tip);
		}
	}

	/** Katana : dos courbé (sori), tranchant à +x, kissaki arrondi. */
	void katana(double L, double sori, double w0, double w1, BladePaint bp, int edge, int spine, int tip) {
		blade(L, 52, t -> -w0 / 2 - sori * Math.pow(t, 1.7), t -> katanaWidth(t, w0, w1), bp, edge, spine, tip, 0.28);
	}

	/** Lame à double tranchant, centrée sur l'axe (décalage latéral off(t), pour les lames ondulées). */
	void dbl(double L, int n, DoubleUnaryOperator width, DoubleUnaryOperator off, BladePaint bp, int edge, int tip, double BZ) {
		blade(L, n, t -> -width.applyAsDouble(t) / 2 + off.applyAsDouble(t), width, bp, edge, edge, tip, BZ);
	}

	/** Pointe effilée : largeur w jusqu'à t0, puis jusqu'à 0 au bout (p > 1 : pointe plus fine). */
	static double point(double t, double t0, double w, double p) {
		return t <= t0 ? w : w * (1 - Math.pow((t - t0) / (1 - t0), p));
	}

	/** Acier à hamon (comme la Wado) : dos à gauche, arête, hamon de largeur ham, fil. */
	static int hamonSteel(double u, double w, double s, int backA, int backB, int edgeA, int edgeB, int ridgeC, double ham, int hamLo,
			int hamHi, int edgeLine, int spineLine) {
		double e = w - u, ridge = w * 0.36;
		int body = u < ridge ? mix(backA, backB, u / ridge) : mix(edgeA, edgeB, (u - ridge) / Math.max(0.01, w - ridge));
		body = grain(body, s * 0.3, u * 0.3, 0.1, 2);
		if (Math.abs(u - ridge) < 0.06) body = ridgeC;
		int c = body;
		if (e < ham + 0.07) c = mix(body, mix(hamLo, hamHi, smooth(ham, 0, e)), smooth(ham + 0.07, ham - 0.05, e));
		if (e < 0.1) c = edgeLine;
		if (u < 0.08) c = spineLine;
		return c;
	}

	/** Lame à double tranchant : d = 0 au centre, 1 au fil. */
	static int dblSteel(double u, double w, double s, int center, int flat, int bevel, int edgeLine) {
		double d = Math.abs(u - w / 2) / (w / 2);
		int c = grain(mix(center, flat, Math.min(1, d * 1.3)), s * 0.3, u * 0.3, 0.1, 2);
		if (d > 0.7) c = mix(c, bevel, (d - 0.7) / 0.3);
		if (d > 0.92) c = edgeLine;
		return c;
	}

	static double frac(double x) { return x - Math.floor(x); }

	/** Barre droite de A à B (dans le plan de la lame), demi-largeur hw, demi-épaisseur hz. */
	Box bar(String name, double ax, double ay, double bx, double by, double hw, double hz, Paint p) {
		double dx = bx - ax, dy = by - ay, len = Math.hypot(dx, dy);
		Box b = cbox(name, (ax + bx) / 2, (ay + by) / 2, 0, hw, len / 2 + 0.08, hz);
		b.rot(0, 0, -Math.toDegrees(Math.atan2(dx, dy)));
		b.ns(p);
		b.sides(p);
		return b;
	}

	/** Suite de barres le long d'une ligne brisée, largeur et épaisseur dégressives. */
	void chain(String name, double[] pts, double w0, double w1, double z0, double z1, Paint p) {
		int n = pts.length / 2 - 1;
		for (int i = 0; i < n; i++) {
			double k = n == 1 ? 0 : i / (double) (n - 1);
			bar(name + " " + (i + 1), pts[2 * i], pts[2 * i + 1], pts[2 * i + 2], pts[2 * i + 3], (w0 + (w1 - w0) * k) / 2,
					z0 + (z1 - z0) * k, p);
		}
	}

	/** Même chose et son symétrique par rapport à l'axe de la lame. */
	void chain2(String name, double[] pts, double w0, double w1, double z0, double z1, Paint p) {
		chain(name + " droite", pts, w0, w1, z0, z1, p);
		double[] m = pts.clone();
		for (int i = 0; i < m.length; i += 2) m[i] = -m[i];
		chain(name + " gauche", m, w0, w1, z0, z1, p);
	}

	/** Cylindre à huit pans (axe y). */
	void octo(String name, double y0, double y1, double r, String key, Paint p) {
		box(name, -r, y0, -r, r, y1, r).allShared(key, p);
		box(name + " (pans)", -r, y0, -r, r, y1, r).rot(0, 45, 0).allShared(key, p);
	}

	/** Disque à huit pans dans le plan de la lame (centre cx, cy, rayon r, demi-épaisseur hz). */
	void disc(String name, double cx, double cy, double r, double hz, Paint face, Paint side) {
		box(name, cx - r, cy - r, -hz, cx + r, cy + r, hz).ns(face).sides(side);
		box(name + " (pans)", cx - r, cy - r, -hz + 0.01, cx + r, cy + r, hz - 0.01).rot(0, 0, 45).origin(cx, cy, 0).ns(face).sides(side);
	}

	/** Habaki et seppa (garde à tsuba). */
	void habaki(int[] g, Paint face) {
		group = "Habaki et tsuba";
		Paint brass = gold(g, 0.08);
		Box hab = box("Habaki", -1.78, -0.2, -0.62, 1.78, 2.7, 0.62);
		hab.ns(face == null ? brass : face);
		hab.sides(brass);
		Paint seppa = gold(g, 0.04);
		box("Seppa (lame)", -1.95, -0.35, -1.45, 1.95, -0.2, 1.45).all(seppa);
		box("Seppa (poignée)", -1.85, -1.65, -1.35, 1.85, -1.3, 1.35).all(seppa);
	}

	/** Cœur d'une garde en croix (couvre le haut de n'importe quelle poignée et la base de n'importe quelle lame). */
	void crossCore(int[] g, Paint face, double collarTop) {
		group = "Garde";
		Paint p = gold(g, 0.08);
		box("Cœur de garde", -2.0, -1.65, -1.1, 2.0, 0.55, 1.1).ns(face == null ? p : face).sides(p);
		Paint col = (u, v, w, h) -> {
			int c = p.at(u, v, w, h);
			if (Math.abs(v - h * 0.5) < 0.06) c = mix(c, g[2], 0.6);
			return c;
		};
		box("Virole de lame", -1.78, 0.5, -0.64, 1.78, collarTop, 0.64).ns(col).sides(p);
	}

	/** Contour polaire (n points). */
	static double[] polar(int n, DoubleUnaryOperator r) {
		double[] p = new double[2 * n];
		for (int i = 0; i < n; i++) {
			double a = 2 * Math.PI * (i + 0.5) / n, rr = r.applyAsDouble(a);
			p[2 * i] = rr * Math.cos(a);
			p[2 * i + 1] = rr * Math.sin(a);
		}
		return p;
	}

	interface XZC { int at(double x, double z, int base); }

	/** Dessus de tsuba : métal de la palette g, filets au bord, puis le décor intérieur. */
	static XZPaint rim(double[] poly, int[] g, XZC inner) {
		Paint flat = gold(g, 0.0);
		return (x, z) -> {
			double d = edgeDist(poly, x, z);
			int c = flat.at(x + 5, z + 5, 10, 10);
			if (d < 0.1) return mix(c, g[2], 0.6);
			if (d < 0.26) return mix(c, g[0], 0.3);
			if (d < 0.34) return mix(c, g[2], 0.5);
			return inner.at(x, z, c);
		};
	}

	void tsuba(String name, double[] poly, int[] g, XZC inner) {
		tsubaPlate(name, poly, gold(g, 0.0), rim(poly, g, inner));
	}

	// ---- poignées

	/** Tsuka (deux pavés, arrondie) de bottom à -1.45. */
	void tsuka(String nom, double bottom, Paint flat, Paint side) {
		group = "Poignée";
		box("Tsuka", -1.28, bottom, -0.85, 1.28, -1.45, 0.85).sharedFaces(nom + "_tsuka", flat, "north", "south")
				.sharedFaces(nom + "_tsuka_cote", side, "east", "west");
		box("Tsuka (arrondi)", -1.02, bottom, -1.08, 1.02, -1.45, 1.08).sharedFaces(nom + "_tsuka", flat, "north", "south")
				.sharedFaces(nom + "_tsuka_cote", side, "east", "west");
	}

	/** Bague (deux pavés, comme le fuchi). */
	void collar(String nom, String label, double y0, double y1, double hx, double hz, Paint p) {
		group = "Poignée";
		box(label, -hx, y0, -hz, hx, y1, hz).allShared(nom + "_" + label, p);
		box(label + " (arrondi)", -hx * 0.81, y0, -hz * 1.23, hx * 0.81, y1, hz * 1.23).allShared(nom + "_" + label, p);
	}

	static Paint ringed(int[] g) {
		Paint brass = gold(g, 0.08);
		return (u, v, w, h) -> {
			int c = brass.at(u, v, w, h);
			if (Math.abs(v - h / 2) < 0.06) c = mix(c, g[2], 0.6);
			return c;
		};
	}

	/** Fuchi + kashira de katana ; la poignée va de -1.45 à bottom. */
	void katanaFittings(String nom, int[] g, double bottom, Paint kashiraFace) {
		group = "Poignée";
		Paint ring = ringed(g);
		collar(nom, "Fuchi", -2.7, -1.45, 1.4, 0.98, ring);
		Paint brass = gold(g, 0.08);
		Box ka = box("Kashira", -1.36, bottom + 0.35, -0.92, 1.36, bottom + 2.25, 0.92);
		ka.ns(kashiraFace == null ? brass : kashiraFace);
		ka.sides(brass);
		box("Kashira (arrondi)", -1.1, bottom + 0.35, -1.14, 1.1, bottom + 2.25, 1.14).all(brass);
		box("Kashira (bout)", -0.95, bottom, -0.75, 0.95, bottom + 0.45, 0.75).all(brass);
	}

	/** Menuki : petit ornement de chaque côté de la tsuka. */
	void menuki(double yc, double r, Paint face, int[] g) {
		group = "Poignée";
		for (int side = 0; side < 2; side++) {
			boolean f = side == 0;
			double z = f ? 1.08 : -1.08;
			String sf = f ? " (avant)" : " (arrière)";
			box("Menuki" + sf, -r, yc - r, z, r, yc + r, z + (f ? 0.14 : -0.14)).face(f ? "south" : "north", face);
			double r2 = Math.min(0.26, r * 0.4);
			box("Menuki (cœur" + (f ? ", avant)" : ", arrière)"), -r2, yc - r2, z, r2, yc + r2, z + (f ? 0.22 : -0.22))
					.face(f ? "south" : "north", setting(g[0], mix(g[1], g[0], 0.4), g[1]));
		}
	}

	/** Bijou des deux côtés d'une pièce (face z = ±zf). */
	void jewel2(String name, double cx, double cy, double zf, double dia, int[] stone, int[] g) {
		jewel(name + " (avant)", cx, cy, zf, true, dia, stone, g);
		jewel(name + " (arrière)", cx, cy, -zf, false, dia, stone, g);
	}

	// ---- motifs de poignée

	/** Cuir enroulé en spirale. */
	static Paint leather(int base, int seam, double pitch, double tilt) {
		return (u, v, w, h) -> {
			double shade = 0.8 + 0.2 * Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)));
			double b = frac((v + u * tilt) / pitch);
			int c;
			if (b < 0.12) c = seam;
			else if (b < 0.28) c = mix(base, hex(0xFFFFFF), 0.16);
			else c = mix(base, seam, (b - 0.28) * 0.35);
			return grain(mul(c, shade), u, v, 0.14, 9);
		};
	}

	/** Fil métallique enroulé serré. */
	static Paint wire(int[] g, double pitch) {
		return (u, v, w, h) -> {
			double shade = 0.78 + 0.22 * Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)));
			double b = frac((v + u * 0.25) / pitch);
			int c = mix(g[2], g[0], Math.sin(Math.PI * b));
			return mul(c, shade);
		};
	}

	/** Peau de raie / de requin : petits nodules. */
	static Paint nodules(int base, int dot, double cell) {
		return (u, v, w, h) -> {
			double shade = 0.8 + 0.2 * Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)));
			int ix = (int) Math.floor(u / cell), iy = (int) Math.floor(v / cell);
			double cx = (ix + 0.3 + 0.4 * hash(ix, iy, 41)) * cell, cy = (iy + 0.3 + 0.4 * hash(ix, iy, 42)) * cell;
			double d = Math.hypot(u - cx, v - cy) / cell;
			int c = d < 0.32 ? mix(dot, hex(0xFFFFFF), 0.2 * (0.32 - d) / 0.32) : base;
			return grain(mul(c, shade), u, v, 0.1, 10);
		};
	}

	/** Bandes en travers (cordon à rayures) avec le relief du tressage. */
	static Paint stripes(int a, int b, double pitch, double tilt) {
		return (u, v, w, h) -> {
			double shade = 0.8 + 0.2 * Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)));
			double k = frac((v + u * tilt) / pitch);
			int c = k < 0.5 ? a : b;
			double ra = frac((v + u) / 0.3), rb = frac((v - u + 100) / 0.3);
			double ridge = ((int) Math.floor(v / 0.55)) % 2 == 0 ? Math.sin(Math.PI * ra) : Math.sin(Math.PI * rb);
			c = mix(mul(c, 0.6), c, 0.35 + 0.65 * ridge * ridge);
			return grain(mul(c, shade), u, v, 0.1, 8);
		};
	}

	// =================================================================================================== les 20 styles

	// ---- 1. Corail : katana à hamon corail en clous de girofle, tsuba lobée laquée de corail, tsuka corail à losanges blancs
	void corail() {
		katana(62, 3.6, 3.0, 2.4, (u, v, w, h, fw, s) -> hamonSteel(u, w, s, hex(0x6A707A), hex(0x868C96), hex(0xA4AAB2), hex(0xC4C9CF),
				hex(0xDDE1E6), fw * (0.22 + 0.15 * Math.pow(Math.abs(Math.sin(Math.PI * s / 1.7)), 0.6) + 0.03 * Math.sin(s * 3.1)),
				hex(0xE0705E), hex(0xFFD0C2), hex(0xFFF2EC), hex(0x4E545C)), hex(0xF2E6E2), hex(0x4E545C), hex(0xDCD6D2));
		habaki(K_GOLD, null);
		double[] poly = polar(48, a -> 3.15 * (0.86 + 0.14 * Math.cos(6 * a)));
		// branches de corail : six tiges qui partent du cœur, deux rameaux chacune
		List<double[]> branches = new ArrayList<>();
		for (int k = 0; k < 6; k++) {
			double a = k * Math.PI / 3, ca = Math.cos(a), sa = Math.sin(a);
			branches.add(new double[] {1.55 * ca, 1.55 * sa, 2.5 * ca, 2.5 * sa});
			double b1 = a + 0.5, b2 = a - 0.45;
			branches.add(new double[] {2.0 * ca, 2.0 * sa, 2.0 * ca + 0.55 * Math.cos(b1), 2.0 * sa + 0.55 * Math.sin(b1)});
			branches.add(new double[] {2.25 * ca, 2.25 * sa, 2.25 * ca + 0.45 * Math.cos(b2), 2.25 * sa + 0.45 * Math.sin(b2)});
		}
		tsuba("Tsuba lobée", poly, K_GOLD, (x, z, c) -> {
			double r = Math.hypot(x, z);
			if (r < 1.35) return c;
			if (r < 1.47) return mix(c, K_GOLD[2], 0.6);
			int lac = grain(CORAL[1], x, z, 0.2, 14);
			for (double[] br : branches) {
				double d = dist(br, x, z);
				if (d < 0.11) return mix(CORAL[0], hex(0xFFFFFF), 0.25);
				if (d < 0.17) return mix(lac, CORAL[2], 0.5);
			}
			return lac;
		});
		tsuka("corail", -26.5 + 2.15, hishigami(hex(0xC8483C), hex(0xF07A6A), hex(0xF4EEE4), hex(0xFFFFFF), 1.15),
				itoOnly(hex(0xC8483C), hex(0xF07A6A)));
		katanaFittings("corail", K_GOLD, -26.5, null);
		menuki(-14.2, 0.42, gem(CORAL[0], CORAL[1], CORAL[2]), K_GOLD);
	}

	// ---- 2. Tempête : lame droite à double tranchant, gouttière bleue parcourue d'un éclair ; garde en croix d'acier ; cuir bleu
	void tempete() {
		final double L = 56;
		DoubleUnaryOperator wf = t -> point(t, 0.84, 3.4 - 0.7 * t, 1.0);
		dbl(L, 56, wf, t -> 0, (u, v, w, h, fw, s) -> {
			int c = dblSteel(u, w, s, hex(0x9AA4B0), hex(0xBAC2CC), hex(0xDCE2EA), hex(0xF6FAFE));
			double d = Math.abs(u - w / 2);
			double fuller = fw * 0.2 * smooth(L * 0.82, L * 0.6, s);
			if (d < fuller) {
				c = mix(hex(0x1E3A6A), hex(0x2E5494), d / fuller);
				double zig = w / 2 + fuller * 0.55 * (1 - 4 * Math.abs(frac(s / 2.2) - 0.5));
				if (Math.abs(u - zig) < 0.07) c = hex(0xCFEEFF);
				else if (Math.abs(u - zig) < 0.15) c = mix(c, hex(0x7FC8FF), 0.6);
			}
			return c;
		}, hex(0xE8EEF4), hex(0xD8DEE6), 0.3);
		crossCore(SILVER, null, 1.7);
		Paint st = gold(SILVER, 0.07);
		chain2("Quillon", new double[] {1.9, -0.55, 5.0, -0.55, 7.6, -0.25, 9.0, 0.35}, 1.1, 0.8, 0.62, 0.5, st);
		for (int s = -1; s <= 1; s += 2) {
			disc("Bout de quillon " + (s < 0 ? "gauche" : "droit"), s * 9.5, 0.55, 0.85, 0.62, (u, v, w, h) -> {
				int c = st.at(u, v, w, h);
				double d = Math.hypot(u - w / 2, v - h / 2);
				if (Math.abs(d - w * 0.3) < 0.06) c = mix(c, SILVER[2], 0.7);
				return c;
			}, st);
		}
		jewel2("Saphir de garde", 0, -0.5, 1.1, 1.5, SAPHIR, SILVER);
		group = "Poignée";
		Paint lea = leather(hex(0x2D4F8C), hex(0x14264A), 0.9, 0.55);
		box("Fusée de cuir", -1.1, -16.6, -0.82, 1.1, -1.45, 0.82).allShared("tempete_cuir", lea).no("up", "down");
		box("Fusée de cuir (arrondi)", -0.88, -16.6, -1.02, 0.88, -1.45, 1.02).allShared("tempete_cuir", lea).no("up", "down");
		collar("tempete", "Bague haute", -2.5, -1.45, 1.3, 0.95, ringed(SILVER));
		collar("tempete", "Bague basse", -17.2, -16.3, 1.3, 0.95, ringed(SILVER));
		disc("Pommeau en roue", 0, -18.75, 1.55, 0.78, (u, v, w, h) -> {
			int c = st.at(u, v, w, h);
			double d = Math.hypot(u - w / 2, v - h / 2);
			if (Math.abs(d - w * 0.36) < 0.07) c = mix(c, SILVER[2], 0.7);
			return c;
		}, st);
		jewel2("Saphir du pommeau", 0, -18.75, 0.78, 1.0, SAPHIR, SILVER);
	}

	// ---- 3. Kraken : lame ondulée vert abyssal ; garde en tentacules enroulés ; poignée à ventouses
	void kraken() {
		final double L = 58;
		dbl(L, 80, t -> point(t, 0.86, 2.9 - 0.5 * t, 1.0), t -> 0.75 * Math.sin(2 * Math.PI * t * L / 10) * Math.min(1, t * 6),
				(u, v, w, h, fw, s) -> {
					int c = dblSteel(u, w, s, hex(0x1E4A50), hex(0x2C6A70), hex(0x7FC6C0), hex(0xD8FFF8));
					double d = Math.abs(u - w / 2);
					if (d < 0.06) c = hex(0x5FB8B0);
					double wave = Math.sin(s * 1.3 + u * 2.2) * Math.sin(s * 0.41);
					if (wave > 0.82 && d < w * 0.3) c = mix(c, hex(0x5FB8B0), 0.5);
					return c;
				}, hex(0xC8F4EE), hex(0xA8E4DC), 0.28);
		crossCore(TEAL, null, 1.6);
		Paint ten = (u, v, w, h) -> {
			int c = gold(TEAL, 0.06).at(u, v, w, h);
			// ventouses sur le dessous
			double k = frac(v / 0.6);
			if (u > w * 0.55 && Math.hypot(u - w * 0.78, (k - 0.5) * 0.6) < Math.min(0.16, w * 0.2)) c = mix(c, hex(0xE0C8B8), 0.75);
			return c;
		};
		chain2("Tentacule", new double[] {1.9, -0.3, 3.6, -0.15, 5.2, -0.6, 6.4, -1.6, 6.8, -2.9, 6.3, -3.9, 5.4, -4.25, 4.75, -3.75, 4.85, -3.05},
				1.0, 0.36, 0.55, 0.25, ten);
		chain2("Petit tentacule", new double[] {1.9, 0.3, 3.2, 1.1, 3.9, 2.3, 3.6, 3.2, 3.0, 3.35}, 0.7, 0.3, 0.45, 0.22, ten);
		jewel2("Œil du kraken", 0, -0.55, 1.1, 1.4, AIGUE, TEAL);
		group = "Poignée";
		Paint grip = (u, v, w, h) -> {
			double shade = 0.8 + 0.2 * Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)));
			double b = frac((v + u * 0.7) / 1.6);
			int c = b < 0.5 ? hex(0x24605C) : hex(0x1A4744);
			double k = frac(v / 0.8);
			if (Math.hypot(u - w / 2, (k - 0.5) * 0.8) < 0.22) c = mix(hex(0xD8C4B4), c, Math.hypot(u - w / 2, (k - 0.5) * 0.8) / 0.22 * 0.6);
			return grain(mul(c, shade), u, v, 0.12, 9);
		};
		octo("Poignée à ventouses", -22.2, -1.45, 1.1, "kraken_poignee", grip);
		collar("kraken", "Bague haute", -2.5, -1.45, 1.35, 1.0, ringed(TEAL));
		octo("Pommeau", -24.3, -22.0, 1.3, "kraken_pommeau", (u, v, w, h) -> {
			int c = gold(TEAL, 0.06).at(u, v, w, h);
			return mix(c, TEAL[2], smooth(0.5, 1.0, v / h) * 0.5);
		});
		octo("Pommeau (bout)", -25.0, -24.2, 0.8, "kraken_pommeau_bout", gold(TEAL, 0.05));
	}

	// ---- 4. Sakura : katana fin à hamon rose et fleurs de cerisier ; tsuba en fleur ; tsuka rose à losanges noirs
	static int blossom(double x, double y, double r, int base) {
		double d = Math.hypot(x, y) / r;
		if (d > 1) return 0;
		double a = Math.atan2(y, x);
		double pr = 0.55 + 0.45 * Math.pow(Math.abs(Math.cos(2.5 * a)), 0.6);
		if (d > pr) return 0;
		if (d < 0.22) return hex(0xF6D24A);
		return mix(hex(0xFBD0DC), hex(0xE77E9C), d / pr);
	}

	void sakura() {
		katana(64, 2.6, 2.6, 2.1, (u, v, w, h, fw, s) -> {
			int c = hamonSteel(u, w, s, hex(0x707680), hex(0x8C929C), hex(0xAAB0B8), hex(0xCAD0D6), hex(0xE2E6EA),
					fw * (0.24 + 0.05 * Math.sin(s * 0.7)), hex(0xF0C8D4), hex(0xFFF2F6), hex(0xFFF8FA), hex(0x50565E));
			double cell = 6.5;
			int idx = (int) Math.floor(s / cell);
			if (idx > 0 && hash(idx, 0, 51) > 0.25) {
				double cs = (idx + 0.5) * cell, cu = w * (0.18 + 0.2 * hash(idx, 1, 51));
				int b = blossom(u - cu, s - cs, 0.55, c);
				if (b != 0) c = b;
			}
			return c;
		}, hex(0xF6EEF0), hex(0x50565E), hex(0xE0D8DA));
		habaki(W_GOLD, null);
		double[] poly = polar(60, a -> {
			double k = Math.abs(Math.cos(2.5 * a));
			return 3.25 * (0.6 + 0.4 * Math.pow(k, 0.7)) - (k > 0.985 ? 0.3 : 0);
		});
		tsuba("Tsuba fleur", poly, W_GOLD, (x, z, c) -> {
			double r = Math.hypot(x, z), a = Math.atan2(z, x);
			if (r < 1.1) {
				double k = frac(a / (2 * Math.PI) * 10);
				return Math.abs(k - 0.5) < 0.18 && r > 0.6 ? hex(0xF6D24A) : c;
			}
			if (r < 1.2) return mix(c, W_GOLD[2], 0.6);
			int p = grain(mix(hex(0xF4B6C8), hex(0xE07898), (r - 1.2) / 2.0), x, z, 0.12, 14);
			double k = frac(a / (2 * Math.PI) * 5 + 0.5);
			if (Math.abs(k - 0.5) < 0.012 * (3.2 / r) * 3) p = mix(p, hex(0xB04A6A), 0.5);   // nervure de pétale
			return p;
		});
		tsuka("sakura", -27.75 + 2.15, hishigami(hex(0xE6A3B8), hex(0xFFD6E2), hex(0x1A1418), hex(0x3A3036), 1.15),
				itoOnly(hex(0xE6A3B8), hex(0xFFD6E2)));
		katanaFittings("sakura", W_GOLD, -27.75, null);
		menuki(-14.78, 0.48, (u, v, w, h) -> {
			int b = blossom(u - w / 2, v - h / 2, w / 2, 0);
			return b == 0 ? CLEAR : b;
		}, W_GOLD);
	}

	// ---- 5. Lune : shamshir très courbé, argent gravé de croissants d'or ; garde en croissant ; fil d'argent, pommeau saphir
	void lune() {
		final double L = 58;
		blade(L, 60, t -> -1.4 - 11.8 * Math.pow(t, 2.2), t -> t < 0.72 ? 2.8 + 0.6 * t / 0.72 : point(t, 0.72, 3.4, 1.6),
				(u, v, w, h, fw, s) -> {
					int c = hamonSteel(u, w, s, hex(0x9098A4), hex(0xB4BAC4), hex(0xC8CED6), hex(0xE2E6EC), hex(0xF4F6F8),
							fw * 0.16, hex(0xE6EAF0), hex(0xFFFFFF), hex(0xFFFFFF), hex(0x5A606A));
					double cell = 11;
					int idx = (int) Math.floor((s - 3) / cell);
					if (idx >= 0 && idx < 4) {
						double cs = 3 + (idx + 0.5) * cell, cu = w * 0.42;
						double d1 = Math.hypot(u - cu, s - cs), d2 = Math.hypot(u - cu - 0.22, s - cs);
						if (d1 < 0.62 && d2 > 0.52) c = mix(Y_GOLD[0], Y_GOLD[1], d1 / 0.62);
					}
					return c;
				}, hex(0xF4F6F8), hex(0x5A606A), hex(0xE0E4E8), 0.27);
		crossCore(SILVER, null, 1.6);
		Paint st = gold(SILVER, 0.06);
		for (int s = -1; s <= 1; s += 2) {
			List<Double> pts = new ArrayList<>();
			for (int i = 0; i <= 8; i++) {
				double a = Math.toRadians(-62 + i * (97.0 / 8));
				pts.add(s * 4.4 * Math.cos(a));
				pts.add(3.0 + 4.4 * Math.sin(a));
			}
			double[] p = new double[pts.size()];
			for (int i = 0; i < p.length; i++) p[i] = pts.get(i);
			chain("Croissant " + (s < 0 ? "gauche" : "droit"), p, 1.2, 0.3, 0.6, 0.3, st);
			bar("Croissant (attache " + (s < 0 ? "gauche)" : "droite)"), s * 1.9, -0.6, s * 2.3, -0.75, 0.6, 0.6, st);
		}
		jewel2("Perle de lune", 0, -0.55, 1.1, 1.6, PERLE, SILVER);
		group = "Poignée";
		octo("Fusée en fil d'argent", -22.6, -1.45, 1.05, "lune_fil", wire(SILVER, 0.22));
		collar("lune", "Bague haute", -2.6, -1.45, 1.35, 1.0, ringed(SILVER));
		collar("lune", "Bague basse", -23.4, -22.4, 1.3, 0.95, ringed(SILVER));
		octo("Pommeau saphir", -25.0, -23.3, 1.15, "lune_pommeau", (u, v, w, h) -> {
			double t = v / h, x = u / w;
			int c = mix(SAPHIR[1], SAPHIR[0], Math.max(0, 0.7 - Math.hypot(x - 0.35, t - 0.3) * 1.4));
			return mix(c, SAPHIR[2], smooth(0.55, 1.0, t) * 0.8);
		});
		group = "Poignée";
		for (int s = -1; s <= 1; s += 2)
			bar("Croissant du pommeau " + (s < 0 ? "gauche" : "droit"), s * 0.9, -25.0, s * 1.6, -26.0, 0.32, 0.3, st);
	}

	// ---- 6. Braise : katana noir au hamon de lave ; tsuba en flammes ; tsuka noire à losanges orange
	void braise() {
		katana(62, 3.0, 3.4, 3.0, (u, v, w, h, fw, s) -> {
			double e = w - u, ridge = w * 0.36;
			double ham = fw * (0.26 + 0.12 * Math.sin(2 * Math.PI * s / 3.4) + 0.06 * Math.sin(2 * Math.PI * s / 1.1 + 1));
			int body = grain(u < ridge ? hex(0x15131A) : hex(0x221E24), s * 0.3, u * 0.3, 0.18, 2);
			if (Math.abs(u - ridge) < 0.06) body = hex(0x3E3236);
			int c = body;
			if (e < ham + 0.12) {
				double k = smooth(ham + 0.12, 0, e);
				int lava = k < 0.5 ? mix(hex(0x8A1A08), hex(0xFF6A14), k * 2) : mix(hex(0xFF6A14), hex(0xFFE070), (k - 0.5) * 2);
				lava = mul(lava, 0.85 + 0.3 * noise(s * 1.7, u * 3, 61));
				c = mix(body, lava, smooth(ham + 0.12, ham - 0.06, e));
			}
			if (e < 0.08) c = hex(0xFFF2B0);
			if (u < 0.08) c = hex(0x0C0A0E);
			return c;
		}, hex(0xFFC060), hex(0x0C0A0E), hex(0xFF9A40));
		habaki(IRON, (u, v, w, h) -> {
			int c = gold(IRON, 0.08).at(u, v, w, h);
			if (frac(v / 0.5) < 0.18) c = mix(c, hex(0xFF7A20), 0.6);
			return c;
		});
		double[] poly = polar(70, a -> 2.45 + 1.05 * Math.pow(frac(a * 7 / (2 * Math.PI) + 0.1), 1.7));
		tsuba("Tsuba en flammes", poly, IRON, (x, z, c) -> {
			double d = edgeDist(poly, x, z), r = Math.hypot(x, z);
			if (r < 1.3) return c;
			int fire = mix(hex(0xFF5A10), hex(0xFFD050), smooth(0.9, 0.35, d));
			int iron = grain(hex(0x241E1E), x, z, 0.25, 16);
			if (d < 0.8) return mix(iron, fire, smooth(0.8, 0.35, d));
			double crack = noise(x * 2.2, z * 2.2, 62);
			if (Math.abs(crack - 0.5) < 0.035) return hex(0xFF7A20);
			return iron;
		});
		tsuka("braise", -27.75 + 2.15, hishigami(hex(0x151214), hex(0x3A3236), hex(0xD8551A), hex(0xFFA040), 1.15),
				itoOnly(hex(0x151214), hex(0x3A3236)));
		katanaFittings("braise", IRON, -27.75, (u, v, w, h) -> {
			int c = gold(IRON, 0.08).at(u, v, w, h);
			if (Math.abs(v - h * 0.55) < 0.08) c = hex(0xFF7A20);
			return c;
		});
	}

	// ---- 7. Givre : chokuto droit de glace à facettes ; tsuba en flocon ; tsuka blanche, pommeau de cristal
	void givre() {
		final double L = 60;
		blade(L, 52, t -> -1.5, t -> t < 0.9 ? 3.0 : 3.0 * (1 - (t - 0.9) / 0.1), (u, v, w, h, fw, s) -> {
			// cellules de cristal : distance au point le plus proche et au second
			double best = 9, second = 9;
			int gx = (int) Math.floor(u / 1.1), gy = (int) Math.floor(s / 1.6);
			for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
				double px = (gx + a + hash(gx + a, gy + b, 71)) * 1.1, py = (gy + b + hash(gx + a, gy + b, 72)) * 1.6;
				double d = Math.hypot(u - px, s - py);
				if (d < best) { second = best; best = d; } else if (d < second) second = d;
			}
			int c = mix(hex(0xA8D4EE), hex(0xE6F6FF), hash((int) Math.floor(u / 1.1 + best * 3), gy, 73) * 0.6 + u / w * 0.4);
			if (second - best < 0.08) c = mix(c, hex(0xFFFFFF), 0.7);
			double e = w - u;
			if (e < 0.3) c = mix(c, hex(0xFFFFFF), 1 - e / 0.3);
			if (u < 0.08) c = hex(0x6A9CC0);
			return c;
		}, hex(0xF4FCFF), hex(0x6A9CC0), hex(0xE6F6FF), 0.28);
		habaki(ICE, null);
		double[] poly = polar(72, a -> 3.4 * (0.55 + 0.45 * Math.pow(Math.abs(Math.cos(3 * a)), 4)));
		tsuba("Tsuba flocon", poly, ICE, (x, z, c) -> {
			double r = Math.hypot(x, z), a = Math.atan2(z, x);
			double sect = Math.round(a / (Math.PI / 3)) * (Math.PI / 3);
			double ax = r * Math.cos(a - sect), ay = Math.abs(r * Math.sin(a - sect));   // repère de la branche
			if (ay < 0.09 && ax > 0.4) return hex(0xFFFFFF);
			for (double k : new double[] {1.4, 2.1}) {
				// ramilles en V
				double dx = ax - k, dd = Math.abs(ay - dx * 0.8);
				if (dx > 0 && dx < 0.6 && dd < 0.08) return hex(0xFFFFFF);
			}
			return mix(c, hex(0x7FB8E0), 0.35 * smooth(0.8, 3.0, r));
		});
		tsuka("givre", -26 + 2.15, itoOnly(hex(0xDDEBF5), hex(0xFFFFFF)), itoOnly(hex(0xC8DCEA), hex(0xF0F8FF)));
		group = "Poignée";
		collar("givre", "Fuchi", -2.7, -1.45, 1.4, 0.98, ringed(ICE));
		collar("givre", "Bague basse", -24.4, -23.6, 1.36, 0.96, ringed(ICE));
		Paint cryst = (u, v, w, h) -> {
			double x = u / w, t = v / h;
			int c = mix(hex(0xCDEBFF), hex(0x6AB0E0), t);
			if (Math.abs(x - 0.5) < 0.06) c = mix(c, hex(0xFFFFFF), 0.7);
			if (x < 0.2) c = mix(c, hex(0xFFFFFF), 0.4);
			return c;
		};
		octo("Pommeau de cristal", -25.6, -24.3, 1.25, "givre_cristal", cryst);
		octo("Pommeau de cristal 2", -26.6, -25.5, 0.85, "givre_cristal2", cryst);
		octo("Pommeau de cristal 3", -27.6, -26.5, 0.5, "givre_cristal3", cryst);
		octo("Pommeau de cristal (pointe)", -28.4, -27.5, 0.22, "givre_cristal4", cryst);
	}

	// ---- 8. Jade : dao large qui s'évase, jade veiné, dos de bronze ; garde-disque ; cordon vert, pommeau en anneau, gland rouge
	void jade() {
		final double L = 54;
		blade(L, 52, t -> -1.6 - 1.0 * t * t, t -> t < 0.8 ? 3.2 + 2.0 * t / 0.8 : 5.2 * Math.sqrt(Math.max(0, 1 - Math.pow((t - 0.8) / 0.2, 2))),
				(u, v, w, h, fw, s) -> {
					double vein = noise(u * 1.4 + s * 0.2, s * 0.7, 81);
					int c = mix(hex(0x2E8A5A), hex(0x7AD2A0), noise(u * 0.8, s * 0.35, 82));
					if (Math.abs(vein - 0.5) < 0.03) c = mix(c, hex(0x0E4A2A), 0.6);
					double spineW = Math.min(0.55, w * 0.18);
					if (u < spineW) c = gold(BRONZE, 0).at(u, s % 4, spineW, 4);
					else if (u < spineW + 0.07) c = BRONZE[2];
					double e = w - u;
					if (e < fw * 0.18) c = mix(c, hex(0xDAF8E4), 1 - e / (fw * 0.18));
					if (e < 0.07) c = hex(0xF4FFF8);
					return c;
				}, hex(0xE6FFF0), BRONZE[2], hex(0xC8F0D6), 0.3);
		habaki(BRONZE, null);
		double[] poly = circle(3.0, 40);
		tsuba("Garde-disque", poly, BRONZE, (x, z, c) -> {
			double r = Math.hypot(x, z), m = Math.max(Math.abs(x), Math.abs(z));
			if (r > 1.45 && r < 2.55) {
				int j = grain(mix(JADE[1], JADE[0], 0.3 + 0.4 * noise(x * 1.2, z * 1.2, 83)), x, z, 0.12, 17);
				if (Math.abs(r - 2.0) < 0.05) j = mix(j, JADE[2], 0.6);
				double a = Math.atan2(z, x), k = frac(a / (Math.PI / 2) + 0.5);
				if (Math.abs(k - 0.5) < 0.05 && Math.abs(r - 2.0) < 0.3) j = gold(BRONZE, 0).at(x + 5, z + 5, 10, 10);
				return j;
			}
			if (Math.abs(r - 1.45) < 0.08 || Math.abs(r - 2.55) < 0.08) return mix(c, BRONZE[2], 0.6);
			if (m < 0.95 && m > 0.75) return mix(c, BRONZE[2], 0.7);   // carré de la pièce de monnaie
			return c;
		});
		group = "Poignée";
		octo("Fusée en cordon vert", -22.0, -1.45, 1.05, "jade_cordon", stripes(hex(0x2E7A4A), hex(0x1E5A36), 0.7, 0.9));
		collar("jade", "Bague haute", -2.6, -1.45, 1.35, 1.0, ringed(BRONZE));
		collar("jade", "Bague basse", -22.8, -21.8, 1.3, 0.95, ringed(BRONZE));
		Paint br = gold(BRONZE, 0.05);
		double[] ring = new double[2 * 13];
		for (int i = 0; i <= 12; i++) {
			double a = -Math.PI / 2 + 2 * Math.PI * i / 12;
			ring[2 * i] = 1.45 * Math.cos(a);
			ring[2 * i + 1] = -24.25 + 1.45 * Math.sin(a);
		}
		chain("Anneau du pommeau", ring, 0.55, 0.55, 0.5, 0.5, br);
		Paint tassel = (u, v, w, h) -> {
			int c = mix(hex(0xC8202A), hex(0x7A0E16), frac(u / 0.18) < 0.5 ? 0.0 : 0.35);
			return mul(c, 1 - 0.3 * v / h);
		};
		box("Nœud du gland", -0.45, -26.5, -0.45, 0.45, -25.6, 0.45).allShared("jade_noeud", gold(RED, 0.05));
		box("Gland rouge", -0.7, -29.8, -0.5, 0.7, -26.4, 0.5).allShared("jade_gland", tassel);
		box("Gland rouge (pans)", -0.7, -29.8, -0.5, 0.7, -26.4, 0.5).rot(0, 60, 0).allShared("jade_gland", tassel);
	}

	// ---- 9. Obsidienne : lame de verre noir-violet à facettes et tranchant dentelé ; garde en éclats ; poignée taillée, pointe
	void obsidienne() {
		final double L = 56;
		blade(L, 60, t -> -1.5, t -> point(t, 0.88, 3.0 + 0.5 * frac(t * L / 2.4), 1.0), (u, v, w, h, fw, s) -> {
			int cell = (int) Math.floor(u * 0.9 + s * 0.45) * 7 + (int) Math.floor(s * 0.55 - u * 0.6);
			double sh = hash(cell, 3, 91);
			int c = mix(hex(0x140E1E), hex(0x3A2A56), sh * sh);
			double streak = Math.abs(frac(u * 0.9 + s * 0.45) - 0.02);
			if (streak < 0.05) c = mix(c, hex(0x8A62C8), 0.55);
			double e = w - u;
			if (e < 0.45) c = mix(c, hex(0x9A6AD8), (0.45 - e) / 0.45 * 0.8);
			if (e < 0.08) c = hex(0xD6B8F8);
			if (u < 0.08) c = hex(0x0A0610);
			return c;
		}, hex(0xC9A8F0), hex(0x0A0610), hex(0xB090E0), 0.3);
		crossCore(OBS, null, 1.5);
		Paint shard = (u, v, w, h) -> {
			int c = mix(OBS[1], OBS[0], Math.max(0, 1 - Math.abs(u / w - 0.35) * 2.5) * 0.7);
			if (u / w > 0.7) c = mix(c, OBS[2], 0.6);
			return c;
		};
		double[][] spikes = {{12, 4.6, 0.95}, {-14, 3.7, 0.8}, {38, 3.2, 0.7}, {62, 2.2, 0.55}};
		for (double[] sp : spikes)
			for (int s = -1; s <= 1; s += 2) {
				double a = Math.toRadians(sp[0]), l = sp[1];
				double ax = s * 1.7, ay = -0.5, mx = ax + s * Math.cos(a) * l * 0.6, my = ay + Math.sin(a) * l * 0.6;
				double bx = ax + s * Math.cos(a) * l, by = ay + Math.sin(a) * l;
				String nm = "Éclat " + (int) sp[0] + (s < 0 ? " gauche" : " droit");
				bar(nm, ax, ay, mx, my, sp[2] / 2, 0.55, shard);
				bar(nm + " (pointe)", mx, my, bx, by, sp[2] / 4, 0.35, shard);
			}
		jewel2("Améthyste", 0, -0.55, 1.1, 1.5, AMETHYSTE, OBS);
		group = "Poignée";
		Paint facet = (u, v, w, h) -> {
			int c = mix(hex(0x1E1430), hex(0x3A2A56), Math.abs(u / w - 0.5) < 0.25 ? 0.7 : 0.2);
			if (frac(v / 2.4) < 0.06) c = hex(0x9A6AD8);
			return grain(c, u, v, 0.1, 11);
		};
		octo("Poignée taillée", -23.5, -1.45, 1.1, "obs_poignee", facet);
		collar("obsidienne", "Bague haute", -2.6, -1.45, 1.35, 1.0, ringed(OBS));
		octo("Pommeau éclat", -24.6, -23.4, 1.25, "obs_p1", shard);
		octo("Pommeau éclat 2", -25.6, -24.5, 0.85, "obs_p2", shard);
		octo("Pommeau éclat 3", -26.6, -25.5, 0.45, "obs_p3", shard);
		octo("Pommeau éclat (pointe)", -27.4, -26.5, 0.18, "obs_p4", shard);
	}

	// ---- 10. Os : lame d'ivoire brute à encoches ; garde en os avec un crâne ; poignée en vertèbres
	void os() {
		final double L = 52;
		blade(L, 52, t -> -1.4 - 1.5 * Math.pow(t, 1.5), t -> {
			double s = t * L, w = 3.4 - 0.6 * t;
			double k = s % 9;
			if (s > 5 && k > 6.4 && k < 7.8) w -= 0.75 * Math.sin(Math.PI * (k - 6.4) / 1.4);
			return point(t, 0.86, w, 1.3);
		}, (u, v, w, h, fw, s) -> {
			int c = mix(hex(0xE6DABC), hex(0xF6EEDA), noise(u * 1.5, s * 0.4, 101));
			if (hash((int) Math.floor(u * 7), (int) Math.floor(s * 7), 102) > 0.93) c = mix(c, hex(0xA89670), 0.6);
			double crack = noise(u * 0.9 + 3, s * 0.25, 103);
			if (Math.abs(crack - 0.5) < 0.015) c = hex(0x8C7C58);
			double e = w - u;
			if (e < 0.25) c = mix(c, hex(0xFFFBF0), 1 - e / 0.25);
			if (u < 0.1) c = hex(0xA89670);
			return grain(c, u, s, 0.08, 5);
		}, hex(0xFBF6E8), hex(0xA89670), hex(0xEFE6D0), 0.32);
		crossCore(BONE, null, 1.4);
		Paint bone = (u, v, w, h) -> grain(mix(BONE[1], BONE[0], 0.4 + 0.4 * Math.sin(Math.PI * u / w)), u, v, 0.12, 12);
		for (int s = -1; s <= 1; s += 2) {
			String c = s < 0 ? " gauche" : " droit";
			bar("Os" + c, s * 1.9, -0.4, s * 5.4, -0.4, 0.42, 0.42, bone);
			disc("Bout d'os" + c + " (haut)", s * 5.7, 0.05, 0.62, 0.48, bone, bone);
			disc("Bout d'os" + c + " (bas)", s * 5.7, -0.85, 0.62, 0.48, bone, bone);
		}
		// crâne sur les deux faces du cœur
		Paint skull = (u, v, w, h) -> {
			double x = (u - w / 2) / (w / 2), y = v / h;
			if (y < 0.62 && Math.hypot(x, (y - 0.38) * 1.3) > 0.95) return CLEAR;
			if (y >= 0.62 && Math.abs(x) > 0.55) return CLEAR;
			int c = mix(BONE[0], BONE[1], y * 0.6);
			if (Math.hypot(Math.abs(x) - 0.38, y - 0.42) < 0.19) return hex(0x1A140C);       // orbites
			if (Math.abs(x) < 0.09 && y > 0.58 && y < 0.7) return hex(0x2A2014);           // nez
			if (y > 0.78 && frac(x * 3.5) < 0.18) return hex(0x5A4C30);                    // dents
			return c;
		};
		group = "Garde";
		box("Crâne (avant)", -1.5, -1.5, 1.1, 1.5, 1.2, 1.32).face("south", skull);
		box("Crâne (arrière)", -1.5, -1.5, -1.32, 1.5, 1.2, -1.1).face("north", skull);
		group = "Poignée";
		Paint core = (u, v, w, h) -> grain(BONE[1], u, v, 0.12, 13);
		octo("Moelle", -24.0, -1.45, 0.85, "os_moelle", core);
		for (int i = 0; i < 13; i++) {
			double y1 = -2.0 - i * 1.7;
			octo("Vertèbre " + (i + 1), y1 - 0.8, y1, 1.2, "os_vertebre", (u, v, w, h) -> {
				int c = mix(BONE[0], BONE[1], Math.abs(v / h - 0.4) * 1.4);
				return grain(c, u, v, 0.12, 14);
			});
		}
		octo("Rotule", -25.4, -23.9, 1.3, "os_rotule", bone);
	}

	// ---- 11. Marine : sabre d'abordage poli, ancre d'or et bande bleuie ; garde en barre de navire ; cuir blanc et or
	void marine() {
		final double L = 50;
		blade(L, 52, t -> -1.6 - 4.2 * t * t, t -> t < 0.78 ? 3.0 + 0.9 * t / 0.78 : 3.9 * Math.sqrt(Math.max(0, 1 - Math.pow((t - 0.78) / 0.22, 2))),
				(u, v, w, h, fw, s) -> {
					int c = hamonSteel(u, w, s, hex(0x8C949E), hex(0xAEB4BE), hex(0xC4CAD2), hex(0xE2E6EC), hex(0xF0F2F4),
							fw * 0.14, hex(0xE6EAF0), hex(0xFFFFFF), hex(0xFFFFFF), hex(0x4A505A));
					double band = w * 0.28;
					if (s < 22 && u > 0.1 && u < band) {
						c = grain(mix(hex(0x1E3470), hex(0x2E4C94), u / band), s, u, 0.1, 6);
						if (Math.abs(u - band * 0.5 - 0.15 * Math.sin(s * 2.2)) < 0.05) c = Y_GOLD[0];
					}
					// ancre d'or près de la garde
					double ax = u - w * 0.6, ay = s - 6.5;
					boolean anchor = (Math.abs(ax) < 0.08 && ay > -1.6 && ay < 1.4) || (Math.abs(ay - 0.9) < 0.07 && Math.abs(ax) < 0.5)
							|| (Math.abs(Math.hypot(ax, ay - 1.62) - 0.22) < 0.06)
							|| (ay < -0.9 && Math.abs(Math.hypot(ax, ay + 0.9) - 0.7) < 0.07 && ay > -1.65);
					if (anchor) c = Y_GOLD[0];
					return c;
				}, hex(0xF4F6F8), hex(0x4A505A), hex(0xE6EAEE), 0.3);
		habaki(Y_GOLD, null);
		double[] poly = circle(2.9, 40);
		tsuba("Barre de navire", poly, Y_GOLD, (x, z, c) -> {
			double r = Math.hypot(x, z), a = Math.atan2(z, x);
			if (r < 1.0) return c;
			if (r > 2.3) return mix(c, Y_GOLD[2], 0.2);
			if (r > 2.2 || r < 1.1) return mix(c, Y_GOLD[2], 0.6);
			double k = frac(a / (Math.PI / 4) + 0.5);
			if (Math.abs(k - 0.5) * r * Math.PI / 4 < 0.16) return gold(Y_GOLD, 0).at(r, 1, 3, 2);
			return grain(NAVY[1], x, z, 0.15, 18);
		});
		group = "Habaki et tsuba";
		Paint spoke = gold(Y_GOLD, 0.05);
		for (int i = 0; i < 8; i++) {
			double a = i * Math.PI / 4 + Math.PI / 8;
			double cx = 3.35 * Math.cos(a), cz = 3.35 * Math.sin(a);
			cbox("Poignée de barre " + (i + 1), cx, -0.82, cz, 0.55, 0.2, 0.2).rot(0, Math.toDegrees(Math.atan2(-cz, cx)), 0).all(spoke);
			double kx = 4.0 * Math.cos(a), kz = 4.0 * Math.sin(a);
			cbox("Poignée de barre " + (i + 1) + " (bout)", kx, -0.82, kz, 0.24, 0.3, 0.3).rot(0, Math.toDegrees(Math.atan2(-kz, kx)), 0).all(spoke);
		}
		group = "Poignée";
		Paint lea = leather(hex(0xEEEAE0), hex(0xB8B2A4), 0.8, 0.5);
		box("Fusée de cuir blanc", -1.15, -17.2, -0.85, 1.15, -1.45, 0.85).allShared("marine_cuir", lea).no("up", "down");
		box("Fusée de cuir blanc (arrondi)", -0.92, -17.2, -1.06, 0.92, -1.45, 1.06).allShared("marine_cuir", lea).no("up", "down");
		Paint ring = ringed(Y_GOLD);
		collar("marine", "Bague haute", -2.6, -1.45, 1.38, 1.0, ring);
		collar("marine", "Bague 1", -7.4, -6.8, 1.3, 0.95, ring);
		collar("marine", "Bague 2", -12.2, -11.6, 1.3, 0.95, ring);
		collar("marine", "Calotte", -18.2, -17.0, 1.4, 1.02, ring);
		octo("Pommeau doré", -19.3, -18.1, 0.95, "marine_pommeau", gold(Y_GOLD, 0.05));
	}

	// ---- 12. Pirate : sabre rouillé ébréché ; garde en S de fer ; cuir brun cerclé de corde
	void pirate() {
		final double L = 48;
		blade(L, 56, t -> -1.6 - 3.4 * Math.pow(t, 1.8), t -> {
			double s = t * L, w = 3.1 + 0.5 * t;
			int k = (int) Math.floor(s / 2.2);
			double f = frac(s / 2.2);
			if (s > 4 && hash(k, 0, 111) > 0.68 && f > 0.3 && f < 0.6) w -= 0.38;
			return point(t, 0.85, w, 1.2);
		}, (u, v, w, h, fw, s) -> {
			int c = grain(mix(hex(0x7E848C), hex(0xA6ACB4), u / w), s * 0.3, u * 0.3, 0.14, 2);
			double rust = noise(u * 1.1, s * 0.35, 112) + 0.25 * noise(u * 4, s * 1.4, 113);
			if (rust > 0.78) c = mix(c, hex(0x8A4A22), Math.min(1, (rust - 0.78) * 5));
			if (rust > 0.98) c = hex(0x5A2C12);
			if (hash((int) Math.floor(u * 6), (int) Math.floor(s * 6), 114) > 0.96) c = mul(c, 0.6);
			double e = w - u;
			if (e < 0.2) c = mix(c, hex(0xC8CCD0), 1 - e / 0.2);
			if (u < 0.08) c = hex(0x3A3E44);
			return c;
		}, hex(0xC0C4C8), hex(0x3A3E44), hex(0xB0B4B8), 0.3);
		crossCore(IRON, null, 1.5);
		Paint rusty = (u, v, w, h) -> {
			int c = gold(IRON, 0.06).at(u, v, w, h);
			if (noise(u * 3, v * 3, 115) > 0.66) c = mix(c, hex(0x7A3E1C), 0.6);
			return c;
		};
		chain("Quillon en S (haut)", new double[] {1.9, -0.3, 4.0, -0.2, 5.6, 0.6, 6.2, 2.0, 5.8, 3.0}, 0.95, 0.6, 0.55, 0.45, rusty);
		chain("Quillon en S (bas)", new double[] {-1.9, -0.3, -4.0, -0.4, -5.6, -1.2, -6.2, -2.6, -5.8, -3.6}, 0.95, 0.6, 0.55, 0.45, rusty);
		disc("Boule de quillon (haut)", 5.7, 3.25, 0.5, 0.5, rusty, rusty);
		disc("Boule de quillon (bas)", -5.7, -3.85, 0.5, 0.5, rusty, rusty);
		group = "Poignée";
		Paint lea = leather(hex(0x6A4426), hex(0x3A2210), 1.0, 0.6);
		box("Fusée de cuir", -1.15, -16.6, -0.85, 1.15, -1.45, 0.85).allShared("pirate_cuir", lea).no("up", "down");
		box("Fusée de cuir (arrondi)", -0.92, -16.6, -1.06, 0.92, -1.45, 1.06).allShared("pirate_cuir", lea).no("up", "down");
		Paint rope = (u, v, w, h) -> {
			double k = frac((u * 1.4 + v * 2.2) / 0.5);
			return grain(mix(hex(0x8A7248), hex(0xC8AE78), Math.sin(Math.PI * k)), u, v, 0.12, 15);
		};
		for (int i = 0; i < 3; i++) collar("pirate", "Corde " + (i + 1), -4.2 - i * 5.0, -3.5 - i * 5.0, 1.3, 0.98, rope);
		collar("pirate", "Bague haute", -2.4, -1.45, 1.35, 1.0, rusty);
		octo("Pommeau boule", -18.6, -16.5, 1.15, "pirate_pommeau", rusty);
	}

	// ---- 13. Tigre : katana à rayures de tigre ; tsuba carrée rayée ; tsuka orange et noire
	void tigre() {
		katana(63, 3.2, 3.1, 2.5, (u, v, w, h, fw, s) -> {
			double ham = fw * (0.22 + 0.1 * Math.abs(Math.sin(Math.PI * s / 2.3)));
			int c = hamonSteel(u, w, s, hex(0x6A707A), hex(0x868C96), hex(0xA4AAB2), hex(0xC4C9CF), hex(0xDDE1E6), ham,
					hex(0xE4E8EC), hex(0xFFFFFF), hex(0xFFFFFF), hex(0x3A3E44));
			double e = w - u;
			if (u > 0.1 && e > ham + 0.1) {
				double st = Math.sin(s * 0.95 + u * 1.5 + 0.8 * Math.sin(s * 0.37));
				if (st > 0.8) c = hex(0x1A1410);
				else if (st > 0.7) c = mix(c, hex(0xE07A1A), 0.75);
			}
			return c;
		}, hex(0xF0F2F4), hex(0x3A3E44), hex(0xDCE0E4));
		habaki(K_GOLD, null);
		double[] poly = polar(48, a -> 3.0 / Math.pow(Math.pow(Math.abs(Math.cos(a)), 4) + Math.pow(Math.abs(Math.sin(a)), 4), 0.25));
		tsuba("Tsuba carrée", poly, K_GOLD, (x, z, c) -> {
			double r = Math.hypot(x, z), a = Math.atan2(z, x);
			if (r < 1.3) return c;
			if (r < 1.42) return mix(c, K_GOLD[2], 0.6);
			int o = grain(hex(0xD9741E), x, z, 0.15, 19);
			double st = Math.sin(a * 9 + r * 1.8 + Math.sin(r * 3));
			if (st > 0.78) return hex(0x1A1410);
			return o;
		});
		tsuka("tigre", -27.75 + 2.15, stripes(hex(0xE07A1A), hex(0x18120E), 1.1, 0.8), stripes(hex(0xE07A1A), hex(0x18120E), 1.1, 0.8));
		katanaFittings("tigre", K_GOLD, -27.75, null);
		menuki(-14.78, 0.45, gem(TOPAZE[0], TOPAZE[1], TOPAZE[2]), K_GOLD);
	}

	// ---- 14. Dragon : nodachi aux écailles d'or ; garde en ailes de dragon, œil de rubis ; longue tsuka rouge, griffe dorée
	void dragon() {
		katana(66, 4.2, 3.3, 2.7, (u, v, w, h, fw, s) -> {
			double ham = fw * (0.24 + 0.08 * Math.sin(2 * Math.PI * s / 4.1) + 0.05 * Math.sin(2 * Math.PI * s / 1.3));
			int c = hamonSteel(u, w, s, hex(0x6A707A), hex(0x868C96), hex(0xA4AAB2), hex(0xC4C9CF), hex(0xDDE1E6), ham,
					hex(0xE0E4E8), hex(0xFFFFFF), hex(0xFFFFFF), hex(0x5E3D10));
			double band = w * 0.3 * smooth(46, 30, s);
			if (u > 0.08 && u < band) {
				double row = s / 0.7, ph = Math.floor(row) % 2 == 0 ? 0 : 0.5;
				double cx = (Math.floor(u / 0.6 + ph) - ph + 0.5) * 0.6, cy = (Math.floor(row) + 1) * 0.7;
				double d = Math.hypot(u - cx, (s - cy) * 0.85);
				c = mix(K_GOLD[0], K_GOLD[1], Math.min(1, d / 0.42));
				if (d > 0.36 && d < 0.44) c = K_GOLD[2];
			}
			return c;
		}, hex(0xF0F2F4), hex(0x5E3D10), hex(0xDCE0E4));
		crossCore(K_GOLD, null, 1.7);
		Paint g = gold(K_GOLD, 0.06);
		double[][] wing = {{12, 5.6, 0.9}, {36, 5.0, 0.8}, {60, 4.0, 0.7}, {82, 2.8, 0.55}};
		for (double[] wd : wing)
			for (int s = -1; s <= 1; s += 2) {
				double a = Math.toRadians(wd[0]), l = wd[1];
				double ax = s * 1.8, ay = 0.0;
				double mx = ax + s * Math.cos(a) * l * 0.55, my = ay + Math.sin(a) * l * 0.55;
				double bx = ax + s * Math.cos(a - 0.25) * l, by = ay + Math.sin(a - 0.25) * l;
				String nm = "Aile " + (int) wd[0] + (s < 0 ? " gauche" : " droite");
				bar(nm, ax, ay, mx, my, wd[2] / 2, 0.5, g);
				bar(nm + " (pointe)", mx, my, bx, by, wd[2] / 3.2, 0.35, g);
			}
		// membrane rouge entre les os des ailes
		Paint memb = (u, v, w, h) -> grain(mix(RED[1], RED[2], v / h * 0.6), u, v, 0.15, 20);
		for (int s = -1; s <= 1; s += 2)
			for (int k = 0; k < 3; k++) {
				double a = Math.toRadians(wing[k][0] + 12), l = wing[k + 1][1] * 0.8;
				bar("Membrane " + (k + 1) + (s < 0 ? " gauche" : " droite"), s * 1.8, 0.0, s * (1.8 + Math.cos(a) * l), Math.sin(a) * l,
						0.55, 0.18, memb);
			}
		jewel2("Œil du dragon", 0, -0.55, 1.1, 1.5, RUBIS, K_GOLD);
		tsuka("dragon", -30.0 + 2.15, hishigami(hex(0xA81E22), hex(0xE05050), hex(0xD4A640), hex(0xFFE08A), 1.15),
				itoOnly(hex(0xA81E22), hex(0xE05050)));
		group = "Poignée";
		collar("dragon", "Fuchi", -2.7, -1.45, 1.4, 0.98, ringed(K_GOLD));
		collar("dragon", "Bague", -16.0, -15.1, 1.36, 0.93, ringed(K_GOLD));
		octo("Griffe (paume)", -28.2, -27.6, 1.2, "dragon_paume", g);
		for (int k = 0; k < 4; k++) {
			double a = k * Math.PI / 2 + Math.PI / 4, cx = 0.75 * Math.cos(a), cz = 0.75 * Math.sin(a);
			cbox("Griffe " + (k + 1), cx, -28.9, cz, 0.2, 0.8, 0.2).all(g);
		}
		octo("Perle de la griffe", -29.9, -28.4, 0.55, "dragon_perle", gem(PERLE[0], PERLE[1], PERLE[2]));
	}

	// ---- 15. Soleil : lame-feuille dorée à double tranchant et rayons gravés ; tsuba soleil ; tsuka rouge-orangé, pommeau soleil
	void soleil() {
		final double L = 54;
		dbl(L, 56, t -> t < 0.6 ? 2.8 + 1.2 * Math.sin(Math.PI / 2 * t / 0.6) : 4.0 * (1 - Math.pow((t - 0.6) / 0.4, 1.5)), t -> 0,
				(u, v, w, h, fw, s) -> {
					int c = dblSteel(u, w, s, hex(0xF2C564), hex(0xD8CCA4), hex(0xF4EEDC), hex(0xFFFFFF));
					double d = Math.abs(u - w / 2);
					if (d < 0.12) c = mix(SUN[0], SUN[1], d / 0.12);
					if (s < 10) {
						double a = Math.atan2(u - w / 2, s + 1.0);
						if (Math.abs(frac(a / 0.18) - 0.5) < 0.12 && d > 0.2) c = mix(c, SUN[1], 0.6);
					}
					return c;
				}, hex(0xFFF6DC), hex(0xF4E8C0), 0.3);
		habaki(SUN, null);
		double[] poly = polar(64, a -> 3.05 * (0.78 + 0.11 * (2 - 4 * Math.abs(frac(a * 16 / (2 * Math.PI)) - 0.5))));
		tsuba("Tsuba soleil", poly, SUN, (x, z, c) -> {
			double r = Math.hypot(x, z), a = Math.atan2(z, x);
			if (r < 1.6) return mix(hex(0xE85A1A), hex(0xFFB030), 1 - r / 1.6);
			if (r < 1.72) return mix(c, SUN[2], 0.6);
			if (Math.abs(frac(a * 16 / (2 * Math.PI)) - 0.5) < 0.06) return mix(c, SUN[2], 0.5);
			return c;
		});
		tsuka("soleil", -26 + 2.15, itoOnly(hex(0xC8401A), hex(0xF08040)), itoOnly(hex(0xB8361A), hex(0xE07038)));
		group = "Poignée";
		collar("soleil", "Fuchi", -2.7, -1.45, 1.4, 0.98, ringed(SUN));
		collar("soleil", "Calotte", -24.6, -23.7, 1.36, 0.96, ringed(SUN));
		Paint sunFace = (u, v, w, h) -> {
			double x = u - w / 2, y = v - h / 2, r = Math.hypot(x, y), a = Math.atan2(y, x);
			int c = gold(SUN, 0.05).at(u, v, w, h);
			if (r < w * 0.24) return mix(hex(0xE85A1A), hex(0xFFB030), 1 - r / (w * 0.24));
			if (Math.abs(frac(a * 8 / (2 * Math.PI)) - 0.5) < 0.1) c = mix(c, SUN[2], 0.5);
			return c;
		};
		disc("Pommeau soleil", 0, -25.5, 1.25, 0.6, sunFace, gold(SUN, 0.05));
	}

	// ---- 16. Abysse : kopis courbé vers l'avant, noir abyssal aux points lumineux ; tsuba octogonale ; peau de requin
	void abysse() {
		final double L = 56;
		blade(L, 52, t -> -1.5 + 2.6 * t * t, t -> t < 0.75 ? 3.0 + 0.7 * t / 0.75 : point(t, 0.75, 3.7, 1.4), (u, v, w, h, fw, s) -> {
			int c = grain(mix(hex(0x0A1020), hex(0x152040), u / w), s * 0.3, u * 0.3, 0.15, 2);
			int ix = (int) Math.floor(u / 0.45), iy = (int) Math.floor(s / 0.45);
			if (hash(ix, iy, 121) > 0.9) {
				double cx = (ix + 0.5) * 0.45, cy = (iy + 0.5) * 0.45, d = Math.hypot(u - cx, s - cy);
				if (d < 0.1) c = hex(0xB0FFF8);
				else if (d < 0.2) c = mix(c, hex(0x30E0D0), 0.55);
			}
			double e = w - u;
			if (e < 0.18) c = mix(c, hex(0x40F0E0), 1 - e / 0.18);
			if (e < 0.07) c = hex(0xC8FFFA);
			if (u < 0.08) c = hex(0x050810);
			return c;
		}, hex(0x9AFFF4), hex(0x050810), hex(0x40F0E0), 0.29);
		habaki(NAVY, null);
		double[] poly = circle(3.2, 8);
		tsuba("Tsuba octogonale", poly, NAVY, (x, z, c) -> {
			double r = Math.hypot(x, z);
			if (r < 1.3) return c;
			int d = grain(hex(0x0C1428), x, z, 0.2, 21);
			int ix = (int) Math.floor(x / 0.4), iz = (int) Math.floor(z / 0.4);
			if (hash(ix, iz, 122) > 0.86 && Math.hypot(x - (ix + 0.5) * 0.4, z - (iz + 0.5) * 0.4) < 0.1) return hex(0x60F8E8);
			if (Math.abs(r - 1.42) < 0.06) return hex(0x40F0E0);
			return d;
		});
		tsuka("abysse", -27 + 2.15, nodules(hex(0x1E2A4A), hex(0x8AA0C8), 0.32), nodules(hex(0x18223E), hex(0x7A90B8), 0.32));
		group = "Poignée";
		Paint cyan = (u, v, w, h) -> grain(mix(hex(0x1A6A70), hex(0x40F0E0), Math.sin(Math.PI * v / h)), u, v, 0.1, 22);
		collar("abysse", "Fuchi", -2.7, -1.45, 1.4, 0.98, gold(NAVY, 0.06));
		for (int i = 0; i < 3; i++) collar("abysse", "Anneau lumineux " + (i + 1), -7.6 - i * 6, -7.2 - i * 6, 1.32, 0.9, cyan);
		collar("abysse", "Calotte", -25.6, -24.7, 1.36, 0.96, gold(NAVY, 0.06));
		octo("Pommeau aigue-marine", -27.0, -25.5, 1.0, "abysse_pommeau", gem(AIGUE[0], AIGUE[1], AIGUE[2]));
	}

	// ---- 17. Tonnerre : lame en zigzag gris d'orage, éclair jaune au centre ; garde en éclairs ; poignée à chevrons jaunes
	void tonnerre() {
		final double L = 58;
		DoubleUnaryOperator zig = t -> {
			double s = t * L;
			// zigzag aux angles adoucis (pas de jour entre les tranches)
			return 1.2 * (2 / Math.PI) * Math.asin(0.93 * Math.sin(2 * Math.PI * s / 13)) / ((2 / Math.PI) * Math.asin(0.93)) * Math.min(1, s / 4);
		};
		blade(L, 80, t -> -1.4 + zig.applyAsDouble(t), t -> point(t, 0.88, 2.8, 1.0), (u, v, w, h, fw, s) -> {
			int c = grain(mix(hex(0x2A2C34), hex(0x3E424C), u / w), s * 0.3, u * 0.3, 0.12, 2);
			double bolt = w * 0.5 + w * 0.22 * (1 - 4 * Math.abs(frac(s / 1.9) - 0.5));
			double d = Math.abs(u - bolt);
			if (d < 0.08) c = hex(0xFFF6B0);
			else if (d < 0.2) c = mix(c, hex(0xFFD21E), 0.7);
			else if (d < 0.32) c = mix(c, hex(0xFFD21E), 0.25);
			double e = w - u;
			if (e < 0.16) c = mix(c, hex(0xFFF6C0), 1 - e / 0.16);
			if (u < 0.08) c = hex(0x16181E);
			return c;
		}, hex(0xFFF6C0), hex(0x16181E), hex(0xFFE24A), 0.28);
		crossCore(TOPAZE, null, 1.6);
		Paint y = (u, v, w, h) -> {
			int c = gold(TOPAZE, 0.0).at(u, v, w, h);
			double e = Math.min(Math.min(u, w - u), Math.min(v, h - v));
			if (e < 0.09) c = hex(0x18140A);
			return c;
		};
		chain2("Éclair", new double[] {1.9, -0.4, 3.7, 1.1, 4.5, -0.6, 6.8, 0.9, 7.4, -0.3}, 0.95, 0.7, 0.55, 0.45, y);
		for (int s = -1; s <= 1; s += 2)
			bar("Pointe d'éclair " + (s < 0 ? "gauche" : "droite"), s * 7.4, -0.3, s * 8.9, -1.4, 0.36, 0.4, y);
		jewel2("Topaze", 0, -0.55, 1.1, 1.5, TOPAZE, IRON);
		group = "Poignée";
		Paint chev = (u, v, w, h) -> {
			double shade = 0.8 + 0.2 * Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)));
			double k = frac((v + Math.abs(u - w / 2) * 1.2) / 1.4);
			int c = k < 0.45 ? hex(0xF0C020) : hex(0x16140E);
			return grain(mul(c, shade), u, v, 0.12, 9);
		};
		octo("Poignée à chevrons", -23.0, -1.45, 1.08, "tonnerre_poignee", chev);
		collar("tonnerre", "Bague haute", -2.6, -1.45, 1.35, 1.0, gold(IRON, 0.06));
		collar("tonnerre", "Bague basse", -23.8, -22.8, 1.3, 0.95, gold(IRON, 0.06));
		octo("Pommeau", -25.0, -23.7, 1.1, "tonnerre_pommeau", (u, v, w, h) -> {
			int c = gold(IRON, 0.06).at(u, v, w, h);
			if (Math.abs(v - h / 2) < 0.12) c = hex(0xFFD21E);
			return c;
		});
	}

	// ---- 18. Rose des vents : rapière fine d'argent ; tsuba étoile à huit branches ; fil de laiton, pommeau boussole
	void roseDesVents() {
		final double L = 64;
		dbl(L, 48, t -> t < 0.7 ? 1.5 - 0.2 * t : 1.36 * (1 - Math.pow((t - 0.7) / 0.3, 1.2)), t -> 0, (u, v, w, h, fw, s) -> {
			int c = dblSteel(u, w, s, hex(0xC4CAD2), hex(0xD8DDE4), hex(0xEEF1F4), hex(0xFFFFFF));
			double d = Math.abs(u - w / 2);
			if (d < 0.05) c = hex(0x8A9098);
			if (s > 1.5 && s < 4.5) {
				// petite étoile gravée
				double x = u - w / 2, y = s - 3.0, r = Math.hypot(x, y), a = Math.atan2(y, x);
				double star = 0.55 * (0.35 + 0.65 * Math.pow(Math.abs(Math.cos(2 * a)), 6));
				if (r < star) c = mix(B_GOLD[0], B_GOLD[1], r / 0.55);
			}
			return c;
		}, hex(0xF4F6F8), hex(0xEEF1F4), 0.34);
		habaki(B_GOLD, null);
		double[] star = new double[32];
		for (int i = 0; i < 16; i++) {
			double a = i * Math.PI / 8, r = i % 4 == 0 ? 3.7 : i % 2 == 0 ? 2.6 : 1.25;
			star[2 * i] = r * Math.cos(a);
			star[2 * i + 1] = r * Math.sin(a);
		}
		tsuba("Tsuba rose des vents", star, B_GOLD, (x, z, c) -> {
			double a = Math.atan2(z, x), r = Math.hypot(x, z);
			if (r < 1.0) return c;
			double k = frac(a / (Math.PI / 4) + 0.5) - 0.5;   // moitié claire / sombre de chaque branche
			int base = k < 0 ? mix(c, B_GOLD[0], 0.25) : mix(c, B_GOLD[2], 0.45);
			if (Math.abs(a - Math.PI / 2) < 0.12 && r > 2.0) return hex(0xC0282C);   // nord
			if (Math.abs(r - 1.1) < 0.05) return B_GOLD[2];
			return base;
		});
		group = "Poignée";
		octo("Fusée en fil de laiton", -17.6, -1.45, 0.92, "rose_fil", wire(B_GOLD, 0.2));
		collar("rose_des_vents", "Bague haute", -2.5, -1.45, 1.3, 0.95, ringed(B_GOLD));
		collar("rose_des_vents", "Bague basse", -18.2, -17.4, 1.15, 0.85, ringed(B_GOLD));
		Paint compass = (u, v, w, h) -> {
			int c = gold(B_GOLD, 0.05).at(u, v, w, h);
			if (Math.abs(v - h / 2) < 0.07 || Math.abs(u - w / 2) < 0.07) c = mix(c, B_GOLD[2], 0.7);
			if (Math.abs(u - w / 2) < 0.07 && v < h / 2) c = hex(0xC0282C);
			return c;
		};
		octo("Pommeau boussole", -20.6, -18.1, 1.35, "rose_pommeau", compass);
		octo("Pommeau boussole (bout)", -21.1, -20.5, 0.7, "rose_pommeau_bout", gold(B_GOLD, 0.05));
	}

	// ---- 19. Bambou : lame droite de canne-épée, feuilles de bambou gravées ; tsuba-anneau ; poignée en bambou à nœuds
	void bambou() {
		final double L = 58;
		blade(L, 52, t -> -1.3, t -> katanaWidth(t, 2.6, 2.4), (u, v, w, h, fw, s) -> {
			int c = hamonSteel(u, w, s, hex(0x707880), hex(0x8A929A), hex(0xA6AEB6), hex(0xC6CCD2), hex(0xDDE2E6), fw * 0.2,
					hex(0xE2E6EA), hex(0xFFFFFF), hex(0xFFFFFF), hex(0x4A5258));
			for (int k = 0; k < 3; k++) {
				// feuille : ellipse pointue inclinée
				double cx = w * 0.32, cy = 3.0 + k * 2.6, a = 0.5 * (k % 2 == 0 ? 1 : -1);
				double x = (u - cx) * Math.cos(a) - (s - cy) * Math.sin(a), y = (u - cx) * Math.sin(a) + (s - cy) * Math.cos(a);
				double half = 1.1, wid = 0.28 * Math.sqrt(Math.max(0, 1 - (y / half) * (y / half)));
				if (Math.abs(y) < half && Math.abs(x) < wid) c = Math.abs(x) < 0.04 ? hex(0x3E5A2A) : mix(hex(0x6A8A48), hex(0x9AB868), 0.4);
			}
			return c;
		}, hex(0xF0F2F4), hex(0x4A5258), hex(0xDCE0E4), 0.27);
		habaki(BAMB, null);
		double[] poly = circle(2.3, 32);
		tsuba("Tsuba anneau de bambou", poly, BAMB, (x, z, c) -> {
			double r = Math.hypot(x, z), a = Math.atan2(z, x);
			if (r < 1.3) return c;
			int g = grain(mix(BAMB[1], BAMB[0], 0.4), x, z, 0.15, 23);
			if (Math.abs(frac(a / (Math.PI / 6)) - 0.5) < 0.04) g = mix(g, BAMB[2], 0.5);
			return g;
		});
		group = "Poignée";
		Paint stalk = (u, v, w, h) -> {
			double shade = 0.8 + 0.2 * Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)));
			int c = mix(hex(0x7A9A3E), hex(0xA8C060), 0.5 + 0.5 * Math.sin(u * 9));
			return grain(mul(c, shade), u * 0.3, v * 2, 0.1, 24);
		};
		octo("Tige de bambou", -25.6, -1.45, 1.1, "bambou_tige", stalk);
		Paint node = (u, v, w, h) -> {
			int c = mix(hex(0x8AA048), hex(0xD4E096), Math.sin(Math.PI * v / h));
			return grain(c, u, v, 0.1, 25);
		};
		for (int i = 0; i < 5; i++) octo("Nœud " + (i + 1), -2.3 - i * 5.4, -1.9 - i * 5.4, 1.24, "bambou_noeud", node);
		octo("Nœud du bout", -27.0, -25.5, 1.22, "bambou_bout", node);
	}

	// ---- 20. Crépuscule : tanto court, dégradé orange-violet ; petite tsuba ovale ; tsuka violette à losanges dorés
	void crepuscule() {
		final double L = 34;
		blade(L, 40, t -> -1.5 - 0.5 * Math.pow(t, 1.7), t -> katanaWidth(t, 3.0, 2.7), (u, v, w, h, fw, s) -> {
			double k = s / L;
			int sky = k < 0.5 ? mix(hex(0xE87030), hex(0xC0406A), k * 2) : mix(hex(0xC0406A), hex(0x4A2A8A), (k - 0.5) * 2);
			int c = grain(mix(sky, hex(0x1A1020), 0.15 + 0.2 * (1 - u / w)), s * 0.3, u * 0.3, 0.1, 2);
			if (hash((int) Math.floor(u * 5), (int) Math.floor(s * 5), 131) > 0.985 && k > 0.5) c = hex(0xFFF6E0);   // étoiles
			double e = w - u, ham = fw * (0.22 + 0.05 * Math.sin(s * 1.3));
			if (e < ham + 0.07) c = mix(c, mix(hex(0xF4C6A0), hex(0xFFF2E6), smooth(ham, 0, e)), smooth(ham + 0.07, ham - 0.05, e));
			if (e < 0.08) c = hex(0xFFFFFF);
			if (u < 0.08) c = hex(0x2A1A3A);
			return c;
		}, hex(0xFFF2E6), hex(0x2A1A3A), hex(0xE6D0E0), 0.28);
		habaki(W_GOLD, null);
		double[] poly = new double[2 * 36];
		for (int i = 0; i < 36; i++) {
			double a = 2 * Math.PI * (i + 0.5) / 36;
			poly[2 * i] = 2.35 * Math.cos(a);
			poly[2 * i + 1] = 1.8 * Math.sin(a);
		}
		tsuba("Tsuba ovale", poly, W_GOLD, (x, z, c) -> {
			double r = Math.hypot(x / 2.35, z / 1.8);
			if (r < 0.6) return c;
			int sky = mix(hex(0xE87030), hex(0x4A2A8A), (x / 2.35 + 1) / 2);
			if (hash((int) Math.floor(x * 6), (int) Math.floor(z * 6), 132) > 0.95) return hex(0xFFF6E0);
			return grain(sky, x, z, 0.12, 26);
		});
		tsuka("crepuscule", -13.5 + 2.15, hishigami(hex(0x4A2A6A), hex(0x8A5AB0), hex(0xE0A040), hex(0xFFD080), 1.0),
				itoOnly(hex(0x4A2A6A), hex(0x8A5AB0)));
		katanaFittings("crepuscule", W_GOLD, -13.5, null);
	}

	// =================================================================================================== écriture

	void build(String key) {
		switch (key) {
			case "corail" -> corail();
			case "tempete" -> tempete();
			case "kraken" -> kraken();
			case "sakura" -> sakura();
			case "lune" -> lune();
			case "braise" -> braise();
			case "givre" -> givre();
			case "jade" -> jade();
			case "obsidienne" -> obsidienne();
			case "os" -> os();
			case "marine" -> marine();
			case "pirate" -> pirate();
			case "tigre" -> tigre();
			case "dragon" -> dragon();
			case "soleil" -> soleil();
			case "abysse" -> abysse();
			case "tonnerre" -> tonnerre();
			case "rose_des_vents" -> roseDesVents();
			case "bambou" -> bambou();
			case "crepuscule" -> crepuscule();
			default -> throw new IllegalArgumentException("style inconnu : " + key);
		}
	}

	public static void main(String[] args) throws Exception {
		List<String> only = new ArrayList<>();
		Path preview = null;
		for (int i = 0; i < args.length; i++) {
			if (args[i].equals("--apercu")) preview = Path.of(args[++i]);
			else only.add(args[i]);
		}
		Files.createDirectories(ROOT.resolve("tools/forge/custom"));
		String tex = MakeBusoSwords.TEX;
		new File(tex + "haki").mkdirs();
		for (String[] st : STYLES) {
			if (!only.isEmpty() && !only.contains(st[0])) continue;
			String nom = "forge_" + st[0];
			MakeForgeCustom m = new MakeForgeCustom();
			m.build(st[0]);
			Path png = ROOT.resolve(tex + nom + ".png");
			if (preview != null) Files.createDirectories(preview);
			m.write(nom, st[1] + " (pièces de forge) | ShookPiece", bbmodelOf(nom), png, preview == null ? null : preview.resolve(nom + ".png"));
			// Haki : vague de l'Armement (12 images) et imprégnation des Rois, comme les autres sabres
			BufferedImage orig = ImageIO.read(png.toFile());
			double[][] arrive = MakeBusoSwords.weaponMask(nom, orig.getWidth(), orig.getHeight());
			for (int k = 1; k <= MakeBusoSwords.FRAMES; k++)
				ImageIO.write(MakeBusoSwords.frame(orig, arrive, k / (double) MakeBusoSwords.FRAMES), "png", new File(tex + "haki/" + nom + "_koka_" + k + ".png"));
			MakeBusoSwords.king(nom, orig, arrive);
		}
	}
}
