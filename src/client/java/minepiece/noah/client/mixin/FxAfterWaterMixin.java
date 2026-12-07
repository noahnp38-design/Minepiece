package minepiece.noah.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.feature.CustomFeatureRenderer;
import net.minecraft.client.renderer.feature.phase.SimpleFeatureRenderPhase;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Effets translucides du mod (flammes du Mera, du Magu, du phénix, fumées, lueurs…) dessinés APRÈS l'eau.
 * <p>
 * En 26.3 (transparence classique, sans « transparence améliorée »), la géométrie translucide des entités est dessinée
 * avant le terrain translucide. Comme ces rendus écrivent la profondeur, même dans leurs zones presque transparentes, l'eau
 * située derrière était ensuite rejetée par le test de profondeur : on voyait le fond à travers les flammes, sans l'eau.
 * Ces effets passent donc dans la phase « après le terrain », celle des particules : l'eau est déjà là, les flammes se
 * posent par-dessus. Avec la transparence améliorée (OIT), cette phase et la phase translucide sont la même : rien ne
 * change.
 * <p>
 * Seule la géométrie soumise par le code du mod est déplacée (classe du rendu dans le paquet minepiece) : les rendus
 * de Minecraft gardent leur ordre.
 */
@Mixin(SubmitNodeCollection.class)
public class FxAfterWaterMixin {
	@Shadow
	@Final
	public SimpleFeatureRenderPhase afterTerrain;

	@Inject(method = "submitCustomGeometry", at = @At("HEAD"), cancellable = true)
	private void minepiece$fxAfterWater(PoseStack poseStack, RenderType renderType,
			SubmitNodeCollector.CustomGeometryRenderer renderer, CallbackInfo ci) {
		if (minepiece.noah.client.render.FxAfterWater.enabled && renderType.hasBlending() && !renderType.isOutline()
				&& renderer.getClass().getName().startsWith("minepiece.")) {
			this.afterTerrain.submit(new CustomFeatureRenderer.Submit(poseStack.last().copy(), renderType, renderer));
			ci.cancel();
		}
	}
}
