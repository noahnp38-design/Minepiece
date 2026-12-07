package minepiece.noah.annexe.world;

import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Repaire de chasseurs de primes : palissade de chêne noir (porte à +x, panneau), cour (stand de tir, abreuvoir, caisses),
 * et un saloon à étage :
 * - rez-de-chaussée : comptoir et tonneaux du bar, tables, tableau des avis de recherche (6 panneaux), cellule à barreaux ;
 * - étage : dortoir, bureau (coffre du butin et coffre des primes), porte vers le balcon au-dessus du porche ;
 * - toit à deux pans, cheminée qui fume.
 * Gardiens : 2 chasseurs au sabre, 2 tireurs (balcon et cour).
 */
final class BountyDenModel extends AnnexeModel {
	private static final int X0 = -10, X1 = 2, Z0 = -7, Z1 = 5;

	private static final BlockState LOG = Blocks.DARK_OAK_LOG.defaultBlockState();
	private static final BlockState PLANKS = Blocks.SPRUCE_PLANKS.defaultBlockState();
	private static final BlockState DARK = Blocks.DARK_OAK_PLANKS.defaultBlockState();

	BountyDenModel(long seed, int variant) {
		super(AnnexeKind.BOUNTY_DEN, seed, variant);
		this.support = Blocks.DIRT.defaultBlockState();
		build();
		finish();
	}

	private void build() {
		yard();
		palisade();
		saloon();
		groundFloor();
		upperFloor();
		roof();
		porch();
		yardProps();
		guards();
	}

	// ------------------------------------------------------------------ cour et palissade

	private void yard() {
		for (int x = minX; x <= maxX; x++) {
			for (int z = minZ; z <= maxZ; z++) {
				if (Math.max(Math.abs(x), Math.abs(z)) > 12) continue;
				float r = random.nextFloat();
				BlockState g = r < 0.4F ? Blocks.COARSE_DIRT.defaultBlockState() : r < 0.65F ? Blocks.DIRT_PATH.defaultBlockState()
						: r < 0.8F ? Blocks.GRAVEL.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState();
				set(x, -1, z, g);
				clear(x, 0, z, x, maxY, z);
			}
		}
		// allée de la porte au saloon
		for (int x = 3; x <= 12; x++) {
			for (int z = -1; z <= 0; z++) set(x, -1, z, Blocks.DIRT_PATH.defaultBlockState());
		}
	}

	private void palisade() {
		for (int x = -12; x <= 12; x++) {
			for (int z = -12; z <= 12; z++) {
				if (Math.max(Math.abs(x), Math.abs(z)) != 12) continue;
				if (x == 12 && Math.abs(z) <= 2) continue;   // porte
				int h = 3 + ((x * 7 + z * 13) & 1);
				for (int y = 0; y < h; y++) set(x, y, z, LOG);
				set(x, h, z, Blocks.DARK_OAK_FENCE.defaultBlockState());
			}
		}
		// porte : deux poteaux, poutre, lanternes, panneau
		for (int z : new int[] {-3, 3}) {
			for (int y = 0; y <= 5; y++) set(12, y, z, LOG);
			set(12, 6, z, Blocks.DARK_OAK_FENCE.defaultBlockState());
		}
		for (int z = -2; z <= 2; z++) set(12, 5, z, log(Blocks.STRIPPED_DARK_OAK_LOG, Direction.Axis.Z));
		set(12, 4, -2, lantern(true));
		set(12, 4, 2, lantern(true));
		sign(13, 5, 0, Direction.EAST, Blocks.DARK_OAK_WALL_SIGN,
				"annexe.minepiece.sign.repaire.0", "annexe.minepiece.sign.repaire.1", "annexe.minepiece.sign.repaire.2");
		// torches sur la palissade, côté intérieur
		for (int i = -8; i <= 8; i += 8) {
			set(11, 2, i == 0 ? 6 : i, wallTorch(Direction.WEST));
			set(-11, 2, i, wallTorch(Direction.EAST));
			set(i, 2, 11, wallTorch(Direction.NORTH));
			set(i, 2, -11, wallTorch(Direction.SOUTH));
		}
	}

	// ------------------------------------------------------------------ saloon

	private void saloon() {
		for (int x = X0; x <= X1; x++) {
			for (int z = Z0; z <= Z1; z++) {
				boolean edgeX = x == X0 || x == X1, edgeZ = z == Z0 || z == Z1;
				set(x, -1, z, Blocks.COBBLESTONE.defaultBlockState());
				// plancher du rez-de-chaussée (sous les pieds : y -1 dedans), plancher de l'étage y 4
				if (!edgeX && !edgeZ) {
					set(x, -1, z, DARK);
					set(x, 4, z, PLANKS);
					set(x, 8, z, PLANKS);   // plafond de l'étage (grenier au-dessus)
					continue;
				}
				for (int y = 0; y <= 7; y++) {
					BlockState s;
					if (edgeX && edgeZ) s = LOG;
					else if (y == 4) s = log(Blocks.STRIPPED_DARK_OAK_LOG, edgeX ? Direction.Axis.Z : Direction.Axis.X);
					else s = PLANKS;
					set(x, y, z, s);
				}
			}
		}
		// fenêtres
		for (int y : new int[] {1, 2, 6}) {
			for (int z : new int[] {-5, -4, 2, 3}) {
				set(X1, y, z, Blocks.GLASS_PANE.defaultBlockState());
				if (y == 6) set(X0, y, z, Blocks.GLASS_PANE.defaultBlockState());
			}
			for (int x : new int[] {-8, -7, -3, -2}) {
				set(x, y, Z0, Blocks.GLASS_PANE.defaultBlockState());
				set(x, y, Z1, Blocks.GLASS_PANE.defaultBlockState());
			}
		}
		// portes battantes du saloon, et porte du balcon
		door(X1, 0, -1, Blocks.SPRUCE_DOOR, Direction.EAST);
		door(X1, 0, 0, Blocks.SPRUCE_DOOR, Direction.EAST);
		set(X1, 0, 0, at(X1, 0, 0).setValue(BlockStateProperties.DOOR_HINGE, net.minecraft.world.level.block.state.properties.DoorHingeSide.RIGHT));
		set(X1, 1, 0, at(X1, 1, 0).setValue(BlockStateProperties.DOOR_HINGE, net.minecraft.world.level.block.state.properties.DoorHingeSide.RIGHT));
		door(X1, 5, -1, Blocks.DARK_OAK_DOOR, Direction.EAST);
		// enseigne au-dessus de l'entrée
		set(X1 + 1, 3, -1, Blocks.DARK_OAK_WALL_SIGN.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
		signs.add(new Sign(X1 + 1, 3, -1, new String[] {"", "annexe.minepiece.sign.saloon", "", ""}));
		set(X1 + 1, 3, 0, Blocks.DARK_OAK_WALL_SIGN.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
		signs.add(new Sign(X1 + 1, 3, 0, new String[] {"", "annexe.minepiece.sign.saloon.2", "", ""}));
	}

	private void groundFloor() {
		// comptoir du bar (z = -4, x -8..-3) et étagères derrière
		for (int x = -8; x <= -3; x++) {
			set(x, 0, -4, Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X));
			set(x, 1, -6, x % 2 == 0 ? Blocks.CHISELED_BOOKSHELF.defaultBlockState()
					.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH) : PLANKS);
		}
		set(-2, 0, -4, Blocks.SPRUCE_FENCE_GATE.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
		set(-7, 1, -4, Blocks.BREWING_STAND.defaultBlockState());
		set(-5, 1, -4, Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.LIT, true));
		set(-4, 1, -4, Blocks.FLOWER_POT.defaultBlockState());
		barrel(-9, 0, -6, Direction.SOUTH, "repaire_bar");
		barrel(-8, 0, -6, Direction.SOUTH, null);
		barrel(-6, 0, -6, Direction.SOUTH, "repaire_bar");
		barrel(-4, 0, -6, Direction.SOUTH, null);
		set(-9, 1, -6, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
		// tables et chaises
		for (int[] t : new int[][] {{-6, 1}, {-2, 2}}) {
			set(t[0], 0, t[1], Blocks.SPRUCE_FENCE.defaultBlockState());
			set(t[0], 1, t[1], Blocks.SPRUCE_PRESSURE_PLATE.defaultBlockState());
			set(t[0] + 1, 0, t[1], stairs(Blocks.SPRUCE_STAIRS, Direction.EAST, false));
			set(t[0] - 1, 0, t[1], stairs(Blocks.SPRUCE_STAIRS, Direction.WEST, false));
		}
		// avis de recherche sur le mur du fond
		int n = 0;
		for (int y = 2; y >= 1; y--) {
			for (int z = -2; z <= 0; z++) {
				sign(X0 + 1, y, z, Direction.EAST, Blocks.SPRUCE_WALL_SIGN,
						"annexe.minepiece.sign.wanted", "annexe.minepiece.sign.wanted.name." + n,
						"annexe.minepiece.sign.wanted.dead_alive", "annexe.minepiece.sign.wanted.prime." + n);
				n++;
			}
		}
		set(X0 + 1, 3, -1, wallTorch(Direction.EAST));
		// cellule à barreaux dans le coin (x -9..-7, z 2..4)
		for (int y = 0; y <= 3; y++) {
			for (int z = 2; z <= 4; z++) set(-6, y, z, y == 3 ? PLANKS : Blocks.IRON_BARS.defaultBlockState());
			for (int x = -9; x <= -7; x++) set(x, y, 1, y == 3 ? PLANKS : Blocks.IRON_BARS.defaultBlockState());
			set(-6, y, 1, y == 3 ? PLANKS : Blocks.IRON_BARS.defaultBlockState());
		}
		set(-9, 0, 4, Blocks.HAY_BLOCK.defaultBlockState());
		set(-8, 0, 4, carpet(DyeColor.BROWN));
		set(-9, 0, 2, Blocks.SKELETON_SKULL.defaultBlockState().setValue(BlockStateProperties.ROTATION_16, 12));
		// escalier vers l'étage, le long du mur sud (monte vers l'ouest)
		for (int i = 0; i <= 4; i++) {
			int x = -i;
			set(x, i, 4, stairs(Blocks.SPRUCE_STAIRS, Direction.WEST, false));
			for (int y = 0; y < i; y++) set(x, y, 4, PLANKS);
			for (int y = i + 1; y <= Math.min(i + 3, 7); y++) set(x, y, 4, AIR);
		}
		// lanternes du rez-de-chaussée
		set(-6, 3, -1, lantern(true));
		set(-2, 3, 1, lantern(true));
	}

	private void upperFloor() {
		// trémie de l'escalier et garde-corps
		for (int x = -3; x <= 0; x++) {
			if (x >= -3 && x <= -1) set(x, 4, 4, AIR);
			if (x >= -3 && x <= 0) set(x, 5, 3, Blocks.SPRUCE_FENCE.defaultBlockState());
		}
		// cloison du bureau (x = -3, z -6..-1, porte en z -2)
		for (int z = -6; z <= -1; z++) {
			for (int y = 5; y <= 7; y++) set(-3, y, z, PLANKS);
		}
		door(-3, 5, -2, Blocks.SPRUCE_DOOR, Direction.EAST);
		// dortoir (ouest)
		for (int x : new int[] {-9, -7, -5}) bed(x, 5, -5, Blocks.BED.pick(DyeColor.RED), Direction.NORTH);
		for (int x : new int[] {-9, -7}) bed(x, 5, 3, Blocks.BED.pick(DyeColor.BROWN), Direction.SOUTH);
		set(-4, 5, 0, Blocks.CRAFTING_TABLE.defaultBlockState());
		set(-6, 7, -1, lantern(true));
		// bureau (est) : table, butin, avis
		chest(1, 5, -6, Direction.WEST, "repaire_butin");
		chest(-1, 5, -6, Direction.SOUTH, "repaire_primes");
		set(0, 5, -6, Blocks.CARTOGRAPHY_TABLE.defaultBlockState());
		set(1, 5, -4, Blocks.LECTERN.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
		set(-1, 5, -3, stairs(Blocks.DARK_OAK_STAIRS, Direction.WEST, false));
		set(0, 5, -3, Blocks.DARK_OAK_FENCE.defaultBlockState());
		set(0, 6, -3, Blocks.DARK_OAK_PRESSURE_PLATE.defaultBlockState());
		set(-1, 7, -4, lantern(true));
		set(0, 5, 2, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
		set(1, 5, 2, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
	}

	private void roof() {
		int mid = (Z0 + Z1) / 2;   // -1
		for (int k = 0; k <= mid - Z0; k++) {
			int y = 8 + k;
			for (int x = X0 - 1; x <= X1 + 1; x++) {
				set(x, y, Z0 - 1 + k, stairs(Blocks.DARK_OAK_STAIRS, Direction.SOUTH, false));
				set(x, y, Z1 + 1 - k, stairs(Blocks.DARK_OAK_STAIRS, Direction.NORTH, false));
			}
			// pignons
			for (int z = Z0 + k; z <= Z1 - k; z++) {
				set(X0, y, z, PLANKS);
				set(X1, y, z, PLANKS);
			}
		}
		int top = 8 + (mid - Z0);
		for (int x = X0 - 1; x <= X1 + 1; x++) {
			set(x, top + 1, mid, slab(Blocks.DARK_OAK_SLAB, false));
			set(x, top, mid, DARK);
		}
		set(X1, 9, mid, Blocks.GLASS_PANE.defaultBlockState());
		// cheminée
		for (int y = 0; y <= top + 2; y++) set(-8, y, -6, y < 8 ? Blocks.COBBLESTONE.defaultBlockState() : Blocks.BRICKS.defaultBlockState());
		set(-8, top + 3, -6, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, true));
	}

	private void porch() {
		for (int x = X1 + 1; x <= X1 + 3; x++) {
			for (int z = -4; z <= 3; z++) {
				set(x, -1, z, PLANKS);
				set(x, 4, z, DARK);
				if (x == X1 + 3) set(x, 5, z, Blocks.DARK_OAK_FENCE.defaultBlockState());
			}
			set(x, 5, -4, Blocks.DARK_OAK_FENCE.defaultBlockState());
			set(x, 5, 3, Blocks.DARK_OAK_FENCE.defaultBlockState());
		}
		for (int z : new int[] {-4, 3}) {
			for (int y = 0; y <= 3; y++) set(X1 + 3, y, z, LOG);
		}
		set(X1 + 3, 0, -2, Blocks.DARK_OAK_FENCE.defaultBlockState());
		set(X1 + 3, 0, 1, Blocks.DARK_OAK_FENCE.defaultBlockState());
		set(X1 + 1, 0, -4, stairs(Blocks.SPRUCE_STAIRS, Direction.EAST, false));
		set(X1 + 1, 0, 3, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
		set(X1 + 3, 6, -4, lantern(false));
		set(X1 + 3, 6, 3, lantern(false));
	}

	// ------------------------------------------------------------------ cour

	private void yardProps() {
		// stand de tir le long du nord
		for (int x = 5; x <= 9; x += 2) {
			set(x, 0, -10, Blocks.HAY_BLOCK.defaultBlockState());
			set(x, 1, -10, Blocks.TARGET.defaultBlockState());
		}
		set(7, 0, -6, Blocks.SPRUCE_FENCE.defaultBlockState());
		set(6, 0, -6, Blocks.SPRUCE_FENCE.defaultBlockState());
		set(8, 0, -6, Blocks.SPRUCE_FENCE.defaultBlockState());
		// abreuvoir et barre d'attache
		set(8, 0, 6, Blocks.WATER_CAULDRON.defaultBlockState().setValue(BlockStateProperties.LEVEL_CAULDRON, 3));
		for (int x = 6; x <= 10; x++) set(x, 0, 8, x == 6 || x == 10 ? Blocks.DARK_OAK_FENCE.defaultBlockState() : AIR);
		for (int x = 6; x <= 10; x++) set(x, 1, 8, Blocks.DARK_OAK_FENCE.defaultBlockState());
		set(9, 0, 10, Blocks.HAY_BLOCK.defaultBlockState());
		set(10, 0, 10, Blocks.HAY_BLOCK.defaultBlockState());
		set(10, 1, 10, Blocks.HAY_BLOCK.defaultBlockState());
		// caisses
		barrel(-4, 0, 9, Direction.UP, null);
		barrel(-3, 0, 9, Direction.NORTH, null);
		set(-4, 1, 9, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
		set(-2, 0, 10, Blocks.SPRUCE_PLANKS.defaultBlockState());
		set(-9, 0, 9, Blocks.COMPOSTER.defaultBlockState());
		// petit feu de camp dans la cour
		set(4, 0, 8, Blocks.CAMPFIRE.defaultBlockState());
		set(3, 0, 8, log(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.Z));
		set(4, 0, 10, log(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.X));
	}

	private void guards() {
		spawn(7.5, 0, 2.5, Guard.HUNTER);
		spawn(-4.5, 0, 0.5, Guard.HUNTER);
		spawn(4.5, 5, -1.5, Guard.HUNTER_GUNNER);
		spawn(9.5, 0, -4.5, Guard.HUNTER_GUNNER);
	}
}
