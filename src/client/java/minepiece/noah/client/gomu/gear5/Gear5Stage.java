package minepiece.noah.client.gomu.gear5;

import java.util.function.Function;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import minepiece.noah.ability.gomu.gear5.Gear5;
import minepiece.noah.ability.gomu.gear5.Gear5EventPayload;
import minepiece.noah.ability.gomu.gear5.Gear5Sounds;
import minepiece.noah.ability.gomu.gear5.Gear5State;
import minepiece.noah.ability.gomu.gear5.Gear5Timeline;
import minepiece.noah.client.cinematic.CinematicCamera;
import minepiece.noah.client.cinematic.CinematicKeyframe.Ease;
import minepiece.noah.client.cinematic.CinematicPoint;
import minepiece.noah.client.cinematic.CinematicTimeline;
import minepiece.noah.client.haki.lightning.HakiLightningRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Mise en scène de l'éveil (20 s) et du passage (2,5 s), pour tous les joueurs qui regardent : chaque client lit l'état
 * synchronisé (phase + tick de départ du serveur) et déclenche lui-même les sons, ondes, éclairs et vapeurs quand le temps
 * de la phase franchit leurs instants. Un joueur qui arrive au milieu voit donc la bonne phase, sans rejouer ce qui est
 * passé. Seul le joueur concerné reçoit la caméra, la désaturation, le vignettage, les titres et les sons étouffés.
 *
 * Contient aussi les animations de test (/minepiece gear5 testanimation) : un état prêté, le temps de l'animation.
 */
public final class Gear5Stage {
	private Gear5Stage() {}

	/** Couleurs de l'éveil : Haki noir, bordure rouge sombre ; éclairs blancs et bleus du Gear 5. */
	public static final int HAKI = 0x100B18, BORDER = 0xBD153D, SECOND = 0xC9B8FF, WHITE = 0xFFFFFF, BLUE = 0xDCEBFF, WARM = 0xFFF5D6;

	private static final class Track {
		int phase = -1;
		long phaseStart;
		float lastT = -1.0F;
	}

	private static final Int2ObjectOpenHashMap<Track> TRACKS = new Int2ObjectOpenHashMap<>();

	/** Animation de test : état prêté (null : aucune). */
	private record Test(Gear5State state, long until) {}

	private static final Int2ObjectOpenHashMap<Test> TESTS = new Int2ObjectOpenHashMap<>();

	private static boolean localCinematic;
	private static long localStart;

	static void clear() {
		TRACKS.clear();
		TESTS.clear();
		if (localCinematic) {
			CinematicCamera.stop();
		}
		localCinematic = false;
	}

	/** État à montrer : celui du serveur, ou celui d'une animation de test. */
	public static Gear5State stateOf(Player p) {
		Test t = TESTS.get(p.getId());
		if (t != null && p.level() != null) {
			if (p.level().getGameTime() <= t.until()) {
				return t.state();
			}
			TESTS.remove(p.getId());
		}
		return Gear5.state(p);
	}

	// ================================================================== tick (tous les joueurs proches)

	static void tick(Player p, Gear5State s, long now) {
		Track tr = TRACKS.computeIfAbsent(p.getId(), id -> new Track());
		boolean local = p == Minecraft.getInstance().player;
		float t = now - s.phaseStart();
		if (tr.phase != s.phase() || tr.phaseStart != s.phaseStart()) {
			// nouvelle phase (ou observateur qui arrive) : on ne rejoue pas ce qui est déjà passé
			boolean fresh = t <= 2.0F;
			tr.phase = s.phase();
			tr.phaseStart = s.phaseStart();
			tr.lastT = t - 1.0F;
			if (fresh) {
				enter(p, s, local, now);
			} else if (local && s.phase() == Gear5Timeline.AWAKENING) {
				startCinematic((LocalPlayer) p, s.phaseStart());
			}
		}
		float from = tr.lastT;
		tr.lastT = t;
		switch (s.phase()) {
			case Gear5Timeline.AWAKENING -> awakening(p, s, from, t, local, now);
			case Gear5Timeline.TRANSITION -> transition(p, s, from, t, local);
			case Gear5Timeline.EXHAUSTED -> {
				if (local && ((int) t) % 50 == 0 && cross(from, t, ((int) t))) {
					sound(p, Gear5Sounds.BREATH, 0.5F, 0.9F);
				}
			}
			default -> {
			}
		}
		if (local && localCinematic && s.phase() != Gear5Timeline.AWAKENING) {
			localCinematic = false;
			CinematicCamera.stop();
		}
	}

	private static void enter(Player p, Gear5State s, boolean local, long now) {
		switch (s.phase()) {
			case Gear5Timeline.AWAKENING -> {
				sound(p, Gear5Sounds.WHOOSH, 0.6F, 0.6F);
				if (local) {
					startCinematic((LocalPlayer) p, s.phaseStart());
				}
			}
			case Gear5Timeline.TRANSITION -> {
				Gear5Fx.burst(p, p.position(), 0.6F);
				if (local) {
					Gear5Hud.flash(0.35F, 0xFFFFFF);
				}
			}
			case Gear5Timeline.EXITING -> {
				Gear5Fx.burst(p, p.position(), 0.4F);
				sound(p, Gear5Sounds.BREATH, 0.8F, 0.8F);
			}
			case Gear5Timeline.EXHAUSTED -> sound(p, Gear5Sounds.BREATH, 0.7F, 0.75F);
			default -> {
			}
		}
	}

	private static boolean cross(float from, float to, float at) {
		return from < at && to >= at;
	}

	private static void awakening(Player p, Gear5State s, float from, float t, boolean local, long now) {
		Vec3 c = p.position();
		for (int beat : Gear5Timeline.HEART_TICKS) {
			if (cross(from, t, beat)) {
				sound(p, Gear5Sounds.HEARTBEAT, local ? 1.0F : 0.6F, 0.9F);
				if (local) {
					Gear5Hud.pulse(0.6F);
				}
			}
		}
		if (cross(from, t, Gear5Timeline.SILENCE_END)) {
			sound(p, Gear5Sounds.DRUMS, local ? 1.0F : 0.8F, 1.0F);
		}
		for (int i = 0; i < Gear5Timeline.PULSE_TICKS.length; i++) {
			if (!cross(from, t, Gear5Timeline.PULSE_TICKS[i])) {
				continue;
			}
			float radius = Gear5Timeline.PULSE_RADII[i];
			// pouls : le sol se creuse puis rebondit en anneaux, éclairs de Haki noirs et rouges
			ElasticTerrain.bowl(c.x, c.y, c.z, radius, 0.12F + 0.07F * i, 0.0);
			sound(p, Gear5Sounds.DRUM, local ? 1.2F : 0.9F, 0.85F + 0.04F * i);
			hakiBolts(p, 3 + 2 * i, radius, s.seed() * 31L + i);
			Gear5Steps.dust(p, c.x, c.y, c.z, radius, 6 + 4 * i);
			if (local) {
				Gear5Camera.shake(0.5F + 0.35F * i, 10);
				Gear5Hud.pulse(0.7F + 0.1F * i);
			}
		}
		if (cross(from, t, Gear5Timeline.DRUMS_END)) {
			sound(p, Gear5Sounds.BREATH, 0.9F, 1.1F);
			sound(p, Gear5Sounds.STRETCH, 0.8F, 0.6F);
		}
		if (t >= Gear5Timeline.DRUMS_END && t < Gear5Timeline.TRANSFORM_END) {
			// vague blanche des mains vers la tête, spirales de vapeur
			Gear5Fx.whiteWave(p, (t - Gear5Timeline.DRUMS_END) / (Gear5Timeline.TRANSFORM_END - Gear5Timeline.DRUMS_END));
			if (((int) t) % 20 == 0 && cross(from, t, (int) t)) {
				sound(p, Gear5Sounds.HAKI, 0.5F, 1.3F);
				whiteBolts(p, 2, 2.5F, s.seed() + (long) t);
			}
		}
		if (cross(from, t, Gear5Timeline.TRANSFORM_END)) {
			sound(p, Gear5Sounds.WHOOSH, 1.0F, 0.5F);   // aspiration
		}
		if (cross(from, t, Gear5Timeline.LANDING_TICK)) {
			ElasticTerrain.bowl(c.x, c.y, c.z, 4.0F, 0.5F, 0.0);
			sound(p, Gear5Sounds.LANDING, 1.0F, 1.0F);
			if (local) {
				Gear5Camera.landing(8.0F);
			}
		}
		if (cross(from, t, Gear5Timeline.LANDING_TICK + 10)) {
			sound(p, Gear5Sounds.LAUGH, 1.2F, 1.0F);
		}
		if (local) {
			if (cross(from, t, Gear5Timeline.HEAL_TICK)) {
				Gear5Hud.title(now);
			}
			if (cross(from, t, Gear5Timeline.AWAKEN_TICKS - 1)) {
				localCinematic = false;
			}
		}
	}

	private static void transition(Player p, Gear5State s, float from, float t, boolean local) {
		Vec3 c = p.position();
		for (int i = 0; i < Gear5Timeline.TRANSITION_MARKS.length; i++) {
			int mark = Gear5Timeline.TRANSITION_MARKS[i];
			if (!cross(from, t, mark)) {
				continue;
			}
			ElasticTerrain.bowl(c.x, c.y, c.z, 1.5F + i, 0.1F + 0.05F * i, 0.0);
			Gear5Fx.burst(p, c, 0.3F + 0.15F * i);
			if (i == 1 || i == 3) {
				whiteBolts(p, 2 + i, 2.0F + i, s.seed() + mark);
			}
			if (local) {
				Gear5Hud.pulse(0.5F + 0.1F * i);
				Gear5Camera.shake(0.3F + 0.2F * i, 6);
			}
		}
	}

	private static void hakiBolts(Player p, int count, float radius, long seed) {
		Vec3 c = p.position().add(0, 0.3, 0);
		java.util.Random r = new java.util.Random(seed);
		for (int k = 0; k < count; k++) {
			double a = r.nextDouble() * Math.PI * 2.0;
			double len = radius * (0.6 + 0.6 * r.nextDouble()) + 1.0;
			Vec3 axis = new Vec3(Math.cos(a) * len, 0.6 + r.nextDouble() * 2.0, Math.sin(a) * len);
			HakiLightningRenderer.spawn(HakiLightningRenderer.Anchor.fixed(c), axis, 0.16F + 0.02F * radius, 7.0F, 2.0F, 3, 0.9F,
					r.nextLong(), 0x3A0A18, BORDER, 0xE8405E, HAKI);
		}
	}

	static void whiteBolts(Player p, int count, float radius, long seed) {
		Vec3 c = p.position().add(0, 1.0, 0);
		java.util.Random r = new java.util.Random(seed);
		for (int k = 0; k < count; k++) {
			double a = r.nextDouble() * Math.PI * 2.0;
			Vec3 axis = new Vec3(Math.cos(a) * radius, (r.nextDouble() - 0.3) * radius, Math.sin(a) * radius);
			HakiLightningRenderer.spawn(HakiLightningRenderer.Anchor.fixed(c), axis, 0.08F, 5.0F, 1.5F, 2, 0.8F, r.nextLong(),
					0x6F86B8, BLUE, WHITE, WHITE);
		}
	}

	static void sound(Player p, SoundEvent s, float volume, float pitch) {
		if (p.level() != null) {
			p.level().playLocalSound(p.getX(), p.getY(), p.getZ(), s, SoundSource.PLAYERS, volume, pitch, false);
		}
	}

	// ================================================================== joueur local : caméra, désaturation, sons étouffés

	private static void startCinematic(LocalPlayer p, long start) {
		Minecraft mc = Minecraft.getInstance();
		float f = mc.options.fov().get();
		float y = p.getYRot();
		Function<Float, Vec3> base = t -> p.getPosition(frac(t));
		Function<Float, Vec3> body = t -> base.apply(t).add(0, 0.4 + Gear5Body.lift(stateOf(p), t), 0);
		Function<Float, Vec3> chest = t -> base.apply(t).add(0, 1.1 + Gear5Body.lift(stateOf(p), t), 0);
		CinematicPoint bodyP = body::apply, chestP = chest::apply;
		CinematicTimeline tl = CinematicTimeline.builder(Gear5Timeline.AWAKEN_TICKS)
				// chute : la caméra quitte les yeux et monte au-dessus du corps qui tombe en arrière
				.key(0, rel(chest, y, 0.0, 0.5, 0.4), t -> chest.apply(t).add(Vec3.directionFromRotation(0, y).scale(6.0)), f, Ease.LINEAR)
				.key(Gear5Timeline.FALL_END - 4, rel(body, y, 0.6, 4.5, 1.0), bodyP, f - 6, Ease.IN_OUT)
				// silence : lente descente vers le visage
				.key(Gear5Timeline.SILENCE_END - 2, rel(body, y, 0.4, 1.6, 1.4), bodyP, f - 14, Ease.IN_OUT)
				// tambours : orbite basse autour du corps
				.key(Gear5Timeline.SILENCE_END + 6, orbit(body, y, 40.0F, 2.4F, 3.2, 0.5, Gear5Timeline.SILENCE_END), bodyP, f - 10, Ease.IN_OUT)
				.key(Gear5Timeline.DRUMS_END, orbit(body, y, 40.0F, 2.4F, 3.6, 0.6, Gear5Timeline.SILENCE_END), bodyP, f - 10, Ease.LINEAR)
				// transformation : contre-plongée sur le corps qui s'élève
				.key(Gear5Timeline.DRUMS_END + 16, orbit(chest, y, 230.0F, 0.9F, 4.2, -1.1, Gear5Timeline.DRUMS_END), chestP, f - 4, Ease.IN_OUT)
				.key(Gear5Timeline.TRANSFORM_END - 2, orbit(chest, y, 230.0F, 0.9F, 3.0, -0.9, Gear5Timeline.DRUMS_END), chestP, f - 12, Ease.LINEAR)
				// aspiration : poussée vers le visage
				.key(Gear5Timeline.SUCK_END, rel(chest, y, 0.3, 0.3, 1.6), chestP, f - 22, Ease.IN)
				// libération : recul brutal, plan large
				.key(Gear5Timeline.SUCK_END + 8, rel(chest, y, 3.5, 3.0, 9.0), chestP, f + 12, -3.0F, Ease.OUT_EXPO)
				.key(Gear5Timeline.LIBERATION_END, rel(chest, y, 4.5, 3.6, 10.5), chestP, f + 6, Ease.LINEAR)
				// réveil : plan de face, rire, puis retour à la vue du joueur
				.key(Gear5Timeline.LANDING_TICK + 4, rel(chest, y, 0.6, 0.2, 3.2), chestP, f - 2, Ease.OUT)
				.key(Gear5Timeline.AWAKEN_TICKS - 14, rel(chest, y, 0.9, 0.4, 2.6), chestP, f - 4, Ease.LINEAR)
				// la caméra passe par-dessus la tête (jamais à travers le visage) et finit derrière le joueur, puis reprend ses yeux
				.key(Gear5Timeline.AWAKEN_TICKS - 7, rel(chest, y, 0.4, 2.3, 0.3), chestP, f - 2, Ease.IN_OUT)
				.key(Gear5Timeline.AWAKEN_TICKS, t -> p.getEyePosition(frac(t)).subtract(p.getViewVector(frac(t)).scale(2.2)).add(0, 0.5, 0),
						t -> p.getEyePosition(frac(t)).add(p.getViewVector(frac(t)).scale(10.0)), f, Ease.IN_OUT)
				.lockControls(true)
				.hideHud(true)
				.collisionRadius(0.3)
				.build();
		localCinematic = CinematicCamera.play(tl, start, bodyP, () -> localCinematic = false);
		localStart = start;
	}

	private static float frac(float t) {
		return t - Mth.floor(t);
	}

	private static CinematicPoint rel(Function<Float, Vec3> anchor, float yaw, double right, double up, double fwd) {
		return CinematicPoint.relativeT(anchor, yaw, right, up, fwd);
	}

	private static CinematicPoint orbit(Function<Float, Vec3> anchor, float yaw, float start, float speed, double radius, double up, float t0) {
		return t -> {
			float a = (yaw + start + speed * (t - t0)) * Mth.DEG_TO_RAD;
			return anchor.apply(t).add(-Mth.sin(a) * radius, up, Mth.cos(a) * radius);
		};
	}

	/** Désaturation de l'image du joueur local (0 .. 0,85) pendant l'éveil. */
	public static float desaturation(float partial) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			return 0.0F;
		}
		Gear5State s = stateOf(mc.player);
		if (s.phase() != Gear5Timeline.AWAKENING) {
			return 0.0F;
		}
		float t = mc.level.getGameTime() - s.phaseStart() + partial;
		if (t < Gear5Timeline.FALL_END) {
			return 0.85F * Gear5Body.smooth(t / Gear5Timeline.FALL_END);
		}
		if (t < Gear5Timeline.DRUMS_END) {
			return 0.85F;
		}
		if (t < Gear5Timeline.TRANSFORM_END) {
			return 0.85F - 0.45F * Gear5Body.smooth((t - Gear5Timeline.DRUMS_END) / 100.0F);
		}
		if (t < Gear5Timeline.SUCK_END) {
			return 0.55F;
		}
		return 0.4F * (1.0F - Gear5Body.smooth((t - Gear5Timeline.SUCK_END) / 20.0F));
	}

	/** Facteur appliqué au volume des autres sons (étouffés pendant le silence et les tambours de l'éveil). */
	public static float muffle() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			return 1.0F;
		}
		Gear5State s = Gear5.state(mc.player);
		if (s.phase() != Gear5Timeline.AWAKENING) {
			return 1.0F;
		}
		long t = mc.level.getGameTime() - s.phaseStart();
		if (t < Gear5Timeline.FALL_END) {
			return 1.0F - 0.7F * t / (float) Gear5Timeline.FALL_END;
		}
		return t < Gear5Timeline.SUCK_END ? 0.3F : 1.0F;
	}

	/** Vignettage (0..1) du joueur local. */
	public static float vignette(float partial) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			return 0.0F;
		}
		Gear5State s = stateOf(mc.player);
		if (s.phase() != Gear5Timeline.AWAKENING) {
			return 0.0F;
		}
		float t = mc.level.getGameTime() - s.phaseStart() + partial;
		return t < Gear5Timeline.SUCK_END ? Math.min(1.0F, t / 40.0F) : Math.max(0.0F, 1.0F - (t - Gear5Timeline.SUCK_END) / 10.0F);
	}

	static boolean localCinematic() {
		return localCinematic;
	}

	// ================================================================== animations de test

	static void test(Player p, int anim, long start) {
		long now = start;
		int seed = p.getId() * 7919;
		Gear5State s = switch (anim) {
			case 0 -> new Gear5State(Gear5Timeline.AWAKENING, now, now + Gear5Timeline.AWAKEN_TICKS, Gear5Timeline.AB_NONE, 0, 0, seed);
			case 1 -> new Gear5State(Gear5Timeline.TRANSITION, now, now + 50, Gear5Timeline.AB_NONE, 0, 0, seed);
			case 2 -> new Gear5State(Gear5Timeline.EXITING, now, now + 60, Gear5Timeline.AB_NONE, 0, 0, seed);
			case 3 -> new Gear5State(Gear5Timeline.EXHAUSTED, now, now + 100, Gear5Timeline.AB_NONE, 0, 0, seed);
			case 7 -> new Gear5State(Gear5Timeline.ACTIVE, now - 100, now + 2000, Gear5Timeline.AB_SUPERJUMP, now, 0, seed);
			case 8 -> new Gear5State(Gear5Timeline.ACTIVE, now - 100, now + 2000, Gear5Timeline.AB_GIGANT, now, 0, seed);
			case 9 -> new Gear5State(Gear5Timeline.ACTIVE, now - 100, now + 2000, Gear5Timeline.AB_KAMINARI, now, 41, seed);
			case 10 -> new Gear5State(Gear5Timeline.ACTIVE, now - 100, now + 2000, Gear5Timeline.AB_GATLING, now, 51, seed);
			case 11 -> new Gear5State(Gear5Timeline.ACTIVE, now - 100, now + 2000, Gear5Timeline.AB_BAJRANG, now, 61, seed);
			case 13 -> new Gear5State(Gear5Timeline.ACTIVE, now - 100, now + 2000, Gear5Timeline.AB_SHIELD, now, Math.round(p.getYRot() * 100.0F), seed);
			default -> new Gear5State(Gear5Timeline.ACTIVE, now - 100, now + 2000, Gear5Timeline.AB_NONE, 0, 0, seed);
		};
		long length = switch (anim) {
			case 0 -> Gear5Timeline.AWAKEN_TICKS;
			case 1 -> 50;
			case 2 -> 60;
			case 3 -> 100;
			case 9, 10 -> 80;
			case 11 -> 120;
			default -> 70;
		};
		TESTS.put(p.getId(), new Test(s, start + length));
		Gear5Body.Body b = Gear5Body.body(p.getId());
		switch (anim) {
			case 4 -> {
				b.emote = Gear5Body.EMOTE_LAUGH;
				b.emoteStart = now;
				sound(p, Gear5Sounds.LAUGH, 1.0F, 1.0F);
			}
			case 5 -> {
				b.emote = Gear5Body.EMOTE_STRETCH;
				b.emoteStart = now;
				sound(p, Gear5Sounds.STRETCH, 0.8F, 1.1F);
			}
			case 6 -> {
				b.emote = Gear5Body.EMOTE_LAND;
				b.emoteStart = now;
				b.sqV -= 0.5F;
				Gear5Steps.landed(p, 10.0);
				sound(p, Gear5Sounds.LANDING, 1.0F, 1.0F);
			}
			case 7 -> Gear5Steps.superJumpFx(p, p.getX(), p.getY(), p.getZ(), 20.0F);
			case 12 -> {
				for (int i = 0; i < 4; i++) {
					COMBO_TESTS.add(new long[] {p.getId(), now + i * 8L, i});
				}
			}
			default -> {
			}
		}
		if (anim >= 8 && anim <= 11) {
			Gear5Fx.testAbility(p, s, anim);
		}
	}

	private static final java.util.List<long[]> COMBO_TESTS = new java.util.ArrayList<>();

	static void tickTests(Minecraft mc, long now) {
		COMBO_TESTS.removeIf(c -> {
			if (now < c[1]) {
				return false;
			}
			if (mc.level != null && mc.level.getEntity((int) c[0]) instanceof Player p) {
				Gear5Body.combo(p, (int) c[2], now);
				Gear5Fx.combo(p, (int) c[2], p.getEyePosition().add(p.getLookAngle().scale(2.0)));
			}
			return true;
		});
		TESTS.int2ObjectEntrySet().removeIf(e -> now > e.getValue().until());
	}

	static void testEvent(Gear5EventPayload e, Player p) {
		int anim = (int) e.a();
		if (anim < 0 || anim >= Gear5EventPayload.ANIMS.length) {
			return;
		}
		test(p, anim, p.level().getGameTime());
		if (anim == 0 && p == Minecraft.getInstance().player) {
			startCinematic((LocalPlayer) p, p.level().getGameTime());
		}
	}
}
