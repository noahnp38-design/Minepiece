package minepiece.noah.ability.phoenix;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.MinePiece;
import minepiece.noah.ability.DemonCurse;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.network.PhoenixFlightPayload;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

/**
 * Tori Tori no Mi, modèle Phénix (Zoan mythique, Marco). Même architecture que le Ushi Ushi no Mi (GiraffeAbilities) :
 * tout est décidé par le serveur, le client dessine à partir de PhoenixState (synchronisé à tous) et du temps de jeu.
 *
 * FORMES : Humaine / Hybride / Phénix. Touche V : forme suivante, touche B : retour humain. Statistiques en modificateurs
 * transitoires (jamais sauvegardés) : mort, déconnexion, changement de dimension ou redémarrage ramènent à l'humain.
 * La hitbox reste celle du joueur (les ailes visuelles ne la grossissent pas).
 *
 * VOL (hybride et phénix seulement) : demandé par le contrôleur du client (PhoenixFlightPayload), validé ici : forme,
 * endurance (dépend du mode de vol et de la maîtrise), eau, malédiction, vitesse maximale. L'anti-« vol interdit » de
 * Minecraft est neutralisé uniquement pendant un vol validé (PhoenixKickMixin).
 *
 * TECHNIQUES : 1 Blue Bird, 2 Hoo-in (chute en météore bleu, depuis le sol ou en vol), 3 Tempête du Phénix, 4 ULTIME (combo
 * en cinématique, différent en hybride et en phénix ; touche V comme les autres fruits à 4 techniques) (voir PhoenixAttacks). FORMES : B = forme
 * suivante (humain -> hybride -> phénix -> humain). PASSIF : régénération (PhoenixRegen). Réglages :
 * config/minepiece-phoenix.json (PhoenixConfig).
 */
public final class PhoenixAbilities {

	private static final Identifier ID_SPEED = MinePiece.id("phoenix_speed");
	private static final Identifier ID_SLOW = MinePiece.id("phoenix_slow");
	private static final Identifier ID_HEALTH = MinePiece.id("phoenix_health");
	private static final Identifier ID_ARMOR = MinePiece.id("phoenix_armor");
	private static final Identifier ID_FALL = MinePiece.id("phoenix_fall");
	private static final Identifier ID_CAMERA = MinePiece.id("phoenix_camera");

	/** Joueurs à suivre à chaque tick (forme non humaine, vol, technique, régénération). */
	private static final Set<UUID> ACTIVE = new HashSet<>();
	private static final Map<UUID, Long> TRANSFORM_END = new HashMap<>();
	/** Vol : endurance, épuisement, contrôle de vitesse. */
	private static final Map<UUID, Flight> FLIGHT = new HashMap<>();

	static final class Flight {
		double stamina = -1;
		boolean exhausted;
		int groundTicks;
		int speedStrikes;
		Vec3 last;
		int lastSent = -1;
		int safeFall;
		/** Vol coupé en plein ciel (double Saut) : chute amortie jusqu'au sol, quelle que soit la hauteur. */
		boolean cushion;
	}

	private PhoenixAbilities() {}

	public static void init() {
		PhoenixConfig.load();
		ServerTickEvents.END_SERVER_TICK.register(PhoenixAbilities::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			PhoenixAttacks.clearAll();
			PhoenixRegen.clearAll();
			ACTIVE.clear();
			TRANSFORM_END.clear();
			FLIGHT.clear();
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> reset(handler.getPlayer()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			reset(handler.getPlayer());
			FLIGHT.remove(handler.getPlayer().getUUID());
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer p) {
				reset(p);
			}
		});
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> reset(newPlayer));
		// Changement de dimension : jamais d'état de vol ou de modèle coincé.
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, origin, destination) -> reset(player));
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (entity instanceof ServerPlayer p && damageTaken > 0.0F) {
				PhoenixRegen.onDamaged(p, source, damageTaken);
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(PhoenixFlightPayload.TYPE,
				(payload, context) -> requestFlight(context.player(), payload.mode()));
		PhoenixAttacks.init();
	}

	// ------------------------------------------------------------------ état

	public static PhoenixState state(LivingEntity player) {
		PhoenixState s = player.getAttached(ModAttachments.PHOENIX);
		return s == null ? PhoenixState.HUMAN : s;
	}

	static void set(ServerPlayer player, PhoenixState s) {
		player.setAttached(ModAttachments.PHOENIX, s);
		ACTIVE.add(player.getUUID());
	}

	public static boolean hasFruit(ServerPlayer player) {
		return player.getAttached(ModAttachments.FRUIT) == DevilFruit.TORI_TORI_NO_MI_PHOENIX && !DemonCurse.isSuppressed(player);
	}

	/** Forme dont les capacités s'appliquent maintenant (la forme visée une fois la transformation terminée). */
	public static int effectiveForm(LivingEntity entity) {
		PhoenixState s = state(entity);
		if (s.form() != s.prev() && TRANSFORM_END.containsKey(entity.getUUID())) {
			return s.prev() == PhoenixAnim.HUMAN ? PhoenixAnim.HUMAN : s.prev();
		}
		return s.form();
	}

	static boolean transforming(ServerPlayer player) {
		Long end = TRANSFORM_END.get(player.getUUID());
		return end != null && player.level().getGameTime() < end;
	}

	/** Vrai pendant un vol validé par le serveur (utilisé par l'anti-kick et la HUD). */
	public static boolean isFlying(ServerPlayer player) {
		return state(player).flying();
	}

	public static float mastery(ServerPlayer player) {
		return PhoenixAnim.mastery(ModAttachments.level(player).level());
	}

	// ------------------------------------------------------------------ formes

	/** Touche V : forme suivante ; touche B : retour humain. Tout est revérifié ici. */
	public static void requestForm(ServerPlayer player, boolean toHuman) {
		if (!(player.level() instanceof ServerLevel level) || !player.isAlive() || player.isSpectator()) {
			return;
		}
		PhoenixState s = state(player);
		if (!hasFruit(player)) {
			if (s.form() != PhoenixAnim.HUMAN) {
				reset(player);
			} else if (player.getAttached(ModAttachments.FRUIT) == DevilFruit.TORI_TORI_NO_MI_PHOENIX) {
				player.sendSystemMessage(Component.literal("Malédiction du Démon : ton fruit est scellé sous l'eau."), true);
			}
			return;
		}
		long now = level.getGameTime();
		boolean busy = transforming(player);
		int target;
		if (toHuman) {
			if (s.form() == PhoenixAnim.HUMAN && !busy) {
				return;
			}
			target = PhoenixAnim.HUMAN;
		} else {
			if (busy) {
				player.sendSystemMessage(Component.literal("Transformation en cours..."), true);
				return;
			}
			target = switch (s.form()) {
				case PhoenixAnim.HUMAN -> PhoenixAnim.HYBRID;
				case PhoenixAnim.HYBRID -> PhoenixAnim.PHOENIX;
				default -> PhoenixAnim.HUMAN;
			};
		}
		PhoenixAttacks.cancel(player);
		int from = busy ? (PhoenixAnim.transition(s, now) >= 0.5F ? s.form() : s.prev()) : s.form();
		PhoenixState next = s.withFormFrom(target, from, now);
		if (target == PhoenixAnim.HUMAN && s.flying()) {
			// redevenir humain en plein vol : chute amortie (pas de mort absurde)
			next = next.withFlight(PhoenixAnim.FLY_NONE, now);
			player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 50, 0, false, false));
		}
		set(player, next);
		TRANSFORM_END.put(player.getUUID(), now + PhoenixAnim.transitionTicks(from, target));
		applySlow(player, !next.flying());

		Vec3 c = player.position();
		if (target == PhoenixAnim.HUMAN) {
			level.playSound(null, c.x, c.y, c.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.7F, 1.4F);
		} else {
			level.playSound(null, c.x, c.y, c.z, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.8F, 0.7F);
			level.playSound(null, c.x, c.y, c.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.6F, 0.6F);
		}
		player.sendSystemMessage(Component.literal(switch (target) {
			case PhoenixAnim.HYBRID -> "§bForme hybride";
			case PhoenixAnim.PHOENIX -> "§bForme Phénix";
			default -> "§7Forme humaine";
		}), true);
	}

	/** Fait redevenir humain immédiatement (déconnexion, mort, dimension, fruit scellé / changé) : état, attributs, vol. */
	public static void reset(ServerPlayer player) {
		PhoenixAttacks.cancel(player);
		PhoenixRegen.forget(player);
		boolean was = player.hasAttached(ModAttachments.PHOENIX);
		if (was) {
			player.removeAttached(ModAttachments.PHOENIX);
		}
		ACTIVE.remove(player.getUUID());
		TRANSFORM_END.remove(player.getUUID());
		Flight f = FLIGHT.get(player.getUUID());
		if (f != null) {
			f.groundTicks = 0;
			f.speedStrikes = 0;
			f.last = null;
		}
		removeAllModifiers(player);
	}

	/** Coupe les techniques en cours (appelé par FruitAbilities.cancelActive). */
	public static void cancel(ServerPlayer player) {
		PhoenixAttacks.cancel(player);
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
		drop(player, Attributes.MOVEMENT_SPEED, ID_SPEED);
		drop(player, Attributes.MOVEMENT_SPEED, ID_SLOW);
		drop(player, Attributes.MAX_HEALTH, ID_HEALTH);
		drop(player, Attributes.ARMOR, ID_ARMOR);
		drop(player, Attributes.SAFE_FALL_DISTANCE, ID_FALL);
		drop(player, Attributes.CAMERA_DISTANCE, ID_CAMERA);
		if (player.getHealth() > player.getMaxHealth()) {
			player.setHealth(player.getMaxHealth());
		}
	}

	private static void applySlow(ServerPlayer player, boolean on) {
		if (on) {
			put(player, Attributes.MOVEMENT_SPEED, ID_SLOW, -0.6, Operation.ADD_MULTIPLIED_TOTAL);
		} else {
			drop(player, Attributes.MOVEMENT_SPEED, ID_SLOW);
		}
	}

	private static void applyStats(ServerPlayer player, int form) {
		PhoenixConfig c = PhoenixConfig.get();
		drop(player, Attributes.MOVEMENT_SPEED, ID_SPEED);
		drop(player, Attributes.ARMOR, ID_ARMOR);
		drop(player, Attributes.SAFE_FALL_DISTANCE, ID_FALL);
		drop(player, Attributes.CAMERA_DISTANCE, ID_CAMERA);
		boolean hadHealth = player.getAttribute(Attributes.MAX_HEALTH) != null && player.getAttribute(Attributes.MAX_HEALTH).hasModifier(ID_HEALTH);
		if (form == PhoenixAnim.HYBRID) {
			put(player, Attributes.MOVEMENT_SPEED, ID_SPEED, c.hybridSpeedBonus, Operation.ADD_MULTIPLIED_TOTAL);
			put(player, Attributes.SAFE_FALL_DISTANCE, ID_FALL, 6.0, Operation.ADD_VALUE);
			put(player, Attributes.CAMERA_DISTANCE, ID_CAMERA, c.hybridCameraDistance, Operation.ADD_VALUE);
		} else if (form == PhoenixAnim.PHOENIX) {
			put(player, Attributes.ARMOR, ID_ARMOR, c.fullArmor, Operation.ADD_VALUE);
			put(player, Attributes.SAFE_FALL_DISTANCE, ID_FALL, 20.0, Operation.ADD_VALUE);
			put(player, Attributes.CAMERA_DISTANCE, ID_CAMERA, c.fullCameraDistance, Operation.ADD_VALUE);
			float before = player.getMaxHealth();
			put(player, Attributes.MAX_HEALTH, ID_HEALTH, c.fullMaxHealthBonus, Operation.ADD_VALUE);
			if (!hadHealth) {
				player.heal(player.getMaxHealth() - before);
			}
		}
		if (form != PhoenixAnim.PHOENIX) {
			drop(player, Attributes.MAX_HEALTH, ID_HEALTH);
			if (player.getHealth() > player.getMaxHealth()) {
				player.setHealth(player.getMaxHealth());
			}
		}
	}

	// ------------------------------------------------------------------ vol

	static Flight flight(ServerPlayer player) {
		return FLIGHT.computeIfAbsent(player.getUUID(), id -> new Flight());
	}

	/**
	 * Ultime : le lanceur vole pendant tout le combo (poses de vol ; ni atterrissage ni contrôle de vitesse : c'est le
	 * scénario qui le déplace, cf. tickFlight).
	 */
	static void ultFlight(ServerPlayer player, long now) {
		PhoenixState s = state(player);
		if (!s.flying()) {
			Flight f = flight(player);
			f.last = player.position();
			f.speedStrikes = 0;
			set(player, s.withFlight(PhoenixAnim.FLY_FAST, now));
			applySlow(player, false);
		}
	}

	public static double maxStamina(ServerPlayer player) {
		PhoenixConfig c = PhoenixConfig.get();
		return c.staminaBase * (1.0 + c.staminaMasteryBonus * mastery(player));
	}

	/** Demande du client : mode de vol voulu. Validé ici, puis synchronisé à tous (animations). */
	static void requestFlight(ServerPlayer player, int mode) {
		if (mode < PhoenixAnim.FLY_NONE || mode > PhoenixAnim.FLY_CLIMB) {
			return;
		}
		PhoenixState s = state(player);
		long now = player.level().getGameTime();
		if (mode == PhoenixAnim.FLY_NONE) {
			if (s.flying()) {
				set(player, s.withFlight(PhoenixAnim.FLY_NONE, now));
				Flight f = flight(player);
				f.safeFall = 20;
				f.cushion = !player.onGround();
			}
			return;
		}
		if (!canFly(player, s)) {
			if (s.flying()) {
				set(player, s.withFlight(PhoenixAnim.FLY_NONE, now));
			}
			return;
		}
		Flight f = flight(player);
		if (f.stamina < 0) {
			f.stamina = maxStamina(player);
		}
		if (!s.flying() && (f.exhausted || f.stamina < PhoenixConfig.get().staminaToTakeOff)) {
			player.sendSystemMessage(Component.literal("§7Trop épuisé pour décoller."), true);
			return;
		}
		if (f.exhausted && mode != PhoenixAnim.FLY_GLIDE && mode != PhoenixAnim.FLY_DIVE) {
			mode = PhoenixAnim.FLY_GLIDE;        // épuisé : on ne peut plus que planer
		}
		if (s.flight() != mode) {
			if (!s.flying()) {
				f.last = player.position();
				f.speedStrikes = 0;
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 0.5F, 1.4F);
			}
			set(player, s.withFlight(mode, now));
			applySlow(player, false);
		}
	}

	static boolean canFly(ServerPlayer player, PhoenixState s) {
		if (!hasFruit(player) || player.isSpectator() || player.isPassenger() || player.isSleeping() || !player.isAlive()) {
			return false;
		}
		if (player.isInWater() || player.isInLava()) {
			return false;
		}
		int target = s.form();
		return target == PhoenixAnim.HYBRID || target == PhoenixAnim.PHOENIX;
	}

	private static double cost(int mode) {
		PhoenixConfig c = PhoenixConfig.get();
		return switch (mode) {
			case PhoenixAnim.FLY_HOVER -> c.costHover;
			case PhoenixAnim.FLY_FAST -> c.costFast;
			case PhoenixAnim.FLY_GLIDE -> c.costGlide;
			case PhoenixAnim.FLY_DIVE -> c.costDive;
			case PhoenixAnim.FLY_BRAKE -> c.costBrake;
			case PhoenixAnim.FLY_CLIMB -> c.costClimb;
			default -> c.costCruise;
		};
	}

	private static void tickFlight(ServerPlayer player, PhoenixState s, long now) {
		PhoenixConfig c = PhoenixConfig.get();
		Flight f = flight(player);
		double max = maxStamina(player);
		if (f.stamina < 0 || f.stamina > max) {
			f.stamina = Math.min(max, f.stamina < 0 ? max : f.stamina);
		}
		if (s.flying()) {
			if (!canFly(player, s)) {
				set(player, s.withFlight(PhoenixAnim.FLY_NONE, now));
				player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 40, 0, false, false));
				return;
			}
			double drain = cost(s.flight()) * (1.0 - c.costMasteryReduction * mastery(player));
			if (s.anim() == PhoenixAnim.ANIM_HOOIN_AIR || PhoenixAttacks.inUlt(player)) {
				drain = 0.0;
			}
			f.stamina = Math.max(0.0, f.stamina - drain + (s.flight() == PhoenixAnim.FLY_GLIDE
					? c.staminaRegenGlide * minepiece.noah.data.RaceEffects.staminaRegen(player) : 0.0));   // Humain : +10 %
			if (f.stamina <= 0.0 && !f.exhausted) {
				f.exhausted = true;
				player.sendSystemMessage(Component.literal("§cÉpuisé : tu ne peux plus que planer."), true);
				if (s.flight() != PhoenixAnim.FLY_GLIDE && s.flight() != PhoenixAnim.FLY_DIVE) {
					set(player, s.withFlight(PhoenixAnim.FLY_GLIDE, now));
				}
			}
			player.resetFallDistance();
			// au sol depuis un moment : atterrissage
			if (player.onGround() && now - s.flightStart() > 12 && !PhoenixAttacks.inUlt(player)) {
				if (++f.groundTicks > 3) {
					set(player, state(player).withFlight(PhoenixAnim.FLY_NONE, now));
					f.safeFall = 10;
				}
			} else {
				f.groundTicks = 0;
			}
			// contrôle de vitesse (anti-triche simple) : au-delà de la vitesse maximale du vol, avec une marge
			Vec3 pos = player.position();
			if (f.last != null && !PhoenixAttacks.inUlt(player)) {
				double d = pos.distanceTo(f.last);
				double limit = c.maxFlightSpeed * 1.35 + 0.4;
				if (d > limit && d < 64.0) {
					if (++f.speedStrikes > 6) {
						set(player, state(player).withFlight(PhoenixAnim.FLY_NONE, now));
						MinePiece.LOGGER.warn("Vol du phénix coupé pour {} : vitesse anormale ({} blocs/tick).", player.getName().getString(), d);
						f.speedStrikes = 0;
					}
				} else if (f.speedStrikes > 0) {
					f.speedStrikes--;
				}
			}
			f.last = pos;
		} else {
			f.last = null;
			f.groundTicks = 0;
			if (player.onGround()) {
				f.stamina = Math.min(max, f.stamina + c.staminaRegenGround * minepiece.noah.data.RaceEffects.staminaRegen(player));   // Humain : +10 %
			}
			if (f.exhausted && f.stamina >= max * 0.25) {
				f.exhausted = false;
			}
			if (f.cushion) {
				player.resetFallDistance();
				if (player.onGround() || player.isInWater() || player.isInLava() || !player.isAlive()) f.cushion = false;
			}
		}
		if (f.safeFall > 0) {
			f.safeFall--;
			player.resetFallDistance();
		}
		// synchro de l'endurance (affichage) : pour mille + 2000 si épuisé
		int packed = (int) Math.round(1000.0 * f.stamina / max) + (f.exhausted ? 2000 : 0);
		if (packed != f.lastSent && (now % 4 == 0 || Math.abs(packed - f.lastSent) > 40)) {
			f.lastSent = packed;
			player.setAttached(ModAttachments.PHOENIX_STAMINA, packed);
		}
	}

	// ------------------------------------------------------------------ techniques

	/** Appelé par FruitAbilities.use (touches des techniques). La recharge est lancée ici (dépend de la maîtrise). */
	public static boolean cast(ServerPlayer player, ServerLevel level, int slot) {
		PhoenixState s = state(player);
		int form = effectiveForm(player);
		if (form == PhoenixAnim.HUMAN || transforming(player)) {
			player.sendSystemMessage(Component.literal("§7Transforme-toi d'abord (forme hybride ou Phénix)."), true);
			return false;
		}
		if (PhoenixAttacks.busy(player)) {
			return false;
		}
		boolean ok = switch (slot) {
			case 0 -> PhoenixAttacks.blueBird(player, level, form);
			case 1 -> PhoenixAttacks.hooin(player, level, form, s.flying());
			case 2 -> PhoenixAttacks.storm(player, level, form);
			case 3 -> PhoenixAttacks.ult(player, level, form);
			default -> false;
		};
		if (ok) {
			FruitAbilities.startCooldown(player, slot, cooldownTicks(slot, form == PhoenixAnim.PHOENIX, mastery(player)));
		}
		return ok;
	}

	/**
	 * Recharge (ticks) de la technique n° slot. Source unique : la recharge réellement lancée (cast) et la fiche du profil
	 * (onglet Fruit, maîtrise 0 et forme hybride) lisent toutes deux cette méthode.
	 * @param phoenixForm forme Phénix complète (la Tempête y recharge 3 s de plus)
	 * @param mastery     maîtrise de 0 à 1 (réduit la recharge de masteryCooldownReduction au maximum)
	 */
	public static int cooldownTicks(int slot, boolean phoenixForm, double mastery) {
		PhoenixConfig c = PhoenixConfig.get();
		int base = switch (slot) {
			case 0 -> c.blueBirdCooldown;
			case 1 -> c.hooinCooldown;
			case 3 -> c.ultCooldown;
			default -> c.stormCooldown + (phoenixForm ? 60 : 0);
		};
		return Math.max(1, (int) Math.round(base * (1.0 - c.masteryCooldownReduction * mastery)));
	}

	/** Toutes les techniques du phénix lancent elles-mêmes leur recharge. */
	public static boolean delayedCooldown(int slot) {
		return true;
	}

	// ------------------------------------------------------------------ tick

	private static void tick(MinecraftServer server) {
		PhoenixAttacks.tick(server);
		PhoenixRegen.tick(server);
		if (ACTIVE.isEmpty() && FLIGHT.isEmpty()) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();
			boolean holder = player.getAttached(ModAttachments.FRUIT) == DevilFruit.TORI_TORI_NO_MI_PHOENIX;
			if (!holder) {
				if (ACTIVE.contains(id) || player.hasAttached(ModAttachments.PHOENIX)) {
					reset(player);   // fruit retiré / changé
				}
				FLIGHT.remove(id);
				continue;
			}
			PhoenixState s = state(player);
			long now = player.level().getGameTime();
			// sous l'eau : le fruit est scellé, retour humain
			if (DemonCurse.isSuppressed(player) && (s.form() != PhoenixAnim.HUMAN || s.prev() != PhoenixAnim.HUMAN)) {
				reset(player);
				continue;
			}
			Long end = TRANSFORM_END.get(id);
			if (end != null && now >= end) {
				TRANSFORM_END.remove(id);
				s = state(player);
				applySlow(player, false);
				applyStats(player, s.form());
				if (s.form() == PhoenixAnim.HUMAN) {
					player.setAttached(ModAttachments.PHOENIX, PhoenixState.HUMAN.withRegen(s.regenStart(), s.regenEnd(), s.regenZone()));
					ACTIVE.remove(id);
					removeAllModifiers(player);
				}
			}
			tickFlight(player, state(player), now);
			// technique terminée : l'animation additive s'arrête
			PhoenixState cur = state(player);
			if (cur.anim() != PhoenixAnim.ANIM_NONE && now - cur.animStart() > PhoenixAnim.animTicks(cur.anim()) + 2) {
				set(player, cur.withAnim(PhoenixAnim.ANIM_NONE, -10_000L));
			}
		}
	}
}
