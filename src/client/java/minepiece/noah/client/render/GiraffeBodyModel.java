package minepiece.noah.client.render;

import minepiece.noah.ability.giraffe.GiraffeAnim;
import minepiece.noah.ability.giraffe.GiraffeMoves;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/**
 * Corps de la girafe complète (le cou et la tête sont dessinés à part, GiraffeFx). Amble de girafe (les deux pattes d'un
 * même côté avancent ensemble), poses des techniques tirées des
 * tables posées dans Blender (GiraffeMoves). Deux passes : 0 = corps, 1 = sabots seuls (Haki de l'Armement).
 * Tout vient de State : le rendu est identique pour tous les clients.
 */
public class GiraffeBodyModel extends Model<GiraffeBodyModel.State> {
	/**
	 * @param grow      taille (0..1, rebond à la transformation)
	 * @param walkPos   position de marche, walkSpeed vitesse de marche
	 * @param age       temps (ticks)
	 * @param anim      attaque en cours (GiraffeAnim.ANIM_*), t son temps (ticks) ou -1
	 * @param pass      0 = corps, 1 = sabots
	 */
	public record State(float grow, float walkPos, float walkSpeed, float age, int anim, float t, int pass) {}

	private final ModelPart torso;
	private final ModelPart hump;
	private final ModelPart tailPivot;
	private final ModelPart tail;
	private final ModelPart tuft;
	private final ModelPart[] legs;
	private final ModelPart[] shins;
	private final ModelPart[] hooves;

	public GiraffeBodyModel(ModelPart root) {
		super(root, RenderTypes::entityCutout);
		this.torso = root.getChild("torso");
		this.hump = torso.getChild("hump");
		this.tailPivot = torso.getChild("tail_pivot");
		this.tail = tailPivot.getChild("tail");
		this.tuft = tailPivot.getChild("tuft");
		String[] names = {"leg_fr", "leg_fl", "leg_br", "leg_bl"};
		this.legs = new ModelPart[4];
		this.shins = new ModelPart[4];
		this.hooves = new ModelPart[4];
		for (int i = 0; i < 4; i++) {
			legs[i] = root.getChild(names[i]);
			shins[i] = legs[i].getChild("shin");
			hooves[i] = shins[i].getChild("hoof");
		}
	}

	private static float sm(float a, float b, float x) {
		float t = Math.max(0.0F, Math.min(1.0F, (x - a) / (b - a)));
		return t * t * (3.0F - 2.0F * t);
	}

	@Override
	public void setupAnim(State s) {
		resetPose();
		boolean hoofPass = s.pass() == 1;
		for (ModelPart p : new ModelPart[] {torso, hump, tail, tuft}) {
			p.skipDraw = hoofPass;
		}
		for (int i = 0; i < 4; i++) {
			legs[i].skipDraw = hoofPass;
			shins[i].skipDraw = hoofPass;
			hooves[i].visible = hoofPass;
		}

		// taille : on grandit depuis le sol (les sabots restent posés)
		float g = Math.max(0.05F, s.grow());
		root.xScale = root.yScale = root.zScale = g;
		root.y = 24.0F * (1.0F - g);

		// amble : patte avant et patte arrière d'un même côté ensemble ; le genou plie quand la patte revient
		float phase = s.walkPos() * 0.6662F * 0.8F;
		float amp = Math.min(1.0F, s.walkSpeed()) * 0.75F;
		float right = (float) Math.cos(phase) * amp;
		float left = -right;
		float[] swing = {right, left, right, left};
		for (int i = 0; i < 4; i++) {
			legs[i].xRot = swing[i];
			shins[i].xRot = Math.max(0.0F, -swing[i]) * (i < 2 ? 0.9F : -0.7F);
		}
		torso.y += Math.abs((float) Math.sin(phase)) * 0.7F * amp;
		torso.zRot = (float) Math.sin(phase) * 0.03F * amp;
		tailPivot.zRot = (float) Math.sin(s.age() * 0.14F) * 0.22F;
		tailPivot.xRot = 0.6F + (float) Math.sin(s.age() * 0.08F) * 0.1F + amp * 0.3F;

		// Techniques : tronc, pattes et genoux tirés des tables posées dans Blender (GiraffeMoves), mêlés à la marche sur 3 ticks
		// au début et à la fin ; le corps entier (dressé sur les pattes avant d'Amane Dachi...) est placé par AvatarRendererMixin.
		float t = s.t();
		float[][] table = t >= 0.0F ? GiraffeAnim.moves(GiraffeAnim.GIRAFFE, s.anim()) : null;
		float w = table != null ? GiraffeAnim.movesWeight(s.anim(), t) : 0.0F;
		if (w <= 0.0F) {
			return;
		}
		float[] r = GiraffeAnim.sample(table, t, null);
		int o = GiraffeMoves.G_TORSO;
		torso.x += (r[o] - torso.x) * w;
		torso.y += (r[o + 1] - torso.y) * w;
		torso.z += (r[o + 2] - torso.z) * w;
		torso.xRot += (r[o + 3] - torso.xRot) * w;
		torso.yRot += (r[o + 4] - torso.yRot) * w;
		torso.zRot += (r[o + 5] - torso.zRot) * w;
		for (int i = 0; i < 4; i++) {
			int l = GiraffeMoves.G_LEGS + 3 * i;
			legs[i].xRot += (r[l] - legs[i].xRot) * w;
			legs[i].yRot += (r[l + 1] - legs[i].yRot) * w;
			legs[i].zRot += (r[l + 2] - legs[i].zRot) * w;
			shins[i].xRot += (r[GiraffeMoves.G_SHINS + i] - shins[i].xRot) * w;
		}
		// les pattes arrière ruent : la queue fouette
		if (s.anim() == GiraffeAnim.ANIM_AMANE) {
			tailPivot.xRot += 0.9F * w * sm(GiraffeAnim.AMANE_RELEASE - 2, GiraffeAnim.AMANE_RELEASE, t)
					* (1.0F - sm(GiraffeAnim.AMANE_RELEASE + 4, GiraffeAnim.AMANE_RELEASE + 14, t));
		}
	}
}
