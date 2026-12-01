import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Modèles 3D du Bomu Bomu no Mi, d'après le dessin du fruit fourni par l'utilisateur (aucune image copiée : tout est
 * recalculé ici) : boule ronde violette couverte de spirales roses, mèche torsadée jaune et noire qui monte en S, étincelle.
 *  (le fruit lui-même reste le dessin plat de l'utilisateur partout : plus de modèle 3D du fruit) ;
 *  - models/item/fx/bomu_bomb.json        : la petite bombe du Nose Fancy Cannon (mèche courte) ;
 *  - models/item/fx/bomu_bomb_haki.json   : la même au Haki de l'Armement (noire, spirales rouges).
 * Textures 128x128 : textures/item/fx/bomu_bomb3d.png, textures/item/fx/bomu_bomb3d_haki.png.
 * La boule : 4 pavés croisés (boule « pixel art » arrondie) ; chaque face prend un morceau différent de la texture de
 * spirales (2 pixels de texture par pixel de modèle).
 *
 *   java tools/MakeBomuModels.java src/client/resources/assets/minepiece
 */
public class MakeBomuModels {
	static final int T = 128;

	public static void main(String[] a) throws Exception {
		File root = new File(a[0]);
		File tex = new File(root, "textures/item");
		ImageIO.write(texture(false), "png", new File(tex, "fx/bomu_bomb3d.png"));
		ImageIO.write(texture(true), "png", new File(tex, "fx/bomu_bomb3d_haki.png"));
		write(new File(root, "models/item/fx/bomu_bomb.json"), model("minepiece:item/fx/bomu_bomb3d", 0.42, false));
		write(new File(root, "models/item/fx/bomu_bomb_haki.json"), model("minepiece:item/fx/bomu_bomb3d_haki", 0.42, false));
		System.out.println("modèles 3D du Bomu écrits dans " + root);
	}

	static void write(File f, String s) throws Exception {
		Files.writeString(f.toPath(), s, StandardCharsets.UTF_8);
	}

	// ================================================================== texture

	/** Zones (en pixels) : spirales 0..64 x 0..64 ; mèche torsadée 64..96 x 0..32 ; étincelle 96..128 x 0..32. */
	static BufferedImage texture(boolean haki) {
		BufferedImage img = new BufferedImage(T, T, BufferedImage.TYPE_INT_ARGB);
		int base0 = haki ? 0x0E0A12 : 0x2A0F5C, base1 = haki ? 0x2A1A30 : 0x5A2CA8;
		int line = haki ? 0xE0203A : 0xF0659E, lineDark = haki ? 0x6A0A1A : 0x9A2A78;
		// centres des spirales (motif qui se répète tous les 64 pixels)
		double[][] c = {{12, 14, 1}, {44, 8, -1}, {30, 36, 1}, {58, 40, -1}, {8, 50, -1}, {40, 58, 1}, {22, 2, -1}};
		for (int y = 0; y < 64; y++) {
			for (int x = 0; x < 64; x++) {
				// fond violet : léger grain et dégradé doux
				double n = noise(x, y);
				int col = mix(base0, base1, 0.45 + 0.35 * n);
				double best = 1e9;
				double phaseLine = 9;
				for (double[] s : c) {
					for (int ox = -64; ox <= 64; ox += 64) {
						for (int oy = -64; oy <= 64; oy += 64) {
							double dx = x + 0.5 - (s[0] + ox), dy = y + 0.5 - (s[1] + oy);
							double r = Math.sqrt(dx * dx + dy * dy);
							if (r < best) {
								best = r;
								double th = Math.atan2(dy, dx) * s[2];
								double ph = r / 5.2 - th / (2 * Math.PI);
								double f = ph - Math.floor(ph);
								phaseLine = r > 13.5 ? 9 : Math.abs(f - 0.5) * 5.2;   // distance (pixels) à la ligne de la spirale
							}
						}
					}
				}
				if (phaseLine < 0.95) {
					col = line;
				} else if (phaseLine < 1.6) {
					col = mix(lineDark, col, (phaseLine - 0.95) / 0.65);
				}
				img.setRGB(x, y, 0xFF000000 | col);
			}
		}
		// mèche : corde torsadée, rayures en diagonale jaune / brun très foncé, petit relief
		int rope = haki ? 0x8A1020 : 0xF4B21C, ropeLight = haki ? 0xD03040 : 0xFFE070, ropeDark = haki ? 0x140808 : 0x3A2414;
		for (int y = 0; y < 32; y++) {
			for (int x = 0; x < 32; x++) {
				double s = ((x + y) % 10) / 10.0;
				int col = s < 0.55 ? mix(rope, ropeLight, s < 0.2 ? 0.6 : 0.0) : ropeDark;
				img.setRGB(64 + x, y, 0xFF000000 | col);
			}
		}
		// étincelle : étoile à branches, cœur blanc, jaune, orange vif ; fond transparent
		int s0 = haki ? 0xFFD0D0 : 0xFFFBE0, s1 = haki ? 0xFF3040 : 0xFFD22A, s2 = haki ? 0x9A0A20 : 0xFF7A10;
		for (int y = 0; y < 32; y++) {
			for (int x = 0; x < 32; x++) {
				double dx = x + 0.5 - 16, dy = y + 0.5 - 16;
				double r = Math.sqrt(dx * dx + dy * dy);
				double th = Math.atan2(dy, dx);
				double spikes = 0.55 + 0.45 * Math.pow(Math.abs(Math.cos(th * 6)), 5) + 0.15 * Math.abs(Math.sin(th * 13));
				double rr = r / (15.5 * spikes);
				if (rr >= 1.0) {
					continue;
				}
				int col = rr < 0.3 ? s0 : rr < 0.62 ? mix(s0, s1, (rr - 0.3) / 0.32) : mix(s1, s2, (rr - 0.62) / 0.38);
				int al = rr < 0.8 ? 255 : (int) (255 * (1.0 - rr) / 0.2);
				img.setRGB(96 + x, y, al << 24 | col);
			}
		}
		return img;
	}

	static double noise(int x, int y) {
		double v = Math.sin(x * 0.39 + y * 0.17) * 0.5 + Math.sin(x * 0.11 - y * 0.29 + 1.3) * 0.35 + Math.sin((x + y) * 0.73) * 0.15;
		return 0.5 + 0.5 * v;
	}

	static int mix(int a, int b, double k) {
		k = Math.max(0, Math.min(1, k));
		int r = (int) Math.round(((a >> 16) & 255) * (1 - k) + ((b >> 16) & 255) * k);
		int g = (int) Math.round(((a >> 8) & 255) * (1 - k) + ((b >> 8) & 255) * k);
		int bl = (int) Math.round((a & 255) * (1 - k) + (b & 255) * k);
		return r << 16 | g << 8 | bl;
	}

	// ================================================================== modèle


	/**
	 * @param fuseLen 1 = longue mèche en S du fruit, moins = mèche courte de la bombe
	 * @param fruit   vrai : réglages d'affichage du fruit (main, sol, cadre, tête)
	 */
	static String model(String texture, double fuseLen, boolean fruit) {
		List<String> el = new ArrayList<>();
		// boule ronde (centre 8, 7, 8 ; 12 pixels de diamètre) : 12 tranches d'un pixel, chacune à section octogonale
		// (3 pavés : deux bandes croisées et un carré), largeur selon la hauteur dans la sphère
		double R = 6.15;
		for (int j = 0; j < 12; j++) {
			double y0 = 1 + j, y1 = y0 + 1, dy = (y0 + 0.5) - 7;
			double w = Math.round(Math.sqrt(R * R - dy * dy) * 2) / 2.0;
			double a = Math.min(w - 0.5, Math.round(w * 0.8 * 2) / 2.0);
			double b = Math.max(0.5, Math.round(w * 0.5 * 2) / 2.0);
			el.add(box(8 - w, y0, 8 - b, 8 + w, y1, 8 + b));
			el.add(box(8 - b, y0, 8 - w, 8 + b, y1, 8 + w));
			el.add(box(8 - a, y0, 8 - a, 8 + a, y1, 8 + a));
		}
		// collerette autour du départ de la mèche
		el.add(box(6.5, 12.6, 6.5, 9.5, 13.6, 9.5));
		// mèche torsadée : petits cubes le long d'une courbe en S
		double[] end = null;
		int n = (int) Math.round(13 * fuseLen);
		for (int i = 0; i <= n; i++) {
			double t = i / 13.0;
			double x = 8 - 3.2 * Math.sin(t * Math.PI) + 5.0 * t * t * t;
			double y = 12.8 + 8.4 * t - 1.6 * t * t * t;
			double z = 8 + 0.6 * Math.sin(t * Math.PI * 2);
			double h = 1.1;
			el.add(rope(x - h, y - h, z - h, x + h, y + h, z + h, i));
			end = new double[] {x, y, z};
		}
		// étincelle : deux plans croisés au bout de la mèche
		double sz = fruit ? 3.6 : 3.0;
		el.add(spark(end[0], end[1] + 1.2, end[2], sz, 45));
		el.add(spark(end[0], end[1] + 1.2, end[2], sz, -45));

		StringBuilder sb = new StringBuilder();
		sb.append("{\n\t\"textures\": {\"0\": \"").append(texture).append("\", \"particle\": \"").append(texture).append("\"},\n");
		sb.append("\t\"elements\": [\n");
		for (int i = 0; i < el.size(); i++) {
			sb.append("\t\t").append(el.get(i)).append(i + 1 < el.size() ? ",\n" : "\n");
		}
		sb.append("\t]");
		if (fruit) {
			sb.append(",\n\t\"display\": {\n");
			sb.append("\t\t\"thirdperson_righthand\": {\"rotation\": [0, 0, 0], \"translation\": [0, 2.5, 1.5], \"scale\": [0.42, 0.42, 0.42]},\n");
			sb.append("\t\t\"thirdperson_lefthand\": {\"rotation\": [0, 0, 0], \"translation\": [0, 2.5, 1.5], \"scale\": [0.42, 0.42, 0.42]},\n");
			sb.append("\t\t\"firstperson_righthand\": {\"rotation\": [0, -25, 0], \"translation\": [1.5, 2.6, -1.5], \"scale\": [0.3, 0.3, 0.3]},\n");
			sb.append("\t\t\"firstperson_lefthand\": {\"rotation\": [0, 25, 0], \"translation\": [1.5, 2.6, -1.5], \"scale\": [0.3, 0.3, 0.3]},\n");
			sb.append("\t\t\"ground\": {\"translation\": [0, 2, 0], \"scale\": [0.45, 0.45, 0.45]},\n");
			sb.append("\t\t\"fixed\": {\"translation\": [0, -1.5, 0], \"scale\": [0.62, 0.62, 0.62]},\n");
			sb.append("\t\t\"head\": {\"translation\": [0, 13, 0], \"scale\": [0.8, 0.8, 0.8]},\n");
			sb.append("\t\t\"gui\": {\"rotation\": [20, -30, 0], \"translation\": [0, -1.5, 0], \"scale\": [0.6, 0.6, 0.6]}\n");
			sb.append("\t}");
		}
		sb.append("\n}\n");
		return sb.toString();
	}

	static String f(double v) {
		return String.format(Locale.ROOT, "%.3f", v).replaceAll("\\.?0+$", "");
	}

	/**
	 * Pavé de la boule : chaque face prend dans les spirales le morceau qui correspond à sa place (projection sur le plan de
	 * la face, 0,5 unité de texture par pixel de modèle) : les spirales se suivent d'une tranche à l'autre.
	 */
	static String box(double x0, double y0, double z0, double x1, double y1, double z1) {
		StringBuilder sb = new StringBuilder();
		sb.append("{\"from\": [").append(f(x0)).append(", ").append(f(y0)).append(", ").append(f(z0)).append("], \"to\": [")
				.append(f(x1)).append(", ").append(f(y1)).append(", ").append(f(z1)).append("], \"faces\": {");
		double vy0 = (16 - y1) * 0.5, vy1 = (16 - y0) * 0.5;
		double[][] uv = {
				{x0 * 0.5, vy0, x1 * 0.5, vy1}, // north
				{(16 - x1) * 0.5, vy0, (16 - x0) * 0.5, vy1}, // south
				{(16 - z1) * 0.5, vy0, (16 - z0) * 0.5, vy1}, // east
				{z0 * 0.5, vy0, z1 * 0.5, vy1}, // west
				{x0 * 0.5, z0 * 0.5, x1 * 0.5, z1 * 0.5}, // up
				{x0 * 0.5, (16 - z1) * 0.5, x1 * 0.5, (16 - z0) * 0.5}}; // down
		String[] names = {"north", "south", "east", "west", "up", "down"};
		for (int i = 0; i < names.length; i++) {
			sb.append("\"").append(names[i]).append("\": {\"uv\": [").append(f(uv[i][0])).append(", ").append(f(uv[i][1])).append(", ")
					.append(f(uv[i][2])).append(", ").append(f(uv[i][3])).append("], \"texture\": \"#0\"}").append(i + 1 < names.length ? ", " : "");
		}
		return sb.append("}}").toString();
	}

	/** Morceau de mèche : rayures en diagonale, décalées d'un cube à l'autre (la corde a l'air torsadée). */
	static String rope(double x0, double y0, double z0, double x1, double y1, double z1, int i) {
		double u = 8 + (i % 3) * 0.6, v = (i % 2) * 0.8;
		String uv = "\"uv\": [" + f(u) + ", " + f(v) + ", " + f(u + 2.2) + ", " + f(v + 2.2) + "], \"texture\": \"#0\"";
		StringBuilder sb = new StringBuilder();
		sb.append("{\"from\": [").append(f(x0)).append(", ").append(f(y0)).append(", ").append(f(z0)).append("], \"to\": [")
				.append(f(x1)).append(", ").append(f(y1)).append(", ").append(f(z1)).append("], \"faces\": {");
		String[] names = {"north", "south", "east", "west", "up", "down"};
		for (int k = 0; k < names.length; k++) {
			sb.append("\"").append(names[k]).append("\": {").append(uv).append("}").append(k + 1 < names.length ? ", " : "");
		}
		return sb.append("}}").toString();
	}

	/** Étincelle : plan vertical (épaisseur nulle) tourné de angle degrés autour de l'axe vertical, sans ombrage. */
	static String spark(double x, double y, double z, double s, double angle) {
		String uv = "\"uv\": [12, 0, 16, 4], \"texture\": \"#0\"";
		return "{\"from\": [" + f(x - s) + ", " + f(y - s) + ", " + f(z) + "], \"to\": [" + f(x + s) + ", " + f(y + s) + ", " + f(z) + "], "
				+ "\"shade\": false, \"rotation\": {\"angle\": " + f(angle) + ", \"axis\": \"y\", \"origin\": [" + f(x) + ", " + f(y) + ", " + f(z) + "]}, "
				+ "\"faces\": {\"north\": {" + uv + "}, \"south\": {" + uv + "}}}";
	}
}
