package minepiece.noah.client.gomu;

import minepiece.noah.ability.gomu.GomuConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;

/**
 * Gomu Gomu no Mi : effets de caméra du lanceur, sur l'IMAGE seulement (la direction du regard et la visée ne changent
 * jamais) : petit tremblement aux impacts, léger recul de la vue sur les coups puissants, champ de vision un peu plus
 * large pendant la propulsion du Rocket. Tout est réglable dans config/minepiece-gomu.json (et désactivable).
 * Appliqué par mixin/CameraGomuMixin.
 */
public final class GomuCamera {
	private static int shakeLeft, shakeTotal = 1;
	private static float shakeStrength;
	/** Recul (degrés, vue relevée) et sa valeur au tick précédent (interpolation). */
	private static float kick, kickO;
	/** Élargissement du champ de vision (0..1) et sa valeur au tick précédent. */
	private static float fov, fovO;
	private static boolean fovWanted;
	private static long tick;

	private GomuCamera() {}

	/** Tremblement : force (degrés) et durée (ticks). */
	public static void shake(float strength, int ticks) {
		GomuConfig c = GomuConfig.get();
		if (!c.cameraShake || c.cameraShakeStrength <= 0) {
			return;
		}
		float s = (float) (strength * c.cameraShakeStrength);
		if (shakeLeft <= 0 || s >= shakeStrength * shakeLeft / (float) shakeTotal) {
			shakeStrength = s;
			shakeTotal = Math.max(1, ticks);
			shakeLeft = shakeTotal;
		}
	}

	/** Recul de la vue (degrés). */
	public static void kick(float degrees) {
		if (GomuConfig.get().impactRecoil) {
			kick = Math.max(kick, degrees);
		}
	}

	/** Le lanceur est propulsé (Rocket) : champ de vision élargi tant que c'est vrai. */
	public static void wantFov(boolean on) {
		fovWanted = on;
	}

	public static void clear() {
		shakeLeft = 0;
		kick = kickO = 0;
		fov = fovO = 0;
		fovWanted = false;
	}

	public static void tick(Minecraft mc) {
		tick++;
		kickO = kick;
		kick *= 0.55F;
		if (kick < 0.01F) {
			kick = 0;
		}
		if (shakeLeft > 0) {
			shakeLeft--;
		}
		fovO = fov;
		boolean on = fovWanted && GomuConfig.get().rocketFovBoost;
		fov = Mth.lerp(on ? 0.3F : 0.2F, fov, on ? 1.0F : 0.0F);
		if (fov < 0.002F) {
			fov = 0;
		}
	}

	/** Tourne la caméra (image seulement) : tremblement et recul. */
	public static void apply(Quaternionf rotation, float partial) {
		float pitch = -Mth.lerp(partial, kickO, kick);
		float yaw = 0;
		if (shakeLeft > 0) {
			float fade = (shakeLeft - partial) / shakeTotal;
			float time = tick + partial;
			float s = shakeStrength * Math.max(0, fade);
			pitch += (Mth.sin(time * 2.9F) + 0.5F * Mth.sin(time * 7.3F)) * s * 0.6F;
			yaw += (Mth.cos(time * 3.7F) + 0.5F * Mth.sin(time * 5.9F)) * s * 0.6F;
		}
		if (pitch != 0 || yaw != 0) {
			rotation.rotateY(yaw * Mth.DEG_TO_RAD).rotateX(pitch * Mth.DEG_TO_RAD);
		}
	}

	public static float fovFactor(float partial) {
		float f = Mth.lerp(partial, fovO, fov);
		return f <= 0 ? 1.0F : 1.0F + (float) GomuConfig.get().rocketFovAmount * f;
	}
}
