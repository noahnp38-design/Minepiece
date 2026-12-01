package minepiece.noah.test;

import java.util.Locale;
import java.util.Set;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Refonte d'Alvida et de Tashigi : captures en jeu (face, trois-quarts, profil, dos, gros plan du visage, attaque).
 *   ./gradlew runClientGameTest     (captures : build/run/clientGameTest/screenshots, préfixe npc_)
 */
public class NpcRefonteTest implements FabricClientGameTest {
	private static final String TAG = "npc_refonte";
	private static double cx, cy, cz;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ctx.getInput().resizeWindow(1600, 900);
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamemode spectator @a");
			server.runCommand("gamerule doMobSpawning false");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + 320, z = p.getBlockZ();
				for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) level.getChunk((x >> 4) + dx, (z >> 4) + dz);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				for (int dx = -8; dx <= 8; dx++) for (int dz = -6; dz <= 10; dz++) {
					level.setBlock(new BlockPos(x + dx, y - 1, z + dz), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
					for (int dy = 0; dy < 6; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 3);
				}
			});
			look(server, cx, cy + 1.0, cz - 3.0, 0.0F, 6.0F);
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> mc.options.fov().set(60));

			summon(server, "alvida", cx - 1.4, cy, cz + 2.0);
			summon(server, "tashigi", cx + 1.4, cy, cz + 2.0);
			ctx.waitTicks(30);
			look(server, cx, cy - 0.4, cz - 3.6, 0.0F, 6.0F);
			ctx.waitTicks(10);
			ctx.takeScreenshot("npc_00_duo_face");
			// chacune : face, trois-quarts, profil, dos, visage
			String[] names = {"alvida", "tashigi"};
			double[] xs = {cx - 1.4, cx + 1.4};
			for (int i = 0; i < 2; i++) {
				String n = names[i];
				double ex = xs[i], ez = cz + 2.0;
				double h = i == 0 ? 1.2 : 1.0;
				look(server, ex, cy + h - 1.62, ez - 3.0, 0.0F, 4.0F);
				ctx.waitTicks(10);
				ctx.takeScreenshot("npc_" + n + "_1_face");
				look(server, ex + 2.1, cy + h - 1.62, ez - 2.1, 45.0F, 4.0F);
				ctx.waitTicks(10);
				ctx.takeScreenshot("npc_" + n + "_2_trois_quarts");
				look(server, ex + 3.0, cy + h - 1.62, ez, 90.0F, 4.0F);
				ctx.waitTicks(10);
				ctx.takeScreenshot("npc_" + n + "_3_profil");
				look(server, ex - 1.8, cy + h - 1.62, ez + 2.4, -143.0F, 4.0F);
				ctx.waitTicks(10);
				ctx.takeScreenshot("npc_" + n + "_4_dos");
				double eye = i == 0 ? 2.05 : 1.6;
				look(server, ex, cy + eye - 1.62 + 0.05, ez - 1.15, 0.0F, 0.0F);
				ctx.waitTicks(10);
				ctx.takeScreenshot("npc_" + n + "_5_visage");
			}
			// attaque : chacune frappe dans le vide
			look(server, cx, cy - 0.4, cz - 3.6, 0.0F, 6.0F);
			ctx.waitTicks(5);
			for (int k = 0; k < 2; k++) {
				server.runOnServer(s -> {
					for (Entity e : ((ServerLevel) player(s).level()).getAllEntities()) {
						if (e.entityTags().contains(TAG) && e instanceof Mob m) m.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
					}
				});
				ctx.waitTicks(k == 0 ? 3 : 2);
				ctx.takeScreenshot("npc_06_attaque_" + k);
				ctx.waitTicks(12);
			}
		}
	}

	private static void summon(TestServerContext server, String id, double x, double y, double z) {
		server.runCommand(String.format(Locale.ROOT,
				"summon minepiece:%s %.2f %.2f %.2f {Rotation:[180f,0f],NoAI:1b,PersistenceRequired:1b,Tags:[\"%s\"]}", id, x, y, z, TAG));
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void look(TestServerContext server, double x, double y, double z, float yaw, float pitch) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), x, y, z, Set.of(), yaw, pitch, true);
		});
	}
}
