package minepiece.noah.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.client.ope.OpeHand;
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
 * Ope Ope no Mi, 1re personne : pendant la charge de la ROOM, la main vide se lève, bras tendu, paume vers le bas, avec
 * l'anneau tourbillon sous la paume (OpeHand). Sinon, rendu normal du jeu.
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class OpeHandMixin {
	@Shadow
	private void renderPlayerHand(PoseStack poseStack, SubmitNodeCollector collector, int light, HumanoidArm arm, PlayerRenderState state) {
	}

	@Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
	private void minepiece$opeRoomArm(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState handsState, float partialTicks,
			float pitch, InteractionHand hand, float swing, ItemStack stack, float equip, PoseStack poseStack,
			SubmitNodeCollector collector, int light, CallbackInfo ci) {
		if (hand != InteractionHand.MAIN_HAND || !stack.isEmpty() || playerState.avatarRenderState == null || playerState.avatarRenderState.isInvisible) {
			return;
		}
		HumanoidArm arm = playerState.avatarRenderState.mainArm;
		if (OpeHand.submit(poseStack, collector, partialTicks, arm, () -> renderPlayerHand(poseStack, collector, light, arm, playerState))) {
			ci.cancel();
		}
	}
}
