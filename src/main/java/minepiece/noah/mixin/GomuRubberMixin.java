package minepiece.noah.mixin;

import minepiece.noah.ability.gomu.GomuRubber;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Gomu Gomu no Mi : les boulets (tag minepiece:rubber_bounce) rebondissent sur le corps en caoutchouc au lieu de le
 * toucher — même mécanisme que les projectiles renvoyés par le Breeze (le projectile ne touche pas, il est dévié).
 */
@Mixin(Entity.class)
public abstract class GomuRubberMixin {
	@Inject(method = "deflection", at = @At("HEAD"), cancellable = true)
	private void minepiece$rubberBounce(Projectile projectile, CallbackInfoReturnable<ProjectileDeflection> cir) {
		if (GomuRubber.bounces((Entity) (Object) this, projectile)) {
			cir.setReturnValue(GomuRubber.DEFLECTION);
		}
	}
}
