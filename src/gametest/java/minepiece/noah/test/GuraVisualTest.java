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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Test visuel du Gura Gura no Mi : loin du village (zone protégée), une scène est construite (sol plat, eau de chaque
 * côté, deux maisons, un mur, des cibles), puis chaque technique est lancée et des captures sont prises aux moments clés.
 *   ./gradlew runClientGameTest     (captures : build/run/clientGameTest/screenshots)
 */
public class GuraVisualTest implements FabricClientGameTest {
	private static final int OFFSET = 220;
	private static double cx, cy, cz;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().get(0);
				p.setAttached(ModAttachments.FRUIT, DevilFruit.GURA_GURA_NO_MI);
				GuraConfig.get().unlockLevels = new int[6];
				GuraConfig.get().destroyTerrain = true;
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + OFFSET, z = p.getBlockZ();
				level.getChunk(x >> 4, z >> 4);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.teleportTo(level, cx, cy, cz, java.util.Set.of(), 0.0F, 5.0F, true);
			});
			ctx.waitTicks(40);
			ctx.setScreen(() -> null);
			server.runOnServer(s -> buildScene(s.getPlayerList().getPlayers().get(0)));
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> mc.options.fov().set(70));

			// W : Shima Yurashi (vers le mur, cibles sur la ligne)
			summon(server, "~1 ~ ~8");
			summon(server, "~-1 ~ ~11");
			ctx.waitTicks(10);
			cast(ctx, server, 0, new int[] {6, 11, 16, 24, 40}, "1_W_shima");
			reset(ctx, server);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			cast(ctx, server, 0, new int[] {7, 12, 20}, "2_W_shima_3p");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));

			// X : Kabutowari
			reset(ctx, server);
			summon(server, "~ ~ ~4");
			ctx.waitTicks(10);
			cast(ctx, server, 1, new int[] {10, 20, 28}, "3_X_kabutowari");
			reset(ctx, server);
			summon(server, "~ ~ ~4");
			ctx.waitTicks(10);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			cast(ctx, server, 1, new int[] {11, 20, 30}, "4_X_kabutowari_3p");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));

			// C : Gekishin (encerclé)
			reset(ctx, server);
			for (String pos : new String[] {"~4 ~ ~2", "~-4 ~ ~3", "~2 ~ ~-4", "~-3 ~ ~-3", "~0 ~ ~6", "~6 ~ ~-1"}) summon(server, pos);
			ctx.waitTicks(10);
			cast(ctx, server, 2, new int[] {8, 15, 19, 27, 34, 46}, "5_C_gekishin");
			reset(ctx, server);
			for (String pos : new String[] {"~4 ~ ~2", "~-4 ~ ~3", "~0 ~ ~6"}) summon(server, pos);
			ctx.waitTicks(10);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			cast(ctx, server, 2, new int[] {12, 19, 26, 33}, "6_C_gekishin_3p");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));

			// V : Kaishin (Tsunami)
			reset(ctx, server);
			summon(server, "~4 ~ ~20");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			cast(ctx, server, 3, new int[] {12, 20, 30, 60, 95, 125}, "7_V_kaishin_3p");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			reset(ctx, server);
			cast(ctx, server, 3, new int[] {14, 22, 28, 75, 110}, "8_V_kaishin");
			ctx.waitTicks(40);
			ctx.takeScreenshot("9_ruines");
		}
	}

	/** Scène reconstruite, joueur replacé au centre, anciennes cibles retirées. */
	private static void reset(ClientGameTestContext ctx, TestServerContext server) {
		server.runCommand("kill @e[type=minecraft:husk]");
		server.runCommand("kill @e[type=minecraft:falling_block]");
		server.runOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayers().get(0);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 5.0F, true);
			buildScene(p);
		});
		ctx.waitTicks(30);
	}

	private static void summon(TestServerContext server, String rel) {
		server.runCommand("execute as @p at @s run summon minecraft:husk " + rel + " {NoAI:1b,PersistenceRequired:1b}");
	}

	/**
	 * Sol plat en herbe ; bassins d'eau à gauche et à droite (le Tsunami exige de l'eau) ; un mur de pierre droit devant
	 * (Onde frontale) ; deux maisons en planches et briques sur le chemin des vagues.
	 */
	private static void buildScene(ServerPlayer p) {
		ServerLevel level = (ServerLevel) p.level();
		int px = p.getBlockX(), py = p.getBlockY(), pz = p.getBlockZ();
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -34; dx <= 34; dx++) {
			for (int dz = -14; dz <= 52; dz++) {
				for (int dy = -3; dy <= 24; dy++) {
					m.set(px + dx, py + dy, pz + dz);
					BlockState st;
					if (dy < -1) st = Blocks.STONE.defaultBlockState();
					else if (dy == -1) st = (Math.abs(dx) >= 7 && dz <= 16) ? Blocks.WATER.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState();
					else st = Blocks.AIR.defaultBlockState();
					level.setBlock(m, st, 2);
				}
			}
		}
		// mur devant (onde frontale)
		for (int dx = -3; dx <= 3; dx++) for (int dy = 0; dy < 4; dy++) level.setBlock(m.set(px + dx, py + dy, pz + 15), Blocks.STONE_BRICKS.defaultBlockState(), 2);
		// maisons sur le chemin des vagues
		house(level, px - 11, py, pz + 24);
		house(level, px + 5, py, pz + 26);
	}

	private static void house(ServerLevel level, int x0, int y0, int z0) {
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = 0; dx < 7; dx++) {
			for (int dz = 0; dz < 6; dz++) {
				for (int dy = 0; dy < 6; dy++) {
					boolean wall = dx == 0 || dx == 6 || dz == 0 || dz == 5;
					BlockState st = null;
					if (dy == 5) st = Blocks.BRICKS.defaultBlockState();
					else if (wall) st = (dy == 2 && (dx == 3 || dz == 2)) ? Blocks.GLASS.defaultBlockState()
							: (dx == 0 || dx == 6) && (dz == 0 || dz == 5) ? Blocks.OAK_LOG.defaultBlockState() : Blocks.OAK_PLANKS.defaultBlockState();
					if (st != null) level.setBlock(m.set(x0 + dx, y0 + dy, z0 + dz), st, 2);
				}
			}
		}
	}

	/** Lance la technique slot et prend une capture à chaque instant donné (ticks après le lancement). */
	private static void cast(ClientGameTestContext ctx, TestServerContext server, int slot, int[] shots, String name) {
		server.runOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayers().get(0);
			FruitAbilities.resetCooldowns(p);
			FruitAbilities.use(p, slot);
		});
		int t = 0;
		for (int shot : shots) {
			ctx.waitTicks(shot - t);
			t = shot;
			ctx.takeScreenshot(name + "_t" + shot);
		}
		ctx.waitTicks(Math.max(10, 170 - t));
	}
}
