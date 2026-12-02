package minepiece.noah.ability.moku;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.ability.LogiaBody;
import minepiece.noah.data.ModAttachments;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Effet Logia du Moku Moku no Mi, comme dans l'anime : quand un coup physique traverse Smoker (sans Haki de l'Armement),
 * son corps se change en fumée LÀ OÙ il est touché — tête, torse, bras ou jambe —, le coup passe au travers, la fumée
 * s'échappe dans le sens du coup et se dissipe, puis revient et le corps se reforme.
 * Même mécanisme que les autres Logia (LogiaBody, élément SMOKE, synchronisé à tous) ; le dessin de la fumée est côté
 * client (client/logia/SmokeBody, appelé par LogiaBodyLayer). Le serveur ajoute seulement le son du souffle.
 */
public final class MokuLogia {
	/** Anciennes parties entières (attachement MOKU_LOGIA, plus utilisé : l'ouverture est maintenant locale, LogiaBody). */
	public static final int NONE = 0;
	public static final int HEAD = 1;
	public static final int TORSO = 2;
	public static final int LEGS = 3;
	public static final int DISSOLVE = 12;

	/** Dernier souffle de fumée, par joueur (une rafale de coups ne refait pas le son à chaque tick). */
	private static final Map<UUID, Long> LAST = new HashMap<>();

	private MokuLogia() {}

	/** Ancienne partie entière dissoute (toujours NONE : voir LogiaBody). */
	public static int part(Player player) {
		Long v = player.getAttached(ModAttachments.MOKU_LOGIA);
		return v == null ? NONE : (int) (v & 3L);
	}

	public static float elapsed(Player player, float partial) {
		Long v = player.getAttached(ModAttachments.MOKU_LOGIA);
		return v == null ? -1.0F : (float) (player.level().getGameTime() - (v >> 2)) + partial;
	}

	/** Un coup physique (corps à corps) vient de traverser le corps de fumée de p. */
	static void hit(ServerPlayer p, ServerLevel level, DamageSource source) {
		Vec3[] i = minepiece.noah.ability.LogiaProtection.impact(p, source);
		dissolve(p, level, i[0], i[1]);
	}

	/** Un projectile (flèche, balle...) traverse le corps de fumée de p en "at", dans la direction "dir". */
	public static void passThrough(ServerPlayer p, Vec3 at, Vec3 dir) {
		if (p.level() instanceof ServerLevel level) {
			Vec3 flat = dir.multiply(1, 0, 1);
			dissolve(p, level, at, flat.lengthSqr() < 1.0E-4 ? p.getLookAngle().multiply(1, 0, 1).scale(-1) : flat.normalize());
		}
	}

	/** La partie touchée s'ouvre en fumée (LogiaBody) ; un souffle de fumée part dans le sens du coup. */
	private static void dissolve(ServerPlayer p, ServerLevel level, Vec3 at, Vec3 dir) {
		boolean fresh = LogiaBody.open(p, at, dir, LogiaBody.SMOKE);
		long now = level.getGameTime();
		Long last = LAST.get(p.getUUID());
		if (last != null && now - last < 5) {
			return;
		}
		LAST.put(p.getUUID(), now);
		// souffle de fumée (la fumée elle-même, attachée au corps, est dessinée par les clients)
		MokuFx.sound(level, at, SoundEvents.FIRE_EXTINGUISH, fresh ? 0.45F : 0.3F, 1.7F);
		if (fresh) {
			MokuFx.sound(level, at, SoundEvents.WOOL_BREAK, 0.5F, 0.6F);
		}
	}

	/** Plus rien à suivre côté serveur : la fumée qui se dissipe puis revient est dessinée par les clients. */
	static void tick() {}

	static void forget(UUID id) {
		LAST.remove(id);
	}

	static void cleanupAll() {
		LAST.clear();
	}
}
