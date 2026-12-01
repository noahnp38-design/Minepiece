package minepiece.noah.ability.supa;

import java.util.ArrayDeque;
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
import minepiece.noah.network.SupaFxPayload;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Pouvoirs du Supa Supa no Mi (fruit Tailladant, Paramécia), fidèles à Daz Bones (Mr. 1). Tout est décidé par le
 * serveur ; les poses et les lames du corps (SupaPose -> client/supa) et les traits de coupe (SupaFxPayload) ne sont que de
 * l'affichage.
 *  W (0) Spider          : garde immobile, bras croisés, le corps devient d'acier (5 s) : -85 % de dégâts physiques, qui
 *                          frappe au corps-à-corps se coupe ; réappuyer sur W pour sortir de la garde. Recharge à la fin.
 *  X (1) Sparkling Daisy : mains et doigts en lames, poignets joints, ruée ; puis les coupes partent en éventail et
 *                          tranchent tout jusqu'à 16 blocs, ennemis et murs derrière eux.
 *  C (2) Atomic Spar     : bras croisés sur la poitrine, puis taille en X vers le bas : toute la zone devant (9 x 8 x 6)
 *                          est réduite en miettes.
 *  V (3) Spiral Hollow   : des lames circulaires tournent autour des avant-bras comme des scies ; ruée en rafale de
 *                          coups de poing qui déchiquettent tout (creuse un passage).
 * Haki de l'Armement : lames et coupes noires aux reflets rouges, dégâts x hakiMultiplier.
 * Réglages : config/minepiece-supa.json (SupaConfig), dont la coupe des blocs (jamais dans une zone protégée).
 */
public final class SupaAbilities {
	public static final int SPIDER = 0, DAISY = 1, SPAR = 2, SPIRAL = 3;

	private static final double POWER_PER_LEVEL = 0.02, MAX_POWER_BONUS = 1.0;
	private static final double LUNGE_SPEED = 1.4;
	private static final double SPIRAL_SPEED = 0.75;
	private static final int SPIRAL_INTERVAL = 3, SPIRAL_MAX_HITS = 10;
	private static final double FX_RANGE = 160.0;
	/** Blocs tranchés au plus par tick (tous les joueurs) ; les autres attendent le tick suivant (Atomic Spar). */
	private static final int MAX_CUTS_PER_TICK = 200;
	/** Blocs tranchés avec éclats et son (les suivants disparaissent sans effet, pour ne pas saturer). */
	private static final int FX_CUTS_PER_TICK = 16;

	private static final DustParticleOptions WHITE = new DustParticleOptions(0xF4F8FF, 1.4F);
	private static final DustParticleOptions BLUE = new DustParticleOptions(0x9FD2FF, 1.3F);
	private static final DustParticleOptions HAKI_BLACK = new DustParticleOptions(0x140E18, 1.6F);
	private static final DustParticleOptions HAKI_RED = new DustParticleOptions(0xB0142C, 1.3F);

	private static final List<Delay> DELAYS = new ArrayList<>();
	private static final Map<UUID, Guard> GUARDS = new HashMap<>();
	private static final Map<UUID, Lunge> LUNGES = new HashMap<>();
	private static final Map<UUID, Saw> SAWS = new HashMap<>();
	private static final List<Thorn> THORNS = new ArrayList<>();
	/** Blocs à réduire en miettes (Atomic Spar), traités au fil des ticks. */
	private static final ArrayDeque<Cut> CUT_QUEUE = new ArrayDeque<>();
	private static final Map<UUID, Long> FALL_SAFE = new HashMap<>();

	private static int cutsThisTick = 0;

	private SupaAbilities() {}

	public static void init() {
		SupaConfig.get();
		PayloadTypeRegistry.clientboundPlay().register(SupaFxPayload.TYPE, SupaFxPayload.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(SupaAbilities::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			DELAYS.clear();
			GUARDS.clear();
			LUNGES.clear();
			SAWS.clear();
			THORNS.clear();
			CUT_QUEUE.clear();
			FALL_SAFE.clear();
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> cancel(handler.getPlayer()));
		// pendant et juste après une ruée, pas de dégâts de chute
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer p
				&& source.is(DamageTypeTags.IS_FALL) && (LUNGES.containsKey(p.getUUID()) || SAWS.containsKey(p.getUUID())
						|| FALL_SAFE.getOrDefault(p.getUUID(), 0L) > p.level().getGameTime())));
	}

	public static boolean isSupa(ServerPlayer player) {
		return player.getAttached(ModAttachments.FRUIT) == DevilFruit.SUPA_SUPA_NO_MI && !DemonCurse.isSuppressed(player);
	}

	/** Le lanceur peut encore agir : vivant, dans ce monde, toujours le fruit, pas scellé par la Malédiction du Démon. */
	private static boolean active(ServerPlayer p, ServerLevel level) {
		return p != null && p.isAlive() && !p.isRemoved() && !p.isSpectator() && p.level() == level && isSupa(p) && !p.hasDisconnected();
	}

	static boolean haki(ServerPlayer p) {
		return p != null && HakiData.has(p, HakiData.F_ARM);
	}

	/** Dégâts réels : base x niveau du joueur x Haki de l'Armement (état vérifié au moment du coup). */
	private static float damage(ServerPlayer p, double base) {
		double d = base * (1.0 + Math.min(MAX_POWER_BONUS, ModAttachments.level(p).level() * POWER_PER_LEVEL));
		if (haki(p)) {
			d *= SupaConfig.get().hakiMultiplier;
		}
		return (float) d;
	}

	private static boolean canTarget(UUID owner, LivingEntity e) {
		return e.isAlive() && !e.isRemoved() && !e.isSpectator() && !e.getUUID().equals(owner)
				&& !(e instanceof Player pl && pl.isCreative());
	}

	/** La recharge de Spider part à la fin de la garde (pas à l'appui). */
	public static boolean delayedCooldown(int slot) {
		return slot == SPIDER;
	}

	/** Spider en cours (pour les tests). */
	public static boolean guarding(ServerPlayer player) {
		return GUARDS.containsKey(player.getUUID());
	}

	private static void sendMotion(ServerPlayer p) {
		p.connection.send(new ClientboundSetEntityMotionPacket(p));
	}

	private static void sendFx(ServerLevel level, SupaFxPayload fx) {
		for (ServerPlayer sp : level.players()) {
			if (sp.distanceToSqr(fx.x(), fx.y(), fx.z()) < FX_RANGE * FX_RANGE) {
				ServerPlayNetworking.send(sp, fx);
			}
		}
	}

	private static void later(ServerPlayer p, ServerLevel level, int ticks, int pose, Runnable run) {
		DELAYS.add(new Delay(p.getUUID(), level, level.getGameTime() + ticks, pose, run));
	}

	private static boolean busy(UUID id) {
		if (GUARDS.containsKey(id) || LUNGES.containsKey(id) || SAWS.containsKey(id)) {
			return true;
		}
		for (Delay d : DELAYS) {
			if (d.owner.equals(id) && d.pose != SupaPose.NONE) {
				return true;
			}
		}
		return false;
	}

	/** Direction horizontale du regard (jamais nulle). */
	private static Vec3 flatLook(ServerPlayer p) {
		Vec3 look = p.getLookAngle();
		Vec3 flat = new Vec3(look.x, 0, look.z);
		if (flat.lengthSqr() < 1.0E-4) {
			flat = Vec3.directionFromRotation(0, p.getYRot());
		}
		return flat.normalize();
	}

	// ------------------------------------------------------------------ lancement

	/** @return true si l'attaque démarre (la recharge est alors lancée par FruitAbilities, sauf Spider). */
	public static boolean cast(ServerPlayer player, ServerLevel level, int slot) {
		Guard guard = GUARDS.get(player.getUUID());
		if (guard != null) {
			if (slot == SPIDER) {
				endGuard(player);   // réappuyer sur W : sortie de la garde
				GUARDS.remove(player.getUUID());
			}
			return false;
		}
		if (busy(player.getUUID())) {
			return false;   // un geste est déjà en cours
		}
		return switch (slot) {
			case SPIDER -> spider(player, level);
			case DAISY -> daisy(player, level);
			case SPAR -> spar(player, level);
			case SPIRAL -> spiral(player, level);
			default -> false;
		};
	}

	/** Coupe les techniques en cours d'un joueur (déconnexion, mort, Malédiction du Démon...). */
	public static void cancel(ServerPlayer player) {
		UUID id = player.getUUID();
		DELAYS.removeIf(d -> d.owner.equals(id));
		if (GUARDS.remove(id) != null) {
			FruitAbilities.startCooldown(player, SPIDER, DevilFruit.SUPA_SUPA_NO_MI.cooldownTicks(SPIDER));
		}
		LUNGES.remove(id);
		SAWS.remove(id);
		FALL_SAFE.remove(id);
		if (player.hasEffect(MobEffects.SLOWNESS)) {
			player.removeEffect(MobEffects.SLOWNESS);
		}
		SupaPose.clear(player);
	}

	// ------------------------------------------------------------------ W : Spider

	private static boolean spider(ServerPlayer player, ServerLevel level) {
		SupaPose.set(player, SupaPose.SPIDER, SupaTimes.SPIDER);
		GUARDS.put(player.getUUID(), new Guard(level, level.getGameTime() + SupaTimes.SPIDER, haki(player)));
		Vec3 c = player.position().add(0, 1.0, 0);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.ANVIL_PLACE, SoundSource.PLAYERS, 0.6F, 1.5F);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.ARMOR_EQUIP_IRON, SoundSource.PLAYERS, 1.0F, 0.8F);
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, c.x, c.y, c.z, 20, 0.4, 0.7, 0.4, 0.15);
		return true;
	}

	private static void endGuard(ServerPlayer p) {
		SupaPose.clear(p, SupaPose.SPIDER);
		FruitAbilities.startCooldown(p, SPIDER, DevilFruit.SUPA_SUPA_NO_MI.cooldownTicks(SPIDER));
		p.level().playSound(null, p.getX(), p.getY() + 1, p.getZ(), SoundEvents.ARMOR_EQUIP_CHAIN, SoundSource.PLAYERS, 0.8F, 1.2F);
	}

	/**
	 * Appelée par LivingEntityMixin au début de chaque hurtServer (une seule fois par coup) : pendant Spider, les dégâts
	 * PHYSIQUES (coups, projectiles) sont fortement réduits, des étincelles jaillissent, et qui frappe au corps-à-corps se
	 * coupe sur le corps d'acier. Ni le feu, ni les explosions, ni la magie, ni le vide ne sont réduits.
	 */
	public static float modifyDamage(LivingEntity victim, ServerLevel level, DamageSource source, float amount) {
		if (amount <= 0.0F || !(victim instanceof ServerPlayer defender) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return amount;
		}
		Guard g = GUARDS.get(defender.getUUID());
		if (g == null || !isPhysical(source)) {
			return amount;
		}
		Vec3 c = defender.position().add(0, defender.getBbHeight() * 0.6, 0);
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, c.x, c.y, c.z, 14, 0.3, 0.4, 0.3, 0.45);
		level.sendParticles(ParticleTypes.SMALL_FLAME, c.x, c.y, c.z, 8, 0.3, 0.4, 0.3, 0.12);
		level.sendParticles(g.haki ? HAKI_RED : WHITE, c.x, c.y, c.z, 4, 0.3, 0.4, 0.3, 0.0);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.45F, 1.8F);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.7F, 1.4F);
		if (source.getDirectEntity() instanceof LivingEntity attacker && attacker == source.getEntity() && attacker != defender && !GUARDS.containsKey(attacker.getUUID())
				&& THORNS.size() < 64) {
			THORNS.add(new Thorn(level, defender.getUUID(), attacker));
		}
		return amount * (float) SupaConfig.get().spiderDamageTaken;
	}

	/** Dégâts physiques : coups de créatures / joueurs et projectiles. */
	private static boolean isPhysical(DamageSource source) {
		if (source.is(DamageTypeTags.BYPASSES_ARMOR) || source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypeTags.IS_EXPLOSION)) {
			return false;
		}
		return source.getDirectEntity() instanceof LivingEntity || source.is(DamageTypeTags.IS_PROJECTILE);
	}

	/** Garde de Spider : immobile (le recul ne le déplace pas), reflets sur le corps, recharge à la fin. */
	private static final class Guard {
		final ServerLevel level;
		final long end;
		final boolean haki;

		Guard(ServerLevel level, long end, boolean haki) {
			this.level = level;
			this.end = end;
			this.haki = haki;
		}

		boolean tick(ServerPlayer p) {
			if (!active(p, level)) {
				return false;
			}
			if (level.getGameTime() >= end) {
				endGuard(p);
				return false;
			}
			Vec3 v = p.getDeltaMovement();
			if (v.x * v.x + v.z * v.z > 1.0E-6 || v.y > 0) {
				p.setDeltaMovement(0, Math.min(0, v.y), 0);   // immobile : ni marche, ni saut, ni recul
				sendMotion(p);
			}
			if (level.getGameTime() % 10 == 0) {
				Vec3 c = p.position().add(0, 1.2, 0);
				level.sendParticles(ParticleTypes.END_ROD, c.x, c.y, c.z, 1, 0.35, 0.6, 0.35, 0.0);
			}
			return true;
		}
	}

	// ------------------------------------------------------------------ X : Sparkling Daisy

	private static boolean daisy(ServerPlayer player, ServerLevel level) {
		SupaPose.set(player, SupaPose.DAISY_WIND, SupaTimes.DAISY_WIND);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GRINDSTONE_USE, SoundSource.PLAYERS, 0.8F, 1.6F);
		later(player, level, SupaTimes.DAISY_WIND, SupaPose.DAISY_WIND, () -> {
			SupaPose.set(player, SupaPose.DAISY_LUNGE, SupaTimes.DAISY_LUNGE);
			LUNGES.put(player.getUUID(), new Lunge(level, player.getUUID(), flatLook(player), haki(player)));
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 0.7F);
		});
		return true;
	}

	/** Ruée poignets joints : transperce le premier rang, puis les coupes partent en éventail. */
	private static final class Lunge {
		final ServerLevel level;
		final UUID owner;
		final Vec3 dir;
		final boolean haki;
		final Set<UUID> hit = new HashSet<>();
		int age = 0;

		Lunge(ServerLevel level, UUID owner, Vec3 dir, boolean haki) {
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
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().expandTowards(dir.scale(1.6)).inflate(0.5),
					x -> canTarget(owner, x))) {
				if (hit.add(e.getUUID())) {
					hurt(level, p, e, damage(p, SupaConfig.get().daisyLungeDamage));
					hitFx(level, e, false, haki);
				}
			}
			Vec3 front = p.position().add(dir).add(0, 0.9, 0);
			if (age > SupaTimes.DAISY_LUNGE || isSolid(level, front) || isSolid(level, front.add(0, 0.8, 0))) {
				release(p);
				return false;
			}
			p.setDeltaMovement(dir.x * LUNGE_SPEED, Math.max(p.getDeltaMovement().y, 0.0), dir.z * LUNGE_SPEED);
			sendMotion(p);
			Vec3 c = p.position().add(0, 1.1, 0);
			level.sendParticles(ParticleTypes.END_ROD, c.x, c.y, c.z, 0, -dir.x, 0, -dir.z, 0.25);
			level.sendParticles(haki ? HAKI_BLACK : BLUE, c.x - dir.x, c.y, c.z - dir.z, 2, 0.25, 0.3, 0.25, 0.0);
			level.sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY() + 0.1, p.getZ(), 1, 0.2, 0.0, 0.2, 0.01);
			return true;
		}

		/** Les bras s'ouvrent : coupes rectilignes en éventail, chaque ennemi touché une fois, blocs tranchés sur la ligne. */
		private void release(ServerPlayer p) {
			SupaConfig cfg = SupaConfig.get();
			SupaPose.set(p, SupaPose.DAISY_RELEASE, SupaTimes.DAISY_RELEASE);
			later(p, level, SupaTimes.DAISY_RELEASE, SupaPose.NONE, () -> SupaPose.clear(p, SupaPose.DAISY_RELEASE));
			FALL_SAFE.put(owner, level.getGameTime() + 40);
			p.setDeltaMovement(p.getDeltaMovement().multiply(0.1, 1.0, 0.1));
			sendMotion(p);

			int seed = level.getRandom().nextInt();
			Vec3 chest = p.position().add(0, 1.15, 0);
			sendFx(level, new SupaFxPayload(SupaFxPayload.DAISY, chest.x, chest.y, chest.z, (float) dir.x, (float) dir.z, (float) cfg.daisyRange,
					0, haki ? SupaFxPayload.HAKI : 0, seed));
			List<Vec3[]> lines = SupaShapes.daisy(chest, dir, cfg.daisyRange, seed);
			float dmg = damage(p, cfg.daisyDamage);
			Set<UUID> struck = new HashSet<>();
			AABB box = new AABB(chest, chest).inflate(cfg.daisyRange + 1.0, 5.0, cfg.daisyRange + 1.0);
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, x -> canTarget(owner, x))) {
				Vec3 c = e.position().add(0, e.getBbHeight() * 0.5, 0);
				double reach = 0.8 + e.getBbWidth() * 0.5 + e.getBbHeight() * 0.3;
				for (Vec3[] l : lines) {
					if (distToSegment(c, l[0], l[1]) <= reach && struck.add(e.getUUID())) {
						hurt(level, p, e, dmg);
						knock(e, e.position().subtract(p.position()), 0.9, 0.35);
						hitFx(level, e, true, haki);
						break;
					}
				}
			}
			int feetY = (int) Math.floor(p.getY() + 0.01);
			for (Vec3[] l : lines) {
				Vec3 d = l[1].subtract(l[0]);
				double len = d.length();
				d = d.scale(1.0 / len);
				for (double s = 0.6; s <= len; s += 0.5) {
					BlockPos bp = BlockPos.containing(l[0].add(d.scale(s)));
					if (bp.getY() >= feetY) {
						cut(level, bp);
					}
				}
			}
			level.playSound(null, chest.x, chest.y, chest.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.6F, 0.6F);
			level.playSound(null, chest.x, chest.y, chest.z, SoundEvents.TRIDENT_RIPTIDE_3, SoundSource.PLAYERS, 0.9F, 1.6F);
			level.playSound(null, chest.x, chest.y, chest.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.5F, 1.9F);
		}
	}

	// ------------------------------------------------------------------ C : Atomic Spar

	private static boolean spar(ServerPlayer player, ServerLevel level) {
		SupaPose.set(player, SupaPose.SPAR_CROSS, SupaTimes.SPAR_CROSS);
		player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, SupaTimes.SPAR_CROSS + 4, 3, false, false, false));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GRINDSTONE_USE, SoundSource.PLAYERS, 1.0F, 1.2F);
		boolean haki = haki(player);
		for (int i = 2; i < SupaTimes.SPAR_CROSS; i += 3) {
			later(player, level, i, SupaPose.SPAR_CROSS, () -> {
				Vec3 c = player.position().add(0, 1.35, 0).add(flatLook(player).scale(0.4));
				level.sendParticles(ParticleTypes.END_ROD, c.x, c.y, c.z, 1, 0.3, 0.2, 0.3, 0.01);
				level.sendParticles(haki ? HAKI_RED : BLUE, c.x, c.y, c.z, 2, 0.3, 0.25, 0.3, 0.0);
			});
		}
		later(player, level, SupaTimes.SPAR_CROSS, SupaPose.SPAR_CROSS, () -> sparSlash(player, level));
		return true;
	}

	/** Taille en X : toute la zone devant le lanceur est découpée (dégâts) puis réduite en miettes (blocs tendres). */
	private static void sparSlash(ServerPlayer p, ServerLevel level) {
		SupaConfig cfg = SupaConfig.get();
		SupaPose.set(p, SupaPose.SPAR_SLASH, SupaTimes.SPAR_SLASH);
		later(p, level, SupaTimes.SPAR_SLASH, SupaPose.NONE, () -> SupaPose.clear(p, SupaPose.SPAR_SLASH));
		boolean haki = haki(p);
		Vec3 dir = flatLook(p);
		Vec3 right = new Vec3(-dir.z, 0, dir.x);
		Vec3 feet = p.position();
		int seed = level.getRandom().nextInt();
		sendFx(level, new SupaFxPayload(SupaFxPayload.SPAR, feet.x, feet.y, feet.z, (float) dir.x, (float) dir.z, (float) cfg.sparDepth,
				(float) cfg.sparWidth, haki ? SupaFxPayload.HAKI : 0, seed));

		double depth = cfg.sparDepth, hw = cfg.sparWidth / 2.0;
		float dmg = damage(p, cfg.sparDamage);
		AABB box = new AABB(feet, feet).inflate(depth + 2.0, 7.0, depth + 2.0);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, x -> canTarget(p.getUUID(), x))) {
			Vec3 rel = e.position().subtract(feet);
			double f = rel.dot(dir), s = rel.dot(right);
			if (f >= 0.8 && f <= depth + e.getBbWidth() * 0.5 && Math.abs(s) <= hw + e.getBbWidth() * 0.5 && rel.y > -1.5 && rel.y < 6.5) {
				hurt(level, p, e, dmg);
				knock(e, dir, 1.4, 0.45);
				hitFx(level, e, true, haki);
			}
		}
		// la zone en miettes : du sol des pieds jusqu'à 6 blocs de haut, traitée au fil des ticks (le sol reste)
		int feetY = (int) Math.floor(feet.y + 0.01);
		Set<BlockPos> seen = new HashSet<>();
		for (double f = 1.5; f <= depth; f += 0.5) {
			for (double s = -hw; s <= hw; s += 0.5) {
				Vec3 q = feet.add(dir.scale(f)).add(right.scale(s));
				for (int y = 0; y <= 6; y++) {
					BlockPos bp = BlockPos.containing(q.x, feetY + y + 0.5, q.z);
					if (seen.add(bp)) {
						CUT_QUEUE.add(new Cut(level, bp));
					}
				}
			}
		}
		Vec3 c = feet.add(dir.scale(3.0)).add(0, 1.4, 0);
		level.sendParticles(ParticleTypes.SWEEP_ATTACK, c.x, c.y, c.z, 6, 2.0, 1.2, 2.0, 0);
		level.sendParticles(ParticleTypes.CLOUD, c.x, c.y - 1.0, c.z, 20, 2.5, 0.5, 2.5, 0.08);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.8F, 0.5F);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.6F, 0.9F);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.6F, 1.6F);
	}

	// ------------------------------------------------------------------ V : Spiral Hollow

	private static boolean spiral(ServerPlayer player, ServerLevel level) {
		SupaPose.set(player, SupaPose.SPIRAL, SupaTimes.SPIRAL);
		SAWS.put(player.getUUID(), new Saw(level, player.getUUID(), flatLook(player), haki(player)));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GRINDSTONE_USE, SoundSource.PLAYERS, 1.2F, 1.8F);
		return true;
	}

	/** Scies tournantes sur les avant-bras : ruée en rafale de coups de poing, déchiquette tout ce qu'elle touche. */
	private static final class Saw {
		final ServerLevel level;
		final UUID owner;
		final Vec3 dir;
		final boolean haki;
		final Map<UUID, int[]> targets = new HashMap<>();   // [coups portés, dernier tick]
		Vec3 last;
		int age = 0;
		int stuck = 0;

		Saw(ServerLevel level, UUID owner, Vec3 dir, boolean haki) {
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
			Vec3 pos = p.position();
			if (last == null) {
				last = pos;
			}
			Vec3 right = new Vec3(-dir.z, 0, dir.x);
			// déchiquette devant : 3 de large, 2 de haut (jamais sous les pieds)
			int feetY = (int) Math.floor(pos.y + 0.01);
			for (double f = 0.6; f <= 2.4; f += 0.6) {
				for (int s = -1; s <= 1; s++) {
					for (int y = 0; y <= 1; y++) {
						Vec3 q = pos.add(dir.scale(f)).add(right.scale(s * 0.7));
						cut(level, BlockPos.containing(q.x, feetY + y + 0.5, q.z));
					}
				}
			}
			boolean blocked = isSolid(level, pos.add(dir).add(0, 0.5, 0)) || isSolid(level, pos.add(dir).add(0, 1.5, 0));
			// bloqué seulement s'il n'avance plus pendant 3 ticks (le client du joueur peut avoir un tick d'avance sur la coupe)
			stuck = age >= 3 && pos.distanceTo(last) < 0.1 ? stuck + 1 : 0;
			boolean stalled = stuck >= 3;
			if (age >= SupaTimes.SPIRAL || blocked || stalled) {
				stop(p);
				return false;
			}
			p.setDeltaMovement(dir.x * SPIRAL_SPEED, Math.min(p.getDeltaMovement().y, 0.0), dir.z * SPIRAL_SPEED);
			p.fallDistance = 0;
			sendMotion(p);

			// les cibles déjà touchées sont entraînées devant les scies (elles ne passent jamais derrière le joueur)
			Vec3 front = pos.add(dir.scale(1.25));
			for (Map.Entry<UUID, int[]> t : targets.entrySet()) {
				if (t.getValue()[0] >= SPIRAL_MAX_HITS || !(level.getEntity(t.getKey()) instanceof LivingEntity e) || e instanceof Player
						|| !e.isAlive() || e.distanceToSqr(p) > 16.0) {
					continue;
				}
				if (e.position().subtract(pos).dot(dir) < 1.0) {
					e.setPos(front.x, e.getY(), front.z);
				}
				e.setDeltaMovement(dir.x * SPIRAL_SPEED, Math.min(e.getDeltaMovement().y, 0.0), dir.z * SPIRAL_SPEED);
				e.needsSync = true;
			}

			AABB sweep = p.getBoundingBox().expandTowards(dir.scale(1.6)).inflate(0.8, 0.3, 0.8);
			float dmg = damage(p, SupaConfig.get().spiralDamage);
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, sweep, x -> canTarget(owner, x))) {
				int[] st = targets.computeIfAbsent(e.getUUID(), k -> new int[] {0, -SPIRAL_INTERVAL});
				if (st[0] < SPIRAL_MAX_HITS && age - st[1] >= SPIRAL_INTERVAL) {
					st[0]++;
					st[1] = age;
					hurt(level, p, e, dmg);
					// la cible est entraînée devant les scies ; le dernier coup la projette
					boolean finalHit = st[0] == SPIRAL_MAX_HITS;
					if (finalHit) {
						knock(e, dir, 1.8, 0.5);
					}
					hitFx(level, e, finalHit, haki);
				}
			}

			Vec3 fist = pos.add(dir.scale(0.9)).add(0, 1.3, 0);
			level.sendParticles(ParticleTypes.CRIT, fist.x, fist.y, fist.z, 3, 0.35, 0.25, 0.35, 0.25);
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, fist.x, fist.y, fist.z, 2, 0.3, 0.2, 0.3, 0.3);
			level.sendParticles(haki ? HAKI_BLACK : WHITE, fist.x, fist.y, fist.z, 2, 0.35, 0.2, 0.35, 0.0);
			if (age % 3 == 0) {
				level.playSound(null, fist.x, fist.y, fist.z, SoundEvents.GRINDSTONE_USE, SoundSource.PLAYERS, 0.8F, 1.7F + (age % 9) * 0.03F);
			}
			if (age % 6 == 0) {
				level.playSound(null, fist.x, fist.y, fist.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.6F, 1.5F);
			}
			last = pos;
			age++;
			return true;
		}

		private void stop(ServerPlayer p) {
			Vec3 v = p.getDeltaMovement();
			p.setDeltaMovement(0.0, Math.min(0.0, v.y), 0.0);
			sendMotion(p);
			FALL_SAFE.put(owner, level.getGameTime() + 40);
			later(p, level, SupaTimes.SPIRAL_END, SupaPose.NONE, () -> SupaPose.clear(p, SupaPose.SPIRAL));
		}
	}

	// ------------------------------------------------------------------ tick serveur

	private static void tick(MinecraftServer server) {
		if (!server.tickRateManager().runsNormally()) {
			return;   // /tick freeze : les techniques se figent avec le monde
		}
		cutsThisTick = 0;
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
				if (d.pose == SupaPose.NONE ? p != null : active(p, d.level) && SupaPose.pose(p) == d.pose) {
					d.run.run();
				}
			}
		}
		for (Iterator<Map.Entry<UUID, Guard>> it = GUARDS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Guard> e = it.next();
			if (!e.getValue().tick(server.getPlayerList().getPlayer(e.getKey()))) {
				it.remove();
			}
		}
		LUNGES.values().removeIf(l -> !l.tick());
		SAWS.values().removeIf(s -> !s.tick());
		if (!THORNS.isEmpty()) {
			List<Thorn> due = new ArrayList<>(THORNS);
			THORNS.clear();
			for (Thorn t : due) {
				t.run(server);
			}
		}
		while (!CUT_QUEUE.isEmpty() && cutsThisTick < MAX_CUTS_PER_TICK) {
			Cut c = CUT_QUEUE.poll();
			cut(c.level, c.pos);
		}
		if (!FALL_SAFE.isEmpty()) {
			long now = server.overworld().getGameTime();
			FALL_SAFE.values().removeIf(t -> t < now - 200);
		}
	}

	// ------------------------------------------------------------------ outils

	/** Inflige les dégâts d'une attaque du fruit (jamais au lanceur). Réinitialise l'invulnérabilité pour que chaque coup compte. */
	private static void hurt(ServerLevel level, ServerPlayer owner, LivingEntity target, float damage) {
		target.setInvulnerableTime(0);
		target.damageCooldownTime = 0;   // dans ce Minecraft, c'est ce délai qui ignore les coups à moins de 10 ticks
		target.hurtServer(level, level.damageSources().playerAttack(owner), damage);
	}

	private static void knock(LivingEntity target, Vec3 horizontalDir, double force, double up) {
		Vec3 d = new Vec3(horizontalDir.x, 0, horizontalDir.z);
		d = d.lengthSqr() < 1.0E-4 ? Vec3.ZERO : d.normalize();
		target.push(d.x * force, up, d.z * force);
		target.needsSync = true;
	}

	/** Étincelles d'acier (ou de Haki) et de tranchant sur une cible touchée. */
	private static void hitFx(ServerLevel level, LivingEntity target, boolean big, boolean haki) {
		Vec3 c = target.position().add(0, target.getBbHeight() * 0.5, 0);
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, c.x, c.y, c.z, big ? 16 : 6, 0.3, 0.4, 0.3, 0.35);
		level.sendParticles(ParticleTypes.CRIT, c.x, c.y, c.z, big ? 12 : 5, 0.3, 0.4, 0.3, 0.3);
		level.sendParticles(haki ? HAKI_RED : WHITE, c.x, c.y, c.z, 4, 0.3, 0.35, 0.3, 0.0);
		if (big) {
			level.sendParticles(ParticleTypes.SWEEP_ATTACK, c.x, c.y, c.z, 1, 0, 0, 0, 0);
		}
		level.playSound(null, c.x, c.y, c.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8F, 1.5F);
	}

	private static double distToSegment(Vec3 p, Vec3 a, Vec3 b) {
		Vec3 ab = b.subtract(a);
		double t = Math.max(0.0, Math.min(1.0, p.subtract(a).dot(ab) / ab.lengthSqr()));
		return p.distanceTo(a.add(ab.scale(t)));
	}

	private static boolean isSolid(ServerLevel level, Vec3 p) {
		BlockPos bp = BlockPos.containing(p);
		return !level.isLoaded(bp) || !level.getBlockState(bp).getCollisionShape(level, bp).isEmpty();
	}

	/**
	 * Tranche un bloc (sans objet) s'il est assez tendre : config cutBlocks / maxBlockHardness / cutBlockEntities, jamais
	 * dans une zone protégée, jamais un liquide. Les premiers blocs du tick font des éclats et un son.
	 */
	private static void cut(ServerLevel level, BlockPos pos) {
		SupaConfig cfg = SupaConfig.get();
		if (!cfg.cutBlocks || cutsThisTick >= MAX_CUTS_PER_TICK || !level.isLoaded(pos)) {
			return;
		}
		BlockState state = level.getBlockState(pos);
		if (state.isAir() || !state.getFluidState().isEmpty()) {
			return;
		}
		float hardness = state.getDestroySpeed(level, pos);
		if (hardness < 0.0F || hardness > cfg.maxBlockHardness || (!cfg.cutBlockEntities && state.hasBlockEntity())) {
			return;
		}
		if (minepiece.noah.world.shells.ShellsTownProtection.isProtected(level, pos)) {
			return;
		}
		cutsThisTick++;
		if (cutsThisTick <= FX_CUTS_PER_TICK) {
			level.destroyBlock(pos, false);
		} else {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
		}
	}

	private record Delay(UUID owner, ServerLevel level, long at, int pose, Runnable run) {}

	private record Cut(ServerLevel level, BlockPos pos) {}

	/** Spider : l'attaquant se coupe sur le corps d'acier (appliqué au tick suivant, hors du coup en cours). */
	private record Thorn(ServerLevel level, UUID defender, LivingEntity attacker) {
		void run(MinecraftServer server) {
			ServerPlayer d = server.getPlayerList().getPlayer(defender);
			if (d == null || !attacker.isAlive() || attacker.level() != level) {
				return;
			}
			hurt(level, d, attacker, damage(d, SupaConfig.get().spiderThorns));
			Vec3 c = attacker.position().add(0, attacker.getBbHeight() * 0.6, 0);
			level.sendParticles(ParticleTypes.CRIT, c.x, c.y, c.z, 8, 0.3, 0.3, 0.3, 0.2);
		}
	}
}
