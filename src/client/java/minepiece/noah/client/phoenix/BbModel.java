package minepiece.noah.client.phoenix;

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
 * Modèle Blockbench (.bbmodel, format « Generic Model ») lu tel quel par le jeu : groupes = os (pivot, rotation), cubes à
 * UV par face et rotation quelconque, animations à images clés (rotation / position / échelle, interpolation linéaire ou
 * catmull-rom, boucle / une fois / maintien). Le fichier est lu dans les ressources (assets/minepiece/phoenix/*.bbmodel) :
 * un pack de ressources peut donc le remplacer, et une retouche dans Blockbench est reprise telle quelle.
 *
 * Conventions de Blockbench : pixels, Y vers le haut, avant vers -Z, rotations en degrés appliquées dans l'ordre ZYX
 * autour de l'origine ; dans les animations, Blockbench inverse x et y des rotations et x des positions (on les remet ici).
 *
 * Conventions de nommage (lues par le rendu) : cubes « fp_ / fs_ / ft_ / fg_ / fw_ / fc_ » = plumes (primaire, secondaire,
 * queue, or, petite, couverture) qui portent une flamme à leur pointe ; cubes sans face « loc_* » = points d'où jaillit
 * une flamme ; cubes sans face « fr_* » = maillons d'une chaîne d'anneaux dorés (dessinés par PhoenixLayer) ; cubes
 * « toe / claw / pad / shin / tarsus / cuff / thigh » = serres éclairées normalement (le reste brille).
 */
public final class BbModel {
	public final String name;
	public final int texW, texH;
	public final List<Bone> bones = new ArrayList<>();
	public final Map<String, Integer> index = new HashMap<>();
	public final Map<String, Anim> anims = new HashMap<>();
	public final List<Feather> feathers = new ArrayList<>();
	/**
	 * Vrai pour un modèle entièrement fait de feu (phénix complet) : ses surfaces émissives ne sont pas assombries par
	 * l éclairage directionnel des entités (normale tournée vers le haut) : un feu brille de la même façon sous tous
	 * les angles.
	 */
	public boolean flatFire;

	public static final class Bone {
		public final String name;
		public final int id, parent;
		public final float ox, oy, oz, rx, ry, rz;
		final List<float[]> quads = new ArrayList<>();   // 4 x (x, y, z, u, v) + normale (3) + éclairé (1) = 24
		Bone(String name, int id, int parent, float[] o, float[] r) {
			this.name = name;
			this.id = id;
			this.parent = parent;
			ox = o[0]; oy = o[1]; oz = o[2];
			rx = r[0]; ry = r[1]; rz = r[2];
		}
	}

	/** Pointe de plume (ou localisateur de flamme) : base, pointe, type ('p', 's', 't', 'g', 'w', 'c', 'l' = localisateur). */
	public record Feather(int bone, float bx, float by, float bz, float tx, float ty, float tz, char kind, float width, boolean gold,
			float sx, float sy, float sz) {}

	public static final class Anim {
		public final String name;
		public final float length;
		public final int loop;   // 0 once, 1 loop, 2 hold
		/** os -> canal (0 rotation, 1 position, 2 échelle) -> images clés */
		final Map<Integer, Track[]> tracks = new HashMap<>();
		Anim(String name, float length, int loop) {
			this.name = name;
			this.length = length;
			this.loop = loop;
		}

		public float wrap(float t) {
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
		/** Animation en boucle dont la première image clé (t = 0) et la dernière (t = longueur) se raccordent. */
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
				// boucle fermée : voisins pris de l'autre côté du raccord (vitesse continue d'un cycle au suivant)
				float[] p0 = i > 0 ? values[i - 1] : cyclic ? values[n - 2] : values[0];
				float[] p3 = i + 2 < n ? values[i + 2] : cyclic ? values[1] : values[n - 1];
				float[] p1 = values[i], p2 = values[i + 1];
				for (int k = 0; k < 3; k++) {
					out[k] = catmull(p0[k], p1[k], p2[k], p3[k], f);
				}
			} else {
				for (int k = 0; k < 3; k++) {
					out[k] = values[i][k] + (values[i + 1][k] - values[i][k]) * f;
				}
			}
		}

		static float catmull(float p0, float p1, float p2, float p3, float t) {
			float t2 = t * t, t3 = t2 * t;
			return 0.5F * ((2 * p1) + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 + (-p0 + 3 * p1 - 3 * p2 + p3) * t3);
		}
	}

	private BbModel(String name, int texW, int texH) {
		this.name = name;
		this.texW = texW;
		this.texH = texH;
	}

	// ------------------------------------------------------------------ chargement

	public static BbModel load(String file) {
		return load("phoenix", file);
	}

	/** Idem, dans assets/minepiece/&lt;folder&gt;/ (ex. « doku » pour les hydres du Doku Doku no Mi). */
	public static BbModel load(String folder, String file) {
		Identifier id = MinePiece.id(folder + "/" + file + ".bbmodel");
		try {
			InputStream in = null;
			var rm = Minecraft.getInstance().getResourceManager();
			var res = rm.getResource(id);
			if (res.isPresent()) {
				in = res.get().open();
			}
			if (in == null) {
				in = BbModel.class.getResourceAsStream("/assets/minepiece/" + folder + "/" + file + ".bbmodel");
			}
			if (in == null) {
				throw new IllegalStateException("introuvable : " + id);
			}
			try (InputStreamReader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
				return parse(file, JsonParser.parseReader(r).getAsJsonObject());
			}
		} catch (Exception e) {
			MinePiece.LOGGER.error("Modèle Blockbench illisible : {}", id, e);
			return new BbModel(file, 16, 16);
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
				return 0.0F;   // expression Molang : non prise en charge (0)
			}
		}
	}

	static BbModel parse(String name, JsonObject root) {
		JsonObject res = root.getAsJsonObject("resolution");
		BbModel m = new BbModel(name, res.get("width").getAsInt(), res.get("height").getAsInt());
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
							t.times = new float[ks.size()];
							t.values = new float[ks.size()][];
							t.smooth = new boolean[ks.size()];
							for (int i = 0; i < ks.size(); i++) {
								t.times[i] = ks.get(i)[0];
								t.values[i] = new float[] {ks.get(i)[1], ks.get(i)[2], ks.get(i)[3]};
								t.smooth[i] = ks.get(i)[4] > 0;
							}
							int nk = ks.size();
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
		String cname = c.has("name") ? c.get("name").getAsString() : "";
		float[] from = vec(c.get("from")), to = vec(c.get("to")), origin = vec(c.get("origin")), rot = vec(c.get("rotation"));
		float inf = c.has("inflate") ? c.get("inflate").getAsFloat() : 0.0F;
		Matrix4f cm = new Matrix4f().translate(origin[0], origin[1], origin[2])
				.rotateZ((float) Math.toRadians(rot[2])).rotateY((float) Math.toRadians(rot[1])).rotateX((float) Math.toRadians(rot[0]))
				.translate(-origin[0], -origin[1], -origin[2]);
		float x1 = from[0] - inf, y1 = from[1] - inf, z1 = from[2] - inf, x2 = to[0] + inf, y2 = to[1] + inf, z2 = to[2] + inf;
		boolean lit = cname.startsWith("toe") || cname.startsWith("claw") || cname.startsWith("pad") || cname.startsWith("shin")
				|| cname.startsWith("tarsus") || cname.startsWith("cuff") || cname.startsWith("thigh");
		JsonObject faces = c.getAsJsonObject("faces");
		boolean any = false;
		int faceUsed = -1, faceCount = 0;
		float[] lastQ = null;
		for (int f = 0; f < 6; f++) {
			JsonObject fo = faces == null ? null : faces.getAsJsonObject(FACES[f]);
			if (fo == null || !fo.has("texture") || fo.get("texture").isJsonNull()) continue;
			JsonArray uv = fo.getAsJsonArray("uv");
			float u1 = uv.get(0).getAsFloat() / texW, v1 = uv.get(1).getAsFloat() / texH, u2 = uv.get(2).getAsFloat() / texW, v2 = uv.get(3).getAsFloat() / texH;
			if (u1 == u2 && v1 == v2) continue;
			float[][] p = corners(f, x1, y1, z1, x2, y2, z2);
			float[][] t = {{u1, v1}, {u2, v1}, {u2, v2}, {u1, v2}};
			int rotUv = fo.has("rotation") ? (fo.get("rotation").getAsInt() / 90) & 3 : 0;
			float[] q = new float[25];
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
			q[23] = lit ? 1 : 0;
			b.quads.add(q);
			any = true;
			faceUsed = f;
			faceCount++;
			lastQ = q;
		}
		// plaque à une seule face (plume, flamme) : à dessiner des deux côtés quand le rendu élimine les faces arrière
		if (faceCount == 1) lastQ[24] = 1;
		// plumes et localisateurs de flamme
		char kind = 0;
		if (cname.startsWith("loc_")) kind = 'l';
		else if (cname.length() > 3 && cname.charAt(0) == 'f' && cname.charAt(2) == '_') kind = cname.charAt(1);
		if (kind == 0) return;
		Vector3f base, tip, side = new Vector3f();
		float width;
		if (kind == 'l' && !any) {
			base = new Vector3f(from[0], from[1], from[2]);
			tip = new Vector3f(to[0], to[1], to[2]);
			width = 0;
		} else if (kind == 'r' && !any) {
			// maillons d'une chaîne d'anneaux dorés : segment de (from.y, from.z) à (to.y, to.z), diamètre = épaisseur en X
			float cx = (from[0] + to[0]) / 2;
			base = new Vector3f(cx, from[1], from[2]);
			tip = new Vector3f(cx, to[1], to[2]);
			width = Math.abs(to[0] - from[0]);
			feathers.add(new Feather(b.id, base.x, base.y, base.z, tip.x, tip.y, tip.z, kind, width, true, 0, 0, 0));
			return;
		} else if (faceUsed == 0) {      // plume pendante : pointe en bas
			float cx = (x1 + x2) / 2;
			base = cm.transformPosition(new Vector3f(cx, y2, z1), new Vector3f());
			tip = cm.transformPosition(new Vector3f(cx, y1, z1), new Vector3f());
			width = x2 - x1;
			cm.transformDirection(new Vector3f((x2 - x1) / 2, 0, 0), side);
		} else if (faceUsed == 4) {      // plume couchée : pointe vers +Z
			float cx = (x1 + x2) / 2;
			base = cm.transformPosition(new Vector3f(cx, y2, z1), new Vector3f());
			tip = cm.transformPosition(new Vector3f(cx, y2, z2), new Vector3f());
			width = x2 - x1;
			cm.transformDirection(new Vector3f((x2 - x1) / 2, 0, 0), side);
		} else {
			return;
		}
		boolean gold = kind == 'g' || cname.contains("streamer") || cname.contains("crest") || cname.contains("gold") || cname.startsWith("loc_crest")
				|| cname.startsWith("loc_tail");
		feathers.add(new Feather(b.id, base.x, base.y, base.z, tip.x, tip.y, tip.z, kind, width, gold, side.x, side.y, side.z));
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

		public BbModel model() {
			return BbModel.this;
		}

		/** Ajoute l'animation `name` échantillonnée à `time` secondes, avec le poids w (rotations / positions additives). */
		public Pose add(String name, float time, float w) {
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
			Integer b = index.get(bone);
			if (b != null) {
				rot[b * 3] += x;
				rot[b * 3 + 1] += y;
				rot[b * 3 + 2] += z;
			}
			return this;
		}

		public float scaleOf(String bone) {
			Integer b = index.get(bone);
			return b == null ? 1.0F : scale[b];
		}

		public float[] rotOf(String bone) {
			Integer b = index.get(bone);
			return b == null ? new float[3] : new float[] {rot[b * 3], rot[b * 3 + 1], rot[b * 3 + 2]};
		}
	}

	public boolean hasAnim(String name) {
		return anims.containsKey(name);
	}

	public float length(String name) {
		Anim a = anims.get(name);
		return a == null ? 0.0F : a.length;
	}

	/**
	 * Matrices de tous les os. roots : matrice de rattachement par os racine (null = root par défaut) ; un os rattaché
	 * (corps / jambes du joueur) ignore sa propre rotation animée (elle est appliquée au joueur lui-même).
	 */
	public Matrix4f[] matrices(Pose pose, Matrix4f root, Map<Integer, Matrix4f> attach) {
		Matrix4f[] out = new Matrix4f[bones.size()];
		for (Bone b : bones) {
			Matrix4f base;
			boolean attached = attach != null && attach.containsKey(b.id);
			if (attached) {
				base = attach.get(b.id);
			} else {
				base = b.parent < 0 ? root : out[b.parent];
			}
			int i = b.id;
			float s = pose == null ? 1.0F : pose.scale[i];
			if (s <= 0.0001F) s = 0.0001F;
			float px = pose == null ? 0 : pose.pos[i * 3], py = pose == null ? 0 : pose.pos[i * 3 + 1], pz = pose == null ? 0 : pose.pos[i * 3 + 2];
			float ax = b.rx, ay = b.ry, az = b.rz;
			if (pose != null && !attached) {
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

	/** Écrit tous les quads (après la transformation de chaque os). light : éclairage des parties « éclairées » (serres). */
	public void emit(VertexConsumer vc, PoseStack.Pose pose, Matrix4f[] mats, int color, int light, int overlay, boolean[] hidden) {
		Vector3f p = new Vector3f(), n = new Vector3f();
		for (Bone b : bones) {
			if (hidden != null && hidden[b.id]) continue;
			Matrix4f m = mats[b.id];
			if (m.m00() * m.m00() + m.m01() * m.m01() + m.m02() * m.m02() < 1.0E-10F) continue;   // échelle nulle
			for (float[] q : b.quads) {
				m.transformDirection(n.set(q[20], q[21], q[22])).normalize();
				int l = q[23] > 0 ? light : 0xF000F0;
				boolean flat = flatFire && q[23] == 0;
				for (int i = 0; i < 4; i++) {
					m.transformPosition(p.set(q[i * 5], q[i * 5 + 1], q[i * 5 + 2]));
					var v = vc.addVertex(pose, p.x, p.y, p.z).setColor(color).setUv(q[i * 5 + 3], q[i * 5 + 4]).setOverlay(overlay).setLight(l);
					if (flat) v.setNormal(0.0F, 1.0F, 0.0F);   // normale vers le ciel (repère du monde) : pleine lumière
					else v.setNormal(pose, n.x, n.y, n.z);
				}
				if (flat && q[24] > 0) {
					// envers de la plaque (ordre inversé) : avec un rendu qui élimine les faces arrière, chaque côté est
					// dessiné par sa propre face, éclairée comme l'endroit (sinon l'envers d'un feu serait sombre)
					for (int i = 3; i >= 0; i--) {
						m.transformPosition(p.set(q[i * 5], q[i * 5 + 1], q[i * 5 + 2]));
						vc.addVertex(pose, p.x, p.y, p.z).setColor(color).setUv(q[i * 5 + 3], q[i * 5 + 4]).setOverlay(overlay).setLight(l)
								.setNormal(0.0F, 1.0F, 0.0F);
					}
				}
			}
		}
	}

	/** Passe émissive (flammes du corps) : réécrit les quads « qui brillent » (pas les serres) avec la couleur donnée. */
	public void emitGlow(VertexConsumer vc, PoseStack.Pose pose, Matrix4f[] mats, int color) {
		emitGlow(vc, pose, mats, color, null);
	}

	/** Idem, seulement pour les os marqués dans only (null = tous). */
	public void emitGlow(VertexConsumer vc, PoseStack.Pose pose, Matrix4f[] mats, int color, boolean[] only) {
		Vector3f p = new Vector3f(), n = new Vector3f();
		for (Bone b : bones) {
			if (only != null && !only[b.id]) continue;
			Matrix4f m = mats[b.id];
			if (tiny(m)) continue;
			for (float[] q : b.quads) {
				if (q[23] > 0) continue;
				m.transformDirection(n.set(q[20], q[21], q[22])).normalize();
				for (int i = 0; i < 4; i++) {
					m.transformPosition(p.set(q[i * 5], q[i * 5 + 1], q[i * 5 + 2]));
					var v = vc.addVertex(pose, p.x, p.y, p.z).setColor(color).setUv(q[i * 5 + 3], q[i * 5 + 4])
							.setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY).setLight(0xF000F0);
					if (flatFire) v.setNormal(0.0F, 1.0F, 0.0F);
					else v.setNormal(pose, n.x, n.y, n.z);
				}
				if (flatFire && q[24] > 0) {
					// envers de la plaque : le feu (et son miroitement) se voit des deux côtés
					for (int i = 3; i >= 0; i--) {
						m.transformPosition(p.set(q[i * 5], q[i * 5 + 1], q[i * 5 + 2]));
						vc.addVertex(pose, p.x, p.y, p.z).setColor(color).setUv(q[i * 5 + 3], q[i * 5 + 4])
								.setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(0.0F, 1.0F, 0.0F);
					}
				}
			}
		}
	}

	/**
	 * Écrit les quads d'un seul os, des deux côtés, éclairés comme vus du ciel (plumes de la Tempête : jamais d'envers sombre
	 * avec un rendu qui élimine les faces arrière).
	 */
	public void emitBoneFlat(VertexConsumer vc, PoseStack.Pose pose, int bone, Matrix4f m, int color) {
		Vector3f p = new Vector3f();
		for (float[] q : bones.get(bone).quads) {
			for (int k = 0; k < 2; k++) {
				for (int j = 0; j < 4; j++) {
					int i = k == 0 ? j : 3 - j;
					m.transformPosition(p.set(q[i * 5], q[i * 5 + 1], q[i * 5 + 2]));
					vc.addVertex(pose, p.x, p.y, p.z).setColor(color).setUv(q[i * 5 + 3], q[i * 5 + 4])
							.setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(0.0F, 1.0F, 0.0F);
				}
			}
		}
	}

	/** Écrit les quads d'un seul os (et pas ses enfants) avec la matrice donnée (instances de plumes de la Tempête). */
	public void emitBone(VertexConsumer vc, PoseStack.Pose pose, int bone, Matrix4f m, int color, int light) {
		Vector3f p = new Vector3f(), n = new Vector3f();
		for (float[] q : bones.get(bone).quads) {
			m.transformDirection(n.set(q[20], q[21], q[22])).normalize();
			for (int i = 0; i < 4; i++) {
				m.transformPosition(p.set(q[i * 5], q[i * 5 + 1], q[i * 5 + 2]));
				vc.addVertex(pose, p.x, p.y, p.z).setColor(color).setUv(q[i * 5 + 3], q[i * 5 + 4])
						.setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, n.x, n.y, n.z);
			}
		}
	}

	/** Os masqués : un os et toute sa descendance (ex. ailes cachées pendant une transformation). */
	public boolean[] hide(String... names) {
		boolean[] h = new boolean[bones.size()];
		for (Bone b : bones) {
			boolean x = false;
			for (String n : names) if (b.name.equals(n)) x = true;
			h[b.id] = x || (b.parent >= 0 && h[b.parent]);
		}
		return h;
	}

	/** Vrai si l'os (ou un de ses parents) est masqué / d'échelle quasi nulle. */
	public static boolean tiny(Matrix4f m) {
		return m.m00() * m.m00() + m.m01() * m.m01() + m.m02() * m.m02() < 1.0E-6F;
	}
}
