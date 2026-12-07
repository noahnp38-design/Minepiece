package minepiece.noah.mixin;

import minepiece.noah.data.Race;
import minepiece.noah.data.RaceEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Homme-Poisson : +25 % de vitesse de nage. Dans l'eau, la vitesse atteinte est proportionnelle à la poussée donnée à chaque
 * tick (moveRelative) : multiplier cette poussée par RaceEffects.FISHMAN_SWIM donne exactement +25 %, en nage normale comme
 * en nage rapide (sprint). Le client (son propre joueur) et le serveur font le même calcul.
 */
@Mixin(LivingEntity.class)
public abstract class RaceSwimMixin {
	@ModifyArg(method = "travelInWater(Lnet/minecraft/world/phys/Vec3;DZD)V",
			at = @At(value = "INVOKE", target = "moveRelative(FLnet/minecraft/world/phys/Vec3;)V"),
			index = 0)
	private float minepiece$fishmanSwim(float speed) {
		if ((Object) this instanceof Player player && RaceEffects.race(player) == Race.FISHMAN) {
			return speed * RaceEffects.FISHMAN_SWIM;
		}
		return speed;
	}
}
