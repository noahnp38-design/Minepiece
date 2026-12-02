import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;

/** Ajoute un contour sombre d'1 pixel autour d'une icône détourée (ex. oeufs sur fond noir dont le contour noir a été retiré). */
public class AddOutline {
	public static void main(String[] a) throws Exception {
		BufferedImage img = ImageIO.read(new File(a[0]));
		int w = img.getWidth(), h = img.getHeight();
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
			int c = img.getRGB(x, y);
			if ((c >>> 24) > 40) { out.setRGB(x, y, c | 0xFF000000); continue; }
			boolean edge = false;
			for (int dy = -1; dy <= 1 && !edge; dy++) for (int dx = -1; dx <= 1; dx++) {
				if (Math.abs(dx) + Math.abs(dy) != 1) continue;
				int nx = x + dx, ny = y + dy;
				if (nx >= 0 && ny >= 0 && nx < w && ny < h && (img.getRGB(nx, ny) >>> 24) > 40) { edge = true; break; }
			}
			if (edge) out.setRGB(x, y, 0xFF0E0E16);
		}
		ImageIO.write(out, "png", new File(a[0]));
	}
}
