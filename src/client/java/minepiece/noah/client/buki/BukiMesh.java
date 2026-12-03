package minepiece.noah.client.buki;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Buki Buki no Mi : maillages des armes (triangles, couleurs par face, matières) construits une fois, puis dessinés en
 * style dessin animé : deux aplats (ombre / lumière), reflets nets sur le métal, fin trait d'encre au bord et contour noir
 * par coque gonflée (faces arrière). Rendu en RenderTypes.entityCutoutCull(WHITE) : il écrit la profondeur et masque les faces
 * arrière (entityCutout ne les masque pas en 26.3 : la coque recouvrirait tout), ce qui fait apparaître la coque du
 * contour seulement autour de la silhouette. Normale (0, 1, 0) : pleine lumière de Minecraft, les ombres sont faites ici.
 */
final class BukiMesh {
	static final Identifier WHITE = MinePiece.id("textures/fx/buki/white.png");
	/** Matières : métal (reflets nets), mat (tissu, cuir, peau), lumineux (pas d'ombre). */
	static final byte METAL = 0, MATTE = 1, GLOW = 2;
	/** Lumière principale (en haut, un peu de côté), axes du monde. */
	static final Vector3f LIGHT = new Vector3f(0.35F, 0.86F, 0.37F).normalize();
	static final int INK = 0x0C0C12;

	final float[] pos;     // 3 sommets x 3 par triangle
	final float[] nrm;     // normales lisses par sommet
	final float[] shell;   // normales moyennées (contour sans fentes aux arêtes vives)
	final int[] color;     // une couleur par triangle
	final byte[] mat;
	final int tris;
	/** Étendue du maillage le long de +Y (la vague de Haki part du bas : genou, coude, garde, tuyère). */
	final float minY, maxY;

	private BukiMesh(float[] pos, float[] nrm, float[] shell, int[] color, byte[] mat, int tris) {
		this.pos = pos;
		this.nrm = nrm;
		this.shell = shell;
		this.color = color;
		this.mat = mat;
		this.tris = tris;
		float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
		for (int i = 1; i < tris * 9; i += 3) {
			lo = Math.min(lo, pos[i]);
			hi = Math.max(hi, pos[i]);
		}
		this.minY = lo;
		this.maxY = Math.max(lo + 1.0E-3F, hi);
	}

	// ================================================================== rendu

	/** Filtre de triangles (par exemple : ne pas dessiner ce qui est collé à la caméra). */
	interface Clip {
		boolean skip(float x, float y, float z);
	}

	/**
	 * Dessine le maillage. m : repère du maillage -> monde relatif à la caméra (axes du monde). outline : épaisseur du contour
	 * dans les unités du maillage (0 : aucun). tint : multiplie les couleurs (0xFFFFFF : aucun). light : lumière du monde.
	 */
	void emit(VertexConsumer vc, Matrix4f m, float outline, int tint, int light, Clip clip) {
		emit(vc, m, outline, tint, light, clip, 0.0F);
	}

	/**
	 * Comme emit, avec la Buki-morphose : whiten (0..1) change l'arme en masse blanche lumineuse aux ombres bleu pâle et au
	 * contour bleuté (la partie du corps en train de se transformer, comme dans l'anime).
	 */
	void emit(VertexConsumer vc, Matrix4f m, float outline, int tint, int light, Clip clip, float whiten) {
		emit(vc, m, outline, tint, light, clip, whiten, 0.0F, false);
	}

	/**
	 * Comme emit, avec en plus le Haki de l'Armement : haki (0..1) recouvre l'arme d'un noir satiné aux reflets violets,
	 * par une vague qui part du bas du maillage (+Y) vers son bout ; king : imprégnation du Haki des Rois (noir aux
	 * reflets et au contour rouge sang). La Buki-morphose (whiten) passe par-dessus.
	 */
	void emit(VertexConsumer vc, Matrix4f m, float outline, int tint, int light, Clip clip, float whiten, float haki, boolean king) {
		Matrix3f nm = new Matrix3f(m).invert().transpose();
		float front = haki * 1.35F, span = maxY - minY;
		Vector3f[] p = {new Vector3f(), new Vector3f(), new Vector3f()};
		Vector3f[] n = {new Vector3f(), new Vector3f(), new Vector3f()};
		for (int t = 0; t < tris; t++) {
			int o = t * 9;
			for (int k = 0; k < 3; k++) {
				int i = o + k * 3;
				m.transformPosition(pos[i], pos[i + 1], pos[i + 2], p[k]);
				nm.transform(nrm[i], nrm[i + 1], nrm[i + 2], n[k]);
				float l = n[k].length();
				if (l > 1.0E-6F) {
					n[k].div(l);
				}
			}
			if (clip != null) {
				float cx = (p[0].x + p[1].x + p[2].x) / 3, cy = (p[0].y + p[1].y + p[2].y) / 3, cz = (p[0].z + p[1].z + p[2].z) / 3;
				if (clip.skip(cx, cy, cz)) {
					continue;
				}
			}
			int base = mul(color[t], tint);
			int c0 = shade(base, mat[t], n[0], p[0]), c1 = shade(base, mat[t], n[1], p[1]), c2 = shade(base, mat[t], n[2], p[2]);
			if (haki > 0.01F && mat[t] != GLOW) {
				float k0 = coat(front, (pos[o + 1] - minY) / span), k1 = coat(front, (pos[o + 4] - minY) / span),
						k2 = coat(front, (pos[o + 7] - minY) / span);
				c0 = mix(c0, haki(n[0], p[0], king), k0);
				c1 = mix(c1, haki(n[1], p[1], king), k1);
				c2 = mix(c2, haki(n[2], p[2], king), k2);
			}
			if (whiten > 0.01F) {
				c0 = mix(c0, white(n[0], p[0]), whiten);
				c1 = mix(c1, white(n[1], p[1]), whiten);
				c2 = mix(c2, white(n[2], p[2]), whiten);
			}
			vertex(vc, p[0], c0, light);
			vertex(vc, p[1], c1, light);
			vertex(vc, p[2], c2, light);
			vertex(vc, p[2], c2, light);
		}
		if (outline <= 0) {
			return;
		}
		// contour : coque gonflée, faces retournées, encre (bleutée pendant la Buki-morphose)
		int ink = mix(king && haki > 0.5F ? 0x6A0816 : INK, 0x8FB2D8, whiten);
		Vector3f q = new Vector3f();
		for (int t = 0; t < tris; t++) {
			if (mat[t] == GLOW) {
				continue;
			}
			int o = t * 9;
			if (clip != null) {
				m.transformPosition(pos[o + 3], pos[o + 4], pos[o + 5], q);
				if (clip.skip(q.x, q.y, q.z)) {
					continue;
				}
			}
			for (int k : new int[] {0, 2, 1, 1}) {
				int i = o + k * 3;
				m.transformPosition(pos[i] + shell[i] * outline, pos[i + 1] + shell[i + 1] * outline, pos[i + 2] + shell[i + 2] * outline, q);
				vertex(vc, q, ink, light);
			}
		}
	}

	/** Vague de Haki : 1 derrière le front de la vague (u : position le long de l'arme, 0 base .. 1 bout), fondu sur 0,35. */
	static float coat(float front, float u) {
		return Mth.clamp((front - u) / 0.35F, 0, 1);
	}

	/**
	 * Haki de l'Armement (comme les sabres recouverts du mod) : noir satiné, lumière violet sombre, reflet net lilas, liseré
	 * violet au bord de la silhouette ; Haki des Rois : mêmes noirs, reflets et liseré rouge sang.
	 */
	static int haki(Vector3f n, Vector3f p, boolean king) {
		Vector3f v = new Vector3f(p).negate();
		if (v.lengthSquared() < 1.0E-6F) {
			v.set(0, 0, 1);
		}
		v.normalize();
		float nl = n.dot(LIGHT);
		int c = mix(0x0A070E, king ? 0x1C0E14 : 0x221634, step(-0.22F, -0.08F, nl));
		c = mix(c, king ? 0x3E141E : 0x46306E, step(0.55F, 0.7F, nl) * 0.6F);
		Vector3f h = new Vector3f(LIGHT).add(v).normalize();
		c = mix(c, king ? 0xFF6070 : 0xCDB8FF, step(0.9F, 0.935F, n.dot(h)) * 0.85F);
		float nv = Math.abs(n.dot(v));
		return mix(c, king ? 0xD0182E : 0x7650D0, step(0.32F, 0.12F, nv) * 0.75F);
	}

	/** Masse blanche de la Buki-morphose : blanc bleuté, ombre bleu pâle, bord qui brille. */
	static int white(Vector3f n, Vector3f p) {
		Vector3f v = new Vector3f(p).negate();
		if (v.lengthSquared() < 1.0E-6F) {
			v.set(0, 0, 1);
		}
		v.normalize();
		float lit = step(-0.25F, -0.05F, n.dot(LIGHT));
		int c = mix(0xAEC4DE, 0xF6FAFF, lit);
		float nv = Math.abs(n.dot(v));
		return mix(c, 0xFFFFFF, step(0.35F, 0.12F, nv) * 0.8F);
	}

	private static void vertex(VertexConsumer vc, Vector3f p, int rgb, int light) {
		vc.addVertex(p.x, p.y, p.z).setColor(0xFF000000 | rgb).setUv(0.5F, 0.5F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
				.setNormal(0, 1, 0);
	}

	/** Dessin animé : ombre franche, reflets nets (métal), fin trait d'encre au bord de la silhouette. */
	static int shade(int base, byte mat, Vector3f n, Vector3f p) {
		if (mat == GLOW) {
			return base;
		}
		Vector3f v = new Vector3f(p).negate();
		if (v.lengthSquared() < 1.0E-6F) {
			v.set(0, 0, 1);
		}
		v.normalize();
		float nl = n.dot(LIGHT);
		float lit = step(-0.22F, -0.08F, nl);
		int shadow = mix(scale(base, 0.52F), 0x1A2238, 0.12F);
		int c = mix(shadow, base, lit);
		if (mat == METAL) {
			c = mix(c, scale(base, 1.28F), step(0.62F, 0.7F, nl) * 0.55F);
			Vector3f h = new Vector3f(LIGHT).add(v).normalize();
			c = mix(c, 0xFFFFFF, step(0.9F, 0.935F, n.dot(h)) * 0.8F);
			// reflet du ciel, net, sur les faces tournées vers le haut et vers soi
			c = mix(c, 0xE8F0FF, step(0.82F, 0.86F, n.y) * step(0.3F, 0.5F, n.dot(v)) * 0.25F);
		}
		float nv = Math.abs(n.dot(v));
		return mix(c, INK, step(0.3F, 0.14F, nv) * 0.6F);
	}

	// ================================================================== couleurs

	static float step(float e0, float e1, float x) {
		float t = Mth.clamp((x - e0) / (e1 - e0), 0, 1);
		return t * t * (3 - 2 * t);
	}

	static int mix(int a, int b, float t) {
		t = Mth.clamp(t, 0, 1);
		int ar = a >> 16 & 255, ag = a >> 8 & 255, ab = a & 255;
		int br = b >> 16 & 255, bg = b >> 8 & 255, bb = b & 255;
		return (int) (ar + (br - ar) * t) << 16 | (int) (ag + (bg - ag) * t) << 8 | (int) (ab + (bb - ab) * t);
	}

	static int scale(int rgb, float k) {
		int r = Math.min(255, (int) ((rgb >> 16 & 255) * k)), g = Math.min(255, (int) ((rgb >> 8 & 255) * k)),
				b = Math.min(255, (int) ((rgb & 255) * k));
		return r << 16 | g << 8 | b;
	}

	static int mul(int a, int b) {
		if ((b & 0xFFFFFF) == 0xFFFFFF) {
			return a & 0xFFFFFF;
		}
		int r = (a >> 16 & 255) * (b >> 16 & 255) / 255, g = (a >> 8 & 255) * (b >> 8 & 255) / 255, bl = (a & 255) * (b & 255) / 255;
		return r << 16 | g << 8 | bl;
	}

	// ================================================================== construction

	static final class Builder {
		private float[] pos = new float[9 * 256], nrm = new float[9 * 256];
		private int[] col = new int[256];
		private byte[] mats = new byte[256];
		private int tris;
		int color = 0xFFFFFF;
		byte mat = METAL;
		private Matrix4f xf = new Matrix4f();
		private final ArrayDeque<Matrix4f> stack = new ArrayDeque<>();

		Builder color(int rgb, byte m) {
			color = rgb;
			mat = m;
			return this;
		}

		Builder push() {
			stack.push(new Matrix4f(xf));
			return this;
		}

		Builder pop() {
			xf = stack.pop();
			return this;
		}

		Builder translate(float x, float y, float z) {
			xf.translate(x, y, z);
			return this;
		}

		Builder rotX(float a) {
			xf.rotateX(a);
			return this;
		}

		Builder rotY(float a) {
			xf.rotateY(a);
			return this;
		}

		Builder rotZ(float a) {
			xf.rotateZ(a);
			return this;
		}

		Builder scale(float x, float y, float z) {
			xf.scale(x, y, z);
			return this;
		}

		void tri(Vector3f a, Vector3f b, Vector3f c, Vector3f na, Vector3f nb, Vector3f nc) {
			if (tris * 9 + 9 > pos.length) {
				pos = Arrays.copyOf(pos, pos.length * 2);
				nrm = Arrays.copyOf(nrm, nrm.length * 2);
				col = Arrays.copyOf(col, col.length * 2);
				mats = Arrays.copyOf(mats, mats.length * 2);
			}
			Matrix3f nmat = new Matrix3f(xf).invert().transpose();
			Vector3f[] ps = {a, b, c}, ns = {na, nb, nc};
			for (int k = 0; k < 3; k++) {
				Vector3f p = xf.transformPosition(new Vector3f(ps[k]));
				Vector3f n = nmat.transform(new Vector3f(ns[k])).normalize();
				int o = tris * 9 + k * 3;
				pos[o] = p.x;
				pos[o + 1] = p.y;
				pos[o + 2] = p.z;
				nrm[o] = n.x;
				nrm[o + 1] = n.y;
				nrm[o + 2] = n.z;
			}
			col[tris] = color;
			mats[tris] = mat;
			tris++;
		}

		/** Triangle à face plate (normale calculée, sens trigonométrique vu de l'extérieur). */
		void flat(Vector3f a, Vector3f b, Vector3f c) {
			Vector3f n = new Vector3f(b).sub(a).cross(new Vector3f(c).sub(a));
			if (n.lengthSquared() < 1.0E-12F) {
				return;
			}
			n.normalize();
			tri(a, b, c, n, n, n);
		}

		void flatQuad(Vector3f a, Vector3f b, Vector3f c, Vector3f d) {
			flat(a, b, c);
			flat(a, c, d);
		}

		/** Quadrilatère plat tourné vers out (repère courant) : le sens des sommets est corrigé au besoin. */
		void face(Vector3f a, Vector3f b, Vector3f c, Vector3f d, Vector3f out) {
			Vector3f n = new Vector3f(b).sub(a).cross(new Vector3f(c).sub(a));
			if (n.lengthSquared() < 1.0E-12F) {
				n = new Vector3f(c).sub(a).cross(new Vector3f(d).sub(a));
			}
			if (n.dot(out) < 0) {
				flatQuad(a, d, c, b);
			} else {
				flatQuad(a, b, c, d);
			}
		}

		/** Triangle plat tourné vers out. */
		void faceTri(Vector3f a, Vector3f b, Vector3f c, Vector3f out) {
			Vector3f n = new Vector3f(b).sub(a).cross(new Vector3f(c).sub(a));
			if (n.dot(out) < 0) {
				flat(a, c, b);
			} else {
				flat(a, b, c);
			}
		}

		void quad(Vector3f a, Vector3f b, Vector3f c, Vector3f d, Vector3f na, Vector3f nb, Vector3f nc, Vector3f nd) {
			tri(a, b, c, na, nb, nc);
			tri(a, c, d, na, nc, nd);
		}

		/** Boîte alignée (dans le repère courant). */
		void box(float x0, float y0, float z0, float x1, float y1, float z1) {
			Vector3f[] v = new Vector3f[8];
			for (int i = 0; i < 8; i++) {
				v[i] = new Vector3f((i & 1) == 0 ? x0 : x1, (i & 2) == 0 ? y0 : y1, (i & 4) == 0 ? z0 : z1);
			}
			// sens trigonométrique vu de l'extérieur (faces avant pour le masquage des faces arrière)
			flatQuad(v[0], v[2], v[3], v[1]);   // z0
			flatQuad(v[4], v[5], v[7], v[6]);   // z1
			flatQuad(v[0], v[4], v[6], v[2]);   // x0
			flatQuad(v[1], v[3], v[7], v[5]);   // x1
			flatQuad(v[0], v[1], v[5], v[4]);   // y0
			flatQuad(v[2], v[6], v[7], v[3]);   // y1
		}

		/**
		 * Tour autour de l'axe Y : profil (rayon, hauteur) du bas vers le haut, seg côtés, phase de départ. Normales lisses
		 * autour de l'axe (sauf si flatSides) ; disques de fermeture aux bouts de rayon non nul.
		 */
		void lathe(float[][] prof, int seg, float phase, boolean flatSides, boolean caps) {
			int n = prof.length;
			for (int i = 0; i + 1 < n; i++) {
				float r0 = prof[i][0], y0 = prof[i][1], r1 = prof[i + 1][0], y1 = prof[i + 1][1];
				float dr = r1 - r0, dy = y1 - y0;
				float len = (float) Math.sqrt(dr * dr + dy * dy);
				if (len < 1.0E-6F) {
					continue;
				}
				float ny = -dr / len, nr = dy / len;   // normale du profil (vers l'extérieur)
				for (int s = 0; s < seg; s++) {
					float a0 = phase + s * Mth.TWO_PI / seg, a1 = phase + (s + 1) * Mth.TWO_PI / seg;
					Vector3f p00 = rp(r0, y0, a0), p01 = rp(r0, y0, a1), p10 = rp(r1, y1, a0), p11 = rp(r1, y1, a1);
					if (flatSides) {
						flatQuad(p00, p10, p11, p01);
					} else {
						Vector3f n0 = new Vector3f(Mth.cos(a0) * nr, ny, Mth.sin(a0) * nr), n1 = new Vector3f(Mth.cos(a1) * nr, ny, Mth.sin(a1) * nr);
						quad(p00, p10, p11, p01, n0, n0, n1, n1);
					}
				}
			}
			if (caps) {
				if (prof[0][0] > 1.0E-4F) {
					disc(prof[0][0], prof[0][1], seg, phase, false);
				}
				if (prof[n - 1][0] > 1.0E-4F) {
					disc(prof[n - 1][0], prof[n - 1][1], seg, phase, true);
				}
			}
		}

		/** Disque horizontal (vers le haut si up). */
		void disc(float r, float y, int seg, float phase, boolean up) {
			Vector3f c = new Vector3f(0, y, 0);
			for (int s = 0; s < seg; s++) {
				float a0 = phase + s * Mth.TWO_PI / seg, a1 = phase + (s + 1) * Mth.TWO_PI / seg;
				if (up) {
					flat(c, rp(r, y, a1), rp(r, y, a0));
				} else {
					flat(c, rp(r, y, a0), rp(r, y, a1));
				}
			}
		}

		/** Cylindre d'axe Y (de y0 à y1). */
		void cylinder(float r, float y0, float y1, int seg, boolean flatSides) {
			lathe(new float[][] {{r, y0}, {r, y1}}, seg, 0, flatSides, true);
		}

		private static Vector3f rp(float r, float y, float a) {
			return new Vector3f(Mth.cos(a) * r, y, Mth.sin(a) * r);
		}

		BukiMesh build() {
			float[] p = Arrays.copyOf(pos, tris * 9), n = Arrays.copyOf(nrm, tris * 9);
			// normales du contour : moyenne des normales des sommets confondus
			Map<Long, Vector3f> acc = new HashMap<>();
			for (int i = 0; i < tris * 3; i++) {
				acc.computeIfAbsent(key(p, i * 3), k -> new Vector3f()).add(n[i * 3], n[i * 3 + 1], n[i * 3 + 2]);
			}
			float[] sh = new float[tris * 9];
			for (int i = 0; i < tris * 3; i++) {
				Vector3f s = acc.get(key(p, i * 3));
				Vector3f d = s.lengthSquared() < 1.0E-8F ? new Vector3f(n[i * 3], n[i * 3 + 1], n[i * 3 + 2]) : new Vector3f(s).normalize();
				sh[i * 3] = d.x;
				sh[i * 3 + 1] = d.y;
				sh[i * 3 + 2] = d.z;
			}
			return new BukiMesh(p, n, sh, Arrays.copyOf(col, tris), Arrays.copyOf(mats, tris), tris);
		}

		private static long key(float[] p, int o) {
			long x = Math.round(p[o] * 2000.0), y = Math.round(p[o + 1] * 2000.0), z = Math.round(p[o + 2] * 2000.0);
			return (x & 0x1FFFFF) << 42 | (y & 0x1FFFFF) << 21 | (z & 0x1FFFFF);
		}
	}
}
