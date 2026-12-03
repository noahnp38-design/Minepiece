package minepiece.noah.client.doku;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.ability.doku.DokuAbilities;
import minepiece.noah.ability.doku.DokuFxPayload;
import minepiece.noah.client.WadoShake;
import minepiece.noah.client.doku.DokuMesh.Frame;
import minepiece.noah.client.doku.DokuMesh.Pal;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Doku Doku no Mi, côté client : tout le poison dessiné par le mod. Boules de poison qui tremblent et dégoulinent, jets et
 * nuages de gaz, flaques qui bouillonnent, têtes d'hydre en 3D (crâne, cornes, mâchoire qui s'ouvre, crocs, yeux qui
 * luisent, long cou qui ondule), Venom Demon (démon de venin géant qui respire, bras griffus, gueule pleine de crocs,
 * cornes), gouttes, bulles et fumées. Violet et vert ; rouge pendant le Venom Demon.
 */
public final class DokuFx {
	static final int MAX_SPRITES = 6000;
	static final Random RND = new Random();

	/** État d'un joueur au Doku : têtes d'hydre, Venom Demon, pose. */
	static final class State {
		int heads;
		final long[] headBorn = new long[3];
		final boolean[] launched = new boolean[3];
		boolean headsDemon;
		long demonStart = Long.MIN_VALUE, demonUntil = Long.MIN_VALUE, demonEnd = Long.MIN_VALUE;
		int pose;
		long poseStart;
		int poseLen;
		/** Corps teinté de violet pendant les attaques (forme normale) : début de la teinte et fin de l'attaque en cours. */
		long tintStart = Long.MIN_VALUE, tintUntil = Long.MIN_VALUE;
		/**
		 * Têtes au repos telles que dessinées : elles suivent leur place en douceur (ressort amorti), comme des serpents,
		 * au lieu de sauter avec chaque rotation du corps (au bout de longs cous, le moindre à-coup se voyait).
		 */
		final Vec3[] smPos = new Vec3[3], smFwd = new Vec3[3];
		final float[] smJaw = new float[3];
		final double[] smAt = new double[3];
	}

	/** La tête n° i suit sa place (pos, direction, mâchoire) en douceur ; appelé une fois par image (now : ticks de jeu). */
	static void follow(State s, int i, Hydra.Head h, double now) {
		double t = now;
		if (s.smPos[i] == null) {
			s.smPos[i] = h.pos;
			s.smFwd[i] = h.fwd;
			s.smJaw[i] = h.jaw;
			s.smAt[i] = t;
			return;
		}
		float dt = (float) Math.min(0.1, Math.max(0, (t - s.smAt[i]) / 20.0));
		s.smAt[i] = t;
		float kp = 1 - (float) Math.exp(-dt * 6.0), kf = 1 - (float) Math.exp(-dt * 7.0), kj = 1 - (float) Math.exp(-dt * 14.0);
		s.smPos[i] = s.smPos[i].lerp(h.pos, kp);
		Vec3 f = s.smFwd[i].lerp(h.fwd, kf);
		s.smFwd[i] = f.lengthSqr() < 1.0E-6 ? h.fwd : f.normalize();
		s.smJaw[i] += (h.jaw - s.smJaw[i]) * kj;
		h.pos = s.smPos[i];
		h.fwd = s.smFwd[i];
		h.jaw = s.smJaw[i];
	}

	static final Map<Integer, State> STATES = new HashMap<>();

	/** Effet suivi dans le temps. */
	abstract static class Fx {
		final long born;
		/** Durée de vie (ticks) ; une tête d'hydre retenue par le Kurouzu la prolonge tant qu'elle est retenue. */
		int life;
		final int owner;
		boolean dead;

		Fx(long born, int life, int owner) {
			this.born = born;
			this.life = life;
			this.owner = owner;
		}

		void tick(ClientLevel level, int age) {}

		/** Surfaces de poison (passe goo). */
		void goo(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, float age, float partial) {}

		/** Lueurs (passe glow). */
		void glow(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, float age, float partial) {}
	}

	static final List<Fx> EFFECTS = new ArrayList<>();

	static final int S_SMOKE = 0, S_GLOW = 1, S_DROP = 2, S_BUBBLE = 3;

	static final class Spr {
		double x, y, z, px, py, pz, vx, vy, vz;
		float s0, s1, roll, rollV, drag = 0.94F, grav, alpha = 1.0F;
		int c0, c1, life, age, kind;
	}

	static final List<Spr> SPRITES = new ArrayList<>();

	private DokuFx() {}

	public static void clear() {
		EFFECTS.clear();
		STATES.clear();
		SPRITES.clear();
		Demon.clear();
	}

	static boolean hasDoku(Entity e) {
		return e instanceof Player p && p.getAttached(ModAttachments.FRUIT) == DevilFruit.DOKU_DOKU_NO_MI && !p.isSpectator();
	}

	static State state(int id) {
		return STATES.computeIfAbsent(id, k -> new State());
	}

	/** Tête lancée n° index de ce joueur (la plus récente encore affichée) ; null : aucune. */
	static Strike strike(int owner, int index) {
		Strike found = null;
		for (Fx fx : EFFECTS) {
			if (fx instanceof Strike st && !st.dead && st.owner == owner && st.index == index && (found == null || st.born >= found.born)) {
				found = st;
			}
		}
		return found;
	}

	/** Venom Demon actif (côté client) pour ce joueur : W / X / C en rouge sur le HUD. */
	public static boolean demon(Player p) {
		State s = STATES.get(p.getId());
		return s != null && p.level().getGameTime() < s.demonUntil;
	}

	/**
	 * Corps du joueur en poison (0..1) pendant le Venom Demon : monte avec l'apparition du démon, retombe quand il fond.
	 */
	public static float poisonBody(Player p, float partial) {
		State s = STATES.get(p.getId());
		if (s == null || s.demonStart == Long.MIN_VALUE) {
			return 0;
		}
		double now = p.level().getGameTime() + partial;
		if (now < s.demonStart) {
			return 0;
		}
		float form = Mth.clamp((float) ((now - s.demonStart) / DokuAbilities.DEMON_RISE), 0, 1);
		if (now >= s.demonUntil) {
			if (s.demonEnd == Long.MIN_VALUE) {
				return 0;
			}
			form *= 1 - Mth.clamp((float) ((now - s.demonEnd) / 16.0), 0, 1);
		}
		return form;
	}

	/**
	 * Corps teinté de violet (0..1) pendant les attaques en forme normale : la teinte monte en 4 ticks quand une attaque
	 * part (Chloro Ball, Souffle, Hydra), reste tant que l'attaque dure (têtes d'hydre sorties comprises), puis s'efface en
	 * 1,2 s. Jamais pendant le Venom Demon (le corps y est rouge corail : poisonBody).
	 */
	public static float violetBody(Player p, float partial) {
		State s = STATES.get(p.getId());
		if (s == null || demon(p) || poisonBody(p, partial) > 0.01F) {
			return 0;
		}
		double now = p.level().getGameTime() + partial;
		float on = s.heads > 0 ? 1 : 0;
		if (s.tintStart != Long.MIN_VALUE) {
			float rise = Mth.clamp((float) ((now - s.tintStart) / 4.0), 0, 1);
			float fall = 1 - Mth.clamp((float) ((now - s.tintUntil) / 24.0), 0, 1);
			on = Math.max(on, rise * fall);
		}
		return on;
	}

	/** Une attaque de ce joueur part (ou dure jusqu'à until) : son corps se teinte de violet. */
	private static void tint(int owner, long now, long until) {
		State s = state(owner);
		if (s.tintStart == Long.MIN_VALUE || now > s.tintUntil + 24) {
			s.tintStart = now;
		}
		s.tintUntil = Math.max(s.tintUntil, until);
	}

	/** Secondes restantes du Venom Demon (0 : inactif). */
	public static int demonSeconds(Player p) {
		State s = STATES.get(p.getId());
		if (s == null || s.demonUntil == Long.MIN_VALUE) {
			return 0;   // jamais transformé (MIN_VALUE - temps déborderait en un nombre énorme)
		}
		long left = s.demonUntil - p.level().getGameTime();
		return left <= 0 ? 0 : (int) ((left + 19) / 20);
	}

	/** Pose en cours (DokuAbilities.POSE_*) et son avancement en ticks ; null : aucune. */
	static float[] pose(int id, float partial) {
		State s = STATES.get(id);
		ClientLevel level = Minecraft.getInstance().level;
		if (s == null || level == null) {
			return null;
		}
		float t = level.getGameTime() - s.poseStart + partial;
		boolean demon = level.getGameTime() < s.demonUntil;
		if (s.pose != DokuAbilities.POSE_NONE && t >= 0 && t <= s.poseLen + 5) {
			return new float[] {s.pose, t, s.poseLen, demon ? 1 : 0};
		}
		return demon ? new float[] {-1, t, 0, 1} : null;
	}

	// ================================================================== réception

	public static void receive(DokuFxPayload p) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return;
		}
		long now = level.getGameTime();
		Vec3 a = new Vec3(p.x(), p.y(), p.z()), b = new Vec3(p.x2(), p.y2(), p.z2());
		boolean demon = p.b() > 0.5F;
		Pal pal = DokuMesh.pal(demon);
		// les attaques teintent le corps de leur lanceur en violet (forme normale)
		switch (p.kind()) {
			case DokuFxPayload.BALL -> tint(p.owner(), now, now + 10);
			case DokuFxPayload.BREATH -> tint(p.owner(), now, now + p.ticks());
			case DokuFxPayload.HYDRA_STRIKE -> tint(p.owner(), now, now + p.ticks() + 10);
			// (le cou de la tête retenue par le Kurouzu sort toujours de son dos)
			case DokuFxPayload.HYDRA_HOLD -> tint(p.owner(), now, now + 10);
			case DokuFxPayload.HYDRA_GROW -> {
				if (p.a() > 0) {
					tint(p.owner(), now, now + 10);
				}
			}
			default -> {
			}
		}
		switch (p.kind()) {
			case DokuFxPayload.BALL -> EFFECTS.add(new Ball(now, p.owner(), (int) p.c(), a, b, p.a(), DokuMesh.hydra(demon)));
			case DokuFxPayload.SPLASH -> {
				int id = (int) p.c();
				if (id >= 0) {
					for (Fx fx : EFFECTS) {
						if (fx instanceof Ball ball && ball.id == id) {
							ball.dead = true;
						}
					}
				}
				splash(now, p.owner(), a, p.a(), pal);
			}
			case DokuFxPayload.PUDDLE -> EFFECTS.add(new Puddle(now, p.ticks(), p.owner(), a, p.a(), pal, 0.05F));
			case DokuFxPayload.BREATH -> EFFECTS.add(new Breath(now, p.ticks(), p.owner(), b, p.a(), pal));
			case DokuFxPayload.CLOUD -> {
				EFFECTS.add(new Cloud(now, p.ticks(), p.owner(), a, p.a(), (int) p.c(), pal));
				EFFECTS.add(new Puddle(now + (int) p.c() / 2, p.ticks() - (int) p.c() / 2, p.owner(), a, p.a() * 0.7F, pal, 0.02F));
			}
			case DokuFxPayload.HYDRA_GROW -> {
				State s = state(p.owner());
				int n = Mth.clamp((int) p.a(), 0, 3);
				if (n == 0) {
					s.heads = 0;
					java.util.Arrays.fill(s.launched, false);
					java.util.Arrays.fill(s.smPos, null);
				} else {
					for (int i = s.heads; i < n; i++) {
						s.headBorn[i] = now;
						s.launched[i] = false;
						s.smPos[i] = null;
					}
					s.heads = n;
					s.headsDemon = demon;
					// celui qui charge voit combien de têtes partiront s'il relâche maintenant (1, 2 ou 3)
					Minecraft mc = Minecraft.getInstance();
					if (mc.player != null && mc.player.getId() == p.owner()) {
						String key = minepiece.noah.client.AbilityKeys.label(2);
						mc.player.sendOverlayMessage(net.minecraft.network.chat.Component.literal((demon ? "§c" : "§5") + "Hydra : " + (demon ? "§c" : "§d")
								+ "●".repeat(n) + "§8" + "○".repeat(3 - n) + (n < 3 ? " §7— relâche " + key + " pour lancer " + n + (n > 1 ? " têtes" : " tête")
										: " §7— 3 têtes ! relâche " + key)));
					}
					Entity e = level.getEntity(p.owner());
					// (à la 1re personne, pas de fumée dans le dos : elle serait collée à la caméra et cacherait tout)
					if (e instanceof Player pl && !(pl == mc.player && mc.options.getCameraType().isFirstPerson())) {
						Vec3 back = pl.position().add(0, 1.4, 0);
						burst(back, S_DROP, 14, 0.12F, 0.08F, pal.mid(), pal.dark(), 22, 0.18F, 0.035F);
						burst(back, S_SMOKE, 6, 0.4F, 1.1F, pal.smokeA(), pal.dark(), 30, 0.05F, -0.004F);
					}
				}
			}
			case DokuFxPayload.HYDRA_STRIKE -> {
				State s = state(p.owner());
				int i = Mth.clamp((int) p.c(), 0, 2);
				Entity e = level.getEntity(p.owner());
				Vec3 from = a;
				if (e instanceof Player pl) {
					Hydra.Head h = Hydra.rest(pl, s, i, now, 0, (float) (now % 100000));
					if (h != null) {
						// la morsure part d'où la tête était dessinée
						from = s.smPos[i] != null ? s.smPos[i] : h.pos;
					}
				}
				s.launched[i] = true;
				EFFECTS.add(new Strike(now, p.ticks(), p.owner(), p.target(), i, from, b, p.a(), DokuMesh.hydra(demon)));
			}
			case DokuFxPayload.HYDRA_HOLD -> {
				// tête happée par le Kurouzu : elle suit le tourbillon et rétrécit
				Strike st = strike(p.owner(), (int) p.c());
				if (st != null) {
					st.hold(level, now, a, b, p.a());
				}
			}
			case DokuFxPayload.HYDRA_END -> {
				Strike st = strike(p.owner(), (int) p.c());
				if (st != null) {
					st.swallowed(level, now);
				}
			}
			case DokuFxPayload.DEMON -> {
				State s = state(p.owner());
				if (p.ticks() <= 0) {
					if (now < s.demonUntil) {
						s.demonEnd = now;
					}
					s.demonUntil = now;
				} else {
					if (p.a() > 0.5F || now >= s.demonUntil) {
						s.demonStart = p.a() > 0.5F ? now : now - 60;
						s.demonEnd = Long.MIN_VALUE;
						if (p.a() > 0.5F) {
							Vec3 c = a.add(0, 1.0, 0);
							burst(c, S_DROP, 70, 0.11F, 0.08F, Demon.PAL.mid(), Demon.PAL.dark(), 30, 0.55F, 0.04F);
							burst(c, S_SMOKE, 24, 0.6F, 2.2F, Demon.PAL.smokeA(), Demon.PAL.dark(), 50, 0.12F, -0.006F);
							burst(c, S_GLOW, 12, 0.6F, 0.1F, Demon.PAL.glow(), Demon.PAL.rim(), 14, 0.3F, 0.0F);
							shake(a, 1.5F);
						}
					}
					s.demonUntil = now + p.ticks();
				}
			}
			case DokuFxPayload.POSE -> {
				State s = state(p.owner());
				s.pose = (int) p.a();
				s.poseStart = now;
				s.poseLen = p.ticks();
			}
			default -> {}
		}
	}

	static void shake(Vec3 at, float size) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		double d = mc.player.position().distanceTo(at);
		float k = (float) Math.max(0, 1.0 - d / (8.0 + size * 5.0));
		if (k > 0) {
			WadoShake.start((int) (4 + size * 2.0F), Math.max(1, Math.round((0.6F + size * 0.5F) * k)));
		}
	}

	// ================================================================== particules

	static Spr spr(double x, double y, double z, int kind, float s0, float s1, int c0, int c1, int life) {
		Spr s = new Spr();
		s.x = s.px = x;
		s.y = s.py = y;
		s.z = s.pz = z;
		s.kind = kind;
		s.s0 = s0;
		s.s1 = s1;
		s.c0 = c0;
		s.c1 = c1;
		s.life = Math.max(2, life);
		s.roll = RND.nextFloat() * 6.28F;
		s.rollV = (RND.nextFloat() - 0.5F) * 0.06F;
		if (kind == S_DROP) {
			s.drag = 0.98F;
		}
		if (SPRITES.size() < MAX_SPRITES) {
			SPRITES.add(s);
		}
		return s;
	}

	/** Gerbe de n particules en at : taille s0 -> s1, couleur c0 -> c1, vitesse aléatoire speed, gravité grav. */
	static void burst(Vec3 at, int kind, int n, float s0, float s1, int c0, int c1, int life, float speed, float grav) {
		for (int i = 0; i < n; i++) {
			Spr s = spr(at.x, at.y, at.z, kind, s0 * (0.7F + RND.nextFloat() * 0.6F), s1 * (0.7F + RND.nextFloat() * 0.6F), c0, c1,
					(int) (life * (0.7F + RND.nextFloat() * 0.6F)));
			if (speed > 0) {
				double th = RND.nextDouble() * Math.PI * 2, u = RND.nextDouble() * 2 - 1;
				double r = Math.sqrt(1 - u * u), sp = speed * (0.35 + RND.nextDouble() * 0.65);
				s.vx = r * Math.cos(th) * sp;
				s.vy = Math.abs(u) * sp * 0.9 + speed * 0.2;
				s.vz = r * Math.sin(th) * sp;
			}
			s.grav = grav;
		}
	}

	/** Goutte de poison qui tombe. */
	static Spr drop(Vec3 at, Pal pal, float size, double vx, double vy, double vz) {
		Spr s = spr(at.x, at.y, at.z, S_DROP, size, size * 0.8F, DokuMesh.mix(pal.mid(), pal.light(), 0.15F), pal.dark(), 30 + RND.nextInt(20));
		s.vx = vx;
		s.vy = vy;
		s.vz = vz;
		s.grav = 0.035F;
		return s;
	}

	/** Volute de fumée toxique (violette ou verte au hasard) qui monte doucement. */
	static Spr fume(Vec3 at, Pal pal, float s0, float s1, int life, double rise) {
		boolean green = RND.nextFloat() < 0.35F;
		Spr s = spr(at.x, at.y, at.z, S_SMOKE, s0, s1, green ? pal.smokeB() : pal.smokeA(), pal.dark(), life);
		s.vy = rise;
		s.vx = (RND.nextDouble() - 0.5) * 0.02;
		s.vz = (RND.nextDouble() - 0.5) * 0.02;
		s.drag = 0.96F;
		s.alpha = 0.55F;
		return s;
	}

	static void splash(long now, int owner, Vec3 at, float size, Pal pal) {
		float s = Math.max(0.3F, size);
		burst(at, S_DROP, (int) (34 * s), 0.13F * s, 0.09F * s, DokuMesh.mix(pal.mid(), pal.light(), 0.15F), pal.dark(), 26, 0.42F * (0.6F + s * 0.4F), 0.04F);
		burst(at, S_SMOKE, (int) (12 * s), 0.5F * s, 1.6F * s, pal.smokeA(), pal.dark(), 40, 0.12F, -0.004F);
		burst(at, S_SMOKE, (int) (6 * s), 0.4F * s, 1.3F * s, pal.smokeB(), pal.dark(), 34, 0.1F, -0.004F);
		burst(at, S_GLOW, (int) (5 * s), 1.4F * s, 0.2F, pal.glow(), pal.rim(), 8, 0.0F, 0.0F);
		if (s >= 0.6F) {
			EFFECTS.add(new Crown(now, 11, owner, at, s, pal));
			shake(at, s * 0.8F);
		}
	}

	// ================================================================== logique

	public static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		long now = level.getGameTime();
		float time = (float) (now % 100000);
		for (Player p : level.players()) {
			if (!hasDoku(p)) {
				continue;
			}
			State s = STATES.get(p.getId());
			if (s == null) {
				continue;
			}
			// têtes d'hydre au repos : elles bavent du poison
			for (int i = 0; i < s.heads; i++) {
				if (s.launched[i] || RND.nextFloat() > 0.45F) {
					continue;
				}
				Hydra.Head h = Hydra.rest(p, s, i, now, 0, time);
				if (h != null) {
					// (les gouttes tombent de la tête telle qu'elle est dessinée : position lissée)
					if (s.smPos[i] != null) {
						h.pos = s.smPos[i];
						h.fwd = s.smFwd[i];
					}
					Pal pal = h.pal;
					// gouttes qui tombent des coulures de la gueule et du cou
					Vec3 chin = h.pos.add(h.fwd.scale((0.5 + RND.nextDouble() * 1.3) * h.scale)).add(0, -0.45 * h.scale, 0);
					drop(chin, pal, 0.05F + RND.nextFloat() * 0.04F, 0, -0.03, 0);
					List<Vec3> neck = Hydra.neck(h, 10);
					drop(neck.get(3 + RND.nextInt(6)).add(0, -0.3 * h.scale, 0), pal, 0.045F + RND.nextFloat() * 0.035F, 0, -0.03, 0);
					if (RND.nextFloat() < 0.3F) {
						fume(h.pos.add(0, 0.4 * h.scale, 0), pal, 0.5F, 1.6F, 26, 0.02).alpha = 0.35F;
					}
				}
			}
			Demon.tick(p, s, now, time);
		}
		Iterator<Fx> it = EFFECTS.iterator();
		while (it.hasNext()) {
			Fx fx = it.next();
			int age = (int) (now - fx.born);
			if (fx.dead || age > fx.life) {
				it.remove();
				continue;
			}
			if (age >= 0) {
				fx.tick(level, age);
			}
		}
		Iterator<Spr> sp = SPRITES.iterator();
		BlockPos.MutableBlockPos bp = new BlockPos.MutableBlockPos();
		List<Spr> popped = new ArrayList<>();
		while (sp.hasNext()) {
			Spr s = sp.next();
			s.px = s.x;
			s.py = s.y;
			s.pz = s.z;
			s.x += s.vx;
			s.y += s.vy;
			s.z += s.vz;
			s.vx *= s.drag;
			s.vy = s.vy * s.drag - s.grav;
			s.vz *= s.drag;
			s.roll += s.rollV;
			s.age++;
			if (s.kind == S_DROP && s.vy < 0) {
				bp.set(s.x, s.y, s.z);
				if (!level.getBlockState(bp).getCollisionShape(level, bp).isEmpty()) {
					s.age = s.life + 1;   // la goutte touche le sol
				}
			}
			if (s.age > s.life) {
				if (s.kind == S_BUBBLE) {
					popped.add(s);
				}
				sp.remove();
			}
		}
		// les bulles éclatent : gouttelettes et petite fumée (ajoutées après le parcours de la liste)
		for (Spr s : popped) {
			for (int k = 0; k < 3; k++) {
				Spr d = spr(s.x, s.y, s.z, S_DROP, s.s1 * 0.25F, s.s1 * 0.2F, s.c0, s.c1, 10);
				d.vx = (RND.nextDouble() - 0.5) * 0.08;
				d.vy = 0.06 + RND.nextDouble() * 0.05;
				d.vz = (RND.nextDouble() - 0.5) * 0.08;
				d.grav = 0.02F;
			}
			Spr f = spr(s.x, s.y, s.z, S_SMOKE, s.s1 * 0.8F, s.s1 * 2.2F, s.c0, s.c1, 22);
			f.vy = 0.025;
			f.alpha = 0.4F;
		}
	}

	static float smooth(float x) {
		x = Mth.clamp(x, 0, 1);
		return x * x * (3 - 2 * x);
	}

	static float easeOutBack(float x) {
		x = Mth.clamp(x, 0, 1);
		float c1 = 1.70158F, c3 = c1 + 1;
		return 1 + c3 * (x - 1) * (x - 1) * (x - 1) + c1 * (x - 1) * (x - 1);
	}

	static Vector3f rel(Vec3 w, Vec3 cam) {
		return new Vector3f((float) (w.x - cam.x), (float) (w.y - cam.y), (float) (w.z - cam.z));
	}

	static Vector3f rel(Vector3f v) {
		return new Vector3f(v);
	}

	// ================================================================== rendu

	public static void render(LevelRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		var ls = ctx.levelState();
		float partial = ls.worldPartialTicks;
		Vec3 cam = ls.cameraRenderState.pos;
		PoseStack ps = ctx.poseStack();
		SubmitNodeCollector col = ctx.submitNodeCollector();
		double now = ls.gameTime + partial;
		float time = (float) (now % 100000.0);
		List<Hydra.Head> heads = new ArrayList<>();
		List<Demon.Draw> demons = new ArrayList<>();
		for (Player p : level.players()) {
			if (!hasDoku(p) || p.isInvisible()) {
				continue;
			}
			State s = STATES.get(p.getId());
			if (s == null) {
				continue;
			}
			for (int i = 0; i < s.heads; i++) {
				if (!s.launched[i]) {
					Hydra.Head h = Hydra.rest(p, s, i, ls.gameTime, partial, time);
					if (h != null) {
						follow(s, i, h, now);
						heads.add(h);
					}
				}
			}
			Demon.Draw d = Demon.draw(p, s, now, partial, time, level);
			if (d != null) {
				demons.add(d);
			}
		}
		List<Fx> fxs = new ArrayList<>();
		for (Fx fx : EFFECTS) {
			float age = (float) (now - fx.born);
			if (!fx.dead && age >= 0 && age <= fx.life) {
				fxs.add(fx);
			}
		}
		// hydres (modèle Blockbench) : têtes au repos + têtes lancées, texture violette ou rouge
		for (Fx fx : fxs) {
			if (fx instanceof Strike st) {
				Hydra.Head h = st.head(level, (float) (now - fx.born), partial, time);
				if (h != null) {
					heads.add(h);
				}
			}
		}
		// hydres : poison sculpté comme le Venom Demon (violettes, ou rouges pendant la transformation)
		if (!heads.isEmpty()) {
			col.submitCustomGeometry(ps, net.minecraft.client.renderer.rendertype.RenderTypes.entityCutout(DokuMesh.WHITE), (pose, vc) -> {
				for (Hydra.Head h : heads) {
					Hydra.draw(vc, pose, cam, h, time);
				}
			});
		}
		// Venom Demon (modèle 3D arrondi) : opaque, ou translucide pour son propre joueur vu de dos
		Demon.submit(col, ps, cam, demons);
		if (!heads.isEmpty() || !demons.isEmpty() || !fxs.isEmpty()) {
			col.submitCustomGeometry(ps, DokuMesh.goo(), (pose, vc) -> {
				for (Fx fx : fxs) {
					fx.goo(vc, pose, cam, (float) (now - fx.born), partial);
				}
			});
			col.submitCustomGeometry(ps, DokuMesh.soft(DokuMesh.GLOW), (pose, vc) -> {
				for (Demon.Draw d : demons) {
					Demon.glow(vc, pose, cam, d);
				}
				for (Fx fx : fxs) {
					fx.glow(vc, pose, cam, (float) (now - fx.born), partial);
				}
			});
		}
		renderSprites(ps, col, cam, partial);
	}

	static void renderSprites(PoseStack ps, SubmitNodeCollector col, Vec3 cam, float partial) {
		if (SPRITES.isEmpty()) {
			return;
		}
		List<Spr> snap = new ArrayList<>(SPRITES);
		net.minecraft.resources.Identifier[] tex = {DokuMesh.SMOKE, DokuMesh.GLOW, DokuMesh.DROP, DokuMesh.BUBBLE};
		for (int kind = 0; kind < tex.length; kind++) {
			final int k = kind;
			col.submitCustomGeometry(ps, DokuMesh.soft(tex[kind]), (pose, vc) -> {
				for (Spr s : snap) {
					if (s.kind != k) {
						continue;
					}
					float t = Mth.clamp((s.age + partial) / s.life, 0, 1);
					float a = k == S_DROP ? Math.min(1, (1 - t) / 0.25F) : Math.min(1, t / 0.15F) * Math.min(1, (1 - t) / 0.5F);
					a *= s.alpha;
					if (a <= 0.01F) {
						continue;
					}
					float size = Mth.lerp(t, s.s0, s.s1);
					int color = DokuMesh.argb(a, DokuMesh.mix(s.c0, s.c1, k == S_DROP ? t * 0.6F : t));
					Vector3f p = new Vector3f((float) (Mth.lerp(partial, s.px, s.x) - cam.x), (float) (Mth.lerp(partial, s.py, s.y) - cam.y),
							(float) (Mth.lerp(partial, s.pz, s.z) - cam.z));
					if (k == S_DROP) {
						// goutte étirée le long de sa vitesse
						Vector3f v = new Vector3f((float) s.vx, (float) s.vy, (float) s.vz);
						float speed = v.length();
						Vector3f side = v.cross(new Vector3f(p).negate(), new Vector3f());
						if (speed > 0.02F && side.lengthSquared() > 1.0E-8F) {
							side.normalize().mul(size);
							v.normalize().mul(size * (1.0F + Math.min(1.1F, speed * 3.0F)));
							DokuMesh.sprite(vc, pose, p, side, v, color);
							continue;
						}
					}
					Vector3f[] ax = DokuMesh.axes(p, k == S_DROP ? 0 : s.roll);
					DokuMesh.sprite(vc, pose, p, ax[0].mul(size), ax[1].mul(size), color);
				}
			});
		}
	}

	// ================================================================== effets

	/** W Chloro Ball : boule de poison (même physique que le serveur), qui tremble, s'étire et dégouline. */
	static final class Ball extends Fx {
		final int id;
		final float size;
		final Pal pal;
		Vec3 pos, prev, vel;

		Ball(long born, int owner, int id, Vec3 from, Vec3 vel, float size, Pal pal) {
			super(born, 40, owner);
			this.id = id;
			this.size = size;
			this.pal = pal;
			this.pos = from;
			this.prev = from;
			this.vel = vel;
		}

		@Override
		void tick(ClientLevel level, int age) {
			prev = pos;
			pos = pos.add(vel);
			vel = vel.scale(DokuAbilities.BALL_DRAG).add(0, -DokuAbilities.BALL_GRAVITY, 0);
			for (int i = 0; i < 2; i++) {
				Vec3 at = prev.lerp(pos, RND.nextDouble()).add((RND.nextDouble() - 0.5) * size * 0.6, -size * 0.4, (RND.nextDouble() - 0.5) * size * 0.6);
				drop(at, pal, size * (0.12F + RND.nextFloat() * 0.1F), vel.x * 0.2, -0.02, vel.z * 0.2);
			}
			fume(prev, pal, size * 0.7F, size * 2.0F, 24, 0.01);
			// vapeur blanche qui s'échappe de la boule (comme dans l'anime)
			Spr st = spr(prev.x, prev.y + size * 0.3, prev.z, S_SMOKE, size * 0.5F, size * 1.8F, 0xF4EEFF, 0xB8A6D8, 22);
			st.vy = 0.03;
			st.alpha = 0.4F;
		}

		@Override
		void goo(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, float age, float partial) {
			Vec3 at = prev.lerp(pos, partial);
			Vec3 v = pos.subtract(prev);
			float speed = (float) v.length();
			Vector3f fwd = speed > 1.0E-3F ? new Vector3f((float) v.x, (float) v.y, (float) v.z) : new Vector3f(0, 0, 1);
			Frame f = new Frame(rel(at, cam), fwd, new Vector3f(0, 1, 0), size);
			float st = 1.0F + Math.min(0.45F, speed * 0.25F);
			float k = DokuMesh.light(Minecraft.getInstance().level, at);
			// orbe de poison en style dessin animé (aplats indigo, liseré lilas lumineux), qui tremble et s'étire en vol
			DokuMesh.style = 1;
			try {
				DokuMesh.blob(vc, pose, f, new Vector3f(0, 0, 0), 1.0F / (float) Math.sqrt(st), 1.0F / (float) Math.sqrt(st), st, 0.11F,
						age * 1.6F, id * 1.7F, null, null, pal, k, 1.0F, 20, 14, 0.0F);
			} finally {
				DokuMesh.style = 0;
			}
		}

		@Override
		void glow(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, float age, float partial) {
			Vector3f p = rel(prev.lerp(pos, partial), cam);
			Vector3f[] ax = DokuMesh.axes(p, 0);
			DokuMesh.sprite(vc, pose, p, ax[0].mul(size * 2.4F), ax[1].mul(size * 2.4F), DokuMesh.argb(0.32F, pal.glow()));
		}
	}

	/** Couronne d'éclaboussure : une paroi de poison qui jaillit en pointes puis retombe. */
	static final class Crown extends Fx {
		final Vec3 at;
		final float size;
		final Pal pal;

		Crown(long born, int life, int owner, Vec3 at, float size, Pal pal) {
			super(born, life, owner);
			this.at = at;
			this.size = size;
			this.pal = pal;
		}

		@Override
		void goo(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, float age, float partial) {
			float t = Mth.clamp(age / life, 0, 1);
			float r = size * (0.35F + 1.25F * (1 - (1 - t) * (1 - t)));
			float h = size * 1.05F * Mth.sin((float) Math.PI * Math.min(1, t * 1.15F));
			if (h < 0.02F) {
				return;
			}
			int seg = 22;
			Vector3f c = rel(at, cam);
			Vector3f[][] P = new Vector3f[4][seg];
			Vector3f[] centers = new Vector3f[4];
			for (int i = 0; i < 4; i++) {
				centers[i] = new Vector3f(c).add(0, h * i / 3.0F, 0);
				for (int j = 0; j < seg; j++) {
					float ph = (float) (Math.PI * 2) * j / seg;
					float spike = 0.55F + 0.45F * Mth.sin(ph * 7 + size * 3) * Mth.sin(ph * 3 + 1.3F);
					float rr = r * (1.0F + 0.12F * i) * (1 + 0.06F * Mth.sin(ph * 5 + age));
					float y = i == 3 ? h * (0.55F + 0.6F * spike) : h * i / 3.0F;
					P[i][j] = new Vector3f(c).add(Mth.cos(ph) * rr, y - 0.05F, Mth.sin(ph) * rr);
				}
			}
			float[] fade = {1, 1, 0.95F, 0.75F};
			DokuMesh.grid(vc, pose, P, centers, pal, DokuMesh.light(Minecraft.getInstance().level, at), 1.0F - t * t, fade, true, 1.0F);
		}
	}

	/** Flaque de poison : nappe brillante aux bords irréguliers qui frémit, fait des bulles et fume. */
	static final class Puddle extends Fx {
		final Vec3 at;
		final float r;
		final Pal pal;
		final float dome;
		final float seed = RND.nextFloat() * 10;
		/** Petit décalage en hauteur : deux flaques qui se chevauchent ne clignotent pas. */
		final float lift = RND.nextFloat() * 0.02F;

		Puddle(long born, int life, int owner, Vec3 at, float r, Pal pal, float dome) {
			super(born, life, owner);
			this.at = at;
			this.r = r;
			this.pal = pal;
			this.dome = dome;
		}

		float radius(float age) {
			float grow = 1 - (1 - Mth.clamp(age / 7.0F, 0, 1)) * (1 - Mth.clamp(age / 7.0F, 0, 1));
			float shrink = Mth.clamp((life - age) / 25.0F, 0, 1);
			return r * grow * (0.15F + 0.85F * shrink);
		}

		@Override
		void tick(ClientLevel level, int age) {
			float rr = radius(age);
			if (rr < 0.1F) {
				return;
			}
			if (RND.nextFloat() < 0.25F + rr * 0.15F) {
				double a = RND.nextDouble() * Math.PI * 2, d = Math.sqrt(RND.nextDouble()) * rr * 0.8;
				Spr b = spr(at.x + Math.cos(a) * d, at.y + 0.06, at.z + Math.sin(a) * d, S_BUBBLE, 0.05F, 0.14F + RND.nextFloat() * 0.12F,
						DokuMesh.mix(pal.mid(), pal.light(), 0.3F), pal.rim(), 10 + RND.nextInt(10));
				b.drag = 1.0F;
			}
			if (RND.nextFloat() < 0.2F + rr * 0.12F) {
				double a = RND.nextDouble() * Math.PI * 2, d = Math.sqrt(RND.nextDouble()) * rr;
				fume(new Vec3(at.x + Math.cos(a) * d, at.y + 0.15, at.z + Math.sin(a) * d), pal, 0.3F, 1.0F + rr * 0.25F, 40, 0.018);
			}
		}

		@Override
		void goo(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, float age, float partial) {
			float rr = radius(age);
			if (rr < 0.05F) {
				return;
			}
			int rings = 5, seg = 30;
			Vector3f c = rel(at, cam);
			DokuMesh.puddle(vc, pose, rel(at, cam), rr, 0.025F + lift, dome, age, seed, DokuMesh.pool(pal),
					DokuMesh.light(Minecraft.getInstance().level, at), Mth.clamp((life - age) / 12.0F, 0, 1));
		}
	}

	/** X Souffle : un jet épais de poison sort de la bouche et retombe sur la zone visée, dans un torrent de gaz. */
	static final class Breath extends Fx {
		final Vec3 to;
		final float radius;
		final Pal pal;

		Breath(long born, int life, int owner, Vec3 to, float radius, Pal pal) {
			super(born, life, owner);
			this.to = to;
			this.radius = radius;
			this.pal = pal;
		}

		Vec3 mouth(Player p, float partial) {
			if (demon(p)) {
				// pendant le Venom Demon, le torrent sort de la gueule du démon
				return Hydra.local(p, partial, 0, 8.1, 0.7);
			}
			Vec3 look = p.getViewVector(partial);
			return p.getEyePosition(partial).add(look.scale(0.32)).add(0, -0.12, 0);
		}

		Vec3 point(Vec3 m, float s) {
			double d = m.distanceTo(to);
			return m.lerp(to, s).add(0, d * 0.16 * 4 * s * (1 - s), 0);
		}

		@Override
		void tick(ClientLevel level, int age) {
			if (!(level.getEntity(owner) instanceof Player p)) {
				return;
			}
			Vec3 m = mouth(p, 0);
			float front = Math.min(1, (age + 1) / 5.0F);
			// vue première personne du souffleur : pas de fumée collée à la caméra
			Minecraft mc = Minecraft.getInstance();
			float near = p == mc.player && mc.options.getCameraType().isFirstPerson() ? 0.3F : 0.0F;
			// gaz autour du jet (pas au ras de la bouche : on doit voir le jet de poison sortir)
			near = Math.max(near, 0.15F);
			for (int i = 0; i < 6; i++) {
				float s = near + RND.nextFloat() * Math.max(0, front - near);
				Vec3 at = point(m, s);
				Spr f = fume(at, pal, 0.25F + s * 0.6F, 0.9F + s * 1.8F, 26 + RND.nextInt(16), 0.0);
				Vec3 d = to.subtract(m).normalize();
				f.vx = d.x * 0.08 + (RND.nextDouble() - 0.5) * 0.08;
				f.vy = (RND.nextDouble() - 0.3) * 0.05;
				f.vz = d.z * 0.08 + (RND.nextDouble() - 0.5) * 0.08;
				f.alpha = 0.42F;
			}
			if (front >= 1) {
				// le gaz déferle au sol à l'arrivée
				for (int i = 0; i < 5; i++) {
					double a = RND.nextDouble() * Math.PI * 2;
					Spr f = fume(to.add(0, 0.3, 0), pal, 0.8F, 2.2F, 40, 0.004);
					f.vx = Math.cos(a) * 0.12;
					f.vz = Math.sin(a) * 0.12;
				}
				Vec3 at = point(m, 0.2F + RND.nextFloat() * 0.8F);
				drop(at, pal, 0.1F, (RND.nextDouble() - 0.5) * 0.05, -0.05, (RND.nextDouble() - 0.5) * 0.05);
			}
		}

		@Override
		void goo(VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, float age, float partial) {
			if (!(Minecraft.getInstance().level.getEntity(owner) instanceof Player p)) {
				return;
			}
			Vec3 m = mouth(p, partial);
			float front = Math.min(1, (age + 0.5F) / 5.0F);
			float back = Mth.clamp((age - (life - 6)) / 6.0F, 0, 1);
			if (front <= back + 0.02F) {
				return;
			}
			int n = 20;
			List<Vector3f> pts = new ArrayList<>();
			float[] radii = new float[n + 1], fade = new float[n + 1];
			for (int i = 0; i <= n; i++) {
				float s = back + (front - back) * i / n;
				pts.add(rel(point(m, s), cam));
				radii[i] = (0.12F + 0.5F * (float) Math.pow(s, 1.2)) * (radius / 4.6F);
				fade[i] = 1.0F;
			}
			// pas de jet devant les yeux du souffleur en vue première personne : il commence plus loin
			Minecraft mc = Minecraft.getInstance();
			if (p == mc.player && mc.options.getCameraType().isFirstPerson()) {
				for (int i = 0; i <= n; i++) {
					float d = pts.get(i).length();
					fade[i] = Mth.clamp((d - 1.4F) / 1.2F, 0, 1);
				}
			}
			DokuMesh.tube(vc, pose, pts, radii, 12, pal, DokuMesh.light(mc.level, m), 0.92F, fade, age * 2.2F, 0.16F, owner);
		}
	}

	/** Nuage de poison : gaz violet et vert qui roule et stagne au sol. */
	static final class Cloud extends Fx {
		final Vec3 at;
		final float r;
		final int form;
		final Pal pal;

		Cloud(long born, int life, int owner, Vec3 at, float r, int form, Pal pal) {
			super(born, life, owner);
			this.at = at;
			this.r = r;
			this.form = Math.max(1, form);
			this.pal = pal;
		}

		@Override
		void tick(ClientLevel level, int age) {
			float rr = r * Mth.clamp(age / (float) form, 0.25F, 1.0F);
			float k = Mth.clamp((life - age) / 40.0F, 0, 1);
			int n = (int) ((3 + rr * 2.2F) * k + RND.nextFloat());
			for (int i = 0; i < n; i++) {
				double a = RND.nextDouble() * Math.PI * 2, d = Math.sqrt(RND.nextDouble()) * rr;
				Vec3 p = new Vec3(at.x + Math.cos(a) * d, at.y + 0.2 + RND.nextDouble() * 1.4, at.z + Math.sin(a) * d);
				Spr f = fume(p, pal, 0.8F + RND.nextFloat() * 0.5F, 1.8F + RND.nextFloat() * 1.2F, 50 + RND.nextInt(30), 0.006);
				// le gaz tourne lentement autour du centre
				f.vx = -Math.sin(a) * 0.015 + (RND.nextDouble() - 0.5) * 0.01;
				f.vz = Math.cos(a) * 0.015 + (RND.nextDouble() - 0.5) * 0.01;
				f.alpha = 0.26F;
			}
			if (RND.nextFloat() < 0.5F * k) {
				double a = RND.nextDouble() * Math.PI * 2, d = Math.sqrt(RND.nextDouble()) * rr;
				Spr g = spr(at.x + Math.cos(a) * d, at.y + 0.3 + RND.nextDouble() * 1.5, at.z + Math.sin(a) * d, S_GLOW, 0.18F, 0.05F,
						pal.glow(), pal.rim(), 30);
				g.vy = 0.01;
			}
		}
	}

	/** C Hydra : une tête lancée ; son cou reste attaché au dos du lanceur et s'étire jusqu'à la cible. */
	static final class Strike extends Fx {
		static final int HOLD = 6, MELT = 14;
		final int target, index, travel;
		final Vec3 from, fixed;
		final float size;
		final Pal pal;
		/**
		 * Retenue par le Kurouzu (Yami Yami no Mi) : le serveur envoie chaque tick le centre du crâne, sa direction (vers le
		 * fond du tourbillon) et sa taille ; on interpole entre deux messages. caughtAt : âge où elle a été happée.
		 */
		boolean held;
		Vec3 holdFrom, holdTo, dirFrom, dirTo;
		float holdAt, caughtAt, scaleFrom = 1.0F, scaleTo = 1.0F;
		/** Âge où la tête a fini d'être engloutie (-1 : pas encore) ; ensuite, il ne reste que le cou coupé, qui fond. */
		float goneAt = -1;

		Strike(long born, int travel, int owner, int target, int index, Vec3 from, Vec3 to, float size, Pal pal) {
			super(born, travel + HOLD + MELT, owner);
			this.travel = Math.max(1, travel);
			this.target = target;
			this.index = index;
			this.from = from;
			this.fixed = to;
			this.size = size;
			this.pal = pal;
		}

		Vec3 dest(ClientLevel level, float partial) {
			Entity e = target >= 0 ? level.getEntity(target) : null;
			if (e != null && e.isAlive()) {
				Vec3 c = e.getPosition(partial).add(0, e.getBbHeight() * 0.55, 0);
				if (c.distanceTo(fixed) < 6.0) {
					return c;
				}
			}
			return fixed;
		}

		/** Tête : position, direction, ouverture de la mâchoire, fonte (0..1). */
		Hydra.Head head(ClientLevel level, float age, float partial, float time) {
			if (!(level.getEntity(owner) instanceof Player p)) {
				return null;
			}
			Vec3 anchor = Hydra.anchor(p, index, partial);
			if (held) {
				return heldHead(p, anchor, age, time);
			}
			Vec3 to = dest(level, partial);
			float k = Mth.clamp(age / travel, 0, 1);
			float melt = Mth.clamp((age - travel - HOLD) / MELT, 0, 1);
			float sc = size * Hydra.SCALE * (1 - melt * 0.45F);
			Vec3 dir = to.subtract(from);
			double dist = dir.length();
			Vec3 dn = dist < 1.0E-3 ? new Vec3(0, 0, 1) : dir.scale(1 / dist);
			Vec3 end = to.subtract(dn.scale(Hydra.SNOUT * size * Hydra.SCALE)).add(0, 0.6, 0);
			// élan : la tête recule et se dresse (premier quart du vol), puis se détend d'un coup jusqu'à la cible
			float wind = 0.28F;
			Vec3 back = from.add(0, 1.4 * sc / 2, 0).subtract(dn.multiply(1, 0, 1).scale(1.6 * sc / 2));
			Vec3 pos, fwd;
			if (k < wind) {
				float w = smooth(k / wind);
				pos = from.lerp(back, w);
				fwd = dn.add(0, 0.9 * w, 0).normalize();
			} else {
				float f = (k - wind) / (1 - wind);
				float e = f * f * (1.6F - 0.6F * f);   // part lentement, arrive très vite
				Vec3 c1 = back.add(0, 1.5 + dist * 0.1, 0).add(dn.scale(dist * 0.2));
				Vec3 c2 = end.add(0, 1.2 + dist * 0.08, 0).subtract(dn.scale(dist * 0.2));
				pos = bez(back, c1, c2, end, e);
				Vec3 ahead = bez(back, c1, c2, end, Math.min(1, e + 0.05F));
				fwd = k >= 1 ? to.subtract(pos) : ahead.subtract(pos);
			}
			if (fwd.lengthSqr() < 1.0E-5) {
				fwd = dn;
			}
			fwd = fwd.normalize();
			float jaw = k < wind ? smooth(k / wind) : 1.0F;
			float roll = 0;
			if (k >= 1) {
				// la tête mord : elle secoue sa proie de droite à gauche, puis s'affaisse en fondant
				float a = age - travel;
				float thrash = Math.max(0, 1 - a / (HOLD + 4.0F));
				roll = Mth.sin(a * 1.9F) * 0.6F * thrash;
				pos = end.add(Mth.sin(a * 2.3F) * 0.45 * thrash, Mth.sin(a * 3.1F) * 0.22 * thrash - melt * 1.6, 0);
			}
			Hydra.Head h = new Hydra.Head();
			h.roll = roll;
			// animation « bite » du modèle : la gueule s'ouvre encore et claque juste à l'arrivée
			float bt = (age - (travel - 4.4F)) / 20.0F;
			h.biteT = bt >= 0 && bt <= 0.9F ? bt : -1;
			h.owner = p;
			h.index = index;
			h.pos = pos;
			h.fwd = fwd;
			h.scale = sc;
			h.jaw = jaw;
			h.pal = pal;
			h.alpha = 1 - melt;
			h.anchor = anchor;
			h.melt = melt;
			h.strike = true;
			h.red = pal == DokuMesh.HYDRA_RED;
			h.time = time;
			return h;
		}

		/** Message du serveur (HYDRA_HOLD) : la tête est retenue en c (centre du crâne), tournée vers dir, à la fraction s de sa taille. */
		void hold(ClientLevel level, long now, Vec3 c, Vec3 dir, float s) {
			if (goneAt >= 0) {
				return;
			}
			float age = now - born;
			if (!held) {
				// happée en vol : elle part de là où elle était dessinée
				Hydra.Head h = head(level, age, 0, age);
				holdFrom = h != null ? h.pos.add(h.fwd.scale(Hydra.SNOUT * h.scale * 0.5)) : c;
				dirFrom = h != null ? h.fwd : dir;
				scaleFrom = 1.0F;
				held = true;
				caughtAt = age;
			} else {
				holdFrom = heldCenter(age);
				dirFrom = heldDir(age);
				scaleFrom = heldScale(age);
			}
			holdTo = c;
			dirTo = dir.lengthSqr() > 1.0E-6 ? dir.normalize() : dirFrom;
			scaleTo = Mth.clamp(s, 0, 1);
			holdAt = age;
			life = (int) age + 30;   // reste affichée tant que le serveur la retient
		}

		/** Message du serveur (HYDRA_END) : la tête a été engloutie ; le cou, coupé, fond sur place. */
		void swallowed(ClientLevel level, long now) {
			if (!held) {
				dead = true;
				return;
			}
			float age = now - born;
			holdFrom = holdTo = heldCenter(age);
			dirFrom = dirTo = heldDir(age);
			scaleFrom = scaleTo = heldScale(age);
			holdAt = age;
			goneAt = age;
			life = (int) age + MELT + 1;
		}

		private float heldK(float age) {
			return Mth.clamp(age - holdAt, 0, 1);
		}

		Vec3 heldCenter(float age) {
			return holdFrom.lerp(holdTo, heldK(age));
		}

		Vec3 heldDir(float age) {
			Vec3 d = dirFrom.lerp(dirTo, heldK(age));
			return d.lengthSqr() < 1.0E-6 ? dirTo : d.normalize();
		}

		float heldScale(float age) {
			return scaleFrom + (scaleTo - scaleFrom) * heldK(age);
		}

		/**
		 * Tête retenue par le Kurouzu : elle suit le tourbillon et rétrécit en se débattant, gueule ouverte ; son cou reste
		 * attaché au dos du lanceur et maigrit moins vite qu'elle. Une fois engloutie, plus de tête : le cou fond.
		 */
		Hydra.Head heldHead(Player p, Vec3 anchor, float age, float time) {
			float shrink = heldScale(age);
			Vec3 fwd = heldDir(age);
			float base = size * Hydra.SCALE;
			float a = age - caughtAt;
			Hydra.Head h = new Hydra.Head();
			h.owner = p;
			h.index = index;
			h.anchor = anchor;
			h.pal = pal;
			h.red = pal == DokuMesh.HYDRA_RED;
			h.strike = true;
			h.time = time;
			h.fwd = fwd;
			h.scale = base * shrink;
			h.pos = heldCenter(age).subtract(fwd.scale(Hydra.SNOUT * h.scale * 0.5));
			// elle se débat dans les ténèbres : la tête se tord, la gueule béante claque (de moins en moins)
			float fight = Mth.clamp(shrink * 1.2F, 0, 1);
			h.roll = (Mth.sin(a * 1.1F + index) * 0.45F + Mth.sin(a * 2.7F) * 0.12F) * fight;
			h.jaw = Mth.clamp(0.8F + 0.2F * Mth.sin(a * 0.8F + index * 1.7F), 0, 1);
			h.biteT = -1;
			h.neckScale = base * (0.35F + 0.65F * shrink);
			if (goneAt >= 0) {
				h.noHead = true;
				h.melt = Mth.clamp((age - goneAt) / MELT, 0, 1);
			}
			h.alpha = 1 - h.melt;
			return h;
		}

		@Override
		void tick(ClientLevel level, int age) {
			Hydra.Head h = head(level, age, 0, age);
			if (h == null) {
				return;
			}
			if (held) {
				// happée : le poison dégouline de la tête qui rétrécit
				if (goneAt < 0 && h.scale > 0.2F) {
					for (int i = 0; i < 2; i++) {
						Vec3 at = h.pos.add(h.fwd.scale(RND.nextDouble() * h.scale)).add(0, -0.3 * h.scale, 0);
						drop(at, pal, 0.06F + 0.05F * h.scale, 0, -0.03, 0);
					}
				}
			} else if (age < travel) {
				fume(h.pos, pal, 0.6F, 2.0F, 20, 0.0);
				for (int i = 0; i < 3; i++) {
					Vec3 at = h.pos.add(h.fwd.scale(RND.nextDouble() * h.scale)).add(0, -0.3 * h.scale, 0);
					drop(at, pal, 0.14F + RND.nextFloat() * 0.1F, 0, -0.03, 0);
				}
			}
			if (h.melt > 0) {
				// le cou fond : il pleut du poison tout le long
				List<Vec3> neck = Hydra.neck(h, 16);
				for (int i = 0; i < 10; i++) {
					Vec3 at = neck.get(RND.nextInt(neck.size()));
					drop(at, pal, 0.14F + RND.nextFloat() * 0.12F, (RND.nextDouble() - 0.5) * 0.04, -0.05, (RND.nextDouble() - 0.5) * 0.04);
				}
				if (RND.nextFloat() < 0.6F) {
					fume(neck.get(RND.nextInt(neck.size())), pal, 0.6F, 2.0F, 30, 0.01).alpha = 0.35F;
				}
			}
		}

		// tête et yeux dessinés par la passe des hydres de DokuFx.render (avec les têtes au repos)
	}

	static Vec3 bez(Vec3 a, Vec3 b, Vec3 c, Vec3 d, float t) {
		float u = 1 - t;
		return a.scale(u * u * u).add(b.scale(3 * u * u * t)).add(c.scale(3 * u * t * t)).add(d.scale(t * t * t));
	}
}
