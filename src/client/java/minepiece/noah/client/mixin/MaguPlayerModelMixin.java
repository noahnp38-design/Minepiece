package minepiece.noah.client.mixin;

import minepiece.noah.client.magu.MaguAnim;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Magu Magu no Mi : pose du corps pendant les techniques (après toutes les autres poses, d'où la priorité). */
@Mixin(value = PlayerModel.class, priority = 1500)
public abstract class MaguPlayerModelMixin extends HumanoidModel<AvatarRenderState> {
	protected MaguPlayerModelMixin(ModelPart root) {
		super(root);
	}

	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("RETURN"))
	private void minepiece$maguPose(AvatarRenderState state, CallbackInfo ci) {
		MaguAnim.pose(this, state.getData(MaguAnim.KEY));
	}
}
