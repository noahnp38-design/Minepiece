package minepiece.noah.annexe.world;

import java.util.Map;

import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Avant-poste de la Marine (29 x 29) : enceinte blanche à bandeau bleu et créneaux, portail (+x) à herse levée et
 * lanternes, tour de guet d'angle (16 blocs, plate-forme à garde-corps, toit bleu, pavillon de la Marine), caserne au
 * toit bleu (lits, provisions) avec le bureau du lieutenant (coffre des saisies), armurerie (coffre de l'armurerie :
 * le piller fâche les Marines, sabres aux murs), grand mât au pavillon à la mouette, mannequins d'entraînement,
 * canons sur le mur d'entrée.
 * Gardiens (Marines du mod) : 4 au sabre, 2 tireurs (tour, cour), le lieutenant (bureau).
 */
final class MarineOutpostModel extends AnnexeModel {
	private static final BlockState WHITE = concrete(DyeColor.WHITE);
	private static final BlockState BLUE = concrete(DyeColor.BLUE);
	private static final BlockState BASE = Blocks.STONE_BRICKS.defaultBlockState();
	private static final BlockState TOP = Blocks.SMOOTH_QUARTZ.defaultBlockState();
	private static final Block ROOF = Blocks.DARK_PRISMARINE_STAIRS;
	private static final BlockState PANE = Blocks.GLASS_PANE.defaultBlockState();
	private static final BlockState FLOOR = Blocks.SPRUCE_PLANKS.defaultBlockState();

	MarineOutpostModel(long seed, int variant) {
		super(AnnexeKind.MARINE_OUTPOST, seed, variant);
		this.support = Blocks.DIRT.defaultBlockState();
		build();
		finish();
	}

	private void build() {
		yard();
		wall();
		gate();
		tower();
		barracks();
		armory();
		flagpole(3, -4);
		dummies();
		cannon(13, 6);
		cannon(13, -6);
		guards();
	}

	// ------------------------------------------------------------------ cour et enceinte

	private void yard() {
		for (int x = -14; x <= 14; x++) {
			for (int z = -14; z <= 14; z++) {
				BlockState g;
				boolean path = (Math.abs(z) <= 1 && x >= -6) || (Math.abs(x - 2) <= 1 && z >= 0 && z <= 9);
				if (path) {
					g = chance(0.15F) ? Blocks.CRACKED_STONE_BRICKS.defaultBlockState() : Blocks.STONE_BRICKS.defaultBlockState();
				} else {
					float r = random.nextFloat();
					g = r < 0.55F ? Blocks.GRASS_BLOCK.defaultBlockState() : r < 0.8F ? Blocks.DIRT_PATH.defaultBlockState()
							: Blocks.COARSE_DIRT.defaultBlockState();
				}
				set(x, -1, z, g);
				clear(x, 0, z, x, 14, z);
			}
		}
	}

	private void wall() {
		for (int x = -14; x <= 14; x++) {
			for (int z = -14; z <= 14; z++) {
				if (Math.abs(x) != 14 && Math.abs(z) != 14) continue;
				set(x, 0, z, BASE);
				for (int y = 1; y <= 3; y++) set(x, y, z, WHITE);
				set(x, 4, z, BLUE);
				set(x, 5, z, TOP);
				if ((x + z) % 2 == 0) set(x, 6, z, slab(Blocks.QUARTZ_SLAB, false));
			}
		}
		// lanternes sur l'enceinte, côté cour
		for (int i = -10; i <= 10; i += 5) {
			if (Math.abs(i) > 2) set(13, 3, i, wallTorch(Direction.WEST));
			set(i, 3, 13, wallTorch(Direction.NORTH));
			set(i, 3, -13, wallTorch(Direction.SOUTH));
		}
	}

	private void gate() {
		for (int z = -1; z <= 1; z++) {
			for (int y = 0; y <= 3; y++) set(14, y, z, AIR);
			set(14, 3, z, Blocks.IRON_BARS.defaultBlockState());
		}
		for (int s : new int[] {-2, 2}) {
			for (int y = 0; y <= 7; y++) set(14, y, s, y % 4 == 3 ? BLUE : WHITE);
			set(15, 2, s, wallTorch(Direction.EAST));
			set(14, 8, s, lantern(false));
		}
		for (int z = -1; z <= 1; z++) {
			set(14, 6, z, BLUE);
			set(14, 7, z, TOP);
		}
		// enseigne au-dessus du portail
		sign(15, 5, 0, Direction.EAST, Blocks.BIRCH_WALL_SIGN, "annexe.minepiece.sign.marine.0", "annexe.minepiece.sign.marine.1",
				"annexe.minepiece.sign.marine.2");
	}

	// ------------------------------------------------------------------ tour de guet

	private void tower() {
		int x0 = -13, x1 = -9, z0 = -13, z1 = -9;
		for (int y = 0; y <= 15; y++) {
			BlockState s = y == 0 ? BASE : (y == 5 || y == 10 || y == 15) ? BLUE : WHITE;
			walls(x0, y, z0, x1, y, z1, s);
		}
		for (int y : new int[] {5, 10}) fill(x0 + 1, y, z0 + 1, x1 - 1, y, z1 - 1, FLOOR);
		clear(x0 + 1, 0, z0 + 1, x1 - 1, 4, z1 - 1);
		clear(x0 + 1, 6, z0 + 1, x1 - 1, 9, z1 - 1);
		clear(x0 + 1, 11, z0 + 1, x1 - 1, 14, z1 - 1);
		fill(x0 + 1, -1, z0 + 1, x1 - 1, -1, z1 - 1, FLOOR);
		// échelle contre le mur intérieur nord-ouest, trous dans les planchers
		for (int y = 0; y <= 15; y++) {
			set(x0 + 1, y, z0 + 2, Blocks.LADDER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
		}
		// porte vers la cour
		door(x1, 0, z0 + 2, Blocks.SPRUCE_DOOR, Direction.EAST);
		// fenêtres
		for (int y : new int[] {2, 7, 12}) {
			set(x0 + 2, y, z1, PANE);
			set(x1, y, z0 + 3, PANE);
			set(x1, y + 1, z0 + 3, PANE);
			set(x0 + 2, y + 1, z1, PANE);
		}
		// plate-forme élargie et garde-corps
		fill(x0 - 1, 15, z0 - 1, x1 + 1, 15, z1 + 1, TOP);
		set(x0 + 1, 15, z0 + 2, Blocks.LADDER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
		set(x0 + 1, 16, z0 + 2, AIR);
		for (int x = x0 - 1; x <= x1 + 1; x++) {
			set(x, 16, z0 - 1, Blocks.IRON_BARS.defaultBlockState());
			set(x, 16, z1 + 1, Blocks.IRON_BARS.defaultBlockState());
		}
		for (int z = z0 - 1; z <= z1 + 1; z++) {
			set(x0 - 1, 16, z, Blocks.IRON_BARS.defaultBlockState());
			set(x1 + 1, 16, z, Blocks.IRON_BARS.defaultBlockState());
		}
		// toit bleu sur quatre poteaux
		for (int y = 16; y <= 18; y++) {
			set(x0 - 1, y, z0 - 1, WHITE);
			set(x1 + 1, y, z0 - 1, WHITE);
			set(x0 - 1, y, z1 + 1, WHITE);
			set(x1 + 1, y, z1 + 1, WHITE);
		}
		int cx = (x0 + x1) / 2, cz = (z0 + z1) / 2;
		for (int r = 4, y = 19; r >= 1; r--, y++) {
			for (int dx = -r; dx <= r; dx++) {
				for (int dz = -r; dz <= r; dz++) {
					if (Math.abs(dx) != r && Math.abs(dz) != r) {
						set(cx + dx, y, cz + dz, BLUE);
						continue;
					}
					Direction f = Math.abs(dx) == r && Math.abs(dz) == r ? (dx < 0 ? Direction.EAST : Direction.WEST)
							: Math.abs(dx) == r ? (dx < 0 ? Direction.EAST : Direction.WEST) : (dz < 0 ? Direction.SOUTH : Direction.NORTH);
					set(cx + dx, y, cz + dz, stairs(ROOF, f, false));
				}
			}
		}
		set(cx, 23, cz, BLUE);
		set(cx, 18, cz, lantern(true));
		for (int y = 24; y <= 27; y++) set(cx, y, cz, Blocks.IRON_BARS.defaultBlockState());
		Map<Character, BlockState> c = Map.of('W', wool(DyeColor.WHITE), 'B', wool(DyeColor.BLUE));
		flag(cx + 1, 27, cz, true, c, "WWWWW", "WBWBW", "WWBWW");
	}

	// ------------------------------------------------------------------ caserne et bureau

	private void barracks() {
		int x0 = -13, x1 = -7, z0 = -6, z1 = 9;
		fill(x0, -1, z0, x1, -1, z1, FLOOR);
		for (int y = 0; y <= 4; y++) walls(x0, y, z0, x1, y, z1, y == 0 ? BASE : y == 4 ? BLUE : WHITE);
		clear(x0 + 1, 0, z0 + 1, x1 - 1, 4, z1 - 1);
		// toit à deux pans le long de z
		int cx = (x0 + x1) / 2;
		for (int i = 0; i <= 4; i++) {
			int y = 5 + i;
			for (int z = z0 - 1; z <= z1 + 1; z++) {
				int west = x0 - 1 + i, east = x1 + 1 - i;
				if (west < east) {
					set(west, y, z, stairs(ROOF, Direction.EAST, false));
					set(east, y, z, stairs(ROOF, Direction.WEST, false));
					for (int x = west + 1; x < east; x++) {
						if (z == z0 - 1 || z == z1 + 1) continue;
						if (z == z0 || z == z1) set(x, y, z, WHITE);
					}
				} else if (west == east) {
					set(west, y, z, slab(Blocks.DARK_PRISMARINE_SLAB, false));
				}
			}
		}
		fill(x0 + 1, 5, z0 + 1, x1 - 1, 5, z1 - 1, FLOOR);   // plafond
		// fenêtres et porte
		for (int z = z0 + 2; z <= z1 - 2; z += 3) {
			set(x1, 2, z, PANE);
			set(x0, 2, z, PANE);
		}
		door(x1, 0, 0, Blocks.SPRUCE_DOOR, Direction.EAST);
		set(x1 + 1, 2, 1, wallTorch(Direction.EAST));
		// dortoir : lits contre le mur ouest, coffres au pied
		for (int z = z0 + 1; z <= 1; z += 2) {
			bed(x0 + 2, 0, z, Blocks.BED.pick(DyeColor.BLUE), Direction.WEST);
		}
		chest(x0 + 1, 0, 3, Direction.EAST, "avant_poste_caserne");
		barrel(x0 + 1, 0, 2, Direction.UP, null);
		set(x1 - 1, 0, z0 + 1, Blocks.CRAFTING_TABLE.defaultBlockState());
		set(x1 - 2, 0, z0 + 1, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
		set(cx, 4, -2, lantern(true));
		// cloison du bureau (z = 5) et sa porte
		for (int x = x0 + 1; x <= x1 - 1; x++) for (int y = 0; y <= 4; y++) set(x, y, 5, WHITE);
		door(x1 - 2, 0, 5, Blocks.SPRUCE_DOOR, Direction.NORTH);
		// bureau : table, coffre des saisies, carte, bibliothèque
		set(x0 + 2, 0, 7, stairs(Blocks.SPRUCE_STAIRS, Direction.EAST, false));
		set(x0 + 3, 0, 7, Blocks.SPRUCE_PLANKS.defaultBlockState());
		set(x0 + 3, 1, 7, Blocks.LECTERN.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST));
		chest(x0 + 1, 0, 8, Direction.EAST, "avant_poste_saisies");
		set(x0 + 1, 0, 6, Blocks.BOOKSHELF.defaultBlockState());
		set(x0 + 1, 1, 6, Blocks.BOOKSHELF.defaultBlockState());
		set(x1 - 1, 0, 8, Blocks.CARTOGRAPHY_TABLE.defaultBlockState());
		set(cx, 4, 7, lantern(true));
		for (int x = x0 + 2; x <= x1 - 2; x++) for (int z = 6; z <= 8; z++) if (!isSet(x, 0, z)) set(x, 0, z, carpet(DyeColor.BLUE));
	}

	// ------------------------------------------------------------------ armurerie

	private void armory() {
		int x0 = -2, x1 = 7, z0 = 9, z1 = 13;
		fill(x0, -1, z0, x1, -1, z1, BASE);
		for (int y = 0; y <= 4; y++) walls(x0, y, z0, x1, y, z1, y == 0 || y == 4 ? BASE : WHITE);
		clear(x0 + 1, 0, z0 + 1, x1 - 1, 3, z1 - 1);
		fill(x0, 5, z0, x1, 5, z1, slab(Blocks.STONE_BRICK_SLAB, false));
		fill(x0 + 1, 4, z0 + 1, x1 - 1, 4, z1 - 1, BASE);
		door(2, 0, z0, Blocks.IRON_DOOR, Direction.NORTH);
		set(2, 0, z0 - 1, Blocks.STONE_PRESSURE_PLATE.defaultBlockState());
		set(2, 0, z0 + 1, Blocks.STONE_PRESSURE_PLATE.defaultBlockState());
		chest(x1 - 1, 0, z1 - 1, Direction.WEST, "avant_poste_armurerie");
		set(x1 - 1, 0, z0 + 1, Blocks.ANVIL.defaultBlockState());
		set(x0 + 1, 0, z1 - 1, Blocks.GRINDSTONE.defaultBlockState()
				.setValue(BlockStateProperties.ATTACH_FACE, net.minecraft.world.level.block.state.properties.AttachFace.FLOOR));
		barrel(x0 + 1, 0, z0 + 1, Direction.UP, null);
		set(x0 + 2, 0, z1 - 1, Blocks.SMITHING_TABLE.defaultBlockState());
		set(2, 3, 11, lantern(true));
		// râtelier : sabres et pistolets dans des cadres sur le mur du fond
		for (int x = x0 + 3; x <= x1 - 2; x++) {
			ItemStack weapon = (x % 2 == 0) ? new ItemStack(minepiece.noah.item.ModItems.MARINE_SABER)
					: new ItemStack(minepiece.noah.item.ModItems.PISTOLET_SILEX_MARINE);
			frame(x, 1, z1 - 1, Direction.NORTH, weapon);
		}
		set(x1, 2, 11, PANE);
	}

	// ------------------------------------------------------------------ cour

	private void flagpole(int x, int z) {
		set(x, -1, z, BASE);
		set(x, 0, z, Blocks.STONE_BRICK_WALL.defaultBlockState());
		for (int y = 1; y <= 13; y++) set(x, y, z, Blocks.IRON_BARS.defaultBlockState());
		Map<Character, BlockState> c = Map.of('W', wool(DyeColor.WHITE), 'B', wool(DyeColor.BLUE), 'L', wool(DyeColor.LIGHT_BLUE));
		flag(x, 13, z + 1, false, c,
				"WWWWWWWWW",
				"WBBWWWBBW",
				"WWWBWBWWW",
				"WWWWBWWWW",
				"LLLLLLLLL");
		for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, -1}}) set(x + d[0], 0, z + d[1], slab(Blocks.STONE_BRICK_SLAB, false));
	}

	private void dummies() {
		for (int z : new int[] {-11, -8}) {
			for (int x : new int[] {3, 7}) {
				set(x, 0, z, Blocks.OAK_FENCE.defaultBlockState());
				set(x, 1, z, Blocks.HAY_BLOCK.defaultBlockState());
				set(x, 2, z, Blocks.TARGET.defaultBlockState());
			}
		}
		set(10, 0, -11, Blocks.HAY_BLOCK.defaultBlockState());
		set(10, 0, -10, Blocks.HAY_BLOCK.defaultBlockState());
		set(10, 1, -11, Blocks.HAY_BLOCK.defaultBlockState());
		set(10, 0, 8, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
		set(11, 0, 8, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
		set(10, 0, 9, Blocks.WATER_CAULDRON.defaultBlockState().setValue(BlockStateProperties.LEVEL_CAULDRON, 3));
	}

	/** Canon posé sur le mur d'entrée, pointé vers l'extérieur (+x). */
	private void cannon(int x, int z) {
		set(x, 6, z, log(Blocks.STRIPPED_DARK_OAK_LOG, Direction.Axis.X));
		set(x, 6, z - 1, trapdoor(Blocks.DARK_OAK_TRAPDOOR, Direction.NORTH, false, true));
		set(x, 6, z + 1, trapdoor(Blocks.DARK_OAK_TRAPDOOR, Direction.SOUTH, false, true));
		BlockState barrel = Blocks.POLISHED_BASALT.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X);
		set(x + 1, 6, z, barrel);
		set(x + 2, 6, z, Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState());
		// escalier pour monter sur le mur
		for (int i = 0; i < 5; i++) set(x - 5 + i, i + 1, z, stairs(Blocks.STONE_BRICK_STAIRS, Direction.EAST, false));
		for (int i = 0; i < 5; i++) for (int y = 0; y <= i; y++) set(x - 5 + i, y, z, BASE);
		for (int i = 0; i < 5; i++) set(x - 5 + i, i + 1, z, stairs(Blocks.STONE_BRICK_STAIRS, Direction.EAST, false));
		set(x, 5, z, TOP);
	}

	// ------------------------------------------------------------------ gardiens

	private void guards() {
		spawn(5.5, 0, 2.5, Guard.MARINE);
		spawn(8.5, 0, -2.5, Guard.MARINE);
		spawn(-3.5, 0, 4.5, Guard.MARINE);
		spawn(0.5, 0, -6.5, Guard.MARINE);
		spawn(-10.5, 16, -10.5, Guard.MARINE_GUNNER);
		spawn(11.5, 0, 4.5, Guard.MARINE_GUNNER);
		spawn(-8.5, 0, 6.5, Guard.LIEUTENANT);
	}
}
