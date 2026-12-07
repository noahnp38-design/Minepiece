package minepiece.noah.client.magu;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import minepiece.noah.ability.LogiaBody;
import minepiece.noah.ability.magu.MaguFxPayload;
import minepiece.noah.ability.magu.MaguLogia;
import minepiece.noah.ability.magu.MaguState;
import minepiece.noah.client.WadoShake;
import minepiece.noah.client.gura.GuraMesh;
import minepiece.noah.client.logia.LogiaBodyLayer;
import minepiece.noah.client.mera.FlameMesh;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Magu Magu no Mi, côté client : tout ce qui vole et explose. Le serveur décide (positions, collisions, dégâts) ; ici on
 * interpole entre ses positions et on dessine :
 *  - le poing géant du Dai Funka (vibration, gouttes qui tombent, fumée, traits de vitesse ; à l'impact il se fissure et
 *    éclate en fragments au lieu de disparaître) ;
 *  - la tête de chien de l'Inugami Guren (mâchoire ouverte en vol, yeux allumés, oscillations, traînée ; la mâchoire se
 *    referme sur la cible réelle, puis la tête se désintègre) ;
 *  - les poings / météores du Ryusei Kazan (montée, grande voûte de nuages volcaniques, pluie de lave fine sur toute la
 *    zone, chute, zones de danger, impacts) ; la lave tombée reste en feu (flammes visuelles) ~20 s puis refroidit ;
 *  - le Meigo : pieu de lave qui transperce la cible et ressort derrière, gerbe de magma par le trou de sortie ;
 *  - les explosions (éclair, onde de choc orange, roches, colonne de fumée, éclaboussures, brûlures) ;
 *  - les flaques de magma temporaires (bouillonnement puis refroidissement : bords d'abord, cœur en dernier).
 */
public final class MaguFx {
	private static final ConcurrentLinkedQueue<MaguFxPayload> INBOX = new ConcurrentLinkedQueue<>();

	static final class Shot {
		int id, obj, owner;
		long seed;
		float scale;
		Vec3 pos, prev, net, vel = Vec3.ZERO, face = new Vec3(0, 0, -1);
		boolean hasNet;
		int age, born;
		/** Inugami : âge de la morsure (-1 = en vol) et durée annoncée. */
		float bite = -1;
		int biteLen = 3;
	}

	/** Ce qui reste d'un projectile après sa fin : se fissure, éclate, refroidit (jamais de disparition sèche). */
	static final class Wreck {
		int obj;
		Vec3 pos, dir;
		float scale, radius;
		int age, life;
		boolean hit;
		long seed;
		boolean shattered;
		/** Vitesse de chute (le sol sous le météore a été creusé : il glisse au fond du cratère). */
		double drop;
	}

	static final class Puddle {
		Vec3 pos;
		float r, rot;
		int life, age, seed;
		/** Lave en feu (pluie du Ryusei Kazan) : flammes visuelles dessus, longue durée. */
		boolean fire;
	}

	static final class Sky {
		Vec3 center;
		float radius, apex;
		int life, age;
		/** Durée de la pluie de lave fine qui tombe des nuages. */
		int rain;
	}

	/** Meigo : le bras de magma traverse la cible et ressort derrière elle (pointe de lave qui jaillit puis s'effondre). */
	static final class Pierce {
		Vec3 from, dir;
		float len;
		boolean hit;
		int age, seed;
		static final int LIFE = 22;
	}

	private static final Map<Integer, Shot> SHOTS = new HashMap<>();
	private static final List<Wreck> WRECKS = new ArrayList<>();
	private static final List<Puddle> PUDDLES = new ArrayList<>();
	private static final List<Sky> SKIES = new ArrayList<>();
	private static final List<Pierce> PIERCES = new ArrayList<>();
	/** Lanceur -> instant (ticks client) du dernier poing / chien parti : le modèle accroché à la main disparaît. */
	private static final Map<Integer, Integer> LAUNCHED = new HashMap<>();
	/** Points d'attache relevés au rendu 3e personne : id joueur -> {main droite, main gauche}, et l'instant du relevé. */
	private static final Map<Integer, Vec3[]> ANCHORS = new HashMap<>();
	private static final Map<Integer, Integer> ANCHOR_TICK = new HashMap<>();
	private static final RandomSource RND = MagmaParticles.rnd();
	private static int ticks;

	private MaguFx() {}

	public static void receive(MaguFxPayload p) {
		INBOX.add(p);
	}

	public static void clear() {
		INBOX.clear();
		SHOTS.clear();
		WRECKS.clear();
		PUDDLES.clear();
		SKIES.clear();
		PIERCES.clear();
		LAUNCHED.clear();
		ANCHORS.clear();
		ANCHOR_TICK.clear();
		LAVA.clear();
		MagmaParticles.clear();
		MaguVfx.clear();
	}

	/** Le modèle accroché à la main du joueur id (poing / chien) est-il déjà parti ? */
	static boolean launched(int owner, int obj) {
		Integer t = LAUNCHED.get(owner * 4 + obj);
		return t != null && ticks - t < 12;
	}

	// ------------------------------------------------------------------ passif Logia : lave qui coule puis refroidit

	/** Ticks de refroidissement de la lave après la fermeture d'une ouverture. */
	static final int COOL = 70;
	/** Ouvertures de magma de chaque joueur, gardées après leur fermeture (le serveur les oublie dès le coup suivant). */
	private static final Map<Integer, List<Long>> LAVA = new HashMap<>();

	/**
	 * Ouvertures de magma du joueur id, ouvertes ou en train de refroidir : par entrée [partie, x, y, rayon maximal, âge,
	 * sens, ouverture], même découpe que LogiaBodyLayer.OPEN (stride 7). list : la liste synchronisée (LogiaBody).
	 */
	public static float[] lava(int id, List<Long> list, long gameTime, float partial) {
		List<Long> mine = LAVA.get(id);
		if (list != null) {
			for (long h : list) {
				if (LogiaBody.element(h) != MaguLogia.ELEMENT || (mine != null && mine.contains(h))) continue;
				if (mine == null) LAVA.put(id, mine = new ArrayList<>());
				// une rafale au même endroit est la même ouverture : on garde la plus récente
				mine.removeIf(o -> LogiaBody.part(o) == LogiaBody.part(h) && LogiaBody.x(o) == LogiaBody.x(h) && LogiaBody.y(o) == LogiaBody.y(h)
						&& LogiaBody.time(o) <= LogiaBody.time(h));
				mine.add(h);
				while (mine.size() > 8) mine.remove(0);
			}
		}
		if (mine == null) {
			return null;
		}
		long now = LogiaBody.time(gameTime);
		float[] out = new float[mine.size() * 7];
		int n = 0;
		for (Iterator<Long> it = mine.iterator(); it.hasNext();) {
			long h = it.next();
			float age = (float) (now - LogiaBody.time(h)) + partial;
			if (age >= LogiaBody.TICKS + COOL || age < -40) {
				it.remove();
				continue;
			}
			if (age < 0) continue;
			out[n++] = LogiaBody.part(h);
			out[n++] = LogiaBody.x(h);
			out[n++] = LogiaBody.y(h);
			out[n++] = LogiaBody.r(h);
			out[n++] = age;
			out[n++] = LogiaBody.back(h) ? 1 : 0;
			out[n++] = LogiaBodyLayer.openness(age);
		}
		if (mine.isEmpty()) LAVA.remove(id);
		return n == 0 ? null : Arrays.copyOf(out, n);
	}

	/**
	 * Gouttes, fumée et braises qui s'échappent des ouvertures de magma (position approchée sur le corps : même repère que
	 * LogiaBody.open), côté sortie du coup ; de moins en moins à mesure que la lave refroidit.
	 */
	private static void lavaTick(ClientLevel level) {
		long now = LogiaBody.time(level.getGameTime());
		for (Iterator<Map.Entry<Integer, List<Long>>> it = LAVA.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Integer, List<Long>> e = it.next();
			e.getValue().removeIf(h -> now - LogiaBody.time(h) >= LogiaBody.TICKS + COOL || now < LogiaBody.time(h) - 40);
			if (e.getValue().isEmpty()) {
				it.remove();
				continue;
			}
			if (!(level.getEntity(e.getKey()) instanceof Player p) || p.isInvisible()) continue;
			float k = MagmaParticles.lod(p.getX(), p.getY(), p.getZ());
			for (long h : e.getValue()) {
				long age = now - LogiaBody.time(h);
				if (age < 0) continue;
				float hot = age < LogiaBody.TICKS ? 1.0F : 1.0F - (age - LogiaBody.TICKS) / (float) COOL;
				Vec3 at = holeWorld(p, LogiaBody.part(h), LogiaBody.x(h), LogiaBody.y(h), LogiaBody.back(h));
				if (RND.nextFloat() < (age < LogiaBody.TICKS ? 0.55F : 0.25F * hot) * k) {
					Vec3 o = at.add(rand(0.06));
					MagmaParticles.droplet(o.x, o.y - 0.05, o.z, (RND.nextFloat() - 0.5F) * 0.03, -0.01, (RND.nextFloat() - 0.5F) * 0.03,
							0.05F + RND.nextFloat() * 0.06F);
				}
				if (age < LogiaBody.TICKS && RND.nextFloat() < 0.3F * k) {
					MagmaParticles.ember(at.x, at.y, at.z, (RND.nextFloat() - 0.5F) * 0.08F, 0.05F + RND.nextFloat() * 0.07F,
							(RND.nextFloat() - 0.5F) * 0.08F);
				}
				if (RND.nextFloat() < (age < LogiaBody.TICKS ? 0.07F : 0.04F * hot) * k) {
					MagmaParticles.smoke(at.x, at.y + 0.1, at.z, 0, 0.03, 0, 0.1F + RND.nextFloat() * 0.08F, 16 + RND.nextInt(8));
				}
			}
		}
	}

	/** Point du corps (monde) d'une ouverture, côté où la lave jaillit. */
	private static Vec3 holeWorld(Player p, int part, float x, float y, boolean back) {
		double s = Math.max(0.1, p.getScale());
		double yaw = Math.toRadians(p.yBodyRot);
		Vec3 fwd = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
		Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
		// centre de la partie (pixels) : bx de la droite du joueur (-) vers sa gauche (+), by depuis les pieds
		float bx = switch (part) {
			case LogiaBody.PART_RIGHT_ARM -> -6;
			case LogiaBody.PART_LEFT_ARM -> 6;
			case LogiaBody.PART_RIGHT_LEG -> -2;
			case LogiaBody.PART_LEFT_LEG -> 2;
			default -> 0;
		};
		float by = part == LogiaBody.PART_HEAD ? 28 : part >= LogiaBody.PART_RIGHT_LEG ? 6 : 18;
		bx += x;
		by -= y;
		double depth = (part == LogiaBody.PART_HEAD ? 4.3 : 2.3) / 16.0 * (back ? -1 : 1);
		return p.position().add(right.scale(-bx / 16.0 * s)).add(0, by / 16.0 * s, 0).add(fwd.scale(depth * s));
	}

	/** Relevé (rendu 3e personne) de la position monde d'une main du joueur id. */
	static void anchor(int id, boolean right, Vec3 at) {
		Vec3[] a = ANCHORS.computeIfAbsent(id, k -> new Vec3[2]);
		a[right ? 0 : 1] = at;
		ANCHOR_TICK.put(id, ticks);
	}

	// ------------------------------------------------------------------ réception

	private static void flush(ClientLevel level) {
		MaguFxPayload p;
		while ((p = INBOX.poll()) != null) {
			handle(level, p);
		}
	}

	private static void handle(ClientLevel level, MaguFxPayload p) {
		Vec3 at = new Vec3(p.x(), p.y(), p.z());
		Vec3 v = new Vec3(p.vx(), p.vy(), p.vz());
		switch (p.kind()) {
			case MaguFxPayload.SHOT_SPAWN -> {
				Shot s = new Shot();
				s.id = p.id();
				s.obj = (int) p.b();
				s.owner = p.owner();
				s.seed = p.ticks();
				s.scale = p.a();
				s.pos = s.prev = at;
				s.vel = v;
				s.born = ticks;
				if (v.lengthSqr() > 1.0E-6) {
					s.face = v.normalize();
				}
				SHOTS.put(s.id, s);
				LAUNCHED.put(s.owner * 4 + s.obj, ticks);
				launchFx(level, s, at, v);
			}
			case MaguFxPayload.SHOT_MOVE -> {
				Shot s = SHOTS.get(p.id());
				if (s != null) {
					s.net = at;
					s.hasNet = true;
					s.vel = v;
					s.scale = p.a();
					if (v.lengthSqr() > 1.0E-6 && s.bite < 0) {
						s.face = v.normalize();
					}
				}
			}
			case MaguFxPayload.HOUND_BITE -> {
				Shot s = SHOTS.get(p.id());
				if (s != null) {
					s.bite = 0;
					s.biteLen = Math.max(1, p.ticks());
					s.net = at;
					s.hasNet = true;
					s.vel = Vec3.ZERO;
					if (v.lengthSqr() > 1.0E-6) {
						s.face = v.normalize();
					}
				}
				// claquement : éclair, gerbe de gouttes, braises
				MagmaParticles.flash(at.x, at.y, at.z, 1.6F, 4);
				MagmaParticles.burst(at.x, at.y, at.z, 0.8F, (float) -v.x, (float) -v.y + 0.4F, (float) -v.z, false);
				shake(at, 10, 4, 2);
			}
			case MaguFxPayload.SHOT_END -> {
				Shot s = SHOTS.remove(p.id());
				MaguVfx.trailEnd(p.id());
				end(level, s, (int) p.b(), at, v, p.a(), p.ticks() == 1);
			}
			case MaguFxPayload.INDICATOR -> MagmaParticles.indicator(at.x, at.y + 0.03, at.z, p.a(), p.ticks());
			case MaguFxPayload.PUDDLE -> {
				Puddle pd = new Puddle();
				pd.pos = at;
				pd.r = p.a();
				pd.life = Math.max(20, p.ticks());
				pd.seed = p.owner();
				pd.rot = (pd.seed % 360) * Mth.DEG_TO_RAD;
				pd.fire = p.b() > 0.5F;
				PUDDLES.add(pd);
				while (PUDDLES.size() > 160) {
					PUDDLES.remove(0);
				}
				if (pd.fire) {
					// la lave qui tombe s'embrase : bouffée de flammes et braises
					MagmaParticles.flash(at.x, at.y + 0.4, at.z, 1.4F * pd.r, 4);
					for (int i = 0; i < 8; i++) {
						MagmaParticles.ember(at.x + (RND.nextFloat() - 0.5F) * pd.r, at.y + 0.2, at.z + (RND.nextFloat() - 0.5F) * pd.r,
								(RND.nextFloat() - 0.5F) * 0.12F, 0.15F + RND.nextFloat() * 0.15F, (RND.nextFloat() - 0.5F) * 0.12F);
					}
				}
			}
			case MaguFxPayload.MEIGO_HIT -> meigoHit(level, at, v, p.a(), p.b() > 0.5F);
			case MaguFxPayload.SKY_SMOKE -> {
				Sky sk = new Sky();
				sk.center = at;
				sk.radius = p.a();
				sk.apex = p.b();
				sk.life = Math.max(40, p.ticks());
				sk.rain = (int) Math.max(0, v.x);
				SKIES.add(sk);
				// météores visuels en plus des projectiles du serveur (12 à 18) : pluie dense, décalée, sur toute la zone
				MaguVfx.shower(level, at, sk.radius, sk.apex, 6, 44, Math.max(40, sk.rain - 70));
			}
			case MaguFxPayload.LOGIA_SPLASH -> {
				// le corps traversé redevient magma un instant : projections de gouttes des deux côtés
				float k = p.a();
				int n = MagmaParticles.lod((int) (10 * k) + 4, at.x, at.y, at.z);
				for (int i = 0; i < n; i++) {
					Vector3f d = MagmaParticles.hemi((float) v.x, (float) v.y + 0.3F, (float) v.z, 0.35F);
					float sp = 0.12F + RND.nextFloat() * 0.22F;
					MagmaParticles.droplet(at.x, at.y, at.z, d.x * sp, d.y * sp + 0.08F, d.z * sp, 0.1F + RND.nextFloat() * 0.08F);
				}
				for (int i = 0; i < 5; i++) {
					MagmaParticles.ember(at.x, at.y, at.z, (RND.nextFloat() - 0.5F) * 0.2F, 0.08F, (RND.nextFloat() - 0.5F) * 0.2F);
				}
				// un filet de fumée côté sortie, petit : il ne doit pas cacher le corps qui fond
				MagmaParticles.smoke(at.x + v.x * 0.25, at.y + 0.1, at.z + v.z * 0.25, v.x * 0.02, 0.035, v.z * 0.02, 0.22F, 22);
				MagmaParticles.flash(at.x, at.y, at.z, 0.7F, 3);
			}
			case MaguFxPayload.STEAM -> {
				int n = MagmaParticles.lod(2 + (int) (p.a() * 4), at.x, at.y, at.z);
				for (int i = 0; i < n; i++) {
					MagmaParticles.steam(at.x + (RND.nextFloat() - 0.5F) * p.a() * 1.2F, at.y + RND.nextFloat() * 0.6F,
							at.z + (RND.nextFloat() - 0.5F) * p.a() * 1.2F, 0.35F + p.a() * 0.3F);
				}
			}
			default -> {}
		}
	}

	private static void launchFx(ClientLevel level, Shot s, Vec3 at, Vec3 v) {
		Vec3 d = v.lengthSqr() > 1.0E-6 ? v.normalize() : new Vec3(0, 1, 0);
		if (s.obj == MaguFxPayload.OBJ_METEOR) {
			// poing lancé vers le ciel : éclair, anneau de pression horizontal, traits de vitesse vers le haut, fumée
			MagmaParticles.flash(at.x, at.y, at.z, 1.4F, 3);
			MagmaParticles.shockwave(at.x, at.y + 0.3, at.z, 2.2F, 6, 0, 1, 0, 0xFFF0D0);
			for (int i = 0; i < 6; i++) {
				MagmaParticles.ember(at.x, at.y, at.z, (RND.nextFloat() - 0.5F) * 0.2F, 0.2F + RND.nextFloat() * 0.2F, (RND.nextFloat() - 0.5F) * 0.2F);
				Vector3f side = randPerp(new Vec3(0, 1, 0)).mul(0.5F + RND.nextFloat() * 0.6F);
				MagmaParticles.streak(at.x + side.x, at.y + 1.0, at.z + side.z, 0, 2.0, 0, 3.0F + RND.nextFloat() * 2.0F, 0.05F, 4);
			}
			MagmaParticles.smoke(at.x, at.y, at.z, 0, 0.12, 0, 0.8F, 28);
			return;
		}
		// départ : éruption volcanique derrière le poing / la tête (jet, gerbe, panache, anneaux de compression)
		float big = s.obj == MaguFxPayload.OBJ_FIST ? 1.0F : 0.75F;
		MaguVfx.eruption(level, at, d, s.obj == MaguFxPayload.OBJ_FIST ? 1.3F : 0.9F);
		MagmaParticles.flash(at.x, at.y, at.z, 2.4F * big, 4);
		MagmaParticles.shockwave(at.x, at.y, at.z, 3.2F * big, 9, (float) d.x, (float) d.y, (float) d.z, MagmaParticles.ORANGE);
		int n = MagmaParticles.lod(18, at.x, at.y, at.z);
		for (int i = 0; i < n; i++) {
			Vector3f r = MagmaParticles.hemi((float) -d.x, (float) -d.y + 0.4F, (float) -d.z, 0.2F);
			float sp = 0.15F + RND.nextFloat() * 0.3F;
			MagmaParticles.droplet(at.x, at.y, at.z, r.x * sp, r.y * sp, r.z * sp, 0.1F + RND.nextFloat() * 0.12F);
		}
		for (int i = 0; i < 3; i++) {
			MagmaParticles.smoke(at.x - d.x * 0.5, at.y, at.z - d.z * 0.5, -d.x * 0.08 + (RND.nextFloat() - 0.5F) * 0.08F, 0.05,
					-d.z * 0.08 + (RND.nextFloat() - 0.5F) * 0.08F, 0.7F + RND.nextFloat() * 0.5F, 30 + RND.nextInt(20));
		}
		shake(at, 6, 3, 1);
	}

	/** Fin d'un projectile au point d'impact réel. */
	private static void end(ClientLevel level, Shot s, int obj, Vec3 at, Vec3 normal, float radius, boolean hit) {
		Wreck w = new Wreck();
		w.obj = obj;
		w.pos = at;
		w.dir = s != null ? s.face : normal.lengthSqr() > 1.0E-6 ? normal.normalize().scale(-1) : new Vec3(0, 0, -1);
		w.scale = s != null ? visualScale(s, 0) : 1.0F;
		w.radius = radius;
		w.hit = hit;
		w.seed = s != null ? s.seed : RND.nextLong();
		w.life = obj == MaguFxPayload.OBJ_METEOR ? 70 : obj == MaguFxPayload.OBJ_HOUND ? 10 : hit ? 16 : 26;
		WRECKS.add(w);
		Vec3 n = normal.lengthSqr() > 1.0E-6 ? normal.normalize() : new Vec3(0, 1, 0);
		if (obj == MaguFxPayload.OBJ_HOUND) {
			n = new Vec3(0, 1, 0);
		}
		if (!hit) {
			// bout de la portée : le magma s'effondre en fragments et fumée, sans explosion
			MagmaParticles.burst(at.x, at.y, at.z, 0.7F, 0, 0.6F, 0, false);
			MagmaParticles.smoke(at.x, at.y, at.z, 0, 0.05, 0, 0.9F, 34);
			return;
		}
		// impact en phases : éclair, dôme incandescent, projection et arcs de magma, colonne de fumée, ondes au sol, roches
		// (le modèle lui-même se fissure puis éclate : wreck / wreckTick)
		MaguVfx.impact(level, at, n, obj == MaguFxPayload.OBJ_FIST ? radius * 1.25F : radius,
				obj == MaguFxPayload.OBJ_FIST ? MaguVfx.FIST : obj == MaguFxPayload.OBJ_HOUND ? MaguVfx.HOUND : MaguVfx.METEOR);
		Vec3 g = ground(level, at, 3.0);
		boolean onGround = g != null && at.y - g.y < 2.2;
		// marques au sol : éclaboussures autour (sur les murs aussi si l'impact est vertical)
		if (onGround) {
			int splats = MagmaParticles.lod(6, at.x, at.y, at.z);
			for (int i = 0; i < splats; i++) {
				double a = RND.nextFloat() * Math.PI * 2, d = radius * (0.4 + RND.nextFloat() * 0.9);
				Vec3 sp = ground(level, new Vec3(g.x + Math.cos(a) * d, g.y + 1.5, g.z + Math.sin(a) * d), 3.5);
				if (sp != null) {
					MagmaParticles.P q = MagmaParticles.decal(MagmaParticles.SPLASH, sp.x, sp.y + 0.012, sp.z, 0.45F + RND.nextFloat() * 0.6F,
							60 + RND.nextInt(50), 0, 1, 0);
					if (q != null) q.rot = RND.nextFloat() * 6.28F;
				}
			}
		} else if (Math.abs(n.y) < 0.7) {
			MagmaParticles.P b = MagmaParticles.decal(MagmaParticles.BURN, at.x, at.y, at.z, radius * 0.8F, 140, (float) n.x, (float) n.y, (float) n.z);
			if (b != null) b.rot = RND.nextFloat() * 6.28F;
		}
		shake(at, obj == MaguFxPayload.OBJ_METEOR ? 9 : 12, obj == MaguFxPayload.OBJ_FIST ? 6 : 4, obj == MaguFxPayload.OBJ_FIST ? 30 : 22);
	}

	/**
	 * Meigo (« chien des enfers ») : le bras de magma TRANSPERCE la cible, comme dans l'anime. Au contact, un pieu de lave
	 * (le prolongement du bras, Pierce) traverse le corps et ressort derrière ; le magma jaillit en gerbe serrée dans l'axe
	 * du coup par le trou de sortie, deux trous incandescents (entrée, sortie), de la lave éclabousse le sol derrière la
	 * cible, vapeur et braises. Sans cible : le pieu jaillit devant le poing et s'effondre en coulant.
	 */
	private static void meigoHit(ClientLevel level, Vec3 at, Vec3 dir, float radius, boolean hit) {
		Vec3 d = dir.lengthSqr() > 1.0E-6 ? dir.normalize() : new Vec3(0, 0, 1);
		Pierce pc = new Pierce();
		pc.from = at.subtract(d.scale(hit ? 0.55 : 0.15));
		pc.dir = d;
		pc.len = hit ? 4.8F : 3.2F;
		pc.hit = hit;
		pc.seed = RND.nextInt(1000);
		PIERCES.add(pc);
		Vec3 exit = at.add(d.scale(hit ? 0.9 : 0.6));
		float k = MagmaParticles.lod(at.x, at.y, at.z);
		MagmaParticles.flash(at.x, at.y, at.z, hit ? 1.8F : 1.4F, 4);
		MagmaParticles.flash(exit.x, exit.y, exit.z, hit ? 3.0F : 1.8F, 6);
		// gerbe de magma qui jaillit par le trou de sortie, dans l'axe du coup (cône serré) : gouttes et traits incandescents
		int n = Math.round((hit ? 64 : 28) * k);
		for (int i = 0; i < n; i++) {
			Vector3f r = MagmaParticles.hemi((float) d.x, (float) d.y + 0.04F, (float) d.z, 0.8F);
			float sp = 0.45F + RND.nextFloat() * 0.7F;
			MagmaParticles.droplet(exit.x, exit.y, exit.z, r.x * sp, r.y * sp + 0.05F, r.z * sp, 0.12F + RND.nextFloat() * 0.16F);
		}
		for (int i = 0; i < (hit ? 16 : 8); i++) {
			Vector3f r = MagmaParticles.hemi((float) d.x, (float) d.y, (float) d.z, 0.9F);
			Vec3 o = exit.add(rand(0.25));
			MagmaParticles.streak(o.x, o.y, o.z, r.x * 1.6, r.y * 1.6, r.z * 1.6, 2.4F + RND.nextFloat() * 2.4F, 0.05F + RND.nextFloat() * 0.05F,
					4 + RND.nextInt(3));
		}
		for (int i = 0; i < 18; i++) {
			Vector3f r = MagmaParticles.hemi((float) d.x, (float) d.y, (float) d.z, 0.6F);
			float sp = 0.2F + RND.nextFloat() * 0.45F;
			MagmaParticles.ember(exit.x, exit.y, exit.z, r.x * sp, r.y * sp + 0.05F, r.z * sp);
		}
		// le magma rejaillit un peu côté entrée (vers le lanceur)
		for (int i = 0; i < Math.round(10 * k); i++) {
			Vector3f r = MagmaParticles.hemi((float) -d.x, (float) -d.y + 0.4F, (float) -d.z, 0.3F);
			float sp = 0.12F + RND.nextFloat() * 0.2F;
			MagmaParticles.droplet(at.x, at.y, at.z, r.x * sp, r.y * sp, r.z * sp, 0.08F + RND.nextFloat() * 0.08F);
		}
		// souffle serré autour du trou de sortie, dans le plan perpendiculaire au coup
		MagmaParticles.shockwave(exit.x, exit.y, exit.z, hit ? 2.4F : 1.6F, 7, (float) d.x, (float) d.y, (float) d.z, MagmaParticles.GOLD);
		// vapeur et fumée qui s'échappent des trous, chaleur le long du coup
		for (int i = 0; i < 3; i++) {
			MagmaParticles.smoke(exit.x + d.x * 0.6, exit.y + 0.1, exit.z + d.z * 0.6, d.x * 0.1 + (RND.nextFloat() - 0.5F) * 0.05F, 0.05,
					d.z * 0.1 + (RND.nextFloat() - 0.5F) * 0.05F, 0.35F + RND.nextFloat() * 0.3F, 26 + RND.nextInt(12));
			MagmaParticles.heat(at.x + d.x * i * 0.9, at.y, at.z + d.z * i * 0.9, 1.0F);
		}
		MagmaParticles.steam(at.x - d.x * 0.3, at.y + 0.2, at.z - d.z * 0.3, 0.5F);
		for (int i = 0; i < (hit ? 3 : 1); i++) {
			MagmaParticles.rock(exit.x, exit.y, exit.z, d.x * (0.35 + RND.nextFloat() * 0.3), 0.15 + RND.nextFloat() * 0.2,
					d.z * (0.35 + RND.nextFloat() * 0.3), 0.4F + RND.nextFloat() * 0.4F);
		}
		// lave au sol : brûlure sous la cible, traînée d'éclaboussures derrière elle dans l'axe du coup
		Vec3 flat = new Vec3(d.x, 0, d.z);
		flat = flat.lengthSqr() < 1.0E-4 ? new Vec3(0, 0, 1) : flat.normalize();
		Vec3 g = ground(level, at, 2.6);
		if (g != null) {
			MagmaParticles.P b = MagmaParticles.decal(MagmaParticles.BURN, g.x + flat.x * 0.4, g.y + 0.01, g.z + flat.z * 0.4, 1.2F, 150, 0, 1, 0);
			if (b != null) b.rot = RND.nextFloat() * 6.28F;
			for (int i = 0; i < (hit ? 5 : 3); i++) {
				double dd = 1.0 + i * 0.85 + RND.nextFloat() * 0.4;
				Vec3 sp = ground(level, new Vec3(g.x + flat.x * dd + (RND.nextFloat() - 0.5F) * 0.6, g.y + 1.5, g.z + flat.z * dd + (RND.nextFloat() - 0.5F) * 0.6),
						3.5);
				if (sp == null) continue;
				MagmaParticles.P q = MagmaParticles.decal(MagmaParticles.SPLASH, sp.x, sp.y + 0.012, sp.z, 0.9F - i * 0.1F + RND.nextFloat() * 0.3F,
						80 + RND.nextInt(40), 0, 1, 0);
				if (q != null) q.rot = RND.nextFloat() * 6.28F;
			}
		}
		if (!hit && Math.abs(d.y) < 0.7) {
			MagmaParticles.P b = MagmaParticles.decal(MagmaParticles.BURN, at.x - d.x * 0.02, at.y, at.z - d.z * 0.02, 1.0F, 140, (float) -d.x, 0,
					(float) -d.z);
			if (b != null) b.rot = RND.nextFloat() * 6.28F;
		}
		shake(at, 8, 5, 16);
	}

	/** Pieu de lave du Meigo : jaillit en 3 ticks, tient, puis s'affaisse, se rompt en gouttes et disparaît. */
	private static void pierceTick(ClientLevel level, Pierce pc) {
		if (pc.age == 11) {
			float len = pc.len;
			int n = MagmaParticles.lod(14, pc.from.x, pc.from.y, pc.from.z);
			for (int i = 0; i < n; i++) {
				float s = 0.25F + RND.nextFloat() * 0.75F;
				Vec3 o = pc.from.add(pc.dir.scale(s * len)).add(rand(0.15));
				MagmaParticles.droplet(o.x, o.y, o.z, pc.dir.x * 0.08, -0.05, pc.dir.z * 0.08, 0.12F + RND.nextFloat() * 0.12F);
			}
		}
		if (pc.age < 12 && RND.nextFloat() < 0.5F) {
			float s = RND.nextFloat();
			Vec3 o = pc.from.add(pc.dir.scale(s * pc.len * pierceGrow(pc.age)));
			MagmaParticles.droplet(o.x, o.y - 0.15, o.z, 0, -0.02, 0, 0.08F + RND.nextFloat() * 0.07F);
			MagmaParticles.ember(o.x, o.y, o.z, (RND.nextFloat() - 0.5F) * 0.08F, 0.08F, (RND.nextFloat() - 0.5F) * 0.08F);
		}
	}

	private static float pierceGrow(float t) {
		float k = Mth.clamp(t / 3.0F, 0.0F, 1.0F);
		return 1.0F - (1.0F - k) * (1.0F - k) * (1.0F - k);
	}

	/**
	 * Le pieu : tube de lave effilé (texture qui file vers la pointe), en pleine lumière, passe additive des filets les plus
	 * chauds, lueurs aux trous d'entrée et de sortie. Il s'affaisse en fin de vie (la pointe tombe) et s'amincit.
	 */
	private static void pierce(MagmaParticles.View v, Pierce pc, float pt, float time) {
		float t = pc.age + pt;
		float grow = pierceGrow(t);
		float fall = MaguAnim.sm((t - 9.0F) / 9.0F);
		float thin = 1.0F - 0.75F * fall;
		float alpha = 1.0F - MaguAnim.sm((t - 15.0F) / 7.0F);
		if (alpha <= 0.02F || grow <= 0.01F) return;
		float len = pc.len * grow;
		Vector3f d = new Vector3f((float) pc.dir.x, (float) pc.dir.y, (float) pc.dir.z).normalize();
		Vector3f[] tb = MagmaParticles.basis(d.x, d.y, d.z);
		Vector3f a = tb[0], b = tb[1];
		final int segs = 12, sides = 8;
		float r0 = pc.hit ? 0.42F : 0.34F;
		float[][] ring = new float[segs + 1][4];   // centre (x, y, z relatifs à la caméra) et rayon
		for (int i = 0; i <= segs; i++) {
			float s = i / (float) segs;
			float wob = 0.06F * Mth.sin(time * 18.0F + s * 9.0F + pc.seed);
			// profil : épais au départ (le bras), renflement dans la cible, pointe effilée
			float prof = (1.0F - 0.62F * s) * (1.0F + 0.18F * Mth.sin(s * 9.0F + pc.seed)) * (s > 0.86F ? (1.0F - s) / 0.14F * 0.8F + 0.2F : 1.0F);
			float rr = Math.max(0.03F, r0 * prof * thin + wob * thin);
			float droop = fall * 1.4F * s * s;
			ring[i][0] = (float) (pc.from.x - v.cam.x) + d.x * len * s;
			ring[i][1] = (float) (pc.from.y - v.cam.y) + d.y * len * s - droop;
			ring[i][2] = (float) (pc.from.z - v.cam.z) + d.z * len * s;
			ring[i][3] = rr;
		}
		float scroll = LavaMesh.scroll(time, 1.6F);
		int base = MagmaParticles.argb(alpha, MagmaParticles.lerpColor(0xFFFFFF, 0x6A3A30, fall * 0.8F));
		v.col.submitCustomGeometry(v.ps, RenderTypes.entityTranslucent(LavaMesh.FLOW), (pose, vc) -> tube(vc, pose, ring, a, b, sides, len, scroll, base));
		int hot = MaguModel.grey(alpha * (1.0F - 0.7F * fall));
		float scrollHot = LavaMesh.scroll(time, 2.3F);
		v.col.submitCustomGeometry(v.ps, RenderTypes.eyes(LavaMesh.HOT), (pose, vc) -> tube(vc, pose, ring, a, b, sides, len, scrollHot, hot));
		// lueurs : trou d'entrée, trou de sortie (derrière la cible), pointe
		float glow = alpha * (1.0F - 0.6F * fall);
		Vec3 entry = pc.from.add(pc.dir.scale(0.55));
		Vec3 exit = pc.from.add(pc.dir.scale(Math.min(len, 1.45)));
		halo(v, (float) (entry.x - v.cam.x), (float) (entry.y - v.cam.y), (float) (entry.z - v.cam.z), 1.6F, 0.7F * glow);
		halo(v, (float) (exit.x - v.cam.x), (float) (exit.y - v.cam.y), (float) (exit.z - v.cam.z), 2.4F * grow, 0.85F * glow);
		float[] tip = ring[segs - 2];
		halo(v, tip[0], tip[1], tip[2], 1.4F, 0.6F * glow);
	}

	/** Tube le long des anneaux (centre + rayon), u autour, v le long (texture de lave qui file vers la pointe). */
	private static void tube(VertexConsumer vc, PoseStack.Pose pose, float[][] ring, Vector3f a, Vector3f b, int sides, float len, float scroll, int color) {
		int segs = ring.length - 1;
		float span = Math.min(0.48F, len * 0.1F);   // v reste dans [0, 1] (la texture fait deux périodes de 0,5)
		for (int i = 0; i < segs; i++) {
			float[] p0 = ring[i], p1 = ring[i + 1];
			float v0 = scroll + (1.0F - i / (float) segs) * span, v1 = scroll + (1.0F - (i + 1) / (float) segs) * span;
			for (int k = 0; k < sides; k++) {
				float a0 = k * Mth.TWO_PI / sides, a1 = (k + 1) * Mth.TWO_PI / sides;
				float c0 = Mth.cos(a0), s0 = Mth.sin(a0), c1 = Mth.cos(a1), s1 = Mth.sin(a1);
				float nx0 = a.x * c0 + b.x * s0, ny0 = a.y * c0 + b.y * s0, nz0 = a.z * c0 + b.z * s0;
				float nx1 = a.x * c1 + b.x * s1, ny1 = a.y * c1 + b.y * s1, nz1 = a.z * c1 + b.z * s1;
				float u0 = k / (float) sides, u1 = (k + 1) / (float) sides;
				GuraMesh.v(vc, pose, p0[0] + nx0 * p0[3], p0[1] + ny0 * p0[3], p0[2] + nz0 * p0[3], color, u0, v0, nx0, ny0, nz0, GuraMesh.FULL_BRIGHT);
				GuraMesh.v(vc, pose, p0[0] + nx1 * p0[3], p0[1] + ny1 * p0[3], p0[2] + nz1 * p0[3], color, u1, v0, nx1, ny1, nz1, GuraMesh.FULL_BRIGHT);
				GuraMesh.v(vc, pose, p1[0] + nx1 * p1[3], p1[1] + ny1 * p1[3], p1[2] + nz1 * p1[3], color, u1, v1, nx1, ny1, nz1, GuraMesh.FULL_BRIGHT);
				GuraMesh.v(vc, pose, p1[0] + nx0 * p1[3], p1[1] + ny0 * p1[3], p1[2] + nz0 * p1[3], color, u0, v1, nx0, ny0, nz0, GuraMesh.FULL_BRIGHT);
			}
		}
	}

	/** Secousse de caméra si le joueur local est assez près. */
	private static void shake(Vec3 at, int len, int strength, double range) {
		Player me = Minecraft.getInstance().player;
		// légère, et réglable : /confort secousses off la coupe
		if (me == null || !minepiece.noah.client.ComfortConfig.get().cameraShake) return;
		double d = me.position().distanceTo(at);
		if (d < range) {
			WadoShake.start(len, Math.max(1, Math.round(strength * (float) (1.0 - d / range) + 0.4F)));
		}
	}

	static void shakeAt(Vec3 at, int len, int strength, double range) {
		shake(at, len, strength, range);
	}

	/** Flaque de lave purement visuelle (météores visuels du Ryusei Kazan) : bout, brûle (fire) puis refroidit. */
	static void addPuddle(Vec3 at, float r, int life, boolean fire) {
		Puddle pd = new Puddle();
		pd.pos = at;
		pd.r = r;
		pd.life = life;
		pd.seed = RND.nextInt(100000);
		pd.rot = (pd.seed % 360) * Mth.DEG_TO_RAD;
		pd.fire = fire;
		PUDDLES.add(pd);
		while (PUDDLES.size() > 160) {
			PUDDLES.remove(0);
		}
	}

	/** Sol sous p (jusqu'à depth blocs plus bas) ; null si rien. */
	static Vec3 ground(ClientLevel level, Vec3 p, double depth) {
		for (int i = 0; i <= Math.ceil(depth) + 1; i++) {
			BlockPos bp = BlockPos.containing(p.x, p.y + 0.5 - i, p.z);
			if (!level.hasChunkAt(bp)) return null;
			double top = MagmaParticles.solidTop(level, bp, p.y + 0.5 - i);
			if (!Double.isNaN(top) && top <= p.y + 0.6) {
				return new Vec3(p.x, top, p.z);
			}
		}
		return null;
	}

	// ------------------------------------------------------------------ simulation (tick client)

	public static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		flush(level);
		// monde figé (/tick freeze) : les effets s'arrêtent avec lui (images d'une vidéo pas à pas)
		if (!level.tickRateManager().runsNormally()) {
			return;
		}
		ticks++;
		for (Iterator<Shot> it = SHOTS.values().iterator(); it.hasNext();) {
			Shot s = it.next();
			s.prev = s.pos;
			if (s.hasNet) {
				s.pos = s.net;
				s.hasNet = false;
			} else if (s.bite < 0) {
				s.pos = s.pos.add(s.vel);
			}
			s.age++;
			if (s.bite >= 0) {
				s.bite++;
			}
			// sécurité : un projectile sans nouvelles du serveur disparaît (hors de portée réseau)
			if (ticks - s.born > 400) {
				it.remove();
				continue;
			}
			trail(level, s);
		}
		for (Iterator<Wreck> it = WRECKS.iterator(); it.hasNext();) {
			Wreck w = it.next();
			w.age++;
			wreckTick(level, w);
			if (w.age > w.life) it.remove();
		}
		for (Iterator<Puddle> it = PUDDLES.iterator(); it.hasNext();) {
			Puddle p = it.next();
			p.age++;
			puddleTick(level, p);
			if (p.age > p.life + 20) {
				it.remove();
				// trace : croûte noire qui s'efface lentement
				MagmaParticles.P b = MagmaParticles.decal(MagmaParticles.BURN, p.pos.x, p.pos.y - 0.005, p.pos.z, p.r * 0.9F, 120, 0, 1, 0);
				if (b != null) b.rot = p.rot;
			}
		}
		for (Iterator<Sky> it = SKIES.iterator(); it.hasNext();) {
			Sky s = it.next();
			s.age++;
			rain(level, s);
			if (s.age > s.life) it.remove();
		}
		for (Iterator<Pierce> it = PIERCES.iterator(); it.hasNext();) {
			Pierce pc = it.next();
			pc.age++;
			pierceTick(level, pc);
			if (pc.age > Pierce.LIFE) it.remove();
		}
		casters(mc, level);
		lavaTick(level);
		MaguCinematic.tick(mc);
		MaguVfx.tick(level);
		MagmaParticles.tick(level);
		LAUNCHED.values().removeIf(t -> ticks - t > 40);
		ANCHOR_TICK.entrySet().removeIf(e -> {
			if (ticks - e.getValue() > 40) {
				ANCHORS.remove(e.getKey());
				return true;
			}
			return false;
		});
	}

	/** Traînée d'un projectile en vol. */
	private static void trail(ClientLevel level, Shot s) {
		Vec3 p = s.pos;
		Vec3 f = s.face;
		float k = MagmaParticles.lod(p.x, p.y, p.z);
		switch (s.obj) {
			case MaguFxPayload.OBJ_FIST -> {
				float sc = visualScale(s, 0);
				// gouttes qui se détachent et tombent, fumée noire derrière, braises, traits de vitesse
				for (int i = 0; i < 3; i++) {
					if (RND.nextFloat() > k) continue;
					Vec3 o = p.add(rand(1.3 * sc)).subtract(f.scale(1.0 * sc));
					MagmaParticles.droplet(o.x, o.y - 0.5 * sc, o.z, s.vel.x * 0.25, -0.05, s.vel.z * 0.25, 0.14F + RND.nextFloat() * 0.14F);
				}
				if (RND.nextFloat() < 0.6F * k) {
					Vec3 o = p.subtract(f.scale(2.2 * sc)).add(rand(1.0 * sc));
					MagmaParticles.smoke(o.x, o.y, o.z, -f.x * 0.05, 0.03, -f.z * 0.05, (0.6F + RND.nextFloat() * 0.4F) * sc, 24 + RND.nextInt(14));
				}
				if (RND.nextFloat() < k) {
					Vec3 o = p.add(rand(1.2 * sc));
					MagmaParticles.ember(o.x, o.y, o.z, (RND.nextFloat() - 0.5F) * 0.1F, 0.05F, (RND.nextFloat() - 0.5F) * 0.1F);
				}
				for (int i = 0; i < 4; i++) {
					Vector3f side = randPerp(f).mul((float) (2.4 + RND.nextFloat() * 2.0) * sc);
					MagmaParticles.streak(p.x + side.x, p.y + side.y, p.z + side.z, s.vel.x, s.vel.y, s.vel.z, 3.5F + RND.nextFloat() * 3.0F,
							0.05F + RND.nextFloat() * 0.04F, 4);
				}
				if (s.age % 3 == 0) MagmaParticles.heat(p.x - f.x * 2, p.y, p.z - f.z * 2, 1.6F * sc);
				// traînée de lave en ruban, épaisse fumée noire, anneaux d'air comprimé devant le poing
				MaguVfx.trail(s.id, p.subtract(f.scale(1.2 * sc)), 1.5F * sc, 16);
				if (RND.nextFloat() < 0.8F * k) {
					Vec3 o = p.subtract(f.scale((3.0 + RND.nextFloat() * 3.0) * sc)).add(rand(1.2 * sc));
					MagmaParticles.smoke(o.x, o.y, o.z, -f.x * 0.03, 0.02, -f.z * 0.03, (1.1F + RND.nextFloat() * 0.6F) * sc, 34 + RND.nextInt(16));
				}
				if (s.age % 2 == 0) {
					Vec3 o = p.add(f.scale(1.6 * sc));
					MagmaParticles.shockwave(o.x, o.y, o.z, 3.0F * sc, 6, (float) f.x, (float) f.y, (float) f.z, 0xFFF0D0);
				}
				// gouttes épaisses qui tombent des flancs
				if (RND.nextFloat() < 0.7F * k) {
					Vector3f side = randPerp(f).mul(1.6F * sc);
					MagmaParticles.droplet(p.x + side.x, p.y - 0.6 * sc, p.z + side.z, s.vel.x * 0.15, -0.1, s.vel.z * 0.15, 0.24F + RND.nextFloat() * 0.14F);
				}
			}
			case MaguFxPayload.OBJ_HOUND -> {
				if (s.bite >= 0) {
					// mâchoire plantée : magma qui bout et jaillit
					for (int i = 0; i < 3; i++) {
						Vec3 o = p.add(rand(0.6));
						MagmaParticles.ember(o.x, o.y, o.z, (RND.nextFloat() - 0.5F) * 0.25F, 0.1F + RND.nextFloat() * 0.15F, (RND.nextFloat() - 0.5F) * 0.25F);
					}
					return;
				}
				float sc = visualScale(s, 0);
				for (int i = 0; i < 2; i++) {
					if (RND.nextFloat() > k) continue;
					Vec3 o = p.subtract(f.scale((1.5 + RND.nextFloat() * 2.5) * sc)).add(rand(0.5 * sc));
					MagmaParticles.droplet(o.x, o.y - 0.2, o.z, s.vel.x * 0.2, -0.04, s.vel.z * 0.2, 0.12F + RND.nextFloat() * 0.1F);
				}
				if (RND.nextFloat() < 0.45F * k) {
					Vec3 o = p.subtract(f.scale(3.6 * sc)).add(rand(0.6 * sc));
					MagmaParticles.smoke(o.x, o.y, o.z, 0, 0.03, 0, (0.6F + RND.nextFloat() * 0.5F) * sc, 26 + RND.nextInt(16));
				}
				if (RND.nextFloat() < k) {
					Vec3 o = p.add(rand(0.9 * sc));
					MagmaParticles.ember(o.x, o.y, o.z, (RND.nextFloat() - 0.5F) * 0.1F, 0.06F, (RND.nextFloat() - 0.5F) * 0.1F);
				}
				Vector3f side = randPerp(f).mul((float) (1.1 + RND.nextFloat()) * sc);
				MagmaParticles.streak(p.x + side.x, p.y + side.y, p.z + side.z, s.vel.x, s.vel.y, s.vel.z, 2.0F, 0.035F, 4);
				// longue traînée qui ondule, fumée qui sort de la gueule, fragments de croûte qui se détachent
				double sway = Math.sin(s.age * 0.9 + s.seed) * 0.5 * sc;
				Vec3 lat = new Vec3(-f.z, 0, f.x);
				MaguVfx.trail(s.id, p.subtract(f.scale(2.2 * sc)).add(lat.scale(sway)), 1.1F * sc, 18);
				if (RND.nextFloat() < 0.6F * k) {
					Vec3 mouth = p.add(f.scale(2.4 * sc)).add(0, -0.4 * sc, 0);
					MagmaParticles.smoke(mouth.x, mouth.y, mouth.z, -f.x * 0.05, 0.03, -f.z * 0.05, (0.45F + RND.nextFloat() * 0.3F) * sc, 18 + RND.nextInt(10));
				}
				if (s.age % 4 == 0 && RND.nextFloat() < k) {
					Vec3 o = p.add(rand(1.2 * sc));
					MagmaParticles.rock(o.x, o.y, o.z, s.vel.x * 0.3, 0.05, s.vel.z * 0.3, 0.35F + RND.nextFloat() * 0.35F);
				}
			}
			default -> {
				// météore : traînée de fumée noire épaisse et de braises ; à la chute, gouttes et halo
				float sc = s.scale * meteorScale(s, 0);
				boolean falling = s.vel.y < -0.2;
				int puffs = falling ? 1 : 0;
				for (int i = 0; i < puffs; i++) {
					if (RND.nextFloat() > k) continue;
					Vec3 o = p.subtract(f.scale(1.2 * sc)).add(rand(0.7 * sc));
					MagmaParticles.smoke(o.x, o.y, o.z, 0, 0.02, 0, 0.7F * sc + RND.nextFloat() * 0.3F, 34);
				}
				if (RND.nextFloat() < k) {
					Vec3 o = p.add(rand(0.8 * sc));
					MagmaParticles.ember(o.x, o.y, o.z, -f.x * 0.1, -f.y * 0.1, -f.z * 0.1);
				}
				if (falling && RND.nextFloat() < k * 0.7F) {
					Vec3 o = p.add(rand(0.8 * sc));
					MagmaParticles.droplet(o.x, o.y, o.z, s.vel.x * 0.4, s.vel.y * 0.4, s.vel.z * 0.4, 0.15F + RND.nextFloat() * 0.12F);
				}
				// longue traînée noire et orange : ruban de lave + fumée épaisse qui reste dans le ciel
				MaguVfx.trail(s.id, p, (falling ? 1.1F : 0.6F) * sc, falling ? 14 : 8);
				if (falling && RND.nextFloat() < k) {
					Vec3 o = p.subtract(f.scale(2.0 * sc)).add(rand(0.6 * sc));
					MagmaParticles.smoke(o.x, o.y, o.z, 0, 0.01, 0, (1.0F + RND.nextFloat() * 0.5F) * sc, 44 + RND.nextInt(16));
				}
			}
		}
	}

	private static void wreckTick(ClientLevel level, Wreck w) {
		if (w.obj == MaguFxPayload.OBJ_METEOR) {
			// le serveur creuse le cratère sous lui : il retombe au fond au lieu de flotter
			BlockPos under = BlockPos.containing(w.pos.x, w.pos.y - 0.2, w.pos.z);
			if (level.hasChunkAt(under) && level.getBlockState(under).getCollisionShape(level, under).isEmpty()) {
				w.drop = Math.min(w.drop + 0.09, 0.9);
				double floor = w.pos.y - w.drop;
				for (int i = 0; i <= 2; i++) {
					BlockPos bp = under.below(i);
					double top = MagmaParticles.solidTop(level, bp, bp.getY() + 1.0);
					if (!Double.isNaN(top) && top > floor) {
						floor = top;
						w.drop = 0;
						break;
					}
				}
				w.pos = new Vec3(w.pos.x, floor, w.pos.z);
			}
			// météore à moitié enfoncé : fume en refroidissant
			if (w.age % 7 == 0 && RND.nextFloat() < MagmaParticles.lod(w.pos.x, w.pos.y, w.pos.z)) {
				MagmaParticles.smoke(w.pos.x + (RND.nextFloat() - 0.5F), w.pos.y + 0.4, w.pos.z + (RND.nextFloat() - 0.5F), 0, 0.05, 0,
						0.5F + RND.nextFloat() * 0.3F, 34);
			}
			return;
		}
		// poing / chien : à mi-vie, la croûte cède : fragments et gouttes partent dans toutes les directions
		int at = w.obj == MaguFxPayload.OBJ_HOUND ? 5 : w.hit ? 6 : 12;
		if (!w.shattered && w.age >= at) {
			w.shattered = true;
			MaguModel m = MaguModel.get(w.obj == MaguFxPayload.OBJ_HOUND ? MaguModel.HOUND : MaguModel.FIST);
			Matrix4f[] mats = m.matrices(m.pose(), new Matrix4f());
			Quaternionf q = facing(w.dir);
			float s = w.scale / 16.0F;
			int n = 0;
			for (String b : m.boneNames(w.obj == MaguFxPayload.OBJ_HOUND ? "" : "frag")) {
				if (++n > 9) break;
				Vector3f c = m.boneCenter(mats, b).mul(s);
				q.transform(c);
				Vec3 o = w.pos.add(c.x, c.y, c.z);
				Vec3 d = o.subtract(w.pos);
				d = d.lengthSqr() < 1.0E-4 ? new Vec3(0, 1, 0) : d.normalize();
				float sp = 0.2F + RND.nextFloat() * 0.35F;
				MagmaParticles.rock(o.x, o.y, o.z, d.x * sp, d.y * sp + 0.25, d.z * sp, (0.6F + RND.nextFloat() * 0.7F) * w.scale);
			}
			MagmaParticles.burst(w.pos.x, w.pos.y, w.pos.z, 0.8F * w.scale, 0, 1, 0, false);
		}
	}

	/**
	 * Pluie de lave fine qui tombe des nuages du Ryusei Kazan sur toute la zone (visuelle) : gouttes incandescentes étirées
	 * par leur vitesse, qui s'écrasent au sol en éclaboussures et braises. Les gros poings-météores tombent au milieu.
	 */
	private static void rain(ClientLevel level, Sky s) {
		if (s.rain <= 0 || s.age < 26 || s.age > s.rain) {
			return;
		}
		float ramp = MaguAnim.sm((s.age - 26) / 20.0F) * (1.0F - MaguAnim.sm((s.age - (s.rain - 30)) / 30.0F));
		double top = s.center.y + s.apex + 2;
		float r = s.radius * 1.1F;
		int n = MagmaParticles.lod(Math.round(8 * ramp), s.center.x, s.center.y + 6, s.center.z);
		for (int i = 0; i < n; i++) {
			double a = RND.nextFloat() * Math.PI * 2, d = Math.sqrt(RND.nextFloat()) * r;
			double x = s.center.x + Math.cos(a) * d, z = s.center.z + Math.sin(a) * d;
			MagmaParticles.droplet(x, top - RND.nextFloat() * 4, z, (RND.nextFloat() - 0.5F) * 0.08F, -(1.0F + RND.nextFloat() * 0.5F),
					(RND.nextFloat() - 0.5F) * 0.08F, 0.16F + RND.nextFloat() * 0.16F);
		}
	}

	private static void puddleTick(ClientLevel level, Puddle p) {
		float k = p.age / (float) p.life;
		if (p.fire) {
			fireTick(p, k);
		}
		if (k > 0.75F || RND.nextFloat() > MagmaParticles.lod(p.pos.x, p.pos.y, p.pos.z)) {
			return;
		}
		// bulles qui éclatent : braises et petites fumées
		if (RND.nextFloat() < 0.25F) {
			double a = RND.nextFloat() * Math.PI * 2, d = RND.nextFloat() * p.r * 0.6;
			MagmaParticles.ember(p.pos.x + Math.cos(a) * d, p.pos.y + 0.1, p.pos.z + Math.sin(a) * d, (RND.nextFloat() - 0.5F) * 0.05F,
					0.1F + RND.nextFloat() * 0.08F, (RND.nextFloat() - 0.5F) * 0.05F);
		}
		if (RND.nextFloat() < 0.05F) {
			double a = RND.nextFloat() * Math.PI * 2, d = RND.nextFloat() * p.r * 0.7;
			MagmaParticles.smoke(p.pos.x + Math.cos(a) * d, p.pos.y + 0.15, p.pos.z + Math.sin(a) * d, 0, 0.035, 0, 0.35F + RND.nextFloat() * 0.3F, 30);
		}
		if (p.age % 6 == 0) {
			MagmaParticles.heat(p.pos.x, p.pos.y + 0.4, p.pos.z, p.r * 0.7F);
		}
	}

	/** Force du feu sur une flaque de lave en feu (0..1) : s'allume vite, brûle longtemps, s'éteint avant la croûte. */
	static float fireStrength(Puddle p, float pt) {
		float t = p.age + pt;
		float k = t / p.life;
		return MaguAnim.sm(t / 6.0F) * (1.0F - MaguAnim.sm((k - 0.62F) / 0.22F));
	}

	/** Lave en feu : braises qui montent des flammes, fumée qui s'élève au-dessus de la zone en feu. */
	private static void fireTick(Puddle p, float k) {
		float f = fireStrength(p, 0);
		if (f < 0.05F) return;
		float lod = MagmaParticles.lod(p.pos.x, p.pos.y, p.pos.z);
		if (RND.nextFloat() < 0.5F * f * lod) {
			double a = RND.nextFloat() * Math.PI * 2, d = RND.nextFloat() * p.r * 0.8;
			MagmaParticles.ember(p.pos.x + Math.cos(a) * d, p.pos.y + 0.6 + RND.nextFloat(), p.pos.z + Math.sin(a) * d, (RND.nextFloat() - 0.5F) * 0.06F,
					0.12F + RND.nextFloat() * 0.12F, (RND.nextFloat() - 0.5F) * 0.06F);
		}
		if (RND.nextFloat() < 0.06F * f * lod) {
			double a = RND.nextFloat() * Math.PI * 2, d = RND.nextFloat() * p.r * 0.6;
			MagmaParticles.smoke(p.pos.x + Math.cos(a) * d, p.pos.y + 1.8, p.pos.z + Math.sin(a) * d, 0, 0.07, 0, 0.6F + RND.nextFloat() * 0.5F, 40 + RND.nextInt(20));
		}
	}

	/** Gouttes, braises, fumée et chaleur autour des bras transformés des joueurs proches. */
	private static void casters(Minecraft mc, ClientLevel level) {
		for (Player pl : level.players()) {
			if (mc.player != null && pl.distanceToSqr(mc.player) > 80 * 80) continue;
			MaguAnim.View v = MaguAnim.of(pl, 1.0F);
			if (v == null) continue;
			float k = MagmaParticles.lod(pl.getX(), pl.getY(), pl.getZ());
			// 1re personne : rien de volumineux devant l'œil (la fumée et la chaleur du bras boucheraient la vue)
			boolean eye = pl == mc.player && mc.options.getCameraType().isFirstPerson();
			for (int side = 0; side < 2; side++) {
				boolean right = side == 0;
				float lvl = right ? v.armR : v.armL;
				if (lvl < 0.15F) continue;
				Vec3 hand = hand(mc, pl, v, right);
				float heat = right ? v.heatR : v.heatL;
				float fist = right ? v.fistR : v.fistL;
				float big = Math.max(fist * 1.6F, v.hound * 1.2F);
				// gouttes de magma qui tombent du bras / du poing en formation
				float drip = (0.2F + 0.4F * lvl + big * 0.6F) * k * (eye ? 0.4F : 1.0F);
				while (drip > 0) {
					if (RND.nextFloat() < drip) {
						Vec3 o = hand.add(rand(0.25 + big * 0.5));
						MagmaParticles.droplet(o.x, o.y - 0.1, o.z, 0, -0.02, 0, 0.08F + RND.nextFloat() * (0.08F + big * 0.08F));
					}
					drip -= 1;
				}
				if (RND.nextFloat() < 0.3F * heat * k) {
					Vec3 o = hand.add(rand(0.3 + big * 0.4));
					MagmaParticles.ember(o.x, o.y, o.z, (RND.nextFloat() - 0.5F) * 0.06F, 0.06F + RND.nextFloat() * 0.06F, (RND.nextFloat() - 0.5F) * 0.06F);
				}
				if (!eye && RND.nextFloat() < (0.04F + big * 0.07F) * k) {
					Vec3 o = hand.add(rand(0.3 + big * 0.4));
					MagmaParticles.smoke(o.x, o.y + 0.3, o.z, 0, 0.04, 0, 0.25F + big * 0.25F, 22 + RND.nextInt(12));
				}
				if (!eye && ticks % 5 == side && heat > 1.0F) {
					MagmaParticles.heat(hand.x, hand.y + 0.3, hand.z, 0.7F + big);
				}
			}
			// Meigo : la main surchauffe juste avant le coup (vapeur de chaleur, braises)
			if (v.kind == MaguState.MEIGO && v.meigo > 0.3F && RND.nextFloat() < 0.5F * k) {
				Vec3 o = hand(mc, pl, v, true).add(rand(0.2));
				MagmaParticles.ember(o.x, o.y, o.z, (RND.nextFloat() - 0.5F) * 0.1F, 0.1F, (RND.nextFloat() - 0.5F) * 0.1F);
			}
			if (v.kind == MaguState.MEIGO) {
				meigoFx(mc, pl, v, k, eye);
			}
		}
	}

	/**
	 * Meigo, autour du bras : le magma tourbillonne en spirale autour de l'avant-bras pendant l'armé (il se concentre vers
	 * la main), la ruée laisse des images rémanentes du bras de magma, l'air se comprime devant la main juste avant
	 * le contact.
	 */
	private static void meigoFx(Minecraft mc, Player pl, MaguAnim.View v, float k, boolean eye) {
		int t = (int) v.t;
		Vec3 hand = hand(mc, pl, v, true);
		Vec3 look = pl.getLookAngle();
		Vec3 elbow = hand.subtract(look.scale(0.95));
		if (t >= MaguState.ME_POSTURE && t < MaguState.ME_IMPACT && !eye) {
			Vector3f[] tb = MagmaParticles.basis((float) look.x, (float) look.y, (float) look.z);
			float conc = MaguAnim.sm((v.t - MaguState.ME_POSTURE) / (MaguState.ME_IMPACT - MaguState.ME_POSTURE));
			for (int i = 0; i < 3; i++) {
				float a = v.t * 1.6F + i * 2.094F;
				float along = 0.15F + 0.85F * ((v.t * 0.37F + i * 0.33F) % 1.0F) * (1.0F - 0.6F * conc);   // se resserre vers la main
				float r = 0.42F - 0.18F * conc;
				Vec3 c = elbow.add(look.scale(along));
				double ox = (tb[0].x * Mth.cos(a) + tb[1].x * Mth.sin(a)) * r, oy = (tb[0].y * Mth.cos(a) + tb[1].y * Mth.sin(a)) * r;
				double oz = (tb[0].z * Mth.cos(a) + tb[1].z * Mth.sin(a)) * r;
				// vitesse tangente : la goutte file le long de la spirale
				double tx = (-tb[0].x * Mth.sin(a) + tb[1].x * Mth.cos(a)) * 0.08, ty = (-tb[0].y * Mth.sin(a) + tb[1].y * Mth.cos(a)) * 0.08;
				double tz = (-tb[0].z * Mth.sin(a) + tb[1].z * Mth.cos(a)) * 0.08;
				if (RND.nextFloat() < k) {
					MagmaParticles.ember(c.x + ox, c.y + oy, c.z + oz, tx + look.x * 0.04, ty + look.y * 0.04, tz + look.z * 0.04);
				}
				if (RND.nextFloat() < 0.5F * k) {
					MagmaParticles.droplet(c.x + ox, c.y + oy, c.z + oz, tx, ty + 0.02, tz, 0.07F + RND.nextFloat() * 0.05F);
				}
			}
		}
		// ruée : images rémanentes du bras de magma (3e personne et vue des autres)
		if (t >= MaguState.ME_TRANSFORM && t <= MaguState.ME_IMPACT + 1 && !eye) {
			Quaternionf rot = facing(look).mul(Axis.XP.rotationDegrees(90));
			MaguVfx.ghost(MaguModel.MEIGO, elbow, rot, 1.15F, v.clench, 6);
		}
		// compression de l'air devant la main, juste avant le contact
		if (t == MaguState.ME_IMPACT - 1) {
			Vec3 o = hand.add(look.scale(0.5));
			MagmaParticles.shockwave(o.x, o.y, o.z, 1.6F, 5, (float) look.x, (float) look.y, (float) look.z, 0xFFF0D0);
			MagmaParticles.shockwave(o.x + look.x * 0.4, o.y + look.y * 0.4, o.z + look.z * 0.4, 1.1F, 4, (float) look.x, (float) look.y, (float) look.z,
					MagmaParticles.GOLD);
		}
	}

	/** Position monde de la main : relevé du rendu 3e personne si récent, sinon estimation depuis le regard. */
	static Vec3 hand(Minecraft mc, Player pl, MaguAnim.View v, boolean right) {
		Vec3[] a = ANCHORS.get(pl.getId());
		Integer t = ANCHOR_TICK.get(pl.getId());
		boolean firstPerson = pl == mc.player && mc.options.getCameraType().isFirstPerson();
		if (!firstPerson && a != null && a[right ? 0 : 1] != null && t != null && ticks - t <= 2) {
			return a[right ? 0 : 1];
		}
		Vec3 look = pl.getLookAngle();
		float yaw = pl.getYRot() * Mth.DEG_TO_RAD;
		Vec3 r = new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw));
		Vec3 eye = pl.getEyePosition();
		return eye.add(look.scale(0.75)).add(r.scale(right ? 0.38 : -0.38)).add(0, -0.35, 0);
	}

	private static Vec3 rand(double r) {
		return new Vec3((RND.nextFloat() - 0.5F) * 2 * r, (RND.nextFloat() - 0.5F) * 2 * r, (RND.nextFloat() - 0.5F) * 2 * r);
	}

	private static Vector3f randPerp(Vec3 f) {
		Vector3f[] tb = MagmaParticles.basis((float) f.x, (float) f.y, (float) f.z);
		float a = RND.nextFloat() * 6.2832F;
		return new Vector3f(tb[0]).mul(Mth.cos(a)).add(new Vector3f(tb[1]).mul(Mth.sin(a)));
	}

	/** Orientation d'un modèle Blockbench (avant -Z) le long de d. */
	static Quaternionf facing(Vec3 d) {
		double l = d.length();
		if (l < 1.0E-6) {
			return new Quaternionf();
		}
		float yaw = (float) Math.atan2(-d.x / l, -d.z / l);
		float pitch = (float) Math.asin(Mth.clamp(d.y / l, -1, 1));
		return new Quaternionf().rotateY(yaw).rotateX(pitch);
	}

	/** Échelle du poing / chien : sort à 60 % (taille qu'il avait dans la main) puis atteint sa taille en 4 ticks. */
	private static float visualScale(Shot s, float pt) {
		float t = (ticks - s.born) + pt;
		// poing ≈ 6 blocs de large, tête de chien ≈ 4,5 blocs de haut une fois sortis
		float base = s.obj == MaguFxPayload.OBJ_FIST ? 1.5F : 1.55F;
		return base * s.scale * (0.6F + 0.4F * MaguAnim.sm(t / 4.0F));
	}

	/** Météore : petit poing qui monte, gros rocher en fusion qui tombe. */
	private static float meteorScale(Shot s, float pt) {
		float t = s.age + pt;
		return 0.5F + 1.1F * MaguAnim.sm((t - 10.0F) / 8.0F);
	}

	// ------------------------------------------------------------------ rendu

	public static void render(LevelRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		var ls = ctx.levelState();
		float pt = ls.worldPartialTicks;
		Vec3 cam = ls.cameraRenderState.pos;
		Quaternionf camRot = mc.gameRenderer.mainCamera().rotation();
		float time = ((ls.gameTime % 24000L) + pt) / 20.0F;
		MagmaParticles.View v = new MagmaParticles.View(ctx.poseStack(), ctx.submitNodeCollector(), cam, camRot, level, pt, time);
		PoseStack ps = v.ps;
		for (Sky s : SKIES) {
			sky(v, s, pt);
		}
		for (Puddle p : PUDDLES) {
			puddle(v, p, pt, time);
		}
		fires(v, pt, time);
		for (Pierce pc : PIERCES) {
			pierce(v, pc, pt, time);
		}
		for (Shot s : SHOTS.values()) {
			Vec3 p = s.prev.lerp(s.pos, pt);
			if (p.distanceToSqr(cam) > 160 * 160) continue;
			// tout près de l'œil (tir depuis la 1re personne, caméra collée) : l'objet se ramasse au lieu de boucher l'écran
			float rad = s.obj == MaguFxPayload.OBJ_FIST ? 2.2F * visualScale(s, pt) : s.obj == MaguFxPayload.OBJ_HOUND ? 1.6F * visualScale(s, pt) : 1.2F;
			float nk = 0.25F + 0.75F * MaguAnim.sm(((float) p.distanceTo(cam) - 0.4F) / (rad + 0.8F));
			ps.pushPose();
			ps.translate(p.x - cam.x, p.y - cam.y, p.z - cam.z);
			ps.scale(nk, nk, nk);
			switch (s.obj) {
				case MaguFxPayload.OBJ_FIST -> fist(v, s, pt, time);
				case MaguFxPayload.OBJ_HOUND -> hound(v, s, pt, time, p);
				default -> meteor(v, s, pt, time);
			}
			ps.popPose();
			float hx = (float) (p.x - cam.x), hy = (float) (p.y - cam.y), hz = (float) (p.z - cam.z);
			float ha = nk * nk;
			switch (s.obj) {
				case MaguFxPayload.OBJ_FIST -> halo(v, hx, hy, hz, 2.8F * visualScale(s, pt) * nk, 0.55F * ha);
				case MaguFxPayload.OBJ_HOUND -> halo(v, hx, hy, hz, (s.bite >= 0 ? 3.0F : 2.2F) * visualScale(s, pt) * nk, (s.bite >= 0 ? 0.8F : 0.5F) * ha);
				default -> halo(v, hx, hy, hz, (s.age < 12 ? 1.4F : 2.2F * s.scale * meteorScale(s, pt)) * nk, 0.65F * ha);
			}
		}
		for (Wreck w : WRECKS) {
			ps.pushPose();
			ps.translate(w.pos.x - cam.x, w.pos.y - cam.y, w.pos.z - cam.z);
			wreck(v, w, pt, time);
			ps.popPose();
			if (w.obj == MaguFxPayload.OBJ_HOUND || w.hit && w.age < 6) {
				float k = (w.age + pt) / w.life;
				halo(v, (float) (w.pos.x - cam.x), (float) (w.pos.y - cam.y), (float) (w.pos.z - cam.z), 4.0F * w.scale * (1.0F - k), 0.9F * (1.0F - k));
			}
		}
		// la fumée d'abord : le rendu additif des dômes, jets et traînées écrit la profondeur en 26.3 et découperait la fumée
		// dessinée après lui (rectangles nets le long de la traînée)
		MagmaParticles.render(v);
		MaguVfx.render(v);
	}

	private static void fist(MagmaParticles.View v, Shot s, float pt, float time) {
		PoseStack ps = v.ps;
		float sc = visualScale(s, pt);
		ps.rotate(facing(s.face));
		// vibration du poing en vol
		float t = s.age + pt;
		ps.rotate(Axis.ZP.rotationDegrees(Mth.sin(t * 2.7F + s.seed) * 2.5F));
		ps.rotate(Axis.XP.rotationDegrees(Mth.cos(t * 3.1F) * 1.5F));
		ps.translate(Mth.sin(t * 5.3F) * 0.03F, Mth.cos(t * 4.7F) * 0.03F, 0);
		ps.scale(sc, sc, sc);
		MaguModel m = MaguModel.get(MaguModel.FIST);
		MaguModel.Pose pose = m.pose().anim("form", (ticks - s.born + pt) / 20.0F + 0.25F, 1.0F).anim("idle", time, 1.0F);
		m.draw(ps, v.col, pose, v.light(s.pos.x, s.pos.y, s.pos.z), 0xFFFFFFFF, 1.25F, time);
	}

	private static void hound(MagmaParticles.View v, Shot s, float pt, float time, Vec3 at) {
		PoseStack ps = v.ps;
		float sc = visualScale(s, pt);
		float t = s.age + pt;
		boolean biting = s.bite >= 0;
		ps.rotate(facing(s.face));
		if (!biting) {
			// le chien ondule en vol (lacet et roulis)
			ps.rotate(Axis.YP.rotationDegrees(Mth.sin(t * 0.9F + s.seed) * 9.0F));
			ps.rotate(Axis.ZP.rotationDegrees(Mth.sin(t * 0.7F) * 6.0F));
		} else {
			// secousse de la morsure
			float b = s.bite + pt;
			ps.rotate(Axis.ZP.rotationDegrees(Mth.sin(b * 6.0F) * 8.0F));
			ps.translate(0, 0, 0.35F * sc);   // la tête s'enfonce dans la cible
		}
		ps.scale(sc, sc, sc);
		MaguModel m = MaguModel.get(MaguModel.HOUND);
		MaguModel.Pose pose = m.pose().anim("form", (ticks - s.born + pt) / 20.0F, 1.0F);
		if (biting) {
			pose.anim("jaw_open", 0.4F, 1.0F).anim("bite", Math.min(0.12F, (s.bite + pt) / 20.0F * 1.4F), 1.0F);
		} else {
			// la gueule s'ouvre en vol, de plus en plus grande en approchant de la cible
			pose.anim("jaw_open", Math.min(0.4F, 0.15F + t * 0.04F), 1.0F).anim("fly", time, 1.0F);
		}
		float glow = biting ? 1.9F + 0.5F * (s.bite + pt) / s.biteLen : 1.75F;
		m.draw(ps, v.col, pose, v.light(at.x, at.y, at.z), 0xFFFFFFFF, glow, time);
	}

	private static void meteor(MagmaParticles.View v, Shot s, float pt, float time) {
		PoseStack ps = v.ps;
		float k = meteorScale(s, pt);
		float sc = s.scale * k;
		Vec3 d = s.vel.lengthSqr() > 1.0E-6 ? s.vel : new Vec3(0, -1, 0);
		ps.rotate(facing(d));
		if (s.age < 12) {
			// montée : c'est encore un poing de magma lancé vers le ciel
			float f = 0.45F * s.scale;
			ps.scale(f, f, f);
			MaguModel m = MaguModel.get(MaguModel.FIST);
			m.draw(ps, v.col, m.pose().hidePrefix("frag").hide("drips").anim("idle", time, 1.0F), 0xF000F0, 0xFFFFFFFF, 1.3F, time);
			return;
		}
		// chute : un sur deux est un poing de magma géant (poing vers le bas), l'autre un rocher en fusion ; lente rotation
		ps.rotate(Axis.ZP.rotationDegrees((s.age + pt) * 7.0F * ((s.id & 2) == 0 ? 1 : -1)));
		if ((s.id & 1) == 0) {
			float f = 0.75F * sc;
			ps.scale(f, f, f);
			MaguModel m = MaguModel.get(MaguModel.FIST);
			m.draw(ps, v.col, m.pose().hide("drips").anim("idle", time, 1.0F), 0xF000F0, 0xFFFFFFFF, 1.6F, time);
			return;
		}
		ps.scale(sc * 2.2F, sc * 2.2F, sc * 2.2F);
		MaguModel m = MaguModel.get(MaguModel.METEOR);
		m.draw(ps, v.col, m.pose().anim("spin", time + (s.seed & 15) * 0.1F, 1.0F), 0xF000F0, 0xFFFFFFFF, 1.6F, time);
	}

	private static void wreck(MagmaParticles.View v, Wreck w, float pt, float time) {
		PoseStack ps = v.ps;
		float t = w.age + pt;
		float k = t / w.life;
		int light = v.light(w.pos.x, w.pos.y + 0.5, w.pos.z);
		switch (w.obj) {
			case MaguFxPayload.OBJ_FIST -> {
				// le poing s'écrase : il se fissure (shatter), se tasse, puis éclate en fragments (wreckTick)
				ps.rotate(facing(w.dir));
				float squash = w.hit ? 1.0F - 0.25F * MaguAnim.sm(t / 4.0F) : 1.0F;
				float sc = w.scale * (1.0F - MaguAnim.sm((k - 0.45F) / 0.55F));
				if (sc < 0.02F) return;
				ps.translate(0, w.hit ? 0 : -0.6F * MaguAnim.sm(k) * w.scale, 0);
				ps.scale(sc, sc, sc * squash);
				MaguModel m = MaguModel.get(MaguModel.FIST);
				MaguModel.Pose pose = m.pose().anim("shatter", Math.min(0.25F, t / 20.0F * 1.2F), 1.0F);
				if (w.shattered) pose.hidePrefix("frag");
				float glow = w.hit ? 2.0F * (1.0F - k) + 0.3F : 1.2F * (1.0F - k);
				m.draw(ps, v.col, pose, light, 0xFFFFFFFF, glow, time);
			}
			case MaguFxPayload.OBJ_HOUND -> {
				// désintégration : la tête surchauffe, gonfle et se défait
				ps.rotate(facing(w.dir));
				float sc = w.scale * (1.0F + 0.25F * MaguAnim.sm(t / 3.0F)) * (1.0F - MaguAnim.sm((k - 0.4F) / 0.6F));
				if (sc < 0.02F) return;
				ps.scale(sc, sc, sc);
				MaguModel m = MaguModel.get(MaguModel.HOUND);
				MaguModel.Pose pose = m.pose().anim("jaw_open", 0.4F, 1.0F).anim("bite", 0.12F, 1.0F);
				int a = Math.round(255 * (1.0F - MaguAnim.sm((k - 0.5F) / 0.5F)));
				m.draw(ps, v.col, pose, light, a << 24 | 0xFFFFFF, 2.2F * (1.0F - k * 0.6F), time);
			}
			default -> {
				// météore : à moitié enfoncé dans le sol, refroidit lentement puis s'effrite
				float sc = w.scale * 1.5F * (1.0F - MaguAnim.sm((k - 0.8F) / 0.2F));
				if (sc < 0.02F) return;
				ps.translate(0, -0.35F * sc, 0);
				ps.rotate(Axis.YP.rotation((w.seed & 255) * 0.1F));
				ps.rotate(Axis.XP.rotationDegrees(-25));
				ps.scale(sc, sc, sc);
				MaguModel m = MaguModel.get(MaguModel.METEOR);
				float glow = 1.4F * (1.0F - MaguAnim.sm(k / 0.75F)) + 0.05F;
				m.draw(ps, v.col, m.pose().hide("trail"), light, 0xFFFFFFFF, glow, time);
			}
		}
	}

	/** Flaque : plaque irrégulière qui bout puis refroidit (bords d'abord, cœur en dernier). */
	private static void puddle(MagmaParticles.View v, Puddle p, float pt, float time) {
		float t = p.age + pt;
		float k = t / p.life;
		if (p.fire) {
			k = Math.max(0.0F, (k - 0.45F) / 0.55F);   // la lave en feu reste en fusion près de la moitié de sa vie avant de refroidir
		}
		if (p.pos.distanceToSqr(v.cam) > 96 * 96) return;
		PoseStack ps = v.ps;
		ps.pushPose();
		ps.translate(p.pos.x - v.cam.x, p.pos.y - v.cam.y, p.pos.z - v.cam.z);
		ps.rotate(Axis.YP.rotation(p.rot));
		float spread = 0.55F + 0.45F * MaguAnim.sm(t / 6.0F);
		float s = p.r / 1.31F * spread;
		// en fin de vie la croûte s'efface (elle laisse une brûlure : tick)
		float fade = 1.0F - MaguAnim.sm((t - p.life) / 20.0F);
		ps.scale(s, 1.0F, s);
		MaguModel m = MaguModel.get(MaguModel.PUDDLE);
		MaguModel.Pose base = m.pose();
		float boil = 1.0F - MaguAnim.sm((k - 0.35F) / 0.35F);
		base.anim("boil", time + (p.seed & 7) * 0.2F, 1.0F);
		if (boil < 0.98F) {
			base.scale("bubbles", Math.max(0.001F, boil));
		}
		int light = v.light(p.pos.x, p.pos.y + 0.3, p.pos.z);
		int dark = Math.round(255 * (1.0F - 0.35F * MaguAnim.sm(k)));
		m.drawDiffuse(ps, v.col, base, light, Math.round(255 * fade) << 24 | dark << 16 | dark << 8 | dark);
		// refroidissement : chaque anneau a son propre moment
		String[] rings = {"rim", "outer", "inner", "core", "bubbles"};
		float[] at = {0.3F, 0.45F, 0.6F, 0.78F, 0.5F};
		for (int i = 0; i < rings.length; i++) {
			float g = (1.0F - MaguAnim.sm((k - at[i]) / 0.22F)) * (1.15F + 0.15F * Mth.sin(time * 3 + i)) * fade;
			if (g < 0.02F) continue;
			MaguModel.Pose pose = m.pose().anim("boil", time + (p.seed & 7) * 0.2F, 1.0F);
			if (boil < 0.98F) pose.scale("bubbles", Math.max(0.001F, boil));
			for (String o : rings) {
				if (!o.equals(rings[i])) pose.hide(o);
			}
			m.drawGlow(ps, v.col, pose, g, time + i * 0.37F);
		}
		ps.popPose();
	}

	/**
	 * Ciel assombri du Ryusei Kazan : voûte de fumée volcanique au-dessus de la zone, éclairée par en dessous d'une lueur
	 * rouge sombre qui palpite.
	 */
	/** Repère d'un quad horizontal (la voûte est une couche de nuages vue d'en dessous, pas un mur de fumée). */
	private static final Vector3f FLAT_X = new Vector3f(1, 0, 0), FLAT_Z = new Vector3f(0, 0, 1);

	/**
	 * Voûte volcanique du Ryusei Kazan (version 2, demande du joueur : nuages plus gros, sur une plus grande zone) : 180
	 * bouffées de fumée sur un disque de 1,7 x le rayon de la pluie, en deux couches épaisses ; elle se forme depuis le
	 * centre vers l'extérieur, roule lentement ; des bouffées face caméra lui donnent du volume vue de côté ; dessous, une
	 * lueur rouge qui palpite (la lave éclaire les nuages).
	 */
	private static void sky(MagmaParticles.View v, Sky s, float pt) {
		float t = s.age + pt;
		float out = 1.0F - MaguAnim.sm((t - (s.life - 60)) / 60.0F);
		if (out <= 0.01F) return;
		float y = (float) (s.center.y + s.apex + 5);
		float big = s.radius * 1.7F;
		RandomSource r = RandomSource.create(s.center.hashCode());
		int n = 180;
		float[][] pts = new float[n][7];
		for (int i = 0; i < n; i++) {
			// spirale : couverture régulière du disque ; chaque bouffée apparaît quand le front de la voûte l'atteint
			float a = i * 2.39996F, d = (float) Math.sqrt((i + 0.5F) / n) * big;
			float appear = MaguAnim.sm((t - 4.0F - d / big * 26.0F) / 14.0F);
			float edge = 1.0F - 0.45F * MaguAnim.sm((d / big - 0.8F) / 0.2F);
			boolean low = i % 3 == 0;
			float drift = t * 0.012F;
			pts[i][0] = (float) (s.center.x + Math.cos(a + drift * 0.05F) * d + (r.nextFloat() - 0.5F) * 5);
			pts[i][1] = y + (low ? -2.2F : 1.2F) + (r.nextFloat() - 0.5F) * 2.5F + Mth.sin(t * 0.03F + i) * 0.5F;
			pts[i][2] = (float) (s.center.z + Math.sin(a + drift * 0.05F) * d + (r.nextFloat() - 0.5F) * 5);
			pts[i][3] = (9.0F + r.nextFloat() * 7.0F) * (0.45F + 0.55F * appear) * edge;
			pts[i][4] = r.nextFloat() * 6.28F + t * 0.004F * (i % 2 == 0 ? 1 : -1);
			pts[i][5] = appear * out * edge;
			pts[i][6] = low ? 1 : 0;
		}
		int frameSeed = r.nextInt();
		v.col.submitCustomGeometry(v.ps, RenderTypes.entityTranslucent(MagmaParticles.SMOKE_TEX), (pose, vc) -> {
			for (int i = 0; i < n; i++) {
				float[] q = pts[i];
				if (q[5] <= 0.01F) continue;
				int f = Math.floorMod(frameSeed + i, 4);
				float x = (float) (q[0] - v.cam.x), yy = (float) (q[1] - v.cam.y), z = (float) (q[2] - v.cam.z);
				MagmaParticles.quadAt(vc, pose, FLAT_X, FLAT_Z, x, yy, z, q[3], q[4], MagmaParticles.argb(0.92F * q[5], 0xFFFFFF), q[6] > 0.5F ? 0x300030 : 0x600060,
						f * 0.25F, 0, f * 0.25F + 0.25F, 1);
				// volume : une bouffée sur deux est aussi dessinée face caméra, un peu plus bas (épaisseur vue de côté)
				if (i % 2 == 0) {
					MagmaParticles.quadAt(vc, pose, v.right, v.up, x, yy - 1.5F, z, q[3] * 0.62F, q[4] * 0.5F, MagmaParticles.argb(0.85F * q[5], 0xFFFFFF),
							0x400040, f * 0.25F, 0, f * 0.25F + 0.25F, 1);
				}
			}
		});
		v.col.submitCustomGeometry(v.ps, RenderTypes.eyes(MagmaParticles.GLOW_TEX), (pose, vc) -> {
			for (int i = 0; i < n; i += 2) {
				float[] q = pts[i];
				if (q[5] <= 0.01F) continue;
				float pulse = 0.55F + 0.45F * Mth.sin(t * 0.15F + i * 1.7F);
				int c = MagmaParticles.lerpColor(MagmaParticles.DARK, MagmaParticles.RED, 0.5F + 0.5F * Mth.sin(t * 0.07F + i));
				MagmaParticles.quadAt(vc, pose, FLAT_X, FLAT_Z, (float) (q[0] - v.cam.x), (float) (q[1] - v.cam.y - 3.4F), (float) (q[2] - v.cam.z),
						q[3] * 1.05F, 0, MagmaParticles.tint(0.42F * q[5] * pulse, c), 0xF000F0, 0, 0, 1, 1);
			}
		});
	}

	/**
	 * Flammes sur la lave en feu du Ryusei Kazan (planche de flammes animée du Mera, sprites axiaux face caméra) et lueur
	 * orange au ras du sol : la zone tombée brûle. Purement visuel (aucun bloc de feu), la brûlure est gérée par le serveur.
	 */
	private static void fires(MagmaParticles.View v, float pt, float time) {
		boolean any = false;
		for (Puddle p : PUDDLES) {
			if (p.fire) {
				any = true;
				break;
			}
		}
		if (!any) return;
		Vector3f up = new Vector3f(0, 1, 0);
		v.col.submitCustomGeometry(v.ps, FlameMesh.type(FlameMesh.SHEET), (pose, vc) -> {
			for (Puddle p : PUDDLES) {
				if (!p.fire || p.pos.distanceToSqr(v.cam) > 120 * 120) continue;
				float f = fireStrength(p, pt);
				if (f < 0.03F) continue;
				float size = Mth.clamp(p.r / 2.4F, 0.55F, 1.3F);
				int n = Math.max(2, Math.round(p.r * 2.4F));
				for (int i = 0; i < n; i++) {
					float h1 = FlameMesh.hash(p.seed * 31 + i * 7), h2 = FlameMesh.hash(p.seed * 17 + i * 13 + 1), h3 = FlameMesh.hash(p.seed + i * 29 + 5);
					double a = h1 * Mth.TWO_PI + p.rot, d = i == 0 ? 0.0 : Math.sqrt(h2) * p.r * 0.85;
					float x = (float) (p.pos.x + Math.cos(a) * d - v.cam.x), y = (float) (p.pos.y - v.cam.y) - 0.05F;
					float z = (float) (p.pos.z + Math.sin(a) * d - v.cam.z);
					float flick = 0.82F + 0.18F * Mth.sin(time * (7.0F + h3 * 5.0F) + i * 1.7F);
					float hgt = (1.0F + 1.4F * h3) * (1.0F - 0.4F * (float) (d / p.r)) * size * f * flick;
					if (hgt < 0.08F) continue;
					int frame = (int) (time * 12.0F + h1 * 8.0F);
					FlameMesh.sprite(vc, pose, new Vector3f(x, y, z), up, hgt, hgt * 0.62F, FlameMesh.argb(0.95F * Math.min(1.0F, f * 1.5F), 0xFFFFFF), frame,
							h2 > 0.5F);
				}
			}
		});
		v.col.submitCustomGeometry(v.ps, RenderTypes.eyes(MagmaParticles.GLOW_TEX), (pose, vc) -> {
			for (Puddle p : PUDDLES) {
				if (!p.fire || p.pos.distanceToSqr(v.cam) > 120 * 120) continue;
				float f = fireStrength(p, pt);
				if (f < 0.03F) continue;
				float x = (float) (p.pos.x - v.cam.x), y = (float) (p.pos.y - v.cam.y), z = (float) (p.pos.z - v.cam.z);
				float flick = 0.85F + 0.15F * Mth.sin(time * 9.0F + p.seed);
				MagmaParticles.quadAt(vc, pose, FLAT_X, FLAT_Z, x, y + 0.1F, z, p.r * 1.6F, 0, MagmaParticles.tint(0.4F * f * flick, MagmaParticles.ORANGE), 0xF000F0,
						0, 0, 1, 1);
				MagmaParticles.quadAt(vc, pose, v.right, v.up, x, y + 0.9F, z, p.r * 1.1F, 0, MagmaParticles.tint(0.22F * f * flick, MagmaParticles.ORANGE),
						0xF000F0, 0, 0, 1, 1);
			}
		});
	}

	/** Halo lumineux autour d'un objet en fusion (position relative à la caméra). */
	private static void halo(MagmaParticles.View v, float x, float y, float z, float size, float a) {
		v.col.submitCustomGeometry(v.ps, RenderTypes.eyes(MagmaParticles.GLOW_TEX), (pose, vc) ->
				MagmaParticles.quadAt(vc, pose, v.right, v.up, x, y, z, size, 0, MagmaParticles.tint(a, MagmaParticles.ORANGE), 0xF000F0, 0, 0, 1, 1));
	}
}
