package minepiece.noah.test;

import java.lang.reflect.Method;
import java.util.Locale;
import java.util.Set;

import minepiece.noah.entity.MorganEntity;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Capitaine Morgan : captures en jeu (face, trois-quarts, profil, dos, trois-quarts arrière, visage, plan large,
 * coup de hache et frappe au sol).
 *   ./gradlew runClientGameTest     (captures : build/run/clientGameTest/screenshots, préfixe morgan_)
 */
public class MorganVisualTest implements FabricClientGameTest {
	private static final String TAG = "morgan_visu";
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
				for (int dx = -8; dx <= 8; dx++) for (int dz = -8; dz <= 8; dz++) {
					level.setBlock(new BlockPos(x + dx, y - 1, z + dz), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
					for (int dy = 0; dy < 7; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 3);
				}
			});
			look(server, cx, cy + 1.0, cz - 4.0, 0.0F, 6.0F);
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> mc.options.fov().set(60));
			TestCamera.hideHud = true;
			server.runCommand(String.format(Locale.ROOT,
					"summon minepiece:morgan %.2f %.2f %.2f {Rotation:[180f,0f],NoAI:1b,PersistenceRequired:1b,Tags:[\"%s\"]}",
					cx, cy, cz, TAG));
			ctx.waitTicks(30);
			// Morgan mesure ~2,2 blocs : on vise le torse (~1,2 bloc) depuis 4 blocs
			double h = 1.25, d = 4.2;
			shot(ctx, server, 0.0F, h, d, 4.0F, "morgan_1_face");
			shot(ctx, server, 40.0F, h, d, 4.0F, "morgan_2_trois_quarts");
			shot(ctx, server, 90.0F, h, d, 4.0F, "morgan_3_profil");
			shot(ctx, server, 140.0F, h, d, 4.0F, "morgan_4_trois_quarts_dos");
			shot(ctx, server, 180.0F, h, d, 4.0F, "morgan_5_dos");
			shot(ctx, server, -35.0F, 2.0, 1.6, 6.0F, "morgan_6_visage");
			shot(ctx, server, 50.0F, 2.0, 1.6, 6.0F, "morgan_6_visage_cote");
			shot(ctx, server, -70.0F, 2.0, 1.4, 4.0F, "morgan_6_visage_profil");
			shot(ctx, server, 25.0F, 1.6, 6.5, 12.0F, "morgan_7_large");
			// attaques vues de trois-quarts, côté hache : coup (armé, impact) et frappe au sol (hache levée, impact)
			attack(ctx, server, MorganEntity.ACTION_SWING, 6, 4, "morgan_8_coup_arme", "morgan_9_coup_impact");
			attack(ctx, server, MorganEntity.ACTION_SLAM, 14, 7, "morgan_10_frappe_levee", "morgan_11_frappe_sol");
		} finally {
			TestCamera.hideHud = false;
		}
	}

	/** Lance une animation d'attaque (sans dégâts : seule la donnée synchronisée change) et la photographie deux fois. */
	private static void attack(ClientGameTestContext ctx, TestServerContext server, int type, int wait1, int wait2, String name1, String name2) {
		look(server, cx + Math.sin(Math.toRadians(55)) * 5.0, cy + 1.5 - 1.62, cz - Math.cos(Math.toRadians(55)) * 5.0, 55.0F, 2.0F);
		ctx.waitTicks(25);
		server.runOnServer(s -> {
			for (Entity e : ((ServerLevel) player(s).level()).getAllEntities()) {
				if (e instanceof MorganEntity m && e.entityTags().contains(TAG)) {
					try {
						Method start = MorganEntity.class.getDeclaredMethod("startAction", int.class);
						start.setAccessible(true);
						start.invoke(m, type);
					} catch (ReflectiveOperationException ex) {
						throw new RuntimeException(ex);
					}
				}
			}
		});
		ctx.waitTicks(wait1);
		ctx.takeScreenshot(name1);
		ctx.waitTicks(wait2);
		ctx.takeScreenshot(name2);
	}

	/** Place la caméra à {@code d} blocs de Morgan, tournée de {@code angle} degrés autour de lui (0 = face). */
	private static void shot(ClientGameTestContext ctx, TestServerContext server, float angle, double h, double d, float pitch, String name) {
		double a = Math.toRadians(angle);
		// Morgan regarde vers -z : la caméra de face est en -z et regarde vers +z (yaw 0)
		double x = cx + Math.sin(a) * d, z = cz - Math.cos(a) * d;
		look(server, x, cy + h - 1.62, z, angle, pitch);
		ctx.waitTicks(12);
		ctx.takeScreenshot(name);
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
