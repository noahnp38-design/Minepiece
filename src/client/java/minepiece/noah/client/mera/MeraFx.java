package minepiece.noah.client.mera;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.network.MeraFxPayload;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Effets 3D du Mera Mera no Mi dans le monde, entièrement côté client (aucune entité, rien de permanent). Le serveur
 * envoie l'apparition, les corrections et la fin de chaque objet (MeraFxPayload) ; ici on interpole et on anime :
 *  - Higan : balle de feu (noyau incandescent, enveloppe de flammes qui tourbillonne, pointe, traînée), petit impact ;
 *  - Hibashira : colonne de feu (apparition au sol, montée violente, spirales ascendantes, couronne, dissipation) ;
 *  - Hiken : poing de feu (poing modelé + enveloppe, flammes qui suivent le mouvement, immense traînée), explosion ;
 *  - Dai Enkai : Entei : soleil de plasma, couronne de flammes, spirale de feu au sol pendant la charge (EnteiSun).
 * LOD : au-delà de LOD_FAR blocs, moins de tronçons, de langues et de braises. Rien ne traverse la caméra du lanceur.
 */
public final class MeraFx {
	private static final List<Fx> EFFECTS = new ArrayList<>();
	private static final Map<Integer, Fx> TRACKED = new HashMap<>();
	/** Effets créés pendant la boucle (ajoutés après elle : pas de modification concurrente). */
	private static final List<Fx> PENDING = new ArrayList<>();
	private static final int MAX_EFFECTS = 220;
	private static final float LOD_FAR = 72.0F;
	/** Durées du pilier (identiques au serveur : Hibashira.BURST / RISE / FADE). */
	private static final int P_BURST = 5;
	private static final int P_RISE = 12;
	private static final int P_FADE = 22;

	private MeraFx() {}

	// ------------------------------------------------------------------ contexte de rendu

	static final class Ctx {
		final PoseStack ps;
		final SubmitNodeCollector col;
		final Vec3 cam;
		final Quaternionf camRot;
		final ClientLevel level;
		final float partial;
		boolean far;

		Ctx(PoseStack ps, SubmitNodeCollector col, Vec3 cam, Quaternionf camRot, ClientLevel level, float partial) {
			this.ps = ps;
			this.col = col;
			this.cam = cam;
			this.camRot = camRot;
			this.level = level;
			this.partial = partial;
		}

		Vector3f rel(Vec3 w) {
			return new Vector3f((float) (w.x - cam.x), (float) (w.y - cam.y), (float) (w.z - cam.z));
		}
	}

	abstract static class Fx {
		final int id;
		final double born;
		float life;
		Vec3 pos;
		boolean dead;

		Fx(int id, double born, Vec3 pos, float life) {
			this.id = id;
			this.born = born;
			this.pos = pos;
			this.life = life;
		}

		/** Position actuelle (interpolée). */
		Vec3 at(double now) {
			return pos;
		}

		void tick(ClientLevel level, float age, boolean far, RandomSource r) {}

		abstract void render(Ctx c, float age, double now);
	}

	// ------------------------------------------------------------------ réception

	public static void receive(MeraFxPayload p) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		double now = level.getGameTime();
		Vec3 pos = new Vec3(p.x(), p.y(), p.z());
		Vec3 v = new Vec3(p.vx(), p.vy(), p.vz());
		switch (p.kind()) {
			case MeraFxPayload.HIGAN_SHOT -> track(new Bullet(p.id(), now, pos, v, p.ticks()));
			case MeraFxPayload.HIGAN_HIT -> {
				untrack(p.id());
				if (p.b() > 0.5F) {
					add(new Burst(now, pos, v, Math.max(0.6F, p.a())));
				}
			}
			case MeraFxPayload.PILLAR -> add(new Pillar(now, pos, p.a(), p.b(), p.ticks()));
			case MeraFxPayload.HIKEN_FIST -> track(new Fist(p.id(), now, pos, v, p.a(), p.ticks()));
			case MeraFxPayload.HIKEN_HOLD -> {
				// poing retenu (englouti par les ténèbres) : il se place là, rétrécit
				if (TRACKED.get(p.id()) instanceof Fist fist) {
					fist.hold(now, pos, v, p.a());
				}
			}
			case MeraFxPayload.HIKEN_END -> {
				Fx f = TRACKED.remove(p.id());
				if (f != null) {
					f.dead = true;
				}
				if (p.b() < -0.5F) {
					// englouti : rien ne reste
				} else if (p.b() > 0.5F) {
					add(new Explosion(now, pos, p.a(), false, 0.6F));
				} else {
					add(new Burst(now, pos, Vec3.ZERO, 2.2F));
				}
			}
			case MeraFxPayload.ENTEI_SUN -> {
				if (TRACKED.get(p.id()) instanceof EnteiSun sun && !sun.dead) {
					sun.apply(p, now);
				} else {
					track(new EnteiSun(p, now));
				}
			}
			case MeraFxPayload.ENTEI_LAUNCH -> {
				if (TRACKED.get(p.id()) instanceof EnteiSun sun) {
					sun.launch(v, now);
				}
			}
			case MeraFxPayload.ENTEI_END -> {
				if (p.b() > 0.5F) {
					untrack(p.id());
					add(new Explosion(now, pos, p.a(), true, Math.max(0.3F, p.ticks() / 100.0F)));
				} else if (TRACKED.get(p.id()) instanceof EnteiSun sun) {
					sun.fizzle(now);
				}
			}
			default -> {}
		}
	}

	private static void add(Fx fx) {
		PENDING.add(fx);
	}

	private static void flush() {
		for (Fx fx : PENDING) {
			if (EFFECTS.size() >= MAX_EFFECTS) {
				Fx old = EFFECTS.remove(0);
				if (TRACKED.get(old.id) == old) {
					TRACKED.remove(old.id);
				}
			}
			EFFECTS.add(fx);
		}
		PENDING.clear();
	}

	private static void track(Fx fx) {
		Fx old = TRACKED.put(fx.id, fx);
		if (old != null) {
			old.dead = true;
		}
		add(fx);
	}

	private static void untrack(int id) {
		Fx f = TRACKED.remove(id);
		if (f != null) {
			f.dead = true;
		}
	}

	public static void clear() {
		EFFECTS.clear();
		PENDING.clear();
		TRACKED.clear();
	}

	// ------------------------------------------------------------------ boucle

	public static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null || mc.player == null) {
			clear();
			return;
		}
		flush();
		double now = level.getGameTime();
		Vec3 cam = mc.gameRenderer.mainCamera().position();
		RandomSource r = level.getRandom();
		for (Iterator<Fx> it = EFFECTS.iterator(); it.hasNext();) {
			Fx fx = it.next();
			float age = (float) (now - fx.born);
			if (fx.dead || age > fx.life) {
				it.remove();
				if (TRACKED.get(fx.id) == fx) {
					TRACKED.remove(fx.id);
				}
				continue;
			}
			fx.tick(level, age, fx.at(now).distanceTo(cam) > LOD_FAR, r);
		}
		flush();
	}

	public static void render(LevelRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		flush();
		if (EFFECTS.isEmpty()) {
			return;
		}
		var ls = ctx.levelState();
		float partial = ls.worldPartialTicks;
		double now = ls.gameTime + partial;
		Vec3 cam = ls.cameraRenderState.pos;
		Quaternionf camRot = mc.gameRenderer.mainCamera().rotation();
		Ctx c = new Ctx(ctx.poseStack(), ctx.submitNodeCollector(), cam, camRot, level, partial);
		for (Fx fx : EFFECTS) {
			float age = (float) (now - fx.born);
			if (fx.dead || age < 0 || age > fx.life) {
				continue;
			}
			c.far = fx.at(now).distanceTo(cam) > LOD_FAR;
			fx.render(c, age, now);
		}
	}

	static float sm(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}

	/** Distance de la caméra (origine du repère relatif) au segment [a, b]. */
	static float camDist(Vector3f a, Vector3f b) {
		Vector3f ab = new Vector3f(b).sub(a);
		float t = Mth.clamp(-a.dot(ab) / Math.max(1.0E-4F, ab.lengthSquared()), 0.0F, 1.0F);
		return new Vector3f(ab).mul(t).add(a).length();
	}

	static Vector3f vec(Vec3 v) {
		return new Vector3f((float) v.x, (float) v.y, (float) v.z);
	}

	// ================================================================== W : Higan

	/** Balle de feu : noyau incandescent, enveloppe de flammes qui tourbillonne vers l'arrière, pointe dynamique, traînée. */
	static final class Bullet extends Fx {
		final Vec3 start;
		final Vec3 vel;

		Bullet(int id, double now, Vec3 pos, Vec3 vel, int ticks) {
			super(id, now, pos, ticks + 2);
			this.start = pos;
			this.vel = vel;
		}

		@Override
		Vec3 at(double now) {
			return start.add(vel.scale(Math.max(0.0, now - born)));
		}

		@Override
		void tick(ClientLevel level, float age, boolean far, RandomSource r) {
			Vec3 p = at(born + age);
			if (!far && r.nextInt(2) == 0) {
				level.addParticle(ParticleTypes.SMALL_FLAME, p.x, p.y, p.z, -vel.x * 0.02, 0.02, -vel.z * 0.02);
			}
		}

		@Override
		void render(Ctx c, float age, double now) {
			Vector3f head = c.rel(at(now));
			if (head.lengthSquared() < 0.6F * 0.6F) {
				return;   // tout juste sortie du doigt : elle ne doit pas couvrir la vue
			}
			Vector3f dir = vec(vel).normalize();
			Vector3f back = new Vector3f(dir).negate();
			float grow = Math.min(1.0F, age / 2.0F + 0.35F);
			int segs = c.far ? 3 : 5;
			c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.TRAIL), (pose, vc) ->
					FlameMesh.trail(vc, pose, head, back, 4.2F * grow, 0.5F, age * 3.0F, FlameMesh.argb(0.85F, 0xFFFFFF), segs, id));
			c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.FLAME), (pose, vc) -> {
				// enveloppe qui tourbillonne autour de la balle et file vers l'arrière
				for (int i = 0; i < (c.far ? 2 : 4); i++) {
					float a = i * Mth.HALF_PI + age * 0.9F;
					Vector3f off = new Vector3f(), b2 = new Vector3f();
					FlameMesh.basis(dir, off, b2);
					Vector3f o = off.mul(Mth.cos(a) * 0.09F).add(b2.mul(Mth.sin(a) * 0.09F));
					FlameMesh.tongue(vc, pose, new Vector3f(head).add(o).add(new Vector3f(dir).mul(0.08F)), new Vector3f(back).add(new Vector3f(o).mul(2.0F)).normalize(),
							1.6F * grow, 0.52F, age * 4.0F, id * 0.37F + i, 0.12F, FlameMesh.argb(1.0F, 0xFFFFFF), segs);
				}
				// pointe : petite flamme vers l'avant
				FlameMesh.tongue(vc, pose, new Vector3f(head).add(new Vector3f(dir).mul(-0.06F)), dir, 0.5F, 0.3F, age * 5.0F, id, 0.05F,
						FlameMesh.argb(0.95F, 0xFFFFFF), 3);
			});
			c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.CORE), (pose, vc) ->
					FlameMesh.shell(vc, pose, head, 0.21F, FlameMesh.argb(1.0F, 0xFFFFFF), 8, 6, age * 2.0F, 0.03F, 0.1F));
			c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.GLOW), (pose, vc) -> {
				FlameMesh.glow(vc, pose, head, 0.6F, FlameMesh.argb(0.9F, 0xFFF0B0), c.camRot, age);
				FlameMesh.glow(vc, pose, head, 1.3F, FlameMesh.argb(0.35F, 0xFF7A20), c.camRot, -age);
			});
		}
	}

	/** Petite explosion de flammes (impact du Higan, dispersion). */
	static final class Burst extends Fx {
		final Vector3f normal;
		final float size;

		Burst(double now, Vec3 pos, Vec3 normal, float size) {
			super(0, now, pos, 16);
			Vector3f n = vec(normal);
			this.normal = n.lengthSquared() < 1.0E-4F ? new Vector3f(0, 1, 0) : n.normalize();
			this.size = size;
		}

		@Override
		void tick(ClientLevel level, float age, boolean far, RandomSource r) {
			if (age < 1 && !far) {
				for (int i = 0; i < 6; i++) {
					level.addParticle(ParticleTypes.FLAME, pos.x, pos.y, pos.z, r.nextGaussian() * 0.12, r.nextDouble() * 0.15, r.nextGaussian() * 0.12);
				}
				level.addParticle(ParticleTypes.SMOKE, pos.x, pos.y, pos.z, 0, 0.05, 0);
			}
		}

		@Override
		void render(Ctx c, float age, double now) {
			Vector3f p = c.rel(pos);
			float k = sm(age / 5.0F);
			float fade = 1.0F - sm((age - 4.0F) / 10.0F);
			float r = size * (0.25F + 0.6F * k);
			c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.SURFACE), (pose, vc) ->
					FlameMesh.shell(vc, pose, p, r, FlameMesh.argb(0.85F * fade, 0xFFFFFF), 10, 7, age * 3.0F, 0.04F, 0.18F));
			c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.FLAME), (pose, vc) -> {
				for (int i = 0; i < 7; i++) {
					float h1 = FlameMesh.hash(i * 31 + (int) born), h2 = FlameMesh.hash(i * 17 + 5);
					Vector3f d = new Vector3f(h1 - 0.5F, h2 - 0.2F, FlameMesh.hash(i * 7 + 3) - 0.5F).add(new Vector3f(normal).mul(0.6F)).normalize();
					FlameMesh.tongue(vc, pose, p, d, size * (0.6F + 0.8F * h1) * (0.4F + 0.6F * k), size * 0.45F, age * 3.0F, h1 * 9, 0.15F,
							FlameMesh.argb(fade, 0xFFFFFF), 4);
				}
			});
			c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.GLOW), (pose, vc) -> {
				FlameMesh.glow(vc, pose, p, size * (1.4F - 0.6F * k), FlameMesh.argb((1.0F - sm(age / 4.0F)) * 0.95F, 0xFFF4C0), c.camRot, 0);
				FlameMesh.embers(vc, pose, p, c.far ? 4 : 10, size * 0.12F, 3.0F, 14.0F, age, 0.07F, fade, c.camRot, (int) born, false);
			});
		}
	}

	// ================================================================== X : Hibashira

	/**
	 * Colonne de feu VOLUMÉTRIQUE : une centaine de flammes animées (planche de 8 images) qui naissent au sol et montent
	 * sans arrêt le long du pilier en tournant (un tiers suit trois spirales serrées), grossissent puis s'amenuisent en
	 * rougissant vers le sommet où elles s'épanouissent en couronne. Chaque flamme pivote autour de son axe vers la caméra :
	 * jamais de plan plat vu par la tranche. Cœur blanc-jaune lumineux, explosion de flammes au sol à l'apparition,
	 * dissipation (les flammes se détachent, montent et rougissent), fumée au sommet, braises.
	 */
	static final class Pillar extends Fx {
		final float radius;
		final float height;
		final int duration;

		Pillar(double now, Vec3 base, float radius, float height, int duration) {
			super(0, now, base, duration + 4);
			this.radius = radius;
			this.height = height;
			this.duration = duration;
		}

		float h(float age) {
			if (age < P_BURST) {
				return height * 0.08F * age / P_BURST;
			}
			float k = Math.min(1.0F, (age - P_BURST) / P_RISE);
			return height * (0.08F + 0.92F * (1 - (1 - k) * (1 - k)));
		}

		@Override
		void tick(ClientLevel level, float age, boolean far, RandomSource r) {
			float h = h(age);
			if (age < 3) {
				for (int i = 0; i < (far ? 6 : 24); i++) {
					double a = r.nextDouble() * Math.PI * 2;
					level.addParticle(ParticleTypes.LAVA, pos.x + Math.cos(a) * radius, pos.y + 0.2, pos.z + Math.sin(a) * radius, 0, 0, 0);
				}
			}
			if (!far && r.nextInt(2) == 0) {
				double a = r.nextDouble() * Math.PI * 2;
				level.addParticle(ParticleTypes.FLAME, pos.x + Math.cos(a) * radius * 1.3, pos.y + 0.1, pos.z + Math.sin(a) * radius * 1.3, 0, 0.05, 0);
			}
			if (age > duration - P_FADE && !far) {
				level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, pos.x + r.nextGaussian() * radius * 0.4, pos.y + h * (0.6 + 0.4 * r.nextDouble()),
						pos.z + r.nextGaussian() * radius * 0.4, 0, 0.1, 0);
			}
		}

		@Override
		void render(Ctx c, float age, double now) {
			Vector3f base = c.rel(pos);
			float h = h(age);
			float fade = age > duration - P_FADE ? 1.0F - sm((age - (duration - P_FADE)) / P_FADE) : 1.0F;
			float lift = (1.0F - fade) * height * 0.3F;
			float R = radius;
			Vector3f up = new Vector3f(0, 1, 0);
			// ---- apparition : explosion de flammes au sol (gerbe de grandes flammes inclinées vers l'extérieur) + onde
			if (age < 14) {
				float k = sm(age / 6.0F), f = 1.0F - sm((age - 5.0F) / 9.0F);
				c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.SHOCK), (pose, vc) ->
						FlameMesh.ring(vc, pose, new Vector3f(base).add(0, 0.15F, 0), up, R * 0.3F + R * 1.8F * k, R * 0.7F + R * 2.1F * k,
								FlameMesh.argb(f * 0.8F, 0xFFFFFF), 40, age * 0.05F, 0.05F, age));
				c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.SHEET), (pose, vc) -> {
					for (int i = 0; i < 18; i++) {
						float a = i * Mth.TWO_PI / 18 + FlameMesh.hash(i) * 0.3F;
						Vector3f d = new Vector3f(Mth.cos(a) * 0.9F, 1.0F, Mth.sin(a) * 0.9F).normalize();
						Vector3f p = new Vector3f(base).add(Mth.cos(a) * R * 0.5F * k, -0.2F, Mth.sin(a) * R * 0.5F * k);
						float s = R * (1.6F + 1.4F * FlameMesh.hash(i + 9)) * k;
						FlameMesh.sprite(vc, pose, p, d, s, s * 0.6F, FlameMesh.argb(f, 0xFFFFFF), (int) (age * 0.8F) + i, i % 2 == 0);
					}
				});
			}
			if (h < 0.3F) {
				return;
			}
			Vector3f lifted = new Vector3f(base).add(0, lift, 0);
			// ---- cœur lumineux (lueurs empilées le long de l'axe)
			c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.GLOW), (pose, vc) -> {
				int n = Math.max(2, (int) (h / (R * 0.9F)));
				for (int i = 0; i < n; i++) {
					float y = (i + 0.5F) * h / n;
					float s = R * (1.5F - 0.5F * y / h) * (0.9F + 0.1F * Mth.sin(age * 0.7F + i));
					FlameMesh.glow(vc, pose, new Vector3f(lifted).add(0, y, 0), s, FlameMesh.argb(0.55F * fade, 0xFFF0B8), c.camRot, i + age * 0.02F);
				}
				// chaleur autour de la base
				FlameMesh.glow(vc, pose, new Vector3f(lifted).add(0, R * 0.5F, 0), R * 3.4F, FlameMesh.argb(0.35F * fade, 0xFF7A20), c.camRot, 0.3F);
				FlameMesh.embers(vc, pose, new Vector3f(lifted).add(0, h * 0.25F, 0), c.far ? 12 : 45, R * 0.06F, -6.0F, 28.0F, age, 0.12F,
						fade, c.camRot, 77, true);
			});
			// ---- la colonne : flammes animées qui montent sans arrêt en tournant
			int n = c.far ? 45 : 130;
			c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.SHEET), (pose, vc) -> {
				float life = 15.0F;
				for (int i = 0; i < n; i++) {
					float h1 = FlameMesh.hash(i * 13 + 1), h2 = FlameMesh.hash(i * 31 + 2), h3 = FlameMesh.hash(i * 47 + 3), h4 = FlameMesh.hash(i * 71 + 4);
					float speed = 0.8F + 0.5F * h4;
					float tt = (age * speed + h1 * life) % life;
					float k = tt / life;                                   // 0 : naît au sol, 1 : atteint le sommet
					float y = k * h;
					int arm = i % 3 == 0 ? (i / 3) % 3 : -1;              // 3 spirales serrées qui montent
					float ang = arm >= 0 ? arm * Mth.TWO_PI / 3 + y * 0.32F + age * 0.12F : h2 * Mth.TWO_PI + y * 0.07F + age * 0.06F;
					float rr = R * (arm >= 0 ? 0.95F : 0.12F + 0.78F * h3) * (1.0F - 0.28F * y / height);
					if (k > 0.82F) {
						rr *= 1.0F + (k - 0.82F) * 3.5F;                 // couronne : le sommet s'épanouit
					}
					float env = sm(k / 0.12F) * (1.0F - 0.75F * sm((k - 0.7F) / 0.3F));
					float size = R * (1.7F + 1.4F * h3) * (1.0F - 0.3F * k) * env * (0.9F + 0.15F * Mth.sin(age * 0.8F + i));
					if (size < 0.05F) {
						continue;
					}
					Vector3f d = new Vector3f(Mth.cos(ang) * 0.18F * (0.3F + k), 1.0F, Mth.sin(ang) * 0.18F * (0.3F + k)).normalize();
					Vector3f p = new Vector3f(lifted).add(Mth.cos(ang) * rr, y - size * 0.25F, Mth.sin(ang) * rr);
					// en montant, les flammes passent du blanc-jaune au rouge orangé
					int rgb = k < 0.45F ? 0xFFFFFF : (k < 0.75F ? 0xFFE2B8 : 0xFFB07A);
					float alpha = (arm >= 0 ? 1.0F : 0.85F) * fade * (1.0F - 0.35F * k);
					FlameMesh.sprite(vc, pose, p, d, size, size * 0.6F, FlameMesh.argb(alpha, rgb), (int) (age * 0.7F) + i * 3, h4 > 0.5F);
				}
				// pied de la colonne : grandes flammes qui lèchent le sol tout autour
				for (int i = 0; i < (c.far ? 6 : 12); i++) {
					float a = i * Mth.TWO_PI / 12 + age * 0.03F;
					float s = R * (1.6F + 0.6F * Mth.sin(age * 0.5F + i)) * fade;
					Vector3f p = new Vector3f(lifted).add(Mth.cos(a) * R * 1.05F, -0.3F, Mth.sin(a) * R * 1.05F);
					FlameMesh.sprite(vc, pose, p, new Vector3f(Mth.cos(a) * 0.35F, 1.0F, Mth.sin(a) * 0.35F).normalize(), s, s * 0.7F,
							FlameMesh.argb(fade, 0xFFFFFF), (int) (age * 0.9F) + i * 5, i % 2 == 0);
				}
			});
			// ---- fumée qui monte du sommet pendant la dissipation
			if (fade < 0.95F) {
				float sk = 1.0F - fade;
				c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.SMOKE), (pose, vc) -> {
					for (int i = 0; i < 5; i++) {
						FlameMesh.glow(vc, pose, new Vector3f(lifted).add(Mth.sin(i * 2.1F) * R * 0.4F, h * (0.75F + 0.12F * i) + sk * R * 2, 0),
								R * (1.2F + 0.3F * i) * (0.5F + sk), FlameMesh.argb(0.45F * sk, 0x3A302A), c.camRot, i);
					}
				});
			}
		}
	}

	// ================================================================== C : Hiken

	/**
	 * Hiken : un VRAI poing de feu. Poing fermé modelé en volumes arrondis (dos de la main, quatre doigts repliés aux
	 * phalanges séparées, pouce rabattu devant, poignet), en feu blanc-jaune incandescent, cerné d'un liseré orange vif
	 * qui découpe la silhouette ; des dizaines de flammes animées s'en arrachent vers l'arrière (le poing file à toute
	 * vitesse), enveloppe de chaleur, immense traînée, braises. Il grandit à mesure qu'il s'éloigne du lanceur (jamais à
	 * travers sa caméra).
	 */
	static final class Fist extends Fx {
		final Vec3 start;
		Vec3 vel;
		final float radius;
		/** Retenu (englouti) : interpolation de la position et de la taille entre deux messages du serveur. */
		boolean held;
		Vec3 holdFrom;
		Vec3 holdTo;
		double holdAt;
		float scaleFrom = 1.0F;
		float scaleTo = 1.0F;
		float heldAge;

		Fist(int id, double now, Vec3 pos, Vec3 vel, float radius, int ticks) {
			super(id, now, pos, ticks + 4);
			this.start = pos;
			this.vel = vel;
			this.radius = radius;
		}

		@Override
		Vec3 at(double now) {
			if (held) {
				double k = Math.max(0.0, Math.min(1.0, now - holdAt));
				return holdFrom.add(holdTo.subtract(holdFrom).scale(k));
			}
			return start.add(vel.scale(Math.max(0.0, now - born)));
		}

		/** Taille actuelle (1 en vol, rétrécit quand il est englouti). */
		float scale(double now) {
			if (!held) {
				return 1.0F;
			}
			float k = (float) Math.max(0.0, Math.min(1.0, now - holdAt));
			return scaleFrom + (scaleTo - scaleFrom) * k;
		}

		/** Message du serveur : retenu en pos, orienté selon dir, à la fraction s de sa taille. */
		void hold(double now, Vec3 pos, Vec3 dir, float s) {
			Vec3 cur = at(now);
			float curScale = scale(now);
			if (!held) {
				heldAge = (float) (now - born);
			}
			held = true;
			holdFrom = cur;
			holdTo = pos;
			holdAt = now;
			scaleFrom = curScale;
			scaleTo = s;
			if (dir.lengthSqr() > 1.0E-4) {
				vel = dir.normalize().scale(Math.max(0.05, vel.length()));
			}
			life = (float) (now - born) + 20.0F;   // il reste affiché tant que le serveur le retient
		}

		@Override
		void tick(ClientLevel level, float age, boolean far, RandomSource r) {
			if (held) {
				return;   // les ténèbres l'avalent : plus de traînée (le serveur envoie les effets)
			}
			Vec3 p = at(born + age);
			if (p.distanceToSqr(Minecraft.getInstance().gameRenderer.mainCamera().position()) < 7 * 7) {
				return;   // pas de fumée collée à la caméra du lanceur au moment du coup
			}
			for (int i = 0; i < (far ? 2 : 6); i++) {
				level.addParticle(i % 3 == 0 ? ParticleTypes.LARGE_SMOKE : ParticleTypes.FLAME,
						p.x + r.nextGaussian() * radius * 0.5, p.y + r.nextGaussian() * radius * 0.5, p.z + r.nextGaussian() * radius * 0.5,
						-vel.x * 0.2, 0.05, -vel.z * 0.2);
			}
			if (!far) {
				level.addParticle(ParticleTypes.LAVA, p.x, p.y, p.z, 0, 0, 0);
			}
		}

		/** Un volume du poing (repère du poing : +Z vers l'avant, +Y en haut, +X à droite). */
		private record Part(float x, float y, float z, float hx, float hy, float hz, float e, int rgb) {}

		private static final Part[] PARTS = buildParts();

		private static Part[] buildParts() {
			java.util.List<Part> l = new java.util.ArrayList<>();
			// dos de la main
			l.add(new Part(0.0F, 0.02F, -0.12F, 0.42F, 0.36F, 0.33F, 0.45F, 0xFFE6B0));
			// poignet
			l.add(new Part(0.0F, -0.04F, -0.56F, 0.31F, 0.27F, 0.32F, 0.8F, 0xFFC890));
			for (int i = 0; i < 4; i++) {
				float x = -0.315F + 0.21F * i;
				int tint = i % 2 == 0 ? 0xFFFFFF : 0xFFD27A;   // doigts voisins légèrement différents : on les distingue
				// phalanges : rangée des jointures, phalange repliée devant, bout du doigt rentré sous la paume
				l.add(new Part(x, 0.2F, 0.3F, 0.086F, 0.13F, 0.17F, 0.5F, tint));
				l.add(new Part(x, -0.01F, 0.48F, 0.084F, 0.15F, 0.11F, 0.5F, tint));
				l.add(new Part(x, -0.21F, 0.33F, 0.08F, 0.09F, 0.11F, 0.55F, tint));
			}
			// pouce : base sur le côté, rabattu en travers devant les doigts
			l.add(new Part(-0.4F, -0.12F, 0.16F, 0.12F, 0.14F, 0.17F, 0.6F, 0xFFE6B0));
			l.add(new Part(-0.14F, -0.24F, 0.5F, 0.24F, 0.095F, 0.095F, 0.55F, 0xFFFFFF));
			return l.toArray(new Part[0]);
		}

		@Override
		void render(Ctx c, float age, double now) {
			Vector3f head = c.rel(at(now));
			Vector3f dir = vec(vel).normalize();
			float near = sm((head.length() - radius * 0.7F) / (radius * 2.2F));
			if (near < 0.03F) {
				return;
			}
			float shrink = scale(now);
			if (shrink < 0.02F) {
				return;
			}
			float R = radius * Math.min(1.0F, 0.55F + age / 3.0F) * near * shrink;
			float t = age;
			// retenu : la traînée se résorbe vite (elle est aspirée avec le poing)
			float travelled = (float) (vel.length() * (held ? Math.max(0.0F, heldAge - (age - heldAge) * 2.0F) : age)) * shrink;
			float lenA = Math.min(radius * 8.0F, travelled * 0.85F + R * 0.4F), lenB = Math.min(radius * 5.0F, travelled * 0.6F + R * 0.3F);
			Vector3f back = new Vector3f(dir).negate();
			Quaternionf q = new Quaternionf().rotationTo(0, 0, 1, dir.x, dir.y, dir.z);
			int segs = c.far ? 5 : 9;
			// ---- immense traînée
			c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.TRAIL), (pose, vc) -> {
				FlameMesh.trail(vc, pose, new Vector3f(head).add(new Vector3f(back).mul(R * 0.5F)), back, lenA, R * 2.2F, t * 2.0F,
						FlameMesh.argb(0.9F * near, 0xFFFFFF), segs, id);
				FlameMesh.trail(vc, pose, new Vector3f(head).add(new Vector3f(back).mul(R * 0.7F)), back, lenB, R * 1.2F, t * 3.0F,
						FlameMesh.argb(near, 0xFFFFFF), segs, id + 3.0F);
			});
			// ---- flammes qui s'arrachent du poing vers l'arrière (repère du monde : sprites face caméra)
			c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.SHEET), (pose, vc) -> {
				int n = c.far ? 16 : 40;
				float life = 7.0F;
				for (int i = 0; i < n; i++) {
					float h1 = FlameMesh.hash(i * 19 + 4), h2 = FlameMesh.hash(i * 23 + 9), h3 = FlameMesh.hash(i * 37 + 1);
					float tt = (t * 1.2F + h1 * life) % life;
					float k = tt / life;
					float a = h2 * Mth.TWO_PI;
					Vector3f local = new Vector3f(Mth.cos(a) * R * (0.35F + 0.25F * h3), Mth.sin(a) * R * (0.3F + 0.25F * h3), R * (0.1F - 0.3F * h1));
					Vector3f out = new Vector3f(Mth.cos(a), Mth.sin(a), 0);
					q.transform(local);
					q.transform(out);
					Vector3f p = new Vector3f(head).add(local).add(new Vector3f(back).mul(k * R * 3.2F)).add(new Vector3f(out).mul(k * R * 0.6F));
					Vector3f axis = new Vector3f(back).add(new Vector3f(out).mul(0.35F)).normalize();
					float s = R * (0.75F + 0.8F * h2) * sm(k / 0.12F) * (1.0F - 0.45F * k);
					int rgb = k < 0.4F ? 0xFFFFFF : 0xFFC090;
					// elles partent vers l arrière, donc vers le lanceur : estompées près de sa caméra
					float camFade = sm((p.length() - 4.0F) / 9.0F);
					if (camFade < 0.02F) {
						continue;
					}
					FlameMesh.sprite(vc, pose, p, axis, s, s * 0.62F, FlameMesh.argb((1.0F - 0.5F * k) * near * camFade, rgb), (int) (t * 0.8F) + i * 3, h3 > 0.5F);
				}
			});
			// ---- le poing modelé (repère du poing)
			c.ps.pushPose();
			c.ps.translate(head.x, head.y, head.z);
			c.ps.rotate(q);
			int sl = c.far ? 10 : 16, st = c.far ? 7 : 11;
			c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.SURFACE), (pose, vc) -> {
				// peau de feu : flammes à veines rouges qui défilent à la surface de chaque volume (le poing EST du feu)
				for (Part p : PARTS) {
					FlameMesh.blob(vc, pose, new Vector3f(p.x() * R, p.y() * R, p.z() * R), p.hx() * R * 1.05F, p.hy() * R * 1.05F, p.hz() * R * 1.05F,
							p.e(), FlameMesh.argb(0.7F, 0xFFFFFF), sl, st, t * 2.0F + p.x() * 5, 0.03F, 0.06F);
				}
			});
			c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.CORE), (pose, vc) -> {
				for (Part p : PARTS) {
					FlameMesh.blob(vc, pose, new Vector3f(p.x() * R, p.y() * R, p.z() * R), p.hx() * R, p.hy() * R, p.hz() * R, p.e(),
							FlameMesh.argb(1.0F, p.rgb()), sl, st, t * 2.0F + p.y() * 4, 0.02F, 0.03F);
				}
			});
			c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.SURFACE), (pose, vc) ->
					// enveloppe de chaleur qui ondule autour du poing
					FlameMesh.blob(vc, pose, new Vector3f(0, 0, R * 0.02F), R * 0.68F, R * 0.6F, R * 0.8F, 1.0F, FlameMesh.argb(0.14F, 0xFFFFFF),
							18, 12, t * 3.0F, 0.06F, 0.14F));
			c.ps.popPose();
			// ---- flammes qui lèchent le poing lui-même (jointures, dos de la main), tirées vers l arrière par la vitesse
			c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.SHEET), (pose, vc) -> {
				for (int i = 0; i < (c.far ? 6 : 16); i++) {
					Part p = PARTS[2 + (i % (PARTS.length - 2))];
					float h1 = FlameMesh.hash(i * 29 + 5);
					Vector3f local = new Vector3f(p.x() * R, (p.y() + p.hy() * 0.8F) * R, p.z() * R);
					q.transform(local);
					Vector3f upW = new Vector3f(0, 1, 0);
					q.transform(upW);
					Vector3f axis = new Vector3f(upW).mul(0.8F).add(new Vector3f(back).mul(0.9F)).normalize();
					Vector3f base = new Vector3f(head).add(local);
					float camFade = sm((base.length() - 4.0F) / 9.0F);
					float s = R * (0.55F + 0.45F * h1) * (0.85F + 0.25F * Mth.sin(t * 1.3F + i));
					FlameMesh.sprite(vc, pose, base.sub(new Vector3f(axis).mul(s * 0.2F)), axis, s, s * 0.6F, FlameMesh.argb(near * camFade, 0xFFFFFF),
							(int) (t * 0.9F) + i * 5, i % 2 == 0);
				}
			});
			c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.GLOW), (pose, vc) -> {
				FlameMesh.glow(vc, pose, head, R * 2.6F, FlameMesh.argb(0.5F * near, 0xFF7A1C), c.camRot, t * 0.05F);
				FlameMesh.glow(vc, pose, new Vector3f(head).add(new Vector3f(dir).mul(R * 0.3F)), R * 1.3F, FlameMesh.argb(0.55F * near, 0xFFF0B0), c.camRot,
						-t * 0.05F);
				FlameMesh.embers(vc, pose, head, c.far ? 8 : 26, R * 0.09F, 1.0F, 12.0F, t, 0.16F, near, c.camRot, id, true);
			});
		}
	}

	// ================================================================== explosion (Hiken, Entei)

	/**
	 * Explosion en plusieurs temps : flash, boule de feu qui gonfle, ondes de choc au sol, anneaux de feu, flammes
	 * géantes qui montent, colonne de fumée, braises qui retombent. grand = Entei (plus grand, plus long, plus riche).
	 */
	static final class Explosion extends Fx {
		final float radius;
		final boolean grand;
		final float power;

		Explosion(double now, Vec3 pos, float radius, boolean grand, float power) {
			super(0, now, pos, grand ? 150 : 70);
			this.radius = radius;
			this.grand = grand;
			this.power = power;
		}

		@Override
		void tick(ClientLevel level, float age, boolean far, RandomSource r) {
			float R = radius;
			if (age < 2) {
				level.addParticle(ParticleTypes.EXPLOSION_EMITTER, pos.x, pos.y + 1, pos.z, 0, 0, 0);
				for (int i = 0; i < (far ? 10 : 40); i++) {
					level.addParticle(ParticleTypes.LAVA, pos.x + r.nextGaussian() * R * 0.3, pos.y + 1, pos.z + r.nextGaussian() * R * 0.3, 0, 0, 0);
				}
			}
			// colonne de fumée
			if (age > 8 && age < life - 20) {
				int n = far ? 1 : (grand ? 4 : 2);
				for (int i = 0; i < n; i++) {
					level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, pos.x + r.nextGaussian() * R * 0.25, pos.y + R * 0.3 + r.nextDouble() * R * 0.4,
							pos.z + r.nextGaussian() * R * 0.25, 0, 0.12 + r.nextDouble() * 0.08, 0);
				}
			}
			// braises qui retombent, feu résiduel
			if (age > 6 && age < 60 && !far) {
				for (int i = 0; i < (grand ? 4 : 2); i++) {
					double a = r.nextDouble() * Math.PI * 2, d = R * Math.sqrt(r.nextDouble()) * 1.2;
					level.addParticle(ParticleTypes.FLAME, pos.x + Math.cos(a) * d, pos.y + 0.3, pos.z + Math.sin(a) * d, 0, 0.08, 0);
				}
			}
		}

		@Override
		void render(Ctx c, float age, double now) {
			Vector3f p = c.rel(pos);
			float R = radius;
			int segs = c.far ? 4 : 7;
			Vector3f up = new Vector3f(0, 1, 0);
			float scale = grand ? 1.0F : 0.9F;
			// 1) flash extrêmement lumineux
			if (age < 7) {
				float f = 1.0F - sm(age / 6.0F);
				c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.GLOW), (pose, vc) -> {
					FlameMesh.glow(vc, pose, p, R * 2.4F * (0.6F + 0.4F * sm(age / 2.0F)), FlameMesh.argb(f, 0xFFFFFF), c.camRot, 0);
					FlameMesh.glow(vc, pose, p, R * 3.6F, FlameMesh.argb(f * 0.6F, 0xFFD27A), c.camRot, 1);
				});
			}
			// 2) boule de feu qui gonfle puis se dissipe en montant
			float ballK = sm(age / (grand ? 10.0F : 7.0F));
			float ballFade = 1.0F - sm((age - (grand ? 18.0F : 12.0F)) / (grand ? 26.0F : 16.0F));
			if (ballFade > 0.01F) {
				float br = R * (0.2F + 0.75F * ballK) * scale;
				Vector3f bc = new Vector3f(p).add(0, br * 0.35F + age * 0.06F, 0);
				c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.CORE), (pose, vc) ->
						FlameMesh.shell(vc, pose, bc, br * 0.74F, FlameMesh.argb(ballFade, 0xFFFFFF), c.far ? 12 : 20, c.far ? 8 : 14, age * 2.0F, 0.02F, 0.12F));
				c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.SURFACE), (pose, vc) -> {
					FlameMesh.shell(vc, pose, bc, br, FlameMesh.argb(ballFade, 0xFFFFFF), c.far ? 14 : 24, c.far ? 10 : 16, age * 2.0F, 0.03F, 0.2F);
					FlameMesh.shell(vc, pose, bc, br * 1.12F, FlameMesh.argb(0.62F * ballFade, 0xFFFFFF), c.far ? 12 : 20, c.far ? 8 : 12, -age * 1.5F, -0.02F, 0.25F);
				});
				c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.FLAME), (pose, vc) ->
						FlameMesh.corona(vc, pose, bc, br, c.far ? 10 : (grand ? 28 : 16), 1.0F, 0.42F, age * 2.0F, age * 0.03F,
								FlameMesh.argb(ballFade, 0xFFFFFF), segs, (int) born));
			}
			// 3) ondes de choc au sol + anneaux de feu
			if (age < 26) {
				float k1 = sm(age / 14.0F), k2 = sm((age - 4.0F) / 16.0F);
				float f1 = 1.0F - sm((age - 6.0F) / 14.0F), f2 = 1.0F - sm((age - 10.0F) / 16.0F);
				c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.SHOCK), (pose, vc) -> {
					FlameMesh.ring(vc, pose, new Vector3f(p).add(0, 0.2F, 0), up, R * 1.6F * k1 * scale, R * (1.6F * k1 + 0.35F) * scale,
							FlameMesh.argb(f1 * 0.65F, 0xFFFFFF), 56, 0, 0.04F, age);
					if (age > 4) {
						FlameMesh.ring(vc, pose, new Vector3f(p).add(0, 0.25F, 0), up, R * 1.15F * k2 * scale, R * (1.15F * k2 + 0.3F) * scale,
								FlameMesh.argb(f2 * 0.5F, 0xFFFFFF), 48, 0, 0.05F, age);
					}
				});
				{
					c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.RING), (pose, vc) -> {
						FlameMesh.ring(vc, pose, new Vector3f(p).add(0, R * 0.5F, 0), new Vector3f(0.3F, 1, 0.2F).normalize(), R * 1.8F * k1, R * 2.3F * k1,
								FlameMesh.argb(f1, 0xFFFFFF), 48, age * 0.1F, 0.05F, age);
						FlameMesh.ring(vc, pose, new Vector3f(p).add(0, R * 0.6F, 0), new Vector3f(1, 0.35F, 0).normalize(), R * 1.4F * k2, R * 1.8F * k2,
								FlameMesh.argb(f2, 0xFFFFFF), 48, -age * 0.1F, 0.05F, age);
					});
				}
			}
			// 4) flammes géantes qui montent vers le ciel
			float flK = sm((age - 3.0F) / 12.0F), flF = 1.0F - sm((age - (grand ? 40.0F : 22.0F)) / (grand ? 40.0F : 22.0F));
			if (flK > 0 && flF > 0) {
				c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.FLAME), (pose, vc) -> {
					int n = c.far ? 8 : (grand ? 20 : 12);
					for (int i = 0; i < n; i++) {
						float h1 = FlameMesh.hash(i * 23 + (int) born), h2 = FlameMesh.hash(i * 41 + 9);
						float a = i * Mth.TWO_PI / n + h1 * 0.4F;
						float d = R * (0.25F + 0.55F * h2) * scale;
						Vector3f b = new Vector3f(p).add(Mth.cos(a) * d, 0, Mth.sin(a) * d);
						Vector3f dir = new Vector3f(Mth.cos(a) * 0.25F, 1.0F, Mth.sin(a) * 0.25F).normalize();
						FlameMesh.tongue(vc, pose, b, dir, R * (0.9F + 1.4F * h1) * flK * scale * (grand ? 1.4F : 1.0F), R * 0.55F * scale * flF, age * 2.0F,
								h1 * 40, 0.18F, FlameMesh.argb(flF, 0xFFFFFF), segs);
					}
				});
			}
			// 5) colonne de fumée sombre (plus courte pour le Hiken) et lueur résiduelle
			if (age > 6) {
				float sk = sm((age - 6.0F) / (grand ? 50.0F : 22.0F)), sf = 1.0F - sm((age - (grand ? 90.0F : 38.0F)) / (grand ? 55.0F : 28.0F));
				c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.SMOKE), (pose, vc) -> {
					for (int i = 0; i < (c.far ? 5 : 9); i++) {
						float y = R * (0.4F + i * 0.45F) * (0.4F + 0.6F * sk);
						float sz = R * (0.6F + 0.12F * i) * (0.5F + 0.5F * sk);
						FlameMesh.glow(vc, pose, new Vector3f(p).add(Mth.sin(i * 1.7F + age * 0.02F) * R * 0.15F, y, 0), sz,
								FlameMesh.argb(0.55F * sf, 0x3A302A), c.camRot, i * 0.9F + age * 0.01F);
					}
					// champignon au sommet
					FlameMesh.glow(vc, pose, new Vector3f(p).add(0, R * 4.5F * sk, 0), R * 2.0F * sk, FlameMesh.argb(0.5F * sf, 0x2E2622), c.camRot, age * 0.01F);
				});
			}
			c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.GLOW), (pose, vc) -> {
				float g = 1.0F - sm((age - 10.0F) / (grand ? 60.0F : 30.0F));
				FlameMesh.glow(vc, pose, new Vector3f(p).add(0, 0.6F, 0), R * 1.6F * scale, FlameMesh.argb(0.4F * g, 0xFF6A1A), c.camRot, 0.5F);
				// 6) braises projetées qui retombent
				FlameMesh.embers(vc, pose, new Vector3f(p).add(0, 0.5F, 0), c.far ? 14 : (grand ? 60 : 26), R * 0.06F, 9.0F, grand ? 60.0F : 34.0F, age,
						grand ? 0.2F : 0.14F, 1.0F, c.camRot, (int) born + 5, false);
			});
		}
	}
}
