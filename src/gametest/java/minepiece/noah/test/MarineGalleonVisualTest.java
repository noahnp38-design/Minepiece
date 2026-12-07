package minepiece.noah.test;

import minepiece.noah.entity.MarineEntity;
import minepiece.noah.world.marine.galleon.MarineGalleon;
import minepiece.noah.world.marine.galleon.MarineGalleonPiece;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;

/**
 * Galion de la Marine (minepiece:marine_galleon) GÉNÉRÉ NATURELLEMENT dans un vrai monde (graine fixée, MS_SEED) : trouvé comme avec
 * /locate structure minepiece:marine_galleon, filmé de face, de profil, de trois-quarts, sur le pont, du dessus et dans
 * chaque pièce (cabine du capitaine, salle des cartes, carré, cuisine, entrepont, réfectoire, armurerie, prison, cale) ;
 * vérifie que l'équipage de Marines est à bord et que chaque coffre a une table de butin qui donne des objets.
 *   captures : build/run/clientGameTest/screenshots, préfixe mg_ ; vérifications : lignes "[GALION] ...".
 */
public class MarineGalleonVisualTest implements FabricClientGameTest {
	private static BlockPos origin;
	private static Rotation rotation;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ctx.getInput().resizeWindow(1600, 900);
		ctx.runOnClient(mc -> {
			mc.options.renderDistance().set(12);
			mc.options.fov().set(70);
		});
		try (TestSingleplayerContext sp = ctx.worldBuilder().adjustSettings(st -> {
			var presets = st.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET);
			st.setWorldType(new WorldCreationUiState.WorldTypeEntry(presets.getOrThrow(WorldPresets.NORMAL)));
			st.setSeed(System.getenv().getOrDefault("MS_SEED", "marine"));
			st.setGenerateStructures(true);
		}).create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(40);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			server.runCommand("time set 6000");
			server.runCommand("weather clear");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule advance_weather false");
			boolean found = server.computeOnServer(MarineGalleonVisualTest::locate);
			System.out.println("[GALION] navire " + (found ? "trouvé en " + origin + " (rotation " + rotation + ")" : "INTROUVABLE"));
			if (!found) return;
			server.runCommand("gamemode spectator @a");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			TestCamera.hideHud = true;
			shot(ctx, server, "mg_trois_quarts", 50, 20, 40, 2, 20, 0);
			int marines = server.computeOnServer(s -> s.overworld().getEntitiesOfClass(MarineEntity.class,
					new AABB(origin).inflate(40, 30, 40)).size());
			System.out.println("[GALION] Marines à bord : " + marines + (marines >= 6 ? " : OK" : " : ÉCHEC"));
			shot(ctx, server, "mg_face", 64, 16, 0, 0, 20, 0);
			shot(ctx, server, "mg_maquette", 52, 10, -44, 0, 19, 0);
			shot(ctx, server, "mg_profil", 4, 18, 70, 4, 21, 0);
			shot(ctx, server, "mg_poupe", -56, 20, -32, -6, 16, 0);
			shot(ctx, server, "mg_pont", -12, 12.6, 3.5, 16, 9, 0);
			shot(ctx, server, "mg_tourelle", 38, 17, 9, 24, 13, 0);
			shot(ctx, server, "mg_coque", -40, 4, 26, -18, 7, 0);
			shot(ctx, server, "mg_dessus", 0, 80, 1, 0, 0, 0);
			System.out.println("[GALION] " + server.computeOnServer(MarineGalleonVisualTest::loot));
			int[] shown = server.computeOnServer(s -> {
				AABB area = new AABB(origin).inflate(45, 25, 45);
				return new int[] {s.overworld().getEntitiesOfClass(net.minecraft.world.entity.decoration.ItemFrame.class, area, f -> !f.getItem().isEmpty()).size(),
						s.overworld().getEntitiesOfClass(net.minecraft.world.entity.decoration.ArmorStand.class, area).size()};
			});
			System.out.println("[GALION] armurerie : " + shown[0] + " cadres garnis, " + shown[1] + " porte-armures"
					+ (shown[0] == 6 && shown[1] == 2 ? " : OK" : " : ÉCHEC"));
			// pièces intérieures (grand angle)
			ctx.runOnClient(mc -> mc.options.fov().set(95));
			shot(ctx, server, "mg_in_capitaine", -23, 11.5, 2.6, -27, 10.2, -2);
			shot(ctx, server, "mg_in_cartes", -23, 8.4, 3, -27, 7.2, -1.5);
			shot(ctx, server, "mg_in_carre", -14.2, 8.4, 3.4, -21, 7.2, -2);
			shot(ctx, server, "mg_in_cuisine", 20, 8.5, 0, 27, 7.2, 0);
			shot(ctx, server, "mg_in_dortoir", -3, 4.7, 0, -15, 3.6, 0);
			shot(ctx, server, "mg_in_refectoire", 14, 4.7, -3, 5, 3.3, 1);
			shot(ctx, server, "mg_in_armurerie", -19, 4.7, 2, -27, 3.4, -1);
			shot(ctx, server, "mg_in_prison", 20, 4.7, 0, 27, 3.4, 0);
			shot(ctx, server, "mg_in_cale", 17, 0.7, -2.5, -13, -2, 1.5);
			shot(ctx, server, "mg_in_cale2", -13, 0.7, 2.5, 14, -2, -1.5);
			shot(ctx, server, "mg_in_canon", -21, 4.6, -2.5, -27, 3.2, 1.5);
			ctx.runOnClient(mc -> mc.options.fov().set(70));
			TestCamera.active = false;
			TestCamera.hideHud = false;
		}
	}

	/** Caméra en (ex, ey, ez) vers (tx, ty, tz), en coordonnées du navire (proue à +x, y = 0 au niveau de la mer). */
	private static void shot(ClientGameTestContext ctx, TestServerContext server, String name, double ex, double ey, double ez, double tx, double ty,
			double tz) {
		double[] e = world(ex, ez), t = world(tx, tz);
		double wy = origin.getY() + ey;
		server.runOnServer(s -> player(s).teleportTo(s.overworld(), e[0], wy, e[1], java.util.Set.of(), 0.0F, 0.0F, true));
		TestCamera.lookAt(e[0], wy, e[1], t[0], origin.getY() + ty, t[1]);
		ctx.waitTicks(80);
		ctx.takeScreenshot(name);
	}

	private static double[] world(double x, double z) {
		double[] r = switch (rotation) {
			case CLOCKWISE_90 -> new double[] {-z, x};
			case CLOCKWISE_180 -> new double[] {-x, -z};
			case COUNTERCLOCKWISE_90 -> new double[] {z, -x};
			default -> new double[] {x, z};
		};
		return new double[] {origin.getX() + 0.5 + r[0], origin.getZ() + 0.5 + r[1]};
	}

	/** Coffres et tonneaux à butin du navire : nombre par table, objets obtenus en les ouvrant (le coffre du capitaine en détail). */
	private static String loot(MinecraftServer s) {
		ServerLevel level = s.overworld();
		java.util.Map<String, int[]> per = new java.util.TreeMap<>();
		StringBuilder captain = new StringBuilder();
		for (BlockPos p : BlockPos.betweenClosed(origin.offset(-45, -8, -45), origin.offset(45, 20, 45))) {
			if (!(level.getBlockEntity(p) instanceof RandomizableContainerBlockEntity c) || c.getLootTable() == null) continue;
			String t = c.getLootTable().identifier().getPath();
			c.unpackLootTable(null);
			int[] n = per.computeIfAbsent(t, k -> new int[2]);
			n[0]++;
			for (int i = 0; i < c.getContainerSize(); i++) {
				ItemStack it = c.getItem(i);
				if (it.isEmpty()) continue;
				n[1] += it.getCount();
				if (t.endsWith("capitaine")) captain.append(it.getCount()).append("x").append(it.getItem()).append(' ');
			}
		}
		int total = per.values().stream().mapToInt(a -> a[0]).sum();
		boolean ok = total >= 15 && per.size() == 7 && per.values().stream().allMatch(a -> a[1] > 0);
		return "butin : " + total + " conteneurs " + per.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()[0] + "/" + e.getValue()[1] + " objets")
				.toList() + " ; capitaine : " + captain + (ok ? ": OK" : ": ÉCHEC");
	}

	private static boolean locate(MinecraftServer s) {
		ServerLevel level = s.overworld();
		var holder = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(MarineGalleon.KEY);
		BlockPos near = level.findNearestMapStructure(HolderSet.direct(holder), level.getRespawnData().pos(), 100, false);
		if (near == null) return false;
		StructureStart start = level.getChunk(near.getX() >> 4, near.getZ() >> 4).getStartForStructure(holder.value());
		if (start == null) return false;
		for (StructurePiece piece : start.getPieces()) {
			if (piece instanceof MarineGalleonPiece mp) {
				origin = mp.origin();
				rotation = mp.rotation();
			}
		}
		var box = start.getBoundingBox();
		for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) {
			for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
				level.getChunk(x, z);
			}
		}
		return origin != null;
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
