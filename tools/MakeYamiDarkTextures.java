import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * Textures du Black Hole et de la Tornade des Ténèbres (Yami Yami no Mi), dessinées par client/yami/YamiDarkClient :
 *   - textures/fx/yami/ink.png     grain de la mer de ténèbres (64 x 64, raccordable, gris : la couleur vient des sommets) ;
 *   - textures/fx/yami/twister.png paroi de la tornade (64 x 64, raccordable) : stries noires et violettes, trouées.
 *   - textures/fx/yami/sun.png (atlas surface + fumée), corona.png, shock.png : Soleil Noir (surface, volutes, couronne, onde) ;
 * Lancer depuis la racine du projet :  java tools/MakeYamiDarkTextures.java
 */
public class MakeYamiDarkTextures {
	static final String OUT = "src/client/resources/assets/minepiece/textures/fx/yami/";
	static final double TAU = Math.PI * 2.0;

	public static void main(String[] args) throws Exception {
		new File(OUT).mkdirs();
		sunAtlas();
		corona();
		shock();
		ink();
		twister();
		System.out.println("ok");
	}

	static int argb(double a, double r, double g, double b) {
		return (clamp(a) << 24) | (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
	}

	static int clamp(double v) {
		return (int) Math.max(0, Math.min(255, Math.round(v)));
	}

	/** Bruit raccordable (somme de sinus à périodes entières). */
	static double noise(double u, double v, int seed) {
		double n = 0;
		int[][] f = {{1, 2}, {3, 1}, {2, 3}, {5, 2}, {4, 5}, {7, 3}};
		for (int i = 0; i < f.length; i++) {
			double ph = seed * 1.7 + i * 2.3;
			n += Math.sin(TAU * (f[i][0] * u + f[i][1] * v) + ph) / (i + 1.5);
		}
		return n;
	}

	static void ink() throws Exception {
		int s = 64;
		BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < s; y++) {
			for (int x = 0; x < s; x++) {
				double u = x / (double) s, v = y / (double) s;
				// remous : la position est tordue par un premier bruit, puis on trace des crêtes fines
				double wu = u + 0.08 * noise(u, v, 3), wv = v + 0.08 * noise(v, u, 5);
				double ridge = Math.abs(Math.sin(TAU * (2 * wu + 3 * wv) + 2.0 * noise(wu, wv, 7)));
				double crest = Math.pow(1.0 - ridge, 10);
				double base = 0.5 + 0.5 * noise(wu, wv, 11) / 2.2;
				double v0 = 175 + 45 * base + 25 * crest;   // gris : la couleur des sommets (YamiDarkClient.seaColor) fait le noir et les reflets
				double r = v0, g = v0, b = v0;
				img.setRGB(x, y, argb(255, r, g, b));
			}
		}
		ImageIO.write(img, "png", new File(OUT + "ink.png"));
	}

	/**
	 * Surface du Soleil Noir (128 x 64, raccordable sur u, projection sphérique) : noir d'une profondeur absolue, courants de
	 * ténèbres violet très sombre qui tourbillonnent, fines fissures d'énergie violette.
	 */
	/** Atlas du Soleil Noir (128 x 128) : moitié haute = surface, moitié basse = fumée (répétée 2 fois en largeur). */
	static void sunAtlas() throws Exception {
		BufferedImage surf = sunSurface(), smoke = sunSmoke();
		BufferedImage img = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 64; y++) {
			for (int x = 0; x < 128; x++) {
				img.setRGB(x, y, surf.getRGB(x, y));
				img.setRGB(x, y + 64, smoke.getRGB(x % 64, y));
			}
		}
		ImageIO.write(img, "png", new File(OUT + "sun.png"));
	}

	static BufferedImage sunSurface() {
		int w = 128, h = 64;
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				double u = x / (double) w, v = y / (double) h;
				double wu = u + 0.06 * noise(u, v, 21), wv = v + 0.08 * noise(v * 2, u, 23);
				double cur = 0.5 + 0.5 * Math.sin(TAU * (3 * wu + 2 * wv) + 2.4 * noise(wu, wv, 29));
				double swirl = Math.pow(cur, 3);
				double crackLine = Math.abs(Math.sin(TAU * (4 * wu - 2 * wv) + 0.9 * noise(wu, wv, 31)));
				double crack = Math.pow(Math.max(0, 1.0 - crackLine * 3.5), 2) * Math.max(0, Math.sin(TAU * (2 * u + v) + noise(u, v, 37) * 0.8));
				crack = Math.max(0, crack);
				double r = 4 + 34 * swirl + 170 * crack, g = 1 + 10 * swirl + 70 * crack, b = 8 + 60 * swirl + 235 * crack;
				img.setRGB(x, y, argb(255, r, g, b));
			}
		}
		return img;
	}

	/** Volutes de fumée de ténèbres (64 x 64, raccordable, transparente) : couches extérieures et rubans du Soleil Noir. */
	static BufferedImage sunSmoke() {
		int s = 64;
		BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < s; y++) {
			for (int x = 0; x < s; x++) {
				double u = x / (double) s, v = y / (double) s;
				double n = 0.5 + 0.5 * noise(u + 0.1 * noise(v, u, 41), v, 43) / 2.2;
				double wisp = 0.5 + 0.5 * Math.sin(TAU * (2 * u + 3 * v) + 3 * noise(u, v, 47));
				double a = Math.max(0, Math.min(1, (n * 0.6 + wisp * 0.6 - 0.45) * 2.2));
				img.setRGB(x, y, argb(255 * a, 10 + 30 * wisp, 4 + 8 * wisp, 18 + 50 * wisp));
			}
		}
		return img;
	}

	/**
	 * Couronne d'éclipse (128 x 32) : u = tour, v = de la sphère (0) vers l'extérieur (1). Liseré violet lumineux contre la
	 * sphère, puis rayons de ténèbres noirs et violets qui s'effilochent.
	 */
	static void corona() throws Exception {
		int w = 128, h = 32;
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				double u = x / (double) w, v = y / (double) (h - 1);
				double rays = 0.5 + 0.5 * Math.sin(TAU * 9 * u + 2.5 * noise(u, v * 0.3, 53));
				double fine = 0.5 + 0.5 * Math.sin(TAU * 23 * u + noise(u * 3, v, 59) * 2);
				double rim = Math.exp(-v * v / 0.006);
				double body = Math.pow(1.0 - v, 1.6) * (0.35 + 0.65 * rays) * (0.7 + 0.3 * fine);
				double a = Math.min(1.0, rim * 0.95 + body * 0.9);
				double glow = rim + 0.35 * body * rays;
				img.setRGB(x, y, argb(255 * a, 20 + 160 * glow, 6 + 60 * glow, 34 + 220 * glow));
			}
		}
		ImageIO.write(img, "png", new File(OUT + "corona.png"));
	}

	/** Bande d'onde de choc (64 x 16) : v = travers de l'anneau, pic lumineux au milieu, fondu sur les bords. */
	static void shock() throws Exception {
		int w = 64, h = 16;
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				double u = x / (double) w, v = y / (double) (h - 1);
				double band = Math.exp(-Math.pow((v - 0.5) / 0.22, 2));
				double vari = 0.75 + 0.25 * Math.sin(TAU * 6 * u + noise(u, v, 61) * 2);
				img.setRGB(x, y, argb(255 * band * vari, 120 + 120 * band, 60 + 80 * band, 220 + 35 * band));
			}
		}
		ImageIO.write(img, "png", new File(OUT + "shock.png"));
	}

	static void twister() throws Exception {
		int s = 64;
		BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < s; y++) {
			for (int x = 0; x < s; x++) {
				double u = x / (double) s, v = y / (double) s;
				// stries obliques (le vent qui tourne), quelques trouées pour voir les couches derrière
				double streak = Math.sin(TAU * (4 * u + 1 * v) + 1.2 * noise(u, v, 9));
				double fine = Math.sin(TAU * (11 * u + 3 * v) + noise(v, u, 4));
				double dense = 0.5 + 0.5 * streak;
				double hole = Math.max(0, -streak - 0.55) * 2.2;
				double a = 235 * (0.45 + 0.55 * dense) * (1.0 - Math.min(1.0, hole));
				double hl = Math.pow(Math.max(0, fine), 6) * dense;
				img.setRGB(x, y, argb(a, 6 + 34 * hl, 3 + 12 * hl, 10 + 62 * hl));
			}
		}
		ImageIO.write(img, "png", new File(OUT + "twister.png"));
	}
}
