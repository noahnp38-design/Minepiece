package minepiece.noah.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Gear 5, course sur l'eau : la surface « porteuse » de l'eau (vanilla : un demi-bloc, les pieds du joueur seraient sous
 * l'eau, il serait « dans l'eau » et perdrait son sprint) est remontée au niveau réel de la surface de l'eau pour le joueur
 * transformé qui court (Gear5Movement.canRunOnWater a déjà accepté la porteuse).
 */
@Mixin(LiquidBlock.class)
public abstract class Gear5WaterSurfaceMixin {
	@Unique
	private static final VoxelShape MINEPIECE$SURFACE = Shapes.box(0.0, 0.0, 0.0, 1.0, 8.0 / 9.0, 1.0);

	@Inject(method = "getCollisionShape", at = @At("RETURN"), cancellable = true)
	private void minepiece$gear5WaterSurface(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx,
			CallbackInfoReturnable<VoxelShape> cir) {
		if (cir.getReturnValue().isEmpty() || !(ctx instanceof EntityCollisionContext ec) || !(ec.getEntity() instanceof Player p)
				|| !state.getFluidState().is(FluidTags.WATER) || !minepiece.noah.ability.gomu.gear5.Gear5.active(p)) {
			return;
		}
		if (ctx.isAbove(MINEPIECE$SURFACE, pos, true)) {
			cir.setReturnValue(MINEPIECE$SURFACE);
		}
	}
}
