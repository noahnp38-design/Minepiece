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


	// ------------------------------------------------------------------ icônes au style « anime » (refonte Marco)

	/** Langue de flamme cel (Toon) peinte dans une icône 64 x 64 : racine (u, v), direction (du, dv). */
	static void flame(Cel c, double u, double v, double du, double dv, double len, double hw, double curl, int seed, boolean gold) {
		Toon.flame(c, new int[] {0, 0}, 64, 64, u, v, du, dv, len, hw, curl, seed, gold);
	}

	/** Griffure (trait effilé aux deux bouts, légèrement courbe) : cœur blanc, corps cyan, liseré doré. */
	static void claw(Cel c, double u0, double v0, double u1, double v1, double hw, double bend) {
		double mx = (u0 + u1) / 2, my = (v0 + v1) / 2, dx = u1 - u0, dy = v1 - v0, len = Math.hypot(dx, dy);
		double nx = -dy / len, ny = dx / len;
		Cel.Field f = (u, v) -> {
			double px = u - u0, py = v - v0;
			double s = (px * dx + py * dy) / (len * len);
			if (s < 0 || s > 1) return -1;
			double cx = bend * Math.sin(Math.PI * s);
			double l = px * nx + py * ny - cx;
			double w = hw * Math.pow(Math.sin(Math.PI * s), 0.6);
			return w - Math.abs(l);
		};
		int[] r = {0, 0};
		c.fill(r, 64, 64, f, Toon.G_LIGHT, 0.9, Toon.G_OUT, false);
		c.fill(r, 64, 64, Cel.shrink(f, hw * 0.28), Toon.F_LIGHT);
		c.fill(r, 64, 64, Cel.shrink(f, hw * 0.5), Toon.F_PALE);
		c.fill(r, 64, 64, Cel.shrink(f, hw * 0.72), Toon.F_WHITE);
	}

	/** Applique une matrice (Render) à des quads. */
	static List<Render.Quad> xf(List<Render.Quad> qs, double[] m) {
		List<Render.Quad> out = new ArrayList<>();
		for (Render.Quad q : qs) {
			double[][] p = new double[4][];
			for (int i = 0; i < 4; i++) p[i] = Render.apply(m, q.p()[i][0], q.p()[i][1], q.p()[i][2]);
			out.add(new Render.Quad(p, q.uv(), q.tex(), q.texW(), q.texH(), q.bright()));
		}
		return out;
	}

	static BufferedImage model(List<Render.Quad> q, Render.View v, int outline) {
		return Render.outline(Render.down(Render.render(q, 256, 256, MakePhoenix.scaled(v, 4)), 4), outline);
	}

	/**
	 * Icônes de la HUD (64 x 64, fond transparent) au style de la refonte : rendus des vrais modèles (phénix complet, serres
	 * cyan, plumes pâles) sur des flammes peintes en aplats nets (Toon), contour sombre.
	 *  phoenix_0 = Blue Bird (petit phénix de feu qui fond sur sa cible), phoenix_1 = Hoo-in (deux serres en avant, sceau de
	 *  feu doré), phoenix_2 = Tempête du Phénix (éventail de plumes projetées), phoenix_3 = Ongle (serre et trois griffures).
	 */
	static void run(Path assets) throws Exception {
		// 0 : Blue Bird : le phénix en plein vol, ailes levées, sillage de flammes cyan et cœur doré
		{
			Cel c = new Cel(64, 64, 1);
			flame(c, 22, 44, -0.9, 0.55, 22, 7, 1, 3, false);
			flame(c, 28, 40, -0.95, 0.2, 18, 5, -1, 4, false);
			flame(c, 26, 40, -0.9, 0.4, 12, 3.2, 1, 5, true);
			Bb.Model full = Full.build();
			Render.Pose p = new Render.Pose().anim(full, "flight_glide", 0, 0).anim(full, "wing_spread", 0.6, 1);
			Render.View v = MakePhoenix.view(140, 24, 0.43, 0, 30, -8, 0);
			v.offX = 3;
			v.offY = -2;
			over(c.img, model(Render.quads(full, p), v, 0xFF06122E));
			MakePhoenix.png(c.img, assets.resolve("textures/gui/fruit/phoenix_0.png"));
		}
		// 1 : Hoo-in : deux serres cyan lancées en avant devant un sceau de feu doré (cercle et flammes)
		{
			Cel c = new Cel(64, 64, 1);
			int[] r = {0, 0};
			Cel.Field seal = Cel.minus(Cel.ellipse(32, 32, 27, 27), Cel.ellipse(32, 32, 21, 21));
			c.fill(r, 64, 64, seal, Toon.G_MID, 0.9, Toon.G_OUT, false);
			c.fill(r, 64, 64, Cel.minus(Cel.ellipse(32, 32, 25.5, 25.5), Cel.ellipse(32, 32, 23, 23)), Toon.G_PALE);
			for (int k = 0; k < 5; k++) {
				double a = Math.toRadians(-150 + k * 30);
				flame(c, 32 + Math.cos(a) * 20, 32 + Math.sin(a) * 20, Math.cos(a), Math.sin(a), 12, 4, k % 2 == 0 ? 1 : -1, 20 + k, false);
			}
			Bb.Model tal = Extras.talons();
			List<Render.Quad> q = new ArrayList<>();
			for (int s = 0; s < 2; s++) {
				String sd = s == 0 ? "r" : "l";
				Render.Pose p = new Render.Pose();
				for (int i = 0; i < 3; i++) p.rot("claw_" + sd + "_" + i, -30, 0, 0);
				for (Render.Quad qq : Render.quads(tal, p)) {
					double cx = (qq.p()[0][0] + qq.p()[2][0]) / 2;
					double cy = (qq.p()[0][1] + qq.p()[2][1]) / 2;
					if ((s == 0) == (cx > 0) && cy < 1.7) q.add(qq);     // pieds seulement : doigts et griffes
				}
			}
			Render.View v = MakePhoenix.view(180, 38, 4.4, 0, 0.6, -4.2, 0);
			v.offY = 4;
			over(c.img, model(q, v, 0xFF06122E));
			MakePhoenix.png(c.img, assets.resolve("textures/gui/fruit/phoenix_1.png"));
		}
		// 2 : Tempête du Phénix : éventail de plumes pâles qui filent, chacune tirant une langue de feu
		{
			Cel c = new Cel(64, 64, 1);
			Bb.Model fe = Extras.feathers();
			List<Render.Quad> q = new ArrayList<>();
			for (int k = 0; k < 5; k++) {
				double ang = -56 + k * 28;
				double rad = Math.toRadians(ang);
				// flamme derrière la plume (vers le bas de l'icône)
				double fu = 32 + Math.sin(rad) * 7, fv = 48 - Math.cos(rad) * 4;
				flame(c, fu, fv, -Math.sin(rad), Math.cos(rad), 16, 3.6, k % 2 == 0 ? 1 : -1, 40 + k, k == 2);
				Bb.Model one = new Bb.Model("f", HybridAtlas.W, HybridAtlas.H);
				one.textures.add(new Bb.Tex("a", HybridAtlas.get()));
				one.root.add(fe.find("feather_" + (char) ('a' + k % 3)));
				double[] m = Render.mul(Render.tr(Math.sin(rad) * 9, Math.cos(rad) * 9 - 6, 0),
						Render.mul(Render.rz(-ang), Render.rx(-90)));
				q.addAll(xf(Render.quads(one, new Render.Pose()), m));
			}
			Render.View v = MakePhoenix.view(180, 0, 2.5, 0, 4, 0, 0);
			v.offY = 2;
			over(c.img, model(q, v, 0xFF06122E));
			MakePhoenix.png(c.img, assets.resolve("textures/gui/fruit/phoenix_2.png"));
		}
		// 3 : Ongle : une serre cyan aux griffes blanches et trois griffures de flamme en travers
		{
			Cel c = new Cel(64, 64, 1);
			flame(c, 18, 52, -0.4, 0.8, 12, 5, 1, 61, false);
			flame(c, 24, 50, -0.1, 0.9, 10, 4, -1, 62, false);
			Bb.Model tal = Extras.talons();
			List<Render.Quad> q = new ArrayList<>();
			Render.Pose p = new Render.Pose();
			for (int i = 0; i < 3; i++) p.rot("claw_r_" + i, -35, 0, 0);
			for (Render.Quad qq : Render.quads(tal, p)) {
				double cx = (qq.p()[0][0] + qq.p()[2][0]) / 2;
				double cy = (qq.p()[0][1] + qq.p()[2][1]) / 2;
				if (cx > 0 && cy < 1.7) q.add(qq);
			}
			Render.View v = MakePhoenix.view(215, 40, 5.2, 1.9, 0.6, -4.6, 0);
			v.offX = -8;
			v.offY = 9;
			over(c.img, model(q, v, 0xFF06122E));
			Cel s = new Cel(64, 64, 1);
			for (int k = 0; k < 3; k++) claw(s, 24 + k * 9, 6 + k * 3, 50 + k * 6, 36 + k * 5, 3.2, -2.6);
			over(c.img, Render.outline(s.img, 0xFF06122E));
			MakePhoenix.png(c.img, assets.resolve("textures/gui/fruit/phoenix_3.png"));
		}
		for (int i = 0; i < 4; i++) {
			BufferedImage ic = javax.imageio.ImageIO.read(assets.resolve("textures/gui/fruit/phoenix_" + i + ".png").toFile());
			MakePhoenix.png(MakePhoenix.up(ic, 4, 0xFF2A3140), MakePhoenix.TOOLS.resolve("previews/hud_icone_" + i + "_x4.png"));
		}
	}
}
