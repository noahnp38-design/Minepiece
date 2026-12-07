import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import javax.imageio.ImageIO;

/**
 * Magu Magu no Mi (magma d'Akainu) : génère les VRAIS modèles 3D du fruit (fichiers Blockbench .bbmodel, ouvrables et
 * retouchables dans Blockbench 4.x, lus tels quels par le jeu : client/magu/MaguModel), leurs textures pixel art et leurs
 * masques émissifs ANIMÉS, plus les textures des effets (fumée, braises, onde de choc, flaques, fissures de la peau...).
 *
 *   java tools/magu/MakeMaguAssets.java          (depuis la racine du projet ; Bb.java et Render.java à côté)
 *
 * Modèles (assets/minepiece/magu/*.bbmodel) : magma_right_arm, magma_left_arm, dai_funka_fist, inugami_guren_hound,
 * meigo_hand, ryusei_kazan_meteor, magma_puddle, volcanic_fragment.
 * Textures (assets/minepiece/textures/fx/magu/) : &lt;modèle&gt;.png (diffuse, éclairée par le monde : croûte de roche
 * sombre) et &lt;modèle&gt;_glow.png (masque émissif : seules les parties incandescentes, noir ailleurs ; FRAMES images
 * empilées verticalement : le magma circule sous la surface, les fissures pulsent).
 *
 * Construction des volumes : un cœur de magma en fusion (MAGMA / HOT) recouvert de plaques de croûte (ROCK / CRUST)
 * posées avec de petits interstices : entre les plaques, on voit le magma (fissures incandescentes en relief) ; coulures
 * (DRIP) qui pendent, fragments périphériques. Conventions Blockbench : pixels, Y vers le haut, avant vers -Z ; la
 * droite du personnage est +X.
 *
 * Palette imposée : noir volcanique #17100D, rouge très sombre #650C08, rouge incandescent #D52208, orange magma
 * #FF6500, jaune brûlant #FFBC21, jaune presque blanc #FFF2A0.
 */
public class MakeMaguAssets {
	static final int FRAMES = 8;
	static final String MODELS = "src/client/resources/assets/minepiece/magu/";
	static final String TEX = "src/client/resources/assets/minepiece/textures/fx/magu/";
	static final String PREV = "tools/magu/previews/";

	// ------------------------------------------------------------------ palette
	static final int K0 = 0x17100D, K1 = 0x21150F, K2 = 0x2E1C15, K3 = 0x3F261B, K4 = 0x52311F;
	static final int R0 = 0x650C08, R1 = 0x8E1609, R2 = 0xD52208, O = 0xFF6500, Y = 0xFFBC21, W = 0xFFF2A0;

	enum Role { ROCK, CRUST, MAGMA, HOT, DRIP, EYE, TOOTH_DOWN, TOOTH_UP, SEAM, THROAT, BUBBLE }

	static final Map<Bb.Cube, Role> ROLES = new IdentityHashMap<>();
	static Random rng = new Random(1);

	public static void main(String[] args) throws Exception {
		new File(MODELS).mkdirs();
		new File(TEX).mkdirs();
		new File(PREV).mkdirs();
		List<Built> all = new ArrayList<>();
		all.add(build(fist(), 512, 1.0));
		all.add(build(hound(), 512, 1.0));
		all.add(build(arm(true), 128, 2.0));
		all.add(build(arm(false), 128, 2.0));
		all.add(build(meigo(), 128, 2.0));
		all.add(build(meteor(), 256, 1.0));
		all.add(build(puddle(), 128, 1.0));
		all.add(build(fragment(), 64, 1.5));
		for (Built b : all) {
			write(b);
		}
		FxTextures.make(TEX);
		System.out.println("Modèles et textures du Magu Magu no Mi écrits.");
	}

	// ================================================================== outils de construction

	static Bb.Cube box(Bb.Group g, String name, Role r, double x1, double y1, double z1, double x2, double y2, double z2) {
		Bb.Cube c = new Bb.Cube(name, new double[] {Math.min(x1, x2), Math.min(y1, y2), Math.min(z1, z2)},
				new double[] {Math.max(x1, x2), Math.max(y1, y2), Math.max(z1, z2)});
		c.origin = new double[] {(x1 + x2) / 2, (y1 + y2) / 2, (z1 + z2) / 2};
		g.add(c);
		ROLES.put(c, r);
		return c;
	}

	/** Cube tourné autour de son centre (degrés). */
	static Bb.Cube rbox(Bb.Group g, String name, Role r, double x1, double y1, double z1, double x2, double y2, double z2, double rx, double ry,
			double rz) {
		Bb.Cube c = box(g, name, r, x1, y1, z1, x2, y2, z2);
		c.rot = new double[] {rx, ry, rz};
		return c;
	}

	static double rr(double a, double b) {
		return a + rng.nextDouble() * (b - a);
	}

	/**
	 * Recouvre les faces choisies du pavé (x1..z2) de plaques de croûte : grille irrégulière de plaques d'épaisseur variable,
	 * légèrement inclinées, séparées par des interstices (le cœur en fusion se voit entre elles). faces : "nesw ud"
	 * (n = -Z, s = +Z, e = +X, w = -X, u = +Y, d = -Y). cell : taille moyenne d'une plaque ; gap : interstice.
	 */
	static void plates(Bb.Group g, String prefix, String faces, double x1, double y1, double z1, double x2, double y2, double z2, double cell,
			double gap, double thick, Role role, double tilt) {
		plates(g, prefix, faces, x1, y1, z1, x2, y2, z2, cell, gap, thick, role, tilt, 1.0);
	}

	/** tv : variation d'épaisseur des plaques (1 = forte, 0 = plaques toutes égales). */
	static void plates(Bb.Group g, String prefix, String faces, double x1, double y1, double z1, double x2, double y2, double z2, double cell,
			double gap, double thick, Role role, double tilt, double tv) {
		int k = 0;
		for (char f : faces.toCharArray()) {
			// axe normal, axes de la face
			double[] lo = {x1, y1, z1}, hi = {x2, y2, z2};
			int n, a, b;
			boolean pos;
			switch (f) {
				case 'n' -> { n = 2; a = 0; b = 1; pos = false; }
				case 's' -> { n = 2; a = 0; b = 1; pos = true; }
				case 'e' -> { n = 0; a = 2; b = 1; pos = true; }
				case 'w' -> { n = 0; a = 2; b = 1; pos = false; }
				case 'u' -> { n = 1; a = 0; b = 2; pos = true; }
				default -> { n = 1; a = 0; b = 2; pos = false; }
			}
			double la = hi[a] - lo[a], lb = hi[b] - lo[b];
			int na = Math.max(1, (int) Math.round(la / cell)), nb = Math.max(1, (int) Math.round(lb / cell));
			// coupes propres à chaque rangée (appareil décalé) : les joints ne forment pas une grille continue
			double[] ca = cuts(lo[a], hi[a], na);
			for (int i = 0; i < na; i++) {
				double[] cb = cuts(lo[b], hi[b], nb);
				for (int j = 0; j < nb; j++) {
					if (rng.nextDouble() < 0.03) {
						continue;   // plaque manquante : une zone de magma à nu
					}
					double t = thick * rr(1 - 0.4 * tv, 1 + 0.35 * tv);
					double[] p1 = new double[3], p2 = new double[3];
					// joints irréguliers : certaines plaques se touchent presque, d'autres laissent voir le magma
					double g1 = gap * rr(0.1, 1.2), g2 = gap * rr(0.1, 1.2), g3 = gap * rr(0.1, 1.2), g4 = gap * rr(0.1, 1.2);
					double ja = cell * 0.12;   // bords décalés d'une plaque à l'autre : les joints de l'autre sens ne s'alignent pas non plus
					p1[a] = ca[i] + g1 / 2 + (i > 0 ? rr(-ja, ja) : 0);
					p2[a] = ca[i + 1] - g2 / 2 + (i < na - 1 ? rr(-ja, ja) : 0);
					p1[b] = cb[j] + g3 / 2;
					p2[b] = cb[j + 1] - g4 / 2;
					double base = pos ? hi[n] : lo[n];
					double sink = t * 0.35;   // la plaque est à moitié enfoncée dans le cœur
					p1[n] = pos ? base - sink : base + sink - t;
					p2[n] = pos ? base - sink + t : base + sink;
					if (p2[a] - p1[a] < 0.8 || p2[b] - p1[b] < 0.8) {
						continue;
					}
					Role r = role;
					if (role == Role.ROCK && rng.nextDouble() < 0.3) {
						r = Role.CRUST;
					}
					double tl = tilt * 0.4;   // plaques peu inclinées : la silhouette reste lisible
					double rx = rr(-tl, tl), ry = rr(-tl, tl), rz = rr(-tl, tl);
					rx = n == 0 ? rx * 0.3 : rx;
					rbox(g, prefix + "_" + f + (k++), r, p1[0], p1[1], p1[2], p2[0], p2[1], p2[2], rx, ry, rz);
				}
			}
		}
	}

	static double[] cuts(double lo, double hi, int n) {
		double[] c = new double[n + 1];
		c[0] = lo;
		c[n] = hi;
		for (int i = 1; i < n; i++) {
			c[i] = lo + (hi - lo) * (i + rr(-0.28, 0.28)) / n;
		}
		return c;
	}

	// ================================================================== modèles
	/**
	 * Dai Funka : poing de magma géant (droit, paume vers le bas, -Z en avant), ~4 blocs de large (64 px) ; le jeu le
	 * grossit encore en vol (≈ 6 blocs). Lecture d'un vrai poing : rangée de quatre jointures sur l'arête avant-haut,
	 * quatre phalanges verticales qui forment la face de frappe (séparées par des rainures de magma), phalanges repliées
	 * dessous, pouce qui croise devant l'index et le majeur (côté -X), dos de la main avec ses masses de roche, poignet qui
	 * s'étire vers l'arrière et rejoint l'avant-bras. Matière en couches : noyau incandescent (HOT), croûte de plaques
	 * sombres posées avec des joints (le noyau brille entre elles), rigoles de lave sur le dos de la main, coulures
	 * latérales, fragments qui orbitent.
	 */
	static Bb.Model fist() {
		rng = new Random(0xDA1F);
		Bb.Model m = new Bb.Model("dai_funka_fist", 512, 512);
		Bb.Group root = m.root.group("root", 0, 0, 0);
		// --- poignet : colonne de magma qui traîne vers l'arrière et rejoint l'avant-bras
		Bb.Group wrist = root.group("wrist", 0, 0, 20);
		box(wrist, "wrist_core", Role.HOT, -15, -13, 15, 15, 11, 46);
		shell(wrist, "wrist_plate", "uewd", -15, -13, 15, 15, 11, 46, 10, 1.5, 3.0, Role.ROCK);
		box(wrist, "wrist_tail", Role.MAGMA, -10, -9, 44, 10, 7, 58);
		shell(wrist, "wrist_tail_plate", "uewd", -10, -9, 44, 10, 7, 58, 7, 1.6, 2.0, Role.CRUST);
		// --- main : noyau incandescent, croûte de grandes plaques (dos, côtés, paume)
		Bb.Group palm = root.group("palm", 0, 0, 0);
		box(palm, "palm_core", Role.HOT, -27, -16, -28, 27, 14, 17);
		shell(palm, "palm_back", "u", -27, -16, -24, 27, 14, 17, 18, 1.6, 3.6, Role.ROCK);
		shell(palm, "palm_side", "ew", -27, -16, -24, 27, 14, 17, 15, 1.4, 3.2, Role.ROCK);
		shell(palm, "palm_under", "d", -27, -16, -12, 27, 14, 17, 16, 1.4, 2.8, Role.CRUST);
		// --- masses de roche volcanique sur le dos de la main (plus basses que les jointures)
		Bb.Group masses = root.group("masses", 0, 16, 4);
		rbox(masses, "mass_0", Role.ROCK, -25, 14, -4, -13, 20, 10, 3, 8, -5);
		rbox(masses, "mass_1", Role.CRUST, 12, 14, -10, 25, 19, 1, -3, -6, 4);
		rbox(masses, "mass_2", Role.ROCK, -3, 14, 4, 10, 21, 15, 5, 3, 3);
		rbox(masses, "mass_3", Role.CRUST, 14, 14, 6, 24, 18, 16, 0, 12, -3);
		// --- rigoles de lave : coulent des jointures vers le poignet, sur la croûte
		Bb.Group rivers = root.group("rivers", 0, 16, 0);
		double[] rx = {-8.5, 4.0, 22.5};
		for (int i = 0; i < rx.length; i++) {
			for (int j = 0; j < 5; j++) {
				double z0 = -21 + j * 8, x0 = rx[i] + Math.sin(j * 1.9 + i * 2.3) * 1.6;
				rbox(rivers, "river_" + i + "_" + j, Role.MAGMA, x0 - 1.5, 15.6, z0, x0 + 1.5, 17.0, z0 + 8.6, 0, Math.sin(j * 1.3 + i) * 9, 0);
			}
			for (int j = 0; j < 3; j++) {
				double z0 = 18 + j * 9, x0 = rx[i] * 0.55 + Math.sin(j * 2.1 + i) * 1.2;
				rbox(rivers, "river_" + i + "_w" + j, Role.MAGMA, x0 - 1.3, 12.4, z0, x0 + 1.3, 13.6, z0 + 9.4, 0, Math.sin(j * 1.7 + i) * 8, 0);
			}
		}
		// --- doigts : jointure (tête de la phalange, sur l'arête avant-haut), phalange verticale (face de frappe),
		//     phalange repliée sous le poing ; une rainure de magma entre deux doigts
		double[][] fg = {{-20.0, 13.0, 0, 1.0}, {-6.5, 13.6, 1.6, 1.0}, {7.0, 13.0, 0.6, 1.0}, {20.0, 11.4, -2.4, 0.86}};   // x, largeur, avancée, taille
		String[] names = {"finger_index", "finger_middle", "finger_ring", "finger_pinky"};
		for (int i = 0; i < 4; i++) {
			double cx = fg[i][0], hw = fg[i][1] / 2 - 0.7, f = fg[i][2], s = fg[i][3];
			Bb.Group g = root.group(names[i], cx, 10, -24);
			rounded(g, names[i] + "_knuckle", Role.ROCK, cx - hw - 0.3, 8 * s, -37 - f, cx + hw + 0.3, 24 * s, -18, 4.5, rr(-3, 3), 0, rr(-2, 2));
			rounded(g, names[i] + "_front", Role.ROCK, cx - hw + 0.5, -13 * s, -38 - f, cx + hw - 0.5, 12 * s, -25, 3.0, rr(-2, 2), 0, rr(-1.5, 1.5));
			rounded(g, names[i] + "_under", Role.CRUST, cx - hw + 0.6, -21 * s, -37 - f, cx + hw - 0.6, -10 * s, -14, 2.6, rr(-3, 3), 0, 0);
			box(g, names[i] + "_nail_glow", Role.SEAM, cx - hw + 2.6, -20.5 * s, -37.6 - f, cx + hw - 2.6, -17.5 * s, -36.4 - f);
		}
		Bb.Group grooves = root.group("grooves", 0, 0, -30);
		for (int i = 0; i < 3; i++) {
			double gx = (fg[i][0] + fg[i][1] / 2 + fg[i + 1][0] - fg[i + 1][1] / 2) / 2;
			box(grooves, "groove_" + i, Role.MAGMA, gx - 1.4, -18, -34, gx + 1.4, 17, -14);   // en retrait : un trait de lave, pas une barre
		}
		// --- pouce : part du flanc -X de la main et croise devant les phalanges de l'index et du majeur
		Bb.Group thumb = root.group("thumb", -27, -6, -14);
		box(thumb, "thumb_core", Role.HOT, -33, -15, -38, -25, -5, -4);
		rounded(thumb, "thumb_base", Role.ROCK, -36, -17, -32, -23, 1, 0, 3.0, 0, -8, 4);
		rounded(thumb, "thumb_tip", Role.ROCK, -34, -17, -49, -3, -4, -38, 3.2, 0, 6, -3);
		box(thumb, "thumb_nail", Role.CRUST, -11, -14.5, -50.2, -3.5, -6.5, -48.6);
		box(thumb, "thumb_seam", Role.SEAM, -33.5, -14, -41, -25.5, -6, -33);
		// --- coulures : sous la paume, sous les doigts et sur les flancs
		Bb.Group drips = root.group("drips", 0, -16, 0);
		double[][] dp = {{-14, -4, 3.2, 9}, {-2, 8, 2.6, 12}, {9, -8, 3.2, 7}, {17, 6, 2.4, 10}, {-7, 26, 2.8, 9}, {6, 34, 2.2, 8},
				{-28.5, -2, 2.6, 11}, {28.5, 6, 2.6, 13}, {-28.5, 12, 2.2, 8}, {28.5, -10, 2.2, 9}};
		for (int i = 0; i < dp.length; i++) {
			boolean side = Math.abs(dp[i][0]) > 27;
			double top = side ? -4 : -16;
			Bb.Group d = drips.group("drip_" + (i + 1), dp[i][0], top, dp[i][1]);
			double w = dp[i][2], len = dp[i][3];
			box(d, "drip_" + (i + 1) + "_a", Role.DRIP, dp[i][0] - w / 2, top - len * 0.6, dp[i][1] - w / 2, dp[i][0] + w / 2, top + 1, dp[i][1] + w / 2);
			box(d, "drip_" + (i + 1) + "_b", Role.DRIP, dp[i][0] - w / 3, top - len, dp[i][1] - w / 3, dp[i][0] + w / 3, top - len * 0.55, dp[i][1] + w / 3);
			box(d, "drip_" + (i + 1) + "_bulb", Role.HOT, dp[i][0] - w * 0.42, top - len - 1.6, dp[i][1] - w * 0.42, dp[i][0] + w * 0.42, top - len + 0.4,
					dp[i][1] + w * 0.42);
		}
		// --- fragments périphériques (orbitent autour du poing, se détachent à l'impact)
		Bb.Group frags = root.group("fragments", 0, 0, 0);
		double[][] fp = {{-36, 16, -4}, {33, 18, 4}, {-34, -8, 22}, {34, -6, 16}, {4, 32, 14}, {-14, -28, 8}, {20, 28, -14}, {-38, 4, -26},
				{12, -27, -22}, {-6, 30, 30}};
		for (int i = 0; i < fp.length; i++) {
			Bb.Group fr = frags.group("frag_" + (i + 1), fp[i][0], fp[i][1], fp[i][2]);
			double s = rr(2.4, 4.2);
			rbox(fr, "frag_" + (i + 1) + "_rock", i % 3 == 0 ? Role.CRUST : Role.ROCK, fp[i][0] - s, fp[i][1] - s * 0.8, fp[i][2] - s, fp[i][0] + s,
					fp[i][1] + s * 0.8, fp[i][2] + s, rr(-40, 40), rr(-40, 40), rr(-40, 40));
			box(fr, "frag_" + (i + 1) + "_glow", Role.SEAM, fp[i][0] - s * 0.5, fp[i][1] - s * 0.85, fp[i][2] - s * 0.5, fp[i][0] + s * 0.5, fp[i][1] - s * 0.7,
					fp[i][2] + s * 0.5);
		}

		// ---- animations
		// formation : les blocs de magma arrivent de tous côtés et fusionnent (0,5 s)
		Bb.Anim form = m.anim("form", 0.5, "once");
		String[] parts = {"wrist", "palm", "masses", "rivers", "grooves", "finger_index", "finger_middle", "finger_ring", "finger_pinky", "thumb", "drips"};
		for (int i = 0; i < parts.length; i++) {
			double d0 = 0.035 * i;
			double ox = rr(-30, 30), oy = rr(-16, 26), oz = rr(-6, 36);
			form.key(parts[i], "position", 0, ox, oy, oz, "linear");
			form.key(parts[i], "position", d0, ox, oy, oz, "linear");
			form.key(parts[i], "position", 0.3 + d0 * 0.5, ox * 0.08, oy * 0.08, oz * 0.08, "catmullrom");
			form.key(parts[i], "position", 0.5, 0, 0, 0, "catmullrom");
			form.key(parts[i], "scale", 0, 0.15, 0.15, 0.15, "linear");
			form.key(parts[i], "scale", 0.32 + d0 * 0.4, 0.9, 0.9, 0.9, "catmullrom");
			form.key(parts[i], "scale", 0.5, 1, 1, 1, "catmullrom");
			form.key(parts[i], "rotation", 0, rr(-40, 40), rr(-40, 40), rr(-40, 40), "linear");
			form.key(parts[i], "rotation", 0.5, 0, 0, 0, "catmullrom");
		}
		for (int i = 0; i < fp.length; i++) {
			form.key("frag_" + (i + 1), "position", 0, fp[i][0] * 1.6, fp[i][1] * 1.2, fp[i][2] * 1.5, "linear");
			form.key("frag_" + (i + 1), "position", 0.5, 0, 0, 0, "catmullrom");
		}
		// vol : vibration interne, fragments qui tournent, coulures qui s'étirent (boucle 0,6 s)
		Bb.Anim idle = m.anim("idle", 0.6, "loop");
		for (int i = 0; i < parts.length; i++) {
			double a = 0.3 + 0.12 * (i % 3);
			idle.key(parts[i], "position", 0, 0, 0, 0);
			idle.key(parts[i], "position", 0.15, rr(-a, a), rr(-a, a), rr(-a, a));
			idle.key(parts[i], "position", 0.3, rr(-a, a), rr(-a, a), rr(-a, a));
			idle.key(parts[i], "position", 0.45, rr(-a, a), rr(-a, a), rr(-a, a));
			idle.key(parts[i], "position", 0.6, 0, 0, 0);
		}
		for (int i = 0; i < fp.length; i++) {
			String b = "frag_" + (i + 1);
			idle.key(b, "rotation", 0, 0, 0, 0);
			idle.key(b, "rotation", 0.3, rr(-60, 60), rr(90, 180), rr(-30, 30));
			idle.key(b, "rotation", 0.6, 0, 360 * (i % 2 == 0 ? 1 : -1), 0);
			idle.key(b, "position", 0, 0, 0, 0);
			idle.key(b, "position", 0.3, rr(-2.5, 2.5), rr(-2.5, 2.5), rr(-2.5, 2.5));
			idle.key(b, "position", 0.6, 0, 0, 0);
		}
		for (int i = 0; i < dp.length; i++) {
			String b = "drip_" + (i + 1);
			double ph = (i % 3) * 0.1;
			idle.key(b, "scale", 0, 1, 1, 1);
			idle.key(b, "scale", 0.2 + ph, 1.0, 1.35, 1.0);
			idle.key(b, "scale", 0.6, 1, 1, 1);
		}
		// impact : le poing se fissure, les doigts, le pouce et les masses s'écartent en tournant (0,25 s)
		Bb.Anim crack = m.anim("shatter", 0.25, "hold");
		for (int i = 0; i < parts.length; i++) {
			double[] c = centerOf(m, parts[i]);
			double len = Math.max(1, Math.sqrt(c[0] * c[0] + c[1] * c[1] + c[2] * c[2]));
			double push = parts[i].startsWith("finger") || parts[i].equals("thumb") ? 11 : 7;
			crack.key(parts[i], "position", 0, 0, 0, 0, "linear");
			crack.key(parts[i], "position", 0.25, c[0] / len * push, c[1] / len * push + 1.5, c[2] / len * push, "linear");
			crack.key(parts[i], "rotation", 0, 0, 0, 0, "linear");
			crack.key(parts[i], "rotation", 0.25, rr(-22, 22), rr(-22, 22), rr(-22, 22), "linear");
		}
		return m;
	}

	/** Pavé aux arêtes chanfreinées (trois pavés croisés de même centre) : volume arrondi, tourné d'un bloc. */
	static void rounded(Bb.Group g, String name, Role r, double x1, double y1, double z1, double x2, double y2, double z2, double b, double rx, double ry,
			double rz) {
		b = Math.min(b, Math.min(x2 - x1, Math.min(y2 - y1, z2 - z1)) * 0.3);
		for (Bb.Cube c : new Bb.Cube[] {box(g, name + "_x", r, x1, y1 + b, z1 + b, x2, y2 - b, z2 - b), box(g, name + "_y", r, x1 + b, y1, z1 + b, x2 - b, y2, z2 - b),
				box(g, name + "_z", r, x1 + b, y1 + b, z1, x2 - b, y2 - b, z2)}) {
			c.rot = new double[] {rx, ry, rz};
		}
	}

	static void rounded(Bb.Group g, String name, Role r, double x1, double y1, double z1, double x2, double y2, double z2, double b) {
		rounded(g, name, r, x1, y1, z1, x2, y2, z2, b, 0, 0, 0);
	}

	/** Croûte régulière (plaques peu inclinées, d'épaisseur presque égale) : la silhouette du volume reste nette. */
	static void shell(Bb.Group g, String prefix, String faces, double x1, double y1, double z1, double x2, double y2, double z2, double cell, double gap,
			double thick, Role role) {
		plates(g, prefix, faces, x1, y1, z1, x2, y2, z2, cell, gap, thick, role, 3.0, 0.35);
	}

	/** Centre approximatif d'un os (moyenne des centres de ses cubes). */
	static double[] centerOf(Bb.Model m, String bone) {
		Bb.Group g = m.find(bone);
		double[] s = new double[3];
		int n = 0;
		for (Object o : g.children) {
			if (o instanceof Bb.Cube c) {
				for (int k = 0; k < 3; k++) s[k] += (c.from[k] + c.to[k]) / 2;
				n++;
			}
		}
		if (n == 0) return g.origin.clone();
		for (int k = 0; k < 3; k++) s[k] /= n;
		return s;
	}

	/**
	 * Inugami Guren : tête de chien démoniaque en magma vivant (pas un loup : crâne large et anguleux, pommettes saillantes,
	 * arcades froncées qui écrasent des yeux jaunes brûlants, gros museau retroussé sur des crocs longs et irréguliers).
	 * ~3 blocs de haut (oreilles comprises), le jeu la grossit en vol (≈ 4,5 blocs). Mâchoire inférieure articulée à la
	 * charnière, gorge incandescente, bave de lave qui pend des crocs, oreilles angulaires couchées en arrière, crinière de
	 * pointes, nuque de magma puis longue traînée en trois os qui la relie d'abord au bras. Os : root, head, upper_jaw,
	 * lower_jaw, left_ear, right_ear, mane, magma_neck, trail_01, trail_02, trail_03.
	 */
	static Bb.Model hound() {
		rng = new Random(0x1D06);
		Bb.Model m = new Bb.Model("inugami_guren_hound", 512, 512);
		Bb.Group root = m.root.group("root", 0, 0, 0);
		Bb.Group head = root.group("head", 0, 6, 6);
		// --- crâne : large, bombé, croûte de grandes plaques sur un noyau en fusion
		box(head, "skull_core", Role.MAGMA, -15, -3, -8, 15, 19, 22);
		shell(head, "skull_plate", "uew", -15, -3, -8, 15, 19, 22, 12, 1.6, 3.4, Role.ROCK);
		rounded(head, "crown", Role.ROCK, -11, 19, -4, 11, 24, 18, 3.0);
		rbox(head, "crown_ridge", Role.CRUST, -2.5, 23, -6, 2.5, 27, 16, 6, 0, 0);
		// --- arcades froncées (pointe intérieure plus basse : regard furieux)
		rbox(head, "brow_right", Role.ROCK, 1.5, 13, -14, 17, 19, -3, 4, 0, 15);
		rbox(head, "brow_left", Role.ROCK, -17, 13, -14, -1.5, 19, -3, 4, 0, -15);
		rbox(head, "brow_spike_right", Role.CRUST, 13, 16, -10, 20, 20, -2, 0, -18, 24);
		rbox(head, "brow_spike_left", Role.CRUST, -20, 16, -10, -13, 20, -2, 0, 18, -24);
		box(head, "brow_bridge", Role.CRUST, -3, 9, -14, 3, 15, -6);
		// --- yeux : fentes jaunes très lumineuses, inclinées, dans des orbites qui rougeoient
		rbox(head, "socket_right", Role.SEAM, 3, 8.4, -11.6, 14.5, 14.2, -6, 0, 0, 12);
		rbox(head, "socket_left", Role.SEAM, -14.5, 8.4, -11.6, -3, 14.2, -6, 0, 0, -12);
		rbox(head, "eye_right", Role.EYE, 4, 9.4, -12.6, 13.5, 13.0, -9, 0, 0, 12);
		rbox(head, "eye_left", Role.EYE, -13.5, 9.4, -12.6, -4, 13.0, -9, 0, 0, -12);
		// --- pommettes saillantes (largeur démoniaque) et joues hérissées
		rounded(head, "cheek_right", Role.ROCK, 13, -6, -10, 23, 10, 10, 2.6, 0, -12, 8);
		rounded(head, "cheek_left", Role.ROCK, -23, -6, -10, -13, 10, 10, 2.6, 0, 12, -8);
		rbox(head, "cheek_spike_right", Role.CRUST, 20, -4, 0, 28, 1, 9, 0, -28, 12);
		rbox(head, "cheek_spike_left", Role.CRUST, -28, -4, 0, -20, 1, 9, 0, 28, -12);
		rbox(head, "cheek_spike_right_b", Role.ROCK, 19, 2, 2, 25, 6, 10, 0, -22, 26);
		rbox(head, "cheek_spike_left_b", Role.ROCK, -25, 2, 2, -19, 6, 10, 0, 22, -26);
		// gorge : magma très chaud au fond de la gueule
		box(head, "throat", Role.THROAT, -9, -6, -10, 9, 5, -3);
		// --- crinière : pointes de roche couchées vers l'arrière sur la nuque
		Bb.Group mane = head.group("mane", 0, 20, 14);
		for (int i = 0; i < 7; i++) {
			double x = -12 + i * 4, h = 7 + (3 - Math.abs(i - 3)) * 2.6;
			rbox(mane, "mane_" + i, i % 2 == 0 ? Role.ROCK : Role.CRUST, x - 2, 16, 8 + Math.abs(i - 3) * 1.2, x + 2, 16 + h, 14 + Math.abs(i - 3) * 1.2,
					-42 - rr(0, 10), rr(-6, 6), x * 1.4);
			box(mane, "mane_glow_" + i, Role.SEAM, x - 1, 16, 10 + Math.abs(i - 3), x + 1, 17.6, 12.5 + Math.abs(i - 3));
		}
		// --- mâchoire supérieure : gros museau, babines retroussées, truffe, crocs
		Bb.Group up = head.group("upper_jaw", 0, 4, -6);
		box(up, "snout_core", Role.MAGMA, -10, -3, -40, 10, 8, -6);
		rounded(up, "snout_bridge", Role.ROCK, -9, 4, -42, 9, 12, -6, 2.8, -4, 0, 0);
		shell(up, "snout_side", "ew", -10, -3, -40, 10, 8, -8, 9, 1.3, 2.4, Role.ROCK);
		rbox(up, "snout_ridge", Role.CRUST, -3, 11, -36, 3, 14, -10, -6, 0, 0);
		// rides du museau (grognement) : bourrelets sur le dessus
		for (int i = 0; i < 3; i++) {
			rbox(up, "snarl_" + i, Role.CRUST, -8 + i * 0.6, 10.5, -30 + i * 5, 8 - i * 0.6, 13, -28 + i * 5, -10, 0, 0);
		}
		rounded(up, "nose", Role.ROCK, -7, 4, -47, 7, 13, -39, 2.4);
		box(up, "nostril_right", Role.SEAM, 1.2, 6.5, -47.6, 4.6, 9.5, -46.4);
		box(up, "nostril_left", Role.SEAM, -4.6, 6.5, -47.6, -1.2, 9.5, -46.4);
		// babines retroussées : la lave brille au bord de la gueule
		rbox(up, "lip_right", Role.CRUST, 8.5, -5, -40, 12.5, 2, -8, 0, 0, -6);
		rbox(up, "lip_left", Role.CRUST, -12.5, -5, -40, -8.5, 2, -8, 0, 0, 6);
		box(up, "lip_glow_right", Role.SEAM, 8, -5.6, -38, 10, -4.2, -10);
		box(up, "lip_glow_left", Role.SEAM, -10, -5.6, -38, -8, -4.2, -10);
		box(up, "palate", Role.THROAT, -8.5, -3.4, -39, 8.5, -2, -8);
		// crocs du haut : canines très longues aux coins, dents irrégulières sur les côtés, incisives
		double[][] ut = {{-7.5, -37, 3.8, 14}, {7.5, -37, 3.8, 15}, {-8.6, -31, 2.4, 7}, {8.6, -30, 2.6, 9}, {-8.6, -25, 2.2, 5}, {8.6, -24, 2.0, 6},
				{-8.6, -19, 2.4, 8}, {8.6, -18, 2.2, 5}, {-8.4, -13, 2.0, 4}, {8.4, -13, 2.0, 4.5}, {-3.6, -39.5, 2.0, 5}, {0, -40, 2.0, 4},
				{3.6, -39.5, 2.0, 5.5}};
		for (int i = 0; i < ut.length; i++) {
			double w = ut[i][2], len = ut[i][3];
			rbox(up, "tooth_up_" + i, Role.TOOTH_DOWN, ut[i][0] - w / 2, -3 - len, ut[i][1] - w / 2, ut[i][0] + w / 2, -2.5, ut[i][1] + w / 2, rr(-8, 4), 0,
					ut[i][0] > 0 ? rr(-8, -2) : rr(2, 8));
		}
		// bave de lave qui pend des canines
		box(up, "drool_right", Role.DRIP, 6.8, -24, -36.6, 8.2, -16, -35.4);
		box(up, "drool_left", Role.DRIP, -8.0, -21, -36.4, -6.8, -16, -35.4);
		// --- mâchoire inférieure (articulée à la charnière, sous les pommettes)
		Bb.Group lo = head.group("lower_jaw", 0, -4, -2);
		box(lo, "jaw_core", Role.MAGMA, -9, -13, -36, 9, -5, -4);
		shell(lo, "jaw_plate", "dew", -9, -13, -36, 9, -5, -4, 9, 1.3, 2.6, Role.ROCK);
		rounded(lo, "chin", Role.ROCK, -7.5, -16, -40, 7.5, -8, -29, 2.4);
		rbox(lo, "jaw_spike_right", Role.CRUST, 8, -14, -18, 13, -9, -6, 0, -14, -10);
		rbox(lo, "jaw_spike_left", Role.CRUST, -13, -14, -18, -8, -9, -6, 0, 14, 10);
		box(lo, "tongue", Role.HOT, -5.5, -6, -31, 5.5, -4.6, -6);
		double[][] lt = {{-6.8, -34, 3.2, 10}, {6.8, -34, 3.2, 11}, {-7.6, -27, 2.2, 5}, {7.6, -26, 2.4, 6.5}, {-7.6, -20, 2.0, 4}, {7.6, -19, 2.2, 5},
				{-7.4, -13, 1.8, 3.5}, {7.4, -13, 1.8, 3.5}, {-2.8, -37.5, 1.8, 4}, {2.8, -37.5, 1.8, 3.5}};
		for (int i = 0; i < lt.length; i++) {
			double w = lt[i][2], len = lt[i][3];
			rbox(lo, "tooth_low_" + i, Role.TOOTH_UP, lt[i][0] - w / 2, -5.5, lt[i][1] - w / 2, lt[i][0] + w / 2, -5 + len, lt[i][1] + w / 2, rr(-4, 8), 0,
					lt[i][0] > 0 ? rr(2, 8) : rr(-8, -2));
		}
		box(lo, "jaw_drip", Role.DRIP, -1.2, -24, -35, 1.2, -15, -32.6);
		// --- oreilles angulaires : grandes, pointues, couchées en arrière et écartées
		for (int side = 0; side < 2; side++) {
			double sx = side == 0 ? 1 : -1;
			String n = side == 0 ? "right_ear" : "left_ear";
			Bb.Group ear = head.group(n, 10 * sx, 18, 8);
			rbox(ear, n + "_base", Role.ROCK, 10 * sx - 6, 17, 3, 10 * sx + 6, 27, 14, -20, 0, -14 * sx);
			rbox(ear, n + "_mid", Role.CRUST, 11 * sx - 4.5, 25, 6, 11 * sx + 4.5, 35, 14, -28, 0, -18 * sx);
			rbox(ear, n + "_tip", Role.ROCK, 12 * sx - 2.6, 33, 9, 12 * sx + 2.6, 44, 14, -36, 0, -22 * sx);
			rbox(ear, n + "_inner", Role.SEAM, 10.5 * sx - 2.4, 19, 2.2, 10.5 * sx + 2.4, 32, 3.6, -24, 0, -16 * sx);
		}
		// --- nuque de magma et longue traînée (relie la tête au bras au départ)
		Bb.Group neck = root.group("magma_neck", 0, 4, 22);
		box(neck, "neck_core", Role.MAGMA, -13, -9, 18, 13, 16, 40);
		shell(neck, "neck_plate", "uewd", -13, -9, 18, 13, 16, 40, 9, 2.0, 3.2, Role.ROCK);
		double[][] tr = {{38, 56, 10, 9}, {54, 72, 7.5, 6.5}, {70, 88, 5, 4.2}};
		Bb.Group parent = neck;
		for (int i = 0; i < 3; i++) {
			String n = "trail_0" + (i + 1);
			Bb.Group t = parent.group(n, 0, 3 - i, tr[i][0]);
			double w = tr[i][2], h = tr[i][3], yc = 3 - i;
			box(t, n + "_core", i == 2 ? Role.HOT : Role.MAGMA, -w, yc - h, tr[i][0], w, yc + h, tr[i][1]);
			plates(t, n + "_plate", "uewd", -w, yc - h, tr[i][0], w, yc + h, tr[i][1], 7, 1.8, 2.2, Role.CRUST, 10, 0.6);
			box(t, n + "_drip", Role.DRIP, -1.4 + i, yc - h - 6 + i, tr[i][0] + 4, 1.4 + i, yc - h + 0.5, tr[i][0] + 7);
			parent = t;
		}

		// ---- animations
		Bb.Anim open = m.anim("jaw_open", 0.4, "hold");
		open.key("lower_jaw", "rotation", 0, 0, 0, 0);
		open.key("lower_jaw", "rotation", 0.4, 42, 0, 0);
		open.key("upper_jaw", "rotation", 0, 0, 0, 0);
		open.key("upper_jaw", "rotation", 0.4, -14, 0, 0);
		open.key("right_ear", "rotation", 0, 0, 0, 0);
		open.key("right_ear", "rotation", 0.4, -14, 0, 0);
		open.key("left_ear", "rotation", 0, 0, 0, 0);
		open.key("left_ear", "rotation", 0.4, -14, 0, 0);
		Bb.Anim bite = m.anim("bite", 0.12, "hold");
		bite.key("lower_jaw", "rotation", 0, 42, 0, 0, "linear");
		bite.key("lower_jaw", "rotation", 0.12, -3, 0, 0, "linear");
		bite.key("upper_jaw", "rotation", 0, -14, 0, 0, "linear");
		bite.key("upper_jaw", "rotation", 0.12, 3, 0, 0, "linear");
		Bb.Anim fly = m.anim("fly", 0.8, "loop");
		fly.key("head", "rotation", 0, 0, 0, 0);
		fly.key("head", "rotation", 0.2, -4, 6, 3);
		fly.key("head", "rotation", 0.4, 2, 0, 0);
		fly.key("head", "rotation", 0.6, -4, -6, -3);
		fly.key("head", "rotation", 0.8, 0, 0, 0);
		for (String e : new String[] {"right_ear", "left_ear"}) {
			double s = e.startsWith("right") ? 1 : -1;
			fly.key(e, "rotation", 0, 0, 0, 0);
			fly.key(e, "rotation", 0.4, -12, 0, 6 * s);
			fly.key(e, "rotation", 0.8, 0, 0, 0);
		}
		for (int i = 0; i < 3; i++) {
			String n = "trail_0" + (i + 1);
			double a = 8 + i * 6;
			fly.key(n, "rotation", 0, 0, 0, 0);
			fly.key(n, "rotation", 0.2, 4, a, 0);
			fly.key(n, "rotation", 0.4, 0, 0, 0);
			fly.key(n, "rotation", 0.6, -4, -a, 0);
			fly.key(n, "rotation", 0.8, 0, 0, 0);
		}
		fly.key("magma_neck", "scale", 0, 1, 1, 1);
		fly.key("magma_neck", "scale", 0.4, 1.07, 1.07, 1.07);
		fly.key("magma_neck", "scale", 0.8, 1, 1, 1);
		fly.key("mane", "rotation", 0, 0, 0, 0);
		fly.key("mane", "rotation", 0.4, -9, 0, 0);
		fly.key("mane", "rotation", 0.8, 0, 0, 0);
		// formation : la tête émerge du magma du bras (elle gonfle, le museau s'allonge, les oreilles poussent)
		Bb.Anim formH = m.anim("form", 0.3, "once");
		formH.key("head", "scale", 0, 0.25, 0.25, 0.25, "linear");
		formH.key("head", "scale", 0.3, 1, 1, 1, "catmullrom");
		formH.key("upper_jaw", "position", 0, 0, -2, 10, "linear");
		formH.key("upper_jaw", "position", 0.3, 0, 0, 0, "catmullrom");
		formH.key("lower_jaw", "position", 0, 0, 2, 10, "linear");
		formH.key("lower_jaw", "position", 0.3, 0, 0, 0, "catmullrom");
		formH.key("right_ear", "scale", 0, 0.1, 0.1, 0.1, "linear");
		formH.key("right_ear", "scale", 0.3, 1, 1, 1, "catmullrom");
		formH.key("left_ear", "scale", 0, 0.1, 0.1, 0.1, "linear");
		formH.key("left_ear", "scale", 0.3, 1, 1, 1, "catmullrom");
		formH.key("mane", "scale", 0, 0.1, 0.1, 0.1, "linear");
		formH.key("mane", "scale", 0.3, 1, 1, 1, "catmullrom");
		return m;
	}

	/**
	 * Bras de magma (droit ou gauche) : recouvre le bras du joueur, pivot = épaule (0, 0, 0), le bras pend vers -Y (haut du
	 * bras à +2, coude à -4, bas à -10 ; bras droit centré en x = +1, gauche en x = -1, comme le modèle du jeu). Os du bas
	 * vers le haut (la transformation progresse de la main vers l'épaule) : hand, wrist, forearm_low, forearm_high (enfants
	 * de « lower », qui suit l'avant-bras), elbow, upper_low, upper_high, shoulder (enfants de « upper »).
	 */
	static Bb.Model arm(boolean right) {
		rng = new Random(right ? 0xA4E1 : 0xA4E2);
		String name = right ? "magma_right_arm" : "magma_left_arm";
		Bb.Model m = new Bb.Model(name, 128, 128);
		double c = right ? 1 : -1;   // centre du bras en x
		double s = right ? 1 : -1;   // côté extérieur
		Bb.Group upper = m.root.group("upper", 0, 0, 0);
		Bb.Group sh = upper.group("shoulder", c, 2, 0);
		box(sh, "shoulder_core", Role.MAGMA, c - 2.4, -0.5, -2.4, c + 2.4, 2.9, 2.4);
		rbox(sh, "shoulder_cap", Role.ROCK, c - 1.5 + s * 1.2, 1.5, -2.9, c + 1.5 + s * 1.6, 3.6, 2.9, 0, 0, -12 * s);
		rbox(sh, "shoulder_plate", Role.CRUST, c - 2.8, 0.2, -2.0, c - 1.4, 2.6, 1.6, 0, 0, 6 * s);
		Bb.Group uh = upper.group("upper_high", c, 0, 0);
		box(uh, "upper_high_core", Role.MAGMA, c - 2.3, -2.2, -2.3, c + 2.3, 0.6, 2.3);
		plates(uh, "upper_high_plate", "nsew", c - 2.3, -2.2, -2.3, c + 2.3, 0.6, 2.3, 2.6, 0.45, 0.9, Role.ROCK, 6);
		Bb.Group ul = upper.group("upper_low", c, -2, 0);
		box(ul, "upper_low_core", Role.MAGMA, c - 2.3, -4.3, -2.3, c + 2.3, -2.0, 2.3);
		plates(ul, "upper_low_plate", "nsew", c - 2.3, -4.3, -2.3, c + 2.3, -2.0, 2.3, 2.4, 0.45, 0.9, Role.ROCK, 6);
		Bb.Group lower = m.root.group("lower", 0, -4, 0);
		Bb.Group el = lower.group("elbow", c, -4, 0);
		box(el, "elbow_core", Role.MAGMA, c - 2.4, -5.4, -2.4, c + 2.4, -3.6, 2.4);
		rbox(el, "elbow_point", Role.ROCK, c - 1.4, -5.6, 1.6, c + 1.4, -3.4, 3.2, -10, 0, 0);
		Bb.Group fh = lower.group("forearm_high", c, -5.5, 0);
		box(fh, "forearm_high_core", Role.MAGMA, c - 2.4, -7.3, -2.4, c + 2.4, -5.3, 2.4);
		plates(fh, "forearm_high_plate", "nsew", c - 2.4, -7.3, -2.4, c + 2.4, -5.3, 2.4, 2.4, 0.4, 0.9, Role.ROCK, 7);
		Bb.Group fl = lower.group("forearm_low", c, -7.5, 0);
		box(fl, "forearm_low_core", Role.MAGMA, c - 2.5, -9.0, -2.5, c + 2.5, -7.2, 2.5);
		plates(fl, "forearm_low_plate", "nsew", c - 2.5, -9.0, -2.5, c + 2.5, -7.2, 2.5, 2.2, 0.4, 0.8, Role.CRUST, 7);
		Bb.Group wr = lower.group("wrist", c, -9, 0);
		box(wr, "wrist_core", Role.HOT, c - 2.3, -9.6, -2.3, c + 2.3, -8.8, 2.3);
		Bb.Group hand = lower.group("hand", c, -10, 0);
		box(hand, "hand_core", Role.MAGMA, c - 2.4, -12.3, -2.4, c + 2.4, -9.4, 2.4);
		rbox(hand, "knuckles", Role.ROCK, c - 2.6, -12.6, -2.9, c + 2.6, -10.2, -1.2, 6, 0, 0);
		rbox(hand, "back_of_hand", Role.CRUST, c + s * 1.6, -12.1, -2.0, c + s * 2.9, -9.6, 2.0, 0, 0, 5 * s);
		rbox(hand, "thumb", Role.ROCK, c - s * 2.9, -11.8, -2.4, c - s * 1.5, -9.6, 0.6, 0, 8 * s, 0);
		Bb.Group drips = lower.group("drips", c, -10, 0);
		double[][] dp = {{-1.6, -1.2, 0.9, 2.6, -11.8}, {1.4, 0.8, 0.8, 3.2, -12.0}, {0.2, 1.9, 0.7, 2.2, -8.6}, {-2.0, 1.1, 0.7, 2.0, -6.6}};
		for (int i = 0; i < dp.length; i++) {
			Bb.Group d = drips.group("drip_" + (i + 1), c + dp[i][0] * s, dp[i][4], dp[i][1]);
			double w = dp[i][2];
			box(d, "drip_" + (i + 1) + "_a", Role.DRIP, c + dp[i][0] * s - w / 2, dp[i][4] - dp[i][3], dp[i][1] - w / 2, c + dp[i][0] * s + w / 2, dp[i][4] + 0.4,
					dp[i][1] + w / 2);
		}
		Bb.Anim flow = m.anim("flow", 1.2, "loop");
		for (int i = 0; i < dp.length; i++) {
			String b = "drip_" + (i + 1);
			double ph = i * 0.3;
			flow.key(b, "scale", 0, 0.7, 0.7, 0.7);
			flow.key(b, "scale", 0.6, 1.3, 1.3, 1.3);
			flow.key(b, "scale", 1.2, 0.7, 0.7, 0.7);
			flow.key(b, "position", 0, 0, 0, 0);
			flow.key(b, "position", 0.6, 0, -0.6 - ph * 0.4, 0);
			flow.key(b, "position", 1.2, 0, 0, 0);
		}
		for (String b : new String[] {"upper_high", "upper_low", "forearm_high", "forearm_low"}) {
			flow.key(b, "scale", 0, 1, 1, 1);
			flow.key(b, "scale", 0.6, 1.04, 1.04, 1.04);
			flow.key(b, "scale", 1.2, 1, 1, 1);
		}
		return m;
	}

	/**
	 * Meigo : avant-bras et main volcaniques (bras droit), plus massifs et anguleux que le bras de magma, moins énormes que le
	 * poing du Dai Funka. Pivot = coude (0, 0, 0), l'avant-bras descend vers -Y jusqu'à la main ; doigts repliés en griffe
	 * agressive (deux phalanges articulées par doigt), pouce écarté. Fissures très lumineuses.
	 */
	static Bb.Model meigo() {
		rng = new Random(0x3E16);
		Bb.Model m = new Bb.Model("meigo_hand", 128, 128);
		Bb.Group root = m.root.group("forearm", 0, 0, 0);
		box(root, "forearm_core", Role.HOT, -2.6, -7.5, -2.6, 2.6, 1, 2.6);
		plates(root, "forearm_plate", "nsewu", -2.6, -7.5, -2.6, 2.6, 1, 2.6, 2.5, 0.55, 1.4, Role.ROCK, 9);
		rbox(root, "forearm_spike_0", Role.ROCK, 2.2, -4, -1, 4.6, -1, 1.2, 0, 0, -28);
		rbox(root, "forearm_spike_1", Role.CRUST, -1, -5, 2.2, 1.2, -2, 4.6, 26, 0, 0);
		rbox(root, "forearm_spike_2", Role.ROCK, -4.6, -6, -1, -2.2, -3, 1.2, 0, 0, 24);
		Bb.Group wrist = root.group("wrist", 0, -7.5, 0);
		box(wrist, "wrist_ring", Role.SEAM, -2.9, -8.6, -2.9, 2.9, -7.4, 2.9);
		Bb.Group palm = wrist.group("palm", 0, -8.5, 0);
		box(palm, "palm_core", Role.HOT, -3.0, -12.5, -2.2, 3.0, -8.4, 2.4);
		plates(palm, "palm_plate", "esw", -3.0, -12.5, -2.2, 3.0, -8.4, 2.4, 2.4, 0.5, 1.2, Role.ROCK, 8);
		rbox(palm, "palm_back", Role.ROCK, -3.2, -12.2, 1.6, 3.2, -8.8, 3.4, -6, 0, 0);
		double[] fx = {-2.2, -0.7, 0.8, 2.3};
		for (int i = 0; i < 4; i++) {
			Bb.Group f = palm.group("finger_" + (i + 1), fx[i], -12.5, -1.2);
			double w = i == 3 ? 1.1 : 1.3;
			rbox(f, "finger_" + (i + 1) + "_a", Role.ROCK, fx[i] - w / 2, -15.5, -2.2, fx[i] + w / 2, -12.2, -0.4, -20, 0, 0);
			Bb.Group tip = f.group("finger_" + (i + 1) + "_tip", fx[i], -15.3, -2.0);
			rbox(tip, "finger_" + (i + 1) + "_claw", Role.CRUST, fx[i] - w / 2 + 0.1, -17.6, -4.6, fx[i] + w / 2 - 0.1, -15.0, -2.4, -55, 0, 0);
			box(tip, "finger_" + (i + 1) + "_glow", Role.SEAM, fx[i] - 0.3, -16.0, -3.2, fx[i] + 0.3, -15.2, -2.3);
		}
		Bb.Group thumb = palm.group("thumb", -3.0, -9.5, -0.6);
		rbox(thumb, "thumb_a", Role.ROCK, -4.8, -12.6, -1.8, -2.8, -9.4, 0.4, -10, 0, 22);
		rbox(thumb, "thumb_claw", Role.CRUST, -5.2, -14.4, -3.0, -3.6, -12.2, -1.0, -40, 0, 18);
		Bb.Anim clench = m.anim("clench", 0.15, "hold");
		for (int i = 0; i < 4; i++) {
			clench.key("finger_" + (i + 1), "rotation", 0, 0, 0, 0, "linear");
			clench.key("finger_" + (i + 1), "rotation", 0.15, -25, 0, 0, "linear");
			clench.key("finger_" + (i + 1) + "_tip", "rotation", 0, 0, 0, 0, "linear");
			clench.key("finger_" + (i + 1) + "_tip", "rotation", 0.15, -30, 0, 0, "linear");
		}
		clench.key("thumb", "rotation", 0, 0, 0, 0, "linear");
		clench.key("thumb", "rotation", 0.15, 0, 0, -20, "linear");
		Bb.Anim pulse = m.anim("pulse", 0.5, "loop");
		pulse.key("forearm", "scale", 0, 1, 1, 1);
		pulse.key("forearm", "scale", 0.25, 1.05, 1.05, 1.05);
		pulse.key("forearm", "scale", 0.5, 1, 1, 1);
		return m;
	}

	/**
	 * Ryusei Kazan : météore de magma (rocher irrégulier, pas un cube) : masses de croûte arrondies et tournées qui se
	 * chevauchent autour d'un noyau incandescent (il brille dans leurs interstices), front en fusion plus chaud, longue
	 * traînée de lave déchiquetée en quatre segments et langues de flamme vers l'arrière. -Z = sens de la chute.
	 */
	static Bb.Model meteor() {
		rng = new Random(0x2A5E1);
		Bb.Model m = new Bb.Model("ryusei_kazan_meteor", 256, 256);
		Bb.Group root = m.root.group("root", 0, 0, 0);
		Bb.Group core = root.group("core", 0, 0, 0);
		rounded(core, "core", Role.HOT, -9, -9, -9, 9, 9, 9, 3.5);
		// rocher irrégulier : masses de croûte arrondies qui se chevauchent (centre x, y, z, demi-tailles)
		double[][] lumps = {{0, 1, -2, 10, 9, 8}, {-6, 5, 3, 8, 7, 8}, {6, -4, 4, 8, 8, 7}, {-2, -7, 1, 9, 6, 8}, {4, 7, -1, 7, 6, 7},
				{-8, -3, -2, 6, 7, 6}, {8, 4, -4, 6, 6, 6}, {0, 0, 8, 9, 8, 6}, {-4, 2, -7, 6, 6, 4}};
		for (int i = 0; i < lumps.length; i++) {
			double[] l = lumps[i];
			rounded(core, "lump_" + i, i % 3 == 1 ? Role.CRUST : Role.ROCK, l[0] - l[3], l[1] - l[4], l[2] - l[5], l[0] + l[3], l[1] + l[4], l[2] + l[5], 2.6,
					rr(-28, 28), rr(-28, 28), rr(-28, 28));
		}
		// éclats qui hérissent la surface
		for (int i = 0; i < 6; i++) {
			double a = i * Math.PI / 3 + rr(-0.3, 0.3), r = 11;
			double cx = Math.cos(a) * r, cy = Math.sin(a) * r;
			rbox(core, "shard_" + i, i % 2 == 0 ? Role.ROCK : Role.CRUST, cx - 2.5, cy - 2.5, -2, cx + 2.5, cy + 2.5, 5, rr(-30, 30), rr(-30, 30), Math.toDegrees(a));
		}
		// traînée : lave déchiquetée qui s'amincit vers l'arrière
		Bb.Group trail = root.group("trail", 0, 0, 8);
		for (int i = 0; i < 4; i++) {
			double z1 = 8 + i * 10, z2 = z1 + 12, r = 8.5 - i * 1.8;
			box(trail, "trail_core_" + i, i >= 2 ? Role.HOT : Role.MAGMA, -r, -r, z1, r, r, z2);
			plates(trail, "trail_plate_" + i, "uewd", -r, -r, z1, r, r, z2, 6, 2.6, 1.6, Role.CRUST, 14, 0.7);
		}
		box(trail, "trail_tip", Role.DRIP, -2.5, -2.5, 46, 2.5, 2.5, 56);
		// langues de flamme : rayonnent du bord du rocher vers l'arrière
		Bb.Group flames = root.group("flames", 0, 0, 6);
		for (int i = 0; i < 8; i++) {
			double a = i * Math.PI / 4 + rr(-0.2, 0.2), r = 9;
			double cx = Math.cos(a) * r, cy = Math.sin(a) * r, len = rr(12, 22);
			Bb.Cube c = box(flames, "flame_" + i, i % 2 == 0 ? Role.SEAM : Role.HOT, cx - 1.6, cy - 1.6, 4, cx + 1.6, cy + 1.6, 4 + len);
			c.rot = new double[] {-Math.sin(a) * 16, Math.cos(a) * 16, 0};
			c.origin = new double[] {cx, cy, 4};
		}
		Bb.Anim spin = m.anim("spin", 2.0, "loop");
		spin.key("core", "rotation", 0, 0, 0, 0, "linear");
		spin.key("core", "rotation", 1.0, 40, 0, 180, "linear");
		spin.key("core", "rotation", 2.0, 0, 0, 360, "linear");
		spin.key("trail", "scale", 0, 1, 1, 1);
		spin.key("trail", "scale", 0.5, 1.15, 1.15, 1.25);
		spin.key("trail", "scale", 1.0, 0.95, 0.95, 1.0);
		spin.key("trail", "scale", 1.5, 1.15, 1.15, 1.3);
		spin.key("trail", "scale", 2.0, 1, 1, 1);
		spin.key("flames", "scale", 0, 1, 1, 1);
		spin.key("flames", "scale", 0.25, 1.1, 1.1, 1.4);
		spin.key("flames", "scale", 0.5, 0.9, 0.9, 0.85);
		spin.key("flames", "scale", 0.75, 1.1, 1.1, 1.35);
		spin.key("flames", "scale", 1.0, 1, 1, 1);
		spin.key("flames", "scale", 1.25, 1.1, 1.1, 1.4);
		spin.key("flames", "scale", 1.5, 0.9, 0.9, 0.85);
		spin.key("flames", "scale", 1.75, 1.1, 1.1, 1.3);
		spin.key("flames", "scale", 2.0, 1, 1, 1);
		spin.key("flames", "rotation", 0, 0, 0, 0, "linear");
		spin.key("flames", "rotation", 2.0, 0, 0, -360, "linear");
		return m;
	}

	/**
	 * Flaque de magma temporaire : plaque plate irrégulière (~2,5 blocs), centre en fusion, bords noirs refroidis, bulles.
	 * Os du refroidissement : rim (bords, refroidis en premier), outer, inner, core (cœur, le dernier à s'éteindre), bubbles.
	 */
	static Bb.Model puddle() {
		rng = new Random(0xF1A0);
		Bb.Model m = new Bb.Model("magma_puddle", 128, 128);
		Bb.Group root = m.root.group("root", 0, 0, 0);
		Bb.Group core = root.group("core", 0, 0, 0);
		box(core, "core_0", Role.HOT, -7, 0, -6, 7, 0.9, 6);
		box(core, "core_1", Role.HOT, -5, 0, -9, 4, 0.8, 8);
		box(core, "core_2", Role.HOT, -10, 0, -3, 9, 0.8, 4);
		Bb.Group inner = root.group("inner", 0, 0, 0);
		Bb.Group outer = root.group("outer", 0, 0, 0);
		Bb.Group rim = root.group("rim", 0, 0, 0);
		int lobes = 13;
		for (int i = 0; i < lobes; i++) {
			double a = i * Math.PI * 2 / lobes + rr(-0.15, 0.15);
			double r1 = rr(9, 12), r2 = rr(13, 18), r3 = rr(17.5, 21);
			double ca = Math.cos(a), sa = Math.sin(a);
			double w = rr(5, 7.5);
			double deg = -Math.toDegrees(a);
			rbox(inner, "inner_" + i, Role.MAGMA, ca * r1 - w / 2, 0, sa * r1 - w / 2, ca * r1 + w / 2, 0.75, sa * r1 + w / 2, 0, deg, 0);
			rbox(outer, "outer_" + i, Role.CRUST, ca * r2 - w * 0.45, 0, sa * r2 - w * 0.35, ca * r2 + w * 0.45, 0.6, sa * r2 + w * 0.35, 0, deg, 0);
			if (rng.nextDouble() < 0.8) {
				rbox(rim, "rim_" + i, Role.ROCK, ca * r3 - 2.2, 0, sa * r3 - 1.4, ca * r3 + 2.2, rr(0.8, 1.6), sa * r3 + 1.4, rr(-6, 6), deg, rr(-6, 6));
			}
		}
		Bb.Group bubbles = root.group("bubbles", 0, 0.8, 0);
		double[][] bp = {{-3, 2}, {4, -4}, {6, 5}, {-7, -5}, {1, 8}};
		for (int i = 0; i < bp.length; i++) {
			Bb.Group b = bubbles.group("bubble_" + (i + 1), bp[i][0], 0.8, bp[i][1]);
			box(b, "bubble_" + (i + 1) + "_dome", Role.BUBBLE, bp[i][0] - 1.4, 0.6, bp[i][1] - 1.4, bp[i][0] + 1.4, 2.0, bp[i][1] + 1.4);
			box(b, "bubble_" + (i + 1) + "_top", Role.BUBBLE, bp[i][0] - 0.8, 1.9, bp[i][1] - 0.8, bp[i][0] + 0.8, 2.6, bp[i][1] + 0.8);
		}
		Bb.Anim boil = m.anim("boil", 1.6, "loop");
		for (int i = 0; i < bp.length; i++) {
			String b = "bubble_" + (i + 1);
			double t0 = i * 0.3 % 1.6;
			boil.key(b, "scale", 0, i % 2 == 0 ? 0.1 : 0.9, i % 2 == 0 ? 0.1 : 0.9, 1, "linear");
			boil.key(b, "scale", 0.8, i % 2 == 0 ? 1.1 : 0.1, i % 2 == 0 ? 1.1 : 0.1, 1, "linear");
			boil.key(b, "scale", 1.6, i % 2 == 0 ? 0.1 : 0.9, i % 2 == 0 ? 0.1 : 0.9, 1, "linear");
		}
		return m;
	}

	/** Fragment de roche volcanique : éclat noir anguleux aux fissures rouges et orange (particules Volcanic Rock). */
	static Bb.Model fragment() {
		rng = new Random(0xF4A6);
		Bb.Model m = new Bb.Model("volcanic_fragment", 64, 64);
		Bb.Group root = m.root.group("root", 0, 0, 0);
		rbox(root, "chunk_0", Role.ROCK, -3, -2.5, -2.5, 3, 2.5, 2.5, 12, 20, -8);
		rbox(root, "chunk_1", Role.CRUST, -1.5, 0, -2, 3.8, 3.4, 2.2, -18, 8, 24);
		rbox(root, "chunk_2", Role.ROCK, -3.6, -3, -1, 0.5, 0.4, 3.2, 20, -16, 10);
		rbox(root, "seam", Role.SEAM, -2.6, -0.4, -2.7, 2.6, 0.4, 2.7, 12, 20, -8);
		return m;
	}

	// ================================================================== UV, peinture, écriture

	record Built(Bb.Model model, BufferedImage diffuse, BufferedImage[] glow) {}

	/** Place les faces de chaque cube (disposition en « boîte ») puis peint la diffuse et les images émissives. */
	static Built build(Bb.Model m, int size, double density) {
		m.texW = size;
		m.texH = size;
		List<Bb.Cube> cubes = m.allCubes();
		// taille des blocs UV (pixels de texture ; au moins 1)
		List<int[]> rects = new ArrayList<>();
		for (int i = 0; i < cubes.size(); i++) {
			Bb.Cube c = cubes.get(i);
			int sx = Math.max(1, (int) Math.ceil(c.sx() * density - 1e-6)), sy = Math.max(1, (int) Math.ceil(c.sy() * density - 1e-6)), sz = Math.max(1, (int) Math.ceil(c.sz() * density - 1e-6));
			rects.add(new int[] {i, 2 * (sx + sz), sz + sy, sx, sy, sz});
		}
		rects.sort((a, b) -> b[2] - a[2]);
		int x = 0, y = 0, rowH = 0;
		int[][] at = new int[cubes.size()][];
		for (int[] r : rects) {
			if (x + r[1] > size) {
				x = 0;
				y += rowH;
				rowH = 0;
			}
			if (y + r[2] > size) {
				throw new IllegalStateException(m.name + " : texture " + size + " trop petite");
			}
			at[r[0]] = new int[] {x, y, r[3], r[4], r[5]};
			x += r[1];
			rowH = Math.max(rowH, r[2]);
		}
		BufferedImage dif = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		BufferedImage[] glow = new BufferedImage[FRAMES];
		for (int f = 0; f < FRAMES; f++) {
			glow[f] = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		}
		for (int i = 0; i < cubes.size(); i++) {
			Bb.Cube c = cubes.get(i);
			int u = at[i][0], v = at[i][1], sx = at[i][2], sy = at[i][3], sz = at[i][4];
			// faces : nord, est, sud, ouest, haut, bas (u1, v1, u2, v2)
			int[][] fr = {
					{u + sz, v + sz, u + sz + sx, v + sz + sy},
					{u + sz + sx, v + sz, u + 2 * sz + sx, v + sz + sy},
					{u + 2 * sz + sx, v + sz, u + 2 * sz + 2 * sx, v + sz + sy},
					{u, v + sz, u + sz, v + sz + sy},
					{u + sz, v, u + sz + sx, v + sz},
					{u + sz + sx, v, u + sz + 2 * sx, v + sz}};
			Role role = ROLES.getOrDefault(c, Role.ROCK);
			for (int f = 0; f < 6; f++) {
				c.face(f, fr[f][0], fr[f][1], fr[f][2], fr[f][3], 0);
				Paint.solidRock = m.name.equals("volcanic_fragment");
				Paint.face(dif, glow, fr[f][0], fr[f][1], fr[f][2] - fr[f][0], fr[f][3] - fr[f][1], role, f, Objects.hash(m.name, c.name, f));
			}
		}
		return new Built(m, dif, glow);
	}

	static void write(Built b) throws Exception {
		Bb.Model m = b.model();
		BufferedImage strip = new BufferedImage(m.texW, m.texH * FRAMES, BufferedImage.TYPE_INT_ARGB);
		for (int f = 0; f < FRAMES; f++) {
			strip.getGraphics().drawImage(b.glow()[f], 0, f * m.texH, null);
		}
		ImageIO.write(b.diffuse(), "png", new File(TEX + m.name + ".png"));
		ImageIO.write(toAlpha(strip), "png", new File(TEX + m.name + "_glow.png"));
		// le .bbmodel embarque la diffuse (texture 0) et la 1re image émissive (texture 1, pour la voir dans Blockbench)
		m.textures.clear();
		m.textures.add(new Bb.Tex(m.name + ".png", b.diffuse()));
		Files.writeString(Path.of(MODELS + m.name + ".bbmodel"), Bb.toBbmodel(m), StandardCharsets.UTF_8);
		// aperçu (diffuse + émissif composés) pour vérifier les formes avant le jeu
		BufferedImage comp = composite(b.diffuse(), b.glow()[0]);
		m.textures.clear();
		m.textures.add(new Bb.Tex("preview", comp));
		List<Render.Quad> qs = Render.quads(m, null);
		double ext = 0;
		for (Bb.Cube c : m.allCubes()) {
			for (int k = 0; k < 3; k++) ext = Math.max(ext, Math.max(Math.abs(c.from[k]), Math.abs(c.to[k])));
		}
		BufferedImage sheet = new BufferedImage(1600, 400, BufferedImage.TYPE_INT_ARGB);
		double[][] views = {{-35, 20}, {150, 22}, {180, 6}, {90, 8}};
		for (int i = 0; i < 4; i++) {
			Render.View v = new Render.View();
			v.yaw = views[i][0];
			v.pitch = views[i][1];
			v.scale = 170.0 / Math.max(4, ext);
			v.bg = 0xFF2B3440;
			v.emissive = false;
			double[] cen = center(m);
			v.cx = cen[0];
			v.cy = cen[1];
			v.cz = cen[2];
			BufferedImage img = Render.render(qs, 400, 400, v);
			sheet.getGraphics().drawImage(img, i * 400, 0, null);
		}
		ImageIO.write(sheet, "png", new File(PREV + m.name + ".png"));
		// grand aperçu trois-quarts avant (gauche, droite) : c'est ce que voit la cible
		BufferedImage big = new BufferedImage(1600, 800, BufferedImage.TYPE_INT_ARGB);
		double[][] bv = {{180, -10}, {140, -26}};   // pitch négatif : vu d'en haut
		for (int i = 0; i < 2; i++) {
			Render.View v = new Render.View();
			v.yaw = bv[i][0];
			v.pitch = bv[i][1];
			boolean hd = m.name.contains("hound");   // la traînée allonge le modèle : on cadre la tête
			v.scale = hd ? 330.0 / 46 : 330.0 / Math.max(4, ext);
			v.bg = 0xFF2B3440;
			v.emissive = false;
			double[] cen = hd ? new double[] {0, 10, -6} : center(m);
			v.cx = cen[0];
			v.cy = cen[1];
			v.cz = cen[2];
			big.getGraphics().drawImage(Render.render(qs, 800, 800, v), i * 800, 0, null);
		}
		ImageIO.write(big, "png", new File(PREV + m.name + "_big.png"));
		if (m.name.contains("hound")) {
			BufferedImage zs = new BufferedImage(1600, 400, BufferedImage.TYPE_INT_ARGB);
			double[][] zv = {{-35, 15}, {150, 15}, {180, 4}, {90, 4}};
			for (int i = 0; i < 4; i++) {
				Render.View v = new Render.View();
				v.yaw = zv[i][0];
				v.pitch = zv[i][1];
				v.scale = 170.0 / 44;
				v.bg = 0xFF2B3440;
				v.emissive = false;
				v.cx = 0;
				v.cy = 8;
				v.cz = -8;
				zs.getGraphics().drawImage(Render.render(qs, 400, 400, v), i * 400, 0, null);
			}
			ImageIO.write(zs, "png", new File(PREV + m.name + "_head.png"));
		}
		m.textures.clear();
		m.textures.add(new Bb.Tex(m.name + ".png", b.diffuse()));
		System.out.println(m.name + " : " + m.cubeCount() + " cubes, texture " + m.texW + "x" + m.texH + " (+" + FRAMES + " images émissives)");
	}

	/**
	 * Bande émissive peinte sur fond noir -> fond transparent : opacité = canal le plus fort, couleur dé-prémultipliée.
	 * En 26.3 le rendu « eyes » mélange par transparence (plus additif) : un texel noir opaque y dessinerait du noir.
	 */
	static BufferedImage toAlpha(BufferedImage in) {
		BufferedImage out = new BufferedImage(in.getWidth(), in.getHeight(), BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < in.getHeight(); y++) {
			for (int x = 0; x < in.getWidth(); x++) {
				int c = in.getRGB(x, y);
				int r = (c >> 16) & 255, g = (c >> 8) & 255, bl = c & 255;
				int a = Math.max(r, Math.max(g, bl));
				if ((c >>> 24) == 0 || a == 0) {
					out.setRGB(x, y, 0);
					continue;
				}
				out.setRGB(x, y, a << 24 | Math.min(255, r * 255 / a) << 16 | Math.min(255, g * 255 / a) << 8 | Math.min(255, bl * 255 / a));
			}
		}
		return out;
	}

	static double[] center(Bb.Model m) {
		double[] lo = {1e9, 1e9, 1e9}, hi = {-1e9, -1e9, -1e9};
		for (Bb.Cube c : m.allCubes()) {
			for (int k = 0; k < 3; k++) {
				lo[k] = Math.min(lo[k], c.from[k]);
				hi[k] = Math.max(hi[k], c.to[k]);
			}
		}
		return new double[] {(lo[0] + hi[0]) / 2, (lo[1] + hi[1]) / 2, (lo[2] + hi[2]) / 2};
	}

	static BufferedImage composite(BufferedImage d, BufferedImage g) {
		BufferedImage out = new BufferedImage(d.getWidth(), d.getHeight(), BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < d.getHeight(); y++) {
			for (int x = 0; x < d.getWidth(); x++) {
				int a = d.getRGB(x, y), e = g.getRGB(x, y);
				int r = Math.min(255, ((a >> 16) & 255) * 70 / 100 + ((e >> 16) & 255));
				int gg = Math.min(255, ((a >> 8) & 255) * 70 / 100 + ((e >> 8) & 255));
				int bb = Math.min(255, (a & 255) * 70 / 100 + (e & 255));
				out.setRGB(x, y, (a & 0xFF000000) | r << 16 | gg << 8 | bb);
			}
		}
		return out;
	}
}
