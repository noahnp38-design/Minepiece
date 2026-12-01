package minepiece.noah.client.soru;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/** Formes et textures du Soru Soru no Mi (homies, flammes, foudre, ondes). */
public final class SoruMesh {
	public static final Identifier WHITE = tex("white");
	public static final Identifier FLAME = tex("flame");
	public static final Identifier GLOW = tex("glow");
	public static final Identifier RING = tex("ring");
	public static final Identifier SCORCH = tex("scorch");
	public static final int FULL_BRIGHT = 0xF000F0;

	private SoruMesh() {}

	private static Identifier tex(String name) {
		return MinePiece.id("textures/fx/soru/" + name + ".png");
	}

	public static RenderType solid() {
		return RenderTypes.entityTranslucent(WHITE);
	}

	public static RenderType glow() {
		return RenderTypes.entityTranslucentEmissive(WHITE);
	}

	public static RenderType glow(Identifier tex) {
		return RenderTypes.entityTranslucentEmissive(tex);
	}

	public static RenderType translucent(Identifier tex) {
		return RenderTypes.entityTranslucent(tex);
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

	static void v(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z, int color, float u, float w, float nx, float ny,
			float nz, int light) {
		vc.addVertex(pose, x, y, z).setColor(color).setUv(u, w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
	}

	static void v(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z, int color, float nx, float ny, float nz, int light) {
		v(vc, pose, x, y, z, color, 0.5F, 0.5F, nx, ny, nz, light);
	}

	/** Billboard texturé (double face) : centre c, demi-axes right et up déjà mis à l'échelle. */
	public static void sprite(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, Vector3f right, Vector3f up, int color) {
		float ax = c.x - right.x - up.x, ay = c.y - right.y - up.y, az = c.z - right.z - up.z;
		float bx = c.x + right.x - up.x, by = c.y + right.y - up.y, bz = c.z + right.z - up.z;
		float cx = c.x + right.x + up.x, cy = c.y + right.y + up.y, cz = c.z + right.z + up.z;
		float dx = c.x - right.x + up.x, dy = c.y - right.y + up.y, dz = c.z - right.z + up.z;
		int l = FULL_BRIGHT;
		v(vc, pose, ax, ay, az, color, 0, 1, 0, 1, 0, l);
		v(vc, pose, bx, by, bz, color, 1, 1, 0, 1, 0, l);
		v(vc, pose, cx, cy, cz, color, 1, 0, 0, 1, 0, l);
		v(vc, pose, dx, dy, dz, color, 0, 0, 0, 1, 0, l);
		v(vc, pose, dx, dy, dz, color, 0, 0, 0, 1, 0, l);
		v(vc, pose, cx, cy, cz, color, 1, 0, 0, 1, 0, l);
		v(vc, pose, bx, by, bz, color, 1, 1, 0, 1, 0, l);
		v(vc, pose, ax, ay, az, color, 0, 1, 0, 1, 0, l);
	}

	/** Axes d'un billboard en c (relatif à la caméra) : upright = reste vertical (flammes). Renvoie {right, up} unitaires. */
	public static Vector3f[] axes(Vector3f c, boolean upright, float roll) {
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
		Vector3f up = upright ? new Vector3f(0, 1, 0) : new Vector3f(f).cross(right).normalize();
		if (roll != 0) {
			float cs = Mth.cos(roll), sn = Mth.sin(roll);
			Vector3f r2 = new Vector3f(right).mul(cs).add(new Vector3f(up).mul(sn));
			Vector3f u2 = new Vector3f(up).mul(cs).sub(new Vector3f(right).mul(sn));
			right = r2;
			up = u2;
		}
		return new Vector3f[] {right, up};
	}

	/** Carré horizontal texturé (double face) centré en c, demi-côté r (ondes au sol, sol brûlé). */
	public static void flat(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float r, int color) {
		int l = FULL_BRIGHT;
		v(vc, pose, c.x - r, c.y, c.z - r, color, 0, 0, 0, 1, 0, l);
		v(vc, pose, c.x - r, c.y, c.z + r, color, 0, 1, 0, 1, 0, l);
		v(vc, pose, c.x + r, c.y, c.z + r, color, 1, 1, 0, 1, 0, l);
		v(vc, pose, c.x + r, c.y, c.z - r, color, 1, 0, 0, 1, 0, l);
		v(vc, pose, c.x + r, c.y, c.z - r, color, 1, 0, 0, -1, 0, l);
		v(vc, pose, c.x + r, c.y, c.z + r, color, 1, 1, 0, -1, 0, l);
		v(vc, pose, c.x - r, c.y, c.z + r, color, 0, 1, 0, -1, 0, l);
		v(vc, pose, c.x - r, c.y, c.z - r, color, 0, 0, 0, -1, 0, l);
	}

	/** Quadrilatère double face, couleur par sommet (texture blanche). */
	public static void quad2(VertexConsumer vc, PoseStack.Pose pose, Vector3f a, Vector3f b, Vector3f c, Vector3f d, int ca, int cb, int cc,
			int cd) {
		int l = FULL_BRIGHT;
		v(vc, pose, a.x, a.y, a.z, ca, 0, 1, 0, l);
		v(vc, pose, b.x, b.y, b.z, cb, 0, 1, 0, l);
		v(vc, pose, c.x, c.y, c.z, cc, 0, 1, 0, l);
		v(vc, pose, d.x, d.y, d.z, cd, 0, 1, 0, l);
		v(vc, pose, d.x, d.y, d.z, cd, 0, -1, 0, l);
		v(vc, pose, c.x, c.y, c.z, cc, 0, -1, 0, l);
		v(vc, pose, b.x, b.y, b.z, cb, 0, -1, 0, l);
		v(vc, pose, a.x, a.y, a.z, ca, 0, -1, 0, l);
	}
}
