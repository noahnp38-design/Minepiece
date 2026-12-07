package minepiece.noah.client.blackleg;

import java.util.HashMap;
import java.util.Map;

import minepiece.noah.ability.blackleg.BlackLegStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;

/**
 * Corps animé de la Jambe Noire, par joueur visible : état de déplacement (garde, marche, course, saut, chute,
 * réception) choisi à chaque tick d'après son mouvement réel, fondus enchaînés entre états, et technique en cours
 * (annoncée par le serveur) posée par-dessus avec une entrée et une sortie en douceur. La pose finale (BlackLegRig.Pose)
 * sert au corps (BlackLegBody) et aux effets (BlackLegFx : flammes et traînées accrochées aux pieds).
 */
public final class BlackLegAnimator {
	public static final int STANCE_IN = 0, IDLE = 1, WALK = 2, SPRINT = 3, JUMP = 4, FALL = 5, LANDING = 6;
	private static final String[] LOCO = {"diable_stance_in", "diable_idle", "diable_walk", "diable_sprint", "diable_jump",
			"diable_fall", "diable_landing"};
	/** Distance parcourue (blocs) pendant un cycle complet de marche / de course (deux pas), à la cadence posée dans Blender. */
	private static final double WALK_STRIDE = 2.88, SPRINT_STRIDE = 3.0;
	/** Durée des fondus entre états (ticks). */
	private static final float FADE = 3.0F;

	/** Technique en cours d'un joueur. */
	public static final class Action {
		public final String name;
		public final BlackLegRig.Anim anim;
		public final float yaw;
		public final float seed;
		/** Temps de jeu (client) du début, fraction de tick comprise. */
		public final double start;

		Action(String name, double start, float yaw, float seed) {
			this.name = name;
			this.anim = BlackLegRig.anim(name);
			this.start = start;
			this.yaw = yaw;
			this.seed = seed;
		}

		/** Temps écoulé (ticks). */
		public float time(Entity e, float partial) {
			return (float) (e.level().getGameTime() + partial - this.start);
		}

		public float length() {
			return this.anim == null ? 0.0F : this.anim.ticks();
		}

		public boolean enhanced() {
			return this.name.endsWith("_enhanced");
		}
	}

	static final class State {
		Action action;
		int loco = IDLE, prev = IDLE;
		float locoTime, prevTime, fade = 1.0F;
		double phase, prevPhase, dPhase, prevPhaseStart;
		int airTicks;
		boolean wasActive;
		long lastTick = Long.MIN_VALUE;
		final BlackLegRig.Pose pose, tmp, tmp2;
		/** Dernière image calculée (pour ne pas recalculer la même pose plusieurs fois par image). */
		long poseFrame = Long.MIN_VALUE;
		float poseTime = Float.NaN;
		float actionWeight;

		State(int bones) {
			this.pose = new BlackLegRig.Pose(bones);
			this.tmp = new BlackLegRig.Pose(bones);
			this.tmp2 = new BlackLegRig.Pose(bones);
		}
	}

	private static final Map<Integer, State> STATES = new HashMap<>();

	private BlackLegAnimator() {}

	static State state(Entity e) {
		BlackLegRig.Skeleton s = BlackLegRig.skeleton();
		return STATES.computeIfAbsent(e.getId(), id -> new State(s.bones().length));
	}

	public static void clear() {
		STATES.clear();
	}

	// ------------------------------------------------------------------ techniques

	public static void play(Entity e, String name, float yaw, float seed) {
		State s = state(e);
		s.action = new Action(name, e.level().getGameTime(), yaw, seed);
	}

	public static void stop(Entity e) {
		State s = STATES.get(e.getId());
		if (s != null) {
			s.action = null;
		}
	}

	/** Technique en cours (encore jouée, sortie comprise), ou null. */
	public static Action action(Entity e) {
		State s = e == null ? null : STATES.get(e.getId());
		return s == null ? null : s.action;
	}

	// ------------------------------------------------------------------ conditions

	/**
	 * Corps de la Jambe Noire dessiné ? Pendant une technique, toujours ; sinon garde (page du style) ou mode Diable, mains
	 * vides, debout (ni accroupi, ni nage, ni vol plané, ni monture, ni sommeil).
	 */
	public static boolean active(Entity e) {
		if (!(e instanceof Player p) || !p.isAlive() || p.isSpectator()) {
			return false;
		}
		if (action(e) != null) {
			return true;
		}
		return styleShown(p) && locomotionAllowed(p);
	}

	static boolean styleShown(Player p) {
		Long d = p.getAttached(BlackLegStyle.DIABLE_SINCE);
		return Boolean.TRUE.equals(p.getAttached(BlackLegStyle.GUARD)) || d != null && d > 0;
	}

	static boolean locomotionAllowed(Player p) {
		return p.getMainHandItem().isEmpty() && p.getOffhandItem().isEmpty() && !p.isPassenger() && !p.isSleeping()
				&& !p.isFallFlying() && !p.isVisuallySwimming() && !p.isShiftKeyDown() && p.getPose() == Pose.STANDING
				&& !p.isInWater();
	}

	/** Chaleur de la jambe droite (0..1) : monte pendant l'embrasement, retombe à l'extinction. */
	public static float heat(Entity e, float partial) {
		Long since = e.getAttached(BlackLegStyle.DIABLE_SINCE);
		if (since == null || since == 0L) {
			return 0.0F;
		}
		float now = e.level().getGameTime() + partial;
		if (since > 0) {
			float t = now - since;
			return smooth((t - 36.0F) / 11.0F);
		}
		float t = now + since;
		return 1.0F - smooth((t - 5.0F) / 8.0F);
	}

	/** Mode Diable allumé (jambe embrasée ou en train de s'embraser) ? */
	public static boolean diable(Entity e) {
		Long since = e.getAttached(BlackLegStyle.DIABLE_SINCE);
		return since != null && since != 0L;
	}

	// ------------------------------------------------------------------ tick (état de déplacement)

	/** Tick client : état de déplacement de chaque joueur qui porte le corps du style ; techniques finies retirées. */
	public static void tick(Minecraft mc) {
		if (mc.level == null) {
			STATES.clear();
			return;
		}
		long now = mc.level.getGameTime();
		STATES.entrySet().removeIf(en -> {
			Entity e = mc.level.getEntity(en.getKey());
			State s = en.getValue();
			if (e == null || e.isRemoved()) {
				return true;
			}
			if (s.action != null && s.action.time(e, 0) > s.action.length() + 1.0F) {
				s.action = null;
			}
			return false;
		});
		for (Player p : mc.level.players()) {
			boolean show = active(p);
			State s = STATES.get(p.getId());
			if (!show) {
				if (s != null) {
					s.wasActive = false;
				}
				continue;
			}
			if (s == null) {
				s = state(p);
			}
			if (s.lastTick == now) {
				continue;
			}
			s.lastTick = now;
			step(p, s);
		}
	}

	private static void step(Player p, State s) {
		boolean ground = p.onGround();
		double dx = p.getX() - p.xo, dz = p.getZ() - p.zo, dy = p.getY() - p.yo;
		double speed = Math.sqrt(dx * dx + dz * dz);
		float yaw = p.yBodyRot * Mth.DEG_TO_RAD;
		double along = -Mth.sin(yaw) * dx + Mth.cos(yaw) * dz;   // avance (négatif : marche arrière)
		boolean loco = styleShown(p) && locomotionAllowed(p);
		if (!s.wasActive) {
			// le style apparaît : mise en garde (ou directement l'état de déplacement si déjà en mouvement)
			s.wasActive = true;
			set(s, loco && ground && speed < 0.05 ? STANCE_IN : !ground ? FALL : speed > 0.02 ? WALK : IDLE, 0.0F);
		}
		s.prevTime += 1.0F;
		s.locoTime += 1.0F;
		s.fade = Math.min(1.0F, s.fade + 1.0F / FADE);
		int next = s.loco;
		if (!ground && !p.isInWater()) {
			s.airTicks++;
			if (s.loco != JUMP && s.loco != FALL) {
				if (dy > 0.05) {
					next = JUMP;
				} else if (s.airTicks > 3) {
					next = FALL;
				}
			} else if (s.loco == JUMP && (s.locoTime > 9.0F || dy < -0.12)) {
				next = FALL;
			}
		} else {
			boolean landed = (s.loco == JUMP || s.loco == FALL) && s.airTicks > 3;
			s.airTicks = 0;
			if (landed) {
				next = speed > 0.12 ? (p.isSprinting() ? SPRINT : WALK) : LANDING;
			} else if ((s.loco == LANDING && s.locoTime < 8.0F || s.loco == STANCE_IN && s.locoTime < 7.0F) && speed < 0.05) {
				next = s.loco;
			} else if (speed > 0.02 && p.isSprinting() && along > 0) {
				next = SPRINT;
			} else if (speed > 0.02) {
				next = WALK;
			} else if (s.loco == JUMP || s.loco == FALL || speed <= 0.02) {
				next = s.loco == STANCE_IN || s.loco == LANDING ? (s.locoTime >= 7.0F ? IDLE : s.loco) : IDLE;
			}
		}
		if (next != s.loco) {
			set(s, next, 0.0F);
		}
		// cadence des pas : liée à la distance parcourue (pieds qui ne glissent pas), à l'envers en marche arrière
		double stride = s.loco == SPRINT ? SPRINT_STRIDE : WALK_STRIDE;
		s.dPhase = (along >= 0 ? speed : -speed) / stride;
		s.phase += s.dPhase;
	}

	private static void set(State s, int loco, float time) {
		s.prev = s.loco;
		s.prevTime = s.locoTime;
		s.prevPhaseStart = s.phase;
		s.loco = loco;
		s.locoTime = time;
		s.fade = 0.0F;
	}

	// ------------------------------------------------------------------ pose

	/**
	 * Pose du corps à l'image (fraction de tick partial), ou null si le corps du style n'est pas dessiné. Le tableau rendu
	 * appartient à l'animateur (réutilisé d'une image à l'autre).
	 */
	public static BlackLegRig.Pose pose(Entity e, float partial) {
		if (!active(e)) {
			return null;
		}
		State s = state(e);
		BlackLegRig.Skeleton sk = BlackLegRig.skeleton();
		long frame = e.level().getGameTime();
		if (s.poseFrame == frame && s.poseTime == partial) {
			return s.pose;
		}
		s.poseFrame = frame;
		s.poseTime = partial;
		// déplacement
		sampleLoco(s, s.loco, s.locoTime + partial, s.phase + s.dPhase * partial, s.tmp);
		if (s.fade < 1.0F) {
			sampleLoco(s, s.prev, s.prevTime + partial, s.phase + s.dPhase * partial, s.tmp2);
			float w = smooth(Math.min(1.0F, s.fade + partial / FADE));
			BlackLegRig.blend(s.tmp2, s.tmp, w, s.tmp);
		}
		// technique par-dessus
		s.actionWeight = 0.0F;
		if (s.action != null && s.action.anim != null) {
			float t = s.action.time(e, partial);
			float len = s.action.length();
			float w = Math.min(Math.min(1.0F, t / 1.5F), Math.min(1.0F, (len + 1.0F - t) / 3.0F));
			w = smooth(Math.max(0.0F, w));
			BlackLegRig.sample(s.action.anim, t * 3.0F, s.tmp2);
			if (!(e instanceof Player p) || !(styleShown(p) && locomotionAllowed(p))) {
				// pas de déplacement du style après la technique : la sortie reste sur la dernière image
				w = t < len ? Math.min(1.0F, t / 1.5F) : 1.0F;
			}
			s.actionWeight = w;
			BlackLegRig.blend(s.tmp, s.tmp2, w, s.tmp);
		} else if (sk.bones().length == 0) {
			return null;
		}
		s.pose.copy(s.tmp);
		return s.pose;
	}

	/** Poids de la technique dans la dernière pose calculée (0 = déplacement seul). */
	public static float actionWeight(Entity e) {
		State s = STATES.get(e.getId());
		return s == null ? 0.0F : s.actionWeight;
	}

	private static void sampleLoco(State s, int loco, float time, double phase, BlackLegRig.Pose out) {
		BlackLegRig.Anim a = BlackLegRig.anim(LOCO[loco]);
		if (a == null) {
			out.rest(BlackLegRig.skeleton());
			return;
		}
		float frame = switch (loco) {
			case WALK, SPRINT -> (float) (phase - Math.floor(phase)) * a.frames();
			default -> time * 3.0F;
		};
		BlackLegRig.sample(a, frame, out);
	}

	/** Coup de pied simple du clic gauche (kick_basic_r / kick_basic_l) : ni cinématique, ni cap imposé, regard libre. */
	public static boolean basicKick(String name) {
		return name.startsWith("kick_basic");
	}

	/**
	 * Bras qui frappe sur le corps du style (casser un bloc, ouvrir, frapper sans coup de pied) : même geste que le bras de
	 * Minecraft (HumanoidModel.setupAttackAnimation), appliqué au bras posé, autour de l'épaule. t = avancée du geste
	 * (0..1), headPitch = tangage de la tête (radians).
	 */
	public static void armSwing(BlackLegRig.Pose pose, boolean right, float t, float headPitch) {
		if (t <= 0.0F || pose == null) {
			return;
		}
		float side = right ? 1.0F : -1.0F;
		float body = Mth.sin(Mth.sqrt(t) * Mth.TWO_PI) * 0.2F * side;
		float f = 1.0F - t;
		f = f * f * f * f;
		float g = Mth.sin((1.0F - f) * Mth.PI);
		float h = Mth.sin(t * Mth.PI) * -(headPitch - 0.7F) * 0.75F;
		org.joml.Quaternionf r = new org.joml.Quaternionf().rotationZYX(Mth.sin(t * Mth.PI) * -0.4F * side, body * 3.0F, -(g * 1.2F + h));
		int up = right ? BlackLegRig.UPPER_ARM_R : BlackLegRig.UPPER_ARM_L;
		if (pose.bones() <= up + 2) {
			return;
		}
		float px = pose.head[up * 3], py = pose.head[up * 3 + 1], pz = pose.head[up * 3 + 2];
		org.joml.Quaternionf q = new org.joml.Quaternionf();
		org.joml.Vector3f v = new org.joml.Vector3f();
		for (int b = up; b <= up + 2; b++) {   // bras, avant-bras, main : la chaîne tourne d'un bloc autour de l'épaule
			q.set(pose.rot[b * 4], pose.rot[b * 4 + 1], pose.rot[b * 4 + 2], pose.rot[b * 4 + 3]);
			r.mul(q, q);
			pose.rot[b * 4] = q.x;
			pose.rot[b * 4 + 1] = q.y;
			pose.rot[b * 4 + 2] = q.z;
			pose.rot[b * 4 + 3] = q.w;
			v.set(pose.head[b * 3] - px, pose.head[b * 3 + 1] - py, pose.head[b * 3 + 2] - pz);
			r.transform(v);
			pose.head[b * 3] = px + v.x;
			pose.head[b * 3 + 1] = py + v.y;
			pose.head[b * 3 + 2] = pz + v.z;
		}
	}

	/** Cap du corps à l'image : celui de la technique (vers la cible) ou celui du joueur. */
	public static float bodyYaw(Entity e, float partial) {
		Action a = action(e);
		if (a != null && !basicKick(a.name)) {
			return a.yaw;
		}
		if (e instanceof Player p) {
			return Mth.rotLerp(partial, p.yBodyRotO, p.yBodyRot);
		}
		return e.getYRot();
	}

	static float smooth(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}
}
