import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Animations Blockbench des quatre techniques de Rob Lucci (Neko Neko no Mi, modèle Léopard), d'après le wiki officiel
 * (Hyōkei Rokushiki) :
 *  - W Tobu Shigan « Bachi » : pichenette qui projette une balle d'air comprimé (hybride « bachi » ; léopard : « swipe ») ;
 *  - X Rankyaku « Gaichō » : grand Rankyaku en forme d'oiseau, lancé par les griffes (hybride et léopard « gaicho ») ;
 *  - C Shigan « Madara » : rafale de Shigan des deux mains, doigts griffus (hybride) ; le léopard bondit et lacère (« madara ») ;
 *  - V Sai Dai Rin : Rokuōgan : la queue enserre la cible, les deux poings (hybride) ou les deux pattes avant (léopard, cabré)
 *    se posent sur elle, l'onde de choc part.
 *
 * Les durées et les instants de frappe sont les mêmes que dans le jeu (minepiece.noah.ability.neko.NekoMoves).
 * Bras de l'hybride placés par cinématique inverse (le point des poings ou du bout des doigts atteint sa cible). Le Rokuōgan
 * de l'hybride et celui du léopard sont des cinématiques animées dans Blender (tools/blender/make_neko_rokuogan.py,
 * make_neko_rokuogan_leopard.py) et relues ici.
 */
public class NekoAttackAnims extends LeopardAnims {
	/** Durées (s) : les mêmes que NekoMoves. */
	static final double BACHI = 0.5, GAICHO = 0.9, MADARA = 1.3, ROKU = 4.0;
	/** Instants de frappe (s). */
	static final double BACHI_FIRE = 0.2, GAICHO_FIRE = 0.45, ROKU_BLAST = 2.5;
	/** Coups de la rafale Madara de l'hybride : un toutes les 0,1 s, droite puis gauche. */
	static final double[] JABS = {0.25, 0.35, 0.45, 0.55, 0.65, 0.75, 0.85, 0.95, 1.05, 1.15};

	// ================================================================== hybride

	/** Index des os de l'hybride (pas de pattes au sol : LEGS vide). */
	static void restHybrid(Bb.Model hm) {
		GPARENT.clear();
		GROUPS.clear();
		index(hm.root);
		LEGS.clear();
	}

	public static void hybrid(Bb.Model hm) {
		restHybrid(hm);
		System.out.println("techniques de l'hybride :");
		worstReach = 0;
		hm.anims.add(reachReport(bachiH()));
		hm.anims.add(reachReport(gaichoH()));
		hm.anims.add(reachReport(madaraH()));
		hm.anims.add(blender(ROKU_TXT, "make_neko_rokuogan.py"));
	}

	public static void leopard(Bb.Model m) {
		System.out.println("techniques du léopard :");
		m.anims.add(gaichoL());
		m.anims.add(madaraL());
		m.anims.add(blender(ROKU_TXT_L, "make_neko_rokuogan_leopard.py"));
	}

	// ---------------------------------------------------------------- cinématique inverse du bras

	/** Dernière solution de chaque bras (droit, gauche) : bras rx, ry, rz, avant-bras rx (départ de la suivante). */
	static final double[][] ARM = new double[2][4];

	static double worstReach;

	static void resetArms() {
		for (double[] a : ARM) java.util.Arrays.fill(a, 0);
	}

	/** Écart des mains à leur cible sur toute l'animation (affiché après chaque technique de l'hybride). */
	static Bb.Anim reachReport(Bb.Anim a) {
		System.out.printf(Locale.ROOT, "    mains : écart max %.2f px à la cible%n", worstReach);
		worstReach = 0;
		return a;
	}

	/** Point (coordonnées de repos) d'un os de la main : pivot de la phalange du milieu (devant du poing). */
	static double[] fistPoint(int s) {
		return GROUPS.get(sd(s, "finger2_tip")).origin.clone();
	}

	/** Bout des doigts tendus (griffe du majeur). */
	static double[] clawPoint(int s) {
		double[] o = GROUPS.get(sd(s, "finger2_tip")).origin;
		return new double[] {o[0], o[1] - 3.5, o[2]};
	}

	static double[] armTip(Render.Pose p, int s, double[] base, double[] x, String bone, double[] local) {
		double[] ua = p.get(sd(s, "upper_arm"));
		ua[0] = base[0] + x[0];
		ua[1] = base[1] + x[1];
		ua[2] = base[2] + x[2];
		p.get(sd(s, "forearm"))[0] = base[3] + x[3];
		return Render.apply(worldMat(p, bone), local[0], local[1], local[2]);
	}

	/**
	 * Amène le point local (repos) de l'os « bone » du bras s en « target » (pixels du modèle) : bras (rx, ry, rz) et coude
	 * (rx), moindres carrés amortis avec une préférence pour les petites rotations (bras naturel), départ de la solution
	 * précédente ; le coude ne plie que vers l'avant.
	 */
	static void reach(Render.Pose p, int s, String bone, double[] local, double[] target) {
		double[] ua = p.get(sd(s, "upper_arm"));
		double[] base = {ua[0], ua[1], ua[2], p.get(sd(s, "forearm"))[0]};
		double[] prev = ARM[s > 0 ? 0 : 1];
		// plusieurs départs (la solution précédente, bras pendant, devant, levé, écarté) : on garde celle qui atteint la
		// cible au plus près de la pose précédente (pas de saut d'une image à l'autre)
		double[][] seeds = {prev.clone(), {0, 0, 0, 30}, {70, 0, 0, 40}, {150, 0, 0, 40}, {40, 0, s * 70, 40}, {100, -s * 30, 0, 60}};
		double[] best = null;
		double bestScore = 1e18;
		for (double[] seed : seeds) {
			double[] x = descend(p, s, base, seed, bone, local, target);
			double[] e = sub(armTip(p, s, base, x, bone, local), target);
			double err = Math.sqrt(e[0] * e[0] + e[1] * e[1] + e[2] * e[2]);
			double jump = 0;
			for (int k = 0; k < 4; k++) jump += Math.abs(x[k] - prev[k]);
			double score = err * 100 + jump * 0.02;
			if (score < bestScore) {
				bestScore = score;
				best = x;
			}
		}
		double[] e = sub(armTip(p, s, base, best, bone, local), target);
		if (System.getenv("NEKO_DEBUG") != null && Math.sqrt(e[0] * e[0] + e[1] * e[1] + e[2] * e[2]) > 2)
			System.out.printf(Locale.ROOT, "      %s cible %.1f %.1f %.1f écart %.1f%n", sd(s, "bras"), target[0], target[1], target[2], Math.sqrt(e[0] * e[0] + e[1] * e[1] + e[2] * e[2]));
		worstReach = Math.max(worstReach, Math.sqrt(e[0] * e[0] + e[1] * e[1] + e[2] * e[2]));
		ARM[s > 0 ? 0 : 1] = best;
	}

	static double[] descend(Render.Pose p, int s, double[] base, double[] x0, String bone, double[] local, double[] target) {
		double[] x = x0.clone();
		int n = 4;
		for (int it = 0; it < 120; it++) {
			double[] e = sub(armTip(p, s, base, x, bone, local), target);
			if (Math.sqrt(e[0] * e[0] + e[1] * e[1] + e[2] * e[2]) < 0.01) break;
			double[][] J = new double[3][n];
			for (int j = 0; j < n; j++) {
				double[] xh = x.clone();
				xh[j] += 0.05;
				double[] eh = sub(armTip(p, s, base, xh, bone, local), target);
				for (int i = 0; i < 3; i++) J[i][j] = (eh[i] - e[i]) / 0.05;
			}
			// (JᵀJ + λ I) dx = -Jᵀ e - μ x : la cible d'abord, puis le bras le moins tourné possible
			double[][] A = new double[n][n];
			double[] g = new double[n];
			double mu = 2e-4;
			for (int a = 0; a < n; a++) {
				for (int b = 0; b < n; b++) {
					for (int i = 0; i < 3; i++) A[a][b] += J[i][a] * J[i][b];
				}
				A[a][a] += 6e-3 + mu;
				for (int i = 0; i < 3; i++) g[a] -= J[i][a] * e[i];
				g[a] -= mu * (a == 3 ? x[a] - 30 : x[a]);
			}
			double[] dx = solve(A, g);
			double mx = 0;
			for (double d : dx) mx = Math.max(mx, Math.abs(d));
			if (mx > 12) for (int k = 0; k < n; k++) dx[k] *= 12 / mx;
			for (int k = 0; k < n; k++) x[k] += dx[k];
			// coude : flexion vers l'avant seulement (repos 14° + pose + solution entre 0 et 150°)
			x[3] = Math.max(-14 - base[3], Math.min(136 - base[3], x[3]));
		}
		return x;
	}

	/** Résout A x = b (Gauss avec pivot partiel). */
	static double[] solve(double[][] A, double[] b) {
		int n = b.length;
		double[][] m = new double[n][n + 1];
		for (int i = 0; i < n; i++) {
			System.arraycopy(A[i], 0, m[i], 0, n);
			m[i][n] = b[i];
		}
		for (int c = 0; c < n; c++) {
			int piv = c;
			for (int r = c + 1; r < n; r++) if (Math.abs(m[r][c]) > Math.abs(m[piv][c])) piv = r;
			double[] tmp = m[c];
			m[c] = m[piv];
			m[piv] = tmp;
			for (int r = 0; r < n; r++) {
				if (r == c || Math.abs(m[c][c]) < 1e-12) continue;
				double f = m[r][c] / m[c][c];
				for (int k = c; k <= n; k++) m[r][k] -= f * m[c][k];
			}
		}
		double[] x = new double[n];
		for (int i = 0; i < n; i++) x[i] = m[i][n] / m[i][i];
		return x;
	}

	static double[] lerp3(double[] a, double[] b, double k) {
		return new double[] {a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k};
	}

	/** Point de la main au repos (pour partir de la pose de repos et y revenir sans saut). */
	static double[] restOf(int s, double[] local, String bone) {
		return Render.apply(worldMat(new Render.Pose(), bone), local[0], local[1], local[2]);
	}

	/** Poing serré (doigts et pouce repliés), poids k. */
	static void fist(Render.Pose p, int s, double k) {
		for (int f = 1; f <= 4; f++) {
			r(p, sd(s, "finger" + f), 0, 0, -s * 70 * k);
			r(p, sd(s, "finger" + f + "_tip"), 0, 0, -s * 75 * k);
		}
		r(p, sd(s, "thumb"), 25 * k, 0, -s * 30 * k);
		r(p, sd(s, "thumb_tip"), 0, 0, -s * 30 * k);
	}

	/** Doigts tendus, griffes en avant (Shigan), poids k. */
	static void spear(Render.Pose p, int s, double k) {
		for (int f = 1; f <= 4; f++) {
			r(p, sd(s, "finger" + f), 0, 0, s * 18 * k);
			r(p, sd(s, "finger" + f + "_tip"), 0, 0, s * 26 * k);
		}
	}

	/** Accroupi, appuis élargis (sans cinématique des pieds : petites valeurs, les pieds bougent à peine). */
	static void crouch(Render.Pose p, double k) {
		pos(p, "pelvis", 0, -1.6 * k, 0);
		for (int s : new int[] {1, -1}) {
			r(p, sd(s, "thigh"), 14 * k, 0, s * 3 * k);
			r(p, sd(s, "shin"), -22 * k, 0, 0);
			r(p, sd(s, "foot"), 9 * k, 0, 0);
		}
	}

	static void earsH(Render.Pose p, double back, double out) {
		for (int s : new int[] {1, -1}) r(p, sd(s, "ear"), back, 0, -s * out);
	}

	// ---------------------------------------------------------------- W : Tobu Shigan « Bachi »

	/** Bras droit tendu vers la cible, l'index retenu par le pouce puis lâché d'une pichenette (0,2 s) : balle d'air. */
	static Bb.Anim bachiH() {
		double[] T = {0, 0.12, 0.2, 0.28, 0.5};
		int s = 1;
		double[] loc = fistPoint(s);
		double[] rest = restOf(s, loc, sd(s, "finger2_tip"));
		double[] aim = {6.5, 33, -19};
		return bake("bachi", BACHI, "once", 20, (t, p, feet) -> {
			if (t == 0) resetArms();
			double up = ck(t, T, new double[] {0, 0.9, 1, 1, 0});
			r(p, "chest", 0, ck(t, T, new double[] {0, 12, 16, 14, 0}), 0);
			r(p, "torso", ck(t, T, new double[] {0, -3, -4, -4, 0}), 0, 0);
			r(p, "head", ck(t, T, new double[] {0, 6, 6, 5, 0}), ck(t, T, new double[] {0, -4, -4, -3, 0}), 0);
			r(p, "jaw", ck(t, T, new double[] {0, -4, -12, -8, 0}), 0, 0);
			earsH(p, ck(t, T, new double[] {0, 6, 14, 10, 0}), 0);
			// recul du bras au moment de la pichenette
			double kick = ck(t, T, new double[] {0, 0, 1, 0.3, 0});
			double[] tg = add(lerp3(rest, aim, up), new double[] {0, 0.4 * kick, 1.2 * kick});
			r(p, sd(s, "hand"), ck(t, T, new double[] {0, -70, -70, -66, 0}), ck(t, T, new double[] {0, -30, -30, -30, 0}), 0);
			// index : retenu (replié) puis lâché ; les autres doigts mi-fermés
			r(p, sd(s, "finger1"), 0, 0, ck(t, T, new double[] {0, -70, 28, 18, 0}));
			r(p, sd(s, "finger1_tip"), 0, 0, ck(t, T, new double[] {0, -60, 22, 10, 0}));
			for (int f = 2; f <= 4; f++) r(p, sd(s, "finger" + f), 0, 0, -45 * up);
			r(p, sd(s, "thumb"), 20 * up, 0, ck(t, T, new double[] {0, -40, -10, -15, 0}));
			reach(p, s, sd(s, "finger2_tip"), loc, tg);
			// l'autre bras s'écarte un peu (équilibre)
			r(p, "left_upper_arm", -8 * up, 0, -10 * up);
		});
	}

	// ---------------------------------------------------------------- X : Rankyaku « Gaichō »

	/** Bras droit armé haut derrière l'épaule, buste vrillé ; grand revers en diagonale griffes ouvertes (0,45 s), rugissement. */
	static Bb.Anim gaichoH() {
		double[] T = {0, 0.32, 0.42, 0.5, 0.62, 0.9};
		int s = 1;
		double[] loc = clawPoint(s);
		double[] rest = restOf(s, loc, sd(s, "finger2_tip"));
		// la main contourne l'épaule (jamais à moins de 15 px du pivot du bras : hors d'atteinte), revers de haut en bas
		double[] TA = {0, 0.18, 0.32, 0.42, 0.47, 0.52, 0.62, 0.9};
		double[][] path = {rest, {26, 24, -2}, {20, 50, 6}, {14, 44, -16}, {6, 30, -24}, {-6, 16, -16}, {-4, 12, -12}, rest};
		return bake("gaicho", GAICHO, "once", 36, (t, p, feet) -> {
			if (t == 0) resetArms();
			double k = ck(t, T, new double[] {0, 1, 1, 1, 0.8, 0});
			crouch(p, k);
			r(p, "pelvis", 0, ck(t, T, new double[] {0, -10, -6, 12, 14, 0}), 0);
			r(p, "torso", ck(t, T, new double[] {0, 4, 2, -8, -8, 0}), ck(t, T, new double[] {0, -10, -6, 12, 12, 0}), 0);
			r(p, "chest", ck(t, T, new double[] {0, 6, 4, -10, -8, 0}), ck(t, T, new double[] {0, -20, -12, 24, 20, 0}),
					ck(t, T, new double[] {0, -6, -4, 6, 4, 0}));
			r(p, "neck", ck(t, T, new double[] {0, -4, -4, 4, 4, 0}), ck(t, T, new double[] {0, 10, 8, -10, -8, 0}), 0);
			r(p, "head", ck(t, T, new double[] {0, 4, 6, 8, 6, 0}), ck(t, T, new double[] {0, 14, 10, -10, -8, 0}), 0);
			r(p, "jaw", ck(t, T, new double[] {0, -10, -16, -30, -24, 0}), 0, 0);
			earsH(p, ck(t, T, new double[] {0, 20, 24, 28, 24, 0}), ck(t, T, new double[] {0, 4, 4, 6, 6, 0}));
			double[] tg = new double[3];
			for (int i = 0; i < 3; i++) {
				double[] vs = new double[path.length];
				for (int j = 0; j < path.length; j++) vs[j] = path[j][i];
				tg[i] = ck(t, TA, vs);
			}
			r(p, sd(s, "hand"), ck(t, T, new double[] {0, 20, 30, -10, -20, 0}), ck(t, T, new double[] {0, -40, -40, -30, -20, 0}), 0);
			spear(p, s, ck(t, T, new double[] {0, 1, 1, 1, 0.8, 0}));
			for (int f = 1; f <= 4; f++) r(p, sd(s, "finger" + f), 0, (f - 2.5) * 6 * k, 0);   // griffes écartées en éventail
			reach(p, s, sd(s, "finger2_tip"), loc, tg);
			// bras gauche : en garde devant, puis rejeté en arrière par la rotation
			r(p, "left_upper_arm", ck(t, T, new double[] {0, 40, 36, -10, -6, 0}), 0, ck(t, T, new double[] {0, 10, 10, -20, -16, 0}));
			r(p, "left_forearm", ck(t, T, new double[] {0, 50, 46, 20, 20, 0}), 0, 0);
			fist(p, -1, 0.6 * k);
			for (int i = 0; i < NekoAnims.TAIL.length; i++) {
				r(p, NekoAnims.TAIL[i], ck(t, T, new double[] {0, -6, -4, 4, 2, 0}), ck(t, T, new double[] {0, -8, -6, 10, 8, 0}) * (1 + 0.15 * i), 0);
			}
		});
	}

	// ---------------------------------------------------------------- C : Shigan « Madara »

	/** Extension d'un coup de la rafale : bosse autour de chaque instant de frappe de ce bras. */
	static double jab(double t, int s) {
		double e = 0;
		for (int k = s > 0 ? 0 : 1; k < JABS.length; k += 2) {
			double d = (t - JABS[k]) / 0.05;
			e = Math.max(e, Math.exp(-d * d));
		}
		return e;
	}

	/** Cible du k-ième coup (taches réparties : « Madara », le pelage tacheté). */
	static double[] jabTarget(int k) {
		double[][] spots = {{3.5, 26, -21}, {-3, 22, -21}, {1.5, 20, -22}, {-1, 27, -20}, {4, 23, -21}, {-4, 25, -21}, {2, 27, -20},
				{-2, 20, -22}, {3, 24, -21}, {-2.5, 26, -20}};
		return spots[k];
	}

	/** Penché en avant, les deux mains frappent tour à tour, doigts tendus (10 coups en 0,9 s), buste qui pivote à chaque coup. */
	static Bb.Anim madaraH() {
		double[] T = {0, 0.18, 1.18, 1.3};
		double[] locR = clawPoint(1), locL = clawPoint(-1);
		double[] restR = restOf(1, locR, "right_finger2_tip"), restL = restOf(-1, locL, "left_finger2_tip");
		double[] guardR = {8, 20, -14}, guardL = {-8, 20, -14};
		return bake("madara", MADARA, "once", 78, (t, p, feet) -> {
			if (t == 0) resetArms();
			double k = ck(t, T, new double[] {0, 1, 1, 0});
			crouch(p, k);
			r(p, "torso", -6 * k, 0, 0);
			r(p, "chest", -4 * k, 10 * (jab(t, 1) - jab(t, -1)) * k, 0);
			r(p, "neck", 6 * k, 0, 0);
			r(p, "head", 8 * k, 0, 0);
			r(p, "jaw", -14 * k - 6 * (jab(t, 1) + jab(t, -1)) * k, 0, 0);
			earsH(p, 22 * k, 4 * k);
			for (int s : new int[] {1, -1}) {
				double[] loc = s > 0 ? locR : locL, rest = s > 0 ? restR : restL, guard = s > 0 ? guardR : guardL;
				// coup en cours de ce bras : la cible la plus proche dans le temps
				int best = s > 0 ? 0 : 1;
				for (int j = best; j < JABS.length; j += 2) if (Math.abs(t - JABS[j]) < Math.abs(t - JABS[best])) best = j;
				double e = jab(t, s);
				double[] armed = lerp3(guard, jabTarget(best), e);
				r(p, sd(s, "hand"), -60 * k, -s * 30 * k, 0);
				spear(p, s, k * (0.4 + 0.6 * e));
				reach(p, s, sd(s, "finger2_tip"), loc, lerp3(rest, armed, k));
			}
			for (int i = 0; i < NekoAnims.TAIL.length; i++) {
				r(p, NekoAnims.TAIL[i], -4 * k, 6 * Math.sin(2 * Math.PI * (2.5 * t - 0.08 * i)) * k, 0);
			}
		});
	}

	// ---------------------------------------------------------------- V : Sai Dai Rin : Rokuōgan

	/** Animations faites dans Blender (tools/blender/make_neko_rokuogan*.py) : valeurs Blockbench des os, une image par tick. */
	static final File ROKU_TXT = new File("tools/neko/blender/rokuogan_hybride.txt");
	static final File ROKU_TXT_L = new File("tools/neko/blender/rokuogan_leopard.txt");

	/**
	 * Cinématique du Rokuōgan « rokuogan », animée dans Blender (cinématique inverse des membres) : la queue enserre la cible
	 * et la soulève devant lui (l'hybride en fente avant, le léopard cabré sur ses pattes arrière), les deux poings ou les
	 * deux pattes avant se posent sur son torse, l'onde part (2,5 s), retour au repos (4 s). La queue du modèle est cachée
	 * (échelle quasi nulle) pendant que le jeu dessine la longue queue.
	 */
	static Bb.Anim blender(File txt, String script) {
		List<String> lines;
		try {
			lines = java.nio.file.Files.readAllLines(txt.toPath(), java.nio.charset.StandardCharsets.UTF_8);
		} catch (java.io.IOException e) {
			throw new IllegalStateException("lancer d'abord tools/blender/" + script + " (" + txt + " absent)", e);
		}
		double len = 0;
		int frames = 0;
		Bb.Anim a = null;
		String bone = null;
		int k = 0, bones = 0;
		for (String line : lines) {
			if (line.isBlank() || line.startsWith("#")) continue;
			String[] w = line.trim().split("\s+");
			if (w[0].equals("length")) {
				len = Double.parseDouble(w[1]);
				frames = Integer.parseInt(w[3]);
				a = new Bb.Anim("rokuogan", len, "once");
			} else if (w[0].equals("bone")) {
				bone = w[1];
				k = 0;
				bones++;
			} else {
				double t = rnd(len * k / (frames - 1));
				double[] v = new double[7];
				for (int i = 0; i < 7; i++) v[i] = Double.parseDouble(w[i]);
				a.key(bone, "rotation", t, v[0], v[1], v[2], "linear");
				a.key(bone, "position", t, v[3], v[4], v[5], "linear");
				a.key(bone, "scale", t, v[6], v[6], v[6], "linear");
				k++;
			}
		}
		System.out.printf(Locale.ROOT, "  %-22s %5.2f s, %3d images, %2d os (Blender)%n", "rokuogan", len, frames, bones);
		return a;
	}

	// ================================================================== léopard

	/** Gaichō du léopard : il se cabre sur ses pattes arrière, patte avant droite armée haut, puis lacère en diagonale. */
	static Bb.Anim gaichoL() {
		double[] T = {0, 0.3, 0.42, 0.52, 0.65, 0.9};
		return bake("gaicho", GAICHO, "once", 36, (t, p, feet) -> {
			double k = ck(t, T, new double[] {0, 1, 1, 0.8, 0.4, 0});
			pos(p, "body", 0, ck(t, T, new double[] {0, 3.5, 3, 1, 0.3, 0}), ck(t, T, new double[] {0, 1.5, 0, -1.5, -0.5, 0}));
			r(p, "body", ck(t, T, new double[] {0, 30, 26, 8, 2, 0}), 0, ck(t, T, new double[] {0, 4, -2, -6, -2, 0}));
			r(p, "chest", ck(t, T, new double[] {0, 6, 2, -8, -4, 0}), ck(t, T, new double[] {0, -10, 6, 14, 6, 0}), 0);
			r(p, "pelvis", ck(t, T, new double[] {0, -14, -12, -4, -1, 0}), 0, 0);
			r(p, "neck", ck(t, T, new double[] {0, -14, -10, -2, 0, 0}), ck(t, T, new double[] {0, 6, -4, -8, -2, 0}), 0);
			r(p, "head", ck(t, T, new double[] {0, -16, -10, -6, -2, 0}), 0, 0);
			r(p, "jaw", ck(t, T, new double[] {0, -14, -22, -30, -12, 0}), 0, 0);
			ears(p, ck(t, T, new double[] {0, 24, 28, 30, 12, 0}), 0);
			// patte avant droite : armée haut et en dehors, puis revers en travers vers le bas
			r(p, "right_shoulder", ck(t, T, new double[] {0, 36, 30, -6, -4, 0}), 0, 0);
			r(p, "right_upper_arm", ck(t, T, new double[] {0, 85, 70, 10, 6, 0}), 0, ck(t, T, new double[] {0, 26, 20, -24, -14, 0}));
			r(p, "right_forearm", ck(t, T, new double[] {0, -50, -30, 14, 6, 0}), 0, 0);
			r(p, "right_front_paw", ck(t, T, new double[] {0, 30, 20, -26, -10, 0}), 0, 0);
			// patte avant gauche : repliée sous la poitrine
			r(p, "left_shoulder", 22 * k, 0, 0);
			r(p, "left_upper_arm", 46 * k, 0, 0);
			r(p, "left_forearm", -62 * k, 0, 0);
			r(p, "left_front_paw", 30 * k, 0, 0);
			for (int i = 0; i < TAIL.length; i++) {
				r(p, TAIL[i], i == 0 ? ck(t, T, new double[] {0, 18, 14, 6, 2, 0}) : 0, ck(t, T, new double[] {0, -8, 4, 12, 4, 0}) * (0.5 + 0.1 * i), 0);
			}
			feet.put("right_hind", PLANTED);
			feet.put("left_hind", PLANTED);
		});
	}

	/** Coups de la curée Madara du léopard (pattes avant à tour de rôle) et morsures. */
	static final double[] MAUL_R = {0.5, 0.7, 0.9, 1.1}, MAUL_L = {0.6, 0.8, 1.0}, BITE = {0.62, 1.02};

	static double hits(double t, double[] at, double w) {
		double e = 0;
		for (double c : at) {
			double d = (t - c) / w;
			e = Math.max(e, Math.exp(-d * d));
		}
		return e;
	}

	/** Madara du léopard : ramassé, il bondit (0,15 -> 0,4 s), retombe sur la cible et la lacère des deux pattes, morsures. */
	static Bb.Anim madaraL() {
		double[] T = {0, 0.14, 0.26, 0.4, 0.5, 1.15, 1.3};
		return bake("madara", MADARA, "once", 78, (t, p, feet) -> {
			boolean leap = t > 0.15 && t < 0.42;
			double maul = ck(t, T, new double[] {0, 0, 0, 0.6, 1, 1, 0});
			double ext = ck(t, T, new double[] {0, 0, 1, 0.4, 0, 0, 0});
			double crouch = ck(t, T, new double[] {0, 1, 0, 0, 0, 0, 0});
			double hr = hits(t, MAUL_R, 0.05), hl = hits(t, MAUL_L, 0.05), bite = hits(t, BITE, 0.06);
			pos(p, "body", 0, -2.8 * crouch + 2.2 * ext + 1.4 * maul, 0);
			r(p, "body", -5 * crouch + 8 * ext + 16 * maul, 0, 3 * (hr - hl) * maul);
			r(p, "chest", 3 * ext - 2 * maul, 8 * (hl - hr) * maul, 0);
			r(p, "pelvis", 4 * crouch - 8 * ext - 6 * maul, 0, 0);
			r(p, "neck", -8 * maul - 6 * bite, 0, 0);
			r(p, "head", -6 * ext - 12 * maul - 10 * bite, 0, 0);
			r(p, "jaw", -10 * ext - 12 * maul - 22 * bite, 0, 0);
			ears(p, 20 * crouch + 26 * (ext + maul), 0);
			// pattes avant : lancées devant au bond, puis frappes alternées de haut en bas
			for (int s : new int[] {1, -1}) {
				double h = s > 0 ? hr : hl;
				double arm = 1 - h;   // 1 = armée haute, 0 = frappe en bas
				r(p, sd(s, "shoulder"), 24 * ext + maul * (6 + 22 * arm), 0, 0);
				r(p, sd(s, "upper_arm"), 55 * ext + maul * (14 + 52 * arm), 0, s * maul * (8 * arm - 6 * h));
				r(p, sd(s, "forearm"), -12 * ext + maul * (-46 * arm + 10 * h), 0, 0);
				r(p, sd(s, "front_paw"), -14 * ext + maul * (28 * arm - 22 * h), 0, 0);
			}
			if (leap) {
				hindLegs(p, -48 * ext, 44 * ext, -30 * ext, -24 * ext);
			} else {
				feet.put("right_hind", PLANTED);
				feet.put("left_hind", PLANTED);
			}
			for (int i = 0; i < TAIL.length; i++) {
				r(p, TAIL[i], i == 0 ? -14 * ext + 10 * maul : 0, maul * 7 * Math.sin(2 * Math.PI * (2.2 * t - 0.07 * i)), 0);
			}
		});
	}

	// ================================================================== aperçus

	/** Boîte colorée (cible de démonstration). */
	static void box(List<Tri3> out, double x0, double y0, double z0, double x1, double y1, double z1, int col) {
		double[][] c = {{x0, y0, z0}, {x1, y0, z0}, {x1, y1, z0}, {x0, y1, z0}, {x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}};
		int[][] f = {{0, 1, 2, 3}, {5, 4, 7, 6}, {4, 0, 3, 7}, {1, 5, 6, 2}, {3, 2, 6, 7}, {4, 5, 1, 0}};
		for (int[] q : f) {
			double[][] p = {c[q[0]], c[q[1]], c[q[2]], c[q[3]]};
			double[] n0 = Render.normal(p), n = {-n0[0], -n0[1], -n0[2]};
			out.add(new Tri3(new double[][] {p[0], p[1], p[2]}, null, null, 1, 1, n, col));
			out.add(new Tri3(new double[][] {p[0], p[2], p[3]}, null, null, 1, 1, n, col));
		}
	}

	/** Cible du Rokuōgan (zombie de 0,6 x 1,95 bloc) à l'instant t (s) : à 4 blocs, tirée, soulevée, projetée (comme dans Blender). */
	static void target(List<Tri3> sc, double t) {
		double z = t < 0.3 ? -64 : t < 0.5 ? -64 + 28 * ss(0.3, 0.5, t) : -36 + 3.8 * ss(0.9, 1.7, t), y = 15.6 + 13.4 * ss(0.9, 1.7, t);
		if (t > ROKU_BLAST) {
			double d = t - ROKU_BLAST;
			y += 90 * d - 160 * d * d;
			z -= 260 * d;
		}
		box(sc, -4.8, y - 15.6, z - 4.8, 4.8, y + 15.6, z + 4.8, 0x6C7FA8);
	}

	static void verifSheet(Bb.Model m, String anim, double len, Cam cam, boolean dummy, File dir, String file) throws Exception {
		List<BufferedImage> imgs = new ArrayList<>();
		for (int k = 0; k < 8; k++) {
			double t = len * k / 8.0;
			List<Tri3> sc = new ArrayList<>(tris(m, pose(m, anim, t, 1.0)));
			if (dummy) target(sc, t);
			floor(sc, 0);
			BufferedImage img = render(sc, cam, 640, 360, 2);
			caption(img, String.format(Locale.ROOT, "%s  t = %.2f s", anim, t));
			imgs.add(img);
		}
		save(sheet(imgs, 4, 0.75), dir, file);
	}

	public static void previews(Bb.Model leo, Bb.Model hyb, File dir) throws Exception {
		// hybride (les os de l'hybride pour les poses, le modèle a déjà ses animations)
		Cam hs = persp(new double[] {0, 26, -10}, 90, 4, 125);
		Cam hf = persp(new double[] {0, 26, -10}, 40, 12, 130);
		Cam h3 = persp(new double[] {0, 26, -8}, 35, 10, 210);
		for (String[] e : new String[][] {{"bachi", "t1"}, {"gaicho", "t2"}, {"madara", "t3"}, {"rokuogan", "t4"}}) {
			double len = e[0].equals("bachi") ? BACHI : e[0].equals("gaicho") ? GAICHO : e[0].equals("madara") ? MADARA : ROKU;
			boolean dummy = e[0].equals("rokuogan");
			verifSheet(hyb, e[0], len, hs, dummy, dir, "verif_" + e[1] + "_" + e[0] + "_hybride_profil");
			verifSheet(hyb, e[0], len, hf, dummy, dir, "verif_" + e[1] + "_" + e[0] + "_hybride_face");
		}
		Cam ls = persp(new double[] {0, 15, -4}, 60, 8, 165);
		verifSheet(leo, "gaicho", GAICHO, ls, false, dir, "verif_t2_gaicho_leopard");
		verifSheet(leo, "madara", MADARA, ls, false, dir, "verif_t3_madara_leopard");
		// enchaînement animé de l'hybride : Bachi, Gaichō, Madara, Rokuōgan (avec la cible)
		double[] starts = {0, 0.8, 2.0, 3.6};
		String[] names = {"bachi", "gaicho", "madara", "rokuogan"};
		double[] lens = {BACHI, GAICHO, MADARA, ROKU};
		NekoAnims.out(frames((t, sc) -> {
			int i = t >= starts[3] ? 3 : t >= starts[2] ? 2 : t >= starts[1] ? 1 : 0;
			double lt = t - starts[i];
			Render.Pose p = lt < lens[i] ? pose(hyb, "idle", t, 1.0, names[i], lt, 1.0) : pose(hyb, "idle", t, 1.0);
			sc.addAll(tris(hyb, p));
			if (i == 3) target(sc, lt);
			floor(sc, 0);
		}, 7.8, 20, h3, 720, 460, "Techniques (hybride)", "Bachi, Gaichō, Madara, Sai Dai Rin : Rokuōgan"), 5, dir, "anim_t1_hybride");
		NekoAnims.out(frames((t, sc) -> {
			Render.Pose p;
			double fwd = 0;
			if (t < 0.6) {
				p = pose(leo, "idle", t, 1.0, "swipe", Math.min(t, 0.4), 1.0);
			} else if (t < 1.6) {
				p = pose(leo, "idle", t, 1.0, "gaicho", t - 0.6, 1.0);
			} else {
				double lt = t - 1.6;
				p = pose(leo, "idle", t, 1.0, "madara", lt, 1.0);
				fwd = 48 * ss(0.15, 0.42, lt);   // le bond (le jeu, lui, pousse le joueur)
			}
			pos(p, "root", 0, 0, -fwd);
			sc.addAll(tris(leo, p));
			floor(sc, 0);
		}, 3.1, 20, persp(new double[] {0, 15, -14}, 55, 10, 200), 720, 420, "Techniques (léopard)", "Bachi (coup de patte), Gaichō, Madara"), 5, dir,
				"anim_t2_leopard");
	}
}
