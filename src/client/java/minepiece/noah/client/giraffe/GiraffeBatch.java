package minepiece.noah.client.giraffe;

import java.util.Arrays;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.MinePiece;
import minepiece.noah.client.gura.GuraMesh;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.resources.Identifier;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Lot des quads translucides des effets du Ushi Ushi no Mi pour une image : tous sur UNE texture (l'atlas peint dans
 * Blender, textures/fx/ushi/atlas.png), triés du plus loin au plus près, puis envoyés en un seul rendu. En 26.3 les rendus
 * translucides écrivent la profondeur : sans ce tri, un effet proche masquerait ceux qui sont derrière lui.
 * Positions relatives à la caméra. Normale (0, 1, 0) partout : aucune face assombrie par l'éclairage.
 */
final class GiraffeBatch {
	static final Identifier ATLAS = MinePiece.id("textures/fx/ushi/atlas.png");
	private static final float SIZE = 512.0F;

	/** Zone de l'atlas (coordonnées 0..1), avec une marge pour que le filtrage ne déborde pas sur la voisine. */
	record Reg(float u0, float v0, float u1, float v1) {
		static Reg px(int x0, int y0, int x1, int y1) {
			return new Reg((x0 + 1.0F) / SIZE, (y0 + 1.0F) / SIZE, (x1 - 1.0F) / SIZE, (y1 - 1.0F) / SIZE);
		}

		float u(float s) {
			return u0 + (u1 - u0) * s;
		}

		float v(float t) {
			return v0 + (v1 - v0) * t;
		}
	}

	// zones peintes par tools/blender/make_giraffe_attacks.py (REG)
	static final Reg BLADE = Reg.px(0, 0, 256, 64);
	static final Reg BAND = Reg.px(256, 0, 512, 64);
	static final Reg GLOW = Reg.px(0, 64, 256, 128);
	static final Reg WIND = Reg.px(256, 64, 512, 128);
	static final Reg RING = Reg.px(0, 128, 512, 160);
	static final Reg SHOCK = Reg.px(0, 160, 256, 192);
	static final Reg CUT = Reg.px(256, 160, 512, 192);
	static final Reg STREAK = Reg.px(0, 192, 256, 208);
	static final Reg SPARK = Reg.px(256, 192, 320, 256);
	static final Reg DISC = Reg.px(320, 192, 384, 256);
	static final Reg SHOCKRING = Reg.px(384, 256, 512, 384);
	static final Reg CRACK = Reg.px(128, 384, 256, 512);
	static final Reg SQUARECRACK = Reg.px(256, 384, 384, 512);
	static final Reg[] DUST = {Reg.px(0, 256, 128, 384), Reg.px(128, 256, 256, 384), Reg.px(256, 256, 384, 384), Reg.px(0, 384, 128, 512)};
	/** Zone de chaque genre de sommet des maillages .gmesh (GiraffeMesh.SHEET...). */
	static final Reg[] MESH_REG = {BLADE, BAND, GLOW, WIND, SHOCK, STREAK};

	private float[] pos = new float[1024 * 12];
	private float[] tex = new float[1024 * 8];
	private int[] col = new int[1024 * 4];
	private float[] depth = new float[1024];
	private int n;
	Quaternionf camRot = new Quaternionf();

	int size() {
		return n;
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

	/** Quad (4 sommets, coordonnées locales 0..1 dans la zone r). */
	void quad(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float dx, float dy, float dz,
			Reg r, float ua, float va, float ub, float vb, float uc, float vc, float ud, float vd, int ca, int cb, int cc, int cd) {
		if (((ca | cb | cc | cd) >>> 24) == 0) {
			return;   // entièrement transparent
		}
		ensure();
		int p = n * 12;
		pos[p] = ax; pos[p + 1] = ay; pos[p + 2] = az;
		pos[p + 3] = bx; pos[p + 4] = by; pos[p + 5] = bz;
		pos[p + 6] = cx; pos[p + 7] = cy; pos[p + 8] = cz;
		pos[p + 9] = dx; pos[p + 10] = dy; pos[p + 11] = dz;
		int t = n * 8;
		tex[t] = r.u(ua); tex[t + 1] = r.v(va);
		tex[t + 2] = r.u(ub); tex[t + 3] = r.v(vb);
		tex[t + 4] = r.u(uc); tex[t + 5] = r.v(vc);
		tex[t + 6] = r.u(ud); tex[t + 7] = r.v(vd);
		int c = n * 4;
		col[c] = ca; col[c + 1] = cb; col[c + 2] = cc; col[c + 3] = cd;
		float mx = (ax + bx + cx + dx) * 0.25F, my = (ay + by + cy + dy) * 0.25F, mz = (az + bz + cz + dz) * 0.25F;
		depth[n] = mx * mx + my * my + mz * mz;
		n++;
	}

	void quad(Vector3f a, Vector3f b, Vector3f c, Vector3f d, Reg r, float u0, float v0, float u1, float v1, int ca, int cb, int cc, int cd) {
		quad(a.x, a.y, a.z, b.x, b.y, b.z, c.x, c.y, c.z, d.x, d.y, d.z, r, u0, v0, u1, v0, u1, v1, u0, v1, ca, cb, cc, cd);
	}

	/** Bande de p0 à p1 étalée selon side (demi-largeurs w0, w1) ; u le long (u0 -> u1), v en travers. */
	void strip(Vector3f p0, Vector3f p1, Vector3f side, float w0, float w1, int c0, int c1, Reg r, float u0, float u1) {
		quad(p0.x - side.x * w0, p0.y - side.y * w0, p0.z - side.z * w0,
				p1.x - side.x * w1, p1.y - side.y * w1, p1.z - side.z * w1,
				p1.x + side.x * w1, p1.y + side.y * w1, p1.z + side.z * w1,
				p0.x + side.x * w0, p0.y + side.y * w0, p0.z + side.z * w0,
				r, u0, 0, u1, 0, u1, 1, u0, 1, c0, c1, c1, c0);
	}

	/** Trait face à la caméra de p0 à p1. */
	void streak(Vector3f p0, Vector3f p1, float w0, float w1, int c0, int c1, Reg r) {
		Vector3f d = new Vector3f(p1).sub(p0);
		Vector3f mid = new Vector3f(p0).add(p1).mul(0.5F);
		Vector3f side = d.cross(mid);
		if (side.lengthSquared() < 1.0E-10F) {
			return;
		}
		side.normalize();
		strip(p0, p1, side, w0, w1, c0, c1, r, 0, 1);
	}

	/** Carré face à la caméra (demi-côté size), tourné de roll. */
	void billboard(Vector3f c, float size, float roll, int color, Reg r) {
		float cr = (float) Math.cos(roll) * size, sr = (float) Math.sin(roll) * size;
		Vector3f a = new Vector3f(cr, sr, 0).rotate(camRot);
		Vector3f b = new Vector3f(-sr, cr, 0).rotate(camRot);
		quad(c.x - a.x - b.x, c.y - a.y - b.y, c.z - a.z - b.z,
				c.x + a.x - b.x, c.y + a.y - b.y, c.z + a.z - b.z,
				c.x + a.x + b.x, c.y + a.y + b.y, c.z + a.z + b.z,
				c.x - a.x + b.x, c.y - a.y + b.y, c.z - a.z + b.z,
				r, 0, 1, 1, 1, 1, 0, 0, 0, color, color, color, color);
	}

	/** Carré à plat dans le plan (a, b) centré en c (décalques au sol ou au mur, ondes). */
	void flat(Vector3f c, Vector3f a, Vector3f b, float half, int color, Reg r) {
		float ax = a.x * half, ay = a.y * half, az = a.z * half, bx = b.x * half, by = b.y * half, bz = b.z * half;
		quad(c.x - ax - bx, c.y - ay - by, c.z - az - bz,
				c.x + ax - bx, c.y + ay - by, c.z + az - bz,
				c.x + ax + bx, c.y + ay + by, c.z + az + bz,
				c.x - ax + bx, c.y - ay + by, c.z - az + bz,
				r, 0, 0, 1, 0, 1, 1, 0, 1, color, color, color, color);
	}

	/**
	 * Couronne horizontale de r0 à r1 autour de c : u le long du tour (la zone est répétée uRep fois : segs multiple de
	 * uRep), décalée de shift segments ; v de l'intérieur (cIn) à l'extérieur (cOut).
	 */
	void annulus(Vector3f c, float r0, float r1, int cIn, int cOut, Reg r, int segs, int uRep, int shift) {
		int per = Math.max(1, segs / Math.max(1, uRep));
		for (int s = 0; s < segs; s++) {
			double a0 = s * Math.PI * 2 / segs, a1 = (s + 1) * Math.PI * 2 / segs;
			float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
			int k = Math.floorMod(s + shift, per);
			float u0 = k / (float) per, u1 = (k + 1) / (float) per;
			quad(c.x + c0 * r0, c.y, c.z + s0 * r0, c.x + c1 * r0, c.y, c.z + s1 * r0, c.x + c1 * r1, c.y, c.z + s1 * r1,
					c.x + c0 * r1, c.y, c.z + s0 * r1, r, u0, 0, u1, 0, u1, 1, u0, 1, cIn, cIn, cOut, cOut);
		}
	}

	/**
	 * Maillage Blender : sommet (x, y, z) -> o + ex·x·sx + ey·y·sy + ez·z·sz ; couleur du genre k : rgb[k] (multipliée par
	 * l'alpha du sommet et alpha).
	 */
	void mesh(GiraffeMesh m, Vector3f o, Vector3f ex, Vector3f ey, Vector3f ez, float sx, float sy, float sz, int[] rgb, float alpha) {
		if (m == null || alpha <= 0.004F) {
			return;
		}
		float[] w = new float[m.n * 3];
		for (int i = 0; i < m.n; i++) {
			float x = m.pos[i * 3] * sx, y = m.pos[i * 3 + 1] * sy, z = m.pos[i * 3 + 2] * sz;
			w[i * 3] = o.x + ex.x * x + ey.x * y + ez.x * z;
			w[i * 3 + 1] = o.y + ex.y * x + ey.y * y + ez.y * z;
			w[i * 3 + 2] = o.z + ex.z * x + ey.z * y + ez.z * z;
		}
		for (int q = 0; q < m.nq; q++) {
			int i0 = m.quad[q * 4], i1 = m.quad[q * 4 + 1], i2 = m.quad[q * 4 + 2], i3 = m.quad[q * 4 + 3];
			int k = m.kind[i0];
			Reg r = MESH_REG[Math.min(MESH_REG.length - 1, k)];
			int c = rgb[Math.min(rgb.length - 1, k)];
			quad(w[i0 * 3], w[i0 * 3 + 1], w[i0 * 3 + 2], w[i1 * 3], w[i1 * 3 + 1], w[i1 * 3 + 2],
					w[i2 * 3], w[i2 * 3 + 1], w[i2 * 3 + 2], w[i3 * 3], w[i3 * 3 + 1], w[i3 * 3 + 2], r,
					m.uv[i0 * 2], m.uv[i0 * 2 + 1], m.uv[i1 * 2], m.uv[i1 * 2 + 1], m.uv[i2 * 2], m.uv[i2 * 2 + 1], m.uv[i3 * 2], m.uv[i3 * 2 + 1],
					GuraMesh.argb(clamp(m.alpha[i0] * alpha), c), GuraMesh.argb(clamp(m.alpha[i1] * alpha), c),
					GuraMesh.argb(clamp(m.alpha[i2] * alpha), c), GuraMesh.argb(clamp(m.alpha[i3] * alpha), c));
		}
	}

	private static float clamp(float a) {
		return Math.max(0.0F, Math.min(1.0F, a));
	}

	/** Trie (du plus loin au plus près) et envoie tout le lot ; le lot est vidé. */
	void submit(PoseStack ps, SubmitNodeCollector collector) {
		if (n == 0) {
			return;
		}
		int count = n;
		long[] keys = new long[count];
		for (int i = 0; i < count; i++) {
			// tri décroissant sur la distance : clé = (bits de la distance inversés) << 20 | indice
			keys[i] = ((long) (Integer.MAX_VALUE - Float.floatToIntBits(depth[i])) << 20) | i;
		}
		Arrays.sort(keys);
		float[] p = Arrays.copyOf(pos, count * 12);
		float[] t = Arrays.copyOf(tex, count * 8);
		int[] c = Arrays.copyOf(col, count * 4);
		n = 0;
		collector.submitCustomGeometry(ps, GuraMesh.glowType(ATLAS), (pose, vc) -> {
			for (long key : keys) {
				int q = (int) (key & 0xFFFFF);
				for (int k = 0; k < 4; k++) {
					GuraMesh.v(vc, pose, p[q * 12 + k * 3], p[q * 12 + k * 3 + 1], p[q * 12 + k * 3 + 2], c[q * 4 + k],
							t[q * 8 + k * 2], t[q * 8 + k * 2 + 1], 0.0F, 1.0F, 0.0F, GuraMesh.FULL_BRIGHT);
				}
			}
		});
	}
}
