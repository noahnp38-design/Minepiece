package minepiece.noah.ability.mochi;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.MinePiece;
import minepiece.noah.network.MochiFxPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

/**
 * Le mochi colle : une entité touchée est ralentie (vitesse - 55 %) ou immobilisée (ni marche ni saut) pendant un moment.
 * Modificateurs d'attributs temporaires (jamais sauvegardés), retirés à la fin ou à la mort. Le client dessine le mochi
 * collé sur l'entité (MochiFxPayload.STICK).
 */
final class MochiSticky {
	private static final Identifier SLOW_ID = MinePiece.id("mochi_sticky");
	private static final Identifier JUMP_ID = MinePiece.id("mochi_sticky_jump");

	private record Stuck(LivingEntity entity, long until, boolean rooted) {}

	private static final Map<UUID, Stuck> STUCK = new HashMap<>();

	private MochiSticky() {}

	/** Ralentit l'entité pendant ticks (ne raccourcit jamais un engluement plus fort ou plus long). */
	static void slow(ServerLevel level, LivingEntity e, int ticks) {
		add(level, e, ticks, false);
	}

	/** Immobilise l'entité (ni marche ni saut) pendant ticks. */
	static void root(ServerLevel level, LivingEntity e, int ticks) {
		add(level, e, ticks, true);
	}

	private static void add(ServerLevel level, LivingEntity e, int ticks, boolean rooted) {
		long now = level.getGameTime();
		Stuck old = STUCK.get(e.getUUID());
		boolean r = rooted || (old != null && old.rooted() && old.until() > now);
		long until = Math.max(now + ticks, old == null ? 0 : old.until());
		STUCK.put(e.getUUID(), new Stuck(e, until, r));
		apply(e, r);
		if (rooted) {
			e.setDeltaMovement(new Vec3(0, Math.min(0, e.getDeltaMovement().y), 0));
		}
		MochiAbilities.send(level, MochiFxPayload.STICK, 0, e.position(), Vec3.ZERO, e.getBbWidth(), r ? 1 : 0, -1, e.getId(), (int) (until - now));
	}

	static boolean isRooted(LivingEntity e) {
		Stuck s = STUCK.get(e.getUUID());
		return s != null && s.rooted();
	}

	static void tick() {
		for (Iterator<Stuck> it = STUCK.values().iterator(); it.hasNext();) {
			Stuck s = it.next();
			LivingEntity e = s.entity();
			if (!e.isAlive() || e.isRemoved() || e.level().getGameTime() >= s.until()) {
				clear(e);
				it.remove();
			} else if (s.rooted()) {
				// collé au sol : plus aucun élan horizontal (les poussées des techniques passent quand même au tick suivant)
				Vec3 v = e.getDeltaMovement();
				if (e.onGround() && v.horizontalDistanceSqr() > 1.0E-4) {
					e.setDeltaMovement(v.x * 0.2, v.y, v.z * 0.2);
				}
			}
		}
	}

	private static void apply(LivingEntity e, boolean rooted) {
		AttributeInstance speed = e.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			speed.addOrUpdateTransientModifier(new AttributeModifier(SLOW_ID, rooted ? -1.0 : -0.55, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		AttributeInstance jump = e.getAttribute(Attributes.JUMP_STRENGTH);
		if (jump != null) {
			if (rooted) {
				jump.addOrUpdateTransientModifier(new AttributeModifier(JUMP_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			} else {
				jump.removeModifier(JUMP_ID);
			}
		}
	}

	private static void clear(LivingEntity e) {
		AttributeInstance speed = e.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			speed.removeModifier(SLOW_ID);
		}
		AttributeInstance jump = e.getAttribute(Attributes.JUMP_STRENGTH);
		if (jump != null) {
			jump.removeModifier(JUMP_ID);
		}
	}

	/** Mort de l'entité : plus rien de collé. */
	static void release(LivingEntity e) {
		if (STUCK.remove(e.getUUID()) != null) {
			clear(e);
		}
	}

	static void cleanupAll() {
		for (Stuck s : STUCK.values()) {
			clear(s.entity());
		}
		STUCK.clear();
	}
}
