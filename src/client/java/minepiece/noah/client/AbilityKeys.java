package minepiece.noah.client;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.MinePiece;
import minepiece.noah.ability.giraffe.GiraffeAbilities;
import minepiece.noah.network.UseAbilityPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;

/** Touches des 3 attaques de fruit du démon (Z / X / C par défaut, valables pour tous les fruits ; modifiables dans les contrôles). Le serveur décide de tout. */
public final class AbilityKeys {
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(MinePiece.id("abilities"));
	private static final KeyMapping[] KEYS = new KeyMapping[3];
	/** Etat précédent de chaque touche (pour détecter appui / relâchement). */
	private static final boolean[] DOWN = new boolean[3];
	/** Ushi Ushi no Mi : V = forme suivante (humain, hybride, girafe), B = retour à la forme humaine. */
	private static KeyMapping formNext;
	private static KeyMapping formHuman;
	/** V enfoncée (pour envoyer son relâchement). */
	private static boolean formDown;
	/** Page des techniques (fruits à 6 techniques, ex. Bara Bara no Mi) : R par défaut. */
	private static KeyMapping pageKey;
	private static int page;

	private AbilityKeys() {}

	public static void init() {
		KEYS[0] = register("key.minepiece.ability_1", InputConstants.KEY_Z);
		KEYS[1] = register("key.minepiece.ability_2", InputConstants.KEY_X);
		KEYS[2] = register("key.minepiece.ability_3", InputConstants.KEY_C);
		formNext = register("key.minepiece.form_next", InputConstants.KEY_V);
		formHuman = register("key.minepiece.form_human", InputConstants.KEY_B);
		pageKey = register("key.minepiece.ability_page", InputConstants.KEY_R);

		// Le serveur reçoit "pressé" et "relâché" : nécessaire pour les attaques maintenues (Fire Gun, charge de l'Entei).
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (client.player == null) {
				java.util.Arrays.fill(DOWN, false);
				return;
			}
			while (formNext.consumeClick()) {
				ClientPlayNetworking.send(new UseAbilityPayload(GiraffeAbilities.SLOT_CYCLE, true));
				formDown = true;
			}
			// Relâchement de V : sert aux techniques maintenues sur V (Dai Enkai : Entei du Mera Mera no Mi). Les autres
			// usages de V (changement de forme, 4e technique du Gura) ignorent les relâchements.
			if (formDown && !formNext.isDown()) {
				formDown = false;
				ClientPlayNetworking.send(new UseAbilityPayload(GiraffeAbilities.SLOT_CYCLE, false));
			}
			while (formHuman.consumeClick()) {
				ClientPlayNetworking.send(new UseAbilityPayload(GiraffeAbilities.SLOT_HUMAN, true));
			}
			minepiece.noah.data.DevilFruit fruit = client.player.getAttached(minepiece.noah.data.ModAttachments.FRUIT);
			int pages = fruit == null ? 1 : fruit.pages();
			while (pageKey.consumeClick()) {
				if (pages > 1) {
					page = (page + 1) % pages;
					client.player.sendOverlayMessage(net.minecraft.network.chat.Component.literal("§6Techniques : page " + (page + 1) + " / " + pages));
				}
			}
			if (page >= pages) {
				page = 0;
			}
			for (int slot = 0; slot < KEYS.length; slot++) {
				boolean tapped = false;
				while (KEYS[slot].consumeClick()) {
					tapped = true;
				}
				boolean down = KEYS[slot].isDown();
				if (tapped && !down && !DOWN[slot]) {
					// Appui très bref, relâché avant la fin du tick : on envoie quand même appui + relâche.
					ClientPlayNetworking.send(new UseAbilityPayload(wire(slot), true));
					ClientPlayNetworking.send(new UseAbilityPayload(wire(slot), false));
				} else if (down != DOWN[slot]) {
					DOWN[slot] = down;
					ClientPlayNetworking.send(new UseAbilityPayload(wire(slot), down));
				}
			}
		});
	}

	/** Numéro envoyé au serveur : page 2 -> slots 20, 21, 22 (voir ModNetworking.PAGE2_BASE). */
	private static int wire(int slot) {
		return page == 0 ? slot : minepiece.noah.network.ModNetworking.PAGE2_BASE + slot;
	}

	/** Page affichée (0 ou 1). */
	public static int page() {
		return page;
	}

	/** Nom de la touche de changement de page (pour la HUD). */
	public static String pageLabel() {
		return pageKey == null ? "?" : pageKey.getTranslatedKeyMessage().getString();
	}

	/** Nom de la touche actuellement assignee a une attaque (pour la HUD). */
	public static String label(int slot) {
		if (slot < 0 || slot >= KEYS.length || KEYS[slot] == null) {
			return "?";
		}
		return KEYS[slot].getTranslatedKeyMessage().getString();
	}

	/** Nom de la touche de changement de forme (pour la HUD). */
	public static String formLabel() {
		return formNext == null ? "?" : formNext.getTranslatedKeyMessage().getString();
	}

	private static KeyMapping register(String translationKey, int keyCode) {
		return KeyMappingHelper.registerKeyMapping(
				new KeyMapping(translationKey, keyCode, CATEGORY));
	}
}
