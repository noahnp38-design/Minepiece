package minepiece.noah.client.goro;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.ability.goro.GoroPose;
import minepiece.noah.client.gura.GuraMesh;
import minepiece.noah.client.mera.FlameMesh;
import minepiece.noah.client.moku.MokuAnim;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.PlayerModelType;
import org.joml.Vector3f;

/**
 * Sango (Goro Goro no Mi) : pendant la charge, le corps devient électricité. D'abord la main puis le bras droit (de la
 * main vers l'épaule) ; au palier du dragon, tout le corps (torse et tête, puis l'autre bras et les jambes). À la fin de
 * l'attaque, la chair revient (GoroPose.SANGO_FADE_*).
 * La partie gagnée par la foudre est cachée sur le modèle (masque MokuAnim.HIDE_*, AvatarRendererMixin) et redessinée
 * ici : la chair qui reste, avec la vraie texture du joueur, et la foudre :
 *  - une peau de pixels électriques (blanc, cyan, bleu) qui crépitent et où le courant file le long du membre ;
 *  - des éclairs qui courent à l'intérieur du membre, visibles à travers, et des arcs qui jaillissent de la surface
 *    (plus nombreux autour du poing) ;
 *  - une lueur bleue autour ;
 *  - au front de conversion, une bande blanche éblouissante et de petits éclairs qui grignotent la peau.
 * Les formes des éclairs changent plusieurs fois par seconde. Même dessin pour le bras vu à la 1re personne.
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public class GoroBodyLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	/** Part de chaque partie devenue foudre (0..1) : tête, torse, bras droit, bras gauche, jambe droite, jambe gauche. */
	public static final RenderStateDataKey<float[]> KEY = RenderStateDataKey.create(() -> "minepiece goro body");
	public static final int HEAD = 0, BODY = 1, RIGHT_ARM = 2, LEFT_ARM = 3, RIGHT_LEG = 4, LEFT_LEG = 5;

	private static final float E = 0.001F;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int FB = GuraMesh.FULL_BRIGHT;
	/** Foudre bleue du Goro (mêmes teintes que les éclairs du fruit et LogiaBodyLayer). */
	private static final int CORE = 0xF4FBFF, PLASMA = 0xBFE6FF, CYAN = 0x6CC8FF, GLOW = 0x5AB4FF, DEEP = 0x2E6BFF;

	private final AvatarRenderer renderer;

	public GoroBodyLayer(AvatarRenderer renderer) {
		super(renderer);
		this.renderer = renderer;
	}

	// ------------------------------------------------------------------ avancement (pose synchronisée)

	private static float ease(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}

	/** Part de chaque partie devenue foudre pour la pose Goro et le temps écoulé ; null si rien n'est foudre. */
	public static float[] conversion(Integer pose, Float time) {
		if (pose == null || time == null || time < 0.0F) {
			return null;
		}
		float t = time;
		float[] f = new float[6];
		switch (pose) {
			case GoroPose.ARM_FORWARD -> f[RIGHT_ARM] = ease(t / GoroPose.SANGO_ARM_TICKS);
			case GoroPose.SANGO_BODY -> {
				float n = GoroPose.SANGO_BODY_TICKS;
				// depuis l'épaule du bras : torse, puis tête, puis l'autre bras et les jambes
				f[RIGHT_ARM] = 1.0F;
				f[BODY] = ease(t / (n * 0.5F));
				f[HEAD] = ease((t - n * 0.3F) / (n * 0.4F));
				f[LEFT_ARM] = f[RIGHT_LEG] = f[LEFT_LEG] = ease((t - n * 0.4F) / (n * 0.6F));
			}
			case GoroPose.SANGO_FADE_ARM -> f[RIGHT_ARM] = 1.0F - ease(t / GoroPose.SANGO_FADE_TICKS);
			case GoroPose.SANGO_FADE_BODY -> {
				float n = GoroPose.SANGO_FADE_TICKS;
				// la chair revient d'abord aux extrémités, puis au torse et à la tête, enfin au bras de l'attaque
				f[LEFT_ARM] = f[RIGHT_LEG] = f[LEFT_LEG] = 1.0F - ease(t / (n * 0.6F));
				f[BODY] = f[HEAD] = 1.0F - ease((t - n * 0.2F) / (n * 0.6F));
				f[RIGHT_ARM] = 1.0F - ease((t - n * 0.4F) / (n * 0.6F));
			}
			default -> {
				return null;
			}
		}
		for (float v : f) {
			if (v > E) {
				return f;
			}
		}
		return null;
	}

	/** Parties à cacher sur le modèle (masque MokuAnim.HIDE_*) : celles que la foudre a gagnées (les jambes vont ensemble). */
	public static int hideMask(float[] f) {
		int m = 0;
		if (f[HEAD] > E) {
			m |= MokuAnim.HIDE_HEAD;
		}
		if (f[BODY] > E) {
			m |= MokuAnim.HIDE_BODY;
		}
		if (f[RIGHT_ARM] > E) {
			m |= MokuAnim.HIDE_RIGHT_ARM;
		}
		if (f[LEFT_ARM] > E) {
			m |= MokuAnim.HIDE_LEFT_ARM;
		}
		if (f[RIGHT_LEG] > E || f[LEFT_LEG] > E) {
			m |= MokuAnim.HIDE_LEGS;
		}
		return m;
	}

	// ------------------------------------------------------------------ parties du modèle

	/**
	 * Une partie : pavé (coin, taille, en pixels, repère de la partie : y vers le bas, avant vers -z), texture et seconde
	 * couche ; top : la foudre la gagne depuis le haut (y0), sinon depuis le bas (main du bras de l'attaque, cou pour la tête).
	 */
	record Part(float x0, float y0, float z0, float w, float h, float d, int u, int v, int u2, int v2, float grow, boolean top) {
		float x1() {
			return x0 + w;
		}

		float y1() {
			return y0 + h;
		}

		float z1() {
			return z0 + d;
		}
	}

	static Part part(int id, boolean slim) {
		float aw = slim ? 3 : 4;
		return switch (id) {
			case HEAD -> new Part(-4, -8, -4, 8, 8, 8, 0, 0, 32, 0, 0.5F, false);
			case BODY -> new Part(-4, 0, -2, 8, 12, 4, 16, 16, 16, 32, 0.25F, true);
			case RIGHT_ARM -> new Part(slim ? -2 : -3, -2, -2, aw, 12, 4, 40, 16, 40, 32, 0.25F, false);
			case LEFT_ARM -> new Part(-1, -2, -2, aw, 12, 4, 32, 48, 48, 48, 0.25F, true);
			case RIGHT_LEG -> new Part(-2, 0, -2, 4, 12, 4, 0, 16, 0, 32, 0.25F, true);
			default -> new Part(-2, 0, -2, 4, 12, 4, 16, 48, 0, 48, 0.25F, true);
		};
	}

	private ModelPart modelPart(int id) {
		PlayerModel m = this.getParentModel();
		return switch (id) {
			case HEAD -> m.head;
			case BODY -> m.body;
			case RIGHT_ARM -> m.rightArm;
			case LEFT_ARM -> m.leftArm;
			case RIGHT_LEG -> m.rightLeg;
			default -> m.leftLeg;
		};
	}

	private static boolean overlay(int id, AvatarRenderState s) {
		return switch (id) {
			case HEAD -> s.showHat;
			case BODY -> s.showJacket;
			case RIGHT_ARM -> s.showRightSleeve;
			case LEFT_ARM -> s.showLeftSleeve;
			case RIGHT_LEG -> s.showRightPants;
			default -> s.showLeftPants;
		};
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
		float[] f = state.getData(KEY);
		if (f == null || state.isInvisible) {
			return;
		}
		boolean slim = state.skin != null && state.skin.model() == PlayerModelType.SLIM;
		Identifier skin = renderer.getTextureLocation(state);
		boolean legs = f[RIGHT_LEG] > E || f[LEFT_LEG] > E;
		for (int id = 0; id < 6; id++) {
			if (f[id] <= E && !(legs && id >= RIGHT_LEG)) {
				continue;   // les jambes sont cachées ensemble : on redessine les deux
			}
			poseStack.pushPose();
			modelPart(id).translateAndRotate(poseStack);
			submitPart(poseStack, collector, light, skin, part(id, slim), f[id], overlay(id, state), state.ageInTicks, id * 7919 + 13,
					id == RIGHT_ARM);
			poseStack.popPose();
		}
	}

	/** Bras droit vu à la 1re personne (le bras est déjà placé par le jeu) : même dessin que sur le modèle. */
	public static void submitFirstPerson(PoseStack poseStack, SubmitNodeCollector collector, int light, Identifier skin, ModelPart arm,
			boolean sleeve, boolean slim, float k, float t) {
		poseStack.pushPose();
		arm.translateAndRotate(poseStack);
		submitPart(poseStack, collector, light, skin, part(RIGHT_ARM, slim), k, sleeve, t, RIGHT_ARM * 7919 + 13, true);
		poseStack.popPose();
	}

	/** Une partie (déjà dans son repère) : la chair qui reste, puis la foudre sur la part k, depuis son origine. */
	private static void submitPart(PoseStack poseStack, SubmitNodeCollector collector, int light, Identifier skin, Part p, float k,
			boolean over, float t, int seed, boolean fist) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		float cut = p.top() ? p.y0() + k * p.h() : p.y1() - k * p.h();
		float la = p.top() ? p.y0() : cut, lb = p.top() ? cut : p.y1();
		if (k < 1.0F - E) {
			float sa = p.top() ? cut : p.y0(), sb = p.top() ? p.y1() : cut;
			collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(skin), (pose, vc) -> {
				skinBox(vc, pose, p, sa, sb, 0.0F, p.u(), p.v(), light);
				if (over) {
					skinBox(vc, pose, p, sa, sb, p.grow(), p.u2(), p.v2(), light);
				}
			});
		}
		if (k <= E) {
			return;
		}
		boolean front = k < 1.0F - E;
		// la main du bras de l'attaque : arcs autour du poing dès qu'elle est foudre
		boolean hand = fist && lb >= p.y1() - E;
		// le courant file depuis l'origine de la foudre (vers la main pour le bras de l'attaque)
		float flow = p.top() ? 1.0F : -1.0F;
		collector.submitCustomGeometry(poseStack, FlameMesh.type(FlameMesh.GLOW), (pose, vc) -> {
			innerBolts(vc, pose, p, la, lb, t, seed);
			cells(vc, pose, p, la, lb, t, seed, flow);
			faceBolts(vc, pose, p, la, lb, t, seed);
			surfaceArcs(vc, pose, p, la, lb, t, seed, hand);
			if (front) {
				front(vc, pose, p, cut, t, seed);
			}
			halo(vc, pose, p, la, lb, t, seed);
		});
	}

	// ------------------------------------------------------------------ chair restante (texture du joueur)

	/** Pavé d'une partie limité à [ya, yb], mêmes coordonnées de texture que le jeu (faces haut / bas seulement aux bouts). */
	private static void skinBox(VertexConsumer vc, PoseStack.Pose pose, Part p, float ya, float yb, float g, int u0, int v0, int light) {
		float w = p.w(), h = p.h(), d = p.d();
		float x0 = p.x0() - g, x1 = p.x1() + g, z0 = p.z0() - g, z1 = p.z1() + g;
		boolean top = ya <= p.y0() + E, bottom = yb >= p.y1() - E;
		float pa = top ? ya - g : ya, pb = bottom ? yb + g : yb;
		float va = v0 + d + (ya - p.y0()), vb = v0 + d + (yb - p.y0());
		quad(vc, pose, light, -1, 0, 0, x0, pa, z0, u0 + d, va, x0, pa, z1, u0, va, x0, pb, z1, u0, vb, x0, pb, z0, u0 + d, vb);
		quad(vc, pose, light, 1, 0, 0, x1, pa, z1, u0 + 2 * d + w, va, x1, pa, z0, u0 + d + w, va, x1, pb, z0, u0 + d + w, vb, x1, pb, z1, u0 + 2 * d + w, vb);
		quad(vc, pose, light, 0, 0, -1, x1, pa, z0, u0 + d + w, va, x0, pa, z0, u0 + d, va, x0, pb, z0, u0 + d, vb, x1, pb, z0, u0 + d + w, vb);
		quad(vc, pose, light, 0, 0, 1, x1, pa, z1, u0 + 2 * d + w, va, x0, pa, z1, u0 + 2 * d + 2 * w, va, x0, pb, z1, u0 + 2 * d + 2 * w, vb, x1, pb, z1,
				u0 + 2 * d + w, vb);
		if (top) {
			quad(vc, pose, light, 0, -1, 0, x1, pa, z1, u0 + d + w, v0, x0, pa, z1, u0 + d, v0, x0, pa, z0, u0 + d, v0 + d, x1, pa, z0, u0 + d + w, v0 + d);
		}
		if (bottom) {
			quad(vc, pose, light, 0, 1, 0, x1, pb, z0, u0 + d + 2 * w, v0 + d, x0, pb, z0, u0 + d + w, v0 + d, x0, pb, z1, u0 + d + w, v0, x1, pb, z1,
					u0 + d + 2 * w, v0);
		}
	}

	private static void quad(VertexConsumer vc, PoseStack.Pose pose, int light, float nx, float ny, float nz, float ax, float ay, float az, float au,
			float av, float bx, float by, float bz, float bu, float bv, float cx, float cy, float cz, float cu, float cv, float dx, float dy, float dz,
			float du, float dv) {
		GuraMesh.v(vc, pose, ax / 16F, ay / 16F, az / 16F, WHITE, au / 64F, av / 64F, nx, ny, nz, light);
		GuraMesh.v(vc, pose, bx / 16F, by / 16F, bz / 16F, WHITE, bu / 64F, bv / 64F, nx, ny, nz, light);
		GuraMesh.v(vc, pose, cx / 16F, cy / 16F, cz / 16F, WHITE, cu / 64F, cv / 64F, nx, ny, nz, light);
		GuraMesh.v(vc, pose, dx / 16F, dy / 16F, dz / 16F, WHITE, du / 64F, dv / 64F, nx, ny, nz, light);
	}

	// ------------------------------------------------------------------ la foudre

	/** Peau de pixels électriques : chaque pixel crépite (change toutes les 2 ticks) et une onde de courant file le long du membre. */
	private static void cells(VertexConsumer vc, PoseStack.Pose pose, Part p, float la, float lb, float t, int seed, float flow) {
		float e = 0.06F;
		int frame = (int) (t / 2.0F);
		float x0 = p.x0() - e, x1 = p.x1() + e, z0 = p.z0() - e, z1 = p.z1() + e;
		int rows = Math.round(p.h());
		for (int j = 0; j < rows; j++) {
			float ya = Math.max(la, p.y0() + j), yb = Math.min(lb, p.y0() + j + 1);
			if (yb - ya < 0.02F) {
				continue;
			}
			float yy = p.y0() + j + 0.5F;
			// faces avant / arrière : une colonne par pixel de largeur
			for (int i = 0; i < Math.round(p.w()); i++) {
				float xa = p.x0() + i, xb = xa + 1;
				int c0 = cell(0, i, j, yy, t, frame, seed, flow), c1 = cell(1, i, j, yy, t, frame, seed, flow);
				flat(vc, pose, xa, ya, z0, xb, ya, z0, xb, yb, z0, xa, yb, z0, c0, 0, 0, -1);
				flat(vc, pose, xa, ya, z1, xb, ya, z1, xb, yb, z1, xa, yb, z1, c1, 0, 0, 1);
			}
			// faces de côté
			for (int i = 0; i < Math.round(p.d()); i++) {
				float za = p.z0() + i, zb = za + 1;
				int c2 = cell(2, i, j, yy, t, frame, seed, flow), c3 = cell(3, i, j, yy, t, frame, seed, flow);
				flat(vc, pose, x0, ya, za, x0, ya, zb, x0, yb, zb, x0, yb, za, c2, -1, 0, 0);
				flat(vc, pose, x1, ya, za, x1, ya, zb, x1, yb, zb, x1, yb, za, c3, 1, 0, 0);
			}
		}
		// faces des bouts (épaule, main, cou, pieds...) quand la foudre les a atteintes
		for (int end = 0; end < 2; end++) {
			float y = end == 0 ? p.y0() - e : p.y1() + e;
			if (end == 0 ? la > p.y0() + E : lb < p.y1() - E) {
				continue;
			}
			float yy = end == 0 ? p.y0() : p.y1();
			for (int i = 0; i < Math.round(p.w()); i++) {
				for (int m = 0; m < Math.round(p.d()); m++) {
					float xa = p.x0() + i, za = p.z0() + m;
					int c = cell(4 + end, i, m, yy, t, frame, seed, flow);
					flat(vc, pose, xa, y, za, xa + 1, y, za, xa + 1, y, za + 1, xa, y, za + 1, c, 0, end == 0 ? -1 : 1, 0);
				}
			}
		}
	}

	/** Couleur d'un pixel électrique. */
	private static int cell(int face, int i, int j, float yy, float t, int frame, int seed, float flow) {
		int id = seed * 31 + face * 977 + i * 131 + j * 17;
		float fixed = FlameMesh.hash(id);
		float flick = FlameMesh.hash(frame * 7919 + id);
		// onde de courant qui file le long du membre
		float wave = 0.5F + 0.5F * Mth.sin(yy * 0.85F - flow * t * 1.4F + fixed * 4.0F + i * 0.7F);
		float v = 0.6F * wave + 0.45F * flick;
		// surtout cyan lumineux, éclats blancs et veines bleues qui bougent (les éclairs blancs ressortent dessus)
		if (v > 0.9F) {
			return FlameMesh.argb(0.95F, CORE);
		}
		if (v > 0.68F) {
			return FlameMesh.argb(0.88F, PLASMA);
		}
		if (v > 0.4F) {
			return FlameMesh.argb(0.8F, CYAN);
		}
		if (v > 0.2F) {
			return FlameMesh.argb(0.74F, GLOW);
		}
		return FlameMesh.argb(0.7F, DEEP);
	}

	/**
	 * Éclairs blancs qui courent sur la peau de foudre, d'un bout à l'autre de la partie, à plat sur chaque face (un ou
	 * deux par face), avec de petites ramifications ; ils changent de forme plusieurs fois par seconde.
	 */
	private static void faceBolts(VertexConsumer vc, PoseStack.Pose pose, Part p, float la, float lb, float t, int seed) {
		float len = lb - la;
		if (len < 0.8F) {
			return;
		}
		int frame = (int) (t / 1.5F);
		for (int face = 0; face < 4; face++) {
			float width = face < 2 ? p.w() : p.d();
			int count = width >= 8 ? 2 : 1;
			Vector3f n = normal(face);
			for (int b = 0; b < count; b++) {
				int bs = frame * 1009 + face * 131 + b * 53 + seed;
				if (FlameMesh.hash(bs + 7) < 0.2F) {
					continue;   // par éclats
				}
				float flick = 0.75F + 0.25F * FlameMesh.hash(bs + 8);
				int segs = Math.max(3, Math.round(len / 1.4F));
				float s = (b + 0.2F + 0.6F * FlameMesh.hash(bs)) / count;
				Vector3f prev = facePoint(p, face, s, la, 0.16F);
				for (int i = 1; i <= segs; i++) {
					s = Mth.clamp(s + (FlameMesh.hash(bs + i * 17) - 0.5F) * 2.2F / width, 0.08F, 0.92F);
					Vector3f next = facePoint(p, face, s, Mth.lerp((float) i / segs, la, lb), 0.16F);
					flatSegment(vc, pose, prev, next, 2.6F, FlameMesh.argb(0.6F * flick, CYAN), n, false);
					flatSegment(vc, pose, prev, next, 1.0F, FlameMesh.argb(flick, CORE), n, true);
					// petite ramification
					if (FlameMesh.hash(bs + i * 29) > 0.78F) {
						float bsS = Mth.clamp(s + (FlameMesh.hash(bs + i * 31) > 0.5F ? 1.6F : -1.6F) / width, 0.04F, 0.96F);
						float by = Mth.clamp(next.y + (FlameMesh.hash(bs + i * 37) - 0.5F) * 2.0F, la, lb);
						Vector3f tip = facePoint(p, face, bsS, by, 0.16F);
						flatSegment(vc, pose, next, tip, 1.6F, FlameMesh.argb(0.45F * flick, CYAN), n, false);
						flatSegment(vc, pose, next, tip, 0.6F, FlameMesh.argb(0.9F * flick, CORE), n, true);
					}
					prev = next;
				}
			}
		}
	}

	/** Tronçon d'éclair à plat sur une face (normale n) : plein (cœur blanc net) ou à bords doux (lueur). */
	private static void flatSegment(VertexConsumer vc, PoseStack.Pose pose, Vector3f p0, Vector3f p1, float w, int c, Vector3f n, boolean solid) {
		Vector3f d = new Vector3f(p1).sub(p0);
		if (d.lengthSquared() < 1.0E-6F) {
			return;
		}
		Vector3f sd = new Vector3f(d).cross(n);
		if (sd.lengthSquared() < 1.0E-8F) {
			return;
		}
		sd.normalize().mul(w * 0.5F);
		// les bouts dépassent un peu : pas de trou aux coudes du zigzag
		Vector3f ext = new Vector3f(d).normalize().mul(w * 0.25F);
		Vector3f a0 = new Vector3f(p0).sub(ext), a1 = new Vector3f(p1).add(ext);
		soft(vc, pose, a0.x - sd.x, a0.y - sd.y, a0.z - sd.z, a1.x - sd.x, a1.y - sd.y, a1.z - sd.z, a1.x + sd.x, a1.y + sd.y, a1.z + sd.z,
				a0.x + sd.x, a0.y + sd.y, a0.z + sd.z, c, c, solid ? 0.5F : 0.12F, solid ? 0.5F : 0.88F, 0.5F, 0.5F, n.x, n.y, n.z);
	}

	/** Éclairs qui courent à l'intérieur du membre, d'un bout à l'autre de la partie devenue foudre (on les voit à travers). */
	private static void innerBolts(VertexConsumer vc, PoseStack.Pose pose, Part p, float la, float lb, float t, int seed) {
		float len = lb - la;
		if (len < 0.6F) {
			return;
		}
		int frame = (int) (t / 1.5F);
		float flick = 0.75F + 0.25F * FlameMesh.hash(frame * 97 + seed);
		int count = p.w() >= 8 ? 4 : 3;
		float m = 0.35F;
		Vector3f lo = new Vector3f(p.x0() + m, la, p.z0() + m), hi = new Vector3f(p.x1() - m, lb, p.z1() - m);
		for (int b = 0; b < count; b++) {
			int bs = frame * 389 + b * 71 + seed;
			Vector3f a = new Vector3f(Mth.lerp(FlameMesh.hash(bs), lo.x, hi.x), la, Mth.lerp(FlameMesh.hash(bs + 1), lo.z, hi.z));
			Vector3f z = new Vector3f(Mth.lerp(FlameMesh.hash(bs + 2), lo.x, hi.x), lb, Mth.lerp(FlameMesh.hash(bs + 3), lo.z, hi.z));
			int segs = Math.max(3, Math.round(len / 1.6F));
			zigzag(vc, pose, a, z, segs, 1.1F, 0.3F, bs, lo, hi, flick, true);
		}
	}

	/** Arcs qui jaillissent de la surface (plus nombreux et plus longs autour du poing), visibles par éclats. */
	private static void surfaceArcs(VertexConsumer vc, PoseStack.Pose pose, Part p, float la, float lb, float t, int seed, boolean hand) {
		int frame = (int) (t / 1.5F);
		float len = lb - la;
		int count = Math.max(1, Math.round(len / 4.0F)) + (p.w() >= 8 ? 1 : 0);
		for (int b = 0; b < count; b++) {
			int bs = frame * 733 + b * 197 + seed + 11;
			if (FlameMesh.hash(bs + 9) < 0.35F) {
				continue;   // l'arc n'apparaît que par éclats
			}
			int face = (int) (FlameMesh.hash(bs) * 4) & 3;
			float s = 0.15F + 0.7F * FlameMesh.hash(bs + 1);
			float y = Mth.lerp(FlameMesh.hash(bs + 2), la, lb);
			Vector3f n = normal(face);
			Vector3f start = facePoint(p, face, s, y, 0.1F);
			Vector3f tan = face < 2 ? new Vector3f(1, 0, 0) : new Vector3f(0, 0, 1);
			Vector3f dir = new Vector3f(n).add(new Vector3f(tan).mul(FlameMesh.hash(bs + 3) * 1.4F - 0.7F))
					.add(0, FlameMesh.hash(bs + 4) * 1.2F - 0.6F, 0).normalize();
			float l = 1.5F + 3.0F * FlameMesh.hash(bs + 5);
			zigzag(vc, pose, start, new Vector3f(dir).mul(l).add(start), 4, 0.9F, 0.24F, bs, null, null, 1.0F, false);
		}
		if (hand) {
			// poing de foudre : arcs qui partent du poing vers l'avant et autour
			Vector3f fist = new Vector3f(p.x0() + p.w() * 0.5F, p.y1(), p.z0() + p.d() * 0.5F);
			for (int b = 0; b < 4; b++) {
				int bs = frame * 1013 + b * 277 + seed + 5;
				if (FlameMesh.hash(bs + 9) < 0.25F) {
					continue;
				}
				float a = (b + FlameMesh.hash(bs)) / 4.0F * Mth.TWO_PI;
				Vector3f dir = new Vector3f(Mth.cos(a) * 0.9F, 0.6F + FlameMesh.hash(bs + 1) * 0.6F, Mth.sin(a) * 0.9F).normalize();
				Vector3f start = new Vector3f(fist).add(Mth.cos(a) * p.w() * 0.35F, -0.3F, Mth.sin(a) * p.d() * 0.35F);
				float l = 2.5F + 4.0F * FlameMesh.hash(bs + 2);
				zigzag(vc, pose, start, new Vector3f(dir).mul(l).add(start), 5, 1.0F, 0.3F, bs, null, null, 1.0F, false);
			}
		}
	}

	/** Front de conversion : bande blanche éblouissante autour du membre, petits éclairs qui grignotent la peau. */
	private static void front(VertexConsumer vc, PoseStack.Pose pose, Part p, float cut, float t, int seed) {
		int frame = (int) (t / 1.5F);
		float flick = 0.8F + 0.2F * FlameMesh.hash(frame * 53 + seed);
		float skinDir = p.top() ? 1.0F : -1.0F;   // la peau est de ce côté du front
		float ya = Mth.clamp(cut - 0.45F, p.y0(), p.y1()), yb = Mth.clamp(cut + 0.45F, p.y0(), p.y1());
		ring(vc, pose, p, ya, yb, 0.12F, FlameMesh.argb(0.95F * flick, CORE), FlameMesh.argb(0.95F * flick, CORE), 0.5F, 0.5F);
		float ga = Mth.clamp(cut - 1.4F, p.y0() - 0.5F, p.y1() + 0.5F), gb = Mth.clamp(cut + 1.4F, p.y0() - 0.5F, p.y1() + 0.5F);
		ring(vc, pose, p, ga, gb, 0.45F, FlameMesh.argb(0.5F * flick, GLOW), FlameMesh.argb(0.5F * flick, GLOW), 0.0F, 1.0F);
		for (int b = 0; b < 5; b++) {
			int bs = frame * 211 + b * 89 + seed + 3;
			int face = (int) (FlameMesh.hash(bs) * 4) & 3;
			float s = 0.1F + 0.8F * FlameMesh.hash(bs + 1);
			float l = 1.0F + 2.2F * FlameMesh.hash(bs + 2);
			Vector3f start = facePoint(p, face, s, cut, 0.14F);
			float yEnd = Mth.clamp(cut + skinDir * l, p.y0(), p.y1());
			Vector3f end = facePoint(p, face, Mth.clamp(s + (FlameMesh.hash(bs + 3) - 0.5F) * 0.5F, 0.02F, 0.98F), yEnd, 0.14F);
			if (start.distance(end) > 0.3F) {
				zigzag(vc, pose, start, end, 3, 0.6F, 0.2F, bs, null, null, flick, false);
			}
		}
	}

	/** Lueur bleue autour de la partie devenue foudre (deux coques douces). */
	private static void halo(VertexConsumer vc, PoseStack.Pose pose, Part p, float la, float lb, float t, int seed) {
		float pulse = 0.85F + 0.15F * Mth.sin(t * 1.7F + seed);
		ring(vc, pose, p, la - 0.6F, lb + 0.6F, 0.9F, FlameMesh.argb(0.5F * pulse, CYAN), FlameMesh.argb(0.5F * pulse, CYAN), 0.0F, 1.0F);
		ring(vc, pose, p, la - 1.4F, lb + 1.4F, 2.0F, FlameMesh.argb(0.26F * pulse, GLOW), FlameMesh.argb(0.26F * pulse, GLOW), 0.0F, 1.0F);
	}

	/**
	 * Anneau autour des 4 faces de côté de la partie entre ya et yb, gonflé de g ; coordonnées de texture de u0 à u1 en
	 * travers (0,5..0,5 = cœur de la lueur, plein ; 0..1 = bords doux).
	 */
	private static void ring(VertexConsumer vc, PoseStack.Pose pose, Part p, float ya, float yb, float g, int c0, int c1, float u0, float u1) {
		float x0 = p.x0() - g, x1 = p.x1() + g, z0 = p.z0() - g, z1 = p.z1() + g;
		soft(vc, pose, x0, ya, z0, x1, ya, z0, x1, yb, z0, x0, yb, z0, c0, c1, u0, u1, u0, u1, 0, 0, -1);
		soft(vc, pose, x0, ya, z1, x1, ya, z1, x1, yb, z1, x0, yb, z1, c0, c1, u0, u1, u0, u1, 0, 0, 1);
		soft(vc, pose, x0, ya, z0, x0, ya, z1, x0, yb, z1, x0, yb, z0, c0, c1, u0, u1, u0, u1, -1, 0, 0);
		soft(vc, pose, x1, ya, z0, x1, ya, z1, x1, yb, z1, x1, yb, z0, c0, c1, u0, u1, u0, u1, 1, 0, 0);
	}

	private static Vector3f normal(int face) {
		return switch (face) {
			case 0 -> new Vector3f(0, 0, -1);
			case 1 -> new Vector3f(0, 0, 1);
			case 2 -> new Vector3f(-1, 0, 0);
			default -> new Vector3f(1, 0, 0);
		};
	}

	/** Point sur une face de côté (s : 0..1 en travers de la face), décollé de off. */
	private static Vector3f facePoint(Part p, int face, float s, float y, float off) {
		return switch (face) {
			case 0 -> new Vector3f(Mth.lerp(s, p.x0(), p.x1()), y, p.z0() - off);
			case 1 -> new Vector3f(Mth.lerp(s, p.x0(), p.x1()), y, p.z1() + off);
			case 2 -> new Vector3f(p.x0() - off, y, Mth.lerp(s, p.z0(), p.z1()));
			default -> new Vector3f(p.x1() + off, y, Mth.lerp(s, p.z0(), p.z1()));
		};
	}

	// ------------------------------------------------------------------ outils de dessin (pixels -> blocs)

	/**
	 * Éclair en zigzag de a à b (segs tronçons qui dévient au hasard, jitter en part de la longueur d'un tronçon) : halo
	 * bleu large puis cœur blanc fin ; lo / hi : boîte où rester (intérieur du membre), ou null. Une branche part parfois.
	 */
	private static void zigzag(VertexConsumer vc, PoseStack.Pose pose, Vector3f a, Vector3f b, int segs, float jitter, float width, int seed,
			Vector3f lo, Vector3f hi, float flick, boolean branch) {
		Vector3f d = new Vector3f(b).sub(a);
		float len = d.length();
		if (len < 1.0E-3F) {
			return;
		}
		d.div(len);
		Vector3f ax = new Vector3f(), bx = new Vector3f();
		GuraMesh.basis(d, ax, bx);
		float step = len / segs;
		Vector3f[] pts = new Vector3f[segs + 1];
		pts[0] = new Vector3f(a);
		pts[segs] = new Vector3f(b);
		for (int i = 1; i < segs; i++) {
			float j1 = FlameMesh.hash(seed + i * 17) * 2 - 1, j2 = FlameMesh.hash(seed + i * 23 + 5) * 2 - 1;
			pts[i] = new Vector3f(d).mul(step * i).add(a).add(new Vector3f(ax).mul(j1 * step * jitter)).add(new Vector3f(bx).mul(j2 * step * jitter));
			if (lo != null) {
				pts[i].x = Mth.clamp(pts[i].x, lo.x, hi.x);
				pts[i].z = Mth.clamp(pts[i].z, lo.z, hi.z);
			}
		}
		for (int pass = 0; pass < 2; pass++) {
			float w = pass == 0 ? width * 2.8F : width * 0.8F;
			for (int i = 0; i < segs; i++) {
				float k0 = 1.0F - 0.5F * i / segs, k1 = 1.0F - 0.5F * (i + 1) / segs;
				int c0 = pass == 0 ? FlameMesh.argb(0.5F * flick * k0, GLOW) : FlameMesh.argb(flick * k0, CORE);
				int c1 = pass == 0 ? FlameMesh.argb(0.5F * flick * k1, GLOW) : FlameMesh.argb(flick * k1, CORE);
				segment(vc, pose, pts[i], pts[i + 1], w * k0, w * k1, c0, c1);
			}
		}
		if (branch && segs > 3 && FlameMesh.hash(seed + 999) > 0.45F) {
			int at = 1 + (int) (FlameMesh.hash(seed + 77) * (segs - 2));
			float side = FlameMesh.hash(seed + 78) > 0.5F ? 1 : -1;
			Vector3f bd = new Vector3f(d).add(new Vector3f(ax).mul(side * 1.1F)).normalize();
			Vector3f end = new Vector3f(bd).mul(len * 0.3F).add(pts[at]);
			if (lo != null) {
				end.x = Mth.clamp(end.x, lo.x, hi.x);
				end.z = Mth.clamp(end.z, lo.z, hi.z);
			}
			segment(vc, pose, pts[at], end, width * 1.6F, width * 0.8F, FlameMesh.argb(0.4F * flick, GLOW), FlameMesh.argb(0.15F * flick, GLOW));
			segment(vc, pose, pts[at], end, width * 0.55F, width * 0.3F, FlameMesh.argb(0.9F * flick, CORE), FlameMesh.argb(0.4F * flick, CORE));
		}
	}

	/** Un tronçon : croix de deux rubans (visible sous tous les angles), bords doux. */
	private static void segment(VertexConsumer vc, PoseStack.Pose pose, Vector3f p0, Vector3f p1, float w0, float w1, int c0, int c1) {
		Vector3f d = new Vector3f(p1).sub(p0);
		if (d.lengthSquared() < 1.0E-6F) {
			return;
		}
		Vector3f a = new Vector3f(), b = new Vector3f();
		GuraMesh.basis(d, a, b);
		for (Vector3f sd : new Vector3f[] {a, b}) {
			float hx0 = sd.x * w0 * 0.5F, hy0 = sd.y * w0 * 0.5F, hz0 = sd.z * w0 * 0.5F;
			float hx1 = sd.x * w1 * 0.5F, hy1 = sd.y * w1 * 0.5F, hz1 = sd.z * w1 * 0.5F;
			soft(vc, pose, p0.x - hx0, p0.y - hy0, p0.z - hz0, p1.x - hx1, p1.y - hy1, p1.z - hz1, p1.x + hx1, p1.y + hy1, p1.z + hz1,
					p0.x + hx0, p0.y + hy0, p0.z + hz0, c0, c1, 0.12F, 0.88F, 0.5F, 0.5F, 0, -1, 0);
		}
	}

	/** Quadrilatère plein (cœur de la lueur), une couleur, vu des deux côtés. */
	private static void flat(VertexConsumer vc, PoseStack.Pose pose, float ax, float ay, float az, float bx, float by, float bz, float cx, float cy,
			float cz, float dx, float dy, float dz, int c, float nx, float ny, float nz) {
		soft(vc, pose, ax, ay, az, bx, by, bz, cx, cy, cz, dx, dy, dz, c, c, 0.5F, 0.5F, 0.5F, 0.5F, nx, ny, nz);
	}

	/**
	 * Quadrilatère a-b-c-d vu des deux côtés ; couleur c0 sur a et d, c1 sur b et c ; coordonnées de texture de la lueur :
	 * u de u0 (a, b) à u1 (c, d), v de v0 (a, d) à v1 (b, c) ; 0,5 = cœur plein, 0 / 1 = bord transparent.
	 */
	private static void soft(VertexConsumer vc, PoseStack.Pose pose, float ax, float ay, float az, float bx, float by, float bz, float cx, float cy,
			float cz, float dx, float dy, float dz, int c0, int c1, float u0, float u1, float v0, float v1, float nx, float ny, float nz) {
		vert(vc, pose, ax, ay, az, c0, u0, v0, nx, ny, nz);
		vert(vc, pose, bx, by, bz, c1, u0, v1, nx, ny, nz);
		vert(vc, pose, cx, cy, cz, c1, u1, v1, nx, ny, nz);
		vert(vc, pose, dx, dy, dz, c0, u1, v0, nx, ny, nz);
		vert(vc, pose, dx, dy, dz, c0, u1, v0, -nx, -ny, -nz);
		vert(vc, pose, cx, cy, cz, c1, u1, v1, -nx, -ny, -nz);
		vert(vc, pose, bx, by, bz, c1, u0, v1, -nx, -ny, -nz);
		vert(vc, pose, ax, ay, az, c0, u0, v0, -nx, -ny, -nz);
	}

	/** Sommet pleinement éclairé (pixels), écrit dans le repère de la partie. */
	private static void vert(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z, int color, float u, float v, float nx, float ny,
			float nz) {
		// normale fixe : la lumière ne dépend pas de l'orientation (la foudre reste éclatante)
		GuraMesh.v(vc, pose, x / 16F, y / 16F, z / 16F, color, u, v, 0, -1, 0, FB);
	}
}
