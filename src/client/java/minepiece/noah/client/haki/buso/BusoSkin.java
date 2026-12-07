package minepiece.noah.client.haki.buso;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import com.mojang.blaze3d.platform.NativeImage;
import minepiece.noah.MinePiece;
import minepiece.noah.haki.BusoTimeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;

/**
 * Peau durcie du Haki de l'Armement, calculée DANS le skin du joueur (aucune coque, aucun modèle ajouté).
 *
 * Pour chaque skin (et chaque type de bras, larges ou fins), une copie exacte est faite ; seules les zones des mains et
 * des avant-bras (couche de base et seconde couche) sont modifiées. Le skin modifié remplace l'original au rendu
 * (3e personne et 1re personne) : les mêmes cubes, les mêmes UV, les mêmes animations — rien ne peut se décaler, et
 * tout le reste du skin garde ses couleurs, motifs et transparences au pixel près.
 *
 * Analyse du skin (une fois) :
 * - couleur de référence de la peau : médiane du poing (dessous + 2 rangées du bas) sur la couche de base ;
 * - pour chaque colonne autour de l'avant-bras, on remonte depuis le poing tant que la couleur visible ressemble à
 *   la peau (teinte proche, luminosité tolérante pour garder le relief), jusqu'à une partie du coude (6 rangées ± 1,
 *   bord irrégulier) + 2 rangées de fondu vers la peau normale. Un petit détail (tatouage, pli, ombre, ≤ 2 rangées)
 *   est recouvert ; une manche (≥ 3 rangées de tissu) arrête la colonne : le tissu reste du tissu, le Haki s'arrête au
 *   bord de la manche. Sur la seconde couche, les pixels qui ne sont pas de la peau (bracelets, gants, manches) sont
 *   conservés tels quels ;
 * - couleur durcie de chaque pixel : palette buso_palette.png (#101015 -> #211A2B -> #36323D -> reflets #504059),
 *   indexée par le relief du skin (luminosité relative à la peau de référence) + la carte de nuances buso_satin.png
 *   (reflet satiné de l'arête de l'avant-bras, jointures, pli du poignet, grain très fin).
 *
 * Images : une par demi-tick de la chronologie ({@link BusoTimeline}, 73 images, créées seulement quand elles sont
 * demandées) : voile de concentration, front de propagation irrégulier et légèrement plus sombre qui monte des doigts
 * au coude (bras principal d'abord, puis l'autre), reflet de stabilisation. À c = 0 le skin d'origine est utilisé.
 * Les textures inutilisées depuis 60 s sont libérées.
 */
public final class BusoSkin {
	static final float STEP = 0.5F;
	static final int FRAMES = Math.round(BusoTimeline.FULL / STEP);
	private static final Identifier PALETTE = MinePiece.id("textures/entity/haki/buso_palette.png");
	private static final Identifier SATIN = MinePiece.id("textures/entity/haki/buso_satin.png");
	private static final long KEEP_MS = 60_000L;
	private static final long RETRY_MS = 3_000L;
	/** Rangées recouvertes au-dessus du poing (0 = bout du poing) : 0..CORE, ± 1 selon la colonne. */
	private static final int CORE = 6;

	private static int[] palette;
	private static int[] satin;
	private static final Map<Key, Entry> CACHE = new HashMap<>();
	private static int serial;

	/** Jambes (style Jambe Noire) : rangées recouvertes au-dessus du pied, du bout du pied jusqu'au-dessus du genou. */
	private static final int CORE_LEGS = 8;

	private record Key(Identifier skin, boolean slim, boolean leftFirst, boolean legs) {}

	private BusoSkin() {}

	/**
	 * Texture à utiliser pour ce skin à l'étape c de la chronologie (0..FULL) ; le skin d'origine si c ≈ 0 ou si le skin
	 * n'a pas pu être lu. leftFirst : le bras gauche est le bras principal (il durcit en premier).
	 */
	public static Identifier texture(Identifier skin, boolean slim, boolean leftFirst, float c) {
		return texture(skin, slim, leftFirst, c, false);
	}

	/**
	 * legs : le Haki recouvre les JAMBES (pieds, tibias, genoux ; style Jambe Noire) au lieu des poings. Sur les jambes
	 * tout est recouvert, pantalon et chaussures compris (couche de base et seconde couche) ; la jambe droite durcit en
	 * premier (leftFirst : la gauche).
	 */
	public static Identifier texture(Identifier skin, boolean slim, boolean leftFirst, float c, boolean legs) {
		int f = Math.min(FRAMES, Math.round(c / STEP));
		if (f <= 0 || skin == null) {
			return skin;
		}
		Key key = new Key(skin, slim, leftFirst, legs);
		Entry e = CACHE.get(key);
		long now = Util.getMillis();
		if (e == null) {
			e = new Entry(key, ++serial);
			CACHE.put(key, e);
		}
		e.lastUse = now;
		if (e.src == null && !e.tryInit(now)) {
			return skin;
		}
		return e.frame(f);
	}

	/** Libère les skins inutilisés (all : tout, à la déconnexion). */
	public static void cleanup(boolean all) {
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

	// ------------------------------------------------------------------ ressources partagées

	private static void loadShared() {
		if (palette != null) {
			return;
		}
		palette = new int[16];
		satin = new int[256];
		java.util.Arrays.fill(satin, 128);
		int[][] stops = {{0, 0x101015}, {7, 0x211A2B}, {12, 0x36323D}, {15, 0x504059}};
		for (int i = 0; i < 16; i++) {
			int s = 0;
			while (s + 1 < stops.length && stops[s + 1][0] < i) {
				s++;
			}
			int[] a = stops[s], b = stops[Math.min(stops.length - 1, s + 1)];
			float k = b[0] == a[0] ? 0.0F : (i - a[0]) / (float) (b[0] - a[0]);
			palette[i] = mix(a[1], b[1], Math.max(0.0F, Math.min(1.0F, k)));
		}
		Minecraft mc = Minecraft.getInstance();
		try (InputStream in = mc.getResourceManager().getResourceOrThrow(PALETTE).open(); NativeImage img = NativeImage.read(in)) {
			for (int i = 0; i < 16 && i < img.getWidth(); i++) {
				palette[i] = img.getPixel(i, 0) & 0xFFFFFF;
			}
		} catch (Exception ex) {
			MinePiece.LOGGER.warn("Palette du Haki de l'Armement illisible, valeurs par défaut.", ex);
		}
		try (InputStream in = mc.getResourceManager().getResourceOrThrow(SATIN).open(); NativeImage img = NativeImage.read(in)) {
			for (int y = 0; y < 16 && y < img.getHeight(); y++) {
				for (int x = 0; x < 16 && x < img.getWidth(); x++) {
					satin[y * 16 + x] = (img.getPixel(x, y) >> 8) & 0xFF;
				}
			}
		} catch (Exception ex) {
			MinePiece.LOGGER.warn("Carte de nuances du Haki de l'Armement illisible.", ex);
		}
	}

	// ------------------------------------------------------------------ couleurs

	private static int mix(int a, int b, float k) {
		k = Math.max(0.0F, Math.min(1.0F, k));
		int r = (int) (((a >> 16) & 255) + ((((b >> 16) & 255) - ((a >> 16) & 255)) * k) + 0.5F);
		int g = (int) (((a >> 8) & 255) + ((((b >> 8) & 255) - ((a >> 8) & 255)) * k) + 0.5F);
		int bl = (int) ((a & 255) + (((b & 255) - (a & 255)) * k) + 0.5F);
		return (r << 16) | (g << 8) | bl;
	}

	private static float lum(int c) {
		return 0.299F * ((c >> 16) & 255) + 0.587F * ((c >> 8) & 255) + 0.114F * (c & 255);
	}

	/** Dégradé de la peau durcie (t = 0 noir profond, 1 reflet). */
	private static int ramp(float t) {
		float x = Math.max(0.0F, Math.min(1.0F, t)) * 15.0F;
		int i = Math.min(14, (int) x);
		return mix(palette[i], palette[i + 1], x - i);
	}

	private static float smooth(float x) {
		x = Math.max(0.0F, Math.min(1.0F, x));
		return x * x * (3.0F - 2.0F * x);
	}

	private static float hash(int x, int y, int s) {
		long h = x * 374761393L + y * 668265263L + s * 2246822519L;
		h = (h ^ (h >>> 13)) * 1274126177L;
		return ((h ^ (h >>> 16)) & 0xFFFF) / 65535.0F;
	}

	// ------------------------------------------------------------------ un skin

	private static final class Entry {
		final Key key;
		final int id;
		long lastUse;
		long failedAt = -RETRY_MS;
		NativeImage src;
		int scale;
		final Identifier[] frames = new Identifier[FRAMES + 1];
		// données par pixel du skin (grille 64 x 64)
		final byte[] arm = new byte[64 * 64];          // 0 : intact, 1 : bras principal, 2 : second bras
		final float[] strength = new float[64 * 64];   // recouvrement final (1 cœur, < 1 fondu)
		final float[] arrival = new float[64 * 64];    // moment d'arrivée du front (0 bout du poing .. 1 coude)
		final float[] tone = new float[64 * 64];       // position dans la palette
		final float[] height = new float[64 * 64];     // hauteur depuis le poing (rangées)
		final float[] veilW = new float[64 * 64];      // poids du voile de concentration

		Entry(Key key, int id) {
			this.key = key;
			this.id = id;
		}

		boolean tryInit(long now) {
			if (now - failedAt < RETRY_MS) {
				return false;
			}
			try {
				loadShared();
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
				boolean slim = key.slim();
				byte right = (byte) (key.leftFirst() ? 2 : 1);
				byte left = (byte) (key.leftFirst() ? 1 : 2);
				if (key.legs()) {
					analyse(right, 0, 16, 0, 32, false, false, true);
					analyse(left, 16, 48, 0, 48, false, true, true);
				} else {
					analyse(right, 40, 16, 40, 32, slim, false, false);
					analyse(left, 32, 48, 48, 48, slim, true, false);
				}
				return true;
			} catch (Exception ex) {
				MinePiece.LOGGER.warn("Skin illisible pour le Haki de l'Armement : {}", key.skin(), ex);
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
			try (InputStream in = res.get().open()) {
				return NativeImage.read(in);
			}
		}

		private int px(int u, int v) {
			return src.getPixel(u * scale, v * scale);
		}

		/** Couleur visible (seconde couche posée sur la base). */
		private int visible(int ub, int vb, int uo, int vo) {
			int base = px(ub, vb) & 0xFFFFFF;
			int o = px(uo, vo);
			int a = o >>> 24;
			return a == 0 ? base : mix(base, o & 0xFFFFFF, a / 255.0F);
		}

		private static boolean skinLike(int c, int ref) {
			float l = lum(c), lr = lum(ref);
			float ratio = (l + 10.0F) / (lr + 10.0F);
			if (ratio < 0.45F || ratio > 1.9F) {
				return false;
			}
			float r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
			float rr = (ref >> 16) & 255, rg = (ref >> 8) & 255, rb = ref & 255;
			float s = r + g + b + 1.0F, sr = rr + rg + rb + 1.0F;
			float d = Math.abs(r / s - rr / sr) + Math.abs(g / s - rg / sr) + Math.abs(b / s - rb / sr);
			return d < 0.085F;
		}

		/**
		 * Un bras : base (ub, vb) et seconde couche (uo, vo) dans le skin 64 x 64. Disposition des faces (UV de cube) :
		 * dessus (ub+D, vb), dessous = bout du poing (ub+D+W, vb), puis le tour du bras sur 12 rangées depuis (ub, vb+D).
		 */
		private void analyse(byte tag, int ub, int vb, int uo, int vo, boolean slim, boolean mirror, boolean legs) {
			final int d = 4;
			final int w = slim ? 3 : 4;
			final int core = legs ? CORE_LEGS : CORE;
			final float reach = core + 3.5F;
			final int cols = 2 * d + 2 * w;
			// ---- couleur de référence de la peau : médiane du poing sur la couche de BASE (la seconde couche peut être un gant ou une manche)
			int[] rs = new int[cols * 2 + w * d], gs = new int[rs.length], bs = new int[rs.length];
			int n = 0;
			for (int k = 0; k < cols; k++) {
				for (int r = 10; r < 12; r++) {
					int c = px(ub + k, vb + d + r) & 0xFFFFFF;
					rs[n] = (c >> 16) & 255;
					gs[n] = (c >> 8) & 255;
					bs[n++] = c & 255;
				}
			}
			for (int x = 0; x < w; x++) {
				for (int y = 0; y < d; y++) {
					int c = px(ub + d + w + x, vb + y) & 0xFFFFFF;
					rs[n] = (c >> 16) & 255;
					gs[n] = (c >> 8) & 255;
					bs[n++] = c & 255;
				}
			}
			java.util.Arrays.sort(rs, 0, n);
			java.util.Arrays.sort(gs, 0, n);
			java.util.Arrays.sort(bs, 0, n);
			int ref = (rs[n / 2] << 16) | (gs[n / 2] << 8) | bs[n / 2];
			float lref = lum(ref);

			// ---- tour de l'avant-bras
			for (int k = 0; k < cols; k++) {
				int sx = satinColumn(k, d, w, mirror);
				float nz = (hash(sx - 1, 0, 41) + 2.0F * hash(sx, 0, 41) + hash(sx + 1, 0, 41)) * 0.25F;
				int maxCore = core + Math.round(nz * 2.4F - 1.2F);
				int top = -1;
				boolean cloth = false;
				for (int hb = 0; hb <= Math.min(11, maxCore); hb++) {
					int r = 11 - hb;
					if (legs || hb <= 1 || skinLike(visible(ub + k, vb + d + r, uo + k, vo + d + r), ref)) {
						top = hb;
						continue;
					}
					int run = 1;
					while (hb + run <= 11 && run < 3 && !skinLike(visible(ub + k, vb + d + 11 - hb - run, uo + k, vo + d + 11 - hb - run), ref)) {
						run++;
					}
					if (run >= 3) {
						cloth = true;   // manche : le Haki s'arrête au bord du tissu
						break;
					}
					top = hb;           // petit détail de la peau : recouvert
				}
				for (int hb = 0; hb <= 11; hb++) {
					int r = 11 - hb;
					float s;
					if (hb <= top) {
						s = 1.0F;
					} else if (!cloth && hb == top + 1) {
						s = 0.42F + hash(sx, hb, 23) * 0.3F;
					} else if (!cloth && hb == top + 2) {
						s = hash(sx, hb, 29) * 0.3F;
					} else {
						break;
					}
					if (s < 1.0F && !legs && !skinLike(visible(ub + k, vb + d + r, uo + k, vo + d + r), ref)) {
						break;
					}
					float a = (hb + 0.35F + (hash(sx, hb, 7) - 0.5F) * 1.1F) / reach;
					float sat = (satin[Math.min(11, hb) * 16 + sx] - 128) / 128.0F;
					float veil = hb < 4 ? 1.0F - hb / 4.0F : 0.0F;
					// base : toujours (même cachée par une manche transparente par endroits)
					int base = px(ub + k, vb + d + r);
					set(ub + k, vb + d + r, tag, s, a, toneOf(base, lref, sat), hb, veil);
					// seconde couche : seulement la peau (les accessoires et le tissu restent tels quels) ; jambes : tout
					int over = px(uo + k, vo + d + r);
					if ((over >>> 24) > 0 && (legs || skinLike(over & 0xFFFFFF, ref))) {
						set(uo + k, vo + d + r, tag, s, a, toneOf(over, lref, sat + 0.04F), hb, veil);
					}
				}
			}
			// ---- dessous du poing (atteint en premier)
			for (int x = 0; x < w; x++) {
				for (int y = 0; y < d; y++) {
					int sxi = Math.min(3, x * 4 / w);
					float sat = (satin[(12 + y) * 16 + (mirror ? 3 - sxi : sxi)] - 128) / 128.0F;
					float a = 0.01F + hash(x, y, 13) * 0.04F;
					int u = ub + d + w + x, v = vb + y;
					set(u, v, tag, 1.0F, a, toneOf(px(u, v), lref, sat) - 0.04F, 0.0F, 1.0F);
					int uo2 = uo + d + w + x, vo2 = vo + y;
					int over = px(uo2, vo2);
					if ((over >>> 24) > 0 && (legs || skinLike(over & 0xFFFFFF, ref))) {
						set(uo2, vo2, tag, 1.0F, a, toneOf(over, lref, sat), 0.0F, 1.0F);
					}
				}
			}
		}

		/** Colonne de la carte de nuances (tour de l'avant-bras droit) ; le bras gauche est symétrique. */
		private static int satinColumn(int k, int d, int w, boolean mirror) {
			int face, pos, fw;
			if (k < d) {
				face = 0; pos = k; fw = d;
			} else if (k < d + w) {
				face = 1; pos = k - d; fw = w;
			} else if (k < 2 * d + w) {
				face = 2; pos = k - d - w; fw = d;
			} else {
				face = 3; pos = k - 2 * d - w; fw = w;
			}
			int sx = face * 4 + Math.min(3, pos * 4 / fw);
			return mirror ? Math.floorMod(11 - sx, 16) : sx;
		}

		/** Relief du skin conservé : un pixel plus clair que la peau de référence donne un noir un peu moins profond. */
		private static float toneOf(int c, float lref, float sat) {
			float rel = Math.max(0.6F, Math.min(1.45F, (lum(c & 0xFFFFFF) + 10.0F) / (lref + 10.0F)));
			return 0.40F + (rel - 1.0F) * 0.45F + sat * 0.28F;
		}

		private void set(int u, int v, byte tag, float s, float a, float t, float hb, float veil) {
			int i = v * 64 + u;
			arm[i] = tag;
			strength[i] = s;
			arrival[i] = Math.max(0.0F, a);
			tone[i] = t;
			height[i] = hb;
			veilW[i] = veil;
		}

		Identifier frame(int f) {
			Identifier id = frames[f];
			if (id != null) {
				return id;
			}
			float c = f * STEP;
			float pA = BusoTimeline.first(c), pB = BusoTimeline.second(c);
			float veil = BusoTimeline.veil(c);
			float settle = BusoTimeline.settle(c);
			NativeImage img = new NativeImage(src.getWidth(), src.getHeight(), false);
			img.copyFrom(src);
			for (int i = 0; i < 64 * 64; i++) {
				if (arm[i] == 0) {
					continue;
				}
				float p = arm[i] == 1 ? pA : pB;
				float b = smooth((p * 1.3F - arrival[i]) / 0.3F);
				float s = strength[i] * b;
				float edge = 4.0F * b * (1.0F - b) * strength[i];
				float t = tone[i] - 0.14F * edge;
				if (settle >= 0.0F) {
					float band = -1.5F + settle * 12.0F;
					float dh = height[i] - band;
					t += 0.10F * (float) Math.exp(-dh * dh / 1.4F) * strength[i];
				}
				int haki = ramp(t);
				float v = veil * veilW[i] * 0.32F * (1.0F - s);
				int u0 = (i % 64) * scale, v0 = (i / 64) * scale;
				for (int y = v0; y < v0 + scale; y++) {
					for (int x = u0; x < u0 + scale; x++) {
						int o = src.getPixel(x, y);
						int a = o >>> 24;
						if (a == 0) {
							continue;
						}
						int col = mix(o & 0xFFFFFF, haki, s);
						if (v > 0.0F) {
							col = mix(col, palette[0], v);
						}
						img.setPixel(x, y, (a << 24) | col);
					}
				}
			}
			id = MinePiece.id("buso/s" + this.id + "/f" + f);
			final Identifier name = id;
			Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "MinePiece Busoshoku " + name, img));
			frames[f] = id;
			return id;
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
