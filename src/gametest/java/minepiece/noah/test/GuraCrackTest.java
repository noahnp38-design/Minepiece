package minepiece.noah.test;

import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.gura.GuraConfig;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Fissures du sol du Gura Gura no Mi vues de haut (3e personne, caméra plongeante) sur un sol de pierre et d'herbe :
 * vérifie l'aspect des traits (Gekishin C et Kabutowari X).
 *   captures : build/run/clientGameTest/screenshots, préfixe gc_
 */
public class GuraCrackTest implements FabricClientGameTest {
	private static double cx, cy, cz;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			ctx.getInput().resizeWindow(1600, 900);
			for (int slot : new int[] {2, 1}) {
				server.runOnServer(s -> {
					ServerPlayer p = s.getPlayerList().getPlayers().get(0);
					p.setAttached(ModAttachments.FRUIT, DevilFruit.GURA_GURA_NO_MI);
					GuraConfig.get().unlockLevels = new int[6];
					ServerLevel level = (ServerLevel) p.level();
					if (cy == 0) {
						int x = p.getBlockX() + 220, z = p.getBlockZ();
						level.getChunk(x >> 4, z >> 4);
						cx = x + 0.5;
						cy = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
						cz = z + 0.5;
					}
					p.teleportTo(level, cx, cy, cz, java.util.Set.of(), 0.0F, 50.0F, true);
					BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
					int px = (int) Math.floor(cx), py = (int) cy, pz = (int) Math.floor(cz);
					for (int dx = -24; dx <= 24; dx++) for (int dz = -24; dz <= 24; dz++) for (int dy = -3; dy <= 12; dy++) {
						m.set(px + dx, py + dy, pz + dz);
						level.setBlock(m, dy < -1 ? Blocks.STONE.defaultBlockState()
								: dy == -1 ? (dx > 6 && dz > -4 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.STONE.defaultBlockState())
								: Blocks.AIR.defaultBlockState(), 2);
					}
				});
				ctx.waitTicks(40);
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
				String n = slot == 2 ? "gekishin" : "kabutowari";
				server.runOnServer(s -> {
					ServerPlayer p = s.getPlayerList().getPlayers().get(0);
					FruitAbilities.resetCooldowns(p);
					FruitAbilities.use(p, slot);
				});
				int t = 0;
				for (int shot : new int[] {30, 45, 70, 100}) {
					ctx.waitTicks(shot - t);
					t = shot;
					ctx.takeScreenshot("gc_" + n + "_t" + shot);
				}
				ctx.waitTicks(80);
			}
			// V : Kaishin (Tsunami), pose finale de Barbe Blanche vue de face (bassins d'eau de chaque côté)
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().get(0);
				ServerLevel level = (ServerLevel) p.level();
				p.teleportTo(level, cx, cy, cz, java.util.Set.of(), 0.0F, 8.0F, true);
				BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
				int px = (int) Math.floor(cx), py = (int) cy, pz = (int) Math.floor(cz);
				for (int dx = -24; dx <= 24; dx++) for (int dz = -24; dz <= 24; dz++) {
					level.setBlock(m.set(px + dx, py - 1, pz + dz), Math.abs(dx) >= 7 ? Blocks.WATER.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState(), 2);
				}
			});
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().get(0);
				FruitAbilities.resetCooldowns(p);
				FruitAbilities.use(p, 3);
			});
			int t = 0;
			for (int shot : new int[] {10, 30, 60, 100, 128}) {
				ctx.waitTicks(shot - t);
				t = shot;
				ctx.takeScreenshot("gc_tsunami_t" + shot);
			}
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.waitTicks(150 - t);
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().get(0);
				FruitAbilities.resetCooldowns(p);
				FruitAbilities.use(p, 3);
			});
			ctx.waitTicks(90);
			ctx.takeScreenshot("gc_tsunami_1p_t90");
		}
	}
}
