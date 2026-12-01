package minepiece.noah.test;

import java.util.function.IntConsumer;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.bomu.BomuAbilities;
import minepiece.noah.ability.bomu.BomuPose;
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
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.level.block.Blocks;

/**
 * Bomu Bomu no Mi (Mr. 5), en vrai dans le jeu, caméra fixe (TestCamera), monde figé et avancé tick par tick pour les
 * images (GIF) :
 *  - i : le fruit 3D (en main en 1re et 3e personne, au sol ; l'inventaire garde le dessin) ;
 *  - p : gros plans des poses (main au nez, pichenette, inspiration, souffle, appel, course, coup de pied, Kibaku) ;
 *  - w : Nose Fancy Cannon (sans puis avec Haki) ; x : Breeze Breath Bomb ; c : Bomu Kick ; v : Kibaku (charge, champignon,
 *    cratère) ;
 *  - f : 1re personne avec la barre des techniques ;
 *  - u : vraies touches du clavier W X C V (AZERTY : Z X C V du clavier QWERTY).
 * Variable d'environnement BOMU_SCENES (ex. « wx ») : ne jouer que certaines scènes ; BOMU_FRAMES : dossier des images.
 *   captures : build/run/clientGameTest/screenshots (préfixe bomu_) et BOMU_FRAMES/<technique>/fNNN.png
 */
public class BomuVisualTest implements FabricClientGameTest {
	private static double cx, cy, cz;
	private static final String SCENES = System.getenv().getOrDefault("BOMU_SCENES", "ipwxcvfu");
	private static final java.nio.file.Path FRAMES = java.nio.file.Path.of(System.getenv().getOrDefault("BOMU_FRAMES", "bomu_frames"));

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
				p.setAttached(ModAttachments.FRUIT, DevilFruit.BOMU_BOMU_NO_MI);
				ServerLevel level = (ServerLevel) p.level();
				// loin du village de départ (zone protégée)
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
				if (!mc.gui.hud.isHidden()) {
					mc.gui.hud.toggle();
				}
			});

			if (SCENES.contains("i")) {
				// le fruit 3D : en main (1re personne, barre d'objets visible : le dessin plat), en 3e personne, au sol
				reset(ctx, server, false);
				TestCamera.active = false;
				server.runOnServer(s -> player(s).getInventory().setItem(player(s).getInventory().getSelectedSlot(),
						new net.minecraft.world.item.ItemStack(minepiece.noah.item.ModItems.BOMU_BOMU_NO_MI)));
				ctx.runOnClient(mc -> {
					mc.options.setCameraType(CameraType.FIRST_PERSON);
					mc.gui.hud.toggle();
				});
				ctx.waitTicks(10);
				ctx.takeScreenshot("bomu_i_fruit_en_main");
				camera(ctx, cx + 1.1, cy + 1.6, cz + 1.6, cx, cy + 1.0, cz);
				ctx.waitTicks(5);
				ctx.takeScreenshot("bomu_i_fruit_3e_personne");
				camera(ctx, cx - 0.9, cy + 1.2, cz + 1.0, cx - 0.35, cy + 0.85, cz + 0.2);
				ctx.waitTicks(5);
				ctx.takeScreenshot("bomu_i_fruit_main_gros_plan");
				server.runOnServer(s -> player(s).getInventory().setItem(player(s).getInventory().getSelectedSlot(),
						net.minecraft.world.item.ItemStack.EMPTY));
				server.runCommand("summon minecraft:item " + cx + " " + cy + " " + (cz + 2.5)
						+ " {Item:{id:\"minepiece:bomu_bomu_no_mi\",count:1},PickupDelay:32767,NoGravity:1b,Age:-32768}");
				camera(ctx, cx + 1.3, cy + 0.9, cz + 1.4, cx, cy + 0.3, cz + 2.5);
				ctx.waitTicks(10);
				ctx.takeScreenshot("bomu_i_fruit_au_sol");
				ctx.runOnClient(mc -> mc.gui.hud.toggle());
				server.runCommand("kill @e[type=minecraft:item]");
			}

			if (SCENES.contains("p")) {
				// gros plans des poses (de trois quarts avant)
				reset(ctx, server, false);
				camera(ctx, cx + 2.6, cy + 1.6, cz + 3.0, cx, cy + 1.0, cz);
				stills(ctx, server, 0, "bomu_p_nose", 5, 8, 10);
				reset(ctx, server, false);
				camera(ctx, cx + 2.6, cy + 1.6, cz + 3.0, cx, cy + 1.0, cz);
				stills(ctx, server, 1, "bomu_p_breath", 6, 11, 14);
				reset(ctx, server, true);
				camera(ctx, cx + 2.6, cy + 1.6, cz + 3.0, cx, cy + 1.0, cz);
				stills(ctx, server, 3, "bomu_p_kibaku", 15, 40, 49);
				reset(ctx, server, false);
				camera(ctx, cx + 6.0, cy + 1.8, cz + 6.0, cx, cy + 1.0, cz + 6.0);
				stills(ctx, server, 2, "bomu_p_kick", 2, 7, 11, 15, 17);
			}

			if (SCENES.contains("w")) {
				for (int pass = 0; pass < 2; pass++) {
					boolean haki = pass == 1;
					String tag = haki ? "haki" : "normal";
					reset(ctx, server, haki);
					summon(server, 0.0, 13.0);
					camera(ctx, cx - 7.5, cy + 2.6, cz + 3.5, cx, cy + 1.3, cz + 7.0);
					record(ctx, server, "nose_" + tag, 46, t -> {
						if (t == 1) {
							cast(server, 0);
						}
					});
					logTargets(server, "Nose Fancy Cannon (" + tag + ")");
				}
			}

			if (SCENES.contains("x")) {
				for (int pass = 0; pass < 2; pass++) {
					boolean haki = pass == 1;
					String tag = haki ? "haki" : "normal";
					reset(ctx, server, haki);
					summon(server, 0.0, 4.0);
					summon(server, 1.6, 7.0);
					summon(server, -1.4, 8.5);
					camera(ctx, cx + 7.5, cy + 4.0, cz - 3.5, cx, cy + 1.4, cz + 5.0);
					record(ctx, server, "breath_" + tag, 56, t -> {
						if (t == 1) {
							cast(server, 1);
						}
					});
					logTargets(server, "Breeze Breath Bomb (" + tag + ")");
				}
			}

			if (SCENES.contains("c")) {
				for (int pass = 0; pass < 2; pass++) {
					boolean haki = pass == 1;
					String tag = haki ? "haki" : "normal";
					reset(ctx, server, haki);
					summon(server, 0.0, 7.0);
					camera(ctx, cx - 8.5, cy + 2.4, cz + 3.0, cx, cy + 1.0, cz + 5.5);
					// la ruée déplace le joueur : tournage en temps réel (le joueur local ne bouge pas quand le monde est figé)
					recordLive(ctx, "kick_" + tag, 46, t -> {
						if (t == 1) {
							cast(server, 2);
						}
					});
					logTargets(server, "Bomu Kick (" + tag + ")");
				}
			}

			if (SCENES.contains("v")) {
				for (int pass = 0; pass < 2; pass++) {
					boolean haki = pass == 1;
					String tag = haki ? "haki" : "normal";
					reset(ctx, server, haki);
					summon(server, 3.0, 2.0);
					summon(server, -3.5, 1.0);
					summon(server, 0.5, 5.5);
					camera(ctx, cx - 13.0, cy + 5.0, cz - 10.0, cx, cy + 2.5, cz);
					record(ctx, server, "kibaku_" + tag, 100, t -> {
						if (t == 1) {
							cast(server, 3);
							server.runOnServer(s -> System.out.println("[BomuVisualTest] Kibaku en charge : " + BomuAbilities.charging(player(s))));
						}
					});
					logTargets(server, "Kibaku (" + tag + ")");
					logCrater(server, "Kibaku (" + tag + ")");
					// le cratère vu de plus haut
					camera(ctx, cx - 6.0, cy + 10.0, cz - 6.0, cx, cy - 1.0, cz);
					server.runOnServer(s -> {
						ServerPlayer p = player(s);
						p.teleportTo((ServerLevel) p.level(), cx + 9, cy, cz + 9, java.util.Set.of(), 0.0F, 5.0F, true);
					});
					ctx.waitTicks(10);
					ctx.takeScreenshot("bomu_v_" + tag + "_cratere");
				}
			}

			if (SCENES.contains("f")) {
				// 1re personne, barre des techniques visible (icônes W X C V)
				TestCamera.active = false;
				reset(ctx, server, false);
				summon(server, 0.5, 12.0);
				ctx.runOnClient(mc -> {
					mc.options.setCameraType(CameraType.FIRST_PERSON);
					mc.gui.hud.toggle();
				});
				ctx.waitTicks(5);
				ctx.takeScreenshot("bomu_f_barre");
				cast(server, 0);
				ctx.waitTicks(10);
				ctx.takeScreenshot("bomu_f_nose_tir");
				ctx.waitTicks(6);
				ctx.takeScreenshot("bomu_f_nose_impact");
				ctx.waitTicks(30);
				cast(server, 1);
				ctx.waitTicks(14);
				ctx.takeScreenshot("bomu_f_souffle");
				ctx.waitTicks(6);
				ctx.takeScreenshot("bomu_f_souffle_explosions");
				ctx.waitTicks(30);
				reset(ctx, server, false);
				cast(server, 3);
				ctx.waitTicks(35);
				ctx.takeScreenshot("bomu_f_kibaku_charge");
				ctx.waitTicks(17);
				ctx.takeScreenshot("bomu_f_kibaku_explosion");
				ctx.waitTicks(20);
				ctx.takeScreenshot("bomu_f_recharges");
				ctx.runOnClient(mc -> mc.gui.hud.toggle());
			}

			if (SCENES.contains("u")) {
				// vraies touches (AZERTY : W X C V = touches Z X C V du clavier QWERTY)
				reset(ctx, server, false);
				summon(server, 0.4, 10.0);
				camera(ctx, cx - 4.0, cy + 4.0, cz - 7.0, cx, cy + 1.6, cz + 4.0);
				ctx.runOnClient(mc -> {
					if (mc.gui.hud.isHidden()) {
						mc.gui.hud.toggle();
					}
				});
				ctx.waitTicks(10);
				ctx.takeScreenshot("bomu_u_barre_prete");
				ctx.getInput().pressKey(InputConstants.KEY_Z);
				ctx.waitTicks(4);
				logPose(server, "touche W (Z)", BomuPose.NOSE);
				ctx.waitTicks(10);
				ctx.takeScreenshot("bomu_u_touche_w");
				ctx.waitTicks(30);
				logTargets(server, "touche W (Z)");
				ctx.getInput().pressKey(InputConstants.KEY_X);
				ctx.waitTicks(4);
				logPose(server, "touche X", BomuPose.BREATH);
				ctx.waitTicks(16);
				ctx.takeScreenshot("bomu_u_touche_x");
				ctx.waitTicks(30);
				logTargets(server, "touche X");
				ctx.getInput().pressKey(InputConstants.KEY_C);
				ctx.waitTicks(2);
				logPose(server, "touche C", BomuPose.KICK_DASH);
				ctx.waitTicks(10);
				ctx.takeScreenshot("bomu_u_touche_c");
				ctx.waitTicks(30);
				logTargets(server, "touche C");
				ctx.getInput().pressKey(InputConstants.KEY_V);
				ctx.waitTicks(10);
				logPose(server, "touche V", BomuPose.KIBAKU_CHARGE);
				ctx.takeScreenshot("bomu_u_touche_v_charge");
				ctx.waitTicks(44);
				ctx.takeScreenshot("bomu_u_touche_v_explosion");
				ctx.waitTicks(20);
				ctx.takeScreenshot("bomu_u_recharges");
				ctx.runOnClient(mc -> {
					if (!mc.gui.hud.isHidden()) {
						mc.gui.hud.toggle();
					}
				});
			}
			TestCamera.active = false;
		}
	}

	/** Monde figé : on lance la technique puis on avance tick par tick, une capture à chaque tick demandé. */
	private static void stills(ClientGameTestContext ctx, TestServerContext server, int slot, String name, int... at) {
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
		cast(server, slot);
		int t = 0;
		for (int tick : at) {
			while (t < tick) {
				server.runCommand("tick step 1");
				ctx.waitTicks(2);
				t++;
			}
			ctx.waitTicks(2);
			ctx.takeScreenshot(name + "_t" + tick);
		}
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(80);
	}

	/** Images une par une en temps réel (une par tick, monde non figé) dans FRAMES/name. */
	private static void recordLive(ClientGameTestContext ctx, String name, int count, IntConsumer onFrame) {
		java.nio.file.Path dir = FRAMES.resolve(name);
		for (int t = 0; t < count; t++) {
			onFrame.accept(t);
			ctx.waitTicks(1);
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(java.util.Locale.ROOT, "f%03d", t)).withSize(960, 540).withDestinationDir(dir)
					.disableCounterPrefix());
		}
		ctx.waitTicks(20);
	}

	/** Images une par une (/tick freeze puis /tick step 1) dans FRAMES/name : de quoi monter un GIF au rythme réel. */
	private static void record(ClientGameTestContext ctx, TestServerContext server, String name, int count, IntConsumer onFrame) {
		java.nio.file.Path dir = FRAMES.resolve(name);
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
		for (int t = 0; t < count; t++) {
			onFrame.accept(t);
			server.runCommand("tick step 1");
			ctx.waitTicks(3);
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(java.util.Locale.ROOT, "f%03d", t)).withSize(960, 540).withDestinationDir(dir)
					.disableCounterPrefix());
		}
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(20);
	}

	private static java.util.List<Husk> husks(MinecraftServer s) {
		ServerPlayer p = player(s);
		return ((ServerLevel) p.level()).getEntitiesOfClass(Husk.class, p.getBoundingBox().inflate(60));
	}

	/** Journal : position et vie des cibles (200 au départ), et vie du lanceur. */
	private static void logTargets(TestServerContext server, String label) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			System.out.printf("[BomuVisualTest] %s : lanceur vie=%.1f/%.1f%n", label, p.getHealth(), p.getMaxHealth());
			for (Husk h : husks(s)) {
				System.out.printf("[BomuVisualTest] %s : cible (%.2f, %.2f, %.2f) depuis le centre, vie=%.1f (degats %.1f)%n", label, h.getX() - cx,
						h.getY() - cy, h.getZ() - cz, h.getHealth(), 200 - h.getHealth());
			}
		});
	}

	/** Journal : la touche a-t-elle lancé la bonne technique (pose du lanceur) ? */
	private static void logPose(TestServerContext server, String label, int expected) {
		server.runOnServer(s -> {
			int pose = BomuPose.pose(player(s));
			System.out.println("[BomuVisualTest] " + label + " : pose = " + pose + (pose == expected ? " -> OK" : " -> ERREUR (attendu " + expected + ")"));
		});
	}

	/** Journal : blocs du sol (herbe, terre) détruits autour du centre. */
	private static void logCrater(TestServerContext server, String label) {
		server.runOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
			int gone = 0;
			BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
			for (int dx = -9; dx <= 9; dx++) {
				for (int dz = -9; dz <= 9; dz++) {
					for (int y = 1; y <= 6; y++) {
						if (level.getBlockState(m.set(px + dx, py - y, pz + dz)).isAir()) {
							gone++;
						}
					}
				}
			}
			System.out.println("[BomuVisualTest] " + label + " : blocs du sol detruits = " + gone);
		});
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void cast(TestServerContext server, int slot) {
		server.runOnServer(s -> FruitAbilities.use(player(s), slot));
	}

	private static void camera(ClientGameTestContext ctx, double x, double y, double z, double tx, double ty, double tz) {
		TestCamera.lookAt(x, y, z, tx, ty, tz);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(2);
	}

	/** Cibles retirées, terrain refait, joueur au centre (regard vers +z), recharges remises à zéro, Haki selon haki. */
	private static void reset(ClientGameTestContext ctx, TestServerContext server, boolean haki) {
		server.runCommand("kill @e[type=minecraft:husk]");
		server.runCommand("kill @e[type=minecraft:item]");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			FruitAbilities.cancelActive(p);
			buildScene((ServerLevel) p.level());
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 5.0F, true);
			p.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
			p.setHealth(p.getMaxHealth());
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
				System.out.println("[BomuVisualTest] reserve de Haki non remise a zero : " + e);
			}
		});
		ctx.waitTicks(30);
	}

	private static void summon(TestServerContext server, double dx, double dz) {
		server.runCommand("summon minecraft:husk " + (cx + dx) + " " + cy + " " + (cz + dz)
				+ " {PersistenceRequired:1b,Silent:1b,NoAI:1b,Health:200f,attributes:[{id:\"minecraft:max_health\",base:200}]}");
	}

	/** Plaine d'herbe en hauteur (7 couches de terre pour voir les cratères), un muret de pierre au fond. Refaite à chaque scène. */
	private static void buildScene(ServerLevel level) {
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -30; dx <= 30; dx++) {
			for (int dz = -24; dz <= 34; dz++) {
				level.setBlock(m.set(px + dx, py - 1, pz + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
				for (int y = 2; y <= 8; y++) {
					level.setBlock(m.set(px + dx, py - y, pz + dz), Blocks.DIRT.defaultBlockState(), 2);
				}
				for (int y = 0; y <= 14; y++) {
					if (!level.getBlockState(m.set(px + dx, py + y, pz + dz)).isAir()) {
						level.setBlock(m, Blocks.AIR.defaultBlockState(), 2);
					}
				}
			}
		}
		for (int dx = -6; dx <= 6; dx++) {
			for (int y = 0; y <= 2; y++) {
				level.setBlock(m.set(px + dx, py + y, pz + 26), Blocks.STONE_BRICKS.defaultBlockState(), 2);
			}
		}
	}
}
