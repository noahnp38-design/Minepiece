package minepiece.noah.client.sword.tech;

import java.util.ArrayList;
import java.util.List;

import minepiece.noah.client.gura.GuraMesh;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Petits éléments des effets d'épéiste, simulés côté client : étincelles de métal (traits tirés dans le sens de la
 * vitesse), braises, bouffées de poussière (teinte du sol, éclairage du lieu), flammes, éclats de terrain (cubes avec la
 * vraie texture du bloc, qui rebondissent), lignes de vent (course).
 */
final class FxParticles {
	private FxParticles() {}

	enum Kind { SPARK, EMBER, DUST, FLAME, DEBRIS, WIND }

	static final class P {
		final Kind kind;
		double x, y, z, px, py, pz;
		double vx, vy, vz;
		int age;
		final int life;
		final float size;
		final int color;
		final int cell;
		final float spin;
		final Vector3f axis;
		TextureAtlasSprite sprite;
		int tint = -1, light = FxDraw.FULL;
		float brightness = 1.0F;

		P(Kind kind, Vec3 at, Vec3 v, int life, float size, int color, RandomSource r) {
			this.kind = kind;
			this.x = this.px = at.x;
			this.y = this.py = at.y;
			this.z = this.pz = at.z;
			this.vx = v.x;
			this.vy = v.y;
			this.vz = v.z;
			this.life = life;
			this.size = size;
			this.color = color;
			this.cell = r.nextInt(4);
			this.spin = (r.nextFloat() - 0.5F) * 0.6F;
			this.axis = new Vector3f(r.nextFloat() - 0.5F, r.nextFloat() - 0.5F, r.nextFloat() - 0.5F).normalize();
		}
	}

	static final List<P> ALL = new ArrayList<>();
	private static final int MAX = 1400;

	static void add(P p) {
		if (ALL.size() >= MAX) ALL.remove(0);
		ALL.add(p);
	}

	// ------------------------------------------------------------------ créations

	static void sparks(Vec3 at, Vector3f dir, int count, float speed, float spread, RandomSource r) {
		for (int i = 0; i < count; i++) {
			Vec3 v = cone(dir, spread, r).scale(speed * (0.5 + r.nextFloat()));
			add(new P(Kind.SPARK, at, v, 5 + r.nextInt(7), 0.045F + r.nextFloat() * 0.03F, r.nextFloat() < 0.3F ? 0xFFFFFF : 0xFFE08A, r));
		}
	}

	static void embers(Vec3 at, float radius, int count, int color, RandomSource r) {
		for (int i = 0; i < count; i++) {
			Vec3 p = at.add((r.nextFloat() - 0.5) * radius * 2, (r.nextFloat() - 0.5) * radius, (r.nextFloat() - 0.5) * radius * 2);
			Vec3 v = new Vec3((r.nextFloat() - 0.5) * 0.08, 0.03 + r.nextFloat() * 0.08, (r.nextFloat() - 0.5) * 0.08);
			add(new P(Kind.EMBER, p, v, 14 + r.nextInt(14), 0.05F + r.nextFloat() * 0.05F, color, r));
		}
	}

	static void flames(Vec3 at, float radius, int count, float size, int color, RandomSource r) {
		for (int i = 0; i < count; i++) {
			Vec3 p = at.add((r.nextFloat() - 0.5) * radius * 2, (r.nextFloat() - 0.3) * radius, (r.nextFloat() - 0.5) * radius * 2);
			Vec3 v = new Vec3((r.nextFloat() - 0.5) * 0.04, 0.05 + r.nextFloat() * 0.06, (r.nextFloat() - 0.5) * 0.04);
			add(new P(Kind.FLAME, p, v, 8 + r.nextInt(8), size * (0.7F + r.nextFloat() * 0.6F), color, r));
		}
	}

	static void dust(ClientLevel level, Vec3 at, float radius, int count, float speed, RandomSource r) {
		int ground = groundColor(level, at);
		for (int i = 0; i < count; i++) {
			float a = r.nextFloat() * Mth.TWO_PI;
			float d = radius * (0.3F + 0.7F * r.nextFloat());
			Vec3 p = at.add(Mth.cos(a) * d, 0.15 + r.nextFloat() * 0.3, Mth.sin(a) * d);
			Vec3 v = new Vec3(Mth.cos(a) * speed * (0.5 + r.nextFloat()), 0.02 + r.nextFloat() * 0.05, Mth.sin(a) * speed * (0.5 + r.nextFloat()));
			P q = new P(Kind.DUST, p, v, 18 + r.nextInt(16), 0.5F + r.nextFloat() * 0.5F, FxDraw.mix(ground, 0xD9D2C4, 0.45F), r);
			q.brightness = brightness(level, p);
			add(q);
		}
	}

	static void debris(ClientLevel level, Vec3 at, float radius, int count, float speed, RandomSource r) {
		debris(level, at, radius, count, speed, 1.0F, r);
	}

	/** Éclats du bloc du sol ; {@code scale} multiplie leur taille. */
	static void debris(ClientLevel level, Vec3 at, float radius, int count, float speed, float scale, RandomSource r) {
		BlockState st = groundBlock(level, at);
		if (st == null) return;
		TextureAtlasSprite sprite = GuraMesh.sprite(st);
		for (int i = 0; i < count; i++) {
			float a = r.nextFloat() * Mth.TWO_PI;
			Vec3 p = at.add(Mth.cos(a) * radius * r.nextFloat(), 0.1, Mth.sin(a) * radius * r.nextFloat());
			Vec3 v = new Vec3(Mth.cos(a) * speed * (0.4 + r.nextFloat()), 0.25 + r.nextFloat() * 0.3, Mth.sin(a) * speed * (0.4 + r.nextFloat()));
			P q = new P(Kind.DEBRIS, p, v, 26 + r.nextInt(16), (0.07F + r.nextFloat() * 0.09F) * scale, -1, r);
			q.sprite = sprite;
			q.light = GuraFxLight.light(level, p);
			add(q);
		}
	}

	/** Lignes de vent autour du corps, emportées vers l'arrière (course, élan). */
	static void wind(Vec3 at, Vector3f back, int count, int color, RandomSource r) {
		for (int i = 0; i < count; i++) {
			Vec3 p = at.add((r.nextFloat() - 0.5) * 1.4, r.nextFloat() * 1.8, (r.nextFloat() - 0.5) * 1.4);
			Vec3 v = new Vec3(back.x, back.y, back.z).scale(0.25 + r.nextFloat() * 0.2);
			add(new P(Kind.WIND, p, v, 4 + r.nextInt(3), 0.04F, color, r));
		}
	}

	static Vec3 cone(Vector3f dir, float spread, RandomSource r) {
		Vector3f d = new Vector3f(dir).normalize();
		Vector3f rnd = new Vector3f(r.nextFloat() - 0.5F, r.nextFloat() - 0.5F, r.nextFloat() - 0.5F).mul(2 * spread);
		d.add(rnd).normalize();
		return new Vec3(d.x, d.y, d.z);
	}

	static BlockState groundBlock(ClientLevel level, Vec3 at) {
		BlockPos.MutableBlockPos bp = BlockPos.containing(at.x, at.y + 0.2, at.z).mutable();
		for (int k = 0; k < 5; k++) {
			BlockState s = level.getBlockState(bp);
			if (!s.isAir() && !s.getCollisionShape(level, bp).isEmpty()) return s;
			bp.move(0, -1, 0);
		}
		return null;
	}

	static int groundColor(ClientLevel level, Vec3 at) {
		BlockState s = groundBlock(level, at);
		if (s == null) return 0xC9BFAE;
		int c = s.getMapColor(level, BlockPos.containing(at)).col;
		return c == 0 ? 0xC9BFAE : c;
	}

	static float brightness(ClientLevel level, Vec3 at) {
		BlockPos p = BlockPos.containing(at);
		int sky = level.getBrightness(LightLayer.SKY, p) - level.getSkyDarken(), block = level.getBrightness(LightLayer.BLOCK, p);
		return 0.25F + 0.75F * Math.max(0, Math.max(sky, block)) / 15.0F;
	}

	/** Éclairage d'un cube (lumière du bloc et du ciel au point). */
	static final class GuraFxLight {
		static int light(ClientLevel level, Vec3 at) {
			BlockPos p = BlockPos.containing(at);
			return level.getBrightness(LightLayer.BLOCK, p) << 4 | level.getBrightness(LightLayer.SKY, p) << 20;
		}
	}

	// ------------------------------------------------------------------ simulation

	static void tick(ClientLevel level) {
		for (P p : ALL) {
			p.px = p.x;
			p.py = p.y;
			p.pz = p.z;
			p.age++;
			switch (p.kind) {
				case SPARK -> {
					p.vy -= 0.04;
					p.vx *= 0.9;
					p.vy *= 0.9;
					p.vz *= 0.9;
				}
				case EMBER -> {
					p.vy += 0.004;
					p.vx += Mth.sin(p.age * 0.7F + p.spin * 10) * 0.006;
					p.vx *= 0.94;
					p.vz *= 0.94;
				}
				case DUST -> {
					p.vx *= 0.86;
					p.vz *= 0.86;
					p.vy = p.vy * 0.9 + 0.004;
				}
				case FLAME -> {
					p.vy += 0.006;
					p.vx *= 0.9;
					p.vz *= 0.9;
				}
				case DEBRIS -> {
					p.vy -= 0.05;
					BlockPos below = BlockPos.containing(p.x, p.y + p.vy - p.size, p.z);
					if (!level.getBlockState(below).getCollisionShape(level, below).isEmpty() && p.vy < 0) {
						p.vy *= -0.3;
						p.vx *= 0.6;
						p.vz *= 0.6;
					}
				}
				case WIND -> {}
			}
			p.x += p.vx;
			p.y += p.vy;
			p.z += p.vz;
		}
		ALL.removeIf(p -> p.age >= p.life);
	}

	static void draw(FxDraw d) {
		if (ALL.isEmpty()) return;
		float pt = d.partial;
		List<P> sparks = new ArrayList<>(), soft = new ArrayList<>(), dust = new ArrayList<>(), flames = new ArrayList<>(), blocks = new ArrayList<>();
		for (P p : ALL) {
			switch (p.kind) {
				case SPARK, WIND -> sparks.add(p);
				case EMBER -> soft.add(p);
				case DUST -> dust.add(p);
				case FLAME -> flames.add(p);
				case DEBRIS -> blocks.add(p);
			}
		}
		if (!sparks.isEmpty()) {
			d.add(FxDraw.STREAK, (pose, vc) -> {
				for (P p : sparks) {
					Vector3f head = pos(d, p, pt);
					float k = p.kind == Kind.WIND ? 3.5F : 1.6F;
					Vector3f tail = new Vector3f(head).sub((float) p.vx * k, (float) p.vy * k, (float) p.vz * k);
					float a = 1.0F - FxDraw.sm((p.age + pt) / p.life);
					int col = p.kind == Kind.SPARK ? FxDraw.mix(p.color, 0xFF7A20, (p.age + pt) / p.life) : p.color;
					FxDraw.line(vc, pose, tail, head, p.size, p.size, FxDraw.argb(a * (p.kind == Kind.WIND ? 0.45F : 1.0F), col),
							FxDraw.argb(a * (p.kind == Kind.WIND ? 0.45F : 1.0F), col), 0, 1, 0, 1);
				}
			});
		}
		if (!soft.isEmpty()) {
			d.add(FxDraw.GLOW, (pose, vc) -> {
				for (P p : soft) {
					float a = 1.0F - FxDraw.sm((p.age + pt) / p.life);
					d.billboard(vc, pose, pos(d, p, pt), p.size, FxDraw.argb(a, p.color), 0, 0, 0, 1, 1);
				}
			});
		}
		if (!dust.isEmpty()) {
			// du plus loin au plus près (translucide)
			dust.sort((a, b) -> Double.compare(dist(d, b), dist(d, a)));
			d.add(FxDraw.DUST, (pose, vc) -> {
				for (P p : dust) {
					float t = (p.age + pt) / p.life;
					float a = 0.55F * FxDraw.sm(t * 6) * (1.0F - FxDraw.sm(t));
					float s = p.size * (0.6F + 1.4F * FxDraw.sm(t * 1.5F));
					int c = FxDraw.mix(0x000000, p.color, p.brightness);
					float[] uv = FxDraw.cell(p.cell);
					d.billboard(vc, pose, pos(d, p, pt), s, FxDraw.argb(a, c), p.spin * p.age, uv[0], uv[1], uv[2], uv[3]);
				}
			});
		}
		if (!flames.isEmpty()) {
			d.add(FxDraw.FLAME, (pose, vc) -> {
				for (P p : flames) {
					float t = (p.age + pt) / p.life;
					float a = FxDraw.sm(t * 5) * (1.0F - FxDraw.sm(t));
					float[] uv = FxDraw.cell(p.cell + p.age / 3);
					Vector3f c = pos(d, p, pt);
					d.billboard(vc, pose, c, p.size * (1.0F - 0.3F * t), FxDraw.argb(a * 0.85F, p.color), 0, uv[0], uv[1], uv[2], uv[3]);
					d.billboard(vc, pose, c, p.size * 0.55F, FxDraw.argb(a * 0.9F, 0xFFF2B0), 0, uv[0], uv[1], uv[2], uv[3]);
				}
			});
		}
		if (!blocks.isEmpty()) {
			d.block((pose, vc) -> {
				for (P p : blocks) {
					if (p.sprite == null) continue;
					float t = (p.age + pt) / p.life;
					float shrink = 1.0F - FxDraw.sm((t - 0.8F) / 0.2F);
					Vector3f c = pos(d, p, pt);
					shrink *= FxDraw.sm((c.length() - 0.6F) / 1.2F);   // un éclat qui frôle l'objectif (cinématique) ne remplit pas l'écran
					if (shrink <= 0.01F) continue;
					Quaternionf q = new Quaternionf().rotateAxis(p.spin * (p.age + pt), p.axis);
					GuraMesh.blockCube(vc, pose, c, p.size * shrink, q, p.sprite, 0xFFFFFFFF, p.light);
				}
			});
		}
	}

	private static Vector3f pos(FxDraw d, P p, float pt) {
		return new Vector3f((float) (Mth.lerp(pt, p.px, p.x) - d.cam.x), (float) (Mth.lerp(pt, p.py, p.y) - d.cam.y),
				(float) (Mth.lerp(pt, p.pz, p.z) - d.cam.z));
	}

	private static double dist(FxDraw d, P p) {
		double dx = p.x - d.cam.x, dy = p.y - d.cam.y, dz = p.z - d.cam.z;
		return dx * dx + dy * dy + dz * dz;
	}

	static void clear() {
		ALL.clear();
	}
}
