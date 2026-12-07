package minepiece.noah.client.magu;

import java.util.function.Function;
import minepiece.noah.ability.magu.MaguState;
import minepiece.noah.client.cinematic.CameraShake;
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
 * Courte cinématique (≈ 3,6 s) du Ryusei Kazan, pour le lanceur seulement (les autres le voient depuis leur caméra), et
 * seulement si /confort cinematiques est actif. Plans, calés sur MaguState (RK_TRANSFORM 20, RK_GROW 34) :
 * <pre>
 *   0-18    devant le joueur et en contrebas : jambes écartées, les bras se transforment, la fumée monte
 *   18-44   orbite lente autour de lui pendant que les poings géants se forment ; premiers coups vers le ciel (34)
 *   44-56   derrière lui, au ras du sol, regard vers le ciel : les poings montent dans les nuages
 *   56-63   recul en hauteur, plan large sur la zone visée (le bombardement va tomber)
 *   63-72   plan large qui se resserre, puis coupe franche vers la vue du joueur (en vue extérieure : retour derrière lui) ;
 *           CinematicCamera rend ensuite la caméra, les contrôles et l'interface
 * </pre>
 * Rien ne change côté serveur : les coups, les dégâts et le rythme sont ceux de la technique.
 */
public final class MaguCinematic {
	static final int LENGTH = 72;
	private static long played = Long.MIN_VALUE;
	private static boolean ours;

	private MaguCinematic() {}

	/** Tick client : lance la cinématique au tout début du Ryusei Kazan du joueur local ; l'arrête si la technique cesse. */
	static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null) {
			return;
		}
		int kind = MaguState.kind(p);
		float el = MaguState.elapsed(p, 0);
		if (ours && CinematicCamera.active() && (kind != MaguState.RYUSEI || el < 0)) {
			CinematicCamera.stop();   // technique interrompue (mort, annulation) : la caméra revient aussitôt
		}
		if (ours && !CinematicCamera.active()) {
			ours = false;
		}
		if (kind != MaguState.RYUSEI || el < 0 || el > 3) {
			return;
		}
		long start = mc.level.getGameTime() - (long) Math.floor(el);
		if (start == played) {
			return;
		}
		played = start;
		ours = play(p, start);
	}

	private static boolean play(LocalPlayer p, long start) {
		Minecraft mc = Minecraft.getInstance();
		float y = p.getYRot();
		float f = mc.options.fov().get();
		boolean firstPerson = mc.options.getCameraType() == CameraType.FIRST_PERSON;
		Function<Float, Vec3> body = t -> p.getPosition(frac(t)).add(0, 1.0, 0);
		CinematicPoint bodyP = body::apply;
		CinematicPoint chest = t -> body.apply(t).add(0, 0.45, 0);
		Vec3 fwd = Vec3.directionFromRotation(0, y);
		CinematicPoint sky = t -> body.apply(t).add(fwd.scale(3)).add(0, 16, 0);
		CinematicPoint zone = t -> body.apply(t).add(fwd.scale(16)).add(0, 4, 0);
		CinematicTimeline.Builder b = CinematicTimeline.builder(LENGTH)
				// devant et en contrebas : la transformation des bras, vue d'en bas (le joueur domine)
				.key(0, rel(body, y, 0.9, -0.75, 3.6), chest, f - 6, Ease.LINEAR)
				.key(18, rel(body, y, 0.7, -0.8, 2.7), chest, f - 10, Ease.IN_OUT)
				// orbite autour de lui : les poings se forment, les premiers coups partent vers le ciel
				.key(30, orbit(body, y, 40.0F, 4.2F, 3.0, -0.55, 18), chest, f - 6, Ease.IN_OUT)
				.key(42, orbit(body, y, 40.0F, 4.2F, 3.3, -0.45, 18), CinematicPoint.mix(chest, sky, 0.35), f, Ease.LINEAR)
				// derrière lui, au ras du sol, regard vers le ciel : les poings montent dans les nuages
				.key(50, rel(body, y, 1.6, -0.55, -2.4), sky, f + 10, Ease.IN_OUT)
				.key(56, rel(body, y, 1.9, -0.35, -2.9), sky, f + 12, Ease.LINEAR)
				// recul en hauteur : la zone qui va être bombardée
				.key(63, rel(body, y, 3.0, 3.6, -6.5), zone, f + 14, Ease.IN_OUT)
				.event(MaguState.RK_GROW, () -> CameraShake.shake(0.8F, 6))
				.lockControls(true)
				.hideHud(true)
				.collisionRadius(0.3);
		if (firstPerson) {
			// fin sur le plan large (lente poussée), puis coupe franche vers les yeux du joueur : un trajet vers la tête
			// traverserait le crâne ou les poings géants levés au-dessus de lui
			b.key(LENGTH, rel(body, y, 2.6, 3.2, -5.4), zone, f + 10, Ease.OUT);
		} else {
			b.key(LENGTH, behind(p), lookAhead(p), f, Ease.IN_OUT);
		}
		CinematicTimeline tl = b.build();
		return CinematicCamera.play(tl, start, bodyP, null);
	}

	private static float frac(float t) {
		return t - Mth.floor(t);
	}

	private static CinematicPoint rel(Function<Float, Vec3> anchor, float yaw, double right, double up, double fwd) {
		return CinematicPoint.relativeT(anchor, yaw, right, up, fwd);
	}

	/** Orbite autour d'un ancrage mobile (angle en degrés ajouté au cap, qui tourne de speed degrés par tick depuis t0). */
	private static CinematicPoint orbit(Function<Float, Vec3> anchor, float yaw, float start, float speed, double radius, double up, float t0) {
		return t -> {
			float a = (yaw + start + speed * (t - t0)) * Mth.DEG_TO_RAD;
			return anchor.apply(t).add(-Mth.sin(a) * radius, up, Mth.cos(a) * radius);
		};
	}

	/** Vue extérieure : la dernière image est là où sera la caméra du joueur (derrière lui). */
	private static CinematicPoint behind(LocalPlayer p) {
		return t -> p.getEyePosition(frac(t)).subtract(p.getViewVector(frac(t)).scale(4.0));
	}

	private static CinematicPoint lookAhead(LocalPlayer p) {
		return t -> p.getEyePosition(frac(t)).add(p.getViewVector(frac(t)).scale(10.0));
	}
}
