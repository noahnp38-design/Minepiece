package minepiece.noah.client.buki;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Buki Buki no Mi : la Buki-morphose, d'après l'anime (Baby 5 dont les bras deviennent des lames) : pendant qu'une partie
 * du corps se change en arme, elle devient une masse blanche lumineuse aux ombres bleu pâle (BukiMesh.emit avec whiten),
 * enroulée de rubans blancs qui tournent en spirale autour d'elle, se croisent et se détachent au bout ; puis l'arme se
 * solidifie et les rubans s'effacent. Même chose à l'envers quand l'arme redevient le corps.
 * Les rubans sont dessinés dans le repère de la partie (axe +Y), en RenderTypes.eyes(BukiMesh.WHITE) (translucide).
 */
final class BukiMorph {
	private BukiMorph() {}

	/**
	 * Rubans en spirale autour de l'axe +Y du repère m, de y0 à y1 (ils dépassent un peu au bout, où ils s'écartent),
	 * rayon r, largeur des rubans w, intensité k (0..1), time en ticks (rotation).
	 */
	static void ribbons(VertexConsumer vc, Matrix4f m, float y0, float y1, float r, float w, float k, float time, int strands) {
		if (k <= 0.01F) {
			return;
		}
		int seg = 30;
		float ext = 1.3F;
		for (int i = 0; i < strands; i++) {
			float phase = i * Mth.TWO_PI / strands + i * 0.9F;
			float turns = 1.35F + 0.35F * (i % 3);
			float dir = i % 3 == 2 ? -1.0F : 1.0F;      // un ruban sur trois tourne à l'envers : ils se croisent
			float spin = time * 0.42F * dir;
			Vector3f pa = null, pb = null;
			float palpha = 0;
			for (int s = 0; s <= seg; s++) {
				float u = s / (float) seg * ext;
				float flare = u > 1 ? (u - 1) / (ext - 1) : 0;     // bout libre qui se détache
				float y = y0 + (y1 - y0) * Math.min(u, 1.0F) + (y1 - y0) * 0.12F * flare;
				float rr = r * (0.92F + 0.16F * Mth.sin(u * 8.0F + i * 2.1F)) * (1.0F + 1.6F * flare * flare) * (0.75F + 0.25F * k);
				float ang = phase + dir * u * turns * Mth.TWO_PI + spin;
				float x = Mth.cos(ang) * rr, z = Mth.sin(ang) * rr;
				float ww = w * (1.0F - 0.65F * flare) * (0.85F + 0.15F * Mth.sin(u * 5.0F + i));
				Vector3f a = m.transformPosition(x, y, z, new Vector3f());
				Vector3f b = m.transformPosition(x, y + ww, z, new Vector3f());
				float alpha = k * Math.min(1.0F, u / 0.08F) * (1.0F - flare * 0.85F);
				if (pa != null) {
					int ca0 = BukiFx.argb(palpha * 0.95F, 0xFFFFFF), cb0 = BukiFx.argb(palpha * 0.8F, 0xC4D8F0);
					int ca1 = BukiFx.argb(alpha * 0.95F, 0xFFFFFF), cb1 = BukiFx.argb(alpha * 0.8F, 0xC4D8F0);
					BukiFx.quad(vc, pa, a, b, pb, ca0, ca1, cb1, cb0, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F);
				}
				pa = a;
				pb = b;
				palpha = alpha;
			}
		}
	}

	/** Lueur blanche douce autour de la partie qui se transforme (texture BukiFx.GLOW), centrée en (0, y, 0) du repère m. */
	static void glow(VertexConsumer vc, Matrix4f m, float y, float size, float k) {
		if (k <= 0.01F) {
			return;
		}
		Vector3f c = m.transformPosition(0, y, 0, new Vector3f());
		Vector3f[] ax = BukiFx.axes(c, 0.4F);
		BukiFx.sprite(vc, c, ax[0].mul(size), ax[1].mul(size), BukiFx.argb(0.55F * k, 0xEAF2FF));
	}
}
