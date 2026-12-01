package minepiece.noah.client.yami;

import minepiece.noah.ability.yami.YamiPose;
import minepiece.noah.client.moku.MokuAnim;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import org.joml.Vector3f;

/**
 * Animations du joueur pour le Yami Yami no Mi, calculées sur chaque client à partir de la pose synchronisée
 * (YamiPose) : modèle du joueur à la 3e personne et vrais bras à la 1re personne (FirstPersonMokuMixin).
 *  Kurouzu : la main gauche se tend, paume vers la cible, et tremble en tenant le tourbillon ; le buste s'ouvre, appui
 *            sur la jambe arrière ;
 *  Kurouzu, coup de poing : la gauche tient toujours la cible ; le bras droit recule (le buste tourne), puis frappe
 *            d'un coup sec (le buste revient, la jambe droite avance) ; après l'impact, la main gauche lâche.
 */
public final class YamiAnim {
	private YamiAnim() {}

	private static float sm(float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		return k * k * (3.0F - 2.0F * k);
	}

	private static float out(float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		return 1.0F - (1.0F - k) * (1.0F - k);
	}

	private static void set(ModelPart p, float x, float y, float z, float w) {
		p.xRot = Mth.lerp(w, p.xRot, x);
		p.yRot = Mth.lerp(w, p.yRot, y);
		p.zRot = Mth.lerp(w, p.zRot, z);
	}

	// ------------------------------------------------------------------ 3e personne

	/** Pose du modèle du joueur (appelée après l'animation vanilla). */
	public static void pose(HumanoidModel<?> m, int pose, float t) {
		switch (pose) {
			case YamiPose.KUROUZU -> {
				float k = out(t / (YamiPose.KUROUZU_WIND * 0.8F));
				float tremble = t > YamiPose.KUROUZU_WIND ? Mth.sin(t * 2.4F) * 0.035F : 0.0F;
				leftForward(m, k, tremble);
				// bras droit replié, poing prêt
				set(m.rightArm, 0.45F, -0.1F, 0.22F, k * 0.8F);
				m.body.yRot += 0.28F * k;
				m.rightLeg.xRot += 0.22F * k;
				m.leftLeg.xRot += -0.26F * k;
			}
			case YamiPose.KUROUZU_HOLD -> {
				// la gauche tient la cible collée au tourbillon ; le poing droit se serre, le bras se couvre de ténèbres
				float tremble = Mth.sin(t * 2.4F) * 0.035F;
				leftForward(m, 1.0F, tremble);
				float k = sm(t / 4.0F);
				float shake = Mth.sin(t * 3.1F) * 0.03F * k;
				set(m.rightArm, 0.45F + 0.25F * k + shake, -0.1F + 0.15F * k, 0.22F + 0.08F * k, 1.0F);
				m.body.yRot += 0.28F + 0.08F * k;
				m.rightLeg.xRot += 0.22F;
				m.leftLeg.xRot += -0.26F;
			}
			case YamiPose.KUROUZU_PUNCH -> {
				int impact = YamiPose.PUNCH_WIND + YamiPose.PUNCH_HIT;
				// la main gauche tient la cible jusqu'à l'impact, puis la lâche
				float release = sm((t - impact) / 4.0F);
				leftForward(m, 1.0F - release * 0.7F, 0.0F);
				if (t < YamiPose.PUNCH_WIND) {
					// élan : le bras droit recule, le buste tourne
					float k = sm(t / YamiPose.PUNCH_WIND);
					set(m.rightArm, 0.95F, 0.45F, 0.3F, k);
					m.body.yRot += 0.28F + 0.3F * k;
					m.rightLeg.xRot += 0.22F + 0.12F * k;
					m.leftLeg.xRot += -0.26F;
				} else {
					// coup sec vers l'avant
					float k = out((t - YamiPose.PUNCH_WIND) / YamiPose.PUNCH_HIT);
					set(m.rightArm, m.head.xRot - 1.57F, m.head.yRot - 0.05F, 0.0F, Math.max(k, 0.0F));
					m.body.yRot += Mth.lerp(k, 0.58F, -0.38F);
					m.rightLeg.xRot += Mth.lerp(k, 0.34F, -0.3F);
					m.leftLeg.xRot += Mth.lerp(k, -0.26F, 0.24F);
				}
			}
			case YamiPose.BLACK_SUN -> {
				// Soleil Noir : jambes écartées, corps redressé, bras droit levé, paume vers le ciel, sous la sphère ;
				// plus la charge monte, plus le bras vibre et le torse se tend (sans à-coups : tout dépend du temps)
				float k = sm(t / YamiPose.SUN_RAISE);
				float tension = Mth.clamp(t / 100.0F, 0.0F, 1.0F);
				float vib = Mth.sin(t * 2.7F) * 0.045F * tension + Mth.sin(t * 1.3F) * 0.02F * tension;
				m.rightLeg.zRot += 0.17F * k;
				m.leftLeg.zRot -= 0.17F * k;
				m.body.xRot = Mth.lerp(k, m.body.xRot, -0.05F - 0.06F * tension);
				set(m.rightArm, -2.95F + vib, -0.08F, 0.14F + vib * 0.5F, k);
				set(m.leftArm, 0.15F - 0.1F * tension, 0.1F, -0.32F - 0.12F * tension, k);
				m.head.xRot = Mth.lerp(k * 0.5F, m.head.xRot, -0.45F);
			}
			case YamiPose.BLACK_SUN_THROW -> {
				// lancer : le bras droit s'abat vers l'avant, le buste bascule, puis retour à la posture normale
				float swing = out(t / YamiPose.SUN_RELEASE);
				float back = sm((t - YamiPose.SUN_RELEASE - 4) / (YamiPose.SUN_THROW - YamiPose.SUN_RELEASE - 4));
				float k = 1.0F - back;
				set(m.rightArm, Mth.lerp(swing, -2.95F, m.head.xRot - 1.45F), -0.08F, 0.1F, k);
				set(m.leftArm, -0.4F * swing, 0.1F, -0.3F, k);
				m.body.xRot = Mth.lerp(k, m.body.xRot, 0.38F * swing);
				m.rightLeg.xRot += -0.3F * swing * k;
				m.leftLeg.xRot += 0.25F * swing * k;
			}
			case YamiPose.BLACK_HOLE -> blackHolePose(m, out(t / YamiPose.BLACK_HOLE_WIND), t);
			case YamiPose.BLACK_HOLE_END -> blackHolePose(m, 1.0F - sm(t / YamiPose.BLACK_HOLE_RISE), t);
			case YamiPose.TORNADO -> {
				// jambes écartées, torse redressé ; les bras se lèvent au-dessus de la tête, puis poussent vers le vortex
				float k = sm(t / 6.0F);
				float raise = sm(t / YamiPose.TORNADO_RAISE);
				float push = sm((t - YamiPose.TORNADO_RAISE) / 6.0F);
				float pump = t > YamiPose.TORNADO_RAISE ? Mth.sin(t * 0.5F) * 0.12F : 0.0F;
				m.rightLeg.zRot += 0.22F * k;
				m.leftLeg.zRot -= 0.22F * k;
				m.body.xRot = Mth.lerp(k, m.body.xRot, -0.08F);
				m.head.xRot = Mth.lerp(k, m.head.xRot, Math.min(m.head.xRot, -0.15F));
				float ax = Mth.lerp(push, -2.7F * raise, -1.75F + pump);
				float az = Mth.lerp(push, 0.55F * raise, 0.18F);
				set(m.rightArm, ax, -0.1F, az, k);
				set(m.leftArm, ax, 0.1F, -az, k);
			}
			default -> {
			}
		}
	}

	/** Abaissement du corps pour que la main touche le sol (pixels du modèle) ; les pieds s'enfoncent, cachés par le terrain. */
	private static final float BH_DROP = 5.0F;

	/**
	 * Black Hole : le joueur se penche, fléchit les jambes (fente : genou droit en avant, jambe gauche en arrière) et pose
	 * la main droite à plat sur le sol devant lui ; la gauche s'appuie sur le genou, le regard vers la main.
	 * Le vrai accroupi vanilla est demandé en plus (voir AvatarRendererMixin). k : 0 debout .. 1 main au sol.
	 */
	private static void blackHolePose(HumanoidModel<?> m, float k, float t) {
		if (k <= 0.0F) {
			return;
		}
		float press = t > YamiPose.BLACK_HOLE_WIND ? Mth.sin(t * 0.35F) * 0.03F * k : 0.0F;
		float d = BH_DROP * k;
		m.body.y += d;
		m.head.y += d;
		m.rightArm.y += d;
		m.leftArm.y += d;
		m.rightLeg.y += d;
		m.leftLeg.y += d;
		m.body.xRot = Mth.lerp(k, m.body.xRot, 0.62F);
		m.rightLeg.xRot = Mth.lerp(k, m.rightLeg.xRot, -1.05F);
		m.leftLeg.xRot = Mth.lerp(k, m.leftLeg.xRot, 0.75F);
		m.rightLeg.zRot = Mth.lerp(k, m.rightLeg.zRot, 0.08F);
		// bras droit tendu vers le sol, paume à plat (le bras appuie légèrement)
		set(m.rightArm, -0.42F + press, -0.12F, 0.06F, k);
		set(m.leftArm, -0.95F, 0.4F, -0.12F, k);
		m.head.xRot = Mth.lerp(k, m.head.xRot, 0.55F);
	}

	/** Le joueur est-il accroupi (rendu) pour cette pose à cet instant ? */
	public static boolean blackHoleCrouch(int pose, float t) {
		return pose == YamiPose.BLACK_HOLE || pose == YamiPose.BLACK_HOLE_END && t < YamiPose.BLACK_HOLE_RISE * 0.6F;
	}

	/** Bras gauche tendu dans la direction du regard (k : avancement 0..1), léger tremblement. */
	private static void leftForward(HumanoidModel<?> m, float k, float tremble) {
		set(m.leftArm, m.head.xRot - 1.57F + tremble, m.head.yRot + 0.12F - tremble * 0.6F, 0.0F, k);
	}

	// ------------------------------------------------------------------ 1re personne : bras (repère de la vue, bras DROIT)

	private static final MokuAnim.Arm REST = arm(0.50F, -0.82F, -0.66F, 0.26F, 0.38F, -0.44F);
	private static final MokuAnim.Arm BACK = arm(0.50F, -0.74F, -0.52F, 0.05F, 0.82F, -0.45F);
	private static final MokuAnim.Arm PUNCH = arm(0.26F, -0.62F, -0.82F, -0.22F, 0.34F, -1.0F);
	/** Poing serré, relevé dans le coin de l'écran (on voit les ténèbres le recouvrir). */
	private static final MokuAnim.Arm READY = arm(0.44F, -0.70F, -0.62F, 0.1F, 0.66F, -0.5F);
	/** Main tendue vers le centre de l'écran, paume vers la cible (bras gauche une fois inversé). */
	private static final MokuAnim.Arm REACH = arm(0.30F, -0.58F, -0.86F, -0.26F, 0.46F, -1.0F);

	/** Soleil Noir : bras levé vers le ciel, la main en haut à droite de l'écran. */
	private static final MokuAnim.Arm RAISED = arm(0.46F, -0.5F, -0.62F, -0.05F, 0.95F, -0.32F);
	/** Black Hole : bras tendu vers le sol, la main sort par le bas de l'écran. */
	private static final MokuAnim.Arm GROUND = arm(0.42F, -0.42F, -0.5F, -0.12F, -0.8F, -0.55F);

	private static MokuAnim.Arm arm(float sx, float sy, float sz, float dx, float dy, float dz) {
		return new MokuAnim.Arm(new Vector3f(sx, sy, sz), new Vector3f(dx, dy, dz).normalize());
	}

	private record Key(float t, MokuAnim.Arm a) {}

	private static Key k(float t, MokuAnim.Arm a) {
		return new Key(t, a);
	}

	/**
	 * Pose du bras principal (primary : bras droit, le coup de poing) ou de l'autre bras (bras gauche, le tourbillon) ;
	 * null = bras vanilla (non animé).
	 */
	public static MokuAnim.Arm firstPerson(Player player, float partial, boolean primary) {
		int pose = YamiPose.pose(player);
		float t = YamiPose.elapsed(player, partial);
		if (pose == YamiPose.NONE || t < 0.0F) {
			return null;
		}
		if (pose == YamiPose.BLACK_HOLE || pose == YamiPose.BLACK_HOLE_END) {
			if (!primary) {
				return null;
			}
			// la main droite descend se plaquer au sol, en bas de l'écran, y reste, puis remonte
			float k = pose == YamiPose.BLACK_HOLE ? out(t / YamiPose.BLACK_HOLE_WIND) : 1.0F - sm(t / YamiPose.BLACK_HOLE_RISE);
			if (k <= 0.0F) {
				return null;
			}
			float push = pose == YamiPose.BLACK_HOLE && t > YamiPose.BLACK_HOLE_WIND ? Mth.sin(t * 0.35F) * 0.02F : 0.0F;
			return new MokuAnim.Arm(new Vector3f(REST.s()).lerp(GROUND.s(), k),
					new Vector3f(REST.d()).lerp(GROUND.d(), k).add(push, 0.0F, 0.0F).normalize());
		}
		if (pose == YamiPose.BLACK_SUN || pose == YamiPose.BLACK_SUN_THROW) {
			if (!primary) {
				return null;
			}
			if (pose == YamiPose.BLACK_SUN) {
				// la main droite se lève, paume vers le ciel, en haut à droite de l'écran (les ténèbres se forment au-dessus)
				float k = sm(t / YamiPose.SUN_RAISE);
				float tension = Mth.clamp(t / 100.0F, 0.0F, 1.0F);
				float vib = Mth.sin(t * 2.7F) * 0.025F * tension;
				return new MokuAnim.Arm(new Vector3f(REST.s()).lerp(RAISED.s(), k),
						new Vector3f(REST.d()).lerp(RAISED.d(), k).add(vib, vib * 0.5F, 0.0F).normalize());
			}
			// lancer : la main s'abat vers l'avant, puis revient
			float swing = out(t / YamiPose.SUN_RELEASE);
			float back = sm((t - YamiPose.SUN_RELEASE - 4) / (YamiPose.SUN_THROW - YamiPose.SUN_RELEASE - 4));
			MokuAnim.Arm from = new MokuAnim.Arm(new Vector3f(RAISED.s()).lerp(PUNCH.s(), swing),
					new Vector3f(RAISED.d()).lerp(PUNCH.d(), swing).normalize());
			return new MokuAnim.Arm(new Vector3f(from.s()).lerp(REST.s(), back), new Vector3f(from.d()).lerp(REST.d(), back).normalize());
		}
		if (pose == YamiPose.TORNADO) {
			// les deux mains se lèvent puis se tendent vers le vortex
			float k = sm(t / YamiPose.TORNADO_RAISE);
			float pump = t > YamiPose.TORNADO_RAISE ? Mth.sin(t * 0.5F) * 0.03F : 0.0F;
			return new MokuAnim.Arm(new Vector3f(REST.s()).lerp(REACH.s(), k),
					new Vector3f(REST.d()).lerp(REACH.d(), k).add(0.0F, pump, 0.0F).normalize());
		}
		int impact = YamiPose.PUNCH_WIND + YamiPose.PUNCH_HIT;
		Key[] keys = switch (pose) {
			case YamiPose.KUROUZU -> primary ? null : new Key[] {k(0, REST), k(YamiPose.KUROUZU_WIND * 0.8F, REACH)};
			case YamiPose.KUROUZU_HOLD -> primary ? new Key[] {k(0, REST), k(4, READY)} : new Key[] {k(0, REACH)};
			case YamiPose.KUROUZU_PUNCH -> primary
					? new Key[] {k(0, READY), k(YamiPose.PUNCH_WIND, BACK), k(impact, PUNCH), k(impact + 5, PUNCH)}
					: new Key[] {k(0, REACH), k(impact, REACH), k(impact + 5, REST)};
			default -> null;
		};
		if (keys == null) {
			return null;
		}
		MokuAnim.Arm res = keys[keys.length - 1].a();
		for (int i = 0; i + 1 < keys.length; i++) {
			if (t <= keys[i + 1].t()) {
				float span = Math.max(0.001F, keys[i + 1].t() - keys[i].t());
				float raw = (t - keys[i].t()) / span;
				// le coup part d'un coup sec, le reste en douceur
				float f = pose == YamiPose.KUROUZU_PUNCH && primary && i == 1 ? out(raw) : sm(raw);
				MokuAnim.Arm a = keys[i].a(), b = keys[i + 1].a();
				res = new MokuAnim.Arm(new Vector3f(a.s()).lerp(b.s(), f), new Vector3f(a.d()).lerp(b.d(), f).normalize());
				break;
			}
		}
		// la main qui tient le tourbillon tremble
		float tremble = !primary && (pose == YamiPose.KUROUZU ? t > YamiPose.KUROUZU_WIND : pose == YamiPose.KUROUZU_HOLD || t < impact) ? 0.03F : 0.0F;
		if (primary && pose == YamiPose.KUROUZU_HOLD) {
			tremble = 0.02F;   // le poing tremble de puissance contenue
		}
		Vector3f d = new Vector3f(res.d()).add(Mth.sin(t * 2.4F) * tremble, Mth.cos(t * 2.1F) * tremble, 0.0F);
		return new MokuAnim.Arm(res.s(), d.normalize());
	}
}
