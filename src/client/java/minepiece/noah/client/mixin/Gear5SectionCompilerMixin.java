package minepiece.noah.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.vertex.VertexSorting;
import minepiece.noah.client.gomu.gear5.TerrainClaims;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import org.spongepowered.asm.mixin.Mixin;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Gear 5, terrain élastique : pendant la construction du maillage d'une section, les blocs réservés par TerrainClaims
 * n'émettent aucune face (ils sont redessinés déformés par ElasticTerrain). Sans réservation, le modèle d'origine est
 * rendu tel quel (aucun coût). Le numéro des réservations lu par chaque construction est noté : un bloc libéré reste
 * dessiné par ElasticTerrain jusqu'à ce que sa section ait vraiment été reconstruite sans le masquer (sinon un trou).
 */
@Mixin(SectionCompiler.class)
public abstract class Gear5SectionCompilerMixin {
	@Inject(method = "compile", at = @At("HEAD"))
	private void minepiece$gear5CompileStart(SectionPos section, RenderSectionRegion region, VertexSorting sorting,
			SectionBufferBuilderPack pack, CallbackInfoReturnable<SectionCompiler.Results> cir) {
		TerrainClaims.compileStart();
	}

	@Inject(method = "compile", at = @At("RETURN"))
	private void minepiece$gear5CompileEnd(SectionPos section, RenderSectionRegion region, VertexSorting sorting,
			SectionBufferBuilderPack pack, CallbackInfoReturnable<SectionCompiler.Results> cir) {
		TerrainClaims.compileEnd(section);
	}

	@ModifyExpressionValue(method = "compile", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/block/BlockStateModelSet;get(Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/client/renderer/block/dispatch/BlockStateModel;"))
	private BlockStateModel minepiece$gear5Claims(BlockStateModel model) {
		return TerrainClaims.wrap(model);
	}
}
