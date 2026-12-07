package minepiece.noah.client.mixin;

import minepiece.noah.client.cinematic.CameraShake;
import minepiece.noah.client.cinematic.CinematicCamera;
import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Caméra cinématique (CinematicCamera) : remplace la position, l'orientation et le champ de vision pendant une
 * cinématique ; hors cinématique, ajoute seulement les secousses (CameraShake) à l'image, sans toucher à la visée.
 */
@Mixin(Camera.class)
public abstract class CameraCinematicMixin {
	@Shadow
	@Final
	private Quaternionf rotation;

	@Shadow
	protected abstract void setPosition(double x, double y, double z);

	@Shadow
	protected abstract void setRotation(float yRot, float xRot);

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void minepiece$cinematic(float partial, CallbackInfo ci) {
		CinematicCamera.Shot s = CinematicCamera.shot(partial);
		if (s != null) {
			this.setRotation(s.yaw(), s.pitch());
			this.setPosition(s.x(), s.y(), s.z());
			if (Math.abs(s.roll()) > 0.01F) {
				this.rotation.rotateZ(s.roll() * Mth.DEG_TO_RAD);
			}
			return;
		}
		float[] o = CameraShake.offsets(partial);
		if (o != null) {
			this.rotation.rotateY(-o[0] * Mth.DEG_TO_RAD).rotateX(o[1] * Mth.DEG_TO_RAD).rotateZ(o[2] * Mth.DEG_TO_RAD);
		}
	}

	@Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
	private void minepiece$cinematicFov(float partial, CallbackInfoReturnable<Float> cir) {
		CinematicCamera.Shot s = CinematicCamera.shot(partial);
		if (s != null) {
			cir.setReturnValue(s.fov());
		}
	}
}
