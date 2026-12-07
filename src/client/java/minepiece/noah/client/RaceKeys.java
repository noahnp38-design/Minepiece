package minepiece.noah.client;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.MinePiece;
import minepiece.noah.data.Race;
import minepiece.noah.data.RaceEffects;
import minepiece.noah.network.RacePowerPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;

/**
 * Touche de pouvoir de race (H par défaut, modifiable dans les contrôles).
 * Lunarien : allume / éteint la flamme dorsale (allumée = dégâts reçus -8 %, éteinte = vitesse +8 %).
 * Les autres races n'ont que des bonus passifs : la touche ne fait rien pour elles. Le serveur revérifie tout.
 */
public final class RaceKeys {
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(MinePiece.id("race"));
	private static KeyMapping flameKey;

	private RaceKeys() {}

	public static void init() {
		flameKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.minepiece.race_power", InputConstants.KEY_H, CATEGORY));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (flameKey.consumeClick()) {
				if (client.player != null && client.gui.screen() == null
						&& RaceEffects.race(client.player) == Race.LUNARIAN) {
					ClientPlayNetworking.send(new RacePowerPayload(RacePowerPayload.FLAME));
				}
			}
		});
	}

	/** Nom de la touche actuelle, par exemple "H" (affichée dans la fiche du joueur). */
	public static String keyName() {
		return flameKey == null ? "H" : flameKey.getTranslatedKeyMessage().getString();
	}
}
