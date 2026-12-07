package minepiece.noah.ability.neko;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.MinePiece;
import minepiece.noah.ability.DemonCurse;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.network.NekoFxPayload;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;

/**
 * Neko Neko no Mi, modèle Léopard (Rob Lucci) : formes et techniques (NekoAttacks). Touche B : humain ->
 * hybride -> léopard -> humain. La taille (attribut SCALE, la hitbox suit) change au début de la métamorphose, après une
 * vérification de la place ; les autres statistiques arrivent à la fin. Retour humain immédiat à la mort, à la
 * déconnexion, au changement de dimension, si le fruit est scellé (eau, Yami) ou n'est plus le sien.
 */
public final class NekoAbilities {
	private static final double HYBRID_SCALE = 0.20;       // +20 % : colosse voûté
	private static final double LEOPARD_SCALE = -0.15;     // -15 % : hitbox basse du grand félin (le maillage, lui, est long)
	private static final double TRANSFORM_SLOW = -0.85;

	private static final Identifier ID_SCALE = MinePiece.id("neko_scale");
	/** Ralentissement pendant la métamorphose (côté client, NekoFovMixin en annule l'effet sur le champ de vision). */
	public static final Identifier ID_SLOW = MinePiece.id("neko_slow");
	private static final Identifier ID_SPEED = MinePiece.id("neko_speed");
	private static final Identifier ID_DAMAGE = MinePiece.id("neko_damage");
	private static final Identifier ID_REACH = MinePiece.id("neko_reach");
	private static final Identifier ID_JUMP = MinePiece.id("neko_jump");
	private static final Identifier ID_STEP = MinePiece.id("neko_step");
	private static final Identifier ID_FALL = MinePiece.id("neko_fall");

	/** Joueurs transformés ou en métamorphose (parcourus à chaque tick). */
	private static final Set<UUID> ACTIVE = new HashSet<>();
	/** Fin de la métamorphose en cours (temps de jeu). */
	private static final Map<UUID, Long> TRANSFORM_END = new HashMap<>();

	private NekoAbilities() {}

	public static void init() {
		NekoState.TYPE.identifier();   // l'attachement est créé ici, au démarrage, côté client comme côté serveur
		PayloadTypeRegistry.clientboundPlay().register(NekoFxPayload.TYPE, NekoFxPayload.CODEC);
		NekoAttacks.init();
		ServerTickEvents.END_SERVER_TICK.register(NekoAbilities::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			ACTIVE.clear();
			TRANSFORM_END.clear();
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> reset(handler.getPlayer()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> reset(handler.getPlayer()));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				reset(player);
			}
		});
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, origin, destination) -> reset(player));
	}

	public static NekoState state(LivingEntity entity) {
		NekoState s = entity.getAttached(NekoState.TYPE);
		return s == null ? NekoState.HUMAN : s;
	}

	public static boolean hasFruit(ServerPlayer player) {
		return player.getAttached(ModAttachments.FRUIT) == DevilFruit.NEKO_NEKO_NO_MI && !DemonCurse.isSuppressed(player);
	}

	private static boolean transforming(ServerPlayer player) {
		Long end = TRANSFORM_END.get(player.getUUID());
		return end != null && player.level().getGameTime() < end;
	}

	// ------------------------------------------------------------------ changement de forme

	/** Touche B : forme suivante (humain -> hybride -> léopard -> humain). Tout est revérifié ici. */
	public static void requestForm(ServerPlayer player) {
		if (!(player.level() instanceof ServerLevel level) || !player.isAlive() || player.isSpectator()) {
			return;
		}
		NekoState s = state(player);
		if (!hasFruit(player)) {
			if (s.form() != NekoForms.HUMAN) {
				reset(player);
			} else if (player.getAttached(ModAttachments.FRUIT) == DevilFruit.NEKO_NEKO_NO_MI) {
				player.sendSystemMessage(Component.literal("Malédiction du Démon : ton fruit est scellé."), true);
			}
			return;
		}
		if (transforming(player)) {
			player.sendSystemMessage(Component.literal("Métamorphose en cours..."), true);
			return;
		}
		if (NekoAttacks.busy(player)) {
			player.sendSystemMessage(Component.literal("Attaque en cours..."), true);
			return;
		}
		int target = switch (s.form()) {
			case NekoForms.HUMAN -> NekoForms.HYBRID;
			case NekoForms.HYBRID -> NekoForms.LEOPARD_READY ? NekoForms.LEOPARD : NekoForms.HUMAN;
			default -> NekoForms.HUMAN;
		};
		if (target != NekoForms.HUMAN && !hasRoom(level, player, scaleOf(target))) {
			player.sendSystemMessage(Component.literal("Pas assez de place pour te transformer ici."), true);
			return;
		}
		long now = level.getGameTime();
		player.setAttached(NekoState.TYPE, new NekoState(target, s.form(), now));
		TRANSFORM_END.put(player.getUUID(), now + NekoForms.transitionTicks(s.form(), target));
		ACTIVE.add(player.getUUID());
		// pendant la métamorphose : presque immobile ; la taille de la nouvelle forme d'emblée (la hitbox doit tenir)
		put(player, Attributes.MOVEMENT_SPEED, ID_SLOW, TRANSFORM_SLOW, Operation.ADD_MULTIPLIED_TOTAL);
		if (target != NekoForms.HUMAN) {
			put(player, Attributes.SCALE, ID_SCALE, scaleOf(target), Operation.ADD_MULTIPLIED_BASE);
		}
		dropStats(player);
		double x = player.getX(), y = player.getY(), z = player.getZ();
		if (target == NekoForms.HUMAN) {
			sound(level, x, y, z, catSounds().purrSound().value(), 1.0F, 0.6F);
			sound(level, x, y, z, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.9F, 1.2F);
		} else {
			sound(level, x, y, z, catSounds().hissSound().value(), 1.0F, target == NekoForms.LEOPARD ? 0.55F : 0.7F);
			sound(level, x, y, z, SoundEvents.RAVAGER_ROAR, 0.55F, target == NekoForms.LEOPARD ? 1.45F : 1.25F);
			sound(level, x, y, z, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1.0F, 0.6F);
		}
		player.sendSystemMessage(Component.literal(switch (target) {
			case NekoForms.HYBRID -> "§6Forme hybride";
			case NekoForms.LEOPARD -> "§6Forme léopard";
			default -> "Forme humaine";
		}), true);
	}

	// ------------------------------------------------------------------ techniques

	/**
	 * W / X / C / V (slots 0..3) : Tobu Shigan « Bachi » (toutes les formes), Rankyaku « Gaichō » et Shigan « Madara »
	 * (hybride, léopard), Sai Dai Rin : Rokuōgan (hybride, léopard). Vrai si la technique part (FruitAbilities lance alors la
	 * recharge) ; refusée pendant une métamorphose ou une autre technique, ou dans une forme qui ne la permet pas.
	 */
	public static boolean cast(ServerPlayer player, ServerLevel level, int slot) {
		if (!hasFruit(player) || slot < 0 || slot > 3) {
			return false;
		}
		if (transforming(player)) {
			player.sendSystemMessage(Component.literal("Métamorphose en cours..."), true);
			return false;
		}
		if (NekoAttacks.busy(player)) {
			return false;
		}
		int form = state(player).form();
		if (slot >= 1 && form == NekoForms.HUMAN) {
			player.sendSystemMessage(Component.literal(DevilFruit.NEKO_NEKO_NO_MI.abilityName(slot) + " : prends la forme hybride ou léopard (B)"), true);
			return false;
		}
		int move = switch (slot) {
			case 0 -> NekoMoves.BACHI;
			case 1 -> NekoMoves.GAICHO;
			case 2 -> NekoMoves.MADARA;
			default -> NekoMoves.ROKUOGAN;
		};
		return NekoAttacks.start(player, level, move, form);
	}

	private static void sound(ServerLevel level, double x, double y, double z, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, x, y, z, sound, SoundSource.PLAYERS, volume, pitch);
	}

	/** Sons du chat adulte classique (26.3 : plus de SoundEvents.CAT_PURR / CAT_HISS, un jeu de sons par variante). */
	private static net.minecraft.world.entity.animal.feline.CatSoundVariant.CatSoundSet catSounds() {
		return SoundEvents.CAT_SOUNDS.get(net.minecraft.world.entity.animal.feline.CatSoundVariants.SoundSet.CLASSIC).adultSounds();
	}

	private static double scaleOf(int form) {
		return switch (form) {
			case NekoForms.HYBRID -> HYBRID_SCALE;
			case NekoForms.LEOPARD -> LEOPARD_SCALE;
			default -> 0.0;
		};
	}

	/** Y a-t-il la place pour la hitbox de la forme visée (sans toucher de bloc) ? */
	private static boolean hasRoom(ServerLevel level, ServerPlayer player, double targetScaleMod) {
		double base = player.getAttributeBaseValue(Attributes.SCALE);
		AttributeInstance inst = player.getAttribute(Attributes.SCALE);
		double current = player.getAttributeValue(Attributes.SCALE);
		AttributeModifier mine = inst == null ? null : inst.getModifier(ID_SCALE);
		double without = current - (mine == null ? 0.0 : mine.amount() * base);
		double scale = Math.max(0.0625, without + targetScaleMod * base);
		double w = 0.6 * scale / 2.0;
		double h = 1.8 * scale;
		AABB box = new AABB(player.getX() - w, player.getY(), player.getZ() - w, player.getX() + w, player.getY() + h, player.getZ() + w);
		return level.noCollision(player, box);
	}

	/** Redevient humain immédiatement (mort, déconnexion, dimension, fruit scellé ou changé) : état et attributs. */
	public static void reset(ServerPlayer player) {
		NekoAttacks.cancel(player);
		if (player.hasAttached(NekoState.TYPE)) {
			player.removeAttached(NekoState.TYPE);
		}
		ACTIVE.remove(player.getUUID());
		TRANSFORM_END.remove(player.getUUID());
		drop(player, Attributes.SCALE, ID_SCALE);
		drop(player, Attributes.MOVEMENT_SPEED, ID_SLOW);
		dropStats(player);
	}

	// ------------------------------------------------------------------ tick

	private static void tick(MinecraftServer server) {
		if (ACTIVE.isEmpty() || !server.tickRateManager().runsNormally()) {
			return;
		}
		for (UUID id : new ArrayList<>(ACTIVE)) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player == null) {
				ACTIVE.remove(id);
				TRANSFORM_END.remove(id);
				continue;
			}
			if (!player.isAlive() || player.isSpectator()) {
				reset(player);
				continue;
			}
			NekoState s = state(player);
			long now = player.level().getGameTime();
			if (s.form() != NekoForms.HUMAN && (now % 10 == 0) && !hasFruit(player)) {
				reset(player);
				player.sendSystemMessage(Component.literal("Ton corps redevient humain."), true);
				continue;
			}
			Long end = TRANSFORM_END.get(id);
			if (end != null && now >= end) {
				TRANSFORM_END.remove(id);
				drop(player, Attributes.MOVEMENT_SPEED, ID_SLOW);
				if (s.form() == NekoForms.HUMAN) {
					drop(player, Attributes.SCALE, ID_SCALE);
					player.removeAttached(NekoState.TYPE);
					ACTIVE.remove(id);
				} else {
					applyStats(player, s.form());
				}
			}
		}
	}

	// ------------------------------------------------------------------ attributs

	private static void applyStats(ServerPlayer player, int form) {
		dropStats(player);
		if (form == NekoForms.HYBRID) {
			put(player, Attributes.MOVEMENT_SPEED, ID_SPEED, 0.15, Operation.ADD_MULTIPLIED_TOTAL);    // +15 % vitesse
			put(player, Attributes.ATTACK_DAMAGE, ID_DAMAGE, 0.40, Operation.ADD_MULTIPLIED_TOTAL);    // +40 % mêlée (griffes)
			put(player, Attributes.ENTITY_INTERACTION_RANGE, ID_REACH, 0.5, Operation.ADD_VALUE);
			put(player, Attributes.STEP_HEIGHT, ID_STEP, 0.4, Operation.ADD_VALUE);
			put(player, Attributes.SAFE_FALL_DISTANCE, ID_FALL, 2.0, Operation.ADD_VALUE);
		} else if (form == NekoForms.LEOPARD) {
			put(player, Attributes.MOVEMENT_SPEED, ID_SPEED, 0.40, Operation.ADD_MULTIPLIED_TOTAL);    // +40 % : le plus rapide
			put(player, Attributes.JUMP_STRENGTH, ID_JUMP, 0.35, Operation.ADD_MULTIPLIED_TOTAL);      // bonds de félin
			put(player, Attributes.ATTACK_DAMAGE, ID_DAMAGE, 0.20, Operation.ADD_MULTIPLIED_TOTAL);
			put(player, Attributes.STEP_HEIGHT, ID_STEP, 0.6, Operation.ADD_VALUE);
			put(player, Attributes.SAFE_FALL_DISTANCE, ID_FALL, 5.0, Operation.ADD_VALUE);             // retombe sur ses pattes
		}
	}

	private static void dropStats(ServerPlayer player) {
		drop(player, Attributes.MOVEMENT_SPEED, ID_SPEED);
		drop(player, Attributes.ATTACK_DAMAGE, ID_DAMAGE);
		drop(player, Attributes.ENTITY_INTERACTION_RANGE, ID_REACH);
		drop(player, Attributes.JUMP_STRENGTH, ID_JUMP);
		drop(player, Attributes.STEP_HEIGHT, ID_STEP);
		drop(player, Attributes.SAFE_FALL_DISTANCE, ID_FALL);
	}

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
}
