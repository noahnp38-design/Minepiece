package minepiece.noah.client.gomu.anim;

import java.util.ArrayList;
import java.util.List;

/**
 * Piste d'images clés du corps : à chaque instant (ticks), la pose interpolée entre les deux clés qui l'encadrent, avec la
 * courbe d'accélération de la clé d'arrivée. Avant la première clé : la première ; après la dernière : la dernière.
 */
public final class BodyTrack {
	private record Key(float t, BodyPose pose, Ease ease) {}

	private final List<Key> keys = new ArrayList<>();

	/** Ajoute une clé (les instants doivent croître) ; ease : courbe pour arriver à cette clé depuis la précédente. */
	public BodyTrack key(float t, BodyPose pose, Ease ease) {
		if (!keys.isEmpty() && t < keys.get(keys.size() - 1).t) {
			t = keys.get(keys.size() - 1).t;
		}
		keys.add(new Key(t, pose, ease));
		return this;
	}

	public BodyPose at(float t, BodyPose out) {
		if (keys.isEmpty()) {
			return out.set(BodyPose.stand());
		}
		Key first = keys.get(0);
		if (t <= first.t) {
			return out.set(first.pose);
		}
		for (int i = 1; i < keys.size(); i++) {
			Key b = keys.get(i);
			if (t <= b.t) {
				Key a = keys.get(i - 1);
				float len = b.t - a.t;
				float k = len <= 1.0E-4F ? 1 : b.ease.apply((t - a.t) / len);
				return out.lerp(a.pose, b.pose, k);
			}
		}
		return out.set(keys.get(keys.size() - 1).pose);
	}
}
