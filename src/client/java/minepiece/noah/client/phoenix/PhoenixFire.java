package minepiece.noah.client.phoenix;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Feu bleu du phénix V2, SIMULÉ dans Blender (Mantaflow, tools/blender/make_phoenix_fire.py) :
 *  - flames.png : la même flamme qui brûle en boucle, en trois couleurs côte à côte (cyan | doré | mêlé), 32 images de
 *    128 x 256 chacune ; une flamme est posée sur un axe (base -> pointe) et tournée vers la caméra autour de cet axe ;
 *  - explosion.png : boule de feu bleue à cœur doré qui gonfle et se dissipe, 32 images de 256 x 256, face caméra ;
 *  - lueurs additives (rendu « lightning »).
 * Tout est collecté puis envoyé trié du plus loin au plus près (ces rendus translucides écrivent la profondeur).
 * Fonctionne dans n'importe quel repère : celui du monde (relatif à la caméra) ou celui du joueur (couche de rendu).
 */
public final class PhoenixFire {
	public static final Identifier FLAMES = MinePiece.id("textures/fx/phoenix/v2/flames.png");
	public static final Identifier EXPLOSION = MinePiece.id("textures/fx/phoenix/v2/explosion.png");
	/** Grain doux du corps (passe de base des maillages) et feu qui défile (passe émissive). */
	public static final Identifier BODY = MinePiece.id("textures/fx/phoenix/v2/body.png");
	public static final Identifier SCROLL = MinePiece.id("textures/fx/phoenix/v2/scroll.png");

	public static final int CYAN = 0, GOLD = 1, MIXED = 2;
	public static final int RGB_CYAN = 0x6FD8FF, RGB_GOLD = 0xFFC860, RGB_WHITE = 0xD8F6FF;

	private PhoenixFire() {}

	interface Geometry {
		void emit(PoseStack.Pose pose, VertexConsumer vc);
	}

	private record Item(float dist, Geometry g) {}

	private record Glow(Vector3f c, float size, int argb) {}

	public static float sm(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}

	public static float hash(int n) {
		n = (n << 13) ^ n;
		return ((n * (n * n * 15731 + 789221) + 1376312589) & 0x7FFFFFFF) / 2147483647.0F;
	}

	public static int argb(float a, int rgb) {
		return Mth.clamp((int) (a * 255.0F), 0, 255) << 24 | (rgb & 0xFFFFFF);
	}

	/** Toutes les flammes, explosions et lueurs d'une image, dans un même repère. */
	public static final class Batch {
		private final Matrix4f toView;
		private final Vector3f cam;
		/** Rotation de la caméra exprimée dans le repère local (cartes face caméra) et dans le repère de rendu (lueurs). */
		private final Quaternionf camLocal, camView;
		/** Le haut du monde dans le repère local. */
		public final Vector3f up;
		public float time;
		/** Distance (blocs) sous laquelle tout s'efface (lanceur au cœur de son propre effet). */
		public float nearFade = 0.0F;
		private final List<Item> flames = new ArrayList<>();
		private final List<Item> explosions = new ArrayList<>();
		private final List<Glow> glows = new ArrayList<>();

		/**
		 * @param toView  repère local -> repère de rendu (relatif à la caméra) : la matrice de la pile au moment du rendu
		 * @param camView rotation de la caméra (repère du monde)
		 */
		public Batch(Matrix4f toView, Quaternionf camView, float time) {
			this.toView = new Matrix4f(toView);
			this.cam = new Matrix4f(toView).invert().transformPosition(new Vector3f());
			Quaternionf r = this.toView.getNormalizedRotation(new Quaternionf());
			this.camLocal = new Quaternionf(r).conjugate().mul(camView);
			this.camView = new Quaternionf(camView);
			this.up = new Quaternionf(r).conjugate().transform(new Vector3f(0, 1, 0));
			this.time = time;
		}

		private float dist(Vector3f p) {
			return toView.transformPosition(new Vector3f(p)).length();
		}

		/** Échelle locale -> blocs (couche de rendu du joueur : 1 ; matrice du monde : 1). */
		private float near(Vector3f c, float size) {
			float d = dist(c);
			float k = Mth.clamp((d / Math.max(0.05F, size) - 0.6F), 0.0F, 1.0F) * sm((d - 0.9F) / 2.5F);
			if (nearFade > 0) {
				k *= sm((d - nearFade * 0.5F) / Math.max(0.1F, nearFade));
			}
			return k;
		}

		/**
		 * Flamme simulée de base vers base + axis (normalisé) * h, largeur h / 2, couleur type (CYAN, GOLD, MIXED), graine
		 * seed (décale l'image et retourne la flamme une fois sur deux), opacité a.
		 */
		public void flame(Vector3f base, Vector3f axis, float h, int type, int seed, float a) {
			if (h <= 0.01F || a <= 0.02F || axis.lengthSquared() < 1.0E-10F) {
				return;
			}
			Vector3f ax = new Vector3f(axis).normalize();
			float k = near(new Vector3f(ax).mul(h * 0.5F).add(base), h * 0.5F);
			if (k <= 0.05F) {
				return;
			}
			h *= k;
			int fr = Math.floorMod((int) (time * 0.9F) + seed * 7, 32);
			int col = Mth.clamp(type, 0, 2) * 8 + fr % 8;
			float u0 = col / 24.0F, u1 = (col + 1) / 24.0F, v0 = (fr / 8) / 4.0F, v1 = v0 + 0.25F;
			if ((seed & 1) == 1) {
				float tu = u0;
				u0 = u1;
				u1 = tu;
			}
			// la flamme naît (fondu) vers 14 % du bas de l'image : la planche descend d'autant
			float H = h * 1.15F;
			Vector3f b0 = new Vector3f(ax).mul(-H * 0.14F).add(base);
			Vector3f mid = new Vector3f(ax).mul(H * 0.5F).add(b0);
			Vector3f side = new Vector3f(ax).cross(new Vector3f(mid).sub(cam));
			if (side.lengthSquared() < 1.0E-10F) {
				side = new Vector3f(ax).cross(Math.abs(ax.y) < 0.9F ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0));
			}
			side.normalize().mul(H * 0.25F);
			Vector3f q0 = new Vector3f(b0).sub(side), q1 = new Vector3f(b0).add(side);
			Vector3f top = new Vector3f(ax).mul(H).add(b0);
			Vector3f q2 = new Vector3f(top).add(side), q3 = new Vector3f(top).sub(side);
			int color = argb(a, 0xFFFFFF);
			float fu0 = u0, fu1 = u1;
			flames.add(new Item(dist(mid), (pose, vc) -> quad(vc, pose, q0, q1, q2, q3, color, fu0, v1, fu1, v1, fu1, v0, fu0, v0)));
		}

		/** Explosion simulée : image frame (0..31), face caméra, demi-taille size, tournée de roll. */
		public void explosion(Vector3f c, float size, float a, float roll, int frame) {
			if (size <= 0.01F || a <= 0.02F) {
				return;
			}
			float k = near(c, size);
			if (k <= 0.05F) {
				return;
			}
			float sz = size * k;
			int fr = Mth.clamp(frame, 0, 31);
			float u0 = (fr % 8) / 8.0F, v0 = (fr / 8) / 4.0F;
			float[] uv = {u0, v0, u0 + 0.125F, v0 + 0.25F};
			Vector3f cc = new Vector3f(c);
			int color = argb(a, 0xFFFFFF);
			Quaternionf rot = camLocal;
			explosions.add(new Item(dist(cc), (pose, vc) -> facing(vc, pose, cc, sz, color, rot, roll, uv)));
		}

		/** Lueur additive face caméra. */
		public void glow(Vector3f c, float size, int rgb, float intensity) {
			if (intensity <= 0.01F || size <= 0.01F) {
				return;
			}
			float d = dist(c);
			if (d < size * 0.7F) {
				intensity *= sm(d / (size * 0.7F));
			}
			if (nearFade > 0) {
				intensity *= sm((d - nearFade * 0.5F) / Math.max(0.1F, nearFade));
			}
			if (intensity > 0.01F) {
				glows.add(new Glow(new Vector3f(c), size, argb(Math.min(1.0F, intensity), rgb)));
			}
		}

		// -------------------------------------------------------------- formes composées

		/** Couronne de flammes sur une sphère (points répartis), qui montent (lift) en partant vers l'extérieur. */
		public void corona(Vector3f c, float R, int count, float h, int type, int seed, float a, float lift) {
			for (int i = 0; i < count; i++) {
				float y = 1.0F - 2.0F * (i + 0.5F) / count;
				float r = (float) Math.sqrt(Math.max(0.0F, 1.0F - y * y));
				float th = i * 2.39996F + seed;
				Vector3f n = new Vector3f(Mth.cos(th) * r, y, Mth.sin(th) * r);
				Vector3f base = new Vector3f(n).mul(R).add(c);
				Vector3f axis = new Vector3f(n).add(new Vector3f(up).mul(lift));
				float hh = h * (0.7F + 0.6F * hash(seed + i * 31));
				flame(base, axis, hh, type == -1 ? (i % 3 == 0 ? GOLD : i % 3 == 1 ? MIXED : CYAN) : type, seed + i, a);
			}
		}

		/** Cercle de flammes dans le plan perpendiculaire à normal (rayon r), penchées vers l'extérieur de tilt. */
		public void ring(Vector3f c, Vector3f normal, float r, int count, float h, int type, int seed, float a, float tilt, float spin) {
			Vector3f n = new Vector3f(normal).normalize();
			Vector3f e1 = new Vector3f(), e2 = new Vector3f();
			basis(n, e1, e2);
			for (int i = 0; i < count; i++) {
				float th = i * Mth.TWO_PI / count + spin;
				Vector3f rad = new Vector3f(e1).mul(Mth.cos(th)).add(new Vector3f(e2).mul(Mth.sin(th)));
				Vector3f base = new Vector3f(rad).mul(r).add(c);
				Vector3f axis = new Vector3f(n).add(new Vector3f(rad).mul(tilt));
				float hh = h * (0.75F + 0.5F * hash(seed + i * 17));
				flame(base, axis, hh, type == -1 ? (i % 3 == 0 ? GOLD : CYAN) : type, seed + i * 3, a);
			}
		}

		/** Jet de flammes le long d'un segment (traînée) : de head vers tail, taille et opacité décroissantes. */
		public void stream(Vector3f head, Vector3f dir, float len, int count, float h, int type, int seed, float a) {
			Vector3f d = new Vector3f(dir).normalize();
			for (int i = 0; i < count; i++) {
				float s = (i + 0.3F * hash(seed + i)) / count;
				Vector3f base = new Vector3f(d).mul(len * s).add(head);
				float k = 1.0F - s;
				flame(base, d, h * (0.45F + 0.55F * k), type == -1 ? (i % 3 == 1 ? GOLD : CYAN) : type, seed + i * 5, a * (0.35F + 0.65F * k));
			}
		}

		/** Envoie tout (explosions puis flammes, triées, puis lueurs). */
		public void flush(PoseStack ps, OrderedSubmitNodeCollector fire, OrderedSubmitNodeCollector glow) {
			submit(ps, fire, explosions, EXPLOSION);
			submit(ps, fire, flames, FLAMES);
			if (!glows.isEmpty()) {
				final List<Glow> list = new ArrayList<>(glows);
				final Quaternionf rot = camView;
				glow.submitCustomGeometry(ps, RenderTypes.lightning(), (pose, vc) -> {
					for (Glow g : list) {
						glowFan(vc, pose, g.c(), g.size(), g.argb(), rot);
					}
				});
				glows.clear();
			}
		}

		public boolean empty() {
			return flames.isEmpty() && explosions.isEmpty() && glows.isEmpty();
		}

		private static void submit(PoseStack ps, OrderedSubmitNodeCollector col, List<Item> src, Identifier tex) {
			if (src.isEmpty()) {
				return;
			}
			src.sort((x, y) -> Float.compare(y.dist(), x.dist()));
			final List<Item> list = new ArrayList<>(src);
			col.submitCustomGeometry(ps, RenderTypes.entityTranslucentEmissive(tex), (pose, vc) -> {
				for (Item it : list) {
					it.g().emit(pose, vc);
				}
			});
			src.clear();
		}
	}

	// ------------------------------------------------------------------ primitives

	public static void basis(Vector3f n, Vector3f a, Vector3f b) {
		Vector3f ref = Math.abs(n.y) < 0.9F ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
		a.set(ref).cross(n).normalize();
		b.set(n).cross(a).normalize();
	}

	private static void vtx(VertexConsumer vc, PoseStack.Pose pose, Vector3f p, int color, float u, float v) {
		vc.addVertex(pose, p.x, p.y, p.z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(0.0F, 1.0F, 0.0F);
	}

	/** Quadrilatère écrit avec sa face avant tournée vers la caméra (l'envers d'une face serait éclairé par en dessous). */
	static void quad(VertexConsumer vc, PoseStack.Pose pose, Vector3f a, Vector3f b, Vector3f c, Vector3f d, int color, float ua, float va,
			float ub, float vb, float uc, float vcc, float ud, float vd) {
		Vector3f wa = pose.pose().transformPosition(new Vector3f(a));
		Vector3f wb = pose.pose().transformPosition(new Vector3f(b)).sub(wa);
		Vector3f wc = pose.pose().transformPosition(new Vector3f(c)).sub(wa);
		if (wb.cross(wc).dot(wa) > 0.0F) {
			vtx(vc, pose, d, color, ud, vd);
			vtx(vc, pose, c, color, uc, vcc);
			vtx(vc, pose, b, color, ub, vb);
			vtx(vc, pose, a, color, ua, va);
			return;
		}
		vtx(vc, pose, a, color, ua, va);
		vtx(vc, pose, b, color, ub, vb);
		vtx(vc, pose, c, color, uc, vcc);
		vtx(vc, pose, d, color, ud, vd);
	}

	/** Carré face caméra (rotation de la caméra dans le repère local), rectangle uv = {u0, v0, u1, v1}. */
	static void facing(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float size, int color, Quaternionf camera, float roll, float[] uv) {
		float cr = Mth.cos(roll), sr = Mth.sin(roll);
		float[][] corners = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
		float[][] t = {{uv[0], uv[3]}, {uv[2], uv[3]}, {uv[2], uv[1]}, {uv[0], uv[1]}};
		Vector3f[] p = new Vector3f[4];
		for (int k = 0; k < 4; k++) {
			float x = corners[k][0] * size, y = corners[k][1] * size;
			p[k] = new Vector3f(x * cr - y * sr, x * sr + y * cr, 0.0F).rotate(camera).add(c);
		}
		quad(vc, pose, p[0], p[1], p[2], p[3], color, t[0][0], t[0][1], t[1][0], t[1][1], t[2][0], t[2][1], t[3][0], t[3][1]);
	}

	/** Lueur additive (rendu « lightning », sans texture) : position passée dans le repère de rendu, disque face caméra. */
	static void glowFan(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float size, int argb, Quaternionf camera) {
		Vector3f w = pose.pose().transformPosition(new Vector3f(c));
		float s = size * pose.pose().getScale(new Vector3f()).x;
		float a = (argb >>> 24) / 255.0F;
		int rgb = argb & 0xFFFFFF;
		int cCenter = argb(a, rgb), cMid = argb(a * 0.42F, rgb), cOut = argb(a * 0.12F, rgb), cEdge = argb(0.0F, rgb);
		int seg = 24;
		Vector3f[] mid = new Vector3f[seg + 1], out = new Vector3f[seg + 1], edge = new Vector3f[seg + 1];
		for (int i = 0; i <= seg; i++) {
			float ang = i * Mth.TWO_PI / seg;
			Vector3f o = new Vector3f(Mth.cos(ang), Mth.sin(ang), 0.0F).rotate(camera);
			mid[i] = new Vector3f(o).mul(s * 0.28F).add(w);
			out[i] = new Vector3f(o).mul(s * 0.6F).add(w);
			edge[i] = new Vector3f(o).mul(s).add(w);
		}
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
}
