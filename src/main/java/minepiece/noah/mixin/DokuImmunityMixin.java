package minepiece.noah.mixin;

import minepiece.noah.ability.doku.DokuAbilities;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Doku Doku no Mi (passif) : le corps de poison est immunisé au Poison, au Wither, à la Faim et à la Nausée. */
@Mixin(LivingEntity.class)
public abstract class DokuImmunityMixin {
	@Inject(method = "canBeAffected", at = @At("HEAD"), cancellable = true)
	private void minepiece$dokuImmunity(MobEffectInstance effect, CallbackInfoReturnable<Boolean> cir) {
		if (DokuAbilities.immuneTo((LivingEntity) (Object) this, effect.getEffect())) {
			cir.setReturnValue(false);
		}
	}
}
