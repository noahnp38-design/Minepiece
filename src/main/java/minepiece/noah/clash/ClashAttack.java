package minepiece.noah.clash;

import java.util.UUID;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Attaque en vol qui peut entrer en clash. Implémentée par les projectiles eux-mêmes (Raigo, Entei...), qui restent
 * maîtres de leurs modèles, dégâts et explosions : le ClashManager ne fait que les SUSPENDRE, les PLACER pendant la
 * confrontation, puis leur dire comment finir (victoire, défaite, absorption dans une égalité).
 *
 * Contrat :
 *  - clashBegin() : l'attaque arrête son comportement normal (plus de déplacement, plus de collision, plus de durée de vie
 *    qui s'écoule, plus d'explosion) jusqu'à clashVictory / clashDefeat / clashAbsorbed ;
 *  - clashHold() est appelé chaque tick pendant le clash : l'attaque se place au centre donné, à l'échelle donnée ;
 *  - clashVictory(bonus) : elle reprend sa trajectoire d'origine depuis sa position actuelle, avec les bonus appliqués à
 *    sa taille réelle (collision comprise), ses dégâts et son explosion ;
 *  - clashDefeat() / clashAbsorbed() : elle disparaît proprement, SANS explosion ni dégâts (le clash s'en charge) ;
 *  - aucune de ces méthodes ne touche aux temps de recharge (déjà lancés au tir) : rien n'est consommé deux fois.
 */
public interface ClashAttack {
	ClashProfile profile();

	ServerLevel level();

	UUID ownerId();

	/** Position actuelle (centre de la sphère). */
	Vec3 position();

	/** Direction de vol (normalisée). */
	Vec3 direction();

	/** Rayon de collision réel actuel (blocs). */
	double radius();

	/** Charge de l'attaque (0 à 1) : multiplie la puissance de base du profil. */
	double charge();

	/** Rayon et dégâts de l'explosion que l'attaque ferait maintenant (pour l'explosion d'égalité). */
	double blastRadius();

	double blastDamage();

	/** Vrai si l'attaque vole librement (lancée, pas encore explosée, pas déjà en clash). */
	boolean isClashable();

	/** Vrai quand l'attaque n'existe plus (explosée, supprimée) : le manager l'oublie. */
	boolean isRemoved();

	void clashBegin();

	void clashHold(Vec3 center, double scale, double intensity, int tick);

	void clashVictory(ClashBonus bonus);

	void clashDefeat();

	void clashAbsorbed();

	/** Rayon VISUEL (blocs) : sert à placer les sphères l une contre l autre pendant la confrontation. */
	default double visualRadius() {
		return radius();
	}

	/** Change la direction de vol (le vainqueur repart vers le perdant). Appelé juste avant clashVictory. */
	default void clashRedirect(Vec3 dir) {}

	/** Lanceur (joueur ou mob) s'il est présent dans ce monde. */
	default LivingEntity owner() {
		Entity e = level().getEntity(ownerId());
		return e instanceof LivingEntity l ? l : null;
	}

	/** Puissance effective dans le clash (base du profil x charge x réglage de la compétence). */
	default double power() {
		ClashProfile p = profile();
		return p.basePower * (0.35 + 0.65 * Math.max(0.0, Math.min(1.0, charge()))) * ClashConfig.get().skill(p.id).power;
	}
}
