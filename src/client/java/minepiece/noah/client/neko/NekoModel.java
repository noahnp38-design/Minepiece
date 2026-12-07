package minepiece.noah.client.neko;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Modèle Blockbench du Neko Neko no Mi (.bbmodel, format « Generic Model »), lu tel quel dans
 * assets/minepiece/neko/*.bbmodel : une retouche faite dans Blockbench (cubes, UV, animations) est reprise sans
 * conversion. Groupes = os (pivot, rotation ZYX), cubes à UV par face, animations à images clés (rotation, position,
 * échelle uniforme ; linéaire ou catmull-rom ; boucle, une fois, maintien). Toutes les faces sont éclairées par le monde.
 *
 * Blockbench inverse x et y des rotations animées et x des positions animées : on les remet à l'endroit ici.
 */
public final class NekoModel {
	public final String name;
	public final int texW, texH;
	public final List<Bone> bones = new ArrayList<>();
	public final Map<String, Integer> index = new HashMap<>();
	public final Map<String, Anim> anims = new HashMap<>();

	public static final class Bone {
		public final String name;
		public final int id, parent;
		public final float ox, oy, oz, rx, ry, rz;
		/** Quads : 4 x (x, y, z, u, v) puis la normale (3). */
		final List<float[]> quads = new ArrayList<>();

		Bone(String name, int id, int parent, float[] o, float[] r) {
			this.name = name;
			this.id = id;
			this.parent = parent;
			ox = o[0];
			oy = o[1];
			oz = o[2];
			rx = r[0];
			ry = r[1];
			rz = r[2];
		}
	}

	public static final class Anim {
		public final String name;
		public final float length;
		/** 0 une fois, 1 boucle, 2 maintien. */
		public final int loop;
		final Map<Integer, Track[]> tracks = new HashMap<>();

		Anim(String name, float length, int loop) {
			this.name = name;
			this.length = length;
			this.loop = loop;
		}

		float wrap(float t) {
			if (loop == 1 && length > 0) {
				t %= length;
				return t < 0 ? t + length : t;
			}
			return Math.max(0.0F, Math.min(length, t));
		}
	}

	static final class Track {
		float[] times;
		float[][] values;
		boolean[] smooth;
		boolean cyclic;

		void sample(float t, float[] out) {
			int n = times.length;
			if (n == 1 || t <= times[0]) {
				System.arraycopy(values[0], 0, out, 0, 3);
				return;
			}
			if (t >= times[n - 1]) {
				System.arraycopy(values[n - 1], 0, out, 0, 3);
				return;
			}
			int i = 0;
			while (i < n - 2 && t > times[i + 1]) i++;
			float f = (t - times[i]) / Math.max(1.0E-6F, times[i + 1] - times[i]);
			if (smooth[i] || smooth[i + 1]) {
				float[] p0 = i > 0 ? values[i - 1] : cyclic ? values[n - 2] : values[0];
				float[] p3 = i + 2 < n ? values[i + 2] : cyclic ? values[1] : values[n - 1];
				float[] p1 = values[i], p2 = values[i + 1];
				float f2 = f * f, f3 = f2 * f;
				for (int k = 0; k < 3; k++) {
					out[k] = 0.5F * ((2 * p1[k]) + (-p0[k] + p2[k]) * f + (2 * p0[k] - 5 * p1[k] + 4 * p2[k] - p3[k]) * f2
							+ (-p0[k] + 3 * p1[k] - 3 * p2[k] + p3[k]) * f3);
				}
			} else {
				for (int k = 0; k < 3; k++) out[k] = values[i][k] + (values[i + 1][k] - values[i][k]) * f;
			}
		}
	}

	private NekoModel(String name, int texW, int texH) {
		this.name = name;
		this.texW = texW;
		this.texH = texH;
	}

	// ------------------------------------------------------------------ chargement

	/** assets/minepiece/neko/&lt;file&gt;.bbmodel (un pack de ressources peut le remplacer) ; modèle vide s'il est illisible. */
	public static NekoModel load(String file) {
		Identifier id = MinePiece.id("neko/" + file + ".bbmodel");
		try {
			InputStream in = null;
			var res = Minecraft.getInstance().getResourceManager().getResource(id);
			if (res.isPresent()) in = res.get().open();
			if (in == null) in = NekoModel.class.getResourceAsStream("/assets/minepiece/neko/" + file + ".bbmodel");
			if (in == null) throw new IllegalStateException("introuvable : " + id);
			try (InputStreamReader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
				return parse(file, JsonParser.parseReader(r).getAsJsonObject());
			}
		} catch (Exception e) {
			MinePiece.LOGGER.error("Modèle Blockbench du Neko Neko no Mi illisible : {}", id, e);
			return new NekoModel(file, 16, 16);
		}
	}

	public boolean isEmpty() {
		return bones.isEmpty();
	}

	private static float[] vec(JsonElement e) {
		if (e == null || !e.isJsonArray()) return new float[3];
		JsonArray a = e.getAsJsonArray();
		return new float[] {a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat()};
	}

	private static float num(JsonElement e) {
		if (e == null || e.isJsonNull()) return 0.0F;
		try {
			return e.getAsFloat();
		} catch (NumberFormatException ex) {
			try {
				return Float.parseFloat(e.getAsString().trim());
			} catch (NumberFormatException ex2) {
				return 0.0F;   // expression Molang : non prise en charge
			}
		}
	}

	static NekoModel parse(String name, JsonObject root) {
		JsonObject res = root.getAsJsonObject("resolution");
		NekoModel m = new NekoModel(name, res.get("width").getAsInt(), res.get("height").getAsInt());
		Map<String, JsonObject> cubes = new HashMap<>();
		for (JsonElement e : root.getAsJsonArray("elements")) {
			JsonObject o = e.getAsJsonObject();
			cubes.put(o.get("uuid").getAsString(), o);
		}
		Map<String, Integer> uuidToBone = new HashMap<>();
		for (JsonElement e : root.getAsJsonArray("outliner")) {
			if (e.isJsonObject()) m.addGroup(e.getAsJsonObject(), -1, cubes, uuidToBone);
		}
		if (root.has("animations")) {
			for (JsonElement e : root.getAsJsonArray("animations")) {
				JsonObject a = e.getAsJsonObject();
				String loop = a.has("loop") ? a.get("loop").getAsString() : "once";
				Anim an = new Anim(a.get("name").getAsString(), a.get("length").getAsFloat(), loop.equals("loop") ? 1 : loop.equals("hold") ? 2 : 0);
				JsonObject animators = a.getAsJsonObject("animators");
				if (animators != null) {
					for (Map.Entry<String, JsonElement> ae : animators.entrySet()) {
						Integer bone = uuidToBone.get(ae.getKey());
						JsonObject ao = ae.getValue().getAsJsonObject();
						if (bone == null && ao.has("name")) bone = m.index.get(ao.get("name").getAsString());
						if (bone == null || !ao.has("keyframes")) continue;
						Map<Integer, List<float[]>> byCh = new HashMap<>();
						for (JsonElement ke : ao.getAsJsonArray("keyframes")) {
							JsonObject k = ke.getAsJsonObject();
							String ch = k.get("channel").getAsString();
							int c = ch.equals("rotation") ? 0 : ch.equals("position") ? 1 : ch.equals("scale") ? 2 : -1;
							if (c < 0) continue;
							JsonObject dp = k.getAsJsonArray("data_points").get(0).getAsJsonObject();
							float x = num(dp.get("x")), y = num(dp.get("y")), z = num(dp.get("z"));
							if (c == 0) {
								x = -x;
								y = -y;
							}
							if (c == 1) x = -x;
							boolean smooth = k.has("interpolation") && k.get("interpolation").getAsString().equals("catmullrom");
							byCh.computeIfAbsent(c, q -> new ArrayList<>()).add(new float[] {k.get("time").getAsFloat(), x, y, z, smooth ? 1 : 0});
						}
						Track[] tracks = new Track[3];
						for (Map.Entry<Integer, List<float[]>> ce : byCh.entrySet()) {
							List<float[]> ks = ce.getValue();
							ks.sort((p, q) -> Float.compare(p[0], q[0]));
							Track t = new Track();
							int nk = ks.size();
							t.times = new float[nk];
							t.values = new float[nk][];
							t.smooth = new boolean[nk];
							for (int i = 0; i < nk; i++) {
								t.times[i] = ks.get(i)[0];
								t.values[i] = new float[] {ks.get(i)[1], ks.get(i)[2], ks.get(i)[3]};
								t.smooth[i] = ks.get(i)[4] > 0;
							}
							t.cyclic = an.loop == 1 && nk >= 3 && t.times[0] <= 1.0E-4F && Math.abs(t.times[nk - 1] - an.length) < 1.0E-3F;
							tracks[ce.getKey()] = t;
						}
						an.tracks.put(bone, tracks);
					}
				}
				m.anims.put(an.name, an);
			}
		}
		return m;
	}

	private void addGroup(JsonObject g, int parent, Map<String, JsonObject> cubes, Map<String, Integer> uuidToBone) {
		String bname = g.get("name").getAsString();
		Bone b = new Bone(bname, bones.size(), parent, vec(g.get("origin")), vec(g.get("rotation")));
		bones.add(b);
		index.put(bname, b.id);
		if (g.has("uuid")) uuidToBone.put(g.get("uuid").getAsString(), b.id);
		for (JsonElement ch : g.getAsJsonArray("children")) {
			if (ch.isJsonPrimitive()) {
				JsonObject c = cubes.get(ch.getAsString());
				if (c != null) addCube(b, c);
			} else if (ch.isJsonObject()) {
				addGroup(ch.getAsJsonObject(), b.id, cubes, uuidToBone);
			}
		}
	}

	private static final String[] FACES = {"north", "east", "south", "west", "up", "down"};
	private static final float[][] NORMALS = {{0, 0, -1}, {1, 0, 0}, {0, 0, 1}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}};

	private void addCube(Bone b, JsonObject c) {
		float[] from = vec(c.get("from")), to = vec(c.get("to")), origin = vec(c.get("origin")), rot = vec(c.get("rotation"));
		float inf = c.has("inflate") ? c.get("inflate").getAsFloat() : 0.0F;
		Matrix4f cm = new Matrix4f().translate(origin[0], origin[1], origin[2])
				.rotateZ((float) Math.toRadians(rot[2])).rotateY((float) Math.toRadians(rot[1])).rotateX((float) Math.toRadians(rot[0]))
				.translate(-origin[0], -origin[1], -origin[2]);
		float x1 = from[0] - inf, y1 = from[1] - inf, z1 = from[2] - inf, x2 = to[0] + inf, y2 = to[1] + inf, z2 = to[2] + inf;
		JsonObject faces = c.getAsJsonObject("faces");
		for (int f = 0; f < 6; f++) {
			JsonObject fo = faces == null ? null : faces.getAsJsonObject(FACES[f]);
			if (fo == null || !fo.has("texture") || fo.get("texture").isJsonNull()) continue;
			JsonArray uv = fo.getAsJsonArray("uv");
			float u1 = uv.get(0).getAsFloat() / texW, v1 = uv.get(1).getAsFloat() / texH, u2 = uv.get(2).getAsFloat() / texW, v2 = uv.get(3).getAsFloat() / texH;
			if (u1 == u2 && v1 == v2) continue;
			float[][] p = corners(f, x1, y1, z1, x2, y2, z2);
			float[][] t = {{u1, v1}, {u2, v1}, {u2, v2}, {u1, v2}};
			int rotUv = fo.has("rotation") ? (fo.get("rotation").getAsInt() / 90) & 3 : 0;
			float[] q = new float[23];
			Vector3f n = cm.transformDirection(new Vector3f(NORMALS[f][0], NORMALS[f][1], NORMALS[f][2]), new Vector3f()).normalize();
			// ordre inverse (sens trigonométrique vu de l'extérieur)
			for (int i = 0; i < 4; i++) {
				int src = 3 - i;
				Vector3f v = cm.transformPosition(new Vector3f(p[src][0], p[src][1], p[src][2]), new Vector3f());
				float[] tt = t[(src + 4 - rotUv) & 3];
				q[i * 5] = v.x;
				q[i * 5 + 1] = v.y;
				q[i * 5 + 2] = v.z;
				q[i * 5 + 3] = tt[0];
				q[i * 5 + 4] = tt[1];
			}
			q[20] = n.x;
			q[21] = n.y;
			q[22] = n.z;
			b.quads.add(q);
		}
	}

	private static float[][] corners(int f, float x1, float y1, float z1, float x2, float y2, float z2) {
		return switch (f) {
			case 0 -> new float[][] {{x2, y2, z1}, {x1, y2, z1}, {x1, y1, z1}, {x2, y1, z1}};
			case 1 -> new float[][] {{x2, y2, z2}, {x2, y2, z1}, {x2, y1, z1}, {x2, y1, z2}};
			case 2 -> new float[][] {{x1, y2, z2}, {x2, y2, z2}, {x2, y1, z2}, {x1, y1, z2}};
			case 3 -> new float[][] {{x1, y2, z1}, {x1, y2, z2}, {x1, y1, z2}, {x1, y1, z1}};
			case 4 -> new float[][] {{x1, y2, z1}, {x2, y2, z1}, {x2, y2, z2}, {x1, y2, z2}};
			default -> new float[][] {{x1, y1, z2}, {x2, y1, z2}, {x2, y1, z1}, {x1, y1, z1}};
		};
	}

	// ------------------------------------------------------------------ poses

	/** Pose : par os, rotation ajoutée (degrés), décalage (pixels), échelle (multiplicative). */
	public final class Pose {
		public final float[] rot = new float[bones.size() * 3];
		public final float[] pos = new float[bones.size() * 3];
		public final float[] scale = new float[bones.size()];
		private final float[] tmp = new float[3];

		public Pose() {
			java.util.Arrays.fill(scale, 1.0F);
		}

		/**
		 * Ajoute l'animation « name » échantillonnée à « time » secondes, avec le poids w (tout est additif ; un poids négatif
		 * joue la pose en miroir de signe, comme le virage du léopard vers la gauche).
		 */
		public Pose add(String name, float time, float w) {
			Anim a = anims.get(name);
			if (a == null || Math.abs(w) <= 0.0001F) return this;
			float t = a.wrap(time);
			for (Map.Entry<Integer, Track[]> e : a.tracks.entrySet()) {
				int b = e.getKey();
				Track[] tr = e.getValue();
				if (tr[0] != null) {
					tr[0].sample(t, tmp);
					rot[b * 3] += tmp[0] * w;
					rot[b * 3 + 1] += tmp[1] * w;
					rot[b * 3 + 2] += tmp[2] * w;
				}
				if (tr[1] != null) {
					tr[1].sample(t, tmp);
					pos[b * 3] += tmp[0] * w;
					pos[b * 3 + 1] += tmp[1] * w;
					pos[b * 3 + 2] += tmp[2] * w;
				}
				if (tr[2] != null) {
					tr[2].sample(t, tmp);
					scale[b] *= 1.0F + (tmp[0] - 1.0F) * w;
				}
			}
			return this;
		}

		public Pose rot(String bone, float x, float y, float z) {
			Integer b = index.get(bone);
			if (b != null) {
				rot[b * 3] += x;
				rot[b * 3 + 1] += y;
				rot[b * 3 + 2] += z;
			}
			return this;
		}
	}

	public float length(String anim) {
		Anim a = anims.get(anim);
		return a == null ? 0.0F : a.length;
	}

	/** Matrices de tous les os (les parents avant les enfants : ordre de lecture du fichier). */
	public Matrix4f[] matrices(Pose pose, Matrix4f root) {
		Matrix4f[] out = new Matrix4f[bones.size()];
		for (Bone b : bones) {
			Matrix4f base = b.parent < 0 ? root : out[b.parent];
			int i = b.id;
			float s = pose == null ? 1.0F : Math.max(1.0E-4F, pose.scale[i]);
			float px = pose == null ? 0 : pose.pos[i * 3], py = pose == null ? 0 : pose.pos[i * 3 + 1], pz = pose == null ? 0 : pose.pos[i * 3 + 2];
			float ax = b.rx, ay = b.ry, az = b.rz;
			if (pose != null) {
				ax += pose.rot[i * 3];
				ay += pose.rot[i * 3 + 1];
				az += pose.rot[i * 3 + 2];
			}
			out[i] = new Matrix4f(base).translate(b.ox + px, b.oy + py, b.oz + pz)
					.rotateZ((float) Math.toRadians(az)).rotateY((float) Math.toRadians(ay)).rotateX((float) Math.toRadians(ax))
					.scale(s).translate(-b.ox, -b.oy, -b.oz);
		}
		return out;
	}

	/** Écrit tous les quads, éclairés par le monde (light), avec le voile rouge des dégâts (overlay). */
	public void emit(VertexConsumer vc, PoseStack.Pose pose, Matrix4f[] mats, int color, int light, int overlay) {
		Vector3f p = new Vector3f(), n = new Vector3f();
		for (Bone b : bones) {
			Matrix4f m = mats[b.id];
			for (float[] q : b.quads) {
				m.transformDirection(n.set(q[20], q[21], q[22])).normalize();
				for (int i = 0; i < 4; i++) {
					m.transformPosition(p.set(q[i * 5], q[i * 5 + 1], q[i * 5 + 2]));
					vc.addVertex(pose, p.x, p.y, p.z).setColor(color).setUv(q[i * 5 + 3], q[i * 5 + 4]).setOverlay(overlay).setLight(light)
							.setNormal(pose, n.x, n.y, n.z);
				}
			}
		}
	}
}
