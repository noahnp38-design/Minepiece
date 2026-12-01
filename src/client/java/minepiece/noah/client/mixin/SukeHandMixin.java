package minepiece.noah.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.client.suke.SukeClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suke Suke no Mi, 1re personne : invisible, le jeu ne dessine plus du tout la main vide. Ici elle est dessinée
 * transparente (même opacité que le corps fantôme en 3e personne, voir SukeArmAlphaMixin).
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class SukeHandMixin {
	@Shadow
	private void renderPlayerArm(PoseStack poseStack, SubmitNodeCollector collector, int light, float equip, float swing,
			HumanoidArm arm, PlayerRenderState state) {
	}

	@Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
	private void minepiece$sukeGhostArm(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState handsState, float partialTicks,
			float pitch, InteractionHand hand, float swing, ItemStack stack, float equip, PoseStack poseStack,
			SubmitNodeCollector collector, int light, CallbackInfo ci) {
		Minecraft mc = Minecraft.getInstance();
		if (hand != InteractionHand.MAIN_HAND || !stack.isEmpty() || !SukeClient.isSelfGhost(mc.player)) {
			return;
		}
		poseStack.pushPose();
		SukeClient.ghostHand = true;
		try {
			renderPlayerArm(poseStack, collector, light, equip, swing, mc.player.getMainArm(), playerState);
		} finally {
			SukeClient.ghostHand = false;
			poseStack.popPose();
		}
		ci.cancel();
	}
}
