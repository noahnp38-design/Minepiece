package minepiece.noah.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.client.galaxy.GalaxyClient;
import minepiece.noah.client.galaxy.GalaxyFirstPerson;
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
 * Galaxy Impact, vue à la 1re personne : le bras principal (vrai bras du joueur, durci par le Haki) suit l'attaque — levé et
 * armé pendant la charge, projeté vers le sol au plongeon, planté au sol après l'impact — avec l'énergie rouge autour du
 * poing (GalaxyFirstPerson).
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class FirstPersonGalaxyMixin {
	@Unique
	private static final Vector3f MINEPIECE$GALAXY_X_RIGHT = new Vector3f(-0.33F, -0.68F, -0.65F).normalize();
	@Unique
	private static final Vector3f MINEPIECE$GALAXY_X_LEFT = new Vector3f(-0.33F, 0.68F, 0.65F).normalize();

	@Shadow
	private void renderPlayerHand(PoseStack poseStack, SubmitNodeCollector collector, int light, HumanoidArm arm, PlayerRenderState state) {
	}

	@Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
	private void minepiece$galaxyArm(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState handsState, float partialTicks,
			float pitch, InteractionHand hand, float swing, ItemStack stack, float equip, PoseStack poseStack,
			SubmitNodeCollector collector, int light, CallbackInfo ci) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || hand != InteractionHand.MAIN_HAND) return;
		float t = GalaxyClient.animTime(mc.player, partialTicks);
		if (t < 0.0F) return;
		HumanoidArm arm = mc.player.getMainArm();
		boolean right = arm == HumanoidArm.RIGHT;
		GalaxyFirstPerson.Arm a = GalaxyFirstPerson.pose(t);
		float mx = right ? 1.0F : -1.0F;
		Vector3f s = new Vector3f(a.s().x * mx, a.s().y, a.s().z);
		Vector3f y = new Vector3f(a.d().x * mx, a.d().y, a.d().z).normalize();
		Vector3f ref = new Vector3f(right ? MINEPIECE$GALAXY_X_RIGHT : MINEPIECE$GALAXY_X_LEFT);
		Vector3f x = ref.sub(new Vector3f(y).mul(ref.dot(y))).normalize();
		Vector3f z = new Vector3f(x).cross(y).normalize();
		Quaternionf rot = new Quaternionf().setFromNormalized(new Matrix3f(x, y, z));
		poseStack.pushPose();
		poseStack.translate(s.x, s.y, s.z);
		poseStack.rotate(rot);
		poseStack.translate((right ? 5.0F : -5.0F) / 16.0F, -2.0F / 16.0F, 0.0F);   // l'épaule (pivot du bras) au point s
		this.renderPlayerHand(poseStack, collector, light, arm, playerState);
		GalaxyFirstPerson.fistGlow(poseStack, collector, t, right);
		poseStack.popPose();
		ci.cancel();
	}
}
