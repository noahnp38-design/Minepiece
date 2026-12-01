package minepiece.noah.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.ParrotOnShoulderLayer;
import net.minecraft.client.renderer.entity.layers.StuckInBodyLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Un joueur invisible (Suke Suke no Mi) ne trahit pas sa position : flèches et dards plantés dans le corps
 * (StuckInBodyLayer) et perroquet sur l'épaule (ParrotOnShoulderLayer) ne sont pas dessinés.
 */
@Mixin({StuckInBodyLayer.class, ParrotOnShoulderLayer.class})
public abstract class HideStuckMixin {
	@Inject(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/AvatarRenderState;FF)V",
			at = @At("HEAD"), cancellable = true)
	private void minepiece$hideWhenInvisible(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state,
			float a, float b, CallbackInfo ci) {
		if (state.isInvisible) {
			ci.cancel();
		}
	}
}
