import java.util.*;

/**
 * Modèles annexes : Blue Bird (petit phénix d'énergie projectile), plumes de la Tempête du Phénix (3 variantes), serres
 * (extraites de la forme hybride, pour retouche séparée) et plans d'effets (flammes en plumes) de référence.
 */
public final class Extras implements Pal {
	private Extras() {}

	public static Bb.Model blueBird() {
		Bb.Model m = new Bb.Model("tori_tori_phoenix_blue_bird", Atlas.W, Atlas.H);
		m.textures.add(new Bb.Tex("phoenix_atlas.png", Atlas.get()));
		Bb.Group bird = m.root.group("bird", 0, 4, 0);
		Bb.Group body = bird.group("body", 0, 4, 0);
		Rig.box(body, "torso", -2, 2.5, -3.5, 2, 5.5, 3, Atlas.BIRD_BODY, 16, 16);
		Rig.box(body, "breast", -1.6, 2.2, -4.6, 1.6, 4.8, -3, Atlas.BIRD_BODY, 16, 16);
		Bb.Group head = body.group("head", 0, 5, -4).rot(10, 0, 0);
		Bb.Cube skull = new Bb.Cube("skull", new double[] {-1.6, 4.2, -7.4}, new double[] {1.6, 7.2, -4.2});
		Rig.skin(skull, Atlas.BIRD_HEAD, 16, 16);
		skull.face(3, Atlas.BIRD_HEAD[0], Atlas.BIRD_HEAD[1], Atlas.BIRD_HEAD[0] + 8, Atlas.BIRD_HEAD[1] + 8, 0);
		skull.face(1, Atlas.BIRD_HEAD[0] + 8, Atlas.BIRD_HEAD[1], Atlas.BIRD_HEAD[0], Atlas.BIRD_HEAD[1] + 8, 0);
		head.add(skull);
		Rig.box(head, "beak", -0.6, 5.0, -9.4, 0.6, 6.0, -7.3, Atlas.BEAK, 16, 16);
		Bb.Group crest = head.group("crest", 0, 7, -6);
		for (int i = 0; i < 3; i++)
			Rig.featherBack(crest, "fg_bird_crest" + i, (i - 1) * 0.7, 7.1, -6.4, 1.4, 4 - Math.abs(i - 1), Atlas.CREST[i], 6, 24, -50, (i - 1) * 20, 0);
		Rig.flame(crest, "bird_crest", 0, 7, -6, 0, 3, 2);
		for (int s = -1; s <= 1; s += 2) {
			String sd = s > 0 ? "r" : "l";
			Bb.Group w = body.group("wing_" + sd, s * 2, 5, -1.5);
			Rig.box(w, "wbone_" + sd, s * 1.8, 4.5, -2.4, s * 6.5, 5.5, -0.8, Atlas.WING_EDGE, 32, 16);
			for (int i = 0; i < 3; i++)
				Rig.featherBack(w, "fs_bird_" + sd + i, s * (2.6 + i * 1.5), 4.9 + i * 0.01, -1.6, 2.0, 5.5 - i * 0.3, Atlas.BIRD_WING, 8, 24, 0, s * (2 + i * 3), 0);
			Bb.Group o = w.group("wing_" + sd + "_outer", s * 6.4, 5, -1.6);
			Rig.box(o, "wtip_" + sd, s * 6.2, 4.6, -2.2, s * 9.6, 5.4, -1.0, Atlas.WING_EDGE, 32, 16);
			for (int i = 0; i < 4; i++)
				Rig.featherBack(o, "fp_bird_" + sd + i, s * (6.6 + i * 0.9), 5.0 + i * 0.01, -1.7, 2.2, 6.5 + i * 0.4, Atlas.PRIMARY[i], 8, 48, 0, s * (12 + i * 14), 0);
		}
		Bb.Group tail = body.group("tail", 0, 4, 3);
		for (int i = 0; i < 3; i++)
			Rig.featherBack(tail, "ft_bird" + i, (i - 1) * 0.8, 4.0 + i * 0.01, 2.6, 2.4, 9 - Math.abs(i - 1) * 2, Atlas.TAIL[i], 10, 64, 4, (i - 1) * 14, 0);
		Rig.flame(tail, "bird_tail", 0, 4, 10, 0, 0, 8);

		Bb.Anim fly = m.anim("fly", 0.3, "loop");
		for (String sd : new String[] {"r", "l"}) {
			double s = sd.equals("r") ? 1 : -1;
			fly.key("wing_" + sd, "rotation", 0, 0, 0, s * 40).key("wing_" + sd, "rotation", 0.15, 0, 0, -s * 35).key("wing_" + sd, "rotation", 0.3, 0, 0, s * 40);
			fly.key("wing_" + sd + "_outer", "rotation", 0, 0, 0, -s * 10).key("wing_" + sd + "_outer", "rotation", 0.08, 0, 0, s * 18)
					.key("wing_" + sd + "_outer", "rotation", 0.2, 0, 0, -s * 18).key("wing_" + sd + "_outer", "rotation", 0.3, 0, 0, -s * 10);
		}
		fly.key("tail", "rotation", 0, -4, 0, 0).key("tail", "rotation", 0.15, 6, 0, 0).key("tail", "rotation", 0.3, -4, 0, 0);
		Bb.Anim open = m.anim("impact_open", 0.25, "hold");     // à l'impact les ailes s'ouvrent en grand
		for (String sd : new String[] {"r", "l"}) {
			double s = sd.equals("r") ? 1 : -1;
			open.key("wing_" + sd, "rotation", 0, 0, 0, 0).key("wing_" + sd, "rotation", 0.25, 0, 20 * s, s * 55);
			open.key("wing_" + sd + "_outer", "rotation", 0, 0, 0, 0).key("wing_" + sd + "_outer", "rotation", 0.25, 0, 0, s * 20);
		}
		open.key("head", "rotation", 0, 0, 0, 0).key("head", "rotation", 0.25, -30, 0, 0);
		return m;
	}

	/**
	 * Trois plumes de la Tempête, au style des ailes de Marco (texture de la forme hybride : plumes cyan pâle cernées, tache
	 * de flamme dorée) : longue primaire, secondaire, primaire à flamme dorée (plans croisés). Rendues avec
	 * phoenix_hybrid_atlas.png.
	 */
	public static Bb.Model feathers() {
		Bb.Model m = new Bb.Model("tori_tori_phoenix_feathers", HybridAtlas.W, HybridAtlas.H);
		m.textures.add(new Bb.Tex("phoenix_hybrid_atlas.png", HybridAtlas.get()));
		String[] names = {"feather_a", "feather_b", "feather_c"};
		double[] lens = {10.5, 8, 10};
		double[] widths = {2.4, 2.2, 2.4};
		int[][] regs = {HybridAtlas.PRIMARY[0], HybridAtlas.SECONDARY[2], HybridAtlas.PRIMARY[1]};
		int[] rw = {12, 10, 12}, rh = {56, 44, 56};
		for (int i = 0; i < 3; i++) {
			Bb.Group g = m.root.group(names[i], 0, 0, 0);
			int[] r = regs[i];
			// pointe vers -Z (sens du vol), base en z = +len/2 ; deux plans croisés pour être visible sous tous les angles
			Bb.Cube a = new Bb.Cube("fstorm_" + i + "_h", new double[] {-widths[i] / 2, 0, -lens[i] / 2}, new double[] {widths[i] / 2, 0, lens[i] / 2});
			a.face(4, r[0], r[1] + rh[i], r[0] + rw[i], r[1], 0);
			g.add(a);
			Bb.Cube b = new Bb.Cube("fstorm_" + i + "_v", new double[] {0, -widths[i] / 2, -lens[i] / 2}, new double[] {0, widths[i] / 2, lens[i] / 2});
			b.face(1, r[0], r[1] + rh[i], r[0] + rw[i], r[1], 0);
			g.add(b);
		}
		return m;
	}

	/** Serres seules (copie des os leg_r / leg_l du modèle hybride). */
	public static Bb.Model talons() {
		Bb.Model m = new Bb.Model("tori_tori_phoenix_talons", HybridAtlas.W, HybridAtlas.H);
		m.textures.add(new Bb.Tex("phoenix_hybrid_atlas.png", HybridAtlas.get()));
		Hybrid.leg(m.root, 1);
		Hybrid.leg(m.root, -1);
		return m;
	}

	/** Plans d'effets de référence (flamme-plume cyan, flamme dorée) : le jeu les dessine en rubans animés (PhoenixFlames). */
	public static Bb.Model fx() {
		Bb.Model m = new Bb.Model("tori_tori_phoenix_fx", Atlas.W, Atlas.H);
		m.textures.add(new Bb.Tex("phoenix_atlas.png", Atlas.get()));
		Bb.Group g = m.root.group("flame_feathers", 0, 0, 0);
		for (int i = 0; i < 3; i++) Rig.featherDown(g, "flame_plume_" + i, i * 5, 16, 0, 3.6, 16, Atlas.PRIMARY[i], 8, 48, 0, 0, 180);
		Bb.Group gold = m.root.group("gold_flames", 20, 0, 0);
		for (int i = 0; i < 3; i++) Rig.featherDown(gold, "gold_flame_" + i, 20 + i * 4, 12, 0, 2.4, 12, Atlas.CREST[i], 6, 24, 0, 0, 180);
		return m;
	}

	static void run() throws Exception {
		Bb.Model bb = blueBird();
		MakePhoenix.writeModel(bb, true);
		Bb.Model fe = feathers();
		MakePhoenix.writeModel(fe, true);
		MakePhoenix.writeModel(talons(), false);
		MakePhoenix.writeModel(fx(), false);
		Render.Pose p = new Render.Pose().anim(bb, "fly", 0.05, 1);
		MakePhoenix.png(Render.down(Render.render(Render.quads(bb, p), 1200, 900, MakePhoenix.scaled(MakePhoenix.view(150, 30, 12, 0, 5, 0, 0xFF26303E), 4)), 2),
				MakePhoenix.TOOLS.resolve("previews/blue_bird.png"));
		p = new Render.Pose().anim(bb, "impact_open", 0.25, 1);
		MakePhoenix.png(Render.down(Render.render(Render.quads(bb, p), 1200, 900, MakePhoenix.scaled(MakePhoenix.view(200, 20, 12, 0, 5, 0, 0xFF26303E), 4)), 2),
				MakePhoenix.TOOLS.resolve("previews/blue_bird_impact.png"));
		MakePhoenix.png(Render.down(Render.render(Render.quads(fe, null), 800, 600, MakePhoenix.scaled(MakePhoenix.view(160, 50, 18, 0, 0, 0, 0xFF26303E), 4)), 2),
				MakePhoenix.TOOLS.resolve("previews/plumes_tempete.png"));
	}
}
