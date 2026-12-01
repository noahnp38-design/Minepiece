package minepiece.noah.client.mochi;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import minepiece.noah.client.gura.GuraMesh;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * La matière du Mochi Mochi no Mi : maillages 3D continus (tubes le long de courbes, ellipsoïdes et « boîtes arrondies »
 * déformables, tores ondulés, nappes qui épousent le terrain) construits à chaque image, puis rendus en deux passes :
 *  1. surface opaque éclairée par le jeu (normales lissées : le relief se lit), teinte par sommet ;
 *  2. brillance : reflets spéculaires et liseré (texture gloss.png au grain satiné) posés exactement sur la surface.
 * Chaque sommet porte un poids « Haki » (parties offensives : poings, masses, bras qui saisissent) ; multiplié par la
 * couverture de Haki de l'Armement du lanceur (état synchronisé, voir MochiFx.haki), il fait passer la matière du blanc
 * crème (nuances roses aux bords et dans les creux, reflets blancs) au noir profond satiné (reflets violets foncés, liseré
 * violet, très légers éclats lumineux). Le revêtement est donc porté par le modèle lui-même : il suit chaque étirement,
 * rotation et déformation, et disparaît en douceur si le Haki s'arrête. Textures : tools/MakeMochiTextures.java.
 */
public final class MochiMesh {
	public static final Identifier MOCHI = MinePiece.id("textures/fx/mochi/mochi.png");
	public static final Identifier GLOSS = MinePiece.id("textures/fx/mochi/gloss.png");
	public static final Identifier CRACK = MinePiece.id("textures/fx/mochi/crack.png");
	public static final Identifier WAVE = MinePiece.id("textures/fx/mochi/wave.png");
	public static final int WHITE = 0xFFFFFFFF;
	static final int FULL_BRIGHT = 0xF000F0;

	/** Direction de la lumière des reflets (le soleil, haut et de côté). */
	private static final Vector3f LIGHT = new Vector3f(0.36F, 0.86F, 0.36F).normalize();

	private MochiMesh() {}

	/** Surface : opaque éclairée (normales prises en compte), sans élimination des faces arrière. */
	public static RenderType type() {
		return RenderTypes.entityCutout(MOCHI);
	}

	/** Brillance : translucide, sans éclairage, testée contre la profondeur de la surface (aucune écriture). */
	static RenderType glossType() {
		return RenderTypes.eyes(GLOSS);
	}

	/** Un sommet simple (torse troué du passif, MochiLayer). */
	static void vtx(VertexConsumer vc, PoseStack.Pose pose, Vector3f p, Vector3f n, float u, float v, int light) {
		GuraMesh.v(vc, pose, p.x, p.y, p.z, WHITE, u, v, n.x, n.y, n.z, light);
	}

	// ================================================================== maillage d'une image

	/** Rayon d'un tube en fonction de la position t (0 au début, 1 au bout). */
	public interface Profile {
		float r(float t);
	}

	/**
	 * Maillage de mochi d'un effet pour une image (positions relatives à la caméra). Construit par les primitives
	 * ci-dessous, puis envoyé par {@link #submit}. Un nouvel objet par effet et par image (le rendu est différé).
	 */
	public static final class Mesh {
		private static final int STRIDE = 9;   // x y z nx ny nz u v h
		private float[] d = new float[STRIDE * 1024];
		private int verts;
		final int light;
		/** Couverture de Haki de l'Armement du lanceur (0..1). */
		final float haki;
		/** Lumière ambiante (0..1) : les reflets s'éteignent dans le noir. */
		final float env;
		final float time;
		final Vector3f cam;
		/** Finesse des maillages (1 = pleine, moins pour les effets lointains). */
		float lod = 1.0F;
		/** Éclaircit un peu le noir du Haki (0 = noir profond habituel) : relief plus lisible sur les grosses masses. */
		float hakiLift = 0.0F;

		public Mesh(int light, float haki, float time, Vector3f cam) {
			this.light = light;
			this.haki = Mth.clamp(haki, 0.0F, 1.0F);
			int block = light >> 4 & 15, sky = light >> 20 & 15;
			this.env = 0.25F + 0.75F * Math.max(block, sky) / 15.0F;
			this.time = time;
			this.cam = cam;
		}

		int seg(int n) {
			return Math.max(4, Math.round(n * lod));
		}

		private void put(float x, float y, float z, float nx, float ny, float nz, float u, float v, float h) {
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
			verts++;
		}

		/** Quad a b c d (sommets en ordre), remis dans le sens trigonométrique vu de l'extérieur (d'après les normales). */
		void quad(Vector3f a, Vector3f b, Vector3f c, Vector3f dd, Vector3f na, Vector3f nb, Vector3f nc, Vector3f nd,
				float ua, float va, float ub, float vb, float uc, float vc, float ud, float vd, float ha, float hb, float hc, float hd) {
			float ex = b.x - a.x, ey = b.y - a.y, ez = b.z - a.z;
			float fx = c.x - a.x, fy = c.y - a.y, fz = c.z - a.z;
			float gx = dd.x - a.x, gy = dd.y - a.y, gz = dd.z - a.z;
			// normale géométrique (deux triangles) comparée à la normale moyenne des sommets
			float cx = ey * fz - ez * fy + fy * gz - fz * gy, cy = ez * fx - ex * fz + fz * gx - fx * gz, cz = ex * fy - ey * fx + fx * gy - fy * gx;
			float sx = na.x + nb.x + nc.x + nd.x, sy = na.y + nb.y + nc.y + nd.y, sz = na.z + nb.z + nc.z + nd.z;
			if (cx * sx + cy * sy + cz * sz >= 0) {
				put(a.x, a.y, a.z, na.x, na.y, na.z, ua, va, ha);
				put(b.x, b.y, b.z, nb.x, nb.y, nb.z, ub, vb, hb);
				put(c.x, c.y, c.z, nc.x, nc.y, nc.z, uc, vc, hc);
				put(dd.x, dd.y, dd.z, nd.x, nd.y, nd.z, ud, vd, hd);
			} else {
				put(dd.x, dd.y, dd.z, nd.x, nd.y, nd.z, ud, vd, hd);
				put(c.x, c.y, c.z, nc.x, nc.y, nc.z, uc, vc, hc);
				put(b.x, b.y, b.z, nb.x, nb.y, nb.z, ub, vb, hb);
				put(a.x, a.y, a.z, na.x, na.y, na.z, ua, va, ha);
			}
		}

		/** Grille de sommets P[i][j] (normales N, poids Haki H) : quads entre voisins, uv proportionnels aux indices. */
		void grid(Vector3f[][] P, Vector3f[][] N, float[][] H, float uScale, float vScale) {
			int rows = P.length - 1, cols = P[0].length - 1;
			for (int i = 0; i < rows; i++) {
				float v0 = (float) i / rows * vScale, v1 = (float) (i + 1) / rows * vScale;
				for (int j = 0; j < cols; j++) {
					float u0 = (float) j / cols * uScale, u1 = (float) (j + 1) / cols * uScale;
					quad(P[i][j], P[i + 1][j], P[i + 1][j + 1], P[i][j + 1], N[i][j], N[i + 1][j], N[i + 1][j + 1], N[i][j + 1],
							u0, v0, u0, v1, u1, v1, u1, v0, H[i][j], H[i + 1][j], H[i + 1][j + 1], H[i][j + 1]);
				}
			}
		}

		boolean isEmpty() {
			return verts == 0;
		}

		// -------------------------------------------------------------- envoi : surface puis brillance

		void submit(PoseStack ps, SubmitNodeCollector col) {
			if (verts == 0) {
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
				float l = Mth.sqrt(x * x + y * y + z * z);
				float vx = l < 1.0E-4F ? 0 : -x / l, vy = l < 1.0E-4F ? 0 : -y / l, vz = l < 1.0E-4F ? 1 : -z / l;
				float ndv = nx * vx + ny * vy + nz * vz;
				float fres = 1.0F - Math.abs(ndv);
				float fres2 = fres * fres;
				// ---- surface : crème (roses aux bords et dessous) -> noir satiné marbré de violet
				float under = Math.max(0.0F, -ny);
				float pink = 0.34F * fres2 + 0.22F * under;
				float mr = 1.0F, mg = 0.975F - 0.11F * pink, mb = 0.96F - 0.075F * pink;
				float wx = x + cam.x, wy = y + cam.y, wz = z + cam.z;
				float mot = 0.5F + 0.5F * Mth.sin(wx * 1.7F + wy * 2.3F + time * 0.02F) * Mth.sin(wz * 1.9F - wy * 1.1F);
				float kr = 0.052F + 0.03F * mot + 0.08F * fres2 + hakiLift * 0.9F;
				float kg = 0.044F + 0.018F * mot + 0.03F * fres2 + hakiLift * 0.7F;
				float kb = 0.066F + 0.04F * mot + 0.13F * fres2 + hakiLift * 1.3F;
				base[v] = rgb(Mth.lerp(h, mr, kr), Mth.lerp(h, mg, kg), Mth.lerp(h, mb, kb), 1.0F);
				// ---- brillance : reflet spéculaire (demi-vecteur), liseré
				float hx = LIGHT.x + vx, hy = LIGHT.y + vy, hz = LIGHT.z + vz;
				float hl = Mth.sqrt(hx * hx + hy * hy + hz * hz);
				float nh = Math.max(0.0F, (nx * hx + ny * hy + nz * hz) / Math.max(1.0E-4F, hl));
				if (ndv < 0) {
					nh = 0;   // face vue de dos : pas de reflet
				}
				float nh2 = nh * nh, nh4 = nh2 * nh2, nh8 = nh4 * nh4, nh16 = nh8 * nh8, nh32 = nh16 * nh16;
				float spec = nh16 * nh8, sharp = nh32 * nh32 * nh32;
				// mochi : reflet blanc doux + éclat net, léger voile au bord
				float ma = 0.42F * spec + 0.38F * sharp + 0.08F * fres2;
				// Haki : grand reflet violet satiné, liseré violet, petit éclat lavande
				float a1 = 0.26F * nh8 + 0.32F * fres2 * fres;
				float a2 = 0.50F * sharp + 0.18F * spec;
				float ha = a1 + a2;
				float hr = ha < 1.0E-4F ? 0 : (0.55F * a1 + 0.92F * a2) / ha;
				float hg = ha < 1.0E-4F ? 0 : (0.36F * a1 + 0.86F * a2) / ha;
				float hb = ha < 1.0E-4F ? 0 : (0.92F * a1 + 1.00F * a2) / ha;
				float ga = Math.min(0.9F, Mth.lerp(h, ma, ha)) * env;
				gloss[v] = rgb(Mth.lerp(h, 1.0F, hr), Mth.lerp(h, 1.0F, hg), Mth.lerp(h, 1.0F, hb), ga);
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
				for (int q = 0; q < n; q += 4) {
					int amax = Math.max(Math.max(gloss[q] >>> 24, gloss[q + 1] >>> 24), Math.max(gloss[q + 2] >>> 24, gloss[q + 3] >>> 24));
					if (amax < 5) {
						continue;
					}
					for (int v = q; v < q + 4; v++) {
						int i = v * STRIDE;
						vc.addVertex(pose, data[i], data[i + 1], data[i + 2]).setColor(gloss[v]).setUv(data[i + 6] * 0.5F, data[i + 7] * 2.0F)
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

	// ================================================================== primitives

	/**
	 * Ellipsoïde de centre c, demi-axes ax, ay, az (vecteurs : direction et longueur), arrondi « boîte » si round < 1
	 * (superellipsoïde : 1 = ellipsoïde, 0,5 = boîte aux coins ronds). wobble : la pâte ondule. h : poids Haki.
	 */
	static void blob(Mesh m, Vector3f c, Vector3f ax, Vector3f ay, Vector3f az, int slices, int stacks, float round, float wobble, float h) {
		blob(m, c, ax, ay, az, slices, stacks, round, wobble, h, h);
	}

	/** Comme {@link #blob}, poids Haki hTop au pôle +ay et hBottom au pôle -ay (transition). */
	static void blob(Mesh m, Vector3f c, Vector3f ax, Vector3f ay, Vector3f az, int slices, int stacks, float round, float wobble,
			float hTop, float hBottom) {
		slices = m.seg(slices);
		stacks = Math.max(3, m.seg(stacks));
		float t = m.time;
		Vector3f[][] P = new Vector3f[stacks + 1][slices + 1];
		Vector3f[][] N = new Vector3f[stacks + 1][slices + 1];
		float[][] H = new float[stacks + 1][slices + 1];
		float lx = Math.max(1.0E-6F, ax.lengthSquared()), ly = Math.max(1.0E-6F, ay.lengthSquared()), lz = Math.max(1.0E-6F, az.lengthSquared());
		for (int j = 0; j <= stacks; j++) {
			float phi = (float) j / stacks * Mth.PI;
			float sp = Mth.sin(phi), cp = Mth.cos(phi);
			for (int i = 0; i <= slices; i++) {
				float th = (float) i / slices * Mth.TWO_PI;
				float ct = Mth.cos(th), st = Mth.sin(th);
				float x = sp * ct, y = cp, z = sp * st;
				float gx = x, gy = y, gz = z;
				if (round < 0.999F) {
					x = spow(sp, round) * spow(ct, round);
					y = spow(cp, round);
					z = spow(sp, round) * spow(st, round);
					// normale de la superellipsoïde (gradient)
					float e = 2.0F / round - 1.0F;
					gx = spow(x, e);
					gy = spow(y, e);
					gz = spow(z, e);
				}
				float k = 1.0F + (wobble <= 0 ? 0 : wobble * (Mth.sin(gx * 3.1F + t * 0.21F) * Mth.cos(gz * 2.7F - t * 0.17F) + 0.5F * Mth.sin(gy * 4.3F + t * 0.13F)));
				P[j][i] = new Vector3f(ax).mul(x * k).add(new Vector3f(ay).mul(y * k)).add(new Vector3f(az).mul(z * k)).add(c);
				Vector3f n = new Vector3f(ax).mul(gx / lx).add(new Vector3f(ay).mul(gy / ly)).add(new Vector3f(az).mul(gz / lz));
				if (n.lengthSquared() < 1.0E-10F) {
					n.set(ay).mul(cp >= 0 ? 1 : -1);
				}
				N[j][i] = n.normalize();
				H[j][i] = Mth.lerp(0.5F - 0.5F * cp, hTop, hBottom);
			}
		}
		m.grid(P, N, H, 2.0F, 1.0F);
	}

	static void sphere(Mesh m, Vector3f c, float r, int slices, int stacks, float wobble, float h) {
		blob(m, c, new Vector3f(r, 0, 0), new Vector3f(0, r, 0), new Vector3f(0, 0, r), slices, stacks, 1.0F, wobble, h);
	}

	private static float spow(float v, float e) {
		return Math.copySign((float) Math.pow(Math.abs(v), e), v);
	}

	/**
	 * Tube continu le long de la courbe pts (repères à rotation minimale : pas de torsion), rayon r[i] à chaque point,
	 * poids Haki h[i] (bordure ondulée « en flammes » là où il passe de 0 à 1). capStart / capEnd : bouts arrondis.
	 * lumps : bosses de pâte qui ondulent le long du tube et autour.
	 */
	static void sweep(Mesh m, Vector3f[] pts, float[] r, float[] h, int seg, boolean capStart, boolean capEnd, float lumps) {
		int n = pts.length;
		if (n < 2) {
			return;
		}
		seg = m.seg(seg);
		float t = m.time;
		Vector3f[] T = new Vector3f[n];
		float[] s = new float[n];
		for (int i = 0; i < n; i++) {
			Vector3f a = pts[Math.max(0, i - 1)], b = pts[Math.min(n - 1, i + 1)];
			T[i] = new Vector3f(b).sub(a);
			if (T[i].lengthSquared() < 1.0E-10F) {
				T[i] = i > 0 ? new Vector3f(T[i - 1]) : new Vector3f(0, 1, 0);
			}
			T[i].normalize();
			s[i] = i == 0 ? 0 : s[i - 1] + pts[i].distance(pts[i - 1]);
		}
		Vector3f e1 = new Vector3f(), e2 = new Vector3f();
		GuraMesh.basis(T[0], e1, e2);
		Vector3f[] N1 = new Vector3f[n], N2 = new Vector3f[n];
		N1[0] = new Vector3f(e1);
		N2[0] = new Vector3f(T[0]).cross(e1).normalize();
		for (int i = 1; i < n; i++) {
			Vector3f nn = new Vector3f(N1[i - 1]).sub(new Vector3f(T[i]).mul(N1[i - 1].dot(T[i])));
			if (nn.lengthSquared() < 1.0E-8F) {
				GuraMesh.basis(T[i], nn, new Vector3f());
			}
			N1[i] = nn.normalize();
			N2[i] = new Vector3f(T[i]).cross(N1[i]).normalize();
		}
		int capR = capStart || capEnd ? Math.max(2, m.seg(4)) : 0;
		int rows = n + (capStart ? capR : 0) + (capEnd ? capR : 0);
		Vector3f[][] P = new Vector3f[rows][seg + 1];
		Vector3f[][] Nn = new Vector3f[rows][seg + 1];
		float[][] H = new float[rows][seg + 1];
		int row = 0;
		if (capStart) {
			for (int k = capR; k >= 1; k--) {
				float phi = (float) k / capR * Mth.HALF_PI;
				ring(P[row], Nn[row], H[row], pts[0], T[0], N1[0], N2[0], r[0], h[0], -Mth.sin(phi), Mth.cos(phi), 0, lumps * 0.5F, t, seg, true);
				row++;
			}
		}
		for (int i = 0; i < n; i++) {
			float dr = (r[Math.min(n - 1, i + 1)] - r[Math.max(0, i - 1)]) / Math.max(1.0E-4F, s[Math.min(n - 1, i + 1)] - s[Math.max(0, i - 1)]);
			float slope = Mth.clamp(-dr, -2.0F, 2.0F);
			float lift = 1.0F / Mth.sqrt(1 + slope * slope);
			ring(P[row], Nn[row], H[row], pts[i], T[i], N1[i], N2[i], r[i], h[i], slope * lift, lift, s[i], lumps, t, seg, false);
			row++;
		}
		if (capEnd) {
			for (int k = 1; k <= capR; k++) {
				float phi = (float) k / capR * Mth.HALF_PI;
				ring(P[row], Nn[row], H[row], pts[n - 1], T[n - 1], N1[n - 1], N2[n - 1], r[n - 1], h[n - 1], Mth.sin(phi), Mth.cos(phi), s[n - 1],
						lumps * 0.5F, t, seg, true);
				row++;
			}
		}
		m.grid(P, Nn, H, 1.0F, Math.max(1.0F, s[n - 1] * 0.5F));
	}

	/** Comme {@link #sweep}, la courbe passant par pts est d'abord lissée (Catmull-Rom, sub points par segment). */
	static void sweepSmooth(Mesh m, Vector3f[] pts, float[] r, float[] h, int sub, int seg, boolean capStart, boolean capEnd, float lumps) {
		int n = pts.length;
		if (n < 3 || sub < 2) {
			sweep(m, pts, r, h, seg, capStart, capEnd, lumps);
			return;
		}
		int total = (n - 1) * sub + 1;
		Vector3f[] P = new Vector3f[total];
		float[] R = new float[total], Hh = new float[total];
		for (int i = 0; i < n - 1; i++) {
			Vector3f p0 = pts[Math.max(0, i - 1)], p1 = pts[i], p2 = pts[i + 1], p3 = pts[Math.min(n - 1, i + 2)];
			for (int k = 0; k < sub; k++) {
				float t = (float) k / sub, t2 = t * t, t3 = t2 * t;
				Vector3f q = new Vector3f(p1).mul(2.0F)
						.add(new Vector3f(p2).sub(p0).mul(t))
						.add(new Vector3f(p0).mul(2.0F).sub(new Vector3f(p1).mul(5.0F)).add(new Vector3f(p2).mul(4.0F)).sub(p3).mul(t2))
						.add(new Vector3f(p1).mul(3.0F).sub(p0).sub(new Vector3f(p2).mul(3.0F)).add(p3).mul(t3))
						.mul(0.5F);
				P[i * sub + k] = q;
				R[i * sub + k] = Mth.lerp(t, r[i], r[i + 1]);
				Hh[i * sub + k] = Mth.lerp(t, h[i], h[i + 1]);
			}
		}
		P[total - 1] = new Vector3f(pts[n - 1]);
		R[total - 1] = r[n - 1];
		Hh[total - 1] = h[n - 1];
		sweep(m, P, R, Hh, seg, capStart, capEnd, lumps);
	}

	/**
	 * Un anneau du tube : centre c, axe T, rayon r. along / around : la normale est around * radial + along * T, et
	 * pour les bouts arrondis le point recule ou avance de r * along (calotte) avec un rayon r * around.
	 */
	private static void ring(Vector3f[] P, Vector3f[] N, float[] H, Vector3f c, Vector3f T, Vector3f n1, Vector3f n2, float r, float h,
			float along, float around, float s, float lumps, float t, int seg, boolean cap) {
		float flame = 4.0F * h * (1.0F - h);
		for (int j = 0; j <= seg; j++) {
			float th = (float) j / seg * Mth.TWO_PI;
			float ct = Mth.cos(th), st = Mth.sin(th);
			Vector3f d = new Vector3f(n1).mul(ct).add(new Vector3f(n2).mul(st));
			float lump = lumps <= 0 ? 0 : lumps * (Mth.sin(s * 2.3F + t * 0.15F + th) * 0.45F + Mth.sin(s * 5.1F - t * 0.11F) * 0.35F
					+ Mth.sin(2 * th + s * 1.7F + t * 0.2F) * 0.2F);
			float rr = Math.max(0.0F, r * (1.0F + lump));
			Vector3f p;
			if (cap) {
				p = new Vector3f(d).mul(rr * around).add(new Vector3f(T).mul(rr * along)).add(c);
			} else {
				p = new Vector3f(d).mul(rr).add(c);
			}
			P[j] = p;
			N[j] = new Vector3f(d).mul(around).add(new Vector3f(T).mul(along)).normalize();
			float hv = h;
			if (flame > 0.01F) {
				hv = Mth.clamp(h + flame * 0.55F * (Mth.sin(3 * th + s * 2.1F + t * 0.1F) * 0.6F + Mth.sin(7 * th - s * 3.3F) * 0.4F), 0.0F, 1.0F);
			}
			H[j] = hv;
		}
	}

	/**
	 * Tore (anneau de mochi) : centre c, axe, grand rayon R, épaisseur r. Contour ondulé (wobble), légère respiration ;
	 * twist fait tourner les ondulations (anneau vivant).
	 */
	static void torus(Mesh m, Vector3f c, Vector3f axis, float R, float r, int segMajor, int segMinor, float wobble, float twist, float h) {
		segMajor = m.seg(segMajor);
		segMinor = m.seg(segMinor);
		float t = m.time;
		Vector3f ax = new Vector3f(axis).normalize();
		Vector3f e1 = new Vector3f(), e2 = new Vector3f();
		GuraMesh.basis(ax, e1, e2);
		Vector3f[][] P = new Vector3f[segMajor + 1][segMinor + 1];
		Vector3f[][] N = new Vector3f[segMajor + 1][segMinor + 1];
		float[][] H = new float[segMajor + 1][segMinor + 1];
		for (int i = 0; i <= segMajor; i++) {
			float th = (float) i / segMajor * Mth.TWO_PI;
			Vector3f dir = new Vector3f(e1).mul(Mth.cos(th)).add(new Vector3f(e2).mul(Mth.sin(th)));
			float Rt = R * (1.0F + wobble * 0.35F * Mth.sin(3 * th + twist + t * 0.13F));
			Vector3f ct = new Vector3f(dir).mul(Rt).add(c);
			float rt = r * (1.0F + wobble * (0.85F * Mth.sin(5 * th - twist * 1.3F - t * 0.21F) + 0.45F * Mth.sin(2 * th + t * 0.09F)));
			for (int j = 0; j <= segMinor; j++) {
				float ph = (float) j / segMinor * Mth.TWO_PI;
				Vector3f n = new Vector3f(dir).mul(Mth.cos(ph)).add(new Vector3f(ax).mul(Mth.sin(ph)));
				float rr = rt * (1.0F + wobble * 0.3F * Mth.sin(3 * ph + th * 2 + t * 0.17F));
				P[i][j] = new Vector3f(n).mul(rr).add(ct);
				N[i][j] = n;
				H[i][j] = h;
			}
		}
		m.grid(P, N, H, 1.0F, 4.0F);
	}

	// ================================================================== formes composées

	/**
	 * Poing fermé de mochi : centre c, repère f (vers l'avant, le coup), u (dos de la main), s (côté du pouce), taille S
	 * (demi-largeur environ 0,47 S). Dos de main en boîte arrondie, paume, quatre doigts repliés (vrais tubes courbés,
	 * séparés par des plis), quatre jointures bombées, pouce replié devant les doigts, poignet. squash : écrasement à
	 * l'impact (0..1). h : poids Haki (1 = poing offensif).
	 */
	static void fist(Mesh m, Vector3f c, Vector3f f, Vector3f u, Vector3f s, float S, float squash, float wobble, float h) {
		float sx = S * (1.0F - 0.24F * squash), sy = S * (1.0F + 0.14F * squash), sz = S * (1.0F + 0.16F * squash);
		Vector3f F = new Vector3f(f).mul(sx), U = new Vector3f(u).mul(sy), Z = new Vector3f(s).mul(sz);
		// dos de la main et paume
		blob(m, at(c, F, U, Z, -0.12F, 0.06F, -0.02F), new Vector3f(F).mul(0.40F), new Vector3f(U).mul(0.27F), new Vector3f(Z).mul(0.47F),
				20, 14, 0.62F, wobble, h);
		blob(m, at(c, F, U, Z, -0.18F, -0.15F, 0.02F), new Vector3f(F).mul(0.34F), new Vector3f(U).mul(0.20F), new Vector3f(Z).mul(0.42F),
				16, 10, 0.8F, wobble, h);
		// quatre doigts repliés : index (côté pouce) -> auriculaire
		float[] fz = {0.31F, 0.10F, -0.11F, -0.30F};
		float[] fr = {0.125F, 0.132F, 0.122F, 0.105F};
		float[] fl = {1.0F, 1.06F, 1.0F, 0.88F};
		float[][] path = {{0.18F, 0.15F}, {0.40F, 0.14F}, {0.53F, 0.05F}, {0.565F, -0.09F}, {0.50F, -0.22F}, {0.36F, -0.27F}, {0.24F, -0.25F}};
		for (int k = 0; k < 4; k++) {
			Vector3f[] pts = new Vector3f[path.length];
			float[] rr = new float[path.length], hh = new float[path.length];
			for (int i = 0; i < path.length; i++) {
				float x = path[i][0] * fl[k] + (fl[k] - 1.0F) * 0.1F, y = path[i][1];
				pts[i] = at(c, F, U, Z, x, y, fz[k] + (k == 3 ? -0.01F * i : 0));
				rr[i] = fr[k] * S * (1.0F + 0.12F * squash) * (i == 0 ? 1.05F : i >= path.length - 2 ? 0.94F : 1.0F);
				hh[i] = h;
			}
			sweepSmooth(m, pts, rr, hh, 3, 12, false, true, wobble * 0.3F);
			// jointure bombée sur le dos de la main
			sphere(m, at(c, F, U, Z, 0.21F * fl[k], 0.19F, fz[k]), fr[k] * S * 1.05F, 12, 8, 0, h);
		}
		// pouce : de la base de la paume, replié en travers devant l'index et le majeur
		float[][] tp = {{-0.20F, -0.10F, 0.42F}, {0.08F, -0.19F, 0.52F}, {0.38F, -0.26F, 0.47F}, {0.58F, -0.26F, 0.31F}, {0.66F, -0.23F, 0.13F}};
		Vector3f[] tpts = new Vector3f[tp.length];
		float[] trr = new float[tp.length], thh = new float[tp.length];
		for (int i = 0; i < tp.length; i++) {
			tpts[i] = at(c, F, U, Z, tp[i][0], tp[i][1], tp[i][2]);
			trr[i] = S * (0.16F - 0.025F * i / (tp.length - 1));
			thh[i] = h;
		}
		sweepSmooth(m, tpts, trr, thh, 3, 12, true, true, wobble * 0.3F);
	}

	/** Point du repère du poing (x vers l'avant, y vers le haut, z côté pouce). */
	static Vector3f at(Vector3f c, Vector3f F, Vector3f U, Vector3f Z, float x, float y, float z) {
		return new Vector3f(c).add(new Vector3f(F).mul(x)).add(new Vector3f(U).mul(y)).add(new Vector3f(Z).mul(z));
	}

	/** Poignet du poing (point où le bras se raccorde), même repère que {@link #fist}. */
	static Vector3f wrist(Vector3f c, Vector3f f, float S, float squash) {
		return new Vector3f(f).mul(-0.42F * S * (1.0F - 0.24F * squash)).add(c);
	}

	/**
	 * Bras de mochi : courbe de Bézier de a à b (contrôle ctrl), rayon ra -> rb avec un léger étranglement au milieu
	 * quand il s'étire, poids Haki de hA (épaule) à hB (poignet), la transition commençant à hStart (0..1) du bras.
	 */
	static void arm(Mesh m, Vector3f a, Vector3f ctrl, Vector3f b, float ra, float rb, float neck, float hA, float hB, float hStart,
			boolean capStart, float lumps) {
		float len = a.distance(ctrl) + ctrl.distance(b);
		int n = Mth.clamp((int) (len * 2.2F) + 6, 8, 40);
		Vector3f[] pts = new Vector3f[n];
		float[] r = new float[n], h = new float[n];
		for (int i = 0; i < n; i++) {
			float t = (float) i / (n - 1);
			pts[i] = bezier(a, ctrl, b, t);
			float base = Mth.lerp(t, ra, rb);
			r[i] = base * (1.0F - neck * Mth.sin(t * Mth.PI));
			h[i] = hStart >= 1.0F ? hA : Mth.lerp(sm((t - hStart) / Math.max(0.05F, 0.93F - hStart)), hA, hB);
		}
		sweep(m, pts, r, h, 14, capStart, false, lumps);
	}

	static Vector3f bezier(Vector3f a, Vector3f c, Vector3f b, float t) {
		float k = 1 - t;
		return new Vector3f(a).mul(k * k).add(new Vector3f(c).mul(2 * k * t)).add(new Vector3f(b).mul(t * t));
	}


	/** Couronnes de pointes de la masse de Buzz Cut : angle depuis le bout (degrés), nombre, longueur (x rayon). */
	private static final float[][] SPIKE_RINGS = {{0, 1, 0.70F}, {38, 4, 0.76F}, {72, 6, 0.88F}, {106, 6, 0.78F}, {138, 4, 0.56F}};

	/**
	 * Masse de mochi de Buzz Cut : un ovoïde allongé dans l'axe du bras (L, vers le bout), hérissé de longues pointes
	 * coniques en couronnes (aucune du côté du bras), avec des coulures de pâte blanche à la jonction avec le bras.
	 *
	 * @param c       centre de la masse au repos
	 * @param L       axe long (unitaire, du bras vers le bout)
	 * @param R       rayon
	 * @param sL, sP  déformation le long de L et en travers (écrasement à l'impact, étirement en rotation) : la masse
	 *                s'aplatit vers son bout (le point de contact reste en place)
	 * @param spin    rotation des pointes autour de L (la masse tourne en se formant)
	 * @param grow    sortie des pointes (0..1)
	 * @param sharp   0..1 : pointes plus longues et effilées (Haki)
	 * @param h       poids Haki de la masse et des pointes
	 * @param tip     false : pas de pointe au bout (la cible y est collée)
	 */
	static void buzzMass(Mesh m, Vector3f c, Vector3f L, float R, float sL, float sP, float spin, float grow, float sharp, float h, boolean tip) {
		Vector3f a = new Vector3f(L).normalize();
		Vector3f e1 = new Vector3f(), e2 = new Vector3f();
		GuraMesh.basis(a, e1, e2);
		float len = 1.3F * R;
		// le bout reste au contact : le centre se rapproche du bout quand la masse s'aplatit
		Vector3f cc = new Vector3f(a).mul(len * (1.0F - sL)).add(c);
		blob(m, cc, new Vector3f(e1).mul(R * sP), new Vector3f(a).mul(len * sL), new Vector3f(e2).mul(R * sP), 24, 16, 1.0F, 0.035F, h);
		if (grow > 0.02F) {
			int k = 0;
			for (float[] ring : SPIKE_RINGS) {
				float pol = ring[0] * Mth.DEG_TO_RAD;
				int n = (int) ring[1];
				if (pol < 0.01F && !tip) {
					k++;
					continue;
				}
				for (int i = 0; i < n; i++, k++) {
					float az = spin + (i + 0.5F * (k % 2)) * Mth.TWO_PI / n + ring[0] * 0.05F;
					float cp = Mth.cos(pol), sp = Mth.sin(pol);
					Vector3f perp = new Vector3f(e1).mul(Mth.cos(az)).add(new Vector3f(e2).mul(Mth.sin(az)));
					// point de la surface et normale de l'ovoïde déformé
					Vector3f base = new Vector3f(a).mul(cp * len * sL * 0.9F).add(new Vector3f(perp).mul(sp * R * sP * 0.9F)).add(cc);
					Vector3f nrm = new Vector3f(a).mul(cp / (1.3F * sL)).add(new Vector3f(perp).mul(sp / sP)).normalize();
					float var = 0.9F + 0.2F * (((k * 37) % 7) / 6.0F);
					float l = ring[2] * R * var * (1.0F + 0.18F * sharp) * grow;
					Vector3f tipP = new Vector3f(nrm).mul(l).add(base);
					Vector3f mid = new Vector3f(nrm).mul(l * 0.45F).add(base);
					float rb = R * (0.21F - 0.04F * sharp) * Math.min(1.0F, 0.4F + grow);
					sweep(m, new Vector3f[] {base, mid, tipP}, new float[] {rb, rb * 0.55F, R * 0.012F}, new float[] {h, h, h}, 9, false, true, 0);
				}
			}
		}
		// coulures de pâte blanche là où le bras se fond dans la masse
		for (int i = 0; i < 4; i++) {
			float az = i * 1.5708F + 0.6F;
			Vector3f perp = new Vector3f(e1).mul(Mth.cos(az)).add(new Vector3f(e2).mul(Mth.sin(az)));
			float pol = 2.55F;
			Vector3f p = new Vector3f(a).mul(Mth.cos(pol) * len * sL * 0.95F).add(new Vector3f(perp).mul(Mth.sin(pol) * R * sP * 0.95F)).add(cc);
			float d = R * (0.16F + 0.04F * (i % 2));
			blob(m, p, new Vector3f(perp).mul(d * 1.1F), new Vector3f(a).mul(-d * 1.6F), new Vector3f(perp).cross(a).mul(d), 10, 8, 1.0F, 0.12F, 0.0F);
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

	static float easeIn(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * x;
	}

	/** Dépasse un peu puis revient (élastique du mochi). */
	static float easeOutBack(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		float c1 = 1.9F, c3 = c1 + 1;
		return 1 + c3 * (float) Math.pow(x - 1, 3) + c1 * (float) Math.pow(x - 1, 2);
	}

	/** Ressort amorti : 0 -> 1 avec des oscillations qui s'éteignent (gélatine). */
	static float elastic(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		if (x >= 1.0F) {
			return 1.0F;
		}
		return 1.0F - (float) Math.exp(-6.0 * x) * Mth.cos(x * 10.5F);
	}

	/** Repère d'une direction : f (avant, unitaire), s (côté, horizontal si possible), u (haut). */
	public static Vector3f[] frame(Vector3f dir) {
		Vector3f f = new Vector3f(dir).normalize();
		Vector3f s = Math.abs(f.y) < 0.97F ? new Vector3f(f).cross(0, 1, 0).normalize() : new Vector3f(1, 0, 0);
		Vector3f u = new Vector3f(s).cross(f).normalize();
		return new Vector3f[] {f, s, u};
	}
}
