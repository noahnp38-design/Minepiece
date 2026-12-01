package minepiece.noah.ability.bomu;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.ability.DemonCurse;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.HakiData;
import minepiece.noah.network.BomuFxPayload;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Pouvoirs du Bomu Bomu no Mi (fruit de l'Explosion, Paramécia, Mr. 5). Tout est décidé par le serveur ; les poses
 * (BomuPose) et les effets 3D (BomuFxPayload) sont rendus par les clients (client/bomu).
 *  W (0) Nose Fancy Cannon   : la main monte au nez, puis pichenette : une petite bombe file en cloche et explose fort au
 *                              premier contact (coup direct : dégâts complets sur la cible).
 *  X (1) Breeze Breath Bomb  : grande inspiration, puis un souffle d'air explosif part en cône et s'embrase en chapelet
 *                              d'explosions (chaque ennemi n'est touché qu'une fois).
 *  C (2) Bomu Kick           : appel accroupi, ruée ; au premier ennemi touché, coup de pied haut, la jambe explose et
 *                              l'envoie au loin (rien touché : la jambe explose dans le vide au bout de la ruée).
 *  V (3) Kibaku              : le corps entier se charge (fissures incandescentes, braises aspirées, mèche qui accélère),
 *                              puis explose : champignon de feu, gros cratère. La recharge part à l'explosion.
 * Passif « Corps explosif » : immunité à ses propres explosions ; les coups de poing provoquent une petite explosion.
 * Haki de l'Armement : bombes et feu noirs aux reflets rouges, dégâts x hakiMultiplier.
 * Réglages : config/minepiece-bomu.json (BomuConfig), dont la casse des blocs.
 */
public final class BomuAbilities {
	public static final int NOSE = 0, BREATH = 1, KICK = 2, KIBAKU = 3;

	private static final double POWER_PER_LEVEL = 0.02, MAX_POWER_BONUS = 1.0;
	// ---- Nose Fancy Cannon
	private static final double NOSE_SPEED = 2.1;          // blocs par tick
	private static final double NOSE_GRAVITY = 0.018;
	private static final int NOSE_LIFE = 40;
	// ---- Breeze Breath Bomb
	private static final double BREATH_HALF_ANGLE = Math.toRadians(32);
	// ---- Bomu Kick
	private static final double KICK_SPEED = 1.05;
	// ---- Corps explosif
	private static final double PUNCH_RADIUS = 1.8;
	private static final int PUNCH_COOLDOWN = 8;
	/** Distance d'envoi des effets 3D. */
	private static final double FX_RANGE = 160.0;

	private static final DustParticleOptions ORANGE = new DustParticleOptions(0xFF8A1C, 1.4F);
	private static final DustParticleOptions YELLOW = new DustParticleOptions(0xFFD83A, 1.2F);
	private static final DustParticleOptions HAKI_BLACK = new DustParticleOptions(0x120C14, 1.6F);
	private static final DustParticleOptions HAKI_RED = new DustParticleOptions(0xC0122E, 1.4F);

	private static final List<Shot> SHOTS = new ArrayList<>();
	private static final List<Breath> BREATHS = new ArrayList<>();
	private static final Map<UUID, Kick> KICKS = new HashMap<>();
	private static final Map<UUID, Charge> CHARGES = new HashMap<>();
	private static final List<Delay> DELAYS = new ArrayList<>();
	private static final List<Punch> PUNCHES = new ArrayList<>();
	private static final Map<UUID, Long> LAST_PUNCH = new HashMap<>();
	/** Fin de l'immunité aux chutes après le Kibaku (temps de jeu). */
	private static final Map<UUID, Long> FALL_SAFE = new HashMap<>();
	private static final int MAX_ACTIVE = 120;

	private BomuAbilities() {}

	public static void init() {
		BomuConfig.get();
		PayloadTypeRegistry.clientboundPlay().register(BomuFxPayload.TYPE, BomuFxPayload.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(BomuAbilities::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			BomuVisual.cleanupAll();
			SHOTS.clear();
			BREATHS.clear();
			KICKS.clear();
			CHARGES.clear();
			DELAYS.clear();
			PUNCHES.clear();
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> cancel(handler.getPlayer()));

		// Corps explosif : immunité à ses propres explosions + coups qui explosent.
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (entity instanceof ServerPlayer victim && isBomu(victim) && source.is(DamageTypeTags.IS_EXPLOSION)
					&& source.getEntity() == victim) {
				return false;
			}
			// pendant la ruée du Bomu Kick et juste après le Kibaku (chute dans le cratère), pas de dégâts de chute
			if (entity instanceof ServerPlayer victim && source.is(DamageTypeTags.IS_FALL) && (KICKS.containsKey(victim.getUUID())
					|| FALL_SAFE.getOrDefault(victim.getUUID(), 0L) > victim.level().getGameTime())) {
				return false;
			}
			if (source.getEntity() instanceof ServerPlayer attacker && source.getDirectEntity() == attacker
					&& !source.is(DamageTypeTags.IS_EXPLOSION) && entity != attacker && isBomu(attacker)
					&& attacker.level() instanceof ServerLevel level) {
				long now = level.getGameTime();
				Long last = LAST_PUNCH.get(attacker.getUUID());
				if ((last == null || now - last >= PUNCH_COOLDOWN) && PUNCHES.size() < 40) {
					LAST_PUNCH.put(attacker.getUUID(), now);
					PUNCHES.add(new Punch(level, attacker.getUUID(), entity.position().add(0, entity.getBbHeight() * 0.5, 0), haki(attacker)));
				}
			}
			return true;
		});
	}

	private static boolean isBomu(ServerPlayer player) {
		return player.getAttached(ModAttachments.FRUIT) == DevilFruit.BOMU_BOMU_NO_MI && !DemonCurse.isSuppressed(player);
	}

	/** Le lanceur peut encore agir : vivant, dans ce monde, toujours le fruit, pas scellé par la Malédiction du Démon. */
	private static boolean active(ServerPlayer p, ServerLevel level) {
		return p != null && p.isAlive() && !p.isRemoved() && p.level() == level && isBomu(p) && !p.hasDisconnected();
	}

	static boolean haki(ServerPlayer p) {
		return p != null && HakiData.has(p, HakiData.F_ARM);
	}

	/** Dégâts réels : base x niveau du joueur x Haki de l'Armement (état vérifié au moment de l'explosion). */
	private static float damage(ServerPlayer p, double base) {
		if (p == null) {
			return (float) base;
		}
		double d = base * (1.0 + Math.min(MAX_POWER_BONUS, ModAttachments.level(p).level() * POWER_PER_LEVEL));
		if (haki(p)) {
			d *= BomuConfig.get().hakiMultiplier;
		}
		return (float) d;
	}

	private static boolean canTarget(UUID owner, LivingEntity e) {
		return e.isAlive() && !e.isRemoved() && !e.isSpectator() && !e.getUUID().equals(owner)
				&& !(e instanceof Player pl && pl.isCreative());
	}

	/** La recharge de Kibaku part à l'explosion (pas à l'appui). */
	public static boolean delayedCooldown(int slot) {
		return slot == KIBAKU;
	}

	/** Kibaku en charge (pour les tests). */
	public static boolean charging(ServerPlayer player) {
		return CHARGES.containsKey(player.getUUID());
	}

	/** Vitesse d'un joueur imposée par le serveur : le client (maître de sa position) doit la recevoir. */
	private static void sendMotion(ServerPlayer p) {
		p.connection.send(new ClientboundSetEntityMotionPacket(p));
	}

	/** Effet 3D envoyé aux joueurs proches. */
	private static void sendFx(ServerLevel level, BomuFxPayload fx) {
		for (ServerPlayer sp : level.players()) {
			if (sp.distanceToSqr(fx.x(), fx.y(), fx.z()) < FX_RANGE * FX_RANGE) {
				ServerPlayNetworking.send(sp, fx);
			}
		}
	}

	/** Particules vanilla pour tous les joueurs sauf except (le lanceur, quand elles naissent sur son corps : écran couvert). */
	private static void particles(ServerLevel level, ServerPlayer except, ParticleOptions type, double x, double y, double z, int count,
			double dx, double dy, double dz, double speed) {
		if (except == null) {
			level.sendParticles(type, x, y, z, count, dx, dy, dz, speed);
			return;
		}
		for (ServerPlayer sp : level.players()) {
			if (sp != except) {
				level.sendParticles(sp, type, false, false, x, y, z, count, dx, dy, dz, speed);
			}
		}
	}

	/** Action différée (fin d'un geste) : ne part que si le lanceur peut encore agir et garde la même pose. */
	private static void later(ServerPlayer p, ServerLevel level, int ticks, int pose, Runnable run) {
		DELAYS.add(new Delay(p.getUUID(), level, level.getGameTime() + ticks, pose, run));
	}

	private static boolean busy(UUID id) {
		if (CHARGES.containsKey(id) || KICKS.containsKey(id)) {
			return true;
		}
		for (Delay d : DELAYS) {
			if (d.owner.equals(id) && d.pose != BomuPose.NONE) {
				return true;
			}
		}
		return false;
	}

	// ------------------------------------------------------------------ lancement

	/** @return true si l'attaque démarre (la recharge est alors lancée par FruitAbilities, sauf Kibaku). */
	public static boolean cast(ServerPlayer player, ServerLevel level, int slot) {
		if (busy(player.getUUID())) {
			return false;   // un geste est déjà en cours (charge du Kibaku, ruée, main au nez, inspiration)
		}
		return switch (slot) {
			case NOSE -> nose(player, level);
			case BREATH -> breath(player, level);
			case KICK -> kick(player, level);
			case KIBAKU -> kibaku(player, level);
			default -> false;
		};
	}

	/** Annule les techniques en cours d'un joueur (déconnexion, mort, Malédiction du Démon...). */
	public static void cancel(ServerPlayer player) {
		UUID id = player.getUUID();
		for (Iterator<Shot> it = SHOTS.iterator(); it.hasNext();) {
			Shot s = it.next();
			if (s.owner.equals(id)) {
				s.visual.remove();
				it.remove();
			}
		}
		BREATHS.removeIf(b -> b.owner.equals(id));
		DELAYS.removeIf(d -> d.owner.equals(id));
		KICKS.remove(id);
		if (CHARGES.remove(id) != null) {
			player.removeEffect(MobEffects.SLOWNESS);
		}
		LAST_PUNCH.remove(id);
		FALL_SAFE.remove(id);
		BomuPose.clear(player);
	}

	private static boolean nose(ServerPlayer player, ServerLevel level) {
		if (SHOTS.size() >= MAX_ACTIVE) {
			return false;
		}
		BomuPose.set(player, BomuPose.NOSE, BomuTimes.NOSE_END);
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.SLIME_SQUISH_SMALL, SoundSource.PLAYERS, 0.9F, 1.4F);
		later(player, level, BomuTimes.NOSE_FLICK, BomuPose.NOSE, () -> launchNose(player, level));
		later(player, level, BomuTimes.NOSE_END, BomuPose.NONE, () -> BomuPose.clear(player, BomuPose.NOSE));
		return true;
	}

	/** Pichenette : la bombe part de la main droite (devant le visage), dans la direction du regard à cet instant. */
	private static void launchNose(ServerPlayer player, ServerLevel level) {
		Vec3 dir = player.getLookAngle();
		Vec3 right = new Vec3(-dir.z, 0, dir.x);
		right = right.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : right.normalize();
		Vec3 start = player.getEyePosition().add(dir.scale(0.8)).add(right.scale(0.3)).add(0, -0.15, 0);
		boolean haki = haki(player);
		SHOTS.add(new Shot(level, player.getUUID(), start, dir.scale(NOSE_SPEED), haki));
		level.playSound(null, start.x, start.y, start.z, SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 0.9F, 1.5F);
		level.playSound(null, start.x, start.y, start.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.5F, 1.8F);
	}

	private static boolean breath(ServerPlayer player, ServerLevel level) {
		if (BREATHS.size() >= 16) {
			return false;
		}
		BomuPose.set(player, BomuPose.BREATH, BomuTimes.BREATH_END);
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.BREEZE_INHALE, SoundSource.PLAYERS, 1.4F, 0.7F);
		later(player, level, BomuTimes.BREATH_BLOW, BomuPose.BREATH, () -> {
			Vec3 dir = player.getLookAngle();
			Vec3 mouth = player.getEyePosition().add(dir.scale(0.45)).add(0, -0.18, 0);
			boolean haki = haki(player);
			BREATHS.add(new Breath(level, player.getUUID(), mouth, dir, haki));
			sendFx(level, new BomuFxPayload(BomuFxPayload.BREATH, mouth.x, mouth.y, mouth.z, (float) dir.x, (float) dir.y, (float) dir.z,
					(float) BomuConfig.get().breathRange, haki ? BomuFxPayload.HAKI : 0, player.getId(), level.getRandom().nextInt()));
			level.playSound(null, mouth.x, mouth.y, mouth.z, SoundEvents.BREEZE_WIND_CHARGE_BURST, SoundSource.PLAYERS, 1.2F, 0.55F);
			level.playSound(null, mouth.x, mouth.y, mouth.z, SoundEvents.BREEZE_SHOOT, SoundSource.PLAYERS, 1.0F, 0.6F);
		});
		later(player, level, BomuTimes.BREATH_END, BomuPose.NONE, () -> BomuPose.clear(player, BomuPose.BREATH));
		return true;
	}

	private static boolean kick(ServerPlayer player, ServerLevel level) {
		Vec3 look = player.getLookAngle();
		Vec3 flat = new Vec3(look.x, 0, look.z);
		if (flat.lengthSqr() < 1.0E-4) {
			flat = Vec3.directionFromRotation(0, player.getYRot());
		}
		flat = flat.normalize();
		BomuPose.set(player, BomuPose.KICK_DASH, BomuTimes.KICK_WIND + BomuTimes.KICK_DASH);
		KICKS.put(player.getUUID(), new Kick(level, player.getUUID(), flat, haki(player)));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.8F, 0.7F);
		return true;
	}

	private static boolean kibaku(ServerPlayer player, ServerLevel level) {
		int ticks = BomuConfig.get().kibakuChargeTicks;
		BomuPose.set(player, BomuPose.KIBAKU_CHARGE, ticks);
		CHARGES.put(player.getUUID(), new Charge(level, player.getUUID(), ticks, haki(player)));
		player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks + 2, 3, false, false, false));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TNT_PRIMED, SoundSource.PLAYERS, 1.5F, 0.7F);
		return true;
	}

	// ------------------------------------------------------------------ tick serveur

	private static void tick(MinecraftServer server) {
		if (!server.tickRateManager().runsNormally()) {
			return;   // /tick freeze : les techniques se figent avec le monde
		}
		if (!DELAYS.isEmpty()) {
			List<Delay> due = new ArrayList<>();
			for (Iterator<Delay> it = DELAYS.iterator(); it.hasNext();) {
				Delay d = it.next();
				if (d.level.getGameTime() >= d.at) {
					it.remove();
					due.add(d);
				}
			}
			for (Delay d : due) {
				ServerPlayer p = server.getPlayerList().getPlayer(d.owner);
				if (d.pose == BomuPose.NONE ? p != null : active(p, d.level) && BomuPose.pose(p) == d.pose) {
					d.run.run();
				}
			}
		}
		for (Iterator<Shot> it = SHOTS.iterator(); it.hasNext();) {
			if (!it.next().tick()) {
				it.remove();
			}
		}
		for (Iterator<Breath> it = BREATHS.iterator(); it.hasNext();) {
			if (!it.next().tick()) {
				it.remove();
			}
		}
		for (Iterator<Kick> it = KICKS.values().iterator(); it.hasNext();) {
			if (!it.next().tick()) {
				it.remove();
			}
		}
		for (Iterator<Charge> it = CHARGES.values().iterator(); it.hasNext();) {
			if (!it.next().tick()) {
				it.remove();
			}
		}
		for (Iterator<Punch> it = PUNCHES.iterator(); it.hasNext();) {
			it.next().run();
			it.remove();
		}
	}

	// ------------------------------------------------------------------ explosion

	/**
	 * Explosion : effet 3D (BomuFxPayload), quelques braises, dégâts de zone (jamais sur le lanceur), recul, cratère.
	 * @param hit si non nul, ennemis déjà touchés par la même technique : ils ne reprennent pas de dégâts (seulement le recul).
	 */
	private static void explode(ServerLevel level, UUID owner, Vec3 c, double radius, double baseDamage, boolean big, boolean haki,
			double crater, Set<UUID> hit) {
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(owner);
		float dmg = damage(player, baseDamage);

		int flags = (haki ? BomuFxPayload.HAKI : 0) | (big ? BomuFxPayload.BIG : 0) | (radius >= 2.4 ? BomuFxPayload.SCORCH : 0);
		sendFx(level, new BomuFxPayload(BomuFxPayload.EXPLOSION, c.x, c.y, c.z, 0, 0, 0, (float) radius, flags,
				player == null ? -1 : player.getId(), level.getRandom().nextInt()));
		level.playSound(null, c.x, c.y, c.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS,
				(float) Math.min(6.0, 1.5 + radius * 0.5), (float) Math.max(0.5, 1.2 - radius * 0.1));
		// braises vanilla : pas pour le lanceur s'il est au cœur de l'explosion (elles couvriraient tout son écran)
		embers(level, c, radius, haki, player != null && player.getEyePosition().distanceTo(c) < radius + 1.0 ? player : null);

		AABB box = new AABB(c, c).inflate(radius * 1.2);
		for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box, e -> canTarget(owner, e))) {
			Vec3 center = target.position().add(0, target.getBbHeight() * 0.5, 0);
			double dist = center.distanceTo(c);
			if (dist > radius * 1.2) {
				continue;
			}
			double falloff = Math.max(0.3, 1.0 - dist / (radius * 1.2));
			if (hit == null || hit.add(target.getUUID())) {
				target.hurtServer(level, level.damageSources().explosion(null, player), (float) (dmg * falloff));
			}
			Vec3 away = center.subtract(c);
			away = away.lengthSqr() < 1.0E-4 ? new Vec3(0, 1, 0) : away.normalize();
			double force = Math.min(2.6, 0.4 + falloff * (1.0 + radius * 0.12));
			target.push(away.x * force, 0.25 + 0.35 * falloff, away.z * force);
			target.needsSync = true;
		}
		if (crater > 0.0) {
			destroy(level, c, crater);
		}
	}

	/** Braises et étincelles (particules vanilla) en complément du feu 3D dessiné par les clients. */
	private static void embers(ServerLevel level, Vec3 c, double radius, boolean haki, ServerPlayer except) {
		RandomSource rnd = level.getRandom();
		int n = (int) Math.min(40, 8 + radius * 4);
		for (int i = 0; i < n; i++) {
			double x = rnd.nextDouble() * 2.0 - 1.0;
			double y = rnd.nextDouble() * 1.4 - 0.2;
			double z = rnd.nextDouble() * 2.0 - 1.0;
			double len = Math.sqrt(x * x + y * y + z * z);
			if (len < 1.0E-3) {
				continue;
			}
			particles(level, except, ParticleTypes.FLAME, c.x, c.y, c.z, 0, x / len, y / len, z / len, 0.2 + radius * 0.06 * rnd.nextDouble());
		}
		ParticleOptions dust = haki ? HAKI_RED : ORANGE;
		particles(level, except, dust, c.x, c.y, c.z, (int) (4 + radius * 2), radius * 0.3, radius * 0.25, radius * 0.3, 0.0);
		particles(level, except, ParticleTypes.LAVA, c.x, c.y + 0.3, c.z, (int) (3 + radius), radius * 0.25, radius * 0.2, radius * 0.25, 0.0);
	}

	private static void destroy(ServerLevel level, Vec3 c, double radius) {
		BomuConfig cfg = BomuConfig.get();
		if (!cfg.destroyBlocks) {
			return;
		}
		BlockPos center = BlockPos.containing(c);
		int r = (int) Math.ceil(radius);
		double r2 = radius * radius;
		for (int dx = -r; dx <= r; dx++) {
			for (int dy = -r; dy <= r; dy++) {
				for (int dz = -r; dz <= r; dz++) {
					if (dx * dx + dy * dy + dz * dz > r2) {
						continue;
					}
					BlockPos pos = center.offset(dx, dy, dz);
					if (!level.isLoaded(pos) || minepiece.noah.world.shells.ShellsTownProtection.isProtected(level, pos)) {
						continue;
					}
					BlockState state = level.getBlockState(pos);
					if (state.isAir() || !state.getFluidState().isEmpty()) {
						continue;
					}
					float hardness = state.getDestroySpeed(level, pos);
					if (hardness < 0.0F || hardness > cfg.maxBlockHardness || (!cfg.destroyBlockEntities && state.hasBlockEntity())) {
						continue;
					}
					level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
				}
			}
		}
	}

	private static boolean solid(ServerLevel level, Vec3 p) {
		BlockPos bp = BlockPos.containing(p);
		return !level.getBlockState(bp).getCollisionShape(level, bp).isEmpty();
	}

	// ------------------------------------------------------------------ W : Nose Fancy Cannon

	/** Petite bombe du Nose Fancy Cannon : file en cloche (légère gravité) et explose au premier bloc ou ennemi touché. */
	private static final class Shot {
		final ServerLevel level;
		final UUID owner;
		final BomuVisual visual;
		final boolean haki;
		Vec3 velocity;
		Vec3 pos;
		int life = NOSE_LIFE;

		Shot(ServerLevel level, UUID owner, Vec3 pos, Vec3 velocity, boolean haki) {
			this.level = level;
			this.owner = owner;
			this.pos = pos;
			this.velocity = velocity;
			this.haki = haki;
			this.visual = BomuVisual.create(level, pos, 0.5, haki);
		}

		boolean tick() {
			if (life-- <= 0) {
				return detonate(pos, null);
			}
			velocity = velocity.add(0, -NOSE_GRAVITY, 0);
			int steps = Math.max(1, (int) Math.ceil(velocity.length() / 0.4));
			Vec3 step = velocity.scale(1.0 / steps);
			for (int i = 0; i < steps; i++) {
				Vec3 next = pos.add(step);
				if (!level.isLoaded(BlockPos.containing(next))) {
					visual.remove();
					return false;
				}
				boolean blocked = solid(level, next);
				List<LivingEntity> touched = blocked ? List.of() : level.getEntitiesOfClass(LivingEntity.class, new AABB(next, next).inflate(0.55),
						e -> canTarget(owner, e));
				if (!touched.isEmpty()) {
					// coup direct : la cible touchée prend les dégâts complets, l'explosion ne la retouche pas
					LivingEntity target = touched.get(0);
					ServerPlayer p = level.getServer().getPlayerList().getPlayer(owner);
					target.hurtServer(level, level.damageSources().explosion(null, p), damage(p, BomuConfig.get().noseDamage));
					Set<UUID> hit = new HashSet<>();
					hit.add(target.getUUID());
					return detonate(next, hit);
				}
				if (blocked) {
					return detonate(pos, null);
				}
				pos = next;
			}
			visual.move(pos);
			// étincelles de la mèche (pas les premiers ticks : elles masqueraient la vue en 1re personne)
			if (life < NOSE_LIFE - 2) {
				Vec3 back = velocity.normalize().scale(-0.3);
				level.sendParticles(haki ? HAKI_BLACK : ParticleTypes.SMOKE, pos.x + back.x, pos.y + back.y + 0.15, pos.z + back.z, 1, 0.02, 0.02, 0.02, 0.0);
				level.sendParticles(ParticleTypes.SMALL_FLAME, pos.x, pos.y + 0.25, pos.z, 1, 0.03, 0.03, 0.03, 0.01);
			}
			return true;
		}

		private boolean detonate(Vec3 at, Set<UUID> hit) {
			visual.remove();
			BomuConfig cfg = BomuConfig.get();
			explode(level, owner, at, cfg.noseRadius, cfg.noseDamage, false, haki, Math.min(cfg.noseRadius, 4.0) * 0.75, hit);
			return false;
		}
	}

	// ------------------------------------------------------------------ X : Breeze Breath Bomb

	/** Souffle : le nuage d'air (dessiné par les clients) s'étale en cône pendant BREATH_TRAVEL ticks, puis s'embrase en chapelet. */
	private static final class Breath {
		final ServerLevel level;
		final UUID owner;
		final Vec3 origin;
		final Vec3 dir;
		final boolean haki;
		final Set<UUID> hit = new HashSet<>();
		final Vec3[] bursts = new Vec3[BomuTimes.BREATH_BURSTS];
		int age = 0;

		Breath(ServerLevel level, UUID owner, Vec3 origin, Vec3 dir, boolean haki) {
			this.level = level;
			this.owner = owner;
			this.origin = origin;
			this.dir = dir.normalize();
			this.haki = haki;
			double range = BomuConfig.get().breathRange;
			Vec3 right = new Vec3(-this.dir.z, 0, this.dir.x);
			right = right.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : right.normalize();
			RandomSource rnd = level.getRandom();
			int n = BomuTimes.BREATH_BURSTS;
			for (int i = 0; i < n; i++) {
				double d = range * (0.3 + 0.7 * i / (n - 1.0));
				double side = (i % 2 == 0 ? 1 : -1) * (i == 0 ? 0 : d * Math.tan(BREATH_HALF_ANGLE) * 0.45) * (0.6 + rnd.nextDouble() * 0.4);
				Vec3 p = origin.add(this.dir.scale(d)).add(right.scale(side));
				// le souffle s'arrête au premier mur
				for (double t = 0.5; t <= d; t += 0.5) {
					Vec3 q = origin.add(this.dir.scale(t));
					if (solid(level, q)) {
						p = origin.add(this.dir.scale(Math.max(0.5, t - 0.5)));
						break;
					}
				}
				bursts[i] = p;
			}
		}

		boolean tick() {
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(owner);
			if (!active(p, level)) {
				return false;
			}
			if (age >= BomuTimes.BREATH_TRAVEL) {
				int i = age - BomuTimes.BREATH_TRAVEL;
				if (i >= bursts.length) {
					return false;
				}
				double radius = 2.2 + 0.35 * i;
				explode(level, owner, bursts[i], radius, BomuConfig.get().breathDamage, false, haki, radius * 0.6, hit);
			} else if (age % 2 == 0) {
				double front = BomuConfig.get().breathRange * (age + 1) / BomuTimes.BREATH_TRAVEL;
				Vec3 q = origin.add(dir.scale(front * 0.8));
				particles(level, p, ParticleTypes.CLOUD, q.x, q.y, q.z, 2, front * 0.12, front * 0.08, front * 0.12, 0.02);
			}
			age++;
			return true;
		}
	}

	// ------------------------------------------------------------------ C : Bomu Kick

	/** Appel accroupi, puis ruée droit devant ; au premier ennemi touché, coup de pied explosif et grosse projection. */
	private static final class Kick {
		final ServerLevel level;
		final UUID owner;
		final Vec3 dir;
		final boolean haki;
		int age = 0;

		Kick(ServerLevel level, UUID owner, Vec3 dir, boolean haki) {
			this.level = level;
			this.owner = owner;
			this.dir = dir;
			this.haki = haki;
		}

		boolean tick() {
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(owner);
			if (!active(p, level)) {
				return false;
			}
			age++;
			p.fallDistance = 0;
			if (age <= BomuTimes.KICK_WIND) {
				// appel : le joueur se ramasse, la jambe droite s'embrase
				p.setDeltaMovement(p.getDeltaMovement().multiply(0.2, 1.0, 0.2));
				sendMotion(p);
				Vec3 foot = p.position().add(0, 0.3, 0);
				level.sendParticles(ParticleTypes.SMALL_FLAME, foot.x, foot.y, foot.z, 2, 0.15, 0.1, 0.15, 0.01);
				if (age == BomuTimes.KICK_WIND) {
					level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BREEZE_JUMP, SoundSource.PLAYERS, 1.0F, 0.8F);
					// la jambe d'appui explose pour lancer la ruée : petite bouffée de feu derrière le joueur (effet seul, sans dégâts)
					sendFx(level, new BomuFxPayload(BomuFxPayload.EXPLOSION, p.getX() - dir.x * 0.7, p.getY() + 0.3, p.getZ() - dir.z * 0.7, 0, 0, 0,
							0.9F, haki ? BomuFxPayload.HAKI : 0, p.getId(), level.getRandom().nextInt()));
				}
				return true;
			}
			BomuConfig cfg = BomuConfig.get();
			Vec3 front = p.position().add(dir.scale(0.9)).add(0, 0.9, 0);
			LivingEntity target = null;
			double best = Double.MAX_VALUE;
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().expandTowards(dir.scale(1.6)).inflate(0.6),
					e -> canTarget(owner, e))) {
				double d = e.distanceToSqr(p);
				if (d < best) {
					best = d;
					target = e;
				}
			}
			if (target != null) {
				strike(p);
				Vec3 at = target.position().add(0, target.getBbHeight() * 0.45, 0).add(dir.scale(-0.4));
				// le coup direct : dégâts complets à la cible, puis l'explosion autour (la cible n'en reprend pas)
				Set<UUID> hit = new HashSet<>();
				hit.add(target.getUUID());
				target.hurtServer(level, level.damageSources().explosion(null, p), damage(p, cfg.kickDamage));
				explode(level, owner, at, cfg.kickRadius, cfg.kickDamage * 0.5, false, haki, cfg.kickRadius * 0.5, hit);
				target.push(dir.x * 2.6, 0.7, dir.z * 2.6);
				target.needsSync = true;
				p.setDeltaMovement(dir.scale(-0.35).add(0, 0.2, 0));
				sendMotion(p);
				return false;
			}
			if (age > BomuTimes.KICK_WIND + BomuTimes.KICK_DASH || solid(level, front)) {
				// rien touché : la jambe explose quand même dans le vide au bout de la ruée (plus petite)
				strike(p);
				explode(level, owner, p.position().add(dir.scale(1.0)).add(0, 0.9, 0), cfg.kickRadius * 0.7, cfg.kickDamage * 0.4, false,
						haki, cfg.kickRadius * 0.35, null);
				p.setDeltaMovement(p.getDeltaMovement().multiply(0.2, 1.0, 0.2));
				sendMotion(p);
				return false;
			}
			p.setDeltaMovement(dir.x * KICK_SPEED, Math.max(p.getDeltaMovement().y, 0.02), dir.z * KICK_SPEED);
			sendMotion(p);
			// la jambe en feu : traînée de braises au niveau du pied
			Vec3 foot = p.position().add(dir.scale(0.4)).add(0, 0.35, 0);
			level.sendParticles(ParticleTypes.FLAME, foot.x, foot.y, foot.z, 3, 0.12, 0.12, 0.12, 0.02);
			level.sendParticles(haki ? HAKI_BLACK : ORANGE, foot.x, foot.y, foot.z, 1, 0.12, 0.08, 0.12, 0.0);
			level.sendParticles(ParticleTypes.SMOKE, foot.x - dir.x, foot.y, foot.z - dir.z, 2, 0.2, 0.1, 0.2, 0.01);
			return true;
		}

		private void strike(ServerPlayer p) {
			BomuPose.set(p, BomuPose.KICK_STRIKE, BomuTimes.KICK_STRIKE);
			later(p, level, BomuTimes.KICK_STRIKE, BomuPose.NONE, () -> BomuPose.clear(p, BomuPose.KICK_STRIKE));
			level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.2F, 0.7F);
		}
	}

	// ------------------------------------------------------------------ V : Kibaku

	/** Charge du Kibaku : les braises sont aspirées vers le corps, la mèche siffle de plus en plus vite, puis tout explose. */
	private static final class Charge {
		final ServerLevel level;
		final UUID owner;
		final int total;
		final boolean haki;
		int age = 0;

		Charge(ServerLevel level, UUID owner, int total, boolean haki) {
			this.level = level;
			this.owner = owner;
			this.total = total;
			this.haki = haki;
		}

		boolean tick() {
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(owner);
			if (!active(p, level)) {
				if (p != null) {
					p.removeEffect(MobEffects.SLOWNESS);
					BomuPose.clear(p, BomuPose.KIBAKU_CHARGE);
				}
				return false;
			}
			Vec3 c = p.position().add(0, p.getBbHeight() * 0.5, 0);
			RandomSource rnd = level.getRandom();
			double k = (double) age / Math.max(1, total);
			if (age >= total) {
				BomuConfig cfg = BomuConfig.get();
				BomuPose.set(p, BomuPose.KIBAKU_BLAST, BomuTimes.KIBAKU_BLAST);
				later(p, level, BomuTimes.KIBAKU_BLAST, BomuPose.NONE, () -> BomuPose.clear(p, BomuPose.KIBAKU_BLAST));
				explode(level, owner, c, cfg.kibakuRadius, cfg.kibakuDamage, true, haki, cfg.kibakuCraterRadius, null);
				level.playSound(null, c.x, c.y, c.z, SoundEvents.DRAGON_FIREBALL_EXPLODE, SoundSource.PLAYERS, 3.0F, 0.6F);
				level.playSound(null, c.x, c.y, c.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 4.0F, 0.5F);
				p.removeEffect(MobEffects.SLOWNESS);
				FALL_SAFE.put(owner, level.getGameTime() + 60);
				FruitAbilities.startCooldown(p, KIBAKU, DevilFruit.BOMU_BOMU_NO_MI.cooldownTicks(KIBAKU));
				return false;
			}
			// corps qui chauffe : quelques braises aspirées vers le joueur (le reste est dessiné par les clients)
			int n = 1 + (int) (k * 4);
			for (int i = 0; i < n; i++) {
				double a = rnd.nextDouble() * Math.PI * 2.0;
				double y = (rnd.nextDouble() - 0.3) * 2.2;
				double r = 2.5 + rnd.nextDouble() * 1.5;
				double x = Math.cos(a) * r, z = Math.sin(a) * r;
				particles(level, p, ParticleTypes.FLAME, c.x + x, c.y + y, c.z + z, 0, -x, -y, -z, 0.09);
			}
			if (rnd.nextDouble() < k) {
				particles(level, p, ParticleTypes.LAVA, c.x, c.y, c.z, 1, 0.3, 0.5, 0.3, 0.0);
			}
			// mèche : tic-tac qui accélère
			int period = Math.max(3, 12 - (int) (k * 10));
			if (age % period == 0) {
				level.playSound(null, c.x, c.y, c.z, SoundEvents.CREEPER_PRIMED, SoundSource.PLAYERS, 0.9F, (float) (0.8 + k * 0.9));
			}
			age++;
			return true;
		}
	}

	// ------------------------------------------------------------------ passif

	/** Petite explosion déclenchée par un coup au corps-à-corps (Corps explosif). */
	private static final class Punch {
		final ServerLevel level;
		final UUID owner;
		final Vec3 at;
		final boolean haki;

		Punch(ServerLevel level, UUID owner, Vec3 at, boolean haki) {
			this.level = level;
			this.owner = owner;
			this.at = at;
			this.haki = haki;
		}

		void run() {
			ServerPlayer player = level.getServer().getPlayerList().getPlayer(owner);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.6F, 1.5F);
			sendFx(level, new BomuFxPayload(BomuFxPayload.EXPLOSION, at.x, at.y, at.z, 0, 0, 0, 1.1F, haki ? BomuFxPayload.HAKI : 0,
					player == null ? -1 : player.getId(), level.getRandom().nextInt()));
			level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 6, 0.2, 0.2, 0.2, 0.06);
			float dmg = damage(player, BomuConfig.get().punchDamage);
			for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(PUNCH_RADIUS),
					e -> canTarget(owner, e))) {
				target.hurtServer(level, level.damageSources().explosion(null, player), dmg);
			}
		}
	}

	/** Fin d'un geste : run part au temps at si le lanceur garde la pose (NONE : toujours, tant qu'il est connecté). */
	private record Delay(UUID owner, ServerLevel level, long at, int pose, Runnable run) {}
}
