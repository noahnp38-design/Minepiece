import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Aperçus de validation de la forme léopard (rendu logiciel, éclairage des entités de Minecraft) : profil, face, dos,
 * trois quarts avant et arrière, gros plans du visage et des pattes, texture, et comparaison de taille joueur / hybride /
 * léopard (l'hybride est reconstruit par son propre générateur, après la peinture du léopard).
 */
public class LeopardPreviews extends MakeNekoLeopard {
	/** Joueur normal (1,8 bloc), en gris, à la position (x, z). */
	static void steve(List<Tri3> out, double sx, double sz) {
		double[][] boxes = {{sx - 4, 24, sz - 4, sx + 4, 32, sz + 4}, {sx - 4, 12, sz - 2, sx + 4, 24, sz + 2}, {sx - 8, 12, sz - 2, sx - 4, 24, sz + 2},
				{sx + 4, 12, sz - 2, sx + 8, 24, sz + 2}, {sx - 4, 0, sz - 2, sx, 12, sz + 2}, {sx, 0, sz - 2, sx + 4, 12, sz + 2}};
		for (double[] b : boxes) boxTris(out, b, 0x8C929E);
	}

	static List<Tri3> moved(List<Tri3> in, double dx, double dz) {
		List<Tri3> out = new ArrayList<>(in.size());
		for (Tri3 t : in) {
			double[][] p = new double[3][];
			for (int k = 0; k < 3; k++) p[k] = new double[] {t.p()[k][0] + dx, t.p()[k][1], t.p()[k][2] + dz};
			out.add(new Tri3(p, t.uv(), t.tex(), t.texW(), t.texH(), t.n(), t.flat()));
		}
		return out;
	}

	static Cam orthoAt(double[] target, double[] from, double scale) {
		Cam c = ortho(target, from);
		c.scale = scale;
		return c;
	}

	static void write(Bb.Model m, BufferedImage tex, File dir, double top) throws Exception {
		int SS = 3;
		List<Tri3> body = sceneTris(m, false, false), floor = sceneTris(m, false, true);
		List<BufferedImage> all = new ArrayList<>();
		String info = String.format(Locale.FRANCE, "%d cubes, %d os ; gris : joueur normal (1,8 bloc)", m.cubeCount(), countGroups(m.root) - 1);

		// profil droit, joueur devant le museau pour l'échelle
		List<Tri3> sideScene = new ArrayList<>(body);
		steve(sideScene, 0, -50);
		Cam side = orthoAt(new double[] {0, 16, -2}, new double[] {1, 0, 0}, 12);
		BufferedImage a = render(sideScene, side, 1600, 760, SS);
		ruler(a, side, top);
		label(a, "Vue de profil", info);
		save(a, dir, "1_profil");
		all.add(a);

		List<Tri3> frontScene = new ArrayList<>(body);
		steve(frontScene, -26, 0);
		Cam front = orthoAt(new double[] {-11, 16, 0}, new double[] {0, 0, -1}, 15);
		BufferedImage b = render(frontScene, front, 1000, 760, SS);
		ruler(b, front, top);
		label(b, "Vue de face", "poitrine, menton et pattes blancs, griffes noires");
		save(b, dir, "2_face");
		all.add(b);

		Cam back = orthoAt(new double[] {-11, 16, 0}, new double[] {0, 0, 1}, 15);
		BufferedImage c = render(frontScene, back, 1000, 760, SS);
		ruler(c, back, top);
		label(c, "Vue arrière", "short déchiré et ceinture de la forme hybride, queue tachetée");
		save(c, dir, "3_dos");
		all.add(c);

		BufferedImage d = render(floor, persp(new double[] {0, 14, 0}, 38, 14, 150), 1200, 900, SS);
		label(d, "Trois quarts avant", null);
		save(d, dir, "4_trois_quarts");
		all.add(d);

		BufferedImage e = render(floor, persp(new double[] {0, 14, 4}, 218, 16, 160), 1200, 900, SS);
		label(e, "Trois quarts arrière", null);
		save(e, dir, "5_trois_quarts_arriere");
		all.add(e);

		BufferedImage top3 = render(floor, persp(new double[] {0, 12, 4}, 60, 55, 170), 1200, 900, SS);
		label(top3, "Vue plongeante", "silhouette : épaules, taille fine, hanches, queue");
		save(top3, dir, "6_dessus");
		all.add(top3);
		save(sheet(all, 3, 0.5), dir, "0_planche");

		// gros plans du visage
		double[] hc = posedRel(m, "head", 0, 3.5, -4);
		BufferedImage v1 = render(body, persp(hc, 30, 6, 42), 800, 800, SS);
		BufferedImage v2 = render(body, persp(hc, 0, 4, 42), 800, 800, SS);
		BufferedImage v3 = render(body, persp(hc, 90, 3, 42), 800, 800, SS);
		BufferedImage faces = sheet(List.of(v1, v2, v3), 3, 1.0);
		label(faces, "Gros plan du visage", "la tête validée de l'hybride (yeux jaunes, larmiers, crocs, mâchoire articulée), à l'horizontale");
		save(faces, dir, "7_visage");

		// pattes : avant droite (côté, dessous), arrière droite (côté, trois quarts)
		Render.Pose rest = new Render.Pose();
		double[] fp = posedRel(m, "right_front_paw", 0, -1, -2);
		double[] hp = posedRel(m, "right_hind_toes", 0, 1, -1);
		double[] fl = posedRel(m, "right_upper_arm", 0, -5, 0);
		double[] hl = posedRel(m, "right_shin", 0, -2, 0);
		BufferedImage p1 = render(subTris(m, rest, "right_shoulder"), persp(fl, 90, 4, 52), 700, 700, SS);
		BufferedImage p2 = render(subTris(m, rest, "right_front_paw"), persp(fp, 25, 35, 22), 700, 700, SS);
		BufferedImage p3 = render(subTris(m, rest, "right_front_paw"), persp(fp, 10, -70, 22), 700, 700, SS);
		BufferedImage p4 = render(subTris(m, rest, "right_thigh"), persp(hl, 90, 4, 56), 700, 700, SS);
		BufferedImage p5 = render(subTris(m, rest, "right_hind_toes"), persp(hp, 30, 35, 22), 700, 700, SS);
		caption(p1, "Patte avant droite");
		caption(p2, "Patte avant (dessus)");
		caption(p3, "Patte avant (coussinets)");
		caption(p4, "Patte arrière droite");
		caption(p5, "Patte arrière (dessus)");
		BufferedImage paws = sheet(List.of(p1, p2, p3, p4, p5), 5, 1.0);
		label(paws, "Gros plan des pattes", "grosses pattes rondes blanches, 4 doigts, griffes noires ; omoplate, coude en arrière, jarret");
		save(paws, dir, "8_pattes");

		save(texturePreview(tex), dir, "9_texture");

		// comparaison de taille : joueur, forme hybride (3 blocs), forme léopard ; l'hybride est reconstruit ici
		META.clear();
		ORDER.clear();
		PARENT.clear();
		CENTERS.clear();
		NEAR.clear();
		Bb.Model hm = MakeNekoHybrid.build();
		BufferedImage htex = MakeNekoHybrid.texture(hm);
		hm.textures.add(new Bb.Tex("neko_hybrid", htex));
		shift(hm.find("torso"), -1.25);
		shift(hm.find("neck"), -1.5);
		double low = 1e9;
		for (Render.Quad q : Render.quads(hm, null)) for (double[] p : q.p()) low = Math.min(low, p[1]);
		shift(hm.root, -low);
		List<Tri3> cmp = new ArrayList<>(body);
		cmp.addAll(moved(sceneTris(hm, false, false), 0, -74));
		steve(cmp, 0, -104);
		Cam cs = orthoAt(new double[] {0, 22, -28}, new double[] {1, 0, 0}, 9);
		BufferedImage k = render(cmp, cs, 1600, 760, SS);
		ruler(k, cs, top);
		label(k, "Les trois formes à la même échelle", "joueur (1,8 bloc), forme hybride (3 blocs), forme léopard");
		save(k, dir, "10_comparaison");
	}
}
