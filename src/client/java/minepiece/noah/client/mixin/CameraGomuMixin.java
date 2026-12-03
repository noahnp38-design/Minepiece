package minepiece.noah.client.mixin;

import minepiece.noah.client.gomu.GomuCamera;
import net.minecraft.client.Camera;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Gomu Gomu no Mi : tremblement et recul de la caméra aux impacts, champ de vision élargi pendant le Rocket (GomuCamera).
 * Seule l'image bouge : le regard du joueur (et donc la visée) reste exactement où il est.
 */
@Mixin(Camera.class)
public abstract class CameraGomuMixin {
	@Shadow
	@Final
	private Quaternionf rotation;

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void minepiece$gomuShake(float partial, CallbackInfo ci) {
		GomuCamera.apply(this.rotation, partial);
	}

	@Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
	private void minepiece$gomuFov(float partial, CallbackInfoReturnable<Float> cir) {
		float f = GomuCamera.fovFactor(partial);
		if (f != 1.0F) {
			cir.setReturnValue(cir.getReturnValueF() * f);
		}
	}
}
