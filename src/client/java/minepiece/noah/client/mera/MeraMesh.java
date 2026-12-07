package minepiece.noah.client.mera;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Maillages du Mera Mera no Mi modelés dans Blender (tools/blender/make_mera_models.py) : poing du Hiken, entonnoir de
 * la tornade, soleil. Fichiers texte assets/minepiece/mera/<nom>.mesh : "v n" puis x y z nx ny nz u v, "t n" puis a b c.
 * Les triangles qui chevauchent la couture de la texture (u qui repasse de 1 à 0) sont dédoublés au chargement.
 *
 * Feu des surfaces : la texture fire_scroll (feu qui se répète, tuilée 4 x 4 dans fire_scroll.png) défile sur le
 * maillage ; les UV restent dans [0, 1] (décalage dans le premier tiers), donc aucune dépendance au mode de répétition
 * des textures du jeu.
 */
public final class MeraMesh {
	public static final Identifier FIRE_SCROLL = MinePiece.id("textures/fx/mera/fire_scroll.png");
	private static final Map<String, MeraMesh> CACHE = new HashMap<>();

	final float[] pos;
	final float[] nrm;
	final float[] uv;
	final int[] tri;

	private MeraMesh(float[] pos, float[] nrm, float[] uv, int[] tri) {
		this.pos = pos;
		this.nrm = nrm;
		this.uv = uv;
		this.tri = tri;
	}

	public static MeraMesh get(String name) {
		return CACHE.computeIfAbsent(name, MeraMesh::load);
	}

	private static MeraMesh load(String name) {
		String path = "/assets/minepiece/mera/" + name + ".mesh";
		try (InputStream in = MeraMesh.class.getResourceAsStream(path)) {
			if (in == null) {
				MinePiece.LOGGER.warn("Maillage du Mera introuvable : {}", path);
				return new MeraMesh(new float[0], new float[0], new float[0], new int[0]);
			}
			BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
			int nv = Integer.parseInt(r.readLine().trim().split("\\s+")[1]);
			float[] p = new float[nv * 3], n = new float[nv * 3], t = new float[nv * 2];
			for (int i = 0; i < nv; i++) {
				String[] s = r.readLine().trim().split("\\s+");
				for (int k = 0; k < 3; k++) {
					p[i * 3 + k] = Float.parseFloat(s[k]);
					n[i * 3 + k] = Float.parseFloat(s[3 + k]);
				}
				t[i * 2] = Float.parseFloat(s[6]);
				t[i * 2 + 1] = Float.parseFloat(s[7]);
			}
			int nt = Integer.parseInt(r.readLine().trim().split("\\s+")[1]);
			int[] tris = new int[nt * 3];
			for (int i = 0; i < nt; i++) {
				String[] s = r.readLine().trim().split("\\s+");
				for (int k = 0; k < 3; k++) {
					tris[i * 3 + k] = Integer.parseInt(s[k]);
				}
			}
			return seamFix(p, n, t, tris);
		} catch (Exception e) {
			MinePiece.LOGGER.warn("Maillage du Mera illisible : " + path, e);
			return new MeraMesh(new float[0], new float[0], new float[0], new int[0]);
		}
	}

	/** Dédouble les sommets des triangles à cheval sur la couture u (u + 1 pour les petits u). */
	private static MeraMesh seamFix(float[] p, float[] n, float[] t, int[] tris) {
		int nv = p.length / 3;
		java.util.List<float[]> extra = new java.util.ArrayList<>();
		Map<Integer, Integer> dup = new HashMap<>();
		for (int i = 0; i < tris.length; i += 3) {
			float u0 = t[tris[i] * 2], u1 = t[tris[i + 1] * 2], u2 = t[tris[i + 2] * 2];
			float mx = Math.max(u0, Math.max(u1, u2)), mn = Math.min(u0, Math.min(u1, u2));
			if (mx - mn <= 0.5F) {
				continue;
			}
			for (int k = 0; k < 3; k++) {
				int vi = tris[i + k];
				if (t[vi * 2] < 0.5F) {
					Integer d = dup.get(vi);
					if (d == null) {
						d = nv + extra.size();
						dup.put(vi, d);
						extra.add(new float[] {p[vi * 3], p[vi * 3 + 1], p[vi * 3 + 2], n[vi * 3], n[vi * 3 + 1], n[vi * 3 + 2], t[vi * 2] + 1.0F,
								t[vi * 2 + 1]});
					}
					tris[i + k] = d;
				}
			}
		}
		int total = nv + extra.size();
		float[] P = java.util.Arrays.copyOf(p, total * 3), N = java.util.Arrays.copyOf(n, total * 3), T = java.util.Arrays.copyOf(t, total * 2);
		for (int j = 0; j < extra.size(); j++) {
			float[] e = extra.get(j);
			int vi = nv + j;
			System.arraycopy(e, 0, P, vi * 3, 3);
			System.arraycopy(e, 3, N, vi * 3, 3);
			T[vi * 2] = e[6];
			T[vi * 2 + 1] = e[7];
		}
		return new MeraMesh(P, N, T, tris);
	}

	/**
	 * Dessine le maillage en feu (texture fire_scroll défilante, rendu translucide émissif) : centre c (relatif à la
	 * caméra ou au repère du PoseStack), rotation q, échelle (sx, sy, sz) ; scrollU / scrollV : défilement (en tours de
	 * la texture) ; repU / repV : répétitions de la texture sur le maillage (1 ou 2) ; core / edge : couleur ARGB face
	 * à la caméra et sur la silhouette (le bord s'estompe : volume de feu, pas une coque nette).
	 */
	public void drawFire(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, Quaternionf q, float sx, float sy, float sz, float scrollU,
			float scrollV, float repU, float repV, int core, int edge) {
		if (tri.length == 0) {
			return;
		}
		float ou = (scrollU % 1.0F + 1.0F) % 1.0F, ov = (scrollV % 1.0F + 1.0F) % 1.0F;
		int nv = pos.length / 3;
		float[] wx = new float[nv], wy = new float[nv], wz = new float[nv];
		int[] col = new int[nv];
		Vector3f tmp = new Vector3f(), nn = new Vector3f();
		for (int i = 0; i < nv; i++) {
			tmp.set(pos[i * 3] * sx, pos[i * 3 + 1] * sy, pos[i * 3 + 2] * sz);
			if (q != null) {
				tmp.rotate(q);
			}
			tmp.add(c);
			wx[i] = tmp.x;
			wy[i] = tmp.y;
			wz[i] = tmp.z;
			nn.set(nrm[i * 3] / sx, nrm[i * 3 + 1] / sy, nrm[i * 3 + 2] / sz);
			if (q != null) {
				nn.rotate(q);
			}
			Vector3f pw = pose.pose().transformPosition(new Vector3f(tmp));
			Vector3f nw = pose.normal().transform(new Vector3f(nn)).normalize();
			float facing = Math.abs(nw.dot(pw.normalize()));
			float k = MeraToon.sm((facing - 0.05F) / 0.65F);
			col[i] = lerpArgb(edge, core, k);
		}
		for (int i = 0; i < tri.length; i += 3) {
			for (int k = 0; k < 4; k++) {
				int vi = tri[i + Math.min(k, 2)];
				// texture tuilée 4 x 4 : on lit une fenêtre de (repU, repV) tuiles décalée de (ou, ov) tuile
				float u = (ou + uv[vi * 2] * repU) / 4.0F, v = (ov + uv[vi * 2 + 1] * repV) / 4.0F;
				vc.addVertex(pose, wx[vi], wy[vi], wz[vi]).setColor(col[vi]).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
						.setLight(MeraToon.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
			}
		}
	}

	static int lerpArgb(int a, int b, float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		int aa = (int) Mth.lerp(k, a >>> 24, b >>> 24);
		return aa << 24 | MeraToon.lerpRgb(a, b, k);
	}
}
