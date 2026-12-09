/*
 * Modèles Blockbench des sabres : Yoru (Dracule Mihawk), les sabres de Roronoa Zoro (Yubashiri, Wado Ichimonji,
 * Shisui, Sandai Kitetsu, Enma), Ame no Habakiri (Kozuki Oden), la Yakuza Kasen (Fujitora) et Shigure (Tashigi), tous
 * construits comme Yubashiri, Kikoku (Trafalgar Law : nodachi, tsuba en fourrure), Kiribachi (Arlong : barre à crocs)
 * et Funkfreed (Spandam : sabre-éléphant, garde en ivoire), refaits d'après les références (répliques, anime, anciens modèles) :
 * cubes au format libre (rotations quelconques, comme ACE et le bisento) et texture peinte ici, intégrée
 * au .bbmodel. Le fichier s'ouvre tel quel dans Blockbench (Fichier > Ouvrir le modèle).
 *
 *   java tools/MakeSwordModels.java yoru        (depuis la racine du projet ; réutilise MakeAce.java du même dossier)
 *   java tools/MakeSwordModels.java yubashiri   (et wado_ichimonji, shisui, sandai_kitetsu, enma, ame_no_habakiri, yakuza_kasen,
 *                                                shigure)
 *   java tools/MakeSwordModels.java yoru <aperçu.png>   (écrit aussi des vues de face, de profil et de la garde)
 *
 * Produit tools/<nom>/<Nom>_ShookPiece.bbmodel et tools/<nom>/<nom>_texture.png. Ensuite :
 *   java tools/MakeWeaponItem.java <nom>      -> modèle d'objet + texture du jeu
 *   java tools/MakeBusoSwords.java <nom>      -> Haki de l'Armement et des Rois
 *
 * Repère Blockbench : l'épée est debout, lame vers +y, garde au centre (y = 0), dos de la lame côté -x, tranchant côté +x,
 * plat de la lame face à ±z. Chaque tranche de lame a sa propre zone de texture (la vague de Haki part de la garde).
 */
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import javax.imageio.ImageIO;

public class MakeSwordModels {
	static final Path ROOT = Path.of(System.getProperty("user.dir"));
	static final int TEX = 512;

	/** Couleur d'un point de face : u de gauche à droite (vers +x sur les faces nord / sud), v de haut en bas, en unités. */
	interface Paint { int at(double u, double v, double w, double h); }

	static final String[] FACES = {"north", "east", "south", "west", "up", "down"};

	static final class Box {
		String name, group;
		double[] from, to, origin, rot = {0, 0, 0};
		final Map<String, Paint> paint = new LinkedHashMap<>();
		final Map<String, String> key = new HashMap<>();      // zone de texture partagée
		final Set<String> mirror = new HashSet<>();            // face nord : même image que la face sud, vue de derrière
		final Map<String, int[]> uv = new HashMap<>();

		Box rot(double x, double y, double z) { rot = new double[] {x, y, z}; return this; }
		Box origin(double x, double y, double z) { origin = new double[] {x, y, z}; return this; }
		/** Faces nord et sud : une seule image (sud), la face nord la montre dans le même sens le long de x. */
		Box ns(Paint p) {
			String k = "ns#" + System.identityHashCode(this);
			paint.put("south", p); key.put("south", k);
			paint.put("north", p); key.put("north", k); mirror.add("north");
			return this;
		}
		Box face(String f, Paint p) { paint.put(f, p); return this; }
		Box sides(Paint p) { for (String f : new String[] {"east", "west", "up", "down"}) paint.put(f, p); return this; }
		Box all(Paint p) { for (String f : FACES) paint.put(f, p); return this; }
		/** Toutes les faces dans une même zone (motif qui se répète : poignée...). */
		Box allShared(String k, Paint p) { for (String f : FACES) { paint.put(f, p); key.put(f, k); } return this; }
		Box sharedFaces(String k, Paint p, String... fs) { for (String f : fs) { paint.put(f, p); key.put(f, k); } return this; }
		Box no(String... fs) { for (String f : fs) { paint.remove(f); key.remove(f); mirror.remove(f); } return this; }

		double[] dims(String f) {
			double sx = to[0] - from[0], sy = to[1] - from[1], sz = to[2] - from[2];
			return switch (f) {
				case "north", "south" -> new double[] {sx, sy};
				case "east", "west" -> new double[] {sz, sy};
				default -> new double[] {sx, sz};
			};
		}
	}

	final List<Box> boxes = new ArrayList<>();
	/** Densité de texture de départ (pixels par unité), réduite jusqu'à ce que tout tienne dans la texture. */
	double startDensity = 12;
	final List<String> groups = new ArrayList<>();
	String group = "";

	Box box(String name, double x0, double y0, double z0, double x1, double y1, double z1) {
		Box b = new Box();
		b.name = name;
		b.group = group;
		b.from = new double[] {Math.min(x0, x1), Math.min(y0, y1), Math.min(z0, z1)};
		b.to = new double[] {Math.max(x0, x1), Math.max(y0, y1), Math.max(z0, z1)};
		b.origin = new double[] {(x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2};
		boxes.add(b);
		if (!groups.contains(group)) groups.add(group);
		return b;
	}

	/** Pavé centré en (cx, cy, cz), demi-tailles (hx, hy, hz). */
	Box cbox(String name, double cx, double cy, double cz, double hx, double hy, double hz) {
		return box(name, cx - hx, cy - hy, cz - hz, cx + hx, cy + hy, cz + hz);
	}

	// =================================================================================================== couleurs

	static int argb(int a, double r, double g, double b) {
		return (a << 24) | (cl(r) << 16) | (cl(g) << 8) | cl(b);
	}
	static int cl(double v) { return (int) Math.max(0, Math.min(255, Math.round(v))); }
	static int hex(int h) { return 0xFF000000 | h; }
	static int mix(int a, int b, double t) {
		t = Math.max(0, Math.min(1, t));
		int aa = a >>> 24, ba = b >>> 24;
		return argb((int) Math.round(aa + (ba - aa) * t),
				((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t,
				((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t,
				(a & 255) + ((b & 255) - (a & 255)) * t);
	}
	static int mul(int c, double f) {
		return argb(c >>> 24, ((c >> 16) & 255) * f, ((c >> 8) & 255) * f, (c & 255) * f);
	}
	static final int CLEAR = 0x00000000;
	static double smooth(double e0, double e1, double x) {
		double t = Math.max(0, Math.min(1, (x - e0) / (e1 - e0)));
		return t * t * (3 - 2 * t);
	}
	static double hash(int x, int y, int s) {
		int n = x * 374761393 + y * 668265263 + s * 1442695041;
		n = (n ^ (n >>> 13)) * 1274126177;
		return ((n ^ (n >>> 16)) & 0x7FFFFFFF) / (double) 0x7FFFFFFF;
	}
	/** Bruit de valeur lissé (0..1). */
	static double noise(double x, double y, int s) {
		int xi = (int) Math.floor(x), yi = (int) Math.floor(y);
		double fx = x - xi, fy = y - yi;
		fx = fx * fx * (3 - 2 * fx);
		fy = fy * fy * (3 - 2 * fy);
		double a = hash(xi, yi, s), b = hash(xi + 1, yi, s), c = hash(xi, yi + 1, s), d = hash(xi + 1, yi + 1, s);
		return a + (b - a) * fx + (c - a) * fy + (a - b - c + d) * fx * fy;
	}
	static int grain(int c, double u, double v, double amount, int seed) {
		double n = noise(u * 9, v * 9, seed) * 0.6 + noise(u * 23, v * 23, seed + 7) * 0.4;
		return mul(c, 1 + (n - 0.5) * amount);
	}

	// =================================================================================================== motifs

	/** Distance d'un point à une ligne brisée (points x, y alternés). */
	static double dist(double[] pts, double x, double y) {
		double best = 1e9;
		for (int i = 0; i + 3 < pts.length; i += 2) {
			double ax = pts[i], ay = pts[i + 1], bx = pts[i + 2], by = pts[i + 3];
			if (Math.min(ax, bx) - 0.6 > x || Math.max(ax, bx) + 0.6 < x) continue;
			double dx = bx - ax, dy = by - ay, l2 = dx * dx + dy * dy;
			double t = l2 < 1e-12 ? 0 : Math.max(0, Math.min(1, ((x - ax) * dx + (y - ay) * dy) / l2));
			double ex = ax + t * dx - x, ey = ay + t * dy - y;
			best = Math.min(best, ex * ex + ey * ey);
		}
		return Math.sqrt(best);
	}

	/** Écriture en boucles (trochoïde) le long d'une bande : x de x0 à x1, centrée en yc, demi-hauteur a. */
	static double[] script(double x0, double x1, double yc, double a, double pitch, double phase) {
		List<Double> l = new ArrayList<>();
		double k = pitch / (2 * Math.PI);
		for (double t = phase; ; t += 0.08) {
			double x = x0 + k * t - 0.55 * a * Math.sin(t) - k * phase;
			if (x > x1) break;
			double y = yc + a * Math.cos(t) * (0.75 + 0.25 * Math.sin(t * 0.37 + 1.3));
			l.add(x); l.add(y);
		}
		double[] r = new double[l.size()];
		for (int i = 0; i < r.length; i++) r[i] = l.get(i);
		return r;
	}

	/** Gravure : creux sombre, liseré clair dessous (relief éclairé par le haut). */
	static int engrave(int base, double d, double dBelow, double lw, int dark, int light) {
		if (d < lw) return mix(base, dark, 0.85 * (1 - smooth(lw * 0.5, lw, d)) + 0.15);
		if (dBelow < lw * 0.8) return mix(base, light, 0.55);
		return base;
	}

	// =================================================================================================== pierres

	/** Pierre ronde (fond transparent hors du disque) : facettes, bord sombre, reflet. */
	static Paint gem(int light, int base, int dark) {
		return (u, v, w, h) -> {
			double r = Math.min(w, h) / 2, x = (u - w / 2) / r, y = (v - h / 2) / r, d = Math.hypot(x, y);
			if (d > 1.0) return CLEAR;
			double ang = Math.atan2(y, x);
			double facet = 0.5 + 0.5 * Math.cos(ang * 4 + (d < 0.5 ? 0.8 : 0));
			int c = mix(base, light, Math.max(0, 0.55 - 0.6 * Math.hypot(x + 0.3, y + 0.35)) + facet * 0.18);
			c = mix(c, dark, smooth(0.62, 1.0, d) * 0.85);
			if (Math.hypot(x + 0.38, y + 0.38) < 0.2) c = mix(c, hex(0xFFFFFF), 0.85);
			else if (Math.hypot(x - 0.35, y - 0.4) < 0.14) c = mix(c, light, 0.6);
			return c;
		};
	}

	/** Sertissure : disque d'or avec un filet sombre au bord. */
	static Paint setting(int gl, int gb, int gd) {
		return (u, v, w, h) -> {
			double r = Math.min(w, h) / 2, x = (u - w / 2) / r, y = (v - h / 2) / r, d = Math.hypot(x, y);
			if (d > 1.0) return CLEAR;
			int c = mix(gb, gl, 0.5 - 0.5 * (x + y) * 0.7);
			if (d > 0.84) c = mix(c, gd, 0.8);
			return c;
		};
	}

	/** Pierre sertie sur une face : sertissure, pierre, petit dôme (vers +z si front, vers -z sinon). */
	void jewel(String name, double cx, double cy, double zFace, boolean front, double dia, int[] stone, int[] gold) {
		double s = front ? 1 : -1;
		double r = dia / 2;
		Box set = box(name + " - sertissure", cx - r - 0.18, cy - r - 0.18, zFace, cx + r + 0.18, cy + r + 0.18, zFace + s * 0.12);
		set.face(front ? "south" : "north", setting(gold[0], gold[1], gold[2]));
		Box g = box(name, cx - r, cy - r, zFace, cx + r, cy + r, zFace + s * 0.3);
		g.face(front ? "south" : "north", gem(stone[0], stone[1], stone[2]));
		Box dome = box(name + " - dôme", cx - r * 0.62, cy - r * 0.62, zFace, cx + r * 0.62, cy + r * 0.62, zFace + s * 0.42);
		dome.face(front ? "south" : "north", gem(stone[0], mix(stone[1], stone[0], 0.25), stone[1]));
	}

	// =================================================================================================== YORU

	static final int[] Y_GOLD = {hex(0xE6CB78), hex(0xB8963F), hex(0x5E4818)};
	static final int[] SAPHIR = {hex(0x9CC8FF), hex(0x1F4FD0), hex(0x081A66)};
	static final int[] EMERAUDE = {hex(0x8CF0C0), hex(0x169A64), hex(0x064028)};

	/** Or ancien : dégradé (bombé), brossé, filet sombre sur le bord. */
	static Paint gold(int[] g, double edge) {
		return (u, v, w, h) -> {
			double t = v / h;
			double prof = 1 - Math.abs(t - 0.42) * 2;
			int c = mix(g[1], g[0], 0.15 + 0.6 * Math.pow(Math.max(0, prof), 0.8));
			c = mix(c, g[2], smooth(0.75, 1.0, t) * 0.35);
			c = grain(c, u * 0.4, v * 3, 0.12, 11);
			double e = Math.min(Math.min(u, w - u), Math.min(v, h - v));
			if (e < edge) c = mix(c, g[2], 0.75);
			else if (e < edge * 2) c = mix(c, g[0], 0.3);
			return c;
		};
	}

	void yoru() {
		final double L = 66;               // longueur de lame (de la garde à la pointe)
		final double BZ = 0.3;             // demi-épaisseur de la lame
		Paint goldBar = gold(Y_GOLD, 0.11);

		// ---- lame : tranches qui suivent le dos courbé, le tranchant (côté +x) s'élargit vers la pointe
		group = "Lame";
		double[] T = slices(MakeSwordModels::yoruWidth, 58, L);
		int N = T.length - 1;
		for (int i = 0; i < N; i++) {
			double ta = T[i], tb = T[i + 1], tm = (ta + tb) / 2;
			double[] A = {yoruSpine(ta), ta * L}, B = {yoruSpine(tb), tb * L};
			double dx = B[0] - A[0], dy = B[1] - A[1], len = Math.hypot(dx, dy);
			double wm = yoruWidth(tm);
			if (wm < 0.05) continue;
			double nx = dy / len, ny = -dx / len;
			double cx = (A[0] + B[0]) / 2 + nx * wm / 2, cy = (A[1] + B[1]) / 2 + ny * wm / 2;
			double half = len / 2 + (i == 0 ? 0.6 : 0.12);
			double s0 = ta * L, s1 = tb * L;
			final double fw = wm;
			Box b = cbox(String.format(Locale.ROOT, "Lame %02d", i + 1), cx, cy, 0, wm / 2, half, BZ - 0.01 * (i % 3));
			b.rot(0, 0, -Math.toDegrees(Math.atan2(dx, dy)));
			b.ns((u, v, w, h) -> yoruBlade(u, v, w, h, fw, s1 - v * (s1 - s0) / h));
			b.face("east", (u, v, w, h) -> grain(hex(0x9AA3B0), u, v, 0.1, 3));
			b.face("west", (u, v, w, h) -> grain(hex(0x252A35), u, v, 0.1, 4));
			if (i == N - 1) b.face("up", (u, v, w, h) -> hex(0x7C8592));
		}

		// ---- plaque dorée sur le talon de la lame, une pierre à chaque bout (deux faces)
		group = "Plaque de lame";
		Box pl = box("Plaque dorée du talon", -0.72, 1.2, -BZ - 0.14, 0.72, 17.4, BZ + 0.14);
		pl.ns((u, v, w, h) -> {
			int c = goldBar.at(u, v, w, h);
			double inX = 0.26, inY = 1.55;
			if (u > inX && u < w - inX && v > inY && v < h - inY) {
				int rec = grain(hex(0x2A2416), u, v, 0.2, 5);
				double wave = w / 2 + 0.2 * Math.sin((v - inY) * 2.6);
				double d = Math.abs(u - wave);
				c = d < 0.07 ? mix(Y_GOLD[0], Y_GOLD[1], 0.4) : d < 0.12 ? mix(rec, Y_GOLD[1], 0.5) : rec;
			}
			return c;
		});
		pl.sides(goldBar);
		for (int side = 0; side < 2; side++) {
			boolean f = side == 0;
			double z = f ? BZ + 0.14 : -BZ - 0.14;
			jewel("Pierre bleue de plaque (bas" + (f ? ", avant)" : ", arrière)"), 0, 2.15, z, f, 0.9, SAPHIR, Y_GOLD);
			jewel("Pierre bleue de plaque (haut" + (f ? ", avant)" : ", arrière)"), 0, 16.45, z, f, 0.9, SAPHIR, Y_GOLD);
		}

		// ---- garde : traverse gravée, extrémités en croissant (cornes recourbées vers l'extérieur), pierres
		group = "Garde";
		final double BH = 1.6, BD = 0.8, BX = 12.4;
		Box bar = box("Traverse gravée", -BX, -BH, -BD, BX, BH, BD);
		double[] scriptTop = script(0.2, 2 * BX - 0.2, BH * 0.95, BH * 0.42, 1.05, 0.0);
		bar.ns((u, v, w, h) -> {
			int c = goldBar.at(u, v, w, h);
			if (v < 0.32 || v > h - 0.32) return c;
			// bande gravée entre deux filets
			if (Math.abs(v - 0.42) < 0.06 || Math.abs(v - (h - 0.42)) < 0.06) return mix(c, Y_GOLD[2], 0.7);
			double d = dist(scriptTop, u, v), db = dist(scriptTop, u, v - 0.09);
			return engrave(c, d, db, 0.075, hex(0x3A2C0E), Y_GOLD[0]);
		});
		bar.sides(goldBar);
		for (int s = -1; s <= 1; s += 2) {
			String cote = s < 0 ? "gauche" : "droite";
			final int sgn = s;
			double ex = s * 12.95;
			Box stem = box("Extrémité " + cote, ex - 0.68, -2.1, -0.72, ex + 0.68, 2.1, 0.72);
			stem.ns((u, v, w, h) -> {
				int c = goldBar.at(u, v, w, h);
				// volute en C
				double cx = w / 2, cy = h / 2;
				double d = Math.abs(Math.hypot((u - cx) * 1.3, v - cy) - 0.75);
				double ang = Math.atan2(v - cy, (u - cx) * sgn);
				if (d < 0.08 && Math.abs(ang) > 0.9) return mix(c, hex(0x3A2C0E), 0.8);
				return c;
			});
			stem.sides(goldBar);
			for (int up = -1; up <= 1; up += 2) {
				// corne : trois segments qui s'ouvrent vers l'extérieur
				double px = ex, py = up * 1.55;
				double[] ang = {14, 38, 64}, len = {1.35, 1.25, 1.15}, wid = {1.25, 1.0, 0.72};
				for (int k = 0; k < 3; k++) {
					double a = Math.toRadians(ang[k]);
					double dx = s * Math.sin(a), dy = up * Math.cos(a);
					double cx = px + dx * len[k] / 2, cy = py + dy * len[k] / 2;
					Box hb = cbox("Corne " + cote + (up > 0 ? " haute " : " basse ") + (k + 1), cx, cy, 0, wid[k] / 2, len[k] / 2 + 0.18, 0.62 - 0.06 * k);
					hb.rot(0, 0, -Math.toDegrees(Math.atan2(dx, dy)));
					final int kk = k;
					hb.ns((u, v, w, h) -> {
						int c = goldBar.at(u, v, w, h);
						if (kk < 2 && Math.abs(u - w * 0.5) < 0.06) c = mix(c, hex(0x3A2C0E), 0.6);
						return c;
					});
					hb.sides(goldBar);
					px += dx * len[k];
					py += dy * len[k];
				}
			}
		}
		for (int side = 0; side < 2; side++) {
			boolean f = side == 0;
			double z = f ? BD : -BD;
			String sf = f ? " (avant)" : " (arrière)";
			jewel("Saphir central" + sf, 0, 0, z, f, 2.0, SAPHIR, Y_GOLD);
			for (int s = -1; s <= 1; s += 2) {
				String c = s < 0 ? " gauche" : " droite";
				jewel("Petit saphir" + c + sf, s * 1.75, 0, z, f, 1.05, SAPHIR, Y_GOLD);
				jewel("Émeraude" + c + sf, s * 10.25, 0, z, f, 0.95, EMERAUDE, Y_GOLD);
				jewel("Saphir d'extrémité" + c + sf, s * 11.75, 0, z, f, 1.45, SAPHIR, Y_GOLD);
			}
		}

		// ---- poignée blanche (huit pans : deux pavés, dont un tourné de 45°), virole dorée, pommeau saphir
		group = "Poignée";
		Paint wrap = (u, v, w, h) -> {
			double shade = 0.86 + 0.14 * Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)));
			double band = ((v + u * 0.55) / 1.3) % 1.0;
			if (band < 0) band += 1;
			int c = hex(0xF0EEE6);
			if (band < 0.09) c = hex(0xB5B1A6);
			else if (band < 0.2) c = mix(c, hex(0xFFFFFF), 0.5);
			else if (band > 0.85) c = mix(c, hex(0xD8D5CC), (band - 0.85) / 0.15);
			return grain(mul(c, shade), u, v, 0.08, 6);
		};
		box("Poignée blanche", -1.22, -25.6, -1.22, 1.22, -1.6, 1.22).allShared("yoru_poignee", wrap).no("up", "down");
		box("Poignée blanche (pans)", -1.22, -25.6, -1.22, 1.22, -1.6, 1.22).rot(0, 45, 0).allShared("yoru_poignee", wrap).no("up", "down");
		Paint collar = (u, v, w, h) -> {
			int c = gold(Y_GOLD, 0.06).at(u, v, w, h);
			if (Math.abs(v - h * 0.3) < 0.07 || Math.abs(v - h * 0.7) < 0.07) c = mix(c, Y_GOLD[2], 0.7);
			return c;
		};
		box("Virole dorée", -1.42, -27.5, -1.42, 1.42, -25.5, 1.42).allShared("yoru_virole", collar);
		box("Virole dorée (pans)", -1.42, -27.5, -1.42, 1.42, -25.5, 1.42).rot(0, 45, 0).allShared("yoru_virole", collar);
		Paint pommel = (u, v, w, h) -> {
			double t = v / h, x = u / w;
			int c = mix(SAPHIR[1], SAPHIR[0], Math.max(0, 0.7 - Math.hypot(x - 0.35, t - 0.3) * 1.4));
			c = mix(c, SAPHIR[2], smooth(0.55, 1.0, t) * 0.8);
			if (Math.hypot(x - 0.3, t - 0.25) < 0.1) c = mix(c, hex(0xFFFFFF), 0.8);
			return c;
		};
		box("Pommeau saphir", -1.22, -29.4, -1.22, 1.22, -27.5, 1.22).allShared("yoru_pommeau", pommel);
		box("Pommeau saphir (pans)", -1.22, -29.4, -1.22, 1.22, -27.5, 1.22).rot(0, 45, 0).allShared("yoru_pommeau", pommel);
		box("Pommeau saphir (bout)", -0.8, -30.2, -0.8, 0.8, -29.3, 0.8).allShared("yoru_pommeau_bout", pommel);
		box("Pommeau saphir (bout, pans)", -0.8, -30.2, -0.8, 0.8, -29.3, 0.8).rot(0, 45, 0).allShared("yoru_pommeau_bout", pommel);
	}


	/**
	 * Découpage de la lame (t de 0 à 1) : n tranches plus serrées vers la pointe, puis chaque tranche est coupée en deux tant
	 * que la largeur y change de plus de 0,18 (pointe, kissaki : pas de marches d'escalier sur le tranchant).
	 */
	static double[] slices(java.util.function.DoubleUnaryOperator width, int n, double L) {
		List<Double> t = new ArrayList<>();
		for (int i = 0; i <= n; i++) t.add(tOf(i / (double) n));
		for (int pass = 0; pass < 5; pass++) {
			List<Double> r = new ArrayList<>();
			r.add(t.get(0));
			for (int i = 1; i < t.size(); i++) {
				double a = t.get(i - 1), b = t.get(i);
				if (Math.abs(width.applyAsDouble(a) - width.applyAsDouble(b)) > 0.18 && (b - a) * L > 0.25) r.add((a + b) / 2);
				r.add(b);
			}
			t = r;
		}
		double[] out = new double[t.size()];
		for (int i = 0; i < out.length; i++) out[i] = t.get(i);
		return out;
	}
	/** Répartition des tranches : plus serrées vers la pointe. */
	static double tOf(double x) { return 1 - Math.pow(1 - x, 1.35); }

	/** Dos de Yoru (côté -x) : droit près de la garde, puis se recourbe vers -x jusqu'à la pointe. */
	static double yoruSpine(double t) { return -1.7 - 11.5 * Math.pow(t, 2.6); }

	/** Largeur de Yoru : étroite à la garde, large aux trois quarts, le tranchant remonte en arc jusqu'à la pointe. */
	static double yoruWidth(double t) {
		final double W0 = 3.4, WM = 7.2, TM = 0.74;
		if (t <= TM) return W0 + (WM - W0) * Math.pow(Math.sin(Math.PI / 2 * t / TM), 1.4);
		double k = (t - TM) / (1 - TM);
		return WM * Math.sqrt(Math.max(0, 1 - k * k));
	}

	/** Lame noire de Yoru : reflets bleutés, biseau gris vers le tranchant (+x), fil clair. */
	static int yoruBlade(double u, double v, double w, double h, double fullW, double s) {
		double e = w - u;                       // distance au tranchant
		double bevel = Math.max(0.55, fullW * 0.2);
		int body = mix(hex(0x12141A), hex(0x1E2331), 0.35 + 0.4 * Math.sin(Math.PI * u / w * 0.8));
		body = mix(body, hex(0x2B3242), 0.25 * smooth(0.4, 0.0, Math.abs(u / w - 0.28)));
		body = grain(body, s * 0.25, u * 0.25, 0.18, 2);
		int c = body;
		if (e < bevel) c = mix(hex(0x3A414E), hex(0x6E7684), 1 - e / bevel);
		if (e < bevel && e > bevel - 0.08) c = mix(c, hex(0x0D0F14), 0.6);
		if (e < 0.16) c = hex(0xA7B0BC);
		if (u < 0.1) c = mix(c, hex(0x3A4252), 0.5);
		return c;
	}

	// =================================================================================================== YUBASHIRI

	static final int[] B_GOLD = {hex(0xDCCB7E), hex(0xA8994E), hex(0x5A4F22)};

	void yubashiri() {
		final double L = 64, BZ = 0.28;
		Paint brass = gold(B_GOLD, 0.08);

		// ---- lame : noire, hamon blanc ondulé le long du tranchant (+x), kissaki
		group = "Lame";
		double[] T = slices(MakeSwordModels::yubaWidth, 52, L);
		int N = T.length - 1;
		for (int i = 0; i < N; i++) {
			double ta = T[i], tb = T[i + 1], tm = (ta + tb) / 2;
			double[] A = {yubaSpine(ta), ta * L}, B = {yubaSpine(tb), tb * L};
			double dx = B[0] - A[0], dy = B[1] - A[1], len = Math.hypot(dx, dy);
			double wm = yubaWidth(tm);
			if (wm < 0.05) continue;
			double nx = dy / len, ny = -dx / len;
			double cx = (A[0] + B[0]) / 2 + nx * wm / 2, cy = (A[1] + B[1]) / 2 + ny * wm / 2;
			double half = len / 2 + (i == 0 ? 0.6 : 0.12);
			double s0 = ta * L, s1 = tb * L;
			final double fw = wm;
			Box b = cbox(String.format(Locale.ROOT, "Lame %02d", i + 1), cx, cy, 0, wm / 2, half, BZ - 0.01 * (i % 3));
			b.rot(0, 0, -Math.toDegrees(Math.atan2(dx, dy)));
			b.ns((u, v, w, h) -> yubaBlade(u, v, w, h, fw, s1 - v * (s1 - s0) / h));
			b.face("east", (u, v, w, h) -> grain(hex(0xE4E8EC), u, v, 0.06, 3));
			b.face("west", (u, v, w, h) -> grain(hex(0x2A2D33), u, v, 0.1, 4));
			if (i == N - 1) b.face("up", (u, v, w, h) -> hex(0xC9CED4));
		}

		// ---- habaki (laiton guilloché), seppa, tsuba en croix ajourée
		group = "Habaki et tsuba";
		Paint knurl = (u, v, w, h) -> {
			int c = brass.at(u, v, w, h);
			double a = ((u + v) / 0.32) % 1.0, b = ((u - v + 100) / 0.32) % 1.0;
			if (a < 0.2 || b < 0.2) c = mix(c, B_GOLD[2], 0.45);
			else if (a < 0.35 || b < 0.35) c = mix(c, B_GOLD[0], 0.3);
			return c;
		};
		Box hab = box("Habaki guilloché", -1.78, -0.2, -0.62, 1.78, 2.7, 0.62);
		hab.ns(knurl);
		hab.sides(brass);
		Paint seppa = gold(B_GOLD, 0.04);
		box("Seppa (lame)", -1.95, -0.35, -1.45, 1.95, -0.2, 1.45).all(seppa);
		box("Seppa (poignée)", -1.85, -1.45, -1.35, 1.85, -1.3, 1.35).all(seppa);
		// tsuba : plaque en croix (deux barres) ; ses grandes faces (haut / bas) portent les jours en demi-lune
		final double TA = 3.25, TB = 2.0;
		Paint tsubaFaceX = tsuba(brass, TA, TB, true);
		Paint tsubaFaceZ = tsuba(brass, TA, TB, false);
		Box tx = box("Tsuba (bras gauche-droite)", -TA, -1.3, -TB, TA, -0.35, TB);
		tx.face("up", tsubaFaceX).face("down", tsubaFaceX).face("north", brass).face("south", brass).face("east", brass).face("west", brass);
		Box tz = box("Tsuba (bras avant-arrière)", -TB, -1.28, -TA, TB, -0.37, TA);
		tz.face("up", tsubaFaceZ).face("down", tsubaFaceZ).face("north", brass).face("south", brass).face("east", brass).face("west", brass);

		// ---- poignée : tressage noir, fuchi, bague dorée, menuki, kashira
		group = "Poignée";
		Paint ito = (u, v, w, h) -> {
			double shade = 0.8 + 0.2 * Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)));
			double p = 0.5;
			double a = ((v + u) / p) % 1.0, b = ((v - u + 100) / p) % 1.0;
			boolean cellA = ((int) Math.floor((v + u) / p) + (int) Math.floor((v - u + 100) / p)) % 2 == 0;
			double ridge = cellA ? Math.sin(Math.PI * a) : Math.sin(Math.PI * b);
			int c = mix(hex(0x0E0F11), hex(0x3A3C42), 0.15 + 0.6 * ridge * ridge);
			return grain(mul(c, shade), u, v, 0.12, 8);
		};
		box("Tsuka tressée", -1.28, -25.6, -0.85, 1.28, -1.45, 0.85).allShared("yuba_tsuka", ito).no("up", "down");
		box("Tsuka tressée (arrondi)", -1.02, -25.6, -1.08, 1.02, -1.45, 1.08).allShared("yuba_tsuka", ito).no("up", "down");
		Paint ring = (u, v, w, h) -> {
			int c = brass.at(u, v, w, h);
			if (Math.abs(v - h / 2) < 0.06) c = mix(c, B_GOLD[2], 0.6);
			return c;
		};
		box("Fuchi", -1.4, -2.7, -0.98, 1.4, -1.45, 0.98).allShared("yuba_fuchi", ring);
		box("Fuchi (arrondi)", -1.14, -2.7, -1.2, 1.14, -1.45, 1.2).allShared("yuba_fuchi", ring);
		box("Bague dorée", -1.36, -9.3, -0.93, 1.36, -8.4, 0.93).allShared("yuba_bague", ring);
		box("Bague dorée (arrondi)", -1.1, -9.3, -1.16, 1.1, -8.4, 1.16).allShared("yuba_bague", ring);
		for (int side = 0; side < 2; side++) {
			boolean f = side == 0;
			double z = f ? 1.08 : -1.08;
			Box rv = box("Mekugi doré" + (f ? " (avant)" : " (arrière)"), -0.42, -15.2, z, 0.42, -14.36, z + (f ? 0.14 : -0.14));
			rv.face(f ? "south" : "north", setting(B_GOLD[0], B_GOLD[1], B_GOLD[2]));
			Box rv2 = box("Mekugi doré (dôme" + (f ? ", avant)" : ", arrière)"), -0.26, -15.04, z, 0.26, -14.52, z + (f ? 0.22 : -0.22));
			rv2.face(f ? "south" : "north", setting(B_GOLD[0], mix(B_GOLD[1], B_GOLD[0], 0.4), B_GOLD[1]));
		}
		Paint kashira = (u, v, w, h) -> {
			int c = brass.at(u, v, w, h);
			if (Math.abs(u - w / 2) < 0.32 && v > h * 0.45 && v < h - 0.15) c = mix(c, hex(0x1A1708), 0.8);
			return c;
		};
		Box ka = box("Kashira", -1.36, -27.4, -0.92, 1.36, -25.5, 0.92);
		ka.ns(kashira);
		ka.sides(brass);
		box("Kashira (arrondi)", -1.1, -27.4, -1.14, 1.1, -25.5, 1.14).all(brass);
		box("Kashira (bout)", -0.95, -27.75, -0.75, 0.95, -27.3, 0.75).all(brass);
	}

	/** Face de la tsuba : bord en relief, jours en demi-lune dans chaque bras, trou de soie au centre. */
	static Paint tsuba(Paint brass, double ta, double tb, boolean alongX) {
		return (u, v, w, h) -> {
			// coordonnées centrées : a le long du bras, b en travers
			double a = (alongX ? u - w / 2 : v - h / 2), b = (alongX ? v - h / 2 : u - w / 2);
			int c = brass.at(u, v, w, h);
			double edge = Math.min(Math.min(u, w - u), Math.min(v, h - v));
			if (edge < 0.22) c = mix(c, B_GOLD[0], 0.35);
			if (edge < 0.08) c = mix(c, B_GOLD[2], 0.7);
			// jours : demi-disque, côté plat vers le centre
			double ax = Math.abs(a), r = 0.62;
			if (ax > 2.05 && ax < 2.05 + r && Math.hypot(ax - 2.05, b) < r) return mix(hex(0x0B0A06), c, 0.12);
			if (ax > 2.0 && ax < 2.12 && Math.abs(b) < r + 0.1) c = mix(c, B_GOLD[2], 0.6);
			return c;
		};
	}

	static double yubaSpine(double t) { return -1.5 - 3.0 * Math.pow(t, 1.7); }

	static double yubaWidth(double t) {
		final double TK = 0.935;
		double base = 3.0 - 0.5 * t;
		if (t <= TK) return base;
		double k = (t - TK) / (1 - TK);
		return base * Math.sqrt(Math.max(0, 1 - k * k));
	}

	/** Lame de Yubashiri : acier noir, arête (shinogi), hamon blanc en festons le long du tranchant. */
	static int yubaBlade(double u, double v, double w, double h, double fullW, double s) {
		double e = w - u;
		double hamon = fullW * 0.27 + fullW * 0.16 * Math.abs(Math.sin(Math.PI * s / 2.05));
		int body = u < w * 0.36 ? hex(0x1B1D22) : hex(0x272A31);
		body = grain(body, s * 0.3, u * 0.3, 0.16, 2);
		if (Math.abs(u - w * 0.36) < 0.07) body = hex(0x41454E);
		int c = body;
		if (e < hamon + 0.07) {
			int white = mix(hex(0xB9BEC6), hex(0xE9ECEF), smooth(hamon, 0.0, e));
			white = grain(white, s * 0.5, u * 0.5, 0.08, 9);
			c = mix(body, white, smooth(hamon + 0.07, hamon - 0.05, e));
		}
		if (e < 0.12) c = hex(0xF6F8FA);
		return c;
	}

	// =================================================================================================== sabres de Zoro
	// Wado Ichimonji, Shisui, Sandai Kitetsu : même construction que Yubashiri (lame en tranches, habaki, seppa, tsuba,
	// tsuka tressée à deux pavés, fuchi, bague, menuki, kashira), avec les couleurs, le hamon et la garde de chaque sabre.

	interface BladePaint { int at(double u, double v, double w, double h, double fullW, double s); }
	interface XZPaint { int at(double x, double z); }

	static final int[] W_GOLD = {hex(0xE6D27C), hex(0xB79F45), hex(0x5C4C1C)};
	static final int[] S_GOLD = {hex(0xD4B468), hex(0xA88A52), hex(0x5F4E2F)};   // ors de la texture d'origine de Shisui
	static final int[] K_GOLD = {hex(0xF2C564), hex(0xC48F30), hex(0x5E3D10)};

	static double katanaWidth(double t, double w0, double w1) {
		final double TK = 0.935;
		double base = w0 + (w1 - w0) * t;
		if (t <= TK) return base;
		double k = (t - TK) / (1 - TK);
		return base * Math.sqrt(Math.max(0, 1 - k * k));
	}

	/** Lame de katana : dos côté -x (courbure sori vers -x), tranchant côté +x, kissaki arrondi. */
	void katanaBlade(double L, double sori, double w0, double w1, BladePaint bp, int edge, int spine, int tip) {
		final double BZ = 0.28;
		group = "Lame";
		double[] T = slices(t -> katanaWidth(t, w0, w1), 52, L);
		int N = T.length - 1;
		for (int i = 0; i < N; i++) {
			double ta = T[i], tb = T[i + 1], tm = (ta + tb) / 2;
			double[] A = {-w0 / 2 - sori * Math.pow(ta, 1.7), ta * L}, B = {-w0 / 2 - sori * Math.pow(tb, 1.7), tb * L};
			double dx = B[0] - A[0], dy = B[1] - A[1], len = Math.hypot(dx, dy);
			double wm = katanaWidth(tm, w0, w1);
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

	/** Habaki, seppa, tsuka (deux pavés), fuchi, bague, menuki (une face de chaque côté), kashira : cotes de Yubashiri. */
	void katanaMounts(String nom, int[] g, Paint habakiFace, Paint itoFlat, Paint itoSide, Paint menuki, double menukiR) {
		katanaMounts(nom, g, habakiFace, itoFlat, itoSide, menuki, menukiR, true, 1.95, 1.45);
	}

	/** Même chose ; menuki null : pas de menuki ; band : bague dorée au tiers de la tsuka ; seppa : demi-tailles du seppa côté lame. */
	void katanaMounts(String nom, int[] g, Paint habakiFace, Paint itoFlat, Paint itoSide, Paint menuki, double menukiR, boolean band,
			double seppaX, double seppaZ) {
		Paint brass = gold(g, 0.08);
		group = "Habaki et tsuba";
		Box hab = box("Habaki", -1.78, -0.2, -0.62, 1.78, 2.7, 0.62);
		hab.ns(habakiFace);
		hab.sides(brass);
		Paint seppa = gold(g, 0.04);
		box("Seppa (lame)", -seppaX, -0.35, -seppaZ, seppaX, -0.2, seppaZ).all(seppa);
		box("Seppa (poignée)", -seppaX + 0.1, -1.45, -seppaZ + 0.1, seppaX - 0.1, -1.3, seppaZ - 0.1).all(seppa);

		group = "Poignée";
		box("Tsuka tressée", -1.28, -25.6, -0.85, 1.28, -1.45, 0.85)
				.sharedFaces(nom + "_tsuka", itoFlat, "north", "south").sharedFaces(nom + "_tsuka_cote", itoSide, "east", "west");
		box("Tsuka tressée (arrondi)", -1.02, -25.6, -1.08, 1.02, -1.45, 1.08)
				.sharedFaces(nom + "_tsuka", itoFlat, "north", "south").sharedFaces(nom + "_tsuka_cote", itoSide, "east", "west");
		Paint ring = (u, v, w, h) -> {
			int c = brass.at(u, v, w, h);
			if (Math.abs(v - h / 2) < 0.06) c = mix(c, g[2], 0.6);
			return c;
		};
		box("Fuchi", -1.4, -2.7, -0.98, 1.4, -1.45, 0.98).allShared(nom + "_fuchi", ring);
		box("Fuchi (arrondi)", -1.14, -2.7, -1.2, 1.14, -1.45, 1.2).allShared(nom + "_fuchi", ring);
		if (band) {
			box("Bague dorée", -1.36, -9.3, -0.93, 1.36, -8.4, 0.93).allShared(nom + "_bague", ring);
			box("Bague dorée (arrondi)", -1.1, -9.3, -1.16, 1.1, -8.4, 1.16).allShared(nom + "_bague", ring);
		}
		for (int side = 0; side < 2 && menuki != null; side++) {
			boolean f = side == 0;
			double z = f ? 1.08 : -1.08, yc = -14.78;
			String sf = f ? " (avant)" : " (arrière)";
			box("Menuki" + sf, -menukiR, yc - menukiR, z, menukiR, yc + menukiR, z + (f ? 0.14 : -0.14))
					.face(f ? "south" : "north", menuki);
			double r2 = Math.min(0.26, menukiR * 0.4);
			box("Menuki (cœur" + (f ? ", avant)" : ", arrière)"), -r2, yc - r2, z, r2, yc + r2, z + (f ? 0.22 : -0.22))
					.face(f ? "south" : "north", setting(g[0], mix(g[1], g[0], 0.4), g[1]));
		}
		Paint kashira = (u, v, w, h) -> {
			int c = brass.at(u, v, w, h);
			if (Math.abs(u - w / 2) < 0.32 && v > h * 0.45 && v < h - 0.15) c = mix(c, hex(0x1A1708), 0.8);
			return c;
		};
		Box ka = box("Kashira", -1.36, -27.4, -0.92, 1.36, -25.5, 0.92);
		ka.ns(kashira);
		ka.sides(brass);
		box("Kashira (arrondi)", -1.1, -27.4, -1.14, 1.1, -25.5, 1.14).all(brass);
		box("Kashira (bout)", -0.95, -27.75, -0.75, 0.95, -27.3, 0.75).all(brass);
	}

	/**
	 * Tsuba à contour quelconque (polygone x, z, autour de l'axe de la lame) : murets le long du contour (pavés tournés
	 * autour de y, ce qui donne la vraie silhouette vue de côté) et plaque intérieure dont les faces haut / bas sont
	 * découpées par transparence.
	 */
	void tsubaPlate(String name, double[] poly, Paint wall, XZPaint top) {
		group = "Habaki et tsuba";
		int n = poly.length / 2;
		final double y0 = -1.3, y1 = -0.35, T = 0.28;
		for (int i = 0; i < n; i++) {
			double ax = poly[2 * i], az = poly[2 * i + 1], bx = poly[2 * ((i + 1) % n)], bz = poly[2 * ((i + 1) % n) + 1];
			double dx = bx - ax, dz = bz - az, l = Math.hypot(dx, dz);
			if (l < 1e-6) continue;
			double mx = (ax + bx) / 2, mz = (az + bz) / 2;
			double nx = dz / l, nz = -dx / l;
			if (nx * mx + nz * mz < 0) { nx = -nx; nz = -nz; }            // normale vers l'extérieur
			Box b = cbox(String.format(Locale.ROOT, "%s - bord %02d", name, i + 1), mx - nx * T / 2, (y0 + y1) / 2, mz - nz * T / 2,
					l / 2 + 0.05, (y1 - y0) / 2, T / 2);
			b.rot(0, Math.toDegrees(Math.atan2(-dz, dx)), 0);
			b.allShared(name + "_bord", wall);
		}
		double x0 = 1e9, x1 = -1e9, z0 = 1e9, z1 = -1e9;
		for (int i = 0; i < n; i++) {
			x0 = Math.min(x0, poly[2 * i]); x1 = Math.max(x1, poly[2 * i]);
			z0 = Math.min(z0, poly[2 * i + 1]); z1 = Math.max(z1, poly[2 * i + 1]);
		}
		final double fx0 = x0, fz0 = z0, fz1 = z1;
		Box p = box(name + " - plaque", x0, y0 + 0.05, z0, x1, y1 - 0.05, z1);
		p.face("up", (u, v, w, h) -> inside(poly, fx0 + u, fz0 + v) ? top.at(fx0 + u, fz0 + v) : CLEAR);
		p.face("down", (u, v, w, h) -> inside(poly, fx0 + u, fz1 - v) ? top.at(fx0 + u, fz1 - v) : CLEAR);
	}

	static boolean inside(double[] poly, double x, double z) {
		boolean in = false;
		int n = poly.length / 2;
		for (int i = 0, j = n - 1; i < n; j = i++) {
			double xi = poly[2 * i], zi = poly[2 * i + 1], xj = poly[2 * j], zj = poly[2 * j + 1];
			if ((zi > z) != (zj > z) && x < (xj - xi) * (z - zi) / (zj - zi) + xi) in = !in;
		}
		return in;
	}

	/** Distance au contour fermé. */
	static double edgeDist(double[] poly, double x, double z) {
		double[] closed = Arrays.copyOf(poly, poly.length + 2);
		closed[poly.length] = poly[0];
		closed[poly.length + 1] = poly[1];
		return dist(closed, x, z);
	}

	static double[] circle(double r, int n) {
		double[] p = new double[2 * n];
		for (int i = 0; i < n; i++) {
			double a = 2 * Math.PI * (i + 0.5) / n;
			p[2 * i] = r * Math.cos(a);
			p[2 * i + 1] = r * Math.sin(a);
		}
		return p;
	}

	/** Tressage hishigami : losanges (peau de raie ou laque) dans des fenêtres entre les croisements du cordon. */
	static Paint hishigami(int ito, int itoLight, int dia, int diaLight, double P) {
		return (u, v, w, h) -> {
			double shade = 0.8 + 0.2 * Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)));
			double cv = (Math.floor(v / P) + 0.5) * P;
			double du = Math.abs(u - w / 2) / (w * 0.36), dv = Math.abs(v - cv) / (P * 0.42);
			double q = du + dv;
			if (q < 1) {
				int c = dia;
				if (hash((int) Math.floor(u * 9), (int) Math.floor(v * 9), 21) > 0.82) c = mix(c, diaLight, 0.6);
				c = mix(c, mix(dia, hex(0x000000), 0.5), smooth(0.7, 1.0, q) * 0.7);
				return mul(c, shade);
			}
			double a = ((v + u) / 0.3) % 1.0, b = ((v - u + 100) / 0.3) % 1.0;
			boolean first = (v > cv) ^ (u > w / 2);
			double ridge = first ? Math.sin(Math.PI * a) : Math.sin(Math.PI * b);
			int c = mix(mul(ito, 0.55), itoLight, 0.25 + 0.65 * ridge * ridge);
			if (q < 1.12) c = mix(c, mul(ito, 0.4), 0.55);
			return grain(mul(c, shade), u, v, 0.1, 8);
		};
	}

	/** Cordon seul (côtés étroits de la tsuka). */
	static Paint itoOnly(int ito, int itoLight) {
		return (u, v, w, h) -> {
			double a = ((v + u) / 0.3) % 1.0, b = ((v - u + 100) / 0.3) % 1.0;
			boolean first = ((int) Math.floor(v / 0.55)) % 2 == 0;
			double ridge = first ? Math.sin(Math.PI * a) : Math.sin(Math.PI * b);
			return grain(mix(mul(ito, 0.55), itoLight, 0.25 + 0.65 * ridge * ridge), u, v, 0.1, 8);
		};
	}

	// ---------------------------------------------------------------------------------------------- Wado Ichimonji

	void wado() {
		int[] g = W_GOLD;
		katanaBlade(64, 3.4, 3.0, 2.45, MakeSwordModels::wadoBlade, hex(0xEEF1F4), hex(0x4E545C), hex(0xD9DDE2));
		Paint brass = gold(g, 0.08);
		Paint habaki = (u, v, w, h) -> {
			int c = brass.at(u, v, w, h);
			double a = ((u * 0.55 + v) / 0.42) % 1.0;
			if (a < 0.14) c = mix(c, g[2], 0.45);
			else if (a < 0.26) c = mix(c, g[0], 0.3);
			return c;
		};
		// tsuba ronde : bord doré, bande sombre à rayons dorés, cœur doré
		final double R = 3.05;
		Paint flat = gold(g, 0.0);
		tsubaPlate("Tsuba ronde", circle(R, 36), gold(g, 0.0), (x, z) -> {
			double r = Math.hypot(x, z), ang = Math.atan2(z, x);
			int c = flat.at(x + 4, z + 4, 8, 8);
			if (r > R - 0.5) return r > R - 0.12 ? mix(c, g[2], 0.6) : mix(c, g[0], 0.35);
			if (r > R - 0.62) return mix(c, g[2], 0.7);
			if (r > 1.6) {
				int dark = grain(hex(0x24231C), x, z, 0.25, 12);
				double f = ((ang / (2 * Math.PI) * 16) % 1.0 + 1) % 1.0;
				if (Math.abs(f - 0.5) * 2 * Math.PI / 16 * r > Math.PI / 16 * r - 0.07) return mix(dark, g[1], 0.8);
				return dark;
			}
			if (r > 1.45) return mix(c, g[2], 0.7);
			if (Math.abs(r - 1.1) < 0.05) return mix(c, g[2], 0.5);
			return c;
		});
		katanaMounts("wado", g, habaki, hishigami(hex(0xF1EFE8), hex(0xFFFFFF), hex(0x141416), hex(0x3A3A40), 1.15),
				itoOnly(hex(0xF1EFE8), hex(0xFFFFFF)), setting(g[0], g[1], g[2]), 0.42);
	}

	/** Lame de la Wado : acier poli clair, arête brillante, hamon droit (suguha) blanc à peine ondulé. */
	static int wadoBlade(double u, double v, double w, double h, double fullW, double s) {
		double e = w - u, ridge = w * 0.36;
		double hamon = fullW * 0.24 + fullW * 0.035 * Math.sin(s * 0.8) + fullW * 0.02 * Math.sin(s * 2.3 + 1);
		int body = u < ridge ? mix(hex(0x5E646D), hex(0x7A808A), u / ridge)
				: mix(hex(0x9AA0A9), hex(0xBCC1C8), (u - ridge) / Math.max(0.01, w - ridge));
		body = grain(body, s * 0.3, u * 0.3, 0.08, 2);
		if (Math.abs(u - ridge) < 0.06) body = hex(0xDDE1E6);
		int c = body;
		if (e < hamon + 0.07) c = mix(body, mix(hex(0xD8DCE1), hex(0xF2F4F6), smooth(hamon, 0, e)), smooth(hamon + 0.07, hamon - 0.05, e));
		if (e < 0.1) c = hex(0xFAFBFC);
		if (u < 0.09) c = hex(0x4E545C);
		return c;
	}

	// ---------------------------------------------------------------------------------------------- Shisui

	/**
	 * Shisui, d'après le modèle d'origine du mod : lame noire bleutée, bande rouge à dents sur le DOS (côté concave, à
	 * l'opposé du tranchant), rainure en pointillés, biseau gris côté tranchant ; tsuba dorée octogonale en gradins, percée
	 * de quatre jours autour du centre (barres sombres dans les bras gauche et droit) ; tsuka noire à losanges blancs en
	 * relief séparés par des anneaux bleu nuit, sans bague ni menuki.
	 */
	void shisui() {
		int[] g = S_GOLD;
		katanaBlade(66, 2.8, 3.2, 2.6, MakeSwordModels::shisuiBlade, hex(0x8E8C9C), hex(0x40384E), hex(0x5A5568));
		Paint brass = gold(g, 0.08);
		Paint habaki = (u, v, w, h) -> {
			int c = brass.at(u, v, w, h);
			if (Math.abs(v - 0.35) < 0.06 || Math.abs(v - (h - 0.35)) < 0.06) c = mix(c, g[2], 0.6);
			return c;
		};
		// tsuba : bras en gradins (bras gauche-droite un peu plus longs), épaulements aux diagonales, quatre jours
		final double K = 1.25;
		final double AX = 3.35 * K, AZ = 3.05 * K, TW = 0.9 * K, SH = 2.55 * K, CH = 0.3 * K;
		double[] tsuba = {
				AX, -TW, AX, TW, SH, TW, SH, SH - CH, SH - CH, SH, TW, SH, TW, AZ, -TW, AZ, -TW, SH, -SH + CH, SH, -SH, SH - CH,
				-SH, TW, -AX, TW, -AX, -TW, -SH, -TW, -SH, -SH + CH, -SH + CH, -SH, -TW, -SH, -TW, -AZ, TW, -AZ, TW, -SH,
				SH - CH, -SH, SH, -SH + CH, SH, -TW};
		final double W0 = 1.22 * K, W1 = 1.95 * K, WT = 0.75 * K;      // jours : de W0 à W1 depuis l'axe, demi-largeur WT
		final double B0 = 2.13 * K, B1 = 2.55 * K, BT = 0.65 * K;      // barres sombres (bras gauche et droit)
		Paint flat = gold(g, 0.0);
		tsubaPlate("Tsuba octogonale", tsuba, gold(g, 0.0), (x, z) -> {
			double ax = Math.abs(x), az = Math.abs(z);
			boolean win = (ax > W0 && ax < W1 && az < WT) || (az > W0 && az < W1 && ax < WT);
			if (win) return CLEAR;
			double d = edgeDist(tsuba, x, z);
			int c = flat.at(x + 5, z + 5, 10, 10);
			if (ax > B0 && ax < B1 && az < BT) return grain(g[2], x, z, 0.2, 15);
			double dw = Math.min(Math.max(Math.abs(ax - (W0 + W1) / 2) - (W1 - W0) / 2, az - WT),
					Math.max(Math.abs(az - (W0 + W1) / 2) - (W1 - W0) / 2, ax - WT));
			if (d < 0.1 || (dw > 0 && dw < 0.1)) return mix(c, g[2], 0.65);       // filet sombre au bord et autour des jours
			if (d < 0.26) return mix(c, g[0], 0.3);
			return c;
		});
		// parois des jours (vues à travers) et barres sombres en relief
		for (int qd = 0; qd < 4; qd++) {
			double cs = Math.cos(qd * Math.PI / 2), sn = Math.sin(qd * Math.PI / 2);
			double mid = (W0 + W1) / 2, half = (W1 - W0) / 2;
			Paint wall = gold(g, 0.0);
			// parois radiales (côtés du jour) puis tangentielles (fond et entrée)
			for (int sgn = -1; sgn <= 1; sgn += 2) {
				double px = mid * cs - sgn * WT * sn, pz = mid * sn + sgn * WT * cs;
				cbox("Tsuba - paroi de jour " + (qd + 1) + (sgn < 0 ? "a" : "b"), px, -0.825, pz, half * Math.abs(cs) + 0.03 * Math.abs(sn),
						0.4, half * Math.abs(sn) + 0.03 * Math.abs(cs)).allShared("shisui_paroi", wall);
				double qx = (mid + sgn * half) * cs, qz = (mid + sgn * half) * sn;
				cbox("Tsuba - paroi de jour " + (qd + 1) + (sgn < 0 ? "c" : "d"), qx, -0.825, qz, WT * Math.abs(sn) + 0.03 * Math.abs(cs),
						0.4, WT * Math.abs(cs) + 0.03 * Math.abs(sn)).allShared("shisui_paroi", wall);
			}
		}
		for (int sgn = -1; sgn <= 1; sgn += 2)
			box("Tsuba - barre sombre " + (sgn < 0 ? "gauche" : "droite"), sgn * B0, -1.34, -BT, sgn * B1, -0.31, BT)
					.allShared("shisui_barre", (u, v, w, h) -> grain(g[2], u, v, 0.2, 15));

		// tsuka : fond noir, losanges blancs en relief (avant et arrière), anneaux bleu nuit entre les losanges
		katanaMounts("shisui", g, habaki, itoOnly(hex(0x1E1E23), hex(0x34343C)), itoOnly(hex(0x17171D), hex(0x2C2C34)), null, 0, false,
				1.55, 1.2);
		group = "Poignée";
		final double Y0 = -25.1, Y1 = -3.2;
		final int ND = 15;
		double step = (Y1 - Y0) / ND, dh = step / 2 / Math.sqrt(2) * 1.02;   // carré tourné de 45° : pointe contre pointe
		Paint dia = (u, v, w, h) -> {
			// carré vu tourné de 45° : la diagonale haut-gauche est éclairée, la bas-droite ombrée
			int c = hex(0xF0F0F0);
			if (u + v > w * 1.1) c = hex(0xC3C3C9);
			if (Math.min(Math.min(u, w - u), Math.min(v, h - v)) < 0.06) c = hex(0x8E8E98);
			return c;
		};
		Paint ringP = (u, v, w, h) -> grain(hex(0x221F29), u, v, 0.15, 16);
		for (int i = 0; i < ND; i++) {
			double yc = Y0 + (i + 0.5) * step;
			for (int side = 0; side < 2; side++) {
				boolean f = side == 0;
				double z = f ? 1.08 : -1.08;
				box("Losange blanc " + (i + 1) + (f ? " (avant)" : " (arrière)"), -dh, yc - dh, z, dh, yc + dh, z + (f ? 0.07 : -0.07))
						.rot(0, 0, 45).origin(0, yc, z).face(f ? "south" : "north", dia)
						.sharedFaces("shisui_losange_bord", (u, v, w, h) -> hex(0xC3C3C9), "east", "west", "up", "down");
			}
			if (i > 0) {
				double yr = Y0 + i * step;
				box("Anneau bleu nuit " + i, -1.31, yr - 0.08, -0.88, 1.31, yr + 0.08, 0.88).allShared("shisui_anneau", ringP);
				box("Anneau bleu nuit " + i + " (arrondi)", -1.05, yr - 0.08, -1.12, 1.05, yr + 0.08, 1.12).allShared("shisui_anneau", ringP);
			}
		}
	}

	/** Lame de Shisui (dos côté u = 0) : filet violet, filet et bande rouges à dents tournées vers le plat, rainure en pointillés, biseau gris. */
	static int shisuiBlade(double u, double v, double w, double h, double fullW, double s) {
		double k = s / 5.2;
		int idx = (int) Math.floor(k);
		double fr = k - idx;
		double tooth = fr < 0.62 ? fr / 0.62 : (1 - fr) / 0.38;           // dent dissymétrique, pointe vers le plat
		double amp = 0.75 + 0.25 * hash(idx, 0, 31);
		double red = fullW * 0.2 + fullW * 0.14 * tooth * amp + fullW * 0.015 * Math.sin(s * 7.3);
		int body = grain(mix(hex(0x1E2030), hex(0x272A3C), 0.5 + 0.5 * Math.sin(Math.PI * u / w)), s * 0.3, u * 0.3, 0.14, 2);
		double groove = w * 0.62;
		if (Math.abs(u - groove) < 0.08 && ((s / 2.4) % 1.0 + 1) % 1.0 < 0.62) body = hex(0x443D5F);
		int c = body;
		if (u < red + 0.05) c = mix(body, mix(hex(0x982A42), hex(0xA92E48), u / Math.max(0.01, red)), smooth(red + 0.05, red - 0.04, u));
		if (u < 0.2) c = hex(0xB93049);
		if (u < 0.08) c = hex(0x40384E);
		double e = w - u, bev = fullW * 0.17;
		if (e < bev) c = mix(hex(0x585665), hex(0x8A8496), 1 - e / bev);
		if (e < 0.07) c = hex(0xB9B6C4);
		return c;
	}

	// ---------------------------------------------------------------------------------------------- Sandai Kitetsu

	void kitetsu() {
		int[] g = K_GOLD;
		katanaBlade(64, 3.0, 3.0, 2.5, MakeSwordModels::kitetsuBlade, hex(0xE6E9EC), hex(0x26282E), hex(0xC6CBD0));
		Paint brass = gold(g, 0.08);
		Paint habaki = (u, v, w, h) -> {
			int c = brass.at(u, v, w, h);
			double a = (v / 0.3) % 1.0;
			if (a < 0.28) c = mix(c, g[2], 0.55);
			else if (a < 0.45) c = mix(c, g[0], 0.35);
			return c;
		};
		// tsuba à quatre lobes (mokko) : bord doré, laque rouge à volutes noires dans les lobes, cœur doré
		double[] mokko = new double[2 * 64];
		for (int i = 0; i < 64; i++) {
			double a = 2 * Math.PI * (i + 0.5) / 64, dx = Math.cos(a), dz = Math.sin(a), r = 1.9;
			for (int k = 0; k < 4; k++) {
				double cx = 1.7 * Math.cos(k * Math.PI / 2), cz = 1.7 * Math.sin(k * Math.PI / 2), R = 1.55;
				double b = dx * cx + dz * cz, disc = b * b - (cx * cx + cz * cz) + R * R;
				if (disc >= 0) r = Math.max(r, b + Math.sqrt(disc));
			}
			mokko[2 * i] = r * dx;
			mokko[2 * i + 1] = r * dz;
		}
		Paint flat = gold(g, 0.0);
		tsubaPlate("Tsuba mokko", mokko, gold(g, 0.0), (x, z) -> {
			double d = edgeDist(mokko, x, z), r = Math.hypot(x, z);
			int c = flat.at(x + 4, z + 4, 8, 8);
			if (d < 0.1) return mix(c, g[2], 0.6);
			if (d < 0.3) return mix(c, g[0], 0.3);
			if (d < 0.38) return mix(c, g[2], 0.6);
			if (r > 2.05) {
				int lac = grain(hex(0x7E1A24), x, z, 0.22, 14);
				// volute noire au centre de chaque lobe
				double ang = Math.atan2(z, x), lobe = Math.round(ang / (Math.PI / 2)) * (Math.PI / 2);
				double lx = 1.75 * Math.cos(lobe), lz = 1.75 * Math.sin(lobe);
				double rr = Math.hypot(x - lx, z - lz);
				if (Math.abs(rr - 0.55) < 0.09 && Math.cos(Math.atan2(z - lz, x - lx) - lobe) > -0.3) return hex(0x140C0C);
				return lac;
			}
			if (r > 1.92) return mix(c, g[2], 0.6);
			return c;
		});
		katanaMounts("kitetsu", g, habaki, hishigami(hex(0x16151A), hex(0x3A3840), hex(0xA8222C), hex(0xD8606A), 1.15),
				itoOnly(hex(0x16151A), hex(0x3A3840)), setting(g[0], g[1], g[2]), 0.42);
	}

	/** Lame du Kitetsu : noire, hamon gris argent en vagues irrégulières (notare-midare). */
	static int kitetsuBlade(double u, double v, double w, double h, double fullW, double s) {
		double e = w - u, ridge = w * 0.36;
		double hamon = fullW * 0.22 + fullW * 0.12 * (0.5 + 0.5 * Math.sin(2 * Math.PI * s / 2.7))
				+ fullW * 0.05 * Math.sin(2 * Math.PI * s / 0.95 + 1.7);
		int body = u < ridge ? hex(0x14151A) : hex(0x202228);
		body = grain(body, s * 0.3, u * 0.3, 0.16, 2);
		if (Math.abs(u - ridge) < 0.06) body = hex(0x3C3F47);
		int c = body;
		if (e < hamon + 0.07) c = mix(body, mix(hex(0x8F959D), hex(0xD3D7DC), smooth(hamon, 0, e)), smooth(hamon + 0.07, hamon - 0.05, e));
		if (e < 0.1) c = hex(0xEDEFF2);
		return c;
	}

	// ---------------------------------------------------------------------------------------------- Enma

	static final int[] E_GOLD = {hex(0xFFE58A), hex(0xD8A83A), hex(0x6A4810)};

	/**
	 * Enma, le sabre d'Oden puis de Zoro, d'après les répliques : lame noire, flammes violettes qui montent du tranchant ;
	 * grande tsuba dorée à quatre lobes ronds, chacun percé d'un jour rond ; tsuka tressée violette, fuchi, doubles bagues
	 * dorées et kashira dorés, menuki en fleur dorée (blason des Kozuki), seppa en cordon tordu.
	 */
	void enma() {
		int[] g = E_GOLD;
		katanaBlade(66, 3.3, 3.1, 2.5, MakeSwordModels::enmaBlade, hex(0xD8C4F5), hex(0x16121D), hex(0xB492E6));
		Paint brass = gold(g, 0.08);
		Paint habaki = (u, v, w, h) -> {
			int c = brass.at(u, v, w, h);
			if (Math.abs(v - 0.4) < 0.06 || Math.abs(v - (h - 0.4)) < 0.06) c = mix(c, g[2], 0.55);
			return c;
		};
		// tsuba : quatre lobes ronds (le long de x et de z) réunis par un disque central, un jour rond dans chaque lobe
		final double LD = 2.3, LR = 1.55, CR = 2.0, HD = 2.55, HR = 0.42;
		double[] lobes = new double[2 * 96];
		for (int i = 0; i < 96; i++) {
			double a = 2 * Math.PI * (i + 0.5) / 96, dx = Math.cos(a), dz = Math.sin(a), r = CR;
			for (int k = 0; k < 4; k++) {
				double cx = LD * Math.cos(k * Math.PI / 2), cz = LD * Math.sin(k * Math.PI / 2);
				double b = dx * cx + dz * cz, disc = b * b - (cx * cx + cz * cz) + LR * LR;
				if (disc >= 0) r = Math.max(r, b + Math.sqrt(disc));
			}
			lobes[2 * i] = r * dx;
			lobes[2 * i + 1] = r * dz;
		}
		Paint flat = gold(g, 0.0);
		tsubaPlate("Tsuba à quatre lobes", lobes, gold(g, 0.0), (x, z) -> {
			double ang = Math.atan2(z, x), lobe = Math.round(ang / (Math.PI / 2)) * (Math.PI / 2);
			double hx = HD * Math.cos(lobe), hz = HD * Math.sin(lobe), rh = Math.hypot(x - hx, z - hz);
			if (rh < HR) return CLEAR;                                            // jour rond
			double d = edgeDist(lobes, x, z);
			// or poli bombé : reflet clair sur chaque lobe, plus sombre vers le centre
			double lx = LD * Math.cos(lobe), lz = LD * Math.sin(lobe);
			double hl = Math.hypot(x - lx + 0.45, z - lz + 0.45) / LR;
			int c = mix(g[1], g[0], Math.max(0, 0.85 - hl) * 0.9);
			c = grain(c, x * 0.5, z * 0.5, 0.06, 13);
			if (d < 0.1) return mix(c, g[2], 0.65);                               // filet sombre au bord
			if (d < 0.3) return mix(c, g[0], 0.4);                                // bord relevé brillant
			if (rh < HR + 0.1) return mix(c, g[2], 0.7);                          // filet autour du jour
			if (rh < HR + 0.24) return mix(c, g[0], 0.35);
			double r = Math.hypot(x, z);
			if (Math.abs(r - 1.55) < 0.05) return mix(c, g[2], 0.45);             // cercle gravé autour du seppa
			return c;
		});
		// parois des jours ronds (vues à travers)
		for (int k = 0; k < 4; k++) {
			double hx = HD * Math.cos(k * Math.PI / 2), hz = HD * Math.sin(k * Math.PI / 2);
			int n = 10;
			for (int i = 0; i < n; i++) {
				double a0 = 2 * Math.PI * i / n, a1 = 2 * Math.PI * (i + 1) / n, am = (a0 + a1) / 2;
				double l = 2 * HR * Math.sin(Math.PI / n);
				double mx = hx + HR * Math.cos(am), mz = hz + HR * Math.sin(am);
				cbox(String.format(Locale.ROOT, "Tsuba - paroi du jour %d.%02d", k + 1, i + 1), mx, -0.825, mz, l / 2 + 0.02, 0.4, 0.03)
						.rot(0, Math.toDegrees(Math.atan2(-Math.cos(am), -Math.sin(am))), 0)   // le long de la tangente
						.allShared("enma_paroi", (u, v, w, h) -> grain(mix(g[1], g[2], 0.45), u, v, 0.15, 17));
			}
		}

		// tsuka : tressage violet, fleur dorée des Kozuki
		Paint flower = (u, v, w, h) -> {
			double cx = w / 2, cy = h / 2, r = Math.min(w, h) / 2;
			double x = (u - cx) / r, y = (v - cy) / r;
			for (int i = 0; i < 8; i++) {
				double a = i * Math.PI / 4;
				double px = 0.62 * Math.cos(a), py = 0.62 * Math.sin(a), d = Math.hypot(x - px, y - py);
				if (d < 0.3) return mix(g[0], g[2], smooth(0.05, 0.3, Math.hypot(x - px + 0.1, y - py + 0.1)) * 0.8);
			}
			return CLEAR;
		};
		katanaMounts("enma", g, habaki, hishigami(hex(0x6E2E96), hex(0xA35FD0), hex(0x3A1752), hex(0x5C2C7E), 1.15),
				itoOnly(hex(0x6E2E96), hex(0xA35FD0)), flower, 0.78);
		group = "Poignée";
		Paint ring = (u, v, w, h) -> {
			int c = brass.at(u, v, w, h);
			if (Math.abs(v - h / 2) < 0.06) c = mix(c, g[2], 0.6);
			return c;
		};
		// bagues doublées (au tiers de la tsuka et sous la kashira)
		for (double[] r : new double[][] {{-10.3, -9.4}, {-24.6, -23.7}, {-25.6, -24.7}}) {
			box(String.format(Locale.ROOT, "Bague dorée %.1f", r[0]), -1.36, r[0], -0.93, 1.36, r[1], 0.93).allShared("enma_bague", ring);
			box(String.format(Locale.ROOT, "Bague dorée %.1f (arrondi)", r[0]), -1.1, r[0], -1.16, 1.1, r[1], 1.16).allShared("enma_bague", ring);
		}
		// seppa en cordon doré tordu, entre la tsuba et le fuchi
		Paint rope = (u, v, w, h) -> {
			double a = ((u * 1.1 + v * 2.2) / 0.36) % 1.0;
			int c = mix(g[1], g[0], 0.5 + 0.5 * Math.sin(Math.PI * a));
			if (a < 0.12) c = mix(c, g[2], 0.6);
			return grain(c, u, v, 0.08, 18);
		};
		box("Cordon tordu", -1.5, -1.62, -1.08, 1.5, -1.3, 1.08).allShared("enma_cordon", rope);
		box("Cordon tordu (arrondi)", -1.24, -1.62, -1.32, 1.24, -1.3, 1.32).allShared("enma_cordon", rope);
	}

	/**
	 * Lame d'Enma (dos côté u = 0, tranchant côté u = w) : acier noir, arête discrète, flammes violettes qui montent du
	 * tranchant vers le dos (langues pointues penchées vers la pointe), liseré lilas sur le fil.
	 */
	static int enmaBlade(double u, double v, double w, double h, double fullW, double s) {
		double e = w - u, ridge = w * 0.34;
		double sl = s + e * 0.7;                                              // flammes penchées vers la pointe
		double k = sl / 1.9;
		int idx = (int) Math.floor(k);
		double fr = k - idx;
		double tongue = Math.pow(Math.max(0, 1 - Math.abs(2 * fr - 1)), 1.8) * (0.5 + 0.5 * hash(idx, 3, 41));
		double k2 = sl / 0.83 + 0.4;
		double fr2 = k2 - Math.floor(k2);
		double small = Math.pow(Math.max(0, 1 - Math.abs(2 * fr2 - 1)), 2.6) * 0.5;
		double flame = Math.max(tongue, small);
		double bound = fullW * (0.3 + 0.42 * flame);
		int body = u < ridge ? hex(0x120F17) : hex(0x1A1621);
		body = grain(body, s * 0.3, u * 0.3, 0.16, 2);
		if (Math.abs(u - ridge) < 0.06) body = hex(0x2E2738);
		int c = body;
		if (e < bound + 0.06) {
			double t = Math.max(0, Math.min(1, e / Math.max(0.01, bound)));
			int purple = t > 0.55 ? mix(hex(0x8A4CD6), hex(0x4E2288), (t - 0.55) / 0.45) : mix(hex(0xC9A2F6), hex(0x8A4CD6), t / 0.55);
			purple = grain(purple, s * 0.5, u * 0.5, 0.1, 9);
			c = mix(body, purple, smooth(bound + 0.06, bound - 0.04, e));
		}
		if (e < 0.1) c = hex(0xEBDDFF);
		if (u < 0.09) c = hex(0x2B2433);
		return c;
	}

	// ---------------------------------------------------------------------------------------------- Ame no Habakiri

	static final int[] A_GOLD = {hex(0xE4C77E), hex(0xB18F48), hex(0x5A4419)};

	/**
	 * Ame no Habakiri, l'autre sabre de Kozuki Oden, d'après les répliques : lame noire, flammes rouges, bande grise en
	 * nuages le long du tranchant ; tsuba en bronze doré à trois lobes ronds gravés d'un cercle ; tsuka laquée blanche à deux
	 * bagues violettes et rivets dorés ; fuchi et kashira dorés (spirale gravée).
	 */
	void ameNoHabakiri() {
		int[] g = A_GOLD;
		katanaBlade(66, 3.2, 3.1, 2.5, MakeSwordModels::ameBlade, hex(0xE2DFDB), hex(0x151316), hex(0xC9C5C0));
		Paint brass = gold(g, 0.08);
		Paint habaki = (u, v, w, h) -> {
			int c = brass.at(u, v, w, h);
			double a = ((u * 0.55 + v) / 0.42) % 1.0;
			if (a < 0.14) c = mix(c, g[2], 0.4);
			return c;
		};
		// tsuba : trois lobes ronds (un côté tranchant, deux côté dos) réunis par un disque, cercle gravé et bouton au centre de chaque lobe
		final double LD = 2.15, LR = 1.6, CR = 1.9;
		final double[] ANG = {0, 2 * Math.PI / 3, 4 * Math.PI / 3};
		double[] lobes = new double[2 * 96];
		for (int i = 0; i < 96; i++) {
			double a = 2 * Math.PI * (i + 0.5) / 96, dx = Math.cos(a), dz = Math.sin(a), r = CR;
			for (double la : ANG) {
				double cx = LD * Math.cos(la), cz = LD * Math.sin(la);
				double b = dx * cx + dz * cz, disc = b * b - (cx * cx + cz * cz) + LR * LR;
				if (disc >= 0) r = Math.max(r, b + Math.sqrt(disc));
			}
			lobes[2 * i] = r * dx;
			lobes[2 * i + 1] = r * dz;
		}
		tsubaPlate("Tsuba à trois lobes", lobes, gold(g, 0.0), (x, z) -> {
			double d = edgeDist(lobes, x, z);
			double best = 1e9, lx = 0, lz = 0;
			for (double la : ANG) {
				double cx = LD * Math.cos(la), cz = LD * Math.sin(la), dd = Math.hypot(x - cx, z - cz);
				if (dd < best) { best = dd; lx = cx; lz = cz; }
			}
			// bronze doré mat, un peu bombé sur chaque lobe
			int c = mix(g[1], g[0], Math.max(0, 0.75 - Math.hypot(x - lx + 0.4, z - lz + 0.4) / LR) * 0.7);
			c = grain(c, x * 0.6, z * 0.6, 0.12, 19);
			if (d < 0.1) return mix(c, g[2], 0.6);
			if (d < 0.28) return mix(c, g[0], 0.3);
			if (Math.abs(best - 0.62) < 0.07) return mix(c, g[2], 0.6);          // cercle gravé
			if (Math.abs(best - 0.53) < 0.04) return mix(c, g[0], 0.4);          // liseré clair du cercle
			if (best < 0.2) return mix(c, g[2], 0.45);                            // bouton central
			return c;
		});
		// tsuka laquée blanche
		Paint lacquer = (u, v, w, h) -> {
			double t = Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)));
			return grain(mix(hex(0xCFCFCA), hex(0xF8F8F4), 0.35 + 0.65 * t), u * 0.3, v * 0.3, 0.04, 20);
		};
		katanaMounts("ame", g, habaki, lacquer, lacquer, null, 0, false, 1.95, 1.45);
		group = "Poignée";
		// deux bagues violettes au tiers de la tsuka
		Paint purple = (u, v, w, h) -> grain(mix(hex(0x7E5CB8), hex(0xA685DC), 0.5 + 0.5 * Math.sin(Math.PI * u / w)), u, v, 0.08, 21);
		for (double y : new double[] {-8.2, -9.5}) {
			box(String.format(Locale.ROOT, "Bague violette %.1f", y), -1.33, y - 0.42, -0.9, 1.33, y + 0.42, 0.9).allShared("ame_violet", purple);
			box(String.format(Locale.ROOT, "Bague violette %.1f (arrondi)", y), -1.07, y - 0.42, -1.13, 1.07, y + 0.42, 1.13).allShared("ame_violet", purple);
		}
		// rivets dorés en lignes de trois, sur les deux faces
		for (double yc : new double[] {-13.4, -22.9}) {
			for (int k = -1; k <= 1; k++) {
				double y = yc + k * 0.8;
				for (int side = 0; side < 2; side++) {
					boolean f = side == 0;
					double z = f ? 1.08 : -1.08;
					box(String.format(Locale.ROOT, "Rivet doré %.1f%s", y, f ? " (avant)" : " (arrière)"), -0.26, y - 0.26, z, 0.26, y + 0.26,
							z + (f ? 0.16 : -0.16)).face(f ? "south" : "north", setting(g[0], g[1], g[2]));
				}
			}
		}
		// spirale gravée sur les faces de la kashira
		Paint spiral = (u, v, w, h) -> {
			int c = brass.at(u, v, w, h);
			double x = u - w / 2, y = v - h * 0.55, r = Math.hypot(x, y), a = Math.atan2(y, x);
			double sp = ((r - 0.12 * (a + Math.PI)) / 0.24) % 1.0;
			if (r < 0.85 && (sp + 1) % 1.0 < 0.22) c = mix(c, g[2], 0.7);
			return c;
		};
		for (int side = 0; side < 2; side++) {
			boolean f = side == 0;
			double z = f ? 1.14 : -1.14;
			box("Kashira - spirale" + (f ? " (avant)" : " (arrière)"), -1.0, -27.3, z, 1.0, -25.6, z + (f ? 0.05 : -0.05))
					.face(f ? "south" : "north", spiral);
		}
	}

	/** Lame d'Ame no Habakiri : acier noir, flammes rouges, bande grise en nuages le long du tranchant, fil clair. */
	static int ameBlade(double u, double v, double w, double h, double fullW, double s) {
		double e = w - u, ridge = w * 0.34;
		double sl = s + e * 0.6;
		double k = sl / 2.1;
		int idx = (int) Math.floor(k);
		double fr = k - idx;
		double flame = Math.pow(Math.max(0, 1 - Math.abs(2 * fr - 1)), 1.6) * (0.5 + 0.5 * hash(idx, 5, 43));
		double k2 = sl / 0.9 + 0.3;
		flame = Math.max(flame, Math.pow(Math.max(0, 1 - Math.abs(2 * (k2 - Math.floor(k2)) - 1)), 2.4) * 0.45);
		double red = fullW * (0.48 + 0.32 * flame);
		// nuages gris : festons arrondis
		double cl = s / 1.3, cf = cl - Math.floor(cl);
		double grey = fullW * (0.22 + 0.09 * Math.sqrt(Math.max(0, 1 - Math.pow(2 * cf - 1, 2))));
		int body = u < ridge ? hex(0x121013) : hex(0x1A171B);
		body = grain(body, s * 0.3, u * 0.3, 0.16, 2);
		if (Math.abs(u - ridge) < 0.06) body = hex(0x2D282E);
		int c = body;
		if (e < red + 0.06) {
			int r = grain(mix(hex(0xD42A2E), hex(0x951319), Math.max(0, Math.min(1, e / red))), s * 0.5, u * 0.5, 0.1, 9);
			c = mix(body, r, smooth(red + 0.06, red - 0.04, e));
		}
		if (e < grey + 0.05) {
			int gr = grain(mix(hex(0xDCD9D5), hex(0xA9A5A1), Math.max(0, Math.min(1, e / grey))), s * 0.5, u * 0.5, 0.06, 10);
			c = mix(c, gr, smooth(grey + 0.05, grey - 0.04, e));
		}
		if (e < 0.09) c = hex(0xF1EFEC);
		if (u < 0.09) c = hex(0x2A262B);
		return c;
	}

	// ---------------------------------------------------------------------------------------------- Yakuza Kasen

	/**
	 * Yakuza Kasen, la canne-épée (shikomizue) de l'amiral Fujitora, d'après l'anime : lame droite et fine, argentée, dos
	 * noir ; pas de tsuba, une fine bague dorée ; poignée de canne en bois brun, bout arrondi.
	 */
	void yakuzaKasen() {
		int[] g = A_GOLD;
		katanaBlade(68, 0.0, 1.9, 1.7, MakeSwordModels::kasenBlade, hex(0xF2F4F6), hex(0x1C1D21), hex(0xDADDE1));
		group = "Poignée";
		Paint brass = gold(g, 0.06);
		box("Bague dorée", -1.32, -0.55, -0.86, 1.32, 0.9, 0.86).allShared("kasen_bague", brass);
		box("Bague dorée (arrondi)", -1.06, -0.55, -1.1, 1.06, 0.9, 1.1).allShared("kasen_bague", brass);
		// bois de la canne : brun, veines dans la longueur, quelques nœuds
		Paint wood = (u, v, w, h) -> {
			double t = Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)));
			double vein = noise(u * 7, v * 0.35, 23) * 0.6 + noise(u * 17, v * 0.8, 24) * 0.4;
			int c = mix(hex(0x5A3220), hex(0x8E5A3C), 0.25 + 0.55 * t);
			c = mix(c, hex(0x40220F), smooth(0.58, 0.8, vein) * 0.6);
			double knot = Math.hypot((u - w * 0.5) * 2.2, (v % 9.0) - 4.5);
			if (knot < 0.35) c = mix(c, hex(0x3A1E0E), 0.55);
			return grain(c, u, v, 0.08, 25);
		};
		box("Poignée en bois", -1.22, -26.0, -0.82, 1.22, -0.55, 0.82).sharedFaces("kasen_bois", wood, "north", "south", "east", "west");
		box("Poignée en bois (arrondi)", -0.98, -26.0, -1.05, 0.98, -0.55, 1.05).sharedFaces("kasen_bois", wood, "north", "south", "east", "west");
		Paint end = (u, v, w, h) -> grain(hex(0x4E2B1B), u, v, 0.12, 26);
		box("Bout de la canne", -1.12, -26.6, -0.76, 1.12, -25.9, 0.76).all(end);
		box("Bout de la canne (arrondi)", -0.9, -26.6, -0.96, 0.9, -25.9, 0.96).all(end);
		box("Bout de la canne (arrondi bas)", -0.7, -26.95, -0.62, 0.7, -26.5, 0.62).all(end);
		box("Poignée en bois (bout haut)", -1.02, -0.62, -0.72, 1.02, -0.5, 0.72).all(wood);
	}

	/** Lame de la Yakuza Kasen : droite, argentée, dos noir, fil brillant. */
	static int kasenBlade(double u, double v, double w, double h, double fullW, double s) {
		double e = w - u;
		int c = mix(hex(0xC8CDD3), hex(0xEEF1F4), Math.max(0, Math.min(1, u / w)));
		c = grain(c, s * 0.3, u * 0.3, 0.05, 2);
		if (u < w * 0.22) c = mix(hex(0x17181C), hex(0x2B2D33), u / (w * 0.22));
		else if (u < w * 0.27) c = mix(hex(0x6E737B), c, (u - w * 0.22) / (w * 0.05));
		if (e < 0.1) c = hex(0xFBFCFD);
		return c;
	}

	// ---------------------------------------------------------------------------------------------- Shigure

	static final int[] SG_GOLD = {hex(0xF0D57A), hex(0xC9A443), hex(0x5E4612)};

	/**
	 * Shigure, le katana de Tashigi, d'après l'anime : lame blanche très courbée à reflets bleu clair en bandes, dos bleu
	 * nuit ; tsuba dorée ovale à quatre lobes échancrés, rebord en relief et deux ajours ; tsuka tressée vert sapin à
	 * losanges blancs ; fuchi et kashira dorés.
	 */
	void shigure() {
		int[] g = SG_GOLD;
		katanaBlade(66, 3.8, 2.9, 2.35, MakeSwordModels::shigureBlade, hex(0xF6F9FC), hex(0x1B2136), hex(0xDCE6F2));
		Paint brass = gold(g, 0.08);
		Paint habaki = (u, v, w, h) -> {
			int c = brass.at(u, v, w, h);
			double a = (v / 0.34) % 1.0;
			if (a < 0.22) c = mix(c, g[2], 0.45);
			return c;
		};
		// tsuba : ovale (plus longue côté tranchant / dos), échancrée aux diagonales
		final double RX = 3.0, RZ = 2.35;
		double[] oval = new double[2 * 96];
		for (int i = 0; i < 96; i++) {
			double a = 2 * Math.PI * (i + 0.5) / 96, dx = Math.cos(a), dz = Math.sin(a);
			double r = 1 / Math.sqrt(dx * dx / (RX * RX) + dz * dz / (RZ * RZ));
			r *= 1 - 0.13 * Math.pow(Math.abs(Math.sin(2 * a)), 6);
			oval[2 * i] = r * dx;
			oval[2 * i + 1] = r * dz;
		}
		tsubaPlate("Tsuba ovale échancrée", oval, gold(g, 0.0), (x, z) -> {
			double d = edgeDist(oval, x, z);
			int c = mix(g[1], g[0], Math.max(0, 0.7 - Math.hypot(x + 0.8, z + 0.6) / 3.2));
			c = grain(c, x * 0.6, z * 0.6, 0.08, 27);
			if (d < 0.1) return mix(c, g[2], 0.65);
			if (d < 0.36) return mix(c, g[0], 0.4);                               // rebord en relief
			if (d < 0.46) return mix(c, g[2], 0.55);                              // filet intérieur
			// deux ajours en haricot, côté tranchant et côté dos
			double ax = Math.abs(x);
			double kid = Math.hypot((ax - 1.9) / 0.5, z / 1.05);
			if (kid < 1.0 && !(ax < 1.75 && Math.abs(z) < 0.45)) return CLEAR;
			if (kid < 1.18) return mix(c, g[2], 0.6);
			return c;
		});
		// tsuka : tressage vert sapin, losanges blancs ; pas de bague ni de menuki
		katanaMounts("shigure", g, habaki, hishigami(hex(0x1E5A44), hex(0x47977A), hex(0xECECE4), hex(0xFFFFFF), 1.15),
				itoOnly(hex(0x1E5A44), hex(0x47977A)), null, 0, false, 1.95, 1.45);
	}

	/** Lame de Shigure (dos côté u = 0) : dos bleu nuit, acier blanc à reflets bleu clair en bandes obliques, fil brillant. */
	static int shigureBlade(double u, double v, double w, double h, double fullW, double s) {
		double e = w - u, back = w * 0.24;
		if (u < back) {
			int c = mix(hex(0x141A2C), hex(0x242C48), u / back);
			return grain(c, s * 0.3, u * 0.3, 0.1, 2);
		}
		int c = grain(mix(hex(0xE6ECF4), hex(0xF8FAFD), (u - back) / Math.max(0.01, w - back)), s * 0.3, u * 0.3, 0.04, 3);
		// reflets bleus : bandes à travers la lame, un peu penchées, de longueur variable
		double ph = s + (u / w) * 0.9;
		double k = ph / 5.4;
		int idx = (int) Math.floor(k);
		double fr = k - idx, len = 0.32 + 0.18 * hash(idx, 7, 47);
		if (fr < len) {
			int blue = mix(hex(0x7FA6DD), hex(0xA9C6EC), Math.sin(Math.PI * fr / len));
			c = (fr < 0.03 || fr > len - 0.03) ? mix(blue, hex(0x5C84C4), 0.5) : blue;
		}
		if (Math.abs(u - back) < 0.06) c = hex(0x3B4566);
		if (e < 0.09) c = hex(0xFFFFFF);
		return c;
	}

	// ---------------------------------------------------------------------------------------------- Kiribachi

	/** Point d'une courbe de Bézier quadratique (x, y) entre a et b, contrôle c. */
	static double[] bez(double[] a, double[] c, double[] b, double t) {
		double u = 1 - t;
		return new double[] {u * u * a[0] + 2 * u * t * c[0] + t * t * b[0], u * u * a[1] + 2 * u * t * c[1] + t * t * b[1]};
	}

	/**
	 * Kiribachi, la grande scie d'Arlong, d'après le modèle 3D de référence : longue barre d'acier légèrement courbe
	 * (comme un sabre : la pointe remonte côté dos), pastilles rondes sur le dessus ; six grands crocs plus hauts que larges
	 * le long du côté tranchant, en acier gris foncé : bord côté poignée court et presque droit avec un biseau argent, long
	 * bord côté bout qui descend en biais jusqu'à la pointe ; pas de tsuba, collier de trois bagues dorées ; longue poignée
	 * rouge en segments, un losange doré en relief sur chaque segment ; gros pommeau de trois anneaux dorés.
	 * Les crocs sont des plaques fines (contour par transparence) bordées de murets qui donnent leur silhouette vue de côté.
	 */
	void kiribachi() {
		final double L = 66, SORI = 3.0, HW = 0.68, BZ = 0.55;
		group = "Lame";
		Paint steel = (u, v, w, h) -> {
			double m = noise(u * 2.2, v * 0.9, 30) * 0.6 + noise(u * 7, v * 3, 38) * 0.4;
			int c = mix(hex(0x5C6168), hex(0x9CA2A9), 0.25 + 0.6 * Math.sin(Math.PI * Math.max(0, Math.min(1, u / w))));
			return grain(mix(c, hex(0x484C52), smooth(0.55, 0.85, m) * 0.5), u * 0.4, v * 0.2, 0.08, 39);
		};
		// barre en tranches qui suivent la courbe : axe en x = -HW - SORI * t^1.7
		final int NS = 18;
		java.util.function.DoubleUnaryOperator xc = t -> -HW - SORI * Math.pow(Math.max(0, t), 1.7);
		for (int i = 0; i < NS; i++) {
			double t0 = i / (double) NS, t1 = (i + 1) / (double) NS;
			double ax = xc.applyAsDouble(t0), ay = t0 * L, bx = xc.applyAsDouble(t1), by = t1 * L;
			double dx = bx - ax, dy = by - ay, len = Math.hypot(dx, dy);
			cbox(String.format(Locale.ROOT, "Lame - barre %02d", i + 1), (ax + bx) / 2, (ay + by) / 2, 0, HW, len / 2 + (i == 0 ? 0.6 : 0.06), BZ)
					.rot(0, 0, -Math.toDegrees(Math.atan2(dx, dy))).allShared("kiri_barre", steel);
		}
		// crocs : repère local (a le long de la barre vers le bout, b vers l'extérieur du tranchant)
		final double LB = 8.6, H = 13.0, TZ = 0.24;
		for (int k = 0; k < 6; k++) {
			double a0 = 6.5 + k * 9.9, tm = (a0 + LB / 2) / L;
			double eps = 1e-3;
			double tx = (xc.applyAsDouble(tm + eps) - xc.applyAsDouble(tm - eps)) / (2 * eps * L), ty = 1;
			double tl = Math.hypot(tx, ty);
			final double TX = tx / tl, TY = ty / tl, NX = TY, NY = -TX;      // tangente (vers le bout), normale (vers le tranchant)
			final double OX = xc.applyAsDouble(tm) + HW * NX, OY = tm * L + HW * NY;   // milieu de la base, sur la face tranchant
			java.util.function.BiFunction<Double, Double, double[]> world = (a, b) ->
					new double[] {OX + TX * (a - LB / 2) + NX * b, OY + TY * (a - LB / 2) + NY * b};
			// contour local : bord côté poignée court et presque droit (0,0) -> pointe, long bord côté bout (LB,0) -> pointe
			double[] Pt = {LB * 0.24, H};
			double[] C2 = {LB * 0.5, H * 0.42};
			int n = 14;
			double[] back = new double[2 * (n + 1)], front = new double[2 * (n + 1)];
			for (int i = 0; i <= n; i++) {
				double s = i / (double) n;
				back[2 * i] = Pt[0] * s; back[2 * i + 1] = Pt[1] * s;                          // (0,0) -> pointe
				double[] q = bez(new double[] {LB, 0}, C2, Pt, s);                             // (LB,0) -> pointe
				front[2 * i] = q[0]; front[2 * i + 1] = q[1];
			}
			double[] poly = new double[2 * (2 * n + 1)];
			System.arraycopy(back, 0, poly, 0, 2 * (n + 1));
			for (int i = n - 1; i >= 0; i--) {                                                // retour par le long bord
				poly[2 * (n + 1) + 2 * (n - 1 - i)] = front[2 * i];
				poly[2 * (n + 1) + 2 * (n - 1 - i) + 1] = front[2 * i + 1];
			}
			// plaque : repère local x = b (vers le tranchant), y = a (vers le bout)
			final double aMin = -0.3, aMax = LB + 0.3, bMax = H + 0.3;
			Paint plate = (u, v, w, h) -> {
				double b = u, a = aMax - v;
				if (b < 0.02 || !inside(poly, a, b)) return CLEAR;
				double dBack = dist(back, a, b), dFront = dist(front, a, b);
				double bevel = 1.05 - 0.55 * (b / H);                    // biseau argent côté poignée, plus fin vers la pointe
				double m = noise(a * 1.6, b * 1.6, 40) * 0.6 + noise(a * 5, b * 5, 41) * 0.4;
				if (dBack < bevel) return grain(mix(hex(0xE3E7EC), hex(0xA6ADB6), dBack / bevel), a * 0.6, b * 0.6, 0.06, 42);
				if (dFront < 0.42 && b > H * 0.45) return grain(mix(hex(0xD4D9DF), hex(0x98A0AA), dFront / 0.42), a, b, 0.06, 43);
				if (dFront < 0.12) return hex(0x8A9099);
				int c = mix(hex(0x3F4349), hex(0x63686F), 0.3 + 0.5 * m);
				return grain(c, a * 0.5, b * 0.5, 0.1, 44);
			};
			double[] cc = world.apply((aMin + aMax) / 2, bMax / 2);
			cbox(String.format(Locale.ROOT, "Lame - croc %d", k + 1), cc[0], cc[1], 0, bMax / 2, (aMax - aMin) / 2, TZ)
					.rot(0, 0, -Math.toDegrees(Math.atan2(TX, TY))).ns(plate);
			// murets le long du contour, sauf la base (collée à la barre)
			for (int i = 0; i + 3 < poly.length; i += 2) {
				double[] pa = world.apply(poly[i], poly[i + 1]), pb = world.apply(poly[i + 2], poly[i + 3]);
				double dx = pb[0] - pa[0], dy = pb[1] - pa[1], len = Math.hypot(dx, dy);
				if (len < 1e-6) continue;
				boolean backEdge = i / 2 < n;
				cbox(String.format(Locale.ROOT, "Lame - croc %d - bord %02d", k + 1, i / 2 + 1), (pa[0] + pb[0]) / 2, (pa[1] + pb[1]) / 2, 0,
						0.07, len / 2 + 0.03, TZ + 0.01)
						.rot(0, 0, -Math.toDegrees(Math.atan2(dx, dy)))
						.allShared(backEdge ? "kiri_bord_argent" : "kiri_bord", backEdge
								? (u, v, w, h) -> grain(hex(0xD5DAE0), u, v, 0.06, 45)
								: (u, v, w, h) -> grain(hex(0x777D85), u, v, 0.08, 46));
			}
			// pastille ronde sur le dessus de la barre (côté dos), au-dessus du croc
			double[] st = {xc.applyAsDouble(tm) - (HW + 0.06) * NX, tm * L - (HW + 0.06) * NY};
			cbox(String.format(Locale.ROOT, "Lame - pastille %d", k + 1), st[0], st[1], 0, 0.08, 0.62, 0.42)
					.rot(0, 0, -Math.toDegrees(Math.atan2(TX, TY)))
					.face("west", setting(hex(0xC3C8CF), hex(0x878E97), hex(0x3E434A)));
		}
		box("Lame - bout de la barre", xc.applyAsDouble(1) - HW + 0.08, L - 0.2, -BZ + 0.08, xc.applyAsDouble(1) + HW - 0.08, L + 0.45, BZ - 0.08)
				.all(steel);

		// poignée (dans l'axe du départ de la barre) : collier de trois bagues, segments rouges à losanges dorés, pommeau
		group = "Poignée";
		final double CX = -HW;
		Paint brass = (u, v, w, h) -> {
			double t = Math.sin(Math.PI * Math.max(0, Math.min(1, v / h)));
			return grain(mix(hex(0x9A7414), hex(0xF5CF3C), 0.25 + 0.75 * t), u, v, 0.06, 47);
		};
		for (int i = 0; i < 3; i++) {
			double y1 = -0.15 - i * 0.72, y0 = y1 - 0.62;
			box("Collier doré " + (i + 1), CX - 1.36, y0, -0.94, CX + 1.36, y1, 0.94).allShared("kiri_or", brass);
			box("Collier doré " + (i + 1) + " (arrondi)", CX - 1.1, y0, -1.18, CX + 1.1, y1, 1.18).allShared("kiri_or", brass);
		}
		final double G0 = -2.35, G1 = -28.2, SEG = 1.72;
		Paint wrap = (u, v, w, h) -> {
			double f = (v % SEG) / SEG;
			double shade = 0.75 + 0.25 * Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)));
			double weave = (((int) Math.floor(u * 6) + (int) Math.floor(v * 6)) % 2 == 0) ? 1.0 : 0.88;
			int c = mul(mix(hex(0x6A1820), hex(0x9C2A31), 0.5 + 0.5 * Math.sin(Math.PI * f)), shade * weave);
			if (f < 0.07 || f > 0.93) c = mix(c, hex(0x2A0A0D), 0.7);
			return grain(c, u * 2, v * 2, 0.1, 48);
		};
		box("Poignée rouge", CX - 1.24, G1, -0.8, CX + 1.24, G0, 0.8).sharedFaces("kiri_rouge", wrap, "north", "south", "east", "west");
		box("Poignée rouge (arrondi)", CX - 0.98, G1, -1.04, CX + 0.98, G0, 1.04).sharedFaces("kiri_rouge", wrap, "north", "south", "east", "west");
		Paint diamond = (u, v, w, h) -> {
			int c = mix(hex(0xFFE27A), hex(0xC99A1C), (u + v) / (w + h));
			if (Math.min(Math.min(u, w - u), Math.min(v, h - v)) < 0.06) c = hex(0x8A6610);
			return c;
		};
		int nseg = (int) Math.floor((G0 - G1) / SEG);
		for (int i = 0; i < nseg; i++) {
			double yc = G0 - (i + 0.5) * SEG;
			for (int side = 0; side < 2; side++) {
				boolean f = side == 0;
				double z = f ? 1.04 : -1.04, dh = 0.34;
				box(String.format(Locale.ROOT, "Losange doré %d%s", i + 1, f ? " (avant)" : " (arrière)"), CX - dh, yc - dh, z, CX + dh, yc + dh, z + (f ? 0.14 : -0.14))
						.rot(0, 0, 45).origin(CX, yc, z).face(f ? "south" : "north", diamond)
						.sharedFaces("kiri_losange_bord", (u, v, w, h) -> hex(0xB5870F), "east", "west", "up", "down");
			}
		}
		double[][] knobs = {{-28.2, -29.15, 1.45}, {-29.25, -30.3, 1.62}, {-30.4, -31.6, 1.72}, {-31.6, -32.15, 1.25}};
		for (int i = 0; i < knobs.length; i++) {
			double y1 = knobs[i][0], y0 = knobs[i][1], r = knobs[i][2];
			box("Pommeau doré " + (i + 1), CX - r, y0, -r * 0.72, CX + r, y1, r * 0.72).allShared("kiri_or", brass);
			box("Pommeau doré " + (i + 1) + " (arrondi)", CX - r * 0.8, y0, -r * 0.88, CX + r * 0.8, y1, r * 0.88).allShared("kiri_or", brass);
		}
	}

	// ---------------------------------------------------------------------------------------------- Kikoku

	/**
	 * Kikoku, le nodachi de Trafalgar Law, d'après les répliques et l'anime : très longue lame noire au tranchant blanc ;
	 * tsuba en fourrure blanche (anneau épais et duveteux) ; habaki doré ; tsuka tressée lavande à losanges noirs, bande
	 * blanche au milieu, rivet doré ; kashira dorée.
	 */
	void kikoku() {
		int[] g = W_GOLD;
		katanaBlade(84, 3.0, 3.0, 2.5, MakeSwordModels::kikokuBlade, hex(0xF4F6F8), hex(0x15161A), hex(0xE2E6EA));
		Paint brass = gold(g, 0.08);
		// tsuba en fourrure : anneau épais (murets tout autour), dessus et dessous en disque, contour bombé
		group = "Habaki et tsuba";
		Paint fur = (u, v, w, h) -> {
			double n = noise(u * 5.5, v * 5.5, 34) * 0.6 + noise(u * 13, v * 13, 35) * 0.4;
			int c = mix(hex(0xD4D2CB), hex(0xFBFAF6), 0.35 + 0.65 * n);
			if (hash((int) Math.floor(u * 11), (int) Math.floor(v * 11), 36) > 0.93) c = mix(c, hex(0xB9B6AE), 0.5);
			return c;
		};
		final double R = 2.95;
		for (int ring = 0; ring < 2; ring++) {
			double r = ring == 0 ? R : R - 0.35, y0 = ring == 0 ? -2.45 : -2.75, y1 = ring == 0 ? -0.35 : -0.05;
			int n = 18;
			for (int i = 0; i < n; i++) {
				double am = 2 * Math.PI * (i + 0.5) / n, l = 2 * r * Math.sin(Math.PI / n);
				double mx = (r - 0.45) * Math.cos(am), mz = (r - 0.45) * Math.sin(am);
				cbox(String.format(Locale.ROOT, "Tsuba en fourrure %d.%02d", ring + 1, i + 1), mx, (y0 + y1) / 2, mz, l / 2 + 0.06, (y1 - y0) / 2, 0.45)
						.rot(0, Math.toDegrees(Math.atan2(-Math.cos(am), -Math.sin(am))), 0)
						.allShared("kikoku_fourrure", fur);
			}
			final double rr = r, top = y1, bot = y0;
			Paint disc = (u, v, w, h) -> Math.hypot(u - w / 2, v - h / 2) <= rr ? fur.at(u, v, w, h) : CLEAR;
			box("Tsuba en fourrure - dessus " + (ring + 1), -r, top - 0.02, -r, r, top, r).face("up", disc);
			box("Tsuba en fourrure - dessous " + (ring + 1), -r, bot, -r, r, bot + 0.02, r).face("down", disc);
		}
		Paint habaki = (u, v, w, h) -> {
			int c = brass.at(u, v, w, h);
			if (Math.abs(v - 0.4) < 0.06) c = mix(c, g[2], 0.5);
			return c;
		};
		// tsuka lavande à losanges noirs, rivet doré (menuki rond)
		katanaMounts("kikoku", g, habaki, hishigami(hex(0x9A80D8), hex(0xC6B4F2), hex(0x141416), hex(0x3A3A42), 1.15),
				itoOnly(hex(0x9A80D8), hex(0xC6B4F2)), setting(g[0], g[1], g[2]), 0.3, false, 1.95, 1.45);
		group = "Poignée";
		// bande blanche (peau de raie) au milieu de la tsuka
		Paint same = (u, v, w, h) -> {
			int c = mix(hex(0xE6E4DE), hex(0xFAF9F5), 0.5 + 0.5 * Math.sin(Math.PI * Math.max(0, Math.min(1, u / w))));
			if (hash((int) Math.floor(u * 8), (int) Math.floor(v * 8), 37) > 0.8) c = mix(c, hex(0xCFCCC4), 0.5);
			return c;
		};
		box("Bande blanche", -1.31, -12.6, -0.88, 1.31, -9.4, 0.88).allShared("kikoku_blanc", same);
		box("Bande blanche (arrondi)", -1.05, -12.6, -1.11, 1.05, -9.4, 1.11).allShared("kikoku_blanc", same);
	}

	/** Lame de Kikoku : dos noir sur plus de la moitié, tranchant blanc poli, limite nette à peine ondulée. */
	static int kikokuBlade(double u, double v, double w, double h, double fullW, double s) {
		double e = w - u;
		double edge = fullW * (0.42 + 0.02 * Math.sin(s * 0.9));
		int c;
		if (e > edge) {
			c = grain(mix(hex(0x111215), hex(0x23252B), Math.max(0, Math.min(1, u / Math.max(0.01, w - edge)))), s * 0.3, u * 0.3, 0.12, 2);
		} else {
			c = grain(mix(hex(0xF6F8FA), hex(0xC9CED5), e / edge), s * 0.3, u * 0.3, 0.04, 3);
			if (edge - e < 0.08) c = hex(0x8C929B);
		}
		if (e < 0.08) c = hex(0xFFFFFF);
		return c;
	}

	// ---------------------------------------------------------------------------------------------- Funkfreed

	/** Tube (section carrée qui s'amincit) le long d'une courbe de points (x, y) dans le plan z = zc. */
	void tube(String name, String grp, double[][] pts, double r0, double r1, double zc, String key, Paint p) {
		group = grp;
		for (int i = 0; i + 1 < pts.length; i++) {
			double ax = pts[i][0], ay = pts[i][1], bx = pts[i + 1][0], by = pts[i + 1][1];
			double dx = bx - ax, dy = by - ay, len = Math.hypot(dx, dy);
			double r = r0 + (r1 - r0) * (i + 0.5) / (pts.length - 1);
			cbox(String.format(Locale.ROOT, "%s %02d", name, i + 1), (ax + bx) / 2, (ay + by) / 2, zc, r, len / 2 + Math.min(0.08, r * 0.3), r)
					.rot(0, 0, -Math.toDegrees(Math.atan2(dx, dy))).allShared(key, p);
		}
	}

	/**
	 * Funkfreed, le sabre-éléphant de Spandam (Zou Zou no Mi), d'après l'anime : lame de sabre très courbée, blanche, à
	 * bandes lavande en biais et vague grise festonnée le long du bord creux ; garde en ivoire : anneau autour du talon,
	 * défense recourbée vers l'avant côté creux, coquille en arc côté bombé jusqu'au pommeau ; poignée brun foncé à points
	 * blancs, viroles et pommeau en ivoire, queue d'éléphant (cordon et pompon blanc) qui pend du pommeau.
	 */
	void funkfreed() {
		katanaBlade(62, 6.5, 2.9, 3.3, MakeSwordModels::funkBlade, hex(0xF2F4F7), hex(0x7C8693), hex(0xE2E6EB));
		Paint ivory = (u, v, w, h) -> {
			double t = Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)));
			int c = mix(hex(0xC9BF98), hex(0xF1EBCF), 0.3 + 0.7 * t);
			if (((v / 0.9) % 1.0) < 0.06) c = mix(c, hex(0xA79C72), 0.5);              // stries de l'ivoire
			return grain(c, u, v, 0.06, 50);
		};
		// anneau d'ivoire autour du talon de la lame (comme une tsuba en couronne)
		group = "Garde";
		final double R = 2.45, RW = 0.72;
		int n = 16;
		for (int i = 0; i < n; i++) {
			double am = 2 * Math.PI * (i + 0.5) / n, l = 2 * R * Math.sin(Math.PI / n);
			double mx = (R - RW / 2) * Math.cos(am), mz = (R - RW / 2) * Math.sin(am);
			cbox(String.format(Locale.ROOT, "Anneau d'ivoire %02d", i + 1), mx, -0.75, mz, l / 2 + 0.05, 0.5, RW / 2)
					.rot(0, Math.toDegrees(Math.atan2(-Math.cos(am), -Math.sin(am))), 0).allShared("funk_anneau", ivory);
		}
		box("Habaki d'ivoire", -1.55, -0.25, -0.58, 1.55, 1.8, 0.58).allShared("funk_ivoire", ivory);
		box("Croisée d'ivoire", -1.75, -1.35, -1.3, 1.75, -0.2, 1.3).allShared("funk_ivoire", ivory);
		// défense recourbée vers l'avant, côté creux de la lame (-x), qui s'en écarte
		double[][] tusk = new double[10][];
		for (int i = 0; i < 10; i++) {
			double t = i / 9.0;
			tusk[i] = new double[] {-1.6 - 2.6 * t - 2.2 * t * t, -0.6 + 12.5 * t - 1.5 * t * t};
		}
		tube("Défense", "Garde", tusk, 0.62, 0.12, 0, "funk_defense", ivory);
		// coquille en arc côté bombé de la lame (+x), de la garde au pommeau
		double[][] bow = new double[13][];
		for (int i = 0; i < 13; i++) {
			double a = Math.PI * i / 12.0;
			bow[i] = new double[] {1.4 + 4.6 * Math.sin(a), -1.0 - 10.2 * (1 - Math.cos(a))};
		}
		tube("Coquille", "Garde", bow, 0.46, 0.46, 0, "funk_coquille", ivory);

		// poignée brun foncé à points blancs, viroles et pommeau en ivoire
		group = "Poignée";
		Paint grip = (u, v, w, h) -> {
			double shade = 0.75 + 0.25 * Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)));
			int c = mul(grain(mix(hex(0x3B2020), hex(0x5B3331), noise(u * 3, v * 0.6, 51)), u, v, 0.08, 52), shade);
			double cy = (Math.floor(v / 2.1) + 0.5) * 2.1;
			if (Math.hypot(u - w / 2, v - cy) < 0.22) c = hex(0xEDE8DA);
			return c;
		};
		box("Poignée", -1.15, -20.3, -0.78, 1.15, -1.35, 0.78).sharedFaces("funk_poignee", grip, "north", "south", "east", "west");
		box("Poignée (arrondi)", -0.92, -20.3, -1.0, 0.92, -1.35, 1.0).sharedFaces("funk_poignee", grip, "north", "south", "east", "west");
		box("Virole", -1.3, -2.4, -0.92, 1.3, -1.35, 0.92).allShared("funk_virole", ivory);
		box("Virole (arrondi)", -1.05, -2.4, -1.14, 1.05, -1.35, 1.14).allShared("funk_virole", ivory);
		box("Pommeau", -1.35, -22.2, -0.95, 1.35, -20.2, 0.95).allShared("funk_pommeau", ivory);
		box("Pommeau (arrondi)", -1.1, -22.2, -1.18, 1.1, -20.2, 1.18).allShared("funk_pommeau", ivory);
		box("Pommeau (bout)", -0.9, -22.7, -0.75, 0.9, -22.1, 0.75).all(ivory);
		// queue d'éléphant : cordon qui part du pommeau et pompon blanc
		double[][] tail = new double[10][];
		for (int i = 0; i < 10; i++) {
			double t = i / 9.0;
			tail[i] = new double[] {0.4 + 7.5 * t - 1.5 * t * t, -22.6 - 3.0 * Math.sin(Math.PI * t * 0.9) + 1.0 * t};
		}
		tube("Queue", "Poignée", tail, 0.14, 0.14, 0, "funk_cordon", (u, v, w, h) -> grain(hex(0xE6E1D3), u, v, 0.08, 53));
		double[] end = tail[9];
		// pompon : deux plaques croisées (contour en flamme par transparence), du cordon vers l'extérieur (+x)
		java.util.function.BiFunction<Double, Double, Integer> tuft = (t, q) -> {       // t : 0 au cordon, 1 au bout ; q : -1..1 en travers
			double half = 0.2 + 0.8 * Math.sin(Math.PI * Math.min(1, t * 0.92));
			if (Math.abs(q) > half || t > 0.98) return CLEAR;
			int c = mix(hex(0xFFFFFF), hex(0xC9C6BE), noise(t * 9, q * 2.2, 54));
			if (((q * 3.5 + t * 1.2) % 1.0 + 1) % 1.0 < 0.12) c = mix(c, hex(0xAFAAA0), 0.5);   // mèches
			return c;
		};
		box("Pompon", end[0], end[1] - 1.1, -0.06, end[0] + 3.4, end[1] + 1.1, 0.06)
				.ns((u, v, w, h) -> tuft.apply(u / w, (v - h / 2) / (h / 2)));
		box("Pompon (croisé)", end[0], end[1] - 0.06, -1.1, end[0] + 3.4, end[1] + 0.06, 1.1)
				.face("up", (u, v, w, h) -> tuft.apply(u / w, (v - h / 2) / (h / 2)))
				.face("down", (u, v, w, h) -> tuft.apply(u / w, (v - h / 2) / (h / 2)));
	}

	/** Lame de Funkfreed (bord creux côté u = 0) : blanche, bandes lavande en biais, vague grise festonnée le long du bord creux. */
	static int funkBlade(double u, double v, double w, double h, double fullW, double s) {
		double e = w - u;
		int c = grain(mix(hex(0xE4E8EE), hex(0xFAFBFD), Math.max(0, Math.min(1, u / w))), s * 0.3, u * 0.3, 0.04, 2);
		double ph = s + (u / w) * 1.6, k = ph / 7.5, fr = k - Math.floor(k);
		if (fr < 0.17) c = mix(c, hex(0xB7AEE2), 0.85);                              // reflets lavande en biais
		// vague festonnée : demi-cercles le long du bord creux (côté u = 0), comme dans l'anime
		double per = 1.45, f = ((s / per) % 1.0 + 1) % 1.0;
		double wave = fullW * (0.22 + 0.11 * Math.sqrt(Math.max(0, 1 - Math.pow(2 * f - 1, 2))));
		if (u < wave) {
			c = grain(mix(hex(0x8F9BA8), hex(0xB8C1CB), u / wave), s * 0.5, u * 0.5, 0.06, 4);
			if (wave - u < 0.09) c = hex(0x4E5864);
		}
		if (u < 0.08) c = hex(0x9AA3AE);
		if (e < 0.08) c = hex(0xF7F9FB);
		return c;
	}

	// ---------------------------------------------------------------------------------------------- Gryphon

	static final int[] GR_GOLD = {hex(0xE6D370), hex(0xB49D3E), hex(0x4E4418)};

	/**
	 * Gryphon (Griffon), le sabre de Shanks le Roux, d'après les répliques et le manga : sabre à lame courbe (dos gris
	 * acier sombre, tranchant argent poli), habaki doré ciselé, tsuba ronde à rebord doré et fond bronze sombre, garde en
	 * D (anse dorée) côté tranchant qui rejoint le pommeau, poignée courte en cordon vert sapin serré, pommeau doré
	 * arrondi avec un petit ergot côté dos.
	 */
	void gryphon() {
		int[] g = GR_GOLD;
		katanaBlade(68, 3.2, 2.75, 2.35, MakeSwordModels::gryphonBlade, hex(0xF6F8FA), hex(0x2A2C31), hex(0xE6EAEE));
		Paint brass = gold(g, 0.08);
		group = "Habaki et tsuba";
		// habaki ciselé : petit quadrillage gravé
		Paint habaki = (u, v, w, h) -> {
			int c = brass.at(u, v, w, h);
			double a = (u / 0.32) % 1.0, b = (v / 0.32) % 1.0;
			if ((a < 0.25) != (b < 0.25)) c = mix(c, g[2], 0.35);
			return c;
		};
		Box hab = box("Habaki", -1.66, -0.2, -0.58, 1.66, 1.7, 0.58);
		hab.ns(habaki);
		hab.sides(brass);
		// tsuba ronde : rebord doré, fond bronze sombre
		final double RX = 2.75, RZ = 2.45;
		double[] oval = new double[2 * 64];
		for (int i = 0; i < 64; i++) {
			double a = 2 * Math.PI * (i + 0.5) / 64;
			oval[2 * i] = RX * Math.cos(a);
			oval[2 * i + 1] = RZ * Math.sin(a);
		}
		tsubaPlate("Tsuba ronde", oval, gold(g, 0.0), (x, z) -> {
			double d = edgeDist(oval, x, z);
			if (d < 0.1) return g[2];
			if (d < 0.5) return grain(mix(g[1], g[0], 0.6 - 0.3 * (x + z) / 3.0), x, z, 0.06, 51);   // rebord doré
			if (d < 0.6) return mix(g[2], hex(0x2A2414), 0.4);
			int c = mix(hex(0x3E3520), hex(0x5A4C2A), Math.max(0, 0.6 - Math.hypot(x + 0.9, z + 0.7) / 3.5));
			return grain(c, x * 0.8, z * 0.8, 0.08, 52);
		});
		box("Seppa (poignée)", -1.5, -1.45, -1.05, 1.5, -1.3, 1.05).all(gold(g, 0.04));

		group = "Poignée";
		// cordon vert sapin enroulé serré (spirale en biais)
		Paint cord = (u, v, w, h) -> {
			double t = Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)));
			double ph = ((v * 2.6 + u * 1.1) % 1.0 + 1) % 1.0;
			int c = mix(hex(0x12382C), hex(0x2C6A54), 0.25 + 0.6 * t);
			if (ph < 0.18) c = mix(c, hex(0x0A221A), 0.7);
			else if (ph < 0.35) c = mix(c, hex(0x4A8C72), 0.35);
			return grain(c, u * 2, v * 2, 0.05, 53);
		};
		box("Poignée", -1.12, -18.0, -0.8, 1.12, -1.45, 0.8).sharedFaces("gryphon_cordon", cord, "north", "south", "east", "west");
		box("Poignée (arrondi)", -0.88, -18.0, -1.02, 0.88, -1.45, 1.02).sharedFaces("gryphon_cordon", cord, "north", "south", "east", "west");
		Paint ring = (u, v, w, h) -> {
			int c = brass.at(u, v, w, h);
			if (Math.abs(v - h / 2) < 0.05) c = mix(c, g[2], 0.6);
			return c;
		};
		box("Fuchi", -1.28, -2.5, -0.92, 1.28, -1.4, 0.92).allShared("gryphon_fuchi", ring);
		box("Fuchi (arrondi)", -1.02, -2.5, -1.12, 1.02, -1.4, 1.12).allShared("gryphon_fuchi", ring);
		// pommeau doré arrondi
		box("Pommeau", -1.3, -19.6, -0.95, 1.3, -17.9, 0.95).all(brass);
		box("Pommeau (arrondi)", -1.05, -19.6, -1.18, 1.05, -17.9, 1.18).all(brass);
		box("Pommeau (bout)", -0.85, -20.1, -0.7, 0.85, -19.5, 0.7).all(brass);
		// petit ergot côté dos
		cbox("Ergot", -1.75, -18.3, 0, 0.6, 0.18, 0.18).rot(0, 0, 35).all(brass);
		// garde en D : anse dorée dans le plan de la lame, côté tranchant, de la tsuba au pommeau
		int n = 16;
		double[][] bow = new double[n + 1][];
		for (int i = 0; i <= n; i++) {
			double t = i / (double) n;
			bow[i] = new double[] {2.35 + (1.15 - 2.35) * t + 3.0 * Math.pow(Math.sin(Math.PI * t), 0.85), -0.85 + (-18.7 + 0.85) * t};
		}
		Paint rod = (u, v, w, h) -> grain(mix(g[1], g[0], 0.3 + 0.6 * Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)))), u, v, 0.06, 54);
		tube("Garde en D", "Garde", bow, 0.3, 0.27, 0, "gryphon_anse", rod);
	}

	/** Lame de Gryphon (dos côté u = 0) : acier sombre côté dos, tranchant argent poli, limite douce, fil brillant. */
	static int gryphonBlade(double u, double v, double w, double h, double fullW, double s) {
		double e = w - u, edge = fullW * 0.44;
		int c;
		if (e > edge) {
			c = grain(mix(hex(0x2C2E33), hex(0x4A4E55), Math.max(0, Math.min(1, u / Math.max(0.01, w - edge)))), s * 0.3, u * 0.3, 0.08, 2);
		} else {
			c = grain(mix(hex(0xF4F6F8), hex(0xC2C8CF), Math.pow(e / edge, 1.4)), s * 0.3, u * 0.3, 0.03, 3);
			if (edge - e < 0.07) c = hex(0x8A9098);
		}
		if (e < 0.07) c = hex(0xFFFFFF);
		return c;
	}

	// ---------------------------------------------------------------------------------------------- Cloud Sword

	/**
	 * Cloud Sword (Eisen Whip), l'épée d'Ohm, prêtre d'Enel, d'après l'anime : une lame de « nuage de fer » produite par
	 * un dial — longue lame fine et droite, bleu lavande à reflet clair et tranchant bleu ; toute petite garde ronde
	 * crème et or ; poignée bordeaux fine qui s'évase vers le pommeau ; énorme pommeau en boule bordeaux (le dial) cerclé
	 * d'une bande de pastilles blanches à point orange, deux filets crème au-dessus et au-dessous.
	 */
	void cloudSword() {
		katanaBlade(80, 0.8, 2.0, 1.55, MakeSwordModels::cloudBlade, hex(0x4A58C8), hex(0x8E9AD8), hex(0xC8D0F4));
		int[] g = {hex(0xF4E8A6), hex(0xD2BC62), hex(0x7A6424)};
		group = "Garde";
		// petite garde ovale : disque crème et or
		final double RX = 1.45, RZ = 1.25;
		double[] oval = new double[2 * 40];
		for (int i = 0; i < 40; i++) {
			double a = 2 * Math.PI * (i + 0.5) / 40;
			oval[2 * i] = RX * Math.cos(a);
			oval[2 * i + 1] = RZ * Math.sin(a);
		}
		tsubaPlate("Garde ovale", oval, gold(g, 0.0), (x, z) -> {
			double d = edgeDist(oval, x, z);
			int c = grain(mix(g[1], g[0], 0.6 - 0.25 * (x + z)), x, z, 0.05, 81);
			return d < 0.1 ? g[2] : (d < 0.28 ? mix(c, g[0], 0.4) : c);
		});
		box("Collet", -0.85, -0.35, -0.42, 0.85, 0.45, 0.42).all(gold(g, 0.05));
		// ---- poignée bordeaux, qui s'évase vers le pommeau
		group = "Poignée";
		Paint grip = (u, v, w, h) -> {
			double t = Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)));
			int c = mix(hex(0x2E0614), hex(0x6E1636), 0.2 + 0.75 * t);
			if (Math.abs(u / w - 0.35) < 0.1) c = mix(c, hex(0x9A3A5C), 0.35);   // reflet
			if (h > 4 && (v + 1.4 * u / w + 100) % 1.5 < 0.32) c = mix(c, hex(0x1C0410), 0.55);   // ruban enroulé
			return grain(c, u, v * 0.4, 0.04, 82);
		};
		// manche long (un poing et demi) : il dépasse de part et d'autre de la main, garde d'un côté, boule de l'autre
		double[][] segs = {{-1.3, -21.0, 0.95}, {-21.0, -22.0, 1.05}, {-22.0, -22.8, 1.2}, {-22.8, -23.4, 1.38}};
		for (int i = 0; i < segs.length; i++) {
			double r = segs[i][2], y0 = segs[i][1], y1 = segs[i][0];
			box("Poignée " + (i + 1), -r, y0, -r * 0.72, r, y1, r * 0.72).sharedFaces("cloud_poignee", grip, "north", "south", "east", "west");
			box("Poignée " + (i + 1) + " (arrondi)", -r * 0.72, y0, -r, r * 0.72, y1, r).sharedFaces("cloud_poignee", grip, "north", "south", "east", "west");
		}
		box("Bague", -1.12, -20.95, -1.12, 1.12, -20.35, 1.12).all(gold(g, 0.1));
		box("Bague (pans)", -1.12, -20.95, -1.12, 1.12, -20.35, 1.12).rot(0, 45, 0).all(gold(g, 0.1));
		// ---- pommeau : grosse boule (couches octogonales), bande de pastilles blanches à point orange
		group = "Pommeau";
		final double C = -26.2, R = 3.0, STEP = 0.6;
		int layers = (int) Math.ceil(2 * R / STEP);
		for (int i = 0; i < layers; i++) {
			double y0 = C - R + i * STEP, y1 = Math.min(C + R, y0 + STEP), yc = (y0 + y1) / 2;
			double r = Math.sqrt(Math.max(0.05, R * R - (yc - C) * (yc - C))) * 0.96;
			final double dyc = yc - C;
			Paint ball = (u, v, w, h) -> {
				double t = Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)));
				int c = mix(hex(0x34081A), hex(0x7C1C40), 0.15 + 0.8 * t * (0.6 + 0.4 * (dyc + R) / (2 * R)));
				double gy = dyc + (0.5 - v / h) * STEP;   // hauteur réelle sur la boule (les pastilles chevauchent deux couches)
				if (Math.abs(gy) < STEP * 1.1) {
					// pastilles blanches (deux par face), point orange au centre
					double k = (u / w * 2) % 1.0;
					if (Math.hypot((k - 0.5) / 0.32, gy / (STEP * 0.95)) < 1)
						return Math.hypot((k - 0.5) / 0.12, gy / (STEP * 0.38)) < 1 ? hex(0xF0782A) : hex(0xF4EEE4);
				}
				if (Math.abs(Math.abs(dyc) - STEP * 2.4) < STEP * 0.5 && Math.abs(v / h - 0.5) < 0.22) return hex(0xE8DCC8);   // filets crème
				return grain(c, u, v, 0.05, 83);
			};
			Paint cap = (u, v, w, h) -> grain(mix(hex(0x3A0A1E), hex(0x6A1834), 0.5), u, v, 0.05, 84);
			Box a = box(String.format(Locale.ROOT, "Pommeau %02d", i + 1), -r, y0, -r * 0.42, r, y1, r * 0.42);
			Box b = box(String.format(Locale.ROOT, "Pommeau %02d (travers)", i + 1), -r * 0.42, y0, -r, r * 0.42, y1, r);
			Box c = cbox(String.format(Locale.ROOT, "Pommeau %02d (biais)", i + 1), 0, (y0 + y1) / 2, 0, r * 0.82, (y1 - y0) / 2, r * 0.82).rot(0, 45, 0);
			for (Box bx : new Box[] {a, b, c}) {
				for (String f : new String[] {"north", "south", "east", "west"}) bx.face(f, ball);
				bx.face("up", cap);
				bx.face("down", cap);
			}
		}
	}

	/** Lame de nuage de fer (dos côté u = 0) : bleu lavande, reflet clair au milieu, tranchant bleu vif, veines de nuage. */
	static int cloudBlade(double u, double v, double w, double h, double fullW, double s) {
		double t = u / w, e = w - u;
		int c = mix(hex(0xB4BEEC), hex(0xDCE2FA), Math.max(0, 1 - Math.abs(t - 0.45) / 0.3));
		double n = noise(s * 0.35, u * 1.6, 85);
		if (n > 0.72) c = mix(c, hex(0xEEF1FD), (n - 0.72) * 2);                   // volutes claires du nuage
		if (t < 0.12) c = mix(c, hex(0x8C98D6), 0.6);                               // dos
		if (e < fullW * 0.2) c = mix(hex(0x5A68D0), hex(0x7E8AE0), e / (fullW * 0.2));   // tranchant bleu
		if (e < 0.06) c = hex(0x3E4AB8);
		return grain(c, s * 0.3, u * 0.3, 0.03, 86);
	}

	// ---------------------------------------------------------------------------------------------- Mogura

	static final int[] MG_GOLD = {hex(0xFFE46A), hex(0xE0B530), hex(0x7A5A10)};

	/**
	 * Mogura, le trident de Charlotte Katakuri, d'après l'anime et les répliques : longue hampe rouge sombre laquée,
	 * embout doré arrondi, collier de quatre bagues dorées bombées, tête en W à trois pointes (la centrale plus longue,
	 * les deux latérales écartées, encoches profondes entre elles) en acier sombre aux biseaux argentés sur tout le
	 * contour, arête claire au milieu de chaque pointe.
	 * Repère du bisento (lu de la même façon : MakeWeaponItem, MakeAce, HeldWeapons) : embout en y = 0, hampe jusqu'à
	 * y = 57, bagues de 57 à 60, tête jusqu'à y = 76,6 ; pointes écartées selon x, épaisseur selon z.
	 */
	void mogura() {
		int[] g = MG_GOLD;
		// ---- tête : contour (x, y) du W
		double[] poly = {
				-1.05, 59.8,   // col (sur les bagues)
				-3.0, 63.0,    // épaule
				-4.75, 73.4,   // pointe gauche
				-1.15, 64.3,   // encoche
				0.0, 76.6,     // pointe centrale
				1.15, 64.3,
				4.75, 73.4,    // pointe droite
				3.0, 63.0,
				1.05, 59.8};
		// axes des pointes (pour l'arête claire) : de la base vers chaque pointe
		double[][] ridges = {{-1.4, 61.2, -4.6, 72.9}, {0.0, 60.6, 0.0, 76.1}, {1.4, 61.2, 4.6, 72.9}};
		group = "Lame";
		final double BZ = 0.36, y0 = 59.5, y1 = 76.8, x0 = -5.0, x1 = 5.0;
		int strips = 6;
		for (int k = 0; k < strips; k++) {
			final double s0 = y0 + (y1 - y0) * k / strips, s1 = y0 + (y1 - y0) * (k + 1) / strips;
			Paint head = (u, v, w, h) -> {
				double x = x0 + u, y = s1 - v;
				if (!inside(poly, x, y)) return CLEAR;
				double d = edgeDist(poly, x, y);
				if (d < 0.07) return hex(0xFFFFFF);
				if (d < 0.42) return grain(mix(hex(0xF2F5F8), hex(0xAEB5BE), d / 0.42), x * 0.8, y * 0.8, 0.03, 71);   // biseau
				if (d < 0.5) return hex(0x5A5F68);
				// acier sombre, arête claire au milieu de chaque pointe
				double best = 1e9;
				for (double[] r : ridges) {
					double dx = r[2] - r[0], dy = r[3] - r[1], l2 = dx * dx + dy * dy;
					double t = Math.max(0, Math.min(1, ((x - r[0]) * dx + (y - r[1]) * dy) / l2));
					best = Math.min(best, Math.hypot(r[0] + t * dx - x, r[1] + t * dy - y));
				}
				int c = mix(hex(0x24262C), hex(0x40444C), noise(x * 0.9, y * 0.5, 72));
				if (best < 0.1) c = hex(0x8C939C);
				else if (best < 0.22) c = mix(c, hex(0x6A7079), 0.6);
				return grain(c, x, y, 0.08, 73);
			};
			box(String.format(Locale.ROOT, "Lame - tranche %d", k + 1), x0, s0, -BZ, x1, s1, BZ).ns(head);
		}
		// murets argent le long du contour (épaisseur vue de profil)
		int n = poly.length / 2;
		for (int i = 0; i < n; i++) {
			double ax = poly[2 * i], ay = poly[2 * i + 1], bx = poly[2 * ((i + 1) % n)], by = poly[2 * ((i + 1) % n) + 1];
			double dx = bx - ax, dy = by - ay, len = Math.hypot(dx, dy);
			if (len < 1e-6) continue;
			cbox(String.format(Locale.ROOT, "Lame - fil %02d", i + 1), (ax + bx) / 2, (ay + by) / 2, 0, 0.05, len / 2 + 0.03, BZ - 0.05)
					.rot(0, 0, -Math.toDegrees(Math.atan2(dx, dy))).allShared("mogura_fil", (u, v, w, h) -> grain(hex(0xD8DDE3), u, v, 0.05, 74));
		}

		// ---- collier de bagues dorées
		group = "Bagues";
		Paint ringP = (u, v, w, h) -> {
			double t = Math.sin(Math.PI * Math.max(0, Math.min(1, u / w))), b = Math.sin(Math.PI * Math.max(0, Math.min(1, v / h)));
			int c = mix(g[1], g[0], 0.2 + 0.7 * t * b);
			if (v < 0.07 || v > h - 0.07) c = mix(c, g[2], 0.6);
			return grain(c, u * 2, v * 2, 0.05, 75);
		};
		for (int i = 0; i < 4; i++) {
			double ya = 56.9 + i * 0.75, yb = ya + 0.75;
			box("Bague " + (i + 1), -1.05, ya, -0.76, 1.05, yb, 0.76).allShared("mogura_bague", ringP);
			box("Bague " + (i + 1) + " (arrondi)", -0.76, ya, -1.05, 0.76, yb, 1.05).allShared("mogura_bague", ringP);
		}

		// ---- hampe rouge sombre laquée (tronçons qui partagent leur texture), embout doré
		group = "Hampe";
		final double R = 0.6, ZR = R * 0.72;
		Paint lac = (u, v, w, h) -> {
			double t = Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)));
			int c = mix(hex(0x5E0E16), hex(0xB02A36), 0.15 + 0.8 * t);
			if (Math.abs(u / w - 0.35) < 0.08) c = mix(c, hex(0xD05058), 0.35);      // reflet de la laque
			return grain(c, u * 0.5, v * 0.25, 0.04, 76);
		};
		double[][] segs = {{0.8, 15.0}, {15.0, 29.0}, {29.0, 43.0}, {43.0, 57.1}};
		for (int i = 0; i < segs.length; i++) {
			box("Hampe " + (i + 1), -R, segs[i][0], -ZR, R, segs[i][1], ZR).sharedFaces("mogura_hampe", lac, "north", "south", "east", "west");
			box("Hampe " + (i + 1) + " (arrondi)", -ZR, segs[i][0], -R, ZR, segs[i][1], R).sharedFaces("mogura_hampe", lac, "north", "south", "east", "west");
		}
		Paint cap = gold(g, 0.05);
		box("Embout", -0.75, -0.2, -0.55, 0.75, 1.0, 0.55).allShared("mogura_embout", cap);
		box("Embout (arrondi)", -0.55, -0.2, -0.75, 0.55, 1.0, 0.75).allShared("mogura_embout", cap);
		box("Embout (bout)", -0.45, -0.55, -0.45, 0.45, -0.15, 0.45).all(cap);
	}

	// ---------------------------------------------------------------------------------------------- Bisento

	/**
	 * Bisento de Barbe Blanche, d'après les répliques : lame de glaive (tranchant argent bombé côté -x, dos droit noir côté
	 * +x, pointe en haut côté dos), limite en nuages festonnés entre l'argent et le noir, insert doré gravé en épi à la
	 * base ; douille dorée en trapèze (rangée de six rivets, serpent en méandre gravé, bagues en bas) ; longue hampe rouge
	 * laquée à spirales noires, jointure au tiers haut, embout arrondi.
	 * Même repère que l'ancien modèle (lu par BisentoLayer, HeldWeapons, MakeWeaponItem, MakeBusoSwords) : embout en y = 0,
	 * hampe jusqu'à y = 43, douille de 43 à 49,5, lame jusqu'à y = 65 ; tranchant côté -x, épaisseur selon z.
	 */
	void bisento() {
		int[] g = {hex(0xEDD772), hex(0xBE9F34), hex(0x5A4610)};
		// ---- lame (relevée sur la réplique) : tranchant presque droit qui s'évase, puis grand arrondi jusqu'à la pointe ;
		//      dos un peu courbé vers l'arrière
		final double YS = 49.25, YB = 48.3, BZ = 0.28;
		final double[] TIP = {2.85, 65.0};
		final int n = 16;
		double[] E0 = {-1.47, YB}, C0 = {-1.47, 55.5}, E1 = {-1.81, 59.8}, C1 = {-1.95, 63.2};
		double[] edge = new double[2 * (2 * n + 1)];
		for (int i = 0; i <= n; i++) {
			double[] a = bez(E0, C0, E1, i / (double) n);
			edge[2 * i] = a[0]; edge[2 * i + 1] = a[1];
		}
		for (int i = 1; i <= n; i++) {
			double[] b = bez(E1, C1, TIP, i / (double) n);
			edge[2 * (n + i)] = b[0]; edge[2 * (n + i) + 1] = b[1];
		}
		// dos : x = 1,48 au ras de la douille, courbe jusqu'à la pointe (12 points)
		java.util.function.DoubleUnaryOperator backX = y -> {
			double d = y - YS, k = (TIP[0] - 1.48 - 0.028 * (TIP[1] - YS)) / Math.pow(TIP[1] - YS, 2);
			return 1.48 + 0.028 * d + k * d * d;
		};
		final int nb = 12;
		double[] poly = Arrays.copyOf(edge, edge.length + 2 * nb);
		for (int i = 0; i < nb; i++) {
			double y = TIP[1] - (TIP[1] - YB) * (i + 1) / nb;
			poly[edge.length + 2 * i] = backX.applyAsDouble(y); poly[edge.length + 2 * i + 1] = y;
		}
		double[] arc = new double[edge.length / 2];
		for (int i = 1; i < arc.length; i++) arc[i] = arc[i - 1] + Math.hypot(edge[2 * i] - edge[2 * i - 2], edge[2 * i + 1] - edge[2 * i - 1]);
		final double IX0 = -0.53, IX1 = 0.53, IY0 = 48.6, IY1 = 53.6;      // insert doré, dans l'axe de la hampe
		group = "Lame";
		final int strips = 8;
		final double yb = YB, yt = TIP[1] + 0.1, x0 = -2.0, x1 = 2.95;
		for (int k = 0; k < strips; k++) {
			final double s0 = yb + (yt - yb) * k / strips, s1 = yb + (yt - yb) * (k + 1) / strips;
			Paint strip = (u, v, w, h) -> {
				double x = x0 + u, y = s1 - v;
				if (!inside(poly, x, y)) return CLEAR;
				if (x > IX0 && x < IX1 && y < IY1) return insert(g, IX0, IX1, IY1, x, y);
				// distance au tranchant, et position le long du tranchant (pour les festons)
				double best = 1e9, at = 0;
				for (int i = 0; i + 3 < edge.length; i += 2) {
					double ax = edge[i], ay = edge[i + 1], dx = edge[i + 2] - ax, dy = edge[i + 3] - ay, l2 = dx * dx + dy * dy;
					double t = Math.max(0, Math.min(1, ((x - ax) * dx + (y - ay) * dy) / l2));
					double ex = ax + t * dx - x, ey = ay + t * dy - y, d2 = ex * ex + ey * ey;
					if (d2 < best) { best = d2; at = arc[i / 2] + t * Math.sqrt(l2); }
				}
				double d = Math.sqrt(best);
				// limite en nuages : le noir avance vers le tranchant en lobes arrondis
				double f = ((at / 1.68) % 1.0 + 1) % 1.0;
				double bound = 1.42 - 0.67 * Math.sqrt(Math.max(0, 1 - Math.pow(2 * f - 1, 2)));
				if (d < bound) {
					int c = mix(hex(0xF4F6F8), hex(0xB7BEC7), Math.pow(d / bound, 1.2));
					if (d < 0.22) c = mix(hex(0xFFFFFF), hex(0xDCE1E6), d / 0.22);          // biseau du fil
					else if (d < 0.26) c = mix(c, hex(0x98A0A9), 0.45);
					if (bound - d < 0.05) c = hex(0x4E545C);
					return grain(c, x * 0.6, y * 0.6, 0.04, 60);
				}
				int c = mix(hex(0x1C1C20), hex(0x2D2E33), noise(x * 0.8, y * 0.5, 61));
				if (backX.applyAsDouble(y) - x < 0.1) c = hex(0x3C3E44);
				return grain(c, x, y, 0.08, 62);
			};
			box(String.format(Locale.ROOT, "Lame - tranche %d", k + 1), x0, s0, -BZ, x1, s1, BZ).ns(strip);
		}
		// murets : tranchant argent, dos sombre (épaisseur vue de profil)
		for (int i = 0; i + 3 < edge.length; i += 2) {
			double ax = edge[i], ay = edge[i + 1], bx = edge[i + 2], by = edge[i + 3];
			double dx = bx - ax, dy = by - ay, len = Math.hypot(dx, dy);
			cbox(String.format(Locale.ROOT, "Lame - fil %02d", i / 2 + 1), (ax + bx) / 2, (ay + by) / 2, 0, 0.05, len / 2 + 0.03, BZ - 0.04)
					.rot(0, 0, -Math.toDegrees(Math.atan2(dx, dy))).allShared("bis_fil", (u, v, w, h) -> grain(hex(0xE6EAEE), u, v, 0.05, 63));
		}
		for (int i = 0; i < 4; i++) {
			double ya = YB + (TIP[1] - YB) * i / 4, yc = YB + (TIP[1] - YB) * (i + 1) / 4;
			double xa = backX.applyAsDouble(ya), xc = backX.applyAsDouble(yc), dx = xc - xa, dy = yc - ya, len = Math.hypot(dx, dy);
			cbox("Lame - dos " + (i + 1), (xa + xc) / 2 - 0.05, (ya + yc) / 2, 0, 0.05, len / 2 + 0.02, BZ - 0.04)
					.rot(0, 0, -Math.toDegrees(Math.atan2(dx, dy))).allShared("bis_dos", (u, v, w, h) -> grain(hex(0x2C2E33), u, v, 0.08, 64));
		}
		box("Lame - insert doré", IX0, IY0, -BZ - 0.07, IX1, IY1, BZ + 0.07)
				.ns((u, v, w, h) -> insert(g, IX0, IX1, IY1, IX0 + u, IY1 - v))
				.sharedFaces("bis_insert_cote", gold(g, 0.03), "east", "west", "up");

		// ---- douille dorée : rebord à six rivets, corps en trapèze (serpent gravé), bague, collet
		group = "Douille";
		final double B0 = 44.0, B1 = 48.4, WB = 1.38, WT = 2.1, DZ = 0.92;
		final int RUNS = 7;
		final double RY0 = B1 - 0.5, SP = (RY0 - (B0 + 0.45)) / (RUNS - 1), BW = 0.15;
		Paint face = (u, v, w, h) -> {
			double x = -WT + u, y = B1 - v;
			double hw = WB + (WT - WB) * (y - B0) / (B1 - B0);
			if (Math.abs(x) > hw) return CLEAR;
			double tt = (x + hw) / (2 * hw);
			int c = grain(mix(g[1], g[0], 0.3 + 0.55 * Math.sin(Math.PI * tt)), x * 0.7, y * 0.7, 0.05, 65);
			double side = hw - Math.abs(x);
			if (side < 0.07 || y - B0 < 0.06) return mix(c, g[2], 0.6);
			if (B1 - y < 0.08) return mix(c, g[2], 0.7);                       // rainure sous le rebord
			if (Math.abs(side - 0.32) < 0.035) return mix(c, g[2], 0.55);       // filets des pans de côté
			if (side < 0.29) c = mix(c, g[1], 0.35);
			// serpent en méandre : tête en haut à gauche, va-et-vient horizontaux de haut en bas
			double sdf = snake(x, y, B0, B1, WB, WT, RUNS, RY0, SP) - BW;
			double hx = -(0.4 * (WB + (WT - WB) * (RY0 - B0) / (B1 - B0)) + 0.25) + 0.25;
			sdf = Math.min(sdf, Math.hypot(x - hx, y - RY0) - 0.25);
			if (Math.abs(sdf) < 0.04) return mix(c, g[2], 0.75);
			if (Math.abs(Math.hypot(x - hx + 0.02, y - RY0 - 0.06) - 0.07) < 0.03) return mix(c, g[2], 0.75);   // œil
			if (sdf < 0) c = mix(c, g[0], 0.3);
			return c;
		};
		box("Douille - corps", -WT, B0, -DZ, WT, B1, DZ).ns(face);
		for (int sgn = -1; sgn <= 1; sgn += 2) {
			double ax = sgn * WB, bx = sgn * WT, dx = bx - ax, dy = B1 - B0, len = Math.hypot(dx, dy);
			cbox("Douille - flanc " + (sgn < 0 ? "tranchant" : "dos"), (ax + bx) / 2, (B0 + B1) / 2, 0, 0.06, len / 2 + 0.02, DZ)
					.rot(0, 0, -Math.toDegrees(Math.atan2(dx, dy))).allShared("bis_flanc", gold(g, 0.04));
		}
		box("Douille - rebord", -2.22, B1, -1.02, 2.22, 49.25, 1.02).allShared("bis_rebord", gold(g, 0.05));
		for (int i = 0; i < 6; i++) {
			double x = -1.45 + i * 0.58;
			for (int side = 0; side < 2; side++) {
				boolean fr = side == 0;
				double z = fr ? 1.02 : -1.02;
				box(String.format(Locale.ROOT, "Douille - rivet %d%s", i + 1, fr ? " (avant)" : " (arrière)"), x - 0.17, 48.66, z, x + 0.17, 49.0,
						z + (fr ? 0.12 : -0.12)).face(fr ? "south" : "north", setting(g[0], g[1], g[2]))
						.sharedFaces("bis_rivet_cote", gold(g, 0.02), "east", "west", "up", "down");
			}
		}
		Paint ringP = (u, v, w, h) -> {
			int c = gold(g, 0.05).at(u, v, w, h);
			if (Math.abs(v - h / 2) < 0.04) c = mix(c, g[2], 0.55);
			return c;
		};
		box("Douille - bague", -1.62, 43.0, -1.0, 1.62, B0, 1.0).allShared("bis_bague", ringP);
		box("Douille - collet", -1.2, 41.95, -0.82, 1.2, 43.05, 0.82).allShared("bis_collet", gold(g, 0.05));

		// ---- hampe rouge laquée, spirales noires (une vraie hélice tout autour), jointure, embout arrondi
		group = "Hampe";
		final double R = 0.65, ZR = R * 0.72;
		double[][] segs = {{0.8, 10.87}, {10.87, 20.93}, {20.93, 31.0}, {32.4, 42.1}};
		for (int i = 0; i < segs.length; i++) {
			Box a = box("Hampe " + (i + 1), -R, segs[i][0], -ZR, R, segs[i][1], ZR);
			Box b = box("Hampe " + (i + 1) + " (arrondi)", -ZR, segs[i][0], -R, ZR, segs[i][1], R);
			for (int f = 0; f < 4; f++) {
				a.sharedFaces("bis_hampe_a" + f, helix(R, ZR, FACES[f]), FACES[f]);
				b.sharedFaces("bis_hampe_b" + f, helix(ZR, R, FACES[f]), FACES[f]);
			}
		}
		Paint joint = (u, v, w, h) -> {
			int c = grain(mix(hex(0x6E0F18), hex(0xB02634), Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)))), u, v, 0.05, 68);
			if (v < 0.1 || v > h - 0.1) c = mix(c, hex(0x120607), 0.85);
			return c;
		};
		box("Jointure", -R - 0.1, 31.0, -ZR - 0.1, R + 0.1, 32.4, ZR + 0.1).allShared("bis_jointure", joint);
		box("Jointure (arrondi)", -ZR - 0.1, 31.0, -R - 0.1, ZR + 0.1, 32.4, R + 0.1).allShared("bis_jointure", joint);
		box("Embout", -R - 0.15, -0.3, -ZR - 0.15, R + 0.15, 0.85, ZR + 0.15).allShared("bis_embout", joint);
		box("Embout (arrondi)", -ZR - 0.15, -0.3, -R - 0.15, ZR + 0.15, 0.85, R + 0.15).allShared("bis_embout", joint);
		box("Embout (bout)", -0.5, -0.6, -0.5, 0.5, -0.25, 0.5).allShared("bis_embout_bout",
				(u, v, w, h) -> grain(mix(hex(0x5E0C14), hex(0x9A1E2A), Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)))), u, v, 0.05, 70));
	}

	/** Laque rouge de la hampe du bisento : une fine spirale noire qui fait le tour (hélice continue d'une face à l'autre). */
	static Paint helix(double xh, double zh, String face) {
		return (u, v, w, h) -> {
			double x, z;
			switch (face) {
				case "north" -> { x = xh - u; z = -zh; }
				case "south" -> { x = -xh + u; z = zh; }
				case "east" -> { x = xh; z = zh - u; }
				default -> { x = -xh; z = -zh + u; }
			}
			double turn = Math.atan2(z, x) / (2 * Math.PI);
			double pitch = h / 2;                     // deux tours par tronçon : la spirale continue d'un tronçon à l'autre
			double sp = (((h - v) / pitch + turn) % 1.0 + 1) % 1.0;
			double t = Math.sin(Math.PI * Math.max(0, Math.min(1, u / w)));
			int c = grain(mix(hex(0x7A111A), hex(0xC4303A), 0.2 + 0.75 * t), u * 0.5, v * 0.3, 0.05, 66);
			if (sp < 0.035) c = mix(c, hex(0x140607), 0.88);
			return c;
		};
	}

	/** Distance au tracé du serpent de la douille du bisento (va-et-vient horizontaux reliés par des demi-cercles). */
	static double snake(double x, double y, double b0, double b1, double wb, double wt, int runs, double ry0, double sp) {
		double[] ys = new double[runs], ext = new double[runs];
		for (int i = 0; i < runs; i++) {
			ys[i] = ry0 - i * sp;
			ext[i] = 0.4 * (wb + (wt - wb) * (ys[i] - b0) / (b1 - b0)) + 0.25;
		}
		double r = sp / 2, best = 1e9;
		double start = -ext[0] + 0.25;                // la tête
		for (int i = 0; i < runs; i++) {
			boolean right = i % 2 == 0;               // la 1re passe va vers la droite
			double end = i + 1 < runs ? (right ? 1 : -1) * (Math.min(ext[i], ext[i + 1]) - r) : (right ? 1 : -1) * (ext[i] - r);
			double lo = Math.min(start, end), hi = Math.max(start, end);
			best = Math.min(best, Math.hypot(Math.max(lo, Math.min(hi, x)) - x, y - ys[i]));
			if (i + 1 < runs) {
				double cy = (ys[i] + ys[i + 1]) / 2;
				if (right ? x >= end : x <= end) best = Math.min(best, Math.abs(Math.hypot(x - end, y - cy) - r));
			}
			start = end;
		}
		return best;
	}

	/** Insert doré de la lame du bisento : bord, filet intérieur, tige et épis gravés. */
	static int insert(int[] g, double ix0, double ix1, double iy1, double x, double y) {
		double wd = ix1 - ix0, lx = (x - ix0) / wd, ax = Math.abs(lx - 0.5) * wd;
		int c = grain(mix(g[1], g[0], 0.45 + 0.4 * Math.sin(Math.PI * lx)), x * 3, y * 3, 0.04, 69);
		double bx = Math.min(lx, 1 - lx) * wd, by = iy1 - y;
		if (bx < 0.05 || by < 0.05) return mix(c, g[2], 0.55);
		if (Math.abs(bx - 0.11) < 0.025 || Math.abs(by - 0.11) < 0.025) return mix(c, g[2], 0.5);
		if (bx > 0.14 && by > 0.14) {
			if (ax < 0.025) return mix(c, g[2], 0.6);                               // tige
			double ch = ((y * 2.0 - ax * 2.2) % 1.0 + 1) % 1.0;                      // épis en V
			if (ch < 0.2) return mix(c, g[2], 0.6);
		}
		return c;
	}

	// =================================================================================================== écriture

	void write(String nom, String title, Path out, Path png, Path preview) throws Exception {
		// zones de texture
		Map<String, double[]> sizeU = new LinkedHashMap<>();       // clé -> taille (unités)
		Map<String, Paint> paintOf = new HashMap<>();
		for (Box b : boxes)
			for (Map.Entry<String, Paint> e : b.paint.entrySet()) {
				String k = b.key.containsKey(e.getKey()) ? b.key.get(e.getKey()) : b.name + "#" + e.getKey() + "#" + System.identityHashCode(b);
				if (!sizeU.containsKey(k)) { sizeU.put(k, b.dims(e.getKey())); paintOf.put(k, e.getValue()); }
			}
		double D = startDensity;
		Map<String, int[]> rect = null;
		while (rect == null) {
			rect = pack(sizeU, D);
			if (rect == null) D *= 0.92;
		}
		BufferedImage img = new BufferedImage(TEX, TEX, BufferedImage.TYPE_INT_ARGB);
		for (Map.Entry<String, int[]> e : rect.entrySet()) {
			int[] r = e.getValue();
			double[] s = sizeU.get(e.getKey());
			Paint p = paintOf.get(e.getKey());
			for (int y = -1; y <= r[3]; y++)
				for (int x = -1; x <= r[2]; x++) {
					int cx = Math.max(0, Math.min(r[2] - 1, x)), cy = Math.max(0, Math.min(r[3] - 1, y));
					double u = (cx + 0.5) / r[2] * s[0], v = (cy + 0.5) / r[3] * s[1];
					int px = r[0] + x, py = r[1] + y;
					if (px >= 0 && py >= 0 && px < TEX && py < TEX) img.setRGB(px, py, p.at(u, v, s[0], s[1]));
				}
		}
		for (Box b : boxes)
			for (String f : b.paint.keySet()) {
				String k = b.key.containsKey(f) ? b.key.get(f) : b.name + "#" + f + "#" + System.identityHashCode(b);
				int[] r = rect.get(k);
				b.uv.put(f, b.mirror.contains(f) ? new int[] {r[0] + r[2], r[1], r[0], r[1] + r[3]} : new int[] {r[0], r[1], r[0] + r[2], r[1] + r[3]});
			}
		ByteArrayOutputStream bo = new ByteArrayOutputStream();
		ImageIO.write(img, "png", bo);
		Files.write(png, bo.toByteArray());

		// .bbmodel
		StringBuilder els = new StringBuilder();
		Map<String, List<String>> children = new LinkedHashMap<>();
		int idx = 0;
		for (Box b : boxes) {
			String uuid = UUID.nameUUIDFromBytes((nom + "/" + idx++ + "/" + b.name).getBytes(StandardCharsets.UTF_8)).toString();
			children.computeIfAbsent(b.group, g -> new ArrayList<>()).add(uuid);
			StringBuilder fs = new StringBuilder();
			for (String f : FACES) {
				if (fs.length() > 0) fs.append(",");
				int[] uv = b.uv.get(f);
				if (uv == null) fs.append("\"").append(f).append("\":{\"uv\":[0,0,0,0],\"texture\":null}");
				else fs.append(String.format(Locale.ROOT, "\"%s\":{\"uv\":[%d,%d,%d,%d],\"texture\":0}", f, uv[0], uv[1], uv[2], uv[3]));
			}
			if (els.length() > 0) els.append(",\n");
			els.append(String.format(Locale.ROOT,
					"{\"name\":%s,\"type\":\"cube\",\"box_uv\":false,\"rescale\":false,\"locked\":false,\"render_order\":\"default\","
							+ "\"from\":[%s,%s,%s],\"to\":[%s,%s,%s],\"autouv\":0,\"color\":%d,\"origin\":[%s,%s,%s],\"rotation\":[%s,%s,%s],"
							+ "\"faces\":{%s},\"uuid\":\"%s\"}",
					q(b.name), n(b.from[0]), n(b.from[1]), n(b.from[2]), n(b.to[0]), n(b.to[1]), n(b.to[2]), groups.indexOf(b.group) % 8,
					n(b.origin[0]), n(b.origin[1]), n(b.origin[2]), n(b.rot[0]), n(b.rot[1]), n(b.rot[2]), fs, uuid));
		}
		StringBuilder out2 = new StringBuilder();
		for (String g : groups) {
			if (out2.length() > 0) out2.append(",");
			String gu = UUID.nameUUIDFromBytes((nom + "/groupe/" + g).getBytes(StandardCharsets.UTF_8)).toString();
			out2.append("{\"name\":").append(q(g)).append(",\"origin\":[0,0,0],\"color\":").append(groups.indexOf(g) % 8)
					.append(",\"uuid\":\"").append(gu).append("\",\"export\":true,\"mirror_uv\":false,\"isOpen\":false,\"locked\":false,")
					.append("\"visibility\":true,\"autouv\":0,\"children\":[");
			List<String> ch = children.get(g);
			for (int i = 0; i < ch.size(); i++) out2.append(i > 0 ? "," : "").append("\"").append(ch.get(i)).append("\"");
			out2.append("]}");
		}
		String texUuid = UUID.nameUUIDFromBytes((nom + "/texture").getBytes(StandardCharsets.UTF_8)).toString();
		String json = "{\"meta\":{\"format_version\":\"4.10\",\"model_format\":\"free\",\"box_uv\":false},"
				+ "\"name\":" + q(title) + ",\"model_identifier\":\"" + nom + "\",\"visible_box\":[1,1,0],"
				+ "\"resolution\":{\"width\":" + TEX + ",\"height\":" + TEX + "},\n\"elements\":[\n" + els + "\n],\n"
				+ "\"outliner\":[" + out2 + "],\n"
				+ "\"textures\":[{\"path\":\"\",\"name\":\"" + nom + "_texture.png\",\"folder\":\"\",\"namespace\":\"\",\"id\":\"0\","
				+ "\"width\":" + TEX + ",\"height\":" + TEX + ",\"uv_width\":" + TEX + ",\"uv_height\":" + TEX + ",\"particle\":false,"
				+ "\"render_mode\":\"default\",\"render_sides\":\"auto\",\"visible\":true,\"internal\":true,\"saved\":true,\"mode\":\"bitmap\","
				+ "\"uuid\":\"" + texUuid + "\",\"source\":\"data:image/png;base64," + Base64.getEncoder().encodeToString(bo.toByteArray()) + "\"}]}\n";
		Files.writeString(out, json, StandardCharsets.UTF_8);
		System.out.printf(Locale.ROOT, "%s : %d cubes, %d zones de texture, %.1f px par unité -> %s%n", nom, boxes.size(), rect.size(), D, out);
		if (preview != null) ImageIO.write(preview(img), "png", preview.toFile());
	}

	/** Rangement en étagères (1 px de marge autour de chaque zone). null si ça ne tient pas. */
	static Map<String, int[]> pack(Map<String, double[]> sizeU, double D) {
		List<String> keys = new ArrayList<>(sizeU.keySet());
		Map<String, int[]> wh = new HashMap<>();
		for (String k : keys) {
			double[] s = sizeU.get(k);
			wh.put(k, new int[] {Math.max(1, (int) Math.ceil(s[0] * D)), Math.max(1, (int) Math.ceil(s[1] * D))});
		}
		keys.sort((a, b) -> wh.get(b)[1] != wh.get(a)[1] ? wh.get(b)[1] - wh.get(a)[1] : wh.get(b)[0] - wh.get(a)[0]);
		Map<String, int[]> r = new LinkedHashMap<>();
		int x = 0, y = 0, rowH = 0;
		for (String k : keys) {
			int[] s = wh.get(k);
			if (s[0] + 2 > TEX) return null;
			if (x + s[0] + 2 > TEX) { x = 0; y += rowH; rowH = 0; }
			if (y + s[1] + 2 > TEX) return null;
			r.put(k, new int[] {x + 1, y + 1, s[0], s[1]});
			x += s[0] + 2;
			rowH = Math.max(rowH, s[1] + 2);
		}
		return r;
	}

	/** Vue de face (caméra côté +z) et de profil (côté +x), avec tampon de profondeur. */
	BufferedImage preview(BufferedImage tex) {
		double[] min = {1e9, 1e9, 1e9}, max = {-1e9, -1e9, -1e9};
		for (Box b : boxes) for (int i = 0; i < 3; i++) { min[i] = Math.min(min[i], b.from[i] - 3); max[i] = Math.max(max[i], b.to[i] + 3); }
		double sc = 14;
		int W = (int) ((max[1] - min[1]) * sc), Hf = (int) ((max[0] - min[0]) * sc), Hp = (int) ((max[2] - min[2]) * sc) + 40;
		int Hb = 300;   // vue 3 : la garde vue du côté de la lame
		BufferedImage out = new BufferedImage(W, Hf + Hp + Hb, BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < out.getHeight(); y++) for (int x = 0; x < W; x++) out.setRGB(x, y, y < Hf ? 0x8FB8D8 : y < Hf + Hp ? 0x9CC49A : 0xC8B89A);
		double[][] zb = new double[W][Hf + Hp + Hb];
		for (double[] col : zb) Arrays.fill(col, -1e9);
		for (int view = 0; view < 3; view++)
			for (Box b : boxes) {
				double[][] R = MakeAce.rotZYX(Math.toRadians(b.rot[0]), Math.toRadians(b.rot[1]), Math.toRadians(b.rot[2]));
				for (String f : b.uv.keySet()) {
					double[][] c = MakeAce.corners(f, b.from, b.to);
					int[] uv = b.uv.get(f);
					double[] nrm = MakeAce.mulv(R, MakeAce.normal(f));
					if (view == 2 && (b.origin[1] > -0.25 || b.origin[1] < -3)) continue;
					double light = 0.55 + 0.45 * Math.max(0, view == 0 ? nrm[2] * 0.8 + nrm[1] * 0.3 : view == 1 ? nrm[0] * 0.8 + nrm[1] * 0.3 : nrm[1] * 0.8 + nrm[0] * 0.3);
					double[] dd = b.dims(f);
					int steps = (int) Math.max(40, Math.max(dd[0], dd[1]) * sc * 1.6);
					for (int i = 0; i <= steps; i++)
						for (int j = 0; j <= steps; j++) {
							double a = i / (double) steps, bb = j / (double) steps;
							double[] p = new double[3];
							for (int k = 0; k < 3; k++) {
								double top = c[0][k] + (c[1][k] - c[0][k]) * a, bot = c[2][k] + (c[3][k] - c[2][k]) * a;
								p[k] = top + (bot - top) * bb - b.origin[k];
							}
							p = MakeAce.mulv(R, p);
							for (int k = 0; k < 3; k++) p[k] += b.origin[k];
							int tu = (int) Math.floor(uv[0] + (uv[2] - uv[0]) * Math.min(0.999, a)), tv = (int) Math.floor(uv[1] + (uv[3] - uv[1]) * Math.min(0.999, bb));
							tu = Math.max(0, Math.min(TEX - 1, tu)); tv = Math.max(0, Math.min(TEX - 1, tv));
							int col = tex.getRGB(tu, tv);
							if ((col >>> 24) < 26) continue;
							// l'épée est couchée : y (longueur) vers la droite
							int sx = (int) ((p[1] - min[1]) * sc);
							int sy, depth;
							double z;
							if (view == 0) { sy = (int) ((max[0] - p[0]) * sc); z = p[2]; }
							else if (view == 1) { sy = Hf + 20 + (int) ((max[2] - p[2]) * sc); z = p[0]; }
							else { sx = W / 2 + (int) (p[0] * 36); sy = Hf + Hp + Hb / 2 + (int) (p[2] * 36); z = p[1]; }
							if (sx < 0 || sy < 0 || sx >= W || sy >= out.getHeight()) continue;
							if (z < zb[sx][sy]) continue;
							zb[sx][sy] = z;
							out.setRGB(sx, sy, mul(col, light) & 0xFFFFFF);
						}
				}
			}
		return out;
	}

	static String q(String s) {
		StringBuilder b = new StringBuilder("\"");
		for (char ch : s.toCharArray()) {
			if (ch == '"' || ch == '\\') b.append('\\').append(ch);
			else if (ch > 126) b.append(String.format("\\u%04x", (int) ch));
			else b.append(ch);
		}
		return b.append('"').toString();
	}

	static String n(double v) {
		String s = String.format(Locale.ROOT, "%.4f", v);
		s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
		return s.equals("-0") ? "0" : s;
	}

	/** Armes de cet outil : nom de l'objet -> {fichier .bbmodel, titre Blockbench}. */
	static final Map<String, String[]> SWORDS = new LinkedHashMap<>();
	static {
		SWORDS.put("yoru", new String[] {"Yoru_ShookPiece.bbmodel", "Yoru - Dracule Mihawk | ShookPiece"});
		SWORDS.put("yubashiri", new String[] {"Yubashiri_ShookPiece.bbmodel", "Yubashiri - Roronoa Zoro | ShookPiece"});
		SWORDS.put("wado_ichimonji", new String[] {"Wado_Ichimonji_ShookPiece.bbmodel", "Wado Ichimonji - Roronoa Zoro | ShookPiece"});
		SWORDS.put("shisui", new String[] {"Shisui_ShookPiece.bbmodel", "Shisui - Roronoa Zoro | ShookPiece"});
		SWORDS.put("sandai_kitetsu", new String[] {"Sandai_Kitetsu_ShookPiece.bbmodel", "Sandai Kitetsu - Roronoa Zoro | ShookPiece"});
		SWORDS.put("marine_saber", new String[] {"Marine_Saber_ShookPiece.bbmodel", "Sabre de la Marine | ShookPiece"});   // tools/MakeMarineSaber.java
		SWORDS.put("enma", new String[] {"Enma_ShookPiece.bbmodel", "Enma - Roronoa Zoro | ShookPiece"});
		SWORDS.put("ame_no_habakiri", new String[] {"Ame_no_Habakiri_ShookPiece.bbmodel", "Ame no Habakiri - Kozuki Oden | ShookPiece"});
		SWORDS.put("yakuza_kasen", new String[] {"Yakuza_Kasen_ShookPiece.bbmodel", "Yakuza Kasen - Fujitora | ShookPiece"});
		SWORDS.put("shigure", new String[] {"Shigure_ShookPiece.bbmodel", "Shigure - Tashigi | ShookPiece"});
		SWORDS.put("kiribachi", new String[] {"Kiribachi_ShookPiece.bbmodel", "Kiribachi - Arlong | ShookPiece"});
		SWORDS.put("kikoku", new String[] {"Kikoku_ShookPiece.bbmodel", "Kikoku - Trafalgar Law | ShookPiece"});
		SWORDS.put("funkfreed", new String[] {"Funkfreed_ShookPiece.bbmodel", "Funkfreed - Spandam | ShookPiece"});
		SWORDS.put("gryphon", new String[] {"Gryphon_ShookPiece.bbmodel", "Gryphon - Shanks | ShookPiece"});
		SWORDS.put("mogura", new String[] {"Mogura_ShookPiece.bbmodel", "Mogura - Charlotte Katakuri | ShookPiece"});
		SWORDS.put("cloud_sword", new String[] {"Cloud_Sword_ShookPiece.bbmodel", "Cloud Sword (Eisen Whip) - Ohm | ShookPiece"});
		// épées des officiers de la Marine : tools/MakeMarineOfficerSwords.java
		SWORDS.put("sabre_lieutenant", new String[] {"Sabre_Lieutenant_ShookPiece.bbmodel", "Sabre de lieutenant de la Marine | ShookPiece"});
		SWORDS.put("rapiere_commandant", new String[] {"Rapiere_Commandant_ShookPiece.bbmodel", "Rapière de commandant de la Marine | ShookPiece"});
		SWORDS.put("sabre_capitaine", new String[] {"Sabre_Capitaine_ShookPiece.bbmodel", "Sabre de capitaine de la Marine | ShookPiece"});
	}

	/** Chemin du .bbmodel d'une arme de cet outil (null si l'arme n'en vient pas) ; lu par MakeWeaponItem et MakeBusoSwords. */
	static Path bbmodel(String nom) {
		String[] s = SWORDS.get(nom);
		if (s == null && nom.startsWith("forge_")) return ROOT.resolve("tools/forge/custom/" + nom + ".bbmodel");   // MakeForgeCustom
		return s == null ? null : ROOT.resolve("tools/" + nom + "/" + s[0]);
	}

	public static void main(String[] args) throws Exception {
		String nom = args.length > 0 ? args[0] : "yoru";
		if (nom.equals("bisento")) {
			// bisento de Barbe Blanche : même fichier que l'ancien modèle (lu par MakeAce, MakeWeaponItem, MakeBusoSwords)
			MakeSwordModels m = new MakeSwordModels();
			m.startDensity = 40;   // pièces courtes (hampe en tronçons) : plus de détail pour le serpent et les épis
			m.bisento();
			m.write(nom, "Bisento - Barbe Blanche | ShookPiece", ROOT.resolve("tools/bisento/Bisento_Barbe_Blanche_Lame_Fidele.bbmodel"),
					ROOT.resolve("tools/bisento/bisento_texture.png"), args.length > 1 ? Path.of(args[1]) : null);
			return;
		}
		if (!SWORDS.containsKey(nom)) throw new IllegalArgumentException("arme inconnue : " + nom + " (" + SWORDS.keySet() + ")");
		MakeSwordModels m = new MakeSwordModels();
		Path dir = ROOT.resolve("tools/" + nom);
		Files.createDirectories(dir);
		Path preview = args.length > 1 ? Path.of(args[1]) : null;
		switch (nom) {
			case "yoru" -> m.yoru();
			case "yubashiri" -> m.yubashiri();
			case "wado_ichimonji" -> m.wado();
			case "shisui" -> m.shisui();
			case "enma" -> m.enma();
			case "ame_no_habakiri" -> m.ameNoHabakiri();
			case "yakuza_kasen" -> m.yakuzaKasen();
			case "shigure" -> m.shigure();
			case "kiribachi" -> m.kiribachi();
			case "kikoku" -> m.kikoku();
			case "funkfreed" -> m.funkfreed();
			case "gryphon" -> m.gryphon();
			case "cloud_sword" -> m.cloudSword();
			case "mogura" -> {
				m.startDensity = 30;   // hampe en tronçons : plus de détail pour la tête
				m.mogura();
			}
			default -> m.kitetsu();
		}
		m.write(nom, SWORDS.get(nom)[1], bbmodel(nom), dir.resolve(nom + "_texture.png"), preview);
	}
}
