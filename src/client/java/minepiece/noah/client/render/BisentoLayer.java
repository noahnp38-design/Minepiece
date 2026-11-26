package minepiece.noah.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import minepiece.noah.MinePiece;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * Le bisento de Barbe Blanche dans sa main droite. Modèle Blockbench (format libre) converti par tools/MakeAce.java
 * en bisento.quads, dessiné tel quel. Au repos la hampe reste verticale (elle compense le balancement du bras), le
 * pommeau près du sol ; pendant un coup elle suit le bras. Le placement se règle avec HOLD_* (repris par les aperçus
 * de tools/MakeWhitebeard.java).
 */
public class BisentoLayer extends RenderLayer<WhitebeardRenderer.State, WhitebeardRenderer.Model> {
	private static final Identifier TEXTURE = MinePiece.id("textures/entity/bisento.png");
	private static final String QUADS = "/assets/minepiece/models/entity/bisento.quads";

	/** Échelle du modèle Blockbench (65 unités de haut) : environ 1,4 fois sa taille. */
	public static final float SCALE = 0.7F;
	/** Point de prise sur la hampe, en unités Blockbench (le pommeau est en y = 0, la hampe monte jusqu'à 42). */
	public static final float GRIP_Y = 18.0F;
	/** Position du poing par rapport à l'épaule (unités du modèle). */
	public static final float HAND_X = -1.0F, HAND_Y = 9.0F;

	private static float[] quads;

	public BisentoLayer(RenderLayerParent<WhitebeardRenderer.State, WhitebeardRenderer.Model> parent) {
		super(parent);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, WhitebeardRenderer.State state, float yRot, float xRot) {
		if (quads == null) quads = AceLayer.loadQuads(QUADS);
		float[] q = quads;
		if (q.length == 0) return;
		var arm = this.getParentModel().rightArm();
		poseStack.pushPose();
		arm.translateAndRotate(poseStack);
		poseStack.translate(HAND_X / 16.0F, HAND_Y / 16.0F, 0.0F);
		// Au repos : on annule l'inclinaison du bras pour garder la hampe droite ; pendant un coup, elle suit le bras.
		float upright = 1.0F - Mth.clamp(state.attack * 4.0F, 0.0F, 1.0F);
		// (inverse de la rotation ZYX du bras : X, puis Y, puis Z)
		poseStack.rotateDegrees(Axis.XP, -arm.xRot * upright * Mth.RAD_TO_DEG);
		poseStack.rotateDegrees(Axis.YP, -arm.yRot * upright * Mth.RAD_TO_DEG);
		poseStack.rotateDegrees(Axis.ZP, -arm.zRot * upright * Mth.RAD_TO_DEG);
		float s = SCALE / 16.0F;
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(TEXTURE), (pose, vc) -> {
			// Blockbench (hampe vers +y, tranchant vers -x) -> main (y bas, tranchant vers l'avant, dans le sens de la marche) : (x, y, z) -> (z, -y, x)
			for (int i = 0; i < q.length; i += 23) {
				float nx = q[i + 2], ny = -q[i + 1], nz = q[i];
				for (int k = 0; k < 4; k++) {
					int b = i + 3 + k * 5;
					vc.addVertex(pose, q[b + 2] * s, -(q[b + 1] - GRIP_Y) * s, q[b] * s)
							.setColor(-1)
							.setUv(q[b + 3], q[b + 4])
							.setOverlay(OverlayTexture.NO_OVERLAY)
							.setLight(light)
							.setNormal(pose, nx, ny, nz);
				}
			}
		});
		poseStack.popPose();
	}
}
