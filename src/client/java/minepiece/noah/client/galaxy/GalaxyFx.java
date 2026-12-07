package minepiece.noah.client.galaxy;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import minepiece.noah.MinePiece;
import minepiece.noah.client.gura.GuraMesh;
import minepiece.noah.client.haki.lightning.HakiLightningRenderer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Impact au sol du Galaxy Impact, dessiné par chaque client à partir du même message du serveur (même graine : même
 * impact pour tous) :
 * <ul>
 *   <li>flash blanc et doré, éclairs du Roi qui courent au sol depuis le centre ;</li>
 *   <li>dôme d'énergie blanc et doré, en partie transparent (rayon 30, hauteur 18 au plus), liseré doré ;</li>
 *   <li>anneaux d'onde blancs et dorés qui s'élargissent en suivant le relief ;</li>
 *   <li>sol qui éclate : centre fendu, grandes fissures qui rougeoient puis noircissent, plaques de terrain soulevées
 *       (copies VISUELLES des vrais blocs du sol) ;</li>
 *   <li>débris cubiques aux vraies textures des blocs, projetés en balistique (plusieurs tailles, rebonds) ;</li>
 *   <li>vague de poussière au front de l'onde et nuage qui monte au centre, teints de la couleur du sol.</li>
 * </ul>
 * Le monde n'est jamais modifié ici (le cratère, optionnel, est creusé par le serveur). Nombre de débris, de bouffées et
 * d'éclairs plafonné ; moins de détails loin de la caméra. Textures : tools/blender/make_galaxy_style.py.
 */
public final class GalaxyFx {
	static final Identifier DOME = MinePiece.id("textures/fx/galaxy/dome.png");
	static final Identifier CRACK = MinePiece.id("textures/fx/galaxy/crack.png");
	static final Identifier CRACK_GLOW = MinePiece.id("textures/fx/galaxy/crack_glow.png");
	static final Identifier FLASH = MinePiece.id("textures/fx/galaxy/flash.png");
	static final Identifier ORB = MinePiece.id("textures/fx/galaxy/orb.png");
	static final Identifier RAYS = MinePiece.id("textures/fx/galaxy/rays.png");
	static final Identifier FISSURE = MinePiece.id("textures/fx/galaxy/fissure.png");

	private static final int WHITE = GalaxyCasterFx.IMP_WHITE, GOLD = GalaxyCasterFx.IMP_GOLD, ORANGE = GalaxyCasterFx.IMP_ORANGE,
			BRONZE = GalaxyCasterFx.IMP_BRONZE;
	/** Dôme (ticks) : montée, pleine lumière, fin ; hauteur maximale (blocs). */
	private static final float DOME_GROW = 6.0F, DOME_HOLD = 12.0F, DOME_END = 28.0F, DOME_MAX_H = 18.0F;
	/** Fissures (ticks) : fin des fissures sombres, du cœur rougeoyant, de la lueur des failles, du terrain soulevé. */
	private static final float CRACK_END = 240.0F, GLOW_END = 45.0F, FISSURE_GLOW_END = 80.0F, LIFT_END = 230.0F;
	/** Les grandes fissures filent vers l'extérieur à cette vitesse (blocs / tick), jusqu'à REACH fois le rayon du dôme. */
	private static final float CRACK_SPEED = 5.0F, REACH = 1.3F;
	/** Grille du relief sous le centre fendu (cellules par côté). */
	private static final int GRID = 20;
	private static final int MAX_DEBRIS = 320, MAX_PUFFS = 420;

	/** Grande fissure : points (décalage depuis l'impact), hauteur du sol (NaN = trou), demi-largeur, côté, distance, u. */
	private static final class Fissure {
		final int n;
		final float[] x, z, y, w, sx, sz, d, u;
		final boolean main;

		Fissure(int n, boolean main) {
			this.n = n;
			this.main = main;
			x = new float[n];
			z = new float[n];
			y = new float[n];
			w = new float[n];
			sx = new float[n];
			sz = new float[n];
			d = new float[n];
			u = new float[n];
		}
	}

	/** Plaque de terrain soulevée : copie d'un vrai bloc du sol, qui sort de terre en basculant puis s'y renfonce. */
	private static final class Slab {
		final MovingBlockRenderState state;
		final double x, y, z;
		/** Axe de bascule (horizontal), angle (degrés, signé), hauteur, rotation propre, échelle, retard (ticks). */
		final float ax, az, tilt, rise, yaw, sx, sy, sz, delay;

		Slab(MovingBlockRenderState state, double x, double y, double z, float ax, float az, float tilt, float rise, float yaw,
				float sx, float sy, float sz, float delay) {
			this.state = state;
			this.x = x;
			this.y = y;
			this.z = z;
			this.ax = ax;
			this.az = az;
			this.tilt = tilt;
			this.rise = rise;
			this.yaw = yaw;
			this.sx = sx;
			this.sy = sy;
			this.sz = sz;
			this.delay = delay;
		}
	}

	/** Débris cubique (vraie texture d'un bloc) projeté en balistique : gravité, rebonds amortis, puis repos. */
	private static final class Debris {
		final TextureAtlasSprite sprite;
		final int tint;
		final float half, spin;
		final Vector3f axis;
		final Impact im;
		final double floor;
		final int life;
		double x, y, z, xo, yo, zo, vx, vy, vz;
		float angle, angleO;
		int age, light;
		boolean resting;

		Debris(BlockState state, Impact im, double floor, double x, double y, double z, double vx, double vy, double vz, float half,
				Random r) {
			this.sprite = GuraMesh.sprite(state);
			this.tint = state.is(BlockTags.LEAVES) ? 0xFF5A9A3A : 0xFFFFFFFF;
			this.im = im;
			this.floor = floor;
			this.x = this.xo = x;
			this.y = this.yo = y;
			this.z = this.zo = z;
			this.vx = vx;
			this.vy = vy;
			this.vz = vz;
			this.half = half;
			this.axis = new Vector3f(r.nextFloat() - 0.5F, r.nextFloat() - 0.5F, r.nextFloat() - 0.5F).normalize();
			this.spin = (0.15F + r.nextFloat() * 0.35F) * (r.nextBoolean() ? 1 : -1);
			this.life = 60 + r.nextInt(50);
		}
	}

	/** Bouffée de poussière (vague au front de l'onde, nuage du centre) : grossit en dérivant, puis se dissipe. */
	private record Puff(double x, double y, double z, double vx, double vy, double vz, float s0, float s1, int color, long born,
			float life, float roll) {}

	private static final class Impact {
		final double x, y, z;
		final float radius, crackRadius, reach;
		final long born;
		final Random rnd;
		final float spin;
		/** Hauteur du sol (y du dessus du bloc) et bloc du dessus, par case autour du centre ; NaN / null = rien de plein. */
		final float[] heights;
		final BlockState[] tops;
		final int half;
		final List<Fissure> fissures = new ArrayList<>();
		final List<Slab> slabs = new ArrayList<>();
		/** Couleur de la poussière (couleur du sol, éclaircie). */
		int dust = 0xC8B89A;

		Impact(double x, double y, double z, float radius, long seed, long born) {
			this.x = x;
			this.y = y;
			this.z = z;
			this.radius = radius;
			this.crackRadius = Math.min(radius * 0.4F, 12.0F);
			this.reach = radius * REACH;
			this.born = born;
			this.rnd = new Random(seed);
			this.spin = rnd.nextFloat() * Mth.TWO_PI;
			this.half = Mth.ceil(reach) + 2;
			int n = 2 * half + 1;
			this.heights = new float[n * n];
			this.tops = new BlockState[n * n];
		}

		int cell(double wx, double wz) {
			int ix = Mth.floor(wx) - Mth.floor(x) + half, iz = Mth.floor(wz) - Mth.floor(z) + half;
			int n = 2 * half + 1;
			return ix < 0 || iz < 0 || ix >= n || iz >= n ? -1 : iz * n + ix;
		}

		float height(double wx, double wz) {
			int k = cell(wx, wz);
			return k < 0 ? Float.NaN : heights[k];
		}

		BlockState top(double wx, double wz) {
			int k = cell(wx, wz);
			return k < 0 ? null : tops[k];
		}
	}

	private static final List<Impact> IMPACTS = new ArrayList<>();
	private static final List<Debris> DEBRIS = new ArrayList<>();
	private static final List<Puff> PUFFS = new ArrayList<>();
	private static long flashAt = Long.MIN_VALUE;
	private static float flashStrength;
	private static boolean flashInside;

	private GalaxyFx() {}

	static void clear() {
		IMPACTS.clear();
		DEBRIS.clear();
		PUFFS.clear();
		flashAt = Long.MIN_VALUE;
	}

	/** Impact reçu du serveur : relevé du relief, fissures, plaques, débris, éclairs (même graine pour tous), éclat. */
	static void impact(double x, double y, double z, float radius, long seed, long now, int owner) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		Impact im = new Impact(x, y, z, radius, seed, now);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		int n = 2 * im.half + 1;
		for (int iz = 0; iz < n; iz++) {
			for (int ix = 0; ix < n; ix++) {
				int bx = Mth.floor(x) - im.half + ix, bz = Mth.floor(z) - im.half + iz;
				float h = Float.NaN;
				BlockState top = null;
				for (int by = Mth.floor(y) + 10; by >= Mth.floor(y) - 12; by--) {
					BlockState s = level.getBlockState(m.set(bx, by, bz));
					if (s.isSolid() && !level.getBlockState(m.move(0, 1, 0)).isSolid()) {
						h = by + 1.0F;
						top = s;
						break;
					}
				}
				im.heights[iz * n + ix] = h;
				im.tops[iz * n + ix] = top;
			}
		}
		BlockState center = im.top(x, z);
		if (center != null) {
			int c = center.getMapColor(level, BlockPos.containing(x, y - 0.5, z)).col;
			im.dust = mix(c, 0xD8CCB4, 0.45F);
		}
		buildFissures(im, seed);
		buildSlabs(im, level, seed);
		IMPACTS.add(im);
		Vec3 camPos = mc.gameRenderer.mainCamera().position();
		double d = camPos.distanceTo(new Vec3(x, y, z));
		float detail = d < 120 ? 1.0F : d < 200 ? 0.5F : 0.25F;
		debris(level, im, seed, detail);
		bolts(im, seed, detail);
		if (d < radius * 2.4) {
			flashAt = now;
			flashInside = d < radius;
			flashStrength = flashInside ? 0.9F : (float) (0.3 + 0.5 * (1.0 - (d - radius) / (radius * 1.4)));
		}
	}

	/** Éclat blanc et doré à l'écran (0..1) : total quelques ticks pour qui est dans le dôme, bref ailleurs. */
	static float screenFlash(float partial) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || flashAt == Long.MIN_VALUE) {
			return 0.0F;
		}
		float age = mc.level.getGameTime() - flashAt + partial;
		float hold = 1.0F, len = flashInside ? 7.0F : 5.0F;
		if (age < 0 || age > len) {
			return 0.0F;
		}
		float f = age < 1 ? age : age < hold ? 1.0F : 1.0F - (age - hold) / (len - hold);
		return flashStrength * f * f;   // éclat bref, qui retombe vite : il ne doit pas cacher le dôme
	}

	/** Débris de départ (propulsion du lanceur) : petits cubes du sol projetés autour de lui. */
	static void burst(ClientLevel level, Vec3 at, int count, float radius, float up0, float up1, float size0, float size1, long seed) {
		BlockState st = level.getBlockState(BlockPos.containing(at.x, at.y - 0.5, at.z));
		if (st.isAir() || st.getRenderShape() != RenderShape.MODEL) {
			return;
		}
		Random r = new Random(seed * 41L + 5L);
		for (int i = 0; i < count && DEBRIS.size() < MAX_DEBRIS; i++) {
			double a = r.nextDouble() * Math.PI * 2, d = r.nextDouble() * radius, out = 0.12 + r.nextDouble() * 0.28;
			float half = (size0 + (size1 - size0) * r.nextFloat()) * 0.5F;
			Debris b = new Debris(st, null, at.y, at.x + Math.cos(a) * d, at.y + half + 0.05, at.z + Math.sin(a) * d, Math.cos(a) * out,
					up0 + (up1 - up0) * r.nextDouble(), Math.sin(a) * out, half, r);
			b.light = light(level, at.x, at.y + 0.5, at.z);
			DEBRIS.add(b);
		}
	}

	/** Débris de l'impact : vrais blocs du sol, projetés vers le haut et l'extérieur ; gros près du centre. */
	private static void debris(ClientLevel level, Impact im, long seed, float detail) {
		Random r = new Random(seed * 13L + 11L);
		int count = Math.round(130 * detail);
		for (int i = 0; i < count && DEBRIS.size() < MAX_DEBRIS; i++) {
			double a = r.nextDouble() * Math.PI * 2;
			double f = Math.pow(r.nextDouble(), 1.6);   // plus nombreux près du centre
			double d = 1.0 + f * im.radius * 0.85;
			double px = im.x + Math.cos(a) * d, pz = im.z + Math.sin(a) * d;
			float h = im.height(px, pz);
			BlockState st = im.top(px, pz);
			if (Float.isNaN(h) || st == null || st.getRenderShape() != RenderShape.MODEL || Math.abs(h - im.y) > 8) {
				continue;
			}
			float kind = r.nextFloat();
			float half = kind < 0.6F ? 0.08F + 0.07F * r.nextFloat() : kind < 0.9F ? 0.18F + 0.1F * r.nextFloat() : 0.32F + 0.16F * r.nextFloat();
			double near = 1.0 - f;
			double up = (0.5 + 1.1 * near) * (0.6 + 0.6 * r.nextDouble()) * (half > 0.3F ? 0.75 : 1.0);
			double out = (0.25 + 0.9 * near) * (0.5 + 0.7 * r.nextDouble());
			Debris b = new Debris(st, im, im.y, px, h + half + 0.05, pz, Math.cos(a) * out, up, Math.sin(a) * out, half, r);
			b.light = light(level, px, h + 0.5, pz);
			DEBRIS.add(b);
		}
	}

	/** Éclairs du Roi qui partent du centre de l'impact et courent au sol (10 à 25 blocs), et quelques-uns vers le ciel. */
	private static void bolts(Impact im, long seed, float detail) {
		Random r = new Random(seed * 7L + 3L);
		int n = Math.max(4, Math.round(10 * detail));
		Vec3 c = new Vec3(im.x, im.y + 0.5, im.z);
		for (int i = 0; i < n; i++) {
			float a = im.spin + (i + r.nextFloat() * 0.6F) / n * Mth.TWO_PI;
			double len = 10.0 + r.nextDouble() * 15.0;
			Vec3 to = c.add(Mth.cos(a) * len, 0.6 + r.nextDouble() * 1.2, Mth.sin(a) * len);
			HakiLightningRenderer.between(c, to, 0.3F + 0.15F * r.nextFloat(), 5 + r.nextInt(4), 2.5F, 5, 1.0F, seed * 31L + i);
		}
		for (int i = 0; i < 3; i++) {
			Vec3 d = new Vec3(r.nextDouble() - 0.5, 2.5, r.nextDouble() - 0.5).normalize().scale(8.0 + r.nextDouble() * 7.0);
			HakiLightningRenderer.between(c, c.add(d), 0.25F, 5 + r.nextInt(3), 2.0F, 4, 1.0F, seed * 37L + i);
		}
	}

	private static int light(ClientLevel level, double x, double y, double z) {
		BlockPos p = BlockPos.containing(x, y, z);
		return level.getBrightness(LightLayer.BLOCK, p) << 4 | level.getBrightness(LightLayer.SKY, p) << 20;
	}

	private static int mix(int a, int b, float k) {
		int r = (int) Mth.lerp(k, a >> 16 & 255, b >> 16 & 255), g = (int) Mth.lerp(k, a >> 8 & 255, b >> 8 & 255),
				bl = (int) Mth.lerp(k, a & 255, b & 255);
		return r << 16 | g << 8 | bl;
	}

	/** Tick : poussière au front de l'onde, nuage du centre, débris (balistique), ménage. */
	static void tick(Minecraft mc, long now) {
		ClientLevel level = mc.level;
		Vec3 cam = mc.gameRenderer.mainCamera().position();
		Iterator<Impact> it = IMPACTS.iterator();
		while (it.hasNext()) {
			Impact im = it.next();
			long age = now - im.born;
			if (age > Math.max(CRACK_END, LIFT_END) + 2) {
				it.remove();
				continue;
			}
			if (level == null || age > 14) {
				continue;
			}
			float detail = cam.distanceTo(new Vec3(im.x, im.y, im.z)) < 120 ? 1.0F : 0.4F;
			// vague de poussière : au front de l'onde, au ras du sol, soufflée vers l'extérieur
			float front = im.radius * Math.min(1.0F, (age + 1) / 10.0F);
			int ring = Math.round(12 * detail);
			for (int i = 0; i < ring && PUFFS.size() < MAX_PUFFS; i++) {
				float a = (i + im.rnd.nextFloat()) / ring * Mth.TWO_PI;
				double px = im.x + Mth.cos(a) * front, pz = im.z + Mth.sin(a) * front;
				float h = im.height(px, pz);
				double py = (Float.isNaN(h) ? im.y : h) + 0.8;
				float s0 = 1.6F + im.rnd.nextFloat() * 1.4F;
				PUFFS.add(new Puff(px, py, pz, Mth.cos(a) * 0.22, 0.03 + im.rnd.nextFloat() * 0.05, Mth.sin(a) * 0.22, s0, s0 * 3.2F,
						shade(im.dust, im.rnd), now, 70 + im.rnd.nextInt(45), im.rnd.nextFloat() * Mth.TWO_PI));
			}
			// nuage du centre : monte en colonne puis s'étale
			if (age < 6) {
				for (int i = 0; i < Math.round(6 * detail) && PUFFS.size() < MAX_PUFFS; i++) {
					double a = im.rnd.nextDouble() * Math.PI * 2, d = im.rnd.nextDouble() * 4.0;
					float s0 = 2.5F + im.rnd.nextFloat() * 2.0F;
					PUFFS.add(new Puff(im.x + Math.cos(a) * d, im.y + 1.0, im.z + Math.sin(a) * d, Math.cos(a) * 0.08,
							0.18 + im.rnd.nextDouble() * 0.22, Math.sin(a) * 0.08, s0, s0 * 3.0F, shade(im.dust, im.rnd), now,
							90 + im.rnd.nextInt(40), im.rnd.nextFloat() * Mth.TWO_PI));
				}
			}
			// quelques particules du jeu au front (jamais collées à la caméra : elles boucheraient la vue)
			for (int i = 0; i < 10; i++) {
				float a = (i + im.rnd.nextFloat()) / 10 * Mth.TWO_PI;
				double px = im.x + Mth.cos(a) * front, pz = im.z + Mth.sin(a) * front;
				float h = im.height(px, pz);
				double py = (Float.isNaN(h) ? im.y : h) + 0.2;
				if (cam.distanceToSqr(px, py, pz) > 7.0 * 7.0) {
					level.addParticle(ParticleTypes.POOF, px, py, pz, Mth.cos(a) * 0.6, 0.03 + im.rnd.nextFloat() * 0.1, Mth.sin(a) * 0.6);
				}
			}
		}
		PUFFS.removeIf(p -> now - p.born() > p.life());
		tickDebris(level);
	}

	private static int shade(int rgb, Random r) {
		float k = 0.82F + 0.3F * r.nextFloat();
		int cr = Math.min(255, (int) ((rgb >> 16 & 255) * k)), cg = Math.min(255, (int) ((rgb >> 8 & 255) * k)),
				cb = Math.min(255, (int) ((rgb & 255) * k));
		return cr << 16 | cg << 8 | cb;
	}

	private static void tickDebris(ClientLevel level) {
		Iterator<Debris> it = DEBRIS.iterator();
		while (it.hasNext()) {
			Debris b = it.next();
			b.xo = b.x;
			b.yo = b.y;
			b.zo = b.z;
			b.angleO = b.angle;
			if (++b.age > b.life) {
				it.remove();
				continue;
			}
			if (b.resting) {
				continue;
			}
			b.vy -= 0.06;
			b.vx *= 0.985;
			b.vy *= 0.985;
			b.vz *= 0.985;
			b.x += b.vx;
			b.y += b.vy;
			b.z += b.vz;
			b.angle += b.spin;
			float h = b.im != null ? b.im.height(b.x, b.z) : Float.NaN;
			double ground = Float.isNaN(h) || b.im != null && Math.abs(h - b.im.y) > 10 ? b.floor : h;
			if (b.y - b.half < ground && b.vy < 0) {
				b.y = ground + b.half;
				if (Math.abs(b.vy) < 0.14) {
					b.resting = true;
					b.vx = b.vy = b.vz = 0;
				} else {
					b.vy = -b.vy * 0.32;
					b.vx *= 0.55;
					b.vz *= 0.55;
				}
			}
			if (level != null && b.age % 10 == 0) {
				b.light = light(level, b.x, b.y, b.z);
			}
		}
	}

	// ------------------------------------------------------------------ sol qui éclate (construction)

	/** Grandes fissures en étoile : lignes brisées qui partent près du centre et sortent du dôme, avec des branches. */
	private static void buildFissures(Impact im, long seed) {
		Random r = new Random(seed * 31L + 7L);
		int k = 10 + r.nextInt(3);
		for (int i = 0; i < k; i++) {
			float a = im.spin + (i + (r.nextFloat() - 0.5F) * 0.5F) / k * Mth.TWO_PI;
			float start = im.radius * (0.1F + 0.1F * r.nextFloat());
			float end = im.reach * (0.72F + 0.28F * r.nextFloat());
			grow(im, r, Mth.cos(a) * start, Mth.sin(a) * start, a, end - start, 0.52F + 0.26F * r.nextFloat(), 0);
		}
	}

	private static void grow(Impact im, Random r, float x, float z, float base, float len, float w, int depth) {
		List<float[]> pts = new ArrayList<>();
		pts.add(new float[] {x, z, w});
		float done = 0.0F;
		while (done < len - 0.01F) {
			float seg = Math.min(1.5F + r.nextFloat() * 2.2F, len - done);
			float a = base + (float) r.nextGaussian() * 0.38F;
			x += Mth.cos(a) * seg;
			z += Mth.sin(a) * seg;
			done += seg;
			base = base * 0.72F + a * 0.28F;
			float f = done / len;
			float wf = w * (1.0F - 0.8F * f);
			pts.add(new float[] {x, z, wf});
			if (depth < 2 && f < 0.8F && r.nextFloat() < (depth == 0 ? 0.2F : 0.1F)) {
				float side = (r.nextBoolean() ? 1 : -1) * (0.45F + r.nextFloat() * 0.5F);
				grow(im, r, x, z, a + side, (len - done) * (0.35F + 0.35F * r.nextFloat()), wf * 0.7F, depth + 1);
			}
		}
		// recoupée tous les 0,8 bloc au plus, pour épouser le relief
		List<float[]> fine = new ArrayList<>();
		fine.add(pts.get(0));
		for (int i = 1; i < pts.size(); i++) {
			float[] p0 = pts.get(i - 1), p1 = pts.get(i);
			float dist = Mth.sqrt((p1[0] - p0[0]) * (p1[0] - p0[0]) + (p1[1] - p0[1]) * (p1[1] - p0[1]));
			int steps = Math.max(1, Mth.ceil(dist / 0.8F));
			for (int s = 1; s <= steps; s++) {
				float f = s / (float) steps;
				fine.add(new float[] {Mth.lerp(f, p0[0], p1[0]), Mth.lerp(f, p0[1], p1[1]), Mth.lerp(f, p0[2], p1[2])});
			}
		}
		Fissure fi = new Fissure(fine.size(), depth == 0);
		float u = 0.0F;
		for (int i = 0; i < fi.n; i++) {
			float[] p = fine.get(i);
			fi.x[i] = p[0];
			fi.z[i] = p[1];
			fi.w[i] = p[2];
			fi.d[i] = Mth.sqrt(p[0] * p[0] + p[1] * p[1]);
			if (i > 0) {
				u += Mth.sqrt((p[0] - fi.x[i - 1]) * (p[0] - fi.x[i - 1]) + (p[1] - fi.z[i - 1]) * (p[1] - fi.z[i - 1])) / 2.0F;
			}
			fi.u[i] = u;
			float h = im.height(im.x + p[0], im.z + p[1]);
			fi.y[i] = !Float.isNaN(h) && Math.abs(h - im.y) < 7.0 ? h : Float.NaN;
		}
		for (int i = 0; i < fi.n; i++) {
			// côté = perpendiculaire à la direction moyenne autour du point (bande continue d'un point à l'autre)
			int a = Math.max(0, i - 1), b = Math.min(fi.n - 1, i + 1);
			float dx = fi.x[b] - fi.x[a], dz = fi.z[b] - fi.z[a];
			float l = Mth.sqrt(dx * dx + dz * dz);
			fi.sx[i] = l < 1.0E-4F ? 1.0F : -dz / l;
			fi.sz[i] = l < 1.0E-4F ? 0.0F : dx / l;
		}
		im.fissures.add(fi);
	}

	/**
	 * Plaques de terrain soulevées : au bord du dôme (le sol, repoussé, se dresse et penche vers l'extérieur) et de part et
	 * d'autre des grandes fissures (le bord côté faille se lève). Copies des vrais blocs du sol.
	 */
	private static void buildSlabs(Impact im, ClientLevel level, long seed) {
		Random r = new Random(seed * 17L + 3L);
		int ring = Mth.ceil(Mth.TWO_PI * im.radius / 2.6F);
		for (int i = 0; i < ring; i++) {
			if (r.nextFloat() < 0.3F) {
				continue;
			}
			float a = (i + r.nextFloat() * 0.6F) / ring * Mth.TWO_PI;
			float d = im.radius * (0.9F + r.nextFloat() * 0.24F);
			float ox = Mth.cos(a), oz = Mth.sin(a), tx = -oz, tz = ox;
			boolean high = r.nextFloat() < 0.15F;
			float tilt = -(12.0F + r.nextFloat() * 20.0F), rise = high ? 0.8F + r.nextFloat() * 0.7F : 0.25F + r.nextFloat() * 0.5F;
			float yaw = (r.nextFloat() - 0.5F) * 20.0F, sy = 0.8F + r.nextFloat() * 0.2F;
			int count = high ? 1 : 1 + r.nextInt(3);
			for (int k = 0; k < count; k++) {
				float along = k - (count - 1) * 0.5F;
				slab(im, level, ox * d + tx * along, oz * d + tz * along, tx, tz, tilt + (r.nextFloat() - 0.5F) * 6.0F,
						rise + r.nextFloat() * 0.15F, yaw, 1.0F, sy, 1.0F, d / im.radius * DOME_GROW);
			}
		}
		for (Fissure f : im.fissures) {
			if (!f.main) {
				continue;
			}
			float next = im.radius * 0.35F;
			for (int i = 0; i < f.n; i++) {
				if (f.d[i] < next || Float.isNaN(f.y[i])) {
					continue;
				}
				next = f.d[i] + 2.4F + r.nextFloat() * 2.2F;
				int side = r.nextBoolean() ? 1 : -1;
				float off = (0.7F + r.nextFloat() * 0.4F + f.w[i]) * side;
				float s = 0.9F + r.nextFloat() * 0.2F;
				slab(im, level, f.x[i] + f.sx[i] * off, f.z[i] + f.sz[i] * off, f.sz[i], -f.sx[i], side * (12.0F + r.nextFloat() * 14.0F),
						0.1F + r.nextFloat() * 0.3F, (r.nextFloat() - 0.5F) * 20.0F, s, 0.8F + r.nextFloat() * 0.2F, s,
						f.d[i] / CRACK_SPEED);
			}
		}
	}

	private static void slab(Impact im, ClientLevel level, float ox, float oz, float ax, float az, float tilt, float rise, float yaw,
			float sx, float sy, float sz, float delay) {
		int k = im.cell(im.x + ox, im.z + oz);
		if (k < 0) {
			return;
		}
		float h = im.heights[k];
		BlockState top = im.tops[k];
		if (Float.isNaN(h) || top == null || Math.abs(h - im.y) > 6.0F || top.getRenderShape() != RenderShape.MODEL) {
			return;
		}
		BlockPos cell = BlockPos.containing(im.x + ox, h - 0.5, im.z + oz);
		MovingBlockRenderState s = new MovingBlockRenderState();
		s.randomSeedPos = cell;
		s.blockPos = cell.above();   // éclairé comme l'air au-dessus du sol (sinon ses faces seraient noires)
		s.blockState = top;
		s.biome = level.getBiome(cell);
		s.cardinalLighting = level.cardinalLighting();
		s.lightEngine = level.getLightEngine();
		im.slabs.add(new Slab(s, cell.getX() + 0.5, h - 0.5, cell.getZ() + 0.5, ax, az, tilt, rise, yaw, sx, sy, sz, delay));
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
		for (Impact im : IMPACTS) {
			float age = (float) (now - im.born);
			if (age >= 0) {
				renderImpact(ps, col, cam, camRot, im, age);
			}
		}
		renderDebris(ps, col, cam, partial);
		renderPuffs(ps, col, cam, camRot, now);
	}

	private static void renderImpact(PoseStack ps, SubmitNodeCollector col, Vec3 cam, Quaternionf camRot, Impact im, float age) {
		Vector3f c = new Vector3f((float) (im.x - cam.x), (float) (im.y - cam.y), (float) (im.z - cam.z));
		cracks(ps, col, cam, im, age);
		fissures(ps, col, cam, im, age);
		slabs(ps, col, cam, im, age);
		reliefRings(ps, col, cam, im, age);
		if (age < DOME_END) {
			float grow = 1.0F - (float) Math.pow(1.0F - Math.min(1.0F, age / DOME_GROW), 3.0F);
			float r = im.radius * (0.05F + 0.95F * grow);
			float h = Math.min(DOME_MAX_H, im.radius * 0.6F) * (0.05F + 0.95F * grow);
			float a = Mth.clamp(age / 1.2F, 0.0F, 1.0F);
			float fade = age < DOME_HOLD ? 0.0F : (age - DOME_HOLD) / (DOME_END - DOME_HOLD);
			float ex = c.x / r, ey = c.y / h, ez = c.z / r;
			boolean inside = ex * ex + ey * ey + ez * ez < 1.0F && c.y < 0.5F;
			float uScroll = age * 0.01F;
			// ordre 3 : le dôme passe après les fissures et les anneaux (il n'écrit pas la profondeur) ; ce qui est devant lui
			// (blocs, entités) le cache quand même. Liseré doré sur la silhouette, coque blanche en partie transparente.
			col.order(3).submitCustomGeometry(ps, GuraMesh.glowType(DOME), (pose, vc) -> {
				dome(vc, pose, c, r * 1.025F, h * 1.025F, GOLD, 0.9F * a, 0.0F, uScroll * 1.5F, 0.1F, age, fade, !inside);
				dome(vc, pose, c, r, h, WHITE, a * (inside ? 0.3F : 0.62F), inside ? 0.25F : 0.42F, uScroll, 0.12F, age, fade, !inside);
				dome(vc, pose, c, r * 0.97F, h * 0.97F, ORANGE, 0.22F * a, 0.0F, -uScroll, 0.08F, age, fade, !inside);
			});
			// onde dorée au pied du dôme
			float ringA = Mth.clamp(1.0F - age / 24.0F, 0.0F, 1.0F);
			Vector3f up = new Vector3f(0, 1, 0);
			Vector3f rc = new Vector3f(c).add(0, 0.12F, 0);
			col.submitCustomGeometry(ps, GuraMesh.glowType(GuraMesh.RING), (pose, vc) ->
					GuraMesh.ring(vc, pose, rc, up, r * 0.92F, r * 1.12F, GuraMesh.argb(ringA, GOLD), 96, im.spin, 0.03F, age));
		}
		if (age < 10.0F) {
			float f = 1.0F - age / 10.0F;
			Vector3f fc = new Vector3f(c).add(0, 1.5F, 0);
			float size = im.radius * (0.35F + 0.1F * age);
			col.order(4).submitCustomGeometry(ps, GuraMesh.glowType(FLASH), (pose, vc) -> {
				GuraMesh.billboard(vc, pose, fc, size, GuraMesh.argb(f * 0.9F, GOLD), camRot, im.spin);
				GuraMesh.billboard(vc, pose, fc, size * 0.55F, GuraMesh.argb(f, WHITE), camRot, -im.spin);
			});
		}
	}

	/**
	 * Anneaux d'onde qui s'élargissent depuis le centre en suivant le relief (chaque morceau est posé à la hauteur du sol
	 * sous lui) : bord intérieur blanc, bord extérieur doré, de plus en plus pâles en s'éloignant.
	 */
	private static void reliefRings(PoseStack ps, SubmitNodeCollector col, Vec3 cam, Impact im, float age) {
		float[][] specs = {{0.0F, 3.4F, 2.4F, im.reach}, {3.0F, 2.5F, 1.8F, im.reach * 0.9F}, {7.0F, 1.8F, 1.3F, im.radius * 0.95F}};
		if (age > 40.0F) {
			return;
		}
		col.order(2).submitCustomGeometry(ps, GuraMesh.glowType(GuraMesh.RING), (pose, vc) -> {
			for (float[] s : specs) {
				float a = age - s[0];
				float rad = a * s[1];
				if (a < 0 || rad > s[3] || rad < 1.0F) {
					continue;
				}
				float alpha = 0.95F * (1.0F - rad / s[3]);
				float w = s[2] * (0.6F + 0.4F * rad / s[3]);
				int seg = Mth.clamp(Mth.ceil(Mth.TWO_PI * rad / 0.9F), 24, 240);
				int inner = GuraMesh.argb(alpha, WHITE), outer = GuraMesh.argb(alpha * 0.85F, GOLD);
				for (int i = 0; i < seg; i++) {
					float a0 = i / (float) seg * Mth.TWO_PI + im.spin, a1 = (i + 1) / (float) seg * Mth.TWO_PI + im.spin;
					float r0 = rad - w * 0.5F, r1 = rad + w * 0.5F;
					double x00 = im.x + Mth.cos(a0) * r0, z00 = im.z + Mth.sin(a0) * r0, x01 = im.x + Mth.cos(a0) * r1, z01 = im.z + Mth.sin(a0) * r1;
					double x10 = im.x + Mth.cos(a1) * r0, z10 = im.z + Mth.sin(a1) * r0, x11 = im.x + Mth.cos(a1) * r1, z11 = im.z + Mth.sin(a1) * r1;
					float h0 = im.height(Mth.cos(a0) * rad + im.x, Mth.sin(a0) * rad + im.z);
					float h1 = im.height(Mth.cos(a1) * rad + im.x, Mth.sin(a1) * rad + im.z);
					if (Float.isNaN(h0) || Float.isNaN(h1) || Math.abs(h0 - im.y) > 9 || Math.abs(h1 - im.y) > 9) {
						continue;
					}
					float y0 = (float) (h0 + 0.12 - cam.y), y1 = (float) (h1 + 0.12 - cam.y);
					float u0 = i / (float) seg * 6, u1 = (i + 1) / (float) seg * 6;
					GuraMesh.v(vc, pose, (float) (x00 - cam.x), y0, (float) (z00 - cam.z), inner, u0, 0.0F, 0, 1, 0, GuraMesh.FULL_BRIGHT);
					GuraMesh.v(vc, pose, (float) (x01 - cam.x), y0, (float) (z01 - cam.z), outer, u0, 1.0F, 0, 1, 0, GuraMesh.FULL_BRIGHT);
					GuraMesh.v(vc, pose, (float) (x11 - cam.x), y1, (float) (z11 - cam.z), outer, u1, 1.0F, 0, 1, 0, GuraMesh.FULL_BRIGHT);
					GuraMesh.v(vc, pose, (float) (x10 - cam.x), y1, (float) (z10 - cam.z), inner, u1, 0.0F, 0, 1, 0, GuraMesh.FULL_BRIGHT);
				}
			}
		});
	}

	/** Débris cubiques : un seul envoi, vraies textures de blocs (atlas), interpolés à l'image. */
	private static void renderDebris(PoseStack ps, SubmitNodeCollector col, Vec3 cam, float partial) {
		if (DEBRIS.isEmpty()) {
			return;
		}
		col.submitCustomGeometry(ps, GuraMesh.blockType(), (pose, vc) -> {
			for (Debris b : DEBRIS) {
				double x = Mth.lerp(partial, b.xo, b.x), y = Mth.lerp(partial, b.yo, b.y), z = Mth.lerp(partial, b.zo, b.z);
				double dx = x - cam.x, dy = y - cam.y, dz = z - cam.z;
				if (dx * dx + dy * dy + dz * dz > 160.0 * 160.0) {
					continue;
				}
				float shrink = b.life - b.age < 12 ? Math.max(0.0F, (b.life - b.age - partial) / 12.0F) : 1.0F;
				if (shrink <= 0.0F) {
					continue;
				}
				Quaternionf q = new Quaternionf().rotateAxis(Mth.lerp(partial, b.angleO, b.angle), b.axis);
				GuraMesh.blockCube(vc, pose, new Vector3f((float) dx, (float) dy, (float) dz), b.half * shrink, q, b.sprite, b.tint, b.light);
			}
		});
	}

	/** Poussière : bouffées douces teintes de la couleur du sol, qui grossissent en dérivant puis se dissipent. */
	private static void renderPuffs(PoseStack ps, SubmitNodeCollector col, Vec3 cam, Quaternionf camRot, double now) {
		if (PUFFS.isEmpty()) {
			return;
		}
		col.order(1).submitCustomGeometry(ps, GuraMesh.glowType(ORB), (pose, vc) -> {
			for (Puff p : PUFFS) {
				float age = (float) (now - p.born());
				if (age < 0) {
					continue;
				}
				float f = age / p.life();
				// dérive freinée : la poussière ralentit vite
				double drift = 10.0 * (1.0 - Math.exp(-age / 10.0));
				Vector3f v = new Vector3f((float) (p.x() + p.vx() * drift - cam.x), (float) (p.y() + p.vy() * drift - cam.y),
						(float) (p.z() + p.vz() * drift - cam.z));
				if (v.lengthSquared() < 4.0F) {
					continue;   // jamais collée à la caméra
				}
				float size = p.s0() + (p.s1() - p.s0()) * (1.0F - (1.0F - f) * (1.0F - f));
				float a = 0.42F * Math.min(1.0F, age / 3.0F) * (1.0F - f) * (1.0F - f);
				GuraMesh.billboard(vc, pose, v, size, GuraMesh.argb(a, p.color()), camRot, p.roll() + age * 0.01F);
			}
		});
	}

	/**
	 * Demi-sphère (dôme) de rayon horizontal r et de hauteur h, centrée au sol en c (repère de la caméra). Texture dome.png :
	 * u autour, v du sommet (0) au sol (1). Opacité de chaque sommet : alpha * (face + (1 - face) * bord²), bord = 1 quand la
	 * coque est vue par la tranche. ripple : ondulation de la coque. fade (0..1) : le dôme s'efface depuis le sommet.
	 * outside : faces tournées vers l'extérieur (vu de dehors) ; sinon vers l'intérieur (vu de dedans).
	 */
	private static void dome(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float r, float h, int rgb, float alpha, float face,
			float uScroll, float ripple, float time, float fade, boolean outside) {
		int slices = 48, stacks = 14;
		for (int j = 0; j < stacks; j++) {
			float v0 = (float) j / stacks, v1 = (float) (j + 1) / stacks;
			for (int i = 0; i < slices; i++) {
				float u0 = (float) i / slices, u1 = (float) (i + 1) / slices;
				Vector3f q00 = domePoint(c, r, h, u0, v0, ripple, time), q10 = domePoint(c, r, h, u1, v0, ripple, time);
				Vector3f q11 = domePoint(c, r, h, u1, v1, ripple, time), q01 = domePoint(c, r, h, u0, v1, ripple, time);
				float uu0 = u0 * 3 + uScroll, uu1 = u1 * 3 + uScroll;
				rim(vc, pose, c, q00, rgb, alpha, face, uu0, v0, fade);
				if (outside) {
					rim(vc, pose, c, q10, rgb, alpha, face, uu1, v0, fade);
					rim(vc, pose, c, q11, rgb, alpha, face, uu1, v1, fade);
					rim(vc, pose, c, q01, rgb, alpha, face, uu0, v1, fade);
				} else {
					rim(vc, pose, c, q01, rgb, alpha, face, uu0, v1, fade);
					rim(vc, pose, c, q11, rgb, alpha, face, uu1, v1, fade);
					rim(vc, pose, c, q10, rgb, alpha, face, uu1, v0, fade);
				}
			}
		}
	}

	private static void rim(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, Vector3f q, int rgb, float alpha, float face, float u,
			float v, float fade) {
		Vector3f n = new Vector3f(q).sub(c);
		float nl = n.length();
		float ql = q.length();
		float dot = nl < 1.0E-4F || ql < 1.0E-4F ? 1.0F : Math.abs(n.dot(q)) / (nl * ql);
		float edge = 1.0F - dot;
		float e2 = edge * edge;
		float a = alpha * (face <= 0.0F ? Math.min(1.0F, e2 * e2 * 3.0F) : face + (1.0F - face) * Math.min(1.0F, e2 * 1.6F));
		a *= Mth.clamp((1.0F - fade) * 1.7F - (1.0F - v) * 0.7F, 0.0F, 1.0F);
		// normale vers le haut : lumière pleine partout (avec la vraie normale, le jeu assombrit les flancs : dôme gris)
		GuraMesh.v(vc, pose, q.x, q.y, q.z, GuraMesh.argb(a, rgb), u, v, 0.0F, 1.0F, 0.0F, GuraMesh.FULL_BRIGHT);
	}

	private static Vector3f domePoint(Vector3f c, float r, float h, float u, float v, float ripple, float time) {
		float theta = u * Mth.TWO_PI, phi = v * Mth.HALF_PI;
		float k = 1.0F + ripple * 0.06F * Mth.sin(theta * 7.0F + time * 0.8F) * Mth.sin(phi * 3.0F + time * 0.5F);
		float s = Mth.sin(phi) * k;
		return new Vector3f(c.x + Mth.cos(theta) * s * r, c.y + Mth.cos(phi) * h * k, c.z + Mth.sin(theta) * s * r);
	}

	/** Centre fendu en étoile posé sur le relief : il s'ouvre depuis le centre, rougeoie puis s'efface. */
	private static void cracks(PoseStack ps, SubmitNodeCollector col, Vec3 cam, Impact im, float age) {
		if (age > CRACK_END) {
			return;
		}
		float open = 1.0F - (float) Math.pow(1.0F - Math.min(1.0F, age / 5.0F), 2.0F);
		float size = im.crackRadius * (0.25F + 0.75F * open);
		float dark = age < CRACK_END - 60 ? 1.0F : (CRACK_END - age) / 60.0F;
		float glow = age < 12 ? 1.0F : Math.max(0.0F, 1.0F - (age - 12) / (GLOW_END - 12));
		glow *= 0.85F + 0.15F * Mth.sin(age * 0.9F);
		float g = glow;
		col.submitCustomGeometry(ps, GuraMesh.glowType(CRACK), (pose, vc) -> decal(vc, pose, cam, im, size, GuraMesh.argb(dark, 0xFFFFFF), 0.03F));
		if (g > 0.01F) {
			// ordre 1 : la lueur passe TOUJOURS après le fond sombre ; teinte orange de l'impact
			col.order(1).submitCustomGeometry(ps, GuraMesh.glowType(CRACK_GLOW), (pose, vc) -> decal(vc, pose, cam, im, size, GuraMesh.argb(g, 0xFFC890), 0.045F));
		}
	}

	private static void decal(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, Impact im, float size, int color, float lift) {
		float cs = Mth.cos(im.spin), sn = Mth.sin(im.spin);
		float[] xs = new float[(GRID + 1) * (GRID + 1)], ys = new float[xs.length], zs = new float[xs.length];
		boolean[] ok = new boolean[xs.length];
		for (int j = 0; j <= GRID; j++) {
			for (int i = 0; i <= GRID; i++) {
				float lu = (i / (float) GRID * 2 - 1) * size, lv = (j / (float) GRID * 2 - 1) * size;
				double wx = im.x + lu * cs - lv * sn, wz = im.z + lu * sn + lv * cs;
				float h = im.height(wx, wz);
				int k = j * (GRID + 1) + i;
				ok[k] = !Float.isNaN(h) && Math.abs(h - im.y) < 4.5;
				xs[k] = (float) (wx - cam.x);
				ys[k] = (float) ((ok[k] ? h : im.y) + lift - cam.y);
				zs[k] = (float) (wz - cam.z);
			}
		}
		for (int j = 0; j < GRID; j++) {
			for (int i = 0; i < GRID; i++) {
				int a = j * (GRID + 1) + i, b = a + 1, c = a + GRID + 1, d = c + 1;
				if (!ok[a] || !ok[b] || !ok[c] || !ok[d]) {
					continue;
				}
				float u0 = i / (float) GRID, u1 = (i + 1) / (float) GRID, v0 = j / (float) GRID, v1 = (j + 1) / (float) GRID;
				GuraMesh.v(vc, pose, xs[a], ys[a], zs[a], color, u0, v0, 0, 1, 0, GuraMesh.FULL_BRIGHT);
				GuraMesh.v(vc, pose, xs[c], ys[c], zs[c], color, u0, v1, 0, 1, 0, GuraMesh.FULL_BRIGHT);
				GuraMesh.v(vc, pose, xs[d], ys[d], zs[d], color, u1, v1, 0, 1, 0, GuraMesh.FULL_BRIGHT);
				GuraMesh.v(vc, pose, xs[b], ys[b], zs[b], color, u1, v0, 0, 1, 0, GuraMesh.FULL_BRIGHT);
			}
		}
	}

	/**
	 * Grandes fissures : elles filent du centre vers l'extérieur (CRACK_SPEED), rougeoient d'abord (lueur orange et dorée
	 * au fond de la faille), puis restent noires et s'effacent.
	 */
	private static void fissures(PoseStack ps, SubmitNodeCollector col, Vec3 cam, Impact im, float age) {
		if (age > CRACK_END || im.fissures.isEmpty()) {
			return;
		}
		float front = age * CRACK_SPEED + 3.0F;
		float dark = age < CRACK_END - 60 ? 1.0F : (CRACK_END - age) / 60.0F;
		int ink = GuraMesh.argb(0.97F * dark, 0x0A0707), soot = GuraMesh.argb(0.3F * dark, 0x1C1612);
		float ox = (float) (im.x - cam.x), oy = (float) -cam.y, oz = (float) (im.z - cam.z);
		col.submitCustomGeometry(ps, GuraMesh.glowType(FISSURE), (pose, vc) -> {
			for (Fissure f : im.fissures) {
				strip(vc, pose, f, front, 2.4F, soot, ox, oy + 0.035F, oz);   // sol noirci autour de la faille
				strip(vc, pose, f, front, 1.0F, ink, ox, oy + 0.05F, oz);
			}
		});
		float g = age < 20.0F ? 1.0F : Math.max(0.0F, 1.0F - (age - 20.0F) / (FISSURE_GLOW_END - 20.0F));
		if (g > 0.01F) {
			float flick = g * (0.85F + 0.15F * Mth.sin(age * 1.3F));
			int hot = GuraMesh.argb(0.85F * flick, ORANGE), core = GuraMesh.argb(flick, GOLD), deep = GuraMesh.argb(0.6F * flick, BRONZE);
			col.order(1).submitCustomGeometry(ps, GuraMesh.glowType(GuraMesh.GLOW), (pose, vc) -> {
				for (Fissure f : im.fissures) {
					strip(vc, pose, f, front, 1.5F, deep, ox, oy + 0.06F, oz);
					strip(vc, pose, f, front, 0.8F, hot, ox, oy + 0.065F, oz);
					if (f.main) {
						strip(vc, pose, f, front, 0.32F, core, ox, oy + 0.07F, oz);
					}
				}
			});
		}
	}

	private static void strip(VertexConsumer vc, PoseStack.Pose pose, Fissure f, float front, float widen, int color, float ox, float oy, float oz) {
		for (int i = 0; i + 1 < f.n; i++) {
			if (f.d[i + 1] > front) {
				break;
			}
			if (Float.isNaN(f.y[i]) || Float.isNaN(f.y[i + 1])) {
				continue;
			}
			float w0 = f.w[i] * widen, w1 = f.w[i + 1] * widen;
			float x0 = ox + f.x[i], z0 = oz + f.z[i], y0 = oy + f.y[i];
			float x1 = ox + f.x[i + 1], z1 = oz + f.z[i + 1], y1 = oy + f.y[i + 1];
			GuraMesh.v(vc, pose, x0 + f.sx[i] * w0, y0, z0 + f.sz[i] * w0, color, f.u[i], 0.0F, 0, 1, 0, GuraMesh.FULL_BRIGHT);
			GuraMesh.v(vc, pose, x0 - f.sx[i] * w0, y0, z0 - f.sz[i] * w0, color, f.u[i], 1.0F, 0, 1, 0, GuraMesh.FULL_BRIGHT);
			GuraMesh.v(vc, pose, x1 - f.sx[i + 1] * w1, y1, z1 - f.sz[i + 1] * w1, color, f.u[i + 1], 1.0F, 0, 1, 0, GuraMesh.FULL_BRIGHT);
			GuraMesh.v(vc, pose, x1 + f.sx[i + 1] * w1, y1, z1 + f.sz[i + 1] * w1, color, f.u[i + 1], 0.0F, 0, 1, 0, GuraMesh.FULL_BRIGHT);
		}
	}

	/** Plaques de terrain : sortent de terre (avec un léger rebond) quand l'onde ou la fissure arrive, puis s'y renfoncent. */
	private static void slabs(PoseStack ps, SubmitNodeCollector col, Vec3 cam, Impact im, float age) {
		if (age > LIFT_END) {
			return;
		}
		float sink = age < LIFT_END - 40.0F ? 0.0F : (age - (LIFT_END - 40.0F)) / 40.0F;
		for (Slab s : im.slabs) {
			float a = age - s.delay;
			if (a <= 0.0F) {
				continue;
			}
			double dx = s.x - cam.x, dy = s.y - cam.y, dz = s.z - cam.z;
			if (dx * dx + dy * dy + dz * dz > 140.0 * 140.0) {
				continue;
			}
			float p = (a < 4.0F ? backOut(a / 4.0F) : 1.0F) * (1.0F - sink);
			ps.pushPose();
			ps.translate(dx, dy - 1.05 + (1.05 + s.rise) * p, dz);
			ps.rotate(new Quaternionf().rotateAxis(s.tilt * p * Mth.DEG_TO_RAD, s.ax, 0.0F, s.az));
			ps.rotateDegrees(Axis.YP, s.yaw);
			ps.scale(s.sx, s.sy, s.sz);
			ps.translate(-0.5F, -0.5F, -0.5F);
			col.submitMovingBlock(ps, s.state, 0);
			ps.popPose();
		}
	}

	/** 0 -> 1 avec un léger dépassement (le sol jaillit puis se pose). */
	private static float backOut(float x) {
		float c1 = 1.70158F, c3 = c1 + 1.0F;
		float t = x - 1.0F;
		return 1.0F + c3 * t * t * t + c1 * t * t;
	}

	/**
	 * Poing droit du joueur dans le monde, d'après l'animation (repère du modèle : unités de 1/16, y vers le bas, avant
	 * vers -z ; le rendu du joueur tourne de 180 - corps, retourne x et y, réduit à 0.9375 et descend de 1.501). yaw : cap
	 * du corps (celui du lancer, le corps fait face à la cible).
	 */
	static Vec3 fistWorld(Entity p, float yaw, float t, float partial) {
		float s = 0.9375F;
		float at = Mth.clamp(t, 0.0F, GalaxyImpactAnim.LENGTH - 1);
		Vector3f q = new Vector3f(-GalaxyImpactAnim.fistX(at) / 16.0F * s, (1.501F - GalaxyImpactAnim.fistY(at) / 16.0F) * s,
				GalaxyImpactAnim.fistZ(at) / 16.0F * s);
		q.rotateY((180.0F - yaw) * Mth.DEG_TO_RAD);
		double x = Mth.lerp(partial, p.xo, p.getX()), y = Mth.lerp(partial, p.yo, p.getY()), z = Mth.lerp(partial, p.zo, p.getZ());
		return new Vec3(x + q.x, y + q.y, z + q.z);
	}

	/** Bloc de secours pour les débris quand le sol n'est pas relevé. */
	static BlockState fallback() {
		return Blocks.STONE.defaultBlockState();
	}
}
