package minepiece.noah.client.mera;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Rendu « toon » du Mera Mera no Mi (refonte visuelle, dans le style des autres fruits : aplats nets, bords francs,
 * bouffées cel-shadées, lueur additive). Un seul atlas (textures/fx/mera/toon.png, tools/MakeMeraToon.java) :
 *  - FLAMMES : 8 images animées, posées sur un axe (base -> pointe) et tournées vers la caméra autour de cet axe ;
 *  - BOUFFÉES : 4 nuages cel en gris, teintés par les sommets (feu blanc -> jaune -> orange -> rouge -> fumée) ;
 *  - étincelles, anneaux d'onde de choc, étoile d'éclat, trace brûlée, spirale de l'Entei ;
 *  - VOLUMES (poing du Hiken, soleil de l'Entei, balles) : maillage dont chaque sommet lit une rampe de couleurs selon
 *    son orientation vers la caméra (u = luminosité) : bandes franches comme un dessin animé ; contour par coque
 *    inversée (faces arrière d'une copie gonflée), opaques (passe opaque : jamais mal triés avec le translucide).
 * Tout ce qui est translucide passe par une file (Batch) triée de la plus lointaine à la plus proche, envoyée en une fois.
 * Coordonnées relatives à la caméra.
 */
public final class MeraToon {
	public static final Identifier ATLAS = MinePiece.id("textures/fx/mera/toon.png");
	/** Planches d'animation simulées dans Blender (tools/blender/make_mera_fire.py). */
	public static final Identifier FLAME_FLIP = MinePiece.id("textures/fx/mera/flame_flip.png");
	public static final Identifier EXPLOSION_FLIP = MinePiece.id("textures/fx/mera/explosion_flip.png");
	public static final int FULL_BRIGHT = 0xF000F0;
	private static final float S = 1.0F / 2048.0F;

	/** Rampes de l'atlas (ligne). */
	public static final int RAMP_FIRE = 0, RAMP_OUTLINE = 1, RAMP_SUN = 2, RAMP_WHITE = 3, RAMP_SUN_OUTLINE = 4, RAMP_ROCK = 5, RAMP_SUN_DARK = 6,
			RAMP_DARK_OUTLINE = 7;

	/** Couleurs du feu selon son âge (0 = blanc incandescent, 1 = fumée sombre). */
	private static final int[] FIRE_STOPS = {0xFFFFFF, 0xFFF0A0, 0xFFC844, 0xFF9030, 0xF2602A, 0x6A5C54, 0x3E3834};
	private static final float[] STOP_AT = {0.0F, 0.08F, 0.22F, 0.42F, 0.6F, 0.76F, 1.0F};
	/** Feu sombre et épique (Entei) : orange profond -> rouge sang -> fumée presque noire. */
	private static final int[] DARK_STOPS = {0xFFF4D0, 0xFFB030, 0xF2601A, 0xC4280C, 0x6A1E12, 0x2E2422, 0x1C1818};

	private MeraToon() {}

	public static RenderType translucent() {
		return RenderTypes.entityTranslucentEmissive(ATLAS);
	}

	/** Volumes opaques (élimination des faces arrière : la coque inversée ne montre que son contour). */
	public static RenderType solid() {
		return RenderTypes.entityCutoutCull(ATLAS);
	}

	// ------------------------------------------------------------------ couleurs, outils

	public static int argb(float a, int rgb) {
		return Mth.clamp((int) (a * 255.0F), 0, 255) << 24 | (rgb & 0xFFFFFF);
	}

	public static int lerpRgb(int a, int b, float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		int r = (int) Mth.lerp(k, a >> 16 & 255, b >> 16 & 255);
		int g = (int) Mth.lerp(k, a >> 8 & 255, b >> 8 & 255);
		int bl = (int) Mth.lerp(k, a & 255, b & 255);
		return r << 16 | g << 8 | bl;
	}

	/** Couleur d'une bouffée de feu sombre (Entei) selon son âge (0..1). */
	public static int fireDark(float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		for (int i = 1; i < STOP_AT.length; i++) {
			if (k <= STOP_AT[i]) {
				return lerpRgb(DARK_STOPS[i - 1], DARK_STOPS[i], (k - STOP_AT[i - 1]) / (STOP_AT[i] - STOP_AT[i - 1]));
			}
		}
		return DARK_STOPS[DARK_STOPS.length - 1];
	}

	/** Couleur d'une bouffée de feu selon son âge (0..1). */
	public static int fire(float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		for (int i = 1; i < STOP_AT.length; i++) {
			if (k <= STOP_AT[i]) {
				return lerpRgb(FIRE_STOPS[i - 1], FIRE_STOPS[i], (k - STOP_AT[i - 1]) / (STOP_AT[i] - STOP_AT[i - 1]));
			}
		}
		return FIRE_STOPS[FIRE_STOPS.length - 1];
	}

	public static float sm(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}

	/** Hachage déterministe (0..1). */
	public static float hash(int seed, int k) {
		int h = seed * 0x27D4EB2D + k * 0x165667B1;
		h ^= h >>> 15;
		h *= 0x85EBCA77;
		h ^= h >>> 13;
		h *= 0xC2B2AE3D;
		h ^= h >>> 16;
		return (h & 0xFFFFFF) / (float) 0x1000000;
	}

	public static float signed(int seed, int k) {
		return hash(seed, k) * 2.0F - 1.0F;
	}

	/** Direction unitaire au hasard (bias 0 = sphère, 1 = vers le haut). */
	public static Vector3f dir(int seed, int k, float bias) {
		float a = hash(seed, k) * Mth.TWO_PI;
		float y = Mth.lerp(bias, signed(seed, k + 1), 0.15F + 0.85F * hash(seed, k + 1));
		float s = Mth.sqrt(Math.max(0.0F, 1.0F - y * y));
		return new Vector3f(Mth.cos(a) * s, y, Mth.sin(a) * s);
	}

	// ------------------------------------------------------------------ rectangles de l'atlas

	static float[] flameUV(int frame) {
		int f = Math.floorMod(frame, 8);
		return new float[] {f * 256 * S, 0, (f + 1) * 256 * S, 512 * S};
	}

	/** Flamme sombre et nerveuse (Entei) : 8 images de 128 x 256 sous la trace brûlée et sous l'étoile. */
	static float[] flameDarkUV(int frame) {
		int f = Math.floorMod(frame, 8);
		int x = f < 4 ? f * 128 : 1280 + (f - 4) * 128;
		return new float[] {x * S, 1792 * S, (x + 128) * S, 2048 * S};
	}

	static float[] puffUV(int variant) {
		int v = variant & 3;
		return new float[] {v * 512 * S, 512 * S, (v + 1) * 512 * S, 1024 * S};
	}

	static final float[] SPARK = {0, 1024 * S, 512 * S, 1152 * S};
	static final float[] RING = {512 * S, 1024 * S, 1536 * S, 1152 * S};
	static final float[] SCORCH = {0, 1280 * S, 512 * S, 1792 * S};
	static final float[] SPIRAL = {512 * S, 1280 * S, 1280 * S, 2048 * S};
	static final float[] STAR = {1280 * S, 1280 * S, 1792 * S, 1792 * S};
	static final float[] CRACKS = {1792 * S, 1280 * S, 2048 * S, 1536 * S};

	static float rampU(float k) {
		return (1536 + 4 + Mth.clamp(k, 0.0F, 1.0F) * 504) * S;
	}

	static float rampV(int row) {
		return (1024 + row * 32 + 16) * S;
	}

	// ------------------------------------------------------------------ file triée (translucide)

	@FunctionalInterface
	interface Geometry {
		void emit(PoseStack.Pose pose, VertexConsumer vc);
	}

	private record Item(float dist, Geometry g) {}

	private record Glow(Vector3f c, float size, int argb) {}

	/** Une mèche de flamme 3D à dessiner (base, axe, longueur, rayon à la base, teinte, graine, style sombre, peu détaillée). */
	private record Strand(Vector3f base, Vector3f axis, float len, float rad, int tint, int seed, boolean dark, boolean lod) {}

	/** Toute la géométrie translucide d'une image : triée puis envoyée en une fois (atlas unique). */
	public static final class Batch {
		final Quaternionf camRot;
		private final List<Item> items = new ArrayList<>();
		private final List<Glow> glows = new ArrayList<>();
		private final List<Strand> strands = new ArrayList<>();
		/** Flammes et explosions simulées dans Blender (une planche par texture). */
		private final List<Item> flameFlips = new ArrayList<>();
		private final List<Item> explosionFlips = new ArrayList<>();
		/** Temps (ticks, avec la fraction) : animation des mèches. */
		public float time;
		/** Distance sous laquelle tout s'efface (lanceur au cœur de son propre effet). */
		public float nearFade = 0.0F;

		public Batch(Quaternionf camRot) {
			this.camRot = camRot;
		}

		public Batch(Quaternionf camRot, float time) {
			this.camRot = camRot;
			this.time = time;
		}

		private float near(Vector3f c, float size) {
			float d = c.length();
			// rapetisse quand la caméra entre dans l'élément, et tout ce qui est à moins de ~2,5 blocs des yeux
			float k = Mth.clamp((d / Math.max(0.05F, size) - 0.6F) / 1.0F, 0.0F, 1.0F) * sm((d - 1.2F) / 3.0F);
			if (nearFade > 0) {
				k *= sm((d - nearFade * 0.5F) / Math.max(0.1F, nearFade));
			}
			return k;
		}

		/**
		 * Flamme animée posée de base vers base + axis * h, largeur w, tournée vers la caméra autour de son axe.
		 * @param frame image (l'animation avance de 1 toutes les ~2 ticks : (int) (age * 0.5F) + décalage)
		 */
		public void flame(Vector3f base, Vector3f axis, float h, float w, int argb, int frame, boolean flip) {
			flame(base, axis, h, w, argb, frame, flip, false);
		}

		/** Même chose ; dark = flamme sombre et nerveuse de l'Entei (contour presque noir, dents de scie). */
		public void flame(Vector3f base, Vector3f axis, float h, float w, int argb, int frame, boolean flip, boolean dark) {
			if (h <= 0.02F || (argb >>> 24) < 4) {
				return;
			}
			Vector3f ax = new Vector3f(axis).normalize();
			// près de la caméra, la flamme rapetisse (jamais de grand aplat à moitié transparent devant les yeux)
			float k = near(new Vector3f(ax).mul(h * 0.5F).add(base), h * 0.5F);
			if (k <= 0.05F) {
				return;
			}
			h *= k;
			w *= k;
			// flamme SIMULÉE dans Blender (Mantaflow, tools/blender/make_mera_fire.py) : planche de 32 images de 128 x 256
			// qui brûle en boucle, posée sur l'axe (base -> pointe) et tournée vers la caméra autour de cet axe
			float a = (argb >>> 24) / 255.0F;
			if (a <= 0.02F) {
				return;
			}
			int seed = frame * 7 + (flip ? 3 : 0);
			// fondu enchaîné entre deux images de la planche (sinon l'animation saute d'image en image)
			float ft = time * 0.9F + seed;
			int fa = Math.floorMod((int) Math.floor(ft), 32), fb = (fa + 1) % 32;
			float fk = ft - (float) Math.floor(ft);
			// la flamme naît (fondu) vers 14 % du bas de l'image : la planche descend d'autant
			float H = h * 1.15F;
			Vector3f b0c = new Vector3f(ax).mul(-H * 0.14F).add(base);
			Vector3f mid = new Vector3f(ax).mul(H * 0.5F).add(b0c);
			Vector3f side = new Vector3f(ax).cross(mid);
			if (side.lengthSquared() < 1.0E-8F) {
				side = new Vector3f(ax).cross(new Vector3f(0, 0, 1));
			}
			side.normalize().mul(H * 0.25F);
			Vector3f q0 = new Vector3f(b0c).sub(side), q1 = new Vector3f(b0c).add(side);
			Vector3f top = new Vector3f(ax).mul(H).add(b0c);
			Vector3f q2 = new Vector3f(top).add(side), q3 = new Vector3f(top).sub(side);
			int rgb = dark ? mulRgb(argb, 0xFFB89A) & 0xFFFFFF : argb & 0xFFFFFF;
			int ca = argb(a * Math.min(1.0F, (1.0F - fk) * 1.4F), rgb), cb = argb(a * Math.min(1.0F, fk * 1.4F), rgb);
			float[] ua = cellUV(fa, flip), ub = cellUV(fb, flip);
			flameFlips.add(new Item(mid.length(), (pose, vc) -> {
				quad(vc, pose, q0, q1, q2, q3, ca, ua[0], ua[3], ua[2], ua[3], ua[2], ua[1], ua[0], ua[1]);
				quad(vc, pose, q0, q1, q2, q3, cb, ub[0], ub[3], ub[2], ub[3], ub[2], ub[1], ub[0], ub[1]);
			}));
		}

		/** Case de la planche flame_flip (8 x 4) : {u0, v0, u1, v1}, miroir si flip. */
		private static float[] cellUV(int fr, boolean flip) {
			float u0 = (fr % 8) / 8.0F, u1 = u0 + 0.125F, v0 = (fr / 8) / 4.0F;
			return flip ? new float[] {u1, v0, u0, v0 + 0.25F} : new float[] {u0, v0, u1, v0 + 0.25F};
		}

		/**
		 * Explosion SIMULÉE dans Blender : instant frame (0..31, avec fraction) de la planche explosion_flip (boule de feu
		 * qui gonfle, monte et devient fumée), face caméra, demi-taille size, tournée de roll. Fondu enchaîné entre deux
		 * images voisines (pas de saccade).
		 */
		public void explosion(Vector3f c, float size, int argb, float roll, float frame) {
			if (size <= 0.01F || (argb >>> 24) < 4) {
				return;
			}
			float k = near(c, size);
			if (k <= 0.05F) {
				return;
			}
			float sz = size * k;
			float f = Mth.clamp(frame, 0.0F, 31.0F);
			int fa = (int) Math.floor(f), fb = Math.min(31, fa + 1);
			float fk = f - fa;
			float a = (argb >>> 24) / 255.0F;
			int rgb = argb & 0xFFFFFF;
			int ca = argb(a * Math.min(1.0F, (1.0F - fk) * 1.4F), rgb), cb = argb(a * Math.min(1.0F, fk * 1.4F), rgb);
			float[] uva = {(fa % 8) / 8.0F, (fa / 8) / 4.0F, (fa % 8) / 8.0F + 0.125F, (fa / 8) / 4.0F + 0.25F};
			float[] uvb = {(fb % 8) / 8.0F, (fb / 8) / 4.0F, (fb % 8) / 8.0F + 0.125F, (fb / 8) / 4.0F + 0.25F};
			Vector3f cc = new Vector3f(c);
			explosionFlips.add(new Item(cc.length(), (pose, vc) -> {
				facing(vc, pose, cc, sz, ca, camRot, roll, uva);
				if (fk > 0.01F) {
					facing(vc, pose, cc, sz, cb, camRot, roll, uvb);
				}
			}));
		}

		/** Bouffée cel face caméra (gris teinté par argb). */
		public void puff(Vector3f c, float size, int argb, float roll, int variant) {
			if (size <= 0.01F || (argb >>> 24) < 4) {
				return;
			}
			float k = near(c, size);
			if (k <= 0.05F) {
				return;
			}
			float sz = size * k;
			int color = argb;
			float[] uv = puffUV(variant);
			Vector3f cc = new Vector3f(c);
			items.add(new Item(cc.length(), (pose, vc) -> facing(vc, pose, cc, sz, color, camRot, roll, uv)));
		}

		/** Étoile d'éclat face caméra. */
		public void star(Vector3f c, float size, int argb, float roll) {
			if (size <= 0.01F || (argb >>> 24) < 4) {
				return;
			}
			float k = near(c, size);
			int color = argb(((argb >>> 24) / 255.0F) * k, argb);
			Vector3f cc = new Vector3f(c);
			items.add(new Item(cc.length() - size * 0.5F, (pose, vc) -> facing(vc, pose, cc, size, color, camRot, roll, STAR)));
		}

		/** Étincelle (traînée) de tail à head. */
		public void spark(Vector3f tail, Vector3f head, float w, int argb) {
			Vector3f d = new Vector3f(head).sub(tail);
			Vector3f mid = new Vector3f(head).add(tail).mul(0.5F);
			Vector3f side = new Vector3f(d).cross(mid);
			if (side.lengthSquared() < 1.0E-10F || (argb >>> 24) < 4) {
				return;
			}
			side.normalize().mul(w * 0.5F);
			Vector3f a = new Vector3f(tail).sub(side), b = new Vector3f(head).sub(side), c = new Vector3f(head).add(side), e = new Vector3f(tail).add(side);
			items.add(new Item(mid.length(), (pose, vc) -> quad(vc, pose, a, b, c, e, argb, SPARK[0], SPARK[3], SPARK[2], SPARK[3], SPARK[2], SPARK[1], SPARK[0], SPARK[1])));
		}

		/** Anneau (onde de choc) dans le plan perpendiculaire à normal, de r0 à r1, découpé en segments. */
		public void ring(Vector3f c, Vector3f normal, float r0, float r1, int argb, int segments, float spin) {
			if (r1 <= 0.01F || (argb >>> 24) < 4) {
				return;
			}
			Vector3f n = new Vector3f(normal).normalize();
			Vector3f a = new Vector3f(), b = new Vector3f();
			basis(n, a, b);
			Vector3f cc = new Vector3f(c);
			items.add(new Item(cc.length() + r1 * 0.3F, (pose, vc) -> {
				for (int i = 0; i < segments; i++) {
					float t0 = (float) i / segments, t1 = (float) (i + 1) / segments;
					float a0 = t0 * Mth.TWO_PI + spin, a1 = t1 * Mth.TWO_PI + spin;
					Vector3f d0 = new Vector3f(a).mul(Mth.cos(a0)).add(new Vector3f(b).mul(Mth.sin(a0)));
					Vector3f d1 = new Vector3f(a).mul(Mth.cos(a1)).add(new Vector3f(b).mul(Mth.sin(a1)));
					// chaque segment prend 1/6 de la bande de texture (ses découpes)
					float ua = RING[0] + (RING[2] - RING[0]) * ((i % 6) / 6.0F), ub = RING[0] + (RING[2] - RING[0]) * ((i % 6 + 1) / 6.0F);
					quad2(vc, pose, new Vector3f(d0).mul(r0).add(cc), new Vector3f(d0).mul(r1).add(cc), new Vector3f(d1).mul(r1).add(cc),
							new Vector3f(d1).mul(r0).add(cc), argb, ua, RING[1], ua, RING[3], ub, RING[3], ub, RING[1]);
				}
			}));
		}

		/** Carré horizontal (trace au sol, spirale) centré en c, tourné de rot, visible des deux côtés. */
		public void decal(Vector3f c, float r, float rot, int argb, float[] uv) {
			if (r <= 0.01F || (argb >>> 24) < 4) {
				return;
			}
			float cr = Mth.cos(rot) * r, sr = Mth.sin(rot) * r;
			Vector3f cc = new Vector3f(c);
			Vector3f p0 = new Vector3f(-cr + sr, 0, -sr - cr).add(cc), p1 = new Vector3f(cr + sr, 0, sr - cr).add(cc);
			Vector3f p2 = new Vector3f(cr - sr, 0, sr + cr).add(cc), p3 = new Vector3f(-cr - sr, 0, -sr + cr).add(cc);
			// les traces au sol passent derrière tout le reste
			items.add(new Item(cc.length() + r + 1000.0F, (pose, vc) -> quad2(vc, pose, p0, p1, p2, p3, argb, uv[0], uv[1], uv[2], uv[1], uv[2], uv[3], uv[0], uv[3])));
		}

		/** Lueur additive face caméra (dégradé du centre vers le bord). */
		public void glow(Vector3f c, float size, int rgb, float intensity) {
			if (intensity <= 0.01F || size <= 0.01F) {
				return;
			}
			float d = c.length();
			if (d < size * 0.7F) {
				intensity *= sm(d / (size * 0.7F));
			}
			if (nearFade > 0) {
				intensity *= sm((d - nearFade * 0.5F) / Math.max(0.1F, nearFade));
			}
			if (intensity <= 0.01F) {
				return;
			}
			glows.add(new Glow(new Vector3f(c), size, argb(Math.min(1.0F, intensity), rgb)));
		}

		private static void submitFlips(PoseStack ps, SubmitNodeCollector col, List<Item> src, Identifier tex) {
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

		public void flush(PoseStack ps, SubmitNodeCollector col) {
			if (!strands.isEmpty()) {
				final List<Strand> list = new ArrayList<>(strands);
				final float t = time;
				col.submitCustomGeometry(ps, solid(), (pose, vc) -> {
					for (Strand s : list) {
						strand(vc, pose, s.base(), s.axis(), s.len(), s.rad(), t, s.seed(), s.tint(), s.dark(), UP, s.lod() ? 6 : 11, s.lod() ? 5 : 7);
					}
				});
				// lueur chaude additive qui épouse chaque flamme (halo doux, pas de bord net)
				col.submitCustomGeometry(ps, RenderTypes.lightning(), (pose, vc) -> {
					for (Strand s : list) {
						if (!s.lod()) {
							strand(vc, pose, s.base(), s.axis(), s.len(), s.rad(), t, s.seed(), s.tint(), s.dark(), UP, 7, 6, true);
						}
					}
				});
				strands.clear();
			}
			if (!items.isEmpty()) {
				items.sort((x, y) -> Float.compare(y.dist(), x.dist()));
				final List<Item> list = new ArrayList<>(items);
				col.submitCustomGeometry(ps, translucent(), (pose, vc) -> {
					for (Item it : list) {
						it.g().emit(pose, vc);
					}
				});
				items.clear();
			}
			// explosions puis flammes simulées dans Blender (une planche par texture, de la plus lointaine à la plus proche)
			submitFlips(ps, col, explosionFlips, EXPLOSION_FLIP);
			submitFlips(ps, col, flameFlips, FLAME_FLIP);
			if (!glows.isEmpty()) {
				final List<Glow> list = new ArrayList<>(glows);
				col.submitCustomGeometry(ps, RenderTypes.lightning(), (pose, vc) -> {
					// deux lueurs au même centre sont dans le même plan : elles se disputaient la profondeur triangle par triangle
					// (éclats bleu pâle autour du soleil de l'Entei). Chacune est avancée d'un cheveu de plus vers la caméra le
					// long de son rayon (même image à l'écran) : la suivante passe toujours devant la précédente.
					for (int k = 0; k < list.size(); k++) {
						Glow g = list.get(k);
						float pull = 1.0F - 0.0015F * Math.min(k, 40);
						glowFan(vc, pose, new Vector3f(g.c()).mul(pull), g.size() * pull, g.argb(), camRot);
					}
				});
				glows.clear();
			}
		}
	}

	// ------------------------------------------------------------------ primitives

	public static void basis(Vector3f n, Vector3f a, Vector3f b) {
		Vector3f ref = Math.abs(n.y) < 0.9F ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
		a.set(ref).cross(n).normalize();
		b.set(n).cross(a).normalize();
	}

	private static void vtx(VertexConsumer vc, PoseStack.Pose pose, Vector3f p, int color, float u, float v) {
		vc.addVertex(pose, p.x, p.y, p.z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT)
				.setNormal(0.0F, 1.0F, 0.0F);   // normale brute (repère caméra) : jamais assombri par l'éclairage, même sur un bras animé
	}

	/**
	 * Quadrilatère écrit avec sa face AVANT tournée vers la caméra. Dans ce Minecraft, l'envers d'une face (rendu sans
	 * élimination) est éclairé comme si sa normale pointait vers le bas : une flamme vue « de dos » devenait brun sombre.
	 * On teste donc le sens des sommets dans le repère de la caméra et on l'inverse si besoin (même dessin des deux côtés).
	 */
	static void quad(VertexConsumer vc, PoseStack.Pose pose, Vector3f a, Vector3f b, Vector3f c, Vector3f d, int color, float ua, float va,
			float ub, float vb, float uc, float vcc, float ud, float vd) {
		Vector3f wa = pose.pose().transformPosition(new Vector3f(a));
		Vector3f wb = pose.pose().transformPosition(new Vector3f(b)).sub(wa);
		Vector3f wc = pose.pose().transformPosition(new Vector3f(c)).sub(wa);
		if (wb.cross(wc).dot(wa) > 0.0F) {
			// face avant tournée à l'opposé de la caméra : sommets dans l'autre sens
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

	/** Quadrilatère visible des deux côtés : la face tournée vers la caméra (voir quad). */
	static void quad2(VertexConsumer vc, PoseStack.Pose pose, Vector3f a, Vector3f b, Vector3f c, Vector3f d, int color, float ua, float va,
			float ub, float vb, float uc, float vcc, float ud, float vd) {
		quad(vc, pose, a, b, c, d, color, ua, va, ub, vb, uc, vcc, ud, vd);
	}

	/** Carré face caméra, rectangle uv = {u0, v0, u1, v1}. */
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

	/** Deux flammes croisées le long d'un axe (repère quelconque, sans caméra : couches du corps). */
	public static void crossFlame(VertexConsumer vc, PoseStack.Pose pose, Vector3f base, Vector3f axis, float h, float w, int color, int frame, float time,
			Vector3f lift) {
		// flamme simulée dans Blender (planche flame_flip) sur deux plans croisés le long de l'axe, dans le repère du bras
		Vector3f ax = new Vector3f(axis).normalize();
		Vector3f a = new Vector3f(), b = new Vector3f();
		basis(ax, a, b);
		// fondu enchaîné entre deux images voisines de la planche (pas de saccade)
		float ft = time * 0.9F + frame * 7;
		int fa = Math.floorMod((int) Math.floor(ft), 32), fb = (fa + 1) % 32;
		float fk = ft - (float) Math.floor(ft);
		float al = (color >>> 24) / 255.0F;
		int ca = argb(al * Math.min(1.0F, (1.0F - fk) * 1.4F), color), cb = argb(al * Math.min(1.0F, fk * 1.4F), color);
		float H = h * 1.15F;
		Vector3f b0 = new Vector3f(ax).mul(-H * 0.14F).add(base);
		Vector3f top = new Vector3f(ax).mul(H).add(b0);
		for (Vector3f s : new Vector3f[] {a.mul(H * 0.25F), b.mul(H * 0.25F)}) {
			for (int pass = 0; pass < 2; pass++) {
				int fr = pass == 0 ? fa : fb;
				float u0 = (fr % 8) / 8.0F, u1 = u0 + 0.125F, v0 = (fr / 8) / 4.0F, v1 = v0 + 0.25F;
				quad2(vc, pose, new Vector3f(b0).sub(s), new Vector3f(b0).add(s), new Vector3f(top).add(s), new Vector3f(top).sub(s), pass == 0 ? ca : cb,
						u0, v1, u1, v1, u1, v0, u0, v0);
			}
		}
	}

	/** Lueur additive (rendu « lightning », sans texture). */
	static void glowFan(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float size, int argb, Quaternionf camera) {
		Vector3f w = pose.pose().transformPosition(new Vector3f(c));
		float a = (argb >>> 24) / 255.0F;
		int rgb = argb & 0xFFFFFF;
		int cCenter = argb(a, rgb), cMid = argb(a * 0.42F, rgb), cOut = argb(a * 0.12F, rgb), cEdge = argb(0.0F, rgb);
		int seg = 24;
		Vector3f[] mid = new Vector3f[seg + 1], out = new Vector3f[seg + 1], edge = new Vector3f[seg + 1];
		for (int i = 0; i <= seg; i++) {
			float ang = i * Mth.TWO_PI / seg;
			Vector3f o = new Vector3f(Mth.cos(ang), Mth.sin(ang), 0.0F).rotate(camera);
			mid[i] = new Vector3f(o).mul(size * 0.28F).add(w);
			out[i] = new Vector3f(o).mul(size * 0.6F).add(w);
			edge[i] = new Vector3f(o).mul(size).add(w);
		}
		for (int i = 0; i < seg; i++) {
			band(vc, w, w, mid[i + 1], mid[i], cCenter, cCenter, cMid, cMid);
			band(vc, mid[i], mid[i + 1], out[i + 1], out[i], cMid, cMid, cOut, cOut);
			band(vc, out[i], out[i + 1], edge[i + 1], edge[i], cOut, cOut, cEdge, cEdge);
		}
	}

	/**
	 * Quadrilatère de lueur (positions déjà dans le repère de la caméra, caméra à l'origine) écrit UNE seule fois, face
	 * avant tournée vers la caméra. Jamais deux exemplaires superposés (un par sens) : découpés en triangles selon des
	 * diagonales différentes, ils se disputent la profondeur triangle par triangle dans la transparence triée au pixel
	 * de 26.3, ce qui faisait des éclats bleu pâle à bords droits autour du soleil de l'Entei.
	 */
	private static void band(VertexConsumer vc, Vector3f a, Vector3f b, Vector3f c, Vector3f d, int ca, int cb, int cc, int cd) {
		// normale par les diagonales (marche aussi pour un triangle a = b)
		Vector3f n = new Vector3f(c).sub(a).cross(new Vector3f(d).sub(b));
		if (n.dot(a) > 0.0F) {
			lv(vc, d, cd);
			lv(vc, c, cc);
			lv(vc, b, cb);
			lv(vc, a, ca);
			return;
		}
		lv(vc, a, ca);
		lv(vc, b, cb);
		lv(vc, c, cc);
		lv(vc, d, cd);
	}

	private static void lv(VertexConsumer vc, Vector3f p, int color) {
		vc.addVertex(p.x, p.y, p.z).setColor(color);
	}

	// ------------------------------------------------------------------ mèches de flammes 3D (style du soleil Prometheus)

	private static final Vector3f UP = new Vector3f(0, 1, 0);

	/** Couleur d'une mèche selon la position le long d'elle (0 = base, 1 = pointe) : aplats aux transitions douces. */
	static int strandColor(float u, boolean dark) {
		int c;
		if (dark) {
			c = lerpRgb(0xFFE890, 0xFFB238, sm((u - 0.08F) / 0.1F));
			c = lerpRgb(c, 0xF06A1A, sm((u - 0.34F) / 0.1F));
			c = lerpRgb(c, 0xC0280C, sm((u - 0.6F) / 0.1F));
			c = lerpRgb(c, 0x6A0E06, sm((u - 0.84F) / 0.1F));
		} else {
			c = lerpRgb(0xFFF6C0, 0xFFDC50, sm((u - 0.08F) / 0.1F));
			c = lerpRgb(c, 0xFFA22E, sm((u - 0.36F) / 0.1F));
			c = lerpRgb(c, 0xFF6E1E, sm((u - 0.64F) / 0.1F));
			c = lerpRgb(c, 0xE0441A, sm((u - 0.86F) / 0.09F));
		}
		return c;
	}

	static int mulRgb(int a, int b) {
		int r = (a >> 16 & 255) * (b >> 16 & 255) / 255;
		int g = (a >> 8 & 255) * (b >> 8 & 255) / 255;
		int bl = (a & 255) * (b & 255) / 255;
		return 0xFF000000 | r << 16 | g << 8 | bl;
	}

	/**
	 * Mèche de flamme 3D, comme les flammes du soleil Prometheus (Soru) : tube opaque dont l'axe part de base selon dir,
	 * ondule dans deux directions (de plus en plus vers la pointe), se courbe vers lift (le feu monte), s'effile jusqu'à
	 * une pointe fine en palpitant ; couleur du blanc-jaune à la base au rouge à la pointe ; contour par coque inversée
	 * (rouge-brun, presque noir pour les flammes sombres de l'Entei) ; fond fermé.
	 * @param rad   rayon à la base
	 * @param tint  teinte multipliée (0xFFFFFF = aucune)
	 * @param lift  direction vers laquelle la mèche se courbe (le haut du monde dans le repère du PoseStack)
	 * @param U     tronçons le long de la mèche, SIDES côtés du tube
	 */
	public static void strand(VertexConsumer vc, PoseStack.Pose pose, Vector3f base, Vector3f dir, float L, float rad, float time, int seed,
			int tint, boolean dark, Vector3f lift, int U, int SIDES) {
		strand(vc, pose, base, dir, L, rad, time, seed, tint, dark, lift, U, SIDES, false);
	}

	/**
	 * Même mèche ; glowPass = sa lueur (rendu additif « lightning ») : une enveloppe plus large dont l'intensité baisse vers
	 * la pointe et sur la silhouette (halo doux qui suit la forme de la flamme, pas de bord net).
	 */
	public static void strand(VertexConsumer vc, PoseStack.Pose pose, Vector3f base, Vector3f dir, float L, float rad, float time, int seed,
			int tint, boolean dark, Vector3f lift, int U, int SIDES, boolean glowPass) {
		if (L <= 0.02F || rad <= 0.002F) {
			return;
		}
		Vector3f d = new Vector3f(dir).normalize();
		Vector3f e1 = new Vector3f(d).cross(0, 1, 0);
		if (e1.lengthSquared() < 1.0E-4F) {
			e1.set(1, 0, 0);
		}
		e1.normalize();
		Vector3f e2 = new Vector3f(d).cross(e1).normalize();
		float ph = hash(seed, 7) * Mth.TWO_PI;
		float speed = 0.85F + 0.4F * hash(seed, 9);
		float curl = 0.22F + 0.12F * hash(seed, 11);
		Vector3f[] c = new Vector3f[U + 1];
		for (int k = 0; k <= U; k++) {
			float u = (float) k / U;
			float wv = Mth.sin(ph + u * 4.2F - time * 0.45F * speed), wv2 = Mth.cos(ph * 1.3F + u * 3.1F - time * 0.38F * speed);
			float u14 = (float) Math.pow(u, 1.4F);
			c[k] = new Vector3f(base).add(new Vector3f(d).mul(L * u)).add(new Vector3f(lift).mul(L * curl * u * u))
					.add(new Vector3f(e1).mul(L * 0.2F * u14 * wv)).add(new Vector3f(e2).mul(L * 0.12F * u14 * wv2));
		}
		Vector3f[][] ring = new Vector3f[U + 1][SIDES], shell = new Vector3f[U + 1][SIDES];
		int[][] col = new int[U + 1][SIDES];
		float minW = Math.max(0.006F, rad * 0.04F);
		for (int k = 0; k <= U; k++) {
			float u = (float) k / U;
			Vector3f tg = new Vector3f(c[Math.min(U, k + 1)]).sub(c[Math.max(0, k - 1)]).normalize();
			Vector3f n1 = new Vector3f(tg).cross(e2);
			if (n1.lengthSquared() < 1.0E-4F) {
				n1 = new Vector3f(tg).cross(e1);
			}
			n1.normalize();
			Vector3f n2 = new Vector3f(tg).cross(n1).normalize();
			float w = rad * (float) Math.pow(1 - u, 0.85F) * (1.0F + 0.22F * Mth.sin(u * 8 - time * 0.6F * speed + ph)) + minW;
			int base0 = strandColor(u, dark);
			for (int q = 0; q < SIDES; q++) {
				float ang = q * Mth.TWO_PI / SIDES;
				Vector3f off = new Vector3f(n1).mul(Mth.cos(ang)).add(new Vector3f(n2).mul(Mth.sin(ang)));
				ring[k][q] = new Vector3f(c[k]).add(new Vector3f(off).mul(w));
				// ombrage doux : la partie tournée vers la caméra est plus claire (cœur chaud), les bords rougissent
				Vector3f pw = pose.pose().transformPosition(new Vector3f(ring[k][q]));
				Vector3f nw = pose.normal().transform(new Vector3f(off)).normalize();
				float facing = Math.max(0.0F, nw.dot(pw.negate().normalize()));
				if (glowPass) {
					shell[k][q] = new Vector3f(c[k]).add(new Vector3f(off).mul(w * 1.9F + rad * 0.15F));
					float a = (dark ? 0.22F : 0.3F) * (1.0F - u * 0.85F) * (float) Math.pow(facing, 1.3F);
					col[k][q] = argb(a, dark ? 0xFF5A14 : 0xFF9A30);
				} else {
					int edge = lerpRgb(base0, dark ? 0x8A1608 : 0xD8401A, 0.55F);
					int cc = lerpRgb(edge, base0, sm((facing - 0.05F) / 0.55F));
					cc = lerpRgb(cc, dark ? 0xFFE0A0 : 0xFFF8E0, 0.35F * sm((facing - 0.75F) / 0.25F) * (1.0F - u));
					col[k][q] = mulRgb(cc, tint);
				}
			}
		}
		if (glowPass) {
			for (int k = 0; k < U; k++) {
				for (int q = 0; q < SIDES; q++) {
					int q2 = (q + 1) % SIDES;
					glowQuad(vc, pose, shell[k][q], shell[k + 1][q], shell[k + 1][q2], shell[k][q2], col[k][q], col[k + 1][q], col[k + 1][q2], col[k][q2]);
				}
			}
			return;
		}
		// contour fin, de la couleur du feu (une coque à peine plus large : un liseré, pas un trait noir)
		int line = dark ? 0xFF9A2008 : 0xFFD24A14;
		float vw = rampV(RAMP_WHITE), uw = rampU(0.5F);
		for (int k = 0; k < U; k++) {
			Vector3f mid = c[k];
			float u0 = (float) k / U, u1 = (float) (k + 1) / U;
			float w0 = rad * (float) Math.pow(1 - u0, 0.85F) * 0.12F + rad * 0.025F, w1 = rad * (float) Math.pow(1 - u1, 0.85F) * 0.12F + rad * 0.025F;
			for (int q = 0; q < SIDES; q++) {
				int q2 = (q + 1) % SIDES;
				Vector3f out = new Vector3f(ring[k][q]).add(ring[k + 1][q2]).mul(0.5F).sub(mid);
				oriented(vc, pose, ring[k][q], ring[k + 1][q], ring[k + 1][q2], ring[k][q2], col[k][q], col[k + 1][q], col[k + 1][q2], col[k][q2], out, false,
						uw, vw);
				Vector3f h0 = grow(ring[k][q], c[k], w0), h1 = grow(ring[k + 1][q], c[k + 1], w1), h2 = grow(ring[k + 1][q2], c[k + 1], w1),
						h3 = grow(ring[k][q2], c[k], w0);
				Vector3f oo = new Vector3f(h0).add(h2).mul(0.5F).sub(mid);
				oriented(vc, pose, h0, h1, h2, h3, line, line, line, line, oo, true, uw, vw);
			}
		}
		// fond de la mèche (fermé : vue d'en dessous, pas de tube creux)
		Vector3f back = new Vector3f(c[0]).sub(c[1]);
		for (int q = 0; q < SIDES; q++) {
			int q2 = (q + 1) % SIDES;
			oriented(vc, pose, c[0], ring[0][q], ring[0][q2], c[0], col[0][q], col[0][q], col[0][q2], col[0][q2], back, false, uw, vw);
		}
	}

	/** Point p écarté de by depuis l'axe c (coque du contour). */
	private static Vector3f grow(Vector3f p, Vector3f c, float by) {
		Vector3f o = new Vector3f(p).sub(c);
		float l = o.length();
		return l < 1.0E-5F ? new Vector3f(p) : o.mul((l + by) / l).add(c);
	}

	/** Quadrilatère de lueur additive (sommets placés par le PoseStack, rendu « lightning » : position + couleur). */
	private static void glowQuad(VertexConsumer vc, PoseStack.Pose pose, Vector3f a, Vector3f b, Vector3f c, Vector3f d, int ca, int cb, int cc, int cd) {
		if (((ca | cb | cc | cd) >>> 24) == 0) {
			return;
		}
		// une seule fois, face à la caméra (voir band)
		band(vc, pose.pose().transformPosition(new Vector3f(a)), pose.pose().transformPosition(new Vector3f(b)),
				pose.pose().transformPosition(new Vector3f(c)), pose.pose().transformPosition(new Vector3f(d)), ca, cb, cc, cd);
	}

	/**
	 * Quadrilatère orienté (comme SoruHomies.quad) : face avant tournée du côté out (rendu qui élimine les faces arrière) ;
	 * reverse = l'inverse (coque de contour : seul son intérieur se voit).
	 */
	private static void oriented(VertexConsumer vc, PoseStack.Pose pose, Vector3f a, Vector3f b, Vector3f c, Vector3f d, int ca, int cb, int cc,
			int cd, Vector3f out, boolean reverse, float u, float v) {
		Vector3f n = new Vector3f(c).sub(a).cross(new Vector3f(d).sub(b));
		boolean ccw = n.dot(out) >= 0;
		if (ccw != reverse) {
			vtx(vc, pose, a, ca, u, v);
			vtx(vc, pose, b, cb, u, v);
			vtx(vc, pose, c, cc, u, v);
			vtx(vc, pose, d, cd, u, v);
		} else {
			vtx(vc, pose, d, cd, u, v);
			vtx(vc, pose, c, cc, u, v);
			vtx(vc, pose, b, cb, u, v);
			vtx(vc, pose, a, ca, u, v);
		}
	}

	// ------------------------------------------------------------------ volumes cel (opaques)

	/**
	 * Ellipsoïde cel-shadé : chaque sommet lit la rampe selon son orientation vers la caméra (bord sombre -> cœur clair),
	 * plus des bandes qui défilent (le feu bouillonne). Repère : centre c, demi-axes (rx, ry, rz) tournés par rot.
	 * @param outline épaisseur du contour (0 = aucun) : coque inversée gonflée, couleur de la rampe outlineRow
	 */
	public static void blob(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float rx, float ry, float rz, Quaternionf rot, int ramp,
			int outlineRow, float outline, float time, float turb, int slices, int stacks) {
		blob(vc, pose, c, rx, ry, rz, rot, ramp, outlineRow, outline, time, turb, 0.0F, slices, stacks);
	}

	/**
	 * Même chose ; swirl > 0 : des bandes de plasma tourbillonnent à la surface (soleil de l'Entei), en spirale qui tourne
	 * autour de l'axe vertical et monte, découpées en aplats par la rampe.
	 */
	public static void blob(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float rx, float ry, float rz, Quaternionf rot, int ramp,
			int outlineRow, float outline, float time, float turb, float swirl, int slices, int stacks) {
		float vRamp = rampV(ramp), vOut = rampV(outlineRow);
		Vector3f[][] pos = new Vector3f[stacks + 1][slices + 1];
		Vector3f[][] nrm = new Vector3f[stacks + 1][slices + 1];
		float[][] lum = new float[stacks + 1][slices + 1];
		for (int j = 0; j <= stacks; j++) {
			float ph = (float) j / stacks * Mth.PI;
			for (int i = 0; i <= slices; i++) {
				float th = (float) i / slices * Mth.TWO_PI;
				float sx = Mth.sin(ph) * Mth.cos(th), sy = Mth.cos(ph), sz = Mth.sin(ph) * Mth.sin(th);
				float bump = 1.0F + turb * 0.5F * (Mth.sin(sx * 4.0F + time * 0.35F) * Mth.cos(sy * 3.0F - time * 0.27F));
				Vector3f p = new Vector3f(sx * rx * bump, sy * ry * bump, sz * rz * bump);
				Vector3f n = new Vector3f(sx / rx, sy / ry, sz / rz).normalize();
				if (rot != null) {
					p.rotate(rot);
					n.rotate(rot);
				}
				p.add(c);
				pos[j][i] = p;
				nrm[j][i] = n;
				// orientation vers la caméra dans le repère de la caméra (le PoseStack peut être celui d'un bras animé)
				Vector3f pw = pose.pose().transformPosition(new Vector3f(p));
				Vector3f nw = pose.normal().transform(new Vector3f(n)).normalize();
				float f = Math.max(0.0F, nw.dot(pw.negate().normalize()));
				float flick = turb * (Mth.sin(sx * 7.0F + sy * 5.0F - time * 0.55F) * 0.6F + Mth.sin(sz * 9.0F + time * 0.43F) * 0.4F);
				if (swirl > 0.0F) {
					float ang = (float) Mth.atan2(sz, sx);
					flick += swirl * (Mth.sin(ang * 4.0F + sy * 6.5F - time * 0.22F + Mth.sin(sy * 3.0F + time * 0.09F) * 1.6F) * 0.65F
							+ Mth.sin(ang * 7.0F - sy * 9.0F + time * 0.31F) * 0.35F) - swirl * 0.08F;
				}
				lum[j][i] = Mth.clamp(0.05F + 0.95F * (float) Math.pow(f, 0.7F) + 0.12F * Math.max(0.0F, nw.y) + flick, 0.0F, 1.0F);
			}
		}
		for (int j = 0; j < stacks; j++) {
			for (int i = 0; i < slices; i++) {
				// sens : faces extérieures (élimination des faces arrière)
				sv(vc, pose, pos[j][i], lum[j][i], vRamp);
				sv(vc, pose, pos[j][i + 1], lum[j][i + 1], vRamp);
				sv(vc, pose, pos[j + 1][i + 1], lum[j + 1][i + 1], vRamp);
				sv(vc, pose, pos[j + 1][i], lum[j + 1][i], vRamp);
			}
		}
		if (outline > 0.0F) {
			for (int j = 0; j < stacks; j++) {
				for (int i = 0; i < slices; i++) {
					// coque gonflée, sens inverse : seules ses faces arrière (le bord de la silhouette) se voient
					sv(vc, pose, new Vector3f(nrm[j + 1][i]).mul(outline).add(pos[j + 1][i]), 0.5F, vOut);
					sv(vc, pose, new Vector3f(nrm[j + 1][i + 1]).mul(outline).add(pos[j + 1][i + 1]), 0.5F, vOut);
					sv(vc, pose, new Vector3f(nrm[j][i + 1]).mul(outline).add(pos[j][i + 1]), 0.5F, vOut);
					sv(vc, pose, new Vector3f(nrm[j][i]).mul(outline).add(pos[j][i]), 0.5F, vOut);
				}
			}
		}
	}

	private static void sv(VertexConsumer vc, PoseStack.Pose pose, Vector3f p, float lum, float vRamp) {
		vtx(vc, pose, p, 0xFFFFFFFF, rampU(lum), vRamp);
	}
}
