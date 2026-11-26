package minepiece.noah.client.fishman;

import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/**
 * Modèle de l'Homme-Poisson (une espèce). Les parties racines (head, body, right_arm, left_arm) reçoivent la pose du
 * modèle du joueur ; setupAnim n'ajoute que la visibilité et le mouvement des branchies / ailerons (purement visuel).
 */
public class FishmanModel extends Model<FishmanModel.State> {
	/**
	 * Deux passes : BODY (opaque, découpé : mains, avant-bras, ailerons) et GILLS (translucide : branchies posées sur la
	 * tête du joueur, dont le relief laisse voir la peau du skin en dessous).
	 */
	public enum Pass { BODY, GILLS }

	/**
	 * @param age    temps (ticks) pour les mouvements
	 * @param water  0 = hors de l'eau, 1 = immergé (branchies qui s'ouvrent, ailerons qui ondulent)
	 * @param swim   0..1 : nage rapide (pose couchée vanilla) : ondulation plus ample
	 * @param gills  branchies visibles (cachées si une transformation remplace la tête)
	 * @param arms   bras visibles (cachés par ex. par les ailes du Phénix)
	 * @param hands  peau raciale des mains / avant-bras (cachée quand le Haki de l'Armement noircit le skin)
	 */
	public record State(float age, float water, float swim, boolean gills, boolean arms, boolean hands, Pass pass) {}

	private final ModelPart head;
	private final ModelPart[] slitsR = new ModelPart[FishmanModels.GILL_Z.length];
	private final ModelPart[] slitsL = new ModelPart[FishmanModels.GILL_Z.length];
	private final ModelPart body;
	private final ModelPart dorsal;
	private final ModelPart rightArm;
	private final ModelPart leftArm;
	private final ModelPart rightFin;
	private final ModelPart leftFin;
	private final ModelPart rightLeg;
	private final ModelPart leftLeg;

	public FishmanModel(ModelPart root) {
		super(root, RenderTypes::entityCutout);
		this.head = root.getChild("head");
		for (int i = 0; i < slitsR.length; i++) {
			slitsR[i] = head.getChild("slit_r" + i);
			slitsL[i] = head.getChild("slit_l" + i);
		}
		this.body = root.getChild("body");
		this.dorsal = body.getChild("dorsal");
		this.rightArm = root.getChild("right_arm");
		this.leftArm = root.getChild("left_arm");
		this.rightFin = rightArm.getChild("fin");
		this.leftFin = leftArm.getChild("fin");
		this.rightLeg = root.getChild("right_leg");
		this.leftLeg = root.getChild("left_leg");
	}

	public ModelPart rightArm() {
		return rightArm;
	}

	public ModelPart leftArm() {
		return leftArm;
	}

	@Override
	public void setupAnim(State s) {
		boolean gillPass = s.pass() == Pass.GILLS;
		rightLeg.visible = false;
		leftLeg.visible = false;

		// ---- branchies : sous l'eau les fentes s'élargissent en vague, de l'oreille vers la nuque (respiration)
		head.visible = gillPass && s.gills();
		for (int i = 0; i < slitsR.length; i++) {
			float open = 1.0F + s.water() * 0.9F * (0.5F + 0.5F * (float) Math.sin(s.age() * 0.21F - i * 0.75F));
			slitsR[i].zScale = open;
			slitsL[i].zScale = open;
		}

		// ---- torse : l'aileron dorsal ondule doucement (plus ample en nage rapide)
		body.visible = !gillPass;
		float sway = 0.015F + s.water() * (0.07F + 0.08F * s.swim());
		dorsal.yRot = sway * (float) Math.sin(s.age() * (0.12F + 0.1F * s.swim()));
		dorsal.xRot = -0.04F * s.swim();

		// ---- bras
		rightArm.visible = s.arms() && !gillPass;
		leftArm.visible = s.arms() && !gillPass;
		rightArm.skipDraw = !s.hands();
		leftArm.skipDraw = !s.hands();
		float flutter = s.water() * 0.12F * (float) Math.sin(s.age() * 0.3F);
		rightFin.yRot = -FishmanModels.ARM_FIN_YAW - flutter;
		leftFin.yRot = FishmanModels.ARM_FIN_YAW + flutter;
	}
}
