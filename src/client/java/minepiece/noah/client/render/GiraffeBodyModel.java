package minepiece.noah.client.render;

import minepiece.noah.ability.giraffe.GiraffeAnim;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/**
 * Corps de la girafe complète (le cou et la tête sont dessinés à part, GiraffeFx). Amble de girafe (les deux pattes d'un
 * même côté avancent ensemble), poses des attaques. Deux passes : 0 = corps, 1 = sabots seuls (Haki de l'Armement).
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

		float t = s.t();
		if (t < 0.0F) {
			return;
		}
		switch (s.anim()) {
			case GiraffeAnim.ANIM_SEN -> {
				// la patte avant droite se lève très haut puis frappe le sol
				float up = sm(0, GiraffeAnim.SEN_FIRE - 1, t) * (1.0F - sm(GiraffeAnim.SEN_FIRE - 1, GiraffeAnim.SEN_FIRE + 1, t));
				float stomp = sm(GiraffeAnim.SEN_FIRE - 1, GiraffeAnim.SEN_FIRE + 1, t) * (1.0F - sm(GiraffeAnim.SEN_FIRE + 3, GiraffeAnim.SEN_TICKS, t));
				legs[0].xRot = -1.9F * up - 0.35F * stomp;
				shins[0].xRot = 1.4F * up;
				torso.xRot = 0.12F * up - 0.06F * stomp;
				torso.y -= 1.2F * up;
			}
			case GiraffeAnim.ANIM_BIGAN -> {
				// Kirin Hōdai : la girafe se ramasse (pattes écartées, corps bas qui tremble), puis se fend vers l'avant
				float crouch = sm(0, 8, t) * (1.0F - sm(GiraffeAnim.BIGAN_TICKS - 8, GiraffeAnim.BIGAN_TICKS, t));
				float lunge = sm(GiraffeAnim.BIGAN_HODAI, GiraffeAnim.BIGAN_HODAI + 2, t) * (1.0F - sm(GiraffeAnim.BIGAN_TICKS - 10, GiraffeAnim.BIGAN_TICKS, t));
				float shake = t < GiraffeAnim.BIGAN_HODAI ? (float) Math.sin(t * 2.7F) * 0.35F * sm(4, 10, t) : 0.0F;
				torso.y += 2.0F * crouch + shake;
				torso.z -= 1.8F * lunge;
				for (int i = 0; i < 4; i++) {
					legs[i].zRot = (i % 2 == 0 ? 0.16F : -0.16F) * crouch;
					legs[i].xRot += (i < 2 ? -0.25F : 0.35F) * lunge;
				}
			}
			case GiraffeAnim.ANIM_HENCHI -> {
				float brace = sm(0, 5, t) * (1.0F - sm(GiraffeAnim.HENCHI_TICKS - 6, GiraffeAnim.HENCHI_TICKS, t));
				for (int i = 0; i < 4; i++) {
					legs[i].zRot = (i % 2 == 0 ? 0.2F : -0.2F) * brace;
				}
				legs[0].xRot -= 0.3F * brace;
				legs[1].xRot -= 0.3F * brace;
				torso.xRot = 0.08F * (float) Math.sin(t * 1.6F) * brace;
			}
			case GiraffeAnim.ANIM_AMANE -> {
				// la girafe tourne sur elle-même, pattes écartées ; les pattes arrière ruent au lâcher du cercle
				float splay = sm(4, 12, t) * (1.0F - sm(GiraffeAnim.AMANE_TICKS - 10, GiraffeAnim.AMANE_TICKS, t));
				float kick = sm(GiraffeAnim.AMANE_RELEASE - 2, GiraffeAnim.AMANE_RELEASE, t) * (1.0F - sm(GiraffeAnim.AMANE_RELEASE + 4, GiraffeAnim.AMANE_RELEASE + 12, t));
				for (int i = 0; i < 4; i++) {
					legs[i].zRot = (i % 2 == 0 ? 0.32F : -0.32F) * splay;
				}
				legs[2].xRot = 1.3F * kick;
				legs[3].xRot = 1.3F * kick;
				torso.xRot = -0.18F * kick;
			}
			default -> {}
		}
	}
}
