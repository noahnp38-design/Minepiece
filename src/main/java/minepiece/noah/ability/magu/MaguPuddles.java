package minepiece.noah.ability.magu;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Flaques de magma TEMPORAIRES (jamais de vraie lave, aucun bloc modifié) : posées au sol par les impacts, elles
 * brûlent qui se tient dedans pendant qu'elles sont chaudes, refroidissent (orange -> rouge -> croûte noire) et
 * disparaissent en 3 à 5 s. Le serveur gère les dégâts périodiques ; le rendu (modèle plat animé, bulles, fumée,
 * refroidissement) est fait côté client à partir d'un seul message.
 * Lave EN FEU (pluie du Ryusei Kazan) : la flaque reste bien plus longtemps (ryuseiLavaTicks, ~20 s), des flammes
 * visuelles montent dessus, et elle brûle pendant presque toute sa vie. Toujours aucun bloc posé (choix du joueur).
 */
final class MaguPuddles {
	private record Puddle(ServerLevel level, UUID owner, Vec3 pos, double r, long born, int life, boolean fire) {}

	private static final List<Puddle> PUDDLES = new ArrayList<>();

	private MaguPuddles() {}

	static void cleanupAll() {
		PUDDLES.clear();
	}

	/** Pose une flaque au sol sous pos (rien si pas de sol tout proche, ou si le tronçon n'est pas chargé). */
	static void spawn(ServerLevel level, UUID owner, Vec3 pos, double r, Entity ignore) {
		spawn(level, owner, pos, r, ignore, 0, false);
	}

	/** Idem, durée imposée (life > 0) et lave en feu (fire : flammes visuelles, brûle presque toute sa vie). */
	static void spawn(ServerLevel level, UUID owner, Vec3 pos, double r, Entity ignore, int fixedLife, boolean fire) {
		MaguConfig cfg = MaguConfig.get();
		if (!cfg.puddles || cfg.maxPuddles <= 0 || !level.hasChunkAt(BlockPos.containing(pos))) {
			return;
		}
		Vec3 top = pos.add(0, 1.0, 0);
		HitResult g = level.clip(new ClipContext(top, top.add(0, -4.5, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY,
				ignore == null ? net.minecraft.world.phys.shapes.CollisionContext.empty() : net.minecraft.world.phys.shapes.CollisionContext.of(ignore)));
		if (g.getType() == HitResult.Type.MISS) {
			return;
		}
		Vec3 at = g.getLocation();
		// pas sur l'eau : le magma s'y fige aussitôt (vapeur)
		if (!level.getFluidState(BlockPos.containing(at.add(0, -0.05, 0))).isEmpty()
				|| !level.getFluidState(BlockPos.containing(at.add(0, 0.1, 0))).isEmpty()) {
			MaguAbilities.send(level, MaguFxPayload.STEAM, 0, at, Vec3.ZERO, r, 0, -1, 0);
			return;
		}
		while (PUDDLES.size() >= cfg.maxPuddles) {
			PUDDLES.remove(0);
		}
		int life = fixedLife > 0 ? fixedLife + level.getRandom().nextInt(Math.max(1, fixedLife / 8))
				: cfg.puddleMinTicks + level.getRandom().nextInt(Math.max(1, cfg.puddleMaxTicks - cfg.puddleMinTicks + 1));
		Puddle p = new Puddle(level, owner, at, r, level.getGameTime(), life, fire);
		PUDDLES.add(p);
		MaguAbilities.send(level, MaguFxPayload.PUDDLE, 0, at.add(0, 0.02, 0), Vec3.ZERO, r, fire ? 1 : 0, level.getRandom().nextInt(100000), life);
	}

	static void tick(MinecraftServer server) {
		MaguConfig cfg = MaguConfig.get();
		for (Iterator<Puddle> it = PUDDLES.iterator(); it.hasNext();) {
			Puddle p = it.next();
			long age = p.level().getGameTime() - p.born();
			if (age >= p.life()) {
				it.remove();
				continue;
			}
			// seule la partie encore chaude (avant la croûte noire) brûle ; la lave en feu brûle presque jusqu'au bout
			if (age % cfg.puddleDamageInterval != 0 || age > p.life() * (p.fire() ? 0.85 : 0.7)) {
				continue;
			}
			Entity ownerE = p.level().getEntity(p.owner());
			ServerPlayer owner = ownerE instanceof ServerPlayer sp ? sp : null;
			double top = p.fire() ? 1.6 : 0.9;   // les flammes lèchent plus haut
			AABB box = new AABB(p.pos().x - p.r(), p.pos().y - 0.3, p.pos().z - p.r(), p.pos().x + p.r(), p.pos().y + top, p.pos().z + p.r());
			for (Entity e : p.level().getEntities((Entity) null, box, x -> x instanceof LivingEntity)) {
				LivingEntity le = (LivingEntity) e;
				if (!le.isAlive() || le.isSpectator() || le.getUUID().equals(p.owner())) {
					continue;
				}
				if (le.getAttached(ModAttachments.FRUIT) == DevilFruit.MAGU_MAGU_NO_MI) {
					continue;   // le magma ne brûle pas un autre corps de magma
				}
				double dx = le.getX() - p.pos().x, dz = le.getZ() - p.pos().z;
				if (dx * dx + dz * dz > p.r() * p.r() * 0.85) {
					continue;
				}
				le.setInvulnerableTime(0);
				le.hurtServer(p.level(), owner != null ? p.level().damageSources().playerAttack(owner) : p.level().damageSources().hotFloor(),
						(float) (cfg.puddleDamage * cfg.damageMultiplier));
				if (cfg.puddleBurnSeconds > 0 && le.isAlive()) {
					le.igniteForSeconds(cfg.puddleBurnSeconds);
				}
			}
		}
	}
}
