package minepiece.noah.client.mixin;

import minepiece.noah.client.cinematic.CinematicCamera;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cinématique : la souris ne tourne pas le joueur. Les mouvements sont jetés (pas accumulés), sinon la vue ferait un
 * bond à la fin de la cinématique.
 */
@Mixin(MouseHandler.class)
public abstract class CinematicMouseMixin {
	@Shadow
	private double accumulatedDX;
	@Shadow
	private double accumulatedDY;

	@Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
	private void minepiece$cinematicLook(double delta, CallbackInfo ci) {
		if (CinematicCamera.locksControls()) {
			this.accumulatedDX = 0.0;
			this.accumulatedDY = 0.0;
			ci.cancel();
		}
	}
}
