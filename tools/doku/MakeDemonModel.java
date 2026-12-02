import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import javax.imageio.ImageIO;

/**
 * Doku Doku no Mi : modèle Blockbench du VENOM DEMON (Jigoku no Shinpan), d'après les images de l'anime envoyées par
 * l'utilisateur : une énorme masse de venin magenta et pourpre qui dégouline en coulures cramoisies et se fond dans une
 * grande flaque derrière le joueur ; un visage de crâne au milieu du torse (orbites noires, trou de nez, rangées de dents,
 * mâchoire articulée) d'où sort de la fumée pâle ; une couronne de pics qui coulent vers le haut entre deux cornes ;
 * petites ailes de chauve-souris aux épaules ; bras énormes terminés par des mains griffues près du sol. Texture pixel-art
 * peinte par le code (mêmes matières que l'hydre : MakeHydraModel ; « TOOTH » sert ici à la fumée pâle).
 * Animations : idle (respire, mâchoire, ailes, fumée), roar (se cabre, mains levées, gueule béante, fumée qui jaillit),
 * punch_l / punch_r (une main frappe vers l'avant), slam (les deux mains levées puis abattues).
 * Avant = -Z, Y vers le haut, origine = pieds du joueur (le démon se dresse derrière lui, +Z).
 *
 * Compiler et lancer depuis la racine du projet :
 *   javac -d build/tools-doku tools/phoenix/Bb.java tools/phoenix/Render.java tools/doku/MakeHydraModel.java tools/doku/MakeDemonModel.java
 *   java -cp build/tools-doku MakeDemonModel
 */
public class MakeDemonModel {
	/** Magenta-pourpre aux coulures cramoisies (comme l'anime) ; « tooth » = fumée pâle, « mouth » = orbites noires. */
	static final MakeHydraModel.Pal DEMON = new MakeHydraModel.Pal(0x1E0418, 0x3A0830, 0x641448, 0xB82A50, 0xF06A8A, 0x2A0624, 0x4E0E3C,
			0x3A0830, 0x9A2050, 0xE6D6EA, 0xB8A0C8, 0x0A0206, 0x3A0A24, 0xFF3040, 0x0A0206);

	public static void main(String[] args) throws Exception {
		MakeHydraModel.reset(512);
		Bb.Model m = build();
		BufferedImage tex = MakeHydraModel.paint(DEMON);
		m.textures.add(new Bb.Tex("doku_demon", tex));
		String bb = Bb.toBbmodel(m);
		File assets = new File("src/client/resources/assets/minepiece");
		Files.writeString(new File(assets, "doku/doku_demon.bbmodel").toPath(), bb, StandardCharsets.UTF_8);
		Files.writeString(new File("tools/doku/models/doku_demon.bbmodel").toPath(), bb, StandardCharsets.UTF_8);
		ImageIO.write(tex, "png", new File(assets, "textures/entity/doku/doku_demon.png"));
		previews(m);
		System.out.println("démon : " + m.cubeCount() + " cubes, " + m.anims.size() + " animations, texture " + MakeHydraModel.TEX);
	}

	static Bb.Cube box(String n, double x1, double y1, double z1, double x2, double y2, double z2, MakeHydraModel.Mat mat) {
		return MakeHydraModel.box(n, x1, y1, z1, x2, y2, z2, mat);
	}

	static final MakeHydraModel.Mat GOO = MakeHydraModel.Mat.GOO, BELLY = MakeHydraModel.Mat.BELLY, HORN = MakeHydraModel.Mat.HORN,
			SMOKE = MakeHydraModel.Mat.TOOTH, EYE = MakeHydraModel.Mat.EYE, HOLE = MakeHydraModel.Mat.MOUTH, WING = MakeHydraModel.Mat.WING,
			POOL = MakeHydraModel.Mat.POOL, SCALE = MakeHydraModel.Mat.SCALE, DRIP = MakeHydraModel.Mat.DRIP;

	static void drip(Bb.Group parent, String name, double x, double y, double z, double len, double w) {
		Bb.Group d = parent.group(name, x, y, z);
		MakeHydraModel.dripCubes(d, name, x, y, z, len, w);
	}

	static Bb.Model build() {
		Bb.Model m = new Bb.Model("doku_demon", MakeHydraModel.TEX, MakeHydraModel.TEX);
		Bb.Group root = m.root.group("demon", 0, 0, 0);
		// grande flaque de venin
		Bb.Group pool = root.group("pool", 0, 0, 0);
		double[][] pl = {{-24, -12, 24, 26}, {-31, -4, -22, 18}, {22, 0, 31, 20}, {-14, -18, 13, -11}, {-12, 25, 12, 31}};
		for (int i = 0; i < pl.length; i++) {
			pool.add(box("pool_" + i, pl[i][0], 0.05 + i * 0.02, pl[i][1], pl[i][2], 0.6 + i * 0.02, pl[i][3], POOL));
		}
		// tronc qui se fond dans la flaque, derrière le joueur
		Bb.Group body = root.group("body", 0, 24, 14);
		body.add(box("mound", -17, 0, 4, 17, 6, 27, GOO));
		body.add(box("trunk", -13, 4, 7, 13, 30, 23, GOO));
		body.add(box("trunk_front", -10, 8, 5, 10, 28, 7, GOO));
		for (int i = 0; i < 6; i++) {
			double x = -11 + i * 4.4;
			drip(body, "tdrip_" + i, x, 26, 5 + (i % 2) * 0.5, 5 + (i * 5) % 9, 2.4);
		}
		// torse massif, voûté vers l'avant
		body.add(box("torso", -19, 28, 3, 19, 67, 26, GOO));
		body.add(box("chest", -16, 30, -2, 16, 63, 4, GOO));
		body.add(box("belly_bulge", -14, 26, 1, 14, 34, 8, BELLY));
		for (int i = 0; i < 7; i++) {
			double x = -15 + i * 5;
			drip(body, "cdrip_" + i, x, 30, -1.5, 4 + (i * 7) % 8, 2.6);
		}
		// épaules
		for (int sd = -1; sd <= 1; sd += 2) {
			String s = sd < 0 ? "l" : "r";
			body.add(box("shoulder_" + s, sd < 0 ? -30 : 17, 46, 4, sd < 0 ? -17 : 30, 66, 24, GOO));
			drip(body, "sdrip_" + s, 26 * sd, 46, 6, 6, 2.6);
		}
		// visage de crâne (groupe « head » : il se cabre en rugissant)
		Bb.Group head = body.group("head", 0, 50, 8);
		head.add(box("brow", -14.5, 60, -4.2, 14.5, 64.5, 2, GOO));
		head.add(box("face", -13.5, 42, -3.2, 13.5, 61, 0, GOO));
		head.add(box("eye_l", -11, 49.5, -3.6, -3.5, 57.5, -3, HOLE));
		head.add(box("eye_r", 3.5, 49.5, -3.6, 11, 57.5, -3, HOLE));
		head.add(box("pupil_l", -8, 52.8, -3.75, -6.5, 54.3, -3.5, EYE));
		head.add(box("pupil_r", 6.5, 52.8, -3.75, 8, 54.3, -3.5, EYE));
		head.add(box("nose", -1.5, 46, -3.6, 1.5, 48.8, -3, HOLE));
		for (int i = 0; i < 6; i++) {
			double x = -6.25 + i * 2.5;
			head.add(box("tooth_" + i, x - 1.05, 40.2, -3.9, x + 1.05, 45.2, -1.5, SCALE));
		}
		for (int i = 0; i < 4; i++) {
			drip(head, "fdrip_" + i, -11 + i * 7.3, 60, -3.8, 3 + (i * 3) % 5, 2.2);
		}
		// mâchoire articulée : dents du bas, bave
		Bb.Group jaw = head.group("jaw", 0, 41, 4);
		jaw.add(box("jaw_main", -11, 31, -3, 11, 41, 6, GOO));
		jaw.add(box("mouth_hole", -9, 40.2, -2.6, 9, 41.2, 4, HOLE));
		for (int i = 0; i < 5; i++) {
			double x = -5 + i * 2.5;
			jaw.add(box("ltooth_" + i, x - 0.95, 38.6, -3.4, x + 0.95, 42.4, -1.4, SCALE));
		}
		for (int i = 0; i < 4; i++) {
			drip(jaw, "jdrip_" + i, -7 + i * 4.6, 31, -1, 5 + (i * 5) % 7, 2.4);
		}
		// fumée pâle qui sort des côtés de la gueule
		for (int sd = -1; sd <= 1; sd += 2) {
			String s = sd < 0 ? "l" : "r";
			Bb.Group sm = head.group("smoke_" + s, 13 * sd, 44, -2);
			sm.add(box("smoke_" + s + "_1", sd < 0 ? -19 : 11, 39, -6, sd < 0 ? -11 : 19, 47, 1, SMOKE));
			sm.add(box("smoke_" + s + "_2", sd < 0 ? -24 : 18, 41, -5, sd < 0 ? -18 : 24, 48, 0, SMOKE));
			sm.add(box("smoke_" + s + "_3", sd < 0 ? -22 : 16, 46, -4, sd < 0 ? -16 : 22, 52, 1, SMOKE));
			sm.add(box("smoke_" + s + "_4", sd < 0 ? -28 : 23, 43, -3, sd < 0 ? -23 : 28, 48, 1, SMOKE));
		}
		// couronne : deux cornes sur les côtés, pics de venin qui coulent vers le haut au milieu
		for (int sd = -1; sd <= 1; sd += 2) {
			String s = sd < 0 ? "l" : "r";
			double x = 14 * sd;
			Bb.Group h1 = head.group("horn_" + s, x, 66, 12).rot(0, 0, 18 * -sd);
			h1.add(box("horn_" + s + "_1", x - 3, 66, 9, x + 3, 74, 15, GOO));
			Bb.Group h2 = h1.group("horn_" + s + "_2", x, 74, 12).rot(0, 0, 14 * sd);
			h2.add(box("horn_" + s + "_2c", x - 2, 74, 10, x + 2, 82, 14, GOO));
			Bb.Group h3 = h2.group("horn_" + s + "_3", x, 82, 12).rot(0, 0, 12 * sd);
			h3.add(box("horn_" + s + "_3c", x - 1, 82, 11, x + 1, 88, 13, GOO));
		}
		double[][] spikes = {{-5, 82, 11, 2.4}, {0.5, 89, 12, 2.8}, {6, 80, 11, 2.4}, {-9.5, 76, 13, 2}};
		for (int i = 0; i < spikes.length; i++) {
			double x = spikes[i][0], top = spikes[i][1], z = spikes[i][2], w = spikes[i][3];
			Bb.Group sp = head.group("spike_" + i, x, 66, z);
			sp.add(box("spike_" + i + "_a", x - w, 65, z - w, x + w, top - 5, z + w, GOO));
			sp.add(box("spike_" + i + "_m", x - w * 0.85, top - 5.2, z - w * 0.85, x + w * 0.85, top - 2.5, z + w * 0.85, GOO));
			sp.add(box("spike_" + i + "_b", x - w * 1.0, top - 2.7, z - w * 1.0, x + w * 1.0, top, z + w * 1.0, DRIP));
		}
		// petites ailes de chauve-souris aux épaules
		for (int sd = -1; sd <= 1; sd += 2) {
			String s = sd < 0 ? "l" : "r";
			Bb.Group wing = body.group("wing_" + s, 20 * sd, 62, 20).rot(0, 24 * -sd, 30 * sd);
			double far = 44 * sd, near = 20 * sd;
			wing.add(box("wing_bone_" + s, Math.min(far, near), 56.5, 19, Math.max(far, near), 59.5, 21.5, GOO));
			double[] fx = {42, 35, 28};
			for (int k = 0; k < fx.length; k++) {
				double xx = fx[k] * sd;
				wing.add(box("wing_finger_" + s + k, xx - 0.9, 40, 19.5, xx + 0.9, 58, 21, GOO).rot(0, 0, (12 - k * 6) * -sd, new double[] {xx, 58, 20}));
			}
			wing.add(box("wing_membrane_" + s, sd < 0 ? -42 : 21, 41, 19.9, sd < 0 ? -21 : 42, 57, 20.7, WING));
			double[] wd = {38, 31, 25};
			for (int k = 0; k < wd.length; k++) {
				drip(wing, "wdrip_" + s + k, wd[k] * sd, 41, 20.3, 4 + k * 2, 1.8);
			}
			// bras énormes : épaule, avant-bras vers l'avant, grande main griffue près du sol
			double ax = 25 * sd;
			Bb.Group arm = body.group("arm_" + s, ax, 56, 13);
			arm.add(box("upper_" + s, ax - 6, 30, 7, ax + 6, 54, 19, GOO));
			drip(arm, "adrip_" + s, ax + 4 * sd, 32, 10, 7, 2.6);
			Bb.Group fore = arm.group("forearm_" + s, ax, 32, 13).rot(40, 0, 0);
			fore.add(box("forearm_" + s + "c", ax - 5, 12, 8, ax + 5, 33, 18, GOO));
			Bb.Group hand = fore.group("hand_" + s, ax, 13, 13).rot(-25, 0, 0);
			hand.add(box("palm_" + s, ax - 8, 3, 5, ax + 8, 15, 21, GOO));
			hand.add(box("knuckle_" + s, ax - 7.5, 8, 3, ax + 7.5, 14, 5.5, BELLY));
			for (int c = 0; c < 4; c++) {
				double cx = ax - 5.7 + c * 3.8;
				Bb.Group finger = hand.group("finger_" + s + c, cx, 6, 5).rot(-35 - (c % 2) * 8, (c - 1.5) * 6 * sd, 0);
				finger.add(box("finger_" + s + c + "_1", cx - 1.5, 3, -4, cx + 1.5, 7, 5.5, GOO));
				finger.add(box("finger_" + s + c + "_2", cx - 1.1, 2, -9, cx + 1.1, 5, -3.8, DRIP));
			}
			drip(hand, "hdrip_" + s, ax - 3 * sd, 3, 12, 6, 2.6);
		}
		anims(m);
		return m;
	}

	static void anims(Bb.Model m) {
		// idle : respire, la mâchoire bouge, les ailes battent, la fumée ondule, les bras se balancent
		Bb.Anim idle = m.anim("idle", 3.2, "loop");
		idle.key("body", "position", 0, 0, 0, 0).key("body", "position", 1.6, 0, 1.2, 0).key("body", "position", 3.2, 0, 0, 0);
		idle.key("head", "rotation", 0, 0, 0, 0).key("head", "rotation", 0.8, 3, 5, 0).key("head", "rotation", 1.6, -2, 0, 0)
				.key("head", "rotation", 2.4, 3, -5, 0).key("head", "rotation", 3.2, 0, 0, 0);
		idle.key("jaw", "rotation", 0, 0, 0, 0).key("jaw", "rotation", 1.0, -10, 0, 0).key("jaw", "rotation", 1.8, -3, 0, 0)
				.key("jaw", "rotation", 2.6, -12, 0, 0).key("jaw", "rotation", 3.2, 0, 0, 0);
		idle.key("wing_l", "rotation", 0, 0, 0, 0).key("wing_l", "rotation", 1.6, 0, -8, -12).key("wing_l", "rotation", 3.2, 0, 0, 0);
		idle.key("wing_r", "rotation", 0, 0, 0, 0).key("wing_r", "rotation", 1.6, 0, 8, 12).key("wing_r", "rotation", 3.2, 0, 0, 0);
		idle.key("arm_l", "rotation", 0, 0, 0, 0).key("arm_l", "rotation", 1.6, 6, 0, -4).key("arm_l", "rotation", 3.2, 0, 0, 0);
		idle.key("arm_r", "rotation", 0, 0, 0, 0).key("arm_r", "rotation", 1.6, -5, 0, 4).key("arm_r", "rotation", 3.2, 0, 0, 0);
		for (String s : new String[] {"l", "r"}) {
			idle.key("smoke_" + s, "scale", 0, 1, 1, 1).key("smoke_" + s, "scale", 0.8, 1.15, 1.15, 1.15).key("smoke_" + s, "scale", 1.6, 0.9, 0.9, 0.9)
					.key("smoke_" + s, "scale", 2.4, 1.2, 1.2, 1.2).key("smoke_" + s, "scale", 3.2, 1, 1, 1);
			idle.key("smoke_" + s, "position", 0, 0, 0, 0).key("smoke_" + s, "position", 1.6, 0, 1.5, 0).key("smoke_" + s, "position", 3.2, 0, 0, 0);
		}
		String[] drips = {"tdrip_0", "tdrip_2", "tdrip_4", "cdrip_1", "cdrip_3", "cdrip_5", "jdrip_0", "jdrip_2", "fdrip_1", "fdrip_3", "sdrip_l",
				"sdrip_r", "adrip_l", "adrip_r", "hdrip_l", "hdrip_r", "wdrip_l1", "wdrip_r2"};
		for (int i = 0; i < drips.length; i++) {
			double o = (i * 0.43) % 2.7;
			idle.key(drips[i], "scale", 0, 1, 1, 1).key(drips[i], "scale", Math.max(0.05, o), 1, 1, 1)
					.key(drips[i], "scale", Math.min(3.15, o + 0.5), 1.35, 1.35, 1.35).key(drips[i], "scale", 3.2, 1, 1, 1);
		}
		// roar : se cabre, mains levées, gueule béante, la fumée jaillit, tout tremble
		Bb.Anim roar = m.anim("roar", 1.6, "once");
		roar.key("body", "rotation", 0, 0, 0, 0).key("body", "rotation", 0.3, 8, 0, 0).key("body", "rotation", 1.2, 6, 0, 0)
				.key("body", "rotation", 1.6, 0, 0, 0);
		roar.key("head", "rotation", 0, 0, 0, 0).key("head", "rotation", 0.25, 14, 0, 0).key("head", "rotation", 0.45, 11, 3, 2)
				.key("head", "rotation", 0.65, 14, -3, -2).key("head", "rotation", 0.85, 11, 3, 2).key("head", "rotation", 1.1, 12, 0, 0)
				.key("head", "rotation", 1.6, 0, 0, 0);
		roar.key("jaw", "rotation", 0, 0, 0, 0).key("jaw", "rotation", 0.2, -40, 0, 0).key("jaw", "rotation", 1.15, -36, 0, 0)
				.key("jaw", "rotation", 1.6, 0, 0, 0);
		for (int sd = -1; sd <= 1; sd += 2) {
			String s = sd < 0 ? "l" : "r";
			roar.key("arm_" + s, "rotation", 0, 0, 0, 0).key("arm_" + s, "rotation", 0.3, 55, 0, 30 * sd).key("arm_" + s, "rotation", 1.2, 50, 0, 26 * sd)
					.key("arm_" + s, "rotation", 1.6, 0, 0, 0);
			roar.key("wing_" + s, "rotation", 0, 0, 0, 0).key("wing_" + s, "rotation", 0.3, 0, 12 * sd, 22 * sd)
					.key("wing_" + s, "rotation", 1.2, 0, 10 * sd, 18 * sd).key("wing_" + s, "rotation", 1.6, 0, 0, 0);
			roar.key("smoke_" + s, "scale", 0, 1, 1, 1).key("smoke_" + s, "scale", 0.3, 1.8, 1.8, 1.8).key("smoke_" + s, "scale", 1.2, 1.6, 1.6, 1.6)
					.key("smoke_" + s, "scale", 1.6, 1, 1, 1);
		}
		// punch : élan en arrière, la main frappe vers l'avant, le buste pivote
		for (int sd = -1; sd <= 1; sd += 2) {
			String s = sd < 0 ? "l" : "r";
			Bb.Anim p = m.anim("punch_" + s, 0.7, "once");
			p.key("arm_" + s, "rotation", 0, 0, 0, 0).key("arm_" + s, "rotation", 0.18, -25, 0, 0).key("arm_" + s, "rotation", 0.3, 70, 0, 0)
					.key("arm_" + s, "rotation", 0.45, 60, 0, 0).key("arm_" + s, "rotation", 0.7, 0, 0, 0);
			p.key("forearm_" + s, "rotation", 0, 0, 0, 0).key("forearm_" + s, "rotation", 0.18, 10, 0, 0)
					.key("forearm_" + s, "rotation", 0.3, -40, 0, 0).key("forearm_" + s, "rotation", 0.45, -32, 0, 0)
					.key("forearm_" + s, "rotation", 0.7, 0, 0, 0);
			p.key("body", "rotation", 0, 0, 0, 0).key("body", "rotation", 0.18, 0, 10 * sd, 0).key("body", "rotation", 0.3, -6, -14 * sd, 0)
					.key("body", "rotation", 0.7, 0, 0, 0);
			p.key("jaw", "rotation", 0, 0, 0, 0).key("jaw", "rotation", 0.3, -25, 0, 0).key("jaw", "rotation", 0.7, 0, 0, 0);
		}
		// slam : les deux mains levées au-dessus de la tête puis abattues
		Bb.Anim slam = m.anim("slam", 0.9, "once");
		for (String s : new String[] {"l", "r"}) {
			slam.key("arm_" + s, "rotation", 0, 0, 0, 0).key("arm_" + s, "rotation", 0.35, 140, 0, 0).key("arm_" + s, "rotation", 0.5, 30, 0, 0)
					.key("arm_" + s, "rotation", 0.65, 36, 0, 0).key("arm_" + s, "rotation", 0.9, 0, 0, 0);
			slam.key("forearm_" + s, "rotation", 0, 0, 0, 0).key("forearm_" + s, "rotation", 0.35, -35, 0, 0)
					.key("forearm_" + s, "rotation", 0.5, -10, 0, 0).key("forearm_" + s, "rotation", 0.9, 0, 0, 0);
		}
		slam.key("body", "rotation", 0, 0, 0, 0).key("body", "rotation", 0.35, 10, 0, 0).key("body", "rotation", 0.5, -14, 0, 0)
				.key("body", "rotation", 0.9, 0, 0, 0);
		slam.key("jaw", "rotation", 0, 0, 0, 0).key("jaw", "rotation", 0.35, -40, 0, 0).key("jaw", "rotation", 0.55, -10, 0, 0)
				.key("jaw", "rotation", 0.9, 0, 0, 0);
	}

	static void previews(Bb.Model m) throws Exception {
		double[][] views = {{180, 8, 0}, {150, 14, 0}, {90, 5, 0}, {0, 15, 0}, {165, 10, 1}};
		String[] names = {"face", "trois_quarts", "profil", "dos", "rugit"};
		for (int i = 0; i < views.length; i++) {
			Render.Pose pose = new Render.Pose();
			if (views[i][2] > 0) pose.anim(m, "roar", 0.5, 1);
			Render.View v = new Render.View();
			v.yaw = views[i][0];
			v.pitch = views[i][1];
			v.scale = 4.4;
			v.cy = 40;
			v.cz = 10;
			v.bg = 0xFF8CB4E8;
			v.emissive = false;
			ImageIO.write(Render.render(Render.quads(m, pose), 640, 480, v), "png", new File("tools/doku/previews/demon_" + names[i] + ".png"));
		}
	}
}
