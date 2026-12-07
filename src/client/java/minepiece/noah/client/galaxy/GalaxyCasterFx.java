package minepiece.noah.client.galaxy;

import static minepiece.noah.ability.galaxy.GalaxyTimeline.APEX;
import static minepiece.noah.ability.galaxy.GalaxyTimeline.CONCENTRATE;
import static minepiece.noah.ability.galaxy.GalaxyTimeline.DESCENT;
import static minepiece.noah.ability.galaxy.GalaxyTimeline.IMPACT;
import static minepiece.noah.ability.galaxy.GalaxyTimeline.LAUNCH;
import static minepiece.noah.ability.galaxy.GalaxyTimeline.PEAK;
import static minepiece.noah.ability.galaxy.GalaxyTimeline.RELEASE;
import static minepiece.noah.ability.galaxy.GalaxyTimeline.SILENCE;
import static minepiece.noah.ability.galaxy.GalaxyTimeline.STRIKE;
import static minepiece.noah.ability.galaxy.GalaxyTimeline.WAVE;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import minepiece.noah.ability.galaxy.GalaxyTimeline;
import minepiece.noah.client.ComfortConfig;
import minepiece.noah.client.gura.GuraMesh;
import minepiece.noah.client.haki.lightning.HakiLightningRenderer;
import minepiece.noah.client.haki.lightning.HakiLightningRenderer.Anchor;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Galaxy Impact : effets qui accompagnent le lanceur, phase par phase (GalaxyTimeline). Les impacts au sol (dôme,
 * anneaux, fissures, débris, poussière) sont dans GalaxyFx.
 * <ul>
 *   <li>préparation : petits éclairs du Roi au ras du corps, pression aux pieds, fragments du sol qui se soulèvent ;</li>
 *   <li>propulsion : anneau de choc, poussière, débris, lignes de vitesse sous le joueur ;</li>
 *   <li>concentration : l'énergie converge vers le poing, aura rouge sombre, éclairs de plus en plus grands ;</li>
 *   <li>pression maximale : le monde s'assombrit, lumière rouge, anneaux autour du bras, éclairs géants, reflet rouge dans
 *       les yeux ;</li>
 *   <li>frappe : lignes de vitesse, décharge, anneau de compression, gerbe de lumière, image d'impact optionnelle
 *       (silhouette noire sur fond lumineux) ;</li>
 *   <li>onde : cône d'anneaux blancs et dorés du poing jusqu'au sol, éclairs le long du cône ;</li>
 *   <li>atterrissage : anneau de poussière.</li>
 * </ul>
 * Couleurs : Haki #080508, #650009, #FF142D, #FF5151 ; impact #FFFDE5, #FFD34D, #FF8500, #B84B00. Les éclairs sont ceux du
 * moteur commun (HakiLightningRenderer : halo rouge, bordure lumineuse, cœur noir opaque).
 */
public final class GalaxyCasterFx {
	static final int HAKI_BLACK = 0x080508, HAKI_DARK = 0x650009, HAKI_RED = 0xFF142D, HAKI_LIGHT = 0xFF5151;
	static final int IMP_WHITE = 0xFFFDE5, IMP_GOLD = 0xFFD34D, IMP_ORANGE = 0xFF8500, IMP_BRONZE = 0xB84B00;
	/** Peau toute noire du lanceur pendant l'image d'impact. */
	public static final Identifier SILHOUETTE = MinePiece.id("textures/fx/galaxy/silhouette.png");
	/** Aplat blanc (teintes unies sans motif) et lueur ronde douce (grandes lueurs qui couvrent l'écran sans gros pixels). */
	static final Identifier FLAT = MinePiece.id("textures/fx/haki/flat.png"), GLOW_SOFT = MinePiece.id("textures/fx/haki/glow_soft.png");
	/** Au-delà, les détails (absorption, aura, lignes de vitesse) ne sont plus dessinés. */
	private static final double DETAIL_RANGE = 96.0, RANGE = 192.0;

	/** Anneau au sol qui s'élargit (choc du départ, pression aux pieds, poussière de l'atterrissage). */
	private record GroundRing(Vec3 at, long born, float r0, float r1, float life, int color, float width, float alpha) {}

	private static final List<GroundRing> RINGS = new ArrayList<>();

	private GalaxyCasterFx() {}

	static void clear() {
		RINGS.clear();
	}

	// ------------------------------------------------------------------ positions

	/** Poing droit du lanceur à l'image (ou le sommet si le lanceur n'est pas chargé). */
	static Vec3 fist(GalaxyClient.Cast c, Entity caster, float partial) {
		return caster == null ? c.apex.add(0, 1.0, 0) : GalaxyFx.fistWorld(caster, c.yaw, c.time(partial), partial);
	}

	/** Épaule droite du lanceur (pivot du bras). */
	static Vec3 shoulder(GalaxyClient.Cast c, Entity caster, float partial) {
		Vec3 f = c.forward();
		Vec3 base = caster == null ? c.apex : caster.getPosition(partial);
		return base.add(-f.z * 0.34, 1.36, f.x * 0.34);
	}

	private static Anchor fistAnchor(GalaxyClient.Cast c, Entity caster) {
		return partial -> fist(c, caster, partial);
	}

	private static Anchor bodyAnchor(GalaxyClient.Cast c, Entity caster, double up) {
		return partial -> (caster == null ? c.apex : caster.getPosition(partial)).add(0, up, 0);
	}

	/** Le lanceur doit-il apparaître en silhouette noire (image d'impact) ? */
	public static boolean silhouette(Entity e, float t) {
		return t >= RELEASE && t < RELEASE + 2 && frames() && near(e);
	}

	private static boolean frames() {
		ComfortConfig cfg = ComfortConfig.get();
		return cfg.impactFrames && cfg.flashes;
	}

	private static boolean near(Entity e) {
		Entity cam = Minecraft.getInstance().getCameraEntity();
		return cam != null && e != null && cam.distanceToSqr(e) < 64.0 * 64.0;
	}

	// ------------------------------------------------------------------ tick : éclairs, particules

	/** Effets du tick t de l'attaque (appelé une fois par tick, dans l'ordre, rattrapage compris). */
	static void tick(ClientLevel level, GalaxyClient.Cast c, Entity caster, int t) {
		Random r = new Random(c.seed * 977L + t * 31L + c.entity);
		Anchor fist = fistAnchor(c, caster);
		long seed = c.seed * 131L + t * 7919L;
		if (t < LAUNCH) {
			// préparation : petits éclairs au ras du corps, pression et fragments aux pieds
			if (t % 2 == 0) {
				for (int i = 0; i < 2; i++) {
					Vec3 d = horizontal(r).scale(0.5 + r.nextDouble() * 1.5).add(0, -0.2 + r.nextDouble() * 0.9, 0);
					HakiLightningRenderer.spawn(bodyAnchor(c, caster, 0.2 + r.nextDouble() * 1.2), d, 0.05F + 0.04F * r.nextFloat(),
							3 + r.nextInt(3), 1.0F, 1, 0.9F, seed + i);
				}
			}
			if (t == 0) {
				RINGS.add(new GroundRing(c.origin, level.getGameTime(), 0.4F, 2.8F, LAUNCH, HAKI_DARK, 0.7F, 0.6F));
			}
			lift(level, c.origin, r, 5, 2.4);
		}
		if (t == LAUNCH) {
			long now = level.getGameTime();
			RINGS.add(new GroundRing(c.origin, now, 0.8F, 11.0F, 9.0F, IMP_WHITE, 1.6F, 0.9F));
			RINGS.add(new GroundRing(c.origin, now, 0.5F, 6.5F, 7.0F, HAKI_RED, 0.8F, 0.7F));
			for (int i = 0; i < 40; i++) {
				float a = (i + r.nextFloat()) / 40 * Mth.TWO_PI;
				double sp = 0.35 + r.nextDouble() * 0.35;
				level.addParticle(i % 3 == 0 ? ParticleTypes.CLOUD : ParticleTypes.POOF, c.origin.x + Mth.cos(a) * 1.2, c.origin.y + 0.2,
						c.origin.z + Mth.sin(a) * 1.2, Mth.cos(a) * sp, 0.02 + r.nextDouble() * 0.08, Mth.sin(a) * sp);
			}
			GalaxyFx.burst(level, c.origin, 16, 1.8F, 0.45F, 0.9F, 0.15F, 0.35F, c.seed);
			for (int i = 0; i < 4; i++) {
				Vec3 d = horizontal(r).scale(3.0 + r.nextDouble() * 3.5).add(0, -0.1, 0);
				HakiLightningRenderer.between(c.origin.add(0, 0.25, 0), c.origin.add(0, 0.25, 0).add(d), 0.12F, 5, 1.5F, 3, 1.0F, seed + 10 + i);
			}
		}
		if (t >= APEX && t < CONCENTRATE && t % 3 == 0) {
			HakiLightningRenderer.spawn(fist, random(r).scale(0.6 + r.nextDouble() * 1.2), 0.05F, 3 + r.nextInt(2), 1.0F, 1, 0.8F, seed);
		}
		if (t >= CONCENTRATE && t < PEAK) {
			// concentration : éclairs de plus en plus grands (1 à 8 blocs) autour du poing et le long du bras
			float k = GalaxyTimeline.progress(t, CONCENTRATE, PEAK);
			if (t % 2 == 0) {
				int n = 1 + (int) (k * 3);
				for (int i = 0; i < n; i++) {
					double len = (1.0 + 7.0 * k) * (0.6 + 0.4 * r.nextDouble());
					HakiLightningRenderer.spawn(fist, random(r).scale(len), 0.05F + 0.1F * k, 3 + r.nextInt(4), 1.5F, 1 + (int) (k * 3),
							0.9F, seed + i);
				}
			}
			if (t % 5 == 0 && caster != null) {
				Anchor arm = partial -> shoulder(c, caster, partial).lerp(fist(c, caster, partial), 0.4 + 0.2 * r.nextDouble());
				HakiLightningRenderer.spawn(arm, random(r).scale(1.5 + 1.5 * r.nextDouble()), 0.06F, 4, 1.0F, 2, 0.9F, seed + 50);
			}
		}
		if (t >= PEAK && t < STRIKE) {
			// pression maximale : éclairs géants (10 à 25 blocs) qui jaillissent du poing
			if (t % 2 == 0) {
				for (int i = 0; i < 2; i++) {
					Vec3 d = random(r);
					d = new Vec3(d.x, d.y * 0.6 + (r.nextBoolean() ? 0.35 : -0.35), d.z).normalize();
					HakiLightningRenderer.spawn(fist, d.scale(10.0 + r.nextDouble() * 15.0), 0.28F + 0.17F * r.nextFloat(), 4 + r.nextInt(4),
							2.0F, 5 + r.nextInt(3), 1.0F, seed + i);
				}
			}
			HakiLightningRenderer.spawn(r.nextBoolean() ? fist : bodyAnchor(c, caster, 1.0), random(r).scale(3.0 + r.nextDouble() * 5.0),
					0.12F, 3 + r.nextInt(3), 1.0F, 3, 1.0F, seed + 9);
		}
		if (t == RELEASE) {
			// décharge : éclairs dans toutes les directions, deux géants vers la zone visée
			for (int i = 0; i < 9; i++) {
				HakiLightningRenderer.spawn(fist, random(r).scale(3.0 + r.nextDouble() * 5.0), 0.15F, 4 + r.nextInt(3), 1.0F, 3, 1.0F, seed + i);
			}
			Vec3 f0 = fist(c, caster, 0.0F);
			Vec3 down = c.target.subtract(f0).normalize();
			for (int i = 0; i < 2; i++) {
				Vec3 d = down.add(random(r).scale(0.25)).normalize();
				HakiLightningRenderer.spawn(fist, d.scale(12.0 + r.nextDouble() * 8.0), 0.4F, 6, 2.0F, 6, 1.0F, seed + 20 + i);
			}
		}
		if (t >= WAVE && t < IMPACT && t % 2 == 0) {
			// éclairs qui courent le long du cône de l'onde
			Vec3 f0 = fist(c, caster, 0.0F);
			Vec3 axis = c.target.subtract(f0);
			for (int i = 0; i < 2; i++) {
				double at = GalaxyTimeline.wave(t) * (0.3 + 0.7 * r.nextDouble());
				Vec3 p = f0.add(axis.scale(at));
				Vec3 side = axis.cross(random(r)).normalize();
				HakiLightningRenderer.between(p, p.add(side.scale(3.0 + 4.0 * r.nextDouble())).add(axis.normalize().scale(2.0)), 0.16F,
						4, 1.0F, 3, 1.0F, seed + 30 + i);
			}
		}
		if (t > IMPACT && t < IMPACT + 22 && t % 3 == 0) {
			// éclairs qui courent au sol dans le dôme
			for (int i = 0; i < 2; i++) {
				float a = r.nextFloat() * Mth.TWO_PI;
				double d = 6.0 + r.nextDouble() * 18.0;
				Vec3 p = c.target.add(Mth.cos(a) * d, 0.4, Mth.sin(a) * d);
				Vec3 dir = new Vec3(Mth.cos(a + 1.2F * (r.nextBoolean() ? 1 : -1)), 0.05, Mth.sin(a + 1.2F));
				HakiLightningRenderer.between(p, p.add(dir.scale(5.0 + 7.0 * r.nextDouble())), 0.18F, 5, 1.5F, 3, 1.0F, seed + 40 + i);
			}
		}
		if (t > DESCENT && t < DESCENT + 14 && t % 4 == 0) {
			HakiLightningRenderer.spawn(fist, random(r).scale(0.5 + r.nextDouble()), 0.04F, 3, 1.0F, 1, 0.6F, seed + 60);
		}
	}

	/** Atterrissage : anneau de poussière, fragments du sol. */
	static void land(Vec3 at, long seed) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		Random r = new Random(seed * 3L + 1L);
		RINGS.add(new GroundRing(at, level.getGameTime(), 0.5F, 4.5F, 8.0F, 0xD8C8A8, 1.2F, 0.55F));
		for (int i = 0; i < 26; i++) {
			float a = (i + r.nextFloat()) / 26 * Mth.TWO_PI;
			level.addParticle(ParticleTypes.POOF, at.x + Mth.cos(a) * 0.6, at.y + 0.1, at.z + Mth.sin(a) * 0.6, Mth.cos(a) * 0.25, 0.02,
					Mth.sin(a) * 0.25);
		}
		lift(level, at, r, 10, 1.5);
	}

	/** Fragments du bloc sous les pieds qui se soulèvent. */
	private static void lift(ClientLevel level, Vec3 at, Random r, int n, double radius) {
		BlockState below = level.getBlockState(BlockPos.containing(at.x, at.y - 0.5, at.z));
		if (below.isAir() || below.getRenderShape() != RenderShape.MODEL) {
			return;
		}
		for (int i = 0; i < n; i++) {
			double a = r.nextDouble() * Math.PI * 2, d = Math.sqrt(r.nextDouble()) * radius;
			level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, below), at.x + Math.cos(a) * d, at.y + 0.1, at.z + Math.sin(a) * d,
					0.0, 0.12 + r.nextDouble() * 0.25, 0.0);
		}
	}

	private static Vec3 horizontal(Random r) {
		double a = r.nextDouble() * Math.PI * 2;
		return new Vec3(Math.cos(a), 0.0, Math.sin(a));
	}

	private static Vec3 random(Random r) {
		double z = r.nextDouble() * 2 - 1, a = r.nextDouble() * Math.PI * 2, s = Math.sqrt(1 - z * z);
		return new Vec3(s * Math.cos(a), z, s * Math.sin(a));
	}

	// ------------------------------------------------------------------ rendu

	public static void render(LevelRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		var ls = ctx.levelState();
		float partial = ls.worldPartialTicks;
		double now = ls.gameTime + partial;
		Vec3 cam = ls.cameraRenderState.pos;
		Quaternionf camRot = mc.gameRenderer.mainCamera().rotation();
		PoseStack ps = ctx.poseStack();
		SubmitNodeCollector col = ctx.submitNodeCollector();
		renderRings(ps, col, cam, now);
		for (GalaxyClient.Cast c : GalaxyClient.casts()) {
			float t = c.time(partial);
			if (t < 0 || t > GalaxyTimeline.LENGTH) {
				continue;
			}
			Entity caster = level.getEntity(c.entity);
			double dist = c.apex.distanceTo(cam);
			if (dist > RANGE && c.target.distanceTo(cam) > RANGE) {
				continue;
			}
			Vec3 fistW = fist(c, caster, partial);
			Vector3f fist = rel(fistW, cam);
			if (t >= PEAK && t < STRIKE + 3 && caster != null && near(caster)) {
				darken(ps, col, cam, caster, t, partial);
			}
			if (t >= LAUNCH && t < APEX + 2 && caster != null && dist < DETAIL_RANGE) {
				speedLines(ps, col, cam, caster, partial, t);
			}
			if (t >= APEX - 2 && t < IMPACT + 3) {
				fistEnergy(ps, col, camRot, fist, t, c.entity);
			}
			if (t >= CONCENTRATE - 2 && t < STRIKE && dist < DETAIL_RANGE) {
				absorption(ps, col, cam, fistW, t, c.seed);
				aura(ps, col, camRot, cam, c, caster, partial, t);
			}
			if (t >= PEAK - 2 && t < RELEASE + 1 && caster != null) {
				armRings(ps, col, cam, shoulder(c, caster, partial), fistW, t);
			}
			if (t >= SILENCE - 1 && t < STRIKE + 1 && caster != null && dist < 32.0) {
				eyeGlint(ps, col, camRot, cam, c, caster, partial, t);
			}
			if (t >= STRIKE && t < WAVE + 2 && dist < DETAIL_RANGE) {
				strikeLines(ps, col, cam, fistW, c.target, t, c.seed);
			}
			if (t >= RELEASE - 0.5F && t < RELEASE + 7) {
				release(ps, col, camRot, cam, fistW, c.target, t, c.entity);
			}
			if (t >= WAVE && t < IMPACT + 4) {
				cone(ps, col, cam, c, caster, t);
			}
			if (caster != null && silhouette(caster, t)) {
				impactFrame(ps, col, cam, caster, partial);
			}
		}
	}

	private static Vector3f rel(Vec3 w, Vec3 cam) {
		return new Vector3f((float) (w.x - cam.x), (float) (w.y - cam.y), (float) (w.z - cam.z));
	}

	/** Anneaux au sol (choc du départ, pression aux pieds, poussière de l'atterrissage). */
	private static void renderRings(PoseStack ps, SubmitNodeCollector col, Vec3 cam, double now) {
		RINGS.removeIf(g -> now - g.born() > g.life() + 1);
		if (RINGS.isEmpty()) {
			return;
		}
		Vector3f up = new Vector3f(0, 1, 0);
		col.submitCustomGeometry(ps, GuraMesh.glowType(GuraMesh.RING), (pose, vc) -> {
			for (GroundRing g : RINGS) {
				float age = (float) (now - g.born());
				if (age < 0 || age > g.life()) {
					continue;
				}
				float f = age / g.life();
				float e = 1.0F - (1.0F - f) * (1.0F - f);
				float r = g.r0() + (g.r1() - g.r0()) * e;
				float a = g.alpha() * (1.0F - f);
				Vector3f c = rel(g.at(), cam).add(0, 0.08F, 0);
				GuraMesh.ring(vc, pose, c, up, Math.max(0.0F, r - g.width()), r, GuraMesh.argb(a, g.color()), 48, 0.0F, 0.04F, age);
			}
		});
	}

	/**
	 * Pression maximale : le monde s'assombrit autour de la scène. Une coque sombre entoure la caméra juste derrière le
	 * lanceur : elle voile le décor lointain, pas le joueur (plus proche, il passe devant) ; dessinée en premier (ordre -1),
	 * les effets lumineux restent par-dessus.
	 */
	private static void darken(PoseStack ps, SubmitNodeCollector col, Vec3 cam, Entity caster, float t, float partial) {
		float in = GalaxyTimeline.progress(t, PEAK, PEAK + 3), out = 1.0F - GalaxyTimeline.progress(t, STRIKE, STRIKE + 3);
		float a = 0.55F * Math.min(in, out);
		if (a <= 0.01F) {
			return;
		}
		float r = (float) Math.max(5.0, caster.getPosition(partial).distanceTo(cam) + 3.5);
		col.order(-1).submitCustomGeometry(ps, GuraMesh.glowType(FLAT), (pose, vc) ->
				flatSphere(vc, pose, r, GuraMesh.argb(a, 0x0A0204)));
	}

	/** Image d'impact : tout devient lumière blanche et dorée, le lanceur seul reste, en silhouette noire. */
	private static void impactFrame(PoseStack ps, SubmitNodeCollector col, Vec3 cam, Entity caster, float partial) {
		float r = (float) Math.max(4.0, caster.getPosition(partial).distanceTo(cam) + 2.5);
		col.order(10).submitCustomGeometry(ps, GuraMesh.glowType(FLAT), (pose, vc) -> {
			flatSphere(vc, pose, r, GuraMesh.argb(1.0F, IMP_WHITE));
			flatSphere(vc, pose, r * 0.995F, GuraMesh.argb(0.35F, IMP_GOLD));
		});
	}

	/**
	 * Sphère unie autour de la caméra (au centre du repère), sans ombrage : normales toutes vers le haut, sinon l'éclairage
	 * des entités l'assombrit par endroits (un blanc devenait gris-olive).
	 */
	private static void flatSphere(com.mojang.blaze3d.vertex.VertexConsumer vc, com.mojang.blaze3d.vertex.PoseStack.Pose pose, float r, int color) {
		int slices = 24, stacks = 12;
		for (int j = 0; j < stacks; j++) {
			float p0 = (float) j / stacks * Mth.PI, p1 = (float) (j + 1) / stacks * Mth.PI;
			for (int i = 0; i < slices; i++) {
				float t0 = (float) i / slices * Mth.TWO_PI, t1 = (float) (i + 1) / slices * Mth.TWO_PI;
				flatVertex(vc, pose, r, t0, p0, color, 0.0F, 0.0F);
				flatVertex(vc, pose, r, t0, p1, color, 0.0F, 1.0F);
				flatVertex(vc, pose, r, t1, p1, color, 1.0F, 1.0F);
				flatVertex(vc, pose, r, t1, p0, color, 1.0F, 0.0F);
			}
		}
	}

	private static void flatVertex(com.mojang.blaze3d.vertex.VertexConsumer vc, com.mojang.blaze3d.vertex.PoseStack.Pose pose, float r, float theta,
			float phi, int color, float u, float v) {
		float s = Mth.sin(phi);
		GuraMesh.v(vc, pose, r * s * Mth.cos(theta), r * Mth.cos(phi), r * s * Mth.sin(theta), color, u, v, 0, 1, 0, GuraMesh.FULL_BRIGHT);
	}

	/** Propulsion : lignes de vitesse verticales sous le joueur. */
	private static void speedLines(PoseStack ps, SubmitNodeCollector col, Vec3 cam, Entity caster, float partial, float t) {
		double vy = caster.getY() - caster.yo;
		if (vy < 0.25) {
			return;
		}
		float k = (float) Math.min(1.0, vy / 2.0);
		Vec3 base = caster.getPosition(partial);
		col.submitCustomGeometry(ps, GuraMesh.glowType(GuraMesh.GLOW), (pose, vc) -> {
			for (int i = 0; i < 12; i++) {
				float a = i / 12.0F * Mth.TWO_PI + i * 0.37F;
				float rad = 0.5F + 0.45F * ((i * 7) % 5) / 5.0F;
				float scroll = (t * 0.9F + i * 0.31F) % 1.0F;
				double top = 0.3 + 1.2 * scroll, len = (2.5 + 4.0 * k) * (0.6 + 0.4 * ((i * 3) % 4) / 4.0);
				Vec3 a0 = base.add(Mth.cos(a) * rad, top, Mth.sin(a) * rad), a1 = a0.add(0, -len, 0);
				line(vc, pose, rel(a0, cam), rel(a1, cam), 0.07F, 0.0F, GuraMesh.argb(0.7F * k, 0xFFFFFF), GuraMesh.argb(0.0F, 0xFFFFFF));
			}
		});
	}

	/** Énergie sur le poing : voile noir du Haki des Rois, halo rouge, cœur clair ; grossit pendant la concentration. */
	private static void fistEnergy(PoseStack ps, SubmitNodeCollector col, Quaternionf camRot, Vector3f p, float t, int id) {
		float charge = GalaxyTimeline.progress(t, APEX, PEAK);
		float fade = 1.0F - GalaxyTimeline.progress(t, IMPACT, IMPACT + 3);
		float pulse = 1.0F + 0.2F * Mth.sin(t * 2.3F + id);
		float size = (0.14F + 0.36F * charge) * pulse;
		col.submitCustomGeometry(ps, GuraMesh.glowType(GalaxyFx.ORB), (pose, vc) -> {
			GuraMesh.billboard(vc, pose, p, size * 2.2F, GuraMesh.argb(0.7F * charge * fade, HAKI_BLACK), camRot, 0.0F);
			GuraMesh.billboard(vc, pose, p, size * 1.3F, GuraMesh.argb(0.85F * fade, HAKI_RED), camRot, 0.0F);
			GuraMesh.billboard(vc, pose, p, size * 0.55F, GuraMesh.argb(0.9F * fade, HAKI_LIGHT), camRot, 0.0F);
		});
	}

	/** Concentration : traits d'énergie aspirés vers le poing depuis tout autour. */
	private static void absorption(PoseStack ps, SubmitNodeCollector col, Vec3 cam, Vec3 fist, float t, long seed) {
		float k = Math.min(GalaxyTimeline.progress(t, CONCENTRATE - 2, CONCENTRATE + 4), 1.0F - GalaxyTimeline.progress(t, PEAK + 4, STRIKE));
		if (k <= 0.01F) {
			return;
		}
		Random r = new Random(seed);
		col.submitCustomGeometry(ps, GuraMesh.glowType(GuraMesh.GLOW), (pose, vc) -> {
			for (int i = 0; i < 22; i++) {
				Vec3 d = random(r);
				float phase = (t * (0.07F + 0.03F * r.nextFloat()) + i * 0.618F) % 1.0F;
				double rad = 5.0 * (1.0 - phase) + 0.35, len = 0.6 + 1.6 * (1.0 - phase);
				Vector3f a = rel(fist.add(d.scale(rad + len)), cam), b = rel(fist.add(d.scale(rad)), cam);
				int c0 = GuraMesh.argb(0.0F, HAKI_RED), c1 = GuraMesh.argb(0.85F * k * phase, i % 3 == 0 ? HAKI_LIGHT : HAKI_RED);
				line(vc, pose, a, b, 0.02F, 0.07F, c0, c1);
			}
		});
	}

	/** Aura rouge sombre autour du corps, qui monte pendant la concentration ; lumière rouge à la pression maximale. */
	private static void aura(PoseStack ps, SubmitNodeCollector col, Quaternionf camRot, Vec3 cam, GalaxyClient.Cast c, Entity caster,
			float partial, float t) {
		float k = GalaxyTimeline.progress(t, CONCENTRATE - 2, PEAK);
		float peak = Math.min(GalaxyTimeline.progress(t, PEAK, PEAK + 2), 1.0F - GalaxyTimeline.progress(t, STRIKE - 2, STRIKE));
		Vec3 body = (caster == null ? c.apex : caster.getPosition(partial)).add(0, 1.0, 0);
		Vector3f b = rel(body, cam);
		float pulse = 1.0F + 0.08F * Mth.sin(t * 1.7F);
		col.submitCustomGeometry(ps, GuraMesh.glowType(GuraMesh.HALO), (pose, vc) -> {
			GuraMesh.billboard(vc, pose, b, 2.4F * pulse, GuraMesh.argb(0.45F * k, HAKI_DARK), camRot, t * 0.03F);
			GuraMesh.billboard(vc, pose, b, 1.8F * pulse, GuraMesh.argb(0.25F * k, HAKI_RED), camRot, -t * 0.05F);
		});
		if (peak > 0.01F) {
			col.submitCustomGeometry(ps, GuraMesh.glowType(GLOW_SOFT), (pose, vc) ->
					GuraMesh.billboard(vc, pose, b, 7.5F * pulse, GuraMesh.argb(0.3F * peak * (0.8F + 0.2F * Mth.sin(t * 3.1F)), HAKI_RED), camRot, 0.0F));
		}
	}

	/** Pression maximale : anneaux rouge et noir qui tournent autour du bras armé. */
	private static void armRings(PoseStack ps, SubmitNodeCollector col, Vec3 cam, Vec3 shoulder, Vec3 fist, float t) {
		float k = Math.min(GalaxyTimeline.progress(t, PEAK - 2, PEAK + 1), 1.0F - GalaxyTimeline.progress(t, RELEASE - 1, RELEASE + 1));
		if (k <= 0.01F) {
			return;
		}
		Vec3 d = fist.subtract(shoulder);
		if (d.lengthSqr() < 1.0E-4) {
			return;
		}
		Vector3f axis = new Vector3f((float) d.x, (float) d.y, (float) d.z).normalize();
		float[] at = {0.45F, 0.8F, 1.15F, 1.6F};
		float[] size = {0.32F, 0.45F, 0.62F, 0.95F};
		col.submitCustomGeometry(ps, GuraMesh.glowType(GuraMesh.RING), (pose, vc) -> {
			for (int i = 0; i < at.length; i++) {
				Vector3f c = rel(shoulder.add(d.scale(at[i])), cam);
				float pulse = 1.0F + 0.12F * Mth.sin(t * 2.6F + i * 1.3F);
				float r1 = size[i] * pulse * (0.6F + 0.4F * k);
				GuraMesh.ring(vc, pose, c, axis, r1 * 0.7F, r1, GuraMesh.argb(0.9F * k, i % 2 == 0 ? HAKI_RED : HAKI_LIGHT), 32,
						t * (0.25F + 0.08F * i) * (i % 2 == 0 ? 1 : -1), 0.06F, t);
			}
		});
		// cœur noir des anneaux : par-dessus le rouge
		col.order(1).submitCustomGeometry(ps, GuraMesh.glowType(GuraMesh.RING), (pose, vc) -> {
			for (int i = 0; i < at.length; i++) {
				Vector3f c = rel(shoulder.add(d.scale(at[i])), cam);
				float r1 = size[i] * (0.6F + 0.4F * k) * 0.84F;
				GuraMesh.ring(vc, pose, c, axis, r1 * 0.9F, r1, GuraMesh.argb(0.95F * k, HAKI_BLACK), 32, -t * 0.2F, 0.0F, t);
			}
		});
	}

	/** Gros plan du visage : reflet rouge du Haki dans les yeux. */
	private static void eyeGlint(PoseStack ps, SubmitNodeCollector col, Quaternionf camRot, Vec3 cam, GalaxyClient.Cast c, Entity caster,
			float partial, float t) {
		float k = Math.min(GalaxyTimeline.progress(t, SILENCE - 1, SILENCE + 0.5F), 1.0F - GalaxyTimeline.progress(t, STRIKE, STRIKE + 1));
		if (k <= 0.01F) {
			return;
		}
		Vec3 f = c.forward(), right = new Vec3(-f.z, 0, f.x);
		Vec3 base = caster.getPosition(partial).add(0, 1.665, 0).add(f.scale(0.255));
		float tw = 0.85F + 0.15F * Mth.sin(t * 6.0F);
		col.order(2).submitCustomGeometry(ps, GuraMesh.glowType(GalaxyFx.RAYS), (pose, vc) -> {
			for (int s = -1; s <= 1; s += 2) {
				Vector3f e = rel(base.add(right.scale(0.135 * s)), cam);
				GuraMesh.billboard(vc, pose, e, 0.075F * tw, GuraMesh.argb(k, HAKI_RED), camRot, t * 0.1F);
				GuraMesh.billboard(vc, pose, e, 0.03F, GuraMesh.argb(k, 0xFFFFFF), camRot, 0.0F);
			}
		});
	}

	/** Frappe : lignes de vitesse parallèles au coup, autour du bras qui se détend. */
	private static void strikeLines(PoseStack ps, SubmitNodeCollector col, Vec3 cam, Vec3 fist, Vec3 target, float t, long seed) {
		float k = Math.min(GalaxyTimeline.progress(t, STRIKE, STRIKE + 2), 1.0F - GalaxyTimeline.progress(t, WAVE - 1, WAVE + 2));
		if (k <= 0.01F) {
			return;
		}
		Vec3 dir = target.subtract(fist).normalize();
		Vector3f ax = new Vector3f((float) dir.x, (float) dir.y, (float) dir.z), u = new Vector3f(), v = new Vector3f();
		GuraMesh.basis(ax, u, v);
		Random r = new Random(seed + 5);
		col.submitCustomGeometry(ps, GuraMesh.glowType(GuraMesh.GLOW), (pose, vc) -> {
			for (int i = 0; i < 18; i++) {
				float a = r.nextFloat() * Mth.TWO_PI, rad = 0.8F + r.nextFloat() * 3.2F;
				float scroll = (t * 0.6F + r.nextFloat()) % 1.0F;
				Vec3 off = new Vec3(u.x * Mth.cos(a) + v.x * Mth.sin(a), u.y * Mth.cos(a) + v.y * Mth.sin(a), u.z * Mth.cos(a) + v.z * Mth.sin(a)).scale(rad);
				Vec3 a0 = fist.add(off).add(dir.scale(-7.0 + 6.0 * scroll)), a1 = a0.add(dir.scale(2.5 + 2.5 * r.nextFloat()));
				line(vc, pose, rel(a0, cam), rel(a1, cam), 0.0F, 0.06F, GuraMesh.argb(0.0F, IMP_WHITE), GuraMesh.argb(0.75F * k, IMP_WHITE));
			}
		});
	}

	/** Libération : anneau de compression autour du poing, gerbe de lumière blanche et dorée. */
	private static void release(PoseStack ps, SubmitNodeCollector col, Quaternionf camRot, Vec3 cam, Vec3 fist, Vec3 target, float t, int id) {
		float age = t - RELEASE;
		Vec3 dir = target.subtract(fist).normalize();
		Vector3f ax = new Vector3f((float) dir.x, (float) dir.y, (float) dir.z);
		Vector3f p = rel(fist, cam);
		float f = Mth.clamp(age / 6.0F, 0.0F, 1.0F);
		float grow = 1.0F - (1.0F - f) * (1.0F - f) * (1.0F - f);
		float a = 1.0F - f;
		col.submitCustomGeometry(ps, GuraMesh.glowType(GuraMesh.RING), (pose, vc) -> {
			GuraMesh.ring(vc, pose, p, ax, 0.4F + 6.0F * grow, 1.0F + 7.5F * grow, GuraMesh.argb(0.95F * a, IMP_WHITE), 64, 0.0F, 0.03F, t);
			GuraMesh.ring(vc, pose, new Vector3f(p).add(ax.x * 1.2F, ax.y * 1.2F, ax.z * 1.2F), ax, 0.3F + 3.5F * grow, 0.8F + 4.5F * grow,
					GuraMesh.argb(0.8F * a, IMP_GOLD), 48, 0.5F, 0.05F, t);
			GuraMesh.ring(vc, pose, new Vector3f(p).sub(ax.x * 0.6F, ax.y * 0.6F, ax.z * 0.6F), ax, 0.2F + 2.0F * grow, 0.5F + 2.6F * grow,
					GuraMesh.argb(0.7F * a, HAKI_RED), 40, 0.2F, 0.05F, t);
		});
		float fl = age < 0 ? 0.0F : age < 1.0F ? 1.0F : Math.max(0.0F, 1.0F - (age - 1.0F) / 4.0F);
		if (fl > 0.01F) {
			float s = 6.0F + 5.0F * Math.min(1.0F, age);
			col.order(1).submitCustomGeometry(ps, GuraMesh.glowType(GalaxyFx.RAYS), (pose, vc) -> {
				GuraMesh.billboard(vc, pose, p, s, GuraMesh.argb(fl, IMP_GOLD), camRot, id * 0.7F + t * 0.04F);
				GuraMesh.billboard(vc, pose, p, s * 0.6F, GuraMesh.argb(0.9F * fl, HAKI_LIGHT), camRot, -t * 0.06F);
			});
			col.order(2).submitCustomGeometry(ps, GuraMesh.glowType(GalaxyFx.ORB), (pose, vc) ->
					GuraMesh.billboard(vc, pose, p, s * 0.3F, GuraMesh.argb(fl, IMP_WHITE), camRot, 0.0F));
		}
	}

	/**
	 * Onde de pression : cône du poing jusqu'au sol, fait d'anneaux qui s'élargissent (bords blancs et dorés) et d'une
	 * enveloppe dorée transparente. Le front descend très vite (GalaxyTimeline.wave).
	 */
	private static void cone(PoseStack ps, SubmitNodeCollector col, Vec3 cam, GalaxyClient.Cast c, Entity caster, float t) {
		float s = GalaxyTimeline.wave(t);
		float fade = 1.0F - GalaxyTimeline.progress(t, IMPACT, IMPACT + 4);
		Vec3 f0 = caster == null ? c.apex.add(0, 1.0, 0) : GalaxyFx.fistWorld(caster, c.yaw, WAVE, 0.0F);
		Vec3 axisW = c.target.subtract(f0);
		Vector3f axis = new Vector3f((float) axisW.x, (float) axisW.y, (float) axisW.z).normalize();
		int k = 10;
		float rFist = 0.7F, rGround = 9.0F;
		col.submitCustomGeometry(ps, GuraMesh.glowType(GuraMesh.RING), (pose, vc) -> {
			for (int i = 1; i <= k; i++) {
				float fi = i / (float) k;
				if (fi > s + 0.03F) {
					break;
				}
				float a = Mth.clamp(1.0F - (s - fi) * 1.4F, 0.15F, 1.0F) * fade;
				float r = rFist + (rGround - rFist) * fi;
				Vector3f p = rel(f0.add(axisW.scale(fi)), cam);
				GuraMesh.ring(vc, pose, p, axis, r * 0.8F, r, GuraMesh.argb(0.9F * a, IMP_GOLD), 48, fi * 3.0F, 0.04F, t);
				GuraMesh.ring(vc, pose, p, axis, r * 0.62F, r * 0.82F, GuraMesh.argb(0.85F * a, IMP_WHITE), 48, fi * 3.0F, 0.04F, t);
			}
		});
		// enveloppe du cône jusqu'au front de l'onde
		col.submitCustomGeometry(ps, GuraMesh.glowType(GuraMesh.GLOW), (pose, vc) -> {
			Vector3f u = new Vector3f(), v = new Vector3f();
			GuraMesh.basis(axis, u, v);
			int seg = 36, steps = 8;
			for (int j = 0; j < steps; j++) {
				float a0 = s * j / steps, a1 = s * (j + 1) / steps;
				float r0 = rFist + (rGround - rFist) * a0, r1 = rFist + (rGround - rFist) * a1;
				Vector3f c0 = rel(f0.add(axisW.scale(a0)), cam), c1 = rel(f0.add(axisW.scale(a1)), cam);
				int col0 = GuraMesh.argb(0.22F * fade * (0.5F + 0.5F * a0 / Math.max(0.01F, s)), IMP_GOLD);
				int col1 = GuraMesh.argb(0.22F * fade * (0.5F + 0.5F * a1 / Math.max(0.01F, s)), IMP_GOLD);
				for (int i = 0; i < seg; i++) {
					float b0 = i / (float) seg * Mth.TWO_PI, b1 = (i + 1) / (float) seg * Mth.TWO_PI;
					Vector3f d0 = new Vector3f(u).mul(Mth.cos(b0)).add(new Vector3f(v).mul(Mth.sin(b0)));
					Vector3f d1 = new Vector3f(u).mul(Mth.cos(b1)).add(new Vector3f(v).mul(Mth.sin(b1)));
					Vector3f p00 = new Vector3f(d0).mul(r0).add(c0), p01 = new Vector3f(d1).mul(r0).add(c0);
					Vector3f p10 = new Vector3f(d0).mul(r1).add(c1), p11 = new Vector3f(d1).mul(r1).add(c1);
					GuraMesh.v(vc, pose, p00.x, p00.y, p00.z, col0, 0.0F, 0.5F, 0, 1, 0, GuraMesh.FULL_BRIGHT);
					GuraMesh.v(vc, pose, p10.x, p10.y, p10.z, col1, 1.0F, 0.5F, 0, 1, 0, GuraMesh.FULL_BRIGHT);
					GuraMesh.v(vc, pose, p11.x, p11.y, p11.z, col1, 1.0F, 0.5F, 0, 1, 0, GuraMesh.FULL_BRIGHT);
					GuraMesh.v(vc, pose, p01.x, p01.y, p01.z, col0, 0.0F, 0.5F, 0, 1, 0, GuraMesh.FULL_BRIGHT);
				}
			}
		});
	}

	/** Trait face à la caméra (la caméra est à l'origine du repère), largeur w0 en a et w1 en b. */
	static void line(VertexConsumer vc, PoseStack.Pose pose, Vector3f a, Vector3f b, float w0, float w1, int c0, int c1) {
		Vector3f d = new Vector3f(b).sub(a);
		Vector3f mid = new Vector3f(a).add(b).mul(0.5F);
		Vector3f side = d.cross(mid, new Vector3f());
		if (side.lengthSquared() < 1.0E-10F) {
			return;
		}
		side.normalize();
		float h0 = w0 * 0.5F, h1 = w1 * 0.5F;
		GuraMesh.v(vc, pose, a.x - side.x * h0, a.y - side.y * h0, a.z - side.z * h0, c0, 0.0F, 0.0F, 0, 1, 0, GuraMesh.FULL_BRIGHT);
		GuraMesh.v(vc, pose, a.x + side.x * h0, a.y + side.y * h0, a.z + side.z * h0, c0, 0.0F, 1.0F, 0, 1, 0, GuraMesh.FULL_BRIGHT);
		GuraMesh.v(vc, pose, b.x + side.x * h1, b.y + side.y * h1, b.z + side.z * h1, c1, 1.0F, 1.0F, 0, 1, 0, GuraMesh.FULL_BRIGHT);
		GuraMesh.v(vc, pose, b.x - side.x * h1, b.y - side.y * h1, b.z - side.z * h1, c1, 1.0F, 0.0F, 0, 1, 0, GuraMesh.FULL_BRIGHT);
	}
}
