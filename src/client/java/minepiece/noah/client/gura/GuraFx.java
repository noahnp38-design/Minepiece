package minepiece.noah.client.gura;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.ability.gura.GuraState;
import minepiece.noah.client.WadoShake;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.network.GuraFxPayload;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Effets du Gura Gura no Mi dans le monde, entièrement côté client (aucune entité, rien de permanent) :
 *  - fissures dans l'air (réseau de verre brisé en 3D, qui se propage puis s'estompe, éclats translucides) ;
 *  - ondes de choc (anneaux concentriques, coque translucide, déformation de l'air) ;
 *  - fissures du sol ramifiées qui suivent le relief, morceaux de terrain soulevés, roches projetées, poussière ;
 *  - immenses fractures dans le ciel (Cataclysme), éclaboussures et écume ;
 *  - vagues géantes animées du Tsunami (maillage incurvé, plusieurs couches d'eau, crête d'écume), calculées depuis
 *    l'état synchronisé du lanceur : même position que les collisions du serveur.
 * Les effets lointains sont simplifiés (moins de particules, pas de débris au-delà de ~80 blocs).
 */
public final class GuraFx {
	private static final List<Fx> EFFECTS = new ArrayList<>();
	private static final int MAX_EFFECTS = 64;
	private static final float LOD_FAR = 80.0F;

	private GuraFx() {}

	// ------------------------------------------------------------------ réception

	public static void spawn(GuraFxPayload p) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) return;
		double now = level.getGameTime();
		Vec3 pos = new Vec3(p.x(), p.y(), p.z());
		Vector3f dir = new Vector3f(p.dx(), p.dy(), p.dz());
		if (dir.lengthSquared() < 1.0E-4F) dir.set(0, 1, 0);
		dir.normalize();
		switch (p.kind()) {
			case GuraFxPayload.SPHERE_BURST -> add(new SphereBurst(now, pos, dir, p.scale()));
			case GuraFxPayload.SHOCK_RING -> add(new ShockRing(now, pos, dir, p.scale()));
			case GuraFxPayload.AIR_CRACK -> add(new AirCrack(now, pos, dir, p.scale(), p.seed(), false));
			case GuraFxPayload.GROUND_CRACK -> add(new GroundCrack(now, level, pos, p.scale(), p.seed(), null));
			case GuraFxPayload.GROUND_LINE -> add(new GroundCrack(now, level, pos, p.scale(), p.seed(), dir));
			case GuraFxPayload.SHOCK_TRAVEL -> add(new ShockTravel(now, pos, dir, p.scale()));
			case GuraFxPayload.SHOCK_DOME -> add(new ShockDome(now, pos, p.scale()));
			case GuraFxPayload.SPLASH -> add(new Splash(now, pos, p.scale()));
			case GuraFxPayload.SKY_CRACK -> add(new AirCrack(now, pos, dir, p.scale(), p.seed(), true));
			case GuraFxPayload.SHAKE -> WadoShake.start(p.seed(), (int) p.scale());
			case GuraFxPayload.MINI_SHOCK -> {
				add(new SphereBurst(now, pos, dir, 0.45F));
				add(new ShockRing(now, pos, dir, p.scale()));
				add(new AirCrack(now, pos, dir, 0.32F, p.seed(), false));
			}
			default -> {}
		}
	}

	private static void add(Fx fx) {
		if (EFFECTS.size() >= MAX_EFFECTS) EFFECTS.remove(0);
		EFFECTS.add(fx);
	}

	public static void clear() {
		EFFECTS.clear();
	}

	// ------------------------------------------------------------------ boucle client

	public static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null || mc.player == null) {
			EFFECTS.clear();
			return;
		}
		double now = level.getGameTime();
		Vec3 cam = mc.gameRenderer.mainCamera().position();
		Iterator<Fx> it = EFFECTS.iterator();
		while (it.hasNext()) {
			Fx fx = it.next();
			float age = (float) (now - fx.born);
			if (age > fx.life) {
				it.remove();
				continue;
			}
			fx.tick(level, age, fx.pos.distanceTo(cam) > LOD_FAR);
		}
		for (Player p : level.players()) {
			if (p.distanceToSqr(mc.player) > 160 * 160) continue;
			GuraState s = p.getAttached(ModAttachments.GURA);
			if (s != null) tickPlayer(level, p, s, (float) (now - s.start()), p.distanceTo(mc.player) > LOD_FAR);
		}
	}

	/** Particules liées à une technique en cours (poussière au sol, embruns des vagues). */
	private static void tickPlayer(ClientLevel level, Player p, GuraState s, float t, boolean far) {
		var rnd = level.getRandom();
		switch (s.action()) {
			case GuraState.RING, GuraState.TSUNAMI -> {
				// C et V : pendant la concentration, le sol tremble autour du joueur (cailloux qui sautent, éclats de lumière)
				int until = s.action() == GuraState.RING ? GuraState.RING_HIT : GuraState.TSU_RISE;
				if (t < until && !far) {
					for (int i = 0; i < 2; i++) {
						double a = rnd.nextDouble() * Mth.TWO_PI, r = 2.5 + rnd.nextDouble() * 5.0;
						double x = p.getX() + Math.cos(a) * r, z = p.getZ() + Math.sin(a) * r;
						int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
						BlockState st = level.getBlockState(BlockPos.containing(x, y - 1, z));
						if (!st.isAir() && Math.abs(y - p.getY()) < 3) level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, st), x, y + 0.1, z, 0, 0.15, 0);
					}
				}
				if (s.action() == GuraState.TSUNAMI) tickTsunami(level, p, s, t, far, rnd);
			}
			default -> {}
		}
	}

	/** Tsunami : l'océan tremble, embruns et brouillard d'eau arrachés aux vagues. */
	private static void tickTsunami(ClientLevel level, Player p, GuraState s, float t, boolean far, net.minecraft.util.RandomSource rnd) {
		switch (s.action()) {
			case GuraState.TSUNAMI -> {
				if (t > GuraState.TSU_RISE - 4 && t < GuraState.TSU_RISE + 6) {
					// l'océan se met à trembler
					for (int i = 0; i < (far ? 2 : 8); i++) {
						double a = rnd.nextDouble() * Mth.TWO_PI, r = 3 + rnd.nextDouble() * 14;
						level.addParticle(ParticleTypes.SPLASH, p.getX() + Math.cos(a) * r, s.oy() + 0.1, p.getZ() + Math.sin(a) * r, 0, 0.3, 0);
					}
				}
				float h = s.waveHeight(t);
				if (h > 0.5F) {
					for (int side = -1; side <= 1; side += 2) {
						double[] w = s.waveFront(side, t);
						Vec3 move = new Vec3(w[2], 0, w[3]);
						Vec3 lat = new Vec3(-w[3], 0, w[2]);
						double hw = GuraState.TSU_HALF_WIDTH * Math.min(1.2, s.power());
						// embruns et brouillard d'eau arrachés à la crête
						for (int i = 0; i < (far ? 2 : 10); i++) {
							double l = (rnd.nextDouble() * 2 - 1) * hw * 0.92;
							double e = 1 - Math.pow(Math.abs(l) / hw, 3);
							double hf = h * (0.35 + 0.65 * e);
							Vec3 crest = new Vec3(w[0], s.oy() - 0.6, w[1]).add(lat.scale(l)).add(move.scale(0.2 * Math.max(2.0, hf * 0.9) + 1.2 * (1 - (l / hw) * (l / hw))))
									.add(0, hf * 1.0, 0);
							level.addParticle(rnd.nextInt(3) == 0 ? ParticleTypes.CLOUD : ParticleTypes.SPLASH, crest.x, crest.y, crest.z,
									move.x * 0.35 + rnd.nextGaussian() * 0.08, 0.2 + rnd.nextDouble() * 0.2, move.z * 0.35 + rnd.nextGaussian() * 0.08);
						}
						if (!far && t > GuraState.TSU_MOVE) {
							for (int i = 0; i < 4; i++) {
								Vec3 base = new Vec3(w[0], s.oy() + 0.1, w[1]).add(lat.scale((rnd.nextDouble() * 2 - 1) * hw)).add(move.scale(1.5 + rnd.nextDouble() * 2));
								level.addParticle(i == 0 ? ParticleTypes.CLOUD : ParticleTypes.SPLASH, base.x, base.y + rnd.nextDouble(), base.z, move.x * 0.2, 0.25, move.z * 0.2);
							}
						}
					}
				}
			}
			default -> {}
		}
	}

	// ------------------------------------------------------------------ rendu

	public static void render(LevelRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) return;
		var ls = ctx.levelState();
		double now = ls.gameTime + ls.worldPartialTicks;
		Vec3 cam = ls.cameraRenderState.pos;
		Quaternionf camRot = mc.gameRenderer.mainCamera().rotation();
		Ctx c = new Ctx(ctx.poseStack(), ctx.submitNodeCollector(), cam, camRot, level);
		for (Fx fx : EFFECTS) {
			float age = (float) (now - fx.born);
			if (age < 0 || age > fx.life) continue;
			c.far = fx.pos.distanceTo(cam) > LOD_FAR;
			fx.render(c, age);
		}
		for (Player p : level.players()) {
			GuraState s = p.getAttached(ModAttachments.GURA);
			if (s != null && s.action() == GuraState.TSUNAMI && p.distanceToSqr(cam) < 200 * 200) {
				Waves.render(c, s, (float) (now - s.start()));
			}
		}
	}

	/** Contexte de rendu : coordonnées relatives à la caméra (précision), rotation de la caméra (halos). */
	static final class Ctx {
		final PoseStack ps;
		final SubmitNodeCollector col;
		final Vec3 cam;
		final Quaternionf camRot;
		final ClientLevel level;
		boolean far;

		Ctx(PoseStack ps, SubmitNodeCollector col, Vec3 cam, Quaternionf camRot, ClientLevel level) {
			this.ps = ps;
			this.col = col;
			this.cam = cam;
			this.camRot = camRot;
			this.level = level;
		}

		Vector3f rel(Vec3 w) {
			return new Vector3f((float) (w.x - cam.x), (float) (w.y - cam.y), (float) (w.z - cam.z));
		}

		Vector3f rel(double x, double y, double z) {
			return new Vector3f((float) (x - cam.x), (float) (y - cam.y), (float) (z - cam.z));
		}
	}

	static float sm(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}

	/** Pas de grosses particules collées à la caméra : elles cacheraient toute la vue. */
	static boolean nearCamera(double x, double y, double z) {
		Vec3 cam = Minecraft.getInstance().gameRenderer.mainCamera().position();
		double dx = x - cam.x, dy = y - cam.y, dz = z - cam.z;
		return dx * dx + dy * dy + dz * dz < 4.5 * 4.5;
	}

	/** Texture d'un bloc (atlas des blocs) et sa teinte de biome (herbe, feuillage ; blanc si aucune). */
	record BlockTex(net.minecraft.client.renderer.texture.TextureAtlasSprite sprite, int tint) {
		static BlockTex of(BlockState st, ClientLevel level, BlockPos pos) {
			// la texture de particules de l'herbe est la terre : on ne teinte que le feuillage
			int c = st.is(net.minecraft.tags.BlockTags.LEAVES) ? 0x5A9A3A : -1;
			return new BlockTex(GuraMesh.sprite(st), c == -1 ? 0xFFFFFFFF : 0xFF000000 | c);
		}

		static BlockTex of(BlockState st) {
			return new BlockTex(GuraMesh.sprite(st), 0xFFFFFFFF);
		}
	}

	static int light(ClientLevel level, Vec3 at) {
		BlockPos p = BlockPos.containing(at);
		int block = level.getBrightness(LightLayer.BLOCK, p), sky = level.getBrightness(LightLayer.SKY, p);
		return block << 4 | sky << 20;
	}

	// ------------------------------------------------------------------ effets

	abstract static class Fx {
		final double born;
		final float life;
		final Vec3 pos;

		Fx(double born, float life, Vec3 pos) {
			this.born = born;
			this.life = life;
			this.pos = pos;
		}

		void tick(ClientLevel level, float age, boolean far) {}

		abstract void render(Ctx c, float age);
	}

	/** La sphère de vibrations éclate : coque qui s'étend, anneau, éclair blanc. */
	static final class SphereBurst extends Fx {
		final Vector3f dir;
		final float scale;

		SphereBurst(double born, Vec3 pos, Vector3f dir, float scale) {
			super(born, 12, pos);
			this.dir = dir;
			this.scale = scale;
		}

		@Override
		void tick(ClientLevel level, float age, boolean far) {
			if (age < 1 && !nearCamera(pos.x, pos.y, pos.z)) {
				var rnd = level.getRandom();
				for (int i = 0; i < (far ? 2 : 5); i++) {
					level.addParticle(ParticleTypes.END_ROD, pos.x, pos.y, pos.z, rnd.nextGaussian() * 0.25, rnd.nextGaussian() * 0.25, rnd.nextGaussian() * 0.25);
				}
			}
		}

		@Override
		void render(Ctx c, float age) {
			float k = age / life;
			float r = scale * (0.35F + 1.7F * sm(k * 1.3F));
			float a = (float) Math.pow(1.0F - k, 1.5F);
			Vector3f p = c.rel(pos);
			c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(GuraMesh.SPHERE), (pose, vc) ->
					GuraMesh.sphere(vc, pose, p, r, GuraMesh.argb(0.7F * a, 0xEAF4FF), 16, 10, age * 0.05F, age * 0.08F, 0.12F, age));
			c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(GuraMesh.RING), (pose, vc) -> {
				GuraMesh.ring(vc, pose, p, dir, r * 1.05F, r * 1.6F, GuraMesh.argb(a, 0xFFFFFF), 40, age * 0.2F, 0.05F, age);
				GuraMesh.ring(vc, pose, p, new Vector3f(dir.y, dir.z, dir.x), r * 0.9F, r * 1.25F, GuraMesh.argb(a * 0.6F, 0xDDEEFF), 32, -age * 0.15F, 0.05F, age);
			});
			if (age < 6) {
				float f = 1.0F - age / 6.0F;
				c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(GuraMesh.HALO), (pose, vc) ->
						GuraMesh.billboard(vc, pose, p, scale * (0.8F + age * 0.35F), GuraMesh.argb(f, 0xFFFFFF), c.camRot, age * 0.1F));
			}
		}
	}

	/** Anneaux d'onde de choc concentriques (axe = direction ; vertical pour une onde au sol). */
	static final class ShockRing extends Fx {
		final Vector3f axis;
		final float maxR;

		ShockRing(double born, Vec3 pos, Vector3f axis, float maxR) {
			super(born, 24, pos);
			this.axis = axis;
			this.maxR = maxR;
		}

		boolean ground() {
			return Math.abs(axis.y) > 0.9F;
		}

		@Override
		void tick(ClientLevel level, float age, boolean far) {
			if (!ground() || age > 16) return;
			var rnd = level.getRandom();
			float r = maxR * (1.0F - (float) Math.pow(1.0F - Math.min(1.0F, age / 16.0F), 2.2F));
			for (int i = 0; i < (far ? 1 : (int) Math.min(5, 2 + maxR * 0.25F)); i++) {
				double a = rnd.nextDouble() * Mth.TWO_PI;
				double x = pos.x + Math.cos(a) * r, z = pos.z + Math.sin(a) * r;
				if (nearCamera(x, pos.y, z)) continue;
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
				if (Math.abs(y - pos.y) > 3) y = (int) Math.floor(pos.y);
				BlockState st = level.getBlockState(BlockPos.containing(x, y - 1, z));
				level.addParticle(ParticleTypes.POOF, x, y + 0.15, z, Math.cos(a) * 0.08, 0.03, Math.sin(a) * 0.08);
				if (!st.isAir() && rnd.nextBoolean()) level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, st), x, y + 0.1, z, 0, 0.1, 0);
			}
		}

		@Override
		void render(Ctx c, float age) {
			Vector3f p = c.rel(pos);
			c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(GuraMesh.RING), (pose, vc) -> {
				for (int i = 0; i < 3; i++) {
					float d = i * 3.5F;
					float k = Mth.clamp((age - d) / 16.0F, 0.0F, 1.0F);
					if (k <= 0) continue;
					float r = maxR * (1.0F - (float) Math.pow(1.0F - k, 2.2F)) * (1.0F - 0.15F * i);
					float th = 0.3F + r * 0.14F;
					float a = (1.0F - k) * (0.95F - 0.2F * i);
					int segs = Math.min(96, 32 + (int) (r * 4));
					GuraMesh.ring(vc, pose, p, axis, Math.max(0.0F, r - th), r, GuraMesh.argb(a, 0xF2F8FF), segs, i * 0.7F, 0.03F, age);
					// déformation de l'air : anneau très pâle et ondulé juste derrière le front
					GuraMesh.ring(vc, pose, p, axis, Math.max(0.0F, r * 0.7F - th), r * 0.86F, GuraMesh.argb(a * 0.28F, 0xD0E4FF), segs, -age * 0.05F, 0.09F, age);
				}
			});
		}
	}

	/**
	 * L'air se brise comme une vitre : réseau de fissures 3D (branches principales irrégulières, ramifications, arcs
	 * concentriques en toile d'araignée), légère épaisseur, propagation progressive depuis le point d'impact, éclats
	 * translucides qui s'écartent, éclair et ondulation au centre. Le motif dépend de la graine : jamais deux pareils.
	 */
	static final class AirCrack extends Fx {
		record Seg(Vector3f a, Vector3f b, float w, float appear) {}
		record Shard(Vector3f p, Vector3f v, Vector3f e1, Vector3f e2, float spin, float appear) {}

		final Vector3f n;
		final float scale;
		final boolean sky;
		final List<Seg> segs = new ArrayList<>();
		final List<Shard> shards = new ArrayList<>();
		final float spread;

		AirCrack(double born, Vec3 pos, Vector3f normal, float scale, int seed, boolean sky) {
			super(born, sky ? 150 : 56 + scale * 10, pos);
			this.n = normal;
			this.scale = scale;
			this.sky = sky;
			// largeur des fissures : limitée près du joueur (sinon de gros rubans blancs cachent la vue)
			float ws = sky ? scale : Math.min(scale, 1.1F);
			Random rnd = new Random(seed);
			Vector3f u = new Vector3f(), v = new Vector3f();
			GuraMesh.basis(normal, u, v);
			int mains = (sky ? 7 : 8) + rnd.nextInt(5);
			float L = scale * (sky ? 3.4F : 2.3F) * (0.9F + rnd.nextFloat() * 0.3F);
			this.spread = sky ? 22.0F : 7.0F;                                  // durée de propagation (ticks)
			float speed = L / spread;
			List<Vector3f[]> rings = new ArrayList<>();
			for (int i = 0; i < mains; i++) {
				float ang = i * Mth.TWO_PI / mains + (rnd.nextFloat() - 0.5F) * 0.5F;
				float len = L * (0.6F + rnd.nextFloat() * 0.55F) * (sky && rnd.nextInt(3) == 0 ? 2.2F : 1.0F);
				int count = 6;
				Vector3f p = new Vector3f();
				Vector3f[] marks = new Vector3f[2];
				for (int s = 0; s < count; s++) {
					ang += (float) rnd.nextGaussian() * 0.3F;
					float step = len / count * (0.7F + rnd.nextFloat() * 0.6F);
					Vector3f q = new Vector3f(p).add(dir(u, v, ang).mul(step)).add(new Vector3f(n).mul((float) rnd.nextGaussian() * 0.07F * scale));
					float w = ws * (sky ? 0.16F : 0.095F) * (1.0F - s / (float) count * 0.65F) + 0.014F;
					segs.add(new Seg(new Vector3f(p), q, w, p.length() / speed));
					if (s >= 1 && s < count - 1 && rnd.nextFloat() < 0.5F) branch(rnd, q, u, v, ang, len / count, w * 0.6F, speed, 2 + rnd.nextInt(2));
					if (s == 1) marks[0] = new Vector3f(q);
					if (s == 3) marks[1] = new Vector3f(q);
					p = q;
				}
				rings.add(marks);
			}
			// arcs entre branches voisines : l'effet "vitre brisée"
			for (int i = 0; i < rings.size(); i++) {
				Vector3f[] a = rings.get(i), b = rings.get((i + 1) % rings.size());
				for (int r = 0; r < 2; r++) {
					if (rnd.nextFloat() < 0.25F) continue;
					Vector3f mid = new Vector3f(a[r]).add(b[r]).mul(0.5F);
					mid.add(new Vector3f(mid).normalize().mul((float) rnd.nextGaussian() * 0.12F * scale));
					float w = ws * (sky ? 0.08F : 0.05F) + 0.012F;
					float ap = a[r].length() / speed + 1.5F;
					segs.add(new Seg(new Vector3f(a[r]), mid, w, ap));
					segs.add(new Seg(mid, new Vector3f(b[r]), w, ap + 0.5F));
				}
			}
			// éclats translucides
			int count = sky ? 30 : (int) (14 + scale * 10);
			for (int i = 0; i < count; i++) {
				float ang = rnd.nextFloat() * Mth.TWO_PI;
				float r = L * (0.15F + rnd.nextFloat() * 0.75F);
				Vector3f p = dir(u, v, ang).mul(r);
				float size = scale * (0.08F + rnd.nextFloat() * 0.2F) * (sky ? 1.6F : 1.0F);
				Vector3f e1 = dir(u, v, rnd.nextFloat() * Mth.TWO_PI).mul(size);
				Vector3f e2 = dir(u, v, rnd.nextFloat() * Mth.TWO_PI).mul(size * 0.8F).add(new Vector3f(n).mul(size * 0.3F));
				Vector3f vel = new Vector3f(p).normalize().mul(0.015F + rnd.nextFloat() * 0.025F)
						.add(new Vector3f(n).mul((rnd.nextFloat() - 0.3F) * 0.04F)).mul(sky ? 1.5F : 1.0F);
				shards.add(new Shard(p, vel, e1, e2, (rnd.nextFloat() - 0.5F) * 0.3F, r / speed + 1));
			}
		}

		private void branch(Random rnd, Vector3f from, Vector3f u, Vector3f v, float ang, float step, float w, float speed, int n2) {
			float a = ang + (rnd.nextBoolean() ? 1 : -1) * (0.5F + rnd.nextFloat() * 0.5F);
			Vector3f p = new Vector3f(from);
			for (int s = 0; s < n2; s++) {
				a += (float) rnd.nextGaussian() * 0.25F;
				Vector3f q = new Vector3f(p).add(dir(u, v, a).mul(step * (0.5F + rnd.nextFloat() * 0.4F)));
				segs.add(new Seg(new Vector3f(p), q, w * (1.0F - s * 0.3F), p.length() / speed));
				p = q;
			}
		}

		private static Vector3f dir(Vector3f u, Vector3f v, float ang) {
			return new Vector3f(u).mul(Mth.cos(ang)).add(new Vector3f(v).mul(Mth.sin(ang)));
		}

		@Override
		void tick(ClientLevel level, float age, boolean far) {
			if (far || age > spread + 6) return;
			var rnd = level.getRandom();
			// paillettes de verre le long des fissures qui se propagent
			for (int i = 0; i < (sky ? 2 : 1); i++) {
				Seg s = segs.get(rnd.nextInt(segs.size()));
				if (s.appear() > age || nearCamera(pos.x + s.b().x, pos.y + s.b().y, pos.z + s.b().z)) continue;
				level.addParticle(ParticleTypes.END_ROD, pos.x + s.b().x, pos.y + s.b().y, pos.z + s.b().z,
						n.x * 0.02 + rnd.nextGaussian() * 0.01, n.y * 0.02 + rnd.nextGaussian() * 0.01, n.z * 0.02 + rnd.nextGaussian() * 0.01);
			}
		}

		@Override
		void render(Ctx c, float age) {
			float fade = age < life - 18 ? 1.0F : Math.max(0.0F, (life - age) / 18.0F);
			Vector3f o = c.rel(pos);
			float pulse = 1.0F + 0.25F * Math.max(0.0F, 1.0F - age / 10.0F);
			c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(GuraMesh.GLOW), (pose, vc) -> {
				for (Seg s : segs) {
					if (age < s.appear()) continue;
					float g = Mth.clamp((age - s.appear()) / 2.5F, 0.0F, 1.0F);
					Vector3f a = new Vector3f(s.a()).add(o);
					Vector3f b = new Vector3f(s.b()).sub(s.a()).mul(g).add(s.a()).add(o);
					Vector3f d = new Vector3f(b).sub(a);
					if (d.lengthSquared() < 1.0E-6F) continue;
					Vector3f side = new Vector3f(d).cross(n).normalize();
					float w = s.w() * pulse;
					// halo bleuté, cœur blanc, épaisseur (ruban perpendiculaire au plan)
					// halo bleuté (plat, large) puis vraie poutre 3D : cœur blanc épais, visible sous tous les angles
					GuraMesh.ribbon(vc, pose, a, b, side, w * 3.6F, w * 3.0F, GuraMesh.argb(0.3F * fade, 0xB8D8FF), GuraMesh.argb(0.22F * fade, 0xB8D8FF), n);
					GuraMesh.beam(vc, pose, a, b, w * 1.1F, w * 0.85F, GuraMesh.argb(fade, 0xFFFFFF), GuraMesh.argb(0.95F * fade, 0xFFFFFF));
					GuraMesh.beam(vc, pose, a, b, w * 1.9F, w * 1.5F, GuraMesh.argb(0.35F * fade, 0xDDEEFF), GuraMesh.argb(0.28F * fade, 0xDDEEFF));
				}
			});
			c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(GuraMesh.SHARD), (pose, vc) -> {
				for (Shard s : shards) {
					if (age < s.appear()) continue;
					float t = age - s.appear();
					float a = Math.min(1.0F, t / 3.0F) * fade * 0.75F;
					Vector3f p = new Vector3f(s.v()).mul(t).add(s.p()).add(o);
					Quaternionf q = new Quaternionf().rotateAxis(s.spin() * t, n);
					Vector3f e1 = new Vector3f(s.e1()).rotate(q), e2 = new Vector3f(s.e2()).rotate(q);
					// éclat de verre épais : faces translucides, tranches lumineuses
					GuraMesh.prism(vc, pose, new Vector3f(p).add(e1), new Vector3f(p).add(e2), new Vector3f(p).sub(e1).sub(e2), n,
							scale * (sky ? 0.09F : 0.05F), GuraMesh.argb(a, 0xDDEEFF), GuraMesh.argb(Math.min(1.0F, a * 1.3F), 0xFFFFFF));
				}
			});
			c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(GuraMesh.RING), (pose, vc) -> {
				// ondulation de l'air autour de l'impact
				float r = scale * (sky ? 2.5F : 0.7F) + age * scale * (sky ? 0.12F : 0.06F);
				GuraMesh.ring(vc, pose, o, n, r * 0.6F, r, GuraMesh.argb(0.22F * fade, 0xD8E8FF), 40, age * 0.05F, 0.12F, age);
			});
			if (age < 8) {
				float f = 1.0F - age / 8.0F;
				c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(GuraMesh.HALO), (pose, vc) ->
						GuraMesh.billboard(vc, pose, o, scale * (sky ? 3.0F : 0.9F) * (1.0F + age * 0.25F), GuraMesh.argb(f, 0xFFFFFF), c.camRot, 0.0F));
			}
		}
	}

	/** Onde qui file droit devant (Fracture de l'air) : anneaux successifs, lignes de vitesse. */
	static final class ShockTravel extends Fx {
		final Vector3f dir;
		final float range;

		ShockTravel(double born, Vec3 pos, Vector3f dir, float range) {
			super(born, 26, pos);
			this.dir = dir;
			this.range = range;
		}

		float head(float age) {
			return range * sm(age / 16.0F);
		}

		@Override
		void tick(ClientLevel level, float age, boolean far) {
			if (age > 16 || far) return;
			var rnd = level.getRandom();
			float d = head(age);
			Vec3 h = pos.add(dir.x * d, dir.y * d, dir.z * d);
			for (int i = 0; i < 3; i++) {
				level.addParticle(ParticleTypes.CLOUD, h.x + rnd.nextGaussian() * 0.8, h.y + rnd.nextGaussian() * 0.8, h.z + rnd.nextGaussian() * 0.8,
						dir.x * 0.3, dir.y * 0.3, dir.z * 0.3);
			}
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(h.x), Mth.floor(h.z));
			if (h.y - y < 3.0) {
				BlockState st = level.getBlockState(BlockPos.containing(h.x, y - 1, h.z));
				if (!st.isAir()) {
					for (int i = 0; i < 3; i++) {
						level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, st), h.x + rnd.nextGaussian(), y + 0.1, h.z + rnd.nextGaussian(), 0, 0.2, 0);
					}
				}
			}
		}

		@Override
		void render(Ctx c, float age) {
			Vector3f o = c.rel(pos);
			c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(GuraMesh.RING), (pose, vc) -> {
				for (int j = 0; j < 7; j++) {
					float d = head(age - j * 1.6F);
					if (age - j * 1.6F <= 0) continue;
					float k = Mth.clamp((age - j * 1.6F) / 22.0F, 0.0F, 1.0F);
					float a = (1.0F - k) * (1.0F - j * 0.12F);
					float r = 1.4F + d * 0.11F + j * 0.15F;
					Vector3f cc = new Vector3f(dir).mul(d).add(o);
					GuraMesh.ring(vc, pose, cc, dir, r * 0.62F, r, GuraMesh.argb(a, 0xF4FAFF), 40, j * 0.8F + age * 0.1F, 0.05F, age);
				}
			});
			if (age < 20) {
				float a = 1.0F - age / 20.0F;
				float d = head(age);
				c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(GuraMesh.GLOW), (pose, vc) -> {
					Vector3f u = new Vector3f(), v = new Vector3f();
					GuraMesh.basis(dir, u, v);
					for (int i = 0; i < 8; i++) {
						float ang = i * Mth.TWO_PI / 8 + 0.3F;
						Vector3f off = new Vector3f(u).mul(Mth.cos(ang)).add(new Vector3f(v).mul(Mth.sin(ang))).mul(1.1F + d * 0.08F);
						Vector3f a0 = new Vector3f(dir).mul(Math.max(0.0F, d - 4.0F)).add(off).add(o);
						Vector3f a1 = new Vector3f(dir).mul(d).add(off).add(o);
						Vector3f side = new Vector3f(dir).cross(off).normalize();
						GuraMesh.ribbon(vc, pose, a0, a1, side, 0.02F, 0.09F, GuraMesh.argb(0.0F, 0xFFFFFF), GuraMesh.argb(0.6F * a, 0xFFFFFF), off);
					}
				});
			}
		}
	}

	/**
	 * Fissures du terrain : branches irrégulières et ramifiées qui suivent le relief, se propagent depuis l'impact,
	 * morceaux de sol qui se soulèvent puis retombent, roches projetées, poussière. Rien n'est modifié dans le monde.
	 */
	static final class GroundCrack extends Fx {
		record Seg(Vector3f a, Vector3f b, float w, float appear) {}
		record Slab(Vector3f p, float half, float rise, Quaternionf tilt, BlockTex tex, float appear, int light) {}
		record Rock(Vector3f p, Vector3f v, float half, Vector3f spinAxis, float spin, BlockTex tex, float appear, int light) {}

		float wobble = 0.32F;
		final float radius;
		final List<Seg> segs = new ArrayList<>();
		final List<Slab> slabs = new ArrayList<>();
		final List<Rock> rocks = new ArrayList<>();
		final boolean[] dusted;

		/** @param line null = fissures en étoile autour du centre ; sinon fissures droit devant dans cette direction (onde frontale). */
		GroundCrack(double born, ClientLevel level, Vec3 pos, float radius, int seed, Vector3f line) {
			super(born, line != null ? 140 : 120, pos);
			this.radius = radius;
			Random rnd = new Random(seed);
			if (line != null) {
				// même vitesse que l'onde du serveur : la fissure avance avec elle
				this.wobble = 0.16F;
				float speed = radius / (GuraState.CRACK_WAVE_END - GuraState.CRACK_HIT);
				float base = (float) Math.atan2(line.z, line.x);
				for (float off : new float[] {-0.13F, 0.0F, 0.13F}) {
					walk(level, rnd, 0, 0, base + off + (rnd.nextFloat() - 0.5F) * 0.08F, radius * (0.8F + rnd.nextFloat() * 0.2F), true, speed, 0);
				}
			} else {
				float speed = radius / 13.0F;
				int mains = 7 + rnd.nextInt(5);
				for (int i = 0; i < mains; i++) {
					float ang = i * Mth.TWO_PI / mains + (rnd.nextFloat() - 0.5F) * 0.6F;
					float len = radius * (0.55F + rnd.nextFloat() * 0.5F);
					walk(level, rnd, 0, 0, ang, len, true, speed, 0);
				}
			}
			dusted = new boolean[segs.size()];
			int slabCount = Math.min(40, (int) (radius * 2.6F));
			for (int i = 0; i < slabCount && !segs.isEmpty(); i++) {
				Seg s = segs.get(rnd.nextInt(segs.size()));
				if (s.b().x * s.b().x + s.b().z * s.b().z < 6.25F) continue;          // rien sur le lanceur
				Vector3f side = new Vector3f(s.b()).sub(s.a()).cross(0, 1, 0).normalize();
				if (!Float.isFinite(side.x)) side.set(1, 0, 0);
				Vector3f p = new Vector3f(s.b()).add(side.mul((rnd.nextBoolean() ? 1 : -1) * (0.4F + rnd.nextFloat() * 0.5F)));
				float half = 0.2F + rnd.nextFloat() * 0.25F;
				float rise = (0.25F + rnd.nextFloat() * 0.9F) * Mth.clamp(radius / 10.0F, 0.6F, 1.6F);
				Quaternionf tilt = new Quaternionf().rotateXYZ((rnd.nextFloat() - 0.5F) * 0.8F, rnd.nextFloat() * 3.0F, (rnd.nextFloat() - 0.5F) * 0.8F);
				Vec3 w = pos.add(p.x, p.y - 0.5F, p.z);
				slabs.add(new Slab(p, half, rise, tilt, texAt(level, w), s.appear(), light(level, w.add(0, 1.5, 0))));
			}
			int rockCount = Math.min(28, (int) (radius * 1.8F));
			for (int i = 0; i < rockCount && !segs.isEmpty(); i++) {
				Seg s = segs.get(rnd.nextInt(segs.size()));
				if (s.b().x * s.b().x + s.b().z * s.b().z < 6.25F) continue;
				Vector3f out = new Vector3f(s.b().x, 0, s.b().z);
				if (out.lengthSquared() > 1.0E-4F) out.normalize();
				Vector3f v = new Vector3f(out).mul(0.04F + rnd.nextFloat() * 0.1F).add(0, 0.28F + rnd.nextFloat() * 0.3F, 0);
				Vec3 w = pos.add(s.b().x, s.b().y - 0.5F, s.b().z);
				rocks.add(new Rock(new Vector3f(s.b()), v, 0.06F + rnd.nextFloat() * 0.14F,
						new Vector3f(rnd.nextFloat() - 0.5F, rnd.nextFloat() - 0.5F, rnd.nextFloat() - 0.5F).normalize(), 0.2F + rnd.nextFloat() * 0.4F,
						texAt(level, w), s.appear(), light(level, w.add(0, 1.5, 0))));
			}
		}

		/** Une branche de fissure (et ses ramifications) qui suit la surface du terrain. */
		private void walk(ClientLevel level, Random rnd, float x, float z, float ang, float len, boolean main, float speed, int depth) {
			Vector3f p = surface(level, x, z);
			float done = 0;
			while (done < len && segs.size() < 260) {
				ang += (float) rnd.nextGaussian() * wobble;
				float step = 0.7F + rnd.nextFloat() * 0.7F;
				x += Mth.cos(ang) * step;
				z += Mth.sin(ang) * step;
				Vector3f q = surface(level, x, z);
				float dist = (float) Math.sqrt(x * x + z * z);
				float w = (main ? 0.6F : 0.32F) * (1.0F - Math.min(0.75F, dist / radius * 0.75F)) * Mth.clamp(radius / 9.0F, 0.6F, 1.6F);
				if (!wet(level, x, z)) segs.add(new Seg(p, q, w, dist / speed));   // l'eau ne se fissure pas
				if (depth < 2 && rnd.nextFloat() < (main ? 0.32F : 0.15F)) {
					walk(level, rnd, x, z, ang + (rnd.nextBoolean() ? 1 : -1) * (0.5F + rnd.nextFloat() * 0.6F), (len - done) * (0.3F + rnd.nextFloat() * 0.3F), false, speed, depth + 1);
				}
				p = q;
				done += step;
			}
		}

		private boolean wet(ClientLevel level, float x, float z) {
			int wx = Mth.floor(pos.x + x), wz = Mth.floor(pos.z + z);
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, wx, wz);
			return !level.getFluidState(new BlockPos(wx, y - 1, wz)).isEmpty();
		}

		/** Point de surface (relatif au centre), juste au-dessus du sol. */
		private Vector3f surface(ClientLevel level, float x, float z) {
			int wx = Mth.floor(pos.x + x), wz = Mth.floor(pos.z + z);
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, wx, wz);
			double yy = Math.abs(y - pos.y) > 4.0 ? pos.y : y;
			return new Vector3f(x, (float) (yy - pos.y) + 0.03F, z);
		}

		/** Vraie texture du bloc de terrain à cet endroit (avec la teinte de l'herbe / du feuillage du biome). */
		private static BlockTex texAt(ClientLevel level, Vec3 w) {
			BlockPos bp = BlockPos.containing(w);
			BlockState st = level.getBlockState(bp);
			if (st.isAir() || !st.getFluidState().isEmpty()) {
				bp = bp.below();
				st = level.getBlockState(bp);
			}
			if (st.isAir() || !st.getFluidState().isEmpty()) st = net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState();
			return BlockTex.of(st, level, bp);
		}

		@Override
		void tick(ClientLevel level, float age, boolean far) {
			var rnd = level.getRandom();
			for (int i = 0; i < segs.size(); i++) {
				Seg s = segs.get(i);
				if (dusted[i] || age < s.appear()) continue;
				dusted[i] = true;
				if (far && i % 4 != 0) continue;
				double x = pos.x + s.b().x, y = pos.y + s.b().y, z = pos.z + s.b().z;
				BlockState st = level.getBlockState(BlockPos.containing(x, y - 0.5, z));
				if (!st.isAir()) {
					level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, st), x, y + 0.1, z, rnd.nextGaussian() * 0.05, 0.25, rnd.nextGaussian() * 0.05);
				}
				if (nearCamera(x, y, z)) continue;
				if (rnd.nextInt(3) == 0) level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, x, y + 0.1, z, 0, 0.03, 0);
				if (rnd.nextInt(4) == 0) level.addParticle(ParticleTypes.POOF, x, y + 0.2, z, 0, 0.05, 0);
			}
		}

		@Override
		void render(Ctx c, float age) {
			float fade = age < life - 30 ? 1.0F : Math.max(0.0F, (life - age) / 30.0F);
			Vector3f o = c.rel(pos);
			Vector3f up = new Vector3f(0, 1, 0);
			// trait blanc seul (sans bord sombre), émissif et pleinement éclairé (flatRibbon) : jamais grisé
			c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(GuraMesh.GROUND_CRACK), (pose, vc) -> {
				for (Seg s : segs) {
					if (age < s.appear()) continue;
					float g = Mth.clamp((age - s.appear()) / 2.0F, 0.0F, 1.0F);
					Vector3f a = new Vector3f(s.a()).add(o);
					Vector3f b = new Vector3f(s.b()).sub(s.a()).mul(g).add(s.a()).add(o);
					Vector3f side = new Vector3f(b).sub(a).cross(up);
					if (side.lengthSquared() < 1.0E-6F) continue;
					side.normalize();
					GuraMesh.flatRibbon(vc, pose, a, b, side, s.w(), s.w() * 0.8F, GuraMesh.argb(fade, 0xFFFFFF), GuraMesh.argb(fade, 0xFFFFFF));
				}
			});
			// lumière sismique au fond des fissures (s'éteint peu à peu)
			float glow = Math.max(0.0F, 1.0F - age / 50.0F) * fade;
			if (glow > 0.01F) {
				c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(GuraMesh.GLOW), (pose, vc) -> {
					for (Seg s : segs) {
						if (age < s.appear()) continue;
						float g = Mth.clamp((age - s.appear()) / 2.0F, 0.0F, 1.0F);
						Vector3f a = new Vector3f(s.a()).add(o).add(0, 0.01F, 0);
						Vector3f b = new Vector3f(s.b()).sub(s.a()).mul(g).add(s.a()).add(o).add(0, 0.01F, 0);
						Vector3f side = new Vector3f(b).sub(a).cross(up);
						if (side.lengthSquared() < 1.0E-6F) continue;
						side.normalize();
						GuraMesh.ribbon(vc, pose, a, b, side, s.w() * 0.35F, s.w() * 0.3F, GuraMesh.argb(0.8F * glow, 0xEAF4FF), GuraMesh.argb(0.7F * glow, 0xEAF4FF), up);
					}
				});
			}
			if (c.far) return;
			c.col.submitCustomGeometry(c.ps, GuraMesh.blockType(), (pose, vc) -> {
				for (Slab s : slabs) {
					if (age < s.appear()) continue;
					float t = age - s.appear();
					float h = s.rise() * (t < 6 ? sm(t / 6.0F) * (1.0F + 0.15F * Mth.sin(t * 0.9F)) : 1.0F);
					float sink = age > life - 28 ? sm((age - (life - 28)) / 24.0F) : 0.0F;
					float lift = h * (1.0F - sink) - s.half() * 0.6F;
					if (lift + s.half() < -0.1F) continue;
					Vector3f p = new Vector3f(s.p()).add(o).add(0, lift, 0);
					if (p.lengthSquared() < 2.5F) continue;                              // collé à la caméra : masqué
					GuraMesh.blockCube(vc, pose, p, s.half(), s.tilt(), s.tex().sprite(), s.tex().tint(), s.light());
				}
				for (Rock r : rocks) {
					float t = age - r.appear();
					if (t < 0 || t > 40) continue;
					Vector3f p = new Vector3f(r.v()).mul(t).add(0, -0.5F * 0.045F * t * t, 0).add(r.p());
					if (p.y < r.p().y - 0.6F) continue;
					Quaternionf q = new Quaternionf().rotateAxis(r.spin() * t, r.spinAxis());
					GuraMesh.blockCube(vc, pose, p.add(o), r.half(), q, r.tex().sprite(), r.tex().tint(), r.light());
				}
			});
		}
	}

	/** Onde à 360° : coque translucide qui s'étend, anneaux à plusieurs hauteurs, poussière au sol. */
	static final class ShockDome extends Fx {
		final float maxR;

		ShockDome(double born, Vec3 pos, float maxR) {
			super(born, 26, pos);
			this.maxR = maxR;
		}

		float r(float age) {
			return maxR * (1.0F - (float) Math.pow(1.0F - Math.min(1.0F, age / 16.0F), 2.0F));
		}

		@Override
		void tick(ClientLevel level, float age, boolean far) {
			if (age > 16) return;
			var rnd = level.getRandom();
			float r = r(age);
			for (int i = 0; i < (far ? 2 : 6); i++) {
				double a = rnd.nextDouble() * Mth.TWO_PI;
				double x = pos.x + Math.cos(a) * r, z = pos.z + Math.sin(a) * r;
				if (nearCamera(x, pos.y, z)) continue;
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
				if (Math.abs(y - pos.y) > 5) continue;
				level.addParticle(ParticleTypes.POOF, x, y + 0.1, z, Math.cos(a) * 0.12, 0.02, Math.sin(a) * 0.12);
			}
		}

		@Override
		void render(Ctx c, float age) {
			float k = Math.min(1.0F, age / 18.0F);
			float a = 1.0F - k;
			float r = r(age);
			Vector3f o = c.rel(pos);
			c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(GuraMesh.SPHERE), (pose, vc) ->
					GuraMesh.sphere(vc, pose, o, r, GuraMesh.argb(0.38F * a, 0xE2EEFF), 24, 14, age * 0.03F, age * 0.05F, 0.03F, age));
			c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(GuraMesh.RING), (pose, vc) -> {
				Vector3f up = new Vector3f(0, 1, 0);
				int segs = Math.min(96, 32 + (int) (r * 4));
				GuraMesh.ring(vc, pose, o, up, r * 0.86F, r * 1.04F, GuraMesh.argb(a, 0xFFFFFF), segs, 0.0F, 0.04F, age);
				for (int i = 1; i <= 2; i++) {
					float h = r * 0.42F * i;
					float rr = (float) Math.sqrt(Math.max(0.0F, r * r - h * h));
					GuraMesh.ring(vc, pose, new Vector3f(o).add(0, h, 0), up, rr * 0.85F, rr, GuraMesh.argb(a * 0.7F, 0xEEF6FF), segs, i, 0.04F, age);
					GuraMesh.ring(vc, pose, new Vector3f(o).add(0, -h * 0.5F, 0), up, rr * 0.85F, rr, GuraMesh.argb(a * 0.4F, 0xEEF6FF), segs, -i, 0.04F, age);
				}
				GuraMesh.ring(vc, pose, o, new Vector3f(Mth.cos(age * 0.1F), 0, Mth.sin(age * 0.1F)), r * 0.9F, r, GuraMesh.argb(a * 0.5F, 0xFFFFFF), segs, 0.0F, 0.04F, age);
			});
		}
	}

	/** Impact d'une vague : écume qui s'étale, éclaboussures massives. */
	static final class Splash extends Fx {
		final float scale;

		Splash(double born, Vec3 pos, float scale) {
			super(born, 44, pos);
			this.scale = scale;
		}

		@Override
		void tick(ClientLevel level, float age, boolean far) {
			if (age > 8) return;
			var rnd = level.getRandom();
			for (int i = 0; i < (far ? 6 : 40); i++) {
				double a = rnd.nextDouble() * Mth.TWO_PI, r = rnd.nextDouble() * scale;
				level.addParticle(ParticleTypes.SPLASH, pos.x + Math.cos(a) * r, pos.y + 0.2, pos.z + Math.sin(a) * r,
						Math.cos(a) * 0.3, 0.6 + rnd.nextDouble() * 0.6, Math.sin(a) * 0.3);
			}
			for (int i = 0; i < (far ? 2 : 10); i++) {
				double a = rnd.nextDouble() * Mth.TWO_PI, r = rnd.nextDouble() * scale * 0.8;
				level.addParticle(ParticleTypes.CLOUD, pos.x + Math.cos(a) * r, pos.y + 0.5 + rnd.nextDouble() * 3, pos.z + Math.sin(a) * r,
						Math.cos(a) * 0.15, 0.12, Math.sin(a) * 0.15);
			}
		}

		@Override
		void render(Ctx c, float age) {
			float k = age / life;
			float a = 1.0F - k;
			float r = scale * (0.4F + 1.3F * sm(age / 20.0F));
			Vector3f o = c.rel(pos).add(0, 0.12F, 0);
			c.col.submitCustomGeometry(c.ps, RenderTypes.entityTranslucent(GuraMesh.FOAM), (pose, vc) -> {
				GuraMesh.ring(vc, pose, o, new Vector3f(0, 1, 0), r * 0.55F, r, GuraMesh.argb(0.9F * a, 0xFFFFFF), 48, age * 0.02F, 0.08F, age);
				GuraMesh.ring(vc, pose, o, new Vector3f(0, 1, 0), 0.0F, r * 0.55F, GuraMesh.argb(0.6F * a, 0xF0F8FF), 48, -age * 0.02F, 0.05F, age);
			});
		}
	}

	// ------------------------------------------------------------------ vagues du Tsunami

	/**
	 * Vagues géantes : maillage incurvé (dos en pente, crête, lèvre qui s'enroule vers l'avant, face concave), plus haute
	 * au centre, deux couches d'eau, crête d'écume, ondulations. Même position que la zone de collision du serveur
	 * (GuraState.waveFront / waveHeight).
	 */
	static final class Waves {
		/** Profil de la vague (avant, haut), en hauteurs de vague : du pied arrière à la crête, la lèvre, puis la face avant. */
		private static final float[][] KEYS = {
				{-1.9F, 0.0F}, {-1.3F, 0.28F}, {-0.75F, 0.62F}, {-0.3F, 0.9F}, {0.05F, 1.02F}, {0.38F, 0.98F}, {0.62F, 0.82F},
				{0.72F, 0.62F}, {0.62F, 0.5F}, {0.45F, 0.42F}, {0.32F, 0.3F}, {0.22F, 0.12F}, {0.18F, -0.05F}};
		/** Subdivisions entre deux points clés : profil lissé (Catmull-Rom), lèvre bien ronde. */
		private static final int SUB = 3;
		private static final float[][] PROFILE = smooth(KEYS, SUB);
		private static final int LAT = 36;
		/** Débris emportés par chaque vague : de vrais blocs (bois, pierre, briques, terre, feuillage) qui tournoient. */
		private static final int DEBRIS = 28;
		private static final BlockState[] DEBRIS_BLOCKS = {
				net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState(), net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS.defaultBlockState(),
				net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState(), net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState(),
				net.minecraft.world.level.block.Blocks.STONE_BRICKS.defaultBlockState(), net.minecraft.world.level.block.Blocks.BRICKS.defaultBlockState(),
				net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState(), net.minecraft.world.level.block.Blocks.SAND.defaultBlockState(),
				net.minecraft.world.level.block.Blocks.OAK_LEAVES.defaultBlockState()};

		private static float[][] smooth(float[][] k, int sub) {
			float[][] out = new float[(k.length - 1) * sub + 1][2];
			for (int i = 0; i < k.length - 1; i++) {
				float[] p0 = k[Math.max(0, i - 1)], p1 = k[i], p2 = k[i + 1], p3 = k[Math.min(k.length - 1, i + 2)];
				for (int s = 0; s < sub; s++) {
					float t = s / (float) sub, t2 = t * t, t3 = t2 * t;
					for (int d = 0; d < 2; d++) {
						out[i * sub + s][d] = 0.5F * (2 * p1[d] + (-p0[d] + p2[d]) * t + (2 * p0[d] - 5 * p1[d] + 4 * p2[d] - p3[d]) * t2
								+ (-p0[d] + 3 * p1[d] - 3 * p2[d] + p3[d]) * t3);
					}
				}
			}
			out[out.length - 1] = k[k.length - 1].clone();
			return out;
		}

		static void render(Ctx c, GuraState s, float t) {
			float h = s.waveHeight(t);
			if (h < 0.05F) return;
			float curl = t > GuraState.TSU_CRASH ? sm((t - GuraState.TSU_CRASH) / 12.0F) : 0.0F;
			for (int side = -1; side <= 1; side += 2) {
				double[] w = s.waveFront(side, t);
				Vector3f move = new Vector3f((float) w[2], 0, (float) w[3]);
				Vector3f lat = new Vector3f(-move.z, 0, move.x);
				Vector3f base = c.rel(w[0], s.oy() - 0.6, w[1]);
				float halfW = (float) GuraState.TSU_HALF_WIDTH * Math.min(1.2F, s.power());
				int light = light(c.level, new Vec3(w[0], s.oy() + h, w[1]));
				Vector3f[][] grid = grid(base, move, lat, h, halfW, t, curl, 1.0F, 0.0F);
				Vector3f[][] mid = grid(base, move, lat, h * 0.93F, halfW * 0.97F, t + 4.0F, curl, 0.94F, -0.4F);
				Vector3f[][] inner = grid(base, move, lat, h * 0.84F, halfW * 0.93F, t + 9.0F, curl, 0.86F, -0.9F);
				c.col.submitCustomGeometry(c.ps, RenderTypes.entityTranslucent(GuraMesh.WATER), (pose, vc) -> {
					// plusieurs couches d'eau : bleu profond au cœur, eau plus claire en surface
					sheet(vc, pose, inner, 0, PROFILE.length - 1, GuraMesh.argb(0.7F, 0x5E86C2), t * 0.015F, light);
					sheet(vc, pose, mid, 0, PROFILE.length - 1, GuraMesh.argb(0.55F, 0x9CC2EE), t * 0.022F, light);
					sheet(vc, pose, grid, 0, PROFILE.length - 1, GuraMesh.argb(0.82F, 0xFFFFFF), t * 0.03F, light);
				});
				// débris arrachés aux côtes et aux maisons, qui tournoient dans la vague
				if (!c.far && t > GuraState.TSU_MOVE) {
					Random rnd = new Random(s.seed() * 31L + side);
					c.col.submitCustomGeometry(c.ps, GuraMesh.blockType(), (pose, vc) -> {
						for (int i = 0; i < DEBRIS; i++) {
							float fl = rnd.nextFloat() * 1.8F - 0.9F;
							int j = 3 * SUB + rnd.nextInt(PROFILE.length - 5 * SUB);
							float size = 0.25F + rnd.nextFloat() * 0.6F;
							BlockState bs = DEBRIS_BLOCKS[rnd.nextInt(DEBRIS_BLOCKS.length)];
							BlockTex tex = BlockTex.of(bs);
							int tint = bs.is(net.minecraft.tags.BlockTags.LEAVES) ? 0xFF5A9A3A : tex.tint();
							Vector3f axis = new Vector3f(rnd.nextFloat() - 0.5F, rnd.nextFloat() - 0.5F, rnd.nextFloat() - 0.5F).normalize();
							float spin = 0.15F + rnd.nextFloat() * 0.25F;
							float drift = (float) Math.sin(t * 0.07F + i) * 0.4F;
							int li = Mth.clamp((int) ((fl + 1.0F) * 0.5F * LAT), 0, LAT);
							Vector3f p = new Vector3f(grid[li][j]).lerp(grid[li][Math.min(PROFILE.length - 1, j + 1)], 0.5F + drift)
									.add(new Vector3f(move).mul(0.4F));
							GuraMesh.blockCube(vc, pose, p, size * 0.5F, new Quaternionf().rotateAxis(spin * t, axis), tex.sprite(), tint, light);
						}
					});
				}
				// écume : crête et lèvre, un peu au-dessus de l'eau
				Vector3f[][] foam = grid(base, move, lat, h * 1.02F, halfW * 0.98F, t, curl, 1.03F, 0.05F);
				c.col.submitCustomGeometry(c.ps, RenderTypes.entityTranslucent(GuraMesh.FOAM), (pose, vc) -> {
					sheet(vc, pose, foam, 3 * SUB, 8 * SUB, GuraMesh.argb(0.95F, 0xFFFFFF), t * 0.05F, light);
					// écume au pied de la face avant
					for (int i = 0; i < LAT; i++) {
						Vector3f a = grid[i][PROFILE.length - 1], b = grid[i + 1][PROFILE.length - 1];
						GuraMesh.ribbon(vc, pose, new Vector3f(a).add(new Vector3f(move).mul(0.6F)).add(0, 0.55F, 0),
								new Vector3f(b).add(new Vector3f(move).mul(0.6F)).add(0, 0.55F, 0), new Vector3f(move), 2.0F, 2.0F,
								GuraMesh.argb(0.8F, 0xFFFFFF), GuraMesh.argb(0.8F, 0xFFFFFF), new Vector3f(0, 1, 0));
					}
				});
			}
		}

		/** Points du maillage : [latéral][profil]. */
		private static Vector3f[][] grid(Vector3f base, Vector3f move, Vector3f lat, float h, float halfW, float t, float curl,
				float scale, float back) {
			Vector3f[][] g = new Vector3f[LAT + 1][PROFILE.length];
			for (int i = 0; i <= LAT; i++) {
				float l = (i / (float) LAT * 2.0F - 1.0F) * halfW;
				float e = 1.0F - (float) Math.pow(Math.abs(l) / halfW, 3);
				float hf = h * (0.35F + 0.65F * e);
				float bulge = 1.2F * (1.0F - (l / halfW) * (l / halfW)) + back;
				for (int j = 0; j < PROFILE.length; j++) {
					float along = PROFILE[j][0], up = PROFILE[j][1];
					float kj = j / (float) SUB;                                   // position en points clés (0..12)
					if (kj >= 4.0F && kj <= 10.0F) {
						// la lèvre s'enroule vers l'avant en s'abattant (avec une transition douce)
						float wgt = Mth.clamp((kj - 4.0F), 0.0F, 1.0F) * Mth.clamp((10.0F - kj), 0.0F, 1.0F);
						along += curl * 0.7F * (kj <= 7.0F ? 1.0F : 0.6F) * wgt;
						up -= curl * 0.35F * (kj - 4.0F) / 5.0F * wgt;
					}
					float ripple = 0.06F * Mth.sin(t * 0.35F + l * 0.6F + kj * 0.7F) * (kj > 2 && kj < 10 ? 1.0F : 0.3F);
					float a = (along * Math.max(2.0F, hf * 0.9F) + bulge) * scale;
					float y = (up + ripple) * hf * scale;
					g[i][j] = new Vector3f(base).add(new Vector3f(move).mul(a)).add(new Vector3f(lat).mul(l)).add(0, y, 0);
				}
			}
			return g;
		}

		private static void sheet(com.mojang.blaze3d.vertex.VertexConsumer vc, PoseStack.Pose pose, Vector3f[][] g, int j0, int j1,
				int color, float scroll, int light) {
			for (int i = 0; i < LAT; i++) {
				float u0 = i / (float) LAT * 3.0F + scroll, u1 = (i + 1) / (float) LAT * 3.0F + scroll;
				for (int j = j0; j < j1; j++) {
					float v0 = (j - j0) / (float) (j1 - j0), v1 = (j + 1 - j0) / (float) (j1 - j0);
					Vector3f a = g[i][j], b = g[i + 1][j], cc = g[i + 1][j + 1], d = g[i][j + 1];
					Vector3f n = new Vector3f(b).sub(a).cross(new Vector3f(d).sub(a));
					if (n.lengthSquared() < 1.0E-8F) n.set(0, 1, 0);
					n.normalize();
					GuraMesh.v(vc, pose, a.x, a.y, a.z, color, u0, v0, n.x, n.y, n.z, light);
					GuraMesh.v(vc, pose, b.x, b.y, b.z, color, u1, v0, n.x, n.y, n.z, light);
					GuraMesh.v(vc, pose, cc.x, cc.y, cc.z, color, u1, v1, n.x, n.y, n.z, light);
					GuraMesh.v(vc, pose, d.x, d.y, d.z, color, u0, v1, n.x, n.y, n.z, light);
				}
			}
		}
	}
}
