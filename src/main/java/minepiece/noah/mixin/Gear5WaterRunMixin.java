package minepiece.noah.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Gear 5 : au-dessus d'une vitesse horizontale, le joueur transformé court sur l'eau (la surface le porte comme un tapis
 * élastique) ; en dessous, la faiblesse du fruit face à l'eau revient (Gear5Movement.canRunOnWater).
 */
@Mixin(LivingEntity.class)
public abstract class Gear5WaterRunMixin {
	@Inject(method = "canStandOnFluid", at = @At("HEAD"), cancellable = true)
	private void minepiece$gear5WaterRun(FluidState fluid, CallbackInfoReturnable<Boolean> cir) {
		if (minepiece.noah.ability.gomu.gear5.Gear5Movement.canRunOnWater((LivingEntity) (Object) this, fluid)) {
			cir.setReturnValue(true);
		}
	}
}
