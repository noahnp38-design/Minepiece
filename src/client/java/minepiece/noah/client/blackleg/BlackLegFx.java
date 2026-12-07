package minepiece.noah.client.blackleg;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import minepiece.noah.MinePiece;
import minepiece.noah.ability.blackleg.BlackLegFxPayload;
import minepiece.noah.ability.blackleg.BlackLegMoves;
import minepiece.noah.client.ComfortConfig;
import minepiece.noah.client.cinematic.CameraShake;
import minepiece.noah.client.gura.GuraMesh;
import minepiece.noah.client.mera.FlameMesh;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Effets de la Jambe Noire dans le monde, tous dessinés à la main (géométrie du mod, pas de particules vanilla pour les
 * formes ; seuls la poussière et les débris de sol en sont) :
 * <ul>
 *   <li>Diable Jambe : flammes animées le long de la jambe droite (genou -> pointe du pied), lueur, braises qui montent ;</li>
 *   <li>traînées des pieds pendant les coups (air blanc, feu en mode Diable), calculées depuis l'animation (le passé de la
 *       jambe est rejoué : traînée lisse quelle que soit la cadence d'images) ;</li>
 *   <li>images rémanentes du corps pendant les élans en mode Diable ;</li>
 *   <li>impacts (onde de compression, éclair, croissant de feu), déflagration au sol du Flambage Shot (anneau de pression,
 *       fissures, poussière, explosion de feu), réceptions, étincelles de la vrille et embrasement de l'activation, fumée
 *       de l'extinction.</li>
 * </ul>
 * Rien ne touche au terrain : les fissures sont des décalques qui s'effacent. Palette du feu : #9C1400, #FF3100,
 * #FF7900, #FFC928, #FFF4C2 (jamais de bleu).
 */
public final class BlackLegFx {
	public static final int DEEP = 0x9C1400, RED = 0xFF3100, ORANGE = 0xFF7900, GOLD = 0xFFC928, WHITE = 0xFFF4C2;
	private static final int AIR = 0xF4F1EA, DUST = 0xB9A98F, SMOKE_GREY = 0x4E4844;
	public static final Identifier CRESCENT = MinePiece.id("textures/fx/blackleg/flame_crescent.png");
	public static final Identifier PRESSURE = MinePiece.id("textures/fx/blackleg/pressure_ring.png");
	private static final int FB = GuraMesh.FULL_BRIGHT;
	/** Échelle du modèle du joueur (AvatarRenderer.scale). */
	private static final float PLAYER_SCALE = 0.9375F;

	private static final int K_IMPACT = 0, K_SLAM = 1, K_LAND = 2, K_POP = 3, K_DUST = 4, K_SMOKE = 5, K_CRACK = 6, K_SPEED = 7;

	private static final class Fx {
		final int kind;
		final Vec3 at;
		final Vec3 dir;
		final double born;
		final float life;
		final float size;
		final boolean fire;
		final float seed;
		final int hit;

		Fx(int kind, Vec3 at, Vec3 dir, double born, float life, float size, boolean fire, float seed, int hit) {
			this.kind = kind;
			this.at = at;
			this.dir = dir;
			this.born = born;
			this.life = life;
			this.size = size;
			this.fire = fire;
			this.seed = seed;
			this.hit = hit;
		}
	}

	private static final List<Fx> EFFECTS = new ArrayList<>();
	/** Positions des joueurs aux derniers ticks (0 = la plus récente), pour rejouer le passé des jambes. */
	private static final Map<Integer, ArrayDeque<Vec3>> HISTORY = new HashMap<>();
	/** Temps de la technique déjà parcouru pour les événements (pops des coups de pied, poussière). */
	private static final Map<Integer, Float> EVENT_T = new HashMap<>();
	/** Éclair à l'écran (0..1) et sa couleur, pour BlackLegHud. */
	private static float flash;
	private static int flashColor = WHITE;
	private static double flashAt = -100;

	private BlackLegFx() {}

	public static void clear() {
		EFFECTS.clear();
		HISTORY.clear();
		EVENT_T.clear();
		flash = 0;
	}

	// ------------------------------------------------------------------ annonces du serveur

	static void start(Entity e, String name, Vec3 origin, float yaw, float seed) {
		EVENT_T.put(e.getId(), -0.01F);
		HISTORY.remove(e.getId());
	}

	static void impact(Entity caster, Vec3 at, boolean fire, float yaw, int hit) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return;
		}
		double now = level.getGameTime();
		float r = Mth.DEG_TO_RAD * yaw;
		Vec3 fwd = new Vec3(-Mth.sin(r), 0, Mth.cos(r));
		boolean big = hit != BlackLegFxPayload.HIT_EXTRA;
		EFFECTS.add(new Fx(K_IMPACT, at, fwd, now, big ? 10 : 6, big ? 1.0F : 0.55F, fire, level.getRandom().nextFloat() * 100, hit));
		shake(at, big ? (fire ? 1.4F : 0.9F) : 0.25F, big ? 7 : 3);
		if (big) {
			flash(at, fire ? 0.45F : 0.25F, fire ? GOLD : WHITE);
		}
		RandomSource rnd = level.getRandom();
		for (int i = 0; i < (big ? 10 : 3); i++) {
			level.addParticle(ParticleTypes.CLOUD, at.x, at.y, at.z, (rnd.nextDouble() - 0.5) * 0.25, rnd.nextDouble() * 0.12,
					(rnd.nextDouble() - 0.5) * 0.25);
		}
	}

	static void slam(Vec3 at, float radius, float yaw, boolean fire) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return;
		}
		double now = level.getGameTime();
		float seed = level.getRandom().nextFloat() * 100;
		EFFECTS.add(new Fx(K_SLAM, at, Vec3.ZERO, now, fire ? 26 : 18, radius, fire, seed, 0));
		EFFECTS.add(new Fx(K_CRACK, at, Vec3.ZERO, now, 70, radius * 0.75F, fire, seed, 0));
		for (int i = 0; i < 6; i++) {
			EFFECTS.add(new Fx(K_SMOKE, at.add(0, 0.3, 0), Vec3.ZERO, now + i, 40, radius * 0.5F, fire, seed + i * 7, i));
		}
		shake(at, fire ? 2.4F : 1.6F, fire ? 14 : 10);
		flash(at, fire ? 0.7F : 0.3F, fire ? ORANGE : WHITE);
		debris(level, at, radius, fire ? 46 : 30);
	}

	static void land(Vec3 at, boolean fire) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return;
		}
		EFFECTS.add(new Fx(K_LAND, at, Vec3.ZERO, level.getGameTime(), 10, 1.0F, fire, level.getRandom().nextFloat() * 100, 0));
		debris(level, at, 0.8F, 6);
	}

	private static void debris(ClientLevel level, Vec3 at, float radius, int count) {
		BlockPos below = BlockPos.containing(at.x, at.y - 0.2, at.z);
		BlockState s = level.getBlockState(below);
		if (s.isAir()) {
			return;
		}
		RandomSource r = level.getRandom();
		for (int i = 0; i < count; i++) {
			double a = r.nextDouble() * Math.PI * 2, d = r.nextDouble() * radius;
			double x = at.x + Math.cos(a) * d, z = at.z + Math.sin(a) * d;
			level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, s), x, at.y + 0.1, z, Math.cos(a) * 0.25, 0.25 + r.nextDouble() * 0.45,
					Math.sin(a) * 0.25);
		}
	}

	private static void shake(Vec3 at, float strength, int ticks) {
		Entity viewer = Minecraft.getInstance().getCameraEntity();
		if (viewer == null) {
			return;
		}
		float near = (float) Mth.clamp(1.0 - viewer.position().distanceTo(at) / 28.0, 0.0, 1.0);
		CameraShake.shake(strength * near, ticks);
	}

	private static void flash(Vec3 at, float strength, int color) {
		Minecraft mc = Minecraft.getInstance();
		Entity viewer = mc.getCameraEntity();
		if (viewer == null || mc.level == null) {
			return;
		}
		float near = (float) Mth.clamp(1.0 - viewer.position().distanceTo(at) / 24.0, 0.0, 1.0);
		if (strength * near > flash * Math.max(0.0F, 1.0F - (float) (mc.level.getGameTime() - flashAt) / 5.0F)) {
			flash = strength * near;
			flashColor = color;
			flashAt = mc.level.getGameTime();
		}
	}

	/** Éclair à l'écran (alpha 0..1, couleur) : bref, atténué par l'option de confort « flashs ». */
	static float screenFlash(float partial, int[] color) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || flash <= 0) {
			return 0;
		}
		float age = (float) (mc.level.getGameTime() + partial - flashAt);
		color[0] = flashColor;
		return age < 0 || age > 5 ? 0 : flash * (1.0F - age / 5.0F) * ComfortConfig.flashScale();
	}

	// ------------------------------------------------------------------ tick

	static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		double now = level.getGameTime();
		EFFECTS.removeIf(f -> now - f.born > f.life + 1);
		HISTORY.keySet().removeIf(id -> level.getEntity(id) == null);
		for (Player p : level.players()) {
			BlackLegAnimator.Action a = BlackLegAnimator.action(p);
			boolean hot = BlackLegAnimator.diable(p);
			if (a == null && !hot) {
				continue;
			}
			ArrayDeque<Vec3> h = HISTORY.computeIfAbsent(p.getId(), id -> new ArrayDeque<>());
			h.addFirst(p.position());
			while (h.size() > 16) {
				h.removeLast();
			}
			if (a != null) {
				events(level, p, a, now);
			}
			// Diable Jambe : quelques étincelles qui tombent du pied (le reste est dessiné)
			if (hot && BlackLegAnimator.heat(p, 0) > 0.6F && level.getRandom().nextInt(4) == 0) {
				Vec3 foot = legPoint(p, 0.0F, "fx_foot.R");
				if (foot != null) {
					level.addParticle(ParticleTypes.SMALL_FLAME, foot.x, foot.y, foot.z, 0, 0.02, 0);
				}
			}
		}
	}

	/** Événements de l'animation franchis depuis le dernier tick : pops d'air des coups, poussière des élans et sauts. */
	private static void events(ClientLevel level, Player p, BlackLegAnimator.Action a, double now) {
		if (a.anim == null) {
			return;
		}
		float t = a.time(p, 0.0F);
		float prev = EVENT_T.getOrDefault(p.getId(), -0.01F);
		EVENT_T.put(p.getId(), t);
		boolean fire = a.enhanced();
		for (int i = 0; i < a.anim.eventNames().length; i++) {
			float et = a.anim.eventFrames()[i] / 3.0F;
			if (et <= prev || et > t) {
				continue;
			}
			String n = a.anim.eventNames()[i];
			switch (n) {
				case "kick_R", "kick_L" -> {
					Vec3 toe = pastPoint(p, a, t - et, n.endsWith("R") ? "fx_toe.R" : "fx_toe.L");
					if (toe != null) {
						EFFECTS.add(new Fx(K_POP, toe, forward(a.yaw), now, 5, 0.45F, fire, i * 13.0F, 0));
					}
				}
				case "dash", "jump", "crouch", "brake", "stomp" -> {
					EFFECTS.add(new Fx(K_DUST, p.position(), forward(a.yaw), now, 14, n.equals("dash") ? 1.3F : 0.9F, fire, i * 7.0F, 0));
					if (n.equals("dash")) {
						EFFECTS.add(new Fx(K_SPEED, p.position().add(0, 1, 0), forward(a.yaw), now, 7, 1.0F, fire, i * 3.0F, 0));
					}
					if (n.equals("stomp")) {
						for (int k = 0; k < 5; k++) {
							EFFECTS.add(new Fx(K_SMOKE, p.position().add(0, 0.4, 0), Vec3.ZERO, now + k, 30, 0.7F, false, k * 11.0F, k));
						}
					}
				}
				case "ignite" -> {
					Vec3 foot = pastPoint(p, a, t - et, "fx_foot.R");
					if (foot != null) {
						flash(foot, 0.55F, GOLD);
						shake(foot, 0.8F, 6);
					}
				}
				default -> {
				}
			}
		}
	}

	private static Vec3 forward(float yaw) {
		float r = yaw * Mth.DEG_TO_RAD;
		return new Vec3(-Mth.sin(r), 0, Mth.cos(r));
	}

	// ------------------------------------------------------------------ squelette -> monde

	/** Point du modèle (px) vers le monde : position du joueur, cap du corps, échelle du joueur. */
	static Vec3 modelToWorld(Vec3 base, float yawDeg, float scale, float mx, float my, float mz) {
		float b = yawDeg * Mth.DEG_TO_RAD;
		float cb = Mth.cos(b), sb = Mth.sin(b);
		float k = PLAYER_SCALE * scale / 16.0F;
		double x = (mx * cb + mz * sb) * k;
		double z = (mx * sb - mz * cb) * k;
		double y = (1.501F * 16.0F - my) * k;
		return base.add(x, y, z);
	}

	private static final float[] TMP = new float[3];

	/** Point d'attache (fx_*) de la pose courante du joueur dans le monde, ou une approximation sur le modèle vanilla. */
	static Vec3 legPoint(Player p, float partial, String attach) {
		BlackLegRig.Skeleton s = BlackLegRig.skeleton();
		BlackLegRig.Attach at = s.attach(attach);
		if (at == null) {
			return null;
		}
		Vec3 base = p.getPosition(partial);
		float yaw = BlackLegAnimator.bodyYaw(p, partial);
		BlackLegRig.Pose pose = BlackLegAnimator.pose(p, partial);
		if (pose != null) {
			BlackLegRig.transform(s, pose, at.bone(), at.x(), at.y(), at.z(), TMP);
			return modelToWorld(base, yaw, p.getScale(), TMP[0], TMP[1], TMP[2]);
		}
		// corps vanilla : jambe droite qui balance avec la marche (même formule que le modèle humanoïde)
		float pos = p.walkAnimation.position(partial), speed = Math.min(1.0F, p.walkAnimation.speed(partial));
		float rot = (at.x() < 0 ? Mth.cos(pos * 0.6662F) : Mth.cos(pos * 0.6662F + Mth.PI)) * 1.4F * speed;
		float hx = at.x() < 0 ? -1.9F : 1.9F, hy = 12.0F;
		float dy = at.y() - hy, dz = at.z();
		float c = Mth.cos(rot), sn = Mth.sin(rot);
		float ry = dy * c - dz * sn, rz = dy * sn + dz * c;
		return modelToWorld(base, yaw, p.getScale(), hx, hy + ry, rz);
	}

	/** Position du joueur « back » ticks avant l'image (historique des ticks, interpolé). */
	private static Vec3 pastPos(Player p, float partial, float back) {
		ArrayDeque<Vec3> h = HISTORY.get(p.getId());
		if (h == null || h.size() < 2) {
			return p.getPosition(partial);
		}
		float c = 1.0F - partial + back;
		int i = Mth.floor(c);
		float f = c - i;
		Vec3 a = nth(h, i), b = nth(h, i + 1);
		return a.lerp(b, f);
	}

	private static Vec3 nth(ArrayDeque<Vec3> h, int i) {
		int k = Mth.clamp(i, 0, h.size() - 1);
		Iterator<Vec3> it = h.iterator();
		Vec3 v = it.next();
		for (int j = 0; j < k; j++) {
			v = it.next();
		}
		return v;
	}

	private static BlackLegRig.Pose pastPose;

	/** Point d'attache de la technique rejouée « back » ticks plus tôt (pose de l'animation seule). */
	private static Vec3 pastPoint(Player p, BlackLegAnimator.Action a, float back, String attach) {
		return pastPoint(p, a, 0.0F, back, attach);
	}

	private static Vec3 pastPoint(Player p, BlackLegAnimator.Action a, float partial, float back, String attach) {
		BlackLegRig.Skeleton s = BlackLegRig.skeleton();
		BlackLegRig.Attach at = s.attach(attach);
		if (at == null || a.anim == null) {
			return null;
		}
		if (pastPose == null) {
			pastPose = new BlackLegRig.Pose(s.bones().length);
		}
		float t = a.time(p, partial) - back;
		BlackLegRig.sample(a.anim, t * 3.0F, pastPose);
		BlackLegRig.transform(s, pastPose, at.bone(), at.x(), at.y(), at.z(), TMP);
		return modelToWorld(pastPos(p, partial, back), a.yaw, p.getScale(), TMP[0], TMP[1], TMP[2]);
	}

	// ------------------------------------------------------------------ rendu

	private record Ctx(PoseStack ps, SubmitNodeCollector col, Vec3 cam, Quaternionf camRot, float partial, double now) {
		Vector3f rel(Vec3 w) {
			return new Vector3f((float) (w.x - this.cam.x), (float) (w.y - this.cam.y), (float) (w.z - this.cam.z));
		}
	}

	public static void render(LevelRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		var ls = ctx.levelState();
		float partial = ls.worldPartialTicks;
		Ctx c = new Ctx(ctx.poseStack(), ctx.submitNodeCollector(), ls.cameraRenderState.pos, mc.gameRenderer.mainCamera().rotation(), partial,
				ls.gameTime + partial);
		boolean firstPerson = mc.options.getCameraType().isFirstPerson();
		for (Player p : level.players()) {
			if (p.isInvisible() || p.position().distanceToSqr(c.cam) > 96 * 96) {
				continue;
			}
			boolean self = p == mc.getCameraEntity() && firstPerson;
			float heat = BlackLegAnimator.heat(p, partial);
			if (heat > 0.02F && !self) {
				legFlames(c, p, heat);
			}
			BlackLegAnimator.Action a = BlackLegAnimator.action(p);
			if (a != null && a.anim != null) {
				float t = a.time(p, partial);
				if (BlackLegClient.isAttack(a.name)) {
					trails(c, p, a, t);
					if (!self) {
						afterimages(c, p, a, t);
					}
				} else if (a.name.equals(BlackLegMoves.ACTIVATION)) {
					activation(c, p, a, t);
				}
			}
		}
		List<Fx> smoke = new ArrayList<>();
		for (Fx f : EFFECTS) {
			float age = (float) (c.now - f.born);
			if (age < 0 || age > f.life) {
				continue;
			}
			if (f.kind == K_SMOKE) {
				smoke.add(f);
				continue;
			}
			switch (f.kind) {
				case K_IMPACT -> impactFx(c, f, age);
				case K_SLAM -> slamFx(c, f, age);
				case K_LAND -> landFx(c, f, age);
				case K_POP -> popFx(c, f, age);
				case K_DUST -> dustFx(c, f, age);
				case K_CRACK -> crackFx(c, f, age);
				case K_SPEED -> speedFx(c, f, age);
				default -> {
				}
			}
		}
		smokeFx(c, smoke);
	}

	private static RenderType glowType(Identifier tex) {
		return RenderTypes.entityTranslucentEmissive(tex);
	}

	private static int argb(float a, int rgb) {
		return GuraMesh.argb(Mth.clamp(a, 0.0F, 1.0F), rgb);
	}

	private static int lerpRgb(int a, int b, float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		int r = (int) Mth.lerp(k, a >> 16 & 255, b >> 16 & 255);
		int g = (int) Mth.lerp(k, a >> 8 & 255, b >> 8 & 255);
		int bl = (int) Mth.lerp(k, a & 255, b & 255);
		return r << 16 | g << 8 | bl;
	}

	// ---- Diable Jambe : flammes de la jambe

	private static final String[] FLAME_POINTS = {"fx_knee.R", "fx_shin.R", "fx_ankle.R", "fx_foot.R", "fx_toe.R", "fx_heel.R"};

	private static void legFlames(Ctx c, Player p, float heat) {
		Vec3[] pts = new Vec3[FLAME_POINTS.length];
		for (int i = 0; i < pts.length; i++) {
			pts[i] = legPoint(p, c.partial, FLAME_POINTS[i]);
			if (pts[i] == null) {
				return;
			}
		}
		Vec3 vel = p.getPosition(c.partial).subtract(p.getPosition(Math.max(0.0F, c.partial - 1.0F)));
		Vector3f up = new Vector3f((float) -vel.x * 1.6F, 1.0F, (float) -vel.z * 1.6F).normalize();
		float time = (float) c.now;
		int seed = p.getId() * 131;
		// points le long de la jambe : plus de feu vers le pied
		List<Vector3f> bases = new ArrayList<>();
		List<Float> weights = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			float s = i / 3.0F;
			bases.add(c.rel(pts[0].lerp(pts[2], s)));
			weights.add(0.45F + 0.35F * s);
		}
		bases.add(c.rel(pts[3]));
		weights.add(1.0F);
		bases.add(c.rel(pts[4]));
		weights.add(0.85F);
		bases.add(c.rel(pts[5]));
		weights.add(0.8F);
		c.col.submitCustomGeometry(c.ps, glowType(FlameMesh.SHEET), (pose, vc) -> {
			for (int i = 0; i < bases.size(); i++) {
				for (int k = 0; k < 2; k++) {
					float h = FlameMesh.hash(seed + i * 17 + k * 5);
					float w = weights.get(i) * heat;
					Vector3f b = new Vector3f(bases.get(i)).add((h - 0.5F) * 0.08F, -0.04F, (FlameMesh.hash(seed + i * 3 + k) - 0.5F) * 0.08F);
					float height = (0.32F + 0.26F * h) * w * (0.85F + 0.15F * Mth.sin(time * 0.7F + i));
					int col = argb((0.55F + 0.35F * h) * heat, k == 0 ? lerpRgb(GOLD, ORANGE, h) : lerpRgb(ORANGE, RED, h));
					FlameMesh.sprite(vc, pose, b, up, height, height * 0.62F, col, (int) (time * 0.75F) + i * 3 + k * 5, (i + k) % 2 == 0);
				}
			}
		});
		Vector3f foot = c.rel(pts[3]), knee = c.rel(pts[0]);
		c.col.submitCustomGeometry(c.ps, glowType(FlameMesh.GLOW), (pose, vc) -> {
			float pulse = 0.85F + 0.15F * Mth.sin(time * 0.45F);
			FlameMesh.glow(vc, pose, foot, 0.75F * pulse, argb(0.42F * heat, RED), c.camRot, 0.0F);
			FlameMesh.glow(vc, pose, foot, 0.36F, argb(0.5F * heat, GOLD), c.camRot, 0.0F);
			FlameMesh.glow(vc, pose, knee, 0.42F, argb(0.22F * heat, ORANGE), c.camRot, 0.0F);
		});
		c.col.submitCustomGeometry(c.ps, glowType(FlameMesh.EMBER), (pose, vc) ->
				FlameMesh.embers(vc, pose, foot, 7, 0.05F, -2.0F, 16.0F, time, 0.045F, 0.95F * heat, c.camRot, seed, true));
	}

	// ---- traînées des pieds

	private static void trails(Ctx c, Player p, BlackLegAnimator.Action a, float t) {
		boolean fire = a.enhanced();
		final int n = 10;
		final float step = 0.28F;
		for (int foot = 0; foot < 2; foot++) {
			String toeName = foot == 0 ? "fx_toe.R" : "fx_toe.L", shinName = foot == 0 ? "fx_shin.R" : "fx_shin.L";
			Vector3f[] toe = new Vector3f[n + 1], shin = new Vector3f[n + 1];
			float[] speed = new float[n + 1];
			for (int k = 0; k <= n; k++) {
				float back = k * step;
				if (t - back < 0) {
					return;
				}
				Vec3 tw = pastPoint(p, a, c.partial, back, toeName), sw = pastPoint(p, a, c.partial, back, shinName);
				if (tw == null || sw == null) {
					return;
				}
				toe[k] = c.rel(tw);
				shin[k] = c.rel(sw.lerp(tw, 0.35));
			}
			float max = 0;
			for (int k = 0; k < n; k++) {
				speed[k] = toe[k].distance(toe[k + 1]) / step;
				max = Math.max(max, speed[k]);
			}
			if (max < 0.45F) {
				continue;
			}
			RenderType rt = glowType(FlameMesh.TRAIL);
			c.col.submitCustomGeometry(c.ps, rt, (pose, vc) -> {
				for (int k = 0; k < n; k++) {
					float s0 = Mth.clamp((speed[k] - 0.45F) / 1.2F, 0.0F, 1.0F);
					if (s0 <= 0.01F) {
						continue;
					}
					float f0 = 1.0F - k / (float) n, f1 = 1.0F - (k + 1) / (float) n;
					int c0 = fire ? argb(0.85F * s0 * f0, lerpRgb(WHITE, ORANGE, 1 - f0)) : argb(0.38F * s0 * f0, AIR);
					int c1 = fire ? argb(0.85F * s0 * f1, lerpRgb(ORANGE, RED, 1 - f1)) : argb(0.38F * s0 * f1, AIR);
					Vector3f n0 = new Vector3f(shin[k]).sub(toe[k]).cross(new Vector3f(toe[k + 1]).sub(toe[k]));
					if (n0.lengthSquared() < 1.0E-8F) {
						n0.set(0, 1, 0);
					}
					n0.normalize();
					float u0 = k / (float) n, u1 = (k + 1) / (float) n;
					GuraMesh.v(vc, pose, toe[k].x, toe[k].y, toe[k].z, c0, u0, 0.0F, n0.x, n0.y, n0.z, FB);
					GuraMesh.v(vc, pose, toe[k + 1].x, toe[k + 1].y, toe[k + 1].z, c1, u1, 0.0F, n0.x, n0.y, n0.z, FB);
					GuraMesh.v(vc, pose, shin[k + 1].x, shin[k + 1].y, shin[k + 1].z, c1, u1, 1.0F, n0.x, n0.y, n0.z, FB);
					GuraMesh.v(vc, pose, shin[k].x, shin[k].y, shin[k].z, c0, u0, 1.0F, n0.x, n0.y, n0.z, FB);
				}
			});
			if (fire) {
				// flammes arrachées le long de la traînée
				c.col.submitCustomGeometry(c.ps, glowType(FlameMesh.SHEET), (pose, vc) -> {
					for (int k = 1; k < n; k += 2) {
						float s0 = Mth.clamp((speed[k] - 0.6F) / 1.2F, 0.0F, 1.0F);
						if (s0 <= 0.01F) {
							continue;
						}
						float f = 1.0F - k / (float) n;
						Vector3f up = new Vector3f(toe[k - 1]).sub(toe[k + 1]);
						if (up.lengthSquared() < 1.0E-6F) {
							continue;
						}
						up.normalize();
						FlameMesh.sprite(vc, pose, toe[k], up, 0.35F * f, 0.25F * f, argb(0.7F * s0 * f, ORANGE), (int) (c.now * 0.8) + k, k % 4 == 1);
					}
				});
			}
		}
	}

	// ---- images rémanentes

	private static void afterimages(Ctx c, Player p, BlackLegAnimator.Action a, float t) {
		boolean fire = a.enhanced();
		String base = BlackLegClient.base(a.name);
		float from, to;
		switch (base) {
			case BlackLegMoves.PREMIER -> {
				from = a.anim.event("dash") / 3.0F;
				to = a.anim.event("impact") / 3.0F + 1.0F;
			}
			case BlackLegMoves.EXTRA -> {
				if (!fire) {
					return;
				}
				from = a.anim.event("jump") / 3.0F;
				to = a.anim.event("final_impact") / 3.0F + 1.0F;
			}
			case BlackLegMoves.FLAMBAGE -> {
				if (!fire) {
					return;
				}
				from = a.anim.event("jump") / 3.0F;
				to = a.anim.event("impact") / 3.0F + 1.0F;
			}
			default -> {
				return;
			}
		}
		if (t < from || t > to + 3.0F || !(p instanceof AbstractClientPlayer acp)) {
			return;
		}
		Identifier skin = acp.getSkin().body().texturePath();
		boolean slim = acp.getSkin().model() == PlayerModelType.SLIM;
		BlackLegRig.Skeleton s = BlackLegRig.skeleton();
		int ghosts = fire ? 3 : 2;
		for (int g = 1; g <= ghosts; g++) {
			float back = g * (fire ? 1.3F : 1.6F);
			float gt = t - back;
			if (gt < from || gt > to) {
				continue;
			}
			BlackLegRig.Pose pose = new BlackLegRig.Pose(s.bones().length);
			BlackLegRig.sample(a.anim, gt * 3.0F, pose);
			Vec3 pos = pastPos(p, c.partial, back);
			float alpha = (fire ? 0.34F : 0.16F) * (1.0F - (g - 1) / (float) ghosts);
			int color = argb(alpha, fire ? (g == 1 ? GOLD : ORANGE) : AIR);
			c.ps.pushPose();
			c.ps.translate(pos.x - c.cam.x, pos.y - c.cam.y, pos.z - c.cam.z);
			c.ps.rotateDegrees(Axis.YP, 180.0F - a.yaw);
			c.ps.scale(-1.0F, -1.0F, 1.0F);
			float k = PLAYER_SCALE * p.getScale();
			c.ps.scale(k, k, k);
			c.ps.translate(0.0F, -1.501F, 0.0F);
			BlackLegBody.submit(c.ps, c.col, RenderTypes.entityTranslucentEmissive(skin), pose, slim, BlackLegBody.ALL & ~BlackLegBody.OUTER, FB,
					OverlayTexture.NO_OVERLAY, color, 0.0F, 0.0F);
			c.ps.popPose();
		}
	}

	// ---- activation : vrille, étincelles, embrasement

	private static void activation(Ctx c, Player p, BlackLegAnimator.Action a, float t) {
		Vec3 pos = p.getPosition(c.partial);
		float spinStart = a.anim.event("spin_start") / 3.0F, spinStop = a.anim.event("spin_stop") / 3.0F;
		float ignite = a.anim.event("ignite") / 3.0F, flare = a.anim.event("flare") / 3.0F;
		float time = (float) c.now;
		int seed = p.getId() * 77;
		Vector3f feet = c.rel(pos.add(0, 0.03, 0));
		if (t >= spinStart && t <= spinStop + 4) {
			float k = Mth.clamp((t - spinStart) / 4.0F, 0.0F, 1.0F) * Mth.clamp((spinStop + 4 - t) / 4.0F, 0.0F, 1.0F);
			Vec3 toe = legPoint(p, c.partial, "fx_toe.R");
			Vector3f spark = toe == null ? feet : c.rel(toe);
			c.col.submitCustomGeometry(c.ps, glowType(FlameMesh.EMBER), (pose, vc) ->
					FlameMesh.embers(vc, pose, spark, 16, 0.2F, 3.0F, 7.0F, time, 0.04F, k, c.camRot, seed, true));
			c.col.submitCustomGeometry(c.ps, glowType(GuraMesh.RING), (pose, vc) -> {
				GuraMesh.ring(vc, pose, feet, new Vector3f(0, 1, 0), 0.45F, 1.5F, argb(0.28F * k, DUST), 32, -time * 0.5F, 0.08F, time);
				float heatRing = Mth.clamp((t - spinStart) / (spinStop - spinStart), 0.0F, 1.0F);
				GuraMesh.ring(vc, pose, feet, new Vector3f(0, 1, 0), 0.18F, 0.5F, argb(0.45F * k * heatRing, ORANGE), 24, time * 0.7F, 0.05F, time);
			});
		}
		if (t >= ignite && t < ignite + 12) {
			float u = (t - ignite) / 12.0F;
			Vec3 footW = legPoint(p, c.partial, "fx_foot.R");
			Vector3f foot = footW == null ? feet : c.rel(footW);
			c.col.submitCustomGeometry(c.ps, glowType(FlameMesh.GLOW), (pose, vc) -> {
				FlameMesh.glow(vc, pose, foot, 0.6F + 2.4F * (1 - (1 - u) * (1 - u)), argb(0.9F * (1 - u), WHITE), c.camRot, 0.0F);
				FlameMesh.glow(vc, pose, foot, 1.2F + 2.0F * u, argb(0.55F * (1 - u), ORANGE), c.camRot, 0.0F);
			});
			c.col.submitCustomGeometry(c.ps, glowType(FlameMesh.RING), (pose, vc) ->
					FlameMesh.ring(vc, pose, feet, new Vector3f(0, 1, 0), 0.2F + 2.6F * u, 0.5F + 3.0F * u, argb(0.7F * (1 - u), ORANGE), 40, time * 0.1F, 0.1F, time));
		}
		if (t >= flare && t < flare + 14) {
			float u = (t - flare) / 14.0F;
			Vec3 footW = legPoint(p, c.partial, "fx_foot.R");
			Vector3f foot = footW == null ? feet : c.rel(footW);
			c.col.submitCustomGeometry(c.ps, glowType(FlameMesh.FLAME), (pose, vc) ->
					FlameMesh.corona(vc, pose, foot, 0.22F, 12, 4.0F * (1 - u * 0.6F), 0.6F, time, time * 0.2F, argb(0.85F * (1 - u), GOLD), 4, seed));
		}
	}

	// ---- effets ponctuels

	private static void impactFx(Ctx c, Fx f, float age) {
		float u = age / f.life;
		Vector3f at = c.rel(f.at);
		Vector3f axis = new Vector3f((float) f.dir.x, (float) f.dir.y, (float) f.dir.z);
		float s = f.size;
		float time = (float) c.now;
		c.col.submitCustomGeometry(c.ps, glowType(PRESSURE), (pose, vc) -> {
			float r = s * (0.3F + 1.6F * (1 - (1 - u) * (1 - u)));
			GuraMesh.ring(vc, pose, at, axis, r * 0.7F, r, argb(0.75F * (1 - u), AIR), 32, f.seed, 0.06F, time);
			if (f.hit != BlackLegFxPayload.HIT_EXTRA) {
				float r2 = s * (0.2F + 2.4F * u);
				GuraMesh.ring(vc, pose, at, axis, r2 * 0.8F, r2, argb(0.4F * (1 - u), AIR), 32, -f.seed, 0.1F, time);
			}
		});
		c.col.submitCustomGeometry(c.ps, glowType(FlameMesh.GLOW), (pose, vc) -> {
			float k = Math.max(0.0F, 1.0F - u * 2.0F);
			FlameMesh.glow(vc, pose, at, s * (0.5F + 0.6F * u), argb(0.9F * k, f.fire ? GOLD : 0xFFFFFF), c.camRot, f.seed);
			if (f.fire) {
				FlameMesh.glow(vc, pose, at, s * (1.0F + 1.2F * u), argb(0.6F * (1 - u), ORANGE), c.camRot, -f.seed);
			}
		});
		// lignes de vitesse qui partent du point d'impact
		c.col.submitCustomGeometry(c.ps, glowType(FlameMesh.TRAIL), (pose, vc) -> {
			int lines = f.hit == BlackLegFxPayload.HIT_EXTRA ? 4 : 9;
			for (int i = 0; i < lines; i++) {
				float h1 = FlameMesh.hash((int) f.seed * 31 + i * 7), h2 = FlameMesh.hash((int) f.seed * 17 + i * 13);
				float th = h1 * Mth.TWO_PI, ph = (h2 - 0.5F) * 1.6F;
				Vector3f d = new Vector3f(Mth.cos(th) * Mth.cos(ph), Mth.sin(ph), Mth.sin(th) * Mth.cos(ph)).add(new Vector3f(axis).mul(0.8F)).normalize();
				Vector3f a0 = new Vector3f(d).mul(s * (0.3F + 1.4F * u)).add(at), a1 = new Vector3f(d).mul(s * (0.9F + 2.3F * u)).add(at);
				Vector3f side = new Vector3f(d).cross(new Vector3f(at).negate().normalize());
				if (side.lengthSquared() < 1.0E-6F) {
					continue;
				}
				side.normalize();
				GuraMesh.ribbon(vc, pose, a0, a1, side, 0.05F * s, 0.01F, argb(0.8F * (1 - u), f.fire ? GOLD : AIR), argb(0.0F, AIR), side);
			}
		});
		if (f.fire) {
			c.col.submitCustomGeometry(c.ps, glowType(FlameMesh.FLAME), (pose, vc) ->
					FlameMesh.corona(vc, pose, at, 0.2F * s, 10, 5.0F * (1 - u * 0.5F), 0.7F, time, f.seed, argb(0.9F * (1 - u), ORANGE), 4, (int) f.seed));
			c.col.submitCustomGeometry(c.ps, glowType(FlameMesh.EMBER), (pose, vc) ->
					FlameMesh.embers(vc, pose, at, 14, 0.25F * s, 2.0F, f.life, age, 0.06F, 1.0F, c.camRot, (int) f.seed, false));
			if (f.hit != BlackLegFxPayload.HIT_EXTRA) {
				crescent(c, f, at, axis, u);
			}
		}
	}

	/** Croissant de feu dans le plan du coup (vertical pour les coups avant et le talon, horizontal pour le coup final). */
	private static void crescent(Ctx c, Fx f, Vector3f at, Vector3f fwd, float u) {
		Vector3f a = new Vector3f(), b = new Vector3f();
		if (f.hit == BlackLegFxPayload.HIT_EXTRA_FINAL) {
			a.set(fwd);
			b.set(fwd.z, 0, -fwd.x);
		} else {
			a.set(fwd);
			b.set(0, f.hit == BlackLegFxPayload.HIT_FLAMBAGE ? -1 : 1, 0);
		}
		float r = f.size * (0.9F + 0.5F * u);
		float span = 2.4F, start = -1.2F;
		int segs = 18;
		float alpha = 0.95F * (1 - u);
		c.col.submitCustomGeometry(c.ps, glowType(CRESCENT), (pose, vc) -> {
			for (int i = 0; i < segs; i++) {
				float s0 = i / (float) segs, s1 = (i + 1) / (float) segs;
				float a0 = start + span * s0 + u * 0.6F, a1 = start + span * s1 + u * 0.6F;
				float w0 = 0.42F * f.size * Mth.sin(s0 * Mth.PI), w1 = 0.42F * f.size * Mth.sin(s1 * Mth.PI);
				Vector3f d0 = new Vector3f(a).mul(Mth.cos(a0)).add(new Vector3f(b).mul(Mth.sin(a0)));
				Vector3f d1 = new Vector3f(a).mul(Mth.cos(a1)).add(new Vector3f(b).mul(Mth.sin(a1)));
				Vector3f i0 = new Vector3f(d0).mul(r - w0).add(at), o0 = new Vector3f(d0).mul(r).add(at);
				Vector3f i1 = new Vector3f(d1).mul(r - w1).add(at), o1 = new Vector3f(d1).mul(r).add(at);
				Vector3f n = new Vector3f(a).cross(b);
				int col = argb(alpha, 0xFFFFFF);
				GuraMesh.v(vc, pose, i0.x, i0.y, i0.z, col, s0, 1.0F, n.x, n.y, n.z, FB);
				GuraMesh.v(vc, pose, o0.x, o0.y, o0.z, col, s0, 0.0F, n.x, n.y, n.z, FB);
				GuraMesh.v(vc, pose, o1.x, o1.y, o1.z, col, s1, 0.0F, n.x, n.y, n.z, FB);
				GuraMesh.v(vc, pose, i1.x, i1.y, i1.z, col, s1, 1.0F, n.x, n.y, n.z, FB);
			}
		});
	}

	private static void slamFx(Ctx c, Fx f, float age) {
		float u = age / f.life;
		Vector3f at = c.rel(f.at.add(0, 0.05, 0));
		float r = f.size;
		float time = (float) c.now;
		float e = 1 - (1 - u) * (1 - u);
		c.col.submitCustomGeometry(c.ps, glowType(PRESSURE), (pose, vc) -> {
			GuraMesh.ring(vc, pose, at, new Vector3f(0, 1, 0), r * (0.2F + 1.1F * e), r * (0.4F + 1.35F * e), argb(0.8F * (1 - u), AIR), 48, f.seed, 0.05F, time);
			GuraMesh.ring(vc, pose, new Vector3f(at).add(0, 0.3F, 0), new Vector3f(0, 1, 0), r * (0.1F + 1.6F * u), r * (0.3F + 1.9F * u),
					argb(0.35F * (1 - u), f.fire ? ORANGE : DUST), 48, -f.seed, 0.12F, time);
		});
		c.col.submitCustomGeometry(c.ps, glowType(FlameMesh.GLOW), (pose, vc) -> {
			float k = Math.max(0.0F, 1.0F - u * 3.0F);
			FlameMesh.glow(vc, pose, new Vector3f(at).add(0, 0.4F, 0), r * (0.6F + 0.8F * u), argb(0.85F * k, f.fire ? GOLD : 0xFFFFFF), c.camRot, f.seed);
		});
		if (f.fire) {
			// dôme de feu bref : il gonfle très vite puis s'efface (le premier tiers de la vie de l'effet)
			float su = Math.min(1.0F, u / 0.35F);
			if (su < 1.0F) {
				float shellR = r * (0.3F + 0.6F * (1 - (1 - su) * (1 - su)));
				float sa = 0.5F * (1 - su) * (1 - su);
				c.col.submitCustomGeometry(c.ps, glowType(FlameMesh.SURFACE), (pose, vc) ->
						FlameMesh.shell(vc, pose, new Vector3f(at).add(0, shellR * 0.35F, 0), shellR, argb(sa, lerpRgb(GOLD, ORANGE, su)), 24, 14,
								time, 0.08F, 0.12F));
			}
			c.col.submitCustomGeometry(c.ps, glowType(FlameMesh.FLAME), (pose, vc) ->
					FlameMesh.corona(vc, pose, new Vector3f(at).add(0, 0.2F, 0), r * 0.3F, 16, 4.0F * (1 - u * 0.4F), 0.7F, time, f.seed,
							argb(0.9F * (1 - u), lerpRgb(GOLD, RED, u)), 4, (int) f.seed, -0.2F));
			c.col.submitCustomGeometry(c.ps, glowType(FlameMesh.EMBER), (pose, vc) ->
					FlameMesh.embers(vc, pose, new Vector3f(at).add(0, 0.3F, 0), 26, 0.3F, 2.5F, f.life, age, 0.07F, 1.0F, c.camRot, (int) f.seed, false));
		}
	}

	private static void crackFx(Ctx c, Fx f, float age) {
		float a = age < 3 ? age / 3.0F : Math.max(0.0F, 1.0F - (age - 30) / (f.life - 30));
		if (a <= 0.01F) {
			return;
		}
		Vector3f at = c.rel(f.at.add(0, 0.02, 0));
		float r = f.size;
		c.col.submitCustomGeometry(c.ps, RenderTypes.entityTranslucent(GuraMesh.GROUND_CRACK), (pose, vc) -> {
			int col = argb(0.9F * a, f.fire ? 0x2A1410 : 0x2A2622);
			float rot = f.seed;
			float cr = Mth.cos(rot), sr = Mth.sin(rot);
			float[][] corners = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
			float[][] uv = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
			for (int k = 3; k >= 0; k--) {
				float x = corners[k][0] * r, z = corners[k][1] * r;
				GuraMesh.v(vc, pose, at.x + x * cr - z * sr, at.y, at.z + x * sr + z * cr, col, uv[k][0], uv[k][1], 0, 1, 0, LightTextureHelper.light(f.at));
			}
		});
		if (f.fire && age < 40) {
			float glowA = 0.6F * Math.max(0.0F, 1.0F - age / 40.0F);
			c.col.submitCustomGeometry(c.ps, glowType(GuraMesh.GROUND_CRACK), (pose, vc) -> {
				int col = argb(glowA, ORANGE);
				float rot = f.seed;
				float cr = Mth.cos(rot), sr = Mth.sin(rot);
				float[][] corners = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
				float[][] uv = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
				for (int k = 3; k >= 0; k--) {
					float x = corners[k][0] * r, z = corners[k][1] * r;
					GuraMesh.v(vc, pose, at.x + x * cr - z * sr, at.y + 0.005F, at.z + x * sr + z * cr, col, uv[k][0], uv[k][1], 0, 1, 0, FB);
				}
			});
		}
	}

	private static void landFx(Ctx c, Fx f, float age) {
		float u = age / f.life;
		Vector3f at = c.rel(f.at.add(0, 0.04, 0));
		float time = (float) c.now;
		c.col.submitCustomGeometry(c.ps, glowType(GuraMesh.RING), (pose, vc) ->
				GuraMesh.ring(vc, pose, at, new Vector3f(0, 1, 0), 0.2F + 1.2F * u, 0.5F + 1.5F * u, argb(0.35F * (1 - u), f.fire ? ORANGE : DUST), 32, f.seed, 0.1F, time));
		if (f.fire) {
			c.col.submitCustomGeometry(c.ps, glowType(FlameMesh.EMBER), (pose, vc) ->
					FlameMesh.embers(vc, pose, at, 10, 0.15F, 2.0F, f.life, age, 0.05F, 1.0F, c.camRot, (int) f.seed, false));
		}
	}

	private static void popFx(Ctx c, Fx f, float age) {
		float u = age / f.life;
		Vector3f at = c.rel(f.at);
		Vector3f axis = new Vector3f((float) f.dir.x, 0.0F, (float) f.dir.z);
		float time = (float) c.now;
		c.col.submitCustomGeometry(c.ps, glowType(PRESSURE), (pose, vc) ->
				GuraMesh.ring(vc, pose, at, axis, f.size * (0.2F + 0.8F * u), f.size * (0.35F + 1.0F * u), argb(0.55F * (1 - u), f.fire ? GOLD : AIR), 20, f.seed, 0.05F, time));
		if (f.fire) {
			c.col.submitCustomGeometry(c.ps, glowType(FlameMesh.GLOW), (pose, vc) ->
					FlameMesh.glow(vc, pose, at, 0.35F + 0.3F * u, argb(0.6F * (1 - u), ORANGE), c.camRot, f.seed));
		}
	}

	private static void dustFx(Ctx c, Fx f, float age) {
		float u = age / f.life;
		Vector3f at = c.rel(f.at.add(0, 0.05, 0));
		float time = (float) c.now;
		c.col.submitCustomGeometry(c.ps, RenderTypes.entityTranslucent(GuraMesh.RING), (pose, vc) ->
				GuraMesh.ring(vc, pose, at, new Vector3f(0, 1, 0), f.size * (0.15F + 0.6F * u), f.size * (0.4F + 0.9F * u), argb(0.45F * (1 - u), DUST), 28, f.seed,
						0.12F, time));
	}

	private static void speedFx(Ctx c, Fx f, float age) {
		float u = age / f.life;
		Vector3f at = c.rel(f.at);
		Vector3f fwd = new Vector3f((float) f.dir.x, 0, (float) f.dir.z);
		Vector3f side = new Vector3f(fwd.z, 0, -fwd.x);
		c.col.submitCustomGeometry(c.ps, glowType(FlameMesh.TRAIL), (pose, vc) -> {
			for (int i = 0; i < 10; i++) {
				float h1 = FlameMesh.hash((int) f.seed * 11 + i * 5), h2 = FlameMesh.hash((int) f.seed * 23 + i * 9);
				Vector3f o = new Vector3f(side).mul((h1 - 0.5F) * 1.4F).add(0, (h2 - 0.5F) * 1.6F, 0).add(at)
						.add(new Vector3f(fwd).mul(-0.5F + 3.0F * u + h2));
				Vector3f end = new Vector3f(fwd).mul(-(1.0F + 1.4F * h1)).add(o);
				GuraMesh.ribbon(vc, pose, o, end, new Vector3f(0, 1, 0), 0.035F, 0.005F, argb(0.5F * (1 - u), f.fire ? GOLD : AIR), argb(0.0F, AIR),
						new Vector3f(0, 1, 0));
			}
		});
	}

	/** Fumée (lourde, éclairée), triée du plus loin au plus près (elle écrit la profondeur). */
	private static void smokeFx(Ctx c, List<Fx> smoke) {
		if (smoke.isEmpty()) {
			return;
		}
		List<float[]> puffs = new ArrayList<>();
		for (Fx f : smoke) {
			float age = (float) (c.now - f.born);
			float u = age / f.life;
			for (int i = 0; i < 4; i++) {
				float h1 = FlameMesh.hash((int) f.seed * 13 + i * 7), h2 = FlameMesh.hash((int) f.seed * 29 + i * 3);
				float a = h1 * Mth.TWO_PI;
				float d = f.size * (0.3F + 0.9F * u) * (0.5F + h2);
				Vector3f p = c.rel(f.at).add(Mth.cos(a) * d, 0.2F + 1.6F * u * (0.6F + 0.6F * h2), Mth.sin(a) * d);
				float size = f.size * (0.3F + 0.7F * u) * (0.7F + 0.6F * h1);
				float alpha = 0.55F * (1 - u) * Math.min(1.0F, age / 3.0F);
				puffs.add(new float[] {p.x, p.y, p.z, size, alpha, h1 * 6.0F, f.fire ? 1 : 0});
			}
		}
		puffs.sort((x, y) -> Float.compare(y[0] * y[0] + y[1] * y[1] + y[2] * y[2], x[0] * x[0] + x[1] * x[1] + x[2] * x[2]));
		c.col.submitCustomGeometry(c.ps, RenderTypes.entityTranslucent(FlameMesh.SMOKE), (pose, vc) -> {
			for (float[] q : puffs) {
				GuraMesh.billboard(vc, pose, new Vector3f(q[0], q[1], q[2]), q[3], argb(q[4], q[6] > 0 ? 0x5A3A2C : SMOKE_GREY), c.camRot, q[5]);
			}
		});
	}

	/** Lumière du sol pour les décalques non lumineux. */
	private static final class LightTextureHelper {
		static int light(Vec3 at) {
			ClientLevel level = Minecraft.getInstance().level;
			if (level == null) {
				return FB;
			}
			BlockPos pos = BlockPos.containing(at.x, at.y + 0.1, at.z);
			return net.minecraft.util.LightCoordsUtil.pack(level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, pos),
					level.getBrightness(net.minecraft.world.level.LightLayer.SKY, pos));
		}
	}
}
