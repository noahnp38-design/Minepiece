import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Convertit un modèle Bb (groupes imbriqués, rotations quelconques) en modèle d'objet Minecraft : chaque cube reçoit la
 * transformation complète de ses groupes, exprimée par UNE rotation x/y/z (ordre ZYX, comme Blockbench) autour de son
 * centre. Les UV sont ramenées à l'échelle 0..16 des modèles d'objet.
 */
public final class ItemModel {
	private ItemModel() {}

	public static void write(Bb.Model m, Path out, String texture) throws Exception {
		StringBuilder sb = new StringBuilder();
		sb.append("{\n  \"textures\": {\"0\": \"").append(texture).append("\", \"particle\": \"").append(texture).append("\"},\n");
		sb.append("  \"display\": {\n");
		// Fruit d'environ 9 x 21 pixels (couronne comprise) : on le réduit et on le recentre selon le contexte.
		sb.append("    \"ground\": {\"rotation\": [0, 0, 0], \"translation\": [0, 1.5, 0], \"scale\": [0.42, 0.42, 0.42]},\n");
		sb.append("    \"fixed\": {\"rotation\": [0, 180, 0], \"translation\": [0, -1.5, 0], \"scale\": [0.62, 0.62, 0.62]},\n");
		sb.append("    \"gui\": {\"rotation\": [20, 210, 0], \"translation\": [0, -1.5, 0], \"scale\": [0.58, 0.58, 0.58]},\n");
		sb.append("    \"thirdperson_righthand\": {\"rotation\": [0, -30, 0], \"translation\": [0, 1.5, 1], \"scale\": [0.4, 0.4, 0.4]},\n");
		sb.append("    \"thirdperson_lefthand\": {\"rotation\": [0, 30, 0], \"translation\": [0, 1.5, 1], \"scale\": [0.4, 0.4, 0.4]},\n");
		sb.append("    \"firstperson_righthand\": {\"rotation\": [0, -40, 0], \"translation\": [1.5, -2.2, -1], \"scale\": [0.22, 0.22, 0.22]},\n");
		sb.append("    \"firstperson_lefthand\": {\"rotation\": [0, 40, 0], \"translation\": [-1.5, -2.2, -1], \"scale\": [0.22, 0.22, 0.22]},\n");
		sb.append("    \"head\": {\"rotation\": [0, 180, 0], \"translation\": [0, 13, 7], \"scale\": [0.8, 0.8, 0.8]}\n");
		sb.append("  },\n  \"elements\": [\n");
		List<String> els = new ArrayList<>();
		walk(m, m.root, Render.ident(), els);
		sb.append(String.join(",\n", els));
		sb.append("\n  ]\n}\n");
		Files.writeString(out, sb.toString(), StandardCharsets.UTF_8);
	}

	private static void walk(Bb.Model m, Bb.Group g, double[] parent, List<String> out) {
		double[] o = g.origin;
		double[] mat = Render.mul(parent, Render.mul(Render.tr(o[0], o[1], o[2]), Render.mul(Render.rzyx(g.rot[0], g.rot[1], g.rot[2]), Render.tr(-o[0], -o[1], -o[2]))));
		for (Object ch : g.children) {
			if (ch instanceof Bb.Group c) {
				walk(m, c, mat, out);
				continue;
			}
			Bb.Cube c = (Bb.Cube) ch;
			double[] co = c.origin;
			double[] cm = Render.mul(mat, Render.mul(Render.tr(co[0], co[1], co[2]), Render.mul(Render.rzyx(c.rot[0], c.rot[1], c.rot[2]), Render.tr(-co[0], -co[1], -co[2]))));
			double[] ctr = {(c.from[0] + c.to[0]) / 2, (c.from[1] + c.to[1]) / 2, (c.from[2] + c.to[2]) / 2};
			double[] wc = Render.apply(cm, ctr[0], ctr[1], ctr[2]);
			double[] e = euler(cm);
			double hx = c.sx() / 2 + c.inflate, hy = c.sy() / 2 + c.inflate, hz = c.sz() / 2 + c.inflate;
			StringBuilder f = new StringBuilder();
			for (int i = 0; i < 6; i++) {
				Bb.Face fc = c.faces[i];
				if (fc == null) continue;
				if (f.length() > 0) f.append(", ");
				double k = 16.0 / m.texW, kv = 16.0 / m.texH;
				f.append(String.format(Locale.ROOT, "\"%s\": {\"uv\": [%s, %s, %s, %s], \"texture\": \"#0\"}", Bb.FACES[i],
						Bb.n(fc.u1 * k), Bb.n(fc.v1 * kv), Bb.n(fc.u2 * k), Bb.n(fc.v2 * kv)));
			}
			out.add(String.format(Locale.ROOT,
					"    {\"from\": [%s, %s, %s], \"to\": [%s, %s, %s], \"rotation\": {\"origin\": [%s, %s, %s], \"x\": %s, \"y\": %s, \"z\": %s}, \"faces\": {%s}}",
					Bb.n(wc[0] - hx), Bb.n(wc[1] - hy), Bb.n(wc[2] - hz), Bb.n(wc[0] + hx), Bb.n(wc[1] + hy), Bb.n(wc[2] + hz),
					Bb.n(wc[0]), Bb.n(wc[1]), Bb.n(wc[2]), Bb.n(e[0]), Bb.n(e[1]), Bb.n(e[2]), f));
		}
	}

	/** Angles (degrés) tels que R = Rz(z) * Ry(y) * Rx(x) pour la partie rotation de la matrice. */
	static double[] euler(double[] m) {
		double r00 = m[0], r10 = m[4], r20 = m[8], r21 = m[9], r22 = m[10];
		double y = Math.asin(Math.max(-1, Math.min(1, -r20)));
		double x, z;
		if (Math.abs(Math.cos(y)) > 1e-6) {
			x = Math.atan2(r21, r22);
			z = Math.atan2(r10, r00);
		} else {
			x = Math.atan2(-m[6], m[5]);
			z = 0;
		}
		return new double[] {Math.toDegrees(x), Math.toDegrees(y), Math.toDegrees(z)};
	}
}
