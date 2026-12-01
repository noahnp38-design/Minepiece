import java.awt.image.BufferedImage;

/** Outils de construction communs aux modèles du phénix (plumes, peau de cube, symétrie, localisateurs de flammes). */
public final class Rig {
	private Rig() {}

	/** Habille toutes les faces d'un cube avec des sous-rectangles d'une région (1 texel / pixel), décalés par face. */
	public static Bb.Cube skin(Bb.Cube c, int[] r, int rw, int rh) {
		double sx = c.sx(), sy = c.sy(), sz = c.sz();
		double[][] dims = {{sx, sy}, {sz, sy}, {sx, sy}, {sz, sy}, {sx, sz}, {sx, sz}};
		int[][] off = {{0, 0}, {3, 1}, {5, 2}, {1, 3}, {2, 0}, {4, 4}};
		for (int f = 0; f < 6; f++) {
			double w = Math.max(1, Math.min(rw, Math.round(dims[f][0]))), h = Math.max(1, Math.min(rh, Math.round(dims[f][1])));
			double u = r[0] + Math.min(off[f][0], rw - w), v = r[1] + Math.min(off[f][1], rh - h);
			c.face(f, u, v, u + w, v + h, 0);
		}
		return c;
	}

	public static Bb.Cube box(Bb.Group g, String name, double x1, double y1, double z1, double x2, double y2, double z2, int[] r, int rw, int rh) {
		Bb.Cube c = new Bb.Cube(name, new double[] {Math.min(x1, x2), y1, z1}, new double[] {Math.max(x1, x2), y2, z2});
		skin(c, r, rw, rh);
		g.add(c);
		return c;
	}

	/**
	 * Plume plane pendante (plan X-Y, face nord) : base en (x, y, z), pointe en (x, y - len, z) avant rotation ; la rotation
	 * (degrés, autour de la base) l'oriente. Texture : région (u, v, tw, th), pointe vers le bas de la région.
	 */
	public static Bb.Cube featherDown(Bb.Group g, String name, double x, double y, double z, double w, double len,
			int[] reg, int tw, int th, double rx, double ry, double rz) {
		Bb.Cube c = new Bb.Cube(name, new double[] {x - w / 2, y - len, z}, new double[] {x + w / 2, y, z});
		c.rot(rx, ry, rz, new double[] {x, y, z});
		c.face(0, reg[0], reg[1], reg[0] + tw, reg[1] + th, 0);
		g.add(c);
		return c;
	}

	/**
	 * Plume plane couchée (plan X-Z, face du haut) : base en (x, y, z), pointe en (x, y, z + len) (vers l'arrière) avant
	 * rotation autour de la base.
	 */
	public static Bb.Cube featherBack(Bb.Group g, String name, double x, double y, double z, double w, double len,
			int[] reg, int tw, int th, double rx, double ry, double rz) {
		Bb.Cube c = new Bb.Cube(name, new double[] {x - w / 2, y, z}, new double[] {x + w / 2, y, z + len});
		c.rot(rx, ry, rz, new double[] {x, y, z});
		c.face(4, reg[0], reg[1], reg[0] + tw, reg[1] + th, 0);
		g.add(c);
		return c;
	}

	/**
	 * Plaque verticale vue de côté (plan Y-Z, face est, dessinée des deux côtés) : base en (x, y, zc), hauteur h vers +Y,
	 * profondeur d en Z ; texture (pointe en HAUT de la région : u de l'arrière vers l'avant). Rotation autour de la base.
	 */
	public static Bb.Cube sidePlate(Bb.Group g, String name, double x, double y, double zc, double d, double h,
			int[] reg, int tw, int th, double rx, double ry, double rz) {
		Bb.Cube c = new Bb.Cube(name, new double[] {x, y, zc - d / 2}, new double[] {x, y + h, zc + d / 2});
		c.rot(rx, ry, rz, new double[] {x, y, zc});
		c.face(1, reg[0], reg[1], reg[0] + tw, reg[1] + th, 0);
		g.add(c);
		return c;
	}

	/** Plaque verticale vue de face (plan X-Y, face nord) : base en (xc, y, z), largeur w, hauteur h vers +Y ; pointe en haut. */
	public static Bb.Cube frontPlate(Bb.Group g, String name, double xc, double y, double z, double w, double h,
			int[] reg, int tw, int th, double rx, double ry, double rz) {
		Bb.Cube c = new Bb.Cube(name, new double[] {xc - w / 2, y, z}, new double[] {xc + w / 2, y + h, z});
		c.rot(rx, ry, rz, new double[] {xc, y, z});
		c.face(0, reg[0], reg[1], reg[0] + tw, reg[1] + th, 0);
		g.add(c);
		return c;
	}

	/**
	 * Maillons d'une chaîne d'anneaux dorés (queue de Marco) : cube SANS face « fr_* » de (x, y, z) à (x, y, z + len) ;
	 * l'épaisseur en X (d) donne le diamètre des anneaux que le jeu dessine le long du segment.
	 */
	public static Bb.Cube rings(Bb.Group g, String name, double x, double y, double z, double len, double d) {
		Bb.Cube c = new Bb.Cube("fr_" + name, new double[] {x - d / 2, y, z}, new double[] {x + d / 2, y, z + len});
		g.add(c);
		return c;
	}

	/** Idem, segment vertical (de (x, y, z) vers le bas jusqu'à y - len) : chaînes de la forme hybride. */
	public static Bb.Cube ringsDown(Bb.Group g, String name, double x, double y, double z, double len, double d) {
		Bb.Cube c = new Bb.Cube("fr_" + name, new double[] {x - d / 2, y, z}, new double[] {x + d / 2, y - len, z});
		g.add(c);
		return c;
	}

	/**
	 * Localisateur de flamme : cube SANS face (invisible) ; le jeu fait jaillir une flamme de "from" vers "to"
	 * (longueur et direction = celles du cube). Préfixe du nom : loc_.
	 */
	public static Bb.Cube flame(Bb.Group g, String name, double x, double y, double z, double dx, double dy, double dz) {
		Bb.Cube c = new Bb.Cube("loc_" + name, new double[] {x, y, z}, new double[] {x + dx, y + dy, z + dz});
		g.add(c);
		return c;
	}

	/** Agrandit (facteur k autour de c) puis déplace (dx, dy, dz) tout un groupe : origines, cubes, gonflement. */
	public static void xform(Bb.Group g, double[] c, double k, double dx, double dy, double dz) {
		double[] d = {dx, dy, dz};
		for (int i = 0; i < 3; i++) g.origin[i] = c[i] + (g.origin[i] - c[i]) * k + d[i];
		for (Object o : g.children) {
			if (o instanceof Bb.Group cg) {
				xform(cg, c, k, dx, dy, dz);
			} else if (o instanceof Bb.Cube cu) {
				for (int i = 0; i < 3; i++) {
					cu.from[i] = c[i] + (cu.from[i] - c[i]) * k + d[i];
					cu.to[i] = c[i] + (cu.to[i] - c[i]) * k + d[i];
					cu.origin[i] = c[i] + (cu.origin[i] - c[i]) * k + d[i];
				}
				cu.inflate *= k;
			}
		}
	}

	/** Mannequin de joueur pour les aperçus seulement (tête, torse, jambes ; bras cachés comme en jeu). */
	public static Bb.Model mannequin(boolean arms) {
		Bb.Model m = new Bb.Model("mannequin", 16, 16);
		BufferedImage t = Paint.img(16, 16);
		Paint.fill(t, 0, 0, 4, 4, 0xE0B48C);   // peau
		Paint.fill(t, 4, 0, 4, 4, 0x8A3FA8);   // chemise violette
		Paint.fill(t, 8, 0, 4, 4, 0x222838);   // pantalon
		Paint.fill(t, 12, 0, 4, 4, 0xF0C040);  // cheveux
		Paint.fill(t, 0, 4, 4, 4, 0x6ED6E8);   // écharpe
		Paint.fill(t, 4, 4, 4, 4, 0xC98A1A);   // ceinture
		m.textures.add(new Bb.Tex("m.png", t));
		int[] skin = {0, 0}, shirt = {4, 0}, pants = {8, 0}, hair = {12, 0}, sash = {0, 4}, belt = {4, 4};
		Bb.Group r = m.root;
		box(r, "head", -4, 24, -4, 4, 32, 4, skin, 4, 4);
		box(r, "hair", -4.2, 30, -4.2, 4.2, 32.6, 4.2, hair, 4, 4);
		box(r, "body", -4, 12, -2, 4, 24, 2, skin, 4, 4);
		box(r, "shirt_l", -4.25, 12.5, -2.25, -1.5, 24.25, 2.25, shirt, 4, 4);
		box(r, "shirt_r", 1.5, 12.5, -2.25, 4.25, 24.25, 2.25, shirt, 4, 4);
		box(r, "shirt_b", -4.25, 12.5, 1.5, 4.25, 24.25, 2.25, shirt, 4, 4);
		box(r, "belt", -4.3, 12, -2.3, 4.3, 13.4, 2.3, belt, 4, 4);
		box(r, "sash", 1.0, 9, -2.4, 3.6, 13, 2.4, sash, 4, 4);
		box(r, "leg_r", -0.1, 5.4, -2, 3.9, 12, 2, pants, 4, 4);
		box(r, "leg_l", -3.9, 5.4, -2, 0.1, 12, 2, pants, 4, 4);
		if (arms) {
			box(r, "arm_r", 4, 12, -2, 8, 24, 2, skin, 4, 4);
			box(r, "arm_l", -8, 12, -2, -4, 24, 2, skin, 4, 4);
		}
		return m;
	}
}
