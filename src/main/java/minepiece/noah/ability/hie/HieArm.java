package minepiece.noah.ability.hie;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.data.ModAttachments;
import minepiece.noah.particle.ModParticles;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

/**
 * Bras droit changé en glace pendant une technique (attachement ICE_ARM, dessiné par client/render/IceArmLayer, vue
 * extérieure et 1re personne) : valeur positive = début du gel ; valeur négative = -(début du dégel). Le bras reste glacé
 * jusqu'à {@link #thaw}, puis fond en THAW_TICKS (gouttes d'eau, éclats).
 */
final class HieArm {
	/** Durée du dégel du bras (identique à client/render/IceArmLayer). */
	static final int THAW_TICKS = 24;

	/** Dégels en cours : game time du début du dégel. */
	private static final Map<UUID, Long> THAWING = new HashMap<>();
	/** Dégels programmés : game time où le dégel doit commencer. */
	private static final Map<UUID, Long> SCHEDULED = new HashMap<>();

	private HieArm() {}

	/** Le bras gèle (sans effet s'il est déjà glacé). */
	static void freeze(ServerPlayer p) {
		THAWING.remove(p.getUUID());
		SCHEDULED.remove(p.getUUID());
		Long v = p.getAttached(ModAttachments.ICE_ARM);
		if (v == null || v < 0) {
			p.setAttached(ModAttachments.ICE_ARM, p.level().getGameTime());
		}
	}

	/** Le bras dégèle dans delay ticks. */
	static void thaw(ServerPlayer p, int delay) {
		if (p.getAttached(ModAttachments.ICE_ARM) == null) {
			return;
		}
		SCHEDULED.put(p.getUUID(), p.level().getGameTime() + Math.max(0, delay));
	}

	/** Bras rendu tout de suite (technique annulée). */
	static void clear(ServerPlayer p) {
		THAWING.remove(p.getUUID());
		SCHEDULED.remove(p.getUUID());
		p.removeAttached(ModAttachments.ICE_ARM);
	}

	static void tick(net.minecraft.server.MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Long>> it = SCHEDULED.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Long> e = it.next();
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			if (p == null) {
				it.remove();
				continue;
			}
			long now = p.level().getGameTime();
			if (now >= e.getValue()) {
				it.remove();
				p.setAttached(ModAttachments.ICE_ARM, -now);
				THAWING.put(p.getUUID(), now);
				HieAbilities.sound((ServerLevel) p.level(), p.position(), SoundEvents.POWDER_SNOW_BREAK, 0.8F, 1.3F);
			}
		}
		for (Iterator<Map.Entry<UUID, Long>> it = THAWING.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Long> e = it.next();
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			if (p == null) {
				it.remove();
				continue;
			}
			long elapsed = p.level().getGameTime() - e.getValue();
			if (elapsed < THAW_TICKS && p.level() instanceof ServerLevel level) {
				// la glace fond : gouttes d'eau et éclats qui tombent du bras
				Vec3 h = HieAbilities.hand(p);
				level.sendParticles(ParticleTypes.FALLING_WATER, h.x, h.y - 0.1, h.z, 1, 0.15, 0.1, 0.15, 0.0);
				if (elapsed % 4 == 0) {
					level.sendParticles(ModParticles.ICE_SHARD, h.x, h.y, h.z, 1, 0.15, 0.15, 0.15, 0.01);
				}
			} else {
				p.removeAttached(ModAttachments.ICE_ARM);
				it.remove();
			}
		}
	}

	static void cleanupAll() {
		THAWING.clear();
		SCHEDULED.clear();
	}
}
