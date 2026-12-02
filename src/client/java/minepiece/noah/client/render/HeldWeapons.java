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
 * Armes d'hast tenues par un joueur, vues en 3e personne : bisento (même modèle que celui de Barbe Blanche,
 * BisentoLayer) et Mogura (trident de Katakuri), dessinés en grand, accrochés au vrai bras du joueur, à la place du
 * modèle d objet : hampe verticale au repos (elle compense le balancement du bras), embout près du sol ; pendant un
 * coup, elle suit le bras. La vue à la 1re personne garde le modèle d objet (models/item/<arme>.json). ACE est tenu par
 * son modèle d objet (comme les katanas).
 */
public final class HeldWeapons {
	/**
	 * Une arme d'hast : nom (modèle models/entity/<nom>.quads, texture textures/entity/<nom>.png, Haki item/haki/<nom>_koka_N
	 * et entity/haki/<nom>_king_N), hauteur de la prise depuis l'embout (unités Blockbench), échelle, et quart de tour
	 * autour de la hampe (Mogura : les pointes s'ouvrent sur le côté, vues de face).
	 */
	private static final class Pole {
		final String name;
		final float gripY, scale;
		final boolean quarterTurn;
		float[] quads;

		Pole(String name, float gripY, float scale, boolean quarterTurn) {
			this.name = name;
			this.gripY = gripY;
			this.scale = scale;
			this.quarterTurn = quarterTurn;
		}
	}

	private static final Pole BISENTO = new Pole("bisento", BisentoLayer.GRIP_Y, 0.48F, false);
	/** Mogura : environ 2,2 blocs de haut, plus grand que le joueur (comme celui de Katakuri). */
	private static final Pole MOGURA = new Pole("mogura", 20.0F, 0.47F, true);

	// ---- réglages pour la taille d'un joueur (Roger et Barbe Blanche sont plus grands)
	/** Position du poing par rapport à l'épaule (unités du modèle). */
	public static final float HAND_X = -1.0F, HAND_Y = 10.0F;

	private HeldWeapons() {}

	/** true si cet objet est dessiné ici (et non par le rendu vanilla de l'objet en main). */
	public static boolean handles(ItemStack stack) {
		return pole(stack) != null;   // ACE : modèle d objet, tenu comme les katanas (Wado, Kitetsu)
	}

	private static Pole pole(ItemStack stack) {
		return stack.is(ModItems.BISENTO) ? BISENTO : stack.is(ModItems.MOGURA) ? MOGURA : null;
	}

	/**
	 * @param arm     bras qui tient l'arme (pose déjà calculée)
	 * @param left    true pour la main gauche (miroir)
	 * @param attack  avancement du coup (0 au repos)
	 * @param coat    recouvrement de Haki (BusoCoatProperty : -1 aucun, 0..1 Armement, 2 Rois)
	 */
	public static void submit(ItemStack stack, PoseStack poseStack, SubmitNodeCollector collector, int light, ModelPart arm,
			boolean left, float attack, float coat) {
		Pole p = pole(stack);
		if (p != null) {
			draw(p, poseStack, collector, light, arm, left, attack, coat);
		}
	}

	/**
	 * Texture de l'arme tenue : normale, ou recouverte de Haki (mêmes images que le modèle d objet : item/haki/<nom>_koka_N,
	 * choisies par BusoCoatProperty lors de l extraction du rendu), ou imprégnée des Rois (textures/entity/haki, animée ici).
	 */
	private static Identifier texture(Pole p, float coat) {
		float v = coat;
		if (v >= 1.5F) {
			int f = (int) ((net.minecraft.client.Minecraft.getInstance().level == null ? 0 : net.minecraft.client.Minecraft.getInstance().level.getGameTime()) / 2 % 8);
			return MinePiece.id("textures/entity/haki/" + p.name + "_king_" + f + ".png");
		}
		int n = Math.round(v * 12.0F);
		return n >= 1 ? MinePiece.id("textures/item/haki/" + p.name + "_koka_" + Math.min(12, n) + ".png")
				: MinePiece.id("textures/entity/" + p.name + ".png");
	}

	private static void draw(Pole p, PoseStack poseStack, SubmitNodeCollector collector, int light, ModelPart arm, boolean left, float attack,
			float coat) {
		if (p.quads == null) p.quads = AceLayer.loadQuads("/assets/minepiece/models/entity/" + p.name + ".quads");
		float[] q = p.quads;
		if (q.length == 0) return;
		poseStack.pushPose();
		arm.translateAndRotate(poseStack);
		poseStack.translate((left ? -HAND_X : HAND_X) / 16.0F, HAND_Y / 16.0F, 0.0F);
		// Au repos : on annule l'inclinaison du bras pour garder la hampe droite ; pendant un coup, elle suit le bras.
		float upright = 1.0F - Mth.clamp(attack * 4.0F, 0.0F, 1.0F);
		poseStack.rotateDegrees(Axis.XP, -arm.xRot * upright * Mth.RAD_TO_DEG);
		poseStack.rotateDegrees(Axis.YP, -arm.yRot * upright * Mth.RAD_TO_DEG);
		poseStack.rotateDegrees(Axis.ZP, -arm.zRot * upright * Mth.RAD_TO_DEG);
		if (p.quarterTurn) poseStack.rotateDegrees(Axis.YP, 90.0F);
		float s = p.scale / 16.0F, gripY = p.gripY;
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(texture(p, coat)), (pose, vc) -> {
			// même passage Blockbench -> main que BisentoLayer : hampe verticale, tranchant vers l'avant
			for (int i = 0; i < q.length; i += 23) {
				float nx = q[i + 2], ny = -q[i + 1], nz = q[i];
				for (int k = 0; k < 4; k++) {
					int b = i + 3 + k * 5;
					vc.addVertex(pose, q[b + 2] * s, -(q[b + 1] - gripY) * s, q[b] * s)
							.setColor(-1).setUv(q[b + 3], q[b + 4]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
							.setNormal(pose, nx, ny, nz);
				}
			}
		});
		poseStack.popPose();
	}
}
