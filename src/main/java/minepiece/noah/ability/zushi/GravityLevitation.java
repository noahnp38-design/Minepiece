package minepiece.noah.ability.zushi;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.particle.ModParticles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Attaque 3 (C) : Lévitation gravitationnelle (centrée sur le lanceur).
 *
 * - un cercle violet (fx/zushi_ring) s'ouvre au sol, la gravité s'inverse dans toute la zone ;
 * - SOULÈVEMENT : les créatures décollent lentement jusqu'à levitateHeight blocs, et des morceaux du sol (copies
 *   visuelles des vrais blocs, rien n'est retiré du terrain) se détachent et montent avec elles ;
 * - SUSPENSION : tout flotte, impuissant, tournoie doucement, entouré d'étincelles gravitationnelles ;
 * - ÉCRASEMENT : la gravité revient d'un coup, multipliée : tout est projeté au sol. À chaque impact : dégâts,
 *   onde de choc (fx/zushi_shock), poussière et éclats ; secousse de caméra des joueurs proches.
 * Le lanceur n'est jamais touché. La recharge démarre au lancement.
 */
final class GravityLevitation {
	/** Durée du soulèvement (ticks). */
	private static final int LIFT_TICKS = 26;
	/** La gravité revient au bout de ... (ticks depuis le lancement). */
	private static final int SLAM_AT = 26 + 44;
	/** Fin de l'attaque si une cible n'a toujours pas touché le sol (ticks après l'écrasement). */
	private static final int SLAM_MAX = 30;
	private static final int RING_GROW = 12;

	private static final List<Field> ACTIVE = new ArrayList<>();

	private GravityLevitation() {}

	/** Créature prise dans le champ. */
	private static final class Target {
		final LivingEntity entity;
		final double hoverY;
		final double phase;
		boolean landed;

		Target(LivingEntity entity, double hoverY, double phase) {
			this.entity = entity;
			this.hoverY = hoverY;
			this.phase = phase;
		}
	}

	/** Morceau de sol soulevé (copie visuelle d'un vrai bloc). */
	private static final class Chunk {
		final ZushiDisplay display;
		final BlockState state;
		Vec3 pos;
		final double hoverY;
		final float spin;
		float yaw;
		float pitch;
		double vy;
		boolean landed;

		Chunk(ZushiDisplay display, BlockState state, Vec3 pos, double hoverY, float spin) {
			this.display = display;
			this.state = state;
			this.pos = pos;
			this.hoverY = hoverY;
			this.spin = spin;
		}
	}

	private static final class Field {
		final ServerLevel level;
		final UUID owner;
		final Vec3 center;
		final double radius;
		final ZushiDisplay ring;
		final Map<UUID, Target> targets = new HashMap<>();
		final List<Chunk> chunks = new ArrayList<>();
		int age;

		Field(ServerLevel level, ServerPlayer player, double radius) {
			this.level = level;
			this.owner = player.getUUID();
			this.center = player.position();
			this.radius = radius;
			this.ring = ZushiDisplay.create(level, "zushi_ring", center.add(0, 0.06, 0), 0.0F, 0.0F, 0.05, 0.0, 1, 2.0F, true);
		}
	}

	static boolean cast(ServerPlayer player, ServerLevel level) {
		ZushiConfig cfg = ZushiConfig.get();
		Field f = new Field(level, player, cfg.levitateRadius);
		ACTIVE.add(f);
		level.playSound(null, player.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.4F, 1.4F);
		level.playSound(null, player.blockPosition(), SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.PLAYERS, 1.2F, 1.6F);
		ZushiFx.circle(level, ModParticles.GRAVITY_SPARK, f.center.add(0, 0.2, 0), 1.0, 24, 0.3, 0.5, false);
		tearGround(f, cfg);
		return true;
	}

	/** Des morceaux du sol se détachent tout autour (copies des vrais blocs de surface). */
	private static void tearGround(Field f, ZushiConfig cfg) {
		ServerLevel level = f.level;
		RandomSource r = level.getRandom();
		int n = cfg.levitateChunks;
		for (int i = 0; i < n * 3 && f.chunks.size() < n; i++) {
			double a = r.nextDouble() * Math.PI * 2;
			double d = 2.5 + Math.sqrt(r.nextDouble()) * (f.radius - 2.5);
			int x = (int) Math.floor(f.center.x + Math.cos(a) * d);
			int z = (int) Math.floor(f.center.z + Math.sin(a) * d);
			int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
			if (Math.abs(top - f.center.y) > 8) {
				continue;
			}
			BlockPos bp = new BlockPos(x, top, z);
			BlockState st = level.getBlockState(bp);
			if (st.isAir() || !st.isSolid() || st.hasBlockEntity()) {
				continue;
			}
			double scale = 0.55 + r.nextDouble() * 0.5;
			Vec3 from = new Vec3(x + 0.5, top + 0.6, z + 0.5);
			ZushiDisplay disp = ZushiDisplay.createBlock(level, NbtUtils.writeBlockState(st).toString(), from, scale, 2.5F);
			if (!disp.isActive()) {
				break;
			}
			double hover = f.center.y + cfg.levitateHeight * (0.45 + r.nextDouble() * 0.9);
			Chunk c = new Chunk(disp, st, from, hover, (r.nextFloat() - 0.5F) * 10.0F);
			c.yaw = r.nextFloat() * 360.0F;
			f.chunks.add(c);
			ZushiFx.crumble(level, bp, st, 5);
		}
	}

	static void tick() {
		for (Iterator<Field> it = ACTIVE.iterator(); it.hasNext();) {
			Field f = it.next();
			if (!tick(f)) {
				end(f);
				it.remove();
			}
		}
	}

	private static void end(Field f) {
		f.ring.remove();
		for (Chunk c : f.chunks) {
			c.display.remove();
		}
		for (Target t : f.targets.values()) {
			t.entity.setNoGravity(false);
		}
	}

	private static boolean tick(Field f) {
		ZushiConfig cfg = ZushiConfig.get();
		f.age++;
		ServerLevel level = f.level;
		RandomSource r = level.getRandom();
		double ringScale = f.radius / 1.5;
		boolean slam = f.age >= SLAM_AT;
		int slamAge = f.age - SLAM_AT;

		// ---- cercle au sol : s'ouvre, tourne lentement à l'envers (la gravité s'inverse), se referme à l'écrasement
		if (f.age == 1) {
			f.ring.setTransform(0, 1, 0, 0, ringScale, 0.0, RING_GROW);
		} else if (!slam && f.age % 10 == 0) {
			f.ring.setTransform(0, 1, 0, -f.age * 3.0, ringScale * (1.0 + 0.04 * Math.sin(f.age * 0.3)), 0.0, 10);
		} else if (slamAge == 0) {
			f.ring.setTransform(0, 1, 0, 0, ringScale * 1.25, 0.0, 4);
		} else if (slamAge == 6) {
			f.ring.scaleTo(0.05, 0.0, 10);
		}

		// ---- particules qui MONTENT dans la zone (gravité inversée)
		if (!slam) {
			for (int i = 0; i < ZushiFx.n(5); i++) {
				double a = r.nextDouble() * Math.PI * 2;
				double d = Math.sqrt(r.nextDouble()) * f.radius;
				ZushiFx.velocity(level, ModParticles.GRAVITY_SPARK, new Vec3(f.center.x + Math.cos(a) * d,
						f.center.y + 0.2 + r.nextDouble() * 2, f.center.z + Math.sin(a) * d), new Vec3(0, 0.25 + r.nextDouble() * 0.2, 0), false);
			}
			if (f.age % 3 == 0) {
				ZushiFx.circle(level, ModParticles.GRAVITY_DUST, f.center.add(0, 0.15, 0), f.radius * (0.4 + 0.6 * r.nextDouble()), 14, 0.08, 0.0, false);
			}
			if (f.age % 20 == 5) {
				level.playSound(null, BlockPos.containing(f.center), SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, 1.6F, 1.8F);
			}
		}

		// ---- nouvelles cibles : tout ce qui entre dans la zone avant l'écrasement est happé
		if (!slam) {
			AABB box = new AABB(f.center.x - f.radius, f.center.y - 4, f.center.z - f.radius,
					f.center.x + f.radius, f.center.y + cfg.levitateHeight + 6, f.center.z + f.radius);
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box,
					e -> e.isAlive() && !e.isSpectator() && !e.getUUID().equals(f.owner))) {
				if (f.targets.containsKey(e.getUUID()) || (e instanceof Player p && p.isCreative())) {
					continue;
				}
				double dx = e.getX() - f.center.x, dz = e.getZ() - f.center.z;
				if (dx * dx + dz * dz > f.radius * f.radius) {
					continue;
				}
				double hover = Math.max(e.getY(), f.center.y) + cfg.levitateHeight * (0.8 + r.nextDouble() * 0.4);
				f.targets.put(e.getUUID(), new Target(e, hover, r.nextDouble() * Math.PI * 2));
				if (e instanceof Player p && p.isFallFlying()) {
					p.stopFallFlying();
				}
				ZushiFx.crumble(level, e.blockPosition().below(), level.getBlockState(e.blockPosition().below()), 8);
			}
		}

		// ---- créatures : soulevées, maintenues en l'air, puis écrasées
		ServerPlayer owner = level.getServer().getPlayerList().getPlayer(f.owner);
		DamageSource src = owner != null ? level.damageSources().playerAttack(owner) : level.damageSources().generic();
		boolean anyFalling = false;
		for (Iterator<Target> it = f.targets.values().iterator(); it.hasNext();) {
			Target t = it.next();
			LivingEntity e = t.entity;
			if (!e.isAlive() || e.isRemoved() || e.level() != level) {
				e.setNoGravity(false);
				it.remove();
				continue;
			}
			if (t.landed) {
				continue;
			}
			Vec3 v = e.getDeltaMovement();
			if (!slam) {
				// montée douce vers l'altitude de suspension, puis léger balancement ; aucun contrôle horizontal
				double bob = Math.sin(f.age * 0.18 + t.phase) * 0.35;
				double dy = t.hoverY + bob - e.getY();
				double vy = Math.max(-0.25, Math.min(0.42, dy * 0.16));
				e.setNoGravity(true);
				e.setDeltaMovement(v.x * 0.35, vy, v.z * 0.35);
				e.setYRot(e.getYRot() + 4.0F);
				e.resetFallDistance();
				if (f.age % 3 == 0) {
					ZushiFx.circle(level, ModParticles.GRAVITY_SPARK, e.position().add(0, -0.2, 0), e.getBbWidth() * 0.8 + 0.4, 8, 0.12, 0.0, false);
				}
				if (f.age % 5 == 0) {
					ZushiFx.send(level, ModParticles.GRAVITY_DUST, e.getX(), e.getY() + e.getBbHeight() * 0.5, e.getZ(), 2,
							e.getBbWidth() * 0.5, e.getBbHeight() * 0.4, e.getBbWidth() * 0.5, 0.01);
				}
			} else {
				// gravité multipliée : chute brutale
				anyFalling = true;
				e.setNoGravity(false);
				e.setDeltaMovement(v.x * 0.2, Math.min(v.y, -3.2), v.z * 0.2);
				if (slamAge % 2 == 0) {
					ZushiFx.send(level, ModParticles.GRAVITY_SPARK, e.getX(), e.getY() + e.getBbHeight() + 0.3, e.getZ(), 3, 0.25, 0.4, 0.25, 0.0);
				}
				int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, e.getBlockX(), e.getBlockZ());
				if (slamAge > 0 && (e.onGround() || e.getY() - ground < 0.6 || slamAge >= SLAM_MAX)) {
					t.landed = true;
					impact(f, e, src, cfg);
				} else {
					e.resetFallDistance();
				}
			}
			e.needsSync = true;
		}

		// ---- morceaux de sol : montent, flottent en tournoyant, puis retombent et se brisent
		for (Chunk c : f.chunks) {
			if (c.landed) {
				continue;
			}
			if (!slam) {
				double dy = c.hoverY + Math.sin(f.age * 0.15 + c.spin) * 0.3 - c.pos.y;
				c.vy = Math.max(-0.2, Math.min(0.38, dy * 0.12));
				c.pitch += c.spin * 0.6F;
			} else {
				anyFalling = true;
				c.vy = Math.max(-3.0, c.vy - 0.6);
				c.pitch += c.spin * 2.0F;
			}
			c.yaw += c.spin;
			Vec3 next = c.pos.add(0, c.vy, 0);
			BlockPos bp = BlockPos.containing(next);
			if (slam && (level.getBlockState(bp).isSolid() || slamAge >= SLAM_MAX)) {
				c.landed = true;
				ZushiFx.send(level, new BlockParticleOption(ParticleTypes.BLOCK, c.state), c.pos.x, c.pos.y, c.pos.z, 14, 0.35, 0.2, 0.35, 0.2);
				ZushiFx.send(level, ModParticles.ROCK_CHIP, c.pos.x, c.pos.y, c.pos.z, 6, 0.3, 0.2, 0.3, 0.15);
				ZushiFx.send(level, ModParticles.GRAVITY_DUST, c.pos.x, c.pos.y + 0.2, c.pos.z, 4, 0.5, 0.2, 0.5, 0.03);
				c.display.remove();
				continue;
			}
			c.pos = next;
			c.display.move(c.pos, c.yaw, c.pitch);
			if (!slam && f.age % 6 == 0) {
				ZushiFx.send(level, ModParticles.GRAVITY_SPARK, c.pos.x, c.pos.y - 0.4, c.pos.z, 1, 0.15, 0.05, 0.15, 0.0);
			}
		}

		// ---- instant de l'écrasement : flash d'énergie, son lourd, onde descendante, secousse
		if (slamAge == 0) {
			level.playSound(null, BlockPos.containing(f.center), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 1.6F, 0.6F);
			level.playSound(null, BlockPos.containing(f.center), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.4F, 0.5F);
			ZushiDisplay w = ZushiDisplay.create(level, "zushi_wave", f.center.add(0, cfg.levitateHeight + 6, 0), 0.0F, 0.0F,
					ringScale * 0.6, 0.0, 6, 2.0F, true);
			Timed t = new Timed(w, 9);
			t.moveTo = f.center.add(0, 0.3, 0);
			t.scaleTo = ringScale * 1.05;
			WAVES.add(t);
			ZushiFx.circle(level, ModParticles.GRAVITY_SPARK, f.center.add(0, cfg.levitateHeight, 0), f.radius * 0.8, 40, -1.2, 0.0, true);
		}
		if (slamAge == 4) {
			ZushiFx.shake(level, f.center, f.radius + 16, 3, 10);
			level.playSound(null, BlockPos.containing(f.center), SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 2.0F, 0.5F);
			level.playSound(null, BlockPos.containing(f.center), SoundEvents.DEEPSLATE_BREAK, SoundSource.BLOCKS, 2.0F, 0.6F);
			ZushiFx.circle(level, ModParticles.GRAVITY_DUST, f.center.add(0, 0.25, 0), f.radius * 0.9, 50, 0.05, 0.25, true);
		}

		return !(slam && (slamAge >= SLAM_MAX || (!anyFalling && slamAge > 12)));
	}

	/** Une créature heurte le sol : dégâts, onde de choc, poussière et éclats du vrai bloc. */
	private static void impact(Field f, LivingEntity e, DamageSource src, ZushiConfig cfg) {
		ServerLevel level = f.level;
		e.setNoGravity(false);
		e.resetFallDistance();
		e.hurtServer(level, src, (float) (cfg.levitateDamage * cfg.damageMultiplier));
		Vec3 at = new Vec3(e.getX(), Math.floor(e.getY()) + 0.05, e.getZ());
		double size = Math.max(1.2, e.getBbWidth() * 2.2);
		ZushiDisplay shock = ZushiDisplay.create(level, "zushi_shock", at.add(0, 0.2, 0), 0.0F, 0.0F, 0.2, 0.0, 1, 3.0F, true);
		Timed t = new Timed(shock, 10);
		t.scaleTo = size;
		WAVES.add(t);
		BlockPos below = BlockPos.containing(at).below();
		ZushiFx.crumble(level, below, level.getBlockState(below), 18);
		ZushiFx.send(level, ModParticles.GRAVITY_DUST, at.x, at.y + 0.2, at.z, 10, size * 0.5, 0.15, size * 0.5, 0.06);
		ZushiFx.circle(level, ModParticles.GRAVITY_SPARK, at.add(0, 0.2, 0), size * 0.8, 14, 0.15, 0.3, false);
		level.playSound(null, BlockPos.containing(at), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.8F, 0.5F);
	}

	// ---- modèles temporaires (ondes) supprimés après quelques ticks
	private static final class Timed {
		final ZushiDisplay display;
		final int life;
		int age;
		Vec3 moveTo;
		double scaleTo;

		Timed(ZushiDisplay display, int life) {
			this.display = display;
			this.life = life;
		}
	}

	private static final List<Timed> WAVES = new ArrayList<>();

	static void tickWaves() {
		for (Iterator<Timed> it = WAVES.iterator(); it.hasNext();) {
			Timed t = it.next();
			t.age++;
			if (t.age == 1) {
				// animé au tick suivant l'apparition (le client a reçu la position de départ)
				if (t.moveTo != null) {
					t.display.move(t.moveTo, 0.0F, 0.0F);
				}
				if (t.scaleTo > 0) {
					t.display.scaleTo(t.scaleTo, 0.0, Math.max(1, t.life - 2));
				}
			}
			if (t.age >= t.life || !t.display.isActive()) {
				t.display.remove();
				it.remove();
			}
		}
	}

	static void forget(UUID owner) {
		// le champ est une zone : il se termine tout seul même si le lanceur part
	}

	static void cleanupAll() {
		for (Field f : ACTIVE) {
			end(f);
		}
		ACTIVE.clear();
		for (Timed t : WAVES) {
			t.display.remove();
		}
		WAVES.clear();
	}
}
