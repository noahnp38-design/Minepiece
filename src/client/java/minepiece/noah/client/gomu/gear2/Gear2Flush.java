package minepiece.noah.client.gomu.gear2;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import com.mojang.blaze3d.platform.NativeImage;
import minepiece.noah.MinePiece;
import minepiece.noah.client.gomu.GomuFx;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;

/**
 * Peau échauffée du Gear Second, à partir de la VRAIE peau du joueur : copie de sa texture où seuls les pixels de peau
 * (teinte chaude, saturation et luminosité modérées) sont gardés, rosis (rouge un peu relevé, vert et bleu baissés : les
 * détails restent), le reste transparent. Dessinée par-dessus le joueur avec une opacité = chaleur (Gear2 : montée
 * pendant le passage, battement léger, baisse progressive à la désactivation) : vêtements et détails intacts.
 * Si la détection n'est pas fiable (presque aucun pixel de peau, ou presque tous), toute la peau est très légèrement
 * rosie à la place (teinte globale discrète). Si les pixels de la texture sont inaccessibles : voile rose très léger.
 * Une texture par peau, créée à la première utilisation.
 */
public final class Gear2Flush {
	/** Texture rosie, couleur à appliquer, opacité maximale. */
	public record Entry(Identifier id, int color, float maxAlpha) {}

	private static final Map<Identifier, Entry> CACHE = new HashMap<>();
	private static int count;

	private Gear2Flush() {}

	public static Entry get(Identifier skin) {
		Entry e = CACHE.get(skin);
		if (e == null) {
			e = build(skin);
			CACHE.put(skin, e);
		}
		return e;
	}

	private static Entry build(Identifier skin) {
		Minecraft mc = Minecraft.getInstance();
		NativeImage src = null;
		boolean owned = false;
		try {
			AbstractTexture tex = mc.getTextureManager().getTexture(skin);
			if (tex instanceof DynamicTexture dt && dt.getPixels() != null) {
				src = dt.getPixels();   // peau téléchargée : les pixels restent en mémoire
			} else {
				Optional<Resource> res = mc.getResourceManager().getResource(skin);
				if (res.isPresent()) {
					try (InputStream in = res.get().open()) {
						src = NativeImage.read(in);
						owned = true;
					}
				}
			}
		} catch (Exception ex) {
			MinePiece.LOGGER.debug("Gear Second : peau {} illisible, voile rose léger.", skin, ex);
		}
		if (src == null) {
			return new Entry(GomuFx.WHITE, 0xFF7088, 0.16F);
		}
		try {
			int w = src.getWidth(), h = src.getHeight(), opaque = 0, skinPx = 0;
			boolean[] isSkin = new boolean[w * h];
			for (int y = 0; y < h; y++)
				for (int x = 0; x < w; x++) {
					int c = src.getPixel(x, y);
					if ((c >>> 24) < 128) {
						continue;
					}
					opaque++;
					if (skinTone(c)) {
						isSkin[y * w + x] = true;
						skinPx++;
					}
				}
			float frac = opaque == 0 ? 0 : skinPx / (float) opaque;
			boolean reliable = frac >= 0.03F && frac <= 0.6F;
			NativeImage out = new NativeImage(w, h, true);
			for (int y = 0; y < h; y++)
				for (int x = 0; x < w; x++) {
					int c = src.getPixel(x, y);
					if ((c >>> 24) < 128 || (reliable && !isSkin[y * w + x])) {
						continue;
					}
					int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
					int nr, ng, nb;
					if (reliable) {
						nr = Math.min(255, (int) (r * 1.06F + 34));
						ng = (int) (g * 0.66F);
						nb = (int) (b * 0.78F);
					} else {
						nr = Math.min(255, (int) (r + 22));
						ng = (int) (g * 0.8F);
						nb = (int) (b * 0.86F);
					}
					out.setPixel(x, y, 0xFF000000 | nr << 16 | ng << 8 | nb);
				}
			Identifier id = MinePiece.id("gear2_flush/" + (count++));
			mc.getTextureManager().register(id, new DynamicTexture(() -> "minepiece gear2 flush " + skin, out));
			MinePiece.LOGGER.debug("Gear Second : peau {} -> {} ({} % de pixels de peau, {}).", skin, id, (int) (frac * 100),
					reliable ? "zones de peau" : "teinte globale");
			return new Entry(id, 0xFFFFFF, reliable ? 0.85F : 0.5F);
		} finally {
			if (owned) {
				src.close();
			}
		}
	}

	/** Pixel couleur de peau ? (teinte chaude orangée, ni trop terne ni trop saturée, ni trop sombre) */
	static boolean skinTone(int c) {
		int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
		int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
		if (max < 82 || r != max || r - b < 22) {
			return false;
		}
		float v = max / 255.0F, sat = (max - min) / (float) max;
		float hue = 60.0F * (g - b) / (float) Math.max(1, max - min);   // r est le max : teinte entre -60 et 60 degrés
		return hue >= 4.0F && hue <= 50.0F && sat >= 0.12F && sat <= 0.68F && v >= 0.33F;
	}

	public static void clear() {
		Minecraft mc = Minecraft.getInstance();
		for (Entry e : CACHE.values()) {
			if (!e.id().equals(GomuFx.WHITE)) {
				mc.getTextureManager().release(e.id());
			}
		}
		CACHE.clear();
	}
}
