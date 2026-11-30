package minepiece.noah.ability.yami;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.ability.goro.GoroPose;
import minepiece.noah.ability.zushi.ZushiDisplay;
import minepiece.noah.particle.ModParticles;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * V — Black World (ultime). Les deux mains levées, le joueur rassemble les ténèbres en une singularité au-dessus de
 * sa tête (modèle 3D « yami_orb »). Puis les ténèbres envahissent tout autour : les créatures sont aspirées vers la
 * singularité, rongées, plongées dans l'obscurité (effet Darkness pour les joueurs), les projectiles sont avalés et les
 * fruits des ennemis trop proches de la singularité sont scellés. À la fin, la singularité implose : énorme onde de
 * ténèbres qui blesse et projette tout vers l'extérieur. Le terrain n'est jamais modifié.
 */
final class BlackWorld {
	private static final Map<UUID, World> WORLDS = new HashMap<>();
	/** Durée de l'implosion (la singularité se contracte avant l'onde, ticks). */
	private static final int IMPLODE = 5;
	/** Montée en puissance des ténèbres au début de l'aspiration (ticks). */
	private static final int SPREAD = 15;

	private BlackWorld() {}

	private static final class World {
		final ServerPlayer owner;
		final ServerLevel level;
		final Vec3 core;
		final float tickDamage;
		final float blastDamage;
		ZushiDisplay orb;
		int age;

		World(ServerPlayer owner, ServerLevel level, Vec3 core, float tickDamage, float blastDamage) {
			this.owner = owner;
			this.level = level;
			this.core = core;
			this.tickDamage = tickDamage;
			this.blastDamage = blastDamage;
		}
	}

	static boolean cast(ServerPlayer p, ServerLevel level) {
		if (WORLDS.containsKey(p.getUUID())) {
			return false;
		}
		YamiConfig cfg = YamiConfig.get();
		Vec3 core = p.position().add(0, p.getBbHeight() + 1.8, 0);
		World w = new World(p, level, core, YamiAbilities.damage(p, cfg.blackWorldTickDamage), YamiAbilities.damage(p, cfg.blackWorldBlastDamage));
		w.orb = ZushiDisplay.create(level, "yami_orb", core, 0.0F, 0.0F, 0.05, 0.0, 1, 3.0F, true);
		WORLDS.put(p.getUUID(), w);
		GoroPose.set(p, GoroPose.BOTH_UP);
		YamiFx.sound(level, core, SoundEvents.WARDEN_SONIC_CHARGE, 1.6F, 0.5F);
		YamiFx.sound(level, core, SoundEvents.TRIAL_SPAWNER_OMINOUS_ACTIVATE, 1.4F, 0.6F);
		return true;
	}

	static void tick() {
		if (WORLDS.isEmpty()) {
			return;
		}
		YamiConfig cfg = YamiConfig.get();
		for (World w : List.copyOf(WORLDS.values())) {
			if (WORLDS.get(w.owner.getUUID()) != w) {
				continue;
			}
			w.age++;
			YamiFx.caster(w.owner);
			try {
				if (!YamiAbilities.active(w.owner, w.level)) {
					end(w);
					continue;
				}
				YamiAura.keep(w.owner, 20);
				int charge = cfg.blackWorldChargeTicks;
				int active = charge + cfg.blackWorldTicks;
				if (w.age <= charge) {
					charge(w, cfg);
				} else if (w.age <= active) {
					engulf(w, cfg, w.age - charge);
				} else if (w.age == active + 1) {
					// la singularité se contracte : tout se tait une fraction de seconde
					if (w.orb != null) {
						w.orb.scaleTo(0.05, 0.0, IMPLODE);
					}
					YamiFx.charge(w.level, w.core, cfg.blackWorldRadius * 0.5, 40, true);
					YamiFx.sound(w.level, w.core, SoundEvents.BEACON_DEACTIVATE, 2.0F, 0.5F);
				} else if (w.age >= active + IMPLODE) {
					blast(w, cfg);
					end(w);
				}
			} finally {
				YamiFx.caster(null);
			}
		}
	}

	/** Charge : les ténèbres affluent vers la singularité qui grossit. */
	private static void charge(World w, YamiConfig cfg) {
		if (w.age == 2 && w.orb != null) {
			// un tick après l'apparition du modèle (sinon le client le reçoit déjà à sa taille finale) : il grossit
			w.orb.scaleTo(1.1, 0.0, Math.max(1, cfg.blackWorldChargeTicks - 2));
		}
		YamiFx.charge(w.level, w.core, 3.5, 8, true);
		YamiFx.vortex(w.level, w.core, 1.4, 0.6, 4, w.age * 0.5, true);
		if (w.age % 6 == 0) {
			YamiFx.sound(w.level, w.core, SoundEvents.WARDEN_HEARTBEAT, 1.4F, 0.5F);
		}
		// filaments de ténèbres qui montent des mains vers la singularité
		ServerPlayer p = w.owner;
		Vec3 hands = p.position().add(0, p.getBbHeight() + 0.5, 0);
		YamiFx.line(w.level, ModParticles.YAMI_DARK, hands, w.core, 0.5, 0.08);
	}

	/** Aspiration : t ticks depuis la fin de la charge. */
	private static void engulf(World w, YamiConfig cfg, int t) {
		ServerLevel level = w.level;
		RandomSource r = level.getRandom();
		double grow = Math.min(1.0, t / (double) SPREAD);
		double radius = cfg.blackWorldRadius * (1.0 - (1.0 - grow) * (1.0 - grow));
		if (t == 1) {
			YamiFx.sound(level, w.core, SoundEvents.WARDEN_ROAR, 1.6F, 0.6F);
			YamiFx.sound(level, w.core, SoundEvents.WARDEN_SONIC_BOOM, 1.2F, 0.4F);
			YamiFx.shake(level, w.core, cfg.blackWorldRadius * 2.0, 3, 16);
		}
		// la singularité palpite
		if (w.orb != null && t % 8 == 0) {
			w.orb.setTransform(0, 1, 0, (t * 9) % 360, 1.1 + 0.18 * Math.sin(t * 0.4), 0.0, 8);
		}
		// tourbillon géant, voile de ténèbres et cercle au sol
		YamiFx.vortex(level, w.core, radius * 0.55, radius * 0.35, 6, t * 0.22, true);
		YamiFx.vortex(level, w.core, 2.2, 1.0, 3, -t * 0.5, true);
		YamiFx.dark(level, w.core, 2, 0.5, 0.01, true);
		for (int i = 0; i < 4; i++) {
			Vec3 off = new Vec3(r.nextDouble() - 0.5, (r.nextDouble() - 0.5) * 0.7, r.nextDouble() - 0.5).normalize().scale(radius * (0.3 + r.nextDouble() * 0.7));
			// chaque volute dérive vers la singularité
			YamiFx.velocity(level, ModParticles.YAMI_DARK, w.core.add(off), off.normalize().scale(-0.12), true);
		}
		Vec3 ground = new Vec3(w.core.x, w.owner.getY() + 0.1, w.core.z);
		if (t % 2 == 0) {
			YamiFx.circle(level, ModParticles.YAMI_DARK, ground, radius, 14, 0.06, -0.05, true);
		}
		if (t % 20 == 0) {
			YamiFx.sound(level, w.core, SoundEvents.WARDEN_HEARTBEAT, 1.8F, 0.45F);
		}

		// créatures aspirées vers la singularité
		AABB box = new AABB(w.core, w.core).inflate(radius, radius, radius).expandTowards(0, -3.0, 0);
		boolean damageTick = t % 10 == 0;
		for (LivingEntity e : YamiAbilities.targets(w.owner, level, box)) {
			Vec3 c = YamiAbilities.center(e);
			Vec3 to = w.core.subtract(c);
			double d = to.length();
			if (d > radius + 1.0) {
				continue;
			}
			if (d > 1.2) {
				double pull = cfg.blackWorldPull * (0.45 + 0.55 * (1.0 - d / Math.max(1.0, radius))) * YamiAbilities.resist(e);
				Vec3 v = e.getDeltaMovement().scale(0.7).add(to.normalize().scale(pull));
				e.setDeltaMovement(v);
			} else {
				e.setDeltaMovement(e.getDeltaMovement().scale(0.3));   // prisonnier de la singularité
			}
			e.resetFallDistance();
			YamiAbilities.sync(e);
			if (e instanceof ServerPlayer && t % 20 == 1) {
				e.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 50, 0, false, false, true));
			}
			if (damageTick) {
				YamiAbilities.hurt(level, w.owner, e, w.tickDamage);
				if (d <= cfg.blackWorldSealRadius) {
					YamiAbilities.seal(e, cfg.blackWorldSealTicks, w.owner);
				}
			}
			if (t % 3 == 0) {
				YamiFx.dark(level, c, 1, e.getBbWidth() * 0.4, 0.01, false);
			}
		}
		int n = YamiAbilities.swallowProjectiles(w.owner, level, box, pos -> pos.distanceToSqr(w.core) <= radius * radius);
		if (n > 0) {
			YamiAbilities.addStock(w.owner, n);
		}
	}

	/** Implosion finale : onde de ténèbres qui blesse et projette tout vers l'extérieur. */
	private static void blast(World w, YamiConfig cfg) {
		ServerLevel level = w.level;
		double radius = cfg.blackWorldRadius;
		RandomSource r = level.getRandom();
		YamiFx.sound(level, w.core, SoundEvents.GENERIC_EXPLODE.value(), 2.5F, 0.5F);
		YamiFx.sound(level, w.core, SoundEvents.WARDEN_SONIC_BOOM, 2.0F, 0.35F);
		YamiFx.shake(level, w.core, radius * 2.5, 4, 22);
		// sphère de ténèbres qui explose
		for (int i = 0; i < 50; i++) {
			Vec3 v = new Vec3(r.nextDouble() - 0.5, r.nextDouble() - 0.5, r.nextDouble() - 0.5).normalize().scale(0.35 + r.nextDouble() * 0.5);
			YamiFx.velocity(level, i % 4 == 0 ? ModParticles.YAMI_SPARK : ModParticles.YAMI_DARK, w.core, v, true);
		}
		Vec3 ground = new Vec3(w.core.x, w.owner.getY() + 0.15, w.core.z);
		YamiFx.circle(level, ModParticles.YAMI_DARK, ground, 1.0, 48, 0.02, 0.7, true);
		YamiFx.circle(level, ModParticles.YAMI_SPARK, ground.add(0, 0.3, 0), 1.0, 32, 0.05, 0.9, true);
		int hits = 0;
		AABB box = new AABB(w.core, w.core).inflate(radius + 1.0).expandTowards(0, -3.0, 0);
		for (LivingEntity e : YamiAbilities.targets(w.owner, level, box)) {
			Vec3 c = YamiAbilities.center(e);
			Vec3 out = c.subtract(w.core);
			double d = out.length();
			if (d > radius + 1.0) {
				continue;
			}
			float dmg = (float) (w.blastDamage * (1.0 - 0.5 * Math.min(1.0, d / radius)));
			YamiAbilities.hurt(level, w.owner, e, dmg);
			Vec3 dir = d < 0.3 ? new Vec3(r.nextDouble() - 0.5, 0, r.nextDouble() - 0.5).normalize() : out.normalize();
			double k = cfg.blackWorldKnockback * (1.0 - 0.6 * Math.min(1.0, d / radius)) * YamiAbilities.resist(e);
			e.setDeltaMovement(dir.x * k, 0.35 + Math.max(0.0, dir.y) * k * 0.5, dir.z * k);
			YamiAbilities.sync(e);
			hits++;
		}
		if (hits > 0) {
			YamiAbilities.addStock(w.owner, hits);
		}
	}

	private static void end(World w) {
		if (w.orb != null) {
			w.orb.remove();
		}
		WORLDS.remove(w.owner.getUUID(), w);
		if (GoroPose.pose(w.owner) == GoroPose.BOTH_UP) {
			GoroPose.clear(w.owner);
		}
	}

	/** Vrai si une technique était en cours (pose à retirer). */
	static boolean forget(UUID id) {
		World w = WORLDS.remove(id);
		if (w != null && w.orb != null) {
			w.orb.remove();
		}
		return w != null;
	}

	static void cleanupAll() {
		for (World w : WORLDS.values()) {
			if (w.orb != null) {
				w.orb.remove();
			}
		}
		WORLDS.clear();
	}
}
