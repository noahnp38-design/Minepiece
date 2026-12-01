import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

/**
 * Textures de la glace du Hie Hie no Mi (client/hie/HieMesh), dessinées ici (aucune image copiée) :
 *  - ice.png   : glace presque blanche (la teinte bleue vient des sommets), grain léger, fines fêlures blanches internes ;
 *  - gloss.png : reflets (passe translucide) : blanc grisé avec des éclats de givre et de fines traînées lumineuses.
 *
 *   java tools/MakeHieTextures.java src/client/resources/assets/minepiece/textures/fx/hie
 */
public class MakeHieTextures {
	public static void main(String[] a) throws Exception {
		File dir = new File(a[0]);
		dir.mkdirs();
		ImageIO.write(ice(), "png", new File(dir, "ice.png"));
		ImageIO.write(gloss(), "png", new File(dir, "gloss.png"));
		System.out.println("textures de glace écrites dans " + dir);
	}

	static final int N = 64;

	/** Bruit de valeur lissé, périodique sur N. */
	static double[][] noise(Random r, int cell) {
		int g = N / cell;
		double[][] grid = new double[g][g];
		for (int y = 0; y < g; y++) for (int x = 0; x < g; x++) grid[y][x] = r.nextDouble();
		double[][] out = new double[N][N];
		for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
			double fx = (double) x / cell, fy = (double) y / cell;
			int x0 = (int) fx, y0 = (int) fy;
			double tx = fx - x0, ty = fy - y0;
			tx = tx * tx * (3 - 2 * tx);
			ty = ty * ty * (3 - 2 * ty);
			double a = grid[y0 % g][x0 % g], b = grid[y0 % g][(x0 + 1) % g], c = grid[(y0 + 1) % g][x0 % g], d = grid[(y0 + 1) % g][(x0 + 1) % g];
			out[y][x] = (a * (1 - tx) + b * tx) * (1 - ty) + (c * (1 - tx) + d * tx) * ty;
		}
		return out;
	}

	static BufferedImage ice() {
		Random r = new Random(4242);
		double[][] n1 = noise(r, 16), n2 = noise(r, 8), n3 = noise(r, 4);
		double[][] v = new double[N][N];
		for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
			v[y][x] = 0.80 + 0.10 * n1[y][x] + 0.06 * n2[y][x] + 0.03 * n3[y][x];
		}
		// fêlures internes : segments brisés, blancs, qui s'estompent
		for (int k = 0; k < 9; k++) {
			double x = r.nextDouble() * N, y = r.nextDouble() * N;
			double ang = r.nextDouble() * Math.PI;
			int len = 10 + r.nextInt(26);
			for (int s = 0; s < len; s++) {
				if (r.nextInt(7) == 0) {
					ang += (r.nextDouble() - 0.5) * 1.2;
				}
				x += Math.cos(ang);
				y += Math.sin(ang);
				int px = Math.floorMod((int) x, N), py = Math.floorMod((int) y, N);
				double fade = 1.0 - Math.abs(s - len / 2.0) / (len / 2.0 + 1);
				v[py][px] = Math.min(1.0, v[py][px] + 0.18 * fade);
				v[Math.floorMod(py + 1, N)][px] = Math.min(1.0, v[Math.floorMod(py + 1, N)][px] + 0.06 * fade);
			}
		}
		BufferedImage img = new BufferedImage(N, N, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
			int l = (int) Math.round(Math.min(1.0, v[y][x]) * 255);
			int b = Math.min(255, l + 6);
			img.setRGB(x, y, 0xFF000000 | (l - 4) << 16 | l << 8 | b);
		}
		return img;
	}

	static BufferedImage gloss() {
		Random r = new Random(777);
		double[][] v = new double[N][N];
		// éclats de givre : points nets avec un halo doux
		for (int k = 0; k < 26; k++) {
			double cx = r.nextDouble() * N, cy = r.nextDouble() * N;
			double s = 0.6 + r.nextDouble() * 1.6;
			double peak = 0.5 + r.nextDouble() * 0.5;
			for (int dy = -5; dy <= 5; dy++) for (int dx = -5; dx <= 5; dx++) {
				double d = Math.sqrt(dx * dx + dy * dy);
				double val = peak * Math.exp(-d * d / (s * s)) + (dx == 0 || dy == 0 ? 0.25 * peak * Math.exp(-d / (s * 1.5)) : 0);
				int px = Math.floorMod((int) cx + dx, N), py = Math.floorMod((int) cy + dy, N);
				v[py][px] = Math.min(1.0, v[py][px] + val);
			}
		}
		// fines traînées lumineuses (reflets sur les arêtes)
		for (int k = 0; k < 6; k++) {
			double x = r.nextDouble() * N, y = r.nextDouble() * N, ang = r.nextDouble() * Math.PI;
			for (int s = 0; s < 22; s++) {
				x += Math.cos(ang);
				y += Math.sin(ang);
				int px = Math.floorMod((int) x, N), py = Math.floorMod((int) y, N);
				v[py][px] = Math.min(1.0, v[py][px] + 0.22 * Math.sin(Math.PI * s / 22.0));
			}
		}
		BufferedImage img = new BufferedImage(N, N, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
			double base = 0.82;   // fond clair : la passe des reflets est translucide (elle ne doit jamais assombrir la glace)
			int l = (int) Math.round(Math.min(1.0, base + 0.18 * v[y][x]) * 255);
			img.setRGB(x, y, 0xFF000000 | l << 16 | l << 8 | l);
		}
		return img;
	}
}
