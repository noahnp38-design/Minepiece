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
 * coup de hache, frappe au sol, ruée, sonné), puis plans filmés image par image (monde figé, /tick step 1, deux images
 * par tick) : marche hache sur l'épaule (travelling de côté, puis face à la caméra), les trois attaques, la ruée
 * contre un mur et le rugissement ; enfin un combat réel (rythme des attaques, rugissement sous 50 % de vie).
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
	/** Position (z) de Morgan imposée par le test. */
	private static double mz;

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
			attack(ctx, server, MorganEntity.ACTION_CHARGE, 8, 10, "morgan_12_ruee_prepa", "morgan_13_ruee");
			// contre un mur (pilier devant lui), vu de dos : fissures dans le mur, puis étoiles
			wall(server, 0, 0.0, true);
			attack(ctx, server, MorganEntity.ACTION_DAZED, 3, 9, "morgan_14_sonne", "morgan_15_sonne_bis", 150.0);
			wall(server, 0, 0.0, false);
			ctx.waitTicks(50);

			// plans filmés : travelling de côté (côté hache) pendant qu'il marche, la caméra avance avec lui
			walk(ctx, server, "01_marche_travelling", 70.0, 4.6, 1.5, 60, 4.0, true);
			// il marche vers la caméra (trois-quarts face)
			walk(ctx, server, "02_marche_vers_camera", 28.0, 7.5, 1.6, 64, 4.4, false);
			// attaques depuis l'épaule : coup de hache puis frappe au sol, caméra fixe de trois-quarts
			teleportMorgan(server, cx, cz);
			ctx.waitTicks(30);
			fixedCamera(55.0, 5.0, 1.4, cz);
			clearFx(ctx);
			freeze(ctx, server);
			film(ctx, server, "03_coup_de_hache", 4);
			startAction(server, MorganEntity.ACTION_SWING);
			film(ctx, server, "03_coup_de_hache", MorganEntity.SWING_LENGTH + 10);
			startAction(server, MorganEntity.ACTION_SLAM);
			film(ctx, server, "03_coup_de_hache", MorganEntity.SLAM_LENGTH + 10);
			unfreeze(ctx, server);
			// ruée vue de côté : il se ramasse, fonce (6 blocs), dérape, puis il percute un mur imaginaire et reste sonné
			teleportMorgan(server, cx, cz + 4.0);
			ctx.waitTicks(30);
			fixedCamera(80.0, 7.5, 1.4, cz + 0.5);
			clearFx(ctx);
			freeze(ctx, server);
			film(ctx, server, "04_ruee", 4);
			startAction(server, MorganEntity.ACTION_CHARGE);
			film(ctx, server, "04_ruee", MorganEntity.CHARGE_RUN);
			filmMove(ctx, server, "04_ruee", 10, 0.6, 0.6);
			startAction(server, MorganEntity.ACTION_CHARGE_END);
			filmMove(ctx, server, "04_ruee", 6, 0.33, 0.02);
			film(ctx, server, "04_ruee", MorganEntity.CHARGE_END_LENGTH + 4);
			unfreeze(ctx, server);
			// ruée contre un mur, vue de trois-quarts dos : il le percute et reste sonné
			teleportMorgan(server, cx, cz + 4.0);
			ctx.waitTicks(30);
			fixedCamera(140.0, 6.5, 1.8, cz + 2.5);
			clearFx(ctx);
			freeze(ctx, server);
			// le mur est là avant la ruée, à l'endroit où il s'arrêtera (4 ticks de course à 0,6 bloc par tick)
			wall(server, 2, 2.4, true);
			film(ctx, server, "05_mur", 4);
			startAction(server, MorganEntity.ACTION_CHARGE);
			film(ctx, server, "05_mur", MorganEntity.CHARGE_RUN);
			filmMove(ctx, server, "05_mur", 4, 0.6, 0.6);
			startAction(server, MorganEntity.ACTION_DAZED);
			filmMove(ctx, server, "05_mur", 3, -0.18, -0.02);
			film(ctx, server, "05_mur", MorganEntity.DAZED_LENGTH + 6);
			unfreeze(ctx, server);
			teleportMorgan(server, cx, cz + 1.6);
			wall(server, 2, 0.0, false);
			// rugissement (il s'enrage), vu de trois-quarts face
			teleportMorgan(server, cx, cz);
			ctx.waitTicks(30);
			fixedCamera(28.0, 5.2, 1.5, cz);
			clearFx(ctx);
			freeze(ctx, server);
			film(ctx, server, "06_rugissement", 4);
			startAction(server, MorganEntity.ACTION_ROAR);
			film(ctx, server, "06_rugissement", MorganEntity.ROAR_LENGTH + 10);
			unfreeze(ctx, server);
			combat(ctx, server);
		} finally {
			TestCamera.hideHud = false;
			TestCamera.active = false;
			TestCamera.freezeWithWorld = false;
		}
	}

	private static void attack(ClientGameTestContext ctx, TestServerContext server, int type, int wait1, int wait2, String name1, String name2) {
		attack(ctx, server, type, wait1, wait2, name1, name2, 55.0);
	}

	/** Lance une animation d'attaque (sans dégâts : seule la donnée synchronisée change) et la photographie deux fois. */
	private static void attack(ClientGameTestContext ctx, TestServerContext server, int type, int wait1, int wait2, String name1, String name2,
			double angle) {
		double a = Math.toRadians(angle);
		look(server, cx + Math.sin(a) * 5.0, cy + 1.5 - 1.62, cz - Math.cos(a) * 5.0, (float) angle, 2.0F);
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

	/**
	 * Combat réel (IA) : Morgan contre un husk immobile et très résistant placé à 13 blocs. On relève chaque attaque
	 * lancée (tick, type) pendant 25 s et on vérifie qu'il en utilise plusieurs et qu'il souffle entre deux.
	 */
	@SuppressWarnings("unchecked")
	private static void combat(ClientGameTestContext ctx, TestServerContext server) {
		teleportMorgan(server, cx, cz + 6.0);
		server.runCommand(String.format(Locale.ROOT,
				"summon minecraft:husk %.2f %.2f %.2f {NoAI:1b,Silent:1b,PersistenceRequired:1b,Health:2000f,"
						+ "attributes:[{id:\"minecraft:max_health\",base:2000.0d}],Rotation:[0f,0f]}", cx, cy, cz - 7.0));
		server.runOnServer(s -> morgan(s).setNoAi(false));
		TestCamera.lookAt(cx + 12.0, cy + 4.0, cz, cx, cy + 1.0, cz);
		java.util.List<int[]> starts = new java.util.ArrayList<>();
		int[] last = {-1};
		for (int tick = 0; tick < 500; tick++) {
			final int now = tick;
			server.runOnServer(s -> {
				try {
					java.lang.reflect.Field f = MorganEntity.class.getDeclaredField("DATA_ACTION");
					f.setAccessible(true);
					int v = morgan(s).getEntityData().get((net.minecraft.network.syncher.EntityDataAccessor<Integer>) f.get(null));
					if (v != last[0]) {
						if (last[0] != -1) starts.add(new int[] {now, v & 7});
						last[0] = v;
					}
				} catch (ReflectiveOperationException ex) {
					throw new RuntimeException(ex);
				}
			});
			if (tick % 100 == 50) ctx.takeScreenshot("morgan_16_combat_" + tick / 100);
			ctx.waitTick();
		}
		StringBuilder log = new StringBuilder("MORGAN_COMBAT :");
		int[] count = new int[8];
		int prevTick = -1, prevType = 0, minRest = Integer.MAX_VALUE;
		for (int[] a : starts) {
			log.append(' ').append(a[1]).append('@').append(a[0]);
			count[a[1]]++;
			boolean attack = a[1] <= MorganEntity.ACTION_CHARGE;
			if (attack && prevTick >= 0) {
				// pause = temps écoulé depuis la fin de l'action précédente (ruée : jusqu'à la fin du dérapage)
				minRest = Math.min(minRest, a[0] - prevTick - MorganEntity.actionLength(prevType));
			}
			if (a[1] != MorganEntity.ACTION_CHARGE) {
				prevTick = a[0];
				prevType = a[1];
			}
		}
		System.out.println(log);
		int kinds = (count[1] > 0 ? 1 : 0) + (count[2] > 0 ? 1 : 0) + (count[3] > 0 ? 1 : 0);
		System.out.println("MORGAN_COMBAT_BILAN : coups " + count[1] + ", frappes au sol " + count[2] + ", ruées " + count[3]
				+ ", sonné " + count[5] + ", pause minimale entre deux attaques " + minRest + " ticks"
				+ (kinds >= 2 && minRest >= 24 ? " -> OK" : " -> PROBLÈME"));
		// sous la moitié de sa vie, il doit s'arrêter pour rugir (une seule fois)
		server.runOnServer(s -> morgan(s).setHealth(morgan(s).getMaxHealth() * 0.4F));
		int[] roars = {0};
		last[0] = -1;
		for (int tick = 0; tick < 160; tick++) {
			server.runOnServer(s -> {
				try {
					java.lang.reflect.Field f = MorganEntity.class.getDeclaredField("DATA_ACTION");
					f.setAccessible(true);
					int v = morgan(s).getEntityData().get((net.minecraft.network.syncher.EntityDataAccessor<Integer>) f.get(null));
					if (v != last[0]) {
						if ((v & 7) == MorganEntity.ACTION_ROAR && last[0] != -1) roars[0]++;
						last[0] = v;
					}
				} catch (ReflectiveOperationException ex) {
					throw new RuntimeException(ex);
				}
			});
			if (tick == 150) ctx.takeScreenshot("morgan_17_enrage");
			ctx.waitTick();
		}
		System.out.println("MORGAN_RUGISSEMENT : " + roars[0] + (roars[0] == 1 ? " -> OK" : " -> PROBLÈME"));
	}

	/**
	 * Mur de pierre devant Morgan (il regarde vers -z) : face à ~0,5-1,4 bloc du point situé ahead blocs devant lui, de
	 * 2 * halfWidth + 1 blocs de large et 3 de haut (ou l'enlève).
	 */
	private static void wall(TestServerContext server, int halfWidth, double ahead, boolean place) {
		server.runOnServer(s -> {
			MorganEntity m = morgan(s);
			ServerLevel level = (ServerLevel) m.level();
			int bz = net.minecraft.util.Mth.floor(m.getZ() - ahead - 0.45) - 1;
			int bx = net.minecraft.util.Mth.floor(m.getX()), by = net.minecraft.util.Mth.floor(m.getY());
			for (int dx = -halfWidth; dx <= halfWidth; dx++) for (int dy = 0; dy < 3; dy++) {
				level.setBlock(new BlockPos(bx + dx, by + dy, bz), place ? Blocks.STONE_BRICKS.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
			}
		});
	}

	/** Comme film, en déplaçant Morgan vers l'avant (-z) d'une vitesse qui passe de v0 à v1 blocs par tick. */
	private static void filmMove(ClientGameTestContext ctx, TestServerContext server, String clip, int ticks, double v0, double v1) {
		for (int t = 0; t < ticks; t++) {
			double v = ticks == 1 ? v0 : v0 + (v1 - v0) * t / (ticks - 1);
			teleportMorgan(server, cx, mz - v);
			film(ctx, server, clip, 1);
		}
	}

	/** Caméra (le joueur, spectateur, n'est pas dessiné) à d blocs du point (cx, zc), tournée de angle degrés (0 = face). */
	private static void fixedCamera(double angle, double d, double h, double zc) {
		double a = Math.toRadians(angle);
		TestCamera.lookAt(cx + Math.sin(a) * d, cy + h, zc - Math.cos(a) * d, cx, cy + 1.05, zc);
	}

	private static void teleportMorgan(TestServerContext server, double x, double z) {
		mz = z;
		server.runOnServer(s -> {
			MorganEntity m = morgan(s);
			m.snapTo(x, cy, z, 180.0F, 0.0F);
			m.setYHeadRot(180.0F);
			m.setYBodyRot(180.0F);
		});
	}

	/** Efface les effets 3D encore au sol (débris du plan précédent) avant un nouveau plan. */
	private static void clearFx(ClientGameTestContext ctx) {
		ctx.runOnClient(mc -> minepiece.noah.client.render.MorganFx.clear());
		ctx.waitTicks(5);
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
