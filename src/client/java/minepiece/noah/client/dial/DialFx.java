package minepiece.noah.client.dial;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import minepiece.noah.client.ComfortConfig;
import minepiece.noah.client.cinematic.CameraShake;
import minepiece.noah.client.gura.GuraMesh;
import minepiece.noah.client.mera.FlameMesh;
import minepiece.noah.dial.DialAnim;
import minepiece.noah.dial.DialGear;
import minepiece.noah.dial.DialNet;
import minepiece.noah.dial.DialRules;
import minepiece.noah.dial.DialSource;
import minepiece.noah.dial.DialType;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Effets 3D des Dials (géométrie dessinée dans le monde) :
 *  - envoyés par le serveur (DialNet.FxPayload : sorte, Dial, point, direction, puissance) au tick exact de l'action ;
 *  - continus, lus sur l'action en cours de chaque joueur (DialGear.ACTION) : jet de flammes qui suit la main, posture
 *    d'absorption, charge du Reject, élan du Jet (traînée, anneaux, images rémanentes), nuage du Milky ;
 *  - tout part de la coquille (DialPose.hand : la main de l'animation), jamais d'une boule au milieu de l'écran.
 * Confort : flashs atténués (ComfortConfig.flashScale), secousses désactivables (CameraShake). Au-delà de 64 blocs,
 * rien n'est dessiné.
 */
public final class DialFx {
	private DialFx() {}

	private static final double VIEW = 64.0;
	private static final Identifier GLOW = GuraMesh.GLOW, RING = GuraMesh.RING, HALO = GuraMesh.HALO, CRACK = GuraMesh.GROUND_CRACK;

	/** Un effet ponctuel. */
	private static final class Fx {
		final int kind;
		final DialType dial;
		final Vec3 at, dir;
		final float power;
		final double born;
		final float life;
		final int entity;
		final int seed;
		/** Fragments (Reject). */
		List<Debris> debris;
		/** Sol sous le coup (Reject : fissures, anneau au sol). */
		Vec3 ground;

		Fx(int kind, DialType dial, Vec3 at, Vec3 dir, float power, double born, float life, int entity, int seed) {
			this.kind = kind;
			this.dial = dial;
			this.at = at;
			this.dir = dir;
			this.power = power;
			this.born = born;
			this.life = life;
			this.entity = entity;
			this.seed = seed;
		}
	}

	private record Debris(Vec3 from, Vec3 vel, Vector3f spin, float size, TextureAtlasSprite sprite) {}

	private static final List<Fx> EFFECTS = new ArrayList<>();
	/** Positions passées des joueurs en plein élan du Jet Dial (traînée, images rémanentes). */
	private static final Map<Integer, ArrayDeque<Vec3>> TRAILS = new HashMap<>();
	private static float dazzle, dazzleO, flash, flashO;
	private static final RandomSource RNG = RandomSource.create();

	public static void clear() {
		EFFECTS.clear();
		TRAILS.clear();
		dazzle = dazzleO = flash = flashO = 0.0F;
		DialPose.clear();
	}

	// ------------------------------------------------------------------ réception

	public static void dazzle(DialNet.DazzlePayload p) {
		dazzle = Math.max(dazzle, Mth.clamp(p.strength(), 0.0F, 1.0F) * ComfortConfig.flashScale());
	}

	static float dazzleAmount(float partial) {
		return Mth.lerp(partial, dazzleO, dazzle);
	}

	static float screenFlash(float partial) {
		return Mth.lerp(partial, flashO, flash);
	}

	public static void event(DialNet.FxPayload p) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		DialType dial = p.dial() >= 0 ? DialType.byOrdinal(p.dial()) : null;
		Vec3 at = new Vec3(p.x(), p.y(), p.z());
		Vec3 dir = new Vec3(p.dx(), p.dy(), p.dz());
		dir = dir.lengthSqr() > 1.0E-6 ? dir.normalize() : new Vec3(0, 1, 0);
		double now = level.getGameTime();
		Fx f = new Fx(p.kind(), dial, at, dir, p.power(), now, life(p.kind()), p.entity(), RNG.nextInt());
		Player self = mc.player;
		double dist = self == null ? 999 : self.position().distanceTo(at);
		boolean mine = self != null && p.entity() == self.getId();
		switch (p.kind()) {
			case DialNet.FX_ABSORB -> burst(level, at, ParticleTypes.ELECTRIC_SPARK, 6, 0.25, 0.05);
			case DialNet.FX_IMPACT -> {
				for (int i = 0; i < 14; i++) {
					double d = 0.6 + RNG.nextDouble() * DialRules.IMPACT_RANGE;
					Vec3 q = at.add(dir.scale(d)).add(jitter(0.25 + d * 0.2));
					level.addParticle(ParticleTypes.POOF, q.x, q.y, q.z, dir.x * 0.25, dir.y * 0.25 + 0.02, dir.z * 0.25);
				}
				dust(level, at.add(dir.scale(2.5)), 10, 1.4);
				if (dist < 8) {
					CameraShake.shake(1.4F * p.power() + 0.4F, 6);
				}
			}
			case DialNet.FX_REJECT_CHARGE -> burst(level, at, ParticleTypes.CRIT, 6, 0.2, 0.02);
			case DialNet.FX_REJECT_BLAST -> {
				Vec3 front = at.add(dir.scale(2.0));
				f.ground = ground(level, front);
				Vec3 g = f.ground != null ? f.ground : front;
				f.debris = debris(level, g, dir, 10 + Math.round(8 * p.power()));
				dust(level, g.add(0, 0.2, 0), 26, 2.6);
				for (int i = 0; i < 20; i++) {
					Vec3 v = dir.scale(0.6 + RNG.nextDouble() * 0.8).add(jitter(0.5));
					level.addParticle(ParticleTypes.POOF, at.x, at.y, at.z, v.x, v.y, v.z);
				}
				if (dist < 16) {
					CameraShake.shake((float) (5.0 * (1.0 - dist / 16.0)) * (0.5F + p.power() * 0.5F) + 0.6F, 14);
					flash = Math.max(flash, (float) (0.55 * (1.0 - dist / 16.0)) * ComfortConfig.flashScale());
				}
			}
			case DialNet.FX_REJECT_RECOIL -> {
				if (mine) {
					CameraShake.shake(2.5F + 3.0F * p.power(), 10);
				}
				burst(level, at, ParticleTypes.CRIT, 10, 0.4, 0.15);
			}
			case DialNet.FX_AXE -> burst(level, at.add(dir.scale(0.6)), ParticleTypes.SWEEP_ATTACK, 1, 0.0, 0.0);
			case DialNet.FX_AXE_HIT -> {
				burst(level, at, ParticleTypes.CRIT, 12, 0.2, 0.35);
				burst(level, at, ParticleTypes.ELECTRIC_SPARK, 6, 0.2, 0.2);
			}
			case DialNet.FX_FLAME_START -> burst(level, at, ParticleTypes.FLAME, 8, 0.15, 0.08);
			case DialNet.FX_FLAME_DRAW -> {
				for (int i = 0; i < 12; i++) {
					Vec3 q = at.add(jitter(0.3));
					Vec3 v = dir.scale(0.08 + RNG.nextDouble() * 0.06);
					level.addParticle(ParticleTypes.FLAME, q.x, q.y, q.z, v.x, v.y, v.z);
				}
			}
			case DialNet.FX_FLASH -> {
				if (self != null && dist < DialRules.FLASH_RADIUS + 6) {
					Vec3 look = self.getViewVector(1.0F);
					Vec3 to = at.subtract(self.getEyePosition()).normalize();
					float facing = (float) Math.max(0.0, look.dot(to));
					flash = Math.max(flash, 0.45F * facing * ComfortConfig.flashScale());
				}
				burst(level, at, ParticleTypes.END_ROD, 10, 0.2, 0.18);
			}
			case DialNet.FX_BREATH_GUST, DialNet.FX_BREATH_PROPEL -> {
				for (int i = 0; i < 16; i++) {
					Vec3 v = dir.scale(0.35 + RNG.nextDouble() * 0.4).add(jitter(0.12));
					Vec3 q = at.add(jitter(0.25));
					level.addParticle(ParticleTypes.CLOUD, q.x, q.y, q.z, v.x, v.y, v.z);
				}
			}
			case DialNet.FX_JET_START -> {
				burst(level, at, ParticleTypes.CLOUD, 10, 0.3, 0.12);
				if (mine) {
					CameraShake.shake(0.8F, 5);
				}
			}
			case DialNet.FX_JET_END -> burst(level, at, ParticleTypes.CLOUD, 6, 0.3, 0.06);
			case DialNet.FX_MILKY -> {
				for (int i = 0; i < 10; i++) {
					Vec3 q = at.add(dir.scale(RNG.nextDouble() * 1.5)).add(jitter(0.15));
					Vec3 v = dir.scale(0.25);
					level.addParticle(ParticleTypes.CLOUD, q.x, q.y, q.z, v.x, v.y, v.z);
				}
			}
			case DialNet.FX_HEAT_COOK -> {
				burst(level, at, ParticleTypes.WHITE_SMOKE, 8, 0.2, 0.04);
				burst(level, at, ParticleTypes.SMALL_FLAME, 4, 0.15, 0.02);
			}
			case DialNet.FX_HEAT_AURA -> burst(level, at.add(0, 0.2, 0), ParticleTypes.SMALL_FLAME, 12, 1.2, 0.02);
			case DialNet.FX_TONE_NOTE -> level.addParticle(ParticleTypes.NOTE, at.x, at.y + 0.25, at.z, RNG.nextFloat(), 0, 0);
			case DialNet.FX_VISION -> {
				if (mine) {
					flash = Math.max(flash, 0.25F * ComfortConfig.flashScale());
				}
			}
			case DialNet.FX_EMPTY -> burst(level, at, ParticleTypes.SMOKE, 6, 0.08, 0.02);
			case DialNet.FX_GRIND -> burst(level, at, ParticleTypes.ELECTRIC_SPARK, 10, 0.25, 0.2);
			case DialNet.FX_LAMP -> burst(level, at, ParticleTypes.END_ROD, 3, 0.1, 0.02);
			default -> {
			}
		}
		if (f.life > 0) {
			EFFECTS.add(f);
		}
	}

	private static float life(int kind) {
		return switch (kind) {
			case DialNet.FX_ABSORB -> 10;
			case DialNet.FX_IMPACT -> 14;
			case DialNet.FX_REJECT_CHARGE -> DialRules.REJECT_HIT;
			case DialNet.FX_REJECT_BLAST -> 100;
			case DialNet.FX_REJECT_RECOIL -> 12;
			case DialNet.FX_AXE -> 7;
			case DialNet.FX_AXE_HIT -> 8;
			case DialNet.FX_FLAME_START -> 6;
			case DialNet.FX_FLAME_DRAW -> 12;
			case DialNet.FX_FLASH -> 10;
			case DialNet.FX_BREATH_GUST, DialNet.FX_BREATH_PROPEL -> 12;
			case DialNet.FX_JET_START, DialNet.FX_JET_END -> 8;
			case DialNet.FX_MILKY -> 16;
			case DialNet.FX_HEAT_COOK -> 14;
			case DialNet.FX_HEAT_AURA -> DialRules.HEAT_AURA_TICKS;
			case DialNet.FX_VISION -> 5;
			case DialNet.FX_LAMP -> 8;
			default -> 0;
		};
	}

	private static Vec3 jitter(double r) {
		return new Vec3((RNG.nextDouble() - 0.5) * 2 * r, (RNG.nextDouble() - 0.5) * 2 * r, (RNG.nextDouble() - 0.5) * 2 * r);
	}

	private static void burst(ClientLevel level, Vec3 at, ParticleOptions type, int n, double spread, double speed) {
		for (int i = 0; i < n; i++) {
			Vec3 q = at.add(jitter(spread));
			Vec3 v = jitter(speed);
			level.addParticle(type, q.x, q.y, q.z, v.x, v.y, v.z);
		}
	}

	/** Poussière du sol (vraie texture du bloc) autour d'un point. */
	private static void dust(ClientLevel level, Vec3 at, int n, double r) {
		Vec3 g = ground(level, at);
		if (g == null) {
			return;
		}
		BlockState st = level.getBlockState(BlockPos.containing(g.x, g.y - 0.5, g.z));
		if (st.isAir()) {
			return;
		}
		BlockParticleOption opt = new BlockParticleOption(ParticleTypes.BLOCK, st);
		for (int i = 0; i < n; i++) {
			double a = RNG.nextDouble() * Mth.TWO_PI, d = RNG.nextDouble() * r;
			level.addParticle(opt, g.x + Math.cos(a) * d, g.y + 0.1, g.z + Math.sin(a) * d, Math.cos(a) * 0.15, 0.2 + RNG.nextDouble() * 0.2,
					Math.sin(a) * 0.15);
		}
	}

	/** Dessus du premier bloc solide sous le point (6 blocs au plus). */
	private static Vec3 ground(ClientLevel level, Vec3 at) {
		BlockPos.MutableBlockPos bp = BlockPos.containing(at).mutable();
		for (int i = 0; i < 7; i++) {
			BlockState st = level.getBlockState(bp);
			var shape = st.getCollisionShape(level, bp);
			if (!shape.isEmpty()) {
				return new Vec3(at.x, bp.getY() + shape.max(Direction.Axis.Y), at.z);
			}
			bp.move(0, -1, 0);
		}
		return null;
	}

	/** Fragments cubiques arrachés au sol (vraie texture), projetés dans le sens du coup. Purement visuels. */
	private static List<Debris> debris(ClientLevel level, Vec3 at, Vec3 dir, int n) {
		List<Debris> out = new ArrayList<>();
		BlockState st = level.getBlockState(BlockPos.containing(at.x, at.y - 0.5, at.z));
		if (st.isAir()) {
			st = Blocks.STONE.defaultBlockState();
		}
		TextureAtlasSprite sprite = GuraMesh.sprite(st);
		for (int i = 0; i < n; i++) {
			Vec3 v = dir.scale(0.25 + RNG.nextDouble() * 0.35).add((RNG.nextDouble() - 0.5) * 0.5, 0.3 + RNG.nextDouble() * 0.35,
					(RNG.nextDouble() - 0.5) * 0.5);
			out.add(new Debris(at.add(jitter(0.6)).add(0, 0.15, 0), v,
					new Vector3f(RNG.nextFloat() - 0.5F, RNG.nextFloat() - 0.5F, RNG.nextFloat() - 0.5F).mul(0.8F),
					0.06F + RNG.nextFloat() * 0.1F, sprite));
		}
		return out;
	}

	// ------------------------------------------------------------------ tick

	public static void tick(Minecraft mc) {
		dazzleO = dazzle;
		flashO = flash;
		dazzle = Math.max(0.0F, dazzle - 0.034F);   // ~1,5 s
		flash = Math.max(0.0F, flash * 0.72F - 0.01F);
		ClientLevel level = mc.level;
		if (level == null) {
			EFFECTS.clear();
			TRAILS.clear();
			return;
		}
		double now = level.getGameTime();
		EFFECTS.removeIf(f -> now - f.born > f.life + 1 || now < f.born - 40);
		Vec3 cam = mc.gameRenderer.mainCamera().position();
		for (Player p : level.players()) {
			DialGear.Action a = DialGear.action(p);
			if (a == null || a.dialAnim() == null || p.position().distanceToSqr(cam) > VIEW * VIEW) {
				TRAILS.remove(p.getId());
				continue;
			}
			DialAnim anim = a.dialAnim();
			if (anim == DialAnim.JET_DASH) {
				ArrayDeque<Vec3> trail = TRAILS.computeIfAbsent(p.getId(), k -> new ArrayDeque<>());
				trail.addFirst(p.position());
				while (trail.size() > 8) {
					trail.removeLast();
				}
				Vec3 q = p.position().add(0, 0.9, 0);
				level.addParticle(ParticleTypes.CLOUD, q.x, q.y, q.z, 0, 0, 0);
			} else {
				TRAILS.remove(p.getId());
			}
			if (anim == DialAnim.FLAME_CHANNEL && RNG.nextInt(2) == 0) {
				Vec3 from = DialPose.hand(p, a.dialSource(), 1.0F);
				Vec3 look = p.getViewVector(1.0F);
				// vu par le lanceur lui-même : pas de grosses flammes collées à la caméra
				double dmin = p == mc.player && mc.options.getCameraType().isFirstPerson() ? 2.2 : 1.0;
				double d = dmin + RNG.nextDouble() * (DialRules.FLAME_RANGE - dmin);
				Vec3 q = from.add(look.scale(d)).add(jitter(0.12 + d * 0.12));
				level.addParticle(RNG.nextInt(3) == 0 ? ParticleTypes.LARGE_SMOKE : ParticleTypes.FLAME, q.x, q.y, q.z, look.x * 0.1, 0.03, look.z * 0.1);
			}
		}
	}

	// ------------------------------------------------------------------ rendu

	private record Ctx(PoseStack ps, SubmitNodeCollector col, Vec3 cam, Quaternionf camRot, float partial, double now) {
		Vector3f rel(Vec3 w) {
			return new Vector3f((float) (w.x - cam.x), (float) (w.y - cam.y), (float) (w.z - cam.z));
		}

		void draw(RenderType type, java.util.function.BiConsumer<PoseStack.Pose, VertexConsumer> f) {
			col.submitCustomGeometry(ps, type, f::accept);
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
		Ctx c = new Ctx(ctx.poseStack(), ctx.submitNodeCollector(), ls.cameraRenderState.pos, mc.gameRenderer.mainCamera().rotation(),
				partial, ls.gameTime + partial);
		for (Player p : level.players()) {
			if (p.position().distanceToSqr(c.cam) > VIEW * VIEW) {
				continue;
			}
			DialGear.Action a = DialGear.action(p);
			if (a != null && a.dialAnim() != null) {
				continuous(c, p, a);
			}
		}
		for (Fx f : EFFECTS) {
			float age = (float) (c.now - f.born);
			if (age < 0 || age > f.life || f.at.distanceToSqr(c.cam) > VIEW * VIEW) {
				continue;
			}
			switch (f.kind) {
				case DialNet.FX_ABSORB -> absorbFx(c, f, age);
				case DialNet.FX_IMPACT -> impactFx(c, f, age);
				case DialNet.FX_REJECT_CHARGE -> rejectChargeFx(c, f, age);
				case DialNet.FX_REJECT_BLAST -> rejectBlastFx(c, f, age);
				case DialNet.FX_REJECT_RECOIL -> recoilFx(c, f, age);
				case DialNet.FX_AXE -> axeFx(c, f, age);
				case DialNet.FX_AXE_HIT -> ringFx(c, f.at, f.dir, age / f.life, 0.1F, 0.9F, 0xD8F0FF, 0.9F * (1 - age / f.life));
				case DialNet.FX_FLAME_START -> ringFx(c, f.at, f.dir, age / f.life, 0.1F, 0.8F, 0xFF9A3C, 0.8F * (1 - age / f.life));
				case DialNet.FX_FLAME_DRAW -> flameDrawFx(c, f, age);
				case DialNet.FX_FLASH -> flashFx(c, f, age);
				case DialNet.FX_BREATH_GUST, DialNet.FX_BREATH_PROPEL -> windFx(c, f, age);
				case DialNet.FX_JET_START, DialNet.FX_JET_END -> ringFx(c, f.at, f.dir, age / f.life, 0.3F, 1.6F, 0xBFF6FF, 0.85F * (1 - age / f.life));
				case DialNet.FX_MILKY -> milkyFx(c, f, age);
				case DialNet.FX_HEAT_COOK -> glowFx(c, f.at, 0.6F + age * 0.04F, 0xFFA050, 0.6F * (1 - age / f.life));
				case DialNet.FX_HEAT_AURA -> heatAuraFx(c, f, age, level);
				case DialNet.FX_VISION -> {
					if (!VisionCapture.capturing()) {
						glowFx(c, f.at, 0.5F + age * 0.25F, 0xFFFFFF, 0.9F * (1 - age / f.life));
					}
				}
				case DialNet.FX_LAMP -> glowFx(c, f.at, 0.4F + f.power * 0.5F, 0xFFD27A, 0.7F * (1 - age / f.life));
				default -> {
				}
			}
		}
	}

	private static int argb(float a, int rgb) {
		return GuraMesh.argb(Mth.clamp(a, 0.0F, 1.0F), rgb);
	}

	private static Vector3f v(Vec3 w) {
		return new Vector3f((float) w.x, (float) w.y, (float) w.z);
	}

	// ---- continus (action en cours)

	private static void continuous(Ctx c, Player p, DialGear.Action a) {
		Minecraft mc = Minecraft.getInstance();
		boolean self = p == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson();
		float t = (float) Math.max(0.0, c.now - a.start());
		DialType type = a.dialType();
		DialSource src = a.dialSource();
		Vec3 hand = DialPose.hand(p, src, c.partial);
		Vec3 look = p.getViewVector(c.partial);
		switch (a.dialAnim()) {
			case FLAME_CHANNEL -> flameCone(c, p, hand, look, t, self);
			case ABSORB, IMPACT_BLOCK -> {
				// coquille ouverte : l'air ondule devant l'ouverture
				float pulse = 0.5F + 0.5F * Mth.sin(t * 0.9F);
				int col = type != null ? type.glow : 0xBFE6FF;
				Vec3 at = hand.add(look.scale(self ? 0.35 : 0.2));
				ringFx(c, at, look, (t % 6) / 6.0F, 0.12F, 0.55F, col, 0.35F + 0.15F * pulse);
				glowFx(c, at, 0.25F + 0.05F * pulse, col, 0.25F);
			}
			case REJECT_RELEASE -> {
				if (t < DialRules.REJECT_HIT) {
					float k = t / DialRules.REJECT_HIT;
					Vec3 at = hand.add(look.scale(0.15));
					glowFx(c, at, 0.25F + 0.45F * k, 0xFF4A32, 0.35F + 0.5F * k);
					glowFx(c, at, 0.12F + 0.2F * k, 0xFFFFFF, 0.4F + 0.5F * k);
				}
			}
			case JET_DASH -> jetTrail(c, p, self);
			case MILKY_RELEASE -> {
				if (t >= 2 && t <= DialRules.MILKY_RELEASE - 1) {
					Vec3 at = hand.add(look.scale(0.3));
					for (int i = 0; i < 5; i++) {
						float k = (t * 0.7F + i * 0.2F) % 1.0F;
						Vec3 q = at.add(look.scale(k * 2.2)).add(0, -k * 0.6, 0);
						puff(c, q, 0.18F + k * 0.3F, 0xF4FAFF, 0.75F * (1 - k), i + (int) t);
					}
				}
			}
			default -> {
				// la coquille s'ouvre : petite lueur de la couleur du Dial pendant le geste
				if (type != null && t < 8) {
					glowFx(c, hand.add(look.scale(0.12)), 0.18F, type.glow, 0.45F * (1 - t / 8.0F));
				}
			}
		}
	}

	/** Jet du Flame Dial : langues de feu en cône depuis l'ouverture, qui suivent la main et le regard. */
	private static void flameCone(Ctx c, Player p, Vec3 hand, Vec3 look, float t, boolean self) {
		float grow = Mth.clamp(t / 4.0F, 0.0F, 1.0F);
		float len = (float) DialRules.FLAME_RANGE * grow;
		Vec3 base = hand.add(look.scale(self ? 0.45 : 0.18));
		Vector3f b = c.rel(base);
		Vector3f d = v(look);
		float time = (float) c.now;
		int seed = p.getId() * 131;
		c.draw(FlameMesh.type(FlameMesh.FLAME), (pose, vc) -> {
			for (int i = 0; i < 7; i++) {
				float h1 = FlameMesh.hash(seed + i * 17), h2 = FlameMesh.hash(seed + i * 29 + 3);
				Vector3f dir = new Vector3f(d).add((h1 - 0.5F) * 0.28F, (h2 - 0.5F) * 0.22F + 0.03F, (FlameMesh.hash(seed + i * 41) - 0.5F) * 0.28F).normalize();
				float l = len * (0.65F + 0.35F * FlameMesh.hash(seed + i * 53 + (int) (time * 0.5F)));
				FlameMesh.tongue(vc, pose, b, dir, l, 0.55F + 0.35F * h2, time * 1.6F + i * 3.1F, h1 * 10.0F, 0.18F,
						argb(0.85F, i % 3 == 0 ? 0xFFD27A : 0xFF8A2A), 8);
			}
			FlameMesh.tongue(vc, pose, b, d, len * 0.55F, 0.32F, time * 2.0F, 3.3F, 0.08F, argb(0.95F, 0xFFF2B0), 6);
		});
		glowFx(c, base, 0.35F, 0xFFA040, 0.8F);
	}

	/** Élan du Jet Dial : traînée, anneaux d'air, images rémanentes (silhouettes teintées). */
	private static void jetTrail(Ctx c, Player p, boolean self) {
		ArrayDeque<Vec3> trail = TRAILS.get(p.getId());
		Vec3 now = p.getPosition(c.partial).add(0, 0.9, 0);
		if (trail == null || trail.size() < 2) {
			return;
		}
		List<Vec3> pts = new ArrayList<>();
		pts.add(now);
		for (Vec3 q : trail) {
			pts.add(q.add(0, 0.9, 0));
		}
		c.draw(GuraMesh.glowType(GLOW), (pose, vc) -> {
			for (int i = 0; i + 1 < pts.size(); i++) {
				Vector3f p0 = c.rel(pts.get(i)), p1 = c.rel(pts.get(i + 1));
				float k0 = 1.0F - (float) i / pts.size(), k1 = 1.0F - (float) (i + 1) / pts.size();
				GuraMesh.beam(vc, pose, p0, p1, 0.5F * k0, 0.5F * k1, argb(0.5F * k0, 0xBFF6FF), argb(0.5F * k1, 0xBFF6FF));
			}
		});
		// anneaux d'air laissés derrière, un tous les 2 ticks
		Vec3 motion = now.subtract(pts.get(Math.min(2, pts.size() - 1)));
		if (motion.lengthSqr() > 1.0E-4) {
			Vec3 dir = motion.normalize();
			for (int i = 2; i < pts.size(); i += 2) {
				float k = (float) i / pts.size();
				ringFx(c, pts.get(i), dir, k, 0.3F, 0.7F + k * 0.6F, 0xE6FCFF, 0.55F * (1 - k));
			}
		}
		if (!self && p instanceof AbstractClientPlayer acp) {
			Identifier skin = acp.getSkin().body().texturePath();
			float yaw = Mth.rotLerp(c.partial, p.yBodyRotO, p.yBodyRot);
			int n = 0;
			for (Vec3 q : trail) {
				n++;
				if (n % 2 != 0 || n > 6) {
					continue;
				}
				ghost(c, skin, q, yaw, 0.42F * (1.0F - n / 7.0F));
			}
		}
	}

	// ---- ponctuels

	private static void absorbFx(Ctx c, Fx f, float age) {
		float k = age / f.life;
		int col = f.dial != null ? f.dial.glow : 0xBFE6FF;
		// l'énergie est aspirée : anneaux qui se resserrent vers l'ouverture
		ringFx(c, f.at, f.dir, 1.0F - k, 0.08F, 0.9F, col, (0.4F + 0.5F * f.power) * (1 - k));
		glowFx(c, f.at, 0.3F + 0.25F * f.power, col, 0.7F * (1 - k));
	}

	/** Impact Dial : onde de pression (anneaux d'air déformés qui avancent), lignes de vitesse, air comprimé. */
	private static void impactFx(Ctx c, Fx f, float age) {
		float k = age / f.life;
		float range = (float) DialRules.IMPACT_RANGE;
		Vector3f dir = v(f.dir);
		c.draw(GuraMesh.glowType(RING), (pose, vc) -> {
			for (int i = 0; i < 3; i++) {
				float kk = Mth.clamp(k * 1.4F - i * 0.18F, 0.0F, 1.0F);
				if (kk <= 0.0F || kk >= 1.0F) {
					continue;
				}
				Vector3f cen = c.rel(f.at.add(f.dir.scale(0.3 + kk * range)));
				float r = 0.35F + kk * (1.1F + 0.5F * i) * (0.6F + 0.6F * f.power);
				GuraMesh.ring(vc, pose, cen, dir, r * 0.55F, r, argb(0.75F * (1 - kk), i == 0 ? 0xF4FBFF : 0xCFE8FF), 28, kk * 3.0F, 0.12F, (float) c.now);
			}
		});
		c.draw(GuraMesh.glowType(GLOW), (pose, vc) -> {
			Vector3f a = new Vector3f(), b = new Vector3f();
			GuraMesh.basis(dir, a, b);
			for (int i = 0; i < 12; i++) {
				float ang = i * Mth.TWO_PI / 12 + f.seed * 0.01F;
				float h = FlameMesh.hash(f.seed + i * 13);
				Vector3f off = new Vector3f(a).mul(Mth.cos(ang)).add(new Vector3f(b).mul(Mth.sin(ang))).mul(0.25F + h * 0.6F);
				float s0 = Mth.clamp(k * 1.6F - h * 0.3F, 0.0F, 1.0F);
				Vector3f p0 = c.rel(f.at).add(new Vector3f(dir).mul(0.4F + s0 * range * 0.8F)).add(new Vector3f(off).mul(1 + s0));
				Vector3f p1 = new Vector3f(p0).add(new Vector3f(dir).mul(0.9F + h * 0.7F));
				GuraMesh.beam(vc, pose, p0, p1, 0.035F, 0.0F, argb(0.7F * (1 - k), 0xFFFFFF), argb(0.0F, 0xFFFFFF));
			}
		});
		if (k < 0.5F) {
			c.draw(GuraMesh.glowType(GuraMesh.SPHERE), (pose, vc) -> GuraMesh.sphere(vc, pose, c.rel(f.at.add(f.dir.scale(0.6 + k * 2))),
					0.4F + k * 1.6F, argb(0.35F * (1 - k * 2), 0xE6F4FF), 16, 8, k, k * 0.5F, 0.08F, (float) c.now));
		}
	}

	private static void rejectChargeFx(Ctx c, Fx f, float age) {
		float k = age / f.life;
		Vector3f cen = c.rel(f.at);
		c.draw(GuraMesh.glowType(GLOW), (pose, vc) -> {
			for (int i = 0; i < 14; i++) {
				float h1 = FlameMesh.hash(f.seed + i * 7), h2 = FlameMesh.hash(f.seed + i * 11 + 1), h3 = FlameMesh.hash(f.seed + i * 19 + 2);
				float ph = (k * 2.2F + h1) % 1.0F;
				Vector3f d = new Vector3f(h1 - 0.5F, h2 - 0.5F, h3 - 0.5F).normalize();
				Vector3f p0 = new Vector3f(d).mul(1.6F * (1 - ph) + 0.15F).add(cen);
				Vector3f p1 = new Vector3f(d).mul(1.6F * (1 - ph) + 0.55F).add(cen);
				GuraMesh.beam(vc, pose, p0, p1, 0.03F, 0.01F, argb(0.8F * ph, i % 3 == 0 ? 0xFFFFFF : 0xFF4A32), argb(0.0F, 0xFF4A32));
			}
		});
	}

	/**
	 * Reject Dial : éclair blanc, onde de choc rouge et blanche, dôme, lignes radiales, fragments cubiques du sol et
	 * fissures temporaires (s'effacent puis disparaissent ; aucun bloc n'est touché).
	 */
	private static void rejectBlastFx(Ctx c, Fx f, float age) {
		float k = Mth.clamp(age / 24.0F, 0.0F, 1.0F);
		float pw = 0.6F + 0.4F * f.power;
		Vector3f dir = v(f.dir);
		Vec3 front = f.at.add(f.dir.scale(1.6));
		float flashScale = ComfortConfig.flashScale();
		if (age < 6) {
			float fk = age / 6.0F;
			glowFx(c, f.at.add(f.dir.scale(0.4)), (1.2F + 3.0F * fk) * pw, 0xFFFFFF, (1 - fk) * flashScale);
			glowFx(c, f.at.add(f.dir.scale(0.4)), (0.8F + 2.0F * fk) * pw, 0xFF5A3C, (1 - fk) * 0.8F);
		}
		if (age < 24) {
			c.draw(GuraMesh.glowType(RING), (pose, vc) -> {
				for (int i = 0; i < 3; i++) {
					float kk = Mth.clamp(k * 1.3F - i * 0.15F, 0.0F, 1.0F);
					if (kk <= 0 || kk >= 1) {
						continue;
					}
					Vector3f cen = c.rel(f.at.add(f.dir.scale(0.5 + kk * DialRules.REJECT_RANGE)));
					float r = (0.5F + kk * 3.2F) * pw;
					GuraMesh.ring(vc, pose, cen, dir, r * 0.7F, r, argb(0.9F * (1 - kk), i == 1 ? 0xFFFFFF : 0xFF3A28), 36, kk * 2, 0.08F, (float) c.now);
				}
				if (f.ground != null) {
					float r = (0.6F + k * 4.5F) * pw;
					GuraMesh.ring(vc, pose, c.rel(f.ground.add(0, 0.05, 0)), new Vector3f(0, 1, 0), r * 0.8F, r, argb(0.7F * (1 - k), 0xFFD8D0), 40, 0, 0.05F,
							(float) c.now);
				}
			});
			c.draw(GuraMesh.glowType(GuraMesh.SPHERE), (pose, vc) -> GuraMesh.sphere(vc, pose, c.rel(front), (0.6F + k * 2.6F) * pw,
					argb(0.45F * (1 - k), 0xFFB0A0), 20, 10, k * 2, k, 0.06F, (float) c.now));
			c.draw(GuraMesh.glowType(GLOW), (pose, vc) -> {
				for (int i = 0; i < 18; i++) {
					float h1 = FlameMesh.hash(f.seed + i * 5), h2 = FlameMesh.hash(f.seed + i * 9 + 4), h3 = FlameMesh.hash(f.seed + i * 23 + 8);
					Vector3f d = new Vector3f(dir).mul(1.2F).add(h1 - 0.5F, (h2 - 0.5F) * 0.8F, h3 - 0.5F).normalize();
					float s = 0.4F + k * 5.0F * pw;
					Vector3f p0 = c.rel(f.at).add(new Vector3f(d).mul(s));
					Vector3f p1 = c.rel(f.at).add(new Vector3f(d).mul(s + 1.4F));
					GuraMesh.beam(vc, pose, p0, p1, 0.06F, 0.0F, argb(0.85F * (1 - k), i % 2 == 0 ? 0xFFFFFF : 0xFF5A40), argb(0.0F, 0xFFFFFF));
				}
			});
		}
		if (f.debris != null && age < 30) {
			float tt = age;
			c.draw(GuraMesh.blockType(), (pose, vc) -> {
				for (Debris d : f.debris) {
					Vec3 pos = d.from.add(d.vel.scale(tt)).add(0, -0.04 * tt * tt, 0);
					if (f.ground != null && pos.y < f.ground.y + d.size) {
						pos = new Vec3(pos.x, f.ground.y + d.size, pos.z);
					}
					Quaternionf rot = new Quaternionf().rotateXYZ(d.spin.x * tt, d.spin.y * tt, d.spin.z * tt);
					float shrink = age > 24 ? 1 - (age - 24) / 6.0F : 1.0F;
					GuraMesh.blockCube(vc, pose, c.rel(pos), d.size * shrink, rot, d.sprite, -1, 0xF000F0);
				}
			});
		}
		if (f.ground != null) {
			float fade = age < 70 ? 1.0F : 1.0F - (age - 70) / 30.0F;
			float grow = Mth.clamp(age / 5.0F, 0.0F, 1.0F);
			Vector3f g = c.rel(f.ground.add(0, 0.02, 0));
			c.draw(RenderTypes.entityTranslucent(CRACK), (pose, vc) -> {
				for (int i = 0; i < 9; i++) {
					float ang = i * Mth.TWO_PI / 9 + FlameMesh.hash(f.seed + i) * 0.6F;
					float len = (1.2F + FlameMesh.hash(f.seed + i * 3) * 1.8F) * grow * pw;
					Vector3f d = new Vector3f(Mth.cos(ang), 0, Mth.sin(ang));
					Vector3f side = new Vector3f(-d.z, 0, d.x);
					Vector3f mid = new Vector3f(d).mul(len * 0.5F).add(new Vector3f(side).mul((FlameMesh.hash(f.seed + i * 7) - 0.5F) * 0.4F)).add(g);
					GuraMesh.flatRibbon(vc, pose, g, mid, side, 0.22F, 0.14F, argb(0.95F * fade, 0x2A1A14), argb(0.9F * fade, 0x2A1A14));
					GuraMesh.flatRibbon(vc, pose, mid, new Vector3f(d).mul(len).add(g), side, 0.14F, 0.0F, argb(0.9F * fade, 0x2A1A14), argb(0.0F, 0x2A1A14));
				}
			});
		}
	}

	private static void recoilFx(Ctx c, Fx f, float age) {
		float k = age / f.life;
		ringFx(c, f.at, new Vec3(0, 1, 0), k, 0.6F, 1.8F, 0xFF4A32, 0.7F * (1 - k));
		ringFx(c, f.at, f.dir, k, 0.3F, 1.2F, 0xFFFFFF, 0.5F * (1 - k));
	}

	/** Axe Dial : éclair de la coupe au départ de la lame (arc de lumière). */
	private static void axeFx(Ctx c, Fx f, float age) {
		float k = age / f.life;
		Vector3f dir = v(f.dir);
		Vector3f side = new Vector3f(dir).cross(0, 1, 0);
		if (side.lengthSquared() < 1.0E-4F) {
			side.set(1, 0, 0);
		}
		side.normalize();
		Vector3f cen = c.rel(f.at.add(f.dir.scale(0.4 + k * 0.8)));
		c.draw(GuraMesh.glowType(GLOW), (pose, vc) -> {
			int seg = 12;
			for (int i = 0; i < seg; i++) {
				float a0 = -1.1F + 2.2F * i / seg, a1 = -1.1F + 2.2F * (i + 1) / seg;
				Vector3f p0 = new Vector3f(side).mul(Mth.sin(a0) * 1.1F).add(new Vector3f(dir).mul(Mth.cos(a0) * 0.6F - 0.3F)).add(cen);
				Vector3f p1 = new Vector3f(side).mul(Mth.sin(a1) * 1.1F).add(new Vector3f(dir).mul(Mth.cos(a1) * 0.6F - 0.3F)).add(cen);
				float w = 0.16F * Mth.cos((a0 + a1) * 0.5F);
				GuraMesh.beam(vc, pose, p0, p1, w, w, argb(0.9F * (1 - k), 0xEAF8FF), argb(0.9F * (1 - k), 0xEAF8FF));
			}
		});
	}

	private static void flameDrawFx(Ctx c, Fx f, float age) {
		float k = age / f.life;
		Vector3f from = c.rel(f.at);
		Vector3f to = c.rel(f.at.add(f.dir));
		Vector3f d = new Vector3f(to).sub(from);
		float len = d.length();
		if (len < 0.01F) {
			return;
		}
		d.div(len);
		c.draw(FlameMesh.type(FlameMesh.FLAME), (pose, vc) -> {
			for (int i = 0; i < 4; i++) {
				float ph = (k + i * 0.25F) % 1.0F;
				Vector3f b = new Vector3f(d).mul(len * ph).add(from);
				FlameMesh.tongue(vc, pose, b, d, len * 0.35F, 0.35F, (float) c.now * 2 + i, i * 2.7F, 0.1F, argb(0.85F * (1 - ph * 0.6F), 0xFF8A2A), 6);
			}
		});
	}

	/** Flash Dial : halo éblouissant (atténué par le menu Confort) et anneau de lumière. */
	private static void flashFx(Ctx c, Fx f, float age) {
		float k = age / f.life;
		float s = ComfortConfig.flashScale();
		glowFx(c, f.at, 0.8F + 5.0F * k, 0xFFF8E0, (1 - k) * 0.9F * s + 0.1F * (1 - k));
		glowFx(c, f.at, 0.4F + 1.5F * k, 0xFFFFFF, (1 - k) * s);
		ringFx(c, f.at, f.dir, k, 0.5F, (float) DialRules.FLASH_RADIUS, 0xFFF4C8, 0.5F * (1 - k));
		// éclat : rayons blancs (non émissifs, donc visibles aussi en plein jour) pendant le premier tiers
		if (k < 0.35F) {
			float a = (1 - k / 0.35F) * s;
			c.draw(RenderTypes.entityTranslucent(GLOW), (pose, vc) -> {
				Vector3f o = c.rel(f.at);
				for (int i = 0; i < 14; i++) {
					float h1 = FlameMesh.hash(f.seed + i * 7), h2 = FlameMesh.hash(f.seed + i * 11 + 3);
					float th = h1 * Mth.TWO_PI, z = h2 * 2 - 1, r = Mth.sqrt(Math.max(0.0F, 1 - z * z));
					Vector3f d = new Vector3f(r * Mth.cos(th), z, r * Mth.sin(th));
					float len = 0.9F + 4.0F * k + h1 * 0.9F;
					GuraMesh.beam(vc, pose, o, new Vector3f(o).add(d.mul(len)), 0.14F, 0.0F, GuraMesh.argb(0.95F * a, 0xFFFFFF), GuraMesh.argb(0.0F, 0xFFF4C8));
				}
			});
		}
	}

	/** Breath Dial : traits de vent qui filent dans le sens du souffle, anneau d'air. */
	private static void windFx(Ctx c, Fx f, float age) {
		float k = age / f.life;
		Vector3f dir = v(f.dir);
		Vector3f a = new Vector3f(), b = new Vector3f();
		GuraMesh.basis(dir, a, b);
		c.draw(GuraMesh.glowType(GLOW), (pose, vc) -> {
			for (int i = 0; i < 14; i++) {
				float h1 = FlameMesh.hash(f.seed + i * 3), h2 = FlameMesh.hash(f.seed + i * 5 + 1);
				float ang = h1 * Mth.TWO_PI;
				float spread = h2 * 0.55F;
				Vector3f d = new Vector3f(dir).add(new Vector3f(a).mul(Mth.cos(ang) * spread)).add(new Vector3f(b).mul(Mth.sin(ang) * spread)).normalize();
				float s = 0.3F + (k * 1.3F + h2 * 0.2F) * (float) DialRules.BREATH_RANGE;
				Vector3f p0 = c.rel(f.at).add(new Vector3f(d).mul(s));
				Vector3f p1 = c.rel(f.at).add(new Vector3f(d).mul(s + 0.9F + h1 * 0.6F));
				GuraMesh.beam(vc, pose, p0, p1, 0.0F, 0.05F, argb(0.0F, 0xFFFFFF), argb(0.6F * (1 - k), 0xF0FAFF));
			}
		});
		ringFx(c, f.at.add(f.dir.scale(0.3 + k * 2.5)), f.dir, k, 0.4F, 1.4F, 0xF0FAFF, 0.45F * (1 - k));
	}

	private static void milkyFx(Ctx c, Fx f, float age) {
		float k = age / f.life;
		for (int i = 0; i < 6; i++) {
			float ph = Mth.clamp(k * 1.4F - i * 0.08F, 0.0F, 1.0F);
			Vec3 q = f.at.add(f.dir.scale(ph * DialRules.MILKY_LENGTH));
			puff(c, q, 0.35F + ph * 0.4F, 0xF6FBFF, 0.6F * (1 - k), f.seed + i);
		}
	}

	private static void heatAuraFx(Ctx c, Fx f, float age, ClientLevel level) {
		Entity e = level.getEntity(f.entity);
		Vec3 at = e != null ? e.getPosition(c.partial).add(0, 0.08, 0) : f.at;
		float fade = Mth.clamp((f.life - age) / 20.0F, 0.0F, 1.0F) * Mth.clamp(age / 6.0F, 0.0F, 1.0F);
		float pulse = 0.5F + 0.5F * Mth.sin((float) c.now * 0.25F);
		ringFx(c, at, new Vec3(0, 1, 0), 1.0F, 2.6F, 3.0F, 0xFFA050, (0.25F + 0.15F * pulse) * fade);
		glowFx(c, at.add(0, 0.6, 0), 1.2F, 0xFF8A3C, 0.12F * fade);
	}

	// ---- formes

	/** Anneau qui s'agrandit (k : 0..1) entre r0 et r1. */
	private static void ringFx(Ctx c, Vec3 at, Vec3 axis, float k, float r0, float r1, int rgb, float alpha) {
		if (alpha <= 0.01F) {
			return;
		}
		float r = Mth.lerp(k, r0, r1);
		Vector3f ax = v(axis.lengthSqr() < 1.0E-6 ? new Vec3(0, 1, 0) : axis.normalize());
		c.draw(GuraMesh.glowType(RING), (pose, vc) -> GuraMesh.ring(vc, pose, c.rel(at), ax, r * 0.72F, r, argb(alpha, rgb), 24, k, 0.05F, (float) c.now));
	}

	/** Halo face caméra. */
	private static void glowFx(Ctx c, Vec3 at, float size, int rgb, float alpha) {
		if (alpha <= 0.01F) {
			return;
		}
		c.draw(GuraMesh.glowType(HALO), (pose, vc) -> GuraMesh.billboard(vc, pose, c.rel(at), size, argb(alpha, rgb), c.camRot, 0.0F));
	}

	/** Bouffée de nuage (deux halos doux superposés, non lumineux). */
	private static void puff(Ctx c, Vec3 at, float size, int rgb, float alpha, int seed) {
		if (alpha <= 0.01F) {
			return;
		}
		float roll = FlameMesh.hash(seed) * Mth.TWO_PI;
		c.draw(RenderTypes.entityTranslucent(GLOW), (pose, vc) -> {
			GuraMesh.billboard(vc, pose, c.rel(at), size, argb(alpha, rgb), c.camRot, roll);
			GuraMesh.billboard(vc, pose, c.rel(at.add(0, size * 0.25, 0)), size * 0.7F, argb(alpha, 0xFFFFFF), c.camRot, roll + 1.0F);
		});
	}

	/** Silhouette rémanente (boîtes du joueur avec sa peau, teintées et transparentes), penchée comme pendant l'élan. */
	private static void ghost(Ctx c, Identifier skin, Vec3 pos, float bodyYaw, float alpha) {
		PoseStack ps = c.ps;
		ps.pushPose();
		Vector3f r = c.rel(pos);
		ps.translate(r.x, r.y, r.z);
		ps.rotate(new Quaternionf().rotationY((180.0F - bodyYaw) * Mth.DEG_TO_RAD));
		ps.scale(-0.9375F / 16.0F, -0.9375F / 16.0F, 0.9375F / 16.0F);
		ps.translate(0.0F, -24.0F, 0.0F);
		// élan : tout le corps penché en avant autour des pieds
		ps.translate(0, 24, 0);
		ps.rotate(new Quaternionf().rotationX(0.45F));
		ps.translate(0, -24, 0);
		int col = argb(alpha, 0xBFF0FF);
		c.col.submitCustomGeometry(ps, RenderTypes.entityTranslucent(skin), (pose, vc) -> {
			skinBox(vc, pose, -4, -8, -4, 8, 8, 8, 0, 0, col);
			skinBox(vc, pose, -4, 0, -2, 8, 12, 4, 16, 16, col);
			skinBox(vc, pose, -8, 0, -2, 4, 12, 4, 40, 16, col);
			skinBox(vc, pose, 4, 0, -2, 4, 12, 4, 32, 48, col);
			skinBox(vc, pose, -3.9F, 12, -2, 4, 12, 4, 0, 16, col);
			skinBox(vc, pose, -0.1F, 12, -2, 4, 12, 4, 16, 48, col);
		});
		ps.popPose();
	}

	/** Boîte texturée comme une partie du modèle de joueur (peau 64 × 64, disposition standard). */
	private static void skinBox(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z, float w, float h, float d, int u, int v, int col) {
		float x1 = x + w, y1 = y + h, z1 = z + d;
		float s = 1.0F / 64.0F;
		face(vc, pose, col, new float[][]{{x1, y, z}, {x, y, z}, {x, y1, z}, {x1, y1, z}}, (u + d) * s, (v + d) * s, (u + d + w) * s, (v + d + h) * s, 0, 0, -1);
		face(vc, pose, col, new float[][]{{x, y, z1}, {x1, y, z1}, {x1, y1, z1}, {x, y1, z1}}, (u + 2 * d + w) * s, (v + d) * s, (u + 2 * d + 2 * w) * s,
				(v + d + h) * s, 0, 0, 1);
		face(vc, pose, col, new float[][]{{x, y, z}, {x, y, z1}, {x, y1, z1}, {x, y1, z}}, u * s, (v + d) * s, (u + d) * s, (v + d + h) * s, -1, 0, 0);
		face(vc, pose, col, new float[][]{{x1, y, z1}, {x1, y, z}, {x1, y1, z}, {x1, y1, z1}}, (u + d + w) * s, (v + d) * s, (u + 2 * d + w) * s,
				(v + d + h) * s, 1, 0, 0);
		face(vc, pose, col, new float[][]{{x, y, z1}, {x1, y, z1}, {x1, y, z}, {x, y, z}}, (u + d) * s, v * s, (u + d + w) * s, (v + d) * s, 0, -1, 0);
		face(vc, pose, col, new float[][]{{x, y1, z}, {x1, y1, z}, {x1, y1, z1}, {x, y1, z1}}, (u + d + w) * s, v * s, (u + d + 2 * w) * s, (v + d) * s, 0, 1, 0);
	}

	private static void face(VertexConsumer vc, PoseStack.Pose pose, int col, float[][] p, float u0, float v0, float u1, float v1, float nx, float ny, float nz) {
		float[][] uv = {{u0, v0}, {u1, v0}, {u1, v1}, {u0, v1}};
		for (int i = 0; i < 4; i++) {
			GuraMesh.v(vc, pose, p[i][0], p[i][1], p[i][2], col, uv[i][0], uv[i][1], nx, ny, nz, GuraMesh.FULL_BRIGHT);
		}
	}
}
