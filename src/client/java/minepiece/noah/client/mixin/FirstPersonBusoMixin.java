package minepiece.noah.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.client.haki.buso.BusoFirstPerson;
import minepiece.noah.client.haki.buso.BusoVisual;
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
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Haki de l'Armement, vue à la 1re personne : pendant l'activation, chaque main vide est dessinée dans la pose de
 * BusoFirstPerson (les poings se lèvent devant la caméra puis reviennent). C'est le vrai bras du joueur : son skin, déjà
 * remplacé par la version durcie (AvatarRendererMixin.renderHand), montre la propagation en direct. Un coup porté pendant
 * l'activation reprend l'animation vanilla (le combat n'est jamais bloqué) ; un objet en main n'est jamais déplacé.
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class FirstPersonBusoMixin {
	@Unique
	private static final Vector3f MINEPIECE$BUSO_X_RIGHT = new Vector3f(-0.33F, -0.68F, -0.65F).normalize();
	@Unique
	private static final Vector3f MINEPIECE$BUSO_X_LEFT = new Vector3f(-0.33F, 0.68F, 0.65F).normalize();

	@Shadow
	private void renderPlayerHand(PoseStack poseStack, SubmitNodeCollector collector, int light, HumanoidArm arm, PlayerRenderState state) {
	}

	@Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
	private void minepiece$busoArm(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState handsState, float partialTicks,
			float pitch, InteractionHand hand, float swing, ItemStack stack, float equip, PoseStack poseStack,
			SubmitNodeCollector collector, int light, CallbackInfo ci) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.player.isInvisible()) {
			return;
		}
		boolean primary = hand == InteractionHand.MAIN_HAND;
		HumanoidArm arm = primary ? mc.player.getMainArm() : mc.player.getMainArm().getOpposite();
		float t = BusoVisual.activationTime(mc.player, partialTicks);
		BusoFirstPerson.Arm a = t < 0.0F || (primary && swing > 0.0F) ? null : BusoFirstPerson.pose(t, primary);
		if (a == null) {
			return;
		}
		// activation : les deux poings se lèvent (l'objet tenu est rangé le temps de la concentration, ~2 s)
		boolean right = arm == HumanoidArm.RIGHT;
		float mx = right ? 1.0F : -1.0F;
		Vector3f s = new Vector3f(a.s().x * mx, a.s().y, a.s().z);
		Vector3f y = new Vector3f(a.d().x * mx, a.d().y, a.d().z).normalize();
		Vector3f ref = new Vector3f(right ? MINEPIECE$BUSO_X_RIGHT : MINEPIECE$BUSO_X_LEFT);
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
