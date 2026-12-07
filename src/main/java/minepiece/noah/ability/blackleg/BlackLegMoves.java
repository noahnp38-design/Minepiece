package minepiece.noah.ability.blackleg;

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
import net.minecraft.world.phys.Vec3;

/**
 * Chronologie serveur des mouvements de la Jambe Noire, échantillonnée à 20 ticks / s depuis les animations posées dans
 * Blender (data/minepiece/blackleg/moves.json, GÉNÉRÉ par tools/blender/blackleg/make_diable_jambe.py) : déplacement du
 * joueur à chaque tick et position des pieds (pointe et talon des deux pieds). Repère « perso » en blocs : x vers la
 * gauche du joueur, y vers le haut, z vers l'avant, relatif à la position du joueur au lancement (motion) ou à sa position
 * courante (pieds). Les dégâts partent des pieds : le serveur sait où est vraiment la jambe à chaque tick.
 */
public final class BlackLegMoves {
	public static final String ACTIVATION = "diable_activation", DEACTIVATION = "diable_deactivation";
	public static final String PREMIER = "premier_hachis", EXTRA = "extra_hachis", FLAMBAGE = "flambage_shot";

	private static final Map<String, Move> MOVES = new HashMap<>();
	private static final Move EMPTY = new Move("vide", 1, new float[6], new float[24], new float[0], new String[0]);

	/** Un mouvement : durée (ticks), déplacement et pieds par tick (0..ticks), événements (tick fractionnaire, nom). */
	public record Move(String name, int ticks, float[] motion, float[] feet, float[] eventTicks, String[] eventNames) {
		/** Déplacement du joueur au tick t (repère perso, blocs), interpolé. */
		public Vec3 motion(float t) {
			return lerp(this.motion, 3, 0, t);
		}

		/** Pointe (heel = false) ou talon du pied droit / gauche au tick t, relatif au joueur (repère perso, blocs). */
		public Vec3 foot(boolean right, boolean heel, float t) {
			return lerp(this.feet, 12, (right ? 0 : 6) + (heel ? 3 : 0), t);
		}

		/** Tick (arrondi vers le bas) du premier événement de ce nom, ou -1. */
		public int event(String name) {
			for (int i = 0; i < this.eventNames.length; i++) {
				if (this.eventNames[i].equals(name)) {
					return (int) Math.floor(this.eventTicks[i]);
				}
			}
			return -1;
		}

		private Vec3 lerp(float[] a, int stride, int off, float t) {
			int n = a.length / stride - 1;
			if (n < 0) {
				return Vec3.ZERO;
			}
			float c = Math.max(0.0F, Math.min(n, t));
			int i = (int) Math.floor(c);
			int j = Math.min(n, i + 1);
			float f = c - i;
			int ai = i * stride + off, bi = j * stride + off;
			return new Vec3(a[ai] + (a[bi] - a[ai]) * f, a[ai + 1] + (a[bi + 1] - a[ai + 1]) * f, a[ai + 2] + (a[bi + 2] - a[ai + 2]) * f);
		}
	}

	private BlackLegMoves() {}

	/** Mouvement par nom (version Diable : nom + "_enhanced"). */
	public static Move get(String name, boolean enhanced) {
		load();
		Move m = MOVES.get(enhanced ? name + "_enhanced" : name);
		if (m == null) {
			m = MOVES.get(name);
		}
		return m == null ? EMPTY : m;
	}

	private static synchronized void load() {
		if (!MOVES.isEmpty()) {
			return;
		}
		String path = "/data/" + MinePiece.MOD_ID + "/blackleg/moves.json";
		try (InputStream in = BlackLegMoves.class.getResourceAsStream(path)) {
			if (in == null) {
				MinePiece.LOGGER.error("Chronologie de la Jambe Noire absente : {}", path);
				return;
			}
			JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
			JsonObject moves = root.getAsJsonObject("moves");
			for (Map.Entry<String, JsonElement> e : moves.entrySet()) {
				JsonObject o = e.getValue().getAsJsonObject();
				JsonArray ev = o.getAsJsonArray("events");
				float[] et = new float[ev.size()];
				String[] en = new String[ev.size()];
				for (int i = 0; i < ev.size(); i++) {
					JsonArray pair = ev.get(i).getAsJsonArray();
					et[i] = pair.get(0).getAsFloat();
					en[i] = pair.get(1).getAsString();
				}
				MOVES.put(e.getKey(), new Move(e.getKey(), o.get("ticks").getAsInt(), floats(o.getAsJsonArray("motion")),
						floats(o.getAsJsonArray("feet")), et, en));
			}
		} catch (Exception e) {
			MinePiece.LOGGER.error("Chronologie de la Jambe Noire illisible : {}", path, e);
		}
	}

	private static float[] floats(JsonArray a) {
		float[] f = new float[a.size()];
		for (int i = 0; i < f.length; i++) {
			f[i] = a.get(i).getAsFloat();
		}
		return f;
	}
}
