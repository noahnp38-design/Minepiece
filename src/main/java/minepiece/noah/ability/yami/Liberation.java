package minepiece.noah.ability.yami;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.ability.goro.GoroPose;
import minepiece.noah.ability.zushi.ZushiDisplay;
import minepiece.noah.particle.ModParticles;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * C — Liberation. Les ténèbres s'ouvrent devant le joueur et relâchent d'un coup tout ce qu'elles ont englouti : une
 * rafale de débris (copies visuelles de vrais blocs : pierre, briques, planches, terre...) projetés dans la direction
 * visée. Chaque débris blesse la première créature qu'il touche et se brise contre les murs.
 * Le nombre de débris = liberationBaseDebris + réserve des ténèbres (remplie par Black Hole, Kurouzu, Black World...),
 * puis la réserve est vidée. Aucun bloc n'est posé ni détruit.
 */
final class Liberation {
	private static final Map<UUID, Volley> VOLLEYS = new HashMap<>();
	private static final List<Debris> DEBRIS = new ArrayList<>();
	/** Ce que les ténèbres avaient englouti (copies visuelles seulement). */
	private static final BlockState[] SWALLOWED = {
			Blocks.COBBLESTONE.defaultBlockState(), Blocks.STONE.defaultBlockState(), Blocks.STONE_BRICKS.defaultBlockState(),
			Blocks.CRACKED_STONE_BRICKS.defaultBlockState(), Blocks.DIRT.defaultBlockState(), Blocks.OAK_PLANKS.defaultBlockState(),
			Blocks.SPRUCE_PLANKS.defaultBlockState(), Blocks.GRAVEL.defaultBlockState(), Blocks.DEEPSLATE.defaultBlockState(),
			Blocks.MOSSY_COBBLESTONE.defaultBlockState(), Blocks.BRICKS.defaultBlockState(), Blocks.ANDESITE.defaultBlockState(),
			Blocks.OAK_LOG.defaultBlockState(), Blocks.BLACKSTONE.defaultBlockState()};

	private Liberation() {}

	private static final class Volley {
		final ServerPlayer owner;
		final ServerLevel level;
		final int total;
		final float damage;
		int spawned;
		int age;

		Volley(ServerPlayer owner, ServerLevel level, int total, float damage) {
			this.owner = owner;
			this.level = level;
			this.total = total;
			this.damage = damage;
		}
	}

	private static final class Debris {
		final ServerPlayer owner;
		final ServerLevel level;
		final ZushiDisplay display;
		final BlockState block;
		final float damage;
		Vec3 pos;
		Vec3 vel;
		double traveled;
		float yaw;
		float pitch;
		final float spinYaw;
		final float spinPitch;
		int age;

		Debris(ServerPlayer owner, ServerLevel level, ZushiDisplay display, BlockState block, float damage, Vec3 pos, Vec3 vel,
				RandomSource r) {
			this.owner = owner;
			this.level = level;
			this.display = display;
			this.block = block;
			this.damage = damage;
			this.pos = pos;
			this.vel = vel;
			this.spinYaw = (r.nextFloat() - 0.5F) * 50.0F;
			this.spinPitch = (r.nextFloat() - 0.5F) * 40.0F;
		}
	}

	static boolean cast(ServerPlayer p, ServerLevel level) {
		if (VOLLEYS.containsKey(p.getUUID())) {
			return false;
		}
		YamiConfig cfg = YamiConfig.get();
		double stock = YamiAbilities.stock(p);
		int total = (int) Math.min(cfg.liberationMaxDebris, cfg.liberationBaseDebris + Math.round(stock * cfg.liberationDebrisPerStock));
		if (total <= 0) {
			p.sendSystemMessage(Component.literal("§7Liberation : les ténèbres n'ont rien englouti."), true);
			return false;
		}
		YamiAbilities.takeStock(p);
		VOLLEYS.put(p.getUUID(), new Volley(p, level, total, YamiAbilities.damage(p, cfg.liberationDamage)));
		GoroPose.set(p, GoroPose.ARM_FORWARD);
		Vec3 o = origin(p);
		YamiFx.sound(level, o, SoundEvents.WARDEN_SONIC_BOOM, 0.8F, 0.6F);
		YamiFx.sound(level, o, SoundEvents.WITHER_SHOOT, 0.7F, 0.5F);
		YamiFx.dark(level, o, 16, 0.5, 0.05, true);
		YamiFx.shake(level, o, 12, 2, 8);
		return true;
	}

	/** Centre de la brèche de ténèbres, un peu devant le torse. */
	private static Vec3 origin(ServerPlayer p) {
		return p.position().add(0, p.getBbHeight() * 0.62, 0).add(p.getLookAngle().scale(1.1));
	}

	static void tick() {
		YamiConfig cfg = YamiConfig.get();
		if (!VOLLEYS.isEmpty()) {
			for (Volley v : List.copyOf(VOLLEYS.values())) {
				if (VOLLEYS.get(v.owner.getUUID()) != v) {
					continue;
				}
				YamiFx.caster(v.owner);
				try {
					if (!tickVolley(v, cfg)) {
						VOLLEYS.remove(v.owner.getUUID(), v);
						if (GoroPose.pose(v.owner) == GoroPose.ARM_FORWARD) {
							GoroPose.clear(v.owner);
						}
					}
				} finally {
					YamiFx.caster(null);
				}
			}
		}
		if (!DEBRIS.isEmpty()) {
			for (Debris d : List.copyOf(DEBRIS)) {
				if (!tickDebris(d, cfg)) {
					d.display.remove();
					DEBRIS.remove(d);
				}
			}
		}
	}

	/** La brèche relâche les débris peu à peu ; renvoie faux quand tout est parti. */
	private static boolean tickVolley(Volley v, YamiConfig cfg) {
		if (!YamiAbilities.active(v.owner, v.level)) {
			return false;
		}
		YamiAura.keep(v.owner, 20);
		v.age++;
		ServerPlayer p = v.owner;
		Vec3 look = p.getLookAngle();
		Vec3 o = origin(p);
		RandomSource r = v.level.getRandom();
		// brèche : disque de ténèbres perpendiculaire à la visée
		Vec3 up = Math.abs(look.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
		Vec3 s = look.cross(up).normalize(), u = s.cross(look).normalize();
		for (int i = 0; i < 5; i++) {
			double a = r.nextDouble() * Math.PI * 2.0, d = 0.6 + r.nextDouble() * 0.7;
			Vec3 at = o.add(s.scale(Math.cos(a) * d)).add(u.scale(Math.sin(a) * d));
			YamiFx.velocity(v.level, i == 0 ? ModParticles.YAMI_SPARK : ModParticles.YAMI_DARK, at, look.scale(0.08), true);
		}
		// débris de ce tick (répartis sur toute la durée)
		int due = (int) Math.ceil(v.total * Math.min(1.0, v.age / (double) cfg.liberationTicks));
		while (v.spawned < due) {
			v.spawned++;
			spawn(v, o, look, s, u, cfg, r);
		}
		if (v.age % 4 == 0) {
			YamiFx.sound(v.level, o, SoundEvents.WITHER_BREAK_BLOCK, 0.35F, 0.6F + r.nextFloat() * 0.3F);
		}
		return v.spawned < v.total;
	}

	private static void spawn(Volley v, Vec3 o, Vec3 look, Vec3 s, Vec3 u, YamiConfig cfg, RandomSource r) {
		double a = r.nextDouble() * Math.PI * 2.0, d = r.nextDouble() * 0.9;
		Vec3 from = o.add(s.scale(Math.cos(a) * d)).add(u.scale(Math.sin(a) * d));
		// direction : la visée, écartée au hasard dans un cône
		double spread = Math.toRadians(cfg.liberationSpread) * Math.sqrt(r.nextDouble());
		double turn = r.nextDouble() * Math.PI * 2.0;
		Vec3 dir = look.scale(Math.cos(spread)).add(s.scale(Math.sin(spread) * Math.cos(turn))).add(u.scale(Math.sin(spread) * Math.sin(turn))).normalize();
		Vec3 vel = dir.scale(cfg.liberationSpeed * (0.85 + r.nextDouble() * 0.3));
		BlockState block = SWALLOWED[r.nextInt(SWALLOWED.length)];
		double scale = 0.45 + r.nextDouble() * 0.4;
		ZushiDisplay display = ZushiDisplay.createBlock(v.level, NbtUtils.writeBlockState(block).toString(), from, scale, 2.0F);
		if (!display.isActive()) {
			return;
		}
		DEBRIS.add(new Debris(v.owner, v.level, display, block, v.damage, from, vel, r));
		YamiFx.dark(v.level, from, 2, 0.15, 0.02, false);
	}

	/** Un débris avance ; renvoie faux quand il disparaît (impact, portée, monde déchargé). */
	private static boolean tickDebris(Debris d, YamiConfig cfg) {
		d.age++;
		if (!d.display.isActive() || d.age > 80 || d.traveled > cfg.liberationRange || !d.level.isLoaded(net.minecraft.core.BlockPos.containing(d.pos))) {
			shatter(d, d.pos, false);
			return false;
		}
		Vec3 next = d.pos.add(d.vel);
		// première créature sur le trajet
		AABB sweep = new AABB(d.pos, next).inflate(0.6);
		LivingEntity hit = null;
		double best = Double.MAX_VALUE;
		if (d.owner.isAlive() && d.owner.level() == d.level) {
			for (LivingEntity e : YamiAbilities.targets(d.owner, d.level, sweep)) {
				var at = e.getBoundingBox().inflate(0.35).clip(d.pos, next);
				if (at.isEmpty() && !e.getBoundingBox().inflate(0.35).contains(d.pos)) {
					continue;
				}
				double dist = at.map(d.pos::distanceToSqr).orElse(0.0);
				if (dist < best) {
					best = dist;
					hit = e;
				}
			}
		}
		if (hit != null) {
			YamiAbilities.hurt(d.level, d.owner, hit, d.damage);
			Vec3 push = d.vel.normalize().scale(0.45 * YamiAbilities.resist(hit));
			hit.setDeltaMovement(hit.getDeltaMovement().add(push.x, 0.18, push.z));
			YamiAbilities.sync(hit);
			shatter(d, YamiAbilities.center(hit), true);
			return false;
		}
		BlockHitResult bh = d.level.clip(new ClipContext(d.pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, d.owner));
		if (bh.getType() == HitResult.Type.BLOCK) {
			shatter(d, bh.getLocation(), true);
			return false;
		}
		d.traveled += d.vel.length();
		d.pos = next;
		d.vel = new Vec3(d.vel.x * 0.995, d.vel.y - 0.012, d.vel.z * 0.995);
		d.yaw += d.spinYaw;
		d.pitch += d.spinPitch;
		d.display.move(d.pos, d.yaw, d.pitch);
		if (d.age % 3 == 0) {
			YamiFx.dark(d.level, d.pos, 1, 0.08, 0.0, false);
		}
		return true;
	}

	/** Le débris se brise : éclats du bloc et bouffée de ténèbres. */
	private static void shatter(Debris d, Vec3 at, boolean sound) {
		d.level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, d.block), at.x, at.y, at.z, 8, 0.25, 0.2, 0.25, 0.12);
		YamiFx.dark(d.level, at, 3, 0.2, 0.02, false);
		if (sound) {
			YamiFx.sound(d.level, at, d.block.getSoundType().getBreakSound(), 0.7F, 0.8F);
		}
	}

	/** Coupe la rafale du joueur (les débris déjà lancés finissent leur course). Vrai si une rafale était en cours. */
	static boolean forgetCaster(UUID id) {
		return VOLLEYS.remove(id) != null;
	}

	static void cleanupAll() {
		VOLLEYS.clear();
		for (Debris d : DEBRIS) {
			d.display.remove();
		}
		DEBRIS.clear();
	}

	/** Pour les tests : nombre de débris en vol. */
	static int flying() {
		return DEBRIS.size();
	}
}
