package minepiece.noah.client.phoenix;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import minepiece.noah.ability.phoenix.PhoenixAnim;
import minepiece.noah.ability.phoenix.PhoenixState;
import minepiece.noah.ability.phoenix.PhoenixUlt;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * Ce que le rendu doit dessiner pour un joueur phénix à cette image : modèles visibles (hybride / phénix), leurs poses
 * (animations des .bbmodel mélangées : locomotion, vol, techniques, régénération, transformations, puis mouvements
 * secondaires procéduraux), orientation du corps en vol (tangage, roulis), effets de transformation.
 * Calculé une fois par image dans AvatarRendererMixin, identique pour tous les clients (temps de jeu + état synchronisé).
 */
public final class PhoenixView {
	public static final RenderStateDataKey<PhoenixView> KEY = RenderStateDataKey.create(() -> "minepiece phoenix");
	/** Maillons des chaînes d'anneaux dorés (os chain_k_j des _v2.bbmodel, cf. make_phoenix_models.py) : queue du phénix, bas du dos de l'hybride. */
	public static final int FULL_CHAIN = 20;
	public static final int HYBRID_CHAIN = 9;
	/** Posé : courbure de chaque maillon de la queue (degrés) : elle descend en arc jusqu'au sol puis traîne à plat derrière l'oiseau. */
	private static final float[] CHAIN_PERCH = {11, 8, 7, 3, -3, -9, -12, -10, -4, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};

	public boolean realInvisible;
	public BbModel.Pose hybrid;       // null = forme hybride invisible
	public BbModel.Pose full;         // null = phénix invisible
	public boolean hideArms, hidePlayer;
	public float pitch, roll, pivot;  // orientation du corps (degrés) autour de la hauteur pivot (blocs)
	public int form, prev, anim, flight;
	public float progress = 1.0F;     // transformation (0..1)
	public float transSeconds;        // temps écoulé dans la transformation
	public float animTime = -1.0F;
	public float speed;               // blocs / tick
	public float regen;               // intensité des flammes de régénération (0..1)
	public int regenZone;
	public float age;
	public float flameBoost;          // vol rapide, techniques : flammes plus longues
	/** Ailes hybrides : 1 = ailes pleines ; 0..1 = ailes encore (ou de nouveau) faites de feu pur, translucides. */
	public float wingSolid = 1.0F;
	/** Ailes hybrides : intensité du feu (transformation : les ailes naissent / se dissolvent dans un brasier). */
	public float wingHeat;
	public float[] legR = new float[3], legL = new float[3], body = new float[3];

	/** Mémoire par entité (lissages, retard des plumes, roulis). */
	static final class Memory {
		float lastAge = -1, yaw, turn, roll, pitch, prevMode, curMode, modeSince;
		float lagRz, lagRy, lagLz, lagLy, armRz, armRy, armLz, armLy;
		float tailSway, tailStretch, chainDrag;
		float walkW, runW;        // poids lissés marche / course (pas de saut de pose au sprint)
		float lastLoco;
	}

	private static final Int2ObjectOpenHashMap<Memory> MEMORY = new Int2ObjectOpenHashMap<>();

	public static void forget() {
		MEMORY.clear();
	}

	private static float sm(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}

	private static String flightAnim(int mode) {
		return switch (mode) {
			case PhoenixAnim.FLY_HOVER -> "flight_idle";
			case PhoenixAnim.FLY_FAST -> "flight_fast";
			case PhoenixAnim.FLY_GLIDE -> "flight_glide";
			case PhoenixAnim.FLY_DIVE -> "flight_dive";
			case PhoenixAnim.FLY_BRAKE -> "flight_brake";
			default -> "flight_flap";
		};
	}

	private static String attackAnim(int anim) {
		return switch (anim) {
			case PhoenixAnim.ANIM_BLUE_BIRD -> "blue_bird_cast";
			case PhoenixAnim.ANIM_HOOIN_GROUND -> "hoo_in_ground";
			case PhoenixAnim.ANIM_HOOIN_AIR -> "hoo_in_air";
			case PhoenixAnim.ANIM_HOOIN_LEAP -> "takeoff";    // bond du Hoo-in avant la chute en météore
			case PhoenixAnim.ANIM_STORM -> "phoenix_storm_cast";
			case PhoenixAnim.ANIM_ONGLE -> "ongle";
			default -> null;
		};
	}

	/** null si le joueur n'a rien du phénix à afficher. */
	public static PhoenixView of(LivingEntity e, float partial, boolean realInvisible, float walkPos, float walkSpeed, boolean sprinting) {
		PhoenixState s = e.getAttached(ModAttachments.PHOENIX);
		if (s == null) {
			return null;
		}
		float now = e.level().getGameTime() + partial;
		boolean regenOn = now < s.regenEnd() + 6;
		if (s.form() == PhoenixAnim.HUMAN && s.prev() == PhoenixAnim.HUMAN && !regenOn) {
			return null;
		}
		PhoenixView v = new PhoenixView();
		v.realInvisible = realInvisible;
		v.form = s.form();
		v.prev = s.prev();
		v.flight = s.flight();
		v.age = e.tickCount + partial;
		float age = v.age;
		v.progress = PhoenixAnim.transition(s, now);
		boolean trans = PhoenixAnim.transitioning(s, now);
		v.transSeconds = (now - s.formStart()) / 20.0F;
		v.animTime = PhoenixAnim.animTime(s, now);
		v.anim = v.animTime < 0 ? 0 : s.anim();
		double dx = e.getX() - e.xo, dy = e.getY() - e.yo, dz = e.getZ() - e.zo;
		float h = (float) Math.sqrt(dx * dx + dz * dz);
		v.speed = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
		float velPitch = (float) Math.toDegrees(Math.atan2(dy, Math.max(0.02, h)));
		if (v.speed < 0.08F) velPitch = 0.0F;

		Memory m = MEMORY.computeIfAbsent(e.getId(), id -> new Memory());
		float dt = m.lastAge < 0 ? 0.0F : Mth.clamp(age - m.lastAge, 0.0F, 3.0F);
		m.lastAge = age;
		float yaw = e.getYRot();
		float dyaw = Mth.wrapDegrees(yaw - m.yaw);
		m.yaw = yaw;
		if (dt > 0.0F) {
			float rate = dyaw / dt;
			m.turn += (rate - m.turn) * Math.min(1.0F, 0.25F * dt);
		}
		if (m.curMode != s.flight()) {
			m.prevMode = m.curMode;
			m.curMode = s.flight();
			m.modeSince = age;
		}
		float modeBlend = sm((age - m.modeSince) / 9.0F);     // fondu entre deux modes de vol (~0,45 s)

		// ---------------------------------------------------------------- visibilité des formes
		float t = v.transSeconds;
		boolean showHybrid = false, showFull = false;
		float tHybrid = -1, tFull = -1;
		String hybridTrans = null, fullTrans = null;
		if (!trans) {
			showHybrid = s.form() == PhoenixAnim.HYBRID;
			showFull = s.form() == PhoenixAnim.PHOENIX;
		} else if (s.prev() == PhoenixAnim.HUMAN && s.form() == PhoenixAnim.HYBRID) {
			showHybrid = true;
			hybridTrans = "transform_hybrid";
			tHybrid = v.progress * 2.0F;
			v.hideArms = tHybrid > 0.45F;
		} else if (s.prev() == PhoenixAnim.HYBRID && s.form() == PhoenixAnim.HUMAN) {
			showHybrid = true;
			hybridTrans = "transform_human";
			tHybrid = v.progress * 1.5F;
			v.hideArms = tHybrid < 1.1F;
		} else if (s.prev() == PhoenixAnim.HYBRID && s.form() == PhoenixAnim.PHOENIX) {
			float tt = v.progress * 3.0F;
			showHybrid = tt < 1.62F;
			hybridTrans = "transform_full";
			tHybrid = tt;
			showFull = tt > 1.05F;
			fullTrans = "transform_full";
			tFull = tt;
			v.hidePlayer = tt > 1.25F;
			v.hideArms = true;
		} else if (s.prev() == PhoenixAnim.PHOENIX) {
			float tt = v.progress * 2.0F;
			showFull = tt < 1.52F;
			fullTrans = s.form() == PhoenixAnim.HUMAN ? "transform_human" : "transform_hybrid";
			tFull = tt;
			v.hidePlayer = tt < 1.2F;
			if (s.form() == PhoenixAnim.HYBRID) {
				showHybrid = tt > 1.0F;
				hybridTrans = "transform_hybrid";
				tHybrid = Math.max(0.0F, (tt - 1.0F) * 2.0F);
				v.hideArms = true;
			}
		} else if (s.prev() == PhoenixAnim.HUMAN && s.form() == PhoenixAnim.PHOENIX) {
			float tt = v.progress * 3.0F;
			showFull = tt > 1.05F;
			fullTrans = "transform_full";
			tFull = tt;
			v.hidePlayer = tt > 1.25F;
		}
		// ailes hybrides : elles naissent d'un brasier (feu pur translucide, puis ailes pleines) et s'y dissolvent au retour
		if (trans && showHybrid && hybridTrans != null) {
			if (hybridTrans.equals("transform_hybrid")) {
				v.wingSolid = sm((tHybrid - 0.45F) / 0.6F);
				v.wingHeat = sm(tHybrid / 0.3F) * (1.0F - sm((tHybrid - 1.45F) / 0.55F)) + 0.6F * bump(tHybrid, 1.3F, 1.8F);
			} else if (hybridTrans.equals("transform_human")) {
				v.wingSolid = 1.0F - sm((tHybrid - 0.25F) / 0.6F);
				v.wingHeat = sm(tHybrid / 0.25F) * (1.0F - sm((tHybrid - 1.05F) / 0.35F));
			} else {
				v.wingSolid = 1.0F - sm((tHybrid - 0.55F) / 0.6F);
				v.wingHeat = sm(tHybrid / 0.5F);
			}
		}
		if (showFull && !trans) {
			v.hidePlayer = true;
		}
		if (showHybrid && !trans) {
			v.hideArms = true;      // forme hybride : les bras SONT les ailes (jamais de bras humains visibles à travers)
		}

		boolean flying = s.flying();
		float animSec = v.animTime / 20.0F;
		String attack = attackAnim(v.anim);
		// ultime : la pose suit les temps forts du combo (PhoenixUlt.anim), le vol continue dessous
		boolean ult = PhoenixUlt.isUlt(v.anim);
		boolean ultFull = v.anim == PhoenixAnim.ANIM_ULT_FULL;
		float ultSec = 0.0F;
		if (ult) {
			PhoenixUlt.Anim ua = PhoenixUlt.anim(ultFull, v.animTime);
			attack = ua == null ? null : ua.name();
			ultSec = ua == null ? 0.0F : ua.sec();
		}
		// régénération
		if (regenOn && now >= s.regenStart()) {
			float in = sm((now - s.regenStart()) / 6.0F);
			float out = 1.0F - sm((now - s.regenEnd()) / 6.0F);
			v.regen = Math.min(in, out);
			v.regenZone = s.regenZone();
		}

		// ---------------------------------------------------------------- forme hybride
		if (showHybrid) {
			BbModel model = PhoenixModels.hybrid();
			BbModel.Pose p = model.new Pose();
			float locoW = hybridTrans == null ? 1.0F : (hybridTrans.equals("transform_hybrid") ? sm((tHybrid - 1.7F) / 0.3F) : 0.0F);
			if (hybridTrans != null) {
				p.add(hybridTrans, tHybrid, 1.0F - locoW * 0.999F);
			}
			locomotion(p, s, m, age, now, walkPos, walkSpeed, sprinting, modeBlend, locoW);
			if (attack != null) p.add(attack, ult ? ultSec : attackSec(v, 0.24F), locoW);
			if (v.regen > 0.01F) regenAnim(p, s, now, v.regen * (flying ? 0.35F : 1.0F) * locoW);
			secondary(p, m, dt, age, true);
			// chaînes d'anneaux dorés du bas du dos : elles se balancent, filent vers l'arrière quand on court
			float mv = Mth.clamp((float) Math.sqrt(dx * dx + dz * dz) / 0.3F, 0.0F, 1.0F);
			m.chainDrag += (mv - m.chainDrag) * Math.min(1.0F, 0.1F * Math.max(dt, 0.05F));
			for (int k = 0; k < 3; k++) {
				for (int j = 0; j < HYBRID_CHAIN; j++) {
					float a = 2.0F + 0.4F * j;
					float cx = -(1.2F + 5.5F * m.chainDrag) + Mth.sin(age * 0.2F + k * 1.9F - j * 0.8F) * a * (0.6F + 0.4F * m.chainDrag);
					float cz = Mth.sin(age * 0.15F + k * 2.7F - j * 0.7F) * a * 0.8F;
					p.rot("chain_" + k + "_" + j, cx, 0.0F, cz);
				}
			}
			v.hybrid = p;
			float[] lr = p.rotOf("leg_r"), ll = p.rotOf("leg_l"), bd = p.rotOf("body");
			v.legR = lr;
			v.legL = ll;
			v.body = bd;
		}

		// ---------------------------------------------------------------- phénix complet
		if (showFull) {
			BbModel model = PhoenixModels.full();
			BbModel.Pose p = model.new Pose();
			float locoW = fullTrans == null ? 1.0F : (fullTrans.equals("transform_full") ? sm((tFull - 2.7F) / 0.3F) : 0.0F);
			if (fullTrans != null) {
				p.add(fullTrans, tFull, 1.0F);
			}
			locomotion(p, s, m, age, now, walkPos, walkSpeed, sprinting, modeBlend, locoW);
			if (attack != null) p.add(attack, ult ? ultSec : attackSec(v, 0.27F), 1.0F);
			if (v.regen > 0.01F) regenAnim(p, s, now, v.regen * (flying ? 0.35F : 1.0F));
			secondary(p, m, dt, age, false);
			// queue et plumes de traîne : balancement et gouvernail dans les virages
			m.tailSway += (Mth.clamp(-m.turn * 1.5F, -18.0F, 18.0F) - m.tailSway) * Math.min(1.0F, 0.15F * dt);
			// traînées de feu cyan de la queue : chacune ondule de son côté ; avec la vitesse, elles s'étirent vers l'arrière
			// (amplitude réduite, éventail resserré)
			float stretch = Mth.clamp(v.speed / 1.1F, 0.0F, 1.0F);
			m.tailStretch += (stretch - m.tailStretch) * Math.min(1.0F, 0.08F * Math.max(dt, 0.05F));
			float amp = 1.0F - 0.75F * m.tailStretch;
			for (int i = 0; i < 4; i++) {
				float tyaw = Mth.sin(age * 0.13F + i * 1.7F) * 7.0F * amp + m.tailSway * 0.35F - (i - 1.5F) * 7.0F * m.tailStretch;
				float pitch = Mth.sin(age * 0.1F + i * 0.9F) * 5.0F * amp - 3.0F * m.tailStretch;
				p.rot("trail_" + i + "_0", pitch, tyaw, 0.0F);
			}
			// chaînes d'anneaux dorés (longue queue) : posé, elles descendent en arc jusqu'au sol puis traînent à plat ; une
			// onde court de la racine à la pointe ; en vol rapide elles filent droit derrière en ondulant
			float droopK = 1.0F - m.tailStretch;
			for (int k = 0; k < 3; k++) {
				for (int j = 0; j < FULL_CHAIN; j++) {
					float a = 1.4F + 0.2F * j;
					float cp = (flying ? 1.2F : CHAIN_PERCH[j]) * droopK + Mth.sin(age * 0.12F + k * 1.3F - j * 0.6F) * a * (0.55F + 0.45F * amp);
					float cy = Mth.sin(age * 0.15F + k * 2.1F - j * 0.7F) * a * 1.15F * (0.5F + 0.5F * amp) + m.tailSway * 0.05F * j;
					p.rot("chain_" + k + "_" + j, cp, cy, 0.0F);
				}
			}
			// huppe : les flammes ondulent même immobile
			p.rot("crest", Mth.sin(age * 0.2F) * 4.0F, Mth.sin(age * 0.13F + 1.0F) * 5.0F, 0.0F);
			v.full = p;
		}

		// ---------------------------------------------------------------- orientation du corps en vol
		float targetPitch = 0.0F;
		boolean fullForm = showFull && v.hidePlayer;
		boolean meteor = v.anim == PhoenixAnim.ANIM_HOOIN_AIR || ult && PhoenixUlt.meteor(ultFull, v.animTime);     // Hoo-in : chute en météore, même lancé du sol
		if (flying || meteor) {
			if (fullForm) {
				targetPitch = Mth.clamp(velPitch, -70.0F, 50.0F);
				if (s.flight() == PhoenixAnim.FLY_HOVER) targetPitch = 0.0F;
				if (meteor) targetPitch = Mth.clamp(velPitch, -80.0F, 10.0F) + 30.0F;
			} else {
				float base = switch (s.flight()) {
					case PhoenixAnim.FLY_HOVER -> -20.0F;
					case PhoenixAnim.FLY_CLIMB -> -50.0F;
					case PhoenixAnim.FLY_FAST -> -84.0F;
					case PhoenixAnim.FLY_GLIDE -> -78.0F;
					case PhoenixAnim.FLY_BRAKE -> -30.0F;
					default -> -72.0F;
				};
				targetPitch = s.flight() == PhoenixAnim.FLY_HOVER || s.flight() == PhoenixAnim.FLY_BRAKE ? base
						: base + Mth.clamp(velPitch * 0.7F, -40.0F, 30.0F);
				if (s.flight() == PhoenixAnim.FLY_DIVE) targetPitch = Mth.clamp(-90.0F + velPitch * 0.6F, -150.0F, -60.0F);
				if (meteor) targetPitch = 15.0F;
			}
			float takeoff = sm((now - s.flightStart()) / 10.0F);
			targetPitch *= takeoff;
		}
		m.pitch += (targetPitch - m.pitch) * Math.min(1.0F, 0.18F * Math.max(dt, 0.05F));
		float targetRoll = flying ? Mth.clamp(m.turn * 3.2F, -42.0F, 42.0F) : 0.0F;
		m.roll += (targetRoll - m.roll) * Math.min(1.0F, 0.15F * Math.max(dt, 0.05F));
		v.pitch = m.pitch;
		v.roll = m.roll;
		v.pivot = fullForm ? 1.15F * PhoenixModels.FULL_K : 0.95F;     // milieu du corps de l'oiseau
		v.flameBoost = (flying ? Mth.clamp(v.speed / 1.4F, 0.0F, 1.0F) : 0.0F) + (v.anim != 0 ? 0.6F : 0.0F);
		v.flameBoost = Math.max(v.flameBoost, v.wingHeat * 1.3F);
		if (meteor) {
			v.flameBoost = Math.max(v.flameBoost, 0.8F + 0.4F * Mth.clamp(v.speed / 1.6F, 0.0F, 1.0F));   // le corps flambe
		}
		return v;
	}

	/**
	 * Temps d'échantillonnage (s) de l'animation de la technique. Blue Bird : l'aile se tend vers la cible (jusqu'à la pose
	 * peak de blue_bird_cast), reste pointée pendant toute la charge, puis se relâche quand la boule de feu part.
	 */
	private static float attackSec(PhoenixView v, float peak) {
		float t = v.animTime;
		if (v.anim != PhoenixAnim.ANIM_BLUE_BIRD) return t / 20.0F;
		if (t < 5.0F) return peak * t / 5.0F;
		if (t < PhoenixAnim.BLUE_BIRD_RELEASE) return peak;
		return peak + (t - PhoenixAnim.BLUE_BIRD_RELEASE) / 20.0F;
	}

	/** Bosse 0 -> 1 -> 0 entre a et b. */
	private static float bump(float t, float a, float b) {
		if (t <= a || t >= b) return 0.0F;
		return Mth.sin((t - a) / (b - a) * Mth.PI);
	}

	/** Locomotion : au sol (repos / marche / course / atterrissage) ou en vol (mode, décollage, virages). */
	private static void locomotion(BbModel.Pose p, PhoenixState s, Memory m, float age, float now, float walkPos, float walkSpeed, boolean sprinting,
			float modeBlend, float w) {
		if (w <= 0.001F) return;
		float sec = age / 20.0F;
		if (s.flying()) {
			float since = (now - s.flightStart()) / 20.0F;
			float to = since < PhoenixAnim.TAKEOFF_TICKS / 20.0F ? 1.0F - sm((since - 0.75F) / 0.45F) : 0.0F;
			String cur = flightAnim(s.flight());
			String prev = flightAnim((int) m.prevMode);
			float fw = w * (1.0F - to);
			if (modeBlend < 1.0F && m.prevMode != 0 && !prev.equals(cur)) {
				p.add(prev, sec, fw * (1.0F - modeBlend));
				p.add(cur, sec, fw * modeBlend);
			} else {
				p.add(cur, sec, fw);
			}
			if (to > 0.0F) p.add("takeoff", since, w * to);
			float turn = Mth.clamp(m.turn / 9.0F, -1.0F, 1.0F);
			if (turn > 0.02F) p.add("flight_turn_right", sec, w * turn);
			if (turn < -0.02F) p.add("flight_turn_left", sec, w * -turn);
			return;
		}
		float since = (now - s.landStart()) / 20.0F;
		float land = since >= 0 && since < PhoenixAnim.LANDING_TICKS / 20.0F ? 1.0F - sm((since - 0.4F) / 0.3F) : 0.0F;
		float ws = Mth.clamp(walkSpeed, 0.0F, 1.0F);
		float k = Math.min(1.0F, 0.12F * Math.max(0.05F, age - m.lastLoco));
		m.lastLoco = age;
		m.runW += ((sprinting ? ws : 0.0F) - m.runW) * k;
		m.walkW += ((sprinting ? 0.0F : ws) - m.walkW) * k;
		float run = Mth.clamp(m.runW, 0.0F, 1.0F);
		float walk = Mth.clamp(m.walkW, 0.0F, 1.0F - run);
		float idle = Math.max(0.0F, 1.0F - run - walk);
		float rest = w * (1.0F - land);
		p.add("idle", sec, rest * idle);
		// marche et course calées sur les pas : un cycle d animation = deux pas (période des jambes du jeu : 2 pi / 0,6662)
		float cycle = walkPos / 9.4315F;
		p.add("walk", cycle * 1.0F, rest * walk);
		p.add("run", cycle * 0.6F, rest * run);
		if (land > 0.0F) p.add("landing", since, w * land);
	}

	private static void regenAnim(BbModel.Pose p, PhoenixState s, float now, float w) {
		float tr = (now - s.regenStart()) / 20.0F;
		float left = (s.regenEnd() - now) / 20.0F;
		if (tr < 0.5F) {
			p.add("regeneration_start", tr, w);
		} else if (left < 0.5F) {
			p.add("regeneration_end", 0.5F - Math.max(0.0F, left), w);
		} else {
			p.add("regeneration_loop", tr - 0.5F, w);
		}
	}

	/**
	 * Mouvement secondaire : les rangées de plumes et les primaires suivent le mouvement du bras de l'aile avec retard
	 * (inertie), et frémissent légèrement.
	 */
	private static void secondary(BbModel.Pose p, Memory m, float dt, float age, boolean hybrid) {
		String arm = hybrid ? "wing_r" : "wing_r_arm", armL = hybrid ? "wing_l" : "wing_l_arm";
		float[] r = p.rotOf(arm), l = p.rotOf(armL);
		int flapAxis = hybrid ? 1 : 2;     // hybride : battement autour de Y ; phénix : autour de Z
		if (dt > 0.0F) {
			float vr = (r[flapAxis] - m.armRz) / dt, vl = (l[flapAxis] - m.armLz) / dt;
			m.lagRz += (Mth.clamp(-vr * 1.3F, -14.0F, 14.0F) - m.lagRz) * Math.min(1.0F, 0.2F * dt);
			m.lagLz += (Mth.clamp(-vl * 1.3F, -14.0F, 14.0F) - m.lagLz) * Math.min(1.0F, 0.2F * dt);
		}
		m.armRz = r[flapAxis];
		m.armLz = l[flapAxis];
		String[] rowsR = hybrid ? new String[] {"sec_r_arm", "sec_r_fore", "cov_r_arm", "cov_r_fore"} : new String[] {"sec_r_arm", "sec_r_fore"};
		String[] rowsL = hybrid ? new String[] {"sec_l_arm", "sec_l_fore", "cov_l_arm", "cov_l_fore"} : new String[] {"sec_l_arm", "sec_l_fore"};
		for (int i = 0; i < rowsR.length; i++) {
			float k = i < 2 ? 0.45F : 0.25F;
			float flutterR = (float) Math.sin(age * 0.9F + i) * 0.8F, flutterL = (float) Math.sin(age * 0.9F + i + 1.7F) * 0.8F;
			if (hybrid) {
				p.rot(rowsR[i], -m.lagRz * k * 0.5F + flutterR, 0.0F, 0.0F);
				p.rot(rowsL[i], m.lagLz * k * 0.5F + flutterL, 0.0F, 0.0F);
			} else {
				p.rot(rowsR[i], -m.lagRz * k + flutterR, 0.0F, 0.0F);
				p.rot(rowsL[i], m.lagLz * k + flutterL, 0.0F, 0.0F);
			}
		}
		int prims = hybrid ? 6 : 7;
		for (int i = 0; i < prims; i++) {
			float k = 0.35F + 0.1F * i;
			float fr = (float) Math.sin(age * 0.7F + i * 0.6F) * 1.2F;
			if (hybrid) {
				p.rot("prim_r_" + i, -m.lagRz * k * 0.6F + fr, 0.0F, 0.0F);
				p.rot("prim_l_" + i, m.lagLz * k * 0.6F + fr, 0.0F, 0.0F);
			} else {
				p.rot("prim_r_" + i, -m.lagRz * k + fr, 0.0F, 0.0F);
				p.rot("prim_l_" + i, m.lagLz * k + fr, 0.0F, 0.0F);
			}
		}
	}

	/** Mouvement d'une entité pour les effets (traînées). */
	public static boolean flying(Entity e) {
		PhoenixState s = e.getAttached(ModAttachments.PHOENIX);
		return s != null && s.flying();
	}
}
