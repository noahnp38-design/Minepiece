package minepiece.noah.client.blackleg;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import minepiece.noah.MinePiece;

/**
 * Données de la Jambe Noire faites dans Blender (tools/blender/blackleg/make_diable_jambe.py), lues une fois :
 * <ul>
 *   <li>squelette (assets/minepiece/blackleg/skeleton.json) : 20 os, tête de chaque os au repos (px du modèle Minecraft :
 *       cou en 0, pieds en y = 24, y vers le bas, avant en -z), points d'attache des effets, maillage du joueur (bras larges
 *       ou fins) dont chaque sommet suit un ou deux os (poids) ;</li>
 *   <li>animations (assets/minepiece/blackleg/anim/&lt;nom&gt;.json, 60 images / s) : pour chaque image et chaque os,
 *       tête posée (px du modèle, relative au joueur) et rotation depuis le repos (quaternion, axes du modèle).</li>
 * </ul>
 */
public final class BlackLegRig {
	public static final int FPS = 60;
	/** Valeurs par os dans une image : tête x y z, quaternion x y z w. */
	public static final int STRIDE = 7;

	/** Os (même ordre que les colonnes des animations). */
	public static final int ROOT = 0, PELVIS = 1, SPINE = 2, CHEST = 3, NECK = 4, HEAD = 5,
			UPPER_ARM_R = 7, FOREARM_R = 8, HAND_R = 9, THIGH_R = 10, SHIN_R = 11, FOOT_R = 12,
			UPPER_ARM_L = 14, FOREARM_L = 15, HAND_L = 16, THIGH_L = 17, SHIN_L = 18, FOOT_L = 19;

	public record Attach(String name, int bone, float x, float y, float z) {}

	/** Pièce du maillage : quads de 4 sommets, 8 valeurs par sommet (x y z u v os a, os b, poids de b). */
	public record Part(String name, boolean outer, float[] verts, float[] normals) {
		public int quads() {
			return this.verts.length / 32;
		}
	}

	public record Skeleton(String[] bones, float[] rest, Attach[] attach, Part[] wide, Part[] slim) {
		public int bone(String name) {
			for (int i = 0; i < this.bones.length; i++) {
				if (this.bones[i].equals(name)) {
					return i;
				}
			}
			return -1;
		}

		public Attach attach(String name) {
			for (Attach a : this.attach) {
				if (a.name.equals(name)) {
					return a;
				}
			}
			return null;
		}
	}

	/** Clé de la caméra de cinématique : image, œil et point regardé (px, repère perso relatif au joueur), champ (degrés). */
	public record CamKey(float frame, float ex, float ey, float ez, float tx, float ty, float tz, float fov) {}

	public record Anim(String name, int frames, boolean loop, float[] data, float[] eventFrames, String[] eventNames, CamKey[] camera) {
		/** Durée en ticks (20 / s). */
		public float ticks() {
			return (this.frames - 1) / 3.0F;
		}

		/** Image (fractionnaire) de l'événement nommé, ou -1. */
		public float event(String name) {
			for (int i = 0; i < this.eventNames.length; i++) {
				if (this.eventNames[i].equals(name)) {
					return this.eventFrames[i];
				}
			}
			return -1.0F;
		}
	}

	private static Skeleton skeleton;
	private static final Map<String, Anim> ANIMS = new HashMap<>();

	private BlackLegRig() {}

	public static Skeleton skeleton() {
		if (skeleton == null) {
			skeleton = loadSkeleton();
		}
		return skeleton;
	}

	public static Anim anim(String name) {
		synchronized (ANIMS) {
			return ANIMS.computeIfAbsent(name, BlackLegRig::loadAnim);
		}
	}

	private static JsonObject read(String path) {
		try (InputStream in = BlackLegRig.class.getResourceAsStream(path)) {
			if (in == null) {
				MinePiece.LOGGER.error("Jambe Noire : fichier absent {}", path);
				return null;
			}
			return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
		} catch (Exception e) {
			MinePiece.LOGGER.error("Jambe Noire : fichier illisible {}", path, e);
			return null;
		}
	}

	private static Skeleton loadSkeleton() {
		JsonObject o = read("/assets/" + MinePiece.MOD_ID + "/blackleg/skeleton.json");
		if (o == null) {
			return new Skeleton(new String[0], new float[0], new Attach[0], new Part[0], new Part[0]);
		}
		JsonArray bones = o.getAsJsonArray("bones");
		String[] names = new String[bones.size()];
		float[] rest = new float[bones.size() * 3];
		for (int i = 0; i < bones.size(); i++) {
			JsonObject b = bones.get(i).getAsJsonObject();
			names[i] = b.get("name").getAsString();
			JsonArray h = b.getAsJsonArray("head");
			for (int k = 0; k < 3; k++) {
				rest[i * 3 + k] = h.get(k).getAsFloat();
			}
		}
		JsonArray at = o.getAsJsonArray("attach");
		Attach[] attach = new Attach[at.size()];
		for (int i = 0; i < at.size(); i++) {
			JsonObject a = at.get(i).getAsJsonObject();
			JsonArray p = a.getAsJsonArray("pos");
			attach[i] = new Attach(a.get("name").getAsString(), a.get("bone").getAsInt(), p.get(0).getAsFloat(), p.get(1).getAsFloat(),
					p.get(2).getAsFloat());
		}
		JsonObject mesh = o.getAsJsonObject("mesh");
		return new Skeleton(names, rest, attach, parts(mesh.getAsJsonArray("wide")), parts(mesh.getAsJsonArray("slim")));
	}

	private static Part[] parts(JsonArray arr) {
		Part[] out = new Part[arr.size()];
		for (int i = 0; i < arr.size(); i++) {
			JsonObject p = arr.get(i).getAsJsonObject();
			JsonArray quads = p.getAsJsonArray("quads");
			float[] v = new float[quads.size() * 32];
			int n = 0;
			for (JsonElement q : quads) {
				for (JsonElement vert : q.getAsJsonArray()) {
					JsonArray a = vert.getAsJsonArray();
					for (int k = 0; k < 8; k++) {
						v[n++] = a.get(k).getAsFloat();
					}
				}
			}
			out[i] = new Part(p.get("name").getAsString(), p.get("outer").getAsBoolean(), v, restNormals(v));
		}
		// normales tournées vers l'extérieur de chaque pièce (centre de la pièce au repos)
		return out;
	}

	/** Normale de chaque quad au repos, orientée vers l'extérieur (à l'opposé du centre de la pièce). */
	private static float[] restNormals(float[] v) {
		int quads = v.length / 32;
		float cx = 0, cy = 0, cz = 0;
		for (int i = 0; i < quads * 4; i++) {
			cx += v[i * 8];
			cy += v[i * 8 + 1];
			cz += v[i * 8 + 2];
		}
		int nv = Math.max(1, quads * 4);
		cx /= nv;
		cy /= nv;
		cz /= nv;
		float[] n = new float[quads * 3];
		for (int q = 0; q < quads; q++) {
			int b = q * 32;
			float ax = v[b + 16] - v[b], ay = v[b + 17] - v[b + 1], az = v[b + 18] - v[b + 2];
			float bx = v[b + 24] - v[b + 8], by = v[b + 25] - v[b + 9], bz = v[b + 26] - v[b + 10];
			float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
			float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
			if (len < 1.0E-6F) {
				continue;
			}
			nx /= len;
			ny /= len;
			nz /= len;
			float mx = (v[b] + v[b + 8] + v[b + 16] + v[b + 24]) * 0.25F - cx;
			float my = (v[b + 1] + v[b + 9] + v[b + 17] + v[b + 25]) * 0.25F - cy;
			float mz = (v[b + 2] + v[b + 10] + v[b + 18] + v[b + 26]) * 0.25F - cz;
			if (nx * mx + ny * my + nz * mz < 0) {
				nx = -nx;
				ny = -ny;
				nz = -nz;
			}
			n[q * 3] = nx;
			n[q * 3 + 1] = ny;
			n[q * 3 + 2] = nz;
		}
		return n;
	}

	private static Anim loadAnim(String name) {
		JsonObject o = read("/assets/" + MinePiece.MOD_ID + "/blackleg/anim/" + name + ".json");
		if (o == null) {
			return null;
		}
		JsonArray frames = o.getAsJsonArray("data");
		int per = frames.size() == 0 ? 0 : frames.get(0).getAsJsonArray().size();
		float[] data = new float[frames.size() * per];
		int n = 0;
		for (JsonElement f : frames) {
			for (JsonElement x : f.getAsJsonArray()) {
				data[n++] = x.getAsFloat();
			}
		}
		JsonArray ev = o.getAsJsonArray("events");
		float[] ef = new float[ev == null ? 0 : ev.size()];
		String[] en = new String[ef.length];
		for (int i = 0; i < ef.length; i++) {
			JsonArray e = ev.get(i).getAsJsonArray();
			ef[i] = e.get(0).getAsFloat();
			en[i] = e.get(1).getAsString();
		}
		CamKey[] cam = new CamKey[0];
		if (o.has("camera")) {
			JsonArray c = o.getAsJsonArray("camera");
			cam = new CamKey[c.size()];
			for (int i = 0; i < c.size(); i++) {
				JsonArray k = c.get(i).getAsJsonArray();
				JsonArray eye = k.get(1).getAsJsonArray(), tgt = k.get(2).getAsJsonArray();
				cam[i] = new CamKey(k.get(0).getAsFloat(), eye.get(0).getAsFloat(), eye.get(1).getAsFloat(), eye.get(2).getAsFloat(),
						tgt.get(0).getAsFloat(), tgt.get(1).getAsFloat(), tgt.get(2).getAsFloat(), k.get(3).getAsFloat());
			}
		}
		return new Anim(name, frames.size(), o.has("loop") && o.get("loop").getAsBoolean(), data, ef, en, cam);
	}

	// ------------------------------------------------------------------ poses

	/** Pose : tête posée (3 par os) et rotation (4 par os, x y z w) dans le repère du modèle. */
	public static final class Pose {
		public final float[] head;
		public final float[] rot;

		public Pose(int bones) {
			this.head = new float[bones * 3];
			this.rot = new float[bones * 4];
		}

		public int bones() {
			return this.head.length / 3;
		}

		/** Pose de repos. */
		public Pose rest(Skeleton s) {
			System.arraycopy(s.rest, 0, this.head, 0, Math.min(this.head.length, s.rest.length));
			for (int i = 0; i < bones(); i++) {
				this.rot[i * 4] = 0;
				this.rot[i * 4 + 1] = 0;
				this.rot[i * 4 + 2] = 0;
				this.rot[i * 4 + 3] = 1;
			}
			return this;
		}

		public void copy(Pose o) {
			System.arraycopy(o.head, 0, this.head, 0, this.head.length);
			System.arraycopy(o.rot, 0, this.rot, 0, this.rot.length);
		}
	}

	/** Échantillonne l'animation à l'image (fractionnaire) frame : interpolation des têtes, quaternions normalisés. */
	public static void sample(Anim a, float frame, Pose out) {
		int n = out.bones();
		if (a == null || a.frames == 0) {
			return;
		}
		// boucle : les images 0..frames-1 couvrent une période entière (l'image « frames » est l'image 0)
		float f;
		int i0, i1;
		if (a.loop) {
			f = frame % a.frames;
			if (f < 0) {
				f += a.frames;
			}
			i0 = Math.min(a.frames - 1, (int) Math.floor(f));
			i1 = (i0 + 1) % a.frames;
		} else {
			f = Math.max(0.0F, Math.min(a.frames - 1, frame));
			i0 = (int) Math.floor(f);
			i1 = Math.min(a.frames - 1, i0 + 1);
		}
		float k = f - i0;
		int per = n * STRIDE;
		int b0 = i0 * per, b1 = i1 * per;
		for (int b = 0; b < n; b++) {
			int o0 = b0 + b * STRIDE, o1 = b1 + b * STRIDE;
			for (int c = 0; c < 3; c++) {
				out.head[b * 3 + c] = a.data[o0 + c] + (a.data[o1 + c] - a.data[o0 + c]) * k;
			}
			nlerp(a.data, o0 + 3, a.data, o1 + 3, k, out.rot, b * 4);
		}
	}

	/** out = a mélangé vers b selon w (0 = a, 1 = b). out peut être a. */
	public static void blend(Pose a, Pose b, float w, Pose out) {
		if (w <= 0.0F) {
			if (out != a) {
				out.copy(a);
			}
			return;
		}
		if (w >= 1.0F) {
			out.copy(b);
			return;
		}
		for (int i = 0; i < a.head.length; i++) {
			out.head[i] = a.head[i] + (b.head[i] - a.head[i]) * w;
		}
		for (int bone = 0; bone < a.bones(); bone++) {
			nlerp(a.rot, bone * 4, b.rot, bone * 4, w, out.rot, bone * 4);
		}
	}

	static void nlerp(float[] a, int ia, float[] b, int ib, float k, float[] out, int io) {
		float ax = a[ia], ay = a[ia + 1], az = a[ia + 2], aw = a[ia + 3];
		float bx = b[ib], by = b[ib + 1], bz = b[ib + 2], bw = b[ib + 3];
		if (ax * bx + ay * by + az * bz + aw * bw < 0) {
			bx = -bx;
			by = -by;
			bz = -bz;
			bw = -bw;
		}
		float x = ax + (bx - ax) * k, y = ay + (by - ay) * k, z = az + (bz - az) * k, w = aw + (bw - aw) * k;
		float len = (float) Math.sqrt(x * x + y * y + z * z + w * w);
		if (len < 1.0E-6F) {
			len = 1.0F;
		}
		out[io] = x / len;
		out[io + 1] = y / len;
		out[io + 2] = z / len;
		out[io + 3] = w / len;
	}

	/** Point au repos p (px du modèle) porté par l'os bone, dans la pose (px du modèle). */
	public static void transform(Skeleton s, Pose pose, int bone, float px, float py, float pz, float[] out) {
		float rx = px - s.rest[bone * 3], ry = py - s.rest[bone * 3 + 1], rz = pz - s.rest[bone * 3 + 2];
		float qx = pose.rot[bone * 4], qy = pose.rot[bone * 4 + 1], qz = pose.rot[bone * 4 + 2], qw = pose.rot[bone * 4 + 3];
		// v' = q v q* (formule de Rodrigues avec t = 2 q.xyz x v)
		float tx = 2 * (qy * rz - qz * ry), ty = 2 * (qz * rx - qx * rz), tz = 2 * (qx * ry - qy * rx);
		out[0] = rx + qw * tx + (qy * tz - qz * ty) + pose.head[bone * 3];
		out[1] = ry + qw * ty + (qz * tx - qx * tz) + pose.head[bone * 3 + 1];
		out[2] = rz + qw * tz + (qx * ty - qy * tx) + pose.head[bone * 3 + 2];
	}
}
