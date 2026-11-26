import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

/**
 * Texture de l'Homme-Poisson requin (race jouable) : textures/entity/fishman/shark.png, 256 x 256.
 *
 *   java tools/MakeFishman.java        (depuis la racine du projet)
 *
 * Le modèle (client/fishman/FishmanModels) déclare une texture de 64 x 64 « unités » : chaque unité du modèle vaut donc
 * 4 x 4 pixels ici (4 fois la résolution d'un skin) — assez pour la palmure des mains, les griffes et le relief
 * translucide des branchies (le visage reste celui du skin du joueur).
 *
 * Chaque cube est peint par un « shader » : pour chaque pixel de chaque face on calcule le point 3D correspondant (dans
 * les coordonnées du modèle du joueur : x vers la gauche du joueur, y vers le bas, z vers le dos) et sa couleur en
 * dépend. Les dégradés, le bruit de la peau et les contre-ombres continuent donc sans couture d'une face à l'autre et
 * d'un cube à l'autre (colonnes de l aileron, bras).
 *
 * Disposition des faces d'un cube (UV u, v ; dimensions w, h, d), identique à ModelPart.Cube de Minecraft :
 *   dessus (u+d, v) w x d (ligne 0 = arrière) ; dessous (u+d+w, v) w x d (ligne 0 = arrière) ;
 *   côté -x (u, v+d) d x h (colonne 0 = arrière) ; devant (u+d, v+d) w x h (colonne 0 = -x) ;
 *   côté +x (u+d+w, v+d) d x h (colonne 0 = avant) ; dos (u+2d+w, v+d) w x h (colonne 0 = +x).
 *
 * IMPORTANT : la géométrie (positions, tailles, UV) doit rester identique à FishmanModels (mêmes formules pour les
 * colonnes de l'aileron dorsal et des nageoires d'avant-bras : voir dorsal() et armFin()).
 * Aperçus « à plat » : tools/fishman/.
 */
public class MakeFishman {
	static final int S = 4;
	static final int SIZE = 64 * S;
	static final String OUT = "src/client/resources/assets/minepiece/textures/entity/fishman/";
	static final String PREVIEW = "tools/fishman/";

	static int[] px = new int[SIZE * SIZE];

	// ------------------------------------------------------------------ palette (requin bleu-gris, contre-ombre claire)
	static final int TOP = 0x3A5873;        // dos, dessus de la tête (ardoise bleue)
	static final int MID = 0x56789A;        // flancs
	static final int SIDE = 0x7896B0;       // bas des flancs
	static final int BELLY = 0xDCE4E6;      // ventre : gorge, menton, intérieur des bras
	static final int BELLY_SH = 0xB3C3CC;
	static final int GILL = 0x14212D;       // fond des branchies
	static final int GILL_RED = 0x4A1C26;   // lamelles rouges tout au fond
	static final int FIN_ROOT = 0x4B6D8E;
	static final int FIN_TIP = 0x283C52;
	static final int FIN_LEAD = 0x8DAFC6;
	static final int FIN_TRAIL = 0x1E2E40;
	static final int WEB = 0x86CBD0;        // palmure (membrane turquoise)
	static final int WEB_DK = 0x579FAB;
	static final int CLAW = 0x262A31;
	static final int CLAW_HI = 0x656C78;

	public static void main(String[] args) throws Exception {
		new File(OUT).mkdirs();
		new File(PREVIEW).mkdirs();

		// ---- branchies sur les côtés de la tête du joueur : relief (droite, gauche) puis fentes (droite, gauche)
		box(32, 0, 0, GILL_TOP, -0.5, 0, GILL_H, 4, (x, y, z, f, c, r) -> gillRim(x, y, z, f, true));
		box(40, 0, 0, GILL_TOP, -0.5, 0, GILL_H, 4, (x, y, z, f, c, r) -> gillRim(x, y, z, f, false));
		box(48, 0, 0, -1.5, -0.25, 0, 3, 0.5, (x, y, z, f, c, r) -> gillSlit(x, y, z, f, true));
		box(50, 0, 0, -1.5, -0.25, 0, 3, 0.5, (x, y, z, f, c, r) -> gillSlit(x, y, z, f, false));

		// ---- bras : couche raciale (mains + avant-bras), bras larges puis fins
		box(0, 16, -3, -2, -2, 4, 12, 4, (x, y, z, f, c, r) -> arm(x, y, z, f, c, r, true, 4));
		box(16, 16, -1, -2, -2, 4, 12, 4, (x, y, z, f, c, r) -> arm(x, y, z, f, c, r, false, 4));
		box(32, 16, -2, -2, -2, 3, 12, 4, (x, y, z, f, c, r) -> arm(x, y, z, f, c, r, true, 3));
		box(48, 16, -1, -2, -2, 3, 12, 4, (x, y, z, f, c, r) -> arm(x, y, z, f, c, r, false, 3));

		// ---- aileron dorsal : colonnes de 0.5 (voir dorsal())
		for (float[] col : dorsal()) {
			int i = (int) col[0];
			float th = col[5];
			box(4 * i, 32, -th / 2.0, col[3], col[1], th, col[4] - col[3], col[2] - col[1], MakeFishman::dorsalFin);
		}
		// ---- nageoires d'avant-bras (même forme pour les 4 bras, coordonnées locales)
		for (float[] col : armFin()) {
			int i = (int) col[0];
			box(3 * i, 40, 0, col[3], col[1], 0.5, col[4] - col[3], col[2] - col[1], MakeFishman::armFinShader);
		}

		BufferedImage img = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
		img.setRGB(0, 0, SIZE, SIZE, px, 0, SIZE);
		ImageIO.write(img, "png", new File(OUT + "shark.png"));
		previews(img);
		System.out.println("ok : " + OUT + "shark.png");
	}

	// ------------------------------------------------------------------ géométrie partagée avec FishmanModels

	static float q(double v) {
		return Math.round(v * 4.0) / 4.0F;
	}

	/**
	 * Aileron dorsal (coordonnées du torse : dos à z = 2). Colonnes {i, z0, z1, haut, bas, épaisseur}.
	 * Bord d'attaque (haut, vers la nuque) qui monte en se courbant vers l'arrière, pointe rabattue vers les pieds,
	 * bord de fuite concave (falciforme), plus fin vers la pointe.
	 */
	static List<float[]> dorsal() {
		List<float[]> l = new ArrayList<>();
		for (int i = 0; i < 10; i++) {
			float z0 = i == 0 ? 1.5F : 2.0F + 0.5F * i;
			float z1 = 2.5F + 0.5F * i;
			double t = (z1 - 2.0) / 5.0 - 0.05;
			float lead = q(1.0 + 5.4 * Math.pow(t, 1.5));
			float trail = q(7.0 - 0.1 * t - 4.0 * t * (1.0 - t) * Math.sin(Math.PI * t));
			if (trail - lead < 0.5F) {
				trail = lead + 0.5F;
			}
			float th = t < 0.55 ? 1.0F : t < 0.8 ? 0.75F : 0.5F;
			l.add(new float[] {i, z0, z1, lead, trail, th});
		}
		return l;
	}

	/**
	 * Nageoire d'avant-bras (coordonnées du bras : épaule à y = -2, main à y = 10, arrière du bras à z = 2).
	 * Colonnes {i, z0, z1, haut, bas} : bord d'attaque vers la main, pointe vers le coude.
	 */
	static List<float[]> armFin() {
		List<float[]> l = new ArrayList<>();
		for (int i = 0; i < 5; i++) {
			float z0 = i == 0 ? 1.5F : 1.75F + 0.5F * i;
			float z1 = 2.25F + 0.5F * i;
			double t = (z1 - 2.0) / 2.25 - 0.05;
			float hi = q(8.5 - 4.4 * Math.pow(t, 1.25));
			float lo = q(4.25 - 0.9 * t + 1.6 * t * (1.0 - t) * Math.sin(Math.PI * t));
			if (hi - lo < 0.5F) {
				hi = lo + 0.5F;
			}
			l.add(new float[] {i, z0, z1, lo, hi});
		}
		return l;
	}

	// ------------------------------------------------------------------ peinture des cubes

	interface Shader {
		/** Couleur ARGB du pixel (0 = transparent). face : U dessus, D dessous, W côté -x, N devant, E côté +x, S dos. */
		int color(double x, double y, double z, char face, int c, int r);
	}

	static void box(int u, int v, double x0, double y0, double z0, double w, double h, double d, Shader sh) {
		int W = (int) Math.round(w * S), H = (int) Math.round(h * S), D = (int) Math.round(d * S);
		int U = u * S, V = v * S;
		face(U + D, V, W, D, sh, 'U', (c, r) -> new double[] {x0 + (c + .5) / S, y0, z0 + d - (r + .5) / S});
		face(U + D + W, V, W, D, sh, 'D', (c, r) -> new double[] {x0 + (c + .5) / S, y0 + h, z0 + d - (r + .5) / S});
		face(U, V + D, D, H, sh, 'W', (c, r) -> new double[] {x0, y0 + (r + .5) / S, z0 + d - (c + .5) / S});
		face(U + D, V + D, W, H, sh, 'N', (c, r) -> new double[] {x0 + (c + .5) / S, y0 + (r + .5) / S, z0});
		face(U + D + W, V + D, D, H, sh, 'E', (c, r) -> new double[] {x0 + w, y0 + (r + .5) / S, z0 + (c + .5) / S});
		face(U + 2 * D + W, V + D, W, H, sh, 'S', (c, r) -> new double[] {x0 + w - (c + .5) / S, y0 + (r + .5) / S, z0 + d});
	}

	interface Map3 {
		double[] at(int c, int r);
	}

	static void face(int fx, int fy, int fw, int fh, Shader sh, char f, Map3 m) {
		for (int r = 0; r < fh; r++) {
			for (int c = 0; c < fw; c++) {
				double[] p = m.at(c, r);
				int col = sh.color(p[0], p[1], p[2], f, c, r);
				int X = fx + c, Y = fy + r;
				if (X >= 0 && Y >= 0 && X < SIZE && Y < SIZE) {
					px[Y * SIZE + X] = col;
				}
			}
		}
	}

	// ------------------------------------------------------------------ outils couleur

	static int opaque(int rgb) {
		return 0xFF000000 | (rgb & 0xFFFFFF);
	}

	static int mix(int a, int b, double k) {
		k = Math.max(0, Math.min(1, k));
		int r = (int) Math.round(((a >> 16) & 255) * (1 - k) + ((b >> 16) & 255) * k);
		int g = (int) Math.round(((a >> 8) & 255) * (1 - k) + ((b >> 8) & 255) * k);
		int bl = (int) Math.round((a & 255) * (1 - k) + (b & 255) * k);
		return (r << 16) | (g << 8) | bl;
	}

	static int mul(int c, double k) {
		int r = (int) Math.min(255, Math.round(((c >> 16) & 255) * k));
		int g = (int) Math.min(255, Math.round(((c >> 8) & 255) * k));
		int b = (int) Math.min(255, Math.round((c & 255) * k));
		return (r << 16) | (g << 8) | b;
	}

	static double smooth(double a, double b, double x) {
		double t = Math.max(0, Math.min(1, (x - a) / (b - a)));
		return t * t * (3 - 2 * t);
	}

	/** Bruit déterministe 0..1 sur la grille des pixels (même valeur pour un même point 3D). */
	static double hash(double x, double y, double z) {
		long a = (long) Math.floor(x * S + 1000), b = (long) Math.floor(y * S + 1000), c = (long) Math.floor(z * S + 1000);
		long h = a * 73856093L ^ b * 19349663L ^ c * 83492791L;
		h ^= h >>> 13;
		h *= 0x5bd1e995L;
		h ^= h >>> 15;
		return (h & 0xFFFF) / 65535.0;
	}

	/** Grain de la peau de requin : variations fines + petits denticules plus clairs. */
	static int grain(int c, double x, double y, double z) {
		double n = hash(x, y, z);
		double k = 0.955 + 0.075 * n;
		if (n > 0.95) {
			k = 1.09;
		}
		return mul(c, k);
	}

	// ------------------------------------------------------------------ branchies (posées sur la tête du joueur)

	/*
	 * Le visage reste celui du skin du joueur : on ne fait qu'ajouter des branchies sur les côtés de sa tête. Elles sont
	 * peintes en ombres et lumières TRANSLUCIDES (blanc / noir à faible opacité, fentes sombres presque opaques) : le relief
	 * s'adapte donc à n'importe quelle couleur de peau, de cheveux ou de capuche en dessous.
	 * Un plan de relief par côté (bord avant éclairé + lèvre arrière ombrée de chaque fente) et une fente par branchie
	 * (plan séparé : sous l'eau elle s'élargit, la branchie « respire »). Côté droit : face -x seulement, côté gauche :
	 * face +x seulement (aucune double opacité si les deux faces du plan sont dessinées).
	 */

	/** Centre (z) de chaque fente, de l'oreille vers la nuque — identique à FishmanModels.GILL_Z. */
	static final double[] GILLS = {0.0, 1.0, 2.0, 3.0};
	static final double GILL_TOP = -3.875, GILL_H = 3.25;

	static int argb(double a, int rgb) {
		int al = (int) Math.round(Math.max(0, Math.min(255, a)));
		return al == 0 ? 0 : (al << 24) | (rgb & 0xFFFFFF);
	}

	/** Plan de relief (coordonnées de la tête : z de -0.5 à 3.5, y de -3.875 à -0.625). */
	static int gillRim(double x, double y, double z, char f, boolean right) {
		if (f != (right ? 'W' : 'E')) {
			return 0;
		}
		double u = Math.abs(y - (GILL_TOP + GILL_H / 2.0)) / (GILL_H / 2.0);   // 0 au milieu, 1 aux bouts
		double fade = 1.0 - smooth(0.62, 1.0, u);
		for (double zs : GILLS) {
			double dz = z - zs;
			if (dz < -0.25 && dz > -0.75) {
				// bord avant de la fente, bombé et éclairé (plus fort tout près de la fente)
				double k = 1.0 - (-0.25 - dz) / 0.5;
				return argb(70 * k * fade, 0xFFFFFF);
			}
			if (dz > 0.25 && dz < 0.5) {
				return argb(105 * fade, 0x000000);   // lèvre arrière dans l'ombre
			}
		}
		return 0;
	}

	/** Fente (coordonnées locales : z de -0.25 à 0.25, y de -1.5 à 1.5) : fond sombre, lamelles rouges au centre. */
	static int gillSlit(double x, double y, double z, char f, boolean right) {
		if (f != (right ? 'W' : 'E')) {
			return 0;
		}
		double u = Math.abs(y) / 1.5;
		double fade = 1.0 - smooth(0.7, 1.0, u);
		boolean front = z < 0;
		int rows = (int) Math.floor((y + 8) * S);
		int col = !front && u < 0.6 && rows % 2 == 0 ? GILL_RED : GILL;
		return argb((front ? 235 : 175) * fade, col);
	}

	// ------------------------------------------------------------------ bras

	/**
	 * Couche raciale du bras : seulement l'avant-bras et la main (y > ~3.4, bord en écailles), le reste transparent
	 * (le haut du bras garde le skin du joueur). right : bras droit ; w : largeur (4 = large, 3 = fin).
	 */
	static int arm(double x, double y, double z, char f, int c, int r, boolean right, int w) {
		if (f == 'U') {
			return 0;
		}
		boolean outer = right ? f == 'W' : f == 'E';
		boolean inner = right ? f == 'E' : f == 'W';
		// bord supérieur en dents de scie (écailles), 4 px de période
		double zig = Math.abs((c % 4) - 1.5) / 1.5;
		double edge = 3.3 + 0.5 * zig;
		if (f != 'D' && y < edge) {
			return 0;
		}
		int col;
		if (outer) {
			col = mul(MID, 0.9);
		} else if (inner) {
			col = mix(SIDE, BELLY, 0.5);
		} else if (f == 'N') {
			col = mix(MID, SIDE, 0.55);
		} else if (f == 'S') {
			col = mix(TOP, MID, 0.6);
		} else {
			col = mix(SIDE, BELLY, 0.55);   // bout de la main (paume / poing)
		}
		if (f != 'D' && y < edge + 0.3) {
			col = mul(col, 0.78);           // liseré d'écailles
		}
		// reflet le long de l'arête avant-extérieure de l'avant-bras
		if (y < 7.0 && (f == 'N' && (right ? c == 0 : c == w * S - 1) || outer && (right ? c == 4 * S - 1 : c == 0))) {
			col = mul(col, 1.1);
		}
		// ombre de la nageoire sur l'arrière du bras
		if (f == 'S' && (right ? c >= w * S - 3 : c <= 2) && y > 4.0 && y < 8.6) {
			col = mul(col, 0.82);
		}
		if (f == 'D') {
			return opaque(grain(hand(col, x, y, z, f, c, r, right, w), x, y, z));
		}
		if (y >= 7.0) {
			return opaque(grain(hand(col, x, y, z, f, c, r, right, w), x, y, z));
		}
		return opaque(grain(col, x, y, z));
	}

	/** Motif des doigts sur une face de largeur n px : 'f' doigt, 'w' palmure. */
	static char finger(int c, int n) {
		String p = n >= 16 ? "fffwwfffwwffwwff" : n >= 12 ? "ffwffwffwfff" : "ffwwffffwwff";
		return p.charAt(Math.max(0, Math.min(p.length() - 1, c)));
	}

	static int hand(int col, double x, double y, double z, char f, int c, int r, boolean right, int w) {
		boolean outer = right ? f == 'W' : f == 'E';
		boolean inner = right ? f == 'E' : f == 'W';
		if (f == 'D') {
			// bout du poing : paume claire, pointes des griffes sur le bord avant
			int n = w * S;
			char k = finger(c, n);
			int fromFront = 4 * S - 1 - r;   // ligne 0 = arrière
			if (k == 'f' && fromFront <= 1) {
				return fromFront == 0 ? CLAW : CLAW_HI;
			}
			if (k == 'w' && fromFront <= 3) {
				return WEB_DK;
			}
			return mix(col, BELLY_SH, 0.3);
		}
		if (y < 7.25) {
			return outer || f == 'N' || f == 'S' ? mul(col, 0.84) : col;   // jointures
		}
		if (f == 'N' || f == 'S') {
			int n = w * S;
			char k = finger(f == 'N' ? c : n - 1 - c, n);
			if (k == 'w') {
				if (y < 9.4) {
					// membrane : turquoise translucide, nervure plus sombre au milieu
					double depth = smooth(7.25, 9.4, y);
					return mix(WEB, WEB_DK, 0.25 + 0.5 * depth);
				}
				return mul(col, 0.5);   // creux entre deux doigts
			}
			int fc = f == 'S' ? mix(col, BELLY, 0.25) : mul(col, 0.94);
			if (y >= 9.5) {
				return y >= 9.75 ? CLAW : CLAW_HI;
			}
			return fc;
		}
		if (inner) {
			// pouce et large palmure entre le pouce et l'index
			double fz = (z + 2.0) / 4.0;          // 0 = avant
			if (fz < 0.3) {
				return y >= 9.5 ? CLAW : mul(col, 0.95);   // pouce
			}
			if (y < 7.25 + 2.4 * (1.0 - fz)) {
				return mix(WEB, WEB_DK, 0.3 + 0.4 * fz);
			}
			return mul(col, 0.97);
		}
		// tranche externe : petite frange palmée
		if (outer && y > 8.4 && y < 9.6) {
			return mix(col, WEB, 0.35);
		}
		return y >= 9.75 ? mul(col, 0.8) : col;
	}

	// ------------------------------------------------------------------ nageoires

	static int finColor(double y, double z, double lead, double trail, double t, char f, boolean leadIsTop) {
		int col = mix(FIN_ROOT, FIN_TIP, smooth(0.15, 1.0, t));
		double dl = leadIsTop ? y - lead : lead - y;      // distance au bord d'attaque
		double dt = leadIsTop ? trail - y : y - trail;    // distance au bord de fuite
		if (dl < 0.5) {
			col = mix(col, FIN_LEAD, 0.55 * (1.0 - dl / 0.5));
		}
		if (dt < 0.6) {
			col = mix(col, FIN_TRAIL, 0.6 * (1.0 - dt / 0.6));
		}
		// fines stries (rayons de la nageoire)
		if (((int) Math.floor((y + z * 0.6) * S)) % 3 == 0) {
			col = mul(col, 0.95);
		}
		if (f == (leadIsTop ? 'U' : 'D')) {
			col = mix(col, FIN_LEAD, 0.5);
		}
		if (f == (leadIsTop ? 'D' : 'U')) {
			col = FIN_TRAIL;
		}
		return col;
	}

	static int dorsalFin(double x, double y, double z, char f, int c, int r) {
		double t = Math.max(0, (z - 2.0) / 5.0);
		double lead = 1.0 + 5.4 * Math.pow(Math.min(1, t), 1.5);
		double trail = 7.0 - 0.1 * t - 4.0 * t * (1.0 - t) * Math.sin(Math.PI * Math.min(1, t));
		int col = finColor(y, z, lead, trail, t, f, true);
		if (f == 'S') {
			col = mul(FIN_TIP, 0.9);
		}
		return opaque(grain(col, x, y, z));
	}

	static int armFinShader(double x, double y, double z, char f, int c, int r) {
		double t = Math.max(0, (z - 2.0) / 2.25);
		double hi = 8.5 - 4.4 * Math.pow(Math.min(1, t), 1.25);
		double lo = 4.25 - 0.9 * t + 1.6 * t * (1.0 - t) * Math.sin(Math.PI * Math.min(1, t));
		int col = finColor(y, z, hi, lo, t, f, false);
		if (f == 'S') {
			col = mul(FIN_TIP, 0.9);
		}
		return opaque(grain(col, x, y, z));
	}

	// ------------------------------------------------------------------ aperçus à plat (contrôle du dessin)

	static void blit(BufferedImage dst, BufferedImage src, int sx, int sy, int w, int h, int dx, int dy, int k, boolean flip) {
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int c = src.getRGB(sx + (flip ? w - 1 - x : x), sy + y);
				if ((c >>> 24) < 128) {
					continue;
				}
				for (int j = 0; j < k; j++) {
					for (int i = 0; i < k; i++) {
						dst.setRGB(dx + x * k + i, dy + y * k + j, c);
					}
				}
			}
		}
	}

	static void previews(BufferedImage t) throws Exception {
		int k = 6;
		BufferedImage out = new BufferedImage(70 * k, 40 * k, BufferedImage.TYPE_INT_ARGB);
		java.awt.Graphics2D g = out.createGraphics();
		// branchies sur un côté de tête couleur peau (claire puis foncée) pour juger le relief translucide
		int[] skins = {0xE0B08A, 0x6B4A35};
		for (int s = 0; s < skins.length; s++) {
			g.setColor(new java.awt.Color(skins[s]));
			g.fillRect((2 + s * 34) * k, 2 * k, 32 * k, 32 * k);
			// côté droit de la tête : colonne 0 = arrière (z = 4) ; plan de relief z -0.5..3.5, y -3.875..-0.625
			int x0 = (int) Math.round((4 - 3.5) * S), y0 = (int) Math.round((GILL_TOP + 8) * S);
			over(out, t, 32 * S, 4 * S, 16, 13, (2 + s * 34 + x0) * k, (2 + y0) * k, k);
			for (double zs : GILLS) {
				int sx = (int) Math.round((4 - zs - 0.25) * S), sy = (int) Math.round((-2.25 - 1.5 + 8) * S);
				over(out, t, 48 * S, (int) Math.round(0.5 * S), 2, 12, (2 + s * 34 + sx) * k, (2 + sy) * k, k);
			}
		}
		g.dispose();
		ImageIO.write(out, "png", new File(PREVIEW + "shark_preview.png"));
	}

	/** Copie avec mélange alpha (aperçu du rendu translucide). */
	static void over(BufferedImage dst, BufferedImage src, int sx, int sy, int w, int h, int dx, int dy, int k) {
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int c = src.getRGB(sx + x, sy + y);
				double a = (c >>> 24) / 255.0;
				if (a <= 0) {
					continue;
				}
				for (int j = 0; j < k; j++) {
					for (int i = 0; i < k; i++) {
						int d = dst.getRGB(dx + x * k + i, dy + y * k + j);
						dst.setRGB(dx + x * k + i, dy + y * k + j, 0xFF000000 | mix(d, c, a));
					}
				}
			}
		}
	}
}
