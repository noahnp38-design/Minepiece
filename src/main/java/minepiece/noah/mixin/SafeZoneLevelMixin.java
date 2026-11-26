package minepiece.noah.mixin;

import minepiece.noah.world.village.SafeZone;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Zone sûre du village de départ : aucun bloc du village ne peut être détruit ou remplacé (voir SafeZone.blocks). */
@Mixin(Level.class)
public abstract class SafeZoneLevelMixin {
	@Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
			at = @At("HEAD"), cancellable = true)
	private void minepiece$safeZoneSetBlock(BlockPos pos, BlockState state, int flags, int recursion, CallbackInfoReturnable<Boolean> cir) {
		if (SafeZone.blocks((Level) (Object) this, pos, state)) {
			cir.setReturnValue(false);
		}
	}

	/** destroyBlock lâche les objets AVANT de retirer le bloc : arrêté dès le début (sinon objets dupliqués). */
	@Inject(method = "destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;I)Z",
			at = @At("HEAD"), cancellable = true)
	private void minepiece$safeZoneDestroy(BlockPos pos, boolean drop, Entity breaker, int recursion, CallbackInfoReturnable<Boolean> cir) {
		if (SafeZone.blocks((Level) (Object) this, pos, Blocks.AIR.defaultBlockState())) {
			cir.setReturnValue(false);
		}
	}
}
