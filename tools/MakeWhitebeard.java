/*
 * Edward Newgate « Barbe Blanche » (boss / PNJ) : génère tout le visuel à partir d'une seule description du modèle.
 *
 *   java tools/MakeWhitebeard.java       (depuis la racine du projet, JDK 25 ; aucune dépendance)
 *
 * Produit :
 *   - src/client/java/minepiece/noah/client/render/WhitebeardModels.java  géométrie pour Minecraft
 *   - src/client/resources/assets/minepiece/textures/entity/whitebeard.png texture (déclarée TEX, PNG en TEX*K)
 *   - src/client/resources/assets/minepiece/textures/item/whitebeard_spawn_egg.png
 *   - tools/whitebeard/Whitebeard_MinePiece.bbmodel                        modèle Blockbench (Modded Entity) modifiable
 *   - tools/whitebeard/apercu_*.png                                        aperçus : face, dos, profils, trois quarts, gros plans, pose
 *
 * Proportions EXACTES d'un skin Minecraft (Steve) : tête 8x8x8, torse 8x12x4, bras et jambes 4x12x4, 32 px = 2 blocs.
 * Dépassent de la silhouette : bandana noué, moustache en croissant, manteau de capitaine (col, épaulettes, pans).
 * Le bisento est un modèle à part (comme ACE pour Roger) : la main droite est en position de prise.
 * Les formes courbes (franges, pans, cicatrices) sont découpées par la transparence de la texture.
 * Unités : 1 = 1/16 de bloc, y vers le BAS, pieds en y = 24. Les animations sont dans WhitebeardRenderer.java.
 */
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import javax.imageio.ImageIO;

public class MakeWhitebeard {
	static final Path ROOT = Path.of(System.getProperty("user.dir"));
	static final Path OUT_JAVA = ROOT.resolve("src/client/java/minepiece/noah/client/render/WhitebeardModels.java");
	static final Path OUT_TEX = ROOT.resolve("src/client/resources/assets/minepiece/textures/entity/whitebeard.png");
	static final Path OUT_EGG = ROOT.resolve("src/client/resources/assets/minepiece/textures/item/whitebeard_spawn_egg.png");
	static final Path OUT_TOOLS = ROOT.resolve("tools/whitebeard");

	static int TEX = 128;
	static final int K = 8;
	static final int NONE = -1;

	// ==================================================================== couleurs
	static int C(String h) { return Integer.parseInt(h.substring(1), 16); }
	static final int SKIN = C("#d39a6b"), SKIN_S = C("#b07a4f"), SKIN_D = C("#7c4e31"), SKIN_HI = C("#e9ba8b");
	static final int SCAR = C("#b4624a"), SCAR_D = C("#7a3424"), SCAR_HI = C("#d58a70");
	static final int BAND = C("#222128"), BAND_S = C("#131217"), BAND_HI = C("#41404b");
	static final int MUS = C("#f5f3ed"), MUS_S = C("#cdc9bf"), MUS_D = C("#9d998f");
	static final int BROWC = C("#6d665d"), EYE_W = C("#eee6c8"), PUPIL = C("#2a1a12"), LIP = C("#8a4c3a");
	static final int COAT = C("#efefea"), COAT_S = C("#cdcdc8"), COAT_D = C("#a3a39e"), COAT_HI = C("#ffffff");
	static final int LINING = C("#8c1d2d"), LINING_S = C("#5c0e1c"), LINING_HI = C("#ad3546");
	static final int GOLD = C("#dcb54c"), GOLD_D = C("#9c7a24"), GOLD_HI = C("#fbeaa0");
	static final int FRINGE_C = C("#ede08c"), FRINGE_D = C("#bdae5c");
	static final int SASH = C("#2f2d35"), SASH_S = C("#1b1a20"), SASH_HI = C("#4c4a55");
	static final int PANTS = C("#ddd4a3"), PANTS_S = C("#b9ae7e"), PANTS_D = C("#8a7f57"), PANTS_HI = C("#f1eac2");
	static final int BOOT = C("#1d1d22"), BOOT_D = C("#0c0c0f"), BOOT_HI = C("#45454f"), SOLE = C("#111114");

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

	static double hash(double x, double y) {
		double h = Math.sin(x * 127.1 + y * 311.7) * 43758.5453;
		return frac(h);
	}

	/** Distance du point (x, y) au segment (ax, ay) - (bx, by). */
	static double seg(double x, double y, double ax, double ay, double bx, double by) {
		double dx = bx - ax, dy = by - ay;
		double k = clamp(((x - ax) * dx + (y - ay) * dy) / (dx * dx + dy * dy), 0, 1);
		return Math.hypot(x - ax - k * dx, y - ay - k * dy);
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

	static final P FRINGE = (f, s, t, W, H) -> {
		if (f.equals("bottom")) return FRINGE_D;
		if (t * H > H - 0.25 && frac(s * 3) < 0.4) return NONE;                // bouts effilés
		return s > 0.3 ? mix(FRINGE_C, FRINGE_D, t * 0.8) : FRINGE_D;
	};

	// ---------------------------------------------------------------- tête
	static int bandTex(double u, double v) {
		double k = Math.sin(u * 1.7 + v * 2.4) + 0.5 * Math.sin(v * 5.1 - u);
		if (k > 1.15) return BAND_HI;
		if (k < -1.0) return BAND_S;
		return BAND;
	}

	/** Visage 8 x 8 (x -4 droite du perso .. 4, y 0 haut .. 8) : vieux capitaine sévère, rides profondes. */
	static int face(double x, double y) {
		double ax = Math.abs(x);
		if (y < 2.0) return bandTex(x, y);                                     // sous le bandana
		int c = SKIN;
		if (y < 2.3) c = mix(c, SKIN_S, 0.6);                                  // ombre du bandana
		if (ax > 3.3) c = mix(c, SKIN_S, (ax - 3.3) * 1.3);
		// rides du front
		for (double l : new double[] {2.45, 2.75}) if (Math.abs(y - l - 0.06 * Math.cos(x * 1.4)) < 0.05 && ax < 2.4) c = SKIN_D;
		// arcade sourcilière lourde, sourcils gris froncés
		double by = 3.05 + 0.16 * (2.8 - ax);
		if (0.4 < ax && ax < 3.1 && Math.abs(y - by) < 0.17) return BROWC;
		if (0.4 < ax && ax < 3.1 && y > by + 0.17 && y < by + 0.32) c = SKIN_D;   // ombre sous l'arcade
		if (ax < 0.4 && Math.abs(y - 3.3) < 0.3 && frac(x * 4) < 0.25) c = SKIN_D;  // plis du froncement
		// yeux étroits, regard dur
		double ey = 3.78;
		if (0.75 < ax && ax < 2.6) {
			double k = (ax - 0.75) / 1.85;
			double half = 0.05 + 0.13 * Math.sin(Math.PI * k);
			double dy = y - ey;
			if (Math.abs(dy) < half + 0.06) {
				if (dy < -half + 0.06) return SKIN_D;                             // paupière lourde
				if (1.35 < ax && ax < 1.72) return PUPIL;
				return EYE_W;
			}
			if (dy > half + 0.1 && dy < half + 0.18 && k > 0.1 && k < 0.95) c = SKIN_D;   // poches
			if (dy > half + 0.35 && dy < half + 0.42 && k > 0.25 && k < 0.85) c = SKIN_S;
		}
		// pattes d'oie
		if (ax > 2.65 && ax < 3.3 && (Math.abs(y - ey - (ax - 2.65) * 0.5) < 0.05 || Math.abs(y - ey + (ax - 2.65) * 0.3) < 0.05)) c = SKIN_D;
		// nez (relief) : ombres
		if (0.62 < ax && ax < 0.9 && 3.9 < y && y < 5.2) return SKIN_S;
		// sillons naso-géniens profonds
		if (Math.abs(ax - (1.0 + (y - 4.9) * 0.55)) < 0.07 && y > 4.9 && y < 7.3) return SKIN_D;
		// moustache (relief) : base blanche sous la géométrie
		if (ax < 2.4 && 4.95 < y && y < 6.05) return MUS;
		// bouche : trait sévère, lèvre inférieure
		if (ax < 1.25 && Math.abs(y - 6.32) < 0.07) return LIP;
		if (ax < 1.0 && y > 6.39 && y < 6.6) c = mix(SKIN, LIP, 0.35);
		if (ax < 0.9 && Math.abs(y - 6.95) < 0.05) c = SKIN_S;                // creux sous la lèvre
		// menton carré, fossette
		if (y > 7.1) c = mix(c, SKIN_S, 0.2);
		if (ax < 0.08 && y > 7.3) c = SKIN_D;
		if (y > 7.75) c = mix(c, SKIN_D, 0.4);
		return c;
	}

	static final P SKULL = (f, s, t, W, H) -> {
		switch (f) {
			case "north": return face((s - 0.5) * W, t * H);
			case "top": return bandTex(s * 8, t * 8);
			case "bottom": return SKIN_D;
			case "south": {
				double y = t * H;
				if (y < 4.0) return bandTex(s * 8, y);
				int c = mix(SKIN, SKIN_S, 0.2 + t * 0.4);
				if (Math.abs(y - 6.6) < 0.05 && Math.abs(s - 0.5) < 0.3) c = SKIN_S;   // pli de la nuque
				return c;
			}
			default: {
				double back = f.equals("west") ? s : 1 - s;                     // 0 = nuque, 1 = visage
				double y = t * H;
				if (y < 2.8) return bandTex(back * 8, y);
				int c = mix(SKIN, SKIN_S, 0.25 + t * 0.35);
				if (back > 0.78 && Math.abs(y - 6.4 + back) < 0.05) c = SKIN_D;  // ride de la joue
				return c;
			}
		}
	};

	static final P BANDANA = (f, s, t, W, H) -> {
		if (f.equals("bottom")) return BAND_S;
		int c = bandTex(s * W, t * H);
		if (!f.equals("top")) c = mix(c, BAND_S, t * 0.4);
		if (!f.equals("top") && t * H > H - 0.15) c = BAND_S;                 // ourlet
		return c;
	};

	static final P BAND_TAIL = (f, s, t, W, H) -> {
		if (f.equals("bottom")) return NONE;
		double edge = Math.abs(s - 0.5) * 2;
		if (t > 0.82 + 0.18 * (1 - edge) && edge > 0.2) return NONE;           // bout coupé en pointe
		int c = bandTex(s * W * 2, t * H);
		return mix(c, BAND_S, t * 0.5);
	};

	static final P NOSE = (f, s, t, W, H) -> {
		if (f.equals("bottom")) return SKIN_D;
		if (f.equals("north")) return mix(SKIN_HI, SKIN, t);
		return mix(SKIN, SKIN_S, t);
	};

	static final P EAR = (f, s, t, W, H) -> (0.3 < s && s < 0.7 && 0.25 < t && t < 0.75) ? SKIN_D : SKIN_S;

	static final P BROW = (f, s, t, W, H) -> f.equals("top") ? mix(BROWC, MUS, 0.3) : BROWC;

	/** Moustache blanche : poils peignés, ombre dessous. */
	static final P MUSTACHE = (f, s, t, W, H) -> {
		if (f.equals("bottom")) return MUS_D;
		if (f.equals("top")) return COAT_HI;
		int c = mix(MUS, MUS_S, t * 0.8);
		if (frac(t * H * 3.2 + s * 0.4) < 0.16) c = mix(c, MUS_S, 0.7);
		return c;
	};

	// ---------------------------------------------------------------- torse nu
	/** Torse 8 x 12 : pectoraux massifs, abdominaux, cicatrices (croix sur le pectoral gauche, balafre en diagonale à droite). */
	static int chest(double x, double y) {
		double ax = Math.abs(x);
		int c = SKIN;
		double pecLine = 4.2 + 0.18 * ax;
		if (y > 0.9 && y < pecLine) c = mix(SKIN, SKIN_HI, 0.3 * (1 - Math.abs(ax - 1.6) * 0.6));
		if (Math.abs(y - pecLine) < 0.14 && ax > 0.2) c = SKIN_D;
		if (Math.abs(y - (0.9 + ax * 0.12)) < 0.07 && 0.5 < ax && ax < 2.6) c = SKIN_S;   // clavicules
		if (ax < 0.1 && y > 1.2 && y < 10) c = SKIN_S;                                   // ligne médiane
		if (y > 4.6 && y < 9.5 && ax < 2.0) {                                             // abdominaux
			for (double l : new double[] {5.9, 7.1, 8.3}) if (Math.abs(y - l - ax * 0.05) < 0.08) c = SKIN_S;
		}
		if (Math.abs(ax - (2.1 + (y - 4.6) * 0.1)) < 0.08 && y > 4.6 && y < 10) c = SKIN_S;   // obliques
		if (ax > 2.6 && y > 4.6 && y < 7.6 && frac(y * 1.3) < 0.12) c = SKIN_S;           // dentelé
		if (ax < 0.2 && Math.abs(y - 9.2) < 0.2) c = SKIN_D;                               // nombril
		if (y < 0.6) c = mix(c, SKIN_S, 0.45);
		// cicatrices (repeintes aussi sous le relief)
		double d1 = Math.min(seg(x, y, 0.9, 1.6, 3.2, 3.9), seg(x, y, 3.2, 1.6, 0.9, 3.9));   // croix (gauche du perso)
		double d2 = seg(x, y, -3.6, 1.2, -0.7, 4.4);                                      // balafre (droite du perso)
		double d = Math.min(d1, d2);
		if (d < 0.2) return d < 0.08 ? SCAR_HI : SCAR;
		if (d < 0.28) return SCAR_D;
		// points de suture sur la balafre
		if (d2 < 0.55 && frac((x + 3.6) * 1.6) < 0.12) return SCAR_D;
		return c;
	}

	static final P TORSO = (f, s, t, W, H) -> {
		if (f.equals("north")) return chest((s - 0.5) * W, t * H);
		if (f.equals("top")) return SKIN;
		if (f.equals("bottom")) return SKIN_D;
		double y = t * H;
		int c = mix(SKIN, SKIN_S, 0.15 + 0.4 * t);
		if (f.equals("south")) {
			double x = (s - 0.5) * W, ax = Math.abs(x);
			if (ax < 0.12 && y > 0.8) c = SKIN_S;                                 // colonne
			if (Math.abs(ax - 2.0 - y * 0.1) < 0.08 && y > 1.2 && y < 5.2) c = SKIN_S;   // omoplates
			if (y > 5.5 && Math.abs(ax - 1.0) < 0.07) c = SKIN_S;                  // lombaires
			return c;
		}
		if (y > 4 && y < 8 && frac(y * 1.2 + s) < 0.1) c = SKIN_S;             // côtes / dentelé
		return c;
	};

	/** Relief musculaire : plaques de peau légèrement saillantes. */
	static P muscle(boolean pec) {
		return (f, s, t, W, H) -> {
			if (f.equals("bottom")) return SKIN_D;
			if (f.equals("top")) return SKIN_HI;
			if (!f.equals("north")) return SKIN_S;
			int c = mix(SKIN_HI, SKIN, t);
			if (pec && t > 0.78) c = mix(c, SKIN_S, (t - 0.78) * 4);
			return c;
		};
	}

	/** Cicatrice en relief : bourrelet clair, bords sombres. */
	static final P SCAR_RIDGE = (f, s, t, W, H) -> {
		if (f.equals("north") || f.equals("top")) return (t > 0.3 && t < 0.7) ? SCAR_HI : SCAR;
		return SCAR_D;
	};

	// ---------------------------------------------------------------- ceinture noire
	static final P SASH_WRAP = (f, s, t, W, H) -> {
		if (f.equals("top")) return SASH_S;
		if (f.equals("bottom")) return SASH_S;
		double y = t * H;
		int c = mix(SASH_HI, SASH_S, t * 0.7);
		double k = frac(y * 1.25 + Math.sin(s * W * 1.1) * 0.3);
		if (k < 0.16) c = mix(c, SASH_S, 0.7);
		else if (k < 0.28) c = mix(c, SASH_HI, 0.5);
		return c;
	};

	static final P SASH_PANEL = (f, s, t, W, H) -> {
		if (f.equals("top")) return SASH_S;
		if (f.equals("bottom")) return SASH_S;
		double u = s * W, y = t * H;
		int c = mix(SASH_HI, SASH, t * 0.6);
		if (Math.sin(u * 4.5 + y * 0.12) > 0.55) c = mix(c, SASH_S, 0.6);    // plis verticaux
		if (y > H - 0.25) c = SASH_S;
		return c;
	};

	static final P SASH_KNOT = (f, s, t, W, H) -> {
		double d = Math.hypot(s - 0.5, t - 0.5);
		if (d > 0.62) return NONE;
		int c = mix(SASH_HI, SASH_S, d * 1.5);
		if (Math.abs(s - t) < 0.08 || Math.abs(s + t - 1) < 0.08) c = SASH_S;
		return c;
	};

	// ---------------------------------------------------------------- manteau
	/** Doublure rouge à motif d'écailles (crocodile). */
	static int scales(double u, double v) {
		double row = Math.floor(v * 1.9);
		double off = (row % 2) * 0.5;
		double cu = frac(u * 1.6 + off), cv = frac(v * 1.9);
		double d = Math.hypot((cu - 0.5) * 1.1, cv * 0.95);
		int c = mix(LINING_HI, LINING_S, cv * 0.9);
		if (d > 0.5 && d < 0.62) c = LINING_S;
		return c;
	}

	/** Manteau blanc : plis doux, doublure rouge écaillée, galons dorés aux ourlets et aux bords d'ouverture. */
	static P coat(String part) {
		String inner = switch (part) {
			case "back" -> "north";
			case "side_r" -> "east";
			case "side_l" -> "west";
			default -> "south";
		};
		return (f, s, t, W, H) -> {
			if (f.equals(inner)) return scales(s * W, t * H);
			if (f.equals("top")) return GOLD;
			if (f.equals("bottom")) return GOLD_D;
			boolean edgeFace = switch (part) {
				case "back" -> f.equals("west") || f.equals("east");
				case "side_r", "side_l" -> f.equals("north");
				case "front_r" -> f.equals("east");
				case "front_l" -> f.equals("west");
				default -> false;
			};
			if (edgeFace) return mix(GOLD, GOLD_D, t);
			double u = s * W, y = t * H;
			if (H - y < 0.4) return H - y < 0.1 ? GOLD_D : mix(GOLD_HI, GOLD, (H - y) / 0.4);   // ourlet doré
			double edge = switch (part) {
				case "front_r" -> (1 - s) * W;
				case "front_l" -> s * W;
				case "side_r" -> f.equals("west") ? (1 - s) * W : 99;
				case "side_l" -> f.equals("east") ? s * W : 99;
				default -> 99;
			};
			if (edge < 0.35) return edge < 0.1 ? GOLD_D : mix(GOLD_HI, GOLD, edge / 0.35);
			// revers rouge (doublure retournée) le long de l'ouverture
			if (edge < 0.9) return scales(u, y);
			double fold = Math.sin(u * 1.8 + y * 0.15 + (part.equals("back") ? 0.0 : 1.3));
			int c = fold > -0.15 ? COAT : (fold > -0.75 ? COAT_S : COAT_D);
			if (fold > 0.85) c = COAT_HI;
			return mix(c, COAT_D, t * 0.2);
		};
	}

	/** Haut des côtés du manteau : manche vide qui pend, avec un parement rouge et des boutons dorés en bas. */
	static P coatSleeveSide(String part) {
		P base = coat(part);
		boolean right = part.equals("side_r");
		return (f, s, t, W, H) -> {
			String outer = right ? "west" : "east";
			double y = t * H;
			if (f.equals(outer) && y > H - 2.4 && y < H - 0.45) {
				double u = s * W;
				if (Math.abs(y - (H - 1.45)) < 0.22 && frac(u / 1.2) < 0.3) return GOLD_HI;   // boutons
				if (Math.abs(y - (H - 2.4)) < 0.12 || Math.abs(y - (H - 0.5)) < 0.12) return GOLD;
				return scales(u, y);
			}
			return base.p(f, s, t, W, H);
		};
	}

	/** Grand col relevé : blanc dehors, doublure écaillée dedans, liseré doré. */
	static P collar(String part) {
		String inner = switch (part) { case "back" -> "north"; case "side_r" -> "east"; default -> "west"; };
		return (f, s, t, W, H) -> {
			if (f.equals("top") || t * H < 0.35) return t * H < 0.1 ? GOLD_HI : GOLD;
			if (f.equals(inner)) return scales(s * W * 1.3, t * H * 1.3);
			if (f.equals("bottom")) return COAT_D;
			double u = s * W;
			if (u < 0.28 || u > W - 0.28) return GOLD;
			return mix(COAT_HI, COAT_S, t);
		};
	}

	/** Revers pointus (triangle découpé) : blanc, bord doré, doublure dessous. */
	static P coatLapel(boolean innerAtS1) {
		return (f, s, t, W, H) -> {
			double u = innerAtS1 ? s : 1 - s;
			double lim = 1.0 - 0.75 * (1 - u);
			if (t > lim) return NONE;
			if (!f.equals("north")) return f.equals("south") ? LINING : GOLD_D;
			if (t > lim - 0.12 || u > 0.88 || u < 0.08) return GOLD;
			return mix(COAT_HI, COAT_S, t);
		};
	}

	static final P COAT_CAP = (f, s, t, W, H) -> {
		if (f.equals("bottom")) return LINING_S;
		if (f.equals("top")) {
			if (s * W < 0.3 || (1 - s) * W < 0.3 || t * H < 0.3 || (1 - t) * H < 0.3) return GOLD;
			return mix(COAT_HI, COAT, t);
		}
		return GOLD_D;
	};

	static final P BUTTON = (f, s, t, W, H) -> {
		if (f.equals("north") || f.equals("top")) return Math.hypot(s - 0.4, t - 0.4) < 0.22 ? GOLD_HI : GOLD;
		return GOLD_D;
	};

	// ---------------------------------------------------------------- bras nus
	static P arm(boolean fistFront) {
		return (f, s, t, W, H) -> {
			double y = t * H;
			if (f.equals("top")) return SKIN;
			if (f.equals("bottom")) return SKIN_D;
			double bulge = Math.sin(Math.min(y, 6.5) / 6.5 * Math.PI);
			int c = mix(SKIN_S, SKIN_HI, 0.3 + 0.45 * bulge * (1 - Math.abs(s - 0.45) * 1.5));
			if (y > 5.8 && y < 6.3) c = mix(c, SKIN_D, 0.45);                      // pli du coude
			if (y > 6.6 && f.equals("north") && Math.abs(s - 0.35 - 0.05 * Math.sin(y * 2.5)) < 0.04) c = SKIN_S;   // veines
			if (y > 6.6 && f.equals("west") && Math.abs(s - 0.6 + 0.04 * Math.sin(y * 3)) < 0.035) c = SKIN_S;
			if (y > 1 && y < 5 && (f.equals("west") || f.equals("east")) && Math.abs(s - 0.5) < 0.04) c = SKIN_S;   // séparation biceps / triceps
			if (s < 0.06 || s > 0.94) c = mix(c, SKIN_D, 0.35);
			if (y > H - 2.2) {
				c = mix(SKIN, SKIN_S, 0.3);
				if (fistFront && f.equals("north") && frac(s * 4) < 0.1) c = SKIN_D;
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
		int c = mix(PANTS_HI, PANTS_S, t * 0.6);
		double k = 1.25 * Math.sin(u * 2.0 + Math.sin(y * 0.7) * 0.9 + (f.equals("south") || f.equals("east") ? 1.1 : 0));
		if (k > 0.95) c = mix(c, PANTS_D, 0.45);
		else if (k < -1.0) c = mix(c, PANTS_HI, 0.55);
		if ((f.equals("west") || f.equals("east")) && Math.abs(s - 0.5) < 0.03) c = mix(c, PANTS_D, 0.5);
		return c;
	};

	static final P PANTS_PUFF = (f, s, t, W, H) -> {
		if (f.equals("top")) return PANTS_S;
		if (f.equals("bottom")) return PANTS_D;
		int c = PANTS_P.p(f, s, t, W, H);
		if (t > 0.78) c = mix(c, PANTS_D, (t - 0.78) * 2.6);                   // retombée sur la botte
		return c;
	};

	static final P BOOT_P = (f, s, t, W, H) -> {
		int c = mix(BOOT_HI, BOOT, 0.3 + t * 0.7);
		if (f.equals("north") && Math.abs(s - 0.32) < 0.06) c = mix(c, BOOT_HI, 0.8);   // reflet du cuir verni
		if (frac(s * W * 1.7 + t * 0.4) < 0.06) c = mix(c, BOOT_D, 0.6);
		if (f.equals("top")) c = BOOT_D;
		return c;
	};

	static final P BOOT_CUFF = (f, s, t, W, H) -> {
		if (f.equals("top")) return BOOT_D;
		if (f.equals("bottom")) return BOOT_D;
		return t < 0.3 ? BOOT_HI : mix(BOOT, BOOT_D, t);
	};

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
		// ---- tête 8 x 8 x 8 : bandana noir noué, moustache blanche en croissant, visage ridé et sévère
		Part head = part("head", ZERO, ZERO, ROOTP);
		head.cube(-4, -8, -4, 8, 8, 8, SKULL);
		head.cube(-0.75, -4.95, -4.55, 1.5, 2.0, 0.6, NOSE);
		head.cube(-0.95, -3.35, -4.68, 1.9, 0.55, 0.7, NOSE);                 // bout du nez, large
		head.cube(-4.34, -4.4, -0.6, 0.36, 1.9, 1.3, EAR);
		head.cube(3.98, -4.4, -0.6, 0.36, 1.9, 1.3, EAR);
		part("brow_right", v3(-1.85, -4.85, -4.05), v3(0, 0, 0.18), head).cube(-1.3, -0.22, -0.3, 2.6, 0.44, 0.4, BROW);
		part("brow_left", v3(1.85, -4.85, -4.05), v3(0, 0, -0.18), head).cube(-1.3, -0.22, -0.3, 2.6, 0.44, 0.4, BROW);
		// bandana : calotte, bandeau tout autour, noeud et deux pans derrière
		Part band = part("bandana", ZERO, ZERO, head);
		band.cube(-4.3, -8.6, -4.3, 8.6, 0.7, 8.6, BANDANA);
		band.cube(-4.32, -8.3, -4.38, 8.64, 2.35, 0.38, BANDANA);
		band.cube(-4.38, -8.3, -4.3, 0.38, 3.25, 8.6, BANDANA);
		band.cube(4.0, -8.3, -4.3, 0.38, 3.25, 8.6, BANDANA);
		band.cube(-4.32, -8.3, 3.98, 8.64, 4.25, 0.4, BANDANA);
		band.cube(-1.1, -5.3, 4.25, 2.2, 1.5, 0.45, BANDANA);                 // noeud (plaqué : le col est juste derrière)
		part("bandana_tail_right", v3(-0.5, -4.3, 4.5), v3(0.08, 0, 0.18), band).cube(-0.75, 0, -0.18, 1.5, 3.4, 0.36, BAND_TAIL);
		part("bandana_tail_left", v3(0.55, -4.3, 4.5), v3(0.06, 0, -0.12), band).cube(-0.7, 0, -0.18, 1.4, 3.0, 0.36, BAND_TAIL);
		// moustache en croissant : masse centrale puis branches en 4 segments qui remontent en pointe jusqu'aux yeux
		Part mus = part("mustache", ZERO, ZERO, head);
		mus.cube(-2.25, -3.2, -4.86, 4.5, 1.35, 0.92, MUSTACHE);
		mus.cube(-1.0, -3.25, -4.92, 2.0, 0.55, 0.5, MUSTACHE);
		double[][] segs = {{1.8, 1.25, 0.95, 0.2}, {1.45, 1.05, 0.8, 0.36}, {1.25, 0.82, 0.64, 0.42}, {1.0, 0.58, 0.48, 0.42}, {0.7, 0.34, 0.32, 0.36}};
		for (int sx : new int[] {-1, 1}) {
			String side = sx < 0 ? "right" : "left";
			Part prev = part("mustache_" + side, v3(2.05 * sx, -2.5, -4.42), v3(0, 0.22 * -sx, segs[0][3] * -sx), mus);
			prev.cube(sx < 0 ? -segs[0][0] : 0, -segs[0][1] / 2, -segs[0][2] / 2, segs[0][0], segs[0][1], segs[0][2], MUSTACHE);
			for (int i = 1; i < segs.length; i++) {
				double[] k = segs[i];
				Part p = part("mustache_" + side + "_" + i, v3(segs[i - 1][0] * 0.95 * sx, 0, 0), v3(0, 0.08 * -sx, k[3] * -sx), prev);
				p.cube(sx < 0 ? -k[0] : 0, -k[1] / 2, -k[2] / 2, k[0], k[1], k[2], MUSTACHE);
				prev = p;
			}
		}

		// ---- corps : torse 8 x 12 nu et musclé (relief), cicatrices, ceinture noire avec pan
		Part body = part("body", v3(0, 12, 0), ZERO, ROOTP);
		body.cube(-4, -12, -2, 8, 12, 4, TORSO);
		body.cube(-2.4, -12.7, -1.9, 4.8, 0.8, 3.8, flat(SKIN));              // cou épais
		Part mus3d = part("muscles", ZERO, ZERO, body);
		mus3d.cube(-3.75, -11.0, -2.22, 3.55, 3.25, 0.22, muscle(true));      // pectoraux
		mus3d.cube(0.2, -11.0, -2.22, 3.55, 3.25, 0.22, muscle(true));
		for (int row = 0; row < 3; row++) {                                    // abdominaux
			double y = -7.3 + row * 1.2;
			mus3d.cube(-1.85, y, -2.15, 1.7, 1.05, 0.15, muscle(false));
			mus3d.cube(0.15, y, -2.15, 1.7, 1.05, 0.15, muscle(false));
		}
		// cicatrices en relief : la croix sur le pectoral gauche, la balafre en diagonale à droite
		// (x torse = x texture ; y torse = y texture - 12)
		double[][] scars = {{2.05, -9.25, 3.25, 0.785}, {2.05, -9.25, 3.25, -0.785}, {-2.15, -9.2, 4.3, -0.84}};
		for (int i = 0; i < scars.length; i++) {
			double[] k = scars[i];
			part("scar_" + i, v3(k[0], k[1], -2.25), v3(0, 0, k[3]), body).cube(-k[2] / 2, -0.12, -0.1, k[2], 0.24, 0.12, SCAR_RIDGE);
		}
		body.cube(-4.32, -3.1, -2.34, 8.64, 3.1, 4.68, SASH_WRAP);
		body.cube(-4.4, -3.35, -2.42, 8.8, 0.65, 4.84, SASH_WRAP);            // bourrelet du haut
		body.cube(-2.1, -2.7, -2.85, 1.9, 1.7, 0.6, SASH_KNOT);
		Part panel = part("sash_panel", v3(-1.15, -1.3, -2.6), v3(-0.05, 0, 0.03), body);
		panel.cube(-1.05, 0, -0.2, 2.1, 7.4, 0.4, SASH_PANEL);
		panel.cube(-0.45, 0.3, -0.42, 1.2, 6.6, 0.3, SASH_PANEL);

		// ---- manteau de capitaine blanc sur les épaules : dos, côtés (manches vides à parement), col, revers, pans
		Part coatP = part("coat", ZERO, ZERO, body);
		coatP.cube(-8.75, -12.35, 2.15, 17.5, 12.4, 0.55, coat("back"));
		coatP.cube(-5.6, -12.75, 0.0, 11.2, 0.45, 5.75, COAT_CAP);              // empiècement jusqu'au col
		Part sideR = part("coat_side_right", v3(-8.45, -12.35, 0), v3(0, 0, 0.05), coatP);
		sideR.cube(-0.28, 0, -2.7, 0.55, 12.4, 4.9, coatSleeveSide("side_r"));
		Part sideL = part("coat_side_left", v3(8.45, -12.35, 0), v3(0, 0, -0.05), coatP);
		sideL.cube(-0.27, 0, -2.7, 0.55, 12.4, 4.9, coatSleeveSide("side_l"));
		Part col = part("collar", v3(0, -12.45, 5.15), v3(-0.16, 0, 0), coatP);   // derrière la tête (8 de profondeur, tête tournée de 20° max)
		col.cube(-5.6, -6.6, 0, 11.2, 6.6, 0.55, collar("back"));
		Part colR = part("collar_right", v3(-5.6, 0, 0.3), v3(0, -0.4, 0), col);
		colR.cube(0, -6.0, -3.5, 0.55, 6.0, 3.7, collar("side_r"));
		Part colL = part("collar_left", v3(5.6, 0, 0.3), v3(0, 0.4, 0), col);
		colL.cube(-0.55, -6.0, -3.5, 0.55, 6.0, 3.7, collar("side_l"));
		col.cube(-5.7, -6.75, -0.05, 0.7, 6.75, 0.65, collar("side_r"));
		col.cube(5.0, -6.75, -0.05, 0.7, 6.75, 0.65, collar("side_l"));
		part("coat_lapel_right", v3(-3.45, -12.4, -2.55), v3(0.12, 0, -0.18), coatP).cube(-1.2, 0, -0.18, 2.6, 3.8, 0.36, coatLapel(true));
		part("coat_lapel_left", v3(3.45, -12.4, -2.55), v3(0.12, 0, 0.18), coatP).cube(-1.4, 0, -0.18, 2.6, 3.8, 0.36, coatLapel(false));
		Part backLow = part("coat_back_low", v3(0, 0, 2.45), v3(0.12, 0, 0), coatP);
		backLow.cube(-9.2, 0, -0.27, 18.4, 10.8, 0.55, coat("back"));
		Part sideRLow = part("coat_side_right_low", v3(-9.05, 0, 0), v3(0, 0, 0.13), coatP);
		sideRLow.cube(-0.28, 0, -2.8, 0.55, 10.6, 5.4, coat("side_r"));
		Part sideLLow = part("coat_side_left_low", v3(9.05, 0, 0), v3(0, 0, -0.13), coatP);
		sideLLow.cube(-0.27, 0, -2.8, 0.55, 10.6, 5.4, coat("side_l"));
		Part frontRLow = part("coat_front_right_low", v3(-6.3, 0, -2.75), v3(-0.06, 0, 0.1), coatP);
		frontRLow.cube(-2.8, 0, -0.25, 5.6, 10.4, 0.5, coat("front_r"));
		Part frontLLow = part("coat_front_left_low", v3(6.3, 0, -2.75), v3(-0.06, 0, -0.1), coatP);
		frontLLow.cube(-2.8, 0, -0.25, 5.6, 10.4, 0.5, coat("front_l"));
		for (int k = 0; k < 5; k++) {                                         // boutons dorés le long de l'ouverture
			frontRLow.cube(1.4, 0.9 + k * 1.8, -0.55, 0.6, 0.6, 0.32, BUTTON);
			frontLLow.cube(-2.0, 0.9 + k * 1.8, -0.55, 0.6, 0.6, 0.32, BUTTON);
			sideR.cube(-0.55, 1.2 + k * 1.6, -2.95, 0.55, 0.55, 0.3, BUTTON);
			sideL.cube(0.0, 1.2 + k * 1.6, -2.95, 0.55, 0.55, 0.3, BUTTON);
		}
		P pleat = (f, s, t, W, H) -> {
			if (f.equals("top")) return COAT;
			if (H - t * H < 0.4 || f.equals("bottom")) return GOLD;
			if (f.equals("south")) return mix(COAT_HI, COAT, t * 0.6);
			return mix(COAT_S, COAT_D, t);
		};
		for (double[] k : new double[][] {{-6.0, 0.4, 0.9}, {-3.2, 0.55, 1.1}, {0.0, 0.35, 0.8}, {3.2, 0.55, 1.1}, {6.0, 0.4, 0.9}}) {
			coatP.cube(k[0] - k[2] / 2, -11.0, 2.7, k[2], 11.0, k[1], pleat);
		}
		for (double[] k : new double[][] {{-7.0, 0.45, 1.0}, {-4.0, 0.7, 1.2}, {-1.2, 0.45, 0.9}, {1.4, 0.7, 1.2}, {4.2, 0.5, 1.0}, {7.1, 0.6, 1.1}}) {
			backLow.cube(k[0] - k[2] / 2, 0, 0.25, k[2], 10.8, k[1], pleat);
		}

		// ---- bras nus et musclés (relief des épaules et biceps), poings ; épaulettes dorées à longues franges
		for (int sx : new int[] {-1, 1}) {
			String side = sx < 0 ? "right" : "left";
			double x0 = sx < 0 ? -3 : -1;
			Part arm = part(side + "_arm", v3(5 * sx, 2, 0), ZERO, ROOTP);
			arm.cube(x0, -2, -2, 4, 12, 4, arm(sx > 0));
			arm.cube(x0 - 0.2, -2.1, -2.2, 4.4, 2.8, 4.4, muscle(false));        // deltoïde
			arm.cube(x0 + 0.6, 1.0, -2.25, 2.8, 2.9, 0.3, muscle(true));          // biceps
			arm.cube(x0 + 0.7, 6.6, -2.18, 2.6, 2.4, 0.2, muscle(false));         // avant-bras
			if (sx > 0) {
				for (int i = 0; i < 4; i++) arm.cube(-0.85 + i * 0.95, 7.9, -2.35, 0.85, 1.25, 0.4, FINGER);
				arm.cube(-1.3, 8.2, -1.2, 0.35, 1.2, 1.6, FINGER);
			} else {
				for (int i = 0; i < 4; i++) arm.cube(1.0, 7.85, -1.75 + i * 0.9, 0.38, 1.3, 0.8, FINGER);   // prise (bisento)
				arm.cube(-0.6, 7.7, -2.38, 1.2, 1.1, 0.4, FINGER);
			}
			Part ep = part("epaulette_" + side, v3(sx < 0 ? -1.4 : 1.4, -2.0, 0), v3(0, 0, -0.08 * sx), arm);
			ep.cube(-2.6, -0.55, -2.7, 5.2, 0.55, 5.4, COAT_CAP);
			ep.cube(-2.4, -1.05, -2.35, 4.8, 0.5, 4.7, GOLDP);
			ep.cube(-1.6, -1.35, -1.6, 3.2, 0.3, 3.2, GOLDP);
			ep.cube(sx < 0 ? 1.7 : -2.6, -1.5, -0.5, 0.9, 0.45, 1.0, GOLDP);
			double edge = 2.55 * sx;
			for (int k = 0; k < 8; k++) {
				double z = -2.3 + k * 0.66;
				ep.cube(edge - 0.22 + 0.2 * sx, -0.7, z - 0.18, 0.44, 3.4, 0.36, FRINGE);
			}
			for (int k = 0; k < 5; k++) {
				double x = (0.3 + k * 0.48) * sx;
				ep.cube(x - 0.18, -0.7, -2.62, 0.36, 2.6, 0.36, FRINGE);
				ep.cube(x - 0.18, -0.7, 2.26, 0.36, 2.6, 0.36, FRINGE);
			}
		}

		// ---- jambes 4 x 12 x 4 : pantalon crème bouffant qui retombe sur des bottes noires montantes
		for (int sx : new int[] {-1, 1}) {
			String side = sx < 0 ? "right" : "left";
			Part leg = part(side + "_leg", v3(2 * sx, 12, 0), ZERO, ROOTP);
			leg.cube(-2, 0, -2, 4, 12, 4, PANTS_P);
			legLayer(leg, sx, 0.25, 0.3, 4.0, 0.25, PANTS_PUFF);
			legLayer(leg, sx, 0.45, 4.2, 3.4, 0.5, PANTS_PUFF);
			legLayer(leg, sx, 0.2, 7.2, 4.8, 0.2, BOOT_P);
			legLayer(leg, sx, 0.4, 7.0, 0.65, 0.4, BOOT_CUFF);                   // revers de la botte
			leg.cube(sx < 0 ? -2.3 : -2.0, 11.45, -2.75, 4.3, 0.55, 5.05, SOLE_P);
			leg.cube(-1.8, 10.0, -2.6, 3.6, 1.45, 0.45, BOOT_P);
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
				 * Géométrie d'Edward Newgate « Barbe Blanche » (proportions d'un skin Minecraft, %d cubes : tête > bandana / moustache,
				 * corps > muscles / cicatrices / ceinture / manteau (col, revers, pans), bras > épaulettes, jambes > bottes).
				 * FICHIER GÉNÉRÉ par tools/MakeWhitebeard.java (qui génère aussi la texture, le .bbmodel et les aperçus) : modifie le générateur.
				 * Texture déclarée %d x %d, fichier PNG en %d x %d (%d pixels par unité).
				 */
				public final class WhitebeardModels {
					public static final ModelLayerLocation WHITEBEARD = new ModelLayerLocation(MinePiece.id("whitebeard"), "main");

					private WhitebeardModels() {}

					public static void register() {
						ModelLayerRegistry.registerModelLayer(WHITEBEARD, WhitebeardModels::create);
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
				+ "\"name\":\"Whitebeard_MinePiece\",\"model_identifier\":\"whitebeard\",\"modded_entity_version\":\"Fabric/Yarn 1.17+\","
				+ "\"visible_box\":[2,3,0],\"variable_placeholders\":\"\",\"variable_placeholder_buttons\":[],"
				+ "\"resolution\":{\"width\":" + TEX + ",\"height\":" + TEX + "},"
				+ "\"elements\":[" + elements + "],\"outliner\":" + outliner + ","
				+ "\"textures\":[{\"path\":\"\",\"name\":\"Whitebeard_MinePiece_texture.png\",\"folder\":\"\",\"namespace\":\"minepiece\",\"id\":\"0\","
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
		drawBisento(img, zbuf, W, H, view, ctr, scale, light, pose);
		BufferedImage out = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
		out.setRGB(0, 0, W, H, img, 0, W);
		return out;
	}

	// ---- bisento (modèle Blockbench converti par tools/MakeAce.java) dans la main droite, même placement que BisentoLayer.java
	static final double BIS_SCALE = 0.56, BIS_GRIP_Y = 24.5, BIS_HAND_X = -1.0, BIS_HAND_Y = 9.0;
	/** Pose de repos du jeu (WhitebeardRenderer) : bras droit en avant et écarté, la hampe passe sur le côté devant le manteau. */
	static final double[] REST_RIGHT_ARM = {-0.4, 0, 0.25};
	static float[] bisQuads;
	static BufferedImage bisTex;

	static void loadBisento() {
		try {
			Path q = ROOT.resolve("src/client/resources/assets/minepiece/models/entity/bisento.quads");
			Path t = ROOT.resolve("src/client/resources/assets/minepiece/textures/entity/bisento.png");
			if (!Files.exists(q) || !Files.exists(t)) return;
			java.io.DataInputStream in = new java.io.DataInputStream(new java.io.ByteArrayInputStream(Files.readAllBytes(q)));
			float[] a = new float[in.readInt() * 23];
			for (int i = 0; i < a.length; i++) a[i] = in.readFloat();
			bisQuads = a;
			bisTex = ImageIO.read(t.toFile());
		} catch (Exception e) {
			System.out.println("bisento non chargé : " + e);
		}
	}

	static void drawBisento(int[] img, double[] zbuf, int W, int H, double[][] view, double[] ctr, double scale, double[] light, Map<String, double[]> pose) {
		if (bisQuads == null) return;
		Part arm = null;
		for (Part p : ALL) if (p.name.equals("right_arm")) arm = p;
		double[] d = pose == null ? null : pose.get("right_arm");
		double ax = d == null ? 0 : d[0], ay = d == null ? 0 : d[1], az = d == null ? 0 : d[2];
		double[][] m = mul(view, mul(T(arm.pivot[0], arm.pivot[1], arm.pivot[2]), R(ax, ay, az)));
		// hampe gardée verticale : on annule la rotation du bras (ordre inverse de ZYX)
		m = mul(m, mul(T(BIS_HAND_X, BIS_HAND_Y, 0), mul(R(-ax, 0, 0), mul(R(0, -ay, 0), R(0, 0, -az)))));
		int TW = bisTex.getWidth(), TH = bisTex.getHeight();
		int[] tp = bisTex.getRGB(0, 0, TW, TH, null, 0, TW);
		float[] a = bisQuads;
		for (int i = 0; i < a.length; i += 23) {
			double[][] v = new double[4][];
			for (int k = 0; k < 4; k++) {
				int b = i + 3 + k * 5;
				v[k] = apply(m, a[b + 2] * BIS_SCALE, -(a[b + 1] - BIS_GRIP_Y) * BIS_SCALE, a[b] * BIS_SCALE);
			}
			double lnx = a[i + 2], lny = -a[i + 1], lnz = a[i];
			double nx = m[0][0] * lnx + m[0][1] * lny + m[0][2] * lnz, ny = m[1][0] * lnx + m[1][1] * lny + m[1][2] * lnz, nz = m[2][0] * lnx + m[2][1] * lny + m[2][2] * lnz;
			double shade = 0.62 + 0.38 * Math.abs(nx * light[0] + ny * light[1] + nz * light[2]);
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
		Random rr = new Random(5);
		for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
			double nx = (x + 0.5 - 8) / 5.4, ny = (y + 0.5 - 9.2) / 6.6;
			double k = nx * nx / (1 - 0.22 * ny) + ny * ny;
			if (ny < 0) k = nx * nx / (1 - 0.35 * ny) + ny * ny;
			if (k > 1) continue;
			int c = mix(COAT_HI, COAT_D, (nx + ny + 1.2) / 2.6);
			if (Math.abs(ny - 0.25) < 0.1) c = LINING;                             // bande rouge
			if (rr.nextDouble() < 0.08 && k < 0.8) c = GOLD;
			if (k > 0.82) c = mix(c, 0, 0.4);
			img.setRGB(x, y, 0xff000000 | c);
		}
		return img;
	}

	// ==================================================================== sortie
	public static void main(String[] args) throws Exception {
		build();
		walk(ROOTP);
		loadBisento();
		if (!pack(TEX)) {
			TEX = 256;
			if (!pack(TEX)) throw new IllegalStateException("texture trop petite");
		}
		Files.createDirectories(OUT_TOOLS);
		BufferedImage tex = paintTexture();
		ImageIO.write(tex, "png", OUT_TEX.toFile());
		ImageIO.write(tex, "png", OUT_TOOLS.resolve("Whitebeard_MinePiece_texture.png").toFile());
		ImageIO.write(egg(), "png", OUT_EGG.toFile());
		Files.writeString(OUT_JAVA, java(), StandardCharsets.UTF_8);
		ByteArrayOutputStream buf = new ByteArrayOutputStream();
		ImageIO.write(tex, "png", buf);
		Files.writeString(OUT_TOOLS.resolve("Whitebeard_MinePiece.bbmodel"), bbmodel(buf.toByteArray()), StandardCharsets.UTF_8);

		Map<String, double[]> rest = new HashMap<>();
		rest.put("right_arm", REST_RIGHT_ARM);
		Object[][] views = {{"face", 0.0}, {"trois_quarts", -35.0}, {"profil_droit", -90.0}, {"profil_gauche", 90.0}, {"dos", 180.0}};
		int VW = 560, VH = 720;
		BufferedImage sheet = new BufferedImage(VW * views.length, VH, BufferedImage.TYPE_INT_RGB);
		for (int i = 0; i < views.length; i++) {
			BufferedImage im = render(tex, (double) views[i][1], rest, VW, VH, 17.0, v3(0, 9, 0), 0);
			ImageIO.write(im, "png", OUT_TOOLS.resolve("apercu_" + views[i][0] + ".png").toFile());
			sheet.getGraphics().drawImage(im, VW * i, 0, null);
		}
		ImageIO.write(sheet, "png", OUT_TOOLS.resolve("apercu_planche.png").toFile());
		ImageIO.write(render(tex, -18, null, 560, 480, 44, v3(0, -4.2, -2), 0), "png", OUT_TOOLS.resolve("apercu_gros_plan_visage.png").toFile());
		ImageIO.write(render(tex, -10, rest, 600, 560, 30, v3(0, 7, -2), 0), "png", OUT_TOOLS.resolve("apercu_gros_plan_torse.png").toFile());
		ImageIO.write(render(tex, 150, rest, 620, 560, 18, v3(0, 4, 0), 14), "png", OUT_TOOLS.resolve("apercu_gros_plan_col_epaulettes.png").toFile());
		// pose des références : bras droit tendu (tient le bisento), poing gauche serré
		Map<String, double[]> pose = new HashMap<>();
		pose.put("right_arm", v3(-0.35, 0, 0.25));
		pose.put("left_arm", v3(0.1, 0, -0.18));
		pose.put("head", v3(0.08, 0.1, 0));
		ImageIO.write(render(tex, -25, pose, 640, 780, 17, v3(0, 6, 0), 0), "png", OUT_TOOLS.resolve("apercu_pose.png").toFile());
		System.out.println("cubes " + CUBES.size() + " parties " + ALL.size() + " texture " + TEX);
	}
}
