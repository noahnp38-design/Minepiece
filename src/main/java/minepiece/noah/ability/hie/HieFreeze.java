package minepiece.noah.ability.hie;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.network.HieFxPayload;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/**
 * Créatures prises dans la glace (Ice Time, Ice Age, Pheasant Beak), comme les victimes d'Aokiji : la glace monte depuis le
 * point de contact et recouvre tout le corps (client : coque de glace facettée qui s'étend), la créature est figée sur
 * place (position imposée, sans IA), puis :
 *  - si on la frappe pendant qu'elle est gelée (un coup, une lance, n'importe quels dégâts sauf le froid), la statue vole
 *    en éclats et la créature subit les dégâts de bris (breakDamage) ;
 *  - sinon, au bout de la durée, la glace fond et tombe en morceaux, la créature est libérée (encore ralentie).
 */
final class HieFreeze {
	private static final class Frozen {
		final LivingEntity e;
		final ServerLevel level;
		final ServerPlayer owner;
		final Vec3 pos;
		final long start;
		final int spread;
		long end;
		final float breakDamage;
		final boolean wasNoAi;
		boolean hit;

		Frozen(LivingEntity e, ServerLevel level, ServerPlayer owner, int spread, int total, float breakDamage) {
			this.e = e;
			this.level = level;
			this.owner = owner;
			this.pos = e.position();
			this.start = level.getGameTime();
			this.spread = spread;
			this.end = start + total;
			this.breakDamage = breakDamage;
			this.wasNoAi = e instanceof Mob m && m.isNoAi();
		}
	}

	private static final Map<UUID, Frozen> FROZEN = new HashMap<>();

	/** Branché par HieAbilities.init (après la protection Logia : un coup qui traverse un Logia ne brise rien). */
	static void init() {
		// un coup sur une statue de glace (une fois la glace montée, après les dégâts du gel lui-même) la brise : on le note, le bris a lieu au tick suivant
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			Frozen f = FROZEN.get(entity.getUUID());
			if (f != null && !source.is(DamageTypeTags.IS_FREEZING) && f.level.getGameTime() - f.start > f.spread + 2) {
				f.hit = true;
			}
			return true;
		});
	}

	private HieFreeze() {}

	/** Vrai si l'entité est actuellement prise dans la glace. */
	static boolean frozen(LivingEntity e) {
		return FROZEN.containsKey(e.getUUID());
	}

	/**
	 * Gèle e : la glace monte depuis contact en spread ticks, la statue dure total ticks en tout ; breakDamage : dégâts si
	 * la statue est brisée. Une créature déjà gelée voit seulement sa statue durer plus longtemps.
	 */
	static void freeze(ServerLevel level, ServerPlayer owner, LivingEntity e, Vec3 contact, int spread, int total, float breakDamage) {
		Frozen cur = FROZEN.get(e.getUUID());
		if (cur != null) {
			cur.end = Math.max(cur.end, level.getGameTime() + total);
			return;
		}
		Frozen f = new Frozen(e, level, owner, spread, total, breakDamage);
		FROZEN.put(e.getUUID(), f);
		if (e instanceof Mob m) {
			m.setNoAi(true);
		}
		HieAbilities.chill(e, total + 40, 9);
		HieAbilities.send(level, HieFxPayload.ENCASE, 0, contact, Vec3.ZERO, spread, HieAbilities.haki(owner) ? 1 : 0,
				owner == null ? -1 : owner.getId(), e.getId(), total);
		HieAbilities.sound(level, contact, SoundEvents.PLAYER_HURT_FREEZE, 1.0F, 0.8F);
		HieAbilities.sound(level, contact, SoundEvents.GLASS_PLACE, 1.2F, 0.6F);
	}

	static void tick() {
		if (FROZEN.isEmpty()) {
			return;
		}
		List<Frozen> broken = new ArrayList<>();
		for (Iterator<Frozen> it = FROZEN.values().iterator(); it.hasNext();) {
			Frozen f = it.next();
			long now = f.level.getGameTime();
			if (!f.e.isAlive() || f.e.isRemoved() || f.e.level() != f.level) {
				it.remove();
				end(f, true);
				continue;
			}
			if (f.hit) {
				it.remove();
				broken.add(f);
				continue;
			}
			if (now >= f.end) {
				it.remove();
				end(f, false);
				continue;
			}
			HieAbilities.hold(f.e, f.pos);
			if (now % 10 == 0) {
				f.e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 30, 9, false, false));
				f.e.addEffect(new MobEffectInstance(MobEffects.MINING_FATIGUE, 30, 4, false, false));
				f.e.setTicksFrozen(Math.max(f.e.getTicksFrozen(), f.e.getTicksRequiredToFreeze() + 40));
			}
			if (now % 6 == 0) {
				HieParticles.frozenTick(f.level, f.e, 1.0);
			}
		}
		// bris après la boucle : les dégâts de bris ne doivent pas toucher à la liste pendant qu'on la parcourt
		for (Frozen f : broken) {
			end(f, true);
			if (f.e.isAlive() && f.breakDamage > 0) {
				HieAbilities.hurt(f.level, f.owner, f.e, f.breakDamage);
			}
		}
	}

	/** Fin du gel : bris (éclats, gros son) ou fonte ; la créature retrouve son IA et reste un peu ralentie. */
	private static void end(Frozen f, boolean shatter) {
		if (f.e instanceof Mob m && !f.wasNoAi) {
			m.setNoAi(false);
		}
		Vec3 c = HieAbilities.center(f.e);
		HieAbilities.send(f.level, HieFxPayload.ENCASE_END, 0, c, Vec3.ZERO, 0, shatter ? 1 : 0, f.owner == null ? -1 : f.owner.getId(),
				f.e.getId(), HieTimes.ENCASE_BREAK);
		if (shatter) {
			HieParticles.shards(f.level, c, 2.0);
			HieAbilities.sound(f.level, c, SoundEvents.GLASS_BREAK, 2.0F, 0.6F);
			HieAbilities.sound(f.level, c, SoundEvents.AMETHYST_CLUSTER_BREAK, 1.6F, 0.7F);
		} else {
			HieParticles.shards(f.level, c, 1.0);
			HieAbilities.sound(f.level, c, SoundEvents.POWDER_SNOW_BREAK, 1.2F, 0.8F);
			if (f.e.isAlive()) {
				f.e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 60, 2));
			}
		}
	}

	/** Libère tout de suite une entité gelée (mort, nettoyage). */
	static void release(LivingEntity e, boolean shatter) {
		Frozen f = FROZEN.remove(e.getUUID());
		if (f != null) {
			end(f, shatter);
		}
	}

	/** Arrêt du serveur : toutes les créatures retrouvent leur IA (rien ne reste figé dans le monde sauvegardé). */
	static void cleanupAll() {
		for (Frozen f : FROZEN.values()) {
			if (f.e instanceof Mob m && !f.wasNoAi) {
				m.setNoAi(false);
			}
		}
		FROZEN.clear();
	}
}
