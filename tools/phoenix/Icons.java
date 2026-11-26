import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.*;

/**
 * Icônes de la HUD (64 x 64, fond transparent, sans texte), rendues à partir des VRAIS modèles puis cerclées d'un
 * contour sombre : phoenix_0 = petit phénix bleu (Blue Bird), phoenix_1 = serre dorée dans des flammes bleues
 * (Hoo-in), phoenix_2 = deux ailes projetant des plumes (Tempête du Phénix).
 */
public final class Icons implements Pal {
	private Icons() {}

	/** Halo de flammes bleues peint derrière l'icône (langues de flamme montantes, translucides). */
	static void flames(BufferedImage im, int cx, int cy, int count, int h, int seed) {
		for (int i = 0; i < count; i++) {
			int w = 8 + (int) (Paint.hash(i, 0, seed) * 6);
			int hh = h - (int) (Paint.hash(i, 1, seed) * h * 0.35);
			int x = cx - count * 5 + i * 10 + (int) (Paint.hash(i, 2, seed) * 4);
			BufferedImage f = Paint.img(w, hh);
			Paint.flameSprite(f, 0, 0, w, hh, Fx.BLUE_FIRE, i + seed, true);
			blend(im, f, x - w / 2, cy - hh);
		}
	}

	static void blend(BufferedImage dst, BufferedImage src, int ox, int oy) {
		for (int y = 0; y < src.getHeight(); y++)
			for (int x = 0; x < src.getWidth(); x++) {
				int s = src.getRGB(x, y);
				int sa = s >>> 24;
				int dx = ox + x, dy = oy + y;
				if (sa == 0 || dx < 0 || dy < 0 || dx >= dst.getWidth() || dy >= dst.getHeight()) continue;
				int d = dst.getRGB(dx, dy);
				int da = d >>> 24;
				double a = sa / 255.0;
				int r = (int) (((s >> 16) & 255) * a + ((d >> 16) & 255) * (1 - a) * (da / 255.0));
				int g = (int) (((s >> 8) & 255) * a + ((d >> 8) & 255) * (1 - a) * (da / 255.0));
				int b = (int) ((s & 255) * a + (d & 255) * (1 - a) * (da / 255.0));
				int oa = (int) Math.min(255, sa + da * (1 - a));
				double k = oa == 0 ? 0 : 255.0 / oa;
				dst.setRGB(dx, dy, oa << 24 | Math.min(255, (int) (r * k)) << 16 | Math.min(255, (int) (g * k)) << 8 | Math.min(255, (int) (b * k)));
			}
	}

	/** Le modèle rendu par-dessus le fond (pixels opaques prioritaires). */
	static void over(BufferedImage dst, BufferedImage src) {
		for (int y = 0; y < src.getHeight(); y++)
			for (int x = 0; x < src.getWidth(); x++) if ((src.getRGB(x, y) >>> 24) > 0) dst.setRGB(x, y, src.getRGB(x, y));
	}

	static void run(Path assets) throws Exception {
		// 0 : Blue Bird
		Bb.Model bird = Extras.blueBird();
		BufferedImage i0 = Paint.img(64, 64);
		Render.View v0 = MakePhoenix.view(150, 28, 2.7, 0, 5, -0.5, 0);
		BufferedImage b0 = Render.outline(Render.down(Render.render(Render.quads(bird, new Render.Pose().anim(bird, "fly", 0.03, 1)), 256, 256, MakePhoenix.scaled(v0, 4)), 4), 0xFF06122E);
		flames(i0, 30, 60, 3, 22, 5);
		over(i0, b0);
		MakePhoenix.png(i0, assets.resolve("textures/gui/fruit/phoenix_0.png"));

		// 1 : serre dorée dans des flammes bleues
		Bb.Model tal = new Bb.Model("t", Atlas.W, Atlas.H);
		tal.textures.add(new Bb.Tex("a", Atlas.get()));
		Hybrid.leg(tal.root, 1);
		BufferedImage i1 = Paint.img(64, 64);
		flames(i1, 32, 62, 5, 40, 11);
		Render.View v1 = MakePhoenix.view(215, 28, 3.3, 1.9, 2.6, -2.8, 0);
		v1.offY = 4;
		BufferedImage b1 = Render.outline(Render.down(Render.render(Render.quads(tal, new Render.Pose().rot("talon_r", 0, 0, 0).rot("claw_r_0", -25, 0, 0).rot("claw_r_1", -25, 0, 0).rot("claw_r_2", -25, 0, 0)), 256, 256, MakePhoenix.scaled(v1, 4)), 4), 0xFF2A1404);
		over(i1, b1);
		MakePhoenix.png(i1, assets.resolve("textures/gui/fruit/phoenix_1.png"));

		// 2 : deux ailes qui projettent des plumes
		Bb.Model hy = Hybrid.build();
		Render.Pose p = new Render.Pose().anim(hy, "wing_spread", 1, 1);
		List<Render.Quad> q = new ArrayList<>();
		for (Render.Quad qq : Render.quads(hy, p)) {
			double cy = (qq.p()[0][1] + qq.p()[2][1]) / 2;
			if (cy > 12) q.add(qq);   // ailes seulement (pas de serres)
		}
		Render.View v2 = MakePhoenix.view(180, 8, 1.08, 0, 16, 0, 0);
		v2.offY = 9;
		BufferedImage b2 = Render.outline(Render.down(Render.render(q, 256, 256, MakePhoenix.scaled(v2, 4)), 4), 0xFF06122E);
		BufferedImage i2 = Paint.img(64, 64);
		// plumes projetées vers le haut et vers l'avant (petites plumes peintes)
		Bb.Model fe = Extras.feathers();
		for (int k = 0; k < 5; k++) {
			double ang = -60 + k * 30;
			Render.Pose fp = new Render.Pose().rot("feather_" + (char) (97 + k % 3), -80, 0, ang);
			Render.View fv = MakePhoenix.view(180, 0, 2.3, 0, 0, 0, 0);
			fv.offX = (k - 2) * 11;
			fv.offY = -14 + Math.abs(k - 2) * 4;
			Bb.Model one = new Bb.Model("f", Atlas.W, Atlas.H);
			one.textures.add(new Bb.Tex("a", Atlas.get()));
			Bb.Group src = fe.find("feather_" + (char) ('a' + k % 3));
			one.root.add(src);
			over(i2, Render.outline(Render.down(Render.render(Render.quads(one, fp), 256, 256, MakePhoenix.scaled(fv, 4)), 4), 0xFF06122E));
		}
		over(i2, b2);
		MakePhoenix.png(i2, assets.resolve("textures/gui/fruit/phoenix_2.png"));
		for (int i = 0; i < 3; i++) {
			BufferedImage ic = javax.imageio.ImageIO.read(assets.resolve("textures/gui/fruit/phoenix_" + i + ".png").toFile());
			MakePhoenix.png(MakePhoenix.up(ic, 4, 0xFF2A3140), MakePhoenix.TOOLS.resolve("previews/hud_icone_" + i + "_x4.png"));
		}
	}
}
