import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;

/**
 * Yeux du Haki de l'Observation : particle/obs_glow_0..1 (éclat de l'œil : cœur blanc, halo rose, deux traits de lumière
 * horizontaux) et particle/obs_trail_0 (point lumineux doux de la traînée, en niveaux de gris : teinté en rouge par le code).
 * Usage : java tools/MakeObsEyes.java
 */
public class MakeObsEyes {
	static final String ROOT = "src/client/resources/assets/minepiece/textures/particle/";

	public static void main(String[] args) throws Exception {
		for (int f = 0; f < 2; f++) {
			int n = 32;
			BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
			double c = (n - 1) / 2.0;
			double flare = f == 0 ? 15.0 : 11.0;
			for (int y = 0; y < n; y++) {
				for (int x = 0; x < n; x++) {
					double dx = x - c, dy = y - c;
					double r = Math.sqrt(dx * dx + dy * dy);
					double core = Math.exp(-r * r / 3.0);
					double halo = Math.exp(-r * r / 30.0) * 0.75;
					double streak = Math.exp(-dy * dy / 0.6) * Math.max(0, 1 - Math.abs(dx) / flare) * 0.9;
					double a = Math.min(1, core + halo + streak);
					// blanc au centre -> rose -> rouge vif au bord
					double w = Math.min(1, core * 1.4 + streak * 0.35);
					int rr = 255;
					int gg = (int) (40 + 215 * w);
					int bb = (int) (70 + 185 * w);
					img.setRGB(x, y, ((int) (a * 255) << 24) | (rr << 16) | (gg << 8) | bb);
				}
			}
			ImageIO.write(img, "png", new File(ROOT + "obs_glow_" + f + ".png"));
		}
		int n = 8;
		BufferedImage dot = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				double r = Math.hypot(x - 3.5, y - 3.5);
				double a = Math.exp(-r * r / 5.0);
				int g = (int) (180 + 75 * Math.exp(-r * r / 2.0));
				dot.setRGB(x, y, ((int) (Math.min(1, a * 1.2) * 255) << 24) | (g << 16) | (g << 8) | g);
			}
		}
		ImageIO.write(dot, "png", new File(ROOT + "obs_trail_0.png"));
		System.out.println("Yeux de l'Observation générés.");
	}
}
