/*
 * Gol D. Roger (boss / PNJ) : génère tout le visuel à partir d'une seule description du modèle.
 *
 *   java tools/MakeRoger.java            (depuis la racine du projet, JDK 25 ; aucune dépendance)
 *
 * Produit :
 *   - src/client/java/minepiece/noah/client/render/RogerModels.java       géométrie pour Minecraft
 *   - src/client/resources/assets/minepiece/textures/entity/roger.png      texture (déclarée TEX, PNG en TEX*K)
 *   - src/client/resources/assets/minepiece/textures/item/roger_spawn_egg.png
 *   - tools/roger/Roger_MinePiece.bbmodel                                  modèle Blockbench (Modded Entity) modifiable
 *   - tools/roger/apercu_*.png                                             aperçus : face, dos, profils, trois quarts, gros plans, pose
 *
 * Proportions EXACTES d'un skin Minecraft (Steve) : tête 8x8x8, torse 8x12x4, bras et jambes 4x12x4, 32 px = 2 blocs.
 * Dépassent de la silhouette : cheveux, moustache, manteau de capitaine (col, épaulettes, pans). Le sabre est un modèle à part (Blockbench).
 * Les formes courbes (franges, volants, pointes de cheveux) sont découpées par la transparence de la texture.
 * Unités : 1 = 1/16 de bloc, y vers le BAS, pieds en y = 24. Les animations sont dans RogerRenderer.java.
 */
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import javax.imageio.ImageIO;

public class MakeRoger {
	static final Path ROOT = Path.of(System.getProperty("user.dir"));
	static final Path OUT_JAVA = ROOT.resolve("src/client/java/minepiece/noah/client/render/RogerModels.java");
	static final Path OUT_TEX = ROOT.resolve("src/client/resources/assets/minepiece/textures/entity/roger.png");
	static final Path OUT_EGG = ROOT.resolve("src/client/resources/assets/minepiece/textures/item/roger_spawn_egg.png");
	static final Path OUT_TOOLS = ROOT.resolve("tools/roger");

	static int TEX = 128;
	static final int K = 8;
	static final int NONE = -1;

	// ==================================================================== couleurs
	static int C(String h) { return Integer.parseInt(h.substring(1), 16); }
	static final int SKIN = C("#dca274"), SKIN_S = C("#bb8156"), SKIN_D = C("#8a5536"), SKIN_HI = C("#efc093");
	static final int HAIR = C("#17120f"), HAIR_S = C("#0c0908"), HAIR_HI = C("#3b302a");
	static final int EYE_W = C("#f3eee4"), PUPIL = C("#1a0f0c"), MOUTH_D = C("#3c1410"), TEETH = C("#f6f2ea"), TEETH_S = C("#c9c1b2");
	static final int SHIRT = C("#de7590"), SHIRT_S = C("#bf5874"), SHIRT_D = C("#8c3a55"), SHIRT_HI = C("#f29db2");
	static final int COAT = C("#ab1a2e"), COAT_S = C("#861224"), COAT_D = C("#5c0a18"), COAT_HI = C("#c93042");
	static final int LINING = C("#2f2b36"), LINING_D = C("#1b1920"), LINING_L = C("#433e4c");
	static final int GOLD = C("#e6b52e"), GOLD_D = C("#a47616"), GOLD_HI = C("#fff0a2");
	static final int SASH = C("#f0ba44"), SASH_S = C("#cb912c"), SASH_D = C("#94661a"), SASH_HI = C("#fbd67e");
	static final int PANTS = C("#e49c2e"), PANTS_S = C("#bd7a1e"), PANTS_D = C("#865412"), PANTS_HI = C("#f5bb58");
	static final int RUFFLE = C("#ece8df"), RUFFLE_S = C("#bdb7ab"), RUFFLE_D = C("#8f897e");
	static final int BOOT = C("#5b3421"), BOOT_D = C("#391f13"), BOOT_HI = C("#7d4a30"), SOLE = C("#2a1a10");
	static final int BELT = C("#7b3b25"), BELT_D = C("#4e2214"), METAL = C("#b59a6a"), METAL_D = C("#6e5a38");
	static final int PEARL = C("#e8e4da"), PEARL_S = C("#a9a396");

	static Random rnd = new Random(11);

	static int r(int c) { return (c >> 16) & 255; }
	static int g(int c) { return (c >> 8) & 255; }
	static int b(int c) { return c & 255; }
	static int rgb(int r, int g, int b) { return (cl(r) << 16) | (cl(g) << 8) | cl(b); }
	static int cl(int v) { return Math.max(0, Math.min(255, v)); }
	static double clamp(double v, double a, double b) { return Math.max(a, Math.min(b, v)); }

	static int mix(int a, int b, double t) {
		t = clamp(t, 0, 1);
		return rgb((int) (r(a) + (r(b) - r(a)) * t), (int) (g(a) + (g(b) - g(a)) * t), (int) (b(a) + (b(b) - b(a)) * t));
	}

	static int noise(int c, int n) {
		int d = rnd.nextInt(2 * n + 1) - n;
		return rgb(r(c) + d, g(c) + d, b(c) + d);
	}

	static double frac(double v) { return v - Math.floor(v); }

	/** Hachage déterministe 0..1 (grain de barbe, etc.). */
	static double hash(double x, double y) {
		double h = Math.sin(x * 127.1 + y * 311.7) * 43758.5453;
		return frac(h);
	}

	// ==================================================================== peintres  p(face, s, t, W, H) -> couleur | NONE
	interface P { int p(String f, double s, double t, double W, double H); }

	static P flat(int c) {
		return (f, s, t, W, H) -> {
			if (f.equals("top")) return mix(c, 0xffffff, 0.06);
			if (f.equals("bottom")) return mix(c, 0, 0.3);
			return mix(c, 0, 0.15 * t);
		};
	}

	static final P GOLDP = (f, s, t, W, H) -> {
		if (f.equals("top")) return (Math.pow(s - 0.35, 2) + Math.pow(t - 0.35, 2) < 0.05) ? GOLD_HI : GOLD;
		if (f.equals("bottom")) return GOLD_D;
		return mix(GOLD, GOLD_D, t);
	};

	static final P BEAD_GOLD = (f, s, t, W, H) -> {
		double d = Math.hypot(s - 0.35, t - 0.35);
		return d < 0.22 ? GOLD_HI : mix(GOLD, GOLD_D, Math.hypot(s - 0.5, t - 0.5) * 1.6);
	};

	static final P PEARLP = (f, s, t, W, H) -> {
		double d = Math.hypot(s - 0.35, t - 0.35);
		return d < 0.2 ? 0xffffff : mix(PEARL, PEARL_S, Math.hypot(s - 0.5, t - 0.5) * 1.5);
	};

	static final P FRINGE = (f, s, t, W, H) -> {
		if (f.equals("bottom")) return GOLD_D;
		return s > 0.3 ? mix(GOLD_HI, GOLD_D, t) : GOLD_D;
	};

	// ---------------------------------------------------------------- tête
	static int hairTex(double x, double y) {
		double k = frac(x * 0.85 + y * 0.18 + Math.sin(y * 1.2 + x * 0.7) * 0.35);
		if (k < 0.07) return HAIR_HI;
		if (k > 0.72) return HAIR_S;
		return HAIR;
	}

	/** Bouche : grand sourire carnassier, dents serrées (x -4..4, y 0..8 du haut de la tête). */
	static int grin(double x, double y) {
		double ax = Math.abs(x);
		if (y < 5.78 || y > 7.0) return NONE;
		double wt = 2.75 - Math.pow(Math.max(0, y - 6.0), 1.3) * 1.1;   // large en haut, s'arrondit vers le bas
		if (ax > wt) return NONE;
		if (ax > wt - 0.2 || y < 5.9 || y > 6.86) return MOUTH_D;       // lèvres
		if (y < 6.34) {                                                  // rangée du haut
			if (frac(x * 1.55 + 0.5) < 0.1) return TEETH_S;
			return ax > wt - 0.55 ? mix(TEETH, TEETH_S, 0.55) : TEETH;
		}
		if (y < 6.44) return MOUTH_D;                                    // jonction des mâchoires
		if (frac(x * 1.7) < 0.1) return TEETH_S;
		return ax > wt - 0.5 ? mix(TEETH, TEETH_S, 0.6) : mix(TEETH, TEETH_S, 0.12);
	}

	/** Visage 8 x 8 (x -4 droite du perso .. 4, y 0 haut .. 8). */
	static int face(double x, double y) {
		double ax = Math.abs(x);
		// frange irrégulière ; les cheveux descendent sur les tempes
		double hl = 1.15 + 0.6 * Math.abs(Math.sin(x * 1.7 + 0.6)) + 0.25 * Math.abs(Math.sin(x * 4.1));
		if (ax > 2.9) hl = Math.max(hl, 1.2 + (ax - 2.9) * 2.4);
		if (y < hl) return hairTex(x * 1.4, y);
		int c = SKIN;
		if (y < hl + 0.35) c = mix(c, SKIN_S, 0.6);                      // ombre portée de la frange
		if (ax > 3.25) c = mix(c, SKIN_S, (ax - 3.25) * 1.3);
		// rides du front
		if (Math.abs(y - (2.05 + 0.04 * ax)) < 0.05 && ax < 1.6) c = mix(c, SKIN_S, 0.7);
		// sourcils épais et froncés (repeints sous les sourcils en relief)
		double by = 2.55 + 0.27 * (2.9 - ax);
		if (0.35 < ax && ax < 3.25 && Math.abs(y - by) < 0.3) return HAIR;
		if (ax < 0.35 && Math.abs(y - 3.2) < 0.25) return SKIN_S;          // pli entre les sourcils
		// yeux perçants en amande
		double ey = 3.68;
		if (0.7 < ax && ax < 2.7) {
			double k = (ax - 0.7) / 2.0;
			double half = 0.08 + 0.26 * Math.sin(Math.PI * k);
			double dy = y - ey;
			if (Math.abs(dy) < half + 0.02) {
				if (dy < -half + 0.13) return HAIR;                             // paupière supérieure
				if (1.3 < ax && ax < 1.78) {
					if (ax < 1.45 && dy < 0.0) return EYE_W;                        // reflet
					return PUPIL;
				}
				return EYE_W;
			}
			if (dy > half && dy < half + 0.12 && k > 0.1 && k < 0.95) return SKIN_D;   // cernes
			if (dy > half + 0.3 && dy < half + 0.38 && k > 0.3 && k < 0.9) c = mix(c, SKIN_S, 0.6);
		}
		// nez (relief en géométrie) : ombres latérales
		if (0.55 < ax && ax < 0.85 && 3.55 < y && y < 4.95) return SKIN_S;
		// sillons naso-géniens (sourire marqué)
		if (Math.abs(y - (4.95 + (ax - 0.9) * 1.05)) < 0.07 && 0.95 < ax && ax < 2.9) return SKIN_D;
		// pommettes
		if (Math.abs(y - (4.3 - (ax - 2.5) * 0.4)) < 0.06 && 2.2 < ax && ax < 3.3) c = mix(c, SKIN_S, 0.8);
		// moustache (en relief) : base noire sous la géométrie
		if (ax < 3.0 && 4.85 < y && y < 5.8) return HAIR;
		int m = grin(x, y);
		if (m != NONE) return m;
		// fossettes du sourire
		if (Math.abs(ax - 2.95) < 0.07 && 5.9 < y && y < 6.7) return SKIN_D;
		// menton carré, barbe de trois jours
		if (y > 6.6) {
			c = mix(c, SKIN_S, 0.25);
			if (hash(Math.floor(x * 5), Math.floor(y * 5)) < 0.18) c = mix(c, HAIR, 0.22);
			if (Math.abs(y - 7.4) < 0.05 && ax < 0.9) c = SKIN_D;                // fossette du menton
		}
		return c;
	}

	static final P SKULL = (f, s, t, W, H) -> {
		switch (f) {
			case "north": return face((s - 0.5) * W, t * H);
			case "top": return hairTex(s * 8, t * 8);
			case "bottom": return SKIN_D;
			case "south": return t * H > 7.2 ? SKIN_S : hairTex(s * 8, t * 8);
			default: {
				double back = f.equals("west") ? s : 1 - s;                     // 0 = nuque, 1 = visage
				double y = t * H;
				if (y < 3.0 || back < 0.4) return hairTex(back * 8, y);
				if (back > 0.58 && back < 0.78 && y < 5.6) return hairTex(back * 8, y);   // favoris
				int c = mix(SKIN, SKIN_S, 0.25 + t * 0.35);
				if (back > 0.6 && y > 5.5 && hash(Math.floor(back * 24), Math.floor(y * 3)) < 0.3) c = mix(c, HAIR, 0.45);
				return c;
			}
		}
	};

	static final P HAIR_BLOCK = (f, s, t, W, H) -> {
		if (f.equals("bottom")) return HAIR_S;
		int c = hairTex(s * W * 1.3, t * H);
		if (!f.equals("top")) c = mix(c, HAIR_S, t * 0.5);
		return c;
	};

	/** Mèche pendante : bout dentelé (transparence) sur les côtés. */
	static final P HAIR_LOCK = (f, s, t, W, H) -> {
		if (f.equals("top")) return HAIR;
		if (f.equals("bottom")) return NONE;
		double tooth = Math.abs(frac(s * W * 1.6) - 0.5) * 2;
		if (t > 0.55 + 0.45 * tooth) return NONE;
		return mix(hairTex(s * W, t * H), HAIR_S, t * 0.5);
	};

	/** Épi dressé : pointe découpée vers le haut. */
	static final P HAIR_SPIKE = (f, s, t, W, H) -> {
		if (f.equals("bottom")) return HAIR_S;
		if (f.equals("top")) return HAIR;
		double edge = Math.abs(s - 0.5) * 2;
		if (t < edge * 0.55) return NONE;
		return mix(t < 0.4 ? HAIR_HI : HAIR, HAIR_S, t * 0.6);
	};

	/** Frange avant : mèches dentelées qui tombent sur le front. */
	static final P HAIR_FRINGE = (f, s, t, W, H) -> {
		if (!f.equals("north")) return f.equals("bottom") ? NONE : HAIR;
		double u = s * W;
		double tooth = Math.abs(frac(u * 0.75 + 0.2) - 0.5) * 2;
		double len = 0.35 + 0.65 * (1 - tooth) * (0.75 + 0.25 * Math.sin(u * 2.1));
		if (t > len) return NONE;
		return mix(hairTex(u * 1.3, t * H), HAIR_S, t * 0.4);
	};

	static final P NOSE = (f, s, t, W, H) -> {
		if (f.equals("bottom")) return SKIN_D;
		if (f.equals("north")) return mix(SKIN_HI, SKIN, t);
		return mix(SKIN, SKIN_S, t);
	};

	static final P EAR = (f, s, t, W, H) -> (0.3 < s && s < 0.7 && 0.25 < t && t < 0.75) ? SKIN_D : SKIN_S;

	static final P BROW = (f, s, t, W, H) -> f.equals("top") ? HAIR_HI : (f.equals("north") && t < 0.25 ? HAIR_HI : HAIR);

	static final P MUSTACHE = (f, s, t, W, H) -> {
		if (f.equals("bottom")) return HAIR_S;
		if (f.equals("top")) return HAIR_HI;
		if (frac(s * W * 2.6 + t * 0.8) < 0.18) return HAIR_HI;          // poils
		return mix(HAIR, HAIR_S, t * 0.7);
	};

	/** Dents en relief : seule la forme du sourire est opaque. */
	static final P GRIN3D = (f, s, t, W, H) -> {
		if (!f.equals("north")) return NONE;
		return grin((s - 0.5) * W, 5.78 + t * H);
	};

	// ---------------------------------------------------------------- torse
	static double vhalf(double y) { return y < 6.0 ? 1.95 : 2.55; }

	static final P TORSO = (f, s, t, W, H) -> {
		if (f.equals("north")) {
			double x = (s - 0.5) * W, y = t * H, ax = Math.abs(x);
			double vh = vhalf(y);
			if (ax < vh && y < 9.6) {
				int c = SKIN;
				// pectoraux
				double pecLine = 3.75 + 0.22 * ax;
				if (y > 0.9 && y < pecLine) c = mix(SKIN, SKIN_HI, 0.35 * (1 - Math.abs(ax - 1.2)));
				if (Math.abs(y - pecLine) < 0.13 && ax > 0.2) c = SKIN_D;
				if (Math.abs(y - (0.95 + ax * 0.14)) < 0.07 && 0.45 < ax && ax < 1.9) c = SKIN_S;   // clavicules
				if (ax < 0.1 && y > 1.3) c = SKIN_S;                              // ligne médiane
				// abdominaux (3 rangées) et obliques
				if (y > 4.4 && ax < 1.75) {
					double[] lines = {5.75, 7.05, 8.3};
					for (double l : lines) if (Math.abs(y - l - ax * 0.05) < 0.08) c = SKIN_S;
					double rowTop = y < 5.75 ? 4.3 : (y < 7.05 ? 5.75 : (y < 8.3 ? 7.05 : 8.3));
					if (y - rowTop < 0.45 && ax > 0.2 && ax < 1.45) c = mix(c, SKIN_HI, 0.35);
				}
				if (Math.abs(ax - (1.85 + (y - 4.4) * 0.09)) < 0.08 && y > 4.4) c = SKIN_S;
				if (ax < 0.22 && Math.abs(y - 8.95) < 0.2) c = SKIN_D;          // nombril
				if (y < 0.6) c = mix(c, SKIN_S, 0.5);
				if (ax > vh - 0.28) c = mix(c, SKIN_S, 0.65);                      // ombre de la chemise
				return c;
			}
			int c = mix(SHIRT_HI, SHIRT_S, 0.25 + 0.55 * t);
			if (Math.sin(x * 2.4 + Math.sin(y * 0.5) * 0.8) > 0.8) c = mix(c, SHIRT_S, 0.6);
			return c;
		}
		if (f.equals("top")) return Math.abs(s - 0.5) < 0.24 ? SKIN : SHIRT;
		if (f.equals("bottom")) return SHIRT_D;
		int c = mix(SHIRT, SHIRT_S, 0.2 + 0.6 * t);
		if (Math.sin(s * W * 2.2 + Math.sin(t * 6) * 0.8) > 0.8) c = mix(c, SHIRT_S, 0.6);
		return c;
	};

	/** Pans de la chemise ouverte : bord clair côté ouverture, plis, boutons sur un seul côté. */
	static P shirtPanel(boolean innerAtS1, boolean buttons) {
		return (f, s, t, W, H) -> {
			if (f.equals("south")) return SHIRT_D;
			if (f.equals("top") || f.equals("bottom")) return SHIRT_S;
			if (!f.equals("north")) return SHIRT_HI;
			double di = (innerAtS1 ? 1 - s : s) * W;                          // distance au bord de l'ouverture
			double y = t * H;
			if (di < 0.22) return SHIRT_HI;
			if (buttons && di < 0.62 && di > 0.3 && frac(y / 1.7) < 0.14) return C("#f4e6ea");
			int c = mix(SHIRT, SHIRT_S, 0.2 + 0.5 * t);
			if (Math.sin(di * 3.6 - y * 0.5) > 0.7) c = mix(c, SHIRT_D, 0.4);
			if (Math.sin(di * 3.6 - y * 0.5) < -0.85) c = mix(c, SHIRT_HI, 0.35);
			return c;
		};
	}

	/** Col de chemise retourné : triangle (transparence). */
	static P shirtLapel(boolean innerAtS1) {
		return (f, s, t, W, H) -> {
			double u = innerAtS1 ? s : 1 - s;
			if (t > 0.3 + 0.7 * u) return NONE;
			if (f.equals("south")) return SHIRT_D;
			if (!f.equals("north")) return SHIRT_S;
			return t > 0.2 + 0.7 * u ? SHIRT_D : mix(SHIRT_HI, SHIRT, t);
		};
	}

	static final P PENDANT = (f, s, t, W, H) -> {
		if (!f.equals("north")) return GOLD_D;
		double u = s * W, v = t * H;
		// motif « I O I » en creux
		boolean i1 = Math.abs(u - 0.28) < 0.1 && v > 0.12 && v < 0.5;
		boolean i2 = Math.abs(u - (W - 0.28)) < 0.1 && v > 0.12 && v < 0.5;
		double ox = u - W / 2, oy = v - 0.31;
		boolean o = Math.abs(Math.hypot(ox * 1.1, oy * 1.25) - 0.2) < 0.07;
		if (i1 || i2 || o) return GOLD_D;
		return mix(GOLD_HI, GOLD, t);
	};

	// ---------------------------------------------------------------- ceinture / écharpe
	static final P SASH_WRAP = (f, s, t, W, H) -> {
		if (f.equals("top")) return SASH_S;
		if (f.equals("bottom")) return SASH_D;
		double y = t * H;
		int c = mix(SASH_HI, SASH_S, t * 0.8);
		double k = frac(y * 1.35 + Math.sin(s * W * 1.3) * 0.25);
		if (k < 0.18) c = mix(c, SASH_D, 0.55);                              // plis enroulés
		else if (k < 0.32) c = mix(c, SASH_HI, 0.5);
		return c;
	};

	static final P SASH_BAND = (f, s, t, W, H) -> {
		if (f.equals("bottom")) return SASH_D;
		int c = mix(SASH_HI, SASH, t);
		if (frac(s * W * 0.9 + t) < 0.12) c = mix(c, SASH_S, 0.6);
		return c;
	};

	/** Pan de l'écharpe : plis verticaux, franges au bout (transparence). */
	static final P SASH_TAIL = (f, s, t, W, H) -> {
		double y = t * H;
		if (f.equals("top")) return SASH_S;
		if (f.equals("bottom")) return NONE;
		double u = s * W;
		if (y > H - 1.1) {                                                   // franges
			if (frac(u * 3.2) < 0.38) return NONE;
			if (y > H - 1.1 + (0.7 + 0.4 * hash(Math.floor(u * 3.2), 1)) ) return NONE;
			return mix(SASH, SASH_D, (y - (H - 1.1)) / 1.1);
		}
		if (Math.abs(y - (H - 1.2)) < 0.12) return SASH_D;                    // noeud des franges
		int c = mix(SASH_HI, SASH_S, t * 0.7);
		if (Math.sin(u * 4.2 + y * 0.25) > 0.6) c = mix(c, SASH_D, 0.45);
		return c;
	};

	static final P SASH_KNOT = (f, s, t, W, H) -> {
		double d = Math.hypot(s - 0.5, t - 0.5);
		if (d > 0.62) return NONE;
		int c = mix(SASH_HI, SASH_S, d * 1.5);
		if (Math.abs(s - t) < 0.08 || Math.abs(s + t - 1) < 0.08) c = SASH_D;
		return c;
	};

	static final P BELTP = (f, s, t, W, H) -> {
		if (f.equals("top") || f.equals("bottom")) return BELT_D;
		int c = mix(BELT, BELT_D, t);
		if (t < 0.12 || t > 0.88) c = BELT_D;
		if (frac(s * W * 2.2) < 0.06 && t > 0.2 && t < 0.8) c = mix(c, C("#c8a070"), 0.5);   // surpiqûres
		return c;
	};

	static final P BUCKLE = (f, s, t, W, H) -> {
		if (!f.equals("north")) return METAL_D;
		double u = s * W, v = t * H;
		boolean frame = u < 0.32 || u > W - 0.32 || v < 0.28 || v > H - 0.28;
		if (frame) return (u < 0.15 || v < 0.12) ? C("#e8d4a4") : METAL;
		if (Math.abs(u - W * 0.35) < 0.1) return METAL_D;                     // ardillon
		return BELT_D;
	};

	// ---------------------------------------------------------------- manteau
	/** Manteau rouge de capitaine : plis, doublure sombre, galons dorés aux ourlets et aux bords d'ouverture. */
	static P coat(String part) {
		String inner = switch (part) {
			case "back" -> "north";
			case "side_r" -> "east";
			case "side_l" -> "west";
			default -> "south";
		};
		return (f, s, t, W, H) -> {
			if (f.equals(inner)) {
				int c = mix(LINING_L, LINING_D, t * 0.8);
				if (Math.sin(s * W * 2.1) > 0.8) c = mix(c, LINING_D, 0.5);
				return c;
			}
			if (f.equals("top")) return GOLD;
			if (f.equals("bottom")) return GOLD_D;
			// tranches : galon doré pour les bords d'ouverture, rouge sombre ailleurs
			boolean edgeFace = switch (part) {
				case "back" -> f.equals("west") || f.equals("east");
				case "side_r", "side_l" -> f.equals("north");
				case "front_r" -> f.equals("east");
				case "front_l" -> f.equals("west");
				default -> false;
			};
			if (edgeFace) return mix(GOLD, GOLD_D, t);
			if (!(f.equals("north") || f.equals("south") || f.equals("west") || f.equals("east"))) return COAT;
			double u = s * W, y = t * H;
			if (H - y < 0.42) return H - y < 0.12 ? GOLD_D : mix(GOLD_HI, GOLD, (H - y) / 0.42);   // ourlet doré
			// bord d'ouverture doré (devant)
			double edge = switch (part) {
				case "front_r" -> (1 - s) * W;
				case "front_l" -> s * W;
				case "side_r" -> f.equals("west") ? (1 - s) * W : 99;
				case "side_l" -> f.equals("east") ? s * W : 99;
				default -> 99;
			};
			if (edge < 0.4) return edge < 0.1 ? GOLD_D : mix(GOLD_HI, GOLD, edge / 0.4);
			double fold = Math.sin(u * 2.0 + y * 0.18 + (part.equals("back") ? 0.0 : 1.3));
			int c = fold > -0.1 ? COAT : (fold > -0.7 ? COAT_S : COAT_D);
			if (fold > 0.85) c = mix(COAT, COAT_HI, 0.6);
			c = mix(c, COAT_D, t * 0.25);
			return c;
		};
	}

	/** Grand col relevé : rouge dehors, doublure dedans, liseré doré sur le bord. */
	static P collar(String part) {
		String inner = switch (part) { case "back" -> "north"; case "side_r" -> "east"; default -> "west"; };
		return (f, s, t, W, H) -> {
			if (f.equals("top") || t * H < 0.38) return t * H < 0.12 ? GOLD_HI : GOLD;
			if (f.equals(inner)) return mix(LINING_L, LINING_D, t);
			if (f.equals("bottom")) return COAT_D;
			if (f.equals("north") || f.equals("south") || f.equals("west") || f.equals("east")) {
				double u = s * W;
				if (u < 0.3 || u > W - 0.3) return GOLD;
			}
			return mix(COAT_HI, COAT_S, t);
		};
	}

	/** Revers pointus du manteau (triangle découpé, bord doré). */
	static P coatLapel(boolean innerAtS1) {
		return (f, s, t, W, H) -> {
			double u = innerAtS1 ? s : 1 - s;                                  // 1 = côté du cou
			double lim = 1.0 - 0.75 * (1 - u);                                 // pointe vers le bas côté extérieur
			if (t > lim) return NONE;
			if (!f.equals("north")) return f.equals("south") ? LINING : GOLD_D;
			if (t > lim - 0.12 || u > 0.88 || u < 0.08) return GOLD;
			return mix(COAT_HI, COAT_S, t);
		};
	}

	static final P COAT_CAP = (f, s, t, W, H) -> {
		if (f.equals("bottom")) return LINING_D;
		if (f.equals("top")) {
			if (s * W < 0.3 || (1 - s) * W < 0.3 || t * H < 0.3 || (1 - t) * H < 0.3) return GOLD;
			return mix(COAT_HI, COAT, t);
		}
		return GOLD_D;
	};

	static final P TOGGLE = (f, s, t, W, H) -> {
		if (f.equals("north") || f.equals("top")) return (s > 0.2 && s < 0.5) ? GOLD_HI : GOLD;
		return GOLD_D;
	};

	// ---------------------------------------------------------------- bras
	static int sleeveCol(String f, double s, double t, double W, double H) {
		double y = t * H;
		int c = mix(SHIRT_HI, SHIRT_S, 0.2 + 0.5 * t);
		double k = 1.4 * Math.sin(s * W * 1.9 + Math.sin(y * 0.9) * 0.9);
		if (k > 1.0) c = mix(c, SHIRT_D, 0.45);
		else if (k < -1.1) c = mix(c, SHIRT_HI, 0.5);
		return c;
	}

	static final P SLEEVE = (f, s, t, W, H) -> {
		if (f.equals("bottom")) return SHIRT_D;
		if (f.equals("top")) return SHIRT;
		return sleeveCol(f, s, t, W, H);
	};

	static final P CUFF_ROLL = (f, s, t, W, H) -> {
		if (f.equals("bottom")) return SHIRT_D;
		if (f.equals("top")) return SHIRT_S;
		double y = t * H;
		int c = mix(SHIRT_HI, SHIRT_S, Math.abs(frac(y * 1.4) - 0.5) * 2);
		if (frac(s * W * 1.3) < 0.1) c = mix(c, SHIRT_D, 0.4);
		return c;
	};

	static P arm(boolean fist) {
		return (f, s, t, W, H) -> {
			double y = t * H;
			if (y < 6.0 && !f.equals("bottom")) return sleeveCol(f, s, t, W, H);
			if (f.equals("top")) return SHIRT;
			if (f.equals("bottom")) return SKIN_D;
			int c = mix(SKIN_HI, SKIN_S, 0.25 + 0.45 * Math.abs(s - 0.45) * 1.6);
			if (y > 6.5 && y < 9 && f.equals("north") && Math.abs(s - 0.35 - 0.05 * Math.sin(y * 2.5)) < 0.04) c = SKIN_S;   // veine
			if (s < 0.06 || s > 0.94) c = mix(c, SKIN_D, 0.4);
			if (y > H - 2.2) {
				c = mix(SKIN, SKIN_S, 0.3);
				if (fist && f.equals("north") && frac(s * 4) < 0.1) c = SKIN_D;
				if (y > H - 0.3) c = SKIN_D;
			}
			return c;
		};
	}

	static final P FINGER = (f, s, t, W, H) -> {
		if (f.equals("north") || f.equals("east") || f.equals("west")) return mix(SKIN_HI, SKIN_S, t);
		return SKIN_S;
	};

	// ---------------------------------------------------------------- jambes
	static final P PANTS_P = (f, s, t, W, H) -> {
		double u = s * W, y = t * H;
		if (f.equals("top")) return PANTS_S;
		if (f.equals("bottom")) return PANTS_D;
		int c = mix(PANTS_HI, PANTS_S, t * 0.7);
		double k = 1.25 * Math.sin(u * 2.1 + Math.sin(y * 0.7) * 0.9 + (f.equals("south") || f.equals("east") ? 1.1 : 0));
		if (k > 0.95) c = mix(c, PANTS_D, 0.5);
		else if (k < -1.0) c = mix(c, PANTS_HI, 0.55);
		if ((f.equals("west") || f.equals("east")) && Math.abs(s - 0.5) < 0.03) c = mix(c, PANTS_D, 0.5);   // couture
		return c;
	};

	static final P PANTS_PUFF = (f, s, t, W, H) -> {
		if (f.equals("top")) return PANTS_S;
		if (f.equals("bottom")) return PANTS_D;
		int c = PANTS_P.p(f, s, t, W, H);
		if (t > 0.8) c = mix(c, PANTS_D, (t - 0.8) * 2.5);                     // retombée bouffante
		return c;
	};

	/** Volant blanc au bas du pantalon : festons découpés. */
	static final P RUFFLE_P = (f, s, t, W, H) -> {
		if (f.equals("top")) return RUFFLE_S;
		if (f.equals("bottom")) return NONE;
		double u = s * W;
		double wave = 0.5 + 0.5 * Math.sin(u * 5.2);
		if (t > 0.72 + 0.28 * wave) return NONE;
		int c = mix(RUFFLE, RUFFLE_S, 1 - wave);
		if (t > 0.62 + 0.28 * wave) c = mix(c, RUFFLE_D, 0.4);
		if (frac(u * 0.83 + 0.25) < 0.1) c = mix(c, RUFFLE_D, 0.45);           // plis du volant
		return c;
	};

	static final P BOOT_P = (f, s, t, W, H) -> {
		int c = mix(BOOT_HI, BOOT, t);
		if (frac(s * W * 1.9 + t * 0.6) < 0.08) c = mix(c, BOOT_D, 0.5);       // plis du cuir
		if (f.equals("north") && t > 0.55) c = mix(c, BOOT_HI, 0.3);
		if (f.equals("top")) c = BOOT_D;
		return c;
	};

	static final P BOOT_CUFF = (f, s, t, W, H) -> f.equals("top") ? BOOT_D : mix(BOOT_HI, BOOT, t);
	static final P SOLE_P = (f, s, t, W, H) -> f.equals("top") ? BOOT_D : SOLE;

	// ==================================================================== géométrie
	static final class Cube {
		double[] o, s; P p; int u, v;
		Cube(double[] o, double[] s, P p) { this.o = o; this.s = s; this.p = p; }
	}

	static final class Part {
		final String name; final double[] pivot, rot; final Part parent;
		final List<Cube> cubes = new ArrayList<>(); final List<Part> children = new ArrayList<>();
		Part(String name, double[] pivot, double[] rot, Part parent) {
			this.name = name; this.pivot = pivot; this.rot = rot; this.parent = parent;
			if (parent != null) parent.children.add(this);
		}
		Part cube(double x, double y, double z, double w, double h, double d, P p) {
			cubes.add(new Cube(new double[] {x, y, z}, new double[] {w, h, d}, p));
			return this;
		}
	}

	static double[] v3(double a, double b, double c) { return new double[] {a, b, c}; }
	static final double[] ZERO = v3(0, 0, 0);
	static Part part(String n, double[] pivot, double[] rot, Part parent) { return new Part(n, pivot, rot, parent); }

	static final Part ROOTP = new Part("root", ZERO, ZERO, null);

	static void build() {
		// ---- tête 8 x 8 x 8 : visage, cheveux en bataille, moustache en guidon relevée, sourire
		Part head = part("head", ZERO, ZERO, ROOTP);
		head.cube(-4, -8, -4, 8, 8, 8, SKULL);
		head.cube(-0.7, -4.55, -4.5, 1.4, 1.65, 0.55, NOSE);
		head.cube(-0.85, -3.25, -4.62, 1.7, 0.45, 0.62, NOSE);                // bout du nez
		head.cube(-4.32, -4.5, -0.55, 0.35, 1.7, 1.2, EAR);
		head.cube(3.97, -4.5, -0.55, 0.35, 1.7, 1.2, EAR);
		head.cube(-2.75, -2.22, -4.2, 5.5, 1.22, 0.22, GRIN3D);              // dents en relief
		// sourcils épais et froncés
		part("brow_right", v3(-1.9, -5.2, -4.05), v3(0, 0, 0.3), head).cube(-1.4, -0.32, -0.32, 2.8, 0.64, 0.45, BROW);
		part("brow_left", v3(1.9, -5.2, -4.05), v3(0, 0, -0.3), head).cube(-1.4, -0.32, -0.32, 2.8, 0.64, 0.45, BROW);
		// moustache : masse centrale puis branches en trois segments qui remontent en s'effilant
		Part mus = part("mustache", ZERO, ZERO, head);
		mus.cube(-2.3, -3.18, -4.66, 4.6, 0.95, 0.7, MUSTACHE);
		mus.cube(-0.9, -3.3, -4.75, 1.8, 0.5, 0.45, MUSTACHE);
		for (int sx : new int[] {-1, 1}) {
			String side = sx < 0 ? "right" : "left";
			Part m1 = part("mustache_" + side, v3(2.15 * sx, -2.72, -4.3), v3(0, 0.3 * -sx, 0.38 * -sx), mus);
			m1.cube(sx < 0 ? -2.3 : 0, -0.46, -0.34, 2.3, 0.92, 0.68, MUSTACHE);
			Part m2 = part("mustache_" + side + "_mid", v3(2.2 * sx, 0, 0), v3(0, 0.2 * -sx, 0.85 * -sx), m1);
			m2.cube(sx < 0 ? -1.5 : 0, -0.36, -0.28, 1.5, 0.72, 0.56, MUSTACHE);
			Part m3 = part("mustache_" + side + "_tip", v3(1.4 * sx, 0, 0), v3(0, 0.05 * -sx, 1.05 * -sx), m2);
			m3.cube(sx < 0 ? -1.0 : 0, -0.24, -0.2, 1.0, 0.48, 0.4, MUSTACHE);
		}
		// cheveux : calotte, côtés, arrière épais, frange dentelée
		Part hair = part("hair", ZERO, ZERO, head);
		hair.cube(-4.3, -8.65, -4.3, 8.6, 0.75, 8.6, HAIR_BLOCK);
		hair.cube(-4.38, -8.2, -3.3, 0.42, 4.5, 7.68, HAIR_BLOCK);
		hair.cube(3.96, -8.2, -3.3, 0.42, 4.5, 7.68, HAIR_BLOCK);
		hair.cube(-4.38, -8.2, 3.98, 8.76, 6.4, 0.5, HAIR_BLOCK);
		hair.cube(-4.15, -8.3, -4.38, 8.3, 1.6, 0.36, HAIR_FRINGE);
		hair.cube(-4.5, -7.9, -4.1, 0.55, 3.5, 1.3, HAIR_LOCK);              // mèches des tempes
		hair.cube(3.95, -7.9, -4.1, 0.55, 3.5, 1.3, HAIR_LOCK);
		// épis dressés sur le dessus (pivot sur le crâne, pointe vers le haut)
		double[][] spikes = {
			{-2.6, -8.5, -3.1, -0.55, 0, 0.35, 1.5, 1.7, 1.3}, {-0.6, -8.6, -3.4, -0.7, 0, -0.1, 1.6, 1.9, 1.3},
			{1.5, -8.5, -3.2, -0.55, 0, -0.4, 1.5, 1.6, 1.3}, {3.1, -8.2, -2.4, -0.3, 0, -0.95, 1.3, 1.5, 1.3},
			{-3.4, -8.2, -2.0, -0.2, 0, 0.95, 1.3, 1.6, 1.3}, {-1.7, -8.6, -0.6, 0.15, 0, 0.3, 1.7, 1.4, 1.7},
			{1.2, -8.6, 0.3, 0.3, 0, -0.35, 1.7, 1.3, 1.7}, {-2.4, -8.4, 2.5, 0.75, 0, 0.35, 1.6, 1.7, 1.4},
			{0.3, -8.5, 3.0, 0.85, 0, 0, 1.7, 1.8, 1.4}, {2.6, -8.3, 2.4, 0.65, 0, -0.45, 1.5, 1.6, 1.4},
			{-3.6, -7.0, 1.8, 0.3, 0, 1.35, 1.3, 1.6, 1.5}, {3.6, -7.0, 1.6, 0.3, 0, -1.35, 1.3, 1.6, 1.5},
			{-3.7, -6.0, -1.0, 0.0, 0, 1.45, 1.1, 1.3, 1.4}, {3.7, -6.0, -0.8, 0.0, 0, -1.45, 1.1, 1.3, 1.4},
		};
		for (int i = 0; i < spikes.length; i++) {
			double[] k = spikes[i];
			part("hair_spike_" + i, v3(k[0], k[1], k[2]), v3(k[3], k[4], k[5]), hair).cube(-k[6] / 2, -k[7], -k[8] / 2, k[6], k[7], k[8], HAIR_SPIKE);
		}
		// mèches qui retombent sur la nuque et les côtés (s'écartent vers l'extérieur)
		double[][] locks = {
			{-3.0, -2.3, 4.2, 0.45, 0, 0.25, 1.6, 2.4, 0.6}, {-1.0, -2.1, 4.25, 0.5, 0, 0.05, 1.7, 2.6, 0.6},
			{1.0, -2.1, 4.25, 0.5, 0, -0.05, 1.7, 2.5, 0.6}, {3.0, -2.3, 4.2, 0.45, 0, -0.25, 1.6, 2.4, 0.6},
			{-4.25, -3.9, 1.2, 0.15, 0, 0.35, 0.6, 2.4, 1.6}, {-4.25, -3.9, 3.0, 0.3, 0, 0.35, 0.6, 2.6, 1.6},
			{4.25, -3.9, 1.2, 0.15, 0, -0.35, 0.6, 2.4, 1.6}, {4.25, -3.9, 3.0, 0.3, 0, -0.35, 0.6, 2.6, 1.6},
		};
		for (int i = 0; i < locks.length; i++) {
			double[] k = locks[i];
			part("hair_lock_" + i, v3(k[0], k[1], k[2]), v3(k[3], k[4], k[5]), hair).cube(-k[6] / 2, 0, -k[8] / 2, k[6], k[7], k[8], HAIR_LOCK);
		}

		// ---- corps : torse 8 x 12 x 4 (pivot aux hanches), chemise rose ouverte, collier, écharpe, ceinture
		Part body = part("body", v3(0, 12, 0), ZERO, ROOTP);
		body.cube(-4, -12, -2, 8, 12, 4, TORSO);
		body.cube(-1.9, -12.6, -1.7, 3.8, 0.7, 3.2, flat(SKIN));             // cou
		Part shirt = part("shirt", ZERO, ZERO, body);
		shirt.cube(-4.2, -12.05, -2.32, 4.2 - 1.95, 6.05, 0.34, shirtPanel(true, false));
		shirt.cube(1.95, -12.05, -2.32, 4.2 - 1.95, 6.05, 0.34, shirtPanel(false, true));
		shirt.cube(-4.2, -6.0, -2.32, 4.2 - 2.55, 2.4, 0.34, shirtPanel(true, false));
		shirt.cube(2.55, -6.0, -2.32, 4.2 - 2.55, 2.4, 0.34, shirtPanel(false, true));
		shirt.cube(-4.2, -12.05, -2.32, 0.34, 8.6, 4.64, SLEEVE);             // flancs (épaisseur de tissu)
		shirt.cube(3.86, -12.05, -2.32, 0.34, 8.6, 4.64, SLEEVE);
		shirt.cube(-4.2, -12.05, 2.0, 8.4, 8.6, 0.34, SLEEVE);                // dos
		part("shirt_collar_right", v3(-2.0, -12.15, -2.4), v3(-0.3, 0, 0.32), shirt).cube(-2.0, 0, -0.17, 2.0, 2.5, 0.32, shirtLapel(true));
		part("shirt_collar_left", v3(2.0, -12.15, -2.4), v3(-0.3, 0, -0.32), shirt).cube(0, 0, -0.17, 2.0, 2.5, 0.32, shirtLapel(false));
		// collier de perles dorées et pendentif « IOI »
		for (int i = 0; i <= 10; i++) {
			if (i == 5) continue;
			double x = -2.3 + i * 0.46;
			double y = -11.55 + 1.45 * (1 - Math.pow(x / 2.4, 2));
			body.cube(x - 0.2, y - 0.2, -2.42, 0.4, 0.4, 0.3, BEAD_GOLD);
		}
		body.cube(-0.75, -10.35, -2.46, 1.5, 0.62, 0.32, PENDANT);
		// écharpe jaune enroulée, ceinture marron, bandes croisées, noeud et pans
		body.cube(-4.32, -3.75, -2.34, 8.64, 2.95, 4.68, SASH_WRAP);
		body.cube(-4.38, -2.85, -2.42, 8.76, 0.78, 4.84, BELTP);
		part("sash_cross_a", v3(0, -2.05, -2.55), v3(0, 0, 0.4), body).cube(-3.7, -0.42, -0.2, 7.4, 0.84, 0.34, SASH_BAND);
		part("sash_cross_b", v3(0, -2.05, -2.55), v3(0, 0, -0.4), body).cube(-3.7, -0.42, -0.24, 7.4, 0.84, 0.34, SASH_BAND);
		body.cube(-1.0, -3.15, -2.98, 2.0, 1.35, 0.32, BUCKLE);
		body.cube(2.5, -3.75, -2.95, 1.8, 1.8, 0.75, SASH_KNOT);
		Part tail = part("sash_tail", v3(3.35, -2.3, -2.62), v3(-0.06, 0, -0.1), body);
		tail.cube(-0.8, 0, -0.26, 1.5, 5.4, 0.5, SASH_TAIL);
		tail.cube(-0.1, 0.4, -0.12, 1.2, 4.6, 0.45, SASH_TAIL);
		Part tailBack = part("sash_tail_back", v3(4.35, -2.3, 0.9), v3(0.08, 0, -0.12), body);
		tailBack.cube(-0.3, 0, -0.85, 0.6, 8.6, 1.7, SASH_TAIL);
		// chaîne de perles blanches qui pend sur la hanche gauche
		for (int i = 0; i <= 12; i++) {
			double k = i / 12.0;
			double x = 1.15 + 3.05 * k;
			double y = -1.9 - 0.7 * k + 2.9 * Math.sin(Math.PI * k);
			body.cube(x - 0.19, y - 0.19, -2.72 - 0.15 * Math.sin(Math.PI * k), 0.38, 0.38, 0.38, PEARLP);
		}

		// ---- manteau de capitaine porté sur les épaules : dos, côtés (au-dessus des bras), col, revers, pans jusqu'aux chevilles
		Part coatP = part("coat", ZERO, ZERO, body);
		coatP.cube(-8.75, -12.35, 2.15, 17.5, 12.4, 0.55, coat("back"));
		coatP.cube(-4.6, -12.75, 0.0, 9.2, 0.45, 2.7, COAT_CAP);              // empiècement derrière la nuque
		Part sideR = part("coat_side_right", v3(-8.45, -12.35, 0), v3(0, 0, 0.05), coatP);
		sideR.cube(-0.28, 0, -2.7, 0.55, 12.4, 4.9, coat("side_r"));
		Part sideL = part("coat_side_left", v3(8.45, -12.35, 0), v3(0, 0, -0.05), coatP);
		sideL.cube(-0.27, 0, -2.7, 0.55, 12.4, 4.9, coat("side_l"));
		for (int k = 0; k < 4; k++) {                                         // brandebourgs dorés sur le devant des côtés
			sideR.cube(-0.5, 5.5 + k * 1.6, -2.95, 0.6, 0.35, 0.3, TOGGLE);
			sideL.cube(-0.1, 5.5 + k * 1.6, -2.95, 0.6, 0.35, 0.3, TOGGLE);
		}
		// grand col relevé, légèrement renversé vers l'arrière
		Part col = part("collar", v3(0, -12.45, 2.35), v3(-0.22, 0, 0), coatP);
		col.cube(-5.4, -5.4, 0, 10.8, 5.4, 0.55, collar("back"));
		Part colR = part("collar_right", v3(-5.4, 0, 0.3), v3(0, -0.35, 0), col);
		colR.cube(0, -5.0, -3.4, 0.55, 5.0, 3.6, collar("side_r"));
		Part colL = part("collar_left", v3(5.4, 0, 0.3), v3(0, 0.35, 0), col);
		colL.cube(-0.55, -5.0, -3.4, 0.55, 5.0, 3.6, collar("side_l"));
		col.cube(-5.5, -5.55, -0.05, 0.7, 5.55, 0.65, collar("side_r"));      // angles
		col.cube(4.8, -5.55, -0.05, 0.7, 5.55, 0.65, collar("side_l"));
		// revers pointus sur le haut de la poitrine
		part("coat_lapel_right", v3(-3.25, -12.4, -2.55), v3(0.12, 0, -0.18), coatP).cube(-1.2, 0, -0.18, 2.6, 3.6, 0.36, coatLapel(true));
		part("coat_lapel_left", v3(3.25, -12.4, -2.55), v3(0.12, 0, 0.18), coatP).cube(-1.4, 0, -0.18, 2.6, 3.6, 0.36, coatLapel(false));
		// pans inférieurs évasés (surfaces séparées, animées par le rendu)
		Part backLow = part("coat_back_low", v3(0, 0, 2.45), v3(0.12, 0, 0), coatP);
		backLow.cube(-9.2, 0, -0.27, 18.4, 10.6, 0.55, coat("back"));
		Part sideRLow = part("coat_side_right_low", v3(-9.05, 0, 0), v3(0, 0, 0.13), coatP);
		sideRLow.cube(-0.28, 0, -2.8, 0.55, 10.4, 5.4, coat("side_r"));
		Part sideLLow = part("coat_side_left_low", v3(9.05, 0, 0), v3(0, 0, -0.13), coatP);
		sideLLow.cube(-0.27, 0, -2.8, 0.55, 10.4, 5.4, coat("side_l"));
		Part frontRLow = part("coat_front_right_low", v3(-6.3, 0, -2.75), v3(-0.06, 0, 0.1), coatP);
		frontRLow.cube(-2.8, 0, -0.25, 5.6, 10.2, 0.5, coat("front_r"));
		Part frontLLow = part("coat_front_left_low", v3(6.3, 0, -2.75), v3(-0.06, 0, -0.1), coatP);
		frontLLow.cube(-2.8, 0, -0.25, 5.6, 10.2, 0.5, coat("front_l"));
		for (int k = 0; k < 5; k++) {                                         // brandebourgs dorés le long de l'ouverture
			frontRLow.cube(1.45, 0.9 + k * 1.75, -0.55, 0.95, 0.34, 0.32, TOGGLE);
			frontLLow.cube(-2.4, 0.9 + k * 1.75, -0.55, 0.95, 0.34, 0.32, TOGGLE);
		}
		// plis en relief du dos (épaisseur variable => vrai relief)
		P pleat = (f, s, t, W, H) -> {
			if (f.equals("top")) return COAT;
			if (H - t * H < 0.42 || f.equals("bottom")) return GOLD;
			if (f.equals("south")) return mix(COAT_HI, COAT, t * 0.6);
			return mix(COAT_S, COAT_D, t);
		};
		for (double[] k : new double[][] {{-6.0, 0.4, 0.9}, {-3.2, 0.55, 1.1}, {0.0, 0.35, 0.8}, {3.2, 0.55, 1.1}, {6.0, 0.4, 0.9}}) {
			coatP.cube(k[0] - k[2] / 2, -11.0, 2.7, k[2], 11.0, k[1], pleat);
		}
		for (double[] k : new double[][] {{-7.0, 0.45, 1.0}, {-4.0, 0.7, 1.2}, {-1.2, 0.45, 0.9}, {1.4, 0.7, 1.2}, {4.2, 0.5, 1.0}, {7.1, 0.6, 1.1}}) {
			backLow.cube(k[0] - k[2] / 2, 0, 0.25, k[2], 10.6, k[1], pleat);
		}

		// ---- bras : manches roses retroussées, avant-bras nus, poings ; épaulettes dorées à franges sur le manteau
		for (int sx : new int[] {-1, 1}) {
			String side = sx < 0 ? "right" : "left";
			double x0 = sx < 0 ? -3 : -1;                                       // bras droit : -3..1 ; gauche : -1..3
			Part arm = part(side + "_arm", v3(5 * sx, 2, 0), ZERO, ROOTP);
			arm.cube(x0, -2, -2, 4, 12, 4, arm(sx > 0));
			arm.cube(x0 - 0.25, -2.25, -2.25, 4.5, 7.0, 4.5, SLEEVE);           // manche bouffante
			arm.cube(x0 - 0.4, 4.35, -2.4, 4.8, 1.55, 4.8, CUFF_ROLL);         // manche retroussée
			if (sx > 0) {
				for (int i = 0; i < 4; i++) arm.cube(-0.85 + i * 0.95, 7.9, -2.35, 0.85, 1.25, 0.4, FINGER);   // doigts repliés
				arm.cube(-1.3, 8.2, -1.2, 0.35, 1.2, 1.6, FINGER);               // pouce
			} else {
				for (int i = 0; i < 4; i++) arm.cube(1.0, 7.85, -1.75 + i * 0.9, 0.38, 1.3, 0.8, FINGER);     // doigts autour de la poignée
				arm.cube(-0.6, 7.7, -2.38, 1.2, 1.1, 0.4, FINGER);               // pouce
			}
			Part ep = part("epaulette_" + side, v3(sx < 0 ? -1.4 : 1.4, -2.0, 0), v3(0, 0, -0.08 * sx), arm);
			ep.cube(-2.6, -0.55, -2.7, 5.2, 0.55, 5.4, COAT_CAP);               // épaule du manteau
			ep.cube(-2.4, -1.05, -2.35, 4.8, 0.5, 4.7, GOLDP);                  // plaque dorée
			ep.cube(-1.6, -1.35, -1.6, 3.2, 0.3, 3.2, GOLDP);                   // bossette
			ep.cube(sx < 0 ? 1.7 : -2.6, -1.5, -0.5, 0.9, 0.45, 1.0, GOLDP);      // bouton côté col
			double edge = 2.55 * sx;
			for (int k = 0; k < 8; k++) {                                         // franges du bord extérieur
				double z = -2.3 + k * 0.66;
				ep.cube(edge - 0.22 + 0.2 * sx, -0.7, z - 0.18, 0.44, 2.6, 0.36, FRINGE);
			}
			for (int k = 0; k < 5; k++) {                                         // franges avant et arrière
				double x = (0.3 + k * 0.48) * sx;
				ep.cube(x - 0.18, -0.7, -2.62, 0.36, 2.0, 0.36, FRINGE);
				ep.cube(x - 0.18, -0.7, 2.26, 0.36, 2.0, 0.36, FRINGE);
			}
		}

		// ---- jambes 4 x 12 x 4 : pantalon jaune bouffant, volants blancs, bottes (les couches s'élargissent vers l'extérieur)
		for (int sx : new int[] {-1, 1}) {
			String side = sx < 0 ? "right" : "left";
			Part leg = part(side + "_leg", v3(2 * sx, 12, 0), ZERO, ROOTP);
			leg.cube(-2, 0, -2, 4, 12, 4, PANTS_P);
			legLayer(leg, sx, 0.25, 0.3, 4.0, 0.25, PANTS_PUFF);
			legLayer(leg, sx, 0.4, 4.4, 3.4, 0.45, PANTS_PUFF);
			legLayer(leg, sx, 0.55, 7.45, 1.65, 0.55, RUFFLE_P);
			legLayer(leg, sx, 0.4, 7.25, 1.9, 0.4, RUFFLE_P);
			legLayer(leg, sx, 0.2, 8.7, 3.3, 0.2, BOOT_P);
			legLayer(leg, sx, 0.3, 8.55, 0.45, 0.3, BOOT_CUFF);
			leg.cube(sx < 0 ? -2.3 : -2.0, 11.45, -2.75, 4.3, 0.55, 5.05, SOLE_P);
			leg.cube(-1.8, 10.0, -2.6, 3.6, 1.45, 0.45, BOOT_P);                 // bout de la botte
		}
	}

	/** Couche de jambe élargie vers l'extérieur seulement (les deux jambes se touchent en x = 0). */
	static void legLayer(Part leg, int sx, double e, double y, double h, double ez, P p) {
		double x = sx < 0 ? -2 - e : -2;
		leg.cube(x, y, -2 - ez, 4 + e, h, 4 + 2 * ez, p);
	}

	static final List<Part> ALL = new ArrayList<>();
	static final List<Cube> CUBES = new ArrayList<>();
	static final Map<Cube, Part> OWNER = new HashMap<>();

	static void walk(Part p) {
		ALL.add(p);
		for (Cube c : p.cubes) { CUBES.add(c); OWNER.put(c, p); }
		for (Part ch : p.children) walk(ch);
	}

	// ==================================================================== placement UV (unités de la texture déclarée)
	static double[] uvsize(double[] s) { return new double[] {2 * (s[2] + s[0]), s[2] + s[1]}; }

	static boolean pack(int tex) {
		List<Cube> order = new ArrayList<>(CUBES);
		order.sort((a, b) -> Double.compare(uvsize(b.s)[1], uvsize(a.s)[1]));
		int x = 0, y = 0, rowh = 0;
		for (Cube c : order) {
			double[] sz = uvsize(c.s);
			int bw = (int) Math.ceil(sz[0] + 0.25), bh = (int) Math.ceil(sz[1] + 0.25);
			if (x + bw > tex) { x = 0; y += rowh; rowh = 0; }
			c.u = x; c.v = y;
			x += bw;
			rowh = Math.max(rowh, bh);
		}
		return y + rowh <= tex;
	}

	static final String[] FACES = {"top", "bottom", "west", "north", "east", "south"};

	/** Rectangles UV (u0, v0, u1, v1) de chaque face, convention ModelPart.Cube. */
	static double[] faceRect(Cube c, String f) {
		double u = c.u, v = c.v, w = c.s[0], h = c.s[1], d = c.s[2];
		return switch (f) {
			case "top" -> new double[] {u + d, v, u + d + w, v + d};
			case "bottom" -> new double[] {u + d + w, v, u + d + 2 * w, v + d};
			case "west" -> new double[] {u, v + d, u + d, v + d + h};
			case "north" -> new double[] {u + d, v + d, u + d + w, v + d + h};
			case "east" -> new double[] {u + d + w, v + d, u + 2 * d + w, v + d + h};
			default -> new double[] {u + 2 * d + w, v + d, u + 2 * d + 2 * w, v + d + h};
		};
	}

	static double[] faceDims(Cube c, String f) {
		double w = c.s[0], h = c.s[1], d = c.s[2];
		return switch (f) {
			case "top", "bottom" -> new double[] {w, d};
			case "west", "east" -> new double[] {d, h};
			default -> new double[] {w, h};
		};
	}

	static BufferedImage paintTexture() {
		rnd = new Random(11);
		BufferedImage img = new BufferedImage(TEX * K, TEX * K, BufferedImage.TYPE_INT_ARGB);
		for (Cube c : CUBES) {
			for (String f : FACES) {
				double[] r = faceRect(c, f);
				double[] wh = faceDims(c, f);
				int a0 = (int) Math.floor(r[0] * K), b0 = (int) Math.floor(r[1] * K);
				int a1 = Math.max(a0 + 1, (int) Math.ceil(r[2] * K)), b1 = Math.max(b0 + 1, (int) Math.ceil(r[3] * K));
				for (int a = a0; a < a1; a++) {
					for (int b = b0; b < b1; b++) {
						double s = Math.min(0.999, Math.max(0, ((a + 0.5) / K - r[0]) / Math.max(r[2] - r[0], 1e-6)));
						double t = Math.min(0.999, Math.max(0, ((b + 0.5) / K - r[1]) / Math.max(r[3] - r[1], 1e-6)));
						int col = c.p.p(f, s, t, wh[0], wh[1]);
						img.setRGB(a, b, col == NONE ? 0 : (0xff000000 | noise(col, 3)));
					}
				}
			}
		}
		return img;
	}

	// ==================================================================== Java
	static String jf(double v) {
		String s = String.format(Locale.ROOT, "%.4f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
		if (s.equals("-0") || s.isEmpty()) s = "0";
		return s + "F";
	}

	static String java() {
		StringBuilder out = new StringBuilder();
		emit(out, ROOTP, "root", true);
		return """
				package minepiece.noah.client.render;

				import minepiece.noah.MinePiece;
				import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
				import net.minecraft.client.model.geom.ModelLayerLocation;
				import net.minecraft.client.model.geom.PartPose;
				import net.minecraft.client.model.geom.builders.CubeListBuilder;
				import net.minecraft.client.model.geom.builders.LayerDefinition;
				import net.minecraft.client.model.geom.builders.MeshDefinition;
				import net.minecraft.client.model.geom.builders.PartDefinition;

				/**
				 * Géométrie de Gol D. Roger (proportions d'un skin Minecraft, %d cubes : tête > cheveux / moustache / sourcils,
				 * corps > chemise / écharpe / manteau (col, revers, pans), bras > épaulettes, jambes > volants / bottes).
				 * FICHIER GÉNÉRÉ par tools/MakeRoger.java (qui génère aussi la texture, le .bbmodel et les aperçus) : modifie le générateur.
				 * Texture déclarée %d x %d, fichier PNG en %d x %d (%d pixels par unité).
				 */
				public final class RogerModels {
					public static final ModelLayerLocation ROGER = new ModelLayerLocation(MinePiece.id("roger"), "main");

					private RogerModels() {}

					public static void register() {
						ModelLayerRegistry.registerModelLayer(ROGER, RogerModels::create);
					}

					@SuppressWarnings("unused")
					public static LayerDefinition create() {
						MeshDefinition mesh = new MeshDefinition();
						PartDefinition root = mesh.getRoot();
				%s		return LayerDefinition.create(mesh, %d, %d);
					}
				}
				""".formatted(CUBES.size(), TEX, TEX, TEX * K, TEX * K, K, out, TEX, TEX);
	}

	static void emit(StringBuilder out, Part p, String parentVar, boolean isRoot) {
		if (isRoot) {
			for (Part ch : p.children) emit(out, ch, "root", false);
			return;
		}
		String var = "p_" + p.name;
		StringBuilder cubes = new StringBuilder();
		for (Cube c : p.cubes) {
			cubes.append(".texOffs(%d, %d).addBox(%s, %s, %s, %s, %s, %s)".formatted(c.u, c.v,
					jf(c.o[0]), jf(c.o[1]), jf(c.o[2]), jf(c.s[0]), jf(c.s[1]), jf(c.s[2])));
		}
		out.append("\t\tPartDefinition %s = %s.addOrReplaceChild(\"%s\", CubeListBuilder.create()%s,\n\t\t\t\tPartPose.offsetAndRotation(%s, %s, %s, %s, %s, %s));\n".formatted(
				var, parentVar, p.name, cubes, jf(p.pivot[0]), jf(p.pivot[1]), jf(p.pivot[2]), jf(p.rot[0]), jf(p.rot[1]), jf(p.rot[2])));
		for (Part ch : p.children) emit(out, ch, var, false);
	}

	// ==================================================================== Blockbench (.bbmodel, Modded Entity)
	static String num(double v) { return String.format(Locale.ROOT, "%.5f", v).replaceAll("0+$", "").replaceAll("\\.$", ""); }

	static double[] absPivot(Part p) {
		double x = 0, y = 0, z = 0;
		for (Part q = p; q != null; q = q.parent) { x += q.pivot[0]; y += q.pivot[1]; z += q.pivot[2]; }
		return new double[] {x, y, z};
	}

	static String bbmodel(byte[] png) {
		// Java (y bas, +X gauche du perso) -> Blockbench (y haut, x miroir) : x' = -x, y' = 24 - y, rotations (-rx, -ry, rz)
		StringBuilder elements = new StringBuilder();
		String outliner = bbOutline(ROOTP, elements, true);
		String b64 = Base64.getEncoder().encodeToString(png);
		return "{\"meta\":{\"format_version\":\"4.10\",\"model_format\":\"modded_entity\",\"box_uv\":false},"
				+ "\"name\":\"Roger_MinePiece\",\"model_identifier\":\"roger\",\"modded_entity_version\":\"Fabric/Yarn 1.17+\","
				+ "\"visible_box\":[2,3,0],\"variable_placeholders\":\"\",\"variable_placeholder_buttons\":[],"
				+ "\"resolution\":{\"width\":" + TEX + ",\"height\":" + TEX + "},"
				+ "\"elements\":[" + elements + "],\"outliner\":" + outliner + ","
				+ "\"textures\":[{\"path\":\"\",\"name\":\"Roger_MinePiece_texture.png\",\"folder\":\"\",\"namespace\":\"minepiece\",\"id\":\"0\","
				+ "\"width\":" + TEX * K + ",\"height\":" + TEX * K + ",\"uv_width\":" + TEX + ",\"uv_height\":" + TEX + ","
				+ "\"particle\":true,\"render_mode\":\"default\",\"visible\":true,\"mode\":\"bitmap\",\"saved\":true,"
				+ "\"uuid\":\"" + UUID.randomUUID() + "\",\"source\":\"data:image/png;base64," + b64 + "\"}]}";
	}

	static String bbOutline(Part p, StringBuilder elements, boolean isRoot) {
		if (isRoot) {
			List<String> kids = new ArrayList<>();
			for (Part ch : p.children) kids.add(bbOutline(ch, elements, false));
			return "[" + String.join(",", kids) + "]";
		}
		double[] pv = absPivot(p);
		String origin = "[" + num(-pv[0]) + "," + num(24 - pv[1]) + "," + num(pv[2]) + "]";
		List<String> children = new ArrayList<>();
		Map<String, String> names = Map.of("north", "north", "south", "south", "west", "east", "east", "west", "top", "up", "bottom", "down");
		for (Cube c : p.cubes) {
			double x0 = pv[0] + c.o[0], y0 = pv[1] + c.o[1], z0 = pv[2] + c.o[2];
			String cu = UUID.randomUUID().toString();
			StringBuilder faces = new StringBuilder();
			for (String f : FACES) {
				double[] r = faceRect(c, f);
				if (faces.length() > 0) faces.append(',');
				faces.append("\"" + names.get(f) + "\":{\"uv\":[" + num(r[0]) + "," + num(r[1]) + "," + num(r[2]) + "," + num(r[3]) + "],\"texture\":0}");
			}
			if (elements.length() > 0) elements.append(',');
			elements.append("{\"name\":\"" + p.name + "\",\"box_uv\":false,\"rescale\":false,\"locked\":false,"
					+ "\"from\":[" + num(-(x0 + c.s[0])) + "," + num(24 - (y0 + c.s[1])) + "," + num(z0) + "],"
					+ "\"to\":[" + num(-x0) + "," + num(24 - y0) + "," + num(z0 + c.s[2]) + "],"
					+ "\"origin\":" + origin + ",\"faces\":{" + faces + "},\"uuid\":\"" + cu + "\",\"type\":\"cube\"}");
			children.add("\"" + cu + "\"");
		}
		for (Part ch : p.children) children.add(bbOutline(ch, elements, false));
		return "{\"name\":\"" + p.name + "\",\"origin\":" + origin + ",\"rotation\":[" + num(-Math.toDegrees(p.rot[0])) + ","
				+ num(-Math.toDegrees(p.rot[1])) + "," + num(Math.toDegrees(p.rot[2])) + "],\"uuid\":\"" + UUID.randomUUID()
				+ "\",\"export\":true,\"isOpen\":false,\"visibility\":true,\"children\":[" + String.join(",", children) + "]}";
	}

	// ==================================================================== aperçus (rendu logiciel fidèle au moteur)
	static double[][] mul(double[][] a, double[][] b) {
		double[][] m = new double[4][4];
		for (int i = 0; i < 4; i++) for (int j = 0; j < 4; j++) {
			double s = 0;
			for (int k = 0; k < 4; k++) s += a[i][k] * b[k][j];
			m[i][j] = s;
		}
		return m;
	}

	static double[][] eye() { double[][] m = new double[4][4]; for (int i = 0; i < 4; i++) m[i][i] = 1; return m; }
	static double[][] T(double x, double y, double z) { double[][] m = eye(); m[0][3] = x; m[1][3] = y; m[2][3] = z; return m; }

	static double[][] R(double rx, double ry, double rz) {
		double cx = Math.cos(rx), sx = Math.sin(rx), cy = Math.cos(ry), sy = Math.sin(ry), cz = Math.cos(rz), sz = Math.sin(rz);
		double[][] X = eye(); X[1][1] = cx; X[1][2] = -sx; X[2][1] = sx; X[2][2] = cx;
		double[][] Y = eye(); Y[0][0] = cy; Y[0][2] = sy; Y[2][0] = -sy; Y[2][2] = cy;
		double[][] Z = eye(); Z[0][0] = cz; Z[0][1] = -sz; Z[1][0] = sz; Z[1][1] = cz;
		return mul(mul(Z, Y), X);   // ordre ZYX de ModelPart
	}

	static double[] apply(double[][] m, double x, double y, double z) {
		return new double[] {m[0][0] * x + m[0][1] * y + m[0][2] * z + m[0][3], m[1][0] * x + m[1][1] * y + m[1][2] * z + m[1][3],
				m[2][0] * x + m[2][1] * y + m[2][2] * z + m[2][3]};
	}

	static BufferedImage render(BufferedImage tex, double yawDeg, Map<String, double[]> pose, int W, int H, double scale, double[] target, double pitch) {
		int[] img = new int[W * H];
		double[] zbuf = new double[W * H];
		Arrays.fill(zbuf, Double.POSITIVE_INFINITY);
		for (int y = 0; y < H; y++) {
			int c = mix(C("#2a2c36"), C("#1c1d24"), y / (double) H);
			for (int x = 0; x < W; x++) img[y * W + x] = c;
		}
		double[][] view = mul(R(Math.toRadians(pitch), 0, 0), R(0, Math.toRadians(yawDeg), 0));
		double[] ctr = apply(view, target[0], target[1], target[2]);
		double[] light = {-0.4, -0.7, -0.6};
		double ln = Math.sqrt(light[0] * light[0] + light[1] * light[1] + light[2] * light[2]);
		for (int i = 0; i < 3; i++) light[i] /= ln;
		int TW = tex.getWidth(), TH = tex.getHeight();
		int[] texPx = tex.getRGB(0, 0, TW, TH, null, 0, TW);
		for (Part p : ALL) {
			List<Part> chain = new ArrayList<>();
			for (Part q = p; q != null; q = q.parent) chain.add(q);
			Collections.reverse(chain);
			double[][] m = view;
			for (Part q : chain) {
				double[] d = pose == null ? null : pose.get(q.name);
				double dx = d == null ? 0 : d[0], dy = d == null ? 0 : d[1], dz = d == null ? 0 : d[2];
				m = mul(m, mul(T(q.pivot[0], q.pivot[1], q.pivot[2]), R(q.rot[0] + dx, q.rot[1] + dy, q.rot[2] + dz)));
			}
			for (Cube c : p.cubes) {
				double x0 = c.o[0], y0 = c.o[1], z0 = c.o[2], x1 = x0 + c.s[0], y1 = y0 + c.s[1], z1 = z0 + c.s[2];
				double[][][] F = {
					{{x0, y0, z0}, {x1, y0, z0}, {x0, y1, z0}, {0, 0, -1}},
					{{x1, y0, z1}, {x0, y0, z1}, {x1, y1, z1}, {0, 0, 1}},
					{{x0, y0, z1}, {x0, y0, z0}, {x0, y1, z1}, {-1, 0, 0}},
					{{x1, y0, z0}, {x1, y0, z1}, {x1, y1, z0}, {1, 0, 0}},
					{{x0, y0, z1}, {x1, y0, z1}, {x0, y0, z0}, {0, -1, 0}},
					{{x0, y1, z0}, {x1, y1, z0}, {x0, y1, z1}, {0, 1, 0}},
				};
				String[] fn = {"north", "south", "west", "east", "top", "bottom"};
				for (int fi = 0; fi < 6; fi++) {
					double[] A = apply(m, F[fi][0][0], F[fi][0][1], F[fi][0][2]);
					double[] B = apply(m, F[fi][1][0], F[fi][1][1], F[fi][1][2]);
					double[] Cc = apply(m, F[fi][2][0], F[fi][2][1], F[fi][2][2]);
					double[] n = F[fi][3];
					double nx = m[0][0] * n[0] + m[0][1] * n[1] + m[0][2] * n[2];
					double ny = m[1][0] * n[0] + m[1][1] * n[1] + m[1][2] * n[2];
					double nz = m[2][0] * n[0] + m[2][1] * n[1] + m[2][2] * n[2];
					if (nz >= 0) continue;
					double shade = 0.62 + 0.38 * Math.max(0, -(nx * light[0] + ny * light[1] + nz * light[2]));
					double px = W / 2.0 + (A[0] - ctr[0]) * scale, py = H / 2.0 + (A[1] - ctr[1]) * scale;
					double eux = (B[0] - A[0]) * scale, euy = (B[1] - A[1]) * scale;
					double evx = (Cc[0] - A[0]) * scale, evy = (Cc[1] - A[1]) * scale;
					double det = eux * evy - evx * euy;
					if (Math.abs(det) < 1e-6) continue;
					double i00 = evy / det, i01 = -evx / det, i10 = -euy / det, i11 = eux / det;
					double minx = Math.min(Math.min(px, px + eux), Math.min(px + evx, px + eux + evx));
					double maxx = Math.max(Math.max(px, px + eux), Math.max(px + evx, px + eux + evx));
					double miny = Math.min(Math.min(py, py + euy), Math.min(py + evy, py + euy + evy));
					double maxy = Math.max(Math.max(py, py + euy), Math.max(py + evy, py + euy + evy));
					int xa = Math.max(0, (int) Math.floor(minx)), xb = Math.min(W, (int) Math.ceil(maxx));
					int ya = Math.max(0, (int) Math.floor(miny)), yb = Math.min(H, (int) Math.ceil(maxy));
					double[] rr = faceRect(c, fn[fi]);
					for (int yy = ya; yy < yb; yy++) {
						for (int xx = xa; xx < xb; xx++) {
							double rx = xx + 0.5 - px, ry = yy + 0.5 - py;
							double s = i00 * rx + i01 * ry, t = i10 * rx + i11 * ry;
							if (s < 0 || s >= 1 || t < 0 || t >= 1) continue;
							double depth = A[2] + s * (B[2] - A[2]) + t * (Cc[2] - A[2]);
							int idx = yy * W + xx;
							if (depth >= zbuf[idx]) continue;
							int tu = (int) clamp((rr[0] + s * (rr[2] - rr[0])) * K, 0, TW - 1);
							int tv = (int) clamp((rr[1] + t * (rr[3] - rr[1])) * K, 0, TH - 1);
							int col = texPx[tv * TW + tu];
							if ((col >>> 24) == 0) continue;
							zbuf[idx] = depth;
							img[idx] = rgb((int) (r(col) * shade), (int) (g(col) * shade), (int) (b(col) * shade));
						}
					}
				}
			}
		}
		drawAce(img, zbuf, W, H, view, ctr, scale, light, pose);
		BufferedImage out = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
		out.setRGB(0, 0, W, H, img, 0, W);
		return out;
	}

	// ---- sabre ACE (modèle Blockbench converti par tools/MakeAce.java) dans la main droite, même placement que AceLayer.java
	static final double ACE_SCALE = 0.36, ACE_GRIP_X = -6.0, ACE_GRIP_Y = -0.55, ACE_HAND_X = -1.0, ACE_HAND_Y = 9.0, ACE_TILT = -0.25;
	static float[] aceQuads;
	static BufferedImage aceTex;

	static void loadAce() {
		try {
			Path q = ROOT.resolve("src/client/resources/assets/minepiece/models/entity/ace.quads");
			Path t = ROOT.resolve("src/client/resources/assets/minepiece/textures/entity/ace.png");
			if (!Files.exists(q) || !Files.exists(t)) return;
			java.io.DataInputStream in = new java.io.DataInputStream(new java.io.ByteArrayInputStream(Files.readAllBytes(q)));
			float[] a = new float[in.readInt() * 23];
			for (int i = 0; i < a.length; i++) a[i] = in.readFloat();
			aceQuads = a;
			aceTex = ImageIO.read(t.toFile());
		} catch (Exception e) {
			System.out.println("ACE non chargé : " + e);
		}
	}

	static void drawAce(int[] img, double[] zbuf, int W, int H, double[][] view, double[] ctr, double scale, double[] light, Map<String, double[]> pose) {
		if (aceQuads == null) return;
		Part arm = null;
		for (Part p : ALL) if (p.name.equals("right_arm")) arm = p;
		double[][] m = view;
		List<Part> chain = new ArrayList<>();
		for (Part q = arm; q != null; q = q.parent) chain.add(q);
		Collections.reverse(chain);
		for (Part q : chain) {
			double[] d = pose == null ? null : pose.get(q.name);
			m = mul(m, mul(T(q.pivot[0], q.pivot[1], q.pivot[2]), R(q.rot[0] + (d == null ? 0 : d[0]), q.rot[1] + (d == null ? 0 : d[1]), q.rot[2] + (d == null ? 0 : d[2]))));
		}
		m = mul(m, mul(T(ACE_HAND_X, ACE_HAND_Y, 0), R(ACE_TILT, 0, 0)));
		int TW = aceTex.getWidth(), TH = aceTex.getHeight();
		int[] tp = aceTex.getRGB(0, 0, TW, TH, null, 0, TW);
		float[] a = aceQuads;
		for (int i = 0; i < a.length; i += 23) {
			double[][] v = new double[4][];
			for (int k = 0; k < 4; k++) {
				int b = i + 3 + k * 5;
				v[k] = apply(m, -a[b + 2] * ACE_SCALE, -(a[b + 1] - ACE_GRIP_Y) * ACE_SCALE, -(a[b] - ACE_GRIP_X) * ACE_SCALE);
			}
			double lnx = -a[i + 2], lny = -a[i + 1], lnz = -a[i];
			double nx = m[0][0] * lnx + m[0][1] * lny + m[0][2] * lnz, ny = m[1][0] * lnx + m[1][1] * lny + m[1][2] * lnz, nz = m[2][0] * lnx + m[2][1] * lny + m[2][2] * lnz;
			double shade = 0.62 + 0.38 * Math.abs(nx * light[0] + ny * light[1] + nz * light[2]);
			// sommets HG(0), BG(1), BD(2), HD(3) : repère affine HG -> HD (s), HG -> BG (t) ; pas de culling (comme entityCutoutNoCull)
			double[] A = v[0], B = v[3], Cc = v[1];
			double px = W / 2.0 + (A[0] - ctr[0]) * scale, py = H / 2.0 + (A[1] - ctr[1]) * scale;
			double eux = (B[0] - A[0]) * scale, euy = (B[1] - A[1]) * scale, evx = (Cc[0] - A[0]) * scale, evy = (Cc[1] - A[1]) * scale;
			double det = eux * evy - evx * euy;
			if (Math.abs(det) < 1e-6) continue;
			int xa = Math.max(0, (int) Math.floor(Math.min(Math.min(px, px + eux), Math.min(px + evx, px + eux + evx))));
			int xb = Math.min(W, (int) Math.ceil(Math.max(Math.max(px, px + eux), Math.max(px + evx, px + eux + evx))));
			int ya = Math.max(0, (int) Math.floor(Math.min(Math.min(py, py + euy), Math.min(py + evy, py + euy + evy))));
			int yb = Math.min(H, (int) Math.ceil(Math.max(Math.max(py, py + euy), Math.max(py + evy, py + euy + evy))));
			for (int yy = ya; yy < yb; yy++) for (int xx = xa; xx < xb; xx++) {
				double rx = xx + 0.5 - px, ry = yy + 0.5 - py;
				double s = (evy * rx - evx * ry) / det, t = (-euy * rx + eux * ry) / det;
				if (s < 0 || s >= 1 || t < 0 || t >= 1) continue;
				double depth = A[2] + s * (B[2] - A[2]) + t * (Cc[2] - A[2]);
				int idx = yy * W + xx;
				if (depth >= zbuf[idx]) continue;
				double u = a[i + 6] + s * (a[i + 21] - a[i + 6]) + t * (a[i + 11] - a[i + 6]);
				double w = a[i + 7] + s * (a[i + 22] - a[i + 7]) + t * (a[i + 12] - a[i + 7]);
				int col = tp[(int) clamp(w * TH, 0, TH - 1) * TW + (int) clamp(u * TW, 0, TW - 1)];
				if ((col >>> 24) < 128) continue;
				zbuf[idx] = depth;
				img[idx] = rgb((int) (r(col) * shade), (int) (g(col) * shade), (int) (b(col) * shade));
			}
		}
	}

	// ==================================================================== oeuf d'apparition 16 x 16
	static BufferedImage egg() {
		BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		Random rr = new Random(3);
		for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
			double nx = (x + 0.5 - 8) / 5.4, ny = (y + 0.5 - 9.2) / 6.6;
			double k = nx * nx / (1 - 0.22 * ny) + ny * ny;
			if (ny < -0.0) k = nx * nx / (1 - 0.35 * ny) + ny * ny;
			if (k > 1) continue;
			int c = mix(COAT_HI, COAT_D, (nx + ny + 1.2) / 2.6);
			if (Math.abs(ny - 0.25) < 0.1) c = GOLD;                               // galon
			if (rr.nextDouble() < 0.09 && k < 0.8) c = GOLD;                        // taches dorées
			if (k > 0.82) c = mix(c, 0, 0.45);
			img.setRGB(x, y, 0xff000000 | c);
		}
		return img;
	}

	// ==================================================================== sortie
	public static void main(String[] args) throws Exception {
		build();
		walk(ROOTP);
		loadAce();
		if (!pack(TEX)) {
			TEX = 256;
			if (!pack(TEX)) throw new IllegalStateException("texture trop petite");
		}
		Files.createDirectories(OUT_TOOLS);
		BufferedImage tex = paintTexture();
		ImageIO.write(tex, "png", OUT_TEX.toFile());
		ImageIO.write(tex, "png", OUT_TOOLS.resolve("Roger_MinePiece_texture.png").toFile());
		ImageIO.write(egg(), "png", OUT_EGG.toFile());
		Files.writeString(OUT_JAVA, java(), StandardCharsets.UTF_8);
		ByteArrayOutputStream buf = new ByteArrayOutputStream();
		ImageIO.write(tex, "png", buf);
		Files.writeString(OUT_TOOLS.resolve("Roger_MinePiece.bbmodel"), bbmodel(buf.toByteArray()), StandardCharsets.UTF_8);

		Object[][] views = {{"face", 0.0}, {"trois_quarts", -35.0}, {"profil_droit", -90.0}, {"profil_gauche", 90.0}, {"dos", 180.0}};
		int VW = 560, VH = 720;
		BufferedImage sheet = new BufferedImage(VW * views.length, VH, BufferedImage.TYPE_INT_RGB);
		for (int i = 0; i < views.length; i++) {
			BufferedImage im = render(tex, (double) views[i][1], null, VW, VH, 17.0, v3(0, 9, 0), 0);
			ImageIO.write(im, "png", OUT_TOOLS.resolve("apercu_" + views[i][0] + ".png").toFile());
			sheet.getGraphics().drawImage(im, VW * i, 0, null);
		}
		ImageIO.write(sheet, "png", OUT_TOOLS.resolve("apercu_planche.png").toFile());
		ImageIO.write(render(tex, -18, null, 520, 480, 46, v3(0, -4.2, -2), 0), "png", OUT_TOOLS.resolve("apercu_gros_plan_visage.png").toFile());
				ImageIO.write(render(tex, -60, null, 760, 560, 20, v3(-6, 10, -8), 6), "png", OUT_TOOLS.resolve("apercu_gros_plan_sabre.png").toFile());
		ImageIO.write(render(tex, 150, null, 620, 560, 18, v3(0, 4, 0), 14), "png", OUT_TOOLS.resolve("apercu_gros_plan_col_epaulettes.png").toFile());
		// pose des références : bras droit levé, poing gauche sur la hanche
		Map<String, double[]> pose = new HashMap<>();
		pose.put("right_arm", v3(-2.5, 0.2, -0.35));
		pose.put("left_arm", v3(0.15, 0, -0.55));
		pose.put("head", v3(0.05, 0.12, 0));
		ImageIO.write(render(tex, -25, pose, 640, 780, 17, v3(0, 6, 0), 0), "png", OUT_TOOLS.resolve("apercu_pose.png").toFile());
		System.out.println("cubes " + CUBES.size() + " parties " + ALL.size() + " texture " + TEX);
	}
}
