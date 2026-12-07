package minepiece.noah.sword.tech;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Outils de frappe des techniques (côté serveur) : choix des cibles par forme, dégâts, recul, effets. */
final class TechHits {
	private TechHits() {}

	static boolean canTarget(ServerPlayer owner, LivingEntity e) {
		return e != owner && e.isAlive() && !e.isRemoved() && !e.isSpectator() && !(e instanceof Player pl && pl.isCreative())
				&& !owner.isAlliedTo(e);
	}

	static Vec3 center(LivingEntity e) {
		return e.position().add(0, e.getBbHeight() * 0.5, 0);
	}

	/** Direction horizontale du regard (yaw en degrés, convention Minecraft). */
	static Vec3 flat(float yawDeg) {
		float y = yawDeg * Mth.DEG_TO_RAD;
		return new Vec3(-Mth.sin(y), 0, Mth.cos(y));
	}

	/** Rien de solide entre a et b ? */
	static boolean clear(ServerLevel level, LivingEntity from, Vec3 a, Vec3 b) {
		return level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, from)).getType() == HitResult.Type.MISS;
	}

	static List<LivingEntity> around(ServerLevel level, ServerPlayer p, AABB box) {
		return level.getEntitiesOfClass(LivingEntity.class, box, e -> canTarget(p, e));
	}

	/** Cibles d'un coup de forme donnée, vues depuis le joueur (ligne de vue vérifiée sauf pour PATH). */
	static List<LivingEntity> select(ServerLevel level, ServerPlayer p, TechDef.Hit h, Vec3 look, Vec3 pathFrom, Vec3 pathTo, float rangeK) {
		List<LivingEntity> out = new ArrayList<>();
		Vec3 eye = p.getEyePosition();
		Vec3 feet = p.position();
		Vec3 fwd = new Vec3(look.x, 0, look.z).normalize();
		float range = h.range() * rangeK;
		switch (h.shape()) {
			case PATH -> {
				Vec3 a = pathFrom.add(0, 0.9, 0), b = pathTo.add(0, 0.9, 0);
				AABB box = new AABB(a, b).inflate(h.width() + 1.0);
				for (LivingEntity e : around(level, p, box)) {
					if (segmentDistance(center(e), a, b) <= h.width() + e.getBbWidth() * 0.5) out.add(e);
				}
			}
			case CONE -> {
				double cos = Math.cos(Math.toRadians(h.angle()));
				for (LivingEntity e : around(level, p, p.getBoundingBox().inflate(range + 1.0))) {
					Vec3 d = center(e).subtract(eye);
					Vec3 dh = new Vec3(d.x, 0, d.z);
					double dist = dh.length();
					if (dist > range + e.getBbWidth() * 0.5 || Math.abs(center(e).y - (feet.y + 1.0)) > h.height()) continue;
					if (dist > 0.8 && dh.normalize().dot(fwd) < cos) continue;
					if (clear(level, p, eye, center(e))) out.add(e);
				}
			}
			case SPHERE -> {
				Vec3 c = feet.add(0, 1.0, 0).add(look.scale(h.offset()));
				for (LivingEntity e : around(level, p, new AABB(c, c).inflate(range + 1.0))) {
					if (center(e).distanceTo(c) <= range + e.getBbWidth() * 0.5 && clear(level, p, eye, center(e))) out.add(e);
				}
			}
			case RING -> {
				for (LivingEntity e : around(level, p, p.getBoundingBox().inflate(range + 1.0, h.height(), range + 1.0))) {
					Vec3 d = center(e).subtract(feet);
					if (Math.hypot(d.x, d.z) <= range + e.getBbWidth() * 0.5 && Math.abs(d.y - 1.0) <= h.height() && clear(level, p, eye, center(e))) {
						out.add(e);
					}
				}
			}
			case LINE -> {
				Vec3 a = feet.add(0, 0.6, 0), b = a.add(fwd.scale(range));
				for (LivingEntity e : around(level, p, new AABB(a, b).inflate(h.width() + 1.0, 2.0, h.width() + 1.0))) {
					if (segmentDistance(center(e), a, b) <= h.width() + e.getBbWidth() * 0.5) out.add(e);
				}
			}
		}
		return out;
	}

	/** Cibles dans le morceau de ligne [a, b] (front d'une onde qui avance au sol). */
	static List<LivingEntity> segment(ServerLevel level, ServerPlayer p, Vec3 a, Vec3 b, float width) {
		List<LivingEntity> out = new ArrayList<>();
		for (LivingEntity e : around(level, p, new AABB(a, b).inflate(width + 1.0, 2.0, width + 1.0))) {
			if (segmentDistance(center(e), a, b) <= width + e.getBbWidth() * 0.5) out.add(e);
		}
		return out;
	}

	static double segmentDistance(Vec3 q, Vec3 a, Vec3 b) {
		Vec3 ab = b.subtract(a);
		double l2 = ab.lengthSqr();
		double t = l2 < 1e-9 ? 0 : Mth.clamp(q.subtract(a).dot(ab) / l2, 0, 1);
		return q.distanceTo(a.add(ab.scale(t)));
	}

	/** Dégâts d'une technique : ignorent l'invulnérabilité temporaire (chaque coup prévu compte). */
	static void hurt(ServerLevel level, ServerPlayer owner, LivingEntity e, float amount) {
		e.setInvulnerableTime(0);
		e.damageCooldownTime = 0;
		e.hurtServer(level, level.damageSources().playerAttack(owner), amount);
	}

	static void push(LivingEntity e, Vec3 v) {
		double k = 1.0 - Math.min(1.0, e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)) * 0.7;
		e.setDeltaMovement(e.getDeltaMovement().add(v.scale(k)));
		e.needsSync = true;
		if (e instanceof ServerPlayer sp) sp.connection.send(new ClientboundSetEntityMotionPacket(sp));
	}

	/** Effets secondaires d'un coup : recul, soulèvement, attraction, feu, ralentissement. */
	static void effects(LivingEntity e, Vec3 dir, Vec3 pullTo, float knock, float up, float pull, int fire, int slow) {
		Vec3 v = new Vec3(dir.x, 0, dir.z).normalize().scale(knock).add(0, up, 0);
		if (pull > 0 && pullTo != null) {
			Vec3 to = pullTo.subtract(center(e));
			v = v.add(to.normalize().scale(Math.min(pull, to.length() * 0.3)));
		}
		if (v.lengthSqr() > 1e-4) push(e, v);
		if (fire > 0) e.igniteForSeconds(fire);
		if (slow > 0) e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, slow, 2, false, true));
	}
}
