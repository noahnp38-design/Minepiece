package minepiece.noah.client.gomu.arm;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import minepiece.noah.ability.gomu.GomuAbilities;
import minepiece.noah.ability.gomu.GomuConfig;
import minepiece.noah.ability.gomu.GomuTiming;
import net.minecraft.world.phys.Vec3;

/**
 * Technique Gomu en cours d'un joueur, côté client, telle que synchronisée par le serveur (GomuFxPayload) : quelle
 * technique, quand elle a commencé, la durée de ses phases (GomuTiming), le point visé ou d'accroche, puis le point et
 * l'instant de l'impact réel (collision continue du serveur), le coup final du Gatling et la fin. La 1re et la 3e
 * personne lisent le même état : seuls les points de départ des bras changent.
 */
public final class ElasticArmState {
	public int action, gear, duration;
	/** Horloge des effets (ticks) au début. */
	public double start;
	/** Durées des phases : GomuTiming.pack (coups) ou GomuConfig.pack (Gatling, Rocket). */
	public long timing;
	private GomuTiming tm;
	/** Départ du coup et point visé (poing, paumes) ou point d'accroche (Rocket). */
	public Vec3 from = Vec3.ZERO, target = Vec3.ZERO;
	/** Impact réel : point, instant (ticks depuis le début, -1 : pas encore), ce qui a été touché, direction du coup. */
	public Vec3 impact;
	public float impactT = -1;
	public int impactKind;
	public Vec3 impactDir;
	/** Horloge de la fin annoncée par le serveur (-1 : pas encore) : les bras reviennent alors à l'épaule. */
	public double endAt = -1;
	/** Gatling : instant (ticks depuis le début) où le coup final part (-1 : pas encore). */
	public float finalAt = -1;
	/** Rocket : côté (horizontal) fixé au départ pour écarter les deux mains, normale de la surface agrippée. */
	public Vec3 anchorSide, anchorNormal;
	/** Gatling : points frappés par chaque poing (clé : bras, coup) et créatures visibles dans le cône. */
	public final Map<Long, Vec3> punches = new HashMap<>();
	public final List<Vec3> coneTargets = new ArrayList<>();
	/** Gatling : dernier coup visuel déjà joué (sons, impacts), par bras. */
	public final int[] lastPunch = {-1, -1};

	public int phase(int index) {
		return GomuConfig.unpack(timing, index);
	}

	/** Chronologie d'un coup (Pistol, Bazooka, Red Hawk, et leurs versions Jet). */
	public GomuTiming tm() {
		if (tm == null) {
			tm = GomuTiming.unpack(timing);
		}
		return tm;
	}

	public boolean jet() {
		return gear == GomuAbilities.SECOND;
	}

	/** Point où le poing s'arrête : l'impact réel s'il est connu, sinon le point visé. */
	public Vec3 strikePoint() {
		return impact != null ? impact : target;
	}

	/** Temps (ticks depuis le début) de la fin annoncée, ou -1. */
	public float endT() {
		return endAt < 0 ? -1 : (float) (endAt - start);
	}

	/**
	 * Instant de l'impact (ticks depuis le début) : réel s'il est connu, sinon prévu ; une technique coupée avant l'impact
	 * frappe « à vide » tout de suite (les bras reviennent).
	 */
	public float hitTime() {
		GomuTiming t = tm();
		float hit = impactT >= 0 ? impactT : t.hit();
		if (endAt >= 0) {
			hit = Math.min(hit, Math.max(t.launch(), endT() - t.impact()));
		}
		return hit;
	}
}
