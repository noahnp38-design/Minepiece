package minepiece.noah.client.magu;

import minepiece.noah.ability.magu.MaguState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.joml.Vector3f;

/**
 * Magu Magu no Mi : chronologie des animations, calculée depuis l'état synchronisé (MaguState, identique pour tous les
 * clients) avec la fraction de tick (interpolation entre deux ticks serveur). Une seule source pour :
 *  - la pose du corps en 3e personne (appuis, torse, tête, bras, abaissement du centre de gravité) ;
 *  - le moteur de transformation (MagmaLimb) : niveau de magma de chaque bras (main -> avant-bras -> bras entier),
 *    volume, chaleur des fissures, angle du coude ;
 *  - les modèles attachés à la main (poing géant, tête de chien, main du Meigo, poings du Ryusei) ;
 *  - les bras en 1re personne.
 */
public final class MaguAnim {
	public static final RenderStateDataKey<View> KEY = RenderStateDataKey.create(() -> "minepiece magu view");

	/** État visuel d'un joueur pour une image. Angles en radians sauf les coudes (degrés). */
	public static final class View {
		/** Identifiant réseau du joueur (modèles déjà lancés, points d'attache des particules). */
		public int id;
		public int kind;
		public float t;
		public int strikes;
		/** Niveau de magma des bras (0 peau normale -> 1 bras entier de magma). */
		public float armR, armL;
		/** Meigo : seuls la main et l'avant-bras se transforment (le haut du bras reste de chair). */
		public boolean lowerOnly;
		public float swellR = 1, swellL = 1;
		public float heatR = 1, heatL = 1;
		public float elbowR, elbowL;
		/** Poing géant attaché à la main (0 = aucun), temps de son animation de formation (s). */
		public float fistR, fistL, fistFormR, fistFormL;
		/** Poing qui glisse vers l'avant juste avant le lancer (pixels). */
		public float fistPush;
		/** Tête de chien en formation au bout du bras, ouverture de la mâchoire. */
		public float hound, jaw;
		/** Main du Meigo (échelle 0..1) et doigts repliés (0..1). */
		public float meigo, clench;
		/** Éclair de l'impact / du lancer (0..1). */
		public float flash;
		/** Abaissement du corps (pixels du modèle). */
		public float drop;
		public float tremble;
		/** Le bras est remplacé par le squelette articulé (bras vanilla caché). */
		public boolean rigR, rigL;
		public float fade = 1;
	}

	private MaguAnim() {}

	static float sm(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}

	/** Courbe à images clés {t, valeur} (lissée entre deux clés). */
	static float kf(float t, float... keys) {
		if (t <= keys[0]) {
			return keys[1];
		}
		for (int i = 0; i + 3 < keys.length; i += 2) {
			if (t <= keys[i + 2]) {
				float f = sm((t - keys[i]) / Math.max(1.0E-4F, keys[i + 2] - keys[i]));
				return Mth.lerp(f, keys[i + 1], keys[i + 3]);
			}
		}
		return keys[keys.length - 1];
	}

	/** null si l'entité n'utilise aucune technique du Magu Magu no Mi. */
	public static View of(Entity e, float partial) {
		int kind = MaguState.kind(e);
		if (kind == MaguState.NONE) {
			return null;
		}
		float t = MaguState.elapsed(e, partial);
		int strikes = MaguState.param(e);
		if (t < 0 || t > MaguState.length(kind, strikes) + 2) {
			return null;
		}
		View v = new View();
		v.id = e.getId();
		v.kind = kind;
		v.t = t;
		v.strikes = strikes;
		switch (kind) {
			case MaguState.DAI_FUNKA -> daiFunka(v, t);
			case MaguState.INUGAMI -> inugami(v, t);
			case MaguState.MEIGO -> meigo(v, t);
			case MaguState.RYUSEI -> ryusei(v, t, strikes);
			default -> {
				return null;
			}
		}
		return v;
	}

	private static void daiFunka(View v, float t) {
		v.rigR = true;
		float back = 1.0F - sm((t - 22.0F) / 6.0F);
		// fissures sur la main -> la main rougit -> avant-bras -> bras entier
		v.armR = (0.3F * sm(t / 4.0F) + 0.3F * sm((t - 4.0F) / 4.0F) + 0.4F * sm((t - 8.0F) / 4.0F)) * back;
		v.swellR = 1.0F + 0.35F * sm((t - 8.0F) / 10.0F) - 0.35F * sm((t - 21.0F) / 6.0F);
		v.heatR = 0.85F + 0.65F * sm((t - MaguState.DF_FORM) / 4.0F) + 0.5F * sm((t - 19) / 1.0F) * (1 - sm((t - 22) / 4.0F));
		v.elbowR = kf(t, 0, 0, MaguState.DF_PREP, 100, MaguState.DF_TENSION, 112, MaguState.DF_LAUNCH, 0, 23, 18, MaguState.DF_END, 0);
		if (t >= MaguState.DF_PREP && t < MaguState.DF_LAUNCH + 0.6F) {
			v.fistR = 0.55F + 0.45F * sm((t - MaguState.DF_PREP) / 9.0F);
			v.fistFormR = (t - MaguState.DF_PREP) / 20.0F;
			v.fistPush = 10.0F * sm((t - 18.5F) / 2.0F);
		}
		v.tremble = 0.02F * sm((t - 8) / 4) + 0.05F * sm((t - MaguState.DF_FORM) / 4) * (1 - sm((t - MaguState.DF_LAUNCH) / 1.0F));
		v.flash = sm((t - 19.5F) / 0.8F) * (1 - sm((t - 21.0F) / 3.0F));
		v.drop = kf(t, 0, 0, MaguState.DF_PREP, 2.2F, MaguState.DF_TENSION, 3.0F, MaguState.DF_STRIKE_END, 1.6F, MaguState.DF_END, 0);
		v.fade = 1.0F - sm((t - (MaguState.DF_END - 5)) / 5.0F);
	}

	private static void inugami(View v, float t) {
		v.rigR = true;
		float back = 1.0F - sm((t - 21.0F) / 6.0F);
		v.armR = sm((t - 4.0F) / 8.0F) * back;
		v.swellR = 1.0F + 0.5F * sm((t - 8.0F) / 6.0F) - 0.5F * sm((t - 20.0F) / 6.0F);
		v.heatR = 0.9F + 0.6F * sm((t - MaguState.IG_ARM) / 5.0F);
		v.elbowR = kf(t, 0, 0, MaguState.IG_PREP, 60, MaguState.IG_ARM, 65, MaguState.IG_HEAD, 25, MaguState.IG_LAUNCH + 1, 0);
		if (t >= MaguState.IG_ARM - 1 && t < MaguState.IG_LAUNCH + 0.6F) {
			v.hound = sm((t - (MaguState.IG_ARM - 1)) / 6.0F);
			v.jaw = 0.55F * sm((t - 15.0F) / 3.0F);
		}
		v.tremble = 0.03F * sm((t - MaguState.IG_ARM) / 3) * (1 - sm((t - MaguState.IG_LAUNCH) / 1.0F));
		v.flash = sm((t - 17.5F) / 0.8F) * (1 - sm((t - 19.5F) / 3.0F));
		v.drop = kf(t, 0, 0, MaguState.IG_PREP, 2.0F, MaguState.IG_HEAD, 2.4F, MaguState.IG_LAUNCH + 2, 1.4F, MaguState.IG_END, 0);
		v.fade = 1.0F - sm((t - (MaguState.IG_END - 5)) / 5.0F);
	}

	private static void meigo(View v, float t) {
		v.rigR = true;
		v.lowerOnly = true;
		float grow = sm((t - MaguState.ME_POSTURE) / 4.0F) * (1.0F - sm((t - 12.0F) / 5.0F));
		v.armR = 0.65F * grow;
		v.meigo = grow;
		v.clench = sm(t / MaguState.ME_POSTURE);
		v.heatR = 1.0F + 1.1F * sm((t - 5.0F) / 3.0F) * (1.0F - sm((t - 12.0F) / 4.0F));
		v.swellR = 1.0F;
		v.elbowR = kf(t, 0, 0, MaguState.ME_POSTURE, 105, MaguState.ME_TRANSFORM, 110, MaguState.ME_IMPACT - 0.5F, 0, 13, 35, MaguState.ME_END, 0);
		v.tremble = 0.035F * sm((t - 4) / 3) * (1 - sm((t - MaguState.ME_TRANSFORM) / 1.0F));
		v.flash = sm((t - (MaguState.ME_IMPACT - 0.6F)) / 0.6F) * (1 - sm((t - MaguState.ME_IMPACT) / 2.5F));
		v.drop = kf(t, 0, 0, MaguState.ME_POSTURE, 3.2F, MaguState.ME_TRANSFORM, 3.4F, MaguState.ME_IMPACT, 4.0F, MaguState.ME_END, 0);
		v.fade = 1.0F - sm((t - (MaguState.ME_END - 5)) / 5.0F);
	}

	/** Ryusei Kazan : instant du coup n° i (le poing de la main qui frappe part vers le ciel). */
	public static float strikeTime(int i) {
		return MaguState.RK_GROW + i * MaguState.RK_STRIKE_EVERY;
	}

	private static void ryusei(View v, float t, int n) {
		v.rigR = v.rigL = true;
		int len = MaguState.ryuseiLength(Math.max(1, n));
		float back = 1.0F - sm((t - (len - 12)) / 12.0F);
		float lvl = sm(t / 16.0F) * back;
		v.armR = v.armL = lvl;
		float sw = 1.0F + 0.45F * sm((t - 18.0F) / 14.0F) * back;
		v.swellR = v.swellL = sw;
		v.heatR = v.heatL = 0.9F + 0.6F * sm((t - MaguState.RK_TRANSFORM) / 10.0F);
		float strikeEnd = strikeTime(Math.max(1, n));
		// phase 2 : les poings géants se forment autour des deux mains, bras baissés un instant
		if (t >= MaguState.RK_TRANSFORM - 2 && t < strikeEnd) {
			float form = sm((t - (MaguState.RK_TRANSFORM - 2)) / 12.0F);
			v.fistR = v.fistL = 0.45F * form;
			v.fistFormR = v.fistFormL = (t - (MaguState.RK_TRANSFORM - 2)) / 20.0F;
			if (t >= MaguState.RK_GROW) {
				// chaque coup lance le poing de la main qui frappe ; il se reforme aussitôt
				int i = (int) ((t - MaguState.RK_GROW) / MaguState.RK_STRIKE_EVERY);
				float since = t - strikeTime(i);
				float refill = sm((since - 0.6F) / 2.0F);
				if (i % 2 == 0) {
					v.fistR *= refill;
					v.fistFormR = (since - 0.6F) / 20.0F;
				} else {
					v.fistL *= refill;
					v.fistFormL = (since - 0.6F) / 20.0F;
				}
			}
		}
		v.elbowR = v.elbowL = kf(t, 0, 0, MaguState.RK_TRANSFORM, 35, MaguState.RK_GROW - 4, 55, MaguState.RK_GROW, 10);
		v.tremble = 0.025F * sm((t - 8) / 8) * (1 - sm((t - strikeEnd) / 4));
		v.drop = kf(t, 0, 0, 10, 3.0F, MaguState.RK_GROW, 3.6F, strikeEnd, 3.0F, len, 0);
		v.fade = 1.0F - sm((t - (len - 6)) / 6.0F);
	}

	// ------------------------------------------------------------------ 3e personne : pose du modèle

	/** Pose du joueur. Appelé après toutes les poses vanilla (setupAnim). */
	public static void pose(HumanoidModel<?> m, View v) {
		if (v == null) {
			return;
		}
		float t = v.t;
		float w = sm(t / 2.5F) * v.fade;
		float tr = Mth.sin(t * 2.9F) * v.tremble;
		float look = m.head.xRot;
		switch (v.kind) {
			case MaguState.DAI_FUNKA -> {
				// appuis écartés, genoux fléchis ; le torse tourne vers la droite, bras droit armé en arrière, bras gauche
				// devant ; puis poussée de la jambe arrière, pivot brutal du torse, l'épaule suit, le bras est projeté
				float strike = sm((t - (MaguState.DF_LAUNCH - 2.0F)) / 2.0F);
				float rec = sm((t - MaguState.DF_STRIKE_END) / 5.0F);
				float twist = kf(t, 0, 0, MaguState.DF_PREP, 0.55F, MaguState.DF_TENSION, 0.7F, MaguState.DF_LAUNCH, -0.6F, MaguState.DF_END - 2, -0.2F);
				twist(m, (twist + tr) * w);
				// armé : bras écarté à hauteur d'épaule, avant-bras relevé (le poing géant se forme au-dessus de l'épaule)
				float armX = Mth.lerp(strike, kf(t, 0, 0, MaguState.DF_PREP, -0.35F, MaguState.DF_TENSION, -0.45F), look - 1.57F);
				float armZ = Mth.lerp(strike, kf(t, 0, 0, MaguState.DF_PREP, 1.25F, MaguState.DF_TENSION, 1.35F), 0.05F);
				armX = Mth.lerp(rec, armX, look - 1.35F);
				set(m.rightArm, armX + tr, m.rightArm.yRot + Mth.lerp(strike, 0.25F, 0.0F), armZ, w);
				set(m.leftArm, Mth.lerp(strike, -1.25F, 0.45F), m.leftArm.yRot + Mth.lerp(strike, -0.45F, 0.1F), -0.15F, w);
				legs(m, Mth.lerp(strike, 0.45F, 0.7F), Mth.lerp(strike, -0.42F, -0.55F), 0.2F, w);
				m.body.xRot += Mth.lerp(strike, 0.06F, 0.2F) * w;
				m.head.yRot -= twist * 0.6F * w;
			}
			case MaguState.INUGAMI -> {
				// posture de trois-quarts, bras droit gonflé tenu bas en arrière, pivot vers la cible, projection, suivi
				float fwd = sm((t - MaguState.IG_ARM) / 5.0F);
				float proj = sm((t - (MaguState.IG_LAUNCH - 1.5F)) / 1.5F);
				float twist = kf(t, 0, 0, MaguState.IG_PREP, 0.5F, MaguState.IG_ARM, 0.55F, MaguState.IG_HEAD, 0.25F, MaguState.IG_LAUNCH + 1, -0.45F,
						MaguState.IG_END, -0.2F);
				twist(m, (twist + tr) * w);
				float armX = Mth.lerp(fwd, 0.45F, look - 1.3F);
				armX = Mth.lerp(proj, armX, look - 1.57F);
				set(m.rightArm, armX + tr, m.rightArm.yRot, Mth.lerp(fwd, 0.3F, 0.0F), w);
				set(m.leftArm, Mth.lerp(proj, -0.9F, 0.55F), m.leftArm.yRot - 0.3F * (1 - proj), -0.1F, w);
				legs(m, 0.42F + 0.15F * proj, -0.38F - 0.12F * proj, 0.18F, w);
				m.body.xRot += (0.08F + 0.14F * proj) * w;
				m.head.yRot -= twist * 0.6F * w;
			}
			case MaguState.MEIGO -> {
				// centre de gravité très bas, appui sur la jambe arrière, main droite près du corps doigts crispés ; avancée
				// explosive : main projetée, le torse suit, la jambe avant absorbe ; puis le bras revient
				float strike = sm((t - MaguState.ME_TRANSFORM) / (MaguState.ME_IMPACT - MaguState.ME_TRANSFORM - 0.5F));
				float rec = sm((t - (MaguState.ME_IMPACT + 1)) / 6.0F);
				float twist = kf(t, 0, 0, MaguState.ME_POSTURE, 0.55F, MaguState.ME_TRANSFORM, 0.6F, MaguState.ME_IMPACT, -0.55F, MaguState.ME_END, -0.1F);
				twist(m, (twist + tr) * w);
				float armX = Mth.lerp(strike, -0.35F, look - 1.57F);
				armX = Mth.lerp(rec, armX, -0.6F);
				set(m.rightArm, armX + tr, m.rightArm.yRot + 0.35F * (1 - strike), 0.1F, w);
				set(m.leftArm, Mth.lerp(strike, -0.9F, 0.6F), m.leftArm.yRot - 0.2F, -0.2F, w);
				legs(m, Mth.lerp(strike, 0.55F, 0.75F), Mth.lerp(strike, -0.45F, -0.7F), 0.26F, w);
				m.body.xRot += Mth.lerp(strike, 0.12F, 0.32F) * w * (1 - rec * 0.6F);
				m.head.yRot -= twist * 0.6F * w;
			}
			case MaguState.RYUSEI -> {
				int n = Math.max(1, v.strikes);
				float strikeEnd = strikeTime(n);
				float sky = sm((t - MaguState.RK_TRANSFORM) / 8.0F) * (1 - sm((t - strikeEnd - 4) / 8.0F));
				// phase 1-2 : jambes très écartées, torse légèrement redressé, bras baissés puis regard vers le ciel
				float low = sm(t / 8.0F) * (1 - sm((t - MaguState.RK_TRANSFORM) / 6.0F)) + 0.5F * sm((t - (MaguState.RK_GROW - 6)) / 4.0F);
				float upR = -0.35F * low, upL = -0.35F * low;
				float twist = 0;
				if (t >= MaguState.RK_GROW && t < strikeEnd + 2) {
					// phase 3 : coups vers le ciel en alternance ; l'épaule recule à chaque coup, le torse suit
					int i = (int) ((t - MaguState.RK_GROW) / MaguState.RK_STRIKE_EVERY);
					float since = t - strikeTime(i);
					float punch = sm(since / 0.9F) * (1 - 0.35F * sm((since - 1.2F) / 1.8F));
					boolean right = i % 2 == 0;
					float hi = -2.95F, lo = -1.6F;
					if (right) {
						upR = Mth.lerp(punch, lo, hi);
						upL = Mth.lerp(punch, hi, lo);
					} else {
						upL = Mth.lerp(punch, lo, hi);
						upR = Mth.lerp(punch, hi, lo);
					}
					twist = (right ? -0.18F : 0.18F) * punch;
				}
				twist(m, (twist + tr) * w);
				set(m.rightArm, upR + tr, m.rightArm.yRot, 0.25F * (1 - sky) + 0.12F, w);
				set(m.leftArm, upL - tr, m.leftArm.yRot, -0.25F * (1 - sky) - 0.12F, w);
				legsWide(m, 0.42F, w);
				m.body.xRot += -0.12F * sky * w;
				m.head.xRot = Mth.lerp(sky * w, m.head.xRot, -0.75F);
			}
			default -> {}
		}
	}

	/**
	 * Torse tourné de yaw (rad) : comme le coup de poing vanilla, les épaules suivent la rotation (positif : épaule droite
	 * en arrière).
	 */
	private static void twist(HumanoidModel<?> m, float yaw) {
		m.body.yRot += yaw;
		float y = m.body.yRot;
		m.rightArm.z = Mth.sin(y) * 5.0F;
		m.rightArm.x = -Mth.cos(y) * 5.0F;
		m.leftArm.z = -Mth.sin(y) * 5.0F;
		m.leftArm.x = Mth.cos(y) * 5.0F;
		m.rightArm.yRot += yaw;
		m.leftArm.yRot += yaw;
	}

	/** Jambe droite (arrière) et gauche (avant) en fente, écartées. */
	private static void legs(HumanoidModel<?> m, float rear, float front, float spread, float w) {
		set(m.rightLeg, rear, 0.12F, spread, w);
		set(m.leftLeg, front, -0.12F, -spread * 0.6F, w);
	}

	private static void legsWide(HumanoidModel<?> m, float spread, float w) {
		set(m.rightLeg, 0.08F, 0.25F, spread, w);
		set(m.leftLeg, -0.08F, -0.25F, -spread, w);
	}

	private static void set(ModelPart p, float x, float y, float z, float w) {
		p.xRot = Mth.lerp(w, p.xRot, x);
		p.yRot = Mth.lerp(w, p.yRot, y);
		p.zRot = Mth.lerp(w, p.zRot, z);
	}

	/** Abaissement du corps (blocs, à appliquer dans setupRotations) : les jambes écartées gardent les pieds au sol. */
	public static float drop(View v) {
		return v == null ? 0.0F : v.drop * v.fade / 16.0F * 0.9375F;
	}

	// ------------------------------------------------------------------ 1re personne : bras (repère de la vue)

	/** Pose d'un bras en 1re personne : épaule S et direction D (vers la main), repère de la vue, bras DROIT. */
	public record Arm(Vector3f s, Vector3f d) {}

	private static final Arm REST = arm(0.50F, -0.82F, -0.66F, 0.26F, 0.38F, -0.44F);
	private static final Arm BACK = arm(0.52F, -0.78F, -0.45F, 0.1F, 0.75F, -0.3F);
	private static final Arm CLOSE = arm(0.40F, -0.80F, -0.55F, -0.25F, 0.55F, -0.6F);
	private static final Arm PUNCH = arm(0.28F, -0.62F, -0.80F, -0.2F, 0.34F, -1.0F);
	private static final Arm RECOIL = arm(0.34F, -0.66F, -0.70F, -0.14F, 0.45F, -0.9F);
	private static final Arm LOW = arm(0.46F, -0.86F, -0.6F, 0.18F, 0.8F, -0.6F);
	private static final Arm UP = arm(0.42F, -0.70F, -0.80F, 0.05F, 1.0F, -0.35F);
	private static final Arm GUARD = arm(0.36F, -0.74F, -0.75F, -0.3F, 0.5F, -0.9F);

	private static Arm arm(float sx, float sy, float sz, float dx, float dy, float dz) {
		return new Arm(new Vector3f(sx, sy, sz), new Vector3f(dx, dy, dz).normalize());
	}

	private record Key(float t, Arm a) {}

	private static Key k(float t, Arm a) {
		return new Key(t, a);
	}

	/** Pose du bras droit (right) ou gauche ; null = bras vanilla. */
	public static Arm firstPerson(View v, boolean right) {
		Key[] keys = switch (v.kind) {
			case MaguState.DAI_FUNKA -> right ? new Key[] {k(0, REST), k(MaguState.DF_PREP, BACK), k(MaguState.DF_TENSION, BACK),
					k(MaguState.DF_LAUNCH, PUNCH), k(MaguState.DF_STRIKE_END + 1, RECOIL), k(MaguState.DF_END, REST)}
					: new Key[] {k(0, REST), k(MaguState.DF_PREP, GUARD), k(MaguState.DF_TENSION, GUARD), k(MaguState.DF_LAUNCH, LOW), k(MaguState.DF_END, REST)};
			case MaguState.INUGAMI -> right ? new Key[] {k(0, REST), k(MaguState.IG_PREP, LOW), k(MaguState.IG_ARM, LOW), k(MaguState.IG_HEAD, CLOSE),
					k(MaguState.IG_LAUNCH + 1, PUNCH), k(MaguState.IG_END - 4, PUNCH), k(MaguState.IG_END, REST)} : null;
			case MaguState.MEIGO -> right ? new Key[] {k(0, REST), k(MaguState.ME_POSTURE, CLOSE), k(MaguState.ME_TRANSFORM, CLOSE),
					k(MaguState.ME_IMPACT, PUNCH), k(MaguState.ME_IMPACT + 3, RECOIL), k(MaguState.ME_END, REST)} : null;
			case MaguState.RYUSEI -> ryuseiKeys(v, right);
			default -> null;
		};
		if (keys == null) {
			return null;
		}
		float t = v.t;
		Arm res = keys[keys.length - 1].a();
		for (int i = 0; i + 1 < keys.length; i++) {
			if (t <= keys[i + 1].t()) {
				float f = sm((t - keys[i].t()) / Math.max(0.001F, keys[i + 1].t() - keys[i].t()));
				Arm a = keys[i].a(), b = keys[i + 1].a();
				res = new Arm(new Vector3f(a.s()).lerp(b.s(), f), new Vector3f(a.d()).lerp(b.d(), f).normalize());
				break;
			}
		}
		float tr = v.tremble * 0.6F;
		Vector3f d = new Vector3f(res.d()).add(Mth.sin(t * 2.9F) * tr, Mth.cos(t * 3.3F) * tr, 0.0F);
		return new Arm(res.s(), d.normalize());
	}

	private static Key[] ryuseiKeys(View v, boolean right) {
		int n = Math.max(1, v.strikes);
		float t = v.t;
		float end = strikeTime(n);
		if (t < MaguState.RK_GROW || t > end + 2) {
			return new Key[] {k(0, REST), k(MaguState.RK_TRANSFORM, LOW), k(MaguState.RK_GROW, LOW), k(end + 2, LOW),
					k(MaguState.ryuseiLength(n), REST)};
		}
		int i = (int) ((t - MaguState.RK_GROW) / MaguState.RK_STRIKE_EVERY);
		float since = t - strikeTime(i);
		boolean mine = (i % 2 == 0) == right;
		float k = sm(since / 0.9F);
		Arm a = mine ? new Arm(new Vector3f(LOW.s()).lerp(UP.s(), k), new Vector3f(LOW.d()).lerp(UP.d(), k).normalize())
				: new Arm(new Vector3f(UP.s()).lerp(LOW.s(), k), new Vector3f(UP.d()).lerp(LOW.d(), k).normalize());
		return new Key[] {k(0, a), k(1, a)};
	}
}
