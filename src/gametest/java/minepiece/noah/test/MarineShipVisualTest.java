package minepiece.noah.test;

import java.util.ArrayList;
import java.util.List;

import com.mojang.datafixers.util.Pair;
import minepiece.noah.entity.MarineEntity;
import minepiece.noah.world.marine.MarineShip;
import minepiece.noah.world.marine.MarineShipModel;
import minepiece.noah.world.marine.MarineShipPiece;
import minepiece.noah.world.marine.MarineShipShape;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;

/**
 * Grand navire de guerre de la Marine, dans un vrai monde (graine MS_SEED, « marine » par défaut) :
 * 1. le navire GÉNÉRÉ NATURELLEMENT le plus proche du point d'apparition (comme /locate structure minepiece:marine_ship) :
 *    vérifications et quelques vues (préfixe msn_) ;
 * 2. un navire posé par la commande /navire_marine en haute mer : vérifications et toutes les vues (préfixe ms_) :
 *    avant, arrière, profil, trois-quarts, aérien, pont, proue, roue, flottaison, puis les pièces intérieures.
 * MS_PHASE = nat, cmd ou all (défaut). Captures : build/run/clientGameTest/screenshots ; lignes "[MARINE-SHIP] ...".
 */
public class MarineShipVisualTest implements FabricClientGameTest {
	private static BlockPos origin;
	private static Rotation rotation;

	@Override
	public void runTest(ClientGameTestContext ctx) {
		String phase = System.getenv().getOrDefault("MS_PHASE", "all");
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
			server.runCommand("gamemode spectator @a");
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			TestCamera.hideHud = true;

			BlockPos natural = null;
			if (!phase.equals("cmd")) {
				boolean found = server.computeOnServer(MarineShipVisualTest::locate);
				System.out.println("[MARINE-SHIP] navire naturel " + (found ? "trouvé en " + origin + " (rotation " + rotation + ")" : "INTROUVABLE"));
				if (found) {
					natural = origin;
					shot(ctx, server, "msn_trois_quarts", 40, 16, 36, -2, 13, 0);
					ctx.waitTicks(20);
					server.runOnServer(s -> report(s, "naturel"));
					shot(ctx, server, "msn_profil", 0, 15, 58, 0, 16, 0);
					shot(ctx, server, "msn_aerien", 38, 50, 38, 0, 8, 0);
					shot(ctx, server, "msn_pont", -15.5, 11.5, 5.5, 16, 6, -1);
				}
			}
			if (!phase.equals("nat")) {
				BlockPos from = natural == null ? null : natural.offset(600, 0, 600);
				boolean site = server.computeOnServer(s -> deepSea(s, from));
				if (site) {
					ctx.waitTicks(5);
					server.runCommand("execute as @a at @s run navire_marine est");
				}
				boolean placed = site && server.computeOnServer(s -> !s.overworld().getBlockState(at(0, MarineShipShape.DECK, 0)).isAir());
				System.out.println("[MARINE-SHIP] navire de la commande " + (placed ? "posé en " + origin + " (rotation " + rotation + ")" : "NON POSÉ"));
				if (placed) {
					ctx.waitTicks(200);   // le temps que la lumière soit recalculée sur tout le navire
					server.runOnServer(s -> report(s, "commande"));
					shot(ctx, server, "ms_trois_quarts", 40, 16, 36, -2, 13, 0);
					shot(ctx, server, "ms_face", 62, 11, 0.5, 0, 14, 0);
					shot(ctx, server, "ms_profil", 0, 15, 58, 0, 16, 0);
					shot(ctx, server, "ms_poupe", -58, 13, 0.5, 0, 13, 0);
					shot(ctx, server, "ms_trois_quarts_arriere", -44, 17, -36, 0, 13, 0);
					shot(ctx, server, "ms_aerien", 0.5, 85, 0.5, 0, 0, 0.6);
					shot(ctx, server, "ms_aerien_3q", 38, 50, 38, 0, 8, 0);
					shot(ctx, server, "ms_flottaison", 30, 1.5, 28, 0, 1, 0);
					shot(ctx, server, "ms_pont", -15.5, 11.5, 5.5, 16, 6, -1);
					shot(ctx, server, "ms_pont_avant", 18, 11, -5.5, -16, 6, 1);
					shot(ctx, server, "ms_proue", 40, 12, 14, 26, 8, 0);
					shot(ctx, server, "ms_roue", -6, 3, 32, -6, 1, 12);
					shot(ctx, server, "ms_voiles", 40, 24, 3, 2, 22, 0);
					shot(ctx, server, "ms_roue_dessus", -6, 15, 21, -6, 4, 9);
					shot(ctx, server, "ms_escalier_pont", 12, 9, 6.5, 7.5, 2, 3.5);
					shot(ctx, server, "ms_escalier_gaillard", 12.5, 7.5, -0.5, 18, 7, 4);
					shot(ctx, server, "ms_escalier_dunette", -15.5, 8, -1, -15.5, 9, 6);
					server.runCommand("effect give @a night_vision infinite 0 true");
					shot(ctx, server, "ms_int_cabine_capitaine", -27.3, 7.2, 2.6, -30, 5.5, -2.5);
					shot(ctx, server, "ms_int_reunion", -23.2, 7.5, -4, -25, 5.5, 3);
					shot(ctx, server, "ms_int_batterie", 2.5, 2.8, 0, 12, 2, 8);
					shot(ctx, server, "ms_int_dortoir", 15.3, 2.8, 0, 21, 1.5, 3);
					shot(ctx, server, "ms_int_refectoire", 0.3, 2.8, 0, -8, 1.5, 2);
					shot(ctx, server, "ms_int_cuisine", -10.2, 2.8, 0, -17, 1.5, 3);
					shot(ctx, server, "ms_int_armurerie", 22.8, 2.8, 0, 28, 1.5, 2);
					shot(ctx, server, "ms_int_prison", -11.3, -1.4, 0, -21, -3, 3);
					shot(ctx, server, "ms_int_vivres", 12.3, -1.4, 0, 21, -3, 3);
					shot(ctx, server, "ms_int_technique", -0.3, -1.4, 0, -9, -3, 4);
					shot(ctx, server, "ms_int_escalier_faux_pont", 3.5, 2.6, 0.5, 9, 3, 3.5);
					shot(ctx, server, "ms_int_escalier_cale", 3.5, 2.6, -0.5, -3, -1, 3.5);
					shot(ctx, server, "ms_int_escalier_commande", -19.5, 7.6, -3.5, -21, 2.5, 3.5);
					server.runCommand("effect clear @a night_vision");
				}
			}
			TestCamera.active = false;
			TestCamera.hideHud = false;
		}
	}

	/** Caméra en (ex, ey, ez) vers (tx, ty, tz), en coordonnées du navire (proue à +x, y = 0 premier bloc d'air). */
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

	private static BlockPos at(int x, int y, int z) {
		double[] w = world(x, z);
		return BlockPos.containing(w[0], origin.getY() + y, w[1]);
	}

	/** Navire naturel le plus proche du point d'apparition, chunks générés. */
	private static boolean locate(MinecraftServer s) {
		ServerLevel level = s.overworld();
		var holder = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(MarineShip.KEY);
		BlockPos spawn = level.getRespawnData().pos();
		BlockPos near = level.findNearestMapStructure(HolderSet.direct(holder), spawn, 150, false);
		if (near == null) return false;
		StructureStart start = level.getChunk(near.getX() >> 4, near.getZ() >> 4).getStartForStructure(holder.value());
		if (start == null) return false;
		origin = null;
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
		if (origin != null) {
			System.out.println("[MARINE-SHIP] distance au point d'apparition : " + (int) Math.sqrt(origin.distSqr(spawn.atY(origin.getY()))) + " blocs");
		}
		return origin != null;
	}

	/**
	 * Haute mer (océan profond) loin du navire naturel : le joueur s'y place, regarde vers le nord, et lance
	 * /navire_marine est (navire 22 blocs devant lui, proue vers l'est).
	 */
	private static boolean deepSea(MinecraftServer s, BlockPos from) {
		ServerLevel level = s.overworld();
		ServerPlayer p = player(s);
		BlockPos start = from != null ? from : level.getRespawnData().pos();
		Pair<BlockPos, Holder<Biome>> ocean = level.findClosestBiome3d(b -> b.is(Biomes.DEEP_OCEAN) || b.is(Biomes.DEEP_LUKEWARM_OCEAN)
				|| b.is(Biomes.DEEP_COLD_OCEAN), start, 6400, 32, 64);
		if (ocean == null) return false;
		BlockPos o = ocean.getFirst();
		int sea = level.getSeaLevel();
		level.getChunk(o.getX() >> 4, o.getZ() >> 4);
		System.out.println("[MARINE-SHIP] haute mer en " + o.getX() + " " + o.getZ() + ", fond en y = "
				+ level.getHeight(Heightmap.Types.OCEAN_FLOOR, o.getX(), o.getZ()) + " (mer : " + sea + ")");
		p.teleportTo(level, o.getX() + 0.5, sea + 6, o.getZ() + 22.5, java.util.Set.of(), 180.0F, 0.0F, true);
		origin = new BlockPos(o.getX(), sea, o.getZ() + 22).relative(net.minecraft.core.Direction.NORTH, 22);
		rotation = Rotation.NONE;
		return true;
	}

	/** Vérifications : blocs posés, coque sèche, coffres remplis, voiles et logo, équipage. */
	private static void report(MinecraftServer s, String what) {
		ServerLevel level = s.overworld();
		MarineShipModel model = MarineShipModel.get();
		int cells = 0, wrong = 0, wet = 0, sail = 0, logo = 0;
		BlockState white = Blocks.WOOL.pick(net.minecraft.world.item.DyeColor.WHITE).defaultBlockState();
		BlockState blue = Blocks.WOOL.pick(net.minecraft.world.item.DyeColor.BLUE).defaultBlockState();
		List<String> wrongList = new ArrayList<>();
		for (int x = MarineShipModel.MIN_X; x <= MarineShipModel.MAX_X; x++) {
			for (int y = MarineShipModel.MIN_Y; y <= MarineShipModel.MAX_Y; y++) {
				for (int z = MarineShipModel.MIN_Z; z <= MarineShipModel.MAX_Z; z++) {
					BlockState m = model.at(x, y, z);
					BlockPos p = at(x, y, z);
					BlockState w = level.getBlockState(p);
					if (model.dry(x, y, z) && !w.getFluidState().isEmpty()) wet++;
					if (m == null) continue;
					cells++;
					if (w.getBlock() != m.getBlock()) {
						wrong++;
						if (wrongList.size() < 8) wrongList.add("(" + x + "," + y + "," + z + ") " + m.getBlock() + " -> " + w.getBlock());
					}
					if (w == white) sail++;
					if (w == blue) logo++;
				}
			}
		}
		System.out.println("[MARINE-SHIP] " + what + " : " + cells + " cases du modèle, " + wrong + " différentes" + (wrong == 0 ? " : OK" : " " + wrongList));
		System.out.println("[MARINE-SHIP] " + what + " : eau dans la coque : " + wet + (wet == 0 ? " : OK (pièces sèches)" : " : ÉCHEC"));
		System.out.println("[MARINE-SHIP] " + what + " : voiles " + sail + " blocs de laine blanche, logo " + logo + " blocs de laine bleue"
				+ (sail > 500 && logo > 60 ? " : OK" : " : ÉCHEC"));
		int chests = 0, filled = 0;
		java.util.Map<String, Integer> captain = new java.util.TreeMap<>();
		for (MarineShipModel.Loot l : model.loots()) {
			BlockPos p = at(l.x(), l.y(), l.z());
			if (level.getBlockEntity(p) instanceof RandomizableContainer rc) {
				chests++;
				boolean hasTable = rc.getLootTable() != null;
				rc.unpackLootTable(player(s));
				if (rc instanceof Container c && !c.isEmpty()) {
					filled++;
					if (l.table().equals("navire_capitaine")) {
						for (int i = 0; i < c.getContainerSize(); i++) {
							if (!c.getItem(i).isEmpty()) captain.merge(c.getItem(i).getItem().toString(), c.getItem(i).getCount(), Integer::sum);
						}
					}
				} else {
					System.out.println("[MARINE-SHIP] " + what + " : coffre vide " + l + (hasTable ? "" : " (sans table)"));
				}
			} else {
				System.out.println("[MARINE-SHIP] " + what + " : pas de conteneur en " + l + " : " + level.getBlockState(p).getBlock());
			}
		}
		System.out.println("[MARINE-SHIP] " + what + " : " + chests + "/" + model.loots().size() + " conteneurs, " + filled + " remplis"
				+ (filled == model.loots().size() ? " : OK" : " : ÉCHEC"));
		System.out.println("[MARINE-SHIP] " + what + " : coffre du capitaine : " + captain);
		List<MarineEntity> marines = level.getEntitiesOfClass(MarineEntity.class, new AABB(origin).inflate(40, 30, 40));
		int named = 0, gunners = 0;
		for (MarineEntity m : marines) {
			if (m instanceof minepiece.noah.entity.MarineOfficerEntity officer) {   // gradés : commandants et capitaine
				named++;
				System.out.println("[MARINE-SHIP] " + what + " : " + officer.getName().getString() + " (" + (int) m.getMaxHealth() + " PV) en "
						+ m.blockPosition());
			}
			if (m.getType() == minepiece.noah.entity.ModEntities.MARINE_GUNNER) gunners++;
		}
		System.out.println("[MARINE-SHIP] " + what + " : Marines à bord : " + marines.size() + " dont " + gunners + " tireurs et " + named
				+ " gradés (attendu " + model.crew().size() + ")" + (marines.size() == model.crew().size() ? " : OK" : " : ÉCHEC"));
		MarineShipWalk.report(level, MarineShipVisualTest::at, what);
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}
}
