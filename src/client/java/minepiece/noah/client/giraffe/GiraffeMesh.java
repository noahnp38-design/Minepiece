package minepiece.noah.client.giraffe;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import minepiece.noah.MinePiece;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/**
 * Maillage d'effet du Ushi Ushi no Mi, modelé dans Blender (tools/blender/make_giraffe_attacks.py) et exporté en texte
 * (assets/minepiece/ushi/*.gmesh) : lame de Rankyaku en croissant, tourbillon de la rotation, traînées de vent du cercle,
 * onde de choc carrée, cône de vitesse. Repère « local » de GiraffeAnim (x à droite, y en haut, z devant), tailles unitaires.
 * Chaque sommet : position, coordonnées dans sa zone de l'atlas (0..1), genre (quelle zone de l'atlas, quelle couleur) et
 * alpha. Faces : quads.
 */
public final class GiraffeMesh {
	public static final int SHEET = 0;
	public static final int BAND = 1;
	public static final int GLOW = 2;
	public static final int WIND = 3;
	public static final int SHOCK = 4;
	public static final int STREAK = 5;

	public final String name;
	public final int n;
	public final float[] pos;
	public final float[] uv;
	public final byte[] kind;
	public final float[] alpha;
	public final int[] quad;
	public final int nq;

	private static final Map<String, GiraffeMesh> CACHE = new HashMap<>();

	private GiraffeMesh(String name, int n, int nq) {
		this.name = name;
		this.n = n;
		this.nq = nq;
		pos = new float[n * 3];
		uv = new float[n * 2];
		kind = new byte[n];
		alpha = new float[n];
		quad = new int[nq * 4];
	}

	/** Maillage par son nom (crescent, whirl, wind_arcs, square, speed_cone), chargé une fois ; null s'il manque. */
	public static GiraffeMesh get(String name) {
		if (CACHE.containsKey(name)) {
			return CACHE.get(name);
		}
		GiraffeMesh m = null;
		try {
			m = load(name);
		} catch (Exception e) {
			MinePiece.LOGGER.warn("Maillage Ushi Ushi illisible : {}", name, e);
		}
		CACHE.put(name, m);
		return m;
	}

	/** Oublie les maillages (rechargement des ressources). */
	public static void clear() {
		CACHE.clear();
	}

	private static GiraffeMesh load(String name) throws Exception {
		Identifier id = MinePiece.id("ushi/" + name + ".gmesh");
		InputStream in = null;
		var res = Minecraft.getInstance().getResourceManager().getResource(id);
		if (res.isPresent()) {
			in = res.get().open();
		}
		if (in == null) {
			in = GiraffeMesh.class.getResourceAsStream("/assets/minepiece/ushi/" + name + ".gmesh");
		}
		if (in == null) {
			throw new IllegalStateException("introuvable : " + id);
		}
		try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8), 1 << 15)) {
			String head = r.readLine();
			if (head == null || !head.startsWith("gmesh 1")) {
				throw new IllegalStateException("en-tête inconnu : " + head);
			}
			int n = Integer.parseInt(r.readLine().trim().split(" ")[1]);
			float[][] v = new float[n][];
			for (int i = 0; i < n; i++) {
				String[] t = r.readLine().trim().split(" ");
				v[i] = new float[t.length];
				for (int k = 0; k < t.length; k++) {
					v[i][k] = Float.parseFloat(t[k]);
				}
			}
			int nq = Integer.parseInt(r.readLine().trim().split(" ")[1]);
			GiraffeMesh m = new GiraffeMesh(name, n, nq);
			for (int i = 0; i < n; i++) {
				m.pos[i * 3] = v[i][0];
				m.pos[i * 3 + 1] = v[i][1];
				m.pos[i * 3 + 2] = v[i][2];
				m.uv[i * 2] = v[i][3];
				m.uv[i * 2 + 1] = v[i][4];
				m.kind[i] = (byte) v[i][5];
				m.alpha[i] = v[i][6];
			}
			for (int i = 0; i < nq; i++) {
				String[] t = r.readLine().trim().split(" ");
				for (int k = 0; k < 4; k++) {
					m.quad[i * 4 + k] = Integer.parseInt(t[k]);
				}
			}
			return m;
		}
	}
}
