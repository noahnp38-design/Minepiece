package minepiece.noah.client.dial;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Map;
import minepiece.noah.MinePiece;
import minepiece.noah.dial.DialType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import org.joml.Vector3f;

/**
 * Modèles 3D des Dials, faits dans Blender (tools/blender/dials/make_dials.py) :
 *  - assets/minepiece/models/dial/&lt;id&gt;.quads : maillage (format .quads du mod : faces de 4 sommets, px du modèle
 *    d'objet 0..16, UV 0..1) ;
 *  - assets/minepiece/textures/dial/&lt;id&gt;.png et &lt;id&gt;_glow.png : texture et masque lumineux (rainures, ouverture) ;
 *  - assets/minepiece/dial/&lt;id&gt;.json : points du modèle (ouverture = emission_point et sa direction, prise en main
 *    = grip_socket, cœur d'énergie...).
 * Chargés une fois, à la première utilisation.
 */
public final class DialMeshes {
	private DialMeshes() {}

	/** Un Dial prêt à dessiner. */
	public static final class Mesh {
		public final DialType type;
		public final float[] quads;
		public final Identifier texture, glow;
		/** Points du modèle (px, 0..16). */
		public final Vector3f emission, grip, core, min, max;
		/** Direction de sortie de l'ouverture (repère du modèle). */
		public final Vector3f emissionDir;

		Mesh(DialType type, float[] quads, Vector3f emission, Vector3f emissionDir, Vector3f grip, Vector3f core) {
			this.type = type;
			this.quads = quads;
			this.texture = MinePiece.id("textures/dial/" + type.id + ".png");
			this.glow = MinePiece.id("textures/dial/" + type.id + "_glow.png");
			this.emission = emission;
			this.emissionDir = emissionDir;
			this.grip = grip;
			this.core = core;
			Vector3f lo = new Vector3f(16, 16, 16), hi = new Vector3f(0, 0, 0);
			for (int i = 0; i < quads.length; i += 23) {
				for (int k = 0; k < 4; k++) {
					int b = i + 3 + k * 5;
					lo.min(new Vector3f(quads[b], quads[b + 1], quads[b + 2]));
					hi.max(new Vector3f(quads[b], quads[b + 1], quads[b + 2]));
				}
			}
			this.min = lo;
			this.max = hi;
		}

		/**
		 * Émet le maillage dans le repère courant : 1 unité = 1 bloc (px / 16), sans décalage (le centre du modèle est
		 * à (0,5 ; 0,5 ; 0,5)). color : ARGB.
		 */
		public void emit(VertexConsumer vc, PoseStack.Pose pose, int color, int light, int overlay) {
			float s = 1.0F / 16.0F;
			for (int i = 0; i < quads.length; i += 23) {
				float nx = quads[i], ny = quads[i + 1], nz = quads[i + 2];
				for (int k = 0; k < 4; k++) {
					int b = i + 3 + k * 5;
					vc.addVertex(pose, quads[b] * s, quads[b + 1] * s, quads[b + 2] * s)
							.setColor(color)
							.setUv(quads[b + 3], quads[b + 4])
							.setOverlay(overlay)
							.setLight(light)
							.setNormal(pose, nx, ny, nz);
				}
			}
		}

		public void emit(VertexConsumer vc, PoseStack.Pose pose, int color, int light) {
			emit(vc, pose, color, light, OverlayTexture.NO_OVERLAY);
		}
	}

	private static final Map<DialType, Mesh> CACHE = new EnumMap<>(DialType.class);

	public static Mesh get(DialType type) {
		return CACHE.computeIfAbsent(type, DialMeshes::load);
	}

	private static Mesh load(DialType t) {
		float[] q = new float[0];
		String path = "/assets/minepiece/models/dial/" + t.id + ".quads";
		try (InputStream in = DialMeshes.class.getResourceAsStream(path)) {
			if (in == null) {
				throw new IOException("introuvable : " + path);
			}
			DataInputStream data = new DataInputStream(new java.io.BufferedInputStream(in));
			int n = data.readInt();
			q = new float[n * 23];
			for (int i = 0; i < q.length; i++) {
				q[i] = data.readFloat();
			}
		} catch (IOException e) {
			MinePiece.LOGGER.error("Dial : impossible de charger " + path, e);
		}
		Vector3f emission = new Vector3f(8, 8, 4), dir = new Vector3f(0, 0, -1), grip = new Vector3f(8, 7, 10), core = new Vector3f(8, 8, 8);
		String sockets = "/assets/minepiece/dial/" + t.id + ".json";
		try (InputStream in = DialMeshes.class.getResourceAsStream(sockets)) {
			if (in != null) {
				JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
				JsonObject s = o.getAsJsonObject("sockets");
				emission = vec(s, "emission_point", emission);
				grip = vec(s, "grip_socket", grip);
				core = vec(s, "energy_core", core);
				if (o.has("directions")) {
					dir = vec(o.getAsJsonObject("directions"), "emission_point", dir);
				}
			}
		} catch (Exception e) {
			MinePiece.LOGGER.warn("Dial : points du modèle illisibles " + sockets, e);
		}
		return new Mesh(t, q, emission, dir.normalize(), grip, core);
	}

	private static Vector3f vec(JsonObject o, String key, Vector3f def) {
		if (o == null || !o.has(key)) {
			return def;
		}
		JsonArray a = o.getAsJsonArray(key);
		return new Vector3f(a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat());
	}
}
