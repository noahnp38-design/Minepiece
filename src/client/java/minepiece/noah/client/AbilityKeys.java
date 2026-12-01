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
	/** V = 4e technique (tous les fruits) ; B = forme suivante des Zoan (Phénix, Ushi Ushi no Mi). */
	private static KeyMapping formNext;
	private static KeyMapping formHuman;
	/** V enfoncée (pour envoyer son relâchement) et numéro envoyé à l'appui. */
	private static boolean formDown;
	private static int formWire = GiraffeAbilities.SLOT_CYCLE;
	/** R : page 2 des techniques (fruits à plus de 4 techniques) ou changement de kit (Soru). */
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
			minepiece.noah.data.DevilFruit fruit = client.player.getAttached(minepiece.noah.data.ModAttachments.FRUIT);
			int pages = fruit == null ? 1 : fruit.pages();
			while (pageKey.consumeClick()) {
				if (pages > 1) {
					page = (page + 1) % pages;
					client.player.sendOverlayMessage(net.minecraft.network.chat.Component.literal("§6Techniques : page " + (page + 1) + " / " + pages));
				} else {
					// une seule page : R sert au changement de kit (Soru Soru no Mi), le serveur ignore pour les autres fruits
					ClientPlayNetworking.send(new UseAbilityPayload(minepiece.noah.network.ModNetworking.SLOT_PAGE, true));
				}
			}
			if (page >= pages) {
				page = 0;
			}
			// V = 4e technique de la page (page 2 : slot 23). Le relâchement sert aux techniques maintenues (Entei, Raigo).
			while (formNext.consumeClick()) {
				formWire = page == 0 ? GiraffeAbilities.SLOT_CYCLE : minepiece.noah.network.ModNetworking.PAGE2_BASE + 3;
				ClientPlayNetworking.send(new UseAbilityPayload(formWire, true));
				formDown = true;
			}
			if (formDown && !formNext.isDown()) {
				formDown = false;
				ClientPlayNetworking.send(new UseAbilityPayload(formWire, false));
			}
			// B = transformation des Zoan (forme suivante)
			while (formHuman.consumeClick()) {
				ClientPlayNetworking.send(new UseAbilityPayload(GiraffeAbilities.SLOT_HUMAN, true));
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

	/** Nom de la touche B (forme humaine de l'Ushi, forme suivante du Phénix). */
	public static String formHumanLabel() {
		return formHuman == null ? "?" : formHuman.getTranslatedKeyMessage().getString();
	}

	private static KeyMapping register(String translationKey, int keyCode) {
		return KeyMappingHelper.registerKeyMapping(
				new KeyMapping(translationKey, keyCode, CATEGORY));
	}
}
