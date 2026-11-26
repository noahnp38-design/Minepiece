package minepiece.noah.clash;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.crew.Crew;
import minepiece.noah.crew.CrewManager;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;

/**
 * Détection des clashs (serveur) : balayage CONTINU entre la position du tick précédent et la position actuelle des deux
 * attaques (sphères en mouvement), pour ne jamais rater un croisement même à grande vitesse. Ne charge aucun chunk et ne
 * parcourt que les attaques enregistrées (quelques-unes au plus) : coût négligeable.
 */
public final class ClashCollisionDetector {
	private ClashCollisionDetector() {}

	/** Résultat d'une détection : les deux attaques et le point de contact. */
	public record Hit(ClashAttack a, ClashAttack b, Vec3 contact, Vec3 posA, Vec3 posB) {}

	/**
	 * @param attacks attaques libres (pas en clash), dans l'ordre d'enregistrement
	 * @param previous position de chaque attaque au tick précédent (absente = première apparition)
	 * @param busyOwners lanceurs déjà en clash
	 */
	public static List<Hit> detect(List<ClashAttack> attacks, Map<ClashAttack, Vec3> previous, java.util.Set<UUID> busyOwners) {
		List<Hit> hits = new ArrayList<>();
		java.util.Set<ClashAttack> used = new java.util.HashSet<>();
		java.util.Set<UUID> owners = new java.util.HashSet<>(busyOwners);
		ClashConfig cfg = ClashConfig.get();
		for (int i = 0; i < attacks.size(); i++) {
			ClashAttack a = attacks.get(i);
			if (used.contains(a) || owners.contains(a.ownerId()) || !a.isClashable()) {
				continue;
			}
			for (int j = i + 1; j < attacks.size(); j++) {
				ClashAttack b = attacks.get(j);
				if (used.contains(b) || owners.contains(b.ownerId()) || !b.isClashable()) {
					continue;
				}
				if (a.level() != b.level() || a.ownerId().equals(b.ownerId())) {
					continue;
				}
				if (!ClashRegistry.compatible(a.profile(), b.profile())) {
					continue;
				}
				Vec3 a1 = a.position(), b1 = b.position();
				Vec3 a0 = previous.getOrDefault(a, a1), b0 = previous.getOrDefault(b, b1);
				double r = a.radius() + b.radius() + cfg.contactMargin;
				// pré-filtre grossier : trop loin pour se toucher pendant ce tick
				double reach = r + a0.distanceTo(a1) + b0.distanceTo(b1);
				if (a1.distanceToSqr(b1) > reach * reach && a0.distanceToSqr(b0) > reach * reach) {
					continue;
				}
				double t = sweep(a0, a1, b0, b1, r);
				if (t < 0) {
					continue;
				}
				LivingEntity oa = a.owner(), ob = b.owner();
				if (oa == null || ob == null || !oa.isAlive() || !ob.isAlive() || oa.isSpectator() || ob.isSpectator()) {
					continue;   // les deux lanceurs doivent être là (déconnexion, mort, spectateur : pas de clash)
				}
				if (!cfg.friendlyFire && allies(oa, ob)) {
					continue;
				}
				Vec3 pa = a0.add(a1.subtract(a0).scale(t));
				Vec3 pb = b0.add(b1.subtract(b0).scale(t));
				double ra = a.radius(), rb = b.radius();
				Vec3 contact = pa.add(pb.subtract(pa).scale(ra / Math.max(1.0E-3, ra + rb)));
				hits.add(new Hit(a, b, contact, pa, pb));
				used.add(a);
				used.add(b);
				owners.add(a.ownerId());
				owners.add(b.ownerId());
				break;
			}
		}
		return hits;
	}

	/**
	 * Instant (0..1) du premier contact entre deux sphères qui se déplacent en ligne droite pendant le tick
	 * (a0→a1, b0→b1), somme des rayons r. -1 si elles ne se touchent pas.
	 */
	static double sweep(Vec3 a0, Vec3 a1, Vec3 b0, Vec3 b1, double r) {
		Vec3 d0 = a0.subtract(b0);
		Vec3 v = a1.subtract(a0).subtract(b1.subtract(b0));
		double c = d0.lengthSqr() - r * r;
		if (c <= 0) {
			return 0.0;   // déjà au contact au début du tick
		}
		double aa = v.lengthSqr();
		if (aa < 1.0E-9) {
			return -1.0;
		}
		double bb = 2.0 * d0.dot(v);
		double disc = bb * bb - 4.0 * aa * c;
		if (disc < 0) {
			return -1.0;
		}
		double t = (-bb - Math.sqrt(disc)) / (2.0 * aa);
		return t >= 0.0 && t <= 1.0 ? t : -1.0;
	}

	/** Alliés : même équipage, ou même équipe vanilla sans tir allié. */
	public static boolean allies(LivingEntity a, LivingEntity b) {
		if (a instanceof Player && b instanceof Player) {
			Crew ca = CrewManager.crewOf(a.getUUID());
			if (ca != null && ca.isMember(b.getUUID())) {
				return true;
			}
		}
		PlayerTeam ta = a.getTeam();
		return ta != null && ta == b.getTeam() && !ta.isAllowFriendlyFire();
	}
}
