package minepiece.noah.ability.mera;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

import minepiece.noah.network.MeraFxPayload;
import minepiece.noah.sound.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * W — Higan : Ace pointe les index des DEUX mains comme des pistolets et tire une rafale de petites balles de feu, en
 * alternant main droite et main gauche. Chaque balle est un vrai
 * projectile serveur (déplacement par petits pas : ne traverse ni mur ni ennemi), visée précise vers le point regardé,
 * dégâts modérés, petite explosion de flammes à l'impact (dégâts de zone réduits, aucun bloc cassé), cible enflammée.
 */
final class Higan {
	private static final List<Bullet> BULLETS = new ArrayList<>();
	private static final int MAX_BULLETS = 300;

	private Higan() {}

	private static final class Bullet {
		final ServerLevel level;
		final UUID owner;
		final int id;
		final Vec3 vel;
		Vec3 pos;
		int life;

		Bullet(ServerLevel level, UUID owner, int id, Vec3 pos, Vec3 vel, int life) {
			this.level = level;
			this.owner = owner;
			this.id = id;
			this.pos = pos;
			this.vel = vel;
			this.life = life;
		}
	}

	/** Un tir depuis le bout de l'index droit, vers le point visé. */
	static void fire(ServerPlayer p, ServerLevel level, int shot) {
		if (BULLETS.size() >= MAX_BULLETS) {
			return;
		}
		MeraConfig cfg = MeraConfig.get();
		// les deux mains tirent en alternance (main principale d abord)
		int main = p.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT ? -1 : 1;
		int side = shot % 2 == 0 ? main : -main;
		Vec3 finger = MeraAbilities.handPos(p, side, 0.75);
		Vec3 target = MeraAbilities.aim(p, cfg.higanRange);
		RandomSource r = level.getRandom();
		Vec3 dir = target.subtract(finger);
		dir = dir.lengthSqr() < 1.0E-4 ? p.getLookAngle() : dir.normalize();
		dir = dir.add(r.nextGaussian() * cfg.higanSpread, r.nextGaussian() * cfg.higanSpread, r.nextGaussian() * cfg.higanSpread).normalize();
		Vec3 vel = dir.scale(cfg.higanSpeed);
		int life = (int) Math.ceil(cfg.higanRange / cfg.higanSpeed);
		Bullet b = new Bullet(level, p.getUUID(), MeraNet.newId(), finger, vel, life);
		BULLETS.add(b);
		MeraNet.send(level, 1.0, MeraFxPayload.HIGAN_SHOT, b.id, finger, vel, cfg.higanRadius, shot, p.getId(), life);
		// son : la détonation sèche à chaque balle, le souffle du feu toutes les 4
		level.playSound(null, finger.x, finger.y, finger.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.55F, 1.5F + r.nextFloat() * 0.3F);
		if (shot % 4 == 0) {
			level.playSound(null, finger.x, finger.y, finger.z, ModSounds.FIRE_GUN, SoundSource.PLAYERS, 0.5F, 1.1F);
		}
	}

	static void tick(MinecraftServer server) {
		for (Iterator<Bullet> it = BULLETS.iterator(); it.hasNext();) {
			Bullet b = it.next();
			if (!step(b)) {
				it.remove();
			}
		}
	}

	/** @return false quand la balle est finie */
	private static boolean step(Bullet b) {
		MeraConfig cfg = MeraConfig.get();
		if (b.life-- <= 0) {
			MeraNet.send(b.level, 1.0, MeraFxPayload.HIGAN_HIT, b.id, b.pos, Vec3.ZERO, 0.0, 0.0, -1, 0);
			return false;
		}
		int steps = Math.max(1, (int) Math.ceil(b.vel.length() / 0.4));
		Vec3 step = b.vel.scale(1.0 / steps);
		for (int i = 0; i < steps; i++) {
			Vec3 next = b.pos.add(step);
			BlockPos bp = BlockPos.containing(next);
			if (!b.level.isLoaded(bp)) {
				MeraNet.send(b.level, 1.0, MeraFxPayload.HIGAN_HIT, b.id, b.pos, Vec3.ZERO, 0.0, 0.0, -1, 0);
				return false;
			}
			BlockState st = b.level.getBlockState(bp);
			if (!st.getCollisionShape(b.level, bp).isEmpty()) {
				impact(b, b.pos, b.vel.normalize().scale(-1), null);
				return false;
			}
			AABB box = new AABB(next, next).inflate(cfg.higanRadius);
			for (LivingEntity e : b.level.getEntitiesOfClass(LivingEntity.class, box, e -> MeraAbilities.target(e, b.owner))) {
				impact(b, next, b.vel.normalize().scale(-1), e);
				return false;
			}
			b.pos = next;
		}
		return true;
	}

	private static void impact(Bullet b, Vec3 at, Vec3 normal, LivingEntity direct) {
		MeraConfig cfg = MeraConfig.get();
		if (direct != null) {
			MeraAbilities.hurt(b.level, b.owner, direct, cfg.higanDamage, cfg.higanBurnSeconds);
			direct.push(b.vel.x * 0.06, 0.08, b.vel.z * 0.06);
		}
		// petite explosion : dégâts de zone réduits (35 %), pas de bloc cassé
		if (cfg.higanBlastRadius > 0.1) {
			AABB box = new AABB(at, at).inflate(cfg.higanBlastRadius);
			for (LivingEntity e : b.level.getEntitiesOfClass(LivingEntity.class, box, e -> MeraAbilities.target(e, b.owner) && e != direct)) {
				if (e.position().add(0, e.getBbHeight() * 0.5, 0).distanceTo(at) <= cfg.higanBlastRadius) {
					MeraAbilities.hurt(b.level, b.owner, e, cfg.higanDamage * 0.35, Math.max(1, cfg.higanBurnSeconds / 2));
				}
			}
		}
		MeraNet.send(b.level, 1.0, MeraFxPayload.HIGAN_HIT, b.id, at, normal, cfg.higanBlastRadius, 1.0, -1, 0);
		b.level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.45F, 1.9F);
		b.level.playSound(null, at.x, at.y, at.z, SoundEvents.LAVA_POP, SoundSource.PLAYERS, 0.6F, 1.2F);
	}

	static void cleanupAll() {
		BULLETS.clear();
	}
}
