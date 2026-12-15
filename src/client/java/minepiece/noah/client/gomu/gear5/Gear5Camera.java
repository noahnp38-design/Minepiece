package minepiece.noah.client.gomu.gear5;

import minepiece.noah.ability.gomu.gear5.Gear5;
import minepiece.noah.ability.gomu.gear5.Gear5State;
import minepiece.noah.ability.gomu.gear5.Gear5Timeline;
import minepiece.noah.client.ComfortConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;

/**
 * Caméra du Gear 5 (joueur local), sur l'IMAGE seulement : la visée ne bouge jamais. Zoom à l'activation, +8° de champ de
 * vision en course, inclinaison au saut, secousse à l'atterrissage, impulsion aux coups reçus, recul des ultimes. Les
 * secousses suivent l'option de confort « secousses », les changements de champ de vision l'option « fov » (les flashs,
 * eux, sont dans Gear5Hud). Aucun réglage du jeu n'est modifié : rien à restaurer après une interruption, tout retombe à
 * zéro de lui-même (et clear() à la déconnexion, à la mort, au changement de dimension).
 */
public final class Gear5Camera {
	private Gear5Camera() {}

	private static int shakeLeft, shakeTotal = 1;
	private static float shakeStrength;
	private static float kick, kickO;
	private static float tilt, tiltO;
	private static float fov, fovO;
	private static float zoom, zoomO;
	private static long tick;

	static void clear() {
		shakeLeft = 0;
		kick = kickO = tilt = tiltO = fov = fovO = zoom = zoomO = 0.0F;
	}

	public static void shake(float strength, int ticks) {
		if (!ComfortConfig.get().cameraShake) {
			return;
		}
		if (shakeLeft <= 0 || strength >= shakeStrength * shakeLeft / (float) shakeTotal) {
			shakeStrength = strength;
			shakeTotal = Math.max(1, ticks);
			shakeLeft = shakeTotal;
		}
	}

	public static void kick(float degrees) {
		if (ComfortConfig.get().cameraShake) {
			kick = Math.max(kick, degrees);
		}
	}

	static void landing(float fall) {
		shake(Math.min(4.0F, 0.4F + fall * 0.09F), (int) Math.min(18, 6 + fall * 0.4F));
		kick(-Math.min(6.0F, fall * 0.25F));
	}

	static void superJump(float height) {
		kick(-Math.min(8.0F, 2.0F + height * 0.15F));
		shake(Math.min(2.5F, 0.6F + height * 0.05F), 8);
	}

	static void hit(float strength) {
		shake(Math.min(3.0F, 0.5F + strength), 8);
		kick(Math.min(5.0F, 1.5F + strength * 2.0F));
	}

	/** Recul des ultimes (Bajrang Gun, Kaminari, fin de la Gatling). */
	static void recoil(float degrees, float shakeStrength) {
		kick(degrees);
		shake(shakeStrength, 14);
	}

	static void tick(Minecraft mc) {
		tick++;
		kickO = kick;
		kick *= 0.6F;
		if (Math.abs(kick) < 0.01F) {
			kick = 0.0F;
		}
		if (shakeLeft > 0) {
			shakeLeft--;
		}
		LocalPlayer p = mc.player;
		tiltO = tilt;
		fovO = fov;
		zoomO = zoom;
		if (p == null) {
			tilt = fov = zoom = 0.0F;
			return;
		}
		Gear5State s = Gear5.state(p);
		boolean transformed = s.phase() == Gear5Timeline.ACTIVE || s.phase() == Gear5Timeline.TRANSITION;
		// inclinaison : la vue se relève un peu en montant, plonge en retombant
		float tiltT = 0.0F;
		if (transformed && !p.onGround()) {
			tiltT = Mth.clamp((float) p.getDeltaMovement().y * -6.0F, -5.0F, 7.0F);
		}
		tilt = Mth.lerp(0.18F, tilt, tiltT);
		// +8° en course
		float fovT = transformed && p.isSprinting() ? 8.0F : 0.0F;
		fov = Mth.lerp(0.15F, fov, fovT);
		// zoom à l'activation (passage) : resserré pendant les tambours, puis relâché à l'éclat
		float zoomT = 0.0F;
		long now = p.level().getGameTime();
		if (s.phase() == Gear5Timeline.TRANSITION) {
			long t = now - s.phaseStart();
			zoomT = t < 30 ? -10.0F : t < 40 ? 6.0F : 0.0F;
		} else if (s.phase() == Gear5Timeline.AWAKENING) {
			long t = now - s.phaseStart();
			zoomT = t < Gear5Timeline.SILENCE_END ? 0.0F : t < Gear5Timeline.SUCK_END ? -12.0F : t < Gear5Timeline.LIBERATION_END ? 10.0F : 0.0F;
		}
		zoom = Mth.lerp(0.12F, zoom, zoomT);
	}

	/** Tremblement, recul et inclinaison (rotation de l'image). */
	public static void apply(Quaternionf rotation, float partial) {
		float pitch = -Mth.lerp(partial, kickO, kick) - Mth.lerp(partial, tiltO, tilt);
		float yaw = 0.0F, roll = 0.0F;
		if (shakeLeft > 0) {
			float fade = (shakeLeft - partial) / shakeTotal;
			float time = tick + partial;
			float s = shakeStrength * Math.max(0.0F, fade);
			pitch += (Mth.sin(time * 3.1F) + 0.5F * Mth.sin(time * 7.7F)) * s * 0.6F;
			yaw += (Mth.cos(time * 3.9F) + 0.5F * Mth.sin(time * 6.1F)) * s * 0.6F;
			roll += Mth.sin(time * 2.3F) * s * 0.3F;
		}
		if (pitch != 0.0F || yaw != 0.0F) {
			rotation.rotateY(yaw * Mth.DEG_TO_RAD).rotateX(pitch * Mth.DEG_TO_RAD);
		}
		if (roll != 0.0F) {
			rotation.rotateZ(roll * Mth.DEG_TO_RAD);
		}
	}

	/** Degrés ajoutés au champ de vision (course, zoom d'activation) ; 0 si l'option « fov » est coupée. */
	public static float fovAdd(float partial) {
		if (!ComfortConfig.get().fovEffects) {
			return 0.0F;
		}
		return Mth.lerp(partial, fovO, fov) + Mth.lerp(partial, zoomO, zoom);
	}

	/** Décalage vertical de la vue 1re personne (le corps s'enfonce dans le sol élastique). */
	public static float firstPersonOffset(float partial) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || !mc.options.getCameraType().isFirstPerson() || !Gear5.transformed(mc.player)) {
			return 0.0F;
		}
		return Gear5Body.cameraOffset(mc.player, partial) * 0.8F;
	}
}
