package minepiece.noah.network;

import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.giraffe.GiraffeAbilities;
import minepiece.noah.data.CombatStyle;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.Faction;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerProfile;
import minepiece.noah.data.RaceEffects;
import minepiece.noah.data.Race;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

public final class ModNetworking {
	/** Touches W / X / V quand la page 2 des techniques est affichée : slots 20, 21, 22. */
	public static final int PAGE2_BASE = 20;

	private ModNetworking() {}

	public static void init() {
		// Les payloads doivent être enregistrés des deux côtés (cette classe est dans "main").
		PayloadTypeRegistry.clientboundPlay().register(OpenSelectionPayload.TYPE, OpenSelectionPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(SelectionPayload.TYPE, SelectionPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(UseAbilityPayload.TYPE, UseAbilityPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(WadoShakePayload.TYPE, WadoShakePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(KuroFxPayload.TYPE, KuroFxPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(GuraFxPayload.TYPE, GuraFxPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(GravityZonePayload.TYPE, GravityZonePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(FruitCooldownPayload.TYPE, FruitCooldownPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(PhoenixFxPayload.TYPE, PhoenixFxPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(PhoenixFlightPayload.TYPE, PhoenixFlightPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(FruitChestStartPayload.TYPE, FruitChestStartPayload.CODEC);
		minepiece.noah.chest.FruitChestSystem.init();
		PayloadTypeRegistry.clientboundPlay().register(CrewSyncPayload.TYPE, CrewSyncPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(CrewActionPayload.TYPE, CrewActionPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(CrewMessagePayload.TYPE, CrewMessagePayload.CODEC);
		minepiece.noah.crew.CrewManager.init();
		ServerPlayNetworking.registerGlobalReceiver(CrewActionPayload.TYPE,
				(payload, context) -> minepiece.noah.crew.CrewManager.handle(context.player(), payload));

		// À la connexion : si le joueur n'a pas encore de profil, on lui demande d'en choisir un.
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			ServerPlayer player = handler.getPlayer();
			if (player.hasAttached(ModAttachments.PROFILE)) {
				RaceEffects.apply(player);
			} else {
				ServerPlayNetworking.send(player, new OpenSelectionPayload());
			}
		});

		// Touche d'attaque : attaque du fruit du démon.
		// Le serveur vérifie tout (objet en main, fruit, recharge...).
		ServerPlayNetworking.registerGlobalReceiver(UseAbilityPayload.TYPE, (payload, context) -> {
			int slot = payload.slot();
			if (slot == GiraffeAbilities.SLOT_CYCLE && context.player().getAttached(ModAttachments.FRUIT) == DevilFruit.ISHI_ISHI_NO_MI) {
				// Ishi Ishi no Mi : V transforme en Titan de pierre / libère du titan (comme la 3e touche d'attaque)
				if (payload.pressed()) {
					FruitAbilities.use(context.player(), 2);
				}
			} else if (slot == GiraffeAbilities.SLOT_CYCLE && context.player().getAttached(ModAttachments.FRUIT) == DevilFruit.MERA_MERA_NO_MI) {
				// Mera Mera no Mi : V = Dai Enkai : Entei, touche MAINTENUE (appui = charge, relâche = lancer)
				if (payload.pressed()) {
					FruitAbilities.use(context.player(), 3);
				} else {
					FruitAbilities.release(context.player(), 3);
				}
			} else if (slot == GiraffeAbilities.SLOT_CYCLE && (context.player().getAttached(ModAttachments.FRUIT) == DevilFruit.GURA_GURA_NO_MI
					|| context.player().getAttached(ModAttachments.FRUIT) == DevilFruit.MOKU_MOKU_NO_MI
					|| context.player().getAttached(ModAttachments.FRUIT) == DevilFruit.YAMI_YAMI_NO_MI)) {
				// Gura Gura, Moku Moku et Yami Yami no Mi : V = 4e technique (Kaishin : Tsunami, White Out, Black World)
				if (payload.pressed()) {
					FruitAbilities.use(context.player(), 3);
				}
			} else if ((slot == GiraffeAbilities.SLOT_CYCLE || slot == GiraffeAbilities.SLOT_HUMAN)
					&& context.player().getAttached(ModAttachments.FRUIT) == DevilFruit.TORI_TORI_NO_MI_PHOENIX) {
				// Tori Tori no Mi, modèle Phénix : V = forme suivante (humain, hybride, phénix), B = forme humaine
				if (payload.pressed()) {
					minepiece.noah.ability.phoenix.PhoenixAbilities.requestForm(context.player(), slot == GiraffeAbilities.SLOT_HUMAN);
				}
			} else if (slot == GiraffeAbilities.SLOT_CYCLE || slot == GiraffeAbilities.SLOT_HUMAN) {
				// Touches V / B : changement de forme du Ushi Ushi no Mi (le serveur revérifie tout).
				if (payload.pressed()) {
					GiraffeAbilities.requestForm(context.player(), slot == GiraffeAbilities.SLOT_HUMAN);
				}
			} else if (slot >= PAGE2_BASE && slot < PAGE2_BASE + DevilFruit.ABILITY_COUNT) {
				// Page 2 des techniques (Bara Bara no Mi) : techniques 4 à 6.
				int real = DevilFruit.ABILITY_COUNT + slot - PAGE2_BASE;
				if (payload.pressed()) {
					FruitAbilities.use(context.player(), real);
				} else {
					FruitAbilities.release(context.player(), real);
				}
			} else if (slot >= DevilFruit.ABILITY_COUNT) {
				// Touches Z / X / C (slots 3..5) : attaques du Suke Suke no Mi.
				if (payload.pressed() && slot < 2 * DevilFruit.ABILITY_COUNT) {
					FruitAbilities.useAlt(context.player(), slot - DevilFruit.ABILITY_COUNT);
				}
			} else if (payload.pressed()) {
				FruitAbilities.use(context.player(), slot);
			} else {
				FruitAbilities.release(context.player(), slot);
			}
		});

		// Réception du choix du menu de création : on valide TOUT côté serveur (ne jamais faire confiance au client).
		ServerPlayNetworking.registerGlobalReceiver(SelectionPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (player.hasAttached(ModAttachments.PROFILE)) {
				return; // choix déjà enregistré : les validations suivantes (double clic, client modifié) sont ignorées
			}

			Race race = Race.byId(payload.race());
			Faction faction = Faction.byId(payload.faction());
			if (race == null || !isStartingFaction(faction)) {
				// paquet invalide (index inconnu, faction non proposée au départ) : rien n'est enregistré, on redemande
				ServerPlayNetworking.send(player, new OpenSelectionPayload());
				return;
			}

			player.setAttached(ModAttachments.PROFILE, new PlayerProfile(race, faction, DEFAULT_COMBAT_STYLE));
			minepiece.noah.haki.HakiData.lockStarting(player);   // nouveau personnage : ni Armement ni Observation au départ
			RaceEffects.apply(player);
			minepiece.noah.crew.CrewManager.sync(player);
			player.sendSystemMessage(Component.literal(
					"Bienvenue à Grand Line ! " + race.displayName() + " / " + faction.displayName()));
		});
	}

	/**
	 * Le style de combat n'est plus choisi dans le menu de création (il est géré ailleurs) ; le profil en exige un,
	 * on enregistre donc cette valeur par défaut.
	 */
	public static final CombatStyle DEFAULT_COMBAT_STYLE = CombatStyle.SWORDSMAN;

	/** Factions proposées dans le menu de création. Chasseur de primes et Civil n'y sont pas (systèmes conservés ailleurs). */
	public static boolean isStartingFaction(Faction faction) {
		return faction == Faction.PIRATE || faction == Faction.MARINE || faction == Faction.REVOLUTIONARY;
	}
}
