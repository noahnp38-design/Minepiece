package minepiece.noah.ability.magu;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.MinePiece;
import minepiece.noah.ability.DemonCurse;
import minepiece.noah.ability.LogiaBody;
import minepiece.noah.ability.LogiaProtection;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Passif Logia du Magu Magu no Mi, branché sur le système Logia existant (LogiaProtection / LogiaBody), pas recréé :
 *  - les attaques physiques ordinaires traversent le corps (LogiaProtection) : la partie touchée devient brièvement du
 *    magma (ouverture LogiaBody d'élément MAGMA, rendue par client/magu/MagmaBody), quelques gouttes tombent, puis le
 *    corps se reforme et reprend aussitôt son aspect normal ;
 *  - le Haki de l'Armement et les attaques de fruit touchent le vrai corps (règles communes des Logia) ;
 *  - immunité au feu, à la lave et au sol brûlant ;
 *  - faiblesse à l'eau : dans l'eau ou sous la pluie, le magma se fige (vapeur) et l'intangibilité ne fonctionne plus ;
 *    immergé, la Malédiction du Démon scelle le fruit comme pour tous les fruits ;
 *  - faiblesse au granit marin : un coup porté avec un objet du tag configuré (minepiece:seastone) touche le vrai corps ;
 *  - un attaquant qui frappe à mains nues ou à l'arme le corps de magma se brûle (réglable).
 * Pas invincible : seules les attaques physiques ordinaires sont annulées.
 */
public final class MaguLogia {
	/** Élément MAGMA des ouvertures LogiaBody (FIRE = 0, LIGHTNING = 1, SMOKE = 2 ; codé sur 2 bits). */
	public static final int ELEMENT = 3;

	private static final Map<UUID, Long> LAST_BURN = new HashMap<>();
	private static final Map<UUID, Long> LAST_SPLASH = new HashMap<>();

	private MaguLogia() {}

	static void init() {
		// avant le gestionnaire commun des Logia (qui annule les coups physiques) : immunité au feu et brûlure de l'attaquant
		Identifier early = MinePiece.id("magu_logia_early");
		ServerLivingEntityEvents.ALLOW_DAMAGE.addPhaseOrdering(early, Event.DEFAULT_PHASE);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(early, (entity, source, amount) -> {
			if (!(entity instanceof ServerPlayer p) || p.getAttached(ModAttachments.FRUIT) != DevilFruit.MAGU_MAGU_NO_MI || DemonCurse.isSuppressed(p)) {
				return true;
			}
			if (source.is(DamageTypeTags.IS_FIRE) && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
				return false;   // corps de magma : le feu, la lave et le sol brûlant ne lui font rien
			}
			if (MaguConfig.get().logiaBurnsAttacker && LogiaProtection.blocks(p, source) && source.getDirectEntity() instanceof LivingEntity attacker
					&& attacker != p && attacker.distanceToSqr(p) < 36) {
				burnAttacker(p, attacker);
			}
			return true;
		});
	}

	private static void burnAttacker(ServerPlayer p, LivingEntity attacker) {
		if (!(p.level() instanceof ServerLevel level)) {
			return;
		}
		long now = level.getGameTime();
		Long last = LAST_BURN.get(attacker.getUUID());
		if (last != null && now - last < 10) {
			return;
		}
		LAST_BURN.put(attacker.getUUID(), now);
		MaguConfig cfg = MaguConfig.get();
		attacker.igniteForSeconds(cfg.logiaBurnSeconds);
		if (cfg.logiaBurnDamage > 0) {
			attacker.hurtServer(level, level.damageSources().hotFloor(), (float) cfg.logiaBurnDamage);
		}
		level.playSound(null, attacker.getX(), attacker.getY() + 1, attacker.getZ(), SoundEvents.GENERIC_BURN, SoundSource.PLAYERS, 0.7F, 0.8F);
	}

	/**
	 * Vrai si le corps de magma est touchable par ce coup alors qu'il serait traversé chez un autre Logia : magma figé
	 * (eau, pluie) ou granit marin. Appelé par LogiaProtection.blocks.
	 */
	public static boolean vulnerable(ServerPlayer p, DamageSource source) {
		MaguConfig cfg = MaguConfig.get();
		if (cfg.waterWeakness && p.isInWaterOrRain()) {
			return true;
		}
		Entity attacker = source.getEntity();
		if (attacker instanceof LivingEntity le) {
			try {
				TagKey<Item> tag = TagKey.create(Registries.ITEM, Identifier.parse(cfg.seaStoneTag));
				ItemStack held = le.getMainHandItem();
				return !held.isEmpty() && held.is(tag);
			} catch (RuntimeException ignored) {
				return false;
			}
		}
		return false;
	}

	/**
	 * Un coup traverse le corps (appelé par LogiaProtection.passThrough) : la partie touchée devient du magma (LogiaBody,
	 * élément MAGMA, rendu par le client), gouttes de magma et grésillement.
	 */
	public static void passThrough(ServerPlayer p, Vec3 at, Vec3 dir) {
		if (!(p.level() instanceof ServerLevel level)) {
			return;
		}
		boolean fresh = LogiaBody.open(p, at, dir, ELEMENT);
		long now = level.getGameTime();
		Long last = LAST_SPLASH.get(p.getUUID());
		if (last != null && now - last < 4) {
			return;
		}
		LAST_SPLASH.put(p.getUUID(), now);
		MaguAbilities.send(level, MaguFxPayload.LOGIA_SPLASH, 0, at, dir, fresh ? 1 : 0.5, 0, p.getId(), 0);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.LAVA_POP, SoundSource.PLAYERS, fresh ? 0.9F : 0.5F, 0.8F);
		if (fresh) {
			level.playSound(null, at.x, at.y, at.z, SoundEvents.MAGMA_CUBE_SQUISH_SMALL, SoundSource.PLAYERS, 0.7F, 0.7F);
		}
	}

	/** Chaque tick, joueur du Magu Magu no Mi (fruit non scellé). */
	static void tickPassive(ServerPlayer p) {
		if (p.isOnFire()) {
			p.clearFire();
		}
		// dans l'eau ou sous la pluie : le magma se fige, vapeur et grésillement
		if (MaguConfig.get().waterWeakness && p.tickCount % 8 == 0 && p.isInWaterOrRain() && p.level() instanceof ServerLevel level) {
			Vec3 at = p.position().add(0, p.isInWater() ? 0.4 : 1.6, 0);
			MaguAbilities.send(level, MaguFxPayload.STEAM, 0, at, Vec3.ZERO, p.isInWater() ? 1.0 : 0.5, 0, p.getId(), 0);
			if (p.tickCount % 24 == 0) {
				level.playSound(null, at.x, at.y, at.z, SoundEvents.LAVA_EXTINGUISH, SoundSource.PLAYERS, 0.5F, 1.2F);
			}
		}
	}
}
