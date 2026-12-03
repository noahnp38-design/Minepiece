import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Planche de captures : java tools/buki/Planche.java <sortie.png> <colonnes> <largeur d'une case> <image1> <image2> ...
 * (chaque case porte le nom du fichier, sans le numéro du test).
 */
public class Planche {
	public static void main(String[] a) throws Exception {
		File out = new File(a[0]);
		int cols = Integer.parseInt(a[1]), cw = Integer.parseInt(a[2]);
		List<BufferedImage> ims = new ArrayList<>();
		List<String> names = new ArrayList<>();
		for (int i = 3; i < a.length; i++) {
			File f = new File(a[i]);
			ims.add(ImageIO.read(f));
			names.add(f.getName().replaceFirst("^\\d+_", "").replace(".png", ""));
		}
		int ch = cw * ims.get(0).getHeight() / ims.get(0).getWidth();
		int rows = (ims.size() + cols - 1) / cols;
		BufferedImage sheet = new BufferedImage(cols * cw, rows * ch, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = sheet.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setFont(new Font("SansSerif", Font.BOLD, Math.max(11, cw / 34)));
		for (int i = 0; i < ims.size(); i++) {
			int x = i % cols * cw, y = i / cols * ch;
			g.drawImage(ims.get(i).getScaledInstance(cw, ch, Image.SCALE_AREA_AVERAGING), x, y, null);
			g.setColor(new Color(0, 0, 0, 150));
			g.fillRect(x, y, g.getFontMetrics().stringWidth(names.get(i)) + 8, g.getFontMetrics().getHeight() + 2);
			g.setColor(Color.WHITE);
			g.drawString(names.get(i), x + 4, y + g.getFontMetrics().getAscent() + 1);
		}
		g.dispose();
		out.getParentFile().mkdirs();
		ImageIO.write(sheet, "png", out);
		System.out.println(out + " : " + ims.size() + " images");
	}
}
