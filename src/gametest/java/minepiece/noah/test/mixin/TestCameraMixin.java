package minepiece.noah.test.mixin;

import minepiece.noah.test.TestCamera;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tests vidéo : remplace la position et l'orientation de la caméra par celles de TestCamera quand elle est active. */
@Mixin(Camera.class)
public abstract class TestCameraMixin {
	@Shadow
	protected abstract void setPosition(double x, double y, double z);

	@Shadow
	protected abstract void setRotation(float yRot, float xRot);

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void minepieceTest$fixedCamera(float partialTicks, CallbackInfo ci) {
		if (TestCamera.active) {
			this.setRotation(TestCamera.yaw, TestCamera.pitch);
			this.setPosition(TestCamera.x, TestCamera.y, TestCamera.z);
		}
	}
}
