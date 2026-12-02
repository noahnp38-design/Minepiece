package minepiece.noah.test;

import java.util.concurrent.atomic.AtomicReference;

import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.HakiData;
import minepiece.noah.item.ModItems;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Sabres refaits sous Blockbench (tools/MakeSwordModels.java) : Wado Ichimonji, Shisui, Sandai Kitetsu, Enma, Ame no
 * Habakiri, Yakuza Kasen, Shigure, Kiribachi, Kikoku, Funkfreed, Gryphon, Yubashiri, Yoru et le bisento de Barbe Blanche (aussi
 * tenu par Barbe Blanche lui-même et par un porte-armure : modèle d'objet en 3e personne).
 * Jeu en français, tenus en 3e personne (face, trois-quarts, profil, dos, coup) et en
 * 1re personne, inventaire ouvert avec l'infobulle de chaque arme (une par emplacement de la barre d'action), Haki de
 * l'Armement et imprégnation des Rois.
 *   captures : build/run/clientGameTest/screenshots, préfixe ns_
 */
public class NewSwordsVisualTest implements FabricClientGameTest {
	private static final Item[] ALL_SWORDS = {ModItems.WADO_ICHIMONJI, ModItems.SHISUI, ModItems.SANDAI_KITETSU, ModItems.YUBASHIRI, ModItems.YORU,
			ModItems.ENMA, ModItems.AME_NO_HABAKIRI, ModItems.YAKUZA_KASEN, ModItems.SHIGURE, ModItems.KIRIBACHI,
			ModItems.KIKOKU, ModItems.FUNKFREED, ModItems.BISENTO, ModItems.GRYPHON, ModItems.MOGURA, ModItems.CLOUD_SWORD};
	private static final String[] ALL_NAMES = {"wado", "shisui", "kitetsu", "yubashiri", "yoru", "enma", "ame", "kasen", "shigure", "kiribachi", "kikoku", "funkfreed",
			"bisento", "gryphon", "mogura", "cloud"};
	/** NS_ONLY (ex. "enma") : seulement ces sabres ; tous par défaut. */
	private static final java.util.List<String> ONLY = java.util.Arrays.asList(System.getenv().getOrDefault("NS_ONLY", String.join(",", ALL_NAMES)).split(","));
	private static final Item[] SWORDS = java.util.stream.IntStream.range(0, ALL_NAMES.length).filter(i -> ONLY.contains(ALL_NAMES[i]))
			.mapToObj(i -> ALL_SWORDS[i]).toArray(Item[]::new);
	private static final String[] NAMES = java.util.Arrays.stream(ALL_NAMES).filter(ONLY::contains).toArray(String[]::new);

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ctx.runOnClient(mc -> {
			mc.options.languageCode = "fr_fr";
			mc.getLanguageManager().setSelected("fr_fr");
			mc.reloadResourcePacks();
		});
		ctx.waitTicks(40);
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("kill @e[type=minecraft:villager]");   // personne dans le champ des prises de vue
			// Haki éveillé (sinon l'Armement et les Rois sont coupés aussitôt : HakiManager)
			server.runCommand("haki set @p armement 3");
			server.runCommand("haki set @p rois 1");
			server.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 5");
			ctx.waitTicks(20);
			ctx.setScreen(() -> null);
			ctx.getInput().resizeWindow(1600, 900);
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().get(0);
				for (int i = 0; i < SWORDS.length; i++) p.getInventory().setItem(i, new ItemStack(SWORDS[i]));
			});
			ctx.waitTicks(10);

			// inventaire : infobulle de chaque sabre (emplacements de la barre d'action)
			ctx.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
			ctx.waitTicks(10);
			for (int slot = 0; slot < SWORDS.length; slot++) {
				AtomicReference<double[]> pos = new AtomicReference<>();
				final int sl = slot;
				ctx.runOnClient(mc -> {
					double scale = mc.getWindow().getGuiScale();
					int left = (mc.getWindow().getGuiScaledWidth() - 176) / 2, top = (mc.getWindow().getGuiScaledHeight() - 166) / 2;
					pos.set(new double[] {(left + 8 + sl * 18 + 8) * scale, (top + 142 + 8) * scale});
				});
				ctx.getInput().setCursorPos(pos.get()[0], pos.get()[1]);
				ctx.waitTicks(5);
				ctx.takeScreenshot("ns_inventaire_" + NAMES[slot]);
			}
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);

			ctx.runOnClient(mc -> mc.options.fov().set(30));   // vue rapprochée
			for (int i = 0; i < SWORDS.length; i++) shots(ctx, server, SWORDS[i], "ns_" + NAMES[i]);

			if (ONLY.contains("bisento")) {
				// Barbe Blanche (BisentoLayer) et un porte-armure (modèle d'objet tenu en 3e personne), devant le joueur
				hold(server, ModItems.BISENTO);
				server.runCommand("execute as @p at @s run summon minepiece:whitebeard ^-2.5 ^ ^7 {NoAI:1b,Rotation:[180f,0f]}");
				server.runCommand("execute as @p at @s run summon minecraft:armor_stand ^2 ^ ^4 {ShowArms:1b,NoBasePlate:1b,Rotation:[160f,0f],"
						+ "equipment:{mainhand:{id:\"minepiece:bisento\",count:1}}}");
				ctx.runOnClient(mc -> mc.options.fov().set(70));
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
				ctx.getInput().pressKey(o -> o.keyToggleGui);
				ctx.waitTicks(40);
				ctx.takeScreenshot("ns_bisento_barbe_blanche");
				server.runCommand("execute as @p at @s run tp @s ^ ^ ^2.5 ~ 10");
				ctx.waitTicks(10);
				ctx.takeScreenshot("ns_bisento_barbe_blanche_pres");
				ctx.getInput().pressKey(o -> o.keyToggleGui);
				server.runCommand("execute as @p at @s run tp @s ^ ^ ^-2.5 ~ 5");
				server.runCommand("kill @e[type=minepiece:whitebeard]");
				server.runCommand("kill @e[type=minecraft:armor_stand]");
				ctx.runOnClient(mc -> mc.options.fov().set(30));
				ctx.waitTicks(5);
			}

			// Haki de l'Armement (vague puis arme recouverte) et imprégnation des Rois
			for (int i = 0; i < SWORDS.length; i++) {
				Item item = SWORDS[i];
				String n = NAMES[i];
				hold(server, item);
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
				ctx.waitTicks(10);
				arm(server, true);
				ctx.waitTicks(38);
				ctx.takeScreenshot("ns_" + n + "_haki_vague");
				ctx.waitTicks(20);
				ctx.takeScreenshot("ns_" + n + "_haki_fp");
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
				ctx.waitTicks(5);
				ctx.takeScreenshot("ns_" + n + "_haki_3e");
				arm(server, false);
				server.runOnServer(s -> HakiData.setFlag(s.getPlayerList().getPlayers().get(0), HakiData.F_INFUSE, true));
				ctx.waitTicks(10);
				ctx.takeScreenshot("ns_" + n + "_rois_3e");
				server.runOnServer(s -> HakiData.setFlag(s.getPlayerList().getPlayers().get(0), HakiData.F_INFUSE, false));
				ctx.waitTicks(30);
			}
		}
	}

	private static void arm(TestServerContext server, boolean on) {
		server.runOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayers().get(0);
			HakiData.setFlag(p, HakiData.F_ARM, on);
			p.setAttached(ModAttachments.HAKI_ARM_TIME, p.level().getGameTime());
		});
	}

	private static void hold(TestServerContext server, Item item) {
		server.runOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayers().get(0);
			p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
		});
	}

	private static void shots(ClientGameTestContext ctx, TestServerContext server, Item item, String name) {
		hold(server, item);
		ctx.getInput().pressKey(o -> o.keyToggleGui);   // F1 : interface masquée
		ctx.waitTicks(10);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		ctx.waitTicks(10);
		ctx.takeScreenshot(name + "_face");
		ctx.runOnClient(mc -> mc.player.setYBodyRot(mc.player.getYRot() + 60.0F));
		ctx.waitTicks(1);
		ctx.takeScreenshot(name + "_trois_quarts");
		ctx.runOnClient(mc -> mc.player.setYBodyRot(mc.player.getYRot() + 90.0F));
		ctx.waitTicks(1);
		ctx.takeScreenshot(name + "_profil");
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(10);
		ctx.takeScreenshot(name + "_dos");
		// gros plans sur la main (de côté, puis de face) : où tombent la poignée et le pommeau dans le poing
		ctx.runOnClient(mc -> mc.player.setYBodyRot(mc.player.getYRot()));
		ctx.waitTicks(2);
		double[] pp = ctx.computeOnClient(mc -> new double[] {mc.player.getX(), mc.player.getY(), mc.player.getZ(), Math.toRadians(mc.player.getYRot())});
		double fx = -Math.sin(pp[3]), fz = Math.cos(pp[3]), rx = -Math.cos(pp[3]), rz = -Math.sin(pp[3]);
		double hx = pp[0] + rx * 0.36, hy = pp[1] + 0.62, hz = pp[2] + rz * 0.36;
		TestCamera.lookAt(hx + rx * 1.5 + fx * 0.3, hy + 0.2, hz + rz * 1.5 + fz * 0.3, hx + fx * 0.2, hy - 0.05, hz + fz * 0.2);
		ctx.waitTicks(3);
		ctx.takeScreenshot(name + "_main");
		TestCamera.lookAt(hx + fx * 1.6 + rx * 0.9, hy + 0.3, hz + fz * 1.6 + rz * 0.9, hx, hy - 0.05, hz);
		ctx.waitTicks(3);
		ctx.takeScreenshot(name + "_main_avant");
		TestCamera.active = false;
		ctx.getInput().pressMouse(0);
		ctx.waitTicks(2);
		ctx.takeScreenshot(name + "_coup");
		ctx.getInput().pressKey(o -> o.keyToggleGui);   // F1 : interface réaffichée (elle cache aussi la main en 1re personne)
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		ctx.waitTicks(10);
		ctx.takeScreenshot(name + "_fp");
	}
}
