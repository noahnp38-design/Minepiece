package minepiece.noah.client.logia;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import minepiece.noah.ability.LogiaBody;
import minepiece.noah.client.gura.GuraMesh;
import minepiece.noah.client.mera.FlameMesh;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Le corps de fumée du Moku Moku no Mi (Smoker), même principe que le feu du Mera et les éclairs du Goro (LogiaBodyLayer) :
 * là où un coup traverse le corps, la partie touchée s'ouvre et l'ouverture EST de la fumée.
 *  - le bord du trou n'est pas net : il a la forme d'un nuage (lobes qui ondulent) et la peau s'y défait en fumée blanche,
 *    avec un halo gris qui monte ;
 *  - la paroi du trou est une fumée qui tourbillonne, et deux voiles tournent au milieu : on voit à travers, mais le trou
 *    est plein de fumée ;
 *  - au moment du coup, des bouffées jaillissent de l'autre côté, dans le sens du coup, gonflent et se dissipent, et des
 *    volutes (rubans de fumée) sortent du trou en s'enroulant et montent ;
 *  - puis la fumée revient : les bouffées refluent vers le trou, les volutes se rétractent, le trou se remplit de fumée
 *    blanche et le corps se referme.
 * Fumée blanche et grise, douce, éclairée comme le joueur (sombre la nuit). Repère de la partie, en pixels (y vers le bas,
 * avant vers -z) ; bouffées et volutes sont tournées vers la caméra.
 */
final class SmokeBody {
	static final Identifier PUFF = MinePiece.id("textures/fx/moku/logia_puff.png");
	static final Identifier WISP = MinePiece.id("textures/fx/moku/logia_wisp.png");
	private static final int SEG = 32;
	private static final int T = LogiaBody.SMOKE_TICKS;
	/** Âge où la fumée commence à revenir. */
	private static final float RETURN = T - 14.0F;

	private static final int WHITE = 0xF6F8FB, SOFT = 0xE3E7ED, GREY = 0xC4CAD3;
	/** Taille du trou de fumée par rapport aux trous de feu et d'éclairs. */
	static final float HOLE_SCALE = 0.78F;

	private SmokeBody() {}

	/** Ouverture (0..1) à l'âge t : s'ouvre d'un coup, reste ouverte, se referme quand la fumée est revenue. */
	static float openness(float t) {
		if (t < 0 || t >= T) {
			return 0;
		}
		float k = Math.min(1.0F, t / 2.0F);
		float open = 1.0F - (1.0F - k) * (1.0F - k);
		float c = Mth.clamp((t - (RETURN + 5.0F)) / (T - RETURN - 5.0F), 0.0F, 1.0F);
		return Math.min(open, 1.0F - c * c * (3.0F - 2.0F * c));
	}

	/** Rayon du trou dans la direction a, relatif : bord en lobes de nuage qui ondulent doucement. */
	static float lobe(float a, int seed, float t) {
		return 1.0F + 0.1F * Mth.sin(3 * a + seed) + 0.06F * Mth.sin(5 * a + seed * 1.7F + t * 0.22F);
	}

	/** Toute la fumée des trous de cette partie (déjà placée dans le repère de la partie). */
	static void submit(PoseStack poseStack, SubmitNodeCollector collector, LogiaBodyLayer.Part p, LogiaBodyLayer.Hole[] holes, int light) {
		boolean any = false;
		for (LogiaBodyLayer.Hole h : holes) {
			any |= h.element() == LogiaBody.SMOKE && h.t() < T;
		}
		if (!any) {
			return;
		}
		Quaternionf cam = new Quaternionf(Minecraft.getInstance().gameRenderer.mainCamera().rotation());
		// paroi, voiles, bord et volutes : voile de fumée qui se répète
		collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(WISP), (pose, vc) -> {
			for (LogiaBodyLayer.Hole h : holes) {
				if (h.element() == LogiaBody.SMOKE) {
					inside(vc, pose, p, h, light);
					rim(vc, pose, p, h, light);
					ribbons(vc, pose, p, h, light);
				}
			}
		});
		// bouffées
		collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(PUFF), (pose, vc) -> {
			for (LogiaBodyLayer.Hole h : holes) {
				if (h.element() == LogiaBody.SMOKE) {
					puffs(vc, pose, cam, p, h, light);
				}
			}
		});
	}

	// ------------------------------------------------------------------ outils

	private static float smooth(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}

	/** 0 tant que la fumée part, puis 1 quand elle est revenue dans le corps. */
	private static float back(float t) {
		return smooth((t - RETURN) / (T - 3.0F - RETURN));
	}

	/** Taille de la partie : petite fumée sur un bras, grande sur le torse. */
	private static float size(LogiaBodyLayer.Hole h) {
		return Mth.sqrt(Math.min(1.0F, h.maxR() / (2.4F * HOLE_SCALE)));   // la fumée garde sa taille, seul le trou rapetisse
	}

	private static float faceZ(LogiaBodyLayer.Part p, int face) {
		float g = p.grow();
		return face == 0 ? p.z0() - g - 0.07F : p.z0() + p.d() + g + 0.07F;
	}

	/** Sommet (pixels) écrit dans le repère de la partie, éclairé par la lumière du joueur, normale vers le haut. */
	private static void v(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z, int color, float u, float w, int light) {
		GuraMesh.v(vc, pose, x / 16F, y / 16F, z / 16F, color, u, w, 0, -1, 0, light);
	}

	/** Sommet déjà dans l'espace de rendu (autour de la caméra). */
	private static void raw(VertexConsumer vc, Vector3f p, int color, float u, float w, int light) {
		vc.addVertex(p.x, p.y, p.z).setColor(color).setUv(u, w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0.0F, 1.0F, 0.0F);
	}

	/** Distance du centre au bord de la face (rectangle) dans la direction a. */
	private static float edge(float hx, float hy, float a, float fx0, float fx1, float fy0, float fy1) {
		float dx = Mth.cos(a), dy = Mth.sin(a);
		float tx = dx > 1.0E-5F ? (fx1 - hx) / dx : dx < -1.0E-5F ? (fx0 - hx) / dx : Float.MAX_VALUE;
		float ty = dy > 1.0E-5F ? (fy1 - hy) / dy : dy < -1.0E-5F ? (fy0 - hy) / dy : Float.MAX_VALUE;
		return Math.min(tx, ty);
	}

	// ------------------------------------------------------------------ dans le trou : paroi et voiles

	private static void inside(VertexConsumer vc, PoseStack.Pose pose, LogiaBodyLayer.Part p, LogiaBodyLayer.Hole h, int light) {
		float f = Mth.clamp(h.r() / Math.max(0.3F, h.maxR()), 0.0F, 1.0F);
		if (f <= 0.02F) {
			return;
		}
		float t = h.t();
		float b = back(t);
		float g = p.grow();
		float zf = p.z0() - g, zb = p.z0() + p.d() + g;
		// paroi : fumée qui tourbillonne autour du trou (la texture tourne et monte)
		int rings = 3;
		float swirl = t * 0.035F + h.seed() * 0.07F;
		for (int k = 0; k < rings; k++) {
			float s0 = (float) k / rings, s1 = (float) (k + 1) / rings;
			float za = Mth.lerp(s0, zf, zb), zz = Mth.lerp(s1, zf, zb);
			int c0 = FlameMesh.argb(0.78F * f, k == 1 ? SOFT : WHITE), c1 = FlameMesh.argb(0.78F * f, k == 1 ? WHITE : SOFT);
			for (int i = 0; i < SEG; i++) {
				float a0 = (float) i / SEG * Mth.TWO_PI, a1 = (float) (i + 1) / SEG * Mth.TWO_PI;
				float r0 = h.r() * lobe(a0, h.seed(), t) * 0.97F, r1 = h.r() * lobe(a1, h.seed(), t) * 0.97F;
				float u0 = (float) i / SEG * 2.0F + swirl, u1 = (float) (i + 1) / SEG * 2.0F + swirl;
				float va = s0 * 0.5F + t * 0.012F, vb = s1 * 0.5F + t * 0.012F;
				v(vc, pose, h.x() + Mth.cos(a0) * r0, h.y() + Mth.sin(a0) * r0, za, c0, u0, va, light);
				v(vc, pose, h.x() + Mth.cos(a0) * r0, h.y() + Mth.sin(a0) * r0, zz, c1, u0, vb, light);
				v(vc, pose, h.x() + Mth.cos(a1) * r1, h.y() + Mth.sin(a1) * r1, zz, c1, u1, vb, light);
				v(vc, pose, h.x() + Mth.cos(a1) * r1, h.y() + Mth.sin(a1) * r1, za, c0, u1, va, light);
			}
		}
		// deux voiles qui tournent en sens contraires au milieu : légers tant que le coup passe (on voit à travers), puis
		// la fumée qui revient remplit le trou avant que le corps se referme
		for (int l = 0; l < 2; l++) {
			float z = Mth.lerp((l + 1) / 3.0F, zf, zb);
			float rot = t * (l == 0 ? 0.07F : -0.05F) + h.seed() * 0.3F + l * 2.0F;
			float cr = Mth.cos(rot), sr = Mth.sin(rot);
			float scale = 0.09F;
			float fill = Mth.lerp(b, 0.2F + 0.06F * l, 0.95F);
			int cIn = FlameMesh.argb(fill * f, WHITE), cOut = FlameMesh.argb(Math.max(fill, 0.72F) * f, SOFT);
			float uc = 0.37F * l + h.seed() * 0.11F, vc0 = 0.61F * l;
			for (int i = 0; i < SEG; i++) {
				float a0 = (float) i / SEG * Mth.TWO_PI, a1 = (float) (i + 1) / SEG * Mth.TWO_PI;
				float r0 = h.r() * lobe(a0, h.seed(), t), r1 = h.r() * lobe(a1, h.seed(), t);
				float x0 = Mth.cos(a0) * r0, y0 = Mth.sin(a0) * r0, x1 = Mth.cos(a1) * r1, y1 = Mth.sin(a1) * r1;
				v(vc, pose, h.x(), h.y(), z, cIn, uc, vc0, light);
				v(vc, pose, h.x() + x0, h.y() + y0, z, cOut, uc + (x0 * cr - y0 * sr) * scale, vc0 + (x0 * sr + y0 * cr) * scale, light);
				v(vc, pose, h.x() + x1, h.y() + y1, z, cOut, uc + (x1 * cr - y1 * sr) * scale, vc0 + (x1 * sr + y1 * cr) * scale, light);
				v(vc, pose, h.x(), h.y(), z, cIn, uc, vc0, light);
			}
		}
	}

	// ------------------------------------------------------------------ le bord : la peau se défait en fumée

	private static void rim(VertexConsumer vc, PoseStack.Pose pose, LogiaBodyLayer.Part p, LogiaBodyLayer.Hole h, int light) {
		float f = Mth.clamp(h.r() / Math.max(0.3F, h.maxR()), 0.0F, 1.0F);
		if (f <= 0.02F) {
			return;
		}
		float t = h.t();
		float s = size(h);
		float gg = p.grow() + 0.05F;
		float fx0 = p.x0() - gg, fx1 = p.x0() + p.w() + gg, fy0 = p.y0() - gg, fy1 = p.y0() + p.h() + gg;
		for (int face = 0; face < 2; face++) {
			float z = faceZ(p, face);
			float out = face == 0 ? -1 : 1;
			for (int ring = 0; ring < 2; ring++) {
				float zz = z + out * 0.012F * ring;
				for (int i = 0; i < SEG; i++) {
					float a0 = (float) i / SEG * Mth.TWO_PI, a1 = (float) (i + 1) / SEG * Mth.TWO_PI;
					float l0 = lobe(a0, h.seed(), t), l1 = lobe(a1, h.seed(), t);
					// largeur du bord fumant : bosses de nuage, plus large en haut (la fumée monte)
					float w0 = (0.7F + 0.9F * l0 * l0 - 0.4F * Mth.sin(a0)) * s * f + 0.25F;
					float w1 = (0.7F + 0.9F * l1 * l1 - 0.4F * Mth.sin(a1)) * s * f + 0.25F;
					float ri0, ri1, ro0, ro1;
					int cIn, cOut;
					if (ring == 0) {
						ri0 = h.r() * l0 * 0.9F;
						ri1 = h.r() * l1 * 0.9F;
						ro0 = h.r() * l0 + w0;
						ro1 = h.r() * l1 + w1;
						cIn = FlameMesh.argb(0.96F * Math.min(1.0F, f * 1.6F), WHITE);
						cOut = FlameMesh.argb(0.0F, SOFT);
					} else {
						ri0 = h.r() * l0 + w0 * 0.3F;
						ri1 = h.r() * l1 + w1 * 0.3F;
						ro0 = h.r() * l0 + w0 * 2.3F;
						ro1 = h.r() * l1 + w1 * 2.3F;
						cIn = FlameMesh.argb(0.5F * f, GREY);
						cOut = FlameMesh.argb(0.0F, GREY);
					}
					ro0 = Math.max(ri0, Math.min(ro0, edge(h.x(), h.y(), a0, fx0, fx1, fy0, fy1)));
					ro1 = Math.max(ri1, Math.min(ro1, edge(h.x(), h.y(), a1, fx0, fx1, fy0, fy1)));
					float[][] q = {{h.x() + Mth.cos(a0) * ri0, h.y() + Mth.sin(a0) * ri0}, {h.x() + Mth.cos(a0) * ro0, h.y() + Mth.sin(a0) * ro0},
							{h.x() + Mth.cos(a1) * ro1, h.y() + Mth.sin(a1) * ro1}, {h.x() + Mth.cos(a1) * ri1, h.y() + Mth.sin(a1) * ri1}};
					int[] cs = {cIn, cOut, cOut, cIn};
					for (int c = 0; c < 4; c++) {
						// la texture monte lentement : le bord fume
						v(vc, pose, q[c][0], q[c][1], zz, cs[c], q[c][0] * 0.085F + h.seed() * 0.13F + ring * 0.5F + face * 0.31F,
								q[c][1] * 0.085F + t * 0.02F, light);
					}
				}
			}
		}
	}

	// ------------------------------------------------------------------ volutes : rubans de fumée qui s'enroulent

	/**
	 * Des rubans de fumée sortent du trou (surtout de l'autre côté, dans le sens du coup), s'enroulent sur eux-mêmes et
	 * montent en s'élargissant ; quand la fumée revient, ils se rétractent dans le trou. Rubans face caméra, cœur opaque et
	 * bords qui s'effacent, texture de fumée qui défile le long du ruban.
	 */
	private static void ribbons(VertexConsumer vc, PoseStack.Pose pose, LogiaBodyLayer.Part p, LogiaBodyLayer.Hole h, int light) {
		float t = h.t();
		if (t >= T) {
			return;
		}
		float f = Mth.clamp(h.r() / Math.max(0.3F, h.maxR()), 0.0F, 1.0F);
		float b = back(t);
		float s = size(h);
		float go = 1.0F - (float) Math.exp(-t / 3.5F);
		float reach = go * (1.0F - b);   // part de la volute sortie du trou
		if (reach <= 0.03F) {
			return;
		}
		float fade = Mth.clamp((T - t) / 4.0F, 0.0F, 1.0F) * Math.min(1.0F, t / 1.5F);
		Matrix4f m = pose.pose();
		int count = h.maxR() > 1.7F ? 4 : 2;
		int segs = 12;
		Vector3f[] pts = new Vector3f[segs + 1];
		for (int k = 0; k < count; k++) {
			float hh = FlameMesh.hash(h.seed() * 53 + k * 29 + 3), h2 = FlameMesh.hash(h.seed() * 19 + k * 37 + 8);
			// la dernière volute sort du côté du coup (plus petite), les autres de l'autre côté
			boolean entry = k == count - 1;
			float out = (h.back() ? 1 : -1) * (entry ? -1 : 1);
			float z0 = entry ? faceZ(p, h.back() ? 0 : 1) : faceZ(p, h.back() ? 1 : 0);
			float a = (k + 0.6F * hh) / count * Mth.TWO_PI + 0.4F;
			float len = (entry ? 5.0F : 8.0F + 5.0F * h2) * s;
			float spin = (hh > 0.5F ? 1 : -1);
			float ca = Mth.cos(a), sa = Mth.sin(a);
			for (int i = 0; i <= segs; i++) {
				float u = (float) i / segs * reach;
				float L = u * len;
				// s'éloigne du trou dans le sens du coup, s'écarte, monte de plus en plus (la fumée monte) et s'enroule
				float curl = (1.2F + 1.6F * hh) * s * u;
				float th = spin * (u * 7.0F + t * 0.12F) + hh * 6.0F;
				float x = h.x() + ca * h.r() * 0.5F + ca * L * 0.35F + Mth.cos(th) * curl;
				float y = h.y() + sa * h.r() * 0.5F + sa * L * 0.2F - L * L / len * 0.9F - 0.05F * t * (1.0F - b);
				float z = z0 + out * (L * 0.55F + 0.3F) + Mth.sin(th) * curl * 0.8F;
				pts[i] = m.transformPosition(new Vector3f(x / 16F, y / 16F, z / 16F));
			}
			float unit = m.getScale(new Vector3f()).x / 16.0F;
			for (int i = 0; i < segs; i++) {
				float u0 = (float) i / segs, u1 = (float) (i + 1) / segs;
				float w0 = (0.45F + 1.9F * u0 * reach) * s * unit, w1 = (0.45F + 1.9F * u1 * reach) * s * unit;
				// opaque près du trou, s'efface au bout (elle se dissipe)
				float al0 = 0.8F * (1.0F - u0 * 0.85F) * fade * Math.min(1.0F, f * 1.4F + 0.2F);
				float al1 = 0.8F * (1.0F - u1 * 0.85F) * fade * Math.min(1.0F, f * 1.4F + 0.2F);
				int c0 = FlameMesh.argb(al0, i % 3 == 1 ? SOFT : WHITE), c1 = FlameMesh.argb(al1, (i + 1) % 3 == 1 ? SOFT : WHITE);
				int e0 = FlameMesh.argb(0.0F, SOFT), e1 = e0;
				Vector3f p0 = pts[i], p1 = pts[i + 1];
				Vector3f dir = new Vector3f(p1).sub(p0);
				if (dir.lengthSquared() < 1.0E-10F) {
					continue;
				}
				// côté du ruban perpendiculaire à la direction et au regard (la caméra est à l'origine)
				Vector3f side0 = new Vector3f(dir).cross(p0).normalize(w0), side1 = new Vector3f(dir).cross(p1).normalize(w1);
				if (!Float.isFinite(side0.x) || !Float.isFinite(side1.x)) {
					continue;
				}
				float tu0 = u0 * 1.6F - t * 0.04F + k * 0.31F, tu1 = u1 * 1.6F - t * 0.04F + k * 0.31F;
				// deux bandes : bord gauche -> cœur, cœur -> bord droit
				raw(vc, new Vector3f(p0).sub(side0), e0, tu0, 0.0F, light);
				raw(vc, new Vector3f(p1).sub(side1), e1, tu1, 0.0F, light);
				raw(vc, p1, c1, tu1, 0.5F, light);
				raw(vc, p0, c0, tu0, 0.5F, light);
				raw(vc, p0, c0, tu0, 0.5F, light);
				raw(vc, p1, c1, tu1, 0.5F, light);
				raw(vc, new Vector3f(p1).add(side1), e1, tu1, 1.0F, light);
				raw(vc, new Vector3f(p0).add(side0), e0, tu0, 1.0F, light);
			}
		}
	}

	// ------------------------------------------------------------------ bouffées (face caméra)

	/** Une bouffée face caméra en (x, y, z) pixels de la partie ; half : demi-taille en blocs ; variant : image de l'atlas. */
	private static void puff(VertexConsumer vc, PoseStack.Pose pose, Quaternionf cam, float x, float y, float z, float half, float roll, int variant,
			int color, int light) {
		if (half <= 0.001F || (color >>> 24) < 8) {
			return;
		}
		Vector3f w = pose.pose().transformPosition(new Vector3f(x / 16F, y / 16F, z / 16F));
		float cr = Mth.cos(roll), sr = Mth.sin(roll);
		float u0 = (variant & 1) * 0.5F, v0 = (variant >> 1 & 1) * 0.5F;
		float[][] corners = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
		float[][] uv = {{0, 1}, {1, 1}, {1, 0}, {0, 0}};
		for (int k = 0; k < 4; k++) {
			float cx = corners[k][0] * half, cy = corners[k][1] * half;
			Vector3f o = new Vector3f(cx * cr - cy * sr, cx * sr + cy * cr, 0.0F).rotate(cam);
			raw(vc, new Vector3f(w).add(o), color, u0 + uv[k][0] * 0.5F, v0 + uv[k][1] * 0.5F, light);
		}
	}

	private static void puffs(VertexConsumer vc, PoseStack.Pose pose, Quaternionf cam, LogiaBodyLayer.Part p, LogiaBodyLayer.Hole h, int light) {
		float t = h.t();
		if (t >= T) {
			return;
		}
		float f = Mth.clamp(h.r() / Math.max(0.3F, h.maxR()), 0.0F, 1.0F);
		float s = size(h);
		float b = back(t);
		float end = Mth.clamp((T - t) / 3.0F, 0.0F, 1.0F);
		float unit = pose.pose().getScale(new Vector3f()).x / 16.0F;
		float out = h.back() ? 1 : -1;
		float zOut = faceZ(p, h.back() ? 1 : 0), zIn = faceZ(p, h.back() ? 0 : 1);
		// gerbe de fumée qui sort de l'autre côté, dans le sens du coup : elle gonfle, se dissipe, puis revient
		int n = h.maxR() > 1.7F ? 7 : 4;
		for (int i = 0; i < n; i++) {
			float hh = FlameMesh.hash(h.seed() * 31 + i * 7 + 1), h2 = FlameMesh.hash(h.seed() * 17 + i * 13 + 2);
			float a = (i + 0.7F * hh) / n * Mth.TWO_PI;
			float tt = t - i * 0.35F;
			if (tt <= 0) {
				continue;
			}
			float spread = 0.35F + 0.5F * h2;
			Vector3f d = new Vector3f(Mth.cos(a) * spread, Mth.sin(a) * spread * 0.8F - 0.3F, out).normalize();
			float go = 1.0F - (float) Math.exp(-tt / 4.5F);
			float dist = (5.0F + 7.0F * hh) * s * go * (1.0F - b);
			float rise = 0.08F * Math.min(tt, RETURN) * (1.0F - b);
			float x = h.x() + Mth.cos(a) * h.r() * 0.35F + d.x * dist;
			float y = h.y() + Mth.sin(a) * h.r() * 0.35F + d.y * dist - rise;
			float z = zOut + d.z * dist;
			float half = ((1.1F + 2.6F * go) * (1.0F - 0.55F * b) + 0.3F) * (0.8F + 0.4F * h2) * s * unit * 1.35F;
			float thin = 0.8F - 0.45F * go;   // elle s'éclaircit en s'éloignant
			float al = Math.min(1.0F, tt / 1.2F) * Mth.lerp(b, thin, 0.7F) * end;
			int tint = i % 3 == 2 ? 0xD5DAE1 : i % 3 == 1 ? 0xEDEFF3 : 0xFFFFFF;   // blanc et gris
			puff(vc, pose, cam, x, y, z, half, hh * Mth.TWO_PI + tt * 0.05F * (hh > 0.5F ? 1 : -1), i & 3, FlameMesh.argb(al, tint), light);
		}
		// côté du coup : quelques bouffées repoussées vers l'attaquant
		int m = h.maxR() > 1.7F ? 4 : 2;
		for (int i = 0; i < m; i++) {
			float hh = FlameMesh.hash(h.seed() * 41 + i * 11 + 5);
			float a = (i + 0.5F * hh) / m * Mth.TWO_PI + 0.7F;
			float go = 1.0F - (float) Math.exp(-t / 3.0F);
			Vector3f d = new Vector3f(Mth.cos(a) * 0.75F, Mth.sin(a) * 0.6F - 0.5F, -out).normalize();
			float dist = (2.5F + 3.0F * hh) * s * go * (1.0F - b);
			float half = ((1.0F + 1.9F * go) * (1.0F - 0.45F * b) + 0.25F) * s * unit * 1.35F;
			float al = Math.min(1.0F, t / 1.0F) * Mth.lerp(b, 0.7F - 0.35F * go, 0.6F) * end;
			puff(vc, pose, cam, h.x() + Mth.cos(a) * h.r() * 0.5F + d.x * dist, h.y() + Mth.sin(a) * h.r() * 0.5F + d.y * dist, zIn + d.z * dist,
					half, hh * 9.0F + t * 0.04F, (i + 2) & 3, FlameMesh.argb(al, i == 1 ? 0xE2E6EC : 0xFFFFFF), light);
		}
		// quelques bouffées sur le bord, qui s'en détachent et montent (du volume vu de côté)
		int rimN = h.maxR() > 1.7F ? 3 : 2;
		for (int face = 0; face < 2; face++) {
			float zf = faceZ(p, face) + (face == 0 ? -0.3F : 0.3F);
			for (int k = 0; k < rimN; k++) {
				float hh = FlameMesh.hash(h.seed() * 7 + k * 19 + face * 101), h2 = FlameMesh.hash(h.seed() * 3 + k * 23 + face * 57);
				float a = (k + 0.8F * hh) / rimN * Mth.TWO_PI + face * 1.1F;
				float rr = h.r() * lobe(a, h.seed(), t) + 0.2F + 0.6F * h2 + 0.08F * t * (1.0F - b);
				float half = (0.8F + 0.8F * h2) * s * Mth.sqrt(f) * unit * 1.35F;
				puff(vc, pose, cam, h.x() + Mth.cos(a) * rr, h.y() + Mth.sin(a) * rr - 0.06F * t * (1.0F - b), zf, half, hh * 7.0F + t * 0.05F, k & 3,
						FlameMesh.argb(0.62F * Math.min(1.0F, f * 1.5F), k == 1 ? 0xDDE1E7 : 0xFFFFFF), light);
			}
		}
	}
}
