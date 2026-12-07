package minepiece.noah.sword.tech;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Lames d'air des techniques (36 Pound Ho, Yakkodori, Nigiri, tornades...) simulées par le serveur : déplacement,
 * collisions avec les blocs (la lame s'arrête au mur, sauf "blocks": true) et avec les entités (rayon size, traverse
 * pierce cibles), dégâts et effets. Les clients reçoivent le départ (BladePayload) et la fin (BladeEndPayload) et
 * simulent la même trajectoire pour la dessiner.
 *
 * Lame persistante (life &gt; 0, ex. Kokujo O Tatsu Maki) : avance lentement pendant life ticks et frappe tout ce qui
 * est dans son rayon toutes les 10 ticks (attraction, soulèvement).
 */
public final class TechBlades {
	private TechBlades() {}

	static final int PERSISTENT_EVERY = 10;
	private static final List<Blade> BLADES = new ArrayList<>();
	private static int nextId = 1;

	static final class Blade {
		final int id;
		final ServerPlayer owner;
		final TechRunner.Run run;
		final TechDef.Shot shot;
		final int shotIndex;
		final ServerLevel level;
		Vec3 pos, dir;
		float size, damage;
		double travelled;
		int age, pierceLeft;
		final Set<Integer> hit = new HashSet<>();
		final int group;
		final boolean leader;
		boolean dead;

		Blade(int id, TechRunner.Run run, TechDef.Shot shot, int shotIndex, Vec3 pos, Vec3 dir, float damage, int group, boolean leader) {
			this.id = id;
			this.run = run;
			this.owner = run.player;
			this.shot = shot;
			this.shotIndex = shotIndex;
			this.level = (ServerLevel) run.player.level();
			this.pos = pos;
			this.dir = dir;
			this.size = shot.size();
			this.damage = damage;
			this.pierceLeft = shot.pierce();
			this.group = group;
			this.leader = leader;
		}
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(TechBlades::tick);
	}

	/** Lance les lames d'un tir de la technique (count lames côte à côte, dans la direction du regard). */
	static void spawn(TechRunner.Run run, TechDef.Shot shot, int shotIndex) {
		ServerPlayer p = run.player;
		Vec3 look = p.getLookAngle();
		float yaw = p.getYRot() + shot.yaw();
		float pitch = Math.max(-80, Math.min(80, p.getXRot() + shot.pitch()));
		Vec3 dir = Vec3.directionFromRotation(pitch, yaw).normalize();
		if (shot.ground()) dir = new Vec3(dir.x, 0, dir.z).normalize();
		Vec3 right = new Vec3(-dir.z, 0, dir.x).normalize();
		if (right.lengthSqr() < 1e-6) right = new Vec3(1, 0, 0);
		Vec3 origin = shot.ground() ? p.position().add(dir.scale(1.2)).add(0, 0.1, 0) : p.getEyePosition().add(look.scale(0.9)).add(0, -0.25, 0);
		float damage = run.damage(shot.coef());
		int group = nextId;
		for (int k = 0; k < shot.count(); k++) {
			float off = (k - (shot.count() - 1) * 0.5F) * shot.spacing();
			Vec3 at = origin.add(right.scale(off)).add(0, (k - (shot.count() - 1) * 0.5F) * shot.rise(), 0);
			Blade b = new Blade(nextId++, run, shot, shotIndex, at, dir, damage, group, k == 0);
			BLADES.add(b);
			TechNet.around(p, new TechNet.BladePayload(b.id, p.getId(), run.def.id(), shotIndex, at.x, at.y, at.z, (float) dir.x, (float) dir.y,
					(float) dir.z, shot.speed(), shot.range() * run.rangeK, shot.size(), shot.roll(), run.seed + k * 7919, run.flags));
		}
	}

	private static void tick(MinecraftServer server) {
		if (!server.tickRateManager().runsNormally()) return;   // monde figé (/tick freeze) : tout attend, comme les autres attaques
		Iterator<Blade> it = BLADES.iterator();
		while (it.hasNext()) {
			Blade b = it.next();
			if (b.dead || b.owner.isRemoved() || b.level != b.owner.level()) {
				it.remove();
				continue;
			}
			b.age++;
			// fusion : les lames du groupe ne font plus qu'une (la première, plus grosse, qui porte les dégâts de toutes)
			if (b.shot.merge() > 0 && b.age == b.shot.merge() && b.shot.count() > 1) {
				if (b.leader) {
					b.size *= 1.6F;
					b.damage *= Math.max(1.0F, b.shot.count() * 0.8F);
				} else {
					b.dead = true;
					it.remove();
					continue;
				}
			}
			if (b.shot.life() > 0) {
				persistent(b);
			} else {
				flying(b);
			}
			if (b.dead) it.remove();
		}
	}

	private static void flying(Blade b) {
		double step = b.shot.speed();
		double range = b.shot.range() * b.run.rangeK;
		int sub = Math.max(1, (int) Math.ceil(step / 0.5));
		for (int s = 0; s < sub && !b.dead; s++) {
			Vec3 next = b.pos.add(b.dir.scale(step / sub));
			if (b.shot.ground()) next = ground(b.level, next);
			if (!b.shot.blocks()) {
				BlockHitResult r = b.level.clip(new ClipContext(b.pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, b.owner));
				if (r.getType() == HitResult.Type.BLOCK) {
					end(b, r.getLocation(), false);
					return;
				}
			}
			for (LivingEntity e : TechHits.around(b.level, b.owner, new AABB(b.pos, next).inflate(b.size))) {
				if (b.hit.contains(e.getId())) continue;
				if (TechHits.segmentDistance(TechHits.center(e), b.pos, next) > b.size + e.getBbWidth() * 0.5) continue;
				strike(b, e);
				if (b.pierceLeft-- <= 0) {
					end(b, TechHits.center(e), true);
					return;
				}
			}
			b.travelled += step / sub;
			b.pos = next;
			if (b.travelled >= range) {
				end(b, b.pos, false);
				return;
			}
		}
	}

	private static void persistent(Blade b) {
		Vec3 next = b.pos.add(b.dir.scale(b.shot.speed()));
		next = ground(b.level, next);
		if (b.level.clip(new ClipContext(b.pos.add(0, 0.5, 0), next.add(0, 0.5, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, b.owner))
				.getType() == HitResult.Type.BLOCK) {
			next = b.pos;   // contre un mur la tornade tourne sur place
		}
		b.pos = next;
		if (b.age % PERSISTENT_EVERY == 1) {
			AABB box = new AABB(b.pos, b.pos).inflate(b.size, 0, b.size).expandTowards(0, b.size * 1.8, 0);
			for (LivingEntity e : TechHits.around(b.level, b.owner, box)) {
				Vec3 d = TechHits.center(e).subtract(b.pos);
				if (Math.hypot(d.x, d.z) > b.size + e.getBbWidth() * 0.5) continue;
				strike(b, e);
			}
		}
		if (b.age >= b.shot.life()) end(b, b.pos, false);
	}

	private static void strike(Blade b, LivingEntity e) {
		b.hit.add(e.getId());
		if (b.shot.life() > 0) b.hit.clear();   // persistante : peut retoucher la même cible au passage suivant
		float amount = b.damage * b.run.behavior.multiplier(b.run, e);
		TechHits.hurt(b.level, b.owner, e, amount);
		TechHits.effects(e, b.dir, b.pos.add(0, b.size * 0.9, 0), b.shot.knock(), b.shot.up(), b.shot.pull(), b.shot.fire(), 0);
		b.run.registerHit(e);
		TechNet.fx(b.level, "blade_hit", TechHits.center(e), b.dir, b.size, b.run.flags);
	}

	private static void end(Blade b, Vec3 at, boolean hit) {
		b.dead = true;
		TechNet.around(b.level, at, new TechNet.BladeEndPayload(b.id, at.x, at.y, at.z, hit));
	}

	/** Point posé sur le sol (cherche 3 blocs plus bas, 1 plus haut). */
	static Vec3 ground(ServerLevel level, Vec3 at) {
		BlockPos bp = BlockPos.containing(at.x, at.y + 1.0, at.z);
		for (int k = 0; k < 5; k++) {
			BlockPos below = bp.below();
			if (!level.getBlockState(below).getCollisionShape(level, below).isEmpty() && level.getBlockState(bp).getCollisionShape(level, bp).isEmpty()) {
				return new Vec3(at.x, bp.getY() + 0.05, at.z);
			}
			bp = below;
		}
		return at;
	}

	/** Toutes les lames d'un joueur disparaissent (déconnexion, mort). */
	static void clear(ServerPlayer p) {
		BLADES.removeIf(b -> b.owner == p);
	}
}
