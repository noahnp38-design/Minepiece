package minepiece.noah.client.hie;

import java.util.Arrays;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.ability.hie.HieAbilities;
import minepiece.noah.ability.hie.HieTimes;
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
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Le corps de glace d'Aokiji (protection Logia du Hie Hie no Mi), comme quand les coups de Barbe Blanche le brisaient :
 * là où un coup traverse le corps — tête, torse, bras ou jambe —, la partie touchée est de la glace ; elle éclate en
 * morceaux (cubes de 2 pixels qui gardent exactement la peau du joueur, seconde couche comprise, et dont l'intérieur est
 * de la glace) qui partent dans le sens du coup en tournoyant, flottent un instant, puis reviennent se ressouder. Le cratère
 * laissé dans la partie montre la glace à l'intérieur ; toute la partie prend une teinte givrée le temps de la brisure.
 * Pendant ce temps la partie est cachée sur le modèle (AvatarRendererMixin) et redessinée ici, avec la vraie texture du
 * joueur (celle du Haki comprise) et les mêmes coordonnées de texture que le jeu ; elle suit exactement la partie animée.
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public class HieLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	/** Brisures en cours : pour chacune partie, x, y (point touché sur la face avant), sens (1 = vers l'arrière), âge. */
	public static final RenderStateDataKey<float[]> SHATTER = RenderStateDataKey.create(() -> "minepiece hie shatter");
	private static final int STRIDE = 5;
	private static final int WHITE = 0xFFFFFFFF;

	private final AvatarRenderer renderer;

	public HieLayer(AvatarRenderer renderer) {
		super(renderer);
		this.renderer = renderer;
	}

	/** Brisures encore en cours à cet instant (codées par HieAbilities.packShatter) ; null s'il n'y en a aucune. */
	public static float[] active(List<Long> shatters, long gameTime, float partial) {
		if (shatters == null || shatters.isEmpty()) {
			return null;
		}
		float[] out = new float[shatters.size() * STRIDE];
		int n = 0;
		long now = HieAbilities.shatterTime(gameTime);
		for (long s : shatters) {
			float age = (float) (now - HieAbilities.shatterTime(s)) + partial;
			int part = HieAbilities.shatterPart(s);
			if (age < 0 || age >= HieTimes.SHATTER_TICKS || part > HieAbilities.PART_LEFT_LEG) {
				continue;
			}
			out[n++] = part;
			out[n++] = HieAbilities.shatterX(s);
			out[n++] = HieAbilities.shatterY(s);
			out[n++] = HieAbilities.shatterBack(s) ? 1 : 0;
			out[n++] = age;
		}
		return n == 0 ? null : Arrays.copyOf(out, n);
	}

	/** Parties du modèle à cacher (masque MokuAnim.HIDE_*) : celles qui se brisent (les deux jambes vont ensemble). */
	public static int hideMask(float[] ss) {
		int mask = 0;
		for (int i = 0; ss != null && i + STRIDE - 1 < ss.length; i += STRIDE) {
			mask |= switch ((int) ss[i]) {
				case HieAbilities.PART_HEAD -> MokuAnim.HIDE_HEAD;
				case HieAbilities.PART_BODY -> MokuAnim.HIDE_BODY;
				case HieAbilities.PART_RIGHT_ARM -> MokuAnim.HIDE_RIGHT_ARM;
				case HieAbilities.PART_LEFT_ARM -> MokuAnim.HIDE_LEFT_ARM;
				default -> MokuAnim.HIDE_LEGS;
			};
		}
		return mask;
	}

	/** Une partie du modèle : pavé (coin, taille, pixels, repère de la partie : y vers le bas, avant vers -z), texture. */
	private record Part(float x0, float y0, float z0, float w, float h, float d, int u, int v, int u2, int v2, float grow) {}

	private static Part part(int id, boolean slim) {
		float aw = slim ? 3 : 4;
		return switch (id) {
			case HieAbilities.PART_HEAD -> new Part(-4, -8, -4, 8, 8, 8, 0, 0, 32, 0, 0.5F);
			case HieAbilities.PART_BODY -> new Part(-4, 0, -2, 8, 12, 4, 16, 16, 16, 32, 0.25F);
			case HieAbilities.PART_RIGHT_ARM -> new Part(slim ? -2 : -3, -2, -2, aw, 12, 4, 40, 16, 40, 32, 0.25F);
			case HieAbilities.PART_LEFT_ARM -> new Part(-1, -2, -2, aw, 12, 4, 32, 48, 48, 48, 0.25F);
			case HieAbilities.PART_RIGHT_LEG -> new Part(-2, 0, -2, 4, 12, 4, 0, 16, 0, 32, 0.25F);
			default -> new Part(-2, 0, -2, 4, 12, 4, 16, 48, 0, 48, 0.25F);
		};
	}

	private ModelPart modelPart(int id) {
		PlayerModel m = this.getParentModel();
		return switch (id) {
			case HieAbilities.PART_HEAD -> m.head;
			case HieAbilities.PART_BODY -> m.body;
			case HieAbilities.PART_RIGHT_ARM -> m.rightArm;
			case HieAbilities.PART_LEFT_ARM -> m.leftArm;
			case HieAbilities.PART_RIGHT_LEG -> m.rightLeg;
			default -> m.leftLeg;
		};
	}

	private static boolean overlay(int id, AvatarRenderState s) {
		return switch (id) {
			case HieAbilities.PART_HEAD -> s.showHat;
			case HieAbilities.PART_BODY -> s.showJacket;
			case HieAbilities.PART_RIGHT_ARM -> s.showRightSleeve;
			case HieAbilities.PART_LEFT_ARM -> s.showLeftSleeve;
			case HieAbilities.PART_RIGHT_LEG -> s.showRightPants;
			default -> s.showLeftPants;
		};
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
		float[] ss = state.getData(SHATTER);
		if (ss == null || state.isInvisible) {
			return;
		}
		boolean slim = state.skin != null && state.skin.model() == PlayerModelType.SLIM;
		Identifier skin = renderer.getTextureLocation(state);
		boolean[] draw = new boolean[6];
		for (int i = 0; i + STRIDE - 1 < ss.length; i += STRIDE) {
			draw[(int) ss[i]] = true;
		}
		if (draw[HieAbilities.PART_RIGHT_LEG] || draw[HieAbilities.PART_LEFT_LEG]) {
			draw[HieAbilities.PART_RIGHT_LEG] = draw[HieAbilities.PART_LEFT_LEG] = true;   // cachées ensemble sur le modèle
		}
		for (int id = 0; id < 6; id++) {
			if (!draw[id]) {
				continue;
			}
			Part p = part(id, slim);
			Cells cells = new Cells(p, id, ss);
			boolean over = overlay(id, state);
			poseStack.pushPose();
			modelPart(id).translateAndRotate(poseStack);
			collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(skin), (pose, vc) -> cells.skin(vc, pose, over, light));
			if (cells.anyMoving) {
				collector.submitCustomGeometry(poseStack, HieMesh.type(), (pose, vc) -> cells.ice(vc, pose, light));
			}
			poseStack.popPose();
		}
	}

	/** Les cubes d'une partie et leur mouvement à cet instant. */
	private static final class Cells {
		final Part p;
		final int nx, ny, nz;
		final float cx, cy, cz;
		/** Par cube : décalage (pixels), rotation, teinte givrée, mobile. */
		final Vector3f[] off;
		final Quaternionf[] rot;
		final float[] tint;
		final boolean[] moving;
		boolean anyMoving;

		Cells(Part p, int id, float[] ss) {
			this.p = p;
			nx = Math.max(1, Math.round(p.w() / 2));
			ny = Math.max(1, Math.round(p.h() / 2));
			nz = Math.max(1, Math.round(p.d() / 2));
			cx = p.w() / nx;
			cy = p.h() / ny;
			cz = p.d() / nz;
			int n = nx * ny * nz;
			off = new Vector3f[n];
			rot = new Quaternionf[n];
			tint = new float[n];
			moving = new boolean[n];
			boolean limb = id >= HieAbilities.PART_RIGHT_ARM;
			float R = limb ? 2.2F : id == HieAbilities.PART_HEAD ? 2.8F : 3.4F;
			float pcx = p.x0() + p.w() * 0.5F, pcy = p.y0() + p.h() * 0.5F;
			for (int i = 0; i < nx; i++) {
				for (int j = 0; j < ny; j++) {
					for (int k = 0; k < nz; k++) {
						int c = idx(i, j, k);
						off[c] = new Vector3f();
						rot[c] = new Quaternionf();
						float X = p.x0() + (i + 0.5F) * cx, Y = p.y0() + (j + 0.5F) * cy, Z = p.z0() + (k + 0.5F) * cz;
						int seed = c * 131 + id * 977;
						for (int s = 0; s + STRIDE - 1 < ss.length; s += STRIDE) {
							int sp = (int) ss[s];
							if (sp != id) {
								continue;
							}
							float hx = pcx + Mth.clamp(ss[s + 1], -p.w() * 0.5F + 0.5F, p.w() * 0.5F - 0.5F);
							float hy = pcy + Mth.clamp(ss[s + 2], -p.h() * 0.5F + 0.5F, p.h() * 0.5F - 0.5F);
							float age = ss[s + 4];
							float env = HieMesh.sm(age / 2.0F) * (1.0F - HieMesh.sm((age - (HieTimes.SHATTER_TICKS - 6)) / 6.0F));
							float dx = X - hx, dy = Y - hy;
							float dxy = Mth.sqrt(dx * dx + dy * dy);
							tint[c] = Math.max(tint[c], env * (0.42F + 0.3F * Math.max(0.0F, 1.0F - dxy / (R * 2.2F))));
							if (dxy >= R) {
								continue;
							}
							float w = 1.0F - dxy / R;
							float out = HieTimes.shatterOut(age);
							if (out <= 0.001F) {
								continue;
							}
							// le morceau part dans le sens du coup (vers l'arrière si le coup vient de face) et s'écarte du point touché
							float back = ss[s + 3] > 0.5F ? 1.0F : -1.0F;
							Vector3f d = new Vector3f(dxy < 0.05F ? HieMesh.signed(seed, 1) : dx / dxy, dxy < 0.05F ? HieMesh.signed(seed, 2) : dy / dxy, 0)
									.mul(0.95F).add(0, 0, back * (1.1F + 0.4F * HieMesh.hash(seed, 3)))
									.add(0.3F * HieMesh.signed(seed, 4), 0.3F * HieMesh.signed(seed, 5), 0);
							// les morceaux plus proches du coup partent plus loin ; légère retombée (y vers le bas)
							float dist = (3.5F + 6.0F * w + 2.0F * HieMesh.hash(seed, 6)) * out;
							Vector3f o = d.mul(dist).add(0, 1.2F * out * out * w, 0);
							if (o.lengthSquared() > off[c].lengthSquared()) {
								off[c].set(o);
								Vector3f ax = new Vector3f(HieMesh.signed(seed, 7), HieMesh.signed(seed, 8), HieMesh.signed(seed, 9));
								if (ax.lengthSquared() < 1.0E-4F) {
									ax.set(0, 1, 0);
								}
								rot[c].identity().fromAxisAngleRad(ax.normalize(), out * (1.4F + 2.2F * HieMesh.hash(seed, 10)));
								moving[c] = true;
								anyMoving = true;
							}
						}
					}
				}
			}
		}

		int idx(int i, int j, int k) {
			return (i * ny + j) * nz + k;
		}

		boolean inside(int i, int j, int k) {
			return i >= 0 && j >= 0 && k >= 0 && i < nx && j < ny && k < nz;
		}

		/** Faces des cubes tournées vers l'extérieur de la partie : la peau du joueur (et sa seconde couche). */
		void skin(VertexConsumer vc, PoseStack.Pose pose, boolean over, int light) {
			for (int i = 0; i < nx; i++) {
				for (int j = 0; j < ny; j++) {
					for (int k = 0; k < nz; k++) {
						int c = idx(i, j, k);
						float a = tint[c];
						int color = HieMesh.rgb(1.0F - 0.3F * a, 1.0F - 0.08F * a, 1.0F, 1.0F);
						for (int f = 0; f < 6; f++) {
							int[] dn = DIRS[f];
							if (inside(i + dn[0], j + dn[1], k + dn[2])) {
								continue;
							}
							face(vc, pose, i, j, k, f, 0.0F, p.u(), p.v(), color, light);
							if (over) {
								face(vc, pose, i, j, k, f, p.grow(), p.u2(), p.v2(), color, light);
							}
						}
					}
				}
			}
		}

		/** Faces intérieures mises à nu par la brisure (cube parti, ou voisin parti) : de la glace. */
		void ice(VertexConsumer vc, PoseStack.Pose pose, int light) {
			for (int i = 0; i < nx; i++) {
				for (int j = 0; j < ny; j++) {
					for (int k = 0; k < nz; k++) {
						int c = idx(i, j, k);
						for (int f = 0; f < 6; f++) {
							int[] dn = DIRS[f];
							int ni = i + dn[0], nj = j + dn[1], nk = k + dn[2];
							if (!inside(ni, nj, nk) || (!moving[c] && !moving[idx(ni, nj, nk)])) {
								continue;
							}
							iceFace(vc, pose, i, j, k, f, light);
						}
					}
				}
			}
		}

		/** Directions des faces : -x, +x, -y (dessus), +y (dessous), -z (avant), +z (arrière). */
		static final int[][] DIRS = {{-1, 0, 0}, {1, 0, 0}, {0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}};

		/** Coins (logiques, pixels) de la face f du cube (i, j, k), dans l'ordre du dessin. */
		float[][] corners(int i, int j, int k, int f) {
			float x0 = p.x0() + i * cx, x1 = x0 + cx, y0 = p.y0() + j * cy, y1 = y0 + cy, z0 = p.z0() + k * cz, z1 = z0 + cz;
			return switch (f) {
				case 0 -> new float[][] {{x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}, {x0, y1, z0}};
				case 1 -> new float[][] {{x1, y0, z1}, {x1, y0, z0}, {x1, y1, z0}, {x1, y1, z1}};
				case 2 -> new float[][] {{x1, y0, z1}, {x0, y0, z1}, {x0, y0, z0}, {x1, y0, z0}};
				case 3 -> new float[][] {{x1, y1, z0}, {x0, y1, z0}, {x0, y1, z1}, {x1, y1, z1}};
				case 4 -> new float[][] {{x1, y0, z0}, {x0, y0, z0}, {x0, y1, z0}, {x1, y1, z0}};
				default -> new float[][] {{x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}};
			};
		}

		/** Coordonnées de texture (texels du skin 64 x 64) d'un point logique sur la face f, comme le jeu. */
		float[] uv(int f, float x, float y, float z, int u0, int v0) {
			float w = p.w(), h = p.h(), d = p.d();
			float rx = x - p.x0(), ry = y - p.y0(), rz = z - p.z0();
			return switch (f) {
				case 0 -> new float[] {u0 + d - rz, v0 + d + ry};
				case 1 -> new float[] {u0 + d + w + rz, v0 + d + ry};
				case 2 -> new float[] {u0 + d + rx, v0 + (d - rz)};
				case 3 -> new float[] {u0 + d + w + rx, v0 + (d - rz)};
				case 4 -> new float[] {u0 + d + rx, v0 + d + ry};
				default -> new float[] {u0 + 2 * d + 2 * w - rx, v0 + d + ry};
			};
		}

		/** Point logique -> point dessiné : seconde couche agrandie (g), puis mouvement du cube c. */
		Vector3f place(int c, float x, float y, float z, float g) {
			if (g > 0) {
				float pcx = p.x0() + p.w() * 0.5F, pcy = p.y0() + p.h() * 0.5F, pcz = p.z0() + p.d() * 0.5F;
				x = pcx + (x - pcx) * (p.w() + 2 * g) / p.w();
				y = pcy + (y - pcy) * (p.h() + 2 * g) / p.h();
				z = pcz + (z - pcz) * (p.d() + 2 * g) / p.d();
			}
			Vector3f v = new Vector3f(x, y, z);
			if (moving[c]) {
				int i = c / (ny * nz), j = c / nz % ny, k = c % nz;
				Vector3f cen = new Vector3f(p.x0() + (i + 0.5F) * cx, p.y0() + (j + 0.5F) * cy, p.z0() + (k + 0.5F) * cz);
				v.sub(cen);
				rot[c].transform(v);
				v.add(cen).add(off[c]);
			}
			return v;
		}

		void face(VertexConsumer vc, PoseStack.Pose pose, int i, int j, int k, int f, float g, int u0, int v0, int color, int light) {
			int c = idx(i, j, k);
			float[][] q = corners(i, j, k, f);
			Vector3f n = new Vector3f(DIRS[f][0], DIRS[f][1], DIRS[f][2]);
			if (moving[c]) {
				rot[c].transform(n);
			}
			for (float[] pt : q) {
				Vector3f v = place(c, pt[0], pt[1], pt[2], g);
				float[] t = uv(f, pt[0], pt[1], pt[2], u0, v0);
				GuraMesh.v(vc, pose, v.x / 16F, v.y / 16F, v.z / 16F, color, t[0] / 64F, t[1] / 64F, n.x, n.y, n.z, light);
			}
		}

		void iceFace(VertexConsumer vc, PoseStack.Pose pose, int i, int j, int k, int f, int light) {
			int c = idx(i, j, k);
			float[][] q = corners(i, j, k, f);
			Vector3f n = new Vector3f(DIRS[f][0], DIRS[f][1], DIRS[f][2]);
			if (moving[c]) {
				rot[c].transform(n);
			}
			int color = HieMesh.rgb(0.88F, 0.97F, 1.0F, 0.8F);
			int corner = 0;
			for (float[] pt : q) {
				Vector3f v = place(c, pt[0], pt[1], pt[2], 0);
				float u = (corner == 1 || corner == 2) ? 0.25F : 0.0F, w = corner >= 2 ? 0.25F : 0.0F;
				GuraMesh.v(vc, pose, v.x / 16F, v.y / 16F, v.z / 16F, color, u + (i * 0.13F + k * 0.07F), w + j * 0.11F, n.x, n.y, n.z, light);
				corner++;
			}
		}
	}
}
