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
 * Huppe de grandes flammes orangées (plaques croisées visibles sous tous les angles) et flammes orangées aux joues ;
 * marque bleu sombre en croix sur le poitrail (comme dans l'anime).
 * Queue : trois longues chaînes d'anneaux dorés (« chain_k_j », 9 segments articulés : le jeu dessine les anneaux et les
 * fait onduler) au milieu de quatre traînées de feu cyan en éventail.
 * Pattes fines bien séparées, cuisses de feu, tarses et serres cyan à griffes blanches, repliées en vol.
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
		// corps massif (poitrail large et bombé, dos épais) : un grand oiseau de feu, pas un paon
		Rig.box(b, "breast", -4.6, 16.8, -14.6, 4.6, 25.0, -11.6, FullAtlas.BODY, 32, 32);
		Rig.box(b, "chest", -5.4, 15.8, -12.2, 5.4, 25.8, -4.2, FullAtlas.BODY, 32, 32);
		Rig.box(b, "mid", -5.8, 16.4, -4.6, 5.8, 26.0, 3.8, FullAtlas.BACK, 32, 32);
		Rig.box(b, "rump", -4.2, 17.6, 3.4, 4.2, 24.8, 9.8, FullAtlas.BACK, 32, 32);
		Rig.box(b, "belly", -4.3, 15.0, -10.4, 4.3, 16.6, 1.6, FullAtlas.BODY, 32, 32);
		Rig.box(b, "back_ridge", -3.8, 25.8, -10.5, 3.8, 27.0, 5.5, FullAtlas.BACK, 32, 32);
		// marque bleu sombre en croix sur le poitrail (plaque posée devant le poitrail)
		Rig.featherDown(b, "chest_mark", 0, 24.4, -14.67, 7.0, 7.0, FullAtlas.CHEST_MARK, 16, 16, 0, 0, 0);
		Rig.flame(b, "chest_1", -3.6, 20.5, -14.4, -0.8, 2.6, -1.2);
		Rig.flame(b, "chest_2", 3.6, 20.5, -14.4, 0.8, 2.6, -1.2);
		// petites flammes le long de l'échine
		Bb.Group dorsal = b.group("dorsal_plumes", 0, 27.0, 0);
		for (int i = 0; i < 5; i++) {
			double z = -8 + i * 3.3;
			Rig.featherBack(dorsal, "fw_dorsal_" + i, (i % 2 == 0 ? -1.2 : 1.2), 27.05 + i * 0.02, z, 2.8, 6.4, FullAtlas.SMALL[i % 3], 8, 16,
					-24, (i % 2 == 0 ? -10 : 10), 0);
		}
		Rig.flame(dorsal, "dorsal_0", 0, 27.1, -5, 0, 4, 3);
		Rig.flame(dorsal, "dorsal_1", 0, 27.1, 2, 0, 4, 4);
	}

	static void neckAndHead(Bb.Group b) {
		Bb.Group n1 = b.group("neck_1", 0, 24, -12).rot(52, 0, 0);
		Rig.box(n1, "neck_1", -3.1, 21.1, -17.6, 3.1, 26.9, -11, FullAtlas.NECK, 16, 32);
		for (int i = 0; i < 6; i++) {
			double a = i * 60 + 30;
			double x = Math.sin(Math.toRadians(a)) * 3.2, y = 24 + Math.cos(Math.toRadians(a)) * 3.2;
			Rig.featherBack(n1, "fw_ruff_" + i, x, y, -15.5, 2.2, 5.5, FullAtlas.RUFF[i % 3], 8, 16,
					-Math.cos(Math.toRadians(a)) * 28, Math.sin(Math.toRadians(a)) * 28, 0);
		}
		Bb.Group n2 = n1.group("neck_2", 0, 24, -17).rot(8, 0, 0);
		Rig.box(n2, "neck_2", -2.7, 21.5, -22.6, 2.7, 26.5, -16.6, FullAtlas.NECK, 16, 32);
		Rig.flame(n2, "neck_a", 2.0, 25.6, -20, 1.0, 2.2, 1.6);
		Rig.flame(n2, "neck_b", -2.0, 25.6, -20, -1.0, 2.2, 1.6);
		Bb.Group n3 = n2.group("neck_3", 0, 24, -22).rot(-22, 0, 0);
		Rig.box(n3, "neck_3", -2.4, 21.8, -27.2, 2.4, 26.2, -21.6, FullAtlas.NECK, 16, 32);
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
		Rig.box(beak, "beak_base", -1.1, 22.8, -35.8, 1.1, 24.7, -32.4, FullAtlas.BEAK, 16, 16);
		Rig.box(beak, "beak_mid", -0.75, 23.0, -38.5, 0.75, 24.3, -35.6, FullAtlas.BEAK, 16, 16);
		Bb.Group tip = beak.group("beak_tip", 0, 23.8, -38.3).rot(-45, 0, 0);
		Rig.box(tip, "beak_hook", -0.5, 22.9, -40.0, 0.5, 23.9, -38.1, FullAtlas.BEAK, 16, 16);
		Bb.Group jaw = head.group("jaw", 0, 22.8, -32.4);
		Rig.box(jaw, "jaw", -0.9, 22.1, -37.2, 0.9, 22.8, -32.4, FullAtlas.BEAK, 16, 16);
		// huppe : grande flamme orangée qui monte et se rejette vers l'arrière (deux plaques croisées : visible de face
		// comme de profil), deux flammes plus petites de chaque côté ; flammes orangées aux joues
		Bb.Group crest = head.group("crest", 0, 26.8, -29.5);
		Rig.sidePlate(crest, "crest_main", 0, 26.6, -29.6, 7.5, 15.5, FullAtlas.CREST[0], 16, 32, 26, 0, 0);
		Rig.frontPlate(crest, "crest_front", 0, 26.6, -29.6, 6.0, 13.0, FullAtlas.CREST[1], 16, 32, 30, 0, 0);
		Rig.sidePlate(crest, "crest_r", 1.3, 26.4, -28.4, 5.0, 10.0, FullAtlas.CREST[2], 16, 32, 46, 0, -14);
		Rig.sidePlate(crest, "crest_l", -1.3, 26.4, -28.4, 5.0, 10.0, FullAtlas.CREST[1], 16, 32, 46, 0, 14);
		Rig.flame(crest, "crest_0", 0, 33, -27, 0, 6, 4.5);
		Rig.flame(crest, "crest_1", 1.5, 31, -26, 0.8, 4, 4);
		Rig.flame(crest, "crest_2", -1.5, 31, -26, -0.8, 4, 4);
		Bb.Group cheeks = head.group("cheek_flames", 0, 23.5, -28.5);
		for (int s = -1; s <= 1; s += 2) {
			String sd = s > 0 ? "r" : "l";
			Rig.sidePlate(cheeks, "cheek_" + sd + "0", s * 3.05, 22.8, -28.6, 4.2, 8.0, FullAtlas.CHEEK, 16, 32, 72, 0, -s * 18);
			Rig.sidePlate(cheeks, "cheek_" + sd + "1", s * 2.9, 24.8, -27.8, 3.6, 6.5, FullAtlas.CREST[2], 16, 32, 58, 0, -s * 26);
		}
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
			Rig.featherBack(secA, "fs_" + sd + "_arm" + i, s * (7.6 + i * 3.5), 25.1 + i * 0.02, -5.6, 7.8, 27 + i * 1.6,
					FullAtlas.WING_MID[(i + 1) % 4], 16, 64, 2, s * (2 + i * 2), 0);
		}

		Bb.Group fore = arm.group("wing_" + sd + "_fore", s * 19.2, 25, -6);
		Rig.box(fore, "bone_" + sd + "_fore", s * 19, 24.3, -7.2, s * 33.4, 25.8, -4.8, FullAtlas.WING_EDGE, 32, 16);
		Bb.Group covF = fore.group("cov_" + sd + "_fore", s * 26, 25.4, -6);
		Rig.featherBack(covF, "fm_" + sd + "_fore", s * 26.2, 25.55, -6.4, 15.0, 17.0, FullAtlas.WING_BASE[1], 64, 64, 0, s * 5, 0);
		Bb.Group secF = fore.group("sec_" + sd + "_fore", s * 26, 25.0, -6);
		for (int i = 0; i < 4; i++) {
			Rig.featherBack(secF, "fs_" + sd + "_fore" + i, s * (21.2 + i * 3.6), 25.0 + i * 0.02, -5.8, 7.8, 32 - i * 0.8,
					FullAtlas.WING_MID[i % 4], 16, 64, 2, s * (6 + i * 3), 0);
		}

		Bb.Group hand = fore.group("wing_" + sd + "_hand", s * 33.2, 25, -6);
		Rig.box(hand, "bone_" + sd + "_hand", s * 33, 24.5, -6.8, s * 42.2, 25.5, -5.2, FullAtlas.WING_EDGE, 32, 16);
		Bb.Group alula = hand.group("cov_" + sd + "_hand", s * 37, 25.4, -6);
		Rig.featherBack(alula, "fm_" + sd + "_hand", s * 37.6, 25.6, -6.6, 9.5, 9.5, FullAtlas.WING_BASE[0], 64, 64, 0, s * 14, 0);
		for (int i = 0; i < 7; i++) {
			double bx = s * (34.2 + i * 1.3);
			Bb.Group p = hand.group("prim_" + sd + "_" + i, bx, 24.9, -6).rot(2, s * (8 + i * 10), 0);
			Rig.featherBack(p, "fp_" + sd + "_" + i, bx, 24.9 + i * 0.02, -6, 8.2, 28 + i * 1.6, FullAtlas.WING_TIP[i % 4], 16, 64, 0, 0, 0);
		}
	}

	/** Nombre de segments et longueur d'un segment des chaînes d'anneaux dorés de la queue. */
	static final int CHAIN_SEGS = 9;
	static final double CHAIN_LEN = 5.6;

	/**
	 * Queue : trois longues chaînes d'anneaux dorés (chain_k_0..8, chaque segment porte un localisateur d'anneaux « fr_ »)
	 * au milieu de quatre traînées de feu cyan en éventail (trail_i_0, pointe en flamme).
	 */
	static void tail(Bb.Group b) {
		Bb.Group tail = b.group("tail", 0, 21, 8.5).rot(-6, 0, 0);
		Rig.box(tail, "tail_base", -2.8, 19.2, 8.0, 2.8, 23.0, 13.2, FullAtlas.BACK, 32, 32);
		Bb.Group t1 = tail.group("tail_1", 0, 21, 12.6);
		double[] tx = {-3.0, -1.4, 1.4, 3.0}, tyaw = {-20, -8, 8, 20};
		for (int i = 0; i < 4; i++) {
			double len = 22 - Math.abs(tyaw[i]) * 0.12;
			Bb.Group s0 = t1.group("trail_" + i + "_0", tx[i], 21, 12.6).rot(5, tyaw[i], 0);
			Rig.featherBack(s0, "ft_trail_" + i, tx[i], 20.9 + i * 0.03, 12.4, 7.2, len, FullAtlas.TAIL[i], 16, 64, 0, 0, 0);
		}
		for (int k = 0; k < 3; k++) {
			double x = (k - 1) * 1.25;
			Bb.Group prev = t1;
			double z = 12.8;
			for (int j = 0; j < CHAIN_SEGS; j++) {
				Bb.Group sg = prev.group("chain_" + k + "_" + j, x, 21.2, z);
				if (j == 0) sg.rot(9, (k - 1) * 7, 0);
				double d = 2.9 - 0.9 * j / (CHAIN_SEGS - 1.0);
				Rig.rings(sg, "chain_" + k + "_" + j, x, 21.2, z, CHAIN_LEN, d);
				prev = sg;
				z += CHAIN_LEN;
			}
		}
		// segments « historiques » du squelette (animations de vol) : sans géométrie
		Bb.Group t2 = t1.group("tail_2", 0, 21, 27);
		t2.group("tail_3", 0, 21, 41);
	}

	/** Patte fine, bien séparée de l'autre : cuisse de feu, tarse et serres dorés (3 doigts articulés + ergot). */
	static void leg(Bb.Group root, int s) {
		String sd = s > 0 ? "r" : "l";
		double cx = 3.0 * s;
		Bb.Group leg = root.group("leg_" + sd, cx, 16.5, 0.5);
		Rig.box(leg, "leg_fire_" + sd, cx - 2.0, 10.4, -1.8, cx + 2.0, 17.2, 2.8, FullAtlas.THIGH, 16, 16);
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
