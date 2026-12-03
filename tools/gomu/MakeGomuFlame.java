import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * Texture des flammes du Red Hawk (Gomu Gomu no Mi, Gear Second) : 64 x 64, blanche (teintée en jeu : cœur jaune-blanc,
 * flammes orange puis rouges), dessinée pointe vers le haut. Une langue de flamme principale (base ronde, pointe qui ondule)
 * et deux petites langues sur les côtés ; bords doux, cœur plus dense en bas.
 *   java tools/gomu/MakeGomuFlame.java
 */
public class MakeGomuFlame {
	public static void main(String[] args) throws Exception {
		int n = 64;
		BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		for (int px = 0; px < n; px++) {
			for (int py = 0; py < n; py++) {
				double x = (px + 0.5) / n * 2.0 - 1.0;   // -1 .. 1
				double y = 1.0 - (py + 0.5) / n;          // 0 en bas .. 1 en haut
				double a = tongue(x, y, 0.0, 0.06, 0.34, 0.52, 0.97, 0.16);
				a = Math.max(a, 0.8 * tongue(x, y, -0.36, 0.12, 0.3, 0.2, 0.62, -0.12));
				a = Math.max(a, 0.75 * tongue(x, y, 0.38, 0.14, 0.32, 0.18, 0.55, 0.1));
				// cœur plus dense en bas, au centre
				double core = Math.exp(-(x * x) / 0.08 - Math.pow((y - 0.3) / 0.22, 2));
				a *= 0.72 + 0.28 * core;
				int al = (int) Math.round(255 * Math.max(0, Math.min(1, a)));
				img.setRGB(px, py, al << 24 | 0xFFFFFF);
			}
		}
		File out = new File("src/client/resources/assets/minepiece/textures/fx/gomu/flame.png");
		ImageIO.write(img, "png", out);
		System.out.println("ecrit : " + out);
	}

	/**
	 * Une langue de flamme : base ronde (centre cx, bas y0, centre du rond yc, rayon r), pointe en ytop, qui ondule de bend
	 * vers le côté. Renvoie l'opacité (0..1), bords doux.
	 */
	static double tongue(double x, double y, double cx, double y0, double yc, double r, double ytop, double bend) {
		if (y < y0 || y > ytop) {
			return 0;
		}
		double half;
		double off = 0;
		if (y < yc) {
			double k = (yc - y) / (yc - y0);
			half = r * Math.sqrt(Math.max(0, 1 - k * k));
		} else {
			double k = (y - yc) / (ytop - yc);
			half = r * Math.pow(1 - k, 1.5);
			off = bend * Math.sin(Math.PI * k) * k;
		}
		if (half <= 1.0E-4) {
			return 0;
		}
		double d = Math.abs(x - cx - off) / half;   // 0 au centre, 1 au bord
		double edge = smooth((1.0 - d) / 0.35);
		double tip = y > yc ? smooth((ytop - y) / (0.25 * (ytop - yc))) : 1;
		return edge * tip;
	}

	static double smooth(double x) {
		x = Math.max(0, Math.min(1, x));
		return x * x * (3 - 2 * x);
	}
}
