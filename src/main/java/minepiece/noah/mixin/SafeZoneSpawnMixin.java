package minepiece.noah.mixin;

import minepiece.noah.world.village.SafeZone;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.NaturalSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Zone sûre du village : aucune apparition naturelle de monstre hostile. */
@Mixin(NaturalSpawner.class)
public abstract class SafeZoneSpawnMixin {
	@Inject(method = "isValidPositionForMob", at = @At("HEAD"), cancellable = true)
	private static void minepiece$safeZoneNoMonsters(ServerLevel level, Mob mob, double distance, CallbackInfoReturnable<Boolean> cir) {
		if (SafeZone.deniesSpawn(level, mob)) {
			cir.setReturnValue(false);
		}
	}
}
