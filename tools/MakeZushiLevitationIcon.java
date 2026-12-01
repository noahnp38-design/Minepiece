import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

/**
 * Icône HUD de la 4e attaque du Zushi Zushi no Mi (Lévitation gravitationnelle), dans le style des 3 autres :
 * reprend le cadre doré de zushi_1.png et dessine l'intérieur en pixel art (64x64) : sol fissuré avec cercle violet,
 * silhouettes et rochers qui s'élèvent, traînées d'énergie montantes.
 *
 *   java tools/MakeZushiLevitationIcon.java src/client/resources/assets/minepiece/textures/gui/fruit/zushi_1.png src/client/resources/assets/minepiece/textures/gui/fruit/zushi_3.png
 */
public class MakeZushiLevitationIcon {
	static final int S = 64;
	static final int[] px = new int[S * S];

	public static void main(String[] a) throws Exception {
		BufferedImage frame = ImageIO.read(new File(a[0]));
		Random r = new Random(7);
		// ---- fond : dégradé violet sombre, plus clair au centre-bas (lueur du cercle)
		for (int y = 0; y < S; y++) {
			for (int x = 0; x < S; x++) {
				double dx = (x - 32) / 32.0, dy = (y - 44) / 40.0;
				double glow = Math.max(0, 1.0 - Math.sqrt(dx * dx + dy * dy));
				int rr = (int) (12 + 90 * glow * glow), gg = (int) (4 + 10 * glow * glow), bb = (int) (26 + 120 * glow * glow);
				px[y * S + x] = argb(255, rr, gg, bb);
			}
		}
		// ---- traînées d'énergie qui montent (lignes verticales fines, violet / rose)
		for (int i = 0; i < 70; i++) {
			int x = 6 + r.nextInt(52);
			int y0 = 10 + r.nextInt(44), len = 4 + r.nextInt(14);
			int col = r.nextBoolean() ? 0xFFC030FF : 0xFFF060FF;
			for (int k = 0; k < len; k++) {
				blend(x, y0 - k, col, 0.95 * (1.0 - k / (double) len));
			}
		}
		// ---- sol : bande de terre / pierre en bas, cratères arrachés
		for (int y = 50; y < S; y++) {
			for (int x = 0; x < S; x++) {
				double n = r.nextDouble();
				int base = y < 52 ? 0xFF3C2A52 : (n < 0.5 ? 0xFF2A1E3A : 0xFF231830);
				px[y * S + x] = base;
			}
		}
		// fissures lumineuses du sol
		for (int i = 0; i < 6; i++) {
			int x = 10 + r.nextInt(44), y = 52;
			for (int k = 0; k < 10; k++) {
				blend(x, y, 0xFFE07CFF, 0.9);
				x += r.nextInt(3) - 1;
				y += 1;
			}
		}
		// ---- cercle gravitationnel au sol (ellipse)
		ellipse(32, 51, 25, 5, 0xFFE9B0FF, 1.0);
		ellipse(32, 51, 21, 4, 0xFFB45CFF, 0.9);
		ellipse(32, 51, 27, 6, 0xFF8A3CD8, 0.6);
		// ---- tourbillons d'énergie (arcs lumineux)
		for (int i = 0; i < 9; i++) {
			int cx = 10 + r.nextInt(44), cy = 12 + r.nextInt(34);
			int rad = 6 + r.nextInt(10);
			int start = r.nextInt(360);
			for (int d = 0; d < 150; d += 2) {
				double an = Math.toRadians(start + d);
				blend((int) Math.round(cx + Math.cos(an) * rad), (int) Math.round(cy + Math.sin(an) * rad * 0.55), d < 75 ? 0xFFFF70FF : 0xFFB028F0, 0.9);
			}
		}
		// ---- anneaux d'énergie montants (ellipses au-dessus)
		ellipse(32, 36, 22, 4, 0xFFF050FF, 1.0);
		ellipse(32, 22, 18, 3, 0xFFD040FF, 1.0);
		ellipse(32, 10, 13, 2, 0xFFFFFFFF, 0.6);
		// ---- rochers qui flottent (blocs de pierre / terre, ombre et reflet violet)
		rock(10, 26, 5, 0xFF6E6A78);
		rock(50, 18, 6, 0xFF5E7A3A);
		rock(48, 38, 4, 0xFF7A6248);
		rock(15, 42, 3, 0xFF6E6A78);
		rock(36, 12, 3, 0xFF7A6248);
		rock(24, 16, 2, 0xFF6E6A78);
		// ---- silhouettes soulevées (bras écartés, inclinées)
		figure(22, 30, 0xFF0A0612);
		figure(39, 24, 0xFF0A0612);
		// halo violet autour des silhouettes
		halo(22, 30);
		halo(39, 24);
		outline(22, 30);
		outline(39, 24);
		figure(22, 30, 0xFF0A0612);
		figure(39, 24, 0xFF0A0612);
		// ---- flèches vers le haut (lisibilité de l'attaque) : chevrons blancs-violets sous les silhouettes
		chevron(22, 42);
		chevron(39, 36);
		// ---- étincelles
		for (int i = 0; i < 40; i++) {
			int x = 6 + r.nextInt(52), y = 6 + r.nextInt(46);
			blend(x, y, r.nextInt(3) == 0 ? 0xFFFFFFFF : 0xFFE9B0FF, 0.8);
		}

		// ---- cadre doré : repris tel quel de zushi_1 (bord + coins)
		BufferedImage out = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < S; y++) {
			for (int x = 0; x < S; x++) {
				int edge = Math.min(Math.min(x, y), Math.min(S - 1 - x, S - 1 - y));
				boolean corner = (x < 9 || x > S - 10) && (y < 9 || y > S - 10);
				out.setRGB(x, y, edge < 4 || corner ? frame.getRGB(x, y) : px[y * S + x]);
			}
		}
		ImageIO.write(out, "png", new File(a[1]));
	}

	static int argb(int a, int r, int g, int b) {
		return (a << 24) | (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
	}

	static int clamp(int v) {
		return Math.max(0, Math.min(255, v));
	}

	static void blend(int x, int y, int col, double t) {
		if (x < 0 || y < 0 || x >= S || y >= S) return;
		int p = px[y * S + x];
		int r = (int) (((p >> 16) & 255) * (1 - t) + ((col >> 16) & 255) * t);
		int g = (int) (((p >> 8) & 255) * (1 - t) + ((col >> 8) & 255) * t);
		int b = (int) ((p & 255) * (1 - t) + (col & 255) * t);
		px[y * S + x] = argb(255, r, g, b);
	}

	static void set(int x, int y, int col) {
		if (x < 0 || y < 0 || x >= S || y >= S) return;
		px[y * S + x] = col;
	}

	static void ellipse(int cx, int cy, int rx, int ry, int col, double t) {
		for (int i = 0; i < 360; i += 2) {
			double a = Math.toRadians(i);
			blend((int) Math.round(cx + Math.cos(a) * rx), (int) Math.round(cy + Math.sin(a) * ry), col, t);
		}
	}

	static void rock(int cx, int cy, int s, int col) {
		for (int y = -s - 1; y <= s + 1; y++) for (int x = -s - 1; x <= s + 1; x++) {
			if (Math.abs(x) + Math.abs(y) * 1.2 <= (s + 1) * 1.4) set(cx + x, cy + y, 0xFFE040FF);
		}
		col = lighten(col, -45);
		for (int y = -s; y <= s; y++) {
			for (int x = -s; x <= s; x++) {
				if (Math.abs(x) + Math.abs(y) * 1.2 > s * 1.4) continue;
				int c = col;
				if (y < -s / 2) c = lighten(col, 40);         // dessus éclairé
				else if (x > s / 2 || y > s / 2) c = lighten(col, -35); // ombre
				set(cx + x, cy + y, c);
			}
		}
		// contour sombre + reflet violet dessous
		for (int x = -s; x <= s; x++) {
			blend(cx + x, cy + s + 1, 0xFFB45CFF, 0.6);
		}
		blend(cx, cy + s + 2, 0xFFE07CFF, 0.5);
	}

	static int lighten(int col, int d) {
		return argb(255, ((col >> 16) & 255) + d, ((col >> 8) & 255) + d, (col & 255) + d);
	}

	/** Silhouette humaine (~12 px) bras écartés, jambes pendantes. */
	static void figure(int cx, int cy, int col) {
		// tête
		for (int y = -6; y <= -4; y++) for (int x = -1; x <= 1; x++) set(cx + x, cy + y, col);
		// tronc
		for (int y = -3; y <= 2; y++) for (int x = -1; x <= 1; x++) set(cx + x, cy + y, col);
		// bras écartés vers le haut
		for (int k = 0; k <= 4; k++) { set(cx - 2 - k, cy - 2 - k / 2, col); set(cx + 2 + k, cy - 2 - k / 2, col); }
		// jambes pendantes écartées
		for (int k = 0; k <= 4; k++) { set(cx - 1 - k / 2, cy + 3 + k, col); set(cx + 1 + k / 2, cy + 3 + k, col); }
	}

	/** Contour lumineux : silhouette dessinée décalée d'un pixel dans les 4 directions. */
	static void outline(int cx, int cy) {
		for (int[] o : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
			figure(cx + o[0], cy + o[1], 0xFFFFC8FF);
		}
	}

	static void halo(int cx, int cy) {
		for (int y = -9; y <= 9; y++) {
			for (int x = -8; x <= 8; x++) {
				double d = Math.sqrt(x * x / 64.0 + y * y / 81.0);
				if (d < 1.0) blend(cx + x, cy + y, 0xFFC070FF, 0.3 * (1 - d));
			}
		}
		for (int i = 0; i < 360; i += 3) {
			double a = Math.toRadians(i);
			blend((int) Math.round(cx + Math.cos(a) * 7), (int) Math.round(cy + Math.sin(a) * 8.5), 0xFFE9B0FF, 0.35);
		}
	}

	static void chevron(int cx, int cy) {
		for (int row = 0; row < 2; row++) {
			int y = cy + row * 3;
			for (int k = 0; k <= 3; k++) {
				blend(cx - k, y + k, 0xFFFFFFFF, 0.85);
				blend(cx + k, y + k, 0xFFFFFFFF, 0.85);
			}
		}
	}
}
