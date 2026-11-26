import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/**
 * Retourne une épée d'un demi-tour autour de sa lame (axe x du modèle d'objet) dans les transformations des mains
 * (1re et 3e personne) d'un modèle d'objet : le tranchant et la courbure passent de l'autre côté, la poignée reste dans
 * la main. Utilisé pour que le Sandai Kitetsu (et ACE, dont l'affichage est repris du Kitetsu par MakeWeaponItem) soit
 * tenu dans le même sens que le Wado Ichimonji.
 *
 *   java tools/RollSwordDisplay.java src/client/resources/assets/minepiece/models/item/sandai_kitetsu.json
 *
 * ItemTransform : rotation Euler XYZ (R = Rx * Ry * Rz) ; nouvelle rotation R * Rx(180). Main gauche : le jeu inverse y et
 * z, on réécrit donc la main gauche comme le miroir de la droite.
 */
public class RollSwordDisplay {
	public static void main(String[] a) throws Exception {
		Path p = Path.of(a[0]);
		String s = Files.readString(p, StandardCharsets.UTF_8);
		for (String view : new String[] {"firstperson", "thirdperson"}) {
			Pattern pr = Pattern.compile("(\"" + view + "_righthand\"\\s*:\\s*\\{\\s*\"rotation\"\\s*:\\s*\\[)([^\\]]*)(\\])");
			Matcher m = pr.matcher(s);
			if (!m.find()) throw new IllegalStateException("pas de " + view + "_righthand dans " + p);
			String[] v = m.group(2).split(",");
			double[] e = roll(Double.parseDouble(v[0].trim()), Double.parseDouble(v[1].trim()), Double.parseDouble(v[2].trim()));
			s = s.substring(0, m.start(2)) + fmt(e[0]) + ", " + fmt(e[1]) + ", " + fmt(e[2]) + s.substring(m.end(2));
			Pattern pl = Pattern.compile("(\"" + view + "_lefthand\"\\s*:\\s*\\{\\s*\"rotation\"\\s*:\\s*\\[)([^\\]]*)(\\])");
			Matcher ml = pl.matcher(s);
			if (ml.find()) s = s.substring(0, ml.start(2)) + fmt(e[0]) + ", " + fmt(-e[1]) + ", " + fmt(-e[2]) + s.substring(ml.end(2));
			System.out.printf(Locale.ROOT, "%s : %s -> %s, %s, %s%n", view, m.group(2), fmt(e[0]), fmt(e[1]), fmt(e[2]));
		}
		Files.writeString(p, s, StandardCharsets.UTF_8);
	}

	/** Euler XYZ (degrés) de Rx(x) Ry(y) Rz(z) Rx(180). */
	static double[] roll(double x, double y, double z) {
		double[][] r = mul(mul(mul(rx(x), ry(y)), rz(z)), rx(180));
		// R = Rx Ry Rz : r[0][2] = sin(y)
		double ey = Math.asin(Math.max(-1, Math.min(1, r[0][2])));
		double ex = Math.atan2(-r[1][2], r[2][2]);
		double ez = Math.atan2(-r[0][1], r[0][0]);
		return new double[] {Math.toDegrees(ex), Math.toDegrees(ey), Math.toDegrees(ez)};
	}

	static double[][] rx(double d) { double a = Math.toRadians(d); return new double[][] {{1, 0, 0}, {0, Math.cos(a), -Math.sin(a)}, {0, Math.sin(a), Math.cos(a)}}; }
	static double[][] ry(double d) { double a = Math.toRadians(d); return new double[][] {{Math.cos(a), 0, Math.sin(a)}, {0, 1, 0}, {-Math.sin(a), 0, Math.cos(a)}}; }
	static double[][] rz(double d) { double a = Math.toRadians(d); return new double[][] {{Math.cos(a), -Math.sin(a), 0}, {Math.sin(a), Math.cos(a), 0}, {0, 0, 1}}; }

	static double[][] mul(double[][] a, double[][] b) {
		double[][] c = new double[3][3];
		for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) for (int k = 0; k < 3; k++) c[i][j] += a[i][k] * b[k][j];
		return c;
	}

	static String fmt(double v) {
		double r = Math.round(v * 1000) / 1000.0;
		if (Math.abs(r) < 1e-9) r = 0;
		return String.format(Locale.ROOT, "%.3f", r).replaceAll("0+$", "").replaceAll("\\.$", ".0");
	}
}
