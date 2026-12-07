package minepiece.noah.client.blackleg;

import java.util.function.Function;

import minepiece.noah.client.cinematic.CinematicCamera;
import minepiece.noah.client.cinematic.CinematicKeyframe.Ease;
import minepiece.noah.client.cinematic.CinematicPoint;
import minepiece.noah.client.cinematic.CinematicTimeline;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Cinématiques de la Jambe Noire, pour le lanceur seulement : activation du Diable Jambe (3,5 s : vrille, freinage, gros
 * plan sur la jambe qui chauffe puis s'embrase, montée vers le visage, pose finale) et mini-cinématique du Flambage Shot
 * en mode Diable. Les plans viennent de Blender (clés de caméra de l'animation, relatives au joueur et à son cap) ; la
 * dernière clé rend la caméra au joueur. L'option de confort « cinématiques » les coupe toutes.
 */
public final class BlackLegCinematic {
	private static final float PLAYER_SCALE = 0.9375F;

	private BlackLegCinematic() {}

	static void play(Entity e, String name, float yaw) {
		BlackLegRig.Anim a = BlackLegRig.anim(name);
		Minecraft mc = Minecraft.getInstance();
		if (a == null || a.camera().length == 0 || mc.player == null || mc.level == null) {
			return;
		}
		boolean firstPerson = mc.options.getCameraType() == CameraType.FIRST_PERSON;
		Entity p = e;
		Function<Float, Vec3> anchor = t -> p.getPosition(frac(t));
		float length = a.ticks();
		CinematicTimeline.Builder b = CinematicTimeline.builder(length + 6.0F);
		for (BlackLegRig.CamKey k : a.camera()) {
			float t = k.frame() / 3.0F;
			if (t > length) {
				break;
			}
			b.key(t, point(anchor, yaw, k.ex(), k.ey(), k.ez()), point(anchor, yaw, k.tx(), k.ty(), k.tz()), k.fov(), Ease.IN_OUT);
		}
		b.key(length + 6.0F, handOver(p, firstPerson), lookAhead(p), mc.options.fov().get(), Ease.IN_OUT)
				.lockControls(true)
				.hideHud(true)
				.collisionRadius(0.3);
		CinematicCamera.play(b.build(), mc.level.getGameTime(), t -> anchor.apply(t).add(0, 1.0, 0), null);
	}

	public static void stop() {
		CinematicCamera.stop();
	}

	/** Point du repère perso (px : x à gauche, y en haut, z devant) relatif au joueur, au cap de la technique. */
	private static CinematicPoint point(Function<Float, Vec3> anchor, float yaw, float x, float y, float z) {
		float k = PLAYER_SCALE / 16.0F;
		return CinematicPoint.relativeT(anchor, yaw, -x * k, y * k, z * k);
	}

	private static float frac(float t) {
		return t - Mth.floor(t);
	}

	/**
	 * Dernière image : là où sera la caméra du joueur. En 1re personne, juste devant le visage (derrière les yeux, la
	 * caméra verrait l'arrière de la tête, encore dessinée pendant la cinématique) ; en vue extérieure, derrière lui.
	 */
	private static CinematicPoint handOver(Entity p, boolean firstPerson) {
		return t -> {
			Vec3 eye = p.getEyePosition(frac(t));
			return eye.add(p.getViewVector(frac(t)).scale(firstPerson ? 0.3 : -4.0));
		};
	}

	private static CinematicPoint lookAhead(Entity p) {
		return t -> p.getEyePosition(frac(t)).add(p.getViewVector(frac(t)).scale(10.0));
	}
}
