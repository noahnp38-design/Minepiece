package minepiece.noah.dial.mixin;

import minepiece.noah.dial.DialAbsorb;
import minepiece.noah.dial.DialGear;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Dials (minepiece.noah.dial) :
 *  - posture d'absorption : une part du coup entre dans le Dial (DialAbsorb), juste avant l'armure, après le temps
 *    d'invulnérabilité (un coup n'est compté qu'une fois) ;
 *  - mort sans keepInventory : les Dials équipés tombent avec l'inventaire.
 */
@Mixin(Player.class)
public abstract class PlayerDialMixin {
	@ModifyArg(method = "actuallyHurt(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)V",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;getDamageAfterArmorAbsorb(Lnet/minecraft/world/damagesource/DamageSource;F)F"),
			index = 1)
	private float minepiece$dialAbsorb(DamageSource source, float amount) {
		return DialAbsorb.absorb((Player) (Object) this, source, amount);
	}

	@Inject(method = "dropEquipment(Lnet/minecraft/server/level/ServerLevel;)V", at = @At("TAIL"))
	private void minepiece$dropDials(ServerLevel level, CallbackInfo ci) {
		if ((Object) this instanceof ServerPlayer sp) {
			DialGear.dropOnDeath(sp, level);
		}
	}
}
