import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.imageio.ImageIO;

/**
 * Icônes d'inventaire dessinées (32 x 32) pour les armes dont le modèle 3D, très long et fin, rend mal en petit :
 * textures/item/<arme>_icon.png + models/item/<arme>_icon.json. MakeBusoSwords les utilise pour l'inventaire
 * (items/<arme>.json : contexte « gui ») ; en main, l'arme garde son modèle 3D.
 *
 *   java tools/MakeSwordIcons.java cloud_sword        (depuis la racine du projet)
 *
 * Cloud Sword (Eisen Whip d'Ohm) : en diagonale, gros pommeau en boule bordeaux ombré (reflet en haut à gauche), bande
 * de pastilles blanches à point orange autour de la boule, filets crème ; poignée bordeaux qui s'évase ; petite garde
 * dorée ; longue lame bleu lavande à reflet blanc et tranchant bleu, pointe effilée ; contour sombre.
 */
public class MakeSwordIcons {
	static final String ASSETS = "src/client/resources/assets/minepiece/";
	static final int N = 32;

	public static void main(String[] args) throws Exception {
		String nom = args.length > 0 ? args[0] : "cloud_sword";
		if (!nom.equals("cloud_sword")) throw new IllegalArgumentException("pas d'icône pour " + nom);
		write(nom, cloudSword());
	}

	static int mix(int a, int b, double t) {
		t = Math.max(0, Math.min(1, t));
		int r = (int) Math.round(((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
		int g = (int) Math.round(((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
		int bl = (int) Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
		return 0xFF000000 | r << 16 | g << 8 | bl;
	}

	/** Image 32 x 32 : l'arme part du pommeau (en bas à gauche) vers la pointe (en haut à droite). */
	static int[] cloudSword() {
		int[] px = new int[N * N];
		double ax = 7.0, ay = 25.0;                       // centre de la boule
		double dx = 1 / Math.sqrt(2), dy = -1 / Math.sqrt(2);   // axe vers la pointe
		double nx = 1 / Math.sqrt(2), ny = 1 / Math.sqrt(2);    // travers (vers le bas à droite)
		final double R = 5.6;
		for (int y = 0; y < N; y++)
			for (int x = 0; x < N; x++) {
				double px0 = x + 0.5 - ax, py0 = y + 0.5 - ay;
				double s = px0 * dx + py0 * dy, t = px0 * nx + py0 * ny;
				int c = 0;
				double d = Math.hypot(px0, py0);
				if (d <= R) {
					// boule : ombrée (lumière en haut à gauche), bande de pastilles autour de l'équateur (perpendiculaire à l'axe)
					double light = (-px0 - py0) / (R * Math.sqrt(2));
					c = mix(0xFF3A0A1C, 0xFF8A2448, 0.45 + 0.55 * light);
					if (Math.abs(s) < 1.35) {
						c = mix(0xFF4A0E24, c, 0.5);
						for (double tt : new double[] {-3.5, 0.0, 3.5}) {
							double dd = Math.hypot(s * 1.1, t - tt);
							if (dd < 1.5) c = dd < 0.8 ? 0xFFF07428 : 0xFFF4EEE2;
						}
					}
					if (Math.abs(Math.abs(s) - 2.9) < 0.42 && d < R - 0.6) c = 0xFFE6D8C0;   // filets crème
					if (Math.hypot(px0 + 2.2, py0 + 2.2) < 1.3) c = mix(c, 0xFFD87A9C, 0.6);   // reflet
				} else if (s > 0 && s <= 11.6 && Math.abs(t) <= 0.95 + 1.3 * Math.max(0, (8.2 - s) / 2.6)) {
					// poignée bordeaux, évasée vers la boule
					c = mix(0xFF3E0A1E, 0xFF8C2A4E, 0.5 - 0.45 * t);
				} else if (s > 11.6 && s <= 13.2 && Math.abs(t) <= 2.7) {
					c = mix(0xFFB89A3A, 0xFFF6E8A0, 0.55 - 0.3 * t);              // garde dorée
				} else if (s > 13.2 && s <= 31.0) {
					double half = s > 27.5 ? 1.25 * (31.0 - s) / 3.5 : 1.25;     // pointe effilée
					if (Math.abs(t) <= half + 0.05) {
						c = mix(0xFFB6C0EE, 0xFFE2E7FB, 1 - Math.abs(t + 0.35) / 1.1);
						if (Math.abs(t + 0.35) < 0.3) c = 0xFFF8FAFF;                  // reflet
						if (t > half - 0.55) c = 0xFF4E5CCC;                           // tranchant bleu
					}
				}
				px[y * N + x] = c;
			}
		// contour sombre (lisibilité, comme les icônes du jeu)
		int[] out = px.clone();
		for (int y = 0; y < N; y++)
			for (int x = 0; x < N; x++) {
				if (px[y * N + x] != 0) continue;
				boolean near = false;
				for (int[] o : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
					int xx = x + o[0], yy = y + o[1];
					if (xx >= 0 && yy >= 0 && xx < N && yy < N && px[yy * N + xx] != 0) near = true;
				}
				if (near) out[y * N + x] = 0xFF1C0C1E;
			}
		return out;
	}

	static void write(String nom, int[] px) throws Exception {
		BufferedImage img = new BufferedImage(N, N, BufferedImage.TYPE_INT_ARGB);
		img.setRGB(0, 0, N, N, px, 0, N);
		ImageIO.write(img, "png", new File(ASSETS + "textures/item/" + nom + "_icon.png"));
		Files.writeString(Path.of(ASSETS + "models/item/" + nom + "_icon.json"),
				"{\n \"parent\": \"minecraft:item/generated\",\n \"textures\": {\n  \"layer0\": \"minepiece:item/" + nom + "_icon\"\n }\n}\n",
				StandardCharsets.UTF_8);
		System.out.println("icône " + nom + " -> " + ASSETS + "textures/item/" + nom + "_icon.png");
	}
}
