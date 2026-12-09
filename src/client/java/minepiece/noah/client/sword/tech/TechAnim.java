package minepiece.noah.client.sword.tech;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import minepiece.noah.MinePiece;

/**
 * Animation du corps d'une technique (assets/minepiece/sword_tech/anim/&lt;id&gt;.json, écrit par
 * tools/blender/make_sword_techniques.py ou, pour Sanzen Sekai, tools/blender/sanzen_sekai/make_sanzen_sekai.py).
 * "rate" lignes par tick (1 par défaut ; 3 = animation Blender à 60 images/s), "markers" (images Blender, optionnels).
 * Colonnes (angles en radians, px) :
 * <pre>
 *  0-2   bassin : décalage x y z (px, repère du modèle : x gauche du perso, y bas, z arrière)
 *  3-5   bassin : rotation x (bascule), y (tour), z (roulis) autour du centre du bassin (0, 12, 0)
 *  6-8   torse : penché, tourné, incliné autour de la taille
 *  9-11  tête : x, y, z (s'ajoutent au regard)
 *  12-14 épaule droite (x, y, z)   15 coude droit (pli)   16-18 poignet droit (x, y, z)
 *  19-21 épaule gauche             22 coude gauche        23-25 poignet gauche
 *  26-28 hanche droite             29 genou droit
 *  30-32 hanche gauche             33 genou gauche
 *  34+5k sabre k : porteur a, porteur b, mélange w, sortie du fourreau f, recul du fourreau p (comme SwordMoves)
 * </pre>
 */
public final class TechAnim {
	public static final int ROW = 49;
	public static final int ROOT = 0, ROOT_ROT = 3, TORSO = 6, HEAD = 9, R_ARM = 12, L_ARM = 19, R_LEG = 26, L_LEG = 30, SWORDS = 34;

	private static final Map<String, TechAnim> CACHE = new ConcurrentHashMap<>();
	private static final TechAnim EMPTY = new TechAnim(1, 1, 0, new float[ROW * 2], Map.of());

	public final int ticks;
	/** Lignes par tick (3 pour une animation Blender à 60 images/s). */
	public final int rate;
	/** Tick où les sabres sont au fourreau (technique Iai lancée sabres rangés : l'animation commence là). */
	public final int iaiFrom;
	/** Marqueurs Blender convertis en ticks (DASH_START, IMPACT...). */
	public final Map<String, Float> markers;
	private final float[] data;
	private final int lastRow;

	private TechAnim(int ticks, int rate, int iaiFrom, float[] data, Map<String, Float> markers) {
		this.ticks = ticks;
		this.rate = rate;
		this.iaiFrom = iaiFrom;
		this.data = data;
		this.markers = markers;
		this.lastRow = data.length / ROW - 1;
	}

	/** Valeur à la ligne row (row = tick × rate). */
	public float row(int row, int index) {
		int r = Math.max(0, Math.min(this.lastRow, row));
		int i = r * ROW + index;
		return i < this.data.length ? this.data[i] : 0.0F;
	}

	/** Valeur au tick entier tick. */
	public float get(int tick, int index) {
		return row(Math.max(0, Math.min(this.ticks, tick)) * this.rate, index);
	}

	/** Valeur interpolée à l'instant tick (entre les lignes : 60 images/s quand rate = 3). */
	public float sample(float tick, int index) {
		float r = Math.max(0.0F, Math.min(this.ticks, tick)) * this.rate;
		int i = (int) Math.floor(r);
		float f = r - i;
		float a = row(i, index), b = row(i + 1, index);
		return a + (b - a) * f;
	}

	/** Tick d'un marqueur, ou fallback s'il n'existe pas. */
	public float marker(String name, float fallback) {
		Float v = this.markers.get(name);
		return v == null ? fallback : v;
	}

	public static TechAnim get(String id) {
		return CACHE.computeIfAbsent(id, TechAnim::load);
	}

	private static TechAnim load(String id) {
		String path = "/assets/" + MinePiece.MOD_ID + "/sword_tech/anim/" + id + ".json";
		try (InputStream in = TechAnim.class.getResourceAsStream(path)) {
			if (in == null) {
				MinePiece.LOGGER.warn("Animation de technique absente : {}", path);
				return EMPTY;
			}
			JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
			JsonArray rows = o.getAsJsonArray("rows");
			int rate = o.has("rate") ? Math.max(1, o.get("rate").getAsInt()) : 1;
			float[] data = new float[rows.size() * ROW];
			for (int t = 0; t < rows.size(); t++) {
				JsonArray r = rows.get(t).getAsJsonArray();
				for (int k = 0; k < ROW && k < r.size(); k++) data[t * ROW + k] = r.get(k).getAsFloat();
			}
			Map<String, Float> markers = new HashMap<>();
			if (o.has("markers")) {
				for (Map.Entry<String, com.google.gson.JsonElement> e : o.getAsJsonObject("markers").entrySet()) {
					markers.put(e.getKey(), e.getValue().getAsFloat() / rate);
				}
			}
			return new TechAnim((rows.size() - 1) / rate, rate, o.has("iai_from") ? o.get("iai_from").getAsInt() : 0, data, Map.copyOf(markers));
		} catch (Exception e) {
			MinePiece.LOGGER.error("Animation de technique illisible : {}", path, e);
			return EMPTY;
		}
	}
}
