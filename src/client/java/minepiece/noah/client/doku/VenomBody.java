package minepiece.noah.client.doku;

import java.util.Arrays;
import java.util.List;

/**
 * Corps de venin d'un seul bloc (Venom Demon) : surface implicite (metaballs) polygonisée par « surface nets ».
 * Chaque forme (ellipsoïde, ou chaîne de capsules à rayon variable) ajoute au champ une contribution douce ; là où les
 * formes se touchent, elles fusionnent en une seule surface continue, comme un liquide épais. Les formes de poids négatif
 * creusent la masse (orbites, nez, gueule). Coordonnées : repère local du démon, en blocs (avant l'échelle du rendu).
 * Java pur (sans Minecraft) : sert aussi à l'outil d'aperçu tools/doku/PreviewVenom.java.
 */
final class VenomBody {
	/** Seuil de la surface, portée d'une forme (en multiples de son rayon). */
	static final float T = 0.43F, RK = 1.7F;
	/** Grille : taille d'une cellule, coin, nombre de points (le corps entier par défaut, ou une grille fine pour le visage). */
	final float CELL, X0, Y0, Z0;
	final int NX, NY, NZ;
	/** Intérieur des creux : part creusée à partir de laquelle la surface devient noire (darkLo -> darkHi). */
	float darkLo = 0.7F, darkHi = 0.92F;

	/** Étiquettes : coulure (peinte en cramoisi), bras (pas de coulures peintes dessus). */
	static final int PAINT = 1, ARM = 2;

	/** Une forme : ellipsoïde (rx, ry, rz) ou chaîne de capsules (points, rayons) ; w > 0 ajoute, w < 0 creuse. */
	static final class Prim {
		float x, y, z, rx, ry, rz;
		float[] pts, rad;
		/** Peinture cramoisie par point de la chaîne (null : selon l'étiquette PAINT). */
		float[] pw;
		float w = 1;
		int tag;
		/** Par-dessus : la forme n'est pas creusée par les creux (dents de poison devant la fente de la gueule). */
		boolean over;

		static Prim ellipsoid(float x, float y, float z, float rx, float ry, float rz) {
			Prim p = new Prim();
			p.x = x;
			p.y = y;
			p.z = z;
			p.rx = rx;
			p.ry = ry;
			p.rz = rz;
			return p;
		}

		static Prim ellipsoid(float[] c, float rx, float ry, float rz) {
			return ellipsoid(c[0], c[1], c[2], rx, ry, rz);
		}

		static Prim chain(float[][] points, float[] radii) {
			Prim p = new Prim();
			p.pts = new float[points.length * 3];
			for (int i = 0; i < points.length; i++) {
				p.pts[i * 3] = points[i][0];
				p.pts[i * 3 + 1] = points[i][1];
				p.pts[i * 3 + 2] = points[i][2];
			}
			p.rad = radii.clone();
			return p;
		}

		static Prim capsule(float[] a, float[] b, float ra, float rb) {
			return chain(new float[][] {a, b}, new float[] {ra, rb});
		}

		Prim w(float w) {
			this.w = w;
			return this;
		}

		Prim over() {
			this.over = true;
			return this;
		}

		Prim tag(int tag) {
			this.tag |= tag;
			return this;
		}

		/** Coulure peinte en dégradé le long de la chaîne (0 : couleur du corps, 1 : cramoisi). */
		Prim paint(float... weights) {
			this.pw = weights.clone();
			return this;
		}
	}

	/** Maillage prêt à dessiner (local) : sommets, normales, attributs de couleur, quadrilatères. */
	static final class Mesh {
		float[] x = new float[8192], y = new float[8192], z = new float[8192], nx = new float[8192], ny = new float[8192], nz = new float[8192];
		/** Coulure cramoisie 0..1, intérieur noir 0..1, part de bras 0..1. */
		float[] crim = new float[8192], dark = new float[8192], arm = new float[8192];
		/** Coordonnées de texture (corps : projection autour du tronc). */
		float[] u = new float[8192], v = new float[8192];
		byte[] mat = new byte[8192];
		int verts;
		int[] quads = new int[32768];
		int quadCount;
		/** Durée du calcul (ms). */
		float buildMs;
		/** Bouts des coulures (x, y, z à la suite) : les gouttes s'en détachent et tombent (particules). */
		float[] tips = new float[384];
		int tipCount;

		void tip(float px, float py, float pz) {
			if (tipCount * 3 + 3 > tips.length) {
				tips = Arrays.copyOf(tips, tips.length * 2);
			}
			tips[tipCount * 3] = px;
			tips[tipCount * 3 + 1] = py;
			tips[tipCount * 3 + 2] = pz;
			tipCount++;
		}

		void ensure(int v, int q) {
			if (v >= x.length) {
				int n = Math.max(v + 1, x.length * 2);
				x = Arrays.copyOf(x, n);
				y = Arrays.copyOf(y, n);
				z = Arrays.copyOf(z, n);
				nx = Arrays.copyOf(nx, n);
				ny = Arrays.copyOf(ny, n);
				nz = Arrays.copyOf(nz, n);
				crim = Arrays.copyOf(crim, n);
				dark = Arrays.copyOf(dark, n);
				arm = Arrays.copyOf(arm, n);
				mat = Arrays.copyOf(mat, n);
				this.u = Arrays.copyOf(this.u, n);
				this.v = Arrays.copyOf(this.v, n);
			}
			if (q * 4 + 4 > quads.length) {
				quads = Arrays.copyOf(quads, Math.max(q * 4 + 4, quads.length * 2));
			}
		}

		int vertex(float px, float py, float pz, float qx, float qy, float qz, int material) {
			ensure(verts, quadCount);
			x[verts] = px;
			y[verts] = py;
			z[verts] = pz;
			nx[verts] = qx;
			ny[verts] = qy;
			nz[verts] = qz;
			crim[verts] = 0;
			dark[verts] = 0;
			arm[verts] = 0;
			mat[verts] = (byte) material;
			return verts++;
		}

		void quad(int a, int b, int c, int d) {
			if (a < 0 || b < 0 || c < 0 || d < 0) {
				return;
			}
			ensure(verts, quadCount);
			int o = quadCount * 4;
			quads[o] = a;
			quads[o + 1] = b;
			quads[o + 2] = c;
			quads[o + 3] = d;
			quadCount++;
		}
	}

	private final int N;
	final float[] field;
	final float[] paint;
	final float[] arm;
	final float[] carve;
	/** Contribution maximale de la chaîne en cours (une chaîne ne s'additionne pas à elle-même aux jointures). */
	private final float[] tmp;
	private final float[] tmpP;
	/** Champ des formes « par-dessus » (combiné au reste par maximum). */
	private final float[] over;
	private boolean hasOver;
	private int[] touched = new int[65536];
	private int touchedCount;
	private final int[] cellVert;

	VenomBody() {
		this(0.18F, -7.6F, -0.6F, -5.2F, 86, 77, 66);
	}

	VenomBody(float cell, float x0, float y0, float z0, int nx, int ny, int nz) {
		CELL = cell;
		X0 = x0;
		Y0 = y0;
		Z0 = z0;
		NX = nx;
		NY = ny;
		NZ = nz;
		N = nx * ny * nz;
		field = new float[N];
		paint = new float[N];
		arm = new float[N];
		carve = new float[N];
		tmp = new float[N];
		tmpP = new float[N];
		over = new float[N];
		cellVert = new int[(nx - 1) * (ny - 1) * (nz - 1)];
	}

	int idx(int i, int j, int k) {
		return (k * NY + j) * NX + i;
	}

	void build(List<Prim> prims, Mesh out) {
		long t0 = System.nanoTime();
		out.verts = 0;
		out.quadCount = 0;
		add(prims, out);
		out.buildMs = (System.nanoTime() - t0) / 1.0E6F;
	}

	/** Calcule la surface de ces formes et l'ajoute au maillage (sans effacer ce qu'il contient déjà). */
	void add(List<Prim> prims, Mesh out) {
		begin();
		splat(prims);
		end(out);
	}

	/** Champ vide (avant d'y verser des formes). */
	void begin() {
		Arrays.fill(field, 0);
		Arrays.fill(paint, 0);
		Arrays.fill(arm, 0);
		Arrays.fill(carve, 0);
		Arrays.fill(over, 0);
		hasOver = false;
	}

	/** Verse des formes dans le champ (on peut sonder le champ entre deux, avec sample). */
	void splat(List<Prim> prims) {
		for (Prim p : prims) {
			if (p.pts == null) {
				splatEllipsoid(p);
			} else {
				splatChain(p);
			}
		}
	}

	/** Termine le champ (formes par-dessus) et ajoute sa surface au maillage. */
	void end(Mesh out) {
		if (hasOver) {
			for (int i = 0; i < N; i++) {
				// (là où une forme par-dessus domine, ce n'est plus un creux : pas d'intérieur noir)
				if (over[i] > 0) {
					carve[i] *= Math.max(0, 1 - over[i] / (0.3F * T));
				}
				if (over[i] > field[i]) {
					field[i] = over[i];
				}
			}
		}
		polygonize(out);
	}

	private void add(Prim p, int at, float q, float pq) {
		if (p.over) {
			hasOver = true;
			over[at] = Math.max(over[at], over[at] + p.w * q);
			paint[at] += pq;
			return;
		}
		field[at] += p.w * q;
		paint[at] += pq;
		if ((p.tag & ARM) != 0) {
			arm[at] += q;
		}
		if (p.w < 0) {
			carve[at] -= p.w * q;
		}
	}

	private int lo(float v, float v0) {
		return (int) Math.floor((v - v0) / CELL);
	}

	private int hi(float v, float v0) {
		return (int) Math.ceil((v - v0) / CELL);
	}

	private void splatEllipsoid(Prim p) {
		float ex = p.rx * RK, ey = p.ry * RK, ez = p.rz * RK;
		int i0 = Math.max(0, lo(p.x - ex, X0)), i1 = Math.min(NX - 1, hi(p.x + ex, X0));
		int j0 = Math.max(0, lo(p.y - ey, Y0)), j1 = Math.min(NY - 1, hi(p.y + ey, Y0));
		int k0 = Math.max(0, lo(p.z - ez, Z0)), k1 = Math.min(NZ - 1, hi(p.z + ez, Z0));
		float irx = 1 / ex, iry = 1 / ey, irz = 1 / ez;
		for (int k = k0; k <= k1; k++) {
			float qz = (Z0 + k * CELL - p.z) * irz;
			for (int j = j0; j <= j1; j++) {
				float qy = (Y0 + j * CELL - p.y) * iry;
				float dyz = qy * qy + qz * qz;
				if (dyz >= 1) {
					continue;
				}
				int base = (k * NY + j) * NX;
				for (int i = i0; i <= i1; i++) {
					float qx = (X0 + i * CELL - p.x) * irx;
					float d2 = qx * qx + dyz;
					if (d2 < 1) {
						float q = 1 - d2;
						add(p, base + i, q * q, (p.tag & PAINT) != 0 ? q * q : 0);
					}
				}
			}
		}
	}

	private void splatChain(Prim p) {
		int n = p.rad.length;
		touchedCount = 0;
		for (int s = 0; s < Math.max(1, n - 1); s++) {
			int a = s, b = Math.min(n - 1, s + 1);
			float ax = p.pts[a * 3], ay = p.pts[a * 3 + 1], az = p.pts[a * 3 + 2];
			float bx = p.pts[b * 3], by = p.pts[b * 3 + 1], bz = p.pts[b * 3 + 2];
			float ra = p.rad[a], rb = p.rad[b];
			float pa = p.pw != null ? p.pw[a] : (p.tag & PAINT) != 0 ? 1 : 0, pb = p.pw != null ? p.pw[b] : pa;
			float e = Math.max(ra, rb) * RK;
			int i0 = Math.max(0, lo(Math.min(ax, bx) - e, X0)), i1 = Math.min(NX - 1, hi(Math.max(ax, bx) + e, X0));
			int j0 = Math.max(0, lo(Math.min(ay, by) - e, Y0)), j1 = Math.min(NY - 1, hi(Math.max(ay, by) + e, Y0));
			int k0 = Math.max(0, lo(Math.min(az, bz) - e, Z0)), k1 = Math.min(NZ - 1, hi(Math.max(az, bz) + e, Z0));
			float dx = bx - ax, dy = by - ay, dz = bz - az;
			float len2 = dx * dx + dy * dy + dz * dz;
			float inv = len2 > 1.0E-8F ? 1 / len2 : 0;
			for (int k = k0; k <= k1; k++) {
				float z = Z0 + k * CELL;
				for (int j = j0; j <= j1; j++) {
					float y = Y0 + j * CELL;
					int base = (k * NY + j) * NX;
					for (int i = i0; i <= i1; i++) {
						float x = X0 + i * CELL;
						float qx = x - ax, qy = y - ay, qz = z - az;
						float t = (qx * dx + qy * dy + qz * dz) * inv;
						t = t < 0 ? 0 : t > 1 ? 1 : t;
						qx -= dx * t;
						qy -= dy * t;
						qz -= dz * t;
						float R = (ra + (rb - ra) * t) * RK;
						float d2 = (qx * qx + qy * qy + qz * qz) / (R * R);
						if (d2 < 1) {
							float q = 1 - d2;
							q *= q;
							int at = base + i;
							if (q > tmp[at]) {
								if (tmp[at] == 0) {
									if (touchedCount == touched.length) {
										touched = Arrays.copyOf(touched, touched.length * 2);
									}
									touched[touchedCount++] = at;
								}
								tmp[at] = q;
								tmpP[at] = q * (pa + (pb - pa) * t);
							}
						}
					}
				}
			}
		}
		for (int t = 0; t < touchedCount; t++) {
			int at = touched[t];
			add(p, at, tmp[at], tmpP[at]);
			tmp[at] = 0;
			tmpP[at] = 0;
		}
	}

	private static final int[][] CORNER = {{0, 0, 0}, {1, 0, 0}, {0, 1, 0}, {1, 1, 0}, {0, 0, 1}, {1, 0, 1}, {0, 1, 1}, {1, 1, 1}};
	private static final int[][] EDGE = {{0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3}, {4, 6}, {5, 7}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};

	private float at(int i, int j, int k) {
		i = i < 0 ? 0 : i >= NX ? NX - 1 : i;
		j = j < 0 ? 0 : j >= NY ? NY - 1 : j;
		k = k < 0 ? 0 : k >= NZ ? NZ - 1 : k;
		return field[idx(i, j, k)];
	}

	/** Valeur interpolée (trilinéaire) d'un tableau dans la cellule (i, j, k) au point (u, v, w) de 0 à 1. */
	private float tri(float[] a, int i, int j, int k, float u, float v, float w) {
		float c000 = a[idx(i, j, k)], c100 = a[idx(i + 1, j, k)], c010 = a[idx(i, j + 1, k)], c110 = a[idx(i + 1, j + 1, k)];
		float c001 = a[idx(i, j, k + 1)], c101 = a[idx(i + 1, j, k + 1)], c011 = a[idx(i, j + 1, k + 1)], c111 = a[idx(i + 1, j + 1, k + 1)];
		float x00 = c000 + (c100 - c000) * u, x10 = c010 + (c110 - c010) * u, x01 = c001 + (c101 - c001) * u, x11 = c011 + (c111 - c011) * u;
		float y0 = x00 + (x10 - x00) * v, y1 = x01 + (x11 - x01) * v;
		return y0 + (y1 - y0) * w;
	}

	/** Valeur du champ au point (x, y, z) (interpolée), 0 hors de la grille. */
	float sample(float x, float y, float z) {
		float fx = (x - X0) / CELL, fy = (y - Y0) / CELL, fz = (z - Z0) / CELL;
		int i = (int) Math.floor(fx), j = (int) Math.floor(fy), k = (int) Math.floor(fz);
		if (i < 0 || j < 0 || k < 0 || i >= NX - 1 || j >= NY - 1 || k >= NZ - 1) {
			return 0;
		}
		return tri(field, i, j, k, fx - i, fy - j, fz - k);
	}

	static float smooth(float e0, float e1, float x) {
		float t = (x - e0) / (e1 - e0);
		t = t < 0 ? 0 : t > 1 ? 1 : t;
		return t * t * (3 - 2 * t);
	}

	private void polygonize(Mesh out) {
		Arrays.fill(cellVert, -1);
		float[] c = new float[8];
		float[] g = new float[3];
		final int sj = NX, sk = NX * NY;
		for (int k = 0; k < NZ - 1; k++) {
			for (int j = 0; j < NY - 1; j++) {
				for (int i = 0; i < NX - 1; i++) {
					int b0 = idx(i, j, k);
					// test rapide : la plupart des cellules sont entièrement dehors
					if (field[b0] <= T && field[b0 + 1] <= T && field[b0 + sj] <= T && field[b0 + sj + 1] <= T && field[b0 + sk] <= T
							&& field[b0 + sk + 1] <= T && field[b0 + sk + sj] <= T && field[b0 + sk + sj + 1] <= T) {
						continue;
					}
					int mask = 0;
					for (int n = 0; n < 8; n++) {
						c[n] = field[b0 + CORNER[n][0] + CORNER[n][1] * sj + CORNER[n][2] * sk];
						if (c[n] > T) {
							mask |= 1 << n;
						}
					}
					if (mask == 255) {
						continue;
					}
					// sommet : moyenne des points où la surface coupe les arêtes de la cellule
					float sx = 0, sy = 0, sz = 0;
					int cnt = 0;
					for (int[] e : EDGE) {
						float a = c[e[0]], b = c[e[1]];
						if ((a > T) == (b > T)) {
							continue;
						}
						float t = (T - a) / (b - a);
						int[] ca = CORNER[e[0]], cb = CORNER[e[1]];
						sx += ca[0] + (cb[0] - ca[0]) * t;
						sy += ca[1] + (cb[1] - ca[1]) * t;
						sz += ca[2] + (cb[2] - ca[2]) * t;
						cnt++;
					}
					float u = sx / cnt, v = sy / cnt, w = sz / cnt;
					gradient(i, j, k, u, v, w, g);
					float l = (float) Math.sqrt(g[0] * g[0] + g[1] * g[1] + g[2] * g[2]);
					if (l < 1.0E-6F) {
						g[0] = 0;
						g[1] = -1;
						g[2] = 0;
						l = 1;
					}
					// normale : à l'opposé du gradient (le champ croît vers l'intérieur)
					int vi = out.vertex(X0 + (i + u) * CELL, Y0 + (j + v) * CELL, Z0 + (k + w) * CELL, -g[0] / l, -g[1] / l, -g[2] / l, 0);
					out.crim[vi] = smooth(0.1F, 0.3F, tri(paint, i, j, k, u, v, w));
					// creux : seulement là où la surface est vraiment au fond (part creusée de la masse), pas autour
					float cv = tri(carve, i, j, k, u, v, w);
					out.dark[vi] = smooth(darkLo, darkHi, cv / (T + cv));
					out.arm[vi] = smooth(0.08F, 0.3F, tri(arm, i, j, k, u, v, w));
					cellVert[(k * (NY - 1) + j) * (NX - 1) + i] = vi;
				}
			}
		}
		// faces : pour chaque arête de la grille traversée par la surface, un quadrilatère entre les 4 cellules voisines
		for (int k = 1; k < NZ - 1; k++) {
			for (int j = 1; j < NY - 1; j++) {
				for (int i = 1; i < NX - 1; i++) {
					int b0 = idx(i, j, k);
					boolean in = field[b0] > T;
					if (in != field[b0 + 1] > T) {
						out.quad(cell(i, j - 1, k - 1), cell(i, j, k - 1), cell(i, j, k), cell(i, j - 1, k));
					}
					if (in != field[b0 + sj] > T) {
						out.quad(cell(i - 1, j, k - 1), cell(i, j, k - 1), cell(i, j, k), cell(i - 1, j, k));
					}
					if (in != field[b0 + sk] > T) {
						out.quad(cell(i - 1, j - 1, k), cell(i, j - 1, k), cell(i, j, k), cell(i - 1, j, k));
					}
				}
			}
		}
	}

	/** Gradient du champ au point (u, v, w) de la cellule (i, j, k) : différences centrées aux coins, interpolées. */
	private void gradient(int i, int j, int k, float u, float v, float w, float[] g) {
		g[0] = g[1] = g[2] = 0;
		for (int n = 0; n < 8; n++) {
			int ci = i + CORNER[n][0], cj = j + CORNER[n][1], ck = k + CORNER[n][2];
			float wt = (CORNER[n][0] == 1 ? u : 1 - u) * (CORNER[n][1] == 1 ? v : 1 - v) * (CORNER[n][2] == 1 ? w : 1 - w);
			g[0] += wt * (at(ci + 1, cj, ck) - at(ci - 1, cj, ck));
			g[1] += wt * (at(ci, cj + 1, ck) - at(ci, cj - 1, ck));
			g[2] += wt * (at(ci, cj, ck + 1) - at(ci, cj, ck - 1));
		}
	}

	private int cell(int i, int j, int k) {
		return cellVert[(k * (NY - 1) + j) * (NX - 1) + i];
	}
}
