package minepiece.noah.client.mixin;

import minepiece.noah.client.neko.NekoTail;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Neko Neko no Mi, Rokuōgan de l'hybride : la cible tenue par la queue (tirée puis soulevée) ne marche pas. Ses
 * déplacements, faits par le serveur, lanceraient sinon l'animation de marche (jambes grandes ouvertes).
 */
@Mixin(LivingEntityRenderer.class)
public abstract class NekoHeldMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
			at = @At("RETURN"))
	private void minepiece$nekoGripped(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
		if (NekoTail.gripped(entity)) {
			state.walkAnimationSpeed = 0.0F;
		}
	}
}
