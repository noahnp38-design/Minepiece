package minepiece.noah.clash;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * Comportements visuels propres à un élément pendant un clash (côté serveur : particules et modèles 3D sont synchronisés
 * à tous les joueurs). Purement visuel : aucun dégât, aucun bloc détruit ici (voir ClashResultHandler / ClashTerrain).
 * "intensity" va de 0 à ~1,5 ; "fx" est le multiplicateur de particules (LOD + réglage particleDensity).
 */
public interface ClashBehavior {
	/** Impact initial : gerbe de l'élément depuis le point de contact. */
	void impact(ServerLevel level, Vec3 contact, Vec3 fromCenter, double radius, double fx);

	/** Confrontation (chaque tick) : la sphère pousse, crépite, projette son élément vers le point de contact. */
	void confront(ServerLevel level, Vec3 center, double radius, Vec3 contact, double intensity, int tick, double fx);

	/** Défaite, phase 1 (progress 0 → 1) : la sphère se fissure. */
	void crack(ServerLevel level, Vec3 center, double radius, double progress, int tick, double fx);

	/** Défaite, phase 2 : la sphère se disperse (une fois). toward = vers le vainqueur (l'énergie part vers lui). */
	void disperse(ServerLevel level, Vec3 center, double radius, Vec3 toward, double fx);

	/** Victoire : l'énergie du perdant est aspirée dans la sphère (chaque tick, progress 0 → 1). */
	void absorb(ServerLevel level, Vec3 center, double radius, Vec3 from, double progress, int tick, double fx);

	/** Part de cet élément dans une explosion de clash (égalité, ou bonus du vainqueur). */
	void explosion(ServerLevel level, Vec3 c, double radius, double intensity, double fx);

	/** Décharge qui jaillit de la surface de la sphère fusionnée en surcharge (éclair, jet de flammes...). */
	void discharge(ServerLevel level, Vec3 from, Vec3 dir, double length, double intensity, double fx);

	/** Particules aux mains du lanceur (bras tendus) pendant la confrontation. */
	/**
	 * caster = le lanceur (null si mob) : il ne reçoit qu une petite part de ces particules (CASTER_SHARE), sinon elles
	 * cachent sa vue en 1re personne ; les autres joueurs voient tout.
	 */
	void hands(ServerLevel level, net.minecraft.server.level.ServerPlayer caster, Vec3 hand, Vec3 toward, double intensity, double fx);

	/** Part des particules des mains reçue par le lanceur lui-même. */
	double CASTER_SHARE = 0.15;
}
