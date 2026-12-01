package minepiece.noah.test;

import java.nio.file.Path;
import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.giraffe.GiraffeAbilities;
import minepiece.noah.ability.giraffe.GiraffeAnim;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.HakiData;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;

/**
 * Ushi Ushi no Mi (Kaku), en vrai dans le jeu, caméra fixe (TestCamera), monde figé image par image (/tick freeze puis
 * /tick step 1) pour monter des GIF au rythme réel (20 images par seconde de jeu) :
 *  - f : transformations humain -> hybride -> girafe -> humain, puis gros plans de l'hybride et de la girafe (avec et sans Haki) ;
 *  - w : Rankyaku « Sen » (humain, hybride, girafe) ; x : Kirimanjaro (sur un ennemi, puis sur un mur : trou carré) ;
 *  - c : Henchikirin puis Mōchikirin ; v : Amane Dachi ; h : les mêmes avec le Haki de l'Armement ;
 *  - p : vues à la 1re personne avec la barre des techniques ; k : vraies touches B, V et N.
 * Variable d'environnement GIRAFFE_SCENES (ex. « fx ») : ne jouer que certaines scènes ; GIRAFFE_FRAMES : dossier des images.
 *   captures : build/run/clientGameTest/screenshots (préfixe gi_), images des GIF dans GIRAFFE_FRAMES/<scène>.
 */
public class GiraffeVisualTest implements FabricClientGameTest {
	private static double cx, cy, cz;
	private static final String SCENES = System.getenv().getOrDefault("GIRAFFE_SCENES", "fwxcvhpk");
	private static final Path OUT = Path.of(System.getenv().getOrDefault("GIRAFFE_FRAMES", "giraffe_frames"));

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
			server.runCommand("haki set @p armement 3");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.setAttached(ModAttachments.FRUIT, DevilFruit.USHI_USHI_NO_MI);
				ServerLevel level = (ServerLevel) p.level();
				// loin du village de départ : sa zone sûre (80 blocs) interdit aux fruits de toucher au terrain
				cx = p.getBlockX() + 320.5;
				cy = 150;
				cz = p.getBlockZ() + 0.5;
				buildScene(level, false);
				p.teleportTo(level, cx, cy, cz, java.util.Set.of(), 0.0F, 5.0F, true);
			});
			server.runCommand("gamemode survival @a");
			ctx.waitTicks(40);
			ctx.setScreen(() -> null);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				// pas d'effet de FOV : sinon la vitesse des formes (hybride +20 %, ralenti des transformations) zoome l'image
				mc.options.fovEffectScale().set(0.0);
				if (!mc.gui.hud.isHidden()) {
					mc.gui.hud.toggle();
				}
			});

			if (SCENES.contains("f")) {
				// transformations image par image, vue de trois quarts avant
				reset(ctx, server, false, GiraffeAnim.HUMAN);
				camera(ctx, cx + 6.5, cy + 3.4, cz + 7.5, cx, cy + 2.0, cz);
				film(ctx, server, "forme_hybride", 34, () -> form(server, false));
				film(ctx, server, "forme_girafe", 44, () -> form(server, false));
				camera(ctx, cx + 9.0, cy + 4.5, cz + 10.0, cx, cy + 2.8, cz);
				film(ctx, server, "forme_humain", 28, () -> form(server, false));
				// gros plans : hybride puis girafe, de face, de côté, de dos ; sans puis avec Haki
				for (int haki = 0; haki < 2; haki++) {
					reset(ctx, server, haki == 1, GiraffeAnim.HYBRID);
					String h = haki == 1 ? "_haki" : "";
					closeUps(ctx, "gi_hybride" + h, cx, cy + 1.9, cz, 4.6);
					reset(ctx, server, haki == 1, GiraffeAnim.GIRAFFE);
					closeUps(ctx, "gi_girafe" + h, cx, cy + 3.0, cz, 8.5);
				}
			}

			if (SCENES.contains("w")) {
				int[] forms = {GiraffeAnim.HUMAN, GiraffeAnim.HYBRID, GiraffeAnim.GIRAFFE};
				String[] names = {"sen_humain", "sen_hybride", "sen_girafe"};
				for (int i = 0; i < 3; i++) {
					reset(ctx, server, false, forms[i]);
					summon(server, 0.0, 12.0);
					summon(server, 0.6, 20.0);
					camera(ctx, cx - 10.0, cy + 3.2, cz + 7.0, cx, cy + 1.6, cz + 7.0);
					film(ctx, server, names[i], i == 1 ? 22 : 14, () -> cast(server, 0));
				}
				logHealth(server, "sen : ennemis touches (sante < 200)");
			}

			if (SCENES.contains("x")) {
				reset(ctx, server, false, GiraffeAnim.HYBRID);
				summon(server, 0.0, 9.0);
				camera(ctx, cx - 9.5, cy + 3.0, cz + 5.0, cx, cy + 1.4, cz + 5.0);
				film(ctx, server, "kirimanjaro_cote", 32, () -> cast(server, 1));
				logHealth(server, "kirimanjaro : ennemi touche");
				reset(ctx, server, false, GiraffeAnim.HYBRID);
				summon(server, 0.0, 9.0);
				camera(ctx, cx + 3.5, cy + 3.2, cz - 5.5, cx, cy + 1.3, cz + 6.0);
				film(ctx, server, "kirimanjaro_dos", 32, () -> cast(server, 1));
				// sur un mur de pierre : onde carrée et trou carré
				reset(ctx, server, false, GiraffeAnim.HYBRID);
				server.runOnServer(s -> buildScene((ServerLevel) player(s).level(), true));
				ctx.waitTicks(5);
				camera(ctx, cx - 6.0, cy + 3.0, cz + 2.5, cx, cy + 1.4, cz + 7.0);
				film(ctx, server, "kirimanjaro_mur", 32, () -> cast(server, 1));
				camera(ctx, cx + 0.5, cy + 1.8, cz + 3.0, cx, cy + 1.5, cz + 8.0);
				ctx.waitTicks(5);
				ctx.takeScreenshot("gi_kirimanjaro_trou_carre");
				logWall(server);
				// girafe complète
				reset(ctx, server, false, GiraffeAnim.GIRAFFE);
				summon(server, 0.0, 11.0);
				camera(ctx, cx - 12.0, cy + 4.0, cz + 6.0, cx, cy + 2.5, cz + 6.0);
				film(ctx, server, "kirimanjaro_girafe", 32, () -> cast(server, 1));
			}

			if (SCENES.contains("c")) {
				reset(ctx, server, false, GiraffeAnim.HYBRID);
				summon(server, -1.0, 5.0);
				summon(server, 1.6, 6.0);
				camera(ctx, cx - 8.0, cy + 4.0, cz + 1.5, cx, cy + 1.8, cz + 4.0);
				film(ctx, server, "henchikirin", 44, () -> cast(server, 2));
				logHealth(server, "henchikirin : ennemis touches");
				reset(ctx, server, false, GiraffeAnim.GIRAFFE);
				summon(server, 0.0, 6.5);
				camera(ctx, cx - 11.0, cy + 5.0, cz + 2.0, cx, cy + 2.5, cz + 5.0);
				film(ctx, server, "henchikirin_girafe", 44, () -> cast(server, 2));
			}

			if (SCENES.contains("v")) {
				reset(ctx, server, false, GiraffeAnim.HYBRID);
				double[][] ring = {{6, 0}, {-7, 3}, {0, 10}, {9, 9}, {-12, -6}, {3, -14}};
				for (double[] r : ring) {
					summon(server, r[0], r[1]);
				}
				camera(ctx, cx + 9.0, cy + 7.0, cz - 9.0, cx, cy + 0.8, cz + 1.0);
				film(ctx, server, "amane_dachi", 58, () -> cast(server, 3));
				logHealth(server, "amane dachi : ennemis touches");
				reset(ctx, server, false, GiraffeAnim.HYBRID);
				camera(ctx, cx - 5.5, cy + 2.2, cz + 1.0, cx, cy + 1.2, cz);
				film(ctx, server, "amane_dachi_proche", 48, () -> cast(server, 3));
				reset(ctx, server, false, GiraffeAnim.GIRAFFE);
				for (double[] r : ring) {
					summon(server, r[0], r[1]);
				}
				camera(ctx, cx + 12.0, cy + 9.0, cz - 12.0, cx, cy + 1.5, cz + 1.0);
				film(ctx, server, "amane_dachi_girafe", 58, () -> cast(server, 3));
			}

			if (SCENES.contains("h")) {
				reset(ctx, server, true, GiraffeAnim.HYBRID);
				summon(server, 0.0, 9.0);
				camera(ctx, cx - 9.5, cy + 3.0, cz + 5.0, cx, cy + 1.4, cz + 5.0);
				film(ctx, server, "haki_kirimanjaro", 32, () -> cast(server, 1));
				reset(ctx, server, true, GiraffeAnim.HYBRID);
				summon(server, 0.0, 12.0);
				camera(ctx, cx - 10.0, cy + 3.2, cz + 7.0, cx, cy + 1.6, cz + 7.0);
				film(ctx, server, "haki_sen", 18, () -> cast(server, 0));
				reset(ctx, server, true, GiraffeAnim.HYBRID);
				camera(ctx, cx + 9.0, cy + 7.0, cz - 9.0, cx, cy + 0.8, cz + 1.0);
				film(ctx, server, "haki_amane", 50, () -> cast(server, 3));
			}

			if (SCENES.contains("p")) {
				// 1re personne, barre des techniques visible (icônes et bandeau de forme)
				TestCamera.active = false;
				ctx.runOnClient(mc -> {
					mc.options.setCameraType(CameraType.FIRST_PERSON);
					if (mc.gui.hud.isHidden()) {
						mc.gui.hud.toggle();
					}
				});
				reset(ctx, server, false, GiraffeAnim.HYBRID);
				look(server, 0.0F, 8.0F);
				summon(server, 0.0, 12.0);
				ctx.waitTicks(10);
				ctx.takeScreenshot("gi_fp_hybride_repos");
				filmFp(ctx, server, "fp_sen", 12, () -> cast(server, 0));
				reset(ctx, server, false, GiraffeAnim.HYBRID);
				look(server, 0.0F, 5.0F);
				summon(server, 0.0, 9.0);
				filmFp(ctx, server, "fp_kirimanjaro", 30, () -> cast(server, 1));
				reset(ctx, server, false, GiraffeAnim.HYBRID);
				look(server, 0.0F, 30.0F);
				summon(server, -1.0, 5.0);
				filmFp(ctx, server, "fp_henchikirin", 42, () -> cast(server, 2));
				reset(ctx, server, true, GiraffeAnim.HYBRID);
				look(server, 0.0F, 15.0F);
				filmFp(ctx, server, "fp_amane_haki", 50, () -> cast(server, 3));
				ctx.runOnClient(mc -> mc.gui.hud.toggle());
			}

			if (SCENES.contains("k")) {
				// vraies touches : B = forme suivante, V = Amane Dachi (4e technique), N = forme humaine
				reset(ctx, server, false, GiraffeAnim.HUMAN);
				camera(ctx, cx + 6.0, cy + 3.0, cz + 7.0, cx, cy + 1.8, cz);
				ctx.runOnClient(mc -> {
					if (mc.gui.hud.isHidden()) {
						mc.gui.hud.toggle();
					}
				});
				ctx.getInput().pressKey(InputConstants.KEY_B);
				ctx.waitTicks(45);
				ctx.takeScreenshot("gi_touche_b_hybride");
				logForm(server, "touche B", GiraffeAnim.HYBRID);
				ctx.getInput().pressKey(InputConstants.KEY_V);
				ctx.waitTicks(24);
				ctx.takeScreenshot("gi_touche_v_amane");
				ctx.waitTicks(50);
				ctx.getInput().pressKey(InputConstants.KEY_B);   // hybride -> girafe
				ctx.waitTicks(60);
				ctx.getInput().pressKey(InputConstants.KEY_B);   // girafe -> humain (plus de touche N)
				ctx.waitTicks(40);
				ctx.takeScreenshot("gi_touche_n_humain");
				logForm(server, "touche B (cycle)", GiraffeAnim.HUMAN);
				ctx.runOnClient(mc -> mc.gui.hud.toggle());
			}
		}
	}

	// ------------------------------------------------------------------ outils

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void cast(TestServerContext server, int slot) {
		server.runOnServer(s -> FruitAbilities.use(player(s), slot));
	}

	private static void form(TestServerContext server, boolean human) {
		server.runOnServer(s -> GiraffeAbilities.requestForm(player(s), human));
	}

	private static void look(TestServerContext server, float yaw, float pitch) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), yaw, pitch, true);
		});
	}

	/** Séquence pour GIF : monde figé, un tick par image (960 x 540). */
	private static void film(ClientGameTestContext ctx, TestServerContext server, String name, int frames, Runnable start) {
		Path dir = OUT.resolve(name);
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
		start.run();
		ctx.waitTicks(2);
		for (int t = 0; t < frames; t++) {
			server.runCommand("tick step 1");
			ctx.waitTicks(3);
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "f%03d", t)).withSize(960, 540)
					.withDestinationDir(dir).disableCounterPrefix());
		}
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(15);
	}

	/** Idem à la première personne (caméra du joueur). */
	private static void filmFp(ClientGameTestContext ctx, TestServerContext server, String name, int frames, Runnable start) {
		TestCamera.active = false;
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		film(ctx, server, name, frames, start);
	}

	private static void closeUps(ClientGameTestContext ctx, String name, double x, double y, double z, double d) {
		double[][] dirs = {{0.35, 0.18, 1.0}, {-1.0, 0.15, 0.15}, {0.6, 0.3, -1.0}, {0.9, 0.55, 0.7}};
		String[] names = {"face", "cote", "dos", "dessus"};
		for (int i = 0; i < dirs.length; i++) {
			double[] v = dirs[i];
			double l = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
			camera(ctx, x + v[0] / l * d, y + v[1] / l * d, z + v[2] / l * d, x, y, z);
			ctx.waitTicks(3);
			ctx.takeScreenshot(name + "_" + names[i]);
		}
	}

	private static void camera(ClientGameTestContext ctx, double x, double y, double z, double tx, double ty, double tz) {
		TestCamera.lookAt(x, y, z, tx, ty, tz);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(2);
	}

	/** Cibles retirées, terrain refait, joueur au centre (regard vers +z) dans la forme voulue, recharges à zéro, Haki selon haki. */
	private static void reset(ClientGameTestContext ctx, TestServerContext server, boolean haki, int form) {
		server.runCommand("kill @e[type=minecraft:husk]");
		server.runCommand("kill @e[type=minecraft:item]");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			buildScene((ServerLevel) p.level(), false);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 5.0F, true);
			p.setHealth(p.getMaxHealth());
			FruitAbilities.cancelActive(p);
			FruitAbilities.resetCooldowns(p);
			boolean was = HakiData.has(p, HakiData.F_ARM);
			HakiData.setFlag(p, HakiData.F_ARM, haki);
			if (was != haki) {
				p.setAttached(ModAttachments.HAKI_ARM_TIME, p.level().getGameTime() - 200);
			}
			p.setAttached(ModAttachments.HAKI_ENERGY, 100.0F);
			try {
				var energy = minepiece.noah.haki.HakiManager.class.getDeclaredField("ENERGY");
				energy.setAccessible(true);
				((java.util.Map<?, ?>) energy.get(null)).remove(p.getUUID());
			} catch (ReflectiveOperationException e) {
				System.out.println("[GiraffeVisualTest] reserve de Haki non remise a zero : " + e);
			}
			if (GiraffeAbilities.state(p).form() != form) {
				GiraffeAbilities.reset(p);
			}
		});
		ctx.waitTicks(3);
		// forme voulue par le vrai chemin du jeu (requestForm), transformation terminée avant la scène
		for (int i = 0; i < 2; i++) {
			int cur = currentForm(server);
			if (cur == form) {
				break;
			}
			form(server, false);
			ctx.waitTicks(48);
		}
		ctx.waitTicks(10);
	}

	private static int currentForm(TestServerContext server) {
		int[] f = {0};
		server.runOnServer(s -> f[0] = GiraffeAbilities.state(player(s)).form());
		return f[0];
	}

	private static void summon(TestServerContext server, double dx, double dz) {
		server.runCommand("summon minecraft:husk " + (cx + dx) + " " + cy + " " + (cz + dz)
				+ " {PersistenceRequired:1b,Silent:1b,NoAI:1b,Health:200f,attributes:[{id:\"minecraft:max_health\",base:200}]}");
	}

	private static void logHealth(TestServerContext server, String label) {
		server.runOnServer(s -> {
			StringBuilder b = new StringBuilder();
			for (LivingEntity e : ((ServerLevel) player(s).level()).getEntitiesOfClass(LivingEntity.class,
					player(s).getBoundingBox().inflate(40), e -> e instanceof net.minecraft.world.entity.monster.zombie.Husk)) {
				b.append(String.format(Locale.ROOT, " [%.1f,%.1f sante %.0f]", e.getX() - cx, e.getZ() - cz, e.getHealth()));
			}
			System.out.println("[GiraffeVisualTest] " + label + " :" + b);
		});
	}

	private static void logForm(TestServerContext server, String label, int expected) {
		server.runOnServer(s -> {
			int f = GiraffeAbilities.state(player(s)).form();
			System.out.println("[GiraffeVisualTest] " + label + " : forme=" + f + (f == expected ? " -> OK" : " -> ERREUR (attendu " + expected + ")"));
		});
	}

	private static void logWall(TestServerContext server) {
		server.runOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
			int air = 0, total = 0;
			BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
			for (int x = -3; x <= 3; x++) {
				for (int y = 0; y <= 4; y++) {
					for (int z = 8; z <= 10; z++) {
						total++;
						if (level.getBlockState(m.set(px + x, py + y, pz + z)).isAir()) {
							air++;
						}
					}
				}
			}
			System.out.println("[GiraffeVisualTest] mur de pierre : " + air + " blocs perces sur " + total + (air > 0 ? " -> trou carre OK" : " -> aucun trou"));
		});
	}

	/** Plateforme d'herbe en hauteur ; wall = mur de pierre 7 x 5 x 3 à 8 blocs devant (Kirimanjaro). */
	private static void buildScene(ServerLevel level, boolean wall) {
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -26; dx <= 26; dx++) {
			for (int dz = -24; dz <= 30; dz++) {
				level.setBlock(m.set(px + dx, py - 1, pz + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
				for (int y = 2; y <= 4; y++) {
					level.setBlock(m.set(px + dx, py - y, pz + dz), Blocks.DIRT.defaultBlockState(), 2);
				}
				for (int y = 0; y <= 16; y++) {
					if (!level.getBlockState(m.set(px + dx, py + y, pz + dz)).isAir()) {
						level.setBlock(m, Blocks.AIR.defaultBlockState(), 2);
					}
				}
			}
		}
		if (wall) {
			for (int x = -3; x <= 3; x++) {
				for (int y = 0; y <= 4; y++) {
					for (int z = 8; z <= 10; z++) {
						level.setBlock(m.set(px + x, py + y, pz + z), Blocks.STONE_BRICKS.defaultBlockState(), 2);
					}
				}
			}
		}
	}
}
