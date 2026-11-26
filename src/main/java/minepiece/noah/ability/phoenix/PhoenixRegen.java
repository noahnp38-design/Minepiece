package minepiece.noah.ability.phoenix;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.HakiData;
import minepiece.noah.particle.ModParticles;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.Vec3;

/**
 * Passif de régénération du phénix (toutes formes, jamais d'intangibilité façon Logia : les coups touchent normalement).
 * Après un coup, une part des dégâts reçus se régénère progressivement : flammes bleues qui enveloppent la zone touchée
 * (rendu client à partir de PhoenixState.regen*), plumes lumineuses. Limites : délai avant le soin, plafond par coup,
 * « réserve de flammes » qui se vide en soignant et se recharge lentement. Les coups portés avec le Haki de l'Armement
 * se régénèrent beaucoup moins (regenHakiFactor). Tout varie avec la maîtrise (niveau du joueur).
 */
public final class PhoenixRegen {
	static final class Heal {
		double pending;
		double reserve = -1;
		long startAt;
		int zone;
	}

	private static final Map<UUID, Heal> HEALS = new HashMap<>();

	private PhoenixRegen() {}

	static void clearAll() {
		HEALS.clear();
	}

	static void forget(ServerPlayer p) {
		Heal h = HEALS.get(p.getUUID());
		if (h != null) {
			h.pending = 0;
		}
	}

	/** Zone touchée, d'après la position de la source par rapport au joueur. */
	static int zone(ServerPlayer p, DamageSource source) {
		Vec3 from = source.getSourcePosition();
		if (from == null) {
			return PhoenixAnim.ZONE_TORSO;
		}
		double dy = from.y - p.getY();
		if (source.getEntity() != null && source.getDirectEntity() == source.getEntity()) {
			dy = source.getEntity().getEyeY() - p.getY() - 0.25;
		}
		if (dy > 1.5) return PhoenixAnim.ZONE_HEAD;
		if (dy < 0.6) return PhoenixAnim.ZONE_LEGS;
		Vec3 f = Vec3.directionFromRotation(0.0F, p.yBodyRot);
		Vec3 d = from.subtract(p.position()).multiply(1, 0, 1);
		double side = f.x * d.z - f.z * d.x;
		if (d.lengthSqr() > 0.01 && Math.abs(side) > d.length() * 0.6) {
			return side > 0 ? PhoenixAnim.ZONE_RIGHT : PhoenixAnim.ZONE_LEFT;
		}
		return PhoenixAnim.ZONE_TORSO;
	}

	static void onDamaged(ServerPlayer p, DamageSource source, float amount) {
		PhoenixConfig c = PhoenixConfig.get();
		if (!c.regenEnabled || p.getAttached(ModAttachments.FRUIT) != DevilFruit.TORI_TORI_NO_MI_PHOENIX || !PhoenixAbilities.hasFruit(p)) {
			return;
		}
		if (!p.isAlive() || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return;
		}
		float m = PhoenixAbilities.mastery(p);
		double part = amount * (c.regenRatio + c.regenMasteryBonus * m);
		if (source.getEntity() instanceof ServerPlayer attacker && HakiData.has(attacker, HakiData.F_ARM)) {
			part *= c.regenHakiFactor;      // le Haki de l'Armement atteint le corps réel : la blessure se referme mal
		}
		part = Math.min(part, c.regenMaxPerHit);
		Heal h = HEALS.computeIfAbsent(p.getUUID(), id -> new Heal());
		if (h.reserve < 0) {
			h.reserve = c.regenReserveMax;
		}
		if (h.reserve <= 0.5) {
			return;
		}
		long now = p.level().getGameTime();
		h.pending = Math.min(c.regenReserveMax, h.pending + part);
		h.startAt = now + c.regenDelay;
		h.zone = zone(p, source);
		double rate = c.regenPerTick + c.regenPerTickMastery * m;
		long end = h.startAt + (long) Math.ceil(Math.min(h.pending, h.reserve) / rate) + 6;
		PhoenixState s = PhoenixAbilities.state(p);
		long start = now < s.regenEnd() ? s.regenStart() : now;
		PhoenixAbilities.set(p, s.withRegen(start, end, h.zone));
	}

	static void tick(MinecraftServer server) {
		if (HEALS.isEmpty()) {
			return;
		}
		PhoenixConfig c = PhoenixConfig.get();
		for (Iterator<Map.Entry<UUID, Heal>> it = HEALS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Heal> e = it.next();
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			Heal h = e.getValue();
			if (p == null) {
				it.remove();
				continue;
			}
			long now = p.level().getGameTime();
			if (h.pending > 0 && now >= h.startAt && p.isAlive()) {
				double rate = c.regenPerTick + c.regenPerTickMastery * PhoenixAbilities.mastery(p);
				double amount = Math.min(rate, Math.min(h.pending, h.reserve));
				if (amount > 0 && p.getHealth() < p.getMaxHealth()) {
					p.heal((float) amount);
					h.reserve -= amount;
				}
				h.pending -= Math.max(amount, rate);
				if (h.reserve <= 0) {
					h.pending = 0;
				}
				if (now % 4 == 0 && p.level() instanceof ServerLevel level) {
					Vec3 z = zonePos(p, h.zone);
					level.sendParticles(ModParticles.PHOENIX_FEATHER, z.x, z.y, z.z, 1, 0.25, 0.25, 0.25, 0.02);
					level.sendParticles(ModParticles.PHOENIX_SPARK, z.x, z.y, z.z, 2, 0.3, 0.3, 0.3, 0.03);
				}
				if (now % 16 == 0) {
					p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.FIRE_AMBIENT, SoundSource.PLAYERS, 0.5F, 1.6F);
				}
				if (h.pending <= 0) {
					PhoenixState s = PhoenixAbilities.state(p);
					PhoenixAbilities.set(p, s.withRegen(s.regenStart(), now + 6, s.regenZone()));
				}
			} else if (h.pending <= 0) {
				h.reserve = Math.min(c.regenReserveMax, h.reserve + c.regenReserveRefillPerSecond / 20.0);
			}
		}
	}

	static Vec3 zonePos(ServerPlayer p, int zone) {
		Vec3 f = Vec3.directionFromRotation(0.0F, p.yBodyRot);
		Vec3 r = new Vec3(-f.z, 0, f.x);
		return switch (zone) {
			case PhoenixAnim.ZONE_HEAD -> p.position().add(0, 1.65, 0);
			case PhoenixAnim.ZONE_LEGS -> p.position().add(0, 0.5, 0);
			case PhoenixAnim.ZONE_LEFT -> p.position().add(0, 1.15, 0).add(r.scale(-0.4));
			case PhoenixAnim.ZONE_RIGHT -> p.position().add(0, 1.15, 0).add(r.scale(0.4));
			default -> p.position().add(0, 1.1, 0);
		};
	}

	/** Réserve de flammes (0..1) pour l'affichage. */
	public static double reserve(ServerPlayer p) {
		Heal h = HEALS.get(p.getUUID());
		return h == null || h.reserve < 0 ? 1.0 : h.reserve / PhoenixConfig.get().regenReserveMax;
	}
}
