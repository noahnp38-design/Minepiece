package minepiece.noah.ability.bara;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.ability.DemonCurse;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.stats.StatSystem;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Bara Bara no Mi (Baggy) : le corps se sépare en morceaux. Tout est décidé ici, côté serveur ; les clients reçoivent la
 * technique en cours (attachement BARA) et animent le vrai modèle du joueur (avec son skin) : voir client/bara.
 *
 * Page 1 : Poing fusée, Rafale de membres, Corps morcelé (appuyer de nouveau pour se rassembler).
 * Page 2 : Bara Bara Festival, Bara Bara Car, Tornade Bara Bara.
 * Passif : les lames (épées, haches, sabres) ne font presque rien (90 %), sauf avec le Haki de l'Armement ; les coups
 * contondants, les explosions, la chute... restent normaux. Les limites des fruits (eau, granit marin) s'appliquent.
 * Chaque technique se débloque à un niveau (config/minepiece-bara.json).
 */
public final class BaraAbilities {
	/** Technique en cours, par joueur (serveur). */
	private static final class Active {
		BaraState state;
		Level level;
		final Set<UUID> hit = new HashSet<>();
		LivingEntity rocketTarget;
		boolean hadFlight;
		boolean wasFlying;
	}

	private static final Map<UUID, Active> ACTIVE = new HashMap<>();
	private static final DustParticleOptions RED = new DustParticleOptions(0xD8301E, 1.2F);
	private static final DustParticleOptions ORANGE = new DustParticleOptions(0xFF8A2A, 1.0F);

	private BaraAbilities() {}

	public static void init() {
		ServerLifecycleEvents.SERVER_STARTING.register(server -> BaraConfig.load());
		BaraConfig.load();
		ServerTickEvents.END_SERVER_TICK.register(BaraAbilities::tick);
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
			ACTIVE.remove(newPlayer.getUUID());
			newPlayer.removeAttached(ModAttachments.BARA);
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer p) forget(p);
		});
	}

	/** La recharge du Corps morcelé démarre quand il se termine. */
	public static boolean delayedCooldown(int slot) {
		return slot == 2;
	}

	public static boolean isScattered(Player p) {
		BaraState s = p.getAttached(ModAttachments.BARA);
		return s != null && s.action() == BaraState.SCATTER;
	}

	// ------------------------------------------------------------------ lancement

	public static boolean cast(ServerPlayer player, ServerLevel level, int slot) {
		BaraConfig c = BaraConfig.get();
		Active cur = ACTIVE.get(player.getUUID());
		// Corps morcelé en cours : la touche le termine (les morceaux se rassemblent)
		if (cur != null && cur.state.action() == BaraState.SCATTER) {
			if (slot == 2) {
				endScatter(player, cur, true);
			} else {
				player.sendSystemMessage(Component.literal("Rassemble d'abord ton corps (touche du Corps morcelé)."), true);
			}
			return false;
		}
		if (cur != null && cur.state.action() != BaraState.SPLIT) {
			return false;   // une technique à la fois
		}
		int need = c.unlockLevels[slot];
		if (ModAttachments.level(player).level() < need) {
			player.sendSystemMessage(Component.literal("§7" + DevilFruit.BARA_BARA_NO_MI.abilityName(slot)
					+ " : maîtrise du fruit insuffisante (niveau " + need + " requis)."), true);
			return false;
		}
		int action = switch (slot) {
			case 0 -> BaraState.ROCKET;
			case 1 -> BaraState.BARRAGE;
			case 2 -> BaraState.SCATTER;
			case 3 -> BaraState.FESTIVAL;
			case 4 -> BaraState.CAR;
			default -> BaraState.TORNADO;
		};
		Active a = new Active();
		a.level = level;
		// dist : portée du poing, ou rayon de rotation des morceaux (pour l'animation côté client)
		double radius = switch (action) {
			case BaraState.BARRAGE -> c.barrageRadius;
			case BaraState.FESTIVAL -> c.festivalRadius * 0.75;
			case BaraState.TORNADO -> c.tornadoRadius * 0.7;
			default -> c.rocketRange;
		};
		a.state = new BaraState(action, level.getGameTime(), player.getYRot(), player.getXRot(), (float) radius,
				player.getX(), player.getY(), player.getZ());
		ACTIVE.put(player.getUUID(), a);
		player.setAttached(ModAttachments.BARA, a.state);
		// séparation : spirales rouges et orangées, bruit sec
		burst(level, player.position().add(0, 1.2, 0), 14);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 1.0F, 0.7F);
		if (action == BaraState.SCATTER) {
			a.hadFlight = player.getAbilities().mayfly;
			a.wasFlying = player.getAbilities().flying;
			player.getAbilities().mayfly = true;
			player.getAbilities().flying = true;
			player.onUpdateAbilities();
			player.sendSystemMessage(Component.literal("§cCorps morcelé §7: vole librement autour de tes pieds. Appuie de nouveau pour te rassembler."), true);
		}
		if (action == BaraState.TORNADO) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.PLAYERS, 1.6F, 0.6F);
		}
		return true;
	}

	// ------------------------------------------------------------------ boucle serveur

	private static void tick(MinecraftServer server) {
		if (ACTIVE.isEmpty()) return;
		BaraConfig c = BaraConfig.get();
		Iterator<Map.Entry<UUID, Active>> it = ACTIVE.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, Active> e = it.next();
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			Active a = e.getValue();
			if (p == null || !p.isAlive() || p.level() != a.level || p.getAttached(ModAttachments.FRUIT) != DevilFruit.BARA_BARA_NO_MI
					|| DemonCurse.isSuppressed(p)) {
				if (p != null) restore(p, a);
				it.remove();
				continue;
			}
			ServerLevel level = (ServerLevel) p.level();
			int t = (int) (level.getGameTime() - a.state.start());
			int length = BaraState.length(a.state.action(), c.scatterTicks);
			switch (a.state.action()) {
				case BaraState.ROCKET -> tickRocket(p, level, a, t, c);
				case BaraState.BARRAGE -> {
					if (t >= 8 && t <= 52 && t % 4 == 0) ring(p, level, a, c.barrageRadius * 0.35, c.barrageRadius + 1.0, (float) c.barrageDamage, 0.4, false);
					if (t % 6 == 0 && t > 6 && t < 54) level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.6F, 1.4F);
				}
				case BaraState.SCATTER -> {
					Vec3 anchor = new Vec3(a.state.ax(), a.state.ay(), a.state.az());
					double d = p.position().distanceTo(anchor);
					if (d > c.scatterRadius) {
						// le haut du corps reste lié aux pieds : il est ramené dans la zone
						Vec3 pull = anchor.subtract(p.position()).normalize().scale(0.25 + (d - c.scatterRadius) * 0.2);
						p.setDeltaMovement(p.getDeltaMovement().scale(0.5).add(pull));
						p.needsSync = true;
						if (d > c.scatterRadius + 3) p.teleportTo(anchor.x, anchor.y + 1.0, anchor.z);
					}
					p.resetFallDistance();
					if (t % 10 == 0) level.sendParticles(RED, anchor.x, anchor.y + 0.9, anchor.z, 3, 0.2, 0.1, 0.2, 0.0);
					if (t >= length) {
						endScatter(p, a, false);
						continue;
					}
				}
				case BaraState.FESTIVAL -> {
					if (t >= 10 && t <= 60 && t % 4 == 0) ring(p, level, a, 0.0, c.festivalRadius, (float) c.festivalDamage, 0.5, false);
					if (t % 5 == 0 && t > 8 && t < 62) level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.7F, 1.2F + (t % 10) * 0.03F);
				}
				case BaraState.CAR -> tickCar(p, level, a, t, c);
				case BaraState.TORNADO -> {
					if (t >= 15 && t <= 105 && t % 5 == 0) {
						ring(p, level, a, 0.0, c.tornadoRadius, (float) c.tornadoDamage, 0.0, true);
						for (int k = 0; k < 3; k++) {
							double ang = (t * 0.45 + k * Mth.TWO_PI / 3);
							double r = c.tornadoRadius * (0.4 + 0.3 * k);
							level.sendParticles(ParticleTypes.CLOUD, p.getX() + Math.cos(ang) * r, p.getY() + 0.5 + k, p.getZ() + Math.sin(ang) * r, 2, 0.2, 0.2, 0.2, 0.02);
						}
					}
					if (t % 10 == 0 && t < 105) level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BREEZE_IDLE_GROUND, SoundSource.PLAYERS, 1.2F, 0.8F);
					if (t == 105) burst(level, p.position().add(0, 1.2, 0), 30);
				}
				default -> {}
			}
			if (a.state.action() != BaraState.SCATTER && t >= length) {
				if (a.state.action() != BaraState.SPLIT && a.state.action() != BaraState.REASSEMBLE) {
					burst(level, p.position().add(0, 1.2, 0), 10);                         // réassemblage
					level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 1.0F, 1.3F);
				}
				p.removeAttached(ModAttachments.BARA);
				it.remove();
			}
		}
	}

	private static void tickRocket(ServerPlayer p, ServerLevel level, Active a, int t, BaraConfig c) {
		if (t == BaraState.ROCKET_LAUNCH) {
			Vec3 from = p.getEyePosition().add(0, -0.35, 0);
			Vec3 dir = Vec3.directionFromRotation(a.state.pitch(), a.state.yaw());
			Vec3 to = from.add(dir.scale(c.rocketRange));
			BlockHitResult block = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
			if (block.getType() != HitResult.Type.MISS) to = block.getLocation();
			EntityHitResult hit = ProjectileUtil.getEntityHitResult(p, from, to, new AABB(from, to).inflate(1.0),
					e -> e instanceof LivingEntity && e != p && e.isAlive() && !e.isSpectator() && e.isPickable(), from.distanceToSqr(to));
			float dist = (float) from.distanceTo(hit != null ? hit.getLocation() : to);
			a.rocketTarget = hit != null ? (LivingEntity) hit.getEntity() : null;
			a.state = a.state.withDist(Math.max(1.0F, dist));
			p.setAttached(ModAttachments.BARA, a.state);
			level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 0.9F, 1.3F);
		}
		if (t == BaraState.ROCKET_REACH) {
			Vec3 dir = Vec3.directionFromRotation(a.state.pitch(), a.state.yaw());
			Vec3 fist = p.getEyePosition().add(0, -0.35, 0).add(dir.scale(a.state.dist()));
			LivingEntity target = a.rocketTarget;
			if (target != null && target.isAlive() && target.position().distanceTo(fist) < 3.5) {
				if (target.hurtServer(level, p.damageSources().playerAttack(p), (float) c.rocketDamage)) {
					target.push(dir.x * 0.8, 0.25, dir.z * 0.8);
					target.needsSync = true;
				}
				level.sendParticles(ParticleTypes.CRIT, fist.x, fist.y, fist.z, 14, 0.3, 0.3, 0.3, 0.4);
				level.playSound(null, fist.x, fist.y, fist.z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.2F, 0.9F);
			} else {
				level.sendParticles(ParticleTypes.POOF, fist.x, fist.y, fist.z, 4, 0.1, 0.1, 0.1, 0.02);
			}
			level.sendParticles(ORANGE, fist.x, fist.y, fist.z, 10, 0.25, 0.25, 0.25, 0.0);
		}
	}

	private static void tickCar(ServerPlayer p, ServerLevel level, Active a, int t, BaraConfig c) {
		if (t < 8 || t > 48) return;
		Vec3 dir = Vec3.directionFromRotation(0, p.getYRot());
		Vec3 v = p.getDeltaMovement();
		p.setDeltaMovement(dir.x * c.carSpeed, Math.min(v.y, 0.1), dir.z * c.carSpeed);
		p.needsSync = true;
		p.resetFallDistance();
		if (t % 2 == 0) level.sendParticles(ParticleTypes.CLOUD, p.getX() - dir.x * 0.6, p.getY() + 0.1, p.getZ() - dir.z * 0.6, 2, 0.2, 0.05, 0.2, 0.01);
		if (t % 4 == 0) level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.MINECART_RIDING, SoundSource.PLAYERS, 0.4F, 1.6F);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().move(dir.scale(0.8)).inflate(0.6), e -> e != p && e.isAlive())) {
			if (e instanceof Player pl && (pl.isCreative() || pl.isSpectator())) continue;
			if (a.hit.add(e.getUUID()) && e.hurtServer(level, p.damageSources().playerAttack(p), (float) c.carDamage)) {
				e.push(dir.x * 1.2, 0.5, dir.z * 1.2);
				e.needsSync = true;
				level.sendParticles(ParticleTypes.CRIT, e.getX(), e.getY() + 1, e.getZ(), 12, 0.3, 0.3, 0.3, 0.3);
				level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.8F);
			}
		}
		if (p.horizontalCollision) {
			// collision : la voiture se disloque, le corps se rassemble aussitôt
			level.sendParticles(ParticleTypes.EXPLOSION, p.getX(), p.getY() + 0.5, p.getZ(), 1, 0, 0, 0, 0);
			Active cur = ACTIVE.get(p.getUUID());
			if (cur != null) {
				cur.state = new BaraState(BaraState.CAR, level.getGameTime() - 49, cur.state.yaw(), cur.state.pitch(), 0, 0, 0, 0);
				p.setAttached(ModAttachments.BARA, cur.state);
			}
		}
	}

	/** Dégâts autour du joueur (anneau entre rMin et rMax), une fois par passage. */
	private static void ring(ServerPlayer p, ServerLevel level, Active a, double rMin, double rMax, float damage, double knock, boolean pull) {
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(rMax, 2.5, rMax), e -> e != p && e.isAlive())) {
			if (e instanceof Player pl && (pl.isCreative() || pl.isSpectator())) continue;
			Vec3 to = e.position().subtract(p.position());
			double d = to.horizontalDistance();
			if (d > rMax || d < rMin) continue;
			if (e.hurtServer(level, p.damageSources().playerAttack(p), damage)) {
				Vec3 n = d > 0.01 ? new Vec3(to.x / d, 0, to.z / d) : Vec3.ZERO;
				if (pull) {
					e.push(-n.x * 0.35 - n.z * 0.25, 0.32, -n.z * 0.35 + n.x * 0.25);   // aspiré et soulevé par la tornade
				} else {
					e.push(n.x * knock, 0.12, n.z * knock);
				}
				e.needsSync = true;
				level.sendParticles(ParticleTypes.CRIT, e.getX(), e.getY() + e.getBbHeight() * 0.6, e.getZ(), 6, 0.2, 0.2, 0.2, 0.3);
			}
		}
	}

	private static void burst(ServerLevel level, Vec3 c, int n) {
		for (int i = 0; i < n; i++) {
			double ang = i * Mth.TWO_PI / n;
			level.sendParticles(i % 2 == 0 ? RED : ORANGE, c.x + Math.cos(ang) * 0.6, c.y + (i % 5) * 0.15 - 0.3, c.z + Math.sin(ang) * 0.6, 1, 0, 0, 0, 0);
		}
		level.sendParticles(ParticleTypes.POOF, c.x, c.y, c.z, 4, 0.3, 0.4, 0.3, 0.02);
	}

	// ------------------------------------------------------------------ fin, nettoyage

	private static void endScatter(ServerPlayer p, Active a, boolean byKey) {
		ServerLevel level = (ServerLevel) p.level();
		Vec3 anchor = new Vec3(a.state.ax(), a.state.ay(), a.state.az());
		restoreFlight(p, a);
		// le haut du corps rejoint les pieds : tout se rassemble
		p.teleportTo(anchor.x, anchor.y, anchor.z);
		p.resetFallDistance();
		a.state = new BaraState(BaraState.REASSEMBLE, level.getGameTime(), 0, 0, 0, anchor.x, anchor.y, anchor.z);
		p.setAttached(ModAttachments.BARA, a.state);
		burst(level, anchor.add(0, 1.0, 0), 20);
		level.playSound(null, anchor.x, anchor.y, anchor.z, SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 1.0F, 1.3F);
		FruitAbilities.startCooldown(p, 2, DevilFruit.BARA_BARA_NO_MI.cooldownTicks(2));
	}

	private static void restoreFlight(ServerPlayer p, Active a) {
		if (a.state.action() != BaraState.SCATTER) return;
		if (!p.isCreative() && !p.isSpectator()) {
			p.getAbilities().mayfly = a.hadFlight;
			p.getAbilities().flying = a.hadFlight && a.wasFlying;
			p.onUpdateAbilities();
		}
	}

	private static void restore(ServerPlayer p, Active a) {
		if (a.state.action() == BaraState.SCATTER) {
			restoreFlight(p, a);
			FruitAbilities.startCooldown(p, 2, DevilFruit.BARA_BARA_NO_MI.cooldownTicks(2));
		}
		p.removeAttached(ModAttachments.BARA);
	}

	/** Déconnexion, mort, changement de fruit... : le joueur retrouve toujours son corps normal. */
	public static void forget(ServerPlayer p) {
		Active a = ACTIVE.remove(p.getUUID());
		if (a != null) restore(p, a);
		else p.removeAttached(ModAttachments.BARA);
	}

	// ------------------------------------------------------------------ passif : insensible aux lames

	/** Appelé par LivingEntityMixin : réduit les dégâts tranchants subis par un utilisateur du Bara Bara no Mi. */
	public static float modifyDamage(LivingEntity target, ServerLevel level, DamageSource source, float amount) {
		if (!(target instanceof ServerPlayer p) || amount <= 0 || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
				|| p.getAttached(ModAttachments.FRUIT) != DevilFruit.BARA_BARA_NO_MI || DemonCurse.isSuppressed(p)) {
			return amount;
		}
		if (source.is(DamageTypeTags.IS_EXPLOSION) || source.is(DamageTypeTags.IS_PROJECTILE)) return amount;
		if (!(source.getDirectEntity() instanceof LivingEntity attacker) || source.getDirectEntity() != source.getEntity()) return amount;
		ItemStack weapon = attacker.getMainHandItem();
		boolean blade = StatSystem.isSword(weapon) || weapon.is(ItemTags.AXES);
		if (!blade) return amount;                                               // coups contondants : normaux
		if (attacker instanceof Player ap) {
			Integer flags = ap.getAttached(ModAttachments.HAKI_FLAGS);
			if (flags != null && (flags & 1) != 0) return amount;                // Haki de l'Armement : touche le vrai corps
		}
		if (minepiece.noah.ability.yami.YamiAbilities.touches(source)) return amount;   // ténèbres du Yami Yami no Mi : vrai corps
		// la lame passe entre les morceaux : le corps se sépare un instant
		level.sendParticles(RED, p.getX(), p.getY() + 1.0, p.getZ(), 8, 0.3, 0.3, 0.3, 0.0);
		level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.8F, 1.6F);
		if (!ACTIVE.containsKey(p.getUUID())) {
			Active a = new Active();
			a.level = level;
			a.state = new BaraState(BaraState.SPLIT, level.getGameTime(), 0, 0, 0, 0, 0, 0);
			ACTIVE.put(p.getUUID(), a);
			p.setAttached(ModAttachments.BARA, a.state);
		}
		return (float) (amount * (1.0 - BaraConfig.get().slashReduction));
	}

	/** Pour le client et les autres systèmes : technique en cours (ou null). */
	public static BaraState state(Entity e) {
		return e.getAttached(ModAttachments.BARA);
	}
}
