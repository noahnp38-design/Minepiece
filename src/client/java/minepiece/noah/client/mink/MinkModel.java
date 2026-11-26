package minepiece.noah.client.mink;

import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/**
 * Oreilles et queue de lapin des Minks. La pose de la tête et du torse vient du modèle du joueur ; setupAnim ajoute de
 * petits mouvements (purement visuels) : oreilles qui se balancent et frémissent de temps en temps, couchées vers
 * l'arrière en courant ou accroupi ; queue qui frétille en marchant.
 */
public class MinkModel extends Model<MinkModel.State> {
	/**
	 * @param age      temps (ticks)
	 * @param walkPos  avancement de l'animation de marche (vanilla)
	 * @param walkSpeed vitesse de l'animation de marche (0 = immobile, ~1 = course)
	 * @param crouch   accroupi
	 * @param ears     oreilles visibles (cachées si une transformation remplace la tête)
	 */
	public record State(float age, float walkPos, float walkSpeed, boolean crouch, boolean ears) {}

	private final ModelPart head;
	private final ModelPart earR;
	private final ModelPart earL;
	private final ModelPart earLMid;
	private final ModelPart tail;

	public MinkModel(ModelPart root) {
		super(root, RenderTypes::entityCutout);
		this.head = root.getChild("head");
		this.earR = head.getChild("ear_r");
		this.earL = head.getChild("ear_l");
		this.earLMid = earL.getChild("ear_l_mid");
		this.tail = root.getChild("body").getChild("tail");
	}

	@Override
	public void setupAnim(State s) {
		head.visible = s.ears();
		float t = s.age();
		float speed = Math.min(1.0F, s.walkSpeed());

		// oreilles : balancement lent, couchées vers l'arrière avec la vitesse, encore plus accroupi
		float sway = (float) Math.sin(t * 0.08F) * 0.04F;
		float back = -0.35F * speed - (s.crouch() ? 0.3F : 0.0F);
		float bob = (float) Math.sin(s.walkPos() * 0.6662F * 2.0F) * 0.06F * speed;
		earR.xRot += back + bob;
		earL.xRot += back + bob;
		earR.zRot += sway;
		earL.zRot -= sway;
		// frémissement : un petit coup de l'oreille droite toutes les ~7 s, puis de la gauche
		float c = t % 140.0F;
		if (c < 6.0F) {
			earR.zRot -= (float) Math.sin(c / 6.0F * Math.PI) * 0.22F;
		} else if (c > 70.0F && c < 75.0F) {
			earLMid.zRot += (float) Math.sin((c - 70.0F) / 5.0F * Math.PI) * 0.25F;
		}

		// queue : frétille en marchant, petit tremblement au repos
		tail.yRot = (float) Math.sin(s.walkPos() * 0.6662F) * 0.25F * speed + (float) Math.sin(t * 0.21F) * 0.04F;
		tail.xRot = (float) Math.cos(s.walkPos() * 0.6662F * 2.0F) * 0.08F * speed;
	}
}
