package minepiece.noah.ability.blackleg;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.mojang.serialization.Codec;
import minepiece.noah.MinePiece;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;

/**
 * Jambe Noire (style de Sanji) : style de combat aux jambes, appris auprès de Zeff au Baratie. Ce n'est pas un fruit du
 * démon : il se cumule avec le fruit du joueur, comme le Galaxy Style (touche R : page du style). Sur la page du style,
 * W / X / C / V envoient SLOT_BASE + 0..3 :
 * <ul>
 *   <li>W Premier Hachis : élan foudroyant jusqu'à la cible puis coup de pied avant sauté ;</li>
 *   <li>X Extra Hachis : saut puis rafale de coups de pied, coup final ;</li>
 *   <li>C Flambage Shot : bond, salto avant, le talon écrase la cible au sol ;</li>
 *   <li>V Diable Jambe : la jambe droite s'embrase (cinématique de 3,5 s) ; les trois techniques deviennent plus fortes et
 *       enflammées ; V de nouveau : extinction. Le mode use l'endurance (faim) et s'éteint s'il n'en reste plus assez.</li>
 * </ul>
 * La page du style « en garde » (SLOT_GUARD_ON / OFF) est partagée : tout le monde voit la garde et les déplacements du style.
 */
public final class BlackLegStyle {
	public static final int SLOT_BASE = 60;
	public static final int ATTACKS = 4;
	public static final int PREMIER = 0, EXTRA = 1, FLAMBAGE = 2, DIABLE = 3;
	/** Page du style affichée / quittée (le client prévient : garde et déplacements visibles de tous). */
	public static final int SLOT_GUARD_ON = 64, SLOT_GUARD_OFF = 65;
	/**
	 * Clic gauche hors bloc, style affiché, mains vides : coup de pied simple (jambe droite / gauche, en alternance). Le
	 * client le joue tout de suite ; le serveur le montre aux autres joueurs. Les dégâts restent ceux du coup normal (Haki
	 * de l'Armement compris : il recouvre alors les jambes) ; en Diable Jambe, la cible brûle (BlackLegAttacks.basicKickLanded).
	 */
	public static final int SLOT_KICK_R = 66, SLOT_KICK_L = 67;
	/** Ticks entre le début de l'activation et l'embrasement de la jambe (2,3 s), puis la fin de la cinématique (3,5 s). */
	public static final int IGNITE_TICK = 46, ACTIVATION_TICKS = 70;

	/** Style appris (épreuve de Zeff réussie). Sauvegardé, gardé à la mort, envoyé au joueur seul. */
	public static final AttachmentType<Boolean> LEARNED = AttachmentRegistry.<Boolean>create(
			MinePiece.id("blackleg_style"),
			builder -> builder.persistent(Codec.BOOL).copyOnDeath()
					.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));

	/**
	 * Mode Diable Jambe : temps de jeu du début de l'activation (> 0 : allumé, embrasé IGNITE_TICK plus tard),
	 * -(temps de jeu) pendant l'extinction, absent / 0 : éteint. Envoyé à tous (flammes visibles de tous).
	 */
	public static final AttachmentType<Long> DIABLE_SINCE = AttachmentRegistry.<Long>create(
			MinePiece.id("blackleg_diable"),
			builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	/** Page du style affichée (garde de trois quarts, déplacements du style). Envoyé à tous. */
	public static final AttachmentType<Boolean> GUARD = AttachmentRegistry.<Boolean>create(
			MinePiece.id("blackleg_guard"),
			builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	private static final Map<UUID, long[]> COOLDOWNS = new HashMap<>();

	private BlackLegStyle() {}

	public static void init() {
		BlackLegConfig.load();
		BlackLegSounds.init();
		PayloadTypeRegistry.clientboundPlay().register(BlackLegFxPayload.TYPE, BlackLegFxPayload.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(BlackLegStyle::tick);
		ServerTickEvents.END_SERVER_TICK.register(BlackLegAttacks::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.getPlayer()));
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
				!(entity instanceof ServerPlayer p && source.is(DamageTypeTags.IS_FALL) && BlackLegAttacks.noFallDamage(p)));
		// coup de pied simple en Diable Jambe : la cible brûle
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> BlackLegAttacks.basicKickLanded(entity, source, blocked));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer p) {
				BlackLegAttacks.cancel(p);
				setDiable(p, 0L);
			}
		});
		ServerLifecycleEvents.SERVER_STARTED.register(server -> BlackLegConfig.load());
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			BlackLegAttacks.cleanupAll();
			COOLDOWNS.clear();
		});
	}

	public static boolean learned(ServerPlayer p) {
		return Boolean.TRUE.equals(p.getAttached(LEARNED));
	}

	/** Style appris : il remplace l'ancien style de combat du joueur (un seul à la fois, CombatStyles ; le fruit reste). */
	public static void learn(ServerPlayer p) {
		minepiece.noah.style.CombatStyles.set(p, minepiece.noah.data.CombatStyle.BLACK_LEG);
	}

	/** Style oublié (un autre le remplace, CombatStyles) : technique en cours annulée, Diable Jambe éteinte, page fermée. */
	public static void unlearn(ServerPlayer p) {
		BlackLegAttacks.cancel(p);
		setDiable(p, 0L);
		p.removeAttached(GUARD);
		p.removeAttached(LEARNED);
	}

	/**
	 * Page du style et coups de pied simples permis : style appris, ou épreuve de Zeff en cours (on y frappe à coups de
	 * pied ; les techniques W X C V restent réservées au style appris).
	 */
	public static boolean kicks(ServerPlayer p) {
		return learned(p) || minepiece.noah.quest.ZeffTrial.inProgress(p);
	}

	/** Mode Diable pleinement allumé (jambe embrasée) : les techniques prennent leur version Diable. */
	public static boolean diable(ServerPlayer p) {
		Long s = p.getAttached(DIABLE_SINCE);
		return s != null && s > 0 && p.level().getGameTime() - s >= IGNITE_TICK;
	}

	static void setDiable(ServerPlayer p, long value) {
		if (value == 0L) {
			p.removeAttached(DIABLE_SINCE);
		} else {
			p.setAttached(DIABLE_SINCE, value);
		}
	}

	/**
	 * Touche reçue du client. Renvoie false si ce numéro n'appartient pas au style (ModNetworking continue alors avec les
	 * touches du fruit).
	 */
	public static boolean key(ServerPlayer p, int slot, boolean pressed) {
		if (slot == SLOT_KICK_R || slot == SLOT_KICK_L) {
			if (pressed) {
				BlackLegAttacks.basicKick(p, slot == SLOT_KICK_R);
			}
			return true;
		}
		if (slot == SLOT_GUARD_ON || slot == SLOT_GUARD_OFF) {
			if (pressed) {
				if (slot == SLOT_GUARD_ON && kicks(p)) {
					p.setAttached(GUARD, true);
				} else {
					p.removeAttached(GUARD);
				}
			}
			return true;
		}
		if (slot < SLOT_BASE || slot >= SLOT_BASE + ATTACKS) {
			return false;
		}
		if (!pressed) {
			return true;
		}
		int attack = slot - SLOT_BASE;
		if (!learned(p)) {
			// pendant l'épreuve de Zeff : seuls les coups de pied simples (clic gauche) ; les techniques viennent après
			p.sendSystemMessage(Component.translatable(minepiece.noah.quest.ZeffTrial.inProgress(p)
					? "message.minepiece.zeff.locked" : "message.minepiece.blackleg.not_learned"), true);
			return true;
		}
		if (!p.getMainHandItem().isEmpty()) {
			p.sendSystemMessage(Component.translatable("message.minepiece.blackleg.empty_hand"), true);
			return true;
		}
		if (BlackLegAttacks.active(p)) {
			return true;
		}
		long now = p.level().getGameTime();
		long left = cooldownEnd(p, attack) - now;
		if (left > 0) {
			p.sendSystemMessage(Component.translatable("message.minepiece.blackleg.cooldown",
					Component.translatable(name(attack)), (left + 19) / 20), true);
			return true;
		}
		BlackLegConfig cfg = BlackLegConfig.get();
		switch (attack) {
			case DIABLE -> {
				Long since = p.getAttached(DIABLE_SINCE);
				if (since != null && since > 0) {
					if (BlackLegAttacks.start(p, BlackLegMoves.DEACTIVATION, false)) {
						setDiable(p, -now);
						startCooldown(p, attack);
					}
				} else {
					if (!p.isCreative() && p.getFoodData().getFoodLevel() <= cfg.diableMinFood) {
						p.sendSystemMessage(Component.translatable("message.minepiece.blackleg.tired"), true);
						return true;
					}
					if (BlackLegAttacks.start(p, BlackLegMoves.ACTIVATION, false)) {
						setDiable(p, now);
						startCooldown(p, attack);
						p.sendSystemMessage(Component.translatable("ability.minepiece.blackleg.diable").append(" !"), true);
					}
				}
			}
			default -> {
				String move = attack == PREMIER ? BlackLegMoves.PREMIER : attack == EXTRA ? BlackLegMoves.EXTRA : BlackLegMoves.FLAMBAGE;
				if (BlackLegAttacks.start(p, move, diable(p))) {
					startCooldown(p, attack);
					p.sendSystemMessage(Component.translatable(name(attack)).append(" !"), true);
				}
			}
		}
		return true;
	}

	/** Clé de traduction du nom d'une attaque. */
	public static String name(int attack) {
		return switch (attack) {
			case PREMIER -> "ability.minepiece.blackleg.premier_hachis";
			case EXTRA -> "ability.minepiece.blackleg.extra_hachis";
			case FLAMBAGE -> "ability.minepiece.blackleg.flambage_shot";
			default -> "ability.minepiece.blackleg.diable";
		};
	}

	public static long cooldownEnd(ServerPlayer p, int attack) {
		long[] c = COOLDOWNS.get(p.getUUID());
		return c == null ? 0L : c[attack];
	}

	private static void startCooldown(ServerPlayer p, int attack) {
		int ticks = BlackLegConfig.get().cooldown(attack);
		COOLDOWNS.computeIfAbsent(p.getUUID(), id -> new long[ATTACKS])[attack] = p.level().getGameTime() + ticks;
		ServerPlayNetworking.send(p, new BlackLegFxPayload(BlackLegFxPayload.COOLDOWN, attack, 0, 0, 0, ticks, 0, 0));
	}

	/** Recharges du style remises à zéro (commandes, essais). */
	public static void resetCooldowns(ServerPlayer p) {
		COOLDOWNS.remove(p.getUUID());
		for (int i = 0; i < ATTACKS; i++) {
			ServerPlayNetworking.send(p, new BlackLegFxPayload(BlackLegFxPayload.COOLDOWN, i, 0, 0, 0, 0, 0, 0));
		}
	}

	/** Endurance du mode Diable : un peu de faim chaque tick ; trop faible, la jambe s'éteint. Fin de l'extinction. */
	private static void tick(MinecraftServer server) {
		if (!server.tickRateManager().runsNormally()) {
			return;
		}
		BlackLegConfig cfg = BlackLegConfig.get();
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			Long since = p.getAttached(DIABLE_SINCE);
			if (since == null || since == 0L) {
				continue;
			}
			long now = p.level().getGameTime();
			if (since < 0) {
				if (now + since > 20) {
					setDiable(p, 0L);     // extinction finie (le coup de talon est passé)
				}
				continue;
			}
			if (!learned(p) || p.isSpectator()) {
				setDiable(p, 0L);
				continue;
			}
			if (!p.isCreative()) {
				p.causeFoodExhaustion((float) cfg.diableExhaustionPerTick);
				if (p.getFoodData().getFoodLevel() < cfg.diableMinFood && !BlackLegAttacks.active(p)) {
					if (BlackLegAttacks.start(p, BlackLegMoves.DEACTIVATION, false)) {
						setDiable(p, -now);
						p.sendSystemMessage(Component.translatable("message.minepiece.blackleg.exhausted"), true);
					}
				}
			}
		}
	}

	private static void forget(ServerPlayer p) {
		BlackLegAttacks.cancel(p);
		setDiable(p, 0L);
		p.removeAttached(GUARD);
	}
}
