package minepiece.noah.client.dial;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.MinePiece;
import minepiece.noah.client.dial.mixin.DialScreenAccess;
import minepiece.noah.client.dial.mixin.SpecialRenderersAccess;
import minepiece.noah.dial.AirBladeEntity;
import minepiece.noah.dial.DialBlocks;
import minepiece.noah.dial.DialGaugeTooltip;
import minepiece.noah.dial.DialGearMenu;
import minepiece.noah.dial.DialItem;
import minepiece.noah.dial.DialNet;
import minepiece.noah.dial.Dials;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.ClientTooltipComponentCallback;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.network.chat.Component;

/**
 * Dials, côté client :
 *  - rendu 3D du Dial (objet « minecraft:special », type minepiece:dial) : vrai modèle Blender + lueur selon la charge ;
 *  - deux emplacements de Dial (fenêtre DialGearScreen, bouton « Dials » de l'inventaire, commande /dial) et deux touches
 *    (Y et I par défaut, réglables dans Options > Commandes, catégorie « MinePiece - Dials ») : appui = utiliser,
 *    maintenir = posture d'absorption / jet de flammes, Maj + touche = seconde action (relâcher le choc, propulsion...) ;
 *  - effets 3D (DialFx), poses du corps (DialPose), petit HUD des deux emplacements (DialHud), lame d'air de l'Axe Dial,
 *    Lamp Dial posé, prise de vue du Vision Dial (VisionCapture) et album (VisionAlbumScreen).
 */
public final class DialClient implements ClientModInitializer {
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(MinePiece.id("dials"));
	public static final KeyMapping[] KEYS = new KeyMapping[2];
	private static final boolean[] DOWN = new boolean[2];

	@Override
	public void onInitializeClient() {
		Dials.clock = () -> {
			Minecraft mc = Minecraft.getInstance();
			return mc.level != null ? mc.level.getGameTime() : 0L;
		};
		// infobulle : courte par défaut, détaillée en maintenant Maj ; jauge dessinée par DialGaugeClientTooltip
		DialItem.details = () -> Minecraft.getInstance().hasShiftDown();
		ClientTooltipComponentCallback.EVENT.register(c -> c instanceof DialGaugeTooltip g ? new DialGaugeClientTooltip(g) : null);
		SpecialRenderersAccess.minepiece$idMapper().put(MinePiece.id("dial"), DialSpecialRenderer.Unbaked.MAP_CODEC);
		EntityRenderers.register(AirBladeEntity.TYPE, AirBladeRenderer::new);
		BlockEntityRendererRegistry.register(DialBlocks.LAMP_ENTITY, LampRenderer::new);
		MenuScreens.register(DialGearMenu.TYPE, DialGearScreen::new);

		KEYS[0] = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.minepiece.dial_1", InputConstants.KEY_Y, CATEGORY));
		KEYS[1] = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.minepiece.dial_2", InputConstants.KEY_I, CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			keys(mc);
			DialFx.tick(mc);
			VisionCapture.tick(mc);
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			DOWN[0] = DOWN[1] = false;
			DialFx.clear();
		});

		ClientPlayNetworking.registerGlobalReceiver(DialNet.FxPayload.TYPE, (payload, ctx) -> DialFx.event(payload));
		ClientPlayNetworking.registerGlobalReceiver(DialNet.DazzlePayload.TYPE, (payload, ctx) -> DialFx.dazzle(payload));
		ClientPlayNetworking.registerGlobalReceiver(DialNet.VisionPayload.TYPE, (payload, ctx) -> VisionCapture.request(payload.id()));
		ClientPlayNetworking.registerGlobalReceiver(DialNet.AlbumPayload.TYPE, (payload, ctx) ->
				ctx.client().gui.setScreen(new VisionAlbumScreen(payload.source())));

		LevelRenderEvents.COLLECT_SUBMITS.register(DialFx::render);
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, MinePiece.id("dial_hud"), DialHud::extract);

		// bouton « Dials » en haut de l'inventaire, à gauche du bouton « Sabres » (suit le livre de recettes)
		ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			if (!(screen instanceof InventoryScreen inv)) {
				return;
			}
			Button b = Button.builder(Component.translatable("gui.minepiece.dial.open"),
							btn -> ClientPlayNetworking.send(new DialNet.OpenMenuPayload()))
					.bounds(0, 0, 40, 14)
					.tooltip(Tooltip.create(Component.translatable("gui.minepiece.dial.open.tooltip")))
					.build();
			place(b, inv);
			Screens.getWidgets(screen).add(b);
			ScreenEvents.beforeExtract(screen).register((s, g, mx, my, delta) -> place(b, inv));
		});
	}

	private static void place(Button b, InventoryScreen inv) {
		DialScreenAccess a = (DialScreenAccess) inv;
		b.setX(a.minepiece$dialLeftPos() + 176 - 44 - 42);
		b.setY(a.minepiece$dialTopPos() - 14);
	}

	/** Touches des emplacements : un message à l'appui et un au relâchement (le serveur décide de tout). */
	private static void keys(Minecraft mc) {
		for (int i = 0; i < KEYS.length; i++) {
			boolean down = mc.player != null && mc.gui.screen() == null && KEYS[i].isDown();
			while (KEYS[i].consumeClick()) {
				// les clics sont lus par isDown ; on vide la file pour ne pas les rejouer
			}
			if (down != DOWN[i]) {
				DOWN[i] = down;
				if (mc.player != null && mc.getConnection() != null) {
					ClientPlayNetworking.send(new DialNet.KeyPayload(i, down));
				}
			}
		}
	}

	/** Nom de la touche d'un emplacement (HUD). */
	public static String keyLabel(int slot) {
		return KEYS[slot] == null ? "?" : KEYS[slot].getTranslatedKeyMessage().getString();
	}
}
