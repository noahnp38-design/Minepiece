import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;
import javax.imageio.ImageIO;

/**
 * Textures du Supa Supa no Mi (style Daz Bones, Mr. 1) :
 *  - textures/entity/supa/blade.png, blade_haki.png : acier « anime » (blanc, reflets bleus en diagonale, tranchant clair) ;
 *    noir aux reflets rouges avec le Haki. u : du dos (0) au tranchant (1), v : le long de la lame ;
 *  - textures/entity/supa/steel.png, steel_haki.png : peau d'acier de Spider (disposition d'une peau de joueur 64x64) ;
 *  - textures/fx/supa/slash.png : trait de coupe (blanc, bords doux selon v) ;
 *  - textures/gui/fruit/supa_0..3.png : icônes PROVISOIRES du HUD (W Spider, X Sparkling Daisy, C Atomic Spar, V Spiral
 *    Hollow), en attendant les logos de l'utilisateur.
 * Lancer depuis la racine du projet : java tools/MakeSupaTextures.java
 */
public class MakeSupaTextures {
	static final String ASSETS = "src/client/resources/assets/minepiece/textures/";

	public static void main(String[] args) throws Exception {
		new File(ASSETS + "entity/supa").mkdirs();
		new File(ASSETS + "fx/supa").mkdirs();
		ImageIO.write(blade(false), "png", new File(ASSETS + "entity/supa/blade.png"));
		ImageIO.write(blade(true), "png", new File(ASSETS + "entity/supa/blade_haki.png"));
		ImageIO.write(steel(false), "png", new File(ASSETS + "entity/supa/steel.png"));
		ImageIO.write(steel(true), "png", new File(ASSETS + "entity/supa/steel_haki.png"));
		ImageIO.write(slash(), "png", new File(ASSETS + "fx/supa/slash.png"));
		for (int i = 0; i < 4; i++) {
			ImageIO.write(icon(i), "png", new File(ASSETS + "gui/fruit/supa_" + i + ".png"));
		}
		System.out.println("ok");
	}

	/** Lame : fond clair, bandes diagonales bleues / gris acier, liseré du tranchant très clair, dos plus sombre. */
	static BufferedImage blade(boolean haki) {
		int n = 32;
		BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
		int base = haki ? 0x16121A : 0xEEF4FA;
		int band1 = haki ? 0x4A0E1C : 0xA8D2F0;
		int band2 = haki ? 0x26101A : 0x7E9AB6;
		int edge = haki ? 0xC0283E : 0xFFFFFF;
		int spine = haki ? 0x060408 : 0x5C7088;
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				float u = (x + 0.5F) / n;
				int c = base;
				int d = Math.floorMod(x + y * 2, 24);   // bandes diagonales (reflets de l'acier)
				if (d < 3) {
					c = band2;
				} else if (d < 7 || d == 12 || d == 13) {
					c = band1;
				}
				if (u > 0.86F) {
					c = edge;
				} else if (u > 0.78F) {
					c = mix(c, edge, 0.6F);
				}
				if (u < 0.1F) {
					c = spine;
				} else if (u < 0.18F) {
					c = mix(c, spine, 0.5F);
				}
				img.setRGB(x, y, 0xFF000000 | c);
			}
		}
		return img;
	}

	/** Peau d'acier : gris-bleu brossé, reflets diagonaux. */
	static BufferedImage steel(boolean haki) {
		BufferedImage img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
		Random rnd = new Random(haki ? 11 : 5);
		int base = haki ? 0x18141C : 0x9AAABB;
		int light = haki ? 0x4E1426 : 0xDCE8F4;
		int dark = haki ? 0x08060A : 0x66788C;
		for (int y = 0; y < 64; y++) {
			int row = rnd.nextInt(9) - 4;
			for (int x = 0; x < 64; x++) {
				int c = base;
				int d = Math.floorMod(x + y, 16);
				if (d < 2) {
					c = light;
				} else if (d < 4) {
					c = mix(base, light, 0.45F);
				} else if (d > 12) {
					c = mix(base, dark, 0.4F);
				}
				c = shade(c, row + rnd.nextInt(5) - 2);
				img.setRGB(x, y, 0xFF000000 | c);
			}
		}
		return img;
	}

	/** Trait de coupe : blanc, opacité maximale au centre (v = 0,5), bords doux. */
	static BufferedImage slash() {
		BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 16; y++) {
			float v = (y + 0.5F) / 16.0F;
			float a = (float) Math.pow(Math.max(0, 1.0 - Math.abs(v - 0.5) * 2.0), 1.3);
			for (int x = 0; x < 16; x++) {
				img.setRGB(x, y, (int) (a * 255) << 24 | 0xFFFFFF);
			}
		}
		return img;
	}

	static BufferedImage icon(int i) {
		BufferedImage img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setPaint(new GradientPaint(0, 0, new Color(0x24344A), 64, 64, new Color(0x0C141E)));
		g.fillRect(0, 0, 64, 64);
		Color steel = new Color(0xE6EEF6), blue = new Color(0x9FD2FF);
		switch (i) {
			case 0 -> {   // Spider : bras croisés en acier, étincelles
				g.setStroke(new BasicStroke(9, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				g.setColor(new Color(0x8FA2B6));
				g.draw(new Line2D.Double(14, 22, 50, 42));
				g.setColor(steel);
				g.draw(new Line2D.Double(14, 42, 50, 22));
				g.setColor(new Color(0xFFB040));
				g.setStroke(new BasicStroke(2));
				for (int k = 0; k < 6; k++) {
					double a = k * Math.PI / 3 + 0.5;
					g.draw(new Line2D.Double(32 + Math.cos(a) * 16, 32 + Math.sin(a) * 16, 32 + Math.cos(a) * 24, 32 + Math.sin(a) * 24));
				}
			}
			case 1 -> {   // Sparkling Daisy : coupes en éventail
				g.setStroke(new BasicStroke(2.5F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				for (int k = 0; k < 7; k++) {
					double a = Math.toRadians(-138 + k * 16);
					g.setColor(k % 2 == 0 ? steel : blue);
					g.draw(new Line2D.Double(32, 54, 32 + Math.cos(a) * 46, 54 + Math.sin(a) * 46));
				}
				g.setColor(steel);
				g.fill(new Ellipse2D.Double(27, 49, 10, 10));
			}
			case 2 -> {   // Atomic Spar : grand X et quadrillage
				g.setStroke(new BasicStroke(1.5F));
				g.setColor(blue);
				for (int k = 1; k <= 3; k++) {
					g.draw(new Line2D.Double(8, 8 + k * 12, 56, 8 + k * 12));
					g.draw(new Line2D.Double(8 + k * 12, 8, 8 + k * 12, 56));
				}
				g.setStroke(new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				g.setColor(steel);
				g.draw(new Line2D.Double(10, 10, 54, 54));
				g.draw(new Line2D.Double(54, 10, 10, 54));
			}
			default -> {   // Spiral Hollow : avant-bras et lames circulaires
				g.setColor(new Color(0xC08A60));
				g.fillRoundRect(26, 6, 12, 52, 6, 6);
				for (int k = 0; k < 3; k++) {
					int y = 14 + k * 13;
					Path2D saw = new Path2D.Double();
					for (int t = 0; t < 24; t++) {
						double a = t * Math.PI / 12;
						double r = t % 2 == 0 ? 17 : 13;
						double x = 32 + Math.cos(a) * r, yy = y + Math.sin(a) * r * 0.32;
						if (t == 0) {
							saw.moveTo(x, yy);
						} else {
							saw.lineTo(x, yy);
						}
					}
					saw.closePath();
					g.setColor(k % 2 == 0 ? steel : blue);
					g.fill(saw);
				}
				g.setColor(new Color(0xC08A60));
				g.fillRoundRect(25, 48, 14, 12, 5, 5);
			}
		}
		g.setColor(new Color(0xB8C4D2));
		g.setStroke(new BasicStroke(2));
		g.drawRect(1, 1, 61, 61);
		g.dispose();
		return img;
	}

	static int mix(int a, int b, float k) {
		int r = (int) ((a >> 16 & 255) * (1 - k) + (b >> 16 & 255) * k);
		int g = (int) ((a >> 8 & 255) * (1 - k) + (b >> 8 & 255) * k);
		int bl = (int) ((a & 255) * (1 - k) + (b & 255) * k);
		return r << 16 | g << 8 | bl;
	}

	static int shade(int c, int d) {
		return clamp((c >> 16 & 255) + d) << 16 | clamp((c >> 8 & 255) + d) << 8 | clamp((c & 255) + d);
	}

	static int clamp(int v) {
		return Math.max(0, Math.min(255, v));
	}
}
