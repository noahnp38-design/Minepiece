import java.awt.image.BufferedImage;

/**
 * Peinture « cel » (style anime) des textures du phénix, à une résolution S fois plus fine que l'espace UV : les régions
 * et les formes sont décrites en unités UV (comme les modèles), chaque pixel de l'image est échantillonné en son centre.
 * Les formes sont des champs « distance signée » (positif à l'intérieur, ~ distance au bord en unités UV) : on peut ainsi
 * remplir, cerner d'un trait net et poser des reflets intérieurs (champ rétréci) sans aucun bruit de pixel.
 */
public final class Cel {
	/** Champ distance signée : > 0 à l'intérieur, environ la distance au bord (unités UV). */
	public interface Field {
		double at(double u, double v);
	}

	public final BufferedImage img;
	public final int S;

	public Cel(int uvW, int uvH, int s) {
		this.S = s;
		this.img = new BufferedImage(uvW * s, uvH * s, BufferedImage.TYPE_INT_ARGB);
	}

	// ------------------------------------------------------------------ peinture

	/** Efface une région (x, y, w, h en UV). */
	public void clear(int[] r, double w, double h) {
		for (int y = (int) (r[1] * S); y < (int) ((r[1] + h) * S); y++)
			for (int x = (int) (r[0] * S); x < (int) ((r[0] + w) * S); x++) img.setRGB(x, y, 0);
	}

	/** Remplit toute une région d'une couleur. */
	public void flat(int[] r, double w, double h, int rgb) {
		for (int y = (int) (r[1] * S); y < (int) ((r[1] + h) * S); y++)
			for (int x = (int) (r[0] * S); x < (int) ((r[0] + w) * S); x++) img.setRGB(x, y, 0xFF000000 | rgb);
	}

	/**
	 * Peint le champ f dans la région r (w x h UV) : intérieur en `rgb`, bord sur `line` UV de large en `lineRgb`
	 * (line <= 0 : pas de trait). opaqueOnly : ne peint que sur des pixels déjà opaques (motif posé SUR une forme).
	 */
	public void fill(int[] r, double w, double h, Field f, int rgb, double line, int lineRgb, boolean opaqueOnly) {
		int x0 = (int) Math.round(r[0] * S), y0 = (int) Math.round(r[1] * S);
		int pw = (int) Math.round(w * S), ph = (int) Math.round(h * S);
		for (int j = 0; j < ph; j++)
			for (int i = 0; i < pw; i++) {
				double u = (i + 0.5) / S, v = (j + 0.5) / S;
				double d = f.at(u, v);
				if (d <= 0) continue;
				int x = x0 + i, y = y0 + j;
				if (opaqueOnly && (img.getRGB(x, y) >>> 24) == 0) continue;
				img.setRGB(x, y, 0xFF000000 | (line > 0 && d < line ? lineRgb : rgb));
			}
	}

	public void fill(int[] r, double w, double h, Field f, int rgb) {
		fill(r, w, h, f, rgb, 0, 0, false);
	}

	/** Dégradé vertical (v) dans le champ : couleur de la rampe selon v / h, trait au bord. */
	public void gradient(int[] r, double w, double h, Field f, int[] ramp, double t0, double t1, double line, int lineRgb) {
		int x0 = (int) Math.round(r[0] * S), y0 = (int) Math.round(r[1] * S);
		int pw = (int) Math.round(w * S), ph = (int) Math.round(h * S);
		for (int j = 0; j < ph; j++)
			for (int i = 0; i < pw; i++) {
				double u = (i + 0.5) / S, v = (j + 0.5) / S;
				double d = f.at(u, v);
				if (d <= 0) continue;
				int c = line > 0 && d < line ? lineRgb : Paint.rampSmooth(ramp, t0 + (t1 - t0) * v / h);
				img.setRGB(x0 + i, y0 + j, 0xFF000000 | c);
			}
	}

	/** Copie (agrandie au plus proche voisin) une région d'une image à l'échelle 1 dans cette image. */
	public void blit1(BufferedImage src, int[] from, int[] to, int w, int h) {
		for (int j = 0; j < h * S; j++)
			for (int i = 0; i < w * S; i++) img.setRGB(to[0] * S + i, to[1] * S + j, src.getRGB(from[0] + i / S, from[1] + j / S));
	}

	// ------------------------------------------------------------------ formes

	/** Toute la région. */
	public static Field all() {
		return (u, v) -> 1e9;
	}

	/** Rectangle (u0, v0) - (u1, v1). */
	public static Field rect(double u0, double v0, double u1, double v1) {
		return (u, v) -> Math.min(Math.min(u - u0, u1 - u), Math.min(v - v0, v1 - v));
	}

	/** Ellipse de centre (cu, cv), demi-axes (a, b). */
	public static Field ellipse(double cu, double cv, double a, double b) {
		return (u, v) -> {
			double x = (u - cu) / a, y = (v - cv) / b;
			return (1 - Math.sqrt(x * x + y * y)) * Math.min(a, b);
		};
	}

	public static Field union(Field... fs) {
		return (u, v) -> {
			double m = -1e9;
			for (Field f : fs) m = Math.max(m, f.at(u, v));
			return m;
		};
	}

	public static Field inter(Field a, Field b) {
		return (u, v) -> Math.min(a.at(u, v), b.at(u, v));
	}

	public static Field minus(Field a, Field b) {
		return (u, v) -> Math.min(a.at(u, v), -b.at(u, v));
	}

	/** Champ rétréci de k (k > 0) ou élargi (k < 0). */
	public static Field shrink(Field f, double k) {
		return (u, v) -> f.at(u, v) - k;
	}

	/**
	 * Langue de flamme : racine en (bu, bv), axe (du, dv) (normalisé ici), longueur len, demi-largeur max hw ; la pointe
	 * s'enroule vers le côté curl (-1..1, côté gauche / droit de l'axe), légère ondulation (wave, seed). Base arrondie,
	 * plus large vers le premier tiers, pointe effilée.
	 */
	public static Field tongue(double bu, double bv, double du, double dv, double len, double hw, double curl, double wave, int seed) {
		double n = Math.hypot(du, dv);
		double ax = du / n, ay = dv / n;
		double nx = -ay, ny = ax;
		return (u, v) -> {
			double px = u - bu, py = v - bv;
			double a = px * ax + py * ay, l = px * nx + py * ny;
			double s = a / len;
			if (s > 1) return -1;
			double prof;
			if (s < 0) {
				double cap = -a / (hw * 0.55);
				if (cap > 1) return -1;
				prof = Math.sqrt(1 - cap * cap) * 0.62;
			} else {
				double k = Math.min(1, (s + 0.2) / 1.2);
				prof = Math.pow(Math.sin(Math.PI * k), 0.62) * (1 - 0.22 * s);
			}
			double c = curl * hw * 1.25 * Math.pow(Math.max(0, s), 2.1) + wave * hw * 0.28 * Math.sin(Math.max(0, s) * 6.3 + seed);
			double h = hw * prof;
			return h - Math.abs(l - c);
		};
	}

	/** Langue verticale (racine en haut, pointe vers le bas : sens des plumes dans l'atlas). */
	public static Field down(double bu, double bv, double len, double hw, double curl, double wave, int seed) {
		return tongue(bu, bv, 0, 1, len, hw, curl, wave, seed);
	}

	/** Langue verticale pointe vers le HAUT (flamme qui monte). */
	public static Field up(double bu, double bv, double len, double hw, double curl, double wave, int seed) {
		return tongue(bu, bv, 0, -1, len, hw, curl, wave, seed);
	}

	/** Bande de largeur fixe autour d'une courbe u = cu + amp sin(v * freq + ph) (filament). */
	public static Field strand(double cu, double amp, double freq, double ph, double hw, double v0, double v1) {
		return (u, v) -> {
			if (v < v0 || v > v1) return -1;
			double t = (v - v0) / Math.max(1e-6, v1 - v0);
			double w = hw * Math.sin(Math.PI * Math.min(1, t * 1.1));
			return w - Math.abs(u - (cu + amp * Math.sin(v * freq + ph)));
		};
	}

	public static double hash(int x, int y, int seed) {
		return Paint.hash(x, y, seed);
	}
}
