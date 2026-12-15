package minepiece.noah.client.gomu.gear5;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import minepiece.noah.ability.gomu.gear5.Gear5Config;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockModelLighter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Terrain élastique du Gear 5 : la surface du monde se creuse, se tend et rebondit sous le joueur, sans jamais modifier les
 * blocs. Chaque onde garde son centre, sa normale (sol ou mur), son départ, son rayon, son amplitude, sa vitesse, sa
 * fréquence et son amortissement ; les ondes s'additionnent (amplitude totale plafonnée).
 *
 * Rendu : les blocs touchés sont réservés (TerrainClaims) et leurs faces d'origine retirées du maillage des sections ; ils
 * sont redessinés ici avec leurs vraies textures, la teinte du biome, la lumière douce et l'occlusion ambiante de Minecraft
 * (BlockModelLighter), puis subdivisés et déplacés. Le déplacement est une fonction de la seule position (x, y, z) : deux
 * faces voisines restent soudées, sans fissure. Les bords sont épinglés (masque) là où la surface n'est plus connectée
 * (mur, falaise, plafond d'une grotte en dessous) et l'amplitude s'annule au rayon de chaque onde.
 *
 * Coût : seules les sections dont les réservations changent sont recompilées ; tampons de calcul réutilisés ; les ondes
 * expirées et les blocs libérés sont oubliés (après un court délai pendant que leur section se reconstruit).
 */
public final class ElasticTerrain {
	private ElasticTerrain() {}

	// ================================================================== ondes

	public static final int PRESS = 0, RING = 1, HOLD = 2;

	public static final class Wave {
		final int kind;
		final double cx, cy, cz;
		final Direction face;
		/** Départ (ticks de jeu, fractions comprises). */
		double start;
		final float radius;
		/** Amplitude (blocs) ; négative = creuse (vers l'intérieur de la surface). */
		float amp;
		/** Durées (secondes) : compression, remontée, vie totale. */
		float compress, rise, life;
		/** Dépassement au rebond (fraction de l'amplitude), fréquence et amortissement de l'oscillation qui suit. */
		float overshoot = 0.3F, freq = 28.0F, decay = 9.0F;
		/** Anneau : vitesse de propagation (blocs / s), et amplitude de l'onde libérée au rebond (fraction). */
		float speed = 14.0F, ringShare = 0.35F;
		/** Onde maintenue (charge du super saut) : creusée tant que releasedAt < 0. */
		double releasedAt = -1.0;
		/** Épaisseur déformable sous la surface (blocs). */
		float depth;
		// grille des coins (masque d'épinglage et niveau de la surface), axes A et B du plan de l'onde
		int g0a, g0b, gn;
		float[] mask;
		float[] level;
		LongOpenHashSet claims;
		boolean dead;

		Wave(int kind, double x, double y, double z, Direction face, double start, float radius, float amp) {
			this.kind = kind;
			this.cx = x;
			this.cy = y;
			this.cz = z;
			this.face = face;
			this.start = start;
			this.radius = radius;
			this.amp = amp;
		}

		public void release(double now) {
			if (releasedAt < 0) {
				releasedAt = now;
			}
		}

		public void setAmp(float a) {
			amp = a;
		}

		double endTime() {
			if (kind == HOLD && releasedAt < 0) {
				return Double.MAX_VALUE;
			}
			return (kind == HOLD ? releasedAt : start) + (double) (life + (kind == RING ? radius / Math.max(0.1F, speed) : 0)) * 20.0;
		}
	}

	private static final List<Wave> WAVES = new ArrayList<>();
	/** Amplitude totale maximale (blocs). */
	private static final float MAX_TOTAL = 2.6F;

	public static double now(float partial) {
		ClientLevel level = Minecraft.getInstance().level;
		return level == null ? 0.0 : level.getGameTime() + partial;
	}

	private static int maxWaves() {
		return switch (Gear5Config.get().graphicsLevel) {
			case 0 -> 24;
			case 1 -> 48;
			default -> 96;
		};
	}

	/** Empreinte : creux sous le pied, bords qui se soulèvent, rebond qui dépasse et libère une onde. */
	public static Wave press(double x, double y, double z, float radius, float depth, float compress, float rise, float life) {
		Wave w = new Wave(PRESS, x, y, z, Direction.UP, now(0.0F), radius, -depth);
		w.compress = compress;
		w.rise = rise;
		w.life = life;
		return add(w, Math.max(1.0F, depth * 1.3F + 0.6F));
	}

	/** Grand bol (atterrissage, impacts) : bord relevé puis ondes concentriques. */
	public static Wave bowl(double x, double y, double z, float radius, float depth, double delayTicks) {
		Wave w = new Wave(PRESS, x, y, z, Direction.UP, now(0.0F) + delayTicks, radius, -depth);
		w.compress = Math.min(0.14F, 0.06F + depth * 0.03F);
		w.rise = 0.3F + depth * 0.12F;
		w.life = 0.9F + depth * 0.7F;
		w.overshoot = 0.22F;
		w.freq = 18.0F;
		w.decay = 4.5F;
		w.speed = Math.max(10.0F, radius * 2.2F);
		w.ringShare = 0.45F;
		Wave b = add(w, Math.max(1.2F, depth * 1.35F + 0.8F));
		ring(x, y, z, radius * 1.7F, depth * 0.35F, Math.max(9.0F, radius * 1.6F), 16.0F, 3.2F, delayTicks + 1.0);
		return b;
	}

	/** Onde annulaire (formule de référence : temps local = temps - distance / vitesse). */
	public static Wave ring(double x, double y, double z, float radius, float amp, float speed, float freq, float decay, double delayTicks) {
		Wave w = new Wave(RING, x, y, z, Direction.UP, now(0.0F) + delayTicks, radius, amp);
		w.speed = speed;
		w.freq = freq;
		w.decay = decay;
		w.life = Math.min(3.0F, 4.6F / Math.max(0.5F, decay));
		return add(w, Math.max(1.0F, Math.abs(amp) * 1.4F + 0.6F));
	}

	/** Creux maintenu (charge) : il se creuse tant que la charge dure, puis rebondit à release(). */
	public static Wave hold(double x, double y, double z, float radius, float depth, float chargeSeconds) {
		Wave w = new Wave(HOLD, x, y, z, Direction.UP, now(0.0F), radius, -depth);
		w.compress = Math.max(0.1F, chargeSeconds);
		w.rise = 0.16F;
		w.life = 0.9F;
		w.overshoot = 0.45F;
		w.speed = 18.0F;
		w.ringShare = 0.6F;
		return add(w, Math.max(1.2F, depth * 1.3F + 0.8F));
	}

	/** Onde sur un mur (course murale, rebond) : face = côté du mur tourné vers le joueur. */
	public static Wave wall(double x, double y, double z, Direction face, float radius, float depth, float life) {
		if (face.getAxis() == Direction.Axis.Y) {
			return press(x, y, z, radius, depth, 0.08F, 0.2F, life);
		}
		Wave w = new Wave(PRESS, x, y, z, face, now(0.0F), radius, -depth);
		w.compress = 0.07F;
		w.rise = 0.2F;
		w.life = life;
		w.overshoot = 0.35F;
		return add(w, Math.max(1.0F, depth * 1.3F + 0.6F));
	}

	private static Wave add(Wave w, float depth) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || mc.player.distanceToSqr(w.cx, w.cy, w.cz) > 160.0 * 160.0) {
			return w;
		}
		w.depth = depth;
		footprint(mc.level, w);
		while (WAVES.size() >= maxWaves()) {
			WAVES.remove(0).dead = true;
		}
		WAVES.add(w);
		claimsDirty = true;
		return w;
	}

	public static void clear() {
		WAVES.clear();
		ENTRIES.clear();
		LOOK_TILES.clear();
		GRACE.clear();
		WATCHED_SECTIONS.clear();
		frame = 0;
		current.clear();
		TerrainClaims.clear();
	}

	// ================================================================== repère des ondes

	/** Axe normal (unitaire), axes A et B du plan. Sol : A = x, B = z, normale y. Mur : A = horizontal, B = y. */
	private static int axisN(Direction f) {
		return f.getAxis().ordinal();   // 0 x, 1 y, 2 z
	}

	private static int axisA(Direction f) {
		return switch (f.getAxis()) {
			case X -> 2;
			case Y -> 0;
			case Z -> 0;
		};
	}

	private static int axisB(Direction f) {
		return f.getAxis() == Direction.Axis.Y ? 2 : 1;
	}

	private static double comp(double x, double y, double z, int axis) {
		return axis == 0 ? x : axis == 1 ? y : z;
	}

	/** Coordonnée le long de la normale, orientée vers l'extérieur de la surface. */
	private static double sOf(Direction f, double x, double y, double z) {
		double v = comp(x, y, z, axisN(f));
		return f.getAxisDirection() == Direction.AxisDirection.POSITIVE ? v : -v;
	}

	/** Bloc à la cellule (a, b) et au niveau k (le long de la normale orientée). */
	private static BlockPos cell(Direction f, int a, int b, int k) {
		int n = f.getAxisDirection() == Direction.AxisDirection.POSITIVE ? k : -k - 1;
		int[] c = new int[3];
		c[axisN(f)] = n;
		c[axisA(f)] = a;
		c[axisB(f)] = b;
		return new BlockPos(c[0], c[1], c[2]);
	}

	/**
	 * Niveau de la surface d'une cellule (k du bloc de surface), cherché près du niveau de référence ; Integer.MIN_VALUE si
	 * la cellule n'est pas une surface utilisable (vide, eau, bloc avec un contenu, surface introuvable).
	 */
	private static int surface(ClientLevel level, Direction f, int a, int b, int ref) {
		for (int k = ref + 2; k >= ref - 3; k--) {
			BlockPos pos = cell(f, a, b, k);
			BlockState st = level.getBlockState(pos);
			if (!st.getFluidState().isEmpty()) {
				return Integer.MIN_VALUE;
			}
			if (!solid(level, pos, st)) {
				continue;
			}
			BlockPos out = cell(f, a, b, k + 1);
			BlockState above = level.getBlockState(out);
			if (solid(level, out, above) || !above.getFluidState().isEmpty()) {
				return Integer.MIN_VALUE;
			}
			if (st.hasBlockEntity() || st.getRenderShape() != RenderShape.MODEL) {
				return Integer.MIN_VALUE;
			}
			return k;
		}
		return Integer.MIN_VALUE;
	}

	private static boolean solid(ClientLevel level, BlockPos pos, BlockState st) {
		if (st.isAir()) {
			return false;
		}
		VoxelShape shape = st.getCollisionShape(level, pos);
		return !shape.isEmpty() && shape.max(Direction.Axis.Y) > 0.4;
	}

	/** Parcours en largeur des cellules connectées (écart de niveau ≤ 1) : masque des coins, niveaux, blocs réservés. */
	private static void footprint(ClientLevel level, Wave w) {
		Direction f = w.face;
		double ca = comp(w.cx, w.cy, w.cz, axisA(f)), cb = comp(w.cx, w.cy, w.cz, axisB(f));
		int ref = Mth.floor(sOf(f, w.cx, w.cy, w.cz) - 0.5);
		int r = Mth.ceil(w.radius) + 1;
		int a0 = Mth.floor(ca), b0 = Mth.floor(cb);
		int n = 2 * r + 3;
		w.g0a = a0 - r - 1;
		w.g0b = b0 - r - 1;
		w.gn = n;
		int[] top = new int[n * n];
		java.util.Arrays.fill(top, Integer.MIN_VALUE);
		boolean[] seen = new boolean[n * n];
		LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
		int startTop = surface(level, f, a0, b0, ref);
		if (startTop == Integer.MIN_VALUE) {
			// pas de surface juste sous le centre : chercher un peu autour (bord d'un bloc)
			for (int da = -1; da <= 1 && startTop == Integer.MIN_VALUE; da++) {
				for (int db = -1; db <= 1 && startTop == Integer.MIN_VALUE; db++) {
					int t = surface(level, f, a0 + da, b0 + db, ref);
					if (t != Integer.MIN_VALUE) {
						a0 += da;
						b0 += db;
						startTop = t;
					}
				}
			}
		}
		w.claims = new LongOpenHashSet();
		w.mask = new float[(n + 1) * (n + 1)];
		w.level = new float[(n + 1) * (n + 1)];
		if (startTop == Integer.MIN_VALUE) {
			return;
		}
		double r2 = (w.radius + 1.0) * (w.radius + 1.0);
		int idx0 = (a0 - w.g0a) * n + (b0 - w.g0b);
		top[idx0] = startTop;
		seen[idx0] = true;
		queue.enqueue(((long) a0 << 32) | (b0 & 0xFFFFFFFFL));
		int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
		while (!queue.isEmpty()) {
			long c = queue.dequeueLong();
			int a = (int) (c >> 32), b = (int) c;
			int t = top[(a - w.g0a) * n + (b - w.g0b)];
			for (int[] d : dirs) {
				int na = a + d[0], nb = b + d[1];
				int ia = na - w.g0a, ib = nb - w.g0b;
				if (ia < 0 || ib < 0 || ia >= n || ib >= n) {
					continue;
				}
				int idx = ia * n + ib;
				if (seen[idx]) {
					continue;
				}
				double da = na + 0.5 - ca, db = nb + 0.5 - cb;
				if (da * da + db * db > r2) {
					continue;
				}
				seen[idx] = true;
				int nt = surface(level, f, na, nb, t);
				if (nt == Integer.MIN_VALUE || Math.abs(nt - t) > 1) {
					continue;
				}
				top[idx] = nt;
				queue.enqueue(((long) na << 32) | (nb & 0xFFFFFFFFL));
			}
		}
		// coins : masque 1 si les 4 cellules voisines sont dans l'empreinte ; niveau = le plus haut des quatre
		for (int ia = 0; ia <= n; ia++) {
			for (int ib = 0; ib <= n; ib++) {
				int hi = Integer.MIN_VALUE;
				boolean all = true;
				for (int ka = -1; ka <= 0; ka++) {
					for (int kb = -1; kb <= 0; kb++) {
						int xa = ia + ka, xb = ib + kb;
						int t = xa < 0 || xb < 0 || xa >= n || xb >= n ? Integer.MIN_VALUE : top[xa * n + xb];
						if (t == Integer.MIN_VALUE) {
							all = false;
						} else {
							hi = Math.max(hi, t);
						}
					}
				}
				w.mask[ia * (n + 1) + ib] = all ? 1.0F : 0.0F;
				w.level[ia * (n + 1) + ib] = hi == Integer.MIN_VALUE ? -1.0E6F : hi + 1.0F;
			}
		}
		int deep = Mth.ceil(w.depth);
		for (int ia = 0; ia < n; ia++) {
			for (int ib = 0; ib < n; ib++) {
				int t = top[ia * n + ib];
				if (t == Integer.MIN_VALUE) {
					continue;
				}
				int a = ia + w.g0a, b = ib + w.g0b;
				for (int k = t - deep; k <= t; k++) {
					w.claims.add(cell(f, a, b, k).asLong());
				}
				if (f == Direction.UP) {
					addDecor(level, w.claims, a, t, b);
				}
			}
		}
	}

	/** Herbes, fleurs, neige posées sur la surface : réservées aussi, elles suivent le sol. */
	private static void addDecor(ClientLevel level, LongOpenHashSet out, int x, int top, int z) {
		for (int dy = 1; dy <= 2; dy++) {
			BlockPos p = new BlockPos(x, top + dy, z);
			BlockState st = level.getBlockState(p);
			if (st.isAir() || st.getRenderShape() != RenderShape.MODEL || st.hasBlockEntity() || !st.getFluidState().isEmpty()) {
				return;
			}
			if (!st.getCollisionShape(level, p).isEmpty() && dy > 1) {
				return;
			}
			out.add(p.asLong());
		}
	}

	// ================================================================== champ de déplacement

	private static float smooth(float s) {
		s = Mth.clamp(s, 0.0F, 1.0F);
		return s * s * (3.0F - 2.0F * s);
	}

	/** Valeur d'une onde (signée, le long de la normale) à la distance r du centre, au temps t (s) depuis le départ. */
	private static double shape(Wave w, double r, double t) {
		if (t < 0.0 || r >= w.radius) {
			return 0.0;
		}
		double u = r / w.radius;
		if (w.kind == RING) {
			double lt = t - r / w.speed;
			if (lt < 0.0) {
				return 0.0;
			}
			double fall = (1.0 - u) * (1.0 - u);
			return w.amp * -Math.sin(lt * w.freq) * Math.exp(-lt * w.decay) * fall;
		}
		double tc = w.compress, tr = w.rise;
		double e;
		double releaseT;
		if (w.kind == HOLD) {
			releaseT = w.releasedAt < 0 ? Double.MAX_VALUE : (w.releasedAt - w.start) / 20.0;
			if (t < releaseT) {
				e = smooth((float) Math.min(1.0, t / tc));
				// tremblement de tension
				e *= 1.0 + 0.04 * Math.sin(t * 47.0);
				return w.amp * e * pressProfile(u);
			}
			double held = Math.min(1.0, releaseT / tc);
			double tt = t - releaseT;
			return w.amp * reboundEnvelope(w, tt, (float) held) * pressProfile(u) + releaseRing(w, r, u, tt);
		}
		if (t < tc) {
			e = smooth((float) (t / tc));
			return w.amp * e * pressProfile(u);
		}
		double tt = t - tc;
		double v = w.amp * reboundEnvelope(w, tt, 1.0F) * pressProfile(u) + releaseRing(w, r, u, tt);
		double fadeStart = w.life - 0.12;
		if (t > fadeStart) {
			v *= 1.0 - smooth((float) ((t - fadeStart) / 0.12));
		}
		return v;
	}

	/** Remontée après la compression : 1 -> -dépassement (rebond), puis oscillation amortie. */
	private static double reboundEnvelope(Wave w, double tt, float from) {
		double tr = w.rise;
		if (tt < tr) {
			return from - (from + w.overshoot * from) * smooth((float) (tt / tr));
		}
		double k = tt - tr;
		return -w.overshoot * from * Math.cos(k * w.freq) * Math.exp(-k * w.decay);
	}

	/** Le rebond libère une onde qui court vers le bord. */
	private static double releaseRing(Wave w, double r, double u, double tt) {
		if (w.ringShare <= 0.0F) {
			return 0.0;
		}
		double front = tt * w.speed;
		double sigma = Math.max(0.35, w.radius * 0.12);
		double d = r - front;
		return -w.amp * w.ringShare * Math.exp(-d * d / (2.0 * sigma * sigma)) * Math.exp(-tt * 5.0) * (1.0 - u) * (1.0 - u);
	}

	/** Profil d'une empreinte : centre creusé, bord relevé (~15 %), pente nulle au rayon. */
	private static double pressProfile(double u) {
		double a = 1.0 - u * u;
		return a * a * (1.0 - 3.2 * u * u);
	}

	/** Masque et niveau de surface interpolés dans la grille des coins de l'onde. */
	private static boolean sampleGrid(Wave w, double a, double b, float[] out) {
		double fa = a - w.g0a, fb = b - w.g0b;
		int ia = Mth.floor(fa), ib = Mth.floor(fb);
		if (ia < 0 || ib < 0 || ia >= w.gn || ib >= w.gn || w.mask == null) {
			return false;
		}
		float ta = (float) (fa - ia), tb = (float) (fb - ib);
		int s = w.gn + 1;
		int i00 = ia * s + ib, i10 = (ia + 1) * s + ib, i01 = ia * s + ib + 1, i11 = (ia + 1) * s + ib + 1;
		float m = Mth.lerp(ta, Mth.lerp(tb, w.mask[i00], w.mask[i01]), Mth.lerp(tb, w.mask[i10], w.mask[i11]));
		if (m <= 0.0F) {
			return false;
		}
		out[0] = m;
		out[1] = Mth.lerp(ta, Mth.lerp(tb, w.level[i00], w.level[i01]), Mth.lerp(tb, w.level[i10], w.level[i11]));
		return true;
	}

	private static final float[] GRID = new float[2];

	/** Déplacement total (x, y, z) d'un point du monde, au temps now (ticks). */
	private static void displacement(List<Wave> near, int count, double x, double y, double z, double now, float[] out) {
		out[0] = out[1] = out[2] = 0.0F;
		for (int i = 0; i < count; i++) {
			Wave w = near.get(i);
			Direction f = w.face;
			double pa = comp(x, y, z, axisA(f)), pb = comp(x, y, z, axisB(f));
			double ca = comp(w.cx, w.cy, w.cz, axisA(f)), cb = comp(w.cx, w.cy, w.cz, axisB(f));
			double da = pa - ca, db = pb - cb;
			double r2 = da * da + db * db;
			if (r2 >= (double) w.radius * w.radius) {
				continue;
			}
			double t = (now - w.start) / 20.0;
			double v = shape(w, Math.sqrt(r2), t);
			if (v == 0.0 || !sampleGrid(w, pa, pb, GRID)) {
				continue;
			}
			double s = sOf(f, x, y, z);
			double vert = s >= GRID[1] - 1.0E-3 ? 1.0 : Mth.clamp(1.0 + (s - GRID[1]) / w.depth, 0.0, 1.0);
			double d = v * GRID[0] * vert;
			out[axisN(f)] += (float) (f.getAxisDirection() == Direction.AxisDirection.POSITIVE ? d : -d);
		}
		// plafond doux de l'amplitude totale
		for (int k = 0; k < 3; k++) {
			if (Math.abs(out[k]) > 0.5F) {
				out[k] = (float) (MAX_TOTAL * Math.tanh(out[k] / MAX_TOTAL));
			}
		}
	}

	/** Déplacement vertical du sol en (x, z) (pieds du joueur, particules) ; 0 hors des ondes. */
	public static float groundOffset(double x, double y, double z, float partial) {
		if (WAVES.isEmpty()) {
			return 0.0F;
		}
		double now = now(partial);
		NEAR.clear();
		for (Wave w : WAVES) {
			if (w.face == Direction.UP && Math.abs(w.cx - x) < w.radius + 1 && Math.abs(w.cz - z) < w.radius + 1) {
				NEAR.add(w);
			}
		}
		float[] out = new float[3];
		displacement(NEAR, NEAR.size(), x, y, z, now, out);
		return out[1];
	}

	public static boolean hasWaves() {
		return !WAVES.isEmpty();
	}

	// ================================================================== réservations (anticipation autour des joueurs)

	/** Blocs réservés autour des joueurs en Gear 5 (par tuiles de 4 x 4 colonnes) : les pas n'attendent aucune recompilation. */
	private static final Long2ObjectMap<long[]> LOOK_TILES = new Long2ObjectOpenHashMap<>();
	private static final Long2LongMap LOOK_AGE = new Long2LongOpenHashMap();
	/**
	 * Blocs libérés : encore dessinés (au repos) jusqu'à ce que leur section ait été reconstruite sans les masquer, puis
	 * envoyée à la carte graphique. Valeur : {version des réservations qui les libère, image de confirmation (-1), tick}.
	 */
	private static final Long2ObjectOpenHashMap<int[]> GRACE = new Long2ObjectOpenHashMap<>();
	/** Images rendues (le maillage reconstruit est envoyé au début d'une image suivante). */
	private static int frame;
	private static final LongOpenHashSet current = new LongOpenHashSet();
	private static final LongOpenHashSet WATCHED_SECTIONS = new LongOpenHashSet();
	private static boolean claimsDirty;
	private static final int TILE = 4;

	/** Appelé chaque tick client avec les positions des joueurs transformés visibles. */
	static void tick(List<Vec3[]> anchors) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		double now = level.getGameTime();
		// ondes expirées
		boolean removed = WAVES.removeIf(w -> {
			if (now > w.endTime() + 2.0) {
				w.dead = true;
				return true;
			}
			return false;
		});
		claimsDirty |= removed;
		// tuiles voulues
		LongOpenHashSet wantTiles = new LongOpenHashSet();
		int look = switch (Gear5Config.get().graphicsLevel) {
			case 0 -> 4;
			case 1 -> 6;
			default -> 7;
		};
		for (Vec3[] a : anchors) {
			Vec3 p = a[0], v = a[1];
			addTiles(wantTiles, p.x, p.z, look);
			// course : on anticipe dans le sens du mouvement
			double sp = Math.sqrt(v.x * v.x + v.z * v.z);
			if (sp > 0.15) {
				addTiles(wantTiles, p.x + v.x * 14.0, p.z + v.z * 14.0, look);
			}
		}
		// mise à jour des tuiles (recalculées de temps en temps : blocs posés / cassés)
		LongIterator it = LOOK_TILES.keySet().iterator();
		while (it.hasNext()) {
			long t = it.nextLong();
			if (!wantTiles.contains(t)) {
				it.remove();
				LOOK_AGE.remove(t);
				claimsDirty = true;
			}
		}
		int ref = anchors.isEmpty() ? 64 : Mth.floor(anchors.get(0)[0].y - 0.5);
		for (long t : wantTiles) {
			long age = LOOK_AGE.getOrDefault(t, Long.MIN_VALUE);
			if (!LOOK_TILES.containsKey(t) || now - age > 60) {
				long[] blocks = scanTile(level, (int) (t >> 32), (int) t, nearestRef(anchors, (int) (t >> 32), (int) t, ref));
				long[] old = LOOK_TILES.put(t, blocks);
				LOOK_AGE.put(t, (long) now);
				if (old == null || !java.util.Arrays.equals(old, blocks)) {
					claimsDirty = true;
				}
			}
		}
		// grâce : terminée quand la section a été reconstruite avec la libération, deux images plus tard (envoi du maillage)
		if (!GRACE.isEmpty()) {
			int nowI = (int) now;
			GRACE.long2ObjectEntrySet().removeIf(e -> {
				int[] g = e.getValue();
				if (g[1] < 0 && TerrainClaims.compiledVersion(SectionPos.blockToSection(e.getLongKey())) >= g[0]) {
					g[1] = frame;
				}
				return g[1] >= 0 && frame - g[1] >= 3 || nowI - g[2] > 200;
			});
			if (GRACE.isEmpty()) {
				// plus rien à suivre
				WATCHED_SECTIONS.forEach(TerrainClaims::unwatch);
				WATCHED_SECTIONS.clear();
			} else if (WATCHED_SECTIONS.size() > 64) {
				LongOpenHashSet still = new LongOpenHashSet();
				for (long p : GRACE.keySet()) {
					still.add(SectionPos.blockToSection(p));
				}
				LongIterator ws = WATCHED_SECTIONS.iterator();
				while (ws.hasNext()) {
					long sec = ws.nextLong();
					if (!still.contains(sec)) {
						TerrainClaims.unwatch(sec);
						ws.remove();
					}
				}
			}
		}
		if (claimsDirty) {
			claimsDirty = false;
			LongOpenHashSet next = new LongOpenHashSet();
			for (long[] bl : LOOK_TILES.values()) {
				for (long p : bl) {
					next.add(p);
				}
			}
			for (Wave w : WAVES) {
				if (w.claims != null) {
					next.addAll(w.claims);
				}
			}
			int releaseVersion = TerrainClaims.version() + 1;
			for (long p : current) {
				if (!next.contains(p)) {
					GRACE.put(p, new int[] {releaseVersion, -1, (int) now});
					long sec = SectionPos.blockToSection(p);
					if (WATCHED_SECTIONS.add(sec)) {
						TerrainClaims.watch(sec);
					}
				}
			}
			for (long p : next) {
				GRACE.remove(p);
			}
			current.clear();
			current.addAll(next);
			TerrainClaims.publish(new LongOpenHashSet(next));
		}
		// cache des blocs : on oublie ceux qui ne sont plus dessinés
		ENTRIES.long2ObjectEntrySet().removeIf(e -> !current.contains(e.getLongKey()) && !GRACE.containsKey(e.getLongKey()));
	}

	/**
	 * Diagnostic (tests visuels) : carte des colonnes autour de (x0, z0), bloc le plus haut entre y0 + 2 et y0 - 3.
	 * Par case : lettre du bloc (g herbe, d terre, S escalier, s dalle, t pierre, b briques, w eau, ? autre) puis l'état :
	 * '.' ni réservé ni dessiné ; 'c' réservé et redessiné ; 'X' masqué des sections sans aucune face redessinée (trou) ;
	 * 'v' dessiné par nous mais pas encore masqué ; 'r' en grâce.
	 */
	public static String debugMap(int x0, int y0, int z0, int r) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return "pas de monde";
		}
		StringBuilder sb = new StringBuilder(String.format(java.util.Locale.ROOT,
				"réservés %d, grâce %d, ondes %d, masqués %d, entrées %d%n", current.size(), GRACE.size(), WAVES.size(),
				TerrainClaims.size(), ENTRIES.size()));
		for (int z = z0 - r; z <= z0 + r; z++) {
			sb.append(String.format(java.util.Locale.ROOT, "z%+4d ", z - z0));
			for (int x = x0 - r; x <= x0 + r; x++) {
				int k = y0 + 2;
				BlockState st = level.getBlockState(new BlockPos(x, k, z));
				while (k > y0 - 3 && st.isAir()) {
					k--;
					st = level.getBlockState(new BlockPos(x, k, z));
				}
				char c = st.isAir() ? ' ' : st.is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK) ? 'g'
						: st.is(net.minecraft.world.level.block.Blocks.DIRT) ? 'd' : st.getBlock() instanceof net.minecraft.world.level.block.StairBlock ? 'S'
						: st.getBlock() instanceof net.minecraft.world.level.block.SlabBlock ? 's' : st.is(net.minecraft.world.level.block.Blocks.STONE) ? 't'
						: st.is(net.minecraft.world.level.block.Blocks.STONE_BRICKS) ? 'b' : !st.getFluidState().isEmpty() ? 'w' : '?';
				long key = BlockPos.asLong(x, k, z);
				boolean drawn = current.contains(key), grace = GRACE.containsKey(key);
				boolean hidden = TerrainClaims.isClaimed(new BlockPos(x, k, z));
				Entry e = ENTRIES.get(key);
				boolean faces = e != null && !e.quads.isEmpty();
				char st2 = !hidden && !drawn && !grace ? '.' : hidden && (drawn || grace) ? (faces ? 'c' : 'X') : hidden ? 'X' : grace ? 'r' : 'v';
				sb.append(c).append(st2);
			}
			sb.append('\n');
		}
		return sb.toString();
	}

	private static int nearestRef(List<Vec3[]> anchors, int tx, int tz, int fallback) {
		double best = Double.MAX_VALUE;
		int ref = fallback;
		for (Vec3[] a : anchors) {
			double dx = a[0].x - (tx * TILE + 2), dz = a[0].z - (tz * TILE + 2);
			double d = dx * dx + dz * dz;
			if (d < best) {
				best = d;
				ref = Mth.floor(a[0].y - 0.5);
			}
		}
		return ref;
	}

	private static void addTiles(LongOpenHashSet out, double x, double z, int radius) {
		int t0x = Mth.floor((x - radius) / TILE), t1x = Mth.floor((x + radius) / TILE);
		int t0z = Mth.floor((z - radius) / TILE), t1z = Mth.floor((z + radius) / TILE);
		for (int tx = t0x; tx <= t1x; tx++) {
			for (int tz = t0z; tz <= t1z; tz++) {
				out.add(((long) tx << 32) | (tz & 0xFFFFFFFFL));
			}
		}
	}

	private static long[] scanTile(ClientLevel level, int tx, int tz, int ref) {
		LongOpenHashSet out = new LongOpenHashSet();
		for (int x = tx * TILE; x < tx * TILE + TILE; x++) {
			for (int z = tz * TILE; z < tz * TILE + TILE; z++) {
				int t = surface(level, Direction.UP, x, z, ref);
				if (t == Integer.MIN_VALUE) {
					continue;
				}
				out.add(new BlockPos(x, t, z).asLong());
				out.add(new BlockPos(x, t - 1, z).asLong());
				addDecor(level, out, x, t, z);
			}
		}
		long[] arr = out.toLongArray();
		java.util.Arrays.sort(arr);
		return arr;
	}

	// ================================================================== préparation des blocs (textures, teinte, lumière)

	private static final class Entry {
		BlockState state;
		long prepared;
		final List<Prepared> quads = new ArrayList<>();
	}

	private static final class Prepared {
		final float[] pos = new float[12];
		final float[] uv = new float[8];
		final int[] color = new int[4];
		final int[] light = new int[4];
		Direction dir;
		ChunkSectionLayer layer;
		float nx, ny, nz;
	}

	private static final Long2ObjectOpenHashMap<Entry> ENTRIES = new Long2ObjectOpenHashMap<>();
	private static final BlockModelLighter LIGHTER = new BlockModelLighter();
	private static final List<BlockStateModelPart> PARTS = new ArrayList<>();
	private static final Direction[] DIRS = Direction.values();

	private static Entry entry(ClientLevel level, long key, long now) {
		BlockPos pos = BlockPos.of(key);
		BlockState state = level.getBlockState(pos);
		Entry e = ENTRIES.get(key);
		if (e != null && e.state == state && now - e.prepared < 40 + (key & 15)) {
			return e;
		}
		if (e == null) {
			e = new Entry();
			ENTRIES.put(key, e);
		}
		e.state = state;
		e.prepared = now;
		e.quads.clear();
		if (state.isAir() || state.getRenderShape() != RenderShape.MODEL) {
			return e;
		}
		Minecraft mc = Minecraft.getInstance();
		BlockStateModel model = mc.getModelManager().getBlockStateModelSet().get(state);
		RandomSource random = RandomSource.create(state.getSeed(pos));
		PARTS.clear();
		model.collectParts(random, PARTS);
		boolean ao = mc.options.ambientOcclusion().get();
		List<BlockTintSource> tints = mc.getBlockColors().getTintSources(state);
		BlockPos.MutableBlockPos side = new BlockPos.MutableBlockPos();
		for (BlockStateModelPart part : PARTS) {
			for (int d = 0; d <= DIRS.length; d++) {
				Direction dir = d < DIRS.length ? DIRS[d] : null;
				List<BakedQuad> list = part.getQuads(dir);
				if (list.isEmpty()) {
					continue;
				}
				if (dir != null) {
					side.setWithOffset(pos, dir);
					if (!Block.shouldRenderFace(state, level.getBlockState(side), dir)) {
						continue;
					}
				}
				for (BakedQuad quad : list) {
					QuadInstance qi = new QuadInstance();
					if (ao && part.useAmbientOcclusion() && state.getLightEmission() == 0) {
						LIGHTER.prepareQuadAmbientOcclusion(level, state, pos, quad, qi);
					} else {
						int lc = LIGHTER.getLightCoords(state, level, dir != null ? side.setWithOffset(pos, dir) : pos);
						LIGHTER.prepareQuadFlat(level, state, pos, lc, quad, qi);
					}
					int ti = quad.materialInfo().tintIndex();
					if (ti >= 0 && ti < tints.size()) {
						qi.multiplyColor(tints.get(ti).colorInWorld(state, level, pos));
					}
					Prepared p = new Prepared();
					for (int i = 0; i < 4; i++) {
						var v = quad.position(i);
						p.pos[i * 3] = pos.getX() + v.x();
						p.pos[i * 3 + 1] = pos.getY() + v.y();
						p.pos[i * 3 + 2] = pos.getZ() + v.z();
						long uv = quad.packedUV(i);
						p.uv[i * 2] = UVPair.unpackU(uv);
						p.uv[i * 2 + 1] = UVPair.unpackV(uv);
						p.color[i] = qi.getColor(i);
						p.light[i] = qi.getLightCoordsWithEmission(i, quad.materialInfo().lightEmission());
					}
					p.dir = quad.direction();
					p.layer = quad.materialInfo().layer();
					p.nx = p.dir.getStepX();
					p.ny = p.dir.getStepY();
					p.nz = p.dir.getStepZ();
					e.quads.add(p);
				}
			}
		}
		return e;
	}

	// ================================================================== rendu

	private static final List<Wave> NEAR = new ArrayList<>();
	private static final float[] GX = new float[81], GY = new float[81], GZ = new float[81];
	private static final float[] D = new float[3];
	private static final List<long[]> DRAW = new ArrayList<>();

	static void render(LevelRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		frame++;
		if (level == null || (current.isEmpty() && GRACE.isEmpty())) {
			return;
		}
		var ls = ctx.levelState();
		double now = ls.gameTime + ls.worldPartialTicks;
		Vec3 cam = ls.cameraRenderState.pos;
		long tick = level.getGameTime();
		PoseStack ps = ctx.poseStack();
		int maxN = switch (Gear5Config.get().graphicsLevel) {
			case 0 -> 3;
			case 1 -> 5;
			default -> 8;
		};
		// tri par couche (solide, découpé, translucide)
		List<Object[]> solid = new ArrayList<>(), cutout = new ArrayList<>(), translucent = new ArrayList<>();
		LongOpenHashSet all = new LongOpenHashSet(current);
		all.addAll(GRACE.keySet());
		for (long key : all) {
			int bx = BlockPos.getX(key), by = BlockPos.getY(key), bz = BlockPos.getZ(key);
			double dx = bx + 0.5 - cam.x, dy = by + 0.5 - cam.y, dz = bz + 0.5 - cam.z;
			if (dx * dx + dy * dy + dz * dz > 128.0 * 128.0) {
				continue;
			}
			Entry e = entry(level, key, tick);
			for (Prepared p : e.quads) {
				Object[] item = {p, key};
				switch (p.layer) {
					case SOLID -> solid.add(item);
					case TRANSLUCENT -> translucent.add(item);
					default -> cutout.add(item);
				}
			}
		}
		submit(ctx, ps, RenderTypes.solidMovingBlock(), solid, now, cam, maxN);
		submit(ctx, ps, RenderTypes.cutoutMovingBlock(), cutout, now, cam, maxN);
		submit(ctx, ps, RenderTypes.translucentMovingBlock(), translucent, now, cam, maxN);
	}

	private static void submit(LevelRenderContext ctx, PoseStack ps, RenderType type, List<Object[]> items, double now, Vec3 cam, int maxN) {
		if (items.isEmpty()) {
			return;
		}
		ctx.submitNodeCollector().submitCustomGeometry(ps, type, (pose, vc) -> {
			long lastKey = Long.MIN_VALUE;
			int nearCount = 0;
			for (Object[] item : items) {
				Prepared p = (Prepared) item[0];
				long key = (long) item[1];
				if (key != lastKey) {
					lastKey = key;
					NEAR.clear();
					int bx = BlockPos.getX(key), by = BlockPos.getY(key), bz = BlockPos.getZ(key);
					for (Wave w : WAVES) {
						if (w.start > now + 0.5 || w.claims == null) {
							continue;
						}
						double r = w.radius + 1.5;
						if (Math.abs(w.cx - (bx + 0.5)) < r && Math.abs(w.cy - (by + 0.5)) < r + w.depth + 3 && Math.abs(w.cz - (bz + 0.5)) < r) {
							NEAR.add(w);
						}
					}
					nearCount = NEAR.size();
				}
				emit(vc, pose, p, nearCount, now, cam, maxN);
			}
		});
	}

	/** Une face d'origine, subdivisée et déplacée ; ombrage selon la pente (la déformation se lit même en plein jour). */
	private static void emit(VertexConsumer vc, PoseStack.Pose pose, Prepared p, int nearCount, double now, Vec3 cam, int maxN) {
		float bias = 0.0015F;
		int n = 1;
		if (nearCount > 0) {
			// amplitude aux coins et au centre pour choisir la subdivision
			float max = 0.0F, min = 0.0F;
			for (int i = 0; i < 5; i++) {
				float s = i == 4 ? 0.5F : (i == 1 || i == 2 ? 1.0F : 0.0F), t = i == 4 ? 0.5F : (i >= 2 && i < 4 ? 1.0F : 0.0F);
				double x = bil(p.pos, 0, s, t), y = bil(p.pos, 1, s, t), z = bil(p.pos, 2, s, t);
				displacement(NEAR, nearCount, x, y, z, now, D);
				float m = D[0] + D[1] + D[2];
				max = Math.max(max, m);
				min = Math.min(min, m);
			}
			float range = Math.max(Math.abs(max), Math.abs(min));
			if (range > 0.002F) {
				n = Mth.clamp(1 + (int) Math.ceil((max - min) * 14.0F + range * 4.0F), 2, maxN);
			}
		}
		int s1 = n + 1;
		boolean moved = n > 1 || nearCount > 0;
		for (int i = 0; i <= n; i++) {
			for (int j = 0; j <= n; j++) {
				float s = i / (float) n, t = j / (float) n;
				double x = bil(p.pos, 0, s, t), y = bil(p.pos, 1, s, t), z = bil(p.pos, 2, s, t);
				if (moved) {
					displacement(NEAR, nearCount, x, y, z, now, D);
				} else {
					D[0] = D[1] = D[2] = 0.0F;
				}
				int k = i * s1 + j;
				GX[k] = (float) (x + D[0] + p.nx * bias - cam.x);
				GY[k] = (float) (y + D[1] + p.ny * bias - cam.y);
				GZ[k] = (float) (z + D[2] + p.nz * bias - cam.z);
			}
		}
		float lx = 0.32F, ly = 0.86F, lz = 0.40F;
		float base = p.nx * lx + p.ny * ly + p.nz * lz;
		for (int i = 0; i < n; i++) {
			for (int j = 0; j < n; j++) {
				int a = i * s1 + j, b = (i + 1) * s1 + j, c = (i + 1) * s1 + j + 1, d = i * s1 + j + 1;
				float shade = 1.0F;
				float nx = p.nx, ny = p.ny, nz = p.nz;
				if (n > 1) {
					// normale de la petite face déplacée (diagonales)
					float ax = GX[c] - GX[a], ay = GY[c] - GY[a], az = GZ[c] - GZ[a];
					float bx = GX[d] - GX[b], by = GY[d] - GY[b], bz = GZ[d] - GZ[b];
					float cx = ay * bz - az * by, cy = az * bx - ax * bz, cz = ax * by - ay * bx;
					float len = Mth.sqrt(cx * cx + cy * cy + cz * cz);
					if (len > 1.0E-6F) {
						cx /= len;
						cy /= len;
						cz /= len;
						if (cx * p.nx + cy * p.ny + cz * p.nz < 0) {
							cx = -cx;
							cy = -cy;
							cz = -cz;
						}
						nx = cx;
						ny = cy;
						nz = cz;
						shade = Mth.clamp(1.0F + 1.1F * ((cx * lx + cy * ly + cz * lz) - base), 0.55F, 1.3F);
					}
				}
				corner(vc, pose, p, i / (float) n, j / (float) n, GX[a], GY[a], GZ[a], shade, nx, ny, nz);
				corner(vc, pose, p, (i + 1) / (float) n, j / (float) n, GX[b], GY[b], GZ[b], shade, nx, ny, nz);
				corner(vc, pose, p, (i + 1) / (float) n, (j + 1) / (float) n, GX[c], GY[c], GZ[c], shade, nx, ny, nz);
				corner(vc, pose, p, i / (float) n, (j + 1) / (float) n, GX[d], GY[d], GZ[d], shade, nx, ny, nz);
			}
		}
	}

	private static void corner(VertexConsumer vc, PoseStack.Pose pose, Prepared p, float s, float t, float x, float y, float z,
			float shade, float nx, float ny, float nz) {
		float u = bil(p.uv, 0, 2, s, t), v = bil(p.uv, 1, 2, s, t);
		int color = bilColor(p.color, s, t);
		if (shade != 1.0F) {
			int r = Math.min(255, (int) (((color >> 16) & 255) * shade));
			int g = Math.min(255, (int) (((color >> 8) & 255) * shade));
			int b = Math.min(255, (int) ((color & 255) * shade));
			color = (color & 0xFF000000) | r << 16 | g << 8 | b;
		}
		vc.addVertex(pose, x, y, z).setColor(color).setUv(u, v).setLight(bilLight(p.light, s, t)).setNormal(pose, nx, ny, nz);
	}

	/** Interpolation bilinéaire des 4 coins d'une face (ordre des sommets du quad). */
	private static double bil(float[] arr, int k, float s, float t) {
		return bil(arr, k, 3, s, t);
	}

	private static float bil(float[] arr, int k, int stride, float s, float t) {
		float p0 = arr[k], p1 = arr[stride + k], p2 = arr[2 * stride + k], p3 = arr[3 * stride + k];
		return (1 - s) * (1 - t) * p0 + s * (1 - t) * p1 + s * t * p2 + (1 - s) * t * p3;
	}

	private static int bilColor(int[] c, float s, float t) {
		float w0 = (1 - s) * (1 - t), w1 = s * (1 - t), w2 = s * t, w3 = (1 - s) * t;
		int out = 0;
		for (int sh = 0; sh <= 24; sh += 8) {
			float v = w0 * ((c[0] >>> sh) & 255) + w1 * ((c[1] >>> sh) & 255) + w2 * ((c[2] >>> sh) & 255) + w3 * ((c[3] >>> sh) & 255);
			out |= (Math.min(255, Math.round(v)) & 255) << sh;
		}
		return out;
	}

	private static int bilLight(int[] l, float s, float t) {
		float w0 = (1 - s) * (1 - t), w1 = s * (1 - t), w2 = s * t, w3 = (1 - s) * t;
		float lo = w0 * (l[0] & 0xFFFF) + w1 * (l[1] & 0xFFFF) + w2 * (l[2] & 0xFFFF) + w3 * (l[3] & 0xFFFF);
		float hi = w0 * (l[0] >>> 16) + w1 * (l[1] >>> 16) + w2 * (l[2] >>> 16) + w3 * (l[3] >>> 16);
		return (Math.round(hi) & 0xFFFF) << 16 | (Math.round(lo) & 0xFFFF);
	}

	/** Texture et teinte du dessus du bloc de surface en (x, z) (tapis du bouclier, éclats de sol). */
	static Object[] topMaterial(ClientLevel level, int x, int y, int z) {
		for (int k = y + 2; k >= y - 3; k--) {
			BlockPos pos = new BlockPos(x, k, z);
			BlockState st = level.getBlockState(pos);
			if (solid(level, pos, st)) {
				Minecraft mc = Minecraft.getInstance();
				BlockStateModel model = mc.getModelManager().getBlockStateModelSet().get(st);
				PARTS.clear();
				model.collectParts(RandomSource.create(st.getSeed(pos)), PARTS);
				for (BlockStateModelPart part : PARTS) {
					for (BakedQuad q : part.getQuads(Direction.UP)) {
						int tint = -1;
						List<BlockTintSource> tints = mc.getBlockColors().getTintSources(st);
						int ti = q.materialInfo().tintIndex();
						if (ti >= 0 && ti < tints.size()) {
							tint = tints.get(ti).colorInWorld(st, level, pos) | 0xFF000000;
						}
						return new Object[] {q, tint, k + 1, LightCoordsUtil.getLightCoords(level, pos.above())};
					}
				}
				return null;
			}
		}
		return null;
	}
}
