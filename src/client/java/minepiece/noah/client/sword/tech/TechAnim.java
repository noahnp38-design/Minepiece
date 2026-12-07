package minepiece.noah.client.sword.tech;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import minepiece.noah.MinePiece;

/**
 * Animation du corps d'une technique, une ligne par tick (assets/minepiece/sword_tech/anim/&lt;id&gt;.json, écrit par
 * tools/blender/make_sword_techniques.py depuis les clés posées dans Blender). Colonnes (angles en radians, px) :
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
	private static final TechAnim EMPTY = new TechAnim(1, 0, new float[ROW * 2]);

	public final int ticks;
	/** Tick où les sabres sont au fourreau (technique Iai lancée sabres rangés : l'animation commence là). */
	public final int iaiFrom;
	private final float[] data;

	private TechAnim(int ticks, int iaiFrom, float[] data) {
		this.ticks = ticks;
		this.iaiFrom = iaiFrom;
		this.data = data;
	}

	public float get(int tick, int index) {
		int t = Math.max(0, Math.min(this.ticks, tick));
		int i = t * ROW + index;
		return i < this.data.length ? this.data[i] : 0.0F;
	}

	public float sample(float tick, int index) {
		int i = (int) Math.floor(tick);
		float f = tick - i;
		float a = get(i, index), b = get(i + 1, index);
		return a + (b - a) * f;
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
			float[] data = new float[rows.size() * ROW];
			for (int t = 0; t < rows.size(); t++) {
				JsonArray r = rows.get(t).getAsJsonArray();
				for (int k = 0; k < ROW && k < r.size(); k++) data[t * ROW + k] = r.get(k).getAsFloat();
			}
			return new TechAnim(rows.size() - 1, o.has("iai_from") ? o.get("iai_from").getAsInt() : 0, data);
		} catch (Exception e) {
			MinePiece.LOGGER.error("Animation de technique illisible : {}", path, e);
			return EMPTY;
		}
	}
}
