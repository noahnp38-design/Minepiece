package minepiece.noah.client.mixin;

import minepiece.noah.client.phoenix.PhoenixFlightClient;
import net.minecraft.client.Camera;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Vol du phénix : léger roulis de la caméra dans les virages (6 degrés au plus, lissé : pas de nausée). La distance de la
 * caméra en 3e personne est augmentée par l'attribut CAMERA_DISTANCE (serveur), avec la détection des murs du jeu.
 */
@Mixin(Camera.class)
public abstract class CameraPhoenixMixin {
	@Shadow
	@Final
	private Quaternionf rotation;

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void minepiece$phoenixRoll(float partial, CallbackInfo ci) {
		float r = PhoenixFlightClient.cameraRoll(partial);
		if (Math.abs(r) > 0.01F) {
			this.rotation.rotateZ((float) Math.toRadians(r));
		}
	}
}
