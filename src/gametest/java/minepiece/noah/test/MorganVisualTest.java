package minepiece.noah.test;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import minepiece.noah.entity.MorganEntity;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Capitaine Morgan : captures en jeu (face, trois-quarts, profil, dos, trois-quarts arrière, visage, plan large,
 * coup de hache et frappe au sol), puis plans filmés image par image (monde figé, /tick step 1, deux images par
 * tick) : marche hache sur l'épaule (travelling de côté, puis face à la caméra) et les deux attaques.
 *   ./gradlew runClientGameTest     (captures : build/run/clientGameTest/screenshots, préfixe morgan_ ;
 *                                    images des plans : build/run/clientGameTest/morgan_video/<plan>/f00000.png…)
 */
public class MorganVisualTest implements FabricClientGameTest {
	private static final String TAG = "morgan_visu";
	private static final int W = 1280, H = 720, SUB = 2;
	/** Vitesse de marche (blocs par tick), proche de celle de Morgan quand il poursuit sa cible. */
	private static final double WALK = 0.12;
	private static final Path OUT = Path.of("morgan_video");
	private static final Map<String, Integer> FRAMES = new HashMap<>();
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
			ctx.waitTicks(40);

			// plans filmés : travelling de côté (côté hache) pendant qu'il marche, la caméra avance avec lui
			walk(ctx, server, "01_marche_travelling", 70.0, 4.6, 1.5, 60, 4.0, true);
			// il marche vers la caméra (trois-quarts face)
			walk(ctx, server, "02_marche_vers_camera", 28.0, 7.5, 1.6, 64, 4.4, false);
			// attaques depuis l'épaule : coup de hache puis frappe au sol, caméra fixe de trois-quarts
			teleportMorgan(server, cx, cz);
			ctx.waitTicks(30);
			fixedCamera(55.0, 5.0, 1.4, cz);
			ctx.waitTicks(5);
			freeze(ctx, server);
			film(ctx, server, "03_coup_de_hache", 4);
			startAction(server, MorganEntity.ACTION_SWING);
			film(ctx, server, "03_coup_de_hache", MorganEntity.SWING_LENGTH + 10);
			startAction(server, MorganEntity.ACTION_SLAM);
			film(ctx, server, "03_coup_de_hache", MorganEntity.SLAM_LENGTH + 10);
			unfreeze(ctx, server);
		} finally {
			TestCamera.hideHud = false;
			TestCamera.active = false;
			TestCamera.freezeWithWorld = false;
		}
	}

	/** Lance une animation d'attaque (sans dégâts : seule la donnée synchronisée change) et la photographie deux fois. */
	private static void attack(ClientGameTestContext ctx, TestServerContext server, int type, int wait1, int wait2, String name1, String name2) {
		look(server, cx + Math.sin(Math.toRadians(55)) * 5.0, cy + 1.5 - 1.62, cz - Math.cos(Math.toRadians(55)) * 5.0, 55.0F, 2.0F);
		ctx.waitTicks(25);
		startAction(server, type);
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

	private static void startAction(TestServerContext server, int type) {
		server.runOnServer(s -> {
			MorganEntity m = morgan(s);
			try {
				Method start = MorganEntity.class.getDeclaredMethod("startAction", int.class);
				start.setAccessible(true);
				start.invoke(m, type);
			} catch (ReflectiveOperationException ex) {
				throw new RuntimeException(ex);
			}
		});
	}

	/**
	 * Morgan marche vers l'avant (-z) de {@code ticks} pas de WALK blocs, depuis cz + start. La caméra est à
	 * {@code d} blocs, tournée de {@code angle} degrés autour de lui (0 = face) : elle avance avec lui
	 * ({@code follow}) ou reste fixe, braquée sur le milieu du trajet.
	 */
	private static void walk(ClientGameTestContext ctx, TestServerContext server, String clip, double angle, double d, double h,
			int ticks, double start, boolean follow) {
		double z0 = cz + start;
		teleportMorgan(server, cx, z0);
		ctx.waitTicks(30); // le saut de la téléportation ne doit pas lancer l'animation de marche
		double mid = z0 - WALK * ticks / 2.0;
		if (!follow) fixedCamera(angle, d, h, mid);
		freeze(ctx, server);
		for (int t = 0; t < ticks; t++) {
			double z = z0 - WALK * (t + 1);
			teleportMorgan(server, cx, z);
			server.runCommand("tick step 1");
			ctx.waitTicks(3);
			for (int k = 0; k < SUB; k++) {
				// le client affiche Morgan avec environ un tick de retard sur le serveur
				if (follow) fixedCamera(angle, d, h, z + WALK * (2.0 - k / (double) SUB));
				frame(ctx, clip, k);
			}
		}
		unfreeze(ctx, server);
	}

	/** Caméra (le joueur, spectateur, n'est pas dessiné) à d blocs du point (cx, zc), tournée de angle degrés (0 = face). */
	private static void fixedCamera(double angle, double d, double h, double zc) {
		double a = Math.toRadians(angle);
		TestCamera.lookAt(cx + Math.sin(a) * d, cy + h, zc - Math.cos(a) * d, cx, cy + 1.05, zc);
	}

	private static void teleportMorgan(TestServerContext server, double x, double z) {
		server.runOnServer(s -> {
			MorganEntity m = morgan(s);
			m.snapTo(x, cy, z, 180.0F, 0.0F);
			m.setYHeadRot(180.0F);
			m.setYBodyRot(180.0F);
		});
	}

	private static void freeze(ClientGameTestContext ctx, TestServerContext server) {
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
	}

	private static void unfreeze(ClientGameTestContext ctx, TestServerContext server) {
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(3);
	}

	/** Un tick de jeu (serveur puis client), puis SUB images à des instants intermédiaires. */
	private static void film(ClientGameTestContext ctx, TestServerContext server, String clip, int ticks) {
		for (int t = 0; t < ticks; t++) {
			server.runCommand("tick step 1");
			ctx.waitTicks(3);
			for (int k = 0; k < SUB; k++) frame(ctx, clip, k);
		}
	}

	private static void frame(ClientGameTestContext ctx, String clip, int k) {
		int n = FRAMES.merge(clip, 1, Integer::sum) - 1;
		ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "f%05d", n)).withDeltaTicks(k / (float) SUB)
				.withSize(W, H).withDestinationDir(OUT.resolve(clip)).disableCounterPrefix());
	}

	private static MorganEntity morgan(MinecraftServer s) {
		for (Entity e : ((ServerLevel) player(s).level()).getAllEntities()) {
			if (e instanceof MorganEntity m && e.entityTags().contains(TAG)) return m;
		}
		throw new IllegalStateException("Morgan introuvable");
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
