package minepiece.noah.mixin;

import java.util.ArrayList;
import java.util.List;

import minepiece.noah.world.village.SafeZone;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Zone sûre du village : une explosion qui part de la zone ne fait rien ; une explosion voisine épargne les blocs de
 * la zone (retirés de la liste AVANT que l'explosion ne lâche leurs objets ou n'allume la TNT).
 */
@Mixin(ServerExplosion.class)
public abstract class SafeZoneExplosionMixin {
	@Inject(method = "explode", at = @At("HEAD"), cancellable = true)
	private void minepiece$safeZoneCancel(CallbackInfoReturnable<Integer> cir) {
		ServerExplosion self = (ServerExplosion) (Object) this;
		Vec3 c = self.center();
		if (SafeZone.cancelsExplosion(self.level(), c.x, c.z)) {
			cir.setReturnValue(0);
		}
	}

	@Inject(method = "calculateExplodedPositions", at = @At("RETURN"), cancellable = true)
	private void minepiece$safeZoneBlocks(CallbackInfoReturnable<List<BlockPos>> cir) {
		ServerExplosion self = (ServerExplosion) (Object) this;
		List<BlockPos> list = cir.getReturnValue();
		if (list == null || list.isEmpty()) {
			return;
		}
		List<BlockPos> kept = new ArrayList<>(list.size());
		for (BlockPos pos : list) {
			if (!SafeZone.blocks(self.level(), pos, Blocks.AIR.defaultBlockState())) {
				kept.add(pos);
			}
		}
		if (kept.size() != list.size()) {
			cir.setReturnValue(kept);
		}
	}
}
