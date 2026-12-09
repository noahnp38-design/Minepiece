package minepiece.noah.client.dial.mixin;

import com.mojang.serialization.MapCodec;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderers;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ExtraCodecs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Registre des rendus d'objets spéciaux (privé en 26.3, sans API Fabric) : y ajouter « minepiece:dial ». */
@Mixin(SpecialModelRenderers.class)
public interface SpecialRenderersAccess {
	@Accessor("ID_MAPPER")
	static ExtraCodecs.LateBoundIdMapper<Identifier, MapCodec<? extends SpecialModelRenderer.Unbaked<?>>> minepiece$idMapper() {
		throw new AssertionError();
	}
}
