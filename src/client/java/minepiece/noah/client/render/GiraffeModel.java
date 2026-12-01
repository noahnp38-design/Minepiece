package minepiece.noah.client.render;

import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/**
 * Coques de l'hybride du Ushi Ushi no Mi : elles copient la pose du joueur (on ne modifie ici que les ENFANTS des parties
 * du joueur). Deux passes : 0 = tout sauf les sabots, 1 = les sabots seuls (teintés de noir par le Haki de l'Armement).
 */
public class GiraffeModel extends Model<GiraffeModel.State> {
	/**
	 * @param grow taille des coques (0..1, avec rebond pendant la transformation)
	 * @param pass 0 = coques, 1 = sabots
	 * @param age  temps (ticks) pour la queue
	 */
	public record State(float grow, int pass, float age) {}

	private final ModelPart[] shells;
	private final ModelPart[] hooves;
	private final ModelPart tail;

	public GiraffeModel(ModelPart root) {
		super(root, RenderTypes::entityCutout);
		ModelPart body = root.getChild("body");
		this.tail = body.getChild("tail_pivot");
		this.shells = new ModelPart[] {body.getChild("torso"), body.getChild("abs"), body.getChild("socket"), tail,
				root.getChild("right_arm").getChild("shell"), root.getChild("left_arm").getChild("shell"),
				root.getChild("right_leg").getChild("shell"), root.getChild("left_leg").getChild("shell")};
		this.hooves = new ModelPart[] {root.getChild("right_arm").getChild("hoof"), root.getChild("left_arm").getChild("hoof"),
				root.getChild("right_leg").getChild("hoof"), root.getChild("left_leg").getChild("hoof")};
	}

	@Override
	public void setupAnim(State s) {
		float g = Math.max(0.0F, s.grow());
		// les coques gonflent depuis l'intérieur du corps (0,8 -> 1) ; la queue pousse
		float k = 0.8F + 0.2F * g;
		for (ModelPart p : shells) {
			p.visible = s.pass() == 0 && g > 0.04F;
			p.xScale = p.yScale = p.zScale = p == tail ? g : k;
		}
		for (ModelPart p : hooves) {
			p.visible = s.pass() == 1 && g > 0.04F;
			p.xScale = p.yScale = p.zScale = k;
		}
		tail.zRot = (float) Math.sin(s.age() * 0.15F) * 0.15F;
		tail.xRot = 0.5F + (float) Math.sin(s.age() * 0.09F) * 0.08F;
	}
}
