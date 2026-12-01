package minepiece.noah.client.doku;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.ability.doku.DokuAbilities;
import minepiece.noah.ability.doku.DokuFxPayload;
import minepiece.noah.client.WadoShake;
import minepiece.noah.client.doku.DokuMesh.Frame;
import minepiece.noah.client.doku.DokuMesh.Pal;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Doku Doku no Mi, côté client : tout le poison dessiné par le mod. Boules de poison qui tremblent et dégoulinent, jets et
 * nuages de gaz, flaques qui bouillonnent, têtes d'hydre en 3D (crâne, cornes, mâchoire qui s'ouvre, crocs, yeux qui
 * luisent, long cou qui ondule), Venom Demon (démon de venin géant qui respire, bras griffus, gueule pleine de crocs,
 * cornes), gouttes, bulles et fumées. Violet et vert ; rouge pendant le Venom Demon.
 */
public final class DokuFx {
	static final int MAX_SPRITES = 6000;
	static final Random RND = new Random();

	/** État d'un joueur au Doku : têtes d'hydre, Venom Demon, pose. */
	static final class State {
		int heads;
		final long[] headBorn = new long[3];
		final boolean[] launched = new boolean[3];
		boolean headsDemon;
		long demonStart = Long.MIN_VALUE, demonUntil = Long.MIN_VALUE, demonEnd = Long.MIN_VALUE;
		int pose;
		long poseStart;
		int poseLen;
	}

	static final Map<Integer, State> STATES = new HashMap<>();

	/** Effet suivi dans le temps. */
	abstract static class Fx {
		final long born;
		final int life;
		final int owner;
		boolean dead;

		Fx(long born, int life, int owner) {
			this.born = born;
			this.life = life;
			this.owner = owner;
		}

		void tick(ClientLevel level, int age) {}

		/** Surfaces de poison (passe goo). */
		void goo(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, float age, float partial) {}

		/** Lueurs (passe glow). */
		void glow(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, float age, float partial) {}
	}

	static final List<Fx> EFFECTS = new ArrayList<>();

	static final int S_SMOKE = 0, S_GLOW = 1, S_DROP = 2, S_BUBBLE = 3;

	static final class Spr {
		double x, y, z, px, py, pz, vx, vy, vz;
		float s0, s1, roll, rollV, drag = 0.94F, grav, alpha = 1.0F;
		int c0, c1, life, age, kind;
	}

	static final List<Spr> SPRITES = new ArrayList<>();

	private DokuFx() {}

	public static void clear() {
		EFFECTS.clear();
		STATES.clear();
		SPRITES.clear();
	}

	static boolean hasDoku(Entity e) {
		return e instanceof Player p && p.getAttached(ModAttachments.FRUIT) == DevilFruit.DOKU_DOKU_NO_MI && !p.isSpectator();
	}

	static State state(int id) {
		return STATES.computeIfAbsent(id, k -> new State());
	}

	/** Venom Demon actif (côté client) pour ce joueur : W / X / C en rouge sur le HUD. */
	public static boolean demon(Player p) {
		State s = STATES.get(p.getId());
		return s != null && p.level().getGameTime() < s.demonUntil;
	}

	/** Secondes restantes du Venom Demon (0 : inactif). */
	public static int demonSeconds(Player p) {
		State s = STATES.get(p.getId());
		if (s == null) {
			return 0;
		}
		long left = s.demonUntil - p.level().getGameTime();
		return left <= 0 ? 0 : (int) ((left + 19) / 20);
	}

	/** Pose en cours (DokuAbilities.POSE_*) et son avancement en ticks ; null : aucune. */
	static float[] pose(int id, float partial) {
		State s = STATES.get(id);
		ClientLevel level = Minecraft.getInstance().level;
		if (s == null || level == null) {
			return null;
		}
		float t = level.getGameTime() - s.poseStart + partial;
		boolean demon = level.getGameTime() < s.demonUntil;
		if (s.pose != DokuAbilities.POSE_NONE && t >= 0 && t <= s.poseLen + 5) {
			return new float[] {s.pose, t, s.poseLen, demon ? 1 : 0};
		}
		return demon ? new float[] {-1, t, 0, 1} : null;
	}

	// ================================================================== réception

	public static void receive(DokuFxPayload p) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return;
		}
		long now = level.getGameTime();
		Vec3 a = new Vec3(p.x(), p.y(), p.z()), b = new Vec3(p.x2(), p.y2(), p.z2());
		boolean demon = p.b() > 0.5F;
		Pal pal = DokuMesh.pal(demon);
		switch (p.kind()) {
			case DokuFxPayload.BALL -> EFFECTS.add(new Ball(now, p.owner(), (int) p.c(), a, b, p.a(), pal));
			case DokuFxPayload.SPLASH -> {
				int id = (int) p.c();
				if (id >= 0) {
					for (Fx fx : EFFECTS) {
						if (fx instanceof Ball ball && ball.id == id) {
							ball.dead = true;
						}
					}
				}
				splash(now, p.owner(), a, p.a(), pal);
			}
			case DokuFxPayload.PUDDLE -> EFFECTS.add(new Puddle(now, p.ticks(), p.owner(), a, p.a(), pal, 0.05F));
			case DokuFxPayload.BREATH -> EFFECTS.add(new Breath(now, p.ticks(), p.owner(), b, p.a(), pal));
			case DokuFxPayload.CLOUD -> {
				EFFECTS.add(new Cloud(now, p.ticks(), p.owner(), a, p.a(), (int) p.c(), pal));
				EFFECTS.add(new Puddle(now + (int) p.c() / 2, p.ticks() - (int) p.c() / 2, p.owner(), a, p.a() * 0.7F, pal, 0.02F));
			}
			case DokuFxPayload.HYDRA_GROW -> {
				State s = state(p.owner());
				int n = Mth.clamp((int) p.a(), 0, 3);
				if (n == 0) {
					s.heads = 0;
					java.util.Arrays.fill(s.launched, false);
				} else {
					for (int i = s.heads; i < n; i++) {
						s.headBorn[i] = now;
						s.launched[i] = false;
					}
					s.heads = n;
					s.headsDemon = demon;
					Entity e = level.getEntity(p.owner());
					if (e instanceof Player pl) {
						Vec3 back = pl.position().add(0, 1.4, 0);
						burst(back, S_DROP, 14, 0.12F, 0.08F, pal.mid(), pal.dark(), 22, 0.18F, 0.035F);
						burst(back, S_SMOKE, 6, 0.4F, 1.1F, pal.smokeA(), pal.dark(), 30, 0.05F, -0.004F);
					}
				}
			}
			case DokuFxPayload.HYDRA_STRIKE -> {
				State s = state(p.owner());
				int i = Mth.clamp((int) p.c(), 0, 2);
				Entity e = level.getEntity(p.owner());
				Vec3 from = a;
				if (e instanceof Player pl) {
					Hydra.Head h = Hydra.rest(pl, s, i, now, 0, (float) (now % 100000));
					if (h != null) {
						from = h.pos;
					}
				}
				s.launched[i] = true;
				EFFECTS.add(new Strike(now, p.ticks(), p.owner(), p.target(), i, from, b, p.a(), pal));
			}
			case DokuFxPayload.DEMON -> {
				State s = state(p.owner());
				if (p.ticks() <= 0) {
					if (now < s.demonUntil) {
						s.demonEnd = now;
					}
					s.demonUntil = now;
				} else {
					if (p.a() > 0.5F || now >= s.demonUntil) {
						s.demonStart = p.a() > 0.5F ? now : now - 60;
						s.demonEnd = Long.MIN_VALUE;
						if (p.a() > 0.5F) {
							Vec3 c = a.add(0, 1.0, 0);
							burst(c, S_DROP, 70, 0.11F, 0.08F, DokuMesh.DEMON.mid(), DokuMesh.DEMON.dark(), 30, 0.55F, 0.04F);
							burst(c, S_SMOKE, 24, 0.6F, 2.2F, DokuMesh.DEMON.smokeA(), DokuMesh.DEMON.dark(), 50, 0.12F, -0.006F);
							burst(c, S_GLOW, 12, 0.6F, 0.1F, DokuMesh.DEMON.glow(), DokuMesh.DEMON.rim(), 14, 0.3F, 0.0F);
							shake(a, 1.5F);
						}
					}
					s.demonUntil = now + p.ticks();
				}
			}
			case DokuFxPayload.POSE -> {
				State s = state(p.owner());
				s.pose = (int) p.a();
				s.poseStart = now;
				s.poseLen = p.ticks();
			}
			default -> {}
		}
	}

	static void shake(Vec3 at, float size) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		double d = mc.player.position().distanceTo(at);
		float k = (float) Math.max(0, 1.0 - d / (8.0 + size * 5.0));
		if (k > 0) {
			WadoShake.start((int) (4 + size * 2.0F), Math.max(1, Math.round((0.6F + size * 0.5F) * k)));
		}
	}

	// ================================================================== particules

	static Spr spr(double x, double y, double z, int kind, float s0, float s1, int c0, int c1, int life) {
		Spr s = new Spr();
		s.x = s.px = x;
		s.y = s.py = y;
		s.z = s.pz = z;
		s.kind = kind;
		s.s0 = s0;
		s.s1 = s1;
		s.c0 = c0;
		s.c1 = c1;
		s.life = Math.max(2, life);
		s.roll = RND.nextFloat() * 6.28F;
		s.rollV = (RND.nextFloat() - 0.5F) * 0.06F;
		if (kind == S_DROP) {
			s.drag = 0.98F;
		}
		if (SPRITES.size() < MAX_SPRITES) {
			SPRITES.add(s);
		}
		return s;
	}

	/** Gerbe de n particules en at : taille s0 -> s1, couleur c0 -> c1, vitesse aléatoire speed, gravité grav. */
	static void burst(Vec3 at, int kind, int n, float s0, float s1, int c0, int c1, int life, float speed, float grav) {
		for (int i = 0; i < n; i++) {
			Spr s = spr(at.x, at.y, at.z, kind, s0 * (0.7F + RND.nextFloat() * 0.6F), s1 * (0.7F + RND.nextFloat() * 0.6F), c0, c1,
					(int) (life * (0.7F + RND.nextFloat() * 0.6F)));
			if (speed > 0) {
				double th = RND.nextDouble() * Math.PI * 2, u = RND.nextDouble() * 2 - 1;
				double r = Math.sqrt(1 - u * u), sp = speed * (0.35 + RND.nextDouble() * 0.65);
				s.vx = r * Math.cos(th) * sp;
				s.vy = Math.abs(u) * sp * 0.9 + speed * 0.2;
				s.vz = r * Math.sin(th) * sp;
			}
			s.grav = grav;
		}
	}

	/** Goutte de poison qui tombe. */
	static Spr drop(Vec3 at, Pal pal, float size, double vx, double vy, double vz) {
		Spr s = spr(at.x, at.y, at.z, S_DROP, size, size * 0.8F, DokuMesh.mix(pal.mid(), pal.light(), 0.15F), pal.dark(), 30 + RND.nextInt(20));
		s.vx = vx;
		s.vy = vy;
		s.vz = vz;
		s.grav = 0.035F;
		return s;
	}

	/** Volute de fumée toxique (violette ou verte au hasard) qui monte doucement. */
	static Spr fume(Vec3 at, Pal pal, float s0, float s1, int life, double rise) {
		boolean green = RND.nextFloat() < 0.35F;
		Spr s = spr(at.x, at.y, at.z, S_SMOKE, s0, s1, green ? pal.smokeB() : pal.smokeA(), pal.dark(), life);
		s.vy = rise;
		s.vx = (RND.nextDouble() - 0.5) * 0.02;
		s.vz = (RND.nextDouble() - 0.5) * 0.02;
		s.drag = 0.96F;
		s.alpha = 0.55F;
		return s;
	}

	static void splash(long now, int owner, Vec3 at, float size, Pal pal) {
		float s = Math.max(0.3F, size);
		burst(at, S_DROP, (int) (34 * s), 0.13F * s, 0.09F * s, DokuMesh.mix(pal.mid(), pal.light(), 0.15F), pal.dark(), 26, 0.42F * (0.6F + s * 0.4F), 0.04F);
		burst(at, S_SMOKE, (int) (12 * s), 0.5F * s, 1.6F * s, pal.smokeA(), pal.dark(), 40, 0.12F, -0.004F);
		burst(at, S_SMOKE, (int) (6 * s), 0.4F * s, 1.3F * s, pal.smokeB(), pal.dark(), 34, 0.1F, -0.004F);
		burst(at, S_GLOW, (int) (5 * s), 1.4F * s, 0.2F, pal.glow(), pal.rim(), 8, 0.0F, 0.0F);
		if (s >= 0.6F) {
			EFFECTS.add(new Crown(now, 11, owner, at, s, pal));
			shake(at, s * 0.8F);
		}
	}

	// ================================================================== logique

	public static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		long now = level.getGameTime();
		float time = (float) (now % 100000);
		for (Player p : level.players()) {
			if (!hasDoku(p)) {
				continue;
			}
			State s = STATES.get(p.getId());
			if (s == null) {
				continue;
			}
			// têtes d'hydre au repos : elles bavent du poison
			for (int i = 0; i < s.heads; i++) {
				if (s.launched[i] || RND.nextFloat() > 0.45F) {
					continue;
				}
				Hydra.Head h = Hydra.rest(p, s, i, now, 0, time);
				if (h != null) {
					Pal pal = DokuMesh.pal(s.headsDemon);
					Vec3 chin = h.pos.add(h.fwd.scale(0.9 * h.scale)).add(0, -0.25 * h.scale, 0);
					drop(chin, pal, 0.07F + RND.nextFloat() * 0.05F, 0, -0.02, 0);
					if (RND.nextFloat() < 0.3F) {
						fume(h.pos.add(0, 0.3, 0), pal, 0.25F, 0.8F, 26, 0.02);
					}
				}
			}
			Demon.tick(p, s, now, time);
		}
		Iterator<Fx> it = EFFECTS.iterator();
		while (it.hasNext()) {
			Fx fx = it.next();
			int age = (int) (now - fx.born);
			if (fx.dead || age > fx.life) {
				it.remove();
				continue;
			}
			if (age >= 0) {
				fx.tick(level, age);
			}
		}
		Iterator<Spr> sp = SPRITES.iterator();
		BlockPos.MutableBlockPos bp = new BlockPos.MutableBlockPos();
		List<Spr> popped = new ArrayList<>();
		while (sp.hasNext()) {
			Spr s = sp.next();
			s.px = s.x;
			s.py = s.y;
			s.pz = s.z;
			s.x += s.vx;
			s.y += s.vy;
			s.z += s.vz;
			s.vx *= s.drag;
			s.vy = s.vy * s.drag - s.grav;
			s.vz *= s.drag;
			s.roll += s.rollV;
			s.age++;
			if (s.kind == S_DROP && s.vy < 0) {
				bp.set(s.x, s.y, s.z);
				if (!level.getBlockState(bp).getCollisionShape(level, bp).isEmpty()) {
					s.age = s.life + 1;   // la goutte touche le sol
				}
			}
			if (s.age > s.life) {
				if (s.kind == S_BUBBLE) {
					popped.add(s);
				}
				sp.remove();
			}
		}
		// les bulles éclatent : gouttelettes et petite fumée (ajoutées après le parcours de la liste)
		for (Spr s : popped) {
			for (int k = 0; k < 3; k++) {
				Spr d = spr(s.x, s.y, s.z, S_DROP, s.s1 * 0.25F, s.s1 * 0.2F, s.c0, s.c1, 10);
				d.vx = (RND.nextDouble() - 0.5) * 0.08;
				d.vy = 0.06 + RND.nextDouble() * 0.05;
				d.vz = (RND.nextDouble() - 0.5) * 0.08;
				d.grav = 0.02F;
			}
			Spr f = spr(s.x, s.y, s.z, S_SMOKE, s.s1 * 0.8F, s.s1 * 2.2F, s.c0, s.c1, 22);
			f.vy = 0.025;
			f.alpha = 0.4F;
		}
	}

	static float smooth(float x) {
		x = Mth.clamp(x, 0, 1);
		return x * x * (3 - 2 * x);
	}

	static float easeOutBack(float x) {
		x = Mth.clamp(x, 0, 1);
		float c1 = 1.70158F, c3 = c1 + 1;
		return 1 + c3 * (x - 1) * (x - 1) * (x - 1) + c1 * (x - 1) * (x - 1);
	}

	static Vector3f rel(Vec3 w, Vec3 cam) {
		return new Vector3f((float) (w.x - cam.x), (float) (w.y - cam.y), (float) (w.z - cam.z));
	}

	static Vector3f rel(Vector3f v) {
		return new Vector3f(v);
	}

	// ================================================================== rendu

	public static void render(LevelRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		var ls = ctx.levelState();
		float partial = ls.worldPartialTicks;
		Vec3 cam = ls.cameraRenderState.pos;
		PoseStack ps = ctx.poseStack();
		SubmitNodeCollector col = ctx.submitNodeCollector();
		double now = ls.gameTime + partial;
		float time = (float) (now % 100000.0);
		List<Hydra.Head> heads = new ArrayList<>();
		List<Demon.Draw> demons = new ArrayList<>();
		for (Player p : level.players()) {
			if (!hasDoku(p) || p.isInvisible()) {
				continue;
			}
			State s = STATES.get(p.getId());
			if (s == null) {
				continue;
			}
			for (int i = 0; i < s.heads; i++) {
				if (!s.launched[i]) {
					Hydra.Head h = Hydra.rest(p, s, i, ls.gameTime, partial, time);
					if (h != null) {
						heads.add(h);
					}
				}
			}
			Demon.Draw d = Demon.draw(p, s, now, partial, time, level);
			if (d != null) {
				demons.add(d);
			}
		}
		List<Fx> fxs = new ArrayList<>();
		for (Fx fx : EFFECTS) {
			float age = (float) (now - fx.born);
			if (!fx.dead && age >= 0 && age <= fx.life) {
				fxs.add(fx);
			}
		}
		if (!heads.isEmpty() || !demons.isEmpty() || !fxs.isEmpty()) {
			col.submitCustomGeometry(ps, DokuMesh.goo(), (pose, vc) -> {
				for (Hydra.Head h : heads) {
					Hydra.drawRest(vc, pose, cam, h, time);
				}
				for (Demon.Draw d : demons) {
					Demon.goo(vc, pose, cam, d);
				}
				for (Fx fx : fxs) {
					fx.goo(vc, pose, cam, (float) (now - fx.born), partial);
				}
			});
			col.submitCustomGeometry(ps, DokuMesh.soft(DokuMesh.GLOW), (pose, vc) -> {
				for (Hydra.Head h : heads) {
					Hydra.eyes(vc, pose, cam, h);
				}
				for (Demon.Draw d : demons) {
					Demon.glow(vc, pose, cam, d);
				}
				for (Fx fx : fxs) {
					fx.glow(vc, pose, cam, (float) (now - fx.born), partial);
				}
			});
			// son propre Venom Demon vu de dos : translucide (sinon il cache tout l'écran)
			List<Demon.Draw> ghosts = demons.stream().filter(Demon.Draw::ghost).toList();
			if (!ghosts.isEmpty()) {
				col.submitCustomGeometry(ps, DokuMesh.soft(DokuMesh.WHITE), (pose, vc) -> {
					for (Demon.Draw d : ghosts) {
						Demon.body(vc, pose, cam, d, Demon.GHOST);
					}
				});
			}
		}
		renderSprites(ps, col, cam, partial);
	}

	static void renderSprites(PoseStack ps, SubmitNodeCollector col, Vec3 cam, float partial) {
		if (SPRITES.isEmpty()) {
			return;
		}
		List<Spr> snap = new ArrayList<>(SPRITES);
		net.minecraft.resources.Identifier[] tex = {DokuMesh.SMOKE, DokuMesh.GLOW, DokuMesh.DROP, DokuMesh.BUBBLE};
		for (int kind = 0; kind < tex.length; kind++) {
			final int k = kind;
			col.submitCustomGeometry(ps, DokuMesh.soft(tex[kind]), (pose, vc) -> {
				for (Spr s : snap) {
					if (s.kind != k) {
						continue;
					}
					float t = Mth.clamp((s.age + partial) / s.life, 0, 1);
					float a = k == S_DROP ? Math.min(1, (1 - t) / 0.25F) : Math.min(1, t / 0.15F) * Math.min(1, (1 - t) / 0.5F);
					a *= s.alpha;
					if (a <= 0.01F) {
						continue;
					}
					float size = Mth.lerp(t, s.s0, s.s1);
					int color = DokuMesh.argb(a, DokuMesh.mix(s.c0, s.c1, k == S_DROP ? t * 0.6F : t));
					Vector3f p = new Vector3f((float) (Mth.lerp(partial, s.px, s.x) - cam.x), (float) (Mth.lerp(partial, s.py, s.y) - cam.y),
							(float) (Mth.lerp(partial, s.pz, s.z) - cam.z));
					if (k == S_DROP) {
						// goutte étirée le long de sa vitesse
						Vector3f v = new Vector3f((float) s.vx, (float) s.vy, (float) s.vz);
						float speed = v.length();
						Vector3f side = v.cross(new Vector3f(p).negate(), new Vector3f());
						if (speed > 0.02F && side.lengthSquared() > 1.0E-8F) {
							side.normalize().mul(size);
							v.normalize().mul(size * (1.0F + Math.min(1.1F, speed * 3.0F)));
							DokuMesh.sprite(vc, pose, p, side, v, color);
							continue;
						}
					}
					Vector3f[] ax = DokuMesh.axes(p, k == S_DROP ? 0 : s.roll);
					DokuMesh.sprite(vc, pose, p, ax[0].mul(size), ax[1].mul(size), color);
				}
			});
		}
	}

	// ================================================================== effets

	/** W Chloro Ball : boule de poison (même physique que le serveur), qui tremble, s'étire et dégouline. */
	static final class Ball extends Fx {
		final int id;
		final float size;
		final Pal pal;
		Vec3 pos, prev, vel;

		Ball(long born, int owner, int id, Vec3 from, Vec3 vel, float size, Pal pal) {
			super(born, 40, owner);
			this.id = id;
			this.size = size;
			this.pal = pal;
			this.pos = from;
			this.prev = from;
			this.vel = vel;
		}

		@Override
		void tick(ClientLevel level, int age) {
			prev = pos;
			pos = pos.add(vel);
			vel = vel.scale(DokuAbilities.BALL_DRAG).add(0, -DokuAbilities.BALL_GRAVITY, 0);
			for (int i = 0; i < 2; i++) {
				Vec3 at = prev.lerp(pos, RND.nextDouble()).add((RND.nextDouble() - 0.5) * size * 0.6, -size * 0.4, (RND.nextDouble() - 0.5) * size * 0.6);
				drop(at, pal, size * (0.12F + RND.nextFloat() * 0.1F), vel.x * 0.2, -0.02, vel.z * 0.2);
			}
			fume(prev, pal, size * 0.7F, size * 2.0F, 24, 0.01);
		}

		@Override
		void goo(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, float age, float partial) {
			Vec3 at = prev.lerp(pos, partial);
			Vec3 v = pos.subtract(prev);
			float speed = (float) v.length();
			Vector3f fwd = speed > 1.0E-3F ? new Vector3f((float) v.x, (float) v.y, (float) v.z) : new Vector3f(0, 0, 1);
			Frame f = new Frame(rel(at, cam), fwd, new Vector3f(0, 1, 0), size);
			float st = 1.0F + Math.min(0.45F, speed * 0.25F);
			float k = DokuMesh.light(Minecraft.getInstance().level, at);
			DokuMesh.blob(vc, pose, f, new Vector3f(0, 0, 0), 1.0F / (float) Math.sqrt(st), 1.0F / (float) Math.sqrt(st), st, 0.11F,
					age * 1.6F, id * 1.7F, null, null, pal, k, 1.0F, 18, 12, 0.0F);
			// petit cœur plus clair qui roule à l'intérieur (reflet secondaire)
			DokuMesh.blob(vc, pose, f, new Vector3f(0.25F, 0.3F, 0.2F), 0.22F, 0.18F, 0.22F, 0.2F, age * 2.0F, id, null, null,
					new Pal(pal.mid(), DokuMesh.mix(pal.mid(), pal.light(), 0.4F), pal.light(), pal.rim(), pal.glow(), 0, 0, 0, 0), k, 1.0F, 8, 6, 0);
		}

		@Override
		void glow(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, float age, float partial) {
			Vector3f p = rel(prev.lerp(pos, partial), cam);
			Vector3f[] ax = DokuMesh.axes(p, 0);
			DokuMesh.sprite(vc, pose, p, ax[0].mul(size * 2.4F), ax[1].mul(size * 2.4F), DokuMesh.argb(0.32F, pal.glow()));
		}
	}

	/** Couronne d'éclaboussure : une paroi de poison qui jaillit en pointes puis retombe. */
	static final class Crown extends Fx {
		final Vec3 at;
		final float size;
		final Pal pal;

		Crown(long born, int life, int owner, Vec3 at, float size, Pal pal) {
			super(born, life, owner);
			this.at = at;
			this.size = size;
			this.pal = pal;
		}

		@Override
		void goo(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, float age, float partial) {
			float t = Mth.clamp(age / life, 0, 1);
			float r = size * (0.35F + 1.25F * (1 - (1 - t) * (1 - t)));
			float h = size * 1.05F * Mth.sin((float) Math.PI * Math.min(1, t * 1.15F));
			if (h < 0.02F) {
				return;
			}
			int seg = 22;
			Vector3f c = rel(at, cam);
			Vector3f[][] P = new Vector3f[4][seg];
			Vector3f[] centers = new Vector3f[4];
			for (int i = 0; i < 4; i++) {
				centers[i] = new Vector3f(c).add(0, h * i / 3.0F, 0);
				for (int j = 0; j < seg; j++) {
					float ph = (float) (Math.PI * 2) * j / seg;
					float spike = 0.55F + 0.45F * Mth.sin(ph * 7 + size * 3) * Mth.sin(ph * 3 + 1.3F);
					float rr = r * (1.0F + 0.12F * i) * (1 + 0.06F * Mth.sin(ph * 5 + age));
					float y = i == 3 ? h * (0.55F + 0.6F * spike) : h * i / 3.0F;
					P[i][j] = new Vector3f(c).add(Mth.cos(ph) * rr, y - 0.05F, Mth.sin(ph) * rr);
				}
			}
			float[] fade = {1, 1, 0.95F, 0.75F};
			DokuMesh.grid(vc, pose, P, centers, pal, DokuMesh.light(Minecraft.getInstance().level, at), 1.0F - t * t, fade, true, 1.0F);
		}
	}

	/** Flaque de poison : nappe brillante aux bords irréguliers qui frémit, fait des bulles et fume. */
	static final class Puddle extends Fx {
		final Vec3 at;
		final float r;
		final Pal pal;
		final float dome;
		final float seed = RND.nextFloat() * 10;
		/** Petit décalage en hauteur : deux flaques qui se chevauchent ne clignotent pas. */
		final float lift = RND.nextFloat() * 0.02F;

		Puddle(long born, int life, int owner, Vec3 at, float r, Pal pal, float dome) {
			super(born, life, owner);
			this.at = at;
			this.r = r;
			this.pal = pal;
			this.dome = dome;
		}

		float radius(float age) {
			float grow = 1 - (1 - Mth.clamp(age / 7.0F, 0, 1)) * (1 - Mth.clamp(age / 7.0F, 0, 1));
			float shrink = Mth.clamp((life - age) / 25.0F, 0, 1);
			return r * grow * (0.15F + 0.85F * shrink);
		}

		@Override
		void tick(ClientLevel level, int age) {
			float rr = radius(age);
			if (rr < 0.1F) {
				return;
			}
			if (RND.nextFloat() < 0.25F + rr * 0.15F) {
				double a = RND.nextDouble() * Math.PI * 2, d = Math.sqrt(RND.nextDouble()) * rr * 0.8;
				Spr b = spr(at.x + Math.cos(a) * d, at.y + 0.06, at.z + Math.sin(a) * d, S_BUBBLE, 0.05F, 0.14F + RND.nextFloat() * 0.12F,
						DokuMesh.mix(pal.mid(), pal.light(), 0.3F), pal.rim(), 10 + RND.nextInt(10));
				b.drag = 1.0F;
			}
			if (RND.nextFloat() < 0.2F + rr * 0.12F) {
				double a = RND.nextDouble() * Math.PI * 2, d = Math.sqrt(RND.nextDouble()) * rr;
				fume(new Vec3(at.x + Math.cos(a) * d, at.y + 0.15, at.z + Math.sin(a) * d), pal, 0.3F, 1.0F + rr * 0.25F, 40, 0.018);
			}
		}

		@Override
		void goo(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, float age, float partial) {
			float rr = radius(age);
			if (rr < 0.05F) {
				return;
			}
			int rings = 5, seg = 30;
			Vector3f c = rel(at, cam);
			DokuMesh.puddle(vc, pose, rel(at, cam), rr, 0.025F + lift, dome, age, seed, DokuMesh.pool(pal),
					DokuMesh.light(Minecraft.getInstance().level, at), Mth.clamp((life - age) / 12.0F, 0, 1));
		}
	}

	/** X Souffle : un jet épais de poison sort de la bouche et retombe sur la zone visée, dans un torrent de gaz. */
	static final class Breath extends Fx {
		final Vec3 to;
		final float radius;
		final Pal pal;

		Breath(long born, int life, int owner, Vec3 to, float radius, Pal pal) {
			super(born, life, owner);
			this.to = to;
			this.radius = radius;
			this.pal = pal;
		}

		Vec3 mouth(Player p, float partial) {
			Vec3 look = p.getViewVector(partial);
			return p.getEyePosition(partial).add(look.scale(0.32)).add(0, -0.12, 0);
		}

		Vec3 point(Vec3 m, float s) {
			double d = m.distanceTo(to);
			return m.lerp(to, s).add(0, d * 0.16 * 4 * s * (1 - s), 0);
		}

		@Override
		void tick(ClientLevel level, int age) {
			if (!(level.getEntity(owner) instanceof Player p)) {
				return;
			}
			Vec3 m = mouth(p, 0);
			float front = Math.min(1, (age + 1) / 5.0F);
			// vue première personne du souffleur : pas de fumée collée à la caméra
			Minecraft mc = Minecraft.getInstance();
			float near = p == mc.player && mc.options.getCameraType().isFirstPerson() ? 0.3F : 0.0F;
			// gaz autour du jet (pas au ras de la bouche : on doit voir le jet de poison sortir)
			near = Math.max(near, 0.15F);
			for (int i = 0; i < 6; i++) {
				float s = near + RND.nextFloat() * Math.max(0, front - near);
				Vec3 at = point(m, s);
				Spr f = fume(at, pal, 0.25F + s * 0.6F, 0.9F + s * 1.8F, 26 + RND.nextInt(16), 0.0);
				Vec3 d = to.subtract(m).normalize();
				f.vx = d.x * 0.08 + (RND.nextDouble() - 0.5) * 0.08;
				f.vy = (RND.nextDouble() - 0.3) * 0.05;
				f.vz = d.z * 0.08 + (RND.nextDouble() - 0.5) * 0.08;
				f.alpha = 0.42F;
			}
			if (front >= 1) {
				// le gaz déferle au sol à l'arrivée
				for (int i = 0; i < 5; i++) {
					double a = RND.nextDouble() * Math.PI * 2;
					Spr f = fume(to.add(0, 0.3, 0), pal, 0.8F, 2.2F, 40, 0.004);
					f.vx = Math.cos(a) * 0.12;
					f.vz = Math.sin(a) * 0.12;
				}
				Vec3 at = point(m, 0.2F + RND.nextFloat() * 0.8F);
				drop(at, pal, 0.1F, (RND.nextDouble() - 0.5) * 0.05, -0.05, (RND.nextDouble() - 0.5) * 0.05);
			}
		}

		@Override
		void goo(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, float age, float partial) {
			if (!(Minecraft.getInstance().level.getEntity(owner) instanceof Player p)) {
				return;
			}
			Vec3 m = mouth(p, partial);
			float front = Math.min(1, (age + 0.5F) / 5.0F);
			float back = Mth.clamp((age - (life - 6)) / 6.0F, 0, 1);
			if (front <= back + 0.02F) {
				return;
			}
			int n = 20;
			List<Vector3f> pts = new ArrayList<>();
			float[] radii = new float[n + 1], fade = new float[n + 1];
			for (int i = 0; i <= n; i++) {
				float s = back + (front - back) * i / n;
				pts.add(rel(point(m, s), cam));
				radii[i] = (0.12F + 0.5F * (float) Math.pow(s, 1.2)) * (radius / 4.6F);
				fade[i] = 1.0F;
			}
			// pas de jet devant les yeux du souffleur en vue première personne : il commence plus loin
			Minecraft mc = Minecraft.getInstance();
			if (p == mc.player && mc.options.getCameraType().isFirstPerson()) {
				for (int i = 0; i <= n; i++) {
					float d = pts.get(i).length();
					fade[i] = Mth.clamp((d - 1.4F) / 1.2F, 0, 1);
				}
			}
			DokuMesh.tube(vc, pose, pts, radii, 12, pal, DokuMesh.light(mc.level, m), 0.92F, fade, age * 2.2F, 0.16F, owner);
		}
	}

	/** Nuage de poison : gaz violet et vert qui roule et stagne au sol. */
	static final class Cloud extends Fx {
		final Vec3 at;
		final float r;
		final int form;
		final Pal pal;

		Cloud(long born, int life, int owner, Vec3 at, float r, int form, Pal pal) {
			super(born, life, owner);
			this.at = at;
			this.r = r;
			this.form = Math.max(1, form);
			this.pal = pal;
		}

		@Override
		void tick(ClientLevel level, int age) {
			float rr = r * Mth.clamp(age / (float) form, 0.25F, 1.0F);
			float k = Mth.clamp((life - age) / 40.0F, 0, 1);
			int n = (int) ((3 + rr * 2.2F) * k + RND.nextFloat());
			for (int i = 0; i < n; i++) {
				double a = RND.nextDouble() * Math.PI * 2, d = Math.sqrt(RND.nextDouble()) * rr;
				Vec3 p = new Vec3(at.x + Math.cos(a) * d, at.y + 0.2 + RND.nextDouble() * 1.4, at.z + Math.sin(a) * d);
				Spr f = fume(p, pal, 0.8F + RND.nextFloat() * 0.5F, 1.8F + RND.nextFloat() * 1.2F, 50 + RND.nextInt(30), 0.006);
				// le gaz tourne lentement autour du centre
				f.vx = -Math.sin(a) * 0.015 + (RND.nextDouble() - 0.5) * 0.01;
				f.vz = Math.cos(a) * 0.015 + (RND.nextDouble() - 0.5) * 0.01;
				f.alpha = 0.26F;
			}
			if (RND.nextFloat() < 0.5F * k) {
				double a = RND.nextDouble() * Math.PI * 2, d = Math.sqrt(RND.nextDouble()) * rr;
				Spr g = spr(at.x + Math.cos(a) * d, at.y + 0.3 + RND.nextDouble() * 1.5, at.z + Math.sin(a) * d, S_GLOW, 0.18F, 0.05F,
						pal.glow(), pal.rim(), 30);
				g.vy = 0.01;
			}
		}
	}

	/** C Hydra : une tête lancée ; son cou reste attaché au dos du lanceur et s'étire jusqu'à la cible. */
	static final class Strike extends Fx {
		static final int HOLD = 6, MELT = 14;
		final int target, index, travel;
		final Vec3 from, fixed;
		final float size;
		final Pal pal;

		Strike(long born, int travel, int owner, int target, int index, Vec3 from, Vec3 to, float size, Pal pal) {
			super(born, travel + HOLD + MELT, owner);
			this.travel = Math.max(1, travel);
			this.target = target;
			this.index = index;
			this.from = from;
			this.fixed = to;
			this.size = size;
			this.pal = pal;
		}

		Vec3 dest(ClientLevel level, float partial) {
			Entity e = target >= 0 ? level.getEntity(target) : null;
			if (e != null && e.isAlive()) {
				Vec3 c = e.getPosition(partial).add(0, e.getBbHeight() * 0.55, 0);
				if (c.distanceTo(fixed) < 6.0) {
					return c;
				}
			}
			return fixed;
		}

		/** Tête : position, direction, ouverture de la mâchoire, fonte (0..1). */
		Hydra.Head head(ClientLevel level, float age, float partial, float time) {
			if (!(level.getEntity(owner) instanceof Player p)) {
				return null;
			}
			Vec3 to = dest(level, partial);
			Vec3 anchor = Hydra.anchor(p, index, partial);
			float k = Mth.clamp(age / travel, 0, 1);
			float e = smooth(k);
			Vec3 dir = to.subtract(from);
			double dist = dir.length();
			Vec3 dn = dist < 1.0E-3 ? new Vec3(0, 0, 1) : dir.scale(1 / dist);
			Vec3 c1 = from.add(0, 1.2 + dist * 0.12, 0).add(dn.scale(dist * 0.25));
			Vec3 c2 = to.add(0, 1.0 + dist * 0.08, 0).subtract(dn.scale(dist * 0.25));
			Vec3 pos = bez(from, c1, c2, to, e);
			Vec3 ahead = bez(from, c1, c2, to, Math.min(1, e + 0.05F));
			Vec3 fwd = ahead.subtract(pos);
			if (fwd.lengthSqr() < 1.0E-5 || k >= 1) {
				fwd = to.subtract(anchor).multiply(1, 0.35, 1);
			}
			fwd = fwd.normalize();
			float jaw = k < 0.82F ? 1.0F : k < 1 ? 1.0F - (k - 0.82F) / 0.18F : 0.0F;
			float melt = Mth.clamp((age - travel - HOLD) / MELT, 0, 1);
			if (k >= 1) {
				// la tête mord : elle s'enfonce dans la cible et la secoue
				pos = to.subtract(fwd.scale(0.55 * size)).add(Mth.sin(age * 2.7F) * 0.05, Mth.sin(age * 3.3F) * 0.04 - melt * 0.6, 0);
			}
			Hydra.Head h = new Hydra.Head();
			h.owner = p;
			h.index = index;
			h.pos = pos.subtract(fwd.scale(0.9 * size * 0.9));
			h.fwd = fwd;
			h.scale = size * 0.82F * (1 - melt * 0.45F);
			h.jaw = jaw;
			h.pal = pal;
			h.alpha = 1 - melt;
			h.anchor = anchor;
			h.melt = melt;
			h.strike = true;
			return h;
		}

		@Override
		void tick(ClientLevel level, int age) {
			Hydra.Head h = head(level, age, 0, age);
			if (h == null) {
				return;
			}
			if (age < travel) {
				fume(h.pos, pal, 0.3F, 1.0F, 20, 0.0);
				drop(h.pos.add(0, -0.25 * h.scale, 0), pal, 0.1F, 0, -0.02, 0);
			}
			if (h.melt > 0) {
				// le cou fond : il pleut du poison tout le long
				List<Vec3> neck = Hydra.neck(h, 16);
				for (int i = 0; i < 6; i++) {
					Vec3 at = neck.get(RND.nextInt(neck.size()));
					drop(at, pal, 0.1F + RND.nextFloat() * 0.08F, (RND.nextDouble() - 0.5) * 0.04, -0.05, (RND.nextDouble() - 0.5) * 0.04);
				}
				if (RND.nextFloat() < 0.5F) {
					fume(neck.get(RND.nextInt(neck.size())), pal, 0.4F, 1.4F, 30, 0.01);
				}
			}
		}

		@Override
		void goo(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, float age, float partial) {
			float time = (float) ((Minecraft.getInstance().level.getGameTime() + partial) % 100000.0);
			Hydra.Head h = head(Minecraft.getInstance().level, age, partial, time);
			if (h != null) {
				Hydra.drawRest(vc, pose, cam, h, time);
			}
		}

		@Override
		void glow(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, float age, float partial) {
			Hydra.Head h = head(Minecraft.getInstance().level, age, partial, age);
			if (h != null) {
				Hydra.eyes(vc, pose, cam, h);
			}
		}
	}

	static Vec3 bez(Vec3 a, Vec3 b, Vec3 c, Vec3 d, float t) {
		float u = 1 - t;
		return a.scale(u * u * u).add(b.scale(3 * u * u * t)).add(c.scale(3 * u * t * t)).add(d.scale(t * t * t));
	}
}
