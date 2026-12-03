package minepiece.noah.client.gomu.arm;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Maillage d'un bras élastique : un tube CONTINU à section carrée (4 x 4 pixels, 3 x 4 pour les skins fins Alex), fait de
 * sections reliées qui suivent la tangente d'une courbe de Bézier (repères « à rotation minimale » : le bras ne se vrille
 * pas), plus un poing séparé qui garde sa taille, et, en 3e personne, le haut de l'épaule resté collé au corps.
 *
 * Texture : la vraie peau du joueur (64 x 64), seconde couche (manches) comprise, légèrement plus grande comme en jeu.
 * Le long du bras, chaque ligne du skin n'apparaît qu'UNE fois : le haut de l'épaule à sa taille normale, puis une ligne
 * du milieu du bras étirée sur toute la longueur (le caoutchouc garde la couleur et les motifs de chaque face, sans bandes
 * répétées), puis le bas de l'avant-bras à sa taille normale juste avant le poing ; le poing porte le bas de la manche et la
 * main (dessous du bras = jointures).
 */
public final class ElasticArmMesh {
	/** Un pixel du skin à l'échelle du joueur (le modèle du joueur est réduit à 15/16). */
	public static final double PX = 0.9375 / 16.0;
	private static final int SAMPLES = 48;
	private static final double MAX_SEGMENT = 0.18;
	/** 1re personne : rotation des normales (axe, cosinus, sinus) qui éclaire la face tournée vers la caméra comme un dessus. */
	private static Vec3 lightAxis;
	private static double lightCos = 1, lightSin;
	private static final int MAX_RINGS = 140;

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
	 * Écrit le bras (positions relatives à la caméra cam) dans vc. sleeve : seconde couche visible (option de skin du joueur).
	 */
	public static void emit(PoseStack.Pose pose, VertexConsumer vc, Vec3 cam, ElasticArm arm, boolean slim, boolean sleeve, Light light, int rgb) {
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
		Vec3 endDir = norm(arm.endDir, arm.fist.subtract(arm.shoulder));
		double palmLen = arm.palm ? 0.55 : 1.0;
		double fistHalfLen = 2 * PX * arm.fistScale * arm.fistStretch * palmLen;
		Vec3 p0 = arm.shoulder;
		Vec3 p3 = arm.fist.subtract(endDir.scale(fistHalfLen));

		// ---- 1. courbe de Bézier échantillonnée, ondulation, repères
		Tube tube = Tube.build(arm, p0, p3, endDir, side);
		Vec3 fistT = endDir, fistR = perp(side, endDir);
		if (tube != null) {
			fistT = tube.t[tube.n];
			fistR = tube.r[tube.n];
			for (Layer layer : layers) {
				emitTube(pose, vc, cam, arm, tube, layer, dx, color, light);
			}
		}
		// ---- 2. le poing (taille normale, ou paume ouverte)
		Vec3 fistF = fistR.cross(fistT).normalize();
		int fistLight = light.at(arm.fist);
		int fistColor = color;
		if (arm.fistGlow > 0.0F) {
			// poing chauffé : la peau vire au rouge orangé et s'éclaire elle-même (bloc et ciel au maximum)
			float g = Mth.clamp(arm.fistGlow, 0.0F, 1.0F);
			int hot = mul(rgb, 0xFF7A48);
			fistColor = (color & 0xFF000000) | lerpRgb(rgb & 0xFFFFFF, hot, g);
			int lit = (int) (15 * g);
			fistLight = Math.max(fistLight & 0xFFFF, lit << 4) | Math.max(fistLight >>> 16 & 0xFFFF, lit << 4) << 16;
		}
		for (Layer layer : layers) {
			double inf = layer.inflate * PX;
			double palmWide = arm.palm ? 1.3 : 1.0;
			double hx = dx * 0.5 * PX * arm.fistScale * palmWide + inf;
			double hz = 2 * PX * arm.fistScale * palmWide + inf;
			double hl = fistHalfLen + inf;
			box(pose, vc, cam, arm.fist, fistT, fistR, fistF, hx, hz, -hl, hl, layer, dx, 8, 12, true, true, fistColor, fistLight);
		}
		// ---- 3. 3e personne : le haut de l'épaule reste à sa place (2 pixels au-dessus du point d'attache)
		if (arm.shoulderCap && arm.capFront != null) {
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

	/** Courbe échantillonnée : points, tangentes, repères, abscisses curvilignes. */
	private static final class Tube {
		final int n;
		final Vec3[] p, t, r;
		final double[] s;
		final double length;

		private Tube(int n, Vec3[] p, Vec3[] t, Vec3[] r, double[] s) {
			this.n = n;
			this.p = p;
			this.t = t;
			this.r = r;
			this.s = s;
			this.length = s[n];
		}

		static Tube build(ElasticArm arm, Vec3 p0, Vec3 p3, Vec3 endDir, Vec3 side) {
			double chord = p0.distanceTo(p3);
			if (chord < 0.02) {
				return null;
			}
			Vec3 startDir = norm(arm.startDir, p3.subtract(p0));
			double h0 = arm.startLen >= 0 ? arm.startLen : chord / 3.0;
			double h3 = arm.endLen >= 0 ? arm.endLen : chord / 3.0;
			Vec3 p1 = p0.add(startDir.scale(h0));
			Vec3 p2 = p3.subtract(endDir.scale(h3));
			int n = SAMPLES;
			Vec3[] b = new Vec3[n + 1];
			for (int i = 0; i <= n; i++) {
				b[i] = bezier(p0, p1, p2, p3, i / (double) n);
			}
			// ondulation : nulle aux deux bouts (le bras reste attaché à l'épaule et au poing)
			if (Math.abs(arm.waveAmp) > 1.0E-4) {
				double[] sb = lengths(b);
				Vec3[] tb = tangents(b);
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
			Vec3[] t = tangents(b);
			Vec3[] r = frames(b, t, side);
			return new Tube(n, b, t, r, lengths(b));
		}
	}

	private static void emitTube(PoseStack.Pose pose, VertexConsumer vc, Vec3 cam, ElasticArm arm, Tube tube, Layer layer, int dx, int color,
			ElasticArmMesh.Light light) {
		double length = tube.length;
		// repères de texture (abscisse, ligne du bras 0..8) puis anneaux tous les MAX_SEGMENT au plus
		double row0 = arm.shoulderCap ? 2 : 0;
		double[] bs, br;
		double head = (5 - row0) * PX, tail = 2 * PX;
		if (length <= head + tail + PX) {
			bs = new double[] {0, length};
			br = new double[] {row0, 8};
		} else {
			// épaule (lignes row0..5) à sa taille, ligne 5 étirée sur tout le milieu, avant-bras (lignes 6..8) à sa taille
			bs = new double[] {0, head, head, length - tail, length - tail, length};
			br = new double[] {row0, 5, 5.5, 5.5, 6, 8};
		}
		double seg = Math.max(MAX_SEGMENT, length / MAX_RINGS);
		int count = 1;
		for (int i = 0; i + 1 < bs.length; i++) {
			count += Math.max(1, (int) Math.ceil((bs[i + 1] - bs[i]) / seg));
		}
		double[] rs = new double[count], rr = new double[count];
		int k = 0;
		for (int i = 0; i + 1 < bs.length; i++) {
			int parts = Math.max(1, (int) Math.ceil((bs[i + 1] - bs[i]) / seg));
			for (int j = 0; j < parts; j++) {
				double f = j / (double) parts;
				rs[k] = Mth.lerp(f, bs[i], bs[i + 1]);
				rr[k] = Mth.lerp(f, br[i], br[i + 1]);
				k++;
			}
		}
		rs[k] = length;
		rr[k] = br[br.length - 1];

		Vec3[][] corners = new Vec3[count][];
		Vec3[] rn = new Vec3[count], fn = new Vec3[count];
		int[] lights = new int[count];
		int seg0 = 0;
		double inf = layer.inflate * PX;
		for (int i = 0; i < count; i++) {
			double s = rs[i];
			while (seg0 < tube.n - 1 && tube.s[seg0 + 1] < s) {
				seg0++;
			}
			double span = tube.s[seg0 + 1] - tube.s[seg0];
			double f = span < 1.0E-9 ? 0 : Mth.clamp((s - tube.s[seg0]) / span, 0, 1);
			Vec3 pos = tube.p[seg0].lerp(tube.p[seg0 + 1], f);
			Vec3 t = tube.t[seg0].lerp(tube.t[seg0 + 1], f).normalize();
			Vec3 r = perp(tube.r[seg0].lerp(tube.r[seg0 + 1], f), t);
			Vec3 fr = r.cross(t).normalize();
			double u = length < 1.0E-6 ? 0 : s / length;
			double w = arm.width * (1.0 - arm.thin * Math.pow(Math.max(0, Math.sin(Math.PI * u)), 0.6));
			double hx = dx * 0.5 * PX * w + inf, hz = 2 * PX * w + inf;
			corners[i] = new Vec3[] {
					pos.add(r.scale(hx)).subtract(fr.scale(hz)),   // arrière droit
					pos.add(r.scale(hx)).add(fr.scale(hz)),        // avant droit
					pos.subtract(r.scale(hx)).add(fr.scale(hz)),   // avant gauche
					pos.subtract(r.scale(hx)).subtract(fr.scale(hz))};   // arrière gauche
			rn[i] = r;
			fn[i] = fr;
			lights[i] = light.at(pos);
		}
		// faces : côté droit du joueur, avant, côté gauche, arrière (ordre de la boîte UV du bras dans le skin)
		double[] uc = {layer.u0, layer.u0 + 4, layer.u0 + 4 + dx, layer.u0 + 8 + dx, layer.u0 + 8 + 2 * dx};
		double vTop = layer.v0 + 4;
		for (int i = 0; i + 1 < count; i++) {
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

	// ================================================================== boîtes (poing, épaule)

	/**
	 * Pavé centré en c, d'axes t (longueur, de a à b), r (largeur hx) et f (profondeur hz) ; côtés texturés avec les lignes
	 * rowA..rowB du bras ; bout +t = dessous du bras (la main), bout -t = dessus.
	 */
	private static void box(PoseStack.Pose pose, VertexConsumer vc, Vec3 cam, Vec3 c, Vec3 t, Vec3 r, Vec3 f, double hx, double hz, double a,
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
			// bout du poing : dessous du bras (jointures)
			double u0 = (layer.u0 + 4 + dx) / 64.0, u1 = (layer.u0 + 4 + 2 * dx) / 64.0;
			vertex(pose, vc, cam, rb[1], color, u0, v0, light, t);
			vertex(pose, vc, cam, rb[2], color, u1, v0, light, t);
			vertex(pose, vc, cam, rb[3], color, u1, v1, light, t);
			vertex(pose, vc, cam, rb[0], color, u0, v1, light, t);
		}
		if (top) {
			double u0 = (layer.u0 + 4) / 64.0, u1 = (layer.u0 + 4 + dx) / 64.0;
			Vec3 n = t.scale(-1);
			vertex(pose, vc, cam, ra[1], color, u0, v1, light, n);
			vertex(pose, vc, cam, ra[2], color, u1, v1, light, n);
			vertex(pose, vc, cam, ra[3], color, u1, v0, light, n);
			vertex(pose, vc, cam, ra[0], color, u0, v0, light, n);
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

	private static Vec3[] tangents(Vec3[] p) {
		int n = p.length - 1;
		Vec3[] t = new Vec3[n + 1];
		for (int i = 0; i <= n; i++) {
			Vec3 d = p[Math.min(n, i + 1)].subtract(p[Math.max(0, i - 1)]);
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
				r[i + 1] = r[i];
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
	static Vec3 perp(Vec3 v, Vec3 t) {
		Vec3 r = v.subtract(t.scale(v.dot(t)));
		if (r.lengthSqr() < 1.0E-8) {
			Vec3 alt = Math.abs(t.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
			r = alt.subtract(t.scale(alt.dot(t)));
		}
		return r.normalize();
	}

	static Vec3 norm(Vec3 v, Vec3 fallback) {
		if (v != null && v.lengthSqr() > 1.0E-10) {
			return v.normalize();
		}
		return fallback.lengthSqr() > 1.0E-10 ? fallback.normalize() : new Vec3(0, -1, 0);
	}
}
