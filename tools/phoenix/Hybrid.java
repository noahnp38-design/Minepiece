import java.util.*;

/**
 * Forme hybride (Marco) : le skin du joueur est conservé, proportions Minecraft. Les bras sont cachés en jeu et remplacés
 * par deux grandes ailes articulées (épaule, bras, articulation du coude, avant-bras, poignet, main) portant des rangées
 * de plumes de couverture, secondaires et primaires (chaque primaire est un os pour l'éventail) ; serres dorées sur les
 * pieds (3 doigts avant + 1 arrière, griffes recourbées, manchette de plumes et flammes aux chevilles) ; petites plumes
 * de flamme sur les épaules et le haut du dos.
 *
 * Os racines rattachés au joueur en jeu : body (torse), wing_r / wing_l (au torse, pivot à l'épaule), leg_r / leg_l
 * (aux jambes). Pose de repos du fichier = ailes grandes ouvertes dans le plan du dos (plumes vers les pieds) : en vol
 * le torse est couché, les plumes pointent donc vers l'arrière.
 * Côté droit du joueur = +X dans ce fichier (le jeu tourne le modèle de 180° autour de Z).
 */
public final class Hybrid implements Pal {
	private Hybrid() {}

	/** Agrandissement des ailes (grandes ailes impressionnantes) ; elles naissent aux épaules : les bras SONT les ailes. */
	static final double WING_SCALE = 1.28, WING_BACK_X = 0.0, WING_BACK_Z = 0.3;

	public static Bb.Model build() {
		Bb.Model m = new Bb.Model("tori_tori_phoenix_hybrid", Atlas.W, Atlas.H);
		m.textures.add(new Bb.Tex("phoenix_atlas.png", Atlas.get()));
		Bb.Group body = m.root.group("body", 0, 24, 0);
		backPlumes(body);
		for (int s = 1; s >= -1; s -= 2) {
			Bb.Group w = wing(body, s);
			Rig.xform(w, new double[] {5 * s, 22, 0.6}, WING_SCALE, WING_BACK_X * s, 0, WING_BACK_Z);
		}
		head(m.root);
		leg(m.root, 1);
		leg(m.root, -1);
		Anims.hybrid(m);
		return m;
	}

	/** Tête (rattachée à la tête du joueur) : huppe de flammes bleues et dorées, flamme sur le côté du visage. */
	static void head(Bb.Group root) {
		Bb.Group head = root.group("head", 0, 24, 0);
		Bb.Group crest = head.group("crest_h", 0, 32, 1);
		Rig.featherDown(crest, "fw_crest_h", 0, 31.9, 2.4, 4.2, 7.5, Atlas.CREST_FLAME, 16, 32, -148, 0, 0);
		Rig.featherDown(crest, "fg_crest_h0", 0, 32.05, 1.0, 2.2, 6.0, Atlas.CREST[0], 6, 24, -142, 0, 0);
		Rig.featherDown(crest, "fg_crest_h1", -1.5, 31.95, 1.5, 2.0, 5.0, Atlas.CREST[1], 6, 24, -138, 0, -20);
		Rig.featherDown(crest, "fg_crest_h2", 1.5, 31.95, 1.5, 2.0, 5.0, Atlas.CREST[2], 6, 24, -138, 0, 20);
		Rig.flame(crest, "crest_h", 0, 32.2, 1.2, 0, 3.5, 1.8);
		// flamme bleue qui s'échappe des tempes (comme Marco)
		Rig.flame(head, "temple_r", 4.1, 28.2, -0.5, 1.4, 3.0, 1.6);
		Rig.flame(head, "temple_l", -4.1, 28.2, -0.5, -1.0, 2.4, 1.6);
	}

	static void backPlumes(Bb.Group body) {
		Bb.Group back = body.group("back_plumes", 0, 23, 2.2);
		double[][] p = {{-2.6, -14}, {-0.9, -4}, {0.9, 4}, {2.6, 14}};
		for (int i = 0; i < p.length; i++) {
			Rig.featherDown(back, "fw_back_" + i, p[i][0], 23.4, 2.15 + i * 0.02, 2.6, 6.5, Atlas.H_SMALL[i % 3], 6, 12, -158, 0, p[i][1]);
		}
		Rig.flame(back, "back_0", 0, 23, 2.3, 0, 3.5, 2.5);
	}

	// ------------------------------------------------------------------ aile

	static Bb.Group wing(Bb.Group root, int s) {
		String sd = s > 0 ? "r" : "l";
		double sx = 5 * s;
		Bb.Group wing = root.group("wing_" + sd, sx, 22, 0.6);

		// épaule : épaulière de plumes de feu (le bras humain est caché, l aile le remplace)
		Bb.Group sh = wing.group("shoulder_" + sd, sx, 22, 0.6);
		Rig.box(sh, "pauldron_" + sd, s * 3.9, 19.8, -2.1, s * 8.1, 24.2, 2.1, Atlas.SHOULDER, 32, 16);
		for (int i = 0; i < 3; i++) {
			Rig.featherDown(sh, "fw_sh_" + sd + i, s * (5.2 + i * 1.3), 24.2, -1.2 + i * 1.1, 2.4, 5.5, Atlas.H_SMALL[i], 6, 12,
					-10 - i * 8, 0, s * (150 - i * 14));
		}
		Rig.flame(sh, "shoulder_" + sd, s * 6.5, 24.4, 0.2, s * 1.2, 3.2, 1.0);

		// bras de l'aile (humérus)
		Bb.Group arm = wing.group("wing_" + sd + "_arm", sx, 22, 0.6);
		Rig.box(arm, "bone_" + sd + "_arm", s * 6.6, 20.6, -0.6, s * 14.3, 23.2, 2.2, Atlas.H_EDGE, 32, 16);
		Bb.Group covA = arm.group("cov_" + sd + "_arm", s * 10, 21.6, 1.0);
		for (int i = 0; i < 5; i++) {
			Rig.featherDown(covA, "fc_" + sd + "_arm" + i, s * (7.3 + i * 1.5), 21.4, 1.0 - i * 0.01, 2.8, 6.5, Atlas.H_COVERT[i], 6, 16, -10, 0, s * (2 + i * 1.5));
		}
		Bb.Group secA = arm.group("sec_" + sd + "_arm", s * 10, 21.2, 1.7);
		for (int i = 0; i < 5; i++) {
			Rig.featherDown(secA, "fs_" + sd + "_arm" + i, s * (7.4 + i * 1.75), 21.2, 1.7 + i * 0.01, 3.4, 12.8 - i * 0.3, Atlas.H_SECONDARY[i % 4], 8, 32, -7, 0, s * (1 + i * 2.5));
		}
		// masse de flammes derrière les plumes : l aile est FAITE de feu, pas seulement de plumes
		Rig.featherDown(arm, "fm_" + sd + "_arm", s * 10.4, 21.6, 2.05, 8.6, 15.5, Atlas.WING_FLAME[0], 48, 64, -6, 0, s * 5);
		Rig.featherDown(arm, "fe_" + sd + "_arm", s * 10.6, 22.9, 0.8, 7.6, 3.8, Atlas.EDGE_FLAME[0], 32, 16, -172, 0, s * 4);
		Rig.featherDown(arm, "fm_" + sd + "_arm_f", s * 10.6, 22.0, 0.55, 8.4, 13.5, Atlas.WING_FLAME[1], 48, 64, -12, 0, s * 4);

		// avant-bras
		Bb.Group fore = arm.group("wing_" + sd + "_fore", s * 14, 22, 0.8);
		Rig.box(fore, "bone_" + sd + "_fore", s * 13.8, 21.0, -0.4, s * 22.2, 22.9, 1.9, Atlas.H_EDGE, 32, 16);
		Bb.Group covF = fore.group("cov_" + sd + "_fore", s * 18, 21.6, 0.9);
		for (int i = 0; i < 5; i++) {
			Rig.featherDown(covF, "fc_" + sd + "_fore" + i, s * (14.9 + i * 1.55), 21.6, 0.9 - i * 0.01, 2.7, 6.0, Atlas.H_COVERT[(i + 2) % 6], 6, 16, -10, 0, s * (8 + i * 2));
		}
		Bb.Group secF = fore.group("sec_" + sd + "_fore", s * 18, 21.3, 1.55);
		for (int i = 0; i < 5; i++) {
			Rig.featherDown(secF, "fs_" + sd + "_fore" + i, s * (15.2 + i * 1.6), 21.3, 1.55 + i * 0.01, 3.4, 11.6 - i * 0.45, Atlas.H_SECONDARY[(i + 1) % 4], 8, 32, -6, 0, s * (12 + i * 3));
		}
		Rig.featherDown(fore, "fm_" + sd + "_fore", s * 18.1, 21.4, 1.95, 8.8, 14.5, Atlas.WING_FLAME[1], 48, 64, -5, 0, s * 13);
		Rig.featherDown(fore, "fe_" + sd + "_fore", s * 18.0, 22.6, 0.75, 8.2, 3.6, Atlas.EDGE_FLAME[1], 32, 16, -172, 0, s * 2);
		Rig.featherDown(fore, "fm_" + sd + "_fore_f", s * 18.0, 21.8, 0.45, 8.6, 12.5, Atlas.WING_FLAME[0], 48, 64, -11, 0, s * 12);

		// main (poignet) et primaires en éventail
		Bb.Group hand = fore.group("wing_" + sd + "_hand", s * 22, 22, 0.8);
		Rig.box(hand, "bone_" + sd + "_hand", s * 21.8, 21.2, 0.0, s * 27.6, 22.7, 1.6, Atlas.H_EDGE, 32, 16);
		Bb.Group alula = hand.group("cov_" + sd + "_hand", s * 24, 22, 0.8);
		for (int i = 0; i < 3; i++) {
			Rig.featherDown(alula, "fc_" + sd + "_hand" + i, s * (22.8 + i * 1.6), 21.8, 0.75 - i * 0.01, 2.4, 5.2, Atlas.H_COVERT[(i + 4) % 6], 6, 16, -8, 0, s * (24 + i * 8));
		}
		for (int i = 0; i < 6; i++) {
			double bx = s * (22.4 + i * 0.95);
			Bb.Group p = hand.group("prim_" + sd + "_" + i, bx, 21.9, 1.2).rot(-4, 0, s * (28 + i * 10));
			Rig.featherDown(p, "fp_" + sd + "_" + i, bx, 21.9, 1.2 + i * 0.03, 3.6, 14.2 + i * 0.9, Atlas.H_PRIMARY[i % 4], 8, 48, 0, 0, 0);
		}
		Rig.featherDown(hand, "fm_" + sd + "_hand", s * 25.0, 21.7, 1.75, 9.5, 18.5, Atlas.WING_FLAME[2], 48, 64, -4, 0, s * 38);
		Rig.featherDown(hand, "fe_" + sd + "_hand", s * 24.8, 22.4, 0.7, 5.6, 3.2, Atlas.EDGE_FLAME[0], 32, 16, -170, 0, s * -4);
		Rig.featherDown(hand, "fm_" + sd + "_hand_f", s * 24.6, 22.0, 0.35, 8.0, 14.5, Atlas.WING_FLAME[2], 48, 64, -8, 0, s * 34);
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
		Rig.box(talon, "cuff_" + sd, cx - 1.75, 5.0, -2.0, cx + 1.75, 7.2, 2.0, Atlas.CUFF, 32, 8);
		for (int i = 0; i < 4; i++) {
			double a = i * 90 + 45;
			double fx = cx + Math.sin(Math.toRadians(a)) * 1.5, fz = Math.cos(Math.toRadians(a)) * 1.6;
			Rig.featherDown(talon, "fw_cuff_" + sd + i, fx, 6.2, fz, 1.8, 3.2, Atlas.H_SMALL[i % 3], 6, 12, Math.cos(Math.toRadians(a)) * 28, 0, -Math.sin(Math.toRadians(a)) * 28);
		}
		Rig.box(talon, "tarsus_" + sd, cx - 1.05, 1.0, -1.05, cx + 1.05, 5.6, 1.05, Atlas.TALON_SCALE, 16, 16);
		Rig.box(talon, "pad_" + sd, cx - 1.3, 0, -1.5, cx + 1.3, 1.25, 1.2, Atlas.TALON_SMOOTH, 16, 16);
		Rig.flame(talon, "ankle_" + sd + "0", cx + 2.1 * s, 6.6, 0, s * 1.2, 2.6, 0.6);
		Rig.flame(talon, "ankle_" + sd + "1", cx, 6.8, 2.2, 0, 2.8, 1.6);
		Rig.flame(talon, "ankle_" + sd + "2", cx - 2.0 * s, 6.5, -0.6, -s * 0.9, 2.2, -0.4);
		for (int i = 0; i < 3; i++) {
			double x = cx + s * (-0.75 + i * 0.75);
			double ang = -(i - 1) * 30 * s;
			Bb.Group toe = talon.group("toe_" + sd + "_" + i, x, 0.55, -1.3).rot(0, ang, 0);
			Rig.box(toe, "toe_" + sd + i + "_a", x - 0.5, 0, -4.3, x + 0.5, 1.05, -1.1, Atlas.TOE, 16, 8);
			Bb.Group t2 = toe.group("toe_" + sd + "_" + i + "_mid", x, 0.55, -4.2).rot(-6, 0, 0);
			Rig.box(t2, "toe_" + sd + i + "_b", x - 0.42, 0.05, -6.6, x + 0.42, 0.95, -4.1, Atlas.TOE, 16, 8);
			Bb.Group cl = t2.group("claw_" + sd + "_" + i, x, 0.55, -6.5).rot(-28, 0, 0);
			Rig.box(cl, "claw_" + sd + i + "_a", x - 0.36, 0.15, -8.0, x + 0.36, 0.9, -6.5, Atlas.CLAW, 8, 8);
			Bb.Group ct = cl.group("claw_" + sd + "_" + i + "_tip", x, 0.5, -7.9).rot(-40, 0, 0);
			Rig.box(ct, "claw_" + sd + i + "_b", x - 0.24, 0.25, -9.1, x + 0.24, 0.75, -7.9, Atlas.CLAW, 8, 8);
		}
		Bb.Group hind = talon.group("toe_" + sd + "_back", cx, 0.55, 1.0);
		Rig.box(hind, "toe_" + sd + "_back_a", cx - 0.45, 0, 0.9, cx + 0.45, 1.0, 3.0, Atlas.TOE, 16, 8);
		Bb.Group hc = hind.group("claw_" + sd + "_back", cx, 0.5, 2.9).rot(40, 0, 0);
		Rig.box(hc, "claw_" + sd + "_back", cx - 0.32, 0.15, 2.9, cx + 0.32, 0.85, 4.4, Atlas.CLAW, 8, 8);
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
				{"hybride_ailes_repliees", "wing_fold", "1", "150", "8"},
				{"hybride_vol_battement_haut", "flight_flap", "0.05", "160", "35"},
				{"hybride_vol_battement_bas", "flight_flap", "0.33", "160", "35"},
				{"hybride_vol_plane", "flight_glide", "0.5", "200", "50"},
				{"hybride_vol_rapide", "flight_fast", "0.2", "160", "40"},
				{"hybride_pique", "flight_dive", "0.3", "120", "25"},
				{"hybride_blue_bird", "blue_bird_cast", "0.25", "200", "10"},
				{"hybride_tempete", "phoenix_storm_cast", "0.55", "200", "10"},
				{"hybride_transformation_a", "transform_hybrid", "0.7", "200", "10"},
				{"hybride_transformation_b", "transform_hybrid", "1.55", "200", "10"},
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
