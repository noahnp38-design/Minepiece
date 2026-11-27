package minepiece.noah.ability.moku;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.data.ModAttachments;
import minepiece.noah.particle.ModParticles;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Effet Logia du Moku Moku no Mi, comme dans l'anime : quand un coup physique traverse Smoker, la partie du corps
 * touchée (tête, torse avec les bras, ou jambes) se change en fumée — elle disparaît du modèle (côté client, voir
 * MokuAnim.hideMask), la fumée est soufflée dans le sens du coup — puis la fumée revient et la partie se reforme.
 * Synchronisé à tous les joueurs (attachement MOKU_LOGIA : temps de jeu du coup * 4 + partie).
 */
public final class MokuLogia {
	public static final int NONE = 0;
	public static final int HEAD = 1;
	public static final int TORSO = 2;
	public static final int LEGS = 3;
	/** Ticks pendant lesquels la partie touchée n'est que fumée (invisible) avant de se reformer. */
	public static final int DISSOLVE = 12;

	/** Dernier coup traversé, par joueur (une rafale de coups ne refait pas l'effet à chaque tick). */
	private static final Map<UUID, Long> LAST = new HashMap<>();
	/** Dissolutions en cours : joueur -> {partie, âge}. */
	private static final Map<ServerPlayer, int[]> ACTIVE = new HashMap<>();

	private MokuLogia() {}

	/** Partie touchée et ticks écoulés depuis le coup (avec la fraction de tick côté client) ; part = NONE si aucun. */
	public static int part(Player player) {
		Long v = player.getAttached(ModAttachments.MOKU_LOGIA);
		return v == null ? NONE : (int) (v & 3L);
	}

	public static float elapsed(Player player, float partial) {
		Long v = player.getAttached(ModAttachments.MOKU_LOGIA);
		return v == null ? -1.0F : (float) (player.level().getGameTime() - (v >> 2)) + partial;
	}

	/** Un coup physique vient de traverser le corps de fumée de p. */
	static void hit(ServerPlayer p, ServerLevel level, DamageSource source) {
		long now = level.getGameTime();
		Long last = LAST.get(p.getUUID());
		if (last != null && now - last < 5) {
			return;
		}
		LAST.put(p.getUUID(), now);
		double h = p.getBbHeight();
		// hauteur et direction du coup : position du projectile, ou visée de l'attaquant (un peu sous ses yeux)
		Entity direct = source.getDirectEntity();
		Entity attacker = source.getEntity();
		double impactY;
		Vec3 from;
		if (direct != null && !(direct instanceof LivingEntity)) {
			impactY = direct.getY() + direct.getBbHeight() * 0.5;
			from = direct.position().subtract(direct.getDeltaMovement().scale(3.0));
		} else if (attacker != null) {
			impactY = attacker.getEyeY() - 0.35 * attacker.getBbHeight() / 1.8;
			from = attacker.position();
		} else {
			impactY = p.getY() + h * 0.6;
			from = p.position().add(p.getLookAngle());
		}
		double rel = (impactY - p.getY()) / h;
		int part = rel > 0.8 ? HEAD : rel > 0.4 ? TORSO : LEGS;
		p.setAttached(ModAttachments.MOKU_LOGIA, now * 4L + part);

		Vec3 dir = p.position().subtract(from).multiply(1, 0, 1);
		dir = dir.lengthSqr() < 1.0E-4 ? p.getLookAngle().multiply(1, 0, 1).scale(-1) : dir.normalize();
		Vec3 c = center(p, part);
		double hw = halfWidth(part), hh = halfHeight(part, h);
		RandomSource r = level.getRandom();
		MokuFx.caster(p);   // le joueur touché garde la vue dégagée ; les autres voient son corps se disperser
		// la partie touchée se change en fumée, soufflée dans le sens du coup
		for (int i = 0; i < 14; i++) {
			Vec3 at = c.add((r.nextDouble() * 2 - 1) * hw, (r.nextDouble() * 2 - 1) * hh, (r.nextDouble() * 2 - 1) * hw);
			Vec3 v = dir.scale(0.06 + r.nextDouble() * 0.1).add((r.nextDouble() - 0.5) * 0.06, 0.01 + r.nextDouble() * 0.03,
					(r.nextDouble() - 0.5) * 0.06);
			MokuFx.velocity(level, i % 3 == 0 ? ModParticles.MOKU_PUFF : ModParticles.MOKU_SMOKE, at, v, false);
		}
		// le trou laissé par le coup, côté attaquant
		MokuFx.burst(level, c.subtract(dir.scale(0.3)), 6, 0.16, false);
		for (int i = 0; i < 3; i++) {
			MokuFx.velocity(level, ModParticles.MOKU_WISP, c.add((r.nextDouble() - 0.5) * hw, (r.nextDouble() - 0.5) * hh, 0),
					dir.scale(0.08).add(0, 0.03, 0), false);
		}
		MokuFx.caster(null);
		MokuFx.sound(level, c, SoundEvents.FIRE_EXTINGUISH, 0.5F, 1.6F);
		ACTIVE.put(p, new int[] {part, 0});
	}

	/**
	 * Pendant la dissolution, la partie cachée garde la forme d'une masse de fumée (bouffées dans son volume) ; à la fin,
	 * la fumée revient vers le corps et la partie se reforme.
	 */
	static void tick() {
		if (ACTIVE.isEmpty()) {
			return;
		}
		for (java.util.Iterator<Map.Entry<ServerPlayer, int[]>> it = ACTIVE.entrySet().iterator(); it.hasNext();) {
			Map.Entry<ServerPlayer, int[]> e = it.next();
			ServerPlayer p = e.getKey();
			int part = e.getValue()[0];
			int age = ++e.getValue()[1];
			if (!p.isAlive() || p.isRemoved() || age > DISSOLVE || !(p.level() instanceof ServerLevel level)) {
				it.remove();
				continue;
			}
			Vec3 c = center(p, part);
			double hw = halfWidth(part), hh = halfHeight(part, p.getBbHeight());
			RandomSource r = level.getRandom();
			MokuFx.caster(p);
			if (age < DISSOLVE - 3) {
				for (int i = 0; i < 3; i++) {
					Vec3 at = c.add((r.nextDouble() * 2 - 1) * hw * 0.8, (r.nextDouble() * 2 - 1) * hh * 0.8, (r.nextDouble() * 2 - 1) * hw * 0.8);
					MokuFx.velocity(level, i == 0 ? ModParticles.MOKU_SMOKE : ModParticles.MOKU_TRAIL, at,
							new Vec3((r.nextDouble() - 0.5) * 0.02, 0.01, (r.nextDouble() - 0.5) * 0.02), false);
				}
			} else if (age == DISSOLVE - 3) {
				// la fumée revient et la partie se reforme
				MokuFx.charge(level, c, 1.1, 12, false);
				MokuFx.trail(level, c, 4, hw * 0.6);
			}
			MokuFx.caster(null);
		}
	}

	private static Vec3 center(ServerPlayer p, int part) {
		double h = p.getBbHeight();
		return p.position().add(0, h * (part == HEAD ? 0.88 : part == TORSO ? 0.58 : 0.2), 0);
	}

	private static double halfWidth(int part) {
		return part == HEAD ? 0.27 : part == TORSO ? 0.45 : 0.25;
	}

	private static double halfHeight(int part, double h) {
		return part == HEAD ? 0.24 * h / 1.8 : 0.36 * h / 1.8;
	}

	static void forget(UUID id) {
		LAST.remove(id);
		ACTIVE.keySet().removeIf(p -> p.getUUID().equals(id));
	}

	static void cleanupAll() {
		LAST.clear();
		ACTIVE.clear();
	}
}
