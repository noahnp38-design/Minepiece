package minepiece.noah.annexe.world;

import minepiece.noah.annexe.Annexes;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Ruines au ponéglyphe : plateforme à deux gradins (marches tout autour), le Ponéglyphe au sommet (cube 4 x 5 x 4,
 * glyphes vers l'arche d'entrée, +x), colonnes brisées ou tombées en cercle, pans de murs, arche à +x, crypte sous la
 * plateforme (escalier à -x : sarcophages, coffre de la crypte, offrandes), fouilles (blocs suspects) et le petit camp
 * des pilleurs. Variante 0 : briques de pierre moussues (jungle, forêt noire) ; 1 : grès (désert).
 * Gardiens : 4 pilleurs pirates (dont un tireur sur l'arche) ; la nuit, squelettes et araignées (spawn_overrides).
 */
final class RuinsModel extends AnnexeModel {
	private final boolean desert;
	private final BlockState brick, mossy, cracked, chiseled, smooth;
	private final Block stairs, slab, wall;

	RuinsModel(long seed, int variant) {
		super(AnnexeKind.RUINS, seed, variant);
		desert = variant == 1;
		if (desert) {
			brick = Blocks.CUT_SANDSTONE.defaultBlockState();
			mossy = Blocks.SANDSTONE.defaultBlockState();
			cracked = Blocks.SMOOTH_SANDSTONE.defaultBlockState();
			chiseled = Blocks.CHISELED_SANDSTONE.defaultBlockState();
			smooth = Blocks.SMOOTH_SANDSTONE.defaultBlockState();
			stairs = Blocks.SANDSTONE_STAIRS;
			slab = Blocks.CUT_SANDSTONE_SLAB;
			wall = Blocks.SANDSTONE_WALL;
			support = Blocks.SANDSTONE.defaultBlockState();
		} else {
			brick = Blocks.STONE_BRICKS.defaultBlockState();
			mossy = Blocks.MOSSY_STONE_BRICKS.defaultBlockState();
			cracked = Blocks.CRACKED_STONE_BRICKS.defaultBlockState();
			chiseled = Blocks.CHISELED_STONE_BRICKS.defaultBlockState();
			smooth = Blocks.POLISHED_ANDESITE.defaultBlockState();
			stairs = Blocks.STONE_BRICK_STAIRS;
			slab = Blocks.STONE_BRICK_SLAB;
			wall = Blocks.MOSSY_STONE_BRICK_WALL;
			support = Blocks.STONE.defaultBlockState();
		}
		build();
		finish();
	}

	/** Brique usée au hasard. */
	private BlockState old() {
		float r = random.nextFloat();
		return r < 0.55F ? brick : r < 0.8F ? mossy : cracked;
	}

	private BlockState ground() {
		float r = random.nextFloat();
		if (desert) {
			return r < 0.7F ? Blocks.SAND.defaultBlockState() : r < 0.9F ? Blocks.SANDSTONE.defaultBlockState() : Blocks.SMOOTH_SANDSTONE.defaultBlockState();
		}
		return r < 0.45F ? Blocks.GRASS_BLOCK.defaultBlockState() : r < 0.7F ? Blocks.COARSE_DIRT.defaultBlockState()
				: r < 0.85F ? Blocks.PODZOL.defaultBlockState() : Blocks.MOSS_BLOCK.defaultBlockState();
	}

	private void build() {
		site();
		platform();
		crypt();
		poneglyph();
		columns();
		ruinedWalls();
		arch();
		digs();
		looters();
		overgrowth();
		guards();
	}

	// ------------------------------------------------------------------ sol

	private void site() {
		for (int x = minX; x <= maxX; x++) {
			for (int z = minZ; z <= maxZ; z++) {
				double d = Math.sqrt(x * x + z * z) + (random.nextFloat() - 0.5F) * 1.6;
				if (d > 14.2) continue;
				if (d < 10.5 || chance((float) ((14.2 - d) / 6.0))) {
					set(x, -1, z, chance(0.12F) ? ground() : old());
				} else {
					set(x, -1, z, ground());
				}
				clear(x, 0, z, x, maxY, z);
			}
		}
	}

	// ------------------------------------------------------------------ plateforme

	private void platform() {
		tier(0, 9);
		tier(1, 7);
		// dalle polie autour du Ponéglyphe
		for (int x = -5; x <= 3; x++) {
			for (int z = -4; z <= 4; z++) set(x, 1, z, chance(0.7F) ? smooth : old());
		}
	}

	/** Gradin : bloc plein au centre, marches tout autour (on monte vers le centre), coins pleins, quelques brèches. */
	private void tier(int y, int r) {
		for (int x = -r; x <= r; x++) {
			for (int z = -r; z <= r; z++) {
				boolean ex = Math.abs(x) == r, ez = Math.abs(z) == r;
				if (ex && ez) {
					set(x, y, z, chiseled);
				} else if (ex || ez) {
					if (chance(0.08F)) continue;   // brèche
					Direction up = ex ? (x > 0 ? Direction.WEST : Direction.EAST) : (z > 0 ? Direction.NORTH : Direction.SOUTH);
					set(x, y, z, stairs(stairs, up, false));
				} else {
					set(x, y, z, old());
				}
			}
		}
	}

	// ------------------------------------------------------------------ crypte

	private void crypt() {
		// boîte : sol y -6, plafond y -1, murs x = ±6, z = ±5
		for (int x = -6; x <= 6; x++) {
			for (int z = -5; z <= 5; z++) {
				for (int y = -6; y <= -1; y++) {
					boolean shell = Math.abs(x) == 6 || Math.abs(z) == 5 || y == -6 || y == -1;
					if (!shell) {
						set(x, y, z, AIR);
					} else if (y > -6 && y < -1 && (Math.abs(x) == 6 || Math.abs(z) == 5) && (x + z) % 3 == 0) {
						set(x, y, z, chiseled);   // pierres gravées dans les murs
					} else {
						set(x, y, z, old());
					}
				}
			}
		}
		// piliers
		for (int x : new int[] {-2, 2}) {
			for (int z : new int[] {-2, 2}) {
				for (int y = -5; y <= -2; y++) set(x, y, z, y == -5 || y == -2 ? chiseled : smooth);
			}
		}
		// escalier d'accès depuis l'ouest (descend vers +x), murs z = ±2
		for (int x = -12; x <= -7; x++) {
			int step = x == -12 ? -1 : x == -7 ? -6 : -13 - x;   // bloc du sol de chaque marche
			for (int z = -2; z <= 2; z++) {
				boolean side = Math.abs(z) == 2;
				for (int y = step - 1; y <= 0; y++) {
					if (side) {
						if (y <= -1 || x <= -10) set(x, y, z, y == 0 ? wall.defaultBlockState() : old());
					} else if (y == step - 1) {
						set(x, y, z, old());
					} else if (y == step) {
						set(x, y, z, x == -12 || x == -7 ? old() : stairs(stairs, Direction.WEST, false));
					} else if (y <= -2 || x <= -9) {
						set(x, y, z, AIR);
					}
				}
			}
		}
		// passage dans le mur ouest de la crypte
		for (int z = -1; z <= 1; z++) {
			for (int y = -5; y <= -3; y++) set(-6, y, z, AIR);
		}
		// sarcophages
		for (int z : new int[] {-4, 4}) {
			for (int x = -4; x <= -1; x++) {
				set(x, -5, z, smooth);
				set(x, -4, z, slab(slab, false));
			}
			set(-4, -4, z, Blocks.SKELETON_SKULL.defaultBlockState().setValue(BlockStateProperties.ROTATION_16, z < 0 ? 0 : 8));
		}
		// coffre de la crypte au fond, entre deux bougies
		chest(5, -5, 0, Direction.WEST, "ruines_crypte");
		set(5, -5, -1, Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.LIT, true).setValue(BlockStateProperties.CANDLES, 3));
		set(5, -5, 1, Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.LIT, true).setValue(BlockStateProperties.CANDLES, 2));
		set(5, -4, -1, chiseled);
		set(5, -4, 1, chiseled);
		// offrandes : coffre et jarres
		chest(2, -5, 4, Direction.NORTH, "ruines_offrandes");
		set(3, -5, 4, Blocks.DECORATED_POT.defaultBlockState());
		set(4, -5, 4, Blocks.DECORATED_POT.defaultBlockState());
		set(4, -5, -4, Blocks.DECORATED_POT.defaultBlockState());
		set(1, -5, -4, Blocks.BONE_BLOCK.defaultBlockState());
		// lumière froide et toiles
		set(-3, -2, 0, Blocks.SOUL_LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true));
		set(3, -2, 0, Blocks.SOUL_LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true));
		for (int[] c : new int[][] {{-5, -4}, {5, -4}, {5, 4}, {-5, 4}, {0, -4}}) {
			if (chance(0.7F)) set(c[0], -2, c[1], Blocks.COBWEB.defaultBlockState());
		}
	}

	// ------------------------------------------------------------------ Ponéglyphe

	private void poneglyph() {
		BlockState p = Annexes.PONEGLYPH.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.EAST);
		fill(-3, 2, -2, 0, 5, 2, p);
		// marche polie devant la face gravée
		for (int z = -2; z <= 2; z++) set(1, 2, z, slab(slab, false));
	}

	// ------------------------------------------------------------------ colonnes

	private void columns() {
		int[][] spots = {{-11, -6}, {-11, 6}, {-6, -11}, {6, -11}, {-6, 11}, {6, 11}, {11, -8}, {11, 8}};
		for (int[] s : spots) {
			int x = s[0], z = s[1];
			float r = random.nextFloat();
			if (r < 0.3F) {
				fallen(x, z);
				continue;
			}
			int h = r < 0.55F ? 7 : 2 + random.nextInt(4);
			set(x, 0, z, chiseled);
			for (int y = 1; y < h; y++) set(x, y, z, chance(0.25F) ? mossy : brick);
			if (h == 7) {
				// chapiteau
				set(x, 7, z, chiseled);
				for (Direction d : Direction.Plane.HORIZONTAL) set(x + d.getStepX(), 7, z + d.getStepZ(), stairs(stairs, d.getOpposite(), true));
			} else {
				set(x, h, z, slab(slab, false));
			}
		}
		// piliers bas aux coins du gradin supérieur
		for (int x : new int[] {-6, 6}) {
			for (int z : new int[] {-6, 6}) {
				int h = 1 + random.nextInt(3);
				for (int y = 2; y < 2 + h; y++) set(x, y, z, y == 2 ? chiseled : old());
				set(x, 2 + h, z, wall.defaultBlockState());
			}
		}
	}

	/** Colonne tombée : le socle et un tronçon debout, le fût couché au sol vers l'extérieur. */
	private void fallen(int x, int z) {
		set(x, 0, z, chiseled);
		set(x, 1, z, cracked);
		int dx = Integer.signum(x), dz = Integer.signum(z);
		if (Math.abs(x) > Math.abs(z)) dz = 0;
		else dx = 0;
		int len = 3 + random.nextInt(2);
		for (int i = 2; i < 2 + len; i++) {
			int px = x + dx * i, pz = z + dz * i;
			set(px, 0, pz, i == 1 + len ? chiseled : chance(0.3F) ? mossy : brick);
		}
	}

	// ------------------------------------------------------------------ murs

	private void ruinedWalls() {
		// mur ouest (porte au milieu pour l'escalier de la crypte)
		for (int z = -9; z <= 9; z++) {
			if (Math.abs(z) <= 2) continue;
			int h = (int) Math.round(2.5 + 1.6 * Math.sin(z * 0.7) + random.nextFloat());
			for (int y = 0; y < h; y++) {
				boolean window = y == 2 && Math.abs(z) % 4 == 1;
				set(-13, y, z, window ? AIR : old());
			}
			if (h > 0 && chance(0.5F)) set(-13, h, z, slab(slab, false));
		}
		// encadrement de la porte
		for (int y = 0; y <= 3; y++) {
			set(-13, y, -3, chiseled);
			set(-13, y, 3, chiseled);
		}
		for (int z = -3; z <= 3; z++) set(-13, 4, z, z == 0 ? chiseled : brick);
		// mur nord (pan en L)
		for (int x = -9; x <= 3; x++) {
			int h = (int) Math.round(1.5 + 1.4 * Math.cos(x * 0.55) + random.nextFloat());
			for (int y = 0; y < h; y++) set(x, y, -13, old());
			if (h > 0 && chance(0.4F)) set(x, h, -13, slab(slab, false));
		}
		// muret sud
		for (int x = -3; x <= 2; x++) {
			int h = 1 + random.nextInt(2);
			for (int y = 0; y < h; y++) set(x, y, 13, old());
		}
		// blocs éboulés autour des murs
		for (int i = 0; i < 10; i++) {
			int x = -12 + random.nextInt(4), z = -10 + random.nextInt(21);
			if (Math.abs(z) > 2 && !isSet(x, 0, z)) set(x, 0, z, chance(0.5F) ? old() : slab(slab, false));
		}
	}

	// ------------------------------------------------------------------ arche d'entrée

	private void arch() {
		for (int z : new int[] {-3, 3}) {
			set(12, 0, z, chiseled);
			for (int y = 1; y <= 5; y++) set(12, y, z, chance(0.2F) ? mossy : brick);
		}
		for (int z = -3; z <= 3; z++) {
			set(12, 6, z, z == 0 ? chiseled : old());
		}
		set(12, 7, 0, slab(slab, false));
		set(12, 5, -2, stairs(stairs, Direction.NORTH, true));
		set(12, 5, 2, stairs(stairs, Direction.SOUTH, true));
		// pavés de l'allée sous l'arche
		for (int x = 10; x <= 14; x++) {
			for (int z = -2; z <= 2; z++) set(x, -1, z, chance(0.75F) ? old() : ground());
		}
		// brèche dans le linteau
		if (chance(0.5F)) set(12, 6, 3, AIR);
	}

	// ------------------------------------------------------------------ fouilles

	private void digs() {
		BlockState loose = desert ? Blocks.SAND.defaultBlockState() : Blocks.GRAVEL.defaultBlockState();
		BlockState sus = desert ? Blocks.SUSPICIOUS_SAND.defaultBlockState() : Blocks.SUSPICIOUS_GRAVEL.defaultBlockState();
		int[][] spots = {{-10, -9}, {3, 11}, {9, -10}, {-8, 11}, {0, -11}};
		for (int[] s : spots) {
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					if (isSet(s[0] + dx, 0, s[1] + dz)) continue;
					set(s[0] + dx, -1, s[1] + dz, loose);
				}
			}
			set(s[0], -1, s[1], sus);
			loots.add(new Loot(s[0], -1, s[1], "ruines_fouille"));
		}
	}

	// ------------------------------------------------------------------ camp des pilleurs

	private void looters() {
		set(-9, 0, 9, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false));
		set(-11, 0, 8, carpet(DyeColor.BROWN));
		set(-11, 0, 9, carpet(DyeColor.BROWN));
		set(-10, 0, 11, carpet(DyeColor.GREEN));
		set(-9, 0, 11, carpet(DyeColor.GREEN));
		barrel(-7, 0, 10, Direction.UP, null);
		set(-7, 1, 10, Blocks.LANTERN.defaultBlockState());
		barrel(-6, 0, 10, Direction.NORTH, null);
		set(-11, 0, 11, Blocks.SPRUCE_FENCE.defaultBlockState());
		set(-11, 1, 11, Blocks.SPRUCE_FENCE.defaultBlockState());
		set(-11, 2, 11, lantern(false));
		sign(-7, 0, 9, Direction.NORTH, Blocks.SPRUCE_WALL_SIGN,
				"annexe.minepiece.sign.ruines.0", "annexe.minepiece.sign.ruines.1", "annexe.minepiece.sign.ruines.2");
	}

	// ------------------------------------------------------------------ végétation

	private void overgrowth() {
		for (int x = minX; x <= maxX; x++) {
			for (int z = minZ; z <= maxZ; z++) {
				for (int y = 0; y <= 8; y++) {
					BlockState s = at(x, y, z);
					if (s == null || !s.isAir()) continue;
					BlockState below = at(x, y - 1, z);
					if (below == null || below.isAir() || !below.canOcclude() || below.is(Annexes.PONEGLYPH)) continue;
					if (desert) {
						if (y == 0 && below.is(Blocks.SAND) && chance(0.05F)) set(x, y, z, Blocks.DEAD_BUSH.defaultBlockState());
					} else if (chance(0.06F)) {
						set(x, y, z, Blocks.MOSS_CARPET.defaultBlockState());
					} else if (y == 0 && below.is(Blocks.GRASS_BLOCK) && chance(0.2F)) {
						set(x, y, z, chance(0.5F) ? Blocks.FERN.defaultBlockState() : Blocks.SHORT_GRASS.defaultBlockState());
					}
				}
			}
		}
		if (desert) return;
		// lierre sur les faces des colonnes et des murs
		for (int x = minX; x <= maxX; x++) {
			for (int z = minZ; z <= maxZ; z++) {
				for (int y = 1; y <= 7; y++) {
					if (at(x, y, z) == null || !at(x, y, z).isAir() || !chance(0.12F)) continue;
					for (Direction d : Direction.Plane.HORIZONTAL) {
						BlockState n = at(x + d.getStepX(), y, z + d.getStepZ());
						if (n != null && (n == brick || n == mossy || n == cracked || n == chiseled)) {
							set(x, y, z, Blocks.VINE.defaultBlockState().setValue(vineSide(d), true));
							break;
						}
					}
				}
			}
		}
	}

	private static net.minecraft.world.level.block.state.properties.BooleanProperty vineSide(Direction d) {
		return switch (d) {
			case NORTH -> BlockStateProperties.NORTH;
			case SOUTH -> BlockStateProperties.SOUTH;
			case EAST -> BlockStateProperties.EAST;
			default -> BlockStateProperties.WEST;
		};
	}

	// ------------------------------------------------------------------ gardiens

	private void guards() {
		spawn(4.5, 2, 3.5, Guard.PIRATE);
		spawn(-9.5, 0, 7.5, Guard.PIRATE);
		spawn(8.5, 1, -7.5, Guard.PIRATE);
		spawn(12.5, 8, 0.5, Guard.PIRATE_GUNNER);
	}
}
