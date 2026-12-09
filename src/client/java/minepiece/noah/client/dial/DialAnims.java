package minepiece.noah.client.dial;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import minepiece.noah.MinePiece;
import minepiece.noah.dial.DialAnim;
import net.minecraft.util.Mth;

/**
 * Animations du corps des Dials, faites dans Blender (tools/blender/dials/make_dial_anims.py, fichier
 * tools/blender/dials/blend/dial_animations.blend) et exportées image par image (60 i/s) dans
 * assets/minepiece/dial/anim/&lt;nom&gt;.json. Une image sur 3 tombe sur un tick du serveur : les marqueurs (coup, tir,
 * flash...) sont placés sur ces images, l'effet part au même tick que l'animation.
 */
public final class DialAnims {
	private DialAnims() {}

	public static final int ROOT_Y = 0, TORSO_X = 1, TORSO_Y = 2, TORSO_Z = 3, HEAD_X = 4, HEAD_Y = 5,
			ARM_R = 6, ARM_L = 9, LEG_R = 12, LEG_L = 13, CHANNELS = 14;

	/** Une animation : images (60 i/s), boucle éventuelle, marqueurs, parties du corps qu'elle commande. */
	public static final class Clip {
		public final String name;
		public final int frames;
		public final int loopStart, loopEnd;
		public final float[][] data;
		public final Map<String, Integer> markers = new HashMap<>();
		public final boolean armR, armL, torso, legs;

		Clip(String name, int frames, int loopStart, int loopEnd, float[][] data, boolean armR, boolean armL, boolean torso, boolean legs) {
			this.name = name;
			this.frames = frames;
			this.loopStart = loopStart;
			this.loopEnd = loopEnd;
			this.data = data;
			this.armR = armR;
			this.armL = armL;
			this.torso = torso;
			this.legs = legs;
		}

		public boolean loops() {
			return loopEnd > loopStart;
		}

		/** Image (fractionnaire) au temps t en ticks : 3 images par tick ; une boucle repart au début de sa boucle. */
		public float frameAt(float ticks) {
			float f = ticks * 3.0F;
			if (loops() && f > loopEnd) {
				float len = loopEnd - loopStart;
				f = loopStart + (f - loopStart) % len;
			}
			return Mth.clamp(f, 0.0F, frames);
		}

		/** Canaux à l'image f (interpolation linéaire entre deux images). */
		public float[] sample(float f, float[] out) {
			int i = Mth.clamp((int) Math.floor(f), 0, frames);
			int j = Math.min(i + 1, frames);
			float k = f - i;
			for (int c = 0; c < CHANNELS; c++) {
				out[c] = Mth.lerp(k, data[i][c], data[j][c]);
			}
			return out;
		}

		public int marker(String name, int fallback) {
			return markers.getOrDefault(name, fallback);
		}
	}

	private static final Map<String, Clip> CLIPS = new HashMap<>();

	public static Clip get(DialAnim anim) {
		return get(anim.file);
	}

	public static synchronized Clip get(String name) {
		return CLIPS.computeIfAbsent(name, DialAnims::load);
	}

	private static Clip load(String name) {
		String path = "/assets/minepiece/dial/anim/" + name + ".json";
		try (InputStream in = DialAnims.class.getResourceAsStream(path)) {
			if (in == null) {
				MinePiece.LOGGER.warn("Animation de Dial introuvable : {}", path);
				return empty(name);
			}
			JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
			int frames = o.get("frames").getAsInt();
			int ls = 0, le = 0;
			if (o.has("loop") && o.get("loop").isJsonArray()) {
				JsonArray l = o.getAsJsonArray("loop");
				ls = l.get(0).getAsInt();
				le = l.get(1).getAsInt();
			}
			JsonArray rows = o.getAsJsonArray("data");
			float[][] data = new float[rows.size()][CHANNELS];
			for (int i = 0; i < rows.size(); i++) {
				JsonArray r = rows.get(i).getAsJsonArray();
				for (int c = 0; c < CHANNELS; c++) {
					data[i][c] = r.get(c).getAsFloat();
				}
			}
			JsonObject m = o.getAsJsonObject("mask");
			Clip clip = new Clip(name, Math.min(frames, data.length - 1), ls, le, data, m.get("arm_r").getAsBoolean(),
					m.get("arm_l").getAsBoolean(), m.get("torso").getAsBoolean(), m.get("legs").getAsBoolean());
			JsonObject mk = o.getAsJsonObject("markers");
			for (String k : mk.keySet()) {
				clip.markers.put(k, mk.get(k).getAsInt());
			}
			return clip;
		} catch (Exception e) {
			MinePiece.LOGGER.warn("Animation de Dial illisible : {}", path, e);
			return empty(name);
		}
	}

	private static Clip empty(String name) {
		return new Clip(name, 0, 0, 0, new float[1][CHANNELS], false, false, false, false);
	}
}
