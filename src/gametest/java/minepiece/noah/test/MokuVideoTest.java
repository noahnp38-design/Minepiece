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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Vidéos des techniques du Moku Moku no Mi : chaque technique est filmée par une caméra fixe (TestCamera),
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
	/** Techniques à filmer (ex. "1,4") ; toutes par défaut. */
	private static final String ONLY = System.getenv().getOrDefault("MOKU_VIDEO_ONLY", "1,2,3,4,5,7");
	/** Journal de diagnostic (vie des cibles, dernière source de dégâts) pendant le tournage. */
	private static final boolean DEBUG = System.getenv("MOKU_VIDEO_DEBUG") != null;
	private static double cx, cy, cz;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			TestServerContext server = sp.getServer();
			SERVER = server;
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
			// filmé depuis le client du lanceur, caméra ailleurs : il reçoit tous les effets, comme un spectateur
			minepiece.noah.ability.moku.MokuAbilities.spectatorView = true;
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
				if (!mc.gui.hud.isHidden() && System.getenv("MOKU_VIDEO_HUD") == null) {
					mc.gui.hud.toggle();   // HUD masqué (MOKU_VIDEO_HUD : le garder, avec les mains à la 1re personne)
				}
			});

			if (ONLY.contains("1")) {
				// W : White Blow (vue de côté)
				reset(ctx, server);
				summon(server, "~ ~ ~9");
				camera(ctx, cx - 6.0, cy + 2.2, cz + 3.0, cx, cy + 1.3, cz + 5.0);
				clip(ctx, server, "1_white_blow", 0, 10, 46);
			}

			if (ONLY.contains("2")) {
				// X : White Launcher (vue de côté, en hauteur, sur toute la course jusqu'au mur)
				reset(ctx, server);
				summon(server, "~1 ~ ~6");
				summon(server, "~-1 ~ ~10");
				camera(ctx, cx - 12.0, cy + 5.0, cz + 8.0, cx, cy + 1.0, cz + 11.0);
				clip(ctx, server, "2_white_launcher", 1, 10, 36);
			}

			if (ONLY.contains("3")) {
				// C : White Snake (derrière le joueur, en hauteur)
				reset(ctx, server);
				for (String pos : new String[] {"~5 ~ ~6", "~-5 ~ ~7", "~0 ~ ~11"}) {
					summon(server, pos);
				}
				camera(ctx, cx + 3.0, cy + 4.5, cz - 4.5, cx, cy + 1.0, cz + 6.5);
				clip(ctx, server, "3_white_snake", 2, 10, 95);
			}

			if (ONLY.contains("4")) {
				// V : White Out (plongée de loin : tout le nuage)
				reset(ctx, server);
				for (String pos : new String[] {"~5 ~ ~5", "~-6 ~ ~3", "~3 ~ ~-6", "~-4 ~ ~-5", "~0 ~ ~8"}) {
					summon(server, pos, ",attributes:[{id:\"minecraft:max_health\",base:40.0}],Health:40.0f");
				}
				camera(ctx, cx + 14.0, cy + 8.0, cz - 14.0, cx, cy + 1.5, cz);
				clip(ctx, server, "4_white_out", 3, 10, minepiece.noah.ability.moku.MokuPose.OUT_CHARGE_TICKS + 20 + MokuConfig.get().whiteOutTicks + 45);
			}

			if (ONLY.contains("7")) {
				// effet Logia : un coup de poing au torse, une flèche à la tête, une flèche aux jambes
				reset(ctx, server);
				summon(server, "~ ~ ~1.6", ",NoAI:1b,Rotation:[180f,0f]");
				camera(ctx, cx - 3.4, cy + 1.5, cz + 1.2, cx, cy + 1.0, cz + 0.4);
				logiaClip(ctx, server);
			}

			if (ONLY.contains("5")) {
				// 1re personne : bras du White Blow et du White Snake vus par le joueur, comme en jeu (vue dégagée, mains)
				TestCamera.active = false;
				minepiece.noah.ability.moku.MokuAbilities.spectatorView = false;
				ctx.runOnClient(mc -> {
					mc.options.setCameraType(CameraType.FIRST_PERSON);
					if (mc.gui.hud.isHidden()) {
						mc.gui.hud.toggle();   // le HUD revient : c'est lui qui affiche les mains à la 1re personne
					}
				});
				reset(ctx, server);
				summon(server, "~ ~ ~7");
				ctx.waitTicks(5);
				clip(ctx, server, "5_premiere_personne_white_blow", 0, 6, 30);
				reset(ctx, server);
				for (String pos : new String[] {"~4 ~ ~6", "~-4 ~ ~7", "~0 ~ ~9"}) {
					summon(server, pos);
				}
				ctx.waitTicks(5);
				clip(ctx, server, "6_premiere_personne_white_snake", 2, 6, 40);
			}

			TestCamera.active = false;
			minepiece.noah.ability.moku.MokuAbilities.spectatorView = false;
		}
	}

	/**
	 * Filme "lead" ticks avant la technique, la lance, puis filme "ticks" ticks. Chaque capture d'écran fait passer des
	 * ticks : le monde est donc figé (/tick freeze) et avancé d'exactement un tick par image (/tick step 1).
	 */
	private static void clip(ClientGameTestContext ctx, TestServerContext server, String name, int slot, int lead, int ticks) {
		int[] frame = {0};
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
		film(ctx, name, lead, frame);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			FruitAbilities.resetCooldowns(p);
			FruitAbilities.use(p, slot);
		});
		film(ctx, name, ticks, frame);
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(3);
		System.out.println("[MOKU-VIDEO] " + name + " : " + frame[0] + " images");
	}

	/** Effet Logia filmé : coup du husk au torse, flèche à la tête, flèche aux jambes (le corps de fumée laisse passer). */
	private static void logiaClip(ClientGameTestContext ctx, TestServerContext server) {
		String name = "7_logia";
		int[] frame = {0};
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
		film(ctx, name, 8, frame);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			for (net.minecraft.world.entity.monster.zombie.Husk h : p.level().getEntitiesOfClass(net.minecraft.world.entity.monster.zombie.Husk.class,
					p.getBoundingBox().inflate(4))) {
				p.hurtServer((ServerLevel) p.level(), p.level().damageSources().mobAttack(h), 4.0F);
			}
		});
		film(ctx, name, 22, frame);
		server.runCommand(String.format(Locale.ROOT, "summon minecraft:arrow %.2f %.2f %.2f {Motion:[0.0d,0.04d,1.6d]}", cx + 0.05, cy + 1.62, cz - 5.0));
		film(ctx, name, 22, frame);
		server.runCommand(String.format(Locale.ROOT, "summon minecraft:arrow %.2f %.2f %.2f {Motion:[0.0d,0.06d,1.6d]}", cx - 0.05, cy + 0.45, cz - 5.0));
		film(ctx, name, 24, frame);
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(3);
		System.out.println("[MOKU-VIDEO] " + name + " : " + frame[0] + " images");
	}

	private static void film(ClientGameTestContext ctx, String name, int ticks, int[] frame) {
		Path dir = OUT.resolve(name);
		for (int t = 0; t < ticks; t++) {
			// un tick de jeu : le serveur puis le client (qui reçoit l'ordre d'avancer au tick suivant)
			SERVER.runCommand("tick step 1");
			ctx.waitTicks(3);
			for (int k = 0; k < SUB; k++) {
				ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "f%05d", frame[0]++))
						.withDeltaTicks(k / (float) SUB).withSize(W, H).withDestinationDir(dir).disableCounterPrefix());
			}
			if (DEBUG && t % 5 == 0) {
				int tick = t;
				SERVER.runOnServer(s -> debug(s, name, tick));
			}
		}
	}

	private static TestServerContext SERVER;

	/** Vie de chaque cible et dernière source de dégâts. */
	private static void debug(MinecraftServer s, String name, int t) {
		StringBuilder b = new StringBuilder("[MOKU-DEBUG] " + name + " t" + t + " joueur " + player(s).getHealth() + " :");
		for (net.minecraft.world.entity.monster.zombie.Husk h : player(s).level().getEntitiesOfClass(net.minecraft.world.entity.monster.zombie.Husk.class,
				new net.minecraft.world.phys.AABB(cx - 40, cy - 10, cz - 40, cx + 40, cy + 40, cz + 40))) {
			var src = h.getLastDamageSource();
			b.append(String.format(Locale.ROOT, " [%.1f %s]", h.getHealth(), src == null ? "-" : src.getMsgId()
					+ (src.getEntity() == null ? "" : "/" + src.getEntity().getType().getDescriptionId())));
		}
		System.out.println(b);
	}

	/** Caméra fixe en (x, y, z), tournée vers le point (tx, ty, tz) ; vue troisième personne pour que le joueur soit dessiné. */
	private static void camera(ClientGameTestContext ctx, double x, double y, double z, double tx, double ty, double tz) {
		TestCamera.lookAt(x, y, z, tx, ty, tz);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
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
		summon(server, rel, "");
	}

	/** extra : NBT en plus (ex. plus de vie pour voir le soulèvement final du White Out). */
	private static void summon(TestServerContext server, String rel, String extra) {
		server.runCommand("execute positioned " + cx + " " + cy + " " + cz
				+ " run summon minecraft:husk " + rel + " {PersistenceRequired:1b,Silent:1b" + extra + "}");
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
