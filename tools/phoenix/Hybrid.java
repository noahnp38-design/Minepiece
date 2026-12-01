import java.util.*;

/**
 * Forme hybride (Marco à Wano) : le skin du joueur est conservé (tête et torse humains, comme Marco), les bras sont cachés
 * en jeu et remplacés par deux grandes ailes de plumes cyan pâle articulées (épaule, bras, avant-bras, main). Chaque
 * section porte deux couches de couvertures en écailles (devant et derrière : l'aile est pleine sous tous les angles)
 * qui recouvrent la racine des longues rémiges (secondaires, primaires en éventail : un os par primaire). Les flammes
 * vivantes jaillissent du bord d'attaque et de la pointe des plumes, et des éclats de flamme jaune-orangé montent des
 * ailes (localisateurs « loc_gold_* »). Trois chaînes d'anneaux dorés pendent du bas du dos (queue de Marco). Serres
 * cyan à griffes blanches sur les pieds (3 doigts avant + 1 arrière, manchette de plumes, flammes aux chevilles).
 *
 * Os racines rattachés au joueur en jeu : body (torse), wing_r / wing_l (au torse, pivot à l'épaule), leg_r / leg_l
 * (aux jambes). Pose de repos du fichier = ailes grandes ouvertes dans le plan du dos (plumes vers les pieds) : en vol
 * le torse est couché, les plumes pointent donc vers l'arrière.
 * Côté droit du joueur = +X dans ce fichier (le jeu tourne le modèle de 180° autour de Z).
 */
public final class Hybrid implements Pal {
	private Hybrid() {}

	/** Agrandissement des ailes (grandes ailes impressionnantes) ; elles naissent aux épaules : les bras SONT les ailes. */
	static final double WING_SCALE = 1.32, WING_BACK_X = 0.0, WING_BACK_Z = 0.3;
	/** Chaînes dorées du dos : segments par chaîne, longueur d'un segment. */
	static final int CHAIN_SEGS = 6;
	static final double CHAIN_LEN = 2.5;

	public static Bb.Model build() {
		Bb.Model m = new Bb.Model("tori_tori_phoenix_hybrid", HybridAtlas.W, HybridAtlas.H);
		m.textures.add(new Bb.Tex("phoenix_hybrid_atlas.png", HybridAtlas.get()));
		Bb.Group body = m.root.group("body", 0, 24, 0);
		for (int s = 1; s >= -1; s -= 2) {
			Bb.Group w = wing(body, s);
			Rig.xform(w, new double[] {5 * s, 22, 0.6}, WING_SCALE, WING_BACK_X * s, 0, WING_BACK_Z);
		}
		chains(body);
		leg(m.root, 1);
		leg(m.root, -1);
		Anims.hybrid(m);
		return m;
	}

	/** Trois chaînes d'anneaux dorés qui pendent du bas du dos (le jeu dessine les anneaux et les fait onduler). */
	static void chains(Bb.Group body) {
		Bb.Group th = body.group("tail_h", 0, 13.4, 2.3).rot(-14, 0, 0);
		for (int k = 0; k < 3; k++) {
			double x = (k - 1) * 1.5;
			Bb.Group prev = th;
			double y = 13.4;
			for (int j = 0; j < CHAIN_SEGS; j++) {
				Bb.Group sg = prev.group("chain_" + k + "_" + j, x, y, 2.3);
				if (j == 0) sg.rot(0, 0, -(k - 1) * 7);
				Rig.ringsDown(sg, "chain_" + k + "_" + j, x, y, 2.3, CHAIN_LEN, 2.1 - 0.5 * j / (CHAIN_SEGS - 1.0));
				prev = sg;
				y -= CHAIN_LEN;
			}
		}
	}

	// ------------------------------------------------------------------ aile

	/** Couvertures en écailles d'une section : une couche devant, une derrière (les rémiges passent entre les deux). */
	static void coverts(Bb.Group g, String name, double x, double y, double w, double len, int[] reg, double rz) {
		Rig.featherDown(g, "mem_" + name + "_f", x, y, 0.42, w, len, reg, 64, 48, -8, 0, rz);
		Rig.featherDown(g, "mem_" + name + "_b", x, y, 2.22, w, len, reg, 64, 48, -6, 0, rz);
	}

	static Bb.Group wing(Bb.Group root, int s) {
		String sd = s > 0 ? "r" : "l";
		double sx = 5 * s;
		Bb.Group wing = root.group("wing_" + sd, sx, 22, 0.6);

		// épaule : épaulière d'écailles et petites plumes (le bras humain est caché, l'aile le remplace)
		Bb.Group sh = wing.group("shoulder_" + sd, sx, 22, 0.6);
		Rig.box(sh, "pauldron_" + sd, s * 3.9, 19.8, -2.1, s * 8.1, 24.2, 2.1, HybridAtlas.SHOULDER, 32, 16);
		for (int i = 0; i < 3; i++) {
			Rig.featherDown(sh, "fw_sh_" + sd + i, s * (5.4 + i * 1.3), 24.0, -1.0 + i * 1.0, 2.6, 5.5, HybridAtlas.SMALL[i], 8, 16,
					-10 - i * 8, 0, s * (152 - i * 14));
		}
		Rig.flame(sh, "shoulder_" + sd, s * 6.5, 24.4, 0.2, s * 1.0, 2.6, 1.0);

		// bras de l'aile (humérus)
		Bb.Group arm = wing.group("wing_" + sd + "_arm", sx, 22, 0.6);
		Rig.box(arm, "bone_" + sd + "_arm", s * 6.6, 20.6, -0.6, s * 14.3, 23.2, 2.2, HybridAtlas.EDGE, 32, 16);
		Bb.Group covA = arm.group("cov_" + sd + "_arm", s * 10, 21.6, 1.0);
		coverts(covA, sd + "_arm", s * 10.6, 22.4, 10.4, 9.6, HybridAtlas.MEMBRANE[0], s * 4);
		Bb.Group secA = arm.group("sec_" + sd + "_arm", s * 10, 21.2, 1.3);
		for (int i = 0; i < 5; i++) {
			Rig.featherDown(secA, "fs_" + sd + "_arm" + i, s * (7.4 + i * 1.75), 21.2, 1.3 + i * 0.012, 4.3, 15.4 - i * 0.3,
					HybridAtlas.SECONDARY[i % 4], 10, 44, -7, 0, s * (1 + i * 2.5));
		}
		Rig.featherDown(arm, "fe_" + sd + "_arm", s * 10.5, 22.9, 0.9, 7.6, 3.0, HybridAtlas.NONE, 8, 8, -172, 0, s * 4);
		Rig.flame(arm, "gold_" + sd + "_arm0", s * 9.2, 19.6, 2.4, s * 0.6, 3.2, 1.8);
		Rig.flame(arm, "gold_" + sd + "_arm1", s * 12.6, 18.2, -0.2, s * 0.4, 2.8, -1.6);

		// avant-bras
		Bb.Group fore = arm.group("wing_" + sd + "_fore", s * 14, 22, 0.8);
		Rig.box(fore, "bone_" + sd + "_fore", s * 13.8, 21.0, -0.4, s * 22.2, 22.9, 1.9, HybridAtlas.EDGE, 32, 16);
		Bb.Group covF = fore.group("cov_" + sd + "_fore", s * 18, 21.6, 0.9);
		coverts(covF, sd + "_fore", s * 18.1, 22.2, 9.8, 9.0, HybridAtlas.MEMBRANE[1], s * 12);
		Bb.Group secF = fore.group("sec_" + sd + "_fore", s * 18, 21.3, 1.3);
		for (int i = 0; i < 5; i++) {
			Rig.featherDown(secF, "fs_" + sd + "_fore" + i, s * (15.2 + i * 1.6), 21.3, 1.3 + i * 0.012, 4.3, 14.6 - i * 0.45,
					HybridAtlas.SECONDARY[(i + 1) % 4], 10, 44, -6, 0, s * (12 + i * 3));
		}
		Rig.featherDown(fore, "fe_" + sd + "_fore", s * 18.0, 22.6, 0.75, 8.0, 3.0, HybridAtlas.NONE, 8, 8, -172, 0, s * 2);
		Rig.flame(fore, "gold_" + sd + "_fore0", s * 17.0, 18.8, 2.4, s * 0.6, 3.0, 1.8);
		Rig.flame(fore, "gold_" + sd + "_fore1", s * 20.5, 17.0, -0.2, s * 0.8, 2.6, -1.6);

		// main (poignet) et primaires en éventail
		Bb.Group hand = fore.group("wing_" + sd + "_hand", s * 22, 22, 0.8);
		Rig.box(hand, "bone_" + sd + "_hand", s * 21.8, 21.2, 0.0, s * 27.6, 22.7, 1.6, HybridAtlas.EDGE, 32, 16);
		Bb.Group alula = hand.group("cov_" + sd + "_hand", s * 24, 22, 0.8);
		coverts(alula, sd + "_hand", s * 24.4, 22.2, 7.6, 7.6, HybridAtlas.MEMBRANE[2], s * 30);
		for (int i = 0; i < 6; i++) {
			double bx = s * (22.4 + i * 0.95);
			Bb.Group p = hand.group("prim_" + sd + "_" + i, bx, 21.9, 1.2).rot(-4, 0, s * (28 + i * 10));
			Rig.featherDown(p, "fp_" + sd + "_" + i, bx, 21.9, 1.25 + i * 0.03, 4.5, 17.5 + i * 1.0, HybridAtlas.PRIMARY[i % 4], 12, 56, 0, 0, 0);
		}
		Rig.featherDown(hand, "fe_" + sd + "_hand", s * 24.8, 22.4, 0.7, 5.6, 2.8, HybridAtlas.NONE, 8, 8, -170, 0, s * -4);
		Rig.flame(hand, "gold_" + sd + "_hand0", s * 24.5, 19.0, 2.3, s * 1.0, 2.6, 1.6);
		return wing;
	}

	/**
	 * Serres : la jambe humaine s'arrête au genou (le jeu la raccourcit), puis tarse d'oiseau FIN (les deux jambes sont bien
	 * séparées), manchette de plumes au genou avec flammes, pied et trois longs doigts articulés en éventail (3 phalanges,
	 * griffe recourbée en 2 segments) + ergot arrière.
	 */
	static void leg(Bb.Group root, int s) {
		String sd = s > 0 ? "r" : "l";
		double cx = 1.9 * s;
		Bb.Group leg = root.group("leg_" + sd, cx, 12, 0);
		Bb.Group talon = leg.group("talon_" + sd, cx, 6, 0);
		Rig.box(talon, "cuff_" + sd, cx - 1.75, 5.0, -2.0, cx + 1.75, 7.2, 2.0, HybridAtlas.CUFF, 32, 8);
		for (int i = 0; i < 4; i++) {
			double a = i * 90 + 45;
			double fx = cx + Math.sin(Math.toRadians(a)) * 1.5, fz = Math.cos(Math.toRadians(a)) * 1.6;
			Rig.featherDown(talon, "fw_cuff_" + sd + i, fx, 6.2, fz, 1.8, 3.2, HybridAtlas.SMALL[i % 3], 8, 16, Math.cos(Math.toRadians(a)) * 28, 0,
					-Math.sin(Math.toRadians(a)) * 28);
		}
		Rig.box(talon, "tarsus_" + sd, cx - 1.05, 1.0, -1.05, cx + 1.05, 5.6, 1.05, HybridAtlas.TALON_SCALE, 16, 16);
		Rig.box(talon, "pad_" + sd, cx - 1.3, 0, -1.5, cx + 1.3, 1.25, 1.2, HybridAtlas.TALON_SMOOTH, 16, 16);
		Rig.flame(talon, "ankle_" + sd + "0", cx + 2.1 * s, 6.6, 0, s * 1.2, 2.6, 0.6);
		Rig.flame(talon, "ankle_" + sd + "1", cx, 6.8, 2.2, 0, 2.8, 1.6);
		Rig.flame(talon, "ankle_" + sd + "2", cx - 2.0 * s, 6.5, -0.6, -s * 0.9, 2.2, -0.4);
		for (int i = 0; i < 3; i++) {
			double x = cx + s * (-0.75 + i * 0.75);
			double ang = -(i - 1) * 30 * s;
			Bb.Group toe = talon.group("toe_" + sd + "_" + i, x, 0.55, -1.3).rot(0, ang, 0);
			Rig.box(toe, "toe_" + sd + i + "_a", x - 0.5, 0, -4.3, x + 0.5, 1.05, -1.1, HybridAtlas.TOE, 16, 8);
			Bb.Group t2 = toe.group("toe_" + sd + "_" + i + "_mid", x, 0.55, -4.2).rot(-6, 0, 0);
			Rig.box(t2, "toe_" + sd + i + "_b", x - 0.42, 0.05, -6.6, x + 0.42, 0.95, -4.1, HybridAtlas.TOE, 16, 8);
			Bb.Group cl = t2.group("claw_" + sd + "_" + i, x, 0.55, -6.5).rot(-28, 0, 0);
			Rig.box(cl, "claw_" + sd + i + "_a", x - 0.36, 0.15, -8.0, x + 0.36, 0.9, -6.5, HybridAtlas.CLAW, 8, 8);
			Bb.Group ct = cl.group("claw_" + sd + "_" + i + "_tip", x, 0.5, -7.9).rot(-40, 0, 0);
			Rig.box(ct, "claw_" + sd + i + "_b", x - 0.24, 0.25, -9.1, x + 0.24, 0.75, -7.9, HybridAtlas.CLAW, 8, 8);
		}
		Bb.Group hind = talon.group("toe_" + sd + "_back", cx, 0.55, 1.0);
		Rig.box(hind, "toe_" + sd + "_back_a", cx - 0.45, 0, 0.9, cx + 0.45, 1.0, 3.0, HybridAtlas.TOE, 16, 8);
		Bb.Group hc = hind.group("claw_" + sd + "_back", cx, 0.5, 2.9).rot(40, 0, 0);
		Rig.box(hc, "claw_" + sd + "_back", cx - 0.32, 0.15, 2.9, cx + 0.32, 0.85, 4.4, HybridAtlas.CLAW, 8, 8);
	}


	// ------------------------------------------------------------------ aperçus

	static void run() throws Exception {
		Bb.Model m = build();
		MakePhoenix.writeModel(m, true);
		Bb.Model man = Rig.mannequin(false);
		String[][] shots = {
				{"hybride_repos_face", "idle", "0.5", "180", "8"},
				{"hybride_repos_dos", "idle", "0.5", "20", "12"},
				{"hybride_repos_profil", "idle", "0.5", "270", "6"},
				{"hybride_marche", "walk", "0.25", "200", "8"},
				{"hybride_course", "run", "0.1", "160", "10"},
				{"hybride_course_profil", "run", "0.3", "270", "6"},
				{"hybride_course_dos", "run", "0.45", "20", "14"},
				{"hybride_ailes_deployees", "wing_spread", "1", "200", "10"},
				{"hybride_ailes_deployees_dos", "wing_spread", "1", "20", "10"},
				{"hybride_ailes_repliees", "wing_fold", "1", "150", "8"},
				{"hybride_vol_battement_haut", "flight_flap", "0.05", "160", "35"},
				{"hybride_vol_battement_bas", "flight_flap", "0.33", "160", "35"},
				{"hybride_vol_plane", "flight_glide", "0.5", "200", "50"},
				{"hybride_vol_rapide", "flight_fast", "0.2", "160", "40"},
				{"hybride_pique", "flight_dive", "0.3", "120", "25"},
				{"hybride_blue_bird", "blue_bird_cast", "0.25", "200", "10"},
				{"hybride_tempete", "phoenix_storm_cast", "0.55", "200", "10"},
				{"hybride_transformation_a", "transform_hybrid", "0.7", "200", "10"},
				{"hybride_transformation_b", "transform_hybrid", "1.2", "200", "10"},
				{"hybride_transformation_c", "transform_hybrid", "1.55", "200", "10"},
				{"hybride_transformation_d", "transform_hybrid", "1.75", "200", "10"},
		};
		for (String[] sh : shots) {
			Render.Pose p = new Render.Pose().anim(m, sh[1], Double.parseDouble(sh[2]), 1);
			List<Render.Quad> q = new ArrayList<>(Render.quads(m, p));
			// pose du mannequin : en vol, le torse est couché (comme en jeu)
			boolean flying = sh[1].startsWith("flight") || sh[1].equals("flight_dive");
			Render.Pose mp = new Render.Pose();
			List<Render.Quad> mq = Render.quads(man, mp);
			q.addAll(mq);
			if (flying) q = tilt(q, -80);
			Render.View v = MakePhoenix.view(Double.parseDouble(sh[3]), Double.parseDouble(sh[4]), 5.2, 0, flying ? 16 : 18, flying ? -4 : 0, 0xFF26303E);
			MakePhoenix.png(Render.down(Render.render(q, 1600, 1200, MakePhoenix.scaled(v, 4)), 2), MakePhoenix.TOOLS.resolve("previews/" + sh[0] + ".png"));
		}
	}

	/** Couche tout (joueur + ailes) vers l'avant autour d'un point au niveau du bassin, comme le vol en jeu. */
	static List<Render.Quad> tilt(List<Render.Quad> qs, double deg) {
		double[] m = Render.mul(Render.tr(0, 16, 0), Render.mul(Render.rx(deg), Render.tr(0, -16, 0)));
		List<Render.Quad> out = new ArrayList<>();
		for (Render.Quad q : qs) {
			double[][] p = new double[4][];
			for (int i = 0; i < 4; i++) p[i] = Render.apply(m, q.p()[i][0], q.p()[i][1], q.p()[i][2]);
			out.add(new Render.Quad(p, q.uv(), q.tex(), q.texW(), q.texH(), q.bright()));
		}
		return out;
	}
}
