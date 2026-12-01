package minepiece.noah.client.phoenix;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.ability.phoenix.PhoenixAnim;
import minepiece.noah.ability.phoenix.PhoenixState;
import minepiece.noah.client.mera.FlameMesh;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.network.PhoenixFxPayload;
import minepiece.noah.particle.ModParticles;
import minepiece.noah.client.WadoShake;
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

/**
 * Effets du phénix dans le monde, entièrement côté client (aucune entité) :
 *  - Blue Bird : le lanceur pointe sa cible (cible marquée d'anneaux) ; des flammes bleues et jaunes s'enroulent au bout
 *    de son aile et forment une grosse boule de feu (cœur jaune, bord bleu), qui file jusqu'à la cible (traînée, anneaux
 *    de sillage) et explose : éclair, boule de feu qui gonfle, gerbes bleues et jaunes, onde, fumée, braises ;
 *  - Hoo-in : le lanceur tombe comme un météore bleu (coque de flammes, langues et longue traînée qui filent vers
 *    l'arrière, anneau de choc à l'avant, lueur, flammes d'âme), puis onde de choc au sol, colonne de flammes, secousse ;
 *  - Tempête du Phénix : des dizaines de plumes (3 modèles) en éventail qui convergent ; UN seul objet pour toute la
 *    tempête, trajectoires calculées depuis une graine (rendu groupé : 2 appels de dessin pour toutes les plumes) ;
 *  - traînées des phénix en vol rapide : ruban de flammes bleues et chaîne de maillons dorés.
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
		boolean far;

		Ctx(PoseStack ps, SubmitNodeCollector col, Vec3 cam, Quaternionf camRot, float partial) {
			this.ps = ps;
			this.col = col;
			this.cam = cam;
			this.camRot = camRot;
			this.partial = partial;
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

	static Matrix4f orient(Vector3f pos, Vec3 dir, float scale, float cy) {
		Vec3 d = dir.lengthSqr() < 1.0E-6 ? new Vec3(0, 0, -1) : dir.normalize();
		float yaw = (float) Math.atan2(-d.x, -d.z);
		float pitch = (float) Math.asin(Mth.clamp(d.y, -1.0, 1.0));
		return new Matrix4f().translate(pos).rotateY(yaw).rotateX(pitch).scale(scale / 16.0F).translate(0, -cy, 0);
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
					// fin du météore : grande onde au ras du sol, colonne de flammes, secousse de la vue tout près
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
		Ctx c = new Ctx(ctx.poseStack(), ctx.submitNodeCollector(), ls.cameraRenderState.pos, mc.gameRenderer.mainCamera().rotation(), partial);
		for (Fx f : EFFECTS) {
			float age = (float) (now - f.born);
			if (f.dead || age < 0 || age > f.life) continue;
			c.far = f.at(now).distanceTo(c.cam) > LOD_FAR;
			f.render(c, age, now);
		}
		for (Trail t : TRAILS.values()) t.render(c, (float) now);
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
	 * Corps de la boule de feu (charge et vol) : cœur jaune vif, enveloppe et flammes bleues, lueurs jaune et bleue.
	 * @param back direction vers laquelle les flammes filent (null : boule immobile, les flammes montent)
	 */
	static void ball(Ctx c, Vector3f p, Vector3f back, float R, float t, float a, int seed) {
		if (a <= 0.01F || R <= 0.01F) return;
		// lueurs : halo bleu, cœur chaud
		c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.GLOW), (ps, vc) ->
				PhoenixFlames.glow(vc, ps, p, R * 4.4F, 0.4F * a, 0x5FC8FF, c.camRot, t * 0.03F));
		c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.GLOW), (ps, vc) ->
				FlameMesh.glow(vc, ps, p, R * 2.6F, FlameMesh.argb(0.7F * a, 0xFFD27A), c.camRot, -t * 0.04F));
		// cœur de feu jaune et orangé (feu « normal »), deux couches qui tournent en sens contraire
		c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.CORE), (ps, vc) -> {
			FlameMesh.shell(vc, ps, p, R * 0.8F, FlameMesh.argb(a, 0xFFFFFF), c.far ? 10 : 16, c.far ? 7 : 11, t * 2.0F, 0.06F, 0.1F);
			FlameMesh.shell(vc, ps, p, R * 0.92F, FlameMesh.argb(0.45F * a, 0xFFFFFF), c.far ? 10 : 16, c.far ? 7 : 11, -t * 1.5F, -0.05F, 0.14F);
		});
		// bord bleu : couronne de flammes bleues autour du cœur
		// flammes bleues (et jaunes) : elles montent si la boule est immobile, filent derrière elle en vol
		int n = c.far ? 8 : 16;
		if (back == null) {
			c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.FLAME), (ps, vc) ->
					FlameMesh.corona(vc, ps, p, R, n, 1.1F, 0.5F, t * 2.0F, t * 0.06F, FlameMesh.argb(0.9F * a, 0xFFFFFF), c.far ? 3 : 4, seed));
			c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.FLAME), (ps, vc) ->
					FlameMesh.corona(vc, ps, p, R * 0.75F, n / 2, 0.9F, 0.45F, t * 2.4F, -t * 0.08F, FlameMesh.argb(0.9F * a, 0xFFFFFF), 3, seed + 17));
			return;
		}
		Vector3f ax = new Vector3f(), bx = new Vector3f();
		basis(back, ax, bx);
		c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.FLAME), (ps, vc) -> {
			for (int i = 0; i < n; i++) {
				float h1 = FlameMesh.hash(seed + i * 31), h2 = FlameMesh.hash(seed + i * 57 + 3);
				float th = i * 2.39996F + t * 0.12F;
				Vector3f side = new Vector3f(ax).mul(Mth.cos(th)).add(new Vector3f(bx).mul(Mth.sin(th)));
				Vector3f base = new Vector3f(side).mul((0.55F + 0.4F * h1) * R).add(new Vector3f(back).mul(-0.3F * R)).add(p);
				Vector3f dir = new Vector3f(back).add(new Vector3f(side).mul(0.3F)).normalize();
				FlameMesh.tongue(vc, ps, base, dir, R * (1.6F + 1.6F * h2), R * (0.75F + 0.35F * h1), t * 3.0F, i * 1.7F + seed, 0.22F,
						FlameMesh.argb(0.9F * a, 0xFFFFFF), c.far ? 3 : 5);
			}
		});
		c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.FLAME), (ps, vc) -> {
			for (int i = 0; i < n / 2; i++) {
				float h1 = FlameMesh.hash(seed + i * 43 + 9);
				float th = i * Mth.TWO_PI / (n / 2) + t * 0.18F;
				Vector3f side = new Vector3f(ax).mul(Mth.cos(th)).add(new Vector3f(bx).mul(Mth.sin(th)));
				Vector3f base = new Vector3f(side).mul(0.35F * R).add(p);
				Vector3f dir = new Vector3f(back).add(new Vector3f(side).mul(0.15F)).normalize();
				FlameMesh.tongue(vc, ps, base, dir, R * (1.2F + 1.0F * h1), R * 0.5F, t * 3.3F, i * 2.3F + seed + 5, 0.18F,
						FlameMesh.argb(0.9F * a, 0xFFFFFF), c.far ? 3 : 4);
			}
		});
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
				m = eye.add(lv0.scale(1.8)).add(new Vec3(-f0.z, 0.0, f0.x).scale(0.75)).add(0, -0.5, 0);
			}
			Vector3f p = c.rel(m);
			float k = sm(age / charge);                                   // la boule grossit pendant la charge
			float R = 0.7F * size * (0.15F + 0.85F * k) * (firstPerson ? 0.5F : 1.0F);
			Vec3 lv = e.getViewVector(c.partial);
			Vector3f d = new Vector3f((float) lv.x, (float) lv.y, (float) lv.z);
			Vector3f ax = new Vector3f(), bx = new Vector3f();
			basis(d, ax, bx);
			float t = age;
			// flammes qui s'enroulent en spirale vers le bout de l'aile, de plus en plus serrées
			float spread = (0.4F + 0.7F * (1.0F - 0.6F * k)) * size * (firstPerson ? 0.45F : 1.0F);
			int n = c.far ? 6 : 12;
			for (int col = 0; col < 2; col++) {
				int parity = col;
				c.col.submitCustomGeometry(c.ps, col == 0 ? PhoenixFlames.type(PhoenixFlames.FLAME) : FlameMesh.type(FlameMesh.FLAME), (ps, vc) -> {
					for (int i = parity; i < n; i += 2) {
						float h = FlameMesh.hash(i * 37 + 11);
						float th = i * Mth.TWO_PI / n + t * 0.35F;
						Vector3f side = new Vector3f(ax).mul(Mth.cos(th)).add(new Vector3f(bx).mul(Mth.sin(th)));
						Vector3f tang = new Vector3f(ax).mul(-Mth.sin(th)).add(new Vector3f(bx).mul(Mth.cos(th)));
						Vector3f base = new Vector3f(side).mul(spread * (0.8F + 0.4F * h)).add(new Vector3f(d).mul((h - 0.5F) * 0.5F * size)).add(p);
						Vector3f dir = new Vector3f(p).sub(base).normalize().add(tang.mul(0.8F)).normalize();
						FlameMesh.tongue(vc, ps, base, dir, spread * 0.9F, 0.12F + 0.16F * size, t * 3.0F, i * 1.3F, 0.25F,
								FlameMesh.argb(0.85F * Math.min(1.0F, age / 3.0F), 0xFFFFFF), 4);
					}
				});
			}
			ball(c, p, null, R, t, Math.min(1.0F, age / 3.0F), owner * 7);
		}
	}

	/** Cible pointée par le Blue Bird : anneaux bleu et jaune qui tournent sous la créature visée (ou au point visé). */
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
			c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.RING), (ps, vc) -> {
				FlameMesh.ring(vc, ps, g, up, R * 0.86F, R * 1.12F, FlameMesh.argb(0.85F * a, 0x9CEEFF), 40, t * 0.08F, 0.04F, t);
				FlameMesh.ring(vc, ps, new Vector3f(g).add(0, 0.02F, 0), up, R * 0.46F, R * 0.62F, FlameMesh.argb(0.85F * a, 0xFFD86A), 32, -t * 0.12F, 0.04F, t);
			});
			// quatre petites flammes qui pointent la cible
			c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.FLAME), (ps, vc) -> {
				for (int i = 0; i < 4; i++) {
					float th = i * Mth.HALF_PI + t * 0.08F;
					Vector3f b = new Vector3f(Mth.cos(th) * R, 0.0F, Mth.sin(th) * R).add(g);
					FlameMesh.tongue(vc, ps, b, up, 0.5F + 0.15F * Mth.sin(t * 0.5F + i), 0.25F, t * 3.0F, i * 2.1F, 0.2F, FlameMesh.argb(0.8F * a, 0xFFFFFF), 4);
				}
			});
			c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.GLOW), (ps, vc) ->
					PhoenixFlames.glow(vc, ps, new Vector3f(g).add(0, 0.3F, 0), R * 2.2F, 0.3F * a, 0x8FE3FF, c.camRot, t * 0.02F));
		}
	}

	/** Boule de feu du Blue Bird en vol : cœur jaune, flammes bleues qui filent derrière, traînée jaune et bleue, anneaux de sillage. */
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
			level.addParticle(ParticleTypes.FLAME, p.x + (r.nextDouble() - 0.5) * s, p.y + (r.nextDouble() - 0.5) * s, p.z + (r.nextDouble() - 0.5) * s,
					-vel.x * 0.04, 0.02, -vel.z * 0.04);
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
			// traînée : feu orangé au centre, voile bleu autour
			c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.TRAIL), (ps, vc) ->
					FlameMesh.trail(vc, ps, p, back, len, 2.6F * R, t, FlameMesh.argb(0.65F * a, 0xFFFFFF), c.far ? 6 : 10, 1.0F));
			c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.TRAIL), (ps, vc) ->
					FlameMesh.trail(vc, ps, p, back, len * 0.8F, 1.4F * R, t * 1.3F, FlameMesh.argb(0.9F * a, 0xFFFFFF), c.far ? 5 : 9, 4.0F));
			// anneaux de sillage qui s'éloignent derrière la boule, jaune et bleu en alternance
			if (!c.far) {
				float phase = (t * 0.35F) % 1.0F;
				for (int col = 0; col < 2; col++) {
					int parity = col;
					c.col.submitCustomGeometry(c.ps, col == 0 ? FlameMesh.type(FlameMesh.RING) : PhoenixFlames.type(PhoenixFlames.SHOCK_CEL), (ps, vc) -> {
						for (int i = parity; i < 4; i += 2) {
							float s = (i + phase) * 1.1F * size;
							if (s > len) break;
							float k = 1.0F - (i + phase) / 4.0F;
							Vector3f q = new Vector3f(back).mul(s).add(p);
							float rr = R * (1.05F - 0.12F * (i + phase));
							FlameMesh.ring(vc, ps, q, back, rr * 0.7F, rr, FlameMesh.argb(0.6F * a * k, parity == 0 ? 0xFFFFFF : 0x9CEEFF), 28, t * 0.2F + i, 0.08F, t);
						}
					});
				}
			}
			// la masse de feu prend la forme d'un oiseau de feu qui bat des ailes (comme dans l'anime) : un petit phénix
			// complet (mêmes modèle, flammes et chaînes dorées que la forme Phénix), la boule reste son cœur brûlant
			firebird(c, p, vel, size, t, a);
			ball(c, p, back, R * 0.5F, t, a, 3);
		}
	}

	/** Oiseau de feu du Blue Bird : le modèle du phénix complet, réduit, orienté selon sa vitesse, battements rapides. */
	static void firebird(Ctx c, Vector3f p, Vec3 vel, float size, float t, float a) {
		BbModel m = PhoenixModels.full();
		BbModel.Pose pose = m.new Pose();
		pose.add("flight_flap", t / 20.0F * 1.7F, 1.0F);
		for (int k = 0; k < 3; k++) {
			for (int j = 0; j < 9; j++) {
				pose.rot("chain_" + k + "_" + j, 1.2F + Mth.sin(t * 0.45F + k * 1.3F - j * 0.6F) * 3.5F,
						Mth.sin(t * 0.5F + k * 2.1F - j * 0.7F) * 4.0F, 0.0F);
			}
		}
		float s = 0.34F * size * (0.35F + 0.65F * a);
		Matrix4f root = orient(p, vel, s, 21.0F);
		Matrix4f[] mats = m.matrices(pose, root, null);
		c.col.submitCustomGeometry(c.ps, RenderTypes.entityCutoutCull(PhoenixModels.FULL_ATLAS),
				(ps, vc) -> m.emit(vc, ps, mats, 0xFFFFFFFF, 0xF000F0, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, null));
		int lod = c.far ? 1 : 0;
		c.col.submitCustomGeometry(c.ps, RenderTypes.entityTranslucentCull(PhoenixFlames.FLAME_BRIGHT), (ps, vc) -> {
			FlameMesh.flat(true);
			PhoenixFlames.feathers(vc, ps, m, mats, null, t, false, lod, 1.0F, a, PhoenixFlames.Style.FULL_FAST);
			FlameMesh.flat(false);
		});
		c.col.submitCustomGeometry(c.ps, RenderTypes.entityTranslucentCull(PhoenixFlames.FLAME_GOLD), (ps, vc) -> {
			FlameMesh.flat(true);
			PhoenixFlames.feathers(vc, ps, m, mats, null, t, true, lod, 1.0F, a, PhoenixFlames.Style.FULL_FAST);
			FlameMesh.flat(false);
		});
		c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.TAIL_RING), (ps, vc) ->
				PhoenixFlames.rings(vc, ps, m, mats, PhoenixFlames.camera(ps), a));
	}

	/** Explosion de la boule de feu : éclair, boule de feu qui gonfle (cœur jaune, bord bleu), gerbes, onde, fumée, braises. */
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
				for (int i = 0; i < 20; i++) {
					double th = r.nextDouble() * Math.PI * 2, ph = Math.acos(2.0 * r.nextDouble() - 1.0), sp = 0.12 + r.nextDouble() * 0.16;
					double dx = Math.sin(ph) * Math.cos(th), dy = Math.abs(Math.cos(ph)) * 0.8 + 0.1, dz = Math.sin(ph) * Math.sin(th);
					level.addParticle(i % 2 == 0 ? ParticleTypes.FLAME : ParticleTypes.SOUL_FIRE_FLAME, pos.x, pos.y, pos.z, dx * sp, dy * sp, dz * sp);
				}
				for (int i = 0; i < 10; i++) {
					level.addParticle(ModParticles.PHOENIX_FEATHER, pos.x, pos.y, pos.z, (r.nextDouble() - 0.5) * 0.5, 0.15 + r.nextDouble() * 0.3, (r.nextDouble() - 0.5) * 0.5);
				}
			}
			// pas de fumée (les flammes du phénix ne brûlent pas) : des flammes bleues et des étincelles dorées qui montent
			if (age > 4 && age < 22 && ((int) age) % 2 == 0) {
				level.addParticle(ParticleTypes.SOUL_FIRE_FLAME, pos.x + r.nextGaussian() * radius * 0.3, pos.y + r.nextDouble() * radius * 0.4,
						pos.z + r.nextGaussian() * radius * 0.3, 0, 0.06 + r.nextDouble() * 0.05, 0);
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
			// 1) éclair blanc et jaune
			if (age < 7.0F) {
				float f = 1.0F - sm(age / 6.0F);
				c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.GLOW), (ps, vc) -> {
					FlameMesh.glow(vc, ps, p, R * 2.8F * (0.6F + 0.4F * sm(age / 2.0F)), FlameMesh.argb(f, 0xFFFFFF), c.camRot, 0.0F);
					FlameMesh.glow(vc, ps, p, R * 3.6F, FlameMesh.argb(0.7F * f, 0xFFD27A), c.camRot, 1.0F);
				});
				c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.GLOW), (ps, vc) ->
						PhoenixFlames.glow(vc, ps, p, R * 4.4F, 0.6F * f, 0x5FC8FF, c.camRot, 2.0F));
			}
			// 2) boule de feu qui gonfle : cœur de feu jaune et orangé, grande enveloppe de flammes bleues
			float k = sm(age / 7.0F);
			float fade = 1.0F - sm((age - 10.0F) / 18.0F);
			if (fade > 0.01F) {
				float br = R * (0.3F + 0.75F * k);
				Vector3f bc = new Vector3f(p).add(0, age * 0.03F, 0);
				c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.GLOW), (ps, vc) ->
						PhoenixFlames.glow(vc, ps, bc, br * 3.8F, 0.6F * fade, 0x5FC8FF, c.camRot, t * 0.02F));
				c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.GLOW), (ps, vc) ->
						FlameMesh.glow(vc, ps, bc, br * 2.2F, FlameMesh.argb(0.6F * fade, 0xFFD27A), c.camRot, -t * 0.02F));
				// cœur bleu du phénix (petit noyau doré au centre) : le feu du phénix, pas un feu orange ordinaire
				c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.CORE), (ps, vc) -> {
					FlameMesh.shell(vc, ps, bc, br * 0.8F, FlameMesh.argb(0.85F * fade, 0xFFFFFF), c.far ? 12 : 20, c.far ? 8 : 14, t * 2.0F, 0.04F, 0.12F);
					FlameMesh.shell(vc, ps, bc, br * 0.95F, FlameMesh.argb(0.4F * fade, 0xFFFFFF), c.far ? 12 : 20, c.far ? 8 : 14, -t * 1.5F, -0.03F, 0.16F);
				});
				c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.CORE), (ps, vc) ->
						FlameMesh.shell(vc, ps, bc, br * 0.38F, FlameMesh.argb(0.9F * fade, 0xFFFFFF), c.far ? 10 : 14, c.far ? 7 : 10, t * 2.4F, 0.05F, 0.12F));
				// grandes flammes bleues tout autour (le bleu du phénix)
				c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.FLAME), (ps, vc) ->
						FlameMesh.corona(vc, ps, bc, br * 0.95F, c.far ? 12 : 28, 1.5F, 0.75F, t * 2.0F, t * 0.04F, FlameMesh.argb(fade, 0xFFFFFF), c.far ? 4 : 6, 71));
				c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.FLAME), (ps, vc) ->
						FlameMesh.corona(vc, ps, bc, br * 0.7F, c.far ? 6 : 12, 0.9F, 0.45F, t * 2.4F, -t * 0.05F, FlameMesh.argb(0.95F * fade, 0xFFFFFF), 4, 29));
			}
			// 3) ondes de choc nettes (style anime) : une au ras du sol, une qui s'ouvre en travers de l'explosion
			if (age < 18.0F) {
				float sk = sm(age / 12.0F), sf = 1.0F - sm((age - 4.0F) / 14.0F);
				c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.SHOCK_CEL), (ps, vc) -> {
					FlameMesh.ring(vc, ps, new Vector3f(p).add(0, -0.3F, 0), up, R * 1.7F * sk, R * (1.7F * sk + 0.45F), FlameMesh.argb(0.9F * sf, 0xFFFFFF), 56, 0.0F, 0.03F, t);
					Vector3f tilt = new Vector3f(0.35F, 1.0F, 0.2F).normalize();
					FlameMesh.ring(vc, ps, p, tilt, R * 1.2F * sk, R * (1.2F * sk + 0.32F), FlameMesh.argb(0.7F * sf, 0xFFFFFF), 48, t * 0.03F, 0.03F, t);
				});
			}
			// 4) l'oiseau de feu se disperse : langues de feu claires qui montent en gerbe (pas de fumée)
			if (age > 3.0F && age < 24.0F) {
				float sf = 1.0F - sm((age - 8.0F) / 16.0F);
				c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.FLAME_BRIGHT), (ps, vc) ->
						PhoenixFlames.burst(vc, ps, new Vector3f(p).add(0, age * 0.04F, 0), R * 0.55F, c.far ? 8 : 16, R * 0.9F * sf, R * 0.3F * sf, t, 0.9F * sf,
								53, up));
			}
			// 5) braises jaunes et orangées projetées
			c.col.submitCustomGeometry(c.ps, FlameMesh.type(FlameMesh.GLOW), (ps, vc) ->
					FlameMesh.embers(vc, ps, p, c.far ? 10 : 24, R * 0.07F, 8.0F, 30.0F, t, 0.14F, 1.0F, c.camRot, 13, false));
		}
	}

	// ------------------------------------------------------------------ explosions / ondes

	static final class Blast extends Fx {
		final Vec3 pos;
		final float radius;
		final boolean ground, big;

		Blast(double born, Vec3 pos, float radius, boolean ground, boolean big) {
			super(born, ground ? 22 : 14);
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
			if (ground) {
				Vector3f g = new Vector3f(p).add(0, 0.08F, 0);
				c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.SHOCK), (ps, vc) ->
						FlameMesh.ring(vc, ps, g, up, r * 0.55F, r * 1.25F, FlameMesh.argb(0.9F * al, 0xFFFFFF), 48, age * 0.03F, 0.1F, age));
				c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.RING), (ps, vc) ->
						FlameMesh.ring(vc, ps, new Vector3f(g).add(0, 0.4F * k, 0), up, r * 0.2F, r * 0.8F, FlameMesh.argb(0.7F * al, 0xFFFFFF), 40, -age * 0.05F, 0.18F, age));
			}
			// gerbe de flammes bleues, et dorées pour le Hoo-in
			int n = c.far ? 8 : big ? 20 : 12;
			c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.FLAME), (ps, vc) ->
					PhoenixFlames.burst(vc, ps, p, 0.2F + r * 0.25F, n, (ground ? 1.6F : 1.0F) * radius * 0.45F * al, 0.5F * al * (ground ? 1.4F : 1.0F),
							age, 0.95F * al, ground ? 91 : 17, up));
			if (ground) {
				c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.FLAME_GOLD), (ps, vc) ->
						PhoenixFlames.burst(vc, ps, p, 0.3F + r * 0.2F, n / 2, radius * 0.5F * al, 0.45F * al, age, 0.85F * al, 47, up));
			}
			c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.CORE), (ps, vc) ->
					FlameMesh.shell(vc, ps, p, r * 0.45F * (1.0F - k), FlameMesh.argb(0.65F * al, 0xFFFFFF), 10, 7, age * 2.0F, 0.05F, 0.12F));
			c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(ground ? PhoenixFlames.GLOW_GOLD : PhoenixFlames.GLOW), (ps, vc) ->
					PhoenixFlames.glow(vc, ps, p, radius * 2.2F * (0.6F + k), 0.7F * al, 0xFFFFFF, c.camRot, age * 0.04F));
		}
	}

	// ------------------------------------------------------------------ Hoo-in : météore bleu

	/** Deux axes perpendiculaires à d (unitaires). */
	static void basis(Vector3f d, Vector3f a, Vector3f b) {
		Vector3f ref = Math.abs(d.y) > 0.9F ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
		new Vector3f(d).cross(ref, a).normalize();
		new Vector3f(d).cross(a, b).normalize();
	}

	/**
	 * Le lanceur du Hoo-in tombe comme un météore bleu : coque de flammes autour du corps, langues de feu et longue traînée
	 * qui filent vers l'arrière, anneau de choc à l'avant, lueur, flammes d'âme et plumes. Suit l'entité (position
	 * interpolée), grossit avec la vitesse, s'éteint quand la chute s'arrête (impact, annulation). En première personne :
	 * seulement les flammes qui fendent l'air devant la caméra (la vue reste dégagée au centre).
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
			// flammes d'âme (bleues) et étincelles semées le long de la chute : elles restent en arrière et dessinent la traînée
			// (pas pour le joueur que suit la caméra : elle les traverserait, énormes et pixelisées)
			if (e == Minecraft.getInstance().getCameraEntity()) return;
			RandomSource r = level.getRandom();
			int n = 1 + (int) (speed * 2.0F);
			for (int i = 0; i < n; i++) {
				double ox = (r.nextDouble() - 0.5) * scale, oy = (r.nextDouble() - 0.5) * scale, oz = (r.nextDouble() - 0.5) * scale;
				level.addParticle(ParticleTypes.SOUL_FIRE_FLAME, pos.x + ox, pos.y + oy, pos.z + oz,
						-dir.x * 0.12 + ox * 0.08, -dir.y * 0.12 + 0.02, -dir.z * 0.12 + oz * 0.08);
			}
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
			basis(d, ax, bx);
			float t = age;
			boolean firstPerson = e == mc.getCameraEntity() && mc.options.getCameraType() == CameraType.FIRST_PERSON;
			if (firstPerson) {
				// devant la caméra : couronne de langues de feu qui fend l'air et file de part et d'autre de la vue
				Vector3f front = new Vector3f(d).mul(2.2F);
				int n = 16;
				c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.FLAME), (ps, vc) -> {
					for (int i = 0; i < n; i++) {
						float h = FlameMesh.hash(i * 31);
						float th = i * Mth.TWO_PI / n + t * 0.07F;
						Vector3f side = new Vector3f(ax).mul(Mth.cos(th)).add(new Vector3f(bx).mul(Mth.sin(th)));
						Vector3f base = new Vector3f(side).mul(1.3F + 0.3F * h).add(front);
						Vector3f dirT = new Vector3f(back).add(new Vector3f(side).mul(0.35F)).normalize();
						FlameMesh.tongue(vc, ps, base, dirT, 2.4F * k * (0.75F + 0.5F * h), 0.45F, t * 3.0F, i * 0.9F, 0.2F,
								FlameMesh.argb(0.5F * a, 0x9CEEFF), 4);
					}
				});
				c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.SHOCK_CEL), (ps, vc) ->
						FlameMesh.ring(vc, ps, front, d, 1.2F, 1.8F, FlameMesh.argb(0.3F * a, 0xFFFFFF), 40, t * 0.12F, 0.05F, t));
				return;
			}
			Vector3f p = c.rel(center(e, c.partial));
			float r = 1.05F * scale * k;
			// la traînée et les langues s'arrêtent avant la caméra (vue de dos : on ne la traverse jamais)
			float along = -p.dot(back);
			float perp = new Vector3f(p).add(new Vector3f(back).mul(along)).length();
			boolean behind = along > 0.0F && perp < 2.5F + r;
			float reach = behind ? Math.max(1.0F, along - 3.0F) : 99.0F;
			// longue traînée bleue (presque effacée quand on la voit par le bout, de tout près : elle ne ferait qu'un voile)
			float trailLen = Math.min(9.0F * scale * k, reach);
			float trailA = behind ? Mth.clamp((perp - 0.8F) / (2.0F + r), 0.0F, 1.0F) : 1.0F;
			c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.TRAIL), (ps, vc) ->
					FlameMesh.trail(vc, ps, p, back, trailLen, 1.4F * r, t, FlameMesh.argb(0.75F * a * trailA, 0xFFFFFF), c.far ? 6 : 12, entity * 1.3F));
			// langues de feu arrachées par la vitesse : elles partent du bord de la coque et filent vers l'arrière
			int n = c.far ? 8 : 16;
			c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.FLAME), (ps, vc) -> {
				for (int i = 0; i < n; i++) {
					float h1 = FlameMesh.hash(i * 31 + 7), h2 = FlameMesh.hash(i * 57 + 3), h3 = FlameMesh.hash(i * 89 + 11);
					float th = i * 2.39996F + t * 0.1F;
					Vector3f side = new Vector3f(ax).mul(Mth.cos(th)).add(new Vector3f(bx).mul(Mth.sin(th)));
					Vector3f base = new Vector3f(side).mul((0.3F + 0.5F * h1) * r).add(new Vector3f(d).mul((h2 - 0.3F) * 0.5F * r)).add(p);
					Vector3f dirT = new Vector3f(back).add(new Vector3f(side).mul(0.12F)).normalize();
					float len = Math.min((1.8F + 2.0F * h3) * scale * k, reach);
					FlameMesh.tongue(vc, ps, base, dirT, len, 0.55F * r * (0.7F + 0.5F * h2), t * 3.0F, i * 1.7F, 0.22F,
							FlameMesh.argb(0.9F * a, 0x9CEEFF), c.far ? 3 : 5);
				}
			});
			// coque de flammes bleues autour du corps (translucide : le phénix reste visible dedans)
			c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.CORE), (ps, vc) ->
					FlameMesh.shell(vc, ps, p, r, FlameMesh.argb(0.32F * a, 0x6FD2FF), c.far ? 10 : 16, c.far ? 7 : 11, t * 2.0F, 0.08F, 0.16F));
			// anneau de choc à l'avant : l'air fendu par la chute
			Vector3f front = new Vector3f(d).mul(0.6F * r).add(p);
			c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.SHOCK_CEL), (ps, vc) ->
					FlameMesh.ring(vc, ps, front, d, 0.7F * r, 1.4F * r, FlameMesh.argb(0.75F * a, 0xFFFFFF), 36, t * 0.12F, 0.06F, t));
			// lueurs : halo bleu, point chaud à l'avant
			c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.GLOW), (ps, vc) -> {
				PhoenixFlames.glow(vc, ps, p, 3.4F * r, 0.45F * a, 0x4FB8FF, c.camRot, t * 0.05F);
				PhoenixFlames.glow(vc, ps, front, 1.5F * r, 0.7F * a, 0xBFF4FF, c.camRot, -t * 0.08F);
			});
		}
	}

	/** Impact du météore (en plus de Blast) : grande onde au ras du sol, colonne de flammes bleues qui jaillit, lueur. */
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
				int n = 28;
				for (int i = 0; i < n; i++) {
					double a = i * Math.PI * 2 / n, sp = 0.15 + r.nextDouble() * 0.15;     // restent près du cratère
					level.addParticle(ParticleTypes.SOUL_FIRE_FLAME, pos.x, pos.y + 0.15, pos.z, Math.cos(a) * sp, 0.03 + r.nextDouble() * 0.05, Math.sin(a) * sp);
				}
				for (int i = 0; i < 12; i++) {
					level.addParticle(ModParticles.PHOENIX_FEATHER, pos.x, pos.y + 0.4, pos.z, (r.nextDouble() - 0.5) * 0.5, 0.25 + r.nextDouble() * 0.3, (r.nextDouble() - 0.5) * 0.5);
				}
			}
			if (age < 12.0F && ((int) age) % 2 == 0) {
				for (int i = 0; i < 5; i++) {
					double a = r.nextDouble() * Math.PI * 2, rr = radius * 0.6 * Math.sqrt(r.nextDouble());
					level.addParticle(ParticleTypes.SOUL_FIRE_FLAME, pos.x + Math.cos(a) * rr, pos.y + 0.1, pos.z + Math.sin(a) * rr, 0, 0.08 + r.nextDouble() * 0.06, 0);
				}
			}
		}

		@Override
		void render(Ctx c, float age, double now) {
			float k = Math.min(1.0F, age / 28.0F);
			float al = 1.0F - sm(k);
			Vector3f g = c.rel(pos).add(0, 0.06F, 0);
			Vector3f up = new Vector3f(0, 1, 0);
			// onde de choc qui file au ras du sol, bien au-delà de la zone de dégâts
			float big = radius * (0.3F + 1.9F * sm(Math.min(1.0F, k * 1.8F)));
			c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.SHOCK_CEL), (ps, vc) ->
					FlameMesh.ring(vc, ps, g, up, big * 0.78F, big, FlameMesh.argb(0.95F * al, 0xFFFFFF), 64, age * 0.02F, 0.03F, age));
			// empreinte de serre (comme dans l'anime) : trois griffes vers l'avant et l'ergot, gravées en feu sur le sol, qui
			// se tracent d'un coup puis s'éteignent lentement
			float imprint = 1.0F - sm((age - 14.0F) / 14.0F);
			if (imprint > 0.01F) {
				float draw = sm(age / 2.5F);
				Vector3f fwd = new Vector3f(Mth.sin(-yaw * Mth.DEG_TO_RAD), 0, Mth.cos(-yaw * Mth.DEG_TO_RAD));
				Vector3f ground = new Vector3f(g).add(0, 0.02F, 0);
				float L = radius * 0.95F;
				c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.CLAW), (ps, vc) -> {
					for (int i = -1; i <= 1; i++) {
						float ang = i * 0.42F;
						Vector3f dir = new Vector3f(fwd).rotateY(ang);
						Vector3f a = new Vector3f(dir).mul(0.25F * L).add(ground), b = new Vector3f(dir).mul(L * (i == 0 ? 1.15F : 1.0F)).add(ground);
						Vector3f side = new Vector3f(dir).cross(up).normalize();
						PhoenixFlames.stroke(vc, ps, a, b, side, 0.12F * L * i, up, 0.32F * L, draw, FlameMesh.argb(0.95F * imprint, 0xFFFFFF));
					}
					Vector3f a = new Vector3f(fwd).mul(-0.2F * L).add(ground), b = new Vector3f(fwd).mul(-0.75F * L).add(ground);
					PhoenixFlames.stroke(vc, ps, a, b, new Vector3f(fwd).cross(up).normalize(), 0, up, 0.26F * L, draw, FlameMesh.argb(0.9F * imprint, 0xFFFFFF));
				});
			}
			// colonne de flammes qui jaillit du cratère puis retombe
			float col = 1.0F - sm(k * 1.6F);
			if (col > 0.01F) {
				float rise = 0.4F + 0.6F * sm(k * 5.0F);
				int n = c.far ? 6 : 14;
				c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.FLAME), (ps, vc) -> {
					for (int i = 0; i < n; i++) {
						float h1 = FlameMesh.hash(i * 37 + 1), h2 = FlameMesh.hash(i * 61 + 9);
						float th = i * 2.39996F;
						float rr = radius * 0.35F * h1;
						Vector3f base = new Vector3f(Mth.cos(th) * rr, 0.0F, Mth.sin(th) * rr).add(g);
						Vector3f dirT = new Vector3f(Mth.cos(th) * 0.18F, 1.0F, Mth.sin(th) * 0.18F).normalize();
						FlameMesh.tongue(vc, ps, base, dirT, radius * (1.2F + 1.0F * h2) * rise * col, 0.5F + 0.3F * h1, age * 3.0F, i * 1.3F, 0.25F,
								FlameMesh.argb(0.9F * col, 0x9CEEFF), 5);
					}
				});
				c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.FLAME_GOLD), (ps, vc) -> {
					for (int i = 0; i < n / 3; i++) {
						float h1 = FlameMesh.hash(i * 53 + 4);
						float th = i * 2.0F + 0.7F;
						Vector3f base = new Vector3f(Mth.cos(th) * 0.3F, 0.0F, Mth.sin(th) * 0.3F).add(g);
						FlameMesh.tongue(vc, ps, base, up, radius * (0.8F + 0.5F * h1) * rise * col, 0.45F, age * 3.2F, i * 2.1F + 3.0F, 0.2F,
								FlameMesh.argb(0.85F * col, 0xFFFFFF), 4);
					}
				});
			}
			c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.GLOW), (ps, vc) ->
					PhoenixFlames.glow(vc, ps, new Vector3f(g).add(0, 0.5F, 0), radius * 3.0F * (0.7F + 0.5F * k), 0.6F * al, 0xFFFFFF, c.camRot, age * 0.03F));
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
			float h1 = FlameMesh.hash(seed + i * 13), h2 = FlameMesh.hash(seed + i * 29 + 5), h3 = FlameMesh.hash(seed + i * 47 + 11);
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
			BbModel m = PhoenixModels.feathers();
			int[] bones = {m.index.getOrDefault("feather_a", 0), m.index.getOrDefault("feather_b", 0), m.index.getOrDefault("feather_c", 0)};
			int n = c.far ? count / 2 : count;
			List<Matrix4f> mats = new ArrayList<>(n);
			List<Integer> kinds = new ArrayList<>(n);
			List<Vector3f> tails = new ArrayList<>(n);
			List<Vector3f> dirs = new ArrayList<>(n);
			float fsc = full ? 1.6F : 1.25F;
			for (int i = 0; i < n; i++) {
				Vec3[] f = feather(i, age);
				float u = (float) f[2].x;
				if (f[2].y < 0 || u >= 1.0F) continue;
				Vector3f p = c.rel(f[0]);
				float spin = age * 0.6F + i;
				Matrix4f mm = orient(p, f[1], fsc, 0).rotateZ(spin * 0.4F);
				mats.add(mm);
				kinds.add(bones[i % 3]);
				tails.add(p);
				dirs.add(new Vector3f((float) -f[1].x, (float) -f[1].y, (float) -f[1].z).normalize());
			}
			if (!mats.isEmpty()) {
				// plumes de Marco (cyan pâle cernées, flamme dorée) : texture de la forme hybride, lumineuses des deux côtés
				c.col.submitCustomGeometry(c.ps, RenderTypes.entityCutoutCull(PhoenixModels.HYBRID_ATLAS), (ps, vc) -> {
					for (int i = 0; i < mats.size(); i++) m.emitBoneFlat(vc, ps, kinds.get(i), mats.get(i), 0xFFFFFFFF);
				});
				c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.FLAME_BRIGHT), (ps, vc) -> {
					for (int i = 0; i < tails.size(); i++) {
						FlameMesh.tongue(vc, ps, tails.get(i), dirs.get(i), 0.75F * fsc, 0.22F * fsc, age * 3.0F, i * 0.71F, 0.2F,
								FlameMesh.argb(0.85F, 0xFFFFFF), c.far ? 2 : 3);
					}
				});
			}
			// impact : anneaux et gerbes au sol à l'arrivée des vagues
			float k = (age - travel) / 22.0F;
			if (k > 0.0F && k < 1.0F) {
				float al = 1.0F - k;
				Vector3f g = c.rel(target).add(0, 0.1F, 0);
				Vector3f up = new Vector3f(0, 1, 0);
				float r = radius * (0.6F + 0.5F * sm(k));
				c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.SHOCK_CEL), (ps, vc) ->
						FlameMesh.ring(vc, ps, g, up, r * 0.62F, r * 1.1F, FlameMesh.argb(0.9F * al, 0xFFFFFF), 48, age * 0.04F, 0.05F, age));
				c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.FLAME), (ps, vc) ->
						PhoenixFlames.burst(vc, ps, g, radius * 0.5F, c.far ? 8 : 18, 1.2F * al, 0.45F * al, age, 0.9F * al, 63, up));
				c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.GLOW), (ps, vc) ->
						PhoenixFlames.glow(vc, ps, g, radius * 2.0F, 0.5F * al, 0xFFFFFF, c.camRot, age * 0.03F));
			}
		}
	}

	// ------------------------------------------------------------------ Ongle (griffe de grue)

	/**
	 * Ruée d'Ongle : la serre tendue du lanceur brûle (lueur, langues de feu vers l'arrière) et trace trois sillages
	 * parallèles cyan et dorés (les trois griffes) tant que dure la ruée.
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
			if (endAt < 0 && age > 2 && (s == null || s.anim() != PhoenixAnim.ANIM_ONGLE || speed < 0.25F && age > 5)) endAt = now;
			if (endAt >= 0 && now - endAt > 6) {
				dead = true;
				return;
			}
			if (endAt >= 0 || e == Minecraft.getInstance().getCameraEntity()) return;
			RandomSource r = level.getRandom();
			level.addParticle(ModParticles.PHOENIX_SPARK, pos.x, pos.y, pos.z, (r.nextDouble() - 0.5) * 0.15, 0.04, (r.nextDouble() - 0.5) * 0.15);
			level.addParticle(ParticleTypes.SOUL_FIRE_FLAME, pos.x, pos.y, pos.z, -dir.x * 0.1, 0.02, -dir.z * 0.1);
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
			float t = age;
			if (!firstPerson) {
				// trois sillages de griffes (cyan, cœur doré au milieu)
				c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.TRAIL), (ps, vc) -> {
					for (int i = -1; i <= 1; i += 2) {
						Vector3f h = new Vector3f(side).mul(i * 0.22F * size).add(p);
						FlameMesh.trail(vc, ps, h, back, len, 0.32F * size, t, FlameMesh.argb(0.8F * a, 0xFFFFFF), c.far ? 5 : 9, i * 2.1F);
					}
				});
				c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.TRAIL_GOLD), (ps, vc) ->
						FlameMesh.trail(vc, ps, p, back, len * 1.1F, 0.3F * size, t * 1.2F, FlameMesh.argb(0.85F * a, 0xFFFFFF), c.far ? 5 : 9, 0.7F));
			}
			// la serre brûle : langues de feu qui filent vers l'arrière, lueur
			c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.FLAME_BRIGHT), (ps, vc) -> {
				for (int i = 0; i < 6; i++) {
					float h = FlameMesh.hash(i * 37 + 5);
					Vector3f off = new Vector3f(side).mul((h - 0.5F) * 0.5F * size).add(0, (FlameMesh.hash(i * 17) - 0.5F) * 0.4F * size, 0);
					FlameMesh.tongue(vc, ps, new Vector3f(p).add(off), back, (0.9F + 0.8F * h) * size, 0.28F * size, t * 3.0F, i * 1.3F, 0.22F,
							FlameMesh.argb(0.9F * a, 0xFFFFFF), 4);
				}
			});
			c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.GLOW), (ps, vc) ->
					PhoenixFlames.glow(vc, ps, p, 1.4F * size, 0.6F * a, 0xFFFFFF, c.camRot, t * 0.05F));
		}
	}

	/**
	 * Lacération d'Ongle : trois griffures de flamme (cœur blanc, corps cyan, liseré doré) qui se tracent l'une après l'autre
	 * en travers de la cible, onde de choc nette dans le sens de la ruée, éclair, gerbe de flammes et d'étincelles.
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
			float ring = age / 12.0F;
			if (ring < 1.0F) {
				float al = 1.0F - sm(ring);
				float rr = (0.5F + 2.4F * sm(ring)) * size;
				c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.SHOCK_CEL), (ps, vc) ->
						FlameMesh.ring(vc, ps, p, d, rr * 0.72F, rr, FlameMesh.argb(0.95F * al, 0xFFFFFF), 40, age * 0.05F, 0.04F, age));
				c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.FLAME_BRIGHT), (ps, vc) ->
						PhoenixFlames.burst(vc, ps, p, 0.35F * size, hit ? 14 : 8, 0.9F * size * al, 0.32F * size * al, age, 0.9F * al, 71, new Vector3f(0, 1, 0)));
				c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.GLOW), (ps, vc) ->
						PhoenixFlames.glow(vc, ps, p, 2.6F * size * (0.6F + 0.6F * ring), 0.7F * al, 0xFFFFFF, c.camRot, age * 0.03F));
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
			float w = full ? 0.6F : 0.32F;
			c.col.submitCustomGeometry(c.ps, PhoenixFlames.type(PhoenixFlames.TRAIL), (ps, vc) -> {
				for (int i = 0; i < line.size() - 1; i++) {
					Vector3f a = line.get(i), b = line.get(i + 1);
					float k0 = 1.0F - i / (float) line.size(), k1 = 1.0F - (i + 1) / (float) line.size();
					Vector3f d = new Vector3f(b).sub(a);
					Vector3f side = new Vector3f(d).cross(new Vector3f(a).normalize()).normalize();
					if (!Float.isFinite(side.x)) continue;
					int c0 = FlameMesh.argb(0.28F * k0, 0xFFFFFF), c1 = FlameMesh.argb(0.28F * k1, 0xFFFFFF);
					float u0 = i / 6.0F + now * 0.1F, u1 = (i + 1) / 6.0F + now * 0.1F;
					minepiece.noah.client.gura.GuraMesh.v(vc, ps, a.x - side.x * w * k0, a.y - side.y * w * k0, a.z - side.z * w * k0, c0, u0, 0, 0, 1, 0, 0xF000F0);
					minepiece.noah.client.gura.GuraMesh.v(vc, ps, b.x - side.x * w * k1, b.y - side.y * w * k1, b.z - side.z * w * k1, c1, u1, 0, 0, 1, 0, 0xF000F0);
					minepiece.noah.client.gura.GuraMesh.v(vc, ps, b.x + side.x * w * k1, b.y + side.y * w * k1, b.z + side.z * w * k1, c1, u1, 1, 0, 1, 0, 0xF000F0);
					minepiece.noah.client.gura.GuraMesh.v(vc, ps, a.x + side.x * w * k0, a.y + side.y * w * k0, a.z + side.z * w * k0, c0, u0, 1, 0, 1, 0, 0xF000F0);
				}
			});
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
