package minepiece.noah.ability.gomu.gear5;

import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.HakiData;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Éveil secret du Gomu Gomu no Mi. Le premier coup normalement mortel déclenche l'éveil si le joueur a le Gomu Gomu no Mi,
 * a débloqué le Haki des Rois (même inactif) et ne s'est jamais éveillé. Aucune condition de niveau ni de Gear.
 *
 * Le serveur intercepte la mort AVANT son traitement final (ALLOW_DEATH) : pas d'écran de mort, pas de perte d'inventaire
 * ni d'XP, pas de réapparition. Le joueur reste à 1 PV, invulnérable et immobile pendant les 20 s de la cinématique, puis
 * récupère toute sa santé et entre en Gear 5. L'éveil et la résurrection consommée sont sauvegardés tout de suite : une
 * reconnexion ne donne jamais une seconde résurrection. Les morts suivantes sont normales.
 */
final class Gear5Awakening {
	private Gear5Awakening() {}

	static void init() {
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> !intercept(entity, source));
	}

	/** Vrai si la mort est annulée (éveil déclenché, ou déjà en cours dans le même tick). */
	private static boolean intercept(LivingEntity entity, DamageSource source) {
		if (!(entity instanceof ServerPlayer p) || !(p.level() instanceof ServerLevel level)) {
			return false;
		}
		Gear5State s = Gear5.state(p);
		if (s.phase() == Gear5Timeline.AWAKENING) {
			// plusieurs coups mortels dans le même tick : un seul éveil, le joueur reste en vie
			p.setHealth(1.0F);
			return true;
		}
		if (!eligible(p, source)) {
			return false;
		}
		p.setHealth(1.0F);
		Gear5.startAwakening(level, p, true);
		return true;
	}

	static boolean eligible(ServerPlayer p, DamageSource source) {
		if (p.isSpectator() || p.getAttached(ModAttachments.FRUIT) != DevilFruit.GOMU_GOMU_NO_MI) {
			return false;
		}
		if (source != null && source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return false;   // /kill, le vide : jamais d'éveil
		}
		if (p.getMainHandItem().is(Items.TOTEM_OF_UNDYING) || p.getOffhandItem().is(Items.TOTEM_OF_UNDYING)) {
			return false;   // un totem tenu garde la priorité
		}
		Gear5Save save = Gear5.save(p);
		if (save.awakened() || save.reviveUsed()) {
			return false;
		}
		return HakiData.storedMastery(p, HakiData.KING) >= 1 || HakiData.unlocked(p, HakiData.KING);
	}

	/** Gameplay de la chronologie (le reste est dessiné par chaque client à partir du tick de départ). */
	static void tick(ServerLevel level, ServerPlayer p, long age) {
		if (p.getHealth() < 1.0F) {
			p.setHealth(1.0F);
		}
		p.resetFallDistance();
		p.clearFire();
		for (int i = 0; i < Gear5Timeline.PULSE_TICKS.length; i++) {
			if (age == Gear5Timeline.PULSE_TICKS[i]) {
				bounce(level, p, Gear5Timeline.PULSE_RADII[i] + 0.75, 0.18 + 0.05 * i);
			}
		}
		if (age == Gear5Timeline.SUCK_END) {
			// la libération : onde de 15 blocs, les entités sont repoussées (sans dégâts)
			Gear5.push(level, p, Gear5Timeline.LIBERATION_RADIUS, 1.6, 0.55);
			Gear5.event(level, p, Gear5EventPayload.IMPACT, p.position(), (float) Gear5Timeline.LIBERATION_RADIUS, 1.0F,
					Gear5EventPayload.IMPACT_LIBERATION, Gear5.state(p).seed());
		}
		if (age == Gear5Timeline.HEAL_TICK) {
			p.setHealth(p.getMaxHealth());
		}
		if (age >= Gear5Timeline.AWAKEN_TICKS) {
			Gear5.finishAwakening(level, p);
		}
	}

	/** Les tambours : objets au sol et petites entités rebondissent sur le terrain qui se creuse et se soulève. */
	private static void bounce(ServerLevel level, ServerPlayer p, double radius, double lift) {
		Vec3 c = p.position();
		for (Entity e : level.getEntities(p, new AABB(c, c).inflate(radius, 2.0, radius))) {
			boolean small = e instanceof ItemEntity || e.getBbWidth() < 0.9F && e.getBbHeight() < 1.2F;
			if (!small || !e.onGround() || e.isSpectator()) {
				continue;
			}
			double d = Math.sqrt(e.distanceToSqr(c.x, e.getY(), c.z));
			if (d > radius) {
				continue;
			}
			e.push(0.0, lift * (1.0 - 0.5 * d / radius) + 0.06, 0.0);
			e.needsSync = true;
		}
	}
}
