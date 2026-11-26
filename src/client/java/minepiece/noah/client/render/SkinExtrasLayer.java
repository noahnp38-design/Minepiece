package minepiece.noah.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;

/**
 * Accessoires d'un PNJ « skin » (cape, chapeau, col, épaulettes, griffes…) : un second modèle de la même classe que
 * le skin, cuit depuis un squelette identique (SkinMesh.skeleton) qui ne contient que les accessoires, avec sa propre
 * texture. Comme il est animé par le même code et le même état, il suit exactement le skin.
 */
public class SkinExtrasLayer<S extends LivingEntityRenderState, M extends EntityModel<S>> extends RenderLayer<S, M> {
	private final EntityModel<S> extras;
	private final Identifier texture;

	public SkinExtrasLayer(RenderLayerParent<S, M> parent, EntityModel<S> extras, Identifier texture) {
		super(parent);
		this.extras = extras;
		this.texture = texture;
	}

	public EntityModel<S> model() {
		return this.extras;
	}

	public Identifier texture() {
		return this.texture;
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, S state, float yRot, float xRot) {
		renderColoredCutoutModel(this.extras, this.texture, poseStack, collector, light, state, -1, 1);
	}
}
