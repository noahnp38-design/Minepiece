package minepiece.noah.mixin;

import minepiece.noah.world.village.SafeZone;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Zone sûre du village : pas de pose de blocs (les portes, coffres... restent utilisables bloc en main). */
@Mixin(BlockItem.class)
public abstract class SafeZoneBlockItemMixin {
	@Inject(method = "place", at = @At("HEAD"), cancellable = true)
	private void minepiece$safeZoneNoPlacing(BlockPlaceContext context, CallbackInfoReturnable<InteractionResult> cir) {
		if (SafeZone.deniesPlacement(context.getLevel(), context.getClickedPos(), context.getPlayer())) {
			cir.setReturnValue(InteractionResult.FAIL);
		}
	}
}
