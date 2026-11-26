package minepiece.noah.client.mixin;

import minepiece.noah.client.gura.GuraCamera;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Gura Gura no Mi : le champ de vision du lanceur se resserre brièvement à chaque impact (voir GuraCamera). */
@Mixin(Camera.class)
public abstract class CameraGuraMixin {
	@Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
	private void minepiece$guraImpact(float partial, CallbackInfoReturnable<Float> cir) {
		float f = GuraCamera.fovFactor(partial);
		if (f != 1.0F) {
			cir.setReturnValue(cir.getReturnValueF() * f);
		}
	}
}
