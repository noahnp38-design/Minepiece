import java.util.*;

/**
 * Mini-structure d'un modèle Blockbench (format « Generic Model » / free) : groupes (os) avec pivot et rotation, cubes
 * avec UV par face, animations à images clés. Sait s'écrire en .bbmodel (ouvrable dans Blockbench 4.x) et sert aussi au
 * rendu logiciel des aperçus (Render).
 *
 * Conventions (identiques à Blockbench) : unités = pixels, Y vers le haut, l'avant du personnage regarde -Z (nord).
 * Rotation des groupes / cubes en degrés, ordre ZYX (R = Rz * Ry * Rx), autour de "origin".
 */
public final class Bb {
	public static final String[] FACES = {"north", "east", "south", "west", "up", "down"};

	/** Une face : rectangle UV en pixels de texture (u1, v1, u2, v2), index de texture ; null = face absente. */
	public static final class Face {
		public double u1, v1, u2, v2;
		public int tex;
		public Face(double u1, double v1, double u2, double v2, int tex) {
			this.u1 = u1; this.v1 = v1; this.u2 = u2; this.v2 = v2; this.tex = tex;
		}
	}

	public static final class Cube {
		public String name;
		public double[] from, to, origin = new double[3], rot = new double[3];
		public double inflate;
		public final Face[] faces = new Face[6];
		public final String uuid = uuid();
		public Cube(String name, double[] from, double[] to) { this.name = name; this.from = from; this.to = to; }
		public Cube rot(double x, double y, double z, double[] o) { rot = new double[] {x, y, z}; origin = o.clone(); return this; }
		public Cube face(int i, double u1, double v1, double u2, double v2, int tex) { faces[i] = new Face(u1, v1, u2, v2, tex); return this; }
		public double sx() { return to[0] - from[0]; }
		public double sy() { return to[1] - from[1]; }
		public double sz() { return to[2] - from[2]; }
	}

	public static final class Group {
		public String name;
		public double[] origin, rot = new double[3];
		public final List<Object> children = new ArrayList<>();
		public final String uuid = uuid();
		public Group(String name, double[] origin) { this.name = name; this.origin = origin.clone(); }
		public Group add(Object o) { children.add(o); return this; }
		public Group group(String name, double x, double y, double z) { Group g = new Group(name, new double[] {x, y, z}); children.add(g); return g; }
		public Group rot(double x, double y, double z) { rot = new double[] {x, y, z}; return this; }
	}

	/** Image clé : temps (s), valeur (effective : pour la rotation, ce que l'os subit vraiment, en degrés). */
	public record Key(double time, double x, double y, double z, String interp) {}

	public static final class Anim {
		public final String name;
		public String loop = "loop";
		public double length;
		/** os -> canal ("rotation" / "position" / "scale") -> images clés */
		public final Map<String, Map<String, List<Key>>> bones = new LinkedHashMap<>();
		public final String uuid = uuid();
		public Anim(String name, double length, String loop) { this.name = name; this.length = length; this.loop = loop; }

		public Anim key(String bone, String channel, double t, double x, double y, double z) {
			return key(bone, channel, t, x, y, z, "catmullrom");
		}

		public Anim key(String bone, String channel, double t, double x, double y, double z, String interp) {
			bones.computeIfAbsent(bone, b -> new LinkedHashMap<>()).computeIfAbsent(channel, c -> new ArrayList<>())
					.add(new Key(t, x, y, z, interp));
			return this;
		}

		/** Rotation constante (pose) sur toute l'animation. */
		public Anim pose(String bone, double x, double y, double z) {
			key(bone, "rotation", 0, x, y, z, "linear");
			return this;
		}

		/** Rotation (degrés effectifs) à t (interpolation linéaire ou catmull-rom). */
		public double[] sample(String bone, String channel, double t) {
			Map<String, List<Key>> m = bones.get(bone);
			if (m == null || !m.containsKey(channel)) return null;
			List<Key> ks = new ArrayList<>(m.get(channel));
			ks.sort(Comparator.comparingDouble(Key::time));
			if (ks.size() == 1 || t <= ks.get(0).time()) return vec(ks.get(0));
			if (t >= ks.get(ks.size() - 1).time()) return vec(ks.get(ks.size() - 1));
			for (int i = 0; i < ks.size() - 1; i++) {
				Key a = ks.get(i), b = ks.get(i + 1);
				if (t >= a.time() && t <= b.time()) {
					double f = (t - a.time()) / Math.max(1e-9, b.time() - a.time());
					if ("catmullrom".equals(b.interp()) || "catmullrom".equals(a.interp())) {
						int n = ks.size();
						// boucle fermée (première image = dernière) : les voisins se prennent de l'autre côté du raccord,
						// la vitesse est continue d'un cycle à l'autre (pas d'à-coup)
						boolean cyc = "loop".equals(loop) && n >= 3 && ks.get(0).time() <= 1e-4 && Math.abs(ks.get(n - 1).time() - length) < 1e-3;
						Key p0 = i > 0 ? ks.get(i - 1) : cyc ? ks.get(n - 2) : ks.get(0);
						Key p3 = i + 2 < n ? ks.get(i + 2) : cyc ? ks.get(1) : ks.get(n - 1);
						return new double[] {cr(p0.x(), a.x(), b.x(), p3.x(), f), cr(p0.y(), a.y(), b.y(), p3.y(), f), cr(p0.z(), a.z(), b.z(), p3.z(), f)};
					}
					return new double[] {a.x() + (b.x() - a.x()) * f, a.y() + (b.y() - a.y()) * f, a.z() + (b.z() - a.z()) * f};
				}
			}
			return vec(ks.get(ks.size() - 1));
		}

		private static double[] vec(Key k) { return new double[] {k.x(), k.y(), k.z()}; }

		private static double cr(double p0, double p1, double p2, double p3, double t) {
			double t2 = t * t, t3 = t2 * t;
			return 0.5 * ((2 * p1) + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 + (-p0 + 3 * p1 - 3 * p2 + p3) * t3);
		}
	}

	public static final class Tex {
		public final String name;
		public final java.awt.image.BufferedImage img;
		public final String uuid = uuid();
		public Tex(String name, java.awt.image.BufferedImage img) { this.name = name; this.img = img; }
	}

	public static final class Model {
		public final String name;
		public final Group root;
		public final List<Tex> textures = new ArrayList<>();
		public final List<Anim> anims = new ArrayList<>();
		public int texW, texH;
		public Model(String name, int texW, int texH) {
			this.name = name;
			this.texW = texW;
			this.texH = texH;
			this.root = new Group(name, new double[3]);
		}

		public Anim anim(String n, double len, String loop) {
			Anim a = new Anim(n, len, loop);
			anims.add(a);
			return a;
		}

		public Anim findAnim(String n) {
			for (Anim a : anims) if (a.name.equals(n)) return a;
			return null;
		}

		public Group find(String n) { return find(root, n); }

		private static Group find(Group g, String n) {
			if (g.name.equals(n)) return g;
			for (Object o : g.children) if (o instanceof Group c) { Group r = find(c, n); if (r != null) return r; }
			return null;
		}

		public List<Cube> allCubes() {
			List<Cube> out = new ArrayList<>();
			collect(root, out);
			return out;
		}

		private static void collect(Group g, List<Cube> out) {
			for (Object o : g.children) {
				if (o instanceof Cube c) out.add(c);
				else if (o instanceof Group c) collect(c, out);
			}
		}

		public int cubeCount() { return allCubes().size(); }
	}

	// ------------------------------------------------------------------ écriture .bbmodel

	private static final Random RNG = new Random(0xB10EB12DL);

	public static String uuid() {
		return new UUID(RNG.nextLong(), RNG.nextLong()).toString();
	}

	static String n(double d) {
		if (Math.abs(d - Math.rint(d)) < 1e-6) return Long.toString(Math.round(d));
		String s = String.format(Locale.ROOT, "%.4f", d);
		s = s.replaceAll("0+$", "");
		return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
	}

	static String arr(double... v) {
		StringBuilder sb = new StringBuilder("[");
		for (int i = 0; i < v.length; i++) sb.append(i > 0 ? ", " : "").append(n(v[i]));
		return sb.append("]").toString();
	}

	static String q(String s) { return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""; }

	public static String toBbmodel(Model m) throws Exception {
		StringBuilder sb = new StringBuilder();
		sb.append("{\n\"meta\": {\"format_version\": \"4.10\", \"model_format\": \"free\", \"box_uv\": false},\n");
		sb.append("\"name\": ").append(q(m.name)).append(",\n\"model_identifier\": \"\",\n\"visible_box\": [1, 1, 0],\n");
		sb.append("\"variable_placeholders\": \"\",\n\"variable_placeholder_buttons\": [],\n\"timeline_setups\": [],\n\"unhandled_root_fields\": {},\n");
		sb.append("\"resolution\": {\"width\": ").append(m.texW).append(", \"height\": ").append(m.texH).append("},\n");
		sb.append("\"elements\": [\n");
		List<Cube> cubes = m.allCubes();
		for (int i = 0; i < cubes.size(); i++) {
			Cube c = cubes.get(i);
			sb.append("{\"name\": ").append(q(c.name)).append(", \"box_uv\": false, \"rescale\": false, \"locked\": false, \"light_emission\": 0, ")
					.append("\"render_order\": \"default\", \"allow_mirror_modeling\": true, ")
					.append("\"from\": ").append(arr(c.from)).append(", \"to\": ").append(arr(c.to)).append(", \"autouv\": 0, \"color\": 0, ");
			if (c.inflate != 0) sb.append("\"inflate\": ").append(n(c.inflate)).append(", ");
			sb.append("\"origin\": ").append(arr(c.origin)).append(", ");
			if (c.rot[0] != 0 || c.rot[1] != 0 || c.rot[2] != 0) sb.append("\"rotation\": ").append(arr(c.rot)).append(", ");
			sb.append("\"faces\": {");
			boolean first = true;
			for (int f = 0; f < 6; f++) {
				Face fc = c.faces[f];
				if (!first) sb.append(", ");
				first = false;
				if (fc == null) {
					sb.append(q(FACES[f])).append(": {\"uv\": [0, 0, 0, 0], \"texture\": null}");
				} else {
					sb.append(q(FACES[f])).append(": {\"uv\": ").append(arr(fc.u1, fc.v1, fc.u2, fc.v2)).append(", \"texture\": ").append(fc.tex).append("}");
				}
			}
			sb.append("}, \"type\": \"cube\", \"uuid\": ").append(q(c.uuid)).append("}");
			sb.append(i < cubes.size() - 1 ? ",\n" : "\n");
		}
		sb.append("],\n\"outliner\": [\n");
		List<Object> top = m.root.children;
		for (int i = 0; i < top.size(); i++) {
			writeNode(sb, top.get(i), 1);
			sb.append(i < top.size() - 1 ? ",\n" : "\n");
		}
		sb.append("],\n\"textures\": [\n");
		for (int i = 0; i < m.textures.size(); i++) {
			Tex t = m.textures.get(i);
			java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
			javax.imageio.ImageIO.write(t.img, "png", bo);
			String b64 = Base64.getEncoder().encodeToString(bo.toByteArray());
			sb.append("{\"path\": \"\", \"name\": ").append(q(t.name)).append(", \"folder\": \"\", \"namespace\": \"\", \"id\": ").append(q(String.valueOf(i)))
					.append(", \"width\": ").append(t.img.getWidth()).append(", \"height\": ").append(t.img.getHeight())
					.append(", \"uv_width\": ").append(m.texW).append(", \"uv_height\": ").append(m.texH)
					.append(", \"particle\": false, \"use_as_default\": ").append(i == 0).append(", \"layers_enabled\": false, \"sync_to_project\": \"\", ")
					.append("\"render_mode\": \"default\", \"render_sides\": \"auto\", \"frame_time\": 1, \"frame_order_type\": \"loop\", \"frame_order\": \"\", ")
					.append("\"frame_interpolate\": false, \"visible\": true, \"internal\": true, \"saved\": false, \"uuid\": ").append(q(t.uuid))
					.append(", \"relative_path\": \"\", \"source\": \"data:image/png;base64,").append(b64).append("\"}");
			sb.append(i < m.textures.size() - 1 ? ",\n" : "\n");
		}
		sb.append("],\n\"animations\": [\n");
		for (int i = 0; i < m.anims.size(); i++) {
			Anim a = m.anims.get(i);
			sb.append("{\"uuid\": ").append(q(a.uuid)).append(", \"name\": ").append(q(a.name)).append(", \"loop\": ").append(q(a.loop))
					.append(", \"override\": false, \"length\": ").append(n(a.length)).append(", \"snapping\": 20, \"selected\": false, ")
					.append("\"anim_time_update\": \"\", \"blend_weight\": \"\", \"start_delay\": \"\", \"loop_delay\": \"\", \"animators\": {\n");
			int bi = 0;
			for (Map.Entry<String, Map<String, List<Key>>> be : a.bones.entrySet()) {
				Group g = m.find(be.getKey());
				if (g == null) throw new IllegalStateException("animation " + a.name + " : os inconnu " + be.getKey());
				sb.append(bi++ > 0 ? ",\n" : "").append("  ").append(q(g.uuid)).append(": {\"name\": ").append(q(g.name)).append(", \"type\": \"bone\", \"keyframes\": [");
				int ki = 0;
				for (Map.Entry<String, List<Key>> ce : be.getValue().entrySet()) {
					for (Key k : ce.getValue()) {
						double x = k.x(), y = k.y(), z = k.z();
						// Blockbench applique les rotations animées en x et y inversés (et la position en x inversé) :
						// on écrit donc la valeur qui donne, dans Blockbench comme dans le jeu, la rotation voulue.
						if (ce.getKey().equals("rotation")) { x = -x; y = -y; }
						if (ce.getKey().equals("position")) { x = -x; }
						sb.append(ki++ > 0 ? ", " : "").append("{\"channel\": ").append(q(ce.getKey())).append(", \"data_points\": [{\"x\": ").append(q(n(x)))
								.append(", \"y\": ").append(q(n(y))).append(", \"z\": ").append(q(n(z))).append("}], \"uuid\": ").append(q(uuid()))
								.append(", \"time\": ").append(n(k.time())).append(", \"color\": -1, \"interpolation\": ").append(q(k.interp())).append("}");
					}
				}
				sb.append("]}");
			}
			sb.append("\n}}");
			sb.append(i < m.anims.size() - 1 ? ",\n" : "\n");
		}
		sb.append("]\n}\n");
		return sb.toString();
	}

	private static void writeNode(StringBuilder sb, Object o, int depth) {
		if (o instanceof Cube c) {
			sb.append(q(c.uuid));
			return;
		}
		Group g = (Group) o;
		sb.append("{\"name\": ").append(q(g.name)).append(", \"origin\": ").append(arr(g.origin)).append(", \"color\": 0, \"uuid\": ").append(q(g.uuid))
				.append(", \"export\": true, \"mirror_uv\": false, \"isOpen\": ").append(depth < 2).append(", \"locked\": false, \"visibility\": true, \"autouv\": 0");
		if (g.rot[0] != 0 || g.rot[1] != 0 || g.rot[2] != 0) sb.append(", \"rotation\": ").append(arr(g.rot));
		sb.append(", \"children\": [");
		for (int i = 0; i < g.children.size(); i++) {
			if (i > 0) sb.append(", ");
			writeNode(sb, g.children.get(i), depth + 1);
		}
		sb.append("]}");
	}
}
