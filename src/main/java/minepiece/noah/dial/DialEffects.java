package minepiece.noah.dial;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Libération des Dials (clic droit). BURST : un clic, une dose (Breath, Jet, Axe) ou tout le contenu (Impact, Reject,
 * Tone, Eisen). HOLD : tant que le clic est maintenu (Flame, Lamp, Milky, Heat).
 */
public final class DialEffects {
	/** Dials HOLD en cours de libération. */
	private static final Map<UUID, DialType> HOLDS = new ConcurrentHashMap<>();
	/** Lames d'air (Axe Dial) en vol. */
	private static final List<Blade> BLADES = new ArrayList<>();
	/** Enregistrements (Tone Dial) en cours de lecture. */
	private static final List<Replay> REPLAYS = new ArrayList<>();
	/** Joueurs protégés des dégâts de chute (après un Jet ou un coussin d'air) : jusqu'au tick indiqué. */
	private static final Map<UUID, Long> SAFE_FALL = new ConcurrentHashMap<>();
	/** Traînée du Jet Dial : jusqu'au tick indiqué. */
	private static final Map<UUID, Long> TRAILS = new ConcurrentHashMap<>();
	/** Lumières des Lamp Dials : monde -> position -> dernier tick où un Lamp Dial l'a entretenue. */
	private static final Map<ResourceKey<Level>, Map<Long, Long>> LIGHTS = new ConcurrentHashMap<>();
	/** Dernière lumière posée par chaque porteur de Lamp Dial. */
	private static final Map<UUID, BlockPos> LAST_LIGHT = new ConcurrentHashMap<>();

	/** Ce que la chaleur d'un Heat Dial cuit au sol. */
	private static final Map<Item, Item> COOK = Map.of(
			Items.BEEF, Items.COOKED_BEEF, Items.PORKCHOP, Items.COOKED_PORKCHOP, Items.CHICKEN, Items.COOKED_CHICKEN,
			Items.MUTTON, Items.COOKED_MUTTON, Items.RABBIT, Items.COOKED_RABBIT, Items.COD, Items.COOKED_COD,
			Items.SALMON, Items.COOKED_SALMON, Items.POTATO, Items.BAKED_POTATO, Items.KELP, Items.DRIED_KELP);

	private static final class Blade {
		final ServerLevel level;
		final UUID owner;
		final Vec3 dir;
		final Vec3 side;
		Vec3 pos;
		double travelled;
		final Set<Integer> hit = new HashSet<>();

		Blade(ServerLevel level, UUID owner, Vec3 pos, Vec3 dir) {
			this.level = level;
			this.owner = owner;
			this.pos = pos;
			this.dir = dir;
			Vec3 flat = new Vec3(dir.x, 0, dir.z);
			this.side = flat.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : new Vec3(-flat.z, 0, flat.x).normalize();
		}
	}

	private static final class Replay {
		final UUID player;
		final List<Dials.ToneNote> notes;
		int index;
		long next;

		Replay(UUID player, List<Dials.ToneNote> notes, long start) {
			this.player = player;
			this.notes = notes;
			this.next = start;
		}
	}

	private DialEffects() {}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(DialEffects::tick);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (source.is(DamageTypeTags.IS_FALL)) {
				Long until = SAFE_FALL.get(entity.getUUID());
				if (until != null && until >= entity.level().getGameTime()) {
					return false;
				}
			}
			return true;
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			HOLDS.clear();
			BLADES.clear();
			REPLAYS.clear();
			SAFE_FALL.clear();
			TRAILS.clear();
			LIGHTS.clear();
			LAST_LIGHT.clear();
			DialItem.ABSORBING.clear();
			DialCharge.clear();
		});
	}

	/** Charge minimale pour déclencher le Dial. */
	static int minimum(DialType type) {
		return switch (type) {
			case IMPACT -> 10;
			case REJECT -> 50;
			case BREATH, JET, AXE, EISEN -> type.cost();
			default -> 1;
		};
	}

	// ---------------------------------------------------------------- BURST

	static boolean burst(DialType type, ServerPlayer sp, ItemStack stack) {
		ServerLevel level = sp.level();
		int charge = Dials.charge(stack);
		boolean done = switch (type) {
			case BREATH -> breath(sp, level);
			case JET -> jet(sp, level);
			case IMPACT -> impact(sp, level, charge / 10.0F, false);
			case REJECT -> impact(sp, level, charge / 10.0F, true);
			case AXE -> axe(sp, level);
			case TONE -> tone(sp, level, stack);
			case EISEN -> eisen(sp, level);
			default -> false;
		};
		if (!done) {
			return false;
		}
		switch (type) {
			case IMPACT, REJECT -> Dials.setCharge(stack, type, 0);
			case TONE -> Dials.setTone(stack, List.of());
			default -> Dials.setCharge(stack, type, charge - type.cost());
		}
		return true;
	}

	/** Breath Dial : bourrasque devant soi ; en chute, regard vers le bas : coussin d'air sous les pieds. */
	private static boolean breath(ServerPlayer sp, ServerLevel level) {
		Vec3 eye = sp.getEyePosition();
		Vec3 look = sp.getLookAngle();
		if (!sp.onGround() && sp.getXRot() > 45.0F && sp.getDeltaMovement().y < -0.1) {
			Vec3 v = sp.getDeltaMovement();
			sp.setDeltaMovement(v.x * 0.5, 0.95, v.z * 0.5);
			sync(sp);
			sp.resetFallDistance();
			sp.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 50, 0, false, false, true));
			SAFE_FALL.put(sp.getUUID(), level.getGameTime() + 60);
			level.sendParticles(ParticleTypes.GUST_EMITTER_SMALL, sp.getX(), sp.getY() - 0.5, sp.getZ(), 1, 0, 0, 0, 0);
			level.sendParticles(ParticleTypes.CLOUD, sp.getX(), sp.getY() - 0.3, sp.getZ(), 24, 0.6, 0.1, 0.6, 0.12);
		} else {
			Vec3 flat = flat(look, sp);
			for (LivingEntity e : cone(sp, level, 7.5, 0.55)) {
				double d = e.position().distanceTo(sp.position());
				double k = 2.0 * Math.max(0.25, 1.0 - d / 9.0);
				push(e, flat.scale(k).add(0, 0.35 + 0.15 * k, 0));
				e.resetFallDistance();
			}
			// objets au sol et projectiles emportés par le vent
			for (Entity e : level.getEntities(sp, sp.getBoundingBox().inflate(7.0), e -> e instanceof ItemEntity || e instanceof Projectile)) {
				Vec3 to = e.position().subtract(eye);
				if (to.length() < 7.5 && to.normalize().dot(look) > 0.5) {
					e.setDeltaMovement(look.scale(1.4).add(0, 0.2, 0));
					e.needsSync = true;
				}
			}
			// souffle les feux devant soi
			for (int i = 1; i <= 5; i++) {
				BlockPos p = BlockPos.containing(eye.add(look.scale(i)));
				for (BlockPos q : BlockPos.betweenClosed(p.offset(-1, -1, -1), p.offset(1, 1, 1))) {
					if (level.getBlockState(q).is(BlockTags.FIRE)) {
						level.removeBlock(q, false);
					}
				}
			}
			level.sendParticles(ParticleTypes.GUST_EMITTER_SMALL, eye.x + look.x * 2.5, eye.y + look.y * 2.5 - 0.3, eye.z + look.z * 2.5, 1, 0, 0, 0, 0);
			for (int i = 0; i < 26; i++) {
				Vec3 dir = spread(level, look, 0.25);
				level.sendParticles(ParticleTypes.CLOUD, eye.x + look.x * 0.8, eye.y - 0.25 + look.y * 0.8, eye.z + look.z * 0.8, 0,
						dir.x, dir.y, dir.z, 0.7 + level.getRandom().nextDouble() * 0.5);
			}
			if (!sp.onGround()) {
				push(sp, look.scale(-0.45));
			}
		}
		level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.WIND_CHARGE_BURST, SoundSource.PLAYERS, 1.0F, 0.9F);
		level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.BREEZE_SHOOT, SoundSource.PLAYERS, 0.6F, 1.1F);
		return true;
	}

	/** Jet Dial : ruée dans la direction du regard, chute amortie pendant 4 s. */
	private static boolean jet(ServerPlayer sp, ServerLevel level) {
		Vec3 look = sp.getLookAngle();
		Vec3 v = look.scale(2.15);
		if (sp.onGround() && v.y < 0.42) {
			v = new Vec3(v.x, 0.42, v.z);
		}
		sp.setDeltaMovement(v);
		sync(sp);
		sp.resetFallDistance();
		long now = level.getGameTime();
		SAFE_FALL.put(sp.getUUID(), now + 80);
		TRAILS.put(sp.getUUID(), now + 14);
		Vec3 back = sp.position().add(0, 0.9, 0).subtract(look.scale(0.6));
		level.sendParticles(ParticleTypes.GUST_EMITTER_SMALL, back.x, back.y, back.z, 1, 0, 0, 0, 0);
		for (int i = 0; i < 20; i++) {
			Vec3 dir = spread(level, look.scale(-1), 0.35);
			level.sendParticles(ParticleTypes.CLOUD, back.x, back.y, back.z, 0, dir.x, dir.y, dir.z, 0.5 + level.getRandom().nextDouble() * 0.4);
		}
		level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.BREEZE_WIND_CHARGE_BURST, SoundSource.PLAYERS, 1.0F, 0.8F);
		level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 0.8F, 0.6F);
		return true;
	}

	/**
	 * Impact Dial : rend au contact toute la force encaissée (dégâts = dégâts absorbés), petit contrecoup.
	 * Reject Dial : cinq fois plus (jusqu'à 150), souffle autour de la cible ; le contrecoup laisse son porteur à
	 * moitié mort (45 % de sa vie, jamais en dessous d'un demi-cœur), affaibli, ralenti, sonné.
	 */
	private static boolean impact(ServerPlayer sp, ServerLevel level, float stored, boolean reject) {
		Vec3 eye = sp.getEyePosition();
		Vec3 look = sp.getLookAngle();
		double reach = 4.5;
		Vec3 end = eye.add(look.scale(reach));
		BlockHitResult block = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, sp));
		if (block.getType() != HitResult.Type.MISS) {
			end = block.getLocation();
		}
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(sp, eye, end, sp.getBoundingBox().expandTowards(look.scale(reach)).inflate(1.0),
				e -> e instanceof LivingEntity && e != sp && !e.isSpectator() && e.isPickable(), eye.distanceToSqr(end));
		float damage = reject ? Math.min(150.0F, stored * 5.0F) : stored;
		double knock = reject ? Math.min(5.0, 1.2 + stored / 5.0) : Math.min(2.6, 0.6 + stored / 12.0);
		Vec3 flat = flat(look, sp);
		Vec3 at;
		if (hit != null && hit.getEntity() instanceof LivingEntity target) {
			at = hit.getLocation();
			hurt(level, sp, target, damage);
			push(target, flat.scale(knock).add(0, 0.25 + knock * 0.15, 0));
			if (reject) {
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(3.5),
						e -> e != sp && e != target && e.isAlive() && !e.isSpectator())) {
					hurt(level, sp, e, damage * 0.5F);
					Vec3 away = e.position().subtract(target.position()).multiply(1, 0, 1);
					push(e, (away.lengthSqr() < 1.0E-3 ? flat : away.normalize()).scale(knock * 0.6).add(0, 0.5, 0));
				}
			}
		} else {
			// dans le vide : l'onde de choc frappe ce qui se trouve juste devant
			at = eye.add(look.scale(Math.min(2.0, eye.distanceTo(end))));
			for (LivingEntity e : cone(sp, level, reject ? 5.0 : 3.5, 0.5)) {
				hurt(level, sp, e, damage * 0.6F);
				push(e, flat.scale(knock * 0.7).add(0, 0.3, 0));
			}
		}
		level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y, at.z, reject ? 6 : 1 + (int) (stored / 15), reject ? 1.2 : 0.3, reject ? 1.0 : 0.3,
				reject ? 1.2 : 0.3, 0.0);
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 30, 0.4, 0.4, 0.4, 0.6);
		level.sendParticles(ParticleTypes.GUST, at.x, at.y, at.z, 1, 0, 0, 0, 0);
		if (reject) {
			level.sendParticles(ParticleTypes.SONIC_BOOM, at.x, at.y, at.z, 1, 0, 0, 0, 0);
			level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y, at.z, 1, 0, 0, 0, 0);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 2.5F, 0.6F);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 1.5F, 0.8F);
		} else {
			level.playSound(null, at.x, at.y, at.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 1.2F, 0.9F);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.4F + Math.min(1.0F, stored / 30.0F), 1.5F);
		}
		// contrecoup
		push(sp, flat.scale(reject ? -1.2 : -0.45).add(0, reject ? 0.3 : 0.1, 0));
		if (reject) {
			float self = Math.min(sp.getMaxHealth() * 0.45F, sp.getHealth() - 1.0F);
			if (self > 0.0F) {
				sp.hurtServer(level, level.damageSources().magic(), self);
			}
			sp.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 200, 1));
			sp.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 300, 1));
			sp.addEffect(new MobEffectInstance(MobEffects.NAUSEA, 120, 0));
			DialItem.hint(sp, Component.translatable("dial.minepiece.reject_backlash"), ChatFormatting.RED);
		} else if (stored >= 10.0F) {
			sp.hurtServer(level, level.damageSources().generic(), stored * 0.08F);
		}
		return true;
	}

	/** Axe Dial : lame d'air qui file droit devant (32 blocs), traverse les ennemis et tranche les feuillages. */
	private static boolean axe(ServerPlayer sp, ServerLevel level) {
		Vec3 look = sp.getLookAngle();
		Vec3 start = sp.getEyePosition().add(look.scale(0.8)).add(0, -0.2, 0);
		BLADES.add(new Blade(level, sp.getUUID(), start, look.normalize()));
		level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 0.7F);
		level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.BREEZE_SHOOT, SoundSource.PLAYERS, 0.8F, 1.5F);
		return true;
	}

	/** Tone Dial : rejoue les sons enregistrés, avec leurs silences, là où se trouve son porteur. */
	private static boolean tone(ServerPlayer sp, ServerLevel level, ItemStack stack) {
		List<Dials.ToneNote> notes = Dials.tone(stack);
		if (notes.isEmpty()) {
			return false;
		}
		REPLAYS.add(new Replay(sp.getUUID(), List.copyOf(notes), level.getGameTime()));
		return true;
	}

	/** Eisen Dial (plein) : mur de nuage de fer 5 x 4 dressé à deux blocs devant soi, pendant 12 s. */
	private static boolean eisen(ServerPlayer sp, ServerLevel level) {
		Direction facing = sp.getDirection();
		Direction along = facing.getClockWise();
		BlockPos base = sp.blockPosition().relative(facing, 2);
		List<BlockPos> placed = new ArrayList<>();
		for (int w = -2; w <= 2; w++) {
			for (int h = 0; h < 4; h++) {
				BlockPos p = base.relative(along, w).above(h);
				BlockState s = level.getBlockState(p);
				if ((s.isAir() || s.canBeReplaced() && s.getFluidState().isEmpty()) && !sp.getBoundingBox().intersects(new AABB(p))) {
					if (level.setBlock(p, Dials.EISEN_CLOUD.defaultBlockState(), 3)) {
						placed.add(p);
					}
				}
			}
		}
		if (placed.isEmpty()) {
			DialItem.hint(sp, Component.translatable("dial.minepiece.eisen_blocked"), ChatFormatting.GRAY);
			return false;
		}
		Vec3 out = Vec3.atLowerCornerOf(facing.getUnitVec3i());
		for (BlockPos p : placed) {
			level.sendParticles(ParticleTypes.CLOUD, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 3, 0.35, 0.35, 0.35, 0.02);
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(p))) {
				push(e, out.scale(0.9).add(0, 0.3, 0));
			}
		}
		level.sendParticles(ParticleTypes.WHITE_SMOKE, base.getX() + 0.5, base.getY() + 2.0, base.getZ() + 0.5, 30, 1.6, 1.2, 1.6, 0.02);
		level.playSound(null, base, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.7F, 0.6F);
		level.playSound(null, base, SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.0F, 0.7F);
		level.playSound(null, base, SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 1.0F, 0.6F);
		return true;
	}

	// ---------------------------------------------------------------- HOLD

	static void startHold(DialType type, ServerPlayer sp, ItemStack stack) {
		HOLDS.put(sp.getUUID(), type);
		ServerLevel level = sp.level();
		Vec3 h = DialCharge.hand(sp);
		switch (type) {
			case FLAME -> level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.8F, 0.8F);
			case LAMP -> {
				level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.8F, 1.8F);
				level.sendParticles(ParticleTypes.END_ROD, h.x, h.y, h.z, 24, 0.1, 0.1, 0.1, 0.25);
			}
			case MILKY -> level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 1.0F, 0.7F);
			case HEAT -> level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.FIRE_AMBIENT, SoundSource.PLAYERS, 0.8F, 1.3F);
			default -> {
			}
		}
	}

	static void holdTick(DialType type, ServerPlayer sp, ItemStack stack, int used) {
		if (!HOLDS.containsKey(sp.getUUID())) {
			HOLDS.put(sp.getUUID(), type);
		}
		int charge = Dials.charge(stack);
		if (charge < Math.max(1, type == DialType.MILKY ? 1 : type.cost())) {
			DialItem.hint(sp, Component.translatable("dial.minepiece.empty", stack.getHoverName()), ChatFormatting.GRAY);
			sp.stopUsingItem();
			DialItem.stop(sp);
			return;
		}
		ServerLevel level = sp.level();
		int spent = switch (type) {
			case FLAME -> flame(sp, level, used);
			case LAMP -> lamp(sp, level, used);
			case MILKY -> milky(sp, level, used, charge);
			case HEAT -> heat(sp, level, used);
			default -> 0;
		};
		if (spent > 0) {
			Dials.setCharge(stack, type, charge - spent);
		}
	}

	static void stopHold(ServerPlayer sp) {
		DialType type = HOLDS.remove(sp.getUUID());
		if (type == DialType.LAMP) {
			LAST_LIGHT.remove(sp.getUUID());
			sp.level().playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.5F, 1.8F);
		}
	}

	/** Flame Dial : lance-flammes (cône de 6,5 blocs) ; met le feu aux créatures, pas aux blocs. */
	private static int flame(ServerPlayer sp, ServerLevel level, int used) {
		Vec3 look = sp.getLookAngle();
		Vec3 o = DialCharge.hand(sp).add(look.scale(0.3));
		for (int i = 0; i < 6; i++) {
			Vec3 d = spread(level, look, 0.13);
			level.sendParticles(ParticleTypes.FLAME, o.x, o.y, o.z, 0, d.x, d.y, d.z, 0.45 + level.getRandom().nextDouble() * 0.35);
		}
		if (used % 2 == 0) {
			Vec3 d = spread(level, look, 0.1);
			level.sendParticles(ParticleTypes.LARGE_SMOKE, o.x + look.x * 2, o.y + look.y * 2 + 0.2, o.z + look.z * 2, 0, d.x, d.y + 0.2, d.z, 0.12);
		}
		if (used % 5 == 0) {
			for (LivingEntity e : cone(sp, level, 6.5, 0.85)) {
				if (!e.fireImmune()) {
					e.igniteForSeconds(4.0F);
				}
				hurt(level, sp, e, 3.0F);
			}
		}
		if (used % 8 == 0) {
			level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.35F, 0.7F + level.getRandom().nextFloat() * 0.2F);
			level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.FIRE_AMBIENT, SoundSource.PLAYERS, 0.8F, 1.2F);
		}
		return DialType.FLAME.cost();
	}

	/** Lamp Dial : lumière qui suit son porteur, fait briller ce qu'il vise et éblouit les monstres proches. */
	private static int lamp(ServerPlayer sp, ServerLevel level, int used) {
		BlockPos at = BlockPos.containing(sp.getEyePosition());
		BlockPos lit = null;
		for (BlockPos p : new BlockPos[] {at, at.above(), at.below()}) {
			BlockState s = level.getBlockState(p);
			if (s.is(Dials.LAMP_LIGHT)) {
				lit = p;
				break;
			}
			if (s.isAir()) {
				if (level.setBlock(p, Dials.LAMP_LIGHT.defaultBlockState(), 3)) {
					lit = p;
				}
				break;
			}
		}
		if (lit != null) {
			LIGHTS.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>()).put(lit.asLong(), level.getGameTime());
			LAST_LIGHT.put(sp.getUUID(), lit.immutable());
		}
		Vec3 look = sp.getLookAngle();
		Vec3 h = DialCharge.hand(sp);
		for (int i = 0; i < 2; i++) {
			Vec3 d = spread(level, look, 0.2);
			level.sendParticles(ParticleTypes.END_ROD, h.x, h.y, h.z, 0, d.x, d.y, d.z, 0.35);
		}
		if (used % 10 == 0) {
			for (LivingEntity e : cone(sp, level, 16.0, 0.9)) {
				e.addEffect(new MobEffectInstance(MobEffects.GLOWING, 40, 0, false, false));
				if (e instanceof Enemy && e.distanceToSqr(sp) < 7.0 * 7.0) {
					e.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 60, 0, false, false));
					if (e instanceof Mob mob && mob.getTarget() == sp) {
						mob.setTarget(null);
					}
				}
			}
		}
		if (used % 40 == 0) {
			level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, 0.4F, 1.6F);
		}
		return DialType.LAMP.cost();
	}

	/** Une lumière de Lamp Dial est-elle encore entretenue ? (DialLightBlock) */
	static boolean lightActive(ServerLevel level, BlockPos pos) {
		Map<Long, Long> map = LIGHTS.get(level.dimension());
		if (map == null) {
			return false;
		}
		Long t = map.get(pos.asLong());
		if (t == null || level.getGameTime() - t > 3) {
			map.remove(pos.asLong());
			return false;
		}
		return true;
	}

	/**
	 * Milky Dial : déroule une route de nuage de 3 de large sous ses pas, dans la direction du regard (elle monte si
	 * on regarde vers le haut, une marche par bloc au plus). Un bloc de nuage = une unité de charge ; il se dissipe
	 * au bout de 30 s.
	 */
	private static int milky(ServerPlayer sp, ServerLevel level, int used, int charge) {
		Vec3 look = sp.getLookAngle();
		Vec3 flat = flat(look, sp);
		Vec3 side = new Vec3(-flat.z, 0, flat.x);
		double horiz = Math.sqrt(look.x * look.x + look.z * look.z);
		double slope = Mth.clamp(look.y / Math.max(0.25, horiz), -1.0, 1.0);
		if (Math.abs(slope) < 0.2) {
			slope = 0.0;
		}
		int baseY = Mth.floor(sp.getY() - 0.5);
		int placed = 0;
		for (int d = 0; d <= 4 && placed < charge; d++) {
			int y = baseY + (int) Math.round(slope * d);
			for (int w = -1; w <= 1 && placed < charge; w++) {
				double x = sp.getX() + flat.x * d + side.x * w;
				double z = sp.getZ() + flat.z * d + side.z * w;
				BlockPos p = BlockPos.containing(x, y, z);
				BlockState s = level.getBlockState(p);
				if ((s.isAir() || s.canBeReplaced() && s.getFluidState().isEmpty()) && !sp.getBoundingBox().intersects(new AABB(p))) {
					if (level.setBlock(p, Dials.MILKY_CLOUD.defaultBlockState(), 3)) {
						placed++;
						level.sendParticles(ParticleTypes.CLOUD, p.getX() + 0.5, p.getY() + 1.0, p.getZ() + 0.5, 2, 0.3, 0.05, 0.3, 0.01);
					}
				}
			}
		}
		if (placed > 0 && used % 3 == 0) {
			level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 0.6F, 0.6F + level.getRandom().nextFloat() * 0.3F);
		}
		return placed;
	}

	/** Heat Dial : chaleur autour de soi (rayon 3) : fait fondre neige et glace, cuit la nourriture au sol, réchauffe. */
	private static int heat(ServerPlayer sp, ServerLevel level, int used) {
		Vec3 h = DialCharge.hand(sp);
		level.sendParticles(ParticleTypes.WHITE_SMOKE, h.x, h.y + 0.1, h.z, 1, 0.15, 0.05, 0.15, 0.02);
		if (used % 2 == 0) {
			level.sendParticles(ParticleTypes.FLAME, h.x, h.y, h.z, 1, 0.08, 0.05, 0.08, 0.005);
		}
		sp.setTicksFrozen(0);
		if (used % 5 == 0) {
			BlockPos c = sp.blockPosition();
			int melted = 0;
			for (BlockPos p : BlockPos.betweenClosed(c.offset(-3, -1, -3), c.offset(3, 2, 3))) {
				if (melted >= 6) {
					break;
				}
				BlockState s = level.getBlockState(p);
				BlockState to = null;
				if (s.is(Blocks.SNOW) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.POWDER_SNOW)) {
					to = Blocks.AIR.defaultBlockState();
				} else if (s.is(Blocks.ICE) || s.is(Blocks.FROSTED_ICE)) {
					to = level.dimension() == Level.NETHER ? Blocks.AIR.defaultBlockState() : Blocks.WATER.defaultBlockState();
				}
				if (to != null && level.setBlock(p, to, 3)) {
					melted++;
					level.sendParticles(ParticleTypes.CLOUD, p.getX() + 0.5, p.getY() + 0.7, p.getZ() + 0.5, 2, 0.2, 0.1, 0.2, 0.01);
				}
			}
			for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, sp.getBoundingBox().inflate(3.5))) {
				Item cooked = COOK.get(item.getItem().getItem());
				if (cooked != null) {
					item.setItem(new ItemStack(cooked, item.getItem().getCount()));
					level.sendParticles(ParticleTypes.SMOKE, item.getX(), item.getY() + 0.3, item.getZ(), 6, 0.1, 0.1, 0.1, 0.02);
					level.playSound(null, item.getX(), item.getY(), item.getZ(), SoundEvents.CAMPFIRE_CRACKLE, SoundSource.PLAYERS, 0.8F, 1.0F);
				}
			}
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, sp.getBoundingBox().inflate(3.0), e -> e.isAlive())) {
				e.setTicksFrozen(0);
			}
		}
		if (used % 10 == 0) {
			for (LivingEntity e : cone(sp, level, 3.5, 0.6)) {
				hurt(level, sp, e, 1.5F);
			}
		}
		if (used % 12 == 0) {
			level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.FURNACE_FIRE_CRACKLE, SoundSource.PLAYERS, 0.6F, 1.0F);
		}
		return DialType.HEAT.cost();
	}

	// ---------------------------------------------------------------- tick

	private static void tick(MinecraftServer server) {
		if (!server.tickRateManager().runsNormally()) {
			return;
		}
		tickBlades(server);
		tickReplays(server);
		tickTrails(server);
		// nettoyage : un joueur qui a changé d'objet ou s'est déconnecté n'absorbe ni ne libère plus rien
		cleanup(server, HOLDS.keySet());
		cleanup(server, DialItem.ABSORBING);
		long now = server.overworld().getGameTime();
		SAFE_FALL.entrySet().removeIf(e -> e.getValue() < now - 200);
	}

	private static void cleanup(MinecraftServer server, Set<UUID> ids) {
		for (UUID id : new ArrayList<>(ids)) {
			ServerPlayer sp = server.getPlayerList().getPlayer(id);
			if (sp == null || !sp.isUsingItem() || !(sp.getUseItem().getItem() instanceof DialItem)) {
				if (sp != null) {
					DialItem.stop(sp);
				} else {
					ids.remove(id);
					HOLDS.remove(id);
					DialItem.ABSORBING.remove(id);
				}
			}
		}
	}

	private static void tickTrails(MinecraftServer server) {
		Iterator<Map.Entry<UUID, Long>> it = TRAILS.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, Long> e = it.next();
			ServerPlayer sp = server.getPlayerList().getPlayer(e.getKey());
			if (sp == null || sp.level().getGameTime() > e.getValue()) {
				it.remove();
				continue;
			}
			ServerLevel level = sp.level();
			level.sendParticles(ParticleTypes.CLOUD, sp.getX(), sp.getY() + 0.6, sp.getZ(), 3, 0.15, 0.2, 0.15, 0.02);
			level.sendParticles(ParticleTypes.FIREWORK, sp.getX(), sp.getY() + 0.6, sp.getZ(), 1, 0.1, 0.1, 0.1, 0.01);
		}
	}

	private static void tickBlades(MinecraftServer server) {
		Iterator<Blade> it = BLADES.iterator();
		while (it.hasNext()) {
			Blade b = it.next();
			ServerLevel level = b.level;
			ServerPlayer owner = server.getPlayerList().getPlayer(b.owner);
			boolean dead = false;
			for (int step = 0; step < 2 && !dead; step++) {
				b.pos = b.pos.add(b.dir.scale(0.85));
				b.travelled += 0.85;
				for (int w = -1; w <= 1 && !dead; w++) {
					BlockPos p = BlockPos.containing(b.pos.add(b.side.scale(w * 0.9)));
					BlockState s = level.getBlockState(p);
					if (s.isAir()) {
						continue;
					}
					if (s.is(BlockTags.LEAVES) || s.canBeReplaced() && s.getFluidState().isEmpty() || s.is(Blocks.VINE) || s.is(Blocks.BAMBOO)
							|| s.is(Blocks.SUGAR_CANE) || s.is(Blocks.COBWEB)) {
						level.destroyBlock(p, true, owner);
					} else if (w == 0 && !s.getCollisionShape(level, p).isEmpty()) {
						dead = true;
					}
				}
				AABB box = new AABB(b.pos, b.pos).inflate(1.3, 0.7, 1.3);
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box,
						e -> e.isAlive() && !e.isSpectator() && !e.getUUID().equals(b.owner) && !b.hit.contains(e.getId()))) {
					b.hit.add(e.getId());
					if (owner != null) {
						hurt(level, owner, e, 9.0F);
					} else {
						e.hurtServer(level, level.damageSources().magic(), 9.0F);
					}
					push(e, b.dir.scale(0.5).add(0, 0.2, 0));
					level.sendParticles(ParticleTypes.CRIT, e.getX(), e.getY(0.6), e.getZ(), 12, 0.3, 0.3, 0.3, 0.4);
				}
			}
			level.sendParticles(ParticleTypes.SWEEP_ATTACK, b.pos.x, b.pos.y, b.pos.z, 1, 0, 0, 0, 0);
			for (int w = -1; w <= 1; w += 2) {
				Vec3 s = b.pos.add(b.side.scale(w * 0.8));
				level.sendParticles(ParticleTypes.SWEEP_ATTACK, s.x, s.y, s.z, 1, 0, 0, 0, 0);
			}
			level.sendParticles(ParticleTypes.CLOUD, b.pos.x, b.pos.y, b.pos.z, 1, 0.3, 0.05, 0.3, 0.0);
			if (dead || b.travelled > 32.0) {
				level.sendParticles(ParticleTypes.POOF, b.pos.x, b.pos.y, b.pos.z, 8, 0.4, 0.3, 0.4, 0.05);
				if (dead) {
					level.playSound(null, b.pos.x, b.pos.y, b.pos.z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.8F, 0.6F);
				}
				it.remove();
			}
		}
	}

	private static void tickReplays(MinecraftServer server) {
		Iterator<Replay> it = REPLAYS.iterator();
		while (it.hasNext()) {
			Replay r = it.next();
			ServerPlayer sp = server.getPlayerList().getPlayer(r.player);
			if (sp == null) {
				it.remove();
				continue;
			}
			ServerLevel level = sp.level();
			long now = level.getGameTime();
			while (r.index < r.notes.size() && now >= r.next) {
				Dials.ToneNote n = r.notes.get(r.index);
				Holder<SoundEvent> sound = BuiltInRegistries.SOUND_EVENT.get(n.sound()).<Holder<SoundEvent>>map(h -> h)
						.orElseGet(() -> Holder.direct(SoundEvent.createVariableRangeEvent(n.sound())));
				level.playSound(null, sp.getX(), sp.getY() + 1.0, sp.getZ(), sound, SoundSource.PLAYERS, n.volume(), n.pitch());
				Vec3 h = DialCharge.hand(sp);
				level.sendParticles(ParticleTypes.NOTE, h.x, h.y + 0.4, h.z, 0, level.getRandom().nextInt(25) / 24.0, 0, 0, 1.0);
				r.index++;
				if (r.index < r.notes.size()) {
					r.next = now + r.notes.get(r.index).delay();
				}
			}
			if (r.index >= r.notes.size()) {
				it.remove();
			}
		}
	}

	// ---------------------------------------------------------------- outils

	/** Créatures vivantes devant le joueur : à portée, dans le cône (cosinus minimal de l'angle avec le regard). */
	static List<LivingEntity> cone(ServerPlayer sp, ServerLevel level, double range, double minCos) {
		Vec3 eye = sp.getEyePosition();
		Vec3 look = sp.getLookAngle();
		List<LivingEntity> out = new ArrayList<>();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, sp.getBoundingBox().inflate(range),
				e -> e != sp && e.isAlive() && !e.isSpectator())) {
			Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
			double d = to.length();
			if (d <= range && (d < 0.8 || to.scale(1.0 / d).dot(look) >= minCos)) {
				out.add(e);
			}
		}
		return out;
	}

	/** Direction horizontale du regard (celle du corps si on regarde à la verticale). */
	static Vec3 flat(Vec3 look, ServerPlayer sp) {
		Vec3 f = new Vec3(look.x, 0, look.z);
		if (f.lengthSqr() < 0.04) {
			Direction d = sp.getDirection();
			return new Vec3(d.getStepX(), 0, d.getStepZ());
		}
		return f.normalize();
	}

	private static Vec3 spread(ServerLevel level, Vec3 dir, double amount) {
		var r = level.getRandom();
		return dir.add((r.nextDouble() - 0.5) * 2 * amount, (r.nextDouble() - 0.5) * 2 * amount, (r.nextDouble() - 0.5) * 2 * amount).normalize();
	}

	static void hurt(ServerLevel level, ServerPlayer owner, LivingEntity e, float amount) {
		e.hurtServer(level, level.damageSources().playerAttack(owner), amount);
	}

	static void push(LivingEntity e, Vec3 v) {
		double k = 1.0 - Math.min(1.0, e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)) * 0.7;
		e.setDeltaMovement(e.getDeltaMovement().add(v.scale(k)));
		e.needsSync = true;
		if (e instanceof ServerPlayer sp) {
			sync(sp);
		}
	}

	static void sync(ServerPlayer sp) {
		sp.connection.send(new ClientboundSetEntityMotionPacket(sp));
	}

	/** État en cours (tests) : utilisations maintenues, lames d'air, rejeux du Tone Dial, lumières du Lamp Dial. */
	public static Map<String, Integer> debugState() {
		Map<String, Integer> m = new HashMap<>();
		m.put("holds", HOLDS.size());
		m.put("blades", BLADES.size());
		m.put("replays", REPLAYS.size());
		m.put("lights", LIGHTS.values().stream().mapToInt(Map::size).sum());
		return m;
	}
}
