/*
 * Armes tenues (ACE de Roger, bisento de Barbe Blanche) : convertit un modèle Blockbench (format libre, rotations quelconques, UV par face)
 * en données lues par le jeu.
 *
 *   java tools/MakeAce.java [modele.bbmodel] [nom] [regex des pièces à repérer]   (depuis la racine du projet)
 *     ACE     : java tools/MakeAce.java tools/ace/ACE_Roger_Lame_Sabre.bbmodel ace
 *     bisento : java tools/MakeAce.java tools/bisento/Bisento_Barbe_Blanche_Lame_Fidele.bbmodel bisento
 *
 * Produit :
 *   - src/client/resources/assets/minepiece/textures/entity/<nom>.png  texture (extraite du .bbmodel)
 *   - src/client/resources/assets/minepiece/models/entity/<nom>.quads  faces texturées, coordonnées Blockbench
 *   - tools/<nom>/apercu_<nom>.png                                       aperçu (vue de côté) pour vérifier la conversion
 *
 * Format des .quads (big-endian) : int nombre de faces ; puis par face : normale (3 float),
 * 4 sommets (x, y, z, u, v) dans l'ordre haut-gauche, bas-gauche, bas-droit, haut-droit ; u, v entre 0 et 1.
 * Le placement dans la main (échelle, orientation, prise) se règle dans la couche de rendu (AceLayer.java, BisentoLayer.java), pas ici.
 */
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.DataOutputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import javax.imageio.ImageIO;

public class MakeAce {
	static final Path ROOT = Path.of(System.getProperty("user.dir"));

	public static void main(String[] args) throws Exception {
		Path src = args.length > 0 ? Path.of(args[0]) : ROOT.resolve("tools/ace/ACE_Roger_Lame_Sabre.bbmodel");
		String nom = args.length > 1 ? args[1] : "ace";
		Path outTex = ROOT.resolve("src/client/resources/assets/minepiece/textures/entity/" + nom + ".png");
		Path outQuads = ROOT.resolve("src/client/resources/assets/minepiece/models/entity/" + nom + ".quads");
		Path outTools = ROOT.resolve("tools/" + nom);
		Files.createDirectories(outQuads.getParent());
		Files.createDirectories(outTools);

		@SuppressWarnings("unchecked")
		Map<String, Object> model = (Map<String, Object>) new Json(Files.readString(src, StandardCharsets.UTF_8)).value();
		Map<?, ?> res = (Map<?, ?>) model.get("resolution");
		double uvW = num(res.get("width")), uvH = num(res.get("height"));
		Map<?, ?> tex0 = (Map<?, ?>) ((List<?>) model.get("textures")).get(0);
		if (tex0.get("uv_width") != null) { uvW = num(tex0.get("uv_width")); uvH = num(tex0.get("uv_height")); }
		String source = (String) tex0.get("source");
		byte[] png = Base64.getDecoder().decode(source.substring(source.indexOf(',') + 1));
		BufferedImage tex = ImageIO.read(new ByteArrayInputStream(png));
		ImageIO.write(tex, "png", outTex.toFile());

		List<float[]> quads = new ArrayList<>();          // 3 normale + 4 x 5 sommets
		double[] min = {1e9, 1e9, 1e9}, max = {-1e9, -1e9, -1e9};
		for (Object eo : (List<?>) model.get("elements")) {
			Map<?, ?> e = (Map<?, ?>) eo;
			if (e.get("type") != null && !"cube".equals(e.get("type"))) continue;
			if (Boolean.FALSE.equals(e.get("visibility")) || Boolean.FALSE.equals(e.get("export"))) continue;
			double[] f = vec(e.get("from")), t = vec(e.get("to"));
			double infl = e.get("inflate") == null ? 0 : num(e.get("inflate"));
			for (int i = 0; i < 3; i++) { f[i] -= infl; t[i] += infl; }
			double[] o = e.get("origin") == null ? new double[3] : vec(e.get("origin"));
			double[] r = e.get("rotation") == null ? new double[3] : vec(e.get("rotation"));
			double[][] rot = rotZYX(Math.toRadians(r[0]), Math.toRadians(r[1]), Math.toRadians(r[2]));
			Map<?, ?> faces = (Map<?, ?>) e.get("faces");
			for (String name : new String[] {"north", "south", "east", "west", "up", "down"}) {
				Map<?, ?> fc = (Map<?, ?>) faces.get(name);
				if (fc == null || fc.get("texture") == null || fc.get("uv") == null) continue;
				double[] uv = vec(fc.get("uv"));
				int uvRot = fc.get("rotation") == null ? 0 : (int) num(fc.get("rotation"));
				double[][] c = corners(name, f, t);   // haut-gauche, haut-droit, bas-gauche, bas-droit (convention Minecraft)
				double[] n = normal(name);
				float[] q = new float[23];
				double[] nn = mulv(rot, n);
				q[0] = (float) nn[0]; q[1] = (float) nn[1]; q[2] = (float) nn[2];
				// UV des 4 coins dans le même ordre, avec rotation éventuelle de la face
				double[][] uvs = {{uv[0], uv[1]}, {uv[2], uv[1]}, {uv[0], uv[3]}, {uv[2], uv[3]}};
				int[] cyc = {0, 1, 3, 2};                                  // tour des coins dans le sens horaire
				double[][] ruv = new double[4][];
				for (int k = 0; k < 4; k++) ruv[cyc[k]] = uvs[cyc[(k + uvRot / 90) % 4]];
				int[] order = {0, 2, 3, 1};                               // HG, BG, BD, HD
				for (int k = 0; k < 4; k++) {
					double[] p = c[order[k]];
					double[] d = {p[0] - o[0], p[1] - o[1], p[2] - o[2]};
					double[] w = mulv(rot, d);
					int b = 3 + k * 5;
					for (int i = 0; i < 3; i++) {
						q[b + i] = (float) (w[i] + o[i]);
						min[i] = Math.min(min[i], q[b + i]);
						max[i] = Math.max(max[i], q[b + i]);
					}
					q[b + 3] = (float) (ruv[order[k]][0] / uvW);
					q[b + 4] = (float) (ruv[order[k]][1] / uvH);
				}
				quads.add(q);
			}
		}
		try (DataOutputStream out = new DataOutputStream(new FileOutputStream(outQuads.toFile()))) {
			out.writeInt(quads.size());
			for (float[] q : quads) for (float v : q) out.writeFloat(v);
		}
		ImageIO.write(preview(quads, tex, min, max), "png", outTools.resolve("apercu_" + nom + ".png").toFile());
		System.out.printf(Locale.ROOT, "faces %d  bornes x %.2f..%.2f  y %.2f..%.2f  z %.2f..%.2f%n",
				quads.size(), min[0], max[0], min[1], max[1], min[2], max[2]);
		// repères utiles pour régler la prise
		for (Object eo : (List<?>) model.get("elements")) {
			Map<?, ?> e = (Map<?, ?>) eo;
			String nm = String.valueOf(e.get("name"));
			boolean mark = args.length > 2 ? nm.toLowerCase().matches(args[2])
					: (nm.startsWith("Noyau") || nm.startsWith("Coque de garde") || nm.startsWith("Pointe du pommeau"));
			if (mark) {
				double[] f = vec(e.get("from")), t = vec(e.get("to"));
				System.out.printf(Locale.ROOT, "%s : x %.2f..%.2f  y %.2f..%.2f  z %.2f..%.2f%n", nm, f[0], t[0], f[1], t[1], f[2], t[2]);
			}
		}
	}

	/** Coins d'une face (haut-gauche, haut-droit, bas-gauche, bas-droit) vus de l'extérieur, comme dans les modèles Minecraft. */
	static double[][] corners(String face, double[] f, double[] t) {
		return switch (face) {
			case "north" -> new double[][] {{t[0], t[1], f[2]}, {f[0], t[1], f[2]}, {t[0], f[1], f[2]}, {f[0], f[1], f[2]}};
			case "south" -> new double[][] {{f[0], t[1], t[2]}, {t[0], t[1], t[2]}, {f[0], f[1], t[2]}, {t[0], f[1], t[2]}};
			case "east" -> new double[][] {{t[0], t[1], t[2]}, {t[0], t[1], f[2]}, {t[0], f[1], t[2]}, {t[0], f[1], f[2]}};
			case "west" -> new double[][] {{f[0], t[1], f[2]}, {f[0], t[1], t[2]}, {f[0], f[1], f[2]}, {f[0], f[1], t[2]}};
			case "up" -> new double[][] {{f[0], t[1], f[2]}, {t[0], t[1], f[2]}, {f[0], t[1], t[2]}, {t[0], t[1], t[2]}};
			default -> new double[][] {{f[0], f[1], t[2]}, {t[0], f[1], t[2]}, {f[0], f[1], f[2]}, {t[0], f[1], f[2]}};
		};
	}

	static double[] normal(String face) {
		return switch (face) {
			case "north" -> new double[] {0, 0, -1};
			case "south" -> new double[] {0, 0, 1};
			case "east" -> new double[] {1, 0, 0};
			case "west" -> new double[] {-1, 0, 0};
			case "up" -> new double[] {0, 1, 0};
			default -> new double[] {0, -1, 0};
		};
	}

	/** Rotation Blockbench (ordre d'Euler ZYX de three.js : Rz * Ry * Rx). */
	static double[][] rotZYX(double x, double y, double z) {
		double[][] X = {{1, 0, 0}, {0, Math.cos(x), -Math.sin(x)}, {0, Math.sin(x), Math.cos(x)}};
		double[][] Y = {{Math.cos(y), 0, Math.sin(y)}, {0, 1, 0}, {-Math.sin(y), 0, Math.cos(y)}};
		double[][] Z = {{Math.cos(z), -Math.sin(z), 0}, {Math.sin(z), Math.cos(z), 0}, {0, 0, 1}};
		return mul(mul(Z, Y), X);
	}

	static double[][] mul(double[][] a, double[][] b) {
		double[][] m = new double[3][3];
		for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) for (int k = 0; k < 3; k++) m[i][j] += a[i][k] * b[k][j];
		return m;
	}

	static double[] mulv(double[][] m, double[] v) {
		return new double[] {m[0][0] * v[0] + m[0][1] * v[1] + m[0][2] * v[2], m[1][0] * v[0] + m[1][1] * v[1] + m[1][2] * v[2],
				m[2][0] * v[0] + m[2][1] * v[1] + m[2][2] * v[2]};
	}

	static double num(Object o) { return ((Number) o).doubleValue(); }

	static double[] vec(Object o) {
		List<?> l = (List<?>) o;
		double[] v = new double[l.size()];
		for (int i = 0; i < v.length; i++) v[i] = num(l.get(i));
		return v;
	}

	/** Vue de côté (caméra côté +z, y vers le haut) avec tampon de profondeur, pour comparer avec l'aperçu Blockbench. */
	static BufferedImage preview(List<float[]> quads, BufferedImage tex, double[] min, double[] max) {
		int W = 1800, H = 600;
		double scale = Math.min((W - 80) / (max[0] - min[0]), (H - 80) / (max[1] - min[1]));
		double cx = (min[0] + max[0]) / 2, cy = (min[1] + max[1]) / 2;
		int[] img = new int[W * H];
		Arrays.fill(img, 0x0e121c);
		double[] zb = new double[W * H];
		Arrays.fill(zb, -1e9);
		int TW = tex.getWidth(), TH = tex.getHeight();
		for (float[] q : quads) {
			if (q[2] <= 0) continue;                                   // faces tournées vers la caméra (+z)
			double shade = 0.7 + 0.3 * Math.max(0, q[2] * 0.8 + q[1] * 0.5);
			// sommets HG(0), BG(1), BD(2), HD(3) -> repère affine HG, HD, BG
			double[] A = pt(q, 0), B = pt(q, 3), C = pt(q, 1);
			double ax = W / 2.0 + (A[0] - cx) * scale, ay = H / 2.0 - (A[1] - cy) * scale;
			double ux = (B[0] - A[0]) * scale, uy = -(B[1] - A[1]) * scale, vx = (C[0] - A[0]) * scale, vy = -(C[1] - A[1]) * scale;
			double det = ux * vy - vx * uy;
			if (Math.abs(det) < 1e-9) continue;
			int x0 = (int) Math.max(0, Math.floor(Math.min(Math.min(ax, ax + ux), Math.min(ax + vx, ax + ux + vx))));
			int x1 = (int) Math.min(W, Math.ceil(Math.max(Math.max(ax, ax + ux), Math.max(ax + vx, ax + ux + vx))));
			int y0 = (int) Math.max(0, Math.floor(Math.min(Math.min(ay, ay + uy), Math.min(ay + vy, ay + uy + vy))));
			int y1 = (int) Math.min(H, Math.ceil(Math.max(Math.max(ay, ay + uy), Math.max(ay + vy, ay + uy + vy))));
			for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) {
				double rx = x + 0.5 - ax, ry = y + 0.5 - ay;
				double s = (vy * rx - vx * ry) / det, t = (-uy * rx + ux * ry) / det;
				if (s < 0 || s >= 1 || t < 0 || t >= 1) continue;
				double z = A[2] + s * (B[2] - A[2]) + t * (C[2] - A[2]);
				if (z <= zb[y * W + x]) continue;
				double u = q[6] + s * (q[21] - q[6]) + t * (q[11] - q[6]);
				double v = q[7] + s * (q[22] - q[7]) + t * (q[12] - q[7]);
				int col = tex.getRGB((int) Math.min(TW - 1, Math.max(0, u * TW)), (int) Math.min(TH - 1, Math.max(0, v * TH)));
				if ((col >>> 24) < 128) continue;
				zb[y * W + x] = z;
				int r = (int) (((col >> 16) & 255) * shade), g = (int) (((col >> 8) & 255) * shade), b = (int) ((col & 255) * shade);
				img[y * W + x] = (r << 16) | (g << 8) | b;
			}
		}
		BufferedImage out = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
		out.setRGB(0, 0, W, H, img, 0, W);
		return out;
	}

	static double[] pt(float[] q, int k) { int b = 3 + k * 5; return new double[] {q[b], q[b + 1], q[b + 2]}; }

	/** Lecteur JSON minimal (objets, tableaux, chaînes, nombres, booléens, null). */
	static final class Json {
		final String s; int i;
		Json(String s) { this.s = s; }
		Object value() {
			ws();
			char c = s.charAt(i);
			if (c == '{') { i++; Map<String, Object> m = new LinkedHashMap<>(); ws(); if (s.charAt(i) == '}') { i++; return m; }
				while (true) { ws(); String k = str(); ws(); i++; m.put(k, value()); ws(); if (s.charAt(i++) == '}') return m; } }
			if (c == '[') { i++; List<Object> l = new ArrayList<>(); ws(); if (s.charAt(i) == ']') { i++; return l; }
				while (true) { l.add(value()); ws(); if (s.charAt(i++) == ']') return l; } }
			if (c == '"') return str();
			if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
			if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
			if (s.startsWith("null", i)) { i += 4; return null; }
			int st = i;
			while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
			return Double.parseDouble(s.substring(st, i));
		}
		String str() {
			StringBuilder b = new StringBuilder();
			i++;
			while (true) {
				char c = s.charAt(i++);
				if (c == '"') return b.toString();
				if (c == '\\') {
					char e = s.charAt(i++);
					switch (e) {
						case 'n' -> b.append('\n'); case 't' -> b.append('\t'); case 'r' -> b.append('\r');
						case 'b' -> b.append('\b'); case 'f' -> b.append('\f');
						case 'u' -> { b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; }
						default -> b.append(e);
					}
				} else b.append(c);
			}
		}
		void ws() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }
	}
}
