package minepiece.noah.mixin;

import minepiece.noah.ability.DemonCurse;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Un utilisateur de fruit du démon ne sait pas nager : pas de nage rapide dans l'eau (elle ignore la gravité et le ferait
 * remonter à volonté) ; il coule (voir DemonCurse).
 */
@Mixin(Player.class)
public abstract class FruitSwimPlayerMixin {
	@Inject(method = "updateSwimming", at = @At("HEAD"), cancellable = true)
	private void minepiece$fruitNoSwimming(CallbackInfo ci) {
		Player self = (Player) (Object) this;
		if (self.isInWater() && DemonCurse.cannotSwim(self)) {
			self.setSwimming(false);
			ci.cancel();
		}
	}
}
