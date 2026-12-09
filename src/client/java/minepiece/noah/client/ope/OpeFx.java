package minepiece.noah.client.ope;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import minepiece.noah.ability.ope.OpeAbilities;
import minepiece.noah.ability.ope.OpeState;
import minepiece.noah.client.gura.GuraMesh;
import minepiece.noah.network.OpeFxPayload;
import minepiece.noah.network.OpeSliceFxPayload;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Effets de l'Ope Ope no Mi, d'après les images officielles (wiki One Piece, voir tools/ope/reference/) :
 *  - ROOM : sphère bleu pâle transparente, seule la paroi se devine (plus claire sur les bords, comme une bulle) ; elle naît
 *    en petite sphère dans la main puis s'étend ; pendant l'expansion, un anneau de poussière court au sol sur son bord.
 *  - Shambles : cube de découpe lumineux aux deux endroits échangés.
 *  - Takt : anneaux bleus qui tournent autour de ce qui est soulevé ; souffle au lancer ; éclats à l'impact.
 *  - Counter Shock : éclairs bleu-blanc ramifiés des paumes à la cible, qui jaillissent tout autour d'elle.
 *  - Gamma Knife : courte lame d'énergie vert pâle dans la main, gerbe de rayons verts dans la cible, lueur verte des
 *    organes touchés pendant le saignement.
 * Tout est dessiné dans un seul lot trié (OpeBatch, atlas textures/fx/ope/atlas.png).
 */
public final class OpeFx {
	static final int ROOM_RGB = 0x9FE4FF;
	/** Teinte bleue de la paroi de la ROOM (plus soutenue que ROOM_RGB, pour que le dôme se lise bleuté). */
	static final int ROOM_TINT = 0x6FB6FF;
	static final int SHOCK_CORE = 0xF2F8FF;
	static final int SHOCK_GLOW = 0x5EA8FF;
	static final int GAMMA_CORE = 0xF0FFF4;
	static final int GAMMA_GLOW = 0x86FFAE;
	private static final DustParticleOptions BLUE = new DustParticleOptions(0x9FE4FF, 0.6F);
	private static final int MAX_EFFECTS = 300;
	private static final List<Fx> EFFECTS = new ArrayList<>();
	private static final List<Fx> PENDING = new ArrayList<>();
	static final OpeBatch BATCH = new OpeBatch();

	private OpeFx() {}

	// ================================================================== réception, tick

	public static void receive(OpeFxPayload p) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return;
		}
		double born = mc.level.getGameTime();
		Vec3 pos = new Vec3(p.x(), p.y(), p.z());
		Vec3 v = new Vec3(p.vx(), p.vy(), p.vz());
		Fx fx = switch (p.kind()) {
			case OpeFxPayload.ROOM_OPEN -> new RoomOpen(p.owner(), pos);
			case OpeFxPayload.SHAMBLES -> new Shambles(pos, p.a(), p.b());
			case OpeFxPayload.TAKT_LIFT -> new Ring(pos, p.a(), 12, ROOM_RGB);
			case OpeFxPayload.TAKT_THROW -> new Throw(pos, v);
			case OpeFxPayload.TAKT_HIT -> new Hit(pos, p.a());
			case OpeFxPayload.SHOCK -> new Shock(p.owner(), p.other(), pos, v, p.a(), true);
			case OpeFxPayload.SHOCK_CHAIN -> new Shock(-1, p.other(), pos, v, p.a(), false);
			case OpeFxPayload.GAMMA_ULT -> OpeGamma.start(p, (long) born);
			case OpeFxPayload.GAMMA_ULT_END -> {
				OpeGamma.stop(p.owner());
				yield null;
			}
			case OpeFxPayload.CUT -> new Cut(p.other(), pos, v, p.a(), p.b(), (long) (born * 31) + p.other());
			case OpeFxPayload.CRATER -> new Crater(pos, v, p.a());
			default -> null;
		};
		if (fx == null) {
			return;
		}
		fx.born = born;
		synchronized (PENDING) {
			PENDING.add(fx);
		}
	}

	/** Découpe : la lame balaie la surface coupée (OpeSliceFxPayload). */
	public static void receiveSlice(OpeSliceFxPayload p) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || p.ends().size() < 2) {
			return;
		}
		Fx fx = new Slice(p.owner(), new Vec3(p.x(), p.y(), p.z()), List.copyOf(p.ends()));
		fx.born = mc.level.getGameTime();
		synchronized (PENDING) {
			PENDING.add(fx);
		}
	}

	private static void flush() {
		synchronized (PENDING) {
			for (Fx fx : PENDING) {
				if (EFFECTS.size() >= MAX_EFFECTS) {
					EFFECTS.remove(0);
				}
				EFFECTS.add(fx);
			}
			PENDING.clear();
		}
	}

	public static void clear() {
		EFFECTS.clear();
		OpeGamma.clear();
		synchronized (PENDING) {
			PENDING.clear();
		}
	}

	public static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null) {
			clear();
			return;
		}
		double now = level.getGameTime();
		flush();
		for (Iterator<Fx> it = EFFECTS.iterator(); it.hasNext();) {
			Fx fx = it.next();
			float age = (float) (now - fx.born);
			fx.tick(level, age);
			if (age > fx.life + 1) {
				it.remove();
			}
		}
		roomParticles(level, now);
	}

	/** Pendant que la ROOM s'étend : poussière soulevée au sol sur son bord (image officielle de la ROOM) ; et la poussière
	 * bleue autour de ce que Takt tient. */
	private static void roomParticles(ClientLevel level, double now) {
		RandomSource rng = level.getRandom();
		for (Player pl : level.players()) {
			OpeState s = OpeAbilities.state(pl);
			if (!s.open()) {
				continue;
			}
			double openT = now - s.openedAt();
			if (s.growing() || (openT >= 3 && openT < 16)) {
				float r = s.radiusAt(now) * (float) ease(Mth.clamp((openT - 3) / 9.0, 0.0, 1.0));
				// tant que le bord est tout près du joueur, pas de poussière : elle cacherait l'anneau de la main
				int n = r < 6.0F ? 0 : 10 + (int) (r * 0.8);
				for (int i = 0; i < n; i++) {
					double a = rng.nextDouble() * Math.PI * 2.0;
					double x = s.x() + Math.cos(a) * r, z = s.z() + Math.sin(a) * r;
					double y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z));
					if (Math.abs(y - s.y()) > 6.0) {
						continue;   // le bord passe au-dessus d'un ravin ou dans une colline : pas de poussière
					}
					level.addParticle(i % 3 == 0 ? ParticleTypes.CLOUD : ParticleTypes.POOF, x, y + 0.15, z,
							Math.cos(a) * 0.12, 0.02 + rng.nextDouble() * 0.05, Math.sin(a) * 0.12);
				}
			}
			int chance = s.held().size() > 6 ? 6 : 2;
			for (int id : s.held()) {
				Entity e = level.getEntity(id);
				if (e != null && rng.nextInt(chance) == 0) {
					level.addParticle(BLUE, e.getX() + (rng.nextDouble() - 0.5) * e.getBbWidth() * 1.6, e.getY() + rng.nextDouble() * e.getBbHeight(),
							e.getZ() + (rng.nextDouble() - 0.5) * e.getBbWidth() * 1.6, 0, 0.02, 0);
				}
			}
			// morceaux détachés par la découpe qui flottent dans la ROOM : un peu de poussière bleue autour
			if (s.open()) {
				float r = s.radiusAt(now);
				for (FallingBlockEntity fb : level.getEntitiesOfClass(FallingBlockEntity.class, new AABB(s.center(), s.center()).inflate(r),
						Entity::isNoGravity)) {
					if (rng.nextInt(10) == 0) {
						level.addParticle(BLUE, fb.getX() + (rng.nextDouble() - 0.5) * 1.2, fb.getY() + rng.nextDouble() * 1.1,
								fb.getZ() + (rng.nextDouble() - 0.5) * 1.2, 0, -0.01, 0);
					}
				}
			}
		}
	}

	// ================================================================== rendu

	public static void render(LevelRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return;
		}
		flush();
		var ls = ctx.levelState();
		float partial = ls.worldPartialTicks;
		double now = ls.gameTime + partial;
		Ctx c = new Ctx(ls.cameraRenderState.pos, partial);
		BATCH.camRot = new Quaternionf(mc.gameRenderer.mainCamera().rotation());
		OpeGamma.SMOKE.camRot = BATCH.camRot;
		domes(c, mc.level, now);
		for (Fx fx : EFFECTS) {
			float age = (float) (now - fx.born);
			if (age >= 0 && age <= fx.life) {
				fx.render(c, age);
			}
		}
		tracePreview(c, mc, now);
		OpeGamma.SMOKE.submit(ctx.poseStack(), ctx.submitNodeCollector());   // fumée du Gamma Knife d'abord : les éclairs passent devant
		BATCH.submit(ctx.poseStack(), ctx.submitNodeCollector());
	}

	/** Découpe en cours (clic maintenu) : le tracé s'affiche en bleu là où la coupe s'arrêtera, avec un point au bout du regard. */
	private static void tracePreview(Ctx c, Minecraft mc, double now) {
		if (!OpeSlash.tracing() || mc.player == null) {
			return;
		}
		List<Vec3> pts = OpeSlash.preview(mc, c.partial());
		if (pts.isEmpty()) {
			return;
		}
		float pulse = 0.8F + 0.2F * (float) Math.sin(now * 0.9);
		boolean fp = mc.getCameraEntity() == mc.player && mc.options.getCameraType().isFirstPerson();
		if (fp) {
			pts = near(c, pts, NEAR);   // en 1re personne, le tracé reste devant tout (arbres, créatures)
		} else {
			fan(c, hand(mc.player, c.partial()), pts, 0.18F * pulse, pts.size());
		}
		if (pts.isEmpty()) {
			return;
		}
		polyline(c, pts, 0.6F * pulse, 0.95F, pts.size());
		Vector3f tip = c.rel(pts.getLast());
		float w = 0.04F + tip.length() * 0.035F;
		BATCH.billboard(tip, w, (float) (now * 0.3), OpeBatch.SPARK, GuraMesh.argb(0.9F, 0xE6F8FF));
		BATCH.billboard(tip, w * 0.6F, 0, OpeBatch.DISC, GuraMesh.argb(0.55F * pulse, ROOM_RGB));
	}

	/** Distance à laquelle le tracé est dessiné en 1re personne. */
	private static final double NEAR = 4.0;

	/**
	 * Points ramenés à dist blocs de la caméra, sur la même ligne de vue. En 1re personne, tous les points du tracé sont sur
	 * des rayons partis de l'œil : à l'écran, le dessin ne change pas, mais il passe devant les arbres et les créatures.
	 */
	static List<Vec3> near(Ctx c, List<Vec3> pts, double dist) {
		List<Vec3> out = new ArrayList<>(pts.size());
		for (Vec3 p : pts) {
			Vec3 d = p.subtract(c.cam());
			double l = d.length();
			if (l > 1.0E-3) {
				out.add(c.cam().add(d.scale(dist / l)));
			}
		}
		return out;
	}

	/** Bord de la coupe : halo bleu et cœur blanc, plus larges au loin pour rester visibles ; les count premiers points. */
	static void polyline(Ctx c, List<Vec3> pts, float glow, float core, int count) {
		int n = Math.min(count, pts.size());
		Vector3f prev = c.rel(pts.get(0));
		for (int i = 1; i < n; i++) {
			Vector3f cur = c.rel(pts.get(i));
			if (prev.distanceSquared(cur) > 1.0E-6F) {
				float wa = 0.018F + prev.length() * 0.004F, wb = 0.018F + cur.length() * 0.004F;
				BATCH.streak(prev, cur, wa * 4.0F, wb * 4.0F, GuraMesh.argb(glow, ROOM_RGB), GuraMesh.argb(glow, ROOM_RGB), OpeBatch.BOLT);
				BATCH.streak(prev, cur, wa, wb, GuraMesh.argb(core, 0xF4FBFF), GuraMesh.argb(core, 0xF4FBFF), OpeBatch.BOLT);
			}
			prev = cur;
		}
	}

	/** Surface de la coupe : éventail translucide de la main jusqu'au bord (transparent près de la main), tourné vers la caméra. */
	static void fan(Ctx c, Vec3 from, List<Vec3> pts, float alpha, int count) {
		int n = Math.min(count, pts.size());
		Vector3f h = c.rel(from);
		int c0 = GuraMesh.argb(0.0F, ROOM_RGB), c1 = GuraMesh.argb(alpha, 0xCFEFFF);
		for (int i = 1; i < n; i++) {
			Vector3f a = c.rel(pts.get(i - 1)), b = c.rel(pts.get(i));
			Vector3f nrm = new Vector3f(a).sub(h).cross(new Vector3f(b).sub(h));
			if (nrm.lengthSquared() < 1.0E-8F) {
				continue;
			}
			if (nrm.dot(new Vector3f(h).negate()) >= 0) {
				BATCH.quad(h, a, b, h, OpeBatch.SOLID, c0, c1, c1, c0);
			} else {
				BATCH.quad(h, b, a, h, OpeBatch.SOLID, c0, c1, c1, c0);
			}
		}
	}

	/** Les ROOM de tous les joueurs proches, et les anneaux autour de ce que leur Takt tient. */
	private static void domes(Ctx c, ClientLevel level, double now) {
		for (Player pl : level.players()) {
			OpeState s = OpeAbilities.state(pl);
			chargeRing(c, pl, s, now);
			float fade = 1.0F;
			float r = s.radiusAt(now);
			if (!s.open()) {
				double tc = now - s.closed();
				if (s.closed() <= 0 || tc > 12.0 || tc < 0) {
					continue;
				}
				fade = (float) (1.0 - tc / 12.0);
				r *= (float) (1.0 + 0.05 * tc / 12.0);
			}
			double openT = now - s.openedAt();
			float grow = (float) ease(Mth.clamp((openT - 3.0) / 9.0, 0.0, 1.0));
			if (grow <= 0.002F) {
				continue;   // la petite sphère est encore dans la main (RoomOpen)
			}
			Vec3 center = s.center();
			if (center.distanceTo(c.cam) > r * grow + 256.0) {
				continue;
			}
			sphere(c, center, r * grow, fade * (0.55F + 0.45F * grow), now);
			if (s.open() && s.held().size() > 6) {
				groupAura(c, level, s.held(), now);   // un morceau entier (arbre, pan de mur) : un seul anneau autour de lui
			} else if (s.open()) {
				for (int id : s.held()) {
					Entity e = level.getEntity(id);
					if (e != null) {
						heldAura(c, e, now);
					}
				}
			}
		}
	}

	/** Paroi de la ROOM : quasi transparente de face, plus claire et plus bleue sur les bords (rasante). */
	private static void sphere(Ctx c, Vec3 center, float radius, float fade, double now) {
		final int lat = 24, lon = 48;
		Vector3f cen = c.rel(center);
		// de l'intérieur, la paroi est vue de face partout (pas de bord rasant) : voile bleu uniforme, un peu plus marqué
		boolean inside = cen.length() < radius;
		baseRing(cen, radius, fade, inside);
		Vector3f[][] p = new Vector3f[lat + 1][lon + 1];
		int[][] col = new int[lat + 1][lon + 1];
		for (int i = 0; i <= lat; i++) {
			double phi = -Math.PI / 2.0 + Math.PI * i / lat;
			float cp = (float) Math.cos(phi), sp = (float) Math.sin(phi);
			for (int j = 0; j <= lon; j++) {
				double th = Math.PI * 2.0 * j / lon;
				Vector3f n = new Vector3f(cp * (float) Math.cos(th), sp, cp * (float) Math.sin(th));
				Vector3f v = new Vector3f(n).mul(radius).add(cen);
				float len = v.length();
				float facing = len < 1.0E-4F ? 1.0F : Math.abs(n.dot(v) / len);
				float rim = 1.0F - facing;
				float shimmer = 1.0F + 0.16F * (float) Math.sin(phi * 9.0 + th * 2.0 - now * 0.07);
				// de l'intérieur : voile bleu pâle bien visible sur le ciel et les maisons au-delà de la paroi, parcouru de
				// lentes ondes plus claires (la paroi « vit ») ; de l'extérieur : quasi transparent de face, clair sur les bords
				// (de l'intérieur, plus marqué près de l'horizon : on voit un mur bleuté tout autour, plus léger au-dessus)
				float wave = (float) Math.sin(phi * 6.0 + th * 2.0 - now * 0.09);
				float low = 1.0F - Math.max(0.0F, sp);
				low *= low;
				low *= low;
				float a = inside ? fade * (0.15F + 0.24F * low + 0.05F * wave) : fade * (0.085F + 0.5F * rim * rim * rim) * shimmer;
				int rgb = inside ? lerpRgb(ROOM_TINT, 0xE6F8FF, 0.2F + 0.15F * wave) : lerpRgb(ROOM_TINT, 0xD8F0FF, rim * rim * 0.8F);
				p[i][j] = v;
				col[i][j] = GuraMesh.argb(Math.min(0.8F, a), rgb);
			}
		}
		for (int i = 0; i < lat; i++) {
			for (int j = 0; j < lon; j++) {
				BATCH.quad(p[i][j], p[i][j + 1], p[i + 1][j + 1], p[i + 1][j], OpeBatch.SOLID,
						col[i][j], col[i][j + 1], col[i + 1][j + 1], col[i + 1][j]);
			}
		}
	}

	// ---- charge de la ROOM : l'anneau tourbillon sous la paume (GIF de l'anime envoyé par le joueur)

	/** Temps (de jeu) où B a été relâché : la croissance est linéaire depuis l'ouverture, on le retrouve depuis le rayon figé. */
	static double releaseTime(OpeState s) {
		return s.growing() ? Double.MAX_VALUE : s.growStart() + (s.radius() - OpeState.MIN_RADIUS) / OpeState.GROW_PER_TICK;
	}

	/** Taille (demi-largeur, blocs) et opacité de l'anneau de charge à cet instant, ou null s'il n'y en a pas. Pendant que B
	 * est tenu : il naît tout petit sous la paume puis s'élargit avec la ROOM ; au relâchement, il s'élargit d'un coup et
	 * s'efface (la ROOM part de la main). */
	static float[] chargeLook(OpeState s, double now) {
		if (!s.open()) {
			return null;
		}
		double rel = releaseTime(s);
		double age = now - s.growStart();
		float charge = Mth.clamp((s.radiusAt(Math.min(now, rel)) - OpeState.MIN_RADIUS) / (OpeState.MAX_RADIUS - OpeState.MIN_RADIUS), 0.0F, 1.0F);
		float size = 0.15F + 0.21F * charge;
		float alpha = Mth.clamp((float) age / 2.0F, 0.0F, 1.0F);
		if (now < rel) {
			size *= (float) ease(Mth.clamp(age / 6.0, 0.0, 1.0));   // il naît tout petit (premières images du GIF)
		} else {
			float d = (float) (now - rel);
			if (d >= 7.0F) {
				return null;
			}
			size *= 1.0F + 1.6F * d;
			alpha *= 1.0F - d / 7.0F;
		}
		return size < 0.02F || alpha <= 0.01F ? null : new float[] {size, alpha};
	}

	/** Rotation de l'anneau (radians). */
	static float chargeSpin(double now) {
		return (float) (-now * 0.55);
	}

	/** Anneau de charge dans le monde, sous la main du bras tendu (OpePose). En 1re personne, c'est OpeHand qui le dessine
	 * avec le bras, dans la passe de la main. */
	private static void chargeRing(Ctx c, Player pl, OpeState s, double now) {
		Minecraft mc = Minecraft.getInstance();
		if (pl == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson()) {
			return;
		}
		float[] look = chargeLook(s, now);
		if (look != null) {
			vortexRing(BATCH, c.rel(palm(pl, c.partial)), look[0], chargeSpin(now), look[1]);
		}
	}

	/** Juste sous la paume du bras tendu (OpePose) : bras à l'horizontale à hauteur d'épaule, main à ~0,6 bloc devant. */
	static Vec3 palm(Player pl, float partial) {
		float yaw = Mth.rotLerp(partial, pl.yBodyRotO, pl.yBodyRot) * Mth.DEG_TO_RAD;
		Vec3 fwd = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
		Vec3 right = new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw));
		return pl.getPosition(partial).add(0, pl.isCrouching() ? 0.8 : 1.1, 0).add(fwd.scale(0.64)).add(right.scale(0.33));
	}

	/** Anneau horizontal en deux couches (bande déchirée qui tourne, couche plus large et plus rapide par-dessus) et un
	 * liseré de lueur bleu pâle. */
	static void vortexRing(OpeBatch batch, Vector3f c, float size, float spin, float alpha) {
		vortexRing(batch, c, new Vector3f(1, 0, 0), new Vector3f(0, 0, 1), size, spin, alpha);
	}

	/** Le même anneau dans le plan (ax, az) (unitaires, perpendiculaires ; la seconde couche est décalée côté ax × az). */
	static void vortexRing(OpeBatch batch, Vector3f c, Vector3f ax, Vector3f az, float size, float spin, float alpha) {
		final int seg = 48, rep = 2;
		Vector3f up = new Vector3f(az).cross(ax);
		for (int layer = 0; layer < 2; layer++) {
			float ri = size * (layer == 0 ? 0.70F : 0.80F), ro = size * (layer == 0 ? 1.22F : 1.34F);
			float sp = layer == 0 ? spin : spin * 1.7F + 2.1F;
			Vector3f o = new Vector3f(up).mul(layer == 0 ? 0.0F : size * 0.04F).add(c);
			int col = GuraMesh.argb(alpha * (layer == 0 ? 0.95F : 0.5F), 0xF2FAFF);
			for (int k = 0; k < seg; k++) {
				double a0 = sp + Math.PI * 2.0 * k / seg, a1 = sp + Math.PI * 2.0 * (k + 1) / seg;
				float s0 = (k % (seg / rep)) / (float) (seg / rep), s1 = s0 + 1.0F / (seg / rep);
				float c0 = (float) Math.cos(a0), n0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), n1 = (float) Math.sin(a1);
				Vector3f e0 = new Vector3f(ax).mul(c0).add(new Vector3f(az).mul(n0)), e1 = new Vector3f(ax).mul(c1).add(new Vector3f(az).mul(n1));
				Vector3f i0 = new Vector3f(e0).mul(ri).add(o), i1 = new Vector3f(e1).mul(ri).add(o);
				Vector3f o1 = new Vector3f(e1).mul(ro).add(o), o0 = new Vector3f(e0).mul(ro).add(o);
				batch.quadUv(i0, i1, o1, o0, OpeBatch.VORTEX, s0, 0.0F, s1, 1.0F, col, col, col, col);
			}
		}
		batch.flat(c, ax, az, size * 1.45F, spin, OpeBatch.RING, GuraMesh.argb(0.3F * alpha, ROOM_RGB));
	}

	/** Pied du dôme : une bande claire qui monte du sol sur un bloc et s'efface (la limite de la ROOM se lit au sol). */
	private static void baseRing(Vector3f cen, float radius, float fade, boolean inside) {
		final int seg = 96;
		final float h = 1.2F;
		float top = (float) Math.sqrt(Math.max(0.0F, radius * radius - h * h));
		int low = GuraMesh.argb(fade * (inside ? 0.62F : 0.45F), 0xC2E4FF), high = GuraMesh.argb(0.0F, ROOM_RGB);
		for (int k = 0; k < seg; k++) {
			double a0 = Math.PI * 2.0 * k / seg, a1 = Math.PI * 2.0 * (k + 1) / seg;
			float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
			Vector3f b0 = new Vector3f(c0 * radius, 0.02F, s0 * radius).add(cen);
			Vector3f b1 = new Vector3f(c1 * radius, 0.02F, s1 * radius).add(cen);
			Vector3f t1 = new Vector3f(c1 * top, h, s1 * top).add(cen);
			Vector3f t0 = new Vector3f(c0 * top, h, s0 * top).add(cen);
			BATCH.quad(b0, b1, t1, t0, OpeBatch.SOLID, low, low, high, high);
		}
	}

	/** Takt : deux anneaux bleus qui tournent autour de l'objet tenu, et une faible lueur. */
	/** Takt tient un morceau entier : un seul grand anneau autour de tous ses blocs. */
	private static void groupAura(Ctx c, ClientLevel level, List<Integer> ids, double now) {
		AABB box = null;
		for (int id : ids) {
			Entity e = level.getEntity(id);
			if (e != null) {
				AABB b = e.getBoundingBox().move(e.getPosition(c.partial).subtract(e.position()));
				box = box == null ? b : box.minmax(b);
			}
		}
		if (box == null) {
			return;
		}
		Vector3f m = c.rel(box.getCenter());
		float size = (float) Math.max(1.0, Math.max(box.getXsize(), box.getZsize()) * 0.62);
		float spin = (float) (now * 0.12);
		BATCH.flat(m, new Vector3f(1, 0, 0), new Vector3f(0, 0, 1), size, spin, OpeBatch.RING, GuraMesh.argb(0.7F, ROOM_RGB));
		BATCH.flat(m.add(0, (float) box.getYsize() * 0.3F, 0, new Vector3f()), new Vector3f(1, 0, 0), new Vector3f(0, 0, 1), size * 0.85F,
				-spin * 1.3F, OpeBatch.RING, GuraMesh.argb(0.45F, 0xD8F4FF));
	}

	private static void heldAura(Ctx c, Entity e, double now) {
		Vec3 mid = e.getPosition(c.partial).add(0, e.getBbHeight() * 0.5, 0);
		Vector3f m = c.rel(mid);
		float size = Math.max(0.7F, Math.max(e.getBbWidth(), e.getBbHeight() * 0.6F));
		float spin = (float) (now * 0.15);
		BATCH.flat(m, new Vector3f(1, 0, 0), new Vector3f(0, 0, 1), size * 1.05F, spin, OpeBatch.RING, GuraMesh.argb(0.75F, ROOM_RGB));
		Vector3f ta = new Vector3f(1, 0, 0);
		Vector3f tb = new Vector3f(0, (float) Math.cos(0.9), (float) Math.sin(0.9));
		BATCH.flat(m, ta, tb, size * 0.9F, -spin * 1.3F, OpeBatch.RING, GuraMesh.argb(0.45F, 0xD8F4FF));
		BATCH.billboard(m, size * 1.1F, 0, OpeBatch.DISC, GuraMesh.argb(0.22F, ROOM_RGB));
	}

	// ================================================================== outils

	record Ctx(Vec3 cam, float partial) {
		Vector3f rel(Vec3 w) {
			return new Vector3f((float) (w.x - cam.x), (float) (w.y - cam.y), (float) (w.z - cam.z));
		}
	}

	static double ease(double u) {
		return 1.0 - Math.pow(1.0 - u, 3.0);
	}

	static int lerpRgb(int a, int b, float t) {
		t = Mth.clamp(t, 0.0F, 1.0F);
		int r = (int) Mth.lerp(t, (a >> 16) & 255, (b >> 16) & 255);
		int g = (int) Mth.lerp(t, (a >> 8) & 255, (b >> 8) & 255);
		int bl = (int) Mth.lerp(t, a & 255, b & 255);
		return r << 16 | g << 8 | bl;
	}

	/** Main droite d'une entité (comme côté serveur, OpeAbilities.hand). */
	static Vec3 hand(Entity e, float partial) {
		Vec3 eye = e.getEyePosition(partial);
		Vec3 look = e.getViewVector(partial);
		Vec3 side = new Vec3(-look.z, 0, look.x);
		side = side.lengthSqr() < 1.0E-4 ? Vec3.ZERO : side.normalize();
		return eye.add(look.scale(0.55)).add(side.scale(0.3)).add(0, -0.4, 0);
	}

	/** Éclair : ligne brisée de a à b (déplacements au hasard, plus forts au milieu), avec quelques ramifications. */
	static void bolt(Vector3f a, Vector3f b, long seed, float jitter, float core, float alpha, int segments, boolean branches) {
		bolt(a, b, seed, jitter, core, alpha, segments, branches, SHOCK_GLOW, SHOCK_CORE);
	}

	/** Éclair de couleurs données (halo glowRgb, cœur coreRgb) : les éclairs verts du Gamma Knife. */
	static void bolt(Vector3f a, Vector3f b, long seed, float jitter, float core, float alpha, int segments, boolean branches, int glowRgb, int coreRgb) {
		RandomSource rng = RandomSource.create(seed);
		Vector3f d = new Vector3f(b).sub(a);
		float len = d.length();
		if (len < 1.0E-3F) {
			return;
		}
		Vector3f dir = new Vector3f(d).div(len);
		Vector3f s1 = Math.abs(dir.y) < 0.9F ? new Vector3f(dir).cross(0, 1, 0).normalize() : new Vector3f(dir).cross(1, 0, 0).normalize();
		Vector3f s2 = new Vector3f(dir).cross(s1).normalize();
		Vector3f prev = new Vector3f(a);
		for (int i = 1; i <= segments; i++) {
			float t = i / (float) segments;
			Vector3f next = new Vector3f(a).add(new Vector3f(d).mul(t));
			if (i < segments) {
				float amp = jitter * len * 0.12F * (float) Math.sin(Math.PI * t);
				next.add(new Vector3f(s1).mul((rng.nextFloat() - 0.5F) * 2.0F * amp)).add(new Vector3f(s2).mul((rng.nextFloat() - 0.5F) * 2.0F * amp));
			}
			segment(prev, next, core, alpha, glowRgb, coreRgb);
			if (branches && i < segments && rng.nextFloat() < 0.3F) {
				Vector3f bd = new Vector3f(dir).add(new Vector3f(s1).mul((rng.nextFloat() - 0.5F) * 2.2F))
						.add(new Vector3f(s2).mul((rng.nextFloat() - 0.5F) * 2.2F)).normalize().mul(len * (0.12F + rng.nextFloat() * 0.2F));
				bolt(next, new Vector3f(next).add(bd), seed * 31 + i, jitter, core * 0.6F, alpha * 0.8F, 3, false, glowRgb, coreRgb);
			}
			prev = next;
		}
	}

	private static void segment(Vector3f p0, Vector3f p1, float core, float alpha, int glowRgb, int coreRgb) {
		BATCH.streak(p0, p1, core * 3.2F, core * 3.2F, GuraMesh.argb(alpha * 0.45F, glowRgb), GuraMesh.argb(alpha * 0.45F, glowRgb), OpeBatch.BOLT);
		BATCH.streak(p0, p1, core, core, GuraMesh.argb(alpha, coreRgb), GuraMesh.argb(alpha, coreRgb), OpeBatch.BOLT);
	}

	// ================================================================== effets

	abstract static class Fx {
		double born;
		int life;

		Fx(int life) {
			this.life = life;
		}

		void tick(ClientLevel level, float age) {}

		abstract void render(Ctx c, float age);
	}

	/** ROOM : la petite sphère bleue se forme dans la main avant de s'étendre. */
	static final class RoomOpen extends Fx {
		final int owner;
		final Vec3 at;

		RoomOpen(int owner, Vec3 at) {
			super(14);
			this.owner = owner;
			this.at = at;
		}

		@Override
		void render(Ctx c, float age) {
			Minecraft mc = Minecraft.getInstance();
			Entity e = mc.level == null ? null : mc.level.getEntity(owner);
			// l'anneau tourbillon (chargeRing) fait l'essentiel : ici, juste un éclat bleu pâle sous la paume quand il naît
			// (en 1re personne, la main est dessinée à part, avec son anneau : OpeHand)
			if (e == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson()) {
				return;
			}
			Vector3f h = c.rel(e instanceof Player pl ? palm(pl, c.partial) : at);
			float a = 1.0F - Mth.clamp(age / 8.0F, 0.0F, 1.0F);
			BATCH.billboard(h, 0.3F, 0, OpeBatch.DISC, GuraMesh.argb(0.45F * a, ROOM_RGB));
		}
	}

	/** Shambles : cube de découpe lumineux (arêtes claires, faces à peine teintées) qui se resserre et s'efface. */
	static final class Shambles extends Fx {
		final Vec3 at;
		final float w, h;

		Shambles(Vec3 at, float w, float h) {
			super(12);
			this.at = at;
			this.w = Math.max(0.8F, w);
			this.h = Math.max(0.8F, h);
		}

		@Override
		void tick(ClientLevel level, float age) {
			if (age < 1.0F) {
				RandomSource rng = level.getRandom();
				for (int i = 0; i < 10; i++) {
					level.addParticle(BLUE, at.x + (rng.nextDouble() - 0.5) * w * 1.3, at.y + (rng.nextDouble() - 0.5) * h * 1.2,
							at.z + (rng.nextDouble() - 0.5) * w * 1.3, 0, 0, 0);
				}
			}
		}

		@Override
		void render(Ctx c, float age) {
			float u = age / life;
			float s = 1.25F - 0.25F * (float) ease(Math.min(1.0F, age / 4.0F));
			float a = 1.0F - u * u;
			float hw = w * 0.6F * s, hh = h * 0.55F * s;
			Vector3f m = c.rel(at);
			Vector3f[] k = new Vector3f[8];
			for (int i = 0; i < 8; i++) {
				k[i] = new Vector3f(m).add((i & 1) == 0 ? -hw : hw, (i & 2) == 0 ? -hh : hh, (i & 4) == 0 ? -hw : hw);
			}
			int[][] faces = {{0, 1, 3, 2}, {4, 6, 7, 5}, {0, 4, 5, 1}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 5, 7, 3}};
			int fc = GuraMesh.argb(0.35F * a, ROOM_RGB);
			for (int[] f : faces) {
				BATCH.quad(k[f[0]], k[f[1]], k[f[2]], k[f[3]], OpeBatch.FRAME, fc, fc, fc, fc);
			}
			int[][] edges = {{0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3}, {4, 6}, {5, 7}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};
			int ec = GuraMesh.argb(0.95F * a, 0xEAF8FF);
			for (int[] e : edges) {
				BATCH.streak(k[e[0]], k[e[1]], 0.045F, 0.045F, ec, ec, OpeBatch.BOLT);
			}
			if (age < 5.0F) {
				float f = 1.0F - age / 5.0F;
				BATCH.billboard(m, Math.max(hw, hh) * 1.6F, 0, OpeBatch.DISC, GuraMesh.argb(0.5F * f, ROOM_RGB));
				for (int i = 0; i < 8; i += 3) {
					BATCH.billboard(k[i], 0.35F * f + 0.1F, age * 0.3F, OpeBatch.SPARK, GuraMesh.argb(0.9F * f, 0xFFFFFF));
				}
			}
		}
	}

	/** Anneau bleu qui s'élargit au sol (Takt : un objet décolle). */
	static final class Ring extends Fx {
		final Vec3 at;
		final float size;
		final int rgb;

		Ring(Vec3 at, float size, int life, int rgb) {
			super(life);
			this.at = at;
			this.size = Math.max(0.8F, size);
			this.rgb = rgb;
		}

		@Override
		void tick(ClientLevel level, float age) {
			if (age < 1.0F) {
				RandomSource rng = level.getRandom();
				for (int i = 0; i < 6; i++) {
					level.addParticle(ParticleTypes.POOF, at.x + (rng.nextDouble() - 0.5) * size, at.y + 0.1, at.z + (rng.nextDouble() - 0.5) * size,
							(rng.nextDouble() - 0.5) * 0.08, 0.05, (rng.nextDouble() - 0.5) * 0.08);
				}
			}
		}

		@Override
		void render(Ctx c, float age) {
			float u = age / life;
			Vector3f m = c.rel(at.add(0, 0.05, 0));
			BATCH.flat(m, new Vector3f(1, 0, 0), new Vector3f(0, 0, 1), size * (0.6F + 1.6F * (float) ease(u)), 0, OpeBatch.RING,
					GuraMesh.argb(0.85F * (1.0F - u), rgb));
		}
	}

	/** Takt : traits d'air dans la direction du lancer. */
	static final class Throw extends Fx {
		final Vec3 at, dir;

		Throw(Vec3 at, Vec3 dir) {
			super(8);
			this.at = at;
			this.dir = dir.lengthSqr() < 1.0E-6 ? new Vec3(0, 0, 1) : dir.normalize();
		}

		@Override
		void render(Ctx c, float age) {
			float u = age / life;
			RandomSource rng = RandomSource.create(Double.doubleToLongBits(born) ^ 0x7A11L);
			for (int i = 0; i < 7; i++) {
				Vec3 o = new Vec3(rng.nextDouble() - 0.5, rng.nextDouble() - 0.5, rng.nextDouble() - 0.5).scale(1.6);
				Vec3 p0 = at.add(o).add(dir.scale(age * 1.6));
				Vec3 p1 = p0.add(dir.scale(2.0 + rng.nextDouble() * 1.5));
				BATCH.streak(c.rel(p0), c.rel(p1), 0.02F, 0.06F, GuraMesh.argb(0.0F, ROOM_RGB), GuraMesh.argb(0.7F * (1.0F - u), 0xE6F8FF), OpeBatch.BOLT);
			}
		}
	}

	/** Cratère (Takt) : onde de choc à plat sur le sol, éclat au centre, nuage de terre et fumée qui roule vers l'extérieur. */
	static final class Crater extends Fx {
		final Vec3 at, n, a, b;
		final float r;

		Crater(Vec3 at, Vec3 into, float r) {
			super(24);
			this.n = into.lengthSqr() < 1.0E-6 ? new Vec3(0, -1, 0) : into.normalize();
			this.at = at.subtract(n.scale(0.08));
			this.r = Math.max(1.0F, r);
			Vec3 t = Math.abs(n.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
			this.a = t.subtract(n.scale(t.dot(n))).normalize();
			this.b = n.cross(a);
		}

		@Override
		void tick(ClientLevel level, float age) {
			RandomSource rng = level.getRandom();
			if (age < 1.0F) {
				if (r >= 2.8F) {
					level.addParticle(ParticleTypes.EXPLOSION, at.x, at.y, at.z, 0, 0, 0);
				}
				int count = 14 + (int) (r * 7);
				for (int i = 0; i < count; i++) {
					double ang = rng.nextDouble() * Math.PI * 2.0;
					Vec3 side = a.scale(Math.cos(ang)).add(b.scale(Math.sin(ang)));
					Vec3 p = at.add(side.scale(r * (0.3 + rng.nextDouble() * 0.5)));
					Vec3 vel = side.scale(0.18 + rng.nextDouble() * 0.25 + r * 0.02).add(n.scale(-(0.04 + rng.nextDouble() * 0.12)));
					level.addParticle(i % 3 == 0 ? ParticleTypes.CLOUD : ParticleTypes.POOF, p.x, p.y, p.z, vel.x, vel.y, vel.z);
				}
			} else if (age < 8.0F && rng.nextInt(2) == 0) {
				// fumée qui retombe sur le bord
				double ang = rng.nextDouble() * Math.PI * 2.0;
				Vec3 side = a.scale(Math.cos(ang)).add(b.scale(Math.sin(ang)));
				Vec3 p = at.add(side.scale(r * (0.9 + rng.nextDouble() * 0.4)));
				level.addParticle(ParticleTypes.POOF, p.x, p.y, p.z, side.x * 0.05, 0.02, side.z * 0.05);
			}
		}

		@Override
		void render(Ctx c, float age) {
			float u = age / life;
			Vector3f m = c.rel(at);
			Vector3f fa = new Vector3f((float) a.x, (float) a.y, (float) a.z);
			Vector3f fb = new Vector3f((float) b.x, (float) b.y, (float) b.z);
			// onde de choc : un large anneau rapide, un second plus pâle qui le suit
			float w1 = Math.min(1.0F, age / 10.0F);
			BATCH.flat(m, fa, fb, r * (0.4F + 1.9F * (float) ease(w1)), 0, OpeBatch.RING, GuraMesh.argb(0.85F * (1.0F - w1), 0xF2FBFF));
			float w2 = Math.min(1.0F, age / 16.0F);
			BATCH.flat(m, fa, fb, r * (0.3F + 1.4F * (float) ease(w2)), 0.6F, OpeBatch.RING, GuraMesh.argb(0.6F * (1.0F - w2), ROOM_RGB));
			// éclat du choc
			if (age < 5.0F) {
				float f = 1.0F - age / 5.0F;
				BATCH.billboard(m, r * (0.7F + 0.5F * f), age * 0.3F, OpeBatch.SPARK, GuraMesh.argb(0.95F * f, 0xFFFFFF));
				BATCH.flat(m, fa, fb, r * 0.9F, 0, OpeBatch.DISC, GuraMesh.argb(0.7F * f, 0xE6F8FF));
			}
			// nuage de terre
			Vector3f up = c.rel(at.subtract(n.scale(r * 0.25 * (0.5 + u))));
			BATCH.billboard(up, r * (0.9F + 0.9F * u), age * 0.05F, OpeBatch.DUST, GuraMesh.argb(0.5F * (1.0F - u), 0xA99A84));
		}
	}

	/** Impact (Takt) : anneau, éclat et poussière. */
	static final class Hit extends Fx {
		final Vec3 at;
		final float size;

		Hit(Vec3 at, float size) {
			super(10);
			this.at = at;
			this.size = Math.max(0.8F, size);
		}

		@Override
		void tick(ClientLevel level, float age) {
			if (age < 1.0F) {
				RandomSource rng = level.getRandom();
				for (int i = 0; i < 8; i++) {
					level.addParticle(ParticleTypes.POOF, at.x, at.y, at.z, (rng.nextDouble() - 0.5) * 0.3, rng.nextDouble() * 0.2, (rng.nextDouble() - 0.5) * 0.3);
				}
				level.addParticle(ParticleTypes.CRIT, at.x, at.y, at.z, 0, 0.1, 0);
			}
		}

		@Override
		void render(Ctx c, float age) {
			float u = age / life;
			Vector3f m = c.rel(at);
			BATCH.billboard(m, size * (0.6F + 1.4F * (float) ease(u)), 0, OpeBatch.RING, GuraMesh.argb(0.8F * (1.0F - u), 0xE6F8FF));
			if (age < 4.0F) {
				BATCH.billboard(m, size * 0.9F, age * 0.4F, OpeBatch.SPARK, GuraMesh.argb(0.9F * (1.0F - age / 4.0F), 0xFFFFFF));
			}
			BATCH.billboard(m, size * (0.8F + u), age * 0.1F, OpeBatch.DUST, GuraMesh.argb(0.35F * (1.0F - u), 0xC8D4DA));
		}
	}

	/** Counter Shock : éclairs ramifiés des paumes à la cible, et tout autour d'elle ; SHOCK_CHAIN : un arc d'une cible à l'autre. */
	static final class Shock extends Fx {
		final int owner, target;
		final Vec3 from, to;
		final float size;
		final boolean main;

		Shock(int owner, int target, Vec3 from, Vec3 to, float size, boolean main) {
			super(main ? 11 : 8);
			this.owner = owner;
			this.target = target;
			this.from = from;
			this.to = to;
			this.size = Math.max(0.8F, size);
			this.main = main;
		}

		private Vec3 targetPos(float partial) {
			Minecraft mc = Minecraft.getInstance();
			Entity e = mc.level == null ? null : mc.level.getEntity(target);
			return e == null ? to : e.getPosition(partial).add(0, e.getBbHeight() * 0.5, 0);
		}

		@Override
		void tick(ClientLevel level, float age) {
			Vec3 t = targetPos(1.0F);
			RandomSource rng = level.getRandom();
			if (age < 6.0F) {
				for (int i = 0; i < (main ? 6 : 2); i++) {
					level.addParticle(ParticleTypes.ELECTRIC_SPARK, t.x + (rng.nextDouble() - 0.5) * size, t.y + (rng.nextDouble() - 0.5) * size,
							t.z + (rng.nextDouble() - 0.5) * size, (rng.nextDouble() - 0.5) * 0.6, (rng.nextDouble() - 0.5) * 0.6, (rng.nextDouble() - 0.5) * 0.6);
				}
			}
		}

		@Override
		void render(Ctx c, float age) {
			float u = age / life;
			float a = age < 2.0F ? 1.0F : 1.0F - (age - 2.0F) / (life - 2.0F);
			if (((int) age) % 3 == 2 && age > 3.0F) {
				a *= 0.45F;   // scintillement
			}
			Minecraft mc = Minecraft.getInstance();
			Entity e = owner < 0 || mc.level == null ? null : mc.level.getEntity(owner);
			Vec3 src = e != null ? hand(e, c.partial) : from;
			Vec3 dst = targetPos(c.partial);
			long seed = (long) (born * 977) + (long) (age / 2.0F) * 131 + target;
			Vector3f a0 = c.rel(src), b0 = c.rel(dst);
			int count = main ? 3 : 1;
			for (int i = 0; i < count; i++) {
				bolt(a0, b0, seed + i * 7919L, 1.0F, main ? 0.04F : 0.03F, a, 9, true);
			}
			if (main) {
				// éclairs qui jaillissent tout autour de la cible (image officielle du Counter Shock)
				RandomSource rng = RandomSource.create(seed ^ 0x5EED);
				for (int i = 0; i < 7; i++) {
					Vector3f d = new Vector3f(rng.nextFloat() - 0.5F, rng.nextFloat() - 0.3F, rng.nextFloat() - 0.5F).normalize()
							.mul(size * (0.9F + rng.nextFloat() * 1.6F) * (0.6F + 0.4F * (float) ease(Math.min(1.0F, age / 3.0F))));
					bolt(b0, new Vector3f(b0).add(d), seed * 3 + i, 1.2F, 0.03F, a * 0.9F, 6, true);
				}
				if (age < 4.0F) {
					float f = 1.0F - age / 4.0F;
					BATCH.billboard(b0, size * 1.3F * (0.7F + 0.3F * f), 0, OpeBatch.DISC, GuraMesh.argb(0.7F * f, 0xCFE6FF));
					BATCH.billboard(a0, 0.45F * f + 0.15F, 0, OpeBatch.DISC, GuraMesh.argb(0.8F * f, 0xCFE6FF));
					BATCH.billboard(b0, size * 1.6F, age * 0.5F, OpeBatch.SPARK, GuraMesh.argb(0.8F * f, 0xFFFFFF));
				}
			} else if (age < 3.0F) {
				BATCH.billboard(b0, size * 0.7F, 0, OpeBatch.DISC, GuraMesh.argb(0.5F * (1.0F - age / 3.0F), 0xCFE6FF));
			}
			if (u > 1.0F) {
				return;
			}
		}
	}

	/**
	 * Découpe : la lame balaie la surface coupée, de la main du lanceur jusqu'au bout de la coupe : le bord s'allume le long
	 * du tracé (en 2 ticks), un voile bleu clair couvre la surface, puis tout s'efface ; étincelles le long du bord.
	 */
	static final class Slice extends Fx {
		final int owner;
		final Vec3 from;
		final List<Vec3> ends;

		Slice(int owner, Vec3 from, List<Vec3> ends) {
			super(16);
			this.owner = owner;
			this.from = from;
			this.ends = ends;
		}

		@Override
		void tick(ClientLevel level, float age) {
			if (age < 1.0F) {
				RandomSource rng = level.getRandom();
				for (int i = 0; i < ends.size(); i += 3) {
					Vec3 e = ends.get(i);
					level.addParticle(i % 2 == 0 ? ParticleTypes.END_ROD : BLUE, e.x, e.y, e.z,
							(rng.nextDouble() - 0.5) * 0.08, (rng.nextDouble() - 0.3) * 0.08, (rng.nextDouble() - 0.5) * 0.08);
				}
			}
		}

		@Override
		void render(Ctx c, float age) {
			Minecraft mc = Minecraft.getInstance();
			Entity e = mc.level == null ? null : mc.level.getEntity(owner);
			Vec3 h = e != null && age < 4.0F ? hand(e, c.partial) : from;
			int shown = Math.max(2, (int) Math.ceil(ends.size() * ease(Mth.clamp(age / 2.0F, 0.0F, 1.0F))));
			float a = age < 3.0F ? 1.0F : 1.0F - (age - 3.0F) / (life - 3.0F);
			float flash = age < 2.0F ? 1.0F : Math.max(0.0F, 1.0F - (age - 2.0F) / 4.0F);
			boolean fp = e == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson();
			List<Vec3> pts = ends;
			if (fp) {
				pts = near(c, ends, NEAR);   // comme l'aperçu : le trait reste devant tout
				shown = Math.min(shown, pts.size());
			} else {
				fan(c, h, ends, (0.1F + 0.25F * flash) * a, shown);
			}
			if (shown < 2) {
				return;
			}
			polyline(c, pts, (0.35F + 0.4F * flash) * a, a, shown);
			if (age < 3.0F) {
				float f = 1.0F - age / 3.0F;
				Vector3f tip = c.rel(pts.get(shown - 1));
				BATCH.billboard(tip, (0.04F + tip.length() * 0.035F) * (0.8F + f), (float) age, OpeBatch.SPARK, GuraMesh.argb(0.9F * f, 0xFFFFFF));
			}
		}
	}

	/** Découpe : la coupe traverse la cible : une entaille claire en travers (inclinée au hasard), un éclat, des étincelles. */
	static final class Cut extends Fx {
		final int target;
		final Vec3 at, look;
		final float height, width;
		final long seed;

		Cut(int target, Vec3 at, Vec3 look, float height, float width, long seed) {
			super(10);
			this.target = target;
			this.at = at;
			this.look = look.lengthSqr() < 1.0E-6 ? new Vec3(0, 0, 1) : look.normalize();
			this.height = Math.max(0.5F, height);
			this.width = Math.max(0.5F, width);
			this.seed = seed;
		}

		@Override
		void tick(ClientLevel level, float age) {
			if (age < 1.0F) {
				RandomSource rng = level.getRandom();
				for (int i = 0; i < 8; i++) {
					level.addParticle(i % 2 == 0 ? BLUE : ParticleTypes.END_ROD, at.x + (rng.nextDouble() - 0.5) * width,
							at.y + (rng.nextDouble() - 0.5) * height * 0.6, at.z + (rng.nextDouble() - 0.5) * width,
							(rng.nextDouble() - 0.5) * 0.12, (rng.nextDouble() - 0.2) * 0.1, (rng.nextDouble() - 0.5) * 0.12);
				}
			}
		}

		@Override
		void render(Ctx c, float age) {
			float a = age < 2.0F ? 1.0F : 1.0F - (age - 2.0F) / (life - 2.0F);
			// entaille perpendiculaire au regard, inclinée au hasard autour de lui
			Vec3 side = look.cross(new Vec3(0, 1, 0));
			side = side.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : side.normalize();
			Vec3 up = side.cross(look).normalize();
			RandomSource rng = RandomSource.create(seed);
			double ang = (rng.nextDouble() - 0.5) * 2.4;
			Vec3 axis = side.scale(Math.cos(ang)).add(up.scale(Math.sin(ang)));
			double half = (Math.max(width, height * 0.6) * 0.75 + 0.3) * (0.6 + 0.4 * ease(Mth.clamp(age / 2.0F, 0.0F, 1.0F)));
			Vector3f p0 = c.rel(at.subtract(axis.scale(half))), p1 = c.rel(at.add(axis.scale(half)));
			BATCH.streak(p0, p1, 0.07F, 0.07F, GuraMesh.argb(0.45F * a, ROOM_RGB), GuraMesh.argb(0.45F * a, ROOM_RGB), OpeBatch.BOLT);
			BATCH.streak(p0, p1, 0.02F, 0.02F, GuraMesh.argb(a, 0xFFFFFF), GuraMesh.argb(a, 0xFFFFFF), OpeBatch.BOLT);
			if (age < 3.0F) {
				float f = 1.0F - age / 3.0F;
				Vector3f m = c.rel(at);
				BATCH.billboard(m, height * 0.5F * (0.6F + 0.4F * f), 0, OpeBatch.DISC, GuraMesh.argb(0.5F * f, 0xCFEFFF));
				BATCH.billboard(m, height * 0.7F, (float) ang, OpeBatch.SPARK, GuraMesh.argb(0.8F * f, 0xFFFFFF));
			}
		}
	}
}
