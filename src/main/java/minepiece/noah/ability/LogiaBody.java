package minepiece.noah.ability;

import java.util.ArrayList;
import java.util.List;

import minepiece.noah.data.ModAttachments;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Corps élémentaire des Logia Mera Mera no Mi (feu), Goro Goro no Mi (foudre) et Moku Moku no Mi (fumée), même
 * mécanisme que le trou du Mochi (MochiAbilities.hole) et la brisure du Hie : là où un coup ou un projectile traverse le
 * corps — tête, torse, bras ou jambe —, la partie touchée s'ouvre et devient l'élément (flammes d'Ace, éclairs bleu-blanc
 * d'Enel, fumée blanche de Smoker), puis le corps se reforme. Les ouvertures sont synchronisées à tous
 * (ModAttachments.LOGIA_BODY) ; rendu : client/logia/LogiaBodyLayer (fumée : client/logia/SmokeBody).
 */
public final class LogiaBody {
	/** Élément de l'ouverture. */
	public static final int FIRE = 0, LIGHTNING = 1, SMOKE = 2;
	/** Durée d'une ouverture (s'ouvre, reste ouverte, se reforme), en ticks. */
	public static final int TICKS = 18;
	/** Fumée : plus longue, elle se dissipe puis revient lentement se reformer. */
	public static final int SMOKE_TICKS = 30;
	/** Ouvertures en même temps au plus. */
	public static final int MAX_OPEN = 6;
	/** Parties du corps (mêmes numéros que le Mochi et le Hie). */
	public static final int PART_HEAD = 0, PART_BODY = 1, PART_RIGHT_ARM = 2, PART_LEFT_ARM = 3, PART_RIGHT_LEG = 4, PART_LEFT_LEG = 5;
	/** Par partie : demi-largeur, demi-hauteur de la face avant, rayon maximal, écart maximal horizontal et vertical. */
	private static final float[][] PARTS = {
			{4, 4, 2.4F, 2.2F, 1.7F},
			{4, 6, 2.6F, 2.2F, 3.7F},
			{2, 6, 1.45F, 0, 4.0F},
			{2, 6, 1.45F, 0, 4.0F},
			{2, 6, 1.5F, 0, 4.0F},
			{2, 6, 1.5F, 0, 4.0F}};

	private LogiaBody() {}

	/** Durée d'une ouverture de cet élément, en ticks. */
	public static int ticks(int element) {
		return element == SMOKE ? SMOKE_TICKS : TICKS;
	}

	public static float maxR(int part) {
		return PARTS[Mth.clamp(part, 0, PARTS.length - 1)][2];
	}

	/**
	 * Un coup traverse le corps en "at" (direction "dir") : ouvre la partie touchée dans l'élément donné. Une rafale au même
	 * endroit garde la même ouverture sans la refaire depuis zéro. Renvoie vrai si c'est une nouvelle ouverture.
	 */
	public static boolean open(ServerPlayer p, Vec3 at, Vec3 dir, int element) {
		if (!(p.level() instanceof ServerLevel level)) {
			return false;
		}
		long now = level.getGameTime();
		double scale = Math.max(0.1, p.getScale());
		double yaw = Math.toRadians(p.yBodyRot);
		Vec3 fwd = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
		Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
		Vec3 rel = at.subtract(p.position());
		// point touché dans le repère du modèle (pixels) : bx de la droite du joueur (-) vers sa gauche (+), by depuis les pieds
		float bx = (float) (-16.0 * rel.dot(right) / scale), by = (float) (16.0 * rel.y / scale);
		int part;
		float dy;
		if (by >= 24.0F) {
			part = PART_HEAD;
			dy = 28.0F - by;
		} else if (by >= 12.0F) {
			part = bx < -4.2F ? PART_RIGHT_ARM : bx > 4.2F ? PART_LEFT_ARM : PART_BODY;
			dy = 18.0F - by;
		} else {
			part = bx < 0 ? PART_RIGHT_LEG : PART_LEFT_LEG;
			dy = 6.0F - by;
		}
		float[] pp = PARTS[part];
		float dx = Mth.clamp(bx, -pp[3], pp[3]);
		dy = Mth.clamp(dy, -pp[4], pp[4]);
		float r = Math.min(pp[2], Math.min(pp[0] - Math.abs(dx) - 0.5F, pp[1] - Math.abs(dy) - 0.45F));
		boolean back = dir.dot(fwd) < 0;   // coup reçu de face : l'élément jaillit dans le dos
		List<Long> open = new ArrayList<>();
		List<Long> cur = p.getAttached(ModAttachments.LOGIA_BODY);
		boolean fresh = true;
		if (cur != null) {
			for (long h : cur) {
				long age = now - time(h);
				if (age < 0 || age >= ticks(element(h))) {
					continue;
				}
				float ex = x(h) - dx, ey = y(h) - dy, rr = r(h) + r;
				if (fresh && part(h) == part && ex * ex + ey * ey < rr * rr) {
					fresh = false;
					h = pack(age < 3 ? time(h) : now - 3, part, x(h), y(h), r(h), element(h), back(h));
				}
				open.add(h);
			}
		}
		if (fresh) {
			open.add(pack(now, part, dx, dy, r, element, back));
			while (open.size() > MAX_OPEN) {
				open.remove(0);
			}
		}
		p.setAttached(ModAttachments.LOGIA_BODY, List.copyOf(open));
		return fresh;
	}

	/**
	 * Une ouverture codée sur un long : temps de jeu (39 bits), sens du coup (1 bit), écart au centre de la face avant (x
	 * vers la gauche du joueur, y vers le bas, quarts de pixel), rayon (huitièmes de pixel), partie (3 bits), élément (2 bits).
	 */
	public static long pack(long time, int part, float x, float y, float r, int element, boolean back) {
		long xq = Mth.clamp(Math.round((x + 8.0F) * 4.0F), 0, 127), yq = Mth.clamp(Math.round((y + 16.0F) * 4.0F), 0, 127);
		long rq = Mth.clamp(Math.round(r * 8.0F), 0, 31), pq = Mth.clamp(part, 0, 7);
		return (time & ((1L << 39) - 1)) | (back ? 1L : 0L) << 39 | xq << 40 | yq << 47 | rq << 54 | pq << 59 | (long) (element & 3) << 62;
	}

	public static long time(long h) {
		return h & ((1L << 39) - 1);
	}

	public static float x(long h) {
		return (h >>> 40 & 127) / 4.0F - 8.0F;
	}

	public static float y(long h) {
		return (h >>> 47 & 127) / 4.0F - 16.0F;
	}

	public static float r(long h) {
		return (h >>> 54 & 31) / 8.0F;
	}

	public static int part(long h) {
		return (int) (h >>> 59 & 7);
	}

	public static boolean back(long h) {
		return (h >>> 39 & 1) != 0;
	}

	public static int element(long h) {
		return (int) (h >>> 62 & 3);
	}
}
