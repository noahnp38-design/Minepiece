package minepiece.noah.client.mera;

import minepiece.noah.ability.mera.MeraPose;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.joml.Vector3f;

/**
 * Mera Mera no Mi : chronologie des animations, calculée depuis la pose synchronisée (MeraPose, identique pour tous les
 * clients). Une seule source pour la pose en 3e personne, les bras en 1re personne et les flammes des mains.
 *
 *  W Higan     : les deux bras tendus dans l axe du regard, index pointés ; elles tirent en alternance (recul + flash).
 *  X Hibashira : bras croisés bas devant soi (le feu se concentre, les bras s'embrasent), puis projetés vers le ciel.
 *  C Hiken     : bras armé en arrière (le poing s'embrase et grossit), énorme coup de poing, recul visible.
 *  V Entei     : les deux bras se lèvent lentement au-dessus de la tête (le soleil se forme), puis lancer à deux mains.
 */
public final class MeraAnim {
	/**
	 * État visuel d'un joueur pour une image.
	 * @param finger flamme au bout de l'index (Higan), 0..1
	 * @param pulse  flash du tir de la main principale (Higan), 0..1
	 * @param pulse2 flash du tir de l autre main (Higan : les deux mains tirent en alternance), 0..1
	 * @param fist   flammes du poing (Hiken), 0..1+
	 * @param arms   bras embrasés (Hibashira), 0..1
	 * @param hands  petites flammes aux deux mains (Entei), 0..1
	 */
	public record View(int action, float t, float finger, float pulse, float pulse2, float fist, float arms, float hands) {}

	public static final RenderStateDataKey<View> KEY = RenderStateDataKey.create(() -> "minepiece mera view");

	private MeraAnim() {}

	static float sm(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}

	/** null si l'entité n'utilise aucune technique du Mera Mera no Mi. */
	public static View of(Entity e, float partial) {
		int action = MeraPose.action(e);
		if (action == MeraPose.NONE) {
			return null;
		}
		float t = MeraPose.elapsed(e, partial);
		if (t < 0 || t > 2400) {
			return null;
		}
		float finger = 0, pulse = 0, pulse2 = 0, fist = 0, arms = 0, hands = 0;
		switch (action) {
			case MeraPose.HIGAN -> {
				finger = 0.35F + 0.65F * sm(t / MeraPose.HIGAN_FIRST);
				if (t >= MeraPose.HIGAN_FIRST) {
					// tirs pairs : main principale, impairs : l autre main
					int shot = (int) ((t - MeraPose.HIGAN_FIRST) / MeraPose.HIGAN_INTERVAL);
					float k = (t - MeraPose.HIGAN_FIRST) % MeraPose.HIGAN_INTERVAL;
					float p = Math.max(0.0F, 1.0F - k / 2.0F);
					if (shot % 2 == 0) {
						pulse = p;
					} else {
						pulse2 = p;
					}
				}
			}
			case MeraPose.HIBASHIRA -> arms = sm(t / (MeraPose.PILLAR_RELEASE - 2)) * (1.0F - sm((t - MeraPose.PILLAR_RELEASE - 4) / 8.0F));
			case MeraPose.HIKEN -> {
				if (t < MeraPose.HIKEN_PUNCH + 2) {
					fist = 0.35F + 0.85F * sm(t / 8.0F);   // le bras s'embrase vite pendant l'armement
				} else {
					fist = 1.2F * (1.0F - sm((t - MeraPose.HIKEN_PUNCH - 7) / 9.0F));   // et reste en feu un moment après le coup
				}
			}
			case MeraPose.ENTEI_CHARGE -> hands = 0.4F + 0.6F * sm(t / MeraPose.ENTEI_RAISE);
			case MeraPose.ENTEI_THROW -> hands = 1.0F - sm((t - MeraPose.THROW_RELEASE) / 8.0F);
			default -> {}
		}
		return new View(action, t, finger, pulse, pulse2, fist, arms, hands);
	}

	private static float length(int action) {
		return switch (action) {
			case MeraPose.HIBASHIRA -> MeraPose.PILLAR_LENGTH;
			case MeraPose.HIKEN -> MeraPose.HIKEN_LENGTH;
			case MeraPose.ENTEI_THROW -> MeraPose.THROW_LENGTH;
			default -> -1;
		};
	}

	// ------------------------------------------------------------------ 3e personne : pose du modèle

	public static void pose(HumanoidModel<?> m, View v) {
		if (v == null) {
			return;
		}
		float t = v.t();
		float len = length(v.action());
		float out = len > 0 ? 1.0F - sm((t - (len - 7)) / 7.0F) : 1.0F;
		float w = sm(t / 3.0F) * out;
		float tremble = Mth.sin(t * 2.7F) * 0.04F;
		if (MeraBlenderAnim.has(v.action())) {
			// animation posée dans Blender sur le squelette du joueur (tools/blender/make_mera_models.py, MeraBlenderAnim généré)
			MeraBlenderAnim.apply(m, v.action(), t, w, m.head.xRot);
			return;
		}
		switch (v.action()) {
			case MeraPose.HIGAN -> {
				// les deux index pointés comme des pistolets, dans l axe du regard ; recul de la main qui tire
				set(m.rightArm, m.head.xRot - 1.57F - 0.18F * v.pulse(), m.head.yRot - 0.12F, 0.0F, w);
				set(m.leftArm, m.head.xRot - 1.57F - 0.18F * v.pulse2(), m.head.yRot + 0.12F, 0.0F, w);
				m.body.yRot += 0.06F * (v.pulse2() - v.pulse()) * w;
			}
			case MeraPose.HIBASHIRA -> {
				// concentration bras croisés bas, puis bras projetés vers le ciel
				float cross = sm(t / 8.0F);
				float up = sm((t - (MeraPose.PILLAR_RELEASE - 1)) / 3.0F);
				float x = Mth.lerp(up, -0.95F * cross + tremble * cross, -2.95F);
				float z = Mth.lerp(up, 0.55F * cross, 0.3F);
				set(m.rightArm, x, -0.55F * cross * (1 - up), -z + 0.6F * (1 - cross), w);
				set(m.leftArm, x, 0.55F * cross * (1 - up), z - 0.6F * (1 - cross), w);
				m.body.xRot += (0.25F * cross * (1 - up) - 0.12F * up) * w;
				m.head.xRot += -0.25F * up * w;
				m.rightLeg.xRot += -0.25F * cross * (1 - up) * w;
				m.leftLeg.xRot += 0.25F * cross * (1 - up) * w;
			}
			case MeraPose.HIKEN -> {
				// bras armé en arrière, coup de poing droit devant, recul
				float back = sm(t / (MeraPose.HIKEN_PUNCH - 1.0F));
				float strike = sm((t - (MeraPose.HIKEN_PUNCH - 1)) / 2.5F);
				float recoil = sm((t - MeraPose.HIKEN_PUNCH) / 3.0F) * (1 - sm((t - MeraPose.HIKEN_PUNCH - 4) / 8.0F));
				float x = Mth.lerp(strike, 0.95F * back + tremble * back, m.head.xRot - 1.57F);
				set(m.rightArm, x + 0.15F * recoil, Mth.lerp(strike, 0.3F * back, m.head.yRot), Mth.lerp(strike, 0.35F * back, 0.0F), w);
				set(m.leftArm, Mth.lerp(strike, -0.8F * back, 0.6F), 0.3F, -0.2F, w * 0.8F);
				m.body.yRot += (0.6F * back * (1 - strike) - 0.45F * strike) * w;
				m.body.xRot += -0.14F * recoil * w;
				m.rightLeg.xRot += -0.4F * strike * w;
				m.leftLeg.xRot += 0.35F * strike * w;
			}
			case MeraPose.ENTEI_CHARGE -> {
				// les deux bras se lèvent au-dessus de la tête, le soleil grossit
				float k = sm(t / MeraPose.ENTEI_RAISE);
				float x = -0.3F * (1 - k) - 2.95F * k + tremble * k;
				set(m.rightArm, x, 0.0F, -0.28F * k, w);
				set(m.leftArm, x - 2 * tremble * k, 0.0F, 0.28F * k, w);
				m.body.xRot += -0.1F * k * w;
				m.head.xRot += -0.35F * k * w;
			}
			case MeraPose.ENTEI_THROW -> {
				// lancer à deux mains : du dessus de la tête vers l'avant
				float k = sm(t / MeraPose.THROW_RELEASE);
				float x = Mth.lerp(k, -2.95F, -1.45F);
				set(m.rightArm, x, 0.0F, -0.28F * (1 - k), w);
				set(m.leftArm, x, 0.0F, 0.28F * (1 - k), w);
				m.body.xRot += 0.22F * k * w;
				m.rightLeg.xRot += -0.35F * k * w;
				m.leftLeg.xRot += 0.3F * k * w;
			}
			default -> {}
		}
	}

	private static void set(ModelPart p, float x, float y, float z, float w) {
		p.xRot = Mth.lerp(w, p.xRot, x);
		p.yRot = Mth.lerp(w, p.yRot, y);
		p.zRot = Mth.lerp(w, p.zRot, z);
	}

	// ------------------------------------------------------------------ 1re personne : bras (repère de la vue)

	/** Pose d'un bras en 1re personne : épaule S et direction D (vers la main), repère de la vue, bras DROIT. */
	public record Arm(Vector3f s, Vector3f d) {}

	private static final Arm REST = arm(0.50F, -0.82F, -0.66F, 0.26F, 0.38F, -0.44F);
	private static final Arm POINT = arm(0.30F, -0.60F, -0.80F, -0.14F, 0.30F, -1.0F);
	private static final Arm POINT_KICK = arm(0.31F, -0.58F, -0.76F, -0.12F, 0.44F, -0.95F);
	private static final Arm BACK = arm(0.46F, -0.76F, -0.55F, 0.02F, 0.8F, -0.5F);
	private static final Arm PUNCH = arm(0.28F, -0.62F, -0.80F, -0.22F, 0.34F, -1.0F);
	private static final Arm RECOIL = arm(0.34F, -0.68F, -0.68F, -0.16F, 0.44F, -0.9F);
	private static final Arm CROSS = arm(0.28F, -0.82F, -0.72F, -0.5F, 0.5F, -0.7F);
	private static final Arm UP = arm(0.45F, -0.74F, -0.80F, 0.05F, 1.0F, -0.45F);
	private static final Arm THROW = arm(0.32F, -0.62F, -0.85F, -0.1F, 0.55F, -1.0F);

	private static Arm arm(float sx, float sy, float sz, float dx, float dy, float dz) {
		return new Arm(new Vector3f(sx, sy, sz), new Vector3f(dx, dy, dz).normalize());
	}

	private record Key(float t, Arm a) {}

	private static Key k(float t, Arm a) {
		return new Key(t, a);
	}

	/** Pose du bras principal (primary) ou de l'autre bras ; null = bras vanilla (non animé). */
	public static Arm firstPerson(View v, boolean primary) {
		Key[] keys = switch (v.action()) {
			case MeraPose.HIGAN -> new Key[] {k(0, REST), k(MeraPose.HIGAN_FIRST - 1, POINT)};
			case MeraPose.HIBASHIRA -> new Key[] {k(0, REST), k(8, CROSS), k(MeraPose.PILLAR_RELEASE - 1, CROSS), k(MeraPose.PILLAR_RELEASE + 2, UP),
					k(MeraPose.PILLAR_LENGTH - 7, UP), k(MeraPose.PILLAR_LENGTH, REST)};
			case MeraPose.HIKEN -> primary ? new Key[] {k(0, REST), k(MeraPose.HIKEN_PUNCH - 2, BACK), k(MeraPose.HIKEN_PUNCH + 1, PUNCH),
					k(MeraPose.HIKEN_PUNCH + 4, RECOIL), k(MeraPose.HIKEN_PUNCH + 10, PUNCH), k(MeraPose.HIKEN_LENGTH, REST)} : null;
			case MeraPose.ENTEI_CHARGE -> new Key[] {k(0, REST), k(MeraPose.ENTEI_RAISE, UP)};
			case MeraPose.ENTEI_THROW -> new Key[] {k(0, UP), k(MeraPose.THROW_RELEASE, THROW), k(MeraPose.THROW_LENGTH - 7, THROW),
					k(MeraPose.THROW_LENGTH, REST)};
			default -> null;
		};
		if (keys == null) {
			return null;
		}
		float t = v.t();
		Arm res = keys[keys.length - 1].a();
		for (int i = 0; i + 1 < keys.length; i++) {
			if (t <= keys[i + 1].t()) {
				float f = sm((t - keys[i].t()) / Math.max(0.001F, keys[i + 1].t() - keys[i].t()));
				Arm a = keys[i].a(), b = keys[i + 1].a();
				res = new Arm(new Vector3f(a.s()).lerp(b.s(), f), new Vector3f(a.d()).lerp(b.d(), f).normalize());
				break;
			}
		}
		if (v.action() == MeraPose.HIGAN && t >= MeraPose.HIGAN_FIRST - 1) {
			// recul du tir (chaque main recule quand elle tire)
			float kick = primary ? v.pulse() : v.pulse2();
			res = new Arm(new Vector3f(POINT.s()).lerp(POINT_KICK.s(), kick), new Vector3f(POINT.d()).lerp(POINT_KICK.d(), kick).normalize());
		}
		float tremble = (v.action() == MeraPose.ENTEI_CHARGE || v.action() == MeraPose.HIBASHIRA) ? 0.02F : 0.0F;
		Vector3f d = new Vector3f(res.d()).add(Mth.sin(t * 2.9F) * tremble, Mth.cos(t * 3.3F) * tremble, 0.0F);
		return new Arm(res.s(), d.normalize());
	}
}
