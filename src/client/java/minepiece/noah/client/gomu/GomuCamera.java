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
	/** Gear Second : la vue descend (blocs) et s'incline vers le sol (degrés) pendant le passage ; valeurs au tick précédent. */
	private static float dip, dipO, dipTarget, tilt, tiltO, tiltTarget;
	/** Bazooka à la 1re personne : tension des bras reculés (0..1), champ de vision un peu resserré ; valeur au tick précédent. */
	private static float pull, pullO, pullTarget;
	/** Balancement de la vue (1re personne) avec le corps animé : lacet, roulis, tangage (degrés), cibles et tick précédent. */
	private static float swayYaw, swayYawO, swayRoll, swayRollO, swayPitch, swayPitchO, swayYawT, swayRollT, swayPitchT;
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

	/** Passage en Gear Second : descente (blocs) et inclinaison vers le sol (degrés) voulues, suivies en douceur. */
	public static void gear2(float dipBlocks, float tiltDegrees) {
		dipTarget = dipBlocks;
		tiltTarget = tiltDegrees;
	}

	/** Bazooka (1re personne) : tension voulue ce tick (0..1) ; la vue se resserre, puis se relâche d'un coup au départ des paumes. */
	public static void pull(float amount) {
		if (GomuConfig.get().impactRecoil) {
			pullTarget = Math.max(pullTarget, Mth.clamp(amount, 0, 1));
		}
	}

	/** Corps animé du lanceur ce tick (radians) : rotation du torse, inclinaison latérale, buste penché. */
	public static void sway(float twist, float roll, float lean) {
		swayYawT = -twist * 5.0F;
		swayRollT = -roll * 9.0F;
		swayPitchT = -lean * 4.0F;
	}

	public static float dip(float partial, boolean firstPerson) {
		return firstPerson ? Mth.lerp(partial, dipO, dip) : 0;
	}

	public static void clear() {
		dip = dipO = dipTarget = 0;
		tilt = tiltO = tiltTarget = 0;
		shakeLeft = 0;
		kick = kickO = 0;
		fov = fovO = 0;
		fovWanted = false;
		pull = pullO = pullTarget = 0;
		swayYaw = swayYawO = swayRoll = swayRollO = swayPitch = swayPitchO = 0;
	}

	public static void tick(Minecraft mc) {
		tick++;
		dipO = dip;
		dip = Mth.lerp(0.4F, dip, dipTarget);
		if (Math.abs(dip) < 0.002F) {
			dip = 0;
		}
		tiltO = tilt;
		tilt = Mth.lerp(0.3F, tilt, tiltTarget);
		if (Math.abs(tilt) < 0.01F) {
			tilt = 0;
		}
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
		pullO = pull;
		pull = Mth.lerp(pullTarget > pull ? 0.4F : 0.6F, pull, pullTarget);
		if (pull < 0.002F) {
			pull = 0;
		}
		pullTarget = 0;
		swayYawO = swayYaw;
		swayRollO = swayRoll;
		swayPitchO = swayPitch;
		swayYaw = Mth.lerp(0.45F, swayYaw, swayYawT);
		swayRoll = Mth.lerp(0.45F, swayRoll, swayRollT);
		swayPitch = Mth.lerp(0.45F, swayPitch, swayPitchT);
		swayYawT = swayRollT = swayPitchT = 0;
	}

	/** Tourne la caméra (image seulement) : tremblement et recul. */
	public static void apply(Quaternionf rotation, float partial) {
		// (dans ce repère, un angle positif relève la vue : l'inclinaison vers le sol est donc soustraite)
		float pitch = -Mth.lerp(partial, kickO, kick) - Mth.lerp(partial, tiltO, tilt);
		float yaw = 0;
		if (shakeLeft > 0) {
			float fade = (shakeLeft - partial) / shakeTotal;
			float time = tick + partial;
			float s = shakeStrength * Math.max(0, fade);
			pitch += (Mth.sin(time * 2.9F) + 0.5F * Mth.sin(time * 7.3F)) * s * 0.6F;
			yaw += (Mth.cos(time * 3.7F) + 0.5F * Mth.sin(time * 5.9F)) * s * 0.6F;
		}
		float roll = 0;
		if (Minecraft.getInstance().options.getCameraType().isFirstPerson()) {
			// 1re personne : la vue suit un peu le corps (torse qui tourne, buste penché)
			yaw += Mth.lerp(partial, swayYawO, swayYaw);
			pitch += Mth.lerp(partial, swayPitchO, swayPitch);
			roll = Mth.lerp(partial, swayRollO, swayRoll);
		}
		if (pitch != 0 || yaw != 0) {
			rotation.rotateY(yaw * Mth.DEG_TO_RAD).rotateX(pitch * Mth.DEG_TO_RAD);
		}
		if (roll != 0) {
			rotation.rotateZ(roll * Mth.DEG_TO_RAD);
		}
	}

	public static float fovFactor(float partial) {
		float f = Mth.lerp(partial, fovO, fov);
		float out = f <= 0 ? 1.0F : 1.0F + (float) GomuConfig.get().rocketFovAmount * f;
		float pl = Mth.lerp(partial, pullO, pull);
		return pl > 0 ? out * (1.0F - 0.07F * pl) : out;
	}
}
