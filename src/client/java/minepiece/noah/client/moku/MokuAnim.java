package minepiece.noah.client.moku;

import minepiece.noah.ability.moku.MokuPose;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import org.joml.Vector3f;

/**
 * Animations du joueur pour le Moku Moku no Mi, calculées sur chaque client à partir de la pose synchronisée
 * (MokuPose) : vue à la 3e personne (modèle du joueur, inclinaison du corps en vol) et bras à la 1re personne.
 */
public final class MokuAnim {
	private MokuAnim() {}

	/** Lissage : départ et arrivée en douceur. */
	private static float sm(float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		return k * k * (3.0F - 2.0F * k);
	}

	/** Fin rapide (coups secs). */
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
			case MokuPose.BLOW -> {
				if (t < MokuPose.BLOW_WIND) {
					// élan : le bras recule, le buste tourne
					float k = sm(t / MokuPose.BLOW_WIND);
					set(m.rightArm, 0.75F, 0.25F, 0.15F, k);
					m.body.yRot += 0.35F * k;
					m.leftArm.xRot += -0.35F * k;
				} else {
					// le bras se tend vers la cible et s'étire en fumée
					float k = out((t - MokuPose.BLOW_WIND) / 2.0F);
					set(m.rightArm, m.head.xRot - 1.57F, m.head.yRot, 0.0F, k);
					m.body.yRot += -0.28F * k;
					set(m.leftArm, 0.45F, 0.0F, -0.12F, k);
					m.rightLeg.xRot += -0.3F * k;
					m.leftLeg.xRot += 0.28F * k;
				}
			}
			case MokuPose.LAUNCH -> {
				if (t < MokuPose.LAUNCH_CROUCH) {
					float k = sm(t / MokuPose.LAUNCH_CROUCH);
					set(m.rightArm, 0.6F, 0.0F, 0.25F, k);
					set(m.leftArm, 0.6F, 0.0F, -0.25F, k);
					m.body.xRot += 0.35F * k;
				} else {
					// vol : bras plaqués en arrière, jambes serrées qui ondulent (elles ne sont plus que fumée)
					float k = sm((t - MokuPose.LAUNCH_CROUCH) / 2.0F);
					float wave = Mth.sin(t * 1.3F) * 0.12F;
					set(m.rightArm, 0.18F, 0.0F, 0.22F + wave * 0.3F, k);
					set(m.leftArm, 0.18F, 0.0F, -0.22F - wave * 0.3F, k);
					set(m.rightLeg, 0.06F + wave, 0.0F, 0.04F, k);
					set(m.leftLeg, 0.06F - wave, 0.0F, -0.04F, k);
					m.head.xRot += -1.05F * k;   // le corps est penché : la tête regarde devant
				}
			}
			case MokuPose.SNAKE -> {
				if (t < MokuPose.SNAKE_WIND) {
					// les bras tourbillonnent, la fumée s'enroule autour
					float k = sm(t / 3.0F);
					float a = t * 1.25F;
					set(m.rightArm, -1.25F + Mth.sin(a) * 0.35F, -0.35F + Mth.cos(a) * 0.3F, 0.2F, k);
					set(m.leftArm, -1.25F + Mth.sin(a + 3.1F) * 0.35F, 0.35F + Mth.cos(a + 3.1F) * 0.3F, -0.2F, k);
					m.body.xRot += 0.12F * k;
				} else {
					// mains tendues : elles guident les serpents (léger balancement)
					float k = out((t - MokuPose.SNAKE_WIND) / 2.0F);
					float sway = Mth.sin(t * 0.55F) * 0.09F;
					set(m.rightArm, m.head.xRot - 1.45F + sway, m.head.yRot - 0.2F, 0.0F, k);
					set(m.leftArm, m.head.xRot - 1.45F - sway, m.head.yRot + 0.2F, 0.0F, k);
					m.body.xRot += 0.15F * k;
					m.rightLeg.xRot += -0.22F * k;
					m.leftLeg.xRot += 0.2F * k;
				}
			}
			case MokuPose.OUT_CHARGE -> {
				// bras croisés devant la poitrine, le corps se recroqueville et tremble en aspirant la fumée
				float k = sm(t / 6.0F);
				float tremble = Mth.sin(t * 2.7F) * 0.05F * Math.min(1.0F, t / MokuPose.OUT_CHARGE_TICKS);
				set(m.rightArm, -1.35F + tremble, -0.8F, 0.0F, k);
				set(m.leftArm, -1.25F - tremble, 0.8F, 0.0F, k);
				m.body.xRot += 0.28F * k;
				m.head.xRot += 0.3F * k;
				m.rightLeg.zRot += 0.12F * k;
				m.leftLeg.zRot += -0.12F * k;
			}
			case MokuPose.OUT_RELEASE -> {
				// bras grands ouverts, poitrine en avant : la fumée jaillit
				float k = out(t / 3.0F);
				float breath = Mth.sin(t * 0.3F) * 0.06F;
				set(m.rightArm, -0.55F + breath, 0.0F, 1.45F, k);
				set(m.leftArm, -0.55F + breath, 0.0F, -1.45F, k);
				m.body.xRot += -0.16F * k;
				m.head.xRot += -0.25F * k;
				m.rightLeg.zRot += 0.16F * k;
				m.leftLeg.zRot += -0.16F * k;
			}
			case MokuPose.OUT_LIFT -> {
				// bras levés d'un coup : la fumée soulève tout
				float k = out(t / 3.0F);
				set(m.rightArm, -3.0F, 0.0F, 0.28F, k);
				set(m.leftArm, -3.0F, 0.0F, -0.28F, k);
				m.body.xRot += -0.12F * k;
				m.head.xRot += -0.45F * k;
			}
			default -> {
			}
		}
	}

	// ------------------------------------------------------------------ parties du corps changées en fumée (Logia)

	public static final int HIDE_HEAD = 1;
	public static final int HIDE_BODY = 2;
	public static final int HIDE_RIGHT_ARM = 4;
	public static final int HIDE_LEFT_ARM = 8;
	public static final int HIDE_LEGS = 16;

	/**
	 * Parties du modèle cachées parce qu'elles ne sont plus que fumée (la fumée elle-même vient du serveur) :
	 * - coup traversé (MokuLogia) : tête, torse avec les bras ou jambes, le temps de la dissolution ;
	 * - White Blow : le bras droit s'est changé en bras de fumée ;
	 * - White Launcher : les jambes ne sont plus qu'un jet de fumée ;
	 * - White Out : les bras grands ouverts se déversent en fumée.
	 */
	public static int hideMask(int pose, float poseTime, int logiaPart, float logiaTime) {
		int m = 0;
		if (logiaPart != minepiece.noah.ability.moku.MokuLogia.NONE && logiaTime >= 0.0F
				&& logiaTime < minepiece.noah.ability.moku.MokuLogia.DISSOLVE) {
			m |= switch (logiaPart) {
				case minepiece.noah.ability.moku.MokuLogia.HEAD -> HIDE_HEAD;
				case minepiece.noah.ability.moku.MokuLogia.TORSO -> HIDE_BODY | HIDE_RIGHT_ARM | HIDE_LEFT_ARM;
				default -> HIDE_LEGS;
			};
		}
		if (poseTime >= 0.0F) {
			switch (pose) {
				case MokuPose.BLOW -> {
					if (poseTime >= MokuPose.BLOW_WIND + 1) {
						m |= HIDE_RIGHT_ARM;
					}
				}
				case MokuPose.LAUNCH -> {
					if (poseTime >= MokuPose.LAUNCH_CROUCH) {
						m |= HIDE_LEGS;
					}
				}
				case MokuPose.OUT_RELEASE -> {
					if (poseTime >= 1.0F) {
						m |= HIDE_RIGHT_ARM | HIDE_LEFT_ARM;
					}
				}
				default -> {
				}
			}
		}
		return m;
	}

	/**
	 * Applique le masque au modèle du joueur. Le jeu ne remet jamais à jour la visibilité du torse et des jambes : elle est
	 * rétablie ici à chaque image (les bras et la tête le sont déjà plus haut, par les poses du Phénix et de la girafe).
	 */
	public static void applyHide(HumanoidModel<?> m, int mask) {
		m.body.visible = (mask & HIDE_BODY) == 0;
		m.rightLeg.visible = (mask & HIDE_LEGS) == 0;
		m.leftLeg.visible = (mask & HIDE_LEGS) == 0;
		if ((mask & HIDE_HEAD) != 0) {
			m.head.visible = false;
			m.hat.visible = false;
		}
		if ((mask & HIDE_RIGHT_ARM) != 0) {
			m.rightArm.visible = false;
		}
		if ((mask & HIDE_LEFT_ARM) != 0) {
			m.leftArm.visible = false;
		}
	}

	/** Inclinaison du corps entier vers l'avant (degrés) : vol du White Launcher. */
	public static float tilt(int pose, float t) {
		if (pose != MokuPose.LAUNCH || t < MokuPose.LAUNCH_CROUCH) {
			return 0.0F;
		}
		return 72.0F * sm((t - MokuPose.LAUNCH_CROUCH) / 3.0F);
	}

	// ------------------------------------------------------------------ 1re personne : bras (repère de la vue)

	/** Pose d'un bras en 1re personne : épaule S et direction D (vers la main), repère de la vue, bras DROIT. */
	public record Arm(Vector3f s, Vector3f d) {}

	private static final Arm REST = arm(0.50F, -0.82F, -0.66F, 0.26F, 0.38F, -0.44F);
	private static final Arm BACK = arm(0.46F, -0.76F, -0.55F, 0.02F, 0.8F, -0.5F);
	private static final Arm PUNCH = arm(0.28F, -0.62F, -0.80F, -0.22F, 0.34F, -1.0F);
	private static final Arm REACH = arm(0.30F, -0.60F, -0.86F, -0.12F, 0.42F, -1.0F);
	private static final Arm CROSS = arm(0.28F, -0.82F, -0.72F, -0.5F, 0.5F, -0.7F);
	private static final Arm SWIRL = arm(0.40F, -0.74F, -0.70F, -0.2F, 0.7F, -0.6F);
	private static final Arm UP = arm(0.45F, -0.74F, -0.80F, 0.05F, 1.0F, -0.45F);

	private static Arm arm(float sx, float sy, float sz, float dx, float dy, float dz) {
		return new Arm(new Vector3f(sx, sy, sz), new Vector3f(dx, dy, dz).normalize());
	}

	private record Key(float t, Arm a) {}

	private static Key k(float t, Arm a) {
		return new Key(t, a);
	}

	/** Pose du bras principal (primary) ou de l'autre bras pour ce joueur ; null = bras vanilla (non animé). */
	public static Arm firstPerson(Player player, float partial, boolean primary) {
		int pose = MokuPose.pose(player);
		float t = MokuPose.elapsed(player, partial);
		if (pose == MokuPose.NONE || t < 0.0F) {
			return null;
		}
		Key[] keys = switch (pose) {
			case MokuPose.BLOW -> primary ? new Key[] {k(0, REST), k(MokuPose.BLOW_WIND - 1, BACK), k(MokuPose.BLOW_WIND + 1, PUNCH)} : null;
			case MokuPose.SNAKE -> new Key[] {k(0, REST), k(2, SWIRL), k(MokuPose.SNAKE_WIND - 1, CROSS), k(MokuPose.SNAKE_WIND + 1, REACH)};
			case MokuPose.OUT_CHARGE -> new Key[] {k(0, REST), k(6, CROSS)};
			case MokuPose.OUT_LIFT -> new Key[] {k(0, REST), k(3, UP)};
			default -> null;
		};
		if (keys == null) {
			return null;
		}
		Arm res = keys[keys.length - 1].a();
		for (int i = 0; i + 1 < keys.length; i++) {
			if (t <= keys[i + 1].t()) {
				float f = sm((t - keys[i].t()) / Math.max(0.001F, keys[i + 1].t() - keys[i].t()));
				Arm a = keys[i].a(), b = keys[i + 1].a();
				res = new Arm(new Vector3f(a.s()).lerp(b.s(), f), new Vector3f(a.d()).lerp(b.d(), f).normalize());
				break;
			}
		}
		float tremble = pose == MokuPose.OUT_CHARGE ? 0.025F : pose == MokuPose.SNAKE && t > MokuPose.SNAKE_WIND ? 0.03F : 0.0F;
		float phase = primary ? 0.0F : 1.7F;
		Vector3f d = new Vector3f(res.d()).add(Mth.sin(t * 2.3F + phase) * tremble, Mth.cos(t * 1.9F + phase) * tremble, 0.0F);
		return new Arm(res.s(), d.normalize());
	}
}
