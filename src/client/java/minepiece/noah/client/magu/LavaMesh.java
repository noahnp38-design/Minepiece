package minepiece.noah.client.magu;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import minepiece.noah.client.gura.GuraMesh;
import net.minecraft.resources.Identifier;

/**
 * Lave en fusion dessinée à la volée (corps Logia, coulées, gouttes) : des pavés dont la texture de lave (lava_flow) défile
 * vers le bas, et une passe additive (lava_hot) qui fait briller les filets les plus chauds. Réutilisable par toutes les
 * techniques : bras transformé, ouverture Logia, flaques.
 *  - box : pavé de lave (blocs), texture qui coule le long de -Y du repère ;
 *  - drip : goutte pendante (repère aligné sur la gravité, Y vers le haut) qui s'étire, grossit, se détache et tombe ;
 *  - decal : tache de lave (lava_patch) posée à plat sur une face, découpée au bord de la face.
 */
final class LavaMesh {
	static final Identifier FLOW = MinePiece.id("textures/fx/magu/lava_flow.png");
	static final Identifier HOT = MinePiece.id("textures/fx/magu/lava_hot.png");
	static final Identifier PATCH = MinePiece.id("textures/fx/magu/lava_patch.png");
	static final int FULL = GuraMesh.FULL_BRIGHT;
	/** Texels de lava_flow par bloc (la texture fait 32 x 128, deux moitiés identiques de 64 en v). */
	private static final float TEX_U = 24.0F / 32.0F, TEX_V = 24.0F / 128.0F;

	private LavaMesh() {}

	/** Décalage de défilement (0..0,5) : le motif descend de speed moitiés de texture par seconde. */
	static float scroll(float time, float speed) {
		float f = time * speed;
		return 0.5F - (f - (float) Math.floor(f)) * 0.5F;
	}

	/**
	 * Pavé [x0, x1] x [y0, y1] x [z0, z1] (unités du repère courant, scale : texels de lave par unité / 24 par bloc). La
	 * texture descend le long de -Y (le haut du pavé est y1) ; u0 décale le motif d'un pavé à l'autre.
	 */
	static void box(VertexConsumer vc, PoseStack.Pose p, float x0, float y0, float z0, float x1, float y1, float z1, float u0, float v0,
			float scale, int color, int light) {
		float su = TEX_U * scale, sv = TEX_V * scale;
		float vh = Math.min(0.5F, (y1 - y0) * sv);
		float va = v0, vb = v0 + vh;
		float wx = (x1 - x0) * su, wz = (z1 - z0) * su;
		// faces verticales : v descend avec y
		quad(vc, p, color, light, 0, 0, -1, x1, y1, z0, u0, va, x0, y1, z0, u0 + wx, va, x0, y0, z0, u0 + wx, vb, x1, y0, z0, u0, vb);
		quad(vc, p, color, light, 0, 0, 1, x0, y1, z1, u0 + 0.13F, va, x1, y1, z1, u0 + 0.13F + wx, va, x1, y0, z1, u0 + 0.13F + wx, vb, x0, y0, z1,
				u0 + 0.13F, vb);
		quad(vc, p, color, light, -1, 0, 0, x0, y1, z0, u0 + 0.27F, va, x0, y1, z1, u0 + 0.27F + wz, va, x0, y0, z1, u0 + 0.27F + wz, vb, x0, y0, z0,
				u0 + 0.27F, vb);
		quad(vc, p, color, light, 1, 0, 0, x1, y1, z1, u0 + 0.41F, va, x1, y1, z0, u0 + 0.41F + wz, va, x1, y0, z0, u0 + 0.41F + wz, vb, x1, y0, z1,
				u0 + 0.41F, vb);
		// dessus / dessous : un morceau de la même lave
		float hv = Math.min(0.5F, (z1 - z0) * sv);
		quad(vc, p, color, light, 0, 1, 0, x0, y1, z0, u0, v0, x1, y1, z0, u0 + wx, v0, x1, y1, z1, u0 + wx, v0 + hv, x0, y1, z1, u0, v0 + hv);
		quad(vc, p, color, light, 0, -1, 0, x0, y0, z1, u0 + 0.2F, v0, x1, y0, z1, u0 + 0.2F + wx, v0, x1, y0, z0, u0 + 0.2F + wx, v0 + hv, x0, y0,
				z0, u0 + 0.2F, v0 + hv);
	}

	/**
	 * Goutte pendante sous (x, y, z), repère aligné sur la gravité (Y vers le haut, blocs) : le col s'étire et s'amincit,
	 * la goutte au bout grossit (phase 0 -> 0,72), se détache et tombe (0,72 -> 1) pendant que le col remonte.
	 * @param w     largeur du col au départ
	 * @param len   longueur du col étiré
	 * @param phase avancement du cycle (0..1)
	 * @param k     taille (0 : rien, 1 : complète) pour faire apparaître / disparaître la goutte
	 */
	static void drip(VertexConsumer vc, PoseStack.Pose p, float x, float y, float z, float w, float len, float phase, float k, float u0,
			float v0, int color) {
		if (k <= 0.02F) {
			return;
		}
		w *= k;
		len *= k;
		float grow = phase < 0.72F ? 1.0F - (1.0F - phase / 0.72F) * (1.0F - phase / 0.72F) : 1.0F;
		float d = phase < 0.72F ? 0.0F : (phase - 0.72F) / 0.28F;
		float l = len * (0.25F + 0.75F * grow) * (1.0F - 0.55F * d);
		float bulb = w * (0.75F + 0.55F * grow) * (1.0F - 0.3F * d);
		float s = 1.0F;
		// col : trois tronçons de plus en plus fins, le haut rentre un peu dans le bras
		float h = w * 0.5F;
		box(vc, p, x - h, y - l * 0.38F, z - h, x + h, y + w * 0.35F, z + h, u0, v0, s, color, FULL);
		h = w * 0.36F;
		box(vc, p, x - h, y - l * 0.72F, z - h, x + h, y - l * 0.38F, z + h, u0 + 0.05F, v0, s, color, FULL);
		h = w * 0.25F;
		box(vc, p, x - h, y - l, z - h, x + h, y - l * 0.72F, z + h, u0 + 0.1F, v0, s, color, FULL);
		// la goutte : accrochée au bout du col, puis en chute libre
		float fall = d * d * (len * 2.6F + 0.35F);
		float by = d <= 0 ? y - l - bulb * 0.45F : y - len - bulb * 0.45F - fall;
		if (d < 0.97F) {
			float b = bulb * 0.5F;
			box(vc, p, x - b, by - b, z - b, x + b, by + b * 0.9F, z + b, u0 + 0.3F, v0, s, color, FULL);
		}
	}

	/**
	 * Tache de lava_patch sur un plan z constant (repère de la partie, pixels), centrée sur la flaque (hx, hy), rayon du
	 * disque r ; les coulures de la texture descendent vers +Y. Découpée au rectangle [fx0, fx1] x [fy0, fy1].
	 */
	static void decal(VertexConsumer vc, PoseStack.Pose p, float hx, float hy, float z, float r, float fx0, float fx1, float fy0, float fy1,
			boolean mirror, int color, int light, float nz) {
		float k = r / 17.0F;   // pixels du modèle par texel de la texture (disque de rayon 17 texels)
		float x0 = Math.max(fx0, hx - 31.5F * k), x1 = Math.min(fx1, hx + 32.5F * k);
		float y0 = Math.max(fy0, hy - 26.0F * k), y1 = Math.min(fy1, hy + 38.0F * k);
		if (x1 <= x0 || y1 <= y0) {
			return;
		}
		float ua = (x0 - hx) / k + 31.5F, ub = (x1 - hx) / k + 31.5F;
		if (mirror) {
			ua = 63.0F - ua;
			ub = 63.0F - ub;
		}
		float va = (y0 - hy) / k + 26.0F, vb = (y1 - hy) / k + 26.0F;
		quad(vc, p, color, light, 0, 0, nz, x0 / 16F, y0 / 16F, z / 16F, ua / 64F, va / 64F, x1 / 16F, y0 / 16F, z / 16F, ub / 64F, va / 64F,
				x1 / 16F, y1 / 16F, z / 16F, ub / 64F, vb / 64F, x0 / 16F, y1 / 16F, z / 16F, ua / 64F, vb / 64F);
	}

	static void quad(VertexConsumer vc, PoseStack.Pose p, int color, int light, float nx, float ny, float nz, float ax, float ay, float az,
			float au, float av, float bx, float by, float bz, float bu, float bv, float cx, float cy, float cz, float cu, float cv, float dx,
			float dy, float dz, float du, float dv) {
		GuraMesh.v(vc, p, ax, ay, az, color, au, av, nx, ny, nz, light);
		GuraMesh.v(vc, p, bx, by, bz, color, bu, bv, nx, ny, nz, light);
		GuraMesh.v(vc, p, cx, cy, cz, color, cu, cv, nx, ny, nz, light);
		GuraMesh.v(vc, p, dx, dy, dz, color, du, dv, nx, ny, nz, light);
	}
}
