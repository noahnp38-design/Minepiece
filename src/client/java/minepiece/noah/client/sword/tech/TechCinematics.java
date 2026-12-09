package minepiece.noah.client.sword.tech;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import minepiece.noah.MinePiece;

import minepiece.noah.client.cinematic.CinematicCamera;
import minepiece.noah.client.cinematic.CinematicKeyframe.Ease;
import minepiece.noah.client.cinematic.CinematicPoint;
import minepiece.noah.client.cinematic.CinematicTimeline;
import minepiece.noah.sword.tech.TechDef;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Cinématiques des attaques ultimes d'épéiste, pour le lanceur seulement (les autres joueurs voient la technique depuis
 * leur propre caméra), avec le moteur du Galaxy Impact : CinematicTimeline (images clés, coupes franches à 0,1 tick
 * d'écart) et CinematicCamera (courbes, collisions avec les blocs, bandes noires, interface cachée, secousses des
 * effets). Choisie par le champ "cutscene" de la fiche ; calée sur sa chronologie (ticks de la technique). Désactivable
 * avec /confort cinematiques.
 * <pre>
 * Shi Shishi Sonson (60 ticks, traversée 27-30, coupe 29, claquement 58)
 *   0-9     trois quarts face, au ras du sol : il se ramasse
 *   9-18    plan serré de la main sur la poignée (hanche gauche)
 *   18-26   plan rapproché bas, de face, le cadre se resserre
 *   26-31   plan fixe de côté au milieu de la trajectoire : il traverse le cadre
 *   31-46   devant lui, dos aux cibles : la trajectoire derrière, lent recul
 *   46-58   gros plan du rengainage, très lent
 *   58-63   claquement : plan large depuis le bout de la trajectoire, la coupe apparaît
 * Rashomon (60 ticks, traversée 28-31, deux coupes 30, claquements 51 et 57)
 *   0-24    lente orbite du côté droit vers l'avant pendant la concentration
 *   24-28   plan rapproché bas de trois quarts, les mains sur les poignées
 *   28-36   plan fixe lointain de côté, en hauteur : les deux coupes verticales se dressent
 *   36-51   contre-plongée de face, dos aux cibles
 *   51-57   plan serré de la main droite qui rengaine, glissement vers la gauche
 *   57-61   second claquement : plan large en hauteur, la porte s'ouvre sur la trajectoire
 * Sanzen Sekai (70 ticks) : caméra posée et animée dans Blender (tools/blender/sanzen_sekai/sz_camera.py, 7 plans),
 *   exportée image par image (60 i/s) dans sword_tech/camera/sanzen_sekai.json : position et cible relatives aux pieds
 *   du joueur dans le cap du lancer, fov vertical, roulis. Rejouée telle quelle (3 clés par tick, coupes franches aux
 *   images de "cuts"), puis fondu vers la vue du joueur sur les 3 derniers ticks.
 * </pre>
 * Puis retour en douceur à la vue du joueur (yeux, ou derrière lui en vue extérieure). Tous les points mobiles suivent
 * le joueur interpolé à l'image ; les plans fixes sont posés depuis le point de départ et le cap du lancer.
 */
public final class TechCinematics {
	private TechCinematics() {}

	public static void init() {}

	public static void play(TechClient.Active a) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		String id = a.def().cutscene();
		if (id == null || p == null || mc.level == null || a.entity() != p.getId()) return;
		Ctx c = new Ctx(a, p, mc);
		CinematicTimeline tl = switch (id) {
			case "shi_shishi_sonson" -> shiShishiSonson(c);
			case "rashomon" -> rashomon(c);
			case "sanzen_sekai" -> sanzenSekai(c);
			default -> null;
		};
		if (tl != null) CinematicCamera.play(tl, a.start(), c.bodyP, null);
	}

	/** Repères communs : ancrages sur le joueur, point de départ, cap, longueur de la traversée. */
	private static final class Ctx {
		final LocalPlayer p;
		final float y, f;
		final boolean firstPerson;
		final Vec3 o, fwd, right;
		final double dist;
		final Function<Float, Vec3> body, eye, hip, feet;
		final CinematicPoint bodyP, eyeP, hipP, chestP, pathMid, pathHigh;

		Ctx(TechClient.Active a, LocalPlayer p, Minecraft mc) {
			this.p = p;
			this.y = a.yaw();
			this.f = mc.options.fov().get();
			this.firstPerson = mc.options.getCameraType() == CameraType.FIRST_PERSON;
			this.o = p.position();
			float r = this.y * Mth.DEG_TO_RAD;
			this.fwd = new Vec3(-Mth.sin(r), 0, Mth.cos(r));
			this.right = new Vec3(-this.fwd.z, 0, this.fwd.x);
			this.dist = a.def().moves().stream().filter(m -> m.type() == TechDef.MoveType.DASH).mapToDouble(TechDef.Move::distance)
					.findFirst().orElse(8.0);
			this.body = t -> p.getPosition(frac(t)).add(0, 1.0, 0);
			this.eye = t -> p.getPosition(frac(t)).add(0, 1.55, 0);
			this.hip = t -> p.getPosition(frac(t)).add(0, 0.85, 0);
		this.feet = t -> p.getPosition(frac(t));
			this.bodyP = this.body::apply;
			this.eyeP = this.eye::apply;
			this.hipP = this.hip::apply;
			this.chestP = t -> p.getPosition(frac(t)).add(0, 1.2, 0);
			this.pathMid = this.at(0, 1.1, this.dist * 0.45);
			this.pathHigh = this.at(0, 2.4, this.dist * 0.45);
		}

		/** Point fixe depuis le départ : right à droite, up en haut, forward devant (dans le cap du lancer). */
		CinematicPoint at(double r, double u, double fw) {
			Vec3 v = this.o.add(this.right.scale(r)).add(0, u, 0).add(this.fwd.scale(fw));
			return CinematicPoint.fixed(v);
		}

		/** Décalage depuis un ancrage mobile, dans le cap du lancer. */
		CinematicPoint rel(Function<Float, Vec3> anchor, double r, double u, double fw) {
			return CinematicPoint.relativeT(anchor, this.y, r, u, fw);
		}

		/** Orbite autour du corps : angle (degrés, ajouté au cap, 0 = devant) qui tourne de speed degrés par tick depuis t0. */
		CinematicPoint orbit(float start, float speed, double radius, double up, float t0) {
			return t -> {
				float an = (this.y + start + speed * (t - t0)) * Mth.DEG_TO_RAD;
				return this.body.apply(t).add(-Mth.sin(an) * radius, up, Mth.cos(an) * radius);
			};
		}

		/** Plan d'épaule : derrière l'épaule droite, un peu au-dessus de la tête, dans le cap du lancer. */
		CinematicPoint shoulder(double back) {
			return rel(this.eye, 0.7, 0.4, -back);
		}

		/**
		 * Dernière image. Vue extérieure : là où sera la caméra du joueur. Vue à la première personne : plan d'épaule
		 * rapproché, puis coupe franche vers ses yeux à l'arrêt (rejoindre les yeux en glissant ferait traverser
		 * l'arrière de la tête, qui remplirait l'écran).
		 */
		CinematicPoint handOver() {
			if (this.firstPerson) return rel(this.eye, 0.55, 0.3, -1.6);
			return t -> this.p.getEyePosition(frac(t)).subtract(this.p.getViewVector(frac(t)).scale(4.0));
		}

		CinematicPoint lookAhead() {
			return t -> this.p.getEyePosition(frac(t)).add(this.p.getViewVector(frac(t)).scale(10.0));
		}
	}

	private static CinematicTimeline shiShishiSonson(Ctx c) {
		float f = c.f, len = 68;
		double end = c.dist;
		return CinematicTimeline.builder(len)
				// préparation : trois quarts face, au ras du sol
				.key(0, c.rel(c.body, 2.2, -0.2, 3.0), c.bodyP, f - 4, Ease.LINEAR)
				.key(9, c.rel(c.body, 2.6, -0.4, 3.4), c.bodyP, f - 8, Ease.IN_OUT)
				// la main sur la poignée (le fourreau est à la hanche gauche)
				.key(9.1F, c.rel(c.hip, -1.6, 0.1, 1.3), c.hipP, f - 14, Ease.LINEAR)
				.key(18, c.rel(c.hip, -1.4, 0.05, 1.1), c.hipP, f - 18, Ease.LINEAR)
				// plan rapproché bas, de face : le corps ramassé, prêt à partir (le cadre se resserre)
				.key(18.1F, c.rel(c.body, -1.2, -0.2, 2.2), c.chestP, f - 14, Ease.LINEAR)
				.key(26, c.rel(c.body, -1.0, -0.25, 1.8), c.chestP, f - 22, Ease.IN)
				// dégainage éclair : plan fixe de côté au milieu de la trajectoire
				.key(26.1F, c.at(6.5, 0.9, end * 0.5), c.at(0, 1.0, end * 0.5), f + 10, Ease.LINEAR)
				.key(31, c.at(6.8, 1.1, end * 0.55), c.at(0, 1.0, end * 0.7), f + 12, Ease.OUT)
				// arrêt : devant lui, dos aux cibles, la trajectoire derrière ; lent recul
				.key(31.1F, c.rel(c.body, 1.0, 0.2, 3.4), CinematicPoint.mix(c.bodyP, c.pathMid, 0.3), f - 2, Ease.LINEAR)
				.key(46, c.rel(c.body, 1.3, 0.4, 4.2), CinematicPoint.mix(c.bodyP, c.pathMid, 0.3), f + 2, Ease.IN_OUT)
				// rengainage très lent
				.key(46.1F, c.rel(c.hip, -1.6, 0.15, 1.3), c.hipP, f - 16, Ease.LINEAR)
				.key(57.9F, c.rel(c.hip, -1.4, 0.1, 1.1), c.hipP, f - 20, Ease.IN)
				// claquement : plan large depuis le bout de la trajectoire, la coupe apparaît
				.key(58, c.at(3.0, 2.6, end + 4.5), c.pathMid, f + 14, Ease.LINEAR)
				.key(63, c.at(3.4, 3.0, end + 5.5), c.pathMid, f + 16, Ease.OUT)
				// retour : coupe sur un plan d'épaule, qui glisse vers la vue du joueur
				.key(63.1F, c.shoulder(2.8), c.lookAhead(), f, Ease.LINEAR)
				.key(len, c.handOver(), c.lookAhead(), f, Ease.IN_OUT)
				.lockControls(true)
				.hideHud(true)
				.collisionRadius(0.3)
				.build();
	}

	private static CinematicTimeline rashomon(Ctx c) {
		float f = c.f, len = 66;
		double end = c.dist;
		return CinematicTimeline.builder(len)
				// concentration : lente orbite de face
				.key(0, c.orbit(100, -2.5F, 3.4, 0.2, 0), c.bodyP, f - 2, Ease.LINEAR)
				.key(24, c.orbit(100, -2.5F, 3.0, 0.1, 0), c.bodyP, f - 8, Ease.IN_OUT)
				// plan rapproché bas, de trois quarts droit : les deux mains sur les poignées
				.key(24.1F, c.rel(c.body, 1.1, -0.2, 2.0), c.chestP, f - 16, Ease.LINEAR)
				.key(27.9F, c.rel(c.body, 0.9, -0.25, 1.6), c.chestP, f - 24, Ease.IN)
				// dégainage : plan fixe lointain de côté, en hauteur ; les deux coupes verticales se dressent
				.key(28, c.at(-8.5, 2.2, end * 0.5), c.at(0, 1.2, end * 0.5), f + 14, Ease.LINEAR)
				.key(36, c.at(-9.0, 2.6, end * 0.55), c.at(0, 1.6, end * 0.6), f + 16, Ease.OUT)
				// pause : contre-plongée de face, dos aux cibles
				.key(36.1F, c.rel(c.body, -1.4, -0.7, 2.8), CinematicPoint.mix(c.bodyP, c.pathHigh, 0.25), f + 4, Ease.LINEAR)
				.key(50.9F, c.rel(c.body, -1.2, -0.6, 2.4), CinematicPoint.mix(c.bodyP, c.pathHigh, 0.25), f, Ease.IN_OUT)
				// premier claquement (sabre droit) : la main droite, puis glissement vers la gauche
				.key(51, c.rel(c.hip, 1.5, 0.15, 1.2), c.hipP, f - 16, Ease.LINEAR)
				.key(56.9F, c.rel(c.hip, 0.6, 0.2, 1.5), c.hipP, f - 18, Ease.IN_OUT)
				// second claquement : la porte s'ouvre sur la trajectoire
				.key(57, c.at(-4.0, 3.5, end + 4.0), c.pathMid, f + 18, Ease.LINEAR)
				.key(61, c.at(-4.5, 4.0, end + 5.0), c.pathMid, f + 20, Ease.OUT)
				// retour : coupe sur un plan d'épaule, qui glisse vers la vue du joueur
				.key(61.1F, c.shoulder(2.8), c.lookAhead(), f, Ease.LINEAR)
				.key(len, c.handOver(), c.lookAhead(), f, Ease.IN_OUT)
				.lockControls(true)
				.hideHud(true)
				.collisionRadius(0.3)
				.build();
	}

	/** Fin de la caméra Blender : ensuite fondu vers la vue du joueur jusqu'à la fin de la technique. */
	private static final float SANZEN_HANDOVER = 67.0F, SANZEN_LEN = 70.0F;

	private static CinematicTimeline sanzenSekai(Ctx c) {
		CamTrack cam = CamTrack.get("sanzen_sekai");
		if (cam == null) return null;
		float per = 20.0F / cam.fps;   // ticks par image
		int last = Math.min(cam.frames.length - 1, Math.round(SANZEN_HANDOVER / per));
		CinematicTimeline.Builder b = CinematicTimeline.builder(SANZEN_LEN);
		for (int i = 0; i <= last; i++) {
			float t = i * per;
			// coupe franche : la dernière image du plan précédent tient jusqu'à l'instant de la coupe
			if (i > 0 && cam.cuts.contains(i)) camKey(b, c, cam.frames[i - 1], t - 0.01F);
			camKey(b, c, cam.frames[i], t);
		}
		return b.key(SANZEN_LEN, c.handOver(), c.lookAhead(), c.f, Ease.IN_OUT)
				.lockControls(true)
				.hideHud(true)
				.collisionRadius(0.3)
				.build();
	}

	private static void camKey(CinematicTimeline.Builder b, Ctx c, float[] r, float t) {
		b.key(t, c.rel(c.feet, r[0], r[1], r[2]), c.rel(c.feet, r[3], r[4], r[5]), r[6], r[7], Ease.LINEAR);
	}

	/**
	 * Caméra exportée de Blender (assets/minepiece/sword_tech/camera/&lt;id&gt;.json) : une ligne par image (fps images/s),
	 * [droite, haut, avant, cible droite, cible haut, cible avant, fov vertical, roulis], en blocs depuis les pieds du
	 * joueur dans le cap du lancer ; cuts : images où commence un nouveau plan.
	 */
	private static final class CamTrack {
		private static final Map<String, Optional<CamTrack>> CACHE = new ConcurrentHashMap<>();
		final int fps;
		final Set<Integer> cuts;
		final float[][] frames;

		private CamTrack(int fps, Set<Integer> cuts, float[][] frames) {
			this.fps = fps;
			this.cuts = cuts;
			this.frames = frames;
		}

		static CamTrack get(String id) {
			return CACHE.computeIfAbsent(id, CamTrack::load).orElse(null);
		}

		private static Optional<CamTrack> load(String id) {
			String path = "/assets/" + MinePiece.MOD_ID + "/sword_tech/camera/" + id + ".json";
			try (InputStream in = TechCinematics.class.getResourceAsStream(path)) {
				if (in == null) {
					MinePiece.LOGGER.warn("Caméra de technique absente : {}", path);
					return Optional.empty();
				}
				JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
				Set<Integer> cuts = new HashSet<>();
				if (o.has("cuts")) for (var e : o.getAsJsonArray("cuts")) cuts.add(e.getAsInt());
				JsonArray rows = o.getAsJsonArray("frames");
				float[][] frames = new float[rows.size()][8];
				for (int i = 0; i < rows.size(); i++) {
					JsonArray r = rows.get(i).getAsJsonArray();
					for (int k = 0; k < 8 && k < r.size(); k++) frames[i][k] = r.get(k).getAsFloat();
				}
				if (frames.length == 0) return Optional.empty();
				return Optional.of(new CamTrack(o.has("fps") ? o.get("fps").getAsInt() : 60, Set.copyOf(cuts), frames));
			} catch (Exception e) {
				MinePiece.LOGGER.error("Caméra de technique illisible : {}", path, e);
				return Optional.empty();
			}
		}
	}

	private static float frac(float t) {
		return t - Mth.floor(t);
	}
}
