import java.util.*;

/**
 * Animations nommées des modèles du phénix (images clés écrites dans les .bbmodel, jouées par le jeu et visibles dans
 * Blockbench). Les valeurs sont les rotations EFFECTIVES en degrés (Bb.toBbmodel convertit vers la convention de
 * Blockbench). Toutes les poses d'aile sont décrites pour l'aile droite et appliquées en miroir à l'aile gauche
 * (x inchangé, y et z opposés).
 *
 * Repères (forme hybride, aile droite) : z positif lève la pointe, z négatif l'abaisse ; y négatif ramène la pointe vers
 * le dos, y positif vers l'avant ; x négatif rabat les plumes vers l'arrière. En vol le torse est couché : y négatif
 * devient « aile vers le ciel » (remontée), y positif « aile vers le sol » (battement).
 */
public final class Anims {
	private Anims() {}

	/** Pose d'une aile (droite) : bras, avant-bras, main, éventail des primaires (base + écart par plume). */
	static final class W {
		double[] arm = new double[3], fore = new double[3], hand = new double[3];
		double fan, fanStep;
		W arm(double x, double y, double z) { arm = new double[] {x, y, z}; return this; }
		W fore(double x, double y, double z) { fore = new double[] {x, y, z}; return this; }
		W hand(double x, double y, double z) { hand = new double[] {x, y, z}; return this; }
		W fan(double base, double step) { fan = base; fanStep = step; return this; }
		W copy() {
			W w = new W();
			w.arm = arm.clone(); w.fore = fore.clone(); w.hand = hand.clone(); w.fan = fan; w.fanStep = fanStep;
			return w;
		}
	}

	static void wings(Bb.Anim a, String prefix, double t, W r, W l, String interp) {
		for (int side = 0; side < 2; side++) {
			W w = side == 0 ? r : l;
			if (w == null) continue;
			String sd = side == 0 ? "r" : "l";
			double m = side == 0 ? 1 : -1;
			a.key(prefix + sd, "rotation", t, w.arm[0], w.arm[1] * m, w.arm[2] * m, interp);
			a.key(prefix + sd + "_fore", "rotation", t, w.fore[0], w.fore[1] * m, w.fore[2] * m, interp);
			a.key(prefix + sd + "_hand", "rotation", t, w.hand[0], w.hand[1] * m, w.hand[2] * m, interp);
			for (int i = 0; i < 6; i++) {
				a.key("prim_" + sd + "_" + i, "rotation", t, 0, 0, (w.fan + w.fanStep * i) * m, interp);
			}
		}
	}

	static void wings(Bb.Anim a, double t, W w) {
		wings(a, "wing_", t, w, w, "catmullrom");
	}

	static void scale(Bb.Anim a, String bone, double t, double s) {
		a.key(bone, "scale", t, s, s, s, "catmullrom");
	}

	static void both(Bb.Anim a, String bonePrefix, String channel, double t, double x, double y, double z) {
		a.key(bonePrefix + "r", channel, t, x, y, z);
		a.key(bonePrefix + "l", channel, t, channel.equals("rotation") ? x : -x, channel.equals("rotation") ? -y : y, channel.equals("rotation") ? -z : z);
	}

	// ------------------------------------------------------------------ poses de base (forme hybride)

	static W idle() { return new W().arm(-6, -16, 40).fore(0, -8, -34).hand(0, -6, -30).fan(-2, -1); }
	/** Ailes repliées en cape : abaissées et rabattues vers l arrière, sans pli en zigzag (lisible sous tous les angles). */
	static W fold() { return new W().arm(-12, -40, -28).fore(0, -34, -24).hand(0, -22, -18).fan(-10, -4); }
	/** Course : ailes mi-ouvertes rejetées en arrière, en balancier. */
	static W run() { return new W().arm(-8, -34, 14).fore(0, -18, -22).hand(0, -12, -20).fan(-6, -2); }
	static W spread() { return new W().arm(-4, -8, 30).fore(0, -2, -10).hand(0, 0, -8).fan(2, 3); }
	static W glide() { return new W().arm(-2, -6, 2).fore(0, -2, 0).hand(0, 0, 2).fan(0, 2); }
	static W fast() { return new W().arm(-6, -10, -38).fore(0, -4, -10).hand(0, 0, -10).fan(-8, -3); }
	static W dive() { return new W().arm(-8, -16, -70).fore(0, -10, -18).hand(0, -4, -10).fan(-20, -6); }
	static W brake() { return new W().arm(10, 48, 22).fore(6, 10, 8).hand(4, 6, 6).fan(8, 4); }

	public static void hybrid(Bb.Model m) {
		// ---- au sol
		// repos : les ailes respirent lentement (elles se replient un peu puis se rouvrent), la main suit avec retard
		Bb.Anim idle = m.anim("idle", 4.0, "loop");
		wings(idle, 0, idle());
		wings(idle, 1.1, idle().arm(-8, -20, 30).fore(0, -12, -30).hand(0, -8, -27));
		wings(idle, 2.0, idle().arm(-10, -26, 24).fore(0, -16, -26).hand(0, -10, -24).fan(-4, -2));
		wings(idle, 3.1, idle().arm(-7, -18, 34).fore(0, -10, -32).hand(0, -7, -29));
		wings(idle, 4.0, idle());

		// marche (1 s = un cycle de deux pas, calé sur les jambes par le jeu) : léger balancier opposé aux jambes, ailes qui
		// respirent ; course (0,6 s = un cycle) : ailes rejetées en arrière qui rebondissent à chaque appui
		Bb.Anim walk = m.anim("walk", 1.0, "loop");
		W wa = idle().arm(-6, -10, 36), wb = idle().arm(-6, -24, 40);
		wings(walk, "wing_", 0.0, wa, wb, "catmullrom");
		wings(walk, "wing_", 0.5, wb, wa, "catmullrom");
		wings(walk, "wing_", 1.0, wa, wb, "catmullrom");

		Bb.Anim run = m.anim("run", 0.6, "loop");
		W ra = run().arm(-8, -28, 18), rb = run().arm(-8, -40, 10), rUp = run().arm(-6, -34, 24).hand(0, -12, -14);
		wings(run, "wing_", 0.0, ra, rb, "catmullrom");
		wings(run, "wing_", 0.15, rUp, rUp, "catmullrom");
		wings(run, "wing_", 0.3, rb, ra, "catmullrom");
		wings(run, "wing_", 0.45, rUp, rUp, "catmullrom");
		wings(run, "wing_", 0.6, ra, rb, "catmullrom");

		Bb.Anim wf = m.anim("wing_fold", 0.4, "hold");
		wings(wf, 0, idle());
		wings(wf, 0.4, fold());
		Bb.Anim ws = m.anim("wing_spread", 0.5, "hold");
		wings(ws, 0, idle());
		wings(ws, 0.3, spread().arm(-4, -4, 26).fan(6, 4));
		wings(ws, 0.5, spread());

		// ---- vol (le jeu couche le torse ; y = battement)
		Bb.Anim fi = m.anim("flight_idle", 0.9, "loop");   // sur place : battements amples et lents, plumes ouvertes
		wings(fi, 0, glide().arm(-10, -46, 8).fore(0, -18, 0).hand(0, -14, 0).fan(-6, -2));
		wings(fi, 0.45, glide().arm(6, 38, 10).fore(0, 14, 4).hand(0, 10, 4).fan(6, 4));
		wings(fi, 0.9, glide().arm(-10, -46, 8).fore(0, -18, 0).hand(0, -14, 0).fan(-6, -2));

		Bb.Anim flap = m.anim("flight_flap", 0.66, "loop");
		// remontée (aile pliée, plumes de biais) -> battement puissant (aile tendue) -> récupération ; l'avant-bras et la
		// main suivent avec un léger retard (mouvement secondaire)
		wings(flap, 0.0, glide().arm(-14, -50, 6).fore(0, -30, -4).hand(0, -26, -6).fan(-12, -3));
		wings(flap, 0.12, glide().arm(-6, -20, 8).fore(0, -34, -2).hand(0, -30, -4).fan(-8, -2));
		wings(flap, 0.3, glide().arm(6, 40, 6).fore(2, 18, 2).hand(2, 8, 2).fan(6, 4));
		wings(flap, 0.42, glide().arm(4, 34, 4).fore(2, 30, 4).hand(2, 26, 4).fan(8, 4));
		wings(flap, 0.66, glide().arm(-14, -50, 6).fore(0, -30, -4).hand(0, -26, -6).fan(-12, -3));

		Bb.Anim fg = m.anim("flight_glide", 2.0, "loop");
		wings(fg, 0, glide());
		wings(fg, 1.0, glide().arm(-2, -3, 4).fore(0, 2, 1).hand(0, 3, 3));
		wings(fg, 2.0, glide());

		Bb.Anim ff = m.anim("flight_fast", 0.4, "loop");
		wings(ff, 0, fast());
		wings(ff, 0.2, fast().arm(-6, -6, -36).hand(0, 3, -8));
		wings(ff, 0.4, fast());

		Bb.Anim tl = m.anim("flight_turn_left", 1.0, "loop");     // l'aile intérieure (gauche) plonge, l'extérieure monte
		wings(tl, "wing_", 0, glide().arm(-2, -18, 10), glide().arm(-2, 12, -8), "linear");
		Bb.Anim tr = m.anim("flight_turn_right", 1.0, "loop");
		wings(tr, "wing_", 0, glide().arm(-2, 12, -8), glide().arm(-2, -18, 10), "linear");

		Bb.Anim fd = m.anim("flight_dive", 0.6, "loop");
		wings(fd, 0, dive());
		wings(fd, 0.3, dive().arm(-8, -14, -66));
		wings(fd, 0.6, dive());

		Bb.Anim fb = m.anim("flight_brake", 0.5, "hold");
		wings(fb, 0, glide());
		wings(fb, 0.25, brake().arm(12, 56, 26));
		wings(fb, 0.5, brake());

		Bb.Anim to = m.anim("takeoff", 1.0, "once");   // accroupi puis deux battements puissants
		wings(to, 0.0, idle());
		wings(to, 0.18, spread().arm(-10, -40, 30).fan(4, 4));
		wings(to, 0.38, spread().arm(6, 48, 4).fan(8, 4));
		wings(to, 0.6, spread().arm(-10, -44, 28).fan(2, 3));
		wings(to, 0.8, spread().arm(6, 46, 6).fan(8, 4));
		wings(to, 1.0, glide());
		both(to, "leg_", "rotation", 0, 0, 0, 0);
		both(to, "leg_", "rotation", 0.18, -20, 0, 0);
		both(to, "leg_", "rotation", 0.4, 10, 0, 0);
		both(to, "leg_", "rotation", 1.0, 0, 0, 0);

		Bb.Anim ld = m.anim("landing", 0.6, "once");
		wings(ld, 0.0, glide());
		wings(ld, 0.2, brake());
		wings(ld, 0.45, spread().arm(-6, -20, 10));
		wings(ld, 0.6, idle());
		both(ld, "leg_", "rotation", 0, 25, 0, 0);
		both(ld, "leg_", "rotation", 0.25, -15, 0, 0);
		both(ld, "leg_", "rotation", 0.6, 0, 0, 0);

		// ---- techniques (additives : jouées par-dessus la locomotion, le vol n'est pas interrompu)
		Bb.Anim bb = m.anim("blue_bird_cast", 0.5, "once");     // l'aile droite s'arme puis balaye vers l'avant
		wings(bb, "wing_", 0, new W(), new W(), "catmullrom");
		wings(bb, "wing_", 0.14, new W().arm(-10, -46, 28).fore(0, -20, 0).fan(-6, -2), new W().arm(0, 6, 0), "catmullrom");
		wings(bb, "wing_", 0.24, new W().arm(16, 72, 10).fore(4, 26, 4).hand(0, 20, 4).fan(10, 4), new W().arm(0, -8, 0), "catmullrom");
		wings(bb, "wing_", 0.5, new W(), new W(), "catmullrom");

		Bb.Anim hg = m.anim("hoo_in_ground", 0.8, "once");     // élan, coup de pied de serre, ailes en balancier
		wings(hg, 0, new W());
		wings(hg, 0.2, new W().arm(-6, -30, 30).fan(4, 3));
		wings(hg, 0.45, new W().arm(-6, -44, 40).fan(8, 4));
		wings(hg, 0.8, new W());
		hg.key("leg_r", "rotation", 0, 0, 0, 0).key("leg_r", "rotation", 0.22, -38, 0, 0).key("leg_r", "rotation", 0.36, 105, 0, 0)
				.key("leg_r", "rotation", 0.58, 88, 0, 0).key("leg_r", "rotation", 0.8, 0, 0, 0);
		hg.key("leg_l", "rotation", 0, 0, 0, 0).key("leg_l", "rotation", 0.36, -14, 0, 0).key("leg_l", "rotation", 0.8, 0, 0, 0);
		hg.key("body", "rotation", 0, 0, 0, 0).key("body", "rotation", 0.22, -10, 0, 0).key("body", "rotation", 0.4, 16, 0, 0).key("body", "rotation", 0.8, 0, 0, 0);

		Bb.Anim ha = m.anim("hoo_in_air", 0.8, "loop");        // piqué serres en avant, ailes rabattues vers le haut
		wings(ha, 0, new W().arm(-6, -24, 44).fan(-8, -3));
		wings(ha, 0.4, new W().arm(-6, -20, 48).fan(-6, -3));
		wings(ha, 0.8, new W().arm(-6, -24, 44).fan(-8, -3));
		both(ha, "leg_", "rotation", 0, 40, 0, 6);
		both(ha, "leg_", "rotation", 0.8, 40, 0, 6);

		Bb.Anim ps = m.anim("phoenix_storm_cast", 1.0, "once");  // les ailes se lèvent, s'arment, puis projettent les plumes
		wings(ps, 0, new W());
		wings(ps, 0.35, new W().arm(-8, -46, 34).fore(0, -18, 4).fan(8, 4));
		wings(ps, 0.5, new W().arm(-10, -52, 40).fore(0, -22, 6).fan(10, 5));
		wings(ps, 0.62, new W().arm(14, 62, 14).fore(6, 24, 6).hand(2, 16, 6).fan(14, 5));
		wings(ps, 1.0, new W());

		// Ongle : élan (serre ramenée, ailes armées), puis serre droite tendue et ailes rabattues pendant la ruée ; la serre
		// lacère en balayant de côté, les ailes s'ouvrent d'un coup, retour au repos
		Bb.Anim og = m.anim("ongle", 1.2, "once");
		wings(og, 0, new W());
		wings(og, 0.1, new W().arm(-8, -40, 34).fore(0, -16, 0).fan(6, 3));
		wings(og, 0.22, new W().arm(-10, -52, -22).fore(0, -18, -10).hand(0, -12, -8).fan(-10, -4));
		wings(og, 0.78, new W().arm(-10, -50, -18).fore(0, -18, -10).hand(0, -12, -8).fan(-10, -4));
		wings(og, 0.9, new W().arm(4, 30, 30).fore(2, 10, 0).hand(0, 8, 0).fan(12, 5));
		wings(og, 1.2, new W());
		og.key("leg_r", "rotation", 0, 0, 0, 0).key("leg_r", "rotation", 0.1, -32, 0, 0).key("leg_r", "rotation", 0.22, 96, 0, 22)
				.key("leg_r", "rotation", 0.78, 92, 0, 18).key("leg_r", "rotation", 0.9, 70, 0, -26).key("leg_r", "rotation", 1.2, 0, 0, 0);
		og.key("leg_l", "rotation", 0, 0, 0, 0).key("leg_l", "rotation", 0.22, -24, 0, 0).key("leg_l", "rotation", 0.78, -20, 0, 0)
				.key("leg_l", "rotation", 1.2, 0, 0, 0);
		og.key("body", "rotation", 0, 0, 0, 0).key("body", "rotation", 0.1, -8, 0, 0).key("body", "rotation", 0.22, 14, 0, 0)
				.key("body", "rotation", 0.78, 12, 0, 0).key("body", "rotation", 0.9, 6, -10, 0).key("body", "rotation", 1.2, 0, 0, 0);

		Bb.Anim rs = m.anim("regeneration_start", 0.5, "hold");   // les ailes s'enroulent autour du corps
		wings(rs, 0, new W());
		wings(rs, 0.5, new W().arm(4, 34, -20).fore(0, 26, 0).hand(0, 18, 0).fan(-6, -2));
		Bb.Anim rl = m.anim("regeneration_loop", 1.2, "loop");
		wings(rl, 0, new W().arm(4, 34, -20).fore(0, 26, 0).hand(0, 18, 0).fan(-6, -2));
		wings(rl, 0.6, new W().arm(4, 30, -16).fore(0, 22, 0).hand(0, 16, 0).fan(-4, -1));
		wings(rl, 1.2, new W().arm(4, 34, -20).fore(0, 26, 0).hand(0, 18, 0).fan(-6, -2));
		Bb.Anim re = m.anim("regeneration_end", 0.5, "once");
		wings(re, 0, new W().arm(4, 34, -20).fore(0, 26, 0).hand(0, 18, 0).fan(-6, -2));
		wings(re, 0.5, new W());

		// ---- transformations
		Bb.Anim th = m.anim("transform_hybrid", 2.0, "hold");
		// les ailes poussent repliées (flammes aux bras), les plumes sortent rangée par rangée ; les ailes se ramassent
		// (anticipation), puis se déploient d'un coup section par section (bras, avant-bras, main, éventail des primaires
		// qui dépasse puis se pose), un grand battement vers l'avant, et retour au repos
		wings(th, 0.0, fold());
		wings(th, 0.9, fold());
		wings(th, 1.2, fold().arm(-10, -50, -52).fore(0, -40, -30).hand(0, -28, -22).fan(-12, -5));
		wings(th, 1.42, new W().arm(-2, 2, 36).fore(0, -30, -26).hand(0, -24, -20).fan(-8, -3));
		wings(th, 1.54, new W().arm(-3, 0, 38).fore(0, 2, -4).hand(0, -14, -14).fan(0, 1));
		wings(th, 1.64, new W().arm(-4, -4, 34).fore(0, 0, -6).hand(0, 4, -2).fan(12, 5));
		wings(th, 1.78, new W().arm(4, 34, 22).fore(2, 14, 0).hand(2, 10, 0).fan(8, 4));
		wings(th, 2.0, idle());
		scale(th, "tail_h", 0.0, 0.0);
		scale(th, "tail_h", 1.2, 0.0);
		scale(th, "tail_h", 1.75, 1.0);
		for (String sd : new String[] {"r", "l"}) {
			scale(th, "wing_" + sd, 0.0, 0.05);
			scale(th, "wing_" + sd, 0.3, 0.12);
			scale(th, "wing_" + sd, 0.9, 0.62);
			scale(th, "wing_" + sd, 1.25, 0.92);
			scale(th, "wing_" + sd, 1.5, 1.1);
			scale(th, "wing_" + sd, 1.8, 1.0);
			for (String row : new String[] {"cov_" + sd + "_arm", "cov_" + sd + "_fore", "cov_" + sd + "_hand"}) {
				scale(th, row, 0.0, 0.0);
				scale(th, row, 0.55, 0.0);
				scale(th, row, 1.0, 1.0);
			}
			for (String row : new String[] {"sec_" + sd + "_arm", "sec_" + sd + "_fore"}) {
				scale(th, row, 0.0, 0.0);
				scale(th, row, 0.8, 0.0);
				scale(th, row, 1.3, 1.0);
			}
			for (int i = 0; i < 6; i++) {
				scale(th, "prim_" + sd + "_" + i, 0.0, 0.0);
				scale(th, "prim_" + sd + "_" + i, 0.95 + i * 0.04, 0.0);
				scale(th, "prim_" + sd + "_" + i, 1.4 + i * 0.03, 1.0);
			}
			scale(th, "talon_" + sd, 0.0, 0.0);
			scale(th, "talon_" + sd, 0.4, 0.0);
			scale(th, "talon_" + sd, 1.0, 1.08);
			scale(th, "talon_" + sd, 1.2, 1.0);
			scale(th, "shoulder_" + sd, 0.0, 0.0);
			scale(th, "shoulder_" + sd, 0.2, 0.0);
			scale(th, "shoulder_" + sd, 0.7, 1.0);
		}

		// retour humain : les ailes se replient section par section (la main d'abord), se serrent dans le dos et se
		// résorbent dans le feu ; les chaînes et les serres disparaissent
		Bb.Anim thu = m.anim("transform_human", 1.5, "hold");
		wings(thu, 0.0, idle());
		wings(thu, 0.25, idle().hand(0, -20, -20).fan(-8, -3));
		wings(thu, 0.6, fold());
		wings(thu, 1.5, fold().arm(-12, -48, -40));
		scale(thu, "tail_h", 0.0, 1.0);
		scale(thu, "tail_h", 0.8, 0.0);
		for (String sd : new String[] {"r", "l"}) {
			scale(thu, "wing_" + sd, 0.0, 1.0);
			scale(thu, "wing_" + sd, 0.6, 0.85);
			scale(thu, "wing_" + sd, 1.3, 0.0);
			scale(thu, "talon_" + sd, 0.0, 1.0);
			scale(thu, "talon_" + sd, 0.7, 1.0);
			scale(thu, "talon_" + sd, 1.3, 0.0);
		}

		// vers le phénix complet : les ailes s'ouvrent en grand, battent une fois puis s'enroulent dans les flammes et se
		// dissolvent (le phénix prend le relais dans le cocon)
		Bb.Anim tf = m.anim("transform_full", 3.0, "hold");
		wings(tf, 0.0, idle());
		wings(tf, 0.45, spread().arm(-4, -10, 30).fan(8, 4));
		wings(tf, 0.8, spread().arm(4, 30, 18).fore(2, 12, 0).fan(8, 4));
		wings(tf, 1.15, spread().arm(-6, -30, 46).fan(10, 5));
		wings(tf, 1.5, new W().arm(4, 40, -16).fore(0, 30, 0).hand(0, 20, 0).fan(-6, -2));
		scale(tf, "tail_h", 0.0, 1.0);
		scale(tf, "tail_h", 1.3, 0.0);
		for (String sd : new String[] {"r", "l"}) {
			scale(tf, "wing_" + sd, 0.0, 1.0);
			scale(tf, "wing_" + sd, 1.2, 1.2);
			scale(tf, "wing_" + sd, 1.6, 0.0);
			scale(tf, "talon_" + sd, 0.0, 1.0);
			scale(tf, "talon_" + sd, 1.4, 0.0);
		}
	}

	// ================================================================== phénix complet

	/** Pose d'aile d'oiseau (aile droite) : rotations des 3 sections, rotation Y des rangées de plumes, éventail des primaires. */
	static final class B {
		double[] arm = new double[3], fore = new double[3], hand = new double[3];
		double rowArm, rowFore, rowHand, fan, fanStep;
		B arm(double x, double y, double z) { arm = new double[] {x, y, z}; return this; }
		B fore(double x, double y, double z) { fore = new double[] {x, y, z}; return this; }
		B hand(double x, double y, double z) { hand = new double[] {x, y, z}; return this; }
		B rows(double a, double f, double h) { rowArm = a; rowFore = f; rowHand = h; return this; }
		B fan(double base, double step) { fan = base; fanStep = step; return this; }
	}

	static void bird(Bb.Anim a, double t, B r, B l) {
		for (int side = 0; side < 2; side++) {
			B w = side == 0 ? r : l;
			if (w == null) continue;
			String sd = side == 0 ? "r" : "l";
			double m = side == 0 ? 1 : -1;
			a.key("wing_" + sd + "_arm", "rotation", t, w.arm[0], w.arm[1] * m, w.arm[2] * m);
			a.key("wing_" + sd + "_fore", "rotation", t, w.fore[0], w.fore[1] * m, w.fore[2] * m);
			a.key("wing_" + sd + "_hand", "rotation", t, w.hand[0], w.hand[1] * m, w.hand[2] * m);
			a.key("sec_" + sd + "_arm", "rotation", t, 0, w.rowArm * m, 0);
			a.key("cov_" + sd + "_arm", "rotation", t, 0, w.rowArm * m, 0);
			a.key("sec_" + sd + "_fore", "rotation", t, 0, w.rowFore * m, 0);
			a.key("cov_" + sd + "_fore", "rotation", t, 0, w.rowFore * m, 0);
			a.key("cov_" + sd + "_hand", "rotation", t, 0, w.rowHand * m, 0);
			for (int i = 0; i < 7; i++) a.key("prim_" + sd + "_" + i, "rotation", t, 0, (w.fan + w.fanStep * i) * m, 0);
		}
	}

	static void bird(Bb.Anim a, double t, B w) { bird(a, t, w, w); }

	/** Aile repliée le long du flanc (pli en Z : bras vers l'arrière, avant-bras vers l'avant, main vers l'arrière) ; les
	 * rangées de plumes sont recompensées pour rester couchées vers la queue. */
	/** Repos : ailes à demi ouvertes, abaissées et rejetées vers l arrière (port majestueux, les flammes restent visibles). */
	static B birdFold() { return new B().arm(0, -30, -34).fore(0, -6, -10).hand(0, -6, -8).rows(6, 4, 0).fan(-6, -4); }
	static B birdGlide() { return new B().arm(0, -2, 6).fore(0, 0, -3).hand(0, 0, -3); }
	static B birdSpread() { return new B().arm(0, 4, 24).fore(0, 2, 4).hand(0, 0, 6).fan(4, 2); }
	static B wrap() { return new B().arm(0, 44, -28).fore(0, 30, 0).hand(0, 20, 0); }

	static void legs(Bb.Anim a, double t, double x) {
		a.key("leg_r", "rotation", t, x, 0, 0);
		a.key("leg_l", "rotation", t, x, 0, 0);
	}

	public static void full(Bb.Model m) {
		Bb.Anim idle = m.anim("idle", 3.0, "loop");
		bird(idle, 0, birdFold());
		bird(idle, 1.5, birdFold().arm(0, -60, -8));
		bird(idle, 3.0, birdFold());
		idle.key("neck_1", "rotation", 0, 0, 0, 0).key("neck_1", "rotation", 1.5, 4, 0, 0).key("neck_1", "rotation", 3.0, 0, 0, 0);
		idle.key("head", "rotation", 0, 0, 0, 0).key("head", "rotation", 1.0, -4, 8, 0).key("head", "rotation", 2.2, -2, -6, 0).key("head", "rotation", 3.0, 0, 0, 0);
		idle.key("tail", "rotation", 0, 0, -3, 0).key("tail", "rotation", 1.5, 2, 3, 0).key("tail", "rotation", 3.0, 0, -3, 0);
		idle.key("body", "position", 0, 0, 0, 0).key("body", "position", 1.5, 0, 0.4, 0).key("body", "position", 3.0, 0, 0, 0);

		Bb.Anim walk = m.anim("walk", 1.0, "loop");
		bird(walk, 0, birdFold());
		walk.key("leg_r", "rotation", 0, 28, 0, 0).key("leg_r", "rotation", 0.5, -28, 0, 0).key("leg_r", "rotation", 1.0, 28, 0, 0);
		walk.key("leg_l", "rotation", 0, -28, 0, 0).key("leg_l", "rotation", 0.5, 28, 0, 0).key("leg_l", "rotation", 1.0, -28, 0, 0);
		walk.key("body", "position", 0, 0, 0, 0).key("body", "position", 0.25, 0, 0.8, 0).key("body", "position", 0.5, 0, 0, 0)
				.key("body", "position", 0.75, 0, 0.8, 0).key("body", "position", 1.0, 0, 0, 0);
		walk.key("neck_1", "rotation", 0, -4, 0, 0).key("neck_1", "rotation", 0.5, 6, 0, 0).key("neck_1", "rotation", 1.0, -4, 0, 0);

		Bb.Anim run = m.anim("run", 0.6, "loop");
		bird(run, 0, new B().arm(0, -36, 18).fore(0, -10, 0).hand(0, -10, 0).fan(-6, -3));
		bird(run, 0.3, new B().arm(0, -30, 6).fore(0, -8, 0).hand(0, -10, 0).fan(-6, -3));
		bird(run, 0.6, new B().arm(0, -36, 18).fore(0, -10, 0).hand(0, -10, 0).fan(-6, -3));
		run.key("leg_r", "rotation", 0, 40, 0, 0).key("leg_r", "rotation", 0.3, -40, 0, 0).key("leg_r", "rotation", 0.6, 40, 0, 0);
		run.key("leg_l", "rotation", 0, -40, 0, 0).key("leg_l", "rotation", 0.3, 40, 0, 0).key("leg_l", "rotation", 0.6, -40, 0, 0);
		run.key("neck_1", "rotation", 0, -12, 0, 0);

		Bb.Anim wf = m.anim("wing_fold", 0.5, "hold");
		bird(wf, 0, birdGlide());
		bird(wf, 0.5, birdFold());
		Bb.Anim ws = m.anim("wing_spread", 0.6, "hold");
		bird(ws, 0, birdFold());
		bird(ws, 0.35, birdSpread().arm(0, 8, 34).fan(8, 3));
		bird(ws, 0.6, birdSpread());

		// ---- vol
		Bb.Anim fi = m.anim("flight_idle", 0.9, "loop");    // vol stationnaire : corps redressé, grands battements
		bird(fi, 0, new B().arm(8, -22, 52).fore(0, -12, -18).hand(0, -12, -20).fan(-8, -3));
		bird(fi, 0.45, new B().arm(-8, 28, -40).fore(0, 10, -6).hand(0, 6, -10).fan(8, 3));
		bird(fi, 0.9, new B().arm(8, -22, 52).fore(0, -12, -18).hand(0, -12, -20).fan(-8, -3));
		fi.key("body", "rotation", 0, 32, 0, 0);
		legs(fi, 0, 15);
		fi.key("tail_1", "rotation", 0, 18, 0, 0).key("tail_1", "rotation", 0.45, 26, 0, 0).key("tail_1", "rotation", 0.9, 18, 0, 0);
		fi.key("neck_1", "rotation", 0, -22, 0, 0);

		Bb.Anim flap = m.anim("flight_flap", 0.7, "loop");
		bird(flap, 0.0, new B().arm(10, -6, 52).fore(0, -10, -18).hand(0, -12, -22).fan(-10, -3));
		bird(flap, 0.12, new B().arm(6, -4, 40).fore(0, -6, 10).hand(0, -8, 6).fan(-6, -2));
		bird(flap, 0.35, new B().arm(-6, 6, -38).fore(0, 4, -4).hand(0, 4, -8).fan(6, 3));
		bird(flap, 0.47, new B().arm(-4, 4, -42).fore(0, 2, -16).hand(0, 2, -20).fan(6, 3));
		bird(flap, 0.7, new B().arm(10, -6, 52).fore(0, -10, -18).hand(0, -12, -22).fan(-10, -3));
		flap.key("body", "position", 0, 0, -0.6, 0).key("body", "position", 0.4, 0, 0.9, 0).key("body", "position", 0.7, 0, -0.6, 0);
		flap.key("tail_1", "rotation", 0, -4, 0, 0).key("tail_1", "rotation", 0.4, 6, 0, 0).key("tail_1", "rotation", 0.7, -4, 0, 0);
		legs(flap, 0, -72);

		Bb.Anim fg = m.anim("flight_glide", 2.4, "loop");
		bird(fg, 0, birdGlide());
		bird(fg, 1.2, birdGlide().arm(0, -2, 9).hand(0, 0, -6));
		bird(fg, 2.4, birdGlide());
		legs(fg, 0, -76);
		fg.key("tail_2", "rotation", 0, 0, 0, 0).key("tail_2", "rotation", 1.2, 2, 0, 0).key("tail_2", "rotation", 2.4, 0, 0, 0);

		Bb.Anim ff = m.anim("flight_fast", 0.5, "loop");
		bird(ff, 0, new B().arm(0, -32, 2).fore(0, -12, -2).hand(0, -14, 0).fan(-8, -4));
		bird(ff, 0.25, new B().arm(0, -30, 5).fore(0, -12, -4).hand(0, -14, -2).fan(-8, -4));
		bird(ff, 0.5, new B().arm(0, -32, 2).fore(0, -12, -2).hand(0, -14, 0).fan(-8, -4));
		legs(ff, 0, -82);
		ff.key("tail_1", "rotation", 0, -4, 0, 0);
		ff.key("neck_1", "rotation", 0, -16, 0, 0);

		Bb.Anim tl = m.anim("flight_turn_left", 1.0, "loop");    // aile intérieure basse, queue en gouvernail
		bird(tl, 0, new B().arm(0, 0, 10), new B().arm(0, 0, -14));
		tl.key("tail", "rotation", 0, 0, 12, 0).key("head", "rotation", 0, 0, 14, 0);
		Bb.Anim trr = m.anim("flight_turn_right", 1.0, "loop");
		bird(trr, 0, new B().arm(0, 0, -14), new B().arm(0, 0, 10));
		trr.key("tail", "rotation", 0, 0, -12, 0).key("head", "rotation", 0, 0, -14, 0);

		Bb.Anim fd = m.anim("flight_dive", 0.6, "loop");
		bird(fd, 0, new B().arm(0, -58, 6).fore(0, -20, 0).hand(0, -14, 0).rows(10, 0, 0).fan(-12, -5));
		bird(fd, 0.3, new B().arm(0, -56, 8).fore(0, -20, 0).hand(0, -14, 0).rows(10, 0, 0).fan(-12, -5));
		bird(fd, 0.6, new B().arm(0, -58, 6).fore(0, -20, 0).hand(0, -14, 0).rows(10, 0, 0).fan(-12, -5));
		legs(fd, 0, -85);
		fd.key("neck_1", "rotation", 0, -26, 0, 0).key("head", "rotation", 0, 14, 0, 0);

		Bb.Anim fb = m.anim("flight_brake", 0.5, "hold");
		bird(fb, 0, birdGlide());
		bird(fb, 0.25, new B().arm(10, 34, 44).fore(0, 10, -10).hand(0, 6, -10).fan(12, 5));
		bird(fb, 0.5, new B().arm(10, 30, 38).fore(0, 10, -8).hand(0, 6, -8).fan(10, 5));
		fb.key("body", "rotation", 0, 0, 0, 0).key("body", "rotation", 0.3, 40, 0, 0).key("body", "rotation", 0.5, 36, 0, 0);
		fb.key("tail_1", "rotation", 0, 0, 0, 0).key("tail_1", "rotation", 0.3, 28, 0, 0);
		legs(fb, 0, -60);
		legs(fb, 0.35, 55);

		Bb.Anim to = m.anim("takeoff", 1.2, "once");
		bird(to, 0.0, birdFold());
		bird(to, 0.15, birdFold().arm(0, -50, 0));
		bird(to, 0.32, birdSpread().arm(8, -8, 62).fan(6, 3));
		bird(to, 0.52, birdSpread().arm(-6, 6, -34).fan(8, 3));
		bird(to, 0.74, birdSpread().arm(8, -8, 56).fan(6, 3));
		bird(to, 0.94, birdSpread().arm(-6, 6, -30).fan(8, 3));
		bird(to, 1.2, birdGlide());
		to.key("body", "position", 0, 0, 0, 0).key("body", "position", 0.18, 0, -2.2, 0).key("body", "position", 0.4, 0, 1.2, 0).key("body", "position", 1.2, 0, 0, 0);
		to.key("body", "rotation", 0, 0, 0, 0).key("body", "rotation", 0.18, -8, 0, 0).key("body", "rotation", 0.5, 22, 0, 0).key("body", "rotation", 1.2, 0, 0, 0);
		legs(to, 0, 0);
		legs(to, 0.18, 22);
		legs(to, 0.45, -20);
		legs(to, 1.2, -72);

		Bb.Anim ld = m.anim("landing", 0.8, "once");
		bird(ld, 0, birdGlide());
		bird(ld, 0.25, new B().arm(10, 32, 42).fore(0, 10, -10).hand(0, 6, -10).fan(12, 5));
		bird(ld, 0.55, birdSpread().arm(0, -10, 30));
		bird(ld, 0.8, birdFold());
		ld.key("body", "rotation", 0, 30, 0, 0).key("body", "rotation", 0.45, 10, 0, 0).key("body", "rotation", 0.8, 0, 0, 0);
		legs(ld, 0, 50);
		legs(ld, 0.45, 20);
		legs(ld, 0.8, 0);

		// ---- techniques (additives : jouées par-dessus la locomotion)
		Bb.Anim bb = m.anim("blue_bird_cast", 0.5, "once");     // la grande aile droite balaye vers l'avant
		bird(bb, 0, new B(), new B());
		bird(bb, 0.15, new B().arm(0, -36, 34).fore(0, -12, 0).fan(-4, -2), new B().arm(0, 4, 0));
		bird(bb, 0.27, new B().arm(0, 58, -8).fore(0, 18, 0).hand(0, 12, 0).fan(10, 3), new B().arm(0, -6, 0));
		bird(bb, 0.5, new B(), new B());
		bb.key("neck_1", "rotation", 0, 0, 0, 0).key("neck_1", "rotation", 0.27, -10, -8, 0).key("neck_1", "rotation", 0.5, 0, 0, 0);

		Bb.Anim hg = m.anim("hoo_in_ground", 0.9, "once");
		bird(hg, 0, new B());
		bird(hg, 0.25, new B().arm(0, -30, 40).fan(6, 3));
		bird(hg, 0.5, new B().arm(0, -40, 50).fan(8, 4));
		bird(hg, 0.9, new B());
		hg.key("leg_r", "rotation", 0, 0, 0, 0).key("leg_r", "rotation", 0.25, -40, 0, 0).key("leg_r", "rotation", 0.42, 88, 0, 0)
				.key("leg_r", "rotation", 0.65, 70, 0, 0).key("leg_r", "rotation", 0.9, 0, 0, 0);
		hg.key("body", "rotation", 0, 0, 0, 0).key("body", "rotation", 0.25, -8, 0, 0).key("body", "rotation", 0.45, 18, 0, 0).key("body", "rotation", 0.9, 0, 0, 0);

		Bb.Anim ha = m.anim("hoo_in_air", 0.8, "loop");          // piqué serres en avant
		bird(ha, 0, new B().arm(0, -40, 50).fan(-6, -3));
		bird(ha, 0.4, new B().arm(0, -36, 56).fan(-4, -3));
		bird(ha, 0.8, new B().arm(0, -40, 50).fan(-6, -3));
		legs(ha, 0, 72);
		ha.key("neck_1", "rotation", 0, 14, 0, 0);
		ha.key("tail_1", "rotation", 0, -12, 0, 0);

		Bb.Anim ps = m.anim("phoenix_storm_cast", 1.0, "once");
		bird(ps, 0, new B());
		bird(ps, 0.35, new B().arm(0, -34, 54).fan(8, 4));
		bird(ps, 0.5, new B().arm(0, -44, 62).fan(10, 5));
		bird(ps, 0.62, new B().arm(0, 40, -24).fore(0, 14, -6).fan(14, 5));
		bird(ps, 1.0, new B());
		ps.key("neck_1", "rotation", 0, 0, 0, 0).key("neck_1", "rotation", 0.45, 18, 0, 0).key("neck_1", "rotation", 0.62, -12, 0, 0).key("neck_1", "rotation", 1.0, 0, 0, 0);
		ps.key("jaw", "rotation", 0, 0, 0, 0).key("jaw", "rotation", 0.5, 26, 0, 0).key("jaw", "rotation", 0.8, 0, 0, 0);

		// Ongle : ailes rabattues pendant la ruée, serre droite lancée en avant (doigts ouverts), cou tendu, cri à la
		// lacération ; la serre balaie et les ailes s'ouvrent
		Bb.Anim og = m.anim("ongle", 1.2, "once");
		bird(og, 0, new B());
		bird(og, 0.1, new B().arm(0, -30, 40).fan(6, 3));
		bird(og, 0.22, new B().arm(0, -46, 4).fore(0, -16, -2).hand(0, -14, 0).fan(-10, -4));
		bird(og, 0.78, new B().arm(0, -44, 6).fore(0, -16, -2).hand(0, -14, 0).fan(-10, -4));
		bird(og, 0.9, new B().arm(0, 30, 34).fore(0, 10, -6).fan(12, 5));
		bird(og, 1.2, new B());
		og.key("leg_r", "rotation", 0, 0, 0, 0).key("leg_r", "rotation", 0.1, -30, 0, 0).key("leg_r", "rotation", 0.22, 78, 0, 0)
				.key("leg_r", "rotation", 0.78, 74, 0, 0).key("leg_r", "rotation", 0.9, 46, 18, 0).key("leg_r", "rotation", 1.2, 0, 0, 0);
		og.key("leg_l", "rotation", 0, 0, 0, 0).key("leg_l", "rotation", 0.22, -50, 0, 0).key("leg_l", "rotation", 0.78, -50, 0, 0)
				.key("leg_l", "rotation", 1.2, 0, 0, 0);
		for (String toe : new String[] {"toe_r_0", "toe_r_2"}) {     // doigts écartés : la serre s'ouvre
			double sgn = toe.endsWith("0") ? 1 : -1;
			og.key(toe, "rotation", 0, 0, 0, 0).key(toe, "rotation", 0.22, 0, 16 * sgn, 0).key(toe, "rotation", 0.9, 0, 22 * sgn, 0)
					.key(toe, "rotation", 1.2, 0, 0, 0);
		}
		og.key("neck_1", "rotation", 0, 0, 0, 0).key("neck_1", "rotation", 0.22, -16, 0, 0).key("neck_1", "rotation", 0.9, 8, 0, 0)
				.key("neck_1", "rotation", 1.2, 0, 0, 0);
		og.key("jaw", "rotation", 0, 0, 0, 0).key("jaw", "rotation", 0.84, 0, 0, 0).key("jaw", "rotation", 0.92, 28, 0, 0)
				.key("jaw", "rotation", 1.1, 0, 0, 0);

		Bb.Anim rs = m.anim("regeneration_start", 0.5, "hold");
		bird(rs, 0, new B());
		bird(rs, 0.5, wrap());
		Bb.Anim rl = m.anim("regeneration_loop", 1.2, "loop");
		bird(rl, 0, wrap());
		bird(rl, 0.6, new B().arm(0, 40, -24).fore(0, 26, 0).hand(0, 18, 0));
		bird(rl, 1.2, wrap());
		Bb.Anim re = m.anim("regeneration_end", 0.5, "once");
		bird(re, 0, wrap());
		bird(re, 0.5, new B());

		// ---- transformations : le phénix naît d'un cocon de flammes (états contrôlés, pas d'invisibilité)
		Bb.Anim tf = m.anim("transform_full", 3.0, "hold");
		scale(tf, "phoenix", 0.0, 0.0);
		scale(tf, "phoenix", 1.1, 0.0);
		scale(tf, "phoenix", 1.35, 0.32);
		scale(tf, "phoenix", 1.9, 0.78);
		scale(tf, "phoenix", 2.4, 1.08);
		scale(tf, "phoenix", 2.7, 0.98);
		scale(tf, "phoenix", 3.0, 1.0);
		bird(tf, 0.0, birdFold());
		bird(tf, 1.9, birdFold());
		bird(tf, 2.25, birdSpread().arm(6, 0, 66).fan(10, 5));
		bird(tf, 2.6, birdSpread().arm(-6, 6, -32).fan(8, 4));
		bird(tf, 3.0, new B().arm(8, -22, 40).fore(0, -12, -12).hand(0, -12, -14).fan(-4, -2));
		tf.key("neck_1", "rotation", 0, -30, 0, 0).key("neck_1", "rotation", 1.8, -30, 0, 0).key("neck_1", "rotation", 2.15, 24, 0, 0).key("neck_1", "rotation", 3.0, -10, 0, 0);
		tf.key("head", "rotation", 0, 40, 0, 0).key("head", "rotation", 1.8, 40, 0, 0).key("head", "rotation", 2.15, -24, 0, 0).key("head", "rotation", 3.0, 0, 0, 0);
		tf.key("jaw", "rotation", 0, 0, 0, 0).key("jaw", "rotation", 2.05, 0, 0, 0).key("jaw", "rotation", 2.2, 30, 0, 0).key("jaw", "rotation", 2.5, 30, 0, 0).key("jaw", "rotation", 2.7, 0, 0, 0);
		tf.key("tail_1", "rotation", 0, -30, 0, 0).key("tail_1", "rotation", 1.9, -30, 0, 0).key("tail_1", "rotation", 2.4, 14, 0, 0).key("tail_1", "rotation", 3.0, 10, 0, 0);
		tf.key("body", "rotation", 0, 0, 0, 0).key("body", "rotation", 2.0, 0, 0, 0).key("body", "rotation", 2.4, 30, 0, 0).key("body", "rotation", 3.0, 26, 0, 0);
		legs(tf, 0, 30);
		legs(tf, 3.0, 12);

		for (String name : new String[] {"transform_human", "transform_hybrid"}) {
			// retour : les ailes l'enveloppent puis il se résorbe en flammes (la forme suivante apparaît dans le cocon)
			Bb.Anim th = m.anim(name, 2.0, "hold");
			bird(th, 0, birdGlide());
			bird(th, 0.6, wrap());
			scale(th, "phoenix", 0.0, 1.0);
			scale(th, "phoenix", 0.7, 0.95);
			scale(th, "phoenix", 1.25, 0.35);
			scale(th, "phoenix", 1.5, 0.0);
			th.key("neck_1", "rotation", 0, 0, 0, 0).key("neck_1", "rotation", 0.8, -30, 0, 0);
			th.key("head", "rotation", 0, 0, 0, 0).key("head", "rotation", 0.8, 36, 0, 0);
		}
	}
}
