package minepiece.noah.ability.gura;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.ability.DemonCurse;
import minepiece.noah.ability.zushi.ZushiTerrain;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.network.GuraFxPayload;
import minepiece.noah.network.WadoShakePayload;
import minepiece.noah.world.shells.ShellsTownProtection;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Gura Gura no Mi (Barbe Blanche) : vibrations, séismes, fissures dans l'air, tsunamis. Paramécia : aucune intangibilité.
 *
 * Tout est décidé ici, côté serveur (dégâts, projections, terrain). Les clients reçoivent la technique en cours
 * (attachement GURA : animations, sphères de vibrations, vagues) et des effets ponctuels (GuraFxPayload : fissures, ondes,
 * débris) qu'ils fabriquent eux-mêmes : aucune entité créée, rien de permanent dans le monde en mode visuel.
 *
 * Quatre techniques, chacune avec sa silhouette et son rôle :
 *  W  Shima Yurashi : coup de poing dans le vide, l'air se fracture, l'onde perce un couloir de destruction (ligne).
 *  X  Kabutowari    : saisie par la tête, plaquage et écrasement au sol (une cible, contrôle).
 *  C  Gekishin      : séisme circulaire en trois pulsations, crevasses en anneau (zone autour du joueur).
 *  V  Kaishin       : pose de Barbe Blanche, double fissure, tsunami colossal qui ravage tout devant (ultime).
 * Passif : un coup chargé au corps à corps libère une petite onde de choc (recharge propre).
 * Réglages, déblocages et destruction du terrain : config/minepiece-gura.json (zones protégées jamais touchées).
 */
public final class GuraAbilities {
	private static final class Active {
		GuraState state;
		ServerLevel level;
		final Set<UUID> hit = new HashSet<>();
		final Set<UUID> hit2 = new HashSet<>();
		final Set<UUID> hit3 = new HashSet<>();
		float mult;
		/** Saisie sismique : la cible tenue, son point d'impact au sol. */
		LivingEntity grabbed;
		Vec3 slamAt;
		boolean done;
		/** Tsunami : avancement déjà balayé par chaque vague (démolition). */
		final double[] swept = {0.0, 0.0};
		/** Blocs projetés (falling blocks) déjà créés par cette technique. */
		int debris;
		/** Tsunami : blocs déjà examinés par la démolition (chacun une seule fois : il reste des ruines). */
		final Set<Long> demolished = new HashSet<>();
	}

	private static final Map<UUID, Active> ACTIVE = new HashMap<>();
	private static final Map<UUID, Long> PASSIVE_READY = new HashMap<>();
	/** Distance d'envoi des effets (blocs). */
	private static final double FX_RANGE = 160.0;

	private GuraAbilities() {}

	public static void init() {
		ServerLifecycleEvents.SERVER_STARTING.register(server -> GuraConfig.load());
		GuraConfig.load();
		ServerTickEvents.END_SERVER_TICK.register(GuraAbilities::tick);
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
			ACTIVE.remove(newPlayer.getUUID());
			newPlayer.removeAttached(ModAttachments.GURA);
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer p) forget(p);
		});
		AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
			if (player instanceof ServerPlayer sp && entity instanceof LivingEntity target) passive(sp, target);
			return InteractionResult.PASS;
		});
	}

	// ------------------------------------------------------------------ lancement

	public static boolean cast(ServerPlayer player, ServerLevel level, int slot) {
		GuraConfig c = GuraConfig.get();
		if (ACTIVE.containsKey(player.getUUID())) {
			return false;   // une technique à la fois
		}
		int need = c.unlockLevels[slot];
		if (ModAttachments.level(player).level() < need) {
			player.sendSystemMessage(Component.literal("§7" + DevilFruit.GURA_GURA_NO_MI.abilityName(slot)
					+ " : maîtrise du fruit insuffisante (niveau " + need + " requis)."), true);
			return false;
		}
		int action = GuraState.actionOf(slot);
		double oy = player.getY();
		if (action == GuraState.TSUNAMI) {
			double surface = waterSurface(level, player, c.tsunamiMinWater);
			if (Double.isNaN(surface)) {
				player.sendSystemMessage(Component.literal("§bTsunami §7: il faut un océan ou une grande étendue d'eau à proximité."), true);
				return false;
			}
			oy = surface;
		}
		LivingEntity grabTarget = null;
		if (action == GuraState.GRAB) {
			grabTarget = findGrabTarget(player, level, c.grabRange);
			if (grabTarget == null) {
				player.sendSystemMessage(Component.literal("§7Saisie sismique : aucune cible à portée de main."), true);
				return false;
			}
		}
		Active a = new Active();
		a.level = level;
		a.mult = power(player);
		a.grabbed = grabTarget;
		a.state = new GuraState(action, level.getGameTime(), player.getYRot(), player.getXRot(),
				player.getX(), oy, player.getZ(), level.getRandom().nextInt(), a.mult);
		ACTIVE.put(player.getUUID(), a);
		player.setAttached(ModAttachments.GURA, a.state);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.4F, 1.6F);
		return true;
	}

	/** Puissance : niveau du joueur (plafonné) ; utilisé pour les dégâts et la taille des effets. */
	private static float power(ServerPlayer p) {
		GuraConfig c = GuraConfig.get();
		return (float) (1.0 + Math.min(c.maxPowerBonus, ModAttachments.level(p).level() * c.powerPerLevel));
	}

	private static float damage(ServerPlayer p, Active a, double base) {
		double d = base * a.mult;
		Integer flags = p.getAttached(ModAttachments.HAKI_FLAGS);
		if (flags != null && (flags & 1) != 0) d *= GuraConfig.get().hakiMultiplier;   // Haki de l'Armement
		return (float) d;
	}

	// ------------------------------------------------------------------ boucle serveur

	private static void tick(MinecraftServer server) {
		if (!DEBRIS.isEmpty()) tickDebris();
		if (ACTIVE.isEmpty()) return;
		Iterator<Map.Entry<UUID, Active>> it = ACTIVE.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, Active> e = it.next();
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			Active a = e.getValue();
			if (p == null || !p.isAlive() || p.level() != a.level || p.getAttached(ModAttachments.FRUIT) != DevilFruit.GURA_GURA_NO_MI
					|| DemonCurse.isSuppressed(p)) {
				if (p != null) p.removeAttached(ModAttachments.GURA);
				it.remove();
				continue;
			}
			ServerLevel level = a.level;
			int t = (int) (level.getGameTime() - a.state.start());
			switch (a.state.action()) {
				case GuraState.GRAB -> tickGrab(p, level, a, t);
				case GuraState.AIR_CRACK -> tickAirCrack(p, level, a, t);
				case GuraState.RING -> tickRing(p, level, a, t);
				case GuraState.TSUNAMI -> tickTsunami(p, level, a, t);
				default -> {}
			}
			if (a.done || t >= GuraState.length(a.state.action())) {
				p.removeAttached(ModAttachments.GURA);
				it.remove();
			}
		}
	}

	// ---- X : Kabutowari (saisie par la tête, plaquée au sol, écrasée)

	/** Cible la plus proche devant le joueur, à portée de main, sans mur entre les deux. */
	private static LivingEntity findGrabTarget(ServerPlayer p, ServerLevel level, double range) {
		Vec3 eye = p.getEyePosition();
		Vec3 look = p.getLookAngle();
		LivingEntity best = null;
		double bestScore = Double.MAX_VALUE;
		for (LivingEntity e : targets(p, level, p.getBoundingBox().inflate(range + 1.0))) {
			Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
			double d = to.length();
			if (d > range + e.getBbWidth() * 0.5 || d < 0.01) continue;
			double cos = to.scale(1.0 / d).dot(look);
			if (cos < 0.72) continue;                                       // devant (environ 45°)
			BlockHitResult wall = level.clip(new ClipContext(eye, e.getBoundingBox().getCenter(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
			if (wall.getType() != HitResult.Type.MISS) continue;
			double score = d * (2.0 - cos);
			if (score < bestScore) { bestScore = score; best = e; }
		}
		return best;
	}

	private static void tickGrab(ServerPlayer p, ServerLevel level, Active a, int t) {
		GuraConfig c = GuraConfig.get();
		LivingEntity target = a.grabbed;
		if (target == null || !target.isAlive() || target.level() != level) {
			if (t < GuraState.GRAB_SLAM) a.done = true;                  // la cible a disparu : la prise échoue
			return;
		}
		Vec3 flat = target.position().subtract(p.position()).multiply(1, 0, 1);
		Vec3 dir = flat.lengthSqr() > 1.0E-4 ? flat.normalize() : Vec3.directionFromRotation(0, p.getYRot());
		// 1. élan vers la cible
		if (t < GuraState.GRAB_CATCH) {
			double gap = flat.length() - (target.getBbWidth() * 0.5 + 1.0);
			if (gap > 0.1) {
				double v = Math.min(1.1, gap / (GuraState.GRAB_CATCH - t) + 0.1);
				p.setDeltaMovement(dir.x * v, Math.max(p.getDeltaMovement().y, 0.05), dir.z * v);
				p.needsSync = true;
			}
			if (t == 0) level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.PLAYERS, 0.8F, 1.4F);
			return;
		}
		if (t == GuraState.GRAB_CATCH) {
			if (flat.length() > c.grabRange + target.getBbWidth() * 0.5 + 1.5) {      // la cible s'est enfuie : la main se referme sur le vide
				level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.PLAYERS, 1.0F, 0.8F);
				a.done = true;
				return;
			}
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.2F, 0.6F);
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.6F, 1.3F);
			p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, GuraState.GRAB_RELEASE - t, 4, false, false, false));
		}
		// position de la main (devant le joueur, à hauteur de tête)
		Vec3 hand = p.position().add(dir.scale(1.1 + target.getBbWidth() * 0.5));
		if (t <= GuraState.GRAB_LIFT) {
			// 2. saisie par la tête puis soulevée : les pieds montent au-dessus du sol
			float k = (t - GuraState.GRAB_CATCH) / (float) (GuraState.GRAB_LIFT - GuraState.GRAB_CATCH);
			double lift = 0.3 + 1.1 * k * k * (3 - 2 * k);
			Vec3 want = new Vec3(hand.x, p.getY() + lift, hand.z);
			// les premiers ticks, la cible est arrachée vers la main (pas de téléportation brutale)
			Vec3 q = t < GuraState.GRAB_CATCH + 3 ? target.position().lerp(want, 0.55) : want;
			hold(target, q.x, q.y, q.z);
			if (t % 3 == 0) level.sendParticles(ParticleTypes.END_ROD, target.getX(), target.getY() + target.getBbHeight(), target.getZ(), 2, 0.2, 0.1, 0.2, 0.01);
			return;
		}
		if (t < GuraState.GRAB_SLAM) {
			// 3. plaquée au sol : arc rapide vers le point d'impact devant le joueur
			if (a.slamAt == null) a.slamAt = surface(level, p.position().add(dir.scale(2.9 + target.getBbWidth() * 0.5)));
			float k = (t - GuraState.GRAB_LIFT) / (float) (GuraState.GRAB_SLAM - GuraState.GRAB_LIFT);
			Vec3 from = new Vec3(hand.x, p.getY() + 1.4, hand.z);
			Vec3 q = from.lerp(a.slamAt, k * k);
			hold(target, q.x, q.y + 0.6 * Math.sin(k * Math.PI) * 0.3, q.z);
			return;
		}
		if (a.slamAt == null) a.slamAt = surface(level, target.position());
		Vec3 at = a.slamAt;
		if (t == GuraState.GRAB_SLAM) {
			// 4. impact : la cible est écrasée dans le sol
			target.hurtServer(level, p.damageSources().playerAttack(p), damage(p, a, c.grabDamage));
			target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, c.grabStunTicks, 6, false, true));
			target.addEffect(new MobEffectInstance(MobEffects.MINING_FATIGUE, c.grabStunTicks, 2, false, true));
			target.addEffect(new MobEffectInstance(MobEffects.NAUSEA, c.grabStunTicks + 20, 0, false, false));
			for (LivingEntity e : targets(p, level, new AABB(at, at).inflate(c.grabAreaRadius, 2.0, c.grabAreaRadius))) {
				if (e == target || e.distanceToSqr(at) > c.grabAreaRadius * c.grabAreaRadius) continue;
				if (e.hurtServer(level, p.damageSources().playerAttack(p), damage(p, a, c.grabAreaDamage))) {
					Vec3 out = e.position().subtract(at).multiply(1, 0, 1).normalize();
					knock(e, out.x * 1.3, 0.55, out.z * 1.3);
				}
			}
			Vec3 burst = at.add(0, 0.6, 0);
			fx(level, GuraFxPayload.SPHERE_BURST, burst, new Vec3(0, 1, 0), 1.3F * a.mult, a.state.seed());
			fx(level, GuraFxPayload.SHOCK_RING, at.add(0, 0.12, 0), new Vec3(0, 1, 0), 6.5F * a.mult, a.state.seed());
			fx(level, GuraFxPayload.GROUND_CRACK, at, new Vec3(0, 1, 0), 5.5F * a.mult, a.state.seed());
			fx(level, GuraFxPayload.AIR_CRACK, burst.add(dir.scale(-0.4)).add(0, 0.5, 0), dir.scale(-1), 0.6F * a.mult, a.state.seed() + 5);
			shake(level, at, 28, 14, 9);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 2.4F, 0.55F);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.6F, 0.6F);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 1.2F, 0.5F);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, SoundSource.PLAYERS, 1.4F, 0.5F);
			dust(level, at, 26, 1.6);
			crater(level, p, at.add(0, -0.4, 0), 3.0 * a.mult);
			level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y + 0.3, at.z, 1, 0, 0, 0, 0);
			// quelques blocs arrachés autour de l'impact
			ripGround(level, p, a, at, 4.5, 20, 0.65);
		}
		if (t < GuraState.GRAB_RELEASE) {
			// 5. maintenue écrasée dans le sol
			hold(target, at.x, at.y - 0.35, at.z);
			if (t % 4 == 0) level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x, at.y + 0.2, at.z, 2, 0.4, 0.1, 0.4, 0.01);
		} else if (t == GuraState.GRAB_RELEASE) {
			knock(target, dir.x * 0.3, 0.25, dir.z * 0.3);
		}
	}

	/** Tient une entité à une position (chaque tick) : immobile, sans chute ni élan. */
	private static void hold(LivingEntity e, double x, double y, double z) {
		e.setDeltaMovement(Vec3.ZERO);
		e.teleportTo(x, y, z);
		e.resetFallDistance();
		e.needsSync = true;
	}

	// ---- W : Shima Yurashi (coup de poing dans le vide : l'air se fracture, l'onde détruit tout derrière la fracture)

	private static void tickAirCrack(ServerPlayer p, ServerLevel level, Active a, int t) {
		GuraConfig c = GuraConfig.get();
		// la visée suit le regard, sans plonger dans le sol ni partir vers le ciel
		Vec3 dir = Vec3.directionFromRotation(Math.max(-15.0F, Math.min(15.0F, a.state.pitch())), a.state.yaw());
		Vec3 flatDir = new Vec3(dir.x, 0, dir.z).normalize();
		Vec3 eye = new Vec3(a.state.ox(), a.state.oy() + p.getEyeHeight(), a.state.oz());
		Vec3 fracture = eye.add(dir.scale(3.0)).add(0, -0.3, 0);       // le point d'impact dans l'air, au bout de l'onde du poing
		double range = c.airCrackRange * a.mult;
		if (t == 2) level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.4F, 1.3F);
		if (t == GuraState.CRACK_HIT - 1) {
			// élan : le corps entier accompagne le coup de poing (un pas en avant)
			p.setDeltaMovement(flatDir.x * 0.55, Math.max(0.0, p.getDeltaMovement().y), flatDir.z * 0.55);
			p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(p));
		}
		if (t == GuraState.CRACK_HIT) {
			Vec3 ground = surface(level, new Vec3(a.state.ox(), a.state.oy(), a.state.oz()).add(flatDir.scale(1.5)));
			fx(level, GuraFxPayload.SPHERE_BURST, fracture, dir, 1.0F * a.mult, a.state.seed());
			// grande fracture de l'espace devant le poing (le joueur frappe l'air lui-même, pas la cible)
			fx(level, GuraFxPayload.AIR_CRACK, fracture, dir, 1.6F * a.mult, a.state.seed());
			fx(level, GuraFxPayload.SHOCK_RING, fracture, dir, 3.5F * a.mult, a.state.seed());
			fx(level, GuraFxPayload.SHOCK_TRAVEL, fracture, dir, (float) range, a.state.seed());
			fx(level, GuraFxPayload.GROUND_LINE, ground, flatDir, (float) range, a.state.seed());
			shake(level, fracture, 30, 14, 7);
			level.playSound(null, fracture.x, fracture.y, fracture.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 3.0F, 0.4F);
			level.playSound(null, fracture.x, fracture.y, fracture.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 2.0F, 0.45F);
			level.playSound(null, fracture.x, fracture.y, fracture.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 1.8F, 0.6F);
			level.playSound(null, fracture.x, fracture.y, fracture.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.2F, 0.6F);
		}
		// l'onde file derrière la fracture : chaque ennemi n'est touché qu'une fois
		if (t > GuraState.CRACK_HIT && t <= GuraState.CRACK_WAVE_END) {
			double d0 = range * (t - 1 - GuraState.CRACK_HIT) / (double) (GuraState.CRACK_WAVE_END - GuraState.CRACK_HIT);
			double d = range * (t - GuraState.CRACK_HIT) / (double) (GuraState.CRACK_WAVE_END - GuraState.CRACK_HIT);
			Vec3 front = fracture.add(dir.scale(d));
			double width = 3.4 + d * 0.14;
			for (LivingEntity e : targets(p, level, new AABB(front, front).inflate(width + 2.0, width + 1.0, width + 2.0))) {
				Vec3 to = e.getBoundingBox().getCenter().subtract(fracture);
				double along = to.dot(dir);
				if (along < d0 - 1.5 || along > d + 1.5 || to.subtract(dir.scale(along)).length() > width) continue;
				if (a.hit.add(e.getUUID()) && e.hurtServer(level, p.damageSources().playerAttack(p), damage(p, a, c.airCrackDamage))) {
					knock(e, dir.x * c.airCrackKnockback, 0.55, dir.z * c.airCrackKnockback);
				}
			}
			for (Entity b : level.getEntitiesOfClass(AbstractBoat.class, new AABB(front, front).inflate(width))) {
				b.hurtServer(level, p.damageSources().playerAttack(p), 40.0F);
			}
			// ligne de destruction : un couloir est percé à travers tout ce qui se trouve sur l'axe (à hauteur d'homme,
			// jamais sous les pieds), le sol se fissure et des gravats sautent sur le passage
			Vec3 tunnel = new Vec3(front.x, Math.max(front.y, a.state.oy() + 1.1), front.z);
			for (double s = d0; s <= d; s += 0.8) {
				Vec3 q = fracture.add(dir.scale(s));
				bore(level, p, a, new Vec3(q.x, Math.max(q.y, a.state.oy() + 1.1), q.z), 2.8 + s * 0.06, dir);
			}
			Vec3 groundFront = surface(level, new Vec3(tunnel.x, a.state.oy() + 1.0, tunnel.z));
			if (Math.abs(groundFront.y - a.state.oy()) < 4.0) {
				ripGround(level, p, a, groundFront, 1.5 + d * 0.06, 4, 0.55);
				dust(level, groundFront, 5, 1.2);
			}
		}
	}

	/**
	 * Perce un couloir : les blocs cassables dans une boule autour du point sont arrachés (une partie projetée vers
	 * l'avant). Le sol naturel sous la boule n'est pas creusé (pas de tranchée sous les pieds).
	 */
	private static void bore(ServerLevel level, ServerPlayer owner, Active a, Vec3 at, double radius, Vec3 dir) {
		GuraConfig c = GuraConfig.get();
		if (!c.destroyTerrain) return;
		var rnd = level.getRandom();
		int r = (int) Math.ceil(radius);
		BlockPos center = BlockPos.containing(at);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		int floor = Mth.floor(a.state.oy());
		for (int dx = -r; dx <= r; dx++) for (int dy = -r; dy <= r; dy++) for (int dz = -r; dz <= r; dz++) {
			if (dx * dx + dy * dy + dz * dz > radius * radius) continue;
			m.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
			if (m.getY() < floor) continue;                                       // jamais sous le niveau des pieds
			if (!a.demolished.add(m.asLong())) continue;
			BlockState st = level.getBlockState(m);
			if (st.isAir() || !st.getFluidState().isEmpty() || !breakable(level, m, st)) continue;
			if (natural(st) && m.getY() <= floor) continue;
			if (!columnAllowed(level, owner, m.getX(), m.getZ())) continue;
			if (st.isSolid() && a.debris < c.maxDebrisPerCast && rnd.nextFloat() < 0.28F) {
				a.debris++;
				launch(level, m.immutable(), st, new Vec3(dir.x * (0.8 + rnd.nextDouble() * 0.5), 0.2 + rnd.nextDouble() * 0.35,
						dir.z * (0.8 + rnd.nextDouble() * 0.5)));
			} else {
				level.setBlock(m, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), BLOCK_FLAGS);
				if (rnd.nextInt(2) == 0) {
					level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, st), m.getX() + 0.5, m.getY() + 0.5, m.getZ() + 0.5, 4, 0.3, 0.3, 0.3, 0.1);
				}
			}
		}
	}

	// ---- C : Gekishin (séisme circulaire : trois pulsations de plus en plus larges autour du joueur)

	private static void tickRing(ServerPlayer p, ServerLevel level, Active a, int t) {
		GuraConfig c = GuraConfig.get();
		Vec3 feet = new Vec3(a.state.ox(), a.state.oy(), a.state.oz());
		Vec3 center = feet.add(0, 1.1, 0);
		if (t == 0) {
			p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, GuraState.RING_HIT + 6, 4, false, false, false));     // ancrage
		}
		if (t == 4 || t == 10) level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.6F, 0.9F + t * 0.03F);
		if (t > 2 && t < GuraState.RING_HIT && t % 4 == 0) shake(level, feet, 24, 5, 2);
		double maxR = c.ringRadius * a.mult;
		for (int n = 0; n < GuraState.RING_PULSES; n++) {
			int start = GuraState.RING_HIT + n * GuraState.RING_PULSE;
			double radius = maxR * (0.45 + 0.275 * n);                         // 45 %, 72 %, 100 % du rayon
			if (t == start) {
				fx(level, GuraFxPayload.SHOCK_DOME, center, new Vec3(0, 1, 0), (float) radius, a.state.seed() + n);
				fx(level, GuraFxPayload.SHOCK_RING, feet.add(0, 0.12, 0), new Vec3(0, 1, 0), (float) (radius * 1.1), a.state.seed() + n);
				if (n == 0) {
					fx(level, GuraFxPayload.GROUND_CRACK, surface(level, feet), new Vec3(0, 1, 0), (float) maxR, a.state.seed());
					// fissures dans l'air tout autour du joueur
					for (int k = 0; k < 4; k++) {
						double ang = Math.toRadians(a.state.yaw()) + k * Math.PI / 2 + Math.PI / 4;
						Vec3 out = new Vec3(-Math.sin(ang), 0, Math.cos(ang));
						fx(level, GuraFxPayload.AIR_CRACK, center.add(out.scale(2.2)), out, 0.7F * a.mult, a.state.seed() + 40 + k);
					}
				}
				shake(level, feet, 40, 14 - n * 2, 8 - n * 2);
				level.playSound(null, feet.x, feet.y, feet.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 2.4F, 0.55F + n * 0.08F);
				level.playSound(null, feet.x, feet.y, feet.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.6F, 0.55F + n * 0.1F);
				if (n == 0) level.playSound(null, feet.x, feet.y, feet.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 1.8F, 0.55F);
				dust(level, feet, 10, 3.0);
				// le sol se brise en anneau : crevasses et blocs soulevés sur le cercle de la pulsation
				crevasseRing(level, p, a, feet, radius * 0.85, n);
				if (n == 0) level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, feet.x, feet.y + 0.5, feet.z, 1, 0, 0, 0, 0);
				level.sendParticles(ParticleTypes.EXPLOSION, feet.x, feet.y + 0.3, feet.z, 6 + n * 2, radius * 0.6, 0.2, radius * 0.6, 0.0);
			}
			// dégâts au passage du front de la pulsation (une fois par pulsation et par ennemi)
			if (t > start && t <= start + GuraState.RING_EXPAND) {
				double r = radius * (t - start) / (double) GuraState.RING_EXPAND;
				Set<UUID> done = n == 0 ? a.hit : (n == 1 ? a.hit2 : a.hit3);
				for (LivingEntity e : targets(p, level, new AABB(center, center).inflate(r + 2.0))) {
					Vec3 to = e.getBoundingBox().getCenter().subtract(center);
					double d = to.length();
					if (d > r + 1.5 || d < r - 3.5) continue;
					if (done.add(e.getUUID()) && e.hurtServer(level, p.damageSources().playerAttack(p), damage(p, a, c.ringDamage * (1.0 - 0.25 * n)))) {
						Vec3 nrm = d > 0.01 ? to.scale(1.0 / d) : new Vec3(1, 0, 0);
						double k = c.ringKnockback * (0.7 + 0.15 * n);
						knock(e, nrm.x * k, 0.45 + Math.max(0, nrm.y) * 0.3, nrm.z * k);
					}
				}
			}
		}
	}

	/** Anneau brisé autour du joueur : sur le cercle, la surface se fend (blocs retirés) et des blocs sont soulevés. */
	private static void crevasseRing(ServerLevel level, ServerPlayer owner, Active a, Vec3 feet, double radius, int n) {
		GuraConfig c = GuraConfig.get();
		if (!c.destroyTerrain || radius < 2.0) return;
		var rnd = level.getRandom();
		int steps = (int) (radius * 7);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int i = 0; i < steps; i++) {
			double ang = i * Mth.TWO_PI / steps + rnd.nextDouble() * 0.1;
			double rr = radius + (rnd.nextDouble() - 0.5) * 2.6;
			int x = Mth.floor(feet.x + Math.cos(ang) * rr), z = Mth.floor(feet.z + Math.sin(ang) * rr);
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
			if (Math.abs(y - feet.y) > 3 || !columnAllowed(level, owner, x, z)) continue;
			m.set(x, y, z);
			BlockState st = level.getBlockState(m);
			if (st.isAir() || !st.getFluidState().isEmpty() || !breakable(level, m, st)) continue;
			float roll = rnd.nextFloat();
			if (roll < 0.35F) {
				// crevasse : la surface et le bloc dessous s'effondrent
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, st), x + 0.5, y + 0.8, z + 0.5, 6, 0.3, 0.3, 0.3, 0.15);
				level.setBlock(m, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), BLOCK_FLAGS);
				BlockPos below = m.below();
				BlockState bs = level.getBlockState(below);
				if (!bs.isAir() && bs.getFluidState().isEmpty() && breakable(level, below, bs) && rnd.nextFloat() < 0.7F) {
					level.setBlock(below, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), BLOCK_FLAGS);
				}
			} else if (roll < 0.65F && st.isSolid() && a.debris < c.maxDebrisPerCast) {
				a.debris++;
				Vec3 out = new Vec3(Math.cos(ang), 0, Math.sin(ang));
				launch(level, m.immutable(), st, new Vec3(out.x * 0.25, 0.45 + rnd.nextDouble() * 0.3, out.z * 0.25));
			}
		}
	}

	// ---- V : Kaishin (pose ultime, double fissure, tsunami)

	private static void tickTsunami(ServerPlayer p, ServerLevel level, Active a, int t) {
		GuraConfig c = GuraConfig.get();
		GuraState s = a.state;
		double yr = Math.toRadians(s.yaw());
		Vec3 fwd = new Vec3(-Math.sin(yr), 0, Math.cos(yr));
		Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
		Vec3 eye = p.getEyePosition();
		Vec3 origin = new Vec3(s.ox(), s.oy(), s.oz());
		// 1. montée en puissance : grondement, le sol et la mer tremblent de plus en plus fort
		if (t == 0) {
			p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, GuraState.TSU_RISE, 4, false, false, false));
			level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.WARDEN_EMERGE, SoundSource.PLAYERS, 1.6F, 0.5F);
		}
		if (t < GuraState.TSU_RISE && t % 6 == 0) {
			level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 2.0F, 0.6F + t * 0.02F);
			shake(level, origin, 60, 8, 2 + t / 8);
			fx(level, GuraFxPayload.SHOCK_RING, origin.add(0, 0.15, 0), new Vec3(0, 1, 0), 6.0F + t * 0.5F, s.seed() + t);
		}
		// 2. l'air se fissure autour des bras : à gauche puis à droite, plusieurs fractures étagées
		if (t == GuraState.TSU_LEFT || t == GuraState.TSU_RIGHT) {
			int side = t == GuraState.TSU_LEFT ? -1 : 1;
			Vec3 sideDir = right.scale(side).add(fwd.scale(0.35)).normalize();
			Vec3 point = eye.add(sideDir.scale(1.9));
			fx(level, GuraFxPayload.SPHERE_BURST, point, sideDir, 0.9F * a.mult, s.seed() + side);
			// énorme fracture de l'espace juste à côté du poing (réseau géant, lent, qui reste longtemps), plus des éclats autour
			fx(level, GuraFxPayload.SKY_CRACK, point.add(sideDir.scale(1.2)).add(0, 0.4, 0), sideDir, 1.5F * a.mult, s.seed() + 7 * side);
			fx(level, GuraFxPayload.AIR_CRACK, point, sideDir, 1.2F * a.mult, s.seed() + 13 * side);
			fx(level, GuraFxPayload.AIR_CRACK, point.add(sideDir.scale(5.5)).add(fwd.scale(2.0)).add(0, 2.0, 0), sideDir, 0.9F * a.mult, s.seed() + 19 * side);
			fx(level, GuraFxPayload.SHOCK_RING, point, sideDir, 6.0F * a.mult, s.seed() + side);
			shake(level, point, 40, 16, 7);
			level.playSound(null, point.x, point.y, point.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 3.0F, 0.4F);
			level.playSound(null, point.x, point.y, point.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 1.6F, 0.6F);
			level.playSound(null, point.x, point.y, point.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.2F, 0.5F);
		}
		// 3. les vagues colossales se lèvent
		if (t == GuraState.TSU_RISE) {
			for (int side = -1; side <= 1; side += 2) {
				double[] w = s.waveFront(side, t);
				fx(level, GuraFxPayload.SPLASH, new Vec3(w[0], s.oy(), w[1]), new Vec3(w[2], 0, w[3]), 12.0F, s.seed() + side * 3);
			}
			level.playSound(null, p.getX(), s.oy(), p.getZ(), SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.PLAYERS, 1.0F, 0.4F);
			level.playSound(null, p.getX(), s.oy(), p.getZ(), SoundEvents.PLAYER_SPLASH_HIGH_SPEED, SoundSource.PLAYERS, 4.0F, 0.4F);
			level.playSound(null, p.getX(), s.oy(), p.getZ(), SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 2.0F, 0.4F);
			shake(level, origin, 90, 40, 6);
		}
		if (t > GuraState.TSU_RISE && t < GuraState.TSU_CRASH && t % 8 == 0) {
			for (int side = -1; side <= 1; side += 2) {
				double[] w = s.waveFront(side, t);
				level.playSound(null, w[0], s.oy() + 4, w[1], SoundEvents.AMBIENT_UNDERWATER_LOOP_ADDITIONS_ULTRA_RARE, SoundSource.PLAYERS, 3.0F, 0.5F);
				level.playSound(null, w[0], s.oy() + 4, w[1], SoundEvents.PLAYER_SPLASH, SoundSource.PLAYERS, 3.0F, 0.4F);
			}
			shake(level, origin, 80, 10, 3);
		}
		// 4. les vagues avancent : elles emportent tout ce qu'elles traversent et démolissent les structures
		if (t >= GuraState.TSU_MOVE - 6 && t <= GuraState.TSU_CRASH + 10) {
			float h = s.waveHeight(t);
			for (int side = -1; side <= 1; side += 2) {
				int si = side < 0 ? 0 : 1;
				double[] w = s.waveFront(side, t);
				Vec3 c0 = new Vec3(w[0], s.oy(), w[1]);
				Vec3 move = new Vec3(w[2], 0, w[3]);
				Vec3 lat = new Vec3(-move.z, 0, move.x);
				Set<UUID> done = side < 0 ? a.hit : a.hit2;
				double halfWidth = GuraState.TSU_HALF_WIDTH * Math.min(1.2, a.mult);
				for (Entity e : level.getEntities(p, new AABB(c0, c0).inflate(halfWidth + 3, h + 3, halfWidth + 3),
						e -> e.isAlive() && !e.isSpectator() && !(e instanceof Player pl && pl.isCreative()) && !p.isAlliedTo(e))) {
					Vec3 to = e.position().subtract(c0);
					double along = to.dot(move);
					if (along < -4.0 || along > 2.5 || Math.abs(to.dot(lat)) > halfWidth + 3.0 || to.y < -3.0 || to.y > h + 1.5) continue;
					if (e instanceof LivingEntity le) {
						if (done.add(e.getUUID())) {
							le.hurtServer(level, p.damageSources().playerAttack(p), damage(p, a, c.tsunamiDamage));
							le.clearFire();
						}
						// emporté par la vague
						le.setDeltaMovement(move.x * 0.9, Math.max(le.getDeltaMovement().y, 0.28), move.z * 0.9);
						le.needsSync = true;
					} else if (e instanceof AbstractBoat) {
						e.hurtServer(level, p.damageSources().playerAttack(p), 60.0F);       // les bateaux sont brisés
					}
				}
				// démolition : la tranche balayée depuis le tick précédent
				double cur = (t <= GuraState.TSU_CRASH ? 0.0 : (t - GuraState.TSU_CRASH) * 0.4);
				Vec3 sweepFront = c0.add(move.scale(cur));
				if (t >= GuraState.TSU_MOVE && h > 1.5) {
					double dist = w[4];
					demolish(level, p, a, sweepFront, move, lat, halfWidth * 1.25, h, si, dist);
				}
			}
		}
		// 5. impact : les vagues s'abattent
		if (t == GuraState.TSU_CRASH) {
			for (int side = -1; side <= 1; side += 2) {
				double[] w = s.waveFront(side, t);
				Vec3 crash = new Vec3(w[0], s.oy(), w[1]).add(w[2] * 3, 0, w[3] * 3);
				fx(level, GuraFxPayload.SPLASH, crash, new Vec3(w[2], 0, w[3]), 14.0F * a.mult, s.seed() + side);
				fx(level, GuraFxPayload.SHOCK_RING, crash.add(0, 0.3, 0), new Vec3(0, 1, 0), 14.0F, s.seed() + side * 5);
				level.playSound(null, crash.x, crash.y, crash.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 3.0F, 0.4F);
				level.playSound(null, crash.x, crash.y, crash.z, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, SoundSource.PLAYERS, 4.0F, 0.5F);
				level.playSound(null, crash.x, crash.y, crash.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 3.0F, 0.4F);
				crater(level, p, surface(level, crash), 5.0 * a.mult);
				level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, crash.x, crash.y + 1.0, crash.z, 2, 3.0, 0.5, 3.0, 0.0);
				flood(level, p, surface(level, crash), 12.0);
			}
			shake(level, origin.add(fwd.scale(GuraState.TSU_TARGET)), 90, 40, 10);
		}
	}

	/**
	 * Démolition par une vague : dans la tranche du front (largeur 2 x halfWidth, hauteur h), les constructions sont
	 * éventrées (une partie des blocs reste debout : ruines), le terrain naturel n'est raboté qu'en surface, quelques
	 * blocs sont arrachés et emportés (falling blocks). Protections respectées, budget de blocs par tick.
	 */
	private static void demolish(ServerLevel level, ServerPlayer owner, Active a, Vec3 front, Vec3 move, Vec3 lat,
			double halfWidth, float h, int side, double progress) {
		GuraConfig c = GuraConfig.get();
		if (!c.destroyTerrain) return;
		var rnd = level.getRandom();
		int budget = c.tsunamiBlocksPerTick;
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		Set<Long> seen = new HashSet<>();
		int y0 = Mth.floor(a.state.oy()) - 1;
		int y1 = Mth.floor(a.state.oy() + h * 0.9);
		for (double along = -1.0; along <= 1.0 && budget > 0; along += 0.9) {
			for (double l = -halfWidth; l <= halfWidth && budget > 0; l += 0.9) {
				double x = front.x + move.x * along + lat.x * l, z = front.z + move.z * along + lat.z * l;
				int bx = Mth.floor(x), bz = Mth.floor(z);
				if (!seen.add(BlockPos.asLong(bx, 0, bz))) continue;
				if (!columnAllowed(level, owner, bx, bz)) continue;
				boolean seenSolid = false;
				for (int y = y1; y >= y0 && budget > 0; y--) {
					m.set(bx, y, bz);
					BlockState st = level.getBlockState(m);
					if (st.isAir() || !st.getFluidState().isEmpty()) continue;
					boolean top = !seenSolid;
					seenSolid = true;
					if (!a.demolished.add(m.asLong())) continue;              // chaque bloc n'est examiné qu'une fois
					if (!breakable(level, m, st)) continue;
					if (natural(st)) {
						// le sol n'est raboté qu'en surface (le bloc le plus haut de la colonne), une fois sur deux
						if (!top || rnd.nextFloat() > 0.75F) continue;
					} else if (rnd.nextFloat() > 0.88F) {
						continue;                                               // des pans de mur restent debout : ruines
					}
					budget--;
					if (st.isSolid() && a.debris < c.maxDebrisPerCast && rnd.nextFloat() < 0.22F) {
						a.debris++;
						launch(level, m.immutable(), st, new Vec3(move.x * (0.7 + rnd.nextDouble() * 0.5), 0.35 + rnd.nextDouble() * 0.45,
								move.z * (0.7 + rnd.nextDouble() * 0.5)), rnd.nextFloat() < 0.2F);     // un sur cinq retombe : tas de ruines
					} else {
						level.setBlock(m, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), BLOCK_FLAGS);
						if (rnd.nextInt(3) == 0) {
							level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, st), bx + 0.5, y + 0.5, bz + 0.5, 4, 0.3, 0.3, 0.3, 0.1);
						}
					}
				}
			}
		}
	}

	/** Inondation passagère : de l'eau courante (sans source) déferle sur la zone d'impact puis se retire. */
	private static void flood(ServerLevel level, ServerPlayer owner, Vec3 at, double radius) {
		if (!GuraConfig.get().destroyTerrain) return;
		var rnd = level.getRandom();
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		int r = (int) Math.ceil(radius);
		BlockState water = net.minecraft.world.level.block.Blocks.WATER.defaultBlockState()
				.setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL, 2);
		for (int dx = -r; dx <= r; dx++) {
			for (int dz = -r; dz <= r; dz++) {
				if (dx * dx + dz * dz > radius * radius || rnd.nextFloat() > 0.35F) continue;
				int x = Mth.floor(at.x) + dx, z = Mth.floor(at.z) + dz;
				if (!columnAllowed(level, owner, x, z)) continue;
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
				m.set(x, y, z);
				if (Math.abs(y - at.y) < 4 && level.getBlockState(m).isAir()) level.setBlock(m, water, net.minecraft.world.level.block.Block.UPDATE_ALL);
			}
		}
	}

	// ------------------------------------------------------------------ passif : puissance sismique

	private static void passive(ServerPlayer p, LivingEntity target) {
		GuraConfig c = GuraConfig.get();
		if (!c.passiveEnabled || p.getAttached(ModAttachments.FRUIT) != DevilFruit.GURA_GURA_NO_MI || DemonCurse.isSuppressed(p)) return;
		if (!(p.level() instanceof ServerLevel level) || p.getAttackStrengthScale(0.5F) < 0.95F) return;   // coup chargé seulement
		long now = level.getGameTime();
		Long ready = PASSIVE_READY.get(p.getUUID());
		if (ready != null && now < ready) return;
		PASSIVE_READY.put(p.getUUID(), now + c.passiveCooldown);
		Vec3 dir = target.position().subtract(p.position()).multiply(1, 0, 1).normalize();
		Vec3 at = target.getBoundingBox().getCenter();
		float dmg = (float) (c.passiveDamage * power(p));
		for (LivingEntity e : targets(p, level, target.getBoundingBox().inflate(2.5))) {
			if (e != target) e.hurtServer(level, p.damageSources().playerAttack(p), dmg);
			Vec3 to = e.position().subtract(p.position()).multiply(1, 0, 1).normalize();
			knock(e, to.x * 0.9, 0.3, to.z * 0.9);
		}
		fx(level, GuraFxPayload.MINI_SHOCK, at, dir, 1.6F, level.getRandom().nextInt());
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.6F, 1.4F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.7F);
	}

	// ------------------------------------------------------------------ outils

	private static Iterable<LivingEntity> targets(ServerPlayer p, ServerLevel level, AABB box) {
		return level.getEntitiesOfClass(LivingEntity.class, box, e -> e != p && e.isAlive() && !e.isSpectator()
				&& !(e instanceof Player pl && pl.isCreative()) && !p.isAlliedTo(e));
	}

	private static void knock(LivingEntity e, double x, double y, double z) {
		double resist = 1.0 - Math.min(1.0, e.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE)) * 0.7;
		e.push(x * resist, y * resist, z * resist);
		e.needsSync = true;
	}

	/** Surface du terrain sous (ou près de) un point. */
	static Vec3 surface(ServerLevel level, Vec3 q) {
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(Mth.floor(q.x), Mth.floor(q.y) + 2, Mth.floor(q.z));
		for (int i = 0; i < 10; i++) {
			BlockState s = level.getBlockState(m);
			if (!s.getCollisionShape(level, m).isEmpty() || !s.getFluidState().isEmpty()) {
				return new Vec3(q.x, m.getY() + 1.0, q.z);
			}
			m.move(0, -1, 0);
		}
		return new Vec3(q.x, q.y, q.z);
	}

	/** Niveau de la surface de l'eau autour du joueur, ou NaN s'il n'y a pas assez d'eau. */
	private static double waterSurface(ServerLevel level, ServerPlayer p, int minWater) {
		int count = 0;
		double sumY = 0;
		int n = 0;
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -24; dx <= 24; dx += 3) {
			for (int dz = -24; dz <= 24; dz += 3) {
				int x = Mth.floor(p.getX()) + dx, z = Mth.floor(p.getZ()) + dz;
				m.set(x, 0, z);
				if (!level.isLoaded(m)) continue;
				int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
				m.set(x, top, z);
				if (level.getFluidState(m).is(FluidTags.WATER) && Math.abs(top - p.getY()) < 16) {
					count += 9;            // un échantillon tous les 3 x 3 blocs
					sumY += top + 0.9;
					n++;
				}
			}
		}
		if (count < minWater || n == 0) return Double.NaN;
		return sumY / n;
	}

	private static void dust(ServerLevel level, Vec3 at, int count, double spread) {
		BlockPos below = BlockPos.containing(at.x, at.y - 0.5, at.z);
		BlockState s = level.getBlockState(below);
		if (!s.isAir()) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), at.x, at.y + 0.2, at.z, count, spread * 0.5, 0.2, spread * 0.5, 0.15);
		}
		level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x, at.y + 0.3, at.z, Math.max(1, count / 4), spread * 0.4, 0.2, spread * 0.4, 0.02);
	}

	/** Cratère réel (mode destruction seulement), hors zones protégées. */
	private static void crater(ServerLevel level, ServerPlayer p, Vec3 at, double radius) {
		GuraConfig c = GuraConfig.get();
		if (!c.destroyTerrain) return;
		double r = Math.min(radius, c.maxCraterRadius);
		if (r < 1.0) return;
		BlockPos center = BlockPos.containing(at);
		int ri = (int) Math.ceil(r);
		for (BlockPos q : new BlockPos[] {center, center.offset(ri, 0, 0), center.offset(-ri, 0, 0), center.offset(0, 0, ri), center.offset(0, 0, -ri)}) {
			if (!columnAllowed(level, p, q.getX(), q.getZ())) return;
		}
		ZushiTerrain.crater(level, at, r, p, true, true);
	}

	// ------------------------------------------------------------------ destruction : outils communs

	/** Sans mise à jour des voisins (pas de casse en chaîne) et sans objets lâchés. */
	private static final int BLOCK_FLAGS = net.minecraft.world.level.block.Block.UPDATE_CLIENTS
			| net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE | net.minecraft.world.level.block.Block.UPDATE_SUPPRESS_DROPS;

	/**
	 * Une colonne peut-elle être touchée ? Protections du monde et des mods de protection (ZushiTerrain.allowed), Shells
	 * Town, et la zone du village de départ (rayon réglable).
	 */
	private static boolean columnAllowed(ServerLevel level, ServerPlayer owner, int x, int z) {
		BlockPos q = new BlockPos(x, level.getSeaLevel(), z);
		if (!ZushiTerrain.allowed(level, q, owner) || ShellsTownProtection.isProtected(level, q)) return false;
		BlockPos village = level.getAttached(ModAttachments.VILLAGE_SPAWN);
		double r = GuraConfig.get().protectVillageRadius;
		if (village != null && r > 0) {
			double dx = x - village.getX(), dz = z - village.getZ();
			if (dx * dx + dz * dz < r * r) return false;
		}
		return true;
	}

	/** Bloc que les ondes et les vagues peuvent arracher : ni coffre / bloc spécial, ni bloc trop dur (obsidienne...). */
	private static boolean breakable(ServerLevel level, BlockPos pos, BlockState st) {
		if (st.hasBlockEntity()) return false;
		float hardness = st.getDestroySpeed(level, pos);
		return hardness >= 0.0F && hardness <= GuraConfig.get().maxBlockHardness;
	}

	/** Terrain naturel (raboté en surface seulement) par opposition aux constructions (éventrées). */
	private static boolean natural(BlockState st) {
		return st.is(net.minecraft.tags.BlockTags.DIRT) || st.is(net.minecraft.tags.BlockTags.SAND)
				|| st.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD) || st.is(net.minecraft.world.level.block.Blocks.GRAVEL)
				|| st.is(net.minecraft.tags.BlockTags.TERRACOTTA) || st.is(net.minecraft.world.level.block.Blocks.CLAY);
	}

	/** Blocs projetés en vol : la plupart s'effritent juste avant de toucher le sol (pas de piliers de gravats partout). */
	private record Debris(net.minecraft.world.entity.item.FallingBlockEntity fb, boolean mayLand, long born) {}

	private static final java.util.List<Debris> DEBRIS = new java.util.ArrayList<>();

	/** Arrache un bloc et le projette (falling block). mayLand = il peut retomber et rester (ruines). */
	private static void launch(ServerLevel level, BlockPos pos, BlockState st, Vec3 velocity) {
		launch(level, pos, st, velocity, false);
	}

	private static void launch(ServerLevel level, BlockPos pos, BlockState st, Vec3 velocity, boolean mayLand) {
		net.minecraft.world.entity.item.FallingBlockEntity fb = net.minecraft.world.entity.item.FallingBlockEntity.fall(level, pos, st);
		fb.dropItem = false;
		fb.disableDrop();
		fb.setDeltaMovement(velocity);
		fb.needsSync = true;
		DEBRIS.add(new Debris(fb, mayLand, level.getGameTime()));
	}

	/** Chaque tick : les gravats qui retombent se brisent en poussière juste avant l'impact. */
	private static void tickDebris() {
		for (Iterator<Debris> it = DEBRIS.iterator(); it.hasNext();) {
			Debris d = it.next();
			var fb = d.fb();
			if (fb.isRemoved()) {
				it.remove();
				continue;
			}
			if (d.mayLand()) continue;
			ServerLevel level = (ServerLevel) fb.level();
			double vy = fb.getDeltaMovement().y;
			boolean old = level.getGameTime() - d.born() > 80;
			boolean landing = false;
			if (vy < 0) {
				double look = Math.max(0.7, -vy * 1.6);
				BlockPos below = BlockPos.containing(fb.getX(), fb.getY() - look, fb.getZ());
				BlockState bs = level.getBlockState(below);
				landing = !bs.isAir() || !bs.getFluidState().isEmpty();
			}
			if (landing || old || fb.onGround()) {
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, fb.getBlockState()), fb.getX(), fb.getY() + 0.5, fb.getZ(), 10, 0.3, 0.3, 0.3, 0.12);
				fb.discard();
				it.remove();
			}
		}
	}

	/**
	 * Sol déchiré autour d'un point : quelques blocs de surface arrachés et projetés en l'air (gravats).
	 * @param count nombre maximal de blocs ; up : vitesse verticale de base
	 */
	private static void ripGround(ServerLevel level, ServerPlayer owner, Active a, Vec3 at, double radius, int count, double up) {
		GuraConfig c = GuraConfig.get();
		if (!c.destroyTerrain) return;
		var rnd = level.getRandom();
		for (int i = 0; i < count * 3 && count > 0 && a.debris < c.maxDebrisPerCast; i++) {
			double ang = rnd.nextDouble() * Mth.TWO_PI, r = rnd.nextDouble() * radius;
			int x = Mth.floor(at.x + Math.cos(ang) * r), z = Mth.floor(at.z + Math.sin(ang) * r);
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
			if (Math.abs(y - at.y) > 3) continue;
			BlockPos pos = new BlockPos(x, y, z);
			BlockState st = level.getBlockState(pos);
			if (st.isAir() || !st.getFluidState().isEmpty() || !st.isSolid() || !breakable(level, pos, st) || !columnAllowed(level, owner, x, z)) continue;
			a.debris++;
			count--;
			Vec3 out = new Vec3(x + 0.5 - at.x, 0, z + 0.5 - at.z);
			if (out.lengthSqr() > 1.0E-4) out = out.normalize();
			launch(level, pos, st, new Vec3(out.x * 0.15 + (rnd.nextDouble() - 0.5) * 0.1, up + rnd.nextDouble() * 0.3, out.z * 0.15 + (rnd.nextDouble() - 0.5) * 0.1));
		}
	}

	/** Mur éventré : une boule de blocs arrachés autour du point d'impact, une partie projetée vers l'avant. */
	private static void smash(ServerLevel level, ServerPlayer owner, Active a, Vec3 at, double radius, Vec3 dir, double launchChance) {
		GuraConfig c = GuraConfig.get();
		if (!c.destroyTerrain) return;
		var rnd = level.getRandom();
		int r = (int) Math.ceil(radius);
		BlockPos center = BlockPos.containing(at);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -r; dx <= r; dx++) for (int dy = -r; dy <= r; dy++) for (int dz = -r; dz <= r; dz++) {
			double d2 = dx * dx + dy * dy + dz * dz;
			if (d2 > radius * radius * (0.75 + rnd.nextDouble() * 0.4)) continue;
			m.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
			BlockState st = level.getBlockState(m);
			if (st.isAir() || !st.getFluidState().isEmpty() || !breakable(level, m, st) || !columnAllowed(level, owner, m.getX(), m.getZ())) continue;
			if (st.isSolid() && a.debris < c.maxDebrisPerCast && rnd.nextDouble() < launchChance * 0.4) {
				a.debris++;
				launch(level, m.immutable(), st, new Vec3(dir.x * 0.6 + rnd.nextGaussian() * 0.1, 0.25 + rnd.nextDouble() * 0.3, dir.z * 0.6 + rnd.nextGaussian() * 0.1));
			} else {
				level.setBlock(m, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), BLOCK_FLAGS);
			}
		}
		level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y, at.z, 1, 0, 0, 0, 0);
	}

	private static void fx(ServerLevel level, int kind, Vec3 at, Vec3 dir, float scale, int seed) {
		GuraFxPayload payload = new GuraFxPayload(kind, at.x, at.y, at.z, (float) dir.x, (float) dir.y, (float) dir.z, scale, seed);
		for (ServerPlayer pl : level.players()) {
			if (pl.distanceToSqr(at) < FX_RANGE * FX_RANGE) ServerPlayNetworking.send(pl, payload);
		}
	}

	/** Secousse de caméra pour les joueurs proches, plus faible avec la distance. */
	private static void shake(ServerLevel level, Vec3 at, double range, int ticks, int intensity) {
		for (ServerPlayer pl : level.players()) {
			double d = pl.position().distanceTo(at);
			if (d < range) {
				ServerPlayNetworking.send(pl, new WadoShakePayload(Math.max(4, (int) (ticks * (1.0 - d / range * 0.5))),
						Math.max(1, (int) Math.round(intensity * (1.0 - d / range * 0.7)))));
			}
		}
	}

	// ------------------------------------------------------------------ fin, nettoyage

	/** Déconnexion, mort, changement de fruit... */
	public static void forget(ServerPlayer p) {
		ACTIVE.remove(p.getUUID());
		p.removeAttached(ModAttachments.GURA);
	}

	public static GuraState state(Entity e) {
		return e.getAttached(ModAttachments.GURA);
	}
}
