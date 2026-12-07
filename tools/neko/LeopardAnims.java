import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

/**
 * Animations Blockbench de la forme LÉOPARD (écrites dans neko_leopard.bbmodel, ouvrables et retouchables dans l'onglet
 * Animate de Blockbench) et leurs aperçus animés (GIF).
 *
 * Toutes les valeurs sont des rotations AJOUTÉES à la pose de repos (degrés effectifs). Repère Blockbench : le léopard
 * regarde -Z, sa droite est +X. Signes : patte pendante (épaule, bras, cuisse) rx + = vers l'avant ; partie tournée vers
 * l'avant (corps, poitrine, cou, tête) rx + = vers le haut, ry + = vers la gauche ; partie tournée vers l'arrière (bassin,
 * queue) rx + = vers le bas, ry + = vers la droite ; rz + = haut du corps penché à gauche ; oreille rx + = couchée.
 *
 * Pattes au sol : placées par cinématique inverse (chaque image : le point d'appui au bout des doigts suit une trajectoire
 * de pied, l'épaule ou la cuisse et le coude ou le genou sont résolus, la patte reste à plat). Les images clés sont
 * ensuite écrites os par os : Blockbench et le jeu n'ont qu'à les interpoler.
 *
 * Allures (cycle u de 0 à 1 ; le jeu fait avancer u avec la DISTANCE, d'une foulée par cycle : les pieds ne glissent pas) :
 *  - walk : pas latéral (arrière droite 0, avant droite 0,25, arrière gauche 0,5, avant gauche 0,75), foulée 1,4 bloc ;
 *  - run : trot (diagonales avant droite + arrière gauche, puis l'autre), avec un temps de suspension, 2,4 blocs ;
 *  - sprint : galop rotatoire (arrière gauche, arrière droite, avant droite, avant gauche), dos qui se plie et se détend,
 *    deux temps de suspension, 3,2 blocs.
 */
public class LeopardAnims extends MakeNekoLeopard {
	static final String[] TAIL = new String[12];

	static {
		for (int i = 0; i < TAIL.length; i++) TAIL[i] = String.format(Locale.ROOT, "tail_%02d", i + 1);
	}

	/** Foulées (blocs par cycle) et durées des cycles : les mêmes que dans le jeu (NekoView). */
	static final double STRIDE_WALK = 1.4, STRIDE_RUN = 2.4, STRIDE_SPRINT = 3.2;
	static final double LEN_WALK = 1.1, LEN_RUN = 0.6, LEN_SPRINT = 0.5;

	// ================================================================== cinématique (même calcul que Render.quads et le jeu)

	static final Map<String, Bb.Group> GPARENT = new HashMap<>();
	static final Map<String, Bb.Group> GROUPS = new HashMap<>();

	static void index(Bb.Group g) {
		GROUPS.put(g.name, g);
		for (Object o : g.children) {
			if (o instanceof Bb.Group c) {
				GPARENT.put(c.name, g);
				index(c);
			}
		}
	}

	static double[] localMat(Bb.Group g, Render.Pose pose) {
		double[] p = pose == null ? null : pose.bones.get(g.name);
		double rx = g.rot[0], ry = g.rot[1], rz = g.rot[2], px = 0, py = 0, pz = 0, s = 1;
		if (p != null) {
			rx += p[0];
			ry += p[1];
			rz += p[2];
			px = p[3];
			py = p[4];
			pz = p[5];
			s = p[6];
		}
		double[] o = g.origin;
		return Render.mul(Render.tr(o[0] + px, o[1] + py, o[2] + pz), Render.mul(Render.rzyx(rx, ry, rz), Render.mul(Render.sc(s), Render.tr(-o[0], -o[1], -o[2]))));
	}

	static double[] worldMat(Render.Pose pose, String bone) {
		ArrayDeque<Bb.Group> chain = new ArrayDeque<>();
		for (Bb.Group g = GROUPS.get(bone); g != null; g = GPARENT.get(g.name)) chain.addFirst(g);
		double[] mat = Render.ident();
		for (Bb.Group g : chain) mat = Render.mul(mat, localMat(g, pose));
		return mat;
	}

	static double[] pivot(Render.Pose pose, String bone) {
		double[] o = GROUPS.get(bone).origin;
		return Render.apply(worldMat(pose, bone), o[0], o[1], o[2]);
	}

	/** Tangage d'un os dans le monde (degrés, + = nez vers le haut). */
	static double pitch(Render.Pose pose, String bone) {
		double[] m = worldMat(pose, bone);
		return Math.toDegrees(Math.atan2(-m[6], m[10]));
	}

	static double[] rotX(double[] v, double deg) {
		double a = Math.toRadians(deg), c = Math.cos(a), s = Math.sin(a);
		return new double[] {v[0], c * v[1] - s * v[2], s * v[1] + c * v[2]};
	}

	static double[] add(double[] a, double[] b) {
		return new double[] {a[0] + b[0], a[1] + b[1], a[2] + b[2]};
	}

	static double[] sub(double[] a, double[] b) {
		return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]};
	}

	// ================================================================== pattes

	static String sd(int s, String name) {
		return (s > 0 ? "right_" : "left_") + name;
	}

	static final class Leg {
		final String key, shoulder, upper, lower, mid, end;
		final boolean front;
		/** Repos (repère de « root ») : point d'appui (bout des doigts), pivot de la patte, pivot du jarret (arrière). */
		double[] c0, p0, h0;
		/** Tangage au repos : patte, métatarse. */
		double end0, mid0;
		/** Dernière solution (départ de la suivante) : coude / genou. */
		double a, b;

		Leg(int s, boolean front) {
			this.front = front;
			key = sd(s, front ? "front" : "hind");
			shoulder = front ? sd(s, "shoulder") : null;
			upper = sd(s, front ? "upper_arm" : "thigh");
			lower = sd(s, front ? "forearm" : "shin");
			mid = front ? null : sd(s, "hind_foot");
			end = sd(s, front ? "front_paw" : "hind_toes");
		}
	}

	static final List<Leg> LEGS = new ArrayList<>();
	static double worstIk;

	/** Repos du modèle (après mise à niveau et pose au sol) : index des os et points d'appui des quatre pattes. */
	static void rest(Bb.Model m) {
		GPARENT.clear();
		GROUPS.clear();
		index(m.root);
		LEGS.clear();
		Render.Pose r = new Render.Pose();
		for (boolean front : new boolean[] {true, false}) {
			for (int s : new int[] {1, -1}) {
				Leg L = new Leg(s, front);
				double[] o = GROUPS.get(L.end).origin;
				double[] tip = front ? new double[] {o[0], o[1] - 3.75, o[2] - 5.5} : new double[] {o[0], o[1] - 1.25, o[2] - 4.5};
				L.c0 = Render.apply(worldMat(r, L.end), tip[0], tip[1], tip[2]);
				L.p0 = pivot(r, L.end);
				L.end0 = pitch(r, L.end);
				if (!front) {
					L.h0 = pivot(r, L.mid);
					L.mid0 = pitch(r, L.mid);
				}
				LEGS.add(L);
			}
		}
	}

	/**
	 * Pose une patte : f = {dz (px, + = vers l'arrière), levée (px), tangage de la patte, tangage du métatarse, épaule}.
	 * Le point d'appui va en (c0 + levée, dz), la patte tourne autour de lui (roulé sur les doigts), puis coude / genou et
	 * épaule / cuisse sont résolus (moindres carrés amortis, départ de la solution précédente : le coude reste en arrière,
	 * le genou en avant).
	 */
	static void place(Render.Pose pose, Leg L, double[] f) {
		double dz = f[0], lift = f[1], dp = f[2], dm = f[3];
		if (L.front) pose.get(L.shoulder)[0] += f[4];
		double[] cl = {L.c0[0], L.c0[1] + lift, L.c0[2] + dz};
		double[] pl = add(cl, rotX(sub(L.p0, L.c0), dp));
		double[] tl = L.front ? pl : add(pl, rotX(sub(L.h0, L.p0), dm));
		double[] rootM = worldMat(pose, "root");
		double[] t = Render.apply(rootM, tl[0], tl[1], tl[2]);
		String tip = L.front ? L.end : L.mid;
		double a = L.a, b = L.b;
		double[] e = null;
		for (int it = 0; it < 40; it++) {
			e = ikErr(pose, L, a, b, t, tip);
			if (Math.hypot(e[0], e[1]) < 0.005) break;
			double h = 0.05;
			double[] ea = ikErr(pose, L, a + h, b, t, tip), eb = ikErr(pose, L, a, b + h, t, tip);
			double j11 = (ea[0] - e[0]) / h, j21 = (ea[1] - e[1]) / h, j12 = (eb[0] - e[0]) / h, j22 = (eb[1] - e[1]) / h;
			double lam = 2e-3;
			double a11 = j11 * j11 + j21 * j21 + lam, a12 = j11 * j12 + j21 * j22, a22 = j12 * j12 + j22 * j22 + lam;
			double g1 = -(j11 * e[0] + j21 * e[1]), g2 = -(j12 * e[0] + j22 * e[1]);
			double det = a11 * a22 - a12 * a12;
			double da = (a22 * g1 - a12 * g2) / det, db = (a11 * g2 - a12 * g1) / det;
			double mx = Math.max(Math.abs(da), Math.abs(db));
			if (mx > 12) {
				da *= 12 / mx;
				db *= 12 / mx;
			}
			a += da;
			b += db;
		}
		e = ikErr(pose, L, a, b, t, tip);
		worstIk = Math.max(worstIk, Math.hypot(e[0], e[1]));
		L.a = a;
		L.b = b;
		pose.get(L.upper)[0] = a;
		pose.get(L.lower)[0] = b;
		if (!L.front) {
			pose.get(L.mid)[0] = 0;
			pose.get(L.mid)[0] = L.mid0 + dm - pitch(pose, L.mid);
		}
		pose.get(L.end)[0] = 0;
		pose.get(L.end)[0] = L.end0 + dp - pitch(pose, L.end);
	}

	static double[] ikErr(Render.Pose pose, Leg L, double a, double b, double[] t, String tip) {
		pose.get(L.upper)[0] = a;
		pose.get(L.lower)[0] = b;
		double[] p = pivot(pose, tip);
		return new double[] {p[1] - t[1], p[2] - t[2]};
	}

	// ================================================================== trajectoires de pied

	/** Réglages d'une patte pour une allure. */
	record G(double phase, double duty, double lift, double center, double gain, double roll, double flex, double reach, double sh,
			double push, double fold, double kick, double fwd) {}

	static double frac(double x) {
		return x - Math.floor(x);
	}

	static double clamp01(double x) {
		return Math.max(0, Math.min(1, x));
	}

	static double ss(double a, double b, double x) {
		double t = clamp01((x - a) / (b - a));
		return t * t * (3 - 2 * t);
	}

	static double herm(double p0, double p1, double m0, double m1, double s) {
		double s2 = s * s, s3 = s2 * s;
		return (2 * s3 - 3 * s2 + 1) * p0 + (s3 - 2 * s2 + s) * m0 + (-2 * s3 + 3 * s2) * p1 + (s3 - s2) * m1;
	}

	/** Interpolation catmull-rom de valeurs posées aux instants ts (bords tenus). */
	static double ck(double t, double[] ts, double[] vs) {
		if (t <= ts[0]) return vs[0];
		int n = ts.length;
		for (int i = 0; i < n - 1; i++) {
			if (t <= ts[i + 1]) {
				double f = (t - ts[i]) / (ts[i + 1] - ts[i]);
				double p0 = vs[Math.max(0, i - 1)], p1 = vs[i], p2 = vs[i + 1], p3 = vs[Math.min(n - 1, i + 2)];
				double f2 = f * f, f3 = f2 * f;
				return 0.5 * ((2 * p1) + (-p0 + p2) * f + (2 * p0 - 5 * p1 + 4 * p2 - p3) * f2 + (-p0 + 3 * p1 - 3 * p2 + p3) * f3);
			}
		}
		return vs[n - 1];
	}

	/**
	 * Pied à l'instant u : appui (le point d'appui recule à la vitesse du sol, roulé sur les doigts à la fin), puis vol
	 * (courbe d'Hermite qui garde la vitesse du sol au décollage et à la pose, patte repliée puis tendue vers l'avant).
	 */
	static double[] foot(G g, double u, double S) {
		double psi = frac(u - g.phase);
		double A = S * g.duty / 2;
		double dz, y = 0, dp, dm;
		if (psi < g.duty) {
			double f = psi / g.duty;
			dz = g.center - A + 2 * A * f;
			double rr = ss(0.55, 1.0, f);
			dp = -g.roll * rr;
			dm = -g.push * rr;
		} else {
			double s = (psi - g.duty) / (1 - g.duty);
			double v = 2 * A / g.duty * (1 - g.duty) * g.gain;
			dz = g.center + herm(A, -A, v, v, s) + g.kick * Math.sin(Math.PI * s) * (1 - s) - g.fwd * Math.sin(Math.PI * s) * s;
			y = g.lift * Math.pow(Math.sin(Math.PI * Math.pow(s, 0.85)), 1.2);
			dp = ck(s, new double[] {0, 0.35, 0.8, 1}, new double[] {-g.roll, -g.flex, g.reach, 0});
			dm = ck(s, new double[] {0, 0.4, 0.85, 1}, new double[] {-g.push, -g.fold, 0, 0});
		}
		double sh = g.sh * Math.max(-1.5, Math.min(1.5, -(dz - g.center) / Math.max(1, A)));
		return new double[] {dz, y, dp, dm, sh};
	}

	static final double[] PLANTED = {0, 0, 0, 0, 0};

	static void plantAll(Map<String, double[]> feet) {
		for (Leg L : LEGS) feet.put(L.key, PLANTED);
	}

	// ================================================================== écriture des images clés

	interface Shot {
		void at(double t, Render.Pose p, Map<String, double[]> feet);
	}

	static void r(Render.Pose p, String b, double x, double y, double z) {
		p.rot(b, x, y, z);
	}

	static void pos(Render.Pose p, String b, double x, double y, double z) {
		double[] v = p.get(b);
		v[3] += x;
		v[4] += y;
		v[5] += z;
	}

	static void scl(Render.Pose p, String b, double s) {
		p.get(b)[6] *= s;
	}

	static double rnd(double x) {
		return Math.round(x * 1000.0) / 1000.0;
	}

	/** Échantillonne n + 1 images (t = 0 .. longueur), place les pattes, écrit les images clés de tous les os touchés. */
	static Bb.Anim bake(String name, double len, String loop, int n, Shot shot) {
		Bb.Anim a = new Bb.Anim(name, len, loop);
		for (Leg L : LEGS) {
			L.a = 0;
			L.b = 0;
		}
		worstIk = 0;
		List<Render.Pose> poses = new ArrayList<>();
		TreeSet<String> rotB = new TreeSet<>(), posB = new TreeSet<>(), sclB = new TreeSet<>();
		for (int pass = 0; pass < 2; pass++) {
			poses.clear();
			for (int k = 0; k <= n; k++) {
				double t = len * k / n;
				Render.Pose p = new Render.Pose();
				Map<String, double[]> feet = new HashMap<>();
				shot.at(t, p, feet);
				for (Leg L : LEGS) {
					double[] f = feet.get(L.key);
					if (f != null) place(p, L, f);
				}
				poses.add(p);
			}
		}
		for (Render.Pose p : poses) {
			for (var e : p.bones.entrySet()) {
				double[] v = e.getValue();
				if (Math.abs(v[0]) + Math.abs(v[1]) + Math.abs(v[2]) > 1e-4) rotB.add(e.getKey());
				if (Math.abs(v[3]) + Math.abs(v[4]) + Math.abs(v[5]) > 1e-4) posB.add(e.getKey());
				if (Math.abs(v[6] - 1) > 1e-5) sclB.add(e.getKey());
			}
		}
		for (int k = 0; k <= n; k++) {
			double t = rnd(len * k / n);
			Render.Pose p = poses.get(k);
			for (String b : rotB) {
				double[] v = p.get(b);
				a.key(b, "rotation", t, rnd(v[0]), rnd(v[1]), rnd(v[2]));
			}
			for (String b : posB) {
				double[] v = p.get(b);
				a.key(b, "position", t, rnd(v[3]), rnd(v[4]), rnd(v[5]));
			}
			for (String b : sclB) {
				double s = rnd(p.get(b)[6]);
				a.key(b, "scale", t, s, s, s);
			}
		}
		System.out.printf(Locale.ROOT, "  %-22s %5.2f s, %3d images, %2d os ; écart max des pattes %.2f px%n", name, len, n + 1, rotB.size(), worstIk);
		return a;
	}

	static double sn(double u) {
		return Math.sin(2 * Math.PI * u);
	}

	static double cs(double u) {
		return Math.cos(2 * Math.PI * u);
	}

	static double bump(double u, double c, double w) {
		double d = u - c;
		d -= Math.round(d);
		return Math.exp(-(d * d) / (w * w));
	}

	static void ears(Render.Pose p, double back, double out) {
		for (int s : new int[] {1, -1}) r(p, sd(s, "ear"), back, 0, -s * out);
	}

	// ================================================================== animations

	public static void add(Bb.Model m) {
		rest(m);
		System.out.println("animations du léopard :");
		m.anims.add(idle());
		m.anims.add(walk());
		m.anims.add(run());
		m.anims.add(sprint());
		m.anims.add(jump());
		m.anims.add(fall());
		m.anims.add(landing());
		m.anims.add(turn());
		m.anims.add(swipe());
		m.anims.add(transformation());
		m.anims.add(retour());
		NekoAttackAnims.leopard(m);   // techniques : gaicho, madara (le Bachi joue « swipe »)
	}

	/** Repos (6 s) : deux respirations, regard qui balaie, poids d'une épaule à l'autre, queue paresseuse, oreilles qui frémissent. */
	static Bb.Anim idle() {
		double L = 6.0;
		return bake("idle", L, "loop", 72, (t, p, feet) -> {
			double u = t / L;
			double br = sn(2 * u);
			pos(p, "body", 0, -0.1 + 0.22 * br, 0);
			r(p, "body", 0, 0, 0.6 * sn(u));
			r(p, "chest", 0.7 * sn(2 * u - 0.08), 0, 0);
			r(p, "neck", -0.5 * sn(2 * u - 0.12), 3 * sn(u - 0.05), 0);
			r(p, "head", -0.4 * sn(2 * u - 0.16) + 2 * bump(u, 0.62, 0.06), 5 * sn(u - 0.1), -1.5 * sn(u - 0.1));
			r(p, "jaw", -1.0 * (0.5 - 0.5 * br), 0, 0);
			// oreilles : petit frémissement (droite vers 1,5 s, gauche vers 4,2 s)
			for (int s : new int[] {1, -1}) {
				double c = s > 0 ? 0.25 : 0.7;
				double k = bump(u, c, 0.012) - 0.3 * bump(u, c + 0.02, 0.012);
				r(p, sd(s, "ear"), 10 * k, 0, -s * 12 * k);
			}
			// queue : vague lente qui descend vers le bout ; vers 3,9 s, le bout fouette
			for (int i = 0; i < TAIL.length; i++) {
				double amp = 0.8 + 0.35 * i;
				double curl = i >= 8 ? -3.5 * sn(u - 0.3) - 9 * bump(u, 0.65 + 0.012 * (i - 8), 0.03) : 0.4 * sn(2 * u - 0.05 * i);
				r(p, TAIL[i], curl, amp * sn(u - 0.07 * i), 0);
			}
			plantAll(feet);
		});
	}

	/** Pas : pas latéral, dos souple (épaules et hanches qui roulent), tête basse et stable, queue qui ondule. */
	static Bb.Anim walk() {
		double S = STRIDE_WALK * 16;
		G front = new G(0, 0.62, 3.4, -0.5, 0.6, 10, 45, 8, 7, 0, 0, 0, 0);
		G hind = new G(0, 0.62, 3.0, 0.5, 0.6, 8, 0, 0, 0, 10, 28, 0, 0);
		double[] ph = {0.25, 0.75, 0.0, 0.5};   // avant droite, avant gauche, arrière droite, arrière gauche
		return bake("walk", LEN_WALK, "loop", 24, (t, p, feet) -> {
			double u = t / LEN_WALK;
			pos(p, "body", 0, -1.6 - 0.35 * Math.cos(4 * Math.PI * (u - 0.1)), 0);
			r(p, "body", 0.4 * Math.cos(4 * Math.PI * (u - 0.2)), 0, 1.0 * sn(u - 0.1));
			r(p, "chest", 0.6 * Math.cos(4 * Math.PI * (u - 0.3)), 4 * cs(u - 0.25), -0.8 * sn(u - 0.25));
			r(p, "pelvis", 0, 4 * cs(u), 0.8 * sn(u));
			r(p, "neck", -4 - 0.4 * Math.cos(4 * Math.PI * (u - 0.3)), -2.5 * cs(u - 0.25), 0);
			r(p, "head", 4, -1.5 * cs(u - 0.25), 0);
			ears(p, 3, 0);
			for (int i = 0; i < TAIL.length; i++) {
				double amp = 1.5 + 0.45 * i;
				r(p, TAIL[i], (i == 0 ? -3 : 0) + 1.2 * Math.cos(4 * Math.PI * (u - 0.3 - 0.04 * i)), amp * sn(u - 0.06 * i), 0);
			}
			legs(feet, u, S, front, hind, ph);
		});
	}

	/** Trot : diagonales, temps de suspension, dos qui ondule peu, tête stable, queue tendue. */
	static Bb.Anim run() {
		double S = STRIDE_RUN * 16;
		G front = new G(0, 0.42, 5.0, -1, 0.8, 14, 60, 12, 10, 0, 0, 0, 0);
		G hind = new G(0, 0.42, 4.0, 1, 0.8, 12, 0, 0, 0, 16, 40, 0, 0);
		double[] ph = {0.375, 0.875, 0.875, 0.375};
		return bake("run", LEN_RUN, "loop", 24, (t, p, feet) -> {
			double u = t / LEN_RUN;
			double bob = Math.cos(4 * Math.PI * (u - 0.585));
			pos(p, "body", 0, -2.0 - 0.9 * bob, 0);
			r(p, "body", 1.0 * Math.sin(4 * Math.PI * (u - 0.585)), 0, 0);
			r(p, "chest", 0.8 * bob, 4 * cs(u - 0.375), -1.0 * sn(u - 0.375));
			r(p, "pelvis", -0.8 * bob, 4 * cs(u - 0.875), 1.0 * sn(u - 0.875));
			r(p, "neck", -4 - 0.6 * bob, -2.5 * cs(u - 0.375), 0);
			r(p, "head", 3 + 0.4 * bob, -1.5 * cs(u - 0.375), 0);
			ears(p, 9, 0);
			for (int i = 0; i < TAIL.length; i++) {
				double amp = 2.0 + 0.4 * i;
				r(p, TAIL[i], (i == 0 ? -8 : i < 4 ? -1 : 0) + 1.6 * Math.cos(4 * Math.PI * (u - 0.62 - 0.05 * i)), amp * cs(u - 0.1 - 0.06 * i), 0);
			}
			legs(feet, u, S, front, hind, ph);
		});
	}

	/** Galop : les deux arrière puis les deux avant, dos qui se ramasse (pattes sous le corps) puis s'étire, tête qui ne bouge pas. */
	static Bb.Anim sprint() {
		double S = STRIDE_SPRINT * 16;
		G front = new G(0, 0.28, 7.0, -2, 1.0, 18, 80, 18, 14, 0, 0, 3, 7);
		G hind = new G(0, 0.30, 5.0, 2, 1.0, 16, 0, 0, 0, 22, 55, 7, 3);
		double[] ph = {0.40, 0.48, 0.08, 0.0};
		return bake("sprint", LEN_SPRINT, "loop", 24, (t, p, feet) -> {
			double u = t / LEN_SPRINT;
			double e = 0.5 + 0.5 * cs(u - 0.88);   // 1 = ramassé, 0 = étiré
			double bodyRx = 3.5 * sn(u), chestRx = 6 - 16 * e;
			pos(p, "body", 0, -2.2 - 1.3 * Math.cos(4 * Math.PI * (u - 0.17)), 0);
			r(p, "body", bodyRx, 0, 0);
			r(p, "chest", chestRx, 2.5 * cs(u - 0.44), 0);
			r(p, "pelvis", -5 + 15 * e, 2.5 * cs(u - 0.04), 0);
			r(p, "neck", -4 - 0.5 * (bodyRx + chestRx), 0, 0);
			r(p, "head", 2 - 0.45 * (bodyRx + chestRx), 0, 0);
			r(p, "jaw", -5, 0, 0);
			ears(p, 24, 4);
			for (int i = 0; i < TAIL.length; i++) {
				double base = i == 0 ? -8 + 10 * (e - 0.5) : i < 3 ? -2 : 0;
				r(p, TAIL[i], base + 2.5 * cs(u - 0.88 - 0.06 * i), 2.5 * sn(u - 0.08 * i), 0);
			}
			legs(feet, u, S, front, hind, ph);
		});
	}

	static void legs(Map<String, double[]> feet, double u, double S, G front, G hind, double[] ph) {
		String[] keys = {"right_front", "left_front", "right_hind", "left_hind"};
		for (int i = 0; i < 4; i++) {
			G g = i < 2 ? front : hind;
			G gi = new G(ph[i], g.duty(), g.lift(), g.center(), g.gain(), g.roll(), g.flex(), g.reach(), g.sh(), g.push(), g.fold(), g.kick(), g.fwd());
			feet.put(keys[i], foot(gi, u, S));
		}
	}

	/** Pattes posées directement (en l'air) : épaule, bras, avant-bras, patte ; cuisse, jarret, pied, doigts. */
	static void frontLegs(Render.Pose p, double sh, double ua, double fa, double paw) {
		for (int s : new int[] {1, -1}) {
			r(p, sd(s, "shoulder"), sh, 0, 0);
			r(p, sd(s, "upper_arm"), ua, 0, 0);
			r(p, sd(s, "forearm"), fa, 0, 0);
			r(p, sd(s, "front_paw"), paw, 0, 0);
		}
	}

	static void hindLegs(Render.Pose p, double th, double sh, double ft, double to) {
		for (int s : new int[] {1, -1}) {
			r(p, sd(s, "thigh"), th, 0, 0);
			r(p, sd(s, "shin"), sh, 0, 0);
			r(p, sd(s, "hind_foot"), ft, 0, 0);
			r(p, sd(s, "hind_toes"), to, 0, 0);
		}
	}

	/** Saut (0,5 s, dernière pose tenue) : détente, avant du corps relevé, pattes avant lancées devant, pattes arrière tendues derrière. */
	static Bb.Anim jump() {
		double[] T = {0, 0.15, 0.5};
		return bake("jump", 0.5, "hold", 10, (t, p, feet) -> {
			r(p, "body", ck(t, T, new double[] {14, 8, 2}), 0, 0);
			r(p, "chest", ck(t, T, new double[] {4, 2, -2}), 0, 0);
			r(p, "pelvis", ck(t, T, new double[] {-6, -8, -4}), 0, 0);
			r(p, "neck", 2, 0, 0);
			r(p, "head", ck(t, T, new double[] {-10, -6, -2}), 0, 0);
			ears(p, 14, 0);
			frontLegs(p, ck(t, T, new double[] {18, 22, 20}), ck(t, T, new double[] {40, 62, 55}), ck(t, T, new double[] {-15, -22, -18}),
					ck(t, T, new double[] {-20, -10, 5}));
			hindLegs(p, ck(t, T, new double[] {-40, -55, -50}), ck(t, T, new double[] {40, 50, 45}), ck(t, T, new double[] {-25, -35, -30}),
					ck(t, T, new double[] {-20, -30, -25}));
			for (int i = 0; i < TAIL.length; i++) {
				r(p, TAIL[i], i == 0 ? ck(t, T, new double[] {-20, -15, -10}) : i >= 8 ? 4 : 0, 0, 0);
			}
		});
	}

	/** Chute : pattes avant tendues vers le sol, pattes arrière ramenées, nez vers le point de chute, queue en gouvernail. */
	static Bb.Anim fall() {
		double L = 0.8;
		return bake("fall", L, "loop", 8, (t, p, feet) -> {
			double u = t / L;
			r(p, "body", -6, 0, 1.0 * sn(u));
			r(p, "chest", -2, 0, 0);
			r(p, "neck", 4, 0, 0);
			r(p, "head", 6, 0, 0);
			ears(p, 8, 0);
			frontLegs(p, 10, 30 + 3 * sn(u), -8, 12);
			hindLegs(p, 20 + 3 * sn(u - 0.25), -25, 15, 5);
			for (int i = 0; i < TAIL.length; i++) {
				r(p, TAIL[i], i == 0 ? -18 : 0, (2 + 0.5 * i) * sn(u - 0.08 * i), 0);
			}
		});
	}

	/** Atterrissage (ajouté à la pose du moment) : l'avant encaisse puis l'arrière, la queue fouette ; pattes au sol. */
	static Bb.Anim landing() {
		double[] T = {0, 0.08, 0.22, 0.5};
		return bake("landing", 0.5, "once", 12, (t, p, feet) -> {
			pos(p, "body", 0, ck(t, T, new double[] {0, -3, -1, 0}), 0);
			r(p, "body", ck(t, T, new double[] {0, -4, 1, 0}), 0, 0);
			r(p, "chest", ck(t, T, new double[] {0, -3, 1, 0}), 0, 0);
			r(p, "pelvis", ck(t, T, new double[] {0, 3, -1, 0}), 0, 0);
			r(p, "neck", ck(t, T, new double[] {0, 3, -1, 0}), 0, 0);
			r(p, "head", ck(t, T, new double[] {0, 5, -2, 0}), 0, 0);
			ears(p, ck(t, T, new double[] {0, 10, -3, 0}), 0);
			r(p, TAIL[0], ck(t, T, new double[] {0, 16, -8, 0}), 0, 0);
			for (int i = 8; i < TAIL.length; i++) r(p, TAIL[i], ck(t, T, new double[] {0, -6, 4, 0}), 0, 0);
			plantAll(feet);
		});
	}

	/**
	 * Virage à droite (pose, poids -1..1 dans le jeu : négatif = à gauche) : le dos se courbe vers l'intérieur (avant et
	 * arrière tournés vers la droite), le corps se penche dans le virage.
	 */
	static Bb.Anim turn() {
		return bake("turn", 0.05, "hold", 1, (t, p, feet) -> {
			r(p, "body", 0, 0, -3);
			r(p, "chest", 0, -8, 0);
			r(p, "neck", 0, -6, 0);
			r(p, "head", 0, -6, 2);
			r(p, "pelvis", 0, 6, 0);
			for (int i = 0; i < TAIL.length; i++) r(p, TAIL[i], 0, 3, 0);
			plantAll(feet);
		});
	}

	/** Coup de patte (avant droite, 0,4 s) : la patte se lève, griffes sorties, puis frappe en travers ; gueule qui feule. */
	static Bb.Anim swipe() {
		double[] T = {0, 0.12, 0.22, 0.4};
		return bake("swipe", 0.4, "once", 12, (t, p, feet) -> {
			pos(p, "body", 0, ck(t, T, new double[] {0, 0.5, -0.5, 0}), 0);
			r(p, "chest", ck(t, T, new double[] {0, 6, -2, 0}), ck(t, T, new double[] {0, -6, 10, 0}), 0);
			r(p, "head", 0, ck(t, T, new double[] {0, 0, 4, 0}), 0);
			r(p, "jaw", ck(t, T, new double[] {0, -14, -20, 0}), 0, 0);
			ears(p, ck(t, T, new double[] {0, 18, 22, 0}), 0);
			r(p, "right_shoulder", ck(t, T, new double[] {0, 25, 10, 0}), 0, 0);
			r(p, "right_upper_arm", ck(t, T, new double[] {0, 70, 20, 0}), 0, ck(t, T, new double[] {0, 10, -8, 0}));
			r(p, "right_forearm", ck(t, T, new double[] {0, -35, 10, 0}), 0, 0);
			r(p, "right_front_paw", ck(t, T, new double[] {0, 25, -20, 0}), 0, 0);
			feet.put("left_front", PLANTED);
			feet.put("right_hind", PLANTED);
			feet.put("left_hind", PLANTED);
		});
	}

	/**
	 * Transformation, seconde moitié (0,9 s) : l'hybride vient de se mettre à quatre pattes (animation « vers_leopard » de
	 * l'hybride, 0,8 s) ; le léopard apparaît ramassé, plus petit, dos rond, queue courte et enroulée ; le dos s'allonge,
	 * la queue se déroule et s'allonge, il rugit, puis revient au repos.
	 */
	static Bb.Anim transformation() {
		double[] T = {0, 0.3, 0.55, 0.9};
		return bake("transformation", 0.9, "once", 18, (t, p, feet) -> {
			scl(p, "root", ck(t, T, new double[] {0.8, 0.92, 1.03, 1.0}));
			pos(p, "body", 0, ck(t, T, new double[] {-3, -2, 0.5, 0}), 0);
			r(p, "body", ck(t, T, new double[] {0, 2, 4, 0}), 0, 0);
			r(p, "chest", ck(t, T, new double[] {-8, 2, 7, 0}), 0, 0);
			r(p, "pelvis", ck(t, T, new double[] {10, -4, -5, 0}), 0, 0);
			r(p, "neck", ck(t, T, new double[] {-10, 6, 12, 0}), 0, 0);
			r(p, "head", ck(t, T, new double[] {10, 4, 18, 0}), 0, 0);
			r(p, "jaw", ck(t, T, new double[] {0, -8, -26, 0}), 0, 0);
			ears(p, ck(t, T, new double[] {25, 15, 30, 0}), ck(t, T, new double[] {0, 4, 8, 0}));
			scl(p, TAIL[0], ck(t, T, new double[] {0.45, 0.7, 1.02, 1.0}));
			double fade = 1 - clamp01(t / 0.9);
			for (int i = 0; i < TAIL.length; i++) {
				double curl = i == 0 ? ck(t, T, new double[] {-10, -4, 2, 0}) : ck(t, T, new double[] {-11, -3, 2, 0});
				r(p, TAIL[i], curl, 7 * fade * Math.sin(2 * Math.PI * (1.6 * t - 0.07 * i)), 0);
			}
			plantAll(feet);
		});
	}

	/** Retour à la forme humaine (0,7 s, dernière pose tenue) : le léopard se ramasse, se cabre et rapetisse (puis fumée). */
	static Bb.Anim retour() {
		double[] T = {0, 0.3, 0.7};
		return bake("transformation_retour", 0.7, "hold", 14, (t, p, feet) -> {
			scl(p, "root", ck(t, T, new double[] {1, 0.9, 0.55}));
			pos(p, "body", 0, ck(t, T, new double[] {0, -2, 3}), 0);
			r(p, "body", ck(t, T, new double[] {0, -3, 22}), 0, 0);
			r(p, "chest", ck(t, T, new double[] {0, -6, 8}), 0, 0);
			r(p, "pelvis", ck(t, T, new double[] {0, 6, 8}), 0, 0);
			r(p, "neck", ck(t, T, new double[] {0, -8, 10}), 0, 0);
			r(p, "head", ck(t, T, new double[] {0, 6, 10}), 0, 0);
			ears(p, ck(t, T, new double[] {0, 25, 30}), 0);
			scl(p, TAIL[0], ck(t, T, new double[] {1, 0.85, 0.6}));
			for (int i = 0; i < TAIL.length; i++) r(p, TAIL[i], ck(t, T, new double[] {0, -6, -12}), 0, 0);
			double up = ss(0.3, 0.7, t);
			double[] fr = {-1.5 * up, 6 * up, -50 * up, 0, 0};
			feet.put("right_front", fr);
			feet.put("left_front", fr);
			feet.put("right_hind", PLANTED);
			feet.put("left_hind", PLANTED);
		});
	}

	// ================================================================== aperçus animés

	/** Triangles du modèle dans une pose (rotations, positions et échelles animées : même calcul que le jeu). */
	static List<Tri3> tris(Bb.Model m, Render.Pose pose) {
		List<Tri3> out = new ArrayList<>();
		walkTris(m, m.root, Render.ident(), pose, out);
		return out;
	}

	static void walkTris(Bb.Model m, Bb.Group g, double[] parent, Render.Pose pose, List<Tri3> out) {
		double[] mat = Render.mul(parent, localMat(g, pose));
		for (Object ch : g.children) {
			if (ch instanceof Bb.Group c) {
				walkTris(m, c, mat, pose, out);
			} else if (ch instanceof Bb.Cube c) {
				double[] co = c.origin;
				double[] cm = Render.mul(mat, Render.mul(Render.tr(co[0], co[1], co[2]), Render.mul(Render.rzyx(c.rot[0], c.rot[1], c.rot[2]), Render.tr(-co[0], -co[1], -co[2]))));
				for (int f = 0; f < 6; f++) {
					Bb.Face fc = c.faces[f];
					if (fc == null) continue;
					double[][] cs = Render.faceCorners(f, c.from, c.to);
					double[][] pts = new double[4][];
					for (int i = 0; i < 4; i++) pts[i] = Render.apply(cm, cs[i][0], cs[i][1], cs[i][2]);
					double[][] uv = {{fc.u1, fc.v1}, {fc.u2, fc.v1}, {fc.u2, fc.v2}, {fc.u1, fc.v2}};
					Bb.Tex tx = m.textures.get(fc.tex);
					double[] n0 = Render.normal(pts), n = {-n0[0], -n0[1], -n0[2]};
					out.add(new Tri3(new double[][] {pts[0], pts[1], pts[2]}, new double[][] {uv[0], uv[1], uv[2]}, tx.img, m.texW, m.texH, n, 0));
					out.add(new Tri3(new double[][] {pts[0], pts[2], pts[3]}, new double[][] {uv[0], uv[2], uv[3]}, tx.img, m.texW, m.texH, n, 0));
				}
			}
		}
	}

	/** Sol en damier qui défile vers l'arrière de « off » pixels (le léopard avance : les pattes posées suivent le sol). */
	static void floor(List<Tri3> out, double off) {
		double o = frac(off / 32.0) * 32.0;
		for (int gx = -7; gx < 7; gx++) {
			for (int gz = -9; gz < 9; gz++) {
				int col = ((gx + gz) & 1) == 0 ? 0x4A505C : 0x434853;
				double x1 = gx * 16, z1 = gz * 16 + o - 16;
				double[][] p = {{x1, -0.02, z1}, {x1 + 16, -0.02, z1}, {x1 + 16, -0.02, z1 + 16}, {x1, -0.02, z1 + 16}};
				double[] n = {0, 1, 0};
				out.add(new Tri3(new double[][] {p[0], p[2], p[1]}, null, null, 1, 1, n, col));
				out.add(new Tri3(new double[][] {p[0], p[3], p[2]}, null, null, 1, 1, n, col));
			}
		}
	}

	interface Frame {
		void at(double t, List<Tri3> scene);
	}

	static List<BufferedImage> frames(Frame f, double dur, double fps, Cam cam, int w, int h, String title, String sub) {
		List<BufferedImage> out = new ArrayList<>();
		int n = (int) Math.round(dur * fps);
		for (int i = 0; i < n; i++) {
			List<Tri3> scene = new ArrayList<>();
			f.at(i / fps, scene);
			BufferedImage img = render(scene, cam, w, h, 2);
			label(img, title, sub);
			out.add(img);
		}
		return out;
	}

	static Render.Pose pose(Bb.Model m, Object... parts) {
		Render.Pose p = new Render.Pose();
		for (int i = 0; i < parts.length; i += 3) p.anim(m, (String) parts[i], (Double) parts[i + 1], (Double) parts[i + 2]);
		return p;
	}

	/** Une allure, vue de trois quarts, sol qui défile d'une foulée par cycle. */
	static void gaitGif(Bb.Model m, String anim, double len, double stride, double cycles, double fps, String file, String title, String sub, File dir)
			throws Exception {
		Cam cam = persp(new double[] {0, 15, 6}, 70, 8, 175);
		NekoAnims.out(frames((t, sc) -> {
			sc.addAll(tris(m, pose(m, anim, t, 1.0)));
			floor(sc, t / len * stride * 16);
		}, len * cycles, fps, cam, 720, 400, title, sub), (int) Math.round(100 / fps), dir, file);
	}

	/** L'hybride (même construction que MakeNekoHybrid.main, avec ses animations), pour l'aperçu de la transformation. */
	static Bb.Model hybrid() {
		META.clear();
		ORDER.clear();
		PARENT.clear();
		CENTERS.clear();
		NEAR.clear();
		Bb.Model hm = MakeNekoHybrid.build();
		hm.textures.add(new Bb.Tex("neko_hybrid", MakeNekoHybrid.texture(hm)));
		shift(hm.find("torso"), -1.25);
		shift(hm.find("neck"), -1.5);
		double low = 1e9;
		for (Render.Quad q : Render.quads(hm, null)) for (double[] p : q.p()) low = Math.min(low, p[1]);
		shift(hm.root, -low);
		NekoAnims.add(hm);
		return hm;
	}

	/** Planches de contrôle : 8 instants d'une animation, de profil (côté droit), en gros plan, sol au repos. */
	static void verif(Bb.Model m, File dir) throws Exception {
		Object[][] list = {{"walk", LEN_WALK}, {"run", LEN_RUN}, {"sprint", LEN_SPRINT}, {"transformation", 0.9}, {"transformation_retour", 0.7}, {"swipe", 0.4}};
		for (Object[] e : list) {
			String a = (String) e[0];
			double len = (Double) e[1];
			List<BufferedImage> imgs = new ArrayList<>();
			for (int k = 0; k < 8; k++) {
				double t = len * k / 8.0;
				List<Tri3> sc = new ArrayList<>(tris(m, pose(m, a, t, 1.0)));
				floor(sc, 0);
				BufferedImage img = render(sc, persp(new double[] {0, 14, 6}, 90, 4, 120), 640, 300, 2);
				caption(img, String.format(Locale.ROOT, "%s  u = %.3f", a, k / 8.0));
				imgs.add(img);
			}
			save(sheet(imgs, 2, 1.0), dir, "verif_" + a);
		}
	}

	public static void previews(Bb.Model m, Bb.Model hybrid, File dir) throws Exception {
		rest(m);
		verif(m, dir);
		List<BufferedImage> hv = new ArrayList<>();
		for (int k = 0; k < 8; k++) {
			double t = 0.8 * (k < 4 ? k / 3.0 : (k - 4) / 3.0);
			List<Tri3> sc = new ArrayList<>(tris(hybrid, pose(hybrid, "vers_leopard", t, 1.0)));
			floor(sc, 0);
			BufferedImage img = render(sc, persp(new double[] {0, 20, 0}, k < 4 ? 90 : 35, 4, 150), 640, 360, 2);
			caption(img, String.format(Locale.ROOT, "vers_leopard  t = %.2f s", t));
			hv.add(img);
		}
		save(sheet(hv, 4, 0.75), dir, "verif_hybride_vers_leopard");
		Cam three = persp(new double[] {0, 16, 4}, 35, 12, 175);
		NekoAnims.out(frames((t, sc) -> {
			sc.addAll(tris(m, pose(m, "idle", t, 1.0)));
			floor(sc, 0);
		}, 6.0, 10, three, 720, 400, "Repos (idle)", "respiration, regard, queue, oreilles"), 10, dir, "anim_l1_repos");
		gaitGif(m, "walk", LEN_WALK, STRIDE_WALK, 2, 15, "anim_l2_marche", "Marche (walk)", "pas latéral, pattes posées sur le sol qui défile", dir);
		gaitGif(m, "run", LEN_RUN, STRIDE_RUN, 3, 20, "anim_l3_trot", "Course (run)", "trot, temps de suspension", dir);
		gaitGif(m, "sprint", LEN_SPRINT, STRIDE_SPRINT, 3, 24, "anim_l4_galop", "Sprint", "galop : le dos se ramasse puis s'étire", dir);
		// saut -> chute -> atterrissage -> repos (enchaînement du jeu)
		Cam side = persp(new double[] {0, 26, 6}, 80, 6, 200);
		NekoAnims.out(frames((t, sc) -> {
			Render.Pose p;
			if (t < 0.45) {
				p = pose(m, "jump", t, 1.0);
			} else if (t < 1.05) {
				double k = Math.min(1, (t - 0.45) / 0.2);
				p = pose(m, "jump", 0.5, 1 - k, "fall", t - 0.45, k);
			} else {
				p = pose(m, "idle", t - 1.05, 1.0, "landing", t - 1.05, 1.0);
			}
			double f = Math.min(1, t / 1.05);
			pos(p, "root", 0, 88 * f * (1 - f), 0);   // trajectoire du bond (le jeu, lui, déplace le joueur)
			sc.addAll(tris(m, p));
			floor(sc, 0);
		}, 1.75, 20, side, 720, 400, "Saut, chute, atterrissage", "jump -> fall -> landing"), 5, dir, "anim_l5_saut");
		// virage (trot, courbe à droite puis à gauche) et coup de patte
		NekoAnims.out(frames((t, sc) -> {
			Render.Pose p;
			if (t < 2.4) {
				p = pose(m, "run", t, 1.0, "turn", 0.0, Math.sin(Math.PI * t / 1.2));
				floor(sc, t / LEN_RUN * STRIDE_RUN * 16);
			} else {
				p = pose(m, "idle", t, 1.0, "swipe", (t - 2.4) % 0.6, 1.0);
				floor(sc, 0);
			}
			sc.addAll(tris(m, p));
		}, 3.6, 20, persp(new double[] {0, 12, 4}, 20, 35, 190), 720, 420, "Virage puis coup de patte", "turn (droite puis gauche), swipe"), 5, dir,
				"anim_l6_virage_patte");
		// transformation : hybride -> à quatre pattes (0,8 s) -> léopard (0,9 s) -> repos -> retour humain (0,7 s)
		Cam tr = persp(new double[] {0, 22, 0}, 40, 10, 190);
		NekoAnims.out(frames((t, sc) -> {
			if (t < 0.8) {
				sc.addAll(tris(hybrid, pose(hybrid, "vers_leopard", t, 1.0)));
			} else if (t < 1.7) {
				sc.addAll(tris(m, pose(m, "transformation", t - 0.8, 1.0)));
			} else if (t < 2.3) {
				sc.addAll(tris(m, pose(m, "idle", t - 1.7, 1.0)));
			} else {
				sc.addAll(tris(m, pose(m, "transformation_retour", t - 2.3, 1.0)));
			}
			floor(sc, 0);
		}, 3.0, 15, tr, 720, 460, "Transformation", "hybride -> léopard (0,8 + 0,9 s), puis retour humain (0,7 s)"), 7, dir, "anim_l7_transformation");
	}
}
