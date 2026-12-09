package minepiece.noah.client.render;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import minepiece.noah.client.gura.GuraMesh;
import minepiece.noah.entity.MorganEntity;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Effets des attaques du Capitaine Morgan, en vraie géométrie 3D (aucune particule), joués par chaque client d'après
 * l'action synchronisée de l'entité :
 *  - coup de hache : reflet sur la lame levée, traînée d'acier en croissant (en volume, avec un tranchant lumineux),
 *    impact au sol (fissures, éclats de roche, anneau de poussière) ;
 *  - frappe sismique : disque rouge d'alerte qui se remplit (portée de l'onde) et cailloux qui sautent pendant l'armé,
 *    grande traînée, puis fissures qui suivent le terrain, dalles de sol soulevées, rochers projetés qui rebondissent,
 *    mur de poussière circulaire, anneaux d'onde de choc et bouffées de poussière ;
 *  - ruée : flèches rouges au sol vers où il va foncer, coups de pied au sol, vapeur par le nez ; en courant, images
 *    rémanentes (dessinées par {@link MorganRenderer}), cône d'air fendu devant lui, lignes de vitesse, poussière ;
 *    dérapage (sillons creusés et mottes de terre), choc frontal s'il touche quelqu'un ;
 *  - contre un mur : fissures dans le mur, morceaux du mur projetés, puis étoiles en 3D qui tournent autour de sa tête.
 * Les effets « attachés » (traînée, alerte, flèches, cône, étoiles) sont recalculés à chaque image depuis la pose de
 * l'entité ; les autres sont posés dans le monde et vivent quelques secondes.
 */
public final class MorganFx {
	private static final Identifier TRAIL = MinePiece.id("textures/fx/morgan/trail.png");
	private static final Identifier WHITE = MinePiece.id("textures/fx/morgan/white.png");
	private static final Identifier CHEVRON = MinePiece.id("textures/fx/morgan/chevron.png");
	private static final Identifier PUFF = MinePiece.id("textures/fx/morgan/puff.png");
	private static final Identifier DUST_WALL = MinePiece.id("textures/fx/morgan/dust_wall.png");
	private static final Identifier CRACK = MinePiece.id("textures/fx/morgan/crack.png");
	private static final Identifier WIND = MinePiece.id("textures/fx/morgan/wind.png");
	private static final Identifier GLINT = MinePiece.id("textures/fx/morgan/glint.png");

	private static final int DUST = 0xD8CDBA;
	private static final int STEEL = 0xE4ECF6;
	private static final int WARNING = 0xE3222C;
	private static final int CRACK_COLOR = 0x1A130E;
	private static final Vector3f UP = new Vector3f(0, 1, 0);

	private static final List<Fx> EFFECTS = new ArrayList<>();
	private static final Map<Integer, Track> TRACKS = new HashMap<>();
	private static final int MAX_EFFECTS = 220;
	private static final double RANGE = 96.0;
	/** Durée de vie d'une image rémanente de la ruée (ticks). */
	public static final float GHOST_LIFE = 7.0F;
	private static int stamp;

	private MorganFx() {}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (!mc.isPaused()) tick(mc);
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(MorganFx::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clear());
	}

	public static void clear() {
		EFFECTS.clear();
		TRACKS.clear();
	}

	private static void add(Fx fx) {
		if (EFFECTS.size() >= MAX_EFFECTS) EFFECTS.remove(0);
		EFFECTS.add(fx);
	}

	// ------------------------------------------------------------------ suivi des actions (tick client)

	/** Action suivie pour une entité : début, type, dernier instant traité (chaque effet ne part qu'une fois). */
	private static final class Track {
		int start = Integer.MIN_VALUE;
		int type;
		int lastT = -1;
		int seen;
		Furrow furrow;
	}

	/** Repère de l'entité : position des pieds, avant (direction du corps) et droite (côté de la hache). */
	private record Frame(Vec3 pos, Vec3 fwd, Vec3 right, float yaw) {
		static Frame of(MorganEntity m, float pt) {
			float yaw = Mth.rotLerp(pt, m.yBodyRotO, m.yBodyRot);
			Vec3 fwd = Vec3.directionFromRotation(0.0F, yaw);
			return new Frame(m.getPosition(pt), fwd, new Vec3(-fwd.z, 0.0, fwd.x), yaw);
		}

		Vec3 at(double forward, double up, double side) {
			return this.pos.add(this.fwd.scale(forward)).add(this.right.scale(side)).add(0.0, up, 0.0);
		}

		/** Un point donné par la pose (avant, hauteur, droite ; voir MorganPose). */
		Vec3 at(Vector3f local) {
			return at(local.x, local.y, local.z);
		}

		/** Une direction donnée par la pose (avant, hauteur, droite). */
		Vector3f dir(Vector3f local) {
			return new Vector3f((float) (this.fwd.x * local.x + this.right.x * local.z), local.y, (float) (this.fwd.z * local.x + this.right.z * local.z));
		}

		Vector3f fwdF() {
			return new Vector3f((float) this.fwd.x, 0, (float) this.fwd.z);
		}

		Vector3f rightF() {
			return new Vector3f((float) this.right.x, 0, (float) this.right.z);
		}
	}

	static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null || mc.player == null) {
			clear();
			return;
		}
		double now = level.getGameTime();
		EFFECTS.removeIf(fx -> now - fx.born > fx.life || now < fx.born - 40);
		Vec3 cam = mc.gameRenderer.mainCamera().position();
		stamp++;
		for (Entity e : level.entitiesForRendering()) {
			if (!(e instanceof MorganEntity m) || m.distanceToSqr(cam) > RANGE * RANGE) continue;
			Track tr = TRACKS.computeIfAbsent(m.getId(), k -> new Track());
			tr.seen = stamp;
			track(level, m, tr, now);
		}
		TRACKS.values().removeIf(tr -> tr.seen != stamp);
	}

	/** La pose de Morgan pendant l'action donnée, à l'instant t (pt : fraction de tick pour la marche et le regard). */
	private static MorganPose pose(MorganPose p, MorganEntity m, float pt, int action, float t) {
		float yaw = Mth.wrapDegrees(Mth.rotLerp(pt, m.yHeadRotO, m.yHeadRot) - Mth.rotLerp(pt, m.yBodyRotO, m.yBodyRot));
		return p.compute(action, t, MorganPose.runPhase(action, t, m.previousActionTime()), m.walkAnimation.position(pt), m.walkAnimation.speed(pt),
				m.tickCount + pt).solve(yaw * Mth.DEG_TO_RAD, m.getXRot(pt) * Mth.DEG_TO_RAD);
	}

	private static boolean at(Track tr, int t, int n) {
		return tr.lastT < n && t >= n;
	}

	private static void track(ClientLevel level, MorganEntity m, Track tr, double now) {
		int t = Mth.floor(m.actionTime(0.0F));
		int start = m.tickCount - t;
		if (start != tr.start) {
			int prevType = tr.type, prevT = tr.lastT;
			tr.start = start;
			tr.type = m.actionType(0.0F);
			tr.lastT = -1;
			tr.furrow = null;
			if (tr.type == MorganEntity.ACTION_CHARGE_END && prevType == MorganEntity.ACTION_CHARGE
					&& prevT < MorganEntity.CHARGE_LENGTH - 2) {
				chargeHit(level, Frame.of(m, 1.0F), now);
			}
		}
		if (t == tr.lastT) return;                    // monde figé : rien de neuf
		m.ghosts.removeIf(g -> m.tickCount - g.born() > GHOST_LIFE + 1 || g.born() > m.tickCount);
		Frame f = Frame.of(m, 1.0F);
		var rnd = m.getRandom();
		int seed = m.getId() * 31 + start;
		switch (m.actionType(0.0F)) {
			case MorganEntity.ACTION_SWING -> {
				if (at(tr, t, MorganEntity.SWING_HIT)) {
					Vector3f tip = pose(new MorganPose(), m, 1.0F, MorganEntity.ACTION_SWING, MorganEntity.SWING_HIT).blade(0.7F, 1.0F, new Vector3f());
					Vec3 impact = f.at(tip.x + 0.1, 0.0, tip.z);
					add(new GroundCrack(now, level, impact, 1.6F, seed, 5, 4, 6));
					add(new ShockRing(now, impact, 2.2F, 11, 1));
					for (int i = 0; i < 5; i++) {
						double a = rnd.nextDouble() * Mth.TWO_PI;
						add(new Puff(now, level, impact.add(Math.cos(a) * 0.4, 0.15, Math.sin(a) * 0.4),
								new Vec3(Math.cos(a) * 0.06, 0.03, Math.sin(a) * 0.06), 0.18F, 0.5F, 16, 0.75F));
					}
				}
			}
			case MorganEntity.ACTION_SLAM -> {
				Vec3 impact = f.at(2.2, 0.0, 0.0);
				if (at(tr, t, 1)) add(new Pebbles(now, level, impact, 4.3F, MorganEntity.SLAM_HIT - 1, seed));
				if (at(tr, t, MorganEntity.SLAM_HIT)) slamImpact(level, impact, now, seed, rnd);
			}
			case MorganEntity.ACTION_CHARGE -> {
				if (t < MorganEntity.CHARGE_RUN) {
					if (at(tr, t, 3) || at(tr, t, 8)) {
						Vec3 foot = f.at(0.1, 0.0, t < 6 ? 0.25 : -0.25);
						add(new ShockRing(now, foot, 1.4F, 9, 1));
						Debris d = new Debris(now, foot, 40);
						for (int i = 0; i < 4; i++) {
							double a = rnd.nextDouble() * Mth.TWO_PI;
							d.add(level, foot.add(Math.cos(a) * 0.3, 0.05, Math.sin(a) * 0.3),
									new Vec3(Math.cos(a) * 0.05, 0.2 + rnd.nextDouble() * 0.12, Math.sin(a) * 0.05), 0.05F + rnd.nextFloat() * 0.05F, rnd);
						}
						add(d);
						for (int i = 0; i < 3; i++) {
							double a = rnd.nextDouble() * Mth.TWO_PI;
							add(new Puff(now, level, foot.add(Math.cos(a) * 0.25, 0.1, Math.sin(a) * 0.25),
									new Vec3(Math.cos(a) * 0.05, 0.02, Math.sin(a) * 0.05), 0.15F, 0.42F, 14, 0.7F));
						}
					}
					if (t % 3 == 0) noseSteam(level, m, f, t, now, 0.75F);
					if (at(tr, t, MorganEntity.CHARGE_RUN - 1)) {
						add(new PathFade(now, level, f, (float) (MorganEntity.CHARGE_SPEED * (MorganEntity.CHARGE_LENGTH - MorganEntity.CHARGE_RUN))));
					}
				} else {
					if (t % 2 == 0) {
						m.ghosts.add(new MorganEntity.Ghost(m.getX(), m.getY(), m.getZ(), m.yBodyRot, m.yHeadRot - m.yBodyRot, m.getXRot(),
								m.walkAnimation.position(), m.walkAnimation.speed(), t, m.tickCount));
						Vec3 foot = f.at(-0.2, 0.0, rnd.nextBoolean() ? 0.2 : -0.2);
						add(new Puff(now, level, foot.add(0.0, 0.15, 0.0), f.fwd.scale(-0.04).add(0.0, 0.02, 0.0), 0.2F, 0.6F, 16, 0.7F));
					}
					for (int i = 0; i < 3; i++) {
						Vec3 s = f.at(-0.1 + rnd.nextDouble() * 0.6, 0.25 + rnd.nextDouble() * 1.9, (rnd.nextDouble() - 0.5) * 1.8);
						add(new SpeedLine(now, s, f.fwd.scale(-1.0), 1.2F + rnd.nextFloat() * 1.3F));
					}
				}
			}
			case MorganEntity.ACTION_CHARGE_END -> {
				if (tr.furrow == null) {
					tr.furrow = new Furrow(now, level, f);
					add(tr.furrow);
				}
				if (t < 7) {
					tr.furrow.addPoint(level, f, rnd);
					if (t % 2 == 0) {
						Debris d = new Debris(now, f.pos, 45);
						for (int side = -1; side <= 1; side += 2) {
							Vec3 foot = f.at(0.35, 0.05, 0.22 * side);
							d.add(level, foot, f.fwd.scale(0.18 + rnd.nextDouble() * 0.1).add(f.right.scale(0.05 * side)).add(0.0, 0.18 + rnd.nextDouble() * 0.1, 0.0),
									0.05F + rnd.nextFloat() * 0.05F, rnd);
							add(new Puff(now, level, foot.add(0.0, 0.1, 0.0), f.fwd.scale(0.06).add(0.0, 0.02, 0.0), 0.18F, 0.55F, 18, 0.7F));
						}
						add(d);
					}
				}
			}
			case MorganEntity.ACTION_DAZED -> {
				if (at(tr, t, 0)) wallHit(level, f, now, seed, rnd);
			}
			case MorganEntity.ACTION_ROAR -> {
				if (at(tr, t, MorganEntity.ROAR_BURST)) roarBurst(level, f, now, seed, rnd);
				if (t >= MorganEntity.ROAR_BURST && t < 22 && t % 2 == 0) {
					// son souffle : vapeur crachée vers le ciel
					MorganPose p = pose(new MorganPose(), m, 1.0F, MorganEntity.ACTION_ROAR, t);
					Vec3 mouth = f.at(p.head(0.0F, -2.4F, -4.8F, new Vector3f()));
					Vec3 out = f.at(p.head(0.0F, -2.9F, -9.0F, new Vector3f())).subtract(mouth).normalize();
					add(new Puff(now, level, mouth, out.scale(0.09 + rnd.nextDouble() * 0.04), 0.1F, 0.42F, 14, 0.7F, 0xF4F6FA));
				}
			}
			default -> {
				// enragé (moins de la moitié de sa vie) : il souffle de la vapeur par le nez
				if (m.isAlive() && m.getHealth() < m.getMaxHealth() * 0.5F && m.tickCount % 30 == 0) noseSteam(level, m, f, 0, now, 0.6F);
			}
		}
		tr.lastT = t;
	}

	/** Deux jets de vapeur par les narines (position et direction données par la vraie pose de la tête). */
	private static void noseSteam(ClientLevel level, MorganEntity m, Frame f, int t, double now, float alpha) {
		MorganPose p = pose(new MorganPose(), m, 1.0F, m.actionType(0.0F), t);
		for (int side = -1; side <= 1; side += 2) {
			Vec3 n = f.at(p.head(-0.75F * side, -3.0F, -4.65F, new Vector3f()));
			Vec3 out = f.at(p.head(-1.6F * side, -2.2F, -8.0F, new Vector3f())).subtract(n).normalize();
			add(new Puff(now, level, n, out.scale(0.07), 0.05F, 0.2F, 11, alpha, 0xF4F6FA));
		}
	}

	/** Rugissement : le sol tremble autour de lui (cailloux qui sautent), onde au sol et dans l'air, poussière chassée. */
	private static void roarBurst(ClientLevel level, Frame f, double now, int seed, net.minecraft.util.RandomSource rnd) {
		add(new Pebbles(now, level, f.pos, 3.6F, 16, seed));
		add(new ShockRing(now, f.pos, 4.4F, 13, 2));
		add(new ShockRing(now, f.at(0.0, 1.3, 0.0), 3.0F, 10, 1));
		for (int i = 0; i < 10; i++) {
			double a = i * Mth.TWO_PI / 10 + rnd.nextDouble() * 0.4;
			add(new Puff(now, level, f.pos.add(Math.cos(a) * 0.7, 0.15, Math.sin(a) * 0.7), new Vec3(Math.cos(a) * 0.14, 0.02, Math.sin(a) * 0.14),
					0.2F, 0.6F, 20, 0.6F));
		}
	}

	private static void slamImpact(ClientLevel level, Vec3 c, double now, int seed, net.minecraft.util.RandomSource rnd) {
		add(new GroundCrack(now, level, c, (float) 4.5, seed, 9, 16, 18));
		add(new ShockRing(now, c, 5.2F, 14, 2));
		add(new DustWall(now, level, c, 5.0F));
		add(new Flash(now, c.add(0.0, 0.4, 0.0), 2.4F, 5));
		for (int i = 0; i < 12; i++) {
			double a = i * Mth.TWO_PI / 12 + rnd.nextDouble() * 0.4, r = 0.8 + rnd.nextDouble() * 1.4;
			add(new Puff(now, level, c.add(Math.cos(a) * r, 0.2, Math.sin(a) * r), new Vec3(Math.cos(a) * 0.12, 0.035, Math.sin(a) * 0.12),
					0.3F, 0.95F + rnd.nextFloat() * 0.3F, 28, 0.75F));
		}
	}

	/** Coup de lariat à pleine vitesse : onde de choc verticale devant lui, rayons et éclair. */
	private static void chargeHit(ClientLevel level, Frame f, double now) {
		Vec3 p = f.at(1.1, 1.15, 0.35);
		add(new ImpactBurst(now, p, f.fwdF()));
		add(new Flash(now, p, 1.3F, 4));
	}

	/**
	 * Il percute un mur : point d'impact sur la face du bloc, fissures dans le mur, morceaux projetés, poussière. Le mur
	 * est cherché jusqu'à 3,5 blocs devant lui : côté client, sa position peut avoir quelques ticks de retard.
	 */
	private static void wallHit(ClientLevel level, Frame f, double now, int seed, net.minecraft.util.RandomSource rnd) {
		Vec3 chest = f.at(0.0, 1.1, 0.0);
		Vec3 wall = null;
		BlockState wallState = Blocks.STONE.defaultBlockState();
		BlockPos wallPos = BlockPos.containing(chest);
		for (double s = 0.2; s < 3.5; s += 0.04) {
			Vec3 q = chest.add(f.fwd.scale(s));
			BlockPos bp = BlockPos.containing(q);
			BlockState st = level.getBlockState(bp);
			if (!st.getCollisionShape(level, bp).isEmpty()) {
				wall = chest.add(f.fwd.scale(s - 0.04));
				wallState = st;
				wallPos = bp;
				break;
			}
		}
		if (wall == null) {
			// sonné sans mur devant lui (cas imprévu) : juste un nuage de poussière
			for (int i = 0; i < 4; i++) {
				add(new Puff(now, level, f.at(0.6, 0.6 + rnd.nextDouble(), (rnd.nextDouble() - 0.5) * 0.6), new Vec3(0.0, 0.02, 0.0), 0.2F, 0.6F, 20, 0.6F));
			}
			return;
		}
		add(new WallCrack(now, level, wall, f, seed, BlockTex.of(wallState, level, wallPos)));
		Debris d = new Debris(now, wall, 70);
		for (int i = 0; i < 14; i++) {
			Vec3 at = wall.add(f.right.scale((rnd.nextDouble() - 0.5) * 1.0)).add(0.0, (rnd.nextDouble() - 0.5) * 1.0, 0.0);
			Vec3 v = f.fwd.scale(-0.12 - rnd.nextDouble() * 0.14).add(f.right.scale((rnd.nextDouble() - 0.5) * 0.2)).add(0.0, 0.1 + rnd.nextDouble() * 0.2, 0.0);
			d.add(at, v, 0.06F + rnd.nextFloat() * 0.1F, BlockTex.of(wallState, level, wallPos), light(level, at.subtract(f.fwd.scale(0.5))), rnd,
					f.pos.y);
		}
		add(d);
		for (int i = 0; i < 7; i++) {
			Vec3 at = wall.subtract(f.fwd.scale(0.2)).add(f.right.scale((rnd.nextDouble() - 0.5) * 0.8)).add(0.0, (rnd.nextDouble() - 0.5) * 0.8, 0.0);
			add(new Puff(now, level, at, f.fwd.scale(-0.05).add(0.0, 0.01, 0.0), 0.2F, 0.65F, 24, 0.7F));
		}
		add(new ShockRing(now, wall.subtract(f.fwd.scale(0.1)).add(0.0, -1.05, 0.0), 1.8F, 10, 1));
		add(new Flash(now, wall.subtract(f.fwd.scale(0.1)), 1.1F, 4));
	}

	// ------------------------------------------------------------------ rendu

	public static void render(LevelRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) return;
		var ls = ctx.levelState();
		double now = ls.gameTime + ls.worldPartialTicks;
		Vec3 cam = ls.cameraRenderState.pos;
		Quaternionf camRot = mc.gameRenderer.mainCamera().rotation();
		Ctx c = new Ctx(ctx.poseStack(), ctx.submitNodeCollector(), cam, camRot, level);
		// effets posés dans le monde : groupés par type de rendu
		List<Fx> live = new ArrayList<>();
		for (Fx fx : EFFECTS) {
			float age = (float) (now - fx.born);
			if (age >= 0 && age <= fx.life) live.add(fx);
		}
		if (!live.isEmpty()) {
			c.col.submitCustomGeometry(c.ps, RenderTypes.entityTranslucent(PUFF), (pose, vc) -> {
				for (Fx fx : live) if (fx instanceof Puff p) p.draw(c, vc, pose, (float) (now - fx.born));
			});
			c.col.submitCustomGeometry(c.ps, GuraMesh.blockType(), (pose, vc) -> {
				for (Fx fx : live) fx.drawBlocks(c, vc, pose, (float) (now - fx.born));
			});
			c.col.submitCustomGeometry(c.ps, RenderTypes.entityTranslucent(CRACK), (pose, vc) -> {
				for (Fx fx : live) fx.drawCracks(c, vc, pose, (float) (now - fx.born));
			});
			for (Fx fx : live) fx.render(c, (float) (now - fx.born));
		}
		// effets attachés à Morgan (suivent sa pose à chaque image)
		for (Entity e : level.entitiesForRendering()) {
			if (e instanceof MorganEntity m && m.distanceToSqr(cam) < RANGE * RANGE) attached(c, m, mc);
		}
	}

	private static void attached(Ctx c, MorganEntity m, Minecraft mc) {
		float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(!c.level.tickRateManager().isEntityFrozen(m));
		int type = m.actionType(pt);
		float t = m.actionTime(pt);
		if (type == 0) return;
		Frame f = Frame.of(m, pt);
		switch (type) {
			case MorganEntity.ACTION_SWING -> {
				glint(c, m, f, pt, type, t, MorganEntity.SWING_HIT - 6.0F, 4.5F, 1.1F);
				trail(c, m, f, pt, type, t, 1.0F, 3.2F, 6.5F, 0.09F);
			}
			case MorganEntity.ACTION_SLAM -> {
				telegraph(c, f, t, MorganEntity.SLAM_HIT);
				glint(c, m, f, pt, type, t, MorganEntity.SLAM_HIT - 9.5F, 5.5F, 1.4F);
				trail(c, m, f, pt, type, t, 1.5F, 5.0F, 8.5F, 0.11F);
			}
			case MorganEntity.ACTION_CHARGE -> {
				if (t < MorganEntity.CHARGE_RUN) path(c, f, t);
				else bowWave(c, f, t - MorganEntity.CHARGE_RUN);
			}
			case MorganEntity.ACTION_DAZED -> stars(c, m, f, pt, t);
			default -> {}
		}
	}

	// ------------------------------------------------------------------ effets attachés

	/**
	 * Traînée de la hache : ruban d'acier tendu entre les positions successives du tranchant, recalculées d'après la
	 * vraie pose (la traînée colle donc à la lame, quels que soient la fente, le buste ou le genou à terre). La tête suit
	 * la lame pendant le passage (voir {@link MorganPose#strike}), la queue suit en retard puis le croissant se referme.
	 * En volume : trois couches décalées sur le côté et un tranchant lumineux qui les relie.
	 * @param lag retard de la queue ; tailDur : durée de la queue ; life : fin de l'effet (ticks depuis le début du passage)
	 */
	private static void trail(Ctx c, MorganEntity m, Frame f, float pt, int action, float t, float lag, float tailDur, float life, float thick) {
		float[] win = MorganPose.strike(action);
		if (win == null) return;
		float d = t - win[0], dur = win[1] - win[0];
		if (d <= 0.0F || d > life) return;
		float head = win[0] + Math.min(d, dur);
		float tail = win[0] + dur * sm((d - lag) / tailDur);
		if (head - tail < 0.04F) return;
		float alpha = d < dur + 1.0F ? 1.0F : 1.0F - sm((d - dur - 1.0F) / (life - dur - 1.0F));
		int n = 28;
		Vector3f[] outer = new Vector3f[n + 1], inner = new Vector3f[n + 1], radial = new Vector3f[n + 1];
		float[] a = new float[n + 1];
		MorganPose p = new MorganPose();
		Vector3f tmp = new Vector3f();
		for (int i = 0; i <= n; i++) {
			float s = (float) i / n;                                   // 0 = queue, 1 = tête
			pose(p, m, pt, action, Mth.lerp(s, tail, head));
			Vector3f in = c.rel(f.at(p.blade(0.2F, 0.25F, tmp)));
			Vector3f out = c.rel(f.at(p.blade(1.0F, 1.0F, tmp)));
			out.sub(in).mul(1.1F).add(in);
			radial[i] = new Vector3f(out).sub(in).normalize();
			inner[i] = new Vector3f(out).lerp(in, 0.15F + 0.85F * (float) Math.sqrt(s));
			outer[i] = out;
			a[i] = alpha * (float) Math.pow(s, 0.6F);
		}
		Vector3f side = f.dir(p.bladeNormal(tmp)).normalize();
		// cœur d'acier sombre (contraste sur le ciel clair), sur la moitié intérieure
		c.col.submitCustomGeometry(c.ps, RenderTypes.entityTranslucent(TRAIL), (pose, vc) -> {
			for (int i = 0; i < n; i++) {
				Vector3f m0 = new Vector3f(inner[i]).lerp(outer[i], 0.72F), m1 = new Vector3f(inner[i + 1]).lerp(outer[i + 1], 0.72F);
				quad(vc, pose, inner[i], m0, m1, inner[i + 1], GuraMesh.argb(a[i] * 0.85F, 0x232B3E), GuraMesh.argb(a[i + 1] * 0.85F, 0x232B3E),
						(float) i / n, (float) (i + 1) / n, 1.0F, 0.3F, side, GuraMesh.FULL_BRIGHT);
			}
		});
		c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(TRAIL), (pose, vc) -> {
			for (int layer = -1; layer <= 1; layer++) {
				Vector3f off = new Vector3f(side).mul(thick * layer);
				float k = layer == 0 ? 1.0F : 0.5F;
				for (int i = 0; i < n; i++) {
					quad(vc, pose, new Vector3f(inner[i]).add(off), new Vector3f(outer[i]).add(off), new Vector3f(outer[i + 1]).add(off),
							new Vector3f(inner[i + 1]).add(off), GuraMesh.argb(a[i] * k, STEEL), GuraMesh.argb(a[i + 1] * k, STEEL),
							(float) i / n, (float) (i + 1) / n, 1.0F, 0.0F, side, GuraMesh.FULL_BRIGHT);
				}
			}
		});
		// tranchant : bande lumineuse qui relie les deux faces, le long du bord extérieur
		c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(GuraMesh.GLOW), (pose, vc) -> {
			Vector3f l = new Vector3f(side).mul(thick * 2.0F), r = new Vector3f(side).mul(-thick * 2.0F);
			for (int i = 0; i < n; i++) {
				Vector3f d0 = new Vector3f(radial[i]).mul(0.05F), d1 = new Vector3f(radial[i + 1]).mul(0.05F);
				quad(vc, pose, new Vector3f(outer[i]).add(l).sub(d0), new Vector3f(outer[i]).add(r).sub(d0), new Vector3f(outer[i + 1]).add(r).sub(d1),
						new Vector3f(outer[i + 1]).add(l).sub(d1), GuraMesh.argb(a[i], 0xFFFFFF), GuraMesh.argb(a[i + 1], 0xFFFFFF),
						0.0F, 1.0F, 0.0F, 1.0F, radial[i], GuraMesh.FULL_BRIGHT);
			}
		});
	}

	/** Reflet sur la lame levée (au milieu du tranchant) : étoile à 4 branches et halo, qui grossit puis disparaît. */
	private static void glint(Ctx c, MorganEntity m, Frame f, float pt, int action, float t, float start, float life, float size) {
		float d = t - start;
		if (d <= 0.0F || d > life) return;
		float k = Mth.sin(Mth.PI * d / life);
		MorganPose p = pose(new MorganPose(), m, pt, action, t);
		Vector3f tmp = new Vector3f();
		Vector3f o = c.rel(f.at(p.blade(0.6F, 1.0F, tmp))).add(f.dir(p.bladeNormal(tmp)).mul(0.08F));
		c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(GLINT), (pose, vc) ->
				GuraMesh.billboard(vc, pose, o, size * k, GuraMesh.argb(k, 0xFFFFFF), c.camRot, d * 0.12F));
		c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(GuraMesh.HALO), (pose, vc) ->
				GuraMesh.billboard(vc, pose, o, size * 0.5F * k, GuraMesh.argb(0.5F * k, 0xE8F0FF), c.camRot, 0.0F));
	}

	/** Frappe sismique : disque rouge au sol (portée de l'onde) qui se remplit jusqu'à l'impact, bord qui pulse. */
	private static void telegraph(Ctx c, Frame f, float t, float hit) {
		if (t >= hit + 1.0F) return;
		Vec3 center = f.at(2.2, 0.0, 0.0);
		double gy = groundY(c.level, center.x, center.z, f.pos.y);
		Vector3f o = c.rel(center.x, gy + 0.045, center.z);
		float in = sm(t / 4.0F) * (t > hit ? 1.0F - (t - hit) : 1.0F);
		float k = Mth.clamp(t / hit, 0.0F, 1.0F);
		float pulse = 0.5F + 0.5F * Mth.sin(t * (0.7F + 1.3F * k));
		float rr = 4.5F;
		float fill = rr * sm(k);
		c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(WHITE), (pose, vc) -> {
			GuraMesh.ring(vc, pose, o, UP, 0.0F, fill, GuraMesh.argb(in * (0.13F + 0.1F * pulse * k), WARNING), 48, 0.0F, 0.0F, t);
			GuraMesh.ring(vc, pose, o, UP, rr - 0.09F, rr, GuraMesh.argb(in * 0.9F, WARNING), 64, 0.0F, 0.0F, t);
		});
		c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(GuraMesh.GLOW), (pose, vc) -> {
			GuraMesh.ring(vc, pose, o, UP, rr - 0.4F, rr + 0.25F, GuraMesh.argb(in * (0.35F + 0.4F * pulse), WARNING), 64, 0.0F, 0.0F, t);
			if (fill > 0.3F) GuraMesh.ring(vc, pose, o, UP, Math.max(0.0F, fill - 0.3F), fill + 0.15F, GuraMesh.argb(in * 0.7F, 0xFF5A4A), 48, 0.0F, 0.0F, t);
		});
	}

	/** Ruée (armé) : flèches rouges au sol, le long de la trajectoire, qui défilent vers l'avant et suivent le relief. */
	private static void path(Ctx c, Frame f, float t) {
		float len = (float) (MorganEntity.CHARGE_SPEED * (MorganEntity.CHARGE_LENGTH - MorganEntity.CHARGE_RUN));
		float in = sm((t - 1.0F) / 4.0F);
		if (in <= 0.0F) return;
		drawPath(c, f, t, len, in);
	}

	private static void drawPath(Ctx c, Frame f, float t, float len, float alpha) {
		float w = 1.3F, gap = 1.35F, d0 = 0.9F;
		float phase = (t * 0.28F) % 1.0F;
		float pulse = 0.7F + 0.3F * Mth.sin(t * 1.1F);
		Vector3f fwd = f.fwdF(), side = f.rightF();
		c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(CHEVRON), (pose, vc) -> {
			for (int i = -1; i < 12; i++) {
				float d = d0 + (i + phase) * gap;
				if (d < d0 - 0.01F || d + w > len + d0) continue;
				float fade = sm((d - d0) / 0.8F) * (1.0F - sm((d - (len - 2.5F)) / 3.0F) * 0.8F);
				Vec3 mid = f.pos.add(f.fwd.scale(d + w * 0.5));
				double gy = groundY(c.level, mid.x, mid.z, f.pos.y) + 0.05;
				Vector3f m = c.rel(mid.x, gy, mid.z);
				Vector3f hb = new Vector3f(fwd).mul(w * 0.5F), hs = new Vector3f(side).mul(w * 0.5F);
				int col = GuraMesh.argb(alpha * fade * pulse, WARNING);
				// u le long (vers l'avant), v en travers
				quad(vc, pose, new Vector3f(m).sub(hb).sub(hs), new Vector3f(m).sub(hb).add(hs), new Vector3f(m).add(hb).add(hs),
						new Vector3f(m).add(hb).sub(hs), col, col, 0.0F, 1.0F, 0.0F, 1.0F, UP, GuraMesh.FULL_BRIGHT);
			}
		});
	}

	/** Ruée (course) : cône d'air fendu devant lui (deux coques striées qui tournent en sens inverse). */
	private static void bowWave(Ctx c, Frame f, float t) {
		float in = sm(t / 2.0F);
		Vector3f apex = c.rel(f.at(1.35, 1.1, 0.1));
		Vector3f back = f.fwdF().negate();
		Vector3f e1 = new Vector3f(), e2 = new Vector3f();
		GuraMesh.basis(back, e1, e2);
		c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(WIND), (pose, vc) -> {
			for (int layer = 0; layer < 2; layer++) {
				float scale = layer == 0 ? 1.0F : 1.2F;
				float spin = (layer == 0 ? 1 : -1) * t * 0.35F;
				float alpha = in * (layer == 0 ? 0.5F : 0.28F);
				int rings = 6, segs = 18;
				for (int j = 0; j < rings; j++) {
					float s0 = (float) j / rings, s1 = (float) (j + 1) / rings;
					float b0 = 1.15F * s0 * scale, b1 = 1.15F * s1 * scale;
					float q0 = 1.05F * (float) Math.sqrt(s0) * scale, q1 = 1.05F * (float) Math.sqrt(s1) * scale;
					for (int i = 0; i < segs; i++) {
						float u0 = (float) i / segs, u1 = (float) (i + 1) / segs;
						float a0 = u0 * Mth.TWO_PI + spin, a1 = u1 * Mth.TWO_PI + spin;
						Vector3f r0 = ringDir(e1, e2, a0), r1 = ringDir(e1, e2, a1);
						Vector3f p00 = new Vector3f(back).mul(b0).add(new Vector3f(r0).mul(q0)).add(apex);
						Vector3f p10 = new Vector3f(back).mul(b0).add(new Vector3f(r1).mul(q0)).add(apex);
						Vector3f p11 = new Vector3f(back).mul(b1).add(new Vector3f(r1).mul(q1)).add(apex);
						Vector3f p01 = new Vector3f(back).mul(b1).add(new Vector3f(r0).mul(q1)).add(apex);
						int col = GuraMesh.argb(alpha, 0xFFFFFF);
						GuraMesh.v(vc, pose, p00.x, p00.y, p00.z, col, u0, s0, r0.x, r0.y, r0.z, GuraMesh.FULL_BRIGHT);
						GuraMesh.v(vc, pose, p10.x, p10.y, p10.z, col, u1, s0, r1.x, r1.y, r1.z, GuraMesh.FULL_BRIGHT);
						GuraMesh.v(vc, pose, p11.x, p11.y, p11.z, col, u1, s1, r1.x, r1.y, r1.z, GuraMesh.FULL_BRIGHT);
						GuraMesh.v(vc, pose, p01.x, p01.y, p01.z, col, u0, s1, r0.x, r0.y, r0.z, GuraMesh.FULL_BRIGHT);
					}
				}
			}
		});
	}

	/** Sonné : trois étoiles en 3D (extrudées) qui tournent autour de sa tête (elles la suivent quand il titube), et leur orbite. */
	private static void stars(Ctx c, MorganEntity m, Frame f, float pt, float t) {
		float out = 1.0F - sm((t - (MorganEntity.DAZED_LENGTH - 14)) / 10.0F);
		float in = sm((t - 2.0F) / 4.0F);
		float k = in * out;
		if (k <= 0.01F) return;
		Vec3 top = f.at(pose(new MorganPose(), m, pt, MorganEntity.ACTION_DAZED, t).head(0.0F, -10.5F, 0.0F, new Vector3f()));
		Vector3f o = c.rel(top);
		c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(WHITE), (pose, vc) -> {
			for (int i = 0; i < 3; i++) {
				float a = t * 0.3F + i * Mth.TWO_PI / 3.0F;
				Vector3f radial = new Vector3f(Mth.cos(a), 0, Mth.sin(a));
				Vector3f p = new Vector3f(radial).mul(0.52F).add(o).add(0, Mth.sin(t * 0.35F + i * 2.0F) * 0.06F, 0);
				float spin = t * 0.45F + i;
				Vector3f nrm = new Vector3f(Mth.cos(a + spin), 0, Mth.sin(a + spin));
				star(vc, pose, p, nrm, 0.18F * k, 0.07F * k, GuraMesh.argb(k, 0xFFE23A), GuraMesh.argb(k, 0xF09A12));
			}
		});
		c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(GuraMesh.GLOW), (pose, vc) ->
				GuraMesh.ring(vc, pose, o, UP, 0.42F, 0.62F, GuraMesh.argb(0.35F * k, 0xFFE87A), 40, t * 0.1F, 0.0F, t));
	}

	// ------------------------------------------------------------------ effets posés dans le monde

	abstract static class Fx {
		final double born;
		final float life;
		final Vec3 pos;

		Fx(double born, float life, Vec3 pos) {
			this.born = born;
			this.life = life;
			this.pos = pos;
		}

		/** Géométrie translucide propre à l'effet (soumise à part). */
		void render(Ctx c, float age) {}

		/** Cubes texturés (atlas des blocs), tous effets regroupés. */
		void drawBlocks(Ctx c, VertexConsumer vc, PoseStack.Pose pose, float age) {}

		/** Fissures sombres (texture crack.png), tous effets regroupés. */
		void drawCracks(Ctx c, VertexConsumer vc, PoseStack.Pose pose, float age) {}
	}

	/** Bouffée de poussière : sphère nuageuse qui gonfle, dérive (freinée) puis s'estompe ; éclairée comme le monde. */
	static final class Puff extends Fx {
		final Vec3 vel;
		final float r0, r1, alpha, spin;
		final int color, light;

		Puff(double born, ClientLevel level, Vec3 pos, Vec3 vel, float r0, float r1, int life, float alpha) {
			this(born, level, pos, vel, r0, r1, life, alpha, DUST);
		}

		Puff(double born, ClientLevel level, Vec3 pos, Vec3 vel, float r0, float r1, int life, float alpha, int color) {
			super(born, life, pos);
			this.vel = vel;
			this.r0 = r0;
			this.r1 = r1;
			this.alpha = alpha;
			this.color = color;
			this.light = light(level, pos);
			this.spin = (float) ((pos.x * 7.13 + pos.z * 3.7) % Mth.TWO_PI);
		}

		void draw(Ctx c, VertexConsumer vc, PoseStack.Pose pose, float age) {
			float k = age / this.life;
			float tau = 6.0F;
			float d = tau * (1.0F - (float) Math.exp(-age / tau));
			Vec3 p = this.pos.add(this.vel.scale(d));
			float r = Mth.lerp(1.0F - (1.0F - k) * (1.0F - k), this.r0, this.r1);
			float a = this.alpha * sm(age / 1.5F) * (float) Math.pow(1.0F - k, 1.4F);
			sphere(vc, pose, c.rel(p), r, a, this.color, this.light, 12, 8, this.spin + age * 0.04F, 0.85F);
		}
	}

	/** Anneaux d'onde de choc au sol (bord lumineux, couleur de poussière), qui s'étendent puis s'effacent. */
	static final class ShockRing extends Fx {
		final float maxR;
		final int count;

		ShockRing(double born, Vec3 pos, float maxR, int life, int count) {
			super(born, life + 4 * (count - 1), pos.add(0.0, 0.06, 0.0));
			this.maxR = maxR;
			this.count = count;
		}

		@Override
		void render(Ctx c, float age) {
			Vector3f p = c.rel(this.pos);
			float dur = this.life - 4 * (this.count - 1);
			c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(GuraMesh.RING), (pose, vc) -> {
				for (int i = 0; i < this.count; i++) {
					float k = Mth.clamp((age - i * 4) / dur, 0.0F, 1.0F);
					if (k <= 0.0F || k >= 1.0F) continue;
					float r = this.maxR * (1.0F - (float) Math.pow(1.0F - k, 2.4F)) * (1.0F - 0.2F * i);
					float th = 0.25F + r * 0.12F;
					float a = (float) Math.pow(1.0F - k, 1.2F) * (0.9F - 0.25F * i);
					GuraMesh.ring(vc, pose, p, UP, Math.max(0.0F, r - th), r, GuraMesh.argb(a, 0xF6EEDF), 48, i * 0.9F, 0.04F, age);
				}
			});
		}
	}

	/** Mur de poussière circulaire soulevé par la frappe au sol : bande évasée qui s'étend et retombe. */
	static final class DustWall extends Fx {
		final float maxR;
		final int light;
		final double gy;

		DustWall(double born, ClientLevel level, Vec3 pos, float maxR) {
			super(born, 22, pos);
			this.maxR = maxR;
			this.light = light(level, pos.add(0.0, 1.0, 0.0));
			this.gy = groundY(level, pos.x, pos.z, pos.y);
		}

		@Override
		void render(Ctx c, float age) {
			float k = age / this.life;
			float r = 0.5F + (this.maxR - 0.5F) * (1.0F - (float) Math.pow(1.0F - k, 2.0F));
			float h = 1.9F * (1.0F - 0.5F * k) * sm(age / 2.0F);
			float a = 0.95F * (float) Math.pow(1.0F - k, 1.1F);
			Vector3f o = c.rel(this.pos.x, this.gy + 0.02, this.pos.z);
			c.col.submitCustomGeometry(c.ps, RenderTypes.entityTranslucent(DUST_WALL), (pose, vc) -> {
				band(vc, pose, o, r, r * 1.18F, h, GuraMesh.argb(a, DUST), this.light, 40, age * 0.01F);
				band(vc, pose, o, r * 0.82F, r * 0.92F, h * 0.75F, GuraMesh.argb(a * 0.7F, DUST), this.light, 32, 1.3F);
			});
		}
	}

	/** Éclair blanc bref à l'impact (halo face caméra). */
	static final class Flash extends Fx {
		final float size;

		Flash(double born, Vec3 pos, float size, int life) {
			super(born, life, pos);
			this.size = size;
		}

		@Override
		void render(Ctx c, float age) {
			float k = age / this.life;
			Vector3f p = c.rel(this.pos);
			c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(GuraMesh.HALO), (pose, vc) ->
					GuraMesh.billboard(vc, pose, p, this.size * (0.6F + 0.6F * k), GuraMesh.argb((1.0F - k) * 0.9F, 0xFFF8EC), c.camRot, k));
		}
	}

	/** Choc frontal de la ruée : anneaux verticaux qui s'ouvrent vers l'avant et rayons d'impact. */
	static final class ImpactBurst extends Fx {
		final Vector3f axis;

		ImpactBurst(double born, Vec3 pos, Vector3f axis) {
			super(born, 9, pos);
			this.axis = axis;
		}

		@Override
		void render(Ctx c, float age) {
			float k = age / this.life;
			Vector3f p = c.rel(this.pos);
			c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(GuraMesh.RING), (pose, vc) -> {
				for (int i = 0; i < 2; i++) {
					float kk = Mth.clamp(k * 1.3F - i * 0.25F, 0.0F, 1.0F);
					if (kk <= 0) continue;
					float r = 0.25F + 1.7F * (1.0F - (1.0F - kk) * (1.0F - kk));
					Vector3f at = new Vector3f(this.axis).mul(0.6F * kk + 0.3F * i).add(p);
					GuraMesh.ring(vc, pose, at, this.axis, r * 0.75F, r, GuraMesh.argb((1.0F - kk) * 0.95F, 0xFFFFFF), 40, i, 0.03F, age);
				}
			});
			Vector3f e1 = new Vector3f(), e2 = new Vector3f();
			GuraMesh.basis(this.axis, e1, e2);
			c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(GuraMesh.GLOW), (pose, vc) -> {
				for (int i = 0; i < 10; i++) {
					float ang = i * Mth.TWO_PI / 10 + 0.3F;
					Vector3f dir = ringDir(e1, e2, ang);
					float len = i % 2 == 0 ? 1.7F : 1.1F;
					Vector3f a = new Vector3f(dir).mul(0.3F + len * k * 0.8F).add(p);
					Vector3f b = new Vector3f(dir).mul(0.3F + len * (0.35F + k)).add(p);
					Vector3f sideV = new Vector3f(dir).cross(new Vector3f(a).add(b).mul(0.5F)).normalize();
					if (!Float.isFinite(sideV.x)) continue;
					GuraMesh.ribbon(vc, pose, a, b, sideV, 0.09F, 0.02F, GuraMesh.argb(1.0F - k, 0xFFFFFF), GuraMesh.argb(0.0F, 0xFFFFFF), dir);
				}
			});
		}
	}

	/** Ligne de vitesse : trait fin face caméra, laissé derrière lui pendant la ruée. */
	static final class SpeedLine extends Fx {
		final Vec3 dir;
		final float len;

		final boolean dark;

		SpeedLine(double born, Vec3 pos, Vec3 dir, float len) {
			super(born, 6, pos);
			this.dir = dir;
			this.len = len;
			this.dark = ((int) (pos.x * 13.7 + pos.y * 7.1 + pos.z * 5.3) & 3) == 0;
		}

		@Override
		void render(Ctx c, float age) {
			float k = age / this.life;
			Vector3f a = c.rel(this.pos.add(this.dir.scale(this.len * 0.35 * k)));
			Vector3f b = c.rel(this.pos.add(this.dir.scale(this.len)));
			Vector3f d = new Vector3f(b).sub(a);
			Vector3f sideV = new Vector3f(d).cross(new Vector3f(a).add(b).mul(0.5F));
			if (sideV.lengthSquared() < 1.0E-8F) return;
			sideV.normalize();
			float alpha = (1.0F - k) * (this.dark ? 0.6F : 0.95F);
			int col = this.dark ? 0x30384A : 0xFFFFFF;
			c.col.submitCustomGeometry(c.ps, this.dark ? RenderTypes.entityTranslucent(GuraMesh.GLOW) : GuraMesh.glowType(GuraMesh.GLOW), (pose, vc) ->
					GuraMesh.ribbon(vc, pose, a, b, sideV, 0.1F * (1.0F - k * 0.5F), 0.02F, GuraMesh.argb(alpha, col),
							GuraMesh.argb(0.0F, col), new Vector3f(0, 0, 1)));
		}
	}

	/** Les flèches de la ruée restent au sol (direction verrouillée) et s'effacent pendant qu'il fonce dessus. */
	static final class PathFade extends Fx {
		final Frame frame;
		final float len;

		PathFade(double born, ClientLevel level, Frame frame, float len) {
			super(born, 10, frame.pos);
			this.frame = frame;
			this.len = len;
		}

		@Override
		void render(Ctx c, float age) {
			drawPath(c, this.frame, MorganEntity.CHARGE_RUN - 1 + age, this.len, 1.0F - sm(age / this.life));
		}
	}

	/** Cailloux qui sautent dans la zone de la frappe au sol pendant l'armé, de plus en plus haut. */
	static final class Pebbles extends Fx {
		record Pebble(Vector3f p, float half, float period, float phase, Vector3f axis, BlockTex tex, int light) {}

		final List<Pebble> pebbles = new ArrayList<>();

		Pebbles(double born, ClientLevel level, Vec3 c, float radius, int life, int seed) {
			super(born, life, c);
			Random rnd = new Random(seed);
			for (int i = 0; i < 22; i++) {
				float a = rnd.nextFloat() * Mth.TWO_PI, r = (float) Math.sqrt(rnd.nextFloat()) * radius;
				double x = c.x + Mth.cos(a) * r, z = c.z + Mth.sin(a) * r;
				double y = groundY(level, x, z, c.y);
				Vec3 w = new Vec3(x, y, z);
				this.pebbles.add(new Pebble(new Vector3f((float) (x - c.x), (float) (y - c.y), (float) (z - c.z)), 0.04F + rnd.nextFloat() * 0.06F,
						4.0F + rnd.nextFloat() * 4.0F, rnd.nextFloat() * 8.0F,
						new Vector3f(rnd.nextFloat() - 0.5F, rnd.nextFloat() - 0.5F, rnd.nextFloat() - 0.5F).normalize(),
						groundTex(level, w), light(level, w.add(0.0, 1.0, 0.0))));
			}
		}

		@Override
		void drawBlocks(Ctx c, VertexConsumer vc, PoseStack.Pose pose, float age) {
			float k = age / this.life;
			float amp = 0.03F + 0.32F * k * k;
			Vector3f o = c.rel(this.pos);
			for (Pebble p : this.pebbles) {
				float h = amp * Math.abs(Mth.sin(Mth.PI * (age + p.phase()) / p.period()));
				Quaternionf q = new Quaternionf().rotateAxis(h * 6.0F, p.axis());
				Vector3f at = new Vector3f(p.p()).add(o).add(0, p.half() + h, 0);
				GuraMesh.blockCube(vc, pose, at, p.half(), q, p.tex().sprite(), p.tex().tint(), p.light());
			}
		}
	}

	/**
	 * Rochers projetés (vraie texture du sol ou du mur) : trajectoire balistique, un rebond au sol, puis immobiles et ils
	 * rapetissent à la fin. Calculé directement depuis l'âge (fonctionne aussi monde figé, image par image).
	 */
	static final class Debris extends Fx {
		record Rock(Vec3 p0, Vec3 v, float half, Vector3f axis, float spin, BlockTex tex, int light, double ground) {}

		static final float G = 0.05F;
		final List<Rock> rocks = new ArrayList<>();

		Debris(double born, Vec3 pos, int life) {
			super(born, life, pos);
		}

		void add(ClientLevel level, Vec3 at, Vec3 v, float half, net.minecraft.util.RandomSource rnd) {
			add(at, v, half, groundTex(level, at), light(level, at.add(0.0, 1.0, 0.0)), rnd, groundY(level, at.x, at.z, at.y));
		}

		void add(Vec3 at, Vec3 v, float half, BlockTex tex, int light, net.minecraft.util.RandomSource rnd, double ground) {
			this.rocks.add(new Rock(at, v, half, new Vector3f(rnd.nextFloat() - 0.5F, rnd.nextFloat() - 0.5F, rnd.nextFloat() - 0.5F).normalize(),
					0.25F + rnd.nextFloat() * 0.35F, tex, light, ground));
		}

		@Override
		void drawBlocks(Ctx c, VertexConsumer vc, PoseStack.Pose pose, float age) {
			for (Rock r : this.rocks) {
				drawRock(c, vc, pose, r.p0(), r.v(), r.half(), r.axis(), r.spin(), r.tex(), r.light(), r.ground(), age, this.life);
			}
		}

		/** Position d'un rocher à l'instant t (un rebond), et rotation qui s'arrête une fois posé. */
		static void drawRock(Ctx c, VertexConsumer vc, PoseStack.Pose pose, Vec3 p0, Vec3 v, float half, Vector3f axis, float spin,
				BlockTex tex, int light, double ground, float t, float life) {
			double floor = ground + half * 0.8;
			// premier vol : y(t) = y0 + vy t - G t² / 2
			double t1 = landing(p0.y - floor, v.y);
			double x, y, z, rot;
			if (t <= t1) {
				x = p0.x + v.x * t;
				y = p0.y + v.y * t - 0.5 * G * t * t;
				z = p0.z + v.z * t;
				rot = spin * t;
			} else {
				double bx = p0.x + v.x * t1, bz = p0.z + v.z * t1;
				double vy = Math.abs(v.y - G * t1) * 0.3;
				double t2 = 2.0 * vy / G, dt = t - t1;
				if (dt <= t2) {
					x = bx + v.x * 0.35 * dt;
					z = bz + v.z * 0.35 * dt;
					y = floor + vy * dt - 0.5 * G * dt * dt;
					rot = spin * (t1 + dt * 0.5);
				} else {
					x = bx + v.x * 0.35 * t2;
					z = bz + v.z * 0.35 * t2;
					y = floor;
					rot = spin * (t1 + t2 * 0.5);
				}
			}
			float shrink = 1.0F - sm((t - (life - 12.0F)) / 12.0F);
			if (shrink <= 0.02F) return;
			Vector3f at = c.rel(x, y, z);
			if (at.lengthSquared() < 1.2F) return;
			Quaternionf q = new Quaternionf().rotateAxis((float) rot, axis);
			GuraMesh.blockCube(vc, pose, at, half * shrink, q, tex.sprite(), tex.tint(), light);
		}

		/** Instant où une chute partant de h au-dessus du sol avec la vitesse verticale vy touche le sol. */
		static double landing(double h, double vy) {
			double disc = vy * vy + 2.0 * G * Math.max(0.0, h);
			return (vy + Math.sqrt(disc)) / G;
		}
	}

	/**
	 * Fissures du sol en étoile autour de l'impact : branches irrégulières qui suivent le relief et apparaissent depuis
	 * le centre, dalles de terrain soulevées et inclinées (vraie texture du sol), rochers projetés qui rebondissent.
	 */
	static final class GroundCrack extends Fx {
		record Seg(Vector3f a, Vector3f b, float w, float appear) {}
		record Slab(Vector3f p, float hx, float hy, float hz, float rise, Quaternionf tilt, BlockTex tex, float appear, int light) {}

		final float radius;
		final List<Seg> segs = new ArrayList<>();
		final List<Slab> slabs = new ArrayList<>();
		final Debris rocks;

		GroundCrack(double born, ClientLevel level, Vec3 pos, float radius, int seed, int mains, int slabCount, int rockCount) {
			super(born, radius > 3 ? 100 : 50, pos);
			this.radius = radius;
			this.rocks = new Debris(born, pos, (int) this.life);
			Random rnd = new Random(seed);
			float speed = radius / 4.0F;
			for (int i = 0; i < mains; i++) {
				float ang = i * Mth.TWO_PI / mains + (rnd.nextFloat() - 0.5F) * 0.7F;
				walk(level, rnd, 0, 0, ang, radius * (0.6F + rnd.nextFloat() * 0.45F), true, speed, 0);
			}
			for (int i = 0; i < slabCount && !this.segs.isEmpty(); i++) {
				Seg s = this.segs.get(rnd.nextInt(this.segs.size()));
				if (s.b().x * s.b().x + s.b().z * s.b().z < 0.5F) continue;
				Vector3f along = new Vector3f(s.b()).sub(s.a());
				along.y = 0;
				if (along.lengthSquared() < 1.0E-6F) continue;
				along.normalize();
				Vector3f side = new Vector3f(along).cross(0, 1, 0).normalize();
				float sign = rnd.nextBoolean() ? 1 : -1;
				float size = Mth.clamp(radius / 4.0F, 0.55F, 1.0F);
				float lng = (0.2F + rnd.nextFloat() * 0.16F) * size, wide = (0.16F + rnd.nextFloat() * 0.14F) * size, hy = 0.07F + rnd.nextFloat() * 0.04F;
				// plaque posée le long de la fissure, d'un côté ; basculée autour de l'axe de la fissure : son bord côté
				// fissure se soulève (le sol se casse en plaques)
				Vector3f p = new Vector3f(s.b()).add(new Vector3f(side).mul(sign * (wide + 0.06F)));
				float yaw = (float) Math.atan2(along.x, along.z);
				float lift = sign * (0.25F + rnd.nextFloat() * 0.35F);    // side = -x local : le bord en +x local regarde la fissure
				Quaternionf tilt = new Quaternionf().rotateY(yaw).rotateZ(lift).rotateY((rnd.nextFloat() - 0.5F) * 0.3F);
				float rise = (0.04F + rnd.nextFloat() * 0.14F) * size;
				Vec3 w = pos.add(p.x, p.y, p.z);
				this.slabs.add(new Slab(p, wide, hy, lng, rise, tilt, groundTex(level, w), s.appear(), light(level, w.add(0.0, 1.5, 0.0))));
			}
			var rs = net.minecraft.util.RandomSource.create(seed);
			for (int i = 0; i < rockCount && !this.segs.isEmpty(); i++) {
				Seg s = this.segs.get(rnd.nextInt(this.segs.size()));
				Vector3f out = new Vector3f(s.b().x, 0, s.b().z);
				if (out.lengthSquared() > 1.0E-4F) out.normalize();
				float power = Mth.clamp(radius / 4.5F, 0.45F, 1.0F);
				Vec3 v = new Vec3(out.x * (0.04 + rnd.nextFloat() * 0.09), (0.17 + rnd.nextFloat() * 0.2) * (0.7 + 0.3 * power), out.z * (0.04 + rnd.nextFloat() * 0.09));
				Vec3 at = pos.add(s.b().x, s.b().y + 0.1, s.b().z);
				this.rocks.add(level, at, v, (0.04F + rnd.nextFloat() * 0.07F) * (0.7F + 0.3F * power), rs);
			}
		}

		private void walk(ClientLevel level, Random rnd, float x, float z, float ang, float len, boolean main, float speed, int depth) {
			Vector3f p = surface(level, x, z);
			float done = 0;
			while (done < len && this.segs.size() < 160) {
				ang += (float) rnd.nextGaussian() * 0.35F;
				float step = 0.35F + rnd.nextFloat() * 0.45F;
				x += Mth.cos(ang) * step;
				z += Mth.sin(ang) * step;
				Vector3f q = surface(level, x, z);
				float dist = (float) Math.sqrt(x * x + z * z);
				float w = (main ? 0.42F : 0.24F) * (1.0F - Math.min(0.8F, dist / this.radius * 0.8F)) * Mth.clamp(this.radius / 3.5F, 0.55F, 1.3F);
				this.segs.add(new Seg(p, q, w, dist / speed));
				if (depth < 2 && rnd.nextFloat() < (main ? 0.28F : 0.14F)) {
					walk(level, rnd, x, z, ang + (rnd.nextBoolean() ? 1 : -1) * (0.5F + rnd.nextFloat() * 0.6F), (len - done) * (0.3F + rnd.nextFloat() * 0.35F),
							false, speed, depth + 1);
				}
				p = q;
				done += step;
			}
		}

		private Vector3f surface(ClientLevel level, float x, float z) {
			double y = groundY(level, this.pos.x + x, this.pos.z + z, this.pos.y);
			return new Vector3f(x, (float) (y - this.pos.y) + 0.035F, z);
		}

		@Override
		void drawCracks(Ctx c, VertexConsumer vc, PoseStack.Pose pose, float age) {
			float fade = age < this.life - 30 ? 1.0F : Math.max(0.0F, (this.life - age) / 30.0F);
			Vector3f o = c.rel(this.pos);
			if (this.radius > 3) {
				// cratère : anneau sombre aux bords déchiquetés autour du point d'impact
				float r = 1.25F * sm(age / 2.0F);
				GuraMesh.ring(vc, pose, new Vector3f(o).add(0, 0.03F, 0), UP, 0.0F, r, GuraMesh.argb(0.85F * fade, CRACK_COLOR), 20, 0.3F, 0.12F, 0.0F);
				GuraMesh.ring(vc, pose, new Vector3f(o).add(0, 0.032F, 0), UP, 0.0F, r * 0.55F, GuraMesh.argb(0.7F * fade, CRACK_COLOR), 14, 1.1F, 0.15F, 0.0F);
			}
			for (Seg s : this.segs) {
				if (age < s.appear()) continue;
				float g = Mth.clamp((age - s.appear()) / 1.5F, 0.0F, 1.0F);
				Vector3f a = new Vector3f(s.a()).add(o);
				Vector3f b = new Vector3f(s.b()).sub(s.a()).mul(g).add(s.a()).add(o);
				Vector3f side = new Vector3f(b).sub(a).cross(UP);
				if (side.lengthSquared() < 1.0E-6F) continue;
				side.normalize();
				int col = GuraMesh.argb(0.92F * fade, CRACK_COLOR);
				GuraMesh.ribbon(vc, pose, a, b, side, s.w(), s.w() * 0.85F, col, col, UP);
			}
		}

		@Override
		void drawBlocks(Ctx c, VertexConsumer vc, PoseStack.Pose pose, float age) {
			Vector3f o = c.rel(this.pos);
			for (Slab s : this.slabs) {
				if (age < s.appear()) continue;
				float t = age - s.appear();
				float pop = t < 4 ? sm(t / 4.0F) * (1.0F + 0.25F * Mth.sin(t * 1.4F)) : 1.0F;
				float sink = age > this.life - 26 ? sm((age - (this.life - 26)) / 22.0F) : 0.0F;
				float lift = (s.rise() + s.hy()) * pop * (1.0F - sink) - s.hy() * 0.6F;
				Vector3f p = new Vector3f(s.p()).add(o).add(0, lift, 0);
				if (p.lengthSquared() < 1.5F) continue;
				Quaternionf q = new Quaternionf().slerp(s.tilt(), pop * (1.0F - sink));
				box(vc, pose, p, s.hx(), s.hy(), s.hz(), q, s.tex().sprite(), s.tex().tint(), s.light());
			}
			this.rocks.drawBlocks(c, vc, pose, age);
		}
	}

	/** Dérapage : deux sillons creusés derrière ses pieds, bordés de mottes de terre. */
	static final class Furrow extends Fx {
		record Mound(Vector3f p, float half, Quaternionf rot, BlockTex tex, int light) {}

		final List<Vector3f> left = new ArrayList<>(), right = new ArrayList<>();
		final List<Mound> mounds = new ArrayList<>();
		final Vec3 origin;

		Furrow(double born, ClientLevel level, Frame f) {
			super(born, 110, f.pos);
			this.origin = f.pos;
		}

		void addPoint(ClientLevel level, Frame f, net.minecraft.util.RandomSource rnd) {
			for (int side = -1; side <= 1; side += 2) {
				Vec3 foot = f.at(0.05, 0.0, 0.2 * side);
				double y = groundY(level, foot.x, foot.z, f.pos.y) + 0.03;
				Vector3f p = new Vector3f((float) (foot.x - this.origin.x), (float) (y - this.origin.y), (float) (foot.z - this.origin.z));
				(side < 0 ? this.left : this.right).add(p);
				for (int k = -1; k <= 1; k += 2) {
					Vec3 m = foot.add(f.right.scale(0.17 * k));
					float half = 0.05F + rnd.nextFloat() * 0.05F;
					this.mounds.add(new Mound(new Vector3f((float) (m.x - this.origin.x), (float) (y - this.origin.y) + half * 0.3F, (float) (m.z - this.origin.z)),
							half, new Quaternionf().rotateXYZ(rnd.nextFloat(), rnd.nextFloat() * 3.0F, rnd.nextFloat()), groundTex(level, foot),
							light(level, foot.add(0.0, 1.0, 0.0))));
				}
			}
		}

		@Override
		void drawCracks(Ctx c, VertexConsumer vc, PoseStack.Pose pose, float age) {
			float fade = age < this.life - 30 ? 1.0F : Math.max(0.0F, (this.life - age) / 30.0F);
			Vector3f o = c.rel(this.origin);
			for (List<Vector3f> line : List.of(this.left, this.right)) {
				for (int i = 0; i + 1 < line.size(); i++) {
					Vector3f a = new Vector3f(line.get(i)).add(o), b = new Vector3f(line.get(i + 1)).add(o);
					Vector3f side = new Vector3f(b).sub(a).cross(UP);
					if (side.lengthSquared() < 1.0E-6F) continue;
					side.normalize();
					int col = GuraMesh.argb(0.85F * fade, 0x2A1E14);
					GuraMesh.ribbon(vc, pose, a, b, side, 0.26F, 0.26F, col, col, UP);
				}
			}
		}

		@Override
		void drawBlocks(Ctx c, VertexConsumer vc, PoseStack.Pose pose, float age) {
			float sink = age > this.life - 24 ? sm((age - (this.life - 24)) / 20.0F) : 0.0F;
			Vector3f o = c.rel(this.origin);
			for (Mound m : this.mounds) {
				Vector3f p = new Vector3f(m.p()).add(o).add(0, -sink * m.half() * 2.0F, 0);
				GuraMesh.blockCube(vc, pose, p, m.half(), m.rot(), m.tex().sprite(), m.tex().tint(), m.light());
			}
		}
	}

	/** Mur percuté : fissures sombres dans le plan du mur autour du point d'impact, anneau de poussière plaqué au mur. */
	static final class WallCrack extends Fx {
		record Seg(Vector3f a, Vector3f b, float w, float appear) {}

		final List<Seg> segs = new ArrayList<>();
		final Vector3f normal;

		WallCrack(double born, ClientLevel level, Vec3 pos, Frame f, int seed, BlockTex tex) {
			super(born, 90, pos);
			this.normal = f.fwdF().negate();
			Vector3f side = f.rightF();
			Random rnd = new Random(seed);
			int mains = 7;
			for (int i = 0; i < mains; i++) {
				float ang = i * Mth.TWO_PI / mains + (rnd.nextFloat() - 0.5F) * 0.6F;
				float x = 0, y = 0, len = 0.6F + rnd.nextFloat() * 0.8F, done = 0;
				Vector3f p = new Vector3f();
				while (done < len) {
					ang += (float) rnd.nextGaussian() * 0.4F;
					float step = 0.12F + rnd.nextFloat() * 0.14F;
					x += Mth.cos(ang) * step;
					y += Mth.sin(ang) * step;
					Vector3f q = new Vector3f(side).mul(x).add(0, y, 0);
					float dist = (float) Math.sqrt(x * x + y * y);
					this.segs.add(new Seg(p, q, 0.11F * (1.0F - Math.min(0.75F, dist / 1.4F)), dist * 2.5F));
					p = q;
					done += step;
				}
			}
		}

		@Override
		void drawCracks(Ctx c, VertexConsumer vc, PoseStack.Pose pose, float age) {
			float fade = age < this.life - 25 ? 1.0F : Math.max(0.0F, (this.life - age) / 25.0F);
			Vector3f o = c.rel(this.pos).add(new Vector3f(this.normal).mul(0.02F));
			for (Seg s : this.segs) {
				if (age < s.appear()) continue;
				float g = Mth.clamp((age - s.appear()) / 1.2F, 0.0F, 1.0F);
				Vector3f a = new Vector3f(s.a()).add(o);
				Vector3f b = new Vector3f(s.b()).sub(s.a()).mul(g).add(s.a()).add(o);
				Vector3f side = new Vector3f(b).sub(a).cross(this.normal);
				if (side.lengthSquared() < 1.0E-8F) continue;
				side.normalize();
				int col = GuraMesh.argb(0.95F * fade, CRACK_COLOR);
				GuraMesh.ribbon(vc, pose, a, b, side, s.w(), s.w() * 0.8F, col, col, this.normal);
			}
		}

		@Override
		void render(Ctx c, float age) {
			if (age > 12) return;
			float k = age / 12.0F;
			Vector3f p = c.rel(this.pos).add(new Vector3f(this.normal).mul(0.05F));
			float r = 0.3F + 1.4F * (1.0F - (1.0F - k) * (1.0F - k));
			c.col.submitCustomGeometry(c.ps, GuraMesh.glowType(GuraMesh.RING), (pose, vc) ->
					GuraMesh.ring(vc, pose, p, this.normal, r * 0.7F, r, GuraMesh.argb((1.0F - k) * 0.85F, 0xF6EEDF), 36, 0.0F, 0.04F, age));
		}
	}

	// ------------------------------------------------------------------ outils

	/** Contexte de rendu : coordonnées relatives à la caméra, rotation de la caméra (halos). */
	static final class Ctx {
		final PoseStack ps;
		final SubmitNodeCollector col;
		final Vec3 cam;
		final Quaternionf camRot;
		final ClientLevel level;

		Ctx(PoseStack ps, SubmitNodeCollector col, Vec3 cam, Quaternionf camRot, ClientLevel level) {
			this.ps = ps;
			this.col = col;
			this.cam = cam;
			this.camRot = camRot;
			this.level = level;
		}

		Vector3f rel(Vec3 w) {
			return new Vector3f((float) (w.x - this.cam.x), (float) (w.y - this.cam.y), (float) (w.z - this.cam.z));
		}

		Vector3f rel(double x, double y, double z) {
			return new Vector3f((float) (x - this.cam.x), (float) (y - this.cam.y), (float) (z - this.cam.z));
		}
	}

	/** Texture d'un bloc (atlas des blocs) et sa teinte (feuillage), pour les cubes de terrain. */
	record BlockTex(TextureAtlasSprite sprite, int tint) {
		static BlockTex of(BlockState st, ClientLevel level, BlockPos pos) {
			int c = st.is(net.minecraft.tags.BlockTags.LEAVES) ? 0x5A9A3A : -1;
			return new BlockTex(GuraMesh.sprite(st), c == -1 ? 0xFFFFFFFF : 0xFF000000 | c);
		}
	}

	/** Vraie texture du bloc de terrain sous le point (de la terre si vide ou liquide). */
	static BlockTex groundTex(ClientLevel level, Vec3 w) {
		BlockPos bp = BlockPos.containing(w.x, w.y - 0.5, w.z);
		BlockState st = level.getBlockState(bp);
		if (st.isAir() || !st.getFluidState().isEmpty()) {
			bp = bp.below();
			st = level.getBlockState(bp);
		}
		if (st.isAir() || !st.getFluidState().isEmpty()) st = Blocks.DIRT.defaultBlockState();
		return BlockTex.of(st, level, bp);
	}

	/** Hauteur du sol en (x, z) ; ref si le relief est trop loin de la hauteur de référence (falaise, toit). */
	static double groundY(ClientLevel level, double x, double z, double ref) {
		int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
		return Math.abs(y - ref) > 2.5 ? ref : y;
	}

	static int light(ClientLevel level, Vec3 at) {
		BlockPos p = BlockPos.containing(at);
		int block = level.getBrightness(LightLayer.BLOCK, p), sky = level.getBrightness(LightLayer.SKY, p);
		return block << 4 | sky << 20;
	}

	static float sm(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}

	private static Vector3f ringDir(Vector3f e1, Vector3f e2, float ang) {
		return new Vector3f(e1).mul(Mth.cos(ang)).add(new Vector3f(e2).mul(Mth.sin(ang)));
	}

	/** Quadrilatère a-b-c-d ; couleur c0 sur a, b et c1 sur c, d ; u de u0 (a, b) à u1 (c, d), v de v0 (a, d) à v1 (b, c). */
	private static void quad(VertexConsumer vc, PoseStack.Pose pose, Vector3f a, Vector3f b, Vector3f c, Vector3f d, int c0, int c1,
			float u0, float u1, float v0, float v1, Vector3f n, int light) {
		GuraMesh.v(vc, pose, a.x, a.y, a.z, c0, u0, v0, n.x, n.y, n.z, light);
		GuraMesh.v(vc, pose, b.x, b.y, b.z, c0, u0, v1, n.x, n.y, n.z, light);
		GuraMesh.v(vc, pose, c.x, c.y, c.z, c1, u1, v1, n.x, n.y, n.z, light);
		GuraMesh.v(vc, pose, d.x, d.y, d.z, c1, u1, v0, n.x, n.y, n.z, light);
	}

	/**
	 * Sphère éclairée (bouffée de poussière), légèrement aplatie (squash), tournée de spin autour de la verticale ; plus
	 * transparente sur les bords vus en biais (aspect de volume doux, sans contour net).
	 */
	private static void sphere(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float r, float alpha, int color, int light, int slices,
			int stacks, float spin, float squash) {
		for (int j = 0; j < stacks; j++) {
			float v0 = (float) j / stacks, v1 = (float) (j + 1) / stacks;
			float p0 = v0 * Mth.PI, p1 = v1 * Mth.PI;
			for (int i = 0; i < slices; i++) {
				float u0 = (float) i / slices, u1 = (float) (i + 1) / slices;
				float t0 = u0 * Mth.TWO_PI + spin, t1 = u1 * Mth.TWO_PI + spin;
				sv(vc, pose, c, r, squash, t0, p0, alpha, color, light, u0, v0);
				sv(vc, pose, c, r, squash, t0, p1, alpha, color, light, u0, v1);
				sv(vc, pose, c, r, squash, t1, p1, alpha, color, light, u1, v1);
				sv(vc, pose, c, r, squash, t1, p0, alpha, color, light, u1, v0);
			}
		}
	}

	private static void sv(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float r, float squash, float theta, float phi, float alpha,
			int color, int light, float u, float v) {
		float s = Mth.sin(phi);
		float nx = s * Mth.cos(theta), ny = Mth.cos(phi), nz = s * Mth.sin(theta);
		float x = c.x + nx * r, y = c.y + ny * r * squash, z = c.z + nz * r;
		float len = (float) Math.sqrt(x * x + y * y + z * z);
		float facing = len < 1.0E-4F ? 1.0F : -(nx * x + ny * y + nz * z) / len;     // 1 = face à la caméra, 0 = de profil
		float a = alpha * (float) Math.pow(Mth.clamp(facing, 0.0F, 1.0F), 1.3F);
		GuraMesh.v(vc, pose, x, y, z, GuraMesh.argb(a, color), u, v, nx, ny, nz, light);
	}

	/** Pavé texturé (atlas des blocs) de demi-tailles hx, hy, hz, tourné par rot, centré en c, ombré façon Minecraft. */
	private static void box(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float hx, float hy, float hz, Quaternionf rot,
			TextureAtlasSprite sprite, int color, int light) {
		float u0 = sprite.getU0(), u1 = sprite.getU1(), v0 = sprite.getV0(), v1 = sprite.getV1();
		float[][] faces = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
		float[] h = {hx, hy, hz};
		for (float[] f : faces) {
			Vector3f nn = new Vector3f(f[0], f[1], f[2]);
			Vector3f a = new Vector3f(), b = new Vector3f();
			GuraMesh.basis(nn, a, b);
			int shade = f[1] > 0 ? 255 : f[1] < 0 ? 128 : (f[0] != 0 ? 204 : 178);
			int r = ((color >> 16) & 255) * shade / 255, g = ((color >> 8) & 255) * shade / 255, bl = (color & 255) * shade / 255;
			int col = (color & 0xFF000000) | r << 16 | g << 8 | bl;
			Vector3f nr = new Vector3f(nn).rotate(rot);
			float[][] q = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
			for (float[] k : q) {
				Vector3f p = new Vector3f(nn).add(new Vector3f(a).mul(k[0])).add(new Vector3f(b).mul(k[1]));
				p.mul(h[0], h[1], h[2]).rotate(rot).add(c);
				GuraMesh.v(vc, pose, p.x, p.y, p.z, col, k[0] < 0 ? u0 : u1, k[1] < 0 ? v1 : v0, nr.x, nr.y, nr.z, light);
			}
		}
	}

	/** Bande cylindrique évasée (mur de poussière) : rayon r0 en bas, r1 en haut, hauteur h ; v = 1 en bas, 0 en haut. */
	private static void band(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float r0, float r1, float h, int color, int light, int segs,
			float spin) {
		for (int i = 0; i < segs; i++) {
			float u0 = (float) i / segs, u1 = (float) (i + 1) / segs;
			float a0 = u0 * Mth.TWO_PI + spin, a1 = u1 * Mth.TWO_PI + spin;
			float x0 = Mth.cos(a0), z0 = Mth.sin(a0), x1 = Mth.cos(a1), z1 = Mth.sin(a1);
			GuraMesh.v(vc, pose, c.x + x0 * r0, c.y, c.z + z0 * r0, color, u0, 1.0F, x0, 0.25F, z0, light);
			GuraMesh.v(vc, pose, c.x + x1 * r0, c.y, c.z + z1 * r0, color, u1, 1.0F, x1, 0.25F, z1, light);
			GuraMesh.v(vc, pose, c.x + x1 * r1, c.y + h, c.z + z1 * r1, color, u1, 0.0F, x1, 0.25F, z1, light);
			GuraMesh.v(vc, pose, c.x + x0 * r1, c.y + h, c.z + z0 * r1, color, u0, 0.0F, x0, 0.25F, z0, light);
		}
	}

	/** Étoile à 5 branches extrudée (épaisseur depth), dans le plan perpendiculaire à n, pointe vers le haut. */
	private static void star(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, Vector3f n, float r, float depth, int face, int edge) {
		Vector3f h = new Vector3f(n).normalize().mul(depth * 0.5F);
		Vector3f across = new Vector3f(n).cross(UP).normalize();
		if (!Float.isFinite(across.x)) across.set(1, 0, 0);
		Vector3f[] rim = new Vector3f[10];
		for (int i = 0; i < 10; i++) {
			float a = i * Mth.PI / 5.0F;
			float rr = i % 2 == 0 ? r : r * 0.45F;
			rim[i] = new Vector3f(across).mul(Mth.sin(a) * rr).add(0, Mth.cos(a) * rr, 0).add(c);
		}
		Vector3f front = new Vector3f(c).add(h), backC = new Vector3f(c).sub(h);
		Vector3f nb = new Vector3f(n).negate();
		for (int i = 0; i < 10; i++) {
			Vector3f a = rim[i], b = rim[(i + 1) % 10];
			GuraMesh.tri(vc, pose, front, new Vector3f(a).add(h), new Vector3f(b).add(h), face, n);
			GuraMesh.tri(vc, pose, backC, new Vector3f(b).sub(h), new Vector3f(a).sub(h), face, nb);
			Vector3f sn = new Vector3f(b).sub(a).cross(n).normalize();
			GuraMesh.v(vc, pose, a.x + h.x, a.y + h.y, a.z + h.z, edge, 0, 0, sn.x, sn.y, sn.z, GuraMesh.FULL_BRIGHT);
			GuraMesh.v(vc, pose, a.x - h.x, a.y - h.y, a.z - h.z, edge, 0, 1, sn.x, sn.y, sn.z, GuraMesh.FULL_BRIGHT);
			GuraMesh.v(vc, pose, b.x - h.x, b.y - h.y, b.z - h.z, edge, 1, 1, sn.x, sn.y, sn.z, GuraMesh.FULL_BRIGHT);
			GuraMesh.v(vc, pose, b.x + h.x, b.y + h.y, b.z + h.z, edge, 1, 0, sn.x, sn.y, sn.z, GuraMesh.FULL_BRIGHT);
		}
	}
}
