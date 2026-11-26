package minepiece.noah.mixin;

import minepiece.noah.world.shells.ShellsTownProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Shells Town indestructible : refuse de remplacer ou de détruire un bloc de l'île (voir ShellsTownProtection). */
@Mixin(Level.class)
public abstract class LevelProtectionMixin {
	@Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
			at = @At("HEAD"), cancellable = true)
	private void minepiece$protectSetBlock(BlockPos pos, BlockState state, int flags, int recursion, CallbackInfoReturnable<Boolean> cir) {
		if (ShellsTownProtection.blocks((Level) (Object) this, pos, state)) {
			cir.setReturnValue(false);
		}
	}

	/** destroyBlock lâche les objets AVANT de retirer le bloc : on l'arrête dès le début (sinon objets dupliqués). */
	@Inject(method = "destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;I)Z",
			at = @At("HEAD"), cancellable = true)
	private void minepiece$protectDestroy(BlockPos pos, boolean drop, Entity breaker, int recursion, CallbackInfoReturnable<Boolean> cir) {
		Level level = (Level) (Object) this;
		if (ShellsTownProtection.blocks(level, pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState())) {
			cir.setReturnValue(false);
		}
	}
}
