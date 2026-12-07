package minepiece.noah.client.cinematic;

import java.util.List;

import minepiece.noah.client.ComfortConfig;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * Caméra cinématique réutilisable (attaques ultimes). Une seule cinématique à la fois, pour le joueur local seulement :
 * les autres joueurs voient l'attaque depuis leur propre caméra. Pendant la cinématique :
 * <ul>
 *   <li>la caméra suit les images clés (courbes de Catmull-Rom + easing, champ de vision, roulis), plus les secousses ;</li>
 *   <li>elle ne traverse jamais les blocs : si un obstacle coupe la ligne entre le pivot (le personnage) et la caméra, elle
 *       se rapproche ;</li>
 *   <li>le joueur passe en vue extérieure (son corps est dessiné), ses touches et sa souris sont ignorées, l'interface de
 *       jeu est masquée (bandes noires de cinéma) ;</li>
 *   <li>le monde n'est jamais mis en pause.</li>
 * </ul>
 * Tout est rendu (vue, contrôles, interface) à la fin, à l'interruption, à la mort, au changement de monde ou à la
 * déconnexion. Désactivable : option de confort « cinematiques » (play refuse alors de jouer).
 */
public final class CinematicCamera {
	/** Une image de caméra calculée : position, orientation (degrés), champ de vision. */
	public record Shot(double x, double y, double z, float yaw, float pitch, float roll, float fov) {}

	private static CinematicTimeline timeline;
	private static CinematicPoint pivot;
	private static long start;
	private static int nextEvent;
	private static Runnable onStop;
	private static CameraType previousType;
	private static boolean changedType;
	private static ResourceKey<Level> dimension;
	/** Entrée / sortie des bandes de cinéma (0..1). */
	private static float bars, barsO;

	private CinematicCamera() {}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(CinematicCamera::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> stop());
		for (Identifier id : List.of(VanillaHudElements.HOTBAR, VanillaHudElements.CROSSHAIR, VanillaHudElements.HEALTH_BAR,
				VanillaHudElements.ARMOR_BAR, VanillaHudElements.FOOD_BAR, VanillaHudElements.AIR_BAR, VanillaHudElements.MOUNT_HEALTH,
				VanillaHudElements.INFO_BAR, VanillaHudElements.EXPERIENCE_LEVEL, VanillaHudElements.INFO_BAR_FOREGROUND,
				VanillaHudElements.HELD_ITEM_TOOLTIP, VanillaHudElements.MOB_EFFECTS)) {
			HudElementRegistry.replaceElement(id, old -> (g, delta) -> {
				if (!hidesHud()) {
					old.extractRenderState(g, delta);
				}
			});
		}
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, minepiece.noah.MinePiece.id("cinematic_bars"), CinematicCamera::bars);
		// les interfaces du mod (Haki, fruits, styles) se cachent aussi ; enregistrées par chacun à son init, donc enveloppées
		// une fois le jeu lancé. galaxy_hud se gère seul (il dessine aussi les flashs de la cinématique).
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
			for (String id : List.of("haki_hud", "suke_hud", "ishi_hud", "wado_hud", "yami_reserve", "yami_black_sun", "clash_hud")) {
				try {
					HudElementRegistry.replaceElement(minepiece.noah.MinePiece.id(id), old -> (g, delta) -> {
						if (!hidesHud()) {
							old.extractRenderState(g, delta);
						}
					});
				} catch (IllegalArgumentException absent) {
					// élément retiré ou renommé : rien à cacher
				}
			}
		});
	}

	/**
	 * Joue une cinématique qui commence au temps de jeu start (ticks du monde client). pivot : point sûr (le personnage)
	 * depuis lequel on vérifie que la caméra ne traverse pas les blocs. onStop : appelé une fois quand elle s'arrête (fin,
	 * interruption). Renvoie false si les cinématiques sont désactivées (rien n'est changé).
	 */
	public static boolean play(CinematicTimeline tl, long startGameTime, CinematicPoint pivotPoint, Runnable stopAction) {
		Minecraft mc = Minecraft.getInstance();
		if (!ComfortConfig.get().cinematics || mc.level == null || mc.player == null) {
			return false;
		}
		if (timeline != null) {
			stop();
		}
		timeline = tl;
		pivot = pivotPoint;
		start = startGameTime;
		nextEvent = 0;
		onStop = stopAction;
		dimension = mc.level.dimension();
		previousType = mc.options.getCameraType();
		changedType = previousType != CameraType.THIRD_PERSON_BACK;
		if (changedType) {
			mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);   // le corps du joueur est dessiné
		}
		return true;
	}

	public static boolean active() {
		return timeline != null;
	}

	public static boolean locksControls() {
		return timeline != null && timeline.lockControls;
	}

	public static boolean hidesHud() {
		return timeline != null && timeline.hideHud;
	}

	/** Temps de la cinématique (ticks, fractions comprises), -1 si aucune. */
	public static float time(float partial) {
		Minecraft mc = Minecraft.getInstance();
		if (timeline == null || mc.level == null) {
			return -1.0F;
		}
		return mc.level.getGameTime() - start + partial;
	}

	/** Arrête la cinématique en cours et rend tout (vue, contrôles, interface). Sans effet s'il n'y en a pas. */
	public static void stop() {
		if (timeline == null) {
			return;
		}
		timeline = null;
		pivot = null;
		Minecraft mc = Minecraft.getInstance();
		if (changedType && mc.options.getCameraType() == CameraType.THIRD_PERSON_BACK) {
			mc.options.setCameraType(previousType);
		}
		changedType = false;
		Runnable r = onStop;
		onStop = null;
		if (r != null) {
			r.run();
		}
	}

	private static void tick(Minecraft mc) {
		barsO = bars;
		bars = Mth.approach(bars, hidesHud() ? 1.0F : 0.0F, 0.2F);
		if (mc.isPaused()) {
			return;
		}
		CameraShake.tick();
		if (timeline == null) {
			return;
		}
		if (mc.level == null || mc.player == null || !mc.player.isAlive() || !mc.level.dimension().equals(dimension)) {
			stop();
			return;
		}
		float t = mc.level.getGameTime() - start;
		while (timeline != null && nextEvent < timeline.events.size() && timeline.events.get(nextEvent).time() <= t) {
			timeline.events.get(nextEvent++).action().run();
		}
		if (timeline != null && t > timeline.length) {
			stop();
		}
	}

	private static boolean continuous(CinematicKeyframe from, CinematicKeyframe to) {
		return to.time() - from.time() >= 2.0F && to.ease() != CinematicKeyframe.Ease.OUT_EXPO;
	}

	/** Image de la caméra à cet instant, ou null s'il n'y a pas de cinématique. */
	public static Shot shot(float partial) {
		Minecraft mc = Minecraft.getInstance();
		if (timeline == null || mc.level == null) {
			return null;
		}
		List<CinematicKeyframe> k = timeline.keys;
		float t = Mth.clamp(time(partial), k.get(0).time(), k.get(k.size() - 1).time());
		int i = 0;
		while (i < k.size() - 2 && k.get(i + 1).time() <= t) {
			i++;
		}
		CinematicKeyframe a = k.get(i), b = k.get(i + 1);
		float s = b.time() > a.time() ? (t - a.time()) / (b.time() - a.time()) : 1.0F;
		float e = b.ease().apply(s);
		// voisins de la courbe : seulement s'ils prolongent le même mouvement. Une coupe (clés très proches) ou un coup de
		// fouet (OUT_EXPO) appartient à un autre plan : sinon la courbe déborde et le cadre glisse (le visage sortait du
		// gros plan, tiré par la plongée suivante).
		CinematicKeyframe ka = i > 0 && continuous(k.get(i - 1), a) ? k.get(i - 1) : a;
		CinematicKeyframe kb = i + 2 < k.size() && continuous(b, k.get(i + 2)) ? k.get(i + 2) : b;
		Vec3 pos = catmullRom(ka.position().at(t), a.position().at(t), b.position().at(t), kb.position().at(t), e);
		Vec3 look = catmullRom(ka.target().at(t), a.target().at(t), b.target().at(t), kb.target().at(t), e);
		pos = unblock(mc, pivot != null ? pivot.at(t) : look, pos, timeline.collisionRadius);
		Vec3 d = look.subtract(pos);
		double horiz = Math.sqrt(d.x * d.x + d.z * d.z);
		float yaw = (float) (Mth.atan2(-d.x, d.z) * Mth.RAD_TO_DEG);
		float pitch = (float) (-Mth.atan2(d.y, horiz) * Mth.RAD_TO_DEG);
		float roll = Mth.lerp(e, a.roll(), b.roll());
		float[] sh = CameraShake.offsets(partial);
		if (sh != null) {
			yaw += sh[0];
			pitch += sh[1];
			roll += sh[2];
		}
		return new Shot(pos.x, pos.y, pos.z, yaw, Mth.clamp(pitch, -90.0F, 90.0F), roll, Mth.lerp(e, a.fov(), b.fov()));
	}

	private static Vec3 catmullRom(Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, float t) {
		float t2 = t * t, t3 = t2 * t;
		return new Vec3(
				cr(p0.x, p1.x, p2.x, p3.x, t, t2, t3),
				cr(p0.y, p1.y, p2.y, p3.y, t, t2, t3),
				cr(p0.z, p1.z, p2.z, p3.z, t, t2, t3));
	}

	private static double cr(double p0, double p1, double p2, double p3, float t, float t2, float t3) {
		return 0.5 * (2 * p1 + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 + (-p0 + 3 * p1 - 3 * p2 + p3) * t3);
	}

	/** La caméra ne traverse pas les blocs : rapprochée du pivot si un obstacle coupe la ligne. */
	private static Vec3 unblock(Minecraft mc, Vec3 from, Vec3 to, double radius) {
		Vec3 d = to.subtract(from);
		double len = d.length();
		if (len < 1.0E-3) {
			return to;
		}
		Vec3 dir = d.scale(1.0 / len);
		Vec3 end = to.add(dir.scale(radius));
		BlockHitResult hit = mc.level.clip(new ClipContext(from, end, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty()));
		if (hit.getType() == HitResult.Type.MISS) {
			return to;
		}
		double safe = Math.max(0.2, hit.getLocation().distanceTo(from) - radius);
		return from.add(dir.scale(Math.min(len, safe)));
	}

	/** Bandes noires de cinéma, en haut et en bas de l'écran. */
	private static void bars(GuiGraphicsExtractor g, DeltaTracker delta) {
		float k = Mth.lerp(delta.getGameTimeDeltaPartialTick(false), barsO, bars);
		if (k <= 0.001F) {
			return;
		}
		int h = Math.round(g.guiHeight() * 0.085F * k);
		g.fill(0, 0, g.guiWidth(), h, 0xFF000000);
		g.fill(0, g.guiHeight() - h, g.guiWidth(), g.guiHeight(), 0xFF000000);
	}
}
