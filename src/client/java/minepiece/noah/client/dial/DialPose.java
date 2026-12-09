package minepiece.noah.client.dial;

import java.util.HashMap;
import java.util.Map;
import minepiece.noah.dial.DialAnim;
import minepiece.noah.dial.DialCombat;
import minepiece.noah.dial.DialGear;
import minepiece.noah.dial.DialRules;
import minepiece.noah.dial.DialSource;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Pose du corps pendant l'utilisation d'un Dial (animations Blender, DialAnims) :
 *  - le temps vient de l'action envoyée par le serveur (DialGear.ACTION : début en ticks de jeu) → l'animation est
 *    calée sur les ticks du serveur (3 images par tick) et identique pour tous les joueurs qui regardent ;
 *  - le torse tourne autour de la taille et emporte la tête et les bras ; les bras de l'animation remplacent ceux de
 *    Minecraft, les jambes s'ajoutent (marche) ; la main du Dial est la main droite de l'animation, mise en miroir si
 *    le Dial est dans la main gauche ;
 *  - Reject Dial : charge (ticks 0..14), relâche (14..16), contrecoup (16..) enchaînés ;
 *  - fondu de 4 ticks à l'entrée et à la sortie ;
 *  - Dial utilisé depuis un emplacement : il est dessiné dans la main pendant l'action (comme un objet tenu).
 * Appliqué à la fin de HumanoidModel.setupAnim : l'armure suit.
 */
public final class DialPose {
	private DialPose() {}

	public static final RenderStateDataKey<View> KEY = RenderStateDataKey.create(() -> "minepiece dial pose");
	private static final Vector3f WAIST = new Vector3f(0, 12, 0);
	private static final int FADE = 4;

	/** Ce que le rendu d'un joueur retient : canaux de l'animation, poids, miroir, masque. */
	public static final class View {
		public final float[] ch = new float[DialAnims.CHANNELS];
		public float weight;
		public boolean mirror;
		public boolean armR, armL, torso, legs;
	}

	/** Dernière pose vue par joueur (fondu de sortie quand l'action s'arrête). */
	private static final Map<Integer, Last> LAST = new HashMap<>();

	private record Last(DialAnims.Clip clip, float frame, boolean mirror, double endTime) {}

	public static void clear() {
		LAST.clear();
	}

	/** Remplit l'état de rendu du joueur (appelé à la fin d'AvatarRenderer.extractRenderState). */
	public static void extract(Player p, AvatarRenderState state, float partial) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return;
		}
		double now = mc.level.getGameTime() + partial;
		DialGear.Action a = DialGear.action(p);
		View v = null;
		if (a != null && a.dialAnim() != null) {
			float t = (float) Math.max(0.0, now - a.start());
			DialAnims.Clip clip;
			float local = t;
			if (a.dialAnim() == DialAnim.REJECT_RELEASE) {
				if (t < DialRules.REJECT_HIT) {
					clip = DialAnims.get(DialAnim.REJECT_CHARGE);
				} else if (t < DialRules.REJECT_RECOIL) {
					clip = DialAnims.get(DialAnim.REJECT_RELEASE);
					local = t - DialRules.REJECT_HIT;
				} else {
					clip = DialAnims.get(DialAnim.REJECT_RECOIL);
					local = t - DialRules.REJECT_RECOIL;
				}
			} else {
				clip = DialAnims.get(a.dialAnim());
			}
			float frame = clip.frameAt(local);
			boolean mirror = DialCombat.arm(p, a.dialSource()) == HumanoidArm.LEFT;
			v = view(clip, frame, mirror, Mth.clamp(t / FADE, 0.0F, 1.0F));
			LAST.put(p.getId(), new Last(clip, frame, mirror, now));
			// Dial d'un emplacement : dans la main du Dial pendant l'action
			DialSource src = a.dialSource();
			if (src != null && src.isSlot()) {
				ItemStack dial = DialGear.slots(p).get(src.slot());
				if (!dial.isEmpty()) {
					HumanoidArm arm = mirror ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
					if (arm == HumanoidArm.RIGHT) {
						state.rightHandItemStack = dial;
						mc.getItemModelResolver().updateForLiving(state.rightHandItemState, dial, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, p);
					} else {
						state.leftHandItemStack = dial;
						mc.getItemModelResolver().updateForLiving(state.leftHandItemState, dial, ItemDisplayContext.THIRD_PERSON_LEFT_HAND, p);
					}
				}
			}
		} else {
			Last l = LAST.get(p.getId());
			if (l != null) {
				float k = 1.0F - (float) (now - l.endTime) / FADE;
				if (k <= 0.0F) {
					LAST.remove(p.getId());
				} else {
					v = view(l.clip, l.frame, l.mirror, k);
				}
			}
		}
		state.setData(KEY, v);
	}

	private static View view(DialAnims.Clip clip, float frame, boolean mirror, float weight) {
		View v = new View();
		clip.sample(frame, v.ch);
		v.weight = weight;
		v.mirror = mirror;
		v.armR = mirror ? clip.armL : clip.armR;
		v.armL = mirror ? clip.armR : clip.armL;
		v.torso = clip.torso;
		v.legs = clip.legs;
		if (mirror) {
			float[] c = v.ch;
			float rx = c[DialAnims.ARM_R], ry = c[DialAnims.ARM_R + 1], rz = c[DialAnims.ARM_R + 2];
			c[DialAnims.ARM_R] = c[DialAnims.ARM_L];
			c[DialAnims.ARM_R + 1] = -c[DialAnims.ARM_L + 1];
			c[DialAnims.ARM_R + 2] = -c[DialAnims.ARM_L + 2];
			c[DialAnims.ARM_L] = rx;
			c[DialAnims.ARM_L + 1] = -ry;
			c[DialAnims.ARM_L + 2] = -rz;
			c[DialAnims.TORSO_Y] = -c[DialAnims.TORSO_Y];
			c[DialAnims.TORSO_Z] = -c[DialAnims.TORSO_Z];
			c[DialAnims.HEAD_Y] = -c[DialAnims.HEAD_Y];
			float lr = c[DialAnims.LEG_R];
			c[DialAnims.LEG_R] = c[DialAnims.LEG_L];
			c[DialAnims.LEG_L] = lr;
		}
		return v;
	}

	/** Applique la pose (fin de HumanoidModel.setupAnim). */
	public static void apply(HumanoidModel<?> model, HumanoidRenderState state) {
		View v = state.getData(KEY);
		if (v == null || v.weight <= 0.0F) {
			return;
		}
		float k = v.weight;
		float[] c = v.ch;
		Quaternionf torso = v.torso
				? new Quaternionf().rotationZYX(c[DialAnims.TORSO_Z] * k, c[DialAnims.TORSO_Y] * k, c[DialAnims.TORSO_X] * k)
				: new Quaternionf();
		float sink = (v.torso ? c[DialAnims.ROOT_Y] : 0.0F) * k;
		// tête : portée par le torse, l'animation s'ajoute au regard
		carry(model.head, torso, sink);
		Quaternionf head = new Quaternionf(torso).mul(rot(model.head)).rotateY(c[DialAnims.HEAD_Y] * k).rotateX(c[DialAnims.HEAD_X] * k);
		set(model.head, head);
		// bras : position portée par le torse ; rotation de l'animation (mélangée avec Minecraft pendant le fondu)
		arm(model.rightArm, torso, sink, v.armR, c, DialAnims.ARM_R, k);
		arm(model.leftArm, torso, sink, v.armL, c, DialAnims.ARM_L, k);
		// torse
		carry(model.body, torso, sink);
		set(model.body, new Quaternionf(torso).mul(rot(model.body)));
		// jambes : s'ajoutent à la marche
		if (v.legs) {
			model.rightLeg.xRot += c[DialAnims.LEG_R] * k;
			model.leftLeg.xRot += c[DialAnims.LEG_L] * k;
		}
	}

	private static void arm(ModelPart part, Quaternionf torso, float sink, boolean animated, float[] c, int i, float k) {
		carry(part, torso, sink);
		Quaternionf vanilla = rot(part);
		Quaternionf q;
		if (animated) {
			Quaternionf anim = new Quaternionf(torso).mul(new Quaternionf().rotationZYX(c[i + 2], c[i + 1], c[i]));
			q = new Quaternionf(new Quaternionf(torso).mul(vanilla)).slerp(anim, k);
		} else {
			q = new Quaternionf(torso).mul(vanilla);
		}
		set(part, q);
	}

	/** Déplace le pivot d'une partie avec le torse (rotation autour de la taille) et l'enfoncement. */
	private static void carry(ModelPart part, Quaternionf torso, float sink) {
		Vector3f p = new Vector3f(part.x, part.y, part.z).sub(WAIST).rotate(torso).add(WAIST);
		part.x = p.x;
		part.y = p.y + sink;
		part.z = p.z;
	}

	private static Quaternionf rot(ModelPart p) {
		return new Quaternionf().rotationZYX(p.zRot, p.yRot, p.xRot);
	}

	private static void set(ModelPart p, Quaternionf q) {
		Vector3f e = q.getEulerAnglesZYX(new Vector3f());
		p.xRot = e.x;
		p.yRot = e.y;
		p.zRot = e.z;
	}

	/**
	 * Point de la main du Dial dans le monde, d'après la pose de l'animation (même calcul que le rendu du joueur :
	 * rotation du corps, échelle 15/16, modèle retourné) : les effets sortent de la vraie coquille, pas d'un point fixe.
	 * Sans animation : point devant le regard (DialCombat.emission).
	 */
	public static Vec3 hand(Player p, DialSource src, float partial) {
		Minecraft mc = Minecraft.getInstance();
		DialGear.Action a = DialGear.action(p);
		boolean firstPerson = p == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson();
		Vec3 eye = p.getEyePosition(partial);
		if (firstPerson || a == null || mc.level == null) {
			return fallback(p, src, partial);
		}
		float t = (float) Math.max(0.0, mc.level.getGameTime() + partial - a.start());
		DialAnims.Clip clip = DialAnims.get(a.dialAnim() == DialAnim.REJECT_RELEASE
				? (t < DialRules.REJECT_HIT ? DialAnim.REJECT_CHARGE : t < DialRules.REJECT_RECOIL ? DialAnim.REJECT_RELEASE : DialAnim.REJECT_RECOIL)
				: a.dialAnim());
		float local = a.dialAnim() == DialAnim.REJECT_RELEASE ? (t < DialRules.REJECT_HIT ? t : t < DialRules.REJECT_RECOIL ? t - DialRules.REJECT_HIT : t - DialRules.REJECT_RECOIL) : t;
		boolean mirror = DialCombat.arm(p, a.dialSource()) == HumanoidArm.LEFT;
		View v = view(clip, clip.frameAt(local), mirror, 1.0F);
		float[] c = v.ch;
		Quaternionf torso = new Quaternionf().rotationZYX(c[DialAnims.TORSO_Z], c[DialAnims.TORSO_Y], c[DialAnims.TORSO_X]);
		float side = mirror ? 1.0F : -1.0F;
		Vector3f pivot = new Vector3f(5.0F * side, 2.0F, 0.0F).sub(WAIST).rotate(torso).add(WAIST).add(0, c[DialAnims.ROOT_Y], 0);
		int i = mirror ? DialAnims.ARM_L : DialAnims.ARM_R;
		Quaternionf armRot = new Quaternionf(torso).mul(new Quaternionf().rotationZYX(c[i + 2], c[i + 1], c[i]));
		// la coquille : un peu sous la main, devant la paume (repère du bras), comme un objet tenu
		Vector3f grip = new Vector3f(side, 11.5F, -2.5F).rotate(armRot).add(pivot);
		// modèle -> monde : px/16, échelle du joueur 15/16, retourné (x et y), tourné selon le corps
		float bodyYaw = Mth.rotLerp(partial, p.yBodyRotO, p.yBodyRot);
		Vector3f w = new Vector3f(-grip.x / 16.0F, -(grip.y / 16.0F - 1.501F), grip.z / 16.0F).mul(0.9375F);
		w.rotateY((180.0F - bodyYaw) * Mth.DEG_TO_RAD);
		Vec3 base = p.getPosition(partial);
		Vec3 out = base.add(w.x, w.y, w.z);
		return out.distanceToSqr(eye) > 9.0 ? fallback(p, src, partial) : out;
	}

	private static Vec3 fallback(Player p, DialSource src, float partial) {
		Vec3 look = p.getViewVector(partial);
		Vec3 eye = p.getEyePosition(partial);
		Vec3 right = look.cross(new Vec3(0, 1, 0));
		if (right.lengthSqr() < 1.0E-4) {
			right = new Vec3(1, 0, 0);
		}
		right = right.normalize();
		boolean left = src != null && DialCombat.arm(p, src) == HumanoidArm.LEFT;
		return eye.add(look.scale(0.75)).add(right.scale(left ? -0.36 : 0.36)).add(0, -0.32, 0);
	}
}
