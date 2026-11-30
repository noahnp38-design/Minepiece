package minepiece.noah.ability.yami;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.ability.zushi.ZushiDisplay;
import minepiece.noah.particle.ModParticles;
import net.minecraft.core.BlockPos;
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
 * X — Black Hole. Les ténèbres jaillissent des pieds du joueur et s'étendent au sol en un disque d'un noir absolu
 * (modèle 3D plat animé « yami_pool », plus particules) : les créatures qui s'y trouvent s'enlisent (très ralenties),
 * sont aspirées vers le centre et rongées par les ténèbres ; les projectiles qui y entrent sont avalés. Tout ce qui est
 * englouti remplit la réserve que Liberation relâchera. Le disque reste où il a été lancé, puis se referme.
 * Le terrain n'est jamais modifié.
 */
final class BlackHole {
	private static final Map<UUID, Hole> HOLES = new HashMap<>();
	/** Le modèle « yami_pool » fait 3 blocs de diamètre à l'échelle 1. */
	private static final double MODEL_DIAMETER = 3.0;
	/** Durée de fermeture (ticks). */
	private static final int CLOSE = 10;

	private BlackHole() {}

	private static final class Hole {
		final ServerPlayer owner;
		final ServerLevel level;
		final Vec3 center;
		final float tickDamage;
		ZushiDisplay pool;
		int age;
		int closing = -1;
		float spin;

		Hole(ServerPlayer owner, ServerLevel level, Vec3 center, float tickDamage) {
			this.owner = owner;
			this.level = level;
			this.center = center;
			this.tickDamage = tickDamage;
		}
	}

	static boolean cast(ServerPlayer p, ServerLevel level) {
		if (HOLES.containsKey(p.getUUID())) {
			return false;
		}
		Vec3 c = ground(level, p.position());
		Hole h = new Hole(p, level, c, YamiAbilities.damage(p, YamiConfig.get().blackHoleTickDamage));
		h.pool = ZushiDisplay.create(level, "yami_pool", c.add(0, 0.04, 0), 0.0F, 0.0F, 0.05, 0.0, 1, 2.0F, true);
		HOLES.put(p.getUUID(), h);
		YamiFx.sound(level, c, SoundEvents.SCULK_CATALYST_BLOOM, 1.4F, 0.5F);
		YamiFx.sound(level, c, SoundEvents.WARDEN_HEARTBEAT, 1.2F, 0.7F);
		YamiFx.shake(level, c, 14, 2, 10);
		YamiFx.darkFlat(level, c.add(0, 0.2, 0), 18, 0.6, 0.1, 0.05, true);
		return true;
	}

	/** Sol sous le joueur (jusqu'à 6 blocs plus bas) : le disque s'y étale. */
	private static Vec3 ground(ServerLevel level, Vec3 pos) {
		BlockPos bp = BlockPos.containing(pos.x, pos.y + 0.2, pos.z);
		for (int i = 0; i < 7; i++) {
			BlockPos below = bp.below(i + 1);
			if (!level.getBlockState(below).getCollisionShape(level, below).isEmpty()) {
				double top = below.getY() + level.getBlockState(below).getCollisionShape(level, below).max(net.minecraft.core.Direction.Axis.Y);
				return new Vec3(pos.x, top, pos.z);
			}
		}
		return pos;
	}

	static void tick() {
		if (HOLES.isEmpty()) {
			return;
		}
		YamiConfig cfg = YamiConfig.get();
		// copie : un joueur qui meurt pendant la boucle (épines...) est oublié sans casser l'itération
		for (Hole h : List.copyOf(HOLES.values())) {
			if (HOLES.get(h.owner.getUUID()) != h) {
				continue;
			}
			h.age++;
			YamiFx.caster(h.owner);
			try {
				if (h.closing < 0 && (h.age >= cfg.blackHoleTicks || !YamiAbilities.active(h.owner, h.level))) {
					h.closing = 0;
					if (h.pool != null) {
						h.pool.setTransform(0, 1, 0, h.spin, 0.02, 0.0, CLOSE);
					}
					YamiFx.sound(h.level, h.center, SoundEvents.SCULK_CATALYST_BREAK, 1.2F, 0.6F);
				}
				if (h.closing >= 0) {
					if (++h.closing >= CLOSE) {
						if (h.pool != null) {
							h.pool.remove();
						}
						HOLES.remove(h.owner.getUUID(), h);
					}
					continue;
				}
				double grow = Math.min(1.0, h.age / (double) cfg.blackHoleGrowTicks);
				double r = cfg.blackHoleRadius * (1.0 - (1.0 - grow) * (1.0 - grow));
				// le disque grandit puis tourne lentement sur lui-même
				if (h.pool != null && (h.age <= cfg.blackHoleGrowTicks || h.age % 10 == 0)) {
					h.spin = (h.spin + 12.0F) % 360.0F;
					int ticks = h.age <= cfg.blackHoleGrowTicks ? 2 : 10;
					double target = cfg.blackHoleRadius * (1.0 - Math.pow(1.0 - Math.min(1.0, (h.age + ticks) / (double) cfg.blackHoleGrowTicks), 2));
					h.pool.setTransform(0, 1, 0, h.spin, Math.max(0.05, target * 2.0 / MODEL_DIAMETER), 0.0, ticks);
				}
				visuals(h, r);
				engulf(h, r, cfg);
				YamiAura.keep(h.owner, 20);
			} finally {
				YamiFx.caster(null);
			}
		}
	}

	private static void visuals(Hole h, double r) {
		RandomSource rnd = h.level.getRandom();
		ServerLevel level = h.level;
		// ténèbres qui bouillonnent à la surface du disque
		for (int i = 0; i < 3; i++) {
			double a = rnd.nextDouble() * Math.PI * 2.0, d = Math.sqrt(rnd.nextDouble()) * r;
			Vec3 at = h.center.add(Math.cos(a) * d, 0.1, Math.sin(a) * d);
			YamiFx.velocity(level, ModParticles.YAMI_DARK, at, new Vec3(0, 0.01 + rnd.nextDouble() * 0.02, 0), true);
		}
		// bord : volutes qui montent et se recourbent vers le centre
		if (h.age % 2 == 0) {
			YamiFx.circle(level, ModParticles.YAMI_DARK, h.center.add(0, 0.12, 0), r, 6, 0.05, -0.04, true);
		}
		if (h.age % 3 == 0) {
			YamiFx.circle(level, ModParticles.YAMI_SPARK, h.center.add(0, 0.08, 0), r * 0.97, 4, 0.02, -0.02, true);
		}
		// centre : tourbillon qui aspire
		if (h.age % 2 == 0) {
			YamiFx.vortex(level, h.center.add(0, 0.25, 0), Math.min(2.5, r * 0.4), 0.2, 3, h.age * 0.3, true);
		}
		if (h.age % 20 == 0) {
			YamiFx.sound(level, h.center, SoundEvents.WARDEN_HEARTBEAT, 0.9F, 0.6F);
		}
	}

	/** Créatures et projectiles engloutis par les ténèbres. */
	private static void engulf(Hole h, double r, YamiConfig cfg) {
		AABB box = new AABB(h.center.x - r, h.center.y - 1.0, h.center.z - r, h.center.x + r, h.center.y + 2.5, h.center.z + r);
		double r2 = r * r;
		boolean damageTick = h.age % 10 == 0;
		for (LivingEntity e : YamiAbilities.targets(h.owner, h.level, box)) {
			double dx = h.center.x - e.getX(), dz = h.center.z - e.getZ();
			double d2 = dx * dx + dz * dz;
			if (d2 > r2 || e.getY() > h.center.y + 2.0) {
				continue;
			}
			double d = Math.sqrt(d2);
			// s'enlise : très ralenti, aspiré vers le centre, impossible de sauter hors des ténèbres
			Vec3 v = e.getDeltaMovement();
			Vec3 pull = d < 0.4 ? Vec3.ZERO : new Vec3(dx / d, 0, dz / d).scale(cfg.blackHolePull * (0.35 + 0.65 * d / Math.max(0.1, r)) * YamiAbilities.resist(e));
			e.setDeltaMovement(v.x * 0.45 + pull.x, Math.min(v.y, 0.0) - 0.04, v.z * 0.45 + pull.z);
			YamiAbilities.sync(e);
			e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 15, 3, false, false, true));
			if (h.age % 4 == 0) {
				YamiFx.darkFlat(h.level, e.position().add(0, 0.25, 0), 2, e.getBbWidth() * 0.5, 0.15, 0.01, false);
			}
			if (damageTick) {
				YamiAbilities.hurt(h.level, h.owner, e, h.tickDamage);
				YamiAbilities.addStock(h.owner, 0.25);
				if (!e.isAlive()) {
					// englouti par les ténèbres
					YamiAbilities.addStock(h.owner, 2.0);
					YamiFx.dark(h.level, YamiAbilities.center(e), 14, 0.4, 0.04, false);
					YamiFx.sound(h.level, e.position(), SoundEvents.SCULK_CATALYST_HIT, 1.0F, 0.6F);
				}
			}
		}
		if (cfg.blackHoleSwallowProjectiles) {
			AABB tall = box.expandTowards(0, 2.0, 0);
			int n = YamiAbilities.swallowProjectiles(h.owner, h.level, tall, pos -> {
				double dx = pos.x - h.center.x, dz = pos.z - h.center.z;
				return dx * dx + dz * dz <= r2;
			});
			if (n > 0) {
				YamiAbilities.addStock(h.owner, n);
				YamiFx.sound(h.level, h.center, SoundEvents.CHORUS_FRUIT_TELEPORT, 0.6F, 0.5F);
			}
		}
	}

	static void forget(UUID id) {
		Hole h = HOLES.remove(id);
		if (h != null && h.pool != null) {
			h.pool.remove();
		}
	}

	static void cleanupAll() {
		for (Hole h : HOLES.values()) {
			if (h.pool != null) {
				h.pool.remove();
			}
		}
		HOLES.clear();
	}
}
