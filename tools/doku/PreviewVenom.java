package minepiece.noah.client.doku;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;

/**
 * Aperçu hors jeu du Venom Demon (même code que le jeu : VenomBody + VenomShape, mêmes passes de rendu : corps texturé,
 * puis crâne / dents / ailes / contour) : petit rendu logiciel (z-buffer, texture, couleurs par sommet) sur fond de ciel
 * et d'herbe, avec un joueur pour l'échelle. Planche de plusieurs vues.
 * Compilation (depuis la racine du projet) :
 *   javac -encoding UTF-8 -d build/tools-doku src/client/java/minepiece/noah/client/doku/VenomBody.java src/client/java/minepiece/noah/client/doku/VenomShape.java tools/doku/PreviewVenom.java
 *   java -cp build/tools-doku minepiece.noah.client.doku.PreviewVenom tools/doku/previews/venom_planche.png
 */
public final class PreviewVenom {
	static final int W = 560, H = 560;
	static BufferedImage tex;

	public static void main(String[] args) throws Exception {
		String out = args.length > 0 ? args[0] : "tools/doku/previews/venom_planche.png";
		if (args.length > 1 && args[1].equals("hydres")) {
			hydras(out);
			return;
		}
		// (le corps n'a plus de texture : tout est en couleurs par sommet, comme le visage)
		VenomBody body = new VenomBody(), faceGrid = VenomShape.faceGrid();
		VenomShape.Anim idle = VenomShape.anim(VenomShape.NONE, 999, 300, 300);
		VenomShape.Anim roar = VenomShape.anim(VenomShape.NONE, 999, 20, 320);
		VenomShape.Anim punch = VenomShape.anim(VenomShape.THROW, 6, 300, 340);
		VenomShape.Anim slam = VenomShape.anim(VenomShape.HYDRA_GO, 6, 300, 360);
		Object[][] views = {
				{"repos de face", idle, new float[] {2.5F, 7.0F, 21}, new float[] {0, 6.0F, -1.5F}},
				{"repos 3/4", idle, new float[] {11, 7.5F, 17}, new float[] {0, 6.0F, -1.5F}},
				{"visage", idle, new float[] {0.8F, 9.2F, 4.2F}, new float[] {0, 8.8F, -0.6F}},
				{"profil", idle, new float[] {21, 7, -1}, new float[] {0, 6.0F, -1.5F}},
				{"dos 3/4", idle, new float[] {-11, 8.5F, -18}, new float[] {0, 6.5F, -1.8F}},
				{"rugissement", roar, new float[] {3, 7.5F, 21}, new float[] {0, 6.8F, -1.5F}},
				{"coup de poing", punch, new float[] {12, 6.0F, 15}, new float[] {0, 5.5F, 0}},
				{"mains levées (Hydra)", slam, new float[] {4, 8.0F, 22}, new float[] {0, 7.0F, -1.5F}}};
		int cols = 4, rows = (views.length + cols - 1) / cols;
		BufferedImage sheet = new BufferedImage(W * cols, H * rows, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = sheet.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		VenomBody.Mesh mesh = new VenomBody.Mesh();
		VenomShape.Anim built = null;
		for (int v = 0; v < views.length; v++) {
			VenomShape.Anim an = (VenomShape.Anim) views[v][1];
			if (an != built) {
				long t0 = System.nanoTime();
				VenomShape.build(body, faceGrid, an, VenomShape.FULL, mesh);
				System.out.printf("%s : %d sommets, %d quads, champ %.1f ms, total %.1f ms%n", views[v][0], mesh.verts, mesh.quadCount, mesh.buildMs,
						(System.nanoTime() - t0) / 1.0E6);
				built = an;
			}
			BufferedImage img = render(mesh, an.time, (float[]) views[v][2], (float[]) views[v][3]);
			g.drawImage(img, (v % cols) * W, (v / cols) * H, null);
			g.setColor(Color.WHITE);
			g.setFont(new Font("SansSerif", Font.BOLD, 18));
			g.drawString((String) views[v][0], (v % cols) * W + 10, (v / cols) * H + 24);
		}
		g.dispose();
		File f = new File(out);
		f.getParentFile().mkdirs();
		ImageIO.write(sheet, "png", f);
		System.out.println("écrit : " + f);
	}

	// caméra : axes droite / haut / avant
	static float rx, ry, rz, ux, uy, uz, fx, fy, fz, focal;
	static int[] px;
	static float[] zb;

	static BufferedImage render(VenomBody.Mesh m, float time, float[] eye, float[] target) {
		BufferedImage img = begin(eye, target, true);
		// démon : mêmes passes que dans le jeu
		draw(m, new float[] {-eye[0], -eye[1], -eye[2]}, new float[] {1, 0, 0}, new float[] {0, 1, 0}, new float[] {0, 0, 1}, 1, VenomShape.RED, time);
		img.setRGB(0, 0, W, H, px, 0, W);
		return img;
	}

	/** Dessine un maillage (repère : origine relative à la caméra, axes, échelle), mêmes passes que dans le jeu. */
	static void draw(VenomBody.Mesh m, float[] o, float[] X, float[] Y, float[] Z, float s, VenomShape.Paint pal, float time) {
		VenomShape.View view = new VenomShape.View();
		VenomShape.prepare(m, o, X, Y, Z, s, 1, 1, view, pal);
		VenomShape.emit(view, 0, time, true, (p, c, uv) -> quad(p, c, uv, false));
		VenomShape.emit(view, 1, time, true, (p, c, uv) -> quad(p, c, uv, false));
	}

	/** Planche des hydres (même style que le démon) : violettes puis rouges, gueule fermée / ouverte, avec le cou. */
	static void hydras(String out) throws Exception {
		VenomShape.Paint[] pals = {VenomShape.VIOLET, VenomShape.RED};
		String[] names = {"violette", "rouge (Venom Demon)"};
		BufferedImage sheet = new BufferedImage(W * 3, H * 2, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = sheet.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		long t0 = System.nanoTime();
		VenomBody.Mesh closed = HydraShape.head(0.6F), open = HydraShape.head(1.0F);
		System.out.printf("têtes : %d et %d sommets, %.1f ms%n", closed.verts, open.verts, (System.nanoTime() - t0) / 1.0E6);
		for (int r = 0; r < 2; r++) {
			Object[][] views = {{"de face", closed, new float[] {0.4F, 4.4F, 6.8F}}, {"gueule ouverte", open, new float[] {5.5F, 5.0F, 4.0F}},
					{"avec le cou", open, new float[] {9.0F, 4.0F, 9.0F}}};
			for (int v = 0; v < views.length; v++) {
				float[] eye = (float[]) views[v][2];
				// tête : attache du cou en (0, 5, 0), regarde vers l'avant et un peu vers le bas
				float[] head = {0, 5.0F, 0};
				float[] Z = norm(new float[] {0.15F, -0.25F, 1});
				float[] X = norm(cross(new float[] {0, 1, 0}, Z));
				float[] Y = cross(Z, X);
				float sc = 2.0F;
				BufferedImage img = begin(eye, add(head, Z[0] * 1.6F, Z[1] * 1.6F, Z[2] * 1.6F), false);
				draw((VenomBody.Mesh) views[v][1], new float[] {head[0] - eye[0], head[1] - eye[1], head[2] - eye[2]}, X, Y, Z, sc, pals[r], 300);
				if (v == 2) {
					// cou : du sol derrière (0, 0, -6) jusqu'à l'attache de la tête
					VenomBody.Mesh neck = new VenomBody.Mesh();
					int n = 24;
					float[][] pts = new float[n][];
					float[] rad = new float[n];
					for (int i = 0; i < n; i++) {
						float t = i / (n - 1.0F), u = 1 - t;
						float[] a = {0, 0.5F, -6}, b = {0, 7.0F, -5}, c = {0, 7.0F, -2.5F}, d = head;
						float[] q = new float[3];
						for (int k = 0; k < 3; k++) {
							q[k] = a[k] * u * u * u + b[k] * 3 * u * u * t + c[k] * 3 * u * t * t + d[k] * t * t * t - eye[k];
						}
						q[0] += 0.5F * (float) Math.sin(t * 7);
						pts[i] = q;
						rad[i] = sc * (0.1F + 0.36F * VenomBody.smooth(0.05F, 0.4F, t));
					}
					HydraShape.neck(neck, pts, rad, 300, 1, Y);
					draw(neck, new float[] {0, 0, 0}, new float[] {1, 0, 0}, new float[] {0, 1, 0}, new float[] {0, 0, 1}, 1, pals[r], 300);
				}
				img.setRGB(0, 0, W, H, px, 0, W);
				g.drawImage(img, v * W, r * H, null);
				g.setColor(Color.WHITE);
				g.setFont(new Font("SansSerif", Font.BOLD, 20));
				g.drawString("Hydre " + names[r] + " (" + views[v][0] + ")", v * W + 10, r * H + 26);
			}
		}
		g.dispose();
		File f = new File(out);
		f.getParentFile().mkdirs();
		ImageIO.write(sheet, "png", f);
		System.out.println("écrit : " + f);
	}

	static float[] norm(float[] a) {
		float l = (float) Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
		return new float[] {a[0] / l, a[1] / l, a[2] / l};
	}

	static float[] cross(float[] a, float[] b) {
		return new float[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
	}

	static float[] add(float[] a, float x, float y, float z) {
		return new float[] {a[0] + x, a[1] + y, a[2] + z};
	}

	/** Prépare l'image : caméra, ciel, sol d'herbe (et flaque), joueur pour l'échelle. */
	static BufferedImage begin(float[] eye, float[] target, boolean pool) {
		fx = target[0] - eye[0];
		fy = target[1] - eye[1];
		fz = target[2] - eye[2];
		float l = (float) Math.sqrt(fx * fx + fy * fy + fz * fz);
		fx /= l;
		fy /= l;
		fz /= l;
		rx = -fz;
		ry = 0;
		rz = fx;
		l = (float) Math.sqrt(rx * rx + rz * rz);
		rx /= l;
		rz /= l;
		ux = ry * fz - rz * fy;
		uy = rz * fx - rx * fz;
		uz = rx * fy - ry * fx;
		focal = (W / 2.0F) / (float) Math.tan(Math.toRadians(35));
		BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
		zb = new float[W * H];
		px = new int[W * H];
		// fond : ciel, sol d'herbe en damier (blocs), flaque de venin
		for (int y = 0; y < H; y++) {
			for (int x = 0; x < W; x++) {
				float sx = (x - W / 2.0F) / focal, sy = -(y - H / 2.0F) / focal;
				float dx = fx + rx * sx + ux * sy, dy = fy + ry * sx + uy * sy, dz = fz + rz * sx + uz * sy;
				int c;
				if (dy < -1.0E-4F) {
					float t = -eye[1] / dy;
					float gx = eye[0] + dx * t, gz = eye[2] + dz * t;
					boolean odd = (((int) Math.floor(gx) + (int) Math.floor(gz)) & 1) == 1;
					c = odd ? 0x5C9A3A : 0x67A743;
					if (pool && Math.hypot(gx, gz + 1.0) < 5.0) {
						c = VenomShape.mix(0x3A0A30, 0x5A1446, 0.5F + 0.5F * (float) Math.sin(gx * 2 + gz * 3));
					}
					zb[y * W + x] = t * (dx * fx + dy * fy + dz * fz);
				} else {
					c = VenomShape.mix(0xA8C6F0, 0x6E94D8, Math.min(1, dy * 3));
					zb[y * W + x] = Float.MAX_VALUE;
				}
				px[y * W + x] = c;
			}
		}
		// joueur (pour l'échelle) : boîte 0,6 x 1,8 x 0,6 blocs
		float[] cam = eye;
		box(cam, -0.3F, 0, -0.3F, 0.3F, 1.8F, 0.3F, 0x3AA8C8);
		// démon : mêmes passes que dans le jeu
		return img;
	}

	static final float[] SX = new float[4], SY = new float[4], SZ = new float[4];

	static void quad(float[] p, int[] c, float[] uv, boolean textured) {
		for (int j = 0; j < 4; j++) {
			float qx = p[j * 3], qy = p[j * 3 + 1], qz = p[j * 3 + 2];
			float cz = qx * fx + qy * fy + qz * fz;
			SZ[j] = cz;
			SX[j] = W / 2.0F + (qx * rx + qy * ry + qz * rz) / cz * focal;
			SY[j] = H / 2.0F - (qx * ux + qy * uy + qz * uz) / cz * focal;
		}
		tri(0, 1, 2, c, uv, textured);
		tri(0, 2, 3, c, uv, textured);
	}

	static void tri(int a, int b, int c, int[] col, float[] uv, boolean textured) {
		if (SZ[a] < 0.1F || SZ[b] < 0.1F || SZ[c] < 0.1F) {
			return;
		}
		float x0 = SX[a], y0 = SY[a], x1 = SX[b], y1 = SY[b], x2 = SX[c], y2 = SY[c];
		float area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0);
		if (Math.abs(area) < 1.0E-6F) {
			return;
		}
		int minx = Math.max(0, (int) Math.floor(Math.min(x0, Math.min(x1, x2)))), maxx = Math.min(W - 1, (int) Math.ceil(Math.max(x0, Math.max(x1, x2))));
		int miny = Math.max(0, (int) Math.floor(Math.min(y0, Math.min(y1, y2)))), maxy = Math.min(H - 1, (int) Math.ceil(Math.max(y0, Math.max(y1, y2))));
		for (int y = miny; y <= maxy; y++) {
			for (int x = minx; x <= maxx; x++) {
				float pxc = x + 0.5F, pyc = y + 0.5F;
				float w0 = ((x1 - pxc) * (y2 - pyc) - (x2 - pxc) * (y1 - pyc)) / area;
				float w1 = ((x2 - pxc) * (y0 - pyc) - (x0 - pxc) * (y2 - pyc)) / area;
				float w2 = 1 - w0 - w1;
				if (w0 < 0 || w1 < 0 || w2 < 0) {
					continue;
				}
				float z = w0 * SZ[a] + w1 * SZ[b] + w2 * SZ[c];
				int at = y * W + x;
				if (z >= zb[at]) {
					continue;
				}
				zb[at] = z;
				int ca = col[a], cb = col[b], cc = col[c];
				float r = w0 * (ca >> 16 & 255) + w1 * (cb >> 16 & 255) + w2 * (cc >> 16 & 255);
				float gg = w0 * (ca >> 8 & 255) + w1 * (cb >> 8 & 255) + w2 * (cc >> 8 & 255);
				float bb = w0 * (ca & 255) + w1 * (cb & 255) + w2 * (cc & 255);
				if (textured) {
					float u = w0 * uv[a * 2] + w1 * uv[b * 2] + w2 * uv[c * 2], v = w0 * uv[a * 2 + 1] + w1 * uv[b * 2 + 1] + w2 * uv[c * 2 + 1];
					int tx = Math.floorMod((int) Math.floor(u * tex.getWidth()), tex.getWidth()), ty = Math.floorMod((int) Math.floor(v * tex.getHeight()), tex.getHeight());
					int t = tex.getRGB(tx, ty);
					r = r * (t >> 16 & 255) / 255;
					gg = gg * (t >> 8 & 255) / 255;
					bb = bb * (t & 255) / 255;
				}
				px[at] = Math.min(255, (int) r) << 16 | Math.min(255, (int) gg) << 8 | Math.min(255, (int) bb);
			}
		}
	}

	static void box(float[] eye, float x0, float y0, float z0, float x1, float y1, float z1, int color) {
		int[][] faces = {{0, 1, 3, 2}, {4, 5, 7, 6}, {0, 1, 5, 4}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 3, 7, 5}};
		float[][] c = new float[8][];
		for (int i = 0; i < 8; i++) {
			c[i] = new float[] {((i & 1) == 0 ? x0 : x1) - eye[0], ((i & 2) == 0 ? y0 : y1) - eye[1], ((i & 4) == 0 ? z0 : z1) - eye[2]};
		}
		for (int f = 0; f < 6; f++) {
			float[] p = new float[12];
			for (int j = 0; j < 4; j++) {
				System.arraycopy(c[faces[f][j]], 0, p, j * 3, 3);
			}
			int sh = VenomShape.scale(color, 0.6F + 0.08F * f);
			quad(p, new int[] {sh, sh, sh, sh}, new float[8], false);
		}
	}
}
