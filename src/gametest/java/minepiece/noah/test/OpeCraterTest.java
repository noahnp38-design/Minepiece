package minepiece.noah.test;

import java.util.Locale;
import java.util.function.IntFunction;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.ope.OpeAbilities;
import minepiece.noah.ability.ope.OpeSlice;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.item.ModItems;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * Ope Ope no Mi, Takt (X) : ce qu'on tient et qu'on tape au sol creuse un cratère, plus large si l'objet est gros.
 *  - petit : un husk tenu, lancé (X relâché) vers le sol ;
 *  - gros : le haut d'un arbre coupé par la découpe (~20 blocs), lancé vers le sol : cratère nettement plus grand ;
 *  - coup de regard vers le bas en tenant X : l'objet est plaqué au sol tout de suite ;
 *  - pas d'objets lâchés au sol ; la ROOM teintée de bleu (vue du dehors) ; le fruit (nouvelle texture) en main.
 *   ./gradlew runClientGameTest   (entrypoint minepiece.noah.test.OpeCraterTest)   captures : préfixe ope_crater_
 */
public class OpeCraterTest implements FabricClientGameTest {
	private static double cx, cy, cz;
	private static int bx, by, bz;
	private static TestServerContext server;
	private static int failures;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
			server = sp.getServer();
			ctx.waitTicks(40);
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamemode creative @a");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				ServerLevel level = (ServerLevel) p.level();
				int x = p.getBlockX() + 2700, z = p.getBlockZ();
				for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) level.getChunk((x >> 4) + dx, (z >> 4) + dz);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				for (int dx = -24; dx <= 24; dx++)
					for (int dz = -24; dz <= 24; dz++) {
						for (int dy = 0; dy < 24; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 2);
						level.setBlock(new BlockPos(x + dx, y - 1, z + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
						for (int dy = -3; dy < -1; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.DIRT.defaultBlockState(), 2);
					}
				bx = x;
				by = y;
				bz = z;
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.setAttached(ModAttachments.FRUIT, DevilFruit.OPE_OPE_NO_MI);
				p.getInventory().setItem(1, new ItemStack(ModItems.KIKOKU));
				p.getInventory().setItem(3, new ItemStack(ModItems.OPE_OPE_NO_MI));
				p.teleportTo(level, cx, cy, cz, java.util.Set.of(), 0.0F, 0.0F, true);
				tree(level, 8, 6);
			});
			ctx.getInput().resizeWindow(1600, 900);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				mc.options.setCameraType(CameraType.FIRST_PERSON);
				mc.player.getInventory().setSelectedSlot(2);
			});
			ctx.waitTicks(30);

			// ROOM ouverte, B tenu 1 s : rayon ~20
			ctx.getInput().holdKeyFor(InputConstants.KEY_B, 20);
			ctx.waitTicks(20);
			check("ROOM ouverte", server.computeOnServer(s -> OpeAbilities.state(player(s)).open()));

			// ---------------------------------------------------------------- ROOM teintée de bleu, vue du dehors et du dedans
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			ctx.getInput().pressKey(InputConstants.KEY_F1);
			TestCamera.lookAt(cx - 34.0, cy + 22.0, cz - 30.0, cx, cy + 2.0, cz);
			ctx.waitTicks(3);
			ctx.takeScreenshot("ope_crater_0_room_dehors");
			TestCamera.lookAt(cx - 3.0, cy + 3.0, cz - 3.0, cx + 10.0, cy + 4.0, cz + 10.0);
			ctx.waitTicks(3);
			ctx.takeScreenshot("ope_crater_0b_room_dedans");

			// ---------------------------------------------------------------- petit : un husk lancé vers le sol
			summon(-6, 5, "petit");
			ctx.waitTicks(2);
			lookAt(ctx, -6, 1.0, 5);
			TestCamera.lookAt(cx - 14.0, cy + 7.0, cz - 3.0, cx - 6.0, cy, cz + 8.0);
			ctx.getInput().holdKey(InputConstants.KEY_X);
			ctx.waitTicks(4);
			check("Takt tient le husk", server.computeOnServer(s -> OpeAbilities.state(player(s)).held().size()) == 1);
			ctx.waitTicks(20);
			glide(ctx, -6, 5, -6, 10, 6);   // le regard descend doucement vers le sol (pas de coup sec)
			ctx.takeScreenshot("ope_crater_1_petit_tenu");
			ctx.getInput().releaseKey(InputConstants.KEY_X);
			ctx.waitTicks(4);
			ctx.takeScreenshot("ope_crater_2_petit_impact");
			ctx.waitTicks(30);
			ctx.takeScreenshot("ope_crater_3_petit_apres");
			int small = hole(-6, 10, 7);
			System.out.println("[OpeCraterTest] petit (husk) : " + small + " blocs creusés, largeur " + width(-6, 10, 7));
			check("le husk lancé creuse un petit cratère", small >= 4 && small <= 40);
			server.runCommand("kill @e[type=minecraft:husk]");
			server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));   // recharge de Takt (10 s) sautée
			ctx.waitTicks(10);

			// ---------------------------------------------------------------- gros : le haut d'un arbre coupé, lancé vers le sol
			ctx.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(1));
			ctx.waitTicks(2);
			float yawTree = yaw(8, 6);
			look(ctx, yawTree - 25.0F, 0.0F);
			ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
			sweep(ctx, i -> new float[] {yawTree - 25.0F + 5.0F * i, 0.0F}, 11);
			ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
			ctx.waitTicks(16);
			int piece = floating();
			System.out.println("[OpeCraterTest] haut de l'arbre détaché : " + piece + " blocs en l'air");
			check("le haut de l'arbre flotte", piece >= 15);
			ctx.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(2));
			lookAt(ctx, 8, 5.0, 6);
			ctx.getInput().holdKey(InputConstants.KEY_X);
			ctx.waitTicks(4);
			int held = server.computeOnServer(s -> OpeAbilities.state(player(s)).held().size());
			System.out.println("[OpeCraterTest] Takt tient " + held + " blocs");
			check("Takt prend l'arbre entier", held >= 15);
			ctx.waitTicks(20);
			TestCamera.lookAt(cx + 18.0, cy + 9.0, cz - 4.0, cx + 6.0, cy + 1.0, cz + 10.0);
			glide(ctx, 8, 6, 6, 12, 8);
			ctx.takeScreenshot("ope_crater_4_gros_tenu");
			ctx.getInput().releaseKey(InputConstants.KEY_X);
			ctx.waitTicks(4);
			ctx.takeScreenshot("ope_crater_5_gros_impact");
			ctx.waitTicks(40);
			ctx.takeScreenshot("ope_crater_6_gros_apres");
			int big = hole(6, 12, 10);
			System.out.println("[OpeCraterTest] gros (arbre) : " + big + " blocs creusés, largeur " + width(6, 12, 10));
			check("l'arbre lancé creuse un cratère bien plus grand", big >= small * 3 && big >= 30);
			check("plus large aussi", width(6, 12, 10) > width(-6, 10, 7));
			int rim = server.computeOnServer(s -> {
				int n = 0;
				for (int x = -12; x <= 12; x++)
					for (int z = -12; z <= 12; z++) {
						BlockState st = player(s).level().getBlockState(new BlockPos(bx + 6 + x, by, bz + 12 + z));
						if (st.is(Blocks.GRASS_BLOCK) || st.is(Blocks.DIRT)) n++;
					}
				return n;
			});
			System.out.println("[OpeCraterTest] mottes retombées autour (rebord) : " + rim);
			check("des mottes de terre retombent autour du cratère", rim >= 4);
			int items = server.computeOnServer(s -> player(s).level().getEntitiesOfClass(ItemEntity.class, area()).size());
			System.out.println("[OpeCraterTest] objets lâchés au sol : " + items);
			check("pas d'objets lâchés par le cratère", items == 0);
			server.runOnServer(s -> FruitAbilities.resetCooldowns(player(s)));
			ctx.waitTicks(10);

			// ---------------------------------------------------------------- coup de regard vers le bas : plaqué au sol
			summon(0, -7, "plaque");
			ctx.waitTicks(2);
			lookAt(ctx, 0, 1.0, -7);
			TestCamera.lookAt(cx + 9.0, cy + 6.0, cz - 3.0, cx, cy, cz - 9.0);
			ctx.getInput().holdKey(InputConstants.KEY_X);
			ctx.waitTicks(24);
			boolean holding = server.computeOnServer(s -> OpeAbilities.state(player(s)).held().size()) == 1;
			ctx.takeScreenshot("ope_crater_7_plaque_tenu");
			look(ctx, 180.0F, 70.0F, 1);   // coup sec vers le bas
			ctx.waitTicks(3);
			boolean released = server.computeOnServer(s -> OpeAbilities.state(player(s)).held().isEmpty());
			ctx.takeScreenshot("ope_crater_8_plaque_impact");
			ctx.getInput().releaseKey(InputConstants.KEY_X);
			ctx.waitTicks(30);
			int slam = hole(0, -4, 7);
			System.out.println("[OpeCraterTest] plaqué d'un coup de regard : tenu " + holding + ", lâché " + released + ", " + slam + " blocs creusés");
			check("le coup de regard vers le bas plaque le husk au sol", holding && released && slam >= 4);
			ctx.takeScreenshot("ope_crater_9_plaque_apres");

			// ---------------------------------------------------------------- le fruit, nouvelle texture, en main et posé
			TestCamera.active = false;
			ctx.getInput().pressKey(InputConstants.KEY_F1);
			ctx.runOnClient(mc -> {
				mc.options.setCameraType(CameraType.FIRST_PERSON);
				mc.player.getInventory().setSelectedSlot(3);
			});
			look(ctx, 0.0F, 10.0F);
			ctx.waitTicks(10);
			ctx.takeScreenshot("ope_crater_10_fruit_main");

			System.out.println("[OpeCraterTest] " + (failures == 0 ? "TOUT OK" : failures + " ÉCHEC(S)"));
		}
	}

	/** Blocs de terrain creusés (air dans les 3 couches du sol) dans un carré de demi-côté r autour de (dx, dz). */
	private static int hole(int dx, int dz, int r) {
		return server.computeOnServer(s -> {
			int n = 0;
			for (int x = -r; x <= r; x++)
				for (int z = -r; z <= r; z++)
					for (int y = -3; y <= -1; y++)
						if (player(s).level().getBlockState(new BlockPos(bx + dx + x, by + y, bz + dz + z)).isAir()) n++;
			return n;
		});
	}

	/** Largeur (en blocs, est-ouest) du trou dans la couche du dessus, autour de (dx, dz). */
	private static int width(int dx, int dz, int r) {
		return server.computeOnServer(s -> {
			int best = 0;
			for (int z = -r; z <= r; z++) {
				int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
				for (int x = -r; x <= r; x++)
					if (player(s).level().getBlockState(new BlockPos(bx + dx + x, by - 1, bz + dz + z)).isAir()) {
						lo = Math.min(lo, x);
						hi = Math.max(hi, x);
					}
				if (hi >= lo) best = Math.max(best, hi - lo + 1);
			}
			return best;
		});
	}

	/** Regard qui glisse, par petits pas, de (fx, fz) vers le sol en (tx, tz) (pas de coup sec : pas de plaquage). */
	private static void glide(ClientGameTestContext ctx, double fx, double fz, double tx, double tz, int steps) {
		for (int i = 1; i <= steps; i++) {
			double k = i / (double) steps;
			lookAt(ctx, fx + (tx - fx) * k, (1.0 - k) * 1.0, fz + (tz - fz) * k, 1);
		}
		ctx.waitTicks(3);
	}

	private static float yaw(double dx, double dz) {
		return (float) Math.toDegrees(Math.atan2(-dx, dz));
	}

	private static void lookAt(ClientGameTestContext ctx, double dx, double dy, double dz) {
		lookAt(ctx, dx, dy, dz, 2);
	}

	/** Regarde le point (cx+dx, cy+dy, cz+dz) depuis les yeux. */
	private static void lookAt(ClientGameTestContext ctx, double dx, double dy, double dz, int wait) {
		double h = Math.sqrt(dx * dx + dz * dz);
		float pitch = (float) Math.toDegrees(Math.atan2(1.62 - dy, h));
		look(ctx, yaw(dx, dz), pitch, wait);
	}

	private static void sweep(ClientGameTestContext ctx, IntFunction<float[]> at, int ticks) {
		for (int i = 0; i < ticks; i++) {
			float[] yp = at.apply(i);
			ctx.runOnClient(mc -> {
				mc.player.setYRot(yp[0]);
				mc.player.setXRot(yp[1]);
				mc.player.setYHeadRot(yp[0]);
			});
			ctx.waitTick();
		}
	}

	private static void tree(ServerLevel level, int dx, int dz) {
		for (int dy = 0; dy < 5; dy++) {
			level.setBlock(new BlockPos(bx + dx, by + dy, bz + dz), Blocks.OAK_LOG.defaultBlockState(), 2);
		}
		BlockState leaves = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
		for (int lx = -1; lx <= 1; lx++)
			for (int lz = -1; lz <= 1; lz++)
				for (int ly = 4; ly <= 5; ly++) {
					BlockPos q = new BlockPos(bx + dx + lx, by + ly, bz + dz + lz);
					if (level.getBlockState(q).isAir()) {
						level.setBlock(q, leaves, 2);
					}
				}
	}

	private static AABB area() {
		return new AABB(cx - 30, cy - 5, cz - 30, cx + 30, cy + 30, cz + 30);
	}

	private static int floating() {
		return server.computeOnServer(s -> player(s).level().getEntitiesOfClass(FallingBlockEntity.class, area(), e -> e.isNoGravity()).size());
	}

	private static void look(ClientGameTestContext ctx, float yaw, float pitch) {
		look(ctx, yaw, pitch, 2);
	}

	private static void look(ClientGameTestContext ctx, float yaw, float pitch, int wait) {
		ctx.runOnClient(mc -> {
			mc.player.setYRot(yaw);
			mc.player.setXRot(pitch);
			mc.player.setYHeadRot(yaw);
			mc.player.setYBodyRot(yaw);
			mc.player.yBodyRotO = yaw;
			mc.player.yHeadRotO = yaw;
			mc.player.yRotO = yaw;
			mc.player.xRotO = pitch;
		});
		ctx.waitTicks(wait);
	}

	private static void check(String label, boolean ok) {
		if (!ok) {
			failures++;
		}
		System.out.println("[OpeCraterTest] " + label + " : " + (ok ? "OK" : "ÉCHEC"));
	}

	private static void summon(double dx, double dz, String tag) {
		server.runCommand(String.format(Locale.ROOT, "summon minecraft:husk %.2f %.2f %.2f {PersistenceRequired:1b,Silent:1b,NoAI:1b,Tags:[\"%s\"],Rotation:[180f,0f]}",
				cx + dx, cy, cz + dz, tag));
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
