package minepiece.noah.client.giraffe;

import static minepiece.noah.ability.giraffe.GiraffeAnim.AMANE_BLADE_RANGE;
import static minepiece.noah.ability.giraffe.GiraffeAnim.AMANE_BLADE_SPEED;
import static minepiece.noah.ability.giraffe.GiraffeAnim.AMANE_RELEASE;
import static minepiece.noah.ability.giraffe.GiraffeAnim.AMANE_TICKS;

import java.util.function.Function;

import minepiece.noah.ability.giraffe.GiraffeAnim;
import minepiece.noah.ability.giraffe.GiraffeState;
import minepiece.noah.client.cinematic.CameraShake;
import minepiece.noah.client.cinematic.CinematicCamera;
import minepiece.noah.client.cinematic.CinematicKeyframe.Ease;
import minepiece.noah.client.cinematic.CinematicPoint;
import minepiece.noah.client.cinematic.CinematicTimeline;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Cinématique du Rankyaku « Amane Dachi » (V), pour le lanceur seulement (les autres le voient depuis leur propre caméra) :
 * Kaku tourne de plus en plus vite puis lâche une énorme lame tranchante, comme contre Zoro. Plans, calés sur GiraffeAnim
 * (temps depuis le lancement, en ticks) :
 * <pre>
 *   0-10    trois quarts face, au ras du sol : il bascule sur la main (la girafe se dresse sur ses pattes avant)
 *   10-26   orbite basse à contre-sens de la rotation : le tourbillon se forme
 *   26-40   la caméra monte : plan large au-dessus du tourbillon, la rotation s'emballe
 *   40-44   coupe franche, gros plan des jambes qui se ferment ; le cadre se resserre
 *   44      coupe franche derrière lui, dans l'axe de la lame : le cercle s'ouvre, secousse
 *   47-64   la caméra poursuit la grande lame jusqu'à ce qu'elle s'arrête : derrière et au-dessus, ou au ras
 *           du sol dans la bande qu'elle vient de trancher si des arbres ou des toits couvrent son trajet
 *   64-68   on reste sur l'impact (mur fissuré, ou fin de portée)
 *   68-78   coupe franche : plan large qui revient vers lui (entaille au sol, il retombe sur ses pieds)
 *   78-84   retour à la vue du joueur (à la 1re personne : coupe franche vers ses yeux à la fin)
 * </pre>
 * Les points suivent le joueur (interpolé à l'image) et la lame (reçue du serveur, sinon prévue) ; la caméra ne traverse
 * pas les blocs (vérifié depuis le joueur, puis depuis la lame pendant la poursuite).
 */
public final class GiraffeCinematic {
	public static final int LENGTH = AMANE_TICKS + 6;
	/** Poursuite de la lame en terrain dégagé : hauteur au-dessus d'elle ; hauteur des obstacles cherchés au-dessus de la bande. */
	private static final double CHASE_UP = 2.8;
	private static final int CHASE_SCAN = 5;

	private GiraffeCinematic() {}

	public static boolean play(LocalPlayer p, GiraffeState gs) {
		Minecraft mc = Minecraft.getInstance();
		float y = gs.yaw();
		float f = mc.options.fov().get();
		boolean firstPerson = mc.options.getCameraType() == CameraType.FIRST_PERSON;
		int form = gs.form();
		double k = (form == GiraffeAnim.GIRAFFE ? 1.6 : 1.0) * p.getScale();
		double ringY = GiraffeAnim.amaneRingY(form, p.getScale());
		double bladeY = GiraffeAnim.amaneBladeY(form, p.getScale());
		long start = gs.animStart();
		float r = AMANE_RELEASE;
		Vec3 fwd = GiraffeAnim.forward(y), right = GiraffeAnim.right(y);
		Vec3 origin = p.position();

		Function<Float, Vec3> feet = t -> p.getPosition(frac(t));
		Function<Float, Vec3> body = t -> feet.apply(t).add(0, 0.9 * k, 0);
		CinematicPoint bodyP = body::apply;
		CinematicPoint legsP = t -> feet.apply(t).add(0, ringY + 0.1 * k, 0);
		// pointe de la grande lame à l'instant t (telle que reçue du serveur, sinon prévue : portée maximale)
		Function<Float, Vec3> tip = t -> {
			GiraffeFx.LocalBlade b = GiraffeFx.localBlade(start);
			Vec3 s = b != null ? b.start() : origin.add(0, bladeY, 0).add(fwd.scale(0.8));
			Vec3 d = b != null ? b.dir() : fwd;
			double len = b != null ? b.len() : AMANE_BLADE_RANGE;
			return s.add(d.scale(Math.min(len, AMANE_BLADE_SPEED * Math.max(0.0F, t - r))));
		};
		// poursuite : en terrain dégagé, derrière et au-dessus de la lame ; si des arbres ou des toits couvrent son trajet, au ras
		// du sol, dans la bande qu'elle vient de trancher (rien n'y reste pour boucher la vue). Décidé une fois, à sa réception.
		int[] mode = {0};
		Function<Float, Boolean> low = t -> {
			if (mode[0] == 0) {
				GiraffeFx.LocalBlade b = GiraffeFx.localBlade(start);
				if (b == null) {
					return false;
				}
				mode[0] = covered(mc, b, right) ? 2 : 1;
			}
			return mode[0] == 2;
		};
		// hauteur dans la bande tranchée (un bloc de haut, celui de la lame), par rapport à la lame
		Function<Vec3, Double> band = q -> Mth.floor(q.y) + 0.6 - q.y;
		CinematicPoint chase = t -> {
			Vec3 q = tip.apply(t);
			return low.apply(t) ? q.subtract(fwd.scale(6.5)).add(right.scale(1.6)).add(0, band.apply(q), 0)
					: q.subtract(fwd.scale(8.5)).add(right.scale(3.4)).add(0, CHASE_UP, 0);
		};
		CinematicPoint ahead = t -> tip.apply(t).add(fwd.scale(5.0)).add(0, -0.3, 0);
		CinematicPoint behindAim = t -> origin.add(0, ringY, 0).add(fwd.scale(14.0));
		// point sûr pour la collision : le joueur, puis la lame pendant la poursuite
		CinematicPoint pivot = t -> {
			if (t < r + 4 || t >= r + 24) {
				return body.apply(t);
			}
			Vec3 q = tip.apply(t);
			// un peu derrière la pointe : la bande y est déjà tranchée
			return low.apply(t) ? q.subtract(fwd.scale(1.5)).add(0, band.apply(q), 0) : q.add(0, 1.6, 0);
		};

		CinematicTimeline tl = CinematicTimeline.builder(LENGTH)
				// bascule : trois quarts face, bas
				.key(0, rel(body, y, 2.2 * k, -0.25 * k, 3.4 * k), bodyP, f - 4, Ease.LINEAR)
				.key(9, rel(body, y, 2.6 * k, -0.35 * k, 3.9 * k), bodyP, f - 6, Ease.IN_OUT)
				// le tourbillon se forme : orbite basse à contre-sens de la rotation
				.key(12, orbit(body, y, 40.0F, -7.0F, 4.4 * k, -0.2 * k, 12), bodyP, f - 2, Ease.IN_OUT)
				.key(26, orbit(body, y, 40.0F, -7.0F, 4.0 * k, 0.0, 12), bodyP, f, Ease.LINEAR)
				// la rotation s'emballe : la caméra monte, plan large au-dessus
				.key(38, rel(body, y, -5.0 * k, 5.2 * k, 5.5 * k), CinematicPoint.mix(bodyP, legsP, 0.5), f + 10, Ease.IN_OUT)
				.key(39.9F, rel(body, y, -5.3 * k, 5.5 * k, 5.8 * k), CinematicPoint.mix(bodyP, legsP, 0.5), f + 10, Ease.LINEAR)
				// coupe franche : gros plan des jambes qui se ferment, le cadre se resserre
				.key(40, rel(feet, y, 1.7 * k, ringY + 0.9 * k, 2.5 * k), legsP, f - 8, Ease.LINEAR)
				.key(r - 0.1F, rel(feet, y, 1.35 * k, ringY + 0.7 * k, 2.05 * k), legsP, f - 16, Ease.LINEAR)
				// lâcher : coupe franche derrière lui, dans l'axe de la lame ; le cercle s'ouvre
				.key(r, rel(feet, y, 1.1 * k, ringY + 1.0 * k, -4.6 * k), behindAim, f + 18, -3.0F, Ease.LINEAR)
				.key(r + 3, rel(feet, y, 1.7 * k, ringY + 1.7 * k, -6.2 * k), ahead, f + 14, -2.0F, Ease.OUT_EXPO)
				// la caméra poursuit la grande lame
				.key(r + 7, chase, ahead, f + 8, -1.0F, Ease.IN_OUT)
				.key(r + 20, chase, ahead, f + 6, 0.0F, Ease.LINEAR)
				// elle s'arrête (mur, portée) : on reste sur l'impact
				.key(r + 23.9F, chase, ahead, f + 4, 0.0F, Ease.LINEAR)
				// coupe franche : plan large qui revient vers lui (la caméra ne retraverse pas les arbres tranchés)
				.key(r + 24, t -> feet.apply(t).add(fwd.scale(10.0 * k)).add(right.scale(6.0 * k)).add(0, 3.2 * k, 0), bodyP, f + 4, Ease.LINEAR)
				.key(r + 29, t -> feet.apply(t).add(fwd.scale(8.0 * k)).add(right.scale(6.5 * k)).add(0, 2.6 * k, 0), bodyP, f + 2, Ease.IN_OUT)
				// derrière lui, à droite : le retour à sa vue ne traverse pas le corps
				.key(AMANE_TICKS, rel(body, y, 2.6 * k, 1.2 * k, -4.2 * k), bodyP, f, Ease.IN_OUT)
				// retour à la vue du joueur : derrière lui en vue extérieure ; à la 1re personne, la fin est une coupe franche vers
				// ses yeux (en vue extérieure, la caméra traverserait le long cou pour les rejoindre)
				.key(LENGTH, firstPerson ? rel(body, y, 2.2 * k, 1.1 * k, -3.6 * k) : handOver(p), firstPerson ? bodyP : lookAhead(p), f, Ease.IN_OUT)
				.event(r, () -> CameraShake.shake(1.4F, 12))
				.event(r + 6, () -> CameraShake.shake(0.5F, 14))
				.lockControls(true)
				.hideHud(true)
				.collisionRadius(0.3)
				.build();
		return CinematicCamera.play(tl, start, pivot, null);
	}

	public static void stop() {
		CinematicCamera.stop();
	}

	/**
	 * Vrai si un bloc solide (arbre, toit) se trouve au-dessus de la bande tranchée, là où passerait la poursuite haute :
	 * le long du trajet de la lame, d'un bloc à gauche à 4,5 à droite, jusqu'à 9 blocs derrière son départ.
	 */
	private static boolean covered(Minecraft mc, GiraffeFx.LocalBlade b, Vec3 right) {
		if (mc.level == null) {
			return false;
		}
		int y0 = Mth.floor(b.start().y) + 1;
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (double d = -9.0; d <= b.len() - 0.5; d += 1.0) {
			for (double s = -1.0; s <= 4.5; s += 1.0) {
				Vec3 q = b.start().add(b.dir().scale(d)).add(right.scale(s));
				for (int yy = y0; yy <= y0 + CHASE_SCAN; yy++) {
					m.set(Mth.floor(q.x), yy, Mth.floor(q.z));
					BlockState st = mc.level.getBlockState(m);
					if (!st.isAir() && !st.getCollisionShape(mc.level, m).isEmpty()) {
						return true;
					}
				}
			}
		}
		return false;
	}

	private static float frac(float t) {
		return t - Mth.floor(t);
	}

	private static CinematicPoint rel(Function<Float, Vec3> anchor, float yaw, double right, double up, double fwd) {
		return CinematicPoint.relativeT(anchor, yaw, right, up, fwd);
	}

	/** Orbite autour d'un ancrage mobile (angle en degrés ajouté au cap, qui tourne de speed degrés par tick). */
	private static CinematicPoint orbit(Function<Float, Vec3> anchor, float yaw, float start, float speed, double radius, double up, float t0) {
		return t -> {
			float a = (yaw + start + speed * (t - t0)) * Mth.DEG_TO_RAD;
			return anchor.apply(t).add(-Mth.sin(a) * radius, up, Mth.cos(a) * radius);
		};
	}

	/** Dernière image en vue extérieure : là où sera la caméra du joueur, derrière lui. */
	private static CinematicPoint handOver(LocalPlayer p) {
		return t -> {
			Vec3 eye = p.getEyePosition(frac(t));
			return eye.subtract(p.getViewVector(frac(t)).scale(4.0));
		};
	}

	private static CinematicPoint lookAhead(LocalPlayer p) {
		return t -> p.getEyePosition(frac(t)).add(p.getViewVector(frac(t)).scale(10.0));
	}
}
