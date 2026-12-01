package minepiece.noah.client.mochi;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.ability.mochi.MochiTimes;
import minepiece.noah.client.WadoShake;
import minepiece.noah.client.gura.GuraMesh;
import minepiece.noah.client.haki.buso.BusoVisual;
import minepiece.noah.haki.BusoTimeline;
import minepiece.noah.network.MochiFxPayload;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import static minepiece.noah.client.mochi.MochiMesh.easeIn;
import static minepiece.noah.client.mochi.MochiMesh.easeOut;
import static minepiece.noah.client.mochi.MochiMesh.easeOutBack;
import static minepiece.noah.client.mochi.MochiMesh.sm;

/**
 * Effets 3D du Mochi Mochi no Mi, côté client (aucune entité) : le serveur envoie chaque technique (MochiFxPayload), ici
 * on anime la pâte avec les durées partagées (MochiTimes) :
 *  - Z Poing de Mochi : le mochi enveloppe le bras et forme un poing géant, le bras élastique se propulse, le poing
 *    s'aplatit à l'impact (onde de choc, projections), puis tout se rétracte et fond ;
 *  - C Fusillade : anneaux de mochi épais qui se forment et respirent, poings armés à l'intérieur, rafale de poings dont
 *    les bras traversent les anneaux (chaque anneau réagit à son coup), grand anneau et poing géant final ;
 *  - X Rivière : nappe de mochi qui épouse le terrain, bourrelet au front, vagues, filaments qui s'étirent et cassent,
 *    pointes qui surgissent, bras qui s'enroulent autour des ennemis, masses qui les projettent ;
 *  - V Buzz Cut : le bras part comme un coup de poing, le poing reste collé à l'ennemi et gonfle en masse hérissée, trois
 *    tours à plat en lasso (seul le mochi tourne, de plus en plus vite et de plus en plus loin), montée jusqu'à la
 *    verticale haut dans le ciel (la cible est déplacée en douceur sur la trajectoire partagée), coup de marteau bras raide,
 *    écrasement au fond d'un vrai cratère (bord soulevé, roches, dôme et anneaux d'onde de choc), rétraction ;
 *  - mochi collé sur les ennemis, éclaboussures du passif.
 * Haki de l'Armement : le poids Haki des parties offensives (poings, masses, bras qui saisissent) est multiplié par la
 * couverture synchronisée du lanceur (BusoVisual), lue à chaque image : le noir suit le Haki, sans clignotement.
 */
public final class MochiFx {
	private static final List<Fx> EFFECTS = new ArrayList<>();
	private static final List<Fx> PENDING = new ArrayList<>();
	private static final Map<Integer, Fx> BY_ID = new HashMap<>();
	private static final Map<Integer, Float> LAST_HAKI = new HashMap<>();
	private static final int MAX_EFFECTS = 260;

	private MochiFx() {}

	// ================================================================== contexte d'une image

	static final class Ctx {
		final PoseStack ps;
		final SubmitNodeCollector col;
		final Vec3 cam;
		final Vector3f camF;
		final ClientLevel level;
		final float partial;

		Ctx(PoseStack ps, SubmitNodeCollector col, Vec3 cam, ClientLevel level, float partial) {
			this.ps = ps;
			this.col = col;
			this.cam = cam;
			this.camF = new Vector3f((float) cam.x, (float) cam.y, (float) cam.z);
			this.level = level;
			this.partial = partial;
		}

		Vector3f rel(Vec3 w) {
			return new Vector3f((float) (w.x - cam.x), (float) (w.y - cam.y), (float) (w.z - cam.z));
		}

		Vec3 world(Vector3f r) {
			return new Vec3(r.x + cam.x, r.y + cam.y, r.z + cam.z);
		}

		int light(Vec3 at) {
			return MochiFx.light(level, at);
		}

		Entity entity(int id) {
			return id < 0 ? null : level.getEntity(id);
		}

		Vec3 pos(int id) {
			Entity e = entity(id);
			return e == null ? null : e.getPosition(partial);
		}

		Vec3 center(int id) {
			Entity e = entity(id);
			return e == null || !e.isAlive() ? null : e.getPosition(partial).add(0, e.getBbHeight() * 0.5, 0);
		}

		/** Vrai si l'entité id est le joueur local vu en 1re personne. */
		boolean firstPersonSelf(int id) {
			Minecraft mc = Minecraft.getInstance();
			return mc.player != null && mc.player.getId() == id && mc.options.getCameraType() == CameraType.FIRST_PERSON;
		}

		MochiMesh.Mesh mesh(Vec3 at, int owner, float age) {
			return new MochiMesh.Mesh(light(at), haki(level, owner, partial), age, camF);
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

	/** Épaule du lanceur (côté side : +1 droite) ; en 1re personne, en bas à droite de l'écran. */
	static Vec3 shoulder(Ctx c, int owner, float side, Vec3 facing) {
		Entity e = c.entity(owner);
		if (e == null) {
			return null;
		}
		if (c.firstPersonSelf(owner)) {
			Vec3 eye = e.getEyePosition(c.partial);
			Vec3 look = e.getViewVector(c.partial);
			Vec3 right = new Vec3(-look.z, 0, look.x);
			right = right.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : right.normalize();
			Vec3 up = right.cross(look).normalize();
			return eye.add(right.scale(side * 0.5)).add(up.scale(-0.42)).add(look.scale(0.4));
		}
		Vec3 feet = e.getPosition(c.partial);
		Vec3 fwd;
		if (facing != null && new Vec3(facing.x - feet.x, 0, facing.z - feet.z).lengthSqr() > 0.09) {
			fwd = new Vec3(facing.x - feet.x, 0, facing.z - feet.z).normalize();
		} else {
			float yaw = e instanceof LivingEntity le ? Mth.rotLerp(c.partial, le.yBodyRotO, le.yBodyRot) : e.getViewYRot(c.partial);
			fwd = MochiTimes.forward(yaw);
		}
		Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
		return feet.add(0, 1.38 * (e.getBbHeight() / 1.8), 0).add(right.scale(side * 0.36)).add(fwd.scale(0.08));
	}

	// ================================================================== réception, boucle

	public static void receive(MochiFxPayload p) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return;
		}
		double now = level.getGameTime();
		Vec3 pos = new Vec3(p.x(), p.y(), p.z());
		Vec3 v = new Vec3(p.vx(), p.vy(), p.vz());
		switch (p.kind()) {
			case MochiFxPayload.PUNCH -> add(new Punch(now, p.id(), pos, p.a(), p.owner(), p.target(), p.ticks()));
			case MochiFxPayload.IMPACT -> {
				int mode = Math.round(p.b());
				add(new Impact(now, pos, v, p.a(), mode, p.owner(), p.ticks()));
				if (mode == 0) {
					shake(pos, p.a());
				} else if (mode == 1 || mode == 4 || mode == 6) {
					shakeLight(pos, p.a());   // écrasement de Buzz Cut : très légère secousse
				}
				if (mode >= 4) {
					// écrasement de Buzz Cut : bord du cratère, roches, dôme d'onde de choc (6 / 7 : un vrai cratère est creusé)
					add(new Crater(level, now, pos, p.a(), p.owner(), mode >= 6));
				}
			}
			case MochiFxPayload.FUSILLADE -> add(new Fusillade(now, p.id(), pos, p.owner(), p.target(), p.ticks()));
			case MochiFxPayload.VPUNCH -> {
				if (BY_ID.get(p.id()) instanceof Fusillade f) {
					f.punch(level, now, (int) p.a(), pos, p.target(), p.b() > 0.5F);
				}
			}
			case MochiFxPayload.RIVER -> add(new River(now, p.id(), pos, v, p.a(), p.b(), p.owner(), p.ticks()));
			case MochiFxPayload.GRAB -> {
				if (BY_ID.get(p.id()) instanceof River r) {
					r.grabs.add(new River.Hold(p.target(), pos, p.a(), p.b(), (float) (now - r.born), p.ticks()));
				}
			}
			case MochiFxPayload.RSLAM -> {
				if (BY_ID.get(p.id()) instanceof River r) {
					r.slams.add(new River.Hold(p.target(), pos, p.a(), p.b(), (float) (now - r.born), p.ticks()));
				}
			}
			case MochiFxPayload.BUZZ -> add(new Buzz(now, p.id(), pos, v, p.owner(), p.ticks()));
			case MochiFxPayload.BUZZ_REACH -> {
				if (BY_ID.get(p.id()) instanceof Buzz b) {
					b.reach((float) (now - b.born), pos, p.target());
				}
			}
			case MochiFxPayload.BUZZ_GRAB -> {
				if (BY_ID.get(p.id()) instanceof Buzz b) {
					b.grab(level, (float) (now - b.born), p.target(), pos, v, p.a(), p.b(), p.ticks() / 1000.0);
				}
			}
			case MochiFxPayload.BUZZ_END -> {
				if (BY_ID.get(p.id()) instanceof Buzz b) {
					b.end((float) (now - b.born));
				}
			}
			case MochiFxPayload.STICK -> add(new Stick(now, p.target(), p.a(), p.b() > 0.5F, p.ticks()));
			case MochiFxPayload.SPLAT -> add(new Splat(now, pos, v, p.a(), p.b() > 0.5F, p.ticks(), p.owner()));
			default -> {}
		}
	}

	/** Légère secousse de la caméra pour les joueurs proches d'un gros impact. */
	private static void shake(Vec3 at, float size) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || size < 0.6F) {
			return;
		}
		double d = mc.player.position().distanceTo(at);
		if (d < 6.0 + size * 6.0) {
			WadoShake.start((int) (4 + size * 2.2F), size >= 2.0F ? 3 : size >= 1.0F ? 2 : 1);
		}
	}

	/** Très légère secousse (écrasement de Buzz Cut) pour les joueurs proches. */
	private static void shakeLight(Vec3 at, float size) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null && mc.player.position().distanceTo(at) < 8.0 + size * 5.0) {
			WadoShake.start(12, 2);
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

	/**
	 * Pose de Buzz Cut du joueur owner pour le modèle (phase B_*, avancement k dans la phase, lacet du corps en degrés ou
	 * NaN, bras droit remplacé par le mochi), null s'il n'y a pas de Buzz Cut en cours.
	 */
	public record BuzzPose(int phase, float k, float yaw, boolean hideArm) {}

	public static final int B_PREP = 0, B_REACH = 1, B_PULL = 2, B_SPIN = 3, B_LIFT = 4, B_HOLD = 5, B_SMASH = 6, B_IMPACT = 7, B_RETRACT = 8,
			B_END = 9, B_STICK = 10;

	public static BuzzPose buzzPose(int owner, float partial) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return null;
		}
		Buzz best = null;
		for (Fx fx : EFFECTS) {
			if (fx instanceof Buzz b && b.owner == owner) {
				float age = (float) (level.getGameTime() + partial - b.born);
				if (age >= 0 && age <= b.life && (best == null || b.born > best.born)) {
					best = b;
				}
			}
		}
		if (best == null) {
			return null;
		}
		return best.pose((float) (level.getGameTime() + partial - best.born));
	}

	/** Vrai si l'entité id est tenue au bout de la masse de Buzz Cut (le mochi collé aux pieds n'est pas dessiné). */
	static boolean heldByBuzz(int id, float partial) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return false;
		}
		for (Fx fx : EFFECTS) {
			if (fx instanceof Buzz b && b.target == id && b.path != null && b.endAge < 0) {
				float tau = (float) (level.getGameTime() + partial - b.born) - b.grabAge;
				if (tau >= 0 && tau < MochiTimes.C_RELEASE + 2) {
					return true;
				}
			}
		}
		return false;
	}

	/** Vrai si le bras droit du joueur owner est remplacé par le mochi de Buzz Cut (bras du modèle et de la 1re personne cachés). */
	public static boolean hidesArm(int owner, float partial) {
		BuzzPose p = buzzPose(owner, partial);
		return p != null && p.hideArm();
	}

	// ------------------------------------------------------------------ petits outils vectoriels (copies, jamais en place)

	static Vector3f plus(Vector3f a, Vector3f b, float k) {
		return new Vector3f(b).mul(k).add(a);
	}

	static Vector3f mix(Vector3f a, Vector3f b, float t) {
		return new Vector3f(a).lerp(b, t);
	}

	static Vector3f norm(Vector3f a) {
		Vector3f n = new Vector3f(a);
		return n.lengthSquared() < 1.0E-10F ? n.set(0, 1, 0) : n.normalize();
	}

	static final Vector3f UP = new Vector3f(0, 1, 0);

	/** Début (0..1 le long du bras) de la transition vers le noir du Haki : seulement les zone derniers blocs avant le poing. */
	static float hakiStart(float len, float zone) {
		return Mth.clamp(1.0F - zone / Math.max(0.1F, len), 0.25F, 0.85F);
	}

	// ================================================================== Z : Poing de Mochi

	static final class Punch extends Fx {
		final Vec3 end;
		final float S;
		final int owner, target;
		Vec3 lastSh, lastTgt;

		Punch(double now, int id, Vec3 end, float S, int owner, int target, int ticks) {
			super(now, ticks, id);
			this.end = end;
			this.S = S;
			this.owner = owner;
			this.target = target;
		}

		@Override
		void render(Ctx c, float age) {
			Vec3 tg = target >= 0 ? c.center(target) : null;
			if (tg != null && tg.distanceTo(end) < MochiTimes.Z_RANGE) {
				lastTgt = tg;
			}
			tg = lastTgt != null ? lastTgt : end;
			Vec3 sh = shoulder(c, owner, 1.0F, tg);
			if (sh == null) {
				sh = lastSh;
			} else {
				lastSh = sh;
			}
			if (sh == null) {
				return;
			}
			boolean fp = c.firstPersonSelf(owner);
			Vector3f A = c.rel(sh), B = c.rel(tg);
			Vector3f D = new Vector3f(B).sub(A);
			if (D.length() < 0.6F) {
				return;
			}
			Vector3f[] fr = MochiMesh.frame(D);
			Vector3f f = fr[0], s = fr[1], u = fr[2];
			final float W = MochiTimes.Z_WIND, L = MochiTimes.Z_LAUNCH, H = MochiTimes.Z_HOLD, R = MochiTimes.Z_RETRACT;
			float wind = sm(age / W);
			// le poing se forme devant l'épaule puis recule pour l'élan
			Vector3f cock = plus(plus(plus(A, f, (fp ? 1.2F : 0.0F) + S * 0.95F - 0.55F * wind), u, 0.45F * wind), s, fp ? 0.35F : 0.2F);
			// le devant du poing s'arrête sur la cible (il ne la traverse pas)
			Vector3f hit = plus(B, f, -(S * 0.72F + 0.3F));
			Vector3f fc;
			float scale = S, squash = 0, fade = 1, mass = 0;
			Vector3f lag = new Vector3f();
			if (age < W) {
				float k = age / W;
				scale = S * (0.15F + 0.85F * easeOutBack(Math.min(1.0F, k * 1.2F)));
				mass = 1.0F - sm((k - 0.25F) / 0.6F);   // masse de pâte qui gonfle autour du bras avant de devenir poing
				fc = cock;
			} else if (age < W + L) {
				float k = (age - W) / L;
				float e = easeOut(k) + 0.07F * Mth.sin(k * Mth.PI);
				fc = mix(cock, hit, e);
				float whip = 4.0F * k * (1.0F - k);
				lag = new Vector3f(u).mul(1.2F * whip).add(new Vector3f(s).mul(-0.8F * whip));
			} else if (age < W + L + H) {
				float k = (age - W - L) / H;
				squash = (1.0F - k) * (1.0F - k) * 0.95F;
				fc = plus(hit, f, S * 0.15F * squash);
				lag = new Vector3f(u).mul(0.25F * Mth.sin(k * Mth.PI * 3.0F) * (1.0F - k));
				scale = S * (1.0F + 0.05F * (1.0F - k));
			} else {
				float k = (age - W - L - H) / R;
				float back = sm(k);
				fc = mix(hit, plus(A, f, 0.9F), back);
				scale = S * (1.0F - 0.8F * sm((k - 0.2F) / 0.8F));
				fade = 1.0F - sm((k - 0.6F) / 0.4F);
				lag = new Vector3f(u).mul(0.9F * Mth.sin(k * Mth.PI)).add(new Vector3f(s).mul(0.6F * Mth.sin(k * Mth.PI)));
			}
			if (fade <= 0.02F) {
				return;
			}
			if (fp) {
				// 1re personne : poing réduit tant qu'il est près de la caméra (jamais sur le viseur)
				float dcam = fc.length();
				scale *= 0.5F + 0.5F * sm((dcam - 1.5F) / 5.0F);
			}
			MochiMesh.Mesh m = c.mesh(c.world(fc), owner, age);
			m.lod = fc.length() > 28.0F ? 0.6F : 1.0F;
			Vector3f fdir = norm(new Vector3f(fc).sub(A).add(new Vector3f(f).mul(2.0F)));
			Vector3f[] ff = MochiMesh.frame(fdir);
			Vector3f wr = MochiMesh.wrist(fc, ff[0], scale, squash);
			float len = A.distance(wr);
			float neck = Mth.clamp((len - 2.5F) / 12.0F, 0.0F, 0.45F);
			Vector3f ctrl = mix(A, wr, 0.5F).add(lag);
			float armR = (fp ? 0.16F : 0.38F) * fade;
			MochiMesh.arm(m, A, ctrl, wr, armR, 0.27F * scale * fade, neck, 0.0F, 1.0F, hakiStart(len, 2.6F), !fp, 0.1F);
			if (!fp) {
				MochiMesh.sphere(m, A, armR * 1.05F, 12, 8, 0.08F, 0.0F);
			}
			MochiMesh.fist(m, fc, ff[0], ff[2], new Vector3f(ff[1]).negate(), scale * fade, squash, 0.025F, 1.0F);
			if (mass > 0.02F) {
				// pâte qui gonfle et ondule autour de l'avant-bras puis se résorbe dans le poing
				float mr = S * 0.62F * mass * easeOutBack(Math.min(1.0F, age / 3.0F));
				MochiMesh.blob(m, mix(A, fc, 0.55F), new Vector3f(ff[0]).mul(mr * 1.2F), new Vector3f(ff[2]).mul(mr * 0.85F),
						new Vector3f(ff[1]).mul(mr * 0.85F), 14, 10, 1.0F, 0.16F, 0.5F, 0.5F);
			}
			m.submit(c.ps, c.col);
		}
	}

	// ================================================================== impact : onde de choc, projections, fissures

	static final class Impact extends Fx {
		final Vec3 at, dir;
		final float size;
		final boolean ground, stomp, dug;
		final int owner;
		final Vec3[] vel;
		final float[] rad;

		/** mode : 0 en l'air, 1 ou 3 au sol, 4 ou 5 écrasement de Buzz Cut (au sol, avec Crater), 6 ou 7 idem avec un vrai cratère creusé (pas de fissures dessinées par-dessus le trou), 2 pied planté (fissures et poussière seulement, pas de mochi). */
		Impact(double now, Vec3 at, Vec3 dir, float size, int mode, int owner, int ticks) {
			super(now, ticks, 0);
			this.at = at;
			this.dir = dir.lengthSqr() < 1.0E-6 ? new Vec3(0, 1, 0) : dir.normalize();
			this.size = size;
			this.ground = mode == 1 || mode == 3 || mode >= 4;
			this.dug = mode >= 6;
			this.stomp = mode == 2;
			this.owner = owner;
			int n = stomp ? 0 : ground ? 22 : size < 0.6F ? 4 : 11;
			vel = new Vec3[n];
			rad = new float[n];
			java.util.Random r = new java.util.Random(Double.doubleToLongBits(at.x * 31 + at.z) ^ (long) now);
			for (int i = 0; i < n; i++) {
				Vec3 rnd = new Vec3(r.nextGaussian(), r.nextGaussian(), r.nextGaussian()).normalize();
				Vec3 side = rnd.subtract(this.dir.scale(rnd.dot(this.dir))).normalize();
				Vec3 v = ground ? side.scale(0.22 + 0.22 * r.nextDouble()).add(0, 0.18 + 0.16 * r.nextDouble(), 0)
						: side.scale(0.16 + 0.14 * r.nextDouble()).add(this.dir.scale(-0.12 - 0.1 * r.nextDouble()));
				vel[i] = v.scale(ground ? 0.75 + size * 0.2 : 0.7 + size * 0.45);
				rad[i] = (0.07F + 0.08F * r.nextFloat()) * (ground ? 0.7F + size * 0.12F : 0.6F + size * 0.35F);
			}
		}

		@Override
		void render(Ctx c, float age) {
			Vector3f o = c.rel(at);
			Vector3f axis = new Vector3f((float) dir.x, (float) dir.y, (float) dir.z);
			float hk = haki(c.level, owner, c.partial);
			if (stomp) {
				// pied planté : le sol se fend, un petit anneau de poussière (pas de mochi)
				cracks(c, age, 0.0F);
				float wt = age / 8.0F;
				if (wt < 1.0F) {
					float wr = 0.4F + 2.2F * easeOut(wt);
					Vector3f wc = plus(o, axis, 0.08F);
					c.col.submitCustomGeometry(c.ps, RenderTypes.entityTranslucent(MochiMesh.WAVE), (pose, vc) ->
							GuraMesh.ring(vc, pose, wc, axis, wr * 0.5F, wr, GuraMesh.argb(0.55F * (1.0F - sm(wt)), 0xB8A890), 40, 0, 0.06F, age));
				}
				return;
			}
			MochiMesh.Mesh m = c.mesh(at.add(dir.scale(-0.5)), owner, age);
			// langues de mochi projetées tout autour du point d'impact : jaillissent, s'étirent, se rétractent
			float tl = size * (0.25F + 0.45F * easeOut(age / 4.0F)) * (1.0F - sm((age - 4.0F) / 7.0F));
			if (tl > 0.05F) {
				Vector3f e1 = new Vector3f(), e2 = new Vector3f();
				GuraMesh.basis(axis, e1, e2);
				int n = size < 0.6F ? 4 : 8;
				Vector3f base = plus(o, axis, ground ? 0.1F : -0.15F * size);
				for (int i = 0; i < n; i++) {
					float a = i * Mth.TWO_PI / n + (float) (born % 7);
					float len = tl * (0.75F + 0.35F * Mth.sin(i * 2.7F + 1.3F));
					Vector3f d = new Vector3f(e1).mul(Mth.cos(a)).add(new Vector3f(e2).mul(Mth.sin(a)));
					Vector3f tip = plus(plus(base, d, len), axis, (ground ? 0.35F : -0.3F) * len);
					Vector3f mid = plus(plus(base, d, len * 0.5F), axis, (ground ? 0.25F : -0.1F) * len);
					float r0 = Math.min(0.32F, size * 0.13F) * (1.0F - sm((age - 3.0F) / 8.0F));
					MochiMesh.sweep(m, new Vector3f[] {base, mid, tip}, new float[] {r0, r0 * 0.7F, r0 * 0.45F}, new float[] {0.6F, 0.3F, 0.0F}, 10,
							false, true, 0.0F);
				}
			}
			// gouttes de mochi qui volent et retombent
			float fade = 1.0F - sm((age - life * 0.45F) / (life * 0.55F));
			if (fade > 0.02F) {
				for (int i = 0; i < vel.length; i++) {
					Vec3 v = vel[i];
					float t = age;
					Vector3f q = new Vector3f(o).add((float) (v.x * t), (float) (v.y * t - 0.022 * t * t), (float) (v.z * t));
					float r = rad[i] * fade;
					Vector3f d = new Vector3f((float) v.x, (float) (v.y - 0.044 * t), (float) v.z);
					Vector3f[] fr = MochiMesh.frame(d.lengthSquared() < 1.0E-6F ? UP : d);
					MochiMesh.blob(m, q, fr[0].mul(r * 1.6F), fr[1].mul(r), fr[2].mul(r), 10, 8, 1.0F, 0.1F, 0.0F, 0.0F);
				}
			}
			m.submit(c.ps, c.col);
			// onde de choc dans l'air (translucide) ; avec le Haki, un second anneau noir-violet plus puissant
			float wt = age / (life * 0.5F);
			if (wt < 1.0F) {
				float wr = size * (0.6F + (ground ? 4.0F : 3.0F) * easeOut(wt));
				float wa = 1.0F - sm(wt);
				Vector3f wc = plus(o, axis, ground ? 0.12F : 0.0F);
				c.col.submitCustomGeometry(c.ps, RenderTypes.entityTranslucentEmissive(MochiMesh.WAVE), (pose, vc) ->
						GuraMesh.ring(vc, pose, wc, axis, wr * 0.45F, wr, GuraMesh.argb(0.85F * wa, 0xFFFFFF), 48, age * 0.1F, 0.03F, age));
				if (hk > 0.05F) {
					float hr = wr * 0.82F;
					c.col.submitCustomGeometry(c.ps, RenderTypes.entityTranslucent(MochiMesh.WAVE), (pose, vc) ->
							GuraMesh.ring(vc, pose, plus(wc, axis, 0.02F), axis, hr * 0.5F, hr, GuraMesh.argb(0.9F * wa * hk, 0x1A0F26), 48, -age * 0.1F,
									0.05F, age));
					c.col.submitCustomGeometry(c.ps, RenderTypes.entityTranslucentEmissive(MochiMesh.WAVE), (pose, vc) ->
							GuraMesh.ring(vc, pose, plus(wc, axis, 0.03F), axis, hr * 0.92F, hr * 1.05F, GuraMesh.argb(0.7F * wa * hk, 0x8A55D8), 48, 0,
									0.05F, age));
				}
			}
			if (ground && !dug) {
				cracks(c, age, hk);
			}
		}

		/** Fissures au sol (dessinées, aucun bloc cassé) : apparaissent d'un coup, restent, s'effacent. */
		private void cracks(Ctx c, float age, float hk) {
			float grow = easeOut(age / 3.0F);
			float alpha = 1.0F - sm((age - life * 0.6F) / (life * 0.4F));
			if (alpha <= 0.02F) {
				return;
			}
			float cs = size * 1.75F * grow;
			Vector3f o = c.rel(at).add(0, 0.04F, 0);
			int light = c.light(at.add(0, 0.6, 0));
			int col = GuraMesh.argb(alpha, hk > 0.5F ? 0xD8C8E8 : 0xFFFFFF);
			c.col.submitCustomGeometry(c.ps, RenderTypes.entityTranslucent(MochiMesh.CRACK), (pose, vc) -> {
				GuraMesh.v(vc, pose, o.x - cs, o.y, o.z - cs, col, 0, 0, 0, 1, 0, light);
				GuraMesh.v(vc, pose, o.x - cs, o.y, o.z + cs, col, 0, 1, 0, 1, 0, light);
				GuraMesh.v(vc, pose, o.x + cs, o.y, o.z + cs, col, 1, 1, 0, 1, 0, light);
				GuraMesh.v(vc, pose, o.x + cs, o.y, o.z - cs, col, 1, 0, 0, 1, 0, light);
			});
		}
	}

	// ================================================================== écrasement de Buzz Cut : cratère

	/**
	 * Écrasement de Buzz Cut (en plus de l'Impact) : couronne de plaques de terrain soulevées autour du point d'impact
	 * (vraies textures du sol), roches projetées, dôme d'onde de choc, anneau qui court au sol, poussière. Rien n'est
	 * modifié dans le monde.
	 */
	static final class Crater extends Fx {
		record Slab(Vector3f p, float half, float rise, Quaternionf tilt, TextureAtlasSprite tex, int tint, int light) {}

		record Rock(Vector3f p, Vector3f v, float half, Vector3f axis, float spin, TextureAtlasSprite tex, int tint, int light) {}

		final Vec3 at;
		final float size;
		final int owner;
		final List<Slab> slabs = new ArrayList<>();
		final List<Rock> rocks = new ArrayList<>();

		Crater(ClientLevel level, double now, Vec3 at, float size, int owner, boolean dug) {
			super(now, 80, 0);
			this.at = at;
			this.size = size;
			this.owner = owner;
			Random r = new Random(Double.doubleToLongBits(at.x * 17 + at.z * 31) ^ (long) now);
			float s = size / 3.6F;
			// couronne : grosses plaques de sol arrachées, inclinées vers l'extérieur (le bord du cratère se soulève)
			for (int ring = 0; ring < 2; ring++) {
				int n = ring == 0 ? 18 : 26;
				for (int i = 0; i < n; i++) {
					float a = (i + 0.5F * ring) * Mth.TWO_PI / n + (r.nextFloat() - 0.5F) * 0.25F;
					// vrai cratère creusé (rayon : size x 0.9) : les plaques forment son bord soulevé, juste au-delà du trou
					float rim = size * 0.9F;
					float rad = dug ? (ring == 0 ? rim + 0.1F + 0.6F * r.nextFloat() : rim + 0.8F + 1.2F * r.nextFloat())
							: (ring == 0 ? 1.7F + 0.6F * r.nextFloat() : 2.6F + 1.1F * r.nextFloat()) * s;
					Vector3f p = surface(level, Mth.cos(a) * rad, Mth.sin(a) * rad);
					BlockState st = p == null ? null : ground(level, p);
					if (st == null) {
						continue;
					}
					float half = (ring == 0 ? 0.36F + 0.2F * r.nextFloat() : 0.22F + 0.18F * r.nextFloat()) * Mth.clamp(s, 0.8F, 1.3F);
					float rise = ring == 0 ? 0.35F + 0.4F * r.nextFloat() : 0.15F + 0.35F * r.nextFloat();
					Vector3f tangent = new Vector3f(-Mth.sin(a), 0, Mth.cos(a));
					Quaternionf tilt = new Quaternionf().rotateAxis((ring == 0 ? 0.55F : 0.35F) + 0.4F * r.nextFloat(), tangent)
							.rotateY((r.nextFloat() - 0.5F) * 0.8F);
					Vec3 w = at.add(p.x, p.y, p.z);
					slabs.add(new Slab(p, half, rise, tilt, GuraMesh.sprite(st), tint(st), light(level, w.add(0, 1.2, 0))));
				}
			}
			// roches et mottes de terre projetées tout autour
			int m = 36;
			for (int i = 0; i < m; i++) {
				float a = r.nextFloat() * Mth.TWO_PI;
				float rad = (0.4F + 1.6F * r.nextFloat()) * s;
				Vector3f p = surface(level, Mth.cos(a) * rad, Mth.sin(a) * rad);
				BlockState st = p == null ? null : ground(level, p);
				if (st == null) {
					continue;
				}
				Vector3f out = new Vector3f(Mth.cos(a), 0, Mth.sin(a));
				Vector3f v = new Vector3f(out).mul((0.14F + 0.3F * r.nextFloat()) * s).add(0, 0.32F + 0.42F * r.nextFloat(), 0);
				Vector3f axis = new Vector3f(r.nextFloat() - 0.5F, r.nextFloat() - 0.5F, r.nextFloat() - 0.5F);
				axis = axis.lengthSquared() < 1.0E-4F ? new Vector3f(0, 1, 0) : axis.normalize();
				Vec3 w = at.add(p.x, p.y, p.z);
				rocks.add(new Rock(new Vector3f(p).add(0, 0.2F, 0), v, 0.08F + 0.17F * r.nextFloat(), axis, 0.25F + 0.4F * r.nextFloat(),
						GuraMesh.sprite(st), tint(st), light(level, w.add(0, 1.2, 0))));
			}
		}

		/** Point de surface (relatif au centre), null si le terrain est trop loin en hauteur (falaise, trou). */
		private Vector3f surface(ClientLevel level, float x, float z) {
			int wx = Mth.floor(at.x + x), wz = Mth.floor(at.z + z);
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, wx, wz);
			if (Math.abs(y - at.y) > 2.5) {
				return null;
			}
			return new Vector3f(x, (float) (y - at.y), z);
		}

		/** Bloc de terrain sous ce point (null : air, eau). */
		private BlockState ground(ClientLevel level, Vector3f p) {
			BlockState st = level.getBlockState(BlockPos.containing(at.x + p.x, at.y + p.y - 0.5, at.z + p.z));
			return st.isAir() || !st.getFluidState().isEmpty() ? null : st;
		}

		/** Teinte : seul le feuillage est teinté (la texture de particules de l'herbe est la terre). */
		private static int tint(BlockState st) {
			return st.is(net.minecraft.tags.BlockTags.LEAVES) ? 0xFF5A9A3A : 0xFFFFFFFF;
		}

		/** Rayon de l'anneau qui court au sol. */
		private float wave(float age) {
			return size * 5.2F * easeOut(age / 14.0F);
		}

		@Override
		void tick(ClientLevel level, float age) {
			if (age > 14) {
				return;
			}
			Random r = new Random((long) (born * 7 + age));
			// poussière soulevée par l'anneau qui court au sol
			float w = wave(age);
			for (int i = 0; i < 10; i++) {
				double a = r.nextDouble() * Mth.TWO_PI;
				double x = at.x + Math.cos(a) * w, z = at.z + Math.sin(a) * w;
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
				if (Math.abs(y - at.y) > 4) {
					continue;
				}
				level.addParticle(i % 3 == 0 ? ParticleTypes.CLOUD : ParticleTypes.POOF, x, y + 0.15, z, Math.cos(a) * 0.14, 0.04 + 0.05 * r.nextDouble(),
						Math.sin(a) * 0.14);
			}
			// colonne de poussière qui monte du cratère
			if (age < 5) {
				for (int i = 0; i < 8; i++) {
					double a = r.nextDouble() * Mth.TWO_PI, d = r.nextDouble() * size * 0.6;
					level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x + Math.cos(a) * d, at.y + 0.3, at.z + Math.sin(a) * d,
							Math.cos(a) * 0.03, 0.08 + 0.08 * r.nextDouble(), Math.sin(a) * 0.03);
				}
			}
		}

		@Override
		void render(Ctx c, float age) {
			Vector3f o = c.rel(at);
			float hk = haki(c.level, owner, c.partial);
			// dôme d'onde de choc (air comprimé) qui gonfle d'un coup puis se dissipe ; teinté violet avec le Haki
			float dk = age / 11.0F;
			if (dk < 1.0F) {
				float dr = size * 2.1F * easeOut(age / 8.0F) + 0.5F;
				int dc = hk > 0.3F ? 0xC8A8FF : 0xF4F2FF;
				float da = 0.42F * (1.0F - sm(dk));
				c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(GuraMesh.SPHERE), (pose, vc) ->
						GuraMesh.sphere(vc, pose, o, dr, GuraMesh.argb(da, dc), 28, 14, age * 0.04F, age * 0.06F, 0.04F, age));
			}
			// anneaux qui courent au sol (le second, plus lent, part un peu après)
			Vector3f up = new Vector3f(0, 1, 0);
			for (int i = 0; i < 2; i++) {
				float t = age - i * 3.0F;
				float wk = t / 16.0F;
				if (t < 0 || wk >= 1.0F) {
					continue;
				}
				float wr = wave(t) * (i == 0 ? 1.0F : 0.7F) + 0.4F;
				float wa = (i == 0 ? 0.95F : 0.7F) * (1.0F - sm(wk));
				Vector3f wc = new Vector3f(o).add(0, 0.18F + 0.1F * i, 0);
				int segs = Math.min(96, 32 + (int) (wr * 4));
				c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(GuraMesh.RING), (pose, vc) ->
						GuraMesh.ring(vc, pose, wc, up, wr * 0.82F, wr, GuraMesh.argb(wa, 0xFFFFFF), segs, 0.0F, 0.04F, age));
				if (hk > 0.05F) {
					c.col.submitCustomGeometry(c.ps, RenderTypes.entityTranslucent(MochiMesh.WAVE), (pose, vc) ->
							GuraMesh.ring(vc, pose, new Vector3f(wc).add(0, 0.02F, 0), up, wr * 0.7F, wr * 0.86F, GuraMesh.argb(0.85F * wa * hk, 0x1A0F26),
									segs, 0.0F, 0.04F, age));
				}
			}
			// couronne de plaques de sol et roches projetées (vraies textures du terrain)
			float sink = sm((age - (life - 24.0F)) / 22.0F);
			c.col.submitCustomGeometry(c.ps, GuraMesh.blockType(), (pose, vc) -> {
				for (Slab s : slabs) {
					float lift = s.rise() * easeOutBack(Math.min(1.0F, age / 3.0F)) * (1.0F - sink) - s.half() * (0.45F + 1.2F * sink);
					Vector3f p = new Vector3f(s.p()).add(o).add(0, lift, 0);
					if (p.lengthSquared() < 2.5F) {
						continue;   // collée à la caméra : masquée
					}
					GuraMesh.blockCube(vc, pose, p, s.half(), s.tilt(), s.tex(), s.tint(), s.light());
				}
				for (Rock rk : rocks) {
					float t = age;
					Vector3f p = new Vector3f(rk.v()).mul(t).add(0, -0.5F * 0.06F * t * t, 0).add(rk.p());
					if (p.y < rk.p().y - 0.5F || t > 40) {
						continue;   // retombée
					}
					p.add(o);
					if (p.lengthSquared() < 2.5F) {
						continue;
					}
					GuraMesh.blockCube(vc, pose, p, rk.half(), new Quaternionf().rotateAxis(rk.spin() * t, rk.axis()), rk.tex(), rk.tint(), rk.light());
				}
			});
		}
	}

	// ================================================================== C : Fusillade de Mochi

	static final class Fusillade extends Fx {
		record Shot(int ring, float start, Vec3 end, int target, Vec3 off, boolean big) {}

		final int owner;
		int target;
		Vec3 aim;
		final List<Shot> shots = new ArrayList<>();
		Shot fin;
		Vec3 lastFeet;
		float lastYaw;

		Fusillade(double now, int id, Vec3 aim, int owner, int target, int ticks) {
			super(now, ticks, id);
			this.aim = aim;
			this.owner = owner;
			this.target = target;
		}

		void punch(ClientLevel level, double now, int ring, Vec3 end, int tgt, boolean big) {
			float age = (float) (now - born);
			Entity e = tgt < 0 ? null : level.getEntity(tgt);
			Vec3 off = e == null ? null : end.subtract(e.position().add(0, e.getBbHeight() * 0.5, 0));
			Shot s = new Shot(ring, age, end, tgt, off, big);
			if (big) {
				fin = s;
			} else {
				shots.removeIf(o -> age - o.start() > MochiTimes.V_PUNCH_OUT + MochiTimes.V_PUNCH_BACK + 8);
				shots.add(s);
			}
			aim = end;
			if (tgt >= 0) {
				target = tgt;
			}
		}

		Vec3 endOf(Ctx c, Shot s) {
			if (s.target() >= 0 && s.off() != null) {
				Vec3 tc = c.center(s.target());
				if (tc != null) {
					return tc.add(s.off());
				}
			}
			return s.end();
		}

		@Override
		void render(Ctx c, float age) {
			Entity o = c.entity(owner);
			if (o != null) {
				lastFeet = o.getPosition(c.partial);
				lastYaw = o.getViewYRot(c.partial);
			}
			if (lastFeet == null) {
				return;
			}
			Vec3 tc = target >= 0 ? c.center(target) : null;
			Vec3 T = tc != null ? tc : aim;
			MochiMesh.Mesh m = c.mesh(lastFeet.add(0, 2.5, 0), owner, age);
			for (int i = 0; i < MochiTimes.V_RINGS; i++) {
				ring(c, m, i, T, age);
			}
			big(c, m, T, age);
			m.submit(c.ps, c.col);
		}

		private void ring(Ctx c, MochiMesh.Mesh m, int i, Vec3 T, float age) {
			float a = age - MochiTimes.ringBirth(i);
			if (a < 0) {
				return;
			}
			float dis = sm((age - (MochiTimes.V_FINAL_HIT + 6 + i * 2.0F)) / 16.0F);
			if (dis >= 0.99F) {
				return;
			}
			// coup le plus récent parti de cet anneau
			Shot cur = null;
			for (Shot s : shots) {
				if (s.ring() == i && s.start() <= age && (cur == null || s.start() > cur.start())) {
					cur = s;
				}
			}
			float p = cur == null ? 99 : age - cur.start();
			float pulse = p < 6.0F ? Mth.sin(p / 6.0F * Mth.PI) * (1.0F - p / 6.0F) : 0.0F;
			float g = easeOutBack(a / 9.0F);
			float thick = sm(a / 6.0F);
			float enlarge = 1.0F + 0.2F * sm((age - MochiTimes.V_BIG_FORM) / 6.0F);
			float breathe = 1.0F + 0.035F * Mth.sin(age * 0.45F + i * 1.3F);
			Vector3f C = c.rel(MochiTimes.ringPos(lastFeet, lastYaw, i)).add(0, -1.1F * dis * dis, 0);
			Vector3f axis = norm(c.rel(T).sub(C));
			C = plus(C, axis, -0.3F * pulse);
			float R0 = MochiTimes.ringRadius(i);
			float R = R0 * g * enlarge * breathe * (1.0F + 0.17F * pulse) * (1.0F - 0.45F * dis);
			float r = R0 * 0.36F * thick * (1.0F - dis) * (1.0F + 0.1F * pulse);
			if (r > 0.01F) {
				MochiMesh.torus(m, C, axis, R, r, 30, 12, 0.08F + 0.12F * dis, age * 0.12F + i, 0.0F);
				if (dis > 0.05F) {
					// l'anneau fond : gouttes qui pendent et tombent
					for (int k = 0; k < 3; k++) {
						float th = k * 2.1F + i;
						Vector3f e1 = new Vector3f(), e2 = new Vector3f();
						GuraMesh.basis(axis, e1, e2);
						Vector3f rim = plus(plus(C, e1, Mth.cos(th) * R), e2, Mth.sin(th) * R);
						float dr = r * 0.7F * (1.0F - dis);
						MochiMesh.blob(m, plus(rim, UP, -dis * (1.2F + k * 0.4F)), new Vector3f(dr, 0, 0), new Vector3f(0, dr * 1.5F, 0),
								new Vector3f(0, 0, dr), 8, 6, 1.0F, 0.1F, 0.0F);
					}
				}
			}
			// poing de l'anneau : se forme, s'arme (recule), part en rafale, rentre dans l'anneau pour le final
			float fb = MochiTimes.V_FORM - 3 + i * 1.4F;
			if (age < fb) {
				return;
			}
			float fg = easeOutBack((age - fb) / 6.0F);
			float gone = sm((age - MochiTimes.V_BIG_FORM) / 6.0F);
			float fs = MochiTimes.V_FIST * fg * (1.0F - gone);
			if (fs < 0.03F) {
				return;
			}
			float draw = sm((age - (fb + 4.0F)) / 5.0F);
			Vector3f cock = plus(C, axis, -0.15F - 0.45F * draw);
			Vector3f fc = cock;
			float squash = 0;
			Vector3f fdir = axis;
			if (cur != null && p < MochiTimes.V_PUNCH_OUT + MochiTimes.V_PUNCH_BACK) {
				Vector3f E = c.rel(endOf(c, cur));
				fdir = norm(new Vector3f(E).sub(C));
				Vector3f hitP = plus(E, fdir, -fs * 0.5F);
				if (p < MochiTimes.V_PUNCH_OUT) {
					fc = mix(cock, hitP, easeOut(p / MochiTimes.V_PUNCH_OUT));
				} else {
					float q = (p - MochiTimes.V_PUNCH_OUT) / MochiTimes.V_PUNCH_BACK;
					fc = mix(hitP, cock, sm(q));
					squash = (1.0F - q) * (1.0F - q) * 0.8F;
				}
			}
			// le bras sort d'un bouchon de pâte qui remplit l'anneau, il fouette un peu en partant (élastique)
			float hole = Math.max(0.2F, R - r);
			Vector3f root = plus(C, axis, -0.3F);
			Vector3f[] fr = MochiMesh.frame(fdir);
			Vector3f wr = MochiMesh.wrist(fc, fr[0], fs, squash);
			float len = root.distance(wr);
			float whip = cur != null && p < MochiTimes.V_PUNCH_OUT + MochiTimes.V_PUNCH_BACK ? Mth.sin(p * 1.3F) * Math.min(1.0F, len / 6.0F) : 0.0F;
			Vector3f ctrl = plus(plus(C, fdir, Math.max(0.3F, len * 0.35F)), i % 2 == 0 ? fr[1] : new Vector3f(fr[1]).negate(), 0.8F * whip)
					.add(new Vector3f(fr[2]).mul(0.5F * whip));
			MochiMesh.arm(m, root, ctrl, wr, hole * 0.55F * fg * (1.0F - gone), fs * 0.27F, Mth.clamp((len - 2.5F) / 10.0F, 0, 0.4F), 0.0F, 1.0F,
					hakiStart(len, 1.6F), true, 0.07F);
			m.lod = 0.85F;
			MochiMesh.fist(m, fc, fr[0], fr[2], new Vector3f(fr[1]).mul(i % 2 == 0 ? -1 : 1), fs, squash, 0.02F, 1.0F);
			m.lod = 1.0F;
		}

		/** Grand anneau derrière le joueur et poing géant qui le traverse. */
		private void big(Ctx c, MochiMesh.Mesh m, Vec3 T, float age) {
			float a = age - MochiTimes.V_BIG_FORM;
			if (a < 0) {
				return;
			}
			float dis = sm((age - (MochiTimes.V_FINAL_HIT + 10)) / 18.0F);
			Vector3f C = c.rel(MochiTimes.ringPos(lastFeet, lastYaw, -1));
			Vector3f axis = norm(c.rel(T).sub(C));
			float lp = age - MochiTimes.V_FINAL_LAUNCH;
			float bulge = lp > 0 && lp < 5 ? Mth.sin(lp / 5.0F * Mth.PI) : 0.0F;
			float R0 = MochiTimes.ringRadius(-1);
			float g = easeOutBack(a / 8.0F);
			float R = R0 * g * (1.0F + 0.2F * bulge) * (1.0F - 0.45F * dis) * (1.0F + 0.03F * Mth.sin(age * 0.4F));
			float r = R0 * 0.3F * sm(a / 6.0F) * (1.0F - dis) * (1.0F - 0.25F * bulge);
			if (r > 0.01F) {
				MochiMesh.torus(m, C, axis, R, r, 44, 14, 0.07F + 0.12F * dis, age * 0.1F, 0.0F);
			}
			float fb = MochiTimes.V_BIG_FORM + 3;
			if (age < fb) {
				return;
			}
			float S = MochiTimes.V_BIG_FIST * easeOutBack((age - fb) / 7.0F);
			Vector3f behind = plus(C, axis, -2.6F);
			Vector3f fc = behind;
			Vector3f fdir = axis;
			float squash = 0, fade = 1;
			if (fin != null) {
				float p = age - fin.start();
				float dur = MochiTimes.V_FINAL_HIT - MochiTimes.V_FINAL_LAUNCH;
				Vector3f E = c.rel(endOf(c, fin));
				fdir = norm(new Vector3f(E).sub(behind));
				Vector3f hitP = plus(E, fdir, -S * 0.5F);
				if (p < dur) {
					float k = p / dur;
					fc = mix(behind, hitP, k * k * (3.0F - 2.0F * k) * 0.35F + easeIn(k) * 0.65F);
				} else if (p < dur + 6) {
					float q = (p - dur) / 6.0F;
					fc = plus(hitP, fdir, S * 0.12F * (1.0F - q));
					squash = (1.0F - q) * (1.0F - q);
				} else {
					float q = (p - dur - 6) / 14.0F;
					fc = mix(hitP, behind, sm(q));
					fade = 1.0F - sm((q - 0.3F) / 0.7F);
				}
			}
			if (fade <= 0.02F || S < 0.05F) {
				return;
			}
			// le bras sort du bouchon de pâte du grand anneau : tiré en arrière (le poing se forme derrière), puis le poing
			// traverse l'anneau et part vers la cible
			Vector3f root = plus(C, axis, 0.15F);
			Vector3f[] fr = MochiMesh.frame(fdir);
			Vector3f wr = MochiMesh.wrist(fc, fr[0], S * fade, squash);
			float len = root.distance(wr);
			Vector3f ctrl = mix(root, wr, 0.5F).add(new Vector3f(fr[2]).mul(Math.min(1.2F, len * 0.08F)));
			float plug = Math.max(0.3F, R - r) * 0.5F;
			MochiMesh.arm(m, root, ctrl, wr, plug * fade, S * 0.27F * fade, Mth.clamp((len - 4.0F) / 16.0F, 0, 0.35F), 0.0F, 1.0F,
					hakiStart(len, 3.0F), true, 0.06F);
			MochiMesh.fist(m, fc, fr[0], fr[2], new Vector3f(fr[1]).negate(), S * fade, squash, 0.025F, 1.0F);
		}
	}

	// ================================================================== X : Rivière de Mochi

	static final class River extends Fx {
		record Hold(int target, Vec3 feet, float w, float h, float start, int ticks) {}

		static final float DS = 0.5F, DL = 0.42F;
		final Vec3 origin, dir, right;
		final float L, W;
		final int owner;
		final List<Hold> grabs = new ArrayList<>();
		final List<Hold> slams = new ArrayList<>();
		float[][] ground;
		float latHalf;
		Vec3 lastHand;

		River(double now, int id, Vec3 origin, Vec3 dir, float L, float W, int owner, int ticks) {
			super(now, ticks, id);
			this.origin = origin;
			this.dir = new Vec3(dir.x, 0, dir.z).normalize();
			this.right = new Vec3(-this.dir.z, 0, this.dir.x);
			this.L = L;
			this.W = W;
			this.owner = owner;
		}

		/** Hauteur du terrain sous la rivière, relevée une fois (le mochi épouse les marches et les creux). */
		private void sample(ClientLevel level) {
			if (ground != null) {
				return;
			}
			latHalf = W * 1.25F + 1.0F;
			int rows = (int) Math.ceil(L / DS) + 2, cols = (int) Math.ceil(latHalf * 2 / DL) + 1;
			ground = new float[rows][cols];
			BlockPos.MutableBlockPos bp = new BlockPos.MutableBlockPos();
			for (int i = 0; i < rows; i++) {
				for (int j = 0; j < cols; j++) {
					float s = i * DS, l = -latHalf + j * DL;
					double x = origin.x + dir.x * s + right.x * (l + MochiTimes.riverMeander(s));
					double z = origin.z + dir.z * s + right.z * (l + MochiTimes.riverMeander(s));
					float gy = (float) origin.y;
					for (int y = (int) Math.floor(origin.y + 3); y >= (int) Math.floor(origin.y - 6); y--) {
						bp.set(Mth.floor(x), y, Mth.floor(z));
						BlockState st = level.getBlockState(bp);
						VoxelShape shape = st.getCollisionShape(level, bp);
						if (!shape.isEmpty()) {
							gy = (float) (y + shape.max(Direction.Axis.Y));
							break;
						}
					}
					ground[i][j] = gy;
				}
			}
		}

		float groundAt(float s, float l) {
			float fi = Mth.clamp(s / DS, 0, ground.length - 1.001F), fj = Mth.clamp((l + latHalf) / DL, 0, ground[0].length - 1.001F);
			int i = (int) fi, j = (int) fj;
			float a = fi - i, b = fj - j;
			float g00 = ground[i][j], g01 = ground[i][j + 1], g10 = ground[i + 1][j], g11 = ground[i + 1][j + 1];
			return Mth.lerp(a, Mth.lerp(b, g00, g01), Mth.lerp(b, g10, g11));
		}

		/** Épaisseur de la pâte en (s, u) : section arrondie, bourrelet au front, flaque au point de chute, vagues. */
		static float thickness(float s, float u, float F, float age, float k) {
			float prof = (float) Math.pow(Math.max(0, 1 - u * u), 0.45);
			float dF = F - s;
			// front arrondi et bourrelet épais qui roule devant ; arrière arrondi (là où le mochi tombe de la main)
			float nose = dF < 1.1F ? Mth.sqrt(Math.max(0, dF) / 1.1F) : 1.0F;
			float tail = Mth.sqrt(Mth.clamp((s + 0.7F) / 1.0F, 0.0F, 1.0F));
			float lip = 0.75F * (float) Math.exp(-Math.pow((dF - 1.1F) / 0.85F, 2));
			float mound = 0.6F * (float) Math.exp(-(s / 1.0F) * (s / 1.0F)) * (1.0F - sm((age - MochiTimes.X_POUR - 14) / 10.0F));
			// grandes vagues qui roulent vers l'avant, ondulations plus fines, rides en travers
			float waves = 0.2F * Mth.sin(s * 0.95F - age * 0.42F) + 0.1F * Mth.sin(s * 2.1F + u * 2.2F - age * 0.7F)
					+ 0.06F * Mth.sin(u * 6.5F + s * 2.6F + age * 0.3F);
			float base = 0.62F + 0.12F * Mth.sin(s * 0.7F + age * 0.05F);
			return Math.max(0, (base + lip + mound + waves * prof) * prof * nose * tail * k);
		}

		Vector3f surface(Ctx c, float s, float u, float F, float age, float k) {
			float hw = MochiTimes.riverHalfWidth(s) * (1.0F + 0.07F * Mth.sin(s * 2.1F + u * 3.0F + age * 0.1F));
			float l = u * hw;
			float lat = l + MochiTimes.riverMeander(s);
			double x = origin.x + dir.x * s + right.x * lat, z = origin.z + dir.z * s + right.z * lat;
			float y = groundAt(s, l) + 0.02F + thickness(s, u, F, age, k);
			return new Vector3f((float) (x - c.cam.x), (float) (y - c.cam.y), (float) (z - c.cam.z));
		}

		/** Influence noir-violet du Haki autour des bras qui saisissent et des masses qui frappent. */
		private float impactWeight(Vector3f p, Ctx c, float age) {
			float w = 0;
			for (Hold g : grabs) {
				float a = age - g.start();
				if (a < 0 || a > g.ticks() + 10) {
					continue;
				}
				float act = sm(a / 4.0F) * (1.0F - sm((a - g.ticks()) / 10.0F));
				Vector3f q = c.rel(g.feet());
				float d2 = (p.x - q.x) * (p.x - q.x) + (p.z - q.z) * (p.z - q.z);
				w = Math.max(w, act * (float) Math.exp(-d2 / 2.4F));
			}
			for (Hold g : slams) {
				float a = age - g.start();
				if (a < 0 || a > g.ticks() + 14) {
					continue;
				}
				float act = sm(a / 3.0F) * (1.0F - sm((a - g.ticks()) / 14.0F));
				Vector3f q = c.rel(g.feet());
				float d2 = (p.x - q.x) * (p.x - q.x) + (p.z - q.z) * (p.z - q.z);
				w = Math.max(w, act * (float) Math.exp(-d2 / 3.2F));
			}
			return w * 0.9F;
		}

		@Override
		void render(Ctx c, float age) {
			sample(c.level);
			float recede = sm((age - (life - MochiTimes.X_RECEDE)) / MochiTimes.X_RECEDE);
			float F = MochiTimes.riverFront(age) * (1.0F - 0.6F * recede);
			float k = 1.0F - recede;
			MochiMesh.Mesh m = c.mesh(origin.add(dir.scale(Math.max(1.0F, F * 0.5F))).add(0, 1, 0), owner, age);
			pour(c, m, age);
			if (F > 0.3F && k > 0.01F) {
				float s0 = -0.7F;
				int rows = Math.max(5, (int) ((F - s0) / 0.4F)), cols = 18;
				Vector3f[][] P = new Vector3f[rows + 1][cols + 1];
				Vector3f[][] N = new Vector3f[rows + 1][cols + 1];
				float[][] H = new float[rows + 1][cols + 1];
				for (int i = 0; i <= rows; i++) {
					float s = s0 + (F - s0) * i / rows;
					for (int j = 0; j <= cols; j++) {
						float u = -1.0F + 2.0F * j / cols;
						P[i][j] = surface(c, s, u, F, age, k);
						H[i][j] = impactWeight(P[i][j], c, age);
					}
				}
				for (int i = 0; i <= rows; i++) {
					for (int j = 0; j <= cols; j++) {
						Vector3f ds = new Vector3f(P[Math.min(rows, i + 1)][j]).sub(P[Math.max(0, i - 1)][j]);
						Vector3f du = new Vector3f(P[i][Math.min(cols, j + 1)]).sub(P[i][Math.max(0, j - 1)]);
						Vector3f n = new Vector3f(du).cross(ds);
						if (n.y < 0) {
							n.negate();
						}
						N[i][j] = n.lengthSquared() < 1.0E-10F ? new Vector3f(UP) : n.normalize();
					}
				}
				m.grid(P, N, H, 3.0F, F * 0.4F);
				filaments(c, m, age, F, k);
				spikes(c, m, age, F, k);
			}
			for (Hold g : grabs) {
				grabArm(c, m, g, age);
			}
			for (Hold g : slams) {
				slamFist(c, m, g, age);
			}
			m.submit(c.ps, c.col);
		}

		/** Le mochi coule de la main jusqu'au sol (filet épais qui ondule puis se rompt). */
		private void pour(Ctx c, MochiMesh.Mesh m, float age) {
			float t = age / (MochiTimes.X_POUR + 8.0F);
			if (t >= 1.0F) {
				return;
			}
			Vec3 sh = shoulder(c, owner, 1.0F, origin.add(dir.scale(4)));
			if (sh != null) {
				lastHand = sh.add(dir.scale(c.firstPersonSelf(owner) ? 0.4 : 0.7)).add(0, -0.45, 0);
			}
			if (lastHand == null) {
				return;
			}
			Vector3f A = c.rel(lastHand);
			float gy = groundAt(0.2F, 0) + 0.2F;
			Vector3f B = c.rel(new Vec3(origin.x + dir.x * 0.2, gy, origin.z + dir.z * 0.2));
			float flow = easeOut(age / MochiTimes.X_POUR);
			float thin = 1.0F - sm((age - MochiTimes.X_POUR - 2) / 6.0F);
			Vector3f end = mix(A, B, flow);
			Vector3f ctrl = mix(A, end, 0.5F).add(new Vector3f((float) dir.x, 0, (float) dir.z).mul(0.35F * Mth.sin(age * 0.7F)));
			MochiMesh.arm(m, A, ctrl, end, 0.2F * thin, 0.34F * thin, 0.35F, 0.0F, 0.0F, 1.0F, true, 0.12F);
			if (thin > 0.05F) {
				MochiMesh.sphere(m, A, 0.24F * thin, 10, 6, 0.1F, 0.0F);
			}
		}

		/** Filaments qui s'étirent au-dessus de la pâte, s'amincissent puis cassent et retombent. */
		private void filaments(Ctx c, MochiMesh.Mesh m, float age, float F, float k) {
			for (int n = 0; n < 7; n++) {
				float s0 = L * (0.14F + 0.115F * n), span = 1.4F + 0.35F * (n % 3);
				float u0 = -0.55F + 0.18F * (n % 5), u1 = Mth.clamp(u0 + 0.35F * ((n % 2) * 2 - 1), -0.7F, 0.7F);
				float bornAt = frontAge(s0 + span + 0.4F);
				float p = age - bornAt;
				if (p < 0 || p > 22) {
					continue;
				}
				float stretch = sm(p / 8.0F);
				float snap = sm((p - 14.0F) / 6.0F);
				Vector3f a = surface(c, s0, u0, F, age, k), b = surface(c, s0 + span, u1, F, age, k);
				float apex = (0.35F + 0.65F * stretch) * (1.0F - snap) + 0.12F * Mth.sin(age * 0.6F + n);
				Vector3f ctrl = mix(a, b, 0.5F).add(0, apex * 2.0F, 0);
				float r = 0.075F * (1.0F - 0.5F * stretch) * k;
				MochiMesh.arm(m, a, ctrl, b, r * 1.6F, r * 1.6F, 0.55F + 0.45F * snap, 0, 0, 1, false, 0.0F);
			}
		}

		/** Âge auquel le front de la rivière atteint la distance s. */
		static float frontAge(float s) {
			float x = (float) (1.0 - Math.cbrt(Math.max(0.0, 1.0 - s / MochiTimes.X_LENGTH)));
			return MochiTimes.X_POUR + MochiTimes.X_SPREAD * x;
		}

		/** Pointes de mochi qui surgissent derrière le front puis se rétractent. */
		private void spikes(Ctx c, MochiMesh.Mesh m, float age, float F, float k) {
			for (int n = 0; n < 10; n++) {
				float s0 = L * (0.1F + 0.085F * n);
				float u0 = ((n * 37) % 11) / 11.0F * 1.3F - 0.65F;
				float p = age - frontAge(s0 + 1.2F);
				if (p < 0 || s0 > F - 0.6F) {
					continue;
				}
				float hgt = (0.75F + 0.45F * ((n * 13) % 5) / 5.0F) * easeOutBack(p / 5.0F) * (1.0F - sm((p - 14.0F) / 9.0F)) * k;
				if (hgt < 0.05F) {
					continue;
				}
				Vector3f base = surface(c, s0, u0, F, age, k).add(0, -0.12F, 0);
				Vector3f bend = new Vector3f((float) dir.x, 0, (float) dir.z).mul(0.18F * hgt * Mth.sin(age * 0.3F + n));
				Vector3f tip = new Vector3f(base).add(0, hgt * 1.5F, 0).add(bend);
				Vector3f mid = mix(base, tip, 0.5F).add(new Vector3f(bend).mul(0.6F));
				float rb = 0.3F * Math.min(1.0F, hgt + 0.2F);
				MochiMesh.sweep(m, new Vector3f[] {base, mid, tip}, new float[] {rb, rb * 0.5F, 0.035F}, new float[] {0, 0, 0}, 10, false, true, 0.0F);
			}
		}

		/** Bras de mochi qui sort de la rivière et s'enroule autour de la cible (noir avec le Haki). */
		private void grabArm(Ctx c, MochiMesh.Mesh m, Hold g, float age) {
			float p = age - g.start();
			if (p < 0 || p > g.ticks() + 8) {
				return;
			}
			float grow = easeOut(p / 4.0F);
			float unwind = p > g.ticks() ? sm((p - g.ticks()) / 7.0F) : 0.0F;
			float cover = grow * (1.0F - unwind);
			if (cover < 0.03F) {
				return;
			}
			Vec3 feet = c.pos(g.target());
			if (feet == null) {
				feet = g.feet();
			}
			Vec3 toward = origin.subtract(g.feet());
			toward = new Vec3(toward.x, 0, toward.z).normalize();
			Vec3 base = g.feet().add(toward.scale(g.w() * 0.5 + 0.6));
			Vector3f B = c.rel(new Vec3(base.x, groundAt((float) base.subtract(origin).dot(dir), 0) + 0.3, base.z));
			float rh = g.w() * 0.5F + 0.2F - 0.05F * Mth.sin(p * 0.9F);
			float a0 = (float) Math.atan2(base.z - feet.z, base.x - feet.x);
			int n = 22;
			Vector3f[] pts = new Vector3f[n];
			float[] r = new float[n], h = new float[n];
			Vector3f fc = c.rel(feet);
			for (int i = 0; i < n; i++) {
				if (i < 3) {
					pts[i] = new Vector3f(B).add(0, i * 0.35F, 0);
				} else {
					float t = (i - 3) / (float) (n - 4);
					float th = a0 + t * 1.6F * Mth.TWO_PI;
					float y = 0.2F + t * g.h() * 0.6F;
					pts[i] = new Vector3f(fc).add(Mth.cos(th) * rh, y, Mth.sin(th) * rh);
				}
				float t = i / (float) (n - 1);
				r[i] = Mth.lerp(t, 0.4F, 0.24F);
				h[i] = i < 3 ? 0.25F + 0.25F * i : 1.0F;
			}
			int cut = Math.max(2, Math.round(n * cover));
			Vector3f[] cp = java.util.Arrays.copyOf(pts, cut);
			float[] cr = java.util.Arrays.copyOf(r, cut), ch = java.util.Arrays.copyOf(h, cut);
			MochiMesh.sweepSmooth(m, cp, cr, ch, 2, 12, false, true, 0.08F);
			if (cover > 0.9F) {
				// la main au bout du bras serre la cible
				Vector3f tip = cp[cut - 1];
				MochiMesh.blob(m, tip, new Vector3f(0.34F, 0, 0), new Vector3f(0, 0.26F, 0), new Vector3f(0, 0, 0.34F), 12, 8, 0.8F, 0.1F, 1.0F);
			}
		}

		/** Masse de mochi qui surgit de la rivière sous la cible et la projette (uppercut), puis replonge. */
		private void slamFist(Ctx c, MochiMesh.Mesh m, Hold g, float age) {
			float p = age - g.start();
			float rise = g.ticks();
			if (p < 0 || p > rise + 14) {
				return;
			}
			Vec3 feet = c.pos(g.target());
			if (feet == null) {
				feet = g.feet();
			}
			// la masse surgit derrière la cible (côté lanceur) et frappe en diagonale vers l'avant et le haut
			float s0 = (float) g.feet().subtract(origin).dot(dir);
			Vec3 emerge = g.feet().subtract(dir.scale(1.3));
			Vector3f E = c.rel(new Vec3(emerge.x, groundAt(s0 - 1.3F, 0) + 0.35, emerge.z));
			Vector3f center = c.rel(feet.add(0, g.h() * 0.45, 0).subtract(dir.scale(0.5)));
			Vector3f top = c.rel(feet.add(dir.scale(1.2)).add(0, g.h() + 1.2, 0));
			float S = 1.15F * easeOutBack(Math.min(1.0F, p / 3.0F));
			Vector3f fc;
			float squash = 0, fade = 1;
			if (p < rise) {
				fc = mix(E, center, easeIn(p / rise));
			} else if (p < rise + 3) {
				float q = (p - rise) / 3.0F;
				fc = mix(center, top, easeOut(q));
				squash = (1.0F - q) * 0.8F;
			} else {
				float q = (p - rise - 3) / 8.0F;
				fc = mix(top, E, sm(q));
				fade = 1.0F - sm(q);
			}
			if (fade < 0.03F) {
				return;
			}
			Vector3f f = norm(new Vector3f(0, 1, 0).add(new Vector3f((float) dir.x, 0, (float) dir.z).mul(0.85F)));
			Vector3f[] fr = MochiMesh.frame(f);
			Vector3f wr = MochiMesh.wrist(fc, fr[0], S * fade, squash);
			MochiMesh.arm(m, E, mix(E, wr, 0.5F), wr, 0.45F * fade, 0.27F * S * fade, 0.1F, 0.3F, 1.0F, 0.3F, false, 0.08F);
			MochiMesh.fist(m, fc, fr[0], fr[2], fr[1], S * fade, squash, 0.03F, 1.0F);
			if (p < 6) {
				MochiMesh.torus(m, E, UP, 0.6F + p * 0.25F, 0.16F * (1.0F - p / 6.0F), 20, 6, 0.2F, age, 0.3F);
			}
		}
	}

	// ================================================================== V : Buzz Cut Mochi

	/** Inclinaison du corps (degrés, vers l'avant) pendant Buzz Cut : partagée par le modèle (MochiAnim) et l'épaule du bras. */
	public static float buzzLean(int phase, float k) {
		return switch (phase) {
			case B_PREP -> -5.0F * sm(k);   // élan du coup de poing
			case B_REACH -> Mth.lerp(easeOut(k), -5.0F, 12.0F);
			case B_STICK -> Mth.lerp(sm(k), 12.0F, 8.0F);
			case B_PULL -> Mth.lerp(sm(k), 8.0F, -6.0F);
			case B_SPIN -> Mth.lerp(k, -6.0F, -10.0F);
			case B_LIFT -> Mth.lerp(sm(k), -10.0F, -16.0F);
			case B_HOLD -> Mth.lerp(sm(k), -16.0F, -21.0F);   // il arme le coup en se cambrant
			case B_SMASH -> Mth.lerp(easeIn(k), -21.0F, 30.0F);
			case B_IMPACT -> Mth.lerp(sm(k), 30.0F, 20.0F);
			case B_RETRACT -> 20.0F * (1.0F - sm(k));
			default -> 0.0F;
		};
	}

	/** Épaule droite du modèle (pivot du bras), corps tourné vers yaw et penché de lean degrés autour des hanches. */
	static Vec3 shoulderAt(Vec3 feet, float yaw, float lean, float scale) {
		Vec3 fwd = MochiTimes.forward(yaw);
		Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
		Vec3 hip = feet.add(0, 0.9 * scale, 0);
		Vec3 v = new Vec3(0, 0.475 * scale, 0).add(right.scale(0.3125 * scale));
		double a = Math.toRadians(lean);
		Vec3 k = right.scale(-1);
		v = v.scale(Math.cos(a)).add(k.cross(v).scale(Math.sin(a))).add(k.scale(k.dot(v) * (1 - Math.cos(a))));
		return hip.add(v);
	}

	/**
	 * Buzz Cut Mochi (déroulé : MochiTimes). Le bras droit du lanceur devient un bras de mochi qui part de son épaule (le
	 * bras du modèle et celui de la 1re personne sont cachés : BuzzPose.hideArm) ; au bout, la masse ovoïde hérissée.
	 * Après la saisie, la cible est replacée à chaque tick sur la trajectoire partagée MochiTimes.BuzzPath (mouvement
	 * fluide, identique au serveur) et la masse suit la position affichée de la cible : la cible reste collée au bout.
	 */
	static final class Buzz extends Fx {
		final int owner;
		final Vec3 aim, look;
		float reachAge = -1, grabAge = -1, endAge = -1;
		Vec3 reachTo, endFrom, lastMass, lastSh, lastTgt;
		int target = -1;
		MochiTimes.BuzzPath path;
		/** Âge (client) où la masse a touché le sol, -1 avant. */
		float contactAge = -1;

		Buzz(double now, int id, Vec3 aim, Vec3 look, int owner, int ticks) {
			super(now, ticks, id);
			this.aim = aim;
			this.look = look;
			this.owner = owner;
		}

		void reach(float age, Vec3 to, int tgt) {
			reachAge = age;
			reachTo = to;
			target = tgt;
		}

		void grab(ClientLevel level, float age, int tgt, Vec3 feet, Vec3 slam, float a0, float dist, double dy) {
			Entity e = level.getEntity(tgt);
			float w = e == null ? 0.6F : e.getBbWidth(), h = e == null ? 1.8F : e.getBbHeight();
			path = new MochiTimes.BuzzPath(feet, slam, a0, dist, dy, w, h);
			grabAge = age;
			target = tgt;
			life = Math.max(life, age + MochiTimes.C_RELEASE + MochiTimes.C_RETRACT + 1);
		}

		void end(float age) {
			if (endAge >= 0) {
				return;
			}
			endAge = age;
			endFrom = lastMass;
			life = age + MochiTimes.C_RETRACT + 1;
		}

		BuzzPose pose(float age) {
			int ph;
			float k;
			if (endAge >= 0) {
				ph = B_END;
				k = (age - endAge) / MochiTimes.C_RETRACT;
			} else if (grabAge < 0) {
				if (age < MochiTimes.C_PREP) {
					ph = B_PREP;
					k = age / MochiTimes.C_PREP;
				} else {
					ph = B_REACH;
					k = (age - MochiTimes.C_PREP) / MochiTimes.C_REACH;
				}
			} else {
				float t = age - grabAge;
				if (t < MochiTimes.C_STICK) {
					ph = B_STICK;
					k = t / MochiTimes.C_STICK;
				} else if (t < MochiTimes.C_SPIN_AT) {
					ph = B_PULL;
					k = (t - MochiTimes.C_STICK) / (MochiTimes.C_PULL - MochiTimes.C_STICK);
				} else if (t < MochiTimes.C_LIFT_AT) {
					ph = B_SPIN;
					k = (t - MochiTimes.C_SPIN_AT) / MochiTimes.C_SPIN;
				} else if (t < MochiTimes.C_HOLD_AT) {
					ph = B_LIFT;
					k = (t - MochiTimes.C_LIFT_AT) / MochiTimes.C_LIFT;
				} else if (t < MochiTimes.C_SMASH_AT) {
					ph = B_HOLD;
					k = (t - MochiTimes.C_HOLD_AT) / MochiTimes.C_HOLD;
				} else if (t < MochiTimes.C_IMPACT) {
					ph = B_SMASH;
					k = (t - MochiTimes.C_SMASH_AT) / MochiTimes.C_SMASH;
				} else if (t < MochiTimes.C_RELEASE) {
					ph = B_IMPACT;
					k = (t - MochiTimes.C_IMPACT) / MochiTimes.C_SPLAT;
				} else {
					ph = B_RETRACT;
					k = (t - MochiTimes.C_RELEASE) / MochiTimes.C_RETRACT;
				}
			}
			k = Mth.clamp(k, 0.0F, 1.0F);
			float yaw = path != null && endAge < 0 ? path.yaw(age - grabAge) : Float.NaN;
			boolean hide = age >= 2.5F && !((ph == B_RETRACT || ph == B_END) && k > 0.85F);
			return new BuzzPose(ph, k, yaw, hide);
		}

		/**
		 * Point de contrôle du bras en lasso (le corps ne tourne pas) : au-dessus de la tête, un peu vers la masse, en
		 * traînant derrière son mouvement (vel : déplacement de la masse sur un tick).
		 */
		static Vec3 lasso(Vec3 sh, Vec3 m, boolean fp, Vec3 vel) {
			Vec3 toM = new Vec3(m.x - sh.x, 0, m.z - sh.z);
			double d = toM.length();
			Vec3 c = sh.add(0, fp ? 2.2 : 3.0, 0);
			if (d > 1.0E-3) {
				c = c.add(toM.scale(0.6 / d));
			}
			double v = vel.length();
			if (v > 1.0E-3) {
				c = c.subtract(vel.scale(Math.min(v * 0.5, d * 0.18) / v));
			}
			return c;
		}

		/** La cible est replacée à chaque tick sur la trajectoire partagée (identique au serveur, sans à-coup). */
		@Override
		void tick(ClientLevel level, float age) {
			if (path == null || endAge >= 0) {
				return;
			}
			float tau = age - grabAge;
			if (tau < 0 || tau > MochiTimes.C_RELEASE) {
				return;
			}
			Entity e = level.getEntity(target);
			Minecraft mc = Minecraft.getInstance();
			if (e == null || e == mc.player || !e.isAlive()) {
				return;
			}
			Vec3 p = path.targetFeet(tau), prev = path.targetFeet(Math.max(0, tau - 1));
			e.getInterpolation().cancel();
			e.setOldPosAndRot(prev, e.getYRot(), e.getXRot());
			e.setPos(p.x, p.y, p.z);
			// gouttes de pâte arrachées par la rotation
			if (MochiTimes.BuzzPath.spinPhase(tau) >= 0 && ((int) tau) % 2 == 0) {
				Vec3 m = path.mass(tau);
				PENDING.add(new Splat(level.getGameTime(), m.subtract(path.attach(tau).scale(MochiTimes.C_MASS * 0.6)), path.mass(tau + 1).subtract(m),
						0.45F, false, 14, -1));
			}
		}

		/** Centre affiché de la cible collée (null si elle n'est pas là). */
		Vec3 targetCenter(Ctx c) {
			Entity e = c.entity(target);
			return e == null || !e.isAlive() ? null : e.getPosition(c.partial).add(0, e.getBbHeight() * 0.5, 0);
		}

		/**
		 * Avant la saisie (et si elle rate) : le bras part comme le Poing de Mochi. Élan (un gros poing se forme devant
		 * l'épaule et recule), coup tout droit vers l'ennemi ; s'il n'y a personne à saisir, le poing revient.
		 */
		private void renderFist(Ctx c, float age, int ph, float k, Vec3 sh, boolean fp, Vec3 rest) {
			Vec3 tg = reachTo != null ? reachTo : aim;
			Vec3 tc = target >= 0 ? targetCenter(c) : null;
			if (tc != null && reachTo != null && tc.distanceTo(reachTo) < 4.0) {
				tg = tc;   // le poing suit l'ennemi visé
			}
			if (ph != B_END) {
				lastTgt = tg;
			} else if (lastTgt != null) {
				tg = lastTgt;
			}
			Vector3f A = c.rel(sh), B = c.rel(tg);
			Vector3f D = new Vector3f(B).sub(A);
			if (D.length() < 1.0F) {
				D = c.rel(sh.add(look.scale(4.0))).sub(A);
			}
			Vector3f[] fr = MochiMesh.frame(D);
			Vector3f f = fr[0], s = fr[1], u = fr[2];
			float S = MochiTimes.C_FIST, W = MochiTimes.C_PREP;
			float wind = sm(Math.min(age, W) / W);
			// le poing se forme devant l'épaule puis recule pour l'élan ; le devant du poing s'arrête sur l'ennemi
			Vector3f cock = plus(plus(plus(A, f, (fp ? 1.2F : 0.0F) + S * 0.95F - 0.55F * wind), u, 0.45F * wind), s, fp ? 0.35F : 0.2F);
			Vector3f hit = plus(B, f, -(S * 0.72F + 0.3F));
			Vector3f fc;
			float scale = S, fade = 1.0F, mass = 0.0F;
			Vector3f lag = new Vector3f();
			if (ph == B_PREP) {
				scale = S * (0.15F + 0.85F * easeOutBack(Math.min(1.0F, k * 1.2F)));
				mass = 1.0F - sm((k - 0.25F) / 0.6F);   // pâte qui gonfle autour de l'avant-bras avant de devenir poing
				fc = cock;
			} else if (ph == B_REACH) {
				float e = easeOut(k) + 0.07F * Mth.sin(k * Mth.PI);
				fc = mix(cock, hit, e);
				float whip = 4.0F * k * (1.0F - k);
				lag = new Vector3f(u).mul(1.2F * whip).add(new Vector3f(s).mul(-0.8F * whip));
			} else {
				// raté : le poing revient, le bras redevient normal
				Vector3f from = endFrom != null ? c.rel(endFrom) : hit;
				fc = mix(from, c.rel(rest), sm(k));
				scale = S * (1.0F - 0.8F * sm((k - 0.2F) / 0.8F));
				fade = 1.0F - sm((k - 0.6F) / 0.4F);
				lag = new Vector3f(u).mul(0.9F * Mth.sin(k * Mth.PI)).add(new Vector3f(s).mul(0.6F * Mth.sin(k * Mth.PI)));
			}
			lastMass = c.world(fc);
			if (fade <= 0.02F) {
				return;
			}
			if (fp) {
				scale *= 0.5F + 0.5F * sm((fc.length() - 1.5F) / 5.0F);   // 1re personne : poing réduit près de la caméra
			}
			MochiMesh.Mesh m = c.mesh(c.world(fc), owner, age);
			Vector3f fdir = norm(new Vector3f(fc).sub(A).add(new Vector3f(f).mul(2.0F)));
			Vector3f[] ff = MochiMesh.frame(fdir);
			Vector3f wr = MochiMesh.wrist(fc, ff[0], scale, 0.0F);
			float len = A.distance(wr);
			float neck = Mth.clamp((len - 2.5F) / 12.0F, 0.0F, 0.45F);
			Vector3f ctrl = mix(A, wr, 0.5F).add(lag);
			float armR = (fp ? 0.16F : 0.38F) * fade;
			MochiMesh.arm(m, A, ctrl, wr, armR, 0.27F * scale * fade, neck, 0.0F, 1.0F, hakiStart(len, 2.6F), !fp, 0.1F);
			if (!fp) {
				MochiMesh.sphere(m, A, armR * 1.05F, 12, 8, 0.08F, 0.0F);
			}
			MochiMesh.fist(m, fc, ff[0], ff[2], new Vector3f(ff[1]).negate(), scale * fade, 0.0F, 0.025F, 1.0F);
			if (mass > 0.02F) {
				float mr = S * 0.62F * mass * easeOutBack(Math.min(1.0F, age / 3.0F));
				MochiMesh.blob(m, mix(A, fc, 0.55F), new Vector3f(ff[0]).mul(mr * 1.2F), new Vector3f(ff[2]).mul(mr * 0.85F),
						new Vector3f(ff[1]).mul(mr * 0.85F), 14, 10, 1.0F, 0.16F, 0.5F, 0.5F);
			}
			m.submit(c.ps, c.col);
		}

		@Override
		void render(Ctx c, float age) {
			Entity o = c.entity(owner);
			BuzzPose bp = pose(age);
			int ph = bp.phase();
			float k = bp.k();
			boolean fp = c.firstPersonSelf(owner);
			Vec3 sh = lastSh;
			if (o != null) {
				float yaw = !Float.isNaN(bp.yaw()) ? bp.yaw()
						: o instanceof LivingEntity le ? Mth.rotLerp(c.partial, le.yBodyRotO, le.yBodyRot) : o.getViewYRot(c.partial);
				sh = fp ? shoulder(c, owner, 1.0F, null) : shoulderAt(o.getPosition(c.partial), yaw, buzzLean(ph, k), o.getBbHeight() / 1.8F);
				lastSh = sh;
			}
			if (sh == null) {
				return;
			}
			Vec3 lk = o != null ? o.getViewVector(c.partial) : look;
			Vec3 flat = new Vec3(lk.x, 0, lk.z);
			flat = flat.lengthSqr() < 1.0E-4 ? new Vec3(0, 0, 1) : flat.normalize();
			Vec3 fwd = path != null ? path.fwd : flat;
			Vec3 up = new Vec3(0, 1, 0);
			float tau = grabAge < 0 ? -1.0F : age - grabAge;
			boolean back = ph == B_RETRACT || ph == B_END;
			float q = back ? sm(k) : 0.0F;

			Vec3 rest = sh.add(flat.scale(0.55)).add(0, -0.25, 0);
			if (grabAge < 0) {
				renderFist(c, age, ph, k, sh, fp, rest);   // avant la saisie (ou si elle rate) : un coup de poing
				return;
			}

			// ---- taille : le poing collé à l'ennemi gonfle en une énorme masse, les pointes sortent (noire d'un coup avec le
			// Haki : le poing l'était déjà)
			float R = MochiTimes.C_MASS * (0.45F + 0.55F * easeOutBack(Mth.clamp((tau - 0.5F) / 6.0F, 0.0F, 1.0F)));
			float grow = sm((tau - 1.5F) / 5.0F);
			R *= 1.0F - 0.85F * q;
			grow *= 1.0F - sm(q * 1.6F);
			float coat = 1.0F;

			// ---- centre de la masse
			Vec3 M;
			Vec3 tc = target >= 0 ? targetCenter(c) : null;
			boolean held = path != null && !back && tau >= 0 && tau < MochiTimes.C_RELEASE;
			if (held) {
				Entity te = c.entity(target);
				Minecraft mc = Minecraft.getInstance();
				// la cible reste au bout de la masse, même pendant qu'elle gonfle
				M = tc != null && te != mc.player ? tc.subtract(path.attach(tau).scale(R * 1.1 + te.getBbWidth() * 0.35)) : path.mass(tau);
			} else if (ph == B_RETRACT) {
				M = path.slamMass().lerp(rest, q);
			} else {
				M = (endFrom != null ? endFrom : rest).lerp(rest, q);
			}
			lastMass = M;
			// contact : la masse touche le sol (ce que voit le joueur, même si la cible affichée a un léger retard)
			if (path != null && contactAge < 0 && tau >= MochiTimes.C_SMASH_AT + 1 && M.y < path.slamMass().y + 0.7) {
				contactAge = age;
			}
			float ti = contactAge < 0 ? -1.0F : age - contactAge;

			// ---- courbe du bras (point de contrôle). Le corps ne tourne pas : pendant la rotation, le bras monte de l'épaule
			// au-dessus de la tête et rejoint la masse (lasso), en traînant derrière elle ; en montant il se redresse jusqu'à
			// être tendu droit ; ensuite il reste droit et raide comme le manche d'un marteau jusqu'à l'écrasement.
			Vec3 mid = sh.lerp(M, 0.5);
			Vec3 ctrl;
			switch (ph) {
				case B_STICK -> ctrl = mid.add(0, 0.1 + 0.3 * Mth.sin(k * Mth.PI * 2.0F) * (1.0F - k), 0);   // le bras tendu vibre après le coup
				case B_PULL -> ctrl = mid.add(0, 0.1, 0).lerp(lasso(sh, M, fp, Vec3.ZERO), sm(k));
				case B_SPIN, B_LIFT -> {
					Vec3 vel = path.mass(tau + 0.5F).subtract(path.mass(tau - 0.5F));
					float straight = ph == B_LIFT ? sm(k) : 0.0F;
					ctrl = lasso(sh, M, fp, vel).lerp(mid, straight);
				}
				case B_IMPACT -> ctrl = mid.add(0, 0.3 * Mth.sin(k * Mth.PI * 3.0F) * (1.0F - k), 0);   // le manche vibre sous le choc
				default -> ctrl = mid;   // bras tendu droit (en haut, pendant le coup, en se rétractant)
			}

			// ---- orientation et déformation de la masse (le bout, où la cible est collée, reste au contact)
			Vector3f Mc = c.rel(M), A = c.rel(sh), C = c.rel(ctrl);
			if (fp) {
				// 1re personne : le bras ne passe jamais contre la caméra (il naît un peu plus loin, le long de sa courbe)
				for (int i = 0; i < 12 && A.length() < 1.5F; i++) {
					A = mix(A, C, 0.12F);
				}
			}
			Vector3f L = held ? new Vector3f((float) path.attach(tau).x, (float) path.attach(tau).y, (float) path.attach(tau).z)
					: norm(new Vector3f(Mc).sub(C));
			float sL = 1.0F, sP = 1.0F;
			if (ph == B_STICK || ph == B_PULL) {
				float d = 0.3F * (1.0F - sm(tau / 6.0F));   // la pâte s'écrase sur l'ennemi qu'elle vient de frapper
				sL = 1.0F - d;
				sP = 1.0F + d * 0.55F;
			} else if (ph == B_SPIN) {
				sL = 1.1F + 0.18F * k;   // étirée par la force centrifuge
				sP = 0.95F;
			} else if (ph == B_SMASH) {
				sL = 1.15F;
				sP = 0.94F;
			} else if (ti >= 0 && !back) {
				// arrêt bref au contact, forte compression, puis détente
				sL = ti < 3.0F ? 0.5F : ti < 6.0F ? Mth.lerp(easeOut((ti - 3.0F) / 3.0F), 0.5F, 1.14F) : Mth.lerp(sm((ti - 6.0F) / 2.0F), 1.14F, 1.0F);
				sP = 1.0F / Mth.sqrt(sL);
			}
			// la masse tourne sur elle-même (en se formant, puis comme une vrille pendant la rotation, la cible reste au bout)
			float spin = age < MochiTimes.C_PREP ? age * age * 0.025F : MochiTimes.C_PREP * MochiTimes.C_PREP * 0.025F;
			if (tau >= MochiTimes.C_SPIN_AT) {
				float s = Math.min(tau, MochiTimes.C_LIFT_AT) - MochiTimes.C_SPIN_AT;
				spin += 0.0045F * s * s;
				if (tau > MochiTimes.C_LIFT_AT) {
					// sur la montée, la vrille ralentit puis s'arrête
					float w = 0.009F * MochiTimes.C_SPIN, d = Math.min(tau - MochiTimes.C_LIFT_AT, MochiTimes.C_LIFT);
					spin += w * d - w * d * d / (2.0F * MochiTimes.C_LIFT);
				}
			}
			MochiMesh.Mesh m = c.mesh(M, owner, age);
			m.hakiLift = 0.035F;   // noir un peu moins profond : les reliefs de la masse se lisent
			if (R > 0.05F) {
				MochiMesh.buzzMass(m, Mc, L, R, sL, sP, spin, grow, haki(c.level, owner, c.partial), coat, !held);
			}
			// le poing qui vient de frapper reste un instant écrasé sur l'ennemi, puis la masse qui gonfle l'avale
			if (held && tc != null && tau < 3.5F) {
				float fs = MochiTimes.C_FIST * (1.0F - sm((tau - 1.0F) / 2.5F));
				if (fs > 0.05F) {
					Vector3f[] ff = MochiMesh.frame(L);
					Vector3f fc = plus(c.rel(tc), L, -(MochiTimes.C_FIST * 0.72F + 0.3F));
					float sq = 1.0F - Math.min(1.0F, tau / 3.0F);
					MochiMesh.fist(m, fc, ff[0], ff[2], new Vector3f(ff[1]).negate(), fs, 0.95F * sq * sq, 0.025F, 1.0F);
				}
			}

			// ---- bras : de l'épaule (le vrai bras est caché) jusque DANS la masse, du côté d'où il arrive (il la tient
			// toujours, comme le manche d'un marteau tient sa tête) ; blanc, le noir monte près de la masse
			Vector3f B = R > 0.05F ? plus(Mc, norm(new Vector3f(C).sub(Mc)), 0.72F * R) : new Vector3f(Mc);
			float len = A.distance(C) + C.distance(B);
			float ra = (fp ? 0.13F : 0.22F) * (1.0F - 0.3F * q);
			float rb = (fp ? 0.3F : 0.56F) * Mth.clamp(R / MochiTimes.C_MASS + 0.2F, 0.4F, 1.0F);
			MochiMesh.arm(m, A, C, B, ra, rb, Mth.clamp((len - 3.0F) / 14.0F, 0.0F, 0.32F), 0.0F, coat, hakiStart(len, 1.4F), true, 0.08F);
			if (!fp) {
				MochiMesh.sphere(m, A, ra * 1.18F, 12, 8, 0.06F, 0.0F);
			}
			if (R < 0.35F) {
				MochiMesh.sphere(m, B, rb * 1.05F, 12, 8, 0.08F, 0.0F);
			}

			// ---- l'ennemi collé : bandes et fils de pâte blanche qui le retiennent contre la masse
			if (held && tc != null && tau < MochiTimes.C_IMPACT + 4) {
				Entity te = c.entity(target);
				float w = te.getBbWidth(), h = te.getBbHeight();
				float wrap = easeOutBack(Math.min(1.0F, tau / 3.0F)) * (1.0F - sm((tau - MochiTimes.C_IMPACT) / 4.0F));
				if (wrap > 0.02F) {
					Vector3f T = c.rel(tc);
					MochiMesh.torus(m, plus(T, UP, h * 0.12F), UP, (w * 0.5F + 0.1F) * wrap, 0.1F * wrap, 22, 8, 0.15F, age * 0.2F, 0.0F);
					MochiMesh.torus(m, plus(T, UP, -h * 0.22F), UP, (w * 0.5F + 0.08F) * wrap, 0.08F * wrap, 20, 8, 0.15F, age * 0.2F + 2.0F, 0.0F);
					Vector3f e1 = new Vector3f(), e2 = new Vector3f();
					GuraMesh.basis(L, e1, e2);
					Vector3f tipC = plus(Mc, L, 1.3F * R * sL * 0.75F);
					for (int i = 0; i < 4; i++) {
						float az = i * 1.5708F + 0.4F;
						Vector3f perp = new Vector3f(e1).mul(Mth.cos(az)).add(new Vector3f(e2).mul(Mth.sin(az)));
						Vector3f from = plus(tipC, perp, R * 0.55F);
						Vector3f to = plus(plus(T, perp, w * 0.45F), UP, (i % 2 == 0 ? 0.22F : -0.3F) * h);
						Vector3f sag = mix(from, to, 0.5F).sub(0, 0.15F, 0);
						MochiMesh.sweep(m, new Vector3f[] {from, sag, to}, new float[] {0.09F * wrap, 0.05F * wrap, 0.07F * wrap}, new float[] {0, 0, 0}, 8,
								false, true, 0.0F);
					}
				}
			}

			// ---- traînées de pâte qui suivent l'arc de la rotation (et le début de la montée)
			if (ph == B_SPIN || (ph == B_LIFT && k < 0.5F)) {
				Vec3 now = path.mass(tau);
				for (int f = 0; f < 3; f++) {
					int n = 6;
					Vector3f[] pts = new Vector3f[n];
					float[] rr = new float[n], hh = new float[n];
					for (int j = 0; j < n; j++) {
						float b2 = j * (0.16F + 0.05F * f);
						Vec3 p = path.mass(tau - b2).subtract(now);
						float qq = (float) j / (n - 1);
						float wave = 0.22F * Mth.sin(j * 1.7F + age * 0.9F + f * 2.0F) * qq;
						pts[j] = new Vector3f(Mc).add((float) p.x, (float) p.y, (float) p.z).add(0, -0.5F + f * 0.5F + wave - 0.35F * qq * qq, 0);
						rr[j] = (0.28F - 0.05F * f) * (1.0F - qq * 0.8F);
						hh[j] = 0.0F;
					}
					MochiMesh.sweepSmooth(m, pts, rr, hh, 2, 8, false, true, 0.0F);
				}
			}

			// ---- écrasement : la pâte blanche gicle et s'étale sur le sol autour de l'ennemi écrasé
			if (path != null && endAge < 0 && ti >= 0) {
				float fadeOut = 1.0F - sm(q * 1.3F);
				float rr = (R * 1.1F + 2.6F * easeOut(ti / 4.0F)) * fadeOut;
				Vector3f g = c.rel(path.slam).add(0, 0.12F, 0);
				for (int i = 0; i < 14; i++) {
					float a = i * 0.4488F + 0.25F;
					float rad = rr * (0.92F + 0.12F * Mth.sin(i * 2.3F));
					Vector3f p = new Vector3f(g).add(Mth.cos(a) * rad, 0, Mth.sin(a) * rad);
					float lr = 0.46F * (0.8F + 0.4F * ((i * 7) % 3) / 2.0F) * fadeOut;
					MochiMesh.blob(m, p, new Vector3f(lr * 1.25F, 0, 0), new Vector3f(0, lr * 0.6F, 0), new Vector3f(0, 0, lr * 1.25F), 10, 6, 1.0F, 0.12F,
							0.0F);
				}
				MochiMesh.blob(m, g, new Vector3f(rr * 0.95F, 0, 0), new Vector3f(0, 0.16F * fadeOut, 0), new Vector3f(0, 0, rr * 0.95F), 20, 6, 1.0F, 0.08F,
						0.0F);
			}
			m.submit(c.ps, c.col);
		}
	}

	// ================================================================== mochi collé, éclaboussures

	/** Mochi collé sur une entité : pieds pris dans la pâte (immobilisée) ou quelques gouttes (ralentie). */
	static final class Stick extends Fx {
		final int target;
		final float width;
		final boolean rooted;

		Stick(double now, int target, float width, boolean rooted, int ticks) {
			super(now, ticks, 0);
			this.target = target;
			this.width = Math.max(0.4F, width);
			this.rooted = rooted;
		}

		@Override
		void render(Ctx c, float age) {
			Vec3 p = c.pos(target);
			if (p == null || c.firstPersonSelf(target) || heldByBuzz(target, c.partial)) {
				return;
			}
			float grow = easeOutBack(age / 4.0F) * (1.0F - sm((age - (life - 8)) / 8.0F));
			if (grow <= 0.02F) {
				return;
			}
			Vector3f o = c.rel(p);
			MochiMesh.Mesh m = c.mesh(p.add(0, 0.5, 0), -1, age);
			float w = width;
			if (rooted) {
				MochiMesh.blob(m, new Vector3f(o).add(0, 0.3F * grow, 0), new Vector3f(w * 0.72F * grow, 0, 0), new Vector3f(0, 0.42F * grow, 0),
						new Vector3f(0, 0, w * 0.72F * grow), 14, 8, 1.0F, 0.08F, 0.0F);
				for (int i = 0; i < 7; i++) {
					float th = i * 0.8976F + target;
					float rr = w * 0.85F * grow;
					Vector3f q = new Vector3f(o).add(Mth.cos(th) * rr, 0.08F * grow, Mth.sin(th) * rr);
					MochiMesh.blob(m, q, new Vector3f(0.28F * grow, 0, 0), new Vector3f(0, 0.16F * grow, 0), new Vector3f(0, 0, 0.28F * grow), 8, 6, 1.0F,
							0.1F, 0.0F);
				}
			} else {
				for (int i = 0; i < 3; i++) {
					float th = i * 2.1F + target;
					Vector3f q = new Vector3f(o).add(Mth.cos(th) * w * 0.45F, 0.5F + i * 0.35F, Mth.sin(th) * w * 0.45F);
					MochiMesh.blob(m, q, new Vector3f(0.16F * grow, 0, 0), new Vector3f(0, 0.2F * grow, 0), new Vector3f(0, 0, 0.16F * grow), 8, 6, 1.0F,
							0.12F, 0.0F);
				}
				MochiMesh.blob(m, new Vector3f(o).add(0, 0.06F, 0), new Vector3f(w * 0.55F * grow, 0, 0), new Vector3f(0, 0.08F * grow, 0),
						new Vector3f(0, 0, w * 0.55F * grow), 10, 6, 1.0F, 0.06F, 0.0F);
			}
			m.submit(c.ps, c.col);
		}
	}

	/** Éclaboussure : gouttes de mochi projetées qui retombent, galette qui s'étale au point d'impact. */
	static final class Splat extends Fx {
		final Vec3 at, dir;
		final float size;
		final boolean ground;
		final int owner;
		final Vec3[] vel;
		final float[] rad;

		Splat(double now, Vec3 at, Vec3 dir, float size, boolean ground, int ticks, int owner) {
			super(now, ticks, 0);
			this.at = at;
			this.dir = dir.lengthSqr() < 1.0E-6 ? new Vec3(0, 1, 0) : dir.normalize();
			this.size = size;
			this.ground = ground;
			this.owner = owner;
			int n = ground ? 12 : size < 0.5F ? 2 : 7;
			vel = new Vec3[n];
			rad = new float[n];
			java.util.Random r = new java.util.Random(Double.doubleToLongBits(at.x * 31 + at.z) ^ (long) now ^ Double.doubleToLongBits(at.y));
			for (int i = 0; i < n; i++) {
				Vec3 rnd = new Vec3(r.nextGaussian(), r.nextGaussian(), r.nextGaussian()).normalize();
				vel[i] = this.dir.scale(0.12 + 0.12 * r.nextDouble()).add(rnd.scale(0.16)).scale(size * 1.4).add(0, ground ? 0.25 : 0.06, 0);
				rad[i] = (0.07F + 0.07F * r.nextFloat()) * (0.6F + size);
			}
		}

		@Override
		void render(Ctx c, float age) {
			if (owner >= 0 && c.firstPersonSelf(owner)) {
				return;   // trou dans son propre corps : rien devant sa caméra
			}
			Vector3f o = c.rel(at);
			float t = age, fade = 1.0F - sm((age - life * 0.5F) / (life * 0.5F));
			if (fade <= 0.02F) {
				return;
			}
			MochiMesh.Mesh m = c.mesh(at, -1, age);
			for (int i = 0; i < vel.length; i++) {
				Vec3 v = vel[i];
				Vector3f q = new Vector3f(o).add((float) (v.x * t), (float) (v.y * t - 0.02 * t * t), (float) (v.z * t));
				float r = rad[i] * fade;
				Vector3f d = new Vector3f((float) v.x, (float) (v.y - 0.04 * t), (float) v.z);
				Vector3f[] fr = MochiMesh.frame(d.lengthSquared() < 1.0E-6F ? UP : d);
				MochiMesh.blob(m, q, fr[0].mul(r * 1.5F), fr[1].mul(r), fr[2].mul(r), 8, 5, 1.0F, 0.0F, 0.0F);
			}
			if (ground) {
				float s = size * 1.6F * easeOut(age / 3.0F) * fade;
				MochiMesh.blob(m, new Vector3f(o).add(0, 0.04F, 0), new Vector3f(s, 0, 0), new Vector3f(0, 0.12F * fade, 0), new Vector3f(0, 0, s), 16, 6,
						1.0F, 0.1F, 0.0F);
			}
			m.submit(c.ps, c.col);
		}
	}
}
