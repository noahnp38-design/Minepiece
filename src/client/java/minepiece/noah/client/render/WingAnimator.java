package minepiece.noah.client.render;

import java.util.Map;
import java.util.WeakHashMap;

import minepiece.noah.data.Race;
import net.minecraft.world.entity.Entity;

/**
 * Calcule le battement d'ailes de chaque joueur (Skypiéen, Lunarien). Les ailes ne portent pas (aucune race ne vole) :
 * elles s'animent selon le mouvement visible du joueur, donc pareil pour tout le monde :
 *  - en l'air (saut, chute) : elles s'ouvrent et battent vite ;
 *  - à la course : petit frémissement ;
 *  - à l'arrêt : repliées, respiration lente.
 *
 * Le battement doit être continu : si on utilisait simplement "temps x vitesse", l'aile sauterait à chaque
 * changement de vitesse. On garde donc, pour chaque joueur, la phase du battement et on l'avance à chaque image.
 * Les données sont dans une WeakHashMap : elles disparaissent toutes seules quand le joueur n'existe plus.
 */
public final class WingAnimator {
	// ---- Réglages du battement (radians par tick)
	private static final float AIR_RATE = 0.55F;        // en l'air
	private static final float AIR_PER_SPEED = 0.6F;    // en plus, par bloc/tick de vitesse
	private static final float AIR_MAX = 0.95F;
	private static final float RUN_RATE = 0.30F;        // à la course
	private static final float GROUND_RATE = 0.06F;     // à l'arrêt : respiration lente
	/** Vitesse (blocs/tick) à partir de laquelle on considère que le joueur court ou marche. */
	private static final float MOVING = 0.05F;

	private static final float AMP_AIR = 0.45F;
	private static final float AMP_RUN = 0.10F;
	private static final float OPEN_AIR = 0.9F;
	private static final float OPEN_RUN = 0.2F;

	/** Petites ailes du Skypiéen : battement rapide ; grandes ailes du Lunarien : 45 % plus lent et plus ample. */
	private static float rateFactor(Race race) {
		return race == Race.LUNARIAN ? 0.55F : 1.0F;
	}

	private static final class Data {
		float phase;
		float lastAge = Float.NaN;
		float amp;
		float open;
		float speed;
	}

	private static final Map<Entity, Data> DATA = new WeakHashMap<>();
	private static final float TWO_PI_1000 = (float) (Math.PI * 2000.0);

	private WingAnimator() {}

	/**
	 * Appelée une fois par image et par joueur à ailes.
	 *
	 * @param ageInTicks temps de l'image (avec décimales)
	 * @param airborne   le joueur est en l'air (ni au sol, ni dans l'eau, ni monté)
	 * @param speed      vitesse réelle, en blocs par tick
	 */
	public static WingPose update(Entity entity, Race race, float ageInTicks, boolean airborne, float speed) {
		Data d = DATA.computeIfAbsent(entity, e -> new Data());

		float dt = Float.isNaN(d.lastAge) ? 0.0F : ageInTicks - d.lastAge;
		if (dt < 0.0F || dt > 10.0F) {
			dt = 0.0F; // changement de monde, pause, première image...
		}
		d.lastAge = ageInTicks;

		// Vitesse lissée, pour ne pas trembler d'un tick à l'autre.
		d.speed += (speed - d.speed) * Math.min(1.0F, dt * 0.3F);

		float rate;
		float ampTarget;
		float openTarget;
		if (airborne) {
			rate = Math.min(AIR_MAX, AIR_RATE + AIR_PER_SPEED * d.speed);
			ampTarget = AMP_AIR;
			openTarget = OPEN_AIR;
		} else if (d.speed > MOVING) {
			rate = RUN_RATE;
			ampTarget = AMP_RUN;
			openTarget = OPEN_RUN;
		} else {
			rate = GROUND_RATE;
			ampTarget = 0.0F;   // à l'arrêt, le battement s'arrête
			openTarget = 0.0F;  // et les ailes se replient
		}

		d.phase += dt * rate * rateFactor(race);
		if (d.phase > TWO_PI_1000) {
			d.phase -= TWO_PI_1000; // garde le nombre petit (précision des float), sans à-coup
		}
		d.amp += (ampTarget - d.amp) * Math.min(1.0F, dt * 0.25F);
		d.open += (openTarget - d.open) * Math.min(1.0F, dt * 0.2F);

		return new WingPose(d.phase, d.amp, d.open, 0.0F);   // les deux ailes battent ensemble
	}
}
