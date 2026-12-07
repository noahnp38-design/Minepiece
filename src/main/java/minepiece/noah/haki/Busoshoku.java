package minepiece.noah.haki;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.MinePiece;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.item.ModItems;
import minepiece.noah.network.BusoImpactPayload;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Haki de l'Armement de base (touche J) : durcissement des poings et des avant-bras.
 *
 * Visuel (client, voir client/haki/buso) : la peau des mains et des avant-bras, jusqu'à une partie des coudes, devient
 * d'un noir profond satiné, directement dans la texture du skin du joueur (chronologie : {@link BusoTimeline}).
 *
 * Serveur (seule autorité) :
 * - activation : coût fixe + énergie minimale, petite recharge entre deux bascules, blocage après épuisement ;
 * - consommation continue (HakiManager), et un peu d'énergie par coup de poing porté ;
 * - coups de poing (main vide, ou objet qui n'est pas une arme) : dégâts multipliés + bonus fixe (configurables),
 *   effets d'impact (flash, onde, éclats sombres, son), et sur un coup critique : anneau de pression, son plus lourd,
 *   recul de la cible, très légère secousse de caméra pour l'attaquant ;
 * - résistance limitée aux dégâts physiques reçus ;
 * - Logia : les coups portés avec les poings recouverts touchent le corps réel (LogiaProtection), pour ce coup seulement ;
 * - sabres du mod (Shisui, Wado Ichimonji, Sandai Kitetsu, Enma, Ame no Habakiri, Yakuza Kasen, Shigure, Kiribachi, Kikoku, Funkfreed, Gryphon, Mogura, Cloud Sword) : toute l'arme prend une teinte noir-violet qui garde ses
 *   motifs (textures item/haki/*_koka_1..6, tools/MakeBusoSwords.java), la lame par une vague depuis la garde ; les coups
 *   portés avec eux profitent du bonus et touchent les Logia ({@link HakiConfig#armCoatWeapons}, activé par défaut) ;
 *   les autres armes et les projectiles ne sont pas recouverts.
 * L'imprégnation du Haki des Rois garde son revêtement des sabres (marque « king »), inchangé.
 */
public final class Busoshoku {
	private static final Identifier KING_DMG = MinePiece.id("haki_king_damage");
	/** Anciens modificateurs d'attributs de l'Armement (avant la refonte) : retirés s'ils traînent encore. */
	private static final Identifier[] LEGACY = {MinePiece.id("haki_arm_damage"), MinePiece.id("haki_arm_armor"),
			MinePiece.id("haki_arm_toughness")};
	public static final String MARK_BUSO = "buso";
	public static final String MARK_KING = "king";
	/** Durée (ticks) de la vague de Haki sur une arme (jouée côté client : BusoCoatProperty). */
	public static final int SWORD_WAVE = 16;

	/** Fin du blocage après épuisement de la réserve (temps de jeu). */
	private static final Map<UUID, Long> LOCK = new HashMap<>();
	/** Coup au corps à corps en cours (pendant Player.attack) : cible et charge de la barre d'attaque. */
	private static final Map<UUID, Punch> PUNCHING = new HashMap<>();


	private record Punch(Entity target, float strength, long tick) {}

	private Busoshoku() {}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(BusoImpactPayload.TYPE, BusoImpactPayload.CODEC);
	}

	// ------------------------------------------------------------------ activation

	static void toggle(ServerPlayer p) {
		ServerLevel level = (ServerLevel) p.level();
		HakiConfig cfg = HakiConfig.get();
		long now = level.getGameTime();
		if (!HakiManager.ready(p, HakiManager.CD_ARM)) {
			return;
		}
		boolean on = !HakiData.has(p, HakiData.F_ARM);
		if (on && !HakiData.unlocked(p, HakiData.ARM)) {
			p.sendSystemMessage(Component.literal("§8Tu n'as pas encore éveillé le Haki de l'Armement."), true);
			return;
		}
		if (on) {
			Long lock = LOCK.get(p.getUUID());
			if (lock != null && now < lock) {
				p.sendSystemMessage(Component.literal("§8Ton Haki se reconstitue... §7(" + (int) Math.ceil((lock - now) / 20.0) + " s)"), true);
				return;
			}
			if (HakiManager.energy(p) < Math.max(cfg.armMinEnergy, cfg.armActivationCost)) {
				p.sendSystemMessage(Component.literal("§8Pas assez d'énergie de Haki."), true);
				return;
			}
			HakiManager.spend(p, cfg.armActivationCost);
		}
		HakiManager.cooldown(p, HakiManager.CD_ARM, cfg.armToggleCooldown);
		HakiData.setFlag(p, HakiData.F_ARM, on);
		p.setAttached(ModAttachments.HAKI_ARM_TIME, now);
		modifiers(p);
		if (on) {
			HakiPose.set(p, HakiPose.ARM_FOCUS);
			// concentration : poings qui se serrent (cuir qui se tend, souffle sourd)
			level.playSound(null, p.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.9F, 0.55F);
			level.playSound(null, p.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 0.35F, 1.4F);
			p.sendSystemMessage(Component.literal("§7Haki de l'Armement §8: §f" + HakiData.levelName(HakiData.ARM, HakiData.mastery(p, HakiData.ARM))), true);
		} else {
			level.playSound(null, p.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.6F, 0.8F);
		}
	}

	/** Chaque tick (HakiManager) : sons de la propagation et de la stabilisation, revêtement des sabres. */
	static void tick(ServerPlayer p, long now) {
		if (HakiData.has(p, HakiData.F_ARM)) {
			Long t = p.getAttached(ModAttachments.HAKI_ARM_TIME);
			if (t != null) {
				long age = now - t;
				ServerLevel level = (ServerLevel) p.level();
				if (age == (long) BusoTimeline.FOCUS || age == (long) (BusoTimeline.FOCUS + BusoTimeline.LAG)) {
					// la peau se durcit sur un bras : craquement sourd et minéral
					level.playSound(null, p.blockPosition(), SoundEvents.DEEPSLATE_PLACE, SoundSource.PLAYERS, 0.7F, 0.6F);
				} else if (age == (long) (BusoTimeline.FULL - BusoTimeline.SETTLE)) {
					// stabilisation : le durcissement se fige
					level.playSound(null, p.blockPosition(), SoundEvents.HEAVY_CORE_PLACE, SoundSource.PLAYERS, 0.9F, 0.7F);
					level.playSound(null, p.blockPosition(), SoundEvents.NETHERITE_BLOCK_PLACE, SoundSource.PLAYERS, 0.5F, 0.55F);
				}
			}
		}
		swordTick(p, now);
	}

	/** Réserve épuisée pendant que l'Armement était actif : blocage temporaire (récupération). */
	static void onExhausted(ServerPlayer p) {
		LOCK.put(p.getUUID(), p.level().getGameTime() + HakiConfig.get().armExhaustLock);
	}

	/**
	 * Coupure immédiate, sans animation de retrait (mort, changement de dimension raté, déconnexion) : le skin redevient
	 * aussitôt normal pour tout le monde.
	 */
	static void instantOff(ServerPlayer p) {
		if (HakiData.has(p, HakiData.F_ARM)) {
			HakiData.setFlag(p, HakiData.F_ARM, false);
		}
		p.removeAttached(ModAttachments.HAKI_ARM_TIME);
		modifiers(p);
		PUNCHING.remove(p.getUUID());
	}

	/**
	 * Après un changement de dimension : l'état est renvoyé aux clients (le revêtement réapparaît déjà stabilisé, sans
	 * rejouer l'animation).
	 */
	static void afterWorldChange(ServerPlayer p) {
		if (HakiData.has(p, HakiData.F_ARM)) {
			int f = HakiData.flags(p);
			p.removeAttached(ModAttachments.HAKI_FLAGS);
			p.setAttached(ModAttachments.HAKI_FLAGS, f);
			p.setAttached(ModAttachments.HAKI_ARM_TIME, p.level().getGameTime() - (long) BusoTimeline.FULL - 2L);
		} else {
			p.removeAttached(ModAttachments.HAKI_ARM_TIME);
		}
		PUNCHING.remove(p.getUUID());
	}

	/** Bonus d'attributs : seulement l'imprégnation des Rois (l'Armement agit directement sur les dégâts, voir modifyDamage). */
	static void modifiers(ServerPlayer p) {
		for (Identifier id : LEGACY) {
			for (var attr : List.of(Attributes.ATTACK_DAMAGE, Attributes.ARMOR, Attributes.ARMOR_TOUGHNESS)) {
				AttributeInstance inst = p.getAttribute(attr);
				if (inst != null) {
					inst.removeModifier(id);
				}
			}
		}
		boolean king = HakiData.has(p, HakiData.F_INFUSE);
		set(p.getAttribute(Attributes.ATTACK_DAMAGE), KING_DMG, king ? HakiConfig.get().infuseDamageBonus : 0.0,
				AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
	}

	private static void set(AttributeInstance inst, Identifier id, double value, AttributeModifier.Operation op) {
		if (inst == null) {
			return;
		}
		if (value == 0.0) {
			inst.removeModifier(id);
		} else {
			inst.addOrUpdateTransientModifier(new AttributeModifier(id, value, op));
		}
	}

	// ------------------------------------------------------------------ ce qui est recouvert

	/** Arme : objet qui donne des dégâts d'attaque (épées, haches, masses, sabres du mod...). */
	public static boolean isWeapon(ItemStack s) {
		if (s.isEmpty()) {
			return false;
		}
		if (isHakiSword(s)) {
			return true;
		}
		ItemAttributeModifiers mods = s.get(DataComponents.ATTRIBUTE_MODIFIERS);
		if (mods == null) {
			return false;
		}
		for (ItemAttributeModifiers.Entry e : mods.modifiers()) {
			if (e.attribute().equals(Attributes.ATTACK_DAMAGE)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Vrai si le coup porté avec la main principale profite du Haki : poing nu (ou objet qui n'est pas une arme) ; les
	 * armes seulement si {@link HakiConfig#armCoatWeapons} (extension future).
	 */
	public static boolean coatsMainHand(Player p) {
		ItemStack main = p.getWeaponItem();   // sabre équipé dégainé compris (minepiece.noah.sword)
		return !isWeapon(main) || (HakiConfig.get().armCoatWeapons && isHakiSword(main));
	}

	// ------------------------------------------------------------------ coups au corps à corps (PlayerBusoMixin)

	/** Début de Player.attack (serveur) : mémorise le coup en cours. */
	public static void beginPunch(Player player, Entity target) {
		if (player instanceof ServerPlayer p) {
			PUNCHING.put(p.getUUID(), new Punch(target, p.getAttackStrengthScale(0.5F), p.level().getGameTime()));
		}
	}

	/** Vrai pendant un vrai coup au corps à corps de ce joueur (Player.attack en cours), faux pour ses techniques. */
	public static boolean isMeleeInProgress(Player player) {
		return player instanceof ServerPlayer p && PUNCHING.containsKey(p.getUUID());
	}

	public static void endPunch(Player player) {
		if (player instanceof ServerPlayer p) {
			PUNCHING.remove(p.getUUID());
		}
	}

	/** Vrai si ces dégâts sont le coup de poing durci (vrai corps à corps, pas une technique) que p porte à target. */
	private static boolean isHakiPunch(ServerPlayer p, Entity target, DamageSource source) {
		Punch pu = PUNCHING.get(p.getUUID());
		return pu != null && pu.target() == target && source.getDirectEntity() == p && source.is(DamageTypes.PLAYER_ATTACK)
				&& HakiData.has(p, HakiData.F_ARM) && coatsMainHand(p);
	}

	private static boolean isPhysical(DamageSource s) {
		if (s.is(DamageTypeTags.IS_FIRE) || s.is(DamageTypeTags.IS_EXPLOSION) || s.is(DamageTypeTags.WITCH_RESISTANT_TO)
				|| s.is(DamageTypeTags.IS_LIGHTNING) || s.is(DamageTypeTags.IS_FREEZING)) {
			return false;
		}
		return s.is(DamageTypeTags.IS_PROJECTILE) || s.is(DamageTypes.PLAYER_ATTACK) || s.is(DamageTypes.MOB_ATTACK)
				|| s.is(DamageTypes.MOB_ATTACK_NO_AGGRO) || s.is(DamageTypes.STING) || s.is(DamageTypes.FALLING_ANVIL)
				|| s.is(DamageTypes.FALLING_BLOCK) || s.is(DamageTypes.FALLING_STALACTITE) || s.is(DamageTypes.SPEAR);
	}

	/**
	 * Dégâts reçus par target (LivingEntityMixin, début de hurtServer) : bonus des coups de poing durcis, résistance
	 * physique d'un porteur de l'Armement.
	 */
	public static float modifyDamage(LivingEntity target, ServerLevel level, DamageSource source, float amount) {
		if (amount <= 0.0F || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return amount;
		}
		HakiConfig cfg = HakiConfig.get();
		float out = amount;
		if (source.getEntity() instanceof ServerPlayer p && p != target && isHakiPunch(p, target, source)) {
			int m = HakiData.mastery(p, HakiData.ARM);
			float charge = PUNCHING.get(p.getUUID()).strength();
			out = (float) (out * (1.0 + HakiConfig.at(cfg.armFistDamageMultiplier, m)) + HakiConfig.at(cfg.armFistFlatBonus, m) * charge * charge);
		}
		if (target instanceof ServerPlayer v && HakiData.has(v, HakiData.F_ARM) && isPhysical(source)) {
			double r = Math.min(cfg.armResistanceCap, HakiConfig.at(cfg.armPhysicalResistance, HakiData.mastery(v, HakiData.ARM)));
			out = (float) (out * (1.0 - r));
		}
		return out;
	}

	/**
	 * Coup réussi (Player.attackVisualEffects, après les dégâts) : expérience, petite dépense d'énergie, effets d'impact
	 * et, sur un coup critique, recul et secousse.
	 */
	public static void punchLanded(Player player, Entity target, boolean crit, boolean strong) {
		if (!(player instanceof ServerPlayer p) || !HakiData.has(p, HakiData.F_ARM) || !coatsMainHand(p)) {
			return;
		}
		Punch pu = PUNCHING.get(p.getUUID());
		if (pu == null || pu.target() != target) {
			return;
		}
		HakiConfig cfg = HakiConfig.get();
		ServerLevel level = (ServerLevel) p.level();
		HakiData.addXp(p, HakiData.ARM, crit ? 2 : 1);
		HakiManager.spend(p, cfg.armHitCost);

		Vec3 eye = p.getEyePosition();
		Vec3 look = p.getLookAngle();
		AABB box = target.getBoundingBox().inflate(0.05);
		Vec3 at = box.clip(eye, eye.add(look.scale(8.0))).orElse(target.position().add(0, target.getBbHeight() * 0.6, 0));
		at = at.subtract(look.scale(0.08));

		if (crit) {
			level.playSound(null, target.blockPosition(), SoundEvents.MACE_SMASH_GROUND, SoundSource.PLAYERS, 0.9F, 0.8F);
			level.playSound(null, target.blockPosition(), SoundEvents.HEAVY_CORE_HIT, SoundSource.PLAYERS, 1.0F, 0.55F);
			level.playSound(null, target.blockPosition(), SoundEvents.IRON_GOLEM_ATTACK, SoundSource.PLAYERS, 0.8F, 0.7F);
			if (target instanceof LivingEntity le && cfg.armCritKnockback > 0.0) {
				double yaw = Math.toRadians(p.getYRot());
				le.knockback(cfg.armCritKnockback, Math.sin(yaw), -Math.cos(yaw), p.damageSources().playerAttack(p), 0.0F);
				le.needsSync = true;
			}
		} else {
			level.playSound(null, target.blockPosition(), SoundEvents.IRON_GOLEM_ATTACK, SoundSource.PLAYERS, strong ? 0.7F : 0.4F, 1.3F);
			level.playSound(null, target.blockPosition(), SoundEvents.HEAVY_CORE_HIT, SoundSource.PLAYERS, strong ? 0.6F : 0.35F, 1.1F);
		}
		int flags = (crit ? BusoImpactPayload.CRIT : 0) | (strong ? BusoImpactPayload.STRONG : 0);
		Set<ServerPlayer> to = new HashSet<>(PlayerLookup.tracking(target));
		to.add(p);
		for (ServerPlayer r : to) {
			int shake = r == p && crit ? cfg.armCritCameraShake : 0;
			ServerPlayNetworking.send(r, new BusoImpactPayload((float) at.x, (float) at.y, (float) at.z, (float) look.x, (float) look.y,
					(float) look.z, flags, shake));
		}
	}

	// ------------------------------------------------------------------ Logia

	/**
	 * Vrai si cette attaque d'un utilisateur de l'Armement touche le corps réel d'un Logia (l'intangibilité n'est
	 * contournée QUE pour ce coup) : coup de poing durci, ou technique portée directement avec le corps. Les armes et les
	 * projectiles ne sont pas recouverts dans cette version.
	 */
	public static boolean piercesLogia(LivingEntity target, DamageSource source) {
		if (!HakiConfig.get().armPiercesLogia || !(source.getEntity() instanceof ServerPlayer p) || !HakiData.has(p, HakiData.F_ARM)
				|| source.getDirectEntity() != p) {
			return false;
		}
		Punch pu = PUNCHING.get(p.getUUID());
		return pu == null || pu.target() != target || coatsMainHand(p);
	}

	// ------------------------------------------------------------------ sabres (Rois ; Armement en option)

	static boolean isHakiSword(ItemStack s) {
		return s.is(ModItems.SHISUI) || s.is(ModItems.WADO_ICHIMONJI) || s.is(ModItems.SANDAI_KITETSU) || s.is(ModItems.ACE)
				|| s.is(ModItems.BISENTO) || s.is(ModItems.YORU) || s.is(ModItems.YUBASHIRI) || s.is(ModItems.ENMA)
				|| s.is(ModItems.AME_NO_HABAKIRI) || s.is(ModItems.YAKUZA_KASEN) || s.is(ModItems.SHIGURE) || s.is(ModItems.KIRIBACHI)
				|| s.is(ModItems.KIKOKU) || s.is(ModItems.FUNKFREED) || s.is(ModItems.GRYPHON) || s.is(ModItems.MOGURA) || s.is(ModItems.CLOUD_SWORD) || s.is(ModItems.SABRE_FORGE);
	}

	/**
	 * Sabres et armes : le recouvrement est désormais entièrement VISUEL et côté client (propriété d'objet
	 * minepiece:buso_coat, qui lit HAKI_FLAGS / HAKI_ARM_TIME, synchronisés) : l'objet n'est plus modifié à chaque tick
	 * (c'était saccadé et ça perturbait l'inventaire). Ici on ne fait plus que retirer, de temps en temps, l'ancien marquage
	 * des objets venus d'une version précédente du mod.
	 */
	static void swordTick(ServerPlayer p, long now) {
		if (now % 20 == 0) {
			var inv = p.getInventory();
			for (int i = 0; i < inv.getContainerSize(); i++) {
				clear(inv.getItem(i));
			}
		}
	}

	/** Retire le revêtement de Haki d'un objet (seulement s'il vient de nous). */
	static void clear(ItemStack s) {
		if (s.isEmpty()) {
			return;
		}
		CustomModelData cur = s.get(DataComponents.CUSTOM_MODEL_DATA);
		if (cur != null && (MARK_BUSO.equals(cur.getString(0)) || MARK_KING.equals(cur.getString(0)))) {
			s.remove(DataComponents.CUSTOM_MODEL_DATA);
		}
	}

	/** Déconnexion / réapparition : sabres redevenus normaux, bonus retirés, états oubliés. */
	static void forget(ServerPlayer p) {
		PUNCHING.remove(p.getUUID());
		LOCK.remove(p.getUUID());
		var inv = p.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			clear(inv.getItem(i));
		}
	}
}
