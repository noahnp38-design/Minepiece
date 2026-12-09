package minepiece.noah.client.mixin;

import minepiece.noah.client.ope.OpeCutPose;
import minepiece.noah.client.ope.OpeGamma;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Amputate (Ope Ope no Mi) : le jeu anime chaque modèle (setupAnim) juste avant de le dessiner ; si l'entité est coupée,
 * ses pièces sont écartées à ce moment-là (OpeCutPose). Vaut pour le corps et pour les calques qui ont les mêmes pièces
 * (armure).
 */
@Mixin(ModelFeatureRenderer.class)
public abstract class OpeCutModelMixin {
	@Inject(method = "prepareModel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/Model;setupAnim(Ljava/lang/Object;)V",
			shift = At.Shift.AFTER))
	private void minepiece$opeCutPieces(ModelFeatureRenderer.Submit<?> submit, CallbackInfo ci) {
		if (submit.state() instanceof EntityRenderState st) {
			float[] d = st.getData(OpeCutPose.CUT);
			if (d != null && d.length >= 3) {
				OpeCutPose.apply(submit.model().root(), d);
			}
			// Gamma Knife : la cible se cambre et se tord (le lanceur, lui, est posé dans PlayerModel.setupAnim)
			OpeGamma.View g = st.getData(OpeGamma.KEY);
			if (g != null && !g.caster()) {
				OpeGamma.poseTarget(submit.model().root(), g);
			}
		}
	}
}
