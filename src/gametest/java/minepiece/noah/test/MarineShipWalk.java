package minepiece.noah.test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import minepiece.noah.world.marine.MarineShipModel;
import minepiece.noah.world.marine.MarineShipShape;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Contrôle des passages du navire, sur les blocs réellement posés : un joueur (1,8 de haut) peut-il aller partout à pied
 * depuis le pont principal ? Marche : montée de 0,6 au plus (demi-marches d'escalier, dalles), sans sauter ; échelles ;
 * portes, portillons et trappes de bois comptent comme ouverts. Rapporte les escaliers dont une marche est gênée (et
 * par quoi), les coffres, Marines et pièces qu'on n'atteint pas, et les zones de plancher isolées.
 */
final class MarineShipWalk {
	interface Frame {
		BlockPos at(int x, int y, int z);
	}

	private static final int X0 = MarineShipModel.MIN_X, X1 = MarineShipModel.MAX_X, Y0 = MarineShipModel.MIN_Y, Y1 = 26,
			Z0 = MarineShipModel.MIN_Z, Z1 = MarineShipModel.MAX_Z;
	private static final int NX = X1 - X0 + 1, NY = Y1 - Y0 + 1, NZ = Z1 - Z0 + 1;
	private static final double H = 1.8, STEP = 0.6, JUMP = 1.25, CLIMB = 1.0, E = 1e-4;

	private final ServerLevel level;
	private final Frame frame;
	private final BlockState[] state = new BlockState[NX * NY * NZ];
	private final double[] lo = new double[NX * NY * NZ], hi = new double[NX * NY * NZ], top = new double[NX * NY * NZ];
	private final boolean[] ladder = new boolean[NX * NY * NZ], stairLow = new boolean[NX * NY * NZ], furniture = new boolean[NX * NY * NZ];

	/** Positions de pieds : x, z, hauteur f, sur une échelle (1/0), case à ignorer pour la place libre (demi-marche). */
	private final List<double[]> pos = new ArrayList<>();
	private final Map<Long, Integer> key = new HashMap<>();
	private final List<List<Integer>> column = new ArrayList<>();

	private MarineShipWalk(ServerLevel level, Frame frame) {
		this.level = level;
		this.frame = frame;
		for (int i = 0; i < NX * NZ; i++) column.add(new ArrayList<>());
		scan();
		positions();
	}

	private static int c(int x, int y, int z) {
		return ((x - X0) * NY + (y - Y0)) * NZ + (z - Z0);
	}

	private static boolean in(int x, int y, int z) {
		return x >= X0 && x <= X1 && y >= Y0 && y <= Y1 && z >= Z0 && z <= Z1;
	}

	private void scan() {
		for (int x = X0; x <= X1; x++)
			for (int y = Y0; y <= Y1; y++)
				for (int z = Z0; z <= Z1; z++) {
					int i = c(x, y, z);
					BlockPos p = frame.at(x, y, z);
					BlockState s = level.getBlockState(p);
					state[i] = s;
					Block b = s.getBlock();
					ladder[i] = b instanceof LadderBlock || s.is(Blocks.VINE);
					VoxelShape sh = s.getCollisionShape(level, p);
					if (sh.isEmpty()) {
						lo[i] = hi[i] = top[i] = Double.NaN;
						continue;
					}
					boolean opens = b instanceof DoorBlock || b instanceof FenceGateBlock || (b instanceof TrapDoorBlock && !s.is(Blocks.IRON_TRAPDOOR));
					double a = sh.min(Direction.Axis.Y), t = sh.max(Direction.Axis.Y);
					top[i] = b instanceof DoorBlock || b instanceof FenceGateBlock || ladder[i] ? Double.NaN : t;
					lo[i] = opens || ladder[i] ? Double.NaN : a;
					hi[i] = opens || ladder[i] ? Double.NaN : t;
					stairLow[i] = b instanceof StairBlock && s.getValue(StairBlock.HALF) == Half.BOTTOM;
					furniture[i] = b instanceof BedBlock || b instanceof StairBlock && !s.is(Blocks.SPRUCE_STAIRS);   // chaises, affûts, lits
				}
	}

	/** Rien ne gêne dans la colonne (x, z) entre from et to (case skip ignorée : arrière d'une demi-marche). */
	private boolean clear(int x, int z, double from, double to, int skip) {
		if (x < X0 || x > X1 || z < Z0 || z > Z1) return false;
		for (int y = (int) Math.floor(from) - 1; y <= (int) Math.floor(to); y++) {
			if (y < Y0 || y > Y1 || y == skip) continue;
			int i = c(x, y, z);
			if (Double.isNaN(lo[i])) continue;
			if (y + lo[i] < to - E && y + hi[i] > from + E) return false;
		}
		return true;
	}

	/** Ce qui gêne dans la colonne (x, z) entre from et to. */
	private List<String> blockers(int x, int z, double from, double to, int skip) {
		List<String> out = new ArrayList<>();
		for (int y = (int) Math.floor(from) - 1; y <= (int) Math.floor(to); y++) {
			if (!in(x, y, z) || y == skip) continue;
			int i = c(x, y, z);
			if (Double.isNaN(lo[i])) continue;
			if (y + lo[i] < to - E && y + hi[i] > from + E) out.add(name(state[i]) + " (" + x + "," + y + "," + z + ")");
		}
		return out;
	}

	private static String name(BlockState s) {
		return BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
	}

	private static long k(int x, int z, double f) {
		return ((long) (x - X0) * NZ + (z - Z0)) * 4096L + Math.round((f - Y0) * 16);
	}

	private void add(int x, int z, double f, boolean climb, int skip, boolean onFurniture) {
		long kk = k(x, z, f);
		Integer j = key.get(kk);
		if (j != null) {
			if (climb) pos.get(j)[3] = 1;
			return;
		}
		key.put(kk, pos.size());
		column.get((x - X0) * NZ + (z - Z0)).add(pos.size());
		pos.add(new double[] {x, z, f, climb ? 1 : 0, skip, onFurniture ? 1 : 0});
	}

	private void positions() {
		for (int x = X0; x <= X1; x++)
			for (int z = Z0; z <= Z1; z++)
				for (int y = Y0; y <= Y1; y++) {
					int i = c(x, y, z);
					if (!Double.isNaN(top[i])) {
						double f = y + top[i];
						if (clear(x, z, f, f + H, Integer.MIN_VALUE)) add(x, z, f, false, Integer.MIN_VALUE, furniture[i]);
						if (stairLow[i] && clear(x, z, y + 0.5, y + 0.5 + H, y)) add(x, z, y + 0.5, false, y, furniture[i]);
					}
					if (ladder[i] && clear(x, z, y, y + H, Integer.MIN_VALUE)) add(x, z, y, true, Integer.MIN_VALUE, false);
				}
	}

	private List<Integer> col(int x, int z) {
		if (x < X0 || x > X1 || z < Z0 || z > Z1) return List.of();
		return column.get((x - X0) * NZ + (z - Z0));
	}

	/** Passage direct de la position a à la position b (voisines ou même colonne). */
	private boolean link(double[] a, double[] b, boolean jump) {
		int ax = (int) a[0], az = (int) a[1], bx = (int) b[0], bz = (int) b[1];
		double fa = a[2], fb = b[2], dy = fb - fa, up = Math.max(fa, fb);
		int sa = (int) a[4], sb = (int) b[4];
		if (ax == bx && az == bz) {   // échelle : d'un barreau à l'autre, ou du sol à l'échelle
			return (a[3] > 0 || b[3] > 0) && Math.abs(dy) <= CLIMB + E && clear(ax, az, Math.min(fa, fb), up + H, Math.max(sa, sb));
		}
		boolean both = clear(ax, az, up, up + H, sa) && clear(bx, bz, up, up + H, sb);
		if (Math.abs(dy) <= STEP + E) return both;
		if (dy > 0 && a[3] > 0 && dy <= CLIMB + E) return both;    // haut d'échelle
		if (dy < 0 && b[3] > 0 && -dy <= CLIMB + E) return both;
		if (jump && Math.abs(dy) <= JUMP + E) {
			double low = Math.min(fa, fb);
			boolean lowA = fa <= fb;
			return both && clear(lowA ? ax : bx, lowA ? az : bz, low, low + JUMP + H, lowA ? sa : sb);
		}
		return false;
	}

	private boolean[] flood(int start, boolean jump) {
		boolean[] seen = new boolean[pos.size()];
		ArrayDeque<Integer> q = new ArrayDeque<>();
		seen[start] = true;
		q.add(start);
		int[][] d = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {0, 0}};
		while (!q.isEmpty()) {
			int i = q.poll();
			double[] a = pos.get(i);
			for (int[] dd : d) {
				for (int j : col((int) a[0] + dd[0], (int) a[1] + dd[1])) {
					if (seen[j] || j == i) continue;
					double[] b = pos.get(j);
					if (!jump && b[5] > 0) continue;   // à pied : on ne grimpe pas sur les chaises, affûts et lits
					if (Math.abs(b[2] - a[2]) > 3 || !link(a, b, jump)) continue;
					seen[j] = true;
					q.add(j);
				}
			}
		}
		return seen;
	}

	/** Position atteinte près de (x, z) à la hauteur f (± tol), dans un rayon de r colonnes. */
	private boolean near(boolean[] seen, int x, int z, double f, double tol, int r) {
		for (int dx = -r; dx <= r; dx++)
			for (int dz = -r; dz <= r; dz++)
				for (int j : col(x + dx, z + dz)) if (seen[j] && Math.abs(pos.get(j)[2] - f) <= tol + E) return true;
		return false;
	}

	private int find(int x, int z, double f) {
		Integer j = key.get(k(x, z, f));
		return j == null ? -1 : j;
	}

	/** Lieux à atteindre (pieds en y), repère local. */
	private static final Object[][] ROOMS = {
			{"pont principal, avant", 14, 5, -4}, {"pont principal, arrière", -10, 5, 4}, {"gaillard d'avant", 24, 9, -3},
			{"avant du gaillard", 25, 9, 4}, {"vigie de la tourelle", 22, 13, 0}, {"dunette", -19, 10, 5}, {"passerelle (dedans)", -23, 10, -1},
			{"toit de la passerelle", -23, 14, 1}, {"salle des officiers", -20, 5, -2}, {"salle de réunion", -23, 5, 4},
			{"cabine du capitaine", -29, 5, 1}, {"faux-pont, batterie", 6, 1, 0}, {"faux-pont, dortoir", 18, 1, 0},
			{"faux-pont, armurerie", 25, 1, 0}, {"faux-pont, réfectoire", -4, 1, 0}, {"faux-pont, cuisine", -13, 1, 0},
			{"faux-pont, arrière", -22, 1, 0}, {"cale, technique", -5, -3, 0}, {"cale, prison", -16, -3, 0},
			{"cale, vivres", 16, -3, 0}, {"cale, arrière", -25, -3, 0}, {"cale, avant", 6, -3, 0}};

	static void report(ServerLevel level, Frame frame, String what) {
		MarineShipWalk w = new MarineShipWalk(level, frame);
		w.run(what);
	}

	private void run(String what) {
		String tag = "[MARINE-SHIP] " + what + " : passages : ";
		int start = -1;
		for (int[] s : new int[][] {{4, -4}, {-6, -3}, {12, 2}, {0, -5}}) {
			start = find(s[0], s[1], MarineShipShape.DECK + 1);
			if (start >= 0) break;
		}
		if (start < 0) {
			System.out.println(tag + "ÉCHEC, pas de départ sur le pont principal");
			return;
		}
		boolean[] walk = flood(start, false), jump = flood(start, true);
		int nWalk = 0, nJump = 0;
		for (int i = 0; i < pos.size(); i++) {
			if (walk[i]) nWalk++;
			if (jump[i]) nJump++;
		}
		System.out.println(tag + pos.size() + " positions, " + nWalk + " atteintes à pied, " + nJump + " en sautant aussi");
		// détail des colonnes d'échelle (passerelle et tourelle) : positions (pieds, échelle, à pied, en sautant) et blocs
		for (int[] cz : new int[][] {{-26, 2}, {-25, 2}, {20, 0}, {21, 0}}) {
			StringBuilder sb = new StringBuilder(tag + "colonne (" + cz[0] + "," + cz[1] + ") :");
			for (int j : col(cz[0], cz[1])) {
				double[] p = pos.get(j);
				if (p[2] >= 8 && p[2] <= 16) sb.append(" ").append(p[2]).append(p[3] > 0 ? "E" : "").append(walk[j] ? "+" : "").append(jump[j] ? "s" : "");
			}
			sb.append(" | blocs");
			for (int y = 8; y <= 16; y++) sb.append(" ").append(y).append("=").append(name(state[c(cz[0], y, cz[1])]));
			System.out.println(sb);
		}

		// escaliers : chaque marche (demi-marche et dessus) doit laisser 1,8 de place et être atteinte à pied
		int stairs = 0, bad = 0;
		MarineShipModel model = MarineShipModel.get();
		for (int x = X0; x <= X1; x++)
			for (int y = Y0; y <= Y1; y++)
				for (int z = Z0; z <= Z1; z++) {
					BlockState m = model.at(x, y, z);
					if (m == null || !m.is(Blocks.SPRUCE_STAIRS)) continue;
					stairs++;
					int lowJ = find(x, z, y + 0.5), topJ = find(x, z, y + 1);
					List<String> why = new ArrayList<>();
					if (lowJ < 0) why.add("demi-marche gênée par " + blockers(x, z, y + 0.5, y + 0.5 + H, y));
					if (topJ < 0) why.add("dessus gêné par " + blockers(x, z, y + 1, y + 1 + H, Integer.MIN_VALUE));
					if (lowJ >= 0 && !walk[lowJ] || topJ >= 0 && !walk[topJ]) why.add("pas atteinte à pied");
					if (!why.isEmpty()) {
						bad++;
						if (bad <= 40) System.out.println(tag + "marche (" + x + "," + y + "," + z + ") " + why);
					}
				}
		System.out.println(tag + stairs + " marches d'escalier, " + bad + " à problème" + (bad == 0 ? " : OK" : " : ÉCHEC"));

		int roomsOk = 0;
		for (Object[] r : ROOMS) {
			int x = (Integer) r[1], y = (Integer) r[2], z = (Integer) r[3];
			boolean ok = near(walk, x, z, y, 0.6, 1);
			if (ok) roomsOk++;
			else System.out.println(tag + "pièce non atteinte à pied : " + r[0] + " (" + x + "," + y + "," + z + ")"
					+ (near(jump, x, z, y, 0.6, 1) ? " (seulement en sautant)" : ""));
		}
		System.out.println(tag + roomsOk + "/" + ROOMS.length + " pièces atteintes à pied" + (roomsOk == ROOMS.length ? " : OK" : " : ÉCHEC"));

		int chestsOk = 0;
		for (MarineShipModel.Loot l : model.loots()) {
			boolean ok = false;
			for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}})
				for (int j : col(l.x() + d[0], l.z() + d[1])) {
					double f = pos.get(j)[2];
					if (walk[j] && f >= l.y() - 1 - E && f <= l.y() + 1 + E) ok = true;
				}
			if (ok) chestsOk++;
			else System.out.println(tag + "coffre non atteint à pied : " + l);
		}
		System.out.println(tag + chestsOk + "/" + model.loots().size() + " coffres atteints à pied" + (chestsOk == model.loots().size() ? " : OK" : " : ÉCHEC"));

		int crewOk = 0;
		for (MarineShipModel.Crew cr : model.crew()) {
			if (near(walk, (int) Math.floor(cr.x()), (int) Math.floor(cr.z()), cr.y(), 0.6, 0)) crewOk++;
			else System.out.println(tag + "Marine posé hors d'atteinte : " + cr);
		}
		System.out.println(tag + crewOk + "/" + model.crew().size() + " places d'équipage atteintes à pied" + (crewOk == model.crew().size() ? " : OK" : " : ÉCHEC"));

		// zones de plancher (dans la coque, jusqu'au toit de la passerelle) qu'on n'atteint pas à pied
		boolean[] done = new boolean[pos.size()];
		int zones = 0;
		for (int i = 0; i < pos.size(); i++) {
			double[] p = pos.get(i);
			if (walk[i] || done[i] || !inside(p)) continue;
			List<Integer> zone = new ArrayList<>();
			ArrayDeque<Integer> q = new ArrayDeque<>();
			q.add(i);
			done[i] = true;
			while (!q.isEmpty()) {
				int a = q.poll();
				zone.add(a);
				double[] pa = pos.get(a);
				for (int dx = -1; dx <= 1; dx++)
					for (int dz = -1; dz <= 1; dz++)
						for (int j : col((int) pa[0] + dx, (int) pa[1] + dz)) {
							if (done[j] || walk[j] || !inside(pos.get(j)) || Math.abs(pos.get(j)[2] - pa[2]) > 1.01) continue;
							done[j] = true;
							q.add(j);
						}
			}
			if (zone.size() < 3) continue;
			zones++;
			int ax = Integer.MAX_VALUE, bx = Integer.MIN_VALUE, az = Integer.MAX_VALUE, bz = Integer.MIN_VALUE;
			double af = 99, bf = -99;
			Map<String, Integer> under = new TreeMap<>();
			for (int j : zone) {
				double[] p2 = pos.get(j);
				ax = Math.min(ax, (int) p2[0]);
				bx = Math.max(bx, (int) p2[0]);
				az = Math.min(az, (int) p2[1]);
				bz = Math.max(bz, (int) p2[1]);
				af = Math.min(af, p2[2]);
				bf = Math.max(bf, p2[2]);
				int fy = (int) Math.ceil(p2[2] - 1 - E);
				if (in((int) p2[0], fy, (int) p2[1])) under.merge(name(state[c((int) p2[0], fy, (int) p2[1])]), 1, Integer::sum);
			}
			if (zones <= 30) System.out.println(tag + "zone isolée de " + zone.size() + " places, x " + ax + ".." + bx + ", z " + az + ".." + bz
					+ ", pieds " + af + ".." + bf + (near(jump, (int) pos.get(zone.get(0))[0], (int) pos.get(zone.get(0))[1], pos.get(zone.get(0))[2], 0.01, 0)
							? " (en sautant : oui)" : "") + " sur " + under);
		}
		System.out.println(tag + zones + " zones isolées (3 places ou plus)");
	}

	/** Position dans la coque ou sur un pont (pas sur les vergues ni dans les hunes). */
	private static boolean inside(double[] p) {
		int x = (int) p[0], z = (int) p[1];
		int y = (int) Math.floor(p[2] + E);
		return p[2] <= 14.5 && p[2] >= MarineShipShape.HOLD && MarineShipShape.inPlan(x, Math.min(y, MarineShipShape.top(x)), z);
	}
}
