import java.awt.image.BufferedImage;
import java.util.*;

/**
 * Rendu logiciel (tampon de profondeur, texture au plus proche voisin, ombrage simple) d'un modèle Bb : sert aux
 * aperçus PNG des VRAIS modèles (mêmes cubes, mêmes UV, mêmes animations que dans le jeu) et à l'icône du fruit.
 */
public final class Render {
	/** Pose : os -> {rotX, rotY, rotZ, posX, posY, posZ, scale} (rotation effective en degrés, ajoutée à celle de l'os). */
	public static final class Pose {
		public final Map<String, double[]> bones = new HashMap<>();

		public double[] get(String b) {
			return bones.computeIfAbsent(b, k -> new double[] {0, 0, 0, 0, 0, 0, 1});
		}

		public Pose rot(String b, double x, double y, double z) {
			double[] v = get(b);
			v[0] += x; v[1] += y; v[2] += z;
			return this;
		}

		/** Ajoute une animation du modèle échantillonnée à t (poids w). */
		public Pose anim(Bb.Model m, String name, double t, double w) {
			Bb.Anim a = m.findAnim(name);
			if (a == null) throw new IllegalArgumentException("animation inconnue " + name);
			double tt = a.loop.equals("loop") && a.length > 0 ? t % a.length : Math.min(t, a.length);
			for (String b : a.bones.keySet()) {
				double[] r = a.sample(b, "rotation", tt);
				double[] p = a.sample(b, "position", tt);
				double[] s = a.sample(b, "scale", tt);
				double[] v = get(b);
				if (r != null) { v[0] += r[0] * w; v[1] += r[1] * w; v[2] += r[2] * w; }
				if (p != null) { v[3] += p[0] * w; v[4] += p[1] * w; v[5] += p[2] * w; }
				if (s != null) { v[6] *= 1 + (s[0] - 1) * w; }
			}
			return this;
		}
	}

	public static final class View {
		public double yaw = 30, pitch = 20, roll = 0;
		public double scale = 4;          // pixels d'image par pixel de modèle
		public double cx, cy, cz;         // point du modèle au centre de l'image
		public int bg = 0x00000000;
		public boolean emissive = true;
		public double offX, offY;          // décalage du centre dans l'image (pixels)
	}

	// ------------------------------------------------------------------ matrices 4x4 (lignes)

	static double[] ident() { return new double[] {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1}; }

	static double[] mul(double[] a, double[] b) {
		double[] r = new double[16];
		for (int i = 0; i < 4; i++)
			for (int j = 0; j < 4; j++) {
				double s = 0;
				for (int k = 0; k < 4; k++) s += a[i * 4 + k] * b[k * 4 + j];
				r[i * 4 + j] = s;
			}
		return r;
	}

	static double[] tr(double x, double y, double z) {
		double[] m = ident();
		m[3] = x; m[7] = y; m[11] = z;
		return m;
	}

	static double[] sc(double s) {
		double[] m = ident();
		m[0] = s; m[5] = s; m[10] = s;
		return m;
	}

	static double[] rx(double d) {
		double a = Math.toRadians(d), c = Math.cos(a), s = Math.sin(a);
		return new double[] {1, 0, 0, 0, 0, c, -s, 0, 0, s, c, 0, 0, 0, 0, 1};
	}

	static double[] ry(double d) {
		double a = Math.toRadians(d), c = Math.cos(a), s = Math.sin(a);
		return new double[] {c, 0, s, 0, 0, 1, 0, 0, -s, 0, c, 0, 0, 0, 0, 1};
	}

	static double[] rz(double d) {
		double a = Math.toRadians(d), c = Math.cos(a), s = Math.sin(a);
		return new double[] {c, -s, 0, 0, s, c, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
	}

	/** Rotation Blockbench : R = Rz * Ry * Rx. */
	static double[] rzyx(double x, double y, double z) {
		return mul(rz(z), mul(ry(y), rx(x)));
	}

	static double[] apply(double[] m, double x, double y, double z) {
		return new double[] {m[0] * x + m[1] * y + m[2] * z + m[3], m[4] * x + m[5] * y + m[6] * z + m[7], m[8] * x + m[9] * y + m[10] * z + m[11]};
	}

	// ------------------------------------------------------------------ géométrie

	/** Quadrilatère prêt à dessiner : 4 sommets (modèle), UV, texture. */
	public record Quad(double[][] p, double[][] uv, BufferedImage tex, int texW, int texH, boolean bright) {}

	/** Coins d'une face (haut-gauche, haut-droit, bas-droit, bas-gauche vus de l'extérieur), même ordre que le moteur du jeu. */
	public static double[][] faceCorners(int f, double[] a, double[] b) {
		double x1 = a[0], y1 = a[1], z1 = a[2], x2 = b[0], y2 = b[1], z2 = b[2];
		return switch (f) {
			case 0 -> new double[][] {{x2, y2, z1}, {x1, y2, z1}, {x1, y1, z1}, {x2, y1, z1}};   // nord (-Z)
			case 1 -> new double[][] {{x2, y2, z2}, {x2, y2, z1}, {x2, y1, z1}, {x2, y1, z2}};   // est (+X)
			case 2 -> new double[][] {{x1, y2, z2}, {x2, y2, z2}, {x2, y1, z2}, {x1, y1, z2}};   // sud (+Z)
			case 3 -> new double[][] {{x1, y2, z1}, {x1, y2, z2}, {x1, y1, z2}, {x1, y1, z1}};   // ouest (-X)
			case 4 -> new double[][] {{x1, y2, z1}, {x2, y2, z1}, {x2, y2, z2}, {x1, y2, z2}};   // haut
			default -> new double[][] {{x1, y1, z2}, {x2, y1, z2}, {x2, y1, z1}, {x1, y1, z1}};  // bas
		};
	}

	public static List<Quad> quads(Bb.Model m, Pose pose) {
		List<Quad> out = new ArrayList<>();
		walk(m, m.root, ident(), pose, out);
		return out;
	}

	private static void walk(Bb.Model m, Bb.Group g, double[] parent, Pose pose, List<Quad> out) {
		double[] p = pose == null ? null : pose.bones.get(g.name);
		double rx = g.rot[0], ry = g.rot[1], rz = g.rot[2], px = 0, py = 0, pz = 0, s = 1;
		if (p != null) { rx += p[0]; ry += p[1]; rz += p[2]; px = p[3]; py = p[4]; pz = p[5]; s = p[6]; }
		double[] o = g.origin;
		double[] mat = mul(parent, mul(tr(o[0] + px, o[1] + py, o[2] + pz), mul(rzyx(rx, ry, rz), mul(sc(s), tr(-o[0], -o[1], -o[2])))));
		for (Object ch : g.children) {
			if (ch instanceof Bb.Group c) {
				walk(m, c, mat, pose, out);
			} else if (ch instanceof Bb.Cube c) {
				double[] co = c.origin;
				double[] cm = mul(mat, mul(tr(co[0], co[1], co[2]), mul(rzyx(c.rot[0], c.rot[1], c.rot[2]), tr(-co[0], -co[1], -co[2]))));
				double inf = c.inflate;
				double[] a = {c.from[0] - inf, c.from[1] - inf, c.from[2] - inf}, b = {c.to[0] + inf, c.to[1] + inf, c.to[2] + inf};
				for (int f = 0; f < 6; f++) {
					Bb.Face fc = c.faces[f];
					if (fc == null) continue;
					double[][] cs = faceCorners(f, a, b);
					double[][] pts = new double[4][];
					for (int i = 0; i < 4; i++) pts[i] = apply(cm, cs[i][0], cs[i][1], cs[i][2]);
					double[][] uv = {{fc.u1, fc.v1}, {fc.u2, fc.v1}, {fc.u2, fc.v2}, {fc.u1, fc.v2}};
					Bb.Tex t = m.textures.get(fc.tex);
					out.add(new Quad(pts, uv, t.img, m.texW, m.texH, true));
				}
			}
		}
	}

	// ------------------------------------------------------------------ rastérisation

	public static BufferedImage render(List<Quad> quads, int w, int h, View v) {
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		double[] zb = new double[w * h];
		Arrays.fill(zb, Double.NEGATIVE_INFINITY);
		for (int i = 0; i < w * h; i++) img.setRGB(i % w, i / w, v.bg);
		// vue : on tourne le modèle (lacet autour de Y, puis tangage autour de X) ; l'écran : x à droite, y en bas, z vers l'oeil
		double[] view = mul(rz(v.roll), mul(rx(-v.pitch), mul(ry(v.yaw), tr(-v.cx, -v.cy, -v.cz))));
		double[] light = norm(new double[] {-0.35, 0.75, 0.55});
		for (Quad q : quads) {
			double[][] s = new double[4][];
			for (int i = 0; i < 4; i++) {
				double[] p = apply(view, q.p()[i][0], q.p()[i][1], q.p()[i][2]);
				// la caméra regarde vers -Z du monde tourné : profondeur = -z (plus grand = plus proche si on prend z)
				s[i] = new double[] {w / 2.0 + v.offX + p[0] * v.scale, h / 2.0 + v.offY - p[1] * v.scale, p[2]};
			}
			double[] n = normal(q.p());
			double[] nv = rotOnly(view, n);
			double lambert = Math.abs(dot(nv, light));
			double shade = v.emissive ? 0.72 + 0.28 * lambert : 0.45 + 0.55 * lambert;
			tri(img, zb, w, h, s[0], s[1], s[2], q.uv()[0], q.uv()[1], q.uv()[2], q, shade);
			tri(img, zb, w, h, s[0], s[2], s[3], q.uv()[0], q.uv()[2], q.uv()[3], q, shade);
		}
		return img;
	}

	private static double[] rotOnly(double[] m, double[] n) {
		return norm(new double[] {m[0] * n[0] + m[1] * n[1] + m[2] * n[2], m[4] * n[0] + m[5] * n[1] + m[6] * n[2], m[8] * n[0] + m[9] * n[1] + m[10] * n[2]});
	}

	static double[] normal(double[][] p) {
		double[] a = sub(p[1], p[0]), b = sub(p[3], p[0]);
		double[] c = {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
		return norm(c);
	}

	static double[] sub(double[] a, double[] b) { return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]}; }
	static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }
	static double[] norm(double[] a) {
		double l = Math.sqrt(dot(a, a));
		return l < 1e-12 ? new double[] {0, 1, 0} : new double[] {a[0] / l, a[1] / l, a[2] / l};
	}

	private static void tri(BufferedImage img, double[] zb, int w, int h, double[] a, double[] b, double[] c,
			double[] ta, double[] tb, double[] tc, Quad q, double shade) {
		int minX = (int) Math.max(0, Math.floor(Math.min(a[0], Math.min(b[0], c[0]))));
		int maxX = (int) Math.min(w - 1, Math.ceil(Math.max(a[0], Math.max(b[0], c[0]))));
		int minY = (int) Math.max(0, Math.floor(Math.min(a[1], Math.min(b[1], c[1]))));
		int maxY = (int) Math.min(h - 1, Math.ceil(Math.max(a[1], Math.max(b[1], c[1]))));
		double area = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
		if (Math.abs(area) < 1e-9) return;
		for (int y = minY; y <= maxY; y++) {
			for (int x = minX; x <= maxX; x++) {
				double px = x + 0.5, py = y + 0.5;
				double w0 = ((b[0] - px) * (c[1] - py) - (b[1] - py) * (c[0] - px)) / area;
				double w1 = ((c[0] - px) * (a[1] - py) - (c[1] - py) * (a[0] - px)) / area;
				double w2 = 1 - w0 - w1;
				if (w0 < -1e-6 || w1 < -1e-6 || w2 < -1e-6) continue;
				double z = w0 * a[2] + w1 * b[2] + w2 * c[2];
				int idx = y * w + x;
				if (z <= zb[idx]) continue;
				double u = w0 * ta[0] + w1 * tb[0] + w2 * tc[0];
				double vv = w0 * ta[1] + w1 * tb[1] + w2 * tc[1];
				int tx = (int) Math.floor(u * q.tex().getWidth() / q.texW());
				int ty = (int) Math.floor(vv * q.tex().getHeight() / q.texH());
				tx = Math.max(0, Math.min(q.tex().getWidth() - 1, tx));
				ty = Math.max(0, Math.min(q.tex().getHeight() - 1, ty));
				int argb = q.tex().getRGB(tx, ty);
				if ((argb >>> 24) < 26) continue;
				zb[idx] = z;
				int r = (int) Math.min(255, ((argb >> 16) & 255) * shade);
				int g = (int) Math.min(255, ((argb >> 8) & 255) * shade);
				int bl = (int) Math.min(255, (argb & 255) * shade);
				img.setRGB(x, y, 0xFF000000 | r << 16 | g << 8 | bl);
			}
		}
	}

	/** Contour sombre d'un pixel autour de la silhouette (style des icônes du mod). */
	public static BufferedImage outline(BufferedImage src, int color) {
		int w = src.getWidth(), h = src.getHeight();
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < h; y++)
			for (int x = 0; x < w; x++) {
				int a = src.getRGB(x, y);
				if ((a >>> 24) > 0) { out.setRGB(x, y, a); continue; }
				boolean edge = false;
				for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
					int nx = x + d[0], ny = y + d[1];
					if (nx >= 0 && ny >= 0 && nx < w && ny < h && (src.getRGB(nx, ny) >>> 24) > 0) edge = true;
				}
				if (edge) out.setRGB(x, y, color);
			}
		return out;
	}

	/** Réduction d'image par moyenne (pour des aperçus lissés). */
	public static BufferedImage down(BufferedImage src, int f) {
		int w = src.getWidth() / f, h = src.getHeight() / f;
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < h; y++)
			for (int x = 0; x < w; x++) {
				long a = 0, r = 0, g = 0, b = 0;
				for (int j = 0; j < f; j++)
					for (int i = 0; i < f; i++) {
						int c = src.getRGB(x * f + i, y * f + j);
						int al = c >>> 24;
						a += al;
						r += ((c >> 16) & 255) * al;
						g += ((c >> 8) & 255) * al;
						b += (c & 255) * al;
					}
				if (a == 0) continue;
				out.setRGB(x, y, (int) (a / (f * f)) << 24 | (int) (r / a) << 16 | (int) (g / a) << 8 | (int) (b / a));
			}
		return out;
	}
}
