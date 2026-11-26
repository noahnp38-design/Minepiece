package minepiece.noah.clash;

import java.util.UUID;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Un clash en cours entre deux attaques (côté A = indice 0, côté B = indice 1). État unique, calculé par le serveur :
 * COLLISION → CLASH_QTE → RESOLUTION → FINISHED (ou CANCELLED). Une session ne se résout qu'UNE fois (drapeau resolved).
 */
public final class ClashSession {
	private static int nextId = 1;

	final int id;
	final ServerLevel level;
	final ClashAttack[] attacks = new ClashAttack[2];
	final UUID[] owners = new UUID[2];
	/** Identifiants réseau des lanceurs (pour les animations côté client), -1 si inconnus. */
	final int[] ownerNetIds = {-1, -1};
	ClashState state = ClashState.COLLISION;
	long stateStart;
	/** Point de contact initial, axe A → B (normalisé) et deux axes perpendiculaires. */
	final Vec3 contact0;
	final Vec3 axis;
	final Vec3 perpU;
	final Vec3 perpV;
	/** Point de contact actuel (bouge avec la barre et oscille). */
	Vec3 contact;
	/** Centre et échelle visuelle actuels de chaque sphère. */
	final Vec3[] centers = new Vec3[2];
	final double[] scales = {1.0, 1.0};
	/** Rayon de base de chaque attaque au moment du contact. */
	final double[] radii = new double[2];
	/** Position de chaque attaque au contact (point de départ de la fusion). */
	final Vec3[] startCenters = new Vec3[2];
	/** Rayon actuel de la sphère fusionnée (blocs). */
	double fusedR;
	ClashQTEHandler qte;
	/** -1 : pas encore de vainqueur ; 0 / 1 : côté gagnant ; 2 : égalité. */
	int result = -1;
	/** Victoire par forfait (adversaire parti, mort...) : pas de bonus. */
	boolean forfeit;
	boolean resolved;
	/** Énergie des attaques tierces absorbées par la confrontation (renforce l'explosion / le bonus). */
	double extraEnergy;
	/** Effets persistants (noyau d énergie...). */
	final ClashVFXController.SessionFx fx = new ClashVFXController.SessionFx();
	/** Dernière balance envoyée aux clients (pour n'envoyer que les changements). */
	double sentBalance = Double.NaN;

	ClashSession(ClashCollisionDetector.Hit hit, long now) {
		this.id = nextId++;
		this.level = hit.a().level();
		this.attacks[0] = hit.a();
		this.attacks[1] = hit.b();
		this.stateStart = now;
		this.contact0 = hit.contact();
		this.contact = hit.contact();
		Vec3 ab = hit.posB().subtract(hit.posA());
		if (ab.lengthSqr() < 1.0E-6) {
			ab = hit.a().direction().lengthSqr() > 1.0E-6 ? hit.a().direction() : new Vec3(1, 0, 0);
		}
		this.axis = ab.normalize();
		Vec3 up = Math.abs(axis.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
		this.perpU = axis.cross(up).normalize();
		this.perpV = axis.cross(perpU).normalize();
		for (int i = 0; i < 2; i++) {
			owners[i] = attacks[i].ownerId();
			radii[i] = Math.max(0.3, attacks[i].visualRadius());
			LivingEntity o = attacks[i].owner();
			ownerNetIds[i] = o == null ? -1 : o.getId();
		}
		centers[0] = hit.posA();
		centers[1] = hit.posB();
		startCenters[0] = hit.posA();
		startCenters[1] = hit.posB();
		fusedR = fusedBase();
	}

	public int id() {
		return id;
	}

	public ClashState state() {
		return state;
	}

	boolean involves(UUID owner) {
		return owner.equals(owners[0]) || owner.equals(owners[1]);
	}

	int sideOf(UUID owner) {
		return owner.equals(owners[0]) ? 0 : owner.equals(owners[1]) ? 1 : -1;
	}

	boolean active() {
		return state != ClashState.FINISHED && state != ClashState.CANCELLED;
	}

	double balance() {
		return qte == null ? 0.0 : qte.balance;
	}

	void setState(ClashState s, long now) {
		state = s;
		stateStart = now;
	}

	/** Intensité visuelle : monte avec le temps de QTE et l'écart de la barre (0..1,5). */
	double intensity(long now) {
		if (state == ClashState.COLLISION) {
			return 0.6;
		}
		if (qte == null) {
			return 1.0;
		}
		double t = Math.max(0.0, Math.min(1.0, (now - qte.start) / (double) (qte.end - qte.start)));
		return 0.55 + 0.55 * t + 0.4 * Math.abs(qte.balance);
	}

	/** Rayon de la sphère fusionnée au moment de la fusion (avant la surcharge). */
	double fusedBase() {
		double big = Math.max(radii[0], radii[1]), small = Math.min(radii[0], radii[1]);
		return Math.min(12.0, big * 0.85 + small * 0.45);
	}

	/**
	 * Avancement de la surcharge (0 → 1) : monte pendant le QTE, la sphère fusionnée grossit et devient instable.
	 */
	double overcharge(long now) {
		if (qte == null) {
			return 0.0;
		}
		return Math.max(0.0, Math.min(1.0, (now - qte.start) / (double) (qte.end - qte.start)));
	}

	/**
	 * Les deux attaques FUSIONNENT en une seule sphère en surcharge : pendant l'impact elles convergent vers le point de
	 * contact et s'interpénètrent, puis elles partagent le même centre. Leurs modèles (orage bleu du Raigo, soleil de feu
	 * de l'Entei) pulsent en opposition de phase : leurs surfaces se traversent en permanence et forment une sphère
	 * mélangée. Le côté qui domine le QTE a la sphère la plus grosse : sa couleur recouvre l'autre. La sphère grossit avec
	 * la surcharge, tremble et se déplace un peu vers le côté qui perd.
	 */
	void layout(long now, double extraShake) {
		double b = balance();
		double inten = intensity(now);
		double over = overcharge(now);
		double merge = 1.0;
		if (state == ClashState.COLLISION) {
			double k = Math.min(1.0, (now - stateStart) / Math.max(1.0, ClashConfig.get().impactTicks * 0.6));
			merge = k * k * (3 - 2 * k);
		}
		double base = fusedBase();
		double pulse = 1.0 + (0.04 + 0.06 * over) * Math.sin(now * (0.7 + 0.8 * over));
		fusedR = base * (1.0 + 0.35 * over) * pulse;
		double osc = (0.05 + 0.08 * inten) * Math.max(1.0, fusedR * 0.2);
		double ph = now * 0.9;
		Vec3 wobble = perpU.scale(Math.sin(ph) * osc).add(perpV.scale(Math.cos(ph * 1.37) * osc * 0.8));
		Vec3 fused = contact0.add(axis.scale(b * fusedR * 0.3)).add(wobble);
		net.minecraft.util.RandomSource r = level.getRandom();
		double jit = (0.04 + 0.06 * inten + extraShake) * Math.max(1.0, fusedR * 0.25);
		fused = fused.add((r.nextDouble() - 0.5) * jit, (r.nextDouble() - 0.5) * jit, (r.nextDouble() - 0.5) * jit);
		contact = fused;
		for (int i = 0; i < 2; i++) {
			double sign = i == 0 ? b : -b;
			// opposition de phase : les deux surfaces se traversent ; la domination fait gagner de la taille
			double anti = 0.07 * Math.sin(now * 1.15 + i * Math.PI);
			double target = fusedR * (0.9 + 0.16 * sign + anti);
			double fusedScale = target / radii[i];
			scales[i] = 1.0 + (fusedScale - 1.0) * merge;
			centers[i] = startCenters[i].add(fused.subtract(startCenters[i]).scale(merge));
		}
	}

	/** Pousse les positions calculées vers les attaques. */
	void hold(long now) {
		double inten = intensity(now);
		int tick = (int) (now - stateStart);
		for (int i = 0; i < 2; i++) {
			attacks[i].clashHold(centers[i], scales[i], inten, tick);
		}
	}

	/** Lanceur côté i s'il est encore valide (présent dans le même monde, vivant, pas spectateur). */
	LivingEntity validOwner(int i) {
		LivingEntity o = attacks[i].owner();
		if (o == null || !o.isAlive() || o.isSpectator() || o.level() != level) {
			return null;
		}
		if (o instanceof ServerPlayer p && p.hasDisconnected()) {
			return null;
		}
		return o;
	}
}
