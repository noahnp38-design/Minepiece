package minepiece.noah.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.client.goro.GoroBodyLayer;
import minepiece.noah.client.goro.GoroClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.ClientAvatarEntity;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.PlayerModelType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Goro Goro no Mi, vue à la 1re personne : pendant le Sango, le bras droit devient foudre (de la main vers l'épaule),
 * même dessin que sur le modèle (GoroBodyLayer) : la chair qui reste, puis la foudre.
 */
@Mixin(AvatarRenderer.class)
public abstract class GoroHandMixin<AvatarlikeEntity extends Avatar & ClientAvatarEntity> {
	@Inject(method = "renderHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;Lnet/minecraft/client/model/geom/ModelPart;Z)V",
			at = @At("HEAD"), cancellable = true)
	private void minepiece$goroHand(PoseStack poseStack, SubmitNodeCollector collector, int light, Identifier skin, ModelPart arm, boolean sleeve,
			CallbackInfo ci) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		PlayerModel model = (PlayerModel) ((AvatarRenderer<?>) (Object) this).getModel();
		if (arm != model.rightArm) {
			return;
		}
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float[] f = GoroClient.conversion(mc.player, partial);
		if (f == null || f[GoroBodyLayer.RIGHT_ARM] <= 0.001F) {
			return;
		}
		// même placement que le jeu (AvatarRenderer.renderHand), puis le bras dessiné en foudre
		arm.resetPose();
		arm.visible = true;
		model.rightSleeve.visible = sleeve;
		arm.zRot = 0.1F;
		boolean slim = mc.player.getSkin().model() == PlayerModelType.SLIM;
		GoroBodyLayer.submitFirstPerson(poseStack, collector, light, skin, arm, sleeve, slim, f[GoroBodyLayer.RIGHT_ARM], mc.player.tickCount + partial);
		ci.cancel();
	}
}
