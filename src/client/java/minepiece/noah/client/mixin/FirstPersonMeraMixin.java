package minepiece.noah.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.client.mera.MeraAnim;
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
 * Mera Mera no Mi, vue à la 1re personne : pendant une technique, les bras sont dessinés dans la pose de l animation
 * (index pointé du Higan, bras croisés puis levés du Hibashira, coup de poing du Hiken, bras levés et lancer de l Entei).
 * C est le vrai bras du joueur (skin, manche) ; les flammes sont ajoutées par AvatarRendererMixin à la fin du rendu de la
 * main (MeraLayer.submitFirstPerson), elles suivent donc exactement la main.
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class FirstPersonMeraMixin {
	/** Orientation "latérale" du bras vanilla au repos (repère de la vue), pour un raccord sans à-coup. */
	@org.spongepowered.asm.mixin.Unique
	private static final Vector3f MINEPIECE$X_RIGHT = new Vector3f(-0.33F, -0.68F, -0.65F).normalize();
	@org.spongepowered.asm.mixin.Unique
	private static final Vector3f MINEPIECE$X_LEFT = new Vector3f(-0.33F, 0.68F, 0.65F).normalize();

	@Shadow
	private void renderPlayerHand(PoseStack poseStack, SubmitNodeCollector collector, int light, HumanoidArm arm, PlayerRenderState state) {
	}

	@Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
	private void minepiece$meraArm(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState handsState, float partialTicks,
			float pitch, InteractionHand hand, float swing, ItemStack stack, float equip, PoseStack poseStack,
			SubmitNodeCollector collector, int light, CallbackInfo ci) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		MeraAnim.View v = MeraAnim.of(mc.player, partialTicks);
		if (v == null) return;
		boolean primary = hand == InteractionHand.MAIN_HAND;
		MeraAnim.Arm a = MeraAnim.firstPerson(v, primary);
		if (a == null) return;
		HumanoidArm arm = primary ? mc.player.getMainArm() : mc.player.getMainArm().getOpposite();
		boolean right = arm == HumanoidArm.RIGHT;
		float mx = right ? 1.0F : -1.0F;
		Vector3f s = new Vector3f(a.s().x * mx, a.s().y, a.s().z);
		Vector3f y = new Vector3f(a.d().x * mx, a.d().y, a.d().z).normalize();
		Vector3f ref = new Vector3f(right ? MINEPIECE$X_RIGHT : MINEPIECE$X_LEFT);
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
