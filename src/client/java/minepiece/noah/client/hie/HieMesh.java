package minepiece.noah.client.hie;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.MinePiece;
import minepiece.noah.client.gura.GuraMesh;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * La matière du Hie Hie no Mi : glace FACETTÉE (chaque face a sa propre normale, comme un cristal taillé), construite à
 * chaque image puis rendue en deux passes :
 *  1. corps translucide éclairé par le jeu : bleu très pâle presque transparent de face, plus dense et blanc sur les
 *     tranches (effet de Fresnel), plus bleu profond dessous ;
 *  2. reflets (passe « eyes », mélange translucide) : éclat spéculaire net sur les facettes tournées vers le soleil, liseré lumineux, grain de
 *     givre (texture gloss.png).
 * Chaque sommet porte un poids « Haki » (glace offensive : lances, faisan, statues, pics) ; multiplié par la couverture de
 * Haki de l'Armement du lanceur (état synchronisé, HieFx.haki), il fait passer la glace au noir profond, presque opaque, à
 * reflets bleus. Textures : tools/MakeHieTextures.java.
 */
public final class HieMesh {
	public static final Identifier ICE = MinePiece.id("textures/fx/hie/ice.png");
	public static final Identifier GLOSS = MinePiece.id("textures/fx/hie/gloss.png");
	static final int FULL_BRIGHT = 0xF000F0;
	/** Direction de la lumière des reflets (le soleil, haut et de côté). */
	private static final Vector3f LIGHT = new Vector3f(0.36F, 0.86F, 0.36F).normalize();

	private HieMesh() {}

	public static RenderType type() {
		return RenderTypes.entityTranslucent(ICE);
	}

	static RenderType glossType() {
		return RenderTypes.eyes(GLOSS);
	}

	// ================================================================== maillage d'une image

	/** Maillage de glace d'un effet pour une image (positions relatives à la caméra). Un nouvel objet par effet et par image. */
	public static final class Mesh {
		private static final int STRIDE = 10;   // x y z nx ny nz u v h a
		private float[] d = new float[STRIDE * 512];
		private int verts;
		final int light;
		/** Couverture de Haki de l'Armement du lanceur (0..1). */
		final float haki;
		/** Lumière ambiante (0..1) : les reflets s'éteignent dans le noir. */
		final float env;
		final float time;
		/** Opacité générale (fonte, apparition). */
		float alpha = 1.0F;
		/** Finesse (1 = pleine, moins pour les effets lointains). */
		float lod = 1.0F;
		/** Position de la caméra (modulo 128) : le grain de la glace reste fixe dans le monde quand la caméra bouge. */
		final float camX, camY, camZ;

		public Mesh(int light, float haki, float time, net.minecraft.world.phys.Vec3 cam) {
			this.light = light;
			this.haki = Mth.clamp(haki, 0.0F, 1.0F);
			int block = light >> 4 & 15, sky = light >> 20 & 15;
			this.env = 0.3F + 0.7F * Math.max(block, sky) / 15.0F;
			this.time = time;
			this.camX = (float) (cam.x % 128.0);
			this.camY = (float) (cam.y % 128.0);
			this.camZ = (float) (cam.z % 128.0);
		}

		boolean isEmpty() {
			return verts == 0;
		}

		private void put(float x, float y, float z, float nx, float ny, float nz, float u, float v, float h, float a) {
			if (verts * STRIDE + STRIDE > d.length) {
				d = java.util.Arrays.copyOf(d, d.length * 2);
			}
			int i = verts * STRIDE;
			d[i] = x;
			d[i + 1] = y;
			d[i + 2] = z;
			d[i + 3] = nx;
			d[i + 4] = ny;
			d[i + 5] = nz;
			d[i + 6] = u;
			d[i + 7] = v;
			d[i + 8] = h;
			d[i + 9] = a;
			verts++;
		}

		/** Facette plane a b c dd (normale calculée, tournée vers out si donné), uv projetés sur la facette. */
		void face(Vector3f a, Vector3f b, Vector3f c, Vector3f dd, Vector3f out, float h, float al) {
			float ex = b.x - a.x, ey = b.y - a.y, ez = b.z - a.z;
			float fx = c.x - a.x, fy = c.y - a.y, fz = c.z - a.z;
			float gx = dd.x - a.x, gy = dd.y - a.y, gz = dd.z - a.z;
			float nx = ey * fz - ez * fy + fy * gz - fz * gy, ny = ez * fx - ex * fz + fz * gx - fx * gz, nz = ex * fy - ey * fx + fx * gy - fy * gx;
			float l = Mth.sqrt(nx * nx + ny * ny + nz * nz);
			if (l < 1.0E-9F) {
				return;
			}
			nx /= l;
			ny /= l;
			nz /= l;
			boolean flip = out != null && nx * out.x + ny * out.y + nz * out.z < 0;
			if (flip) {
				nx = -nx;
				ny = -ny;
				nz = -nz;
			}
			// uv : projection sur le plan de la facette (grain de la glace continu, quelle que soit la taille)
			float tx = ex, ty = ey, tz = ez;
			float tl = Mth.sqrt(tx * tx + ty * ty + tz * tz);
			if (tl < 1.0E-6F) {
				tx = fx;
				ty = fy;
				tz = fz;
				tl = Math.max(1.0E-6F, Mth.sqrt(tx * tx + ty * ty + tz * tz));
			}
			tx /= tl;
			ty /= tl;
			tz /= tl;
			float bx = ny * tz - nz * ty, by = nz * tx - nx * tz, bz = nx * ty - ny * tx;
			float wx = a.x + camX, wy = a.y + camY, wz = a.z + camZ;
			float ox = wx * 0.37F + wy * 0.11F, oy = wz * 0.29F + wy * 0.17F;
			Vector3f[] p = flip ? new Vector3f[] {dd, c, b, a} : new Vector3f[] {a, b, c, dd};
			for (Vector3f q : p) {
				float rx = q.x - a.x, ry = q.y - a.y, rz = q.z - a.z;
				put(q.x, q.y, q.z, nx, ny, nz, ox + (rx * tx + ry * ty + rz * tz) * 0.6F, oy + (rx * bx + ry * by + rz * bz) * 0.6F, h, al);
			}
		}

		void tri(Vector3f a, Vector3f b, Vector3f c, Vector3f out, float h, float al) {
			face(a, b, c, c, out, h, al);
		}

		// -------------------------------------------------------------- envoi : corps puis reflets

		void submit(PoseStack ps, SubmitNodeCollector col) {
			if (verts == 0 || alpha <= 0.01F) {
				return;
			}
			final int n = verts;
			final float[] data = d;
			final int[] base = new int[n];
			final int[] gloss = new int[n];
			boolean anyGloss = false;
			for (int v = 0; v < n; v++) {
				int i = v * STRIDE;
				float x = data[i], y = data[i + 1], z = data[i + 2];
				float nx = data[i + 3], ny = data[i + 4], nz = data[i + 5];
				float h = Mth.clamp(data[i + 8], 0.0F, 1.0F) * haki;
				float al = data[i + 9] * alpha;
				float l = Mth.sqrt(x * x + y * y + z * z);
				float vx = l < 1.0E-4F ? 0 : -x / l, vy = l < 1.0E-4F ? 0 : -y / l, vz = l < 1.0E-4F ? 1 : -z / l;
				float ndv = nx * vx + ny * vy + nz * vz;
				float fres = 1.0F - Math.abs(ndv);
				float fres2 = fres * fres;
				float under = Math.max(0.0F, -ny);
				// glace : bleu très pâle et transparent de face, blanc dense sur les tranches, bleu plus profond dessous
				float ir = 0.66F + 0.30F * fres2 - 0.20F * under;
				float ig = 0.88F + 0.11F * fres2 - 0.10F * under;
				float ib = 1.00F;
				float ia = 0.40F + 0.48F * fres2 + 0.08F * under;
				// Haki : noir bleuté profond, liseré bleu
				float kr = 0.03F + 0.16F * fres2, kg = 0.05F + 0.30F * fres2, kb = 0.11F + 0.62F * fres2;
				float ka = 0.82F + 0.14F * fres;
				base[v] = rgb(Mth.lerp(h, ir, kr), Mth.lerp(h, ig, kg), Mth.lerp(h, ib, kb), Mth.lerp(h, ia, ka) * al);
				// reflets : éclat spéculaire (demi-vecteur), liseré de givre
				float hx = LIGHT.x + vx, hy = LIGHT.y + vy, hz = LIGHT.z + vz;
				float hl = Mth.sqrt(hx * hx + hy * hy + hz * hz);
				float nh = Math.abs((nx * hx + ny * hy + nz * hz) / Math.max(1.0E-4F, hl));
				float nh2 = nh * nh, nh4 = nh2 * nh2, nh8 = nh4 * nh4, nh16 = nh8 * nh8, nh32 = nh16 * nh16;
				float spec = nh16 * nh4, sharp = nh32 * nh32;
				float ga = (0.6F * sharp + 0.3F * spec + 0.28F * fres2 * fres + 0.03F) * env * al;
				float gr = Mth.lerp(h, 0.88F, 0.45F), gg = Mth.lerp(h, 0.97F, 0.68F), gb = 1.0F;
				// Haki : reflets bleus plus marqués sur le noir
				ga *= 1.0F + 0.6F * h;
				gloss[v] = rgb(gr, gg, gb, Math.min(0.95F, ga));
				if (ga > 0.02F) {
					anyGloss = true;
				}
			}
			final int lt = light;
			col.submitCustomGeometry(ps, type(), (pose, vc) -> {
				for (int v = 0; v < n; v++) {
					int i = v * STRIDE;
					vc.addVertex(pose, data[i], data[i + 1], data[i + 2]).setColor(base[v]).setUv(data[i + 6], data[i + 7])
							.setOverlay(OverlayTexture.NO_OVERLAY).setLight(lt).setNormal(pose, data[i + 3], data[i + 4], data[i + 5]);
				}
			});
			if (!anyGloss) {
				return;
			}
			col.submitCustomGeometry(ps, glossType(), (pose, vc) -> {
				for (int q = 0; q + 3 < n; q += 4) {
					int amax = Math.max(Math.max(gloss[q] >>> 24, gloss[q + 1] >>> 24), Math.max(gloss[q + 2] >>> 24, gloss[q + 3] >>> 24));
					if (amax < 4) {
						continue;
					}
					for (int v = q; v < q + 4; v++) {
						int i = v * STRIDE;
						// mélange translucide (pas additif) : couleur claire, l'opacité porte l'intensité du reflet
						vc.addVertex(pose, data[i], data[i + 1], data[i + 2]).setColor(gloss[v]).setUv(data[i + 6] * 0.8F, data[i + 7] * 0.8F)
								.setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT).setNormal(pose, data[i + 3], data[i + 4], data[i + 5]);
					}
				}
			});
		}
	}

	static int rgb(float r, float g, float b, float a) {
		return Mth.clamp((int) (a * 255.0F), 0, 255) << 24 | Mth.clamp((int) (r * 255.0F), 0, 255) << 16
				| Mth.clamp((int) (g * 255.0F), 0, 255) << 8 | Mth.clamp((int) (b * 255.0F), 0, 255);
	}

	// ================================================================== hasard reproductible

	/** Nombre pseudo-aléatoire dans [0, 1) tiré de (seed, k) : mêmes formes à chaque image. */
	static float hash(int seed, int k) {
		int h = seed * 0x27D4EB2D + k * 0x165667B1;
		h ^= h >>> 15;
		h *= 0x85EBCA77;
		h ^= h >>> 13;
		h *= 0xC2B2AE3D;
		h ^= h >>> 16;
		return (h & 0xFFFFFF) / (float) 0x1000000;
	}

	static float signed(int seed, int k) {
		return hash(seed, k) * 2.0F - 1.0F;
	}

	// ================================================================== primitives facettées

	/**
	 * Cristal : prisme irrégulier à sides côtés de la base à la pointe (axe base -> tip), rayon r à la base, un peu plus
	 * étroit aux deux tiers, pointe taillée en facettes. seed : irrégularités ; h : poids Haki.
	 */
	static void crystal(Mesh m, Vector3f base, Vector3f tip, float r, int sides, int seed, float h, float al) {
		Vector3f ax = new Vector3f(tip).sub(base);
		float len = ax.length();
		if (len < 1.0E-4F || r < 1.0E-4F) {
			return;
		}
		sides = Math.max(3, Math.round(sides * Math.min(1.0F, m.lod + 0.25F)));
		Vector3f a = new Vector3f(ax).div(len);
		Vector3f e1 = new Vector3f(), e2 = new Vector3f();
		GuraMesh.basis(a, e1, e2);
		float shoulder = 0.62F + 0.12F * hash(seed, 1);
		Vector3f[] r0 = new Vector3f[sides], r1 = new Vector3f[sides];
		float rot = hash(seed, 2) * Mth.TWO_PI;
		for (int i = 0; i < sides; i++) {
			float t = rot + (i + 0.3F * signed(seed, 10 + i)) * Mth.TWO_PI / sides;
			float rr0 = r * (0.85F + 0.3F * hash(seed, 30 + i));
			float rr1 = rr0 * (0.78F + 0.12F * hash(seed, 50 + i));
			Vector3f dir = new Vector3f(e1).mul(Mth.cos(t)).add(new Vector3f(e2).mul(Mth.sin(t)));
			r0[i] = new Vector3f(dir).mul(rr0).add(base);
			r1[i] = new Vector3f(dir).mul(rr1).add(new Vector3f(a).mul(len * shoulder)).add(base);
		}
		Vector3f apex = new Vector3f(tip).add(new Vector3f(e1).mul(r * 0.12F * signed(seed, 3))).add(new Vector3f(e2).mul(r * 0.12F * signed(seed, 4)));
		Vector3f mid = new Vector3f(base).add(new Vector3f(a).mul(len * 0.4F));
		for (int i = 0; i < sides; i++) {
			int j = (i + 1) % sides;
			Vector3f out = new Vector3f(r0[i]).add(r0[j]).mul(0.5F).sub(mid);
			m.face(r0[i], r0[j], r1[j], r1[i], out, h, al);
			Vector3f out2 = new Vector3f(r1[i]).add(r1[j]).add(apex).div(3.0F).sub(mid);
			m.tri(r1[i], r1[j], apex, out2, h, al);
		}
		// fond (quand on le voit : cristal arraché, en vol)
		Vector3f down = new Vector3f(a).negate();
		for (int i = 1; i + 1 < sides; i++) {
			m.tri(r0[0], r0[i], r0[i + 1], down, h, al);
		}
	}

	/**
	 * Éclat ou bloc de glace irrégulier : octaèdre déformé de centre c, demi-tailles sx sy sz, tourné par q. Sert aux
	 * éclats qui volent et aux morceaux des statues brisées.
	 */
	static void chunk(Mesh m, Vector3f c, float sx, float sy, float sz, Quaternionf q, int seed, float h, float al) {
		Vector3f[] p = new Vector3f[6];
		float[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
		for (int i = 0; i < 6; i++) {
			float k = 0.7F + 0.6F * hash(seed, i);
			Vector3f v = new Vector3f(dirs[i][0] * sx * k + 0.25F * sx * signed(seed, 20 + i), dirs[i][1] * sy * k + 0.25F * sy * signed(seed, 30 + i),
					dirs[i][2] * sz * k + 0.25F * sz * signed(seed, 40 + i));
			p[i] = q.transform(v).add(c);
		}
		int[][] f = {{0, 2, 4}, {4, 2, 1}, {1, 2, 5}, {5, 2, 0}, {4, 3, 0}, {1, 3, 4}, {5, 3, 1}, {0, 3, 5}};
		for (int[] t : f) {
			Vector3f out = new Vector3f(p[t[0]]).add(p[t[1]]).add(p[t[2]]).div(3.0F).sub(c);
			m.tri(p[t[0]], p[t[1]], p[t[2]], out, h, al);
		}
	}

	/**
	 * Lame plate taillée (plume, fer de lance) : de root à tip, largeur maximale w dans la direction side (au point k de la
	 * longueur), épaisseur th dans la direction up. Losange épais à 8 facettes.
	 */
	static void blade(Mesh m, Vector3f root, Vector3f tip, Vector3f side, Vector3f up, float w, float th, float k, float h, float al) {
		Vector3f mid = new Vector3f(root).lerp(tip, k);
		Vector3f L = new Vector3f(side).mul(w).add(mid);
		Vector3f R = new Vector3f(side).mul(-w).add(mid);
		Vector3f T = new Vector3f(up).mul(th).add(mid);
		Vector3f B = new Vector3f(up).mul(-th).add(mid);
		Vector3f c = new Vector3f(root).add(tip).mul(0.5F);
		Vector3f[][] tris = {{root, L, T}, {root, T, R}, {root, R, B}, {root, B, L}, {tip, T, L}, {tip, R, T}, {tip, B, R}, {tip, L, B}};
		for (Vector3f[] t : tris) {
			Vector3f out = new Vector3f(t[0]).add(t[1]).add(t[2]).div(3.0F).sub(c);
			m.tri(t[0], t[1], t[2], out, h, al);
		}
	}

	/** Prisme à sides côtés de a à b (rayons ra, rb) : hampe, os de l'aile. */
	static void prism(Mesh m, Vector3f a, Vector3f b, float ra, float rb, int sides, float twist, float h, float al) {
		Vector3f ax = new Vector3f(b).sub(a);
		float len = ax.length();
		if (len < 1.0E-4F) {
			return;
		}
		ax.div(len);
		Vector3f e1 = new Vector3f(), e2 = new Vector3f();
		GuraMesh.basis(ax, e1, e2);
		Vector3f[] p0 = new Vector3f[sides], p1 = new Vector3f[sides];
		for (int i = 0; i < sides; i++) {
			float t = twist + i * Mth.TWO_PI / sides;
			Vector3f d = new Vector3f(e1).mul(Mth.cos(t)).add(new Vector3f(e2).mul(Mth.sin(t)));
			p0[i] = new Vector3f(d).mul(ra).add(a);
			p1[i] = new Vector3f(d).mul(rb).add(b);
		}
		Vector3f c = new Vector3f(a).add(b).mul(0.5F);
		for (int i = 0; i < sides; i++) {
			int j = (i + 1) % sides;
			Vector3f out = new Vector3f(p0[i]).add(p0[j]).mul(0.5F).sub(a);
			m.face(p0[i], p0[j], p1[j], p1[i], out, h, al);
		}
		if (ra > 1.0E-3F) {
			for (int i = 1; i + 1 < sides; i++) {
				m.tri(p0[0], p0[i], p0[i + 1], new Vector3f(ax).negate(), h, al);
			}
		}
		if (rb > 1.0E-3F) {
			for (int i = 1; i + 1 < sides; i++) {
				m.tri(p1[0], p1[i], p1[i + 1], ax, h, al);
			}
		}
	}

	/**
	 * Ellipsoïde facetté (pierre taillée) : centre c, demi-axes ax ay az (vecteurs), slices x stacks facettes ; jitter :
	 * irrégularité des sommets (fraction du rayon).
	 */
	static void gem(Mesh m, Vector3f c, Vector3f ax, Vector3f ay, Vector3f az, int slices, int stacks, float jitter, int seed, float h, float al) {
		Vector3f[][] P = new Vector3f[stacks + 1][slices];
		for (int j = 0; j <= stacks; j++) {
			float phi = (float) j / stacks * Mth.PI;
			float sp = Mth.sin(phi), cp = Mth.cos(phi);
			for (int i = 0; i < slices; i++) {
				float th = (i + (j % 2) * 0.5F) / slices * Mth.TWO_PI;
				float k = (j == 0 || j == stacks) ? 1.0F : 1.0F + jitter * signed(seed, j * 31 + i);
				P[j][i] = new Vector3f(ax).mul(sp * Mth.cos(th) * k).add(new Vector3f(ay).mul(cp * k)).add(new Vector3f(az).mul(sp * Mth.sin(th) * k)).add(c);
			}
		}
		for (int j = 0; j < stacks; j++) {
			for (int i = 0; i < slices; i++) {
				int i2 = (i + 1) % slices;
				Vector3f a = P[j][i], b = P[j][i2], cc = P[j + 1][i2], dd = P[j + 1][i];
				Vector3f out = new Vector3f(a).add(b).add(cc).add(dd).mul(0.25F).sub(c);
				if (j == 0) {
					m.tri(a, cc, dd, out, h, al);
				} else if (j == stacks - 1) {
					m.tri(a, b, cc, out, h, al);
				} else {
					m.tri(a, b, cc, out, h, al);
					m.tri(a, cc, dd, out, h, al);
				}
			}
		}
	}

	// ================================================================== courbes d'animation

	static float sm(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}

	static float easeOut(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return 1 - (1 - x) * (1 - x) * (1 - x);
	}

	/** Dépasse un peu puis revient (la glace jaillit). */
	static float easeOutBack(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		float c1 = 1.7F, c3 = c1 + 1;
		return 1 + c3 * (float) Math.pow(x - 1, 3) + c1 * (float) Math.pow(x - 1, 2);
	}

	/** Repère d'une direction : f (avant, unitaire), s (côté droit, horizontal si possible), u (haut). */
	public static Vector3f[] frame(Vector3f dir) {
		Vector3f f = new Vector3f(dir).normalize();
		Vector3f s = Math.abs(f.y) < 0.97F ? new Vector3f(f).cross(0, 1, 0).normalize() : new Vector3f(1, 0, 0);
		Vector3f u = new Vector3f(s).cross(f).normalize();
		return new Vector3f[] {f, s, u};
	}
}
