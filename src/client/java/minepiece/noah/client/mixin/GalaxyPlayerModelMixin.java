package minepiece.noah.client.mixin;

import minepiece.noah.client.galaxy.GalaxyClient;
import minepiece.noah.client.galaxy.GalaxyImpactAnim;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Galaxy Style : pose du Galaxy Impact (animation faite dans Blender), après toutes les autres poses. */
@Mixin(value = PlayerModel.class, priority = 1500)
public abstract class GalaxyPlayerModelMixin extends HumanoidModel<AvatarRenderState> {
	protected GalaxyPlayerModelMixin(ModelPart root) {
		super(root);
	}

	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("RETURN"))
	private void minepiece$galaxyPose(AvatarRenderState state, CallbackInfo ci) {
		float t = GalaxyClient.stateTime(state);
		if (t >= 0.0F) {
			GalaxyImpactAnim.apply(this, t, GalaxyClient.weight(t));
		}
	}
}
