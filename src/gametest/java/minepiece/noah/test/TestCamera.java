package minepiece.noah.test;

/**
 * Caméra fixe des tests vidéo : tant que active est vrai, la caméra du jeu est placée en (x, y, z) avec l'orientation
 * (yaw, pitch), quel que soit le joueur (voir mixin/TestCameraMixin). Le joueur reste l'entité caméra : il bouge et se
 * synchronise normalement ; en vue troisième personne, il est dessiné.
 */
public final class TestCamera {
	public static volatile boolean active;
	public static volatile double x, y, z;
	public static volatile float yaw, pitch;
	/** Le joueur local se fige quand le monde est figé (/tick freeze) : voir mixin/TestLocalPlayerMixin. */
	public static volatile boolean freezeWithWorld;
	/** Interface masquée, mains gardées (voir mixin/TestHudMixin). */
	public static volatile boolean hideHud;

	private TestCamera() {}

	/** Place la caméra en (ex, ey, ez), tournée vers le point (tx, ty, tz). */
	public static void lookAt(double ex, double ey, double ez, double tx, double ty, double tz) {
		double dx = tx - ex, dy = ty - ey, dz = tz - ez;
		x = ex;
		y = ey;
		z = ez;
		yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
		pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
		active = true;
	}
}
