package minepiece.noah.client.supa;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import net.fabricmc.fabric.api.client.rendering.v1.ArmorRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.PlayerModelType;
import org.joml.Vector3f;

/**
 * Supa Supa no Mi (style Daz Bones) : ce que le corps du joueur devient pendant les techniques, accroché au vrai bras animé
 * du modèle (3e personne et autres joueurs ; 1re personne via submitFirstPerson) :
 *  - grandes lames plates le long de l'extérieur des avant-bras, qui dépassent du coude et de la main (acier blanc aux
 *    reflets bleus, dos sombre, tranchant clair) ;
 *  - doigts changés en lames (griffes) au bout de la main ;
 *  - Spiral Hollow : lames circulaires dentées autour de l'avant-bras, qui tournent comme des scies, avec un voile de vitesse ;
 *  - Spider : peau d'acier sur tout le corps (SupaSteelModel).
 * Haki de l'Armement : textures noires aux reflets rouges.
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public class SupaLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	private static final Identifier BLADE = MinePiece.id("textures/entity/supa/blade.png");
	private static final Identifier BLADE_HAKI = MinePiece.id("textures/entity/supa/blade_haki.png");
	private static final Identifier STEEL = MinePiece.id("textures/entity/supa/steel.png");
	private static final Identifier STEEL_HAKI = MinePiece.id("textures/entity/supa/steel_haki.png");
	private static final Identifier BLUR = MinePiece.id("textures/fx/supa/slash.png");

	/** Bout de la main et coude, dans le repère du bras (blocs ; +Y vers la main, l'avant du bras vers -Z). */
	private static final float HAND_Y = 10.0F / 16.0F;
	private static final float BLADE_HALF = 0.013F;
	private static final int OUTLINE = 0xFF6A7E98, OUTLINE_HAKI = 0xFF2A0C16;

	/** Profil de la lame d'avant-bras : (écart vers l'extérieur du bras, hauteur le long du bras). */
	private static final float[][] FOREARM = {
			{0.0F, 0.16F}, {0.11F, 0.06F}, {0.25F, 0.28F}, {0.31F, 0.54F}, {0.25F, 0.82F}, {0.05F, 1.08F}, {0.0F, 0.66F}};

	private final SupaSteelModel wide;
	private final SupaSteelModel slim;

	public SupaLayer(AvatarRenderer renderer, EntityRendererProvider.Context context) {
		super(renderer);
		this.wide = new SupaSteelModel(context.bakeLayer(SupaSteelModel.WIDE));
		this.slim = new SupaSteelModel(context.bakeLayer(SupaSteelModel.SLIM));
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
		SupaAnim.View v = state.getData(SupaAnim.KEY);
		if (v == null || state.isInvisible) {
			return;
		}
		boolean isSlim = state.skin != null && state.skin.model() == PlayerModelType.SLIM;
		float steel = v.steel();
		if (steel > 0.01F) {
			int a = Mth.clamp((int) (steel * 225.0F), 0, 255);
			ArmorRenderer.submitTransformCopyingModel(this.getParentModel(), state, isSlim ? slim : wide, steel, true, collector.order(2),
					poseStack, RenderTypes.entityTranslucent(v.haki() > 0.5F ? STEEL_HAKI : STEEL), light, OverlayTexture.NO_OVERLAY,
					a << 24 | 0xFFFFFF, null, state.outlineColor);
		}
		arm(poseStack, collector, this.getParentModel().rightArm, true, isSlim, v, light);
		arm(poseStack, collector, this.getParentModel().leftArm, false, isSlim, v, light);
	}

	/** 1re personne : appelé à la fin du rendu d'une main, dans le repère de la vue ; tout suit le bras affiché. */
	public static void submitFirstPerson(PoseStack poseStack, SubmitNodeCollector collector, int light, ModelPart arm, boolean rightArm) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		SupaAnim.View v = SupaAnim.view(mc.player, partial);
		if (v != null) {
			arm(poseStack, collector, arm, rightArm, mc.player.getSkin().model() == PlayerModelType.SLIM, v, light);
		}
	}

	private static void arm(PoseStack ps, SubmitNodeCollector collector, ModelPart arm, boolean right, boolean slim, SupaAnim.View v, int light) {
		float blades = v.blades(), claws = v.claws(), saws = v.saws();
		if (blades <= 0.01F && claws <= 0.01F && saws <= 0.01F) {
			return;
		}
		boolean haki = v.haki() > 0.5F;
		float side = right ? -1.0F : 1.0F;                       // vers l'extérieur du bras
		float outer = side * (slim ? 2.0F : 3.0F) / 16.0F;       // face extérieure du bras
		float cx = side * (slim ? 0.5F : 1.0F) / 16.0F;           // axe du bras
		float halfW = (slim ? 1.5F : 2.0F) / 16.0F;
		ps.pushPose();
		arm.translateAndRotate(ps);
		collector.submitCustomGeometry(ps, RenderTypes.entityCutout(haki ? BLADE_HAKI : BLADE), (pose, vc) -> {
			int outline = haki ? OUTLINE_HAKI : OUTLINE;
			if (blades > 0.01F) {
				forearmBlade(vc, pose, outer, side, blades, outline, light);
			}
			if (claws > 0.01F) {
				for (int i = 0; i < 4; i++) {
					float x = cx - halfW + halfW * 2.0F * (i + 0.5F) / 4.0F;
					claw(vc, pose, x, i, claws, outline, light);
				}
			}
			if (saws > 0.01F) {
				for (int i = 0; i < 4; i++) {
					float y = 0.26F + i * 0.115F;
					saw(vc, pose, cx, y, (0.25F + 0.03F * (i % 2)) * saws, v.spin() * (i % 2 == 0 ? 1.0F : -1.0F) + i * 0.4F, outline, light);
				}
			}
		});
		if (saws > 0.01F) {
			// voile de vitesse autour de l'avant-bras (comme dans l'anime : un cylindre blanc qui tourbillonne)
			collector.submitCustomGeometry(ps, RenderTypes.entityTranslucentEmissive(BLUR), (pose, vc) ->
					blurCylinder(vc, pose, cx, 0.22F, 0.66F, 0.29F * saws, v.spin(), haki ? 0x30101A : 0xFFFFFF, 0.42F * saws));
		}
		ps.popPose();
	}

	/** Grande lame plate le long de l'avant-bras, dans le plan (axe du bras, extérieur) ; épaisseur selon Z. */
	private static void forearmBlade(VertexConsumer vc, PoseStack.Pose pose, float outer, float side, float ext, int outline, int light) {
		int n = FOREARM.length;
		Vector3f[] f = new Vector3f[n], b = new Vector3f[n];
		float[] us = new float[n], vs = new float[n];
		float cy = 0.42F;
		for (int i = 0; i < n; i++) {
			float a = FOREARM[i][0] * ext;
			float y = cy + (FOREARM[i][1] - cy) * (0.35F + 0.65F * ext);
			f[i] = new Vector3f(outer + side * a, y, BLADE_HALF);
			b[i] = new Vector3f(outer + side * a, y, -BLADE_HALF);
			us[i] = FOREARM[i][0] / 0.31F;
			vs[i] = FOREARM[i][1] / 1.1F;
		}
		Vector3f nz = new Vector3f(0, 0, 1), nzn = new Vector3f(0, 0, -1);
		// deux faces : éventail depuis le point d'attache au milieu (centre du bord attaché)
		Vector3f cf = new Vector3f(outer, cy + (0.41F - cy) * (0.35F + 0.65F * ext), BLADE_HALF), cb = new Vector3f(cf.x, cf.y, -BLADE_HALF);
		float cu = 0.0F, cv = 0.41F / 1.1F;
		for (int i = 0; i < n; i++) {
			int j = (i + 1) % n;
			tri(vc, pose, cf, f[i], f[j], cu, cv, us[i], vs[i], us[j], vs[j], 0xFFFFFFFF, nz, light);
			tri(vc, pose, cb, b[j], b[i], cu, cv, us[j], vs[j], us[i], vs[i], 0xFFFFFFFF, nzn, light);
		}
		// tranche sombre (contour)
		for (int i = 0; i < n; i++) {
			int j = (i + 1) % n;
			Vector3f nrm = new Vector3f(f[j]).sub(f[i]).cross(nz).normalize();
			quad(vc, pose, f[i], b[i], b[j], f[j], 0.05F, 0.5F, 0.05F, 0.5F, outline, nrm, light);
		}
	}

	/** Doigt changé en lame : griffe fine et courbe qui prolonge le doigt (plan Y-Z). */
	private static void claw(VertexConsumer vc, PoseStack.Pose pose, float x, int i, float ext, int outline, int light) {
		float len = (0.30F + 0.05F * (i == 1 || i == 2 ? 1 : 0)) * ext;
		int seg = 4;
		Vector3f n = new Vector3f(1, 0, 0);
		for (int s = 0; s < seg; s++) {
			float k0 = s / (float) seg, k1 = (s + 1) / (float) seg;
			float y0 = HAND_Y - 0.03F + len * k0, y1 = HAND_Y - 0.03F + len * k1;
			float z0 = -0.06F - 0.10F * k0 * k0 * ext, z1 = -0.06F - 0.10F * k1 * k1 * ext;   // se recourbe vers l'avant
			float w0 = 0.035F * (1 - k0), w1 = 0.035F * (1 - k1);
			Vector3f a = new Vector3f(x, y0, z0 - w0), b = new Vector3f(x, y1, z1 - w1), c = new Vector3f(x, y1, z1 + w1), d = new Vector3f(x, y0, z0 + w0);
			quad2(vc, pose, a, b, c, d, 0.9F, k0, 0.9F, k1, 0.3F, k1, 0.3F, k0, 0xFFFFFFFF, n, light);
		}
	}

	/** Lame circulaire dentée autour de l'avant-bras (plan perpendiculaire au bras), tournée de l'angle spin. */
	private static void saw(VertexConsumer vc, PoseStack.Pose pose, float cx, float y, float r, float spin, int outline, int light) {
		int teeth = 14;
		float r0 = 0.15F;
		Vector3f n = new Vector3f(0, 1, 0);
		for (int i = 0; i < teeth; i++) {
			float a0 = spin + i * Mth.TWO_PI / teeth, a1 = spin + (i + 1) * Mth.TWO_PI / teeth;
			Vector3f i0 = p(cx, y, r0, a0), i1 = p(cx, y, r0, a1);
			Vector3f o0 = p(cx, y, r * 0.82F, a0), o1 = p(cx, y, r * 0.82F, a1);
			Vector3f tip = p(cx, y, r * 1.06F, a1 - 0.08F);   // dent inclinée dans le sens de rotation
			quad2(vc, pose, i0, o0, o1, i1, 0.2F, 0.0F, 0.85F, 0.0F, 0.85F, 0.5F, 0.2F, 0.5F, 0xFFFFFFFF, n, light);
			quad2(vc, pose, o0, tip, o1, o1, 0.85F, 0.1F, 1.0F, 0.2F, 0.85F, 0.3F, 0.85F, 0.3F, 0xFFFFFFFF, n, light);
			if (i % 2 == 0) {
				// liseré sombre du bord intérieur
				Vector3f m0 = p(cx, y, r0 + 0.012F, a0), m1 = p(cx, y, r0 + 0.012F, a1);
				quad2(vc, pose, i0, m0, m1, i1, 0.05F, 0.5F, 0.05F, 0.5F, 0.05F, 0.5F, 0.05F, 0.5F, outline, n, light);
			}
		}
	}

	private static Vector3f p(float cx, float y, float r, float a) {
		return new Vector3f(cx + Mth.cos(a) * r, y, Mth.sin(a) * r);
	}

	/** Cylindre translucide (voile de vitesse) autour de l'axe du bras, de y0 à y1. */
	private static void blurCylinder(VertexConsumer vc, PoseStack.Pose pose, float cx, float y0, float y1, float r, float spin, int rgb, float alpha) {
		int seg = 12;
		int c = Mth.clamp((int) (alpha * 255), 0, 255) << 24 | rgb;
		for (int i = 0; i < seg; i++) {
			float a0 = spin * 0.3F + i * Mth.TWO_PI / seg, a1 = spin * 0.3F + (i + 1) * Mth.TWO_PI / seg;
			Vector3f b0 = p(cx, y0, r, a0), b1 = p(cx, y0, r, a1), t0 = p(cx, y1, r, a0), t1 = p(cx, y1, r, a1);
			Vector3f n = new Vector3f(Mth.cos((a0 + a1) * 0.5F), 0, Mth.sin((a0 + a1) * 0.5F));
			// v de la texture en travers des bandes : stries claires qui tournent
			quad2(vc, pose, b0, t0, t1, b1, 0.0F, 0.15F, 1.0F, 0.15F, 1.0F, 0.85F, 0.0F, 0.85F, c, n, 0xF000F0);
		}
	}

	// ------------------------------------------------------------------ primitives

	private static void tri(VertexConsumer vc, PoseStack.Pose pose, Vector3f a, Vector3f b, Vector3f c, float ua, float va, float ub, float vb,
			float uc, float vcv, int color, Vector3f n, int light) {
		vtx(vc, pose, a, color, ua, va, n, light);
		vtx(vc, pose, b, color, ub, vb, n, light);
		vtx(vc, pose, c, color, uc, vcv, n, light);
		vtx(vc, pose, c, color, uc, vcv, n, light);
	}

	private static void quad(VertexConsumer vc, PoseStack.Pose pose, Vector3f a, Vector3f b, Vector3f c, Vector3f d, float u0, float v0,
			float u1, float v1, int color, Vector3f n, int light) {
		vtx(vc, pose, a, color, u0, v0, n, light);
		vtx(vc, pose, b, color, u1, v0, n, light);
		vtx(vc, pose, c, color, u1, v1, n, light);
		vtx(vc, pose, d, color, u0, v1, n, light);
	}

	/** Quadrilatère avec coordonnées de texture par sommet. */
	private static void quad2(VertexConsumer vc, PoseStack.Pose pose, Vector3f a, Vector3f b, Vector3f c, Vector3f d, float ua, float va,
			float ub, float vb, float uc, float vcv, float ud, float vd, int color, Vector3f n, int light) {
		vtx(vc, pose, a, color, ua, va, n, light);
		vtx(vc, pose, b, color, ub, vb, n, light);
		vtx(vc, pose, c, color, uc, vcv, n, light);
		vtx(vc, pose, d, color, ud, vd, n, light);
	}

	private static void vtx(VertexConsumer vc, PoseStack.Pose pose, Vector3f p, int color, float u, float v, Vector3f n, int light) {
		vc.addVertex(pose, p.x, p.y, p.z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
				.setNormal(pose, n.x, n.y, n.z);
	}
}
