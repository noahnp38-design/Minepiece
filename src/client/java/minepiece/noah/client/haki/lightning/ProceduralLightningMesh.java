package minepiece.noah.client.haki.lightning;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import net.minecraft.world.phys.Vec3;

/**
 * Tracé procédural d'un éclair du Haki des Rois, en 3D : un tronc cassé en segments anguleux (subdivision du point milieu,
 * de moins en moins déviée), des ramifications qui s'écartent du tronc, et des ramifications secondaires. Chaque point a
 * sa largeur (le trait s'affine vers le bout, avec des variations) et sa distance le long du tracé (croissance). Les
 * points sont relatifs à l'origine de l'éclair : il peut ainsi suivre un poing ou un bras qui bouge.
 */
public final class ProceduralLightningMesh {
	/** Une ligne brisée : points, largeur en chaque point, abscisse de croissance (0 = origine, 1 = bout du tronc). */
	public record Polyline(Vec3[] points, float[] widths, float[] reveal) {}

	private final List<Polyline> lines = new ArrayList<>();

	public List<Polyline> lines() {
		return lines;
	}

	/**
	 * Construit le tracé de l'origine (0, 0, 0) jusqu'à axis. width : largeur au départ (blocs) ; branches : nombre de
	 * ramifications ; jag : dentelure (0.15 sage .. 0.35 très tourmenté).
	 */
	public static ProceduralLightningMesh build(Vec3 axis, float width, int branches, float jag, long seed) {
		ProceduralLightningMesh m = new ProceduralLightningMesh();
		Random r = new Random(seed);
		double len = axis.length();
		if (len < 0.05) {
			return m;
		}
		double step = Math.max(0.12, Math.min(1.1, len / 18.0));
		List<Vec3> trunk = path(r, Vec3.ZERO, axis, step, jag);
		m.add(trunk, width, 0.35F, 0.0F, 1.0F, r);
		Vec3 dir = axis.scale(1.0 / len);
		for (int b = 0; b < branches && trunk.size() > 3; b++) {
			int at = 1 + r.nextInt(Math.max(1, trunk.size() - 3));
			Vec3 start = trunk.get(at);
			float f0 = (float) at / (trunk.size() - 1);
			double rest = len * (1.0 - f0);
			if (rest < 0.25) {
				continue;
			}
			Vec3 bd = deviate(r, dir, 0.45 + r.nextDouble() * 0.6);
			double bl = rest * (0.3 + r.nextDouble() * 0.45);
			List<Vec3> branch = path(r, start, start.add(bd.scale(bl)), Math.max(0.1, step * 0.8), jag * 1.1F);
			float bw = width * (0.5F + 0.15F * r.nextFloat()) * (1.0F - 0.5F * f0);
			float span = (float) (bl / len);
			m.add(branch, bw, 0.25F, f0, f0 + span, r);
			if (branch.size() > 3 && r.nextFloat() < 0.55F) {
				int at2 = 1 + r.nextInt(branch.size() - 2);
				Vec3 s2 = branch.get(at2);
				double sl = bl * (0.3 + r.nextDouble() * 0.3);
				float g0 = f0 + span * at2 / (branch.size() - 1);
				m.add(path(r, s2, s2.add(deviate(r, bd, 0.5 + r.nextDouble() * 0.5).scale(sl)), Math.max(0.08, step * 0.6), jag * 1.2F),
						bw * 0.55F, 0.2F, g0, g0 + (float) (sl / len), r);
			}
		}
		return m;
	}

	private void add(List<Vec3> pts, float w0, float tip, float reveal0, float reveal1, Random r) {
		int n = pts.size();
		Vec3[] p = pts.toArray(new Vec3[0]);
		float[] w = new float[n], rv = new float[n];
		for (int i = 0; i < n; i++) {
			float f = n == 1 ? 0 : (float) i / (n - 1);
			w[i] = w0 * (1.0F - (1.0F - tip) * f) * (0.7F + 0.6F * r.nextFloat());
			rv[i] = reveal0 + (reveal1 - reveal0) * f;
		}
		w[n - 1] *= 0.4F;
		lines.add(new Polyline(p, w, rv));
	}

	/** Ligne brisée de a à b : subdivision du point milieu, déviation proportionnelle à la longueur du morceau. */
	private static List<Vec3> path(Random r, Vec3 a, Vec3 b, double step, float jag) {
		List<Vec3> out = new ArrayList<>();
		out.add(a);
		split(r, a, b, step, jag, out, 0);
		out.add(b);
		return out;
	}

	private static void split(Random r, Vec3 a, Vec3 b, double step, float jag, List<Vec3> out, int depth) {
		Vec3 d = b.subtract(a);
		double len = d.length();
		if (len <= step || depth > 7) {
			return;
		}
		Vec3 mid = a.add(d.scale(0.4 + r.nextDouble() * 0.2));
		Vec3 u = perpendicular(d.scale(1.0 / len), r);
		mid = mid.add(u.scale(len * jag * (r.nextDouble() * 2.0 - 1.0)));
		split(r, a, mid, step, jag, out, depth + 1);
		out.add(mid);
		split(r, mid, b, step, jag, out, depth + 1);
	}

	/** Vecteur unitaire perpendiculaire à d, d'orientation aléatoire. */
	private static Vec3 perpendicular(Vec3 d, Random r) {
		Vec3 any = Math.abs(d.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
		Vec3 a = d.cross(any).normalize(), b = d.cross(a).normalize();
		double t = r.nextDouble() * Math.PI * 2;
		return a.scale(Math.cos(t)).add(b.scale(Math.sin(t)));
	}

	/** d tourné d'un angle (radians) dans une direction aléatoire. */
	static Vec3 deviate(Random r, Vec3 d, double angle) {
		Vec3 u = perpendicular(d, r);
		return d.scale(Math.cos(angle)).add(u.scale(Math.sin(angle))).normalize();
	}
}
