package minepiece.noah.client.cinematic;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import minepiece.noah.client.cinematic.CinematicKeyframe.Ease;

/**
 * Chronologie d'une cinématique : images clés de caméra (CinematicKeyframe), événements synchronisés (secousses, sons,
 * effets) et réglages (contrôles verrouillés, interface masquée). Réutilisable pour toutes les attaques ultimes : on la
 * construit avec le Builder puis on la joue avec CinematicCamera.play.
 */
public final class CinematicTimeline {
	/** Événement déclenché une fois, quand la cinématique passe l'instant time. */
	public record Event(float time, Runnable action) {}

	final List<CinematicKeyframe> keys;
	final List<Event> events;
	final float length;
	final boolean lockControls;
	final boolean hideHud;
	/** Rayon de la boule de collision de la caméra (la caméra ne traverse pas les blocs). */
	final double collisionRadius;

	private CinematicTimeline(Builder b) {
		this.keys = List.copyOf(b.keys);
		this.events = b.events.stream().sorted(Comparator.comparingDouble(Event::time)).toList();
		this.length = b.length;
		this.lockControls = b.lockControls;
		this.hideHud = b.hideHud;
		this.collisionRadius = b.collisionRadius;
	}

	public float length() {
		return length;
	}

	public static Builder builder(float length) {
		return new Builder(length);
	}

	public static final class Builder {
		private final List<CinematicKeyframe> keys = new ArrayList<>();
		private final List<Event> events = new ArrayList<>();
		private final float length;
		private boolean lockControls = true;
		private boolean hideHud = true;
		private double collisionRadius = 0.3;

		private Builder(float length) {
			this.length = length;
		}

		public Builder key(float time, CinematicPoint position, CinematicPoint target, float fov, Ease ease) {
			return key(time, position, target, fov, 0.0F, ease);
		}

		public Builder key(float time, CinematicPoint position, CinematicPoint target, float fov, float roll, Ease ease) {
			keys.add(new CinematicKeyframe(time, position, target, fov, roll, ease));
			return this;
		}

		public Builder event(float time, Runnable action) {
			events.add(new Event(time, action));
			return this;
		}

		public Builder lockControls(boolean on) {
			this.lockControls = on;
			return this;
		}

		public Builder hideHud(boolean on) {
			this.hideHud = on;
			return this;
		}

		public Builder collisionRadius(double r) {
			this.collisionRadius = r;
			return this;
		}

		public CinematicTimeline build() {
			keys.sort(Comparator.comparingDouble(CinematicKeyframe::time));
			if (keys.size() < 2) {
				throw new IllegalStateException("Une cinématique a besoin d'au moins deux images clés");
			}
			return new CinematicTimeline(this);
		}
	}
}
