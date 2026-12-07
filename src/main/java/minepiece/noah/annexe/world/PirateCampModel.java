package minepiece.noah.annexe.world;

import java.util.Map;

import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Camp de pirates sur une plage (environ 27 x 27) : palissade de pieux en épicéa (brèches au hasard), portail aux
 * crânes ouvert vers la mer (+x), feu de camp avec broche et bancs, tente du capitaine (noire à rayures blanches :
 * coffre du capitaine, or brut, table aux cartes, lanterne), deux tentes d'équipage rayées, tour de guet à plate-forme
 * et auvent, grand pavillon noir (crâne et tibias), canon et boulets, tonneaux et caisses, barque échouée dehors.
 * Gardiens : le capitaine, 4 pirates au sabre, 2 tireurs (tour de guet, portail).
 */
final class PirateCampModel extends AnnexeModel {
	private static final BlockState SAND = Blocks.SAND.defaultBlockState();
	private static final BlockState LOG = log(Blocks.SPRUCE_LOG, Direction.Axis.Y);
	private static final BlockState FENCE = Blocks.SPRUCE_FENCE.defaultBlockState();
	private static final BlockState PLANKS = Blocks.SPRUCE_PLANKS.defaultBlockState();
	private static final double RING_IN = 11.9, RING_OUT = 12.8;

	PirateCampModel(long seed, int variant) {
		super(AnnexeKind.PIRATE_CAMP, seed, variant);
		this.support = SAND;
		build();
		finish();
	}

	private void build() {
		// sol de sable (gravier et terre battue autour du feu), espace dégagé au-dessus
		for (int x = -14; x <= 14; x++) {
			for (int z = -14; z <= 14; z++) {
				double d = Math.sqrt(x * x + (z - 0.5) * (z - 0.5));
				if (d > 13.8) {
					continue;
				}
				BlockState g = SAND;
				double f = Math.sqrt(x * x + (z - 1) * (z - 1));
				if (f < 3.4) {
					g = chance(0.5F) ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.GRAVEL.defaultBlockState();
				} else if (chance(0.06F)) {
					g = Blocks.GRAVEL.defaultBlockState();
				} else if (chance(0.05F)) {
					g = Blocks.SANDSTONE.defaultBlockState();
				}
				set(x, -1, z, g);
				clear(x, 0, z, x, 9, z);
			}
		}
		palisade();
		gate();
		campfire();
		tent(-8, -2, -5, 7, 5, wool(DyeColor.BLACK), wool(DyeColor.WHITE));
		tent(-9, -5, 5, 5, 4, wool(DyeColor.RED), wool(DyeColor.WHITE));
		tent(-3, 1, 9, 5, 4, wool(DyeColor.BROWN), wool(DyeColor.ORANGE));
		captainTent();
		crewTents();
		watchtower();
		jollyRoger(0, -11);
		cannon(7, 5);
		supplies();
		rowboat();
		guards();
	}

	// ------------------------------------------------------------------ palissade et portail

	private void palisade() {
		for (int x = -13; x <= 13; x++) {
			for (int z = -13; z <= 13; z++) {
				double d = Math.sqrt(x * x + z * z);
				if (d < RING_IN || d > RING_OUT) {
					continue;
				}
				if (x > 9 && Math.abs(z) <= 2) {
					continue;   // passage du portail
				}
				if (chance(0.05F)) {
					continue;   // brèche
				}
				int h = 2 + random.nextInt(2) + (chance(0.15F) ? -1 : 0);
				for (int y = 0; y <= h; y++) set(x, y, z, LOG);
				set(x, h + 1, z, FENCE);   // pointe
			}
		}
		// torches sur des piquets, à l'intérieur
		for (int i = 0; i < 7; i++) {
			double a = i * Math.PI * 2.0 / 7.0 + 0.45;
			int x = (int) Math.round(Math.cos(a) * 10.4);
			int z = (int) Math.round(Math.sin(a) * 10.4);
			if (isSet(x, 0, z) || (x > 7 && Math.abs(z) <= 4)) continue;
			set(x, 0, z, FENCE);
			set(x, 1, z, Blocks.TORCH.defaultBlockState());
		}
	}

	private void gate() {
		for (int s : new int[] {-3, 3}) {
			for (int y = 0; y <= 4; y++) set(12, y, s, LOG);
			set(12, 5, s, Blocks.SKELETON_SKULL.defaultBlockState().setValue(BlockStateProperties.ROTATION_16, 12));
			set(11, 2, s, wallTorch(Direction.WEST));
		}
		for (int z = -2; z <= 2; z++) set(12, 4, z, log(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.Z));
		set(12, 3, 0, lantern(true));
		// planche clouée : « Défense d'entrer » (tournée vers la mer)
		sign(13, 2, -3, Direction.EAST, Blocks.SPRUCE_WALL_SIGN, "annexe.minepiece.sign.camp.0", "annexe.minepiece.sign.camp.1",
				"annexe.minepiece.sign.camp.2");
	}

	// ------------------------------------------------------------------ feu de camp

	private void campfire() {
		set(0, 0, 1, Blocks.CAMPFIRE.defaultBlockState());
		for (int x = -1; x <= 2; x++) {
			set(x, 0, -2, log(Blocks.STRIPPED_OAK_LOG, Direction.Axis.X));
			set(x, 0, 4, log(Blocks.STRIPPED_OAK_LOG, Direction.Axis.X));
		}
		for (int z = 0; z <= 2; z++) set(-3, 0, z, log(Blocks.STRIPPED_OAK_LOG, Direction.Axis.Z));
		// broche : deux piquets et la traverse
		set(0, 0, 0, FENCE);
		set(0, 0, 2, FENCE);
		set(0, 1, 0, FENCE);
		set(0, 1, 1, FENCE);
		set(0, 1, 2, FENCE);
		set(3, 0, 2, Blocks.WATER_CAULDRON.defaultBlockState().setValue(BlockStateProperties.LEVEL_CAULDRON, 3));
		barrel(3, 0, 0, Direction.UP, null);
		set(3, 1, 0, Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.LIT, true));
	}

	// ------------------------------------------------------------------ tentes

	/**
	 * Tente à faîtage le long de x, de x0 (fond fermé) à x1 (entrée ouverte), centrée en z = zc ; largeur 5 ou 7,
	 * hauteur 4 ou 5 ; toile rayée a / b le long du faîtage.
	 */
	private void tent(int x0, int x1, int zc, int width, int height, BlockState a, BlockState b) {
		int hw = width / 2;
		int[] edge = height == 5 ? new int[] {3, 3, 2, 1, 0} : new int[] {2, 2, 1, 0};
		for (int x = x0; x <= x1; x++) {
			BlockState cloth = ((x - x0) / 2) % 2 == 0 ? a : b;
			for (int y = 0; y < edge.length; y++) {
				int e = edge[y];
				for (int dz = -hw; dz <= hw; dz++) {
					int z = zc + dz;
					if (Math.abs(dz) == e) {
						set(x, y, z, cloth);
					} else if (Math.abs(dz) < e) {
						set(x, y, z, x == x0 ? cloth : AIR);
					}
				}
			}
		}
		for (int x = x0 + 1; x <= x1; x++) {
			for (int dz = -hw + 1; dz <= hw - 1; dz++) set(x, -1, zc + dz, PLANKS);
		}
		// piquets de l'entrée
		set(x1 + 1, 0, zc - hw, FENCE);
		set(x1 + 1, 0, zc + hw, FENCE);
	}

	private void captainTent() {
		// tente du capitaine : x -8..-2, z -8..-2, entrée vers +x
		chest(-7, 0, -5, Direction.EAST, "camp_capitaine");
		set(-7, 0, -7, Blocks.RAW_GOLD_BLOCK.defaultBlockState());
		set(-6, 0, -7, Blocks.GOLD_BLOCK.defaultBlockState());
		set(-7, 0, -3, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
		set(-7, 1, -3, Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.LIT, true).setValue(BlockStateProperties.CANDLES, 3));
		set(-4, 0, -5, FENCE);
		set(-4, 1, -5, Blocks.SPRUCE_PRESSURE_PLATE.defaultBlockState());
		set(-4, 0, -6, stairs(Blocks.SPRUCE_STAIRS, Direction.NORTH, false));
		set(-5, 0, -3, Blocks.CARTOGRAPHY_TABLE.defaultBlockState());
		for (int x = -6; x <= -2; x++) {
			for (int z = -7; z <= -3; z++) {
				if (!isSet(x, 0, z)) set(x, 0, z, carpet(DyeColor.RED));
			}
		}
		set(-5, 3, -5, lantern(true));
	}

	private void crewTents() {
		bed(-6, 0, 4, Blocks.BED.pick(DyeColor.RED), Direction.WEST);
		barrel(-7, 0, 6, Direction.UP, "camp_provisions");
		bed(0, 0, 8, Blocks.BED.pick(DyeColor.BROWN), Direction.WEST);
		set(-1, 0, 10, Blocks.HAY_BLOCK.defaultBlockState());
	}

	// ------------------------------------------------------------------ tour de guet

	private void watchtower() {
		for (int y = 0; y <= 4; y++) {
			set(4, y, -8, LOG);
			set(6, y, -8, LOG);
			set(4, y, -6, LOG);
			set(6, y, -6, LOG);
			set(5, y, -8, LOG);   // pilier de l'échelle
			set(5, y, -7, Blocks.LADDER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
		}
		fill(3, 5, -9, 7, 5, -5, PLANKS);
		set(5, 5, -7, trapdoor(Blocks.SPRUCE_TRAPDOOR, Direction.SOUTH, true, false));
		for (int x = 3; x <= 7; x++) {
			set(x, 6, -9, FENCE);
			set(x, 6, -5, FENCE);
		}
		for (int z = -8; z <= -6; z++) {
			set(3, 6, z, FENCE);
			set(7, 6, z, FENCE);
		}
		for (int y = 7; y <= 8; y++) {
			set(3, y, -9, FENCE);
			set(7, y, -9, FENCE);
			set(3, y, -5, FENCE);
			set(7, y, -5, FENCE);
		}
		fill(2, 9, -10, 8, 9, -4, slab(Blocks.SPRUCE_SLAB, false));
		set(5, 8, -7, lantern(true));
		set(5, 10, -7, FENCE);
		set(5, 11, -7, FENCE);
		set(6, 11, -7, wool(DyeColor.BLACK));
		set(7, 11, -7, wool(DyeColor.BLACK));
		set(6, 10, -7, wool(DyeColor.BLACK));
		set(7, 10, -7, wool(DyeColor.WHITE));
	}

	// ------------------------------------------------------------------ pavillon

	private void jollyRoger(int px, int pz) {
		for (int y = 0; y <= 15; y++) set(px, y, pz, FENCE);
		set(px, -1, pz, LOG);
		Map<Character, BlockState> c = Map.of('B', wool(DyeColor.BLACK), 'W', wool(DyeColor.WHITE));
		flag(px + 1, 15, pz, true, c,
				"BBBWWWBBB",
				"BBWWWWWBB",
				"BBWBWBWBB",
				"BBWWWWWBB",
				"BBBWBWBBB",
				"WWBBBBBWW",
				"BBWWWWWBB",
				"WWBBBBBWW");
	}

	// ------------------------------------------------------------------ canon, provisions, barque

	private void cannon(int x, int z) {
		set(x, 0, z, log(Blocks.STRIPPED_DARK_OAK_LOG, Direction.Axis.X));
		set(x + 1, 0, z, slab(Blocks.DARK_OAK_SLAB, false));
		set(x - 1, 0, z, slab(Blocks.DARK_OAK_SLAB, false));
		set(x, 0, z - 1, trapdoor(Blocks.DARK_OAK_TRAPDOOR, Direction.NORTH, false, true));
		set(x, 0, z + 1, trapdoor(Blocks.DARK_OAK_TRAPDOOR, Direction.SOUTH, false, true));
		BlockState barrel = Blocks.POLISHED_BASALT.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X);
		set(x, 1, z, barrel);
		set(x + 1, 1, z, barrel);
		set(x + 2, 1, z, Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState());
		// boulets
		set(x - 1, 0, z + 2, Blocks.COAL_BLOCK.defaultBlockState());
		set(x, 0, z + 2, Blocks.COAL_BLOCK.defaultBlockState());
		set(x - 1, 1, z + 2, slab(Blocks.BLACKSTONE_SLAB, false));
	}

	private void supplies() {
		barrel(-11, 0, 1, Direction.UP, "camp_provisions");
		barrel(-11, 0, 2, Direction.UP, null);
		barrel(-10, 0, 2, Direction.EAST, null);
		barrel(-11, 1, 2, Direction.UP, null);
		crate(-11, 0, -1);
		crate(8, 0, -3);
		crate(8, 1, -3);
		crate(9, 0, -4);
		barrel(6, 0, 9, Direction.UP, null);
		set(6, 1, 9, Blocks.TARGET.defaultBlockState());
		set(3, 0, 9, Blocks.HAY_BLOCK.defaultBlockState());
		set(9, 0, 8, FENCE);
		set(9, 1, 8, FENCE);
		set(8, 1, 8, Blocks.COBWEB.defaultBlockState());
	}

	private void crate(int x, int y, int z) {
		set(x, y, z, PLANKS);
		set(x, y + 1, z, trapdoor(Blocks.SPRUCE_TRAPDOOR, Direction.NORTH, false, false));
	}

	private void rowboat() {
		for (int z = 4; z <= 8; z++) {
			for (int x = 12; x <= 13; x++) {
				boolean end = z == 4 || z == 8;
				set(x, 0, z, end ? stairs(Blocks.OAK_STAIRS, z == 4 ? Direction.SOUTH : Direction.NORTH, false) : slab(Blocks.OAK_SLAB, false));
			}
		}
		set(12, 0, 6, Blocks.OAK_PLANKS.defaultBlockState());
		set(13, 0, 6, Blocks.OAK_PLANKS.defaultBlockState());
		set(12, 1, 7, Blocks.OAK_FENCE.defaultBlockState());
	}

	// ------------------------------------------------------------------ gardiens

	private void guards() {
		spawn(0.5, 0, -5.5, Guard.CAPTAIN);
		spawn(-1.5, 0, 2.5, Guard.PIRATE);
		spawn(2.5, 0, -0.5, Guard.PIRATE);
		spawn(10.5, 0, -1.5, Guard.PIRATE);
		spawn(-3.5, 0, 6.5, Guard.PIRATE);
		spawn(4.5, 6, -6.5, Guard.PIRATE_GUNNER);
		spawn(10.5, 0, 2.5, Guard.PIRATE_GUNNER);
	}
}
