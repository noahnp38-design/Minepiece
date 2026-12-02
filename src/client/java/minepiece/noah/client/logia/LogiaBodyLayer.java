package minepiece.noah.client.logia;

import java.util.Arrays;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.ability.LogiaBody;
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
 * Le corps élémentaire des Logia Mera Mera no Mi et Goro Goro no Mi, même principe que le trou du Mochi (MochiLayer) et la
 * brisure du Hie (HieLayer) : là où un coup traverse le corps — tête, torse, bras ou jambe —, la partie touchée s'ouvre ;
 * la peau du joueur (seconde couche comprise) reste autour, et l'ouverture EST l'élément :
 *  - Mera (Ace) : le bord rougeoie comme une braise, la paroi est du feu qui monte, des langues de flamme jaillissent
 *    du bord vers le haut et une gerbe de feu sort de l'autre côté, dans le sens du coup ; puis le feu se referme ;
 *  - Goro (Enel) : l'ouverture est un plasma bleu-blanc qui grésille, des éclairs zigzaguent sur la peau autour du trou
 *    et des arcs jaillissent de l'autre côté ; ils changent de forme plusieurs fois par seconde ;
 *  - Moku (Smoker) : le trou a un bord de nuage, la peau s'y défait en fumée blanche et grise, des volutes tournent dedans,
 *    des bouffées sortent dans le sens du coup, se dissipent puis reviennent (SmokeBody).
 * Pendant ce temps la partie est cachée sur le modèle (AvatarRendererMixin) et redessinée ici à l'identique, avec la
 * vraie texture du joueur et les mêmes coordonnées de texture que le jeu ; elle suit exactement la partie animée.
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public class LogiaBodyLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	/** Ouvertures en cours : pour chacune partie, x, y (centre sur la face avant), rayon actuel, âge, sens, élément. */
	public static final RenderStateDataKey<float[]> OPEN = RenderStateDataKey.create(() -> "minepiece logia body");
	private static final int STRIDE = 7;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int SEG = 32;
	private static final int FB = GuraMesh.FULL_BRIGHT;

	private final AvatarRenderer renderer;

	public LogiaBodyLayer(AvatarRenderer renderer) {
		super(renderer);
		this.renderer = renderer;
	}

	/** Ouverture (0..1) à l'âge t pour cet élément (la fumée a son propre rythme : SmokeBody.openness). */
	public static float openness(float t, int element) {
		return element == LogiaBody.SMOKE ? SmokeBody.openness(t) : openness(t);
	}

	/** Ouverture (0..1) à l'âge t : s'ouvre en 2 ticks, reste ouverte, se reforme sur les 6 derniers. */
	public static float openness(float t) {
		if (t < 0 || t >= LogiaBody.TICKS) {
			return 0;
		}
		float k = Math.min(1.0F, t / 2.0F);
		float open = 1.0F - (1.0F - k) * (1.0F - k);
		float c = Mth.clamp((t - (LogiaBody.TICKS - 6)) / 6.0F, 0.0F, 1.0F);
		return Math.min(open, 1.0F - c * c * (3.0F - 2.0F * c));
	}

	/** Ouvertures encore en cours (codées par LogiaBody.pack) ; null s'il n'y en a aucune. */
	public static float[] active(List<Long> list, long gameTime, float partial) {
		if (list == null || list.isEmpty()) {
			return null;
		}
		float[] out = new float[list.size() * STRIDE];
		int n = 0;
		long now = LogiaBody.time(gameTime);
		for (long h : list) {
			float age = (float) (now - LogiaBody.time(h)) + partial;
			int part = LogiaBody.part(h);
			int element = LogiaBody.element(h);
			if (age < 0 || age >= LogiaBody.ticks(element) || part > LogiaBody.PART_LEFT_LEG) {
				continue;
			}
			out[n++] = part;
			out[n++] = LogiaBody.x(h);
			out[n++] = LogiaBody.y(h);
			out[n++] = LogiaBody.r(h) * openness(age, element);
			out[n++] = age;
			out[n++] = LogiaBody.back(h) ? 1 : 0;
			out[n++] = element;
		}
		return n == 0 ? null : Arrays.copyOf(out, n);
	}

	/**
	 * Sans les ouvertures des parties déjà cachées par une autre animation (masque MokuAnim.HIDE_* : bras du White Blow
	 * changé en fumée, jambes du White Launcher...) : elles ne sont pas redessinées par-dessus.
	 */
	public static float[] without(float[] hs, int hidden) {
		if (hs == null || hidden == 0) {
			return hs;
		}
		float[] out = new float[hs.length];
		int n = 0;
		for (int i = 0; i + STRIDE - 1 < hs.length; i += STRIDE) {
			if ((hideMask(Arrays.copyOfRange(hs, i, i + STRIDE)) & hidden) == 0) {
				System.arraycopy(hs, i, out, n, STRIDE);
				n += STRIDE;
			}
		}
		return n == 0 ? null : Arrays.copyOf(out, n);
	}

	/** Parties du modèle à cacher (masque MokuAnim.HIDE_*) : celles qui sont ouvertes (les deux jambes vont ensemble). */
	public static int hideMask(float[] hs) {
		int mask = 0;
		for (int i = 0; hs != null && i + STRIDE - 1 < hs.length; i += STRIDE) {
			mask |= switch ((int) hs[i]) {
				case LogiaBody.PART_HEAD -> MokuAnim.HIDE_HEAD;
				case LogiaBody.PART_BODY -> MokuAnim.HIDE_BODY;
				case LogiaBody.PART_RIGHT_ARM -> MokuAnim.HIDE_RIGHT_ARM;
				case LogiaBody.PART_LEFT_ARM -> MokuAnim.HIDE_LEFT_ARM;
				default -> MokuAnim.HIDE_LEGS;
			};
		}
		return mask;
	}

	/** Une partie du modèle : pavé (coin, taille, pixels, repère de la partie : y vers le bas, avant vers -z), texture. */
	record Part(float x0, float y0, float z0, float w, float h, float d, int u, int v, int u2, int v2, float grow) {
		float cx() {
			return x0 + w * 0.5F;
		}

		float cy() {
			return y0 + h * 0.5F;
		}
	}

	private static Part part(int id, boolean slim) {
		float aw = slim ? 3 : 4;
		return switch (id) {
			case LogiaBody.PART_HEAD -> new Part(-4, -8, -4, 8, 8, 8, 0, 0, 32, 0, 0.5F);
			case LogiaBody.PART_BODY -> new Part(-4, 0, -2, 8, 12, 4, 16, 16, 16, 32, 0.25F);
			case LogiaBody.PART_RIGHT_ARM -> new Part(slim ? -2 : -3, -2, -2, aw, 12, 4, 40, 16, 40, 32, 0.25F);
			case LogiaBody.PART_LEFT_ARM -> new Part(-1, -2, -2, aw, 12, 4, 32, 48, 48, 48, 0.25F);
			case LogiaBody.PART_RIGHT_LEG -> new Part(-2, 0, -2, 4, 12, 4, 0, 16, 0, 32, 0.25F);
			default -> new Part(-2, 0, -2, 4, 12, 4, 16, 48, 0, 48, 0.25F);
		};
	}

	private ModelPart modelPart(int id) {
		PlayerModel m = this.getParentModel();
		return switch (id) {
			case LogiaBody.PART_HEAD -> m.head;
			case LogiaBody.PART_BODY -> m.body;
			case LogiaBody.PART_RIGHT_ARM -> m.rightArm;
			case LogiaBody.PART_LEFT_ARM -> m.leftArm;
			case LogiaBody.PART_RIGHT_LEG -> m.rightLeg;
			default -> m.leftLeg;
		};
	}

	private static boolean overlay(int id, AvatarRenderState s) {
		return switch (id) {
			case LogiaBody.PART_HEAD -> s.showHat;
			case LogiaBody.PART_BODY -> s.showJacket;
			case LogiaBody.PART_RIGHT_ARM -> s.showRightSleeve;
			case LogiaBody.PART_LEFT_ARM -> s.showLeftSleeve;
			case LogiaBody.PART_RIGHT_LEG -> s.showRightPants;
			default -> s.showLeftPants;
		};
	}

	/** Une ouverture dans le repère de sa partie. */
	record Hole(float x, float y, float r, float maxR, float t, boolean back, int element, int seed) {}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
		float[] hs = state.getData(OPEN);
		if (hs == null || state.isInvisible) {
			return;
		}
		boolean slim = state.skin != null && state.skin.model() == PlayerModelType.SLIM;
		Identifier skin = renderer.getTextureLocation(state);
		boolean[] draw = new boolean[6];
		for (int i = 0; i + STRIDE - 1 < hs.length; i += STRIDE) {
			draw[(int) hs[i]] = true;
		}
		if (draw[LogiaBody.PART_RIGHT_LEG] || draw[LogiaBody.PART_LEFT_LEG]) {
			draw[LogiaBody.PART_RIGHT_LEG] = draw[LogiaBody.PART_LEFT_LEG] = true;   // cachées ensemble sur le modèle
		}
		for (int id = 0; id < 6; id++) {
			if (!draw[id]) {
				continue;
			}
			Part p = part(id, slim);
			Hole[] holes = new Hole[hs.length / STRIDE];
			int n = 0;
			for (int i = 0; i + STRIDE - 1 < hs.length; i += STRIDE) {
				if ((int) hs[i] != id) {
					continue;
				}
				float dx = Mth.clamp(hs[i + 1], -(p.w() * 0.5F - 0.95F), p.w() * 0.5F - 0.95F);
				float r = Math.min(hs[i + 3], Math.min(p.w() * 0.5F - Math.abs(dx) - 0.45F, p.h() * 0.5F - Math.abs(hs[i + 2]) - 0.45F));
				int seed = Math.round(hs[i + 1] * 37 + hs[i + 2] * 91) + id * 313;
				// fumée : trou plus petit (son bord en nuage déborde, et la fumée tout autour le fait paraître plus grand)
				float k = (int) hs[i + 6] == LogiaBody.SMOKE ? SmokeBody.HOLE_SCALE : 1.0F;
				holes[n++] = new Hole(p.cx() + dx, p.cy() + hs[i + 2], Math.max(0.0F, r) * k, LogiaBody.maxR(id) * k, hs[i + 4], hs[i + 5] > 0.5F,
						(int) hs[i + 6], seed);
			}
			Hole[] hl = Arrays.copyOf(holes, n);
			boolean over = overlay(id, state);
			poseStack.pushPose();
			modelPart(id).translateAndRotate(poseStack);
			// la partie avec sa peau et sa seconde couche, ouverte là où le coup passe
			collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(skin), (pose, vc) -> {
				box(vc, pose, p, hl, 0.0F, p.u(), p.v(), light);
				if (over) {
					box(vc, pose, p, hl, p.grow(), p.u2(), p.v2(), light);
				}
			});
			// Moku : l'ouverture est de la fumée blanche et grise (SmokeBody)
			SmokeBody.submit(poseStack, collector, p, hl, light);
			boolean glow = false;
			for (Hole h : hl) {
				glow |= h.element() != LogiaBody.SMOKE;
			}
			if (glow) {
				// lueur et paroi de l'élément (texture de lueur blanche teintée)
				collector.submitCustomGeometry(poseStack, FlameMesh.type(FlameMesh.GLOW), (pose, vc) -> {
					for (Hole h : hl) {
						if (h.element() == LogiaBody.FIRE) {
							fireGlow(vc, pose, p, h);
						} else if (h.element() == LogiaBody.LIGHTNING) {
							lightning(vc, pose, p, h);
						}
					}
				});
				boolean fire = false;
				for (Hole h : hl) {
					fire |= h.element() == LogiaBody.FIRE;
				}
				if (fire) {
					// paroi de feu qui monte
					collector.submitCustomGeometry(poseStack, FlameMesh.type(FlameMesh.SURFACE), (pose, vc) -> {
						for (Hole h : hl) {
							if (h.element() == LogiaBody.FIRE && h.r() > 0.05F) {
								fireWall(vc, pose, p, h);
							}
						}
					});
					// langues de flamme
					collector.submitCustomGeometry(poseStack, FlameMesh.type(FlameMesh.FLAME), (pose, vc) -> {
						for (Hole h : hl) {
							if (h.element() == LogiaBody.FIRE) {
								fireTongues(vc, pose, p, h);
							}
						}
					});
				}
			}
			poseStack.popPose();
		}
	}

	// ------------------------------------------------------------------ partie avec la texture du joueur

	/** Pavé d'une partie, mêmes coordonnées de texture que le jeu ; faces avant et arrière percées par les ouvertures. */
	private static void box(VertexConsumer vc, PoseStack.Pose pose, Part p, Hole[] holes, float g, int u0, int v0, int light) {
		float x0 = p.x0() - g, x1 = p.x0() + p.w() + g, y0 = p.y0() - g, y1 = p.y0() + p.h() + g, z0 = p.z0() - g, z1 = p.z0() + p.d() + g;
		float w = p.w(), h = p.h(), d = p.d();
		float cut = g > 0 ? 0.25F : 0.0F;
		quad(vc, pose, light, -1, 0, 0,
				x0, y0, z0, u0 + d, v0 + d, x0, y0, z1, u0, v0 + d, x0, y1, z1, u0, v0 + d + h, x0, y1, z0, u0 + d, v0 + d + h);
		quad(vc, pose, light, 1, 0, 0,
				x1, y0, z1, u0 + 2 * d + w, v0 + d, x1, y0, z0, u0 + d + w, v0 + d, x1, y1, z0, u0 + d + w, v0 + d + h, x1, y1, z1, u0 + 2 * d + w, v0 + d + h);
		quad(vc, pose, light, 0, -1, 0,
				x1, y0, z1, u0 + d + w, v0, x0, y0, z1, u0 + d, v0, x0, y0, z0, u0 + d, v0 + d, x1, y0, z0, u0 + d + w, v0 + d);
		quad(vc, pose, light, 0, 1, 0,
				x1, y1, z0, u0 + d + 2 * w, v0 + d, x0, y1, z0, u0 + d + w, v0 + d, x0, y1, z1, u0 + d + w, v0, x1, y1, z1, u0 + d + 2 * w, v0);
		int gx = Math.max(4, Math.round(w * 4)), gy = Math.max(4, Math.round(h * 4));
		for (int face = 0; face < 2; face++) {
			float z = face == 0 ? z0 : z1;
			float nz = face == 0 ? -1 : 1;
			for (int j = 0; j < gy; j++) {
				float ya = y0 + (y1 - y0) * j / gy, yb = y0 + (y1 - y0) * (j + 1) / gy, yc = (ya + yb) * 0.5F;
				int start = -1;
				for (int i = 0; i <= gx; i++) {
					boolean keep = false;
					if (i < gx) {
						float xc = x0 + (x1 - x0) * (i + 0.5F) / gx;
						keep = !inHole(holes, xc, yc, cut);
					}
					if (keep && start < 0) {
						start = i;
					} else if (!keep && start >= 0) {
						float xa = x0 + (x1 - x0) * start / gx, xb = x0 + (x1 - x0) * i / gx;
						float ka = (xa - x0) / (x1 - x0), kb = (xb - x0) / (x1 - x0);
						float ua = face == 0 ? u0 + d + w * ka : u0 + 2 * d + 2 * w - w * ka;
						float ub = face == 0 ? u0 + d + w * kb : u0 + 2 * d + 2 * w - w * kb;
						float va = v0 + d + h * (ya - y0) / (y1 - y0), vb = v0 + d + h * (yb - y0) / (y1 - y0);
						quad(vc, pose, light, 0, 0, nz, xb, ya, z, ub, va, xa, ya, z, ua, va, xa, yb, z, ua, vb, xb, yb, z, ub, vb);
						start = -1;
					}
				}
			}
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

	private static boolean inHole(Hole[] holes, float x, float y, float extra) {
		for (Hole h : holes) {
			if (h.r() <= 0.05F) {
				continue;
			}
			float dx = x - h.x(), dy = y - h.y(), rr = h.r() + extra;
			if (h.element() == LogiaBody.SMOKE) {
				// trou de fumée : bord en forme de nuage, mêmes lobes que la fumée dessinée autour (SmokeBody)
				rr = h.r() * SmokeBody.lobe((float) Mth.atan2(dy, dx), h.seed(), h.t()) + extra;
			}
			if (dx * dx + dy * dy < rr * rr) {
				return true;
			}
		}
		return false;
	}

	// ------------------------------------------------------------------ outils de dessin (pixels -> blocs)

	/** Sommet pleinement éclairé (pixels), écrit dans le repère de la partie. */
	private static void vert(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z, int color, float u, float v, float nx, float ny,
			float nz) {
		// normale vers le haut de la partie : la lumière ne dépend pas de l'orientation (feu et éclairs restent éclatants)
		GuraMesh.v(vc, pose, x / 16F, y / 16F, z / 16F, color, u, v, 0, -1, 0, FB);
	}

	/** Quadrilatère vu des deux côtés (couleurs par sommet, coordonnées de texture fixes au cœur de la lueur). */
	private static void flat(VertexConsumer vc, PoseStack.Pose pose, float[] a, float[] b, float[] c, float[] d, int ca, int cb, int cc, int cd,
			float nx, float ny, float nz) {
		vert(vc, pose, a[0], a[1], a[2], ca, 0.5F, 0.5F, nx, ny, nz);
		vert(vc, pose, b[0], b[1], b[2], cb, 0.5F, 0.5F, nx, ny, nz);
		vert(vc, pose, c[0], c[1], c[2], cc, 0.5F, 0.5F, nx, ny, nz);
		vert(vc, pose, d[0], d[1], d[2], cd, 0.5F, 0.5F, nx, ny, nz);
		vert(vc, pose, d[0], d[1], d[2], cd, 0.5F, 0.5F, -nx, -ny, -nz);
		vert(vc, pose, c[0], c[1], c[2], cc, 0.5F, 0.5F, -nx, -ny, -nz);
		vert(vc, pose, b[0], b[1], b[2], cb, 0.5F, 0.5F, -nx, -ny, -nz);
		vert(vc, pose, a[0], a[1], a[2], ca, 0.5F, 0.5F, -nx, -ny, -nz);
	}

	/** Couronne plane sur une face (z) autour de (hx, hy), de r0 à r1, couleur c0 au bord intérieur, c1 à l'extérieur. */
	private static void annulus(VertexConsumer vc, PoseStack.Pose pose, Part p, float hx, float hy, float z, float out, float r0, float r1, int c0,
			int c1, float wobble, float t, int seed) {
		float g = p.grow() + 0.05F;
		float fx0 = p.x0() - g, fx1 = p.x0() + p.w() + g, fy0 = p.y0() - g, fy1 = p.y0() + p.h() + g;
		for (int i = 0; i < SEG; i++) {
			float a0 = (float) i / SEG * Mth.TWO_PI, a1 = (float) (i + 1) / SEG * Mth.TWO_PI;
			float o0 = Math.min(r1 * (1 + wobble * Mth.sin(5 * a0 + seed + t * 0.6F)), edge(hx, hy, a0, fx0, fx1, fy0, fy1));
			float o1 = Math.min(r1 * (1 + wobble * Mth.sin(5 * a1 + seed + t * 0.6F)), edge(hx, hy, a1, fx0, fx1, fy0, fy1));
			o0 = Math.max(o0, r0);
			o1 = Math.max(o1, r0);
			flat(vc, pose,
					new float[] {hx + Mth.cos(a0) * r0, hy + Mth.sin(a0) * r0, z}, new float[] {hx + Mth.cos(a0) * o0, hy + Mth.sin(a0) * o0, z},
					new float[] {hx + Mth.cos(a1) * o1, hy + Mth.sin(a1) * o1, z}, new float[] {hx + Mth.cos(a1) * r0, hy + Mth.sin(a1) * r0, z},
					c0, c1, c1, c0, 0, 0, out);
		}
	}

	/** Disque plan (cœur de l'ouverture). */
	private static void disc(VertexConsumer vc, PoseStack.Pose pose, float hx, float hy, float z, float r, int cIn, int cOut) {
		for (int i = 0; i < SEG; i++) {
			float a0 = (float) i / SEG * Mth.TWO_PI, a1 = (float) (i + 1) / SEG * Mth.TWO_PI;
			float[] c = {hx, hy, z};
			flat(vc, pose, c, new float[] {hx + Mth.cos(a0) * r, hy + Mth.sin(a0) * r, z}, new float[] {hx + Mth.cos(a1) * r, hy + Mth.sin(a1) * r, z},
					c, cIn, cOut, cOut, cIn, 0, 0, -1);
		}
	}

	/** Distance du centre au bord de la face (rectangle) dans la direction a. */
	private static float edge(float hx, float hy, float a, float fx0, float fx1, float fy0, float fy1) {
		float dx = Mth.cos(a), dy = Mth.sin(a);
		float tx = dx > 1.0E-5F ? (fx1 - hx) / dx : dx < -1.0E-5F ? (fx0 - hx) / dx : Float.MAX_VALUE;
		float ty = dy > 1.0E-5F ? (fy1 - hy) / dy : dy < -1.0E-5F ? (fy0 - hy) / dy : Float.MAX_VALUE;
		return Math.min(tx, ty);
	}

	private static float faceZ(Part p, int face) {
		float g = p.grow();
		return face == 0 ? p.z0() - g - 0.06F : p.z0() + p.d() + g + 0.06F;
	}

	// ------------------------------------------------------------------ Mera : le corps devient feu

	/** Bord du trou qui rougeoie comme une braise, cœur de feu translucide au milieu de l'ouverture. */
	private static void fireGlow(VertexConsumer vc, PoseStack.Pose pose, Part p, Hole h) {
		float f = Math.min(1.0F, h.r() / Math.max(0.3F, h.maxR()));
		if (f <= 0.01F) {
			return;
		}
		float flick = 0.85F + 0.15F * Mth.sin(h.t() * 2.3F + h.seed());
		for (int face = 0; face < 2; face++) {
			float z = faceZ(p, face);
			float out = face == 0 ? -1 : 1;
			// braise : jaune-blanc au bord, orange, puis rouge qui s'éteint sur la peau
			annulus(vc, pose, p, h.x(), h.y(), z, out, h.r() * 0.92F, h.r() + 0.55F * f, FlameMesh.argb(0.95F * flick, 0xFFE9A0),
					FlameMesh.argb(0.85F * flick, 0xFF8A1E), 0.12F, h.t(), h.seed() + face);
			annulus(vc, pose, p, h.x(), h.y(), z + out * 0.01F, out, h.r() + 0.5F * f, h.r() + 1.7F * f, FlameMesh.argb(0.7F * flick, 0xFF6A10),
					FlameMesh.argb(0.0F, 0xC02000), 0.25F, h.t(), h.seed() + 7 + face);
		}
		// cœur de feu au milieu de la traversée : on voit à travers, mais l'ouverture est pleine de flammes
		float zm = p.z0() + p.d() * 0.5F;
		disc(vc, pose, h.x(), h.y(), zm, h.r() * 0.95F, FlameMesh.argb(0.55F * flick, 0xFFD25A), FlameMesh.argb(0.25F, 0xFF7A20));
	}

	/** Paroi de l'ouverture : du feu (texture de surface de flamme qui monte), vue des deux côtés. */
	private static void fireWall(VertexConsumer vc, PoseStack.Pose pose, Part p, Hole h) {
		float g = p.grow();
		float zf = p.z0() - g, zb = p.z0() + p.d() + g;
		int rings = 4;
		float scroll = h.t() * 0.09F;
		int color = FlameMesh.argb(0.92F, 0xFFFFFF);
		for (int k = 0; k < rings; k++) {
			float s0 = (float) k / rings, s1 = (float) (k + 1) / rings;
			float za = Mth.lerp(s0, zf, zb), zb2 = Mth.lerp(s1, zf, zb);
			for (int i = 0; i < SEG; i++) {
				float a0 = (float) i / SEG * Mth.TWO_PI, a1 = (float) (i + 1) / SEG * Mth.TWO_PI;
				float r0 = h.r() * (1 + 0.08F * Mth.sin(6 * a0 + h.t() * 0.8F + s0 * 4)), r1 = h.r() * (1 + 0.08F * Mth.sin(6 * a1 + h.t() * 0.8F + s0 * 4));
				float r0b = h.r() * (1 + 0.08F * Mth.sin(6 * a0 + h.t() * 0.8F + s1 * 4)), r1b = h.r() * (1 + 0.08F * Mth.sin(6 * a1 + h.t() * 0.8F + s1 * 4));
				float u0 = (float) i / SEG * 2, u1 = (float) (i + 1) / SEG * 2;
				// la texture défile vers le haut de la partie (y du repère vers le bas : on soustrait)
				float v0 = Mth.sin(a0) * 0.4F + scroll, v1 = Mth.sin(a1) * 0.4F + scroll;
				float[][] q = {{h.x() + Mth.cos(a0) * r0, h.y() + Mth.sin(a0) * r0, za}, {h.x() + Mth.cos(a0) * r0b, h.y() + Mth.sin(a0) * r0b, zb2},
						{h.x() + Mth.cos(a1) * r1b, h.y() + Mth.sin(a1) * r1b, zb2}, {h.x() + Mth.cos(a1) * r1, h.y() + Mth.sin(a1) * r1, za}};
				float[][] uv = {{u0, v0 + s0 * 0.3F}, {u0, v0 + s1 * 0.3F}, {u1, v1 + s1 * 0.3F}, {u1, v1 + s0 * 0.3F}};
				for (int c = 0; c < 4; c++) {
					vert(vc, pose, q[c][0], q[c][1], q[c][2], color, uv[c][0], uv[c][1], -Mth.cos(a0), -Mth.sin(a0), 0);
				}
				for (int c = 3; c >= 0; c--) {
					vert(vc, pose, q[c][0], q[c][1], q[c][2], color, uv[c][0], uv[c][1], Mth.cos(a0), Mth.sin(a0), 0);
				}
			}
		}
	}

	/**
	 * Langues de feu : elles naissent sur le bord de l'ouverture des deux côtés et montent (le feu monte), plus hautes en
	 * haut du trou ; une gerbe sort de l'autre côté, dans le sens du coup, plus forte au début.
	 */
	private static void fireTongues(VertexConsumer vc, PoseStack.Pose pose, Part p, Hole h) {
		float f = Math.min(1.0F, h.r() / Math.max(0.3F, h.maxR()));
		if (f <= 0.02F) {
			return;
		}
		float s = Mth.sqrt(Math.min(1.0F, h.maxR() / 2.4F));
		float t = h.t();
		int color = FlameMesh.argb(0.95F, 0xFFFFFF);
		int count = h.maxR() > 2.0F ? 9 : 6;
		for (int face = 0; face < 2; face++) {
			float z = faceZ(p, face) / 16F;
			float out = face == 0 ? -1 : 1;
			for (int i = 0; i < count; i++) {
				float hh = FlameMesh.hash(h.seed() * 31 + i * 17 + face * 7);
				float a = (i + 0.3F * hh) / count * Mth.TWO_PI + face * 0.4F;
				float rr = h.r() * 0.95F;
				Vector3f base = new Vector3f((h.x() + Mth.cos(a) * rr) / 16F, (h.y() + Mth.sin(a) * rr) / 16F, z);
				// du bord : vers l'extérieur de la face, un peu vers l'extérieur du trou, et surtout vers le haut (-y)
				float up = 1.1F - 0.5F * Mth.sin(a);   // plus haut sur le haut du trou
				Vector3f dir = new Vector3f(Mth.cos(a) * 0.35F, -up, out * 0.55F).normalize();
				float len = (2.2F + 2.6F * hh) * s * f * (0.8F + 0.2F * Mth.sin(t * 0.9F + i)) / 16F;
				FlameMesh.tongue(vc, pose, base, dir, len, (1.6F + 0.7F * hh) * s / 16F, t * 3.0F, hh * 10 + i, 0.25F, color, 5);
			}
		}
		// gerbe de feu qui sort dans le sens du coup (de l'autre côté), forte au début puis qui retombe
		float burst = Mth.clamp(1.0F - (t - 2.0F) / 9.0F, 0.0F, 1.0F) * f;
		if (burst > 0.02F) {
			float out = h.back() ? 1 : -1;
			float z = faceZ(p, h.back() ? 1 : 0) / 16F;
			for (int i = 0; i < 5; i++) {
				float hh = FlameMesh.hash(h.seed() * 13 + i * 29 + 3);
				float a = i / 5.0F * Mth.TWO_PI + hh;
				Vector3f base = new Vector3f((h.x() + Mth.cos(a) * h.r() * 0.4F) / 16F, (h.y() + Mth.sin(a) * h.r() * 0.4F) / 16F, z);
				Vector3f dir = new Vector3f(Mth.cos(a) * 0.35F, -0.35F - 0.2F * hh, out).normalize();
				float len = (5.0F + 4.0F * hh) * s * burst / 16F;
				FlameMesh.tongue(vc, pose, base, dir, len, (2.2F + 0.8F * hh) * s / 16F, t * 3.0F, hh * 20 + i, 0.2F, color, 5);
			}
		}
	}

	// ------------------------------------------------------------------ Goro : le corps devient électricité

	private static final int BOLT_CORE = 0xF4FBFF, BOLT_GLOW = 0x5AB4FF, PLASMA = 0xBFE6FF;

	/** Plasma bleu-blanc dans l'ouverture, éclairs qui rampent sur la peau autour, arcs qui jaillissent. */
	private static void lightning(VertexConsumer vc, PoseStack.Pose pose, Part p, Hole h) {
		float f = Math.min(1.0F, h.r() / Math.max(0.3F, h.maxR()));
		if (f <= 0.01F) {
			return;
		}
		float t = h.t();
		int frame = (int) (t / 1.5F);   // la forme des éclairs change plusieurs fois par seconde
		float flick = 0.7F + 0.3F * FlameMesh.hash(frame * 97 + h.seed());
		float s = Mth.sqrt(Math.min(1.0F, h.maxR() / 2.4F));
		float g = p.grow();
		float zf = p.z0() - g, zb = p.z0() + p.d() + g;
		// paroi de plasma
		int rings = 3;
		for (int k = 0; k < rings; k++) {
			float s0 = (float) k / rings, s1 = (float) (k + 1) / rings;
			float za = Mth.lerp(s0, zf, zb), zbb = Mth.lerp(s1, zf, zb);
			for (int i = 0; i < SEG; i++) {
				float a0 = (float) i / SEG * Mth.TWO_PI, a1 = (float) (i + 1) / SEG * Mth.TWO_PI;
				float j0 = 1 + 0.1F * FlameMesh.hash(frame * 31 + i * 7 + k), j1 = 1 + 0.1F * FlameMesh.hash(frame * 31 + (i + 1) % SEG * 7 + k);
				float r0 = h.r() * j0, r1 = h.r() * j1;
				int c = FlameMesh.argb((0.3F + 0.25F * FlameMesh.hash(frame * 17 + i * 3 + k)) * flick, k == 1 ? PLASMA : BOLT_GLOW);
				flat(vc, pose, new float[] {h.x() + Mth.cos(a0) * r0, h.y() + Mth.sin(a0) * r0, za},
						new float[] {h.x() + Mth.cos(a0) * r0, h.y() + Mth.sin(a0) * r0, zbb},
						new float[] {h.x() + Mth.cos(a1) * r1, h.y() + Mth.sin(a1) * r1, zbb},
						new float[] {h.x() + Mth.cos(a1) * r1, h.y() + Mth.sin(a1) * r1, za}, c, c, c, c, -Mth.cos(a0), -Mth.sin(a0), 0);
			}
		}
		// cœur blanc éblouissant, translucide (on voit à travers)
		disc(vc, pose, h.x(), h.y(), p.z0() + p.d() * 0.5F, h.r(), FlameMesh.argb(0.55F * flick, BOLT_CORE), FlameMesh.argb(0.12F, BOLT_GLOW));
		// éclairs qui traversent l'ouverture d'une face à l'autre : le trou est rempli d'électricité
		for (int b = 0; b < 3; b++) {
			int bs = frame * 389 + b * 71 + h.seed() + 3;
			float a0 = FlameMesh.hash(bs) * Mth.TWO_PI, a1 = a0 + Mth.PI * (0.6F + 0.8F * FlameMesh.hash(bs + 1));
			float[] st = {h.x() + Mth.cos(a0) * h.r() * 0.85F, h.y() + Mth.sin(a0) * h.r() * 0.85F, zf};
			float ex = h.x() + Mth.cos(a1) * h.r() * 0.85F, ey = h.y() + Mth.sin(a1) * h.r() * 0.85F;
			float[] dd = {ex - st[0], ey - st[1], zb - zf};
			float ln = Mth.sqrt(dd[0] * dd[0] + dd[1] * dd[1] + dd[2] * dd[2]);
			bolt(vc, pose, st, dd, ln, 0.3F * s, 5, bs, 1, 0, 0, 0, 0, false, flick);
		}
		for (int face = 0; face < 2; face++) {
			float z = faceZ(p, face);
			float out = face == 0 ? -1 : 1;
			// bord du trou : anneau blanc puis halo bleu sur la peau
			annulus(vc, pose, p, h.x(), h.y(), z, out, h.r() * 0.95F, h.r() + 0.22F * f, FlameMesh.argb(0.8F * flick, BOLT_CORE), FlameMesh.argb(0.7F * flick, BOLT_GLOW),
					0.15F, t, h.seed() + face + frame);
			annulus(vc, pose, p, h.x(), h.y(), z + out * 0.01F, out, h.r() + 0.3F * f, h.r() + 2.0F * f, FlameMesh.argb(0.6F * flick, BOLT_GLOW),
					FlameMesh.argb(0.0F, 0x2050FF), 0.3F, t, h.seed() + 5 + face);
			// éclairs qui rampent sur la peau, du bord du trou vers l'extérieur de la face
			int bolts = h.maxR() > 2.0F ? 6 : 4;
			float gg = p.grow() + 0.05F;
			float fx0 = p.x0() - gg, fx1 = p.x0() + p.w() + gg, fy0 = p.y0() - gg, fy1 = p.y0() + p.h() + gg;
			for (int b = 0; b < bolts; b++) {
				int bs = frame * 1009 + b * 131 + face * 53 + h.seed();
				float a = (b + 0.6F * FlameMesh.hash(bs)) / bolts * Mth.TWO_PI;
				float maxLen = Math.min((2.5F + 3.5F * FlameMesh.hash(bs + 1)) * s * f, edge(h.x(), h.y(), a, fx0, fx1, fy0, fy1) - h.r());
				if (maxLen < 0.3F) {
					continue;
				}
				float[] start = {h.x() + Mth.cos(a) * h.r(), h.y() + Mth.sin(a) * h.r(), z + out * 0.02F};
				float[] dir = {Mth.cos(a), Mth.sin(a), 0};
				bolt(vc, pose, start, dir, maxLen, 0.42F * s, 6, bs, out, fx0, fx1, fy0, fy1, true, flick);
			}
		}
		// arcs qui jaillissent de l'autre côté, dans le sens du coup, en se tordant
		float burst = Mth.clamp(1.0F - (t - 1.0F) / 10.0F, 0.15F, 1.0F) * f;
		float out = h.back() ? 1 : -1;
		float z = faceZ(p, h.back() ? 1 : 0);
		for (int b = 0; b < 4; b++) {
			int bs = frame * 733 + b * 197 + h.seed() + 11;
			float a = (b + 0.5F * FlameMesh.hash(bs)) / 4.0F * Mth.TWO_PI;
			float[] start = {h.x() + Mth.cos(a) * h.r() * 0.5F, h.y() + Mth.sin(a) * h.r() * 0.5F, z};
			float[] dir = {Mth.cos(a) * 0.7F, Mth.sin(a) * 0.7F, out};
			float len = (3.5F + 4.0F * FlameMesh.hash(bs + 2)) * s * burst;
			bolt(vc, pose, start, dir, len, 0.4F * s, 7, bs, out, 0, 0, 0, 0, false, flick);
		}
	}

	/**
	 * Un éclair en zigzag de start dans la direction dir sur une longueur len : chaque tronçon dévie au hasard, une
	 * branche part parfois. Dessiné deux fois : halo bleu large et cœur blanc fin. onFace : reste à plat sur la face (bornée).
	 */
	private static void bolt(VertexConsumer vc, PoseStack.Pose pose, float[] start, float[] dir, float len, float width, int segs, int seed, float out,
			float fx0, float fx1, float fy0, float fy1, boolean onFace, float flick) {
		Vector3f d = new Vector3f(dir[0], dir[1], dir[2]).normalize();
		Vector3f a = new Vector3f(), b = new Vector3f();
		GuraMesh.basis(d, a, b);
		Vector3f[] pts = new Vector3f[segs + 1];
		pts[0] = new Vector3f(start[0], start[1], start[2]);
		float step = len / segs;
		for (int i = 1; i <= segs; i++) {
			float j1 = FlameMesh.hash(seed + i * 17) * 2 - 1, j2 = FlameMesh.hash(seed + i * 23 + 5) * 2 - 1;
			Vector3f jit = onFace ? new Vector3f(-d.y, d.x, 0).mul(j1 * step * 0.9F) : new Vector3f(a).mul(j1 * step * 0.8F).add(new Vector3f(b).mul(j2 * step * 0.8F));
			pts[i] = new Vector3f(d).mul(step * i).add(pts[0]).add(jit);
			if (onFace) {
				pts[i].x = Mth.clamp(pts[i].x, fx0, fx1);
				pts[i].y = Mth.clamp(pts[i].y, fy0, fy1);
				pts[i].z = start[2];
			}
		}
		for (int pass = 0; pass < 2; pass++) {
			float w = pass == 0 ? width * 2.6F : width * 0.8F;
			for (int i = 0; i < segs; i++) {
				float k0 = 1.0F - 0.6F * i / segs, k1 = 1.0F - 0.6F * (i + 1) / segs;
				int c0 = pass == 0 ? FlameMesh.argb(0.55F * flick * k0, BOLT_GLOW) : FlameMesh.argb(flick * k0, BOLT_CORE);
				int c1 = pass == 0 ? FlameMesh.argb(0.55F * flick * k1, BOLT_GLOW) : FlameMesh.argb(flick * k1, BOLT_CORE);
				segment(vc, pose, pts[i], pts[i + 1], w * k0, w * k1, c0, c1, onFace, out);
			}
		}
		// branche
		if (segs > 3 && FlameMesh.hash(seed + 999) > 0.4F) {
			int at = 2 + (int) (FlameMesh.hash(seed + 77) * (segs - 3));
			float side = FlameMesh.hash(seed + 78) > 0.5F ? 1 : -1;
			Vector3f bd = onFace ? new Vector3f(d).add(new Vector3f(-d.y, d.x, 0).mul(side * 0.9F)) : new Vector3f(d).add(new Vector3f(a).mul(side * 0.9F));
			Vector3f bp = pts[at];
			Vector3f prev = new Vector3f(bp);
			float bl = len * 0.35F;
			for (int i = 1; i <= 3; i++) {
				float j = FlameMesh.hash(seed + 500 + i * 7) * 2 - 1;
				Vector3f nx = new Vector3f(bd).normalize().mul(bl * i / 3).add(bp).add(onFace ? new Vector3f(-d.y, d.x, 0).mul(j * bl * 0.2F)
						: new Vector3f(b).mul(j * bl * 0.25F));
				if (onFace) {
					nx.x = Mth.clamp(nx.x, fx0, fx1);
					nx.y = Mth.clamp(nx.y, fy0, fy1);
					nx.z = start[2];
				}
				float k = 0.6F - 0.15F * i;
				segment(vc, pose, prev, nx, width * 1.6F * k, width * 1.6F * k, FlameMesh.argb(0.45F * flick, BOLT_GLOW), FlameMesh.argb(0.3F * flick, BOLT_GLOW),
						onFace, out);
				segment(vc, pose, prev, nx, width * 0.5F, width * 0.4F, FlameMesh.argb(0.9F * flick, BOLT_CORE), FlameMesh.argb(0.6F * flick, BOLT_CORE), onFace,
						out);
				prev = nx;
			}
		}
	}

	/** Un tronçon d'éclair : ruban à plat sur la face, ou croix de deux rubans dans l'espace (visible sous tous les angles). */
	private static void segment(VertexConsumer vc, PoseStack.Pose pose, Vector3f p0, Vector3f p1, float w0, float w1, int c0, int c1, boolean onFace,
			float out) {
		Vector3f d = new Vector3f(p1).sub(p0);
		if (d.lengthSquared() < 1.0E-6F) {
			return;
		}
		Vector3f[] sides;
		if (onFace) {
			sides = new Vector3f[] {new Vector3f(-d.y, d.x, 0).normalize()};
		} else {
			Vector3f a = new Vector3f(), b = new Vector3f();
			GuraMesh.basis(d, a, b);
			sides = new Vector3f[] {a, b};
		}
		for (Vector3f sd : sides) {
			float hx0 = sd.x * w0 * 0.5F, hy0 = sd.y * w0 * 0.5F, hz0 = sd.z * w0 * 0.5F;
			float hx1 = sd.x * w1 * 0.5F, hy1 = sd.y * w1 * 0.5F, hz1 = sd.z * w1 * 0.5F;
			Vector3f n = new Vector3f(d).cross(sd).normalize();
			if (onFace) {
				n.set(0, 0, out);
			}
			// coordonnées de texture en travers de la lueur : bords doux
			float[][] q = {{p0.x - hx0, p0.y - hy0, p0.z - hz0, 0.12F}, {p1.x - hx1, p1.y - hy1, p1.z - hz1, 0.12F},
					{p1.x + hx1, p1.y + hy1, p1.z + hz1, 0.88F}, {p0.x + hx0, p0.y + hy0, p0.z + hz0, 0.88F}};
			int[] cs = {c0, c1, c1, c0};
			for (int k = 0; k < 4; k++) {
				vert(vc, pose, q[k][0], q[k][1], q[k][2], cs[k], q[k][3], 0.5F, n.x, n.y, n.z);
			}
			for (int k = 3; k >= 0; k--) {
				vert(vc, pose, q[k][0], q[k][1], q[k][2], cs[k], q[k][3], 0.5F, -n.x, -n.y, -n.z);
			}
		}
	}
}
