package minepiece.noah.ability;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.phys.Vec3;

/**
 * Attaque de fruit en vol qui peut être ENGLOUTIE (tourbillon du Kurouzu, Yami Yami no Mi) : Hiken, têtes de l'Hydra
 * (Doku Doku no Mi)...
 * Le projectile reste maître de ses modèles et de ses effets ; celui qui l'engloutit ne fait que le SUSPENDRE, le PLACER
 * et le RÉTRÉCIR petit à petit, puis lui dire de disparaître.
 *
 * Contrat :
 *  - engulfBegin() : l'attaque arrête son comportement normal (plus de déplacement, plus de collision ni de dégâts, plus
 *    de durée de vie qui s'écoule, plus d'explosion) ; ses effets visuels restent ;
 *  - engulfHold(pos, dir, scale) est appelé chaque tick : l'attaque se place en pos, tournée vers dir (vers le fond du
 *    tourbillon), à la fraction "scale" de sa taille (1 au début, 0 à la fin) ;
 *  - engulfEnd() : elle disparaît proprement, SANS explosion ni dégâts.
 * Pour rendre une attaque engloutissable : la faire implémenter cette interface et appeler {@link #register} au lancement.
 */
public interface Engulfable {
	ServerLevel level();

	UUID ownerId();

	/** Centre actuel de l'attaque. */
	Vec3 position();

	/** Rayon actuel (blocs) : plus l'attaque est grosse, plus elle met de temps à être engloutie. */
	double radius();

	/** Vrai si l'attaque vole librement (lancée, pas encore explosée, pas déjà engloutie). */
	boolean canBeEngulfed();

	void engulfBegin();

	void engulfHold(Vec3 pos, Vec3 dir, double scale);

	void engulfEnd();

	/** Particules de l'élément arrachées à l'attaque pendant qu'elle est engloutie (flammes, givre...). */
	default ParticleOptions engulfParticle() {
		return null;
	}

	/** Son de l'élément qui s'éteint pendant l'engloutissement (null : aucun). */
	default SoundEvent engulfSound() {
		return null;
	}

	// ------------------------------------------------------------------ registre des attaques en vol

	/** Attaques engloutissables en vol (serveur). Les attaques terminées sont oubliées à la lecture. */
	List<Engulfable> ACTIVE = new ArrayList<>();

	static void register(Engulfable e) {
		// oublie les attaques terminées (sans Kurouzu en jeu, personne d'autre ne vide la liste)
		ACTIVE.removeIf(x -> !x.canBeEngulfed());
		if (e != null && !ACTIVE.contains(e)) {
			ACTIVE.add(e);
		}
	}

	/** Attaques qui peuvent être englouties maintenant (copie). */
	static List<Engulfable> active() {
		ACTIVE.removeIf(e -> !e.canBeEngulfed());
		return new ArrayList<>(ACTIVE);
	}

	static void clear() {
		ACTIVE.clear();
	}
}
