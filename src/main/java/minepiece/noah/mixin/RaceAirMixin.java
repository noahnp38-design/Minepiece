package minepiece.noah.mixin;

import minepiece.noah.data.Race;
import minepiece.noah.data.RaceEffects;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Skypiéen : +15 % de contrôle des déplacements en plein air. En l'air (saut, chute), le jeu accélère le joueur vers les
 * touches de direction avec getFlyingSpeed() (0,02, 0,026 en sprint) : on la multiplie par RaceEffects.SKYPIEAN_AIR_CONTROL.
 * Le vol du mode créatif (abilities.flying) n'est pas touché. Le client (son propre joueur) et le serveur font le même calcul.
 */
@Mixin(Player.class)
public abstract class RaceAirMixin {
	@Inject(method = "getFlyingSpeed()F", at = @At("RETURN"), cancellable = true)
	private void minepiece$skypieanAirControl(CallbackInfoReturnable<Float> cir) {
		Player self = (Player) (Object) this;
		if (!self.getAbilities().flying && RaceEffects.race(self) == Race.SKYPIEAN) {
			cir.setReturnValue(cir.getReturnValueF() * RaceEffects.SKYPIEAN_AIR_CONTROL);
		}
	}
}
