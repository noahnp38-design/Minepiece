package minepiece.noah.client.yami;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import com.mojang.blaze3d.platform.NativeImage;
import minepiece.noah.MinePiece;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;

/**
 * Bras droit changé en ténèbres (Yami Yami no Mi, coup de poing du Kurouzu), calculé DANS le skin du joueur, comme la
 * peau durcie du Haki de l'Armement : une copie du skin dont seules les faces du bras droit (couche de base et seconde
 * couche) sont repeintes. Mêmes cubes, mêmes UV, mêmes animations, en 3e personne comme en 1re personne.
 *
 * Style des ténèbres de l'animé : noir d'encre parsemé de grain gris en pointillé, plus dense sur le front qui monte ;
 * la seconde couche devient une surface noire granuleuse, trouée (relief irrégulier, comme des flammes figées).
 * Images : COVER niveaux de recouvrement (du poing vers l'épaule, front irrégulier) + FLICKER images du bras entier dont
 * le grain bouge (le bras « brûle » de ténèbres). Créées à la demande, libérées après 60 s sans usage.
 *
 * Mode « corps entier » (Tornade des Ténèbres, effet Logia) : tout le corps se change en ténèbres par taches qui s'étendent
 * puis bougent (le skin n'apparaît plus que par endroits, la tête un peu moins couverte) ; mêmes images à la demande.
 */
public final class YamiArmSkin {
	/** Niveaux de recouvrement (le dernier = bras entier). */
	public static final int COVER = 10;
	/** Images du bras entier (le grain scintille). */
	public static final int FLICKER = 3;
	private static final long KEEP_MS = 60_000L;
	private static final long RETRY_MS = 3_000L;
	private static final int BLACK = 0x0A0A0D, SHADE = 0x17171B, GRAIN = 0x2E2E34, GRAIN_LIGHT = 0x4C4C55;

	private record Key(Identifier skin, boolean slim, boolean body) {}

	private static final Map<Key, Entry> CACHE = new HashMap<>();
	private static int serial;

	private YamiArmSkin() {}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.level != null && mc.level.getGameTime() % 200 == 0) {
				cleanup(false);
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> mc.execute(() -> cleanup(true)));
	}

	/**
	 * Texture du skin avec le bras droit recouvert à "cover" (0..1) ; flick : image du scintillement (bras entier).
	 * Renvoie le skin d'origine si cover ≈ 0 ou si le skin n'a pas pu être lu.
	 */
	public static Identifier texture(Identifier skin, boolean slim, float cover, int flick) {
		return texture(skin, slim, false, cover, flick);
	}

	/** Corps entier changé en ténèbres (effet Logia de la Tornade des Ténèbres) à "cover" (0..1). */
	public static Identifier bodyTexture(Identifier skin, boolean slim, float cover, int flick) {
		return texture(skin, slim, true, cover, flick);
	}

	private static Identifier texture(Identifier skin, boolean slim, boolean body, float cover, int flick) {
		int level = Math.min(COVER, Math.round(cover * COVER));
		if (level <= 0 || skin == null) {
			return skin;
		}
		Key key = new Key(skin, slim, body);
		Entry e = CACHE.computeIfAbsent(key, k -> new Entry(k, ++serial));
		long now = Util.getMillis();
		e.lastUse = now;
		if (e.src == null && !e.tryInit(now)) {
			return skin;
		}
		int f = level < COVER ? level - 1 : COVER - 1 + Math.floorMod(flick, FLICKER);
		return e.frame(f, level);
	}

	static void cleanup(boolean all) {
		long now = Util.getMillis();
		Iterator<Entry> it = CACHE.values().iterator();
		while (it.hasNext()) {
			Entry e = it.next();
			if (all || now - e.lastUse > KEEP_MS) {
				e.release();
				it.remove();
			}
		}
	}

	private static float hash(int x, int y, int s) {
		long h = x * 374761393L + y * 668265263L + s * 2246822519L;
		h = (h ^ (h >>> 13)) * 1274126177L;
		return ((h ^ (h >>> 16)) & 0xFFFF) / 65535.0F;
	}

	private static final class Entry {
		final Key key;
		final int id;
		long lastUse;
		long failedAt = -RETRY_MS;
		NativeImage src;
		int scale;
		final Identifier[] frames = new Identifier[COVER - 1 + FLICKER];

		Entry(Key key, int id) {
			this.key = key;
			this.id = id;
		}

		boolean tryInit(long now) {
			if (now - failedAt < RETRY_MS) {
				return false;
			}
			try {
				NativeImage img = read(key.skin());
				if (img == null || img.getWidth() < 64 || img.getWidth() % 64 != 0 || img.getHeight() != img.getWidth()) {
					if (img != null) {
						img.close();
					}
					failedAt = now;
					return false;
				}
				src = img;
				scale = img.getWidth() / 64;
				return true;
			} catch (Exception ex) {
				MinePiece.LOGGER.warn("Skin illisible pour le bras de ténèbres : {}", key.skin(), ex);
				failedAt = now;
				return false;
			}
		}

		/** Copie des pixels du skin : texture téléchargée (gardée en mémoire) ou ressource (skins par défaut). */
		private static NativeImage read(Identifier skin) throws Exception {
			Minecraft mc = Minecraft.getInstance();
			TextureManager tm = mc.getTextureManager();
			AbstractTexture tex = tm.getTexture(skin);
			if (tex instanceof DynamicTexture dt && dt.getPixels() != null) {
				NativeImage p = dt.getPixels();
				NativeImage copy = new NativeImage(p.getWidth(), p.getHeight(), false);
				copy.copyFrom(p);
				return copy;
			}
			var res = mc.getResourceManager().getResource(skin);
			if (res.isEmpty()) {
				return null;
			}
			try (var in = res.get().open()) {
				return NativeImage.read(in);
			}
		}

		Identifier frame(int f, int level) {
			Identifier id = frames[f];
			if (id != null) {
				return id;
			}
			float cover = level / (float) COVER;
			int flick = level < COVER ? 0 : f - (COVER - 1);
			NativeImage img = new NativeImage(src.getWidth(), src.getHeight(), false);
			img.copyFrom(src);
			if (key.body()) {
				paintBody(img, cover, flick);
			} else {
				paintArm(img, 40, 16, false, cover, flick);   // couche de base du bras droit
				paintArm(img, 40, 32, true, cover, flick);    // seconde couche (manche)
			}
			id = MinePiece.id((key.body() ? "yami/body/s" : "yami/arm/s") + this.id + "/f" + f);
			final Identifier name = id;
			Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "MinePiece Yami " + name, img));
			frames[f] = id;
			return id;
		}

		/**
		 * Repeint un bras (base (ub, vb) dans le skin 64 x 64). Faces du cube : dessus (ub+D, vb), dessous = bout du poing
		 * (ub+D+W, vb), puis le tour du bras sur 12 rangées depuis (ub, vb+D), de l'épaule (rangée 0) au poing (rangée 11).
		 */
		private void paintArm(NativeImage img, int ub, int vb, boolean overlay, float cover, int flick) {
			final int d = 4, w = key.slim() ? 3 : 4, cols = 2 * d + 2 * w;
			boolean full = cover >= 0.999F;
			for (int y = vb; y < vb + d + 12; y++) {
				for (int x = ub; x < ub + cols; x++) {
					boolean top = y < vb + d && x >= ub + d && x < ub + d + w;
					boolean bottom = y < vb + d && x >= ub + d + w && x < ub + d + 2 * w;
					boolean side = y >= vb + d;
					if (!top && !bottom && !side) {
						continue;
					}
					// hauteur depuis le poing (0) jusqu'à l'épaule (1) et front irrégulier par colonne
					float h = side ? (vb + d + 11 - y + 0.5F) / 12.0F : bottom ? 0.0F : 1.0F;
					float front = cover * 1.12F - 0.06F + (hash(x, 7, 3) - 0.5F) * 0.16F;
					if (!full && h > front) {
						continue;
					}
					float nearFront = full ? 1.0F : Math.min(1.0F, (front - h) / 0.12F);
					paint(img, x, y, overlay, nearFront, flick);
				}
			}
		}

		/** Parties du skin 64 x 64 (x0, y0, x1, y1) : couche de base puis seconde couche, la tête en premier. */
		private static final int[][] BASE = {{0, 0, 32, 16}, {16, 16, 40, 32}, {40, 16, 56, 32}, {0, 16, 16, 32}, {16, 48, 32, 64}, {32, 48, 48, 64}};
		private static final int[][] OVER = {{32, 0, 64, 16}, {16, 32, 40, 48}, {40, 32, 56, 48}, {0, 32, 16, 48}, {0, 48, 16, 64}, {48, 48, 64, 64}};

		/** Taches douces (bruit de valeur sur une grille de 3 pixels) qui glissent d'une image à l'autre. */
		private static float patch(int x, int y, int flick) {
			float fx = x / 3.0F + flick * 0.7F, fy = y / 3.0F - flick * 0.45F;
			int ix = (int) Math.floor(fx), iy = (int) Math.floor(fy);
			float ax = fx - ix, ay = fy - iy;
			ax = ax * ax * (3 - 2 * ax);
			ay = ay * ay * (3 - 2 * ay);
			float a = hash(ix, iy, 77), b = hash(ix + 1, iy, 77), c = hash(ix, iy + 1, 77), d = hash(ix + 1, iy + 1, 77);
			return (a + (b - a) * ax) * (1 - ay) + (c + (d - c) * ax) * ay;
		}

		/**
		 * Effet Logia : le corps se change en ténèbres par taches (cover 0..1) ; au maximum il reste quelques éclats de peau
		 * qui bougent (la tête un peu moins couverte, on reconnaît encore le joueur).
		 */
		private void paintBody(NativeImage img, float cover, int flick) {
			for (int layer = 0; layer < 2; layer++) {
				int[][] parts = layer == 0 ? BASE : OVER;
				for (int i = 0; i < parts.length; i++) {
					float thr = cover * (i == 0 ? 0.62F : 0.86F);
					int[] r = parts[i];
					for (int y = r[1]; y < r[3]; y++) {
						for (int x = r[0]; x < r[2]; x++) {
							float m = patch(x, y, flick);
							if (m < thr) {
								paint(img, x, y, layer == 1, Math.min(1.0F, (thr - m) / 0.12F), flick);
							}
						}
					}
				}
			}
		}

		/** Un pixel du skin (et ses sous-pixels pour un skin HD) passe aux ténèbres. */
		private void paint(NativeImage img, int x, int y, boolean overlay, float nearFront, int flick) {
			for (int sy = y * scale; sy < (y + 1) * scale; sy++) {
				for (int sx = x * scale; sx < (x + 1) * scale; sx++) {
					float g = hash(sx, sy, 11 + flick * 7);
					// grain plus dense sur le front (les ténèbres « mordent » la peau)
					float dense = 0.86F - 0.3F * (1.0F - nearFront);
					int col = g > 0.965F ? GRAIN_LIGHT : g > dense ? GRAIN : hash(sx / 2, sy / 2, 5 + flick) > 0.7F ? SHADE : BLACK;
					if (overlay) {
						// seconde couche : surface noire granuleuse, trouée (relief irrégulier)
						if (hash(sx, sy, 31 + flick * 3) < 0.42F) {
							img.setPixel(sx, sy, 0);
							continue;
						}
					}
					img.setPixel(sx, sy, 0xFF000000 | col);
				}
			}
		}

		void release() {
			TextureManager tm = Minecraft.getInstance().getTextureManager();
			for (int f = 0; f < frames.length; f++) {
				if (frames[f] != null) {
					tm.release(frames[f]);
					frames[f] = null;
				}
			}
			if (src != null) {
				src.close();
				src = null;
			}
		}
	}
}
