package minepiece.noah.test;

import java.nio.file.Path;
import java.util.Locale;

import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.yami.YamiAbilities;
import minepiece.noah.ability.yami.YamiConfig;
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
 * Vidéos des 4 techniques du Yami Yami no Mi, enchaînées comme dans un combat (Kurouzu et Black Hole remplissent la
 * réserve des ténèbres, Liberation la relâche, puis Black World). Chaque technique est filmée par une caméra fixe
 * (TestCamera), HUD masqué, deux images par tick (40 images par seconde, vitesse réelle). Les images sont rangées par
 * technique dans YAMI_VIDEO_DIR (par défaut yami_video, dans le dossier de lancement du test) ; on les assemble ensuite :
 *   ffmpeg -framerate 40 -i yami_video/1_kurouzu/f%05d.png -c:v libx264 -pix_fmt yuv420p kurouzu.mp4
 * Pour lancer : mettre minepiece.noah.test.YamiVideoTest dans src/gametest/resources/fabric.mod.json, puis
 *   ./gradlew runClientGameTest
 */
public class YamiVideoTest implements FabricClientGameTest {
	private static final int OFFSET = 300;
	private static final int W = 1280, H = 720;
	/** Images par tick. */
	private static final int SUB = 2;
	private static final Path OUT = Path.of(System.getenv().getOrDefault("YAMI_VIDEO_DIR", "yami_video"));
	/** Techniques à filmer (ex. "1,4") ; toutes par défaut. */
	private static final String ONLY = System.getenv().getOrDefault("YAMI_VIDEO_ONLY", "1,2,3,4,5");
	private static double cx, cy, cz;
	private static TestServerContext SERVER;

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
			YamiAbilities.spectatorView = true;
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.setAttached(ModAttachments.FRUIT, DevilFruit.YAMI_YAMI_NO_MI);
				YamiConfig.get().unlockLevels = new int[4];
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
					mc.gui.hud.toggle();
				}
			});
			YamiConfig c = YamiConfig.get();

			if (ONLY.contains("1")) {
				// W : Kurouzu (vue de côté, du côté du bras droit du joueur — il regarde vers +Z, sa droite est vers -X :
				// la main gauche aspire la cible, puis le bras droit changé en ténèbres frappe)
				reset(ctx, server);
				summon(server, "~ ~ ~11", 40);
				camera(ctx, cx - 4.6, cy + 1.9, cz + 2.2, cx, cy + 1.2, cz + 3.4);
				clip(ctx, server, "1_kurouzu", 0, 10, 70);
				// même technique, vue de face (le tourbillon vu par la cible)
				reset(ctx, server);
				summon(server, "~ ~ ~11", 40);
				camera(ctx, cx + 2.6, cy + 2.0, cz + 7.5, cx, cy + 1.4, cz + 0.5);
				clip(ctx, server, "1b_kurouzu_face", 0, 10, 50);
			}

			if (ONLY.contains("2")) {
				// X : Black Hole (plongée : tout le disque de ténèbres)
				reset(ctx, server);
				for (String pos : new String[] {"~5 ~ ~3", "~-5 ~ ~4", "~1 ~ ~6", "~-2 ~ ~-5"}) {
					summon(server, pos, 60);
				}
				camera(ctx, cx + 9.0, cy + 7.5, cz - 9.0, cx, cy + 0.5, cz + 0.5);
				clip(ctx, server, "2_black_hole", 1, 12, c.blackHoleTicks + 20);
			}

			if (ONLY.contains("3")) {
				// C : Liberation (vue de côté, des débris jusqu'au mur)
				reset(ctx, server);
				summon(server, "~1 ~ ~8", 40);
				summon(server, "~-1 ~ ~12", 40);
				camera(ctx, cx - 9.0, cy + 3.2, cz + 6.0, cx, cy + 1.3, cz + 9.0);
				clip(ctx, server, "3_liberation", 2, 12, c.liberationTicks + 40);
			}

			if (ONLY.contains("4")) {
				// V : Black World (de loin, en hauteur : la singularité, l'aspiration et l'implosion)
				reset(ctx, server);
				for (String pos : new String[] {"~6 ~ ~5", "~-7 ~ ~3", "~3 ~ ~-7", "~-5 ~ ~-6", "~0 ~ ~9"}) {
					summon(server, pos, 80);
				}
				camera(ctx, cx + 15.0, cy + 8.0, cz - 15.0, cx, cy + 2.5, cz);
				clip(ctx, server, "4_black_world", 3, 12, c.blackWorldChargeTicks + c.blackWorldTicks + 50);
			}

			if (ONLY.contains("6")) {
				// W contre un Hiken : un ennemi (Ace) tire, le tourbillon happe le poing de feu et l'engloutit petit à petit
				engulfClip(ctx, server, "6_kurouzu_contre_hiken", true);
			}

			if (ONLY.contains("7")) {
				// W contre un oiseau de glace (Pheasant Beak)
				engulfClip(ctx, server, "7_kurouzu_contre_oiseau_de_glace", false);
			}

			if (ONLY.contains("8")) {
				// aura de ténèbres : caméra basse, de face en diagonale (comme Barbe Noire dans l'animé) pendant un Kurouzu
				reset(ctx, server);
				summon(server, "~ ~ ~11", 40);
				camera(ctx, cx + 3.0, cy + 0.8, cz + 4.4, cx, cy + 2.6, cz);
				clip(ctx, server, "8_aura_de_tenebres", 0, 10, 80);
			}

			if (ONLY.contains("5")) {
				// 1re personne, comme en jeu : main gauche et tourbillon, coup de poing du bras droit (HUD affiché : mains)
				TestCamera.active = false;
				YamiAbilities.spectatorView = false;
				ctx.runOnClient(mc -> {
					mc.options.setCameraType(CameraType.FIRST_PERSON);
					if (mc.gui.hud.isHidden()) {
						mc.gui.hud.toggle();
					}
				});
				reset(ctx, server);
				summon(server, "~ ~ ~10", 40);
				ctx.waitTicks(5);
				clip(ctx, server, "5_kurouzu_premiere_personne", 0, 8, 56);
			}

			TestCamera.active = false;
			YamiAbilities.spectatorView = false;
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
			System.out.println("[YAMI-VIDEO] " + name + " : réserve des ténèbres " + YamiAbilities.stock(p));
		});
		film(ctx, name, ticks, frame);
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(3);
		System.out.println("[YAMI-VIDEO] " + name + " : " + frame[0] + " images");
	}

	/**
	 * Kurouzu ouvert, puis attaque ennemie tirée depuis 19 blocs, côté sans mur (le joueur se tourne vers -Z ; un husk
	 * figure le lanceur, à côté de la ligne de tir).
	 */
	private static void engulfClip(ClientGameTestContext ctx, TestServerContext server, String name, boolean hiken) {
		reset(ctx, server);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 180.0F, 5.0F, true);
		});
		summon(server, "~2.6 ~ ~-19.5", 40);
		server.runCommand("execute positioned " + cx + " " + cy + " " + cz + " run data merge entity @e[type=minecraft:husk,limit=1,sort=nearest] {NoAI:1b,Rotation:[0f,0f]}");
		ctx.waitTicks(5);
		camera(ctx, cx + 9.0, cy + 3.6, cz - 5.0, cx, cy + 1.6, cz - 7.0);
		int[] frame = {0};
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
		film(ctx, name, 8, frame);
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			FruitAbilities.resetCooldowns(p);
			FruitAbilities.use(p, 0);
		});
		film(ctx, name, 3, frame);
		server.runOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			net.minecraft.world.phys.Vec3 from = new net.minecraft.world.phys.Vec3(cx, cy, cz - 19);
			net.minecraft.world.phys.Vec3 to = player(s).getEyePosition();
			if (hiken) {
				TestEnemies.hiken(level, from, to);
			} else {
				TestEnemies.pheasant(level, from, to, 0.6);
			}
		});
		film(ctx, name, 110, frame);
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(3);
		server.runOnServer(s -> System.out.println("[YAMI-VIDEO] " + name + " : vie du joueur " + player(s).getHealth()
				+ ", attaques en vol " + minepiece.noah.ability.Engulfable.active().size() + ", réserve " + YamiAbilities.stock(player(s))));
		System.out.println("[YAMI-VIDEO] " + name + " : " + frame[0] + " images");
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
		}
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

	/** Scène reconstruite, joueur replacé au centre, anciennes cibles retirées (la réserve des ténèbres est gardée). */
	private static void reset(ClientGameTestContext ctx, TestServerContext server) {
		server.runCommand("kill @e[type=minecraft:husk]");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 5.0F, true);
			p.setHealth(p.getMaxHealth());
			buildScene(p);
		});
		// les husks tués à la remise à zéro disparaissent en bouffées blanches : on attend qu'elles se dissipent
		ctx.waitTicks(100);
	}

	private static void summon(TestServerContext server, String rel, int health) {
		server.runCommand("execute positioned " + cx + " " + cy + " " + cz + " run summon minecraft:husk " + rel
				+ " {PersistenceRequired:1b,Silent:1b,attributes:[{id:\"minecraft:max_health\",base:" + health + ".0}],Health:" + health + ".0f}");
	}

	/** Sol plat en herbe, mur de briques droit devant (les débris de Liberation s'y brisent). */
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
		for (int dx = -5; dx <= 5; dx++) {
			for (int dy = 0; dy < 5; dy++) {
				level.setBlock(m.set(px + dx, py + dy, pz + 22), Blocks.STONE_BRICKS.defaultBlockState(), 2);
			}
		}
	}
}
