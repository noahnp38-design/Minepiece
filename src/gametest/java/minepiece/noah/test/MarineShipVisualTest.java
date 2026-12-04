package minepiece.noah.test;

import minepiece.noah.entity.MarineEntity;
import minepiece.noah.world.marine.MarineShip;
import minepiece.noah.world.marine.MarineShipPiece;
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
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;

/**
 * Navire de la Marine GÉNÉRÉ NATURELLEMENT dans un vrai monde (graine fixée, MS_SEED) : trouvé comme avec
 * /locate structure minepiece:marine_ship, filmé de face, de profil, de trois-quarts, sur le pont, dans la cabine et du
 * dessus ; vérifie que l'équipage de Marines est à bord.
 *   captures : build/run/clientGameTest/screenshots, préfixe ms_ ; vérifications : lignes "[MARINE-SHIP] ...".
 */
public class MarineShipVisualTest implements FabricClientGameTest {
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
			boolean found = server.computeOnServer(MarineShipVisualTest::locate);
			System.out.println("[MARINE-SHIP] navire " + (found ? "trouvé en " + origin + " (rotation " + rotation + ")" : "INTROUVABLE"));
			if (!found) return;
			server.runCommand("gamemode spectator @a");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			TestCamera.hideHud = true;
			shot(ctx, server, "ms_trois_quarts", 50, 20, 40, 2, 20, 0);
			int marines = server.computeOnServer(s -> s.overworld().getEntitiesOfClass(MarineEntity.class,
					new AABB(origin).inflate(40, 30, 40)).size());
			System.out.println("[MARINE-SHIP] Marines à bord : " + marines + (marines >= 6 ? " : OK" : " : ÉCHEC"));
			shot(ctx, server, "ms_face", 64, 16, 0, 0, 20, 0);
			shot(ctx, server, "ms_maquette", 52, 10, -44, 0, 19, 0);
			shot(ctx, server, "ms_profil", 4, 18, 70, 4, 21, 0);
			shot(ctx, server, "ms_poupe", -56, 20, -32, -6, 16, 0);
			shot(ctx, server, "ms_pont", -12, 12.6, 3.5, 16, 9, 0);
			shot(ctx, server, "ms_tourelle", 38, 17, 9, 24, 13, 0);
			shot(ctx, server, "ms_cabine", -23.2, 11.6, 0.5, -28, 10.8, 0.5);
			shot(ctx, server, "ms_coque", -40, 4, 26, -18, 7, 0);
			shot(ctx, server, "ms_dessus", 0, 80, 1, 0, 0, 0);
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

	private static boolean locate(MinecraftServer s) {
		ServerLevel level = s.overworld();
		var holder = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(MarineShip.KEY);
		BlockPos near = level.findNearestMapStructure(HolderSet.direct(holder), level.getRespawnData().pos(), 100, false);
		if (near == null) return false;
		StructureStart start = level.getChunk(near.getX() >> 4, near.getZ() >> 4).getStartForStructure(holder.value());
		if (start == null) return false;
		for (StructurePiece piece : start.getPieces()) {
			if (piece instanceof MarineShipPiece mp) {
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
