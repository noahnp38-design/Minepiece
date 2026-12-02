package minepiece.noah.client.bara;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import minepiece.noah.ability.bara.BaraState;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;

/**
 * Bara Bara no Mi, vue à la 1re personne : pendant le Poing fusée, le bras détaché (et l'arme tenue dans cette main) est
 * dessiné dans le monde, là où il vole — sinon le joueur ne verrait que l'hélice, puisque son propre corps n'est pas
 * dessiné en 1re personne. Même skin que le joueur (durci par le Haki de l'Armement s'il est actif), même position et même
 * orientation que le bras du modèle en 3e personne (BaraAnim), objet tenu placé comme par la couche vanilla des objets en
 * main. Un modèle de joueur privé est utilisé : le modèle partagé du rendu n'est jamais modifié.
 */
final class BaraArmView {
	private static PlayerModel wide;
	private static PlayerModel slim;
	private static final ItemStackRenderState ITEM = new ItemStackRenderState();

	private BaraArmView() {}

	private static PlayerModel model(boolean isSlim) {
		Minecraft mc = Minecraft.getInstance();
		if (isSlim) {
			if (slim == null) slim = new PlayerModel(mc.getEntityModels().bakeLayer(ModelLayers.PLAYER_SLIM), true);
			return slim;
		}
		if (wide == null) wide = new PlayerModel(mc.getEntityModels().bakeLayer(ModelLayers.PLAYER), false);
		return wide;
	}

	static void submit(LevelRenderContext ctx, Player p, BaraState s, BaraAnim.View v, BaraAnim.Pose pose, Vec3 feet, float body, float partial) {
		float t = v.t();
		// le bras de la vue 1re personne a glissé hors de l'écran : on dessine le bras en vol jusqu'à son retour
		if (t < BaraState.ROCKET_LAUNCH || t > BaraState.ROCKET_REACH + 4 || !(p instanceof AbstractClientPlayer cp)) return;
		Minecraft mc = Minecraft.getInstance();
		boolean isSlim = cp.getSkin().model() == PlayerModelType.SLIM;
		PlayerModel m = model(isSlim);
		ModelPart arm = m.rightArm;
		Vec3 piv = pose.pivot(BaraAnim.RARM);
		arm.x = (float) piv.x;
		arm.y = (float) piv.y + (isSlim ? 0.5F : 0.0F);
		arm.z = (float) piv.z;
		arm.xRot = pose.setRot[BaraAnim.RARM] ? pose.abs[BaraAnim.RARM][0] : -1.5F;
		arm.yRot = pose.setRot[BaraAnim.RARM] ? pose.abs[BaraAnim.RARM][1] : 0.0F;
		arm.zRot = 0.0F;
		arm.visible = true;
		m.rightSleeve.visible = cp.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE);

		Vec3 fist = feet.add(BaraAnim.toWorld(BaraAnim.tip(pose, BaraAnim.RARM), body));
		int light = light(mc, fist);
		Identifier skin = minepiece.noah.client.haki.buso.BusoVisual.texture(cp, cp.getSkin(), partial);
		if (skin == null) skin = cp.getSkin().body().texturePath();

		Vec3 cam = ctx.levelState().cameraRenderState.pos;
		PoseStack ps = ctx.poseStack();
		ps.pushPose();
		// même repère que le rendu des entités vivantes (LivingEntityRenderer)
		ps.translate(feet.x - cam.x, feet.y - cam.y, feet.z - cam.z);
		ps.rotateDegrees(Axis.YP, 180.0F - body);
		ps.scale(-1.0F, -1.0F, 1.0F);
		ps.scale(0.9375F, 0.9375F, 0.9375F);
		ps.translate(0.0F, -1.501F, 0.0F);
		ctx.submitNodeCollector().submitModelPart(arm, ps, RenderTypes.entityTranslucent(skin), light, OverlayTexture.NO_OVERLAY, null);

		// l'arme (ou l'objet) tenue dans cette main part avec le bras
		ItemStack stack = cp.getItemHeldByArm(HumanoidArm.RIGHT);
		if (!stack.isEmpty()) {
			ps.pushPose();
			arm.translateAndRotate(ps);
			ps.rotateDegrees(Axis.XP, -90.0F);
			ps.rotateDegrees(Axis.YP, 180.0F);
			ps.translate(1.0F / 16.0F, 0.125F, -0.625F);
			ps.rotateDegrees(Axis.XP, -90.0F * BaraAnim.thrust(v));   // la lame pointe en avant, dans l'axe du bras (estoc)
			mc.getItemModelResolver().updateForLiving(ITEM, stack, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, cp);
			ITEM.submit(ps, ctx.submitNodeCollector(), light, OverlayTexture.NO_OVERLAY, 0);
			ps.popPose();
		}
		ps.popPose();
	}

	private static int light(Minecraft mc, Vec3 at) {
		BlockPos pos = BlockPos.containing(at);
		int block = mc.level.getBrightness(LightLayer.BLOCK, pos);
		int sky = mc.level.getBrightness(LightLayer.SKY, pos);
		return block << 4 | sky << 20;
	}
}
