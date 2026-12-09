package minepiece.noah.client.mixin;

import minepiece.noah.client.ope.OpeCutPose;
import minepiece.noah.client.ope.OpeGamma;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ope Ope no Mi : copie dans l'état de rendu l'état « coupé en morceaux » (Amputate) et le Gamma Knife en cours (voir OpeCutModelMixin). */
@Mixin(LivingEntityRenderer.class)
public abstract class OpeCutExtractMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
			at = @At("RETURN"))
	private void minepiece$opeCutExtract(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
		state.setData(OpeCutPose.CUT, OpeCutPose.data(entity, partialTicks));
		OpeGamma.View gamma = OpeGamma.view(entity, partialTicks);   // Gamma Knife : lanceur ou cible
		state.setData(OpeGamma.KEY, gamma);
		if (gamma != null && OpeGamma.hideHurtTint(gamma, entity)) {
			state.hasRedOverlay = false;   // pas de corps tout rouge : les veines vertes montrent les dégâts
		}
	}
}
