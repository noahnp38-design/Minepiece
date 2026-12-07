package minepiece.noah.client.phoenix;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Maillage lisse du phénix V2, modelé dans Blender (tools/blender/make_phoenix_models.py) et exporté en texte (.phx) :
 * sommets dans la pose de repos AFFICHÉE du squelette .bbmodel (pixels, Y vers le haut), chacun lié à 3 os au plus
 * (skinning). À l'affichage : S_i = matrice animée de l'os i · inverse(matrice de repos de l'os i), exactement le calcul
 * des aperçus Blender.
 * Genres de sommets : 0 = flamme (pleine lumière), 1 = éclairé (serres, bec, yeux), 2 = anneau doré (pleine lumière).
 * Alpha d'un sommet = force du feu qui défile par-dessus (passe « scroll »).
 * Points de flamme (locators) : où poser les flammes simulées (planche flames.png), sur leur os.
 */
public final class PhxMesh {
	/** Un point de flamme : os (indice .phx), position et direction de repos (pixels), taille (pixels), couleur, graine. */
	public record Loc(int bone, float x, float y, float z, float dx, float dy, float dz, float size, int type, int seed) {}

	public final String name;
	public final String[] boneNames;
	final int n;
	final float[] pos, nrm, uv, alpha;
	/** Ondulation du feu par sommet (0 = immobile, 1 = pointe de mèche). */
	final float[] flut;
	final int[] rgb;
	final byte[] kind;
	final int[] bi;
	final float[] bw;
	/** Faces : 4 sommets chacune (un triangle répète son dernier sommet) ; les rendus d'entité sont en quads. */
	final int[] quad;
	final int nf;
	/** Os du premier sommet de chaque face (masques : ailes en transformation, plumes isolées). */
	final int[] faceBone;
	/** Couleur du trait d'encre (contour) et couleur à peine éclaircie du feu qui défile, par sommet. */
	final int[] ink, lit;
	public final Loc[] locs;

	// lien avec un squelette (un .bbmodel) : os .phx -> os du modèle, inverses des matrices de repos
	private BbModel bound;
	private int[] map;
	private Matrix4f[] restInv;

	// sommets transformés (une instance à la fois : le rendu est séquentiel)
	private final float[] sp, sn;
	private Object skinnedFor;
	// ondulation du feu pour les prochains rendus : temps, amplitude (unités d'affichage), haut de l'affichage
	private float flutT, flutAmp, upX, upY = 1.0F, upZ;

	private PhxMesh(String name, String[] bones, int n, int t, int l) {
		this.name = name;
		this.boneNames = bones;
		this.n = n;
		pos = new float[n * 3];
		nrm = new float[n * 3];
		uv = new float[n * 2];
		alpha = new float[n];
		flut = new float[n];
		rgb = new int[n];
		kind = new byte[n];
		bi = new int[n * 3];
		bw = new float[n * 3];
		nf = t;
		quad = new int[t * 4];
		ink = new int[n];
		lit = new int[n];
		faceBone = new int[t];
		locs = new Loc[l];
		sp = new float[n * 3];
		sn = new float[n * 3];
	}

	// ------------------------------------------------------------------ chargement

	/** assets/minepiece/phoenix/&lt;file&gt;.phx ; maillage vide si illisible (le jeu continue). */
	public static PhxMesh load(String file) {
		Identifier id = MinePiece.id("phoenix/" + file + ".phx");
		try {
			InputStream in = null;
			var res = Minecraft.getInstance().getResourceManager().getResource(id);
			if (res.isPresent()) {
				in = res.get().open();
			}
			if (in == null) {
				in = PhxMesh.class.getResourceAsStream("/assets/minepiece/phoenix/" + file + ".phx");
			}
			if (in == null) {
				throw new IllegalStateException("introuvable : " + id);
			}
			try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8), 1 << 16)) {
				return parse(file, r);
			}
		} catch (Exception e) {
			MinePiece.LOGGER.error("Maillage du phénix illisible : {}", id, e);
			return new PhxMesh(file, new String[0], 0, 0, 0);
		}
	}

	private static String[] split(String line) {
		return line.trim().split(" ");
	}

	private static PhxMesh parse(String name, BufferedReader r) throws Exception {
		String head = r.readLine();
		if (head == null || !head.startsWith("phx")) throw new IllegalStateException("en-tête .phx attendu");
		int nb = Integer.parseInt(split(r.readLine())[1]);
		String[] bones = new String[nb];
		for (int i = 0; i < nb; i++) bones[i] = r.readLine().trim();
		int nv = Integer.parseInt(split(r.readLine())[1]);
		List<String> vl = new ArrayList<>(nv);
		for (int i = 0; i < nv; i++) vl.add(r.readLine());
		int nt = Integer.parseInt(split(r.readLine())[1]);
		List<String> tl = new ArrayList<>(nt);
		for (int i = 0; i < nt; i++) tl.add(r.readLine());
		String ll = r.readLine();
		int nl = ll == null ? 0 : Integer.parseInt(split(ll)[1]);
		PhxMesh m = new PhxMesh(name, bones, nv, nt, nl);
		for (int i = 0; i < nv; i++) {
			String[] f = split(vl.get(i));
			for (int k = 0; k < 3; k++) {
				m.pos[i * 3 + k] = Float.parseFloat(f[k]);
				m.nrm[i * 3 + k] = Float.parseFloat(f[3 + k]);
			}
			m.uv[i * 2] = Float.parseFloat(f[6]);
			m.uv[i * 2 + 1] = Float.parseFloat(f[7]);
			int cr = Math.round(Float.parseFloat(f[8]) * 255), cg = Math.round(Float.parseFloat(f[9]) * 255), cb = Math.round(Float.parseFloat(f[10]) * 255);
			m.rgb[i] = cr << 16 | cg << 8 | cb;
			m.alpha[i] = Float.parseFloat(f[11]);
			if (f.length > 19) m.flut[i] = Float.parseFloat(f[19]);
			m.kind[i] = (byte) Integer.parseInt(f[12]);
			// trait d'encre : bleu soutenu sous le feu cyan, orange brûlé sous l'or, gris bleuté sous les serres
			float[] ik = m.kind[i] == 1 ? new float[] {0.3F, 0.4F, 0.6F} : cr > cb ? new float[] {0.78F, 0.36F, 0.15F} : new float[] {0.25F, 0.5F, 0.8F};
			m.ink[i] = (int) (cr * ik[0]) << 16 | (int) (cg * ik[1]) << 8 | (int) (cb * ik[2]);
			m.lit[i] = (cr + (int) ((255 - cr) * 0.3F)) << 16 | (cg + (int) ((255 - cg) * 0.3F)) << 8 | (cb + (int) ((255 - cb) * 0.3F));
			for (int k = 0; k < 3; k++) {
				m.bi[i * 3 + k] = Integer.parseInt(f[13 + k * 2]);
				m.bw[i * 3 + k] = Float.parseFloat(f[14 + k * 2]);
			}
		}
		for (int i = 0; i < nt; i++) {
			String[] f = split(tl.get(i));
			// 3 ou 4 sommets : un triangle répète son dernier sommet (quad dégénéré)
			for (int k = 0; k < 4; k++) m.quad[i * 4 + k] = Integer.parseInt(f[Math.min(k, f.length - 1)]);
			m.faceBone[i] = m.bi[m.quad[i * 4] * 3];
		}
		for (int i = 0; i < nl; i++) {
			String[] f = split(r.readLine());
			m.locs[i] = new Loc(Integer.parseInt(f[0]), Float.parseFloat(f[1]), Float.parseFloat(f[2]), Float.parseFloat(f[3]), Float.parseFloat(f[4]),
					Float.parseFloat(f[5]), Float.parseFloat(f[6]), Float.parseFloat(f[7]), Integer.parseInt(f[8]), Integer.parseInt(f[9]));
		}
		return m;
	}

	// ------------------------------------------------------------------ squelette

	private void bind(BbModel model) {
		if (model == bound) return;
		map = new int[boneNames.length];
		restInv = new Matrix4f[boneNames.length];
		Matrix4f[] rest = model.matrices(null, new Matrix4f(), null);
		for (int i = 0; i < boneNames.length; i++) {
			Integer b = model.index.get(boneNames[i]);
			map[i] = b == null ? -1 : b;
			restInv[i] = b == null ? new Matrix4f() : new Matrix4f(rest[b]).invert();
		}
		bound = model;
		skinnedFor = null;
	}

	/** Matrices de skinning (par os .phx) pour les matrices animées du modèle. Os inconnu : matrice nulle (caché). */
	public Matrix4f[] skinMats(BbModel model, Matrix4f[] mats) {
		bind(model);
		Matrix4f[] s = new Matrix4f[boneNames.length];
		for (int i = 0; i < s.length; i++) {
			s[i] = map[i] < 0 ? new Matrix4f().zero() : new Matrix4f(mats[map[i]]).mul(restInv[i]);
		}
		return s;
	}

	/** Os du modèle lié correspondant à l'os .phx i (-1 si absent). */
	public int modelBone(int i) {
		return map == null || i < 0 || i >= map.length ? -1 : map[i];
	}

	/**
	 * Ondulation du feu pour les prochains rendus : temps (ticks), amplitude (unités d'affichage, 0 = immobile) et
	 * direction du haut dans le repère d'affichage (les pointes de flamme y lèchent).
	 */
	public void flutter(float time, float amp, float ux, float uy, float uz) {
		flutT = time;
		flutAmp = amp;
		upX = ux;
		upY = uy;
		upZ = uz;
		skinnedFor = null;
	}

	/** Calcule les sommets transformés pour ces matrices (rien si déjà fait pour le même tableau). */
	private void skin(Matrix4f[] S) {
		if (skinnedFor == S) return;
		skinnedFor = S;
		int nb = S.length;
		float[] m = new float[nb * 12];
		for (int i = 0; i < nb; i++) {
			Matrix4f a = S[i];
			int o = i * 12;
			m[o] = a.m00(); m[o + 1] = a.m01(); m[o + 2] = a.m02();
			m[o + 3] = a.m10(); m[o + 4] = a.m11(); m[o + 5] = a.m12();
			m[o + 6] = a.m20(); m[o + 7] = a.m21(); m[o + 8] = a.m22();
			m[o + 9] = a.m30(); m[o + 10] = a.m31(); m[o + 11] = a.m32();
		}
		for (int v = 0; v < n; v++) {
			float x = pos[v * 3], y = pos[v * 3 + 1], z = pos[v * 3 + 2];
			float nx = nrm[v * 3], ny = nrm[v * 3 + 1], nz = nrm[v * 3 + 2];
			float px = 0, py = 0, pz = 0, qx = 0, qy = 0, qz = 0;
			for (int k = 0; k < 3; k++) {
				float w = bw[v * 3 + k];
				if (w <= 0.0F) continue;
				int o = bi[v * 3 + k] * 12;
				px += w * (m[o] * x + m[o + 3] * y + m[o + 6] * z + m[o + 9]);
				py += w * (m[o + 1] * x + m[o + 4] * y + m[o + 7] * z + m[o + 10]);
				pz += w * (m[o + 2] * x + m[o + 5] * y + m[o + 8] * z + m[o + 11]);
				qx += w * (m[o] * nx + m[o + 3] * ny + m[o + 6] * nz);
				qy += w * (m[o + 1] * nx + m[o + 4] * ny + m[o + 7] * nz);
				qz += w * (m[o + 2] * nx + m[o + 5] * ny + m[o + 8] * nz);
			}
			float l = (float) Math.sqrt(qx * qx + qy * qy + qz * qz);
			if (l > 1.0E-8F) {
				qx /= l;
				qy /= l;
				qz /= l;
			}
			float fl = flut[v] * flutAmp;
			if (fl > 0.0F) {
				// le feu vit : la plume bat le long de sa normale et ses pointes lèchent vers le haut, en vagues qui
				// remontent vers la pointe (phase prise sur la position de repos : stable d'une image à l'autre)
				float ph = flutT * 0.32F - (x * 0.21F + y * 0.27F + z * 0.17F);
				float a = Mth.sin(ph) * fl, b = (0.55F + 0.45F * Mth.sin(ph * 1.37F + 1.1F)) * fl * 0.7F;
				px += qx * a + upX * b;
				py += qy * a + upY * b;
				pz += qz * a + upZ * b;
			}
			sp[v * 3] = px;
			sp[v * 3 + 1] = py;
			sp[v * 3 + 2] = pz;
			sn[v * 3] = qx;
			sn[v * 3 + 1] = qy;
			sn[v * 3 + 2] = qz;
		}
	}

	private boolean masked(int t, boolean[] mask, boolean keepMasked) {
		if (mask == null) return false;
		int b = map == null ? -1 : map[faceBone[t]];
		boolean in = b >= 0 && b < mask.length && mask[b];
		return keepMasked ? !in : in;
	}

	/** Plancher du plus petit u (c = 0) ou v (c = 1) des 4 sommets de la face qui commence en o. */
	private float floorMin(float[] uv, int o, int c) {
		float m = Float.MAX_VALUE;
		for (int k = 0; k < 4; k++) m = Math.min(m, uv[quad[o + k] * 2 + c]);
		return (float) Math.floor(m);
	}

	// ------------------------------------------------------------------ rendu

	/**
	 * Passe de base (rendu opaque, faces arrière éliminées) : couleurs des sommets sur le grain doux de body.png, pleine
	 * lumière pour le feu et l'or, éclairage normal pour les serres. hide : os du modèle à ne pas dessiner (null = tout).
	 */
	public void emitBase(VertexConsumer vc, PoseStack.Pose pose, Matrix4f[] S, int light, boolean[] hide) {
		skin(S);
		for (int t = 0; t < nf; t++) {
			if (masked(t, hide, false)) continue;
			int o = t * 4;
			float fu = floorMin(uv, o, 0), fv = floorMin(uv, o, 1);
			for (int k = 0; k < 4; k++) baseVertex(vc, pose, quad[o + k], fu, fv, light);
		}
	}

	private void baseVertex(VertexConsumer vc, PoseStack.Pose pose, int v, float fu, float fv, int light) {
		float u = Math.min(0.999F, (uv[v * 2] - fu) * 0.25F), w = Math.min(0.999F, (uv[v * 2 + 1] - fv) * 0.25F);
		int col = 0xFF000000 | rgb[v];
		var q = vc.addVertex(pose, sp[v * 3], sp[v * 3 + 1], sp[v * 3 + 2]).setColor(col).setUv(u, w).setOverlay(OverlayTexture.NO_OVERLAY);
		if (kind[v] == 1) {
			q.setLight(light).setNormal(pose, sn[v * 3], sn[v * 3 + 1], sn[v * 3 + 2]);
		} else {
			// le feu n'est jamais assombri : normale brute vers le ciel, pleine lumière
			q.setLight(0xF000F0).setNormal(0.0F, 1.0F, 0.0F);
		}
	}

	/**
	 * Contour d'encre de dessin animé (même rendu que la passe de base) : coque gonflée le long des normales, faces dans
	 * l'ordre inverse, si bien que seul son bord dépasse autour de chaque plume. push : épaisseur du trait (pixels du modèle).
	 */
	public void emitOutline(VertexConsumer vc, PoseStack.Pose pose, Matrix4f[] S, float push, boolean[] hide) {
		if (push <= 0.0F) return;
		skin(S);
		for (int t = 0; t < nf; t++) {
			if (masked(t, hide, false)) continue;
			int o = t * 4;
			for (int k = 3; k >= 0; k--) {
				int v = quad[o + k];
				vc.addVertex(pose, sp[v * 3] + sn[v * 3] * push, sp[v * 3 + 1] + sn[v * 3 + 1] * push, sp[v * 3 + 2] + sn[v * 3 + 2] * push)
						.setColor(0xFF000000 | ink[v]).setUv(0.5F, 0.5F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(0.0F, 1.0F, 0.0F);
			}
		}
	}

	/**
	 * Feu qui défile sur le corps (planche scroll.png, rendu translucide émissif) : langues de lumière teintées par la
	 * couleur du sommet (à peine éclaircie), qui coulent vers le bord de fuite. only : os du modèle à dessiner (null = tous).
	 */
	public void emitScroll(VertexConsumer vc, PoseStack.Pose pose, Matrix4f[] S, float su, float sv, float a, boolean[] only) {
		if (a <= 0.01F) return;
		skin(S);
		float[] u = new float[4], w = new float[4];
		for (int t = 0; t < nf; t++) {
			int o = t * 4;
			int ia = quad[o], ib = quad[o + 1], ic = quad[o + 2], id = quad[o + 3];
			if (kind[ia] == 1 || alpha[ia] + alpha[ib] + alpha[ic] + alpha[id] < 0.06F) continue;
			if (masked(t, only, true)) continue;
			float fu = Float.MAX_VALUE, fv = Float.MAX_VALUE;
			for (int k = 0; k < 4; k++) {
				int v = quad[o + k];
				u[k] = uv[v * 2] + su;
				w[k] = uv[v * 2 + 1] - sv;
				fu = Math.min(fu, u[k]);
				fv = Math.min(fv, w[k]);
			}
			fu = (float) Math.floor(fu);
			fv = (float) Math.floor(fv);
			for (int k = 0; k < 4; k++) scrollVertex(vc, pose, quad[o + k], (u[k] - fu) * 0.25F, (w[k] - fv) * 0.25F, a);
		}
	}

	private void scrollVertex(VertexConsumer vc, PoseStack.Pose pose, int v, float u, float w, float a) {
		int al = Math.max(0, Math.min(255, (int) (alpha[v] * a * 255.0F)));
		vc.addVertex(pose, sp[v * 3], sp[v * 3 + 1], sp[v * 3 + 2]).setColor(al << 24 | lit[v]).setUv(Math.min(0.999F, u), Math.min(0.999F, w))
				.setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(0.0F, 1.0F, 0.0F);
	}

	/** Parties en fondu (rendu translucide émissif sur body.png) : ailes qui naissent du feu ou s'y dissolvent. */
	public void emitFade(VertexConsumer vc, PoseStack.Pose pose, Matrix4f[] S, float a, boolean[] only) {
		if (a <= 0.01F) return;
		skin(S);
		int al = Math.max(0, Math.min(255, (int) (a * 255.0F))) << 24;
		for (int t = 0; t < nf; t++) {
			if (masked(t, only, true)) continue;
			int o = t * 4;
			float fu = floorMin(uv, o, 0), fv = floorMin(uv, o, 1);
			for (int k = 0; k < 4; k++) {
				int v = quad[o + k];
				vc.addVertex(pose, sp[v * 3], sp[v * 3 + 1], sp[v * 3 + 2]).setColor(al | rgb[v])
						.setUv(Math.min(0.999F, (uv[v * 2] - fu) * 0.25F), Math.min(0.999F, (uv[v * 2 + 1] - fv) * 0.25F))
						.setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(0.0F, 1.0F, 0.0F);
			}
		}
	}

	/**
	 * Un seul os, sans skinning, avec la matrice d'instance m (plumes de la Tempête) : passe de base (scroll = false, rendu
	 * opaque, avec son contour d'encre si outline > 0) ou feu qui défile (scroll = true, translucide émissif, alpha a).
	 */
	public void emitRigid(VertexConsumer vc, PoseStack.Pose pose, int bone, Matrix4f m, boolean scroll, float sv, float a, float outline) {
		Vector3f p = new Vector3f(), q = new Vector3f();
		for (int t = 0; t < nf; t++) {
			if (faceBone[t] != bone) continue;
			int o = t * 4;
			int ia = quad[o], ib = quad[o + 1], ic = quad[o + 2], id = quad[o + 3];
			if (scroll && (kind[ia] == 1 || alpha[ia] + alpha[ib] + alpha[ic] + alpha[id] < 0.06F)) continue;
			float fu = floorMin(uv, o, 0), fv = Float.MAX_VALUE;
			for (int k = 0; k < 4; k++) fv = Math.min(fv, uv[quad[o + k] * 2 + 1] - sv);
			fv = (float) Math.floor(fv);
			for (int k = 0; k < 4; k++) {
				int v = quad[o + k];
				m.transformPosition(p.set(pos[v * 3], pos[v * 3 + 1], pos[v * 3 + 2]));
				float u = Math.min(0.999F, (uv[v * 2] - fu) * 0.25F), w = Math.min(0.999F, (uv[v * 2 + 1] - sv - fv) * 0.25F);
				int col = scroll ? Math.max(0, Math.min(255, (int) (alpha[v] * a * 255.0F))) << 24 | lit[v] : 0xFF000000 | rgb[v];
				vc.addVertex(pose, p.x, p.y, p.z).setColor(col).setUv(u, w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(0.0F, 1.0F, 0.0F);
			}
			if (scroll || outline <= 0.0F) continue;
			for (int k = 3; k >= 0; k--) {
				int v = quad[o + k];
				m.transformDirection(q.set(nrm[v * 3], nrm[v * 3 + 1], nrm[v * 3 + 2])).normalize(outline);
				m.transformPosition(p.set(pos[v * 3], pos[v * 3 + 1], pos[v * 3 + 2])).add(q);
				vc.addVertex(pose, p.x, p.y, p.z).setColor(0xFF000000 | ink[v]).setUv(0.5F, 0.5F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0)
						.setNormal(0.0F, 1.0F, 0.0F);
			}
		}
	}


	/** Indice .phx de l'os nommé (-1 si absent). */
	public int boneIndex(String bone) {
		for (int i = 0; i < boneNames.length; i++) if (boneNames[i].equals(bone)) return i;
		return -1;
	}

	/**
	 * Point de flamme i posé par les matrices de skinning : position (out) et direction (dir, longueur = taille de la flamme
	 * dans le repère d'affichage). Faux si son os est replié (échelle quasi nulle).
	 */
	public boolean loc(int i, Matrix4f[] S, Vector3f out, Vector3f dir) {
		Loc l = locs[i];
		Matrix4f m = S[l.bone()];
		if (BbModel.tiny(m)) return false;
		m.transformPosition(out.set(l.x(), l.y(), l.z()));
		m.transformDirection(dir.set(l.dx(), l.dy(), l.dz()).mul(l.size()));
		return true;
	}

	public boolean empty() {
		return n == 0;
	}
}
