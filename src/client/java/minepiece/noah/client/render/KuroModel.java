package minepiece.noah.client.render;

import minepiece.noah.boss.kuro.KuroActions;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

/**
 * Modèle animé du Capitaine Kuro : skin Minecraft 64 x 64 (géométrie KuroModels / SkinMesh) avec ses griffes de chat.
 *
 * Animations (toutes par images clés, voir {@link #k}) : repos (respiration, tête, petits gestes), marche lente et
 * élégante, course penchée griffes en arrière, coup de griffes droit / gauche, double entaille en croix, Nuki Ashi,
 * Shakushi (tête baissée, bras ballants, puis récupération essoufflée), Embuscade (course, bras levés, frappe des dix
 * griffes), apparition et transition de phase (il ajuste ses lunettes de la paume, relève la tête, se met en garde),
 * esquive, recul quand il est touché, mort (chancelle, s'assoit lourdement puis s'effondre).
 * Les membres d'un skin n'ont ni coude ni genou : les flexions sont reportées sur l'épaule, les griffes,
 * l'inclinaison du buste et l'écart des jambes.
 */
public class KuroModel extends SkinMesh.Model<KuroRenderer.State> {
	private final ModelPart rClaws, lClaws;

	public KuroModel(ModelPart root) {
		super(root);
		this.rClaws = this.rightArm.getChild("right_claws");
		this.lClaws = this.leftArm.getChild("left_claws");
	}

	// ------------------------------------------------------------------ images clés

	/** Valeur à l'instant t d'une courbe donnée par des couples (temps, valeur), interpolation douce entre les clés. */
	static float k(float t, float... kv) {
		if (t <= kv[0]) return kv[1];
		for (int i = 2; i < kv.length; i += 2) {
			if (t <= kv[i]) {
				float a = (t - kv[i - 2]) / Math.max(1e-4F, kv[i] - kv[i - 2]);
				a = a * a * (3.0F - 2.0F * a);
				return kv[i - 1] + (kv[i + 1] - kv[i - 1]) * a;
			}
		}
		return kv[kv.length - 1];
	}

	/** Pose d'un bras : rotations de l'épaule, flexion (coude / poignet, reportée sur l'épaule) et griffes. */
	private static final class Arm {
		float x, y, z, fore, hand, clawX, clawSpread;
	}

	@Override
	public void setupAnim(KuroRenderer.State s) {
		super.setupAnim(s); // pose de repos

		final float age = s.ageInTicks;
		final float wp = s.walkAnimationPos;
		final float spd = Math.min(1.0F, s.walkAnimationSpeed);
		float run = Mth.clamp((s.walkAnimationSpeed - 0.55F) / 0.35F, 0.0F, 1.0F);
		float walk = spd * (1.0F - run);
		float breath = Mth.sin(age * 0.07F);

		float lean = 0.03F + breath * 0.012F, twist = 0.0F, roll = 0.0F, drop = 0.0F;
		float headX = 0.0F, headY = Mth.sin(age * 0.025F) * 0.05F;
		Arm r = new Arm(), l = new Arm();
		float rThigh = 0, lThigh = 0, rShinX = 0, lShinX = 0, legSpread = 0;

		// ---- repos : bras presque immobiles, griffes vers le bas, légers mouvements
		r.x = Mth.sin(age * 0.05F) * 0.03F;
		l.x = -Mth.sin(age * 0.05F + 1.0F) * 0.03F;
		r.z = 0.05F + breath * 0.015F;
		l.z = 0.05F + breath * 0.015F;
		r.fore = l.fore = -0.12F;

		// ---- marche élégante (bras peu mobiles)
		float c = Mth.cos(wp * 0.6662F);
		rThigh += c * 0.7F * walk;
		lThigh -= c * 0.7F * walk;
		rShinX += Math.max(0.0F, Mth.sin(wp * 0.6662F)) * 0.7F * walk;
		lShinX += Math.max(0.0F, -Mth.sin(wp * 0.6662F)) * 0.7F * walk;
		r.x -= c * 0.14F * walk;
		l.x += c * 0.14F * walk;

		// ---- course : penché en avant, jambes rapides, bras et griffes en arrière
		float rc = Mth.cos(wp * 0.9F);
		lean += 0.45F * run;
		headX -= 0.35F * run;
		rThigh += rc * 1.15F * run;
		lThigh -= rc * 1.15F * run;
		rShinX += (Math.max(0.0F, Mth.sin(wp * 0.9F)) * 1.4F + 0.3F) * run;
		lShinX += (Math.max(0.0F, -Mth.sin(wp * 0.9F)) * 1.4F + 0.3F) * run;
		r.x += 0.95F * run; l.x += 0.95F * run;
		r.z += 0.25F * run; l.z += 0.25F * run;
		r.fore -= 0.25F * run; l.fore -= 0.25F * run;
		r.clawX += 0.7F * run; l.clawX += 0.7F * run;

		// ---- actions
		float t = s.actionTime;
		switch (s.action) {
			case KuroActions.CLAW_RIGHT, KuroActions.CLAW_LEFT -> {
				Arm a = s.action == KuroActions.CLAW_RIGHT ? r : l;
				float sg = s.action == KuroActions.CLAW_RIGHT ? 1 : -1;
				a.x = k(t, 0, a.x, 5, -1.2F, 9, -1.5F, 12, -1.2F, 16, 0);
				a.y = sg * k(t, 0, 0, 5, 1.1F, 7, 1.0F, 9, -1.1F, 12, -0.9F, 16, 0);
				a.fore = k(t, 0, a.fore, 5, -0.9F, 9, -0.1F, 16, -0.12F);
				a.clawX = k(t, 0, 0, 5, -0.3F, 9, -0.15F, 16, 0);
				twist = sg * k(t, 0, 0, 5, 0.45F, 9, -0.5F, 16, 0);
				drop = k(t, 0, 0, 5, 1.2F, 9, 1.6F, 16, 0);
				lean += k(t, 0, 0, 5, 0.05F, 9, 0.2F, 16, 0);
				Arm o = a == r ? l : r;
				o.x = k(t, 0, o.x, 6, 0.35F, 16, 0);
				rThigh += sg * k(t, 0, 0, 8, -0.35F, 16, 0);
				lThigh += sg * k(t, 0, 0, 8, 0.3F, 16, 0);
			}
			case KuroActions.DOUBLE -> {
				r.x = k(t, 0, r.x, 4, -1.3F, 7, -1.5F, 13, -1.3F, 17, -1.6F, 21, -1.4F, 30, 0);
				r.y = k(t, 0, 0, 4, 1.0F, 7, -1.0F, 10, -0.8F, 13, -0.6F, 17, -0.75F, 19, -0.8F, 21, 0.95F, 25, 0.8F, 30, 0);
				l.x = k(t, 0, l.x, 7, -0.8F, 10, -1.3F, 13, -1.5F, 17, -1.6F, 21, -1.4F, 30, 0);
				l.y = k(t, 0, 0, 7, 0.4F, 10, -1.0F, 13, 1.0F, 17, 0.75F, 19, 0.8F, 21, -0.95F, 25, -0.8F, 30, 0);
				r.fore = k(t, 0, r.fore, 4, -0.7F, 7, -0.15F, 17, -0.4F, 21, -0.1F, 30, -0.12F);
				l.fore = k(t, 0, l.fore, 10, -0.7F, 13, -0.15F, 17, -0.4F, 21, -0.1F, 30, -0.12F);
				r.clawX = l.clawX = k(t, 0, 0, 5, -0.3F, 25, -0.3F, 30, 0);
				twist = k(t, 0, 0, 4, 0.4F, 7, -0.4F, 10, -0.45F, 13, 0.4F, 17, 0, 30, 0);
				drop = k(t, 0, 0, 4, 1.0F, 17, 1.4F, 21, 2.0F, 30, 0);
				lean += k(t, 0, 0, 17, 0.1F, 21, 0.3F, 30, 0);
			}
			case KuroActions.NUKI_ASHI -> {
				drop = k(t, 0, 0, 6, 2.6F, 7, 1.0F, 11, 1.8F, 18, 0);
				lean += k(t, 0, 0, 6, 0.5F, 8, 0.75F, 11, 0.3F, 18, 0);
				headX -= k(t, 0, 0, 6, 0.4F, 11, 0.2F, 18, 0);
				r.x = k(t, 0, r.x, 6, 0.9F, 8, 0.9F, 10, -1.4F, 13, -1.2F, 18, 0);
				r.y = k(t, 0, 0, 8, 0.9F, 11, -1.0F, 14, -0.8F, 18, 0);
				l.x = k(t, 0, l.x, 6, 0.9F, 12, 0.6F, 18, 0);
				r.clawX = k(t, 0, 0, 6, 0.8F, 8, 0.7F, 11, -0.8F, 18, 0);
				l.clawX = k(t, 0, 0, 6, 0.8F, 18, 0);
				r.z += k(t, 0, 0, 6, 0.3F, 10, 0, 18, 0);
				l.z += k(t, 0, 0, 6, 0.3F, 18, 0);
				rThigh += k(t, 0, 0, 6, -0.7F, 9, -0.9F, 18, 0);
				lThigh += k(t, 0, 0, 6, 0.55F, 18, 0);
				twist = k(t, 0, 0, 8, 0.3F, 11, -0.45F, 18, 0);
			}
			case KuroActions.SHAKUSHI -> {
				float strikeStart = KuroActions.SHAKUSHI_TELL;
				float step = s.phase2 ? KuroActions.SHAKUSHI_STEP_PHASE2 : KuroActions.SHAKUSHI_STEP;
				float strikeEnd = strikeStart + Math.max(1, s.strikes) * step;
				if (t < strikeStart) {
					// tête baissée, bras ballants écartés, balancement inquiétant
					headX = k(t, 0, 0, 8, 0.65F, 24, 0.55F);
					lean += k(t, 0, 0, 12, 0.22F);
					drop = k(t, 0, 0, 14, 0.9F);
					float sway = Mth.sin(t * 0.35F) * 0.18F * k(t, 0, 0, 10, 1);
					twist = sway;
					r.z = l.z = k(t, 0, 0.05F, 10, 0.55F, 24, 0.62F);
					r.x = l.x = k(t, 0, 0, 10, 0.2F);
					r.fore = l.fore = k(t, 0, -0.12F, 10, -0.05F);
					r.clawSpread = l.clawSpread = k(t, 0, 0, 12, 0.18F);
				} else if (t < strikeEnd) {
					// pose figée par les images rémanentes : entaille, bras écartés en croix
					int n = (int) ((t - strikeStart) / step);
					float sg = n % 2 == 0 ? 1 : -1;
					lean += 0.45F;
					drop = 2.2F;
					r.x = -1.4F; l.x = -1.2F;
					r.y = 0.8F * sg; l.y = 0.8F * sg;
					r.clawX = l.clawX = -0.6F;
					twist = -0.4F * sg;
					rThigh -= 0.6F; lThigh += 0.5F;
				} else {
					// récupération : il se redresse, essoufflé (fenêtre de contre-attaque)
					float u = t - strikeEnd;
					lean += k(u, 0, 0.5F, 18, 0.05F) + Mth.sin(age * 0.4F) * 0.04F;
					drop = k(u, 0, 2.0F, 18, 0);
					headX = k(u, 0, 0.4F, 18, 0);
					r.z = l.z = k(u, 0, 0.4F, 18, 0.05F);
				}
			}
			case KuroActions.AMBUSH -> {
				if (t < KuroActions.AMBUSH_CIRCLE) {
					float fw = t * 1.7F;
					float fc = Mth.cos(fw);
					lean = 0.5F;
					headX = -0.35F;
					rThigh = fc * 1.2F; lThigh = -fc * 1.2F;
					rShinX = Math.max(0, Mth.sin(fw)) * 1.4F + 0.3F;
					lShinX = Math.max(0, -Mth.sin(fw)) * 1.4F + 0.3F;
					r.x = l.x = 1.0F; r.z = l.z = 0.3F; r.clawX = l.clawX = 0.75F;
					r.fore = l.fore = -0.3F;
				} else {
					r.x = l.x = k(t, 40, 0.8F, 46, -2.9F, 50, -2.9F, 52, -0.7F, 60, -0.6F, 72, 0);
					r.y = k(t, 46, 0.2F, 50, 0.25F, 52, -0.5F, 60, -0.4F, 72, 0);
					l.y = -r.y;
					r.z = l.z = k(t, 40, 0.3F, 46, 0.35F, 52, 0.1F, 72, 0.05F);
					r.clawX = l.clawX = k(t, 40, 0.7F, 46, -0.2F, 52, -0.9F, 72, 0);
					r.fore = l.fore = k(t, 40, -0.3F, 46, -0.2F, 52, -0.05F, 72, -0.12F);
					drop = k(t, 40, 0.5F, 46, 1.6F, 50, 0.8F, 52, 2.4F, 62, 2.0F, 72, 0);
					lean += k(t, 40, 0.4F, 46, -0.15F, 50, 0.1F, 52, 0.55F, 62, 0.4F, 72, 0);
					headX = k(t, 40, -0.3F, 46, -0.25F, 52, -0.4F, 72, 0);
					rThigh += k(t, 40, 0, 52, -0.6F, 72, 0);
					lThigh += k(t, 40, 0, 52, 0.5F, 72, 0);
				}
			}
			case KuroActions.INTRO, KuroActions.PHASE, KuroActions.GLASSES -> {
				// il ajuste ses lunettes avec la paume, relève la tête (sourire), puis se met en garde
				float f = s.action == KuroActions.PHASE ? 64.0F / 56.0F : 1.0F;
				float u = t / f;
				if (s.action == KuroActions.GLASSES) {
					u = k(t, 0, 10, 8, 20, 22, 30, 34, 36);   // seulement le geste des lunettes
				}
				headX = k(u, 0, 0, 10, 0.55F, 20, 0.35F, 30, 0.25F, 36, -0.18F, 44, 0);
				// sans coude, la paume monte au visage : bras levé devant, ramené vers le centre
				r.x = k(u, 0, r.x, 12, 0, 20, -2.05F, 30, -2.05F, 36, 0, 44, -0.9F, 56, -0.9F);
				r.y = k(u, 0, 0, 20, -0.55F, 30, -0.55F, 36, 0, 56, 0);
				r.z = k(u, 0, r.z, 20, -0.25F, 30, -0.25F, 36, 0.05F, 44, 0.25F, 56, 0.25F);
				r.fore = k(u, 0, r.fore, 36, -0.12F, 44, -0.6F, 56, -0.6F);
				r.hand = k(u, 0, 0, 20, -0.5F, 30, -0.5F, 36, 0);
				r.clawX = k(u, 0, 0, 20, 0.9F, 30, 0.9F, 36, 0, 44, -0.5F, 56, -0.5F);
				l.x = k(u, 0, l.x, 36, l.x, 44, -0.9F, 56, -0.9F);
				l.z = k(u, 0, l.z, 36, l.z, 44, 0.25F, 56, 0.25F);
				l.fore = k(u, 0, l.fore, 36, l.fore, 44, -0.6F, 56, -0.6F);
				l.clawX = k(u, 0, 0, 36, 0, 44, -0.5F, 56, -0.5F);
				drop = k(u, 0, 0, 36, 0, 44, 1.3F, 56, 1.3F);
				if (s.action == KuroActions.GLASSES) {
					l.x = l.z = l.fore = l.clawX = 0;
					l.fore = -0.12F;
					drop = 0;
				}
			}
			case KuroActions.DODGE -> {
				float sg = (s.actionSeed & 1) == 0 ? 1 : -1;
				roll = sg * k(t, 0, 0, 3, 0.35F, 8, 0);
				drop = k(t, 0, 0, 3, 1.8F, 8, 0);
				legSpread = k(t, 0, 0, 3, 0.25F, 8, 0);
				r.z += 0.3F; l.z += 0.3F;
			}
			default -> {}
		}

		// ---- coup reçu : recul
		if (s.hurt > 0.0F && s.death <= 0.0F) {
			float h = s.hurt / 10.0F;
			lean -= 0.3F * h;
			headX -= 0.35F * h;
			r.z += 0.25F * h;
			l.z += 0.25F * h;
		}

		// ---- mort : chancelle, s'assoit lourdement, puis s'effondre en avant
		float kneel = 0.0F;
		if (s.death > 0.0F) {
			float d = s.death;
			lean = k(d, 0, lean, 8, -0.35F, 13, -0.15F, 26, 0.25F, 34, 0.3F, 48, 1.25F);
			headX = k(d, 0, 0, 8, -0.4F, 26, 0.45F, 48, 0.2F);
			twist = k(d, 0, twist, 10, 0.15F, 48, 0.05F);
			drop = 0;
			kneel = k(d, 12, 0, 26, 5.6F, 48, 6.0F);
			r.x = k(d, 0, r.x, 12, 0.2F, 26, 0.1F, 34, 0, 48, -0.9F);
			l.x = k(d, 0, l.x, 12, 0.25F, 26, 0.1F, 34, 0, 48, -0.8F);
			r.z = k(d, 0, r.z, 12, 0.45F, 26, 0.15F, 48, 0.25F);
			l.z = k(d, 0, l.z, 12, 0.45F, 26, 0.15F, 48, 0.25F);
			r.fore = l.fore = k(d, 0, -0.12F, 48, -0.4F);
			r.clawX = l.clawX = k(d, 0, 0, 26, 0.5F, 48, -0.3F);
			rThigh = lThigh = 0;
			rShinX = lShinX = 0;
		}

		// ================================================================== application
		// Pas de genoux : l'abaissement devient un buste plus penché et des jambes un peu écartées.
		lean += drop * 0.06F;
		legSpread += drop * 0.025F;
		// Mort : les jambes partent devant et le bassin descend jusqu'au sol (il s'assoit).
		float sit = Mth.clamp(kneel / 6.0F, 0.0F, 1.0F);
		float hipDrop = sit * 9.5F;

		this.rightLeg.xRot += rThigh + rShinX * 0.25F - sit * 1.45F;
		this.leftLeg.xRot += lThigh + lShinX * 0.25F - sit * 1.45F;
		this.rightLeg.zRot += legSpread + sit * 0.12F;
		this.leftLeg.zRot -= legSpread + sit * 0.12F;
		this.rightLeg.y += hipDrop;
		this.leftLeg.y += hipDrop;
		this.body.zRot += roll;

		// tête : suit le regard
		this.head.yRot += s.yRot * Mth.DEG_TO_RAD + headY;
		this.head.xRot += s.xRot * Mth.DEG_TO_RAD * 0.8F + headX;

		applyArm(r, this.rightArm, this.rClaws, -1);
		applyArm(l, this.leftArm, this.lClaws, 1);

		this.swingCape(s, run * 0.35F + sit * 0.4F);
		this.twist(twist);
		this.lean(lean, hipDrop);
	}

	/** side : -1 bras droit (côté -X), +1 bras gauche. Les valeurs sont écrites pour le bras droit et miroir pour le gauche. */
	private static void applyArm(Arm a, ModelPart arm, ModelPart claws, int side) {
		arm.xRot += a.x + a.fore * 0.3F;
		arm.yRot += a.y * -side;     // y > 0 : vers l'extérieur du côté du bras
		arm.zRot += a.z * -side;     // z > 0 : bras écarté du corps
		claws.xRot += a.clawX + a.hand * 0.5F;
		claws.zRot += a.clawSpread * side;
	}
}
