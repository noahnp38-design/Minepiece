package minepiece.noah.client.sword;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.MinePiece;
import minepiece.noah.client.WadoHud;
import minepiece.noah.client.sword.mixin.ContainerScreenAccess;
import minepiece.noah.sword.SwordGearMenu;
import minepiece.noah.sword.SwordNet;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.network.chat.Component;

/**
 * Épéiste, côté client : ceinture / fourreaux / sabres dessinés sur les joueurs (SwordGearLayer), pose du dégainage
 * (SwordPose), fenêtre d'équipement (SwordGearScreen, bouton « Sabres » de l'inventaire), touche G pour dégainer ou
 * rengainer (réglable dans Options > Commandes, catégorie « MinePiece - Épéiste ») et HUD de la Wado Ichimonji.
 */
public final class SwordClient implements ClientModInitializer {
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(MinePiece.id("sword"));
	public static KeyMapping drawKey;

	@Override
	public void onInitializeClient() {
		ModelLayerRegistry.registerModelLayer(SwordGearLayer.BELT_LAYER, SwordBeltModel::createLayer);
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, entityRenderer, helper, context) -> {
			if (entityRenderer instanceof AvatarRenderer<?> avatarRenderer) {
				helper.register(new SwordGearLayer(avatarRenderer, context));
			}
		});
		MenuScreens.register(SwordGearMenu.TYPE, SwordGearScreen::new);

		drawKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.minepiece.sword_draw", InputConstants.KEY_G, CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (drawKey.consumeClick()) {
				if (mc.player != null) {
					ClientPlayNetworking.send(new SwordNet.ActionPayload(SwordNet.TOGGLE_DRAW));
				}
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> SwordView.Sway.clear());

		// bouton « Sabres » collé en haut à droite de l'inventaire (suit le livre de recettes)
		ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			if (!(screen instanceof InventoryScreen inv)) return;
			Button b = Button.builder(Component.translatable("gui.minepiece.sword.open"),
							btn -> ClientPlayNetworking.send(new SwordNet.ActionPayload(SwordNet.OPEN_MENU)))
					.bounds(0, 0, 44, 14)
					.tooltip(Tooltip.create(Component.translatable("gui.minepiece.sword.open.tooltip")))
					.build();
			place(b, inv);
			Screens.getWidgets(screen).add(b);
			ScreenEvents.beforeExtract(screen).register((s, g, mx, my, delta) -> place(b, inv));
		});

		WadoHud.init();
		// techniques d'épéiste : animations, effets, recharges, barre des techniques, cinématiques
		minepiece.noah.client.sword.tech.TechClient.init();
	}

	private static void place(Button b, InventoryScreen inv) {
		ContainerScreenAccess a = (ContainerScreenAccess) inv;
		b.setX(a.minepiece$leftPos() + 176 - 44);
		b.setY(a.minepiece$topPos() - 14);
	}
}
