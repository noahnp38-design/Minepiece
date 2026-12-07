package minepiece.noah.client.magu;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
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
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Modèles 3D du Magu Magu no Mi : fichiers Blockbench (.bbmodel, assets/minepiece/magu/) lus tels quels — os nommés
 * (pivot, rotation), cubes à UV par face, animations à images clés (rotation / position / échelle, linéaire ou
 * catmull-rom, boucle / une fois / maintien). Un pack de ressources peut les remplacer.
 *
 * Rendu en deux passes, comme un matériau émissif :
 *  1. diffuse (textures/fx/magu/&lt;nom&gt;.png) : la croûte et la roche, ÉCLAIRÉES par la lumière du monde (sombres la nuit) ;
 *  2. émissive (textures/fx/magu/&lt;nom&gt;_glow.png) : bande verticale de 8 images où la lave coule, dessinée en pleine
 *     lumière avec ses vraies couleurs (rouge, orange, jaune, croûte noire) par-dessus la croûte sombre, plus une passe
 *     additive quand elle est surchauffée ; pour les débris de roche, seules les fissures brillent (additif). Les images
 *     sont fondues l'une dans l'autre (deux passes pondérées) pour un écoulement continu.
 *
 * Conventions de Blockbench : pixels, Y vers le haut, avant vers -Z, rotations ZYX autour de l'origine ; dans les
 * animations Blockbench inverse x et y des rotations et x des positions (remis à l'endroit ici).
 */
public final class MaguModel {
	public static final int FRAMES = 8;
	/** Vitesse de circulation du magma (images par seconde). */
	public static final float FPS = 6.0F;

	public final String name;
	public final int texW, texH;
	public final Identifier diffuse, glow;
	final List<Bone> bones = new ArrayList<>();
	final Map<String, Integer> index = new HashMap<>();
	final Map<String, Anim> anims = new HashMap<>();

	static final class Bone {
		final String name;
		final int id, parent;
		final float ox, oy, oz, rx, ry, rz;
		final List<float[]> quads = new ArrayList<>();   // 4 x (x, y, z, u, v) + normale (3)
		/** Centre (moyenne des cubes) : point d'émission des particules de l'os. */
		final float[] center = new float[3];
		int cubes;
		Bone(String name, int id, int parent, float[] o, float[] r) {
			this.name = name;
			this.id = id;
			this.parent = parent;
			ox = o[0]; oy = o[1]; oz = o[2];
			rx = r[0]; ry = r[1]; rz = r[2];
		}
	}

	static final class Anim {
		final float length;
		final int loop;   // 0 une fois, 1 boucle, 2 maintien
		final Map<Integer, Track[]> tracks = new HashMap<>();
		Anim(float length, int loop) {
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
				for (int k = 0; k < 3; k++) {
					float t2 = f * f, t3 = t2 * f;
					out[k] = 0.5F * ((2 * p1[k]) + (-p0[k] + p2[k]) * f + (2 * p0[k] - 5 * p1[k] + 4 * p2[k] - p3[k]) * t2
							+ (-p0[k] + 3 * p1[k] - 3 * p2[k] + p3[k]) * t3);
				}
			} else {
				for (int k = 0; k < 3; k++) {
					out[k] = values[i][k] + (values[i + 1][k] - values[i][k]) * f;
				}
			}
		}
	}

	private MaguModel(String name, int texW, int texH) {
		this.name = name;
		this.texW = texW;
		this.texH = texH;
		this.diffuse = MinePiece.id("textures/fx/magu/" + name + ".png");
		this.glow = MinePiece.id("textures/fx/magu/" + name + "_glow.png");
	}

	// ------------------------------------------------------------------ cache

	private static final Map<String, MaguModel> CACHE = new HashMap<>();

	public static final String FIST = "dai_funka_fist", HOUND = "inugami_guren_hound", RIGHT_ARM = "magma_right_arm", LEFT_ARM = "magma_left_arm",
			MEIGO = "meigo_hand", METEOR = "ryusei_kazan_meteor", PUDDLE = "magma_puddle", FRAGMENT = "volcanic_fragment";

	public static MaguModel get(String name) {
		return CACHE.computeIfAbsent(name, MaguModel::load);
	}

	public static void clearCache() {
		CACHE.clear();
	}

	// ------------------------------------------------------------------ chargement

	private static MaguModel load(String file) {
		Identifier id = MinePiece.id("magu/" + file + ".bbmodel");
		try {
			InputStream in = null;
			var res = Minecraft.getInstance().getResourceManager().getResource(id);
			if (res.isPresent()) {
				in = res.get().open();
			}
			if (in == null) {
				in = MaguModel.class.getResourceAsStream("/assets/minepiece/magu/" + file + ".bbmodel");
			}
			if (in == null) {
				throw new IllegalStateException("introuvable : " + id);
			}
			try (InputStreamReader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
				return parse(file, JsonParser.parseReader(r).getAsJsonObject());
			}
		} catch (Exception e) {
			MinePiece.LOGGER.error("Modèle du Magu Magu no Mi illisible : {}", id, e);
			return new MaguModel(file, 16, 16);
		}
	}

	private static float[] vec(JsonElement e) {
		if (e == null || !e.isJsonArray()) {
			return new float[3];
		}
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
				return 0.0F;
			}
		}
	}

	private static MaguModel parse(String name, JsonObject root) {
		JsonObject res = root.getAsJsonObject("resolution");
		MaguModel m = new MaguModel(name, res.get("width").getAsInt(), res.get("height").getAsInt());
		Map<String, JsonObject> cubes = new HashMap<>();
		for (JsonElement e : root.getAsJsonArray("elements")) {
			JsonObject o = e.getAsJsonObject();
			cubes.put(o.get("uuid").getAsString(), o);
		}
		Map<String, Integer> uuidToBone = new HashMap<>();
		for (JsonElement e : root.getAsJsonArray("outliner")) {
			if (e.isJsonObject()) {
				m.addGroup(e.getAsJsonObject(), -1, cubes, uuidToBone);
			}
		}
		for (Bone b : m.bones) {
			if (b.cubes > 0) {
				for (int k = 0; k < 3; k++) b.center[k] /= b.cubes;
			} else {
				b.center[0] = b.ox;
				b.center[1] = b.oy;
				b.center[2] = b.oz;
			}
		}
		if (root.has("animations")) {
			for (JsonElement e : root.getAsJsonArray("animations")) {
				JsonObject a = e.getAsJsonObject();
				String loop = a.has("loop") ? a.get("loop").getAsString() : "once";
				Anim an = new Anim(a.get("length").getAsFloat(), loop.equals("loop") ? 1 : loop.equals("hold") ? 2 : 0);
				JsonObject animators = a.getAsJsonObject("animators");
				if (animators != null) {
					for (Map.Entry<String, JsonElement> ae : animators.entrySet()) {
						Integer bone = uuidToBone.get(ae.getKey());
						JsonObject ao = ae.getValue().getAsJsonObject();
						if (bone == null && ao.has("name")) {
							bone = m.index.get(ao.get("name").getAsString());
						}
						if (bone == null) continue;
						Map<Integer, List<float[]>> byCh = new HashMap<>();
						for (JsonElement ke : ao.getAsJsonArray("keyframes")) {
							JsonObject k = ke.getAsJsonObject();
							String ch = k.get("channel").getAsString();
							int c = ch.equals("rotation") ? 0 : ch.equals("position") ? 1 : ch.equals("scale") ? 2 : -1;
							if (c < 0) continue;
							JsonObject dp = k.getAsJsonArray("data_points").get(0).getAsJsonObject();
							float x = num(dp.get("x")), y = num(dp.get("y")), z = num(dp.get("z"));
							if (c == 0) { x = -x; y = -y; }
							if (c == 1) { x = -x; }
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
				m.anims.put(a.get("name").getAsString(), an);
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
		b.center[0] += (x1 + x2) / 2;
		b.center[1] += (y1 + y2) / 2;
		b.center[2] += (z1 + z2) / 2;
		b.cubes++;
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

	public int bone(String name) {
		Integer b = index.get(name);
		return b == null ? -1 : b;
	}

	public boolean hasAnim(String name) {
		return anims.containsKey(name);
	}

	/** Pose : par os, rotation ajoutée (degrés), décalage (pixels), échelle (multiplicative), os cachés. */
	public final class Pose {
		final float[] rot = new float[bones.size() * 3];
		final float[] pos = new float[bones.size() * 3];
		final float[] scale = new float[bones.size()];
		final boolean[] hidden = new boolean[bones.size()];
		private final float[] tmp = new float[3];

		public Pose() {
			Arrays.fill(scale, 1.0F);
		}

		public MaguModel model() {
			return MaguModel.this;
		}

		/** Ajoute l'animation name échantillonnée à time secondes avec le poids w. */
		public Pose anim(String name, float time, float w) {
			Anim a = anims.get(name);
			if (a == null || w <= 0.0001F) return this;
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
			int b = bone(bone);
			if (b >= 0) {
				rot[b * 3] += x;
				rot[b * 3 + 1] += y;
				rot[b * 3 + 2] += z;
			}
			return this;
		}

		public Pose move(String bone, float x, float y, float z) {
			int b = bone(bone);
			if (b >= 0) {
				pos[b * 3] += x;
				pos[b * 3 + 1] += y;
				pos[b * 3 + 2] += z;
			}
			return this;
		}

		public Pose scale(String bone, float s) {
			int b = bone(bone);
			if (b >= 0) {
				scale[b] *= s;
			}
			return this;
		}

		/** Cache un os et toute sa descendance. */
		public Pose hide(String bone) {
			int b = bone(bone);
			if (b >= 0) {
				hidden[b] = true;
			}
			return this;
		}

		/** Cache les os dont le nom commence par prefix (fragments, coulures...). */
		public Pose hidePrefix(String prefix) {
			for (Bone b : bones) {
				if (b.name.startsWith(prefix)) {
					hidden[b.id] = true;
				}
			}
			return this;
		}
	}

	public Pose pose() {
		return new Pose();
	}

	/** Matrices des os (pixels Blockbench), à partir de root. */
	public Matrix4f[] matrices(Pose pose, Matrix4f root) {
		Matrix4f[] out = new Matrix4f[bones.size()];
		for (Bone b : bones) {
			int i = b.id;
			Matrix4f base = b.parent < 0 ? root : out[b.parent];
			float s = pose == null ? 1.0F : pose.scale[i];
			if (s <= 0.0001F) s = 0.0001F;
			float px = 0, py = 0, pz = 0, ax = b.rx, ay = b.ry, az = b.rz;
			if (pose != null) {
				px = pose.pos[i * 3];
				py = pose.pos[i * 3 + 1];
				pz = pose.pos[i * 3 + 2];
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

	/** Position (pixels du modèle) du centre d'un os après la pose : pour attacher des particules à une partie. */
	public Vector3f boneCenter(Matrix4f[] mats, String bone) {
		int b = bone(bone);
		if (b < 0) {
			return new Vector3f();
		}
		Bone bb = bones.get(b);
		return mats[b].transformPosition(new Vector3f(bb.center[0], bb.center[1], bb.center[2]));
	}

	public Vector3f bonePoint(Matrix4f[] mats, String bone, float x, float y, float z) {
		int b = bone(bone);
		return b < 0 ? new Vector3f(x, y, z) : mats[b].transformPosition(new Vector3f(x, y, z));
	}

	public List<String> boneNames(String prefix) {
		List<String> out = new ArrayList<>();
		for (Bone b : bones) {
			if (b.name.startsWith(prefix)) out.add(b.name);
		}
		return out;
	}

	// ------------------------------------------------------------------ rendu

	private boolean hiddenChain(Pose pose, Bone b) {
		if (pose == null) return false;
		for (Bone x = b; x != null; x = x.parent >= 0 ? bones.get(x.parent) : null) {
			if (pose.hidden[x.id]) return true;
		}
		return false;
	}

	private void emit(VertexConsumer vc, PoseStack.Pose ps, Matrix4f[] mats, Pose pose, int color, int light, float vScale, float vOffset) {
		Vector3f p = new Vector3f(), n = new Vector3f();
		for (Bone b : bones) {
			Matrix4f m = mats[b.id];
			if (b.quads.isEmpty() || hiddenChain(pose, b) || m.m00() * m.m00() + m.m01() * m.m01() + m.m02() * m.m02() < 1.0E-8F) continue;
			for (float[] q : b.quads) {
				m.transformDirection(n.set(q[20], q[21], q[22])).normalize();
				for (int i = 0; i < 4; i++) {
					m.transformPosition(p.set(q[i * 5], q[i * 5 + 1], q[i * 5 + 2]));
					vc.addVertex(ps, p.x, p.y, p.z).setColor(color).setUv(q[i * 5 + 3], q[i * 5 + 4] * vScale + vOffset)
							.setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(ps, n.x, n.y, n.z);
				}
			}
		}
	}

	/**
	 * Dessine le modèle. La pile ps est placée à l'origine du modèle, orientée comme dans Blockbench (Y vers le haut,
	 * avant vers -Z), en blocs : le modèle est réduit de 1/16 ici.
	 * @param light   éclairage du monde pour la croûte (passe diffuse)
	 * @param tint    couleur ARGB de la passe diffuse (assombrir une croûte refroidie, transparence)
	 * @param glow    intensité de la passe émissive (0 = magma figé, 1 = normal, plus = surchauffé)
	 * @param time    temps (secondes) de la circulation du magma
	 */
	public void draw(PoseStack ps, SubmitNodeCollector col, Pose pose, int light, int tint, float glow, float time) {
		if (bones.isEmpty()) {
			return;
		}
		// la croûte de roche sombre (éclairée par le monde) est toujours dessinée ; la lueur ne brille que dans les fissures,
		// les joints entre les plaques et la lave à nu : c'est le contraste croûte noire / magma qui fait la matière
		float fade = (tint >>> 24) / 255.0F;
		drawDiffuse(ps, col, pose, light, tint);
		drawGlow(ps, col, pose, glow, time, fade);
	}

	/** Passe diffuse seule (croûte éclairée par le monde). */
	public void drawDiffuse(PoseStack ps, SubmitNodeCollector col, Pose pose, int light, int tint) {
		if (bones.isEmpty() || (tint >>> 24) < 3) {
			return;
		}
		ps.pushPose();
		ps.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
		Matrix4f[] mats = matrices(pose, new Matrix4f());
		boolean translucent = (tint >>> 24) < 250;
		col.submitCustomGeometry(ps, translucent ? RenderTypes.entityTranslucent(diffuse) : RenderTypes.entityCutoutCull(diffuse),
				(p, vc) -> emit(vc, p, mats, pose, tint, light, 1.0F, 0.0F));
		ps.popPose();
	}

	/**
	 * Passe émissive seule : la texture de lueur animée (8 images), deux images voisines fondues l'une dans l'autre. Les
	 * os cachés par la pose ne sont pas dessinés : on peut refroidir un modèle partie par partie (flaques).
	 */
	public void drawGlow(PoseStack ps, SubmitNodeCollector col, Pose pose, float glow, float time) {
		drawGlow(ps, col, pose, glow, time, 1.0F);
	}

	/** fade : opacité de l'objet (la couche de lave s'efface avec lui). */
	public void drawGlow(PoseStack ps, SubmitNodeCollector col, Pose pose, float glow, float time, float fade) {
		if (bones.isEmpty() || glow <= 0.01F) {
			return;
		}
		ps.pushPose();
		ps.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
		Matrix4f[] mats = matrices(pose, new Matrix4f());
		float f = time * FPS;
		int f0 = Math.floorMod((int) Math.floor(f), FRAMES), f1 = (f0 + 1) % FRAMES;
		float k = f - (float) Math.floor(f);
		// texture à fond transparent (rendu « eyes » mélangé par transparence en 26.3) : l'intensité passe par l'opacité ;
		// au-delà de 1 (surchauffe), une seconde passe par-dessus
		for (int pass = 0; pass < 2 && glow - pass > 0.01F; pass++) {
			float a = Math.min(1.0F, glow - pass) * fade;
			float a0 = a * (1 - k), a1 = a * k;
			if (a0 > 0.01F) {
				int c0 = grey(a0);
				col.submitCustomGeometry(ps, RenderTypes.eyes(this.glow), (p, vc) -> emit(vc, p, mats, pose, c0, 0xF000F0, 1.0F / FRAMES, (float) f0 / FRAMES));
			}
			if (a1 > 0.01F) {
				int c1 = grey(a1);
				col.submitCustomGeometry(ps, RenderTypes.eyes(this.glow), (p, vc) -> emit(vc, p, mats, pose, c1, 0xF000F0, 1.0F / FRAMES, (float) f1 / FRAMES));
			}
		}
		ps.popPose();
	}

	/** Blanc d'opacité k pour les passes de lueur (rendu « eyes »). */
	static int grey(float k) {
		// passes « eyes » : en 26.3 ce rendu mélange par transparence, l'intensité passe donc par l'opacité (blanc à k)
		int v = Math.max(0, Math.min(255, Math.round(k * 255)));
		return v << 24 | 0xFFFFFF;
	}

	/** Les matrices du dernier appel ne sont pas gardées : version qui les renvoie (points d'attache, particules). */
	public Matrix4f[] drawAndGet(PoseStack ps, SubmitNodeCollector col, Pose pose, int light, int tint, float glow, float time) {
		draw(ps, col, pose, light, tint, glow, time);
		return matrices(pose, new Matrix4f());
	}
}
