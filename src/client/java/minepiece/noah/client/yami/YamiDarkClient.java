package minepiece.noah.client.yami;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import minepiece.noah.ability.yami.YamiDarkPayload;
import minepiece.noah.client.gura.GuraMesh;
import minepiece.noah.particle.ModParticles;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Yami Yami no Mi, côté client : rendu du Black Hole et de la Tornade des Ténèbres (paquets YamiDarkPayload, par lots).
 *  - Mer de ténèbres : une surface par colonne de terrain recouverte, posée SUR le vrai bloc de sol, avec des rideaux d'encre
 *    qui descendent les marches et des langues irrégulières au bord. La surface ondule comme une mer noire : houle qui
 *    roule, clapot, reflets violet sombre sur les crêtes ; le front de la marée se soulève en vague qui avance ; la
 *    ténèbre gonfle sous la main du joueur ; des flammes noires montent de la surface (comme dans le manga).
 *  - Blocs engloutis PAR LE BAS : un arbre entier (ou une plante, un bloc de terrain) tremble puis s'enfonce d'un bloc dans
 *    la mer noire en penchant légèrement, le tronc d'abord ; le vrai terrain cache ce qui est passé sous la surface. Tout
 *    est dessiné d'un coup (aucune entité), nombre limité.
 *  - Tornade : plusieurs couches de spirale noire qui tournent à des vitesses différentes, se tordent et ondulent ; les
 *    blocs absorbés (types réellement stockés) tournoient dedans ; les projectiles suivent la même trajectoire que le
 *    serveur et éclatent en particules de leur matériau.
 * Textures : tools/MakeYamiDarkTextures.java.
 */
public final class YamiDarkClient {
	private static final Identifier INK = MinePiece.id("textures/fx/yami/ink.png");
	private static final Identifier TWISTER = MinePiece.id("textures/fx/yami/twister.png");
	private static final int FULL = GuraMesh.FULL_BRIGHT;
	/** Blocs en train de s'enfoncer dessinés en même temps (au plus). */
	private static final int MAX_SINK_BLOCKS = 4000;
	private static final double GRAVITY = 0.04;
	/** Hauteur des vagues (blocs). */
	private static final float WAVE = 0.42F;
	/** Hauteur de la vague du front de la marée (blocs). */
	private static final float FRONT = 0.75F;

	private static final Map<Integer, Hole> HOLES = new HashMap<>();
	private static final List<Sink> SINKS = new ArrayList<>();
	private static final Map<Integer, Tornado> TORNADOS = new HashMap<>();
	private static final Map<Integer, Proj> PROJS = new HashMap<>();

	private YamiDarkClient() {}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(YamiDarkPayload.TYPE, (payload, context) -> receive(payload));
		LevelRenderEvents.COLLECT_SUBMITS.register(YamiDarkClient::render);
		ClientTickEvents.END_CLIENT_TICK.register(mc -> tick());
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clear());
	}

	public static void clear() {
		YamiSunClient.clear();
		HOLES.clear();
		SINKS.clear();
		TORNADOS.clear();
		PROJS.clear();
	}

	/** Le joueur local a-t-il un Black Hole en cours (pour la jauge) ? */
	public static boolean localHoleActive() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return false;
		}
		Hole h = HOLES.get(mc.player.getId());
		return h != null && h.ended < 0;
	}

	private static float now() {
		ClientLevel level = Minecraft.getInstance().level;
		return level == null ? 0.0F : (float) level.getGameTime();
	}

	// ------------------------------------------------------------------ données

	private static final class Cell {
		final int x;
		final int z;
		int y;
		float born;
		float top = Float.NaN;
		/** Niveau de la mer de ténèbres dans cette colonne : il ne redescend pas quand le sol est rongé (la mer remplit le creux). */
		float sea = Float.NaN;

		Cell(int x, int z, int y, float born) {
			this.x = x;
			this.z = z;
			this.y = y;
			this.born = born;
		}
	}

	private static final class Hole {
		final Vec3 contact;
		final float born;
		final Map<Long, Cell> cells = new HashMap<>();
		float radius = 0.6F;
		boolean retract;
		float ended = -1.0F;

		Hole(Vec3 contact, float born) {
			this.contact = contact;
			this.born = born;
		}

		Cell at(int x, int z) {
			return cells.get(key(x, z));
		}
	}

	/** Groupe englouti par le bas : un arbre, une plante, un bloc de terrain, un objet. */
	private static final class Sink {
		final BlockState[] states;
		final int[] x;
		final int[] y;
		final int[] z;
		final float surface;
		final float px;
		final float pz;
		final float born;
		final float dur;
		final float depth;
		final float tilt;
		final Vector3f tiltAxis;
		final boolean big;

		Sink(BlockState[] states, int[] x, int[] y, int[] z, float surface, float px, float pz, float born, Random r) {
			this.states = states;
			this.x = x;
			this.y = y;
			this.z = z;
			this.surface = surface;
			this.px = px;
			this.pz = pz;
			this.born = born;
			int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
			for (int v : y) {
				minY = Math.min(minY, v);
				maxY = Math.max(maxY, v);
			}
			float height = Math.max(1, maxY + 1 - Math.min(minY, (int) Math.floor(surface)));
			this.big = states.length > 6;
			this.dur = 14.0F + 3.2F * height;
			this.depth = height + 1.4F;
			this.tilt = big ? (4.0F + r.nextFloat() * 8.0F) * Mth.DEG_TO_RAD : 0.0F;
			float a = r.nextFloat() * Mth.TWO_PI;
			this.tiltAxis = new Vector3f(Mth.cos(a), 0.0F, Mth.sin(a));
		}
	}

	private static final class Tornado {
		/** Id réseau du lanceur : la tornade sort de son dos et le suit. */
		final int owner;
		final float born;
		final float power;
		final float radius;
		final float height;
		final float wind;
		final int total;
		final BlockState[] types;
		Vec3 center;
		Vec3 prev;
		float moved;
		int phase;
		float fadeStart = -1.0F;
		float ended = -1.0F;

		Tornado(int owner, Vec3 center, float power, float radius, float height, float wind, int total, BlockState[] types, float born) {
			this.owner = owner;
			this.center = center;
			this.prev = center;
			this.power = power;
			this.radius = radius;
			this.height = height;
			this.wind = wind;
			this.total = total;
			this.types = types;
			this.born = born;
			this.moved = born;
		}
	}

	private static final class Proj {
		final BlockState state;
		final Vector3f axis;
		Vec3 pos;
		Vec3 prev;
		Vec3 vel;
		int age;

		Proj(BlockState state, Vec3 pos, Vec3 vel, Random r) {
			this.state = state;
			this.pos = pos;
			this.prev = pos;
			this.vel = vel;
			this.axis = new Vector3f(r.nextFloat() - 0.5F, r.nextFloat() - 0.5F, r.nextFloat() - 0.5F).normalize();
		}
	}

	private static long key(int x, int z) {
		return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
	}

	private static BlockState state(int id) {
		return id < 0 ? null : Block.stateById(id);
	}

	private static final Random RND = new Random();

	private static void receive(YamiDarkPayload p) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return;
		}
		float t = now();
		switch (p.op()) {
			case YamiDarkPayload.HOLE_START -> HOLES.put(p.owner(), new Hole(new Vec3(p.f()[0], p.f()[1], p.f()[2]), t));
			case YamiDarkPayload.HOLE_CELLS -> {
				Hole h = HOLES.get(p.owner());
				if (h == null) {
					return;
				}
				for (long l : p.l()) {
					int x = BlockPos.getX(l), y = BlockPos.getY(l), z = BlockPos.getZ(l);
					Cell c = h.cells.get(key(x, z));
					if (c == null) {
						h.cells.put(key(x, z), new Cell(x, z, y, t));
					} else {
						c.y = y;
						c.top = Float.NaN;
					}
				}
			}
			case YamiDarkPayload.HOLE_SINK -> {
				int[] i = p.i();
				long[] l = p.l();
				float[] f = p.f();
				int ii = 0, li = 0, fi = 0;
				while (ii < i.length && fi + 2 < f.length) {
					int n = i[ii++];
					BlockState[] st = new BlockState[n];
					int[] x = new int[n], y = new int[n], z = new int[n];
					for (int k = 0; k < n && ii < i.length && li < l.length; k++) {
						st[k] = state(i[ii++]);
						BlockPos bp = BlockPos.of(l[li++]);
						x[k] = bp.getX();
						y[k] = bp.getY();
						z[k] = bp.getZ();
					}
					Sink s = new Sink(st, x, y, z, f[fi], f[fi + 1], f[fi + 2], t, RND);
					fi += 3;
					SINKS.add(s);
					// éclaboussure d'encre au pied, flammes noires qui montent autour d'un arbre englouti
					for (int k = 0; k < (s.big ? 10 : 2); k++) {
						double a = RND.nextDouble() * Math.PI * 2, r = 0.4 + RND.nextDouble() * (s.big ? 1.6 : 0.4);
						level.addParticle(s.big && k % 2 == 0 ? ModParticles.YAMI_FLAME : ModParticles.YAMI_DARK,
								s.px + Math.cos(a) * r, s.surface + 0.1, s.pz + Math.sin(a) * r, 0, 0.04 + RND.nextDouble() * 0.04, 0);
					}
				}
				int total = 0;
				for (Sink s : SINKS) {
					total += s.states.length;
				}
				while (total > MAX_SINK_BLOCKS && !SINKS.isEmpty()) {
					total -= SINKS.remove(0).states.length;
				}
			}
			case YamiDarkPayload.HOLE_RADIUS -> {
				Hole h = HOLES.get(p.owner());
				if (h != null) {
					h.radius = p.f()[0];
					h.retract = p.i().length > 0 && p.i()[0] == 1;
				}
			}
			case YamiDarkPayload.HOLE_END -> {
				Hole h = HOLES.get(p.owner());
				if (h != null) {
					h.ended = t;
				}
			}
			case YamiDarkPayload.TORNADO_START -> {
				float[] f = p.f();
				BlockState[] types = new BlockState[p.i().length];
				for (int k = 0; k < types.length; k++) {
					types[k] = state(p.i()[k]);
				}
				TORNADOS.put(p.owner(), new Tornado(p.owner(), new Vec3(f[0], f[1], f[2]), f[3], f[4], f[5], f[6], (int) f[7], types, t));
			}
			case YamiDarkPayload.TORNADO_MOVE -> {
				Tornado o = TORNADOS.get(p.owner());
				if (o != null) {
					o.prev = o.center;
					o.moved = t;
					o.center = new Vec3(p.f()[0], p.f()[1], p.f()[2]);
					o.phase = p.i()[0];
					if (o.phase == 2 && o.fadeStart < 0) {
						o.fadeStart = t;
					}
				}
			}
			case YamiDarkPayload.TORNADO_LAUNCH -> {
				int[] i = p.i();
				float[] f = p.f();
				for (int k = 0; k * 2 < i.length; k++) {
					BlockState st = state(i[k * 2 + 1]);
					if (st == null) {
						continue;
					}
					Vec3 pos = new Vec3(f[k * 6], f[k * 6 + 1], f[k * 6 + 2]);
					Vec3 vel = new Vec3(f[k * 6 + 3], f[k * 6 + 4], f[k * 6 + 5]);
					PROJS.put(i[k * 2], new Proj(st, pos, vel, RND));
				}
			}
			case YamiDarkPayload.TORNADO_HIT -> {
				int[] i = p.i();
				float[] f = p.f();
				for (int k = 0; k * 2 < i.length; k++) {
					PROJS.remove(i[k * 2]);
					BlockState st = state(i[k * 2 + 1]);
					double x = f[k * 3], y = f[k * 3 + 1], z = f[k * 3 + 2];
					if (st != null) {
						for (int n = 0; n < 14; n++) {
							level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, st), x, y, z,
									RND.nextGaussian() * 0.15, 0.1 + RND.nextDouble() * 0.15, RND.nextGaussian() * 0.15);
						}
					}
					level.addParticle(ModParticles.YAMI_DARK, x, y, z, 0, 0.02, 0);
				}
			}
			case YamiDarkPayload.TORNADO_END -> {
				Tornado o = TORNADOS.get(p.owner());
				if (o != null) {
					o.ended = t;
				}
			}
			default -> YamiSunClient.receive(p);   // Soleil Noir
		}
	}

	// ------------------------------------------------------------------ tick (particules, projectiles)

	private static void tick() {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) {
			clear();
			return;
		}
		YamiSunClient.tick();
		float t = now();
		HOLES.values().removeIf(h -> h.ended >= 0 && t - h.ended > 8);
		TORNADOS.values().removeIf(o -> o.ended >= 0 && t - o.ended > 4);
		SINKS.removeIf(s -> t - s.born > s.dur + 1);
		for (Hole h : HOLES.values()) {
			if (h.ended >= 0 || h.cells.isEmpty()) {
				continue;
			}
			Cell[] arr = h.cells.values().toArray(new Cell[0]);
			// flammes noires qui montent de la mer de ténèbres, plus nombreuses sur le front de la vague
			int n = Math.min(8, 1 + arr.length / 120);
			for (int k = 0; k < n; k++) {
				Cell c = arr[RND.nextInt(arr.length)];
				float top = top(level, c);
				double d = Math.hypot(c.x + 0.5 - h.contact.x, c.z + 0.5 - h.contact.z);
				boolean front = !h.retract && d > h.radius - 2.5;
				if (!front && RND.nextInt(3) != 0) {
					continue;
				}
				level.addParticle(front ? ModParticles.YAMI_FLAME : ModParticles.YAMI_SMOKE, c.x + RND.nextDouble(), top + 0.15 + (front ? 0.4 : 0),
						c.z + RND.nextDouble(), 0, 0.03 + RND.nextDouble() * 0.03, 0);
			}
			// la ténèbre bouillonne sous la main du joueur
			if (RND.nextInt(3) == 0) {
				level.addParticle(ModParticles.YAMI_FLAME, h.contact.x + RND.nextGaussian() * 0.5, h.contact.y + 0.2, h.contact.z + RND.nextGaussian() * 0.5,
						0, 0.05, 0);
			}
		}
		// un arbre englouti perd des éclats de son matériau quand il passe sous la surface
		for (Sink s : SINKS) {
			float a = t - s.born;
			if (s.big && a > 4 && a < s.dur && RND.nextInt(3) == 0 && s.states[0] != null) {
				level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, s.states[RND.nextInt(s.states.length)] == null ? s.states[0]
						: s.states[RND.nextInt(s.states.length)]), s.px + RND.nextGaussian() * 0.8, s.surface + 0.2, s.pz + RND.nextGaussian() * 0.8,
						0, 0.12, 0);
			}
		}
		// projectiles : même trajectoire que le serveur
		for (Iterator<Proj> it = PROJS.values().iterator(); it.hasNext();) {
			Proj p = it.next();
			p.age++;
			p.prev = p.pos;
			p.pos = p.pos.add(p.vel);
			p.vel = new Vec3(p.vel.x * 0.995, p.vel.y - GRAVITY, p.vel.z * 0.995);
			if (p.age > 110) {
				it.remove();
			} else if (p.age % 3 == 0) {
				level.addParticle(ModParticles.YAMI_SMOKE, p.pos.x, p.pos.y, p.pos.z, 0, 0, 0);
			}
		}
		// tornade : fumée à la base et dans la spirale
		for (Tornado o : TORNADOS.values()) {
			if (o.ended >= 0) {
				continue;
			}
			Vec3[] bl = base(level, o, 0.0F);
			Vec3 oc = bl[0];
			float age = t - o.born;
			float g = Mth.clamp(age / Math.max(1.0F, o.wind), 0.0F, 1.0F);
			int n = 2 + (int) (o.power * 5);
			for (int k = 0; k < n; k++) {
				double a = RND.nextDouble() * Math.PI * 2;
				double hf = RND.nextDouble();
				double r = o.radius * g * (0.4 + 0.8 * hf);
				double lean = Math.pow(hf, 1.3) * o.height * g * LEAN;
				level.addParticle(ModParticles.YAMI_SMOKE, oc.x + bl[1].x * lean + Math.cos(a) * r, oc.y + o.height * g * hf, oc.z + bl[1].z * lean + Math.sin(a) * r,
						-Math.sin(a) * 0.2, 0.05, Math.cos(a) * 0.2);
			}
			if (age % 2 == 0) {
				double a = RND.nextDouble() * Math.PI * 2;
				// les ténèbres s'échappent du corps du lanceur
				level.addParticle(ModParticles.YAMI_DARK, oc.x + Math.cos(a) * 0.5, oc.y - 0.6 + RND.nextDouble() * 1.2,
						oc.z + Math.sin(a) * 0.5, Math.cos(a) * 0.03, 0.03, Math.sin(a) * 0.03);
			}
		}
	}

	// ------------------------------------------------------------------ rendu

	private static float top(ClientLevel level, Cell c) {
		if (Float.isNaN(c.top)) {
			BlockPos p = new BlockPos(c.x, c.y, c.z);
			BlockState st = level.getBlockState(p);
			var shape = st.getCollisionShape(level, p);
			if (!shape.isEmpty()) {
				c.top = (float) (c.y + shape.max(Direction.Axis.Y));
			} else if (!st.getFluidState().isEmpty()) {
				c.top = c.y + st.getFluidState().getHeight(level, p);
			} else {
				c.top = c.y + 1.0F;
			}
		}
		return c.top;
	}

	/** Niveau de la mer dans la colonne : le sol d'origine (un creux rongé reste rempli d'encre). */
	private static float seaLevel(ClientLevel level, Cell c) {
		float top = top(level, c);
		if (Float.isNaN(c.sea) || top > c.sea) {
			c.sea = top;
		}
		return c.sea;
	}

	private static int light(ClientLevel level, double x, double y, double z) {
		BlockPos p = BlockPos.containing(x, y, z);
		return level.getBrightness(LightLayer.BLOCK, p) << 4 | level.getBrightness(LightLayer.SKY, p) << 20;
	}

	private static float sm(float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		return k * k * (3.0F - 2.0F * k);
	}

	private static void v(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z, int color, float u, float w, int light) {
		vc.addVertex(pose, x, y, z).setColor(color).setUv(u, w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 1, 0);
	}

	private static void render(LevelRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level != null) {
			YamiSunClient.render(ctx);   // Soleil Noir
		}
		if (level == null || HOLES.isEmpty() && SINKS.isEmpty() && TORNADOS.isEmpty() && PROJS.isEmpty()) {
			return;
		}
		var ls = ctx.levelState();
		float partial = ls.worldPartialTicks;
		float t = (float) ls.gameTime + partial;
		Vec3 cam = ls.cameraRenderState.pos;
		PoseStack ps = ctx.poseStack();
		for (Hole h : HOLES.values()) {
			renderHole(ctx, level, h, t, cam);
		}
		if (!SINKS.isEmpty()) {
			ctx.submitNodeCollector().submitCustomGeometry(ps, GuraMesh.blockType(), (pose, vc) -> {
				for (Sink s : SINKS) {
					renderSink(vc, pose, level, s, t, cam);
				}
			});
		}
		for (Tornado o : TORNADOS.values()) {
			renderTornado(ctx, level, o, t, cam);
		}
		if (!PROJS.isEmpty()) {
			ctx.submitNodeCollector().submitCustomGeometry(ps, GuraMesh.blockType(), (pose, vc) -> {
				for (Proj p : PROJS.values()) {
					Vec3 at = p.prev.lerp(p.pos, partial);
					Vector3f c = new Vector3f((float) (at.x - cam.x), (float) (at.y - cam.y), (float) (at.z - cam.z));
					Quaternionf rot = new Quaternionf().rotateAxis((p.age + partial) * 0.45F, p.axis);
					GuraMesh.blockCube(vc, pose, c, 0.42F, rot, GuraMesh.sprite(p.state), tint(p.state), light(level, at.x, at.y, at.z));
				}
			});
		}
	}

	private static int tint(BlockState st) {
		if (st.is(BlockTags.LEAVES)) {
			return 0xFF5A9A3A;
		}
		if (st.is(Blocks.SHORT_GRASS) || st.is(Blocks.TALL_GRASS) || st.is(Blocks.FERN)) {
			return 0xFF6AA84F;
		}
		return 0xFFFFFFFF;
	}

	// ---- mer de ténèbres

	/** Opacité d'une case : apparition, bord pendant le retrait, disparition finale. */
	private static float cellAlpha(Hole h, Cell c, float t) {
		float a = sm((t - c.born) / 6.0F);
		if (h.retract) {
			double d = Math.sqrt((c.x + 0.5 - h.contact.x) * (c.x + 0.5 - h.contact.x) + (c.z + 0.5 - h.contact.z) * (c.z + 0.5 - h.contact.z));
			a *= Mth.clamp((float) (h.radius - d + 1.0), 0.0F, 1.0F);
		}
		if (h.ended >= 0) {
			a *= 1.0F - sm((t - h.ended) / 6.0F);
		}
		return a;
	}

	/**
	 * Hauteur de la mer de ténèbres au sommet (wx, wz) du monde : houle qui roule dans deux directions, clapot, front de la
	 * marée soulevé en vague qui avance, gonflement sous la main. Renvoie {hauteur en blocs, crête 0..1}.
	 */
	private static float[] sea(Hole h, float wx, float wz, float t) {
		float roll = Mth.sin(wx * 0.29F + wz * 0.17F - t * 0.11F) * 0.55F + Mth.sin(wz * 0.41F - wx * 0.13F - t * 0.16F) * 0.35F;
		float chop = Mth.sin(wx * 1.3F + t * 0.31F) * Mth.sin(wz * 1.15F - t * 0.27F) * 0.3F;
		float w = Mth.clamp(0.5F + 0.42F * (roll + chop), 0.0F, 1.0F);
		float dx = (float) (wx - h.contact.x), dz = (float) (wz - h.contact.z);
		float d = Mth.sqrt(dx * dx + dz * dz);
		float front = 0.0F;
		if (!h.retract && h.ended < 0) {
			float e = (h.radius - d) / 1.8F;
			front = (float) Math.exp(-e * e) * (0.7F + 0.3F * Mth.sin(t * 0.3F + d));
		}
		float well = (float) Math.exp(-(d * d) / 2.5F) * (0.6F + 0.4F * Mth.sin(t * 0.25F));
		float height = WAVE * w + FRONT * front + 0.35F * well;
		return new float[] {height, Mth.clamp(w * w * 0.9F + front * 0.8F + well * 0.5F, 0.0F, 1.0F)};
	}

	/** Couleur de la mer : creux noirs, crêtes aux reflets violet sombre. */
	private static int seaColor(float crest, float a) {
		float k = crest * crest;
		int r = (int) Mth.lerp(k, 10, 92), g = (int) Mth.lerp(k, 6, 64), b = (int) Mth.lerp(k, 16, 140);
		return GuraMesh.argb(a, r << 16 | g << 8 | b);
	}

	private static void renderHole(LevelRenderContext ctx, ClientLevel level, Hole h, float t, Vec3 cam) {
		if (h.cells.isEmpty()) {
			return;
		}
		PoseStack ps = ctx.poseStack();
		float eps = 0.03F;
		ctx.submitNodeCollector().submitCustomGeometry(ps, RenderTypes.entityTranslucent(INK), (pose, vc) -> {
			for (Cell c : h.cells.values()) {
				float a = cellAlpha(h, c, t);
				if (a <= 0.01F) {
					continue;
				}
				float top = seaLevel(level, c) + eps;
				float x0 = (float) (c.x - cam.x), z0 = (float) (c.z - cam.z), y = (float) (top - cam.y);
				// les quatre coins : hauteur des vagues calculée par sommet du monde (aucune couture entre cases)
				float[] s00 = sea(h, c.x, c.z, t), s01 = sea(h, c.x, c.z + 1, t), s11 = sea(h, c.x + 1, c.z + 1, t), s10 = sea(h, c.x + 1, c.z, t);
				inkV(vc, pose, c.x, c.z, x0, y + s00[0], z0, seaColor(s00[1], a), t);
				inkV(vc, pose, c.x, c.z + 1, x0, y + s01[0], z0 + 1, seaColor(s01[1], a), t);
				inkV(vc, pose, c.x + 1, c.z + 1, x0 + 1, y + s11[0], z0 + 1, seaColor(s11[1], a), t);
				inkV(vc, pose, c.x + 1, c.z, x0 + 1, y + s10[0], z0, seaColor(s10[1], a), t);
				for (Direction d : Direction.Plane.HORIZONTAL) {
					Cell n = h.at(c.x + d.getStepX(), c.z + d.getStepZ());
					float[] ea, eb;
					switch (d) {
						case NORTH -> { ea = s00; eb = s10; }
						case SOUTH -> { ea = s11; eb = s01; }
						case WEST -> { ea = s01; eb = s00; }
						default -> { ea = s10; eb = s11; }
					}
					if (n != null) {
						float nt = seaLevel(level, n) + eps;
						if (nt < top - 0.05F) {
							// marche : l'encre coule sur la face verticale
							curtain(vc, pose, x0, z0, d, y + ea[0], y + eb[0], (float) (nt - cam.y), seaColor(0.0F, a), c, t);
						}
					} else {
						// bord : langue d'encre irrégulière qui avance et recule
						fringe(vc, pose, x0, z0, d, y + ea[0], y + eb[0], y, a, c, t);
					}
				}
			}
		});
	}

	/** Sommet de l'encre : la texture coule et ondule selon la position dans le monde (continue d'une case à l'autre). */
	private static void inkV(VertexConsumer vc, PoseStack.Pose pose, int wx, int wz, float x, float y, float z, int col, float t) {
		float u = wx * 0.25F + t * 0.006F + 0.06F * Mth.sin(t * 0.05F + wz * 0.6F);
		float w = wz * 0.25F - t * 0.004F + 0.06F * Mth.sin(t * 0.043F + wx * 0.55F);
		v(vc, pose, x, y, z, col, u, w, FULL);
	}

	/** Coins (a, b) d'un côté de case, dans le sens des sommets. */
	private static float[] side(float x0, float z0, Direction d, float o) {
		return switch (d) {
			case NORTH -> new float[] {x0, z0 - o, x0 + 1, z0 - o};
			case SOUTH -> new float[] {x0 + 1, z0 + 1 + o, x0, z0 + 1 + o};
			case WEST -> new float[] {x0 - o, z0 + 1, x0 - o, z0};
			default -> new float[] {x0 + 1 + o, z0, x0 + 1 + o, z0 + 1};
		};
	}

	/** Rideau d'encre sur la face verticale d'une marche (côté d du bloc). */
	private static void curtain(VertexConsumer vc, PoseStack.Pose pose, float x0, float z0, Direction d, float yTopA, float yTopB, float yBot,
			int col, Cell c, float t) {
		float[] s = side(x0, z0, d, 0.015F);
		float flow = t * 0.01F;
		v(vc, pose, s[0], yTopA, s[1], col, c.x * 0.25F, flow, FULL);
		v(vc, pose, s[2], yTopB, s[3], col, c.x * 0.25F + 0.25F, flow, FULL);
		v(vc, pose, s[2], yBot, s[3], col, c.x * 0.25F + 0.25F, flow + (yTopB - yBot) * 0.25F, FULL);
		v(vc, pose, s[0], yBot, s[1], col, c.x * 0.25F, flow + (yTopA - yBot) * 0.25F, FULL);
	}

	/** Langue d'encre au bord : déborde de 0 à 0,45 bloc, ondule, retombe vers le sol et s'efface vers l'extérieur. */
	private static void fringe(VertexConsumer vc, PoseStack.Pose pose, float x0, float z0, Direction d, float ya, float yb, float yGround,
			float a, Cell c, float t) {
		float h0 = 0.12F + 0.3F * (0.5F + 0.5F * Mth.sin(t * 0.13F + c.x * 1.7F + c.z * 2.3F + d.ordinal()));
		float h1 = 0.12F + 0.3F * (0.5F + 0.5F * Mth.sin(t * 0.11F + c.x * 2.1F - c.z * 1.3F + d.ordinal() * 2));
		int in = seaColor(0.25F, a), out = GuraMesh.argb(0.0F, 0x050308);
		float[] s = side(x0, z0, d, 0.0F);
		float nx = d.getStepX(), nz = d.getStepZ();
		float u = c.x * 0.25F, w = c.z * 0.25F;
		v(vc, pose, s[0], ya, s[1], in, u, w, FULL);
		v(vc, pose, s[2], yb, s[3], in, u + 0.25F, w, FULL);
		v(vc, pose, s[2] + nx * h1, yGround - 0.004F, s[3] + nz * h1, out, u + 0.25F, w + 0.1F, FULL);
		v(vc, pose, s[0] + nx * h0, yGround - 0.004F, s[1] + nz * h0, out, u, w + 0.1F, FULL);
	}

	// ---- blocs engloutis par le bas

	private static void renderSink(VertexConsumer vc, PoseStack.Pose pose, ClientLevel level, Sink s, float t, Vec3 cam) {
		float a = t - s.born;
		if (a < 0 || a > s.dur) {
			return;
		}
		float k = a / s.dur;
		// tremble au début, puis est tiré vers le bas de plus en plus vite
		float shake = a < 6 ? (1.0F - a / 6.0F) * 0.05F : 0.012F;
		float down = s.depth * (float) Math.pow(k, 1.55);
		float tilt = s.tilt * sm(k * 1.4F);
		Quaternionf rot = new Quaternionf().rotateAxis(tilt, s.tiltAxis);
		float jx = Mth.sin(a * 9.0F) * shake, jz = Mth.cos(a * 8.0F) * shake;
		for (int i = 0; i < s.states.length; i++) {
			Vector3f rel = new Vector3f(s.x[i] + 0.5F - s.px, s.y[i] + 0.5F - s.surface, s.z[i] + 0.5F - s.pz).rotate(rot);
			float wy = s.surface + rel.y - down;
			if (wy < s.surface - 1.0F) {
				continue;   // entièrement passé sous la surface noire
			}
			Vector3f c = new Vector3f((float) (s.px + rel.x + jx - cam.x), (float) (wy - cam.y), (float) (s.pz + rel.z + jz - cam.z));
			BlockState st = s.states[i];
			int light = light(level, s.x[i] + 0.5, s.y[i] + 0.5, s.z[i] + 0.5);
			if (st != null) {
				GuraMesh.blockCube(vc, pose, c, 0.5F, rot, GuraMesh.sprite(st), tint(st), light);
			} else {
				GuraMesh.blockCube(vc, pose, c, 0.18F, rot, GuraMesh.sprite(Blocks.COAL_BLOCK.defaultBlockState()), 0xFFFFFFFF, light);
			}
		}
	}

	// ---- tornade

	/** La colonne penche vers l'arrière du lanceur en montant (fraction de la hauteur). */
	private static final float LEAN = 0.3F;

	/**
	 * Pied de la tornade : le milieu du dos du lanceur (position interpolée, elle le suit) et sa direction « arrière » ;
	 * à défaut (lanceur hors de vue), la position envoyée par le serveur.
	 */
	private static Vec3[] base(ClientLevel level, Tornado o, float partial) {
		net.minecraft.world.entity.Entity e = level.getEntity(o.owner);
		if (e instanceof net.minecraft.world.entity.LivingEntity le) {
			float yaw = Mth.rotLerp(partial, le.yBodyRotO, le.yBodyRot) * Mth.DEG_TO_RAD;
			Vec3 back = new Vec3(Mth.sin(yaw), 0, -Mth.cos(yaw));
			return new Vec3[] {e.getPosition(partial).add(back.x * 0.32, 1.15, back.z * 0.32), back};
		}
		Vec3 c = o.prev.lerp(o.center, Mth.clamp((now() + partial - o.moved) / 2.0F, 0.0F, 1.0F));
		return new Vec3[] {c, Vec3.ZERO};
	}

	/** Position du centre de la spirale à la hauteur hf (0..1) : elle sort du dos, penche en arrière, se tord et ondule. */
	private static Vector3f axis(Tornado o, Vec3 base, Vec3 back, float hf, float t, Vec3 cam, float height) {
		float sway = (0.6F + 1.6F * o.power) * hf * hf;
		float lean = (float) Math.pow(hf, 1.3) * height * LEAN;
		float sx = Mth.sin(t * 0.045F + hf * 2.6F) * sway + (float) back.x * lean, sz = Mth.cos(t * 0.038F + hf * 2.1F) * sway + (float) back.z * lean;
		return new Vector3f((float) (base.x - cam.x) + sx, (float) (base.y - cam.y) + hf * height, (float) (base.z - cam.z) + sz);
	}

	/** Rien de dense collé à la caméra (vue du lanceur à la 1re personne) : fondu sous 1,5 bloc, plein à 4 blocs. */
	private static float nearCam(Vector3f relToCam) {
		return Mth.clamp((relToCam.length() - 1.5F) / 2.5F, 0.0F, 1.0F);
	}

	private static void renderTornado(LevelRenderContext ctx, ClientLevel level, Tornado o, float t, Vec3 cam) {
		float age = t - o.born;
		float grow = sm(age / Math.max(1.0F, o.wind));
		float fade = o.fadeStart >= 0 ? 1.0F - sm((t - o.fadeStart) / 26.0F) : 1.0F;
		if (o.ended >= 0) {
			fade = Math.min(fade, 1.0F - sm((t - o.ended) / 4.0F));
		}
		if (grow <= 0.01F || fade <= 0.01F) {
			return;
		}
		final float fadeK = fade;
		Vec3[] bl = base(level, o, t - (float) Math.floor(t));
		Vec3 base = bl[0], back = bl[1];
		float height = o.height * grow * (0.4F + 0.6F * fade);
		float radius = o.radius * (0.25F + 0.75F * grow) * fade;
		PoseStack ps = ctx.poseStack();
		int light = FULL;
		// plusieurs couches de spirale : cœur dense, paroi principale, voile extérieur ; chacune tourne à sa vitesse
		float[][] layers = {{0.62F, 0.95F, 0.055F, 2.6F}, {1.0F, 0.85F, 0.035F, 1.8F}, {1.22F, 0.45F, 0.022F, 1.2F}};
		for (float[] L : layers) {
			float rm = L[0], alpha = L[1] * fadeK, speed = L[2], twist = L[3];
			ctx.submitNodeCollector().submitCustomGeometry(ps, RenderTypes.entityTranslucent(TWISTER), (pose, vc) -> {
				int rings = 18, segs = 28;
				for (int j = 0; j < rings; j++) {
					float h0 = (float) j / rings, h1 = (float) (j + 1) / rings;
					Vector3f c0 = axis(o, base, back, h0, t, cam, height), c1 = axis(o, base, back, h1, t, cam, height);
					float n0 = nearCam(c0), n1 = nearCam(c1);
					float r0 = radius * rm * profile(h0, t), r1 = radius * rm * profile(h1, t);
					for (int s = 0; s < segs; s++) {
						float a0 = (float) s / segs * Mth.TWO_PI, a1 = (float) (s + 1) / segs * Mth.TWO_PI;
						float u0 = (float) s / segs * 2.0F - t * speed + h0 * twist, u1 = (float) (s + 1) / segs * 2.0F - t * speed + h0 * twist;
						float u0b = u0 + (h1 - h0) * twist, u1b = u1 + (h1 - h0) * twist;
						// la paroi ondule (déformation dynamique)
						float d00 = 1.0F + 0.08F * Mth.sin(a0 * 3 + t * 0.2F + h0 * 9), d10 = 1.0F + 0.08F * Mth.sin(a1 * 3 + t * 0.2F + h0 * 9);
						float d01 = 1.0F + 0.08F * Mth.sin(a0 * 3 + t * 0.2F + h1 * 9), d11 = 1.0F + 0.08F * Mth.sin(a1 * 3 + t * 0.2F + h1 * 9);
						int ca = GuraMesh.argb(alpha * edgeAlpha(h0) * n0, 0xFFFFFF), cb = GuraMesh.argb(alpha * edgeAlpha(h1) * n1, 0xFFFFFF);
						v(vc, pose, c0.x + Mth.cos(a0) * r0 * d00, c0.y, c0.z + Mth.sin(a0) * r0 * d00, ca, u0, h0 * 2, light);
						v(vc, pose, c0.x + Mth.cos(a1) * r0 * d10, c0.y, c0.z + Mth.sin(a1) * r0 * d10, ca, u1, h0 * 2, light);
						v(vc, pose, c1.x + Mth.cos(a1) * r1 * d11, c1.y, c1.z + Mth.sin(a1) * r1 * d11, cb, u1b, h1 * 2, light);
						v(vc, pose, c1.x + Mth.cos(a0) * r1 * d01, c1.y, c1.z + Mth.sin(a0) * r1 * d01, cb, u0b, h1 * 2, light);
					}
				}
			});
		}
		// blocs absorbés qui tournoient dans la spirale (types réellement stockés)
		if (o.types.length > 0) {
			int count = Math.min(170, 18 + o.total / 3);
			ctx.submitNodeCollector().submitCustomGeometry(ps, GuraMesh.blockType(), (pose, vc) -> {
				Random r = new Random(o.born == 0 ? 7 : (long) o.born * 31L);
				for (int k = 0; k < count; k++) {
					BlockState st = o.types[r.nextInt(o.types.length)];
					float hf = r.nextFloat();
					float a = r.nextFloat() * Mth.TWO_PI + t * (0.12F + 0.1F * r.nextFloat()) * (1.3F - hf * 0.5F);
					float rr = radius * profile(hf, t) * (0.75F + 0.35F * r.nextFloat());
					float size = (0.18F + 0.22F * r.nextFloat()) * (0.6F + 0.4F * o.power);
					Vector3f axisV = new Vector3f(r.nextFloat() - 0.5F, r.nextFloat() - 0.5F, r.nextFloat() - 0.5F).normalize();
					Vector3f c = axis(o, base, back, hf, t, cam, height).add(Mth.cos(a) * rr, Mth.sin(t * 0.3F + k) * 0.2F, Mth.sin(a) * rr);
					if (st == null || c.length() < 1.6F) {
						continue;
					}
					GuraMesh.blockCube(vc, pose, c, size * fadeK, new Quaternionf().rotateAxis(t * 0.3F + k, axisV), GuraMesh.sprite(st), tint(st),
							light(level, c.x + cam.x, c.y + cam.y, c.z + cam.z));
				}
			});
		}
	}

	/** Profil de la tornade : étroite au dos du lanceur, évasée en haut, avec des renflements qui montent. */
	private static float profile(float hf, float t) {
		return (0.12F + 1.1F * (float) Math.pow(hf, 0.8)) * (1.0F + 0.07F * Mth.sin(hf * 12.0F - t * 0.25F));
	}

	/** Fondu au pied et au sommet de la spirale. */
	private static float edgeAlpha(float hf) {
		return Mth.clamp(hf * 6.0F, 0.35F, 1.0F) * Mth.clamp((1.0F - hf) * 5.0F, 0.0F, 1.0F);
	}
}
