package minepiece.noah.ability.moku;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.ability.goro.GoroFx;
import minepiece.noah.ability.zushi.ZushiFx;
import minepiece.noah.particle.ModParticles;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * V — White Out (ultime), comme dans l'anime : le corps de Smoker se change en une masse énorme de fumée blanche qui
 * déferle, engloutit les ennemis et les tient prisonniers dans la fumée. Uniquement des particules de fumée de dessin
 * animé (lobes arrondis, ombrage en aplats) : aucune forme solide.
 *  CHARGE  (MokuPose.OUT_CHARGE_TICKS) : bras croisés, le corps fume de plus en plus et aspire la fumée alentour ;
 *  DÉFERLEMENT (FLOOD) : bras grands ouverts (ils se changent en fumée), un flot de fumée jaillit du corps et des bras,
 *           roule au sol dans toutes les directions et forme un mur qui avance jusqu'au rayon whiteOutRadius ;
 *  ENGLOUTISSEMENT (whiteOutTicks) : une mer de fumée épaisse tourbillonne lentement ; chaque ennemi est enfermé dans un
 *           cocon de fumée qui tourne autour de lui et le soulève (tenu en l'air, aveuglé, étouffé) ;
 *  ÉCLATEMENT : bras levés, les cocons éclatent vers le ciel et projettent les ennemis, la fumée monte d'un coup ;
 *  DISSIPATION : la fumée s'ouvre vers l'extérieur et s'évapore.
 */
final class WhiteOut {
	private static final Map<UUID, Cast> CASTS = new HashMap<>();
	private static final int FLOOD = 20;
	private static final int FADE = 30;
	/** Hauteur à laquelle les cocons tiennent les ennemis au-dessus du sol (blocs). */
	private static final double HOLD_HEIGHT = 1.3;

	private WhiteOut() {}

	private static final class Cast {
		final ServerPlayer owner;
		final ServerLevel level;
		final Vec3 center;
		final float tickDamage;
		final float liftDamage;
		/** Hauteur du sol sous chaque prisonnier (pour le tenir en l'air). */
		final Map<UUID, Double> ground = new HashMap<>();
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
		return release() + FLOOD + cfg.whiteOutTicks;
	}

	private static int n(int count) {
		return ZushiFx.n(count);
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
			}
			if (c.age < release()) {
				charge(c, cfg);
			} else if (c.age == release()) {
				erupt(c, cfg);
			}
			if (c.age >= release() && c.age < lift) {
				int t = c.age - release();
				if (t < FLOOD) {
					flood(c, cfg, t);
				}
				sea(c, cfg, t);
				hold(c, cfg, t);
			} else if (c.age == lift) {
				burst(c, cfg);
			} else if (c.age > lift && c.age <= lift + FADE) {
				fade(c, cfg, c.age - lift);
				if (c.age == lift + 12) {
					MokuPose.clear(c.owner, MokuPose.OUT_LIFT);
				}
			} else if (c.age > lift + FADE) {
				it.remove();
			}
		}
		MokuFx.caster(null);
	}

	/** Rayon atteint par la fumée (le mur avance vite puis ralentit, puis rayon plein). */
	private static double radius(MokuConfig cfg, int t) {
		if (t >= FLOOD) {
			return cfg.whiteOutRadius;
		}
		double k = Math.max(0, t) / (double) FLOOD;
		return Math.max(1.5, cfg.whiteOutRadius * (1.0 - (1.0 - k) * (1.0 - k)));
	}

	/** Hauteur du dôme de fumée à la distance d du centre. */
	private static double top(MokuConfig cfg, double d) {
		double k = Math.min(1.0, d / cfg.whiteOutRadius);
		return cfg.whiteOutHeight * Math.sqrt(Math.max(0.12, 1.0 - k * k));
	}

	// ------------------------------------------------------------------ charge

	/** Le corps fume de plus en plus et aspire la fumée alentour ; un cercle de fumée se resserre au sol. */
	private static void charge(Cast c, MokuConfig cfg) {
		ServerPlayer p = c.owner;
		RandomSource r = c.level.getRandom();
		double k = c.age / (double) release();
		Vec3 chest = p.position().add(0, 1.1, 0);
		MokuFx.charge(c.level, chest, 3.0 + 4.0 * (1.0 - k), (int) (8 + 10 * k), true);
		double rr = cfg.whiteOutRadius * 0.6 * (1.0 - k) + 1.2;
		MokuFx.circle(c.level, ModParticles.MOKU_SMOKE, c.center.add(0, 0.25, 0), rr, (int) (rr * 3), 0.0, -0.1, true);
		// le corps fume : bouffées qui montent des épaules et du dos
		for (int i = 0, m = 1 + (int) (k * 3); i < m; i++) {
			Vec3 at = p.position().add((r.nextDouble() - 0.5) * 0.6, 1.0 + r.nextDouble() * 0.7, (r.nextDouble() - 0.5) * 0.6);
			MokuFx.velocity(c.level, ModParticles.MOKU_SMOKE, at, new Vec3((r.nextDouble() - 0.5) * 0.04, 0.05 + r.nextDouble() * 0.04,
					(r.nextDouble() - 0.5) * 0.04), true);
		}
		for (int i = 0; i < 2; i++) {
			double a = c.age * 0.7 + i * Math.PI;
			Vec3 at = p.position().add(Math.cos(a) * 0.9, 0.2 + k * 1.6, Math.sin(a) * 0.9);
			MokuFx.velocity(c.level, ModParticles.MOKU_WISP, at, new Vec3(0, 0.06, 0), true);
		}
		if (c.age == release() / 2) {
			MokuFx.sound(c.level, chest, SoundEvents.BREEZE_INHALE, 1.6F, 0.5F);
		}
		if (k > 0.5 && c.age % 3 == 0) {
			MokuFx.shake(c.level, c.center, 14, 1, 4);
		}
	}

	// ------------------------------------------------------------------ éruption et déferlement

	/** La fumée jaillit d'un coup : bouffées, grosses fumées projetées, onde au sol, forte secousse, sons. */
	private static void erupt(Cast c, MokuConfig cfg) {
		ServerPlayer p = c.owner;
		MokuPose.set(p, MokuPose.OUT_RELEASE);
		Vec3 chest = p.position().add(0, 1.1, 0);
		MokuFx.burst(c.level, chest, 40, 0.55, true);
		RandomSource r = c.level.getRandom();
		for (int i = 0, m = n(24); i < m; i++) {
			double a = r.nextDouble() * Math.PI * 2.0;
			double s = 0.35 + r.nextDouble() * 0.35;
			MokuFx.velocity(c.level, ModParticles.MOKU_BILLOW, chest.add(0, (r.nextDouble() - 0.5) * 0.8, 0),
					new Vec3(Math.cos(a) * s, 0.06 + r.nextDouble() * 0.12, Math.sin(a) * s), true);
		}
		MokuFx.ring(c.level, c.center.add(0, 0.15, 0), 0.0F, 0.0F, 0.5, cfg.whiteOutRadius / 1.4, 10);
		MokuFx.shake(c.level, c.center, 40, 3, 12);
		MokuFx.sound(c.level, c.center, SoundEvents.WIND_CHARGE_BURST.value(), 3.0F, 0.5F);
		MokuFx.sound(c.level, c.center, SoundEvents.FIRE_EXTINGUISH, 2.5F, 0.5F);
		MokuFx.sound(c.level, c.center, SoundEvents.LAVA_EXTINGUISH, 1.5F, 0.6F);
	}

	/**
	 * Déferlement : la fumée sort à flots du corps et des bras (qui sont devenus fumée) et roule au sol vers l'extérieur ;
	 * au front, un mur de grosses fumées qui avance.
	 */
	private static void flood(Cast c, MokuConfig cfg, int t) {
		ServerLevel level = c.level;
		ServerPlayer p = c.owner;
		RandomSource r = level.getRandom();
		double R = radius(cfg, t);
		// flots qui sortent du corps : grosses fumées lancées vers l'extérieur, freinées (elles s'entassent en avançant)
		for (int i = 0, m = n(16); i < m; i++) {
			double a = r.nextDouble() * Math.PI * 2.0;
			double s = 0.4 + r.nextDouble() * 0.45;
			Vec3 from = c.center.add(Math.cos(a) * 0.6, 0.4 + r.nextDouble() * 1.3, Math.sin(a) * 0.6);
			MokuFx.velocity(level, ModParticles.MOKU_BILLOW, from, new Vec3(Math.cos(a) * s, 0.01 + r.nextDouble() * 0.05, Math.sin(a) * s), true);
		}
		// les bras grands ouverts se déversent en fumée sur les côtés
		if (p.isAlive() && p.level() == level) {
			for (boolean right : new boolean[] {true, false}) {
				Vec3 sh = GoroFx.shoulder(p, right);
				Vec3 side = GoroFx.bodyRight(p).scale(right ? 1 : -1);
				for (int i = 0; i < 2; i++) {
					Vec3 at = sh.add(side.scale(0.3 + r.nextDouble() * 0.6));
					MokuFx.velocity(level, ModParticles.MOKU_SMOKE, at, side.scale(0.25 + r.nextDouble() * 0.2).add(0, 0.03, 0), true);
				}
			}
		}
		// front du déferlement : mur de fumée qui roule au sol
		for (int i = 0, m = n((int) (R * 2.2)); i < m; i++) {
			double a = r.nextDouble() * Math.PI * 2.0;
			Vec3 at = c.center.add(Math.cos(a) * R, 0.3 + r.nextDouble() * 1.4, Math.sin(a) * R);
			MokuFx.velocity(level, ModParticles.MOKU_BILLOW, at, new Vec3(Math.cos(a) * 0.08, 0.02, Math.sin(a) * 0.08), true);
		}
		if (t % 5 == 0) {
			MokuFx.sound(level, c.center, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 1.4F, 0.4F);
		}
	}

	// ------------------------------------------------------------------ engloutissement

	/**
	 * Mer de fumée : grosses fumées réparties dans le dôme (plus denses au sol), qui tourbillonnent lentement autour du
	 * centre ; la fumée continue de s'échapper du corps du lanceur.
	 */
	private static void sea(Cast c, MokuConfig cfg, int t) {
		ServerLevel level = c.level;
		RandomSource r = level.getRandom();
		double R = radius(cfg, t);
		for (int i = 0, m = n((int) Math.max(5, R * 1.2)); i < m; i++) {
			double a = r.nextDouble() * Math.PI * 2.0;
			double d = R * Math.sqrt(r.nextDouble());
			double y = top(cfg, d) * Math.pow(r.nextDouble(), 1.25);   // plus dense en bas
			Vec3 at = c.center.add(Math.cos(a) * d, 0.2 + y, Math.sin(a) * d);
			double swirl = 0.035 + r.nextDouble() * 0.03;
			MokuFx.velocity(level, ModParticles.MOKU_BILLOW, at, new Vec3(-Math.sin(a) * swirl, 0.004, Math.cos(a) * swirl), true);
		}
		// bord du dôme : fumées qui roulent au sol (la masse garde un contour net)
		if (t >= FLOOD && c.age % 2 == 0) {
			for (int i = 0, m = n((int) (R * 0.9)); i < m; i++) {
				double a = r.nextDouble() * Math.PI * 2.0;
				double d = R * (0.9 + r.nextDouble() * 0.12);
				Vec3 at = c.center.add(Math.cos(a) * d, 0.3 + r.nextDouble() * 1.0, Math.sin(a) * d);
				MokuFx.velocity(level, ModParticles.MOKU_BILLOW, at, new Vec3(-Math.sin(a) * 0.05, 0.01, Math.cos(a) * 0.05), true);
			}
		}
		ServerPlayer p = c.owner;
		if (p.isAlive() && p.level() == level) {
			// bras grands ouverts devenus fumée : ils continuent de se déverser
			if (MokuPose.pose(p) == MokuPose.OUT_RELEASE) {
				for (boolean right : new boolean[] {true, false}) {
					Vec3 side = GoroFx.bodyRight(p).scale(right ? 1 : -1);
					Vec3 at = GoroFx.shoulder(p, right).add(side.scale(0.3 + r.nextDouble() * 0.5));
					MokuFx.velocity(level, ModParticles.MOKU_SMOKE, at, side.scale(0.18 + r.nextDouble() * 0.12).add(0, 0.02, 0), true);
				}
			}
			Vec3 o = p.position().add(0, 1.0, 0);
			for (int i = 0; i < 2; i++) {
				double a = r.nextDouble() * Math.PI * 2.0;
				MokuFx.velocity(level, ModParticles.MOKU_SMOKE, o, new Vec3(Math.cos(a) * 0.22, 0.04 + r.nextDouble() * 0.06, Math.sin(a) * 0.22), true);
			}
		}
		if (c.age % 20 == 10) {
			MokuFx.sound(level, c.center, SoundEvents.BREEZE_IDLE_AIR, 2.0F, 0.5F);
			MokuFx.sound(level, c.center, SoundEvents.FIRE_EXTINGUISH, 1.0F, 0.5F);
		}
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

	/**
	 * Prisonniers : chaque ennemi atteint par la fumée est enfermé dans un cocon de fumée qui tourne autour de lui et le
	 * tient en l'air (HOLD_HEIGHT au-dessus du sol) ; aveuglé, ralenti, étouffé.
	 */
	private static void hold(Cast c, MokuConfig cfg, int t) {
		if (t < 3) {
			return;
		}
		ServerLevel level = c.level;
		RandomSource r = level.getRandom();
		double R = radius(cfg, t);
		for (LivingEntity e : victims(c, R, cfg.whiteOutHeight + HOLD_HEIGHT)) {
			double groundY = c.ground.computeIfAbsent(e.getUUID(), id -> e.getY());
			if (c.age % 10 == 0) {
				e.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 40, 0, false, false, true));
				e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 30, 4, false, false, true));
				MokuAbilities.hurt(level, c.owner, e, c.tickDamage);
			}
			// tenu dans la fumée : immobile, soulevé doucement jusqu'à HOLD_HEIGHT puis maintenu
			double want = groundY + HOLD_HEIGHT * MokuAbilities.resist(e);
			double vy = Math.max(-0.2, Math.min(0.18, (want - e.getY()) * 0.25));
			e.setDeltaMovement(0.0, vy, 0.0);
			e.resetFallDistance();
			MokuAbilities.sync(e);
			if (e instanceof Mob mob) {
				mob.getNavigation().stop();
			}
			// cocon : fumées qui tournent autour du corps
			double w = e.getBbWidth() * 0.6 + 0.55;
			double h = e.getBbHeight();
			for (int i = 0; i < 3; i++) {
				double a = c.age * 0.35 + i * 2.09 + r.nextDouble() * 0.4;
				double y = e.getY() + r.nextDouble() * h;
				Vec3 at = new Vec3(e.getX() + Math.cos(a) * w, y, e.getZ() + Math.sin(a) * w);
				MokuFx.velocity(level, i == 0 ? ModParticles.MOKU_BILLOW : ModParticles.MOKU_SMOKE, at,
						new Vec3(-Math.sin(a) * 0.12, 0.01, Math.cos(a) * 0.12), true);
			}
			if (c.age % 2 == 0) {
				MokuFx.coil(level, e, c.age, 3);
			}
		}
	}

	// ------------------------------------------------------------------ éclatement et dissipation

	/** Éclatement : les cocons explosent vers le ciel et projettent les ennemis ; la fumée monte d'un coup. */
	private static void burst(Cast c, MokuConfig cfg) {
		ServerLevel level = c.level;
		RandomSource r = level.getRandom();
		MokuPose.set(c.owner, MokuPose.OUT_LIFT);
		for (LivingEntity e : victims(c, cfg.whiteOutRadius, cfg.whiteOutHeight + HOLD_HEIGHT + 1.0)) {
			MokuAbilities.hurt(level, c.owner, e, c.liftDamage);
			double k = MokuAbilities.resist(e);
			Vec3 out = e.position().subtract(c.center).multiply(1, 0, 1);
			out = out.lengthSqr() < 1.0E-4 ? Vec3.ZERO : out.normalize().scale(0.25 * k);
			e.setDeltaMovement(out.x, cfg.whiteOutLift * k, out.z);
			MokuAbilities.sync(e);
			Vec3 at = MokuFx.center(e);
			MokuFx.burst(level, at, 16, 0.45, true);
			for (int i = 0; i < 6; i++) {
				double a = r.nextDouble() * Math.PI * 2.0;
				MokuFx.velocity(level, ModParticles.MOKU_BILLOW, at, new Vec3(Math.cos(a) * 0.2, 0.3 + r.nextDouble() * 0.25, Math.sin(a) * 0.2), true);
			}
		}
		// toute la masse monte d'un coup
		for (int i = 0, m = n(40); i < m; i++) {
			double a = r.nextDouble() * Math.PI * 2.0;
			double d = cfg.whiteOutRadius * Math.sqrt(r.nextDouble());
			Vec3 at = c.center.add(Math.cos(a) * d, 0.5 + r.nextDouble() * 2.0, Math.sin(a) * d);
			MokuFx.velocity(level, ModParticles.MOKU_BILLOW, at, new Vec3(Math.cos(a) * 0.08, 0.25 + r.nextDouble() * 0.25, Math.sin(a) * 0.08), true);
		}
		MokuFx.shake(level, c.center, 50, 4, 14);
		MokuFx.sound(level, c.center, SoundEvents.WIND_CHARGE_BURST.value(), 3.0F, 0.5F);
		MokuFx.sound(level, c.center, SoundEvents.FIRE_EXTINGUISH, 2.0F, 0.6F);
		c.ground.clear();
	}

	/** Dissipation : la fumée s'ouvre vers l'extérieur et s'évapore (les grosses fumées restantes s'estompent seules). */
	private static void fade(Cast c, MokuConfig cfg, int t) {
		if (t % 3 != 0) {
			return;
		}
		double r = cfg.whiteOutRadius;
		double spread = r + t * 0.15;
		int count = (int) (r * 2.0 * (1.0 - t / (double) (FADE + 1)));
		MokuFx.circle(c.level, ModParticles.MOKU_SMOKE, c.center.add(0, 0.5, 0), spread, count, 0.03, 0.25, true);
	}

	static void forget(UUID id) {
		CASTS.remove(id);
	}

	static void cleanupAll() {
		CASTS.clear();
	}
}
