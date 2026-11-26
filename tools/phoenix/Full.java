import java.util.*;

/**
 * Phénix complet (Marco) : un oiseau mythique fait de feu bleu, pas un oiseau ordinaire recoloré. Texture propre :
 * FullAtlas (textures/entity/phoenix/phoenix_full_atlas.png).
 *
 * Silhouette : corps fin et horizontal (tête vers -Z), long cou en S (4 segments), tête relevée, petite et élégante (grands
 * yeux cerclés, bec fin crème, mâchoire mobile, huppe de flammes dorées qui remonte vers l'arrière), petites flammes
 * autour du cou, cœur de flammes dorées au poitrail. Ailes GIGANTESQUES (envergure ~140 px, ~7 blocs en jeu) en trois
 * zones : base dense (masses de feu à éclats d'or), couches centrales étirées dans le sens de l'aile (cyan et or
 * entrelacés), extrémités en langues de feu divisées en plusieurs pointes (7 « primaires » articulées en éventail).
 * Queue : 5 traînées de feu de 3 segments articulés (ondulent chacune de leur côté, s'étirent avec la vitesse : jeu).
 * Pattes fines bien séparées, cuisses de feu, tarses et serres dorés (3 doigts + ergot), repliées en vol.
 *
 * Les noms des os sont ceux de l'ancien modèle (animations, jeu) ; les pieds touchent y = 0 ; échelle en jeu 0,85.
 */
public final class Full implements Pal {
	private Full() {}

	public static Bb.Model build() {
		Bb.Model m = new Bb.Model("tori_tori_phoenix_full", FullAtlas.W, FullAtlas.H);
		m.textures.add(new Bb.Tex("phoenix_full_atlas.png", FullAtlas.get()));
		Bb.Group root = m.root.group("phoenix", 0, 18, 0);
		Bb.Group body = root.group("body", 0, 21, 0);
		torso(body);
		neckAndHead(body);
		wing(body, 1);
		wing(body, -1);
		tail(body);
		leg(root, 1);
		leg(root, -1);
		Anims.full(m);
		return m;
	}

	static void torso(Bb.Group b) {
		Rig.box(b, "breast", -3.6, 17.4, -14.4, 3.6, 24.4, -11.8, FullAtlas.BODY, 32, 32);
		Rig.box(b, "chest", -4.3, 16.6, -12.2, 4.3, 25.3, -4.2, FullAtlas.BODY, 32, 32);
		Rig.box(b, "mid", -4.7, 17.1, -4.6, 4.7, 25.4, 3.8, FullAtlas.BACK, 32, 32);
		Rig.box(b, "rump", -3.4, 18.1, 3.4, 3.4, 24.3, 9.6, FullAtlas.BACK, 32, 32);
		Rig.box(b, "belly", -3.3, 15.8, -10.4, 3.3, 17.2, 1.6, FullAtlas.BODY, 32, 32);
		Rig.box(b, "back_ridge", -3.0, 25.2, -10.5, 3.0, 26.3, 5.5, FullAtlas.BACK, 32, 32);
		// cœur de flammes dorées au poitrail (plaque devant le poitrail, sans flamme procédurale : « gold » = flamme dorée)
		Rig.featherDown(b, "chest_gold", 0, 24.6, -14.46, 4.6, 8.4, FullAtlas.CHEST_GOLD, 16, 32, 0, 0, 0);
		Rig.flame(b, "gold_chest_0", 0, 22.5, -14.6, 0, 3.0, -1.6);
		Rig.flame(b, "gold_chest_1", -1.6, 20.5, -14.2, -0.8, 2.6, -1.2);
		Rig.flame(b, "gold_chest_2", 1.6, 20.5, -14.2, 0.8, 2.6, -1.2);
		// petites flammes le long de l'échine
		Bb.Group dorsal = b.group("dorsal_plumes", 0, 26.3, 0);
		for (int i = 0; i < 5; i++) {
			double z = -8 + i * 3.3;
			Rig.featherBack(dorsal, "fw_dorsal_" + i, (i % 2 == 0 ? -1.0 : 1.0), 26.35 + i * 0.02, z, 2.6, 6.0, FullAtlas.SMALL[i % 3], 8, 16,
					-24, (i % 2 == 0 ? -10 : 10), 0);
		}
		Rig.flame(dorsal, "dorsal_0", 0, 26.4, -5, 0, 4, 3);
		Rig.flame(dorsal, "dorsal_1", 0, 26.4, 2, 0, 4, 4);
	}

	static void neckAndHead(Bb.Group b) {
		Bb.Group n1 = b.group("neck_1", 0, 24, -12).rot(52, 0, 0);
		Rig.box(n1, "neck_1", -2.5, 21.6, -17.6, 2.5, 26.4, -11, FullAtlas.NECK, 16, 32);
		for (int i = 0; i < 6; i++) {
			double a = i * 60 + 30;
			double x = Math.sin(Math.toRadians(a)) * 2.6, y = 24 + Math.cos(Math.toRadians(a)) * 2.6;
			Rig.featherBack(n1, "fw_ruff_" + i, x, y, -15.5, 2.2, 5.5, FullAtlas.RUFF[i % 3], 8, 16,
					-Math.cos(Math.toRadians(a)) * 28, Math.sin(Math.toRadians(a)) * 28, 0);
		}
		Bb.Group n2 = n1.group("neck_2", 0, 24, -17).rot(8, 0, 0);
		Rig.box(n2, "neck_2", -2.2, 21.9, -22.6, 2.2, 26.1, -16.6, FullAtlas.NECK, 16, 32);
		Rig.flame(n2, "neck_a", 2.0, 25.6, -20, 1.0, 2.2, 1.6);
		Rig.flame(n2, "neck_b", -2.0, 25.6, -20, -1.0, 2.2, 1.6);
		Bb.Group n3 = n2.group("neck_3", 0, 24, -22).rot(-22, 0, 0);
		Rig.box(n3, "neck_3", -2.0, 22.1, -27.2, 2.0, 25.9, -21.6, FullAtlas.NECK, 16, 32);
		Rig.flame(n3, "neck_c", 0, 25.8, -24.5, 0, 2.4, 1.8);

		Bb.Group head = n3.group("head", 0, 24, -26.6).rot(-38, 0, 0);
		Bb.Cube skull = new Bb.Cube("skull", new double[] {-2.8, 21.7, -32.6}, new double[] {2.8, 26.7, -26.2});
		Rig.skin(skull, FullAtlas.HEAD_TOP, 16, 16);
		int[] hs = FullAtlas.HEAD_SIDE;
		skull.face(3, hs[0], hs[1], hs[0] + 16, hs[1] + 16, 0);          // ouest : l'avant de la texture vers le bec
		skull.face(1, hs[0] + 16, hs[1], hs[0], hs[1] + 16, 0);          // est : texture retournée
		skull.face(0, FullAtlas.HEAD_FRONT[0], FullAtlas.HEAD_FRONT[1], FullAtlas.HEAD_FRONT[0] + 16, FullAtlas.HEAD_FRONT[1] + 16, 0);
		head.add(skull);
		Rig.box(head, "brow", -2.5, 26.4, -32.9, 2.5, 27.5, -27.4, FullAtlas.HEAD_TOP, 16, 16);
		Rig.box(head, "cheeks", -3.0, 21.3, -30.6, 3.0, 24.0, -26.4, FullAtlas.NECK, 16, 32);
		// grands yeux cerclés (plaques posées sur les tempes, émissives)
		Bb.Cube er = new Bb.Cube("eye_r", new double[] {2.82, 23.5, -31.6}, new double[] {2.92, 26.2, -28.9});
		er.face(1, FullAtlas.EYE[0] + 8, FullAtlas.EYE[1], FullAtlas.EYE[0], FullAtlas.EYE[1] + 8, 0);
		head.add(er);
		Bb.Cube el = new Bb.Cube("eye_l", new double[] {-2.92, 23.5, -31.6}, new double[] {-2.82, 26.2, -28.9});
		el.face(3, FullAtlas.EYE[0], FullAtlas.EYE[1], FullAtlas.EYE[0] + 8, FullAtlas.EYE[1] + 8, 0);
		head.add(el);
		// bec fin, droit, légèrement crochu (crème) ; mâchoire mobile
		Bb.Group beak = head.group("beak", 0, 24, -32.6);
		Rig.box(beak, "beak_base", -1.35, 22.6, -36.2, 1.35, 24.9, -32.4, FullAtlas.BEAK, 16, 16);
		Rig.box(beak, "beak_mid", -0.95, 22.8, -39.2, 0.95, 24.4, -35.9, FullAtlas.BEAK, 16, 16);
		Bb.Group tip = beak.group("beak_tip", 0, 23.8, -39).rot(-45, 0, 0);
		Rig.box(tip, "beak_hook", -0.6, 22.7, -41.0, 0.6, 23.9, -38.8, FullAtlas.BEAK, 16, 16);
		Bb.Group jaw = head.group("jaw", 0, 22.6, -32.4);
		Rig.box(jaw, "jaw", -1.1, 21.7, -37.8, 1.1, 22.6, -32.4, FullAtlas.BEAK, 16, 16);
		// huppe de flammes dorées qui remonte vers l'arrière
		Bb.Group crest = head.group("crest", 0, 27, -29);
		double[][] cp = {{0, -58, 0, 13}, {-1.2, -48, -16, 11}, {1.2, -48, 16, 11}, {-2.0, -36, -28, 8.5}, {2.0, -36, 28, 8.5}};
		for (int i = 0; i < cp.length; i++) {
			Rig.featherBack(crest, "fg_crest_" + i, cp[i][0], 27.3 + i * 0.02, -30.5 + Math.abs(cp[i][0]) * 0.6, 2.8, cp[i][3],
					FullAtlas.CREST[i % 3], 16, 32, cp[i][1], cp[i][2], 0);
		}
		Rig.flame(crest, "crest_0", 0, 27.4, -30, 0, 7, 5);
	}

	/**
	 * Aile (s = 1 droite, -1 gauche) : os (bras 5,5 -> 19, avant-bras -> 33, main -> 42), zone 1 = masses de feu sur le
	 * bras et l'avant-bras, zone 2 = couches de flammes étirées vers l'arrière (rangées « sec »), zone 3 = 7 extrémités en
	 * langues de feu divisées, en éventail (os « prim »).
	 */
	static void wing(Bb.Group body, int s) {
		String sd = s > 0 ? "r" : "l";
		Bb.Group wing = body.group("wing_" + sd, s * 4.5, 25, -6);
		Rig.box(wing, "scapular_" + sd, s * 3.6, 23.2, -9.6, s * 7.4, 26.6, -2.2, FullAtlas.BACK, 32, 32);
		Rig.flame(wing, "shoulder_" + sd, s * 5.6, 26.6, -5, s * 0.8, 3.0, 2.5);

		Bb.Group arm = wing.group("wing_" + sd + "_arm", s * 5, 25, -6);
		Rig.box(arm, "bone_" + sd + "_arm", s * 5.5, 24.1, -7.6, s * 19.4, 26.0, -4.6, FullAtlas.WING_EDGE, 32, 16);
		Bb.Group covA = arm.group("cov_" + sd + "_arm", s * 12, 25.4, -6);
		Rig.featherBack(covA, "fm_" + sd + "_arm", s * 12.4, 25.55, -6.6, 15.5, 17.5, FullAtlas.WING_BASE[0], 64, 64, 0, s * 2, 0);
		Bb.Group secA = arm.group("sec_" + sd + "_arm", s * 12, 25.1, -6);
		for (int i = 0; i < 4; i++) {
			Rig.featherBack(secA, "fs_" + sd + "_arm" + i, s * (7.6 + i * 3.5), 25.1 + i * 0.02, -5.6, 6.8, 27 + i * 1.6,
					FullAtlas.WING_MID[(i + 1) % 4], 16, 64, 2, s * (2 + i * 2), 0);
		}

		Bb.Group fore = arm.group("wing_" + sd + "_fore", s * 19.2, 25, -6);
		Rig.box(fore, "bone_" + sd + "_fore", s * 19, 24.3, -7.2, s * 33.4, 25.8, -4.8, FullAtlas.WING_EDGE, 32, 16);
		Bb.Group covF = fore.group("cov_" + sd + "_fore", s * 26, 25.4, -6);
		Rig.featherBack(covF, "fm_" + sd + "_fore", s * 26.2, 25.55, -6.4, 15.0, 17.0, FullAtlas.WING_BASE[1], 64, 64, 0, s * 5, 0);
		Bb.Group secF = fore.group("sec_" + sd + "_fore", s * 26, 25.0, -6);
		for (int i = 0; i < 4; i++) {
			Rig.featherBack(secF, "fs_" + sd + "_fore" + i, s * (21.2 + i * 3.6), 25.0 + i * 0.02, -5.8, 6.8, 32 - i * 0.8,
					FullAtlas.WING_MID[i % 4], 16, 64, 2, s * (6 + i * 3), 0);
		}

		Bb.Group hand = fore.group("wing_" + sd + "_hand", s * 33.2, 25, -6);
		Rig.box(hand, "bone_" + sd + "_hand", s * 33, 24.5, -6.8, s * 42.2, 25.5, -5.2, FullAtlas.WING_EDGE, 32, 16);
		Bb.Group alula = hand.group("cov_" + sd + "_hand", s * 37, 25.4, -6);
		Rig.featherBack(alula, "fm_" + sd + "_hand", s * 37.6, 25.6, -6.6, 9.5, 9.5, FullAtlas.WING_BASE[0], 64, 64, 0, s * 14, 0);
		for (int i = 0; i < 7; i++) {
			double bx = s * (34.2 + i * 1.3);
			Bb.Group p = hand.group("prim_" + sd + "_" + i, bx, 24.9, -6).rot(2, s * (8 + i * 10), 0);
			Rig.featherBack(p, "fp_" + sd + "_" + i, bx, 24.9 + i * 0.02, -6, 7.2, 27 + i * 1.4, FullAtlas.WING_TIP[i % 4], 16, 64, 0, 0, 0);
		}
	}

	/** Queue : 5 traînées de feu de 3 segments articulés (trail_i_0..2), éventail ; traînées 1 et 3 à cœur doré. */
	static void tail(Bb.Group b) {
		Bb.Group tail = b.group("tail", 0, 21, 8.5).rot(-6, 0, 0);
		Rig.box(tail, "tail_base", -2.8, 19.2, 8.0, 2.8, 23.0, 13.2, FullAtlas.BACK, 32, 32);
		Bb.Group t1 = tail.group("tail_1", 0, 21, 12.6);
		for (int i = 0; i < 5; i++) {
			int c = i - 2;
			boolean gold = i % 2 == 1;
			double x = c * 1.1, y = 21.0 + i * 0.03, w0 = 5.6 - Math.abs(c) * 0.4;
			double l0 = 15 + (2 - Math.abs(c)) * 1.5, l1 = 14 + (2 - Math.abs(c)) * 1.5, l2 = 15 + (2 - Math.abs(c)) * 2.0;
			int[][] tex = gold ? FullAtlas.TAIL_GOLD : FullAtlas.TAIL;
			Bb.Group s0 = t1.group("trail_" + i + "_0", x, 21, 12.6).rot(4 + Math.abs(c) * 3, c * 13, 0);
			Rig.featherBack(s0, "tail_seg_" + i + "_0", x, y, 12.6, w0, l0, tex[0], 16, 64, 0, 0, 0);
			Bb.Group s1 = s0.group("trail_" + i + "_1", x, 21, 12.6 + l0).rot(3, 0, 0);
			Rig.featherBack(s1, "tail_seg_" + i + "_1", x, y + 0.01, 12.6 + l0 - 0.2, w0 * 0.82, l1 + 0.2, tex[1], 16, 64, 0, 0, 0);
			Bb.Group s2 = s1.group("trail_" + i + "_2", x, 21, 12.6 + l0 + l1).rot(3, 0, 0);
			Rig.featherBack(s2, (gold ? "fg_trail_" : "ft_trail_") + i, x, y + 0.02, 12.6 + l0 + l1 - 0.2, w0 * 0.72, l2 + 0.2, tex[2], 16, 64,
					0, 0, 0);
		}
		// segments « historiques » du squelette (animations de vol) : sans géométrie
		Bb.Group t2 = t1.group("tail_2", 0, 21, 27);
		t2.group("tail_3", 0, 21, 41);
	}

	/** Patte fine, bien séparée de l'autre : cuisse de feu, tarse et serres dorés (3 doigts articulés + ergot). */
	static void leg(Bb.Group root, int s) {
		String sd = s > 0 ? "r" : "l";
		double cx = 2.5 * s;
		Bb.Group leg = root.group("leg_" + sd, cx, 16.5, 0.5);
		Rig.box(leg, "leg_fire_" + sd, cx - 1.6, 10.6, -1.5, cx + 1.6, 17.0, 2.5, FullAtlas.THIGH, 16, 16);
		Rig.featherDown(leg, "fw_thigh_" + sd, cx + s * 0.4, 13.2, 2.55, 2.6, 4.8, FullAtlas.SMALL[1], 8, 16, 30, 0, s * 10);
		Bb.Group shin = leg.group("shin_" + sd, cx, 10.8, 0.5).rot(10, 0, 0);
		Rig.box(shin, "tarsus_" + sd, cx - 0.9, 3.0, -0.3, cx + 0.9, 11.0, 1.5, FullAtlas.TALON_SCALE, 16, 16);
		Rig.box(shin, "cuff_" + sd, cx - 1.5, 8.8, -1.0, cx + 1.5, 11.0, 2.3, FullAtlas.CUFF, 32, 8);
		Rig.flame(shin, "ankle_" + sd + "0", cx + s * 1.5, 9.8, 0.6, s * 1.0, 2.2, 1.0);
		Rig.flame(shin, "ankle_" + sd + "1", cx, 10.0, 2.4, 0, 2.3, 1.6);
		Bb.Group foot = shin.group("foot_" + sd, cx, 3.0, 0.6).rot(-10, 0, 0);
		Rig.box(foot, "pad_" + sd, cx - 1.4, 0, -1.0, cx + 1.4, 1.6, 2.0, FullAtlas.TALON_SMOOTH, 16, 16);
		for (int i = 0; i < 3; i++) {
			double x = cx + s * (-0.95 + i * 0.95);
			double ang = -(i - 1) * 24 * s;
			Bb.Group toe = foot.group("toe_" + sd + "_" + i, x, 0.7, -0.9).rot(0, ang, 0);
			Rig.box(toe, "toe_" + sd + i + "_a", x - 0.6, 0, -4.8, x + 0.6, 1.3, -0.8, FullAtlas.TOE, 16, 8);
			Bb.Group t2 = toe.group("toe_" + sd + "_" + i + "_tip", x, 0.65, -4.7).rot(-10, 0, 0);
			Rig.box(t2, "toe_" + sd + i + "_b", x - 0.5, 0.1, -7.0, x + 0.5, 1.15, -4.6, FullAtlas.TOE, 16, 8);
			Bb.Group cl = t2.group("claw_" + sd + "_" + i, x, 0.6, -6.9).rot(-50, 0, 0);
			Rig.box(cl, "claw_" + sd + i, x - 0.38, 0.25, -9.0, x + 0.38, 1.0, -6.9, FullAtlas.CLAW, 8, 8);
		}
		Bb.Group hind = foot.group("toe_" + sd + "_back", cx, 0.6, 1.8);
		Rig.box(hind, "toe_" + sd + "_back_a", cx - 0.55, 0, 1.6, cx + 0.55, 1.2, 4.0, FullAtlas.TOE, 16, 8);
		Bb.Group hc = hind.group("claw_" + sd + "_back", cx, 0.55, 3.9).rot(50, 0, 0);
		Rig.box(hc, "claw_" + sd + "_back", cx - 0.38, 0.2, 3.9, cx + 0.38, 1.0, 5.7, FullAtlas.CLAW, 8, 8);
	}

	// ------------------------------------------------------------------ aperçus

	static void run() throws Exception {
		Bb.Model m = build();
		MakePhoenix.writeModel(m, true);
		Object[][] shots = {
				{"phenix_repos", "idle", 0.5, 210.0, 14.0, 0.0},
				{"phenix_repos_profil", "idle", 0.5, 270.0, 6.0, 0.0},
				{"phenix_ailes_deployees", "wing_spread", 1.0, 200.0, 18.0, 0.0},
				{"phenix_ailes_deployees_face", "wing_spread", 1.0, 180.0, 8.0, 0.0},
				{"phenix_ailes_deployees_dos", "wing_spread", 1.0, 0.0, 20.0, 0.0},
				{"phenix_vol_plane_dessus", "flight_glide", 0.5, 180.0, 62.0, 0.0},
				{"phenix_vol_plane_face", "flight_glide", 0.5, 160.0, 12.0, 0.0},
				{"phenix_vol_battement_haut", "flight_flap", 0.08, 135.0, 14.0, 0.0},
				{"phenix_vol_battement_bas", "flight_flap", 0.36, 135.0, 14.0, 0.0},
				{"phenix_vol_rapide", "flight_fast", 0.2, 150.0, 40.0, 0.0},
				{"phenix_pique", "flight_dive", 0.3, 120.0, 30.0, -50.0},
				{"phenix_freinage", "flight_brake", 0.5, 120.0, 10.0, 0.0},
				{"phenix_virage", "flight_turn_left", 0.5, 180.0, 20.0, 0.0},
				{"phenix_blue_bird", "blue_bird_cast", 0.25, 200.0, 20.0, 0.0},
				{"phenix_hoo_in", "hoo_in_air", 0.3, 100.0, 10.0, 0.0},
				{"phenix_tempete", "phoenix_storm_cast", 0.62, 200.0, 18.0, 0.0},
				{"phenix_regeneration", "regeneration_loop", 0.3, 210.0, 14.0, 0.0},
				{"phenix_transformation_a", "transform_full", 1.5, 210.0, 14.0, 0.0},
				{"phenix_transformation_b", "transform_full", 2.3, 210.0, 14.0, 0.0},
				{"phenix_transformation_c", "transform_full", 2.6, 210.0, 14.0, 0.0},
		};
		for (Object[] sh : shots) {
			String anim = (String) sh[1];
			Render.Pose p = new Render.Pose();
			boolean flight = anim.startsWith("flight") || anim.equals("hoo_in_air");
			if (flight && !anim.equals("flight_idle")) p.anim(m, "flight_glide", 0, 0);   // (base)
			p.anim(m, anim, (Double) sh[2], 1);
			List<Render.Quad> q = Render.quads(m, p);
			if ((Double) sh[5] != 0) q = Hybrid.tilt(q, (Double) sh[5]);
			Render.View v = MakePhoenix.view((Double) sh[3], (Double) sh[4], 2.4, 0, flight ? 24 : 20, 6, 0xFF26303E);
			MakePhoenix.png(Render.down(Render.render(q, 1600, 1200, MakePhoenix.scaled(v, 4)), 2), MakePhoenix.TOOLS.resolve("previews/" + sh[0] + ".png"));
		}
	}
}
