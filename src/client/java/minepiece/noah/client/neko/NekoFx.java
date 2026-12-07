package minepiece.noah.client.neko;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import minepiece.noah.client.WadoShake;
import minepiece.noah.client.gura.GuraMesh;
import minepiece.noah.network.NekoFxPayload;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Effets des techniques du Neko Neko no Mi, modèle Léopard (paquets NekoFxPayload) : de l'air comprimé, blanc à reflets
 * cyan pâle (atlas textures/fx/neko/atlas.png, lot trié NekoBatch), et quelques particules du jeu (poussière, coups).
 *  - Bachi : balle d'air lumineuse, traînée, anneaux d'air à la sortie du doigt ; impact : onde et éclat.
 *  - Gaichō : grand oiseau d'air ailes déployées (incliné comme le revers des griffes), croissant d'air et sillage aux
 *    bouts des ailes ; impact : onde, éclat, griffure.
 *  - Madara : chaque coup de doigt laisse une marque ronde (comme une tache de léopard) sur la cible, avec une petite onde ;
 *    léopard : griffures et morsures.
 *  - Rokuōgan : l'air se contracte autour des poings, puis éclair, anneaux de choc qui filent droit devant à travers la
 *    cible, traits du cône, secousse de la caméra.
 */
public final class NekoFx {
	private static final int AIR = 0xFFFFFF;
	private static final int MAX_EFFECTS = 400;
	private static final List<Fx> EFFECTS = new ArrayList<>();
	private static final List<Fx> PENDING = new ArrayList<>();
	private static final NekoBatch BATCH = new NekoBatch();

	private NekoFx() {}

	// ================================================================== réception

	public static void receive(NekoFxPayload p) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		double now = level.getGameTime();
		Vec3 pos = new Vec3(p.x(), p.y(), p.z());
		Vec3 v = new Vec3(p.vx(), p.vy(), p.vz());
		if (v.lengthSqr() < 1.0E-6) {
			v = new Vec3(0, 0, 1);
		}
		v = v.normalize();
		RandomSource r = level.getRandom();
		switch (p.kind()) {
			case NekoFxPayload.BACHI_SHOT -> add(new Bullet(now, pos, v, p.a(), p.b()));
			case NekoFxPayload.BACHI_HIT -> {
				add(new Burst(now, pos, v, 0.8F, 8, false));
				for (int i = 0; i < 6; i++) {
					level.addParticle(ParticleTypes.CRIT, pos.x, pos.y, pos.z, -v.x * 0.3 + (r.nextDouble() - 0.5) * 0.5, (r.nextDouble() - 0.3) * 0.4,
							-v.z * 0.3 + (r.nextDouble() - 0.5) * 0.5);
				}
				if (p.b() > 0.5F) {
					level.addParticle(ParticleTypes.POOF, pos.x, pos.y, pos.z, 0, 0.02, 0);
				}
			}
			case NekoFxPayload.GAICHO -> add(new Blade(now, pos, v, p.a(), p.b(), p.c()));
			case NekoFxPayload.GAICHO_HIT -> {
				add(new Burst(now, pos, v, Math.max(1.0F, p.a()), 10, true));
				level.addParticle(ParticleTypes.SWEEP_ATTACK, pos.x, pos.y, pos.z, 0, 0, 0);
				for (int i = 0; i < 8; i++) {
					level.addParticle(ParticleTypes.CRIT, pos.x, pos.y, pos.z, (r.nextDouble() - 0.5) * 0.8, (r.nextDouble() - 0.2) * 0.5,
							(r.nextDouble() - 0.5) * 0.8);
				}
			}
			case NekoFxPayload.JAB -> {
				add(new Jab(now, pos, v, p.a(), (int) p.c()));
				if (p.b() > 0.5F) {
					for (int i = 0; i < 3; i++) {
						level.addParticle(ParticleTypes.CRIT, pos.x, pos.y, pos.z, -v.x * 0.25 + (r.nextDouble() - 0.5) * 0.3, r.nextDouble() * 0.25,
								-v.z * 0.25 + (r.nextDouble() - 0.5) * 0.3);
					}
				}
			}
			case NekoFxPayload.CLAW -> {
				add(new Claw(now, pos, v, p.a(), p.b() > 0.5F, p.c()));
				level.addParticle(ParticleTypes.CRIT, pos.x, pos.y, pos.z, -v.x * 0.2, 0.15, -v.z * 0.2);
			}
			case NekoFxPayload.ROKU_GRAB -> {
				add(new Grab(now, pos, Math.max(0.4F, p.a())));
			}
			case NekoFxPayload.ROKU_CHARGE -> add(new Charge(now, pos, v));
			case NekoFxPayload.ROKU_BLAST -> {
				// c = 1 : Rokuōgan du léopard (deux pattes avant, corps entier cabré) : onde plus grosse, souffle au sol
				boolean big = p.c() > 0.5F;
				add(new Blast(now, pos, v, p.a(), big ? 1.7F : 1.0F));
				level.addParticle(ParticleTypes.EXPLOSION, pos.x + v.x, pos.y + v.y, pos.z + v.z, 0, 0, 0);
				if (big) {
					// chapelet d'explosions le long de l'onde, devant les pattes (pas autour : la caméra reste dégagée)
					for (int k = 1; k <= 4; k++) {
						double d = 1.0 + k * 0.9;
						level.addParticle(ParticleTypes.EXPLOSION, pos.x + v.x * d + (r.nextDouble() - 0.5) * 0.5, pos.y + v.y * d + (r.nextDouble() - 0.5) * 0.5,
								pos.z + v.z * d + (r.nextDouble() - 0.5) * 0.5, 0, 0, 0);
					}
				}
				int clouds = big ? 36 : 16;
				double push = big ? 1.5 : 1.0, spread = big ? 1.1 : 0.6;
				for (int i = 0; i < clouds; i++) {
					double s = (0.4 + r.nextDouble() * 0.9) * push;
					level.addParticle(ParticleTypes.CLOUD, pos.x + (r.nextDouble() - 0.5) * spread, pos.y + (r.nextDouble() - 0.5) * spread,
							pos.z + (r.nextDouble() - 0.5) * spread, v.x * s + (r.nextDouble() - 0.5) * 0.25, (big ? v.y * s * 0.5 : 0) + (r.nextDouble() - 0.5) * 0.25,
							v.z * s + (r.nextDouble() - 0.5) * 0.25);
				}
				if (big) {
					groundBlast(level, r, pos);
				}
				if (mc.player != null && mc.player.position().distanceTo(pos) < (big ? 32.0 : 24.0)) {
					double d = mc.player.position().distanceTo(pos);
					WadoShake.start(big ? 16 : 10, big ? (d < 12.0 ? 4 : 3) : (d < 10.0 ? 3 : 2));
				}
			}
			case NekoFxPayload.LEAP -> {
				add(new Leap(now, pos));
				BlockState below = level.getBlockState(BlockPos.containing(pos.x, pos.y - 0.2, pos.z));
				if (!below.isAir() && below.getRenderShape() != RenderShape.INVISIBLE) {
					BlockParticleOption opt = new BlockParticleOption(ParticleTypes.BLOCK, below);
					for (int i = 0; i < 12; i++) {
						level.addParticle(opt, pos.x + (r.nextDouble() - 0.5) * 1.2, pos.y + 0.1, pos.z + (r.nextDouble() - 0.5) * 1.2,
								-v.x * 0.2 + (r.nextDouble() - 0.5) * 0.1, 0.15 + r.nextDouble() * 0.1, -v.z * 0.2 + (r.nextDouble() - 0.5) * 0.1);
					}
				}
				for (int i = 0; i < 5; i++) {
					level.addParticle(ParticleTypes.POOF, pos.x + (r.nextDouble() - 0.5), pos.y + 0.1, pos.z + (r.nextDouble() - 0.5), -v.x * 0.08, 0.02,
							-v.z * 0.08);
				}
			}
			default -> {}
		}
	}

	/** Souffle du Rokuōgan du léopard : anneau de poussière du sol qui part de sous l'impact, et petits nuages au ras du sol. */
	private static void groundBlast(ClientLevel level, RandomSource r, Vec3 pos) {
		BlockState ground = null;
		double gy = pos.y;
		for (int dy = 0; dy <= 5 && ground == null; dy++) {
			BlockPos bp = BlockPos.containing(pos.x, pos.y - dy, pos.z);
			BlockState st = level.getBlockState(bp);
			if (!st.isAir() && st.getRenderShape() != RenderShape.INVISIBLE && st.isSolidRender()) {
				ground = st;
				gy = bp.getY() + 1.05;
			}
		}
		if (ground == null) {
			return;
		}
		BlockParticleOption opt = new BlockParticleOption(ParticleTypes.BLOCK, ground);
		for (int i = 0; i < 40; i++) {
			double th = i * Mth.TWO_PI / 40.0 + r.nextDouble() * 0.15, rad = 0.6 + r.nextDouble() * 1.6;
			double cx = Math.cos(th), cz = Math.sin(th), sp = 0.25 + r.nextDouble() * 0.25;
			level.addParticle(opt, pos.x + cx * rad, gy, pos.z + cz * rad, cx * sp, 0.18 + r.nextDouble() * 0.2, cz * sp);
		}
		for (int i = 0; i < 16; i++) {
			double th = i * Mth.TWO_PI / 16.0, cx = Math.cos(th), cz = Math.sin(th);
			level.addParticle(ParticleTypes.POOF, pos.x + cx * 0.8, gy + 0.1, pos.z + cz * 0.8, cx * 0.35, 0.02, cz * 0.35);
		}
	}

	private static void add(Fx fx) {
		PENDING.add(fx);
	}

	public static void clear() {
		EFFECTS.clear();
		PENDING.clear();
	}

	private static void flush() {
		for (Fx fx : PENDING) {
			if (EFFECTS.size() >= MAX_EFFECTS) {
				EFFECTS.remove(0);
			}
			EFFECTS.add(fx);
		}
		PENDING.clear();
	}

	public static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null) {
			clear();
			return;
		}
		double now = level.getGameTime();
		flush();
		for (Iterator<Fx> it = EFFECTS.iterator(); it.hasNext();) {
			Fx fx = it.next();
			float age = (float) (now - fx.born);
			fx.tick(level, age);
			if (age > fx.life + 1) {
				it.remove();
			}
		}
	}

	public static void render(LevelRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return;
		}
		flush();
		if (EFFECTS.isEmpty()) {
			return;
		}
		var ls = ctx.levelState();
		double now = ls.gameTime + ls.worldPartialTicks;
		Ctx c = new Ctx(ls.cameraRenderState.pos);
		BATCH.camRot = new Quaternionf(mc.gameRenderer.mainCamera().rotation());
		for (Fx fx : EFFECTS) {
			float age = (float) (now - fx.born);
			if (age >= 0 && age <= fx.life) {
				fx.render(c, age);
			}
		}
		BATCH.submit(ctx.poseStack(), ctx.submitNodeCollector());
	}

	// ================================================================== outils

	record Ctx(Vec3 cam) {
		Vector3f rel(Vec3 w) {
			return new Vector3f((float) (w.x - cam.x), (float) (w.y - cam.y), (float) (w.z - cam.z));
		}
	}

	/** Repère d'une direction : side (droite horizontale), up (perpendiculaire, vers le haut). */
	private static Vector3f[] frame(Vec3 d) {
		Vector3f dir = new Vector3f((float) d.x, (float) d.y, (float) d.z).normalize();
		Vector3f side = new Vector3f(-dir.z, 0, dir.x);
		if (side.lengthSquared() < 1.0E-6F) {
			side.set(1, 0, 0);
		}
		side.normalize();
		Vector3f up = new Vector3f(side).cross(dir).normalize();
		return new Vector3f[] {dir, side, up};
	}

	private static int col(float a) {
		return GuraMesh.argb(Mth.clamp(a, 0.0F, 1.0F), AIR);
	}

	private static float clamp01(float x) {
		return Mth.clamp(x, 0.0F, 1.0F);
	}

	private static Vector3f add(Vector3f c, Vector3f d, float s) {
		return new Vector3f(c).add(d.x * s, d.y * s, d.z * s);
	}

	abstract static class Fx {
		final double born;
		final float life;

		Fx(double born, float life) {
			this.born = born;
			this.life = life;
		}

		void tick(ClientLevel level, float age) {}

		abstract void render(Ctx c, float age);
	}

	// ================================================================== W Bachi

	/** Balle d'air : 3 blocs par tick, jusqu'au mur (dist). */
	static final class Bullet extends Fx {
		final Vec3 start, dir;
		final float size, dist;
		final Vector3f[] f;

		Bullet(double born, Vec3 start, Vec3 dir, float size, float dist) {
			super(born, dist / 3.0F + 4.0F);
			this.start = start;
			this.dir = dir;
			this.size = size;
			this.dist = dist;
			this.f = frame(dir);
		}

		@Override
		void render(Ctx c, float age) {
			float d = Math.min(dist, age * 3.0F);
			float fade = age * 3.0F > dist ? clamp01(1.0F - (age - dist / 3.0F) / 2.0F) : 1.0F;
			Vector3f head = c.rel(start.add(dir.scale(d)));
			if (fade > 0.01F) {
				float tl = Math.min(d, 3.2F);
				Vector3f tail = c.rel(start.add(dir.scale(d - tl)));
				BATCH.streak(tail, head, 0.02F * size, 0.15F * size, col(0), col(0.9F * fade), NekoBatch.STREAK);
				BATCH.billboard(head, 0.28F * size, age * 0.7F, NekoBatch.DISC, col(fade));
				BATCH.billboard(head, 0.45F * size, age * 1.3F, NekoBatch.SPARK, col(0.75F * fade));
				// anneau d'air qui entoure la balle
				BATCH.flat(add(head, f[0], -0.15F), f[1], f[2], 0.3F * size, age, NekoBatch.RING, col(0.6F * fade));
			}
			// anneaux d'air à la sortie du doigt
			for (int i = 0; i < 3; i++) {
				float ra = age - i * 0.8F;
				if (ra < 0 || ra > 6) {
					continue;
				}
				float k = ra / 6.0F;
				Vector3f rc = c.rel(start.add(dir.scale(0.2 + i * 0.45 + k * 0.5)));
				BATCH.flat(rc, f[1], f[2], (0.12F + 0.55F * k + 0.12F * i) * size, 0, NekoBatch.RING, col((1.0F - k) * (0.9F - 0.2F * i)));
			}
		}
	}

	/** Impact : onde qui s'élargit, éclat ; avec griffure (gros impacts du Gaichō). */
	static final class Burst extends Fx {
		final Vec3 pos;
		final float size;
		final boolean slash;
		final Vector3f[] f;
		final float roll;

		Burst(double born, Vec3 pos, Vec3 dir, float size, int life, boolean slash) {
			super(born, life);
			this.pos = pos;
			this.size = size;
			this.slash = slash;
			this.f = frame(dir);
			this.roll = (float) ((pos.x * 7.3 + pos.z * 3.1) % (Math.PI * 2));
		}

		@Override
		void render(Ctx c, float age) {
			float k = clamp01(age / life);
			Vector3f p = c.rel(pos);
			BATCH.flat(p, f[1], f[2], (0.12F + 0.7F * (float) Math.sqrt(k)) * size, roll, NekoBatch.RING, col((1.0F - k) * 0.95F));
			if (age < 3.0F) {
				float s = 1.0F - age / 3.0F;
				BATCH.billboard(p, 0.45F * size * (0.6F + 0.4F * s), roll, NekoBatch.SPARK, col(s));
				BATCH.billboard(p, 0.3F * size, 0, NekoBatch.DISC, col(0.8F * s));
			}
			if (slash) {
				float a = age < 2.0F ? 1.0F : clamp01(1.0F - (age - 2.0F) / (life - 2.0F));
				BATCH.billboard(p, 0.75F * size, 0.19F * size, 0.5F + roll * 0.2F, NekoBatch.CLAW, col(a * 0.9F));
			}
		}
	}

	// ================================================================== X Gaichō

	/** Lame-oiseau : 1,7 bloc par tick, ailes selon lat (roulis), bec devant ; croissant d'air, sillage des ailes. */
	static final class Blade extends Fx {
		final Vec3 start, dir;
		final float half, dist;
		final Vector3f d, lat, nrm;

		Blade(double born, Vec3 start, Vec3 dir, float half, float dist, float rollDeg) {
			super(born, dist / 1.7F + 5.0F);
			this.start = start;
			this.dir = dir;
			this.half = half;
			this.dist = dist;
			Vector3f[] f = frame(dir);
			this.d = f[0];
			float r = rollDeg * Mth.DEG_TO_RAD;
			this.lat = new Vector3f(f[1]).mul(Mth.cos(r)).add(new Vector3f(f[2]).mul(Mth.sin(r))).normalize();
			this.nrm = new Vector3f(d).cross(lat).normalize();   // vers le bas (pour lat à droite)
		}

		@Override
		void render(Ctx c, float age) {
			float travel = Math.min(dist, age * 1.7F);
			float fade = clamp01(age / 1.0F) * (age * 1.7F > dist ? clamp01(1.0F - (age - dist / 1.7F) / 3.0F) : 1.0F)
					* (1.0F - 0.3F * travel / 30.0F);
			if (fade <= 0.01F) {
				return;
			}
			float s = half * (0.55F + 0.45F * clamp01(age / 2.5F));
			Vector3f c0 = c.rel(start.add(dir.scale(travel)));
			// croissant d'air sous l'oiseau (dans son plan, bombé vers l'avant)
			BATCH.rect(add(c0, d, -0.6F * s), new Vector3f(lat).mul(s * 1.1F), new Vector3f(d).mul(s * 0.9F), NekoBatch.WAVE, col(0.25F * fade));
			// l'oiseau : u = d'une aile à l'autre, v = du bec (devant) à la queue
			BATCH.rect(c0, new Vector3f(lat).mul(s * 1.2F), new Vector3f(d).mul(-s * 0.9F), NekoBatch.BIRD, col(fade));
			// vu de derrière : arc d'air dressé perpendiculaire à la course
			BATCH.rect(add(c0, d, -0.2F * s), new Vector3f(lat).mul(s * 1.05F), new Vector3f(nrm).mul(s * 0.42F), NekoBatch.WAVE, col(0.35F * fade));
			// sillage aux bouts des ailes
			float tl = Math.min(travel, 3.5F);
			for (int sg = -1; sg <= 1; sg += 2) {
				Vector3f tip = add(add(c0, lat, sg * s * 0.9F), d, -0.25F * s);
				Vector3f tail = add(tip, d, -tl);
				BATCH.streak(tail, tip, 0.01F, 0.08F, col(0), col(0.65F * fade), NekoBatch.STREAK);
			}
		}

		@Override
		void tick(ClientLevel level, float age) {
			float travel = age * 1.7F;
			if (travel > dist || ((int) age) % 4 != 0) {
				return;
			}
			Vec3 at = start.add(dir.scale(travel));
			RandomSource r = level.getRandom();
			for (int sg = -1; sg <= 1; sg += 2) {
				Vec3 tip = at.add(lat.x * sg * half * 0.9, lat.y * sg * half * 0.9, lat.z * sg * half * 0.9);
				level.addParticle(ParticleTypes.CLOUD, tip.x, tip.y, tip.z, -dir.x * 0.05 + (r.nextDouble() - 0.5) * 0.04, 0.0,
						-dir.z * 0.05 + (r.nextDouble() - 0.5) * 0.04);
			}
		}
	}

	// ================================================================== C Madara

	/** Coup de doigt : marque ronde sur la cible (face au lanceur), petite onde, éclat, trait du doigt. */
	static final class Jab extends Fx {
		final Vec3 pos, dir;
		final float size;
		final Vector3f[] f;
		final float roll;

		Jab(double born, Vec3 pos, Vec3 dir, float size, int k) {
			super(born, 14);
			this.pos = pos;
			this.dir = dir;
			this.size = size;
			this.f = frame(dir);
			this.roll = k * 1.7F;
		}

		@Override
		void render(Ctx c, float age) {
			Vector3f p = c.rel(pos);
			float mark = age < 5.0F ? 1.0F : clamp01(1.0F - (age - 5.0F) / (life - 5.0F));
			BATCH.flat(p, f[1], f[2], 0.26F * size, roll, NekoBatch.SPOT, col(mark * 0.95F));
			float k = clamp01(age / 5.0F);
			if (k < 1.0F) {
				BATCH.flat(add(p, f[0], -0.05F), f[1], f[2], (0.1F + 0.6F * k) * size, roll, NekoBatch.RING, col((1.0F - k) * 0.85F));
			}
			if (age < 2.5F) {
				float s = 1.0F - age / 2.5F;
				BATCH.billboard(p, 0.38F * size, roll, NekoBatch.SPARK, col(s));
				BATCH.streak(add(p, f[0], -0.8F), p, 0.01F, 0.06F, col(0), col(0.7F * s), NekoBatch.STREAK);
			}
		}
	}

	/** Griffure du léopard (trois traits) ; morsure : onde et éclat en plus. */
	static final class Claw extends Fx {
		final Vec3 pos;
		final float size, roll;
		final boolean bite;
		final Vector3f[] f;

		Claw(double born, Vec3 pos, Vec3 dir, float size, boolean bite, float angleDeg) {
			super(born, 10);
			this.pos = pos;
			this.size = size;
			this.bite = bite;
			this.roll = angleDeg * Mth.DEG_TO_RAD;
			this.f = frame(dir);
		}

		@Override
		void render(Ctx c, float age) {
			Vector3f p = c.rel(pos);
			float a = age < 3.0F ? 1.0F : clamp01(1.0F - (age - 3.0F) / (life - 3.0F));
			float grow = 0.55F + 0.45F * clamp01(age / 1.5F);
			BATCH.flatRect(p, f[1], f[2], 0.55F * size * grow, 0.16F * size, roll, NekoBatch.CLAW, col(a * 0.95F));
			if (bite) {
				float k = clamp01(age / 6.0F);
				BATCH.flat(add(p, f[0], -0.05F), f[1], f[2], (0.15F + 0.5F * k) * size, 0, NekoBatch.RING, col((1.0F - k) * 0.8F));
				if (age < 2.5F) {
					BATCH.billboard(p, 0.35F * size, 0, NekoBatch.SPARK, col(1.0F - age / 2.5F));
				}
			}
		}
	}

	/** Bond du léopard : onde de poussière au sol. */
	static final class Leap extends Fx {
		final Vec3 pos;

		Leap(double born, Vec3 pos) {
			super(born, 10);
			this.pos = pos;
		}

		@Override
		void render(Ctx c, float age) {
			float k = clamp01(age / life);
			BATCH.flat(c.rel(pos.add(0, 0.06, 0)), new Vector3f(1, 0, 0), new Vector3f(0, 0, 1), 0.3F + 1.4F * (float) Math.sqrt(k), 0,
					NekoBatch.RING, col((1.0F - k) * 0.7F));
		}
	}

	// ================================================================== V Rokuōgan

	/** La queue enserre la cible : anneau horizontal qui se resserre. */
	static final class Grab extends Fx {
		final Vec3 pos;
		final float size;

		Grab(double born, Vec3 pos, float size) {
			super(born, 10);
			this.pos = pos;
			this.size = size;
		}

		@Override
		void render(Ctx c, float age) {
			float k = clamp01(age / life);
			BATCH.flat(c.rel(pos), new Vector3f(1, 0, 0), new Vector3f(0, 0, 1), size * (1.5F - 0.7F * k), age * 0.6F, NekoBatch.RING,
					col((1.0F - k) * 0.75F));
		}
	}

	/** Les poings se chargent : l'air se contracte vers eux (anneaux qui se resserrent), lueur qui grossit. */
	static final class Charge extends Fx {
		final Vec3 pos;
		final Vector3f[] f;

		Charge(double born, Vec3 pos, Vec3 dir) {
			super(born, 7);
			this.pos = pos;
			this.f = frame(dir);
		}

		@Override
		void render(Ctx c, float age) {
			Vector3f p = c.rel(pos);
			for (int i = 0; i < 3; i++) {
				float k = clamp01((age - i * 1.5F) / 4.0F);
				if (k <= 0 || k >= 1) {
					continue;
				}
				BATCH.flat(p, f[1], f[2], 0.15F + 1.3F * (1.0F - k), i * 0.8F, NekoBatch.RING, col(k * (1.0F - k) * 3.2F));
			}
			BATCH.billboard(p, 0.1F + 0.3F * clamp01(age / life), age, NekoBatch.DISC, col(0.85F));
		}
	}

	/** L'onde du Rokuōgan : éclair, anneaux de choc qui filent droit devant, traits du cône. */
	static final class Blast extends Fx {
		final Vec3 pos, dir;
		final float range;
		/** Taille de l'onde : 1 pour l'hybride, plus pour le léopard (éclair, anneaux, traits plus grands et plus nombreux). */
		final float scale;
		final Vector3f[] f;

		Blast(double born, Vec3 pos, Vec3 dir, float range, float scale) {
			super(born, scale > 1.0F ? 20 : 16);
			this.pos = pos;
			this.dir = dir;
			this.range = range;
			this.scale = scale;
			this.f = frame(dir);
		}

		@Override
		void render(Ctx c, float age) {
			Vector3f p = c.rel(pos);
			boolean big = scale > 1.0F;
			float flash = big ? 7.0F : 5.0F;
			if (age < flash) {
				float s = 1.0F - age / flash;
				BATCH.billboard(p, (1.6F * s + 0.2F) * scale, 0, NekoBatch.DISC, col(s));
				BATCH.billboard(p, 2.4F * s * scale, age * 0.3F, NekoBatch.SPARK, col(s));
			}
			int rings = big ? 7 : 5;
			for (int i = 0; i < rings; i++) {
				float t = age - i * 0.8F;
				if (t < 0) {
					continue;
				}
				float along = t * 2.4F;
				if (along > range) {
					continue;
				}
				float a = (1.0F - along / range) * clamp01(t / 0.5F) * 0.95F;
				Vector3f rc = add(p, f[0], along);
				BATCH.flat(rc, f[1], f[2], (0.5F + along * 0.45F) * scale, i * 0.9F, NekoBatch.RING, col(a));
			}
			float life = big ? 11.0F : 8.0F;
			if (age < life) {
				float len = Math.min(range, age * 3.0F + 0.5F), a = (1.0F - age / life) * 0.7F;
				int n = big ? 24 : 14;
				for (int j = 0; j < n; j++) {
					float th = j * Mth.TWO_PI / n + 0.2F;
					Vector3f radial = new Vector3f(f[1]).mul(Mth.cos(th)).add(new Vector3f(f[2]).mul(Mth.sin(th)));
					Vector3f s0 = add(p, radial, 0.3F * scale);
					Vector3f s1 = add(add(p, f[0], len), radial, (0.3F + len * 0.5F) * scale);
					BATCH.streak(s0, s1, 0.02F * scale, 0.07F * scale, col(a), col(0), NekoBatch.STREAK);
				}
			}
		}
	}
}
