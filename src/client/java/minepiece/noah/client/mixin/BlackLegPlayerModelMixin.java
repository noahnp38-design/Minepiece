package minepiece.noah.client.mixin;

import minepiece.noah.client.blackleg.BlackLegClient;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Jambe Noire : quand le corps du style est dessiné (BlackLegLayer), le modèle vanilla est caché (après toutes les autres
 * poses). Le modèle est partagé par tous les joueurs : ce qui a été caché est rendu visible au début de la pose suivante,
 * avant les autres fonctions du mod qui cachent leurs propres membres.
 */
@Mixin(value = PlayerModel.class, priority = 1600)
public abstract class BlackLegPlayerModelMixin extends HumanoidModel<AvatarRenderState> {
	@Unique
	private boolean minepiece$blackLegHidden;

	protected BlackLegPlayerModelMixin(ModelPart root) {
		super(root);
	}

	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("HEAD"))
	private void minepiece$blackLegRestore(AvatarRenderState state, CallbackInfo ci) {
		if (this.minepiece$blackLegHidden) {
			this.minepiece$blackLegHidden = false;
			minepiece$show(true);
		}
	}

	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("RETURN"))
	private void minepiece$blackLegHide(AvatarRenderState state, CallbackInfo ci) {
		BlackLegClient.View v = state.getData(BlackLegClient.KEY);
		if (v != null && v.pose() != null) {
			this.minepiece$blackLegHidden = true;
			minepiece$show(false);
		}
	}

	@Unique
	private void minepiece$show(boolean on) {
		this.head.visible = on;
		this.body.visible = on;
		this.rightArm.visible = on;
		this.leftArm.visible = on;
		this.rightLeg.visible = on;
		this.leftLeg.visible = on;
	}
}
