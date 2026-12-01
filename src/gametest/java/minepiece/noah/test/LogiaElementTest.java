package minepiece.noah.test;

import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;

/**
 * Protection Logia du Mera Mera no Mi (feu) et du Goro Goro no Mi (foudre), en vrai dans le jeu, caméra fixe :
 * des flèches traversent le joueur (tête, torse, bras, jambe) ; la partie touchée devient flammes ou éclairs bleu-blanc,
 * puis le corps se reforme. Une balle de Marine (MarineGunnerEntity) traverse aussi le torse.
 *   captures : build/run/clientGameTest/screenshots, préfixe le_
 */
public class LogiaElementTest implements FabricClientGameTest {
	private static double cx, cy, cz;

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
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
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

			DevilFruit[] fruits = {DevilFruit.MERA_MERA_NO_MI, DevilFruit.GORO_GORO_NO_MI};
			String[] tags = {"mera", "goro"};
			for (int f = 0; f < 2; f++) {
				DevilFruit fruit = fruits[f];
				String tag = tags[f];
				// 1) cinq flèches de face : images à plusieurs instants
				reset(ctx, server, fruit);
				camera(ctx, cx + 0.6, cy + 1.3, cz + 2.6, cx, cy + 1.0, cz);
				float[] before = new float[1];
				server.runOnServer(s -> before[0] = player(s).getHealth());
				arrows(server, new double[][] {{0.0, 1.76}, {0.05, 1.1}, {0.38, 1.18}, {-0.38, 1.0}, {-0.12, 0.42}}, 1.6);
				int t = 0;
				for (int at : new int[] {2, 4, 7, 11, 16, 22}) {
					ctx.waitTicks(at - t);
					t = at;
					ctx.takeScreenshot("le_" + tag + "_fleches_t" + at);
				}
				health(server, tag + " (fleches)", before[0]);

				// 2) une flèche dans le torse, figée : de face, de trois quarts, de dos (la gerbe sort dans le dos)
				reset(ctx, server, fruit);
				camera(ctx, cx + 0.9, cy + 1.45, cz + 2.0, cx, cy + 1.15, cz);
				arrows(server, new double[][] {{0.05, 1.15}, {0.0, 1.75}}, 1.6);
				ctx.waitTicks(4);
				server.runCommand("tick freeze");
				ctx.waitTicks(3);
				ctx.takeScreenshot("le_" + tag + "_fige_face");
				camera(ctx, cx - 1.9, cy + 1.4, cz + 1.0, cx, cy + 1.15, cz);
				ctx.waitTicks(3);
				ctx.takeScreenshot("le_" + tag + "_fige_trois_quarts");
				camera(ctx, cx + 0.8, cy + 1.45, cz - 2.0, cx, cy + 1.15, cz);
				ctx.waitTicks(3);
				ctx.takeScreenshot("le_" + tag + "_fige_dos");
				server.runCommand("tick unfreeze");
				ctx.waitTicks(25);
				camera(ctx, cx + 0.9, cy + 1.45, cz + 2.0, cx, cy + 1.15, cz);
				ctx.waitTicks(3);
				ctx.takeScreenshot("le_" + tag + "_reforme");

				// 3) un tireur de la Marine : ses balles traversent le torse
				reset(ctx, server, fruit);
				server.runOnServer(s -> before[0] = player(s).getHealth());
				server.runCommand("summon minepiece:marine_gunner " + cx + " " + cy + " " + (cz + 7) + " {NoAI:1b,PersistenceRequired:1b,Rotation:[180f,0f]}");
				camera(ctx, cx + 2.6, cy + 1.6, cz + 2.2, cx, cy + 1.1, cz + 1.5);
				ctx.waitTicks(5);
				boolean seen = false;
				int tries = 0;
				for (; tries < 8 && !seen; tries++) {
				ctx.waitTicks(4);
				server.runOnServer(s -> {
					ServerLevel level = (ServerLevel) player(s).level();
					try {
						var gunner = level.getEntitiesOfClass(minepiece.noah.entity.MarineGunnerEntity.class,
								player(s).getBoundingBox().inflate(12)).stream().findFirst().orElseThrow();
						java.lang.reflect.Method shoot = minepiece.noah.entity.MarineGunnerEntity.class.getDeclaredMethod("shoot", ServerLevel.class,
								net.minecraft.world.entity.LivingEntity.class);
						shoot.setAccessible(true);
						shoot.invoke(gunner, level, player(s));
					} catch (ReflectiveOperationException | java.util.NoSuchElementException e) {
						System.out.println("[LogiaElementTest] tir impossible : " + e);
					}
				});
				for (int i = 0; i < 2 && !seen; i++) {
					ctx.waitTicks(1);
					boolean[] open = new boolean[1];
					server.runOnServer(s -> {
						java.util.List<Long> l = player(s).getAttached(ModAttachments.LOGIA_BODY);
						open[0] = l != null && !l.isEmpty() && s.overworld().getGameTime() - minepiece.noah.ability.LogiaBody.time(l.get(l.size() - 1)) < 4;
					});
					if (open[0]) {
						seen = true;
						server.runCommand("tick freeze");
						ctx.waitTicks(3);
						ctx.takeScreenshot("le_" + tag + "_balle_marine");
						server.runCommand("tick unfreeze");
					}
				}
				}
				System.out.println("[LogiaElementTest] " + tag + " balle de Marine : " + (seen ? "traverse -> capture (tir " + tries + ")" : "AUCUNE balle n'a touche"));
				health(server, tag + " (balles)", before[0]);
				server.runCommand("kill @e[type=minepiece:marine_gunner]");
			}
		}
	}

	private static void arrows(TestServerContext server, double[][] shots, double dist) {
		server.runOnServer(s -> {
			ServerLevel level = (ServerLevel) player(s).level();
			for (double[] sh : shots) {
				net.minecraft.world.entity.projectile.arrow.Arrow a = new net.minecraft.world.entity.projectile.arrow.Arrow(level,
						cx + sh[0], cy + sh[1], cz + dist, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), null);
				a.setDeltaMovement(0, 0, -1.5);
				level.addFreshEntity(a);
			}
		});
	}

	private static void health(TestServerContext server, String label, float before) {
		server.runOnServer(s -> {
			float h = player(s).getHealth();
			System.out.println("[LogiaElementTest] " + label + " : vie avant " + before + " apres " + h
					+ (h >= before ? " -> les coups ont traverse" : " -> ERREUR : degats recus"));
		});
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void camera(ClientGameTestContext ctx, double x, double y, double z, double tx, double ty, double tz) {
		TestCamera.lookAt(x, y, z, tx, ty, tz);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		ctx.waitTicks(2);
	}

	private static void reset(ClientGameTestContext ctx, TestServerContext server, DevilFruit fruit) {
		server.runCommand("kill @e[type=minecraft:arrow]");
		server.runCommand("kill @e[type=minecraft:item]");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			FruitAbilities.cancelActive(p);
			p.setAttached(ModAttachments.FRUIT, fruit);
			p.teleportTo((ServerLevel) p.level(), cx, cy, cz, java.util.Set.of(), 0.0F, 5.0F, true);
			p.setHealth(p.getMaxHealth());
		});
		ctx.waitTicks(30);
	}

	private static void buildScene(ServerLevel level) {
		int px = (int) Math.floor(cx), py = (int) Math.floor(cy), pz = (int) Math.floor(cz);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int dx = -16; dx <= 16; dx++) {
			for (int dz = -16; dz <= 16; dz++) {
				level.setBlock(m.set(px + dx, py - 1, pz + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
				for (int y = 0; y <= 6; y++) {
					level.setBlock(m.set(px + dx, py + y, pz + dz), Blocks.AIR.defaultBlockState(), 2);
				}
			}
		}
	}
}
