package minepiece.noah.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.MinePiece;
import minepiece.noah.client.giraffe.GiraffeFx;
import minepiece.noah.client.giraffe.GiraffeVis;
import net.fabricmc.fabric.api.client.rendering.v1.ArmorRenderer;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

/**
 * Couche de rendu du Ushi Ushi no Mi : coques de l'hybride (copient la pose du joueur) et corps de la girafe complète
 * (remplace le corps du joueur). Le cou et la tête suivent la courbe partagée avec le serveur : ils sont dessinés par
 * GiraffeFx (rendu du monde), pour tous les joueurs et aussi en vue à la première personne.
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public class GiraffeLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	public static final Identifier TEXTURE = MinePiece.id("textures/entity/giraffe.png");
	/** Même disposition, sabots et museau noircis par le Haki de l'Armement. */
	public static final Identifier TEXTURE_HAKI = MinePiece.id("textures/entity/giraffe_haki.png");

	private final GiraffeModel hybrid;
	private final GiraffeBodyModel giraffe;
	/** Bras de l'hybride à la première personne (un modèle par bras : chacun n'est dessiné qu'une fois par image). */
	private static net.minecraft.client.model.Model<Integer> firstRight;
	private static net.minecraft.client.model.Model<Integer> firstLeft;

	/**
	 * Première personne : coque tachetée et sabot carré de l'hybride par-dessus le bras du joueur (même pose que le bras
	 * dessiné par le jeu). grow = taille des coques (transformation), haki : sabot noirci.
	 */
	public static void submitFirstPerson(PoseStack poseStack, SubmitNodeCollector collector, int light,
			net.minecraft.client.model.geom.ModelPart arm, boolean right, float grow, float haki) {
		if (grow < 0.05F) {
			return;
		}
		if (firstRight == null) {
			firstRight = armModel(true);
			firstLeft = armModel(false);
		}
		net.minecraft.client.model.Model<Integer> model = right ? firstRight : firstLeft;
		net.minecraft.client.model.geom.ModelPart part = model.root().getChild(right ? "right_arm" : "left_arm");
		part.loadPose(arm.storePose());
		float k = 0.8F + 0.2F * Math.min(1.0F, grow);
		for (net.minecraft.client.model.geom.ModelPart c : new net.minecraft.client.model.geom.ModelPart[] {part.getChild("shell"), part.getChild("hoof")}) {
			c.xScale = c.yScale = c.zScale = k;
		}
		collector.order(1).submitModel(model, 0, poseStack, RenderTypes.entityCutout(haki > 0.5F ? TEXTURE_HAKI : TEXTURE), light,
				OverlayTexture.NO_OVERLAY, 0xFFFFFFFF, null, 0);
	}

	private static net.minecraft.client.model.Model<Integer> armModel(boolean right) {
		net.minecraft.client.model.geom.ModelPart root = GiraffeModels.hybrid().bakeRoot();
		for (String name : new String[] {"head", "body", "right_leg", "left_leg", right ? "left_arm" : "right_arm"}) {
			root.getChild(name).visible = false;
		}
		return new net.minecraft.client.model.Model<Integer>(root, RenderTypes::entityCutout) {
			@Override
			public void setupAnim(Integer state) {
				// la pose est copiée du bras du joueur au moment du dessin (submitFirstPerson)
			}
		};
	}

	public GiraffeLayer(AvatarRenderer renderer, EntityRendererProvider.Context context) {
		super(renderer);
		this.hybrid = new GiraffeModel(context.bakeLayer(GiraffeModels.HYBRID));
		this.giraffe = new GiraffeBodyModel(context.bakeLayer(GiraffeModels.GIRAFFE));
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector nodeCollector, int light,
			AvatarRenderState state, float yRot, float xRot) {
		GiraffeRenderData.View view = state.getData(GiraffeRenderData.VIEW);
		if (view == null || !view.active() || view.realInvisible()) {
			return;
		}
		GiraffeVis v = view.vis();
		OrderedSubmitNodeCollector ordered = nodeCollector.order(1);

		// Girafe complète : remplace entièrement le corps du joueur (2 passes : corps, sabots teintés par le Haki).
		if (v.growG() > 0.01F) {
			for (int pass = 0; pass < 2; pass++) {
				GiraffeBodyModel.State ms = new GiraffeBodyModel.State(v.growG(), state.walkAnimationPos, state.walkAnimationSpeed,
						state.ageInTicks, v.anim(), v.animTime(), pass);
				ordered.submitModel(this.giraffe, ms, poseStack, RenderTypes.entityCutout(TEXTURE), light, OverlayTexture.NO_OVERLAY,
						pass == 1 ? GiraffeFx.hakiTint(view.haki()) : 0xFFFFFFFF, null, state.outlineColor);
			}
		}

		// Hybride : coques qui suivent la pose du joueur (torse, bras, jambes, sabots, queue).
		if (v.growH() > 0.01F && v.showPlayer()) {
			for (int pass = 0; pass < 2; pass++) {
				Identifier tex = pass == 1 && view.haki() > 0.5F ? TEXTURE_HAKI : TEXTURE;
				ArmorRenderer.submitTransformCopyingModel(this.getParentModel(), state, this.hybrid,
						new GiraffeModel.State(v.growH(), pass, state.ageInTicks), true, ordered, poseStack,
						RenderTypes.entityCutout(tex), light, OverlayTexture.NO_OVERLAY, state.outlineColor);
			}
		}
	}
}
