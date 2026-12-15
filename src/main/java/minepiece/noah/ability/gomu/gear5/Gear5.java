package minepiece.noah.ability.gomu.gear5;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.MinePiece;
import minepiece.noah.ability.DemonCurse;
import minepiece.noah.ability.gomu.GomuAbilities;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Gear 5 : machine à états côté serveur (seule source de vérité). Phases : éveil (20 s, une seule fois, au premier coup
 * mortel) -> transformation (120 s) -> sortie (3 s) -> épuisement (20 s) -> rien ; les activations suivantes passent par
 * une transition de 2,5 s. Les bonus sont des modificateurs d'attributs à identifiant fixe (jamais cumulés, toujours
 * retirés à la sortie, à la mort, à la déconnexion et au changement de dimension).
 *
 * Organisation : Gear5Awakening (coup mortel, premier éveil), Gear5Movement (atterrissages, super saut, murs, eau,
 * bouclier), Gear5Abilities (combo, Gigant, Kaminari, Dawn Gatling, Bajrang Gun, résistance et bonus de dégâts),
 * Gear5Commands (/minepiece gear5 ...). Les clients ne font que dessiner (client/gomu/gear5).
 */
public final class Gear5 {
	private Gear5() {}

	static final Identifier LOCK_SPEED = MinePiece.id("gear5_lock_speed");
	static final Identifier LOCK_JUMP = MinePiece.id("gear5_lock_jump");
	static final Identifier BONUS_SPEED = MinePiece.id("gear5_speed");
	static final Identifier BONUS_JUMP = MinePiece.id("gear5_jump");
	static final Identifier BONUS_FALL = MinePiece.id("gear5_safe_fall");
	static final Identifier EXIT_SLOW = MinePiece.id("gear5_exit_slow");
	public static final double FX_RANGE = 160.0;

	/** Ticks depuis lesquels le fruit est scellé (eau, granit marin) pendant la transformation. */
	private static final Map<UUID, Integer> SUPPRESSED = new HashMap<>();

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Gear5EventPayload.TYPE, Gear5EventPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Gear5InputPayload.TYPE, Gear5InputPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Gear5InputPayload.TYPE, (payload, context) -> Gear5Movement.input(context.player(), payload));
		Gear5Sounds.init();
		Gear5Config.get();
		Gear5Awakening.init();
		Gear5Movement.init();
		Gear5Abilities.init();

		ServerTickEvents.END_SERVER_TICK.register(server -> {
			// /tick freeze : le temps du monde est arrêté, la transformation aussi (sinon un même instant se rejouerait)
			if (!server.tickRateManager().runsNormally()) {
				return;
			}
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				tick(p);
			}
		});

		// Invulnérable pendant l'éveil et la transition ; jamais de dégâts de chute transformé. /kill et le vide passent.
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (!(entity instanceof ServerPlayer p)) {
				return true;
			}
			Gear5State s = state(p);
			if (s.phase() == Gear5Timeline.NONE || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
				return true;
			}
			if (s.phase() == Gear5Timeline.AWAKENING || s.phase() == Gear5Timeline.TRANSITION) {
				return false;
			}
			return !(s.transformed() && Gear5Config.get().fallDamageImmunity && source.is(DamageTypeTags.IS_FALL));
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof ServerPlayer p && taken > 0.0F && state(p).transformed()) {
				Gear5Abilities.reactToDamage(p, source, taken);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer p) {
				interrupt(p, false);
			}
		});
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> clearRuntime(newPlayer));
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, origin, destination) -> interrupt(player, false));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> interrupt(handler.player, true));
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> clearRuntime(handler.player));

		// Cinématique : ni combat ni interaction (le client bloque aussi les touches)
		AttackEntityCallback.EVENT.register((player, level, hand, target, hit) ->
				player instanceof ServerPlayer p && locked(p) ? InteractionResult.FAIL : InteractionResult.PASS);
		AttackBlockCallback.EVENT.register((player, level, hand, pos, dir) ->
				player instanceof ServerPlayer p && locked(p) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseItemCallback.EVENT.register((player, level, hand) ->
				player instanceof ServerPlayer p && locked(p) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseBlockCallback.EVENT.register((player, level, hand, hit) ->
				player instanceof ServerPlayer p && locked(p) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) ->
				player instanceof ServerPlayer p && locked(p) ? InteractionResult.FAIL : InteractionResult.PASS);
	}

	// ================================================================== accès (communs client / serveur)

	public static Gear5State state(Entity e) {
		Gear5State s = e.getAttached(ModAttachments.GEAR5_STATE);
		return s == null ? Gear5State.NONE : s;
	}

	public static Gear5Save save(Entity e) {
		Gear5Save s = e.getAttached(ModAttachments.GEAR5_SAVE);
		return s == null ? Gear5Save.EMPTY : s;
	}

	public static boolean awakened(Entity e) {
		return save(e).awakened();
	}

	/** Corps transformé (éveil, transition, transformation, sortie). */
	public static boolean transformed(Entity e) {
		return state(e).transformed();
	}

	/** Transformation en cours (bonus et techniques). */
	public static boolean active(Entity e) {
		return state(e).active();
	}

	/** Contrôles coupés : éveil entier, et les 2 premières secondes de la transition. */
	public static boolean locked(Entity e) {
		Gear5State s = state(e);
		if (s.phase() == Gear5Timeline.AWAKENING) {
			return true;
		}
		return s.phase() == Gear5Timeline.TRANSITION && e.level().getGameTime() - s.phaseStart() < Gear5Timeline.TRANSITION_MARKS[3];
	}

	/** Les techniques W X C V sont celles du Gear 5 (ou bloquées pendant une phase sans contrôle). */
	public static boolean ownsAbilities(Player p) {
		Gear5State s = state(p);
		return s.phase() == Gear5Timeline.ACTIVE || s.phase() == Gear5Timeline.AWAKENING || s.phase() == Gear5Timeline.TRANSITION
				|| s.phase() == Gear5Timeline.EXITING;
	}

	static void setState(ServerPlayer p, Gear5State s) {
		p.setAttached(ModAttachments.GEAR5_STATE, s);
	}

	static void setSave(ServerPlayer p, Gear5Save s) {
		p.setAttached(ModAttachments.GEAR5_SAVE, s);
	}

	// ================================================================== transitions

	/** Premier éveil (coup mortel intercepté, ou /minepiece gear5 awaken). */
	static void startAwakening(ServerLevel level, ServerPlayer p, boolean consumeRevive) {
		GomuAbilities.forget(p);
		Gear5Abilities.stopAll(level, p);
		removeBonuses(p);
		Gear5Save save = save(p);
		setSave(p, save.withAwakened(true, save.reviveUsed() || consumeRevive));
		long now = level.getGameTime();
		setState(p, new Gear5State(Gear5Timeline.AWAKENING, now, now + Gear5Timeline.AWAKEN_TICKS, Gear5Timeline.AB_NONE, 0L, 0,
				p.getRandom().nextInt()));
		lock(p, true);
		p.stopRiding();
		p.setDeltaMovement(Vec3.ZERO);
		p.resetFallDistance();
		p.clearFire();
		if (p.getHealth() < 1.0F) {
			p.setHealth(1.0F);
		}
		MinePiece.LOGGER.info("Gear 5 : éveil de {}", p.getName().getString());
	}

	/** Fin du premier éveil : la transformation commence (120 s). */
	static void finishAwakening(ServerLevel level, ServerPlayer p) {
		lock(p, false);
		enterActive(level, p);
	}

	/** B (ou /minepiece gear5 activate) : transition de 2,5 s vers la transformation. */
	public static boolean tryActivate(ServerPlayer p, boolean force) {
		if (!(p.level() instanceof ServerLevel level) || !p.isAlive() || p.isSpectator()) {
			return false;
		}
		Gear5State s = state(p);
		if (s.phase() != Gear5Timeline.NONE && !(force && s.phase() == Gear5Timeline.EXHAUSTED)) {
			return false;
		}
		Gear5Save save = save(p);
		long now = level.getGameTime();
		if (!force) {
			if (!save.awakened() || p.getAttached(ModAttachments.FRUIT) != DevilFruit.GOMU_GOMU_NO_MI) {
				return false;
			}
			if (DemonCurse.isSuppressed(p)) {
				p.sendSystemMessage(Component.literal("Ton fruit est scellé : pas de Gear 5."), true);
				return false;
			}
			if (now < save.exhaustEnd()) {
				p.sendSystemMessage(Component.literal("§7Gear 5 : ton corps est encore épuisé (" + (save.exhaustEnd() - now + 19) / 20 + " s)"), true);
				return false;
			}
			if (now < save.cooldownEnd()) {
				p.sendSystemMessage(Component.literal("§7Gear 5 : encore " + (save.cooldownEnd() - now + 19) / 20 + " s de recharge"), true);
				return false;
			}
		} else {
			p.removeEffect(MobEffects.SLOWNESS);
			p.removeEffect(MobEffects.WEAKNESS);
		}
		if (GomuAbilities.gear(p) != GomuAbilities.BASE) {
			GomuAbilities.setGear(level, p, GomuAbilities.BASE);
		}
		GomuAbilities.forget(p);
		int t = Gear5Config.ticks(Gear5Config.get().transitionSeconds);
		setState(p, new Gear5State(Gear5Timeline.TRANSITION, now, now + t, Gear5Timeline.AB_NONE, 0L, 0, p.getRandom().nextInt()));
		lock(p, true);
		sound(level, p.position(), Gear5Sounds.DRUM, 1.4F, 0.8F);
		return true;
	}

	static void enterActive(ServerLevel level, ServerPlayer p) {
		long now = level.getGameTime();
		Gear5State s = state(p);
		setState(p, new Gear5State(Gear5Timeline.ACTIVE, now, now + Gear5Config.get().activeSeconds * 20L, Gear5Timeline.AB_NONE, 0L, 0,
				s.seed()));
		lock(p, false);
		applyBonuses(p);
		SUPPRESSED.remove(p.getUUID());
		p.sendSystemMessage(Component.literal("§fGear 5 §7— " + Gear5Config.get().activeSeconds + " s"), true);
	}

	/** Fin de la transformation (temps écoulé, B, commande) : 3 s de sortie puis l'épuisement. */
	public static void beginExit(ServerPlayer p) {
		if (!(p.level() instanceof ServerLevel level)) {
			return;
		}
		Gear5State s = state(p);
		if (s.phase() != Gear5Timeline.ACTIVE) {
			return;
		}
		Gear5Abilities.stopAll(level, p);
		removeBonuses(p);
		long now = level.getGameTime();
		setState(p, new Gear5State(Gear5Timeline.EXITING, now, now + Gear5Config.ticks(Gear5Config.get().exitSeconds),
				Gear5Timeline.AB_NONE, 0L, 0, s.seed()));
		modifier(p, Attributes.MOVEMENT_SPEED, EXIT_SLOW, -0.35, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		sound(level, p.position(), Gear5Sounds.DRUMS_SLOW, 1.0F, 1.0F);
	}

	private static void beginExhaustion(ServerLevel level, ServerPlayer p) {
		remove(p, Attributes.MOVEMENT_SPEED, EXIT_SLOW);
		Gear5Config c = Gear5Config.get();
		long now = level.getGameTime();
		int ticks = c.exhaustionSeconds * 20;
		Gear5State s = state(p);
		setState(p, new Gear5State(Gear5Timeline.EXHAUSTED, now, now + ticks, Gear5Timeline.AB_NONE, 0L, 0, s.seed()));
		if (ticks > 0) {
			p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, 1, false, true, true));
			p.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, ticks, 1, false, true, true));
		}
		setSave(p, save(p).withCooldown(now + c.cooldownSeconds * 20L).withExhaust(now + ticks));
		p.sendSystemMessage(Component.literal("§7Gear 5 terminé : ton corps est épuisé"), true);
	}

	/**
	 * Coupure (mort, déconnexion, changement de dimension) : tout est nettoyé. Un éveil interrompu se termine tout de suite
	 * (santé rendue, pas de transformation) : le joueur n'est jamais bloqué et ne regagne jamais la résurrection.
	 */
	static void interrupt(ServerPlayer p, boolean disconnect) {
		Gear5State s = state(p);
		SUPPRESSED.remove(p.getUUID());
		Gear5Movement.forget(p);
		if (s.phase() == Gear5Timeline.NONE) {
			removeAllModifiers(p);
			return;
		}
		if (p.level() instanceof ServerLevel level) {
			Gear5Abilities.stopAll(level, p);
			long now = level.getGameTime();
			if (s.phase() == Gear5Timeline.AWAKENING) {
				if (p.isAlive()) {
					p.setHealth(p.getMaxHealth());
				}
			} else if (s.phase() == Gear5Timeline.TRANSITION || s.phase() == Gear5Timeline.ACTIVE || s.phase() == Gear5Timeline.EXITING) {
				setSave(p, save(p).withCooldown(now + Gear5Config.get().cooldownSeconds * 20L));
			}
		}
		removeAllModifiers(p);
		setState(p, Gear5State.NONE);
	}

	/** Nouvelle entité joueur (réapparition, connexion) : aucun reste d'une ancienne transformation. */
	private static void clearRuntime(ServerPlayer p) {
		removeAllModifiers(p);
		if (p.getAttached(ModAttachments.GEAR5_STATE) != null) {
			setState(p, Gear5State.NONE);
		}
		Gear5Movement.forget(p);
		SUPPRESSED.remove(p.getUUID());
	}

	/** Remise à zéro de la progression du Gear 5 (commande reset) : éveil, résurrection, recharges, effets. */
	static void reset(ServerPlayer p) {
		interrupt(p, false);
		p.removeEffect(MobEffects.SLOWNESS);
		p.removeEffect(MobEffects.WEAKNESS);
		setSave(p, Gear5Save.EMPTY);
	}

	// ================================================================== tick

	private static void tick(ServerPlayer p) {
		Gear5State s = state(p);
		if (s.phase() == Gear5Timeline.NONE || !(p.level() instanceof ServerLevel level)) {
			return;
		}
		long now = level.getGameTime();
		long age = now - s.phaseStart();
		switch (s.phase()) {
			case Gear5Timeline.AWAKENING -> Gear5Awakening.tick(level, p, age);
			case Gear5Timeline.TRANSITION -> {
				p.resetFallDistance();
				if (age == Gear5Timeline.TRANSITION_MARKS[2]) {
					sound(level, p.position(), Gear5Sounds.HAKI, 1.0F, 1.0F);
				}
				if (age == Gear5Timeline.TRANSITION_MARKS[3] - 10) {
					// 1,5-2 s : l'onde se libère (repousse sans blesser)
					push(level, p, 6.0, 0.9, 0.35);
					sound(level, p.position(), Gear5Sounds.DECOMPRESS, 1.6F, 1.0F);
					event(level, p, Gear5EventPayload.IMPACT, p.position(), 6.0F, 0.6F, Gear5EventPayload.IMPACT_TRANSITION, 0);
				}
				if (age == Gear5Timeline.TRANSITION_MARKS[3]) {
					lock(p, false);
				}
				if (now >= s.phaseEnd()) {
					enterActive(level, p);
				}
			}
			case Gear5Timeline.ACTIVE -> {
				Gear5Abilities.tick(level, p, s, now);
				Gear5Movement.tick(level, p, now);
				if (DemonCurse.isSuppressed(p)) {
					// l'eau ou le granit marin : au bout de 3 s, la transformation s'arrête
					int t = SUPPRESSED.merge(p.getUUID(), 1, Integer::sum);
					if (t > 60) {
						beginExit(p);
						return;
					}
				} else {
					SUPPRESSED.remove(p.getUUID());
				}
				if (now >= s.phaseEnd() || p.getAttached(ModAttachments.FRUIT) != DevilFruit.GOMU_GOMU_NO_MI) {
					beginExit(p);
				}
			}
			case Gear5Timeline.EXITING -> {
				Gear5Movement.tick(level, p, now);
				if (now >= s.phaseEnd()) {
					beginExhaustion(level, p);
				}
			}
			case Gear5Timeline.EXHAUSTED -> {
				if (now >= s.phaseEnd()) {
					setState(p, Gear5State.NONE);
					p.sendSystemMessage(Component.literal("§7Ton corps a récupéré."), true);
				}
			}
			default -> setState(p, Gear5State.NONE);
		}
	}

	// ================================================================== B (cycle des Gears)

	/**
	 * Touche B pour un Gomu éveillé : base -> Gear Second -> Gear 5 -> base. Pendant le Gear 5, B y met fin. Renvoie vrai si
	 * la touche a été prise en charge ici.
	 */
	public static boolean formKey(ServerPlayer p) {
		Gear5State s = state(p);
		if (s.phase() == Gear5Timeline.ACTIVE) {
			beginExit(p);
			return true;
		}
		if (s.phase() == Gear5Timeline.EXHAUSTED) {
			p.sendSystemMessage(Component.literal("§7Épuisé : aucune transformation pour l'instant (" + Math.max(0,
					(s.phaseEnd() - p.level().getGameTime() + 19) / 20) + " s)"), true);
			return true;
		}
		if (s.phase() != Gear5Timeline.NONE) {
			return true;
		}
		if (!awakened(p)) {
			return false;
		}
		if (GomuAbilities.gear(p) == GomuAbilities.SECOND) {
			if (!tryActivate(p, false) && p.level() instanceof ServerLevel level) {
				GomuAbilities.setGear(level, p, GomuAbilities.BASE);
			}
			return true;
		}
		return false;
	}

	// ================================================================== bonus

	static void applyBonuses(ServerPlayer p) {
		Gear5Config c = Gear5Config.get();
		modifier(p, Attributes.MOVEMENT_SPEED, BONUS_SPEED, c.speedBonus, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		modifier(p, Attributes.JUMP_STRENGTH, BONUS_JUMP, Math.sqrt(c.jumpHeightFactor) - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
		if (c.fallDamageImmunity) {
			modifier(p, Attributes.SAFE_FALL_DISTANCE, BONUS_FALL, 512.0, AttributeModifier.Operation.ADD_VALUE);
		}
	}

	static void removeBonuses(ServerPlayer p) {
		remove(p, Attributes.MOVEMENT_SPEED, BONUS_SPEED);
		remove(p, Attributes.JUMP_STRENGTH, BONUS_JUMP);
		remove(p, Attributes.SAFE_FALL_DISTANCE, BONUS_FALL);
	}

	static void removeAllModifiers(ServerPlayer p) {
		removeBonuses(p);
		lock(p, false);
		remove(p, Attributes.MOVEMENT_SPEED, EXIT_SLOW);
		Gear5Abilities.removeModifiers(p);
	}

	static void lock(ServerPlayer p, boolean on) {
		if (on) {
			modifier(p, Attributes.MOVEMENT_SPEED, LOCK_SPEED, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
			modifier(p, Attributes.JUMP_STRENGTH, LOCK_JUMP, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		} else {
			remove(p, Attributes.MOVEMENT_SPEED, LOCK_SPEED);
			remove(p, Attributes.JUMP_STRENGTH, LOCK_JUMP);
		}
	}

	static void modifier(LivingEntity p, Holder<Attribute> attribute, Identifier id, double amount, AttributeModifier.Operation op) {
		AttributeInstance inst = p.getAttribute(attribute);
		if (inst != null) {
			inst.addOrUpdateTransientModifier(new AttributeModifier(id, amount, op));
		}
	}

	static void remove(LivingEntity p, Holder<Attribute> attribute, Identifier id) {
		AttributeInstance inst = p.getAttribute(attribute);
		if (inst != null) {
			inst.removeModifier(id);
		}
	}

	// ================================================================== outils

	/** Repousse les entités autour du joueur (sans dégâts) ; force décroissante avec la distance. */
	static void push(ServerLevel level, ServerPlayer p, double radius, double strength, double lift) {
		Vec3 c = p.position();
		for (Entity e : level.getEntities(p, new AABB(c, c).inflate(radius, radius * 0.6, radius))) {
			if (e.isSpectator() || !e.isPushable() && !(e instanceof net.minecraft.world.entity.item.ItemEntity)) {
				continue;
			}
			Vec3 d = e.position().subtract(c);
			double dist = Math.sqrt(d.x * d.x + d.z * d.z);
			if (dist > radius) {
				continue;
			}
			double f = strength * (1.0 - dist / radius) + 0.1;
			Vec3 dir = dist < 1.0E-3 ? new Vec3(1, 0, 0) : new Vec3(d.x / dist, 0, d.z / dist);
			e.push(dir.x * f, lift * (1.0 - dist / radius) + 0.08, dir.z * f);
			e.needsSync = true;
		}
	}

	static void sound(ServerLevel level, Vec3 at, SoundEvent s, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, volume, pitch);
	}

	/** Envoie un événement à tous les joueurs proches (le joueur concerné compris). */
	static void event(ServerLevel level, ServerPlayer owner, int kind, Vec3 at, float a, float b, float c, int seed) {
		send(level, owner, null, new Gear5EventPayload(kind, owner.getId(), at.x, at.y, at.z, a, b, c, level.getGameTime(), seed), at);
	}

	static void send(ServerLevel level, ServerPlayer owner, ServerPlayer except, Gear5EventPayload payload, Vec3 at) {
		for (ServerPlayer sp : level.players()) {
			if (sp == except) {
				continue;
			}
			if ((sp == owner || sp.distanceToSqr(at) <= FX_RANGE * FX_RANGE) && ServerPlayNetworking.canSend(sp, Gear5EventPayload.TYPE)) {
				ServerPlayNetworking.send(sp, payload);
			}
		}
	}
}
