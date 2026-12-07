package minepiece.noah.client.neko;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import minepiece.noah.MinePiece;
import minepiece.noah.ability.neko.NekoForms;
import minepiece.noah.ability.neko.NekoMoves;
import minepiece.noah.ability.neko.NekoRokuogan;
import minepiece.noah.ability.neko.NekoRokuoganLeopard;
import minepiece.noah.ability.neko.NekoState;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Rokuōgan de l'hybride et du léopard : la longue queue qui file vers la cible, s'enroule deux fois autour de sa taille et
 * la soulève. La queue du modèle est cachée par l'animation pendant ce temps ; celle-ci est refaite à chaque image autour
 * de la VRAIE cible (NekoState.target), avec le même calcul que tools/blender/make_neko_rokuogan.py (tail_path,
 * tail_points), puis dessinée en petits cubes à la texture du segment tail_03 du modèle de la forme.
 * Données par forme (générées par make_neko_rokuogan.py et make_neko_rokuogan_leopard.py) : rokuogan_hybride.json et
 * rokuogan_leopard.json : queue du modèle par tick (raccord au début et à la fin), chemin de la longue queue (points de
 * passage, tours, épaisseur) et caméra de la cinématique (lue par NekoCinematic).
 * Repère : pixels du modèle (Blockbench : +X à droite, +Y en haut, -Z devant ; pieds du joueur en 0), tourné vers le cap
 * visé au lancement (NekoState.moveYaw, comme le modèle et le serveur).
 */
public final class NekoTail {
	/** Données du Rokuōgan d'une forme (lues dans son fichier). */
	static final class Data {
		final String name;
		int tailOn;
		/** Queue du modèle par tick (points x 3), à partir de tailOn. */
		double[][] rest;
		/** Caméra : par clé, tick, position (3), point visé (3), champ de vision vertical. */
		float[][] camera;
		/** Chemin : décalages depuis la base, points fixes, approche (relative à la cible), taille sous le centre. */
		double[][] viaRel, via;
		double[] approach;
		double waist;
		/** Tours autour de la cible : rayon, nombre, montée, angle de départ (degrés), points de contrôle. */
		double coilR, coilTurns, coilRise, coilPhi0;
		int coilN;
		/** Demi-épaisseur des cubes (base, bout) ; points de la longue queue ; points de Catmull-Rom par intervalle. */
		double half0, half1;
		int n, per;

		Data(String name) {
			this.name = name;
		}

		Identifier file() {
			return MinePiece.id("neko/" + name + ".json");
		}

		/** Indice du chemin où il atteint la cible (fin de l'approche, début des tours). */
		int reach() {
			return (1 + viaRel.length + via.length) * per;
		}

		double half(int i) {
			return half0 + (half1 - half0) * Math.pow(i / (double) (n - 1), 0.8);
		}
	}

	private static Data hybrid, leopard;
	private static boolean hybridRead, leopardRead;
	/** Dernier centre de la cible (pixels du modèle) vu avant l'onde, par joueur : la queue se déroule de là. */
	private static final Int2ObjectOpenHashMap<double[]> HELD = new Int2ObjectOpenHashMap<>();
	/** Entités tenues par la queue en ce moment (saisie jusqu'à l'onde) : leurs jambes ne marchent pas (NekoHeldMixin). */
	private static final IntOpenHashSet GRIPPED = new IntOpenHashSet();

	private NekoTail() {}

	static void reload() {
		hybrid = leopard = null;
		hybridRead = leopardRead = false;
		HELD.clear();
		GRIPPED.clear();
	}

	static void clear() {
		HELD.clear();
		GRIPPED.clear();
	}

	/** Formes qui ont un Rokuōgan (V). */
	static boolean roku(int form) {
		return form == NekoForms.HYBRID || form == NekoForms.LEOPARD;
	}

	/** À chaque tick client : cibles tenues par un Rokuōgan (hybride ou léopard, de la saisie à l'onde). */
	static void tick(ClientLevel level) {
		GRIPPED.clear();
		if (level == null) {
			return;
		}
		long now = level.getGameTime();
		for (Player p : level.players()) {
			NekoState s = p.getAttached(NekoState.TYPE);
			if (s != null && s.move() == NekoMoves.ROKUOGAN && roku(s.form()) && s.target() >= 0) {
				long t = now - s.moveStart();
				if (t >= NekoRokuogan.GRAB && t < NekoRokuogan.BLAST) {
					GRIPPED.add(s.target());
				}
			}
		}
	}

	/** Vrai si la queue d'un Rokuōgan tient cette entité : elle est tirée et soulevée, pas en train de marcher. */
	public static boolean gripped(Entity e) {
		return !GRIPPED.isEmpty() && GRIPPED.contains(e.getId());
	}

	/** Données de la forme (lues une fois par connexion), null si elle n'a pas de Rokuōgan ou si elles sont illisibles. */
	static Data data(int form) {
		if (form == NekoForms.HYBRID) {
			if (!hybridRead) {
				hybridRead = true;
				hybrid = read(new Data("rokuogan_hybride"));
			}
			return hybrid;
		}
		if (form == NekoForms.LEOPARD) {
			if (!leopardRead) {
				leopardRead = true;
				leopard = read(new Data("rokuogan_leopard"));
			}
			return leopard;
		}
		return null;
	}

	/** Caméra de la cinématique de la forme (null si rien). */
	static float[][] camera(int form) {
		Data d = data(form);
		return d == null ? null : d.camera;
	}

	private static Data read(Data d) {
		Identifier file = d.file();
		try {
			InputStream in = null;
			var res = Minecraft.getInstance().getResourceManager().getResource(file);
			if (res.isPresent()) in = res.get().open();
			if (in == null) in = NekoTail.class.getResourceAsStream("/assets/minepiece/neko/" + d.name + ".json");
			if (in == null) throw new IllegalStateException("introuvable : " + file);
			try (InputStreamReader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
				JsonObject o = JsonParser.parseReader(r).getAsJsonObject();
				d.tailOn = o.get("tail_on").getAsInt();
				d.rest = doubles2(o.getAsJsonArray("rest"));
				JsonArray ca = o.getAsJsonArray("camera");
				d.camera = new float[ca.size()][];
				for (int i = 0; i < ca.size(); i++) {
					JsonArray a = ca.get(i).getAsJsonArray();
					d.camera[i] = new float[a.size()];
					for (int k = 0; k < a.size(); k++) d.camera[i][k] = a.get(k).getAsFloat();
				}
				JsonObject p = o.getAsJsonObject("path");
				d.viaRel = doubles2(p.getAsJsonArray("via_rel"));
				d.via = doubles2(p.getAsJsonArray("via"));
				d.approach = doubles(p.getAsJsonArray("approach"));
				d.waist = p.get("waist").getAsDouble();
				JsonObject co = p.getAsJsonObject("coil");
				d.coilR = co.get("r").getAsDouble();
				d.coilTurns = co.get("turns").getAsDouble();
				d.coilRise = co.get("rise").getAsDouble();
				d.coilPhi0 = co.get("phi0").getAsDouble();
				d.coilN = co.get("n").getAsInt();
				double[] h = doubles(p.getAsJsonArray("half"));
				d.half0 = h[0];
				d.half1 = h[1];
				d.n = p.get("n").getAsInt();
				d.per = p.get("per").getAsInt();
			}
			return d;
		} catch (Exception e) {
			MinePiece.LOGGER.error("Rokuōgan du Neko Neko no Mi : données illisibles ({})", file, e);
			return null;
		}
	}

	private static double[][] doubles2(JsonArray ra) {
		double[][] out = new double[ra.size()][];
		for (int i = 0; i < ra.size(); i++) out[i] = doubles(ra.get(i).getAsJsonArray());
		return out;
	}

	private static double[] doubles(JsonArray a) {
		double[] out = new double[a.size()];
		for (int k = 0; k < a.size(); k++) out[k] = a.get(k).getAsDouble();
		return out;
	}

	// ------------------------------------------------------------------ calcul (même que make_neko_rokuogan.py)

	static double smooth(double x) {
		x = Math.max(0.0, Math.min(1.0, x));
		return x * x * (3 - 2 * x);
	}

	/**
	 * Chemin : de la base, par les points de passage (le long du flanc droit, au ras du sol devant), vers la cible, puis
	 * deux tours autour de la taille de c.
	 */
	static double[][] path(Data d, double[] base, double[] c) {
		double cw = c[1] - d.waist;
		double[][] ctl = new double[1 + d.viaRel.length + d.via.length + 1 + d.coilN + 1][];
		int q = 0;
		ctl[q++] = base.clone();
		for (double[] v : d.viaRel) ctl[q++] = new double[] {base[0] + v[0], base[1] + v[1], base[2] + v[2]};
		for (double[] v : d.via) ctl[q++] = v.clone();
		double[] ap = d.approach;
		ctl[q++] = new double[] {c[0] + ap[0], Math.max(4.0, cw + ap[1]), c[2] + ap[2]};
		for (int k = 0; k <= d.coilN; k++) {
			double f = k / (double) d.coilN;
			double phi = Math.toRadians(d.coilPhi0) + f * 2 * Math.PI * d.coilTurns;
			ctl[q++] = new double[] {c[0] + d.coilR * Math.sin(phi), cw - 1.5 + d.coilRise * f, c[2] + d.coilR * Math.cos(phi)};
		}
		int n = ctl.length, per = d.per;
		double[][] pts = new double[(n - 1) * per + 1][];
		q = 0;
		for (int i = 0; i < n - 1; i++) {
			double[] p0 = ctl[Math.max(0, i - 1)], p1 = ctl[i], p2 = ctl[i + 1], p3 = ctl[Math.min(n - 1, i + 2)];
			for (int k = 0; k < per; k++) {
				double f = k / (double) per, f2 = f * f, f3 = f2 * f;
				double[] p = new double[3];
				for (int e = 0; e < 3; e++) {
					p[e] = 0.5 * ((2 * p1[e]) + (-p0[e] + p2[e]) * f + (2 * p0[e] - 5 * p1[e] + 4 * p2[e] - p3[e]) * f2
							+ (-p0[e] + 3 * p1[e] - 3 * p2[e] + p3[e]) * f3);
				}
				pts[q++] = p;
			}
		}
		pts[q] = ctl[n - 1].clone();
		return pts;
	}

	static double[] cumlen(double[][] pts) {
		double[] cum = new double[pts.length];
		for (int i = 1; i < pts.length; i++) {
			double dx = pts[i][0] - pts[i - 1][0], dy = pts[i][1] - pts[i - 1][1], dz = pts[i][2] - pts[i - 1][2];
			cum[i] = cum[i - 1] + Math.sqrt(dx * dx + dy * dy + dz * dz);
		}
		return cum;
	}

	static double[][] resample(double[][] pts, double[] cum, double length, int n) {
		double[][] out = new double[n][];
		length = Math.min(length, cum[cum.length - 1]);
		int j = 0;
		for (int i = 0; i < n; i++) {
			double s = length * i / (n - 1);
			while (j < cum.length - 2 && cum[j + 1] < s) j++;
			double seg = cum[j + 1] - cum[j];
			double f = seg < 1.0E-9 ? 0.0 : Math.min(1.0, Math.max(0.0, (s - cum[j]) / seg));
			out[i] = new double[] {pts[j][0] + (pts[j + 1][0] - pts[j][0]) * f, pts[j][1] + (pts[j + 1][1] - pts[j][1]) * f,
					pts[j][2] + (pts[j + 1][2] - pts[j][2]) * f};
		}
		return out;
	}

	/** Longue queue au tick t (fractions comprises) : restTail = queue du modèle, c = centre de la cible. */
	static double[][] points(Data d, double t, double[][] restTail, double[] c) {
		int n = d.n;
		double[] rcum = cumlen(restTail);
		double restLen = rcum[rcum.length - 1];
		double[][] path = path(d, restTail[0], c);
		double[] cum = cumlen(path);
		double reach = cum[d.reach()], full = cum[cum.length - 1];
		// la queue file jusqu'à la cible (3 -> 6), s'enroule (6 -> 17) ; après l'onde elle se rétracte (51 -> 60)
		double length = restLen + (reach - restLen) * smooth((t - 3) / 3.0) + (full - reach) * smooth((t - 6) / 11.0);
		length = length + (restLen - length) * smooth((t - (NekoRokuogan.BLAST + 1)) / 9.0);
		double[][] along = resample(path, cum, length, n);
		// raccord : forme de la queue du modèle au début et à la fin
		double w = smooth((t - NekoRokuogan.TAIL_ON) / 1.5) * (1 - smooth((t - 60) / 5.0));
		double[][] straight = resample(restTail, rcum, restLen, n);
		for (int i = 0; i < n; i++) {
			for (int e = 0; e < 3; e++) along[i][e] = straight[i][e] + (along[i][e] - straight[i][e]) * w;
		}
		return along;
	}

	/** Queue du modèle au tick t (interpolée entre deux ticks). */
	private static double[][] restAt(Data d, double t) {
		double[][] rest = d.rest;
		double u = Mth.clamp(t - d.tailOn, 0.0, rest.length - 1);
		int i = (int) Math.floor(u), j = Math.min(rest.length - 1, i + 1);
		double f = u - i;
		int n = rest[i].length / 3;
		double[][] out = new double[n][3];
		for (int k = 0; k < n; k++) {
			for (int e = 0; e < 3; e++) out[k][e] = rest[i][k * 3 + e] + (rest[j][k * 3 + e] - rest[i][k * 3 + e]) * f;
		}
		return out;
	}

	/** Centre de la cible prévu par la cinématique de la forme (pixels du modèle), quand la vraie cible manque. */
	private static double[] hold(boolean leo, float t) {
		float[] h = leo ? NekoRokuoganLeopard.hold(t) : NekoRokuogan.hold(t);
		return new double[] {h[0], h[1], h[2]};
	}

	// ------------------------------------------------------------------ rendu

	public static void render(LevelRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		var ls = ctx.levelState();
		float partial = ls.worldPartialTicks;
		double now = ls.gameTime + partial;
		Vec3 cam = ls.cameraRenderState.pos;
		for (Player p : level.players()) {
			NekoState s = p.getAttached(NekoState.TYPE);
			if (s == null || s.move() != NekoMoves.ROKUOGAN || !roku(s.form()) || p.isInvisible()) {
				if (s == null || s.move() != NekoMoves.ROKUOGAN) HELD.remove(p.getId());
				continue;
			}
			double t = now - s.moveStart();
			// la queue du modèle rétrécit entre les ticks TAIL_ON - 1 et TAIL_ON (et repousse après TAIL_OFF) : on la double
			Data d = t < NekoRokuogan.TAIL_ON - 1 || t > NekoRokuogan.TAIL_OFF + 1 ? null : data(s.form());
			if (d == null) {
				continue;
			}
			boolean leo = s.form() == NekoForms.LEOPARD;
			float r = s.moveYaw() * Mth.DEG_TO_RAD;
			double fx = -Mth.sin(r), fz = Mth.cos(r), rx = -fz, rz = fx;   // devant, droite
			Vec3 o = p.getPosition(partial);
			double[] c;
			Entity e = s.target() >= 0 ? level.getEntity(s.target()) : null;
			if (t < NekoRokuogan.BLAST) {
				if (e != null) {
					Vec3 w = e.getPosition(partial).add(0, e.getBbHeight() * 0.5, 0).subtract(o);
					c = new double[] {16 * (w.x * rx + w.z * rz), 16 * w.y, -16 * (w.x * fx + w.z * fz)};
				} else {
					c = hold(leo, (float) t);
				}
				HELD.put(p.getId(), c);
			} else {
				c = HELD.get(p.getId());
				if (c == null) {
					c = hold(leo, NekoRokuogan.BLAST);
				}
			}
			double[][] pts = points(d, t, restAt(d, t), c);
			// vers le monde (relatif à la caméra)
			float[][] w = new float[d.n][3];
			for (int i = 0; i < d.n; i++) {
				double x = pts[i][0] / 16.0, y = pts[i][1] / 16.0, z = -pts[i][2] / 16.0;
				w[i][0] = (float) (o.x + rx * x + fx * z - cam.x);
				w[i][1] = (float) (o.y + y - cam.y);
				w[i][2] = (float) (o.z + rz * x + fz * z - cam.z);
			}
			emit(ctx, level, cam, w, d, leo);
		}
	}

	/** Cubes de la queue : chaque segment reçoit la boîte du segment tail_03 du modèle (faces, UV), orientée le long de lui. */
	private static void emit(LevelRenderContext ctx, ClientLevel level, Vec3 cam, float[][] w, Data d, boolean leo) {
		NekoModel model = leo ? NekoModels.leopard() : NekoModels.hybrid();
		Identifier texture = leo ? NekoModels.LEOPARD_TEXTURE : NekoModels.HYBRID_TEXTURE;
		Integer bi = model.index.get("tail_03");
		if (bi == null) {
			return;
		}
		int n = d.n;
		List<float[]> quads = model.bones.get(bi).quads;
		float[] lo = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE}, hi = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
		for (float[] q : quads) {
			for (int i = 0; i < 4; i++) {
				for (int k = 0; k < 3; k++) {
					lo[k] = Math.min(lo[k], q[i * 5 + k]);
					hi[k] = Math.max(hi[k], q[i * 5 + k]);
				}
			}
		}
		float[][] frames = new float[n - 1][];
		float ux = 0, uy = 1, uz = 0;
		for (int i = 0; i < n - 1; i++) {
			float dx = w[i + 1][0] - w[i][0], dy = w[i + 1][1] - w[i][1], dz = w[i + 1][2] - w[i][2];
			float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
			if (len < 1.0E-5F) {
				continue;
			}
			dx /= len;
			dy /= len;
			dz /= len;
			// « haut » transporté le long de la queue (pas de vrille), « côté » = haut x direction
			float dot = ux * dx + uy * dy + uz * dz;
			float px = ux - dx * dot, py = uy - dy * dot, pz = uz - dz * dot;
			float pl = Mth.sqrt(px * px + py * py + pz * pz);
			if (pl < 1.0E-4F) {
				px = 1 - dx * dx;
				py = -dx * dy;
				pz = -dx * dz;
				pl = Mth.sqrt(px * px + py * py + pz * pz);
			}
			ux = px / pl;
			uy = py / pl;
			uz = pz / pl;
			float sx = uy * dz - uz * dy, sy = uz * dx - ux * dz, sz = ux * dy - uy * dx;
			BlockPos bp = BlockPos.containing(w[i][0] + cam.x, w[i][1] + cam.y, w[i][2] + cam.z);
			int light = level.hasChunkAt(bp) ? LightCoordsUtil.getLightCoords(level, bp) : 0xF000F0;
			frames[i] = new float[] {dx, dy, dz, len, ux, uy, uz, sx, sy, sz, (float) d.half(i) / 16.0F, light};
		}
		ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), RenderTypes.entityCutout(texture), (pose, vc) -> {
			for (int i = 0; i < n - 1; i++) {
				float[] f = frames[i];
				if (f == null) continue;
				float h = f[10], ov = 0.3F / 16.0F, len = f[3];
				int light = (int) f[11];
				for (float[] q : quads) {
					float nx = f[7] * q[20] + f[4] * q[21] + f[0] * q[22];
					float ny = f[8] * q[20] + f[5] * q[21] + f[1] * q[22];
					float nz = f[9] * q[20] + f[6] * q[21] + f[2] * q[22];
					for (int k = 0; k < 4; k++) {
						float a = (q[k * 5] - lo[0]) / (hi[0] - lo[0]) * 2 - 1;
						float b = (q[k * 5 + 1] - lo[1]) / (hi[1] - lo[1]) * 2 - 1;
						float g = (q[k * 5 + 2] - lo[2]) / (hi[2] - lo[2]) * (len + 2 * ov) - ov;
						float x = w[i][0] + f[7] * a * h + f[4] * b * h + f[0] * g;
						float y = w[i][1] + f[8] * a * h + f[5] * b * h + f[1] * g;
						float z = w[i][2] + f[9] * a * h + f[6] * b * h + f[2] * g;
						vc.addVertex(pose, x, y, z).setColor(0xFFFFFFFF).setUv(q[k * 5 + 3], q[k * 5 + 4]).setOverlay(OverlayTexture.NO_OVERLAY)
								.setLight(light).setNormal(pose, nx, ny, nz);
					}
				}
			}
		});
	}
}
