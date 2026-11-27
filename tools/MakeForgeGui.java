import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Fond de la fenêtre de la forge à sabre (client/forge/ForgeScreen), au style des fenêtres de Minecraft :
 *  - champ du nom en haut ;
 *  - trois cases reliées par un katana gravé dans le panneau : manche à gauche, garde (tsuba) au milieu, lame à droite ;
 *  - flèche vers le grand cadre du sabre forgé, sous la garde ;
 *  - inventaire du joueur.
 * Les positions des cases sont celles de ForgeMenu.SLOT_POS (coin haut-gauche de l'objet, le cadre est 1 px autour).
 *
 *   java tools/MakeForgeGui.java
 */
public class MakeForgeGui {
	static final int W = 176, H = 198;
	static final int[][] SLOTS = {{26, 46}, {80, 46}, {134, 46}};
	static final int[] RESULT = {80, 92};
	static final int INV_Y = 116;

	static final int BG = 0xFFC6C6C6, LIGHT = 0xFFFFFFFF, DARK = 0xFF555555, BLACK = 0xFF000000;
	static final int SLOT_IN = 0xFF8B8B8B, SLOT_DARK = 0xFF373737;
	static final int ENGRAVE = 0xFFADADAD, ENGRAVE_DARK = 0xFF969696, ENGRAVE_LIGHT = 0xFFDADADA;

	static BufferedImage img = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);

	public static void main(String[] a) throws Exception {
		panel();
		katana();
		// champ du nom
		frame(37, 17, 102, 16, SLOT_DARK, LIGHT, 0xFF000000);
		// cases
		for (int[] s : SLOTS) slot(s[0] - 1, s[1] - 1, 18);
		// flèche garde -> sabre forgé
		arrowDown(88, 78, 86);   // sous les noms des cases (y 68)
		// grand cadre du sabre forgé
		slot(RESULT[0] - 5, RESULT[1] - 5, 26);
		// inventaire
		for (int r = 0; r < 3; r++) for (int c = 0; c < 9; c++) slot(7 + c * 18, INV_Y - 1 + r * 18, 18);
		for (int c = 0; c < 9; c++) slot(7 + c * 18, INV_Y + 57, 18);
		Path out = Path.of("src/client/resources/assets/minepiece/textures/gui/container/forge_de_sabre.png");
		Files.createDirectories(out.getParent());
		ImageIO.write(img, "png", out.toFile());
		System.out.println("Fond de la forge écrit : " + out);
	}

	static void set(int x, int y, int c) {
		if (x >= 0 && y >= 0 && x < 256 && y < 256) img.setRGB(x, y, c);
	}

	static void rect(int x, int y, int w, int h, int c) {
		for (int j = y; j < y + h; j++) for (int i = x; i < x + w; i++) set(i, j, c);
	}

	/** Panneau aux coins arrondis, bord noir, relief clair en haut à gauche et sombre en bas à droite. */
	static void panel() {
		rect(3, 3, W - 6, H - 6, BG);
		// bord noir (coins coupés)
		rect(3, 0, W - 7, 1, BLACK); rect(2, 1, 1, 1, BLACK); rect(1, 2, 1, 1, BLACK); rect(0, 3, 1, H - 7, BLACK);
		rect(4, H - 1, W - 7, 1, BLACK); rect(W - 1, 4, 1, H - 7, BLACK);
		rect(W - 3, 1, 1, 1, BLACK); rect(W - 2, 2, 1, 1, BLACK); rect(W - 4, 0, 1, 1, BLACK);
		rect(1, H - 3, 1, 1, BLACK); rect(2, H - 2, 1, 1, BLACK); rect(3, H - 1, 1, 1, BLACK);
		rect(W - 2, H - 3, 1, 1, BLACK); rect(W - 3, H - 2, 1, 1, BLACK);
		// relief
		rect(3, 1, W - 7, 2, LIGHT); rect(1, 3, 2, H - 7, LIGHT); rect(3, 3, 1, 1, LIGHT);
		rect(4, H - 3, W - 7, 2, DARK); rect(W - 3, 4, 2, H - 7, DARK); rect(W - 4, H - 4, 1, 1, DARK);
		rect(2, 2, 1, 1, LIGHT); rect(W - 3, H - 3, 1, 1, DARK);
		rect(1, 2, 1, 1, BLACK); rect(W - 2, H - 3, 1, 1, BLACK);
		rect(3, 3, W - 6, H - 6, BG);
	}

	/** Cadre en creux : bord haut-gauche sombre, bas-droit clair. */
	static void frame(int x, int y, int w, int h, int dark, int light, int fill) {
		rect(x, y, w, h, fill);
		rect(x, y, w - 1, 1, dark); rect(x, y, 1, h - 1, dark);
		rect(x + 1, y + h - 1, w - 1, 1, light); rect(x + w - 1, y + 1, 1, h - 1, light);
	}

	static void slot(int x, int y, int size) {
		frame(x, y, size, size, SLOT_DARK, LIGHT, SLOT_IN);
		set(x + size - 1, y, SLOT_IN);
		set(x, y + size - 1, SLOT_IN);
	}

	/** Katana gravé qui traverse les trois cases : poignée tressée, tsuba ronde, lame qui s'effile jusqu'à la pointe. */
	static void katana() {
		int cy = SLOTS[0][1] + 8;
		// poignée : du pommeau (x 10) à la garde, losanges de la tresse
		for (int x = 10; x < 80; x++) {
			for (int dy = -3; dy <= 3; dy++) {
				int y = cy + dy;
				boolean edge = Math.abs(dy) == 3;
				int phase = Math.floorMod(x + (dy >= 0 ? dy : -dy), 6);
				set(x, y, edge ? ENGRAVE_DARK : phase < 2 ? ENGRAVE_DARK : ENGRAVE);
			}
			set(x, cy - 4, ENGRAVE_LIGHT);
		}
		rect(8, cy - 4, 3, 9, ENGRAVE_DARK);   // pommeau
		// tsuba : anneau autour de la case du milieu
		int gx = SLOTS[1][0] + 8;
		for (int y = cy - 13; y <= cy + 13; y++) for (int x = gx - 13; x <= gx + 13; x++) {
			double d = Math.hypot(x - gx + 0.5, y - cy + 0.5);
			if (d <= 13 && d > 11.2) set(x, y, ENGRAVE_DARK);
			else if (d <= 11.2) set(x, y, ENGRAVE);
			if (d <= 13 && d > 12.2 && y < cy && x < gx) set(x, y, ENGRAVE_LIGHT);
		}
		// lame : dos droit, tranchant qui remonte vers la pointe (x 172)
		for (int x = gx + 11; x <= 172; x++) {
			double t = (x - (gx + 11)) / (double) (172 - gx - 11);
			int top = cy - 3 - (int) Math.round(2 * t * t);                    // dos légèrement courbé
			int bot = cy + 3 - (int) Math.round(Math.pow(t, 3) * 7);            // pointe
			if (bot <= top) bot = top + 1;
			for (int y = top; y <= bot; y++) set(x, y, y == top ? ENGRAVE_LIGHT : y >= bot - 1 ? ENGRAVE_DARK : ENGRAVE);
		}
	}

	static void arrowDown(int cx, int y0, int y1) {
		for (int y = y0; y <= y1 - 5; y++) rect(cx - 2, y, 4, 1, 0xFF8B8B8B);
		for (int i = 0; i < 5; i++) rect(cx - 5 + i, y1 - 5 + i, 10 - 2 * i, 1, 0xFF8B8B8B);
	}
}
