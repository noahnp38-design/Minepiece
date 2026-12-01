package minepiece.noah.ability.supa;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.world.phys.Vec3;

/**
 * Formes des coupes du Supa Supa no Mi, calculées de la même façon par le serveur (dégâts, blocs tranchés) et par les
 * clients (dessin, client/supa/SupaFx) à partir de la même graine.
 */
public final class SupaShapes {
	/** Sparkling Daisy : nombre de coupes en éventail. */
	public static final int DAISY_LINES = 9;

	private SupaShapes() {}

	/** Nombre pseudo-aléatoire stable dans [0, 1[ pour (graine, k). */
	public static double hash(int seed, int k) {
		long h = seed * 0x9E3779B97F4A7C15L + k * 0xC2B2AE3D27D4EB4FL;
		h ^= h >>> 29;
		h *= 0xBF58476D1CE4E5B9L;
		h ^= h >>> 32;
		return (h >>> 11) * 0x1.0p-53;
	}

	/**
	 * Sparkling Daisy : coupes rectilignes qui partent des mains en éventail (de -60° à +60° autour du regard, un peu en
	 * hauteur et en plongée), sur toute la portée. Chaque élément : {départ, arrivée}.
	 * @param chest point de départ (poitrine du lanceur)
	 * @param dir   direction horizontale du regard (normalisée)
	 */
	public static List<Vec3[]> daisy(Vec3 chest, Vec3 dir, double range, int seed) {
		List<Vec3[]> out = new ArrayList<>();
		double baseYaw = Math.atan2(dir.z, dir.x);
		for (int i = 0; i < DAISY_LINES; i++) {
			double k = i / (double) (DAISY_LINES - 1) * 2.0 - 1.0;   // -1 .. 1
			double yaw = baseYaw + Math.toRadians(k * 60.0 + (hash(seed, i) - 0.5) * 7.0);
			double pitch = Math.toRadians((i % 2 == 0 ? 10.0 : -6.0) + (hash(seed, i + 40) - 0.5) * 14.0);
			Vec3 d = new Vec3(Math.cos(yaw) * Math.cos(pitch), Math.sin(pitch), Math.sin(yaw) * Math.cos(pitch));
			Vec3 a = chest.add(d.scale(0.8));
			double len = range * (0.82 + 0.18 * hash(seed, i + 80));
			out.add(new Vec3[] {a, a.add(d.scale(len))});
		}
		return out;
	}

	/**
	 * Atomic Spar : coupes dans la zone devant le lanceur (profondeur 1,5 -> depth, largeur width, hauteur 6,5) : un grand X
	 * et un quadrillage dans trois plans successifs, plus des coupes dans la profondeur. Chaque élément : {départ, arrivée}.
	 * @param feet pieds du lanceur
	 */
	public static List<Vec3[]> spar(Vec3 feet, Vec3 dir, double depth, double width, int seed) {
		List<Vec3[]> out = new ArrayList<>();
		Vec3 right = new Vec3(-dir.z, 0, dir.x);
		double hw = width / 2.0, y0 = -0.4, y1 = 6.1;
		double[] planes = {2.5, 1.5 + (depth - 1.5) * 0.55, depth};
		for (int p = 0; p < planes.length; p++) {
			Vec3 c = feet.add(dir.scale(planes[p]));
			double j = (hash(seed, p) - 0.5) * 0.6;
			// le X : du haut des épaules vers le bas, comme le geste
			out.add(new Vec3[] {c.add(right.scale(-hw)).add(0, y1, 0), c.add(right.scale(hw)).add(0, y0 + j, 0)});
			out.add(new Vec3[] {c.add(right.scale(hw)).add(0, y1, 0), c.add(right.scale(-hw)).add(0, y0 - j, 0)});
			// quadrillage
			for (int g = 1; g <= 2; g++) {
				double h = y0 + (y1 - y0) * g / 3.0 + (hash(seed, p * 10 + g) - 0.5) * 0.8;
				out.add(new Vec3[] {c.add(right.scale(-hw)).add(0, h, 0), c.add(right.scale(hw)).add(0, h + j, 0)});
				double s = -hw + width * g / 3.0 + (hash(seed, p * 10 + g + 5) - 0.5) * 0.8;
				out.add(new Vec3[] {c.add(right.scale(s)).add(0, y1, 0), c.add(right.scale(s - j)).add(0, y0, 0)});
			}
		}
		// coupes dans la profondeur (la zone est découpée en dés)
		for (int g = 0; g < 4; g++) {
			double s = -hw + width * (g + 0.5) / 4.0;
			double h = y0 + (y1 - y0) * (0.2 + 0.6 * hash(seed, 60 + g));
			out.add(new Vec3[] {feet.add(dir.scale(1.5)).add(right.scale(s)).add(0, h, 0), feet.add(dir.scale(depth)).add(right.scale(s)).add(0, h, 0)});
		}
		return out;
	}
}
