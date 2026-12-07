package minepiece.noah.client.galaxy;

import static minepiece.noah.ability.galaxy.GalaxyTimeline.APEX;
import static minepiece.noah.ability.galaxy.GalaxyTimeline.CONCENTRATE;
import static minepiece.noah.ability.galaxy.GalaxyTimeline.DESCENT;
import static minepiece.noah.ability.galaxy.GalaxyTimeline.IMPACT;
import static minepiece.noah.ability.galaxy.GalaxyTimeline.LAND;
import static minepiece.noah.ability.galaxy.GalaxyTimeline.LAUNCH;
import static minepiece.noah.ability.galaxy.GalaxyTimeline.LENGTH;
import static minepiece.noah.ability.galaxy.GalaxyTimeline.PEAK;
import static minepiece.noah.ability.galaxy.GalaxyTimeline.RELEASE;
import static minepiece.noah.ability.galaxy.GalaxyTimeline.SILENCE;
import static minepiece.noah.ability.galaxy.GalaxyTimeline.STRIKE;

import minepiece.noah.client.cinematic.CinematicCamera;
import minepiece.noah.client.cinematic.CinematicKeyframe.Ease;
import minepiece.noah.client.cinematic.CinematicPoint;
import minepiece.noah.client.cinematic.CinematicTimeline;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Cinématique du Galaxy Impact, pour le lanceur seulement (les autres le voient depuis leur propre caméra). Plans, calés
 * sur GalaxyTimeline :
 * <pre>
 *   0-6     trois quarts face, au ras du sol : le joueur se ramasse
 *   6-16    la caméra reste au sol et le regarde jaillir
 *   16-30   trois quarts dos, en l'air : le joueur suspendu et la zone visée en bas
 *   30-50   lente avancée vers le bras qui se couvre de Haki
 *   50-55   gros plan du poing, 55-58 gros plan du visage (reflet rouge dans les yeux)
 *   58-63   recul brutal derrière l'épaule, dans l'axe du coup
 *   64-70   la caméra suit l'onde vers le sol
 *   70-96   plan large de l'impact (dôme, anneaux, débris)
 *   96-115  orbite autour du joueur qui redescend bras croisés
 *   115-120 atterrissage, puis la caméra revient à la vue du joueur
 * </pre>
 * Tous les points suivent le joueur (interpolé à l'image) : rien ne saute même s'il est poussé. La caméra ne traverse
 * pas les blocs (CinematicCamera la rapproche du joueur si un obstacle coupe la vue).
 */
public final class GalaxyCinematic {
	private GalaxyCinematic() {}

	public static void play(GalaxyClient.Cast c) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null) {
			return;
		}
		float y = c.yaw;
		float f = mc.options.fov().get();
		boolean firstPerson = mc.options.getCameraType() == CameraType.FIRST_PERSON;
		// le corps (milieu), les yeux, le poing : interpolés à l'image (fraction de tick = partie décimale du temps)
		java.util.function.Function<Float, Vec3> body = t -> p.getPosition(frac(t)).add(0, 1.0, 0);
		java.util.function.Function<Float, Vec3> eye = t -> p.getPosition(frac(t)).add(0, 1.62, 0);
		java.util.function.Function<Float, Vec3> fist = t -> GalaxyFx.fistWorld(p, y, t, frac(t));
		CinematicPoint bodyP = body::apply, fistP = fist::apply;
		CinematicPoint eyeUp = t -> eye.apply(t).add(0, 0.06, 0);   // le haut de la tête reste dans le cadre
		Vec3 target = c.target;
		CinematicPoint aim = CinematicPoint.fixed(target);
		CinematicPoint aimHigh = CinematicPoint.fixed(target.add(0, 5, 0));
		Vec3 fwd = c.forward(), right = new Vec3(-fwd.z, 0, fwd.x);
		Vec3 o = c.origin;

		CinematicTimeline tl = CinematicTimeline.builder(LENGTH)
				// préparation : trois quarts face, bas
				.key(0, rel(body, y, 2.3, -0.1, 3.2), bodyP, f - 4, Ease.LINEAR)
				.key(LAUNCH - 1, rel(body, y, 2.6, -0.4, 3.6), bodyP, f - 8, Ease.IN_OUT)
				// propulsion : la caméra reste au sol et le suit des yeux
				.key(LAUNCH + 3, CinematicPoint.fixed(o.add(right.scale(3.4)).add(fwd.scale(4.6)).add(0, 0.8, 0)), bodyP, f + 12, Ease.OUT)
				.key(APEX - 1, CinematicPoint.fixed(o.add(right.scale(5.0)).add(fwd.scale(6.5)).add(0, 5.5, 0)), bodyP, f + 6, Ease.OUT)
				// suspension : trois quarts dos, la zone visée en bas
				.key(APEX + 6, rel(body, y, 4.2, 3.0, -6.0), CinematicPoint.mix(bodyP, aim, 0.14), f + 6, Ease.IN_OUT)
				.key(CONCENTRATE, rel(body, y, 3.8, 1.6, -3.6), CinematicPoint.mix(bodyP, aim, 0.05), f, Ease.IN_OUT)
				// concentration : avancée lente vers le bras armé
				.key(CONCENTRATE + 10, rel(body, y, 2.7, 0.8, 1.4), CinematicPoint.mix(fistP, bodyP, 0.5), f - 6, Ease.IN_OUT)
				.key(PEAK - 1, rel(body, y, 2.0, 0.7, 1.3), CinematicPoint.mix(fistP, bodyP, 0.3), f - 12, Ease.IN_OUT)
				// pression maximale : gros plan du poing (armé à hauteur de tête, côté gauche : la caméra se tient de ce côté,
				// sinon elle tombe dans la tête), puis du visage, de face
				.key(PEAK, rel(body, y, 1.9, 0.7, 1.25), CinematicPoint.mix(fistP, bodyP, 0.3), f - 13, Ease.LINEAR)
				.key(PEAK + 0.1F, rel(fist, y, -1.4, 0.4, 0.7), fistP, f - 18, Ease.LINEAR)   // coupe franche
				.key(SILENCE, rel(fist, y, -1.2, 0.35, 0.6), fistP, f - 22, Ease.OUT)
				.key(SILENCE + 0.1F, rel(eye, y, 0.25, 0.05, 1.75), eyeUp, f - 24, Ease.OUT)
				.key(STRIKE, rel(eye, y, 0.2, 0.03, 1.55), eyeUp, f - 26, Ease.LINEAR)
				// frappe : recul derrière l'épaule, dans l'axe du coup
				.key(STRIKE + 3, rel(body, y, 1.6, 3.0, -3.4), CinematicPoint.mix(bodyP, aim, 0.3), f + 8, -4.0F, Ease.OUT_EXPO)
				.key(RELEASE, rel(body, y, 1.5, 3.4, -4.0), CinematicPoint.mix(bodyP, aim, 0.3), f + 14, -6.0F, Ease.OUT)
				// onde : la caméra plonge un peu vers la zone visée
				.key(IMPACT, CinematicPoint.mix(rel(body, y, 2.4, 2.6, -6.0), CinematicPoint.fixed(target.add(0, 9, 0)), 0.18), aim,
						f + 18, -2.0F, Ease.IN)
				// impact : plan large, en hauteur, en retrait
				.key(IMPACT + 10, rel(body, y, 9.0, 6.0, -13.0), aimHigh, f + 22, 0.0F, Ease.OUT)
				.key(DESCENT - 1, rel(body, y, 12.0, 8.0, -15.0), aimHigh, f + 18, Ease.LINEAR)
				// descente : orbite autour du joueur
				.key(DESCENT + 5, orbit(body, y, 115.0F, -3.2F, 6.5, 0.6, DESCENT), bodyP, f + 4, Ease.IN_OUT)
				.key(LAND - 2, orbit(body, y, 115.0F, -3.2F, 5.5, 0.2, DESCENT), bodyP, f, Ease.LINEAR)
				// atterrissage, puis retour à la vue du joueur
				.key(LAND + 2, rel(body, y, 2.4, 0.2, 3.0), t -> body.apply(t).add(0, -0.3, 0), f, Ease.OUT)
				.key(LENGTH, handOver(p, firstPerson), lookAhead(p), f, Ease.IN_OUT)
				.lockControls(true)
				.hideHud(true)
				.collisionRadius(0.3)
				.build();
		CinematicCamera.play(tl, c.start, bodyP, null);
	}

	public static void stop() {
		CinematicCamera.stop();
	}

	private static float frac(float t) {
		return t - Mth.floor(t);
	}

	private static CinematicPoint rel(java.util.function.Function<Float, Vec3> anchor, float yaw, double right, double up, double fwd) {
		return CinematicPoint.relativeT(anchor, yaw, right, up, fwd);
	}

	/** Orbite autour d'un ancrage mobile (angle en degrés ajouté au cap, qui tourne de speed degrés par tick). */
	private static CinematicPoint orbit(java.util.function.Function<Float, Vec3> anchor, float yaw, float start, float speed,
			double radius, double up, float t0) {
		return t -> {
			float a = (yaw + start + speed * (t - t0)) * Mth.DEG_TO_RAD;
			return anchor.apply(t).add(-Mth.sin(a) * radius, up, Mth.cos(a) * radius);
		};
	}

	/** Dernière image : là où sera la caméra du joueur (ses yeux, ou derrière lui en vue extérieure). */
	private static CinematicPoint handOver(LocalPlayer p, boolean firstPerson) {
		return t -> {
			Vec3 eye = p.getEyePosition(frac(t));
			return eye.subtract(p.getViewVector(frac(t)).scale(firstPerson ? 0.6 : 4.0));   // juste derrière la tête, pas dedans
		};
	}

	private static CinematicPoint lookAhead(LocalPlayer p) {
		return t -> p.getEyePosition(frac(t)).add(p.getViewVector(frac(t)).scale(10.0));
	}
}
