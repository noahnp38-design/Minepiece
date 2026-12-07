package minepiece.noah.client.neko;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import minepiece.noah.ability.neko.NekoForms;
import minepiece.noah.ability.neko.NekoMoves;
import minepiece.noah.ability.neko.NekoState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;

/**
 * Neko Neko no Mi : modèle Blockbench (hybride ou léopard) et pose pour une image, calculés pour chaque joueur transformé
 * (le sien comme ceux des autres : l'état NekoState est synchronisé, le mouvement est lu sur l'entité).
 *
 * Mélange (tout est additif, poids qui se croisent en douceur) : idle à l'arrêt, allures selon la vitesse (le cycle avance
 * avec la DISTANCE parcourue, dans le sens de la marche : les pieds ne glissent pas), jump puis fall en l'air, landing
 * ajouté à l'atterrissage (selon la vitesse de chute), animations de métamorphose. Par-dessus : la tête suit le regard,
 * le dos et la queue réagissent aux virages, coup de griffe (hybride) ou de patte (léopard) quand le joueur frappe.
 *  - hybride : walk / sprint ;
 *  - léopard : walk (pas, lent), run (trot, vitesse normale), sprint (galop) ; « turn » joué avec un poids signé.
 * Métamorphoses : humain -> hybride « transformation » ; hybride -> léopard : « vers_leopard » de l'hybride (0,8 s) puis
 * « transformation » du léopard (0,9 s) ; retour humain : « transformation_retour » de la forme quittée.
 */
public final class NekoView {
	public static final RenderStateDataKey<NekoView> KEY = RenderStateDataKey.create(() -> "minepiece neko");

	/** Longueur de foulée de l'hybride (blocs par cycle) : marche, course. */
	static final float STRIDE_WALK = 2.8F, STRIDE_SPRINT = 4.6F;
	/** Foulées du léopard : pas, trot, galop (les mêmes que le générateur tools/neko/LeopardAnims). */
	static final float LEO_WALK = 1.4F, LEO_RUN = 2.4F, LEO_SPRINT = 3.2F;
	/** Hybride -> léopard : l'hybride se met à quatre pattes, puis le léopard prend le relais (secondes). */
	static final float SWAP_SECONDS = NekoForms.LEOPARD_SWAP_TICKS / 20.0F;
	/** Segments de queue (12 pour le léopard, 10 pour l'hybride). */
	private static final String[] TAIL = new String[12];

	static {
		for (int i = 0; i < TAIL.length; i++) TAIL[i] = String.format(java.util.Locale.ROOT, "tail_%02d", i + 1);
	}

	public NekoModel model;
	public Identifier texture;
	public NekoModel.Pose pose;
	/** Hauteur du modèle (blocs) : le pseudo passe juste au-dessus. */
	public float top = 3.0F;
	/** Vraie invisibilité (potion) : rien n'est dessiné. */
	public boolean realInvisible;
	/** Rotation du modèle autour de la verticale (degrés) : pendant une technique, il fait face à la direction visée au lancement. */
	public float yawFix;

	/** Mémoire de mouvement d'un joueur, mise à jour à chaque tick client (NekoClient). */
	static final class Motion {
		float phase, phaseO;
		float speed, speedO;
		float run, runO;
		float sprint, sprintO;
		float air, airO;
		float fall, fallO;
		float turnA, turnAO, turnB, turnBO;
		int airTicks;
		float vy;
		long landTick = -1000;
		float landPower;
		long lastStart = Long.MIN_VALUE;
		int lastForm = NekoForms.HUMAN;
		boolean swapped;
		boolean seen;
	}

	static final Int2ObjectOpenHashMap<Motion> MOTION = new Int2ObjectOpenHashMap<>();

	static void clear() {
		MOTION.clear();
	}

	/** Tick client : avance la foulée, lisse vitesse, air, chute et virages d'un joueur transformé. */
	static void tick(Player p, long gameTime, boolean leopard) {
		Motion m = MOTION.computeIfAbsent(p.getId(), k -> new Motion());
		m.seen = true;
		m.phaseO = m.phase;
		m.speedO = m.speed;
		m.runO = m.run;
		m.sprintO = m.sprint;
		m.airO = m.air;
		m.fallO = m.fall;
		m.turnAO = m.turnA;
		m.turnBO = m.turnB;

		double dx = p.getX() - p.xo, dz = p.getZ() - p.zo;
		float horiz = (float) Math.sqrt(dx * dx + dz * dz);
		float yaw = p.yBodyRot * Mth.DEG_TO_RAD;
		double fwd = -dx * Mth.sin(yaw) + dz * Mth.cos(yaw);
		// marche arrière : le cycle tourne à l'envers ; de côté : comme en avant
		float signed = fwd < -0.35 * horiz ? -horiz : horiz;
		m.speed += (horiz - m.speed) * 0.35F;
		m.run += (smooth(0.11F, 0.2F, horiz) - m.run) * 0.3F;
		m.sprint += ((p.isSprinting() && horiz > 0.12F ? 1.0F : 0.0F) - m.sprint) * 0.2F;
		float stride = leopard ? Mth.lerp(m.sprint, Mth.lerp(m.run, LEO_WALK, LEO_RUN), LEO_SPRINT) : Mth.lerp(m.sprint, STRIDE_WALK, STRIDE_SPRINT);
		m.phase += signed / stride;

		m.vy = (float) (p.getY() - p.yo);
		boolean grounded = p.onGround() || p.isInWater() || p.isPassenger() || p.getAbilities().flying || p.onClimbable();
		if (!grounded) {
			m.airTicks++;
		} else {
			if (m.airTicks > 4) {
				m.landTick = gameTime;
				m.landPower = Mth.clamp(-m.vy * 2.2F + 0.35F, 0.35F, 1.0F);
			}
			m.airTicks = 0;
		}
		m.air += ((m.airTicks > 2 ? 1.0F : 0.0F) - m.air) * (m.airTicks > 2 ? 0.35F : 0.5F);
		m.fall += ((m.vy < -0.08F ? 1.0F : 0.0F) - m.fall) * 0.2F;

		float turn = Mth.wrapDegrees(p.yBodyRot - p.yBodyRotO);
		m.turnA += (Mth.clamp(turn, -25.0F, 25.0F) - m.turnA) * 0.3F;
		m.turnB += (m.turnA - m.turnB) * 0.12F;
	}

	/** Choisit le modèle (hybride ou léopard) ; faux s'il n'a pas pu être lu. */
	private boolean use(boolean leopard) {
		model = leopard ? NekoModels.leopard() : NekoModels.hybrid();
		if (model.isEmpty()) return false;
		texture = leopard ? NekoModels.LEOPARD_TEXTURE : NekoModels.HYBRID_TEXTURE;
		top = leopard ? 2.1F : 3.0F;
		pose = model.new Pose();
		return true;
	}

	/** Pose de cette image (null si le joueur n'est pas transformé ni en métamorphose). */
	public static NekoView of(Player p, NekoState s, float partial, float headYaw, float headPitch, boolean realInvisible) {
		if (s == null) return null;
		float now = p.level().getGameTime() + partial;
		float prog = NekoForms.progress(s, now);
		boolean transforming = NekoForms.transforming(s, now);
		int form = s.form(), prev = s.prev();
		NekoView v = new NekoView();
		v.realInvisible = realInvisible;

		if (form == NekoForms.HUMAN) {
			// retour humain : la forme quittée se ramasse et rapetisse (puis fumée, le joueur réapparaît)
			if (!transforming || prev == NekoForms.HUMAN || !v.use(prev == NekoForms.LEOPARD)) return null;
			v.pose.add("transformation_retour", prog * v.model.length("transformation_retour"), 1.0F);
			return v;
		}
		boolean leopard = form == NekoForms.LEOPARD;
		if (leopard && transforming) {
			// l'hybride se met à quatre pattes, puis le léopard se déploie (le changement de modèle est caché par la fumée)
			float t = prog * NekoForms.transitionTicks(prev, form) / 20.0F;
			if (t < SWAP_SECONDS) {
				if (!v.use(false)) return null;
				v.pose.add("vers_leopard", t, 1.0F);
			} else {
				if (!v.use(true)) return null;
				v.pose.add("transformation", t - SWAP_SECONDS, 1.0F);
			}
			return v;
		}
		if (!v.use(leopard)) return null;
		if (transforming) {
			v.pose.add("transformation", prog * v.model.length("transformation"), 1.0F);
			return v;
		}

		NekoModel model = v.model;
		NekoModel.Pose pose = v.pose;
		Motion m = MOTION.get(p.getId());
		float age = (p.tickCount + partial) / 20.0F;
		float speed = 0, run = 0, sprint = 0, air = 0, fall = 0, phase = 0, turnA = 0, turnB = 0;
		float land = -1;
		float landPower = 0;
		float jumpT = 0;
		if (m != null) {
			speed = Mth.lerp(partial, m.speedO, m.speed);
			run = Mth.lerp(partial, m.runO, m.run);
			sprint = Mth.lerp(partial, m.sprintO, m.sprint);
			air = Mth.lerp(partial, m.airO, m.air);
			fall = Mth.lerp(partial, m.fallO, m.fall);
			phase = Mth.lerp(partial, m.phaseO, m.phase);
			turnA = Mth.lerp(partial, m.turnAO, m.turnA);
			turnB = Mth.lerp(partial, m.turnBO, m.turnB);
			land = (p.level().getGameTime() - m.landTick + partial) / 20.0F;
			landPower = m.landPower;
			jumpT = Math.max(0, m.airTicks - 2 + partial) / 20.0F;
		}
		float move = smooth(0.012F, 0.07F, speed) * (1.0F - air);
		float ground = (1.0F - air);
		phase = phase - (float) Math.floor(phase);

		// technique en cours (NekoState.move) : son animation part de la pose de repos et y revient ; les allures s'effacent
		// pendant ce temps (à moitié seulement pour le Bachi, bref) et le modèle se tourne vers la direction visée.
		float loco = 1.0F;
		String attack = NekoMoves.anim(s.move(), form);
		if (attack != null && model.length(attack) > 0) {
			int len = NekoMoves.ticks(s.move(), form);
			float t = now - s.moveStart();
			if (t >= 0 && t < len + 4) {
				float env = Mth.clamp(t / 2.0F, 0.0F, 1.0F) * Mth.clamp((len - t) / 4.0F, 0.0F, 1.0F);
				loco = 1.0F - env * (s.move() == NekoMoves.BACHI ? 0.5F : 1.0F);
				if (t < len) {
					pose.add(attack, Math.min(t / 20.0F, model.length(attack)), 1.0F);
				}
				float yawW = Mth.clamp(t / 2.0F, 0.0F, 1.0F) * Mth.clamp((len + 4 - t) / 4.0F, 0.0F, 1.0F);
				float body = Mth.rotLerp(partial, p.yBodyRotO, p.yBodyRot);
				v.yawFix = -Mth.wrapDegrees(s.moveYaw() - body) * yawW;
				headYaw = Mth.wrapDegrees(headYaw + v.yawFix);   // le regard reste vers la caméra, modèle tourné
			}
		}

		pose.add("idle", age, ground * (1.0F - move) * loco);
		if (leopard) {
			pose.add("walk", phase * model.length("walk"), move * (1.0F - run) * (1.0F - sprint) * loco);
			pose.add("run", phase * model.length("run"), move * run * (1.0F - sprint) * loco);
		} else {
			pose.add("walk", phase * model.length("walk"), move * (1.0F - sprint) * loco);
		}
		pose.add("sprint", phase * model.length("sprint"), move * sprint * loco);
		pose.add("jump", jumpT, air * (1.0F - fall) * loco);
		pose.add("fall", age, air * fall * loco);
		if (land >= 0 && land < model.length("landing")) {
			pose.add("landing", land, landPower * ground * loco);
		}
		if (leopard) {
			leopardExtras(p, pose, partial, headYaw, headPitch, move, turnA * loco, turnB * loco, loco);
		} else {
			hybridExtras(p, pose, partial, headYaw, headPitch, move, turnA * loco, turnB * loco, loco);
		}
		return v;
	}

	/** Léopard : regard, dos courbé dans les virages (poids signé de « turn »), queue en retard, coup de patte. */
	private static void leopardExtras(Player p, NekoModel.Pose pose, float partial, float headYaw, float headPitch, float move, float turnA, float turnB,
			float loco) {
		// la tête suit le regard (cou 40 %, tête 60 %) ; Blockbench : la droite est +X, regard à droite = ry négatif
		// (pendant une technique, l'animation tient la tête : le regard n'en garde qu'un tiers)
		float look = 0.35F + 0.65F * loco;
		float yawL = Mth.clamp(headYaw, -70.0F, 70.0F) * look, pitchL = Mth.clamp(headPitch, -40.0F, 40.0F) * look;
		pose.rot("neck", -pitchL * 0.35F, -yawL * 0.4F, 0);
		pose.rot("head", -pitchL * 0.65F, -yawL * 0.6F, 0);
		// virage à droite (lacet qui augmente) : poids positif ; à gauche : négatif
		pose.add("turn", 0.0F, Mth.clamp(turnA / 18.0F, -1.0F, 1.0F) * (0.5F + 0.5F * move));
		for (int i = 4; i < 12; i++) {
			pose.rot(TAIL[i], 0, Mth.clamp(0.9F * turnB * (i - 3) / 8.0F, -12.0F, 12.0F), 0);
		}
		float swing = loco < 0.99F ? 0.0F : p.getSwingAnimation(partial);
		if (swing > 0.0F) {
			pose.add("swipe", swing * 0.4F, 1.0F);
		}
	}

	/** Hybride : regard, queue et buste dans les virages, coup de griffe. */
	private static void hybridExtras(Player p, NekoModel.Pose pose, float partial, float headYaw, float headPitch, float move, float turnA, float turnB,
			float loco) {
		// la tête suit le regard (cou 40 %, tête 60 %) ; en Blockbench la droite est +X : regard à droite = ry négatif
		float look = 0.35F + 0.65F * loco;
		float yawL = Mth.clamp(headYaw, -75.0F, 75.0F) * look, pitchL = Mth.clamp(headPitch, -60.0F, 60.0F) * look;
		pose.rot("neck", -pitchL * 0.35F, -yawL * 0.4F, 0);
		pose.rot("head", -pitchL * 0.65F, -yawL * 0.6F, 0);

		// virages : la queue traîne vers l'extérieur (le bout avec retard), le buste s'incline dans le virage en courant
		for (int i = 0; i < 10; i++) {
			float k = i < 4 ? 0.55F * turnA : 0.45F * turnA + 0.9F * turnB * (i - 3) / 6.0F;
			pose.rot(TAIL[i], 0, Mth.clamp(k, -14.0F, 14.0F), 0);
		}
		float bank = Mth.clamp(turnA * (0.4F + 0.8F * move), -12.0F, 12.0F);
		pose.rot("pelvis", 0, 0, -bank * 0.5F);
		pose.rot("chest", 0, 0, -bank * 0.5F);
		pose.rot("head", 0, 0, bank * 0.6F);

		// coup de griffe (le joueur frappe) : bras levé puis rabattu en travers, buste qui pivote
		float swing = loco < 0.99F ? 0.0F : p.getSwingAnimation(partial);
		if (swing > 0.0F) {
			float a = Mth.sin(swing * Mth.PI), up = Mth.sin(Math.min(1.0F, swing * 1.6F) * Mth.PI);
			int sd = p.getMainArm() == HumanoidArm.LEFT ? -1 : 1;
			String side = sd > 0 ? "right_" : "left_";
			pose.rot(side + "shoulder", 0, sd * 10 * a, 0);
			pose.rot(side + "upper_arm", 75 * up - 10 * a, 0, sd * (25 * up - 30 * (a - up)));
			pose.rot(side + "forearm", -20 * a, 0, 0);
			for (int f = 1; f <= 4; f++) pose.rot(side + "finger" + f, 0, 0, sd * 18 * a);
			pose.rot("chest", 0, sd * 18 * (a - 0.6F * up), 0);
			pose.rot("jaw", -8 * a, 0, 0);
		}
	}

	static float smooth(float a, float b, float x) {
		float t = Mth.clamp((x - a) / (b - a), 0.0F, 1.0F);
		return t * t * (3 - 2 * t);
	}
}
