package minepiece.noah.test;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;

/**
 * Goro Goro no Mi : les nouveaux logos d'attaques dans le HUD (Sango, El Thor, Mamaragan, Raigo), en vrai dans le jeu :
 * HUD au repos, puis après la VRAIE touche C (Mamaragan en recharge) et la VRAIE touche X (El Thor en recharge).
 * Captures : build/run/clientGameTest/screenshots (préfixe gh_).
 */
public class GoroHudTest implements FabricClientGameTest {
	private static double cx, cy, cz;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			ctx.getInput().resizeWindow(1600, 900);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule show_advancement_messages false");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.setAttached(ModAttachments.FRUIT, DevilFruit.GORO_GORO_NO_MI);
				ServerLevel level = (ServerLevel) p.level();
				cx = p.getBlockX() + 320.5;
				cy = 150;
				cz = p.getBlockZ() + 0.5;
				buildScene(level);
				p.teleportTo(level, cx, cy, cz, java.util.Set.of(), 0.0F, 10.0F, true);
				FruitAbilities.resetCooldowns(p);
			});
			server.runCommand("gamemode survival @a");
			ctx.waitTicks(40);
			ctx.setScreen(() -> null);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				mc.options.fovEffectScale().set(0.0);
				mc.options.setCameraType(CameraType.FIRST_PERSON);
				mc.gui.toastManager().clear();
				if (mc.gui.hud.isHidden()) {
					mc.gui.hud.toggle();
				}
			});
			ctx.waitTicks(5);
			ctx.takeScreenshot("gh_0_hud_repos");
			// ---- vraie touche C : Mamaragan
			ctx.getInput().pressKey(InputConstants.KEY_C);
			ctx.waitTicks(50);
			ctx.takeScreenshot("gh_1_mamaragan_recharge");
			ctx.waitTicks(80);
			// ---- vraie touche X : El Thor
			ctx.getInput().pressKey(InputConstants.KEY_X);
			ctx.waitTicks(70);
			ctx.runOnClient(mc -> mc.gui.toastManager().clear());
			ctx.takeScreenshot("gh_2_el_thor_recharge");
			ctx.waitTicks(60);
		}
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void buildScene(ServerLevel level) {
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -40; dx <= 40; dx++) {
			for (int dz = -40; dz <= 40; dz++) {
				level.setBlock(m.set(px + dx, py - 1, pz + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
				for (int y = 2; y <= 4; y++) {
					level.setBlock(m.set(px + dx, py - y, pz + dz), Blocks.DIRT.defaultBlockState(), 2);
				}
			}
		}
	}
}
