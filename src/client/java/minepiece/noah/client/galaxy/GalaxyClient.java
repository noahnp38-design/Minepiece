package minepiece.noah.client.galaxy;

import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import minepiece.noah.ability.galaxy.GalaxyFxPayload;
import minepiece.noah.ability.galaxy.GalaxyStyle;
import minepiece.noah.ability.galaxy.GalaxyTimeline;
import minepiece.noah.client.cinematic.CameraShake;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Galaxy Style, côté client : page du style (touche R), recharges affichées, et suivi de chaque Galaxy Impact annoncé par
 * le serveur (départ, cible, hauteur, graine). Tout suit la même chronologie (GalaxyTimeline) : pose du joueur, effets
 * de chaque phase (GalaxyCasterFx), impact au sol (GalaxyFx), cinématique du lanceur (GalaxyCinematic), secousses, son
 * qui retombe juste avant la frappe.
 */
public final class GalaxyClient {
	/** Temps de l'animation du Galaxy Impact posé dans l'état de rendu du joueur (null = pas d'attaque). */
	public static final RenderStateDataKey<Float> KEY = RenderStateDataKey.create(() -> "minepiece galaxy impact");

	/** Galaxy Impact en cours d'un joueur, tel que le serveur l'a annoncé. */
	public static final class Cast {
		public final int entity;
		public final Vec3 origin, apex, target;
		/** Cap du lancer (degrés, convention Minecraft) : le corps fait face à la cible pendant toute l'attaque. */
		public final float yaw;
		public final long seed;
		public final boolean airborne;
		long start;
		long impactAt = -1;
		/** Dernier tick dont les effets ont été joués (rattrapage si le client a pris du retard). */
		int played = -1;

		Cast(int entity, long start, Vec3 origin, Vec3 apex, Vec3 target, float yaw, long seed, boolean airborne) {
			this.entity = entity;
			this.start = start;
			this.origin = origin;
			this.apex = apex;
			this.target = target;
			this.yaw = yaw;
			this.seed = seed;
			this.airborne = airborne;
		}

		/** Temps de l'attaque (ticks, fractions comprises). */
		public float time(float partial) {
			Minecraft mc = Minecraft.getInstance();
			return mc.level == null ? -1.0F : mc.level.getGameTime() - start + partial;
		}

		/** Direction horizontale du lancer (vers la cible). */
		public Vec3 forward() {
			float r = yaw * Mth.DEG_TO_RAD;
			return new Vec3(-Mth.sin(r), 0.0, Mth.cos(r));
		}
	}

	private static final Map<Integer, Cast> CASTS = new HashMap<>();
	/** Recharges des 4 attaques du style (horloge réelle, pour la barre). */
	private static final long[] READY_AT_NS = new long[GalaxyStyle.ATTACKS];
	private static final long[] TOTAL_MS = {1, 1, 1, 1};
	/** Page du style choisie avec R (sans fruit, la page du style est la seule). */
	private static boolean stylePage;
	/** Volume général baissé pour la suspension dramatique (null = rien de touché). */
	private static Float duckedFrom;

	private GalaxyClient() {}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(GalaxyFxPayload.TYPE, (payload, context) -> receive(payload));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (!mc.isPaused()) {
				tick(mc);
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(GalaxyFx::render);
		LevelRenderEvents.COLLECT_SUBMITS.register(GalaxyCasterFx::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clear());
		GalaxyHud.init();
	}

	private static void receive(GalaxyFxPayload p) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return;
		}
		long now = mc.level.getGameTime();
		switch (p.kind()) {
			case GalaxyFxPayload.IMPACT_START -> {
				Vec3 origin = new Vec3(p.x(), p.y(), p.z()), target = new Vec3(p.tx(), p.ty(), p.tz());
				float h = Math.abs(p.a());
				double dx = target.x - origin.x, dz = target.z - origin.z;
				Entity e = mc.level.getEntity(p.entity());
				float yaw = dx * dx + dz * dz < 0.01 ? (e != null ? e.getYRot() : 0.0F) : (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
				Cast c = new Cast(p.entity(), now, origin, origin.add(0, h, 0), target, yaw, (long) p.b(), p.a() < 0);
				CASTS.put(p.entity(), c);
				if (mc.player != null && p.entity() == mc.player.getId()) {
					GalaxyCinematic.play(c);
				}
			}
			case GalaxyFxPayload.IMPACT_HIT -> {
				Cast c = CASTS.get(p.entity());
				if (c == null) {
					// lancé hors de portée : l'impact est quand même montré
					Entity e = mc.level.getEntity(p.entity());
					Vec3 center = new Vec3(p.x(), p.y(), p.z());
					Vec3 apex = e != null ? e.position() : center.add(0, 20, 0);
					c = new Cast(p.entity(), now - GalaxyTimeline.IMPACT, new Vec3(apex.x, center.y, apex.z), apex, center,
							e != null ? e.getYRot() : 0.0F, (long) p.b(), false);
					c.played = GalaxyTimeline.IMPACT;
					CASTS.put(p.entity(), c);
				} else if (Math.abs(now - c.start - GalaxyTimeline.IMPACT) > 1) {
					c.start = now - GalaxyTimeline.IMPACT;   // recalé sur le serveur (latence)
				}
				c.impactAt = now;
				GalaxyFx.impact(p.x(), p.y(), p.z(), p.a(), (long) p.b(), now, p.entity());
			}
			case GalaxyFxPayload.LAND -> GalaxyCasterFx.land(new Vec3(p.x(), p.y(), p.z()), (long) p.b());
			case GalaxyFxPayload.CANCEL -> {
				CASTS.remove(p.entity());
				if (mc.player != null && p.entity() == mc.player.getId()) {
					GalaxyCinematic.stop();
				}
			}
			case GalaxyFxPayload.COOLDOWN -> {
				int i = p.entity();
				if (i >= 0 && i < READY_AT_NS.length) {
					READY_AT_NS[i] = System.nanoTime() + (long) p.a() * 50_000_000L;
					TOTAL_MS[i] = Math.max(1L, (long) p.a() * 50L);
				}
			}
			default -> {
			}
		}
	}

	private static void tick(Minecraft mc) {
		if (mc.level == null) {
			return;
		}
		long now = mc.level.getGameTime();
		Entity viewer = mc.getCameraEntity();
		boolean duck = false;
		Iterator<Map.Entry<Integer, Cast>> it = CASTS.entrySet().iterator();
		while (it.hasNext()) {
			Cast c = it.next().getValue();
			int t = (int) (now - c.start);
			if (t > GalaxyTimeline.LENGTH + 2) {
				it.remove();
				continue;
			}
			Entity caster = mc.level.getEntity(c.entity);
			for (int k = Math.max(0, c.played + 1); k <= t && k <= GalaxyTimeline.LENGTH; k++) {
				GalaxyCasterFx.tick(mc.level, c, caster, k);
				if (viewer != null) {
					shake(c, k, viewer);
				}
			}
			c.played = Math.max(c.played, t);
			if (viewer != null && t >= GalaxyTimeline.SILENCE && t < GalaxyTimeline.RELEASE
					&& viewer.position().distanceToSqr(c.apex) < 64.0 * 64.0) {
				duck = true;
			}
		}
		duckSound(mc, duck);
		GalaxyFx.tick(mc, now);
	}

	/** Secousses de caméra (plus fortes près du lanceur ou de l'impact). */
	private static void shake(Cast c, int t, Entity viewer) {
		double dc = viewer.position().distanceTo(c.apex), di = viewer.position().distanceTo(c.target);
		float nearCaster = (float) Mth.clamp(1.0 - dc / 48.0, 0.0, 1.0), nearImpact = (float) Mth.clamp(1.0 - di / 90.0, 0.0, 1.0);
		if (t == GalaxyTimeline.LAUNCH) {
			CameraShake.shake(0.9F * (float) Mth.clamp(1.0 - viewer.position().distanceTo(c.origin) / 32.0, 0.0, 1.0), 7);
		} else if (t >= GalaxyTimeline.PEAK && t < GalaxyTimeline.STRIKE) {
			CameraShake.shake(0.25F * nearCaster, 2);
		} else if (t == GalaxyTimeline.RELEASE) {
			CameraShake.shake(1.1F * nearCaster, 6);
		} else if (t == GalaxyTimeline.IMPACT) {
			CameraShake.shake(2.6F * nearImpact, 24);
		} else if (t == GalaxyTimeline.LAND) {
			CameraShake.shake(0.4F * nearCaster, 5);
		}
	}

	/** Suspension dramatique : le volume général retombe juste avant la frappe, puis revient d'un coup. */
	private static void duckSound(Minecraft mc, boolean duck) {
		if (duck && duckedFrom == null) {
			duckedFrom = mc.options.getSoundSourceVolume(SoundSource.MASTER);
			mc.getSoundManager().updateCategoryVolume(SoundSource.MASTER, duckedFrom * 0.12F);
		} else if (!duck && duckedFrom != null) {
			mc.getSoundManager().updateCategoryVolume(SoundSource.MASTER, mc.options.getSoundSourceVolume(SoundSource.MASTER));
			duckedFrom = null;
		}
	}

	/** Efface les effets dans le monde (fissures, dômes), sans toucher à la page ni aux recharges. */
	public static void clearEffects() {
		GalaxyFx.clear();
		GalaxyCasterFx.clear();
	}

	public static void clear() {
		CASTS.clear();
		GalaxyFx.clear();
		GalaxyCasterFx.clear();
		GalaxyCinematic.stop();
		duckSound(Minecraft.getInstance(), false);
		java.util.Arrays.fill(READY_AT_NS, 0L);
		stylePage = false;
	}

	static Collection<Cast> casts() {
		return CASTS.values();
	}

	public static Cast cast(Entity e) {
		return e == null ? null : CASTS.get(e.getId());
	}

	/** Temps de l'animation du Galaxy Impact du joueur (0..LENGTH), -1 s'il n'attaque pas. */
	public static float animTime(Entity e, float partial) {
		Cast c = cast(e);
		if (c == null || e.level() == null) {
			return -1.0F;
		}
		float t = e.level().getGameTime() - c.start + partial;
		return t > GalaxyTimeline.LENGTH - 0.5F ? -1.0F : Math.max(0.0F, t);
	}

	/** Cap du corps pendant l'attaque (face à la cible), ou NaN s'il n'attaque pas. */
	public static float bodyYaw(Entity e) {
		Cast c = cast(e);
		return c == null ? Float.NaN : c.yaw;
	}

	/** Poids de la pose (entrée et sortie en douceur). */
	public static float weight(float t) {
		float in = Math.min(1.0F, t / 2.0F);
		float out = Math.min(1.0F, (GalaxyTimeline.LENGTH - 0.5F - t) / 4.0F);
		return Math.max(0.0F, Math.min(in, out));
	}

	public static float stateTime(AvatarRenderState state) {
		Float t = state.getData(KEY);
		return t == null ? -1.0F : t;
	}

	// ------------------------------------------------------------------ page du style (touche R)

	public static boolean learned(Player p) {
		return p != null && Boolean.TRUE.equals(p.getAttached(GalaxyStyle.LEARNED));
	}

	/** Les touches W X C V servent-elles au style ? Sans fruit, oui dès que le style est appris. */
	public static boolean stylePage() {
		Player p = Minecraft.getInstance().player;
		if (!learned(p) || minepiece.noah.client.blackleg.BlackLegClient.stylePageChosen()) {
			return false;   // page de la Jambe Noire choisie avec R
		}
		return stylePage || !p.hasAttached(minepiece.noah.data.ModAttachments.FRUIT);
	}

	public static void setStylePage(boolean on) {
		stylePage = on;
	}

	/** Recharge restante (ms) et fraction (0..1) d'une attaque du style. */
	static long remainingMs(int attack) {
		return Math.max(0L, (READY_AT_NS[attack] - System.nanoTime()) / 1_000_000L);
	}

	static float fraction(int attack) {
		long r = remainingMs(attack);
		return r <= 0 ? 0.0F : Math.min(1.0F, r / (float) TOTAL_MS[attack]);
	}
}
