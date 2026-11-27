package minepiece.noah.mixin;

import minepiece.noah.ability.LogiaProtection;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Logia : les projectiles de Minecraft (flèches, tridents, boules de neige...) traversent le corps du joueur au lieu de
 * rebondir dessus — ils ne peuvent pas le toucher et continuent leur route. Au passage, l'élément du fruit le montre
 * (fumée, flammes, électricité, glace : LogiaProtection.passThrough).
 */
@Mixin(Projectile.class)
public abstract class ProjectileLogiaMixin {
	@Inject(method = "canHitEntity", at = @At("HEAD"), cancellable = true)
	private void minepiece$logiaPassThrough(Entity target, CallbackInfoReturnable<Boolean> cir) {
		Projectile self = (Projectile) (Object) this;
		if (!LogiaProtection.passesThrough(target, self)) {
			return;
		}
		if (target instanceof ServerPlayer player && !self.level().isClientSide()) {
			// effet seulement quand le projectile traverse vraiment le corps pendant ce tick (pas en passant à côté)
			Vec3 pos = self.position();
			Vec3 v = self.getDeltaMovement();
			AABB body = player.getBoundingBox().inflate(0.2);
			if (body.contains(pos) || body.clip(pos, pos.add(v)).isPresent()) {
				Vec3 at = body.clip(pos, pos.add(v)).orElse(pos);
				Vec3 dir = v.lengthSqr() < 1.0E-6 ? player.getLookAngle().scale(-1) : v.normalize();
				LogiaProtection.passThrough(player, at, dir);
			}
		}
		cir.setReturnValue(false);
	}
}
