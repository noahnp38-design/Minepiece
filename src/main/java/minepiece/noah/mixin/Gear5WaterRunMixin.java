package minepiece.noah.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Gear 5 : au-dessus d'une vitesse horizontale, le joueur transformé court sur l'eau (la surface le porte comme un tapis
 * élastique) ; en dessous, la faiblesse du fruit face à l'eau revient (Gear5Movement.canRunOnWater).
 *
 * Depuis 26.3, la forme porteuse d'un liquide vient de l'entité (getLiquidCollisionShape, vide par défaut, sauf l'arpenteur) :
 * le joueur transformé y donne la hauteur réelle de la surface d'une source d'eau, pour courir dessus sans être « dans
 * l'eau » (sinon il perdrait son sprint). LiquidBlock ne la garde que si canStandOnFluid accepte (eau, vitesse, sprint).
 */
@Mixin(LivingEntity.class)
public abstract class Gear5WaterRunMixin {
	@Unique
	private static final VoxelShape MINEPIECE$WATER_SURFACE = Shapes.box(0.0, 0.0, 0.0, 1.0, 8.0 / 9.0, 1.0);

	@Inject(method = "getLiquidCollisionShape", at = @At("HEAD"), cancellable = true)
	private void minepiece$gear5WaterSurface(CallbackInfoReturnable<VoxelShape> cir) {
		if ((Object) this instanceof Player p && minepiece.noah.ability.gomu.gear5.Gear5.active(p)) {
			cir.setReturnValue(MINEPIECE$WATER_SURFACE);
		}
	}

	@Inject(method = "canStandOnFluid", at = @At("HEAD"), cancellable = true)
	private void minepiece$gear5WaterRun(FluidState fluid, CallbackInfoReturnable<Boolean> cir) {
		if (minepiece.noah.ability.gomu.gear5.Gear5Movement.canRunOnWater((LivingEntity) (Object) this, fluid)) {
			cir.setReturnValue(true);
		}
	}
}
