package minepiece.noah.client.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Un joueur invisible (Suke Suke no Mi) ne laisse aucune particule de course derrière lui. */
@Mixin(Entity.class)
public abstract class NoSprintParticlesMixin {
	@Inject(method = "canSpawnSprintParticle()Z", at = @At("RETURN"), cancellable = true)
	private void minepiece$noSprintParticlesWhenInvisible(CallbackInfoReturnable<Boolean> cir) {
		Entity self = (Entity) (Object) this;
		if (cir.getReturnValueZ() && self instanceof Player && self.isInvisible()) {
			cir.setReturnValue(false);
		}
	}
}
