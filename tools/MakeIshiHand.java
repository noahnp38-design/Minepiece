import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Ishi Ishi no Mi, « Mains de pierre » : génère le modèle 3D d'une main de pierre géante (paume, avant-bras, quatre doigts
 * recourbés vers la paume, pouce) pour chaque matière de roche (textures item/fx/ishi_rock_*).
 * Repère : la main pointe vers +Y, la paume regarde +Z, les doigts se referment vers +Z.
 * Lancer : java tools/MakeIshiHand.java (depuis la racine du projet).
 */
public class MakeIshiHand {
	static final String[] MATS = {"stone", "deepslate", "andesite", "tuff", "cobble", "sandstone"};
	static final Path ROOT = Path.of("src/client/resources/assets/minepiece");

	record Box(String name, double[] from, double[] to, String axis, double angle, double[] origin) {}

	public static void main(String[] args) throws Exception {
		List<Box> boxes = new ArrayList<>();
		// avant-bras qui sort du sol, poignet, paume
		boxes.add(new Box("forearm", v(4.5, -14, 4.5), v(11.5, -1, 11.5), null, 0, null));
		boxes.add(new Box("forearm_rock", v(3.5, -12, 6), v(6.5, -5, 10), "y", 22.5, v(5, -8, 8)));
		boxes.add(new Box("wrist", v(3.5, -2, 4.5), v(12.5, 1, 11.5), null, 0, null));
		boxes.add(new Box("palm", v(2.5, 0, 4.5), v(13.5, 11, 11.0), null, 0, null));
		boxes.add(new Box("palm_back", v(3.5, 2, 3.5), v(12.5, 10, 5), null, 0, null));
		boxes.add(new Box("knuckles", v(2.5, 9, 4.0), v(13.5, 12, 9.5), null, 0, null));
		// doigts : deux phalanges, la première inclinée de 22,5° vers la paume, la seconde de 45° (angle négatif = vers +Z)
		double[] fx = {2.6, 5.4, 8.2, 11.0};
		double[] l1 = {6.0, 7.0, 7.5, 6.0};
		double[] l2 = {5.0, 6.0, 6.0, 4.5};
		double w = 2.6;
		double d = 3.0;
		for (int i = 0; i < 4; i++) {
			double x0 = fx[i];
			double by = 11.0;
			double bz = 7.0;
			boxes.add(new Box("finger" + i + "_a", v(x0, by, bz - d / 2), v(x0 + w, by + l1[i], bz + d / 2), "x", -22.5, v(x0 + w / 2, by, bz)));
			double ty = by + l1[i] * Math.cos(Math.toRadians(22.5));
			double tz = bz + l1[i] * Math.sin(Math.toRadians(22.5));
			boxes.add(new Box("finger" + i + "_b", v(x0 + 0.15, ty - 0.8, tz - (d - 0.3) / 2), v(x0 + w - 0.15, ty + l2[i], tz + (d - 0.3) / 2),
					"x", -45, v(x0 + w / 2, ty - 0.8, tz)));
		}
		// pouce, sur le côté, recourbé vers la paume
		boxes.add(new Box("thumb_a", v(13.0, 1.0, 6.0), v(16.0, 8.0, 9.5), "z", -22.5, v(13.0, 1.0, 7.75)));
		boxes.add(new Box("thumb_b", v(15.0, 6.5, 7.0), v(17.6, 11.5, 10.0), "x", -45, v(16.3, 6.5, 8.5)));

		for (String m : MATS) {
			String name = "ishi_hand_" + m;
			StringBuilder sb = new StringBuilder();
			sb.append("{\"textures\":{\"0\":\"minepiece:item/fx/ishi_rock_").append(m)
					.append("\",\"particle\":\"minepiece:item/fx/ishi_rock_").append(m).append("\"},\"elements\":[");
			for (int i = 0; i < boxes.size(); i++) {
				if (i > 0) {
					sb.append(',');
				}
				element(sb, boxes.get(i), i);
			}
			sb.append("]}");
			Files.writeString(ROOT.resolve("models/item/fx/" + name + ".json"), sb.toString());
			Files.writeString(ROOT.resolve("items/fx/" + name + ".json"),
					"{\n \"model\": {\n  \"type\": \"minecraft:model\",\n  \"model\": \"minepiece:item/fx/" + name + "\"\n }\n}\n");
		}
		System.out.println("ok : " + boxes.size() + " éléments x " + MATS.length + " matières");
	}

	static double[] v(double... a) {
		return a;
	}

	static void element(StringBuilder sb, Box b, int seed) {
		sb.append("{\"name\":\"").append(b.name).append("\",\"from\":").append(arr(b.from)).append(",\"to\":").append(arr(b.to)).append(",\"faces\":{");
		String[] faces = {"north", "south", "east", "west", "up", "down"};
		double sx = b.to[0] - b.from[0], sy = b.to[1] - b.from[1], sz = b.to[2] - b.from[2];
		for (int f = 0; f < faces.length; f++) {
			double fw, fh;
			switch (f) {
				case 0, 1 -> { fw = sx; fh = sy; }
				case 2, 3 -> { fw = sz; fh = sy; }
				default -> { fw = sx; fh = sz; }
			}
			// zone de la texture de roche variée d'un élément à l'autre (UV en 0..16)
			fw = Math.min(16, fw);
			fh = Math.min(16, fh);
			double u = ((seed * 5 + f * 3) % 8) * (16 - fw) / 8.0;
			double vv = ((seed * 3 + f * 7) % 8) * (16 - fh) / 8.0;
			if (f > 0) {
				sb.append(',');
			}
			sb.append('"').append(faces[f]).append("\":{\"uv\":").append(arr(new double[] {u, vv, u + fw, vv + fh})).append(",\"texture\":\"#0\"}");
		}
		sb.append('}');
		if (b.axis != null) {
			sb.append(",\"rotation\":{\"angle\":").append(fmt(b.angle)).append(",\"axis\":\"").append(b.axis).append("\",\"origin\":").append(arr(b.origin)).append('}');
		}
		sb.append('}');
	}

	static String arr(double[] a) {
		StringBuilder sb = new StringBuilder("[");
		for (int i = 0; i < a.length; i++) {
			if (i > 0) {
				sb.append(',');
			}
			sb.append(fmt(a[i]));
		}
		return sb.append(']').toString();
	}

	static String fmt(double x) {
		return String.format(Locale.ROOT, "%.3f", x).replaceAll("0+$", "").replaceAll("\\.$", ".0");
	}
}
