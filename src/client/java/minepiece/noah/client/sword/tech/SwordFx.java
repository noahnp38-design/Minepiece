package minepiece.noah.client.sword.tech;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import minepiece.noah.client.cinematic.CameraShake;
import minepiece.noah.client.haki.lightning.HakiLightningRenderer;
import minepiece.noah.sword.tech.TechDef;
import minepiece.noah.sword.tech.TechNet;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Moteur des effets visuels des techniques d'épéiste. Chaque technique décrit ses effets dans sa fiche
 * (assets/minepiece/sword_tech/&lt;id&gt;.json, tableau "fx") : un effet par entrée, déclenché au tick "tick" de la
 * technique (répété "repeat" fois tous les "every" ticks, avec des pas d'angle ou de position), ou actif sur une fenêtre
 * "from".."to". Types (paramètres principaux, valeurs par défaut dans le code) :
 * <pre>
 *  slash    croissant tracé : at, forward, side, height, yaw, pitch, roll, radius, from_deg, to_deg, width, sweep, hold, life
 *  cross    deux croissants en X (angle, stagger) ; mêmes paramètres
 *  ring     onde de choc au sol : radius, wall, life, style (dust)
 *  compress air comprimé qui suit le joueur : radius, life
 *  tornado  tornade tranchante : r0, r1, height, spin, life, follow
 *  spirit   silhouette d'animal : animal, size, life, drift
 *  dragon   dragon spectral : path (spiral / forward), radius, height, size, life
 *  sparks / embers / flames / dust / debris : count, radius, speed (debris : size, taille des éclats, 1 par défaut)
 *  fissure  sol fendu : length, width, grow, life, glow
 *  bolts    éclairs de Haki (noirs et rouges) : count, length
 *  flash    éclat lumineux ; impact_frame : image d'impact à l'écran ; shake : secousse de la caméra
 *  trail    traînée des VRAIES lames (fenêtre from..to, sword, length, width, texture : chemin sous textures/fx/sword) ;
 *           afterimage : images fantômes du corps ;
 *  dash     lignes de vent pendant une course ; blade : aspect des lames d'air du tir "shot" (style, spirit)
 * </pre>
 * Effets propres au Sanzen Sekai : entrées "sz_..." (FxSanzen).
 * Positions "at" : feet, chest, eye, blade (pointe du sabre "sword"), ground. Condition "haki" : armament, king, any,
 * none. Teinte "style" : wind, steel, fire, blue_fire, haki, king, dust, dark, gold (le Haki de l'armement noircit le vent).
 */
public final class SwordFx {
	private SwordFx() {}

	static final List<FxEffects.Effect> EFFECTS = new ArrayList<>();
	private static final Map<Integer, Timeline> TIMELINES = new HashMap<>();
	private static final Map<Integer, Trail[]> TRAILS = new HashMap<>();
	private static final Map<Integer, List<double[]>> GHOSTS = new HashMap<>();
	private static final int MAX_EFFECTS = 320;

	/** Technique en cours sur une entité : ses effets restants et ses fenêtres. */
	static final class Timeline {
		final TechClient.Active a;
		final List<JsonObject> specs = new ArrayList<>();
		int last;

		Timeline(TechClient.Active a) {
			this.a = a;
			if (a.def().fx() != null) {
				for (JsonElement e : a.def().fx()) if (e.isJsonObject()) this.specs.add(e.getAsJsonObject());
			}
			this.last = a.entry() - 1;
		}

		int age(double now) {
			return (int) Math.floor(now - this.a.start());
		}
	}

	/** Positions récentes d'une lame (garde, pointe) dans le monde, notées à chaque image par SwordGearLayer. */
	static final class Trail {
		final ArrayDeque<double[]> samples = new ArrayDeque<>();
	}

	public static void init() {
		LevelRenderEvents.COLLECT_SUBMITS.register(SwordFx::render);
		ClientTickEvents.END_CLIENT_TICK.register(SwordFx::tick);
		ImpactFrame.init();
	}

	static void add(FxEffects.Effect e) {
		if (EFFECTS.size() >= MAX_EFFECTS) EFFECTS.remove(0);
		EFFECTS.add(e);
	}

	public static void play(TechClient.Active a) {
		TIMELINES.put(a.entity(), new Timeline(a));
		GHOSTS.remove(a.entity());
	}

	public static void stop(int entity) {
		TIMELINES.remove(entity);
	}

	public static void clear() {
		EFFECTS.clear();
		TIMELINES.clear();
		TRAILS.clear();
		GHOSTS.clear();
		FxBlades.clear();
		FxParticles.clear();
		ImpactFrame.clear();
	}

	public static void blade(TechNet.BladePayload p) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level != null) FxBlades.spawn(level, p);
	}

	public static void bladeEnd(TechNet.BladeEndPayload p) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level != null) FxBlades.end(level, p);
	}

	// ------------------------------------------------------------------ événements du serveur (coups portés)

	public static void event(TechNet.FxPayload p) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) return;
		double now = level.getGameTime();
		Vec3 at = new Vec3(p.x(), p.y(), p.z());
		Vector3f dir = new Vector3f(p.dx(), p.dy(), p.dz());
		if (dir.lengthSquared() < 1e-6F) dir.set(0, 0, 1);
		dir.normalize();
		FxStyle st = FxStyle.WIND.withHaki(p.flags());
		RandomSource r = RandomSource.create(Double.doubleToLongBits(p.x() * 31 + p.z() * 17 + p.y()) ^ (long) now);
		float h = Math.max(0.6F, p.size());
		FxEffects.Basis b = FxEffects.Basis.of(at, (float) (Mth.atan2(-dir.x, dir.z) * Mth.RAD_TO_DEG));
		switch (p.kind()) {
			case "hit" -> {
				float roll = -60 + r.nextFloat() * 120;
				add(FxEffects.Slash.in(now, b.moved(at), -0.5F * h, 0, 0, 0, 0, roll, 0.75F * h, -70, 70, 0.22F * h, 1, 1, 5, st));
				add(new FxEffects.Flash(now, at, 0.55F * h, 4, st.glow));
				FxParticles.sparks(at, new Vector3f(dir).add(0, 0.3F, 0), 6, 0.35F, 0.7F, r);
			}
			case "blade_hit" -> {
				add(new FxEffects.Flash(now, at, 0.8F * h, 5, st.glow));
				FxParticles.sparks(at, dir, 10, 0.45F, 0.6F, r);
			}
			case "mark" -> add(new FxEffects.Mark(now, at, dir, h, 40, st));
			case "delayed_cut" -> {
				EFFECTS.removeIf(e -> e instanceof FxEffects.Mark m && m.c.distanceToSqr(at) < 4.0);
				add(FxEffects.Slash.in(now, b.moved(at), -0.6F * h, 0, 0, 0, 0, 45, 0.9F * h, -75, 75, 0.3F * h, 1, 2, 7, st));
				add(FxEffects.Slash.in(now, b.moved(at), -0.6F * h, 0, 0, 0, 0, -45, 0.9F * h, -75, 75, 0.3F * h, 1, 2, 7, st));
				add(new FxEffects.Flash(now, at, 1.1F * h, 6, st.glow));
				FxParticles.sparks(at, new Vector3f(0, 1, 0), 14, 0.4F, 1.0F, r);
				shake(mc, at, 1.2F, 5, 14);
			}
			case "parry" -> {
				add(new FxEffects.Flash(now, at, 1.2F, 5, 0xFFF4C8));
				FxParticles.sparks(at, dir, 22, 0.5F, 0.8F, r);
				shake(mc, at, 1.0F, 4, 12);
			}
			case "flame_cut" -> {
				add(new FxEffects.Flash(now, at, 0.9F, 5, FxStyle.FIRE.glow));
				FxParticles.flames(at, 0.5F, 5, 0.5F, FxStyle.FIRE.glow, r);
				FxParticles.embers(at, 0.6F, 8, FxStyle.FIRE.glow, r);
			}
			default -> {}
		}
	}

	// ------------------------------------------------------------------ déroulement

	private static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null) {
			if (!EFFECTS.isEmpty() || !TIMELINES.isEmpty()) clear();
			return;
		}
		if (mc.isPaused() || !level.tickRateManager().runsNormally()) return;   // monde figé : les effets attendent aussi
		double now = level.getGameTime();
		Iterator<Map.Entry<Integer, Timeline>> it = TIMELINES.entrySet().iterator();
		while (it.hasNext()) {
			Timeline tl = it.next().getValue();
			int age = tl.age(now);
			if (age > tl.a.def().duration() + 40) {
				it.remove();
				continue;
			}
			Entity e = level.getEntity(tl.a.entity());
			for (int t = tl.last + 1; t <= age; t++) {
				for (JsonObject o : tl.specs) fireAt(level, e, tl, o, t, now);
			}
			tl.last = Math.max(tl.last, age);
			if (e != null) windows(level, e, tl, age, now);
		}
		for (FxEffects.Effect e : EFFECTS) e.tick(level, now);
		EFFECTS.removeIf(e -> !e.alive(now));
		FxParticles.tick(level);
		FxBlades.tick(level);
		for (List<double[]> g : GHOSTS.values()) g.removeIf(q -> now - q[0] > q[4]);
		GHOSTS.values().removeIf(List::isEmpty);
		TRAILS.entrySet().removeIf(en -> {
			for (Trail t : en.getValue()) {
				if (t != null && !t.samples.isEmpty() && now - t.samples.peekLast()[0] < 20) return false;
			}
			return true;
		});
	}

	/** Déclenche les entrées dont le tick (ou une répétition) tombe sur t. */
	private static void fireAt(ClientLevel level, Entity e, Timeline tl, JsonObject o, int t, double now) {
		if (!o.has("tick")) return;
		int tick = o.get("tick").getAsInt();
		int repeat = Math.max(1, (int) num(o, "repeat", 1)), every = Math.max(1, (int) num(o, "every", 1));
		int rel = t - tick;
		if (rel < 0 || rel % every != 0 || rel / every >= repeat) return;
		if (!hakiOk(o, tl.a.flags())) return;
		if (e == null) return;
		fire(level, e, tl, o, rel / every, now);
	}

	static boolean hakiOk(JsonObject o, int flags) {
		String h = str(o, "haki", null);
		if (h == null) return true;
		boolean arm = (flags & TechNet.F_ARMAMENT) != 0, king = (flags & TechNet.F_KING) != 0;
		return switch (h) {
			case "armament" -> arm;
			case "king" -> king;
			case "any" -> arm || king;
			case "none" -> !arm && !king;
			default -> true;
		};
	}

	private static void fire(ClientLevel level, Entity e, Timeline tl, JsonObject o, int rep, double now) {
		Minecraft mc = Minecraft.getInstance();
		TechClient.Active a = tl.a;
		int flags = a.flags();
		FxEffects.Basis basis = FxEffects.Basis.of(e.position(), a.yaw());
		RandomSource r = RandomSource.create(a.seed() * 131L + o.hashCode() * 7L + rep);
		String type = str(o, "type", "");
		FxStyle st = FxStyle.of(str(o, "style", defaultStyle(type)), flags);
		float fwd = num(o, "forward", 0) + rep * num(o, "forward_step", 0);
		float side = num(o, "side", 0) + rep * num(o, "side_step", 0);
		boolean feet = "feet".equals(str(o, "at", "feet"));
		float up = num(o, "height", feet && (type.equals("slash") || type.equals("cross")) ? 1.1F : 0) + rep * num(o, "height_step", 0);
		Vec3 base = anchor(e, a, o, basis);
		FxEffects.Basis b = basis.moved(base);
		switch (type) {
			case "slash", "cross" -> {
				float yaw = num(o, "yaw", 0) + rep * num(o, "yaw_step", 0), pitch = num(o, "pitch", 0) + rep * num(o, "pitch_step", 0);
				float roll = num(o, "roll", 0) + rep * num(o, "roll_step", 0);
				float radius = num(o, "radius", 2.2F), from = num(o, "from_deg", -80), to = num(o, "to_deg", 80), width = num(o, "width", 0.55F);
				float sweep = num(o, "sweep", 2), hold = num(o, "hold", 2), life = num(o, "life", 9);
				if (type.equals("slash")) {
					add(FxEffects.Slash.in(now, b, fwd, side, up, yaw, pitch, roll, radius, from, to, width, sweep, hold, life, st));
				} else {
					float ang = num(o, "angle", 45), stagger = num(o, "stagger", 1);
					add(FxEffects.Slash.in(now, b, fwd, side, up, yaw, pitch, roll + ang, radius, from, to, width, sweep, hold, life, st));
					add(FxEffects.Slash.in(now + stagger, b, fwd, side, up, yaw, pitch, roll - ang, radius, to, from, width, sweep, hold, life, st));
				}
				if ((flags & TechNet.F_KING) != 0) {
					for (int k = 0; k < 2; k++) {
						Vec3 p = b.turned(yaw).at(fwd + radius * 0.8F, side + (k * 2 - 1) * radius * 0.5F, up);
						HakiLightningRenderer.between(p, p.add((r.nextFloat() - 0.5) * 2.5, (r.nextFloat() - 0.2) * 1.5, (r.nextFloat() - 0.5) * 2.5), 0.07F,
								6, 1.5F, 3, 0.9F, a.seed() + rep * 17 + k);
					}
				}
			}
			case "ring" -> {
				Vec3 g = ground(level, b.at(fwd, side, 0));
				add(new FxEffects.Ring(now, g, num(o, "radius", 4), num(o, "wall", 0.8F), num(o, "life", 14), FxStyle.of(str(o, "style", "dust"), 0)));
			}
			case "compress" -> add(new FxEffects.Compress(now, follow(e, a, o, fwd, side, up), num(o, "radius", 1.8F), num(o, "life", 8), st,
					a.seed() + rep));
			case "tornado" -> {
				FxEffects.Pos at = bool(o, "follow", true) ? follow(e, a, o, fwd, side, up) : FxEffects.Pos.fixed(b.at(fwd, side, up));
				add(new FxEffects.Tornado(now, at, num(o, "r0", 0.5F), num(o, "r1", 2.2F), num(o, "height", 4), num(o, "spin", 0.45F),
						num(o, "life", 24), st));
			}
			case "spirit" -> {
				float drift = num(o, "drift", 0.08F);
				Vec3 dv = new Vec3(basis.f().x * drift, num(o, "rise", 0), basis.f().z * drift);
				FxEffects.Pos at = bool(o, "follow", false) ? follow(e, a, o, fwd, side, up) : FxEffects.Pos.fixed(b.at(fwd, side, up));
				add(new FxEffects.Spirit(now, at, str(o, "animal", "lion"), num(o, "size", 3), dv, num(o, "life", 14), st));
			}
			case "dragon" -> {
				boolean spiral = !"forward".equals(str(o, "path", "spiral"));
				FxEffects.Pos at = spiral ? follow(e, a, o, fwd, side, 0) : FxEffects.Pos.fixed(b.at(fwd, side, 0));
				add(new FxEffects.Dragon(now, at, basis, spiral, num(o, "radius", 2.5F), num(o, "height", 4), num(o, "size", 1.4F), num(o, "life", 20), st));
			}
			case "sparks" -> {
				Vector3f dir = new Vector3f(basis.f()).add(0, num(o, "lift", 0.3F), 0);
				FxParticles.sparks(b.at(fwd, side, up), dir, (int) num(o, "count", 12), num(o, "speed", 0.35F), num(o, "spread", 0.6F), r);
			}
			case "embers" -> FxParticles.embers(b.at(fwd, side, up), num(o, "radius", 0.8F), (int) num(o, "count", 10), st.glow, r);
			case "flames" -> FxParticles.flames(b.at(fwd, side, up), num(o, "radius", 0.6F), (int) num(o, "count", 8), num(o, "size", 0.6F), st.glow, r);
			case "dust" -> FxParticles.dust(level, ground(level, b.at(fwd, side, 0)), num(o, "radius", 1.5F), (int) num(o, "count", 10),
					num(o, "speed", 0.12F), r);
			case "debris" -> FxParticles.debris(level, ground(level, b.at(fwd, side, 0)), num(o, "radius", 1.2F), (int) num(o, "count", 8),
					num(o, "speed", 0.15F), num(o, "size", 1.0F), r);
			case "fissure" -> {
				FxEffects.Basis t = b.turned(num(o, "yaw", 0) + rep * num(o, "yaw_step", 0));
				Vec3 start = ground(level, t.at(fwd == 0 ? 0.8F : fwd, side, 0));
				List<Vec3> pts = FxEffects.Fissure.trace(level, start, t.f(), num(o, "length", 8), a.seed() + rep * 3L);
				String glow = str(o, "glow", (flags & (TechNet.F_ARMAMENT | TechNet.F_KING)) != 0 ? "haki" : null);
				add(new FxEffects.Fissure(now, pts, num(o, "width", 0.7F), num(o, "grow", 6), num(o, "life", 70),
						glow == null ? null : FxStyle.of(glow, flags)));
			}
			case "bolts" -> {
				int n = (int) num(o, "count", 3);
				float len = num(o, "length", 2.5F);
				Vec3 p = b.at(fwd, side, up);
				for (int k = 0; k < n; k++) {
					Vec3 d = new Vec3(r.nextFloat() - 0.5, r.nextFloat() * 0.8 - 0.2, r.nextFloat() - 0.5).normalize().scale(len);
					HakiLightningRenderer.between(p, p.add(d), 0.07F, 6, 1.5F, 3, 0.9F, a.seed() + rep * 31 + k);
				}
			}
			case "flash" -> add(new FxEffects.Flash(now, b.at(fwd, side, up), num(o, "size", 1.5F), num(o, "life", 5), st.glow));
			case "impact_frame" -> {
				if (mc.player != null && mc.player.position().distanceTo(e.position()) < num(o, "radius", 24)) {
					ImpactFrame.trigger(num(o, "strength", 0.6F), bool(o, "lines", true), st.dark() ? 0x000000 : 0xFFFFFF);
				}
			}
			case "shake" -> shake(mc, e.position(), num(o, "strength", 1.5F), (int) num(o, "ticks", 6), num(o, "radius", 20));
			default -> {
				if (type.startsWith("sz_")) FxSanzen.fire(level, e, a, o, type, rep, now, r);
			}
		}
	}

	/** Fenêtres actives : images fantômes, lignes de vent. */
	private static void windows(ClientLevel level, Entity e, Timeline tl, int age, double now) {
		for (JsonObject o : tl.specs) {
			String type = str(o, "type", "");
			if (!o.has("from") || !o.has("to") || !hakiOk(o, tl.a.flags())) continue;
			int from = (int) num(o, "from", 0), to = (int) num(o, "to", 0);
			if (age < from || age > to) continue;
			switch (type) {
				case "afterimage" -> {
					int every = Math.max(1, (int) num(o, "every", 2));
					if ((age - from) % every == 0) {
						FxStyle st = FxStyle.of(str(o, "style", "wind"), tl.a.flags());
						GHOSTS.computeIfAbsent(e.getId(), k -> new ArrayList<>())
								.add(new double[] {now, e.getX(), e.getY(), e.getZ(), num(o, "life", 8), st.glow});
					}
				}
				case "dash" -> {
					Vec3 v = e.getDeltaMovement();
					Vector3f back = v.lengthSqr() > 1e-4 ? new Vector3f((float) -v.x, (float) -v.y, (float) -v.z).normalize()
							: new Vector3f(FxEffects.Basis.of(e.position(), tl.a.yaw()).f()).negate();
					FxStyle st = FxStyle.of(str(o, "style", "wind"), tl.a.flags());
					FxParticles.wind(e.position(), back, (int) num(o, "count", 3), st.dark() ? st.glow : 0xE8F6FF,
							RandomSource.create(tl.a.seed() + age));
				}
				default -> {}
			}
		}
	}

	// ------------------------------------------------------------------ positions

	private static String defaultStyle(String type) {
		return switch (type) {
			case "embers", "flames" -> "fire";
			case "ring", "dust" -> "dust";
			default -> "wind";
		};
	}

	private static Vec3 anchor(Entity e, TechClient.Active a, JsonObject o, FxEffects.Basis basis) {
		return switch (str(o, "at", "feet")) {
			case "chest" -> e.position().add(0, 1.1, 0);
			case "eye" -> e.position().add(0, e.getEyeHeight(), 0);
			case "blade" -> {
				Vec3 tip = tip(e.getId(), (int) num(o, "sword", 0));
				yield tip != null ? tip : basis.at(1.2F, 0, 1.1F);
			}
			default -> e.position();
		};
	}

	/** Position qui suit l'entité (interpolée) avec les décalages de l'entrée dans le repère de la technique. */
	private static FxEffects.Pos follow(Entity e, TechClient.Active a, JsonObject o, float fwd, float side, float up) {
		String at = str(o, "at", "feet");
		int sword = (int) num(o, "sword", 0);
		float yaw = a.yaw();
		return partial -> {
			if ("blade".equals(at)) {
				Vec3 tip = tip(e.getId(), sword);
				if (tip != null) return tip;
			}
			Vec3 p = e.getPosition(partial);
			if ("chest".equals(at)) p = p.add(0, 1.1, 0);
			else if ("eye".equals(at)) p = p.add(0, e.getEyeHeight(), 0);
			return FxEffects.Basis.of(p, yaw).at(fwd, side, up);
		};
	}

	private static Vec3 ground(ClientLevel level, Vec3 p) {
		Double y = FxEffects.Fissure.groundY(level, p.x, p.y, p.z);
		return y == null ? p : new Vec3(p.x, y, p.z);
	}

	private static void shake(Minecraft mc, Vec3 at, float strength, int ticks, float radius) {
		if (mc.player == null) return;
		double d = mc.player.position().distanceTo(at);
		if (d > radius) return;
		CameraShake.shake(strength * (float) (1.0 - d / radius), ticks);
	}

	// ------------------------------------------------------------------ traînées des vraies lames

	/** Appelé par SwordGearLayer à chaque image : garde et pointe de la lame k (monde). */
	public static void record(int entity, int sword, Vec3 base, Vec3 tip, double time) {
		if (sword < 0 || sword > 2) return;
		Trail[] t = TRAILS.computeIfAbsent(entity, k -> new Trail[3]);
		if (t[sword] == null) t[sword] = new Trail();
		ArrayDeque<double[]> s = t[sword].samples;
		if (!s.isEmpty() && time - s.peekLast()[0] < 0.05) return;
		s.addLast(new double[] {time, base.x, base.y, base.z, tip.x, tip.y, tip.z});
		while (s.size() > 160 || (!s.isEmpty() && time - s.peekFirst()[0] > 14)) s.removeFirst();
	}

	/** Dernière pointe connue de la lame k (pour les effets placés « au sabre »). */
	static Vec3 tip(int entity, int sword) {
		Trail[] t = TRAILS.get(entity);
		if (t == null || sword < 0 || sword > 2 || t[sword] == null || t[sword].samples.isEmpty()) return null;
		double[] q = t[sword].samples.peekLast();
		return new Vec3(q[4], q[5], q[6]);
	}

	private static void drawTrails(FxDraw d) {
		for (Timeline tl : TIMELINES.values()) {
			Trail[] trails = TRAILS.get(tl.a.entity());
			if (trails == null) continue;
			double age = d.now - tl.a.start();
			for (JsonObject o : tl.specs) {
				if (!"trail".equals(str(o, "type", "")) || !hakiOk(o, tl.a.flags())) continue;
				float from = num(o, "from", 0), to = num(o, "to", 0), len = num(o, "length", 3.5F);
				if (age < from || age > to + len) continue;
				FxStyle st = FxStyle.of(str(o, "style", "wind"), tl.a.flags());
				float wmul = num(o, "width", 1.0F);
				int sw = (int) num(o, "sword", -1);
				String tx = str(o, "texture", null);
				net.minecraft.resources.Identifier tex = tx == null ? FxDraw.TRAIL : FxDraw.tex(tx);
				for (int k = 0; k < 3; k++) {
					if ((sw >= 0 && k != sw) || trails[k] == null) continue;
					drawTrail(d, trails[k], tl.a.start() + from, tl.a.start() + to, len, st, wmul, tex);
				}
			}
		}
	}

	private static void drawTrail(FxDraw d, Trail t, double start, double end, float len, FxStyle st, float wmul, net.minecraft.resources.Identifier tex) {
		List<double[]> pts = new ArrayList<>();
		for (double[] q : t.samples) {
			if (q[0] < start - 0.01 || q[0] > end + 0.5 || d.now - q[0] > len) continue;
			pts.add(q);
		}
		if (pts.size() < 2) return;
		pts = dense(pts, 0.14F);
		int n = pts.size();
		List<Vector3f> base = new ArrayList<>(n), tip = new ArrayList<>(n);
		float[] alpha = new float[n];
		for (int i = 0; i < n; i++) {
			double[] q = pts.get(i);
			Vector3f b = new Vector3f((float) (q[1] - d.cam.x), (float) (q[2] - d.cam.y), (float) (q[3] - d.cam.z));
			Vector3f tp = new Vector3f((float) (q[4] - d.cam.x), (float) (q[5] - d.cam.y), (float) (q[6] - d.cam.z));
			base.add(new Vector3f(b).lerp(tp, 0.28F));
			tip.add(tp);
			alpha[i] = (float) Math.max(0, 1.0 - (d.now - q[0]) / len);
		}
		float[] fr = FxDraw.frame((int) (d.now * 2));
		int glow = st.glow, core = st.dark() ? st.glow : st.core;
		d.add(tex, (pose, vc) -> {
			for (int i = 0; i < n - 1; i++) {
				float u0 = i / (float) (n - 1), u1 = (i + 1) / (float) (n - 1);
				int c0 = FxDraw.argb(alpha[i] * 0.85F, glow), c1 = FxDraw.argb(alpha[i + 1] * 0.85F, glow);
				FxDraw.quad(vc, pose, base.get(i), base.get(i + 1), tip.get(i + 1), tip.get(i), c0, c1, c1, c0, u0, fr[0], u1, fr[1]);
			}
		});
		float[] w = new float[n];
		int[] col = new int[n];
		for (int i = 0; i < n; i++) {
			w[i] = 0.07F * wmul * alpha[i];
			col[i] = FxDraw.argb(alpha[i], core);
		}
		d.add(FxDraw.GLOW, (pose, vc) -> FxDraw.polyline(vc, pose, tip, w, col, 0.5F, 0.5F, 0, 1));
	}

	/**
	 * Échantillons resserrés (ordre chronologique) : entre deux images notées, la garde suit une Catmull-Rom et la lame
	 * tourne d'un arc (slerp de sa direction, longueur interpolée), par pas d'au plus {@code stepRad}. Sans cela une
	 * lame qui tourne vite entre deux images laisse une corde droite au lieu d'un arc.
	 */
	static List<double[]> dense(List<double[]> pts, float stepRad) {
		int n = pts.size();
		if (n < 2) return pts;
		List<double[]> out = new ArrayList<>(n * 4);
		for (int i = 0; i < n - 1; i++) {
			double[] p0 = pts.get(Math.max(0, i - 1)), a = pts.get(i), b = pts.get(i + 1), p3 = pts.get(Math.min(n - 1, i + 2));
			Vector3f da = bladeDir(a), db = bladeDir(b);
			float la = da.length(), lb = db.length();
			if (la < 1e-4F || lb < 1e-4F) {
				out.add(a);
				continue;
			}
			da.div(la);
			db.div(lb);
			float ang = da.angle(db);
			int m = Math.min(16, Math.max(1, (int) Math.ceil(ang / stepRad)));
			Quaternionf full = new Quaternionf().rotationTo(da, db);
			out.add(a);
			for (int j = 1; j < m; j++) {
				float s = j / (float) m;
				double[] q = new double[a.length];
				q[0] = a[0] + (b[0] - a[0]) * s;
				for (int c = 1; c <= 3; c++) q[c] = catmull(p0[c], a[c], b[c], p3[c], s);
				Vector3f dir = new Quaternionf().slerp(full, s).transform(new Vector3f(da)).mul(la + (lb - la) * s);
				q[4] = q[1] + dir.x;
				q[5] = q[2] + dir.y;
				q[6] = q[3] + dir.z;
				out.add(q);
			}
		}
		out.add(pts.get(n - 1));
		return out;
	}

	private static Vector3f bladeDir(double[] q) {
		return new Vector3f((float) (q[4] - q[1]), (float) (q[5] - q[2]), (float) (q[6] - q[3]));
	}

	private static double catmull(double p0, double p1, double p2, double p3, double s) {
		double s2 = s * s, s3 = s2 * s;
		return 0.5 * (2 * p1 + (p2 - p0) * s + (2 * p0 - 5 * p1 + 4 * p2 - p3) * s2 + (3 * p1 - p0 - 3 * p2 + p3) * s3);
	}

	// ------------------------------------------------------------------ images fantômes

	/** Images fantômes de l'entité : décalage (x y z) depuis sa position rendue, opacité, teinte. */
	public static List<float[]> ghosts(int entity, double x, double y, double z, double now) {
		List<double[]> g = GHOSTS.get(entity);
		if (g == null || g.isEmpty()) return List.of();
		List<float[]> out = new ArrayList<>();
		for (double[] q : g) {
			double age = now - q[0];
			if (age < 0.5 || age > q[4]) continue;
			float a = (float) (0.5 * (1.0 - age / q[4]));
			out.add(new float[] {(float) (q[1] - x), (float) (q[2] - y), (float) (q[3] - z), a, (float) q[5]});
		}
		return out;
	}

	// ------------------------------------------------------------------ rendu

	private static void render(LevelRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		boolean any = !EFFECTS.isEmpty() || !FxBlades.ALL.isEmpty() || !FxParticles.ALL.isEmpty() || !TIMELINES.isEmpty();
		if (!any) return;
		var ls = ctx.levelState();
		double now = ls.gameTime + ls.worldPartialTicks;
		FxDraw d = new FxDraw(ls.cameraRenderState.pos, mc.gameRenderer.mainCamera().rotation(), now, ls.worldPartialTicks);
		for (FxEffects.Effect e : EFFECTS) {
			float age = (float) (now - e.born);
			if (age >= 0 && age <= e.life + 1) e.draw(d, age);
		}
		FxBlades.draw(d);
		FxParticles.draw(d);
		drawTrails(d);
		FxSanzen.draw(d, TIMELINES.values(), TRAILS);
		d.flush(ctx.submitNodeCollector(), ctx.poseStack());
	}

	// ------------------------------------------------------------------ lecture des fiches

	static JsonObject bladeConfig(TechDef def, int shot) {
		if (def.fx() != null) {
			for (JsonElement e : def.fx()) {
				if (!e.isJsonObject()) continue;
				JsonObject o = e.getAsJsonObject();
				if ("blade".equals(str(o, "type", "")) && (int) num(o, "shot", 0) == shot) return o;
			}
		}
		return new JsonObject();
	}

	static String str(JsonObject o, String key, String def) {
		return o != null && o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : def;
	}

	static float num(JsonObject o, String key, float def) {
		return o != null && o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsFloat() : def;
	}

	static boolean bool(JsonObject o, String key, boolean def) {
		return o != null && o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsBoolean() : def;
	}
}
