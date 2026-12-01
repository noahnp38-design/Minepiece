package minepiece.noah.client.mochi;

import java.util.Arrays;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.ability.mochi.MochiAbilities;
import minepiece.noah.client.gura.GuraMesh;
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

/**
 * Les trous dans le corps de Katakuri (protection Logia du Mochi Mochi no Mi), fidèles à l'anime : là où un coup
 * traverse le corps — tête, torse, bras ou jambe —, un trou rond s'ouvre ; la peau du joueur (et la seconde couche de
 * son skin : chapeau, veste, manches, pantalon) reste telle quelle autour, seul le bord du trou devient du mochi blanc
 * qui s'étire (paroi intérieure, bourrelet ondulé, collerette à coulures). Pendant qu'une partie est trouée, elle est
 * cachée sur le modèle (AvatarRendererMixin) et redessinée ici à l'identique, avec la vraie texture du joueur (celle du
 * Haki comprise) et les mêmes coordonnées de texture que le jeu, percée aux bons endroits ; elle suit exactement la
 * partie animée. Plusieurs trous peuvent être ouverts en même temps (MochiAbilities.hole).
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public class MochiLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	/** Trous ouverts : pour chacun partie (PART_*), écart x et y au centre de sa face avant, rayon actuel, âge (ticks). */
	public static final RenderStateDataKey<float[]> HOLES = RenderStateDataKey.create(() -> "minepiece mochi holes");
	private static final int STRIDE = 5;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int SEG = 36;

	private final AvatarRenderer renderer;

	public MochiLayer(AvatarRenderer renderer) {
		super(renderer);
		this.renderer = renderer;
	}

	/** Rayon d'un trou à l'âge t (rayon final max) : s'ouvre en 2 ticks et demi, reste ouvert, se referme sur les 6 derniers. */
	public static float radius(float t, float max) {
		int life = MochiAbilities.HOLE_TICKS;
		if (t < 0 || t >= life) {
			return 0;
		}
		float open = MochiMesh.easeOutBack(t / 2.5F);
		float close = 1 - MochiMesh.sm((t - (life - 6)) / 6.0F);
		return max * Math.min(open, close);
	}

	/**
	 * Trous encore ouverts à cet instant (codés par MochiAbilities.packHole) ; null s'il n'y en a aucun. noRightArm : le
	 * bras droit est déjà remplacé par du mochi (Buzz Cut) : pas de trou dedans.
	 */
	public static float[] active(List<Long> holes, long gameTime, float partial, boolean noRightArm) {
		if (holes == null || holes.isEmpty()) {
			return null;
		}
		float[] out = new float[holes.size() * STRIDE];
		int n = 0;
		long now = MochiAbilities.holeTime(gameTime);
		for (long h : holes) {
			float age = (float) (now - MochiAbilities.holeTime(h)) + partial;
			int part = MochiAbilities.holePart(h);
			if (age < 0 || age >= MochiAbilities.HOLE_TICKS || part > MochiAbilities.PART_LEFT_LEG
					|| (noRightArm && part == MochiAbilities.PART_RIGHT_ARM)) {
				continue;
			}
			out[n++] = part;
			out[n++] = MochiAbilities.holeX(h);
			out[n++] = MochiAbilities.holeY(h);
			out[n++] = Math.max(0.0F, radius(age, MochiAbilities.holeR(h)));
			out[n++] = age;
		}
		return n == 0 ? null : Arrays.copyOf(out, n);
	}

	/** Parties du modèle à cacher (masque MokuAnim.HIDE_*) : celles qui sont trouées (les deux jambes vont ensemble). */
	public static int hideMask(float[] hs) {
		int mask = 0;
		for (int i = 0; hs != null && i + STRIDE - 1 < hs.length; i += STRIDE) {
			mask |= switch ((int) hs[i]) {
				case MochiAbilities.PART_HEAD -> MokuAnim.HIDE_HEAD;
				case MochiAbilities.PART_BODY -> MokuAnim.HIDE_BODY;
				case MochiAbilities.PART_RIGHT_ARM -> MokuAnim.HIDE_RIGHT_ARM;
				case MochiAbilities.PART_LEFT_ARM -> MokuAnim.HIDE_LEFT_ARM;
				default -> MokuAnim.HIDE_LEGS;
			};
		}
		return mask;
	}

	/**
	 * Une partie du modèle du joueur : pavé (coin x0 y0 z0, taille w h d, pixels, repère de la partie : y vers le bas,
	 * avant vers -z), position dans la texture du skin (couche de base, seconde couche et son agrandissement).
	 */
	private record Part(float x0, float y0, float z0, float w, float h, float d, int u, int v, int u2, int v2, float grow) {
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
			case MochiAbilities.PART_HEAD -> new Part(-4, -8, -4, 8, 8, 8, 0, 0, 32, 0, 0.5F);
			case MochiAbilities.PART_BODY -> new Part(-4, 0, -2, 8, 12, 4, 16, 16, 16, 32, 0.25F);
			case MochiAbilities.PART_RIGHT_ARM -> new Part(slim ? -2 : -3, -2, -2, aw, 12, 4, 40, 16, 40, 32, 0.25F);
			case MochiAbilities.PART_LEFT_ARM -> new Part(-1, -2, -2, aw, 12, 4, 32, 48, 48, 48, 0.25F);
			case MochiAbilities.PART_RIGHT_LEG -> new Part(-2, 0, -2, 4, 12, 4, 0, 16, 0, 32, 0.25F);
			default -> new Part(-2, 0, -2, 4, 12, 4, 16, 48, 0, 48, 0.25F);
		};
	}

	private ModelPart modelPart(int id) {
		PlayerModel m = this.getParentModel();
		return switch (id) {
			case MochiAbilities.PART_HEAD -> m.head;
			case MochiAbilities.PART_BODY -> m.body;
			case MochiAbilities.PART_RIGHT_ARM -> m.rightArm;
			case MochiAbilities.PART_LEFT_ARM -> m.leftArm;
			case MochiAbilities.PART_RIGHT_LEG -> m.rightLeg;
			default -> m.leftLeg;
		};
	}

	private static boolean overlay(int id, AvatarRenderState s) {
		return switch (id) {
			case MochiAbilities.PART_HEAD -> s.showHat;
			case MochiAbilities.PART_BODY -> s.showJacket;
			case MochiAbilities.PART_RIGHT_ARM -> s.showRightSleeve;
			case MochiAbilities.PART_LEFT_ARM -> s.showLeftSleeve;
			case MochiAbilities.PART_RIGHT_LEG -> s.showRightPants;
			default -> s.showLeftPants;
		};
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
		float[] hs = state.getData(HOLES);
		if (hs == null || state.isInvisible) {
			return;
		}
		boolean slim = state.skin != null && state.skin.model() == PlayerModelType.SLIM;
		Identifier skin = renderer.getTextureLocation(state);
		boolean[] draw = new boolean[6];
		for (int i = 0; i + STRIDE - 1 < hs.length; i += STRIDE) {
			draw[(int) hs[i]] = true;
		}
		if (draw[MochiAbilities.PART_RIGHT_LEG] || draw[MochiAbilities.PART_LEFT_LEG]) {
			draw[MochiAbilities.PART_RIGHT_LEG] = draw[MochiAbilities.PART_LEFT_LEG] = true;   // cachées ensemble sur le modèle
		}
		for (int id = 0; id < 6; id++) {
			if (!draw[id]) {
				continue;
			}
			Part p = part(id, slim);
			// trous de cette partie, dans son repère : centre, rayon (borné par la taille de la face), âge
			float[] local = new float[hs.length];
			int n = 0;
			for (int i = 0; i + STRIDE - 1 < hs.length; i += STRIDE) {
				if ((int) hs[i] != id) {
					continue;
				}
				float dx = Mth.clamp(hs[i + 1], -(p.w() * 0.5F - 0.95F), p.w() * 0.5F - 0.95F);
				float r = Math.min(hs[i + 3], Math.min(p.w() * 0.5F - Math.abs(dx) - 0.45F, p.h() * 0.5F - Math.abs(hs[i + 2]) - 0.45F));
				local[n++] = p.cx() + dx;
				local[n++] = p.cy() + hs[i + 2];
				local[n++] = Math.max(0.0F, r);
				local[n++] = hs[i + 4];
			}
			float[] holes = Arrays.copyOf(local, n);
			boolean over = overlay(id, state);
			int partId = id;
			poseStack.pushPose();
			modelPart(id).translateAndRotate(poseStack);
			// la partie avec sa peau et sa seconde couche, percée là où les coups passent
			collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(skin), (pose, vc) -> {
				box(vc, pose, p, holes, 0.0F, p.u(), p.v(), light);
				if (over) {
					box(vc, pose, p, holes, p.grow(), p.u2(), p.v2(), light);
				}
			});
			// le bord de chaque trou devient du mochi
			if (n > 0) {
				collector.submitCustomGeometry(poseStack, MochiMesh.type(), (pose, vc) -> {
					for (int i = 0; i + 3 < holes.length; i += 4) {
						if (holes[i + 2] > 0.05F) {
							rim(vc, pose, p, MochiAbilities.holeMaxR(partId), holes[i], holes[i + 1], holes[i + 2], holes[i + 3], light);
						}
					}
				});
			}
			poseStack.popPose();
		}
	}

	// ------------------------------------------------------------------ partie avec la texture du joueur

	/**
	 * Pavé d'une partie (g : agrandissement de la couche, u0 v0 : position de la couche dans la texture), mêmes
	 * coordonnées de texture que le jeu ; les faces avant et arrière sont percées par les trous (cases de 1/4 de pixel).
	 */
	private static void box(VertexConsumer vc, PoseStack.Pose pose, Part p, float[] holes, float g, int u0, int v0, int light) {
		float x0 = p.x0() - g, x1 = p.x0() + p.w() + g, y0 = p.y0() - g, y1 = p.y0() + p.h() + g, z0 = p.z0() - g, z1 = p.z0() + p.d() + g;
		float w = p.w(), h = p.h(), d = p.d();
		float cut = g > 0 ? 0.35F : 0.0F;   // la seconde couche s'arrête un peu avant le bord du trou (sous le bourrelet)
		// côtés, dessus, dessous : entiers
		// côté droit du joueur (-x) : u de u0 (arrière) à u0+d (avant)
		quad(vc, pose, light, -1, 0, 0,
				x0, y0, z0, u0 + d, v0 + d, x0, y0, z1, u0, v0 + d, x0, y1, z1, u0, v0 + d + h, x0, y1, z0, u0 + d, v0 + d + h);
		// côté gauche (+x) : u de u0+d+w (avant) à u0+2d+w (arrière)
		quad(vc, pose, light, 1, 0, 0,
				x1, y0, z1, u0 + 2 * d + w, v0 + d, x1, y0, z0, u0 + d + w, v0 + d, x1, y1, z0, u0 + d + w, v0 + d + h, x1, y1, z1, u0 + 2 * d + w, v0 + d + h);
		// dessus : v de v0 (arrière) à v0+d (avant)
		quad(vc, pose, light, 0, -1, 0,
				x1, y0, z1, u0 + d + w, v0, x0, y0, z1, u0 + d, v0, x0, y0, z0, u0 + d, v0 + d, x1, y0, z0, u0 + d + w, v0 + d);
		// dessous
		quad(vc, pose, light, 0, 1, 0,
				x1, y1, z0, u0 + d + 2 * w, v0 + d, x0, y1, z0, u0 + d + w, v0 + d, x0, y1, z1, u0 + d + w, v0, x1, y1, z1, u0 + d + 2 * w, v0);
		// avant et arrière : découpés en bandes, les cases dans un trou sont sautées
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
						// avant : u de u0+d (x0) à u0+d+w (x1) ; arrière : u de u0+2d+2w (x0) à u0+2d+w (x1)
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

	/** Un quadrilatère texturé (pixels, coordonnées de texture en texels d'un skin 64 x 64). */
	private static void quad(VertexConsumer vc, PoseStack.Pose pose, int light, float nx, float ny, float nz, float ax, float ay, float az, float au,
			float av, float bx, float by, float bz, float bu, float bv, float cx, float cy, float cz, float cu, float cv, float dx, float dy, float dz,
			float du, float dv) {
		GuraMesh.v(vc, pose, ax / 16F, ay / 16F, az / 16F, WHITE, au / 64F, av / 64F, nx, ny, nz, light);
		GuraMesh.v(vc, pose, bx / 16F, by / 16F, bz / 16F, WHITE, bu / 64F, bv / 64F, nx, ny, nz, light);
		GuraMesh.v(vc, pose, cx / 16F, cy / 16F, cz / 16F, WHITE, cu / 64F, cv / 64F, nx, ny, nz, light);
		GuraMesh.v(vc, pose, dx / 16F, dy / 16F, dz / 16F, WHITE, du / 64F, dv / 64F, nx, ny, nz, light);
	}

	private static boolean inHole(float[] holes, float x, float y, float extra) {
		for (int i = 0; i + 3 < holes.length; i += 4) {
			float r = holes[i + 2];
			if (r <= 0.05F) {
				continue;
			}
			float dx = x - holes[i], dy = y - holes[i + 1], rr = r + extra;
			if (dx * dx + dy * dy < rr * rr) {
				return true;
			}
		}
		return false;
	}

	// ------------------------------------------------------------------ bord du trou en mochi

	/**
	 * Le bord d'un trou (centre hx, hy dans le repère de la partie, rayon r, âge t) devient du mochi : paroi intérieure
	 * qui traverse la partie, bourrelet ondulé sur chaque face, et autour une collerette aux bords irréguliers (la chair qui
	 * se change en pâte), avec des coulures vers le bas. Tailles proportionnées à la partie (plus fines sur un bras).
	 */
	private static void rim(VertexConsumer vc, PoseStack.Pose pose, Part p, float maxR, float hx, float hy, float r, float t, int light) {
		float f = Math.min(1.0F, r / Math.max(0.3F, maxR));
		float s = Mth.sqrt(Math.min(1.0F, maxR / 2.4F));   // échelle des bourrelets selon la partie
		float g = p.grow();
		float zf = p.z0() - g, zb = p.z0() + p.d() + g;
		float fx0 = p.x0() - g, fx1 = p.x0() + p.w() + g, fy0 = p.y0() - g, fy1 = p.y0() + p.h() + g;
		float seed = hx * 3.1F + hy * 1.7F + p.u() * 0.37F;
		// paroi intérieure : le mochi tapisse le trou d'une face à l'autre, un peu resserré au milieu
		int rings = p.d() > 5 ? 10 : 6;
		for (int k = 0; k < rings; k++) {
			float s0 = (float) k / rings, s1 = (float) (k + 1) / rings;
			float za = Mth.lerp(s0, zf, zb), zbb = Mth.lerp(s1, zf, zb);
			float ra = r * (1 - 0.12F * Mth.sin(s0 * Mth.PI)), rb = r * (1 - 0.12F * Mth.sin(s1 * Mth.PI));
			for (int i = 0; i < SEG; i++) {
				float a0 = (float) i / SEG * Mth.TWO_PI, a1 = (float) (i + 1) / SEG * Mth.TWO_PI;
				vert(vc, pose, hx + Mth.cos(a0) * ra, hy + Mth.sin(a0) * ra, za, -Mth.cos(a0), -Mth.sin(a0), 0, a0, s0, light);
				vert(vc, pose, hx + Mth.cos(a0) * rb, hy + Mth.sin(a0) * rb, zbb, -Mth.cos(a0), -Mth.sin(a0), 0, a0, s1, light);
				vert(vc, pose, hx + Mth.cos(a1) * rb, hy + Mth.sin(a1) * rb, zbb, -Mth.cos(a1), -Mth.sin(a1), 0, a1, s1, light);
				vert(vc, pose, hx + Mth.cos(a1) * ra, hy + Mth.sin(a1) * ra, za, -Mth.cos(a1), -Mth.sin(a1), 0, a1, s0, light);
			}
		}
		for (int face = 0; face < 2; face++) {
			float z = face == 0 ? zf : zb;
			float out = face == 0 ? -1 : 1;   // vers l'extérieur de la partie
			float wob = face * 1.9F;
			// collerette : la peau autour du trou devient du mochi, bord extérieur irrégulier, coulures vers le bas
			int bands = 3;
			for (int i = 0; i < SEG; i++) {
				float a0 = (float) i / SEG * Mth.TWO_PI, a1 = (float) (i + 1) / SEG * Mth.TWO_PI;
				float in = r + 0.1F * s;
				float o0 = Math.max(in, Math.min(outer(a0, r, f * s, t, seed + wob), edge(hx, hy, a0, fx0, fx1, fy0, fy1) - 0.05F));
				float o1 = Math.max(in, Math.min(outer(a1, r, f * s, t, seed + wob), edge(hx, hy, a1, fx0, fx1, fy0, fy1) - 0.05F));
				for (int b = 0; b < bands; b++) {
					float s0 = (float) b / bands, s1 = (float) (b + 1) / bands;
					// légèrement bombée près du trou, à fleur de la peau au bord
					float h0 = 0.05F + 0.28F * f * s * (1 - s0) * (1 - s0), h1 = 0.05F + 0.28F * f * s * (1 - s1) * (1 - s1);
					float r00 = Mth.lerp(s0, in, o0), r01 = Mth.lerp(s1, in, o0), r10 = Mth.lerp(s0, in, o1), r11 = Mth.lerp(s1, in, o1);
					vert(vc, pose, hx + Mth.cos(a0) * r00, hy + Mth.sin(a0) * r00, z + out * h0, 0, 0, out, a0, s0, light);
					vert(vc, pose, hx + Mth.cos(a0) * r01, hy + Mth.sin(a0) * r01, z + out * h1, 0, 0, out, a0, s1, light);
					vert(vc, pose, hx + Mth.cos(a1) * r11, hy + Mth.sin(a1) * r11, z + out * h1, 0, 0, out, a1, s1, light);
					vert(vc, pose, hx + Mth.cos(a1) * r10, hy + Mth.sin(a1) * r10, z + out * h0, 0, 0, out, a1, s0, light);
				}
			}
			// bourrelet : la pâte s'enroule au bord du trou (tube qui ondule, vivant)
			int minor = 10;
			for (int i = 0; i < SEG; i++) {
				float a0 = (float) i / SEG * Mth.TWO_PI, a1 = (float) (i + 1) / SEG * Mth.TWO_PI;
				for (int j = 0; j < minor; j++) {
					float p0 = (float) j / minor * Mth.TWO_PI, p1 = (float) (j + 1) / minor * Mth.TWO_PI;
					torusVert(vc, pose, hx, hy, z, out, r, f, s, t, seed + wob, a0, p0, light);
					torusVert(vc, pose, hx, hy, z, out, r, f, s, t, seed + wob, a0, p1, light);
					torusVert(vc, pose, hx, hy, z, out, r, f, s, t, seed + wob, a1, p1, light);
					torusVert(vc, pose, hx, hy, z, out, r, f, s, t, seed + wob, a1, p0, light);
				}
			}
		}
	}

	/** Rayon extérieur de la collerette dans la direction a : bord ondulé, plus long vers le bas (coulures). */
	private static float outer(float a, float r, float f, float t, float seed) {
		float down = Math.max(0.0F, Mth.sin(a));   // y vers le bas
		float wave = 0.32F * Mth.sin(4 * a + seed + t * 0.08F) + 0.18F * Mth.sin(7 * a - seed * 1.3F) + 0.12F * Mth.sin(11 * a + seed * 0.7F);
		float drip = 0.9F * down * down * down * down * down * down * (0.6F + 0.4F * Mth.sin(3 * a + seed));
		return r + 0.1F + f * (0.75F + 0.45F * wave + drip);
	}

	private static void torusVert(VertexConsumer vc, PoseStack.Pose pose, float hx, float hy, float z, float out, float r, float f, float s, float t,
			float seed, float a, float p, int light) {
		float rho = 0.48F * s * Mth.sqrt(f) * (1 + 0.28F * Mth.sin(5 * a + seed + t * 0.35F) + 0.16F * Mth.sin(3 * a - seed - t * 0.22F));
		float R = r + 0.18F * s;
		float ca = Mth.cos(a), sa = Mth.sin(a), cp = Mth.cos(p), sp = Mth.sin(p);
		float rr = R + rho * cp;
		vert(vc, pose, hx + ca * rr, hy + sa * rr, z + out * rho * sp, ca * cp, sa * cp, out * sp, a, p, light);
	}

	/** Distance du centre (hx, hy) au bord de la face (rectangle fx0..fx1, fy0..fy1) dans la direction a. */
	private static float edge(float hx, float hy, float a, float fx0, float fx1, float fy0, float fy1) {
		float dx = Mth.cos(a), dy = Mth.sin(a);
		float tx = dx > 1.0E-5F ? (fx1 - hx) / dx : dx < -1.0E-5F ? (fx0 - hx) / dx : Float.MAX_VALUE;
		float ty = dy > 1.0E-5F ? (fy1 - hy) / dy : dy < -1.0E-5F ? (fy0 - hy) / dy : Float.MAX_VALUE;
		return Math.min(tx, ty);
	}

	/** Un sommet de mochi (pixels -> blocs). */
	private static void vert(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z, float nx, float ny, float nz, float u, float v,
			int light) {
		GuraMesh.v(vc, pose, x / 16F, y / 16F, z / 16F, WHITE, u * 0.08F, v * 0.1F, nx, ny, nz, light);
	}
}
