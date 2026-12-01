package minepiece.noah.client.supa;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import minepiece.noah.ability.supa.SupaShapes;
import minepiece.noah.client.WadoShake;
import minepiece.noah.network.SupaFxPayload;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Traits de coupe du Supa Supa no Mi (style anime) : des lignes droites, fines et éclatantes qui jaillissent en un instant,
 * restent une fraction de seconde puis s'effacent. Cœur blanc (noir avec le Haki) et halo bleu (rouge avec le Haki).
 *  - Sparkling Daisy : coupes en éventail depuis le lanceur, l'une après l'autre ;
 *  - Atomic Spar : grand X puis quadrillage dans toute la zone devant le lanceur.
 * Les formes viennent de SupaShapes (mêmes calculs que le serveur, même graine).
 */
public final class SupaFx {
	private static final Identifier SLASH = MinePiece.id("textures/fx/supa/slash.png");
	private static final int FULL_BRIGHT = 0xF000F0;
	private static final int MAX_SLASHES = 240;

	/** Un trait : de a à b, apparaît à delay (ticks après born), grandit en 1,5 tick, tient hold, s'efface en fade. */
	private record Slash(Vec3 a, Vec3 b, long born, float delay, float hold, float fade, float width, boolean haki) {
		float life() {
			return delay + 1.5F + hold + fade;
		}
	}

	private static final List<Slash> SLASHES = new ArrayList<>();

	private SupaFx() {}

	public static void receive(SupaFxPayload p) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		long now = level.getGameTime();
		boolean haki = (p.flags() & SupaFxPayload.HAKI) != 0;
		Vec3 origin = new Vec3(p.x(), p.y(), p.z());
		Vec3 dir = new Vec3(p.dx(), 0, p.dz()).normalize();
		switch (p.kind()) {
			case SupaFxPayload.DAISY -> {
				List<Vec3[]> lines = SupaShapes.daisy(origin, dir, p.a(), p.seed());
				int[] order = {4, 3, 5, 2, 6, 1, 7, 0, 8};   // du centre vers les bords
				for (int k = 0; k < order.length && order[k] < lines.size(); k++) {
					Vec3[] l = lines.get(order[k]);
					add(new Slash(l[0], l[1], now, k * 0.6F, 5.0F, 7.0F, 0.13F, haki));
				}
				shake(mc, origin, 5, 2);
			}
			case SupaFxPayload.SPAR -> {
				List<Vec3[]> lines = SupaShapes.spar(origin, dir, p.a(), p.b(), p.seed());
				for (int i = 0; i < lines.size(); i++) {
					Vec3[] l = lines.get(i);
					boolean bigX = i % 6 < 2 && i < 18;   // les deux diagonales de chaque plan
					float delay = bigX ? (i / 6) * 0.7F : 1.5F + (i % 7) * 0.35F;
					add(new Slash(l[0], l[1], now, delay, bigX ? 7.0F : 5.0F, 8.0F, bigX ? 0.18F : 0.1F, haki));
				}
				shake(mc, origin, 8, 3);
			}
			default -> {}
		}
	}

	private static void add(Slash s) {
		if (SLASHES.size() >= MAX_SLASHES) {
			SLASHES.remove(0);
		}
		SLASHES.add(s);
	}

	private static void shake(Minecraft mc, Vec3 at, int ticks, int strength) {
		if (mc.player != null && mc.player.position().distanceTo(at) < 24.0) {
			WadoShake.start(ticks, strength);
		}
	}

	public static void tick(Minecraft mc) {
		if (mc.level == null) {
			SLASHES.clear();
			return;
		}
		long now = mc.level.getGameTime();
		SLASHES.removeIf(s -> now - s.born > s.life() + 1);
	}

	public static void clear() {
		SLASHES.clear();
	}

	public static void render(LevelRenderContext ctx) {
		if (SLASHES.isEmpty()) {
			return;
		}
		var ls = ctx.levelState();
		double now = ls.gameTime + ls.worldPartialTicks;
		Vec3 cam = ls.cameraRenderState.pos;
		List<float[]> cores = new ArrayList<>();
		List<float[]> glows = new ArrayList<>();
		for (Slash s : SLASHES) {
			float t = (float) (now - s.born) - s.delay;
			if (t < 0 || t > s.life() - s.delay) {
				continue;
			}
			float grow = sm(t / 1.5F);
			float alpha = 1.0F - sm((t - 1.5F - s.hold) / s.fade);
			if (alpha <= 0.01F) {
				continue;
			}
			Vec3 head = s.a.add(s.b.subtract(s.a).scale(grow));
			Vector3f a = rel(s.a, cam), b = rel(head, cam);
			// juste après le coup : trait plus épais et plus vif, puis il s'affine
			float w = s.width * (1.0F + 0.8F * (1.0F - sm((t - 1.0F) / 3.0F)));
			int core = s.haki ? 0x0C080E : 0xFFFFFF;
			int glow = s.haki ? 0xD0203C : 0x7CC4FF;
			cores.add(new float[] {a.x, a.y, a.z, b.x, b.y, b.z, w, alpha, core});
			glows.add(new float[] {a.x, a.y, a.z, b.x, b.y, b.z, w * 5.0F, alpha * 0.55F, glow});
			glows.add(new float[] {a.x, a.y, a.z, b.x, b.y, b.z, w * 2.2F, alpha * 0.8F, glow});
		}
		if (cores.isEmpty()) {
			return;
		}
		PoseStack ps = ctx.poseStack();
		// halo additif (bleu / rouge), puis le cœur net par-dessus
		ctx.submitNodeCollector().submitCustomGeometry(ps, RenderTypes.entityTranslucentEmissive(SLASH), (pose, vc) -> {
			for (float[] g : glows) {
				ribbon(vc, pose, g);
			}
			for (float[] c : cores) {
				ribbon(vc, pose, c);
			}
		});
	}

	/** Ruban face caméra de a à b : {ax, ay, az, bx, by, bz, largeur, opacité, couleur}. */
	private static void ribbon(VertexConsumer vc, PoseStack.Pose pose, float[] r) {
		Vector3f a = new Vector3f(r[0], r[1], r[2]), b = new Vector3f(r[3], r[4], r[5]);
		Vector3f d = new Vector3f(b).sub(a);
		Vector3f mid = new Vector3f(a).add(b).mul(0.5F);
		Vector3f side = new Vector3f(d).cross(mid);
		if (side.lengthSquared() < 1.0E-10F || d.lengthSquared() < 1.0E-6F) {
			return;
		}
		side.normalize().mul(r[6] * 0.5F);
		int rgb = (int) r[8];
		int c = Mth.clamp((int) (r[7] * 255.0F), 0, 255) << 24 | (rgb & 0xFFFFFF);
		// pointes effilées : les deux bouts sont à demi-largeur nulle (losange très allongé)
		Vector3f q1 = new Vector3f(a).lerp(b, 0.15F), q2 = new Vector3f(a).lerp(b, 0.85F);
		Vector3f[] mid3 = {a, q1, q2, b};
		Vector3f[] top = {a, new Vector3f(q1).add(side), new Vector3f(q2).add(side), b};
		Vector3f[] bot = {a, new Vector3f(q1).sub(side), new Vector3f(q2).sub(side), b};
		for (int i = 0; i < 3; i++) {
			// deux moitiés (axe -> bord) : la texture est opaque au centre (v = 0,5) et transparente au bord (v = 0 ou 1)
			half(vc, pose, mid3[i], mid3[i + 1], top[i + 1], top[i], 0.0F, c);
			half(vc, pose, mid3[i], mid3[i + 1], bot[i + 1], bot[i], 1.0F, c);
		}
	}

	/** Moitié de ruban, visible des deux côtés : (a, b) sur l'axe (v = 0,5), (c, d) sur le bord (v = edgeV). */
	private static void half(VertexConsumer vc, PoseStack.Pose pose, Vector3f a, Vector3f b, Vector3f c, Vector3f d, float edgeV, int color) {
		v(vc, pose, a, color, 0.0F, 0.5F);
		v(vc, pose, b, color, 1.0F, 0.5F);
		v(vc, pose, c, color, 1.0F, edgeV);
		v(vc, pose, d, color, 0.0F, edgeV);
		v(vc, pose, d, color, 0.0F, edgeV);
		v(vc, pose, c, color, 1.0F, edgeV);
		v(vc, pose, b, color, 1.0F, 0.5F);
		v(vc, pose, a, color, 0.0F, 0.5F);
	}

	private static void v(VertexConsumer vc, PoseStack.Pose pose, Vector3f p, int color, float u, float w) {
		vc.addVertex(pose, p.x, p.y, p.z).setColor(color).setUv(u, w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT)
				.setNormal(pose, 0.0F, 1.0F, 0.0F);
	}

	private static Vector3f rel(Vec3 w, Vec3 cam) {
		return new Vector3f((float) (w.x - cam.x), (float) (w.y - cam.y), (float) (w.z - cam.z));
	}

	private static float sm(float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		return k * k * (3.0F - 2.0F * k);
	}
}
