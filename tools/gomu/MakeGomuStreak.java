import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * Texture des traînées de vitesse du Gomu Gomu no Mi (64 x 16, blanche) : transparente à la queue (u = 0), opaque vers la
 * tête (u = 1), bords doux en travers.
 *   java tools/gomu/MakeGomuStreak.java
 */
public class MakeGomuStreak {
	public static void main(String[] args) throws Exception {
		int w = 64, h = 16;
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		for (int x = 0; x < w; x++) {
			for (int y = 0; y < h; y++) {
				double u = (x + 0.5) / w, v = (y + 0.5) / h;
				double along = Math.pow(u, 1.6) * Math.min(1.0, (1.0 - u) / 0.1);
				double across = Math.exp(-Math.pow((v - 0.5) / 0.26, 2));
				int a = (int) Math.round(255 * Math.max(0, Math.min(1, along * across)));
				img.setRGB(x, y, a << 24 | 0xFFFFFF);
			}
		}
		File out = new File("src/client/resources/assets/minepiece/textures/fx/gomu/streak.png");
		ImageIO.write(img, "png", out);
		System.out.println("ecrit : " + out);
	}
}
