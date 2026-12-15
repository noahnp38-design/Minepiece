package minepiece.noah.client.haki.lightning;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.client.gura.GuraMesh;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Éclairs du Haki des Rois en 3D, réutilisables par toutes les attaques (pas la foudre de Minecraft) : tracé procédural
 * (ProceduralLightningMesh), attaché à un point qui peut bouger (poing animé, bras, sol, point du monde), qui pousse en
 * quelques ticks, crépite, puis disparaît d'un coup. Trois couches, dans cet ordre :
 * <ol>
 *   <li>halo rouge sombre transparent (#650009), large ;</li>
 *   <li>bordure rouge lumineuse (#FF142D, cœur de bordure #FF5151) ;</li>
 *   <li>cœur noir opaque (#080508), toujours visible par-dessus la lumière (rien n'est additif).</li>
 * </ol>
 * Rubans face à la caméra le long de chaque ligne brisée. Nombre d'éclairs limité ; loin de la caméra, le halo saute.
 */
public final class HakiLightningRenderer {
	public static final int HALO = 0x650009, EDGE = 0xFF142D, EDGE_HOT = 0xFF5151, CORE = 0x080508;
	/** Profil doux du halo, en travers du ruban seulement (le glow rond, étiré sur un grand halo, faisait de gros pixels). */
	private static final net.minecraft.resources.Identifier HALO_TEX = minepiece.noah.MinePiece.id("textures/fx/haki/lightning_halo.png");
	private static final int MAX_BOLTS = 320;

	/** Origine de l'éclair à cette image (fraction de tick 0..1, pour interpoler) : fixe ou attachée à ce qui bouge. */
	@FunctionalInterface
	public interface Anchor extends Function<Float, Vec3> {
		static Anchor fixed(Vec3 p) {
			return t -> p;
		}
	}

	private static final class Bolt {
		final Anchor origin;
		final ProceduralLightningMesh mesh;
		final double born;
		final float life, grow, intensity;
		final long seed;
		/** Couleurs (halo, bordure, cœur de bordure, cœur) : celles du Haki des Rois par défaut, ou une autre palette. */
		int halo = HALO, edge = EDGE, edgeHot = EDGE_HOT, core = CORE;

		Bolt(Anchor origin, ProceduralLightningMesh mesh, double born, float life, float grow, float intensity, long seed) {
			this.origin = origin;
			this.mesh = mesh;
			this.born = born;
			this.life = life;
			this.grow = grow;
			this.intensity = intensity;
			this.seed = seed;
		}
	}

	private static final List<Bolt> BOLTS = new ArrayList<>();

	private HakiLightningRenderer() {}

	public static void init() {
		LevelRenderEvents.COLLECT_SUBMITS.register(HakiLightningRenderer::render);
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.level == null) {
				BOLTS.clear();
				return;
			}
			double now = mc.level.getGameTime();
			BOLTS.removeIf(b -> now - b.born > b.life + 1);
		});
		ClientPlayConnectionEvents.DISCONNECT.register((h, c) -> BOLTS.clear());
	}

	/**
	 * Nouvel éclair : de origin(t) jusqu'à origin(t) + axis. width : largeur du tronc (blocs) ; life : durée (ticks, 3 à 8
	 * en général) ; grow : ticks pour atteindre toute sa longueur ; branches : ramifications ; intensity : 0..1 (opacité
	 * des couches lumineuses) ; seed : graine (même graine = même éclair chez tout le monde).
	 */
	public static void spawn(Anchor origin, Vec3 axis, float width, float life, float grow, int branches, float intensity, long seed) {
		spawn(origin, axis, width, life, grow, branches, intensity, seed, HALO, EDGE, EDGE_HOT, CORE);
	}

	/** Même éclair avec une autre palette (halo, bordure, cœur de bordure, cœur) : Gear 5, éclair blanc et bleu du Kaminari. */
	public static void spawn(Anchor origin, Vec3 axis, float width, float life, float grow, int branches, float intensity, long seed,
			int halo, int edge, int edgeHot, int core) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return;
		}
		if (BOLTS.size() >= MAX_BOLTS) {
			BOLTS.remove(0);
		}
		float jag = 0.2F + 0.12F * (float) ((seed >>> 7) % 100) / 100.0F;
		Bolt bolt = new Bolt(origin, ProceduralLightningMesh.build(axis, width, branches, jag, seed), mc.level.getGameTime(),
				life, Math.max(0.01F, grow), intensity, seed);
		bolt.halo = halo;
		bolt.edge = edge;
		bolt.edgeHot = edgeHot;
		bolt.core = core;
		BOLTS.add(bolt);
	}

	/** Éclair entre deux points fixes du monde. */
	public static void between(Vec3 from, Vec3 to, float width, float life, float grow, int branches, float intensity, long seed) {
		spawn(Anchor.fixed(from), to.subtract(from), width, life, grow, branches, intensity, seed);
	}

	public static void clear() {
		BOLTS.clear();
	}

	public static int count() {
		return BOLTS.size();
	}

	// ------------------------------------------------------------------ rendu

	private static void render(LevelRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || BOLTS.isEmpty()) {
			return;
		}
		var ls = ctx.levelState();
		double now = ls.gameTime + ls.worldPartialTicks;
		Vec3 cam = ls.cameraRenderState.pos;
		PoseStack ps = ctx.poseStack();
		SubmitNodeCollector col = ctx.submitNodeCollector();
		List<Object[]> live = new ArrayList<>();
		for (Bolt b : BOLTS) {
			float age = (float) (now - b.born);
			if (age < 0 || age > b.life) {
				continue;
			}
			Vec3 o = b.origin.apply(ls.worldPartialTicks);
			if (o == null || o.distanceToSqr(cam) > 200.0 * 200.0) {
				continue;
			}
			float reveal = Math.min(1.0F, age / b.grow);
			// crépite (opacité qui tremble), puis s'éteint d'un coup sur le dernier tick
			float flick = 0.78F + 0.22F * Mth.sin((float) (now * 3.7 + (b.seed & 255)));
			float fade = age > b.life - 1.0F ? Math.max(0.0F, b.life - age) : 1.0F;
			float thin = age > b.life - 1.5F ? 0.75F : 1.0F;
			live.add(new Object[] {b, o.subtract(cam), reveal, fade * flick, thin, o.distanceTo(cam)});
		}
		if (live.isEmpty()) {
			return;
		}
		RenderType glow = GuraMesh.glowType(GuraMesh.GLOW);
		col.submitCustomGeometry(ps, GuraMesh.glowType(HALO_TEX), (pose, vc) -> {
			for (Object[] l : live) {
				Bolt b = (Bolt) l[0];
				if ((double) l[5] < 96.0) {
					draw(vc, pose, b, (Vec3) l[1], (float) l[2], 4.6F * (float) l[4], GuraMesh.argb(0.4F * b.intensity * (float) l[3], b.halo));
				}
			}
		});
		col.order(1).submitCustomGeometry(ps, glow, (pose, vc) -> {
			for (Object[] l : live) {
				Bolt b = (Bolt) l[0];
				float a = (float) l[3];
				draw(vc, pose, b, (Vec3) l[1], (float) l[2], 2.4F * (float) l[4], GuraMesh.argb(0.95F * Math.max(0.35F, b.intensity) * a, b.edge));
				draw(vc, pose, b, (Vec3) l[1], (float) l[2], 1.5F * (float) l[4], GuraMesh.argb(0.75F * b.intensity * a, b.edgeHot));
			}
		});
		col.order(2).submitCustomGeometry(ps, glow, (pose, vc) -> {
			for (Object[] l : live) {
				Bolt b = (Bolt) l[0];
				draw(vc, pose, b, (Vec3) l[1], (float) l[2], 0.85F * (float) l[4], GuraMesh.argb(Math.min(1.0F, (float) l[3] * 1.2F), b.core));
			}
		});
	}

	/** Toutes les lignes d'un éclair, en rubans face à la caméra (la caméra est à l'origine du repère). */
	private static void draw(VertexConsumer vc, PoseStack.Pose pose, Bolt b, Vec3 o, float reveal, float widthScale, int color) {
		if ((color >>> 24) == 0) {
			return;
		}
		for (ProceduralLightningMesh.Polyline line : b.mesh.lines()) {
			Vec3[] p = line.points();
			float[] w = line.widths(), rv = line.reveal();
			if (rv[0] > reveal) {
				continue;
			}
			Vector3f prevL = null, prevR = null;
			for (int i = 0; i < p.length; i++) {
				Vec3 q = p[i];
				if (rv[i] > reveal) {
					// dernier morceau, coupé là où la croissance en est
					if (i == 0) {
						break;
					}
					float f = (reveal - rv[i - 1]) / Math.max(1.0E-4F, rv[i] - rv[i - 1]);
					q = p[i - 1].lerp(p[i], f);
				}
				Vec3 a = p[Math.max(0, i - 1)], c = p[Math.min(p.length - 1, i + 1)];
				Vector3f dir = new Vector3f((float) (c.x - a.x), (float) (c.y - a.y), (float) (c.z - a.z));
				Vector3f pos = new Vector3f((float) (o.x + q.x), (float) (o.y + q.y), (float) (o.z + q.z));
				Vector3f side = dir.cross(pos, new Vector3f());
				if (side.lengthSquared() < 1.0E-10F) {
					side.set(0, 1, 0);
				}
				side.normalize(w[i] * widthScale * 0.5F);
				Vector3f l = new Vector3f(pos).sub(side), r = new Vector3f(pos).add(side);
				if (prevL != null) {
					GuraMesh.v(vc, pose, prevL.x, prevL.y, prevL.z, color, 0.0F, 0.0F, 0, 0, 1, GuraMesh.FULL_BRIGHT);
					GuraMesh.v(vc, pose, l.x, l.y, l.z, color, 1.0F, 0.0F, 0, 0, 1, GuraMesh.FULL_BRIGHT);
					GuraMesh.v(vc, pose, r.x, r.y, r.z, color, 1.0F, 1.0F, 0, 0, 1, GuraMesh.FULL_BRIGHT);
					GuraMesh.v(vc, pose, prevR.x, prevR.y, prevR.z, color, 0.0F, 1.0F, 0, 0, 1, GuraMesh.FULL_BRIGHT);
				}
				prevL = l;
				prevR = r;
				if (rv[i] > reveal) {
					break;
				}
			}
		}
	}
}
