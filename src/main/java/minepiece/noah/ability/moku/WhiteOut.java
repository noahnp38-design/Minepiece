package minepiece.noah.ability.moku;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.ability.zushi.ZushiDisplay;
import minepiece.noah.ability.zushi.ZushiFx;
import minepiece.noah.particle.ModParticles;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * V — White Out (ultime).
 *  CHARGE  (MokuPose.OUT_CHARGE_TICKS) : bras croisés, le joueur aspire la fumée alentour (elle converge vers lui,
 *           un cercle de fumée se resserre au sol, le sol tremble) ;
 *  ÉRUPTION : bras grands ouverts, la fumée jaillit (bouffées, onde de fumée au sol, forte secousse) et forme un DÔME
 *           de nuages 3D qui sortent du joueur et s'installent autour de lui (whiteOutRadius), fixé au lieu du lancement ;
 *  ENGLOUTISSEMENT (whiteOutTicks) : le dôme roule lentement, la fumée remplit tout ; dedans, les ennemis sont aveuglés,
 *           ralentis, étouffés et entraînés dans le tourbillon ;
 *  SOULÈVEMENT : bras levés, les nuages montent d'un coup et projettent tous les ennemis vers le ciel (secousse) ;
 *  DISSIPATION : les nuages fondent et s'ouvrent vers l'extérieur.
 */
final class WhiteOut {
	private static final Map<UUID, Cast> CASTS = new HashMap<>();
	private static final int EXPAND = 20;
	private static final int FADE = 30;

	private WhiteOut() {}

	/** Nuage du dôme : angle et rayon autour du centre, hauteur, taille. */
	private static final class Cloud {
		final ZushiDisplay display;
		double angle;
		final double radius;
		final double height;
		final double scale;

		Cloud(ZushiDisplay display, double angle, double radius, double height, double scale) {
			this.display = display;
			this.angle = angle;
			this.radius = radius;
			this.height = height;
			this.scale = scale;
		}
	}

	private static final class Cast {
		final ServerPlayer owner;
		final ServerLevel level;
		final Vec3 center;
		final float tickDamage;
		final float liftDamage;
		final List<Cloud> clouds = new ArrayList<>();
		int age;

		Cast(ServerPlayer owner, ServerLevel level, Vec3 center) {
			this.owner = owner;
			this.level = level;
			this.center = center;
			MokuConfig cfg = MokuConfig.get();
			this.tickDamage = MokuAbilities.damage(owner, cfg.whiteOutTickDamage);
			this.liftDamage = MokuAbilities.damage(owner, cfg.whiteOutLiftDamage);
		}
	}

	static boolean cast(ServerPlayer p, ServerLevel level) {
		if (CASTS.containsKey(p.getUUID())) {
			return false;
		}
		CASTS.put(p.getUUID(), new Cast(p, level, p.position()));
		MokuPose.set(p, MokuPose.OUT_CHARGE);
		MokuFx.sound(level, p.position(), SoundEvents.BREEZE_CHARGE, 2.0F, 0.5F);
		return true;
	}

	private static int release() {
		return MokuPose.OUT_CHARGE_TICKS;
	}

	private static int lift(MokuConfig cfg) {
		return release() + EXPAND + cfg.whiteOutTicks;
	}

	static void tick() {
		if (CASTS.isEmpty()) {
			return;
		}
		MokuConfig cfg = MokuConfig.get();
		int lift = lift(cfg);
		for (Iterator<Cast> it = CASTS.values().iterator(); it.hasNext();) {
			Cast c = it.next();
			c.age++;
			MokuFx.caster(c.owner);
			boolean ownerOk = MokuAbilities.active(c.owner, c.level);
			if (!ownerOk && c.age < lift) {
				if (c.age < release()) {
					// interrompu pendant la charge : rien ne sort
					MokuPose.clear(c.owner);
					it.remove();
					continue;
				}
				c.age = lift + 1;   // le lanceur est tombé : la fumée se dissipe sans soulever personne
				fadeClouds(c);
			}
			if (c.age < release()) {
				charge(c, cfg);
			} else if (c.age == release()) {
				erupt(c, cfg);
			}
			if (c.age >= release() && c.age < lift) {
				engulf(c, cfg, radius(c, cfg));
			} else if (c.age == lift) {
				liftAll(c, cfg);
			} else if (c.age > lift && c.age <= lift + FADE) {
				fade(c, cfg, c.age - lift);
				if (c.age == lift + 12) {
					MokuPose.clear(c.owner, MokuPose.OUT_LIFT);
				}
			} else if (c.age > lift + FADE) {
				removeClouds(c);
				it.remove();
			}
		}
		MokuFx.caster(null);
	}

	/** Rayon actuel du nuage (expansion rapide qui ralentit, puis rayon plein). */
	private static double radius(Cast c, MokuConfig cfg) {
		int t = c.age - release();
		if (t >= EXPAND) {
			return cfg.whiteOutRadius;
		}
		double k = Math.max(0, t) / (double) EXPAND;
		return Math.max(1.5, cfg.whiteOutRadius * (1.0 - (1.0 - k) * (1.0 - k)));
	}

	// ------------------------------------------------------------------ charge

	/** Le joueur aspire la fumée : elle converge vers lui, un cercle de fumée se resserre au sol, le sol tremble. */
	private static void charge(Cast c, MokuConfig cfg) {
		ServerPlayer p = c.owner;
		double k = c.age / (double) release();
		Vec3 chest = p.position().add(0, 1.1, 0);
		MokuFx.charge(c.level, chest, 3.0 + 4.0 * (1.0 - k), (int) (8 + 10 * k), true);
		// cercle de fumée au sol qui se resserre
		double r = cfg.whiteOutRadius * 0.7 * (1.0 - k) + 1.0;
		MokuFx.circle(c.level, ModParticles.MOKU_TRAIL, c.center.add(0, 0.2, 0), r, (int) (r * 5), 0.01, -0.12, true);
		// volutes qui montent en spirale autour du corps
		for (int i = 0; i < 2; i++) {
			double a = c.age * 0.7 + i * Math.PI;
			Vec3 at = p.position().add(Math.cos(a) * 0.9, 0.2 + k * 1.6, Math.sin(a) * 0.9);
			MokuFx.velocity(c.level, ModParticles.MOKU_WISP, at, new Vec3(0, 0.06, 0), true);
		}
		MokuFx.trail(c.level, chest, 2, 0.3);
		if (c.age == release() / 2) {
			MokuFx.sound(c.level, chest, SoundEvents.BREEZE_INHALE, 1.6F, 0.5F);
		}
		if (k > 0.5 && c.age % 3 == 0) {
			MokuFx.shake(c.level, c.center, 14, 1, 4);
		}
	}

	// ------------------------------------------------------------------ éruption et dôme de nuages

	/** La fumée jaillit : bouffées, onde de fumée au sol, forte secousse ; les nuages du dôme sortent du joueur. */
	private static void erupt(Cast c, MokuConfig cfg) {
		ServerPlayer p = c.owner;
		MokuPose.set(p, MokuPose.OUT_RELEASE);
		Vec3 chest = p.position().add(0, 1.1, 0);
		double R = cfg.whiteOutRadius;
		MokuFx.burst(c.level, chest, 46, 0.55, true);
		MokuFx.smokeFar(c.level, chest, 16, 0.8, 0.6, 0.12);
		MokuFx.ring(c.level, c.center.add(0, 0.15, 0), 0.0F, 0.0F, 0.5, R / 1.4, 10);
		MokuFx.velocity(c.level, net.minecraft.core.particles.ParticleTypes.GUST_EMITTER_SMALL, chest, Vec3.ZERO, true);
		MokuFx.shake(c.level, c.center, 40, 3, 12);
		MokuFx.sound(c.level, c.center, SoundEvents.WIND_CHARGE_BURST.value(), 3.0F, 0.5F);
		MokuFx.sound(c.level, c.center, SoundEvents.FIRE_EXTINGUISH, 2.5F, 0.5F);
		MokuFx.sound(c.level, c.center, SoundEvents.LAVA_EXTINGUISH, 1.5F, 0.6F);
		// dôme : couronne au sol, couronne à mi-hauteur, sommet
		RandomSource r = c.level.getRandom();
		double h = cfg.whiteOutHeight;
		addRing(c, 9, R * 0.92, 0.6, R * 0.23, r.nextDouble());
		addRing(c, 6, R * 0.64, h * 0.82, R * 0.2, r.nextDouble());
		addRing(c, 2, R * 0.16, h * 1.08, R * 0.2, r.nextDouble());
	}

	private static void addRing(Cast c, int n, double radius, double height, double scale, double offset) {
		for (int i = 0; i < n; i++) {
			double a = (i + offset) / n * Math.PI * 2.0;
			// chaque nuage naît petit près du joueur (à 2,5 blocs, hors de sa vue), puis file à sa place en grossissant
			Vec3 start = c.center.add(Math.cos(a) * 2.5, 1.2, Math.sin(a) * 2.5);
			ZushiDisplay d = MokuFx.cloudModel(c.level, start, 0.25, 10);
			Cloud cloud = new Cloud(d, a, radius, height, scale);
			c.clouds.add(cloud);
			MokuFx.after(1, () -> {
				d.move(cloudPos(c, cloud), (float) Math.toDegrees(-cloud.angle), 0.0F);
				d.scaleTo(cloud.scale, 0.0, 12);
			});
		}
	}

	private static Vec3 cloudPos(Cast c, Cloud cloud) {
		return c.center.add(Math.cos(cloud.angle) * cloud.radius, cloud.height, Math.sin(cloud.angle) * cloud.radius);
	}

	private static boolean inside(Cast c, LivingEntity e, double r, double h) {
		double dx = e.getX() - c.center.x;
		double dz = e.getZ() - c.center.z;
		return dx * dx + dz * dz <= r * r && e.getY() >= c.center.y - 2.0 && e.getY() <= c.center.y + h;
	}

	private static List<LivingEntity> victims(Cast c, double r, double h) {
		AABB box = new AABB(c.center.x - r, c.center.y - 2.0, c.center.z - r, c.center.x + r, c.center.y + h, c.center.z + r);
		List<LivingEntity> list = new ArrayList<>(MokuAbilities.targets(c.owner, c.level, box));
		list.removeIf(e -> !inside(c, e, r, h));
		return list;
	}

	private static void engulf(Cast c, MokuConfig cfg, double r) {
		ServerLevel level = c.level;
		RandomSource rnd = level.getRandom();
		double h = cfg.whiteOutHeight;
		int t = c.age - release();
		// le dôme roule lentement autour du centre
		if (t > 12 && t % 2 == 0) {
			for (Cloud cloud : c.clouds) {
				cloud.angle += 0.025;
				cloud.display.move(cloudPos(c, cloud), (float) Math.toDegrees(-cloud.angle), 0.0F);
			}
		}
		// bord du nuage qui roule (expansion : mur de fumée qui avance)
		if (t < EXPAND || c.age % 4 == 0) {
			double out = t < EXPAND ? 0.08 : 0.01;
			MokuFx.circle(level, ModParticles.MOKU_SMOKE, c.center.add(0, 0.4, 0), r, (int) (r * 2.6), 0.0, out, true);
			MokuFx.circle(level, ModParticles.MOKU_SMOKE, c.center.add(0, h * 0.45, 0), r * 0.85, (int) (r * 2.0), 0.0, out * 0.7, true);
		}
		// remplissage : fumée épaisse dans tout le volume (en dôme : moins haut vers le bord)
		for (int i = 0, n = ZushiFx.n((int) Math.max(4, r * 1.3)); i < n; i++) {
			double a = rnd.nextDouble() * Math.PI * 2.0;
			double d = r * Math.sqrt(rnd.nextDouble());
			double top = h * Math.sqrt(Math.max(0.15, 1.0 - (d / r) * (d / r)));
			Vec3 q = c.center.add(Math.cos(a) * d, rnd.nextDouble() * top, Math.sin(a) * d);
			MokuFx.velocity(level, ModParticles.MOKU_SMOKE, q, new Vec3((rnd.nextDouble() - 0.5) * 0.03, 0.005, (rnd.nextDouble() - 0.5) * 0.03), true);
		}
		// la fumée continue de jaillir du corps du lanceur
		if (c.owner.isAlive() && c.owner.level() == level) {
			Vec3 o = c.owner.position().add(0, 1.0, 0);
			for (int i = 0; i < 3; i++) {
				double a = rnd.nextDouble() * Math.PI * 2.0;
				MokuFx.velocity(level, ModParticles.MOKU_SMOKE, o, new Vec3(Math.cos(a) * 0.3, 0.05 + rnd.nextDouble() * 0.1, Math.sin(a) * 0.3), true);
			}
			MokuFx.trail(level, o, 3, 0.35);
		}
		if (c.age % 20 == 10) {
			MokuFx.sound(level, c.center, SoundEvents.BREEZE_IDLE_AIR, 2.0F, 0.5F);
			MokuFx.sound(level, c.center, SoundEvents.FIRE_EXTINGUISH, 1.0F, 0.5F);
		}
		if (t < 4) {
			return;
		}
		for (LivingEntity e : victims(c, r, h)) {
			if (c.age % 10 == 0) {
				e.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 40, 0, false, false, true));
				e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 30, 2, false, false, true));
				MokuAbilities.hurt(level, c.owner, e, c.tickDamage);
			}
			if (!(e instanceof Player)) {
				// tourbillon : les créatures sont entraînées autour du centre (les joueurs gardent leurs déplacements)
				double dx = e.getX() - c.center.x;
				double dz = e.getZ() - c.center.z;
				double d = Math.max(0.5, Math.sqrt(dx * dx + dz * dz));
				double k = MokuAbilities.resist(e);
				double inward = d > 2.5 ? 0.05 : 0.0;
				Vec3 v = e.getDeltaMovement().add((-dz / d * 0.1 - dx / d * inward) * k, 0.0, (dx / d * 0.1 - dz / d * inward) * k);
				double hs = Math.sqrt(v.x * v.x + v.z * v.z);
				if (hs > 0.35) {
					v = new Vec3(v.x / hs * 0.35, v.y, v.z / hs * 0.35);
				}
				e.setDeltaMovement(v);
				MokuAbilities.sync(e);
			}
			if (c.age % 2 == 0) {
				MokuFx.coil(level, e, c.age, 3);
			}
		}
	}

	// ------------------------------------------------------------------ soulèvement et dissipation

	/** Soulèvement final : les nuages montent d'un coup et projettent tous les ennemis vers le ciel. */
	private static void liftAll(Cast c, MokuConfig cfg) {
		ServerLevel level = c.level;
		MokuPose.set(c.owner, MokuPose.OUT_LIFT);
		for (LivingEntity e : victims(c, cfg.whiteOutRadius, cfg.whiteOutHeight)) {
			MokuAbilities.hurt(level, c.owner, e, c.liftDamage);
			double k = MokuAbilities.resist(e);
			Vec3 out = e.position().subtract(c.center).multiply(1, 0, 1);
			out = out.lengthSqr() < 1.0E-4 ? Vec3.ZERO : out.normalize().scale(0.25 * k);
			e.setDeltaMovement(out.x, cfg.whiteOutLift * k, out.z);
			MokuAbilities.sync(e);
			Vec3 at = e.position();
			for (int i = 0; i < 8; i++) {
				MokuFx.velocity(level, ModParticles.MOKU_PUFF, at.add(0, i * 0.3, 0), new Vec3(0, 0.35 + i * 0.05, 0), true);
			}
			MokuFx.burst(level, MokuFx.center(e), 10, 0.3, true);
		}
		for (Cloud cloud : c.clouds) {
			cloud.display.move(cloudPos(c, cloud).add(0, 3.5, 0), (float) Math.toDegrees(-cloud.angle), 0.0F);
			cloud.display.scaleTo(cloud.scale * 1.25, 0.0, 6);
		}
		MokuFx.smokeFar(level, c.center.add(0, 1.0, 0), 40, cfg.whiteOutRadius * 0.4, 1.5, 0.15);
		MokuFx.shake(level, c.center, 50, 4, 14);
		MokuFx.sound(level, c.center, SoundEvents.WIND_CHARGE_BURST.value(), 3.0F, 0.5F);
		MokuFx.sound(level, c.center, SoundEvents.FIRE_EXTINGUISH, 2.0F, 0.6F);
		MokuFx.after(6, () -> fadeClouds(c));
	}

	/** Les nuages fondent (rétrécissent) avant d'être supprimés. */
	private static void fadeClouds(Cast c) {
		for (Cloud cloud : c.clouds) {
			cloud.display.scaleTo(0.0, 0.0, 18);
		}
	}

	private static void removeClouds(Cast c) {
		for (Cloud cloud : c.clouds) {
			cloud.display.remove();
		}
		c.clouds.clear();
	}

	/** Dissipation : le nuage s'ouvre et s'évapore vers l'extérieur. */
	private static void fade(Cast c, MokuConfig cfg, int t) {
		if (t % 3 != 0) {
			return;
		}
		double r = cfg.whiteOutRadius;
		double spread = r + t * 0.15;
		int n = (int) (r * 3.0 * (1.0 - t / (double) (FADE + 1)));
		for (double y : new double[] {0.4, cfg.whiteOutHeight * 0.5}) {
			MokuFx.circle(c.level, ModParticles.MOKU_PUFF, c.center.add(0, y, 0), spread, n, 0.02, 0.3, true);
		}
	}

	static void forget(UUID id) {
		Cast c = CASTS.remove(id);
		if (c != null) {
			removeClouds(c);
		}
	}

	static void cleanupAll() {
		for (Cast c : CASTS.values()) {
			removeClouds(c);
		}
		CASTS.clear();
	}
}
