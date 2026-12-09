package minepiece.noah.ability.galaxy;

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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;

/**
 * Galaxy Style : style de combat à mains nues (Monkey D. Garp), appris avec un parchemin (GalaxyScrollItem).
 * Le joueur passe des techniques de son fruit à celles du style avec R (page côté client) ; sur la page du style, W / X / C / V
 * envoient les numéros SLOT_BASE + 0..3. Les attaques se lancent la main principale vide.
 * <ul>
 *   <li>W Galaxy Divide, X Blue Hole, C Infinitum Explosion : à venir ;</li>
 *   <li>V Galaxy Impact : GalaxyImpact.</li>
 * </ul>
 * Recharges propres au style (indépendantes de celles du fruit), envoyées au client du lanceur pour la barre.
 */
public final class GalaxyStyle {
	/** Numéros des touches W X C V sur la page du style (libres dans ModNetworking). */
	public static final int SLOT_BASE = 50;
	public static final int ATTACKS = 4;
	public static final int DIVIDE = 0, BLUE_HOLE = 1, INFINITUM = 2, IMPACT = 3;

	/** Style appris (parchemin lu). Sauvegardé, gardé à la mort, envoyé au joueur seul (sa barre d'attaques). */
	public static final AttachmentType<Boolean> LEARNED = AttachmentRegistry.<Boolean>create(
			MinePiece.id("galaxy_style"),
			builder -> builder
					.persistent(Codec.BOOL)
					.copyOnDeath()
					.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly())
	);

	/** Fin des recharges (temps de jeu du serveur) par joueur et par attaque. */
	private static final Map<UUID, long[]> COOLDOWNS = new HashMap<>();

	private GalaxyStyle() {}

	public static void init() {
		GalaxyConfig.load();
		GalaxySounds.init();
		PayloadTypeRegistry.clientboundPlay().register(GalaxyFxPayload.TYPE, GalaxyFxPayload.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(GalaxyImpact::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.getPlayer()));
		// le Galaxy Impact ne blesse jamais son lanceur en retombant
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
				!(entity instanceof ServerPlayer p && source.is(DamageTypeTags.IS_FALL) && GalaxyImpact.noFallDamage(p)));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer p) {
				GalaxyImpact.cancel(p);
			}
		});
		ServerLifecycleEvents.SERVER_STARTED.register(server -> GalaxyConfig.load());
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			GalaxyImpact.cleanupAll();
			COOLDOWNS.clear();
		});
	}

	public static boolean learned(ServerPlayer p) {
		return Boolean.TRUE.equals(p.getAttached(LEARNED));
	}

	/** Style appris : il remplace l'ancien style de combat du joueur (un seul à la fois, CombatStyles ; le fruit reste). */
	public static void learn(ServerPlayer p) {
		minepiece.noah.style.CombatStyles.set(p, minepiece.noah.data.CombatStyle.GALAXY);
	}

	/** Style oublié (un autre le remplace, CombatStyles) : Galaxy Impact en cours arrêté (gravité, caméra rendues). */
	public static void unlearn(ServerPlayer p) {
		GalaxyImpact.cancel(p);
		p.removeAttached(LEARNED);
	}

	/**
	 * Touche reçue du client. Renvoie false si ce numéro n'appartient pas au style (ModNetworking continue alors avec les
	 * touches du fruit).
	 */
	public static boolean key(ServerPlayer p, int slot, boolean pressed) {
		if (slot < SLOT_BASE || slot >= SLOT_BASE + ATTACKS) {
			return false;
		}
		if (!pressed) {
			return true;
		}
		int attack = slot - SLOT_BASE;
		if (!learned(p)) {
			p.sendSystemMessage(Component.translatable("message.minepiece.galaxy.not_learned"), true);
			return true;
		}
		if (!p.getMainHandItem().isEmpty()) {
			p.sendSystemMessage(Component.translatable("message.minepiece.galaxy.empty_hand"), true);
			return true;
		}
		if (GalaxyImpact.active(p)) {
			return true;
		}
		long now = p.level().getGameTime();
		long left = cooldownEnd(p, attack) - now;
		if (left > 0) {
			p.sendSystemMessage(Component.translatable("message.minepiece.galaxy.cooldown",
					Component.translatable(name(attack)), (left + 19) / 20), true);
			return true;
		}
		switch (attack) {
			case IMPACT -> {
				if (GalaxyImpact.start(p)) {
					startCooldown(p, attack);
					p.sendSystemMessage(Component.translatable(name(attack)).append(" !"), true);
				}
			}
			default -> p.sendSystemMessage(Component.translatable("message.minepiece.galaxy.soon",
					Component.translatable(name(attack))), true);
		}
		return true;
	}

	/** Clé de traduction du nom d'une attaque. */
	public static String name(int attack) {
		return switch (attack) {
			case DIVIDE -> "ability.minepiece.galaxy.divide";
			case BLUE_HOLE -> "ability.minepiece.galaxy.blue_hole";
			case INFINITUM -> "ability.minepiece.galaxy.infinitum";
			default -> "ability.minepiece.galaxy.impact";
		};
	}

	public static long cooldownEnd(ServerPlayer p, int attack) {
		long[] c = COOLDOWNS.get(p.getUUID());
		return c == null ? 0L : c[attack];
	}

	private static void startCooldown(ServerPlayer p, int attack) {
		int ticks = GalaxyConfig.get().cooldown(attack);
		COOLDOWNS.computeIfAbsent(p.getUUID(), id -> new long[ATTACKS])[attack] = p.level().getGameTime() + ticks;
		ServerPlayNetworking.send(p, GalaxyFxPayload.at(GalaxyFxPayload.COOLDOWN, attack, 0, 0, 0, ticks, 0));
	}

	/** Recharges du style remises à zéro (commandes, essais). */
	public static void resetCooldowns(ServerPlayer p) {
		COOLDOWNS.remove(p.getUUID());
		for (int i = 0; i < ATTACKS; i++) {
			ServerPlayNetworking.send(p, GalaxyFxPayload.at(GalaxyFxPayload.COOLDOWN, i, 0, 0, 0, 0, 0));
		}
	}

	private static void forget(ServerPlayer p) {
		GalaxyImpact.cancel(p);
	}
}
