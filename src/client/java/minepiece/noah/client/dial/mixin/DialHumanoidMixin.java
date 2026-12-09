package minepiece.noah.client.dial.mixin;

import minepiece.noah.client.dial.DialPose;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Dials : pose des animations (DialPose), sur le joueur et sur son armure. */
@Mixin(value = HumanoidModel.class, priority = 1100)
public abstract class DialHumanoidMixin {
	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("RETURN"))
	private void minepiece$dialPose(HumanoidRenderState state, CallbackInfo ci) {
		DialPose.apply((HumanoidModel<?>) (Object) this, state);
	}
}
