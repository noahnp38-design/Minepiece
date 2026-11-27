package minepiece.noah.ability.moku;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.particle.ModParticles;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Effet Logia, comme dans l'anime : quand un coup physique traverse un Logia, la partie du corps touchée (tête, torse avec
 * les bras, ou jambes) se change en son élément — fumée (Moku), flammes (Mera), foudre (Goro), glace (Hie) —, disparaît
 * du modèle (côté client, voir MokuAnim.hideMask), l'élément est soufflé dans le sens du coup, puis il revient et la
 * partie se reforme. Synchronisé à tous les joueurs (attachement MOKU_LOGIA : temps de jeu du coup * 4 + partie).
 * Les particules proches des yeux du joueur touché ne lui sont pas envoyées (elles couvriraient sa vue) : c'est son client
 * qui lui montre l'effet, à sa façon (voir client/LogiaHitFx : mains qui se dissolvent à la 1re personne).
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

	/** Un coup physique vient de traverser le corps du Logia p. */
	public static void hit(ServerPlayer p, ServerLevel level, DamageSource source) {
		Vec3[] i = minepiece.noah.ability.LogiaProtection.impact(p, source);
		dissolve(p, level, i[0].y, i[1]);
	}

	/** Un projectile (flèche, balle...) traverse le corps du Logia p en "at", dans la direction "dir". */
	public static void passThrough(ServerPlayer p, Vec3 at, Vec3 dir) {
		if (p.level() instanceof ServerLevel level) {
			Vec3 flat = dir.multiply(1, 0, 1);
			dissolve(p, level, at.y, flat.lengthSqr() < 1.0E-4 ? p.getLookAngle().multiply(1, 0, 1).scale(-1) : flat.normalize());
		}
	}

	// ------------------------------------------------------------------ élément de chaque Logia

	/**
	 * Particules de l'élément du fruit : 0 = la matière (gros volume), 1 = éclats soufflés par le coup, 2 = fines traînées.
	 * Partagé avec le client (effet vu par le joueur touché). Null si ce fruit n'est pas un Logia.
	 */
	public static ParticleOptions particle(DevilFruit fruit, int kind) {
		if (fruit == null) {
			return null;
		}
		return switch (fruit) {
			case MOKU_MOKU_NO_MI -> kind == 0 ? ModParticles.MOKU_SMOKE : kind == 1 ? ModParticles.MOKU_PUFF : ModParticles.MOKU_TRAIL;
			case MERA_MERA_NO_MI -> kind == 0 ? ParticleTypes.FLAME : kind == 1 ? ParticleTypes.FLAME : ParticleTypes.SMALL_FLAME;
			case GORO_GORO_NO_MI -> kind == 0 ? ModParticles.ELECTRIC_BLUE : kind == 1 ? ModParticles.ELECTRIC_SPARK : ModParticles.ELECTRIC_ARC;
			case HIE_HIE_NO_MI -> kind == 0 ? ModParticles.FROST_MIST : kind == 1 ? ModParticles.ICE_SHARD : ModParticles.ICE_SPARKLE;
			default -> null;
		};
	}

	private static SoundEvent sound(DevilFruit fruit) {
		return switch (fruit) {
			case MERA_MERA_NO_MI -> SoundEvents.FIRECHARGE_USE;
			case GORO_GORO_NO_MI -> SoundEvents.BEEHIVE_WORK;
			case HIE_HIE_NO_MI -> SoundEvents.GLASS_BREAK;
			default -> SoundEvents.FIRE_EXTINGUISH;
		};
	}

	/** La partie touchée (selon la hauteur de l'impact) se change en élément, soufflé dans la direction dir. */
	private static void dissolve(ServerPlayer p, ServerLevel level, double impactY, Vec3 dir) {
		DevilFruit fruit = p.getAttached(ModAttachments.FRUIT);
		if (particle(fruit, 0) == null) {
			return;
		}
		long now = level.getGameTime();
		Long last = LAST.get(p.getUUID());
		if (last != null && now - last < 5) {
			return;
		}
		LAST.put(p.getUUID(), now);
		double h = p.getBbHeight();
		double rel = (impactY - p.getY()) / h;
		int part = rel > 0.8 ? HEAD : rel > 0.4 ? TORSO : LEGS;
		p.setAttached(ModAttachments.MOKU_LOGIA, now * 4L + part);

		Vec3 c = center(p, part);
		double hw = halfWidth(part), hh = halfHeight(part, h);
		RandomSource r = level.getRandom();
		MokuFx.caster(p);   // le joueur touché garde la vue dégagée ; les autres voient son corps se disperser
		// la partie touchée se change en élément, soufflé dans le sens du coup
		for (int i = 0; i < 14; i++) {
			Vec3 at = c.add((r.nextDouble() * 2 - 1) * hw, (r.nextDouble() * 2 - 1) * hh, (r.nextDouble() * 2 - 1) * hw);
			Vec3 v = dir.scale(0.06 + r.nextDouble() * 0.1).add((r.nextDouble() - 0.5) * 0.06, 0.01 + r.nextDouble() * 0.03,
					(r.nextDouble() - 0.5) * 0.06);
			MokuFx.velocity(level, particle(fruit, i % 3 == 0 ? 1 : 0), at, v, false);
		}
		if (fruit == DevilFruit.MOKU_MOKU_NO_MI) {
			// le trou laissé par le coup, côté attaquant
			MokuFx.burst(level, c.subtract(dir.scale(0.3)), 6, 0.16, false);
		} else {
			for (int i = 0; i < 6; i++) {
				Vec3 v = new Vec3(r.nextDouble() - 0.5, r.nextDouble() * 0.6 - 0.1, r.nextDouble() - 0.5).normalize().scale(0.12);
				MokuFx.velocity(level, particle(fruit, 1), c.subtract(dir.scale(0.3)), v, false);
			}
		}
		for (int i = 0; i < 3; i++) {
			MokuFx.velocity(level, fruit == DevilFruit.MOKU_MOKU_NO_MI ? ModParticles.MOKU_WISP : particle(fruit, 2),
					c.add((r.nextDouble() - 0.5) * hw, (r.nextDouble() - 0.5) * hh, 0), dir.scale(0.08).add(0, 0.03, 0), false);
		}
		MokuFx.caster(null);
		MokuFx.sound(level, c, sound(fruit), fruit == DevilFruit.GORO_GORO_NO_MI ? 0.7F : 0.5F,
				fruit == DevilFruit.GORO_GORO_NO_MI ? 2.0F : fruit == DevilFruit.HIE_HIE_NO_MI ? 1.7F : 1.6F);
		ACTIVE.put(p, new int[] {part, 0});
	}

	/**
	 * Pendant la dissolution, la partie cachée garde la forme d'une masse de son élément (particules dans son volume) ; à la
	 * fin, l'élément revient vers le corps et la partie se reforme.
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
			DevilFruit fruit = p.getAttached(ModAttachments.FRUIT);
			if (!p.isAlive() || p.isRemoved() || age > DISSOLVE || !(p.level() instanceof ServerLevel level) || particle(fruit, 0) == null) {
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
					MokuFx.velocity(level, particle(fruit, i == 0 ? 0 : 2), at,
							new Vec3((r.nextDouble() - 0.5) * 0.02, 0.01, (r.nextDouble() - 0.5) * 0.02), false);
				}
			} else if (age == DISSOLVE - 3) {
				// l'élément revient et la partie se reforme
				reform(level, fruit, c, hw, r);
			}
			MokuFx.caster(null);
		}
	}

	private static void reform(ServerLevel level, DevilFruit fruit, Vec3 c, double hw, RandomSource r) {
		switch (fruit) {
			case MOKU_MOKU_NO_MI -> {
				MokuFx.charge(level, c, 1.1, 12, false);
				MokuFx.trail(level, c, 4, hw * 0.6);
			}
			case GORO_GORO_NO_MI -> {
				for (int i = 0; i < 10; i++) {
					Vec3 off = new Vec3(r.nextDouble() - 0.5, (r.nextDouble() - 0.5) * 0.8, r.nextDouble() - 0.5).normalize().scale(0.9);
					MokuFx.velocity(level, ModParticles.ELECTRIC_CHARGE, c, off, false);
				}
			}
			default -> {
				// flammes ou éclats de glace qui reviennent vers le corps
				for (int i = 0; i < 10; i++) {
					Vec3 off = new Vec3(r.nextDouble() - 0.5, (r.nextDouble() - 0.5) * 0.8, r.nextDouble() - 0.5).normalize().scale(0.9);
					MokuFx.velocity(level, particle(fruit, 2), c.add(off), off.scale(-0.06), false);
				}
			}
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
