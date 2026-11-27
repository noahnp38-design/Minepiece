package minepiece.noah.test.mixin;

import minepiece.noah.test.TestCamera;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tests vidéo : pendant le tournage (monde figé par /tick freeze, avancé tick par tick par /tick step), le joueur local
 * se fige lui aussi entre deux pas — le jeu ne fige jamais les joueurs, et chaque capture d'écran fait passer des ticks.
 */
@Mixin(LocalPlayer.class)
public abstract class TestLocalPlayerMixin {
	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void minepieceTest$freezeWithWorld(CallbackInfo ci) {
		LocalPlayer self = (LocalPlayer) (Object) this;
		if (TestCamera.freezeWithWorld && !self.level().tickRateManager().runsNormally()) {
			ci.cancel();
		}
	}
}
