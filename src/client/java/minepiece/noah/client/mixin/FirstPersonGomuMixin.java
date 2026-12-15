package minepiece.noah.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.client.gomu.GomuFx;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Gomu Gomu no Mi, vue à la 1re personne : pendant une technique, le bras utilisé (et l'objet qu'il tient) n'est pas dessiné
 * à sa place habituelle : GomuFx le dessine dans le monde, du bas de l'écran jusqu'au poing. Au début, la main normale
 * descend hors de l'écran ; à la fin, elle remonte pendant que le bras élastique redescend (GomuFx.firstPersonDrop).
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class FirstPersonGomuMixin {
	/** Descente appliquée au bras en cours (blocs, vers le bas de l'écran), annulée à la sortie de la méthode. */
	@Unique
	private float minepiece$gomuDrop;

	/** Gear 5 : une transformation du bras a été poussée sur la pile (retirée à la sortie de la méthode). */
	@Unique
	private boolean minepiece$gear5Pushed;

	@Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
	private void minepiece$gomuArm(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState handsState, float partialTicks,
			float pitch, InteractionHand hand, float swing, ItemStack stack, float equip, PoseStack poseStack,
			SubmitNodeCollector collector, int light, CallbackInfo ci) {
		this.minepiece$gomuDrop = 0.0F;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? mc.player.getMainArm() : mc.player.getMainArm().getOpposite();
		// Gear 5 : coups étirés du combo, Gatling, Kaminari, Bajrang, bouclier, rebond du sol élastique
		poseStack.pushPose();
		this.minepiece$gear5Pushed = true;
		if (!minepiece.noah.client.gomu.gear5.Gear5FirstPerson.apply(poseStack, arm == HumanoidArm.RIGHT, partialTicks)) {
			poseStack.popPose();
			this.minepiece$gear5Pushed = false;
		}
		float drop = GomuFx.firstPersonDrop(mc.player, arm == HumanoidArm.RIGHT, partialTicks);
		if (drop < 0.0F) {
			if (this.minepiece$gear5Pushed) {
				poseStack.popPose();
				this.minepiece$gear5Pushed = false;
			}
			ci.cancel();
		} else if (drop > 0.0F) {
			// comme l'animation de changement d'objet du jeu : le bras descend de 0,6 bloc au plus
			this.minepiece$gomuDrop = 0.6F * drop;
			poseStack.translate(0.0F, -this.minepiece$gomuDrop, 0.0F);
		}
	}

	@Inject(method = "submitArmWithItem", at = @At("RETURN"))
	private void minepiece$gomuArmEnd(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState handsState, float partialTicks,
			float pitch, InteractionHand hand, float swing, ItemStack stack, float equip, PoseStack poseStack,
			SubmitNodeCollector collector, int light, CallbackInfo ci) {
		if (this.minepiece$gomuDrop != 0.0F) {
			poseStack.translate(0.0F, this.minepiece$gomuDrop, 0.0F);
			this.minepiece$gomuDrop = 0.0F;
		}
		if (this.minepiece$gear5Pushed) {
			poseStack.popPose();
			this.minepiece$gear5Pushed = false;
		}
	}
}
