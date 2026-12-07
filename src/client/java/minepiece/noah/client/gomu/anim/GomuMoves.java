package minepiece.noah.client.gomu.anim;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

import minepiece.noah.ability.gomu.GomuAbilities;
import minepiece.noah.ability.gomu.GomuConfig;
import minepiece.noah.ability.gomu.GomuTiming;
import minepiece.noah.client.gomu.arm.ElasticArm;
import minepiece.noah.client.gomu.arm.ElasticArmMesh;
import minepiece.noah.client.gomu.arm.ElasticArmState;
import minepiece.noah.haki.BusoTimeline;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Chorégraphie des huit techniques du Gomu Gomu no Mi : pour une technique, un instant (ticks depuis son début, continu :
 * interpolé entre deux ticks) et l'état synchronisé, la pose de tout le corps (BodyPose : bassin, torse, tête, pieds, bras
 * libres) et la commande de chaque bras élastique (Hand : où est la main, sa forme, sa courbure, son Haki, son feu), plus
 * les images rémanentes du Gatling. Un seul moteur pour toutes les attaques (et les futurs Gears) : chaque technique n'est
 * qu'une suite d'images clés calées sur ses cinq phases (GomuTiming : anticipation, accélération, impact, rétraction,
 * récupération).
 *
 * Les positions des mains sont données dans le repère du torse (pixels depuis l'épaule : x vers la gauche du joueur, y vers
 * le bas, z vers l'arrière) et/ou dans le monde (point d'impact réel, point d'accroche) : ElasticArmRenderer les convertit
 * pour la vue courante (3e personne : épaules du squelette ; 1re personne : coins bas de l'écran).
 */
public final class GomuMoves {
	private static final float PX = (float) ElasticArmMesh.PX;

	/** Commande d'un bras pendant une technique. */
	public static final class Hand {
		public final boolean right;
		/** Bras élastique (dessiné dans le monde) ; faux : bras articulé du modèle (BodyPose.hand*). */
		public boolean elastic;
		/** Centre de la main dans le repère du torse (pixels depuis l'épaule). */
		public float lx, ly, lz;
		/** Part du repère du CORPS (bassin non tourné ; 1re personne : caméra) dans lx..lz : 0 = repère du torse, 1 = corps. */
		public float bodyFrame;
		/** Point du monde, et part de ce point dans la position de la main (0 : repère du torse, 1 : monde). */
		public Vec3 world;
		public float toWorld;
		/** Courbure du bras (pixels, perpendiculaire au bras) et sa direction (repère du torse). */
		public float bend, bx, by = -1, bz;
		/** Coude écarté du corps quand le bras est à sa longueur naturelle. */
		public float elbowOut;
		public int shape = ElasticArm.FIST;
		/** Paume (PALM, GRIP) : normale de la paume dans le monde (null : vers la direction du coup), doigts (repère du torse). */
		public Vec3 palmFacing;
		public float upX, upY = -1, upZ;
		/** Ondulation de rétraction (blocs, nombre d'ondes, phase). */
		public float waveAmp, waveCount = 2, wavePhase;
		/** Tremblement du bras sous tension (pixels). */
		public float shake;
		public float alpha = 1, haki, fire, glow, squash = 1;

		Hand(boolean right) {
			this.right = right;
		}

		public Hand copy() {
			Hand h = new Hand(right);
			h.elastic = elastic;
			h.lx = lx;
			h.ly = ly;
			h.lz = lz;
			h.bodyFrame = bodyFrame;
			h.world = world;
			h.toWorld = toWorld;
			h.bend = bend;
			h.bx = bx;
			h.by = by;
			h.bz = bz;
			h.elbowOut = elbowOut;
			h.shape = shape;
			h.palmFacing = palmFacing;
			h.upX = upX;
			h.upY = upY;
			h.upZ = upZ;
			h.waveAmp = waveAmp;
			h.waveCount = waveCount;
			h.wavePhase = wavePhase;
			h.shake = shake;
			h.alpha = alpha;
			h.haki = haki;
			h.fire = fire;
			h.glow = glow;
			h.squash = squash;
			return h;
		}

		Hand local(float x, float y, float z) {
			lx = x;
			ly = y;
			lz = z;
			toWorld = 0;
			return this;
		}

		Hand lerpLocal(float x0, float y0, float z0, float x1, float y1, float z1, float k) {
			return local(Mth.lerp(k, x0, x1), Mth.lerp(k, y0, y1), Mth.lerp(k, z0, z1));
		}

		Hand bendDir(float x, float y, float z) {
			bx = x;
			by = y;
			bz = z;
			return this;
		}
	}

	/** Une image : pose du corps, deux bras, rémanences ; inclinaison de tout le corps (degrés, Rocket). */
	public static final class Frame {
		public final BodyPose body = new BodyPose();
		public final Hand right = new Hand(true), left = new Hand(false);
		public final List<Hand> ghosts = new ArrayList<>();
		public float wholeLean;
		/** Phase en cours (pour le mode debug). */
		public String phase = "";
	}

	private GomuMoves() {}

	public static Frame frame(ElasticArmState s, Player p, float t) {
		Frame f = new Frame();
		switch (s.action) {
			case GomuAbilities.ACT_PISTOL -> pistol(f, s, t);
			case GomuAbilities.ACT_RED_HAWK -> redHawk(f, s, t);
			case GomuAbilities.ACT_BAZOOKA -> bazooka(f, s, t);
			case GomuAbilities.ACT_GATLING -> gatling(f, s, p, t);
			case GomuAbilities.ACT_ROCKET -> rocket(f, s, p, t);
			default -> {}
		}
		// technique coupée avant sa fin (relâchée, interrompue) : tout le corps revient en douceur
		float endT = s.endT();
		if (endT >= 0 && s.action != GomuAbilities.ACT_ROCKET && s.action != GomuAbilities.ACT_GATLING && endT < natural(s) - 0.5F) {
			float k = Ease.smooth((t - endT) / 5.0F);
			if (k > 0) {
				f.body.lerp(f.body.copy(), BodyPose.stand(), k);
			}
		}
		return f;
	}

	/** Durée naturelle de la technique (ticks), sans coupure. */
	static float natural(ElasticArmState s) {
		return switch (s.action) {
			case GomuAbilities.ACT_PISTOL, GomuAbilities.ACT_RED_HAWK, GomuAbilities.ACT_BAZOOKA -> {
				GomuTiming tm = s.tm();
				yield s.hitTime() + tm.impact() + tm.retract() + tm.recover();
			}
			default -> s.duration;
		};
	}

	/** Phases d'un coup, en ticks depuis le début (l'impact réel peut arriver avant l'impact prévu). */
	record Times(float pose, float cock, float launch, float hit, float held, float back, float end) {
		static Times of(ElasticArmState s) {
			GomuTiming tm = s.tm();
			float pose = tm.pose(), cock = pose + tm.cock(), launch = tm.launch();
			float hit = Math.max(launch + 0.35F, s.hitTime());
			float held = hit + tm.impact(), back = held + tm.retract(), end = back + tm.recover();
			return new Times(pose, cock, launch, hit, held, back, end);
		}

		String phase(float t) {
			if (t < pose) {
				return "anticipation : posture";
			}
			if (t < cock) {
				return "anticipation : armement";
			}
			if (t < launch) {
				return "anticipation : tension";
			}
			if (t < hit) {
				return "accélération";
			}
			if (t < held) {
				return "impact";
			}
			if (t < back) {
				return "rétraction";
			}
			return t < end ? "récupération" : "repos";
		}
	}

	// ================================================================== Pistol, Jet Pistol

	/**
	 * Pistol : le torse tourne, jambes écartées (pied gauche devant), bras gauche tendu devant pour l'équilibre ; le bras
	 * droit s'étire loin en arrière, puis le poing fermé est projeté (léger arc, puis bras tendu droit à l'impact) ; le corps
	 * suit en rotation, recule un peu au choc ; rétraction élastique (ondulation), petit rebond, retour.
	 * Jet Pistol : pas de grand armement, posture basse et agressive, main gauche vers la cible, poing droit près du corps,
	 * extension quasi instantanée et rotation sèche du torse.
	 */
	static void pistol(Frame f, ElasticArmState s, float t) {
		Times T = Times.of(s);
		boolean jet = s.jet();
		GomuConfig c = GomuConfig.get();
		f.phase = T.phase(t);
		BodyTrack b = new BodyTrack().key(0, BodyPose.stand(), Ease.SMOOTH);
		if (jet) {
			b.key(T.pose, BodyPose.stand().hip(0, 3.0F, 0.6F).pelvis(0.22F).torso(0.34F, 0.24F, 0.02F).feet(-3.6F, 2.6F, 3.1F, -2.8F).knees(0.42F)
							.handL(2.2F, 1.6F, -7.6F, 0.05F), Ease.OUT_CUBIC)
					.key(T.launch, BodyPose.stand().hip(0, 3.2F, 0.9F).pelvis(0.26F).torso(0.36F, 0.34F, 0.04F).feet(-3.6F, 2.6F, 3.1F, -2.8F).knees(0.42F)
							.handL(2.0F, 1.4F, -7.8F, 0.05F), Ease.SMOOTH)
					.key(T.hit, BodyPose.stand().hip(0, 2.8F, -1.2F).pelvis(-0.12F).torso(0.42F, -0.34F, -0.06F).feet(-3.6F, 2.6F, 3.1F, -2.8F).knees(0.42F)
							.lift(1.2F, 0).handL(3.6F, 5.0F, -3.5F, 0.3F), Ease.OUT_EXPO)
					.key(T.held, BodyPose.stand().hip(0, 3.0F, -0.6F).pelvis(-0.08F).torso(0.36F, -0.26F, -0.04F).feet(-3.6F, 2.6F, 3.1F, -2.8F)
							.knees(0.42F).lift(0.6F, 0).handL(3.4F, 4.6F, -4.0F, 0.3F), Ease.OUT_QUAD)
					.key(T.back, BodyPose.stand().hip(0, 2.0F, 0).torso(0.22F, -0.05F, 0).feet(-3.0F, 1.6F, 2.6F, -1.8F).knees(0.35F)
							.handL(2.0F, 3.0F, -6.0F, 0.15F), Ease.SMOOTH)
					.key(T.end, BodyPose.stand(), Ease.IN_OUT);
		} else {
			BodyPose set = BodyPose.stand().hip(0, 1.8F, 0.6F).pelvis(0.3F).torso(0.12F, 0.42F, 0.05F).feet(-3.2F, 2.6F, 2.6F, -3.0F).knees(0.35F)
					.handL(1.6F, 3.4F, -7.0F, 0.1F).head(0, 0, 0.03F);
			BodyPose cocked = BodyPose.stand().hip(0, 2.4F, 1.2F).pelvis(0.42F).torso(0.1F, 0.62F, 0.1F).feet(-3.2F, 2.6F, 2.6F, -3.0F).knees(0.35F)
					.handL(1.0F, 2.4F, -7.8F, 0.0F).head(0, 0, 0.05F);
			BodyPose strike = BodyPose.stand().hip(0, 1.6F, -1.5F).pelvis(-0.16F).torso(0.28F, -0.42F, -0.06F).feet(-3.2F, 2.6F, 2.6F, -3.0F)
					.knees(0.35F).lift(1.4F, 0).handL(3.6F, 6.4F, -2.2F, 0.25F);
			BodyPose recoil = BodyPose.stand().hip(0, 1.9F, -0.8F).pelvis(-0.1F).torso(0.16F, -0.34F, -0.04F).feet(-3.2F, 2.6F, 2.6F, -3.0F)
					.knees(0.35F).lift(0.7F, 0).handL(3.2F, 6.0F, -3.0F, 0.25F);
			BodyPose settle = BodyPose.stand().hip(0, 1.0F, 0).torso(0.06F, -0.06F, 0).feet(-2.6F, 1.4F, 2.4F, -1.6F).knees(0.3F)
					.handL(1.6F, 6.0F, -4.0F, 0.2F);
			b.key(T.pose, set, Ease.IN_OUT).key(T.cock, cocked, Ease.OUT_CUBIC).key(T.launch, cocked, Ease.LINEAR).key(T.hit, strike, Ease.OUT_EXPO)
					.key(T.held, recoil, Ease.OUT_QUAD).key(T.back, settle, Ease.SMOOTH).key(T.end, BodyPose.stand(), Ease.IN_OUT);
		}
		b.at(t, f.body);
		tension(f.body, t, T, jet ? 0.0F : 0.35F);
		double pull = (jet ? c.jetPistolPullBack : c.pistolPullBack) / PX;
		// poing armé près du corps, puis loin derrière (en arrière et un peu vers l'extérieur et le haut)
		float chX = jet ? 1.2F : 0.4F, chY = jet ? 4.8F : 6.2F, chZ = jet ? -1.4F : 2.0F;
		float bkX = jet ? -1.0F : -4.5F, bkY = jet ? 4.0F : 0.5F, bkZ = (float) pull;
		strikeArm(f.right, f.body, s, t, T, chX, chY, chZ, bkX, bkY, bkZ, s.strikePoint(), jet ? Ease.OUT_EXPO : Ease.OUT_QUINT, jet ? 1.2F : 3.2F, 0.0F);
	}

	/**
	 * Un bras qui frappe (Pistol, Red Hawk ; un des deux du Bazooka) : posture (main amenée au point chX..), armement (bras
	 * étiré jusqu'à bkX.. derrière, courbé sous la tension), tension (il tremble), accélération vers le point frappé (léger
	 * arc, puis bras tendu droit), impact (la main s'écrase un peu), rétraction élastique (ondulation, le bras se replie
	 * devant le torse), récupération (petit rebond, bras le long du corps). spread : décalage latéral (paumes du Bazooka).
	 */
	static void strikeArm(Hand h, BodyPose body, ElasticArmState s, float t, Times T, float chX, float chY, float chZ, float bkX, float bkY, float bkZ,
			Vec3 strike, Ease go, float arc, float spread) {
		GomuConfig c = GomuConfig.get();
		h.elastic = true;
		float side = h.right ? 1 : -1;
		// le recul (bk) est donné dans le repère du CORPS (bassin non tourné ; 1re personne : la caméra), pas du torse : sans
		// ça, le torse tourné pour armer le coup (bassin + buste, jusqu'à 90° au Red Hawk) emmènerait le bras loin sur le
		// côté au lieu de derrière le joueur. bodyFrame passe de 0 (torse) à 1 (corps) pendant l'armement.
		// repos : bras le long du corps (centre de la main 8 pixels sous l'épaule) ; garde après le coup : devant le torse
		float rx = 0, ry = 8.0F, rz = 0;
		float gx = 1.2F * side, gy = 5.2F, gz = -4.2F;
		h.bendDir(-0.45F * side, -1.0F, 0.2F);
		h.elbowOut = 0.2F;
		if (t < T.pose) {
			h.lerpLocal(rx, ry, rz, chX, chY, chZ, Ease.inOutCubic(t / Math.max(0.5F, T.pose)));
		} else if (t < T.cock) {
			float k = Ease.outCubic((t - T.pose) / Math.max(0.5F, T.cock - T.pose));
			h.lerpLocal(chX, chY, chZ, bkX, bkY, bkZ, k);
			h.bodyFrame = k;
			h.bend = arc * 0.9F * Mth.sin(Mth.PI * Math.min(1, k * 1.2F)) + arc * 0.35F * k;
			h.waveAmp = (float) (0.05 * Math.sin(Math.PI * k) * c.bounceIntensity);
			h.waveCount = 1.5F;
			h.wavePhase = k * 6.0F;
		} else if (t < T.launch) {
			h.local(bkX, bkY, bkZ);
			h.bodyFrame = 1;
			h.bend = arc * 0.35F;
			h.shake = 0.5F;
		} else if (t < T.hit) {
			float x = (t - T.launch) / Math.max(0.35F, T.hit - T.launch);
			float k = go.apply(x);
			h.local(bkX, bkY, bkZ);
			h.bodyFrame = 1;
			h.world = strike;
			h.toWorld = k;
			// arc pendant la course, bras tendu droit à l'arrivée
			h.bend = arc * Mth.sin(Mth.PI * Math.min(1, x * 1.15F)) * (1 - k * k) + arc * 0.35F * (1 - x);
		} else if (t < T.held) {
			h.local(gx, gy, gz);
			h.world = strike;
			h.toWorld = 1;
			float x = (t - T.hit) / Math.max(0.5F, T.held - T.hit);
			h.squash = 0.78F + 0.22F * Ease.smooth(x * 1.5F);
		} else if (t < T.back) {
			float x = (t - T.held) / Math.max(0.5F, T.back - T.held);
			float k = Ease.IN_CUBIC.apply(x);
			h.local(gx, gy, gz);
			h.world = strike;
			h.toWorld = 1 - k;
			double len = strike.distanceTo(s.from);
			// le caoutchouc ondule en revenant (vague qui court le long du bras)
			h.waveAmp = (float) (Math.min(0.45, 0.06 + 0.025 * len) * Mth.sin(Mth.PI * Math.min(1, x * 1.1F)) * c.bounceIntensity);
			h.waveCount = (float) Mth.clamp(len / 3.0, 1.5, 4.0);
			h.wavePhase = x * 11.0F;
			h.bend = 1.5F * Mth.sin(Mth.PI * x);
		} else if (t < T.end) {
			float x = (t - T.back) / Math.max(0.5F, T.end - T.back);
			float k = Ease.smooth(x);
			h.lerpLocal(gx, gy, gz, rx, ry, rz, k);
			// petit rebond élastique : la main dépasse un peu, revient
			float sp = Ease.spring(x, 1.4F, 2.0F) * (float) c.bounceIntensity;
			h.lz += 2.2F * sp;
			h.ly -= 1.0F * sp;
		} else {
			h.local(rx, ry, rz);
		}
		if (spread != 0) {
			// paumes côte à côte : décalage latéral dans le monde au contact, dans le torse avant
			h.lx += -spread / PX * side * (1 - h.toWorld);
		}
	}

	/** Tension de l'anticipation : petit tremblement du corps pendant que le bras est armé. */
	static void tension(BodyPose p, float t, Times T, float amount) {
		if (amount <= 0 || t < T.cock - 0.5F || t > T.launch + 0.2F) {
			return;
		}
		float w = Ease.smooth((t - T.cock + 0.5F) / 1.0F) * (1 - Ease.smooth((t - T.launch) / 0.2F)) * amount;
		p.hipX += Mth.sin(t * 9.1F) * 0.25F * w;
		p.roll += Mth.sin(t * 7.3F) * 0.03F * w;
		p.twist += Mth.sin(t * 11.7F) * 0.02F * w;
	}

	// ================================================================== Red Hawk

	/**
	 * Red Hawk : forte rotation latérale du torse, main gauche qui vise, bras droit étiré loin derrière le joueur
	 * (redHawkPullBack, 4 blocs) pendant que le Haki de l'Armement couvre l'avant-bras et le poing et que des étincelles
	 * crépitent sur le bras (JetFx) ; tension ; rotation explosive : le poing noir file et s'embrase (flammes accrochées au
	 * bras, gerbes d'étincelles), explosion au contact ; les flammes se dissipent, rétraction (traînée de braises), retour.
	 */
	static void redHawk(Frame f, ElasticArmState s, float t) {
		Times T = Times.of(s);
		GomuConfig c = GomuConfig.get();
		f.phase = T.phase(t);
		BodyPose wind = BodyPose.stand().hip(0, 2.6F, 1.0F).pelvis(0.55F).torso(0.18F, 0.85F, 0.12F).feet(-4.6F, 3.4F, 3.2F, -3.6F).knees(0.4F)
				.handL(1.4F, 0.6F, -8.6F, 0.0F).head(0.05F, 0, 0.06F);
		BodyPose armed = BodyPose.stand().hip(0, 3.0F, 1.4F).pelvis(0.62F).torso(0.14F, 1.0F, 0.16F).feet(-4.6F, 3.4F, 3.2F, -3.6F).knees(0.42F)
				.handL(1.2F, 0.2F, -8.9F, 0.0F).head(0.05F, 0, 0.08F);
		BodyPose strike = BodyPose.stand().hip(0, 2.2F, -2.0F).pelvis(-0.35F).torso(0.38F, -0.65F, -0.12F).feet(-4.6F, 3.4F, 3.2F, -3.6F).knees(0.42F)
				.lift(1.6F, 0).handL(4.0F, 7.0F, -1.4F, 0.3F);
		BodyPose recoil = BodyPose.stand().hip(0, 2.5F, -1.2F).pelvis(-0.25F).torso(0.3F, -0.55F, -0.08F).feet(-4.6F, 3.4F, 3.2F, -3.6F).knees(0.42F)
				.lift(0.8F, 0).handL(3.6F, 6.6F, -2.4F, 0.3F);
		BodyPose settle = BodyPose.stand().hip(0, 1.4F, 0).torso(0.08F, -0.1F, 0).feet(-3.0F, 1.6F, 2.6F, -1.8F).knees(0.32F).handL(1.6F, 6.0F, -4.0F, 0.2F);
		new BodyTrack().key(0, BodyPose.stand(), Ease.SMOOTH).key(T.pose, wind, Ease.IN_OUT).key(T.cock, armed, Ease.OUT_CUBIC)
				.key(T.launch, armed, Ease.LINEAR).key(T.hit, strike, Ease.OUT_EXPO).key(T.held, recoil, Ease.OUT_QUAD).key(T.back, settle, Ease.SMOOTH)
				.key(T.end, BodyPose.stand(), Ease.IN_OUT).at(t, f.body);
		tension(f.body, t, T, 0.6F);
		Hand h = f.right;
		// poing armé loin derrière, en diagonale vers l'extérieur et un peu en haut (vue de dos : le bras passe à côté de la
		// caméra au lieu de la traverser)
		float pull = (float) (c.redHawkPullBack / PX);
		strikeArm(h, f.body, s, t, T, -1.2F, 8.0F, 4.0F, -5.0F - 0.3F * pull, -0.06F * pull, pull, s.strikePoint(), Ease.OUT_QUINT, 2.4F, 0);
		// Haki : voile de concentration pendant la posture, propagation des doigts au coude pendant l'armement et la tension ;
		// il reste jusqu'au retour puis se retire
		float spread = BusoTimeline.FOCUS + BusoTimeline.SPREAD;
		if (t < T.pose) {
			h.haki = BusoTimeline.FOCUS * Ease.smooth(t / Math.max(1, T.pose));
		} else if (t < T.back) {
			h.haki = Mth.lerp(Ease.smooth((t - T.pose) / Math.max(1, T.launch - T.pose)), BusoTimeline.FOCUS, spread);
		} else {
			h.haki = spread * (1 - Ease.smooth((t - T.back) / Math.max(1, T.end - T.back)));
		}
		// feu : s'allume par la friction pendant la projection, au plus fort à l'impact, se dissipe juste après
		if (t >= T.launch) {
			float ignite = Ease.smooth((t - T.launch) / Math.max(0.5F, (T.hit - T.launch) * 0.6F));
			float out = Ease.smooth((t - T.hit - 1.0F) / 4.0F);
			h.fire = ignite * (1 - out);
			h.glow = Math.max(h.fire, 0.5F * (1 - Ease.smooth((t - T.hit - 1.0F) / 8.0F))) * (t >= T.launch ? 1 : 0);
		}
	}

	// ================================================================== Bazooka, Jet Bazooka

	/**
	 * Bazooka : jambes très écartées, centre de gravité bas, torse penché ; les deux bras s'étirent loin derrière (toujours
	 * attachés aux épaules, courbés sous la tension), paumes ouvertes ; le torse se redresse d'un coup, les deux paumes
	 * jaillissent ensemble et frappent au même instant ; elles reviennent ensemble. Jet : armement très court, projection
	 * quasi instantanée, brève pose finale bras tendus.
	 */
	static void bazooka(Frame f, ElasticArmState s, float t) {
		Times T = Times.of(s);
		boolean jet = s.jet();
		GomuConfig c = GomuConfig.get();
		f.phase = T.phase(t);
		BodyPose low = BodyPose.stand().hip(0, jet ? 3.6F : 4.0F, 1.4F).torso(jet ? 0.5F : 0.42F, 0, 0).feet(-4.8F, 1.2F, 4.8F, -1.4F).knees(0.48F)
				.head(-0.15F, 0, 0);
		BodyPose loaded = BodyPose.stand().hip(0, 4.4F, 2.0F).torso(jet ? 0.56F : 0.58F, 0, 0).feet(-4.8F, 1.2F, 4.8F, -1.4F).knees(0.5F)
				.head(-0.25F, 0, 0);
		BodyPose snap = BodyPose.stand().hip(0, 3.2F, -1.0F).torso(0.0F, 0, 0).feet(-4.8F, 1.2F, 4.8F, -1.4F).knees(0.45F).lift(0.8F, 0);
		BodyPose follow = BodyPose.stand().hip(0, 3.0F, -1.8F).torso(0.14F, 0, 0).feet(-4.8F, 1.2F, 4.8F, -1.4F).knees(0.45F).lift(1.4F, 0);
		BodyPose recoil = BodyPose.stand().hip(0, 3.3F, -0.9F).torso(0.06F, 0, 0).feet(-4.8F, 1.2F, 4.8F, -1.4F).knees(0.45F).lift(0.6F, 0);
		BodyPose settle = BodyPose.stand().hip(0, 1.6F, 0).torso(0.1F, 0, 0).feet(-3.4F, 0.6F, 3.4F, -0.6F).knees(0.35F);
		float snapAt = T.launch + (T.hit - T.launch) * 0.35F;
		new BodyTrack().key(0, BodyPose.stand(), Ease.SMOOTH).key(T.pose, low, Ease.IN_OUT).key(T.cock, loaded, Ease.OUT_CUBIC)
				.key(T.launch, loaded, Ease.LINEAR).key(snapAt, snap, Ease.OUT_EXPO).key(T.hit, follow, Ease.OUT_QUAD).key(T.held, recoil, Ease.OUT_QUAD)
				.key(T.back, settle, Ease.SMOOTH).key(T.end, BodyPose.stand(), Ease.IN_OUT).at(t, f.body);
		tension(f.body, t, T, 0.8F);
		double pull = (jet ? c.jetBazookaPullBack : c.bazookaPullBack) / PX;
		// les deux paumes côte à côte au contact (droite du joueur : (-dz, 0, dx) pour une direction (dx, dz))
		Vec3 dir = s.strikePoint().subtract(s.from);
		Vec3 rightW = new Vec3(-dir.z, 0, dir.x);
		rightW = rightW.lengthSqr() < 1.0E-6 ? new Vec3(1, 0, 0) : rightW.normalize();
		for (Hand h : new Hand[] {f.right, f.left}) {
			float side = h.right ? 1 : -1;
			Vec3 palmAt = s.strikePoint().add(rightW.scale(0.15 * side));
			strikeArm(h, f.body, s, t, T, -2.0F * side, 7.0F, 4.0F, (float) (-0.3 * pull) * side, -1.0F, (float) pull, palmAt, jet ? Ease.OUT_EXPO : Ease.OUT_QUAD,
					jet ? 2.0F : 4.0F, 0);
			// paumes ouvertes dès l'armement, tournées vers la cible, doigts vers le haut ; le poing se referme au retour
			if (t >= T.pose * 0.5F && t < T.back + 0.5F) {
				h.shape = ElasticArm.PALM;
				h.upX = 0;
				h.upY = -1;
				h.upZ = -0.15F;
			}
			// sous tension, les deux bras se courbent vers le bas
			if (t >= T.pose && t < T.launch) {
				h.bendDir(-0.2F * side, 1.0F, 0);
			}
		}
	}

	// ================================================================== Gatling, Jet Gatling

	/** Les 5 trajectoires du Gatling (dans le repère de la vue : droite, haut) : haut-gauche, haut-droite, centre, bas-gauche, bas-droite. */
	private static final float[][] LANES = {{-0.36F, 0.3F}, {0.36F, 0.3F}, {0.0F, 0.04F}, {-0.32F, -0.3F}, {0.32F, -0.3F}};
	/** Ordre des trajectoires (coups successifs, les deux bras confondus). */
	private static final int[] LANE_ORDER = {2, 1, 0, 4, 3, 2, 0, 1, 3, 4};
	/** Part du cycle d'un poing : extension, maintien sur la cible. */
	public static final float G_OUT = 0.42F, G_HOLD = 0.1F;

	public record Gat(int prep, int barrage, int fin, int recover, int punches, boolean jet, float period, float finalAt) {}

	public static Gat gat(ElasticArmState s) {
		int prep = s.phase(0), barrage = s.phase(1), fin = s.phase(2), recover = s.phase(3), punches = Math.max(2, s.phase(6));
		float period = Math.max(1.1F, 2.0F * barrage / punches);
		float finalAt = s.finalAt >= 0 ? s.finalAt : prep + barrage;
		return new Gat(prep, barrage, fin, recover, punches, s.phase(7) == 1, period, finalAt);
	}

	/**
	 * Gatling : genoux fléchis, torse penché, les deux bras reculent ; puis deux VRAIS bras qui alternent (le droit frappe,
	 * le gauche part, le droit revient, le gauche frappe...) sur 5 trajectoires, les épaules et le torse tournant un peu à
	 * chaque coup ; images rémanentes = les mêmes bras aux instants précédents, de plus en plus transparentes ; dernier coup
	 * plus fort ; récupération. Jet : posture basse ancrée, cadence bien plus haute, épaules qui vibrent.
	 */
	static void gatling(Frame f, ElasticArmState s, Player p, float t) {
		Gat g = gat(s);
		GomuConfig c = GomuConfig.get();
		boolean jet = g.jet;
		float fa = g.finalAt, hitF = fa + Math.max(1, g.fin) - 1, end = fa + g.fin + g.recover;
		f.phase = t < g.prep ? "anticipation" : t < fa ? "rafale" : t < hitF ? "coup final : accélération" : t < hitF + 1 ? "coup final : impact"
				: t < end ? "récupération" : "repos";
		BodyPose base = BodyPose.stand().hip(0, jet ? 4.2F : 3.0F, jet ? 1.0F : 0.8F).torso(jet ? 0.44F : 0.3F, 0, 0)
				.feet(jet ? -4.6F : -4.0F, jet ? 2.2F : 1.8F, jet ? 4.4F : 3.8F, jet ? -2.6F : -2.2F).knees(jet ? 0.5F : 0.45F);
		BodyPose wind = base.copy().torso(base.lean + 0.25F, 0.35F, 0).hip(0, base.hipY + 0.4F, base.hipZ + 0.8F);
		BodyPose fin = base.copy().torso(base.lean - 0.1F, -0.5F, -0.05F).hip(0, base.hipY - 0.4F, -1.6F).lift(1.2F, 0);
		BodyTrack b = new BodyTrack().key(0, BodyPose.stand(), Ease.SMOOTH).key(g.prep, base, Ease.OUT_CUBIC).key(fa, base, Ease.LINEAR)
				.key(fa + (hitF - fa) * 0.45F, wind, Ease.OUT_CUBIC).key(hitF, fin, Ease.OUT_EXPO).key(hitF + 1, fin, Ease.LINEAR)
				.key(end, BodyPose.stand(), Ease.IN_OUT);
		b.at(t, f.body);
		// pendant la rafale : le torse tourne d'un côté puis de l'autre à chaque coup, petits rebonds du bassin ; Jet : vibrations
		if (t > g.prep - 1 && t < fa + 1) {
			float w = Ease.smooth((t - g.prep + 1) / 2.0F) * (1 - Ease.smooth((t - fa) / 1.0F));
			float ph = (t - g.prep) / g.period - G_OUT;
			f.body.twist += -(jet ? 0.13F : 0.2F) * Mth.cos(Mth.TWO_PI * ph) * w;
			f.body.roll += (jet ? 0.04F : 0.05F) * Mth.sin(Mth.TWO_PI * ph) * w;
			f.body.hipY += 0.35F * Mth.abs(Mth.sin(Mth.TWO_PI * ph)) * w;
			f.body.hipZ += -0.4F * Mth.abs(Mth.cos(Mth.PI * ph)) * w;
			if (jet) {
				f.body.roll += (Mth.sin(t * 7.1F) * 0.035F + Mth.sin(t * 12.3F) * 0.02F) * w;
				f.body.hipX += Mth.sin(t * 9.7F) * 0.3F * w;
				f.body.headRoll += Mth.sin(t * 8.3F) * 0.03F * w;
			}
		}
		gatArm(f.right, s, p, g, t, false);
		gatArm(f.left, s, p, g, t, false);
		// images rémanentes : les vrais bras aux instants précédents (géométrie et peau), seulement pendant la rafale
		if (c.afterimages && t > g.prep && t < fa + 0.5F) {
			int n = Math.min(c.maxAfterimages, jet ? 5 : 3);
			float dt = jet ? 0.22F : 0.34F;
			for (int i = 1; i <= n; i++) {
				float tt = t - i * dt;
				if (tt <= g.prep) {
					break;
				}
				for (boolean right : new boolean[] {true, false}) {
					Hand gh = new Hand(right);
					gatArm(gh, s, p, g, tt, true);
					float fade = 1.0F - i / (float) (n + 1);
					gh.alpha = (jet ? 0.5F : 0.42F) * fade * fade * gh.alpha;
					if (gh.alpha > 0.03F) {
						f.ghosts.add(gh);
					}
				}
			}
		}
	}

	/** Un bras du Gatling au temps t (ghost : image rémanente, opacité selon l'extension). */
	static void gatArm(Hand h, ElasticArmState s, Player p, Gat g, float t, boolean ghost) {
		h.elastic = true;
		float side = h.right ? 1 : -1;
		float fa = g.finalAt, hitF = fa + Math.max(1, g.fin) - 1, end = fa + g.fin + g.recover;
		// garde : poings devant le torse ; armement : bras tirés en arrière
		float gx = 1.6F * side, gy = 4.6F, gz = -4.4F;
		float bx = -2.0F * side, by = 5.0F, bz = 7.0F;
		h.bendDir(0.3F * side, -1.0F, 0.1F);   // coude vers l'extérieur : les deux bras ne se gênent pas
		h.elbowOut = 0.35F;
		if (t < g.prep) {
			h.lerpLocal(0, 8.0F, 0, bx, by, bz, Ease.inOutCubic(t / Math.max(1, g.prep)));
			return;
		}
		if (t < fa) {
			float u = (t - g.prep) / g.period - (h.right ? 0 : 0.5F);
			if (u < 0) {
				// le bras gauche attend son premier coup en arrière, puis vient en garde
				h.lerpLocal(bx, by, bz, gx, gy, gz, Ease.smooth(1 + u * 2));
				if (ghost) {
					h.alpha = 0;
				}
				return;
			}
			int k = Mth.floor(u);
			float x = u - k;
			Vec3 target = gatTarget(s, p, h.right ? 0 : 1, k);
			// départ de chaque coup : la garde (le tout premier part de l'armement)
			float sx = k == 0 ? bx : gx, sy = k == 0 ? by : gy, sz = k == 0 ? bz : gz;
			float ext;
			if (x < G_OUT) {
				float e = x / G_OUT;
				ext = Ease.outCubic(e);
				h.lerpLocal(sx, sy, sz, gx, gy, gz, Ease.smooth(e * 2));
				h.bend = 2.0F * Mth.sin(Mth.PI * e) * (1 - ext);
			} else if (x < G_OUT + G_HOLD) {
				ext = 1;
				h.local(gx, gy, gz);
				h.squash = 0.82F;
			} else {
				float e = (x - G_OUT - G_HOLD) / (1 - G_OUT - G_HOLD);
				ext = 1 - Ease.IN_QUAD.apply(e);
				h.local(gx, gy, gz);
				h.bend = 1.2F * Mth.sin(Mth.PI * e);
				h.waveAmp = 0.05F * Mth.sin(Mth.PI * e);
				h.waveCount = 1.5F;
				h.wavePhase = e * 8;
			}
			h.world = target;
			h.toWorld = ext;
			if (ghost) {
				h.alpha = Ease.smooth((ext - 0.25F) / 0.5F);
			}
			return;
		}
		if (ghost) {
			h.alpha = 0;
			return;
		}
		// coup final : le gauche revient en garde, le droit s'arme une fraction de seconde puis frappe plus fort
		if (!h.right) {
			if (t < end - g.recover) {
				h.local(gx, gy + 0.6F, gz + 1.0F);
			} else {
				h.lerpLocal(gx, gy + 0.6F, gz + 1.0F, 0, 8.0F, 0, Ease.smooth((t - end + g.recover) / Math.max(1, g.recover)));
			}
			return;
		}
		Vec3 target = s.impact != null && s.impactT >= fa - 0.5F ? s.impact : s.from.add(s.target.subtract(s.from).scale(0.6));
		float cock = fa + (hitF - fa) * 0.45F;
		if (t < cock) {
			h.lerpLocal(gx, gy, gz, -3.0F, 3.0F, 9.0F, Ease.outCubic((t - fa) / Math.max(0.3F, cock - fa)));
			h.bend = 2.0F;
		} else if (t < hitF) {
			float x = (t - cock) / Math.max(0.3F, hitF - cock);
			h.local(-3.0F, 3.0F, 9.0F);
			h.world = target;
			h.toWorld = Ease.OUT_EXPO.apply(x);
			h.bend = 2.5F * Mth.sin(Mth.PI * x) * (1 - x);
		} else if (t < hitF + 1) {
			h.local(gx, gy, gz);
			h.world = target;
			h.toWorld = 1;
			h.squash = 0.8F;
		} else {
			float x = (t - hitF - 1) / Math.max(1, end - hitF - 1);
			float k = Ease.IN_CUBIC.apply(Math.min(1, x * 1.6F));
			h.local(Mth.lerp(Ease.smooth(x), gx, 0), Mth.lerp(Ease.smooth(x), gy, 8.0F), Mth.lerp(Ease.smooth(x), gz, 0));
			h.world = target;
			h.toWorld = 1 - k;
			h.waveAmp = 0.2F * Mth.sin(Mth.PI * Math.min(1, x * 1.6F));
			h.waveCount = 2.5F;
			h.wavePhase = x * 10;
		}
	}

	/** Instant (ticks depuis le début) où le poing (bras arm, coup k) arrive sur sa cible. */
	public static float gatArrival(Gat g, int arm, int k) {
		return g.prep + (k + (arm == 0 ? 0 : 0.5F) + G_OUT) * g.period;
	}

	/**
	 * Point frappé par le coup k du bras arm : une des 5 trajectoires autour de la cible visée, du côté du bras (créature visible dans le
	 * cône, sinon le point visé, arrêté par le premier bloc). Mémorisé (les rémanences repassent par les mêmes points).
	 */
	public static Vec3 gatTarget(ElasticArmState s, Player player, int arm, int k) {
		long key = (long) arm << 32 | (k & 0xFFFFFFFFL);
		Vec3 known = s.punches.get(key);
		if (known != null) {
			return known;
		}
		if (s.punches.size() > 4096) {
			s.punches.clear();
		}
		Random rnd = new Random(player.getId() * 31L + arm * 7919L + k * 104729L);
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		double range = Math.max(2.0, s.from.distanceTo(s.target));
		Vec3 r = ElasticArmMesh.perp(new Vec3(-look.z, 0, look.x), look);
		Vec3 center;
		if (!s.coneTargets.isEmpty()) {
			// plusieurs cibles : triées de gauche à droite ; le bras droit ne frappe que celles de droite, le gauche celles de
			// gauche (celle du milieu est partagée quand elles sont en nombre impair)
			List<Vec3> sorted = new ArrayList<>(s.coneTargets);
			sorted.sort(Comparator.comparingDouble(c -> c.subtract(eye).dot(r)));
			int n = sorted.size(), half = (n + 1) / 2;
			Vec3 c = sorted.get((arm == 0 ? n - half : 0) + Math.floorMod(k, half));
			center = c.add(ElasticArmMesh.norm(eye.subtract(c), look.scale(-1)).scale(0.35));
		} else {
			Vec3 end = eye.add(look.scale(range * 0.62));
			var level = Minecraft.getInstance().level;
			if (level != null) {
				BlockHitResult bh = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
				if (bh.getType() == HitResult.Type.BLOCK) {
					end = bh.getLocation().subtract(look.scale(0.2));
				}
			}
			center = end;
		}
		Vec3 u = r.cross(look).normalize();
		if (u.y < 0) {
			u = u.scale(-1);
		}
		float[] lane = LANES[LANE_ORDER[Math.floorMod(2 * k + arm, LANE_ORDER.length)]];
		double spread = s.coneTargets.isEmpty() ? 0.75 : 0.55;
		// chaque poing frappe de SON côté (le droit à droite de la cible, le gauche à gauche, même au centre) : les deux bras
		// ne se croisent jamais
		double side = arm == 0 ? 1 : -1;
		double lx = side * Math.max(0.14, Math.abs(lane[0])) * spread + (rnd.nextDouble() - 0.5) * 0.12;
		Vec3 at = center.add(r.scale(lx)).add(u.scale(lane[1] * spread + (rnd.nextDouble() - 0.5) * 0.1));
		s.punches.put(key, at);
		return at;
	}

	// ================================================================== Rocket

	/**
	 * Rocket : les deux bras filent vers la surface visée, les mains l'agrippent (elles ne bougent plus) ; posture de tension
	 * (jambes fléchies, corps penché vers le point, bras tendus) ; les bras se contractent brutalement : le corps part comme
	 * une fronde, les jambes suivent, le torse orienté vers la destination ; les bras raccourcissent en approchant ; les mains
	 * lâchent près du point (l'élan continue) et les bras reviennent en ondulant.
	 */
	static void rocket(Frame f, ElasticArmState s, Player p, float t) {
		int grab = Math.max(1, s.phase(0)), tension = s.phase(1);
		float fly = grab + tension;
		float rel = s.endT();
		f.phase = rel >= 0 && t >= rel ? "lâcher et retour" : t < grab ? "accroche" : t < fly ? "tension" : "propulsion";
		BodyPose reach = BodyPose.stand().hip(0, 1.4F, 0.4F).torso(0.18F, 0, 0).feet(-2.8F, 1.6F, 2.8F, -1.6F).knees(0.3F);
		BodyPose tense = BodyPose.stand().hip(0, 4.6F, 2.0F).torso(0.36F, 0, 0).feet(-4.0F, 2.2F, 3.6F, -2.0F).knees(0.5F).head(-0.1F, 0, 0);
		BodyPose launch = BodyPose.stand().hip(0, 0.5F, 0).torso(0.12F, 0, 0).feet(-2.2F, 5.0F, 2.6F, 3.0F).lift(3.0F, 1.8F).knees(0.15F);
		BodyPose flying = BodyPose.stand().hip(0, 0.6F, 0).torso(0.1F, 0, 0).feet(-2.4F, 4.6F, 2.2F, 2.4F).lift(2.6F, 3.4F).knees(0.12F);
		BodyTrack b = new BodyTrack().key(0, BodyPose.stand(), Ease.SMOOTH).key(grab, reach, Ease.OUT_CUBIC).key(grab + 1.5F, tense, Ease.OUT_CUBIC)
				.key(fly, tense, Ease.LINEAR).key(fly + 1.5F, launch, Ease.OUT_EXPO).key(fly + 5, flying, Ease.SMOOTH);
		b.at(t, f.body);
		if (t >= grab && t < fly) {
			float w = Ease.smooth((t - grab) / 1.5F);
			f.body.hipX += Mth.sin(t * 10.1F) * 0.2F * w;
			f.body.roll += Mth.sin(t * 8.7F) * 0.025F * w;
		}
		if (t >= fly - 0.5F) {
			// les jambes battent un peu dans l'air
			float w = Ease.smooth((t - fly) / 3.0F);
			f.body.footRZ += Mth.sin(t * 0.9F) * 0.8F * w;
			f.body.footLZ -= Mth.sin(t * 0.9F) * 0.8F * w;
		}
		// tout le corps se couche vers le point d'accroche pendant la propulsion
		Vec3 d = s.target.subtract(p.position().add(0, 0.9, 0));
		double len = d.length();
		double elev = len < 1.0E-3 ? 0 : Math.toDegrees(Math.asin(Mth.clamp(d.y / len, -1, 1)));
		float flyLean = (float) Mth.clamp(90.0 - elev, 0, 75) * 0.85F;
		float into = Ease.smooth((t - fly) / 3.0F);
		f.wholeLean = flyLean * into;
		float relax = 0;
		if (rel >= 0) {
			relax = Ease.smooth((t - rel) / 6.0F);
			f.wholeLean *= 1 - relax;
			f.body.lerp(f.body.copy(), BodyPose.stand(), relax);
		}
		if (s.anchorSide == null) {
			Vec3 dd = s.target.subtract(p.position());
			Vec3 side = new Vec3(-dd.z, 0, dd.x);
			s.anchorSide = side.lengthSqr() < 1.0E-6 ? new Vec3(1, 0, 0) : side.normalize();
		}
		for (Hand h : new Hand[] {f.right, f.left}) {
			float side = h.right ? 1 : -1;
			h.elastic = true;
			h.elbowOut = 0.3F;
			h.bendDir(-0.3F * side, -1.0F, 0);
			Vec3 anchor = s.target.add(s.anchorSide.scale(h.right ? 0.24 : -0.24));
			h.palmFacing = s.anchorNormal == null ? null : s.anchorNormal.scale(-1);
			h.shape = ElasticArm.GRIP;
			float gx = 1.0F * side, gy = 5.0F, gz = -4.0F;
			if (rel >= 0 && t >= rel) {
				// lâcher : retour élastique vers le corps
				float x = Mth.clamp((t - rel) / 5.0F, 0, 1);
				h.local(Mth.lerp(Ease.smooth(x), gx, 0), Mth.lerp(Ease.smooth(x), gy, 8.0F), Mth.lerp(Ease.smooth(x), gz, 0));
				h.world = t >= grab ? anchor : anchor;
				h.toWorld = 1 - Ease.IN_CUBIC.apply(x);
				h.waveAmp = (float) (Math.min(0.5, 0.15 + 0.02 * len) * Mth.sin(Mth.PI * x) * GomuConfig.get().bounceIntensity);
				h.waveCount = (float) Mth.clamp(len / 3.5, 1.5, 4);
				h.wavePhase = x * 9.0F;
				h.shape = x < 0.5F ? ElasticArm.GRIP : ElasticArm.FIST;
			} else if (t < grab) {
				float k = Ease.outCubic(t / grab);
				h.local(gx, gy, gz);
				h.world = anchor;
				h.toWorld = k;
				h.bend = 2.0F * Mth.sin(Mth.PI * k);
				h.shape = k > 0.5F ? ElasticArm.GRIP : ElasticArm.PALM;
				h.palmFacing = null;
			} else {
				// mains accrochées : immobiles ; le bras tendu tremble (tension), puis se raccourcit avec la distance
				h.local(gx, gy, gz);
				h.world = anchor;
				h.toWorld = 1;
				h.shake = t < fly ? 0.45F : 0.15F;
			}
		}
	}

	// ================================================================== Gear Second : sortie de la transformation

	/**
	 * Fin du passage en Gear Second (t = ticks depuis l'appui sur B, à partir de G2_RISE) : il se relève dans une posture de
	 * combat plus dynamique (jambes écartées, genoux souples, poings levés en garde), la garde un instant, puis se détend.
	 * null hors de cette fenêtre. g2 : la pose du passage au moment où il se relève (Gear2Rig converti).
	 */
	/**
	 * Pose du passage en Gear Second au moment où il se relève (Gear2Rig à G2_RISE : hanches basses et reculées, torse très
	 * penché, poing droit contre le sol, main gauche sur le genou gauche, tête baissée), exprimée en BodyPose.
	 */
	public static BodyPose gear2Crouch(boolean slim) {
		BodyPose g = BodyPose.stand().hip(0, 4.0F, 2.5F).torso(1.4F, 0, 0).feet(-5.0F, -0.5F, 5.0F, -0.5F).knees(0.5F).head(0.3F, 0, 0);
		Skeleton sk = Skeleton.solve(g, slim, false, false);
		org.joml.Quaternionf inv = new org.joml.Quaternionf(sk.torso).conjugate();
		org.joml.Vector3f fist = inv.transform(new org.joml.Vector3f(-5.4F, 23.4F, -9.8F).sub(sk.rightArm.pivot));
		org.joml.Vector3f knee = inv.transform(new org.joml.Vector3f(sk.leftLeg.joint).add(0.3F, -1.6F, -0.2F).sub(sk.leftArm.pivot));
		return g.handR(fist.x, fist.y, fist.z, 0.0F).handL(knee.x, knee.y, knee.z, 0.4F);
	}

	public static BodyPose gear2Stance(float t, BodyPose g2) {
		float rise = GomuAbilities.G2_RISE, end = GomuAbilities.G2_TRANSFORM;
		if (t < rise || t > end + 18) {
			return null;
		}
		BodyPose up = BodyPose.stand().hip(0, 3.4F, 1.0F).torso(0.5F, 0.0F, 0).feet(-4.4F, 0.8F, 4.4F, -0.8F).knees(0.5F).head(-0.35F, 0, 0)
				.handR(-1.0F, 7.0F, -4.0F, 0.2F).handL(1.0F, 7.0F, -4.0F, 0.2F);
		BodyPose stance = BodyPose.stand().hip(0, 2.6F, 0.6F).pelvis(0.18F).torso(0.22F, 0.16F, 0).feet(-3.8F, 2.4F, 3.4F, -2.6F).knees(0.45F)
				.handR(3.0F, 1.4F, -6.2F, 0.35F).handL(3.4F, 0.6F, -7.0F, 0.3F);
		BodyPose out = new BodyPose();
		new BodyTrack().key(rise, g2, Ease.LINEAR).key(rise + 3, up, Ease.OUT_CUBIC).key(end + 1, stance, Ease.OUT_BACK).key(end + 9, stance, Ease.LINEAR)
				.key(end + 18, BodyPose.stand(), Ease.IN_OUT).at(t, out);
		if (t > end && t < end + 10) {
			// garde vivante : petits rebonds sur les appuis
			float w = Ease.smooth((t - end) / 2.0F) * (1 - Ease.smooth((t - end - 7) / 3.0F));
			out.hipY += Mth.abs(Mth.sin((t - end) * 0.55F)) * 0.6F * w;
		}
		return out;
	}
}
