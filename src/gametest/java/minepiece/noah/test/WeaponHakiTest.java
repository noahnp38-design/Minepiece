package minepiece.noah.test;

import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.HakiData;
import minepiece.noah.item.ModItems;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Haki de l'Armement sur les armes tenues (ACE, bisento, Sandai Kitetsu) : propagation de la vague en 1re personne (images
 * rapprochées), arme recouverte en 3e personne, inventaire ouvert pendant que le Haki est actif, imprégnation des Rois.
 *   captures : build/run/clientGameTest/screenshots, préfixe wh_
 */
public class WeaponHakiTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 5");
			ctx.waitTicks(20);
			ctx.getInput().resizeWindow(1600, 900);
			for (Item item : new Item[] {ModItems.ACE, ModItems.BISENTO, ModItems.SANDAI_KITETSU}) {
				String n = item == ModItems.ACE ? "ace" : item == ModItems.BISENTO ? "bisento" : "kitetsu";
				server.runOnServer(s -> {
					ServerPlayer p = s.getPlayerList().getPlayers().get(0);
					p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
				});
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
				ctx.waitTicks(15);
				ctx.takeScreenshot("wh_" + n + "_0_normal");
				arm(server, true);
				// vague : les poings durcissent (~32 ticks) puis la vague parcourt la lame (16 ticks)
				ctx.waitTicks(34);
				for (int i = 1; i <= 4; i++) {
					ctx.takeScreenshot("wh_" + n + "_" + i + "_vague");
					ctx.waitTicks(4);
				}
				ctx.waitTicks(10);
				ctx.takeScreenshot("wh_" + n + "_5_recouvert");
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
				ctx.waitTicks(5);
				ctx.takeScreenshot("wh_" + n + "_6_3e_personne");
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
				ctx.setScreen(() -> new net.minecraft.client.gui.screens.inventory.InventoryScreen(net.minecraft.client.Minecraft.getInstance().player));
				ctx.waitTicks(20);
				ctx.takeScreenshot("wh_" + n + "_7_inventaire");
				ctx.setScreen(() -> null);
				ctx.waitTicks(5);
				ctx.takeScreenshot("wh_" + n + "_8_apres_inventaire");
				arm(server, false);
				ctx.waitTicks(30);
			}
			// imprégnation des Rois sur ACE
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().get(0);
				p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ACE));
				HakiData.setFlag(p, HakiData.F_INFUSE, true);
			});
			ctx.waitTicks(10);
			ctx.takeScreenshot("wh_ace_9_rois");
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().get(0);
				p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.BISENTO));
			});
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			ctx.waitTicks(10);
			ctx.takeScreenshot("wh_bisento_9_rois_3e");
		}
	}

	private static void arm(TestServerContext server, boolean on) {
		server.runOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayers().get(0);
			HakiData.setFlag(p, HakiData.F_ARM, on);
			p.setAttached(ModAttachments.HAKI_ARM_TIME, p.level().getGameTime());
		});
	}
}
