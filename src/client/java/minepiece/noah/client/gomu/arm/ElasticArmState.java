package minepiece.noah.client.gomu.arm;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import minepiece.noah.ability.gomu.GomuConfig;
import net.minecraft.world.phys.Vec3;

/**
 * Technique Gomu en cours d'un joueur, côté client, telle que synchronisée par le serveur (GomuFxPayload) : quelle
 * technique, quand elle a commencé, les durées de ses phases, le point visé ou d'accroche, puis le point et l'instant de
 * l'impact réel (collision continue du serveur) et la fin. La 1re et la 3e personne lisent le même état : seuls les
 * points de départ des bras changent.
 */
public final class ElasticArmState {
	public int action, gear, duration;
	/** Temps de jeu (ticks) du début. */
	public double start;
	/** Durées des phases (GomuConfig.pack) : voir chaque technique dans ElasticArmAnimation. */
	public int timing;
	/** Départ du coup et point visé (poing, paumes) ou point d'accroche (Rocket). */
	public Vec3 from = Vec3.ZERO, target = Vec3.ZERO;
	/** Impact réel : point, instant (ticks depuis le début, -1 : pas encore), ce qui a été touché, direction du coup. */
	public Vec3 impact;
	public float impactT = -1;
	public int impactKind;
	public Vec3 impactDir;
	/** Temps de jeu de la fin annoncée par le serveur (-1 : pas encore) : les bras reviennent alors à l'épaule. */
	public double endAt = -1;
	/** Rocket : côté (horizontal) fixé au départ, pour écarter les deux mains sur le bloc. */
	public Vec3 anchorSide;
	/** Gatling : points frappés par chaque poing (clé : bras, cycle) et créatures visibles dans le cône. */
	public final Map<Long, Vec3> punches = new HashMap<>();
	public final List<Vec3> coneTargets = new ArrayList<>();

	public int phase(int index) {
		return GomuConfig.unpack(timing, index);
	}

	/** Point où le poing s'arrête : l'impact réel s'il est connu, sinon le point visé. */
	public Vec3 strikePoint() {
		return impact != null ? impact : target;
	}
}
