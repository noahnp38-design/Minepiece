package minepiece.noah.test;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.mochi.MochiPose;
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
 * Mochi Mochi no Mi (Katakuri), en vrai dans le jeu, caméra fixe (TestCamera) :
 *  - Z Poing de Mochi, C Fusillade, X Rivière, V Buzz Cut sur des cibles, à plusieurs instants, en mochi blanc puis avec
 *    le Haki de l'Armement (poings et masses noirs) ;
 *  - vues à la 1re personne (Haki) avec la barre des techniques ;
 *  - scène « u » : vraies touches du clavier, C lance la Fusillade et V lance Buzz Cut ;
 *  - protection Logia : un coup et une flèche traversent le corps par un trou de mochi (aucun dégât reçu).
 * Variable d'environnement MOCHI_SCENES (ex. « z », « zv », « xc ») : ne jouer que certaines scènes.
 *   captures : build/run/clientGameTest/screenshots, préfixe mo_
 */
public class MochiVisualTest implements FabricClientGameTest {
	private static double cx, cy, cz;
	private static final String SCENES = System.getenv().getOrDefault("MOCHI_SCENES", "zvxcfh");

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
				p.setAttached(ModAttachments.FRUIT, DevilFruit.MOCHI_MOCHI_NO_MI);
				ServerLevel level = (ServerLevel) p.level();
				// loin du village de départ : sa zone sûre (80 blocs) interdit aux fruits de toucher au terrain
				cx = p.getBlockX() + 300.5;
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

			if (SCENES.contains("m")) {
				// gros plans du poing de mochi, monde figé (/tick freeze) : élan puis impact, blanc puis Haki
				for (int pass = 0; pass < 2; pass++) {
					boolean haki = pass == 1;
					String tag = haki ? "_haki" : "_blanc";
					reset(ctx, server, haki);
					summon(server, 0.4, 7.5);
					camera(ctx, cx - 4.0, cy + 2.2, cz + 2.0, cx, cy + 1.5, cz + 2.0);
					cast(server, 0);
					ctx.waitTicks(6);
					server.runCommand("tick freeze");
					ctx.waitTicks(2);
					closeUp(ctx, "mo_gros_elan" + tag, cx - 0.45, cy + 1.75, cz + 1.7, 3.4);
					server.runCommand("tick unfreeze");
					ctx.waitTicks(6);
					server.runCommand("tick freeze");
					ctx.waitTicks(2);
					closeUp(ctx, "mo_gros_impact" + tag, cx + 0.3, cy + 1.1, cz + 5.6, 4.2);
					server.runCommand("tick unfreeze");
					ctx.waitTicks(40);
				}
			}

			for (int pass = 0; pass < 2; pass++) {
				boolean haki = pass == 1;
				String tag = haki ? "_haki" : "_blanc";
				if (SCENES.contains("z")) {
					// Z : Poing de Mochi (vue de côté)
					reset(ctx, server, haki);
					summon(server, 0.4, 7.5);
					camera(ctx, cx - 7.0, cy + 2.6, cz + 2.4, cx, cy + 1.4, cz + 4.0);
					cast(server, 0);
					shots(ctx, "mo_z" + tag, 2, 5, 8, 10, 12, 15, 19, 24);
					// Z de trois quarts arrière (le poing vu par-dessus l'épaule)
					reset(ctx, server, haki);
					summon(server, 0.4, 8.0);
					camera(ctx, cx + 2.6, cy + 2.4, cz - 3.4, cx, cy + 1.5, cz + 5.0);
					cast(server, 0);
					shots(ctx, "mo_z_dos" + tag, 6, 11, 13);
				}
				if (SCENES.contains("v")) {
					// C : Fusillade de Mochi (de trois quarts arrière, en hauteur)
					reset(ctx, server, haki);
					summon(server, 0, 10);
					camera(ctx, cx - 9.5, cy + 6.0, cz - 8.5, cx, cy + 2.4, cz + 3.0);
					cast(server, 2);
					shots(ctx, "mo_v" + tag, 6, 12, 18, 24, 31, 40, 50, 56, 60, 64, 66, 68, 70, 78, 86);
					// V de côté
					reset(ctx, server, haki);
					summon(server, 0, 10);
					camera(ctx, cx - 14.0, cy + 3.5, cz + 4.0, cx, cy + 2.6, cz + 4.0);
					cast(server, 2);
					shots(ctx, "mo_v_cote" + tag, 26, 45, 62, 65, 67, 69);
					// V de face (derrière la cible) : les anneaux autour du joueur, les poings qui arrivent
					reset(ctx, server, haki);
					summon(server, 0, 10);
					camera(ctx, cx + 3.5, cy + 3.2, cz + 15.0, cx, cy + 2.4, cz);
					cast(server, 2);
					shots(ctx, "mo_v_face" + tag, 20, 30, 41, 58, 66);
				}
				if (SCENES.contains("x")) {
					// X : Rivière de Mochi (en hauteur, de côté)
					reset(ctx, server, haki);
					summon(server, 1.0, 6.0);
					summon(server, -1.6, 9.5);
					summon(server, 0.8, 13.0);
					camera(ctx, cx - 8.5, cy + 6.5, cz + 1.0, cx, cy, cz + 8.0);
					cast(server, 1);
					shots(ctx, "mo_x" + tag, 4, 9, 14, 19, 24, 28, 31, 34, 37, 42, 50, 62);
					// X de face, au ras du sol
					reset(ctx, server, haki);
					summon(server, 0.5, 7.0);
					summon(server, -1.5, 10.0);
					camera(ctx, cx + 4.0, cy + 1.6, cz + 15.0, cx, cy + 0.6, cz + 5.0);
					cast(server, 1);
					shots(ctx, "mo_x_face" + tag, 14, 22, 26, 30, 35);
				}
				if (SCENES.contains("c")) {
					// V : Buzz Cut Mochi (vue large pour la rotation) : coup de poing, le poing colle et gonfle, trois tours à plat,
					// montée jusqu'à la verticale (haut dans le ciel), pied planté, coup de marteau, cratère, rétraction (coup de
					// poing à 11, poing collé 11..19, tours 25..85, montée 85..107, arrêt en haut 107..114, impact 119, fin 145)
					reset(ctx, server, haki);
					summon(server, 0.3, 6.0);
					summon(server, 4.0, 2.5);
					camera(ctx, cx - 20.0, cy + 12.0, cz - 12.0, cx + 0.5, cy + 5.0, cz + 3.0);
					cast(server, 3);
					logTarget(server, "debut");
					shots(ctx, "mo_c" + tag, 4, 8, 12, 15, 17, 21, 28, 40, 52, 64, 74, 80, 86, 92, 98, 104, 108, 112, 115, 118, 121, 126, 140);
					// C de côté, plus près (rotation : la cible suit vraiment le bras)
					reset(ctx, server, haki);
					summon(server, 0.3, 6.0);
					camera(ctx, cx - 25.0, cy + 7.0, cz + 3.0, cx, cy + 7.0, cz + 3.0);
					cast(server, 3);
					int[] at = {10, 16, 22, 34, 50, 66, 76, 82, 88, 96, 104, 110, 114, 117, 120, 126};
					int prev = 0;
					for (int tk : at) {
						ctx.waitTicks(tk - prev);
						prev = tk;
						ctx.takeScreenshot("mo_c_cote" + tag + "_t" + tk);
						if (tk >= 16 && tk <= 120) {
							logTarget(server, (tk < 25 ? "poing colle t" : tk < 85 ? "tours a plat t" : tk < 107 ? "montee t" : tk < 114 ? "verticale t" : "ecrasement t") + tk);
						}
					}
					ctx.waitTicks(30);
					logTarget(server, "apres ecrasement");
				}
			}

			if (SCENES.contains("f")) {
				// 1re personne avec le Haki : Z, V, C, barre des techniques visible
				TestCamera.active = false;
				reset(ctx, server, true);
				summon(server, 0, 7);
				ctx.runOnClient(mc -> {
					mc.options.setCameraType(CameraType.FIRST_PERSON);
					mc.gui.hud.toggle();
				});
				ctx.waitTicks(5);
				cast(server, 0);
				ctx.waitTicks(4);
				ctx.takeScreenshot("mo_fp_z_elan");
				ctx.waitTicks(5);
				ctx.takeScreenshot("mo_fp_z_impact");
				ctx.waitTicks(30);
				reset(ctx, server, true);
				summon(server, 0, 10);
				cast(server, 2);
				ctx.waitTicks(24);
				ctx.takeScreenshot("mo_fp_v_rafale");
				ctx.waitTicks(42);
				ctx.takeScreenshot("mo_fp_v_final");
				ctx.waitTicks(40);
				reset(ctx, server, true);
				summon(server, 0, 6);
				cast(server, 3);
				ctx.waitTicks(8);
				ctx.takeScreenshot("mo_fp_c_masse");
				ctx.waitTicks(22);
				ctx.takeScreenshot("mo_fp_c_rotation");
				ctx.waitTicks(90);
				ctx.takeScreenshot("mo_fp_c_ecrase");
				ctx.waitTicks(30);
				reset(ctx, server, false);
				summon(server, 0, 7);
				cast(server, 1);
				ctx.waitTicks(26);
				ctx.takeScreenshot("mo_fp_x_riviere");
				ctx.waitTicks(50);
				ctx.runOnClient(mc -> mc.gui.hud.toggle());
			}

			if (SCENES.contains("s")) {
				// Buzz Cut image par image (/tick freeze puis /tick step 1) : de quoi monter un GIF fidèle au rythme réel
				// (20 images par seconde de jeu). Vue large de trois quarts, blanc puis Haki ; puis vue de côté (Haki).
				java.nio.file.Path out = java.nio.file.Path.of(System.getenv().getOrDefault("MOCHI_FRAMES", "mochi_frames"));
				double[][] cams = {{cx + 2.0, cy + 6.0, cz - 11.0, cx, cy + 3.5, cz + 3.0}, {cx - 24.0, cy + 6.5, cz + 3.0, cx, cy + 6.5, cz + 3.0},
						{cx - 6.5, cy + 2.2, cz + 3.0, cx, cy + 1.4, cz + 3.0}, {cx + 9.0, cy + 7.0, cz - 3.0, cx, cy + 0.5, cz + 8.0}};
				// de dos (comme la caméra du jeu : le corps ne tourne pas, seul le mochi tourne), de côté, gros plan de la
				// saisie (coup de poing qui colle puis gonfle), le cratère (vue plongeante sur le point d'impact)
				String[] runs = {"blanc_dos", "haki_dos", "haki_cote", "haki_saisie", "haki_cratere"};
				int[] camOf = {0, 0, 1, 2, 3};
				int[] frames = {150, 150, 150, 36, 175};
				for (int r = 0; r < runs.length; r++) {
					boolean haki = r > 0;
					double[] cam = cams[camOf[r]];
					reset(ctx, server, haki);
					summon(server, 0.3, 6.0);
					camera(ctx, cam[0], cam[1], cam[2], cam[3], cam[4], cam[5]);
					TestCamera.freezeWithWorld = true;
					server.runCommand("tick freeze");
					ctx.waitTicks(3);
					cast(server, 3);
					java.nio.file.Path dir = out.resolve(runs[r]);
					for (int t = 0; t < frames[r]; t++) {
						server.runCommand("tick step 1");
						ctx.waitTicks(3);
						ctx.takeScreenshot(net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions
								.of(String.format(java.util.Locale.ROOT, "f%03d", t)).withSize(960, 540).withDestinationDir(dir).disableCounterPrefix());
					}
					server.runCommand("tick unfreeze");
					TestCamera.freezeWithWorld = false;
					ctx.waitTicks(20);
					if (runs[r].equals("haki_cratere")) {
						// vrai cratère : sol sous le point d'impact (8 blocs devant), puis le sol intact à côté pour comparer
						logBlocks(server, "cratere : sol autour de l'impact", -3, -3, 5, 3, -1, 11);
						logBlocks(server, "sol intact de meme taille (a gauche)", -13, -3, 5, -7, -1, 11);
						logTarget(server, "cible apres le cratere");
					}
				}
			}

			if (SCENES.contains("o")) {
				// la rotation détruit les blocs qu'elle touche (mur de pierre, arbre, pilier de briques) au lieu de s'arrêter
				java.nio.file.Path out = java.nio.file.Path.of(System.getenv().getOrDefault("MOCHI_FRAMES", "mochi_frames"));
				reset(ctx, server, true);
				obstacles(server);
				summon(server, 0.3, 6.0);
				ctx.waitTicks(5);
				logBlocks(server, "obstacles avant (mur, arbre, pilier)", -9, 0, -9, 7, 5, 2);
				camera(ctx, cx - 2.0, cy + 12.0, cz - 13.5, cx, cy + 1.0, cz - 1.0);
				ctx.takeScreenshot("mo_o_obstacles_avant");
				TestCamera.freezeWithWorld = true;
				server.runCommand("tick freeze");
				ctx.waitTicks(3);
				cast(server, 3);
				java.nio.file.Path dir = out.resolve("haki_obstacles");
				for (int t = 0; t < 130; t++) {
					server.runCommand("tick step 1");
					ctx.waitTicks(3);
					ctx.takeScreenshot(net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions
							.of(String.format(java.util.Locale.ROOT, "f%03d", t)).withSize(960, 540).withDestinationDir(dir).disableCounterPrefix());
				}
				server.runCommand("tick unfreeze");
				TestCamera.freezeWithWorld = false;
				ctx.waitTicks(40);
				logBlocks(server, "obstacles apres", -9, 0, -9, 7, 5, 2);
				logTarget(server, "cible apres les obstacles");
				logOwner(server, "obstacles");
				// une fois la poussière retombée : les obstacles troués, puis le cratère vu de près
				server.runCommand("kill @e[type=minecraft:husk]");
				ctx.waitTicks(80);
				ctx.takeScreenshot("mo_o_obstacles_apres");
				camera(ctx, cx + 5.5, cy + 7.0, cz + 2.5, cx, cy - 1.5, cz + 8.0);
				ctx.takeScreenshot("mo_o_cratere_final");
				camera(ctx, cx - 0.5, cy + 9.0, cz + 8.5, cx, cy - 2.0, cz + 8.0);
				ctx.takeScreenshot("mo_o_cratere_dessus");
			}

			if (SCENES.contains("p")) {
				// Buzz Cut image par image à la 1re personne (Haki) : la caméra ne tourne pas, la masse passe devant à
				// chaque tour, puis s'abat devant le joueur
				java.nio.file.Path out = java.nio.file.Path.of(System.getenv().getOrDefault("MOCHI_FRAMES", "mochi_frames"));
				TestCamera.active = false;
				reset(ctx, server, true);
				summon(server, 0.3, 6.0);
				ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
				TestCamera.freezeWithWorld = true;
				server.runCommand("tick freeze");
				ctx.waitTicks(3);
				cast(server, 3);
				java.nio.file.Path dir = out.resolve("haki_fp");
				for (int t = 0; t < 150; t++) {
					server.runCommand("tick step 1");
					ctx.waitTicks(3);
					ctx.takeScreenshot(net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions
							.of(String.format(java.util.Locale.ROOT, "f%03d", t)).withSize(960, 540).withDestinationDir(dir).disableCounterPrefix());
				}
				server.runCommand("tick unfreeze");
				TestCamera.freezeWithWorld = false;
				ctx.waitTicks(20);
			}

			if (SCENES.contains("k")) {
				// gros plans figés de Buzz Cut : le bras sort de l'épaule (préparation), la masse tient la cible (rotation),
				// l'écrasement (compression) ; blanc puis Haki
				for (int pass = 0; pass < 2; pass++) {
					boolean haki = pass == 1;
					String tag = haki ? "_haki" : "_blanc";
					reset(ctx, server, haki);
					summon(server, 0.3, 6.0);
					camera(ctx, cx - 6.0, cy + 2.5, cz + 2.0, cx, cy + 1.8, cz + 1.0);
					cast(server, 3);
					int[] freezeAt = {10, 60, 110, 121};
					String[] names = {"prep", "rotation", "verticale", "ecrasement"};
					int prev = 0;
					for (int i = 0; i < freezeAt.length; i++) {
						ctx.waitTicks(freezeAt[i] - prev);
						prev = freezeAt[i];
						server.runCommand("tick freeze");
						ctx.waitTicks(2);
						double[] f = focus(server, i);
						closeUp(ctx, "mo_k_" + names[i] + tag, f[0], f[1], f[2], i == 0 ? 4.0 : i == 2 ? 17.0 : i == 3 ? 10.0 : 7.5);
						server.runCommand("tick unfreeze");
						ctx.waitTicks(1);
						prev += 1;
					}
					ctx.waitTicks(40);
				}
			}

			if (SCENES.contains("g")) {
				// 1re personne, Buzz Cut avec et sans Haki : préparation, rotation, levée, écrasement
				TestCamera.active = false;
				for (int pass = 0; pass < 2; pass++) {
					boolean haki = pass == 1;
					String tag = haki ? "_haki" : "_blanc";
					reset(ctx, server, haki);
					summon(server, 0, 6);
					ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
					ctx.waitTicks(3);
					cast(server, 3);
					int[] at = {7, 12, 18, 30, 50, 70, 80, 92, 104, 112, 117, 120, 126, 140};
					int prev = 0;
					for (int tk : at) {
						ctx.waitTicks(tk - prev);
						prev = tk;
						ctx.takeScreenshot("mo_g_fp" + tag + "_t" + tk);
					}
					ctx.waitTicks(30);
				}
			}

			if (SCENES.contains("i")) {
				// interruptions : cible tuée en pleine rotation, cible supprimée (comme une déconnexion), mur sur la
				// trajectoire, technique annulée ; à chaque fois la cible doit être relâchée (gravité, déplacement rendus)
				camera(ctx, cx - 13.0, cy + 9.5, cz - 10.0, cx, cy + 2.4, cz + 1.0);
				// 1. cible tuée
				reset(ctx, server, false);
				summon(server, 0.3, 6.0);
				cast(server, 3);
				ctx.waitTicks(40);
				server.runCommand("kill @e[type=minecraft:husk]");
				ctx.waitTicks(3);
				ctx.takeScreenshot("mo_i_cible_tuee");
				ctx.waitTicks(25);
				logOwner(server, "cible tuee");
				// 2. cible supprimée du monde (équivalent serveur d'une déconnexion)
				reset(ctx, server, false);
				summon(server, 0.3, 6.0);
				cast(server, 3);
				ctx.waitTicks(45);
				server.runOnServer(s -> ((ServerLevel) player(s).level()).getEntitiesOfClass(Husk.class, player(s).getBoundingBox().inflate(20))
						.forEach(h -> h.discard()));
				ctx.waitTicks(25);
				logOwner(server, "cible supprimee");
				// 3. mur sur la trajectoire de la rotation : la cible s'y écrase, la prise se termine
				reset(ctx, server, false);
				wall(server, true);
				summon(server, 0.3, 6.0);
				cast(server, 3);
				ctx.waitTicks(30);
				ctx.takeScreenshot("mo_i_mur_a");
				ctx.waitTicks(4);
				ctx.takeScreenshot("mo_i_mur_b");
				ctx.waitTicks(20);
				logTarget(server, "apres mur");
				logOwner(server, "mur");
				wall(server, false);
				// 4. technique annulée (mort, malédiction, fruit retiré passent par le même nettoyage)
				reset(ctx, server, false);
				summon(server, 0.3, 6.0);
				cast(server, 3);
				ctx.waitTicks(45);
				server.runOnServer(s -> FruitAbilities.cancelActive(player(s)));
				ctx.waitTicks(3);
				ctx.takeScreenshot("mo_i_annulee");
				ctx.waitTicks(25);
				logTarget(server, "apres annulation");
				logOwner(server, "annulee");
			}

			if (SCENES.contains("d")) {
				// le Haki s'arrête en pleine Fusillade : le noir se retire en douceur des poings (aucun clignotement)
				reset(ctx, server, true);
				summon(server, 0, 10);
				camera(ctx, cx + 3.5, cy + 3.2, cz + 15.0, cx, cy + 2.4, cz);
				cast(server, 2);
				ctx.waitTicks(28);
				ctx.takeScreenshot("mo_d_haki_actif");
				server.runOnServer(s -> {
					ServerPlayer p = player(s);
					HakiData.setFlag(p, HakiData.F_ARM, false);
					p.setAttached(ModAttachments.HAKI_ARM_TIME, p.level().getGameTime());
				});
				ctx.waitTicks(6);
				ctx.takeScreenshot("mo_d_haki_se_retire");
				ctx.waitTicks(16);
				ctx.takeScreenshot("mo_d_haki_coupe");
				ctx.waitTicks(60);
			}

			if (SCENES.contains("u")) {
				// vraies touches du clavier (comme un joueur) : C lance la Fusillade, V lance Buzz Cut ; barre des
				// techniques visible (icônes, touches, recharges : Fusillade 45 s sur C, Buzz Cut 17 s sur V)
				reset(ctx, server, false);
				summon(server, 0.4, 7.5);
				camera(ctx, cx - 3.0, cy + 4.0, cz - 7.0, cx, cy + 1.6, cz + 3.0);
				ctx.runOnClient(mc -> {
					if (mc.gui.hud.isHidden()) {
						mc.gui.hud.toggle();
					}
				});
				ctx.waitTicks(10);
				ctx.takeScreenshot("mo_u_barre_prete");
				ctx.getInput().pressKey(InputConstants.KEY_C);
				ctx.waitTicks(30);
				logPose(server, "touche C", MochiPose.FUSILLADE);
				ctx.takeScreenshot("mo_u_touche_c");
				ctx.waitTicks(90);
				ctx.getInput().pressKey(InputConstants.KEY_V);
				ctx.waitTicks(8);
				logPose(server, "touche V", MochiPose.BUZZ);
				ctx.waitTicks(42);
				ctx.takeScreenshot("mo_u_touche_v");
				ctx.waitTicks(110);   // Buzz Cut dure 145 ticks : attendre sa fin avant de vérifier
				ctx.takeScreenshot("mo_u_recharges");
				logOwner(server, "apres les deux touches");
				ctx.runOnClient(mc -> {
					if (!mc.gui.hud.isHidden()) {
						mc.gui.hud.toggle();
					}
				});
			}

			if (SCENES.contains("h")) {
				// protection Logia, fidèle à l'anime : là où les coups touchent, un trou s'ouvre ; la peau du joueur reste, seul
				// le bord du trou devient du mochi. Trois flèches à trois endroits (milieu du torse, épaule gauche, flanc
				// droit) : trois trous en même temps. Image par image, de face puis de dos.
				java.nio.file.Path out = java.nio.file.Path.of(System.getenv().getOrDefault("MOCHI_FRAMES", "mochi_frames"));
				for (int pass = 0; pass < 2; pass++) {
					boolean back = pass == 1;
					reset(ctx, server, false);
					double side = back ? -1.0 : 1.0;
					camera(ctx, cx + 0.35 * side, cy + 1.25, cz + 2.9 * side, cx, cy + 0.95, cz);
					TestCamera.freezeWithWorld = true;
					server.runCommand("tick freeze");
					ctx.waitTicks(3);
					server.runOnServer(s -> {
						ServerLevel level = (ServerLevel) player(s).level();
						double[][] shots = {{0.0, 1.76}, {0.05, 1.1}, {0.38, 1.18}, {-0.38, 1.0}, {-0.12, 0.42}};   // tête, torse, bras gauche, bras droit, jambe droite (décalage vers la gauche du joueur, hauteur)
						for (double[] sh : shots) {
							net.minecraft.world.entity.projectile.arrow.Arrow a = new net.minecraft.world.entity.projectile.arrow.Arrow(level, cx + sh[0],
									cy + sh[1], cz + 1.6, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), null);
							a.setDeltaMovement(0, 0, -1.5);
							level.addFreshEntity(a);
						}
					});
					java.nio.file.Path dir = out.resolve(back ? "trou_dos" : "trou_face");
					for (int t = 0; t < 22; t++) {
						server.runCommand("tick step 1");
						ctx.waitTicks(3);
						ctx.takeScreenshot(net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions
								.of(String.format(java.util.Locale.ROOT, "f%03d", t)).withSize(960, 540).withDestinationDir(dir).disableCounterPrefix());
						if (t == 4) {
							server.runOnServer(s -> {
								java.util.List<Long> hs = player(s).getAttached(ModAttachments.MOCHI_HOLE);
								StringBuilder b = new StringBuilder();
								for (long h : hs == null ? java.util.List.<Long>of() : hs) {
									b.append(String.format(java.util.Locale.ROOT, " (%s : x %.2f, y %.2f, rayon %.2f)", new String[] {"tete", "torse", "bras droit", "bras gauche", "jambe droite", "jambe gauche"}[minepiece.noah.ability.mochi.MochiAbilities.holePart(h)], minepiece.noah.ability.mochi.MochiAbilities.holeX(h),
											minepiece.noah.ability.mochi.MochiAbilities.holeY(h), minepiece.noah.ability.mochi.MochiAbilities.holeR(h)));
								}
								System.out.println("[MochiVisualTest] trous ouverts : " + (hs == null ? 0 : hs.size()) + b);
							});
						}
						if (t == 6 && !back) {
							// gros plans du torse, trous grands ouverts (monde figé), puis retour à la vue des images
							closeUp(ctx, "mo_trou_gros_plan", cx, cy + 1.0, cz, 2.1);
							camera(ctx, cx + 0.35 * side, cy + 1.25, cz + 2.9 * side, cx, cy + 0.95, cz);
						}
					}
					server.runCommand("tick unfreeze");
					TestCamera.freezeWithWorld = false;
					ctx.waitTicks(10);
				}
				// coup de poing d'un husk : il passe aussi par un trou, sans dégâts
				reset(ctx, server, false);
				camera(ctx, cx + 0.2, cy + 1.4, cz + 3.2, cx, cy + 1.1, cz);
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
				ctx.waitTicks(2);
				ctx.takeScreenshot("mo_trou_ouvert");
				ctx.waitTicks(4);
				ctx.takeScreenshot("mo_trou_plein");
				ctx.waitTicks(9);
				ctx.takeScreenshot("mo_trou_referme");
				ctx.waitTicks(20);
				server.runOnServer(s -> {
					ServerPlayer p = player(s);
					System.out.println("[MochiVisualTest] vie avant " + before[0] + " après " + p.getHealth()
							+ (p.getHealth() >= before[0] ? " -> le corps de mochi a laissé passer les coups" : " -> ERREUR : dégâts reçus"));
				});
			}
			TestCamera.active = false;
		}
	}

	/** Journal : position, gravité, engluement et vie de la cible (husk). */
	private static void logTarget(TestServerContext server, String label) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			for (Husk h : ((ServerLevel) p.level()).getEntitiesOfClass(Husk.class, p.getBoundingBox().inflate(30))) {
				var speed = h.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
				boolean stuck = speed != null && speed.getModifier(minepiece.noah.MinePiece.id("mochi_sticky")) != null;
				System.out.printf("[MochiVisualTest] %s : cible (%.2f, %.2f, %.2f) depuis le lanceur (%.2f, %.2f, %.2f), sans gravite=%s, engluee=%s, vie=%.1f%n",
						label, h.getX(), h.getY(), h.getZ(), h.getX() - p.getX(), h.getY() - p.getY(), h.getZ() - p.getZ(), h.isNoGravity(), stuck,
						h.getHealth());
			}
		});
	}

	/** Journal : le lanceur est-il bien libéré (pose effacée, plus planté au sol) ? */
	private static void logOwner(TestServerContext server, String label) {
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			var speed = p.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
			boolean anchored = speed != null && speed.getModifier(minepiece.noah.MinePiece.id("mochi_anchor")) != null;
			System.out.println("[MochiVisualTest] " + label + " : pose du lanceur=" + p.getAttached(ModAttachments.MOCHI_POSE) + ", plante au sol="
					+ anchored + (anchored || p.getAttached(ModAttachments.MOCHI_POSE) != null ? " -> ERREUR" : " -> OK, technique terminee proprement"));
		});
	}

	/** Journal : quelle technique la touche a-t-elle lancée (pose du lanceur) ? */
	private static void logPose(TestServerContext server, String label, int expected) {
		server.runOnServer(s -> {
			int pose = MochiPose.pose(player(s));
			String name = switch (pose) {
				case MochiPose.PUNCH -> "Poing de Mochi";
				case MochiPose.RIVER -> "Riviere de Mochi";
				case MochiPose.BUZZ -> "Buzz Cut Mochi";
				case MochiPose.FUSILLADE -> "Fusillade de Mochi";
				default -> "aucune";
			};
			System.out.println("[MochiVisualTest] " + label + " : technique lancee = " + name + (pose == expected ? " -> OK" : " -> ERREUR"));
		});
	}

	/** Point à regarder pour les gros plans : la masse tendue devant pendant la préparation, sinon la cible collée à la masse. */
	private static double[] focus(TestServerContext server, int i) {
		double[] f = {cx - 1.1, cy + 1.6, cz + 2.6};
		if (i == 2) {
			return new double[] {cx, cy + 8.0, cz + 0.5};   // bras tendu à la verticale : tout le bras, du lanceur à la masse
		}
		if (i > 0) {
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				for (Husk h : ((ServerLevel) p.level()).getEntitiesOfClass(Husk.class, p.getBoundingBox().inflate(30))) {
					f[0] = h.getX();
					f[1] = h.getY() + 1.2;
					f[2] = h.getZ();
				}
			});
		}
		return f;
	}

	/** Mur d'obsidienne (trop dur pour être détruit : la rotation s'arrête) sur le cercle de rotation (côté +x), ou retiré. */
	private static void wall(TestServerContext server, boolean on) {
		int x = (int) Math.floor(cx), y = (int) Math.floor(cy), z = (int) Math.floor(cz);
		server.runCommand("fill " + (x + 5) + " " + y + " " + (z - 1) + " " + (x + 7) + " " + (y + 5) + " " + (z + 1) + " "
				+ (on ? "minecraft:obsidian" : "minecraft:air"));
	}

	/** Obstacles destructibles sur le trajet de la rotation : mur de pierre (+x), arbre (derrière), pilier de briques (-x). */
	private static void obstacles(TestServerContext server) {
		int x = (int) Math.floor(cx), y = (int) Math.floor(cy), z = (int) Math.floor(cz);
		server.runCommand("fill " + (x + 4) + " " + y + " " + (z - 1) + " " + (x + 7) + " " + (y + 4) + " " + (z + 1) + " minecraft:stone_bricks");
		server.runCommand("fill " + (x - 2) + " " + (y + 2) + " " + (z - 9) + " " + (x + 2) + " " + (y + 5) + " " + (z - 5) + " minecraft:oak_leaves[persistent=true]");
		server.runCommand("fill " + x + " " + y + " " + (z - 7) + " " + x + " " + (y + 5) + " " + (z - 7) + " minecraft:oak_log");
		server.runCommand("fill " + (x - 9) + " " + y + " " + (z + 1) + " " + (x - 8) + " " + (y + 4) + " " + (z + 2) + " minecraft:bricks");
	}

	/** Journal : blocs encore debout dans une zone (obstacles détruits ? cratère creusé ?). */
	private static void logBlocks(TestServerContext server, String label, int x0, int y0, int z0, int x1, int y1, int z1) {
		server.runOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			int x = (int) Math.floor(cx), y = (int) Math.floor(cy), z = (int) Math.floor(cz);
			int solid = 0, total = 0;
			for (BlockPos p : BlockPos.betweenClosed(x + x0, y + y0, z + z0, x + x1, y + y1, z + z1)) {
				total++;
				if (!level.getBlockState(p).isAir()) {
					solid++;
				}
			}
			System.out.println("[MochiVisualTest] " + label + " : " + solid + " blocs pleins sur " + total);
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
		ctx.waitTicks(30);
	}

	/** Quatre vues rapprochées autour du point (x, y, z), à la distance d (monde figé). */
	private static void closeUp(ClientGameTestContext ctx, String name, double x, double y, double z, double d) {
		double[][] dirs = {{0.15, 0.25, 1.0}, {-1.0, 0.3, 0.1}, {0.8, 0.9, 0.6}, {0.9, -0.05, -0.5}};
		String[] names = {"face", "cote", "dessus", "arriere"};
		for (int i = 0; i < dirs.length; i++) {
			double[] v = dirs[i];
			double l = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
			camera(ctx, x + v[0] / l * d, y + v[1] / l * d, z + v[2] / l * d, x, y, z);
			ctx.waitTicks(2);
			ctx.takeScreenshot(name + "_" + names[i]);
		}
	}

	private static void camera(ClientGameTestContext ctx, double x, double y, double z, double tx, double ty, double tz) {
		TestCamera.lookAt(x, y, z, tx, ty, tz);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(2);
	}

	/** Cibles retirées, joueur au centre (regard vers +z), recharges remises à zéro, Haki de l'Armement selon haki. */
	private static void reset(ClientGameTestContext ctx, TestServerContext server, boolean haki) {
		server.runCommand("kill @e[type=minecraft:husk]");
		server.runCommand("kill @e[type=minecraft:arrow]");
		server.runCommand("kill @e[type=minecraft:item]");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			buildScene((ServerLevel) p.level());   // terrain intact (cratère rebouché, obstacles retirés)
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 5.0F, true);
			p.setHealth(p.getMaxHealth());
			FruitAbilities.cancelActive(p);
			FruitAbilities.resetCooldowns(p);
			boolean was = HakiData.has(p, HakiData.F_ARM);
			HakiData.setFlag(p, HakiData.F_ARM, haki);
			if (was != haki) {
				// recouvrement déjà complet (ou déjà retiré) pour la scène
				p.setAttached(ModAttachments.HAKI_ARM_TIME, p.level().getGameTime() - 200);
			}
			p.setAttached(ModAttachments.HAKI_ENERGY, 100.0F);
			// réserve d'énergie du serveur remise au maximum (sinon elle s'épuise au fil des scènes et le Haki se coupe)
			try {
				var energy = minepiece.noah.haki.HakiManager.class.getDeclaredField("ENERGY");
				energy.setAccessible(true);
				((java.util.Map<?, ?>) energy.get(null)).remove(p.getUUID());
			} catch (ReflectiveOperationException e) {
				System.out.println("[MochiVisualTest] reserve de Haki non remise a zero : " + e);
			}
		});
		ctx.waitTicks(30);
	}

	private static void summon(TestServerContext server, double dx, double dz) {
		server.runCommand("summon minecraft:husk " + (cx + dx) + " " + cy + " " + (cz + dz)
				+ " {PersistenceRequired:1b,Silent:1b,NoAI:1b,Health:200f,attributes:[{id:\"minecraft:max_health\",base:200}]}");
	}

	/**
	 * Plateforme d'herbe en hauteur (rien autour, d'un monde à l'autre ; assez épaisse pour un cratère), une marche pour la
	 * rivière. Rappelée à chaque scène : cratères rebouchés, obstacles retirés.
	 */
	private static void buildScene(ServerLevel level) {
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -24; dx <= 24; dx++) {
			for (int dz = -22; dz <= 28; dz++) {
				level.setBlock(m.set(px + dx, py - 1, pz + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
				for (int y = 2; y <= 6; y++) {
					level.setBlock(m.set(px + dx, py - y, pz + dz), Blocks.DIRT.defaultBlockState(), 2);
				}
				for (int y = 0; y <= 14; y++) {
					if (!level.getBlockState(m.set(px + dx, py + y, pz + dz)).isAir()) {
						level.setBlock(m, Blocks.AIR.defaultBlockState(), 2);
					}
				}
			}
		}
		// petit relief devant (la rivière épouse le terrain)
		for (int dx = 2; dx <= 5; dx++) {
			for (int dz = 9; dz <= 12; dz++) {
				level.setBlock(m.set(px + dx, py, pz + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
			}
		}
	}
}
