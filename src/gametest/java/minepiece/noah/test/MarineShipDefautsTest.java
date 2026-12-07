package minepiece.noah.test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.mojang.datafixers.util.Pair;
import minepiece.noah.world.marine.MarineShipModel;
import minepiece.noah.world.marine.MarineShipShape;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/**
 * Défauts signalés par le joueur sur le grand navire de la Marine (06/12) : vues des mêmes endroits que ses captures
 * (escalier de la dunette vu du haut, quartier des officiers, flanc au ras de l'eau près du dernier canon du faux-pont,
 * hublots), contrôle de passage à pied ({@link MarineShipWalk}) et plan du modèle couche par couche
 * (marine_couches.txt dans le dossier du jeu de test). Navire posé par /navire_marine en haute mer, proue vers l'est
 * (repère local = repère monde décalé). Préfixe des captures : msd_ ; lignes "[MARINE-DEFAUTS] ...".
 */
public class MarineShipDefautsTest implements FabricClientGameTest {
	private static BlockPos origin;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		ctx.getInput().resizeWindow(1600, 900);
		ctx.runOnClient(mc -> {
			mc.options.renderDistance().set(8);
			mc.options.fov().set(70);
		});
		try (TestSingleplayerContext sp = ctx.worldBuilder().adjustSettings(st -> {
			var presets = st.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET);
			st.setWorldType(new WorldCreationUiState.WorldTypeEntry(presets.getOrThrow(WorldPresets.NORMAL)));
			st.setSeed(System.getenv().getOrDefault("MS_SEED", "marine"));
			st.setGenerateStructures(false);
		}).create()) {
			TestServerContext server = sp.getServer();
			server.runOnServer(s -> dumpLayers());   // (après le chargement du monde : le modèle crée des objets)
			ctx.waitTicks(40);
			ctx.setScreen(() -> null);
			ctx.waitTicks(5);
			ctx.setScreen(() -> null);
			server.runCommand("time set 6000");
			server.runCommand("weather clear");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule advance_weather false");
			server.runCommand("gamemode spectator @a");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			TestCamera.hideHud = true;

			boolean site = server.computeOnServer(MarineShipDefautsTest::deepSea);
			if (site) {
				ctx.waitTicks(5);
				server.runCommand("execute as @a at @s run navire_marine est");
			}
			boolean placed = site && server.computeOnServer(s -> !s.overworld().getBlockState(at(0, MarineShipShape.DECK, 0)).isAir());
			System.out.println("[MARINE-DEFAUTS] navire " + (placed ? "posé en " + origin : "NON POSÉ"));
			if (placed) {
				ctx.waitTicks(200);
				server.runOnServer(s -> MarineShipWalk.report(s.overworld(), MarineShipDefautsTest::at, "défauts"));
				// 1. pont : escalier de la dunette vu du haut (capture 1 du joueur), puis du pont
				shot(ctx, server, "msd_1_dunette_haut", -19.5, 12.2, 7.5, -12, 5, 4.5);
				shot(ctx, server, "msd_1_palier_dessus", -18.5, 13.0, 8.3, -13.5, 5.0, 6.5);
				shot(ctx, server, "msd_1_dunette_pont", -7.5, 7.0, 7.5, -16, 6.5, 6.5);
				shot(ctx, server, "msd_1_dunette_babord", -19.5, 12.2, -7.5, -12, 5, -4.5);
				shot(ctx, server, "msd_1_gaillard", 21.5, 11.2, 7.5, 14, 5, 4.5);
				shot(ctx, server, "msd_1_gaillard_pont", 11.5, 7.0, 7.5, 18, 7.0, 5.0);
				// 4-5. flanc au ras de l'eau : canons du faux-pont, hublots
				shot(ctx, server, "msd_4_flanc_tribord", 9.5, 3.0, 19.5, 14, 2, 8);
				shot(ctx, server, "msd_5_flanc_babord", 14.5, 3.5, -19.5, 10, 2, -8);
				shot(ctx, server, "msd_5_hublots", 21.5, 2.8, 12.5, 21, 2.5, 6);
				// 2-3. intérieur : quartier des officiers (bout arrière du faux-pont)
				server.runCommand("effect give @a night_vision infinite 0 true");
				shot(ctx, server, "msd_3_officiers_couloir", -28.6, 2.62, 0.5, -26.5, 2.2, -4);
				shot(ctx, server, "msd_2_officiers_poupe", -24.5, 2.62, 0.5, -31, 2.0, -1);
				shot(ctx, server, "msd_2_officiers_cabine", -24.5, 2.62, 4.5, -30, 2.0, 3.5);
				shot(ctx, server, "msd_2_couloir_avant", -27.5, 2.62, 0.5, 0, 2.2, 0.5);
				shot(ctx, server, "msd_2_dortoir", 15.5, 2.62, 0.5, 21, 1.6, 6);
				shot(ctx, server, "msd_2_armurerie", 22.5, 2.62, -0.5, 28, 1.6, 4);
				shot(ctx, server, "msd_2_commande", -19.5, 7.62, 0.5, -30, 6.5, 2);
				shot(ctx, server, "msd_2_cale_arriere", -22.5, -1.4, 0.5, -29, -2.5, 3);
				server.runCommand("effect clear @a night_vision");
			}
			TestCamera.active = false;
			TestCamera.hideHud = false;
		}
	}

	/** Caméra en (ex, ey, ez) vers (tx, ty, tz), en coordonnées du navire. */
	private static void shot(ClientGameTestContext ctx, TestServerContext server, String name, double ex, double ey, double ez, double tx, double ty,
			double tz) {
		double wx = origin.getX() + 0.5 + ex, wy = origin.getY() + ey, wz = origin.getZ() + 0.5 + ez;
		server.runOnServer(s -> player(s).teleportTo(s.overworld(), wx, wy, wz, java.util.Set.of(), 0.0F, 0.0F, true));
		TestCamera.lookAt(wx, wy, wz, origin.getX() + 0.5 + tx, origin.getY() + ty, origin.getZ() + 0.5 + tz);
		ctx.waitTicks(60);
		ctx.takeScreenshot(name);
	}

	private static BlockPos at(int x, int y, int z) {
		return origin.offset(x, y, z);
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	/** Océan profond : le joueur s'y place, regarde vers le nord ; /navire_marine est pose le navire 22 blocs devant lui. */
	private static boolean deepSea(MinecraftServer s) {
		ServerLevel level = s.overworld();
		Pair<BlockPos, Holder<Biome>> ocean = level.findClosestBiome3d(b -> b.is(Biomes.DEEP_OCEAN) || b.is(Biomes.DEEP_LUKEWARM_OCEAN)
				|| b.is(Biomes.DEEP_COLD_OCEAN), level.getRespawnData().pos(), 6400, 32, 64);
		if (ocean == null) return false;
		BlockPos o = ocean.getFirst();
		int sea = level.getSeaLevel();
		level.getChunk(o.getX() >> 4, o.getZ() >> 4);
		player(s).teleportTo(level, o.getX() + 0.5, sea + 6, o.getZ() + 22.5, java.util.Set.of(), 180.0F, 0.0F, true);
		origin = new BlockPos(o.getX(), sea, o.getZ());
		return true;
	}

	// ------------------------------------------------------------------ plan du modèle

	/** Plan du modèle couche par couche (x en colonnes, proue à droite ; z en lignes), pour relire la géométrie. */
	private static void dumpLayers() {
		MarineShipModel m = MarineShipModel.get();
		StringBuilder sb = new StringBuilder();
		sb.append("Légende : _ rien  . air  C béton cyan  T terre cuite cyan  B béton bleu  P prismarine (briques)  D prismarine sombre\n")
				.append("o chêne  s sapin  d chêne noir  f barrière  # barreaux  g vitre  / escalier  - dalle  | porte  = trappe  H échelle\n")
				.append("b lit  c coffre  r tonneau  l lanterne  L rondin  * autre\n");
		for (int y = 12; y >= -8; y--) {
			sb.append("\n=== y = ").append(y).append(" ===\n     ");
			for (int x = MarineShipModel.MIN_X; x <= MarineShipModel.MAX_X; x++) sb.append(Math.floorMod(x, 10) == 0 ? (char) ('0' + Math.abs(x / 10) % 10) : ' ');
			sb.append('\n');
			for (int z = MarineShipModel.MIN_Z; z <= MarineShipModel.MAX_Z; z++) {
				sb.append(String.format("%4d ", z));
				for (int x = MarineShipModel.MIN_X; x <= MarineShipModel.MAX_X; x++) sb.append(code(m.at(x, y, z)));
				sb.append('\n');
			}
		}
		// bordé percé : cases de la coque (MarineShipShape.shell) qui ne sont pas un bloc plein
		int holes = 0;
		StringBuilder hb = new StringBuilder();
		for (int x = MarineShipModel.MIN_X; x <= MarineShipModel.MAX_X; x++)
			for (int y = MarineShipModel.MIN_Y; y <= MarineShipModel.MAX_Y; y++)
				for (int z = 0; z <= MarineShipModel.MAX_Z; z++) {
					if (!MarineShipShape.shell(x, y, z)) continue;
					BlockState s = m.at(x, y, z);
					if (s != null && (s.canOcclude() || s.getBlock().toString().contains("glass"))) continue;   // (hublots en verre plein : voulus)
					holes++;
					hb.append("  (").append(x).append(',').append(y).append(',').append(z).append(") ").append(s == null ? "rien" : s.getBlock().toString()).append('\n');
				}
		sb.append("\n=== bordé non plein (z >= 0) : ").append(holes).append(" cases ===\n").append(hb);
		System.out.println("[MARINE-DEFAUTS] bordé non plein (z >= 0) : " + holes + " cases (détail dans marine_couches.txt)");
		try {
			Files.writeString(Path.of("marine_couches.txt"), sb.toString());
			System.out.println("[MARINE-DEFAUTS] plan écrit : " + Path.of("marine_couches.txt").toAbsolutePath());
		} catch (IOException e) {
			System.out.println("[MARINE-DEFAUTS] plan non écrit : " + e);
		}
	}

	private static char code(BlockState s) {
		if (s == null) return '_';
		if (s.isAir()) return '.';
		Block b = s.getBlock();
		if (s == Blocks.CONCRETE.pick(net.minecraft.world.item.DyeColor.CYAN).defaultBlockState()) return 'C';
		if (s == Blocks.DYED_TERRACOTTA.pick(net.minecraft.world.item.DyeColor.CYAN).defaultBlockState()) return 'T';
		if (s == Blocks.CONCRETE.pick(net.minecraft.world.item.DyeColor.BLUE).defaultBlockState()) return 'B';
		if (b == Blocks.PRISMARINE_BRICKS) return 'P';
		if (b == Blocks.DARK_PRISMARINE) return 'D';
		if (b == Blocks.OAK_PLANKS) return 'o';
		if (b == Blocks.SPRUCE_PLANKS) return 's';
		if (b == Blocks.DARK_OAK_PLANKS) return 'd';
		if (b instanceof FenceBlock) return 'f';
		if (b instanceof IronBarsBlock) return b == Blocks.IRON_BARS ? '#' : 'g';
		if (b instanceof StairBlock) return '/';
		if (b instanceof SlabBlock) return '-';
		if (b instanceof DoorBlock) return '|';
		if (b instanceof TrapDoorBlock) return '=';
		if (b instanceof LadderBlock) return 'H';
		if (b instanceof BedBlock) return 'b';
		if (b instanceof ChestBlock) return 'c';
		if (b instanceof BarrelBlock) return 'r';
		if (b instanceof LanternBlock) return 'l';
		if (b instanceof RotatedPillarBlock) return 'L';
		return '*';
	}
}
