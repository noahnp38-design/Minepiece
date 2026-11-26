package minepiece.noah.client.gura;

import minepiece.noah.ability.gura.GuraState;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.joml.Vector3f;

/**
 * Gura Gura no Mi : chronologie des animations, calculée depuis l'état synchronisé (identique pour tous les clients).
 * Une seule source pour : la pose du modèle en 3e personne, les bras en 1re personne et la taille des sphères de
 * vibrations autour des poings. Les moments clés (frappe, impact) sont ceux de GuraState, utilisés aussi par le serveur.
 *
 * Chaque technique a sa silhouette :
 *  W Shima Yurashi : un bras, coup de poing droit devant, poing figé à l'impact, recul du corps.
 *  X Kabutowari    : un bras, élan bras tendu, cible soulevée au-dessus de la tête, abattue au sol, corps penché.
 *  C Gekishin      : deux bras, ancrage bras écartés, poings levés, double frappe vers le sol en se baissant.
 *  V Kaishin       : deux bras, bras grands ouverts, frappe à gauche puis à droite, pose de Barbe Blanche tenue (bras écartés, jambes écartées).
 */
public final class GuraAnim {
	/** État visuel d'un joueur pour une image. */
	public record View(int action, float t, float rightR, float leftR, float energy, float power) {}

	public static final RenderStateDataKey<View> KEY = RenderStateDataKey.create(() -> "minepiece gura view");

	private GuraAnim() {}

	/** null si le joueur n'utilise aucune technique du Gura Gura no Mi. */
	public static View of(Entity e, float partial) {
		GuraState s = e.getAttached(ModAttachments.GURA);
		if (s == null) return null;
		float t = (float) (e.level().getGameTime() - s.start()) + partial;
		if (t < 0 || t > GuraState.length(s.action())) return null;
		t = hitStop(s.action(), t);
		float[] sp = spheres(s.action(), t, s.power());
		return new View(s.action(), t, sp[0], sp[1], sp[2], s.power());
	}

	/** Durée de l'arrêt sur image à l'impact (ticks). */
	private static final float HIT_STOP = 2.5F;

	/**
	 * Arrêt sur image : à l'instant de l'impact, la pose reste figée un court instant (le coup « pèse »), puis l'animation
	 * rattrape son retard pour finir à l'heure (le serveur, lui, ne s'arrête jamais).
	 */
	static float hitStop(int action, float t) {
		int hit = switch (action) {
			case GuraState.AIR_CRACK -> GuraState.CRACK_HIT;
			case GuraState.GRAB -> GuraState.GRAB_SLAM;
			case GuraState.RING -> GuraState.RING_HIT;
			default -> -1;
		};
		if (hit < 0 || t < hit) return t;
		if (t < hit + HIT_STOP) return hit;
		float len = GuraState.length(action);
		return hit + (t - hit - HIT_STOP) * (len - hit) / (len - hit - HIT_STOP);
	}

	static float sm(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}

	/** Croissance d'une sphère de 0 à max sur [a, b]. */
	private static float grow(float t, float a, float b, float max) {
		return max * sm((t - a) / (b - a));
	}

	// ------------------------------------------------------------------ sphères de vibrations

	/** {rayon bras principal, rayon autre bras, énergie 0..1}. */
	static float[] spheres(int action, float t, float power) {
		float k = 0.85F + 0.15F * Math.min(1.6F, power);
		float r = 0, l = 0, e = 0;
		switch (action) {
			case GuraState.AIR_CRACK -> {
				if (t < GuraState.CRACK_HIT) {
					// grossit pendant la courte préparation, se contracte juste avant le coup
					r = grow(t, 0, GuraState.CRACK_CHARGE - 1, 0.36F) * (1.0F - 0.35F * sm((t - (GuraState.CRACK_CHARGE - 1)) / 2.0F));
					e = Math.min(1.0F, t / GuraState.CRACK_HIT);
				}
			}
			case GuraState.GRAB -> {
				if (t < GuraState.GRAB_SLAM) {
					// petite pendant l'élan, elle enfle autour de la main qui tient la cible, se contracte juste avant le plaquage
					r = 0.12F + grow(t, GuraState.GRAB_CATCH, GuraState.GRAB_LIFT, 0.26F);
					float squeeze = sm((t - (GuraState.GRAB_SLAM - 4)) / 3.0F);
					r *= 1.0F - 0.3F * squeeze + 0.04F * Mth.sin(t * 3.1F);
					e = Math.min(1.0F, t / GuraState.GRAB_SLAM) * 0.8F + squeeze * 0.2F;
				}
			}
			case GuraState.RING -> {
				if (t < GuraState.RING_HIT) {
					r = l = grow(t, 0, GuraState.RING_CHARGE, 0.4F) * (1.0F - 0.3F * sm((t - GuraState.RING_CHARGE) / 4.0F));
					e = Math.min(1.0F, t / GuraState.RING_HIT);
				}
			}
			case GuraState.TSUNAMI -> {
				// les deux poings se chargent pendant la pose, chacun éclate en frappant son côté
				if (t < GuraState.TSU_LEFT) l = grow(t, 0, 12, 0.42F);
				if (t < GuraState.TSU_RIGHT) r = grow(t, 0, 16, 0.42F);
				if (t > GuraState.TSU_RISE && t < GuraState.TSU_CRASH) {
					float p = 0.18F + 0.05F * Mth.sin(t * 0.5F);                // les mains contrôlent les vagues
					float in = sm((t - GuraState.TSU_RISE) / 6.0F) * (1.0F - sm((t - GuraState.TSU_CRASH + 6) / 6.0F));
					r = Math.max(r, p * in);
					l = Math.max(l, p * in);
				}
				e = 0.8F;
			}
			default -> {}
		}
		return new float[] {r * k, l * k, e};
	}

	// ------------------------------------------------------------------ 3e personne : pose du modèle

	public static void pose(HumanoidModel<?> m, View v) {
		float t = v.t();
		float out = 1.0F - sm((t - (GuraState.length(v.action()) - 8)) / 8.0F);   // retour fluide à la pose normale
		float in = sm(t / 3.0F);
		float w = in * out;
		float tremble = Mth.sin(t * 2.7F) * 0.04F;
		switch (v.action()) {
			case GuraState.AIR_CRACK -> {
				// W : armé à l'épaule, coup droit devant (bras à l'horizontale, dans l'axe du regard), recul du corps
				float back = sm(t / (GuraState.CRACK_CHARGE - 1.0F));
				float strike = sm((t - (GuraState.CRACK_CHARGE - 1)) / 3.0F);
				float follow = sm((t - GuraState.CRACK_HIT) / 4.0F) * (1.0F - sm((t - GuraState.CRACK_HOLD) / 10.0F));
				float x = 0.95F * back * (1 - strike) + (m.head.xRot - 1.57F) * strike + tremble * back * (1 - strike);
				set(m.rightArm, x, 0.2F * back * (1 - strike) + m.head.yRot * strike, 0.35F * back * (1 - strike), w);
				set(m.leftArm, -0.75F * back * (1 - strike) + 0.5F * strike, 0.25F, -0.2F, w * 0.8F);
				m.body.yRot += (0.65F * back * (1 - strike) - 0.5F * strike) * w;
				m.body.xRot += -0.12F * follow * w;                                  // recul : le corps encaisse la frappe
				m.rightLeg.xRot += -0.4F * strike * w;
				m.leftLeg.xRot += 0.35F * strike * w;
			}
			case GuraState.GRAB -> {
				// X : élan bras tendu, saisie par la tête, cible soulevée au-dessus du sol, plaquée violemment, maintenue écrasée
				float reach = sm(t / 4.0F);
				float lift = sm((t - GuraState.GRAB_CATCH) / (float) (GuraState.GRAB_LIFT - GuraState.GRAB_CATCH));
				float k = Mth.clamp((t - GuraState.GRAB_LIFT) / (float) (GuraState.GRAB_SLAM - GuraState.GRAB_LIFT), 0.0F, 1.0F);
				float slam = k * k;
				float x = Mth.lerp(reach, 0.0F, m.head.xRot - 1.5F);
				x = Mth.lerp(lift, x, -2.5F + tremble);
				x = Mth.lerp(slam, x, -0.45F);
				set(m.rightArm, x, 0.0F, 0.1F * (1 - slam), w);
				set(m.leftArm, -0.5F * reach * (1 - slam) + 0.3F * slam, 0.25F, -0.25F * slam, w);
				m.body.xRot += (0.12F * reach * (1 - lift) - 0.12F * lift * (1 - slam) + 0.6F * slam) * w;
				m.head.xRot += 0.35F * slam * w;
				m.rightLeg.xRot += (-0.45F * reach * (1 - lift) - 0.45F * slam) * w;
				m.leftLeg.xRot += (0.3F * reach * (1 - lift) + 0.35F * slam) * w;
			}
			case GuraState.RING -> {
				// C : ancrage bras écartés, poings levés au-dessus de la tête, double frappe vers le sol en se baissant
				float spread = sm(t / 9.0F);
				float raise = sm((t - 9.0F) / (GuraState.RING_CHARGE - 9.0F));
				float down = sm((t - GuraState.RING_CHARGE) / (float) (GuraState.RING_HIT - GuraState.RING_CHARGE));
				float pulse = 0.0F;
				for (int n = 1; n < GuraState.RING_PULSES; n++) {
					float ph = (t - (GuraState.RING_HIT + n * GuraState.RING_PULSE)) / 3.0F;
					if (ph > 0 && ph < 2) pulse = Math.max(pulse, ph < 1 ? ph : 2 - ph);        // le corps accuse chaque pulsation
				}
				float x = Mth.lerp(raise, -0.3F * spread, -2.9F);
				x = Mth.lerp(down, x, -0.35F);
				float z = Mth.lerp(raise, 1.3F * spread, 0.35F);
				z = Mth.lerp(down, z, 0.45F);
				set(m.rightArm, x + tremble * spread * (1 - down), 0.0F, z, w);
				set(m.leftArm, x - tremble * spread * (1 - down), 0.0F, -z, w);
				m.body.xRot += (-0.15F * raise * (1 - down) + 0.5F * down + 0.08F * pulse) * w;
				m.head.xRot += 0.3F * down * w;
				m.rightLeg.xRot += -0.35F * down * w;
				m.leftLeg.xRot += -0.35F * down * w;
			}
			case GuraState.TSUNAMI -> {
				// V : pose dominante bras grands ouverts, frappe à gauche puis à droite, puis pose de Barbe Blanche tenue
				// jusqu'à la fin : bras tendus sur les côtés à hauteur d'épaule, poings un peu en avant, jambes très écartées
				float spread = sm(t / 10.0F);
				float sl = sm((t - (GuraState.TSU_LEFT - 2)) / 2.0F) * (1 - sm((t - (GuraState.TSU_LEFT + 3)) / 4.0F));
				float sr = sm((t - (GuraState.TSU_RIGHT - 2)) / 2.0F) * (1 - sm((t - (GuraState.TSU_RIGHT + 3)) / 4.0F));
				float stance = sm((t - (GuraState.TSU_RISE - 4)) / 8.0F);
				float wave = Mth.sin(t * 0.4F) * 0.05F * stance;                     // les poings vibrent : ils tiennent les vagues
				float shake = (t < GuraState.TSU_RISE ? tremble * spread : 0.0F);
				set(m.leftArm, -0.15F * spread - 1.2F * sl - 0.3F * stance + wave + shake, 0.6F * sl - 0.15F * stance,
						-1.45F * spread - 0.6F * sl - 0.1F * stance, w);
				set(m.rightArm, -0.15F * spread - 1.2F * sr - 0.3F * stance - wave - shake, -0.6F * sr + 0.15F * stance,
						1.45F * spread + 0.6F * sr + 0.1F * stance, w);
				m.body.yRot += (0.35F * sl - 0.35F * sr) * w;
				m.body.xRot += (-0.1F * spread * (1 - stance) + 0.12F * stance) * w; // torse bombé, puis penché vers l'avant, ancré
				m.head.xRot += (-0.15F * spread - 0.1F * stance) * w;
				m.rightLeg.zRot += 0.38F * stance * w;                               // jambes écartées, posture ancrée au sol
				m.leftLeg.zRot -= 0.38F * stance * w;
				m.rightLeg.xRot += -0.12F * stance * w;
				m.leftLeg.xRot += -0.12F * stance * w;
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

	/** Pose d'un bras en vue à la 1re personne : épaule S et direction du bras D (vers le poing), repère de la vue. */
	public record Arm(Vector3f s, Vector3f d) {}

	/** Pose de repos : celle du bras vanilla (épaule, direction), pour un raccord sans à-coup. */
	private static final Arm REST = arm(0.50F, -0.82F, -0.66F, 0.26F, 0.38F, -0.44F);
	private static final Arm BACK = arm(0.46F, -0.76F, -0.55F, 0.02F, 0.8F, -0.5F);
	private static final Arm PUNCH = arm(0.30F, -0.64F, -0.78F, -0.22F, 0.36F, -1.0F);
	private static final Arm RECOIL = arm(0.34F, -0.68F, -0.70F, -0.18F, 0.42F, -0.9F);
	private static final Arm UP = arm(0.50F, -0.80F, -0.70F, 0.05F, 1.0F, -0.2F);
	private static final Arm SLAM = arm(0.40F, -0.70F, -0.95F, -0.1F, -0.15F, -1.0F);
	private static final Arm SPREAD = arm(0.55F, -0.76F, -0.75F, 0.65F, 0.4F, -0.65F);
	private static final Arm WIDE = arm(0.60F, -0.76F, -0.70F, 0.9F, 0.35F, -0.45F);
	private static final Arm REACH = arm(0.36F, -0.70F, -0.80F, -0.12F, 0.42F, -1.0F);

	private static Arm arm(float sx, float sy, float sz, float dx, float dy, float dz) {
		return new Arm(new Vector3f(sx, sy, sz), new Vector3f(dx, dy, dz).normalize());
	}

	private record Key(float t, Arm a) {}

	private static Key k(float t, Arm a) {
		return new Key(t, a);
	}

	/**
	 * Pose du bras principal (primary = true) ou de l'autre bras, en vue à la 1re personne, pour le bras DROIT (le bras
	 * gauche est le miroir). null = pose vanilla (le bras n'est pas animé par la technique).
	 */
	public static Arm firstPerson(View v, boolean primary) {
		Key[] keys = switch (v.action()) {
			case GuraState.AIR_CRACK -> primary ? new Key[] {k(0, REST), k(GuraState.CRACK_CHARGE - 1, BACK), k(GuraState.CRACK_HIT, PUNCH),
					k(GuraState.CRACK_HIT + 3, RECOIL), k(GuraState.CRACK_HOLD, PUNCH), k(GuraState.CRACK_LENGTH, REST)} : null;
			case GuraState.GRAB -> primary ? new Key[] {k(0, REST), k(4, REACH), k(GuraState.GRAB_CATCH, REACH), k(GuraState.GRAB_LIFT - 1, UP),
					k(GuraState.GRAB_LIFT, UP), k(GuraState.GRAB_SLAM, SLAM), k(GuraState.GRAB_RELEASE, SLAM), k(GuraState.GRAB_LENGTH, REST)} : null;
			case GuraState.RING -> new Key[] {k(0, REST), k(9, SPREAD), k(GuraState.RING_CHARGE, UP), k(GuraState.RING_HIT, SLAM),
					k(GuraState.RING_HIT + 2 * GuraState.RING_PULSE + 4, SLAM), k(GuraState.RING_LENGTH, REST)};
			case GuraState.TSUNAMI -> primary
					? new Key[] {k(0, REST), k(10, WIDE), k(GuraState.TSU_RIGHT - 2, WIDE), k(GuraState.TSU_RIGHT - 1, BACK), k(GuraState.TSU_RIGHT + 1, SPREAD),
							k(GuraState.TSU_RISE + 2, SPREAD), k(GuraState.TSU_RISE + 8, WIDE), k(GuraState.TSU_LENGTH - 8, WIDE), k(GuraState.TSU_LENGTH, REST)}
					: new Key[] {k(0, REST), k(10, WIDE), k(GuraState.TSU_LEFT - 2, WIDE), k(GuraState.TSU_LEFT - 1, BACK), k(GuraState.TSU_LEFT + 1, SPREAD),
							k(GuraState.TSU_RISE, SPREAD), k(GuraState.TSU_RISE + 6, WIDE), k(GuraState.TSU_LENGTH - 8, WIDE), k(GuraState.TSU_LENGTH, REST)};
			default -> null;
		};
		if (keys == null) return null;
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
		// tremblement pendant la concentration
		float tremble = v.energy() * 0.025F;
		Vector3f d = new Vector3f(res.d()).add(Mth.sin(t * 2.9F) * tremble, Mth.cos(t * 3.3F) * tremble, 0.0F);
		return new Arm(res.s(), d.normalize());
	}
}
