package minepiece.noah.client.phoenix;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.ability.phoenix.PhoenixAnim;
import minepiece.noah.ability.phoenix.PhoenixState;
import minepiece.noah.ability.phoenix.PhoenixUlt;
import minepiece.noah.client.WadoShake;
import minepiece.noah.client.mera.FlameMesh;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.network.PhoenixFxPayload;
import minepiece.noah.particle.ModParticles;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import static minepiece.noah.client.phoenix.PhoenixFire.CYAN;
import static minepiece.noah.client.phoenix.PhoenixFire.GOLD;
import static minepiece.noah.client.phoenix.PhoenixFire.MIXED;
import static minepiece.noah.client.phoenix.PhoenixFire.RGB_CYAN;
import static minepiece.noah.client.phoenix.PhoenixFire.RGB_GOLD;
import static minepiece.noah.client.phoenix.PhoenixFire.RGB_WHITE;

/**
 * Effets du phénix V2 dans le monde, entièrement côté client (aucune entité), en feu SIMULÉ dans Blender (PhoenixFire :
 * flammes en boucle, explosion) et avec les maillages lisses V2 :
 *  - Blue Bird : le lanceur pointe sa cible (cible marquée) ; des flammes bleues et jaunes s'enroulent au bout de son aile
 *    et forment une boule de feu ; elle file jusqu'à la cible sous la forme d'un petit phénix de feu (le maillage V2 du
 *    phénix complet, battements rapides) et explose : boule de feu bleue à cœur doré, gerbe et cercle de flammes ;
 *  - Hoo-in : le lanceur tombe comme un météore bleu (flammes arrachées vers l'arrière, longue traînée, boule de feu
 *    autour du corps), puis explosion au sol, cercle de flammes qui s'élargit, colonne de feu, empreinte de serre ;
 *  - Tempête du Phénix : des dizaines de plumes de flamme (maillage V2) en éventail qui convergent, chacune suivie de sa
 *    flamme ; un seul objet pour toute la tempête (trajectoires calculées depuis une graine) ;
 *  - Ongle : serre qui brûle et trois sillages de flammes pendant la ruée, puis trois griffures de feu ;
 *  - traînées des phénix en vol rapide : flammes semées derrière l'oiseau et chaîne de maillons dorés.
 * LOD selon la distance, nombre d'effets limité.
 */
public final class PhoenixFx {
	private static final List<Fx> EFFECTS = new ArrayList<>();
	private static final Map<Integer, Fx> TRACKED = new HashMap<>();
	private static final Map<Integer, Trail> TRAILS = new HashMap<>();
	/** Météores du Hoo-in en cours, par entité du lanceur. */
	private static final Map<Integer, Meteor> METEORS = new HashMap<>();
	/** Blue Bird : marques des cibles pointées, par boule de feu. */
	private static final Map<Integer, Mark> MARKS = new HashMap<>();
	private static final int MAX_EFFECTS = 160;
	private static final float LOD_FAR = 64.0F;

	private PhoenixFx() {}

	static final class Ctx {
		final PoseStack ps;
		final SubmitNodeCollector col;
		final Vec3 cam;
		final Quaternionf camRot;
		final float partial;
		final PhoenixFire.Batch fire;
		boolean far;

		Ctx(PoseStack ps, SubmitNodeCollector col, Vec3 cam, Quaternionf camRot, float partial, float time) {
			this.ps = ps;
			this.col = col;
			this.cam = cam;
			this.camRot = camRot;
			this.partial = partial;
			this.fire = new PhoenixFire.Batch(ps.last().pose(), camRot, time);
		}

		Vector3f rel(Vec3 w) {
			return new Vector3f((float) (w.x - cam.x), (float) (w.y - cam.y), (float) (w.z - cam.z));
		}
	}

	abstract static class Fx {
		final double born;
		float life;
		boolean dead;

		Fx(double born, float life) {
			this.born = born;
			this.life = life;
		}

		abstract Vec3 at(double now);

		abstract void render(Ctx c, float age, double now);

		void tick(ClientLevel level, float age) {}
	}

	static float sm(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}

	static float hash(int n) {
		return PhoenixFire.hash(n);
	}

	static Matrix4f orient(Vector3f pos, Vec3 dir, float scale, float cy) {
		Vec3 d = dir.lengthSqr() < 1.0E-6 ? new Vec3(0, 0, -1) : dir.normalize();
		float yaw = (float) Math.atan2(-d.x, -d.z);
		float pitch = (float) Math.asin(Mth.clamp(d.y, -1.0, 1.0));
		return new Matrix4f().translate(pos).rotateY(yaw).rotateX(pitch).scale(scale / 16.0F).translate(0, -cy, 0);
	}

	/** Image d'explosion qui va et vient entre a et b (boule de feu « vivante » qui ne finit jamais). */
	static int pingPong(float t, int a, int b) {
		int n = b - a;
		int k = Math.floorMod((int) t, 2 * n);
		return a + (k < n ? k : 2 * n - k);
	}

	// ------------------------------------------------------------------ réception

	public static void receive(PhoenixFxPayload p) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) return;
		double now = level.getGameTime();
		Vec3 pos = new Vec3(p.x(), p.y(), p.z());
		switch (p.kind()) {
			case PhoenixFxPayload.BLUE_BIRD_CHARGE -> {
				// le lanceur pointe sa cible : la boule de feu se forme au bout de son aile, la cible est marquée
				Charge ch = new Charge(now, p.owner(), p.a(), p.b());
				TRACKED.put(p.id(), ch);
				add(ch);
				Mark mk = new Mark(now, pos, p.ticks(), p.a());
				MARKS.put(p.id(), mk);
				add(mk);
			}
			case PhoenixFxPayload.BLUE_BIRD -> {
				Fx charge = TRACKED.remove(p.id());
				if (charge != null) charge.dead = true;       // la boule formée part
				Fireball b = new Fireball(now, pos, new Vec3(p.vx(), p.vy(), p.vz()), p.a(), p.ticks() + 8);
				TRACKED.put(p.id(), b);
				add(b);
			}
			case PhoenixFxPayload.BLUE_BIRD_MOVE -> {
				if (TRACKED.get(p.id()) instanceof Fireball b) b.update(now, pos, new Vec3(p.vx(), p.vy(), p.vz()));
			}
			case PhoenixFxPayload.BLUE_BIRD_HIT -> {
				Fx f = TRACKED.remove(p.id());
				if (f != null) f.dead = true;
				Mark mk = MARKS.remove(p.id());
				if (mk != null) mk.end(now);
				if (p.a() > 0.1F) {
					add(new FireBlast(now, pos, p.a()));
					if (mc.player != null && mc.player.position().distanceTo(pos) < p.a() * 4.0F) WadoShake.start(6, 2);
				}
			}
			case PhoenixFxPayload.HOOIN_IMPACT -> {
				add(new Blast(now, pos, p.a(), true, true));
				if (p.b() > 0.5F) {
					// fin du météore : grande explosion au ras du sol, cercle et colonne de flammes, secousse de la vue tout près
					Meteor m = METEORS.remove(p.owner());
					if (m != null) m.end(now);
					Entity owner = level.getEntity(p.owner());
					add(new MeteorImpact(now, pos, p.a(), owner == null ? 0.0F : owner.getYRot()));
					if (mc.player != null && mc.player.position().distanceTo(pos) < p.a() * 5.0F) {
						WadoShake.start(8, mc.player.getId() == p.owner() ? 3 : 2);
					}
				}
			}
			case PhoenixFxPayload.HOOIN_METEOR -> {
				Meteor old = METEORS.remove(p.owner());
				if (old != null) old.end(now);
				Meteor m = new Meteor(now, p.owner(), p.a(), p.ticks(), pos);
				METEORS.put(p.owner(), m);
				add(m);
			}
			case PhoenixFxPayload.STORM -> add(new Storm(now, pos, new Vec3(p.vx(), p.vy(), p.vz()), p.a(), p.b() > 0.5F, p.ticks(), p.id()));
			case PhoenixFxPayload.HOOIN_DIVE, PhoenixFxPayload.HOOIN_REBOUND, PhoenixFxPayload.ONGLE_DASH -> PhoenixFlightClient.receive(p);
			case PhoenixFxPayload.ULT -> PhoenixUltClient.receive(p);
			case PhoenixFxPayload.ONGLE_TRAIL -> add(new OngleTrail(now, p.owner(), p.a(), p.ticks()));
			case PhoenixFxPayload.ONGLE_SLASH -> {
				add(new OngleSlash(now, pos, new Vec3(p.vx(), p.vy(), p.vz()), p.a(), p.b() > 0.5F));
				if (mc.player != null && mc.player.position().distanceTo(pos) < 6.0 * p.a()) WadoShake.start(5, 2);
			}
			default -> {
			}
		}
	}

	private static void add(Fx f) {
		if (EFFECTS.size() >= MAX_EFFECTS) EFFECTS.remove(0);
		EFFECTS.add(f);
	}

	public static void clear() {
		EFFECTS.clear();
		TRACKED.clear();
		TRAILS.clear();
		METEORS.clear();
		MARKS.clear();
	}

	// ------------------------------------------------------------------ tick / rendu

	public static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null) {
			clear();
			return;
		}
		double now = level.getGameTime();
		for (Iterator<Fx> it = EFFECTS.iterator(); it.hasNext();) {
			Fx f = it.next();
			float age = (float) (now - f.born);
			if (f.dead || age > f.life) {
				it.remove();
				continue;
			}
			f.tick(level, age);
		}
		TRACKED.values().removeIf(f -> f.dead || now - f.born > f.life);
		METEORS.values().removeIf(f -> f.dead || now - f.born > f.life);
		MARKS.values().removeIf(f -> f.dead || now - f.born > f.life);
		// traînées des phénix en vol
		for (Player p : level.players()) {
			PhoenixState s = p.getAttached(ModAttachments.PHOENIX);
			Trail t = TRAILS.get(p.getId());
			// (pas pendant le météore du Hoo-in : il a sa propre traînée)
			boolean on = s != null && s.flying() && s.form() != PhoenixAnim.HUMAN && s.anim() != PhoenixAnim.ANIM_HOOIN_AIR;
			if (!on && t == null) continue;
			if (t == null) {
				t = new Trail();
				TRAILS.put(p.getId(), t);
			}
			Vec3 v = p.position().subtract(p.xo, p.yo, p.zo);
			boolean full = s != null && s.form() == PhoenixAnim.PHOENIX;
			Vec3 back = v.lengthSqr() > 1.0E-4 ? v.normalize().scale(full ? -2.9 * PhoenixModels.FULL_K : -0.8) : Vec3.ZERO;
			t.push(on && v.length() > 0.35 ? p.position().add(0, full ? 1.0 * PhoenixModels.FULL_K : 0.9, 0).add(back) : null, full);
			if (t.empty()) TRAILS.remove(p.getId());
		}
	}

	public static void render(LevelRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || (EFFECTS.isEmpty() && TRAILS.isEmpty())) return;
		var ls = ctx.levelState();
		float partial = ls.worldPartialTicks;
		double now = ls.gameTime + partial;
		Ctx c = new Ctx(ctx.poseStack(), ctx.submitNodeCollector(), ls.cameraRenderState.pos, mc.gameRenderer.mainCamera().rotation(), partial,
				(float) (now % 100000.0));
		for (Fx f : EFFECTS) {
			float age = (float) (now - f.born);
			if (f.dead || age < 0 || age > f.life) continue;
			c.far = f.at(now).distanceTo(c.cam) > LOD_FAR;
			f.render(c, age, now);
		}
		for (Trail t : TRAILS.values()) t.render(c, (float) now);
		c.fire.flush(c.ps, c.col, c.col);
	}

	// ------------------------------------------------------------------ Blue Bird : boule de feu bleue et jaune

	/** Bout de l'aile tendue du lanceur (même calcul que PhoenixAttacks.muzzle), position interpolée. */
	static Vec3 muzzle(Entity e, float partial, boolean full) {
		Vec3 eye = new Vec3(Mth.lerp(partial, e.xo, e.getX()), Mth.lerp(partial, e.yo, e.getY()) + e.getEyeHeight(), Mth.lerp(partial, e.zo, e.getZ()));
		Vec3 look = e.getViewVector(partial);
		Vec3 f = Vec3.directionFromRotation(0.0F, e.getViewYRot(partial));
		Vec3 right = new Vec3(-f.z, 0.0, f.x);
		double g = full ? PhoenixModels.FULL_K : 1.0;
		return eye.add(look.scale(full ? 2.3 * g : 1.4)).add(right.scale(full ? 0.7 * g : 0.35)).add(0, full ? -0.2 + 0.5 * (g - 1.0) : -0.2, 0);
	}

	/**
	 * Boule de feu (charge et vol) : boule de feu simulée qui bouillonne (cœur doré, bord bleu), flammes bleues et dorées,
	 * lueurs bleue et dorée.
	 * @param back direction vers laquelle les flammes filent (null : boule immobile, les flammes montent)
	 */
	static void ball(Ctx c, Vector3f p, Vector3f back, float R, float t, float a, int seed) {
		if (a <= 0.01F || R <= 0.01F) return;
		PhoenixFire.Batch f = c.fire;
		f.glow(p, R * 4.4F, RGB_CYAN, 0.45F * a);
		f.glow(p, R * 2.2F, RGB_GOLD, 0.6F * a);
		f.explosion(p, R * 1.25F, a, t * 0.05F + seed, pingPong(t * 0.5F + seed, 3, 9));
		int n = c.far ? 8 : 16;
		if (back == null) {
			f.corona(p, R * 0.7F, n, R * 1.5F, -1, seed, 0.95F * a, 0.9F);
			return;
		}
		Vector3f ax = new Vector3f(), bx = new Vector3f();
		PhoenixFire.basis(back, ax, bx);
		for (int i = 0; i < n; i++) {
			float h1 = hash(seed + i * 31), h2 = hash(seed + i * 57 + 3);
			float th = i * 2.39996F + t * 0.12F;
			Vector3f side = new Vector3f(ax).mul(Mth.cos(th)).add(new Vector3f(bx).mul(Mth.sin(th)));
			Vector3f base = new Vector3f(side).mul((0.45F + 0.4F * h1) * R).add(new Vector3f(back).mul(-0.3F * R)).add(p);
			Vector3f dir = new Vector3f(back).add(new Vector3f(side).mul(0.3F));
			f.flame(base, dir, R * (1.8F + 1.8F * h2), i % 3 == 0 ? GOLD : i % 3 == 1 ? MIXED : CYAN, seed + i, 0.95F * a);
		}
	}

	/** Charge du Blue Bird : flammes bleues et jaunes qui s'enroulent au bout de l'aile pointée et forment la boule de feu. */
	static final class Charge extends Fx {
		final int owner;
		final float size;
		final float charge;
		Vec3 last = Vec3.ZERO;

		Charge(double born, int owner, float size, float charge) {
			super(born, Math.max(1.0F, charge) + 12);
			this.owner = owner;
			this.size = size;
			this.charge = Math.max(1.0F, charge);
		}

		@Override
		Vec3 at(double now) {
			return last;
		}

		@Override
		void tick(ClientLevel level, float age) {
			Entity e = level.getEntity(owner);
			if (e == null || !e.isAlive()) {
				dead = true;
				return;
			}
			last = muzzle(e, 1.0F, size > 1.2F);
			// flammes bleues et jaunes aspirées vers le bout de l'aile (pas en première personne : trop près de la vue)
			Minecraft mc = Minecraft.getInstance();
			if (e == mc.getCameraEntity() && mc.options.getCameraType() == CameraType.FIRST_PERSON) return;
			RandomSource r = level.getRandom();
			for (int i = 0; i < 2; i++) {
				double th = r.nextDouble() * Math.PI * 2, ph = Math.acos(2.0 * r.nextDouble() - 1.0);
				double d = (0.9 + r.nextDouble() * 0.5) * size;
				double ox = Math.sin(ph) * Math.cos(th) * d, oy = Math.cos(ph) * d, oz = Math.sin(ph) * Math.sin(th) * d;
				level.addParticle(i == 0 ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.FLAME, last.x + ox, last.y + oy, last.z + oz,
						-ox * 0.11, -oy * 0.11, -oz * 0.11);
			}
		}

		@Override
		void render(Ctx c, float age, double now) {
			Minecraft mc = Minecraft.getInstance();
			Entity e = mc.level == null ? null : mc.level.getEntity(owner);
			if (e == null) return;
			boolean full = size > 1.2F;
			boolean firstPerson = e == mc.getCameraEntity() && mc.options.getCameraType() == CameraType.FIRST_PERSON;
			Vec3 m = muzzle(e, c.partial, full);
			if (firstPerson) {
				// vue du lanceur : la boule se forme en bas à droite de la vue, comme au bout de sa main (vue dégagée)
				Vec3 lv0 = e.getViewVector(c.partial);
				Vec3 f0 = Vec3.directionFromRotation(0.0F, e.getViewYRot(c.partial));
				Vec3 eye = new Vec3(Mth.lerp(c.partial, e.xo, e.getX()), Mth.lerp(c.partial, e.yo, e.getY()) + e.getEyeHeight(), Mth.lerp(c.partial, e.zo, e.getZ()));
				m = eye.add(lv0.scale(2.2)).add(new Vec3(-f0.z, 0.0, f0.x).scale(0.9)).add(0, -0.6, 0);
			}
			Vector3f p = c.rel(m);
			float k = sm(age / charge);                                   // la boule grossit pendant la charge
			float R = 0.7F * size * (0.15F + 0.85F * k) * (firstPerson ? 0.55F : 1.0F);
			Vec3 lv = e.getViewVector(c.partial);
			Vector3f d = new Vector3f((float) lv.x, (float) lv.y, (float) lv.z);
			Vector3f ax = new Vector3f(), bx = new Vector3f();
			PhoenixFire.basis(d, ax, bx);
			float t = age;
			float in = Math.min(1.0F, age / 3.0F);
			// flammes qui s'enroulent en spirale vers le bout de l'aile, de plus en plus serrées
			float spread = (0.4F + 0.7F * (1.0F - 0.6F * k)) * size * (firstPerson ? 0.45F : 1.0F);
			int n = c.far ? 6 : 12;
			for (int i = 0; i < n; i++) {
				float h = hash(i * 37 + 11);
				float th = i * Mth.TWO_PI / n + t * 0.35F;
				Vector3f side = new Vector3f(ax).mul(Mth.cos(th)).add(new Vector3f(bx).mul(Mth.sin(th)));
				Vector3f tang = new Vector3f(ax).mul(-Mth.sin(th)).add(new Vector3f(bx).mul(Mth.cos(th)));
				Vector3f base = new Vector3f(side).mul(spread * (0.8F + 0.4F * h)).add(new Vector3f(d).mul((h - 0.5F) * 0.5F * size)).add(p);
				Vector3f dir = new Vector3f(p).sub(base).normalize().add(tang.mul(0.8F));
				c.fire.flame(base, dir, spread * 1.1F, i % 2 == 0 ? CYAN : GOLD, i * 3 + owner, 0.9F * in);
			}
			ball(c, p, null, R, t, in, owner * 7);
		}
	}

	/** Cible pointée par le Blue Bird : anneaux bleu et jaune qui tournent sous la créature visée et flammes qui la pointent. */
	static final class Mark extends Fx {
		final int target;
		final float size;
		Vec3 pos, prev;
		float width = 0.9F;
		double endAt = -1;

		Mark(double born, Vec3 point, int target, float size) {
			super(born, 160);
			this.target = target;
			this.size = size;
			this.pos = point;
			this.prev = point;
		}

		void end(double now) {
			if (endAt < 0) endAt = now;
		}

		@Override
		Vec3 at(double now) {
			return pos;
		}

		@Override
		void tick(ClientLevel level, float age) {
			prev = pos;
			if (target >= 0) {
				Entity e = level.getEntity(target);
				if (e != null && e.isAlive()) {
					pos = e.position().add(0, 0.05, 0);
					width = Math.max(0.7F, e.getBbWidth() * 0.8F + 0.35F);
				}
			}
			if (endAt >= 0 && level.getGameTime() - endAt > 5) dead = true;
		}

		@Override
		void render(Ctx c, float age, double now) {
			float in = sm(age / 4.0F);
			float out = endAt < 0 ? 1.0F : 1.0F - (float) ((now - endAt) / 5.0);
			float a = in * Mth.clamp(out, 0.0F, 1.0F);
			if (a <= 0.01F) return;
			Vec3 w = new Vec3(Mth.lerp(c.partial, prev.x, pos.x), Mth.lerp(c.partial, prev.y, pos.y), Mth.lerp(c.partial, prev.z, pos.z));
			Vector3f g = c.rel(w).add(0, 0.04F, 0);
			Vector3f up = new Vector3f(0, 1, 0);
			float R = width * (1.15F - 0.15F * in) * (1.0F + 0.06F * Mth.sin(age * 0.45F));
			float t = age;
			// anneaux au sol (repère de visée, lisible de loin)
			c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.RING), (ps, vc) -> {
				FlameMesh.ring(vc, ps, g, up, R * 0.86F, R * 1.12F, FlameMesh.argb(0.7F * a, 0x9CEEFF), 40, t * 0.08F, 0.04F, t);
				FlameMesh.ring(vc, ps, new Vector3f(g).add(0, 0.02F, 0), up, R * 0.46F, R * 0.62F, FlameMesh.argb(0.7F * a, 0xFFD86A), 32, -t * 0.12F, 0.04F, t);
			});
			// cercle de petites flammes simulées qui tourne autour de la cible
			c.fire.ring(g, up, R, c.far ? 6 : 10, 0.55F + 0.1F * Mth.sin(t * 0.5F), -1, 300, 0.9F * a, 0.0F, t * 0.08F);
			c.fire.glow(new Vector3f(g).add(0, 0.3F, 0), R * 2.2F, RGB_CYAN, 0.3F * a);
		}
	}

	/** Boule de feu du Blue Bird en vol : petit phénix de feu qui bat des ailes, cœur brûlant, traînée de flammes. */
	static final class Fireball extends Fx {
		Vec3 base, vel;
		double baseT;
		final float size;

		Fireball(double born, Vec3 start, Vec3 vel, float size, float life) {
			super(born, life + 10);
			this.base = start;
			this.vel = vel;
			this.baseT = born;
			this.size = size;
		}

		/** Recalage envoyé par le serveur (guidage vers la cible). */
		void update(double now, Vec3 pos, Vec3 vel) {
			this.base = pos;
			this.vel = vel;
			this.baseT = now;
		}

		@Override
		Vec3 at(double now) {
			return base.add(vel.scale(Math.max(0.0, now - baseT)));
		}

		@Override
		void tick(ClientLevel level, float age) {
			Vec3 p = at(level.getGameTime());
			RandomSource r = level.getRandom();
			double s = 0.35 * size;
			level.addParticle(ParticleTypes.SOUL_FIRE_FLAME, p.x + (r.nextDouble() - 0.5) * s, p.y + (r.nextDouble() - 0.5) * s, p.z + (r.nextDouble() - 0.5) * s,
					-vel.x * 0.04, 0.02, -vel.z * 0.04);
			if (((int) age) % 2 == 0) {
				level.addParticle(ModParticles.PHOENIX_SPARK, p.x, p.y, p.z, (r.nextDouble() - 0.5) * 0.2, 0.05, (r.nextDouble() - 0.5) * 0.2);
			}
		}

		@Override
		void render(Ctx c, float age, double now) {
			Vector3f p = c.rel(at(now));
			float a = sm(age / 2.0F);
			float R = 0.7F * size;
			Vector3f back = new Vector3f((float) -vel.x, (float) -vel.y, (float) -vel.z);
			if (back.lengthSquared() < 1.0E-6F) back.set(0, 1, 0);
			back.normalize();
			float t = age;
			float len = Math.min(7.0F * size, (float) (vel.length() * age) + 0.5F);
			// traînée : flammes bleues et dorées semées derrière l'oiseau, de plus en plus petites
			c.fire.stream(new Vector3f(back).mul(0.6F * R).add(p), back, len, c.far ? 5 : 10, R * 1.6F, -1, 500, 0.85F * a);
			c.fire.glow(new Vector3f(back).mul(len * 0.4F).add(p), len * 0.6F, RGB_CYAN, 0.25F * a);
			// la masse de feu prend la forme d'un oiseau de feu qui bat des ailes (comme dans l'anime) : le phénix V2, réduit
			firebird(c, p, vel, size, t, a);
			ball(c, p, back, R * 0.45F, t, a, 3);
		}
	}

	/** Oiseau de feu du Blue Bird : le maillage V2 du phénix complet, réduit, orienté selon sa vitesse, battements rapides. */
	static void firebird(Ctx c, Vector3f p, Vec3 vel, float size, float t, float a) {
		BbModel m = PhoenixModels.full();
		PhxMesh mesh = PhoenixModels.fullMesh();
		BbModel.Pose pose = m.new Pose();
		pose.add("flight_flap", t / 20.0F * 1.7F, 1.0F);
		for (int k = 0; k < 3; k++) {
			for (int j = 0; j < PhoenixView.FULL_CHAIN; j++) {
				pose.rot("chain_" + k + "_" + j, 1.2F + Mth.sin(t * 0.45F + k * 1.3F - j * 0.6F) * 3.5F, Mth.sin(t * 0.5F + k * 2.1F - j * 0.7F) * 4.0F, 0.0F);
			}
		}
		float s = 0.34F * size * (0.35F + 0.65F * a);
		Matrix4f root = orient(p, vel, s, 21.0F);
		Matrix4f[] mats = m.matrices(pose, root, null);
		Matrix4f[] S = mesh.skinMats(m, mats);
		mesh.flutter(t, c.far ? 0.0F : PhoenixLayer.FLUTTER / 16.0F * s, 0.0F, 1.0F, 0.0F);
		c.col.submitCustomGeometry(c.ps, RenderTypes.entityCutoutCull(PhoenixFire.BODY), (ps, vc) -> {
			mesh.emitBase(vc, ps, S, 0xF000F0, null);
			if (!c.far) mesh.emitOutline(vc, ps, S, PhoenixLayer.INK / 16.0F * s, null);
		});
		if (!c.far) {
			c.col.submitCustomGeometry(c.ps, RenderTypes.entityTranslucentEmissive(PhoenixFire.SCROLL),
					(ps, vc) -> mesh.emitScroll(vc, ps, S, t * 0.004F, t * 0.08F, a, null));
		}
		PhoenixLayer.locFlames(c.fire, mesh, S, c.far ? 2 : 1, a, 1.0F, 0.1F, 1.6F);
	}

	/** Explosion de la boule de feu : boule de feu simulée (bleue, cœur doré), éclair, gerbe et cercle de flammes. */
	static final class FireBlast extends Fx {
		final Vec3 pos;
		final float radius;

		FireBlast(double born, Vec3 pos, float radius) {
			super(born, 44);
			this.pos = pos;
			this.radius = radius;
		}

		@Override
		Vec3 at(double now) {
			return pos;
		}

		@Override
		void tick(ClientLevel level, float age) {
			RandomSource r = level.getRandom();
			if (age < 1.0F) {
				for (int i = 0; i < 16; i++) {
					double th = r.nextDouble() * Math.PI * 2, ph = Math.acos(2.0 * r.nextDouble() - 1.0), sp = 0.12 + r.nextDouble() * 0.16;
					double dx = Math.sin(ph) * Math.cos(th), dy = Math.abs(Math.cos(ph)) * 0.8 + 0.1, dz = Math.sin(ph) * Math.sin(th);
					level.addParticle(ParticleTypes.SOUL_FIRE_FLAME, pos.x, pos.y, pos.z, dx * sp, dy * sp, dz * sp);
				}
				for (int i = 0; i < 10; i++) {
					level.addParticle(ModParticles.PHOENIX_FEATHER, pos.x, pos.y, pos.z, (r.nextDouble() - 0.5) * 0.5, 0.15 + r.nextDouble() * 0.3, (r.nextDouble() - 0.5) * 0.5);
				}
			}
			// pas de fumée (les flammes du phénix ne brûlent pas) : des étincelles dorées qui montent
			if (age > 4 && age < 22 && ((int) age) % 2 == 0) {
				level.addParticle(ModParticles.PHOENIX_SPARK, pos.x + r.nextGaussian() * radius * 0.3, pos.y + r.nextDouble() * radius * 0.3,
						pos.z + r.nextGaussian() * radius * 0.3, 0, 0.08 + r.nextDouble() * 0.05, 0);
			}
		}

		@Override
		void render(Ctx c, float age, double now) {
			Vector3f p = c.rel(pos);
			float R = radius;
			float t = age;
			Vector3f up = new Vector3f(0, 1, 0);
			PhoenixFire.Batch f = c.fire;
			// 1) éclair blanc puis doré
			if (age < 7.0F) {
				float fl = 1.0F - sm(age / 6.0F);
				f.glow(p, R * 2.8F * (0.6F + 0.4F * sm(age / 2.0F)), RGB_WHITE, fl);
				f.glow(p, R * 4.4F, RGB_CYAN, 0.6F * fl);
			}
			// 2) boule de feu simulée qui gonfle, monte un peu et se dissipe (32 images en ~26 ticks)
			float fr = age * 1.2F;
			if (fr < 32.0F) {
				Vector3f bc = new Vector3f(p).add(0, age * 0.035F * R, 0);
				f.explosion(bc, R * (1.1F + 0.5F * sm(age / 10.0F)), 1.0F, 0.4F, (int) fr);
				f.glow(bc, R * 3.6F, RGB_CYAN, 0.5F * (1.0F - fr / 32.0F));
			}
			// 3) gerbe de flammes qui jaillit de la boule, puis cercle de flammes au sol qui s'élargit
			if (age < 16.0F) {
				float g = 1.0F - sm((age - 4.0F) / 12.0F);
				f.corona(p, R * (0.35F + 0.45F * sm(age / 6.0F)), c.far ? 10 : 22, R * 0.9F * g, -1, 53, 0.95F * g, 0.6F);
			}
			if (age < 20.0F) {
				float sk = sm(age / 12.0F), sf = 1.0F - sm((age - 6.0F) / 14.0F);
				f.ring(new Vector3f(p).add(0, -0.45F * R, 0), up, R * (0.4F + 1.5F * sk), c.far ? 12 : 24, R * 0.55F * sf + 0.1F, -1, 71, sf, 0.45F, t * 0.01F);
			}
		}
	}

	// ------------------------------------------------------------------ explosions / ondes

	static final class Blast extends Fx {
		final Vec3 pos;
		final float radius;
		final boolean ground, big;

		Blast(double born, Vec3 pos, float radius, boolean ground, boolean big) {
			super(born, ground ? 26 : 16);
			this.pos = pos;
			this.radius = radius;
			this.ground = ground;
			this.big = big;
		}

		@Override
		Vec3 at(double now) {
			return pos;
		}

		@Override
		void tick(ClientLevel level, float age) {
			if (age < 1.0F) {
				int n = ground ? 24 : 10;
				for (int i = 0; i < n; i++) {
					double a = i * Math.PI * 2 / n;
					double sp = ground ? 0.35 : 0.2;
					level.addParticle(i % 3 == 0 ? ModParticles.PHOENIX_FEATHER : ModParticles.PHOENIX_SPARK, pos.x, pos.y + 0.3, pos.z,
							Math.cos(a) * sp, 0.12 + (i % 4) * 0.05, Math.sin(a) * sp);
				}
			}
		}

		@Override
		void render(Ctx c, float age, double now) {
			float k = age / life;
			float al = 1.0F - sm(k);
			Vector3f p = c.rel(pos);
			Vector3f up = new Vector3f(0, 1, 0);
			float r = radius * (0.25F + 0.95F * sm(k * 1.4F));
			PhoenixFire.Batch f = c.fire;
			float fr = age * (32.0F / life);
			f.explosion(new Vector3f(p).add(0, (ground ? 0.35F : 0.0F) * radius, 0), radius * (ground ? 0.8F : 0.6F) * (0.7F + 0.5F * sm(k * 2.0F)), 1.0F,
					1.1F, (int) fr);
			if (ground) {
				f.ring(new Vector3f(p).add(0, 0.05F, 0), up, r, c.far ? 10 : 20, radius * 0.4F * al + 0.1F, -1, 91, al, 0.35F, age * 0.01F);
			}
			f.corona(p, 0.2F + r * 0.2F, c.far ? 6 : big ? 14 : 8, radius * 0.4F * al, -1, ground ? 47 : 17, 0.9F * al, 1.0F);
			f.glow(p, radius * 2.2F * (0.6F + k), ground ? RGB_GOLD : RGB_CYAN, 0.7F * al);
		}
	}

	// ------------------------------------------------------------------ Hoo-in : météore bleu

	/**
	 * Le lanceur du Hoo-in tombe comme un météore bleu : boule de feu simulée autour du corps, flammes arrachées par la
	 * vitesse et longue traînée de flammes qui filent vers l'arrière, point chaud à l'avant. Suit l'entité (position
	 * interpolée), grossit avec la vitesse, s'éteint quand la chute s'arrête. En première personne : seulement des flammes
	 * qui fendent l'air autour de la vue (le centre reste dégagé).
	 */
	static final class Meteor extends Fx {
		final int entity;
		final float scale;
		double endAt = -1;
		Vec3 pos;
		Vec3 dir = new Vec3(0, -1, 0);
		float speed;

		Meteor(double born, int entity, float scale, float life, Vec3 start) {
			super(born, life + 12);
			this.entity = entity;
			this.scale = scale;
			this.pos = start;
		}

		void end(double now) {
			if (endAt < 0) endAt = now;
		}

		@Override
		Vec3 at(double now) {
			return pos;
		}

		/** Centre du météore : le corps (plus haut pour le phénix complet). */
		Vec3 center(Entity e, float partial) {
			return new Vec3(Mth.lerp(partial, e.xo, e.getX()), Mth.lerp(partial, e.yo, e.getY()) + (scale > 1.2F ? 1.1 : 0.9),
					Mth.lerp(partial, e.zo, e.getZ()));
		}

		@Override
		void tick(ClientLevel level, float age) {
			double now = level.getGameTime();
			Entity e = level.getEntity(entity);
			if (e == null || !e.isAlive()) {
				dead = true;
				return;
			}
			PhoenixState s = e.getAttached(ModAttachments.PHOENIX);
			if (age > 3 && (s == null || s.anim() != PhoenixAnim.ANIM_HOOIN_AIR)) end(now);
			if (endAt >= 0 && now - endAt > 6) {
				dead = true;
				return;
			}
			Vec3 v = e.position().subtract(e.xo, e.yo, e.zo);
			speed = (float) v.length();
			if (speed > 0.05F) dir = dir.add(v.normalize().subtract(dir).scale(0.6)).normalize();
			pos = center(e, 1.0F);
			if (endAt >= 0) return;
			// étincelles et plumes semées le long de la chute (pas pour le joueur que suit la caméra : elle les traverserait)
			if (e == Minecraft.getInstance().getCameraEntity()) return;
			RandomSource r = level.getRandom();
			level.addParticle(ModParticles.PHOENIX_SPARK, pos.x, pos.y, pos.z, (r.nextDouble() - 0.5) * 0.2, 0.05, (r.nextDouble() - 0.5) * 0.2);
			if (((int) age) % 2 == 0) {
				level.addParticle(ModParticles.PHOENIX_FEATHER, pos.x, pos.y, pos.z, -dir.x * 0.1, 0.03, -dir.z * 0.1);
			}
		}

		@Override
		void render(Ctx c, float age, double now) {
			Minecraft mc = Minecraft.getInstance();
			Entity e = mc.level == null ? null : mc.level.getEntity(entity);
			if (e == null) return;
			float in = sm(age / 3.0F);
			float out = endAt < 0 ? 1.0F : 1.0F - (float) ((now - endAt) / 6.0);
			float a = in * Mth.clamp(out, 0.0F, 1.0F);
			if (a <= 0.01F) return;
			float k = 0.45F + 0.55F * Mth.clamp(speed / 1.8F, 0.0F, 1.0F);     // grossit en accélérant
			Vector3f d = new Vector3f((float) dir.x, (float) dir.y, (float) dir.z);
			Vector3f back = new Vector3f(d).negate();
			Vector3f ax = new Vector3f(), bx = new Vector3f();
			PhoenixFire.basis(d, ax, bx);
			float t = age;
			PhoenixFire.Batch f = c.fire;
			boolean firstPerson = e == mc.getCameraEntity() && mc.options.getCameraType() == CameraType.FIRST_PERSON;
			if (firstPerson) {
				// devant la caméra : couronne de flammes qui fend l'air et file de part et d'autre de la vue
				Vector3f front = new Vector3f(d).mul(2.4F);
				int n = 14;
				for (int i = 0; i < n; i++) {
					float h = hash(i * 31);
					float th = i * Mth.TWO_PI / n + t * 0.07F;
					Vector3f side = new Vector3f(ax).mul(Mth.cos(th)).add(new Vector3f(bx).mul(Mth.sin(th)));
					Vector3f base = new Vector3f(side).mul(1.5F + 0.3F * h).add(front);
					Vector3f dirT = new Vector3f(back).add(new Vector3f(side).mul(0.35F));
					f.flame(base, dirT, 2.2F * k * (0.75F + 0.5F * h), i % 3 == 0 ? GOLD : CYAN, i * 7, 0.7F * a);
				}
				return;
			}
			Vector3f p = c.rel(center(e, c.partial));
			float r = 1.05F * scale * k;
			// la traînée et les flammes s'arrêtent avant la caméra (vue de dos : on ne la traverse jamais)
			float along = -p.dot(back);
			float perp = new Vector3f(p).add(new Vector3f(back).mul(along)).length();
			boolean behind = along > 0.0F && perp < 2.5F + r;
			float reach = behind ? Math.max(1.0F, along - 3.0F) : 99.0F;
			float trailLen = Math.min(9.0F * scale * k, reach);
			float trailA = behind ? Mth.clamp((perp - 0.8F) / (2.0F + r), 0.0F, 1.0F) : 1.0F;
			// longue traînée de flammes bleues et dorées
			f.stream(new Vector3f(back).mul(0.6F * r).add(p), back, trailLen, c.far ? 6 : 12, 1.6F * r, -1, entity * 13, 0.9F * a * trailA);
			// flammes arrachées par la vitesse : elles partent du bord de la boule et filent vers l'arrière
			int n = c.far ? 8 : 16;
			for (int i = 0; i < n; i++) {
				float h1 = hash(i * 31 + 7), h2 = hash(i * 57 + 3), h3 = hash(i * 89 + 11);
				float th = i * 2.39996F + t * 0.1F;
				Vector3f side = new Vector3f(ax).mul(Mth.cos(th)).add(new Vector3f(bx).mul(Mth.sin(th)));
				Vector3f base = new Vector3f(side).mul((0.35F + 0.5F * h1) * r).add(new Vector3f(d).mul((h2 - 0.3F) * 0.5F * r)).add(p);
				Vector3f dirT = new Vector3f(back).add(new Vector3f(side).mul(0.15F));
				float len = Math.min((1.8F + 2.0F * h3) * scale * k, reach);
				f.flame(base, dirT, len, i % 4 == 0 ? GOLD : i % 4 == 1 ? MIXED : CYAN, i * 5 + entity, 0.95F * a);
			}
			// boule de feu bleue autour du corps (le phénix reste visible dedans : moins opaque)
			f.explosion(p, r * 1.05F, 0.55F * a, t * 0.06F, pingPong(t * 0.6F, 4, 10));
			// point chaud à l'avant : l'air fendu par la chute
			Vector3f front = new Vector3f(d).mul(0.7F * r).add(p);
			f.glow(p, 3.4F * r, RGB_CYAN, 0.5F * a);
			f.glow(front, 1.5F * r, RGB_WHITE, 0.7F * a);
		}
	}

	/** Impact du météore (en plus de Blast) : grande explosion au sol, cercle de flammes, colonne de feu, empreinte de serre. */
	static final class MeteorImpact extends Fx {
		final Vec3 pos;
		final float radius;
		/** Orientation du lanceur à l'impact (degrés) : sens de l'empreinte de serre. */
		final float yaw;

		MeteorImpact(double born, Vec3 pos, float radius, float yaw) {
			super(born, 40);
			this.pos = pos;
			this.radius = radius;
			this.yaw = yaw;
		}

		@Override
		Vec3 at(double now) {
			return pos;
		}

		@Override
		void tick(ClientLevel level, float age) {
			RandomSource r = level.getRandom();
			if (age < 1.0F) {
				for (int i = 0; i < 12; i++) {
					level.addParticle(ModParticles.PHOENIX_FEATHER, pos.x, pos.y + 0.4, pos.z, (r.nextDouble() - 0.5) * 0.5, 0.25 + r.nextDouble() * 0.3, (r.nextDouble() - 0.5) * 0.5);
				}
			}
			if (age < 12.0F && ((int) age) % 2 == 0) {
				for (int i = 0; i < 3; i++) {
					double a = r.nextDouble() * Math.PI * 2, rr = radius * 0.6 * Math.sqrt(r.nextDouble());
					level.addParticle(ModParticles.PHOENIX_SPARK, pos.x + Math.cos(a) * rr, pos.y + 0.1, pos.z + Math.sin(a) * rr, 0, 0.08 + r.nextDouble() * 0.06, 0);
				}
			}
		}

		@Override
		void render(Ctx c, float age, double now) {
			float k = Math.min(1.0F, age / 28.0F);
			float al = 1.0F - sm(k);
			Vector3f g = c.rel(pos).add(0, 0.06F, 0);
			Vector3f up = new Vector3f(0, 1, 0);
			PhoenixFire.Batch f = c.fire;
			// grande boule de feu qui se pose sur le sol (32 images en ~27 ticks)
			float fr = age * 1.2F;
			if (fr < 32.0F) {
				f.explosion(new Vector3f(g).add(0, radius * 0.55F + age * 0.03F, 0), radius * (1.1F + 0.4F * sm(age / 8.0F)), 1.0F, 0.0F, (int) fr);
			}
			// cercle de flammes qui file au ras du sol, bien au-delà de la zone de dégâts
			float big = radius * (0.3F + 1.9F * sm(Math.min(1.0F, k * 1.8F)));
			f.ring(g, up, big, c.far ? 14 : 32, radius * 0.5F * al + 0.15F, -1, 211, al, 0.4F, age * 0.004F);
			// empreinte de serre (comme dans l'anime) : trois griffes vers l'avant et l'ergot, gravées en feu sur le sol, qui
			// se tracent d'un coup puis s'éteignent lentement ; des flammes montent le long de chaque griffe
			float imprint = 1.0F - sm((age - 14.0F) / 14.0F);
			if (imprint > 0.01F) {
				float draw = sm(age / 2.5F);
				Vector3f fwd = new Vector3f(Mth.sin(-yaw * Mth.DEG_TO_RAD), 0, Mth.cos(-yaw * Mth.DEG_TO_RAD));
				Vector3f ground = new Vector3f(g).add(0, 0.02F, 0);
				float L = radius * 0.95F;
				c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.CLAW), (ps, vc) -> {
					for (int i = -1; i <= 1; i++) {
						Vector3f dir = new Vector3f(fwd).rotateY(i * 0.42F);
						Vector3f a = new Vector3f(dir).mul(0.25F * L).add(ground), b = new Vector3f(dir).mul(L * (i == 0 ? 1.15F : 1.0F)).add(ground);
						Vector3f side = new Vector3f(dir).cross(up).normalize();
						PhoenixFlames.stroke(vc, ps, a, b, side, 0.12F * L * i, up, 0.32F * L, draw, FlameMesh.argb(0.95F * imprint, 0xFFFFFF));
					}
					Vector3f a = new Vector3f(fwd).mul(-0.2F * L).add(ground), b = new Vector3f(fwd).mul(-0.75F * L).add(ground);
					PhoenixFlames.stroke(vc, ps, a, b, new Vector3f(fwd).cross(up).normalize(), 0, up, 0.26F * L, draw, FlameMesh.argb(0.9F * imprint, 0xFFFFFF));
				});
				if (!c.far) {
					for (int i = -1; i <= 1; i++) {
						Vector3f dir = new Vector3f(fwd).rotateY(i * 0.42F);
						for (int j = 0; j < 4; j++) {
							float s = (0.3F + 0.22F * j) * L * (i == 0 ? 1.1F : 1.0F);
							if (s > draw * L) break;
							f.flame(new Vector3f(dir).mul(s).add(ground), up, 0.45F * L * imprint * (1.0F - 0.15F * j), j % 2 == 0 ? CYAN : GOLD,
									600 + i * 11 + j, 0.9F * imprint);
						}
					}
				}
			}
			// colonne de flammes qui jaillit du cratère puis retombe
			float col = 1.0F - sm(k * 1.6F);
			if (col > 0.01F) {
				float rise = 0.4F + 0.6F * sm(k * 5.0F);
				int n = c.far ? 6 : 12;
				for (int i = 0; i < n; i++) {
					float h1 = hash(i * 37 + 1), h2 = hash(i * 61 + 9);
					float th = i * 2.39996F;
					float rr = radius * 0.35F * h1;
					Vector3f base = new Vector3f(Mth.cos(th) * rr, 0.0F, Mth.sin(th) * rr).add(g);
					Vector3f dirT = new Vector3f(Mth.cos(th) * 0.15F, 1.0F, Mth.sin(th) * 0.15F);
					f.flame(base, dirT, radius * (1.3F + 1.1F * h2) * rise * col, i % 3 == 0 ? GOLD : i % 3 == 1 ? MIXED : CYAN, 700 + i, 0.95F * col);
				}
			}
			f.glow(new Vector3f(g).add(0, 0.5F, 0), radius * 3.0F * (0.7F + 0.5F * k), RGB_CYAN, 0.6F * al);
		}
	}

	// ------------------------------------------------------------------ Tempête du Phénix

	static final class Storm extends Fx {
		final Vec3 origin, target;
		final float radius;
		final boolean full;
		final int count, seed, travel;
		final Vec3 right, upv;

		Storm(double born, Vec3 origin, Vec3 target, float radius, boolean full, int count, int seed) {
			super(born, 0);
			this.origin = origin;
			this.target = target;
			this.radius = radius;
			this.full = full;
			this.count = Math.min(count, 200);
			this.seed = seed;
			double dist = origin.distanceTo(target);
			this.travel = Mth.clamp((int) (dist / 1.6), 8, 22);
			Vec3 f = target.subtract(origin).normalize();
			Vec3 r = new Vec3(-f.z, 0, f.x);
			this.right = r.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : r.normalize();
			this.upv = this.right.cross(f).normalize();
			this.life = travel * 1.3F + 26.0F;
		}

		@Override
		Vec3 at(double now) {
			return target;
		}

		float lifeTicks() {
			return travel * 1.3F + 26.0F;
		}

		/** Position et tangente de la plume i au temps t (ticks depuis le départ). Courbe de Bézier quadratique. */
		Vec3[] feather(int i, float t) {
			float h1 = hash(seed + i * 13), h2 = hash(seed + i * 29 + 5), h3 = hash(seed + i * 47 + 11);
			int side = (i & 1) == 0 ? 1 : -1;
			float span = full ? 4.2F : 2.3F;
			// départ le long des ailes, plus haut vers les pointes
			double along = 0.6 + span * h1;
			Vec3 a = origin.add(right.scale(side * along)).add(upv.scale(0.2 + 0.5 * h1));
			// point de contrôle : éventail vers l'extérieur et le haut
			Vec3 mid = origin.add(target).scale(0.5);
			Vec3 ctrl = mid.add(right.scale(side * (2.0 + span * 1.3 * h2))).add(upv.scale(1.5 + 3.0 * h3));
			// arrivée : dans la zone visée
			double ang = h2 * Math.PI * 2;
			double rr = radius * Math.sqrt(h3) * 0.85;
			Vec3 b = target.add(Math.cos(ang) * rr, 0.1 + h1 * 0.6, Math.sin(ang) * rr);
			float delay = (i % 8) * 0.7F;
			float dur = travel * (0.8F + 0.45F * h1);
			float u = Mth.clamp((t - delay) / dur, 0.0F, 1.0F);
			float e = u * u * (3.0F - 2.0F * u) * 0.35F + u * 0.65F;
			Vec3 p = a.scale((1 - e) * (1 - e)).add(ctrl.scale(2 * (1 - e) * e)).add(b.scale(e * e));
			Vec3 tan = ctrl.subtract(a).scale(2 * (1 - e)).add(b.subtract(ctrl).scale(2 * e));
			return new Vec3[] {p, tan, new Vec3(u, t - delay, 0)};
		}

		@Override
		void tick(ClientLevel level, float age) {
			// étincelles à l'arrivée des plumes
			if (age > travel * 0.8F && age < travel * 1.3F + 4) {
				for (int i = 0; i < 4; i++) {
					double a = level.getRandom().nextDouble() * Math.PI * 2, r = radius * Math.sqrt(level.getRandom().nextDouble());
					level.addParticle(ModParticles.PHOENIX_SPARK, target.x + Math.cos(a) * r, target.y + 0.2, target.z + Math.sin(a) * r, 0, 0.12, 0);
				}
			}
			if (age > lifeTicks()) dead = true;
		}

		@Override
		void render(Ctx c, float age, double now) {
			PhxMesh m = PhoenixModels.featherMesh();
			int n = c.far ? count / 2 : count;
			List<Matrix4f> mats = new ArrayList<>(n);
			List<Integer> kinds = new ArrayList<>(n);
			float fsc = full ? 1.6F : 1.25F;
			for (int i = 0; i < n; i++) {
				Vec3[] f = feather(i, age);
				float u = (float) f[2].x;
				if (f[2].y < 0 || u >= 1.0F) continue;
				Vector3f p = c.rel(f[0]);
				float spin = age * 0.6F + i;
				mats.add(orient(p, f[1], fsc, 0).rotateZ(spin * 0.4F));
				kinds.add(i % 3);
				// chaque plume est suivie de sa flamme (une sur deux de loin)
				if (!c.far || i % 2 == 0) {
					Vector3f back = new Vector3f((float) -f[1].x, (float) -f[1].y, (float) -f[1].z).normalize();
					Vector3f tail = new Vector3f(back).mul(0.3F * fsc).add(p);
					c.fire.flame(tail, back.add(0, 0.25F, 0), 1.0F * fsc, i % 4 == 0 ? GOLD : i % 4 == 1 ? MIXED : CYAN, seed + i, 0.9F);
				}
			}
			if (!mats.isEmpty()) {
				// plumes de flamme V2 (cyan pâle, pointe dorée) + feu qui défile dessus
				c.col.submitCustomGeometry(c.ps, RenderTypes.entityCutoutCull(PhoenixFire.BODY), (ps, vc) -> {
					for (int i = 0; i < mats.size(); i++) m.emitRigid(vc, ps, kinds.get(i), mats.get(i), false, 0.0F, 1.0F, c.far ? 0.0F : 0.012F);
				});
				float sv = age * 0.12F;
				c.col.submitCustomGeometry(c.ps, RenderTypes.entityTranslucentEmissive(PhoenixFire.SCROLL), (ps, vc) -> {
					for (int i = 0; i < mats.size(); i++) m.emitRigid(vc, ps, kinds.get(i), mats.get(i), true, sv, 0.9F, 0.0F);
				});
			}
			// impact : explosion, cercle et gerbe de flammes au sol à l'arrivée des vagues
			float k = (age - travel) / 22.0F;
			if (k > 0.0F && k < 1.0F) {
				float al = 1.0F - k;
				Vector3f g = c.rel(target).add(0, 0.1F, 0);
				Vector3f up = new Vector3f(0, 1, 0);
				float r = radius * (0.6F + 0.5F * sm(k));
				c.fire.explosion(new Vector3f(g).add(0, radius * 0.45F, 0), radius * 0.9F, 1.0F, 2.0F, (int) (k * 31.0F));
				c.fire.ring(g, up, r, c.far ? 10 : 22, 0.9F * al + 0.1F, -1, 63, al, 0.35F, age * 0.01F);
				c.fire.glow(g, radius * 2.0F, RGB_CYAN, 0.5F * al);
			}
		}
	}

	// ------------------------------------------------------------------ Ongle (griffe de grue)

	/**
	 * Ruée d'Ongle : la serre tendue du lanceur brûle (lueur, flammes vers l'arrière) et trace trois sillages de flammes
	 * parallèles (les trois griffes, cœur doré au milieu) tant que dure la ruée.
	 */
	static final class OngleTrail extends Fx {
		final int entity;
		final float size;
		Vec3 pos = Vec3.ZERO;
		Vec3 dir = new Vec3(0, 0, 1);
		float speed;
		double endAt = -1;

		OngleTrail(double born, int entity, float size, float life) {
			super(born, life + 8);
			this.entity = entity;
			this.size = size;
		}

		@Override
		Vec3 at(double now) {
			return pos;
		}

		/** Serre tendue : devant et un peu sous le corps, dans le sens de la ruée. */
		Vec3 talon(Entity e, float partial) {
			Vec3 feet = new Vec3(Mth.lerp(partial, e.xo, e.getX()), Mth.lerp(partial, e.yo, e.getY()), Mth.lerp(partial, e.zo, e.getZ()));
			return feet.add(0, 0.55 * size, 0).add(dir.scale(0.7 * size));
		}

		@Override
		void tick(ClientLevel level, float age) {
			double now = level.getGameTime();
			Entity e = level.getEntity(entity);
			if (e == null || !e.isAlive()) {
				dead = true;
				return;
			}
			PhoenixState s = e.getAttached(ModAttachments.PHOENIX);
			Vec3 v = e.position().subtract(e.xo, e.yo, e.zo);
			speed = (float) v.length();
			if (speed > 0.08F) dir = dir.add(v.normalize().subtract(dir).scale(0.7)).normalize();
			pos = talon(e, 1.0F);
			// (ultime : la traînée dure ce que le combo a prévu, même pendant les temps d'arrêt entre deux griffures)
			boolean ult = s != null && PhoenixUlt.isUlt(s.anim());
			if (endAt < 0 && age > 2 && (ult ? age > life - 8 : s == null || s.anim() != PhoenixAnim.ANIM_ONGLE || speed < 0.25F && age > 5)) endAt = now;
			if (endAt >= 0 && now - endAt > 6) {
				dead = true;
				return;
			}
			if (endAt >= 0 || e == Minecraft.getInstance().getCameraEntity()) return;
			RandomSource r = level.getRandom();
			level.addParticle(ModParticles.PHOENIX_SPARK, pos.x, pos.y, pos.z, (r.nextDouble() - 0.5) * 0.15, 0.04, (r.nextDouble() - 0.5) * 0.15);
		}

		@Override
		void render(Ctx c, float age, double now) {
			Minecraft mc = Minecraft.getInstance();
			Entity e = mc.level == null ? null : mc.level.getEntity(entity);
			if (e == null) return;
			float a = sm(age / 2.0F) * (endAt < 0 ? 1.0F : Mth.clamp(1.0F - (float) ((now - endAt) / 6.0), 0.0F, 1.0F));
			if (a <= 0.01F) return;
			boolean firstPerson = e == mc.getCameraEntity() && mc.options.getCameraType() == CameraType.FIRST_PERSON;
			Vector3f p = c.rel(talon(e, c.partial));
			Vector3f back = new Vector3f((float) -dir.x, (float) -dir.y, (float) -dir.z);
			Vector3f side = new Vector3f(back).cross(0, 1, 0);
			if (side.lengthSquared() < 1.0E-4F) side.set(1, 0, 0);
			side.normalize();
			float len = Math.min(6.5F * size, 0.6F + speed * age * 0.9F);
			PhoenixFire.Batch f = c.fire;
			if (!firstPerson) {
				// trois sillages de griffes : flammes cyan sur les côtés, dorées au milieu
				for (int i = -1; i <= 1; i++) {
					Vector3f h = new Vector3f(side).mul(i * 0.22F * size).add(p);
					f.stream(h, new Vector3f(back).add(0, 0.12F, 0), len, c.far ? 4 : 7, 0.75F * size, i == 0 ? GOLD : CYAN, 800 + i * 37, 0.9F * a);
				}
			}
			// la serre brûle : flammes qui filent vers l'arrière, lueur
			for (int i = 0; i < 5; i++) {
				float h = hash(i * 37 + 5);
				Vector3f off = new Vector3f(side).mul((h - 0.5F) * 0.5F * size).add(0, (hash(i * 17) - 0.5F) * 0.4F * size, 0);
				f.flame(new Vector3f(p).add(off), new Vector3f(back).add(0, 0.3F, 0), (0.9F + 0.7F * h) * size, i % 2 == 0 ? CYAN : MIXED, 850 + i, 0.95F * a);
			}
			f.glow(p, 1.4F * size, RGB_CYAN, 0.6F * a);
		}
	}

	/**
	 * Lacération d'Ongle : trois griffures de flamme qui se tracent l'une après l'autre en travers de la cible (des flammes
	 * montent le long de chacune), boule de feu et cercle de flammes poussé dans le sens de la ruée.
	 */
	static final class OngleSlash extends Fx {
		final Vec3 pos;
		final Vector3f dir;
		final float size;
		final boolean hit;

		OngleSlash(double born, Vec3 pos, Vec3 dir, float size, boolean hit) {
			super(born, 26);
			this.pos = pos;
			Vector3f d = new Vector3f((float) dir.x, (float) dir.y, (float) dir.z);
			this.dir = d.lengthSquared() < 1.0E-6F ? new Vector3f(0, 0, 1) : d.normalize();
			this.size = size;
			this.hit = hit;
		}

		@Override
		Vec3 at(double now) {
			return pos;
		}

		@Override
		void tick(ClientLevel level, float age) {
			if (age < 1.0F) {
				RandomSource r = level.getRandom();
				for (int i = 0; i < (hit ? 10 : 6); i++) {
					level.addParticle(ModParticles.PHOENIX_SPARK, pos.x, pos.y, pos.z, dir.x * 0.3 + (r.nextDouble() - 0.5) * 0.5,
							0.1 + r.nextDouble() * 0.25, dir.z * 0.3 + (r.nextDouble() - 0.5) * 0.5);
				}
				for (int i = 0; i < 3; i++) {
					level.addParticle(ModParticles.PHOENIX_FEATHER, pos.x, pos.y, pos.z, (r.nextDouble() - 0.5) * 0.4, 0.15 + r.nextDouble() * 0.2,
							(r.nextDouble() - 0.5) * 0.4);
				}
			}
		}

		@Override
		void render(Ctx c, float age, double now) {
			Vector3f d = dir;
			// les griffures se tracent DEVANT la cible, face au lanceur (jamais cachées dans le corps de la créature)
			Vector3f p = c.rel(pos).sub(new Vector3f(d).mul(0.9F * size));
			Vector3f s = new Vector3f(d).cross(0, 1, 0);
			if (s.lengthSquared() < 1.0E-4F) s.set(1, 0, 0);
			s.normalize();
			Vector3f u = new Vector3f(s).cross(d).normalize();
			// griffures en diagonale (du haut d'un côté vers le bas de l'autre), décalées en parallèle
			Vector3f along = new Vector3f(s).mul(0.72F).add(new Vector3f(u).mul(-0.69F)).normalize();
			Vector3f across = new Vector3f(s).mul(0.69F).add(new Vector3f(u).mul(0.72F)).normalize();
			float R = 1.6F * size;
			PhoenixFire.Batch f = c.fire;
			c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.CLAW), (ps, vc) -> {
				for (int i = 0; i < 3; i++) {
					float k = age - i * 1.2F;
					if (k <= 0.0F) continue;
					float draw = sm(k / 2.0F);
					float fade = 1.0F - sm((k - 6.0F) / 10.0F);
					if (fade <= 0.01F) continue;
					Vector3f center = new Vector3f(across).mul((i - 1) * 0.42F * R).add(new Vector3f(d).mul(-0.12F * i * R)).add(p);
					Vector3f a = new Vector3f(along).mul(-R).add(center), b = new Vector3f(along).mul(R).add(center);
					PhoenixFlames.stroke(vc, ps, a, b, new Vector3f(d).negate(), 0.28F * R, across, 0.4F * R, draw, FlameMesh.argb(fade, 0xFFFFFF));
				}
			});
			Vector3f up = new Vector3f(0, 1, 0);
			for (int i = 0; i < 3; i++) {
				float k = age - i * 1.2F;
				if (k <= 0.0F) continue;
				float draw = sm(k / 2.0F);
				float fade = 1.0F - sm((k - 5.0F) / 10.0F);
				if (fade <= 0.01F) continue;
				Vector3f center = new Vector3f(across).mul((i - 1) * 0.42F * R).add(new Vector3f(d).mul(-0.12F * i * R)).add(p);
				int nf = c.far ? 2 : 5;
				for (int j = 0; j < nf; j++) {
					float q = (j + 0.5F) / nf;
					if (q > draw) break;
					Vector3f base = new Vector3f(along).mul((q * 2.0F - 1.0F) * R).add(center);
					f.flame(base, new Vector3f(up).add(new Vector3f(d).mul(-0.3F)), 0.55F * size * fade, (i + j) % 3 == 1 ? GOLD : CYAN, 900 + i * 7 + j, fade);
				}
			}
			float ring = age / 12.0F;
			if (ring < 1.0F) {
				float al = 1.0F - sm(ring);
				float rr = (0.5F + 2.2F * sm(ring)) * size;
				f.ring(p, d, rr, c.far ? 8 : 16, 0.8F * size * al + 0.1F, -1, 71, al, 0.25F, age * 0.02F);
				if (hit) {
					f.explosion(p, size * (0.7F + 0.5F * sm(ring)), 1.0F, 0.7F, (int) (ring * 31.0F));
				}
				f.glow(p, 2.6F * size * (0.6F + 0.6F * ring), RGB_CYAN, 0.7F * al);
			}
		}
	}

	// ------------------------------------------------------------------ traînées de vol

	static final class Trail {
		final Vec3[] pts = new Vec3[14];
		int count;
		boolean full;

		void push(Vec3 p, boolean full) {
			this.full = full;
			System.arraycopy(pts, 0, pts, 1, pts.length - 1);
			pts[0] = p;
			count = 0;
			for (Vec3 q : pts) if (q != null) count++;
		}

		boolean empty() {
			return count == 0;
		}

		void render(Ctx c, float now) {
			List<Vector3f> line = new ArrayList<>();
			for (Vec3 q : pts) {
				if (q == null) break;
				line.add(c.rel(q));
			}
			if (line.size() < 3) return;
			// flammes semées derrière l'oiseau : elles restent en arrière et rapetissent
			float h = full ? 1.3F : 0.6F;
			for (int i = 1; i < line.size() - 1; i += 2) {
				float k = 1.0F - i / (float) line.size();
				Vector3f a = line.get(i), b = line.get(i + 1);
				Vector3f dir = new Vector3f(b).sub(a);
				if (dir.lengthSquared() < 1.0E-6F) continue;
				dir.normalize().add(0, 0.35F, 0);
				c.fire.flame(a, dir, h * (0.4F + 0.6F * k), i % 4 == 1 ? CYAN : MIXED, 1000 + i + (int) (now * 0.0F), 0.75F * k);
			}
			// chaîne de maillons dorés (traînées en chaîne du phénix)
			c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.CHAIN), (ps, vc) -> {
				for (int i = 2; i < line.size(); i += 2) {
					float k = 1.0F - i / (float) line.size();
					Vector3f p = line.get(i);
					FlameMesh.glow(vc, ps, p, (full ? 0.3F : 0.18F) * (0.6F + 0.4F * k), FlameMesh.argb(0.85F * k, 0xFFFFFF), c.camRot, i * 0.9F);
				}
			});
		}
	}
}
