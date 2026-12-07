package minepiece.noah.test;

import java.nio.file.Path;
import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.giraffe.GiraffeAbilities;
import minepiece.noah.ability.giraffe.GiraffeAnim;
import minepiece.noah.client.ComfortConfig;
import minepiece.noah.client.cinematic.CinematicCamera;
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
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Ushi Ushi no Mi refait (modèles, effets et animations Blender) : les vraies touches du clavier, monde figé et avancé
 * tick par tick (une image par tick) :
 * <ul>
 *   <li>w / x / c : Rankyaku « Sen » (touche W, KEY_Z en QWERTY), Kirimanjaro (X), Henchikirin puis Mōchikirin (C) ;</li>
 *   <li>v : cinématique d'Amane Dachi (V) en hybride, telle que la voit le lanceur ;</li>
 *   <li>g : la même en girafe ; l : plan large fixe de la grande lame (cinématique coupée) ;</li>
 *   <li>la forme se change à la touche B ; arbres, meules de foin et mur de pierre sur la trajectoire de la lame :
 *       bande de blocs tendres tranchée, la pierre l'arrête.</li>
 * </ul>
 * Scènes : GIRAFFE2_SCENES (défaut « wxcvlg ») ; images : GIRAFFE2_FRAMES (défaut giraffe2_frames).
 */
public class GiraffeV2Test implements FabricClientGameTest {
	private static double cx, cy, cz;
	private static final String SCENES = System.getenv().getOrDefault("GIRAFFE2_SCENES", "wxcvlg");
	private static final Path OUT = Path.of(System.getenv().getOrDefault("GIRAFFE2_FRAMES", "giraffe2_frames"));
	/** Arbres (x, z relatifs) sur la trajectoire de la lame, et mur de pierre qui l'arrête. */
	private static final int[][] TREES = {{-5, 14}, {-1, 17}, {3, 15}, {6, 19}, {-4, 23}, {1, 25}, {9, 24}, {-9, 21}};
	private static final int WALL_Z = 46;
	/** Durée de la cinématique (GiraffeCinematic.LENGTH). */
	private static final int CINEMATIC = GiraffeAnim.AMANE_TICKS + 6;
	private static TestServerContext server;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			server = sp.getServer();
			ctx.waitTicks(60);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			ctx.getInput().resizeWindow(1280, 720);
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
				// loin du village de départ : sa zone sûre interdit aux fruits de toucher au terrain
				cx = p.getBlockX() + 320.5;
				cy = 150;
				cz = p.getBlockZ() + 0.5;
				buildScene(level);
				p.teleportTo(level, cx, cy, cz, java.util.Set.of(), 0.0F, 5.0F, true);
			});
			server.runCommand("gamemode survival @a");
			ctx.waitTicks(40);
			ctx.setScreen(() -> null);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				mc.options.fovEffectScale().set(0.0);
				if (!mc.gui.hud.isHidden()) {
					mc.gui.hud.toggle();
				}
				ComfortConfig.get().cinematics = true;
			});

			if (SCENES.contains("w")) {
				reset(ctx, GiraffeAnim.HYBRID);
				summon(0.0, 12.0);
				camera(ctx, cx - 9.0, cy + 3.0, cz + 6.0, cx, cy + 1.4, cz + 6.0);
				film(ctx, "w_sen_hybride", 20, 960, 540, InputConstants.KEY_Z);
				logHealth("W Sen (hybride)");
				reset(ctx, GiraffeAnim.GIRAFFE);
				summon(0.0, 13.0);
				camera(ctx, cx - 12.0, cy + 4.5, cz + 6.0, cx, cy + 2.0, cz + 6.0);
				film(ctx, "w_sen_girafe", 20, 960, 540, InputConstants.KEY_Z);
				logHealth("W Sen (girafe)");
			}

			if (SCENES.contains("x")) {
				reset(ctx, GiraffeAnim.HYBRID);
				summon(0.0, 9.0);
				camera(ctx, cx - 9.5, cy + 3.0, cz + 4.5, cx, cy + 1.4, cz + 4.5);
				film(ctx, "x_kirimanjaro_hybride", 30, 960, 540, InputConstants.KEY_X);
				logHealth("X Kirimanjaro (hybride)");
				reset(ctx, GiraffeAnim.GIRAFFE);
				summon(0.0, 10.0);
				camera(ctx, cx - 12.0, cy + 4.5, cz + 5.0, cx, cy + 2.0, cz + 5.0);
				film(ctx, "x_kirimanjaro_girafe", 30, 960, 540, InputConstants.KEY_X);
				logHealth("X Kirimanjaro (girafe)");
			}

			if (SCENES.contains("c")) {
				reset(ctx, GiraffeAnim.HYBRID);
				summon(1.6, 6.0);
				camera(ctx, cx - 8.0, cy + 4.0, cz + 1.5, cx, cy + 1.8, cz + 4.0);
				film(ctx, "c_henchikirin_hybride", 44, 960, 540, InputConstants.KEY_C);
				logHealth("C Henchikirin (hybride)");
				reset(ctx, GiraffeAnim.GIRAFFE);
				summon(0.0, 6.5);
				camera(ctx, cx - 11.0, cy + 5.0, cz + 2.0, cx, cy + 2.5, cz + 5.0);
				film(ctx, "c_mochikirin_girafe", 44, 960, 540, InputConstants.KEY_C);
				logHealth("C Mochikirin (girafe)");
			}

			if (SCENES.contains("v")) {
				// cinématique du lanceur : caméra du jeu (pas de caméra de test), départ à la 1re personne
				reset(ctx, GiraffeAnim.HYBRID);
				amaneTargets();
				logBlocks("V hybride, avant");
				TestCamera.active = false;
				ctx.runOnClient(mc -> {
					ComfortConfig.get().cinematics = true;
					mc.options.setCameraType(CameraType.FIRST_PERSON);
				});
				ctx.waitTicks(3);
				film(ctx, "v_cinematique_hybride", CINEMATIC + 4, 1280, 720, InputConstants.KEY_V);
				logHealth("V Amane Dachi (hybride, cinematique)");
				logBlocks("V hybride, apres");
				ctx.runOnClient(mc -> System.out.println("[GiraffeV2Test] camera rendue : " + mc.options.getCameraType()
						+ ", cinematique active : " + CinematicCamera.active()));
				ctx.waitTicks(10);
				ctx.takeScreenshot("g2_v_apres_hybride_1re_personne");
			}

			if (SCENES.contains("l")) {
				// plan large fixe (ce que voient les autres joueurs) : la grande lame file, tranche les arbres, s'écrase sur la pierre
				reset(ctx, GiraffeAnim.GIRAFFE);
				amaneTargets();
				ctx.runOnClient(mc -> ComfortConfig.get().cinematics = false);
				camera(ctx, cx + 30.0, cy + 17.0, cz + 4.0, cx - 2.0, cy + 1.0, cz + 24.0);
				film(ctx, "l_plan_large_girafe", 74, 960, 540, InputConstants.KEY_V);
				logHealth("V Amane Dachi (girafe, plan large)");
				logBlocks("V girafe, apres");
				ctx.waitTicks(5);
				camera(ctx, cx + 14.0, cy + 6.0, cz + 10.0, cx - 1.0, cy + 1.5, cz + 20.0);
				ctx.waitTicks(3);
				ctx.takeScreenshot("g2_l_entaille_arbres");
				camera(ctx, cx + 7.0, cy + 4.0, cz + WALL_Z - 9.0, cx, cy + 1.5, cz + WALL_Z);
				ctx.waitTicks(3);
				ctx.takeScreenshot("g2_l_mur_de_pierre");
				TestCamera.active = false;
				ctx.runOnClient(mc -> ComfortConfig.get().cinematics = true);
			}

			if (SCENES.contains("g")) {
				reset(ctx, GiraffeAnim.GIRAFFE);
				amaneTargets();
				TestCamera.active = false;
				ctx.runOnClient(mc -> {
					ComfortConfig.get().cinematics = true;
					mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
				});
				ctx.waitTicks(3);
				film(ctx, "g_cinematique_girafe", CINEMATIC + 4, 1280, 720, InputConstants.KEY_V);
				logHealth("V Amane Dachi (girafe, cinematique)");
				logBlocks("V girafe (cinematique), apres");
				ctx.runOnClient(mc -> System.out.println("[GiraffeV2Test] camera rendue : " + mc.options.getCameraType()
						+ ", cinematique active : " + CinematicCamera.active()));
			}
		} finally {
			TestCamera.active = false;
			TestCamera.freezeWithWorld = false;
		}
	}

	// ------------------------------------------------------------------ outils

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	/** Monde figé : appuie sur la vraie touche, puis une image par tick. */
	private static void film(ClientGameTestContext ctx, String name, int frames, int w, int h, int key) {
		Path dir = OUT.resolve(name);
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
		ctx.getInput().pressKey(key);
		ctx.waitTicks(3);
		for (int t = 0; t < frames; t++) {
			server.runCommand("tick step 1");
			ctx.waitTicks(3);
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "f%03d", t)).withSize(w, h)
					.withDestinationDir(dir).disableCounterPrefix());
			if (t == 2 || t == 30 || t == 46 || t == 60 || t == 80) {
				final int tt = t;
				ctx.runOnClient(mc -> System.out.println(String.format(Locale.ROOT, "[GiraffeV2Test] %s f%03d : cinematique %s, camera %s",
						name, tt, CinematicCamera.active(), mc.options.getCameraType())));
			}
		}
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(15);
	}

	private static void camera(ClientGameTestContext ctx, double x, double y, double z, double tx, double ty, double tz) {
		TestCamera.lookAt(x, y, z, tx, ty, tz);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(2);
	}

	/** Cibles retirées, terrain refait, joueur au centre (regard vers +z), recharges à zéro ; forme changée à la touche B. */
	private static void reset(ClientGameTestContext ctx, int form) {
		server.runCommand("kill @e[type=minecraft:husk]");
		server.runCommand("kill @e[type=minecraft:item]");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			buildScene((ServerLevel) p.level());
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 5.0F, true);
			p.setHealth(p.getMaxHealth());
			FruitAbilities.cancelActive(p);
			FruitAbilities.resetCooldowns(p);
			HakiData.setFlag(p, HakiData.F_ARM, false);
		});
		ctx.waitTicks(3);
		// humain -> hybride -> girafe -> humain : touche B, transformation terminée avant la scène
		for (int i = 0; i < 3; i++) {
			int cur = currentForm();
			if (cur == form) {
				break;
			}
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(50);
		}
		int got = currentForm();
		System.out.println("[GiraffeV2Test] touche B : forme " + got + (got == form ? " -> OK" : " -> ERREUR (attendu " + form + ")"));
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 5.0F, true);
			FruitAbilities.resetCooldowns(p);
		});
		ctx.waitTicks(10);
	}

	private static int currentForm() {
		int[] f = {0};
		server.runOnServer(s -> f[0] = GiraffeAbilities.state(player(s)).form());
		return f[0];
	}

	private static void summon(double dx, double dz) {
		server.runCommand("summon minecraft:husk " + (cx + dx) + " " + cy + " " + (cz + dz)
				+ " {PersistenceRequired:1b,Silent:1b,NoAI:1b,Health:200f,attributes:[{id:\"minecraft:max_health\",base:200}]}");
	}

	/** Cercle (proches) + deux sur la trajectoire de la lame au-delà du cercle + une hors de la lame (ne doit pas être touchée). */
	private static void amaneTargets() {
		double[][] at = {{6, 0}, {-7, 3}, {9, 9}, {-12, -6}, {2.0, 31.0}, {-3.0, 37.0}, {16.0, 34.0}};
		for (double[] a : at) {
			summon(a[0], a[1]);
		}
	}

	private static void logHealth(String label) {
		server.runOnServer(s -> {
			StringBuilder b = new StringBuilder();
			for (LivingEntity e : ((ServerLevel) player(s).level()).getEntitiesOfClass(LivingEntity.class,
					player(s).getBoundingBox().inflate(60), e -> e instanceof net.minecraft.world.entity.monster.zombie.Husk)) {
				b.append(String.format(Locale.ROOT, " [%.1f,%.1f sante %.0f]", e.getX() - cx, e.getZ() - cz, e.getHealth()));
			}
			System.out.println("[GiraffeV2Test] " + label + " :" + b);
		});
	}

	/** Bande tranchée : troncs, feuilles et foin à hauteur de lame (y+1), mur de pierre intact. */
	private static void logBlocks(String label) {
		server.runOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
			BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
			int trunks = 0, trunksCut = 0, above = 0;
			for (int[] t : TREES) {
				trunks++;
				if (level.getBlockState(m.set(px + t[0], py + 1, pz + t[1])).isAir()) {
					trunksCut++;
				}
				if (level.getBlockState(m.set(px + t[0], py + 3, pz + t[1])).is(Blocks.OAK_LOG)) {
					above++;
				}
			}
			int hay = 0, hayCut = 0;
			for (int x = -6; x <= 6; x++) {
				hay++;
				if (level.getBlockState(m.set(px + x, py + 1, pz + 29)).isAir()) {
					hayCut++;
				}
			}
			int stone = 0, stoneLeft = 0;
			for (int x = -8; x <= 8; x++) {
				for (int y = 0; y <= 4; y++) {
					stone++;
					if (level.getBlockState(m.set(px + x, py + y, pz + WALL_Z)).is(Blocks.STONE_BRICKS)) {
						stoneLeft++;
					}
				}
			}
			int grass = 0;
			for (int z = 2; z <= 40; z++) {
				if (!level.getBlockState(m.set(px, py - 1, pz + z)).is(Blocks.GRASS_BLOCK)) {
					grass++;
				}
			}
			System.out.println(String.format(Locale.ROOT,
					"[GiraffeV2Test] %s : troncs tranches a y+1 %d/%d (haut du tronc encore la %d), foin tranche %d/%d, mur de pierre %d/%d,"
							+ " sol abime %d", label, trunksCut, trunks, above, hayCut, hay, stoneLeft, stone, grass));
		});
	}

	/** Plateforme d'herbe en hauteur, arbres, meules de foin (y+1, à 29 blocs), mur de pierre (à WALL_Z). */
	private static void buildScene(ServerLevel level) {
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -28; dx <= 28; dx++) {
			for (int dz = -24; dz <= 62; dz++) {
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
		BlockState leaves = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
		for (int[] t : TREES) {
			int x = px + t[0], z = pz + t[1];
			for (int dy = 3; dy <= 6; dy++) {
				int r = dy <= 4 ? 2 : 1;
				for (int ax = -r; ax <= r; ax++) {
					for (int az = -r; az <= r; az++) {
						if (r == 2 && Math.abs(ax) == 2 && Math.abs(az) == 2) {
							continue;
						}
						if (level.getBlockState(m.set(x + ax, py + dy, z + az)).isAir()) {
							level.setBlock(m, leaves, 2);
						}
					}
				}
			}
			for (int dy = 0; dy <= 5; dy++) {
				level.setBlock(m.set(x, py + dy, z), Blocks.OAK_LOG.defaultBlockState(), 2);
			}
		}
		for (int x = -6; x <= 6; x++) {
			for (int y = 0; y <= 1; y++) {
				level.setBlock(m.set(px + x, py + y, pz + 29), Blocks.HAY_BLOCK.defaultBlockState(), 2);
			}
		}
		for (int x = -8; x <= 8; x++) {
			for (int y = 0; y <= 4; y++) {
				level.setBlock(m.set(px + x, py + y, pz + WALL_Z), Blocks.STONE_BRICKS.defaultBlockState(), 2);
			}
		}
	}
}
