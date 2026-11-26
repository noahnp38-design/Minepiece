package minepiece.noah.test;

import java.util.Set;

import minepiece.noah.MinePiece;
import minepiece.noah.world.baratie.Baratie;
import minepiece.noah.world.baratie.BaratiePiece;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.Vec3;

/**
 * Captures du Baratie GÉNÉRÉ NATURELLEMENT dans un vrai monde (préréglage normal, graine fixée) : localisé comme avec
 * /locate structure minepiece:baratie, chunks chargés, puis vues extérieures et intérieures. Préfixe : baratie_.
 *   ./gradlew runClientGameTest     (captures : build/run/clientGameTest/screenshots)
 */
public class BaratieVisualTest implements FabricClientGameTest {
	private static BlockPos origin;
	private static Rotation rotation;
	private static boolean guiHidden;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ctx.getInput().resizeWindow(1600, 900);
		ctx.runOnClient(mc -> {
			mc.options.renderDistance().set(12);
			mc.options.fov().set(75);
		});
		try (TestSingleplayerContext sp = ctx.worldBuilder().adjustSettings(st -> {
			var presets = st.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET);
			st.setWorldType(new WorldCreationUiState.WorldTypeEntry(presets.getOrThrow(WorldPresets.NORMAL)));
			st.setSeed("baratie");
			st.setGenerateStructures(true);   // désactivé par les réglages « cohérents » des tests
		}).create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(40);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			boolean found = server.computeOnServer(BaratieVisualTest::locate);
			if (!found) {
				MinePiece.LOGGER.error("[baratie] aucun Baratie trouvé");
				return;
			}
			server.runOnServer(s -> player(s).setGameMode(GameType.SPECTATOR));
			gui(ctx, false);

			look(ctx, sp, w(62, 42, 52), w(0, 14, 0), "baratie_1_aerien");
			look(ctx, sp, w(-70, 34, -46), w(0, 14, 0), "baratie_2_aerien_poupe");
			look(ctx, sp, w(0, 17, 44), w(0, 16, 0), "baratie_3_flanc_baratie");
			look(ctx, sp, w(56, 7, 20), w(32, 5, 0), "baratie_4_tete_de_poisson");
			look(ctx, sp, w(-36, 2, 24), w(0, 9, 0), "baratie_5_pont");
			look(ctx, sp, w(28, 23, -22), w(0, 32, 0), "baratie_6_mats_voiles");
			look(ctx, sp, w(0, 85, 1), w(0, 0, 0), "baratie_7_vue_du_ciel");
			look(ctx, sp, w(-4, 2, 9), w(17, 2.6, 0), "baratie_8_salle_bar");
			look(ctx, sp, w(14, 2, 2), w(-16, 2.2, -2), "baratie_9_salle");
			look(ctx, sp, w(17, 9, 1), w(-8, 9.5, -7), "baratie_10_cuisine");
			look(ctx, sp, w(17, 15, 1), w(-8, 15.5, 6), "baratie_11_couchettes");
			look(ctx, sp, w(5, 21, 1), w(-8, 21.8, -1), "baratie_12_bureau_du_chef");
			look(ctx, sp, w(40, 5, -6), w(30, 3.5, 0), "baratie_13_bouche");
			server.runCommand("time set midnight");
			look(ctx, sp, w(60, 30, 48), w(0, 12, 0), "baratie_14_nuit");
		}
	}

	/** Trouve le Baratie le plus proche, charge tous ses chunks, mémorise son centre et sa rotation. */
	private static boolean locate(MinecraftServer s) {
		ServerLevel level = s.overworld();
		var registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		var holder = registry.getOrThrow(Baratie.KEY);
		BlockPos near = level.findNearestMapStructure(HolderSet.direct(holder), level.getRespawnData().pos(), 100, false);
		if (near == null) {
			return false;
		}
		Structure structure = holder.value();
		StructureStart start = level.getChunk(near.getX() >> 4, near.getZ() >> 4).getStartForStructure(structure);
		if (start == null || start.getPieces().isEmpty()) {
			MinePiece.LOGGER.error("[baratie] départ de structure introuvable en {}", near);
			return false;
		}
		for (StructurePiece piece : start.getPieces()) {
			if (piece instanceof BaratiePiece bp) {
				origin = bp.origin();
				rotation = bp.rotation();
			}
		}
		var box = start.getBoundingBox();
		for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) {
			for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
				level.getChunk(x, z);
			}
		}
		MinePiece.LOGGER.info("[baratie] trouvé en {} (rotation {}), à {} blocs du point d'apparition", origin, rotation,
				(int) Math.sqrt(origin.distSqr(level.getRespawnData().pos())));
		return origin != null;
	}

	/** Point local du bateau (x vers la proue, z en travers, y = 0 au niveau de la mer) en coordonnées du monde. */
	private static Vec3 w(double x, double y, double z) {
		double rx = switch (rotation) {
			case CLOCKWISE_90 -> -z;
			case CLOCKWISE_180 -> -x;
			case COUNTERCLOCKWISE_90 -> z;
			default -> x;
		};
		double rz = switch (rotation) {
			case CLOCKWISE_90 -> x;
			case CLOCKWISE_180 -> -z;
			case COUNTERCLOCKWISE_90 -> -x;
			default -> z;
		};
		return new Vec3(origin.getX() + rx + 0.5, origin.getY() + y, origin.getZ() + rz + 0.5);
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void gui(ClientGameTestContext ctx, boolean visible) {
		if (guiHidden == !visible) {
			return;
		}
		ctx.getInput().pressKey(o -> o.keyToggleGui);
		guiHidden = !visible;
	}

	private static float yaw(Vec3 from, Vec3 to) {
		return (float) Math.toDegrees(Math.atan2(-(to.x - from.x), to.z - from.z));
	}

	private static float pitch(Vec3 from, Vec3 to) {
		double dx = to.x - from.x;
		double dz = to.z - from.z;
		return (float) -Math.toDegrees(Math.atan2(to.y - from.y, Math.sqrt(dx * dx + dz * dz)));
	}

	/** Caméra (pieds en feet) qui vise target, attend l'affichage des chunks, capture. */
	private static void look(ClientGameTestContext ctx, TestSingleplayerContext sp, Vec3 feet, Vec3 target, String name) {
		Vec3 eye = feet.add(0, 1.62, 0);
		float yaw = yaw(eye, target);
		float pitch = pitch(eye, target);
		sp.getServer().runOnServer(s -> player(s).teleportTo(s.overworld(), feet.x, feet.y, feet.z, Set.of(), yaw, pitch, true));
		ctx.waitTicks(10);
		try {
			sp.getConnection().waitForChunksRender(false, 400);
		} catch (AssertionError e) {
			MinePiece.LOGGER.warn("[baratie] chunks pas tous affichés pour {}", name);
		}
		ctx.waitTicks(30);
		ctx.takeScreenshot(name);
	}
}
