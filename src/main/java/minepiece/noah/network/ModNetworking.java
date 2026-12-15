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
	/** Touches W / X / C / V quand la page 2 des techniques est affichée : slots 20, 21, 22, 23. */
	public static final int PAGE2_BASE = 20;
	/** Touche R quand le fruit n'a qu'une page : changer de kit (Soru Soru no Mi). */
	public static final int SLOT_PAGE = 42;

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
			if (minepiece.noah.ability.galaxy.GalaxyStyle.key(context.player(), slot, payload.pressed())) {
				return;   // Galaxy Style : page du style (touche R), W X C V = numéros 50..53
			}
			if (minepiece.noah.ability.blackleg.BlackLegStyle.key(context.player(), slot, payload.pressed())) {
				return;   // Jambe Noire : page du style (touche R), W X C V = numéros 60..63, garde 64 / 65
			}
			if (minepiece.noah.sword.SwordTechniques.key(context.player(), slot == GiraffeAbilities.SLOT_CYCLE ? 3 : slot, payload.pressed())) {
				return;   // épéiste : sabres équipés sortis (ou rangés sans fruit), W X C V = techniques de sabre
			}
			DevilFruit heldFruit = context.player().getAttached(ModAttachments.FRUIT);
			// Même schéma pour TOUS les fruits : W / X / C / V = techniques 1 à 4, B = transformation des Zoan,
			// R = page 2 (fruits à plus de 4 techniques, page gérée côté client) ou changement de kit (Soru).
			if (heldFruit == DevilFruit.SORU_SORU_NO_MI) {
				// Soru Soru no Mi : W / X / C / V = techniques du kit actif (Prometheus ou Zeus), R = changer de kit, B = rien ;
				// le relâchement de V arrête le laser de Soleil Ardent (touche maintenue)
				minepiece.noah.ability.soru.SoruAbilities.key(context.player(), slot == SLOT_PAGE ? GiraffeAbilities.SLOT_FORM_HUMAN : slot,
						payload.pressed());
			} else if (slot == SLOT_PAGE) {
				// R : la page est changée côté client, rien à faire ici pour les autres fruits.
			} else if (slot == GiraffeAbilities.SLOT_CYCLE && (heldFruit == DevilFruit.MERA_MERA_NO_MI || heldFruit == DevilFruit.GORO_GORO_NO_MI
					|| heldFruit == DevilFruit.YAMI_YAMI_NO_MI || heldFruit == DevilFruit.ZUSHI_ZUSHI_NO_MI
					|| heldFruit == DevilFruit.GOMU_GOMU_NO_MI)) {
				// Mera Mera no Mi : V = Dai Enkai : Entei ; Goro Goro no Mi : V = Raigo ; Yami Yami no Mi : V = Soleil Noir ; Zushi Zushi no Mi : V = Météorite.
				// Touche MAINTENUE (appui = charge, relâche = lancer)
				if (payload.pressed()) {
					FruitAbilities.use(context.player(), 3);
				} else {
					FruitAbilities.release(context.player(), 3);
				}
			} else if (slot == GiraffeAbilities.SLOT_CYCLE) {
				// V = 4e technique, pour tous les fruits qui en ont une.
				if (payload.pressed()) {
					FruitAbilities.use(context.player(), 3);
				}
			} else if (slot == GiraffeAbilities.SLOT_HUMAN && heldFruit == DevilFruit.OPE_OPE_NO_MI) {
				// Ope Ope no Mi : B = ROOM (appui : ouvrir / fermer ; maintenue : le dôme grandit ; relâchée : taille fixée)
				minepiece.noah.ability.ope.OpeAbilities.roomKey(context.player(), payload.pressed());
			} else if (slot == GiraffeAbilities.SLOT_HUMAN) {
				// B = forme suivante des Zoan (humain -> hybride -> bête -> humain). Sans Zoan : un ancien état de girafe est nettoyé.
				if (payload.pressed()) {
					if (heldFruit == DevilFruit.TORI_TORI_NO_MI_PHOENIX) {
						minepiece.noah.ability.phoenix.PhoenixAbilities.requestForm(context.player(), false);
					} else if (heldFruit == DevilFruit.GOMU_GOMU_NO_MI) {
						// Gomu Gomu no Mi : B = Gear suivant (base -> Second -> Third -> Fourth -> base)
						minepiece.noah.ability.gomu.GomuAbilities.cycleGear(context.player());
					} else if (heldFruit == DevilFruit.NEKO_NEKO_NO_MI) {
						// Neko Neko no Mi, modèle Léopard : humain -> hybride -> léopard -> humain
						minepiece.noah.ability.neko.NekoAbilities.requestForm(context.player());
					} else {
						GiraffeAbilities.requestForm(context.player(), heldFruit != DevilFruit.USHI_USHI_NO_MI);
					}
				}
			} else if (slot == GiraffeAbilities.SLOT_FORM_HUMAN) {
				// Ancienne touche N : plus utilisée.
			} else if (slot >= PAGE2_BASE && slot < PAGE2_BASE + 4) {
				// Page 2 des techniques (touche R) : W / X / C / V = techniques 5 à 8.
				int real = (heldFruit == null ? 4 : heldFruit.perPage()) + slot - PAGE2_BASE;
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
	 * Le style de combat n'est plus choisi dans le menu de création : un nouveau personnage n'en a aucun. Il en apprend un
	 * en jeu (parchemin, Zeff...), et un seul à la fois (minepiece.noah.style.CombatStyles).
	 */
	public static final CombatStyle DEFAULT_COMBAT_STYLE = CombatStyle.NONE;

	/** Factions proposées dans le menu de création. Chasseur de primes et Civil n'y sont pas (systèmes conservés ailleurs). */
	public static boolean isStartingFaction(Faction faction) {
		return faction == Faction.PIRATE || faction == Faction.MARINE || faction == Faction.REVOLUTIONARY;
	}
}
