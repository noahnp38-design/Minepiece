package minepiece.noah.client.sword.tech;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import minepiece.noah.client.gura.GuraMesh;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Une image d'effets d'épéiste : les formes sont rangées par texture puis soumises en une fois chacune (RenderTypes.eyes :
 * translucide, pleine lumière, sans écriture de profondeur ; l'intensité passe par l'alpha). Coordonnées relatives à la
 * caméra. Les éclats de terrain (vraies textures de blocs) sont soumis à part, opaques.
 */
final class FxDraw {
	static final Identifier SLASH = tex("slash"), BLADE = tex("blade"), TRAIL = tex("trail"), STREAK = tex("streak"), RING = tex("ring"),
			DUST = tex("dust"), FLAME = tex("flame"), GLOW = tex("glow"), CRACK = GuraMesh.GROUND_CRACK;
	/** Ordre de soumission : fumées et fissures d'abord, traits vifs ensuite. */
	private static final Identifier[] ORDER = {CRACK, DUST, RING, FLAME, SLASH, BLADE, TRAIL, STREAK, GLOW};
	static final int FULL = 0xF000F0;

	interface Geo {
		void emit(PoseStack.Pose pose, VertexConsumer vc);
	}

	final Vec3 cam;
	final Quaternionf camRot;
	final double now;
	final float partial;
	private final Map<Identifier, List<Geo>> eyes = new LinkedHashMap<>();
	private final List<Geo> blocks = new ArrayList<>();

	FxDraw(Vec3 cam, Quaternionf camRot, double now, float partial) {
		this.cam = cam;
		this.camRot = camRot;
		this.now = now;
		this.partial = partial;
		for (Identifier t : ORDER) this.eyes.put(t, new ArrayList<>());
	}

	static Identifier tex(String name) {
		return MinePiece.id("textures/fx/sword/" + name + ".png");
	}

	static Identifier spirit(String animal) {
		return tex("spirit_" + animal);
	}

	void add(Identifier tex, Geo g) {
		this.eyes.computeIfAbsent(tex, k -> new ArrayList<>()).add(g);
	}

	void block(Geo g) {
		this.blocks.add(g);
	}

	void flush(SubmitNodeCollector col, PoseStack ps) {
		if (!this.blocks.isEmpty()) {
			List<Geo> list = this.blocks;
			col.submitCustomGeometry(ps, GuraMesh.blockType(), (pose, vc) -> {
				for (Geo g : list) g.emit(pose, vc);
			});
		}
		for (Map.Entry<Identifier, List<Geo>> e : this.eyes.entrySet()) {
			List<Geo> list = e.getValue();
			if (list.isEmpty()) continue;
			col.submitCustomGeometry(ps, RenderTypes.eyes(e.getKey()), (pose, vc) -> {
				for (Geo g : list) g.emit(pose, vc);
			});
		}
	}

	Vector3f rel(Vec3 p) {
		return new Vector3f((float) (p.x - this.cam.x), (float) (p.y - this.cam.y), (float) (p.z - this.cam.z));
	}

	// ------------------------------------------------------------------ sommets et formes

	static int argb(float a, int rgb) {
		int al = Mth.clamp((int) (a * 255.0F), 0, 255);
		return al << 24 | (rgb & 0xFFFFFF);
	}

	static int mix(int a, int b, float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		int r = (int) Mth.lerp(k, a >> 16 & 255, b >> 16 & 255), g = (int) Mth.lerp(k, a >> 8 & 255, b >> 8 & 255),
				bl = (int) Mth.lerp(k, a & 255, b & 255);
		return r << 16 | g << 8 | bl;
	}

	static void vtx(VertexConsumer vc, PoseStack.Pose pose, Vector3f p, int color, float u, float v) {
		vc.addVertex(pose, p.x, p.y, p.z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL)
				.setNormal(pose, 0.0F, 1.0F, 0.0F);
	}

	/** Quadrilatère a b c d ; a = (u0, v0), b = (u1, v0), c = (u1, v1), d = (u0, v1). */
	static void quad(VertexConsumer vc, PoseStack.Pose pose, Vector3f a, Vector3f b, Vector3f c, Vector3f d, int ca, int cb, int cc, int cd,
			float u0, float v0, float u1, float v1) {
		vtx(vc, pose, a, ca, u0, v0);
		vtx(vc, pose, b, cb, u1, v0);
		vtx(vc, pose, c, cc, u1, v1);
		vtx(vc, pose, d, cd, u0, v1);
	}

	/** Carré face caméra de demi-côté half, tourné de roll, partie (u0 v0 u1 v1) de la texture. */
	void billboard(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float half, int color, float roll, float u0, float v0, float u1, float v1) {
		float cr = Mth.cos(roll) * half, sr = Mth.sin(roll) * half;
		Vector3f right = new Vector3f(cr, sr, 0).rotate(this.camRot), up = new Vector3f(-sr, cr, 0).rotate(this.camRot);
		Vector3f a = new Vector3f(c).sub(right).sub(up), b = new Vector3f(c).add(right).sub(up), d = new Vector3f(c).add(right).add(up),
				e = new Vector3f(c).sub(right).add(up);
		quad(vc, pose, a, b, d, e, color, color, color, color, u0, v1, u1, v0);
	}

	/** Ruban face caméra de a à b (largeurs wa, wb), texture u de ua à ub, v de 0 à 1 en travers (ou v0..v1). */
	static void line(VertexConsumer vc, PoseStack.Pose pose, Vector3f a, Vector3f b, float wa, float wb, int ca, int cb, float ua, float ub,
			float v0, float v1) {
		Vector3f d = new Vector3f(b).sub(a);
		Vector3f mid = new Vector3f(a).add(b).mul(0.5F);
		Vector3f side = d.cross(mid, new Vector3f());
		if (side.lengthSquared() < 1e-9F) return;
		side.normalize();
		Vector3f sa = new Vector3f(side).mul(wa * 0.5F), sb = new Vector3f(side).mul(wb * 0.5F);
		quad(vc, pose, new Vector3f(a).sub(sa), new Vector3f(b).sub(sb), new Vector3f(b).add(sb), new Vector3f(a).add(sa), ca, cb, cb, ca,
				ua, v0, ub, v1);
	}

	/** Polyligne face caméra (traînée d'une pointe, corps du dragon) : largeur et couleur par point ; u de uA à uB le long. */
	static void polyline(VertexConsumer vc, PoseStack.Pose pose, List<Vector3f> pts, float[] widths, int[] colors, float uA, float uB, float v0,
			float v1) {
		int n = pts.size();
		if (n < 2) return;
		Vector3f[] sides = new Vector3f[n];
		for (int i = 0; i < n; i++) {
			Vector3f d = new Vector3f(pts.get(Math.min(n - 1, i + 1))).sub(pts.get(Math.max(0, i - 1)));
			Vector3f s = d.cross(pts.get(i), new Vector3f());
			sides[i] = s.lengthSquared() < 1e-9F ? new Vector3f(0, 1, 0) : s.normalize();
		}
		for (int i = 0; i < n - 1; i++) {
			Vector3f a = pts.get(i), b = pts.get(i + 1);
			Vector3f sa = new Vector3f(sides[i]).mul(widths[i] * 0.5F), sb = new Vector3f(sides[i + 1]).mul(widths[i + 1] * 0.5F);
			float ua = Mth.lerp(i / (float) (n - 1), uA, uB), ub = Mth.lerp((i + 1) / (float) (n - 1), uA, uB);
			quad(vc, pose, new Vector3f(a).sub(sa), new Vector3f(b).sub(sb), new Vector3f(b).add(sb), new Vector3f(a).add(sa),
					colors[i], colors[i + 1], colors[i + 1], colors[i], ua, v0, ub, v1);
		}
	}

	/** Image f (0..3) d'une texture de 4 images empilées : v0, v1. */
	static float[] frame(int f) {
		f = Math.floorMod(f, 4);
		return new float[] {f / 4.0F + 0.004F, (f + 1) / 4.0F - 0.004F};
	}

	/** Case k (0..3) d'une texture 2 x 2 : u0, v0, u1, v1. */
	static float[] cell(int k) {
		k = Math.floorMod(k, 4);
		float u = (k % 2) * 0.5F, v = (k / 2) * 0.5F;
		return new float[] {u + 0.004F, v + 0.004F, u + 0.496F, v + 0.496F};
	}

	static float sm(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}
}
