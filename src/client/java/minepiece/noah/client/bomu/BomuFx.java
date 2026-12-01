package minepiece.noah.client.bomu;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import minepiece.noah.ability.bomu.BomuPose;
import minepiece.noah.client.WadoShake;
import minepiece.noah.client.gura.GuraMesh;
import minepiece.noah.network.BomuFxPayload;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Effets 3D du Bomu Bomu no Mi, côté client (aucune entité). Le feu et la fumée sont faits de grosses bouffées
 * grumeleuses face caméra (atlas puffs.png, triées de la plus lointaine à la plus proche) et d'une lueur en mélange
 * additif (rendu « lightning », dégradé sans texture) qui éclaire vraiment :
 *  - explosion : éclair, boule de feu dont chaque bouffée passe du blanc au jaune, à l'orange, au rouge puis devient
 *    fumée noire qui monte ; lueur additive, onde de choc et poussière soulevée au sol, gerbes d'étincelles, mottes de
 *    terre projetées, trace brûlée aux braises rougeoyantes ; le Kibaku monte en champignon de feu ;
 *  - Breeze Breath Bomb : bouffées d'air qui jaillissent de la bouche en cône et filets d'air en spirale ;
 *  - Kibaku (charge) : halo de chaleur qui pulse de plus en plus vite, traits de feu aspirés vers le corps, anneaux de
 *    chaleur qui se resserrent au sol, puis le corps devient blanc incandescent juste avant l'explosion.
 * Haki de l'Armement : feu noir au cœur rouge sang, lueur rouge, fumée noire, étincelles rouges.
 */
public final class BomuFx {
	private static final Identifier PUFFS = MinePiece.id("textures/fx/bomu/puffs.png");
	private static final Identifier SMOKE = MinePiece.id("textures/fx/bomu/smoke.png");
	private static final Identifier SHOCK = MinePiece.id("textures/fx/bomu/shock.png");
	private static final Identifier STREAK = MinePiece.id("textures/fx/bomu/streak.png");
	private static final Identifier SCORCH = MinePiece.id("textures/fx/bomu/scorch.png");
	private static final int FULL_BRIGHT = 0xF000F0;
	private static final int MAX_EFFECTS = 160;

	private static final int[] FIRE_STOPS = {0xFFF4C0, 0xFFC838, 0xFF8618, 0xE64812, 0x96280F, 0x3A1810};
	private static final int[] HAKI_STOPS = {0xFF5060, 0x8A0A20, 0x240610, 0x10050A, 0x0A0508, 0x060405};
	private static final float[] STOP_AT = {0.0F, 0.07F, 0.22F, 0.42F, 0.68F, 1.0F};

	private static final List<Fx> EFFECTS = new ArrayList<>();
	private static final List<Fx> PENDING = new ArrayList<>();

	private BomuFx() {}

	// ================================================================== réception, boucle

	public static void receive(BomuFxPayload p) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		Vec3 pos = new Vec3(p.x(), p.y(), p.z());
		boolean haki = (p.flags() & BomuFxPayload.HAKI) != 0;
		switch (p.kind()) {
			case BomuFxPayload.EXPLOSION -> {
				PENDING.add(new Explosion(level.getGameTime(), pos, p.a(), haki, (p.flags() & BomuFxPayload.BIG) != 0,
						(p.flags() & BomuFxPayload.SCORCH) != 0, p.seed()));
				// secousse de la caméra des joueurs proches (pas pour les petites explosions des coups de poing)
				if (mc.player != null && p.a() >= 2.0F) {
					double d = mc.player.position().distanceTo(pos);
					float range = p.a() * 5.0F;
					if (d < range) {
						float k = 1.0F - (float) (d / range);
						WadoShake.start(6 + (int) (p.a() * 1.5F), Math.max(1, Math.round(p.a() * 0.7F * k)));
					}
				}
			}
			case BomuFxPayload.BREATH -> PENDING.add(new Breath(level.getGameTime(), pos, new Vec3(p.vx(), p.vy(), p.vz()).normalize(), p.a(),
					haki, p.owner(), p.seed()));
			default -> {}
		}
	}

	public static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null) {
			clear();
			return;
		}
		flush();
		long now = level.getGameTime();
		EFFECTS.removeIf(fx -> now - fx.born > fx.life + 1);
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
		Ctx c = new Ctx(ctx.poseStack(), ctx.submitNodeCollector(), ls.cameraRenderState.pos, mc.gameRenderer.mainCamera().rotation(), level,
				partial);
		for (Fx fx : EFFECTS) {
			float age = (float) (now - fx.born);
			if (age >= 0 && age <= fx.life && fx.pos.distanceToSqr(c.cam) < 200 * 200) {
				c.core = fx instanceof Explosion e && fx.pos.distanceTo(c.cam) < e.r * 1.3F;
				fx.render(c, age);
			}
		}
		c.core = false;
		// Kibaku : la charge autour du corps de chaque joueur
		for (Player p : level.players()) {
			if (BomuPose.pose(p) == BomuPose.KIBAKU_CHARGE && p.distanceToSqr(c.cam) < 160 * 160) {
				BomuAnim.View v = BomuAnim.view(p, partial);
				if (v != null) {
					charge(c, p, v);
				}
			}
		}
		c.flush();
	}

	// ================================================================== contexte, bouffées

	/** Une bouffée face caméra (feu ou fumée) : centre (relatif à la caméra), taille, couleur, rotation, variante (0..3). */
	record Puff(Vector3f c, float size, int color, float roll, int variant, float dist) {}

	static final class Ctx {
		final PoseStack ps;
		final SubmitNodeCollector col;
		final Vec3 cam;
		final Quaternionf camRot;
		final ClientLevel level;
		final float partial;
		/** Bouffées de toute l'image, triées et envoyées ensemble à la fin (feu et fumée se recouvrent dans le bon ordre). */
		final List<Puff> puffs = new ArrayList<>();
		/** Lueurs additives de toute l'image. */
		final List<Puff> glows = new ArrayList<>();
		/** Caméra au cœur de l'effet en cours (le lanceur de son propre Kibaku) : les bouffées et lueurs proches s'effacent plus tôt. */
		boolean core;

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

		boolean firstPersonSelf(int id) {
			Minecraft mc = Minecraft.getInstance();
			return mc.player != null && mc.player.getId() == id && mc.options.getCameraType() == CameraType.FIRST_PERSON;
		}

		void draw(RenderType type, Geometry g) {
			col.submitCustomGeometry(ps, type, g::emit);
		}

		void puff(Vector3f c, float size, int argb, float roll, int variant) {
			if ((argb >>> 24) < 3 || size <= 0.01F) {
				return;
			}
			// une bouffée aussi grande que sa distance remplit tout l'écran (le lanceur au cœur de son Kibaku) : elle s'efface
			// quand la caméra s'en approche
			float d = c.length();
			if (d < size * (core ? 1.7F : 0.9F)) {
				float k = core ? sm((d / size - 0.75F) / 0.95F) : Mth.clamp((d / (size * 0.9F) - 0.3F) / 0.7F, 0.0F, 1.0F);
				argb = argb(((argb >>> 24) / 255.0F) * k, argb);
				if ((argb >>> 24) < 3) {
					return;
				}
			}
			puffs.add(new Puff(c, size, argb, roll, variant & 3, d));
		}

		void glow(Vector3f c, float size, int rgb, float intensity) {
			if (intensity <= 0.01F || size <= 0.01F) {
				return;
			}
			// caméra dans la lueur (le lanceur au cœur de son Kibaku) : elle s'efface, sinon tout l'écran serait jaune
			float d = c.length();
			if (d < size * (core ? 1.7F : 0.6F)) {
				intensity *= core ? sm((d / size - 0.75F) / 0.95F) : sm(d / (size * 0.6F));
				if (intensity <= 0.01F) {
					return;
				}
			}
			glows.add(new Puff(c, size, argb(Math.min(1.0F, intensity), rgb), 0.0F, 0, c.length()));
		}

		void flush() {
			if (!puffs.isEmpty()) {
				puffs.sort((a, b) -> Float.compare(b.dist(), a.dist()));
				final List<Puff> list = new ArrayList<>(puffs);
				col.submitCustomGeometry(ps, RenderTypes.entityTranslucentEmissive(PUFFS), (pose, vc) -> {
					for (Puff p : list) {
						float u0 = (p.variant() % 2) * 0.5F, v0 = (p.variant() / 2) * 0.5F;
						sprite(vc, pose, p.c(), p.size(), p.color(), camRot, p.roll(), u0, v0, u0 + 0.5F, v0 + 0.5F);
					}
				});
				puffs.clear();
			}
			if (!glows.isEmpty()) {
				final List<Puff> list = new ArrayList<>(glows);
				col.submitCustomGeometry(ps, RenderTypes.lightning(), (pose, vc) -> {
					for (Puff p : list) {
						glowFan(vc, pose, p.c(), p.size(), p.color(), camRot);
					}
				});
				glows.clear();
			}
		}
	}

	@FunctionalInterface
	interface Geometry {
		void emit(PoseStack.Pose pose, VertexConsumer vc);
	}

	abstract static class Fx {
		final long born;
		final float life;
		final Vec3 pos;

		Fx(long born, float life, Vec3 pos) {
			this.born = born;
			this.life = life;
			this.pos = pos;
		}

		abstract void render(Ctx c, float age);
	}

	// ------------------------------------------------------------------ outils

	/** Nombre pseudo-aléatoire dans [0, 1) tiré de (seed, k) : mêmes formes à chaque image. */
	static float hash(int seed, int k) {
		int h = seed * 0x27D4EB2D + k * 0x165667B1;
		h ^= h >>> 15;
		h *= 0x85EBCA77;
		h ^= h >>> 13;
		h *= 0xC2B2AE3D;
		h ^= h >>> 16;
		return (h & 0xFFFFFF) / (float) 0x1000000;
	}

	static float signed(int seed, int k) {
		return hash(seed, k) * 2.0F - 1.0F;
	}

	/** Direction unitaire tirée au hasard, plutôt vers le haut (bias : 0 = sphère entière, 1 = demi-sphère haute). */
	static Vector3f dir(int seed, int k, float bias) {
		float a = hash(seed, k) * Mth.TWO_PI;
		float y = Mth.lerp(bias, signed(seed, k + 1), 0.15F + 0.85F * hash(seed, k + 1));
		float s = Mth.sqrt(Math.max(0.0F, 1.0F - y * y));
		return new Vector3f(Mth.cos(a) * s, y, Mth.sin(a) * s);
	}

	static float sm(float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		return k * k * (3.0F - 2.0F * k);
	}

	static float out(float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		return 1.0F - (1.0F - k) * (1.0F - k) * (1.0F - k);
	}

	static int argb(float a, int rgb) {
		return Mth.clamp((int) (a * 255.0F), 0, 255) << 24 | (rgb & 0xFFFFFF);
	}

	static int lerpRgb(int a, int b, float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		int r = (int) Mth.lerp(k, a >> 16 & 255, b >> 16 & 255);
		int g = (int) Mth.lerp(k, a >> 8 & 255, b >> 8 & 255);
		int bl = (int) Mth.lerp(k, a & 255, b & 255);
		return r << 16 | g << 8 | bl;
	}

	static int scaleRgb(int c, float k) {
		return lerpRgb(0, c, k);
	}

	/** Couleur du feu selon son âge (0 = blanc incandescent, 1 = braise sombre). */
	static int fire(float k, boolean haki) {
		int[] stops = haki ? HAKI_STOPS : FIRE_STOPS;
		k = Mth.clamp(k, 0.0F, 1.0F);
		for (int i = 1; i < STOP_AT.length; i++) {
			if (k <= STOP_AT[i]) {
				return lerpRgb(stops[i - 1], stops[i], (k - STOP_AT[i - 1]) / (STOP_AT[i] - STOP_AT[i - 1]));
			}
		}
		return stops[stops.length - 1];
	}

	static int smokeColor(float k, boolean haki, float env) {
		return scaleRgb(lerpRgb(haki ? 0x0E0A10 : 0x26201C, haki ? 0x2E2430 : 0x5E5852, k), env);
	}

	/** Lumière du monde autour d'un point (et juste au-dessus). */
	static int light(ClientLevel level, Vec3 at) {
		BlockPos p = BlockPos.containing(at);
		BlockPos q = p.above();
		int block = Math.max(level.getBrightness(LightLayer.BLOCK, p), level.getBrightness(LightLayer.BLOCK, q));
		int sky = Math.max(level.getBrightness(LightLayer.SKY, p), level.getBrightness(LightLayer.SKY, q));
		return block << 4 | sky << 20;
	}

	static float env(int light) {
		return 0.3F + 0.7F * Math.max(light >> 4 & 15, light >> 20 & 15) / 15.0F;
	}

	/** Dessus du sol (bloc à collision) sous le point, de up blocs au-dessus à down blocs en dessous ; NaN si rien. */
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

	// ------------------------------------------------------------------ primitives

	/** Carré face caméra (repère de la caméra), rectangle de texture (u0, v0) - (u1, v1). */
	static void sprite(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float size, int color, Quaternionf camera, float roll,
			float u0, float v0, float u1, float v1) {
		Vector3f w = pose.pose().transformPosition(new Vector3f(c));
		float cr = Mth.cos(roll), sr = Mth.sin(roll);
		float[][] corners = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
		float[][] uv = {{u0, v1}, {u1, v1}, {u1, v0}, {u0, v0}};
		for (int k = 0; k < 4; k++) {
			float x = corners[k][0] * size, y = corners[k][1] * size;
			Vector3f o = new Vector3f(x * cr - y * sr, x * sr + y * cr, 0.0F).rotate(camera);
			vc.addVertex(w.x + o.x, w.y + o.y, w.z + o.z).setColor(color).setUv(uv[k][0], uv[k][1]).setOverlay(OverlayTexture.NO_OVERLAY)
					.setLight(FULL_BRIGHT).setNormal(0.0F, 0.0F, 1.0F);
		}
	}

	/** Lueur additive face caméra (rendu « lightning » : couleur x opacité ajoutée à l'image) : dégradé du centre au bord, sans texture. */
	static void glowFan(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float size, int argb, Quaternionf camera) {
		Vector3f w = pose.pose().transformPosition(new Vector3f(c));
		float a = (argb >>> 24) / 255.0F;
		int rgb = argb & 0xFFFFFF;
		int cCenter = argb(a, rgb), cMid = argb(a * 0.42F, rgb), cOut = argb(a * 0.12F, rgb), cEdge = argb(0.0F, rgb);
		int seg = 32;
		Vector3f[] mid = new Vector3f[seg + 1], out = new Vector3f[seg + 1], edge = new Vector3f[seg + 1];
		for (int i = 0; i <= seg; i++) {
			float ang = i * Mth.TWO_PI / seg;
			Vector3f o = new Vector3f(Mth.cos(ang), Mth.sin(ang), 0.0F).rotate(camera);
			mid[i] = new Vector3f(o).mul(size * 0.28F).add(w);
			out[i] = new Vector3f(o).mul(size * 0.6F).add(w);
			edge[i] = new Vector3f(o).mul(size).add(w);
		}
		// trois couronnes (centre -> 0,28 -> 0,6 -> bord) ; les deux sens : la lueur est visible quel que soit l'ordre des sommets
		// retenu par le rendu (élimination des faces arrière)
		for (int i = 0; i < seg; i++) {
			band(vc, w, w, mid[i + 1], mid[i], cCenter, cCenter, cMid, cMid);
			band(vc, mid[i], mid[i + 1], out[i + 1], out[i], cMid, cMid, cOut, cOut);
			band(vc, out[i], out[i + 1], edge[i + 1], edge[i], cOut, cOut, cEdge, cEdge);
		}
	}

	private static void band(VertexConsumer vc, Vector3f a, Vector3f b, Vector3f c, Vector3f d, int ca, int cb, int cc, int cd) {
		lv(vc, a, ca);
		lv(vc, b, cb);
		lv(vc, c, cc);
		lv(vc, d, cd);
		lv(vc, d, cd);
		lv(vc, c, cc);
		lv(vc, b, cb);
		lv(vc, a, ca);
	}

	private static void lv(VertexConsumer vc, Vector3f p, int color) {
		vc.addVertex(p.x, p.y, p.z).setColor(color);
	}

	/** Traînée lumineuse additive de tail (éteinte) à head (opacité a), visible des deux côtés. */
	static void lightStreak(VertexConsumer vc, PoseStack.Pose pose, Vector3f tail, Vector3f head, float w, int rgb, float a) {
		Vector3f d = new Vector3f(head).sub(tail);
		Vector3f mid = new Vector3f(head).add(tail).mul(0.5F);
		Vector3f side = new Vector3f(d).cross(mid);
		if (side.lengthSquared() < 1.0E-10F || a <= 0.01F) {
			return;
		}
		side.normalize().mul(w * 0.5F);
		Vector3f t0 = pose.pose().transformPosition(new Vector3f(tail).sub(side)), t1 = pose.pose().transformPosition(new Vector3f(tail).add(side));
		Vector3f h0 = pose.pose().transformPosition(new Vector3f(head).sub(side)), h1 = pose.pose().transformPosition(new Vector3f(head).add(side));
		int ct = argb(0.0F, rgb), ch = argb(Math.min(1.0F, a), rgb);
		lv(vc, t0, ct);
		lv(vc, h0, ch);
		lv(vc, h1, ch);
		lv(vc, t1, ct);
		lv(vc, t1, ct);
		lv(vc, h1, ch);
		lv(vc, h0, ch);
		lv(vc, t0, ct);
	}

	private static void v(VertexConsumer vc, PoseStack.Pose pose, Vector3f p, int color, float u, float w, int light) {
		vc.addVertex(pose, p.x, p.y, p.z).setColor(color).setUv(u, w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
				.setNormal(pose, 0.0F, 1.0F, 0.0F);
	}

	/** Quadrilatère visible des deux côtés. */
	static void quad2(VertexConsumer vc, PoseStack.Pose pose, Vector3f a, Vector3f b, Vector3f c, Vector3f d, int ca, int cb, int cc, int cd,
			float[] uv, int light) {
		v(vc, pose, a, ca, uv[0], uv[1], light);
		v(vc, pose, b, cb, uv[2], uv[3], light);
		v(vc, pose, c, cc, uv[4], uv[5], light);
		v(vc, pose, d, cd, uv[6], uv[7], light);
		v(vc, pose, d, cd, uv[6], uv[7], light);
		v(vc, pose, c, cc, uv[4], uv[5], light);
		v(vc, pose, b, cb, uv[2], uv[3], light);
		v(vc, pose, a, ca, uv[0], uv[1], light);
	}

	/** Anneau horizontal (couronne) visible des deux côtés ; texture : u autour, v de l'intérieur (0) vers l'extérieur (1). */
	static void ring(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float r0, float r1, int color, int segments, float spin) {
		for (int i = 0; i < segments; i++) {
			float t0 = (float) i / segments, t1 = (float) (i + 1) / segments;
			float a0 = t0 * Mth.TWO_PI + spin, a1 = t1 * Mth.TWO_PI + spin;
			Vector3f i0 = new Vector3f(Mth.cos(a0) * r0, 0, Mth.sin(a0) * r0).add(c), o0 = new Vector3f(Mth.cos(a0) * r1, 0, Mth.sin(a0) * r1).add(c);
			Vector3f i1 = new Vector3f(Mth.cos(a1) * r0, 0, Mth.sin(a1) * r0).add(c), o1 = new Vector3f(Mth.cos(a1) * r1, 0, Mth.sin(a1) * r1).add(c);
			quad2(vc, pose, i0, o0, o1, i1, color, color, color, color, new float[] {t0 * 4, 0, t0 * 4, 1, t1 * 4, 1, t1 * 4, 0}, FULL_BRIGHT);
		}
	}

	/** Traînée (étincelle, filet d'air) de tail à head, face caméra, visible des deux côtés ; texture streak : tête vive à u = 1. */
	static void streak(VertexConsumer vc, PoseStack.Pose pose, Vector3f tail, Vector3f head, float w, int color) {
		Vector3f d = new Vector3f(head).sub(tail);
		Vector3f mid = new Vector3f(head).add(tail).mul(0.5F);
		Vector3f side = new Vector3f(d).cross(mid);
		if (side.lengthSquared() < 1.0E-10F) {
			return;
		}
		side.normalize().mul(w * 0.5F);
		Vector3f a = new Vector3f(tail).sub(side), b = new Vector3f(head).sub(side), cc = new Vector3f(head).add(side), dd = new Vector3f(tail).add(side);
		quad2(vc, pose, a, b, cc, dd, color, color, color, color, new float[] {0, 0, 1, 0, 1, 1, 0, 1}, FULL_BRIGHT);
	}

	/** Carré horizontal (trace au sol), centré en c, tourné de rot (dessus seulement). */
	static void decal(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float r, float rot, int color, int light) {
		float cr = Mth.cos(rot) * r, sr = Mth.sin(rot) * r;
		float[][] q = {{-cr + sr, -sr - cr, 0, 0}, {cr + sr, sr - cr, 1, 0}, {cr - sr, sr + cr, 1, 1}, {-cr - sr, -sr + cr, 0, 1}};
		for (int k = 3; k >= 0; k--) {
			vc.addVertex(pose, c.x + q[k][0], c.y, c.z + q[k][1]).setColor(color).setUv(q[k][2], q[k][3]).setOverlay(OverlayTexture.NO_OVERLAY)
					.setLight(light).setNormal(pose, 0.0F, 1.0F, 0.0F);
		}
	}

	// ================================================================== explosion

	static final class Explosion extends Fx {
		final float r;
		final boolean haki;
		final boolean big;
		final boolean scorch;
		final int seed;
		/** Durée du feu et de la fumée (la trace au sol reste plus longtemps). */
		final float fireLife;
		double ground = Double.NaN;
		boolean groundKnown;

		Explosion(long born, Vec3 pos, float r, boolean haki, boolean big, boolean scorch, int seed) {
			super(born, Math.max(26.0F + r * 5.5F, scorch ? 180.0F : 0.0F), pos);
			this.r = r;
			this.haki = haki;
			this.big = big;
			this.scorch = scorch;
			this.seed = seed;
			this.fireLife = 26.0F + r * 5.5F;
		}

		@Override
		void render(Ctx c, float t) {
			// le sol sous l'explosion (relu un peu après : le cratère est creusé juste après l'arrivée de l'effet)
			if (!groundKnown && t > 2.0F) {
				ground = groundY(c.level, pos.x, pos.y, pos.z, 1, (int) Math.ceil(r + 2));
				groundKnown = true;
			}
			double gy = groundKnown ? ground : groundY(c.level, pos.x, pos.y, pos.z, 1, (int) Math.ceil(r + 2));
			Vector3f C = c.rel(pos);
			if (scorch && !Double.isNaN(gy)) {
				scorch(c, t, gy);
			}
			if (t > fireLife) {
				return;
			}
			float env = env(light(c.level, pos));
			boolean onGround = !Double.isNaN(gy) && pos.y - gy < r * 0.9F;
			fireball(c, C, t, env);
			if (big) {
				mushroom(c, C, t, env);
			}
			flash(c, C, t);
			if (onGround) {
				float gyRel = (float) (gy - c.cam.y);
				shockwave(c, C, t, gyRel + 0.05F);
				dust(c, C, t, gyRel, env);
			}
			sparks(c, C, t);
			if (r >= 2.4F) {
				debris(c, C, t, env);
			}
		}

		/** Bouffée de feu qui vit : feu (blanc -> rouge) puis fumée qui monte ; ph : avancement (0..1), age normalisé. */
		void firePuff(Ctx c, Vector3f p, float size, float ph, float smokeAt, float roll, int variant, float env, float alpha) {
			if (ph < smokeAt) {
				float k = ph / smokeAt;
				int col = fire(k * 0.95F, haki);
				c.puff(p, size, argb(alpha * (0.92F + 0.08F * (1 - k)), col), roll, variant);
				// lueur : forte au début, s'éteint avec le feu
				float g = (1.0F - k) * (1.0F - k);
				c.glow(p, size * 1.3F, haki ? 0x9A0014 : fire(0.1F + k * 0.5F, false), g * (haki ? 0.4F : 0.42F) * alpha);
			} else {
				float k = (ph - smokeAt) / (1.0F - smokeAt);
				int col = smokeColor(k, haki, env);
				// la braise s'éteint dans la fumée
				if (k < 0.25F) {
					col = lerpRgb(scaleRgb(fire(0.95F, haki), Math.max(env, 0.6F)), col, k / 0.25F);
				}
				c.puff(p, size * (1.0F + 0.55F * k), argb(alpha * 0.88F * (1.0F - sm((k - 0.45F) / 0.55F)), col), roll, variant);
			}
		}

		/** Éclair : grande lueur blanche et cœur blanc pendant les premiers ticks. */
		void flash(Ctx c, Vector3f C, float t) {
			if (t > 8.0F) {
				return;
			}
			float k = t / 8.0F;
			c.glow(C, r * (2.0F + 1.2F * k), haki ? 0xC0102A : 0xFFF0C0, (1.0F - k) * (1.0F - k) * (haki ? 0.45F : 0.85F));
			c.glow(C, r * 3.0F, haki ? 0x60000C : 0xFF9A40, (1.0F - k) * 0.25F);
			if (t < 3.0F) {
				c.puff(C, r * (0.55F + 0.35F * t / 3.0F), argb(1.0F - t / 3.0F, haki ? 0xFFD0D8 : 0xFFFFFF), seed, 0);
			}
		}

		/** Boule de feu : bouffées qui jaillissent, gonflent, montent, passent du blanc à la braise puis à la fumée. */
		void fireball(Ctx c, Vector3f C, float t, float env) {
			int n = Mth.clamp((int) (6 + r * 3.2F), 6, 30);
			for (int i = 0; i < n; i++) {
				float h = hash(seed, 10 + i), h2 = hash(seed, 40 + i), h3 = hash(seed, 70 + i);
				Vector3f d = dir(seed, 100 + i * 3, 0.35F);
				float spread = r * (0.12F + 0.5F * h) * out(t / 5.0F);
				float life = fireLife * (0.7F + 0.3F * h3);
				float q = t / life;
				if (q >= 1.0F) {
					continue;
				}
				float rise = r * (0.15F + 0.25F * h) * q * q * 3.0F + r * 0.6F * Math.max(0, q - 0.35F);
				Vector3f p = new Vector3f(d).mul(spread).add(C).add(0, rise, 0);
				float size = r * (0.36F + 0.24F * h2) * (0.35F + 0.65F * out(t / 4.0F)) * (1.0F + 0.5F * q);
				float roll = h * Mth.TWO_PI + t * 0.03F * signed(seed, 130 + i);
				firePuff(c, p, size, q, 0.42F + 0.12F * h2, roll, i, env, 1.0F);
			}
		}

		/** Kibaku : colonne de feu qui monte, chapeau en anneau, puis le champignon de fumée. */
		void mushroom(Ctx c, Vector3f C, float t, float env) {
			float life = fireLife * 1.05F;
			float q = t / life;
			if (q >= 1.0F) {
				return;
			}
			float H = r * 1.9F * out(t / 22.0F);
			for (int j = 0; j < 8; j++) {
				float y = H * j / 8.0F;
				Vector3f p = new Vector3f(C).add(signed(seed, 200 + j) * r * 0.08F, y, signed(seed, 220 + j) * r * 0.08F);
				firePuff(c, p, r * (0.3F - 0.012F * j) * (0.4F + 0.6F * out(t / 8.0F)), q * (0.9F + 0.1F * j / 8.0F), 0.4F, seed + j, j, env, 1.0F);
			}
			float ring = r * (0.28F + 0.5F * out(t / 22.0F));
			for (int i = 0; i < 12; i++) {
				float a = i * Mth.TWO_PI / 12.0F + hash(seed, 240 + i) * 0.4F + t * 0.01F;
				Vector3f p = new Vector3f(C).add(Mth.cos(a) * ring, H + r * 0.12F * signed(seed, 260 + i) - r * 0.08F, Mth.sin(a) * ring);
				firePuff(c, p, r * (0.32F + 0.1F * hash(seed, 280 + i)) * (0.35F + 0.65F * out(t / 12.0F)), q * 0.95F, 0.45F, i * 1.7F + t * 0.02F,
						i + 1, env, 1.0F);
			}
			// cœur du chapeau
			firePuff(c, new Vector3f(C).add(0, H + r * 0.1F, 0), r * 0.5F * (0.4F + 0.6F * out(t / 12.0F)), q * 0.9F, 0.4F, seed, 2, env, 1.0F);
		}

		/** Onde de choc : anneau lumineux qui court au sol. */
		void shockwave(Ctx c, Vector3f C, float t, float groundRelY) {
			float life = 9.0F + r;
			if (t > life) {
				return;
			}
			float k = t / life;
			float R = r * (0.4F + 2.0F * out(k));
			Vector3f g = new Vector3f(C.x, groundRelY, C.z);
			int col = haki ? 0xFF3048 : 0xFFF0C8;
			c.draw(RenderTypes.entityTranslucentEmissive(SHOCK), (pose, vc) -> {
				ring(vc, pose, g, R * 0.6F, R, argb(0.85F * (1.0F - k), col), 56, seed * 0.1F);
				ring(vc, pose, new Vector3f(g).add(0, 0.02F, 0), R * 0.35F, R * 0.7F, argb(0.35F * (1.0F - k), haki ? 0x500010 : 0xFFFFFF), 56,
						-seed * 0.1F);
			});
		}

		/** Poussière soulevée au ras du sol, chassée vers l'extérieur par l'onde. */
		void dust(Ctx c, Vector3f C, float t, float gyRel, float env) {
			float life = 22.0F + r * 3.0F;
			if (t > life) {
				return;
			}
			int n = Mth.clamp((int) (6 + r * 2.0F), 6, 22);
			int col = scaleRgb(haki ? 0x3A2E30 : 0x9A8466, env);
			for (int i = 0; i < n; i++) {
				float a = (i + hash(seed, 800 + i) * 0.6F) * Mth.TWO_PI / n;
				float q = t / (life * (0.75F + 0.25F * hash(seed, 820 + i)));
				if (q >= 1.0F) {
					continue;
				}
				float R = r * (0.5F + 1.4F * out(q * 1.6F));
				Vector3f p = new Vector3f(C.x + Mth.cos(a) * R, gyRel + 0.3F + r * 0.12F * q, C.z + Mth.sin(a) * R);
				c.puff(p, r * (0.22F + 0.12F * hash(seed, 840 + i)) * (0.6F + 0.8F * q), argb(0.7F * sm(t / 2.0F) * (1.0F - sm((q - 0.4F) / 0.6F)), col),
						a * 3.0F, i + 2);
			}
		}

		/** Gerbes d'étincelles : traits lumineux projetés en cloche (mélange additif). */
		void sparks(Ctx c, Vector3f C, float t) {
			int n = big ? 30 : r >= 2.0F ? 18 : 8;
			c.draw(RenderTypes.lightning(), (pose, vc) -> {
				for (int i = 0; i < n; i++) {
					float h = hash(seed, 300 + i);
					float life = 8.0F + 8.0F * h + r;
					if (t > life) {
						continue;
					}
					Vector3f d = dir(seed, 320 + i * 3, 0.55F);
					float speed = r * (0.16F + 0.16F * hash(seed, 400 + i));
					Vector3f head = pos(C, d, speed, t);
					Vector3f tail = pos(C, d, speed, Math.max(0.0F, t - 1.8F));
					float k = t / life;
					lightStreak(vc, pose, tail, head, 0.06F + 0.025F * r, fire(0.1F + 0.45F * k, haki), 1.0F - k);
				}
			});
		}

		private static Vector3f pos(Vector3f C, Vector3f d, float speed, float t) {
			float dist = speed / 0.18F * (1.0F - (float) Math.exp(-t * 0.18F));
			return new Vector3f(d).mul(dist).add(C).add(0, -0.022F * t * t, 0);
		}

		/** Mottes de terre projetées qui retombent en tournoyant. */
		void debris(Ctx c, Vector3f C, float t, float env) {
			int n = big ? 16 : 7;
			int lt = light(c.level, pos);
			c.draw(RenderTypes.entityTranslucent(SMOKE), (pose, vc) -> {
				for (int i = 0; i < n; i++) {
					float life = 18.0F + 10.0F * hash(seed, 500 + i);
					if (t > life) {
						continue;
					}
					Vector3f d = dir(seed, 520 + i * 3, 0.85F);
					float v = r * (0.12F + 0.1F * hash(seed, 560 + i));
					Vector3f p = new Vector3f(d.x * v * t, d.y * v * t * 1.6F - 0.045F * t * t, d.z * v * t).add(C);
					Quaternionf rot = new Quaternionf().rotateXYZ(t * 0.3F + i, t * 0.21F, t * 0.17F + i * 0.5F);
					int col = scaleRgb(lerpRgb(0x4A3A2A, 0x2A1E14, hash(seed, 600 + i)), env);
					GuraMesh.cube(vc, pose, p, 0.07F + 0.07F * hash(seed, 620 + i) * Math.min(2.0F, r * 0.35F), rot,
							argb(1.0F - sm((t - life + 4) / 4.0F), col), lt);
				}
			});
		}

		/** Trace brûlée au sol (reste plusieurs secondes, s'efface à la fin), braises rougeoyantes au début. */
		void scorch(Ctx c, float t, double gy) {
			float al = sm(t / 3.0F) * (1.0F - sm((t - (life - 50)) / 50.0F)) * 0.92F;
			if (al <= 0.01F) {
				return;
			}
			Vector3f g = c.rel(new Vec3(pos.x, gy + 0.02, pos.z));
			int lt = light(c.level, new Vec3(pos.x, gy + 0.2, pos.z));
			c.draw(RenderTypes.entityTranslucent(SCORCH), (pose, vc) -> decal(vc, pose, g, r * (big ? 1.05F : 0.85F), hash(seed, 700) * Mth.TWO_PI,
					argb(al, 0xFFFFFF), lt));
			float ember = 1.0F - sm(t / 70.0F);
			if (ember > 0.02F) {
				Vector3f g2 = new Vector3f(g).add(0, 0.015F, 0);
				c.draw(RenderTypes.entityTranslucentEmissive(SCORCH), (pose, vc) -> decal(vc, pose, g2, r * (big ? 0.8F : 0.6F),
						hash(seed, 701) * Mth.TWO_PI, argb(ember * 0.55F, haki ? 0xFF1030 : 0xFF5A10), FULL_BRIGHT));
			}
		}
	}

	// ================================================================== X : Breeze Breath Bomb

	static final class Breath extends Fx {
		final Vec3 dir;
		final float range;
		final boolean haki;
		final int owner;
		final int seed;

		Breath(long born, Vec3 mouth, Vec3 dir, float range, boolean haki, int owner, int seed) {
			super(born, 8 + 14, mouth);
			this.dir = dir;
			this.range = range;
			this.haki = haki;
			this.owner = owner;
			this.seed = seed;
		}

		@Override
		void render(Ctx c, float t) {
			float T = 8.0F;
			float fade = 1.0F - sm((t - T - 1.0F) / 11.0F);
			if (fade <= 0.01F) {
				return;
			}
			Vector3f M = c.rel(pos);
			Vector3f D = new Vector3f((float) dir.x, (float) dir.y, (float) dir.z);
			Vector3f a = new Vector3f(), b = new Vector3f();
			GuraMesh.basis(D, a, b);
			boolean self = c.firstPersonSelf(owner);
			float env = env(light(c.level, pos));
			int air = scaleRgb(haki ? 0xA898C0 : 0xF4FAFF, env);
			float spread = (float) Math.tan(Math.toRadians(28));
			// bouffées d'air qui jaillissent en cône
			for (int i = 0; i < 22; i++) {
				float ti = i * 0.28F;
				float s = (t - ti) / T;
				if (s <= 0) {
					continue;
				}
				float h = hash(seed, i);
				float d = range * out(Math.min(1.0F, s)) * (0.45F + 0.55F * h);
				if (self && d < 2.0F) {
					continue;
				}
				float ang = hash(seed, 40 + i) * Mth.TWO_PI;
				float off = d * spread * hash(seed, 80 + i);
				Vector3f p = new Vector3f(D).mul(d).add(M).add(new Vector3f(a).mul(Mth.cos(ang) * off)).add(new Vector3f(b).mul(Mth.sin(ang) * off));
				c.puff(p, 0.3F + d * 0.16F, argb(0.42F * sm(s * 4.0F) * fade, air), h * Mth.TWO_PI + t * 0.08F, i);
			}
			// les filets s'effacent dès que le souffle s'embrase
			float streakFade = 1.0F - sm((t - T) / 4.0F);
			// filets d'air en spirale autour de l'axe du souffle
			c.draw(RenderTypes.entityTranslucentEmissive(STREAK), (pose, vc) -> {
				float front = range * out(Math.min(1.0F, t / T));
				for (int k = 0; k < 3; k++) {
					Vector3f prev = null;
					for (int j = 0; j <= 16; j++) {
						float s = front * j / 16.0F;
						if (self && s < 2.0F) {
							prev = null;
							continue;
						}
						float ang = s * 1.6F - t * 0.5F + k * 2.094F;
						float rad = s * spread * 0.6F;
						Vector3f p = new Vector3f(D).mul(s).add(M).add(new Vector3f(a).mul(Mth.cos(ang) * rad)).add(new Vector3f(b).mul(Mth.sin(ang) * rad));
						if (prev != null) {
							float al = 0.6F * streakFade * (0.3F + 0.7F * j / 16.0F);
							streak(vc, pose, prev, p, 0.08F + 0.05F * s, argb(al, haki ? 0xD0B0F0 : 0xFFFFFF));
						}
						prev = p;
					}
				}
			});
		}
	}

	// ================================================================== V : Kibaku (charge)

	/** Autour du corps qui se charge : halo de chaleur, traits de feu aspirés, anneaux au sol, corps blanc juste avant. */
	static void charge(Ctx c, Player p, BomuAnim.View v) {
		float t = v.t();
		float pr = v.progress();
		boolean haki = v.haki() > 0.5F;
		boolean self = c.firstPersonSelf(p.getId());
		Vec3 feet = p.getPosition(c.partial);
		Vector3f C = c.rel(feet.add(0, 1.0, 0));
		int seed = p.getId() * 31;
		float pulse = 0.5F + 0.5F * Mth.sin(t * (0.35F + 1.6F * pr));
		if (!self) {
			c.glow(C, 1.4F + 1.4F * pr + 0.35F * pulse, haki ? 0xE01030 : 0xFF7A20, 0.25F + 0.6F * pr * (0.7F + 0.3F * pulse));
			c.glow(C, 0.8F + 0.6F * pr, haki ? 0xFF5068 : 0xFFE090, 0.15F + 0.55F * pr * pulse);
		}
		// traits de feu aspirés vers le corps
		c.draw(RenderTypes.lightning(), (pose, vc) -> {
			int n = 8 + (int) (12 * pr);
			for (int i = 0; i < n; i++) {
				float ph = (t * (0.045F + 0.05F * pr) + hash(seed, i)) % 1.0F;
				Vector3f d = dir(seed, 30 + i * 3, 0.2F);
				float dist = 0.5F + 3.0F * (1.0F - ph);
				Vector3f head = new Vector3f(d).mul(dist).add(C);
				Vector3f tail = new Vector3f(d).mul(dist + 0.5F + 0.7F * pr).add(C);
				if (self && head.length() < 1.2F) {
					continue;
				}
				lightStreak(vc, pose, tail, head, 0.07F + 0.06F * pr, haki ? 0xFF2040 : 0xFFB040, ph * (0.4F + 0.6F * pr));
			}
		});
		// anneaux de chaleur qui se resserrent au sol
		double gy = groundY(c.level, feet.x, feet.y + 0.5, feet.z, 0, 3);
		if (!Double.isNaN(gy)) {
			Vector3f g = c.rel(new Vec3(feet.x, gy + 0.05, feet.z));
			c.draw(RenderTypes.entityTranslucentEmissive(SHOCK), (pose, vc) -> {
				for (int k = 0; k < 2; k++) {
					float q = (t * (0.04F + 0.05F * pr) + k * 0.5F) % 1.0F;
					float R = 0.6F + 2.6F * (1.0F - q);
					ring(vc, pose, g, R * 0.72F, R, argb(q * (0.25F + 0.6F * pr), haki ? 0xFF1030 : 0xFFA030), 44, t * 0.05F);
				}
			});
		}
		// juste avant l'explosion : le corps devient blanc incandescent
		float last = v.dur() - t;
		if (last < 7.0F) {
			float k = 1.0F - Math.max(0.0F, last) / 7.0F;
			if (!self) {
				c.glow(C, 1.6F + 2.4F * k, haki ? 0xFF8090 : 0xFFFFF0, 0.4F + 0.6F * k);
			}
		}
	}
}
