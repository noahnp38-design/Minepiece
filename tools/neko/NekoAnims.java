import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageOutputStream;

/**
 * Animations Blockbench de la forme HYBRIDE du léopard (écrites dans neko_hybrid.bbmodel, ouvrables et retouchables dans
 * l'onglet Animate de Blockbench), et leurs aperçus animés (GIF).
 *
 * Toutes les valeurs sont des rotations AJOUTÉES à la pose de repos (degrés effectifs, le jeu les additionne). Repère
 * Blockbench : la droite du personnage est +X. Signes utiles (côté droit) :
 *  - membre pendant (bras, cuisse) : rx + = vers l'avant ; tronc : rx - = penché en avant ; tête : rx - = nez vers le bas ;
 *    mâchoire : rx - = gueule ouverte ; queue (vers +Z) : rx + = vers le bas, ry + = vers la droite ;
 *  - bras droit : rz + = écarté ; doigts : rz - = repliés vers la paume ; oreille droite : rz - = vers l'extérieur,
 *    rx + = couchée en arrière ; bassin / torse : ry + = épaule droite vers l'avant.
 * Le côté gauche reçoit les mêmes valeurs en miroir (ry et rz opposés).
 *
 * Boucles (marche, course) : cycle u de 0 à 1, jambe droite posée devant en u = 0 ; le jeu fait avancer u selon la
 * distance parcourue (les pieds ne glissent pas). Les animations « une fois » (saut, atterrissage, transformation) sont
 * jouées depuis leur début par le jeu.
 */
public final class NekoAnims {
	private NekoAnims() {}

	interface F3 {
		double[] at(double u);
	}

	static final String[] TAIL = {"tail_01", "tail_02", "tail_03", "tail_04", "tail_05", "tail_06", "tail_07", "tail_08", "tail_09", "tail_10"};

	static String sd(int s, String name) {
		return (s > 0 ? "right_" : "left_") + name;
	}

	static double cyc(double u) {
		return Math.cos(2 * Math.PI * u);
	}

	static double sn(double u) {
		return Math.sin(2 * Math.PI * u);
	}

	/** Bosse cyclique (gaussienne) centrée en c, largeur w (en fraction de cycle). */
	static double bump(double u, double c, double w) {
		double d = u - c;
		d -= Math.round(d);
		return Math.exp(-(d * d) / (w * w));
	}

	static double[] v(double x, double y, double z) {
		return new double[] {x, y, z};
	}

	/** n + 1 images clés régulières (catmull-rom) échantillonnées sur f, de t = 0 à t = longueur. */
	static void fn(Bb.Anim a, String bone, String ch, int n, F3 f) {
		for (int k = 0; k <= n; k++) {
			double u = (double) k / n;
			double[] q = f.at(u);
			a.key(bone, ch, round(a.length * u), round(q[0]), round(q[1]), round(q[2]));
		}
	}

	/** Membre pair : f écrit pour le côté droit ; le gauche est décalé de « shift » cycle et mis en miroir. */
	static void pair(Bb.Anim a, String name, String ch, int n, double shift, F3 f) {
		for (int s : new int[] {1, -1}) {
			double off = s > 0 ? 0 : shift;
			boolean mirror = ch.equals("rotation");
			fn(a, sd(s, name), ch, n, u -> {
				double[] q = f.at(u + off);
				return s > 0 || !mirror ? q : v(q[0], -q[1], -q[2]);
			});
		}
	}

	/** Images clés à des instants donnés (catmull-rom). */
	static void keys(Bb.Anim a, String bone, String ch, double[] t, double[][] vals) {
		for (int i = 0; i < t.length; i++) a.key(bone, ch, t[i], vals[i][0], vals[i][1], vals[i][2]);
	}

	/** Idem pour un membre pair (valeurs du côté droit, le gauche en miroir). */
	static void keysPair(Bb.Anim a, String name, double[] t, double[][] vals) {
		for (int s : new int[] {1, -1}) {
			for (int i = 0; i < t.length; i++) a.key(sd(s, name), "rotation", t[i], vals[i][0], s * vals[i][1], s * vals[i][2]);
		}
	}

	static double round(double x) {
		return Math.round(x * 1000.0) / 1000.0;
	}

	// ================================================================== animations

	public static void add(Bb.Model m) {
		m.anims.add(idle());
		m.anims.add(walk());
		m.anims.add(sprint());
		m.anims.add(jump());
		m.anims.add(fall());
		m.anims.add(landing());
		m.anims.add(transformation());
		m.anims.add(retour());
		m.anims.add(versLeopard());
		NekoAttackAnims.hybrid(m);   // techniques : bachi, gaicho, madara, rokuogan
	}

	/**
	 * Vers le léopard, première moitié (0,8 s, dernière pose tenue) : l'hybride se penche, pose les mains au sol et se met à
	 * quatre pattes en rapetissant ; le jeu passe alors au modèle du léopard (son animation « transformation », 0,9 s).
	 */
	static Bb.Anim versLeopard() {
		Bb.Anim a = new Bb.Anim("vers_leopard", 0.8, "hold");
		double[] t = {0, 0.3, 0.8};
		a.key("root", "scale", 0, 1, 1, 1);
		a.key("root", "scale", 0.3, 0.96, 0.96, 0.96);
		a.key("root", "scale", 0.8, 0.8, 0.8, 0.8);
		keys(a, "pelvis", "rotation", t, new double[][] {{0, 0, 0}, {-8, 0, 0}, {-20, 0, 0}});
		keys(a, "pelvis", "position", t, new double[][] {{0, 0, 0}, {0, -2, 0}, {0, -5, -1}});
		keys(a, "torso", "rotation", t, new double[][] {{0, 0, 0}, {-6, 0, 0}, {-15, 0, 0}});
		keys(a, "chest", "rotation", t, new double[][] {{0, 0, 0}, {-8, 0, 0}, {-15, 0, 0}});
		keys(a, "neck", "rotation", t, new double[][] {{0, 0, 0}, {8, 0, 0}, {25, 0, 0}});
		keys(a, "head", "rotation", t, new double[][] {{0, 0, 0}, {6, 0, 0}, {22, 0, 0}});
		keys(a, "jaw", "rotation", t, new double[][] {{0, 0, 0}, {-10, 0, 0}, {-14, 0, 0}});
		keysPair(a, "upper_arm", t, new double[][] {{0, 0, 0}, {22, 0, 4}, {50, 0, 4}});
		keysPair(a, "forearm", t, new double[][] {{0, 0, 0}, {14, 0, 0}, {6, 0, 0}});
		keysPair(a, "hand", t, new double[][] {{0, 0, 0}, {-6, 0, 0}, {-14, 0, 0}});
		for (int k = 1; k <= 4; k++) keysPair(a, "finger" + k, t, new double[][] {{0, 0, 0}, {0, 0, -18}, {0, 0, -26}});
		keysPair(a, "thigh", t, new double[][] {{0, 0, 0}, {20, 0, 0}, {45, 0, 0}});
		keysPair(a, "shin", t, new double[][] {{0, 0, 0}, {-26, 0, 0}, {-55, 0, 0}});
		keysPair(a, "foot", t, new double[][] {{0, 0, 0}, {8, 0, 0}, {15, 0, 0}});
		keysPair(a, "ear", t, new double[][] {{0, 0, 0}, {16, 0, -4}, {24, 0, -6}});
		keys(a, "tail_01", "rotation", t, new double[][] {{0, 0, 0}, {2, 0, 0}, {10, 0, 0}});
		for (int i = 1; i < TAIL.length; i++) {
			int sg = i % 2 == 0 ? 1 : -1;
			keys(a, TAIL[i], "rotation", t, new double[][] {{0, 0, 0}, {-2, sg * 3, 0}, {-1, -sg * 2, 0}});
		}
		return a;
	}

	/** Repos : respiration lente, épaules qui montent, doigts qui jouent, oreilles qui frémissent, queue paresseuse. */
	static Bb.Anim idle() {
		Bb.Anim a = new Bb.Anim("idle", 3.0, "loop");
		int n = 12;
		fn(a, "chest", "rotation", n, u -> v(1.2 * sn(u), 0, 0));
		fn(a, "chest", "position", n, u -> v(0, 0.25 * sn(u), 0));
		fn(a, "torso", "rotation", n, u -> v(0.5 * sn(u - 0.05), 0, 0));
		fn(a, "neck", "rotation", n, u -> v(-0.8 * sn(u - 0.1), 0, 0));
		fn(a, "head", "rotation", n, u -> v(-0.8 * sn(u - 0.15), 2.5 * sn(u + 0.25), 0));
		fn(a, "jaw", "rotation", n, u -> v(-1.2 * (0.5 - 0.5 * sn(u)), 0, 0));
		pair(a, "shoulder", "rotation", n, 0, u -> v(0, 0, 1.4 * sn(u)));
		pair(a, "upper_arm", "rotation", n, 0.05, u -> v(1.5 * sn(u - 0.1), 0, 1.0 * sn(u)));
		pair(a, "forearm", "rotation", n, 0.05, u -> v(2.2 * sn(u - 0.15), 0, 0));
		pair(a, "hand", "rotation", n, 0.05, u -> v(1.5 * sn(u - 0.2), 0, 0));
		for (int k = 1; k <= 4; k++) {
			double ph = 0.06 * k;
			pair(a, "finger" + k, "rotation", n, 0.1, u -> v(0, 0, -3.0 * (0.5 + 0.5 * sn(u - 0.2 - ph))));
			pair(a, "finger" + k + "_tip", "rotation", n, 0.1, u -> v(0, 0, -3.0 * (0.5 + 0.5 * sn(u - 0.25 - ph))));
		}
		fn(a, "pelvis", "rotation", n, u -> v(0, 0, 0.6 * sn(u)));
		// oreilles : petit frémissement (droite à 2 s, gauche à 0,8 s)
		for (int s : new int[] {1, -1}) {
			double c = s > 0 ? 2.0 : 0.8;
			String ear = sd(s, "ear");
			a.key(ear, "rotation", 0, 0, 0, 0, "linear");
			a.key(ear, "rotation", round(c - 0.12), 0, 0, 0, "linear");
			a.key(ear, "rotation", round(c), 6, 0, s * -9, "linear");
			a.key(ear, "rotation", round(c + 0.1), -2, 0, s * 2, "linear");
			a.key(ear, "rotation", round(c + 0.22), 0, 0, 0, "linear");
			a.key(ear, "rotation", 3.0, 0, 0, 0, "linear");
		}
		// queue : vague lente qui descend vers le bout, bout qui s'enroule
		for (int i = 0; i < TAIL.length; i++) {
			int ii = i;
			double amp = i < 2 ? 1.0 : 1.8 + 0.35 * i;
			fn(a, TAIL[i], "rotation", n, u -> v(ii >= 7 ? -3.5 * sn(u - 0.3) : 0.6 * sn(u - 0.05 * ii), amp * sn(u - 0.08 * ii), 0));
		}
		return a;
	}

	/** Marche : foulée digitigrade (le talon ne touche pas le sol), bras en balancier opposé, torse qui contre-tourne. */
	static Bb.Anim walk() {
		Bb.Anim a = new Bb.Anim("walk", 1.0, "loop");
		int n = 16;
		pair(a, "thigh", "rotation", n, 0.5, u -> v(24 * cyc(u), 0, 0));
		pair(a, "shin", "rotation", n, 0.5, u -> v(-8 * bump(u, 0.1, 0.15) - 38 * bump(u, 0.72, 0.18), 0, 0));
		pair(a, "foot", "rotation", n, 0.5, u -> v(-18 * bump(u, 0.45, 0.12) + 14 * bump(u, 0.76, 0.15), 0, 0));
		pair(a, "toes", "rotation", n, 0.5, u -> v(28 * bump(u, 0.45, 0.1) - 12 * bump(u, 0.76, 0.15), 0, 0));
		fn(a, "pelvis", "rotation", n, u -> v(-1, 6 * cyc(u), 2.5 * sn(u)));
		fn(a, "pelvis", "position", n, u -> v(0, 0.5 * Math.cos(4 * Math.PI * (u - 0.3)) - 0.2, 0));
		fn(a, "torso", "rotation", n, u -> v(-1.5, -3 * cyc(u), -1.2 * sn(u)));
		fn(a, "chest", "rotation", n, u -> v(-2 + 1.2 * Math.cos(4 * Math.PI * (u - 0.35)), -8 * cyc(u), -0.8 * sn(u)));
		fn(a, "neck", "rotation", n, u -> v(1.5, 2 * cyc(u), 0));
		fn(a, "head", "rotation", n, u -> v(1.5 - 1.2 * Math.cos(4 * Math.PI * (u - 0.35)), 3 * cyc(u), 0));
		pair(a, "shoulder", "rotation", n, 0.5, u -> v(0, -4 * cyc(u), 0));
		pair(a, "upper_arm", "rotation", n, 0.5, u -> v(-20 * cyc(u), 0, 2));
		pair(a, "forearm", "rotation", n, 0.5, u -> v(8 - 10 * cyc(u - 0.05), 0, 0));
		pair(a, "hand", "rotation", n, 0.5, u -> v(-6 * cyc(u - 0.12), 0, 0));
		pair(a, "ear", "rotation", n, 0, u -> v(2.5 * Math.cos(4 * Math.PI * (u - 0.4)), 0, 0));
		for (int i = 0; i < TAIL.length; i++) {
			int ii = i;
			double amp = 3.0 + 0.25 * i;
			fn(a, TAIL[i], "rotation", n, u -> v((ii == 0 ? -8 : 0) + 1.8 * Math.cos(4 * Math.PI * (u - 0.32 - 0.04 * ii)), -amp * cyc(u - 0.07 * ii), 0));
		}
		return a;
	}

	/** Course : buste très penché, foulée longue avec phase de vol, bras qui pompent, queue tendue en balancier, oreilles couchées. */
	static Bb.Anim sprint() {
		Bb.Anim a = new Bb.Anim("sprint", 0.8, "loop");
		int n = 16;
		pair(a, "thigh", "rotation", n, 0.5, u -> v(8 + 40 * cyc(u), 0, 0));
		pair(a, "shin", "rotation", n, 0.5, u -> v(-10 * bump(u, 0.1, 0.14) - 55 * bump(u, 0.7, 0.17), 0, 0));
		pair(a, "foot", "rotation", n, 0.5, u -> v(-30 * bump(u, 0.42, 0.11) + 20 * bump(u, 0.74, 0.14), 0, 0));
		pair(a, "toes", "rotation", n, 0.5, u -> v(35 * bump(u, 0.42, 0.09) - 15 * bump(u, 0.74, 0.14), 0, 0));
		fn(a, "pelvis", "rotation", n, u -> v(-5, 8 * cyc(u), 2 * sn(u)));
		fn(a, "pelvis", "position", n, u -> v(0, 1.1 * Math.cos(4 * Math.PI * (u - 0.3)) + 0.2, -0.5));
		fn(a, "torso", "rotation", n, u -> v(-7, -4 * cyc(u), 0));
		fn(a, "chest", "rotation", n, u -> v(-8 + 2 * Math.cos(4 * Math.PI * (u - 0.35)), -12 * cyc(u), 0));
		fn(a, "neck", "rotation", n, u -> v(6, 3 * cyc(u), 0));
		fn(a, "head", "rotation", n, u -> v(12 - 2 * Math.cos(4 * Math.PI * (u - 0.35)), 5 * cyc(u), 0));
		fn(a, "jaw", "rotation", n, u -> v(-5 - 2 * Math.cos(4 * Math.PI * u), 0, 0));
		pair(a, "shoulder", "rotation", n, 0.5, u -> v(0, -7 * cyc(u), 0));
		pair(a, "upper_arm", "rotation", n, 0.5, u -> v(8 - 40 * cyc(u), 0, 5));
		pair(a, "forearm", "rotation", n, 0.5, u -> v(30 - 18 * cyc(u - 0.05), 0, 0));
		pair(a, "hand", "rotation", n, 0.5, u -> v(-8 * cyc(u - 0.12), 0, 0));
		for (int k = 1; k <= 4; k++) {
			pair(a, "finger" + k, "rotation", n, 0.5, u -> v(0, 0, -10));
			pair(a, "finger" + k + "_tip", "rotation", n, 0.5, u -> v(0, 0, -12));
		}
		pair(a, "ear", "rotation", n, 0, u -> v(24, 0, -8));
		for (int i = 0; i < TAIL.length; i++) {
			int ii = i;
			double lift = ii == 0 ? -26 : ii < 4 ? -5 : 2;
			double amp = 4.0 + 0.3 * i;
			fn(a, TAIL[i], "rotation", n, u -> v(lift + 2.5 * Math.cos(4 * Math.PI * (u - 0.35 - 0.05 * ii)), -amp * cyc(u - 0.08 * ii), 0));
		}
		return a;
	}

	/** Saut : impulsion (jambes tendues, bras lancés vers le haut), puis genoux ramenés ; la dernière pose est tenue. */
	static Bb.Anim jump() {
		Bb.Anim a = new Bb.Anim("jump", 0.4, "hold");
		double[] t = {0, 0.12, 0.4};
		keysPair(a, "thigh", t, new double[][] {{-18, 0, 0}, {-8, 0, 0}, {30, 0, 0}});
		keysPair(a, "shin", t, new double[][] {{28, 0, 0}, {18, 0, 0}, {-22, 0, 0}});
		keysPair(a, "foot", t, new double[][] {{-32, 0, 0}, {-22, 0, 0}, {12, 0, 0}});
		keysPair(a, "toes", t, new double[][] {{22, 0, 0}, {12, 0, 0}, {-12, 0, 0}});
		keysPair(a, "upper_arm", t, new double[][] {{55, 0, 14}, {50, 0, 22}, {32, 0, 24}});
		keysPair(a, "forearm", t, new double[][] {{-4, 0, 0}, {10, 0, 0}, {24, 0, 0}});
		keysPair(a, "ear", t, new double[][] {{18, 0, -4}, {16, 0, -4}, {10, 0, -2}});
		for (int k = 1; k <= 4; k++) keysPair(a, "finger" + k, t, new double[][] {{0, 0, 10}, {0, 0, 12}, {0, 0, 8}});
		keys(a, "pelvis", "rotation", t, new double[][] {{6, 0, 0}, {4, 0, 0}, {-4, 0, 0}});
		keys(a, "chest", "rotation", t, new double[][] {{5, 0, 0}, {3, 0, 0}, {-3, 0, 0}});
		keys(a, "head", "rotation", t, new double[][] {{6, 0, 0}, {4, 0, 0}, {-4, 0, 0}});
		double[][] tailX = {{-30, 0, 0}, {-24, 0, 0}, {-14, 0, 0}};
		keys(a, "tail_01", "rotation", t, tailX);
		for (int i = 4; i < TAIL.length; i++) keys(a, TAIL[i], "rotation", t, new double[][] {{4, 0, 0}, {5, 0, 0}, {3, 0, 0}});
		return a;
	}

	/** Chute : bras écartés pour l'équilibre, jambes tendues vers le sol, queue haute qui balance, regard vers le bas. */
	static Bb.Anim fall() {
		Bb.Anim a = new Bb.Anim("fall", 0.8, "loop");
		int n = 8;
		pair(a, "upper_arm", "rotation", n, 0.25, u -> v(22, 0, 38 + 5 * sn(u)));
		pair(a, "forearm", "rotation", n, 0.25, u -> v(24 + 4 * sn(u - 0.1), 0, 0));
		pair(a, "hand", "rotation", n, 0.25, u -> v(0, 0, 6 * sn(u - 0.2)));
		for (int k = 1; k <= 4; k++) pair(a, "finger" + k, "rotation", n, 0, u -> v(0, 0, 14));
		pair(a, "thigh", "rotation", n, 0.5, u -> v(12 + 4 * sn(u), 0, 3));
		pair(a, "shin", "rotation", n, 0.5, u -> v(16, 0, 0));
		pair(a, "foot", "rotation", n, 0.5, u -> v(-12, 0, 0));
		pair(a, "toes", "rotation", n, 0.5, u -> v(10, 0, 0));
		pair(a, "ear", "rotation", n, 0, u -> v(14, 0, -3));
		fn(a, "chest", "rotation", n, u -> v(4, 0, 2 * sn(u)));
		fn(a, "head", "rotation", n, u -> v(-10, 0, 0));
		fn(a, "jaw", "rotation", n, u -> v(-3, 0, 0));
		for (int i = 0; i < TAIL.length; i++) {
			int ii = i;
			double lift = ii == 0 ? -30 : ii < 3 ? -6 : 0;
			fn(a, TAIL[i], "rotation", n, u -> v(lift, (3.5 + 0.4 * ii) * sn(u - 0.1 * ii), 0));
		}
		return a;
	}

	/** Atterrissage (ajouté à la pose du moment) : genoux qui encaissent, buste qui plonge, bras en avant, queue qui fouette. */
	static Bb.Anim landing() {
		Bb.Anim a = new Bb.Anim("landing", 0.45, "once");
		double[] t = {0, 0.08, 0.22, 0.45};
		keys(a, "pelvis", "position", t, new double[][] {{0, 0, 0}, {0, -3.2, -0.5}, {0, -1.2, -0.2}, {0, 0, 0}});
		keys(a, "pelvis", "rotation", t, new double[][] {{0, 0, 0}, {-6, 0, 0}, {-2, 0, 0}, {0, 0, 0}});
		keysPair(a, "thigh", t, new double[][] {{0, 0, 0}, {24, 0, 2}, {9, 0, 1}, {0, 0, 0}});
		keysPair(a, "shin", t, new double[][] {{0, 0, 0}, {-30, 0, 0}, {-11, 0, 0}, {0, 0, 0}});
		keysPair(a, "foot", t, new double[][] {{0, 0, 0}, {16, 0, 0}, {6, 0, 0}, {0, 0, 0}});
		keysPair(a, "toes", t, new double[][] {{0, 0, 0}, {-8, 0, 0}, {-3, 0, 0}, {0, 0, 0}});
		keys(a, "torso", "rotation", t, new double[][] {{0, 0, 0}, {-7, 0, 0}, {-2, 0, 0}, {0, 0, 0}});
		keys(a, "chest", "rotation", t, new double[][] {{0, 0, 0}, {-8, 0, 0}, {-2, 0, 0}, {0, 0, 0}});
		keys(a, "head", "rotation", t, new double[][] {{0, 0, 0}, {14, 0, 0}, {4, 0, 0}, {0, 0, 0}});
		keysPair(a, "upper_arm", t, new double[][] {{0, 0, 0}, {22, 0, 12}, {8, 0, 4}, {0, 0, 0}});
		keysPair(a, "forearm", t, new double[][] {{0, 0, 0}, {16, 0, 0}, {6, 0, 0}, {0, 0, 0}});
		keysPair(a, "ear", t, new double[][] {{0, 0, 0}, {-8, 0, 4}, {3, 0, -1}, {0, 0, 0}});
		keys(a, "tail_01", "rotation", t, new double[][] {{0, 0, 0}, {16, 0, 0}, {-6, 0, 0}, {0, 0, 0}});
		for (int i = 4; i < TAIL.length; i++) {
			keys(a, TAIL[i], "rotation", t, new double[][] {{0, 0, 0}, {-6, 0, 0}, {4, 0, 0}, {0, 0, 0}});
		}
		return a;
	}

	/** Pose ramassée du début de la transformation (et de la fin du retour humain). */
	static void hunch(Bb.Anim a, double t, double k) {
		a.key("pelvis", "rotation", t, -6 * k, 0, 0);
		a.key("pelvis", "position", t, 0, -3 * k, 0);
		a.key("torso", "rotation", t, -10 * k, 0, 0);
		a.key("chest", "rotation", t, -10 * k, 0, 0);
		a.key("neck", "rotation", t, 4 * k, 0, 0);
		a.key("head", "rotation", t, 10 * k, 0, 0);
		a.key("jaw", "rotation", t, 0, 0, 0);
		for (int s : new int[] {1, -1}) {
			a.key(sd(s, "shoulder"), "rotation", t, 0, s * 12 * k, s * -4 * k);
			a.key(sd(s, "upper_arm"), "rotation", t, 32 * k, 0, s * -12 * k);
			a.key(sd(s, "forearm"), "rotation", t, 55 * k, 0, 0);
			a.key(sd(s, "hand"), "rotation", t, 0, s * -10 * k, 0);
			for (int f = 1; f <= 4; f++) {
				a.key(sd(s, "finger" + f), "rotation", t, 0, 0, s * -30 * k);
				a.key(sd(s, "finger" + f + "_tip"), "rotation", t, 0, 0, s * -30 * k);
			}
			a.key(sd(s, "thigh"), "rotation", t, 22 * k, 0, 0);
			a.key(sd(s, "shin"), "rotation", t, -24 * k, 0, 0);
			a.key(sd(s, "foot"), "rotation", t, 12 * k, 0, 0);
			a.key(sd(s, "ear"), "rotation", t, 28 * k, 0, s * -6 * k);
		}
		for (int i = 0; i < TAIL.length; i++) a.key(TAIL[i], "rotation", t, i == 0 ? 10 * k : 0, 9 * k, 0);
	}

	/**
	 * Transformation (humain -> hybride, 1,5 s = 30 ticks) : la silhouette part de la taille d'un humain, ramassée et
	 * tremblante, grossit, puis se redresse dans un rugissement (tête rejetée, gueule ouverte, bras et griffes écartés) avant
	 * de revenir au repos.
	 */
	static Bb.Anim transformation() {
		Bb.Anim a = new Bb.Anim("transformation", 1.5, "once");
		a.key("root", "scale", 0, 0.6, 0.6, 0.6);
		a.key("root", "scale", 0.35, 0.68, 0.68, 0.68);
		a.key("root", "scale", 0.7, 0.92, 0.92, 0.92);
		a.key("root", "scale", 0.92, 1.04, 1.04, 1.04);
		a.key("root", "scale", 1.15, 1.0, 1.0, 1.0);
		a.key("root", "scale", 1.5, 1.0, 1.0, 1.0);
		hunch(a, 0, 1);
		hunch(a, 0.4, 1);
		// tremblement du buste pendant que le corps enfle
		for (double t : new double[] {0.1, 0.2, 0.3}) {
			int sgn = (int) Math.round(t * 10) % 2 == 0 ? 1 : -1;
			a.key("chest", "rotation", t, -10 + 2.5 * sgn, 0, 1.5 * sgn);
		}
		// redressement et rugissement
		double tr = 0.85, th = 1.12, te = 1.5;
		a.key("pelvis", "rotation", tr, 2, 0, 0);
		a.key("pelvis", "position", tr, 0, 1, 0);
		a.key("torso", "rotation", tr, 4, 0, 0);
		a.key("chest", "rotation", tr, 10, 0, 0);
		a.key("neck", "rotation", tr, 8, 0, 0);
		a.key("head", "rotation", tr, 24, 0, 0);
		a.key("jaw", "rotation", tr, -28, 0, 0);
		a.key("pelvis", "rotation", th, 1, 0, 0);
		a.key("pelvis", "position", th, 0, 0.6, 0);
		a.key("torso", "rotation", th, 3, 0, 0);
		a.key("chest", "rotation", th, 8, 0, 0);
		a.key("neck", "rotation", th, 6, 0, 0);
		a.key("head", "rotation", th, 20, 0, 0);
		a.key("jaw", "rotation", th, -24, 0, 0);
		for (int s : new int[] {1, -1}) {
			a.key(sd(s, "shoulder"), "rotation", tr, 0, s * -6, s * 8);
			a.key(sd(s, "upper_arm"), "rotation", tr, 14, 0, s * 52);
			a.key(sd(s, "forearm"), "rotation", tr, 32, 0, 0);
			a.key(sd(s, "hand"), "rotation", tr, 0, s * 10, 0);
			a.key(sd(s, "shoulder"), "rotation", th, 0, s * -5, s * 7);
			a.key(sd(s, "upper_arm"), "rotation", th, 12, 0, s * 46);
			a.key(sd(s, "forearm"), "rotation", th, 30, 0, 0);
			a.key(sd(s, "hand"), "rotation", th, 0, s * 8, 0);
			for (int f = 1; f <= 4; f++) {
				a.key(sd(s, "finger" + f), "rotation", tr, 0, 0, s * 24);
				a.key(sd(s, "finger" + f + "_tip"), "rotation", tr, 0, 0, s * 26);
				a.key(sd(s, "finger" + f), "rotation", th, 0, 0, s * 20);
				a.key(sd(s, "finger" + f + "_tip"), "rotation", th, 0, 0, s * 22);
			}
			a.key(sd(s, "thumb"), "rotation", tr, 0, 0, s * 18);
			a.key(sd(s, "thumb"), "rotation", th, 0, 0, s * 15);
			a.key(sd(s, "thigh"), "rotation", tr, 2, 0, s * 3);
			a.key(sd(s, "shin"), "rotation", tr, 6, 0, 0);
			a.key(sd(s, "foot"), "rotation", tr, -4, 0, 0);
			a.key(sd(s, "ear"), "rotation", tr, 22, 0, s * -10);
			a.key(sd(s, "thigh"), "rotation", th, 2, 0, s * 3);
			a.key(sd(s, "shin"), "rotation", th, 5, 0, 0);
			a.key(sd(s, "foot"), "rotation", th, -3, 0, 0);
			a.key(sd(s, "ear"), "rotation", th, 18, 0, s * -8);
		}
		for (int i = 0; i < TAIL.length; i++) {
			a.key(TAIL[i], "rotation", tr, i == 0 ? -32 : -2, (i % 2 == 0 ? 1 : -1) * 3, 0);
			a.key(TAIL[i], "rotation", th, i == 0 ? -26 : -1, (i % 2 == 0 ? -1 : 1) * 3, 0);
		}
		// fin : retour au repos (toutes les rotations animées à 0)
		zeroAll(a, te);
		return a;
	}

	/** Retour à la forme humaine (0,7 s = 14 ticks) : la bête se ramasse et rapetisse jusqu'à la taille d'un humain. */
	static Bb.Anim retour() {
		Bb.Anim a = new Bb.Anim("transformation_retour", 0.7, "hold");
		hunch(a, 0.35, 0.8);
		hunch(a, 0.7, 1);
		zeroAll(a, 0);
		a.key("root", "scale", 0, 1, 1, 1);
		a.key("root", "scale", 0.35, 0.85, 0.85, 0.85);
		a.key("root", "scale", 0.7, 0.6, 0.6, 0.6);
		return a;
	}

	/** Image clé nulle à t pour chaque os et canal déjà animé. */
	static void zeroAll(Bb.Anim a, double t) {
		for (var be : a.bones.entrySet()) {
			for (var ce : be.getValue().entrySet()) {
				if (ce.getKey().equals("scale")) continue;
				boolean has = false;
				for (var k : ce.getValue()) if (Math.abs(k.time() - t) < 1e-6) has = true;
				if (!has) ce.getValue().add(new Bb.Key(t, 0, 0, 0, "catmullrom"));
			}
		}
		// os absents (pas encore animés) : rien à faire, leur pose reste celle du repos
	}

	// ================================================================== aperçus animés

	/** Pose d'un instant : somme pondérée d'animations (comme dans le jeu). */
	static Render.Pose pose(Bb.Model m, Object... parts) {
		Render.Pose p = new Render.Pose();
		for (int i = 0; i < parts.length; i += 3) p.anim(m, (String) parts[i], (Double) parts[i + 1], (Double) parts[i + 2]);
		return p;
	}

	interface PoseAt {
		Render.Pose at(double t);
	}

	static List<BufferedImage> frames(Bb.Model m, PoseAt f, double dur, double fps, double yaw, String title, String sub) {
		List<BufferedImage> out = new ArrayList<>();
		int n = (int) Math.round(dur * fps);
		for (int i = 0; i < n; i++) {
			double t = i / fps;
			Render.Pose p = f.at(t);
			List<MakeNekoHybrid.Tri3> tris = MakeNekoHybrid.subTris(m, p, null);
			MakeNekoHybrid.floorTris(tris);
			BufferedImage img = MakeNekoHybrid.render(tris, MakeNekoHybrid.persp(new double[] {0, 25, 3}, yaw, 12, 128), 440, 520, 2);
			MakeNekoHybrid.label(img, title, sub);
			out.add(img);
		}
		return out;
	}

	public static void previews(Bb.Model m, File dir) throws Exception {
		// repos
		out(frames(m, t -> pose(m, "idle", t, 1.0), 3.0, 12, 35, "Repos (idle)", "respiration, doigts, oreilles, queue"), 8, dir, "anim_1_repos");
		// marche et course : deux cycles chacune, vues de trois quarts
		out(frames(m, t -> pose(m, "walk", t, 1.0), 2.0, 15, 78, "Marche (walk)", "foulée digitigrade, balancier des bras, queue"), 7, dir,
				"anim_2_marche");
		out(frames(m, t -> pose(m, "sprint", t, 1.0), 1.6, 15, 78, "Course (sprint)", "buste penché, phase de vol, oreilles couchées"), 7, dir,
				"anim_3_course");
		// saut -> chute -> atterrissage -> repos (enchaînement tel que joué dans le jeu)
		out(frames(m, t -> {
			if (t < 0.45) return pose(m, "jump", t, 1.0);
			if (t < 1.25) {
				double k = Math.min(1, (t - 0.45) / 0.2);
				return pose(m, "jump", 0.4, 1 - k, "fall", t - 0.45, k);
			}
			return pose(m, "idle", t - 1.25, 1.0, "landing", t - 1.25, 1.0);
		}, 1.95, 15, 70, "Saut, chute, atterrissage", "jump -> fall -> landing"), 7, dir, "anim_4_saut");
		// transformation puis retour
		out(frames(m, t -> {
			if (t < 1.5) return pose(m, "transformation", t, 1.0);
			if (t < 2.1) return pose(m, "idle", t - 1.5, 1.0);
			return pose(m, "transformation_retour", t - 2.1, 1.0);
		}, 2.9, 15, 30, "Transformation", "humain -> hybride (1,5 s), puis retour (0,7 s)"), 7, dir, "anim_5_transformation");
	}

	/** GIF animé + planche PNG de 8 images régulières (pour relire l'animation d'un coup d'oeil). */
	static void out(List<BufferedImage> frames, int delayCs, File dir, String name) throws Exception {
		writeGif(frames, delayCs, new File(dir, name + ".gif"));
		List<BufferedImage> pick = new ArrayList<>();
		int n = Math.min(8, frames.size());
		for (int i = 0; i < n; i++) pick.add(frames.get(i * frames.size() / n));
		ImageIO.write(MakeNekoHybrid.sheet(pick, 4, 0.75), "png", new File(dir, name + ".png"));
	}

	/** GIF animé en boucle (delai en centièmes de seconde). */
	static void writeGif(List<BufferedImage> frames, int delayCs, File f) throws Exception {
		ImageWriter w = ImageIO.getImageWritersByFormatName("gif").next();
		try (ImageOutputStream out = ImageIO.createImageOutputStream(f)) {
			w.setOutput(out);
			w.prepareWriteSequence(null);
			boolean first = true;
			for (BufferedImage img : frames) {
				BufferedImage rgb = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB);
				rgb.getGraphics().drawImage(img, 0, 0, null);
				IIOMetadata md = w.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(rgb), null);
				String fmt = md.getNativeMetadataFormatName();
				IIOMetadataNode root = (IIOMetadataNode) md.getAsTree(fmt);
				IIOMetadataNode gce = child(root, "GraphicControlExtension");
				gce.setAttribute("disposalMethod", "none");
				gce.setAttribute("userInputFlag", "FALSE");
				gce.setAttribute("transparentColorFlag", "FALSE");
				gce.setAttribute("delayTime", String.valueOf(delayCs));
				gce.setAttribute("transparentColorIndex", "0");
				if (first) {
					IIOMetadataNode aes = child(root, "ApplicationExtensions");
					IIOMetadataNode ae = new IIOMetadataNode("ApplicationExtension");
					ae.setAttribute("applicationID", "NETSCAPE");
					ae.setAttribute("authenticationCode", "2.0");
					ae.setUserObject(new byte[] {1, 0, 0});
					aes.appendChild(ae);
					first = false;
				}
				md.setFromTree(fmt, root);
				w.writeToSequence(new IIOImage(rgb, null, md), null);
			}
			w.endWriteSequence();
		}
	}

	static IIOMetadataNode child(IIOMetadataNode root, String name) {
		for (int i = 0; i < root.getLength(); i++) {
			if (root.item(i).getNodeName().equalsIgnoreCase(name)) return (IIOMetadataNode) root.item(i);
		}
		IIOMetadataNode n = new IIOMetadataNode(name);
		root.appendChild(n);
		return n;
	}
}
