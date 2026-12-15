package minepiece.noah.ability;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.ability.mera.MeraAbilities;
import minepiece.noah.ability.bomu.BomuAbilities;
import minepiece.noah.ability.supa.SupaAbilities;
import minepiece.noah.ability.giraffe.GiraffeAbilities;
import minepiece.noah.ability.suke.SukeAbilities;
import minepiece.noah.network.FruitCooldownPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Gère les pouvoirs des fruits du démon : effets passifs, attaques et temps de recharge. */
public final class FruitAbilities {
	/**
	 * Fin de recharge (en game time) de chaque attaque, par joueur. Non sauvegardé : repart à zéro au redémarrage.
	 * Volontairement conservé à la déconnexion : sinon se reconnecter remettrait les recharges à zéro.
	 */
	private static final Map<UUID, long[]> COOLDOWNS = new HashMap<>();

	private FruitAbilities() {}

	public static void init() {
		DemonCurse.init();
		SukeAbilities.init();
		BomuAbilities.init();
		SupaAbilities.init();
		GiraffeAbilities.init();
		minepiece.noah.ability.neko.NekoAbilities.init();
		LogiaProtection.init();
		MeraAbilities.init();
		minepiece.noah.ability.zushi.ZushiAbilities.init();
		minepiece.noah.ability.goro.GoroAbilities.init();
		minepiece.noah.ability.ishi.IshiAbilities.init();
		minepiece.noah.ability.bara.BaraAbilities.init();
		minepiece.noah.ability.gura.GuraAbilities.init();
		minepiece.noah.ability.phoenix.PhoenixAbilities.init();
		minepiece.noah.ability.moku.MokuAbilities.init();
		minepiece.noah.ability.yami.YamiAbilities.init();
		minepiece.noah.ability.mochi.MochiAbilities.init();
		minepiece.noah.ability.soru.SoruAbilities.init();
		minepiece.noah.ability.doku.DokuAbilities.init();
		minepiece.noah.ability.buki.BukiAbilities.init();
		minepiece.noah.ability.gomu.GomuAbilities.init();
		minepiece.noah.ability.gomu.gear5.Gear5.init();   // Gear 5 (éveil secret du Gomu Gomu no Mi)
		minepiece.noah.ability.hie.HieAbilities.init();
		minepiece.noah.ability.magu.MaguAbilities.init();   // Magu Magu no Mi : tick, passif, déconnexion et mort gérés chez lui
		minepiece.noah.ability.ope.OpeAbilities.init();     // Ope Ope no Mi : ROOM (B), tick, déconnexion et mort gérés chez lui
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			DemonCurse.tick(server);
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (DemonCurse.isSuppressed(player)) {
					continue;     // pouvoirs passifs aussi scellés par la Malédiction du Démon
				}
				DevilFruit fruit = player.getAttached(ModAttachments.FRUIT);
				if (fruit == DevilFruit.HIE_HIE_NO_MI && player.level() instanceof ServerLevel level) {
					minepiece.noah.ability.hie.HieAbilities.tickPassive(player, level);
				} else if (fruit == DevilFruit.MERA_MERA_NO_MI) {
					MeraAbilities.tickPassive(player);
				} else if (fruit == DevilFruit.MOKU_MOKU_NO_MI) {
					minepiece.noah.ability.moku.MokuAbilities.tickPassive(player);
				} else if (fruit == DevilFruit.YAMI_YAMI_NO_MI) {
					minepiece.noah.ability.yami.YamiAbilities.tickPassive(player);
				}
			}
			MeraAbilities.tick(server);
			// Une fois par seconde : le serveur renvoie le temps de recharge restant, pour que l'affichage (en bas à gauche)
			// reste toujours exact même si le serveur ralentit (le client compte en temps réel, le serveur en ticks).
			if (server.getTickCount() % 20 == 0) {
				for (ServerPlayer player : server.getPlayerList().getPlayers()) {
					resync(player);
				}
			}
		});

		// A la connexion : le client reçoit les recharges en cours (affichage).
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			ServerPlayer player = handler.getPlayer();
			long[] ready = COOLDOWNS.get(player.getUUID());
			DevilFruit fruit = player.getAttached(ModAttachments.FRUIT);
			if (ready == null || fruit == null) {
				return;
			}
			long now = player.level().getGameTime();
			for (int slot = 0; slot < fruit.abilityCount(); slot++) {
				if (ready[slot] > now) {
					ServerPlayNetworking.send(player, new FruitCooldownPayload(slot, (int) (ready[slot] - now), fruit.cooldownTicks(slot)));
				}
			}
		});

		// Hie Hie no Mi : le terrain gelé est remis en place avant la sauvegarde (HieAbilities.init, SERVER_STOPPING)
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			MeraAbilities.forget(handler.getPlayer().getUUID());
			minepiece.noah.ability.hie.HieAbilities.forget(handler.getPlayer());
			minepiece.noah.ability.zushi.ZushiAbilities.forget(handler.getPlayer().getUUID(), handler.getPlayer());
			minepiece.noah.ability.goro.GoroAbilities.forget(handler.getPlayer().getUUID(), handler.getPlayer());
			minepiece.noah.ability.ishi.IshiAbilities.forget(handler.getPlayer().getUUID(), handler.getPlayer());
			minepiece.noah.ability.bara.BaraAbilities.forget(handler.getPlayer());
			minepiece.noah.ability.gura.GuraAbilities.forget(handler.getPlayer());
			minepiece.noah.ability.moku.MokuAbilities.forget(handler.getPlayer());
			minepiece.noah.ability.yami.YamiAbilities.disconnect(handler.getPlayer());
			minepiece.noah.ability.mochi.MochiAbilities.forget(handler.getPlayer());
			minepiece.noah.ability.soru.SoruAbilities.forget(handler.getPlayer());
			minepiece.noah.ability.doku.DokuAbilities.forget(handler.getPlayer());
			minepiece.noah.ability.buki.BukiAbilities.forget(handler.getPlayer());
			minepiece.noah.ability.gomu.GomuAbilities.forget(handler.getPlayer());
		});
	}

	/** Renvoie au client les recharges en cours (affichage). */
	private static void resync(ServerPlayer player) {
		long[] ready = COOLDOWNS.get(player.getUUID());
		DevilFruit fruit = player.getAttached(ModAttachments.FRUIT);
		if (ready == null || fruit == null) {
			return;
		}
		long now = player.level().getGameTime();
		for (int slot = 0; slot < fruit.abilityCount(); slot++) {
			if (ready[slot] > now) {
				ServerPlayNetworking.send(player, new FruitCooldownPayload(slot, (int) (ready[slot] - now), fruit.cooldownTicks(slot)));
			}
		}
	}

	/** Remet à zéro les recharges de toutes les attaques du fruit du joueur, affichage compris. */
	public static void resetCooldowns(ServerPlayer player) {
		long[] ready = COOLDOWNS.get(player.getUUID());
		if (ready != null) {
			java.util.Arrays.fill(ready, 0L);
		}
		for (int slot = 0; slot < DevilFruit.MAX_ABILITIES; slot++) {
			ServerPlayNetworking.send(player, new FruitCooldownPayload(slot, 0, 1));
		}
		minepiece.noah.ability.gomu.GomuAbilities.resetGearCooldown(player);   // Gear Second rechargé aussi
	}

	/** Appelé quand le client demande de lancer l'attaque n° slot (0, 1 ou 2). Tout est revérifié ici. */
	public static void use(ServerPlayer player, int slot) {
		DevilFruit fruit = player.getAttached(ModAttachments.FRUIT);
		if (fruit == null || slot < 0 || slot >= fruit.abilityCount()) {
			return;
		}
		if (!player.isAlive() || player.isSpectator() || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		if (minepiece.noah.ability.goro.GoroAbilities.isKo(player.getUUID())) {
			return;   // KO (Défibrillateur) : aucune attaque
		}
		if (DemonCurse.isSuppressed(player)) {
			player.sendSystemMessage(Component.literal(minepiece.noah.ability.yami.YamiSeal.isSealed(player.getUUID())
					? "§5Ton fruit est scellé par les ténèbres : encore " + minepiece.noah.ability.yami.YamiSeal.secondsLeft(player) + " s"
					: "Malédiction du Démon : ton fruit est scellé sous l'eau."), true);
			return;
		}

		if (fruit == DevilFruit.GOMU_GOMU_NO_MI && minepiece.noah.ability.gomu.gear5.Gear5.ownsAbilities(player)) {
			// Gear 5 : W X C V = Gigant, Kaminari, Dawn Gatling, Bajrang Gun (recharges propres au Gear 5)
			minepiece.noah.ability.gomu.gear5.Gear5Abilities.press(player, slot);
			return;
		}
		long now = level.getGameTime();
		long[] ready = COOLDOWNS.computeIfAbsent(player.getUUID(), id -> new long[DevilFruit.MAX_ABILITIES]);
		if (now < ready[slot]) {
			long seconds = (ready[slot] - now + 19) / 20;
			player.sendSystemMessage(Component.literal(abilityName(player, fruit, slot) + " : encore " + seconds + " s"), true);
			return;
		}

		boolean cast = switch (fruit) {
			case HIE_HIE_NO_MI -> minepiece.noah.ability.hie.HieAbilities.cast(player, level, slot);
			case MERA_MERA_NO_MI -> MeraAbilities.start(player, level, slot);
			case SUKE_SUKE_NO_MI -> SukeAbilities.cast(player, level, slot);
			case BOMU_BOMU_NO_MI -> BomuAbilities.cast(player, level, slot);
			case SUPA_SUPA_NO_MI -> SupaAbilities.cast(player, level, slot);
			case USHI_USHI_NO_MI -> GiraffeAbilities.cast(player, level, slot);
			case ZUSHI_ZUSHI_NO_MI -> minepiece.noah.ability.zushi.ZushiAbilities.cast(player, level, slot);
			case GORO_GORO_NO_MI -> minepiece.noah.ability.goro.GoroAbilities.cast(player, level, slot);
			case ISHI_ISHI_NO_MI -> minepiece.noah.ability.ishi.IshiAbilities.cast(player, level, slot);
			case BARA_BARA_NO_MI -> minepiece.noah.ability.bara.BaraAbilities.cast(player, level, slot);
			case GURA_GURA_NO_MI -> minepiece.noah.ability.gura.GuraAbilities.cast(player, level, slot);
			case TORI_TORI_NO_MI_PHOENIX -> minepiece.noah.ability.phoenix.PhoenixAbilities.cast(player, level, slot);
			case MOKU_MOKU_NO_MI -> minepiece.noah.ability.moku.MokuAbilities.cast(player, level, slot);
			case YAMI_YAMI_NO_MI -> minepiece.noah.ability.yami.YamiAbilities.cast(player, level, slot);
			case MOCHI_MOCHI_NO_MI -> minepiece.noah.ability.mochi.MochiAbilities.cast(player, level, slot);
			case SORU_SORU_NO_MI -> minepiece.noah.ability.soru.SoruAbilities.cast(player, level, slot);
			case DOKU_DOKU_NO_MI -> minepiece.noah.ability.doku.DokuAbilities.cast(player, level, slot);
			case BUKI_BUKI_NO_MI -> minepiece.noah.ability.buki.BukiAbilities.cast(player, level, slot);
			case GOMU_GOMU_NO_MI -> minepiece.noah.ability.gomu.GomuAbilities.cast(player, level, slot);
			case MAGU_MAGU_NO_MI -> minepiece.noah.ability.magu.MaguAbilities.cast(player, level, slot);
			case NEKO_NEKO_NO_MI -> minepiece.noah.ability.neko.NekoAbilities.cast(player, level, slot);
			case OPE_OPE_NO_MI -> minepiece.noah.ability.ope.OpeAbilities.cast(player, level, slot);
		};
		if (cast) {
			// Les attaques maintenues du Mera Mera no Mi lancent elles-mêmes leur recharge quand elles se terminent.
			// Idem pour le Pheasant Beak (recharge à l'envol) et l'Ice Age du Hie Hie no Mi (recharge au départ de l'onde).
			boolean holdAttack = fruit == DevilFruit.MERA_MERA_NO_MI
					|| (fruit == DevilFruit.HIE_HIE_NO_MI && minepiece.noah.ability.hie.HieAbilities.delayedCooldown(slot))
					|| (fruit == DevilFruit.ZUSHI_ZUSHI_NO_MI && minepiece.noah.ability.zushi.ZushiAbilities.delayedCooldown(slot))
					|| (fruit == DevilFruit.GORO_GORO_NO_MI && minepiece.noah.ability.goro.GoroAbilities.delayedCooldown(slot))
					|| (fruit == DevilFruit.ISHI_ISHI_NO_MI && minepiece.noah.ability.ishi.IshiAbilities.delayedCooldown(slot))
					|| (fruit == DevilFruit.BARA_BARA_NO_MI && minepiece.noah.ability.bara.BaraAbilities.delayedCooldown(slot))
					|| (fruit == DevilFruit.TORI_TORI_NO_MI_PHOENIX && minepiece.noah.ability.phoenix.PhoenixAbilities.delayedCooldown(slot))
					|| (fruit == DevilFruit.MOKU_MOKU_NO_MI && minepiece.noah.ability.moku.MokuAbilities.delayedCooldown(slot))
					|| (fruit == DevilFruit.YAMI_YAMI_NO_MI && minepiece.noah.ability.yami.YamiAbilities.delayedCooldown(slot))
					|| (fruit == DevilFruit.SUKE_SUKE_NO_MI && SukeAbilities.delayedCooldown(slot))
					|| (fruit == DevilFruit.BOMU_BOMU_NO_MI && BomuAbilities.delayedCooldown(slot))
					|| (fruit == DevilFruit.SUPA_SUPA_NO_MI && SupaAbilities.delayedCooldown(slot))
					|| (fruit == DevilFruit.SORU_SORU_NO_MI && minepiece.noah.ability.soru.SoruAbilities.delayedCooldown(slot))
					|| (fruit == DevilFruit.DOKU_DOKU_NO_MI && minepiece.noah.ability.doku.DokuAbilities.delayedCooldown(slot))
					|| (fruit == DevilFruit.BUKI_BUKI_NO_MI && minepiece.noah.ability.buki.BukiAbilities.delayedCooldown(slot))
					|| (fruit == DevilFruit.GOMU_GOMU_NO_MI && minepiece.noah.ability.gomu.GomuAbilities.delayedCooldown(slot))
					|| (fruit == DevilFruit.MAGU_MAGU_NO_MI && minepiece.noah.ability.magu.MaguAbilities.delayedCooldown(slot))
					|| (fruit == DevilFruit.OPE_OPE_NO_MI && minepiece.noah.ability.ope.OpeAbilities.delayedCooldown(slot));
			if (!holdAttack) {
				ready[slot] = now + fruit.cooldownTicks(slot);
				ServerPlayNetworking.send(player, new FruitCooldownPayload(slot, fruit.cooldownTicks(slot), fruit.cooldownTicks(slot)));
			}
			player.sendSystemMessage(Component.literal(abilityName(player, fruit, slot) + " !"), true);
		}
	}

	/** Touches Z / X / C : attaques du Suke Suke no Mi (ignorées pour les autres fruits, qui gardent R / G / V). */
	public static void useAlt(ServerPlayer player, int slot) {
		if (player.getAttached(ModAttachments.FRUIT) == DevilFruit.SUKE_SUKE_NO_MI) {
			use(player, slot);
		}
	}

	/** Touche relâchée (attaques maintenues : Fire Gun, charge de l'Entei). */
	public static void release(ServerPlayer player, int slot) {
		if (DemonCurse.isSuppressed(player)) {
			return;
		}
		DevilFruit fruit = player.getAttached(ModAttachments.FRUIT);
		if (fruit == DevilFruit.MERA_MERA_NO_MI) {
			MeraAbilities.release(player, slot);
		} else if (fruit == DevilFruit.HIE_HIE_NO_MI) {
			minepiece.noah.ability.hie.HieAbilities.release(player, slot);
		} else if (fruit == DevilFruit.ZUSHI_ZUSHI_NO_MI) {
			minepiece.noah.ability.zushi.ZushiAbilities.release(player, slot);
		} else if (fruit == DevilFruit.GORO_GORO_NO_MI) {
			minepiece.noah.ability.goro.GoroAbilities.release(player, slot);
		} else if (fruit == DevilFruit.YAMI_YAMI_NO_MI) {
			minepiece.noah.ability.yami.YamiAbilities.release(player, slot);   // Black Hole (X, maintenu)
		} else if (fruit == DevilFruit.DOKU_DOKU_NO_MI) {
			minepiece.noah.ability.doku.DokuAbilities.release(player, slot);   // Hydra (C, maintenue)
		} else if (fruit == DevilFruit.BUKI_BUKI_NO_MI) {
			minepiece.noah.ability.buki.BukiAbilities.release(player, slot);   // Gatling Girl (X, maintenue)
		} else if (fruit == DevilFruit.GOMU_GOMU_NO_MI && minepiece.noah.ability.gomu.gear5.Gear5.ownsAbilities(player)) {
			minepiece.noah.ability.gomu.gear5.Gear5Abilities.release(player, slot);   // Kaminari, Dawn Gatling, Bajrang Gun (maintenus)
		} else if (fruit == DevilFruit.GOMU_GOMU_NO_MI) {
			minepiece.noah.ability.gomu.GomuAbilities.release(player, slot);   // Gatling (X, maintenue)
		} else if (fruit == DevilFruit.OPE_OPE_NO_MI) {
			minepiece.noah.ability.ope.OpeAbilities.release(player, slot);   // Takt (X, maintenu)
		}
	}

	/** Coupe proprement toutes les capacités en cours d'un joueur (sans toucher à son fruit ni à ses recharges). */
	public static void cancelActive(ServerPlayer player) {
		MeraAbilities.forget(player.getUUID());
		minepiece.noah.ability.hie.HieAbilities.forget(player);
		SukeAbilities.cancel(player);
		BomuAbilities.cancel(player);
		SupaAbilities.cancel(player);
		GiraffeAbilities.cancel(player);
		minepiece.noah.ability.zushi.ZushiAbilities.forget(player.getUUID(), player);
		minepiece.noah.ability.goro.GoroAbilities.forget(player.getUUID(), player);
		minepiece.noah.ability.ishi.IshiAbilities.forget(player.getUUID(), player);
		minepiece.noah.ability.bara.BaraAbilities.forget(player);
		minepiece.noah.ability.phoenix.PhoenixAbilities.cancel(player);
		minepiece.noah.ability.moku.MokuAbilities.forget(player);
		minepiece.noah.ability.yami.YamiAbilities.forget(player);
		minepiece.noah.ability.mochi.MochiAbilities.forget(player);
		minepiece.noah.ability.soru.SoruAbilities.forget(player);
		minepiece.noah.ability.doku.DokuAbilities.forget(player);
		minepiece.noah.ability.buki.BukiAbilities.forget(player);
		minepiece.noah.ability.gomu.GomuAbilities.forget(player);
		minepiece.noah.ability.magu.MaguAbilities.forget(player);
		minepiece.noah.ability.neko.NekoAttacks.cancel(player);
		minepiece.noah.ability.ope.OpeAbilities.forget(player);
	}

	/** Nom affiché d'une technique (Gomu Gomu no Mi : le nom change avec le Gear). */
	private static String abilityName(ServerPlayer player, DevilFruit fruit, int slot) {
		return fruit == DevilFruit.GOMU_GOMU_NO_MI ? minepiece.noah.ability.gomu.GomuAbilities.name(player, slot) : fruit.abilityName(slot);
	}

	/** Ticks avant que l'attaque n° slot soit de nouveau prête (0 : prête). */
	public static int remainingCooldown(ServerPlayer player, int slot) {
		long[] ready = COOLDOWNS.get(player.getUUID());
		return ready == null || slot < 0 || slot >= ready.length ? 0 : (int) Math.max(0, ready[slot] - player.level().getGameTime());
	}

	/** Lance la recharge d'une attaque (pour les attaques qui se terminent plus tard que l'appui). */
	public static void startCooldown(ServerPlayer player, int slot, int ticks) {
		long[] ready = COOLDOWNS.computeIfAbsent(player.getUUID(), id -> new long[DevilFruit.MAX_ABILITIES]);
		ready[slot] = player.level().getGameTime() + ticks;
		ServerPlayNetworking.send(player, new FruitCooldownPayload(slot, ticks, ticks));
	}
}
