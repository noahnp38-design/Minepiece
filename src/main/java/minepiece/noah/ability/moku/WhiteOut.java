package minepiece.noah.ability.moku;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.ability.zushi.ZushiFx;
import net.minecraft.core.particles.ParticleTypes;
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
 * V — White Out (ultime). Le joueur libère une masse de fumée qui s'étend autour de lui jusqu'à former un nuage géant
 * (whiteOutRadius), fixé à l'endroit du lancement. Dedans, les ennemis sont aveuglés, ralentis, étouffés et entraînés
 * dans le tourbillon ; à la fin, la fumée les soulève d'un coup puis se dissipe.
 *  0  -> EXPAND           : le nuage s'étend ;
 *  EXPAND -> lift         : engloutissement (whiteOutTicks) ;
 *  lift                   : soulèvement final ;
 *  lift -> lift + FADE    : dissipation.
 */
final class WhiteOut {
	private static final Map<UUID, Cast> CASTS = new HashMap<>();
	private static final int EXPAND = 20;
	private static final int FADE = 30;

	private WhiteOut() {}

	private static final class Cast {
		final ServerPlayer owner;
		final ServerLevel level;
		final Vec3 center;
		final float tickDamage;
		final float liftDamage;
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
		Vec3 c = p.position();
		CASTS.put(p.getUUID(), new Cast(p, level, c));
		MokuFx.puffFar(level, ParticleTypes.CLOUD, c.add(0, 1.0, 0), 40, 0.6, 0.8, 0.12);
		MokuFx.sound(level, c, SoundEvents.BREEZE_CHARGE, 2.0F, 0.5F);
		MokuFx.sound(level, c, SoundEvents.FIRE_EXTINGUISH, 2.5F, 0.5F);
		MokuFx.sound(level, c, SoundEvents.LAVA_EXTINGUISH, 1.5F, 0.6F);
		return true;
	}

	static void tick() {
		if (CASTS.isEmpty()) {
			return;
		}
		MokuConfig cfg = MokuConfig.get();
		int lift = EXPAND + cfg.whiteOutTicks;
		for (Iterator<Cast> it = CASTS.values().iterator(); it.hasNext();) {
			Cast c = it.next();
			c.age++;
			boolean ownerOk = MokuAbilities.active(c.owner, c.level);
			if (!ownerOk && c.age < lift) {
				c.age = lift + 1;   // le lanceur est tombé : la fumée se dissipe sans soulever personne
			}
			double r = radius(c, cfg);
			if (c.age < lift) {
				engulf(c, cfg, r);
			} else if (c.age == lift) {
				liftAll(c, cfg, r);
			} else if (c.age <= lift + FADE) {
				fade(c, cfg, r, c.age - lift);
			} else {
				it.remove();
			}
		}
	}

	/** Rayon actuel du nuage (expansion rapide qui ralentit, puis rayon plein). */
	private static double radius(Cast c, MokuConfig cfg) {
		if (c.age >= EXPAND) {
			return cfg.whiteOutRadius;
		}
		double t = c.age / (double) EXPAND;
		return Math.max(1.5, cfg.whiteOutRadius * (1.0 - (1.0 - t) * (1.0 - t)));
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
		// mur de fumée qui avance (expansion), puis bord du nuage qui roule ; le haut se referme en dôme
		if (c.age < EXPAND || c.age % 3 == 0) {
			int n = (int) (r * 4.0);
			double out = c.age < EXPAND ? 0.06 : 0.01;
			for (double y : new double[] {0.3, h * 0.35, h * 0.7}) {
				ZushiFx.circle(level, ParticleTypes.CLOUD, c.center.add(0, y, 0), r, n, 0.01, out, true);
			}
			ZushiFx.circle(level, ParticleTypes.CLOUD, c.center.add(0, h * 0.95, 0), r * 0.65, (int) (r * 2.6), 0.0, out * 0.5, true);
			ZushiFx.circle(level, ParticleTypes.CLOUD, c.center.add(0, h * 1.1, 0), r * 0.3, (int) (r * 1.2), 0.0, 0.0, true);
		}
		// remplissage : fumée épaisse qui flotte dans tout le volume (en dôme : moins haut vers le bord)
		for (int i = 0, n = ZushiFx.n((int) Math.max(4, r * 1.4)); i < n; i++) {
			double a = rnd.nextDouble() * Math.PI * 2.0;
			double d = r * Math.sqrt(rnd.nextDouble());
			double top = h * Math.sqrt(Math.max(0.15, 1.0 - (d / r) * (d / r)));
			Vec3 q = c.center.add(Math.cos(a) * d, rnd.nextDouble() * top, Math.sin(a) * d);
			ZushiFx.velocity(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, q,
					new Vec3((rnd.nextDouble() - 0.5) * 0.02, 0.006, (rnd.nextDouble() - 0.5) * 0.02), true);
		}
		for (int i = 0, n = ZushiFx.n((int) Math.max(4, r * 1.6)); i < n; i++) {
			double a = rnd.nextDouble() * Math.PI * 2.0;
			double d = r * Math.sqrt(rnd.nextDouble());
			double top = h * Math.sqrt(Math.max(0.15, 1.0 - (d / r) * (d / r)));
			Vec3 q = c.center.add(Math.cos(a) * d, rnd.nextDouble() * top, Math.sin(a) * d);
			ZushiFx.far(level, ParticleTypes.CLOUD, q.x, q.y, q.z, 1, 0.3, 0.3, 0.3, 0.01);
		}
		// la fumée jaillit du corps du lanceur
		if (c.owner.isAlive() && c.owner.level() == level) {
			Vec3 o = c.owner.position().add(0, 1.0, 0);
			for (int i = 0; i < 3; i++) {
				double a = rnd.nextDouble() * Math.PI * 2.0;
				ZushiFx.velocity(level, ParticleTypes.CLOUD, o, new Vec3(Math.cos(a) * 0.3, 0.05 + rnd.nextDouble() * 0.1, Math.sin(a) * 0.3), true);
			}
			MokuFx.puff(level, ParticleTypes.WHITE_SMOKE, o, 4, 0.35, 0.02);
		}
		if (c.age % 20 == 10) {
			MokuFx.sound(level, c.center, SoundEvents.BREEZE_IDLE_AIR, 2.0F, 0.5F);
			MokuFx.sound(level, c.center, SoundEvents.FIRE_EXTINGUISH, 1.0F, 0.5F);
		}
		if (c.age < 4) {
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

	/** Soulèvement final : la fumée projette tous les ennemis du nuage vers le ciel. */
	private static void liftAll(Cast c, MokuConfig cfg, double r) {
		ServerLevel level = c.level;
		for (LivingEntity e : victims(c, r, cfg.whiteOutHeight)) {
			MokuAbilities.hurt(level, c.owner, e, c.liftDamage);
			double k = MokuAbilities.resist(e);
			Vec3 out = e.position().subtract(c.center).multiply(1, 0, 1);
			out = out.lengthSqr() < 1.0E-4 ? Vec3.ZERO : out.normalize().scale(0.25 * k);
			e.setDeltaMovement(out.x, cfg.whiteOutLift * k, out.z);
			MokuAbilities.sync(e);
			Vec3 at = e.position();
			ZushiFx.far(level, ParticleTypes.CLOUD, at.x, at.y + 0.5, at.z, 12, 0.3, 1.2, 0.3, 0.05);
			MokuFx.puff(level, ParticleTypes.POOF, MokuFx.center(e), 8, 0.3, 0.05);
		}
		MokuFx.puffFar(level, ParticleTypes.CLOUD, c.center.add(0, 1.0, 0), 50, r * 0.4, 1.5, 0.15);
		MokuFx.sound(level, c.center, SoundEvents.WIND_CHARGE_BURST.value(), 3.0F, 0.5F);
		MokuFx.sound(level, c.center, SoundEvents.FIRE_EXTINGUISH, 2.0F, 0.6F);
	}

	/** Dissipation : le nuage s'ouvre et s'évapore vers l'extérieur. */
	private static void fade(Cast c, MokuConfig cfg, double r, int t) {
		if (t % 3 != 0) {
			return;
		}
		double spread = r + t * 0.15;
		int n = (int) (r * 3.0 * (1.0 - t / (double) (FADE + 1)));
		for (double y : new double[] {0.4, cfg.whiteOutHeight * 0.5}) {
			ZushiFx.circle(c.level, ParticleTypes.POOF, c.center.add(0, y, 0), spread, n, 0.02, 0.3, true);
		}
	}

	static void forget(UUID id) {
		CASTS.remove(id);
	}

	static void cleanupAll() {
		CASTS.clear();
	}
}
