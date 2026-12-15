package minepiece.noah.client.gomu.gear5;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import minepiece.noah.ability.gomu.gear5.Gear5;
import minepiece.noah.ability.gomu.gear5.Gear5Config;
import minepiece.noah.ability.gomu.gear5.Gear5Sounds;
import minepiece.noah.ability.gomu.gear5.Gear5State;
import minepiece.noah.ability.gomu.gear5.Gear5Timeline;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Corps du Gear 5 : chaque joueur transformé a un petit système de ressorts (écrasement / étirement, inclinaisons,
 * enfoncement dans le sol déformé, réactions aux coups) mis à jour à chaque tick par chaque client, pour tous les joueurs
 * visibles : rien de cela ne passe par le réseau, seuls les états et les événements du serveur sont partagés.
 *
 * Le rendu lit une vue (View) calculée à l'image : PlayerModelMixin pose les membres (Gear5Body.pose, après GomuPose),
 * AvatarRendererMixin déplace et déforme tout le corps (Gear5Body.body, à la fin de setupRotations). Les pieds suivent
 * la surface élastique : le corps descend avec le creux sous le pied d'appui et la jambe se replie ou s'allonge.
 */
public final class Gear5Body {
	private Gear5Body() {}

	public static final RenderStateDataKey<View> KEY = RenderStateDataKey.create(() -> "minepiece gear5");

	/** Émotes au repos. */
	public static final int EMOTE_NONE = 0, EMOTE_LAUGH = 1, EMOTE_STRETCH = 2, EMOTE_LAND = 3, EMOTE_BRAKE = 4;

	/**
	 * Tout ce que le rendu doit savoir à cette image. Angles en degrés, distances en blocs.
	 * squash : + étiré, - écrasé ; sink : enfoncement du corps (négatif = vers le bas) ; footL / footR : hauteur du sol sous
	 * chaque pied par rapport au corps ; lift : élévation visuelle (lévitation de l'éveil) ; energy : couche d'énergie (0..1).
	 */
	public record View(int phase, float phaseT, float phaseLen, int ability, float abilityT, int abilityData, float energy,
			float squash, float sink, float footL, float footR, float leanF, float leanS, float lift, float air, float rise,
			float walkPos, float walkAmt, int emote, float emoteT, float hit, float hitF, float hitR, int hitKind, float charge,
			float wall, int combo, float comboT, float time, boolean sprint) {}

	static final class Body {
		final int id;
		long seen;
		float sq, sqV, sqO;
		float sink, sinkO, footL, footLO, footR, footRO;
		float leanF, leanFO, leanS, leanSO;
		float air, airO, rise, riseO;
		float hit, hitV, hitO, hitF, hitR;
		int hitKind;
		float lastYaw, lastFwd, speed;
		boolean ground = true, sprint;
		double peakY;
		int airTicks;
		int stepIndex = Integer.MIN_VALUE;
		int emote;
		long emoteStart, nextEmote, idleSince = -1, lastLanding = -100;
		int combo = -1;
		long comboStart;
		float wall, wallO;
		long wallUntil;
		float charge, chargeO;

		Body(int id) {
			this.id = id;
		}
	}

	private static final Int2ObjectOpenHashMap<Body> BODIES = new Int2ObjectOpenHashMap<>();

	static Body body(int id) {
		return BODIES.computeIfAbsent(id, Body::new);
	}

	static Body peek(int id) {
		return BODIES.get(id);
	}

	static void clear() {
		BODIES.clear();
	}

	// ================================================================== tick

	/** Mise à jour d'un joueur transformé (ou en cours d'éveil) visible. */
	static void tick(Player p, Gear5State s, long now) {
		Body b = body(p.getId());
		b.seen = now;
		double vx = p.getX() - p.xo, vy = p.getY() - p.yo, vz = p.getZ() - p.zo;
		float speed = (float) Math.sqrt(vx * vx + vz * vz);
		b.speed = speed;
		b.sprint = p.isSprinting();
		float yaw = p.yBodyRot;
		float dyaw = Mth.wrapDegrees(yaw - b.lastYaw);
		b.lastYaw = yaw;
		float r = yaw * Mth.DEG_TO_RAD;
		double fx = -Mth.sin(r), fz = Mth.cos(r);
		float fwd = (float) (vx * fx + vz * fz);
		float accel = fwd - b.lastFwd;
		b.lastFwd = fwd;

		// inclinaisons : en avant avec la vitesse, en arrière au freinage, dans le virage
		float leanT = Mth.clamp(fwd * 58.0F, -10.0F, 24.0F);
		if (accel < -0.05F && b.ground) {
			leanT = -14.0F;
			if (b.emote == EMOTE_NONE && speed > 0.08F) {
				b.emote = EMOTE_BRAKE;
				b.emoteStart = now;
			}
		}
		float sideT = Mth.clamp(-dyaw * 0.9F * Math.min(1.0F, speed * 4.0F), -22.0F, 22.0F);
		b.leanFO = b.leanF;
		b.leanSO = b.leanS;
		b.leanF = Mth.lerp(0.28F, b.leanF, leanT);
		b.leanS = Mth.lerp(0.22F, b.leanS, sideT);

		// en l'air : étiré en montant, membres écartés
		boolean ground = p.onGround();
		b.airO = b.air;
		b.air = Mth.lerp(ground ? 0.5F : 0.2F, b.air, ground ? 0.0F : 1.0F);
		b.riseO = b.rise;
		b.rise = Mth.lerp(0.35F, b.rise, Mth.clamp((float) vy * 2.2F, -1.0F, 1.0F));
		float sqTarget = ground ? 0.0F : Mth.clamp((float) vy * 0.45F, -0.12F, 0.28F);

		boolean animated = Gear5Timeline.transformed(s.phase()) || s.phase() == Gear5Timeline.AWAKENING;
		if (ground && !b.ground) {
			double fall = b.peakY - p.getY();
			b.sqV -= (float) Math.min(0.55, 0.1 + Math.max(0.0, fall) * 0.035);
			if (fall >= 1.5) {
				b.lastLanding = now;
				b.emote = EMOTE_LAND;
				b.emoteStart = now;
			}
			if (animated) {
				Gear5Steps.landed(p, fall);
			}
		}
		if (!ground && b.ground && vy > 0.05 && animated) {
			b.sqV -= 0.12F;   // l'impulsion du saut : le corps s'écrase d'abord
			Gear5Steps.jumped(p);
		}
		if (ground) {
			b.peakY = p.getY();
			b.airTicks = 0;
		} else {
			b.peakY = Math.max(b.peakY, p.getY());
			b.airTicks++;
		}
		b.ground = ground;

		// pas : chaque passage du pied au sol (demi-période de la marche)
		float wp = p.walkAnimation.position();
		int idx = Mth.floor(wp * 0.6662F / Mth.PI);
		if (b.stepIndex == Integer.MIN_VALUE) {
			b.stepIndex = idx;
		}
		if (idx != b.stepIndex) {
			b.stepIndex = idx;
			if (ground && speed > 0.03F && animated) {
				Gear5Steps.step(p, (idx & 1) == 0, b.sprint, speed);
				b.sqV -= b.sprint ? 0.07F : 0.04F;
			}
		}

		// repos : pouls du sol toutes les 2 s, rire ou étirement de temps en temps
		boolean idle = ground && speed < 0.01F && s.ability() == Gear5Timeline.AB_NONE && s.phase() == Gear5Timeline.ACTIVE;
		if (idle) {
			if (b.idleSince < 0) {
				b.idleSince = now;
				b.nextEmote = now + 300 + Math.floorMod(p.getId() * 7919L + now, 300L);
			}
			if ((now + p.getId()) % 40 == 0) {
				Gear5Steps.idlePulse(p);
				b.sqV -= 0.05F;
			}
			if (b.emote == EMOTE_NONE && now >= b.nextEmote) {
				b.emote = Math.floorMod(p.getId() + now / 7, 3) == 0 ? EMOTE_STRETCH : EMOTE_LAUGH;
				b.emoteStart = now;
				b.nextEmote = now + 300 + Math.floorMod(p.getId() * 31L + now * 17L, 300L);
				if (b.emote == EMOTE_LAUGH) {
					sound(p, Gear5Sounds.LAUGH, 0.9F, 0.95F + (p.getId() % 7) * 0.02F);
				} else {
					sound(p, Gear5Sounds.STRETCH, 0.6F, 1.1F);
				}
			}
		} else {
			b.idleSince = -1;
			if (b.emote == EMOTE_LAUGH || b.emote == EMOTE_STRETCH) {
				if (speed > 0.05F || !ground) {
					b.emote = EMOTE_NONE;
				}
			}
		}
		if (b.emote != EMOTE_NONE && now - b.emoteStart > emoteLength(b.emote)) {
			b.emote = EMOTE_NONE;
		}

		// ressort d'écrasement (dépassement visible : caoutchouc)
		b.sqO = b.sq;
		b.sqV += (sqTarget - b.sq) * 0.32F;
		b.sqV *= 0.72F;
		b.sq = Mth.clamp(b.sq + b.sqV, -0.45F, 0.6F);

		// réaction aux coups
		b.hitO = b.hit;
		b.hitV += -b.hit * 0.3F;
		b.hitV *= 0.74F;
		b.hit += b.hitV;
		if (Math.abs(b.hit) < 0.002F && Math.abs(b.hitV) < 0.002F) {
			b.hit = b.hitV = 0.0F;
		}

		// enfoncement dans le sol élastique : le corps suit le creux sous ses pieds
		b.sinkO = b.sink;
		b.footLO = b.footL;
		b.footRO = b.footR;
		if (ground && ElasticTerrain.hasWaves()) {
			double sx = Mth.cos(r) * 0.14, sz = Mth.sin(r) * 0.14;   // vers la droite du corps
			float gl = ElasticTerrain.groundOffset(p.getX() - sx, p.getY(), p.getZ() - sz, 0.0F);
			float gr = ElasticTerrain.groundOffset(p.getX() + sx, p.getY(), p.getZ() + sz, 0.0F);
			float mid = (gl + gr) * 0.5F;
			b.sink = Mth.lerp(0.6F, b.sink, mid);
			b.footL = Mth.lerp(0.6F, b.footL, gl - mid);
			b.footR = Mth.lerp(0.6F, b.footR, gr - mid);
		} else {
			b.sink = Mth.lerp(0.4F, b.sink, 0.0F);
			b.footL = Mth.lerp(0.4F, b.footL, 0.0F);
			b.footR = Mth.lerp(0.4F, b.footR, 0.0F);
		}

		// course murale (signalée par Gear5Steps pour le joueur local, ou par le serveur pour les autres)
		b.wallO = b.wall;
		b.wall = Mth.lerp(0.3F, b.wall, now < b.wallUntil ? 1.0F : 0.0F);
		b.chargeO = b.charge;
		float chargeT = 0.0F;
		if (s.ability() == Gear5Timeline.AB_SUPERJUMP) {
			chargeT = Math.min(1.0F, (now - s.abilityStart()) / 60.0F);
		}
		if (p == Minecraft.getInstance().player) {
			chargeT = Math.max(chargeT, Gear5Steps.localCharge());
		}
		b.charge = Mth.lerp(0.35F, b.charge, chargeT);
	}

	private static int emoteLength(int emote) {
		return switch (emote) {
			case EMOTE_LAUGH -> 64;
			case EMOTE_STRETCH -> 50;
			case EMOTE_LAND -> 16;
			case EMOTE_BRAKE -> 10;
			default -> 0;
		};
	}

	static void sound(Player p, net.minecraft.sounds.SoundEvent s, float volume, float pitch) {
		if (p.level() != null) {
			p.level().playLocalSound(p.getX(), p.getY(), p.getZ(), s, SoundSource.PLAYERS, volume, pitch, false);
		}
	}

	/** Coup reçu (événement du serveur) : direction (monde) d'où vient la poussée, force, type. */
	static void hit(Player p, Vec3 dir, float strength, int kind) {
		Body b = body(p.getId());
		float r = p.yBodyRot * Mth.DEG_TO_RAD;
		double fx = -Mth.sin(r), fz = Mth.cos(r);
		b.hitF = (float) (dir.x * fx + dir.z * fz);
		b.hitR = (float) (dir.x * -fz + dir.z * fx);
		b.hitKind = kind;
		b.hitV += Math.min(1.2F, 0.25F + strength * 0.3F);
		b.sqV -= 0.1F * strength;
	}

	static void combo(Player p, int index, long now) {
		Body b = body(p.getId());
		b.combo = index;
		b.comboStart = now;
		b.emote = EMOTE_NONE;
	}

	static void wallRun(Player p, long until) {
		body(p.getId()).wallUntil = until;
	}

	static void prune(long now) {
		BODIES.int2ObjectEntrySet().removeIf(e -> now - e.getValue().seen > 60);
	}

	// ================================================================== vue (à l'image)

	/** Énergie de la couche blanche (0..1) selon la phase. */
	public static float energy(Gear5State s, double now) {
		float t = (float) (now - s.phaseStart());
		float len = Math.max(1.0F, s.phaseEnd() - s.phaseStart());
		return switch (s.phase()) {
			case Gear5Timeline.AWAKENING -> t < Gear5Timeline.DRUMS_END ? 0.0F
					: t < Gear5Timeline.TRANSFORM_END ? 0.85F * smooth((t - Gear5Timeline.DRUMS_END) / (Gear5Timeline.TRANSFORM_END - Gear5Timeline.DRUMS_END))
					: t < Gear5Timeline.LIBERATION_END ? 0.85F + 0.15F * (float) Math.exp(-(t - Gear5Timeline.SUCK_END) / 10.0F)
					: 0.9F;
			case Gear5Timeline.TRANSITION -> 0.9F * smooth(t / len);
			case Gear5Timeline.ACTIVE -> {
				float left = (float) (s.phaseEnd() - now);
				yield left < 200.0F ? 0.45F + 0.45F * Math.max(0.0F, left) / 200.0F : 0.9F;
			}
			case Gear5Timeline.EXITING -> 0.9F * (1.0F - smooth(t / len));
			default -> 0.0F;
		};
	}

	static float smooth(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}

	/** Vue du joueur (null : pas de Gear 5 visible). */
	public static View view(Avatar entity, AvatarRenderState state, float partial) {
		if (!(entity instanceof Player p) || p.level() == null) {
			return null;
		}
		Gear5State s = Gear5Stage.stateOf(p);
		if (s.phase() == Gear5Timeline.NONE) {
			return null;
		}
		if (s.phase() == Gear5Timeline.EXHAUSTED) {
			double now = p.level().getGameTime() + partial;
			return new View(s.phase(), (float) (now - s.phaseStart()), Math.max(1, s.phaseEnd() - s.phaseStart()), 0, 0, 0, 0,
					0, 0, 0, 0, 6.0F, 0, 0, 0, 0, state.walkAnimationPos, state.walkAnimationSpeed, EMOTE_NONE, 0, 0, 0, 0, 0, 0, 0, -1, 0,
					(float) now, false);
		}
		Body b = peek(p.getId());
		double now = p.level().getGameTime() + partial;
		float phaseT = (float) (now - s.phaseStart());
		float abilityT = s.ability() == Gear5Timeline.AB_NONE ? 0.0F : (float) (now - s.abilityStart());
		if (b == null) {
			return new View(s.phase(), phaseT, Math.max(1, s.phaseEnd() - s.phaseStart()), s.ability(), abilityT, s.abilityData(),
					energy(s, now), 0, 0, 0, 0, 0, 0, lift(s, phaseT), 0, 0, state.walkAnimationPos, state.walkAnimationSpeed, EMOTE_NONE,
					0, 0, 0, 0, 0, 0, 0, -1, 0, (float) now, false);
		}
		float emoteT = b.emote == EMOTE_NONE ? 0.0F : (float) (now - b.emoteStart);
		int emote = b.emote;
		float comboT = b.combo < 0 ? 0.0F : (float) (now - b.comboStart);
		int combo = comboT > 12.0F ? -1 : b.combo;
		return new View(s.phase(), phaseT, Math.max(1, s.phaseEnd() - s.phaseStart()), s.ability(), abilityT, s.abilityData(),
				energy(s, now), Mth.lerp(partial, b.sqO, b.sq), Mth.lerp(partial, b.sinkO, b.sink), Mth.lerp(partial, b.footLO, b.footL),
				Mth.lerp(partial, b.footRO, b.footR), Mth.lerp(partial, b.leanFO, b.leanF), Mth.lerp(partial, b.leanSO, b.leanS),
				lift(s, phaseT), Mth.lerp(partial, b.airO, b.air), Mth.lerp(partial, b.riseO, b.rise), state.walkAnimationPos,
				state.walkAnimationSpeed, emote, emoteT, Mth.lerp(partial, b.hitO, b.hit), b.hitF, b.hitR, b.hitKind,
				Mth.lerp(partial, b.chargeO, b.charge), Mth.lerp(partial, b.wallO, b.wall), combo, comboT, (float) now, b.sprint);
	}

	/** Élévation visuelle pendant l'éveil (jusqu'à 1,5 bloc), redescente et rebond à l'atterrissage. */
	static float lift(Gear5State s, float t) {
		if (s.phase() != Gear5Timeline.AWAKENING) {
			return 0.0F;
		}
		if (t < Gear5Timeline.DRUMS_END) {
			return 0.0F;
		}
		if (t < Gear5Timeline.TRANSFORM_END) {
			return 1.5F * smooth((t - Gear5Timeline.DRUMS_END) / 70.0F) + 0.08F * Mth.sin(t * 0.25F);
		}
		if (t < Gear5Timeline.SUCK_END) {
			return 1.5F - 0.35F * smooth((t - Gear5Timeline.TRANSFORM_END) / 6.0F);
		}
		if (t < Gear5Timeline.LANDING_TICK) {
			return 1.15F + 0.5F * smooth((t - Gear5Timeline.SUCK_END) / 8.0F) - 1.65F * smooth((t - Gear5Timeline.SUCK_END - 30) / 30.0F);
		}
		float k = t - Gear5Timeline.LANDING_TICK;
		return Math.max(0.0F, 0.6F * Mth.sin(k * 0.3F) * (float) Math.exp(-k / 8.0F));
	}

	// ================================================================== pose des membres

	/** Membres (après la pose vanilla et celle du Gomu) : appelée par PlayerModelMixin. */
	public static void pose(HumanoidModel<?> m, View v) {
		if (v == null) {
			return;
		}
		float t = v.time();
		if (v.phase() == Gear5Timeline.EXHAUSTED) {
			// épuisé : dos voûté, bras ballants, tête basse, souffle
			float breath = Mth.sin(t * 0.18F);
			m.head.xRot += 0.45F + 0.05F * breath;
			m.body.xRot += 0.18F;
			m.rightArm.xRot = m.rightArm.xRot * 0.4F + 0.25F;
			m.leftArm.xRot = m.leftArm.xRot * 0.4F + 0.25F;
			m.rightArm.zRot = 0.08F;
			m.leftArm.zRot = -0.08F;
			m.body.yScale = 1.0F + 0.03F * breath;
			return;
		}
		if (v.phase() == Gear5Timeline.AWAKENING) {
			awakeningPose(m, v);
			return;
		}
		float transitionK = v.phase() == Gear5Timeline.TRANSITION ? transitionPose(m, v) : 0.0F;
		if (transitionK >= 1.0F) {
			return;
		}
		// marche caoutchouc : grandes enjambées, bras relâchés qui suivent avec retard, tête qui rebondit
		float wp = v.walkPos(), ws = Math.min(1.0F, v.walkAmt());
		// enjambées plus amples mais bornées (au-delà de ~60°, la jambe se lit comme un corps couché) ; le caoutchouc se voit
		// surtout à l'étirement de la jambe tendue
		float amp = v.sprint() ? 1.2F : 1.1F, legMax = v.sprint() ? 1.05F : 0.85F;
		m.rightLeg.xRot = Mth.clamp(m.rightLeg.xRot * amp, -legMax, legMax);
		m.leftLeg.xRot = Mth.clamp(m.leftLeg.xRot * amp, -legMax, legMax);
		float stride = Math.abs(Mth.sin(wp * 0.6662F)) * ws;
		m.rightLeg.yScale *= 1.0F + (v.sprint() ? 0.16F : 0.10F) * stride;
		m.leftLeg.yScale *= 1.0F + (v.sprint() ? 0.16F : 0.10F) * stride;
		float lag = Mth.cos(wp * 0.6662F - 0.9F) * 0.95F * ws * (v.sprint() ? 1.2F : 1.0F);
		m.rightArm.xRot = m.rightArm.xRot * 0.3F + lag;
		m.leftArm.xRot = m.leftArm.xRot * 0.3F - lag;
		float flop = Math.abs(Mth.sin(wp * 0.6662F)) * ws;
		m.rightArm.zRot += 0.10F + 0.18F * flop;
		m.leftArm.zRot -= 0.10F + 0.18F * flop;
		// bras qui s'allongent un peu à chaque balancier (caoutchouc), jambes qui s'étirent à la foulée
		m.rightArm.yScale = 1.0F + 0.22F * Math.abs(lag) * (v.sprint() ? 1.0F : 0.6F);
		m.leftArm.yScale = m.rightArm.yScale;
		m.head.y += Math.abs(Mth.cos(wp * 0.6662F)) * 0.8F * ws;
		m.head.xRot += v.leanF() * -0.012F;
		// pieds sur la surface déformée : la jambe se replie (sol plus haut) ou s'allonge (creux)
		m.leftLeg.yScale *= Mth.clamp(1.0F - v.footL() / 0.75F, 0.55F, 1.6F);
		m.rightLeg.yScale *= Mth.clamp(1.0F - v.footR() / 0.75F, 0.55F, 1.6F);
		// en l'air : bras écartés qui moulinent, jambes repliées
		float air = v.air();
		if (air > 0.01F) {
			float spin = t * 0.7F;
			m.rightArm.zRot = Mth.lerp(air, m.rightArm.zRot, 1.25F + 0.35F * Mth.sin(spin));
			m.leftArm.zRot = Mth.lerp(air, m.leftArm.zRot, -1.25F - 0.35F * Mth.sin(spin + 1.3F));
			m.rightArm.xRot = Mth.lerp(air, m.rightArm.xRot, -0.6F + 0.5F * Mth.cos(spin));
			m.leftArm.xRot = Mth.lerp(air, m.leftArm.xRot, -0.6F + 0.5F * Mth.cos(spin + 1.9F));
			float tuck = v.rise() < 0 ? 0.9F : 0.4F;
			m.rightLeg.xRot = Mth.lerp(air, m.rightLeg.xRot, -tuck);
			m.leftLeg.xRot = Mth.lerp(air, m.leftLeg.xRot, -tuck * 0.4F);
			m.rightArm.yScale = m.leftArm.yScale = 1.0F + 0.25F * air * Math.max(0.0F, v.rise());
		}
		// charge du super saut : accroupi profond, bras en arrière
		if (v.charge() > 0.01F) {
			float c = v.charge();
			m.rightArm.xRot = Mth.lerp(c, m.rightArm.xRot, 0.9F);
			m.leftArm.xRot = Mth.lerp(c, m.leftArm.xRot, 0.9F);
			m.rightLeg.yScale *= 1.0F - 0.35F * c;
			m.leftLeg.yScale *= 1.0F - 0.35F * c;
			m.body.xRot += 0.35F * c;
			m.head.xRot -= 0.3F * c;
		}
		// course murale : bras tendus vers l'arrière, corps couché le long du mur
		if (v.wall() > 0.01F) {
			float w = v.wall();
			m.rightArm.xRot = Mth.lerp(w, m.rightArm.xRot, 1.1F);
			m.leftArm.xRot = Mth.lerp(w, m.leftArm.xRot, 1.1F);
			m.rightArm.yScale = Mth.lerp(w, m.rightArm.yScale, 1.4F);
			m.leftArm.yScale = Mth.lerp(w, m.leftArm.yScale, 1.4F);
		}
		emotePose(m, v);
		comboPose(m, v);
		abilityPose(m, v);
		hitPose(m, v);
		if (v.phase() == Gear5Timeline.EXITING) {
			// sortie : la vapeur retombe, le corps se tasse
			float k = smooth(v.phaseT() / v.phaseLen());
			m.head.xRot += 0.35F * k;
			m.rightArm.zRot *= 1.0F - 0.6F * k;
			m.leftArm.zRot *= 1.0F - 0.6F * k;
		}
	}

	/** Passage (2,5 s) : poing sur le cœur, tambour, bras ouverts, éclat. Renvoie 1 si la pose remplace tout. */
	private static float transitionPose(HumanoidModel<?> m, View v) {
		float t = v.phaseT();
		if (t < 10.0F) {
			float k = smooth(t / 6.0F);
			m.rightArm.xRot = Mth.lerp(k, m.rightArm.xRot, -1.1F);
			m.rightArm.yRot = Mth.lerp(k, m.rightArm.yRot, -0.6F);
			m.head.xRot += 0.25F * k;
			return 0.5F;
		}
		if (t < 30.0F) {
			float beat = Mth.sin((t - 10.0F) * 0.63F);
			m.rightArm.xRot = -1.1F + 0.15F * beat;
			m.rightArm.yRot = -0.6F;
			m.body.yScale = 1.0F + 0.05F * Math.max(0.0F, beat);
			m.head.xRot += 0.25F;
			return 0.5F;
		}
		float k = smooth((t - 30.0F) / 8.0F);
		m.rightArm.zRot = Mth.lerp(k, m.rightArm.zRot, 1.6F);
		m.leftArm.zRot = Mth.lerp(k, m.leftArm.zRot, -1.6F);
		m.rightArm.xRot = Mth.lerp(k, m.rightArm.xRot, 0.0F);
		m.leftArm.xRot = Mth.lerp(k, m.leftArm.xRot, 0.0F);
		m.head.xRot -= 0.4F * k * (1.0F - smooth((t - 42.0F) / 8.0F));
		m.rightArm.yScale = m.leftArm.yScale = 1.0F + 0.3F * k * (1.0F - smooth((t - 42.0F) / 8.0F));
		return 0.5F;
	}

	/** Éveil : chute, corps inerte, battements, lévitation bras ouverts, aspiration, libération, rire. */
	private static void awakeningPose(HumanoidModel<?> m, View v) {
		float t = v.phaseT();
		if (t < Gear5Timeline.DRUMS_END) {
			// inerte : membres relâchés (le corps est couché par body())
			m.rightArm.xRot = -0.1F;
			m.leftArm.xRot = -0.1F;
			m.rightArm.zRot = 0.35F;
			m.leftArm.zRot = -0.35F;
			m.rightLeg.xRot = 0.05F;
			m.leftLeg.xRot = -0.05F;
			m.rightLeg.zRot = 0.08F;
			m.leftLeg.zRot = -0.08F;
			m.head.xRot = 0.0F;
			m.head.yRot = 0.25F;
			for (int pulse : Gear5Timeline.PULSE_TICKS) {
				float d = t - pulse;
				if (d >= 0.0F && d < 8.0F) {
					float twitch = (float) Math.exp(-d / 2.0F) * Mth.sin(d * 2.4F);
					m.rightArm.zRot += 0.3F * twitch;
					m.leftArm.zRot -= 0.3F * twitch;
					m.body.yScale = 1.0F + 0.08F * twitch;
				}
			}
			for (int beat : Gear5Timeline.HEART_TICKS) {
				float d = t - beat;
				if (d >= 0.0F && d < 6.0F) {
					m.body.zScale = 1.0F + 0.06F * (float) Math.exp(-d / 1.5F);
				}
			}
			return;
		}
		if (t < Gear5Timeline.TRANSFORM_END) {
			float k = smooth((t - Gear5Timeline.DRUMS_END) / 40.0F);
			float sway = Mth.sin(t * 0.12F);
			m.rightArm.zRot = Mth.lerp(k, 0.35F, 1.35F + 0.1F * sway);
			m.leftArm.zRot = Mth.lerp(k, -0.35F, -1.35F - 0.1F * sway);
			m.rightArm.xRot = 0.0F;
			m.leftArm.xRot = 0.0F;
			m.rightLeg.xRot = 0.15F * k;
			m.leftLeg.xRot = -0.25F * k;
			m.head.xRot = -0.5F * k;
			m.rightArm.yScale = m.leftArm.yScale = 1.0F + 0.15F * k;
			return;
		}
		if (t < Gear5Timeline.SUCK_END) {
			// aspiration : tout se replie vers le centre
			float k = smooth((t - Gear5Timeline.TRANSFORM_END) / 6.0F);
			m.rightArm.xRot = -0.8F * k;
			m.leftArm.xRot = -0.8F * k;
			m.rightArm.yRot = -0.9F * k;
			m.leftArm.yRot = 0.9F * k;
			m.rightLeg.xRot = -0.7F * k;
			m.leftLeg.xRot = -0.7F * k;
			m.head.xRot = 0.5F * k;
			m.body.yScale = 1.0F - 0.25F * k;
			m.body.xScale = 1.0F - 0.12F * k;
			return;
		}
		if (t < Gear5Timeline.LANDING_TICK + 10) {
			// libération : bras et jambes écartés d'un coup, étirés
			float d = t - Gear5Timeline.SUCK_END;
			float burst = 1.0F + 0.45F * (float) Math.exp(-d / 6.0F) * Mth.cos(d * 0.9F);
			m.rightArm.zRot = 1.9F;
			m.leftArm.zRot = -1.9F;
			m.rightArm.yScale = m.leftArm.yScale = burst;
			m.rightLeg.zRot = 0.45F;
			m.leftLeg.zRot = -0.45F;
			m.rightLeg.yScale = m.leftLeg.yScale = 0.5F + 0.5F * burst;
			m.head.xRot = -0.6F;
			return;
		}
		// rire : tête en arrière, mains sur le ventre, secousses
		float d = t - Gear5Timeline.LANDING_TICK - 10;
		laughPose(m, d);
	}

	private static void laughPose(HumanoidModel<?> m, float d) {
		float shake = Mth.sin(d * 2.1F);
		m.head.xRot = -0.75F + 0.12F * shake;
		m.body.xRot = -0.12F + 0.03F * shake;
		m.rightArm.xRot = -0.55F;
		m.leftArm.xRot = -0.55F;
		m.rightArm.yRot = -0.55F;
		m.leftArm.yRot = 0.55F;
		m.rightArm.zRot = 0.2F;
		m.leftArm.zRot = -0.2F;
		m.body.yScale = 1.0F + 0.04F * shake;
	}

	private static void emotePose(HumanoidModel<?> m, View v) {
		float e = v.emoteT();
		switch (v.emote()) {
			case EMOTE_LAUGH -> {
				float k = smooth(e / 5.0F) * (1.0F - smooth((e - 56.0F) / 8.0F));
				if (k > 0.0F) {
					float sh = Mth.sin(e * 2.1F);
					m.head.xRot = Mth.lerp(k, m.head.xRot, -0.75F + 0.12F * sh);
					m.rightArm.xRot = Mth.lerp(k, m.rightArm.xRot, -0.55F);
					m.leftArm.xRot = Mth.lerp(k, m.leftArm.xRot, -0.55F);
					m.rightArm.yRot = Mth.lerp(k, m.rightArm.yRot, -0.55F);
					m.leftArm.yRot = Mth.lerp(k, m.leftArm.yRot, 0.55F);
					m.body.yScale = 1.0F + 0.04F * sh * k;
				}
			}
			case EMOTE_STRETCH -> {
				// bras levés qui s'allongent comme du caoutchouc, puis claquent en revenant
				float up = smooth(e / 10.0F), hold = e < 34.0F ? 1.0F : 1.0F - smooth((e - 34.0F) / 6.0F);
				float k = up * hold;
				float stretch = e < 34.0F ? smooth((e - 6.0F) / 18.0F) : Math.max(0.0F, 1.0F - (e - 34.0F) / 4.0F);
				m.rightArm.xRot = Mth.lerp(k, m.rightArm.xRot, -2.95F);
				m.leftArm.xRot = Mth.lerp(k, m.leftArm.xRot, -2.95F);
				m.rightArm.zRot = Mth.lerp(k, m.rightArm.zRot, -0.15F);
				m.leftArm.zRot = Mth.lerp(k, m.leftArm.zRot, 0.15F);
				m.rightArm.yScale = m.leftArm.yScale = 1.0F + 1.3F * stretch * k;
				m.head.xRot = Mth.lerp(k, m.head.xRot, -0.35F);
				m.body.yScale = 1.0F + 0.08F * stretch * k;
			}
			case EMOTE_LAND -> {
				float k = 1.0F - smooth(e / 14.0F);
				m.rightArm.zRot = Mth.lerp(k, m.rightArm.zRot, 1.1F);
				m.leftArm.zRot = Mth.lerp(k, m.leftArm.zRot, -1.1F);
				m.head.xRot += 0.3F * k;
			}
			case EMOTE_BRAKE -> {
				float k = 1.0F - smooth(e / 10.0F);
				m.rightArm.xRot = Mth.lerp(k, m.rightArm.xRot, -1.3F);
				m.leftArm.xRot = Mth.lerp(k, m.leftArm.xRot, -1.3F);
				m.rightLeg.xRot = Mth.lerp(k, m.rightLeg.xRot, -0.7F);
				m.leftLeg.xRot = Mth.lerp(k, m.leftLeg.xRot, 0.2F);
			}
			default -> {
			}
		}
	}

	/** Combo de 4 coups : bras droit, bras gauche, crochet, double coup de poing (bras étirés vers la cible). */
	private static void comboPose(HumanoidModel<?> m, View v) {
		if (v.combo() < 0) {
			return;
		}
		float t = v.comboT();
		float k = t < 2.0F ? smooth(t / 2.0F) : 1.0F - smooth((t - 3.0F) / 8.0F);
		float stretch = t < 2.0F ? smooth(t / 2.0F) : Math.max(0.0F, 1.0F - (t - 2.0F) / 3.0F);
		stretch = stretch * stretch * (3.0F - 2.0F * stretch);
		switch (v.combo()) {
			case 0 -> punch(m.rightArm, k, 1.0F + 1.4F * stretch, 0.0F);
			case 1 -> punch(m.leftArm, k, 1.0F + 1.4F * stretch, 0.0F);
			case 2 -> {
				punch(m.rightArm, k, 1.0F + 1.0F * stretch, 0.0F);
				m.rightArm.zRot = Mth.lerp(k, m.rightArm.zRot, -0.9F);
				m.body.yRot = Mth.lerp(k, m.body.yRot, 0.5F);
			}
			default -> {
				punch(m.rightArm, k, 1.0F + 2.2F * stretch, -0.15F);
				punch(m.leftArm, k, 1.0F + 2.2F * stretch, 0.15F);
			}
		}
	}

	private static void punch(ModelPart arm, float k, float length, float yRot) {
		arm.xRot = Mth.lerp(k, arm.xRot, -Mth.HALF_PI);
		arm.yRot = Mth.lerp(k, arm.yRot, yRot);
		arm.zRot = Mth.lerp(k, arm.zRot, 0.0F);
		arm.yScale = Mth.lerp(k, arm.yScale, length);
		arm.xScale = arm.zScale = Mth.lerp(k, 1.0F, 1.0F + 0.25F * (length - 1.0F));
	}

	/** Techniques : Gigant (bras levés), Kaminari (bras levé qui tient l'éclair puis lancer), Gatling, Bajrang, bouclier. */
	private static void abilityPose(HumanoidModel<?> m, View v) {
		float t = v.abilityT();
		int held = v.abilityData();   // 0 tant que tenu, sinon durée tenue + 1
		switch (v.ability()) {
			case Gear5Timeline.AB_GIGANT -> {
				float k = smooth(t / 10.0F) * (1.0F - smooth((t - 30.0F) / 10.0F));
				m.rightArm.zRot = Mth.lerp(k, m.rightArm.zRot, 2.2F);
				m.leftArm.zRot = Mth.lerp(k, m.leftArm.zRot, -2.2F);
				m.head.xRot -= 0.5F * k;
			}
			case Gear5Timeline.AB_KAMINARI -> {
				float raise = smooth(t / Gear5Timeline.KAMINARI_CATCH);
				m.rightArm.xRot = Mth.lerp(raise, m.rightArm.xRot, -3.0F);
				m.rightArm.zRot = Mth.lerp(raise, m.rightArm.zRot, -0.2F);
				m.head.xRot -= 0.3F * raise;
				if (held > 0) {
					float r = t - (held - 1);
					float throwK = smooth(r / Gear5Timeline.KAMINARI_THROW);
					m.rightArm.xRot = Mth.lerp(throwK, -3.0F, -1.2F);
					m.rightArm.yScale = 1.0F + 0.8F * (float) Math.sin(Math.min(1.0F, r / 7.0F) * Math.PI);
					m.body.yRot = Mth.lerp(throwK, 0.4F, -0.3F);
				} else {
					m.body.yRot = 0.4F * raise;
					m.rightArm.yScale = 1.0F + 0.1F * Mth.sin(t * 1.3F);
				}
			}
			case Gear5Timeline.AB_GATLING -> {
				float k = smooth(t / Gear5Timeline.GATLING_WINDUP);
				if (held == 0 || t < (held - 1) + Gear5Timeline.GATLING_FINISH) {
					// rafale : les deux bras alternent très vite, étirés vers l'avant
					float ph = t * 3.1F;
					float r = 0.5F + 0.5F * Mth.sin(ph), l = 0.5F + 0.5F * Mth.sin(ph + Mth.PI);
					punch(m.rightArm, k, 1.0F + 1.6F * r, -0.1F + 0.15F * Mth.sin(t * 1.7F));
					punch(m.leftArm, k, 1.0F + 1.6F * l, 0.1F + 0.15F * Mth.sin(t * 1.3F));
					m.body.yRot = 0.15F * Mth.sin(ph) * k;
				}
				if (held > 0) {
					float f = t - (held - 1);
					float fk = smooth(f / 3.0F) * (1.0F - smooth((f - 8.0F) / 6.0F));
					punch(m.rightArm, fk, 1.0F + 2.6F * fk, 0.0F);
				}
			}
			case Gear5Timeline.AB_BAJRANG -> {
				if (held == 0) {
					// bras droit tiré loin en arrière, le corps vrillé
					float k = smooth(t / 12.0F);
					m.rightArm.xRot = Mth.lerp(k, m.rightArm.xRot, 1.3F);
					m.rightArm.yScale = 1.0F + 0.6F * k;
					m.body.yRot = Mth.lerp(k, m.body.yRot, -0.7F);
					m.leftArm.xRot = Mth.lerp(k, m.leftArm.xRot, -1.4F);
				} else {
					float r = t - (held - 1);
					float k = smooth(r / 4.0F) * (1.0F - smooth((r - Gear5Timeline.BAJRANG_FALL - Gear5Timeline.BAJRANG_RETRACT) / 10.0F));
					punch(m.rightArm, k, 1.0F, 0.0F);
					m.body.yRot = Mth.lerp(k, -0.7F, 0.45F);
				}
			}
			case Gear5Timeline.AB_SHIELD -> {
				// les mains attrapent le sol et le tirent vers le haut
				float k = smooth(t / 6.0F);
				m.rightArm.xRot = Mth.lerp(k, m.rightArm.xRot, -1.0F);
				m.leftArm.xRot = Mth.lerp(k, m.leftArm.xRot, -1.0F);
				m.rightArm.yScale = m.leftArm.yScale = 1.0F + 0.9F * k;
				m.body.xRot += 0.2F * k;
			}
			default -> {
			}
		}
	}

	private static void hitPose(HumanoidModel<?> m, View v) {
		float h = v.hit();
		if (Math.abs(h) < 0.01F) {
			return;
		}
		// le corps se creuse au point d'impact (torse écrasé dans le sens du coup), membres projetés puis ramenés
		m.body.zScale = 1.0F - 0.35F * h * Math.abs(v.hitF());
		m.body.xScale = 1.0F - 0.35F * h * Math.abs(v.hitR());
		m.rightArm.xRot += 1.2F * h * v.hitF();
		m.leftArm.xRot += 1.2F * h * v.hitF();
		m.rightArm.zRot += 0.8F * h;
		m.leftArm.zRot -= 0.8F * h;
		m.head.xRot += 0.6F * h * v.hitF();
		m.rightArm.yScale += 0.4F * Math.abs(h);
		m.leftArm.yScale += 0.4F * Math.abs(h);
	}

	// ================================================================== tout le corps

	/** Fin de setupRotations : élévation, enfoncement, inclinaisons, écrasement / étirement (autour des pieds). */
	public static void body(View v, PoseStack ps) {
		if (v == null) {
			return;
		}
		if (v.phase() == Gear5Timeline.AWAKENING) {
			awakeningBody(v, ps);
			return;
		}
		ps.translate(0.0F, v.sink() + v.lift(), 0.0F);
		float leanF = v.leanF() + 25.0F * v.charge() + 18.0F * v.wall();
		float hitLean = -v.hit() * 28.0F;
		ps.translate(0.0F, 0.9F, 0.0F);
		if (leanF != 0.0F || hitLean * v.hitF() != 0.0F) {
			ps.rotateDegrees(Axis.XP, -(leanF + hitLean * v.hitF()));
		}
		float roll = v.leanS() - hitLean * v.hitR();
		if (roll != 0.0F) {
			ps.rotateDegrees(Axis.ZP, -roll);
		}
		ps.translate(0.0F, -0.9F, 0.0F);
		float sq = v.squash() - 0.25F * v.charge();
		if (v.phase() == Gear5Timeline.TRANSITION) {
			float t = v.phaseT();
			// chaque marque du passage : le corps pulse
			for (int mark : Gear5Timeline.TRANSITION_MARKS) {
				float d = t - mark;
				if (d >= 0.0F && d < 8.0F) {
					sq += 0.12F * (float) Math.exp(-d / 2.5F) * Mth.cos(d * 1.4F);
				}
			}
		}
		if (sq != 0.0F) {
			float sy = 1.0F + sq;
			float sxz = 1.0F / (float) Math.sqrt(Math.max(0.2F, sy));
			ps.scale(sxz, sy, sxz);
		}
	}

	private static void awakeningBody(View v, PoseStack ps) {
		float t = v.phaseT();
		// chute en arrière (0 - 3 s), couché jusqu'aux tambours, puis se redresse en lévitant
		float down;
		if (t < Gear5Timeline.FALL_END) {
			float k = t / Gear5Timeline.FALL_END;
			down = k < 0.7F ? smooth(k / 0.7F) : 1.0F + 0.06F * Mth.sin((k - 0.7F) / 0.3F * Mth.PI);
		} else if (t < Gear5Timeline.DRUMS_END) {
			down = 1.0F;
		} else {
			down = 1.0F - smooth((t - Gear5Timeline.DRUMS_END) / 30.0F);
		}
		ps.translate(0.0F, v.lift(), 0.0F);
		if (down > 0.0F) {
			// pivot aux pieds, couché sur le dos ; un peu soulevé pour ne pas traverser le sol
			ps.translate(0.0F, 0.15F * Math.min(1.0F, down), 0.0F);
			ps.rotateDegrees(Axis.XP, 88.0F * down);
		}
		// les tambours soulèvent le torse à chaque battement
		for (int pulse : Gear5Timeline.PULSE_TICKS) {
			float d = t - pulse;
			if (d >= 0.0F && d < 10.0F) {
				float k = (float) Math.exp(-d / 3.0F) * Mth.sin(d * 0.9F);
				ps.translate(0.0F, 0.12F * k, 0.0F);
			}
		}
		if (t >= Gear5Timeline.TRANSFORM_END && t < Gear5Timeline.SUCK_END) {
			float k = smooth((t - Gear5Timeline.TRANSFORM_END) / 6.0F);
			ps.scale(1.0F - 0.15F * k, 1.0F - 0.25F * k, 1.0F - 0.15F * k);
		} else if (t >= Gear5Timeline.SUCK_END && t < Gear5Timeline.LANDING_TICK + 20) {
			float d = t - Gear5Timeline.SUCK_END;
			float s = 1.0F + 0.3F * (float) Math.exp(-d / 5.0F) * Mth.cos(d * 0.8F);
			if (t >= Gear5Timeline.LANDING_TICK) {
				float l = t - Gear5Timeline.LANDING_TICK;
				s -= 0.35F * (float) Math.exp(-l / 3.0F) * Mth.cos(l * 0.9F);
			}
			float sxz = 1.0F / (float) Math.sqrt(Math.max(0.3F, s));
			ps.scale(sxz, s, sxz);
		}
	}

	/** Hauteur (blocs) dont la vue 1re personne doit descendre / monter avec le corps (sol élastique, écrasement). */
	public static float cameraOffset(Player p, float partial) {
		Body b = peek(p.getId());
		if (b == null) {
			return 0.0F;
		}
		float sink = Mth.lerp(partial, b.sinkO, b.sink);
		float sq = Mth.lerp(partial, b.sqO, b.sq);
		return sink + sq * 1.2F;
	}

	static boolean graphicsAtLeast(int level) {
		return Gear5Config.get().graphicsLevel >= level;
	}
}
