package minepiece.noah.ability.giraffe;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.MinePiece;
import minepiece.noah.ability.DemonCurse;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.HakiData;
import minepiece.noah.network.GiraffeFxPayload;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Ushi Ushi no Mi, modèle Girafe (Zoan, Kaku). Tout est décidé par le serveur ; le client dessine (GiraffeState synchronisé,
 * géométrie partagée GiraffeAnim, effets GiraffeFxPayload).
 *
 * FORMES : Humain / Hybride / Girafe. Touche B : forme suivante (humain -> hybride -> girafe -> humain) (plus de touche N : on
 * revient à l'humain en continuant le cycle). Pendant une transformation on ne peut pas changer de forme (sauf revenir à l'humain). Taille = attribut
 * SCALE (la hitbox suit), vérifiée contre les blocs avant et pendant la croissance. Les stats sont des modificateurs
 * d'attributs transitoires (jamais sauvegardés) : une mort, une déconnexion ou un redémarrage ramènent à la forme humaine.
 *
 * TECHNIQUES (techniques de Kaku à Enies Lobby) : W Rankyaku « Sen » (toutes les formes), X Kyoku Bigan « Kirimanjaro »,
 * C Henchikirin puis Mōchikirin, V Rankyaku « Amane Dachi » (hybride et girafe). Jamais de dégât au lanceur. Haki de
 * l'Armement : dégâts plus forts, museau, cou, sabots et lames noirs (côté client).
 */
public final class GiraffeAbilities {
	/** Slots réseau des touches V (4e technique pour l'Ushi) et B (forme suivante pour l'Ushi), partagés avec d'autres fruits. */
	public static final int SLOT_CYCLE = 6;
	public static final int SLOT_HUMAN = 7;
	/** Ancienne touche N (retour humain) ; sert encore en interne au changement de kit du Soru (touche R). */
	public static final int SLOT_FORM_HUMAN = 41;

	// ---- Statistiques des formes (modifier ici pour équilibrer)
	private static final double HYBRID_SCALE = 0.15;       // +15 % de taille
	private static final double GIRAFFE_SCALE = 0.85;      // +85 % de taille
	private static final float HYBRID_RESIST = 0.80F;      // -20 % de dégâts
	private static final float GIRAFFE_RESIST = 0.75F;     // -25 % de dégâts

	private static final double POWER_PER_LEVEL = 0.02, MAX_POWER_BONUS = 1.0;
	private static final double FX_RANGE = 128.0;

	static final DustParticleOptions BEIGE = new DustParticleOptions(0xE8D9B8, 1.5F);
	static final DustParticleOptions BROWN = new DustParticleOptions(0x8A5A2B, 1.3F);
	static final DustParticleOptions WIND = new DustParticleOptions(0xD8F4FF, 1.2F);

	// Identifiants fixes des modificateurs : les réappliquer REMPLACE, rien ne se cumule jamais.
	private static final Identifier ID_SCALE = MinePiece.id("giraffe_scale");
	private static final Identifier ID_SPEED = MinePiece.id("giraffe_speed");
	private static final Identifier ID_SLOW = MinePiece.id("giraffe_slow");
	private static final Identifier ID_ROOT_JUMP = MinePiece.id("giraffe_root_jump");
	private static final Identifier ID_DAMAGE = MinePiece.id("giraffe_damage");
	private static final Identifier ID_HEALTH = MinePiece.id("giraffe_health");
	private static final Identifier ID_REACH = MinePiece.id("giraffe_reach");
	private static final Identifier ID_JUMP = MinePiece.id("giraffe_jump");
	private static final Identifier ID_STEP = MinePiece.id("giraffe_step");
	private static final Identifier ID_FALL = MinePiece.id("giraffe_fall");

	/** Joueurs en forme non humaine, en transformation ou en pleine attaque : seuls eux coûtent du temps de tick. */
	private static final Set<UUID> ACTIVE = new HashSet<>();
	private static final Map<UUID, Long> TRANSFORM_END = new HashMap<>();
	/** Attaque en cours de chaque joueur (une seule à la fois). */
	private static final Map<UUID, GiraffeAttacks.Attack> ATTACKS = new HashMap<>();
	/** Lames de Rankyaku en vol (elles survivent à l'animation du lanceur). */
	static final List<GiraffeAttacks.Blade> BLADES = new ArrayList<>();

	private GiraffeAbilities() {}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(GiraffeFxPayload.TYPE, GiraffeFxPayload.CODEC);
		GiraffeConfig.load();
		ServerTickEvents.END_SERVER_TICK.register(GiraffeAbilities::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			ATTACKS.clear();
			BLADES.clear();
			ACTIVE.clear();
			TRANSFORM_END.clear();
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> reset(handler.getPlayer()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> reset(handler.getPlayer()));
		// Résistance aux dégâts : appliquée par LivingEntityMixin via modifyDamage().
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				reset(player);
			}
		});
	}

	// ------------------------------------------------------------------ état

	public static GiraffeState state(LivingEntity player) {
		GiraffeState s = player.getAttached(ModAttachments.GIRAFFE);
		return s == null ? GiraffeState.HUMAN : s;
	}

	private static long now(ServerPlayer player) {
		return player.level().getGameTime();
	}

	public static boolean hasFruit(ServerPlayer player) {
		return player.getAttached(ModAttachments.FRUIT) == DevilFruit.USHI_USHI_NO_MI && !DemonCurse.isSuppressed(player);
	}

	/** Forme dont les statistiques s'appliquent MAINTENANT (la forme visée seulement une fois la transformation terminée). */
	public static int effectiveForm(LivingEntity entity) {
		GiraffeState s = state(entity);
		if (s.form() != s.prev() && TRANSFORM_END.containsKey(entity.getUUID())) {
			return s.prev();
		}
		return s.form();
	}

	static boolean transforming(ServerPlayer player) {
		Long end = TRANSFORM_END.get(player.getUUID());
		return end != null && now(player) < end;
	}

	// ------------------------------------------------------------------ résistance (appelée par LivingEntityMixin)

	/** Hybride : -20 % de dégâts reçus ; Girafe : -25 %. Les dégâts qui ignorent tout (vide, /kill) ne sont pas réduits. */
	public static float modifyDamage(LivingEntity victim, ServerLevel level, DamageSource source, float amount) {
		if (amount <= 0.0F || !(victim instanceof ServerPlayer player) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return amount;
		}
		return switch (effectiveForm(player)) {
			case GiraffeAnim.HYBRID -> amount * HYBRID_RESIST;
			case GiraffeAnim.GIRAFFE -> amount * GIRAFFE_RESIST;
			default -> amount;
		};
	}

	// ------------------------------------------------------------------ changement de forme

	/** Touche B : forme suivante. toHuman : retour humain direct (nettoyage). Tout est revérifié ici. */
	public static void requestForm(ServerPlayer player, boolean toHuman) {
		if (!(player.level() instanceof ServerLevel level) || !player.isAlive() || player.isSpectator()) {
			return;
		}
		GiraffeState s = state(player);
		if (!hasFruit(player)) {
			if (s.form() != GiraffeAnim.HUMAN) {
				reset(player);
			} else if (player.getAttached(ModAttachments.FRUIT) == DevilFruit.USHI_USHI_NO_MI) {
				player.sendSystemMessage(Component.literal("Malédiction du Démon : ton fruit est scellé sous l'eau."), true);
			}
			return;
		}
		long now = level.getGameTime();
		boolean busy = transforming(player);
		int target;
		if (toHuman) {
			if (s.form() == GiraffeAnim.HUMAN && !busy) {
				return;
			}
			target = GiraffeAnim.HUMAN;
		} else {
			if (busy) {
				player.sendSystemMessage(Component.literal("Transformation en cours..."), true);
				return;
			}
			target = switch (s.form()) {
				case GiraffeAnim.HUMAN -> GiraffeAnim.HYBRID;
				case GiraffeAnim.HYBRID -> GiraffeAnim.GIRAFFE;
				default -> GiraffeAnim.HUMAN;
			};
		}

		// Un changement de forme interrompt les attaques en cours.
		cancelAttacks(player);

		if (target != GiraffeAnim.HUMAN && !hasRoom(level, player, scaleOf(target))) {
			player.sendSystemMessage(Component.literal("Pas assez de place pour te transformer ici."), true);
			return;
		}

		// Retour humain pendant une transformation : on repart de la forme actuellement visible.
		int from = busy ? visualMain(s, now) : s.form();
		GiraffeState next = new GiraffeState(target, from, now, GiraffeAnim.ANIM_NONE, -10_000L, player.getYRot(), 0.0F, 0.0F);
		player.setAttached(ModAttachments.GIRAFFE, next);
		TRANSFORM_END.put(player.getUUID(), now + GiraffeAnim.transitionTicks(from, target));
		ACTIVE.add(player.getUUID());
		applySlow(player, -0.85);

		Vec3 c = player.position();
		sound(level, c, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1.0F, 0.6F);
		sound(level, c, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.7F, target == GiraffeAnim.HUMAN ? 1.3F : 0.6F);
		fx(level, GiraffeFxPayload.DUST, c, Vec3.ZERO, target == GiraffeAnim.GIRAFFE ? 1.8 : 1.1, 0, player.getId());
		player.sendSystemMessage(Component.literal(switch (target) {
			case GiraffeAnim.HYBRID -> "Forme hybride";
			case GiraffeAnim.GIRAFFE -> "Forme girafe";
			default -> "Forme humaine";
		}), true);
	}

	private static int visualMain(GiraffeState s, long now) {
		return GiraffeAnim.transition(s, now) >= 0.5F ? s.form() : s.prev();
	}

	private static double scaleOf(int form) {
		return switch (form) {
			case GiraffeAnim.HYBRID -> HYBRID_SCALE;
			case GiraffeAnim.GIRAFFE -> GIRAFFE_SCALE;
			default -> 0.0;
		};
	}

	/** Y a-t-il la place pour la hitbox de la forme visée (sans toucher de bloc) ? */
	private static boolean hasRoom(ServerLevel level, ServerPlayer player, double targetScaleMod) {
		AABB box = boxAtScale(player, targetScaleMod);
		return level.noCollision(player, box);
	}

	private static AABB boxAtScale(ServerPlayer player, double scaleMod) {
		double base = player.getAttributeBaseValue(Attributes.SCALE);
		AttributeInstance inst = player.getAttribute(Attributes.SCALE);
		double current = player.getAttributeValue(Attributes.SCALE);
		AttributeModifier mine = inst == null ? null : inst.getModifier(ID_SCALE);
		double without = current - (mine == null ? 0.0 : mine.amount() * base);
		double scale = Math.max(0.0625, without + scaleMod * base);
		double w = 0.6 * scale / 2.0;
		double h = 1.8 * scale;
		return new AABB(player.getX() - w, player.getY(), player.getZ() - w, player.getX() + w, player.getY() + h, player.getZ() + w);
	}

	/** Fait redevenir humain immédiatement (déconnexion, mort, fruit scellé / changé) : état, attributs, attaques. */
	public static void reset(ServerPlayer player) {
		cancelAttacks(player);
		if (player.hasAttached(ModAttachments.GIRAFFE)) {
			player.removeAttached(ModAttachments.GIRAFFE);
		}
		ACTIVE.remove(player.getUUID());
		TRANSFORM_END.remove(player.getUUID());
		removeAllModifiers(player);
	}

	/** Coupe les attaques en cours (changement de forme, mort, déconnexion, autre capacité). */
	public static void cancel(ServerPlayer player) {
		cancelAttacks(player);
	}

	private static void cancelAttacks(ServerPlayer player) {
		UUID id = player.getUUID();
		BLADES.removeIf(b -> b.owner.equals(id) && b.fresh());
		if (ATTACKS.remove(id) != null) {
			applyRoot(player, 0.0);
		}
		GiraffeState s = state(player);
		if (s.anim() != GiraffeAnim.ANIM_NONE) {
			player.setAttached(ModAttachments.GIRAFFE, s.noAnim());
		}
	}

	// ------------------------------------------------------------------ attributs

	private static void put(ServerPlayer player, Holder<Attribute> attribute, Identifier id, double amount, Operation op) {
		AttributeInstance inst = player.getAttribute(attribute);
		if (inst != null) {
			inst.addOrUpdateTransientModifier(new AttributeModifier(id, amount, op));
		}
	}

	private static void drop(ServerPlayer player, Holder<Attribute> attribute, Identifier id) {
		AttributeInstance inst = player.getAttribute(attribute);
		if (inst != null && inst.hasModifier(id)) {
			inst.removeModifier(id);
		}
	}

	private static void removeAllModifiers(ServerPlayer player) {
		drop(player, Attributes.SCALE, ID_SCALE);
		drop(player, Attributes.MOVEMENT_SPEED, ID_SPEED);
		drop(player, Attributes.MOVEMENT_SPEED, ID_SLOW);
		drop(player, Attributes.JUMP_STRENGTH, ID_ROOT_JUMP);
		drop(player, Attributes.ATTACK_DAMAGE, ID_DAMAGE);
		drop(player, Attributes.MAX_HEALTH, ID_HEALTH);
		drop(player, Attributes.ENTITY_INTERACTION_RANGE, ID_REACH);
		drop(player, Attributes.JUMP_STRENGTH, ID_JUMP);
		drop(player, Attributes.STEP_HEIGHT, ID_STEP);
		drop(player, Attributes.SAFE_FALL_DISTANCE, ID_FALL);
		if (player.getHealth() > player.getMaxHealth()) {
			player.setHealth(player.getMaxHealth());
		}
	}

	/** Ralentissement (valeur négative, ex. -0.85) ; 0 = retiré. */
	private static void applySlow(ServerPlayer player, double amount) {
		if (amount < 0.0) {
			put(player, Attributes.MOVEMENT_SPEED, ID_SLOW, amount, Operation.ADD_MULTIPLIED_TOTAL);
		} else {
			drop(player, Attributes.MOVEMENT_SPEED, ID_SLOW);
		}
	}

	/** Pendant une attaque : ralenti (amount < 0) ou planté au sol (-1 : ni marche ni saut) ; 0 = libéré. */
	static void applyRoot(ServerPlayer player, double amount) {
		if (transforming(player)) {
			return;
		}
		applySlow(player, amount);
		if (amount <= -0.99) {
			put(player, Attributes.JUMP_STRENGTH, ID_ROOT_JUMP, -1.0, Operation.ADD_MULTIPLIED_TOTAL);
		} else {
			drop(player, Attributes.JUMP_STRENGTH, ID_ROOT_JUMP);
		}
	}

	/** Statistiques d'une forme (après la transformation). Retire d'abord celles de l'ancienne forme. */
	private static void applyStats(ServerPlayer player, int form) {
		drop(player, Attributes.MOVEMENT_SPEED, ID_SPEED);
		drop(player, Attributes.ATTACK_DAMAGE, ID_DAMAGE);
		drop(player, Attributes.ENTITY_INTERACTION_RANGE, ID_REACH);
		drop(player, Attributes.JUMP_STRENGTH, ID_JUMP);
		drop(player, Attributes.STEP_HEIGHT, ID_STEP);
		drop(player, Attributes.SAFE_FALL_DISTANCE, ID_FALL);

		boolean hadHealth = player.getAttribute(Attributes.MAX_HEALTH) != null
				&& player.getAttribute(Attributes.MAX_HEALTH).hasModifier(ID_HEALTH);
		if (form == GiraffeAnim.HYBRID) {
			put(player, Attributes.MOVEMENT_SPEED, ID_SPEED, 0.20, Operation.ADD_MULTIPLIED_TOTAL);       // +20 % vitesse
			put(player, Attributes.ATTACK_DAMAGE, ID_DAMAGE, 0.35, Operation.ADD_MULTIPLIED_TOTAL);      // +35 % mêlée
			put(player, Attributes.ENTITY_INTERACTION_RANGE, ID_REACH, 1.0, Operation.ADD_VALUE);          // portée de mêlée +1
			put(player, Attributes.STEP_HEIGHT, ID_STEP, 0.4, Operation.ADD_VALUE);
		} else if (form == GiraffeAnim.GIRAFFE) {
			put(player, Attributes.MOVEMENT_SPEED, ID_SPEED, 0.05, Operation.ADD_MULTIPLIED_TOTAL);       // longues pattes
			put(player, Attributes.JUMP_STRENGTH, ID_JUMP, 0.60, Operation.ADD_MULTIPLIED_TOTAL);         // sauts plus puissants
			put(player, Attributes.ENTITY_INTERACTION_RANGE, ID_REACH, 2.0, Operation.ADD_VALUE);
			put(player, Attributes.STEP_HEIGHT, ID_STEP, 0.6, Operation.ADD_VALUE);
			put(player, Attributes.SAFE_FALL_DISTANCE, ID_FALL, 3.0, Operation.ADD_VALUE);
			// +50 % de points de vie TEMPORAIRES : retirés (et la vie ramenée au maximum) en quittant la forme.
			float before = player.getMaxHealth();
			put(player, Attributes.MAX_HEALTH, ID_HEALTH, 0.5, Operation.ADD_MULTIPLIED_BASE);
			if (!hadHealth) {
				player.heal(player.getMaxHealth() - before);
			}
		}
		if (form != GiraffeAnim.GIRAFFE) {
			drop(player, Attributes.MAX_HEALTH, ID_HEALTH);
			if (player.getHealth() > player.getMaxHealth()) {
				player.setHealth(player.getMaxHealth());
			}
		}
	}

	// ------------------------------------------------------------------ tick

	private static void tick(MinecraftServer server) {
		if (ACTIVE.isEmpty() && ATTACKS.isEmpty() && BLADES.isEmpty()) {
			return;
		}
		// monde figé (/tick freeze) : rien n'avance (le temps de jeu non plus), /tick step fait avancer d'un tick
		if (!server.tickRateManager().runsNormally()) {
			return;
		}
		for (UUID id : new ArrayList<>(ACTIVE)) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player == null) {
				ACTIVE.remove(id);
				TRANSFORM_END.remove(id);
				ATTACKS.remove(id);
				continue;
			}
			tickPlayer(player);
		}
		for (Iterator<Map.Entry<UUID, GiraffeAttacks.Attack>> it = ATTACKS.entrySet().iterator(); it.hasNext();) {
			GiraffeAttacks.Attack a = it.next().getValue();
			ServerPlayer p = server.getPlayerList().getPlayer(a.owner);
			boolean alive = p != null && p.isAlive() && !p.isRemoved() && p.level() == a.level && hasFruit(p);
			if (!alive || !a.tick(p, (int) (a.level.getGameTime() - a.start))) {
				it.remove();
				if (p != null) {
					endAttack(p);
				}
			}
		}
		for (Iterator<GiraffeAttacks.Blade> it = BLADES.iterator(); it.hasNext();) {
			if (!it.next().tick(server)) {
				it.remove();
			}
		}
	}

	private static void endAttack(ServerPlayer player) {
		applyRoot(player, 0.0);
		GiraffeState s = state(player);
		if (s.anim() != GiraffeAnim.ANIM_NONE) {
			player.setAttached(ModAttachments.GIRAFFE, s.noAnim());
		}
		keepActive(player);
	}

	private static void keepActive(ServerPlayer player) {
		if (state(player).form() == GiraffeAnim.HUMAN && !transforming(player) && !ATTACKS.containsKey(player.getUUID())) {
			ACTIVE.remove(player.getUUID());
		}
	}

	private static void tickPlayer(ServerPlayer player) {
		if (!player.isAlive() || player.isSpectator()) {
			reset(player);
			return;
		}
		GiraffeState s = state(player);
		long now = now(player);

		// Le fruit a été scellé (eau) ou remplacé : retour humain.
		if ((s.form() != GiraffeAnim.HUMAN || ATTACKS.containsKey(player.getUUID())) && (now % 10 == 0 || transforming(player))
				&& !hasFruit(player)) {
			reset(player);
			return;
		}

		Long end = TRANSFORM_END.get(player.getUUID());
		if (end == null) {
			return;
		}
		ServerLevel level = player.level() instanceof ServerLevel l ? l : null;
		if (level == null) {
			return;
		}
		float p = GiraffeAnim.transition(s, now);
		// Taille : interpolée entre l'ancienne et la nouvelle forme. On ne grandit jamais dans un bloc.
		double wanted = scaleOf(s.prev()) + (scaleOf(s.form()) - scaleOf(s.prev())) * p;
		AttributeInstance sc = player.getAttribute(Attributes.SCALE);
		AttributeModifier cur = sc == null ? null : sc.getModifier(ID_SCALE);
		double curAmount = cur == null ? 0.0 : cur.amount();
		if (wanted < curAmount || hasRoom(level, player, wanted)) {
			if (Math.abs(wanted - curAmount) > 1.0E-4) {
				put(player, Attributes.SCALE, ID_SCALE, wanted, Operation.ADD_MULTIPLIED_BASE);
			}
		}
		transformFx(level, player, s, now);

		if (now >= end) {
			TRANSFORM_END.remove(player.getUUID());
			applySlow(player, 0.0);
			double target = scaleOf(s.form());
			AttributeModifier fin = sc == null ? null : sc.getModifier(ID_SCALE);
			double finAmount = fin == null ? 0.0 : fin.amount();
			if (target > finAmount + 0.01 && !hasRoom(level, player, target)) {
				// Coincé : on revient à la forme d'avant plutôt que de rester bloqué dans un plafond.
				player.setAttached(ModAttachments.GIRAFFE, new GiraffeState(s.prev(), s.prev(), now, 0, -10_000L, player.getYRot(), 0.0F, 0.0F));
				put(player, Attributes.SCALE, ID_SCALE, scaleOf(s.prev()), Operation.ADD_MULTIPLIED_BASE);
				applyStats(player, s.prev());
				player.sendSystemMessage(Component.literal("Transformation annulée : pas assez de place."), true);
			} else {
				put(player, Attributes.SCALE, ID_SCALE, target, Operation.ADD_MULTIPLIED_BASE);
				applyStats(player, s.form());
			}
			if (s.form() == GiraffeAnim.HUMAN) {
				removeAllModifiers(player);
			}
			keepActive(player);
		}
	}

	/**
	 * Transformation : quelques particules (beige, brun) et, au moment où la silhouette change, un nuage « pouf » (dessiné par
	 * le client, voir GiraffeFx) ; mêmes instants que le rendu (GiraffeAnim / GiraffeLayer).
	 */
	private static void transformFx(ServerLevel level, ServerPlayer player, GiraffeState s, long now) {
		int age = (int) (now - s.formStart());
		int total = GiraffeAnim.transitionTicks(s.prev(), s.form());
		double h = Math.max(1.0, player.getBbHeight());
		Vec3 c = player.position();
		if (age % 3 == 0) {
			level.sendParticles(BEIGE, c.x, c.y + h * 0.5, c.z, 2, 0.4, h * 0.4, 0.4, 0.0);
			level.sendParticles(BROWN, c.x, c.y + h * 0.6, c.z, 1, 0.4, h * 0.4, 0.4, 0.0);
		}
		int poof = s.form() == GiraffeAnim.GIRAFFE ? Math.round(total * 0.40F)
				: s.form() == GiraffeAnim.HUMAN ? Math.round(total * 0.45F) : Math.round(total * 0.50F);
		if (age == poof) {
			double size = s.form() == GiraffeAnim.GIRAFFE || s.prev() == GiraffeAnim.GIRAFFE ? 2.0 : 1.1;
			fx(level, GiraffeFxPayload.POOF, c.add(0, h * 0.5, 0), Vec3.ZERO, size, 0, player.getId());
			level.sendParticles(ParticleTypes.POOF, c.x, c.y + h * 0.5, c.z, 10, 0.5, h * 0.3, 0.5, 0.05);
			sound(level, c, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 0.8F, s.form() == GiraffeAnim.HUMAN ? 1.4F : 0.8F);
		}
	}

	// ------------------------------------------------------------------ lancement des attaques

	/** @return true si l'attaque démarre (la recharge est alors lancée par FruitAbilities). */
	public static boolean cast(ServerPlayer player, ServerLevel level, int slot) {
		GiraffeState s = state(player);
		int form = s.form();
		if (transforming(player)) {
			player.sendSystemMessage(Component.literal("Transformation en cours..."), true);
			return false;
		}
		if (ATTACKS.containsKey(player.getUUID()) || s.anim() != GiraffeAnim.ANIM_NONE) {
			return false;     // une attaque à la fois : pas de cumul d'animations
		}
		if (slot > 0 && form == GiraffeAnim.HUMAN) {
			player.sendSystemMessage(Component.literal("Transforme-toi d'abord (touche B : hybride, puis girafe)."), true);
			return false;
		}
		long now = level.getGameTime();
		GiraffeAttacks.Attack attack = switch (slot) {
			case 0 -> new GiraffeAttacks.Sen(level, player, now);
			case 1 -> new GiraffeAttacks.Bigan(level, player, now);
			case 2 -> new GiraffeAttacks.Henchi(level, player, now);
			case 3 -> new GiraffeAttacks.Amane(level, player, now);
			default -> null;
		};
		if (attack == null) {
			return false;
		}
		player.setAttached(ModAttachments.GIRAFFE, s.withAnim(attack.anim(), now, player.getYRot(), player.getXRot()));
		ATTACKS.put(player.getUUID(), attack);
		ACTIVE.add(player.getUUID());
		attack.start(player);
		return true;
	}

	// ------------------------------------------------------------------ outils communs aux attaques

	/** Dégâts réels : base x niveau du joueur x Haki de l'Armement (état réel vérifié au moment du coup). */
	static float damage(ServerPlayer p, double base) {
		double d = base * (1.0 + Math.min(MAX_POWER_BONUS, ModAttachments.level(p).level() * POWER_PER_LEVEL));
		if (haki(p)) {
			d *= GiraffeConfig.get().hakiMultiplier;
		}
		return (float) d;
	}

	static boolean haki(ServerPlayer p) {
		return HakiData.has(p, HakiData.F_ARM);
	}

	/** Cible valable : vivante, pas le lanceur, pas un joueur en créatif / spectateur, pas un allié. */
	static boolean canTarget(ServerPlayer owner, LivingEntity e) {
		return e != owner && e.isAlive() && !e.isRemoved() && !e.isSpectator() && !(e instanceof Player pl && pl.isCreative())
				&& !owner.isAlliedTo(e) && !e.isInvulnerable();
	}

	static List<LivingEntity> targets(ServerPlayer owner, ServerLevel level, AABB box) {
		return level.getEntitiesOfClass(LivingEntity.class, box, e -> canTarget(owner, e));
	}

	/**
	 * Dégâts d'une attaque (jamais au lanceur). Le délai entre deux dégâts est remis à zéro pour que chaque coup compte
	 * (dans ce Minecraft c'est damageCooldownTime ; setInvulnerableTime ne suffit plus pour les rafales de coups de tête).
	 */
	static void hurt(ServerLevel level, ServerPlayer owner, LivingEntity target, float damage) {
		target.setInvulnerableTime(0);
		target.damageCooldownTime = 0;
		target.hurtServer(level, level.damageSources().playerAttack(owner), damage);
	}

	static void knock(LivingEntity target, Vec3 dir, double force, double up) {
		Vec3 d = new Vec3(dir.x, 0, dir.z);
		d = d.lengthSqr() < 1.0E-4 ? Vec3.ZERO : d.normalize();
		target.push(d.x * force, up, d.z * force);
		target.needsSync = true;
	}

	static void fx(ServerLevel level, int kind, Vec3 pos, Vec3 v, double a, double b, int owner) {
		GiraffeFxPayload p = new GiraffeFxPayload(kind, pos.x, pos.y, pos.z, (float) v.x, (float) v.y, (float) v.z, (float) a, (float) b, owner);
		for (ServerPlayer pl : level.players()) {
			if (pl.distanceToSqr(pos) <= FX_RANGE * FX_RANGE) {
				ServerPlayNetworking.send(pl, p);
			}
		}
	}

	static void sound(ServerLevel level, Vec3 at, SoundEvent s, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, volume, pitch);
	}

	/** Point du repère local du joueur (lacet de la visée de l'attaque) -> monde. */
	static Vec3 world(ServerPlayer p, GiraffeState s, Vec3 local) {
		return GiraffeAnim.toWorld(p.position(), s.yaw(), local);
	}
}
