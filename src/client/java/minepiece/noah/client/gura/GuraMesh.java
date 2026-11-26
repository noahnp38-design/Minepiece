package minepiece.noah.client.gura;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Géométrie des effets du Gura Gura no Mi : sphères de vibrations, anneaux, rubans lumineux (fissures), éclats.
 * Tout est dessiné en faces texturées translucides et pleinement éclairées (aucun shader requis, compatible sans
 * OptiFine ni pack de shaders). Coordonnées en blocs dans le repère du PoseStack fourni.
 */
public final class GuraMesh {
	public static final Identifier GLOW = MinePiece.id("textures/fx/gura/glow.png");
	public static final Identifier HALO = MinePiece.id("textures/fx/gura/halo.png");
	public static final Identifier RING = MinePiece.id("textures/fx/gura/ring.png");
	public static final Identifier SPHERE = MinePiece.id("textures/fx/gura/sphere.png");
	public static final Identifier SHARD = MinePiece.id("textures/fx/gura/shard.png");
	public static final Identifier WATER = MinePiece.id("textures/fx/gura/water.png");
	public static final Identifier FOAM = MinePiece.id("textures/fx/gura/foam.png");
	public static final Identifier ROCK = MinePiece.id("textures/fx/gura/rock.png");
	public static final Identifier GROUND_CRACK = MinePiece.id("textures/fx/gura/ground_crack.png");

	public static final int FULL_BRIGHT = 0xF000F0;

	private GuraMesh() {}

	public static RenderType glowType(Identifier tex) {
		return RenderTypes.entityTranslucentEmissive(tex);
	}

	public static int argb(float a, int rgb) {
		int al = Mth.clamp((int) (a * 255.0F), 0, 255);
		return al << 24 | (rgb & 0xFFFFFF);
	}

	/** Un sommet (repère du PoseStack). */
	public static void v(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z, int color, float u, float w,
			float nx, float ny, float nz, int light) {
		vc.addVertex(pose, x, y, z).setColor(color).setUv(u, w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
				.setNormal(pose, nx, ny, nz);
	}

	/** Un sommet déjà exprimé dans le repère final (vue / caméra), sans transformation. */
	public static void raw(VertexConsumer vc, float x, float y, float z, int color, float u, float w) {
		vc.addVertex(x, y, z).setColor(color).setUv(u, w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT)
				.setNormal(0.0F, 0.0F, 1.0F);
	}

	// ------------------------------------------------------------------ formes de base

	/**
	 * Anneau plat (couronne) dans le plan perpendiculaire à axis, centré en c : rayon intérieur r0, extérieur r1. Texture
	 * ring.png : u autour, v de l'intérieur (0) à l'extérieur (1). wobble : déformation ondulée (déformation de l'air).
	 */
	public static void ring(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, Vector3f axis, float r0, float r1, int color,
			int segments, float spin, float wobble, float time) {
		Vector3f a = new Vector3f(), b = new Vector3f();
		basis(axis, a, b);
		for (int i = 0; i < segments; i++) {
			float t0 = (float) i / segments, t1 = (float) (i + 1) / segments;
			float a0 = t0 * Mth.TWO_PI + spin, a1 = t1 * Mth.TWO_PI + spin;
			float w0 = 1.0F + wobble * Mth.sin(a0 * 5.0F + time * 0.6F), w1 = 1.0F + wobble * Mth.sin(a1 * 5.0F + time * 0.6F);
			Vector3f i0 = dir(a, b, a0).mul(r0 * w0).add(c), o0 = dir(a, b, a0).mul(r1 * w0).add(c);
			Vector3f i1 = dir(a, b, a1).mul(r0 * w1).add(c), o1 = dir(a, b, a1).mul(r1 * w1).add(c);
			v(vc, pose, i0.x, i0.y, i0.z, color, t0 * 4, 0.0F, axis.x, axis.y, axis.z, FULL_BRIGHT);
			v(vc, pose, o0.x, o0.y, o0.z, color, t0 * 4, 1.0F, axis.x, axis.y, axis.z, FULL_BRIGHT);
			v(vc, pose, o1.x, o1.y, o1.z, color, t1 * 4, 1.0F, axis.x, axis.y, axis.z, FULL_BRIGHT);
			v(vc, pose, i1.x, i1.y, i1.z, color, t1 * 4, 0.0F, axis.x, axis.y, axis.z, FULL_BRIGHT);
		}
	}

	/**
	 * Sphère (coque) de rayon r centrée en c, texture sphere.png défilante ; deform : déformation des vibrations
	 * (bosses qui tournent). Faces visibles des deux côtés (rendu translucide sans élimination).
	 */
	public static void sphere(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float r, int color, int slices, int stacks,
			float uScroll, float vScroll, float deform, float time) {
		for (int j = 0; j < stacks; j++) {
			float v0 = (float) j / stacks, v1 = (float) (j + 1) / stacks;
			float p0 = v0 * Mth.PI, p1 = v1 * Mth.PI;
			for (int i = 0; i < slices; i++) {
				float u0 = (float) i / slices, u1 = (float) (i + 1) / slices;
				float t0 = u0 * Mth.TWO_PI, t1 = u1 * Mth.TWO_PI;
				Vector3f q00 = sp(t0, p0), q10 = sp(t1, p0), q11 = sp(t1, p1), q01 = sp(t0, p1);
				put(vc, pose, c, q00, r, deform, time, color, u0 + uScroll, v0 + vScroll);
				put(vc, pose, c, q01, r, deform, time, color, u0 + uScroll, v1 + vScroll);
				put(vc, pose, c, q11, r, deform, time, color, u1 + uScroll, v1 + vScroll);
				put(vc, pose, c, q10, r, deform, time, color, u1 + uScroll, v0 + vScroll);
			}
		}
	}

	private static Vector3f sp(float theta, float phi) {
		float s = Mth.sin(phi);
		return new Vector3f(s * Mth.cos(theta), Mth.cos(phi), s * Mth.sin(theta));
	}

	private static void put(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, Vector3f n, float r, float deform, float time,
			int color, float u, float w) {
		float k = r * (1.0F + deform * (Mth.sin(n.x * 4.0F + time * 0.9F) * Mth.cos(n.y * 3.0F - time * 0.7F) + 0.5F * Mth.sin(n.z * 5.0F + time * 1.3F)));
		v(vc, pose, c.x + n.x * k, c.y + n.y * k, c.z + n.z * k, color, u, w, n.x, n.y, n.z, FULL_BRIGHT);
	}

	/**
	 * Ruban lumineux de p0 à p1, de largeur w, étalé selon side (vecteur unitaire perpendiculaire au ruban). Texture
	 * glow.png : u le long, v en travers.
	 */
	public static void ribbon(VertexConsumer vc, PoseStack.Pose pose, Vector3f p0, Vector3f p1, Vector3f side, float w0, float w1,
			int c0, int c1, Vector3f normal) {
		float hx0 = side.x * w0 * 0.5F, hy0 = side.y * w0 * 0.5F, hz0 = side.z * w0 * 0.5F;
		float hx1 = side.x * w1 * 0.5F, hy1 = side.y * w1 * 0.5F, hz1 = side.z * w1 * 0.5F;
		v(vc, pose, p0.x - hx0, p0.y - hy0, p0.z - hz0, c0, 0.0F, 0.0F, normal.x, normal.y, normal.z, FULL_BRIGHT);
		v(vc, pose, p1.x - hx1, p1.y - hy1, p1.z - hz1, c1, 1.0F, 0.0F, normal.x, normal.y, normal.z, FULL_BRIGHT);
		v(vc, pose, p1.x + hx1, p1.y + hy1, p1.z + hz1, c1, 1.0F, 1.0F, normal.x, normal.y, normal.z, FULL_BRIGHT);
		v(vc, pose, p0.x + hx0, p0.y + hy0, p0.z + hz0, c0, 0.0F, 1.0F, normal.x, normal.y, normal.z, FULL_BRIGHT);
	}

	/**
	 * Ruban à plat (fissure au sol) toujours pleinement éclairé : normale (0, 0, 1) de l'espace de vue (comme les halos),
	 * sinon l'éclairage directionnel des entités assombrit un ruban horizontal vu de haut (trait gris au lieu de blanc).
	 */
	public static void flatRibbon(VertexConsumer vc, PoseStack.Pose pose, Vector3f p0, Vector3f p1, Vector3f side, float w0, float w1, int c0, int c1) {
		float hx0 = side.x * w0 * 0.5F, hy0 = side.y * w0 * 0.5F, hz0 = side.z * w0 * 0.5F;
		float hx1 = side.x * w1 * 0.5F, hy1 = side.y * w1 * 0.5F, hz1 = side.z * w1 * 0.5F;
		float[][] p = {{p0.x - hx0, p0.y - hy0, p0.z - hz0, 0, 0}, {p1.x - hx1, p1.y - hy1, p1.z - hz1, 1, 0},
				{p1.x + hx1, p1.y + hy1, p1.z + hz1, 1, 1}, {p0.x + hx0, p0.y + hy0, p0.z + hz0, 0, 1}};
		for (int k = 0; k < 4; k++) {
			vc.addVertex(pose, p[k][0], p[k][1], p[k][2]).setColor(k == 1 || k == 2 ? c1 : c0).setUv(p[k][3], p[k][4])
					.setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
		}
	}

	/** Carré face caméra (halo, éclair) : c est transformé par pose, puis étalé selon la rotation de la caméra. */
	public static void billboard(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float size, int color, Quaternionf camera, float roll) {
		Vector3f w = pose.pose().transformPosition(new Vector3f(c));
		float cr = Mth.cos(roll), sr = Mth.sin(roll);
		float[][] corners = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
		float[][] uv = {{0, 1}, {1, 1}, {1, 0}, {0, 0}};
		for (int k = 0; k < 4; k++) {
			float x = corners[k][0] * size, y = corners[k][1] * size;
			Vector3f o = new Vector3f(x * cr - y * sr, x * sr + y * cr, 0.0F).rotate(camera);
			raw(vc, w.x + o.x, w.y + o.y, w.z + o.z, color, uv[k][0], uv[k][1]);
		}
	}

	/** Triangle (éclat de verre). */
	public static void tri(VertexConsumer vc, PoseStack.Pose pose, Vector3f a, Vector3f b, Vector3f c, int color, Vector3f n) {
		v(vc, pose, a.x, a.y, a.z, color, 0.0F, 0.0F, n.x, n.y, n.z, FULL_BRIGHT);
		v(vc, pose, b.x, b.y, b.z, color, 1.0F, 0.0F, n.x, n.y, n.z, FULL_BRIGHT);
		v(vc, pose, c.x, c.y, c.z, color, 0.5F, 1.0F, n.x, n.y, n.z, FULL_BRIGHT);
		v(vc, pose, c.x, c.y, c.z, color, 0.5F, 1.0F, n.x, n.y, n.z, FULL_BRIGHT);
	}

	/** Petit cube texturé (fragment de roche), tourné par rot, centré en c. */
	public static void cube(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float half, Quaternionf rot, int color, int light) {
		float[][] n = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
		for (float[] f : n) {
			Vector3f nn = new Vector3f(f[0], f[1], f[2]);
			Vector3f a = new Vector3f(), b = new Vector3f();
			basis(nn, a, b);
			float[][] q = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
			int shade = f[1] > 0 ? 255 : f[1] < 0 ? 140 : (f[0] != 0 ? 205 : 180);
			int col = (color & 0xFF000000) | mulRgb(color, shade);
			Vector3f nr = new Vector3f(nn).rotate(rot);
			for (float[] k : q) {
				Vector3f p = new Vector3f(nn).add(new Vector3f(a).mul(k[0])).add(new Vector3f(b).mul(k[1])).mul(half).rotate(rot).add(c);
				v(vc, pose, p.x, p.y, p.z, col, (k[0] + 1) * 0.5F, (k[1] + 1) * 0.5F, nr.x, nr.y, nr.z, light);
			}
		}
	}

	/** Type de rendu des cubes texturés avec les vraies textures de blocs (atlas des blocs). */
	public static RenderType blockType() {
		return RenderTypes.entityCutout(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS);
	}

	/** Texture (sprite de l'atlas des blocs) d'un bloc : celle de ses particules (dalle, gravats). */
	public static net.minecraft.client.renderer.texture.TextureAtlasSprite sprite(net.minecraft.world.level.block.state.BlockState state) {
		return net.minecraft.client.Minecraft.getInstance().getModelManager().getBlockStateModelSet().getParticleMaterial(state).sprite();
	}

	/**
	 * Cube avec la vraie texture d'un bloc (fragment de terrain, gravats emportés), tourné par rot, centré en c. color :
	 * teinte (herbe, feuillage) et transparence, -1 = aucune.
	 */
	public static void blockCube(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float half, Quaternionf rot,
			net.minecraft.client.renderer.texture.TextureAtlasSprite sprite, int color, int light) {
		float u0 = sprite.getU0(), u1 = sprite.getU1(), v0 = sprite.getV0(), v1 = sprite.getV1();
		float[][] n = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
		for (float[] f : n) {
			Vector3f nn = new Vector3f(f[0], f[1], f[2]);
			Vector3f a = new Vector3f(), b = new Vector3f();
			basis(nn, a, b);
			float[][] q = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
			int shade = f[1] > 0 ? 255 : f[1] < 0 ? 128 : (f[0] != 0 ? 204 : 178);   // ombrage façon Minecraft
			int col = (color & 0xFF000000) | mulRgb(color, shade);
			Vector3f nr = new Vector3f(nn).rotate(rot);
			for (float[] k : q) {
				Vector3f p = new Vector3f(nn).add(new Vector3f(a).mul(k[0])).add(new Vector3f(b).mul(k[1])).mul(half).rotate(rot).add(c);
				v(vc, pose, p.x, p.y, p.z, col, k[0] < 0 ? u0 : u1, k[1] < 0 ? v1 : v0, nr.x, nr.y, nr.z, light);
			}
		}
	}

	/**
	 * Poutre lumineuse en 3D (fissure épaisse) de a à b : section carrée de côté w (4 faces), visible sous tous les angles.
	 */
	public static void beam(VertexConsumer vc, PoseStack.Pose pose, Vector3f a, Vector3f b, float w0, float w1, int c0, int c1) {
		Vector3f d = new Vector3f(b).sub(a);
		if (d.lengthSquared() < 1.0E-8F) return;
		Vector3f s1 = new Vector3f(), s2 = new Vector3f();
		basis(d, s1, s2);
		float[][] corners = {{1, 1}, {-1, 1}, {-1, -1}, {1, -1}};
		for (int i = 0; i < 4; i++) {
			float[] p = corners[i], q = corners[(i + 1) % 4];
			Vector3f o0 = new Vector3f(s1).mul(p[0]).add(new Vector3f(s2).mul(p[1])).mul(0.5F);
			Vector3f o1 = new Vector3f(s1).mul(q[0]).add(new Vector3f(s2).mul(q[1])).mul(0.5F);
			Vector3f nrm = new Vector3f(o0).add(o1).normalize();
			v(vc, pose, a.x + o0.x * w0, a.y + o0.y * w0, a.z + o0.z * w0, c0, 0.0F, 0.0F, nrm.x, nrm.y, nrm.z, FULL_BRIGHT);
			v(vc, pose, b.x + o0.x * w1, b.y + o0.y * w1, b.z + o0.z * w1, c1, 1.0F, 0.0F, nrm.x, nrm.y, nrm.z, FULL_BRIGHT);
			v(vc, pose, b.x + o1.x * w1, b.y + o1.y * w1, b.z + o1.z * w1, c1, 1.0F, 1.0F, nrm.x, nrm.y, nrm.z, FULL_BRIGHT);
			v(vc, pose, a.x + o1.x * w0, a.y + o1.y * w0, a.z + o1.z * w0, c0, 0.0F, 1.0F, nrm.x, nrm.y, nrm.z, FULL_BRIGHT);
		}
	}

	/** Éclat de verre épais (prisme triangulaire) : faces avant, arrière et trois tranches. */
	public static void prism(VertexConsumer vc, PoseStack.Pose pose, Vector3f a, Vector3f b, Vector3f c, Vector3f n, float depth,
			int face, int edge) {
		Vector3f h = new Vector3f(n).normalize().mul(depth * 0.5F);
		Vector3f a0 = new Vector3f(a).add(h), b0 = new Vector3f(b).add(h), c0 = new Vector3f(c).add(h);
		Vector3f a1 = new Vector3f(a).sub(h), b1 = new Vector3f(b).sub(h), c1 = new Vector3f(c).sub(h);
		tri(vc, pose, a0, b0, c0, face, n);
		tri(vc, pose, a1, c1, b1, face, new Vector3f(n).negate());
		Vector3f[][] sides = {{a0, b0, b1, a1}, {b0, c0, c1, b1}, {c0, a0, a1, c1}};
		for (Vector3f[] s : sides) {
			v(vc, pose, s[0].x, s[0].y, s[0].z, edge, 0, 0, n.x, n.y, n.z, FULL_BRIGHT);
			v(vc, pose, s[1].x, s[1].y, s[1].z, edge, 1, 0, n.x, n.y, n.z, FULL_BRIGHT);
			v(vc, pose, s[2].x, s[2].y, s[2].z, edge, 1, 1, n.x, n.y, n.z, FULL_BRIGHT);
			v(vc, pose, s[3].x, s[3].y, s[3].z, edge, 0, 1, n.x, n.y, n.z, FULL_BRIGHT);
		}
	}

	private static int mulRgb(int rgb, int k) {
		int r = ((rgb >> 16) & 255) * k / 255, g = ((rgb >> 8) & 255) * k / 255, b = (rgb & 255) * k / 255;
		return r << 16 | g << 8 | b;
	}

	// ------------------------------------------------------------------ outils

	/** Deux vecteurs unitaires a, b perpendiculaires à axis (et entre eux). */
	public static void basis(Vector3f axis, Vector3f a, Vector3f b) {
		Vector3f n = new Vector3f(axis).normalize();
		Vector3f ref = Math.abs(n.y) < 0.95F ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
		a.set(ref).cross(n).normalize();
		b.set(n).cross(a).normalize();
	}

	private static Vector3f dir(Vector3f a, Vector3f b, float ang) {
		return new Vector3f(a).mul(Mth.cos(ang)).add(new Vector3f(b).mul(Mth.sin(ang)));
	}

	// ------------------------------------------------------------------ sphère de vibrations complète

	/**
	 * La sphère de vibrations autour d'un poing : coque translucide déformée qui ondule, coque extérieure plus pâle,
	 * anneaux d'ondes qui tournent autour du poing, halo face caméra au contour blanc lumineux.
	 * @param pose     repère dont l'origine est au centre de la sphère
	 * @param r        rayon (blocs)
	 * @param energy   0..1 : intensité (contraction, préparation du coup)
	 * @param time     temps (ticks) pour l'animation
	 * @param camera   rotation de la caméra (identité en vue à la 1re personne)
	 */
	public static void vibrationSphere(PoseStack poseStack, SubmitNodeCollector collector, float r, float energy, float time,
			Quaternionf camera) {
		if (r <= 0.01F) return;
		final Vector3f c = new Vector3f();
		final float a = Mth.clamp(energy, 0.0F, 1.0F);
		collector.submitCustomGeometry(poseStack, glowType(SPHERE), (pose, vc) -> {
			sphere(vc, pose, c, r, argb(0.55F + 0.35F * a, 0xE6F2FF), 14, 9, time * 0.02F, time * 0.035F, 0.05F + 0.06F * a, time);
			sphere(vc, pose, c, r * 1.22F, argb(0.22F + 0.2F * a, 0xCFE6FF), 12, 8, -time * 0.015F, -time * 0.02F, 0.08F, time * 1.3F);
			sphere(vc, pose, c, r * 0.72F, argb(0.35F, 0xFFFFFF), 10, 7, time * 0.05F, 0.0F, 0.04F, time * 1.7F);
		});
		collector.submitCustomGeometry(poseStack, glowType(RING), (pose, vc) -> {
			for (int k = 0; k < 3; k++) {
				float ph = time * (0.09F + k * 0.035F) + k * 2.1F;
				Vector3f axis = new Vector3f(Mth.sin(ph), Mth.cos(ph * 0.7F + k), Mth.sin(ph * 1.3F + 1.0F)).normalize();
				float rr = r * (1.15F + 0.12F * k + 0.08F * Mth.sin(time * 0.5F + k));
				ring(vc, pose, c, axis, rr * 0.82F, rr, argb(0.75F + 0.2F * a, 0xF4FAFF), 28, ph, 0.03F, time);
			}
		});
		collector.submitCustomGeometry(poseStack, glowType(HALO), (pose, vc) -> {
			billboard(vc, pose, c, r * 1.32F, argb(0.85F, 0xFFFFFF), camera, time * 0.05F);
			billboard(vc, pose, c, r * (1.55F + 0.12F * Mth.sin(time * 0.8F)), argb(0.35F * a + 0.1F, 0xDDEEFF), camera, -time * 0.03F);
		});
	}

	/** Repère : position transformée d'un point du PoseStack (utile pour des calculs). */
	public static Vector3f transform(Matrix4f m, float x, float y, float z) {
		return m.transformPosition(new Vector3f(x, y, z));
	}
}
