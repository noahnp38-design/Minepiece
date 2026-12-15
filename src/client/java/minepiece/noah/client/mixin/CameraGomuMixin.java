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

	@Shadow
	protected abstract void setPosition(net.minecraft.world.phys.Vec3 pos);

	@Shadow
	public abstract net.minecraft.world.phys.Vec3 position();

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void minepiece$gomuShake(float partial, CallbackInfo ci) {
		GomuCamera.apply(this.rotation, partial);
		// Gear 5 : secousses, recul, inclinaison au saut ; en 1re personne la vue suit le corps dans le sol élastique
		minepiece.noah.client.gomu.gear5.Gear5Camera.apply(this.rotation, partial);
		float g5 = minepiece.noah.client.gomu.gear5.Gear5Camera.firstPersonOffset(partial);
		if (g5 != 0.0F) {
			this.setPosition(this.position().add(0, g5, 0));
		}
		// Gear Second : la vue s'accroupit avec le joueur pendant la transformation (1re personne)
		float d = GomuCamera.dip(partial, net.minecraft.client.Minecraft.getInstance().options.getCameraType().isFirstPerson());
		if (d > 0) {
			this.setPosition(this.position().subtract(0, d, 0));
		}
	}

	@Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
	private void minepiece$gomuFov(float partial, CallbackInfoReturnable<Float> cir) {
		float f = GomuCamera.fovFactor(partial);
		float add = minepiece.noah.client.gomu.gear5.Gear5Camera.fovAdd(partial);
		if (f != 1.0F || add != 0.0F) {
			cir.setReturnValue(cir.getReturnValueF() * f + add);
		}
	}
}
