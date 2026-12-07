package minepiece.noah.ability.phoenix;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.ability.zushi.ZushiTerrain;
import minepiece.noah.haki.HakiData;
import minepiece.noah.network.PhoenixFxPayload;
import minepiece.noah.world.shells.ShellsTownProtection;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Les trois techniques du phénix, simulées côté serveur (dégâts, collisions), dessinées côté client (PhoenixFx) :
 *  - BLUE BIRD : le phénix pointe sa cible (aile tendue, cible marquée) ; une grosse boule de feu bleue et jaune se forme
 *    au bout de l'aile, file jusqu'à la cible (guidée) et explose : dégâts de zone, recul, jamais d'incendie.
 *  - HOO-IN : le phénix tombe comme un MÉTÉORE BLEU, serres en avant, jusqu'à l'impact. En vol : chute depuis le ciel
 *    vers la cible ; au sol : bond, puis chute. Le joueur se déplace réellement (pas de téléportation), enveloppé de
 *    flammes bleues avec une longue traînée (PhoenixFx.Meteor). Impact : onde, débris, fort recul, dégâts élevés, petit
 *    cratère (réglable, jamais dans les zones protégées), puis rebond.
 *  - TEMPÊTE DU PHÉNIX : des dizaines de plumes enflammées partent en éventail des ailes et convergent sur la zone visée
 *    (un seul objet réseau : le client calcule les trajectoires à partir d'une graine). Dégâts par vagues.
 *  - ULTIME (touche V) : combo scénarisé joué en cinématique, différent en hybride et en phénix (PhoenixUlt).
 * Jamais de dégâts au lanceur ; une seule touche par cible et par impact (sauf les coups enchaînés de l'ultime).
 */
public final class PhoenixAttacks {
	private static final List<Bird> BIRDS = new ArrayList<>();
	private static final Map<UUID, Meteor> METEORS = new HashMap<>();
	/** Blue Bird : lanceurs qui pointent leur cible pendant que la boule de feu se forme (id de la boule). */
	private static final Map<UUID, Integer> CHARGING = new HashMap<>();
	private static final Map<UUID, Storm> STORMS = new HashMap<>();
	private static final Map<UUID, Ult> ULTS = new HashMap<>();
	private static final List<Wave> WAVES = new ArrayList<>();
	private static int nextId = 1;

	private PhoenixAttacks() {}

	static void init() {}

	static void clearAll() {
		BIRDS.clear();
		METEORS.clear();
		CHARGING.clear();
		STORMS.clear();
		ULTS.clear();
		WAVES.clear();
	}

	static boolean busy(ServerPlayer p) {
		UUID id = p.getUUID();
		return METEORS.containsKey(id) || STORMS.containsKey(id) || CHARGING.containsKey(id) || ULTS.containsKey(id);
	}

	static void cancel(ServerPlayer p) {
		UUID id = p.getUUID();
		STORMS.remove(id);
		ULTS.remove(id);      // l'animation est coupée plus bas : le client du lanceur lâche la trajectoire et la cinématique
		Integer charge = CHARGING.remove(id);
		if (charge != null && p.level() instanceof ServerLevel sl) {
			// charge du Blue Bird interrompue : la boule de feu en formation s'éteint
			broadcast(sl, p.position(), new PhoenixFxPayload(PhoenixFxPayload.BLUE_BIRD_HIT, charge, p.getX(), p.getY(), p.getZ(), 0, 0, 0, 0.0F, 0, -1, 0));
		}
		Meteor m = METEORS.remove(id);
		if (m != null && m.falling) {
			// fin de la chute côté client (le météore visible disparaît avec l'animation)
			ServerPlayNetworking.send(p, new PhoenixFxPayload(PhoenixFxPayload.HOOIN_REBOUND, 0, p.getX(), p.getY(), p.getZ(), 0, 0, 0, 0, 0, -1, 0));
		}
		for (Iterator<Bird> it = BIRDS.iterator(); it.hasNext();) {
			Bird b = it.next();
			if (b.owner.equals(id)) {
				broadcast(b.level, b.pos, new PhoenixFxPayload(PhoenixFxPayload.BLUE_BIRD_HIT, b.id, b.pos.x, b.pos.y, b.pos.z, 0, 0, 0, 0.0F, 0, -1, 0));
				it.remove();
			}
		}
		WAVES.removeIf(w -> w.owner.equals(id));
		PhoenixState s = PhoenixAbilities.state(p);
		if (s.anim() != PhoenixAnim.ANIM_NONE) {
			p.setAttached(minepiece.noah.data.ModAttachments.PHOENIX, s.withAnim(PhoenixAnim.ANIM_NONE, -10_000L));
		}
	}

	// ------------------------------------------------------------------ outils

	static void broadcast(ServerLevel level, Vec3 at, PhoenixFxPayload p) {
		for (ServerPlayer sp : PlayerLookup.around(level, at, 160.0)) {
			ServerPlayNetworking.send(sp, p);
		}
	}

	static float scaled(ServerPlayer p, float base) {
		return (float) (base * (1.0 + PhoenixConfig.get().masteryDamageBonus * PhoenixAbilities.mastery(p)));
	}

	static double range(ServerPlayer p, double base) {
		return base * (1.0 + PhoenixConfig.get().masteryRangeBonus * PhoenixAbilities.mastery(p));
	}

	static Vec3 forward(ServerPlayer p) {
		return Vec3.directionFromRotation(0.0F, p.getYRot());
	}

	static Vec3 right(ServerPlayer p) {
		Vec3 f = forward(p);
		return new Vec3(-f.z, 0.0, f.x);
	}

	private static void anim(ServerPlayer p, int anim) {
		PhoenixAbilities.set(p, PhoenixAbilities.state(p).withAnim(anim, p.level().getGameTime()));
	}

	/** Cible visée : entité vivante dans un cône étroit (ligne de vue), sinon bloc visé, sinon point à portée max. */
	static Vec3 aim(ServerPlayer p, ServerLevel level, double range, Entity[] out) {
		Vec3 eye = p.getEyePosition();
		Vec3 look = p.getLookAngle();
		LivingEntity best = null;
		double bestScore = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(range), e -> e != p && e.isAlive() && !e.isSpectator())) {
			Vec3 c = e.position().add(0, e.getBbHeight() * 0.5, 0);
			Vec3 d = c.subtract(eye);
			double dist = d.length();
			if (dist > range || dist < 1.0) continue;
			double cos = d.normalize().dot(look);
			if (cos < Math.cos(Math.toRadians(11.0))) continue;
			if (level.clip(new ClipContext(eye, c, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.BLOCK) continue;
			double score = dist * (1.6 - cos);
			if (score < bestScore) {
				bestScore = score;
				best = e;
			}
		}
		if (best != null) {
			if (out != null) out[0] = best;
			return best.position().add(0, best.getBbHeight() * 0.5, 0);
		}
		BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : eye.add(look.scale(range));
	}

	/** Dégâts de zone + recul vers l'extérieur. Retourne le nombre de cibles touchées. */
	static int blast(ServerPlayer p, ServerLevel level, Vec3 c, double r, float damage, double knock, double lift, Set<UUID> already) {
		int n = 0;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(r), e -> e != p && e.isAlive())) {
			double d = e.position().add(0, e.getBbHeight() * 0.5, 0).distanceTo(c);
			if (d > r + e.getBbWidth() * 0.5) continue;
			if (already != null && !already.add(e.getUUID())) continue;
			float k = (float) (1.0 - 0.45 * Math.min(1.0, d / r));
			if (e.hurtServer(level, p.damageSources().playerAttack(p), damage * k)) {
				Vec3 push = e.position().subtract(c).multiply(1, 0, 1);
				push = push.lengthSqr() < 1.0E-4 ? forward(p) : push.normalize();
				e.push(push.x * knock * k, lift * k, push.z * knock * k);
				e.needsSync = true;
				n++;
			}
		}
		return n;
	}

	/** Petit cratère : quelques blocs fragiles arrachés autour de l'impact (jamais dans les zones protégées). */
	static void crater(ServerPlayer p, ServerLevel level, Vec3 c) {
		PhoenixConfig cfg = PhoenixConfig.get();
		if (!cfg.hooinCrater || cfg.hooinCraterRadius <= 0.1) return;
		double r = cfg.hooinCraterRadius;
		BlockPos center = BlockPos.containing(c.x, c.y - 0.5, c.z);
		int ir = (int) Math.ceil(r);
		for (int dx = -ir; dx <= ir; dx++)
			for (int dz = -ir; dz <= ir; dz++)
				for (int dy = -1; dy <= 0; dy++) {
					double d = Math.sqrt(dx * dx + dz * dz + dy * dy * 2.5);
					if (d > r) continue;
					BlockPos q = center.offset(dx, dy, dz);
					BlockState st = level.getBlockState(q);
					if (st.isAir() || !st.getFluidState().isEmpty()) continue;
					float hard = st.getDestroySpeed(level, q);
					if (hard < 0 || hard > cfg.hooinCraterMaxHardness) continue;
					if (!ZushiTerrain.allowed(level, q, p) || ShellsTownProtection.isProtected(level, q)) continue;
					level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, st), q.getX() + 0.5, q.getY() + 0.8, q.getZ() + 0.5, 6, 0.3, 0.3, 0.3, 0.15);
					level.setBlock(q, Blocks.AIR.defaultBlockState(), 3);
				}
	}

	static void debris(ServerLevel level, Vec3 c, double r) {
		BlockPos under = BlockPos.containing(c.x, c.y - 0.6, c.z);
		BlockState st = level.getBlockState(under);
		if (st.isAir()) {
			st = level.getBlockState(under.below());
		}
		if (!st.isAir()) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, st), c.x, c.y + 0.2, c.z, (int) (30 * r), r * 0.5, 0.25, r * 0.5, 0.35);
		}
		level.sendParticles(ParticleTypes.CLOUD, c.x, c.y + 0.3, c.z, (int) (10 * r), r * 0.45, 0.1, r * 0.45, 0.12);
	}

	// ------------------------------------------------------------------ Blue Bird

	/** Boule de feu en vol (simulée ici, dessinée par PhoenixFx.Fireball). */
	static final class Bird {
		final int id;
		final UUID owner;
		final ServerLevel level;
		Vec3 pos;
		Vec3 vel;
		Vec3 sentVel;
		final double speed;
		final float damage;
		final double radius;
		final double hitbox;
		final int targetId;
		int life;
		int age;
		Bird(int id, UUID owner, ServerLevel level, Vec3 pos, Vec3 vel, double speed, float damage, double radius, double hitbox, int targetId, int life) {
			this.id = id; this.owner = owner; this.level = level; this.pos = pos; this.vel = vel; this.sentVel = vel; this.speed = speed;
			this.damage = damage; this.radius = radius; this.hitbox = hitbox; this.targetId = targetId; this.life = life;
		}
	}

	/** Bout de l'aile droite tendue vers la cible : la boule de feu s'y forme (même calcul côté client : PhoenixFx.muzzle). */
	static Vec3 muzzle(ServerPlayer p, boolean full) {
		double g = full ? PhoenixAnim.FULL_GROWTH : 1.0;   // le grand phénix lance de plus loin et de plus haut
		return p.getEyePosition().add(p.getLookAngle().scale(full ? 2.3 * g : 1.4)).add(right(p).scale(full ? 0.7 * g : 0.35))
				.add(0, full ? -0.2 + 0.5 * (g - 1.0) : -0.2, 0);
	}

	/**
	 * Blue Bird : le phénix pointe sa cible (aile tendue, cible marquée), une grosse boule de feu bleue et jaune se forme au
	 * bout de l'aile, puis file jusqu'à la cible (guidée) et explose.
	 */
	static boolean blueBird(ServerPlayer p, ServerLevel level, int form) {
		PhoenixConfig c = PhoenixConfig.get();
		boolean full = form == PhoenixAnim.PHOENIX;
		double rng = range(p, full ? c.blueBirdRangeFull : c.blueBirdRangeHybrid);
		Entity[] locked = new Entity[1];
		Vec3 mark = aim(p, level, rng, locked);
		int id = nextId++;
		float size = full ? 1.45F : 1.0F;
		anim(p, PhoenixAnim.ANIM_BLUE_BIRD);
		CHARGING.put(p.getUUID(), id);
		broadcast(level, p.position(), new PhoenixFxPayload(PhoenixFxPayload.BLUE_BIRD_CHARGE, id, mark.x, mark.y, mark.z, 0, 0, 0, size,
				PhoenixAnim.BLUE_BIRD_RELEASE, p.getId(), locked[0] == null ? -1 : locked[0].getId()));
		level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.6F, 1.6F);
		level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BLAZE_BURN, SoundSource.PLAYERS, 0.9F, 1.3F);
		// la boule de feu part à la fin de la charge
		WAVES.add(new Wave(p.getUUID(), level.getGameTime() + PhoenixAnim.BLUE_BIRD_RELEASE, () -> {
			CHARGING.remove(p.getUUID());
			if (!p.isAlive() || p.isRemoved()) return;
			launch(p, level, id, full, rng, locked[0], mark);
		}));
		return true;
	}

	/** Départ de la boule de feu vers la cible pointée au début de la charge (créature suivie, sinon le point visé). */
	private static void launch(ServerPlayer p, ServerLevel level, int id, boolean full, double rng, Entity locked, Vec3 mark) {
		PhoenixConfig c = PhoenixConfig.get();
		Vec3 start = muzzle(p, full);
		Entity target = locked != null && locked.isAlive() && locked.level() == level && locked.distanceTo(p) < rng * 1.2 ? locked : null;
		Vec3 to = target != null ? target.position().add(0, target.getBbHeight() * 0.5, 0) : mark;
		double speed = full ? c.blueBirdSpeedFull : c.blueBirdSpeedHybrid;
		Vec3 dir = to.subtract(start);
		dir = dir.lengthSqr() < 1.0E-4 ? p.getLookAngle() : dir.normalize();
		int life = (int) Math.ceil(rng * 1.25 / speed) + 4;
		float size = full ? 1.45F : 1.0F;
		Bird b = new Bird(id, p.getUUID(), level, start, dir.scale(speed), speed, scaled(p, full ? c.blueBirdDamageFull : c.blueBirdDamageHybrid),
				full ? c.blueBirdExplosionRadiusFull : c.blueBirdExplosionRadiusHybrid, 0.45 + 0.35 * size, target == null ? -1 : target.getId(), life);
		BIRDS.add(b);
		broadcast(level, start, new PhoenixFxPayload(PhoenixFxPayload.BLUE_BIRD, id, start.x, start.y, start.z,
				(float) b.vel.x, (float) b.vel.y, (float) b.vel.z, size, full ? 1 : 0, p.getId(), life));
		level.playSound(null, start.x, start.y, start.z, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1.1F, 0.8F);
		level.playSound(null, start.x, start.y, start.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.9F, 0.7F);
		level.playSound(null, start.x, start.y, start.z, SoundEvents.PHANTOM_SWOOP, SoundSource.PLAYERS, 0.7F, 1.3F);
	}

	private static boolean tickBird(MinecraftServer server, Bird b) {
		ServerPlayer owner = server.getPlayerList().getPlayer(b.owner);
		if (owner == null) {
			broadcast(b.level, b.pos, new PhoenixFxPayload(PhoenixFxPayload.BLUE_BIRD_HIT, b.id, b.pos.x, b.pos.y, b.pos.z, 0, 0, 0, 0.0F, 0, -1, 0));
			return false;
		}
		if (b.life-- <= 0) {
			explode(owner, b, b.pos);      // portée maximale : elle explose en l'air
			return false;
		}
		b.age++;
		// guidage vers la cible pointée
		if (b.targetId >= 0) {
			Entity t = b.level.getEntity(b.targetId);
			if (t != null && t.isAlive()) {
				Vec3 want = t.position().add(0, t.getBbHeight() * 0.5, 0).subtract(b.pos);
				if (want.lengthSqr() > 1.0E-4) {
					Vec3 cur = b.vel.normalize();
					b.vel = cur.add(want.normalize().subtract(cur).scale(PhoenixConfig.get().blueBirdHoming)).normalize().scale(b.speed);
				}
			}
		}
		Vec3 from = b.pos, to = b.pos.add(b.vel);
		BlockHitResult bh = b.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
		Vec3 end = bh.getType() == HitResult.Type.BLOCK ? bh.getLocation() : to;
		LivingEntity hitE = null;
		double best = Double.MAX_VALUE;
		for (LivingEntity e : b.level.getEntitiesOfClass(LivingEntity.class, new AABB(from, end).inflate(1.5), e -> e != owner && e.isAlive() && !e.isSpectator())) {
			var hit = e.getBoundingBox().inflate(b.hitbox).clip(from, end);
			if (hit.isPresent()) {
				double d = hit.get().distanceToSqr(from);
				if (d < best) {
					best = d;
					hitE = e;
				}
			}
		}
		if (hitE != null || bh.getType() == HitResult.Type.BLOCK) {
			explode(owner, b, hitE != null ? hitE.position().add(0, hitE.getBbHeight() * 0.5, 0) : end);
			return false;
		}
		b.pos = to;
		// changement de cap : les clients recalent la boule (toutes les 2 ticks au plus)
		if (b.age % 2 == 0 && b.vel.distanceToSqr(b.sentVel) > 0.002) {
			b.sentVel = b.vel;
			broadcast(b.level, b.pos, new PhoenixFxPayload(PhoenixFxPayload.BLUE_BIRD_MOVE, b.id, b.pos.x, b.pos.y, b.pos.z,
					(float) b.vel.x, (float) b.vel.y, (float) b.vel.z, 0, 0, -1, 0));
		}
		return true;
	}

	/** Explosion de la boule de feu : dégâts pleins au centre (la cible touchée), recul vers l'extérieur. */
	private static void explode(ServerPlayer owner, Bird b, Vec3 at) {
		PhoenixConfig c = PhoenixConfig.get();
		blast(owner, b.level, at, b.radius, b.damage, c.blueBirdKnockback * 1.5, 0.45, null);
		broadcast(b.level, at, new PhoenixFxPayload(PhoenixFxPayload.BLUE_BIRD_HIT, b.id, at.x, at.y, at.z, 0, 0, 0, (float) b.radius, 1, owner.getId(), 0));
		b.level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y, at.z, 2, 0.4, 0.4, 0.4, 0.0);
		b.level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.4F, 1.05F);
		b.level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 1.0F, 0.8F);
	}

	// ------------------------------------------------------------------ Hoo-in : chute en météore bleu

	/** Un Hoo-in en cours : bond éventuel depuis le sol, puis chute en météore jusqu'à l'impact. */
	static final class Meteor {
		final long start;
		/** Début de la chute : tout de suite en l'air, après le bond depuis le sol. */
		final long fallAt;
		/** Lancé en vol : on reprend de la hauteur après l'impact. */
		final boolean flying;
		final Vec3 point;
		final int targetId;
		final float damage;
		final double radius;
		final boolean full;
		boolean falling;
		Meteor(long start, long fallAt, boolean flying, Vec3 point, int targetId, float damage, double radius, boolean full) {
			this.start = start; this.fallAt = fallAt; this.flying = flying; this.point = point; this.targetId = targetId;
			this.damage = damage; this.radius = radius; this.full = full;
		}
	}

	/**
	 * Hoo-in : le phénix tombe comme un météore bleu sur le point visé (créature suivie pendant la chute, sinon le sol sous
	 * le regard). En vol : chute immédiate depuis le ciel (dégâts « Air »). Au sol : bond, puis chute (dégâts « Ground »).
	 * Le joueur se déplace réellement (contrôleur client : PhoenixFlightClient), aucune téléportation.
	 */
	static boolean hooin(ServerPlayer p, ServerLevel level, int form, boolean flying) {
		PhoenixConfig c = PhoenixConfig.get();
		boolean full = form == PhoenixAnim.PHOENIX;
		float haki = HakiData.has(p, HakiData.F_ARM) ? (float) (1.0 + c.hooinHakiBonus) : 1.0F;
		long now = level.getGameTime();
		boolean leap = !flying && p.onGround();
		Entity[] target = new Entity[1];
		Vec3 point = meteorTarget(p, level, range(p, flying ? c.hooinAirRange : c.hooinLeapRange), target);
		float damage = scaled(p, flying ? (full ? c.hooinAirDamageFull : c.hooinAirDamageHybrid)
				: (full ? c.hooinGroundDamageFull : c.hooinGroundDamageHybrid)) * haki;
		double radius = (flying ? c.hooinAirRadius : c.hooinGroundRadius) + (full ? c.hooinFullRadiusBonus : 0.0);
		Meteor m = new Meteor(now, leap ? now + PhoenixAnim.HOOIN_LEAP_TICKS : now, flying, point,
				target[0] == null ? -1 : target[0].getId(), damage, radius, full);
		METEORS.put(p.getUUID(), m);
		if (leap) {
			// bond : le serveur impose la vitesse au client, un peu vers le point d'impact
			anim(p, PhoenixAnim.ANIM_HOOIN_LEAP);
			Vec3 h = point.subtract(p.position()).multiply(1, 0, 1);
			double dist = h.length();
			Vec3 push = dist > 1.0E-3 ? h.scale(Math.min(0.45, dist * 0.03) / dist) : Vec3.ZERO;
			p.setDeltaMovement(push.x, c.hooinLeapPower, push.z);
			p.connection.send(new ClientboundSetEntityMotionPacket(p));
			debris(level, p.position(), 1.2);
			level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, p.getX(), p.getY() + 0.2, p.getZ(), 16, 0.5, 0.1, 0.5, 0.06);
			level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 0.9F, 1.1F);
			level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.6F, 0.7F);
		} else {
			startFall(p, level, m);
		}
		return true;
	}

	/** Point d'impact : créature visée, sinon le sol (ou l'eau) sous le point visé : un météore descend toujours. */
	static Vec3 meteorTarget(ServerPlayer p, ServerLevel level, double range, Entity[] out) {
		Vec3 point = aim(p, level, range, out);
		if (out[0] != null) {
			return point;
		}
		point = point.subtract(p.getLookAngle().scale(0.3));     // juste devant la surface visée (mur, sol)
		BlockHitResult down = level.clip(new ClipContext(point, point.add(0, -48, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, p));
		if (down.getType() == HitResult.Type.BLOCK) {
			return down.getLocation();
		}
		return new Vec3(point.x, Math.min(point.y, p.getY() - 8.0), point.z);
	}

	/** La chute commence : animation de piqué, contrôle du lanceur (HOOIN_DIVE), météore visible de tous (HOOIN_METEOR). */
	private static void startFall(ServerPlayer p, ServerLevel level, Meteor m) {
		m.falling = true;
		anim(p, PhoenixAnim.ANIM_HOOIN_AIR);
		ServerPlayNetworking.send(p, new PhoenixFxPayload(PhoenixFxPayload.HOOIN_DIVE, 0, m.point.x, m.point.y, m.point.z, 0, 0, 0,
				(float) PhoenixConfig.get().hooinDiveSpeed, m.flying ? 1 : 0, m.targetId, 0));
		broadcast(level, p.position(), new PhoenixFxPayload(PhoenixFxPayload.HOOIN_METEOR, 0, p.getX(), p.getY(), p.getZ(), 0, 0, 0,
				m.full ? 1.5F : 1.0F, 0, p.getId(), PhoenixAnim.HOOIN_AIR_MAX));
		level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PHANTOM_SWOOP, SoundSource.PLAYERS, 1.2F, 0.55F);
		level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.9F, 0.5F);
	}

	private static boolean tickMeteor(ServerPlayer p, Meteor m, long now) {
		ServerLevel level = (ServerLevel) p.level();
		p.resetFallDistance();
		if (!m.falling) {
			if (now >= m.fallAt) {
				startFall(p, level, m);
			} else if ((now - m.start) % 2 == 0) {
				level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, p.getX(), p.getY() + 0.3, p.getZ(), 4, 0.3, 0.15, 0.3, 0.02);
			}
			return true;
		}
		long t = now - m.fallAt;
		Vec3 target = m.point;
		if (m.targetId >= 0) {
			Entity e = level.getEntity(m.targetId);
			if (e != null && e.isAlive()) {
				target = e.position().add(0, e.getBbHeight() * 0.5, 0);
			}
		}
		Vec3 feet = p.position().add(0, 0.3, 0);
		boolean contact = feet.distanceTo(target) < (m.targetId >= 0 ? 2.1 : 1.0);
		if (!contact) {
			// collision avec toute créature sur le chemin
			contact = !level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(1.1), e -> e != p && e.isAlive() && !e.isSpectator()).isEmpty();
		}
		boolean ground = t > 2 && (p.onGround() || p.horizontalCollision || p.verticalCollision || p.isInWater() || p.isInLava());
		if (contact || ground) {
			impact(p, level, m, contact && !ground ? feet : p.position());
			return false;
		}
		if (t % 4 == 0) {
			level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BLAZE_BURN, SoundSource.PLAYERS, 0.9F, 0.6F);
		}
		if (t > PhoenixAnim.HOOIN_AIR_MAX) {
			ServerPlayNetworking.send(p, new PhoenixFxPayload(PhoenixFxPayload.HOOIN_REBOUND, 0, p.getX(), p.getY(), p.getZ(), 0, 0.4F, 0, 0, 0, -1, 0));
			endAnim(p);
			return false;
		}
		return true;
	}

	/** Impact du météore : explosion de flammes bleues, onde de choc, débris, cratère, puis rebond. */
	private static void impact(ServerPlayer p, ServerLevel level, Meteor m, Vec3 at) {
		PhoenixConfig c = PhoenixConfig.get();
		// centre ramené au sol s'il est tout proche (cratère, débris)
		BlockHitResult down = level.clip(new ClipContext(at.add(0, 0.5, 0), at.add(0, -2.5, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		boolean onGround = down.getType() == HitResult.Type.BLOCK;
		Vec3 hit = onGround ? down.getLocation() : at;
		blast(p, level, hit.add(0, 0.5, 0), m.radius, m.damage, c.hooinKnockback * (m.flying ? 1.2 : 1.0), m.flying ? 0.7 : 0.55, null);
		if (onGround) {
			debris(level, hit, m.radius * 1.3);
			crater(p, level, hit);
		}
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, hit.x, hit.y + 0.3, hit.z, 24, m.radius * 0.4, 0.2, m.radius * 0.4, 0.06);
		broadcast(level, hit, new PhoenixFxPayload(PhoenixFxPayload.HOOIN_IMPACT, 0, hit.x, hit.y, hit.z, 0, -1, 0, (float) m.radius, 1, p.getId(), 0));
		level.playSound(null, hit.x, hit.y, hit.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.3F, 0.8F);
		level.playSound(null, hit.x, hit.y, hit.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 1.6F, 0.6F);
		level.playSound(null, hit.x, hit.y, hit.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 1.0F, 0.5F);
		// rebond : en vol, le phénix reprend de la hauteur ; depuis le sol, petit rebond en arrière
		Vec3 back = forward(p).scale(m.flying ? -0.35 : -0.2);
		ServerPlayNetworking.send(p, new PhoenixFxPayload(PhoenixFxPayload.HOOIN_REBOUND, 0, hit.x, hit.y, hit.z, (float) back.x,
				m.flying ? 1.05F : 0.45F, (float) back.z, 0, 1, -1, 0));
		PhoenixAbilities.flight(p).safeFall = 20;
		endAnim(p);
	}

	private static void endAnim(ServerPlayer p) {
		PhoenixState s = PhoenixAbilities.state(p);
		if (s.anim() == PhoenixAnim.ANIM_HOOIN_AIR || s.anim() == PhoenixAnim.ANIM_HOOIN_LEAP) {
			PhoenixAbilities.set(p, s.withAnim(PhoenixAnim.ANIM_NONE, -10_000L));
		}
	}

	// ------------------------------------------------------------------ Tempête du Phénix

	static final class Storm {
		final long start;
		final boolean full;
		Storm(long start, boolean full) { this.start = start; this.full = full; }
	}

	/** Action différée d'un lanceur (départ du Blue Bird, vagues de la tempête). */
	record Wave(UUID owner, long at, Runnable run) {}

	static boolean storm(ServerPlayer p, ServerLevel level, int form) {
		anim(p, PhoenixAnim.ANIM_STORM);
		STORMS.put(p.getUUID(), new Storm(level.getGameTime(), form == PhoenixAnim.PHOENIX));
		level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 0.9F, 1.2F);
		return true;
	}

	private static boolean tickStorm(ServerPlayer p, Storm s, long now) {
		long t = now - s.start;
		if (t != PhoenixAnim.STORM_RELEASE) {
			return t < PhoenixAnim.STORM_TICKS;
		}
		PhoenixConfig c = PhoenixConfig.get();
		ServerLevel level = (ServerLevel) p.level();
		Vec3 target = aim(p, level, range(p, s.full ? c.stormRangeFull : c.stormRangeHybrid), null);
		// cible au sol si on vise le ciel : les plumes s'abattent sur la zone
		BlockHitResult down = level.clip(new ClipContext(target, target.add(0, -6, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		if (down.getType() == HitResult.Type.BLOCK) {
			target = down.getLocation().add(0, 0.2, 0);
		}
		final Vec3 aimAt = target;
		double radius = s.full ? c.stormRadiusFull : c.stormRadiusHybrid;
		int feathers = s.full ? c.stormFeathersFull : c.stormFeathersHybrid;
		int seed = p.getRandom().nextInt();
		Vec3 origin = p.getEyePosition().add(0, s.full ? -0.4 : -0.2, 0);
		broadcast(level, origin, new PhoenixFxPayload(PhoenixFxPayload.STORM, seed, origin.x, origin.y, origin.z,
				(float) aimAt.x, (float) aimAt.y, (float) aimAt.z, (float) radius, s.full ? 1 : 0, p.getId(), feathers));
		level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.PHANTOM_SWOOP, SoundSource.PLAYERS, 1.2F, 0.9F);
		// les plumes arrivent par vagues (durée de vol : PhoenixFx.stormArrival)
		double dist = origin.distanceTo(aimAt);
		int travel = Mth.clamp((int) (dist / 1.6), 8, 22);
		float dmg = scaled(p, s.full ? c.stormWaveDamageFull : c.stormWaveDamageHybrid);
		for (int w = 0; w < c.stormWaves; w++) {
			int k = w;
			WAVES.add(new Wave(p.getUUID(), now + travel + w * 4L, () -> {
				blast(p, level, aimAt.add(0, 0.6, 0), radius, dmg, 0.25 + 0.1 * k, 0.18, null);
				level.playSound(null, aimAt.x, aimAt.y, aimAt.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.8F, 1.3F + 0.2F * k);
			}));
		}
		return true;
	}

	// ------------------------------------------------------------------ Ultime : combo en cinématique (PhoenixUlt)

	/** Un ultime en cours : repère du combo (partagé avec les clients), cible visée, boule de feu du phénix. */
	static final class Ult {
		final long start;
		final boolean full;
		final PhoenixUlt.Frame frame;
		final int targetId;
		final int birdId;
		final float hit;
		final float finisher;
		Ult(long start, boolean full, PhoenixUlt.Frame frame, int targetId, int birdId, float hit, float finisher) {
			this.start = start; this.full = full; this.frame = frame; this.targetId = targetId; this.birdId = birdId;
			this.hit = hit; this.finisher = finisher;
		}
	}

	static boolean inUlt(ServerPlayer p) {
		return ULTS.containsKey(p.getUUID());
	}

	/**
	 * Ultime (touche V) : combo scénarisé, différent en forme hybride et en phénix complet (PhoenixUlt). La cible visée
	 * (sinon un point au sol devant) est le centre du combo ; le serveur porte les coups aux instants prévus et tient la
	 * créature visée sur sa trajectoire ; le client du lanceur suit la trajectoire du lanceur et joue la cinématique.
	 */
	static boolean ult(ServerPlayer p, ServerLevel level, int form) {
		PhoenixConfig c = PhoenixConfig.get();
		boolean full = form == PhoenixAnim.PHOENIX;
		Entity[] target = new Entity[1];
		Vec3 aimed = meteorTarget(p, level, range(p, full ? c.ultRangeFull : c.ultRangeHybrid), target);
		Vec3 feet = target[0] != null ? target[0].position() : aimed;
		// sans cible, le combo a besoin d'élan : au moins quelques blocs devant le lanceur
		Vec3 flat = feet.subtract(p.position()).multiply(1, 0, 1);
		double minDist = full ? 7.0 : 4.0;
		if (target[0] == null && flat.length() < minDist) {
			feet = feet.add(forward(p).scale(minDist - flat.length()));
		}
		// ancre au sol sous la cible (une créature en l'air y sera écrasée)
		BlockHitResult down = level.clip(new ClipContext(feet.add(0, 0.5, 0), feet.add(0, -24, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, p));
		Vec3 anchor = down.getType() == HitResult.Type.BLOCK ? down.getLocation() : feet;
		float rise = (float) Math.max(0.0, feet.y - anchor.y);
		// le départ voyage en flottants dans le paquet : le serveur prend la même valeur que les clients
		Vec3 start = new Vec3((float) p.getX(), (float) p.getY(), (float) p.getZ());
		PhoenixUlt.Frame frame = PhoenixUlt.Frame.of(start, anchor, rise);
		float haki = HakiData.has(p, HakiData.F_ARM) ? (float) (1.0 + c.hooinHakiBonus) : 1.0F;
		long now = level.getGameTime();
		Ult u = new Ult(now, full, frame, target[0] == null ? -1 : target[0].getId(), nextId++,
				scaled(p, full ? c.ultHitDamageFull : c.ultHitDamageHybrid) * haki, scaled(p, full ? c.ultFinisherDamageFull : c.ultFinisherDamageHybrid) * haki);
		ULTS.put(p.getUUID(), u);
		anim(p, full ? PhoenixAnim.ANIM_ULT_FULL : PhoenixAnim.ANIM_ULT_HYBRID);
		PhoenixAbilities.ultFlight(p, now);
		broadcast(level, p.position(), new PhoenixFxPayload(PhoenixFxPayload.ULT, p.getRandom().nextInt(), anchor.x, anchor.y, anchor.z,
				(float) start.x, (float) start.y, (float) start.z, rise, full ? 1 : 0, p.getId(), u.targetId));
		level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 1.2F, full ? 0.7F : 1.0F);
		level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.9F, 0.6F);
		return true;
	}

	/** Créature visée encore là (et dans le même monde). */
	private static LivingEntity ultTarget(ServerLevel level, Ult u) {
		if (u.targetId < 0) return null;
		return level.getEntity(u.targetId) instanceof LivingEntity e && e.isAlive() ? e : null;
	}

	/** Centre du corps de la cible à l'instant t : la créature (tenue ou non), sinon le point scénarisé. */
	private static Vec3 ultBody(ServerLevel level, Ult u, double t) {
		LivingEntity e = ultTarget(level, u);
		if (e != null) return e.position().add(0, e.getBbHeight() * 0.5, 0);
		return PhoenixUlt.target(u.full, u.frame, t).add(0, 0.9, 0);
	}

	/**
	 * Un coup du combo autour de c (rayon r) : l'invulnérabilité qui suit un coup est levée (les coups s'enchaînent plus
	 * vite que le délai normal), recul dans la direction push (null : vers l'extérieur, force knock).
	 */
	private static int ultHit(ServerPlayer p, ServerLevel level, Vec3 c, double r, float damage, Vec3 push, double knock, double lift) {
		int n = 0;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(r + 1.0), e -> e != p && e.isAlive() && !e.isSpectator())) {
			double d = e.position().add(0, e.getBbHeight() * 0.5, 0).distanceTo(c);
			if (d > r + e.getBbWidth() * 0.5) continue;
			e.setInvulnerableTime(0);
			e.damageCooldownTime = 0;      // dans ce Minecraft, le délai entre deux dégâts
			if (e.hurtServer(level, p.damageSources().playerAttack(p), damage)) {
				Vec3 dir = push;
				if (dir == null) {
					dir = e.position().subtract(c).multiply(1, 0, 1);
					dir = dir.lengthSqr() < 1.0E-4 ? forward(p) : dir.normalize();
				}
				e.push(dir.x * knock, lift, dir.z * knock);
				e.needsSync = true;
				n++;
			}
		}
		return n;
	}

	/** Griffure (ou coup de pied) : dégâts sur la cible, griffures de feu dans le sens du coup. */
	private static void ultSlash(ServerPlayer p, ServerLevel level, Ult u, double t, Vec3 dir, float size, float damage) {
		PhoenixConfig c = PhoenixConfig.get();
		Vec3 body = ultBody(level, u, t);
		int hit = ultHit(p, level, body, c.ultHitRadius * (u.full ? 1.5 : 1.0), damage, dir, 0.15, 0.05);
		broadcast(level, body, new PhoenixFxPayload(PhoenixFxPayload.ONGLE_SLASH, 0, body.x, body.y, body.z, (float) dir.x, (float) dir.y, (float) dir.z,
				size, hit > 0 || u.targetId >= 0 ? 1 : 0, p.getId(), 0));
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, body.x, body.y, body.z, 10, 0.4, 0.4, 0.4, 0.08);
		level.playSound(null, body.x, body.y, body.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.1F, 0.7F + 0.1F * (float) (t % 3));
		level.playSound(null, body.x, body.y, body.z, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.9F, 0.6F);
	}

	/** Impact final : la cible est écrasée au sol, explosion de flammes bleues, onde, débris, cratère. */
	private static void ultImpact(ServerPlayer p, ServerLevel level, Ult u) {
		PhoenixConfig c = PhoenixConfig.get();
		Vec3 hit = u.frame.anchor();
		double radius = u.full ? c.ultImpactRadiusFull : c.ultImpactRadiusHybrid;
		ultHit(p, level, hit.add(0, 0.6, 0), radius, u.finisher, null, c.ultKnockback, 0.7);
		debris(level, hit, radius * 1.3);
		crater(p, level, hit);
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, hit.x, hit.y + 0.3, hit.z, 40, radius * 0.4, 0.3, radius * 0.4, 0.08);
		broadcast(level, hit, new PhoenixFxPayload(PhoenixFxPayload.HOOIN_IMPACT, 0, hit.x, hit.y, hit.z, 0, -1, 0, (float) radius, 1, p.getId(), 0));
		level.playSound(null, hit.x, hit.y, hit.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.6F, 0.7F);
		level.playSound(null, hit.x, hit.y, hit.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 1.8F, 0.5F);
		level.playSound(null, hit.x, hit.y, hit.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 1.2F, 0.4F);
	}

	private static boolean tickUlt(ServerPlayer p, Ult u, long now) {
		ServerLevel level = (ServerLevel) p.level();
		PhoenixConfig c = PhoenixConfig.get();
		int t = (int) (now - u.start);
		if (t > PhoenixUlt.ticks(u.full)) {
			return false;
		}
		p.resetFallDistance();
		PhoenixAbilities.flight(p).safeFall = 30;
		// la créature visée suit sa trajectoire jusqu'à l'impact (jamais un joueur : il garde la main sur son personnage)
		LivingEntity target = ultTarget(level, u);
		if (target != null && c.ultHoldTarget && !(target instanceof net.minecraft.world.entity.player.Player) && t <= PhoenixUlt.holdEnd(u.full)) {
			Vec3 q = PhoenixUlt.target(u.full, u.frame, t);
			target.setPos(q.x, q.y, q.z);
			target.setDeltaMovement(Vec3.ZERO);
			target.resetFallDistance();
			target.needsSync = true;
		}
		Vec3 caster = PhoenixUlt.caster(u.full, u.frame, t);
		Vec3 fwd = u.frame.dir();
		if (u.full) {
			switch (t) {
				case 1 -> {
					broadcast(level, caster, new PhoenixFxPayload(PhoenixFxPayload.HOOIN_IMPACT, 0, caster.x, caster.y + 0.2, caster.z, 0, 1, 0, 3.5F, 0, p.getId(), 0));
					level.playSound(null, caster.x, caster.y, caster.z, SoundEvents.ENDER_DRAGON_GROWL, SoundSource.PLAYERS, 0.7F, 1.6F);
				}
				case PhoenixUlt.FULL_STORM -> {
					// tempête : les plumes de feu partent des ailes et clouent la cible (trois vagues)
					Vec3 origin = p.getEyePosition().add(0, -0.4, 0);
					Vec3 aimAt = ultBody(level, u, t);
					int seed = p.getRandom().nextInt();
					broadcast(level, origin, new PhoenixFxPayload(PhoenixFxPayload.STORM, seed, origin.x, origin.y, origin.z,
							(float) aimAt.x, (float) aimAt.y, (float) aimAt.z, 3.5F, 1, p.getId(), c.stormFeathersFull));
					level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.PHANTOM_SWOOP, SoundSource.PLAYERS, 1.3F, 0.8F);
					int travel = Mth.clamp((int) (origin.distanceTo(aimAt) / 1.6), 8, 22);
					for (int w = 0; w < 3; w++) {
						long at = Math.min(now + travel + w * 3L, u.start + PhoenixUlt.FULL_SLASH - 2);
						float pitch = 1.3F + 0.2F * w;
						WAVES.add(new Wave(p.getUUID(), at, () -> {
							Vec3 b = ultBody(level, u, at - u.start);
							ultHit(p, level, b, 3.5, u.hit * 0.6F, fwd, 0.05, 0.02);
							level.playSound(null, b.x, b.y, b.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.8F, pitch);
						}));
					}
				}
				case 34 -> broadcast(level, caster, new PhoenixFxPayload(PhoenixFxPayload.ONGLE_TRAIL, 0, caster.x, caster.y, caster.z, 0, 0, 0,
						PhoenixAnim.FULL_GROWTH, 0, p.getId(), 14));
				case PhoenixUlt.FULL_SLASH -> ultSlash(p, level, u, t, fwd.add(0, 0.25, 0).normalize(), PhoenixAnim.FULL_GROWTH * 1.2F, u.hit * 1.5F);
				case PhoenixUlt.FULL_BIRD_CHARGE -> {
					Vec3 mark = ultBody(level, u, PhoenixUlt.FULL_BIRD_HIT);
					broadcast(level, p.position(), new PhoenixFxPayload(PhoenixFxPayload.BLUE_BIRD_CHARGE, u.birdId, mark.x, mark.y, mark.z, 0, 0, 0, 2.0F,
							PhoenixUlt.FULL_BIRD_LAUNCH - PhoenixUlt.FULL_BIRD_CHARGE, p.getId(), u.targetId));
					level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BLAZE_BURN, SoundSource.PLAYERS, 1.0F, 1.1F);
				}
				case PhoenixUlt.FULL_BIRD_LAUNCH -> {
					Vec3 from = muzzle(p, true);
					Vec3 to = PhoenixUlt.target(true, u.frame, PhoenixUlt.FULL_BIRD_HIT).add(0, 0.9, 0);
					int life = PhoenixUlt.FULL_BIRD_HIT - PhoenixUlt.FULL_BIRD_LAUNCH;
					Vec3 vel = to.subtract(from).scale(1.0 / life);
					broadcast(level, from, new PhoenixFxPayload(PhoenixFxPayload.BLUE_BIRD, u.birdId, from.x, from.y, from.z, (float) vel.x, (float) vel.y,
							(float) vel.z, 2.0F, 1, p.getId(), life));
					level.playSound(null, from.x, from.y, from.z, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1.3F, 0.7F);
					level.playSound(null, from.x, from.y, from.z, SoundEvents.PHANTOM_SWOOP, SoundSource.PLAYERS, 0.9F, 1.2F);
				}
				case PhoenixUlt.FULL_BIRD_HIT -> {
					Vec3 b = ultBody(level, u, t);
					ultHit(p, level, b, 3.2, u.hit * 1.6F, new Vec3(0, 1, 0), 0.0, 0.2);
					broadcast(level, b, new PhoenixFxPayload(PhoenixFxPayload.BLUE_BIRD_HIT, u.birdId, b.x, b.y, b.z, 0, 0, 0, 3.2F, 1, p.getId(), 0));
					level.sendParticles(ParticleTypes.EXPLOSION, b.x, b.y, b.z, 2, 0.4, 0.4, 0.4, 0.0);
					level.playSound(null, b.x, b.y, b.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.4F, 1.0F);
				}
				case PhoenixUlt.FULL_METEOR -> {
					broadcast(level, caster, new PhoenixFxPayload(PhoenixFxPayload.HOOIN_METEOR, 0, caster.x, caster.y, caster.z, 0, 0, 0, 1.5F, 0, p.getId(),
							PhoenixUlt.FULL_IMPACT - PhoenixUlt.FULL_METEOR + 4));
					level.playSound(null, caster.x, caster.y, caster.z, SoundEvents.PHANTOM_SWOOP, SoundSource.PLAYERS, 1.4F, 0.5F);
				}
				case PhoenixUlt.FULL_KICK -> ultSlash(p, level, u, t, new Vec3(0, -1, 0), PhoenixAnim.FULL_GROWTH, u.hit);
				case PhoenixUlt.FULL_IMPACT -> ultImpact(p, level, u);
				default -> {
				}
			}
		} else {
			switch (t) {
				case 1 -> {
					broadcast(level, caster, new PhoenixFxPayload(PhoenixFxPayload.HOOIN_IMPACT, 0, caster.x, caster.y + 0.2, caster.z, 0, 1, 0, 2.2F, 0, p.getId(), 0));
					level.playSound(null, caster.x, caster.y, caster.z, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.9F, 0.8F);
				}
				case 10 -> broadcast(level, caster, new PhoenixFxPayload(PhoenixFxPayload.ONGLE_TRAIL, 0, caster.x, caster.y, caster.z, 0, 0, 0, 1.0F, 0,
						p.getId(), 44));
				case PhoenixUlt.HYBRID_METEOR -> {
					broadcast(level, caster, new PhoenixFxPayload(PhoenixFxPayload.HOOIN_METEOR, 0, caster.x, caster.y, caster.z, 0, 0, 0, 1.0F, 0, p.getId(),
							PhoenixUlt.HYBRID_IMPACT - PhoenixUlt.HYBRID_METEOR + 4));
					level.playSound(null, caster.x, caster.y, caster.z, SoundEvents.PHANTOM_SWOOP, SoundSource.PLAYERS, 1.2F, 0.6F);
				}
				case PhoenixUlt.HYBRID_KICK -> ultSlash(p, level, u, t, new Vec3(0, -1, 0), 1.2F, u.hit * 1.2F);
				case PhoenixUlt.HYBRID_IMPACT -> ultImpact(p, level, u);
				default -> {
					for (int s : PhoenixUlt.HYBRID_SLASHES) {
						if (t == s) {
							// griffure dans le sens du passage (du lanceur vers la cible), la première à l'horizontale
							Vec3 d = s == PhoenixUlt.HYBRID_SLASHES[0] ? fwd
									: s == PhoenixUlt.HYBRID_SLASHES[1] ? fwd.add(0, 1.6, 0).normalize()
									: PhoenixUlt.target(false, u.frame, s).add(0, 0.9, 0).subtract(PhoenixUlt.caster(false, u.frame, s - 2)).normalize();
							ultSlash(p, level, u, t, d, 1.0F, u.hit);
						}
					}
				}
			}
		}
		if (t == PhoenixUlt.ticks(u.full)) {
			PhoenixAbilities.flight(p).safeFall = 40;
		}
		return true;
	}

	// ------------------------------------------------------------------ tick

	static void tick(MinecraftServer server) {
		if (!BIRDS.isEmpty()) {
			BIRDS.removeIf(b -> !tickBird(server, b));
		}
		if (!WAVES.isEmpty()) {
			List<Wave> due = new ArrayList<>();
			for (Iterator<Wave> it = WAVES.iterator(); it.hasNext();) {
				Wave w = it.next();
				ServerPlayer p = server.getPlayerList().getPlayer(w.owner());
				if (p == null) {
					it.remove();
					continue;
				}
				if (p.level().getGameTime() >= w.at()) {
					due.add(w);
					it.remove();
				}
			}
			due.forEach(w -> w.run().run());
		}
		tickMap(server, METEORS, (p, m, now) -> tickMeteor(p, m, now));
		tickMap(server, STORMS, (p, s, now) -> tickStorm(p, s, now));
		tickMap(server, ULTS, (p, u, now) -> tickUlt(p, u, now));
	}

	interface Step<T> {
		boolean tick(ServerPlayer p, T t, long now);
	}

	private static <T> void tickMap(MinecraftServer server, Map<UUID, T> map, Step<T> step) {
		if (map.isEmpty()) return;
		for (Iterator<Map.Entry<UUID, T>> it = map.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, T> e = it.next();
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			if (p == null || !p.isAlive() || !step.tick(p, e.getValue(), p.level().getGameTime())) {
				it.remove();
			}
		}
	}
}
