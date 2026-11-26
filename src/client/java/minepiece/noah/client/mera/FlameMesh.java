package minepiece.noah.client.mera;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import minepiece.noah.client.gura.GuraMesh;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Géométrie procédurale du feu du Mera Mera no Mi (aucun cube, aucune particule vanilla pour la forme) :
 *  - LANGUE DE FEU : deux rubans croisés autour d'un axe courbe, effilés (base large, pointe fine), qui ondulent, se
 *    tordent sur eux-mêmes et vacillent ; texture de flamme en couches (cœur blanc-jaune → jaune → orange → rouge →
 *    rouge sombre aux pointes) ;
 *  - COQUE : sphère dont la surface bouillonne (bosses mouvantes), texture de feu qui défile vers le haut ;
 *  - SPIRALE : bande hélicoïdale qui monte en tournant (pilier) ;
 *  - TRAÎNÉE : rubans croisés qui ondulent derrière un projectile ;
 *  - BRAISES : petits éclats lumineux à trajectoire calculée (aucun état à stocker), qui disparaissent seuls ;
 *  - HALOS / ANNEAUX : lueur face caméra et couronnes (via GuraMesh).
 * Tout est pleinement éclairé et translucide (RenderTypes.entityTranslucentEmissive) : aucun shader requis, compatible
 * sans pack de shaders. Coordonnées en blocs dans le repère du PoseStack (relatives à la caméra).
 */
public final class FlameMesh {
	public static final Identifier FLAME = MinePiece.id("textures/fx/mera/flame.png");
	/** Planche de 8 images de flamme animée (sprites). */
	public static final Identifier SHEET = MinePiece.id("textures/fx/mera/flame_sheet.png");
	public static final Identifier SURFACE = MinePiece.id("textures/fx/mera/surface.png");
	public static final Identifier CORE = MinePiece.id("textures/fx/mera/core.png");
	public static final Identifier GLOW = MinePiece.id("textures/fx/mera/glow.png");
	public static final Identifier RING = MinePiece.id("textures/fx/mera/ring.png");
	public static final Identifier TRAIL = MinePiece.id("textures/fx/mera/trail.png");
	public static final Identifier EMBER = MinePiece.id("textures/fx/mera/ember.png");
	public static final Identifier SMOKE = MinePiece.id("textures/fx/mera/smoke.png");
	public static final Identifier SHOCK = MinePiece.id("textures/fx/mera/shock.png");

	public static final int FB = GuraMesh.FULL_BRIGHT;

	private FlameMesh() {}

	public static RenderType type(Identifier tex) {
		return RenderTypes.entityTranslucentEmissive(tex);
	}

	public static int argb(float a, int rgb) {
		return GuraMesh.argb(Mth.clamp(a, 0.0F, 1.0F), rgb);
	}

	/** Hachage déterministe (0..1) pour des variations stables d'une image à l'autre. */
	public static float hash(int n) {
		n = (n << 13) ^ n;
		n = n * (n * n * 15731 + 789221) + 1376312589;
		return ((n & 0x7FFFFFFF) / (float) 0x7FFFFFFF);
	}

	static void basis(Vector3f axis, Vector3f a, Vector3f b) {
		GuraMesh.basis(axis, a, b);
	}

	/**
	 * Faux par défaut (comportement d'origine). Vrai pendant qu'un appelant écrit ses flammes (le phénix complet, à
	 * l'intérieur de son rendu, puis remis à faux) : normale tournée vers le ciel, la flamme n'est plus assombrie selon sa
	 * direction par l'éclairage des entités (une langue de feu qui descend reste aussi lumineuse qu'une qui monte).
	 */
	public static boolean flatNormal;
	/** Tampon d'un quad (mode flatNormal) : chaque quad est écrit dans les deux sens (rendu qui élimine les faces arrière). */
	private static final Vector3f[] QP = {new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};
	private static final float[] QU = new float[4], QW = new float[4];
	private static final int[] QC = new int[4];
	private static int qn;

	/**
	 * Active / coupe le mode « feu sans ombre » : normale vers le ciel et chaque quad écrit dans les deux sens. À utiliser
	 * avec un rendu translucide qui élimine les faces arrière (RenderTypes.entityTranslucentCull) : de chaque côté, seule la
	 * face tournée vers la caméra est dessinée, éclairée comme l'endroit, sans doubler l'opacité.
	 */
	public static void flat(boolean on) {
		flatNormal = on;
		qn = 0;
	}

	private static void v(VertexConsumer vc, PoseStack.Pose pose, Vector3f p, int color, float u, float w, Vector3f n) {
		if (flatNormal) {
			QP[qn].set(p);
			QU[qn] = u;
			QW[qn] = w;
			QC[qn] = color;
			if (++qn == 4) {
				qn = 0;
				for (int i = 0; i < 4; i++) flatVertex(vc, pose, i);
				for (int i = 3; i >= 0; i--) flatVertex(vc, pose, i);
			}
			return;
		}
		GuraMesh.v(vc, pose, p.x, p.y, p.z, color, u, w, n.x, n.y, n.z, FB);
	}

	private static void flatVertex(VertexConsumer vc, PoseStack.Pose pose, int i) {
		vc.addVertex(pose, QP[i].x, QP[i].y, QP[i].z).setColor(QC[i]).setUv(QU[i], QW[i])
				.setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY).setLight(FB).setNormal(0.0F, 1.0F, 0.0F);
	}

	// ------------------------------------------------------------------ langue de feu

	/**
	 * Langue de feu de la base vers base + dir * len. Deux rubans croisés, axe courbe qui ondule (ampl. wave), torsion
	 * progressive, largeur maximale vers le premier quart puis effilement jusqu'à la pointe.
	 *
	 * @param seed  variation propre à cette langue (phase des ondulations, sens de torsion)
	 * @param segs  nombre de tronçons (LOD)
	 */
	public static void tongue(VertexConsumer vc, PoseStack.Pose pose, Vector3f base, Vector3f dir, float len, float width, float time,
			float seed, float wave, int color, int segs) {
		if (len <= 0.01F || width <= 0.005F) {
			return;
		}
		Vector3f a = new Vector3f(), b = new Vector3f();
		basis(dir, a, b);
		float twistDir = hash((int) (seed * 977)) > 0.5F ? 1.0F : -1.0F;
		Vector3f[] pts = new Vector3f[segs + 1];
		float[] wid = new float[segs + 1];
		float[] ang = new float[segs + 1];
		for (int i = 0; i <= segs; i++) {
			float s = i / (float) segs;
			float off1 = Mth.sin(time * 0.42F + s * 4.6F + seed * 6.1F) * wave * len * s;
			float off2 = Mth.cos(time * 0.33F + s * 3.8F + seed * 4.3F) * wave * len * s * 0.8F;
			// vacillement : la longueur respire
			float flick = 1.0F + 0.08F * Mth.sin(time * 0.9F + seed * 11.0F);
			pts[i] = new Vector3f(dir).mul(len * s * flick).add(base)
					.add(new Vector3f(a).mul(off1)).add(new Vector3f(b).mul(off2));
			float shape = (s < 0.22F ? 0.55F + 2.05F * s : 1.0F) * (float) Math.pow(1.0F - s, 0.85F);
			wid[i] = width * shape * (1.0F + 0.12F * Mth.sin(time * 1.3F + s * 7.0F + seed * 3.0F));
			ang[i] = twistDir * (s * 1.4F + time * 0.06F) + seed * 2.0F;
		}
		for (int plane = 0; plane < 2; plane++) {
			float pa = plane * Mth.HALF_PI;
			for (int i = 0; i < segs; i++) {
				Vector3f s0 = side(a, b, ang[i] + pa).mul(wid[i] * 0.5F);
				Vector3f s1 = side(a, b, ang[i + 1] + pa).mul(wid[i + 1] * 0.5F);
				float v0 = 1.0F - i / (float) segs, v1 = 1.0F - (i + 1) / (float) segs;
				v(vc, pose, new Vector3f(pts[i]).sub(s0), color, 0.0F, v0, dir);
				v(vc, pose, new Vector3f(pts[i + 1]).sub(s1), color, 0.0F, v1, dir);
				v(vc, pose, new Vector3f(pts[i + 1]).add(s1), color, 1.0F, v1, dir);
				v(vc, pose, new Vector3f(pts[i]).add(s0), color, 1.0F, v0, dir);
			}
		}
	}

	private static Vector3f side(Vector3f a, Vector3f b, float ang) {
		return new Vector3f(a).mul(Mth.cos(ang)).add(new Vector3f(b).mul(Mth.sin(ang)));
	}

	/**
	 * Couronne de langues de feu autour d'un centre : chacune part de la surface (rayon r) le long de la normale, se courbe
	 * dans le sens de rotation (protubérances qui « tournent » autour de la sphère) et respire.
	 */
	public static void corona(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float r, int count, float lenMul, float widthMul,
			float time, float spin, int color, int segs, int seedBase) {
		corona(vc, pose, c, r, count, lenMul, widthMul, time, spin, color, segs, seedBase, -2.0F);
	}

	/** Idem, sans les langues dont la normale descend sous minNormalY (vue du lanceur, sous le soleil). */
	public static void corona(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float r, int count, float lenMul, float widthMul,
			float time, float spin, int color, int segs, int seedBase, float minNormalY) {
		for (int i = 0; i < count; i++) {
			float h1 = hash(seedBase + i * 31), h2 = hash(seedBase + i * 57 + 7), h3 = hash(seedBase + i * 91 + 3);
			// répartition sur la sphère (spirale de Fibonacci) + rotation lente
			float y = 1.0F - 2.0F * (i + 0.5F) / count;
			float rad = Mth.sqrt(Math.max(0.0F, 1.0F - y * y));
			float th = i * 2.39996F + spin + h1 * 0.4F;
			Vector3f n = new Vector3f(Mth.cos(th) * rad, y, Mth.sin(th) * rad);
			if (y < minNormalY) {
				continue;
			}
			// les langues penchent vers le haut (le feu monte) et dans le sens de rotation
			Vector3f tang = new Vector3f(-Mth.sin(th), 0, Mth.cos(th));
			Vector3f d = new Vector3f(n).add(0, 0.45F, 0).add(tang.mul(0.35F)).normalize();
			float life = 0.6F + 0.4F * Mth.sin(time * (0.18F + 0.1F * h2) + h3 * 20.0F);   // jaillit et retombe
			float len = r * lenMul * (0.45F + 0.75F * h2) * life;
			Vector3f base = new Vector3f(n).mul(r * 0.9F).add(c);
			tongue(vc, pose, base, d, len, r * widthMul * (0.6F + 0.6F * h3), time, h1 * 10 + i, 0.22F, color, segs);
		}
	}

	// ------------------------------------------------------------------ coques et halos

	/** Coque bouillonnante (sphère déformée, texture qui défile vers le haut). */
	public static void shell(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float r, int color, int slices, int stacks,
			float time, float scrollSpeed, float deform) {
		GuraMesh.sphere(vc, pose, c, r, color, slices, stacks, time * 0.004F, -time * scrollSpeed, deform, time);
	}

	/** Lueur face caméra. */
	public static void glow(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float size, int color, Quaternionf cam, float roll) {
		GuraMesh.billboard(vc, pose, c, size, color, cam, roll);
	}

	/** Anneau de feu (couronne plane) perpendiculaire à axis. */
	public static void ring(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, Vector3f axis, float r0, float r1, int color, int segs,
			float spin, float wobble, float time) {
		GuraMesh.ring(vc, pose, c, axis, r0, r1, color, segs, spin, wobble, time);
	}

	// ------------------------------------------------------------------ traînée et spirale

	/**
	 * Traînée de feu derrière un projectile : deux rubans croisés de head vers head + back * len, qui s'élargissent puis
	 * s'effilent, ondulent ; texture trail.png (u le long, v en travers) qui défile.
	 */
	public static void trail(VertexConsumer vc, PoseStack.Pose pose, Vector3f head, Vector3f back, float len, float width, float time,
			int color, int segs, float seed) {
		Vector3f a = new Vector3f(), b = new Vector3f();
		basis(back, a, b);
		for (int plane = 0; plane < 2; plane++) {
			Vector3f side = plane == 0 ? a : b;
			for (int i = 0; i < segs; i++) {
				float s0 = i / (float) segs, s1 = (i + 1) / (float) segs;
				Vector3f p0 = point(head, back, a, b, len, s0, time, seed), p1 = point(head, back, a, b, len, s1, time, seed);
				float w0 = width * profile(s0), w1 = width * profile(s1);
				float u0 = s0 + time * 0.08F, u1 = s1 + time * 0.08F;
				v(vc, pose, new Vector3f(side).mul(-w0 * 0.5F).add(p0), color, u0, 0.0F, back);
				v(vc, pose, new Vector3f(side).mul(-w1 * 0.5F).add(p1), color, u1, 0.0F, back);
				v(vc, pose, new Vector3f(side).mul(w1 * 0.5F).add(p1), color, u1, 1.0F, back);
				v(vc, pose, new Vector3f(side).mul(w0 * 0.5F).add(p0), color, u0, 1.0F, back);
			}
		}
	}

	private static float profile(float s) {
		return (s < 0.2F ? 0.6F + 2.0F * s : 1.0F) * (1.0F - s * 0.85F);
	}

	private static Vector3f point(Vector3f head, Vector3f back, Vector3f a, Vector3f b, float len, float s, float time, float seed) {
		float o1 = Mth.sin(time * 0.5F + s * 6.0F + seed) * 0.12F * len * s;
		float o2 = Mth.cos(time * 0.4F + s * 5.0F + seed * 1.7F) * 0.12F * len * s;
		return new Vector3f(back).mul(len * s).add(head).add(new Vector3f(a).mul(o1)).add(new Vector3f(b).mul(o2));
	}

	/**
	 * Bande hélicoïdale qui monte autour de l'axe vertical (pilier) : de base (y0) à y0 + h, rayon r0 → r1, turns tours,
	 * bande de hauteur band ; la texture défile pour donner un feu qui monte.
	 */
	public static void spiral(VertexConsumer vc, PoseStack.Pose pose, Vector3f base, float h, float r0, float r1, float turns, float phase,
			float band, float time, int color, int segs) {
		for (int i = 0; i < segs; i++) {
			float s0 = i / (float) segs, s1 = (i + 1) / (float) segs;
			Vector3f p0 = helix(base, h, r0, r1, turns, phase, s0, time), p1 = helix(base, h, r0, r1, turns, phase, s1, time);
			float b0 = band * (0.5F + 0.5F * Mth.sin(s0 * Mth.PI)), b1 = band * (0.5F + 0.5F * Mth.sin(s1 * Mth.PI));
			Vector3f n = new Vector3f(p0).sub(base.x, p0.y, base.z).normalize();
			float u0 = s0 * 3.0F - time * 0.05F, u1 = s1 * 3.0F - time * 0.05F;
			v(vc, pose, new Vector3f(p0).add(0, -b0 * 0.5F, 0), color, u0, 1.0F, n);
			v(vc, pose, new Vector3f(p1).add(0, -b1 * 0.5F, 0), color, u1, 1.0F, n);
			v(vc, pose, new Vector3f(p1).add(0, b1 * 0.5F, 0), color, u1, 0.0F, n);
			v(vc, pose, new Vector3f(p0).add(0, b0 * 0.5F, 0), color, u0, 0.0F, n);
		}
	}

	private static Vector3f helix(Vector3f base, float h, float r0, float r1, float turns, float phase, float s, float time) {
		float ang = phase + s * turns * Mth.TWO_PI + time * 0.18F;
		float r = Mth.lerp(s, r0, r1) * (1.0F + 0.08F * Mth.sin(time * 0.7F + s * 9.0F));
		return new Vector3f(base).add(Mth.cos(ang) * r, h * s, Mth.sin(ang) * r);
	}

	// ------------------------------------------------------------------ sprites de flamme animés

	/** Nombre d'images de la planche flame_sheet.png. */
	public static final int SHEET_FRAMES = 8;

	/**
	 * Flamme animée (image n de la planche flame_sheet.png) en « sprite axial » : elle reste alignée sur son axe (up) et
	 * pivote autour de lui pour toujours faire face à la caméra : jamais vue par la tranche comme un plan plat, elle donne
	 * du volume quand on en superpose beaucoup. Coordonnées RELATIVES À LA CAMÉRA (caméra à l'origine).
	 *
	 * @param base  bas de la flamme ; elle monte de height le long de up
	 */
	public static void sprite(VertexConsumer vc, PoseStack.Pose pose, Vector3f base, Vector3f up, float height, float width, int color,
			int frame, boolean flip) {
		Vector3f toCam = new Vector3f(base).add(new Vector3f(up).mul(height * 0.5F)).negate();
		Vector3f right = new Vector3f(up).cross(toCam);
		if (right.lengthSquared() < 1.0E-6F) {
			Vector3f a = new Vector3f(), b = new Vector3f();
			basis(up, a, b);
			right = a;
		}
		right.normalize().mul(width * 0.5F);
		Vector3f top = new Vector3f(up).mul(height).add(base);
		int f = Math.floorMod(frame, SHEET_FRAMES);
		float u0 = f / (float) SHEET_FRAMES, u1 = (f + 1) / (float) SHEET_FRAMES;
		if (flip) {
			float tmp = u0;
			u0 = u1;
			u1 = tmp;
		}
		Vector3f n = new Vector3f(toCam).normalize();
		v(vc, pose, new Vector3f(base).sub(right), color, u0, 1.0F, n);
		v(vc, pose, new Vector3f(base).add(right), color, u1, 1.0F, n);
		v(vc, pose, new Vector3f(top).add(right), color, u1, 0.0F, n);
		v(vc, pose, new Vector3f(top).sub(right), color, u0, 0.0F, n);
	}

	// ------------------------------------------------------------------ volumes arrondis

	private static float sgnPow(float w, float e) {
		return Math.signum(w) * (float) Math.pow(Math.abs(w), e);
	}

	/**
	 * Superellipsoïde (« cube arrondi » quand e est petit, sphère pour e = 1) centré en c, demi-tailles hx / hy / hz,
	 * surface qui ondule (deform) ; texture qui défile. Sert à modeler des formes pleines (poing, doigts, pouce).
	 */
	public static void blob(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float hx, float hy, float hz, float e, int color,
			int slices, int stacks, float time, float scroll, float deform) {
		for (int j = 0; j < stacks; j++) {
			float t0 = -Mth.HALF_PI + Mth.PI * j / stacks, t1 = -Mth.HALF_PI + Mth.PI * (j + 1) / stacks;
			for (int i = 0; i < slices; i++) {
				float p0 = -Mth.PI + Mth.TWO_PI * i / slices, p1 = -Mth.PI + Mth.TWO_PI * (i + 1) / slices;
				Vector3f a = se(c, hx, hy, hz, e, t0, p0, time, deform), b = se(c, hx, hy, hz, e, t1, p0, time, deform);
				Vector3f d = se(c, hx, hy, hz, e, t1, p1, time, deform), f = se(c, hx, hy, hz, e, t0, p1, time, deform);
				float u0 = i / (float) slices + scroll, u1 = (i + 1) / (float) slices + scroll;
				float v0 = j / (float) stacks - time * 0.02F, v1 = (j + 1) / (float) stacks - time * 0.02F;
				Vector3f n = new Vector3f(a).sub(c).normalize();
				v(vc, pose, a, color, u0, v0, n);
				v(vc, pose, b, color, u0, v1, n);
				v(vc, pose, d, color, u1, v1, n);
				v(vc, pose, f, color, u1, v0, n);
			}
		}
	}

	private static Vector3f se(Vector3f c, float hx, float hy, float hz, float e, float th, float ph, float time, float deform) {
		float ct = Mth.cos(th), st = Mth.sin(th), cp = Mth.cos(ph), sp = Mth.sin(ph);
		float k = 1.0F + deform * (Mth.sin(cp * 3.0F + time * 0.8F) * Mth.cos(st * 4.0F - time * 0.6F));
		return new Vector3f(hx * sgnPow(ct, e) * sgnPow(cp, e) * k, hy * sgnPow(st, e) * k, hz * sgnPow(ct, e) * sgnPow(sp, e) * k).add(c);
	}

	// ------------------------------------------------------------------ braises

	/**
	 * Braises : count éclats issus de c, trajectoire calculée (vitesse initiale pseudo-aléatoire, gravité ou ascension),
	 * chacune renaît en boucle tous les life ticks. Aucun état : disparaît avec l'effet.
	 * @param gravity > 0 : retombent ; < 0 : montent (courants ascendants)
	 */
	public static void embers(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, int count, float speed, float gravity, float life,
			float time, float size, float fade, Quaternionf cam, int seedBase, boolean loop) {
		for (int i = 0; i < count; i++) {
			float h1 = hash(seedBase + i * 13), h2 = hash(seedBase + i * 29 + 1), h3 = hash(seedBase + i * 47 + 2);
			float t = loop ? ((time + h1 * life) % life) : time;
			if (t < 0 || t > life) {
				continue;
			}
			float th = h2 * Mth.TWO_PI, ph = (float) Math.acos(1.0F - 2.0F * h3);
			Vector3f d = new Vector3f(Mth.sin(ph) * Mth.cos(th), Mth.cos(ph), Mth.sin(ph) * Mth.sin(th));
			float sp = speed * (0.4F + 0.8F * h1);
			Vector3f p = new Vector3f(d).mul(sp * t).add(c).add(0, -0.5F * gravity * t * t * 0.02F, 0);
			float k = 1.0F - t / life;
			int col = argb(fade * k, k > 0.5F ? 0xFFE9A0 : 0xFF7A20);
			GuraMesh.billboard(vc, pose, p, size * (0.5F + 0.5F * k) * (0.6F + 0.8F * h2), col, cam, h1 * 6.0F);
		}
	}
}
