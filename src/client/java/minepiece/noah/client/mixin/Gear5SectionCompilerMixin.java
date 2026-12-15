package minepiece.noah.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import minepiece.noah.client.gomu.gear5.TerrainClaims;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Gear 5, terrain élastique : pendant la construction du maillage d'une section, les blocs réservés par TerrainClaims
 * n'émettent aucune face (ils sont redessinés déformés par ElasticTerrain). Sans réservation, le modèle d'origine est
 * rendu tel quel (aucun coût).
 */
@Mixin(SectionCompiler.class)
public abstract class Gear5SectionCompilerMixin {
	@ModifyExpressionValue(method = "compile", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/block/BlockStateModelSet;get(Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/client/renderer/block/dispatch/BlockStateModel;"))
	private BlockStateModel minepiece$gear5Claims(BlockStateModel model) {
		return TerrainClaims.wrap(model);
	}
}
