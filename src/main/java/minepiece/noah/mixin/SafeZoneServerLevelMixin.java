package minepiece.noah.mixin;

import minepiece.noah.world.village.SafeZone;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ExplosionParticleInfo;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Zone sûre du village : pas d'explosion du tout (ni dégâts, ni souffle, ni particules, ni son). */
@Mixin(ServerLevel.class)
public abstract class SafeZoneServerLevelMixin {
	@Inject(method = "explode", at = @At("HEAD"), cancellable = true)
	private void minepiece$safeZoneNoExplosion(Entity source, DamageSource damageSource, ExplosionDamageCalculator calculator,
			double x, double y, double z, float radius, boolean fire, Level.ExplosionInteraction interaction,
			ParticleOptions small, ParticleOptions large, WeightedList<ExplosionParticleInfo> blockParticles,
			Holder<SoundEvent> sound, CallbackInfo ci) {
		if (SafeZone.cancelsExplosion((ServerLevel) (Object) this, x, z)) {
			ci.cancel();
		}
	}
}
