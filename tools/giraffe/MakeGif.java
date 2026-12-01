import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageOutputStream;

/**
 * Monte un GIF animé (en boucle) à partir des images f000.png, f001.png... d'un dossier (captures image par image du test
 * GiraffeVisualTest, 1 image = 1 tick de jeu, donc 50 ms au rythme réel).
 * Usage : java tools/giraffe/MakeGif.java <dossier> <sortie.gif> [largeur=640] [ms par image=50]
 * Et une planche (images clés côte à côte) : java tools/giraffe/MakeGif.java --sheet <dossier> <sortie.png> <i1,i2,...> [largeur=480]
 */
public class MakeGif {
	public static void main(String[] args) throws Exception {
		if (args.length > 0 && args[0].equals("--sheet")) {
			sheet(new File(args[1]), new File(args[2]), args[3], args.length > 4 ? Integer.parseInt(args[4]) : 480);
			return;
		}
		File dir = new File(args[0]);
		File out = new File(args[1]);
		int width = args.length > 2 ? Integer.parseInt(args[2]) : 640;
		int delay = args.length > 3 ? Integer.parseInt(args[3]) : 50;
		File[] frames = frames(dir);
		ImageWriter writer = ImageIO.getImageWritersByFormatName("gif").next();
		try (ImageOutputStream ios = ImageIO.createImageOutputStream(out)) {
			writer.setOutput(ios);
			writer.prepareWriteSequence(null);
			boolean first = true;
			for (File f : frames) {
				BufferedImage img = scale(ImageIO.read(f), width);
				ImageWriteParam param = writer.getDefaultWriteParam();
				IIOMetadata meta = writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(img), param);
				String fmt = meta.getNativeMetadataFormatName();
				IIOMetadataNode root = (IIOMetadataNode) meta.getAsTree(fmt);
				IIOMetadataNode gce = child(root, "GraphicControlExtension");
				gce.setAttribute("disposalMethod", "none");
				gce.setAttribute("userInputFlag", "FALSE");
				gce.setAttribute("transparentColorFlag", "FALSE");
				gce.setAttribute("delayTime", Integer.toString(Math.max(2, delay / 10)));
				gce.setAttribute("transparentColorIndex", "0");
				if (first) {
					IIOMetadataNode apps = child(root, "ApplicationExtensions");
					IIOMetadataNode app = new IIOMetadataNode("ApplicationExtension");
					app.setAttribute("applicationID", "NETSCAPE");
					app.setAttribute("authenticationCode", "2.0");
					app.setUserObject(new byte[] {1, 0, 0});   // boucle infinie
					apps.appendChild(app);
					first = false;
				}
				meta.setFromTree(fmt, root);
				writer.writeToSequence(new IIOImage(img, null, meta), param);
			}
			writer.endWriteSequence();
		}
		System.out.println(out + " : " + frames.length + " images");
	}

	static File[] frames(File dir) {
		File[] frames = dir.listFiles((d, n) -> n.matches("f\\d+\\.png"));
		if (frames == null || frames.length == 0) {
			throw new IllegalArgumentException("Aucune image fNNN.png dans " + dir);
		}
		Arrays.sort(frames);
		return frames;
	}

	static BufferedImage scale(BufferedImage src, int width) {
		int height = Math.round(src.getHeight() * width / (float) src.getWidth());
		BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		g.drawImage(src, 0, 0, width, height, null);
		g.dispose();
		return img;
	}

	static IIOMetadataNode child(IIOMetadataNode root, String name) {
		for (int i = 0; i < root.getLength(); i++) {
			if (root.item(i).getNodeName().equalsIgnoreCase(name)) {
				return (IIOMetadataNode) root.item(i);
			}
		}
		IIOMetadataNode node = new IIOMetadataNode(name);
		root.appendChild(node);
		return node;
	}

	/** Planche : images clés (indices) côte à côte sur 2 lignes au plus, avec le numéro du tick. */
	static void sheet(File dir, File out, String list, int width) throws Exception {
		File[] frames = frames(dir);
		String[] idx = list.split(",");
		int cols = idx.length <= 4 ? idx.length : (idx.length + 1) / 2;
		int rows = (idx.length + cols - 1) / cols;
		BufferedImage first = scale(ImageIO.read(frames[0]), width);
		int h = first.getHeight();
		BufferedImage img = new BufferedImage(cols * width + (cols - 1) * 4, rows * h + (rows - 1) * 4, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setFont(g.getFont().deriveFont(java.awt.Font.BOLD, 18f));
		for (int k = 0; k < idx.length; k++) {
			int i = Math.min(frames.length - 1, Integer.parseInt(idx[k].trim()));
			int x = (k % cols) * (width + 4), y = (k / cols) * (h + 4);
			g.drawImage(scale(ImageIO.read(frames[i]), width), x, y, null);
			g.setColor(new java.awt.Color(0, 0, 0, 150));
			g.fillRect(x + 6, y + 6, 58, 26);
			g.setColor(java.awt.Color.WHITE);
			g.drawString("t" + i, x + 12, y + 26);
		}
		g.dispose();
		ImageIO.write(img, "png", out);
		System.out.println(out);
	}
}
