package minepiece.noah.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.client.moku.MokuAnim;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Moku Moku no Mi, vue à la 1re personne : pendant une technique, les bras sont dessinés dans la pose de l'animation
 * (élan puis bras tendu du White Blow, tourbillon puis mains tendues du White Snake, bras croisés de la charge et bras
 * levés du White Out). C'est le vrai bras du joueur (skin, manche), comme pour le Mera Mera no Mi.
 * Tous les Logia : quand un coup traverse le torse, la main nue disparaît le temps qu'elle ne soit plus que l'élément.
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class FirstPersonMokuMixin {
	/** Orientation "latérale" du bras vanilla au repos (repère de la vue), pour un raccord sans à-coup. */
	@org.spongepowered.asm.mixin.Unique
	private static final Vector3f MINEPIECE$MOKU_X_RIGHT = new Vector3f(-0.33F, -0.68F, -0.65F).normalize();
	@org.spongepowered.asm.mixin.Unique
	private static final Vector3f MINEPIECE$MOKU_X_LEFT = new Vector3f(-0.33F, 0.68F, 0.65F).normalize();

	@Shadow
	private void renderPlayerHand(PoseStack poseStack, SubmitNodeCollector collector, int light, HumanoidArm arm, PlayerRenderState state) {
	}

	@Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
	private void minepiece$mokuArm(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState handsState, float partialTicks,
			float pitch, InteractionHand hand, float swing, ItemStack stack, float equip, PoseStack poseStack,
			SubmitNodeCollector collector, int light, CallbackInfo ci) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		// effet Logia : coup traversé au torse, la main nue n'est plus que l'élément du fruit (voir LogiaHitFx)
		if (stack.isEmpty() && minepiece.noah.client.LogiaHitFx.armsDissolved(mc.player, partialTicks)) {
			ci.cancel();
			return;
		}
		boolean primary = hand == InteractionHand.MAIN_HAND;
		MokuAnim.Arm a = MokuAnim.firstPerson(mc.player, partialTicks, primary);
		if (a == null) return;
		HumanoidArm arm = primary ? mc.player.getMainArm() : mc.player.getMainArm().getOpposite();
		boolean right = arm == HumanoidArm.RIGHT;
		float mx = right ? 1.0F : -1.0F;
		Vector3f s = new Vector3f(a.s().x * mx, a.s().y, a.s().z);
		Vector3f y = new Vector3f(a.d().x * mx, a.d().y, a.d().z).normalize();
		Vector3f ref = new Vector3f(right ? MINEPIECE$MOKU_X_RIGHT : MINEPIECE$MOKU_X_LEFT);
		Vector3f x = ref.sub(new Vector3f(y).mul(ref.dot(y))).normalize();
		Vector3f z = new Vector3f(x).cross(y).normalize();
		Quaternionf rot = new Quaternionf().setFromNormalized(new Matrix3f(x, y, z));
		poseStack.pushPose();
		poseStack.translate(s.x, s.y, s.z);
		poseStack.rotate(rot);
		poseStack.translate((right ? 5.0F : -5.0F) / 16.0F, -2.0F / 16.0F, 0.0F);   // l'épaule (pivot du bras) au point s
		this.renderPlayerHand(poseStack, collector, light, arm, playerState);
		poseStack.popPose();
		ci.cancel();
	}
}
