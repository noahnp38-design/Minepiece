package minepiece.noah.client.gomu.arm;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Maillage d'un bras élastique articulé : un tube CONTINU à section carrée (4 x 4 pixels, 3 x 4 pour les skins fins), de
 * l'épaule au coude puis du coude au poignet (deux courbes de Bézier, repères « à rotation minimale » : le bras ne se vrille
 * pas ; au coude plié, la section est biseautée pour ne pas pincer le pli), puis la main qui garde sa taille : poing fermé,
 * ou main ouverte (paume plate, doigts, pouce) qui frappe ou agrippe ; en 3e personne, le haut de l'épaule reste collé au
 * torse.
 *
 * Texture : la vraie peau du joueur (64 x 64), seconde couche (manches) comprise, légèrement gonflée comme en jeu. Les
 * lignes du bras du skin suivent les articulations : lignes 0..2 au-dessus du pivot (haut de l'épaule), 2..6 du pivot au
 * coude, 6..8 du coude au poignet, 8..12 la main. Quand un segment s'étire, ses lignes d'extrémité gardent leur taille et
 * seul le milieu s'allonge (le caoutchouc garde les couleurs et les motifs de chaque face, sans bandes répétées). Le Haki
 * (avant-bras et main) est donc exactement là où le skin le place.
 */
public final class ElasticArmMesh {
	/** Un pixel du skin à l'échelle du joueur (le modèle du joueur est réduit à 15/16). */
	public static final double PX = 0.9375 / 16.0;
	/** Longueurs naturelles (pixels) : pivot de l'épaule -> coude, coude -> poignet, poignet -> bout du poing. */
	public static final double UPPER = 4.0, FOREARM = 2.0, FIST = 4.0;
	private static final double MAX_SEGMENT = 0.16;
	private static final int MAX_RINGS = 160;
	/** Parties du bras à écrire (pour les dessiner avec deux textures : peau, et peau durcie par le Haki). */
	public static final int UPPER_PART = 1, LOWER_PART = 2, ALL = 3;

	/** 1re personne : rotation des normales (axe, cosinus, sinus) qui éclaire la face tournée vers la caméra comme un dessus. */
	private static Vec3 lightAxis;
	private static double lightCos = 1, lightSin;

	/** Lumière (paquet du jeu) en un point du monde. */
	public interface Light {
		int at(Vec3 pos);
	}

	/** Une couche du skin : coin haut-gauche de la boîte UV du bras et gonflement (pixels) ; manches : 0,25 comme en jeu. */
	private record Layer(int u0, int v0, double inflate) {}

	private static final Layer RIGHT = new Layer(40, 16, 0.0), RIGHT_SLEEVE = new Layer(40, 32, 0.25);
	private static final Layer LEFT = new Layer(32, 48, 0.0), LEFT_SLEEVE = new Layer(48, 48, 0.25);

	private ElasticArmMesh() {}

	/**
	 * Écrit le bras (positions relatives à la caméra cam) dans vc. sleeve : seconde couche visible (option de skin du
	 * joueur) ; parts : UPPER_PART (haut de l'épaule et bras), LOWER_PART (avant-bras et main), ALL.
	 */
	public static void emit(PoseStack.Pose pose, VertexConsumer vc, Vec3 cam, ElasticArm arm, boolean slim, boolean sleeve, Light light, int rgb,
			int parts) {
		int color = Mth.clamp((int) (arm.alpha * 255.0F), 0, 255) << 24 | (rgb & 0xFFFFFF);
		lightAxis = null;
		if (arm.lightFacing != null && arm.lightFacing.lengthSqr() > 1.0E-6) {
			Vec3 a = arm.lightFacing.normalize(), up = new Vec3(0, 1, 0);
			Vec3 axis = a.cross(up);
			double sin = axis.length(), cos = a.dot(up);
			if (sin > 1.0E-4) {
				lightAxis = axis.scale(1.0 / sin);
				lightCos = cos;
				lightSin = sin;
			}
		}
		Layer[] layers = sleeve ? new Layer[] {arm.right ? RIGHT : LEFT, arm.right ? RIGHT_SLEEVE : LEFT_SLEEVE}
				: new Layer[] {arm.right ? RIGHT : LEFT};
		int dx = slim ? 3 : 4;
		Vec3 side = arm.side == null || arm.side.lengthSqr() < 1.0E-6 ? new Vec3(1, 0, 0) : arm.side.normalize();

		Tube tube = Tube.build(arm, side);
		Vec3 endT = tube == null ? norm(arm.handAxis, arm.strikeDir()) : tube.t[tube.n];
		Vec3 endR = tube == null ? perp(side, endT) : tube.r[tube.n];
		if (tube != null) {
			for (Layer layer : layers) {
				emitTube(pose, vc, cam, arm, tube, layer, dx, color, light, parts);
			}
		}
		if ((parts & LOWER_PART) != 0) {
			hand(pose, vc, cam, arm, layers, dx, color, rgb, light, endT, endR);
		}
		// 3e personne : le haut de l'épaule reste à sa place (2 pixels au-dessus du pivot), collé au torse
		if ((parts & UPPER_PART) != 0 && arm.shoulderCap && arm.capFront != null) {
			Vec3 capT = arm.capDown.normalize();
			Vec3 capR = perp(side, capT);
			Vec3 capF = capR.cross(capT).normalize();
			int capLight = light.at(arm.shoulder);
			for (Layer layer : layers) {
				double inf = layer.inflate * PX;
				box(pose, vc, cam, arm.shoulder, capT, capR, capF, dx * 0.5 * PX + inf, 2 * PX + inf, -2 * PX - inf, 0.0, layer, dx, 0, 2,
						true, false, color, capLight);
			}
		}
	}

	// ================================================================== main

	private static void hand(PoseStack.Pose pose, VertexConsumer vc, Vec3 cam, ElasticArm arm, Layer[] layers, int dx, int color, int rgb, Light light,
			Vec3 endT, Vec3 endR) {
		int handLight = light.at(arm.hand);
		int handColor = color;
		if (arm.glow > 0.0F) {
			// poing chauffé : la peau vire au rouge orangé et s'éclaire elle-même (bloc et ciel au maximum)
			float g = Mth.clamp(arm.glow, 0.0F, 1.0F);
			int hot = mul(rgb, 0xFF7A48);
			handColor = (color & 0xFF000000) | lerpRgb(rgb & 0xFFFFFF, hot, g);
			int lit = (int) (15 * g);
			handLight = Math.max(handLight & 0xFFFF, lit << 4) | Math.max(handLight >>> 16 & 0xFFFF, lit << 4) << 16;
		}
		double k = arm.handScale;
		if (arm.shape == ElasticArm.FIST) {
			Vec3 t = norm(arm.handAxis, endT);
			Vec3 r = perp(endR, t);
			Vec3 f = r.cross(t).normalize();
			double len = FIST * PX * k * arm.squash;
			for (Layer layer : layers) {
				double inf = layer.inflate * PX;
				box(pose, vc, cam, arm.wrist, t, r, f, dx * 0.5 * PX * k + inf, 2 * PX * k + inf, -inf, len + inf, layer, dx, 8, 12, true, true,
						handColor, handLight);
			}
			return;
		}
		// main ouverte : paume plate tournée vers la cible (ou le mur), doigts serrés, pouce écarté
		Vec3 t = norm(arm.handAxis, endT);
		Vec3 n = norm(arm.palmNormal, endR);
		n = perp(n, t);
		// face intérieure du bras (paume) : -r pour le bras droit, +r pour le gauche
		Vec3 r = arm.right ? n.scale(-1) : n;
		Vec3 f = r.cross(t).normalize();
		double palmLen = 2.6 * PX * k, fingerLen = 2.8 * PX * k;
		double thick = 0.8 * PX * k, wide = (dx * 0.5 + 0.35) * PX * k;
		double curl = arm.shape == ElasticArm.GRIP ? 0.55 : -0.12;
		for (Layer layer : layers) {
			double inf = layer.inflate * PX;
			// paume : du poignet, un peu épaissie vers le dos de la main
			box(pose, vc, cam, arm.wrist, t, r, f, thick + inf, wide + inf, -0.3 * PX - inf, palmLen + inf, layer, dx, 8, 10, false, true, handColor,
					handLight);
			// doigts : pliés de curl vers la paume (agrippe) ou un peu vers l'arrière (paume qui pousse)
			Vec3 base = arm.wrist.add(t.scale(palmLen - 0.2 * PX));
			Vec3 pn = arm.right ? r.scale(-1) : r;   // normale de la paume
			Vec3 ft = t.scale(Math.cos(curl)).add(pn.scale(Math.sin(curl))).normalize();
			Vec3 fr = perp(r, ft);
			Vec3 ff = fr.cross(ft).normalize();
			box(pose, vc, cam, base, ft, fr, ff, thick * 0.8 + inf, wide * 0.95 + inf, -inf, fingerLen + inf, layer, dx, 10, 12, true, false,
					handColor, handLight);
			// pouce : à la base de la paume, côté intérieur, écarté vers l'avant
			Vec3 tb = arm.wrist.add(t.scale(palmLen * 0.35)).add(f.scale(wide - 0.4 * PX * k));
			Vec3 tt = t.scale(0.55).add(f.scale(0.65)).add(pn.scale(0.35)).normalize();
			Vec3 tr = perp(r, tt);
			Vec3 tf = tr.cross(tt).normalize();
			box(pose, vc, cam, tb, tt, tr, tf, 0.55 * PX * k + inf, 0.6 * PX * k + inf, -inf, 2.0 * PX * k + inf, layer, dx, 9, 11, true, false,
					handColor, handLight);
		}
	}

	/** Produit de deux couleurs RGB (teinte). */
	static int mul(int a, int b) {
		int r = (a >> 16 & 255) * (b >> 16 & 255) / 255, g = (a >> 8 & 255) * (b >> 8 & 255) / 255, bl = (a & 255) * (b & 255) / 255;
		return r << 16 | g << 8 | bl;
	}

	static int lerpRgb(int a, int b, float k) {
		int r = (int) Mth.lerp(k, a >> 16 & 255, b >> 16 & 255), g = (int) Mth.lerp(k, a >> 8 & 255, b >> 8 & 255);
		int bl = (int) Mth.lerp(k, a & 255, b & 255);
		return r << 16 | g << 8 | bl;
	}

	// ================================================================== tube

	/** Courbe échantillonnée : points, tangentes, repères, abscisses ; abscisse du coude, biseau du coude. */
	static final class Tube {
		final int n, elbowIndex;
		final Vec3[] p, t, r;
		final double[] s;
		final double length, elbowS;
		/** Biseau au coude : axe (dans le plan du pli) et facteur d'élargissement de la section. */
		final Vec3 miterAxis;
		final double miter;

		private Tube(int n, Vec3[] p, Vec3[] t, Vec3[] r, double[] s, int elbowIndex, Vec3 miterAxis, double miter) {
			this.n = n;
			this.p = p;
			this.t = t;
			this.r = r;
			this.s = s;
			this.length = s[n];
			this.elbowIndex = elbowIndex;
			this.elbowS = s[elbowIndex];
			this.miterAxis = miterAxis;
			this.miter = miter;
		}

		static Tube build(ElasticArm arm, Vec3 side) {
			Vec3 S = arm.shoulder, E = arm.elbow, W = arm.wrist;
			double l1 = S.distanceTo(E), l2 = E.distanceTo(W);
			if (l1 + l2 < 0.02) {
				return null;
			}
			if (l1 < 1.0E-4) {
				E = S.lerp(W, 0.4);
				l1 = S.distanceTo(E);
				l2 = E.distanceTo(W);
			}
			if (l2 < 1.0E-4) {
				E = S.lerp(W, 0.6);
				l1 = S.distanceTo(E);
				l2 = E.distanceTo(W);
			}
			Vec3 d1 = E.subtract(S).normalize(), d2 = W.subtract(E).normalize();
			Vec3 bis = norm(d1.add(d2), d2);
			double sharp = Mth.clamp(arm.elbowSharp, 0, 1);
			Vec3 t0 = norm(arm.startDir, d1);
			Vec3 tW = arm.shape == ElasticArm.FIST ? norm(arm.handAxis, d2) : d2;
			// poignées : nulles au coude plié (deux segments droits), un tiers de segment pour un bras de caoutchouc
			Vec3 a1 = S.add(t0.scale(l1 / 3.0)), a2 = E.subtract(bis.scale(l1 / 3.0 * (1 - sharp)));
			Vec3 b1 = E.add(bis.scale(l2 / 3.0 * (1 - sharp))), b2 = W.subtract(tW.scale(l2 / 3.0));
			int n1 = Mth.clamp((int) Math.ceil(l1 / 0.09), 6, 40), n2 = Mth.clamp((int) Math.ceil(l2 / 0.09), 6, 40);
			int n = n1 + n2;
			Vec3[] b = new Vec3[n + 1];
			for (int i = 0; i <= n1; i++) {
				b[i] = bezier(S, a1, a2, E, i / (double) n1);
			}
			for (int i = 1; i <= n2; i++) {
				b[n1 + i] = bezier(E, b1, b2, W, i / (double) n2);
			}
			// ondulation : nulle aux deux bouts (le bras reste attaché à l'épaule et au poing)
			if (Math.abs(arm.waveAmp) > 1.0E-4) {
				double[] sb = lengths(b);
				Vec3[] tb = tangents(b, n1, bis);
				Vec3[] rb = frames(b, tb, side);
				double total = Math.max(1.0E-6, sb[n]);
				Vec3[] d = new Vec3[n + 1];
				for (int i = 0; i <= n; i++) {
					double u = sb[i] / total;
					double env = Math.sin(Math.PI * u);
					double off = arm.waveAmp * Math.sin(Mth.TWO_PI * arm.waveCount * u - arm.wavePhase) * env;
					Vec3 f = rb[i].cross(tb[i]);
					Vec3 w = rb[i].scale(Math.cos(arm.waveTwist)).add(f.scale(Math.sin(arm.waveTwist)));
					d[i] = b[i].add(w.scale(off));
				}
				b = d;
			}
			Vec3[] t = tangents(b, n1, null);
			Vec3[] r = frames(b, t, side);
			// biseau du coude plié : la section du pli s'élargit dans le plan du pli (1 / cos de la moitié de l'angle)
			Vec3 miterAxis = null;
			double miter = 1;
			double cos = Mth.clamp(d1.dot(d2), -1, 1);
			if (sharp > 0.05 && cos < 0.995) {
				Vec3 nrm = d1.cross(d2);
				if (nrm.lengthSqr() > 1.0E-8) {
					Vec3 te = t[n1];
					miterAxis = perp(nrm.normalize().cross(te), te);
					double half = Math.acos(cos) * 0.5;
					miter = 1 + (1 / Math.max(0.35, Math.cos(half)) - 1) * sharp;
				}
			}
			return new Tube(n, b, t, r, lengths(b), n1, miterAxis, miter);
		}
	}

	/** Correspondance abscisse -> ligne du skin d'un segment : lignes d'extrémité à leur taille, milieu étiré. */
	private static void rows(java.util.List<double[]> out, double sa, double sb, double ra, double rb, double na, double nb) {
		double len = sb - sa;
		double natural = (rb - ra) * PX;
		if (len <= natural + 1.0E-6 || len <= (na + nb) * PX + 1.0E-6) {
			out.add(new double[] {sb, rb});
			return;
		}
		out.add(new double[] {sa + na * PX, ra + na});
		out.add(new double[] {sb - nb * PX, rb - nb});
		out.add(new double[] {sb, rb});
	}

	private static void emitTube(PoseStack.Pose pose, VertexConsumer vc, Vec3 cam, ElasticArm arm, Tube tube, Layer layer, int dx, int color,
			Light light, int parts) {
		double length = tube.length;
		double row0 = arm.shoulderCap ? 2 : 0;
		java.util.List<double[]> marks = new java.util.ArrayList<>();
		marks.add(new double[] {0, row0});
		rows(marks, 0, tube.elbowS, row0, 6, 1, 0.5);
		rows(marks, tube.elbowS, length, 6, 8, 0.5, 0.5);
		double seg = Math.max(MAX_SEGMENT, length / MAX_RINGS);
		java.util.List<double[]> rings = new java.util.ArrayList<>();
		for (int i = 0; i + 1 < marks.size(); i++) {
			double[] a = marks.get(i), b = marks.get(i + 1);
			int partsN = Math.max(1, (int) Math.ceil((b[0] - a[0]) / seg));
			for (int j = 0; j < partsN; j++) {
				double f = j / (double) partsN;
				rings.add(new double[] {Mth.lerp(f, a[0], b[0]), Mth.lerp(f, a[1], b[1])});
			}
		}
		rings.add(marks.get(marks.size() - 1));
		int count = rings.size();
		Vec3[][] corners = new Vec3[count][];
		Vec3[] rn = new Vec3[count], fn = new Vec3[count];
		int[] lights = new int[count];
		double[] rs = new double[count], rr = new double[count];
		int seg0 = 0;
		double inf = layer.inflate * PX;
		for (int i = 0; i < count; i++) {
			double s = rings.get(i)[0];
			rs[i] = s;
			rr[i] = rings.get(i)[1];
			while (seg0 < tube.n - 1 && tube.s[seg0 + 1] < s) {
				seg0++;
			}
			double span = tube.s[seg0 + 1] - tube.s[seg0];
			double f = span < 1.0E-9 ? 0 : Mth.clamp((s - tube.s[seg0]) / span, 0, 1);
			Vec3 pos = tube.p[seg0].lerp(tube.p[seg0 + 1], f);
			Vec3 t = tube.t[seg0].lerp(tube.t[seg0 + 1], f).normalize();
			boolean atElbow = Math.abs(s - tube.elbowS) < 1.0E-5;
			if (atElbow) {
				pos = tube.p[tube.elbowIndex];
				t = tube.t[tube.elbowIndex];
			}
			Vec3 r = perp(tube.r[seg0].lerp(tube.r[seg0 + 1], f), t);
			Vec3 fr = r.cross(t).normalize();
			double u = length < 1.0E-6 ? 0 : s / length;
			double w = arm.width * (1.0 - arm.thin * Math.pow(Math.max(0, Math.sin(Math.PI * u)), 0.6));
			double hx = dx * 0.5 * PX * w + inf, hz = 2 * PX * w + inf;
			Vec3[] c = {
					r.scale(hx).subtract(fr.scale(hz)),   // arrière droit
					r.scale(hx).add(fr.scale(hz)),        // avant droit
					r.scale(-hx).add(fr.scale(hz)),       // avant gauche
					r.scale(-hx).subtract(fr.scale(hz))};  // arrière gauche
			for (int k = 0; k < 4; k++) {
				if (atElbow && tube.miterAxis != null) {
					c[k] = c[k].add(tube.miterAxis.scale(c[k].dot(tube.miterAxis) * (tube.miter - 1)));
				}
				c[k] = pos.add(c[k]);
			}
			corners[i] = c;
			rn[i] = r;
			fn[i] = fr;
			lights[i] = light.at(pos);
		}
		// faces : côté droit du joueur, avant, côté gauche, arrière (ordre de la boîte UV du bras dans le skin)
		double[] uc = {layer.u0, layer.u0 + 4, layer.u0 + 4 + dx, layer.u0 + 8 + dx, layer.u0 + 8 + 2 * dx};
		double vTop = layer.v0 + 4;
		for (int i = 0; i + 1 < count; i++) {
			boolean upper = rs[i + 1] <= tube.elbowS + 1.0E-6;
			if ((parts & (upper ? UPPER_PART : LOWER_PART)) == 0) {
				continue;
			}
			double va = (vTop + rr[i]) / 64.0, vb = (vTop + rr[i + 1]) / 64.0;
			for (int face = 0; face < 4; face++) {
				int c0 = face, c1 = (face + 1) % 4;
				double ua = uc[face] / 64.0, ub = uc[face + 1] / 64.0;
				Vec3 na = faceNormal(face, rn[i], fn[i]), nb = faceNormal(face, rn[i + 1], fn[i + 1]);
				vertex(pose, vc, cam, corners[i][c0], color, ua, va, lights[i], na);
				vertex(pose, vc, cam, corners[i][c1], color, ub, va, lights[i], na);
				vertex(pose, vc, cam, corners[i + 1][c1], color, ub, vb, lights[i + 1], nb);
				vertex(pose, vc, cam, corners[i + 1][c0], color, ua, vb, lights[i + 1], nb);
			}
		}
	}

	private static Vec3 faceNormal(int face, Vec3 r, Vec3 f) {
		return switch (face) {
			case 0 -> r;
			case 1 -> f;
			case 2 -> r.scale(-1);
			default -> f.scale(-1);
		};
	}

	// ================================================================== boîtes (main, épaule)

	/**
	 * Pavé d'axes t (longueur, de a à b depuis c), r (demi-largeur hx) et f (demi-profondeur hz) ; côtés texturés avec les
	 * lignes rowA..rowB du bras ; bout +t = dessous du bras (la main), bout -t = dessus.
	 */
	static void box(PoseStack.Pose pose, VertexConsumer vc, Vec3 cam, Vec3 c, Vec3 t, Vec3 r, Vec3 f, double hx, double hz, double a,
			double b, Layer layer, int dx, int rowA, int rowB, boolean bottom, boolean top, int color, int light) {
		Vec3 ca = c.add(t.scale(a)), cb = c.add(t.scale(b));
		Vec3[] ra = ring(ca, r, f, hx, hz), rb = ring(cb, r, f, hx, hz);
		double[] uc = {layer.u0, layer.u0 + 4, layer.u0 + 4 + dx, layer.u0 + 8 + dx, layer.u0 + 8 + 2 * dx};
		double va = (layer.v0 + 4 + rowA) / 64.0, vb = (layer.v0 + 4 + rowB) / 64.0;
		for (int face = 0; face < 4; face++) {
			int c0 = face, c1 = (face + 1) % 4;
			double ua = uc[face] / 64.0, ub = uc[face + 1] / 64.0;
			Vec3 n = faceNormal(face, r, f);
			vertex(pose, vc, cam, ra[c0], color, ua, va, light, n);
			vertex(pose, vc, cam, ra[c1], color, ub, va, light, n);
			vertex(pose, vc, cam, rb[c1], color, ub, vb, light, n);
			vertex(pose, vc, cam, rb[c0], color, ua, vb, light, n);
		}
		double v0 = layer.v0 / 64.0, v1 = (layer.v0 + 4) / 64.0;
		if (bottom) {
			// bout de la main : dessous du bras (jointures)
			double u0 = (layer.u0 + 4 + dx) / 64.0, u1 = (layer.u0 + 4 + 2 * dx) / 64.0;
			vertex(pose, vc, cam, rb[1], color, u0, v0, light, t);
			vertex(pose, vc, cam, rb[2], color, u1, v0, light, t);
			vertex(pose, vc, cam, rb[3], color, u1, v1, light, t);
			vertex(pose, vc, cam, rb[0], color, u0, v1, light, t);
		}
		if (top) {
			double u0 = (layer.u0 + 4) / 64.0, u1 = (layer.u0 + 4 + dx) / 64.0;
			double w0 = v0, w1 = v1;
			if (rowA >= 8) {
				// poignet (côté bras) : la peau de la main, pas le dessus de l'épaule (souvent la couleur de la manche), qui se
				// verrait autour d'un bras étiré plus fin que la main
				w0 = va;
				w1 = vb;
			}
			Vec3 n = t.scale(-1);
			vertex(pose, vc, cam, ra[1], color, u0, w1, light, n);
			vertex(pose, vc, cam, ra[2], color, u1, w1, light, n);
			vertex(pose, vc, cam, ra[3], color, u1, w0, light, n);
			vertex(pose, vc, cam, ra[0], color, u0, w0, light, n);
		}
	}

	private static Vec3[] ring(Vec3 c, Vec3 r, Vec3 f, double hx, double hz) {
		return new Vec3[] {
				c.add(r.scale(hx)).subtract(f.scale(hz)),
				c.add(r.scale(hx)).add(f.scale(hz)),
				c.subtract(r.scale(hx)).add(f.scale(hz)),
				c.subtract(r.scale(hx)).subtract(f.scale(hz))};
	}

	private static void vertex(PoseStack.Pose pose, VertexConsumer vc, Vec3 cam, Vec3 p, int color, double u, double v, int light, Vec3 n) {
		if (lightAxis != null) {
			// rotation de Rodrigues : la direction de la caméra devient « le haut » pour l'éclairage
			n = n.scale(lightCos).add(lightAxis.cross(n).scale(lightSin)).add(lightAxis.scale(lightAxis.dot(n) * (1 - lightCos)));
		}
		vc.addVertex(pose, (float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z)).setColor(color).setUv((float) u, (float) v)
				.setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, (float) n.x, (float) n.y, (float) n.z);
	}

	// ================================================================== géométrie

	/** Points de la ligne centrale du bras (épaule -> poignet), pour le mode debug et les flammes. */
	public static Vec3[] centerline(ElasticArm arm) {
		Vec3 side = arm.side == null || arm.side.lengthSqr() < 1.0E-6 ? new Vec3(1, 0, 0) : arm.side.normalize();
		Tube tube = Tube.build(arm, side);
		if (tube == null) {
			return new Vec3[] {arm.shoulder, arm.wrist};
		}
		return tube.p;
	}

	static Vec3 bezier(Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, double t) {
		double u = 1 - t;
		return p0.scale(u * u * u).add(p1.scale(3 * u * u * t)).add(p2.scale(3 * u * t * t)).add(p3.scale(t * t * t));
	}

	private static double[] lengths(Vec3[] p) {
		double[] s = new double[p.length];
		for (int i = 1; i < p.length; i++) {
			s[i] = s[i - 1] + p[i].distanceTo(p[i - 1]);
		}
		return s;
	}

	/** Tangentes : différences centrées dans chaque segment ; au coude (indice split), la bissectrice (ou bis si donnée). */
	private static Vec3[] tangents(Vec3[] p, int split, Vec3 bis) {
		int n = p.length - 1;
		Vec3[] t = new Vec3[n + 1];
		for (int i = 0; i <= n; i++) {
			int lo = Math.max(0, i - 1), hi = Math.min(n, i + 1);
			if (i == split) {
				Vec3 a = p[i].subtract(p[lo]), b = p[hi].subtract(p[i]);
				Vec3 d = (a.lengthSqr() > 1.0E-12 ? a.normalize() : Vec3.ZERO).add(b.lengthSqr() > 1.0E-12 ? b.normalize() : Vec3.ZERO);
				t[i] = bis != null ? bis : d.lengthSqr() < 1.0E-12 ? (i > 0 ? t[i - 1] : new Vec3(0, -1, 0)) : d.normalize();
				continue;
			}
			if (i < split) {
				hi = Math.min(hi, split);
			} else {
				lo = Math.max(lo, split);
			}
			Vec3 d = p[hi].subtract(p[lo]);
			t[i] = d.lengthSqr() < 1.0E-12 ? (i > 0 ? t[i - 1] : new Vec3(0, -1, 0)) : d.normalize();
		}
		return t;
	}

	/** Repères à rotation minimale (double réflexion) : le bras ne se vrille pas en suivant la courbe. */
	private static Vec3[] frames(Vec3[] p, Vec3[] t, Vec3 side) {
		int n = p.length - 1;
		Vec3[] r = new Vec3[n + 1];
		r[0] = perp(side, t[0]);
		for (int i = 0; i < n; i++) {
			Vec3 v1 = p[i + 1].subtract(p[i]);
			double c1 = v1.dot(v1);
			if (c1 < 1.0E-12) {
				r[i + 1] = perp(r[i], t[i + 1]);
				continue;
			}
			Vec3 rl = r[i].subtract(v1.scale(2.0 / c1 * v1.dot(r[i])));
			Vec3 tl = t[i].subtract(v1.scale(2.0 / c1 * v1.dot(t[i])));
			Vec3 v2 = t[i + 1].subtract(tl);
			double c2 = v2.dot(v2);
			r[i + 1] = c2 < 1.0E-12 ? rl : rl.subtract(v2.scale(2.0 / c2 * v2.dot(rl)));
			r[i + 1] = perp(r[i + 1], t[i + 1]);
		}
		return r;
	}

	/** v rendu perpendiculaire à t et normé (avec un repli si v est parallèle à t). */
	public static Vec3 perp(Vec3 v, Vec3 t) {
		Vec3 r = v.subtract(t.scale(v.dot(t)));
		if (r.lengthSqr() < 1.0E-8) {
			Vec3 alt = Math.abs(t.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
			r = alt.subtract(t.scale(alt.dot(t)));
		}
		return r.normalize();
	}

	public static Vec3 norm(Vec3 v, Vec3 fallback) {
		if (v != null && v.lengthSqr() > 1.0E-10) {
			return v.normalize();
		}
		return fallback != null && fallback.lengthSqr() > 1.0E-10 ? fallback.normalize() : new Vec3(0, -1, 0);
	}
}
