import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Textures de la fenêtre d'équipement des sabres (client/sword/SwordGearScreen, menu SwordGearMenu) :
 *
 *  sword_equipment_gui.png (256 x 256)
 *    - fond 214 x 206 au style des fenêtres de Minecraft, bandeau de titre laqué rouge sombre filet d'or, vitrine sombre
 *      de l'aperçu du personnage (coins dorés, sol), zone des fiches (traits gravés), filet d'or au-dessus de
 *      l'inventaire, cases de l'inventaire ;
 *    - sous le fond (y = 208) : onglets de style 47 x 12 (normal, survol, choisi, indisponible), bouton « retirer »
 *      9 x 9 (normal, survol), cadenas 7 x 9.
 *  sword_slot.png (64 x 32)
 *    - (0, 0) case de sabre 18 x 18 : intérieur gris clair (les sabres noirs restent lisibles), cadre d'or ;
 *    - (18, 0) même case, sabre sorti (lueur rouge) ;
 *    - (36, 0) silhouette 16 x 16 d'un katana (case vide).
 *
 * Positions : SwordGearMenu.SLOT_POS (coin haut-gauche de l'objet, le cadre est 1 px autour) et INV_X / INV_Y.
 *
 *   java tools/MakeSwordGearGui.java
 */
public class MakeSwordGearGui {
	static final int W = 214, H = 206;
	static final int[][] SLOTS = {{98, 24}, {98, 52}, {98, 80}};
	static final int INV_X = 26, INV_Y = 124;
	static final int[] PREVIEW = {7, 18, 89, 102};   // x0, y0, x1, y1 (bord compris)

	static final int BG = 0xFFC6C6C6, LIGHT = 0xFFFFFFFF, DARK = 0xFF555555, BLACK = 0xFF000000;
	static final int SLOT_IN = 0xFF8B8B8B, SLOT_DARK = 0xFF373737;
	static final int ENGRAVE_DARK = 0xFF969696, ENGRAVE_LIGHT = 0xFFDADADA;
	static final int GOLD = 0xFFD4AF37, GOLD_LIGHT = 0xFFF3DE8A, GOLD_DARK = 0xFF8A6A1E, GOLD_MID = 0xFFB8912C;
	static final int LACQUER = 0xFF5E1515, LACQUER_DARK = 0xFF350A0B;

	static BufferedImage img;

	public static void main(String[] a) throws Exception {
		Path dir = Path.of("src/client/resources/assets/minepiece/textures/gui/container");
		Files.createDirectories(dir);

		img = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);
		panel();
		header();
		preview();
		info();
		separator(INV_Y - 6);
		for (int r = 0; r < 3; r++) for (int c = 0; c < 9; c++) slot(INV_X - 1 + c * 18, INV_Y - 1 + r * 18);
		for (int c = 0; c < 9; c++) slot(INV_X - 1 + c * 18, INV_Y + 57);
		// gorge sombre sous chaque case de sabre (le cadre d'or est dessiné par l'écran, sword_slot.png)
		for (int[] s : SLOTS) bevel(s[0] - 2, s[1] - 2, 20, 20, DARK, LIGHT);
		widgets();
		ImageIO.write(img, "png", dir.resolve("sword_equipment_gui.png").toFile());

		img = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
		swordSlot(0, 0, false);
		swordSlot(18, 0, true);
		katanaSilhouette(36, 0);
		ImageIO.write(img, "png", dir.resolve("sword_slot.png").toFile());
		System.out.println("écrit " + dir.resolve("sword_equipment_gui.png") + " et sword_slot.png");
	}

	// ------------------------------------------------------------------ outils

	static void px(int x, int y, int c) {
		if (x >= 0 && y >= 0 && x < img.getWidth() && y < img.getHeight()) img.setRGB(x, y, c);
	}

	static void rect(int x, int y, int w, int h, int c) {
		for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) px(x + i, y + j, c);
	}

	static int mix(int c0, int c1, double t) {
		int a = (int) Math.round(((c0 >>> 24) & 255) * (1 - t) + ((c1 >>> 24) & 255) * t);
		int r = (int) Math.round(((c0 >> 16) & 255) * (1 - t) + ((c1 >> 16) & 255) * t);
		int g = (int) Math.round(((c0 >> 8) & 255) * (1 - t) + ((c1 >> 8) & 255) * t);
		int b = (int) Math.round((c0 & 255) * (1 - t) + (c1 & 255) * t);
		return a << 24 | r << 16 | g << 8 | b;
	}

	/** Cadre en relief : haut-gauche c0, bas-droite c1 (1 px). */
	static void bevel(int x, int y, int w, int h, int c0, int c1) {
		for (int i = 0; i < w - 1; i++) px(x + i, y, c0);
		for (int j = 0; j < h - 1; j++) px(x, y + j, c0);
		for (int i = 1; i < w; i++) px(x + i, y + h - 1, c1);
		for (int j = 1; j < h; j++) px(x + w - 1, y + j, c1);
	}

	/** Case de Minecraft (18 x 18, cadre compris). */
	static void slot(int x, int y) {
		rect(x, y, 18, 18, SLOT_IN);
		for (int i = 0; i < 17; i++) {
			px(x + i, y, SLOT_DARK);
			px(x, y + i, SLOT_DARK);
		}
		for (int i = 1; i < 18; i++) {
			px(x + i, y + 17, LIGHT);
			px(x + 17, y + i, LIGHT);
		}
		px(x + 17, y, SLOT_IN);
		px(x, y + 17, SLOT_IN);
	}

	// ------------------------------------------------------------------ fond

	static void panel() {
		rect(0, 0, W, H, 0);
		rect(3, 3, W - 6, H - 6, BG);
		// contour noir à coins arrondis, relief blanc / gris comme les fenêtres de Minecraft
		for (int i = 3; i < W - 3; i++) {
			px(i, 0, BLACK);
			px(i, H - 1, BLACK);
		}
		for (int j = 3; j < H - 3; j++) {
			px(0, j, BLACK);
			px(W - 1, j, BLACK);
		}
		px(1, 1, BLACK); px(2, 1, BLACK); px(1, 2, BLACK);
		px(W - 2, 1, BLACK); px(W - 3, 1, BLACK); px(W - 2, 2, BLACK);
		px(1, H - 2, BLACK); px(2, H - 2, BLACK); px(1, H - 3, BLACK);
		px(W - 2, H - 2, BLACK); px(W - 3, H - 2, BLACK); px(W - 2, H - 3, BLACK);
		rect(3, 1, W - 6, 2, LIGHT);
		rect(1, 3, 2, H - 6, LIGHT);
		px(2, 2, LIGHT);
		rect(3, H - 3, W - 6, 2, DARK);
		rect(W - 3, 3, 2, H - 6, DARK);
		px(W - 3, H - 3, DARK);
		px(W - 3, 2, BG);
		px(2, H - 3, BG);
		rect(3, 3, W - 6, H - 6, BG);
	}

	static void header() {
		int x0 = 4, x1 = W - 5, y0 = 4, y1 = 15;
		for (int y = y0; y <= y1; y++) {
			double t = (y - y0) / (double) (y1 - y0);
			int c = mix(LACQUER, LACQUER_DARK, t);
			for (int x = x0; x <= x1; x++) {
				// reflet de laque : bande claire en diagonale, très légère
				double s = Math.abs(((x - x0) - (y - y0) * 3) % 60 - 30) / 30.0;
				px(x, y, mix(c, 0xFF8A2A2A, Math.max(0, 0.18 - s * 0.25)));
			}
		}
		for (int x = x0; x <= x1; x++) {
			px(x, y0 - 1, GOLD_LIGHT);
			px(x, y1 + 1, GOLD);
			px(x, y1 + 2, GOLD_DARK);
		}
		for (int y = y0 - 1; y <= y1 + 2; y++) {
			px(x0 - 1, y, GOLD_MID);
			px(x1 + 1, y, GOLD_DARK);
		}
		// petites gardes (tsuba) dorées aux deux bouts du bandeau
		tsuba(x1 - 8, (y0 + y1) / 2);
		tsuba(x1 - 18, (y0 + y1) / 2);
	}

	static void tsuba(int cx, int cy) {
		for (int dy = -3; dy <= 3; dy++) for (int dx = -3; dx <= 3; dx++) {
			double d = Math.hypot(dx, dy);
			if (d <= 3.2) px(cx + dx, cy + dy, d > 2.3 ? GOLD : (dx == 0 || dy == 0) && d < 1.5 ? LACQUER_DARK : GOLD_MID);
		}
		px(cx - 1, cy - 2, GOLD_LIGHT);
		px(cx - 2, cy - 1, GOLD_LIGHT);
	}

	static void preview() {
		int x0 = PREVIEW[0], y0 = PREVIEW[1], x1 = PREVIEW[2], y1 = PREVIEW[3];
		bevel(x0, y0, x1 - x0 + 1, y1 - y0 + 1, SLOT_DARK, LIGHT);
		for (int y = y0 + 1; y < y1; y++) {
			double t = (y - y0) / (double) (y1 - y0);
			int c = mix(0xFF17141B, 0xFF2D2531, t);
			for (int x = x0 + 1; x < x1; x++) px(x, y, c);
		}
		// sol : ellipse plus claire sous les pieds
		int cx = (x0 + x1) / 2, cy = y1 - 9;
		for (int y = cy - 5; y <= cy + 5; y++) for (int x = x0 + 2; x < x1 - 1; x++) {
			double e = Math.pow((x - cx) / 30.0, 2) + Math.pow((y - cy) / 5.0, 2);
			if (e < 1) px(x, y, mix(img.getRGB(x, y), 0xFF4A3D52, (1 - e) * 0.8));
		}
		// coins dorés
		int[][] corners = {{x0 + 2, y0 + 2, 1, 1}, {x1 - 2, y0 + 2, -1, 1}, {x0 + 2, y1 - 2, 1, -1}, {x1 - 2, y1 - 2, -1, -1}};
		for (int[] c : corners) {
			for (int i = 0; i < 5; i++) {
				px(c[0] + i * c[2], c[1], i == 0 ? GOLD_LIGHT : GOLD);
				px(c[0], c[1] + i * c[3], GOLD);
			}
			px(c[0] + c[2], c[1] + c[3], GOLD_DARK);
		}
	}

	static void info() {
		// zone des fiches : trois cartouches gravés, un par emplacement
		for (int i = 0; i < 3; i++) {
			int y = SLOTS[i][1] - 4;
			int x0 = 125, x1 = 207;
			bevel(x0, y, x1 - x0 + 1, 26, ENGRAVE_DARK, ENGRAVE_LIGHT);
			rect(x0 + 1, y + 1, x1 - x0 - 1, 24, 0xFFBDBDBD);
			// numéro de l'emplacement en relief
		}
	}

	static void separator(int y) {
		for (int x = 8; x < W - 8; x++) {
			double t = Math.abs(x - W / 2.0) / (W / 2.0 - 8);
			px(x, y, mix(GOLD, BG, Math.pow(t, 3)));
			px(x, y + 1, mix(GOLD_DARK, BG, Math.pow(t, 3)));
		}
		int cx = W / 2;
		for (int d = -2; d <= 2; d++) {
			px(cx + d, y, GOLD_LIGHT);
			px(cx, y + d, GOLD);
		}
		px(cx - 1, y - 1, GOLD); px(cx + 1, y - 1, GOLD); px(cx - 1, y + 1, GOLD_DARK); px(cx + 1, y + 1, GOLD_DARK);
	}

	// ------------------------------------------------------------------ onglets, boutons

	static void widgets() {
		int y = 208;
		tab(0, y, 0xFFB0B0B0, LIGHT, DARK, 0xFF3A3A3A);          // normal
		tab(48, y, 0xFFC8C8C8, LIGHT, DARK, 0xFF3A3A3A);         // survol
		tab(96, y, LACQUER, GOLD_LIGHT, GOLD_DARK, GOLD);        // choisi
		tab(144, y, 0xFF8E8E8E, 0xFFA8A8A8, 0xFF6A6A6A, 0xFF5A5A5A);   // indisponible
		cross(192, y, false);
		cross(202, y, true);
		lock(212, y);
	}

	static void tab(int x, int y, int fill, int hi, int lo, int border) {
		rect(x, y, 47, 12, fill);
		for (int i = 0; i < 47; i++) {
			px(x + i, y, border);
			px(x + i, y + 11, border);
		}
		for (int j = 0; j < 12; j++) {
			px(x, y + j, border);
			px(x + 46, y + j, border);
		}
		for (int i = 1; i < 46; i++) px(x + i, y + 1, hi);
		for (int j = 1; j < 11; j++) px(x + 1, y + j, hi);
		for (int i = 1; i < 46; i++) px(x + i, y + 10, lo);
		for (int j = 2; j < 11; j++) px(x + 45, y + j, lo);
	}

	static void cross(int x, int y, boolean hover) {
		int bg = hover ? 0xFF8A2020 : 0xFF5E1515;
		rect(x, y, 9, 9, bg);
		bevel(x, y, 9, 9, hover ? GOLD_LIGHT : GOLD, GOLD_DARK);
		int c = hover ? 0xFFFFFFFF : 0xFFE8D9B0;
		for (int i = 2; i <= 6; i++) {
			px(x + i, y + i, c);
			px(x + 8 - i, y + i, c);
		}
	}

	static void lock(int x, int y) {
		int c = 0xFF3A3A3A, hi = 0xFFE0C060;
		for (int i = 1; i <= 5; i++) px(x + i, y, c);
		px(x + 1, y + 1, c); px(x + 5, y + 1, c); px(x + 1, y + 2, c); px(x + 5, y + 2, c);
		rect(x, y + 3, 7, 6, hi);
		bevel(x, y + 3, 7, 6, 0xFFF3DE8A, 0xFF8A6A1E);
		px(x + 3, y + 5, c); px(x + 3, y + 6, c);
	}

	// ------------------------------------------------------------------ sword_slot.png

	static void swordSlot(int x, int y, boolean drawn) {
		int in0 = drawn ? 0xFFA06A62 : 0xFF8E8A86, in1 = drawn ? 0xFFB88078 : 0xFFA29E98;
		for (int j = 1; j < 17; j++) {
			double t = (j - 1) / 15.0;
			for (int i = 1; i < 17; i++) {
				double r = Math.hypot(i - 8.5, j - 8.5) / 11.0;
				px(x + i, y + j, mix(mix(in0, in1, t * 0.5), in1, Math.max(0, 0.6 - r)));
			}
		}
		bevel(x, y, 18, 18, GOLD_LIGHT, GOLD_DARK);
		bevel(x + 1, y + 1, 16, 16, 0xFF4A4540, mix(in1, 0xFFFFFFFF, 0.35));
		// coins du cadre plus brillants
		px(x, y, 0xFFFFF4C0);
		px(x + 17, y + 17, GOLD_MID);
		px(x + 17, y, GOLD);
		px(x, y + 17, GOLD);
	}

	static void katanaSilhouette(int x, int y) {
		// lame courbe du bas-gauche vers le haut-droite, garde, poignée ; très discret (case vide)
		int blade = 0x60FFFFFF, edge = 0x38000000, guard = 0x80B08A30, grip = 0x50303030;
		for (int i = 0; i < 10; i++) {
			int bx = x + 5 + i, by = y + 10 - i - (i > 6 ? 1 : 0);
			px(bx, by, blade);
			px(bx, by + 1, edge);
		}
		px(x + 14, y + 1, blade);
		// garde
		px(x + 3, y + 10, guard); px(x + 4, y + 11, guard); px(x + 5, y + 12, guard); px(x + 4, y + 10, guard); px(x + 5, y + 11, guard);
		// poignée
		px(x + 3, y + 12, grip); px(x + 2, y + 13, grip); px(x + 1, y + 14, grip);
	}
}
