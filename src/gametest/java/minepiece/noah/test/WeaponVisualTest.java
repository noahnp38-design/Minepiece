package minepiece.noah.test;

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

/** Test visuel : ACE et le bisento tenus en 3e personne (face, dos, pendant un coup) et en 1re personne ; fruit Gura en main. */
public class WeaponVisualTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 5");
			ctx.waitTicks(20);
			ctx.setScreen(() -> null);
			ctx.runOnClient(mc -> mc.options.fov().set(30));   // vue rapprochée
			ctx.getInput().resizeWindow(1600, 900);
			shots(ctx, server, ModItems.ACE, "w_ace");
			shots(ctx, server, ModItems.BISENTO, "w_bisento");
			shots(ctx, server, ModItems.SHISUI, "w_shisui");
			shots(ctx, server, ModItems.WADO_ICHIMONJI, "w_wado");
			shots(ctx, server, ModItems.SANDAI_KITETSU, "w_kitetsu");
			shots(ctx, server, ModItems.MARINE_SABER, "w_saber");
			hold(server, ModItems.GURA_GURA_NO_MI);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.waitTicks(10);
			ctx.takeScreenshot("w_gura_fp");
		}
	}

	private static void hold(TestServerContext server, Item item) {
		server.runOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayers().get(0);
			p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
		});
	}

	private static void shots(ClientGameTestContext ctx, TestServerContext server, Item item, String name) {
		hold(server, item);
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
		ctx.getInput().pressMouse(0);
		ctx.waitTicks(2);
		ctx.takeScreenshot(name + "_coup");
		ctx.waitTicks(1);
		ctx.takeScreenshot(name + "_coup2");
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		ctx.waitTicks(10);
		ctx.takeScreenshot(name + "_fp");
	}
}
