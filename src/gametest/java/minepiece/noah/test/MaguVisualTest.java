package minepiece.noah.test;

import java.nio.file.Path;
import java.util.Locale;
import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.LogiaProtection;
import minepiece.noah.ability.magu.MaguLogia;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.HakiData;
import minepiece.noah.item.ModItems;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Magu Magu no Mi dans le vrai jeu, avec les vraies touches (AZERTY W X C V = touches Z X C V du clavier QWERTY) :
 *  - chaque technique filmée pas à pas (/tick freeze + /tick step : une image par tick, vidéo à vitesse réelle à 20 i/s),
 *    en gros plan (transformation du bras) puis en plan large (projectile, impact, flaques) ;
 *  - la 1re personne avec la barre des techniques ;
 *  - le passif Logia (coup qui traverse le corps, résistances, faiblesses), filmé pas à pas (scène m : lave qui coule puis
 *    refroidit), et les dégâts sur des cibles de 200 PV.
 * Images : MAGU_OUT (défaut : dossier magu_shots du répertoire de lancement). Scènes : MAGU_SCENES (défaut « wxcvfml »).
 */
public class MaguVisualTest implements FabricClientGameTest {
	private static double cx, cy, cz;
	private static final String SCENES = System.getenv().getOrDefault("MAGU_SCENES", "wxcvfml");
	private static final Path OUT = Path.of(System.getenv().getOrDefault("MAGU_OUT", "magu_shots"));
	private static final int W = 1280, H = 720;
	/** Épaisseur du sol de la scène (herbe, 3 de terre, puis pierre). */
	private static final int GROUND = 14;
	private static TestServerContext server;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			server = sp.getServer();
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
			server.runCommand("gamerule fire_spread_radius_around_player 0");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				p.setAttached(ModAttachments.FRUIT, DevilFruit.MAGU_MAGU_NO_MI);
				ServerLevel level = (ServerLevel) p.level();
				cx = p.getBlockX() + 360.5;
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
				// caméras de test fixes : la cinématique du Ryusei n'est filmée que dans la scène k
				minepiece.noah.client.ComfortConfig.get().cinematics = false;
				if (mc.gui.hud.isHidden()) {
					mc.gui.hud.toggle();
				}
			});

			if (SCENES.contains("d")) {
				// contrôle : pose figée en pleine technique, vue sous quatre angles (bras de magma, modèle tenu)
				poseStills(ctx, "d1_dai_funka", InputConstants.KEY_Z, 13);
				poseStills(ctx, "d2_inugami", InputConstants.KEY_X, 15);
				poseStills(ctx, "d3_meigo", InputConstants.KEY_C, 7);
				poseStills(ctx, "d4_ryusei", InputConstants.KEY_V, 20);
			}

			if (SCENES.contains("w")) {
				// W (touche Z) : Dai Funka
				reset(ctx, 4.0F);
				summon(0.0, 15.0);
				summon(2.5, 17.0);
				camera(ctx, cx + 2.6, cy + 2.0, cz + 2.4, cx - 0.2, cy + 1.3, cz + 0.6);
				filmKey(ctx, "w1_dai_funka_bras", InputConstants.KEY_Z, 24);
				// portée (version 2 : 55 blocs) : une seule cible, à 42 blocs
				reset(ctx, 0.8F); // visée à l'horizontale : à 4° vers le bas le tir touche le sol vers 22 blocs
				noWall();
				summon(0.0, 42.0);
				camera(ctx, cx - 16.0, cy + 4.5, cz + 10.0, cx, cy + 1.6, cz + 24.0);
				aim(ctx, 0.85F);   // visée sur le torse de la cible (0,85° vers le bas à 42 blocs)
				filmKey(ctx, "w2_dai_funka_tir", InputConstants.KEY_Z, 70);
				logTargets("Dai Funka (cible à 42 blocs)");
			}

			if (SCENES.contains("x")) {
				// X : Inugami Guren
				reset(ctx, 4.0F);
				summon(0.0, 13.0);
				camera(ctx, cx + 2.8, cy + 2.0, cz + 2.0, cx - 0.2, cy + 1.3, cz + 1.0);
				filmKey(ctx, "x1_inugami_bras", InputConstants.KEY_X, 22);
				// portée (version 2 : 45 blocs) : une seule cible, à 36 blocs
				reset(ctx, 0.9F); // visée à l'horizontale (cible à 36 blocs)
				noWall();
				summon(0.0, 36.0);
				camera(ctx, cx - 14.0, cy + 4.0, cz + 9.0, cx, cy + 1.5, cz + 21.0);
				aim(ctx, 0.95F);   // visée sur le torse de la cible (0,95° vers le bas à 36 blocs)
				filmKey(ctx, "x2_inugami_morsure", InputConstants.KEY_X, 60);
				logTargets("Inugami Guren (cible à 36 blocs)");
			}

			if (SCENES.contains("c")) {
				// C : Meigo (portée courte : cible à 3,5 blocs)
				reset(ctx, 6.0F);
				summon(0.0, 3.5);
				camera(ctx, cx - 4.5, cy + 2.0, cz + 1.6, cx, cy + 1.2, cz + 2.0);
				filmKey(ctx, "c1_meigo", InputConstants.KEY_C, 40);
				logTargets("Meigo");
			}

			if (SCENES.contains("v")) {
				// V : Ryusei Kazan, cibles réparties dans la zone visée
				reset(ctx, 18.0F);
				summon(0.0, 14.0);
				summon(-6.0, 16.0);
				summon(6.0, 12.0);
				summon(3.0, 22.0);
				summon(-4.0, 9.0);
				camera(ctx, cx + 3.0, cy + 2.2, cz - 3.0, cx, cy + 2.5, cz + 1.0);
				filmKey(ctx, "v1_ryusei_poings", InputConstants.KEY_V, 60);
				reset(ctx, 18.0F);
				summon(0.0, 14.0);
				summon(-6.0, 16.0);
				summon(6.0, 12.0);
				summon(3.0, 22.0);
				summon(-4.0, 9.0);
				// zone plus grande (rayon 26), nuages au-dessus : caméra plus loin et plus haut
				camera(ctx, cx - 34.0, cy + 11.0, cz - 16.0, cx, cy + 9.0, cz + 8.0);
				filmKey(ctx, "v2_ryusei_pluie", InputConstants.KEY_V, 240);
				logTargets("Ryusei Kazan");
				// la lave tombée reste et brûle : la zone vue de haut, puis au ras du sol, 5 s après la fin de la pluie
				ctx.waitTicks(60);
				camera(ctx, cx - 26.0, cy + 22.0, cz - 18.0, cx, cy, cz + 6.0);
				shot(ctx, "v3_zone_en_feu_vue_haute");
				camera(ctx, cx - 9.0, cy + 2.5, cz - 6.0, cx, cy + 1.0, cz + 6.0);
				shot(ctx, "v4_zone_en_feu_au_sol");
				ctx.waitTicks(120);
				shot(ctx, "v5_zone_en_feu_11s");
			}

			if (SCENES.contains("t")) {
				// terrain détruit : poing dans le muret (sans cible), tête de chien au sol, Meigo dans le sol, puis les
				// cratères du Ryusei Kazan ; chaque fois le décompte des blocs creusés / calcinés (journal)
				reset(ctx, 0.0F);
				camera(ctx, cx - 10.0, cy + 4.0, cz + 15.0, cx, cy + 1.5, cz + 26.0);
				aim(ctx, 0.0F);
				filmKey(ctx, "t1_dai_funka_mur", InputConstants.KEY_Z, 50);
				ctx.waitTicks(10);
				logTerrain("Dai Funka dans le muret");
				camera(ctx, cx - 3.5, cy + 2.5, cz + 19.0, cx, cy + 1.0, cz + 26.0);
				shot(ctx, "t1_trou_mur");

				reset(ctx, 10.0F);
				camera(ctx, cx - 8.0, cy + 5.0, cz + 2.0, cx, cy, cz + 9.0);
				filmKey(ctx, "t2_inugami_sol", InputConstants.KEY_X, 45);
				ctx.waitTicks(10);
				logTerrain("Inugami Guren au sol");
				camera(ctx, cx - 4.0, cy + 6.0, cz + 4.0, cx, cy - 2.0, cz + 9.0);
				shot(ctx, "t2_trou_inugami");

				reset(ctx, 50.0F);
				camera(ctx, cx - 4.5, cy + 2.5, cz - 1.0, cx, cy, cz + 1.8);
				filmKey(ctx, "t3_meigo_sol", InputConstants.KEY_C, 30);
				ctx.waitTicks(10);
				logTerrain("Meigo dans le sol");
				server.runOnServer(s -> player(s).teleportTo((ServerLevel) player(s).level(), cx - 3, cy, cz - 2, java.util.Set.of(), 0.0F, 0.0F, true));
				camera(ctx, cx - 2.0, cy + 4.5, cz - 1.0, cx, cy - 2.0, cz + 2.0);
				shot(ctx, "t3_trou_meigo");

				reset(ctx, 18.0F);
				summon(0.0, 14.0);
				summon(-6.0, 16.0);
				summon(6.0, 12.0);
				camera(ctx, cx - 30.0, cy + 16.0, cz - 12.0, cx, cy, cz + 12.0);
				filmKey(ctx, "t4_ryusei_crateres", InputConstants.KEY_V, 230);
				ctx.waitTicks(20);
				logTerrain("Ryusei Kazan");
				server.runCommand("kill @e[type=minecraft:husk]");
				server.runOnServer(s -> player(s).teleportTo((ServerLevel) player(s).level(), cx - 30, cy, cz - 20, java.util.Set.of(), 0.0F, 0.0F, true));
				ctx.waitTicks(10);
				// sous les nuages de fumée (ils sont vers +26) : vue plongeante, puis de biais
				camera(ctx, cx - 6.0, cy + 19.0, cz - 10.0, cx, cy - 2.0, cz + 12.0);
				shot(ctx, "t4_crateres_vue_haute");
				camera(ctx, cx - 24.0, cy + 9.0, cz - 6.0, cx, cy - 1.0, cz + 14.0);
				shot(ctx, "t4_crateres_vue_biais");
				// la lave visuelle (~20 s) a disparu : il reste les cratères, leur paroi calcinée et le bourrelet
				ctx.waitTicks(440);
				camera(ctx, cx - 14.0, cy + 4.0, cz + 2.0, cx, cy - 2.0, cz + 14.0);
				shot(ctx, "t4_crateres_apres_lave");
				camera(ctx, cx - 6.0, cy + 40.0, cz - 8.0, cx, cy, cz + 14.0);
				shot(ctx, "t4_crateres_apres_lave_vue_haute");
			}

			if (SCENES.contains("k")) {
				// cinématique du Ryusei Kazan : caméra du jeu (pas de caméra de test), départ en 1re personne ; on filme
				// au-delà de sa fin pour vérifier que la vue, les contrôles et l'interface sont rendus
				reset(ctx, 18.0F);
				summon(0.0, 14.0);
				summon(-6.0, 16.0);
				summon(6.0, 12.0);
				TestCamera.active = false;
				ctx.runOnClient(mc -> {
					minepiece.noah.client.ComfortConfig.get().cinematics = true;
					mc.options.setCameraType(CameraType.FIRST_PERSON);
				});
				ctx.waitTicks(3);
				filmKey(ctx, "k1_ryusei_cinematique", InputConstants.KEY_V, 96);
				ctx.runOnClient(mc -> log("caméra rendue : " + mc.options.getCameraType() + ", cinématique active : "
						+ minepiece.noah.client.cinematic.CinematicCamera.active()));
				ctx.runOnClient(mc -> minepiece.noah.client.ComfortConfig.get().cinematics = false);
			}

			if (SCENES.contains("f")) {
				// 1re personne avec la barre : les quatre vraies touches
				reset(ctx, 4.0F);
				summon(0.0, 12.0);
				TestCamera.active = false;
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
				ctx.waitTicks(5);
				shot(ctx, "f0_barre_prete");
				ctx.getInput().pressKey(InputConstants.KEY_Z);
				ctx.waitTicks(10);
				shot(ctx, "f1_dai_funka_bras_t10");
				ctx.waitTicks(7);
				shot(ctx, "f1_dai_funka_poing_t17");
				ctx.waitTicks(5);
				shot(ctx, "f1_dai_funka_tir_t22");
				ctx.waitTicks(60);
				reset(ctx, 4.0F);
				summon(0.0, 10.0);
				TestCamera.active = false;
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
				ctx.getInput().pressKey(InputConstants.KEY_X);
				ctx.waitTicks(15);
				shot(ctx, "f2_inugami_tete_t15");
				ctx.waitTicks(6);
				shot(ctx, "f2_inugami_lancer_t21");
				ctx.waitTicks(60);
				reset(ctx, 8.0F);
				summon(0.0, 3.5);
				TestCamera.active = false;
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
				ctx.getInput().pressKey(InputConstants.KEY_C);
				ctx.waitTicks(6);
				shot(ctx, "f3_meigo_main_t6");
				ctx.waitTicks(4);
				shot(ctx, "f3_meigo_impact_t10");
				ctx.waitTicks(60);
				reset(ctx, -10.0F);
				summon(0.0, 14.0);
				TestCamera.active = false;
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
				ctx.getInput().pressKey(InputConstants.KEY_V);
				ctx.waitTicks(30);
				shot(ctx, "f4_ryusei_poings_t30");
				ctx.waitTicks(10);
				shot(ctx, "f4_ryusei_coups_t40");
				server.runOnServer(s -> player(s).teleportTo((ServerLevel) player(s).level(), cx, cy, cz, java.util.Set.of(), 0.0F, 20.0F, true));
				ctx.waitTicks(60);
				shot(ctx, "f4_ryusei_pluie_t100");
				ctx.waitTicks(20);
				shot(ctx, "f5_recharges");
				ctx.waitTicks(80);
			}

			if (SCENES.contains("i")) {
				// icône du fruit (tools/MakeFruitIcon.java puis tools/AddOutline.java) : tenue en main, dans la barre et dans
				// l'inventaire, à côté d'autres fruits pour comparer
				reset(ctx, 12.0F);
				TestCamera.active = false;
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
				server.runOnServer(s -> {
					ServerPlayer p = player(s);
					p.getInventory().clearContent();
					p.getInventory().setItem(0, new ItemStack(ModItems.MAGU_MAGU_NO_MI));
					p.getInventory().setItem(1, new ItemStack(ModItems.MERA_MERA_NO_MI));
					p.getInventory().setItem(2, new ItemStack(ModItems.GOMU_GOMU_NO_MI));
					p.getInventory().setItem(3, new ItemStack(ModItems.DOKU_DOKU_NO_MI));
					p.getInventory().setItem(4, new ItemStack(ModItems.BOMU_BOMU_NO_MI));
					p.getInventory().setItem(9, new ItemStack(ModItems.MAGU_MAGU_NO_MI));
				});
				ctx.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(0));
				ctx.waitTicks(10);
				shot(ctx, "i1_magu_en_main");
				ctx.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
				ctx.waitTicks(10);
				shot(ctx, "i2_magu_inventaire");
				ctx.setScreen(() -> null);
				ctx.waitTicks(5);
			}

			if (SCENES.contains("m")) {
				// passif Logia filmé pas à pas : un coup traverse le torse (sortie devant), puis le bras gauche
				reset(ctx, 0.0F);
				camera(ctx, cx + 1.0, cy + 1.6, cz + 1.9, cx + 0.05, cy + 1.1, cz);
				filmLogia(ctx, "m1_logia_lave", 100);
				reset(ctx, 0.0F);
				camera(ctx, cx - 0.9, cy + 1.55, cz - 2.0, cx, cy + 1.1, cz);
				filmLogia(ctx, "m2_logia_lave_dos", 60);
			}

			if (SCENES.contains("l")) {
				// passif Logia : un coup traverse le torse -> magma ; puis résistances et faiblesses (journal)
				reset(ctx, 0.0F);
				camera(ctx, cx + 0.4, cy + 1.6, cz + 3.0, cx, cy + 1.2, cz);
				for (int i = 0; i < 3; i++) {
					final int k = i;
					server.runOnServer(s -> {
						ServerPlayer p = player(s);
						Vec3 at = p.position().add(k == 1 ? 0.35 : -0.1, k == 2 ? 1.6 : 1.1, -0.1);
						MaguLogia.passThrough(p, at, new Vec3(0, 0, 1));
					});
					ctx.waitTicks(3);
					shot(ctx, "l" + i + "_logia_magma");
				}
				ctx.waitTicks(25);
				shot(ctx, "l3_logia_referme");
				summon(1.5, 1.5);
				ctx.waitTicks(5);
				server.runOnServer(s -> {
					ServerPlayer p = player(s);
					ServerLevel level = (ServerLevel) p.level();
					Husk husk = husks(s).isEmpty() ? null : husks(s).get(0);
					DamageSource punch = husk == null ? level.damageSources().generic() : level.damageSources().mobAttack(husk);
					log("coup physique (mob) bloqué = " + LogiaProtection.blocks(p, punch));
					log("feu bloqué (immunité) = " + !net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DAMAGE.invoker()
							.allowDamage(p, level.damageSources().inFire(), 4.0F));
					log("lave bloquée (immunité) = " + !net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DAMAGE.invoker()
							.allowDamage(p, level.damageSources().lava(), 4.0F));
					log("vulnérable hors de l'eau = " + MaguLogia.vulnerable(p, punch));
					HakiData.setFlag(p, HakiData.F_ARM, false);
					if (husk != null) {
						log("Logia : un mob sans Haki traverse le corps = " + LogiaProtection.blocks(p, punch));
					}
					float before = p.getHealth();
					if (husk != null) {
						p.hurtServer(level, punch, 6.0F);
					}
					log("vie après coup de poing physique : " + before + " -> " + p.getHealth());
					p.igniteForSeconds(5);
				});
				ctx.waitTicks(30);
				server.runOnServer(s -> log("en feu après 30 ticks = " + player(s).isOnFire() + ", vie " + player(s).getHealth()));
				// faiblesse à l'eau : le joueur dans l'eau
				server.runOnServer(s -> {
					ServerPlayer p = player(s);
					ServerLevel level = (ServerLevel) p.level();
					BlockPos b = BlockPos.containing(cx + 5, cy, cz);
					level.setBlock(b, Blocks.WATER.defaultBlockState(), 3);
					level.setBlock(b.above(), Blocks.WATER.defaultBlockState(), 3);
					p.teleportTo(level, cx + 5, cy, cz, java.util.Set.of(), 0.0F, 0.0F, true);
				});
				camera(ctx, cx + 7.0, cy + 2.0, cz + 2.5, cx + 5, cy + 1.0, cz);
				ctx.waitTicks(12);
				shot(ctx, "l4_eau_vapeur");
				server.runOnServer(s -> {
					ServerPlayer p = player(s);
					ServerLevel level = (ServerLevel) p.level();
					Husk husk = husks(s).isEmpty() ? null : husks(s).get(0);
					DamageSource punch = husk == null ? level.damageSources().generic() : level.damageSources().mobAttack(husk);
					log("dans l'eau : vulnérable = " + MaguLogia.vulnerable(p, punch) + ", coup bloqué = " + LogiaProtection.blocks(p, punch));
				});
			}
			TestCamera.active = false;
			TestCamera.freezeWithWorld = false;
		}
	}

	private static void log(String s) {
		System.out.println("[MaguTest] " + s);
	}

	/** Appuie sur la touche, le monde figé, puis filme `ticks` ticks pas à pas (une image par tick). */
	private static void filmKey(ClientGameTestContext ctx, String name, int key, int ticks) {
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
		boolean trace = name.startsWith("w2") || name.startsWith("x2");
		if (trace) {
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				log(String.format(Locale.ROOT, "%s : visée du joueur (serveur) pitch %.2f yaw %.2f, oeil y%+.2f", name, p.getXRot(), p.getYRot(),
						p.getEyeY() - cy));
			});
		}
		ctx.getInput().pressKey(key);
		ctx.waitTicks(3);
		Path dir = OUT.resolve(name);
		for (int t = 0; t < ticks; t++) {
			server.runCommand("tick step 1");
			ctx.waitTicks(3);
			if (trace) {
				final int tt = t;
				ctx.runOnClient(mc -> traceShots(name, tt));
			}
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "f%04d", t)).withSize(W, H).withDestinationDir(dir)
					.disableCounterPrefix());
		}
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(3);
	}

	/** Passif Logia, monde figé, une image par tick : coup à travers le torse au tick 0, à travers le bras gauche au tick 26. */
	private static void filmLogia(ClientGameTestContext ctx, String name, int ticks) {
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
		Path dir = OUT.resolve(name);
		for (int t = 0; t < ticks; t++) {
			if (t == 0 || t == 26) {
				final boolean torso = t == 0;
				server.runOnServer(s -> {
					ServerPlayer p = player(s);
					Vec3 at = p.position().add(torso ? -0.05 : 0.36, torso ? 1.15 : 1.25, -0.1);
					MaguLogia.passThrough(p, at, new Vec3(0, 0, 1));
				});
			}
			server.runCommand("tick step 1");
			ctx.waitTicks(3);
			ctx.takeScreenshot(TestScreenshotOptions.of(String.format(Locale.ROOT, "f%04d", t)).withSize(W, H).withDestinationDir(dir)
					.disableCounterPrefix());
		}
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(3);
	}

	/** Lance la technique, fige le monde au tick `at`, photographie le joueur de face, de profil droit, de dos, de profil gauche. */
	private static void poseStills(ClientGameTestContext ctx, String name, int key, int at) {
		reset(ctx, 4.0F);
		camera(ctx, cx, cy + 1.6, cz + 4.5, cx, cy + 1.1, cz);
		TestCamera.freezeWithWorld = true;
		server.runCommand("tick freeze");
		ctx.waitTicks(3);
		ctx.getInput().pressKey(key);
		ctx.waitTicks(3);
		for (int t = 0; t < at; t++) {
			server.runCommand("tick step 1");
			ctx.waitTicks(3);
		}
		double[][] eyes = {{0, 4.5}, {-4.5, 0.6}, {0.3, -4.5}, {4.5, 0.6}};
		String[] tags = {"face", "droite", "dos", "gauche"};
		for (int i = 0; i < 4; i++) {
			TestCamera.lookAt(cx + eyes[i][0], cy + 1.9, cz + eyes[i][1], cx, cy + 1.1, cz + 0.4);
			ctx.waitTicks(3);
			ctx.takeScreenshot(TestScreenshotOptions.of(name + "_" + tags[i]).withSize(960, 540).withDestinationDir(OUT).disableCounterPrefix());
		}
		server.runCommand("tick unfreeze");
		TestCamera.freezeWithWorld = false;
		ctx.waitTicks(40);
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		ctx.takeScreenshot(TestScreenshotOptions.of(name).withSize(1600, 900).withDestinationDir(OUT).disableCounterPrefix());
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	/** Regard du joueur fixé côté client (c'est lui qui renvoie sa rotation au serveur) : plein +z, pitch donné. */
	private static void aim(ClientGameTestContext ctx, float pitch) {
		ctx.runOnClient(mc -> {
			mc.player.setYRot(0.0F);
			mc.player.setXRot(pitch);
			mc.player.yRotO = 0.0F;
			mc.player.xRotO = pitch;
			mc.player.setYHeadRot(0.0F);
		});
		ctx.waitTicks(3);
	}

	private static void camera(ClientGameTestContext ctx, double x, double y, double z, double tx, double ty, double tz) {
		TestCamera.lookAt(x, y, z, tx, ty, tz);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(2);
	}

	private static java.util.List<Husk> husks(MinecraftServer s) {
		ServerLevel level = (ServerLevel) player(s).level();
		return level.getEntitiesOfClass(Husk.class, new AABB(cx - 40, cy - 20, cz - 40, cx + 40, cy + 30, cz + 60), e -> true);
	}

	private static void logTargets(String label) {
		server.runOnServer(s -> {
			StringBuilder b = new StringBuilder(label + " :");
			for (Husk h : husks(s)) {
				b.append(String.format(Locale.ROOT, " cible (x%+.0f z%+.0f) %.1f/200", h.getX() - cx, h.getZ() - cz, h.getHealth()));
			}
			if (husks(s).isEmpty()) {
				b.append(" aucune cible restante");
			}
			log(b.toString());
		});
	}

	/** Cibles retirées, terrain refait, joueur au centre (regard vers +z), recharges remises à zéro. */
	private static void reset(ClientGameTestContext ctx, float pitch) {
		server.runCommand("kill @e[type=minecraft:husk]");
		server.runCommand("kill @e[type=minecraft:item]");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			FruitAbilities.cancelActive(p);
			buildScene((ServerLevel) p.level());
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, pitch, true);
			p.setDeltaMovement(Vec3.ZERO);
			p.setHealth(p.getMaxHealth());
			p.getFoodData().setFoodLevel(20);
			p.clearFire();
			FruitAbilities.resetCooldowns(p);
		});
		ctx.waitTicks(40);
		// effets de la scène précédente effacés (roches, taches, fumée) : chaque scène part d'un décor propre
		ctx.runOnClient(mc -> minepiece.noah.client.magu.MaguFx.clear());
		ctx.waitTicks(2);
	}

	/** Relevé de contrôle : position des projectiles côté client (par rapport au joueur), pour vérifier la portée réelle. */
	private static void traceShots(String name, int t) {
		try {
			java.lang.reflect.Field f = minepiece.noah.client.magu.MaguFx.class.getDeclaredField("SHOTS");
			f.setAccessible(true);
			for (Object shot : ((java.util.Map<?, ?>) f.get(null)).values()) {
				java.lang.reflect.Field pf = shot.getClass().getDeclaredField("net");
				pf.setAccessible(true);
				Vec3 at = (Vec3) pf.get(shot);
				if (at != null) {
					log(String.format(Locale.ROOT, "%s t%02d : projectile x%+.1f y%+.2f z%+.1f", name, t, at.x - cx, at.y - cy, at.z - cz));
				}
			}
		} catch (ReflectiveOperationException e) {
			log("relevé impossible : " + e);
		}
	}

	/** Décompte du terrain de la scène : blocs creusés (sol et muret), blocs calcinés, blocs de débris posés sur le sol. */
	private static void logTerrain(String label) {
		server.runOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
			int dug = 0, scorched = 0, magma = 0, rim = 0, wall = 0;
			BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
			for (int dx = -36; dx <= 36; dx++) {
				for (int dz = -24; dz <= 48; dz++) {
					for (int y = -GROUND; y <= -1; y++) {
						var st = level.getBlockState(m.set(px + dx, py + y, pz + dz));
						if (st.isAir()) {
							dug++;
						} else if (!st.is(Blocks.DIRT) && !st.is(Blocks.GRASS_BLOCK) && !st.is(Blocks.STONE)) {
							scorched++;
							if (st.is(Blocks.MAGMA_BLOCK)) {
								magma++;
							}
						}
					}
					for (int y = 0; y <= 4; y++) {
						var st = level.getBlockState(m.set(px + dx, py + y, pz + dz));
						if (!st.isAir() && !st.is(Blocks.STONE_BRICKS)) {
							rim++;
						}
					}
				}
			}
			for (int dx = -6; dx <= 6; dx++) {
				for (int y = 0; y <= 3; y++) {
					if (!level.getBlockState(m.set(px + dx, py + y, pz + 26)).is(Blocks.STONE_BRICKS)) {
						wall++;
					}
				}
			}
			log(String.format(Locale.ROOT, "terrain après %s : %d blocs de sol creusés, %d calcinés (dont %d magma), %d débris posés, "
					+ "muret : %d/52 blocs détruits", label, dug, scorched, magma, rim, wall));
		});
	}

	/** Retire le muret du fond (à 26 blocs) : les tirs de portée doivent pouvoir passer. */
	private static void noWall() {
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		server.runCommand("fill " + (px - 6) + " " + py + " " + (pz + 26) + " " + (px + 6) + " " + (py + 3) + " " + (pz + 26) + " minecraft:air");
	}

	private static void summon(double dx, double dz) {
		server.runCommand("summon minecraft:husk " + (cx + dx) + " " + cy + " " + (cz + dz)
				+ " {PersistenceRequired:1b,Silent:1b,NoAI:1b,Health:200f,attributes:[{id:\"minecraft:max_health\",base:200}]}");
	}

	/** Plaine d'herbe en hauteur, un muret de pierre au fond. Refaite à chaque scène. */
	private static void buildScene(ServerLevel level) {
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -36; dx <= 36; dx++) {
			for (int dz = -24; dz <= 48; dz++) {
				level.setBlock(m.set(px + dx, py - 1, pz + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
				// vrai sol épais (terre puis pierre) : les cratères ne traversent pas l'île
				for (int y = 2; y <= GROUND; y++) {
					level.setBlock(m.set(px + dx, py - y, pz + dz), (y <= 4 ? Blocks.DIRT : Blocks.STONE).defaultBlockState(), 2);
				}
				for (int y = 0; y <= 30; y++) {
					if (!level.getBlockState(m.set(px + dx, py + y, pz + dz)).isAir()) {
						level.setBlock(m, Blocks.AIR.defaultBlockState(), 2);
					}
				}
			}
		}
		for (int dx = -6; dx <= 6; dx++) {
			for (int y = 0; y <= 3; y++) {
				level.setBlock(m.set(px + dx, py + y, pz + 26), Blocks.STONE_BRICKS.defaultBlockState(), 2);
			}
		}
	}
}
