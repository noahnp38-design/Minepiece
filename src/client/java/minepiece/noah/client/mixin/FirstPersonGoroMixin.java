package minepiece.noah.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.client.goro.GoroClient;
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
 * Goro Goro no Mi, vue à la 1re personne : pendant le Sango, le bras droit se tend vers la cible (même pose que vue de
 * l'extérieur) ; c'est le vrai bras du joueur, que GoroHandMixin dessine en foudre. L'objet tenu n'est pas affiché.
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class FirstPersonGoroMixin {
	/** Orientation "latérale" du bras vanilla au repos (repère de la vue), pour un raccord sans à-coup. */
	@Unique
	private static final Vector3f MINEPIECE$GORO_X_RIGHT = new Vector3f(-0.33F, -0.68F, -0.65F).normalize();

	@Shadow
	private void renderPlayerHand(PoseStack poseStack, SubmitNodeCollector collector, int light, HumanoidArm arm, PlayerRenderState state) {
	}

	@Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
	private void minepiece$goroArm(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState handsState, float partialTicks,
			float pitch, InteractionHand hand, float swing, ItemStack stack, float equip, PoseStack poseStack,
			SubmitNodeCollector collector, int light, CallbackInfo ci) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? mc.player.getMainArm() : mc.player.getMainArm().getOpposite();
		if (arm != HumanoidArm.RIGHT) {
			return;   // le Sango se fait toujours avec le bras droit
		}
		GoroClient.Arm a = GoroClient.firstPerson(mc.player, partialTicks);
		if (a == null) {
			return;
		}
		Vector3f s = new Vector3f(a.s());
		Vector3f y = new Vector3f(a.d()).normalize();
		Vector3f ref = new Vector3f(MINEPIECE$GORO_X_RIGHT);
		Vector3f x = ref.sub(new Vector3f(y).mul(ref.dot(y))).normalize();
		Vector3f z = new Vector3f(x).cross(y).normalize();
		Quaternionf rot = new Quaternionf().setFromNormalized(new Matrix3f(x, y, z));
		poseStack.pushPose();
		poseStack.translate(s.x, s.y, s.z);
		poseStack.rotate(rot);
		poseStack.translate(5.0F / 16.0F, -2.0F / 16.0F, 0.0F);   // l'épaule (pivot du bras) au point s
		this.renderPlayerHand(poseStack, collector, light, arm, playerState);
		poseStack.popPose();
		ci.cancel();
	}
}
