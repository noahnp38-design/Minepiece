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
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.level.block.Blocks;

/**
 * Effet Logia du Moku Moku no Mi, en vrai dans le jeu : des flèches et le coup d'un husk traversent le joueur (tête, torse,
 * bras, jambe) ; la partie touchée devient fumée blanche et grise, la fumée sort dans le sens du coup, se dissipe, revient,
 * et le corps se reforme. Vues de face, de trois quarts, de profil, de dos et à la troisième personne.
 *   captures : build/run/clientGameTest/screenshots, préfixe ml_
 */
public class MokuLogiaTest implements FabricClientGameTest {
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
				if (!mc.gui.hud.isHidden()) {
					mc.gui.hud.toggle();
				}
			});
			float[] before = new float[1];

			// 1) quatre flèches de face (tête, torse, bras, jambe) : la fumée part, se dissipe, revient
			reset(ctx, server);
			camera(ctx, cx + 0.9, cy + 1.35, cz + 2.7, cx, cy + 1.0, cz);
			server.runOnServer(s -> before[0] = player(s).getHealth());
			arrows(server, new double[][] {{0.0, 1.74}, {0.05, 1.12}, {0.38, 1.18}, {-0.12, 0.42}}, 1.6);
			int t = 0;
			for (int at : new int[] {2, 4, 8, 13, 19, 25, 31, 36}) {
				ctx.waitTicks(at - t);
				t = at;
				ctx.takeScreenshot("ml_fleches_t" + at);
			}
			health(server, "fleches", before[0]);

			// 2) une flèche dans le torse, figée : de face, de trois quarts, de profil, de dos
			reset(ctx, server);
			camera(ctx, cx + 0.5, cy + 1.4, cz + 2.2, cx, cy + 1.1, cz);
			arrows(server, new double[][] {{0.05, 1.15}}, 1.6);
			ctx.waitTicks(5);
			freeze(ctx, server, true);
			ctx.takeScreenshot("ml_fige_face");
			camera(ctx, cx - 1.9, cy + 1.45, cz + 1.2, cx, cy + 1.1, cz);
			ctx.waitTicks(3);
			ctx.takeScreenshot("ml_fige_trois_quarts");
			camera(ctx, cx + 2.4, cy + 1.3, cz + 0.1, cx, cy + 1.1, cz);
			ctx.waitTicks(3);
			ctx.takeScreenshot("ml_fige_profil");
			camera(ctx, cx + 0.9, cy + 1.5, cz - 2.3, cx, cy + 1.1, cz);
			ctx.waitTicks(3);
			ctx.takeScreenshot("ml_fige_dos");
			freeze(ctx, server, false);
			// la fumée se dissipe puis revient (même vue de trois quarts) : âge ~ 13, 17, 20, 23, 26, 35
			camera(ctx, cx - 1.9, cy + 1.45, cz + 1.2, cx, cy + 1.1, cz);
			int age = 7;
			for (int[] shot : new int[][] {{13, 0}, {17, 1}, {20, 2}, {23, 3}, {26, 4}, {35, 5}}) {
				ctx.waitTicks(Math.max(1, shot[0] - age));
				age = shot[0];
				ctx.takeScreenshot("ml_retour_" + shot[1] + "_t" + shot[0]);
			}

			// 3) un husk frappe au corps à corps (sans Haki) : le coup traverse le torse
			reset(ctx, server);
			server.runOnServer(s -> before[0] = player(s).getHealth());
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				Husk h = net.minecraft.world.entity.EntityTypes.HUSK.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
				h.snapTo(cx, cy, cz + 1.1, 180.0F, 0.0F);
				h.setYHeadRot(180.0F);
				h.setYBodyRot(180.0F);
				h.setNoAi(true);
				h.setSilent(true);
				level.addFreshEntity(h);
			});
			camera(ctx, cx + 2.2, cy + 1.6, cz + 1.9, cx, cy + 1.05, cz + 0.4);
			ctx.waitTicks(5);
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				Husk h = level.getEntitiesOfClass(Husk.class, p.getBoundingBox().inflate(4)).stream().findFirst().orElseThrow();
				p.hurtServer(level, level.damageSources().mobAttack(h), 6.0F);
			});
			ctx.waitTicks(3);
			freeze(ctx, server, true);
			ctx.takeScreenshot("ml_coup_husk");
			camera(ctx, cx - 2.7, cy + 1.5, cz + 0.2, cx, cy + 1.2, cz + 0.2);
			ctx.waitTicks(3);
			ctx.takeScreenshot("ml_coup_husk_profil");
			camera(ctx, cx - 1.4, cy + 1.5, cz - 1.9, cx, cy + 1.05, cz);
			ctx.waitTicks(3);
			ctx.takeScreenshot("ml_coup_husk_dos");
			freeze(ctx, server, false);
			ctx.waitTicks(35);
			health(server, "coup de husk", before[0]);
			// retiré sans le tuer (pas de nuage de mort vanilla dans les images suivantes)
			server.runOnServer(s -> ((ServerLevel) player(s).level()).getEntitiesOfClass(Husk.class, player(s).getBoundingBox().inflate(6))
					.forEach(net.minecraft.world.entity.Entity::discard));

			// 3 bis) de profil : la fumée sort dans le dos, se dissipe, revient et le corps se reforme
			reset(ctx, server);
			camera(ctx, cx + 2.6, cy + 1.35, cz - 0.4, cx, cy + 1.15, cz - 0.4);
			arrows(server, new double[][] {{0.05, 1.15}}, 1.6);
			int pa = 1;
			for (int at : new int[] {3, 8, 14, 19, 23, 27}) {
				ctx.waitTicks(at - pa);
				pa = at;
				ctx.takeScreenshot("ml_profil_t" + at);
			}

			// 4) vraie vue à la troisième personne (F5, derrière le joueur) : une flèche de face sort dans le dos
			reset(ctx, server);
			TestCamera.active = false;
			ctx.runOnClient(mc -> {
				mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
				mc.player.setYRot(0.0F);
				mc.player.setXRot(12.0F);
			});
			ctx.waitTicks(5);
			arrows(server, new double[][] {{0.05, 1.15}, {0.0, 1.72}}, 1.6);
			ctx.waitTicks(3);
			server.runCommand("kill @e[type=minecraft:arrow]");   // elles ont traversé : on les retire de l'image
			ctx.waitTicks(1);
			ctx.takeScreenshot("ml_troisieme_personne_t4");
			ctx.waitTicks(6);
			ctx.takeScreenshot("ml_troisieme_personne_t10");
			// et de face (F5 deux fois)
			ctx.waitTicks(30);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			ctx.waitTicks(5);
			arrows(server, new double[][] {{0.05, 1.15}, {-0.38, 1.0}}, 1.6);
			ctx.waitTicks(3);
			server.runCommand("kill @e[type=minecraft:arrow]");
			ctx.waitTicks(1);
			ctx.takeScreenshot("ml_troisieme_personne_face_t4");
			ctx.waitTicks(8);
			ctx.takeScreenshot("ml_troisieme_personne_face_t12");
		}
	}

	private static void freeze(ClientGameTestContext ctx, TestServerContext server, boolean on) {
		TestCamera.freezeWithWorld = on;
		server.runCommand(on ? "tick freeze" : "tick unfreeze");
		ctx.waitTicks(3);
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
			ServerPlayer p = player(s);
			float h = p.getHealth();
			java.util.List<Long> open = p.getAttached(ModAttachments.LOGIA_BODY);
			System.out.println("[MokuLogiaTest] " + label + " : vie avant " + before + " apres " + h
					+ (h >= before ? " -> les coups ont traverse" : " -> ERREUR : degats recus") + ", ouvertures " + (open == null ? 0 : open.size()));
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

	private static void reset(ClientGameTestContext ctx, TestServerContext server) {
		server.runCommand("kill @e[type=minecraft:arrow]");
		server.runCommand("kill @e[type=minecraft:item]");
		server.runOnServer(s -> {
			ServerPlayer p = player(s);
			FruitAbilities.cancelActive(p);
			p.setAttached(ModAttachments.FRUIT, DevilFruit.MOKU_MOKU_NO_MI);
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
