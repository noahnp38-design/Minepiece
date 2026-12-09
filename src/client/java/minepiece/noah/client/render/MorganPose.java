package minepiece.noah.client.render;

import minepiece.noah.entity.MorganEntity;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Pose de Morgan à un instant donné : tous les angles du squelette (buste qui penche, tourne et roule autour des
 * hanches, tête, bras droit + coude + hache, bras gauche + coude, jambes + genoux), calculés sans rien dessiner. Le
 * rendu ({@link MorganRenderer}) les applique au modèle, et les effets ({@link MorganFx}) s'en servent pour savoir où
 * sont vraiment la lame et la tête (traînée de la hache, reflet, étoiles).
 *
 * Chaque action est une suite de poses-clés reliées par des courbes (pas de saccade entre deux clés) : élan, armé,
 * frappe qui accélère et s'arrête net à l'impact, pose tenue, puis retour. Les appuis sont calculés : les hanches
 * descendent juste assez pour que le pied le plus bas touche le sol (il fléchit, se fend, met un genou à terre).
 *
 * Repère du modèle (pixels) : y vers le bas (pieds en 24), l'avant est en -z, son côté droit (la hache) en -x.
 */
public final class MorganPose {
	/** Taille du modèle par rapport à un joueur. */
	public static final float SCALE = 1.1F;
	private static final float PI = (float) Math.PI;

	public static final int LEAN = 0, TWIST = 1, ROLL = 2, HIP_X = 3, HIP_Z = 4, LIFT = 5, HEAD_X = 6, HEAD_Y = 7, HEAD_Z = 8, LOOK = 9,
			R_ARM_X = 10, R_ARM_Y = 11, R_ARM_Z = 12, R_ELBOW = 13, AXE = 14, L_ARM_X = 15, L_ARM_Y = 16, L_ARM_Z = 17, L_ELBOW = 18,
			R_LEG_X = 19, R_LEG_Y = 20, R_LEG_Z = 21, R_KNEE = 22, L_LEG_X = 23, L_LEG_Y = 24, L_LEG_Z = 25, L_KNEE = 26, SHRUG = 27,
			N = 28;

	/** Angles (radians) et décalages (pixels) de la pose, indexés par les constantes ci-dessus. */
	public final float[] v = new float[N];

	// Squelette résolu (pixels du modèle) : points d'attache et orientations, remplis par solve().
	public final Vector3f hips = new Vector3f(), headPos = new Vector3f(), rArmPos = new Vector3f(), lArmPos = new Vector3f(),
			rLegPos = new Vector3f(), lLegPos = new Vector3f();
	public final Quaternionf qTorso = new Quaternionf(), qHead = new Quaternionf(), qRArm = new Quaternionf(), qLArm = new Quaternionf(),
			qRLeg = new Quaternionf(), qLLeg = new Quaternionf();
	/** Angles d'Euler (x, y, z) des bras, équivalents à qRArm / qLArm, pour les pièces du modèle. */
	public final Vector3f rArmRot = new Vector3f(), lArmRot = new Vector3f();

	// ------------------------------------------------------------------ poses-clés

	private static final int SMOOTH = 0, STOP = 1, HIT = 2;
	/** Marqueurs : la pose normale du moment (marche / repos) et la pose de course de la ruée. */
	private static final float[] BASE = new float[0], RUN = new float[0];

	/** Une pose-clé à l'instant t (ticks). STOP : il s'y arrête ; HIT : il y arrive lancé et s'arrête net (impact). */
	private record Key(float t, float[] pose, int mode) {}

	private static Key key(float t, float[] pose, int mode) {
		return new Key(t, pose, mode);
	}

	/** Copie de « from » avec les valeurs données (indice, valeur, indice, valeur…). */
	private static float[] P(float[] from, float... kv) {
		float[] p = from.clone();
		for (int i = 0; i + 1 < kv.length; i += 2) p[(int) kv[i]] = kv[i + 1];
		return p;
	}

	/** Les deux jambes fléchies de « a » (cuisse en avant, tibia en arrière : les pieds restent sous les hanches). */
	private static float[] crouch(float[] p, float a) {
		p[R_LEG_X] = -a;
		p[L_LEG_X] = -a;
		p[R_KNEE] = 2.0F * a;
		p[L_KNEE] = 2.0F * a;
		return p;
	}

	/** Bras-hache entre la pose « sur l'épaule » (k = 0) et « tendu sur le côté, lame vers l'avant » (k = 1). */
	private static float[] lariat(float[] p, float k) {
		p[R_ARM_X] = -2.75F + (2.75F - 0.3F) * k;
		p[R_ARM_Z] = -0.3F + (1.35F + 0.3F) * k;
		p[R_ELBOW] = -2.6F + (2.6F - 0.15F) * k;
		p[AXE] = -0.5F + (0.5F - PI) * k;
		return p;
	}

	/** Debout, hache sur l'épaule : coude levé devant, avant-bras posé en travers de l'épaule, lame couchée en arrière. */
	private static final float[] STAND = stand();

	private static float[] stand() {
		float[] p = new float[N];
		p[LEAN] = 0.04F;
		p[LOOK] = 1.0F;
		p[R_ARM_X] = -2.75F;
		p[R_ARM_Z] = -0.3F;
		p[R_ELBOW] = -2.6F;
		p[AXE] = -0.5F;
		p[L_ARM_X] = 0.03F;
		p[L_ARM_Z] = -0.14F;
		p[L_ELBOW] = -0.2F;
		p[R_LEG_Y] = 0.1F;
		p[L_LEG_Y] = -0.1F;
		p[R_LEG_Z] = 0.05F;
		p[L_LEG_Z] = -0.05F;
		return p;
	}

	/** Durée (ticks) pendant laquelle la pose d'une action se fond dans la pose normale, après la fin de l'action. */
	public static final float SWING_TAIL = 5.0F, SLAM_TAIL = 6.0F, CHARGE_END_TAIL = 5.0F, DAZED_TAIL = 6.0F, ROAR_TAIL = 6.0F;

	/*
	 * Coup de hache : il arme (buste tourné, hache qui se déplie de l'épaule), la lève haut derrière lui, puis les hanches
	 * partent d'abord, le bras suit et s'abat pendant qu'il se fend sur la jambe gauche ; la lame se plante, il tient la
	 * pose, puis la ramène sur l'épaule.
	 */
	private static final float[] SWING_HIT_POSE = P(STAND, LEAN, 0.44F, TWIST, -0.22F, HIP_Z, -4.5F, R_ARM_X, -1.45F, R_ARM_Z, 0.05F,
			R_ELBOW, -0.05F, AXE, 0.0F, L_ARM_X, 0.7F, L_ARM_Z, -0.35F, L_ELBOW, -1.3F, L_LEG_X, -0.8F, L_KNEE, 0.9F, R_LEG_X, 0.5F,
			R_KNEE, 0.3F, HEAD_X, 0.12F);
	private static final Key[] SWING = {
			key(0.0F, BASE, STOP),
			key(3.0F, crouch(P(STAND, LEAN, -0.06F, TWIST, 0.3F, R_ARM_X, -2.85F, R_ARM_Z, -0.2F, R_ELBOW, -1.9F, AXE, -0.3F,
					L_ARM_X, -0.55F, L_ARM_Z, -0.25F, L_ELBOW, -0.7F, SHRUG, 0.5F), 0.42F), SMOOTH),
			key(6.5F, P(STAND, LEAN, -0.22F, TWIST, 0.42F, R_ARM_X, -3.05F, R_ARM_Z, -0.1F, R_ELBOW, -0.5F, AXE, 0.0F,
					L_ARM_X, -1.2F, L_ARM_Z, -0.2F, L_ELBOW, -0.35F, L_LEG_X, -0.18F, R_LEG_X, 0.12F, SHRUG, 1.0F), SMOOTH),
			key(8.0F, P(STAND, LEAN, -0.08F, TWIST, 0.1F, HIP_Z, -1.5F, R_ARM_X, -2.75F, R_ARM_Z, 0.05F, R_ELBOW, -0.2F, AXE, 0.0F,
					L_ARM_X, -0.8F, L_ELBOW, -0.6F, L_LEG_X, -0.4F, L_KNEE, 0.3F, R_LEG_X, 0.15F, R_KNEE, 0.1F), SMOOTH),
			key(MorganEntity.SWING_HIT, SWING_HIT_POSE, HIT),
			key(13.0F, P(SWING_HIT_POSE, LEAN, 0.5F, R_ARM_X, -1.44F), STOP),
			key(15.5F, P(SWING_HIT_POSE, LEAN, 0.3F, TWIST, -0.05F, HIP_Z, -2.5F, R_ARM_X, -1.75F, R_ELBOW, -0.7F, L_ARM_X, 0.3F,
					L_ELBOW, -0.8F, L_LEG_X, -0.55F, L_KNEE, 0.6F, R_LEG_X, 0.3F, R_KNEE, 0.25F, HEAD_X, 0.0F), SMOOTH),
			key(19.0F, crouch(P(STAND, LEAN, 0.1F, R_ARM_X, -2.45F, R_ARM_Z, -0.15F, R_ELBOW, -1.9F, AXE, -0.3F, L_ARM_X, 0.1F,
					L_ELBOW, -0.5F), 0.1F), SMOOTH),
			key(MorganEntity.SWING_LENGTH + SWING_TAIL, BASE, STOP)};

	/*
	 * Frappe sismique : il se ramasse, lève la hache à deux mains très haut derrière la tête, buste cambré, se hisse sur
	 * la pointe des pieds, puis s'abat de tout son poids, un genou à terre ; il reste planté là, puis se relève lourdement.
	 */
	private static final float[] SLAM_TOP = P(STAND, LEAN, -0.3F, R_ARM_X, -3.2F, R_ARM_Z, -0.05F, R_ELBOW, -0.55F, AXE, 0.0F,
			L_ARM_X, -3.0F, L_ARM_Z, -0.3F, L_ELBOW, -0.6F, SHRUG, 1.2F, R_LEG_Z, 0.12F, L_LEG_Z, -0.12F);
	private static final float[] SLAM_HIT_POSE = P(STAND, LEAN, 0.62F, HIP_Z, -2.0F, R_ARM_X, -2.05F, R_ARM_Z, 0.0F, R_ELBOW, -0.1F,
			AXE, 0.0F, L_ARM_X, -1.85F, L_ARM_Y, 0.3F, L_ELBOW, -0.25F, L_LEG_X, -1.4F, L_KNEE, 1.45F, R_LEG_X, 0.35F, R_KNEE, 1.3F,
			HEAD_X, 0.3F);
	private static final Key[] SLAM = {
			key(0.0F, BASE, STOP),
			key(4.0F, crouch(P(STAND, LEAN, 0.3F, R_ARM_X, -2.3F, R_ARM_Z, -0.2F, R_ELBOW, -1.9F, AXE, -0.3F, L_ARM_X, -1.1F,
					L_ARM_Y, 0.3F, L_ELBOW, -1.3F), 0.6F), SMOOTH),
			key(12.0F, SLAM_TOP, SMOOTH),
			key(16.0F, P(SLAM_TOP, LEAN, -0.38F, R_ARM_X, -3.3F, R_ELBOW, -0.4F, LIFT, 1.2F), STOP),
			key(MorganEntity.SLAM_HIT, SLAM_HIT_POSE, HIT),
			key(23.0F, P(SLAM_HIT_POSE, LEAN, 0.68F, R_ARM_X, -2.1F, L_ARM_X, -1.9F), STOP),
			key(28.0F, P(SLAM_HIT_POSE, LEAN, 0.5F, R_ARM_X, -1.95F, R_ELBOW, -0.3F, L_ARM_X, -1.2F, L_ELBOW, -0.8F, HEAD_X, 0.05F), SMOOTH),
			key(MorganEntity.SLAM_LENGTH, crouch(P(STAND, LEAN, 0.22F, R_ARM_X, -2.3F, R_ELBOW, -1.7F, AXE, -0.3F, L_ARM_X, -0.2F,
					L_ELBOW, -0.5F), 0.5F), SMOOTH),
			key(MorganEntity.SLAM_LENGTH + SLAM_TAIL, BASE, STOP)};

	/*
	 * Ruée, préparation : comme un taureau, il frappe le sol du pied droit puis du pied gauche (ticks 3 et 8, avec le
	 * son et l'onde au sol), en déployant le bras-hache sur le côté, puis se ramasse en position de départ.
	 */
	private static final Key[] CHARGE = {
			key(0.0F, BASE, STOP),
			key(1.6F, lariat(P(STAND, R_LEG_X, -0.95F, R_KNEE, 1.5F, LEAN, 0.14F, ROLL, 0.06F, HIP_X, 0.8F, L_ARM_X, -0.3F,
					L_ELBOW, -1.0F), 0.2F), SMOOTH),
			key(3.0F, lariat(P(STAND, R_LEG_X, -0.3F, R_KNEE, 0.35F, L_LEG_X, 0.12F, L_KNEE, 0.25F, LEAN, 0.24F, L_ARM_X, -0.2F,
					L_ELBOW, -1.1F), 0.45F), HIT),
			key(6.4F, lariat(P(STAND, L_LEG_X, -0.95F, L_KNEE, 1.5F, R_LEG_X, -0.2F, R_KNEE, 0.4F, LEAN, 0.3F, ROLL, -0.06F,
					HIP_X, -0.8F, L_ARM_X, -0.4F, L_ELBOW, -1.2F), 0.7F), SMOOTH),
			key(8.0F, lariat(P(STAND, L_LEG_X, -0.4F, L_KNEE, 0.5F, R_LEG_X, 0.2F, R_KNEE, 0.35F, LEAN, 0.38F, L_ARM_X, -0.5F,
					L_ELBOW, -1.2F), 0.9F), HIT),
			key(12.0F, lariat(P(STAND, TWIST, 0.25F, LEAN, 0.56F, L_LEG_X, -0.75F, L_KNEE, 1.15F, R_LEG_X, 0.5F, R_KNEE, 0.7F,
					L_ARM_X, -0.9F, L_ELBOW, -1.3F, HEAD_X, 0.15F), 1.0F), SMOOTH),
			key(MorganEntity.CHARGE_RUN, RUN, STOP)};

	/* Fin de ruée : il plante les deux pieds devant lui, penché en arrière, le bras-hache finit de faucher ; puis il se redresse. */
	private static final float[] SKID = lariat(P(STAND, TWIST, -0.55F, LEAN, -0.24F, HIP_Z, 1.5F, L_LEG_X, -1.1F, L_KNEE, 0.5F,
			R_LEG_X, -0.55F, R_KNEE, 1.45F, L_ARM_X, 0.5F, L_ARM_Z, -0.75F, L_ELBOW, -0.5F), 1.0F);
	private static final Key[] CHARGE_END = {
			key(0.0F, RUN, STOP),
			key(2.5F, P(SKID, R_ARM_X, -0.7F, R_ARM_Z, 1.15F), SMOOTH),
			key(7.0F, P(SKID, R_ARM_X, -0.7F, R_ARM_Z, 1.15F, LEAN, -0.14F, TWIST, -0.35F), STOP),
			key(11.5F, P(STAND, L_LEG_X, -0.35F, L_KNEE, 0.35F, R_LEG_X, 0.05F, R_KNEE, 0.3F, LEAN, 0.06F, R_ARM_X, -1.5F,
					R_ARM_Z, 0.6F, R_ELBOW, -1.4F, AXE, -1.8F), SMOOTH),
			key(MorganEntity.CHARGE_END_LENGTH + CHARGE_END_TAIL, BASE, STOP)};

	/*
	 * Sonné : il s'écrase contre le mur, rebondit en arrière, puis titube, genoux fléchis, le bras-hache ballant et la
	 * main gauche sur le visage ; à la fin il secoue la tête et se reprend.
	 */
	private static final float[] WOBBLE = crouch(P(STAND, LOOK, 0.0F, LEAN, 0.14F, R_ARM_X, 0.15F, R_ARM_Z, 0.25F, R_ELBOW, -0.35F,
			AXE, -PI / 2.0F, L_ARM_X, -1.55F, L_ARM_Y, 0.55F, L_ELBOW, -1.75F, HEAD_X, 0.25F), 0.26F);
	private static final Key[] DAZED = {
			key(0.0F, RUN, STOP),
			key(1.5F, P(STAND, LOOK, 0.0F, LEAN, -0.06F, TWIST, -0.25F, HEAD_X, -0.55F, R_ARM_X, -0.9F, R_ARM_Z, 1.0F, R_ELBOW, -0.3F,
					AXE, -PI, L_ARM_X, -1.7F, L_ARM_Z, -0.5F, L_ELBOW, -0.5F), HIT),
			key(5.0F, P(STAND, LOOK, 0.0F, LEAN, -0.32F, HEAD_X, -0.25F, HIP_Z, 2.0F, R_LEG_X, 0.4F, R_KNEE, 0.35F, L_LEG_X, -0.25F,
					L_KNEE, 0.3F, R_ARM_X, 0.1F, R_ARM_Z, 0.35F, R_ELBOW, -0.25F, AXE, -PI / 2.0F, L_ARM_X, -0.4F, L_ARM_Z, -0.6F,
					L_ELBOW, -0.4F), SMOOTH),
			key(10.0F, WOBBLE, SMOOTH),
			key(38.0F, WOBBLE, STOP),
			key(45.0F, P(STAND, LOOK, 0.6F, LEAN, 0.08F, R_ARM_X, -1.2F, R_ARM_Z, 0.0F, R_ELBOW, -1.0F, AXE, -1.0F, L_ARM_X, -0.3F,
					L_ELBOW, -0.6F), SMOOTH),
			key(MorganEntity.DAZED_LENGTH + DAZED_TAIL, BASE, STOP)};

	/* Rugissement (il s'enrage) : il se ramasse, poings serrés, puis se déploie d'un coup, bras écartés, tête renversée. */
	private static final float[] ROAR_POSE = P(STAND, LEAN, -0.3F, HEAD_X, -0.6F, LOOK, 0.3F, R_LEG_Z, 0.24F, L_LEG_Z, -0.24F,
			R_ARM_X, 0.15F, R_ARM_Y, 1.2F, R_ARM_Z, 1.38F, R_ELBOW, -0.95F, AXE, -0.6F, L_ARM_X, 0.15F, L_ARM_Y, -1.2F, L_ARM_Z, -1.38F,
			L_ELBOW, -1.05F, SHRUG, 1.2F);
	private static final Key[] ROAR = {
			key(0.0F, BASE, STOP),
			key(5.0F, crouch(P(STAND, LEAN, 0.38F, HEAD_X, 0.35F, LOOK, 0.5F, R_ARM_X, -1.0F, R_ARM_Z, 0.15F, R_ELBOW, -1.9F,
					AXE, -1.2F, L_ARM_X, -0.7F, L_ARM_Z, -0.15F, L_ELBOW, -1.9F, SHRUG, -0.3F), 0.3F), SMOOTH),
			key(MorganEntity.ROAR_BURST, ROAR_POSE, HIT),
			key(22.0F, P(ROAR_POSE, LEAN, -0.36F, HEAD_X, -0.68F), STOP),
			key(27.0F, crouch(P(STAND, LEAN, 0.1F, R_ARM_X, -1.6F, R_ARM_Z, 0.3F, R_ELBOW, -1.6F, L_ARM_Z, -0.4F, L_ELBOW, -0.6F),
					0.1F), SMOOTH),
			key(MorganEntity.ROAR_LENGTH + ROAR_TAIL, BASE, STOP)};

	private static Key[] keysOf(int action) {
		return switch (action) {
			case MorganEntity.ACTION_SWING -> SWING;
			case MorganEntity.ACTION_SLAM -> SLAM;
			case MorganEntity.ACTION_CHARGE -> CHARGE;
			case MorganEntity.ACTION_CHARGE_END -> CHARGE_END;
			case MorganEntity.ACTION_DAZED -> DAZED;
			case MorganEntity.ACTION_ROAR -> ROAR;
			default -> null;
		};
	}

	/** Début et fin (ticks de l'action) du passage de la lame qui laisse une traînée ; null si l'action n'en a pas. */
	public static float[] strike(int action) {
		return switch (action) {
			case MorganEntity.ACTION_SWING -> new float[] {7.6F, MorganEntity.SWING_HIT};
			case MorganEntity.ACTION_SLAM -> new float[] {16.2F, MorganEntity.SLAM_HIT};
			default -> null;
		};
	}

	// ------------------------------------------------------------------ calcul de la pose

	/**
	 * Phase des foulées de la ruée : elle avance avec le temps de course ; pendant le dérapage (ou sonné), c'est celle
	 * qu'avait atteinte la course (prevTime = durée de l'action précédente).
	 */
	public static float runPhase(int action, float t, int prevTime) {
		float run = action == MorganEntity.ACTION_CHARGE ? t : Math.min(prevTime, MorganEntity.CHARGE_LENGTH);
		return Math.max(0.0F, run - MorganEntity.CHARGE_RUN) * 0.8F;
	}

	/**
	 * Calcule les angles de la pose.
	 * @param action   dernière action lancée (même terminée : sa pose se fond dans la pose normale), t ticks depuis son début
	 * @param runPhase phase des foulées de la ruée (radians)
	 */
	public MorganPose compute(int action, float t, float runPhase, float walkPos, float walkSpeed, float age) {
		base(walkPos, walkSpeed, age);
		Key[] keys = keysOf(action);
		if (keys == null || t < 0.0F) return this;
		float end = keys[keys.length - 1].t;
		if (action == MorganEntity.ACTION_CHARGE) {
			if (t >= MorganEntity.CHARGE_LENGTH + 2.0F) return this;
			if (t >= MorganEntity.CHARGE_RUN) {
				run(this.v, runPhase);
				return this;
			}
		} else if (t >= end) {
			return this;
		}
		float[] base = this.v.clone();
		float[] run = run(new float[N], runPhase);
		sample(keys, t, base, run, this.v);
		overlays(action, t);
		this.v[R_KNEE] = Math.max(0.0F, this.v[R_KNEE]);
		this.v[L_KNEE] = Math.max(0.0F, this.v[L_KNEE]);
		this.v[R_ELBOW] = Math.min(0.0F, this.v[R_ELBOW]);
		this.v[L_ELBOW] = Math.min(0.0F, this.v[L_ELBOW]);
		return this;
	}

	/** Pose normale : marche lourde (genoux qui plient, épaules qui roulent, la hache tressaute à chaque pas) et repos. */
	private void base(float walkPos, float walkSpeed, float age) {
		float[] p = this.v;
		System.arraycopy(STAND, 0, p, 0, N);
		float amp = Math.min(1.0F, walkSpeed), idle = 1.0F - amp;
		float ph = walkPos * 0.55F;
		float s = cos(ph), q = sin(ph);
		float breath = sin(age * 0.08F);
		// jambes : la cuisse balance, le genou plie quand la jambe passe vers l'avant
		p[R_LEG_X] = 0.62F * s * amp;
		p[L_LEG_X] = -0.62F * s * amp;
		p[R_KNEE] = (0.95F * Math.max(0.0F, sin(ph + 0.4F)) + 0.1F) * amp;
		p[L_KNEE] = (0.95F * Math.max(0.0F, -sin(ph + 0.4F)) + 0.1F) * amp;
		// le buste : épaules à contre-temps des jambes, poids qui passe d'un pied sur l'autre
		p[TWIST] = -0.1F * s * amp;
		p[ROLL] = 0.04F * q * amp;
		p[HIP_X] = 0.5F * q * amp;
		p[LEAN] = 0.04F + 0.06F * amp + breath * 0.012F;
		p[L_ARM_X] = 0.03F + 0.5F * s * amp;
		p[L_ELBOW] = -0.2F - 0.3F * amp * Math.max(0.0F, -s);
		p[L_ARM_Z] = -0.14F - breath * 0.02F;
		// à chaque pas posé, la hache tressaute sur l'épaule
		float thud = (float) Math.pow(Math.abs(s), 6.0) * amp;
		p[R_ELBOW] += 0.07F * thud;
		p[R_ARM_X] += 0.03F * thud;
		p[SHRUG] = 0.25F + 0.25F * breath - 0.3F * thud;
		p[HEAD_X] = 0.03F * thud;
		// au repos : le poids passe lentement d'une jambe à l'autre (pieds fixes) ; de temps en temps il recale la hache
		float sway = sin(age * 0.023F) * idle;
		p[ROLL] += 0.018F * sway;
		float shift = 0.5F * sway;
		p[HIP_X] += shift;
		p[R_LEG_Z] += shift / 12.0F;
		p[L_LEG_Z] += shift / 12.0F;
		float u = age % 190.0F;
		if (u < 16.0F && idle > 0.5F) {
			float b = sin(PI * u / 16.0F);
			b = b * b * idle;
			p[R_ELBOW] += 0.3F * b;
			p[R_ARM_X] -= 0.05F * b;
			p[SHRUG] += 0.7F * b;
			p[HEAD_Z] += 0.08F * b;
		}
	}

	/** Course de la ruée : buste très penché, grandes foulées (genou haut devant, talon aux fesses derrière), bras gauche qui pompe. */
	private static float[] run(float[] p, float phase) {
		System.arraycopy(STAND, 0, p, 0, N);
		lariat(p, 1.0F);
		float s = cos(phase), q = sin(phase);
		p[R_LEG_X] = 0.95F * s - 0.15F;
		p[L_LEG_X] = -0.95F * s - 0.15F;
		p[R_KNEE] = 0.35F + 1.35F * Math.max(0.0F, q);
		p[L_KNEE] = 0.35F + 1.35F * Math.max(0.0F, -q);
		p[LEAN] = 0.52F;
		p[TWIST] = 0.1F - 0.2F * s;
		p[ROLL] = 0.06F * q;
		p[LIFT] = 2.4F * s * s;
		p[L_ARM_X] = -0.3F + 0.9F * s;
		p[L_ARM_Z] = -0.2F;
		p[L_ELBOW] = -1.45F;
		p[R_ARM_Z] = 1.35F + 0.05F * cos(2.0F * phase);
		p[HEAD_X] = 0.12F;
		p[LOOK] = 0.0F;
		return p;
	}

	/** Mouvements ajoutés par-dessus les poses-clés : vibration des impacts, titubement, tremblement de rage. */
	private void overlays(int action, float t) {
		float[] p = this.v;
		switch (action) {
			case MorganEntity.ACTION_SWING -> jolt(t - MorganEntity.SWING_HIT, 0.8F);
			case MorganEntity.ACTION_SLAM -> {
				jolt(t - MorganEntity.SLAM_HIT, 1.6F);
				// hache levée : il tremble sous l'effort
				float w = smooth((t - 11.0F) / 3.0F) * (1.0F - smooth((t - 16.0F) / 1.5F));
				p[R_ARM_X] += 0.025F * w * sin(t * 2.9F);
				p[LEAN] += 0.012F * w * sin(t * 2.3F);
			}
			case MorganEntity.ACTION_CHARGE -> {
				jolt(t - 3.0F, 0.5F);
				jolt(t - 8.0F, 0.5F);
			}
			case MorganEntity.ACTION_DAZED -> {
				jolt(t - 1.5F, 1.3F);
				float w = smooth((t - 6.0F) / 5.0F) * (1.0F - smooth((t - 37.0F) / 7.0F));
				float a = t * 0.35F;
				float shift = 1.3F * cos(a) * w;
				p[LEAN] += 0.09F * sin(a) * w;
				p[ROLL] += 0.08F * cos(a) * w;
				p[HIP_X] += shift;
				p[R_LEG_Z] += shift / 12.0F;
				p[L_LEG_Z] += shift / 12.0F;
				p[R_KNEE] += 0.14F * sin(a) * w;
				p[L_KNEE] -= 0.14F * sin(a) * w;
				p[R_ARM_X] += 0.1F * sin(a + 1.0F) * w;
				p[R_ARM_Z] += 0.05F * cos(a + 0.5F) * w;
				p[HEAD_Z] += 0.3F * sin(t * 0.45F) * w;
				p[HEAD_Y] += 0.35F * sin(t * 0.3F) * w;
				// il secoue la tête pour se reprendre
				float d = t - 38.0F;
				if (d > 0.0F && d < 9.0F) p[HEAD_Y] += 0.45F * sin(d * 1.5F) * (1.0F - d / 9.0F);
			}
			case MorganEntity.ACTION_ROAR -> {
				float w = smooth((t - MorganEntity.ROAR_BURST) / 1.5F) * (1.0F - smooth((t - 21.0F) / 4.0F));
				p[HEAD_Z] += 0.06F * w * sin(t * 2.7F);
				p[HEAD_X] += 0.04F * w * sin(t * 3.1F);
				p[R_ARM_Z] += 0.04F * w * sin(t * 2.9F);
				p[L_ARM_Z] -= 0.04F * w * sin(t * 3.3F + 1.0F);
				p[LEAN] += 0.02F * w * sin(t * 2.5F);
			}
			default -> {}
		}
	}

	/** Vibration amortie après un choc (d ticks depuis l'impact). */
	private void jolt(float d, float strength) {
		if (d < 0.0F || d > 9.0F) return;
		float e = (float) Math.exp(-d * 0.55F) * strength;
		float[] p = this.v;
		p[LEAN] += 0.05F * e * sin(d * 3.1F);
		p[ROLL] += 0.035F * e * sin(d * 3.7F + 1.0F);
		p[R_ARM_X] += 0.07F * e * sin(d * 3.4F + 2.0F);
		p[HEAD_X] += 0.05F * e * sin(d * 2.9F + 0.5F);
	}

	/** Courbe passant par les poses-clés (Hermite cubique : vitesse continue d'une clé à l'autre, sauf arrêt ou impact). */
	private static void sample(Key[] keys, float t, float[] base, float[] run, float[] out) {
		int n = keys.length;
		int i = 0;
		while (i + 2 < n && t >= keys[i + 1].t) i++;
		Key a = keys[i], b = keys[i + 1];
		float h = b.t - a.t;
		float k = Math.max(0.0F, Math.min(1.0F, (t - a.t) / h));
		float k2 = k * k, k3 = k2 * k;
		float h00 = 2.0F * k3 - 3.0F * k2 + 1.0F, h10 = k3 - 2.0F * k2 + k, h01 = -2.0F * k3 + 3.0F * k2, h11 = k3 - k2;
		float[] pa = resolve(a, base, run), pb = resolve(b, base, run);
		float[] pp = i > 0 ? resolve(keys[i - 1], base, run) : null;
		float[] pn = i + 2 < n ? resolve(keys[i + 2], base, run) : null;
		boolean outFlat = a.mode != SMOOTH || pp == null;
		boolean inFlat = b.mode == STOP || pn == null;
		for (int c = 0; c < N; c++) {
			float ma = outFlat ? 0.0F : (pb[c] - pp[c]) / (b.t - keys[i - 1].t);
			float mb = b.mode == HIT ? 2.0F * (pb[c] - pa[c]) / h : inFlat ? 0.0F : (pn[c] - pa[c]) / (keys[i + 2].t - a.t);
			out[c] = h00 * pa[c] + h10 * h * ma + h01 * pb[c] + h11 * h * mb;
		}
	}

	private static float[] resolve(Key k, float[] base, float[] run) {
		return k.pose == BASE ? base : k.pose == RUN ? run : k.pose;
	}

	// ------------------------------------------------------------------ squelette

	/**
	 * Place le squelette d'après les angles : hanches à la hauteur où le pied le plus bas touche le sol, buste, tête
	 * (regard : lacet et tangage en radians, par rapport au corps), épaules et bras.
	 */
	public MorganPose solve(float lookYaw, float lookPitch) {
		float[] p = this.v;
		this.qRLeg.rotationZYX(p[R_LEG_Z], p[R_LEG_Y], p[R_LEG_X]);
		this.qLLeg.rotationZYX(p[L_LEG_Z], p[L_LEG_Y], p[L_LEG_X]);
		float reach = Math.max(reach(this.qRLeg, p[R_KNEE]), reach(this.qLLeg, p[L_KNEE]));
		this.hips.set(p[HIP_X], 24.0F - reach - p[LIFT], p[HIP_Z]);
		this.rLegPos.set(this.hips).add(-1.9F, 0.0F, 0.0F);
		this.lLegPos.set(this.hips).add(1.9F, 0.0F, 0.0F);
		this.qTorso.rotationZYX(p[ROLL], p[TWIST], p[LEAN]);
		this.qTorso.transform(this.headPos.set(0.0F, -12.0F, 0.0F)).add(this.hips);
		this.qTorso.transform(this.rArmPos.set(-5.0F, -10.0F - p[SHRUG], 0.0F)).add(this.hips);
		this.qTorso.transform(this.lArmPos.set(5.0F, -10.0F - p[SHRUG], 0.0F)).add(this.hips);
		this.qHead.rotationZYX(p[HEAD_Z], lookYaw * p[LOOK] + p[HEAD_Y], lookPitch * p[LOOK] + p[HEAD_X]);
		this.qTorso.mul(new Quaternionf().rotationZYX(p[R_ARM_Z], p[R_ARM_Y], p[R_ARM_X]), this.qRArm);
		this.qTorso.mul(new Quaternionf().rotationZYX(p[L_ARM_Z], p[L_ARM_Y], p[L_ARM_X]), this.qLArm);
		this.qRArm.getEulerAnglesZYX(this.rArmRot);
		this.qLArm.getEulerAnglesZYX(this.lArmRot);
		return this;
	}

	/** Point le plus bas d'une jambe (cuisse + tibia + bout de la botte) sous la hanche, en pixels. */
	private static float reach(Quaternionf leg, float knee) {
		Vector3f kneePos = leg.transform(new Vector3f(0.0F, 6.0F, 0.0F));
		Quaternionf shin = new Quaternionf(leg).rotateX(knee);
		Vector3f c = new Vector3f();
		float max = 0.0F;
		for (int i = 0; i < 4; i++) {
			float x = (i & 1) == 0 ? -2.0F : 2.0F;
			// bas de la cuisse (le genou, quand il est à terre) et semelle (réduite : sans cheville, un pied incliné
			// s'enfonce d'un pixel plutôt que de soulever tout le corps)
			max = Math.max(max, leg.transform(c.set(x, 6.0F, (i & 2) == 0 ? -2.0F : 2.0F)).y);
			max = Math.max(max, shin.transform(c.set(x, 6.0F, (i & 2) == 0 ? -1.5F : 1.0F)).y + kneePos.y);
			max = Math.max(max, shin.transform(c.set(x, 0.0F, (i & 2) == 0 ? -2.0F : 2.0F)).y + kneePos.y);
		}
		return max;
	}

	/** Orientation de la main-hache (repère de la pièce « axe » du modèle) et son origine (pixels du modèle). */
	private Quaternionf axe(Vector3f origin) {
		Quaternionf fore = new Quaternionf(this.qRArm).rotateX(this.v[R_ELBOW]);
		this.qRArm.transform(origin.set(0.0F, 4.0F, 0.0F)).add(this.rArmPos);
		origin.add(fore.transform(new Vector3f(-1.0F, 0.0F, 0.0F)));
		return fore.rotateY(this.v[AXE]);
	}

	/**
	 * Un point du tranchant de la lame, dans le repère de Morgan (x = vers l'avant, y = hauteur, z = vers sa droite ; en
	 * blocs). along : 0 = bout du tranchant côté coude, 1 = bout côté manche ; depth : 1 = sur le tranchant, 0 = au ras du bras.
	 */
	public Vector3f blade(float along, float depth, Vector3f out) {
		Vector3f origin = new Vector3f();
		Quaternionf q = axe(origin);
		q.transform(out.set(0.0F, -4.0F + 16.0F * along, 2.5F + 12.0F * depth)).add(origin);
		return local(out);
	}

	/** Normale au plat de la lame (même repère que {@link #blade}). */
	public Vector3f bladeNormal(Vector3f out) {
		axe(new Vector3f()).transform(out.set(1.0F, 0.0F, 0.0F));
		return out.set(-out.z, -out.y, -out.x);
	}

	/** Un point de la tête (pixels, repère de la tête : y = -8 au sommet du crâne, z = -4 au visage), dans le repère de Morgan. */
	public Vector3f head(float x, float y, float z, Vector3f out) {
		this.qHead.transform(out.set(x, y, z)).add(this.headPos);
		return local(out);
	}

	/** Pixels du modèle -> repère de Morgan en blocs (avant, hauteur, droite). */
	private static Vector3f local(Vector3f px) {
		float k = SCALE / 16.0F;
		return px.set(-px.z * k, (24.016F - px.y) * k, -px.x * k);
	}

	private static float sin(float a) {
		return (float) Math.sin(a);
	}

	private static float cos(float a) {
		return (float) Math.cos(a);
	}

	private static float smooth(float t) {
		t = Math.max(0.0F, Math.min(1.0F, t));
		return t * t * (3.0F - 2.0F * t);
	}
}
