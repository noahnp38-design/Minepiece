package minepiece.noah.test;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntFunction;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.ability.ope.OpeAbilities;
import minepiece.noah.ability.ope.OpeCut;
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
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * Ope Ope no Mi, découpe (passif) : épée en main dans sa ROOM, clic gauche maintenu en déplaçant le regard = coupe le long
 * du tracé.
 *  - balayage horizontal : le tronc des 3 arbres et le mur sont coupés à hauteur des yeux (rien au-dessus ni en dessous),
 *    les 2 husks sur le tracé sont coupés en morceaux, pas celui dans le dos ;
 *  - balayage vers le sol : le sol n'est entaillé que sur 2 blocs ;
 *  - coupe en diagonale vue à la 1re personne (aperçu du tracé pendant le clic) ;
 *  - à main nue, sur un simple clic, ou ROOM fermée : rien n'est coupé.
 *   ./gradlew runClientGameTest   (entrypoint minepiece.noah.test.OpeSliceTest)   captures : préfixe ope_slice_
 */
public class OpeSliceTest implements FabricClientGameTest {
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
				for (int dx = -22; dx <= 22; dx++)
					for (int dz = -22; dz <= 22; dz++) {
						for (int dy = 0; dy < 24; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), 2);
						for (int dy = -3; dy < 0; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
					}
				bx = x;
				by = y;
				bz = z;
				cx = x + 0.5;
				cy = y;
				cz = z + 0.5;
				p.setAttached(ModAttachments.FRUIT, DevilFruit.OPE_OPE_NO_MI);
				p.getInventory().setItem(1, new ItemStack(ModItems.KIKOKU));
				p.teleportTo(level, cx, cy, cz, java.util.Set.of(), 0.0F, 0.0F, true);
				// trois arbres devant, un mur de pierre taillée derrière eux
				tree(level, -4, 7);
				tree(level, 0, 8);
				tree(level, 4, 7);
				for (int dx = -3; dx <= 3; dx++) for (int dy = 0; dy < 4; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + 12), Blocks.STONE_BRICKS.defaultBlockState(), 2);
			});
			ctx.getInput().resizeWindow(1600, 900);
			ctx.runOnClient(mc -> {
				mc.options.fov().set(70);
				mc.options.setCameraType(CameraType.FIRST_PERSON);
				mc.player.getInventory().setSelectedSlot(1);
			});
			ctx.waitTicks(30);

			// ROOM ouverte, B tenu 1 s : rayon ~20
			ctx.getInput().holdKeyFor(InputConstants.KEY_B, 20);
			ctx.waitTicks(20);
			check("ROOM ouverte", server.computeOnServer(s -> OpeAbilities.state(player(s)).open()));
			check("Kikoku en main", server.computeOnServer(s -> player(s).getMainHandItem().is(ModItems.KIKOKU)));

			// ---------------------------------------------------------------- balayage horizontal : arbres, mur, husks
			summon(-2, 5, "ligne");
			summon(2, 5, "ligne");
			summon(0, -4, "dos");
			look(ctx, -50.0F, 0.0F);
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));   // le corps est dessiné (vues de TestCamera)
			ctx.getInput().pressKey(InputConstants.KEY_F1);
			TestCamera.lookAt(cx - 9.0, cy + 6.0, cz - 6.0, cx, cy + 1.0, cz + 7.0);
			ctx.waitTicks(3);
			ctx.takeScreenshot("ope_slice_0_avant");
			ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
			sweep(ctx, i -> new float[] {-50.0F + 10.0F * i, 0.0F}, 11, 6, "ope_slice_1_trace");
			ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
			ctx.waitTicks(2);
			ctx.takeScreenshot("ope_slice_2_coupe");
			ctx.waitTicks(2);
			int logsCut = 0, logsGone = 0, logsBelow = 0;
			for (int[] t : new int[][] {{-4, 7}, {0, 8}, {4, 7}}) {
				logsCut += air(t[0], 1, t[1]) ? 1 : 0;
				logsGone += air(t[0], 3, t[1]) ? 1 : 0;
				logsBelow += air(t[0], 0, t[1]) ? 0 : 1;
			}
			int wallCut = 0, wallBase = 0, wallGone = 0;
			for (int dx = -3; dx <= 3; dx++) {
				wallCut += air(dx, 1, 12) ? 1 : 0;
				wallBase += air(dx, 0, 12) ? 0 : 1;
				wallGone += (air(dx, 2, 12) ? 1 : 0) + (air(dx, 3, 12) ? 1 : 0);
			}
			int floatLogs = floating(Blocks.OAK_LOG), floatLeaves = floating(Blocks.OAK_LEAVES), floatWall = floating(Blocks.STONE_BRICKS);
			System.out.println(String.format(Locale.ROOT, "[OpeSliceTest] balayage : troncs coupés %d/3 (souches intactes %d/3), mur coupé %d/7 (base intacte %d/7), husks coupés %d/2, dans le dos %d/1",
					logsCut, logsBelow, wallCut, wallBase, count("ligne", true), count("dos", true)));
			System.out.println(String.format(Locale.ROOT, "[OpeSliceTest] détachés qui flottent : %d bûches (place libérée %d/3), %d feuilles, %d pierres du mur (place libérée %d/14)",
					floatLogs, logsGone, floatLeaves, floatWall, wallGone));
			check("les 3 troncs coupés à hauteur des yeux", logsCut == 3);
			check("souches intactes", logsBelow == 3);
			check("mur coupé sur toute la largeur", wallCut == 7);
			check("base du mur intacte", wallBase == 7);
			check("les 2 husks du tracé coupés", count("ligne", true) == 2);
			check("le husk dans le dos pas coupé", count("dos", true) == 0);
			check("le haut des 3 arbres flotte (bûches et feuilles)", logsGone == 3 && floatLogs == 9 && floatLeaves >= 30);
			check("le haut du mur flotte", wallGone == 14 && floatWall == 14);
			TestCamera.lookAt(cx - 7.0, cy + 2.6, cz + 2.0, cx, cy + 1.2, cz + 8.0);
			ctx.waitTicks(16);
			ctx.takeScreenshot("ope_slice_3_resultat");
			double lift = server.computeOnServer(s -> player(s).level().getEntitiesOfClass(FallingBlockEntity.class, area(), e -> e.isNoGravity())
					.stream().mapToDouble(e -> e.getY() - Math.floor(e.getY())).average().orElse(0));
			System.out.println(String.format(Locale.ROOT, "[OpeSliceTest] montée des morceaux : %.2f bloc", lift));
			check("les morceaux se sont soulevés", lift > 0.15);
			TestCamera.lookAt(cx + 0.5, cy + 3.0, cz + 4.5, cx, cy + 1.6, cz + 12.0);
			ctx.waitTicks(2);
			ctx.takeScreenshot("ope_slice_3b_mur");
			ctx.waitTicks(30);
			check("toujours en l'air 2,5 s après", floating(Blocks.OAK_LOG) == 9 && floating(Blocks.STONE_BRICKS) == 14);

			// ---------------------------------------------------------------- Takt (X) : attrape le haut d'un arbre entier et le lance
			server.runCommand("kill @e[type=minecraft:husk]");
			summon(7, 3, "cible");
			look(ctx, 0.0F, -15.0F);   // vers le haut de l'arbre du milieu
			TestCamera.lookAt(cx - 8.0, cy + 5.0, cz - 3.0, cx + 2.0, cy + 3.0, cz + 6.0);
			ctx.getInput().holdKey(InputConstants.KEY_X);
			ctx.waitTicks(6);
			int held = server.computeOnServer(s -> OpeAbilities.state(player(s)).held().size());
			System.out.println("[OpeSliceTest] Takt tient " + held + " blocs");
			check("Takt prend le haut de l'arbre en entier", held >= 15);
			ctx.waitTicks(8);
			ctx.takeScreenshot("ope_slice_8_takt");
			for (int i = 1; i <= 6; i++) {
				float k = i / 6.0F;
				look(ctx, -66.8F * k, -15.0F + 19.7F * k);   // vers le husk cible
			}
			ctx.waitTicks(4);
			ctx.takeScreenshot("ope_slice_8b_takt_suit");
			ctx.getInput().releaseKey(InputConstants.KEY_X);
			ctx.waitTicks(3);
			ctx.takeScreenshot("ope_slice_9_lancer");
			ctx.waitTicks(20);
			float hp = server.computeOnServer(s -> (float) husks(s, "cible").stream().mapToDouble(h -> h.getHealth()).min().orElse(-1));
			System.out.println(String.format(Locale.ROOT, "[OpeSliceTest] husk touché par l'arbre lancé : vie %.1f/20", hp));
			check("l'arbre lancé touche le husk (une seule fois)", hp > 0 && hp < 12.0F);
			server.runCommand("kill @e[type=minecraft:husk]");
			ctx.waitTicks(OpeSlice.COOLDOWN);

			// ---------------------------------------------------------------- vers le sol : entaille de 2 blocs au plus
			look(ctx, -90.0F, 8.0F);
			TestCamera.lookAt(cx + 5.0, cy + 6.0, cz - 7.0, cx + 5.0, cy - 1.0, cz);
			ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
			sweep(ctx, i -> new float[] {-90.0F, 8.0F + 7.0F * i}, 9, -1, null);
			ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
			ctx.waitTicks(16);
			ctx.takeScreenshot("ope_slice_4_sol");
			int top = 0, second = 0, third = 0;
			for (int dx = 1; dx <= 12; dx++) {
				top += air(dx, -1, 0) ? 1 : 0;
				second += air(dx, -2, 0) ? 1 : 0;
				third += air(dx, -3, 0) ? 1 : 0;
			}
			System.out.println(String.format(Locale.ROOT, "[OpeSliceTest] sol : 1re couche coupée sur %d blocs, 2e sur %d, 3e sur %d", top, second, third));
			check("le sol est entaillé", top >= 5);
			check("jamais plus de 2 blocs de profondeur", third == 0);
			ctx.waitTicks(OpeSlice.COOLDOWN);

			// ---------------------------------------------------------------- 1re personne : coupe en diagonale
			TestCamera.active = false;
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			ctx.getInput().pressKey(InputConstants.KEY_F1);
			server.runOnServer(s -> {
				ServerLevel level = (ServerLevel) player(s).level();
				tree(level, -3, -9);
				tree(level, 2, -10);
				tree(level, 6, -8);
			});
			summon(1, -7, "fp");
			look(ctx, 150.0F, -14.0F);
			ctx.waitTicks(3);
			ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
			sweep(ctx, i -> new float[] {150.0F + 6.0F * i, -14.0F + 2.0F * i}, 11, 7, "ope_slice_5_1re_personne_trace");
			ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
			ctx.waitTicks(2);
			ctx.takeScreenshot("ope_slice_6_1re_personne_coupe");
			ctx.waitTicks(12);
			ctx.takeScreenshot("ope_slice_7_1re_personne_apres");
			check("1re personne : le husk coupé", count("fp", true) == 1);
			ctx.waitTicks(OpeCut.MOB_TICKS);
			server.runCommand("kill @e[type=minecraft:husk]");
			ctx.waitTicks(OpeSlice.COOLDOWN);

			// ---------------------------------------------------------------- à main nue : rien
			server.runOnServer(s -> tree((ServerLevel) player(s).level(), 0, 9));
			ctx.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(2));
			ctx.waitTicks(2);
			look(ctx, -30.0F, 0.0F);
			ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
			sweep(ctx, i -> new float[] {-30.0F + 6.0F * i, 0.0F}, 11, -1, null);
			ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
			ctx.waitTicks(4);
			check("à main nue : rien de coupé", !air(0, 1, 9));

			// ---------------------------------------------------------------- simple clic avec l'épée : rien
			ctx.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(1));
			look(ctx, 0.0F, 0.0F);
			ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
			ctx.waitTicks(4);
			check("simple clic : rien de coupé", !air(0, 1, 9));

			// ---------------------------------------------------------------- ROOM fermée : rien
			int before = floating(null);
			ctx.getInput().pressKey(InputConstants.KEY_B);
			ctx.waitTicks(15);
			check("ROOM fermée", !server.computeOnServer(s -> OpeAbilities.state(player(s)).open()));
			ctx.waitTicks(30);
			int after = floating(null);
			System.out.println("[OpeSliceTest] ROOM fermée : morceaux en l'air avant " + before + ", après " + after);
			check("ROOM fermée : les morceaux retombent", before > 0 && after == 0);
			look(ctx, -30.0F, 0.0F);
			ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
			sweep(ctx, i -> new float[] {-30.0F + 6.0F * i, 0.0F}, 11, -1, null);
			ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
			ctx.waitTicks(4);
			check("ROOM fermée : rien de coupé", !air(0, 1, 9));

			System.out.println("[OpeSliceTest] " + (failures == 0 ? "TOUT OK" : failures + " ÉCHEC(S)"));
		}
	}

	/** Pendant que le clic est tenu : un regard par tick (yaw, pitch) ; capture shotName au tick shotAt. */
	private static void sweep(ClientGameTestContext ctx, IntFunction<float[]> at, int ticks, int shotAt, String shotName) {
		for (int i = 0; i < ticks; i++) {
			float[] yp = at.apply(i);
			ctx.runOnClient(mc -> {
				mc.player.setYRot(yp[0]);
				mc.player.setXRot(yp[1]);
				mc.player.setYHeadRot(yp[0]);
			});
			ctx.waitTick();
			if (i == shotAt && shotName != null) {
				ctx.takeScreenshot(shotName);
			}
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

	/** Blocs flottants (sans pesanteur) de ce type, ou de tout type si block est null. */
	private static int floating(net.minecraft.world.level.block.Block block) {
		return server.computeOnServer(s -> player(s).level().getEntitiesOfClass(FallingBlockEntity.class, area(),
				e -> e.isNoGravity() && (block == null || e.getBlockState().is(block))).size());
	}

	private static boolean air(int dx, int dy, int dz) {
		return server.computeOnServer(s -> player(s).level().getBlockState(new BlockPos(bx + dx, by + dy, bz + dz)).isAir());
	}

	private static void look(ClientGameTestContext ctx, float yaw, float pitch) {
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
		ctx.waitTicks(2);
	}

	private static void check(String label, boolean ok) {
		if (!ok) {
			failures++;
		}
		System.out.println("[OpeSliceTest] " + label + " : " + (ok ? "OK" : "ÉCHEC"));
	}

	private static void summon(double dx, double dz, String tag) {
		server.runCommand(String.format(Locale.ROOT, "summon minecraft:husk %.2f %.2f %.2f {PersistenceRequired:1b,Silent:1b,NoAI:1b,Tags:[\"%s\"],Rotation:[180f,0f]}",
				cx + dx, cy, cz + dz, tag));
	}

	private static List<Husk> husks(MinecraftServer s, String tag) {
		ServerPlayer p = player(s);
		List<Husk> out = new ArrayList<>();
		for (Husk h : p.level().getEntitiesOfClass(Husk.class, new AABB(cx - 30, cy - 5, cz - 30, cx + 30, cy + 30, cz + 40))) {
			if (h.entityTags().contains(tag)) {
				out.add(h);
			}
		}
		return out;
	}

	private static int count(String tag, boolean cut) {
		return server.computeOnServer(s -> (int) husks(s, tag).stream().filter(h -> h.hasAttached(OpeCut.TYPE) == cut).count());
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
