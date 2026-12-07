package minepiece.noah.annexe.world;

import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Épave échouée : un trois-mâts pirate couché sur le flanc (gîte de 24°, proue un peu enfoncée), la quille dans le sable.
 * La coque est décrite dans son propre repère (u le long du navire, proue à +u ; v vers le haut depuis la quille ;
 * w en travers) puis inclinée : chaque case du modèle va chercher la matière du point de coque correspondant.
 * - coque en chêne noir rapiécée d'épicéa, trous au hasard et grande brèche sur le flanc qui touche le sol ;
 * - pont troué, bastingage, château arrière avec la cabine du capitaine (porte, fenêtres, toit) ;
 * - mâts brisés ; le grand mât et sa voile déchirée gisent à côté de la coque ;
 * - la cale est à moitié noyée : sous le niveau de la mer elle est pleine d'eau, au-dessus elle est vide.
 * Variante = niveau de la mer en y local (eau en dessous).
 * Gardiens : noyés dans l'eau (pirates naufragés si l'endroit est sec), 2 pirates sur le pont.
 */
final class ShipwreckModel extends AnnexeModel {
	private static final double ROLL = Math.toRadians(24.0);
	private static final double SIN = Math.sin(ROLL), COS = Math.cos(ROLL);
	private static final double PITCH = 0.05;
	private static final double KEEL_Y = -1.0;
	/** Hauteur du pont (v). */
	private static final double D = 7.0;

	private static final BlockState HULL = Blocks.DARK_OAK_PLANKS.defaultBlockState();
	private static final BlockState PATCH = Blocks.SPRUCE_PLANKS.defaultBlockState();
	private static final BlockState BAND = log(Blocks.STRIPPED_DARK_OAK_LOG, Direction.Axis.X);
	private static final BlockState DECK = Blocks.SPRUCE_PLANKS.defaultBlockState();
	private static final BlockState RAIL = Blocks.DARK_OAK_FENCE.defaultBlockState();
	private static final BlockState MAST = log(Blocks.SPRUCE_LOG, Direction.Axis.Y);

	private final int waterLine;
	private final int[] lowest;

	ShipwreckModel(long seed, int variant) {
		super(AnnexeKind.SHIPWRECK, seed, variant);
		this.waterLine = variant;
		this.support = Blocks.SAND.defaultBlockState();
		this.lowest = new int[(maxX - minX + 1) * (maxZ - minZ + 1)];
		java.util.Arrays.fill(lowest, Integer.MIN_VALUE);
		build();
		finish();
	}

	// ------------------------------------------------------------------ forme de la coque (repère du navire)

	/** Demi-largeur au niveau du pont. */
	private static double beam(double u) {
		if (u > 5.0) {
			double t = (u - 5.0) / 11.0;
			return t >= 1.0 ? 0.0 : 4.6 * Math.sqrt(1.0 - t * t);
		}
		if (u < -10.0) {
			return Math.max(0.0, 4.6 - (-10.0 - u) * 0.45);
		}
		return 4.6;
	}

	private static double keel(double u) {
		return u > 7.0 ? (u - 7.0) * 0.55 : (u < -13.0 ? (-13.0 - u) * 0.6 : 0.0);
	}

	/** Demi-largeur à la hauteur v. */
	private static double half(double u, double v) {
		double b = beam(u);
		if (v >= D) return b;
		double t = Math.max(0.0, v - keel(u)) / Math.max(0.5, D - keel(u));
		return b * (0.3 + 0.7 * Math.sqrt(t));
	}

	private static boolean inside(double u, double v, double w) {
		return u >= -16.4 && v >= keel(u) - 0.5 && v <= D + 0.5 && Math.abs(w) <= half(u, v) + 0.5;
	}

	private static boolean inner(double u, double v, double w) {
		return u >= -15.2 && v >= keel(u) + 0.8 && v <= D - 0.6 && Math.abs(w) <= half(u, v) - 0.7 && beam(u) > 1.6;
	}

	/** Bruit déterministe 0..1 par case du repère du navire (trous, rapiéçages). */
	private double noise(int a, int b, int c, int salt) {
		long h = a * 73856093L ^ b * 19349663L ^ c * 83492791L ^ salt * 2654435761L ^ (long) waterLine * 40503L;
		h ^= h >>> 13;
		h *= 0x5bd1e995L;
		h ^= h >>> 15;
		return (h & 0xFFFF) / 65536.0;
	}

	/** Matière d'un point du navire (null = rien, AIR = vide intérieur). */
	private BlockState material(double u, double v, double w) {
		int iu = (int) Math.round(u), iv = (int) Math.round(v), iw = (int) Math.round(w);
		// château arrière : cabine du capitaine
		if (u >= -16.0 && u <= -9.5 && v > D + 0.5 && v <= D + 5.5) {
			double b = beam(u) - 0.3;
			if (Math.abs(w) > b + 0.5) return null;
			if (v > D + 4.5) return slab(Blocks.DARK_OAK_SLAB, false);
			boolean wall = Math.abs(w) > b - 0.5 || u < -15.4 || u > -10.1;
			if (!wall) return AIR;
			if (u > -10.1 && Math.abs(w) < 0.8 && v < D + 3.0) return AIR;   // porte
			if (v > D + 1.5 && v < D + 3.0 && (iu % 2 == 0)) return Blocks.GLASS_PANE.defaultBlockState();
			return HULL;
		}
		// mâts brisés
		if (Math.abs(w) < 0.5 && v > keel(u) && ((Math.abs(u - 1.0) < 0.5 && v < D + 5.5) || (Math.abs(u - 9.5) < 0.5 && v < D + 3.0)
				|| (Math.abs(u + 8.0) < 0.5 && v < D + 2.0))) {
			return MAST;
		}
		if (!inside(u, v, w)) {
			// bastingage
			if (v > D + 0.5 && v <= D + 1.5 && Math.abs(Math.abs(w) - half(u, D)) < 0.6 && beam(u) > 0.5) {
				return noise(iu, iv, iw, 7) < 0.25 ? null : RAIL;
			}
			// beaupré
			if (u > 15.0 && u < 20.0 && Math.abs(w) < 0.5 && Math.abs(v - (D + (u - 15.0) * 0.5)) < 0.6) {
				return log(Blocks.SPRUCE_LOG, Direction.Axis.X);
			}
			return null;
		}
		if (inner(u, v, w)) {
			return AIR;
		}
		// pont
		if (v > D - 0.7) {
			return noise(iu, iv, iw, 3) < 0.22 ? AIR : DECK;
		}
		// grande brèche sur le flanc bas (+w), trous au hasard
		if (w > 0 && (u - 2.0) * (u - 2.0) / 9.0 + (v - 3.0) * (v - 3.0) / 4.0 < 1.0) return AIR;
		if (noise(iu, iv, iw, 1) < 0.08) return AIR;
		if (Math.abs(v - (D - 1.5)) < 0.5) return BAND;
		return noise(iu, iv, iw, 2) < 0.18 ? PATCH : HULL;
	}

	// ------------------------------------------------------------------ passage repère du navire <-> modèle

	/** Point du modèle (x, y, z) -> repère du navire {u, v, w}. */
	private static double[] toShip(double x, double y, double z) {
		double dy = y - KEEL_Y;
		double v = dy * COS + z * SIN + x * PITCH;
		double w = -dy * SIN + z * COS;
		return new double[] {x, v, w};
	}

	/** Repère du navire -> case du modèle. */
	private static int[] toModel(double u, double v, double w) {
		double vv = v - u * PITCH;
		double y = KEEL_Y + vv * COS - w * SIN;
		double z = vv * SIN + w * COS;
		return new int[] {(int) Math.round(u), (int) Math.round(y), (int) Math.round(z)};
	}

	private void build() {
		for (int x = minX; x <= maxX; x++) {
			for (int z = minZ; z <= maxZ; z++) {
				for (int y = minY; y <= maxY; y++) {
					double[] s = toShip(x, y, z);
					BlockState m = material(s[0], s[1], s[2]);
					if (m == null) continue;
					if (m.isAir() && y < waterLine) m = WATER;
					set(x, y, z, m);
					if (!m.isAir() && m.getFluidState().isEmpty()) {
						int i = (x - minX) * (maxZ - minZ + 1) + (z - minZ);
						if (lowest[i] == Integer.MIN_VALUE || y < lowest[i]) lowest[i] = y;
					}
				}
			}
		}
		fallenMast();
		contents();
	}

	/** Le grand mât abattu et sa voile déchirée, à côté du flanc qui touche le sol (+z). */
	private void fallenMast() {
		int z = 10;
		for (int x = -9; x <= 7; x++) {
			if (x == 0 && chance(0.5F)) continue;
			set(x, 0, z, log(Blocks.SPRUCE_LOG, Direction.Axis.X));
			markLowest(x, z, 0);
		}
		set(-3, 1, z, log(Blocks.SPRUCE_LOG, Direction.Axis.Z));
		set(-3, 1, z - 1, log(Blocks.SPRUCE_LOG, Direction.Axis.Z));
		set(-3, 1, z + 1, log(Blocks.SPRUCE_LOG, Direction.Axis.Z));
		// voile déchirée étalée au sol
		for (int x = -7; x <= 5; x++) {
			for (int dz = 1; dz <= 3; dz++) {
				if (chance(0.3F)) continue;
				int y = 0;
				set(x, y, z + dz, y >= waterLine ? carpet(DyeColor.WHITE) : wool(DyeColor.WHITE));
			}
		}
	}

	private void markLowest(int x, int z, int y) {
		int i = (x - minX) * (maxZ - minZ + 1) + (z - minZ);
		if (lowest[i] == Integer.MIN_VALUE || y < lowest[i]) lowest[i] = y;
	}

	@Override
	public int supportFrom(int x, int z) {
		if (x < minX || x > maxX || z < minZ || z > maxZ) return Integer.MIN_VALUE;
		int y = lowest[(x - minX) * (maxZ - minZ + 1) + (z - minZ)];
		return y == Integer.MIN_VALUE || y > 1 ? Integer.MIN_VALUE : y;
	}

	/** Coffres, tonneaux et gardiens, posés au fond de la cale et sur le pont incliné. */
	private void contents() {
		int[] hold = floorAt(-3.0, 0.0);
		chest(hold[0], hold[1], hold[2], Direction.WEST, "epave_cale");
		int[] hold2 = floorAt(5.0, -0.5);
		barrel(hold2[0], hold2[1], hold2[2], Direction.UP, "epave_cale");
		int[] hold3 = floorAt(-6.0, 0.5);
		barrel(hold3[0], hold3[1], hold3[2], Direction.UP, null);
		// cabine du capitaine : coffre contre la poupe, lanterne
		int[] cabin = toModel(-14.6, D + 1.0, -1.0);
		chest(cabin[0], cabin[1], cabin[2], Direction.EAST, "epave_capitaine");
		int[] lamp = toModel(-12.5, D + 4.0, 0.0);
		set(lamp[0], lamp[1], lamp[2], lantern(true));
		int[] web = toModel(-14.5, D + 3.5, 1.5);
		set(web[0], web[1], web[2], Blocks.COBWEB.defaultBlockState());
		// gardiens : noyés dans la cale, pirates sur le pont
		for (double u : new double[] {-1.0, 6.0}) {
			int[] p = toModel(u, keel(u) + 1.2, 0.0);
			spawn(p[0] + 0.5, p[1], p[2] + 0.5, Guard.DROWNED);
		}
		int[] p1 = toModel(3.0, D + 0.8, -1.5);
		spawn(p1[0] + 0.5, p1[1] + 0.5, p1[2] + 0.5, Guard.PIRATE);
		int[] p2 = toModel(-6.0, D + 0.8, -1.0);
		spawn(p2[0] + 0.5, p2[1] + 0.5, p2[2] + 0.5, Guard.PIRATE);
		// un naufragé près du mât abattu
		spawn(1.5, 0, 8.5, Guard.DROWNED);
	}

	/** Case juste au-dessus du fond de la cale, au point (u, w) du navire. */
	private int[] floorAt(double u, double w) {
		int[] p = toModel(u, keel(u) + 1.0, w);
		// descendre jusqu'à la coque
		while (p[1] > minY && !isSolid(p[0], p[1] - 1, p[2])) p[1]--;
		return p;
	}

	/** Plein (la coque) ou hors du modèle (le terrain). */
	private boolean isSolid(int x, int y, int z) {
		BlockState s = at(x, y, z);
		return s == null || (!s.isAir() && s.getFluidState().isEmpty() && !s.hasProperty(BlockStateProperties.WATERLOGGED));
	}
}
