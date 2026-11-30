package minepiece.noah.ability.yami;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.ability.goro.GoroFx;
import minepiece.noah.ability.zushi.ZushiDisplay;
import minepiece.noah.particle.ModParticles;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * W — Kurouzu (« Tourbillon noir »), comme dans le manga :
 *  1. élan (YamiPose.KUROUZU_WIND ticks) : la main GAUCHE se tend, paume vers l'avant ; le tourbillon de ténèbres s'ouvre
 *     dans la paume ;
 *  2. aspiration : la première créature visée est attirée à toute vitesse jusqu'à la main gauche ;
 *  3. maintien : la cible reste collée au tourbillon, au bout du bras (kurouzuHoldTicks) ; son fruit est SCELLÉ au contact ;
 *  4. coup de poing : le bras droit recule puis frappe (YamiPose.KUROUZU_PUNCH) : gros dégâts, la cible est projetée,
 *     le tourbillon se referme.
 * Sans cible, le tourbillon tourne quelques instants dans la main puis se referme.
 *
 * Le tourbillon est en 3D : trois disques plats à spirale (modèles « yami_vortex » et « yami_vortex_core », textures
 * animées de tools/MakeYamiTextures.java) empilés en entonnoir ouvert vers la cible, qui tournent chacun à sa vitesse
 * autour de l'axe du bras ; des filets de ténèbres sont aspirés vers leur centre (particules).
 */
final class Kurouzu {
	private static final Map<UUID, Cast> CASTS = new HashMap<>();

	/** Disques du tourbillon : modèle, distance devant la paume (blocs), échelle, vitesse de rotation (degrés par tick). */
	private static final String[] DISC_MODEL = {"yami_vortex_core", "yami_vortex", "yami_vortex"};
	private static final double[] DISC_OFFSET = {0.1, 0.5, 0.95};
	private static final double[] DISC_SCALE = {0.42, 0.8, 1.2};
	private static final float[] DISC_SPIN = {-38.0F, -25.0F, -16.0F};
	/** Inclinaison des disques (degrés), qui tourne lentement : le tourbillon a du relief, même vu de côté. */
	private static final double[] DISC_TILT = {8.0, 13.0, 18.0};
	/** Distance de la paume au centre de la cible collée au tourbillon. */
	private static final double HOLD_DIST = 1.15;
	/** Durée de fermeture du tourbillon (ticks). */
	private static final int CLOSE = 5;

	private enum Phase { WIND, PULL, HOLD, PUNCH, EMPTY, CLOSING }

	private Kurouzu() {}

	private static final class Cast {
		final ServerPlayer owner;
		final ServerLevel level;
		final float damage;
		final ZushiDisplay[] discs = new ZushiDisplay[DISC_MODEL.length];
		final float[] angle = new float[DISC_MODEL.length];
		Phase phase = Phase.WIND;
		LivingEntity target;
		/** Ticks écoulés dans la phase en cours. */
		int t;
		int age;
		/** Ouverture du tourbillon (0..1). */
		double open;

		Cast(ServerPlayer owner, ServerLevel level, float damage) {
			this.owner = owner;
			this.level = level;
			this.damage = damage;
		}

		void phase(Phase p) {
			phase = p;
			t = 0;
		}
	}

	static boolean cast(ServerPlayer p, ServerLevel level) {
		if (CASTS.containsKey(p.getUUID())) {
			return false;
		}
		YamiConfig cfg = YamiConfig.get();
		Cast c = new Cast(p, level, YamiAbilities.damage(p, cfg.kurouzuPunchDamage));
		Vec3 palm = palm(p);
		Vec3 dir = p.getLookAngle();
		for (int i = 0; i < c.discs.length; i++) {
			c.discs[i] = ZushiDisplay.create(level, DISC_MODEL[i], palm.add(dir.scale(DISC_OFFSET[i])), yaw(dir), pitch(dir), 0.02, 0.0, 1, 2.0F, true);
		}
		CASTS.put(p.getUUID(), c);
		YamiPose.set(p, YamiPose.KUROUZU);
		YamiFx.sound(level, palm, SoundEvents.WARDEN_SONIC_CHARGE, 0.7F, 1.6F);
		return true;
	}

	static void tick() {
		if (CASTS.isEmpty()) {
			return;
		}
		YamiConfig cfg = YamiConfig.get();
		// copie : un joueur qui meurt pendant la boucle est oublié sans casser l'itération
		for (Cast c : List.copyOf(CASTS.values())) {
			if (CASTS.get(c.owner.getUUID()) != c) {
				continue;
			}
			c.age++;
			c.t++;
			ServerPlayer p = c.owner;
			YamiFx.caster(p);
			try {
				if (!YamiAbilities.active(p, c.level) || c.age > 200) {
					finish(c);
					continue;
				}
				if (c.target != null && (!c.target.isAlive() || c.target.level() != c.level)
						&& (c.phase == Phase.PULL || c.phase == Phase.HOLD || c.phase == Phase.PUNCH)) {
					c.target = null;
					close(c);
				}
				switch (c.phase) {
					case WIND -> wind(c, cfg);
					case PULL -> pull(c, cfg);
					case HOLD -> hold(c, cfg);
					case PUNCH -> punch(c, cfg);
					case EMPTY -> empty(c, cfg);
					case CLOSING -> {
						if (c.t >= CLOSE) {
							finish(c);
							continue;
						}
					}
				}
				if (CASTS.get(p.getUUID()) == c) {
					updateDiscs(c, cfg);
				}
			} finally {
				YamiFx.caster(null);
			}
		}
	}

	// ------------------------------------------------------------------ phases

	/** Le bras gauche se tend, le tourbillon s'ouvre dans la paume ; à la fin, on cherche la cible visée. */
	private static void wind(Cast c, YamiConfig cfg) {
		c.open = Math.min(1.0, c.t / (double) YamiPose.KUROUZU_WIND);
		Vec3 palm = palm(c.owner);
		YamiFx.charge(c.level, palm, 1.1, 5, false);
		if (c.t < YamiPose.KUROUZU_WIND) {
			return;
		}
		ServerPlayer p = c.owner;
		Vec3 eye = p.getEyePosition();
		Vec3 look = p.getLookAngle();
		Vec3 far = eye.add(look.scale(cfg.kurouzuRange));
		BlockHitResult bh = c.level.clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		c.target = firstAimed(c, eye, bh.getType() == HitResult.Type.BLOCK ? bh.getLocation() : far, cfg.kurouzuAimRadius);
		YamiFx.sound(c.level, palm, SoundEvents.WARDEN_SONIC_BOOM, 0.35F, 1.9F);
		YamiFx.shake(c.level, palm, 8, 1, 4);
		if (c.target != null) {
			YamiFx.sound(c.level, c.target.position(), SoundEvents.SCULK_CATALYST_BLOOM, 1.0F, 0.7F);
			c.phase(Phase.PULL);
		} else {
			c.phase(Phase.EMPTY);
		}
	}

	/** La cible est aspirée à toute vitesse jusqu'au tourbillon. */
	private static void pull(Cast c, YamiConfig cfg) {
		LivingEntity t = c.target;
		Vec3 palm = palm(c.owner);
		Vec3 hold = holdPoint(c.owner, palm);
		Vec3 center = YamiAbilities.center(t);
		Vec3 to = hold.subtract(center);
		double dist = to.length();
		suction(c, palm, center);
		if (dist <= 0.7 || c.t > cfg.kurouzuPullTicks) {
			attach(c, cfg);
			return;
		}
		double speed = Math.min(cfg.kurouzuPullSpeed, 0.4 + c.t * 0.14) * YamiAbilities.resist(t);
		t.setDeltaMovement(to.normalize().scale(Math.min(speed, dist)));
		t.resetFallDistance();
		YamiAbilities.sync(t);
		// traînée de ténèbres derrière la cible aspirée
		if (c.t % 2 == 0) {
			YamiFx.dark(c.level, center.subtract(to.normalize().scale(0.6)), 2, 0.15, 0.01, false);
		}
		if (c.t % 5 == 1) {
			YamiFx.sound(c.level, palm, SoundEvents.BREEZE_INHALE, 0.8F, 0.55F);
		}
	}

	/** La cible touche le tourbillon : elle reste collée au bout du bras gauche, son fruit est scellé. */
	private static void attach(Cast c, YamiConfig cfg) {
		LivingEntity t = c.target;
		YamiAbilities.seal(t, cfg.kurouzuSealTicks, c.owner);
		Vec3 at = YamiAbilities.center(t);
		YamiFx.dark(c.level, at, 14, 0.35, 0.05, false);
		YamiFx.spark(c.level, at, 8, 0.3, 0.06, false);
		YamiFx.sound(c.level, at, SoundEvents.WARDEN_ATTACK_IMPACT, 0.9F, 0.7F);
		YamiFx.shake(c.level, at, 8, 1, 5);
		YamiAbilities.addStock(c.owner, 1.0);
		// les ténèbres commencent à recouvrir le bras droit (du poing à l'épaule)
		YamiPose.set(c.owner, YamiPose.KUROUZU_HOLD);
		YamiFx.sound(c.level, c.owner.position(), SoundEvents.SCULK_CATALYST_BLOOM, 0.8F, 0.5F);
		c.phase(Phase.HOLD);
	}

	/** Maintien : la cible est plaquée contre le tourbillon, des liens de ténèbres l'enserrent. */
	private static void hold(Cast c, YamiConfig cfg) {
		holdTarget(c);
		// le bras droit se couvre de ténèbres : des flammes noires montent de la partie couverte
		double cover = Math.min(1.0, c.t / (double) YamiPose.DARK_GROW);
		YamiFx.armFlames(c.level, GoroFx.shoulder(c.owner, true), restHand(c.owner), 1.0 - cover, 3);
		if (c.t >= cfg.kurouzuHoldTicks) {
			YamiPose.set(c.owner, YamiPose.KUROUZU_PUNCH);
			YamiFx.sound(c.level, c.owner.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 0.6F, 0.6F);
			c.phase(Phase.PUNCH);
		}
	}

	/** Coup de poing du bras droit : la cible reste collée pendant l'élan, puis l'impact la projette. */
	private static void punch(Cast c, YamiConfig cfg) {
		int impact = YamiPose.PUNCH_WIND + YamiPose.PUNCH_HIT;
		Vec3 shoulder = GoroFx.shoulder(c.owner, true);
		Vec3 hand = c.t < YamiPose.PUNCH_WIND ? windHand(c.owner) : shoulder.add(c.owner.getLookAngle().scale(0.72));
		// bras droit entièrement en ténèbres pendant tout le coup
		YamiFx.armFlames(c.level, shoulder, hand, 0.0, c.t >= YamiPose.PUNCH_WIND ? 6 : 4);
		if (c.t < impact) {
			holdTarget(c);
			return;
		}
		if (c.t == impact) {
			strike(c, cfg);
			close(c);
		}
	}

	/** Sans cible : le tourbillon tourne dans la main, aspire l'air, puis se referme. */
	private static void empty(Cast c, YamiConfig cfg) {
		Vec3 palm = palm(c.owner);
		suction(c, palm, null);
		if (c.t >= cfg.kurouzuEmptyTicks) {
			close(c);
		}
	}

	// ------------------------------------------------------------------ actions

	/** L'impact du coup de poing. */
	private static void strike(Cast c, YamiConfig cfg) {
		LivingEntity t = c.target;
		ServerPlayer p = c.owner;
		Vec3 look = p.getLookAngle();
		Vec3 at = YamiAbilities.center(t);
		YamiAbilities.hurt(c.level, p, t, c.damage);
		double k = cfg.kurouzuPunchKnockback * YamiAbilities.resist(t);
		t.setDeltaMovement(look.x * k, Math.max(0.35, look.y * k + 0.3), look.z * k);
		YamiAbilities.sync(t);
		c.target = null;
		// onde de choc : anneau de ténèbres perpendiculaire au coup, éclats violets
		Vec3 up = Math.abs(look.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
		Vec3 s = look.cross(up).normalize(), u = s.cross(look).normalize();
		for (int i = 0; i < 24; i++) {
			double a = i / 24.0 * Math.PI * 2.0;
			Vec3 r = s.scale(Math.cos(a)).add(u.scale(Math.sin(a)));
			YamiFx.velocity(c.level, i % 3 == 0 ? ModParticles.YAMI_SPARK : ModParticles.YAMI_DARK, at, r.scale(0.45).add(look.scale(0.15)), false);
		}
		YamiFx.dark(c.level, at, 16, 0.3, 0.12, false);
		YamiFx.spark(c.level, at, 10, 0.25, 0.15, false);
		YamiFx.flame(c.level, at, 10, 0.5, false);
		YamiFx.sound(c.level, at, SoundEvents.GENERIC_EXPLODE.value(), 0.7F, 1.5F);
		YamiFx.sound(c.level, at, SoundEvents.PLAYER_ATTACK_STRONG, 1.0F, 0.6F);
		YamiFx.sound(c.level, at, SoundEvents.WARDEN_ATTACK_IMPACT, 1.0F, 0.9F);
		YamiFx.shake(c.level, at, 14, 3, 8);
	}

	/** Garde la cible plaquée contre le tourbillon, au bout du bras gauche. */
	private static void holdTarget(Cast c) {
		LivingEntity t = c.target;
		if (t == null) {
			return;
		}
		Vec3 hold = holdPoint(c.owner, palm(c.owner));
		Vec3 center = YamiAbilities.center(t);
		t.setDeltaMovement(hold.subtract(center).scale(0.85));
		t.resetFallDistance();
		YamiAbilities.sync(t);
		// liens de ténèbres qui s'enroulent autour du corps
		double h = t.getBbHeight();
		for (int k = 0; k < 2; k++) {
			double a = c.age * 0.6 + k * Math.PI;
			double y = t.getY() + h * (0.15 + 0.7 * (((c.age * 0.07) + k * 0.5) % 1.0));
			Vec3 at = new Vec3(t.getX() + Math.cos(a) * (t.getBbWidth() * 0.75), y, t.getZ() + Math.sin(a) * (t.getBbWidth() * 0.75));
			YamiFx.velocity(c.level, ModParticles.YAMI_DARK, at, new Vec3(0, 0.004, 0), false);
		}
		if (c.age % 3 == 0) {
			YamiFx.spark(c.level, center, 1, 0.3, 0.02, false);
		}
	}

	/** Filets de ténèbres aspirés vers le centre du tourbillon (et le long de la ligne vers la cible). */
	private static void suction(Cast c, Vec3 palm, Vec3 target) {
		Vec3 dir = discDir(c);
		Vec3 mouth = palm.add(dir.scale(DISC_OFFSET[2] + 0.2));
		RandomSource r = c.level.getRandom();
		Vec3 up = Math.abs(dir.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
		Vec3 s = dir.cross(up).normalize(), u = s.cross(dir).normalize();
		double rad = DISC_SCALE[2] * YamiConfig.get().kurouzuVortexScale;
		for (int i = 0; i < 3; i++) {
			double a = r.nextDouble() * Math.PI * 2.0;
			Vec3 from = s.scale(Math.cos(a) * rad).add(u.scale(Math.sin(a) * rad)).add(dir.scale(0.3 + r.nextDouble() * 0.6));
			YamiFx.velocity(c.level, ModParticles.YAMI_CHARGE, palm, from, false);
		}
		// flammes noires qui s'échappent du bord du tourbillon
		double a = r.nextDouble() * Math.PI * 2.0;
		YamiFx.flame(c.level, palm.add(dir.scale(0.6)).add(s.scale(Math.cos(a) * rad * 0.9)).add(u.scale(Math.sin(a) * rad * 0.9)), 1, 0.1, false);
		if (target != null) {
			// filets de ténèbres qui filent de la cible vers le tourbillon (courant d'aspiration)
			Vec3 line = target.subtract(mouth);
			double len = line.length();
			if (len > 1.0) {
				Vec3 back = line.scale(1.0 / len);
				for (int i = 0; i < 4; i++) {
					double f = r.nextDouble() * (len - 0.8);
					Vec3 jitter = s.scale((r.nextDouble() - 0.5) * 0.6).add(u.scale((r.nextDouble() - 0.5) * 0.6));
					Vec3 to = mouth.add(back.scale(f)).add(jitter.scale(0.4));
					YamiFx.velocity(c.level, ModParticles.YAMI_CHARGE, to, back.scale(Math.min(1.8, len - f)).add(jitter), false);
				}
			}
		}
	}

	/** Le tourbillon se referme. */
	private static void close(Cast c) {
		if (c.phase == Phase.CLOSING) {
			return;
		}
		c.phase(Phase.CLOSING);
		YamiFx.sound(c.level, palm(c.owner), SoundEvents.SCULK_CATALYST_BREAK, 0.8F, 1.2F);
	}

	private static void finish(Cast c) {
		for (ZushiDisplay d : c.discs) {
			if (d != null) {
				d.remove();
			}
		}
		CASTS.remove(c.owner.getUUID(), c);
		YamiPose.clear(c.owner, YamiPose.KUROUZU);
		YamiPose.clear(c.owner, YamiPose.KUROUZU_HOLD);
		YamiPose.clear(c.owner, YamiPose.KUROUZU_PUNCH);
	}

	// ------------------------------------------------------------------ tourbillon 3D

	/** Place, oriente, fait tourner et ouvre / ferme les disques du tourbillon. */
	private static void updateDiscs(Cast c, YamiConfig cfg) {
		double open;
		if (c.phase == Phase.CLOSING) {
			open = Math.max(0.0, 1.0 - c.t / (double) CLOSE);
		} else if (c.phase == Phase.WIND) {
			open = c.open;
		} else {
			open = 1.0;
		}
		Vec3 palm = palm(c.owner);
		Vec3 dir = discDir(c);
		float yaw = yaw(dir), pitch = pitch(dir);
		// le tourbillon accélère pendant l'aspiration et palpite légèrement
		double boost = c.phase == Phase.PULL ? 1.35 : 1.0;
		double pulse = 1.0 + 0.05 * Math.sin(c.age * 0.9);
		for (int i = 0; i < c.discs.length; i++) {
			ZushiDisplay d = c.discs[i];
			if (d == null || !d.isActive()) {
				continue;
			}
			c.angle[i] = (float) ((c.angle[i] + DISC_SPIN[i] * boost) % 360.0);
			d.move(palm.add(dir.scale(DISC_OFFSET[i] * cfg.kurouzuVortexScale * Math.max(0.3, open))), yaw, pitch);
			double scale = Math.max(0.02, DISC_SCALE[i] * cfg.kurouzuVortexScale * open * pulse);
			// rotation du disque sur lui-même (axe Z du modèle), puis inclinaison qui tourne lentement (précession)
			double[] aa = spinTilt(c.angle[i], DISC_TILT[i], c.age * 0.13 + i * 2.1);
			d.setTransform(aa[0], aa[1], aa[2], aa[3], scale, 0.0, 1);
		}
	}

	/**
	 * Rotation « tourne de spin degrés autour de Z, puis s'incline de tilt degrés autour d'un axe horizontal du disque
	 * orienté par phi » sous forme axe + angle (degrés) : {ax, ay, az, angle}.
	 */
	private static double[] spinTilt(double spinDeg, double tiltDeg, double phi) {
		double a = Math.toRadians(spinDeg) / 2.0, b = Math.toRadians(tiltDeg) / 2.0;
		double w2 = Math.cos(a), z2 = Math.sin(a);                                  // rotation propre (axe Z)
		double w1 = Math.cos(b), x1 = Math.sin(b) * Math.cos(phi), y1 = Math.sin(b) * Math.sin(phi);   // inclinaison
		// q = inclinaison * rotation propre
		double w = w1 * w2;
		double x = x1 * w2 + y1 * z2;
		double y = y1 * w2 - x1 * z2;
		double z = w1 * z2;
		double s = Math.sqrt(Math.max(0.0, 1.0 - w * w));
		if (s < 1.0E-6) {
			return new double[] {0, 0, 1, 0};
		}
		return new double[] {x / s, y / s, z / s, Math.toDegrees(2.0 * Math.acos(Math.max(-1.0, Math.min(1.0, w))))};
	}

	/** Axe du tourbillon : vers la cible pendant l'aspiration, sinon dans la direction du regard. */
	private static Vec3 discDir(Cast c) {
		if (c.phase == Phase.PULL && c.target != null) {
			Vec3 d = YamiAbilities.center(c.target).subtract(palm(c.owner));
			if (d.lengthSqr() > 1.0E-4) {
				return d.normalize();
			}
		}
		return c.owner.getLookAngle();
	}

	/** Main droite repliée, poing prêt (pose KUROUZU_HOLD) : un peu sous l'épaule, légèrement en arrière. */
	private static Vec3 restHand(ServerPlayer p) {
		Vec3 back = GoroFx.bodyRight(p).cross(new Vec3(0, 1, 0)).normalize();   // vers l'arrière du corps
		return GoroFx.shoulder(p, true).add(0, -0.58, 0).add(back.scale(0.2));
	}

	/** Main droite pendant l'élan du coup de poing : tirée en arrière. */
	private static Vec3 windHand(ServerPlayer p) {
		Vec3 back = GoroFx.bodyRight(p).cross(new Vec3(0, 1, 0)).normalize();
		return GoroFx.shoulder(p, true).add(0, -0.3, 0).add(back.scale(0.55));
	}

	/** Paume gauche, bras tendu dans la direction du regard (pose KUROUZU : le bras suit la tête). */
	static Vec3 palm(ServerPlayer p) {
		return GoroFx.shoulder(p, false).add(p.getLookAngle().scale(0.78));
	}

	/** Point où la cible reste collée : juste devant la paume, dans l'axe du regard. */
	private static Vec3 holdPoint(ServerPlayer p, Vec3 palm) {
		return palm.add(p.getLookAngle().scale(HOLD_DIST));
	}

	private static float yaw(Vec3 d) {
		return (float) Math.toDegrees(Math.atan2(-d.x, d.z));
	}

	private static float pitch(Vec3 d) {
		return (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
	}

	/** Première créature dont la boîte (élargie de "radius") croise le segment a -> b : la plus proche de a. */
	private static LivingEntity firstAimed(Cast c, Vec3 a, Vec3 b, double radius) {
		AABB box = new AABB(a, b).inflate(radius + 1.0);
		LivingEntity best = null;
		double bestD = Double.MAX_VALUE;
		for (LivingEntity e : YamiAbilities.targets(c.owner, c.level, box)) {
			var hit = e.getBoundingBox().inflate(radius).clip(a, b);
			if (hit.isEmpty() && !e.getBoundingBox().inflate(radius).contains(a)) {
				continue;
			}
			double d = hit.map(a::distanceToSqr).orElse(0.0);
			if (d < bestD) {
				bestD = d;
				best = e;
			}
		}
		return best;
	}

	// ------------------------------------------------------------------ nettoyage

	/** Renvoie vrai si une technique était en cours. */
	static boolean forget(UUID id) {
		Cast c = CASTS.remove(id);
		if (c == null) {
			return false;
		}
		for (ZushiDisplay d : c.discs) {
			if (d != null) {
				d.remove();
			}
		}
		YamiPose.clear(c.owner);
		return true;
	}

	static void cleanupAll() {
		for (Cast c : CASTS.values()) {
			for (ZushiDisplay d : c.discs) {
				if (d != null) {
					d.remove();
				}
			}
		}
		CASTS.clear();
	}
}
