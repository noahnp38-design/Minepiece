package minepiece.noah.test;

import java.nio.file.Path;
import java.util.Locale;

import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.moku.MokuConfig;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * Vidéos des techniques du Moku Moku no Mi : chaque technique est filmée par une caméra fixe (support d'armure invisible),
 * HUD masqué, deux images par tick (40 images par seconde, vitesse réelle). Les images sont rangées par technique dans
 * le dossier MOKU_VIDEO_DIR (par défaut moku_video, dans le dossier de lancement du test) ; on les assemble ensuite :
 *   ffmpeg -framerate 40 -i moku_video/1_white_blow/f%05d.png -c:v libx264 -pix_fmt yuv420p white_blow.mp4
 * Pour lancer : mettre minepiece.noah.test.MokuVideoTest dans src/gametest/resources/fabric.mod.json, puis
 *   ./gradlew runClientGameTest
 */
public class MokuVideoTest implements FabricClientGameTest {
	private static final int OFFSET = 260;
	private static final int W = 1280, H = 720;
	/** Images par tick. */
	private static final int SUB = 2;
	private static final Path OUT = Path.of(System.getenv().getOrDefault("MOKU_VIDEO_DIR", "moku_video"));
	private static double cx, cy, cz;
	private static int cameraId = -1;
	/** Recul de la caméra en vue troisième personne (blocs). */
	private static final double THIRD_PERSON_DIST = 4.0;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			ctx.getInput().resizeWindow(W, H);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule show_advancement_messages false");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.setAttached(ModAttachments.FRUIT, DevilFruit.MOKU_MOKU_NO_MI);
				MokuConfig.get().unlockLevels = new int[4];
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
			server.runOnServer(s -> buildScene(player(s)));
			server.runCommand("gamemode survival @a");
			ctx.waitTicks(40);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				mc.options.setCameraType(CameraType.FIRST_PERSON);
				if (!mc.gui.hud.isHidden()) {
					mc.gui.hud.toggle();   // HUD masqué
				}
			});

			// W : White Blow (vue de côté)
			reset(ctx, server);
			summon(server, "~ ~ ~9");
			camera(ctx, server, cx - 8.5, cy + 2.4, cz + 4.5, cx, cy + 1.2, cz + 4.5);
			clip(ctx, server, "1_white_blow", 0, 10, 40);

			// X : White Launcher (vue de côté, en hauteur, sur toute la course jusqu'au mur)
			reset(ctx, server);
			summon(server, "~1 ~ ~6");
			summon(server, "~-1 ~ ~10");
			camera(ctx, server, cx - 12.0, cy + 5.0, cz + 8.0, cx, cy + 1.0, cz + 11.0);
			clip(ctx, server, "2_white_launcher", 1, 10, 32);

			// C : White Snake (derrière le joueur, en hauteur)
			reset(ctx, server);
			for (String pos : new String[] {"~5 ~ ~6", "~-5 ~ ~7", "~0 ~ ~11"}) {
				summon(server, pos);
			}
			camera(ctx, server, cx + 2.0, cy + 6.0, cz - 7.5, cx, cy + 1.0, cz + 6.0);
			clip(ctx, server, "3_white_snake", 2, 10, 85);

			// V : White Out (plongée de loin : tout le nuage)
			reset(ctx, server);
			for (String pos : new String[] {"~5 ~ ~5", "~-6 ~ ~3", "~3 ~ ~-6", "~-4 ~ ~-5", "~0 ~ ~8"}) {
				summon(server, pos);
			}
			camera(ctx, server, cx + 15.0, cy + 12.0, cz - 15.0, cx, cy + 2.0, cz);
			clip(ctx, server, "4_white_out", 3, 10, 20 + MokuConfig.get().whiteOutTicks + 45);

			ctx.runOnClient(mc -> mc.setCameraEntity(mc.player));
		}
	}

	/** Filme "lead" ticks avant la technique, la lance, puis filme "ticks" ticks. */
	private static void clip(ClientGameTestContext ctx, TestServerContext server, String name, int slot, int lead, int ticks) {
		int[] frame = {0};
		film(ctx, name, lead, frame);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			FruitAbilities.resetCooldowns(p);
			FruitAbilities.use(p, slot);
		});
		film(ctx, name, ticks, frame);
		System.out.println("[MOKU-VIDEO] " + name + " : " + frame[0] + " images");
	}

	private static void film(ClientGameTestContext ctx, String name, int ticks, int[] frame) {
		Path dir = OUT.resolve(name);
		for (int t = 0; t < ticks; t++) {
			for (int k = 0; k < SUB; k++) {
				ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "f%05d", frame[0]++))
						.withDeltaTicks(k / (float) SUB).withSize(W, H).withDestinationDir(dir).disableCounterPrefix());
			}
			ctx.waitTick();
		}
	}

	/**
	 * Caméra fixe en (x, y, z), qui regarde le point (tx, ty, tz). Le jeu ne dessine le joueur local qu'en vue à la
	 * troisième personne : la caméra suit donc un support d'armure invisible placé THIRD_PERSON_DIST blocs plus loin sur
	 * la ligne de visée, en vue troisième personne (dos), ce qui ramène l'œil exactement en (x, y, z).
	 */
	private static void camera(ClientGameTestContext ctx, TestServerContext server, double ex, double ey, double ez, double tx, double ty, double tz) {
		double dx = tx - ex, dy = ty - ey, dz = tz - ez;
		double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
		double x = ex + dx / len * THIRD_PERSON_DIST, y = ey + dy / len * THIRD_PERSON_DIST, z = ez + dz / len * THIRD_PERSON_DIST;
		float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
		float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
		server.runCommand("kill @e[type=minecraft:armor_stand,tag=mokucam]");
		server.runCommand(String.format(Locale.ROOT,
				"summon minecraft:armor_stand %.2f %.2f %.2f {Invisible:1b,Marker:1b,NoGravity:1b,Tags:[\"mokucam\"],Rotation:[%.2ff,%.2ff]}",
				x, y, z, yaw, pitch));
		server.runOnServer(s -> {
			for (ArmorStand a : player(s).level().getEntitiesOfClass(ArmorStand.class, new AABB(x - 1, y - 1, z - 1, x + 1, y + 1, z + 1))) {
				cameraId = a.getId();
			}
		});
		ctx.waitTicks(3);
		ctx.runOnClient(mc -> {
			Entity cam = mc.level.getEntity(cameraId);
			if (cam != null) {
				mc.setCameraEntity(cam);
				mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			}
		});
		ctx.waitTicks(2);
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	/** Scène reconstruite, joueur replacé au centre, anciennes cibles retirées. */
	private static void reset(ClientGameTestContext ctx, TestServerContext server) {
		server.runCommand("kill @e[type=minecraft:husk]");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 5.0F, true);
			p.setHealth(p.getMaxHealth());
			FruitAbilities.cancelActive(p);
			buildScene(p);
		});
		ctx.waitTicks(40);
	}

	private static void summon(TestServerContext server, String rel) {
		server.runCommand("execute positioned " + cx + " " + cy + " " + cz
				+ " run summon minecraft:husk " + rel + " {PersistenceRequired:1b,Silent:1b}");
	}

	/** Sol plat en herbe, mur de pierre droit devant (fin de course du White Launcher). */
	private static void buildScene(ServerPlayer p) {
		ServerLevel level = (ServerLevel) p.level();
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -24; dx <= 24; dx++) {
			for (int dz = -20; dz <= 30; dz++) {
				for (int dy = -3; dy <= 30; dy++) {
					m.set(px + dx, py + dy, pz + dz);
					BlockState st = dy < -1 ? Blocks.STONE.defaultBlockState() : dy == -1 ? Blocks.GRASS_BLOCK.defaultBlockState()
							: Blocks.AIR.defaultBlockState();
					level.setBlock(m, st, 2);
				}
			}
		}
		for (int dx = -4; dx <= 4; dx++) {
			for (int dy = 0; dy < 5; dy++) {
				level.setBlock(m.set(px + dx, py + dy, pz + 22), Blocks.STONE_BRICKS.defaultBlockState(), 2);
			}
		}
	}
}
