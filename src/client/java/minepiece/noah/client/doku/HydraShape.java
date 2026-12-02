package minepiece.noah.client.doku;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;

import minepiece.noah.client.doku.VenomBody.Mesh;
import minepiece.noah.client.doku.VenomBody.Prim;

/**
 * Tête d'hydre dans le même style que le Venom Demon : sculptée dans le poison (VenomBody, grille fine), fondue d'un seul
 * bloc. Tête de serpent de poison comme la Hydra de l'anime, sans yeux, aussi épaisse que le cou qu'elle prolonge : deux
 * longues mâchoires arrondies, creusées, bordées de grands crocs de poison en dents de scie ; dessus en poison foncé (bord
 * ondulé, traînées qui coulent sur les côtés), coulures sous le menton ; les deux mâchoires s'écartent pour s'ouvrir
 * (plusieurs ouvertures calculées une fois et gardées). Le cou (tube de poison, dos pourpre, pics, coulures) : neck.
 * Java pur : repère local de la tête, en unités d'échelle (x à droite, y en haut, z vers l'avant, 0 = attache du cou,
 * bout du museau vers z = 1,9).
 */
final class HydraShape {
	/** Ouvertures de la mâchoire gardées (0 = fermée, 1 = grande ouverte). */
	static final int JAW_LEVELS = 6;
	/** Angle de la mâchoire grande ouverte (radians). */
	static final float JAW_MAX = 1.0F;

	private HydraShape() {}

	/** Grille fine de la tête (unités d'échelle) : 5 cm par cellule à l'échelle 1. */
	static VenomBody grid() {
		VenomBody g = new VenomBody(0.05F, -0.95F, -2.1F, -1.0F, 39, 73, 66);
		g.darkLo = 0;
		g.darkHi = 1;
		return g;
	}

	static float[] p(float x, float y, float z) {
		return new float[] {x, y, z};
	}

	static float[] sub(float[] a, float[] b) {
		return new float[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]};
	}

	static float[] mul(float[] a, float k) {
		return new float[] {a[0] * k, a[1] * k, a[2] * k};
	}

	static float dot(float[] a, float[] b) {
		return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
	}

	static float[] cross(float[] a, float[] b) {
		return new float[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
	}

	static float[] norm(float[] a) {
		float l = (float) Math.sqrt(dot(a, a)) + 1.0E-6F;
		return new float[] {a[0] / l, a[1] / l, a[2] / l};
	}

	/** Point c décalé de ka le long de a et de kb le long de b. */
	static float[] along(float[] c, float[] a, float ka, float[] b, float kb) {
		return new float[] {c[0] + a[0] * ka + b[0] * kb, c[1] + a[1] * ka + b[1] * kb, c[2] + a[2] * ka + b[2] * kb};
	}

	/** Point de la mâchoire du bas ouverte de l'angle a (elle tourne autour de son attache, sous le crâne). */
	static float[] jawPt(float a, float x, float y, float z) {
		float py = -0.1F, pz = 0.15F;
		float dy = y - py, dz = z - pz, c = (float) Math.cos(a), s = (float) Math.sin(a);
		return new float[] {x, py + dy * c - dz * s, pz + dy * s + dz * c};
	}

	/** Point de la mâchoire du haut : elle se relève un peu quand la gueule s'ouvre (les deux mâchoires s'écartent). */
	static float[] upPt(float a, float x, float y, float z) {
		return jawPt(-a * 0.35F, x, y, z);
	}

	/**
	 * Construit la tête (mâchoire ouverte à jaw 0..1) et l'ajoute au maillage, en matière « visage » (M_FACE). Tête de
	 * serpent de poison, aussi épaisse que le cou qu'elle prolonge, sans yeux : deux grandes mâchoires arrondies (bout en
	 * bulbe), creusées dessous, bordées de grands crocs de poison en dents de scie (plus clairs, foncés à la racine) ;
	 * poison foncé dessus, gorge sombre, coulures sous le menton.
	 */
	static void head(VenomBody g, float jaw, Mesh m) {
		float a = jaw * JAW_MAX;
		List<Prim> out = new ArrayList<>();
		// arrière du crâne : il prolonge le cou (même épaisseur)
		out.add(Prim.chain(new float[][] {p(0, 0.0F, -0.2F), upPt(a * 0.5F, 0, 0.02F, 0.15F)}, new float[] {0.44F, 0.42F}));
		// mâchoire du haut : bande large et fine au-dessus de la gueule (aussi large que le cou), avant arrondi en travers ;
		// creusée dessous en grand
		for (int s = -1; s <= 1; s += 2) {
			out.add(Prim.chain(new float[][] {upPt(a, s * 0.2F, 0.12F, 0.25F), upPt(a, s * 0.23F, 0.1F, 0.8F), upPt(a, s * 0.22F, 0.1F, 1.22F)}, new float[] {0.26F, 0.21F,
					0.19F}));
			out.add(Prim.chain(new float[][] {upPt(a, s * 0.13F, -0.24F, 0.3F), upPt(a, s * 0.14F, -0.22F, 0.9F), upPt(a, s * 0.12F, -0.2F, 1.25F)}, new float[] {0.24F,
					0.24F, 0.2F}).w(-3));
		}
		out.add(Prim.chain(new float[][] {upPt(a, -0.22F, 0.1F, 1.3F), upPt(a, 0, 0.11F, 1.4F), upPt(a, 0.22F, 0.1F, 1.3F)}, new float[] {0.18F, 0.19F, 0.18F}));
		// traînées de poison foncé qui coulent du dessus sur les côtés de la mâchoire
		for (int s = -1; s <= 1; s += 2) {
			for (int i = 0; i < 3; i++) {
				float z = 0.4F + i * 0.38F + (s > 0 ? 0.12F : 0), len = 0.18F + 0.08F * ((i + (s > 0 ? 1 : 0)) % 2);
				out.add(Prim.chain(new float[][] {upPt(a, s * 0.26F, 0.27F, z), upPt(a, s * 0.4F, 0.16F, z + 0.06F), upPt(a, s * 0.42F, 0.16F - len, z + 0.1F)},
						new float[] {0.07F, 0.06F, 0.055F}).tag(VenomBody.PAINT));
			}
		}
		// crocs du haut : grands triangles de poison tout autour de la gueule (côtés, puis en arc sur l'avant), pointés vers
		// le bas et un peu vers l'intérieur
		for (int s = -1; s <= 1; s += 2) {
			for (int i = 0; i < 5; i++) {
				float z = 0.42F + i * 0.18F, x = s * 0.38F;
				float len = 0.4F + 0.1F * (float) Math.sin(i * 1.9F + 0.6F) * (float) Math.sin(i * 1.9F + 0.6F) + (i >= 2 ? 0.08F : 0);
				out.add(Prim.chain(new float[][] {upPt(a, x, -0.05F, z), upPt(a, x * 0.92F, -0.05F - len * 0.55F, z), upPt(a, x * 0.82F, -0.05F - len, z - 0.02F)},
						new float[] {0.1F, 0.05F, 0.022F}).over());
			}
		}
		for (int j = -2; j <= 2; j++) {
			float th = j * 0.55F, x = 0.36F * (float) Math.sin(th), z = 1.2F + 0.22F * (float) Math.cos(th);
			float len = 0.5F + 0.1F * (float) Math.cos(j * 2.1F) + (Math.abs(j) == 1 ? 0.08F : 0);
			out.add(Prim.chain(new float[][] {upPt(a, x, -0.04F, z), upPt(a, x * 0.9F, -0.04F - len * 0.55F, z - 0.04F), upPt(a, x * 0.8F, -0.04F - len, z - 0.09F)},
					new float[] {0.105F, 0.052F, 0.022F}).over());
		}
		// mâchoire du bas : bande large et fine en U sous la gueule ; elle tourne pour s'ouvrir grand ; creusée dessus
		for (int s = -1; s <= 1; s += 2) {
			out.add(Prim.chain(new float[][] {jawPt(a, s * 0.13F, -0.34F, 0.2F), jawPt(a, s * 0.15F, -0.38F, 0.8F), jawPt(a, s * 0.14F, -0.38F, 1.12F)}, new float[] {0.2F,
					0.16F, 0.15F}));
			out.add(Prim.chain(new float[][] {jawPt(a, s * 0.08F, -0.14F, 0.35F), jawPt(a, s * 0.09F, -0.16F, 0.9F), jawPt(a, s * 0.08F, -0.18F, 1.12F)}, new float[] {0.17F,
					0.17F, 0.14F}).w(-3));
		}
		out.add(Prim.chain(new float[][] {jawPt(a, -0.15F, -0.38F, 1.16F), jawPt(a, 0, -0.38F, 1.26F), jawPt(a, 0.15F, -0.38F, 1.16F)}, new float[] {0.15F, 0.16F,
				0.15F}));
		// crocs du bas : grands triangles qui remontent, sur les côtés et en arc sur l'avant
		for (int s = -1; s <= 1; s += 2) {
			for (int i = 0; i < 4; i++) {
				float z = 0.48F + i * 0.17F, x = s * 0.25F;
				float len = 0.36F + 0.08F * (float) Math.sin(i * 2.3F + 1.1F) * (float) Math.sin(i * 2.3F + 1.1F) + (i >= 2 ? 0.06F : 0);
				out.add(Prim.chain(new float[][] {jawPt(a, x, -0.26F, z), jawPt(a, x * 0.92F, -0.26F + len * 0.55F, z), jawPt(a, x * 0.82F, -0.26F + len, z - 0.02F)},
						new float[] {0.09F, 0.045F, 0.022F}).over());
			}
		}
		for (int j = -2; j <= 2; j++) {
			float th = j * 0.6F, x = 0.23F * (float) Math.sin(th), z = 1.02F + 0.18F * (float) Math.cos(th);
			float len = 0.42F + 0.08F * (float) Math.cos(j * 1.7F + 0.5F);
			out.add(Prim.chain(new float[][] {jawPt(a, x, -0.26F, z), jawPt(a, x * 0.9F, -0.26F + len * 0.55F, z - 0.04F), jawPt(a, x * 0.8F, -0.26F + len, z - 0.08F)},
					new float[] {0.09F, 0.045F, 0.022F}).over());
		}
		// crête de dragon sur l'arrière du crâne, entre les yeux : elle continue celle du cou (épines couchées vers l'arrière)
		float[] crz = {0.34F, 0.1F, -0.14F};
		float[] crh = {0.2F, 0.26F, 0.3F};
		for (int i = 0; i < crz.length; i++) {
			out.add(Prim.chain(new float[][] {upPt(a * 0.5F, 0, 0.4F, crz[i]), upPt(a * 0.5F, 0, 0.4F + crh[i] * 0.72F, crz[i] - crh[i] * 0.62F)}, new float[] {0.075F,
					0.03F}).tag(VenomBody.PAINT));
		}
		// coulures pourpres sous le menton
		for (int i = 0; i < 3; i++) {
			float x = -0.12F + i * 0.12F, z = 1.0F + 0.1F * (i % 2);
			float len = 0.22F + 0.1F * i;
			out.add(Prim.chain(new float[][] {jawPt(a, x, -0.55F, z), jawPt(a, x, -0.55F - len * 0.6F, z), jawPt(a, x, -0.55F - len, z)}, new float[] {0.06F, 0.042F, 0.06F})
					.paint(0.4F, 0.9F, 1));
		}
		int first = m.verts;
		g.add(out, m);
		for (int i = first; i < m.verts; i++) {
			m.mat[i] = VenomShape.M_FACE;
			// dessus en poison foncé (comme le dos du cou), bord ondulé : tout ce qui regarde vers le haut, au-dessus de la gueule
			float edge = m.ny[i] + 0.14F * (float) Math.sin(m.z[i] * 11.0F + m.x[i] * 6.0F);
			m.crim[i] = Math.max(m.crim[i], VenomBody.smooth(0.2F, 0.4F, edge) * VenomBody.smooth(0.12F, 0.28F, m.y[i]));
		}
		// yeux comme dans l'anime : amandes blanches qui luisent, inclinées (coin intérieur bas, vers le museau : regard
		// furieux), bordées de noir, bord plus épais au-dessus (sourcil froncé) ; posées sur la surface du poison (on la
		// cherche dans le champ, en venant du dehors)
		for (int s = -1; s <= 1; s += 2) {
			float[] in = upPt(a, s * 0.1F, 0.18F, 0.42F);
			float[] d = norm(sub(upPt(a, s * 0.8F, 0.58F, 0.8F), in));
			float t = 1.2F;
			while (t > 0 && g.sample(in[0] + d[0] * t, in[1] + d[1] * t, in[2] + d[2] * t) < VenomBody.T) {
				t -= 0.01F;
			}
			float[] c = {in[0] + d[0] * t, in[1] + d[1] * t, in[2] + d[2] * t};
			float[] l = sub(upPt(a, s * 0.32F, 0.46F, 0.26F), upPt(a, s * 0.22F, 0.32F, 0.6F));
			float ld = dot(l, d);
			l = norm(new float[] {l[0] - d[0] * ld, l[1] - d[1] * ld, l[2] - d[2] * ld});
			float[] up = cross(d, l);
			if (up[1] < 0) {
				up = new float[] {-up[0], -up[1], -up[2]};
			}
			VenomShape.ellipsoid(m, along(c, d, -0.012F, up, 0.024F), mul(l, 0.18F), mul(up, 0.095F), mul(d, 0.032F), VenomShape.M_CAVITY, 14, 7);
			VenomShape.ellipsoid(m, along(c, d, 0.0F, up, 0.0F), mul(l, 0.14F), mul(up, 0.055F), mul(d, 0.034F), VenomShape.M_GLOW, 14, 7);
		}
		// gorge sombre (on ne voit pas à travers la tête)
		float[] throat = jawPt(a * 0.5F, 0, -0.14F, 0.35F);
		VenomShape.ellipsoid(m, throat, p(0.34F, 0, 0), p(0, 0.14F + 0.3F * jaw, 0), p(0, 0, 0.32F), VenomShape.M_MAW, 10, 6);
	}

	/**
	 * Cou : tube de poison le long des points (relatifs à la caméra), rayons donnés. Le « dos » est transporté depuis la
	 * tête (endUp : le haut du crâne) le long du cou, sans torsion : il prolonge le dessus de la tête et ne saute jamais
	 * de côté. Dos pourpre, ventre clair ; crête de dragon sur le dos (épines aplaties, couchées vers l'arrière, en
	 * dégradé : petites près du joueur et de la tête, grandes au milieu, une grande une petite) ; coulures sous le cou.
	 */
	static void neck(Mesh m, float[][] pts, float[] rad, float time, int seed, float[] endUp) {
		int n = pts.length, sides = 12;
		int[][] id = new int[n][sides];
		float[][] tg = new float[n][], up = new float[n][];
		for (int i = 0; i < n; i++) {
			tg[i] = norm(sub(pts[Math.min(n - 1, i + 1)], pts[Math.max(0, i - 1)]));
		}
		for (int i = n - 1; i >= 0; i--) {
			float[] ref = i == n - 1 ? (endUp != null ? endUp : p(0, 1, 0)) : up[i + 1];
			float d = dot(ref, tg[i]);
			float[] u = {ref[0] - tg[i][0] * d, ref[1] - tg[i][1] * d, ref[2] - tg[i][2] * d};
			if (dot(u, u) < 1.0E-6F) {
				u = cross(tg[i], Math.abs(tg[i][0]) < 0.9F ? p(1, 0, 0) : p(0, 0, 1));
			}
			up[i] = norm(u);
		}
		for (int i = 0; i < n; i++) {
			float[] u = up[i], v = cross(tg[i], u);
			for (int s = 0; s < sides; s++) {
				double th = s * 2 * Math.PI / sides;
				float c = (float) Math.cos(th), sn = (float) Math.sin(th);
				float nx = u[0] * c + v[0] * sn, ny = u[1] * c + v[1] * sn, nz = u[2] * c + v[2] * sn;
				int vi = m.vertex(pts[i][0] + nx * rad[i], pts[i][1] + ny * rad[i], pts[i][2] + nz * rad[i], nx, ny, nz, VenomShape.M_BODY);
				// dos pourpre, ventre clair (bord ondulé le long du cou)
				m.crim[vi] = VenomBody.smooth(-0.15F, 0.1F, c + 0.18F * (float) Math.sin(i * 0.9F + seed));
				id[i][s] = vi;
			}
			float r = rad[i], t = i / (n - 1.0F);
			// crête : une épine tous les deux anneaux, sauf tout près du joueur et contre la tête (le crâne a la sienne)
			if (i >= n * 0.18F && i < n - 2 && i % 2 == 0) {
				float prof = (float) Math.sin(Math.PI * Math.max(0, Math.min(1, (t - 0.15F) / 0.85F)));
				float h = r * (0.42F + 0.5F * prof) * ((i / 2) % 2 == 0 ? 1.0F : 0.7F);
				spike(m, along(pts[i], u, r * 0.8F, tg[i], 0), u, mul(tg[i], -1), v, h, r * 0.24F);
			}
			// coulures sous le cou
			if (i > 2 && i < n - 2 && i % 6 == 3) {
				float len = r * (0.22F + 0.28F * (float) Math.abs(Math.sin(time * 0.07F + i + seed)));
				List<float[]> drip = new ArrayList<>();
				float[] b = along(pts[i], u, -r * 0.85F, tg[i], 0);
				for (int k = 0; k <= 3; k++) {
					drip.add(new float[] {b[0], b[1] - len * k / 3, b[2], 0});
				}
				VenomShape.dripTube(m, drip, 1, 0, r * 0.13F, VenomShape.M_DRIP);
			}
		}
		for (int i = 0; i < n - 1; i++) {
			for (int s = 0; s < sides; s++) {
				m.quad(id[i][s], id[i][(s + 1) % sides], id[i + 1][(s + 1) % sides], id[i + 1][s]);
			}
		}
	}

	/**
	 * Épine de dragon (poison pourpre, comme le dos) : aplatie (large dans le sens du cou, fine de côté), large à la base
	 * (enfoncée dans le cou), pointue, qui se couche vers l'arrière en montant.
	 */
	static void spike(Mesh m, float[] base, float[] up, float[] back, float[] side, float h, float rb) {
		int sides = 8, rings = 5;
		int[][] id = new int[rings][sides];
		for (int k = 0; k < rings; k++) {
			float u = -0.3F + 1.2F * k / rings;
			float[] c = along(base, up, h * u, back, h * 0.55F * u * Math.abs(u));
			float[] tp = norm(along(up, back, 1.1F * Math.abs(u), side, 0));
			float[] nrm = norm(cross(tp, side));
			if (dot(nrm, back) < 0) {
				nrm = mul(nrm, -1);
			}
			float rr = rb * (u < 0 ? 1.15F : 1.0F - 0.85F * u);
			for (int s = 0; s < sides; s++) {
				double th = s * 2 * Math.PI / sides;
				float cs = (float) Math.cos(th), sn = (float) Math.sin(th);
				float[] pv = along(c, nrm, rr * cs, side, rr * 0.5F * sn);
				float[] nv = norm(along(p(0, 0, 0), nrm, cs, side, sn / 0.5F));
				id[k][s] = m.vertex(pv[0], pv[1], pv[2], nv[0], nv[1], nv[2], VenomShape.M_DRIP);
			}
		}
		float[] tipP = along(base, up, h, back, h * 0.55F);
		float[] tipN = norm(along(up, back, 1.1F, side, 0));
		int tip = m.vertex(tipP[0], tipP[1], tipP[2], tipN[0], tipN[1], tipN[2], VenomShape.M_DRIP);
		for (int k = 0; k < rings - 1; k++) {
			for (int s = 0; s < sides; s++) {
				m.quad(id[k][s], id[k][(s + 1) % sides], id[k + 1][(s + 1) % sides], id[k + 1][s]);
			}
		}
		for (int s = 0; s < sides; s++) {
			m.quad(id[rings - 1][s], id[rings - 1][(s + 1) % sides], tip, tip);
		}
	}

	// ---------------------------------------------------------------- têtes gardées (une par ouverture de mâchoire)

	private static final AtomicReferenceArray<Mesh> HEADS = new AtomicReferenceArray<>(JAW_LEVELS);
	private static VenomBody grid;
	private static boolean queued;

	private static int level(float jaw) {
		return Math.round(Math.max(0, Math.min(1, jaw)) * (JAW_LEVELS - 1));
	}

	/** Tête pour cette ouverture de mâchoire (la plus proche des ouvertures gardées ; calculée la première fois). */
	static synchronized Mesh head(float jaw) {
		int level = level(jaw);
		Mesh h = HEADS.get(level);
		if (h == null) {
			if (grid == null) {
				grid = grid();
			}
			h = new Mesh();
			head(grid, level / (float) (JAW_LEVELS - 1), h);
			HEADS.set(level, h);
		}
		return h;
	}

	/**
	 * En jeu : la tête déjà calculée la plus proche de cette ouverture, sans jamais bloquer l'image (toutes les ouvertures
	 * se calculent une fois, à part, à la première demande) ; null tant qu'aucune n'est prête.
	 */
	static Mesh ready(float jaw) {
		if (!queued) {
			queued = true;
			Thread t = new Thread(() -> {
				for (int i = 0; i < JAW_LEVELS; i++) {
					head(i / (float) (JAW_LEVELS - 1));
				}
			}, "minepiece-hydra-heads");
			t.setDaemon(true);
			t.start();
		}
		int level = level(jaw);
		for (int d = 0; d < JAW_LEVELS; d++) {
			for (int l : new int[] {level - d, level + d}) {
				if (l >= 0 && l < JAW_LEVELS && HEADS.get(l) != null) {
					return HEADS.get(l);
				}
			}
		}
		return null;
	}
}
