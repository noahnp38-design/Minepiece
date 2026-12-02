package minepiece.noah.client.doku;

import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Vector3f;

/**
 * Doku Doku no Mi : formes 3D en poison (gouttes, têtes d'hydre, démon) et petites particules. Les surfaces sont des
 * maillages calculés à chaque image, éclairés par le mod lui-même (ombre douce, reflet brillant, liseré lumineux vert ou
 * orange sur les bords) : un poison épais, luisant, qui coule. Positions relatives à la caméra.
 */
public final class DokuMesh {
	public static final Identifier WHITE = tex("white");
	public static final Identifier GLOW = tex("glow");
	public static final Identifier SMOKE = tex("smoke");
	public static final Identifier DROP = tex("drop");
	public static final Identifier BUBBLE = tex("bubble");
	public static final int FULL_BRIGHT = 0xF000F0;
	/** Lumière principale (vers le haut, un peu de côté), en axes du monde. */
	static final Vector3f LIGHT = new Vector3f(0.35F, 0.86F, 0.37F).normalize();

	private DokuMesh() {}

	private static Identifier tex(String name) {
		return MinePiece.id("textures/fx/doku/" + name + ".png");
	}

	/** Surfaces de poison : translucide (fondus), sans éclairage de Minecraft (le mod éclaire lui-même). */
	static RenderType goo() {
		return RenderTypes.entityTranslucentEmissive(WHITE);
	}

	/** Particules, lueurs, fumée : translucide, sans écriture de profondeur. */
	static RenderType soft(Identifier tex) {
		return RenderTypes.eyes(tex);
	}

	/** Couleurs du poison : ombre, corps, reflet, liseré, lueur, fumées, yeux, intérieur de la gueule. */
	record Pal(int dark, int mid, int light, int rim, int glow, int smokeA, int smokeB, int eye, int maw) {}

	/** Poison violet (normal) : violet profond, liseré vert acide. */
	static final Pal VIOLET = new Pal(0x1E0634, 0x6C1FAE, 0xF4E2FF, 0x7DFF3C, 0xA8FF5A, 0x5B2490, 0x3F7A2E, 0xD6FF3A, 0x0A0212);
	/** Venom Demon : rouge sang, liseré orange. */
	static final Pal RED = new Pal(0x2C0206, 0xA80E1E, 0xFFE2D8, 0xFF8A2E, 0xFF5A36, 0xA8182C, 0x5A0A16, 0xFFE24A, 0x120002);
	/** Corps du démon : rouge sang sombre aux ombres violettes. */
	static final Pal DEMON = new Pal(0x16020E, 0x7C0B24, 0xFFD8D0, 0xFF5A2A, 0xFF4A30, 0xB02038, 0x6A1030, 0xFFE84A, 0x0E0004);

	static Pal pal(boolean demon) {
		return demon ? RED : VIOLET;
	}

	/** Hydres (d'après les images de l'utilisateur) : violet franc, ombres indigo, reflets lilas, yeux blancs luisants. */
	static final Pal HYDRA = new Pal(0x16063C, 0x3C1A8E, 0x7048C8, 0xCDB0FF, 0xC9B0FF, 0x6A3AA8, 0x48306E, 0xFFFFFF, 0x0C0220);
	/** Hydres pendant le Venom Demon : rouge sang sombre, contours roses. */
	static final Pal HYDRA_RED = new Pal(0x34040E, 0x8A1024, 0xD24A5A, 0xFFB8B4, 0xFF8E84, 0xA8182C, 0x5A0A16, 0xFFF6E0, 0x140104);

	static Pal hydra(boolean demon) {
		return demon ? HYDRA_RED : HYDRA;
	}

	/** Rendu des surfaces : 0 = poison liquide brillant, 1 = dessin animé (aplats, contour sombre), pour les hydres. */
	static int style;
	/** Coulures cramoisies peintes sur les ellipsoïdes (dessin animé, Venom Demon) : 0 = aucune, 1 = pleines. */
	static float dripStreaks;
	static final int OUTLINE = 0x0E0420;

	static float step(float e0, float e1, float x) {
		float t = Mth.clamp((x - e0) / (e1 - e0), 0, 1);
		return t * t * (3 - 2 * t);
	}

	/**
	 * Dessin animé (comme les hydres de l'anime) : corps indigo sombre en aplats (ombre, corps, lumière), fin trait sombre
	 * puis liseré lilas lumineux tout au bord de la silhouette, reflet net.
	 */
	static int toon(Pal pal, Vector3f p, Vector3f n, float lightK, float tone) {
		Vector3f v = new Vector3f(p).negate();
		if (v.lengthSquared() < 1.0E-6F) {
			v.set(0, 0, 1);
		}
		v.normalize();
		float nl = n.dot(LIGHT) + (tone - 0.9F) * 0.25F;
		int c = mix(pal.dark(), pal.mid(), step(-0.3F, -0.15F, nl));
		c = mix(c, pal.light(), step(0.62F, 0.74F, nl) * 0.45F);
		c = scale(c, 0.6F + 0.4F * lightK);
		float nv = Math.max(0, n.dot(v));
		Vector3f h = new Vector3f(LIGHT).add(v).normalize();
		float spec = step(0.95F, 0.975F, n.dot(h));
		c = mix(c, 0xFFFFFF, spec * 0.7F);
		// stries d'encre (tone très bas : traits sombres en dents de scie sur les cous des hydres)
		c = mix(c, scale(pal.dark(), 0.45F), step(0.55F, 0.4F, tone) * 0.85F);
		// coulures claires (tone très haut : poison cramoisi qui dégouline sur le corps du démon)
		c = mix(c, mix(pal.light(), pal.rim(), 0.35F + 0.3F * step(0.2F, 0.9F, nl)), step(1.25F, 1.35F, tone) * 0.9F);
		// fin trait d'encre puis liseré lumineux tout au bord
		c = mix(c, OUTLINE, step(0.3F, 0.2F, nv) * 0.45F);
		return mix(c, pal.rim(), step(0.14F, 0.06F, nv));
	}

	/** Nappe au sol : plus sombre et profonde que le poison en l'air, les reflets font le reste. */
	static Pal pool(Pal p) {
		return new Pal(scale(p.dark(), 0.8F), mix(p.dark(), p.mid(), 0.5F), p.light(), p.rim(), p.glow(), p.smokeA(), p.smokeB(), p.eye(), p.maw());
	}

	public static int argb(float a, int rgb) {
		return Mth.clamp((int) (a * 255.0F), 0, 255) << 24 | (rgb & 0xFFFFFF);
	}

	public static int mix(int a, int b, float t) {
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

	static int add(int a, int b, float k) {
		int r = Math.min(255, (a >> 16 & 255) + (int) ((b >> 16 & 255) * k));
		int g = Math.min(255, (a >> 8 & 255) + (int) ((b >> 8 & 255) * k));
		int bl = Math.min(255, (a & 255) + (int) ((b & 255) * k));
		return r << 16 | g << 8 | bl;
	}

	/** Lumière du monde au point at (0,35 dans le noir, 1 en plein jour) : le poison ne brille pas comme une lampe. */
	static float light(ClientLevel level, Vec3 at) {
		int b = level.getMaxLocalRawBrightness(BlockPos.containing(at));
		return 0.35F + 0.65F * b / 15.0F;
	}

	/**
	 * Couleur d'un point de la surface (p relatif à la caméra, n normale unitaire) : ombre douce, reflet brillant (liquide
	 * épais), liseré lumineux sur les bords (le poison luit).
	 */
	static int shade(Pal pal, Vector3f p, Vector3f n, float lightK, float rimK) {
		return shade(pal, p, n, lightK, rimK, 1.0F);
	}

	/** Idem, tone : marbrure (assombrit le corps du poison dans les creux des vaguelettes). */
	static int shade(Pal pal, Vector3f p, Vector3f n, float lightK, float rimK, float tone) {
		if (style == 1) {
			return toon(pal, p, n, lightK, tone);
		}
		Vector3f v = new Vector3f(p).negate();
		if (v.lengthSquared() < 1.0E-6F) {
			v.set(0, 0, 1);
		}
		v.normalize();
		float nl = n.dot(LIGHT);
		float wrap = Mth.clamp(nl * 0.5F + 0.5F, 0, 1);
		int base = mix(pal.dark(), pal.mid(), (float) Math.pow(wrap, 1.6) * tone);
		base = scale(base, lightK);
		Vector3f h = new Vector3f(LIGHT).add(v).normalize();
		float spec = (float) Math.pow(Math.max(0, n.dot(h)), 38) * (0.55F + 0.45F * lightK);
		float fres = (float) Math.pow(1.0F - Math.max(0, n.dot(v)), 2.6) * rimK;
		int c = add(base, pal.light(), spec * 0.95F);
		return add(c, pal.rim(), fres * 0.7F);
	}

	static void v(VertexConsumer vc, PoseStack.Pose pose, Vector3f p, int color, float u, float w) {
		vc.addVertex(pose, p.x, p.y, p.z).setColor(color).setUv(u, w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT)
				.setNormal(pose, 0, 1, 0);
	}

	/** Quadrilatère tourné vers la caméra (l'éclairage par face de Minecraft ne l'assombrit jamais). */
	static void quad(VertexConsumer vc, PoseStack.Pose pose, Vector3f a, Vector3f b, Vector3f c, Vector3f d, int ca, int cb, int cc, int cd) {
		float ex = b.x - a.x, ey = b.y - a.y, ez = b.z - a.z, fx = c.x - a.x, fy = c.y - a.y, fz = c.z - a.z;
		float gx = ey * fz - ez * fy, gy = ez * fx - ex * fz, gz = ex * fy - ey * fx;
		if (gx * -a.x + gy * -a.y + gz * -a.z >= 0) {
			v(vc, pose, a, ca, 0.5F, 0.5F);
			v(vc, pose, b, cb, 0.5F, 0.5F);
			v(vc, pose, c, cc, 0.5F, 0.5F);
			v(vc, pose, d, cd, 0.5F, 0.5F);
		} else {
			v(vc, pose, d, cd, 0.5F, 0.5F);
			v(vc, pose, c, cc, 0.5F, 0.5F);
			v(vc, pose, b, cb, 0.5F, 0.5F);
			v(vc, pose, a, ca, 0.5F, 0.5F);
		}
	}

	/**
	 * Grille de surface P[ligne][colonne] (relative à la caméra) : normales calculées sur la grille (orientées vers
	 * l'extérieur, à l'opposé de centers[ligne]), couleur shade, alpha par ligne (fade, peut être null). wrap : les
	 * colonnes se referment (anneau).
	 */
	static void grid(VertexConsumer vc, PoseStack.Pose pose, Vector3f[][] P, Vector3f[] centers, Pal pal, float lightK, float alpha,
			float[] fade, boolean wrap, float rimK) {
		grid(vc, pose, P, centers, pal, lightK, alpha, fade, wrap, rimK, null);
	}

	static void grid(VertexConsumer vc, PoseStack.Pose pose, Vector3f[][] P, Vector3f[] centers, Pal pal, float lightK, float alpha,
			float[] fade, boolean wrap, float rimK, float[][] tone) {
		int rows = P.length, cols = P[0].length;
		int[][] col = new int[rows][cols];
		Vector3f n = new Vector3f(), du = new Vector3f(), dv = new Vector3f(), out = new Vector3f();
		for (int i = 0; i < rows; i++) {
			float a = alpha * (fade == null ? 1.0F : fade[i]);
			for (int j = 0; j < cols; j++) {
				int jp = wrap ? (j + 1) % cols : Math.min(cols - 1, j + 1), jm = wrap ? (j - 1 + cols) % cols : Math.max(0, j - 1);
				int ip = Math.min(rows - 1, i + 1), im = Math.max(0, i - 1);
				du.set(P[i][jp]).sub(P[i][jm]);
				dv.set(P[ip][j]).sub(P[im][j]);
				du.cross(dv, n);
				out.set(P[i][j]).sub(centers[i]);
				if (n.lengthSquared() < 1.0E-12F) {
					n.set(out);
				}
				if (n.dot(out) < 0) {
					n.negate();
				}
				if (n.lengthSquared() < 1.0E-12F) {
					n.set(0, 1, 0);
				}
				n.normalize();
				col[i][j] = argb(a, shade(pal, P[i][j], n, lightK, rimK, tone == null ? 1.0F : tone[i][j]));
			}
		}
		int jEnd = wrap ? cols : cols - 1;
		for (int i = 0; i + 1 < rows; i++) {
			if (fade != null && fade[i] <= 0.004F && fade[i + 1] <= 0.004F) {
				continue;
			}
			for (int j = 0; j < jEnd; j++) {
				int j2 = (j + 1) % cols;
				quad(vc, pose, P[i][j], P[i][j2], P[i + 1][j2], P[i + 1][j], col[i][j], col[i][j2], col[i + 1][j2], col[i + 1][j]);
			}
		}
	}

	/** Repère local (origine relative à la caméra, axes droite / haut / avant unitaires). */
	static final class Frame {
		final Vector3f o, x, y, z;
		final float s;

		Frame(Vector3f o, Vector3f fwd, Vector3f upHint, float s) {
			this.o = o;
			this.s = s;
			z = new Vector3f(fwd).normalize();
			Vector3f up = new Vector3f(upHint);
			x = up.cross(z, new Vector3f());
			if (x.lengthSquared() < 1.0E-6F) {
				x.set(1, 0, 0);
			}
			x.normalize();
			y = z.cross(x, new Vector3f()).normalize();
			x.negate();   // repère direct : x à droite quand on regarde vers z
		}

		/** Point local (déjà multiplié par l'échelle s) -> relatif à la caméra. */
		Vector3f at(Vector3f l) {
			return new Vector3f(o).add(x.x * l.x * s + y.x * l.y * s + z.x * l.z * s, x.y * l.x * s + y.y * l.y * s + z.y * l.z * s,
					x.z * l.x * s + y.z * l.y * s + z.z * l.z * s);
		}

		Vector3f at(float lx, float ly, float lz) {
			return at(new Vector3f(lx, ly, lz));
		}
	}

	/** Vaguelettes du poison (surface qui ondule et coule). */
	static float ripple(float th, float ph, float time, float seed) {
		return 0.5F * Mth.sin(3 * ph + 2 * th + time * 0.13F + seed) + 0.35F * Mth.sin(5 * th - 2 * ph - time * 0.21F + seed * 1.7F)
				+ 0.22F * Mth.sin(7 * ph + th + time * 0.31F + seed * 2.3F);
	}

	/**
	 * Ellipsoïde de poison dans le repère f : centre c, rayons (rx, ry, rz), vaguelettes wob ; rot / pivot (peuvent être
	 * null) : rotation locale autour du pivot (mâchoire). sag : le bas s'alourdit (goutte qui pend).
	 */
	static void blob(VertexConsumer vc, PoseStack.Pose pose, Frame f, Vector3f c, float rx, float ry, float rz, float wob, float time,
			float seed, Matrix3f rot, Vector3f pivot, Pal pal, float lightK, float alpha, int nu, int nv, float sag) {
		Vector3f[][] P = new Vector3f[nv + 1][nu];
		float[][] tone = new float[nv + 1][nu];
		Vector3f[] centers = new Vector3f[nv + 1];
		Vector3f cc = local(c, rot, pivot);
		Vector3f cw = f.at(cc);
		for (int i = 0; i <= nv; i++) {
			float th = (float) Math.PI * i / nv;
			float st = Mth.sin(th), ct = Mth.cos(th);
			for (int j = 0; j < nu; j++) {
				float ph = (float) (Math.PI * 2) * j / nu;
				float rp = ripple(th, ph, time, seed);
				// marbrure : veines plus sombres qui glissent lentement sur la surface
				tone[i][j] = 0.8F + 0.12F * rp + 0.08F * Mth.sin(ph * 4 + th * 6 - time * 0.05F + seed);
				if (dripStreaks > 0) {
					// coulures : colonnes qui descendent du haut, de longueur variable, bout arrondi
					float col = Mth.sin(ph * 9 + seed * 3) + 0.35F * Mth.sin(ph * 23 + seed);
					float len = (float) Math.PI * (0.3F + 0.38F * (0.5F + 0.5F * Mth.sin(ph * 5 + seed * 1.7F)));
					if (col > 0.4F && th < len * dripStreaks) {
						tone[i][j] = 1.4F;
					}
				}
				float k = 1.0F + wob * rp * st;
				float y = ry * ct * k;
				if (sag != 0 && ct < 0) {
					y *= 1.0F + sag * ct * ct;
				}
				Vector3f l = new Vector3f(c.x + rx * st * Mth.cos(ph) * k, c.y + y, c.z + rz * st * Mth.sin(ph) * k);
				P[i][j] = f.at(local(l, rot, pivot));
			}
			centers[i] = cw;
		}
		grid(vc, pose, P, centers, pal, lightK, alpha, null, true, 1.0F, tone);
	}

	/**
	 * Nappe de poison au sol centrée en c (relatif à la caméra) : bords irréguliers, léger dôme, vaguelettes concentriques
	 * qui accrochent les reflets, marbrures sombres.
	 */
	static void puddle(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float rr, float y0, float dome, float time, float seed, Pal pal,
			float lightK, float alpha) {
		int rings = 6, seg = 32;
		Vector3f[][] P = new Vector3f[rings + 1][seg];
		float[][] tone = new float[rings + 1][seg];
		Vector3f[] centers = new Vector3f[rings + 1];
		for (int i = 0; i <= rings; i++) {
			float q = i / (float) rings;
			centers[i] = new Vector3f(c).add(0, -1.0F, 0);
			for (int j = 0; j < seg; j++) {
				float ph = (float) (Math.PI * 2) * j / seg;
				float edge = 1 + 0.16F * Mth.sin(3 * ph + seed) + 0.09F * Mth.sin(7 * ph + seed * 2.1F) + 0.05F * Mth.sin(11 * ph + time * 0.05F);
				float d = rr * q * edge;
				float y = y0 + dome * rr * (1 - q * q) + 0.03F * Mth.sin(d * 5.5F - time * 0.3F + seed) * (1 - q * 0.7F)
						+ 0.015F * Mth.sin(ph * 5 + d * 3 + time * 0.2F);
				P[i][j] = new Vector3f(c).add(Mth.cos(ph) * d, y, Mth.sin(ph) * d);
				tone[i][j] = 0.75F + 0.25F * (0.5F + 0.5F * Mth.sin(ph * 3 + d * 2.3F + seed)) * (0.6F + 0.4F * q);
			}
		}
		grid(vc, pose, P, centers, pal, lightK, alpha, null, true, 0.8F, tone);
	}

	static Vector3f local(Vector3f l, Matrix3f rot, Vector3f pivot) {
		if (rot == null) {
			return l;
		}
		Vector3f d = new Vector3f(l).sub(pivot);
		rot.transform(d);
		return d.add(pivot);
	}

	/** Lueur sans éclairage (yeux, cœur) : ellipsoïde d'une seule couleur, plus clair au centre de la vue. */
	static void glowBlob(VertexConsumer vc, PoseStack.Pose pose, Frame f, Vector3f c, float rx, float ry, float rz, int color, float alpha,
			Matrix3f rot, Vector3f pivot) {
		int nu = 10, nv = 6;
		Vector3f[][] P = new Vector3f[nv + 1][nu];
		for (int i = 0; i <= nv; i++) {
			float th = (float) Math.PI * i / nv;
			for (int j = 0; j < nu; j++) {
				float ph = (float) (Math.PI * 2) * j / nu;
				Vector3f l = new Vector3f(c.x + rx * Mth.sin(th) * Mth.cos(ph), c.y + ry * Mth.cos(th), c.z + rz * Mth.sin(th) * Mth.sin(ph));
				P[i][j] = f.at(local(l, rot, pivot));
			}
		}
		int col = argb(alpha, color);
		for (int i = 0; i < nv; i++) {
			for (int j = 0; j < nu; j++) {
				int j2 = (j + 1) % nu;
				quad(vc, pose, P[i][j], P[i][j2], P[i + 1][j2], P[i + 1][j], col, col, col, col);
			}
		}
	}

	/**
	 * Tube de poison le long de pts (relatifs à la caméra), rayon radii[i] ; vaguelettes qui coulent le long du tube ; fade
	 * (peut être null) : opacité par point.
	 */
	static void tube(VertexConsumer vc, PoseStack.Pose pose, List<Vector3f> pts, float[] radii, int ring, Pal pal, float lightK, float alpha,
			float[] fade, float time, float wob, float seed) {
		tube(vc, pose, pts, radii, ring, pal, lightK, alpha, fade, time, wob, seed, null);
	}

	/** Idem, tone[point][anneau] (peut être null) : marbrures et stries. */
	static void tube(VertexConsumer vc, PoseStack.Pose pose, List<Vector3f> pts, float[] radii, int ring, Pal pal, float lightK, float alpha,
			float[] fade, float time, float wob, float seed, float[][] tone) {
		int n = pts.size();
		if (n < 2) {
			return;
		}
		Vector3f[][] P = new Vector3f[n][ring];
		Vector3f[] centers = new Vector3f[n];
		Vector3f prevN = null;
		for (int i = 0; i < n; i++) {
			Vector3f t = new Vector3f(pts.get(Math.min(n - 1, i + 1))).sub(pts.get(Math.max(0, i - 1)));
			if (t.lengthSquared() < 1.0E-10F) {
				t.set(0, 1, 0);
			}
			t.normalize();
			Vector3f nn;
			if (prevN == null) {
				nn = Math.abs(t.y) < 0.9F ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
			} else {
				nn = new Vector3f(prevN);
			}
			// transport parallèle : la normale reste perpendiculaire à la tangente sans tourner
			nn.sub(new Vector3f(t).mul(nn.dot(t)));
			if (nn.lengthSquared() < 1.0E-8F) {
				nn = Math.abs(t.y) < 0.9F ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
				nn.sub(new Vector3f(t).mul(nn.dot(t)));
			}
			nn.normalize();
			prevN = nn;
			Vector3f b = t.cross(nn, new Vector3f()).normalize();
			Vector3f p = pts.get(i);
			centers[i] = p;
			for (int j = 0; j < ring; j++) {
				float a = (float) (Math.PI * 2) * j / ring;
				float r = radii[i] * (1.0F + wob * Mth.sin(a * 3 + i * 0.9F - time * 0.35F + seed) * 0.6F
						+ wob * Mth.sin(a * 5 - i * 0.5F + time * 0.22F + seed * 1.3F) * 0.4F);
				P[i][j] = new Vector3f(p).add(new Vector3f(nn).mul(Mth.cos(a) * r)).add(new Vector3f(b).mul(Mth.sin(a) * r));
			}
		}
		grid(vc, pose, P, centers, pal, lightK, alpha, fade, true, 1.0F, tone);
	}

	/** Cône (dent, griffe, corne courte) de la base b (rayon r) à la pointe tip, couleur unie éclairée. */
	static void cone(VertexConsumer vc, PoseStack.Pose pose, Vector3f b, Vector3f tip, float r, int color, float alpha) {
		Vector3f axis = new Vector3f(tip).sub(b);
		if (axis.lengthSquared() < 1.0E-10F) {
			return;
		}
		axis.normalize();
		Vector3f n1 = Math.abs(axis.y) < 0.9F ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
		n1.sub(new Vector3f(axis).mul(n1.dot(axis))).normalize();
		Vector3f n2 = axis.cross(n1, new Vector3f());
		int seg = 5;
		for (int j = 0; j < seg; j++) {
			float a0 = (float) (Math.PI * 2) * j / seg, a1 = (float) (Math.PI * 2) * (j + 1) / seg;
			Vector3f p0 = new Vector3f(b).add(new Vector3f(n1).mul(Mth.cos(a0) * r)).add(new Vector3f(n2).mul(Mth.sin(a0) * r));
			Vector3f p1 = new Vector3f(b).add(new Vector3f(n1).mul(Mth.cos(a1) * r)).add(new Vector3f(n2).mul(Mth.sin(a1) * r));
			float lit = 0.75F + 0.25F * Mth.cos(a0 + 0.8F);
			int c0 = argb(alpha, scale(color, lit)), c1 = argb(alpha, scale(color, 1.1F));
			quad(vc, pose, p0, p1, tip, tip, c0, c0, c1, c1);
		}
	}

	/** Billboard texturé (double face) : centre c, demi-axes right et up déjà mis à l'échelle. */
	static void sprite(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, Vector3f right, Vector3f up, int color) {
		Vector3f a = new Vector3f(c).sub(right).sub(up), b = new Vector3f(c).add(right).sub(up), d = new Vector3f(c).sub(right).add(up),
				e = new Vector3f(c).add(right).add(up);
		v(vc, pose, a, color, 0, 1);
		v(vc, pose, b, color, 1, 1);
		v(vc, pose, e, color, 1, 0);
		v(vc, pose, d, color, 0, 0);
		v(vc, pose, d, color, 0, 0);
		v(vc, pose, e, color, 1, 0);
		v(vc, pose, b, color, 1, 1);
		v(vc, pose, a, color, 0, 1);
	}

	/** Axes d'un billboard en c (relatif à la caméra) avec une rotation roll. Renvoie {right, up} unitaires. */
	static Vector3f[] axes(Vector3f c, float roll) {
		Vector3f f = new Vector3f(c).negate();
		if (f.lengthSquared() < 1.0E-6F) {
			f.set(0, 0, 1);
		}
		f.normalize();
		Vector3f right = new Vector3f(0, 1, 0).cross(f);
		if (right.lengthSquared() < 1.0E-6F) {
			right.set(1, 0, 0);
		}
		right.normalize();
		Vector3f up = new Vector3f(f).cross(right).normalize();
		if (roll != 0) {
			float cs = Mth.cos(roll), sn = Mth.sin(roll);
			Vector3f r2 = new Vector3f(right).mul(cs).add(new Vector3f(up).mul(sn));
			Vector3f u2 = new Vector3f(up).mul(cs).sub(new Vector3f(right).mul(sn));
			right = r2;
			up = u2;
		}
		return new Vector3f[] {right, up};
	}

	/** Carré horizontal texturé (double face) centré en c, demi-côté r. */
	static void flat(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float r, int color) {
		Vector3f a = new Vector3f(c.x - r, c.y, c.z - r), b = new Vector3f(c.x - r, c.y, c.z + r), d = new Vector3f(c.x + r, c.y, c.z + r),
				e = new Vector3f(c.x + r, c.y, c.z - r);
		v(vc, pose, a, color, 0, 0);
		v(vc, pose, b, color, 0, 1);
		v(vc, pose, d, color, 1, 1);
		v(vc, pose, e, color, 1, 0);
		v(vc, pose, e, color, 1, 0);
		v(vc, pose, d, color, 1, 1);
		v(vc, pose, b, color, 0, 1);
		v(vc, pose, a, color, 0, 0);
	}

	static Vector3f bezier(Vector3f a, Vector3f b, Vector3f c, Vector3f d, float t) {
		float u = 1 - t;
		return new Vector3f(a).mul(u * u * u).add(new Vector3f(b).mul(3 * u * u * t)).add(new Vector3f(c).mul(3 * u * t * t))
				.add(new Vector3f(d).mul(t * t * t));
	}

	static Matrix3f rotX(float a) {
		return new Matrix3f().rotationX(-a);
	}
}
