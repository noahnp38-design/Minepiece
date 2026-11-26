package minepiece.noah.client.phoenix;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import minepiece.noah.client.mera.FlameMesh;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Flammes bleues (et dorées) du phénix : rubans croisés effilés et ondulants (même moteur que le Mera Mera no Mi, textures
 * recolorées en bleu : textures/fx/phoenix), qui jaillissent de la pointe des plumes et des localisateurs « loc_* » des
 * modèles, et suivent donc exactement l'animation. Translucides et émissives, aucune dépendance aux shaders.
 */
public final class PhoenixFlames {
	public static final Identifier FLAME = MinePiece.id("textures/fx/phoenix/flame.png");
	public static final Identifier FLAME_GOLD = MinePiece.id("textures/fx/phoenix/flame_gold.png");
	/** Flamme claire (cyan -> blanc, sans bleu sombre) des langues de feu du phénix complet : lumineuse même en plein jour. */
	public static final Identifier FLAME_BRIGHT = MinePiece.id("textures/fx/phoenix/flame_bright.png");
	public static final Identifier GLOW = MinePiece.id("textures/fx/phoenix/glow.png");
	public static final Identifier GLOW_GOLD = MinePiece.id("textures/fx/phoenix/glow_gold.png");
	public static final Identifier RING = MinePiece.id("textures/fx/phoenix/ring.png");
	public static final Identifier SHOCK = MinePiece.id("textures/fx/phoenix/shock.png");
	public static final Identifier TRAIL = MinePiece.id("textures/fx/phoenix/trail.png");
	public static final Identifier TRAIL_GOLD = MinePiece.id("textures/fx/phoenix/trail_gold.png");
	public static final Identifier CORE = MinePiece.id("textures/fx/phoenix/core.png");
	public static final Identifier EMBER = MinePiece.id("textures/fx/phoenix/ember.png");
	public static final Identifier CHAIN = MinePiece.id("textures/fx/phoenix/chain.png");

	private PhoenixFlames() {}

	public static RenderType type(Identifier tex) {
		return RenderTypes.entityTranslucentEmissive(tex);
	}

	/**
	 * Flammes à la pointe des plumes d'un modèle posé.
	 *
	 * @param gold  true = seulement les flammes dorées (crête, plumes de traîne), false = seulement les bleues
	 * @param lod   0 = tout, 1 = primaires / queue / localisateurs seulement, 2 = rien
	 * @param boost allongement (vol rapide, techniques)
	 */
	public static void feathers(VertexConsumer vc, PoseStack.Pose pose, BbModel model, Matrix4f[] mats, boolean[] hidden, float time,
			boolean gold, int lod, float boost, float alpha) {
		feathers(vc, pose, model, mats, hidden, time, gold, lod, boost, alpha, Style.CLASSIC);
	}

	/**
	 * Allure des flammes des plumes.
	 * @param len   allongement des langues
	 * @param width élargissement
	 * @param rise  > 0 : les langues remontent de cette part vers le haut du modèle (sinon valeurs d'origine)
	 * @param back  les langues filent vers l'arrière (traînée de feu, comme les ailes de Marco)
	 * @param extra langue secondaire plus courte à côté de chaque primaire / secondaire (feu plus dense)
	 * @param tint  teinte des langues (cyan saturé : un feu bleu vif, même en plein jour)
	 */
	public record Style(float len, float width, float rise, float back, boolean extra, int tint) {
		public static final Style CLASSIC = new Style(1.0F, 1.0F, 0.0F, 0.0F, false, 0xFFFFFF);
		/** Ailes de feu de la forme hybride : grandes langues qui montent et filent vers l'arrière. */
		public static final Style HYBRID = new Style(1.3F, 1.35F, 0.95F, 0.5F, true, 0x9CEEFF);
		/** En vol couché, le « haut » du corps pointe vers l avant : les langues suivent la plume et traînent derrière. */
		public static final Style HYBRID_FLIGHT = new Style(1.2F, 1.05F, 0.2F, 0.0F, true, 0x9CEEFF);
		/** Phénix complet : ailes horizontales ; les langues filent vers l arrière en remontant, larges et denses. */
		public static final Style FULL = new Style(0.85F, 1.0F, 0.5F, 0.8F, true, 0x9CEEFF);
		/** Phénix complet lancé : flammes étirées vers l arrière, plus longues. */
		public static final Style FULL_FAST = new Style(1.15F, 0.85F, 0.15F, 1.2F, true, 0x9CEEFF);
	}

	public static void feathers(VertexConsumer vc, PoseStack.Pose pose, BbModel model, Matrix4f[] mats, boolean[] hidden, float time,
			boolean gold, int lod, float boost, float alpha, Style st) {
		if (lod >= 2 || alpha <= 0.01F) return;
		Vector3f b = new Vector3f(), t = new Vector3f(), d = new Vector3f();
		int seed = 0;
		for (BbModel.Feather f : model.feathers) {
			seed++;
			if (f.gold() != gold) continue;
			if (hidden != null && hidden[f.bone()]) continue;
			char k = f.kind();
			if (k == 'c') continue;
			if (lod == 1 && (k == 'm' || k == 'e')) continue;
			if (lod == 1 && k != 'p' && k != 't' && k != 'l' && k != 'g') continue;
			Matrix4f m = mats[f.bone()];
			if (BbModel.tiny(m)) continue;
			m.transformPosition(b.set(f.bx(), f.by(), f.bz()));
			m.transformPosition(t.set(f.tx(), f.ty(), f.tz()));
			d.set(t).sub(b);
			float len = d.length();
			if (len < 1.0E-4F) continue;
			d.div(len);
			float k1 = switch (k) {
				case 'p' -> 0.75F;
				case 's' -> 0.42F;
				case 't' -> f.width() < 3.5F ? 0.32F : 0.4F;
				case 'g' -> 0.65F;
				case 'w' -> 0.85F;
				case 'm' -> 0.3F;
				case 'e' -> 1.1F;
				default -> 1.0F;    // localisateur : sa propre longueur
			};
			// les flammes des pointes remontent et s enroulent (feu vivant) : on penche la langue vers le haut du modèle
			if (k == 'p' || k == 'm' || k == 's') {
				Vector3f up = m.transformDirection(new Vector3f(0, 1, 0)).normalize();
				float rise = st.rise() > 0.0F ? st.rise() * (k == 'p' ? 1.0F : 0.8F) : (k == 'p' ? 0.55F : 0.4F);
				d.add(up.mul(rise));
				if (st.back() > 0.0F) d.add(m.transformDirection(new Vector3f(0, 0, 1)).normalize().mul(st.back()));
				d.normalize();
			}
			float l = len * k1 * st.len() * (1.0F + 0.45F * boost);
			float w = (k == 'l' ? len * 0.55F : k == 'm' ? len * 0.42F : len * 0.28F) * (k == 'p' ? 1.0F : 0.9F) * st.width();
			Vector3f start = k == 'l' ? new Vector3f(b) : new Vector3f(t).sub(new Vector3f(d).mul(len * 0.12F));
			int c = FlameMesh.argb(alpha * (k == 'l' ? 0.9F : 0.95F), gold ? 0xFFFFFF : st.tint());   // l'or reste or
			if (k == 'm' || k == 'e') {
				// bord entier d une masse de flammes : plusieurs langues réparties sur toute la largeur, de longueurs différentes
				Vector3f side = m.transformDirection(new Vector3f(f.sx(), f.sy(), f.sz()));
				int n = (k == 'm' ? 5 : 4) + (st.extra() ? 2 : 0);
				float sw = side.length() * 2.0F / n;
				for (int i = 0; i < n; i++) {
					float u = (i + 0.5F) / n * 2.0F - 1.0F;
					float h = FlameMesh.hash(seed * 31 + i * 7);
					Vector3f sp = new Vector3f(start).add(new Vector3f(side).mul(u));
					float ll = (k == 'e' ? len * 1.1F : len * 0.32F) * st.len() * (0.7F + 0.6F * h) * (1.0F + 0.45F * boost);
					FlameMesh.tongue(vc, pose, sp, d, ll, sw * 1.15F * (st.extra() ? 1.25F : 1.0F), time * 2.2F, seed * 0.37F + i * 1.3F, 0.3F, c, 4);
				}
				continue;
			}
			FlameMesh.tongue(vc, pose, start, d, l, w, time * 2.2F, seed * 0.37F, 0.22F, c, lod == 0 ? 5 : 3);
			if (st.extra() && lod == 0 && (k == 'p' || k == 's')) {
				// seconde langue plus courte, décalée sur le côté de la plume : un feu plus dense, qui ne laisse pas voir de trous
				Vector3f side = m.transformDirection(new Vector3f(f.sx(), f.sy(), f.sz()));
				float h = FlameMesh.hash(seed * 17 + 5);
				Vector3f sp = new Vector3f(start).add(side.mul(h > 0.5F ? 0.7F : -0.7F)).sub(new Vector3f(d).mul(len * 0.25F));
				FlameMesh.tongue(vc, pose, sp, d, l * (0.5F + 0.25F * h), w * 0.8F, time * 2.5F, seed * 0.37F + 4.1F, 0.28F, c, 4);
			}
		}
	}

	/**
	 * Étincelles qui s'échappent des pointes des flammes des ailes et montent en s'éteignant (boucle sans état : chaque
	 * étincelle renaît sur une autre plume à chaque cycle). Repère du joueur (Y vers le bas). cam : rotation « face caméra ».
	 */
	public static void sparks(VertexConsumer vc, PoseStack.Pose pose, BbModel model, Matrix4f[] mats, float time, int count, float alpha,
			float size, Quaternionf cam) {
		int n = model.feathers.size();
		if (alpha <= 0.01F || n == 0) return;
		Vector3f tip = new Vector3f();
		for (int i = 0; i < count; i++) {
			float h1 = FlameMesh.hash(i * 13 + 3), h2 = FlameMesh.hash(i * 29 + 11), h3 = FlameMesh.hash(i * 47 + 5);
			float life = 16.0F + 14.0F * h2;
			float age = time + h1 * life;
			int cycle = (int) Math.floor(age / life);
			float s = (age - cycle * life) / life;
			BbModel.Feather f = model.feathers.get((int) (FlameMesh.hash(i * 71 + cycle * 7919) * n) % n);
			if (f.gold() || f.kind() == 'c') continue;
			Matrix4f m = mats[f.bone()];
			if (BbModel.tiny(m)) continue;
			m.transformPosition(tip.set(f.tx(), f.ty(), f.tz()));
			float sway = (float) Math.sin(time * 0.3F + i) * 0.08F * s;
			Vector3f p = new Vector3f(tip).add((h3 - 0.5F) * 0.5F * s + sway, -1.1F * s - 0.4F * s * s, (h1 - 0.5F) * 0.5F * s);
			float a = alpha * (s < 0.15F ? s / 0.15F : 1.0F - (s - 0.15F) / 0.85F);
			FlameMesh.glow(vc, pose, p, size * (1.0F - 0.5F * s) * (0.7F + 0.6F * h2), FlameMesh.argb(a, 0xFFFFFF), cam, h1 * 6.0F);
		}
	}

	/** Couronne de langues de flamme autour d'un point (aura, cocon, régénération, explosion). */
	public static void burst(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float r, int count, float len, float width, float time,
			float alpha, int seed, Vector3f up) {
		for (int i = 0; i < count; i++) {
			float h1 = FlameMesh.hash(seed + i * 31), h2 = FlameMesh.hash(seed + i * 57 + 7);
			float y = 1.0F - 2.0F * (i + 0.5F) / count;
			float rad = (float) Math.sqrt(Math.max(0.0F, 1.0F - y * y));
			float th = i * 2.39996F + time * 0.05F + h1;
			Vector3f n = new Vector3f((float) Math.cos(th) * rad, y, (float) Math.sin(th) * rad);
			// les flammes montent : on penche chaque langue vers "up"
			Vector3f dir = new Vector3f(n).add(new Vector3f(up).mul(0.9F)).normalize();
			Vector3f base = new Vector3f(n).mul(r).add(c);
			FlameMesh.tongue(vc, pose, base, dir, len * (0.7F + 0.6F * h2), width * (0.8F + 0.4F * h1), time * 2.4F, seed + i, 0.25F,
					FlameMesh.argb(alpha, 0xFFFFFF), 4);
		}
	}

	public static void glow(VertexConsumer vc, PoseStack.Pose pose, Vector3f c, float size, float alpha, int rgb, Quaternionf cam, float roll) {
		if (alpha <= 0.01F) return;
		FlameMesh.glow(vc, pose, c, size, FlameMesh.argb(alpha, rgb), cam, roll);
	}
}
