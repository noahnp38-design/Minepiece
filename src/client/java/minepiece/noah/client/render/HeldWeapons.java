package minepiece.noah.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import minepiece.noah.MinePiece;
import minepiece.noah.item.ModItems;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/**
 * Bisento tenu par un joueur, vu en 3e personne : on dessine le même modèle que celui de Barbe Blanche (BisentoLayer),
 * accroché au vrai bras du joueur, à la place du modèle d objet : hampe verticale au repos (elle compense le
 * balancement du bras), pommeau près du sol ; pendant un coup, elle suit le bras. La vue à la 1re personne garde le
 * modèle d objet (models/item/bisento.json). ACE est tenu par son modèle d objet (comme les katanas).
 */
public final class HeldWeapons {
	private static final Identifier BISENTO_TEXTURE = MinePiece.id("textures/entity/bisento.png");
	private static float[] bisentoQuads;

	// ---- réglages pour la taille d'un joueur (Roger et Barbe Blanche sont plus grands)
	/** Bisento : environ 1,95 bloc de haut (plus grand que le joueur, comme celui de Barbe Blanche), pommeau au ras du sol. */
	public static final float BISENTO_SCALE = 0.48F;
	/** Position du poing par rapport à l'épaule (unités du modèle). */
	public static final float HAND_X = -1.0F, HAND_Y = 10.0F;

	private HeldWeapons() {}

	/** true si cet objet est dessiné ici (et non par le rendu vanilla de l'objet en main). */
	public static boolean handles(ItemStack stack) {
		return stack.is(ModItems.BISENTO);   // ACE : modèle d objet, tenu comme les katanas (Wado, Kitetsu)
	}

	/**
	 * @param arm     bras qui tient l'arme (pose déjà calculée)
	 * @param left    true pour la main gauche (miroir)
	 * @param attack  avancement du coup (0 au repos)
	 * @param coat    recouvrement de Haki (BusoCoatProperty : -1 aucun, 0..1 Armement, 2 Rois)
	 */
	public static void submit(ItemStack stack, PoseStack poseStack, SubmitNodeCollector collector, int light, ModelPart arm,
			boolean left, float attack, float coat) {
		if (stack.is(ModItems.BISENTO)) {
			bisento(stack, poseStack, collector, light, arm, left, attack, coat);
		}
	}

	/**
	 * Texture du bisento tenu : normale, ou recouverte de Haki (mêmes images que le modèle d objet : item/haki/bisento_koka_N,
	 * choisies par BusoCoatProperty lors de l extraction du rendu), ou imprégnée des Rois (textures/entity/haki, animée ici).
	 */
	private static Identifier bisentoTexture(ItemStack stack, float coat) {
		float v = coat;
		if (v >= 1.5F) {
			int f = (int) ((net.minecraft.client.Minecraft.getInstance().level == null ? 0 : net.minecraft.client.Minecraft.getInstance().level.getGameTime()) / 2 % 8);
			return MinePiece.id("textures/entity/haki/bisento_king_" + f + ".png");
		}
		int n = Math.round(v * 12.0F);
		return n >= 1 ? MinePiece.id("textures/item/haki/bisento_koka_" + Math.min(12, n) + ".png") : BISENTO_TEXTURE;
	}

	private static void bisento(ItemStack stack, PoseStack poseStack, SubmitNodeCollector collector, int light, ModelPart arm, boolean left, float attack,
			float coat) {
		if (bisentoQuads == null) bisentoQuads = AceLayer.loadQuads("/assets/minepiece/models/entity/bisento.quads");
		float[] q = bisentoQuads;
		if (q.length == 0) return;
		poseStack.pushPose();
		arm.translateAndRotate(poseStack);
		poseStack.translate((left ? -HAND_X : HAND_X) / 16.0F, HAND_Y / 16.0F, 0.0F);
		// Au repos : on annule l'inclinaison du bras pour garder la hampe droite ; pendant un coup, elle suit le bras.
		float upright = 1.0F - Mth.clamp(attack * 4.0F, 0.0F, 1.0F);
		poseStack.rotateDegrees(Axis.XP, -arm.xRot * upright * Mth.RAD_TO_DEG);
		poseStack.rotateDegrees(Axis.YP, -arm.yRot * upright * Mth.RAD_TO_DEG);
		poseStack.rotateDegrees(Axis.ZP, -arm.zRot * upright * Mth.RAD_TO_DEG);
		float s = BISENTO_SCALE / 16.0F;
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(bisentoTexture(stack, coat)), (pose, vc) -> {
			// même passage Blockbench -> main que BisentoLayer : hampe verticale, tranchant vers l'avant
			for (int i = 0; i < q.length; i += 23) {
				float nx = q[i + 2], ny = -q[i + 1], nz = q[i];
				for (int k = 0; k < 4; k++) {
					int b = i + 3 + k * 5;
					vc.addVertex(pose, q[b + 2] * s, -(q[b + 1] - BisentoLayer.GRIP_Y) * s, q[b] * s)
							.setColor(-1).setUv(q[b + 3], q[b + 4]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
							.setNormal(pose, nx, ny, nz);
				}
			}
		});
		poseStack.popPose();
	}
}
