package minepiece.noah.mixin;

import java.util.List;

import minepiece.noah.world.shells.ShellsTownProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Explosions à Shells Town : les blocs de l'île sont retirés de la liste des blocs détruits, AVANT que l'explosion ne
 * lâche leurs objets ou n'allume la TNT. Les dégâts aux créatures et joueurs restent normaux.
 */
@Mixin(ServerExplosion.class)
public abstract class ExplosionProtectionMixin {
	@Inject(method = "calculateExplodedPositions", at = @At("RETURN"), cancellable = true)
	private void minepiece$protectShellsTown(CallbackInfoReturnable<List<BlockPos>> cir) {
		ServerExplosion self = (ServerExplosion) (Object) this;
		List<BlockPos> list = cir.getReturnValue();
		if (list == null || list.isEmpty()) {
			return;
		}
		List<BlockPos> kept = new java.util.ArrayList<>(list.size());
		for (BlockPos pos : list) {
			if (!ShellsTownProtection.blocks(self.level(), pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState())) {
				kept.add(pos);
			}
		}
		if (kept.size() != list.size()) {
			cir.setReturnValue(kept);
		}
	}
}
