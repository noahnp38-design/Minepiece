package minepiece.noah.client.mera;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.client.WadoShake;
import minepiece.noah.network.MeraFxPayload;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Effets 3D du Mera Mera no Mi dans le monde, entièrement côté client (aucune entité, aucune particule vanilla). Refonte
 * « toon » : le feu est dessiné comme dans un dessin animé, dans le style des autres fruits (MeraToon : flammes en
 * aplats nets, bouffées cel-shadées, volumes opaques cernés, lueur additive, secousse de caméra) :
 *  - Higan : balle de feu cernée (cœur blanc, bandes jaune / orange / rouge), flammes qui filent vers l'arrière,
 *    chapelet de bouffées qui rougissent puis deviennent fumée ; impact : éclat en étoile, bouffées, étincelles, trace ;
 *  - Hibashira : onde de choc et gerbe au sol, colonne de flammes animées qui montent en spirale, couronne de bouffées
 *    au sommet, étincelles, trace brûlée ; dissipation en fumée ;
 *  - Hiken : poing de feu modelé (volumes cel cernés), flammes arrachées vers l'arrière, traînée de bouffées ; explosion ;
 *  - explosion (Hiken, Entei) : éclat, boule de bouffées qui passent du blanc au rouge puis à la fumée, ondes de choc,
 *    flammes qui montent, gerbes d'étincelles, colonne de fumée (champignon pour l'Entei), trace brûlée, brasier.
 * Le soleil de l'Entei est dans EnteiSun. LOD : au-delà de LOD_FAR blocs, moins d'éléments.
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
	private static final Vector3f UP = new Vector3f(0, 1, 0);
	/** Nombre d'explosions d'Entei reçues (tests en jeu : savoir quand l'Entei touche le sol). */
	public static volatile int enteiExplosions;

	private MeraFx() {}

	// ------------------------------------------------------------------ contexte de rendu

	static final class Ctx {
		final PoseStack ps;
		final SubmitNodeCollector col;
		final Vec3 cam;
		final Quaternionf camRot;
		final ClientLevel level;
		final float partial;
		/** File triée de la géométrie translucide (toute l'image). */
		final MeraToon.Batch toon;
		boolean far;

		Ctx(PoseStack ps, SubmitNodeCollector col, Vec3 cam, Quaternionf camRot, ClientLevel level, float partial) {
			this.ps = ps;
			this.col = col;
			this.cam = cam;
			this.camRot = camRot;
			this.level = level;
			this.partial = partial;
			this.toon = new MeraToon.Batch(camRot);
		}

		Vector3f rel(Vec3 w) {
			return new Vector3f((float) (w.x - cam.x), (float) (w.y - cam.y), (float) (w.z - cam.z));
		}

		/** Volumes opaques cel (passe opaque). */
		void solid(MeraToon.Geometry g) {
			col.submitCustomGeometry(ps, MeraToon.solid(), g::emit);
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
			case MeraFxPayload.HIGAN_SHOT -> track(new Bullet(p.id(), now, pos, v, p.ticks(), p.owner()));
			case MeraFxPayload.HIGAN_HIT -> {
				untrack(p.id());
				if (p.b() > 0.5F) {
					add(new Burst(now, pos, v, Math.max(0.6F, p.a())));
				}
			}
			case MeraFxPayload.PILLAR -> {
				add(new Pillar(now, pos, p.a(), p.b(), p.ticks()));
				shake(pos, p.a() * 7.0F, 16, 2);
			}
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
					shake(pos, p.a() * 5.0F, 12, 3);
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
					enteiExplosions++;
					untrack(p.id());
					add(new Explosion(now, pos, p.a(), true, Math.max(0.3F, p.ticks() / 100.0F)));
					shake(pos, p.a() * 5.0F, 24, 4);
				} else if (TRACKED.get(p.id()) instanceof EnteiSun sun) {
					sun.fizzle(now);
				}
			}
			default -> {}
		}
	}

	/** Secousse de la caméra du joueur local s'il est assez près. */
	private static void shake(Vec3 at, float range, int ticks, int strength) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		double d = mc.player.position().distanceTo(at);
		if (d < range) {
			float k = 1.0F - (float) (d / range);
			WadoShake.start(ticks, Math.max(1, Math.round(strength * (0.4F + 0.6F * k))));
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

	/** Tests en jeu : position affichée du soleil d'Entei à l'instant donné (null s'il n'y en a pas). */
	public static Vec3 enteiSunAt(double now) {
		for (Fx f : TRACKED.values()) {
			if (f instanceof EnteiSun s && !s.dead) {
				return s.at(now);
			}
		}
		return null;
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
		c.toon.time = (float) (now % 24000.0);
		for (Fx fx : EFFECTS) {
			float age = (float) (now - fx.born);
			if (fx.dead || age < 0 || age > fx.life) {
				continue;
			}
			c.far = fx.at(now).distanceTo(cam) > LOD_FAR;
			fx.render(c, age, now);
		}
		c.toon.flush(c.ps, c.col);
	}

	static float sm(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}

	static float out(float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		return 1.0F - (1.0F - k) * (1.0F - k) * (1.0F - k);
	}

	static Vector3f vec(Vec3 v) {
		return new Vector3f((float) v.x, (float) v.y, (float) v.z);
	}

	/** Image d'animation des flammes (une nouvelle toutes les 2 ticks). */
	static int frame(float age, int offset) {
		// mèches 3D : la graine reste fixe (l'animation vient du temps de la file, MeraToon.Batch.time)
		return offset;
	}

	/** Dessus du sol sous le point (jusqu'à down blocs en dessous) ; NaN si rien. */
	static double groundY(ClientLevel level, Vec3 at, int up, int down) {
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		int x0 = Mth.floor(at.x), z0 = Mth.floor(at.z), y0 = Mth.floor(at.y);
		for (int yy = y0 + up; yy >= y0 - down; yy--) {
			p.set(x0, yy, z0);
			BlockState st = level.getBlockState(p);
			if (!st.getCollisionShape(level, p).isEmpty() || !st.getFluidState().isEmpty()) {
				return yy + 1.0;
			}
		}
		return Double.NaN;
	}

	// ================================================================== W : Higan

	/** Balle de feu : volume cerné (cœur blanc), flammes qui filent vers l'arrière, chapelet de bouffées. */
	static final class Bullet extends Fx {
		final Vec3 start;
		final Vec3 vel;
		final int owner;

		Bullet(int id, double now, Vec3 pos, Vec3 vel, int ticks, int owner) {
			super(id, now, pos, ticks + 2);
			this.start = pos;
			this.vel = vel;
			this.owner = owner;
		}

		@Override
		Vec3 at(double now) {
			return start.add(vel.scale(Math.max(0.0, now - born)));
		}

		@Override
		void render(Ctx c, float age, double now) {
			Vector3f head = c.rel(at(now));
			Vector3f dir = vec(vel).normalize();
			Vector3f back = new Vector3f(dir).negate();
			float grow = Math.min(1.0F, 0.45F + age / 2.0F);
			float travelled = (float) (vel.length() * age);
			// éclat au bout du doigt au départ
			if (age < 2.5F) {
				Vector3f muzzle = c.rel(start).add(new Vector3f(dir).mul(0.35F));
				float k = 1.0F - sm(age / 2.5F);
				c.toon.star(muzzle, 0.42F * (0.7F + 0.3F * k), MeraToon.argb(k, 0xFFFFFF), id * 0.7F);
				c.toon.glow(muzzle, 0.9F, 0xFFC050, 0.7F * k);
			}
			if (head.lengthSquared() < 0.7F * 0.7F) {
				return;   // tout juste sortie du doigt : elle ne doit pas couvrir la vue
			}
			Quaternionf q = new Quaternionf().rotationTo(0, 0, 1, dir.x, dir.y, dir.z);
			float R = 0.24F * grow;
			// boule de feu simulée dans Blender (premières images de la planche d'explosion : la boule incandescente)
			c.toon.explosion(new Vector3f(head).add(new Vector3f(dir).mul(R * 0.2F)), R * 2.3F, MeraToon.argb(1.0F, 0xFFFFFF), age * 0.5F + id,
					3.0F + (age * 1.5F + id) % 5.0F);
			// flammes qui filent vers l'arrière (une grande au centre, deux sur les côtés qui tournent)
			c.toon.flame(new Vector3f(head).add(new Vector3f(dir).mul(R * 0.6F)), back, 1.25F * grow, 0.62F * grow, MeraToon.argb(1.0F, 0xFFFFFF),
					frame(age * 2.0F, id), (id & 1) == 0);
			if (!c.far) {
				Vector3f a = new Vector3f(), b = new Vector3f();
				MeraToon.basis(dir, a, b);
				for (int i = 0; i < 2; i++) {
					float ang = i * Mth.PI + age * 0.8F;
					Vector3f off = new Vector3f(a).mul(Mth.cos(ang)).add(new Vector3f(b).mul(Mth.sin(ang)));
					Vector3f ax = new Vector3f(back).add(new Vector3f(off).mul(0.45F)).normalize();
					c.toon.flame(new Vector3f(head).add(new Vector3f(off).mul(R * 0.6F)), ax, 0.8F * grow, 0.42F * grow, MeraToon.argb(0.95F, 0xFFFFFF),
							frame(age * 2.0F, id + 3 + i), i == 0);
				}
			}
			// chapelet de bouffées : de plus en plus rouges, puis fumée
			int n = c.far ? 3 : 6;
			for (int j = 0; j < n; j++) {
				float s = 0.75F + j * 0.55F;
				if (s > travelled - 0.3F) {
					break;
				}
				float k = (j + 1.0F) / (n + 1.0F);
				Vector3f p = new Vector3f(head).add(new Vector3f(back).mul(s)).add(0, k * 0.15F, 0);
				// traînée : feu simulé qui rougit puis devient fumée (images de plus en plus avancées de l'explosion)
				c.toon.explosion(p, 0.42F * (1.0F - 0.4F * k) * grow, MeraToon.argb(0.95F * (1.0F - 0.45F * k), 0xFFFFFF),
						MeraToon.hash(id, j) * 6.0F + age * 0.2F, 9 + j * 3);
			}
			c.toon.glow(head, 1.5F, 0xFFA040, 0.55F);
		}
	}

	/** Petite explosion (impact du Higan) : éclat en étoile, bouffées, étincelles, trace brûlée. */
	static final class Burst extends Fx {
		final Vector3f normal;
		final float size;
		final int seed;

		Burst(double now, Vec3 pos, Vec3 normal, float size) {
			super(0, now, pos, 70);
			Vector3f n = vec(normal);
			this.normal = n.lengthSquared() < 1.0E-4F ? new Vector3f(0, 1, 0) : n.normalize();
			this.size = size;
			this.seed = (int) (now * 31 + pos.x * 7 + pos.z * 13);
		}

		@Override
		void render(Ctx c, float age, double now) {
			Vector3f p = c.rel(pos);
			// trace brûlée (sur le sol seulement)
			if (normal.y > 0.6F) {
				float f = 1.0F - sm((age - 40.0F) / 30.0F);
				c.toon.decal(new Vector3f(p).add(0, 0.03F, 0), size * 0.75F * (0.6F + 0.4F * sm(age / 3.0F)), MeraToon.hash(seed, 1) * 6.28F,
						MeraToon.argb(0.9F * f, 0xFFFFFF), MeraToon.SCORCH);
			}
			if (age > 26) {
				return;
			}
			if (age < 4) {
				float k = 1.0F - sm(age / 4.0F);
				c.toon.star(new Vector3f(p).add(new Vector3f(normal).mul(0.2F)), size * (0.55F + 0.35F * sm(age / 1.5F)), MeraToon.argb(k, 0xFFFFFF),
						MeraToon.hash(seed, 2) * 6.28F);
			}
			// explosion simulée dans Blender : une boule principale et deux plus petites, décalées dans le temps
			int n = c.far ? 1 : 3;
			for (int i = 0; i < n; i++) {
				Vector3f d = MeraToon.dir(seed, i * 3, 0.4F).add(new Vector3f(normal).mul(0.7F)).normalize();
				float h = MeraToon.hash(seed, i * 5 + 1);
				float tt = age - i * 1.5F;
				if (tt < 0) {
					continue;
				}
				Vector3f q = new Vector3f(p).add(new Vector3f(normal).mul(size * 0.25F)).add(new Vector3f(d).mul(i == 0 ? 0 : size * 0.35F * out(tt / 8.0F)));
				float s = size * (i == 0 ? 0.85F : 0.5F + 0.2F * h) * (0.5F + 0.6F * out(tt / 7.0F));
				c.toon.explosion(q, s, MeraToon.argb(1.0F, 0xFFFFFF), h * 6.28F, tt * 1.3F);
			}
			if (!c.far && age < 12) {
				for (int i = 0; i < 8; i++) {
					Vector3f d = MeraToon.dir(seed, 50 + i * 3, 0.5F).add(new Vector3f(normal).mul(0.5F)).normalize();
					float t = age / 10.0F;
					Vector3f head = new Vector3f(p).add(new Vector3f(d).mul(size * 2.0F * out(t))).add(0, -0.4F * t * t, 0);
					Vector3f tail = new Vector3f(head).sub(new Vector3f(d).mul(size * 0.45F * (1.0F - t)));
					c.toon.spark(tail, head, 0.09F, MeraToon.argb(1.0F - sm((age - 6.0F) / 6.0F), 0xFFE070));
				}
			}
			c.toon.glow(p, size * 2.4F, 0xFFA040, 0.9F * (1.0F - sm(age / 9.0F)));
		}
	}

	// ================================================================== X : Hibashira

	/**
	 * Hibashira en TORNADE DE FEU : un entonnoir de flammes (étroit au sol, large en haut) qui tourne très vite sur
	 * lui-même ; cinq bras de flammes couchées dans le sens de la rotation montent en spirale le long de la paroi, un cœur
	 * de flammes blanches file droit vers le ciel, des bouffées et des rochers arrachés au sol tournoient en montant, un
	 * nuage sombre tourne au sommet. Au sol : le terrain se fissure (fissures rougeoyantes), onde de choc et gerbe de débris
	 * à l'éruption, l'air est aspiré vers la base (traits qui convergent en spirale), trace brûlée. Dissipation : la
	 * tornade s'amincit et se soulève, les flammes rapetissent, la fumée reste.
	 */
	static final class Pillar extends Fx {
		final float radius;
		final float height;
		final int duration;
		final int seed;

		Pillar(double now, Vec3 base, float radius, float height, int duration) {
			super(0, now, base, duration + 14);
			this.radius = radius;
			this.height = height;
			this.duration = duration;
			this.seed = (int) (now * 17 + base.x * 3 + base.z * 5);
		}

		float h(float age) {
			if (age < P_BURST) {
				return height * 0.1F * age / P_BURST;
			}
			float k = Math.min(1.0F, (age - P_BURST) / P_RISE);
			return height * (0.1F + 0.9F * (1 - (1 - k) * (1 - k)));
		}

		/** Rayon de l'entonnoir à la hauteur y (0..H) : étroit au sol, large en haut. */
		float rf(float y, float fade) {
			float u = Mth.clamp(y / height, 0.0F, 1.0F);
			return radius * (0.42F + 1.35F * (float) Math.pow(u, 1.35F)) * (0.55F + 0.45F * fade);
		}

		@Override
		void render(Ctx c, float age, double now) {
			Vector3f base = c.rel(pos);
			float h = h(age);
			float fade = age > duration - P_FADE ? 1.0F - sm((age - (duration - P_FADE)) / P_FADE) : 1.0F;
			float gone = 1.0F - sm((age - duration) / 12.0F);
			float lift = (1.0F - fade) * height * 0.35F;
			float R = radius;
			MeraToon.Batch t = c.toon;
			float spin = age * 0.34F;   // la tornade tourne vite (sens trigonométrique vu de dessus)

			// ---- sol : fissures rougeoyantes et trace brûlée
			float ground = sm(age / 4.0F) * (1.0F - sm((age - duration) / 12.0F));
			t.decal(new Vector3f(base).add(0, 0.03F, 0), R * 2.0F * sm(age / 5.0F), MeraToon.hash(seed, 3) * 6.28F,
					MeraToon.argb(0.92F * ground, 0xFFFFFF), MeraToon.SCORCH);
			t.decal(new Vector3f(base).add(0, 0.05F, 0), R * 2.0F * out(age / 7.0F), MeraToon.hash(seed, 4) * 6.28F,
					MeraToon.argb(ground * (0.75F + 0.25F * Mth.sin(age * 0.4F)), 0xFFFFFF), MeraToon.CRACKS);
			// ---- éruption : éclat, ondes de choc, gerbe de rochers et de poussière
			if (age < 18) {
				float k = out(age / 8.0F), f = 1.0F - sm((age - 6.0F) / 10.0F);
				t.ring(new Vector3f(base).add(0, 0.2F, 0), UP, R * 0.4F + R * 2.6F * k, R * 0.9F + R * 3.0F * k, MeraToon.argb(f, 0xFFFFFF), 40, age * 0.04F);
				if (age > 3) {
					float k2 = out((age - 3.0F) / 10.0F);
					t.ring(new Vector3f(base).add(0, 0.25F, 0), UP, R * 1.6F * k2, R * (1.6F * k2 + 0.4F), MeraToon.argb(f * 0.8F, 0xFFE0B0), 32, 1.0F);
				}
				if (age < 5) {
					t.star(new Vector3f(base).add(0, R * 0.5F, 0), R * (1.3F + 0.6F * sm(age / 2.0F)), MeraToon.argb(1.0F - sm(age / 5.0F), 0xFFFFFF), 0.3F);
				}
				for (int i = 0; i < (c.far ? 8 : 16); i++) {
					float a = i * Mth.TWO_PI / 16 + MeraToon.hash(seed, i) * 0.4F;
					float hh = MeraToon.hash(seed, i + 40);
					float rr = R * (0.6F + 2.2F * out(age / 10.0F));
					Vector3f q = new Vector3f(base).add(Mth.cos(a) * rr, R * 0.25F + age * 0.04F, Mth.sin(a) * rr);
					t.puff(q, R * (0.32F + 0.15F * hh) * (0.6F + 0.5F * k) * f, MeraToon.argb(1.0F, MeraToon.lerpRgb(0x8A7462, 0x5E4E42, hh)), hh * 6.0F,
							seed + i);
				}
			}
			// rochers arrachés : projetés à l'éruption (paraboles), qui retombent
			if (age < 26 && !c.far) {
				c.solid((pose, vc) -> {
					for (int i = 0; i < 12; i++) {
						float hh = MeraToon.hash(seed, 60 + i);
						float a = i * Mth.TWO_PI / 12 + hh;
						float sp = R * (0.12F + 0.1F * MeraToon.hash(seed, 80 + i));
						float vy = 0.5F + 0.35F * MeraToon.hash(seed, 90 + i);
						float tt = age;
						Vector3f q = new Vector3f(base).add(Mth.cos(a) * (R * 0.5F + sp * tt), Math.max(0.0F, vy * tt - 0.045F * tt * tt), Mth.sin(a) * (R * 0.5F + sp * tt));
						float s = 0.22F + 0.2F * hh;
						Quaternionf rot = new Quaternionf().rotationXYZ(age * 0.3F + i, age * 0.2F, i * 0.7F);
						MeraToon.blob(vc, pose, q, s, s * 0.8F, s * 0.9F, rot, MeraToon.RAMP_ROCK, MeraToon.RAMP_DARK_OUTLINE, s * 0.1F, i, 0.25F, 6, 4);
					}
				});
			}
			if (h < 0.3F || gone <= 0.02F) {
				return;
			}
			Vector3f lifted = new Vector3f(base).add(0, lift, 0);
			// ---- l'air aspiré vers la base : traits qui convergent en spirale au ras du sol
			if (!c.far && fade > 0.3F) {
				for (int i = 0; i < 16; i++) {
					float hh = MeraToon.hash(seed, 700 + i);
					float tt = (age * 0.06F + hh) % 1.0F;
					float rr = R * (5.5F - 4.0F * tt);
					float a = hh * Mth.TWO_PI + spin * 0.4F + tt * 2.2F;
					Vector3f hd = new Vector3f(base).add(Mth.cos(a) * rr, 0.4F + hh * 1.5F, Mth.sin(a) * rr);
					Vector3f dirIn = new Vector3f(-Mth.cos(a), 0, -Mth.sin(a)).add(new Vector3f(-Mth.sin(a), 0, Mth.cos(a)).mul(0.8F)).normalize();
					t.spark(new Vector3f(hd).sub(new Vector3f(dirIn).mul(R * 0.9F)), hd, 0.1F, MeraToon.argb(0.55F * fade * Mth.sin(tt * Mth.PI), 0xFFF2D8));
				}
			}
			// ---- lueur du cœur
			int ng = Math.max(2, (int) (h / (R * 1.4F)));
			for (int i = 0; i < ng; i++) {
				float y = (i + 0.5F) * h / ng;
				t.glow(new Vector3f(lifted).add(0, y, 0), rf(y, fade) * 1.6F, 0xFFA030, 0.4F * fade);
			}
			t.glow(new Vector3f(lifted).add(0, R * 0.6F, 0), R * 4.0F, 0xFF5A18, 0.3F * fade);
			// ---- l'entonnoir modelé dans Blender (tornado.mesh : rainures en spirale) : trois couches de feu qui tournent à
			//      des vitesses différentes, la texture de feu défile vers le haut ; bords estompés (volume, pas une coque)
			MeraMesh funnel = MeraMesh.get("tornado");
			final float hf = h, a0 = sm(fade * 2.0F) * gone, sp = spin;
			// le maillage va de 0,42 (sol) à 1 (haut) : à l'échelle de l'entonnoir rf(h) au sommet
			final float sxz = rf(h, fade) / 1.0F;
			c.col.submitCustomGeometry(c.ps, net.minecraft.client.renderer.rendertype.RenderTypes.entityTranslucentEmissive(MeraMesh.FIRE_SCROLL),
					(pose, vc) -> {
						funnel.drawFire(vc, pose, lifted, new Quaternionf().rotationY(-sp), sxz * 1.06F, hf, sxz * 1.06F, sp * 0.05F, -age * 0.05F, 1.0F,
								1.0F, MeraToon.argb(0.85F * a0, 0xFFFFFF), MeraToon.argb(0.0F, 0xFF8030));
						funnel.drawFire(vc, pose, lifted, new Quaternionf().rotationY(-sp * 1.6F + 1.3F), sxz * 0.72F, hf * 0.98F, sxz * 0.72F,
								0.33F - sp * 0.04F, -age * 0.08F, 1.0F, 1.0F, MeraToon.argb(0.9F * a0, 0xFFFFFF), MeraToon.argb(0.05F * a0, 0xFFA040));
						funnel.drawFire(vc, pose, lifted, new Quaternionf().rotationY(-sp * 2.2F + 2.6F), sxz * 0.38F, hf * 0.96F, sxz * 0.38F,
								0.66F, -age * 0.11F, 1.0F, 1.0F, MeraToon.argb(a0, 0xFFF8E0), MeraToon.argb(0.2F * a0, 0xFFD070));
					});
			// ---- paroi de l'entonnoir : cinq bras de flammes couchées dans le sens de la rotation, qui montent en spirale
			int arms = 5;
			int per = c.far ? 6 : 12;
			for (int arm = 0; arm < arms; arm++) {
				for (int j = 0; j < per; j++) {
					float u = (j + (age * 0.09F + arm * 0.37F) % 1.0F) / per;   // défile vers le haut
					float y = u * h;
					float ang = arm * Mth.TWO_PI / arms + y * 0.42F / Math.max(1.0F, R * 0.3F) + spin;
					float r = rf(y, fade);
					Vector3f p = new Vector3f(lifted).add(Mth.cos(ang) * r, y, Mth.sin(ang) * r);
					// tangente de la rotation (sens trigonométrique) : les flammes sont couchées par le vent
					Vector3f tan = new Vector3f(-Mth.sin(ang), 0, Mth.cos(ang));
					Vector3f axis = new Vector3f(tan).mul(-0.85F).add(0, 0.6F, 0).normalize();
					float env = sm(u / 0.08F) * (1.0F - 0.6F * sm((u - 0.85F) / 0.15F));
					float hh = MeraToon.hash(seed, 1000 + arm * 64 + j);
					float size = R * (0.85F + 0.5F * hh) * (0.7F + 0.6F * u) * env * (0.4F + 0.6F * fade);
					t.flame(p, axis, size, size * 0.62F, MeraToon.argb(sm(fade * 2.5F) * gone, 0xFFFFFF), frame(age * 1.4F, arm * 7 + j * 3), (j & 1) == 0);
				}
			}
			// ---- cœur : flammes blanches qui filent droit vers le ciel au centre
			int nc = c.far ? 8 : 16;
			for (int i = 0; i < nc; i++) {
				float h1 = MeraToon.hash(seed, 2000 + i), h2 = MeraToon.hash(seed, 2100 + i);
				float k = (age * (0.1F + 0.04F * h1) + h2) % 1.0F;
				float y = k * h;
				float a = h1 * Mth.TWO_PI + spin * 1.3F;
				float rr = rf(y, fade) * 0.35F * h2;
				float size = R * (0.9F + 0.5F * h1) * sm(k / 0.1F) * (1.0F - 0.6F * k) * (0.4F + 0.6F * fade);
				t.flame(new Vector3f(lifted).add(Mth.cos(a) * rr, y - size * 0.3F, Mth.sin(a) * rr), UP, size, size * 0.58F,
						MeraToon.argb(sm(fade * 2.5F) * gone, 0xFFFFFF), frame(age * 1.6F, i * 5), (i & 1) == 0);
			}
			// ---- bouffées de feu qui tournoient en montant le long de la paroi
			for (int i = 0; i < (c.far ? 6 : 14); i++) {
				float hh = MeraToon.hash(seed, 300 + i);
				float k = (age * 0.035F + hh) % 1.0F;
				float y = k * h * 0.95F;
				float a = hh * Mth.TWO_PI * 3.0F + spin * 1.1F;
				float r = rf(y, fade) * 1.12F;
				t.puff(new Vector3f(lifted).add(Mth.cos(a) * r, y, Mth.sin(a) * r), R * (0.45F + 0.25F * hh) * (0.6F + 0.6F * k) * fade,
						MeraToon.argb(1.0F, MeraToon.fire(0.22F + 0.35F * k)), hh * 6.0F + age * 0.08F, seed + i);
			}
			// ---- rochers arrachés qui tournent en montant
			if (!c.far && fade > 0.2F) {
				c.solid((pose, vc) -> {
					for (int i = 0; i < 9; i++) {
						float hh = MeraToon.hash(seed, 400 + i);
						float k = (age * 0.025F + hh) % 1.0F;
						float y = k * h * 0.9F;
						float a = hh * Mth.TWO_PI * 2.0F + spin * 1.2F;
						float r = rf(y, fade) * (1.05F + 0.2F * MeraToon.hash(seed, 420 + i));
						Vector3f q = new Vector3f(lifted).add(Mth.cos(a) * r, y, Mth.sin(a) * r);
						float s = (0.25F + 0.25F * hh) * sm(k / 0.1F) * fade;
						Quaternionf rot = new Quaternionf().rotationXYZ(age * 0.25F + i, age * 0.31F, i * 1.3F);
						MeraToon.blob(vc, pose, q, s, s * 0.75F, s * 0.9F, rot, MeraToon.RAMP_ROCK, MeraToon.RAMP_DARK_OUTLINE, s * 0.1F, i, 0.25F, 6, 4);
					}
				});
			}
			// ---- nuage sombre qui tourne au sommet (et reste pendant la dissipation)
			int ncl = c.far ? 7 : 14;
			for (int i = 0; i < ncl; i++) {
				float hh = MeraToon.hash(seed, 500 + i);
				float a = i * Mth.TWO_PI / ncl + spin * 0.35F;
				float rr = rf(h, 1.0F) * (0.6F + 0.6F * hh) * (1.0F + (1.0F - fade) * 0.6F);
				Vector3f p = new Vector3f(lifted).add(Mth.cos(a) * rr, h * 1.02F + R * 0.3F * Mth.sin(age * 0.2F + i) + (1.0F - fade) * R * 2.0F, Mth.sin(a) * rr);
				int col = MeraToon.lerpRgb(0x5A4C44, 0x2E2826, hh);
				if (i % 3 == 0) {
					col = MeraToon.lerpRgb(col, MeraToon.fire(0.45F), 0.5F * fade);   // reflets de feu sous le nuage
				}
				t.puff(p, R * (0.9F + 0.4F * hh) * sm((age - 6.0F) / 10.0F) * (0.9F + 0.4F * (1.0F - fade)), MeraToon.argb(gone, col), hh * 6.0F + age * 0.02F,
						seed + 50 + i);
			}
			// ---- étincelles emportées par le tourbillon
			if (!c.far) {
				for (int i = 0; i < 22; i++) {
					float hh = MeraToon.hash(seed, 800 + i);
					float k = (age * 0.07F + hh) % 1.0F;
					float y = k * h;
					float a = hh * Mth.TWO_PI * 4.0F + spin * 1.5F;
					float r = rf(y, fade) * 1.25F;
					Vector3f hd = new Vector3f(lifted).add(Mth.cos(a) * r, y, Mth.sin(a) * r);
					Vector3f tan = new Vector3f(-Mth.sin(a), 0.35F, Mth.cos(a)).normalize();
					t.spark(new Vector3f(hd).sub(new Vector3f(tan).mul(R * 0.7F)), hd, 0.12F, MeraToon.argb(fade * (1.0F - k), 0xFFE070));
				}
			}
		}
	}

	// ================================================================== C : Hiken

	/**
	 * Hiken : un poing de feu modelé (dos de la main, quatre doigts repliés, pouce, poignet) en volumes cel cernés de rouge
	 * sombre, dont la surface bouillonne ; des flammes en aplats s'en arrachent vers l'arrière, longue traînée de bouffées
	 * qui rougissent puis fument, étincelles. Il grandit en s'éloignant du lanceur (jamais à travers sa caméra).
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

		/** Un volume du poing (repère du poing : +Z vers l'avant, +Y en haut, +X à droite). */
		private record Part(float x, float y, float z, float hx, float hy, float hz) {}

		private static final Part[] PARTS = buildParts();

		private static Part[] buildParts() {
			List<Part> l = new ArrayList<>();
			l.add(new Part(0.0F, 0.02F, -0.12F, 0.42F, 0.36F, 0.33F));    // dos de la main
			l.add(new Part(0.0F, -0.04F, -0.56F, 0.31F, 0.27F, 0.32F));   // poignet
			for (int i = 0; i < 4; i++) {
				float x = -0.315F + 0.21F * i;
				l.add(new Part(x, 0.2F, 0.3F, 0.095F, 0.13F, 0.17F));     // jointures
				l.add(new Part(x, -0.01F, 0.48F, 0.092F, 0.15F, 0.11F));  // phalange repliée devant
				l.add(new Part(x, -0.21F, 0.33F, 0.088F, 0.09F, 0.11F));  // bout du doigt sous la paume
			}
			l.add(new Part(-0.4F, -0.12F, 0.16F, 0.12F, 0.14F, 0.17F));   // pouce : base
			l.add(new Part(-0.14F, -0.24F, 0.5F, 0.24F, 0.095F, 0.095F)); // pouce rabattu devant les doigts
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
			// retenu (Yami) : la traînée se résorbe vite (elle est aspirée avec le poing)
			float travelled = (float) (vel.length() * (held ? Math.max(0.0F, heldAge - (age - heldAge) * 2.0F) : age)) * shrink;
			Vector3f back = new Vector3f(dir).negate();
			Quaternionf q = new Quaternionf().rotationTo(0, 0, 1, dir.x, dir.y, dir.z);
			MeraToon.Batch t = c.toon;
			// ---- le poing modelé dans Blender (fist.mesh : paume, doigts repliés, pouce, poignet) : cœur de feu éclatant et
			//      enveloppe plus large et diffuse ; la texture de feu défile vers l'arrière (le poing file à toute vitesse)
			MeraMesh fist = MeraMesh.get("fist");
			final float FR = R * 1.15F, nr = near;
			c.col.submitCustomGeometry(c.ps, net.minecraft.client.renderer.rendertype.RenderTypes.entityTranslucentEmissive(MeraMesh.FIRE_SCROLL),
					(pose, vc) -> {
						fist.drawFire(vc, pose, head, q, FR, FR, FR, age * 0.02F, age * 0.16F, 1.0F, 1.0F, MeraToon.argb(nr, 0xFFFFFF),
								MeraToon.argb(0.55F * nr, 0xFFA050));
						fist.drawFire(vc, pose, head, q, FR * 1.14F, FR * 1.14F, FR * 1.18F, 0.4F + age * 0.03F, age * 0.22F, 1.0F, 1.0F,
								MeraToon.argb(0.3F * nr, 0xFFD080), MeraToon.argb(0.0F, 0xFF6020));
					});
			// ---- flammes qui s'arrachent du poing vers l'arrière
			int n = c.far ? 14 : 34;
			float life = 7.0F;
			for (int i = 0; i < n; i++) {
				float h1 = MeraToon.hash(id, i * 3 + 4), h2 = MeraToon.hash(id, i * 3 + 9), h3 = MeraToon.hash(id, i * 3 + 1);
				float tt = (age * 1.2F + h1 * life) % life;
				float k = tt / life;
				float a = h2 * Mth.TWO_PI;
				Vector3f local = new Vector3f(Mth.cos(a) * R * (0.35F + 0.2F * h3), Mth.sin(a) * R * (0.3F + 0.2F * h3), R * (0.15F - 0.35F * h1));
				Vector3f outv = new Vector3f(Mth.cos(a), Mth.sin(a), 0);
				local.rotate(q);
				outv.rotate(q);
				Vector3f p = new Vector3f(head).add(local).add(new Vector3f(back).mul(k * R * 2.4F)).add(new Vector3f(outv).mul(k * R * 0.5F));
				Vector3f axis = new Vector3f(back).add(new Vector3f(outv).mul(0.4F)).normalize();
				float s = R * (0.55F + 0.45F * h2) * sm(k / 0.12F) * (1.0F - 0.55F * k);
				int rgb = k < 0.4F ? 0xFFFFFF : 0xFFD0B0;
				t.flame(p, axis, s * 1.6F, s * 0.9F, MeraToon.argb(near, rgb), frame(age * 1.5F, i * 3), h3 > 0.5F);
			}
			// ---- traînée de bouffées : blanches près du poing, puis rouges, puis fumée
			int m = c.far ? 5 : 11;
			for (int j = 0; j < m; j++) {
				float s = R * (0.9F + j * 0.75F);
				if (s > travelled) {
					break;
				}
				float k = (j + 1.0F) / (m + 1.0F);
				float hh = MeraToon.hash(id, 100 + j);
				Vector3f wob = new Vector3f(MeraToon.signed(id, 120 + j), MeraToon.signed(id, 140 + j) * 0.6F + k * 0.4F, MeraToon.signed(id, 160 + j))
						.mul(R * 0.35F * k);
				Vector3f p = new Vector3f(head).add(new Vector3f(back).mul(s)).add(wob);
				// feu simulé qui rougit puis devient fumée le long de la traînée
				t.explosion(p, R * (1.0F - 0.35F * k) * (0.9F + 0.2F * hh) * near * sm((p.length() - 3.0F) / 8.0F), MeraToon.argb(1.0F, 0xFFFFFF),
						hh * 6.0F + age * 0.05F, 6 + (int) (k * 22.0F));
			}
			// ---- étincelles projetées vers l'arrière
			if (!c.far) {
				for (int i = 0; i < 10; i++) {
					float hh = MeraToon.hash(id, 200 + i);
					float tt = (age * 0.25F + hh) % 1.0F;
					Vector3f d = MeraToon.dir(id, 210 + i * 2, 0.0F).mul(0.6F).add(back).normalize();
					Vector3f hd = new Vector3f(head).add(new Vector3f(d).mul(R * (0.6F + 3.0F * tt)));
					t.spark(new Vector3f(hd).sub(new Vector3f(d).mul(R * 0.6F)), hd, R * 0.07F, MeraToon.argb(near * (1.0F - tt), 0xFFE070));
				}
			}
			t.glow(head, R * 2.8F, 0xFF8A30, 0.55F * near);
			t.glow(new Vector3f(head).add(new Vector3f(dir).mul(R * 0.3F)), R * 1.4F, 0xFFF0B0, 0.45F * near);
		}
	}

	// ================================================================== explosion (Hiken, Entei)

	/**
	 * Explosion en plusieurs temps : éclat en étoile, boule de bouffées cel (blanc -> jaune -> orange -> rouge -> fumée),
	 * ondes de choc découpées au sol, flammes qui montent, gerbes d'étincelles qui retombent, colonne de fumée (champignon
	 * pour l'Entei), trace brûlée, brasier qui reste (Entei). grand = Entei.
	 */
	static final class Explosion extends Fx {
		final float radius;
		final boolean grand;
		final float power;
		final int seed;
		final float fireLife;
		double ground = Double.NaN;
		boolean groundKnown;

		Explosion(double now, Vec3 pos, float radius, boolean grand, float power) {
			super(0, now, pos, grand ? 170 : 90);
			this.radius = radius;
			this.grand = grand;
			this.power = power;
			this.seed = (int) (now * 13 + pos.x * 5 + pos.z * 11);
			this.fireLife = grand ? 60.0F : 34.0F;
		}

		@Override
		void render(Ctx c, float age, double now) {
			if (!groundKnown && age > 2.0F) {
				ground = groundY(c.level, pos, 1, (int) Math.ceil(radius + 3));
				groundKnown = true;
			}
			Vector3f p = c.rel(pos);
			float R = radius;
			MeraToon.Batch t = c.toon;
			Vector3f g = Double.isNaN(ground) ? null : c.rel(new Vec3(pos.x, ground, pos.z));
			// 0) trace brûlée (dure plus longtemps que le feu)
			if (g != null && !grand) {   // Entei : pas de cercle au sol (le cratère suffit)
				float f = 1.0F - sm((age - (life - 40.0F)) / 40.0F);
				t.decal(new Vector3f(g).add(0, 0.04F, 0), R * 1.25F * out(age / 4.0F), MeraToon.hash(seed, 9) * 6.28F, MeraToon.argb(0.95F * f, 0xFFFFFF),
						MeraToon.SCORCH);
			}
			// 0 bis) rochers arrachés et projetés (Hiken ; l'Entei n'a ni fissures ni rochers dessinés au sol)
			if (age < 34 && !c.far && g != null && !grand) {
				int nr = grand ? 18 : 8;
				Vector3f gg = new Vector3f(g);
				c.solid((pose, vc) -> {
					for (int i = 0; i < nr; i++) {
						float hh = MeraToon.hash(seed, 900 + i);
						float a = i * Mth.TWO_PI / nr + hh;
						float sp = R * (0.05F + 0.05F * MeraToon.hash(seed, 920 + i));
						float vy = 0.6F + 0.6F * MeraToon.hash(seed, 940 + i);
						Vector3f q = new Vector3f(gg).add(Mth.cos(a) * (R * 0.3F + sp * age), Math.max(0.0F, vy * age - 0.05F * age * age), Mth.sin(a) * (R * 0.3F + sp * age));
						float s = (grand ? 0.4F : 0.28F) + 0.3F * hh;
						Quaternionf rot = new Quaternionf().rotationXYZ(age * 0.3F + i, age * 0.22F, i * 0.9F);
						MeraToon.blob(vc, pose, q, s, s * 0.8F, s * 0.9F, rot, MeraToon.RAMP_ROCK, MeraToon.RAMP_DARK_OUTLINE, s * 0.1F, i, 0.25F, 6, 4);
					}
				});
			}
			// 1) éclat
			if (age < 7) {
				float f = 1.0F - sm(age / 7.0F);
				t.star(p, R * (1.0F + 0.7F * sm(age / 2.0F)), MeraToon.argb(f, 0xFFFFFF), MeraToon.hash(seed, 1) * 6.28F);
				t.glow(p, grand ? R * 2.0F : R * 3.6F, 0xFFF4D0, grand ? f * 0.7F : f);
			}
			// 2) explosion SIMULÉE dans Blender (planche explosion_flip) : une grande boule au centre et des boules plus petites
			//    tout autour, décalées dans le temps ; chacune joue la planche (éclosion -> feu -> fumée) à son rythme
			int n = c.far ? 3 : (grand ? 11 : 7);
			float span = grand ? 2.2F : 1.6F;   // ticks par image de la planche
			int tint = grand ? 0xFFD8C0 : 0xFFFFFF;
			for (int i = 0; i < n; i++) {
				float h1 = MeraToon.hash(seed, i * 4 + 1), h2 = MeraToon.hash(seed, i * 4 + 2);
				float delay = i == 0 ? 0.0F : 1.0F + 4.0F * h2;
				float tt = age - delay;
				if (tt < 0) {
					continue;
				}
				Vector3f d = MeraToon.dir(seed, i * 7 + 20, 0.4F);
				float dist = i == 0 ? 0.0F : R * (0.35F + 0.45F * h1) * out(tt / 10.0F);
				float rise = tt * R * (grand ? 0.012F : 0.009F);
				Vector3f q = new Vector3f(p).add(new Vector3f(d).mul(dist)).add(0, R * 0.2F + rise, 0);
				float s = R * (i == 0 ? 1.05F : 0.45F + 0.3F * h2) * (0.35F + 0.75F * out(tt / 8.0F)) * (1.0F + tt / 120.0F);
				float fr = tt / span;
				if (fr > 31.0F) {
					continue;
				}
				t.explosion(q, s, MeraToon.argb(1.0F, tint), h1 * 6.28F + tt * 0.01F * (h2 - 0.5F), fr);
			}
			// 3) ondes de choc au sol
			if (age < 26 && !grand) {   // Entei : pas d'ondes rondes au sol
				float k1 = out(age / 12.0F), k2 = out((age - 4.0F) / 14.0F);
				float f1 = 1.0F - sm((age - 6.0F) / 12.0F), f2 = 1.0F - sm((age - 10.0F) / 14.0F);
				Vector3f rc = g != null ? new Vector3f(g).add(0, 0.25F, 0) : new Vector3f(p);
				t.ring(rc, UP, R * 1.7F * k1, R * (1.7F * k1 + 0.5F), MeraToon.argb(f1, 0xFFFFFF), 48, 0.2F);
				if (age > 4) {
					t.ring(rc, UP, R * 1.15F * k2, R * (1.15F * k2 + 0.4F), MeraToon.argb(f2 * 0.85F, 0xFFE0B0), 40, 1.1F);
				}
			}
			// 4) flammes qui montent
			float flK = sm((age - 2.0F) / 10.0F), flF = 1.0F - sm((age - fireLife * 0.6F) / (fireLife * 0.5F));
			if (flK > 0 && flF > 0) {
				int nf = c.far ? 8 : (grand ? 22 : 12);
				for (int i = 0; i < nf; i++) {
					float h1 = MeraToon.hash(seed, 100 + i), h2 = MeraToon.hash(seed, 130 + i);
					float a = i * Mth.TWO_PI / nf + h1 * 0.4F;
					float d = R * (0.2F + 0.6F * h2);
					Vector3f b = (g != null ? new Vector3f(g) : new Vector3f(p)).add(Mth.cos(a) * d, -0.2F, Mth.sin(a) * d);
					float hh = Math.min(R, grand ? 9.0F : 5.5F) * (0.7F + 0.8F * h1) * flK;
					t.flame(b, new Vector3f(Mth.cos(a) * 0.25F, 1.0F, Mth.sin(a) * 0.25F), hh, hh * 0.42F, MeraToon.argb(flF, 0xFFFFFF), frame(age, i * 3),
							i % 2 == 0, grand);
				}
			}
			// 5) gerbes d'étincelles qui retombent
			if (!c.far && age < 30) {
				int ns = grand ? 26 : 14;
				for (int i = 0; i < ns; i++) {
					Vector3f d = MeraToon.dir(seed, 200 + i * 3, 0.6F);
					float sp = R * (0.12F + 0.12F * MeraToon.hash(seed, 260 + i));
					float tt = age;
					Vector3f hd = new Vector3f(p).add(new Vector3f(d).mul(sp * tt)).add(0, -0.025F * tt * tt, 0);
					Vector3f vel = new Vector3f(d).mul(sp).add(0, -0.05F * tt, 0);
					Vector3f tl = new Vector3f(hd).sub(vel.mul(2.2F));
					t.spark(tl, hd, 0.07F * R * 0.4F + 0.06F, MeraToon.argb(1.0F - sm((age - 14.0F) / 16.0F), 0xFFE070));
				}
			}
			// 6) colonne de fumée (champignon pour l'Entei)
			if (age > 6) {
				float sk = sm((age - 6.0F) / (grand ? 50.0F : 26.0F)), sf = 1.0F - sm((age - (life - 50.0F)) / 50.0F);
				int ns = c.far ? 5 : (grand ? 14 : 7);
				for (int i = 0; i < ns; i++) {
					float hh = MeraToon.hash(seed, 400 + i);
					float y = R * (0.5F + i * (grand ? 0.42F : 0.35F)) * (0.35F + 0.65F * sk);
					float sz = R * (0.45F + 0.05F * i) * (0.6F + 0.5F * sk);
					Vector3f q = new Vector3f(p).add(Mth.sin(i * 1.7F + age * 0.02F) * R * 0.18F, y, Mth.cos(i * 2.3F) * R * 0.12F);
					t.explosion(q, sz * 1.5F, MeraToon.argb(0.95F * sf, grand ? 0x9A8A80 : 0xFFFFFF), hh * 6.28F + age * 0.01F, 20 + (int) (hh * 4.0F));
				}
				if (grand) {
					// chapeau du champignon
					for (int i = 0; i < (c.far ? 4 : 9); i++) {
						float a = i * Mth.TWO_PI / 9 + age * 0.006F;
						float hh = MeraToon.hash(seed, 450 + i);
						Vector3f q = new Vector3f(p).add(Mth.cos(a) * R * 1.0F * sk, R * (0.5F + 14 * 0.42F) * (0.35F + 0.65F * sk), Mth.sin(a) * R * 1.0F * sk);
						t.explosion(q, R * (1.2F + 0.4F * hh) * sk, MeraToon.argb(0.92F * sf, 0x8A7A70), hh * 6.28F, 21 + (int) (hh * 3.0F));
					}
				}
			}
			// 7) brasier qui reste au sol (remplace les blocs de feu vanilla)
			if (g != null && age > 10) {
				float bf = 1.0F - sm((age - (life - 50.0F)) / 40.0F);
				for (int i = 0; i < (c.far ? 8 : (grand ? 22 : 14)); i++) {
					float h1 = MeraToon.hash(seed, 600 + i), h2 = MeraToon.hash(seed, 620 + i);
					float a = h1 * Mth.TWO_PI, d = R * Mth.sqrt(h2) * 1.1F;
					float hh = Math.min(R, 10.0F) * (0.22F + 0.14F * Mth.sin(age * 0.3F + i)) * bf * sm((age - 10.0F) / 10.0F);
					t.flame(new Vector3f(g).add(Mth.cos(a) * d, -0.05F, Mth.sin(a) * d), UP, hh, hh * 0.62F, MeraToon.argb(bf, 0xFFFFFF), frame(age, i * 5),
							i % 2 == 0);
				}
			}
			float gl = 1.0F - sm((age - 8.0F) / (grand ? 60.0F : 30.0F));
			t.glow(new Vector3f(p).add(0, R * 0.3F, 0), R * 2.4F, 0xFF7A20, 0.55F * gl);
		}
	}
}
