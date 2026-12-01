package minepiece.noah.client.giraffe;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import minepiece.noah.ability.giraffe.GiraffeAnim;
import minepiece.noah.ability.giraffe.GiraffeState;
import minepiece.noah.client.WadoShake;
import minepiece.noah.client.gura.GuraMesh;
import minepiece.noah.client.haki.buso.BusoVisual;
import minepiece.noah.client.render.GiraffeHeadModel;
import minepiece.noah.client.render.GiraffeLayer;
import minepiece.noah.client.render.GiraffeModels;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.BusoTimeline;
import minepiece.noah.network.GiraffeFxPayload;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Rendu du Ushi Ushi no Mi dans le monde (côté client, aucune entité) :
 *  - le COU de chaque joueur hybride ou girafe : tube carré (Kaku est « carré ») qui suit la courbe partagée avec le
 *    serveur (GiraffeAnim.attackNeck pendant les techniques), taches qui ne s'étirent pas, crinière ; et la TÊTE de Kaku
 *    (museau carré, ossicônes, casquette) au bout, tournée vers le regard. Aussi en vue à la première personne pendant les
 *    techniques du cou (on voit son propre cou partir devant soi) ;
 *  - les effets : lame de Rankyaku « Sen » (fuseau lumineux cyan, pointes, traînée), entailles, ondes de choc CARRÉES du
 *    Kirimanjaro (museau carré), impacts des coups de tête, cercle de Rankyaku d'Amane Dachi, tourbillon de la rotation,
 *    lignes de vitesse du cou, poussière et nuage de transformation.
 * Haki de l'Armement (état synchronisé du lanceur) : museau, cou et sabots noircissent, les lames deviennent noires à reflets
 * violets.
 */
public final class GiraffeFx {
	public static final Identifier NECK = MinePiece.id("textures/entity/giraffe_neck.png");
	private static final Identifier LENS = MinePiece.id("textures/fx/ushi/lens.png");
	private static final Identifier STREAK = MinePiece.id("textures/fx/ushi/streak.png");
	private static final Identifier RING = MinePiece.id("textures/fx/ushi/ring.png");
	private static final Identifier SQUARE = MinePiece.id("textures/fx/ushi/square.png");
	private static final Identifier SLASH = MinePiece.id("textures/fx/ushi/slash.png");
	private static final Identifier PUFF = MinePiece.id("textures/fx/ushi/puff.png");
	private static final int FULL = GuraMesh.FULL_BRIGHT;
	private static final int MAX_EFFECTS = 200;

	private static final List<Fx> EFFECTS = new ArrayList<>();
	private static final List<Fx> PENDING = new ArrayList<>();
	private static GiraffeHeadModel head;

	private GiraffeFx() {}

	// ================================================================== Haki, couleurs

	/** Couverture du Haki de l'Armement (0..1), comme le Mochi : s'efface en douceur. */
	public static float hakiOf(Entity e, float partial) {
		if (e == null) {
			return 0.0F;
		}
		float c = BusoVisual.coverage(e, partial);
		float x = Mth.clamp((c - 4.0F) / (BusoTimeline.FULL - BusoTimeline.SETTLE - 4.0F), 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}

	/** Teinte multipliée des parties durcies : blanc (aucun effet) -> noir violacé. */
	public static int hakiTint(float h) {
		h = Mth.clamp(h, 0.0F, 1.0F);
		int r = Math.round(255 + (34 - 255) * h), g = Math.round(255 + (26 - 255) * h), b = Math.round(255 + (52 - 255) * h);
		return 0xFF000000 | r << 16 | g << 8 | b;
	}

	private static int argb(float a, int rgb) {
		return GuraMesh.argb(Mth.clamp(a, 0.0F, 1.0F), rgb);
	}

	private static int mix(int a, int b, float t) {
		t = Mth.clamp(t, 0.0F, 1.0F);
		int r = Math.round(((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
		int g = Math.round(((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
		int bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
		return r << 16 | g << 8 | bl;
	}

	/** Couleur du vent : cyan clair, ou noir à reflets violets avec le Haki. */
	private static int windCore(float haki) {
		return mix(0xF4FDFF, 0x120C1C, haki);
	}

	private static int windGlow(float haki) {
		return mix(0x7FDFFF, 0x7A3CFF, haki);
	}

	private static float sm(float a, float b, float x) {
		float t = Mth.clamp((x - a) / (b - a), 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}

	static int light(ClientLevel level, Vec3 at) {
		BlockPos p = BlockPos.containing(at);
		BlockPos q = p.above();
		int block = Math.max(level.getBrightness(LightLayer.BLOCK, p), level.getBrightness(LightLayer.BLOCK, q));
		int sky = Math.max(level.getBrightness(LightLayer.SKY, p), level.getBrightness(LightLayer.SKY, q));
		return block << 4 | sky << 20;
	}

	// ================================================================== contexte d'une image

	static final class Ctx {
		final PoseStack ps;
		final SubmitNodeCollector col;
		final Vec3 cam;
		final ClientLevel level;
		final float partial;
		final Quaternionf camRot;

		Ctx(PoseStack ps, SubmitNodeCollector col, Vec3 cam, ClientLevel level, float partial) {
			this.ps = ps;
			this.col = col;
			this.cam = cam;
			this.level = level;
			this.partial = partial;
			this.camRot = new Quaternionf(Minecraft.getInstance().gameRenderer.mainCamera().rotation());
		}

		Vector3f rel(Vec3 w) {
			return new Vector3f((float) (w.x - cam.x), (float) (w.y - cam.y), (float) (w.z - cam.z));
		}

		void glow(Identifier tex, java.util.function.BiConsumer<PoseStack.Pose, VertexConsumer> draw) {
			col.submitCustomGeometry(ps, GuraMesh.glowType(tex), draw::accept);
		}
	}

	abstract static class Fx {
		final double born;
		final float life;

		Fx(double born, float life) {
			this.born = born;
			this.life = life;
		}

		abstract void render(Ctx c, float age);

		void tick(ClientLevel level, float age) {}
	}

	// ================================================================== géométrie

	private static Vector3f v3(Vec3 v) {
		return new Vector3f((float) v.x, (float) v.y, (float) v.z);
	}

	private static Vector3f nrm(Vector3f v) {
		Vector3f n = new Vector3f(v);
		return n.lengthSquared() < 1.0E-10F ? n.set(0, 1, 0) : n.normalize();
	}

	/** Deux vecteurs unitaires perpendiculaires à axis. */
	private static Vector3f[] basis(Vector3f axis) {
		Vector3f a = new Vector3f(), b = new Vector3f();
		GuraMesh.basis(nrm(axis), a, b);
		return new Vector3f[] {a, b};
	}

	private static void quad(VertexConsumer vc, PoseStack.Pose pose, Vector3f a, Vector3f b, Vector3f c, Vector3f d,
			float u0, float v0, float u1, float v1, int col, Vector3f n, int light) {
		GuraMesh.v(vc, pose, a.x, a.y, a.z, col, u0, v0, n.x, n.y, n.z, light);
		GuraMesh.v(vc, pose, b.x, b.y, b.z, col, u1, v0, n.x, n.y, n.z, light);
		GuraMesh.v(vc, pose, c.x, c.y, c.z, col, u1, v1, n.x, n.y, n.z, light);
		GuraMesh.v(vc, pose, d.x, d.y, d.z, col, u0, v1, n.x, n.y, n.z, light);
	}

	/** Bande de p0 à p1 étalée selon side (demi-largeurs w0, w1), u le long, v en travers. */
	private static void strip(VertexConsumer vc, PoseStack.Pose pose, Vector3f p0, Vector3f p1, Vector3f side, float w0, float w1,
			int c0, int c1, float u0, float u1) {
		Vector3f n = nrm(new Vector3f(p1).sub(p0).cross(side));
		GuraMesh.v(vc, pose, p0.x - side.x * w0, p0.y - side.y * w0, p0.z - side.z * w0, c0, u0, 0, n.x, n.y, n.z, FULL);
		GuraMesh.v(vc, pose, p1.x - side.x * w1, p1.y - side.y * w1, p1.z - side.z * w1, c1, u1, 0, n.x, n.y, n.z, FULL);
		GuraMesh.v(vc, pose, p1.x + side.x * w1, p1.y + side.y * w1, p1.z + side.z * w1, c1, u1, 1, n.x, n.y, n.z, FULL);
		GuraMesh.v(vc, pose, p0.x + side.x * w0, p0.y + side.y * w0, p0.z + side.z * w0, c0, u0, 1, n.x, n.y, n.z, FULL);
	}

	/** Trait face caméra de p0 à p1 (coordonnées relatives à la caméra). */
	private static void streak(VertexConsumer vc, PoseStack.Pose pose, Vector3f p0, Vector3f p1, float w0, float w1, int c0, int c1) {
		Vector3f d = new Vector3f(p1).sub(p0);
		Vector3f mid = new Vector3f(p0).add(p1).mul(0.5F);
		Vector3f side = nrm(new Vector3f(d).cross(mid));
		strip(vc, pose, p0, p1, side, w0, w1, c0, c1, 0, 1);
	}

	/** Carré (cadre) de demi-côté h dans le plan (a, b) centré en c. */
	private static void squareFrame(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, Vector3f a, Vector3f b, float h, int col, Vector3f n) {
		Vector3f p0 = new Vector3f(c).add(new Vector3f(a).mul(-h)).add(new Vector3f(b).mul(-h));
		Vector3f p1 = new Vector3f(c).add(new Vector3f(a).mul(h)).add(new Vector3f(b).mul(-h));
		Vector3f p2 = new Vector3f(c).add(new Vector3f(a).mul(h)).add(new Vector3f(b).mul(h));
		Vector3f p3 = new Vector3f(c).add(new Vector3f(a).mul(-h)).add(new Vector3f(b).mul(h));
		quad(vc, pose, p0, p1, p2, p3, 0, 0, 1, 1, col, n, FULL);
		quad(vc, pose, p3, p2, p1, p0, 0, 1, 1, 0, col, new Vector3f(n).negate(), FULL);
	}

	// ================================================================== réception, boucle

	public static void receive(GiraffeFxPayload p) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return;
		}
		double now = level.getGameTime();
		Vec3 pos = new Vec3(p.x(), p.y(), p.z());
		Vec3 v = new Vec3(p.vx(), p.vy(), p.vz());
		float haki = hakiOf(p.owner() < 0 ? null : level.getEntity(p.owner()), 0.0F);
		switch (p.kind()) {
			case GiraffeFxPayload.SEN -> add(new Blade(now, pos, v, p.a(), p.b(), haki));
			case GiraffeFxPayload.SEN_HIT -> add(new Cut(now, pos, v, p.a(), p.b() > 0.5F, haki));
			case GiraffeFxPayload.SQUARE -> {
				add(new SquareShock(now, pos, v, p.a(), p.b() > 0.5F, haki, 3));
				shake(pos, p.b() > 0.5F ? 10.0 : 7.0, 7, 2);
			}
			case GiraffeFxPayload.STRIKE -> {
				if (p.b() > 0.5F) {
					add(new SquareShock(now, pos, v, 0.8F * p.a(), false, haki, 2));
					shake(pos, 6.0, 5, 1);
				} else {
					add(new Strike(now, pos, p.a(), haki));
				}
			}
			case GiraffeFxPayload.RING -> {
				add(new Ring(now, pos, p.a(), p.b(), haki));
				shake(pos, 8.0, 10, 2);
			}
			case GiraffeFxPayload.DUST -> add(new Dust(now, pos, p.a()));
			case GiraffeFxPayload.POOF -> add(new Poof(now, pos, p.a()));
			default -> {}
		}
	}

	private static void shake(Vec3 at, double range, int ticks, int strength) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null && mc.player.position().distanceTo(at) < range) {
			WadoShake.start(ticks, strength);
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
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		flush();
		var ls = ctx.levelState();
		float partial = ls.worldPartialTicks;
		double now = ls.gameTime + partial;
		Ctx c = new Ctx(ctx.poseStack(), ctx.submitNodeCollector(), ls.cameraRenderState.pos, level, partial);
		for (AbstractClientPlayer pl : level.players()) {
			GiraffeState gs = pl.getAttached(ModAttachments.GIRAFFE);
			if (gs != null) {
				drawPlayer(c, pl, gs, (float) now);
			}
		}
		for (Fx fx : EFFECTS) {
			float age = (float) (now - fx.born);
			if (age >= 0 && age <= fx.life) {
				fx.render(c, age);
			}
		}
	}

	// ================================================================== cou et tête des joueurs

	private static boolean neckAttack(int anim) {
		return anim == GiraffeAnim.ANIM_BIGAN || anim == GiraffeAnim.ANIM_HENCHI || anim == GiraffeAnim.ANIM_AMANE;
	}

	private static void drawPlayer(Ctx c, AbstractClientPlayer pl, GiraffeState gs, float now) {
		if (pl.isInvisible() || pl.isSpectator() || pl.isRemoved()) {
			return;
		}
		Pose pose = pl.getPose();
		if (pose == Pose.SWIMMING || pose == Pose.FALL_FLYING || pose == Pose.SLEEPING || pose == Pose.DYING || pl.isPassenger()) {
			return;
		}
		GiraffeVis vis = GiraffeVis.of(gs, now);
		boolean hybrid = vis.growH() > 0.01F && vis.showPlayer();
		boolean full = vis.growG() > 0.01F;
		if (!hybrid && !full) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		boolean self = pl == mc.player;
		boolean fp = self && mc.options.getCameraType() == CameraType.FIRST_PERSON;
		int anim = vis.anim();
		float t = vis.animTime();
		boolean attackNeck = t >= 0.0F && neckAttack(anim) && !GiraffeAnim.transitioning(gs, now) && gs.form() != GiraffeAnim.HUMAN;
		if (fp && !attackNeck) {
			return;   // à la première personne, le cou n'apparaît que lorsqu'il part devant soi
		}
		float scale = pl.getScale();
		float spin = anim == GiraffeAnim.ANIM_AMANE && t >= 0.0F ? GiraffeAnim.amaneSpin(t) : 0.0F;
		float yaw = t >= 0.0F ? gs.yaw() + spin : Mth.rotLerp(c.partial, pl.yBodyRotO, pl.yBodyRot);
		Vec3 feet = pl.getPosition(c.partial);
		int form = full ? GiraffeAnim.GIRAFFE : GiraffeAnim.HYBRID;

		GiraffeAnim.Neck n = attackNeck ? GiraffeAnim.attackNeck(gs.form(), anim, t, scale, gs.pitch(), gs.limit()) : null;
		if (n == null) {
			n = idleNeck(pl, vis, scale, yaw, c.partial, full);
		}
		float haki = hakiOf(pl, c.partial);
		float grow = full ? vis.growG() : vis.growH();
		double w0 = GiraffeAnim.neckWidth(form, scale) * (full ? grow : 1.0) * (0.6 + 0.4 * Math.min(1.0F, grow));
		Vec3 headW = GiraffeAnim.toWorld(feet, yaw, n.head());
		int light = light(c.level, headW);
		double camSkip = fp ? 0.95 : 0.0;
		drawNeck(c, feet, yaw, n, w0, w0 * 0.78, hakiTint(haki), light, camSkip);

		// tête de Kaku : regard du joueur au repos, museau dans le sens de la technique sinon
		Vec3 face = n.face();
		if (face == null) {
			float relYaw = Mth.clamp(Mth.wrapDegrees(pl.getViewYRot(c.partial) - yaw), -80.0F, 80.0F);
			float pitch = Mth.clamp(pl.getViewXRot(c.partial), -60.0F, 70.0F);
			double ry = Math.toRadians(relYaw), rp = Math.toRadians(pitch);
			face = new Vec3(Math.sin(ry) * Math.cos(rp), -Math.sin(rp), Math.cos(ry) * Math.cos(rp));
		}
		Vec3 faceW = GiraffeAnim.toWorld(Vec3.ZERO, yaw, face);
		Vec3 tanW = GiraffeAnim.toWorld(Vec3.ZERO, yaw, n.headDir());
		float headScale = full ? 0.8F * grow : Math.max(0.05F, Math.min(1.15F, grow));
		if (!fp || headW.distanceTo(c.cam) > 1.4) {
			float ears = (float) Math.sin((pl.tickCount + c.partial) * 0.21F) * 0.12F;
			drawHead(c, headW, faceW, tanW, scale, headScale, light, haki, ears);
		}

		// effets liés au cou pendant les techniques
		if (attackNeck) {
			attackTrails(c, pl, gs, n, feet, yaw, scale, t, haki);
		}
	}

	/** Cou au repos (et pendant les transformations) : légère courbe, la tête suit le regard, balancement de la marche. */
	private static GiraffeAnim.Neck idleNeck(AbstractClientPlayer pl, GiraffeVis vis, float scale, float yaw, float partial, boolean full) {
		float relYaw = Mth.clamp(Mth.wrapDegrees(pl.getViewYRot(partial) - yaw), -80.0F, 80.0F);
		float pitch = Mth.clamp(pl.getViewXRot(partial), -60.0F, 70.0F);
		float walkPos = pl.walkAnimation.position(partial);
		float walkSpeed = Math.min(1.0F, pl.walkAnimation.speed(partial));
		double sway = Math.sin(walkPos * 0.6662F) * walkSpeed;
		if (full) {
			float g = vis.growG();
			Vec3 base = GiraffeAnim.giraffeBase(scale).scale(g);
			double len = GiraffeAnim.idleNeck(GiraffeAnim.GIRAFFE, scale) * g;
			double ang = Math.toRadians(64.0 - Mth.clamp(pitch * 0.45F, -18.0F, 30.0F) + sway * 5.0);
			double r = Math.toRadians(relYaw * 0.4);
			Vec3 dir = new Vec3(Math.sin(r) * Math.cos(ang), Math.sin(ang), Math.cos(r) * Math.cos(ang));
			Vec3 head = base.add(dir.scale(len));
			return new GiraffeAnim.Neck(base, GiraffeAnim.GIRAFFE_DIR, head, dir, null, 0.3, 0);
		}
		float g = Math.max(0.03F, vis.growH());
		float k4 = vis.k4();
		Vec3 base = GiraffeAnim.hybridBase(scale, k4, 0.0);
		if (pl.isCrouching() && k4 < 0.01F) {
			base = base.add(0.0, -0.3 * scale, 0.05 * scale);
		}
		Vec3 bdir = GiraffeAnim.hybridBaseDir(k4, 0.0);
		double len = GiraffeAnim.idleNeck(GiraffeAnim.HYBRID, scale) * g;
		Vec3 dir;
		if (k4 > 0.01F) {
			dir = new Vec3(0.0, 1.0, 0.3 + 0.6 * k4).normalize();
		} else {
			dir = new Vec3(Math.sin(Math.toRadians(relYaw)) * 0.22, 0.93, 0.2 + 0.22 * pitch / 90.0 + 0.05 * sway).normalize();
		}
		Vec3 head = base.add(dir.scale(len));
		Vec3 hd = head.subtract(base.add(bdir.scale(len * 0.55)));
		hd = hd.lengthSqr() < 1.0E-6 ? dir : hd.normalize();
		return new GiraffeAnim.Neck(base, bdir, head, hd, null, 0.35, 0);
	}

	/**
	 * Tube carré le long du cou : 4 faces (taches, gorge plus claire), crinière sur la face arrière. La texture se répète le
	 * long du cou (les taches gardent leur taille quand il s'allonge). camSkip : à la 1re personne, rien près des yeux.
	 */
	private static void drawNeck(Ctx c, Vec3 feet, float yaw, GiraffeAnim.Neck n, double w0, double w1, int tint, int light, double camSkip) {
		final int seg = 22;
		Vector3f[] p = new Vector3f[seg + 1];
		for (int i = 0; i <= seg; i++) {
			p[i] = c.rel(GiraffeAnim.toWorld(feet, yaw, n.point(i / (double) seg)));
		}
		double length = 0.0;
		for (int i = 0; i < seg; i++) {
			length += p[i].distance(p[i + 1]);
		}
		if (length < 0.02) {
			return;
		}
		Vector3f[] tan = new Vector3f[seg + 1];
		for (int i = 0; i <= seg; i++) {
			Vector3f a = p[Math.max(0, i - 1)], b = p[Math.min(seg, i + 1)];
			tan[i] = nrm(new Vector3f(b).sub(a));
		}
		// repère transporté le long de la courbe : N vers la droite du joueur au départ, B = T x N (vers l'avant : la gorge)
		Vector3f[] nn = new Vector3f[seg + 1];
		Vector3f[] bb = new Vector3f[seg + 1];
		Vec3 right = GiraffeAnim.right(yaw);
		Vector3f r0 = new Vector3f((float) right.x, 0, (float) right.z);
		for (int i = 0; i <= seg; i++) {
			Vector3f prev = i == 0 ? r0 : nn[i - 1];
			Vector3f t = tan[i];
			Vector3f q = new Vector3f(prev).sub(new Vector3f(t).mul(prev.dot(t)));
			if (q.lengthSquared() < 1.0E-6F) {
				q = basis(t)[0];
			}
			nn[i] = q.normalize();
			bb[i] = new Vector3f(t).cross(nn[i]).normalize();
		}
		final double wA = w0, wB = w1;
		final double period = 8.0 * w0;
		c.col.submitCustomGeometry(c.ps, RenderTypes.entityCutout(NECK), (pose, vc) -> {
			double s0 = 0.0;
			for (int i = 0; i < seg; i++) {
				double s1 = s0 + p[i].distance(p[i + 1]);
				if (camSkip > 0.0 && p[i].length() < camSkip && p[i + 1].length() < camSkip) {
					s0 = s1;
					continue;
				}
				float ha = (float) ((wA + (wB - wA) * i / seg) * 0.5), hb = (float) ((wA + (wB - wA) * (i + 1) / seg) * 0.5);
				float va = (float) (s0 / period), vb = (float) (s1 / period);
				// 4 faces : avant (+B, gorge), droite (+N), arrière (-B), gauche (-N) ; colonnes de 8 px dans une texture de 64
				float[][] corners = {{1, 1}, {-1, 1}, {-1, -1}, {1, -1}};
				int[][] faces = {{0, 1}, {3, 0}, {2, 3}, {1, 2}};
				Vector3f[] fn = {bb[i], nn[i], new Vector3f(bb[i]).negate(), new Vector3f(nn[i]).negate()};
				for (int f = 0; f < 4; f++) {
					float[] ca = corners[faces[f][0]], cb = corners[faces[f][1]];
					Vector3f a0 = new Vector3f(p[i]).add(new Vector3f(nn[i]).mul(ca[0] * ha)).add(new Vector3f(bb[i]).mul(ca[1] * ha));
					Vector3f b0 = new Vector3f(p[i]).add(new Vector3f(nn[i]).mul(cb[0] * ha)).add(new Vector3f(bb[i]).mul(cb[1] * ha));
					Vector3f a1 = new Vector3f(p[i + 1]).add(new Vector3f(nn[i + 1]).mul(ca[0] * hb)).add(new Vector3f(bb[i + 1]).mul(ca[1] * hb));
					Vector3f b1 = new Vector3f(p[i + 1]).add(new Vector3f(nn[i + 1]).mul(cb[0] * hb)).add(new Vector3f(bb[i + 1]).mul(cb[1] * hb));
					float u0 = f * 8 / 64.0F, u1 = (f * 8 + 8) / 64.0F;
					Vector3f n0 = fn[f];
					GuraMesh.v(vc, pose, a0.x, a0.y, a0.z, tint, u0, va, n0.x, n0.y, n0.z, light);
					GuraMesh.v(vc, pose, a1.x, a1.y, a1.z, tint, u0, vb, n0.x, n0.y, n0.z, light);
					GuraMesh.v(vc, pose, b1.x, b1.y, b1.z, tint, u1, vb, n0.x, n0.y, n0.z, light);
					GuraMesh.v(vc, pose, b0.x, b0.y, b0.z, tint, u1, va, n0.x, n0.y, n0.z, light);
				}
				// crinière : nageoire de poils sombres sur l'arrière du cou (des deux côtés)
				double u = (i + 0.5) / seg;
				if (u > 0.06 && u < 0.9) {
					float fa = ha * 0.62F, fb = hb * 0.62F;
					Vector3f m0 = new Vector3f(p[i]).sub(new Vector3f(bb[i]).mul(ha));
					Vector3f m1 = new Vector3f(p[i + 1]).sub(new Vector3f(bb[i + 1]).mul(hb));
					Vector3f o0 = new Vector3f(m0).sub(new Vector3f(bb[i]).mul(fa));
					Vector3f o1 = new Vector3f(m1).sub(new Vector3f(bb[i + 1]).mul(fb));
					Vector3f side = nn[i];
					float mu0 = 32 / 64.0F, mu1 = 40 / 64.0F;
					GuraMesh.v(vc, pose, m0.x, m0.y, m0.z, tint, mu0, va, side.x, side.y, side.z, light);
					GuraMesh.v(vc, pose, m1.x, m1.y, m1.z, tint, mu0, vb, side.x, side.y, side.z, light);
					GuraMesh.v(vc, pose, o1.x, o1.y, o1.z, tint, mu1, vb, side.x, side.y, side.z, light);
					GuraMesh.v(vc, pose, o0.x, o0.y, o0.z, tint, mu1, va, side.x, side.y, side.z, light);
					GuraMesh.v(vc, pose, o0.x, o0.y, o0.z, tint, mu1, va, -side.x, -side.y, -side.z, light);
					GuraMesh.v(vc, pose, o1.x, o1.y, o1.z, tint, mu1, vb, -side.x, -side.y, -side.z, light);
					GuraMesh.v(vc, pose, m1.x, m1.y, m1.z, tint, mu0, vb, -side.x, -side.y, -side.z, light);
					GuraMesh.v(vc, pose, m0.x, m0.y, m0.z, tint, mu0, va, -side.x, -side.y, -side.z, light);
				}
				s0 = s1;
			}
		});
	}

	private static GiraffeHeadModel headModel() {
		if (head == null) {
			head = new GiraffeHeadModel(GiraffeModels.head().bakeRoot());
		}
		return head;
	}

	/** Tête au bout du cou : -Z du modèle = museau (face), -Y = haut ; museau teinté par le Haki (2e passe). */
	private static void drawHead(Ctx c, Vec3 at, Vec3 face, Vec3 neckTan, float scale, float headScale, int light, float haki, float ears) {
		Vector3f f = nrm(v3(face));
		Vector3f up = new Vector3f(0, 1, 0);
		if (Math.abs(f.dot(up)) > 0.96F) {
			up = nrm(v3(neckTan).negate());
			if (Math.abs(f.dot(up)) > 0.96F) {
				up = new Vector3f(1, 0, 0);
			}
		}
		Vector3f r = nrm(new Vector3f(f).cross(up));
		Vector3f u = nrm(new Vector3f(r).cross(f));
		Matrix3f m = new Matrix3f(-r.x, -r.y, -r.z, -u.x, -u.y, -u.z, -f.x, -f.y, -f.z);
		c.ps.pushPose();
		Vector3f rel = c.rel(at);
		c.ps.translate(rel.x, rel.y, rel.z);
		c.ps.rotate(new Quaternionf().setFromNormalized(m));
		float k = 0.9375F * scale * headScale;
		c.ps.scale(k, k, k);
		GiraffeHeadModel model = headModel();
		RenderType type = RenderTypes.entityCutout(GiraffeLayer.TEXTURE);
		c.col.submitModel(model, new GiraffeHeadModel.State(0, ears), c.ps, type, light, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF, null, 0);
		c.col.submitModel(model, new GiraffeHeadModel.State(1, ears), c.ps, type, light, OverlayTexture.NO_OVERLAY, hakiTint(haki), null, 0);
		c.ps.popPose();
	}

	// ================================================================== effets liés au cou (calculés depuis l'état)

	private static void attackTrails(Ctx c, AbstractClientPlayer pl, GiraffeState gs, GiraffeAnim.Neck n, Vec3 feet, float yaw, float scale,
			float t, float haki) {
		int form = gs.form();
		switch (gs.anim()) {
			case GiraffeAnim.ANIM_BIGAN -> {
				// détente : lignes de vitesse le long du cou et pression d'air devant le museau
				float a = sm(GiraffeAnim.BIGAN_HODAI, GiraffeAnim.BIGAN_HODAI + 1, t)
						* (1.0F - sm(GiraffeAnim.BIGAN_HODAI + GiraffeAnim.BIGAN_FLY, GiraffeAnim.BIGAN_HODAI + GiraffeAnim.BIGAN_FLY + 4, t));
				if (a <= 0.01F) {
					return;
				}
				Vector3f b = c.rel(GiraffeAnim.toWorld(feet, yaw, n.base()));
				Vector3f h = c.rel(GiraffeAnim.toWorld(feet, yaw, n.head()));
				Vector3f d = nrm(new Vector3f(h).sub(b));
				Vector3f[] ab = basis(d);
				Random rnd = new Random(gs.animStart());
				int core = windCore(haki), glow = windGlow(haki);
				c.glow(STREAK, (pose, vc) -> {
					for (int i = 0; i < 12; i++) {
						double ang = rnd.nextDouble() * Math.PI * 2;
						float rad = (float) (0.45 + rnd.nextDouble() * 0.6) * scale;
						Vector3f off = new Vector3f(ab[0]).mul((float) Math.cos(ang) * rad).add(new Vector3f(ab[1]).mul((float) Math.sin(ang) * rad));
						float s0 = (float) rnd.nextDouble() * 0.5F, s1 = s0 + 0.3F + (float) rnd.nextDouble() * 0.4F;
						float len = h.distance(b);
						Vector3f p0 = new Vector3f(b).add(new Vector3f(d).mul(len * s0)).add(off);
						Vector3f p1 = new Vector3f(b).add(new Vector3f(d).mul(len * Math.min(1.05F, s1))).add(off);
						streak(vc, pose, p0, p1, 0.02F, 0.05F, argb(0.0F, glow), argb(0.75F * a, i % 3 == 0 ? core : glow));
					}
					// cône de vent devant le museau
					for (int i = 0; i < 8; i++) {
						double ang = i * Math.PI / 4 + t * 0.4;
						Vector3f off = new Vector3f(ab[0]).mul((float) Math.cos(ang)).add(new Vector3f(ab[1]).mul((float) Math.sin(ang)));
						Vector3f p0 = new Vector3f(h).add(new Vector3f(d).mul(0.3F * scale));
						Vector3f p1 = new Vector3f(h).add(new Vector3f(d).mul(-1.4F * scale)).add(new Vector3f(off).mul(0.9F * scale));
						streak(vc, pose, p0, p1, 0.06F, 0.01F, argb(0.85F * a, core), argb(0.0F, glow));
					}
				});
			}
			case GiraffeAnim.ANIM_HENCHI -> {
				// coups de tête en fouet : traînée floue de la tête sur ses dernières positions
				int core = windCore(haki), glow = windGlow(haki);
				Vector3f[] pts = new Vector3f[7];
				for (int i = 0; i < pts.length; i++) {
					float tt = Math.max(0.0F, t - i * 0.35F);
					pts[i] = c.rel(GiraffeAnim.toWorld(feet, yaw, GiraffeAnim.henchiHead(form, tt, scale, gs.limit())));
				}
				float speed = pts[0].distance(pts[2]);
				if (speed < 0.5F) {
					return;
				}
				float a = Math.min(1.0F, speed / 3.0F);
				c.glow(STREAK, (pose, vc) -> {
					for (int i = 0; i < pts.length - 1; i++) {
						float k0 = 1.0F - i / (float) (pts.length - 1), k1 = 1.0F - (i + 1) / (float) (pts.length - 1);
						streak(vc, pose, pts[i], pts[i + 1], 0.45F * scale * k0, 0.45F * scale * k1, argb(0.55F * a * k0, core), argb(0.55F * a * k1, glow));
					}
				});
			}
			case GiraffeAnim.ANIM_AMANE -> {
				// tourbillon de vent autour du corps qui tourne, de plus en plus serré et rapide
				float build = sm(6, 26, t) * (1.0F - sm(GiraffeAnim.AMANE_RELEASE + 2, GiraffeAnim.AMANE_RELEASE + 14, t));
				if (build <= 0.01F) {
					return;
				}
				float spin = GiraffeAnim.amaneSpin(t);
				int core = windCore(haki), glow = windGlow(haki);
				Vector3f center = c.rel(feet);
				float k = form == GiraffeAnim.GIRAFFE ? 1.6F : 1.0F;
				c.glow(STREAK, (pose, vc) -> {
					for (int h = 0; h < 7; h++) {
						float y = (0.15F + h * 0.42F) * k;
						float rad = (1.5F + 0.35F * (float) Math.sin(h * 1.7F)) * k * scale;
						double a0 = Math.toRadians(spin * 1.15 + h * 51.0);
						int segs = 10;
						for (int s = 0; s < segs; s++) {
							double aa = a0 + s * 0.16, ab2 = a0 + (s + 1) * 0.16;
							Vector3f p0 = new Vector3f(center).add((float) Math.cos(aa) * rad, y + s * 0.02F, (float) Math.sin(aa) * rad);
							Vector3f p1 = new Vector3f(center).add((float) Math.cos(ab2) * rad, y + (s + 1) * 0.02F, (float) Math.sin(ab2) * rad);
							float al = build * 0.9F * (s / (float) segs);
							streak(vc, pose, p0, p1, 0.16F * k, 0.16F * k, argb(al, s > segs - 3 ? core : glow), argb(al, s > segs - 3 ? core : glow));
						}
					}
				});
			}
			default -> {}
		}
	}

	// ================================================================== W : lame de Rankyaku « Sen »

	/** Fuseau d'air cyan à cœur blanc qui file droit devant, pointes de vent, longue traînée ; s'arrête au mur. */
	static final class Blade extends Fx {
		final Vec3 start;
		final Vec3 dir;
		final float size;
		final float len;
		final float haki;

		Blade(double born, Vec3 start, Vec3 dir, float size, float len, float haki) {
			super(born, (float) (len / GiraffeAnim.SEN_SPEED) + 6.0F);
			this.start = start;
			this.dir = dir.normalize();
			this.size = size;
			this.len = len;
			this.haki = haki;
		}

		@Override
		void render(Ctx c, float age) {
			float flight = (float) (len / GiraffeAnim.SEN_SPEED);
			float dist = Math.min(len, (float) GiraffeAnim.SEN_SPEED * age);
			float fade = 1.0F - sm(flight, flight + 5.0F, age);
			float grow = sm(0.0F, 2.0F, age);
			if (fade <= 0.01F) {
				return;
			}
			Vector3f d = v3(dir);
			Vector3f tip = c.rel(start.add(dir.scale(dist)));
			Vector3f s1 = new Vector3f(d).cross(new Vector3f(0, 1, 0));
			final Vector3f side1 = s1.lengthSquared() < 1.0E-4F ? basis(d)[0] : s1.normalize();
			Vector3f side2 = nrm(new Vector3f(side1).cross(d));
			float lb = 4.4F * size * (0.6F + 0.4F * grow), wb = 1.15F * size * grow;
			Vector3f tail = new Vector3f(tip).sub(new Vector3f(d).mul(lb));
			Vector3f head = new Vector3f(tip).add(new Vector3f(d).mul(0.4F * size));
			int core = windCore(haki), glow = windGlow(haki);
			// fuseau : deux plans croisés (lens.png : blanc au centre, cyan au bord)
			c.glow(LENS, (pose, vc) -> {
				strip(vc, pose, tail, head, side1, wb, wb, argb(0.95F * fade, core), argb(0.95F * fade, core), 0, 1);
				strip(vc, pose, tail, head, side2, wb * 0.8F, wb * 0.8F, argb(0.95F * fade, core), argb(0.95F * fade, core), 0, 1);
				// halo plus large et plus doux
				strip(vc, pose, tail, head, side1, wb * 2.0F, wb * 2.0F, argb(0.35F * fade, glow), argb(0.35F * fade, glow), 0, 1);
			});
			// traînée et pointes de vent
			float trail = Math.min(dist, 9.0F * size);
			Vector3f back = new Vector3f(tip).sub(new Vector3f(d).mul(trail));
			c.glow(STREAK, (pose, vc) -> {
				strip(vc, pose, back, tail, side1, 0.05F * size, wb * 0.5F, argb(0.0F, glow), argb(0.55F * fade, glow), 0, 1);
				strip(vc, pose, back, tail, side2, 0.05F * size, wb * 0.4F, argb(0.0F, glow), argb(0.45F * fade, glow), 0, 1);
				for (int i = 0; i < 7; i++) {
					double ang = i * Math.PI * 2 / 7 + age * 0.35;
					Vector3f out = new Vector3f(side1).mul((float) Math.cos(ang)).add(new Vector3f(side2).mul((float) Math.sin(ang)));
					Vector3f p0 = new Vector3f(tip).sub(new Vector3f(d).mul(lb * (0.15F + 0.08F * (i % 3))));
					Vector3f p1 = new Vector3f(p0).sub(new Vector3f(d).mul(2.2F * size)).add(new Vector3f(out).mul(1.3F * size * grow));
					streak(vc, pose, p0, p1, 0.1F * size, 0.0F, argb(0.95F * fade, core), argb(0.0F, glow));
				}
			});
		}

		@Override
		void tick(ClientLevel level, float age) {
			float dist = Math.min(len, (float) GiraffeAnim.SEN_SPEED * age);
			if (age < len / GiraffeAnim.SEN_SPEED && ((int) age) % 2 == 0) {
				Vec3 p = start.add(dir.scale(dist));
				level.addParticle(ParticleTypes.CLOUD, p.x, p.y, p.z, -dir.x * 0.05, 0.01, -dir.z * 0.05);
			}
		}
	}

	/** Entaille : deux traits croisés face à la lame, petit anneau d'air (sur un mur : poussière en plus). */
	static final class Cut extends Fx {
		final Vec3 pos;
		final Vec3 dir;
		final float size;
		final boolean wall;
		final float haki;
		final float roll;

		Cut(double born, Vec3 pos, Vec3 dir, float size, boolean wall, float haki) {
			super(born, 12.0F);
			this.pos = pos;
			this.dir = dir.lengthSqr() < 1.0E-6 ? new Vec3(0, 0, 1) : dir.normalize();
			this.size = size;
			this.wall = wall;
			this.haki = haki;
			this.roll = (float) (born * 0.7 % Math.PI);
		}

		@Override
		void render(Ctx c, float age) {
			float k = sm(0, 3, age);
			float fade = 1.0F - sm(4, 12, age);
			Vector3f d = v3(dir);
			Vector3f[] ab = basis(d);
			Vector3f center = c.rel(pos.subtract(dir.scale(wall ? 0.06 : 0.0)));
			int core = windCore(haki), glow = windGlow(haki);
			float len = (1.1F + 0.6F * k) * size;
			c.glow(SLASH, (pose, vc) -> {
				for (int i = 0; i < 2; i++) {
					double a = roll + (i == 0 ? 0.6 : -0.6);
					Vector3f along = new Vector3f(ab[0]).mul((float) Math.cos(a)).add(new Vector3f(ab[1]).mul((float) Math.sin(a)));
					Vector3f across = new Vector3f(along).cross(d).normalize();
					Vector3f p0 = new Vector3f(center).sub(new Vector3f(along).mul(len));
					Vector3f p1 = new Vector3f(center).add(new Vector3f(along).mul(len));
					strip(vc, pose, p0, p1, across, 0.16F * size, 0.16F * size, argb(fade, core), argb(fade, core), 0, 1);
					strip(vc, pose, p0, p1, across, 0.4F * size, 0.4F * size, argb(0.4F * fade, glow), argb(0.4F * fade, glow), 0, 1);
				}
			});
			c.glow(RING, (pose, vc) -> GuraMesh.ring(vc, pose, center, d, 0.2F * size + k * 0.9F * size, 0.5F * size + k * 1.5F * size,
					argb(0.45F * fade, glow), 24, age * 0.2F, 0.05F, age));
		}

		@Override
		void tick(ClientLevel level, float age) {
			if (age < 0.5F) {
				for (int i = 0; i < (wall ? 10 : 5); i++) {
					double sx = (level.getRandom().nextDouble() - 0.5) * 0.6, sy = (level.getRandom().nextDouble() - 0.5) * 0.6, sz = (level.getRandom().nextDouble() - 0.5) * 0.6;
					level.addParticle(wall ? ParticleTypes.POOF : ParticleTypes.CLOUD, pos.x + sx, pos.y + sy, pos.z + sz,
							-dir.x * 0.08 + sx * 0.1, 0.03, -dir.z * 0.08 + sz * 0.1);
				}
			}
		}
	}

	// ================================================================== X : ondes de choc carrées du Kirimanjaro

	static final class SquareShock extends Fx {
		final Vec3 pos;
		final Vec3 dir;
		final float size;
		final boolean wall;
		final float haki;
		final int frames;

		SquareShock(double born, Vec3 pos, Vec3 dir, float size, boolean wall, float haki, int frames) {
			super(born, 16.0F);
			this.pos = pos;
			this.dir = dir.lengthSqr() < 1.0E-6 ? new Vec3(0, 0, 1) : dir.normalize();
			this.size = size;
			this.wall = wall;
			this.haki = haki;
			this.frames = frames;
		}

		@Override
		void render(Ctx c, float age) {
			Vector3f d = v3(dir);
			// carrés alignés sur l'horizontale (comme le museau de Kaku)
			Vector3f a = nrm(new Vector3f(d).cross(new Vector3f(0, 1, 0)));
			if (a.lengthSquared() < 0.5F) {
				a = new Vector3f(1, 0, 0);
			}
			Vector3f b = nrm(new Vector3f(a).cross(d));
			Vector3f center = c.rel(pos.subtract(dir.scale(wall ? 0.15 : 0.0)));
			int light = mix(0xFFF6E2, 0xB89AFF, haki), dark = mix(0xE9D8B4, 0x5A2CC0, haki);
			final Vector3f fa = a, fb = b;
			c.glow(SQUARE, (pose, vc) -> {
				for (int i = 0; i < frames; i++) {
					float tt = age - i * 2.2F;
					if (tt < 0) {
						continue;
					}
					float k = 1.0F - (float) Math.pow(1.0F - Math.min(1.0F, tt / 10.0F), 3);
					float half = (0.5F + 3.2F * k) * size * (1.0F - 0.15F * i);
					float al = (1.0F - sm(4, 12, tt)) * (i == 0 ? 0.95F : 0.7F);
					Vector3f cc = new Vector3f(center).sub(new Vector3f(d).mul(i * 0.35F * size * k));
					squareFrame(vc, pose, cc, fa, fb, half, argb(al, i == 0 ? light : dark), d);
				}
			});
			// lignes de vitesse qui partent du centre dans le plan du carré
			float fade = 1.0F - sm(3, 10, age);
			if (fade > 0.01F) {
				c.glow(STREAK, (pose, vc) -> {
					for (int i = 0; i < 12; i++) {
						double ang = i * Math.PI / 6 + 0.13;
						Vector3f out = new Vector3f(fa).mul((float) Math.cos(ang)).add(new Vector3f(fb).mul((float) Math.sin(ang)));
						float r0 = (0.6F + age * 0.35F) * size, r1 = r0 + (1.2F + 0.4F * (i % 3)) * size;
						Vector3f p0 = new Vector3f(center).add(new Vector3f(out).mul(r0));
						Vector3f p1 = new Vector3f(center).add(new Vector3f(out).mul(r1));
						streak(vc, pose, p0, p1, 0.08F * size, 0.0F, argb(0.9F * fade, light), argb(0.0F, dark));
					}
				});
			}
		}

		@Override
		void tick(ClientLevel level, float age) {
			if (age < 0.5F) {
				for (int i = 0; i < (wall ? 18 : 8); i++) {
					double sx = (level.getRandom().nextDouble() - 0.5) * 1.2, sy = (level.getRandom().nextDouble() - 0.5) * 1.2, sz = (level.getRandom().nextDouble() - 0.5) * 1.2;
					level.addParticle(ParticleTypes.POOF, pos.x + sx, pos.y + sy, pos.z + sz, sx * 0.15 - dir.x * 0.1, sy * 0.1, sz * 0.15 - dir.z * 0.1);
				}
			}
		}
	}

	// ================================================================== C : impacts des coups de tête

	static final class Strike extends Fx {
		final Vec3 pos;
		final float size;
		final float haki;

		Strike(double born, Vec3 pos, float size, float haki) {
			super(born, 14.0F);
			this.pos = pos;
			this.size = size;
			this.haki = haki;
		}

		@Override
		void render(Ctx c, float age) {
			float k = 1.0F - (float) Math.pow(1.0F - Math.min(1.0F, age / 8.0F), 2);
			float fade = 1.0F - sm(4, 14, age);
			Vector3f center = c.rel(new Vec3(pos.x, Math.floor(pos.y - 0.3) + 1.04, pos.z));
			int col = mix(0xFFF3DA, 0x8A5CFF, haki);
			c.glow(RING, (pose, vc) -> GuraMesh.ring(vc, pose, center, new Vector3f(0, 1, 0), (0.3F + 1.4F * k) * size, (0.7F + 2.0F * k) * size,
					argb(0.6F * fade, col), 28, 0.0F, 0.04F, age));
			c.glow(STREAK, (pose, vc) -> {
				for (int i = 0; i < 8; i++) {
					double ang = i * Math.PI / 4 + 0.4;
					Vector3f out = new Vector3f((float) Math.cos(ang), 0, (float) Math.sin(ang));
					Vector3f p0 = new Vector3f(center).add(new Vector3f(out).mul(0.3F * size)).add(0, 0.05F, 0);
					Vector3f p1 = new Vector3f(center).add(new Vector3f(out).mul((0.9F + 1.4F * k) * size)).add(0, 0.05F + 0.5F * k * size, 0);
					streak(vc, pose, p0, p1, 0.1F * size, 0.0F, argb(0.8F * fade, col), argb(0.0F, col));
				}
			});
		}

		@Override
		void tick(ClientLevel level, float age) {
			if (age < 0.5F) {
				for (int i = 0; i < 9; i++) {
					double a = level.getRandom().nextDouble() * Math.PI * 2;
					level.addParticle(ParticleTypes.POOF, pos.x + Math.cos(a) * 0.5, pos.y + 0.1, pos.z + Math.sin(a) * 0.5,
							Math.cos(a) * 0.12, 0.05, Math.sin(a) * 0.12);
				}
			}
		}
	}

	// ================================================================== V : cercle de Rankyaku d'Amane Dachi

	static final class Ring extends Fx {
		final Vec3 center;
		final float max;
		final float y;
		final float haki;

		Ring(double born, Vec3 center, float max, float y, float haki) {
			super(born, GiraffeAnim.AMANE_RING + 8.0F);
			this.center = center;
			this.max = max;
			this.y = y;
			this.haki = haki;
		}

		private float radius(float age) {
			float tau = Math.min(1.0F, age / GiraffeAnim.AMANE_RING);
			return 1.0F + (max - 1.0F) * (1.0F - (1.0F - tau) * (1.0F - tau)) + Math.max(0.0F, age - GiraffeAnim.AMANE_RING) * 0.3F;
		}

		@Override
		void render(Ctx c, float age) {
			float r = radius(age);
			float fade = 1.0F - sm(GiraffeAnim.AMANE_RING - 2, GiraffeAnim.AMANE_RING + 8, age);
			float bright = 0.4F + 0.6F * (1.0F - sm(0, GiraffeAnim.AMANE_RING, age));
			Vector3f cc = c.rel(center.add(0, y, 0));
			int core = windCore(haki), glow = windGlow(haki);
			int segs = 96;
			// bande verticale fine (le tranchant) et halo plus haut
			c.glow(LENS, (pose, vc) -> {
				for (int s = 0; s < segs; s++) {
					double a0 = s * Math.PI * 2 / segs, a1 = (s + 1) * Math.PI * 2 / segs;
					Vector3f p0 = new Vector3f(cc).add((float) Math.cos(a0) * r, 0, (float) Math.sin(a0) * r);
					Vector3f p1 = new Vector3f(cc).add((float) Math.cos(a1) * r, 0, (float) Math.sin(a1) * r);
					Vector3f up = new Vector3f(0, 1, 0);
					strip(vc, pose, p0, p1, up, 0.13F, 0.13F, argb(fade * bright, core), argb(fade * bright, core), 0, 1);
					strip(vc, pose, p0, p1, up, 0.6F, 0.6F, argb(0.35F * fade, glow), argb(0.35F * fade, glow), 0, 1);
				}
			});
			// lame plate vue de dessus : couronne horizontale qui s'efface vers l'intérieur
			c.glow(RING, (pose, vc) -> GuraMesh.ring(vc, pose, cc, new Vector3f(0, 1, 0), Math.max(0.2F, r - 1.6F), r + 0.25F,
					argb(0.55F * fade, glow), 96, age * 0.1F, 0.0F, age));
			// arcs de vent au-dessus et au-dessous du tranchant
			c.glow(STREAK, (pose, vc) -> {
				for (int i = 0; i < 9; i++) {
					double a0 = i * 0.7 + age * 0.08 * (i % 2 == 0 ? 1 : -1);
					float hy = ((i % 5) - 2) * 0.35F;
					float rr = r * (0.9F + 0.03F * (i % 4));
					int n = 12;
					for (int s = 0; s < n; s++) {
						double aa = a0 + s * 0.06, ab = a0 + (s + 1) * 0.06;
						Vector3f p0 = new Vector3f(cc).add((float) Math.cos(aa) * rr, hy, (float) Math.sin(aa) * rr);
						Vector3f p1 = new Vector3f(cc).add((float) Math.cos(ab) * rr, hy, (float) Math.sin(ab) * rr);
						float al = 0.6F * fade * (float) Math.sin(Math.PI * s / n);
						streak(vc, pose, p0, p1, 0.08F, 0.08F, argb(al, core), argb(al, core));
					}
				}
			});
		}

		@Override
		void tick(ClientLevel level, float age) {
			if (age > GiraffeAnim.AMANE_RING) {
				return;
			}
			float r = radius(age);
			for (int i = 0; i < 2; i++) {
				double a = level.getRandom().nextDouble() * Math.PI * 2;
				double x = center.x + Math.cos(a) * r, z = center.z + Math.sin(a) * r;
				level.addParticle(ParticleTypes.CLOUD, x, center.y + y + (level.getRandom().nextDouble() - 0.5) * 0.4, z,
						Math.cos(a) * 0.15, 0.0, Math.sin(a) * 0.15);
			}
		}
	}

	// ================================================================== poussière, nuage de transformation

	static final class Dust extends Fx {
		final Vec3 pos;
		final float radius;
		final long seed;

		Dust(double born, Vec3 pos, float radius) {
			super(born, 24.0F);
			this.pos = pos;
			this.radius = radius;
			this.seed = (long) (born * 31 + pos.x * 7 + pos.z * 13);
		}

		@Override
		void render(Ctx c, float age) {
			Random rnd = new Random(seed);
			float fade = 1.0F - sm(8, 24, age);
			float k = 1.0F - (float) Math.pow(1.0F - Math.min(1.0F, age / 14.0F), 2);
			c.glow(PUFF, (pose, vc) -> {
				for (int i = 0; i < 16; i++) {
					double a = rnd.nextDouble() * Math.PI * 2 + age * 0.05;
					float r = (0.3F + (float) rnd.nextDouble() * 0.4F + k) * radius;
					Vector3f p = c.rel(pos.add(Math.cos(a) * r, 0.15 + k * 0.4 * rnd.nextDouble(), Math.sin(a) * r));
					float s = (0.35F + 0.4F * (float) rnd.nextDouble()) * (0.6F + 0.4F * k) * Math.max(0.6F, radius * 0.6F);
					GuraMesh.billboard(vc, pose, p, s, argb(0.45F * fade, 0xD9C8A8), c.camRot, (float) rnd.nextDouble() * 6.28F);
				}
			});
		}
	}

	static final class Poof extends Fx {
		final Vec3 pos;
		final float size;
		final long seed;

		Poof(double born, Vec3 pos, float size) {
			super(born, 16.0F);
			this.pos = pos;
			this.size = size;
			this.seed = (long) (born * 17 + pos.x * 3 + pos.z * 5);
		}

		@Override
		void render(Ctx c, float age) {
			Random rnd = new Random(seed);
			float k = 1.0F - (float) Math.pow(1.0F - Math.min(1.0F, age / 9.0F), 3);
			float fade = 1.0F - sm(6, 16, age);
			c.glow(PUFF, (pose, vc) -> {
				for (int i = 0; i < 22; i++) {
					Vector3f dir = nrm(new Vector3f((float) rnd.nextGaussian(), (float) rnd.nextGaussian() * 0.8F, (float) rnd.nextGaussian()));
					float r = (0.25F + 0.75F * k) * size * (0.6F + 0.4F * (float) rnd.nextDouble());
					Vector3f p = c.rel(pos.add(dir.x * r, dir.y * r, dir.z * r));
					float s = (0.45F + 0.45F * (float) rnd.nextDouble()) * size * (0.5F + 0.5F * k);
					int col = i % 3 == 0 ? 0xF2E3C2 : 0xFFFFFF;
					GuraMesh.billboard(vc, pose, p, s, argb(0.85F * fade, col), c.camRot, (float) rnd.nextDouble() * 6.28F);
				}
			});
		}
	}
}
