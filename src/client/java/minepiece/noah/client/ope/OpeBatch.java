package minepiece.noah.client.ope;

import java.util.Arrays;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.MinePiece;
import minepiece.noah.client.gura.GuraMesh;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Lot des quads translucides de l'Ope Ope no Mi pour une image (dôme de la ROOM et effets des techniques) : tous sur UNE
 * texture (atlas dessiné par tools/ope/MakeOpeArt.java, textures/fx/ope/atlas.png), triés du plus loin au plus près puis
 * envoyés en un seul rendu.
 * <p>
 * Rendu « faisceau de balise translucide » : sans lumière (l'énergie de la ROOM luit pareil sous tous les angles), mélange
 * par l'alpha et SANS écriture de profondeur. Le dôme peut donc envelopper toute la scène sans cacher la pluie, les
 * particules ou les autres effets qui sont derrière sa paroi. Chaque quad est envoyé une seule fois, tourné vers la
 * caméra : qu'il y ait élimination des faces arrière ou non, il n'est jamais doublé.
 * Positions relatives à la caméra.
 */
final class OpeBatch {
	static final Identifier ATLAS = MinePiece.id("textures/fx/ope/atlas.png");
	private static final float W = 512.0F, H = 256.0F;

	/** Zone de l'atlas (0..1), avec une marge d'un texel pour que le filtrage ne déborde pas sur la voisine. */
	record Reg(float u0, float v0, float u1, float v1) {
		static Reg px(int x0, int y0, int x1, int y1) {
			return new Reg((x0 + 1.0F) / W, (y0 + 1.0F) / H, (x1 - 1.0F) / W, (y1 - 1.0F) / H);
		}

		float u(float s) {
			return u0 + (u1 - u0) * s;
		}

		float v(float t) {
			return v0 + (v1 - v0) * t;
		}
	}

	// zones de tools/ope/MakeOpeArt.java
	static final Reg DISC = Reg.px(0, 0, 64, 64);
	static final Reg SPARK = Reg.px(64, 0, 128, 64);
	static final Reg RING = Reg.px(128, 0, 192, 64);
	/** Blanc uni (paroi du dôme) : on n'en prend que le milieu. */
	static final Reg SOLID = Reg.px(208, 16, 240, 48);
	static final Reg BOLT = Reg.px(256, 0, 512, 32);
	static final Reg FRAME = Reg.px(192, 64, 256, 128);
	static final Reg BLADE = Reg.px(0, 64, 192, 128);
	static final Reg RAYS = Reg.px(256, 32, 384, 160);
	static final Reg DUST = Reg.px(384, 32, 480, 128);
	/** Bande de l'anneau tourbillon de la charge de la ROOM (u le long de l'anneau, sans couture ; v de l'intérieur à l'extérieur). */
	static final Reg VORTEX = Reg.px(0, 160, 512, 224);

	private float[] pos = new float[512 * 12];
	private float[] tex = new float[512 * 8];
	private int[] col = new int[512 * 4];
	private float[] depth = new float[512];
	private int n;
	Quaternionf camRot = new Quaternionf();
	/** Texture du lot : l'atlas, ou une autre (la fumée du Gamma Knife : OpeGamma.SMOKE). */
	private final Identifier texture;

	OpeBatch() {
		this(ATLAS);
	}

	OpeBatch(Identifier texture) {
		this.texture = texture;
	}

	private void ensure() {
		if (n < depth.length) {
			return;
		}
		int cap = depth.length * 2;
		pos = Arrays.copyOf(pos, cap * 12);
		tex = Arrays.copyOf(tex, cap * 8);
		col = Arrays.copyOf(col, cap * 4);
		depth = Arrays.copyOf(depth, cap);
	}

	/** Quad a, b, c, d (coordonnées de texture locales à la zone : a (0,0), b (1,0), c (1,1), d (0,1)). */
	void quad(Vector3f a, Vector3f b, Vector3f c, Vector3f d, Reg r, int ca, int cb, int cc, int cd) {
		quadUv(a, b, c, d, r, 0, 0, 1, 1, ca, cb, cc, cd);
	}

	/** Quad avec une sous-zone (s0, t0) - (s1, t1) de la zone r. */
	void quadUv(Vector3f a, Vector3f b, Vector3f c, Vector3f d, Reg r, float s0, float t0, float s1, float t1, int ca, int cb, int cc, int cd) {
		if (((ca | cb | cc | cd) >>> 24) == 0) {
			return;
		}
		ensure();
		int p = n * 12;
		pos[p] = a.x; pos[p + 1] = a.y; pos[p + 2] = a.z;
		pos[p + 3] = b.x; pos[p + 4] = b.y; pos[p + 5] = b.z;
		pos[p + 6] = c.x; pos[p + 7] = c.y; pos[p + 8] = c.z;
		pos[p + 9] = d.x; pos[p + 10] = d.y; pos[p + 11] = d.z;
		int t = n * 8;
		tex[t] = r.u(s0); tex[t + 1] = r.v(t0);
		tex[t + 2] = r.u(s1); tex[t + 3] = r.v(t0);
		tex[t + 4] = r.u(s1); tex[t + 5] = r.v(t1);
		tex[t + 6] = r.u(s0); tex[t + 7] = r.v(t1);
		int k = n * 4;
		col[k] = ca; col[k + 1] = cb; col[k + 2] = cc; col[k + 3] = cd;
		float mx = (a.x + b.x + c.x + d.x) * 0.25F, my = (a.y + b.y + c.y + d.y) * 0.25F, mz = (a.z + b.z + c.z + d.z) * 0.25F;
		depth[n] = mx * mx + my * my + mz * mz;
		n++;
	}

	/** Rectangle centré en c, axes ax (u : de -ax à +ax) et ay (v : de -ay à +ay), déjà mis à l'échelle. */
	void rect(Vector3f c, Vector3f ax, Vector3f ay, Reg r, int color) {
		quad(new Vector3f(c).sub(ax).sub(ay), new Vector3f(c).add(ax).sub(ay), new Vector3f(c).add(ax).add(ay), new Vector3f(c).sub(ax).add(ay),
				r, color, color, color, color);
	}

	/** Carré à plat dans le plan (a, b) unitaires, demi-côté half, tourné de roll dans ce plan. */
	void flat(Vector3f c, Vector3f a, Vector3f b, float half, float roll, Reg r, int color) {
		float cr = (float) Math.cos(roll), sr = (float) Math.sin(roll);
		Vector3f ax = new Vector3f(a).mul(cr * half).add(new Vector3f(b).mul(sr * half));
		Vector3f ay = new Vector3f(b).mul(cr * half).sub(new Vector3f(a).mul(sr * half));
		rect(c, ax, ay, r, color);
	}

	/** Carré face à la caméra (demi-côté size), tourné de roll. */
	void billboard(Vector3f c, float size, float roll, Reg r, int color) {
		billboard(c, size, size, roll, r, color);
	}

	/** Rectangle face à la caméra (demi-côtés hw, hh), tourné de roll. */
	void billboard(Vector3f c, float hw, float hh, float roll, Reg r, int color) {
		float cr = (float) Math.cos(roll), sr = (float) Math.sin(roll);
		Vector3f a = new Vector3f(cr * hw, sr * hw, 0).rotate(camRot);
		Vector3f b = new Vector3f(-sr * hh, cr * hh, 0).rotate(camRot);
		rect(c, a, b, r, color);
	}

	/** Trait face à la caméra de p0 à p1 (u le long), demi-largeurs w0, w1. */
	void streak(Vector3f p0, Vector3f p1, float w0, float w1, int c0, int c1, Reg r) {
		Vector3f d = new Vector3f(p1).sub(p0);
		Vector3f mid = new Vector3f(p0).add(p1).mul(0.5F);
		Vector3f side = d.cross(mid);
		if (side.lengthSquared() < 1.0E-10F) {
			return;
		}
		side.normalize();
		quad(new Vector3f(p0).sub(new Vector3f(side).mul(w0)), new Vector3f(p1).sub(new Vector3f(side).mul(w1)),
				new Vector3f(p1).add(new Vector3f(side).mul(w1)), new Vector3f(p0).add(new Vector3f(side).mul(w0)), r, c0, c1, c1, c0);
	}

	/** Trie (du plus loin au plus près) et envoie tout le lot ; le lot est vidé. */
	void submit(PoseStack ps, SubmitNodeCollector collector) {
		if (n == 0) {
			return;
		}
		int count = n;
		long[] keys = new long[count];
		for (int i = 0; i < count; i++) {
			keys[i] = ((long) (Integer.MAX_VALUE - Float.floatToIntBits(depth[i])) << 20) | i;
		}
		Arrays.sort(keys);
		float[] p = Arrays.copyOf(pos, count * 12);
		float[] t = Arrays.copyOf(tex, count * 8);
		int[] c = Arrays.copyOf(col, count * 4);
		n = 0;
		collector.submitCustomGeometry(ps, RenderTypes.beaconBeam(texture, true), (pose, vc) -> {
			for (long key : keys) {
				int q = (int) (key & 0xFFFFF);
				int o = q * 12;
				// normale du quad (ordre a, b, c) : s'il tourne le dos à la caméra (à l'origine), on l'envoie à l'envers
				float e1x = p[o + 3] - p[o], e1y = p[o + 4] - p[o + 1], e1z = p[o + 5] - p[o + 2];
				float e2x = p[o + 6] - p[o], e2y = p[o + 7] - p[o + 1], e2z = p[o + 8] - p[o + 2];
				float nx = e1y * e2z - e1z * e2y, ny = e1z * e2x - e1x * e2z, nz = e1x * e2y - e1y * e2x;
				boolean front = -(nx * p[o] + ny * p[o + 1] + nz * p[o + 2]) >= 0.0F;
				for (int s = 0; s < 4; s++) {
					int k = front ? s : 3 - s;
					GuraMesh.v(vc, pose, p[o + k * 3], p[o + k * 3 + 1], p[o + k * 3 + 2], c[q * 4 + k],
							t[q * 8 + k * 2], t[q * 8 + k * 2 + 1], 0.0F, 1.0F, 0.0F, GuraMesh.FULL_BRIGHT);
				}
			}
		});
	}
}
