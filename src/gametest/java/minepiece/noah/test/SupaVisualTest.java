package minepiece.noah.test;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.supa.SupaAbilities;
import minepiece.noah.ability.supa.SupaPose;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.HakiData;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.level.block.Blocks;

/**
 * Supa Supa no Mi (style Daz Bones), en vrai dans le jeu (caméra fixe TestCamera) :
 *  - p : gros plans des poses et du corps (peau d'acier de Spider, lames d'avant-bras et doigts-lames, scies de Spiral
 *    Hollow), monde figé, sans puis avec Haki ;
 *  - w : Spider (coup encaissé, l'attaquant se coupe) ; x : Sparkling Daisy (coupes en éventail, mur tranché) ;
 *    c : Atomic Spar (zone réduite en miettes, normal puis Haki) ; v : Spiral Hollow (ruée, mur déchiqueté) ;
 *  - f : 1re personne avec la barre des techniques ;
 *  - u : vraies touches du clavier W X C V (AZERTY : Z X C V du clavier QWERTY), W deux fois (sortie de la garde).
 * Variable d'environnement SUPA_SCENES (ex. « wc ») : ne jouer que certaines scènes.
 *   captures : build/run/clientGameTest/screenshots (préfixe supa_)
 */
public class SupaVisualTest implements FabricClientGameTest {
	private static double cx, cy, cz;
	private static final String SCENES = System.getenv().getOrDefault("SUPA_SCENES", "pwxcvfu");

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
				p.setAttached(ModAttachments.FRUIT, DevilFruit.SUPA_SUPA_NO_MI);
				ServerLevel level = (ServerLevel) p.level();
				cx = p.getBlockX() + 320.5;   // loin du village de départ (zone protégée)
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

			if (SCENES.contains("p")) {
				for (int pass = 0; pass < 2; pass++) {
					boolean haki = pass == 1;
					String tag = haki ? "haki" : "normal";
					reset(ctx, server, haki);
					camera(ctx, cx + 2.2, cy + 1.6, cz + 2.6, cx, cy + 1.1, cz);
					stills(ctx, server, 0, "supa_p_spider_" + tag, 8);
					server.runOnServer(s -> FruitAbilities.use(player(s), 0));   // sortie de la garde
					reset(ctx, server, haki);
					camera(ctx, cx + 2.4, cy + 1.7, cz + 2.4, cx, cy + 1.3, cz);
					stills(ctx, server, 2, "supa_p_spar_" + tag, 8, 12);
				}
				reset(ctx, server, false);
				camera(ctx, cx + 2.4, cy + 1.6, cz + 2.6, cx, cy + 1.1, cz);
				stills(ctx, server, 1, "supa_p_daisy", 3, 6, 11);
				// gros plan sur l'avant-bras et les doigts-lames
				reset(ctx, server, false);
				camera(ctx, cx - 1.3, cy + 1.9, cz + 1.4, cx - 0.2, cy + 1.6, cz + 0.3);
				stills(ctx, server, 2, "supa_p_lames_gros_plan", 7);
			}

			if (SCENES.contains("w")) {
				reset(ctx, server, false);
				summon(server, 0.0, 1.6);
				camera(ctx, cx + 3.5, cy + 1.8, cz + 2.0, cx, cy + 1.1, cz + 0.6);
				cast(server, 0);
				ctx.waitTicks(8);
				// la cible frappe 3 fois le joueur en garde (coups de 10)
				for (int i = 0; i < 3; i++) {
					server.runOnServer(s -> {
						ServerPlayer p = player(s);
						Husk h = husks(s).get(0);
						float before = p.getHealth();
						p.setInvulnerableTime(0);
						p.hurtServer((ServerLevel) p.level(), p.level().damageSources().mobAttack(h), 10.0F);
						System.out.printf("[SupaVisualTest] Spider : coup de 10 -> le joueur perd %.2f (garde=%s)%n", before - p.getHealth(),
								SupaAbilities.guarding(p));
					});
					ctx.waitTicks(i == 0 ? 2 : 6);
					if (i == 0) {
						ctx.takeScreenshot("supa_w_spider_coup_encaisse");
					}
				}
				logTargets(server, "Spider (l'attaquant s'est coupe)");
				ctx.waitTicks(10);
				ctx.takeScreenshot("supa_w_spider_garde");
				ctx.waitTicks(80);
				server.runOnServer(s -> System.out.println("[SupaVisualTest] Spider fini apres 5 s : garde=" + SupaAbilities.guarding(player(s))));
			}

			if (SCENES.contains("x")) {
				for (int pass = 0; pass < 2; pass++) {
					boolean haki = pass == 1;
					String tag = haki ? "haki" : "normal";
					reset(ctx, server, haki);
					summon(server, 0.0, 4.0);
					summon(server, 5.0, 11.0);
					summon(server, -6.0, 13.0);
					wall(server, 16, 9, 6);
					camera(ctx, cx - 9.0, cy + 7.0, cz - 5.0, cx, cy + 1.0, cz + 10.0);
					cast(server, 1);
					ctx.waitTicks(10);
					ctx.takeScreenshot("supa_x_daisy_" + tag + "_ruee");
					ctx.waitTicks(2);
					ctx.takeScreenshot("supa_x_daisy_" + tag + "_coupes");
					ctx.waitTicks(3);
					ctx.takeScreenshot("supa_x_daisy_" + tag + "_coupes_2");
					ctx.waitTicks(30);
					ctx.takeScreenshot("supa_x_daisy_" + tag + "_mur_tranche");
					logTargets(server, "Sparkling Daisy (" + tag + ")");
					logWall(server, "Sparkling Daisy (" + tag + ")", 16, 9, 6);
				}
			}

			if (SCENES.contains("c")) {
				for (int pass = 0; pass < 2; pass++) {
					boolean haki = pass == 1;
					String tag = haki ? "haki" : "normal";
					reset(ctx, server, haki);
					summon(server, 0.0, 3.5);
					summon(server, 2.5, 7.0);
					wall(server, 6, 9, 4);
					camera(ctx, cx - 9.0, cy + 5.0, cz - 3.0, cx, cy + 1.8, cz + 6.0);
					ctx.takeScreenshot("supa_c_spar_" + tag + "_avant");
					cast(server, 2);
					ctx.waitTicks(8);
					ctx.takeScreenshot("supa_c_spar_" + tag + "_bras_croises");
					ctx.waitTicks(4);
					ctx.takeScreenshot("supa_c_spar_" + tag + "_coupes");
					ctx.waitTicks(3);
					ctx.takeScreenshot("supa_c_spar_" + tag + "_coupes_2");
					ctx.waitTicks(30);
					ctx.takeScreenshot("supa_c_spar_" + tag + "_en_miettes");
					logTargets(server, "Atomic Spar (" + tag + ")");
					logWall(server, "Atomic Spar (" + tag + ")", 6, 9, 4);
				}
			}

			if (SCENES.contains("v")) {
				for (int pass = 0; pass < 2; pass++) {
					boolean haki = pass == 1;
					String tag = haki ? "haki" : "normal";
					reset(ctx, server, haki);
					summon(server, 0.0, 4.0);
					wall(server, 12, 7, 3);
					camera(ctx, cx - 3.2, cy + 2.0, cz + 2.2, cx, cy + 1.2, cz + 4.2);
					cast(server, 3);
					ctx.waitTicks(4);
					ctx.takeScreenshot("supa_v_spiral_" + tag + "_scies");
					ctx.waitTicks(6);
					ctx.takeScreenshot("supa_v_spiral_" + tag + "_rafale");
					ctx.waitTicks(10);
					ctx.takeScreenshot("supa_v_spiral_" + tag + "_mur");
					ctx.waitTicks(25);
					logTargets(server, "Spiral Hollow (" + tag + ")");
					logWall(server, "Spiral Hollow (" + tag + ")", 12, 7, 3);
				}
			}

			if (SCENES.contains("f")) {
				TestCamera.active = false;
				reset(ctx, server, false);
				summon(server, 0.5, 6.0);
				ctx.runOnClient(mc -> {
					mc.options.setCameraType(CameraType.FIRST_PERSON);
					mc.gui.hud.toggle();
				});
				ctx.waitTicks(5);
				ctx.takeScreenshot("supa_f_barre");
				cast(server, 2);
				ctx.waitTicks(7);
				ctx.takeScreenshot("supa_f_spar_bras_croises");
				ctx.waitTicks(5);
				ctx.takeScreenshot("supa_f_spar_coupes");
				ctx.waitTicks(30);
				reset(ctx, server, false);
				cast(server, 3);
				ctx.waitTicks(6);
				ctx.takeScreenshot("supa_f_spiral_scies");
				ctx.waitTicks(40);
				ctx.takeScreenshot("supa_f_recharges");
				ctx.runOnClient(mc -> mc.gui.hud.toggle());
			}

			if (SCENES.contains("u")) {
				// vraies touches (AZERTY : W X C V = touches Z X C V du clavier QWERTY)
				reset(ctx, server, false);
				summon(server, 0.4, 3.0);
				camera(ctx, cx - 5.0, cy + 4.0, cz - 6.0, cx, cy + 1.4, cz + 4.0);
				ctx.runOnClient(mc -> {
					if (mc.gui.hud.isHidden()) {
						mc.gui.hud.toggle();
					}
				});
				ctx.waitTicks(10);
				ctx.takeScreenshot("supa_u_barre_prete");
				ctx.getInput().pressKey(InputConstants.KEY_Z);
				ctx.waitTicks(6);
				logPose(server, "touche W (Z)", SupaPose.SPIDER);
				ctx.takeScreenshot("supa_u_touche_w_spider");
				ctx.getInput().pressKey(InputConstants.KEY_Z);
				ctx.waitTicks(4);
				server.runOnServer(s -> System.out.println("[SupaVisualTest] W une 2e fois : garde=" + SupaAbilities.guarding(player(s))
						+ (SupaAbilities.guarding(player(s)) ? " -> ERREUR" : " -> OK (sortie de la garde)")));
				ctx.getInput().pressKey(InputConstants.KEY_X);
				ctx.waitTicks(2);
				logPose(server, "touche X", SupaPose.DAISY_WIND);
				ctx.waitTicks(10);
				ctx.takeScreenshot("supa_u_touche_x");
				ctx.waitTicks(30);
				logTargets(server, "touche X");
				reset(ctx, server, false);
				summon(server, 0.4, 5.0);
				ctx.getInput().pressKey(InputConstants.KEY_C);
				ctx.waitTicks(6);
				logPose(server, "touche C", SupaPose.SPAR_CROSS);
				ctx.waitTicks(6);
				ctx.takeScreenshot("supa_u_touche_c");
				ctx.waitTicks(30);
				logTargets(server, "touche C");
				reset(ctx, server, false);
				summon(server, 0.4, 5.0);
				ctx.getInput().pressKey(InputConstants.KEY_V);
				ctx.waitTicks(6);
				logPose(server, "touche V", SupaPose.SPIRAL);
				ctx.takeScreenshot("supa_u_touche_v");
				ctx.waitTicks(36);
				logTargets(server, "touche V");
				ctx.takeScreenshot("supa_u_recharges");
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
		ctx.waitTicks(40);
	}

	private static java.util.List<Husk> husks(MinecraftServer s) {
		ServerPlayer p = player(s);
		return ((ServerLevel) p.level()).getEntitiesOfClass(Husk.class, p.getBoundingBox().inflate(60));
	}

	private static void logTargets(TestServerContext server, String label) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			System.out.printf("[SupaVisualTest] %s : lanceur (%.2f, %.2f, %.2f) vie=%.1f%n", label, p.getX() - cx, p.getY() - cy, p.getZ() - cz,
					p.getHealth());
			for (Husk h : husks(s)) {
				System.out.printf("[SupaVisualTest] %s : cible (%.2f, %.2f, %.2f), degats %.1f%n", label, h.getX() - cx, h.getY() - cy,
						h.getZ() - cz, 200 - h.getHealth());
			}
		});
	}

	private static void logPose(TestServerContext server, String label, int expected) {
		server.runOnServer(s -> {
			int pose = SupaPose.pose(player(s));
			System.out.println("[SupaVisualTest] " + label + " : pose = " + pose + (pose == expected ? " -> OK" : " -> ERREUR (attendu " + expected + ")"));
		});
	}

	/** Journal : blocs du mur (dz, largeur w, hauteur h, épaisseur 2) tranchés. */
	private static void logWall(TestServerContext server, String label, int dz, int w, int h) {
		server.runOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
			int gone = 0, total = 0;
			BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
			for (int dx = -w / 2; dx <= w / 2; dx++) {
				for (int y = 0; y < h; y++) {
					for (int k = 0; k < 2; k++) {
						total++;
						if (level.getBlockState(m.set(px + dx, py + y, pz + dz + k)).isAir()) {
							gone++;
						}
					}
				}
			}
			System.out.println("[SupaVisualTest] " + label + " : blocs du mur tranches = " + gone + " / " + total);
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
				System.out.println("[SupaVisualTest] reserve de Haki non remise a zero : " + e);
			}
		});
		ctx.waitTicks(30);
	}

	private static void summon(TestServerContext server, double dx, double dz) {
		server.runCommand("summon minecraft:husk " + (cx + dx) + " " + cy + " " + (cz + dz)
				+ " {PersistenceRequired:1b,Silent:1b,NoAI:1b,Health:200f,attributes:[{id:\"minecraft:max_health\",base:200}]}");
	}

	/** Mur de terre et de planches (largeur w, hauteur h, 2 d'épaisseur) à dz devant le joueur. */
	private static void wall(TestServerContext server, int dz, int w, int h) {
		server.runOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
			BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
			for (int dx = -w / 2; dx <= w / 2; dx++) {
				for (int y = 0; y < h; y++) {
					for (int k = 0; k < 2; k++) {
						level.setBlock(m.set(px + dx, py + y, pz + dz + k),
								(dx + y) % 3 == 0 ? Blocks.OAK_PLANKS.defaultBlockState() : Blocks.STONE_BRICKS.defaultBlockState(), 2);
					}
				}
			}
		});
	}

	/** Plaine d'herbe en hauteur, refaite à chaque scène (murs effacés). */
	private static void buildScene(ServerLevel level) {
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -24; dx <= 24; dx++) {
			for (int dz = -16; dz <= 34; dz++) {
				level.setBlock(m.set(px + dx, py - 1, pz + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
				for (int y = 2; y <= 4; y++) {
					level.setBlock(m.set(px + dx, py - y, pz + dz), Blocks.DIRT.defaultBlockState(), 2);
				}
				for (int y = 0; y <= 10; y++) {
					if (!level.getBlockState(m.set(px + dx, py + y, pz + dz)).isAir()) {
						level.setBlock(m, Blocks.AIR.defaultBlockState(), 2);
					}
				}
			}
		}
	}
}
