package minepiece.noah.client.haki;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import minepiece.noah.network.HakiBoltPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;

/**
 * Dessin des éclairs du Haki des Rois, côté client, à la réception d'un HakiBoltPayload : comme la vraie foudre, le
 * tracé est cassé en plein de petits zigzags (subdivision : chaque moitié est déviée à son tour, de moins en moins),
 * il se ramifie, les ramifications se divisent, et de courtes étincelles partent des coudes. Chaque tronçon est une
 * particule-ruban face à la caméra (HakiStreakParticle) : tronc et ramifications noirs bordés de rouge vif, étincelles à
 * cœur clair. Le tracé sort d'une graine envoyée par le serveur : tous les joueurs voient le même éclair.
 */
public final class HakiLightning {
	/** En dessous de cette largeur (blocs), l'éclair est une étincelle : cœur clair au lieu du cœur noir. */
	private static final double SPARK_WIDTH = 0.05;

	private HakiLightning() {}

	static void spawn(Minecraft mc, HakiBoltPayload p) {
		ClientLevel level = mc.level;
		if (level == null || mc.player == null) {
			return;
		}
		Random r = new Random(p.seed());
		Vec3 from = new Vec3(p.x(), p.y(), p.z());
		Vec3 axis = new Vec3(p.dx(), p.dy(), p.dz());
		Vec3 to = from.add(axis);
		double len = axis.length();
		if (len < 0.2) {
			return;
		}
		double width = p.width();
		int life = p.life();
		// tronc : tronçons d'un demi-bloc à un bloc environ ; les éclats très fins (étincelles d'impact) ont le cœur clair
		List<Vec3> trunk = path(r, from, to, clamp(len / 22.0, 0.42, 1.25), 0.20);
		draw(mc, level, r, trunk, width, life, width < SPARK_WIDTH);
		// ramifications : elles partent du tronc en s'écartant, et se divisent une fois sur deux
		for (int f = 0; f < p.forks() && trunk.size() > 2; f++) {
			Vec3 start = trunk.get(1 + r.nextInt(trunk.size() - 2));
			Vec3 rest = to.subtract(start);
			double restLen = rest.length();
			if (restLen < 0.8) {
				continue;
			}
			Vec3 dir = deviate(r, rest.scale(1.0 / restLen), 0.35 + r.nextDouble() * 0.55);
			double fl = Math.min(8.0, restLen * (0.30 + r.nextDouble() * 0.35));
			List<Vec3> fork = path(r, start, start.add(dir.scale(fl)), clamp(fl / 10.0, 0.32, 0.9), 0.24);
			draw(mc, level, r, fork, width * 0.6, Math.max(2, life - 1), false);
			if (fl > 1.6 && r.nextBoolean()) {
				Vec3 s2 = fork.get(fork.size() / 2);
				double sl = fl * (0.35 + r.nextDouble() * 0.25);
				draw(mc, level, r, path(r, s2, s2.add(deviate(r, dir, 0.5 + r.nextDouble() * 0.5).scale(sl)), clamp(sl / 6.0, 0.28, 0.7), 0.26),
						width * 0.4, Math.max(2, life - 1), true);
			}
		}
		// étincelles : courts éclats clairs qui partent des coudes
		int twigs = Math.min(10, trunk.size() / 3);
		for (int t = 0; t < twigs; t++) {
			int i = 1 + r.nextInt(trunk.size() - 1);
			Vec3 at = trunk.get(i);
			Vec3 along = at.subtract(trunk.get(i - 1));
			if (along.lengthSqr() < 1.0E-6) {
				continue;
			}
			double tl = (0.3 + r.nextDouble() * 0.7) * Math.min(1.6, 0.5 + width * 6.0);
			Vec3 end = at.add(deviate(r, along.normalize(), 0.6 + r.nextDouble() * 0.9).scale(tl));
			draw(mc, level, r, path(r, at, end, tl * 0.55, 0.30), width * 0.38, Math.max(2, life - 1), true);
		}
	}

	private static double clamp(double v, double min, double max) {
		return Math.max(min, Math.min(max, v));
	}

	/** Tracé brisé de a à b : chaque tronçon plus long que maxSeg est coupé en deux, son milieu dévié sur le côté. */
	private static List<Vec3> path(Random r, Vec3 a, Vec3 b, double maxSeg, double rough) {
		List<Vec3> pts = new ArrayList<>();
		pts.add(a);
		split(r, a, b, maxSeg, rough, pts, 0);
		return pts;
	}

	private static void split(Random r, Vec3 a, Vec3 b, double maxSeg, double rough, List<Vec3> out, int depth) {
		double len = a.distanceTo(b);
		if (len <= maxSeg || depth >= 6) {
			out.add(b);
			return;
		}
		Vec3 dir = b.subtract(a).scale(1.0 / len);
		Vec3 mid = a.add(b).scale(0.5).add(deviate(r, dir, Math.PI / 2).scale(len * rough * (0.35 + 0.65 * r.nextDouble())));
		split(r, a, mid, maxSeg, rough, out, depth + 1);
		split(r, mid, b, maxSeg, rough, out, depth + 1);
	}

	private static void draw(Minecraft mc, ClientLevel level, Random r, List<Vec3> pts, double width, int life, boolean bright) {
		for (int i = 1; i < pts.size(); i++) {
			HakiStreakParticle.add(mc, level, pts.get(i - 1), pts.get(i), width * (0.85 + r.nextDouble() * 0.3), life, bright);
		}
	}

	/** Direction écartée de "dir" d'un angle donné (radians), autour d'un axe au hasard. */
	private static Vec3 deviate(Random r, Vec3 dir, double angle) {
		Vec3 a = dir.cross(new Vec3(0, 1, 0));
		if (a.lengthSqr() < 1.0E-4) {
			a = new Vec3(1, 0, 0);
		}
		a = a.normalize();
		Vec3 b = a.cross(dir).normalize();
		double t = r.nextDouble() * Math.PI * 2;
		Vec3 perp = a.scale(Math.cos(t)).add(b.scale(Math.sin(t)));
		return dir.scale(Math.cos(angle)).add(perp.scale(Math.sin(angle)));
	}
}
