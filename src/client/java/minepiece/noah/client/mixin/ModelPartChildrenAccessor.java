package minepiece.noah.client.mixin;

import java.util.Map;

import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Pièces filles d'une pièce de modèle, par nom (Amputate de l'Ope Ope no Mi : client/ope/OpeCutPose). */
@Mixin(ModelPart.class)
public interface ModelPartChildrenAccessor {
	@Accessor("children")
	Map<String, ModelPart> minepiece$children();
}
