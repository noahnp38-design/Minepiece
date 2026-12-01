package minepiece.noah.test;

import java.util.function.IntConsumer;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.hie.HiePose;
import minepiece.noah.ability.hie.IceAgeConfig;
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
 * Hie Hie no Mi (Aokiji), en vrai dans le jeu, caméra fixe (TestCamera) :
 *  - i : le nouveau modèle du fruit (en main, dans l'inventaire) ;
 *  - w : Ice Block : Partisan — images pour GIF (sans Haki, avec Haki), vues fixes ;
 *  - x : Ice Time — saisie directe puis statue brisée par un coup, fente vers une cible plus loin, raté (éventail de givre) ;
 *  - c : Pheasant Beak — charge (touche maintenue), envol, impact, zone gelée ;
 *  - v : Ice Age — main au sol, onde de gel, pics, statues ;
 *  - l : protection Logia — flèches et coup de poing : le corps se brise et se ressoude (aucun dégât reçu) ;
 *  - f : 1re personne avec la barre des techniques (icônes) et images pour GIF ;
 *  - u : vraies touches du clavier W X C V (AZERTY : touches Z X C V du clavier QWERTY).
 * Variable d'environnement HIE_SCENES (ex. « wx ») : ne jouer que certaines scènes ; HIE_FRAMES : dossier des images.
 *   captures : build/run/clientGameTest/screenshots, préfixe hie_
 */
public class HieVisualTest implements FabricClientGameTest {
	private static double cx, cy, cz;
	private static final String SCENES = System.getenv().getOrDefault("HIE_SCENES", "iwxcvlfu");
	private static final java.nio.file.Path FRAMES = java.nio.file.Path.of(System.getenv().getOrDefault("HIE_FRAMES", "hie_frames"));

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
				p.setAttached(ModAttachments.FRUIT, DevilFruit.HIE_HIE_NO_MI);
				ServerLevel level = (ServerLevel) p.level();
				// loin du village de départ : sa zone sûre (80 blocs) interdit aux fruits de toucher au terrain
				cx = p.getBlockX() + 320.5;
				cy = 150;
				cz = p.getBlockZ() + 0.5;
				buildScene(level);
				p.teleportTo(level, cx, cy, cz, java.util.Set.of(), 0.0F, 5.0F, true);
				// le terrain gelé se remet vite en place entre deux scènes
				IceAgeConfig.get().restoreAfterTicks = 20;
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
				// le nouveau modèle du fruit : en main (1re personne, barre d'objets visible) puis en 3e personne
				reset(ctx, server, false);
				TestCamera.active = false;
				server.runOnServer(s -> player(s).getInventory().setItem(player(s).getInventory().getSelectedSlot(),
						new net.minecraft.world.item.ItemStack(minepiece.noah.item.ModItems.HIE_HIE_NO_MI)));
				ctx.runOnClient(mc -> {
					mc.options.setCameraType(CameraType.FIRST_PERSON);
					mc.gui.hud.toggle();
				});
				ctx.waitTicks(10);
				ctx.takeScreenshot("hie_i_fruit_en_main");
				camera(ctx, cx + 1.2, cy + 1.7, cz + 1.8, cx, cy + 1.1, cz);
				ctx.waitTicks(5);
				ctx.takeScreenshot("hie_i_fruit_3e_personne");
				ctx.runOnClient(mc -> mc.gui.hud.toggle());
				server.runOnServer(s -> player(s).getInventory().setItem(player(s).getInventory().getSelectedSlot(),
						net.minecraft.world.item.ItemStack.EMPTY));
			}

			if (SCENES.contains("w")) {
				// W : Ice Block : Partisan, image par image (de trois quarts arrière), sans puis avec Haki
				for (int pass = 0; pass < 2; pass++) {
					boolean haki = pass == 1;
					String tag = haki ? "haki" : "glace";
					reset(ctx, server, haki);
					summon(server, 1.0, 13.0);
					summon(server, -1.5, 16.0);
					camera(ctx, cx + 4.5, cy + 4.0, cz - 5.5, cx, cy + 2.0, cz + 7.0);
					record(ctx, server, "partisan_" + tag, 64, t -> {
						if (t == 1) {
							cast(server, 0);
						}
					});
					logTarget(server, "apres les six lances (" + tag + ")");
					// vue de côté : les lances plantées dans le sol après les cibles
					reset(ctx, server, haki);
					summon(server, 0.5, 11.0);
					camera(ctx, cx - 11.0, cy + 3.5, cz + 6.0, cx, cy + 2.0, cz + 6.0);
					cast(server, 0);
					shots(ctx, "hie_w_cote_" + tag, 4, 9, 13, 16, 20, 26, 40);
				}
			}

			if (SCENES.contains("x")) {
				// X : Ice Time — cible à portée de main : la glace la recouvre, statue, puis un coup la brise
				for (int pass = 0; pass < 2; pass++) {
					boolean haki = pass == 1;
					String tag = haki ? "haki" : "glace";
					reset(ctx, server, haki);
					summon(server, 0.0, 2.2);
					camera(ctx, cx - 4.6, cy + 2.2, cz + 1.0, cx, cy + 1.1, cz + 1.6);
					record(ctx, server, "ice_time_" + tag, 70, t -> {
						if (t == 1) {
							cast(server, 1);
						}
						if (t == 44) {
							// un coup sur la statue : elle vole en éclats
							server.runOnServer(s -> {
								ServerPlayer p = player(s);
								for (Husk h : husks(s)) {
									h.hurtServer((ServerLevel) p.level(), p.level().damageSources().playerAttack(p), 1.0F);
								}
							});
						}
						if (t == 30 || t == 52) {
							logTarget(server, t == 30 ? "statue (t30)" : "apres le coup (t52)");
						}
					});
				}
				// fente vers une cible à 5 blocs, puis la statue fond toute seule
				reset(ctx, server, false);
				summon(server, 0.0, 5.0);
				camera(ctx, cx - 7.0, cy + 2.4, cz + 2.5, cx, cy + 1.0, cz + 3.0);
				record(ctx, server, "ice_time_fente", 110, t -> {
					if (t == 1) {
						cast(server, 1);
					}
				});
				logTarget(server, "apres la fonte");
				// raté : rien devant, la main frappe le sol et le givre court en éventail
				reset(ctx, server, false);
				camera(ctx, cx + 3.5, cy + 4.5, cz - 4.0, cx, cy, cz + 4.0);
				record(ctx, server, "ice_time_rate", 46, t -> {
					if (t == 1) {
						cast(server, 1);
					}
				});
			}

			if (SCENES.contains("c")) {
				// C : Pheasant Beak — touche maintenue 34 ticks (le faisan grossit), relâchée : envol, impact, zone gelée
				for (int pass = 0; pass < 2; pass++) {
					boolean haki = pass == 1;
					String tag = haki ? "haki" : "glace";
					reset(ctx, server, haki);
					summon(server, 0.0, 26.0);
					summon(server, 3.0, 28.0);
					camera(ctx, cx - 15.0, cy + 4.5, cz + 11.0, cx, cy + 2.2, cz + 12.0);
					record(ctx, server, "pheasant_" + tag, 92, t -> {
						if (t == 1) {
							cast(server, 2);
						}
						if (t == 35) {
							server.runOnServer(s -> FruitAbilities.release(player(s), 2));
						}
					});
					ctx.waitTicks(10);
					camera(ctx, cx - 6.0, cy + 9.0, cz + 14.0, cx, cy, cz + 26.0);
					ctx.takeScreenshot("hie_c_zone_gelee_" + tag);
				}
				// gros plan du faisan pendant la charge (monde figé)
				reset(ctx, server, false);
				camera(ctx, cx + 6.5, cy + 3.5, cz + 2.0, cx, cy + 2.6, cz + 4.5);
				cast(server, 2);
				ctx.waitTicks(40);
				server.runCommand("tick freeze");
				ctx.waitTicks(3);
				ctx.takeScreenshot("hie_c_faisan_charge_cote");
				camera(ctx, cx - 2.0, cy + 4.5, cz + 14.0, cx, cy + 2.8, cz + 5.0);
				ctx.waitTicks(3);
				ctx.takeScreenshot("hie_c_faisan_charge_face");
				server.runCommand("tick unfreeze");
				server.runOnServer(s -> FruitAbilities.release(player(s), 2));
				ctx.waitTicks(60);
				thaw(ctx);
			}

			if (SCENES.contains("v")) {
				// V : Ice Age — main au sol, onde de gel (terrain, eau, pics), statues des créatures prises
				for (int pass = 0; pass < 2; pass++) {
					boolean haki = pass == 1;
					String tag = haki ? "haki" : "glace";
					reset(ctx, server, haki);
					summon(server, 3.0, 7.0);
					summon(server, -6.0, 12.0);
					summon(server, 9.0, -4.0);
					summon(server, -2.0, 21.0);
					camera(ctx, cx - 20.0, cy + 15.0, cz - 16.0, cx + 1.0, cy, cz + 5.0);
					record(ctx, server, "ice_age_" + tag, pass == 0 ? 96 : 60, t -> {
						if (t == 1) {
							cast(server, 3);
						}
					});
					camera(ctx, cx + 1.5, cy + 2.4, cz - 4.5, cx, cy + 1.0, cz + 6.0);
					ctx.takeScreenshot("hie_v_au_sol_" + tag);
					camera(ctx, cx - 3.0, cy + 26.0, cz + 2.0, cx, cy, cz + 2.5);
					ctx.takeScreenshot("hie_v_vue_du_ciel_" + tag);
					logTarget(server, "ice age " + tag);
					ctx.waitTicks(30);
					thaw(ctx);
				}
				// gros plan : accroupi, main au sol (préparation)
				reset(ctx, server, false);
				camera(ctx, cx + 3.0, cy + 1.6, cz + 2.0, cx, cy + 0.6, cz + 0.4);
				cast(server, 3);
				ctx.waitTicks(10);
				ctx.takeScreenshot("hie_v_main_au_sol");
				ctx.waitTicks(40);
				thaw(ctx);
			}

			if (SCENES.contains("l")) {
				// protection Logia : cinq flèches (tête, torse, bras gauche, bras droit, jambe droite) : les parties touchées
				// éclatent en morceaux de glace qui reviennent se souder. Image par image, de face puis de dos.
				for (int pass = 0; pass < 2; pass++) {
					boolean back = pass == 1;
					reset(ctx, server, false);
					double side = back ? -1.0 : 1.0;
					camera(ctx, cx + 0.35 * side, cy + 1.25, cz + 2.2 * side, cx, cy + 1.0, cz);
					record(ctx, server, back ? "logia_dos" : "logia_face", 26, t -> {
						if (t == 1) {
							server.runOnServer(s -> {
								ServerLevel level = (ServerLevel) player(s).level();
								double[][] shots = {{0.0, 1.76}, {0.05, 1.1}, {0.38, 1.18}, {-0.38, 1.0}, {-0.12, 0.42}};
								for (double[] sh : shots) {
									net.minecraft.world.entity.projectile.arrow.Arrow a = new net.minecraft.world.entity.projectile.arrow.Arrow(level,
											cx + sh[0], cy + sh[1], cz + 1.6, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), null);
									a.setDeltaMovement(0, 0, -1.5);
									level.addFreshEntity(a);
								}
							});
						}
					});
				}
				// gros plan figé du torse brisé
				reset(ctx, server, false);
				camera(ctx, cx + 0.5, cy + 1.4, cz + 2.4, cx, cy + 1.1, cz);
				float[] before = new float[1];
				server.runOnServer(s -> {
					ServerPlayer p = player(s);
					ServerLevel level = (ServerLevel) p.level();
					before[0] = p.getHealth();
					Husk h = net.minecraft.world.entity.EntityTypes.HUSK.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
					h.setPos(cx, cy, cz + 1.4);
					h.setNoAi(true);
					level.addFreshEntity(h);
					p.hurtServer(level, level.damageSources().mobAttack(h), 6.0F);
					h.discard();
				});
				ctx.waitTicks(3);
				server.runCommand("tick freeze");
				ctx.waitTicks(3);
				ctx.takeScreenshot("hie_l_coup_de_poing_brise");
				camera(ctx, cx - 1.6, cy + 1.3, cz + 1.4, cx, cy + 1.1, cz);
				ctx.waitTicks(3);
				ctx.takeScreenshot("hie_l_coup_de_poing_brise_cote");
				server.runCommand("tick unfreeze");
				ctx.waitTicks(25);
				ctx.takeScreenshot("hie_l_ressoude");
				server.runOnServer(s -> {
					ServerPlayer p = player(s);
					System.out.println("[HieVisualTest] vie avant " + before[0] + " apres " + p.getHealth()
							+ (p.getHealth() >= before[0] ? " -> le corps de glace a laisse passer les coups" : " -> ERREUR : degats recus"));
				});
			}

			if (SCENES.contains("f")) {
				// 1re personne, barre des techniques visible (icônes W X C V) : les quatre techniques
				TestCamera.active = false;
				reset(ctx, server, false);
				summon(server, 0.5, 12.0);
				ctx.runOnClient(mc -> {
					mc.options.setCameraType(CameraType.FIRST_PERSON);
					mc.gui.hud.toggle();
				});
				ctx.waitTicks(5);
				ctx.takeScreenshot("hie_f_barre");
				record(ctx, server, "fp_partisan", 40, t -> {
					if (t == 1) {
						cast(server, 0);
					}
				});
				reset(ctx, server, true);
				summon(server, 0.0, 2.3);
				cast(server, 1);
				ctx.waitTicks(8);
				ctx.takeScreenshot("hie_f_ice_time");
				ctx.waitTicks(20);
				ctx.takeScreenshot("hie_f_ice_time_statue_haki");
				ctx.waitTicks(70);
				reset(ctx, server, false);
				summon(server, 0.0, 24.0);
				record(ctx, server, "fp_pheasant", 70, t -> {
					if (t == 1) {
						cast(server, 2);
					}
					if (t == 32) {
						server.runOnServer(s -> FruitAbilities.release(player(s), 2));
					}
				});
				thaw(ctx);
				reset(ctx, server, false);
				summon(server, 2.0, 9.0);
				cast(server, 3);
				ctx.waitTicks(10);
				ctx.takeScreenshot("hie_f_ice_age_main");
				ctx.waitTicks(26);
				ctx.takeScreenshot("hie_f_ice_age_onde");
				ctx.waitTicks(30);
				thaw(ctx);
				ctx.runOnClient(mc -> mc.gui.hud.toggle());
			}

			if (SCENES.contains("u")) {
				// vraies touches (AZERTY : W X C V = touches Z X C V du clavier QWERTY)
				reset(ctx, server, false);
				summon(server, 0.4, 9.0);
				camera(ctx, cx - 3.0, cy + 4.0, cz - 7.0, cx, cy + 1.6, cz + 4.0);
				ctx.runOnClient(mc -> {
					if (mc.gui.hud.isHidden()) {
						mc.gui.hud.toggle();
					}
				});
				ctx.waitTicks(10);
				ctx.takeScreenshot("hie_u_barre_prete");
				ctx.getInput().pressKey(InputConstants.KEY_Z);
				ctx.waitTicks(4);
				logPose(server, "touche W (Z)", HiePose.PARTISAN);
				ctx.waitTicks(10);
				ctx.takeScreenshot("hie_u_touche_w");
				ctx.waitTicks(40);
				ctx.getInput().pressKey(InputConstants.KEY_X);
				ctx.waitTicks(2);
				logPose(server, "touche X", -1);
				ctx.waitTicks(30);
				ctx.getInput().holdKeyFor(InputConstants.KEY_C, 30);
				ctx.waitTicks(4);
				ctx.takeScreenshot("hie_u_touche_c_maintenue");
				ctx.waitTicks(30);
				ctx.getInput().pressKey(InputConstants.KEY_V);
				ctx.waitTicks(6);
				logPose(server, "touche V", HiePose.AGE);
				ctx.takeScreenshot("hie_u_touche_v");
				ctx.waitTicks(40);
				ctx.takeScreenshot("hie_u_recharges");
				ctx.runOnClient(mc -> {
					if (!mc.gui.hud.isHidden()) {
						mc.gui.hud.toggle();
					}
				});
			}
			TestCamera.active = false;
		}
	}

	/** Images une par une (/tick freeze puis /tick step 1) dans FRAMES/name : de quoi monter un GIF au rythme réel. */
	private static void record(ClientGameTestContext ctx, TestServerContext server, String name, int count, IntConsumer onFrame) {
		java.nio.file.Path dir = FRAMES.resolve(name);
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
		for (int t = 0; t < count; t++) {
			onFrame.accept(t);
			if (t == 6) {
				ctx.runOnClient(mc -> System.out.println("[HieVisualTest] " + name + " : couverture de Haki vue par le client = "
						+ minepiece.noah.client.haki.buso.BusoVisual.coverage(mc.player, 0.0F)));
			}
			server.runCommand("tick step 1");
			ctx.waitTicks(3);
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(java.util.Locale.ROOT, "f%03d", t)).withSize(960, 540).withDestinationDir(dir)
					.disableCounterPrefix());
		}
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(5);
	}

	/** Laisse fondre la zone gelée précédente (pics, terrain) : la scène suivante repart d'un terrain intact. */
	private static void thaw(ClientGameTestContext ctx) {
		ctx.waitTicks(270);
	}

	private static java.util.List<Husk> husks(MinecraftServer s) {
		ServerPlayer p = player(s);
		return ((ServerLevel) p.level()).getEntitiesOfClass(Husk.class, p.getBoundingBox().inflate(40));
	}

	/** Journal : position, vie et IA des cibles. */
	private static void logTarget(TestServerContext server, String label) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			for (Husk h : husks(s)) {
				System.out.printf("[HieVisualTest] %s : cible (%.2f, %.2f, %.2f) depuis le lanceur, vie=%.1f, gel=%d%n", label, h.getX() - p.getX(),
						h.getY() - p.getY(), h.getZ() - p.getZ(), h.getHealth(), h.getTicksFrozen());
			}
		});
	}

	/** Journal : quelle technique la touche a-t-elle lancée (pose du lanceur) ? expected -1 : n'importe quelle pose d'Ice Time. */
	private static void logPose(TestServerContext server, String label, int expected) {
		server.runOnServer(s -> {
			int pose = HiePose.pose(player(s));
			String name = switch (pose) {
				case HiePose.PARTISAN -> "Ice Block : Partisan";
				case HiePose.TIME_LUNGE, HiePose.TIME_GRAB, HiePose.TIME_MISS -> "Ice Time";
				case HiePose.AGE -> "Ice Age";
				default -> "aucune";
			};
			boolean ok = expected < 0 ? pose >= HiePose.TIME_LUNGE && pose <= HiePose.TIME_MISS : pose == expected;
			System.out.println("[HieVisualTest] " + label + " : technique lancee = " + name + (ok ? " -> OK" : " -> ERREUR"));
		});
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void cast(TestServerContext server, int slot) {
		server.runOnServer(s -> FruitAbilities.use(player(s), slot));
	}

	private static void shots(ClientGameTestContext ctx, String name, int... at) {
		int t = 0;
		for (int tick : at) {
			ctx.waitTicks(tick - t);
			t = tick;
			ctx.takeScreenshot(name + "_t" + tick);
		}
		ctx.waitTicks(20);
	}

	private static void camera(ClientGameTestContext ctx, double x, double y, double z, double tx, double ty, double tz) {
		TestCamera.lookAt(x, y, z, tx, ty, tz);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(2);
	}

	/** Cibles retirées, terrain refait, joueur au centre (regard vers +z), recharges remises à zéro, Haki selon haki. */
	private static void reset(ClientGameTestContext ctx, TestServerContext server, boolean haki) {
		server.runCommand("kill @e[type=minecraft:husk]");
		server.runCommand("kill @e[type=minecraft:arrow]");
		server.runCommand("kill @e[type=minecraft:item]");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			FruitAbilities.cancelActive(p);
			buildScene((ServerLevel) p.level());
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 5.0F, true);
			p.setHealth(p.getMaxHealth());
			p.setTicksFrozen(0);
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
				System.out.println("[HieVisualTest] reserve de Haki non remise a zero : " + e);
			}
		});
		ctx.waitTicks(30);
	}

	private static void summon(TestServerContext server, double dx, double dz) {
		server.runCommand("summon minecraft:husk " + (cx + dx) + " " + cy + " " + (cz + dz)
				+ " {PersistenceRequired:1b,Silent:1b,NoAI:1b,Health:200f,attributes:[{id:\"minecraft:max_health\",base:200}]}");
	}

	/** Grande plaine d'herbe en hauteur (assez large pour l'onde de l'Ice Age), un bassin d'eau, un rocher. Refaite à chaque scène. */
	private static void buildScene(ServerLevel level) {
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -42; dx <= 42; dx++) {
			for (int dz = -36; dz <= 44; dz++) {
				level.setBlock(m.set(px + dx, py - 1, pz + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
				for (int y = 2; y <= 4; y++) {
					level.setBlock(m.set(px + dx, py - y, pz + dz), Blocks.DIRT.defaultBlockState(), 2);
				}
				for (int y = 0; y <= 12; y++) {
					if (!level.getBlockState(m.set(px + dx, py + y, pz + dz)).isAir()) {
						level.setBlock(m, Blocks.AIR.defaultBlockState(), 2);
					}
				}
			}
		}
		// bassin d'eau à gauche (l'Ice Age le change en glace)
		for (int dx = 8; dx <= 16; dx++) {
			for (int dz = 2; dz <= 12; dz++) {
				level.setBlock(m.set(px + dx, py - 1, pz + dz), Blocks.WATER.defaultBlockState(), 2);
				level.setBlock(m.set(px + dx, py - 2, pz + dz), Blocks.WATER.defaultBlockState(), 2);
			}
		}
		// rocher à droite
		for (int dx = -14; dx <= -11; dx++) {
			for (int dz = 15; dz <= 18; dz++) {
				for (int y = 0; y <= (dx == -14 || dz == 18 ? 0 : 1); y++) {
					level.setBlock(m.set(px + dx, py + y, pz + dz), Blocks.STONE.defaultBlockState(), 2);
				}
			}
		}
	}
}
