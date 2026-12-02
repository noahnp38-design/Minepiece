package minepiece.noah.client.bara;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import minepiece.noah.ability.bara.BaraState;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Bara Bara no Mi : effets dessinés dans le monde, côté client (aucune entité, aucun paquet en plus) :
 *  - spirales de coupure rouge-orangé posées sur chaque coupure du corps (sur le morceau ET sur le torse), qui tournent
 *    et apparaissent à mesure que les morceaux s'écartent : c'est la signature visuelle du fruit ;
 *  - traînées lisses (halo rouge-orangé, cœur crème) derrière chaque morceau en vol, calculées en rejouant l'animation un
 *    peu dans le passé (BaraAnim) : elles suivent exactement les vrais membres ;
 *  - Poing fusée : hélice rouge-orangé autour de la trajectoire, traits de vitesse, éclat et onde de choc à l'impact ;
 *  - Festival : cercle tournant au sol (zone touchée), confettis de cirque ;
 *  - Tornade : entonnoir de rubans de vent en spirale ;
 *  - éclats, ondes et petites spirales qui « éclosent » (séparation, rassemblement, lame qui passe dans le corps).
 * Les moments clés (impact, séparation...) sont déclenchés par BaraClientFx, au tick.
 */
public final class BaraFx {
	private static final Identifier TRAIL = MinePiece.id("textures/fx/bara/trail.png");
	private static final Identifier SWIRL = MinePiece.id("textures/fx/bara/swirl.png");
	private static final Identifier RING = MinePiece.id("textures/fx/bara/ring.png");
	private static final Identifier STAR = MinePiece.id("textures/fx/bara/star.png");
	private static final Identifier FLAT = MinePiece.id("textures/fx/bara/flat.png");
	private static final Identifier ARENA = MinePiece.id("textures/fx/bara/arena.png");
	private static final Identifier WIND = MinePiece.id("textures/fx/bara/wind.png");
	private static final int FULL_BRIGHT = 0xF000F0;

	static final int RED = 0xD8301E, ORANGE = 0xFF8A2A, YELLOW = 0xFFD23A, CREAM = 0xFFF1DC;
	/** Haki de l'Armement : noir violacé et rouge sombre. */
	static final int HAKI_DARK = 0x140C1C, HAKI_RED = 0xA0142C;
	private static final int[] CONFETTI_COLORS = {0xFFD23A, 0x4FA8FF, 0xFFFFFF, 0x5AD86A, 0xFF5AA8, 0xFF5A3A, 0xB57CFF};
	private static final int[] PARTS = {BaraAnim.HEAD, BaraAnim.RARM, BaraAnim.LARM, BaraAnim.RLEG, BaraAnim.LLEG};

	// ------------------------------------------------------------------ effets ponctuels

	/** Sprite qui grandit puis s'efface : éclat (STAR), spirale qui éclot (SWIRL). */
	private record Sprite(Identifier tex, Vec3 pos, double born, float life, float size, int color, float spin) {}

	/** Anneau qui s'élargit : normal = null -> face à la caméra. */
	private record Wave(Vec3 pos, Vec3 normal, double born, float life, float r0, float r1, int color) {}

	/** Trait éclatant (lame qui passe dans le corps). */
	private record Streak(Vec3 a, Vec3 b, double born, float life, float width, int color) {}

	private static final class Confetti {
		Vec3 pos, prev, vel;
		final Vector3f axis;
		float spin, spinSpeed;
		final int color;
		int age;
		final int life;
		final float phase;

		Confetti(Vec3 pos, Vec3 vel, Random r) {
			this.pos = pos;
			this.prev = pos;
			this.vel = vel;
			this.axis = new Vector3f(r.nextFloat() - 0.5F, r.nextFloat() - 0.5F, r.nextFloat() - 0.5F).normalize();
			this.spin = r.nextFloat() * Mth.TWO_PI;
			this.spinSpeed = 0.25F + r.nextFloat() * 0.45F;
			this.color = CONFETTI_COLORS[r.nextInt(CONFETTI_COLORS.length)];
			this.life = 50 + r.nextInt(40);
			this.phase = r.nextFloat() * 10;
		}
	}

	private static final List<Sprite> SPRITES = new ArrayList<>();
	private static final List<Wave> WAVES = new ArrayList<>();
	private static final List<Streak> STREAKS = new ArrayList<>();
	private static final List<Confetti> CONFETTI = new ArrayList<>();
	/** Corps morcelé : dernières positions du haut du corps (traînée), par joueur. */
	private static final java.util.Map<Integer, List<Vec3>> HISTORY = new java.util.HashMap<>();
	private static final Random RANDOM = new Random();

	/** Appelé à chaque tick pour chaque joueur visible : garde les positions récentes du haut du corps morcelé. */
	static void history(Player p, BaraState s) {
		if (s == null || !s.legsAnchored()) {
			HISTORY.remove(p.getId());
			return;
		}
		List<Vec3> h = HISTORY.computeIfAbsent(p.getId(), id -> new ArrayList<>());
		h.add(p.position());
		while (h.size() > 7) h.remove(0);
	}

	private BaraFx() {}

	static void sprite(Identifier tex, Vec3 pos, double born, float life, float size, int color) {
		if (SPRITES.size() < 200) SPRITES.add(new Sprite(tex, pos, born, life, size, color, RANDOM.nextFloat() * Mth.TWO_PI));
	}

	static void flash(Vec3 pos, double born, float size) {
		sprite(STAR, pos, born, 6.0F, size, CREAM);
		sprite(STAR, pos, born, 9.0F, size * 1.7F, ORANGE);
	}

	static void pop(Vec3 pos, double born, float size) {
		sprite(SWIRL, pos, born, 10.0F, size, 0xFFFFFF);
	}

	static void wave(Vec3 pos, Vec3 normal, double born, float life, float r0, float r1, int color) {
		if (WAVES.size() < 80) WAVES.add(new Wave(pos, normal, born, life, r0, r1, color));
	}

	static void streak(Vec3 a, Vec3 b, double born, float life, float width, int color) {
		if (STREAKS.size() < 40) STREAKS.add(new Streak(a, b, born, life, width, color));
	}

	/** Gerbe de confettis : n morceaux lancés depuis c (vitesse de base v, dispersion spread). */
	static void confetti(Vec3 c, int n, double up, double spread) {
		for (int i = 0; i < n && CONFETTI.size() < 600; i++) {
			double a = RANDOM.nextDouble() * Mth.TWO_PI;
			double s = spread * (0.4 + RANDOM.nextDouble() * 0.6);
			Vec3 v = new Vec3(Math.cos(a) * s, up * (0.5 + RANDOM.nextDouble() * 0.7), Math.sin(a) * s);
			CONFETTI.add(new Confetti(c.add(RANDOM.nextGaussian() * 0.15, RANDOM.nextGaussian() * 0.15, RANDOM.nextGaussian() * 0.15), v, RANDOM));
		}
	}

	public static void tick(Minecraft mc) {
		if (mc.level == null) {
			clear();
			return;
		}
		if (!mc.level.tickRateManager().runsNormally()) return;   // monde figé (/tick freeze) : les confettis aussi
		double now = mc.level.getGameTime();
		SPRITES.removeIf(s -> now - s.born > s.life + 1);
		WAVES.removeIf(w -> now - w.born > w.life + 1);
		STREAKS.removeIf(s -> now - s.born > s.life + 1);
		CONFETTI.removeIf(c -> {
			c.prev = c.pos;
			c.age++;
			// les confettis flottent : forte traînée, chute lente, balancement
			double sway = Math.sin((c.age + c.phase) * 0.35) * 0.012;
			c.vel = new Vec3(c.vel.x * 0.9 + sway, c.vel.y * 0.9 - 0.012, c.vel.z * 0.9 - sway);
			c.pos = c.pos.add(c.vel);
			c.spin += c.spinSpeed;
			return c.age > c.life;
		});
	}

	public static void clear() {
		SPRITES.clear();
		WAVES.clear();
		STREAKS.clear();
		CONFETTI.clear();
		HISTORY.clear();
	}

	// ------------------------------------------------------------------ géométrie d'une image

	/** Sommets (x, y, z, u, v, couleur ARGB) d'une texture ; quatre sommets par quadrilatère, visible des deux côtés. */
	private static final class Batch {
		float[] data = new float[6 * 256];
		int n;

		void vtx(Vector3f p, float u, float v, int argb) {
			if (n + 6 > data.length) data = java.util.Arrays.copyOf(data, data.length * 2);
			data[n++] = p.x;
			data[n++] = p.y;
			data[n++] = p.z;
			data[n++] = u;
			data[n++] = v;
			data[n++] = Float.intBitsToFloat(argb);
		}

		void quad(Vector3f a, Vector3f b, Vector3f c, Vector3f d, float u0, float v0, float u1, float v1, int ca, int cb, int cc, int cd) {
			vtx(a, u0, v0, ca);
			vtx(b, u1, v0, cb);
			vtx(c, u1, v1, cc);
			vtx(d, u0, v1, cd);
		}

		void submit(LevelRenderContext ctx, Identifier tex) {
			if (n == 0) return;
			float[] d = data;
			int count = n;
			ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), RenderTypes.entityTranslucentEmissive(tex), (pose, vc) -> {
				for (int q = 0; q + 24 <= count; q += 24) {
					for (int k = 0; k < 4; k++) put(vc, pose, d, q + k * 6);
					for (int k = 3; k >= 0; k--) put(vc, pose, d, q + k * 6);
				}
			});
		}

		private static void put(VertexConsumer vc, PoseStack.Pose pose, float[] d, int i) {
			vc.addVertex(pose, d[i], d[i + 1], d[i + 2]).setColor(Float.floatToRawIntBits(d[i + 5])).setUv(d[i + 3], d[i + 4])
					.setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT).setNormal(pose, 0.0F, 1.0F, 0.0F);
		}
	}

	private static final class Frame {
		final Batch trail = new Batch(), swirl = new Batch(), ring = new Batch(), star = new Batch(), flat = new Batch();
		final Batch arena = new Batch(), wind = new Batch();
		LevelRenderContext ctx;
		/** Couverture du Haki de l'Armement du joueur en cours (0..1). */
		float haki;
		Vec3 cam;
		double now;
		float partial;
	}

	// ------------------------------------------------------------------ rendu

	public static void render(LevelRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null || mc.player == null) return;
		var ls = ctx.levelState();
		Frame f = new Frame();
		f.ctx = ctx;
		f.partial = ls.worldPartialTicks;
		f.now = level.getGameTime() + f.partial;
		f.cam = ls.cameraRenderState.pos;
		for (Player p : level.players()) {
			BaraState s = p.getAttached(ModAttachments.BARA);
			if (s == null || p.isInvisible() || p.distanceToSqr(mc.player) > 96 * 96) continue;
			boolean self = p == mc.player && mc.options.getCameraType() == CameraType.FIRST_PERSON;
			player(f, p, s, self);
		}
		transients(f);
		f.arena.submit(ctx, ARENA);
		f.wind.submit(ctx, WIND);
		f.ring.submit(ctx, RING);
		f.trail.submit(ctx, TRAIL);
		f.flat.submit(ctx, FLAT);
		f.swirl.submit(ctx, SWIRL);
		f.star.submit(ctx, STAR);
	}

	private static void player(Frame f, Player p, BaraState s, boolean self) {
		float body = Mth.rotLerp(f.partial, p.yBodyRotO, p.yBodyRot);
		Vec3 feet = p.getPosition(f.partial);
		BaraAnim.View v = BaraAnim.view(p, s, f.partial, body);
		BaraAnim.Pose pose = BaraAnim.compute(v);
		float t = v.t();
		// Haki de l'Armement : poings durcis (le skin noircit déjà) -> traînées et hélice des bras en noir et rouge sombre
		f.haki = minepiece.noah.client.haki.buso.BusoVisual.coverage(p, f.partial) / minepiece.noah.haki.BusoTimeline.FULL;

		// ---- spirales de coupure (sur le morceau et sur le torse)
		for (int part : PARTS) {
			if (self && part != BaraAnim.RARM && part != BaraAnim.LARM) continue;
			Vec3 onPart = BaraAnim.cutOnPart(pose, part);
			Vec3 onBody = BaraAnim.cutOnBody(pose, part);
			double sep = onPart.distanceTo(onBody);
			float k = Mth.clamp((float) (sep - 1.0) / 3.0F, 0.0F, 1.0F);
			if (k <= 0.01F) continue;
			float size = (part == BaraAnim.HEAD ? 0.46F : 0.38F) * (0.6F + 0.4F * k);
			float spin = (float) (f.now * 0.25 + part * 1.7);
			int a = (int) (245 * k);
			// un peu avancées vers la caméra : la spirale n'est pas à moitié cachée dans le cube du membre
			if (!self || sep > 14.0) billboard(f.swirl, f.cam, towardCam(at(feet, onPart, body), f.cam, 0.16), size, spin, a << 24 | 0xFFFFFF);
			if (!self) billboard(f.swirl, f.cam, towardCam(at(feet, onBody, body), f.cam, 0.16), size * 0.9F, -spin, a << 24 | 0xFFFFFF);
		}

		// ---- traînées derrière les morceaux en vol
		switch (s.action()) {
			case BaraState.ROCKET -> rocket(f, p, s, v, pose, feet, body, self);
			case BaraState.FESTIVAL -> {
				for (int part : PARTS) {
					if (self && part == BaraAnim.HEAD) continue;
					// 1re personne : les bras tournent autour de la caméra, traînées plus fines et plus discrètes
					trail(f, v, feet, body, part, 14, self ? 0.35F : 0.6F, self ? 0.14F : 0.42F);
				}
				// cercle au sol : la zone que balaient les morceaux (rafale des bras, puis tout le corps, plus large)
				float k = window(t, 0, 8, BaraState.FESTIVAL_END, BaraState.FESTIVAL_LENGTH);
				if (k > 0.02F) {
					float kB = ease((t - BaraState.FESTIVAL_ALL + 4) / 10.0F);
					double radius = v.dist() / 0.75 * (0.6 + 0.4 * kB) + 0.6;
					// Festival lancé en vol (Corps morcelé) : la piste reste au sol, sous le haut du corps
					Vec3 ground = s.scattered() ? new Vec3(feet.x, s.ay(), feet.z) : feet;
					groundRing(f, ground.add(0, 0.06, 0), (float) radius, (float) (f.now * 0.06), (int) (225 * k) << 24);
				}
			}
			case BaraState.SCATTER -> scatter(f, p, s, feet, t, self);
			case BaraState.TORNADO -> {
				for (int part : PARTS) {
					if (self && part == BaraAnim.HEAD) continue;
					trail(f, v, feet, body, part, 16, 0.6F, 0.4F);
				}
				tornado(f, feet, v, t);
			}
			default -> {}
		}
		// W / X lancés pendant le Corps morcelé : les jambes sont restées au sol, le lien et la traînée restent visibles
		if (s.scattered()) scatter(f, p, s, feet, 100.0F, self);
		if (s.action() == BaraState.ROCKET && self) BaraArmView.submit(f.ctx, p, s, v, pose, feet, body, f.partial);
	}

	/** Poing fusée : traînée, hélice autour de la trajectoire, traits de vitesse. */
	private static void rocket(Frame f, Player p, BaraState s, BaraAnim.View v, BaraAnim.Pose pose, Vec3 feet, float body, boolean self) {
		float t = v.t();
		if (t < BaraState.ROCKET_LAUNCH - 1 || t > BaraState.ROCKET_LENGTH) return;
		// 1re personne : pas de grande traînée depuis l'épaule (elle partirait de la caméra) ; l'hélice suffit
		if (!self) trail(f, v, feet, body, BaraAnim.RARM, 10, t < BaraState.ROCKET_REACH + 1 ? 1.0F : 0.5F, 0.6F);
		Vec3 dir = Vec3.directionFromRotation(s.pitch(), s.yaw());
		Vec3 start = at(feet, BaraAnim.cutOnBody(pose, BaraAnim.RARM), body);
		Vec3 fist = at(feet, BaraAnim.tip(pose, BaraAnim.RARM), body);
		double len = fist.subtract(start).dot(dir);
		if (len < 0.6) return;
		// estompage : apparaît au départ, s'efface au retour
		float fade = t < BaraState.ROCKET_REACH ? 1.0F : 1.0F - Mth.clamp((t - BaraState.ROCKET_REACH) / 8.0F, 0, 1);
		if (fade <= 0.02F) return;
		Vec3 side = dir.cross(new Vec3(0, 1, 0));
		if (side.lengthSqr() < 1.0E-4) side = new Vec3(1, 0, 0);
		side = side.normalize();
		Vec3 up = side.cross(dir).normalize();
		// hélice : deux brins rouge et orangé qui s'enroulent autour de la trajectoire
		for (int strand = 0; strand < 2; strand++) {
			List<Vec3> pts = new ArrayList<>();
			int n = Math.max(6, (int) (len * 5));
			for (int i = 0; i <= n; i++) {
				double d = len * i / n;
				double ang = d * 3.2 - f.now * 0.9 + strand * Math.PI;
				double r = 0.16 + 0.1 * (d / len);
				pts.add(start.add(dir.scale(d)).add(side.scale(Math.cos(ang) * r)).add(up.scale(Math.sin(ang) * r)));
			}
			int c = f.haki > 0.5F ? (strand == 0 ? HAKI_DARK : HAKI_RED) : (strand == 0 ? RED : ORANGE);
			ribbon(f.trail, f.cam, pts, 0.03F, f.haki > 0.5F ? 0.12F : 0.09F, 0, (int) (220 * fade), c, c);
		}
		// traits de vitesse : fines lignes blanches autour du sillage
		long seed = s.start() * 31L + p.getId();
		Random r = new Random(seed);
		for (int i = 0; i < 7; i++) {
			double ang = r.nextDouble() * Mth.TWO_PI, rad = 0.35 + r.nextDouble() * 0.35;
			double a = len * (0.05 + r.nextDouble() * 0.4), b = Math.min(len, a + len * (0.25 + r.nextDouble() * 0.4));
			Vec3 o = side.scale(Math.cos(ang) * rad).add(up.scale(Math.sin(ang) * rad));
			List<Vec3> pts = List.of(start.add(dir.scale(a)).add(o), start.add(dir.scale(b)).add(o));
			ribbon(f.trail, f.cam, pts, 0.0F, 0.045F, 0, (int) (200 * fade), CREAM, CREAM);
		}
	}

	/**
	 * Corps morcelé : lien en pointillés ondulés entre les jambes restées au sol et le haut du corps, traînée derrière le
	 * haut du corps quand il file (positions des derniers ticks).
	 */
	private static void scatter(Frame f, Player p, BaraState s, Vec3 feet, float t, boolean self) {
		float k = ease(t / 10.0F);
		Vec3 legs = new Vec3(s.ax(), s.ay() + 0.78, s.az());
		Vec3 waist = feet.add(0, 0.82, 0);
		double d = legs.distanceTo(waist);
		if (d > 0.5 && !self) {
			Vec3 dir = waist.subtract(legs).scale(1.0 / d);
			Vec3 side = dir.cross(new Vec3(0, 1, 0));
			if (side.lengthSqr() < 1.0E-4) side = new Vec3(1, 0, 0);
			side = side.normalize();
			int dashes = Math.max(2, (int) (d / 0.32));
			for (int i = 0; i < dashes; i++) {
				double a = (i + 0.15) / dashes, b = (i + 0.6) / dashes;
				List<Vec3> pts = new ArrayList<>(4);
				for (int j = 0; j <= 3; j++) {
					double u = a + (b - a) * j / 3.0;
					double wob = Math.sin(u * 9.0 - f.now * 0.35) * 0.12 * Math.sin(u * Math.PI);
					pts.add(legs.lerp(waist, u).add(side.scale(wob)).add(0, Math.sin(u * Math.PI) * Math.min(0.6, d * 0.12), 0));
				}
				int c = i % 2 == 0 ? ORANGE : YELLOW;
				ribbon(f.trail, f.cam, pts, 0.12F, 0.12F, (int) (230 * k), (int) (230 * k), c, c);
			}
		}
		// traînée du haut du corps
		List<Vec3> hist = HISTORY.get(p.getId());
		if (hist != null && hist.size() > 2) {
			List<Vec3> pts = new ArrayList<>(hist.size() + 1);
			pts.add(feet.add(0, 1.1, 0));
			double length = 0;
			Vec3 last = pts.get(0);
			for (int i = hist.size() - 1; i >= 0; i--) {
				Vec3 h = hist.get(i).add(0, 1.1, 0);
				length += h.distanceTo(last);
				last = h;
				pts.add(h);
			}
			if (length > 1.2 && !self) {
				int a = (int) (200 * Mth.clamp((float) (length - 1.2) / 2.0F, 0, 1));
				ribbon(f.trail, f.cam, pts, 0.7F, 0.0F, a, 0, ORANGE, RED);
				ribbon(f.trail, f.cam, pts, 0.25F, 0.0F, Math.min(255, a + 40), 0, CREAM, YELLOW);
			}
		}
	}

	/** Entonnoir de la Tornade : trois rubans en spirale qui s'évasent vers le haut et tournent. */
	private static void tornado(Frame f, Vec3 feet, BaraAnim.View v, float t) {
		float k = window(t, 0, 15, 105, 120);
		if (k <= 0.02F) return;
		double R = Math.max(10.0F, v.dist() * 16.0F / 0.9375F) / (16.0F / 0.9375F);
		double H = BaraAnim.TORNADO_HEIGHT * k;
		// silhouette de l'entonnoir : anneaux de vent empilés, étroits en bas, larges en haut, qui tournent de plus en plus vite
		int rings = 14;
		for (int i = 0; i < rings; i++) {
			double h = (i + 0.5) / rings;
			double r = BaraAnim.funnel(h, R) * k;
			double wob = Math.sin(f.now * 0.15 + h * 4.0) * 0.25 * h;
			Vec3 c = feet.add(Math.cos(f.now * 0.07) * wob, h * H, Math.sin(f.now * 0.07) * wob);
			float spin = (float) (f.now * (0.5 - h * 0.25) + i * 1.3);
			int col = lerpRgb(CREAM, i % 3 == 0 ? RED : ORANGE, (float) h);
			int a = (int) ((130 + 100 * Math.sin(h * Math.PI)) * k);
			disc(f.wind, f.cam, c, new Vec3(0, 1, 0), (float) r, spin, a << 24 | col);
			if (i % 2 == 0) disc(f.wind, f.cam, c.add(0, 0.12, 0), new Vec3(0, 1, 0), (float) (r * 0.82), -spin * 1.3F, (a / 2) << 24 | 0xFFFFFF);
		}
		// brins en spirale qui montent le long de l'entonnoir
		for (int strand = 0; strand < 6; strand++) {
			List<Vec3> pts = new ArrayList<>();
			for (int i = 0; i <= 90; i++) {
				double h = i / 90.0;
				double ang = h * 6.5 + f.now * 0.6 + strand * Math.PI / 3;
				double r = BaraAnim.funnel(h, R) * k * 1.04;
				pts.add(feet.add(Math.cos(ang) * r, h * H, Math.sin(ang) * r));
			}
			int c0 = strand % 2 == 0 ? CREAM : ORANGE;
			ribbon(f.trail, f.cam, pts, 0.04F, 0.09F, (int) (60 * k), (int) (170 * k), c0, strand % 3 == 0 ? RED : ORANGE);
		}
		groundRing(f, feet.add(0, 0.06, 0), (float) (R * 1.15 * k), (float) (f.now * 0.1), (int) (220 * k) << 24);
	}

	/** Traînée d'un morceau : l'animation est rejouée dans le passé (n échantillons d'un demi-tick). */
	private static void trail(Frame f, BaraAnim.View v, Vec3 feet, float body, int part, int n, float alpha, float width) {
		List<Vec3> pts = new ArrayList<>(n + 1);
		double length = 0;
		Vec3 last = null;
		for (int i = 0; i <= n; i++) {
			float tt = v.t() - i * 0.5F;
			if (tt < 0) break;
			BaraAnim.View past = v.at(tt, v.age() - i * 0.5F);
			Vec3 w = at(feet, BaraAnim.tip(BaraAnim.compute(past), part), body);
			if (last != null) length += w.distanceTo(last);
			pts.add(w);
			last = w;
		}
		if (pts.size() < 3 || length < 0.4) return;
		int a = (int) (255 * alpha * Mth.clamp((float) (length - 0.4) / 0.8F, 0, 1));
		if (f.haki > 0.5F && (part == BaraAnim.RARM || part == BaraAnim.LARM)) {
			// poing durci : sillage noir aux reflets rouge sombre
			ribbon(f.trail, f.cam, pts, width * 1.05F, 0.0F, a, 0, HAKI_RED, HAKI_DARK);
			ribbon(f.trail, f.cam, pts, width * 0.4F, 0.0F, Math.min(255, a + 40), 0, HAKI_DARK, HAKI_DARK);
			return;
		}
		ribbon(f.trail, f.cam, pts, width * 0.95F, 0.0F, a, 0, ORANGE, RED);
		ribbon(f.trail, f.cam, pts, width * 0.35F, 0.0F, Math.min(255, a + 30), 0, CREAM, YELLOW);
	}

	private static void transients(Frame f) {
		for (Sprite s : SPRITES) {
			float age = (float) (f.now - s.born);
			if (age < 0 || age > s.life) continue;
			float k = age / s.life;
			float grow = s.tex == SWIRL ? (float) Math.sin(Math.min(1.0F, k * 2.2F) * Mth.HALF_PI * 1.25F) / 0.92F : 0.4F + 0.6F * ease(k * 3.0F);
			int a = (int) (255 * (1.0F - ease((k - 0.35F) / 0.65F)));
			Batch b = s.tex == SWIRL ? f.swirl : f.star;
			billboard(b, f.cam, s.pos, s.size * grow, s.spin + age * (s.tex == SWIRL ? 0.35F : 0.05F), a << 24 | s.color);
		}
		for (Wave w : WAVES) {
			float age = (float) (f.now - w.born);
			if (age < 0 || age > w.life) continue;
			float k = age / w.life;
			float r = w.r0 + (w.r1 - w.r0) * (1.0F - (1.0F - k) * (1.0F - k));
			int a = (int) (230 * (1.0F - k));
			if (w.normal == null) billboard(f.ring, f.cam, w.pos, r, 0, a << 24 | w.color);
			else disc(f.ring, f.cam, w.pos, w.normal, r, age * 0.1F, a << 24 | w.color);
		}
		for (Streak s : STREAKS) {
			float age = (float) (f.now - s.born);
			if (age < 0 || age > s.life) continue;
			float k = age / s.life;
			int a = (int) (255 * (1.0F - k));
			ribbon(f.trail, f.cam, List.of(s.a, s.a.lerp(s.b, 0.5), s.b), 0.0F, s.width * (1.0F + k), a, a, s.color, s.color, true);
			ribbon(f.trail, f.cam, List.of(s.a, s.a.lerp(s.b, 0.5), s.b), 0.0F, s.width * 0.35F, a, a, 0xFFFFFF, 0xFFFFFF, true);
		}
		for (Confetti c : CONFETTI) {
			Vec3 pos = c.prev.lerp(c.pos, f.partial);
			float fade = Mth.clamp((c.life - c.age) / 12.0F, 0, 1);
			confettiQuad(f.flat, f.cam, pos, c.axis, c.spin + c.spinSpeed * f.partial, (int) (255 * fade) << 24 | c.color);
		}
	}

	// ------------------------------------------------------------------ primitives

	private static Vec3 at(Vec3 feet, Vec3 model, float body) {
		return feet.add(BaraAnim.toWorld(model, body));
	}

	private static Vec3 towardCam(Vec3 p, Vec3 cam, double d) {
		Vec3 to = cam.subtract(p);
		double l = to.length();
		return l < 1.0E-3 ? p : p.add(to.scale(Math.min(d, l * 0.5) / l));
	}

	private static Vector3f rel(Vec3 w, Vec3 cam) {
		return new Vector3f((float) (w.x - cam.x), (float) (w.y - cam.y), (float) (w.z - cam.z));
	}

	/** Carré face à la caméra, tourné de spin. */
	private static void billboard(Batch b, Vec3 cam, Vec3 pos, float size, float spin, int argb) {
		Vector3f c = rel(pos, cam);
		Vector3f to = new Vector3f(c).negate();
		if (to.lengthSquared() < 1.0E-6F) return;
		to.normalize();
		Vector3f right = new Vector3f(0, 1, 0).cross(to);
		if (right.lengthSquared() < 1.0E-6F) right.set(1, 0, 0);
		right.normalize();
		Vector3f up = new Vector3f(to).cross(right).normalize();
		float cs = Mth.cos(spin) * size * 0.5F, sn = Mth.sin(spin) * size * 0.5F;
		Vector3f r = new Vector3f(right).mul(cs).add(new Vector3f(up).mul(sn));
		Vector3f u = new Vector3f(up).mul(cs).sub(new Vector3f(right).mul(sn));
		b.quad(new Vector3f(c).sub(r).sub(u), new Vector3f(c).add(r).sub(u), new Vector3f(c).add(r).add(u), new Vector3f(c).sub(r).add(u),
				0, 1, 1, 0, argb, argb, argb, argb);
	}

	/** Disque plat de rayon r, de normale n (onde de choc orientée). */
	private static void disc(Batch b, Vec3 cam, Vec3 pos, Vec3 n, float r, float spin, int argb) {
		Vec3 nn = n.normalize();
		Vec3 a = Math.abs(nn.y) < 0.9 ? nn.cross(new Vec3(0, 1, 0)).normalize() : nn.cross(new Vec3(1, 0, 0)).normalize();
		Vec3 c2 = nn.cross(a).normalize();
		Vec3 e1 = a.scale(Math.cos(spin)).add(c2.scale(Math.sin(spin))).scale(r);
		Vec3 e2 = c2.scale(Math.cos(spin)).subtract(a.scale(Math.sin(spin))).scale(r);
		Vector3f c = rel(pos, cam);
		Vector3f v1 = new Vector3f((float) e1.x, (float) e1.y, (float) e1.z), v2 = new Vector3f((float) e2.x, (float) e2.y, (float) e2.z);
		b.quad(new Vector3f(c).sub(v1).sub(v2), new Vector3f(c).add(v1).sub(v2), new Vector3f(c).add(v1).add(v2), new Vector3f(c).sub(v1).add(v2),
				0, 0, 1, 1, argb, argb, argb, argb);
	}

	/** Bord de piste de cirque au sol (texture déjà colorée : argb ne sert qu'à l'opacité). */
	private static void groundRing(Frame f, Vec3 pos, float r, float spin, int argb) {
		disc(f.arena, f.cam, pos, new Vec3(0, 1, 0), r, spin, argb | 0xFFFFFF);
	}

	private static void confettiQuad(Batch b, Vec3 cam, Vec3 pos, Vector3f axis, float spin, int argb) {
		Vector3f c = rel(pos, cam);
		Vector3f a = new Vector3f(axis);
		Vector3f p1 = Math.abs(a.y) < 0.9F ? new Vector3f(a).cross(0, 1, 0).normalize() : new Vector3f(a).cross(1, 0, 0).normalize();
		Vector3f p2 = new Vector3f(a).cross(p1).normalize();
		float cs = Mth.cos(spin), sn = Mth.sin(spin);
		Vector3f w = new Vector3f(p1).mul(cs).add(new Vector3f(p2).mul(sn)).mul(0.055F);
		Vector3f h = new Vector3f(a).mul(0.032F);
		// teinte un peu plus sombre au dos (le papier tourne)
		int back = shade(argb, 0.7F + 0.3F * Math.abs(cs));
		b.quad(new Vector3f(c).sub(w).sub(h), new Vector3f(c).add(w).sub(h), new Vector3f(c).add(w).add(h), new Vector3f(c).sub(w).add(h),
				0, 0, 1, 1, back, back, back, back);
	}

	private static void ribbon(Batch b, Vec3 cam, List<Vec3> pts, float wHead, float wTail, int aHead, int aTail, int cHead, int cTail) {
		ribbon(b, cam, pts, wHead, wTail, aHead, aTail, cHead, cTail, false);
	}

	/**
	 * Ruban face à la caméra le long d'une ligne de points (le premier est la tête) : largeur, opacité et couleur passent
	 * de la tête à la queue. La texture est opaque au centre (v = 0,5) et douce sur les bords.
	 */
	private static void ribbon(Batch b, Vec3 cam, List<Vec3> pts, float wHead, float wTail, int aHead, int aTail, int cHead, int cTail,
			boolean pointed) {
		int n = pts.size();
		if (n < 2) return;
		Vector3f[] l = new Vector3f[n], r = new Vector3f[n];
		int[] col = new int[n];
		for (int i = 0; i < n; i++) {
			float k = i / (float) (n - 1);
			Vector3f p = rel(pts.get(i), cam);
			Vector3f tan = rel(pts.get(Math.min(n - 1, i + 1)), cam).sub(rel(pts.get(Math.max(0, i - 1)), cam));
			Vector3f side = new Vector3f(tan).cross(p);
			if (side.lengthSquared() < 1.0E-10F) side.set(0, 1, 0);
			float w = wHead + (wTail - wHead) * k;
			if (pointed) w *= Mth.sin(k * Mth.PI) * 0.9F + 0.1F;
			side.normalize().mul(w * 0.5F);
			l[i] = new Vector3f(p).add(side);
			r[i] = new Vector3f(p).sub(side);
			int a = Mth.clamp((int) (aHead + (aTail - aHead) * k), 0, 255);
			col[i] = a << 24 | lerpRgb(cHead, cTail, k);
		}
		for (int i = 0; i < n - 1; i++) {
			float u0 = i / (float) (n - 1), u1 = (i + 1) / (float) (n - 1);
			b.vtx(l[i], u0, 0, col[i]);
			b.vtx(l[i + 1], u1, 0, col[i + 1]);
			b.vtx(r[i + 1], u1, 1, col[i + 1]);
			b.vtx(r[i], u0, 1, col[i]);
		}
	}

	static int lerpRgb(int a, int b, float k) {
		int r = (int) ((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * k);
		int g = (int) ((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * k);
		int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * k);
		return r << 16 | g << 8 | bl;
	}

	private static int shade(int argb, float k) {
		int r = (int) ((argb >> 16 & 255) * k), g = (int) ((argb >> 8 & 255) * k), bl = (int) ((argb & 255) * k);
		return argb & 0xFF000000 | r << 16 | g << 8 | bl;
	}

	static float ease(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}

	static float window(float t, float a, float b, float c, float d) {
		return Math.min(ease((t - a) / (b - a)), 1.0F - ease((t - c) / (d - c)));
	}
}
