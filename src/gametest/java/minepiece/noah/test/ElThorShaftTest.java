package minepiece.noah.test;

import java.util.Locale;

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
 * Goro Goro no Mi : El Thor qui perce le sol, en vrai dans le jeu avec la VRAIE touche X. Le décor est un bloc de
 * terrain plein (herbe, terre, pierre) de 36 blocs d'épaisseur ; après la frappe, la moitié du bloc est retirée pour voir
 * le puits en coupe, et sa profondeur est mesurée.
 * Captures : build/run/clientGameTest/screenshots (préfixe et_).
 */
public class ElThorShaftTest implements FabricClientGameTest {
	private static final int DEPTH = 36;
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
				p.teleportTo(level, cx, cy, cz - 14.0, java.util.Set.of(), 0.0F, 7.0F, true);
				FruitAbilities.resetCooldowns(p);
			});
			server.runCommand("gamemode survival @a");
			ctx.waitTicks(40);
			ctx.setScreen(() -> null);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				mc.options.fovEffectScale().set(0.0);
				if (mc.gui.hud.isHidden()) {
					mc.gui.hud.toggle();
				}
			});

			camera(ctx, cx + 30.0, cy + 14.0, cz - 26.0, cx, cy + 6.0, cz);
			ctx.waitTicks(5);
			ctx.takeScreenshot("et_0_avant");
			// ---- vraie touche X
			ctx.getInput().pressKey(InputConstants.KEY_X);
			ctx.waitTicks(49 + 18);
			ctx.takeScreenshot("et_1_colonne_perce");
			ctx.waitTicks(60);
			camera(ctx, cx + 9.0, cy + 18.0, cz - 9.0, cx, cy - 10.0, cz);
			ctx.waitTicks(8);
			ctx.takeScreenshot("et_2_puits_vu_du_bord");
			logShaft(server);
			// coupe : la moitié du terrain (x > centre) est retirée pour voir le puits en profondeur
			server.runOnServer(s -> {
				ServerLevel level = (ServerLevel) player(s).level();
				int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
				BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
				for (int dx = 1; dx <= 22; dx++) {
					for (int dz = -22; dz <= 22; dz++) {
						for (int y = py - DEPTH; y <= py + 4; y++) {
							level.setBlock(m.set(px + dx, y, pz + dz), Blocks.AIR.defaultBlockState(), 2);
						}
					}
				}
			});
			camera(ctx, cx + 34.0, cy - 12.0, cz - 6.0, cx, cy - 16.0, cz);
			ctx.waitTicks(10);
			ctx.takeScreenshot("et_3_coupe_profondeur");
		}
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void camera(ClientGameTestContext ctx, double x, double y, double z, double tx, double ty, double tz) {
		TestCamera.lookAt(x, y, z, tx, ty, tz);
		ctx.runOnClient(mc -> {
			mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			mc.gui.toastManager().clear();
		});
		ctx.waitTicks(2);
	}

	/** Profondeur du puits : blocs vides sous le centre visé, depuis la surface. */
	private static void logShaft(TestServerContext server) {
		server.runOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			int best = 0, bx = 0, bz = 0;
			int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
			for (int dx = -6; dx <= 6; dx++) {
				for (int dz = -6; dz <= 6; dz++) {
					int d = 0;
					while (d < DEPTH + 4 && level.getBlockState(new BlockPos(px + dx, py - 1 - d, pz + dz)).isAir()) {
						d++;
					}
					if (d > best) {
						best = d;
						bx = dx;
						bz = dz;
					}
				}
			}
			System.out.println(String.format(Locale.ROOT, "[ElThorShaftTest] puits : %d blocs de profondeur sous la surface (colonne %d,%d) ; tick serveur %.1f ms",
					best, bx, bz, s.getCurrentSmoothedTickTime()));
		});
	}

	private static void buildScene(ServerLevel level) {
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -22; dx <= 22; dx++) {
			for (int dz = -36; dz <= 22; dz++) {
				for (int y = py - DEPTH; y <= py + 30; y++) {
					int below = py - 1 - y;
					var st = y >= py ? Blocks.AIR.defaultBlockState()
							: below == 0 ? Blocks.GRASS_BLOCK.defaultBlockState()
							: below < 4 ? Blocks.DIRT.defaultBlockState()
							: Blocks.STONE.defaultBlockState();
					level.setBlock(m.set(px + dx, y, pz + dz), st, 2);
				}
			}
		}
	}
}
