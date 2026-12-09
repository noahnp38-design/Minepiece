package minepiece.noah.client.quest;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.MinePiece;
import minepiece.noah.quest.QuestNet;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.input.KeyEvent;

/**
 * Côté client des quêtes : touche du journal (N par défaut, modifiable dans les contrôles), réception des dialogues et
 * des annonces, boutique du forgeron (ShopScreen), suivi à l'écran (QuestHud) et rendu de Rika et de Tetsu.
 */
public final class QuestClient {
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(MinePiece.id("story"));
	private static KeyMapping journal;

	private QuestClient() {}

	public static void init() {
		journal = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.minepiece.journal", InputConstants.KEY_N, CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (journal.consumeClick()) {
				if (client.player != null && client.gui.screen() == null) {
					client.gui.setScreen(new QuestJournalScreen());
				}
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(QuestNet.Dialogue.TYPE,
				(payload, context) -> context.client().gui.setScreen(new DialogueScreen(payload)));
		ClientPlayNetworking.registerGlobalReceiver(QuestNet.Notice.TYPE, (payload, context) -> QuestHud.notice(payload));
		ClientPlayNetworking.registerGlobalReceiver(QuestNet.ShopOpen.TYPE,
				(payload, context) -> context.client().gui.setScreen(new ShopScreen(payload)));
		ClientPlayNetworking.registerGlobalReceiver(QuestNet.ShopResult.TYPE, (payload, context) -> {
			if (context.client().gui.screen() instanceof ShopScreen shop) {
				shop.result(payload);
			}
		});
		QuestHud.init();
		RikaModel.register();
		ForgeronModel.register();
		ZeffModel.register();
		MaitreArmesModel.register();
	}

	static boolean matchesJournalKey(KeyEvent event) {
		return journal != null && journal.matches(event);
	}

	static String journalKeyName() {
		return journal == null ? "N" : journal.getTranslatedKeyMessage().getString();
	}
}
