package minepiece.noah.annexe.world;

import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SpeleothemThickness;

/**
 * Grotte au trésor d'un capitaine : l'entrée est un rocher en forme de crâne (orbites sombres, nez, dents de
 * spéléothèmes, la bouche est le passage) ; un tunnel en escalier descend vers +x (deux paliers piégés : éboulement,
 * plaques de pression et distributeurs de flèches) jusqu'à une salle voûtée 14 blocs sous l'entrée : estrade du trésor
 * (coffre principal, blocs d'or), coffres de réserve, tonneaux, crânes, toiles, lanternes, pavillon au mur, filons d'or.
 * Les murs enterrés ne bouchent que l'air et l'eau : rien ne dépasse du terrain.
 * Gardiens : le capitaine et 3 pirates dans la salle, 1 pirate sur le second palier.
 */
final class TreasureCaveModel extends AnnexeModel {
	private static final int CX = 25;
	private static final int CHAMBER_FLOOR = -14;

	TreasureCaveModel(long seed, int variant) {
		super(AnnexeKind.TREASURE_CAVE, seed, variant);
		this.support = Blocks.STONE.defaultBlockState();
		build();
		finish();
	}

	private BlockState rock() {
		float r = random.nextFloat();
		if (r < 0.45F) return Blocks.STONE.defaultBlockState();
		if (r < 0.65F) return Blocks.COBBLESTONE.defaultBlockState();
		if (r < 0.8F) return Blocks.MOSSY_COBBLESTONE.defaultBlockState();
		if (r < 0.92F) return Blocks.ANDESITE.defaultBlockState();
		return Blocks.TUFF.defaultBlockState();
	}

	/** Bloc du sol (y) sous la colonne x du tunnel. */
	private static int floorBlock(int x) {
		if (x <= 3) return -1;
		if (x <= 8) return 3 - x;
		if (x <= 10) return -6;
		if (x <= 14) return 5 - x;
		if (x <= 16) return -10;
		if (x <= 20) return 7 - x;
		return CHAMBER_FLOOR;
	}

	private static boolean stair(int x) {
		return (x >= 4 && x <= 8) || (x >= 11 && x <= 14) || (x >= 17 && x <= 20);
	}

	private void build() {
		approach();
		chamber();
		tunnel();
		facade();
		treasure();
		traps();
		guards();
	}

	// ------------------------------------------------------------------ abords

	private void approach() {
		for (int x = -8; x <= -3; x++) {
			for (int z = -5; z <= 5; z++) {
				if (x == -8 && Math.abs(z) > 3) continue;
				set(x, -1, z, chance(0.5F) ? Blocks.GRAVEL.defaultBlockState() : Blocks.COARSE_DIRT.defaultBlockState());
				clear(x, 0, z, x, 5, z);
			}
		}
		for (int s : new int[] {-4, 4}) {
			set(-6, 0, s, Blocks.SPRUCE_FENCE.defaultBlockState());
			set(-6, 1, s, Blocks.SKELETON_SKULL.defaultBlockState().setValue(BlockStateProperties.ROTATION_16, 4));
		}
		set(-7, 0, 2, Blocks.SPRUCE_FENCE.defaultBlockState());
		set(-7, 1, 2, Blocks.TORCH.defaultBlockState());
		set(-7, 0, -2, Blocks.SPRUCE_FENCE.defaultBlockState());
		set(-7, 1, -2, Blocks.TORCH.defaultBlockState());
	}

	// ------------------------------------------------------------------ façade en crâne

	private void facade() {
		String[] mask = {
				"....SSSSS....",   // y = 8
				"...SSSSSSS...",
				".SSSSSSSSSSS.",
				".SS..SSS..SS.",   // orbites
				".SS..SSS..SS.",
				".SSSSSNSSSSS.",   // nez
				"..SSS...SSS..",   // bouche = passage
				"..SSS...SSS..",
				"..SSS...SSS..",   // y = 0
				".SSSS...SSSS."};  // y = -1
		for (int r = 0; r < mask.length; r++) {
			int y = 8 - r;
			String row = mask[r];
			for (int i = 0; i < row.length(); i++) {
				int z = i - 6;
				char c = row.charAt(i);
				for (int x = -2; x <= 2; x++) {
					if (c == 'S' || c == 'N') {
						if (x == -2 && c == 'N') set(x, y, z, AIR);
						else if (x == -2) set(x, y, z, chance(0.25F) ? Blocks.MOSSY_COBBLESTONE.defaultBlockState() : Blocks.STONE.defaultBlockState());
						else set(x, y, z, rock());
					} else if (y >= 4 && y <= 5 && Math.abs(z) >= 2 && Math.abs(z) <= 3) {
						// orbites : creuses, fond noir
						set(x, y, z, x <= -1 ? AIR : concrete(net.minecraft.world.item.DyeColor.BLACK));
					}
				}
			}
		}
		// dents : spéléothèmes pointus pendus au-dessus de la bouche
		for (int z : new int[] {-1, 1}) {
			set(-2, 2, z, Blocks.POINTED_DRIPSTONE.defaultBlockState()
					.setValue(BlockStateProperties.VERTICAL_DIRECTION, Direction.DOWN)
					.setValue(BlockStateProperties.SPELEOTHEM_THICKNESS, SpeleothemThickness.TIP));
		}
		// lierre sur le front
		for (int z = -3; z <= 3; z += 2) {
			if (chance(0.6F)) set(-3, 6, z, Blocks.VINE.defaultBlockState().setValue(BlockStateProperties.EAST, true));
		}
		set(-3, 1, -4, wallTorch(Direction.WEST));
		set(-3, 1, 4, wallTorch(Direction.WEST));
	}

	// ------------------------------------------------------------------ tunnel

	private void tunnel() {
		for (int x = -2; x <= 21; x++) {
			int fb = floorBlock(x);
			int walk = fb + 1;
			for (int z = -2; z <= 2; z++) {
				boolean wall = Math.abs(z) == 2;
				// murs, plafond et dessous : seulement si rien de solide (ne dépasse jamais du terrain)
				for (int y = fb - 1; y <= walk + 3; y++) {
					if ((wall || y == walk + 3 || y < fb) && !chamberAir(x, y, z)) fillOnly(x, y, z, rock());
				}
				if (wall) continue;
				if (stair(x)) {
					set(x, fb, z, stairs(Blocks.STONE_BRICK_STAIRS, Direction.WEST, false));
				} else {
					set(x, fb, z, chance(0.3F) ? Blocks.CRACKED_STONE_BRICKS.defaultBlockState() : Blocks.STONE_BRICKS.defaultBlockState());
				}
				for (int y = walk; y <= walk + 2; y++) set(x, y, z, AIR);
			}
			// torches tous les 4 blocs, contre le mur sud
			if (x >= 2 && x <= 18 && x % 4 == 2) {
				set(x, walk + 1, 2, Blocks.COBBLESTONE.defaultBlockState());
				set(x, walk + 1, 1, wallTorch(Direction.NORTH));
			}
			if (x % 5 == 0 && chance(0.6F)) set(x, walk + 2, -1, Blocks.COBWEB.defaultBlockState());
		}
	}

	// ------------------------------------------------------------------ salle du trésor

	private double r2(int x, int z) {
		double dx = (x - CX) / 5.6, dz = z / 8.2;
		return dx * dx + dz * dz;
	}

	private int ceiling(double r2) {
		return CHAMBER_FLOOR + 4 + (int) Math.round(2.0 * (1.0 - r2));
	}

	/** Case vide de la salle (le tunnel n'y met pas de mur). */
	private boolean chamberAir(int x, int y, int z) {
		double r = r2(x, z);
		return r < 1.0 && y > CHAMBER_FLOOR && y <= ceiling(r);
	}

	private void chamber() {
		for (int x = 18; x <= maxX; x++) {
			for (int z = -11; z <= 11; z++) {
				double r = r2(x, z);
				if (r > 1.5) continue;
				int top = ceiling(Math.min(1.0, r));
				for (int y = CHAMBER_FLOOR - 2; y <= top + 2; y++) {
					if (chamberAir(x, y, z)) {
						set(x, y, z, AIR);
					} else if (r < 1.0 && y == CHAMBER_FLOOR) {
						float f = random.nextFloat();
						set(x, y, z, f < 0.6F ? Blocks.STONE.defaultBlockState() : f < 0.85F ? Blocks.GRAVEL.defaultBlockState()
								: Blocks.COARSE_DIRT.defaultBlockState());
					} else {
						fillOnly(x, y, z, chance(0.05F) ? Blocks.GOLD_ORE.defaultBlockState() : rock());
					}
				}
			}
		}
	}

	private boolean inChamber(int x, int y, int z) {
		BlockState s = at(x, y, z);
		return chamberAir(x, y, z) && s != null && s.isAir();
	}

	private void treasure() {
		int w = CHAMBER_FLOOR + 1;
		// estrade
		for (int x = 27; x <= 29; x++) {
			for (int z = -2; z <= 2; z++) set(x, w, z, Blocks.POLISHED_ANDESITE.defaultBlockState());
		}
		set(26, w, 0, stairs(Blocks.POLISHED_ANDESITE_STAIRS, Direction.EAST, false));
		chest(29, w + 1, 0, Direction.WEST, "grotte_tresor");
		set(27, w + 1, -2, Blocks.GOLD_BLOCK.defaultBlockState());
		set(28, w + 1, -2, Blocks.GOLD_BLOCK.defaultBlockState());
		set(28, w + 2, -2, Blocks.RAW_GOLD_BLOCK.defaultBlockState());
		set(27, w + 1, 2, Blocks.RAW_GOLD_BLOCK.defaultBlockState());
		set(28, w + 1, 2, Blocks.GOLD_BLOCK.defaultBlockState());
		set(28, w + 2, 2, Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.LIT, true).setValue(BlockStateProperties.CANDLES, 4));
		set(29, w + 1, -1, Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.LIT, true).setValue(BlockStateProperties.CANDLES, 2));
		set(29, w + 1, 2, Blocks.SKELETON_SKULL.defaultBlockState().setValue(BlockStateProperties.ROTATION_16, 4));
		// réserves
		chest(21, w, -4, Direction.EAST, "grotte_reserve");
		chest(21, w, 4, Direction.EAST, "grotte_reserve");
		barrel(22, w, -5, Direction.UP, null);
		barrel(22, w, 5, Direction.UP, null);
		barrel(23, w, 5, Direction.EAST, null);
		set(22, w + 1, 5, Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.LIT, true));
		set(24, w, -6, Blocks.SKELETON_SKULL.defaultBlockState().setValue(BlockStateProperties.ROTATION_16, 2));
		set(26, w, 6, Blocks.BONE_BLOCK.defaultBlockState());
		// lanternes pendues à la voûte
		for (int[] p : new int[][] {{23, 0}, {26, -4}, {26, 4}}) {
			int top = ceiling(Math.min(1.0, r2(p[0], p[1])));
			set(p[0], top, p[1], lantern(true));
			set(p[0], top + 1, p[1], Blocks.STONE.defaultBlockState());
		}
		// pavillon au mur du fond
		for (int z = -1; z <= 1; z++) {
			for (int y = w + 2; y <= w + 3; y++) {
				int x = 30;
				while (x > 26 && !inChamber(x, y, z)) x--;
				set(x, y, z, z == 0 && y == w + 3 ? wool(DyeColor.WHITE) : wool(DyeColor.BLACK));
			}
		}
		// toiles dans les recoins
		for (int i = 0; i < 6; i++) {
			int x = 20 + random.nextInt(11), z = -7 + random.nextInt(15);
			if (r2(x, z) < 0.95) set(x, ceiling(r2(x, z)), z, Blocks.COBWEB.defaultBlockState());
		}
	}

	// ------------------------------------------------------------------ pièges

	private void traps() {
		for (int x : new int[] {10, 16}) {
			int w = floorBlock(x) + 1;
			// éboulement : le passage se resserre à deux cases, chaque plaque touche un distributeur
			set(x, w, -1, Blocks.STONE_PRESSURE_PLATE.defaultBlockState());
			set(x, w, 0, Blocks.STONE_PRESSURE_PLATE.defaultBlockState());
			set(x, w, -2, facing(Blocks.DISPENSER, Direction.SOUTH));
			set(x, w, 1, facing(Blocks.DISPENSER, Direction.NORTH));
			set(x, w + 1, 1, Blocks.COBBLESTONE.defaultBlockState());
			set(x, w + 2, 1, Blocks.MOSSY_COBBLESTONE.defaultBlockState());
			dispensers.add(new Dispense(x, w, -2, new ItemStack(Items.ARROW, 9)));
			dispensers.add(new Dispense(x, w, 1, new ItemStack(Items.ARROW, 9)));
			// pierre autour du distributeur du mur (il reste enfoui même si la roche manque)
			set(x, w - 1, -2, Blocks.COBBLESTONE.defaultBlockState());
			set(x, w + 1, -2, Blocks.COBBLESTONE.defaultBlockState());
		}
	}

	// ------------------------------------------------------------------ gardiens

	private void guards() {
		int w = CHAMBER_FLOOR + 1;
		spawn(25.5, w, 0.5, Guard.CAPTAIN);
		spawn(22.5, w, -2.5, Guard.PIRATE);
		spawn(23.5, w, 3.5, Guard.PIRATE);
		spawn(28.5, w + 1, -0.5, Guard.PIRATE_GUNNER);
		spawn(15.5, floorBlock(15) + 1, 0.5, Guard.PIRATE);
	}
}
