package minepiece.noah.ability.ope;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import minepiece.noah.MinePiece;
import minepiece.noah.clash.ClashTerrain;
import minepiece.noah.network.OpeSlicePayload;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Découpe de l'Ope Ope no Mi (clic gauche maintenu avec une épée, dans sa ROOM) : la géométrie commune au client (aperçu du
 * tracé) et au serveur (OpeAbilities.slice).
 * <p>
 * Pendant que le clic est maintenu, on note la direction du regard à chaque tick : c'est le tracé. Au relâchement, la coupe
 * est la surface balayée par des rayons partis de l'œil dans ces directions, jusqu'à la paroi de la ROOM. Tout ce que ces
 * rayons traversent est coupé (arbres, murs, créatures) ; le sol (tag minepiece:ope_ground) n'est entaillé que sur
 * GROUND_DEPTH blocs, puis le rayon s'arrête ; un bloc incassable l'arrête aussi.
 */
public final class OpeSlice {
	/** Terrain naturel (terre, herbe, pierre, sable...) : entaillé sur GROUND_DEPTH blocs seulement. */
	public static final TagKey<Block> GROUND = TagKey.create(Registries.BLOCK, MinePiece.id("ope_ground"));
	/** Profondeur de l'entaille dans le sol, par rayon. */
	public static final int GROUND_DEPTH = 2;
	/** Directions notées au plus (une par tick). */
	public static final int MAX_SAMPLES = OpeSlicePayload.MAX;
	/** Tracé le plus long (2,5 s) : la coupe part alors toute seule. */
	public static final int MAX_TRACE_TICKS = 50;
	/** Ticks entre deux coupes. */
	public static final int COOLDOWN = 40;
	/** En dessous de cet angle balayé, c'est un simple clic : pas de coupe. */
	public static final double MIN_SWEEP = Math.toRadians(5.0);
	/** Écart maximal entre deux rayons au bout de la coupe (en blocs) : rien ne passe entre eux. */
	public static final double SPACING = 0.35;
	public static final int MAX_RAYS = 1600;
	public static final int MAX_BLOCKS = 1000;

	private OpeSlice() {}

	/** Angle (radians) entre deux directions unitaires. */
	public static double angle(Vec3 a, Vec3 b) {
		return Math.acos(Mth.clamp(a.dot(b), -1.0, 1.0));
	}

	/** Angle total parcouru par le tracé. */
	public static double sweep(List<Vec3> dirs) {
		double t = 0.0;
		for (int i = 1; i < dirs.size(); i++) {
			t += angle(dirs.get(i - 1), dirs.get(i));
		}
		return t;
	}

	/** Directions valides (finies, non nulles), remises à la longueur 1 ; MAX_SAMPLES au plus. */
	public static List<Vec3> clean(List<Vec3> raw) {
		List<Vec3> out = new ArrayList<>();
		for (Vec3 d : raw) {
			if (out.size() >= MAX_SAMPLES) {
				break;
			}
			if (Double.isFinite(d.x) && Double.isFinite(d.y) && Double.isFinite(d.z) && d.lengthSqr() > 1.0E-6) {
				out.add(d.normalize());
			}
		}
		return out;
	}

	/** Rayons serrés le long du tracé : entre deux directions voisines, un pas de step radians au plus (sur la sphère). */
	public static List<Vec3> densify(List<Vec3> dirs, double step, int max) {
		List<Vec3> out = new ArrayList<>();
		if (dirs.isEmpty()) {
			return out;
		}
		out.add(dirs.get(0));
		for (int i = 1; i < dirs.size() && out.size() < max; i++) {
			Vec3 a = dirs.get(i - 1), b = dirs.get(i);
			double ang = angle(a, b);
			int n = Math.max(1, (int) Math.ceil(ang / step));
			for (int k = 1; k <= n && out.size() < max; k++) {
				out.add(slerp(a, b, ang, k / (double) n));
			}
		}
		return out;
	}

	private static Vec3 slerp(Vec3 a, Vec3 b, double ang, double t) {
		double s = Math.sin(ang);
		if (ang < 1.0E-4 || s < 1.0E-3) {
			return t < 0.5 ? a : b;
		}
		return a.scale(Math.sin((1.0 - t) * ang) / s).add(b.scale(Math.sin(t * ang) / s)).normalize();
	}

	/** Distance, depuis eye dans la direction dir, jusqu'à la paroi de la ROOM s (0 si on est dehors). */
	public static double exit(OpeState s, Vec3 eye, Vec3 dir, long now) {
		double r = s.radiusAt(now);
		Vec3 oc = eye.subtract(s.center());
		double b = oc.dot(dir);
		double c = oc.lengthSqr() - r * r;
		double disc = b * b - c;
		return disc < 0 ? 0.0 : Math.max(0.0, -b + Math.sqrt(disc));
	}

	/** Bloc que la coupe ne traverse pas (bedrock, obsidienne, portails...). */
	public static boolean stops(Level level, BlockPos pos, BlockState st) {
		return st.getDestroySpeed(level, pos) < 0.0F || st.is(ClashTerrain.INDESTRUCTIBLE) || st.is(BlockTags.WITHER_IMMUNE);
	}

	/**
	 * Suit un rayon depuis eye dans la direction dir (unitaire) jusqu'à maxDist, bloc par bloc : chaque bloc coupé est donné à
	 * cut. Renvoie la distance où la coupe s'arrête : bloc incassable, sol entaillé sur GROUND_DEPTH blocs, zone non chargée,
	 * ou maxDist (paroi de la ROOM). L'air et les liquides sont traversés sans être coupés.
	 */
	public static double march(Level level, Vec3 eye, Vec3 dir, double maxDist, Consumer<BlockPos> cut) {
		int x = Mth.floor(eye.x), y = Mth.floor(eye.y), z = Mth.floor(eye.z);
		int sx = dir.x > 0 ? 1 : dir.x < 0 ? -1 : 0;
		int sy = dir.y > 0 ? 1 : dir.y < 0 ? -1 : 0;
		int sz = dir.z > 0 ? 1 : dir.z < 0 ? -1 : 0;
		double dx = sx != 0 ? Math.abs(1.0 / dir.x) : Double.MAX_VALUE;
		double dy = sy != 0 ? Math.abs(1.0 / dir.y) : Double.MAX_VALUE;
		double dz = sz != 0 ? Math.abs(1.0 / dir.z) : Double.MAX_VALUE;
		double tx = sx > 0 ? (x + 1 - eye.x) * dx : sx < 0 ? (eye.x - x) * dx : Double.MAX_VALUE;
		double ty = sy > 0 ? (y + 1 - eye.y) * dy : sy < 0 ? (eye.y - y) * dy : Double.MAX_VALUE;
		double tz = sz > 0 ? (z + 1 - eye.z) * dz : sz < 0 ? (eye.z - z) * dz : Double.MAX_VALUE;
		double t = 0.0;
		int ground = 0;
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int guard = 0; guard < 512 && t <= maxDist; guard++) {
			m.set(x, y, z);
			if (!level.isLoaded(m)) {
				return t;
			}
			BlockState st = level.getBlockState(m);
			if (!st.isAir() && !st.liquid()) {
				if (stops(level, m, st)) {
					return t;
				}
				if (st.is(GROUND) && ++ground > GROUND_DEPTH) {
					return t;
				}
				cut.accept(m.immutable());
			}
			if (tx < ty && tx < tz) {
				t = tx;
				tx += dx;
				x += sx;
			} else if (ty < tz) {
				t = ty;
				ty += dy;
				y += sy;
			} else {
				t = tz;
				tz += dz;
				z += sz;
			}
		}
		return Math.min(t, maxDist);
	}
}
