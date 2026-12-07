package minepiece.noah.client.sword.mixin;

import minepiece.noah.client.sword.SwordPose;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Épéiste : pose du dégainage / rangement (SwordPose), sur le joueur et sur son armure. */
@Mixin(HumanoidModel.class)
public abstract class HumanoidModelSwordMixin {
	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("RETURN"))
	private void minepiece$swordPose(HumanoidRenderState state, CallbackInfo ci) {
		SwordPose.apply((HumanoidModel<?>) (Object) this, state);
	}
}
