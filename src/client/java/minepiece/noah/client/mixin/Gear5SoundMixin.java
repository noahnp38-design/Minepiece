package minepiece.noah.client.mixin;

import minepiece.noah.client.gomu.gear5.Gear5Client;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Gear 5 : pendant le silence et les tambours de l'éveil, les autres sons du monde sont étouffés (le volume est rendu ensuite). */
@Mixin(SoundEngine.class)
public abstract class Gear5SoundMixin {
	@Inject(method = "calculateVolume(FLnet/minecraft/sounds/SoundSource;)F", at = @At("RETURN"), cancellable = true)
	private void minepiece$gear5Muffle(float volume, SoundSource source, CallbackInfoReturnable<Float> cir) {
		float m = Gear5Client.muffle(source);
		if (m < 1.0F) {
			cir.setReturnValue(cir.getReturnValueF() * m);
		}
	}
}
