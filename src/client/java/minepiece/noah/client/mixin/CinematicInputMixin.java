package minepiece.noah.client.mixin;

import minepiece.noah.client.cinematic.CinematicCamera;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cinématique : les touches de déplacement, de saut et de course sont ignorées tant qu'elle verrouille les contrôles. */
@Mixin(KeyboardInput.class)
public abstract class CinematicInputMixin extends ClientInput {
	@Inject(method = "tick", at = @At("TAIL"))
	private void minepiece$cinematicLock(CallbackInfo ci) {
		if (CinematicCamera.locksControls()) {
			this.keyPresses = Input.EMPTY;
			this.moveVector = Vec2.ZERO;
		}
	}
}
