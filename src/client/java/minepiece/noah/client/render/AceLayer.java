package minepiece.noah.client.render;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import minepiece.noah.MinePiece;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

/**
 * ACE, le sabre de Gol D. Roger, dans sa main droite. Le modèle vient de Blockbench (format libre : rotations
 * quelconques, UV par face) et est converti par tools/MakeAce.java en une liste de faces texturées (ace.quads),
 * dessinées telles quelles. Le placement se règle ici : HOLD_* (aussi utilisés par les aperçus de tools/MakeRoger.java).
 */
public class AceLayer extends RenderLayer<RogerRenderer.State, RogerRenderer.Model> {
	private static final Identifier TEXTURE = MinePiece.id("textures/entity/ace.png");
	private static final String QUADS = "/assets/minepiece/models/entity/ace.quads";

	/** Échelle du modèle Blockbench (74 unités de long) : environ 1,7 bloc une fois dans la main. */
	public static final float SCALE = 0.36F;
	/** Point de prise dans le modèle Blockbench (milieu de la poignée). */
	public static final float GRIP_X = -6.0F, GRIP_Y = -0.55F;
	/** Position du poing par rapport à l'épaule (unités du modèle) et inclinaison de la lame vers le haut. */
	public static final float HAND_X = -1.0F, HAND_Y = 9.0F, TILT = -0.25F;

	private static float[] quads;

	public AceLayer(RenderLayerParent<RogerRenderer.State, RogerRenderer.Model> parent) {
		super(parent);
	}

	private static float[] quads() {
		if (quads == null) quads = loadQuads(QUADS);
		return quads;
	}

	/**
	 * Lit un fichier .quads produit par tools/MakeAce.java (aussi utilisé par BisentoLayer).
	 * Faces : normale (3) puis 4 sommets (x, y, z, u, v), coordonnées Blockbench. Tableau vide en cas d'erreur.
	 */
	static float[] loadQuads(String path) {
		try (InputStream in = AceLayer.class.getResourceAsStream(path)) {
			if (in == null) throw new IOException("introuvable : " + path);
			DataInputStream data = new DataInputStream(new java.io.BufferedInputStream(in));
			int n = data.readInt();
			float[] q = new float[n * 23];
			for (int i = 0; i < q.length; i++) q[i] = data.readFloat();
			return q;
		} catch (IOException e) {
			MinePiece.LOGGER.error("Arme tenue : impossible de charger " + path, e);
			return new float[0];
		}
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, RogerRenderer.State state, float yRot, float xRot) {
		float[] q = quads();
		if (q.length == 0) return;
		poseStack.pushPose();
		this.getParentModel().rightArm().translateAndRotate(poseStack);
		poseStack.translate(HAND_X / 16.0F, HAND_Y / 16.0F, 0.0F);
		poseStack.rotateDegrees(Axis.XP, TILT * net.minecraft.util.Mth.RAD_TO_DEG);
		float s = SCALE / 16.0F;
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(TEXTURE), (pose, vc) -> {
			// Blockbench (y haut, lame vers +x) -> main (y bas, lame vers l'avant -z) : (x, y, z) -> (-z, -y, -x)
			for (int i = 0; i < q.length; i += 23) {
				float nx = -q[i + 2], ny = -q[i + 1], nz = -q[i];
				for (int k = 0; k < 4; k++) {
					int b = i + 3 + k * 5;
					vc.addVertex(pose, -q[b + 2] * s, -(q[b + 1] - GRIP_Y) * s, -(q[b] - GRIP_X) * s)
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
