package minepiece.noah.mixin;

import minepiece.noah.ability.DemonCurse;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.Fluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Un utilisateur de fruit du démon ne sait pas nager : dans l'eau, tant qu'il ne touche pas le fond, la touche de saut ne le
 * fait plus remonter (il coule, voir DemonCurse). Pieds au fond, il peut encore sauter pour sortir d'une eau peu profonde.
 */
@Mixin(LivingEntity.class)
public abstract class FruitSwimMixin {
	@Inject(method = "jumpInLiquid", at = @At("HEAD"), cancellable = true)
	private void minepiece$fruitCannotSwimUp(TagKey<Fluid> fluid, CallbackInfo ci) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (fluid == FluidTags.WATER && !self.onGround() && DemonCurse.cannotSwim(self)) {
			ci.cancel();
		}
	}
}
