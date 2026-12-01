package minepiece.noah.client.hie;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.ability.hie.HieTimes;
import minepiece.noah.client.WadoShake;
import minepiece.noah.client.haki.buso.BusoVisual;
import minepiece.noah.haki.BusoTimeline;
import minepiece.noah.network.HieFxPayload;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import static minepiece.noah.client.hie.HieMesh.easeOut;
import static minepiece.noah.client.hie.HieMesh.easeOutBack;
import static minepiece.noah.client.hie.HieMesh.hash;
import static minepiece.noah.client.hie.HieMesh.signed;
import static minepiece.noah.client.hie.HieMesh.sm;

/**
 * Effets 3D du Hie Hie no Mi, côté client (aucune entité) : le serveur envoie chaque technique (HieFxPayload), ici on
 * anime la glace avec les durées et dispositions partagées (HieTimes) :
 *  - W Ice Block : Partisan : six lances de glace (fer large à ailerons, hampe facettée) cristallisent de la pointe vers
 *    le bout en éventail au-dessus du lanceur, pointées vers la visée, partent l'une après l'autre, se plantent dans le
 *    terrain (puis se brisent) ou volent en éclats sur les ennemis ;
 *  - X Ice Time : la glace monte depuis la main et recouvre la créature (coque facettée qui s'étend face par face), statue
 *    qui éclate en morceaux quand on la frappe ou fond et tombe ; raté : éventail de cristaux qui jaillissent du sol ;
 *  - C Pheasant Beak : faisan de glace 3D (corps et tête taillés, bec, crête, ailes de plumes qui battent, longue queue
 *    ondulante) qui se forme et grossit au bout de la main puis fond sur la cible ; impact : explosion de grands cristaux,
 *    l'oiseau vole en éclats ;
 *  - V Ice Age : cristaux qui poussent autour de la main posée au sol, puis champ de pics et de crêtes de glace qui
 *    jaillissent sur le front de l'onde de gel, restent pendant toute la zone et fondent à la fin.
 * Haki de l'Armement : le poids Haki de toute la glace offensive est multiplié par la couverture synchronisée du lanceur
 * (BusoVisual), lue à chaque image : la glace noircit et s'éclaircit en douceur avec le Haki.
 */
public final class HieFx {
	private static final List<Fx> EFFECTS = new ArrayList<>();
	private static final List<Fx> PENDING = new ArrayList<>();
	private static final Map<Integer, Fx> BY_ID = new HashMap<>();
	private static final Map<Integer, Float> LAST_HAKI = new HashMap<>();
	private static final int MAX_EFFECTS = 300;

	private HieFx() {}

	// ================================================================== contexte d'une image

	static final class Ctx {
		final PoseStack ps;
		final SubmitNodeCollector col;
		final Vec3 cam;
		final ClientLevel level;
		final float partial;

		Ctx(PoseStack ps, SubmitNodeCollector col, Vec3 cam, ClientLevel level, float partial) {
			this.ps = ps;
			this.col = col;
			this.cam = cam;
			this.level = level;
			this.partial = partial;
		}

		Vector3f rel(Vec3 w) {
			return new Vector3f((float) (w.x - cam.x), (float) (w.y - cam.y), (float) (w.z - cam.z));
		}

		Entity entity(int id) {
			return id < 0 ? null : level.getEntity(id);
		}

		/** Vrai si l'entité id est le joueur local vu en 1re personne. */
		boolean firstPersonSelf(int id) {
			Minecraft mc = Minecraft.getInstance();
			return mc.player != null && mc.player.getId() == id && mc.options.getCameraType() == CameraType.FIRST_PERSON;
		}

		HieMesh.Mesh mesh(Vec3 at, int owner, float age) {
			return new HieMesh.Mesh(light(level, at), haki(level, owner, partial), age, cam);
		}
	}

	abstract static class Fx {
		final double born;
		float life;
		final int id;

		Fx(double born, float life, int id) {
			this.born = born;
			this.life = life;
			this.id = id;
		}

		abstract void render(Ctx c, float age);

		void tick(ClientLevel level, float age) {}
	}

	/** Lumière du monde autour d'un point (et juste au-dessus : un point au ras du sol ne tombe jamais dans le noir d'un bloc plein). */
	static int light(ClientLevel level, Vec3 at) {
		BlockPos p = BlockPos.containing(at);
		BlockPos q = p.above();
		int block = Math.max(level.getBrightness(LightLayer.BLOCK, p), level.getBrightness(LightLayer.BLOCK, q));
		int sky = Math.max(level.getBrightness(LightLayer.SKY, p), level.getBrightness(LightLayer.SKY, q));
		return block << 4 | sky << 20;
	}

	/** Couverture de Haki de l'Armement du lanceur (0..1), lue sur son état synchronisé ; s'efface en douceur. */
	static float haki(ClientLevel level, int owner, float partial) {
		Entity e = owner < 0 ? null : level.getEntity(owner);
		if (e == null) {
			return LAST_HAKI.getOrDefault(owner, 0.0F);
		}
		float c = BusoVisual.coverage(e, partial);
		float v = sm((c - 4.0F) / (BusoTimeline.FULL - BusoTimeline.SETTLE - 4.0F));
		LAST_HAKI.put(owner, v);
		return v;
	}

	// ================================================================== réception, boucle

	public static void receive(HieFxPayload p) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return;
		}
		double now = level.getGameTime();
		Vec3 pos = new Vec3(p.x(), p.y(), p.z());
		Vec3 v = new Vec3(p.vx(), p.vy(), p.vz());
		switch (p.kind()) {
			case HieFxPayload.PARTISAN -> add(new Partisan(now, p.id(), pos, p.a(), v, p.owner(), p.target(), p.ticks()));
			case HieFxPayload.LANCE_LAUNCH -> {
				if (BY_ID.get(p.id()) instanceof Partisan w) {
					w.launch((int) p.a(), (float) (now - w.born), pos, v, p.b());
				}
			}
			case HieFxPayload.LANCE_STOP -> {
				if (BY_ID.get(p.id()) instanceof Partisan w) {
					w.stop(level, (int) p.a(), (float) (now - w.born), pos, v, p.b() > 0.5F);
				}
			}
			case HieFxPayload.TIME_GRAB -> add(new Shards(level, now, pos, v, 0.5F, 10, p.owner(), 3));
			case HieFxPayload.TIME_MISS -> add(SpikeField.fan(level, now, pos, v, p.a(), p.owner(), p.ticks()));
			case HieFxPayload.ENCASE -> {
				Encase old = encaseOf(p.target());
				if (old == null) {
					add(new Encase(level, now, p.target(), pos, p.a(), p.owner(), p.ticks()));
				} else {
					old.life = Math.max(old.life, (float) (now - old.born) + p.ticks() + HieTimes.ENCASE_BREAK);
				}
			}
			case HieFxPayload.ENCASE_END -> {
				Encase e = encaseOf(p.target());
				if (e != null) {
					e.end(level, (float) (now - e.born), p.b() > 0.5F);
				}
				if (p.b() > 0.5F) {
					shake(pos, 0.6F);
				}
			}
			case HieFxPayload.PHEASANT -> {
				Fx fx = BY_ID.get(p.id());
				if (p.ticks() < 0) {
					if (fx != null) {
						fx.life = 0;
					}
				} else if (fx instanceof Pheasant ph) {
					ph.state(now, pos, v, p.a(), p.b(), p.ticks() == 1);
				} else {
					Pheasant ph = new Pheasant(now, p.id(), p.owner());
					ph.state(now, pos, v, p.a(), p.b(), p.ticks() == 1);
					add(ph);
				}
			}
			case HieFxPayload.PHEASANT_IMPACT -> {
				Fx fx = BY_ID.get(p.id());
				float flap = 0;
				if (fx instanceof Pheasant ph) {
					ph.life = 0;
					flap = ph.flyAge((float) (now - ph.born));
				}
				add(SpikeField.burst(level, now, pos, v, p.a(), p.owner()));
				add(new Shards(level, now, pos, v, p.a(), 26 + (int) (p.a() * 8), p.owner(), 1));
				shake(pos, 1.0F + p.b());
			}
			case HieFxPayload.AGE_PREP -> add(SpikeField.prep(level, now, pos, v, p.owner(), p.ticks()));
			case HieFxPayload.AGE_WAVE -> add(SpikeField.wave(level, now, pos, p.a(), p.b(), p.owner(), p.target(), p.ticks()));
			case HieFxPayload.SHARDS -> add(new Shards(level, now, pos, v, p.a(), 10 + (int) (p.a() * 6), p.owner(), 2));
			default -> {}
		}
	}

	private static Encase encaseOf(int target) {
		for (Fx fx : PENDING) {
			if (fx instanceof Encase e && e.target == target && e.endAge < 0) {
				return e;
			}
		}
		for (Fx fx : EFFECTS) {
			if (fx instanceof Encase e && e.target == target && e.endAge < 0) {
				return e;
			}
		}
		return null;
	}

	/** Légère secousse de la caméra pour les joueurs proches d'un gros impact. */
	private static void shake(Vec3 at, float size) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null && mc.player.position().distanceTo(at) < 6.0 + size * 6.0) {
			WadoShake.start((int) (4 + size * 2.0F), size >= 1.5F ? 2 : 1);
		}
	}

	private static void add(Fx fx) {
		PENDING.add(fx);
		if (fx.id != 0) {
			BY_ID.put(fx.id, fx);
		}
	}

	public static void clear() {
		EFFECTS.clear();
		PENDING.clear();
		BY_ID.clear();
		LAST_HAKI.clear();
	}

	public static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null) {
			clear();
			return;
		}
		double now = level.getGameTime();
		flushPending();
		for (Iterator<Fx> it = EFFECTS.iterator(); it.hasNext();) {
			Fx fx = it.next();
			float age = (float) (now - fx.born);
			fx.tick(level, age);
			if (age > fx.life + 1) {
				it.remove();
				if (BY_ID.get(fx.id) == fx) {
					BY_ID.remove(fx.id);
				}
			}
		}
		flushPending();
	}

	private static void flushPending() {
		for (Fx fx : PENDING) {
			if (EFFECTS.size() >= MAX_EFFECTS) {
				Fx old = EFFECTS.remove(0);
				if (BY_ID.get(old.id) == old) {
					BY_ID.remove(old.id);
				}
			}
			EFFECTS.add(fx);
		}
		PENDING.clear();
	}

	public static void render(LevelRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		flushPending();
		if (EFFECTS.isEmpty()) {
			return;
		}
		var ls = ctx.levelState();
		float partial = ls.worldPartialTicks;
		double now = ls.gameTime + partial;
		Ctx c = new Ctx(ctx.poseStack(), ctx.submitNodeCollector(), ls.cameraRenderState.pos, level, partial);
		for (Fx fx : EFFECTS) {
			float age = (float) (now - fx.born);
			if (age >= 0 && age <= fx.life) {
				fx.render(c, age);
			}
		}
	}

	// ------------------------------------------------------------------ petits outils vectoriels (copies, jamais en place)

	static Vector3f plus(Vector3f a, Vector3f b, float k) {
		return new Vector3f(b).mul(k).add(a);
	}

	static Vector3f toV(Vec3 v) {
		return new Vector3f((float) v.x, (float) v.y, (float) v.z);
	}

	/** Dessus du sol (bloc à collision ou liquide) sous le point, en cherchant de up blocs au-dessus à down blocs en dessous. */
	static double groundY(ClientLevel level, double x, double y, double z, int up, int down) {
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		int x0 = Mth.floor(x), z0 = Mth.floor(z), y0 = Mth.floor(y);
		for (int yy = y0 + up; yy >= y0 - down; yy--) {
			p.set(x0, yy, z0);
			BlockState st = level.getBlockState(p);
			if (!st.getCollisionShape(level, p).isEmpty() || !st.getFluidState().isEmpty()) {
				return yy + 1.0;
			}
		}
		return Double.NaN;
	}

	// ================================================================== W : Ice Block : Partisan

	/**
	 * Une lance de partisan : fer large en losange avec deux ailerons à sa base, collier, hampe facettée, pointe au bout.
	 * center : milieu de la lance, f : direction (vers la pointe), len : longueur ; grow (0..1) : la lance cristallise de la
	 * pointe vers le bout de la hampe.
	 */
	static void lance(HieMesh.Mesh m, Vector3f center, Vector3f f, float len, float grow, int seed, float h, float al) {
		Vector3f[] fr = HieMesh.frame(f);
		Vector3f s = fr[1], u = fr[2];
		// légère rotation propre de chaque lance autour de son axe
		float roll = signed(seed, 7) * 0.6F;
		Vector3f s2 = new Vector3f(s).mul(Mth.cos(roll)).add(new Vector3f(u).mul(Mth.sin(roll)));
		Vector3f u2 = new Vector3f(fr[0]).cross(s2).normalize().negate();
		Vector3f tip = plus(center, f, len * 0.5F);
		float bladeK = Math.min(1.0F, grow / 0.3F);
		float bladeLen = 0.95F * easeOutBack(bladeK);
		if (bladeLen <= 0.01F) {
			return;
		}
		Vector3f bladeBase = plus(tip, f, -bladeLen);
		// fer : losange épais, large à son tiers arrière
		HieMesh.blade(m, bladeBase, tip, s2, u2, 0.38F * easeOut(bladeK), 0.095F, 0.3F, h, al);
		// arête centrale (le fer est taillé en double biseau)
		HieMesh.blade(m, plus(bladeBase, f, 0.05F), plus(tip, f, -0.02F), u2, s2, 0.11F, 0.045F, 0.4F, h, al);
		if (grow > 0.2F) {
			float lk = sm((grow - 0.2F) / 0.25F);
			// ailerons de part et d'autre de la base du fer, pointés vers l'avant
			for (int side = -1; side <= 1; side += 2) {
				Vector3f root = plus(bladeBase, s2, 0.07F * side);
				Vector3f ltip = plus(plus(bladeBase, s2, (0.1F + 0.32F * lk) * side), f, 0.2F * lk);
				HieMesh.blade(m, root, ltip, f, u2, 0.075F * lk, 0.04F, 0.45F, h, al);
			}
			HieMesh.gem(m, plus(bladeBase, f, -0.02F), new Vector3f(f).mul(0.1F), new Vector3f(u2).mul(0.11F), new Vector3f(s2).mul(0.11F),
					6, 3, 0.0F, seed, h, al);
		}
		// hampe qui s'allonge vers l'arrière
		float shaftEnd = len * Math.min(1.0F, grow);
		Vector3f back = plus(tip, f, -shaftEnd);
		if (shaftEnd > bladeLen + 0.08F) {
			HieMesh.prism(m, plus(bladeBase, f, -0.06F), plus(back, f, 0.1F), 0.085F, 0.07F, 6, roll, h, al);
		}
		if (grow > 0.92F) {
			float k = sm((grow - 0.92F) / 0.08F);
			HieMesh.crystal(m, plus(back, f, 0.12F), plus(back, f, 0.12F - 0.26F * k), 0.08F, 5, seed + 3, h, al);
		}
	}

	static final class Partisan extends Fx {
		final Vec3 feet, aim;
		final float yaw;
		final int owner, target;
		final float[] launchAge = new float[HieTimes.W_COUNT];
		final Vec3[] start = new Vec3[HieTimes.W_COUNT], dir = new Vec3[HieTimes.W_COUNT];
		final float[] speed = new float[HieTimes.W_COUNT];
		final float[] stopAge = new float[HieTimes.W_COUNT];
		final Vec3[] stopPos = new Vec3[HieTimes.W_COUNT], stopDir = new Vec3[HieTimes.W_COUNT];
		final boolean[] stuck = new boolean[HieTimes.W_COUNT];
		final boolean[] gone = new boolean[HieTimes.W_COUNT];
		Vec3 lastAim;

		Partisan(double now, int id, Vec3 feet, float yaw, Vec3 aim, int owner, int target, int ticks) {
			super(now, ticks, id);
			this.feet = feet;
			this.yaw = yaw;
			this.aim = aim;
			this.owner = owner;
			this.target = target;
			java.util.Arrays.fill(launchAge, -1);
			java.util.Arrays.fill(stopAge, -1);
		}

		void launch(int i, float age, Vec3 from, Vec3 d, float sp) {
			if (i < 0 || i >= HieTimes.W_COUNT) {
				return;
			}
			launchAge[i] = age;
			start[i] = from;
			dir[i] = d;
			speed[i] = sp;
		}

		void stop(ClientLevel level, int i, float age, Vec3 pos, Vec3 d, boolean planted) {
			if (i < 0 || i >= HieTimes.W_COUNT) {
				return;
			}
			stopAge[i] = age;
			stopPos[i] = pos;
			stopDir[i] = d.lengthSqr() < 1.0E-6 ? (dir[i] != null ? dir[i] : new Vec3(0, 0, 1)) : d;
			stuck[i] = planted;
			if (!planted) {
				gone[i] = true;
				// la lance vole en éclats (sur une cible, ou en l'air)
				PENDING.add(new Shards(level, level.getGameTime(), pos.add(stopDir[i].scale(HieTimes.W_LEN * 0.3)), stopDir[i], 0.7F, 9, owner, 4));
			}
			life = Math.max(life, age + HieTimes.W_STUCK + 4);
		}

		@Override
		void tick(ClientLevel level, float age) {
			for (int i = 0; i < HieTimes.W_COUNT; i++) {
				if (stuck[i] && !gone[i] && age >= stopAge[i] + HieTimes.W_STUCK) {
					gone[i] = true;
					PENDING.add(new Shards(level, level.getGameTime(), stopPos[i], stopDir[i].reverse(), 0.8F, 10, owner, 4));
				}
			}
		}

		@Override
		void render(Ctx c, float age) {
			Entity te = c.entity(target);
			Vec3 aimNow = te != null && te.isAlive() ? te.getPosition(c.partial).add(0, te.getBbHeight() * 0.5, 0) : aim;
			lastAim = aimNow;
			HieMesh.Mesh m = c.mesh(feet.add(0, 2, 0), owner, age);
			for (int i = 0; i < HieTimes.W_COUNT; i++) {
				if (gone[i]) {
					continue;
				}
				Vec3 center;
				Vec3 d;
				float grow;
				float al = 1.0F;
				if (stopAge[i] >= 0) {
					center = stopPos[i];
					d = stopDir[i];
					grow = 1.0F;
					// lance plantée : elle se couvre de givre puis se fend juste avant de se briser
					float left = stopAge[i] + HieTimes.W_STUCK - age;
					if (left < 4) {
						al = Math.max(0.0F, left / 4.0F);
					}
				} else if (launchAge[i] >= 0) {
					float t = age - launchAge[i];
					double dist = Math.min(HieTimes.W_RANGE, speed[i] * t);
					center = start[i].add(dir[i].scale(dist));
					d = dir[i];
					grow = 1.0F;
				} else {
					float appear = HieTimes.partisanAppear(i);
					if (age < appear) {
						continue;
					}
					grow = Math.min(1.0F, (age - appear) / HieTimes.W_GROW);
					Vec3 rest = HieTimes.partisanRest(feet, yaw, i);
					// légère lévitation, la lance frémit avant de partir
					double bob = 0.05 * Math.sin((age + i * 3) * 0.35);
					center = rest.add(0, bob, 0);
					Vec3 to = aimNow.subtract(center);
					d = to.lengthSqr() < 1.0E-4 ? HieTimes.forward(yaw) : to.normalize();
				}
				Vector3f cr = c.rel(center);
				// en 1re personne, une lance qui passe juste devant la caméra s'efface (elle ne bouche jamais la vue)
				float dc = cr.length();
				if (c.firstPersonSelf(owner) && dc < 1.6F) {
					al *= Math.max(0.0F, (dc - 0.6F) / 1.0F);
				}
				if (al <= 0.02F) {
					continue;
				}
				m.lod = dc > 40 ? 0.6F : 1.0F;
				lance(m, cr, toV(d).normalize(), HieTimes.W_LEN, grow, id * 31 + i, 1.0F, al);
			}
			m.submit(c.ps, c.col);
		}
	}

	// ================================================================== gel d'une créature : statue de glace

	static final class Encase extends Fx {
		final int target, owner;
		final Vec3 contactRel;
		final float spread;
		float endAge = -1;
		boolean shatter;
		Vec3 lastPos;
		float w = 0.6F, hgt = 1.8F;
		final int seed;

		Encase(ClientLevel level, double now, int target, Vec3 contact, float spread, int owner, int ticks) {
			super(now, ticks + HieTimes.ENCASE_BREAK + 2, 0);
			this.target = target;
			this.owner = owner;
			this.spread = Math.max(1.0F, spread);
			Entity e = level.getEntity(target);
			Vec3 base = e != null ? e.position() : contact;
			this.contactRel = contact.subtract(base);
			if (e != null) {
				w = e.getBbWidth();
				hgt = e.getBbHeight();
				lastPos = base;
			}
			this.seed = target * 7919 + (int) now;
		}

		void end(ClientLevel level, float age, boolean broken) {
			endAge = age;
			shatter = broken;
			life = age + HieTimes.ENCASE_BREAK;
			if (broken && lastPos != null) {
				PENDING.add(new Shards(level, level.getGameTime(), lastPos.add(0, hgt * 0.5, 0), new Vec3(0, 0.4, 0), 0.9F + w * 0.6F,
						18 + (int) (hgt * 6), owner, 5));
			}
		}

		@Override
		void render(Ctx c, float age) {
			Entity e = c.entity(target);
			if (e != null && endAge < 0) {
				lastPos = e.getPosition(c.partial);
				w = e.getBbWidth();
				hgt = e.getBbHeight();
			}
			if (lastPos == null) {
				return;
			}
			HieMesh.Mesh m = c.mesh(lastPos.add(0, hgt * 0.5, 0), owner, age);
			float grow = Math.min(1.0F, age / spread);   // la glace gagne le corps régulièrement, depuis la main
			float tau = endAge < 0 ? -1 : age - endAge;
			if (tau >= 0) {
				grow = 1.0F;
				m.alpha = 1.0F - sm((tau - HieTimes.ENCASE_BREAK * 0.5F) / (HieTimes.ENCASE_BREAK * 0.5F));
			}
			shell(m, c.rel(lastPos), w, hgt, toV(contactRel), grow, tau, seed);
			m.submit(c.ps, c.col);
		}

		/**
		 * Coque de glace facettée autour d'une créature (base base, largeur w, hauteur hh) : prisme irrégulier à 9 côtés sur 4
		 * étages, sommet taillé, cristaux qui dépassent. La glace s'étend depuis le point de contact : chaque facette apparaît
		 * (en grandissant depuis son centre) quand le front de gel l'atteint. tau >= 0 : la statue se brise (les facettes
		 * volent) ou fond (elles glissent et rétrécissent).
		 */
		void shell(HieMesh.Mesh m, Vector3f base, float w, float hh, Vector3f contact, float grow, float tau, int seed) {
			int n = 9, levels = 4;
			float R = w * 0.5F + 0.24F;
			float H = hh + 0.22F;
			Vector3f[][] P = new Vector3f[levels + 1][n];
			for (int j = 0; j <= levels; j++) {
				float y = H * j / levels + (j > 0 && j < levels ? 0.08F * signed(seed, j) : 0);
				float rj = R * (j == levels ? 0.78F : j == 0 ? 1.05F : 1.0F);
				for (int i = 0; i < n; i++) {
					float a = (i + 0.35F * signed(seed, 100 + j * n + i) + 0.5F * (j % 2)) * Mth.TWO_PI / n;
					float r = rj * (0.86F + 0.28F * hash(seed, 200 + j * n + i));
					P[j][i] = new Vector3f(base).add(Mth.cos(a) * r, y, Mth.sin(a) * r);
				}
			}
			Vector3f apex = new Vector3f(base).add(0.08F * signed(seed, 5), H + 0.28F + 0.2F * hash(seed, 6), 0.08F * signed(seed, 7));
			Vector3f axis = new Vector3f(base).add(0, H * 0.5F, 0);
			Vector3f cont = new Vector3f(base).add(contact);
			// distance de chaque facette au contact : le front de gel les gagne une à une
			List<Vector3f[]> faces = new ArrayList<>();
			for (int j = 0; j < levels; j++) {
				for (int i = 0; i < n; i++) {
					int i2 = (i + 1) % n;
					faces.add(new Vector3f[] {P[j][i], P[j][i2], P[j + 1][i2]});
					faces.add(new Vector3f[] {P[j][i], P[j + 1][i2], P[j + 1][i]});
				}
			}
			for (int i = 0; i < n; i++) {
				faces.add(new Vector3f[] {P[levels][i], P[levels][(i + 1) % n], apex});
			}
			float maxD = 0.01F;
			float[] dist = new float[faces.size()];
			for (int k = 0; k < faces.size(); k++) {
				Vector3f[] f = faces.get(k);
				Vector3f cen = new Vector3f(f[0]).add(f[1]).add(f[2]).div(3.0F);
				dist[k] = cen.distance(cont);
				maxD = Math.max(maxD, dist[k]);
			}
			for (int k = 0; k < faces.size(); k++) {
				Vector3f[] f = faces.get(k);
				float th = dist[k] / maxD * 0.85F;
				float sc = Mth.clamp((grow - th) * 6.0F, 0.0F, 1.0F);
				if (sc <= 0.0F) {
					continue;
				}
				Vector3f cen = new Vector3f(f[0]).add(f[1]).add(f[2]).div(3.0F);
				Vector3f out = new Vector3f(cen).sub(axis);
				Vector3f[] q = new Vector3f[3];
				for (int v = 0; v < 3; v++) {
					q[v] = new Vector3f(f[v]).sub(cen).mul(sc);
				}
				Vector3f off = new Vector3f();
				if (tau >= 0) {
					if (shatter) {
						// la statue vole en éclats : chaque facette part de son côté en tournoyant
						Vector3f vel = new Vector3f(out).normalize().mul(0.11F + 0.08F * hash(seed, 300 + k)).add(0, 0.08F + 0.06F * hash(seed, 400 + k), 0);
						off.set(vel).mul(tau).add(0, -0.022F * tau * tau, 0);
						Vector3f ax = new Vector3f(out).cross(0, 1, 0);
						if (ax.lengthSquared() < 1.0E-6F) {
							ax.set(1, 0, 0);
						}
						Quaternionf rot = new Quaternionf().fromAxisAngleRad(ax.normalize(), tau * (0.25F + 0.2F * hash(seed, 500 + k)));
						for (Vector3f v : q) {
							rot.transform(v);
						}
					} else {
						// la glace fond : les facettes glissent vers le bas et rétrécissent
						float melt = sm(tau / HieTimes.ENCASE_BREAK);
						off.set(0, -0.6F * melt * (0.5F + hash(seed, 600 + k)), 0);
						for (Vector3f v : q) {
							v.mul(1.0F - 0.7F * melt);
						}
					}
				}
				for (Vector3f v : q) {
					v.add(cen).add(off);
				}
				Vector3f outF = new Vector3f(out);
				m.tri(q[0], q[1], q[2], outF, 1.0F, 1.0F);
				// face intérieure (la glace a de l'épaisseur : on voit la créature à travers deux parois)
				if (tau < 0) {
					m.tri(q[2], q[1], q[0], new Vector3f(outF).negate(), 1.0F, 0.55F);
				}
			}
			// cristaux qui dépassent de la statue (en haut et sur les flancs), dernière chose à pousser
			if (tau < 0 && grow > 0.8F) {
				float k = easeOutBack((grow - 0.8F) / 0.2F);
				for (int i = 0; i < 4; i++) {
					float a = hash(seed, 700 + i) * Mth.TWO_PI;
					float y = H * (0.45F + 0.55F * hash(seed, 710 + i));
					Vector3f root = new Vector3f(base).add(Mth.cos(a) * R * 0.8F, y, Mth.sin(a) * R * 0.8F);
					Vector3f d = new Vector3f(Mth.cos(a), 0.9F + 0.6F * hash(seed, 720 + i), Mth.sin(a)).normalize();
					float len = (0.35F + 0.45F * hash(seed, 730 + i)) * k;
					HieMesh.crystal(m, root, plus(root, d, len), 0.07F + 0.05F * hash(seed, 740 + i), 5, seed + i, 1.0F, 1.0F);
				}
			}
		}
	}

	// ================================================================== champ de cristaux (Ice Age, raté d'Ice Time, explosion du faisan)

	/** Un cristal qui jaillit : base (monde), direction, longueur, rayon, âge de sa sortie, nombre de cristaux de la grappe. */
	record Spike(Vec3 base, Vector3f dir, float len, float r, float t0, int seed, int cluster) {}

	static final class SpikeField extends Fx {
		final List<Spike> spikes = new ArrayList<>();
		final int owner;
		final Vec3 center;
		/** Début de la fonte, durée de la fonte. */
		float meltAt, meltDur;
		/** Temps de pousse d'un cristal. */
		float growTicks = 4.0F;

		SpikeField(double now, Vec3 center, int owner, float life) {
			super(now, life, 0);
			this.center = center;
			this.owner = owner;
			this.meltAt = life - 20;
			this.meltDur = 20;
		}

		/** Ice Age (ou zone gelée du faisan) : pics et crêtes sur toute la zone, qui jaillissent au passage du front. */
		static SpikeField wave(ClientLevel level, double now, Vec3 center, float radius, float speed, int owner, int seed, int ticks) {
			SpikeField f = new SpikeField(now, center, owner, ticks + 2);
			f.meltAt = ticks - 26;
			f.meltDur = 26;
			float v = Math.max(0.1F, speed);
			// couronne de grands cristaux autour du point de départ
			int crown = radius > 20 ? 8 : 5;
			for (int k = 0; k < crown; k++) {
				float a = (k + 0.4F * signed(seed, k)) * Mth.TWO_PI / crown;
				float d = 1.9F + 0.8F * hash(seed, 10 + k);
				f.addGround(level, center, a, d, (1.4F + 1.3F * hash(seed, 20 + k)) * (radius > 20 ? 1.0F : 0.75F), 0.55F, d / v, seed * 13 + k, 3);
			}
			// champ : anneaux de plus en plus espacés, pics inclinés vers l'extérieur, quelques très grands
			int k = 100;
			for (float d = 3.2F; d <= radius; d += 1.7F + d * 0.035F) {
				float spacing = 2.6F + d * 0.07F;
				int count = Math.max(5, Math.round(Mth.TWO_PI * d / spacing));
				for (int i = 0; i < count; i++, k++) {
					if (hash(seed, k) < 0.14F) {
						continue;
					}
					float a = (i + 0.7F * signed(seed, k + 5000)) * Mth.TWO_PI / count;
					float dd = d + 0.8F * signed(seed, k + 9000);
					float big = hash(seed, k + 13000);
					float len = (0.55F + 1.5F * big * big) * (1.15F - 0.45F * dd / radius) + (big > 0.95F ? 2.2F : 0.0F);
					float tilt = 0.2F + 0.45F * hash(seed, k + 17000);
					f.addGround(level, center, a, dd, len, tilt, dd / v, seed * 7 + k, 1 + (int) (hash(seed, k + 21000) * 2.6F));
				}
			}
			return f;
		}

		/** Préparation de l'Ice Age : cristaux qui poussent autour de la main posée au sol. */
		static SpikeField prep(ClientLevel level, double now, Vec3 feet, Vec3 look, int owner, int ticks) {
			SpikeField f = new SpikeField(now, feet, owner, ticks + 22);
			f.meltAt = ticks;
			f.meltDur = 20;
			f.growTicks = 6.0F;
			Vec3 hand = feet.add(new Vec3(look.x, 0, look.z).normalize().scale(0.75));
			int seed = (int) now * 31 + owner;
			for (int k = 0; k < 12; k++) {
				float a = hash(seed, k) * Mth.TWO_PI;
				float d = 0.25F + 1.35F * (k / 12.0F);
				f.addGround(level, hand, a, d, 0.25F + 0.55F * hash(seed, 50 + k) * (1.0F - k / 20.0F), 0.5F, k * 0.9F, seed + k, 2);
			}
			return f;
		}

		/** Raté d'Ice Time : éventail de cristaux qui jaillissent du sol devant la main. */
		static SpikeField fan(ClientLevel level, double now, Vec3 at, Vec3 dir, float len, int owner, int ticks) {
			SpikeField f = new SpikeField(now, at, owner, ticks + 2);
			f.meltAt = ticks - 16;
			f.meltDur = 16;
			float base = (float) Math.atan2(dir.z, dir.x);
			int seed = (int) now * 17 + owner;
			int k = 0;
			for (float d = 0.7F; d <= len; d += 0.75F) {
				float half = 0.9F * Math.min(1.0F, d / 2.0F);
				int count = 1 + (int) (d * 0.7F);
				for (int i = 0; i < count; i++, k++) {
					float a = base + (count == 1 ? 0 : (i / (float) (count - 1) - 0.5F) * 2.0F * half) + 0.15F * signed(seed, k);
					float l = (0.35F + 0.25F * d) * (0.7F + 0.6F * hash(seed, 100 + k));
					f.addGround(level, at, a, d, l, 0.55F, d / 1.4F, seed + k, 1 + (int) (hash(seed, 200 + k) * 2.2F));
				}
			}
			return f;
		}

		/** Impact du Pheasant Beak : grands cristaux qui jaillissent en étoile du point d'impact (une explosion gelée). */
		static SpikeField burst(ClientLevel level, double now, Vec3 at, Vec3 dir, float scale, int owner) {
			SpikeField f = new SpikeField(now, at, owner, 48);
			f.meltAt = 30;
			f.meltDur = 18;
			f.growTicks = 3.0F;
			int seed = (int) now * 13 + owner;
			int n = 12 + (int) (scale * 2);
			Vector3f back = toV(dir).normalize().negate();
			for (int k = 0; k < n; k++) {
				// directions sur une sphère, plutôt vers le haut et vers l'arrière du vol
				float z = -0.25F + 1.25F * hash(seed, k);
				float a = hash(seed, 100 + k) * Mth.TWO_PI;
				float rr = Mth.sqrt(Math.max(0.0F, 1 - Math.min(1, z) * Math.min(1, z)));
				Vector3f d = new Vector3f(Mth.cos(a) * rr, Math.min(1, z), Mth.sin(a) * rr).add(new Vector3f(back).mul(0.35F)).normalize();
				float len = (1.6F + 2.2F * hash(seed, 200 + k)) * (0.55F + 0.45F * scale / 3.8F) * 1.6F;
				Vec3 b = at.add(d.x * 0.4, d.y * 0.4 - 0.3, d.z * 0.4);
				f.spikes.add(new Spike(b, d, len, len * 0.16F + 0.12F, hash(seed, 300 + k) * 2.0F, seed + k, 2));
			}
			return f;
		}

		/** Ajoute un cristal posé au sol à l'angle a et à la distance d du centre (incliné de tilt vers l'extérieur). */
		void addGround(ClientLevel level, Vec3 c, float a, float d, float len, float tilt, float t0, int seed, int cluster) {
			double x = c.x + Mth.cos(a) * d, z = c.z + Mth.sin(a) * d;
			double gy = groundY(level, x, c.y, z, 4, 8);
			if (Double.isNaN(gy)) {
				return;
			}
			Vector3f out = new Vector3f(Mth.cos(a), 0, Mth.sin(a));
			Vector3f dir = new Vector3f(out).mul(Mth.sin(tilt)).add(0, Mth.cos(tilt), 0).normalize();
			spikes.add(new Spike(new Vec3(x, gy - 0.22, z), dir, len, len * 0.2F + 0.08F, t0, seed, cluster));
		}

		@Override
		void render(Ctx c, float age) {
			if (spikes.isEmpty()) {
				return;
			}
			HieMesh.Mesh m = c.mesh(center, owner, age);
			float melt = meltDur <= 0 ? 1 : 1.0F - sm((age - meltAt) / meltDur);
			if (melt <= 0.01F) {
				return;
			}
			for (Spike s : spikes) {
				float g = easeOutBack((age - s.t0()) / growTicks);
				if (g <= 0.01F) {
					continue;
				}
				Vector3f b = c.rel(s.base());
				float dist = b.length();
				if (dist > 120 || (dist > 70 && s.len() < 1.2F)) {
					continue;
				}
				m.lod = dist > 45 ? 0.55F : 1.0F;
				float l = s.len() * g * melt;
				// en fondant, le cristal s'enfonce un peu
				Vector3f base = new Vector3f(b).add(0, -0.25F * (1 - melt), 0);
				HieMesh.crystal(m, base, plus(base, s.dir(), l), s.r() * Math.min(1.0F, 0.4F + g) * (0.6F + 0.4F * melt), 6, s.seed(), 1.0F, 1.0F);
				for (int k = 1; k < s.cluster() && dist < 60; k++) {
					// petits cristaux autour du grand : la glace pousse en grappes
					float a = hash(s.seed(), 40 + k) * Mth.TWO_PI;
					Vector3f side = new Vector3f(Mth.cos(a), 0, Mth.sin(a));
					Vector3f d2 = new Vector3f(s.dir()).add(new Vector3f(side).mul(0.55F + 0.3F * hash(s.seed(), 50 + k))).normalize();
					Vector3f b2 = plus(base, side, s.r() * 0.9F);
					float l2 = l * (0.4F + 0.3F * hash(s.seed(), 60 + k));
					HieMesh.crystal(m, b2, plus(b2, d2, l2), s.r() * 0.6F, 5, s.seed() + k * 11, 1.0F, 1.0F);
				}
			}
			m.submit(c.ps, c.col);
		}
	}

	// ================================================================== éclats qui volent

	static final class Shards extends Fx {
		final int owner;
		final int n;
		final float[] px, py, pz, vx, vy, vz, size, spin;
		final Vector3f[] axis;
		final boolean[] landed;
		final int seed;
		float lastAge = 0;

		/** kind : 1 faisan, 2 charge annulée, 3 contact d'Ice Time, 4 lance, 5 statue brisée (seulement pour varier les formes). */
		Shards(ClientLevel level, double now, Vec3 at, Vec3 dir, float size0, int count, int owner, int kind) {
			super(now, 30, 0);
			this.owner = owner;
			this.n = count;
			this.seed = (int) now * 97 + kind * 1013 + (int) (at.x * 7) + (int) (at.z * 13);
			px = new float[n];
			py = new float[n];
			pz = new float[n];
			vx = new float[n];
			vy = new float[n];
			vz = new float[n];
			size = new float[n];
			spin = new float[n];
			axis = new Vector3f[n];
			landed = new boolean[n];
			Vector3f d = toV(dir);
			float dl = d.length();
			if (dl > 1.0E-4F) {
				d.div(dl);
			}
			for (int i = 0; i < n; i++) {
				px[i] = (float) at.x + 0.25F * size0 * signed(seed, i);
				py[i] = (float) at.y + 0.25F * size0 * signed(seed, 100 + i);
				pz[i] = (float) at.z + 0.25F * size0 * signed(seed, 200 + i);
				float sp = (0.12F + 0.22F * hash(seed, 300 + i)) * (0.7F + 0.3F * size0);
				vx[i] = d.x * 0.18F + signed(seed, 400 + i) * sp;
				vy[i] = d.y * 0.18F + Math.abs(signed(seed, 500 + i)) * sp + 0.08F;
				vz[i] = d.z * 0.18F + signed(seed, 600 + i) * sp;
				size[i] = (0.06F + 0.14F * hash(seed, 700 + i)) * (0.6F + 0.4F * size0);
				spin[i] = 0.2F + 0.5F * hash(seed, 800 + i);
				axis[i] = new Vector3f(signed(seed, 900 + i), signed(seed, 1000 + i), signed(seed, 1100 + i));
				if (axis[i].lengthSquared() < 1.0E-4F) {
					axis[i].set(0, 1, 0);
				}
				axis[i].normalize();
			}
		}

		@Override
		void tick(ClientLevel level, float age) {
			BlockPos.MutableBlockPos bp = new BlockPos.MutableBlockPos();
			for (int i = 0; i < n; i++) {
				if (landed[i]) {
					continue;
				}
				float nx = px[i] + vx[i], ny = py[i] + vy[i], nz = pz[i] + vz[i];
				bp.set(Mth.floor(nx), Mth.floor(ny - size[i] * 0.5F), Mth.floor(nz));
				if (!level.getBlockState(bp).getCollisionShape(level, bp).isEmpty()) {
					landed[i] = true;   // l'éclat retombe et reste au sol
					py[i] = Math.max(py[i], bp.getY() + 1.0F + size[i] * 0.3F);
					continue;
				}
				px[i] = nx;
				py[i] = ny;
				pz[i] = nz;
				vx[i] *= 0.96F;
				vz[i] *= 0.96F;
				vy[i] = vy[i] * 0.96F - 0.045F;
			}
			lastAge = age;
		}

		@Override
		void render(Ctx c, float age) {
			HieMesh.Mesh m = c.mesh(new Vec3(px[0], py[0], pz[0]), owner, age);
			float fade = 1.0F - sm((age - (life - 8)) / 8.0F);
			if (fade <= 0.02F) {
				return;
			}
			float k = Mth.clamp(age - lastAge, 0.0F, 1.0F);
			for (int i = 0; i < n; i++) {
				float x = px[i], y = py[i], z = pz[i];
				if (!landed[i]) {
					x += vx[i] * k;
					y += vy[i] * k;
					z += vz[i] * k;
				}
				Vector3f cc = new Vector3f((float) (x - c.cam.x), (float) (y - c.cam.y), (float) (z - c.cam.z));
				Quaternionf q = new Quaternionf().fromAxisAngleRad(axis[i], (landed[i] ? lastAge : age) * spin[i]);
				float s = size[i] * fade;
				HieMesh.chunk(m, cc, s, s * 1.5F, s * 0.8F, q, seed + i, 1.0F, 1.0F);
			}
			m.submit(c.ps, c.col);
		}
	}

	// ================================================================== C : Pheasant Beak

	static final class Pheasant extends Fx {
		final int owner;
		Vec3 prevPos, curPos;
		Vec3 prevDir, curDir;
		float prevScale, curScale, charge;
		boolean flying;
		float launchedAt = -1;
		double lastState;

		Pheasant(double now, int id, int owner) {
			super(now, 4, id);
			this.owner = owner;
		}

		void state(double now, Vec3 pos, Vec3 dir, float scale, float ch, boolean fly) {
			prevPos = curPos == null ? pos : curPos;
			prevDir = curDir == null ? dir : curDir;
			prevScale = curPos == null ? scale : curScale;
			curPos = pos;
			curDir = dir;
			curScale = scale;
			charge = ch;
			if (fly && !flying) {
				launchedAt = (float) (now - born);
			}
			flying = fly;
			lastState = now;
			life = (float) (now - born) + 4;
		}

		float flyAge(float age) {
			return launchedAt < 0 ? 0 : age - launchedAt;
		}

		@Override
		void render(Ctx c, float age) {
			if (curPos == null) {
				return;
			}
			float k = Mth.clamp((float) (c.level.getGameTime() + c.partial - lastState), 0.0F, 1.0F);
			Vec3 pos = prevPos.lerp(curPos, k);
			Vec3 dir = prevDir.lerp(curDir, k);
			float S = Mth.lerp(k, prevScale, curScale);
			if (dir.lengthSqr() < 1.0E-6 || S < 0.02F) {
				return;
			}
			boolean fp = c.firstPersonSelf(owner);
			if (fp && !flying) {
				// 1re personne : l'oiseau se tient un peu au-dessus du viseur pendant la charge
				pos = pos.add(0, S * 0.55, 0);
			}
			Vector3f[] fr = HieMesh.frame(toV(dir));
			float flap, spreadK, tailK;
			if (flying) {
				float t = flyAge(age);
				flap = 0.75F * Mth.sin(t * 0.62F) + 0.1F;
				spreadK = 1.0F;
				// la queue se déploie après l'envol
				tailK = 0.45F + 0.55F * sm(t / 6.0F);
			} else {
				// pendant la charge : ailes grandes ouvertes, frémissement lent
				flap = 0.32F + 0.1F * Mth.sin(age * 0.22F);
				spreadK = Math.min(1.0F, 0.5F + age / 16.0F);
				// queue repliée pendant la charge : elle ne doit pas passer derrière le lanceur
				tailK = 0.45F;
			}
			HieMesh.Mesh m = c.mesh(pos, owner, age);
			m.lod = c.rel(pos).length() > 50 ? 0.6F : 1.0F;
			bird(m, c.rel(pos), fr[0], fr[2], fr[1], S * HieTimes.C_SPAN / 3.0F, flap, spreadK, tailK, age, id, 1.0F);
			m.submit(c.ps, c.col);
		}
	}

	/**
	 * Le faisan de glace : centre c, repère f (avant), u (haut), s (droite), échelle S (envergure 3 S blocs). Corps et
	 * poitrail taillés, cou, tête, bec effilé, crête de trois plumes ; deux ailes (os de l'aile, rémiges primaires et
	 * secondaires, couvertures) qui battent (flap, radians ; le bout de l'aile suit avec un retard) ; longue queue de faisan
	 * à cinq plumes segmentées qui ondulent.
	 */
	static void bird(HieMesh.Mesh m, Vector3f c, Vector3f f, Vector3f u, Vector3f s, float S, float flap, float spreadK, float tailK, float t,
			int seed, float h) {
		// corps, poitrail, cou, tête
		HieMesh.gem(m, P(c, f, u, s, S, -0.05F, 0, 0), new Vector3f(f).mul(0.55F * S), new Vector3f(u).mul(0.24F * S), new Vector3f(s).mul(0.23F * S),
				9, 6, 0.07F, seed, h, 1.0F);
		HieMesh.gem(m, P(c, f, u, s, S, 0.27F, -0.05F, 0), new Vector3f(f).mul(0.3F * S), new Vector3f(u).mul(0.21F * S), new Vector3f(s).mul(0.2F * S),
				8, 5, 0.06F, seed + 1, h, 1.0F);
		HieMesh.prism(m, P(c, f, u, s, S, 0.38F, 0.06F, 0), P(c, f, u, s, S, 0.64F, 0.17F, 0), 0.115F * S, 0.08F * S, 6, 0.3F, h, 1.0F);
		HieMesh.gem(m, P(c, f, u, s, S, 0.7F, 0.18F, 0), new Vector3f(f).mul(0.16F * S), new Vector3f(u).mul(0.11F * S), new Vector3f(s).mul(0.1F * S),
				7, 4, 0.05F, seed + 2, h, 1.0F);
		HieMesh.crystal(m, P(c, f, u, s, S, 0.82F, 0.17F, 0), P(c, f, u, s, S, 1.08F, 0.12F, 0), 0.05F * S, 4, seed + 3, h, 1.0F);
		for (int k = -1; k <= 1; k++) {
			HieMesh.blade(m, P(c, f, u, s, S, 0.68F, 0.26F, 0.025F * k), P(c, f, u, s, S, 0.40F, 0.46F + 0.04F * (1 - Math.abs(k)), 0.07F * k),
					s, u, 0.035F * S, 0.012F * S, 0.35F, h, 1.0F);
		}
		// ailes
		for (int side = -1; side <= 1; side += 2) {
			Vector3f out = new Vector3f(s).mul(side);
			float th = (flap + 0.1F) * spreadK + (1 - spreadK) * 0.9F;
			float th2 = th + 0.45F * flap + 0.15F;
			Vector3f o1 = rotOut(out, u, th), u1 = rotUp(out, u, th);
			Vector3f o2 = rotOut(out, u, th2), u2 = rotUp(out, u, th2);
			Vector3f back = new Vector3f(f).negate();
			Vector3f sh = P(c, f, u, s, S, 0.15F, 0.1F, 0.16F * side);
			Vector3f el = new Vector3f(sh).add(new Vector3f(o1).mul(0.72F * S * spreadK)).add(new Vector3f(back).mul(0.1F * S));
			Vector3f tip = new Vector3f(el).add(new Vector3f(o2).mul(0.8F * S * spreadK)).add(new Vector3f(back).mul(0.3F * S));
			HieMesh.prism(m, sh, el, 0.075F * S, 0.055F * S, 5, 0.0F, h, 1.0F);
			HieMesh.prism(m, el, tip, 0.055F * S, 0.02F * S, 5, 0.0F, h, 1.0F);
			// rémiges primaires (main), de plus en plus longues et ouvertes vers le bout
			for (int k = 0; k < 7; k++) {
				float q = k / 6.0F;
				Vector3f root = new Vector3f(el).lerp(tip, q);
				float al = 0.2F + 0.75F * q;
				Vector3f d = new Vector3f(back).mul(Mth.cos(al)).add(new Vector3f(o2).mul(Mth.sin(al))).normalize();
				float len = (0.55F + 0.32F * q) * S;
				Vector3f ft = plus(root, d, len);
				Vector3f sd = new Vector3f(d).cross(u2).normalize();
				HieMesh.blade(m, root, ft, sd, u2, 0.075F * S, 0.018F * S, 0.3F, h, 1.0F);
			}
			// rémiges secondaires (bras)
			for (int k = 0; k < 6; k++) {
				float q = (k + 0.5F) / 6.0F;
				Vector3f root = new Vector3f(sh).lerp(el, q);
				float al = 0.05F + 0.15F * q;
				Vector3f d = new Vector3f(back).mul(Mth.cos(al)).add(new Vector3f(o1).mul(Mth.sin(al))).normalize();
				float len = (0.5F + 0.08F * q) * S;
				Vector3f sd = new Vector3f(d).cross(u1).normalize();
				HieMesh.blade(m, root, plus(root, d, len), sd, u1, 0.08F * S, 0.018F * S, 0.3F, h, 1.0F);
			}
			// couvertures (petites plumes par-dessus)
			for (int k = 0; k < 5; k++) {
				float q = (k + 0.5F) / 5.0F;
				Vector3f root = plus(new Vector3f(sh).lerp(tip, q * 0.75F), u1, 0.03F * S);
				Vector3f d = new Vector3f(back).add(new Vector3f(o1).mul(0.25F)).normalize();
				Vector3f sd = new Vector3f(d).cross(u1).normalize();
				HieMesh.blade(m, root, plus(root, d, 0.3F * S), sd, u1, 0.07F * S, 0.02F * S, 0.35F, h, 1.0F);
			}
		}
		// queue de faisan : cinq longues plumes segmentées qui ondulent
		float[] lens = {1.7F, 2.05F, 2.45F, 2.05F, 1.7F};
		for (int k = 0; k < 5; k++) {
			float yawK = (k - 2) * 0.13F;
			Vector3f d0 = new Vector3f(f).negate().mul(Mth.cos(yawK)).add(new Vector3f(s).mul(Mth.sin(yawK))).normalize();
			Vector3f prev = P(c, f, u, s, S, -0.52F, 0.02F, 0.03F * (k - 2));
			int segs = 5;
			for (int g = 0; g < segs; g++) {
				float q1 = (g + 1) / (float) segs;
				float wave = 0.09F * Mth.sin(t * 0.25F + k * 0.9F + q1 * 3.2F) * q1;
				float droop = -0.12F * q1 + 0.05F * q1 * q1;
				Vector3f next = new Vector3f(c).add(new Vector3f(d0).mul((0.52F + lens[k] * tailK * q1) * S)).add(new Vector3f(u).mul((droop + wave) * S))
						.add(new Vector3f(f).mul(0.05F * S));
				Vector3f sd = new Vector3f(next).sub(prev).cross(u);
				if (sd.lengthSquared() < 1.0E-8F) {
					sd.set(s);
				}
				sd.normalize();
				float w = (0.085F - 0.055F * q1) * S;
				HieMesh.blade(m, prev, next, sd, u, w, 0.015F * S, 0.5F, h, 1.0F);
				prev = next;
			}
		}
	}

	private static Vector3f P(Vector3f c, Vector3f f, Vector3f u, Vector3f s, float S, float x, float y, float z) {
		return new Vector3f(c).add(new Vector3f(f).mul(x * S)).add(new Vector3f(u).mul(y * S)).add(new Vector3f(s).mul(z * S));
	}

	/** Aile levée de th radians : la direction « vers l'extérieur » tourne vers le haut. */
	private static Vector3f rotOut(Vector3f out, Vector3f up, float th) {
		return new Vector3f(out).mul(Mth.cos(th)).add(new Vector3f(up).mul(Mth.sin(th)));
	}

	private static Vector3f rotUp(Vector3f out, Vector3f up, float th) {
		return new Vector3f(up).mul(Mth.cos(th)).sub(new Vector3f(out).mul(Mth.sin(th)));
	}
}
