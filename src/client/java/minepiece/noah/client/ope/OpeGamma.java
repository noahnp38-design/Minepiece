package minepiece.noah.client.ope;

import java.io.BufferedReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;

import minepiece.noah.MinePiece;
import minepiece.noah.client.ComfortConfig;
import minepiece.noah.client.cinematic.CameraShake;
import minepiece.noah.client.cinematic.CinematicCamera;
import minepiece.noah.client.cinematic.CinematicKeyframe.Ease;
import minepiece.noah.client.cinematic.CinematicPoint;
import minepiece.noah.client.cinematic.CinematicTimeline;
import minepiece.noah.client.gura.GuraMesh;
import minepiece.noah.client.mixin.ModelPartChildrenAccessor;
import minepiece.noah.client.ope.OpeFx.Ctx;
import minepiece.noah.network.OpeFxPayload;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * Gamma Knife (V), coup ultime de l'Ope Ope no Mi, côté client : la cinématique construite et animée dans Blender
 * (tools/blender/ope/make_gamma_ult.py), d'après l'anime (GIF envoyé par le joueur).
 * <ul>
 * <li>données : assets/minepiece/ope/gamma_ult.json (une image par tick : lanceur, lame, cible, caméra ; coupes,
 * événements) et la lance-éclair, assets/minepiece/ope/gamma_knife.mesh (repère de la lance) ;</li>
 * <li>caméra : CinematicCamera (plans de Blender, coupes franches), puis retour à la vue du joueur ;</li>
 * <li>lanceur : déplacé le long de la trajectoire de Blender (le joueur local, le serveur suit), posé pièce par pièce
 * (PlayerModelMixin -> OpePose) ; il tient la lance-éclair par le milieu, sous le poing droit, la pointe vers la poitrine
 * de la cible (dessinée dans le monde : spear / drawSpear) ;</li>
 * <li>cible : figée par le serveur, cambrée bras écartés puis secouée de convulsions (OpeCutModelMixin -> poseTarget),
 * ses veines deviennent vertes (VeinsLayer : textures veins_0..7 de tools/ope/MakeOpeVeins.java, révélées du cœur vers
 * les membres) ;</li>
 * <li>effets : anneau vert et flash blanc au coup, traits blancs et cyan, éclairs verts qui jaillissent du corps dans la
 * fumée blanche style anime (textures/fx/ope/smoke.png, rendue par Blender), décharges internes ; Law lâche la lance :
 * elle reste plantée dans la cible après la cinématique, frappe 3 fois (« plant ») puis se dissout (« vanish »).</li>
 * </ul>
 * Repère « scène » de Blender : blocs, r à droite du lanceur, u en haut, f vers la cible ; le jeu le recale sur la vraie
 * distance : point = départ + cap(r, u, f) + w * (cible réelle - cible de référence).
 */
public final class OpeGamma {
	/** Coup en cours vu par une entité (lanceur ou cible), copié dans son état de rendu (OpeCutExtractMixin). */
	public record View(Ult ult, float t, boolean caster) {}

	public static final RenderStateDataKey<View> KEY = RenderStateDataKey.create(() -> "minepiece ope gamma knife");

	static final Identifier SMOKE_TEX = MinePiece.id("textures/fx/ope/smoke.png");
	private static final Identifier ANIM_ID = MinePiece.id("ope/gamma_ult.json");
	private static final Identifier MESH_ID = MinePiece.id("ope/gamma_knife.mesh");
	private static final Identifier[] VEINS = new Identifier[8];
	/** Éclairs qui courent sous la peau (tools/ope/MakeOpeShock.java) : une image différente à chaque tick. */
	private static final Identifier[] SHOCK = new Identifier[6];

	static {
		for (int i = 0; i < VEINS.length; i++) {
			VEINS[i] = MinePiece.id("textures/entity/ope/veins_" + i + ".png");
		}
		for (int i = 0; i < SHOCK.length; i++) {
			SHOCK[i] = MinePiece.id("textures/entity/ope/shock_" + i + ".png");
		}
	}

	/**
	 * Axe en zigzag de la lance-éclair : (y px le long de la lance depuis le poing, décalage en px le long de sa largeur).
	 * Même table que ZIGZAG / spear_zig (make_gamma_ult.py).
	 */
	private static final float[][] ZIGZAG = {{-14.0F, 0.0F}, {-9.0F, -1.0F}, {-4.0F, 0.9F}, {4.0F, -0.9F}, {10.0F, 1.0F}, {15.0F, -0.8F}, {20.0F, 0.0F}};

	static float zig(float y) {
		for (int i = 0; i + 1 < ZIGZAG.length; i++) {
			float[] p = ZIGZAG[i], q = ZIGZAG[i + 1];
			if (y <= q[0]) {
				return p[1] + (q[1] - p[1]) * (y - p[0]) / (q[0] - p[0]);
			}
		}
		return 0.0F;
	}

	private static final float PLAYER_SCALE = 0.9375F;
	/** Poing (px du bras droit) : la lame part de là, le long de +y du bras. */
	private static final float GRIP_X = -1.0F, GRIP_Y = 9.0F;
	/** Lance tenue par le milieu : centre sous le poing (px du bras droit), longueurs derrière / devant le poing (px). */
	private static final float GRIP_Z = 2.2F, SPEAR_BACK = 14.0F, SPEAR_FRONT = 20.0F;
	/** Un px du modèle de joueur, en blocs. */
	private static final float PXW = PLAYER_SCALE / 16.0F;
	/** Les veines restent visibles puis s'éteignent (ticks après la fin). */
	private static final int VEIN_FADE = 50;
	/** Retour de la caméra au joueur (ticks après la fin). */
	private static final float HANDOVER = 7.0F;
	private static final int FULL_BRIGHT = 0xF000F0;
	private static final int SMOKE_WHITE = 0xFFFFFF;
	private static final int STREAK_CYAN = 0x9FF7FF;
	/** Lueur du corps électrocuté (multiplie sa propre texture). */
	private static final int BODY_GLOW = 0x3CFF6E;
	private static final DustParticleOptions GREEN = new DustParticleOptions(0x8CFFB0, 0.5F);

	// canaux (tools/blender/ope/make_gamma_ult.py : CASTER, BLADE, TARGET, CAMERA)
	private static final int C_R = 0, C_U = 1, C_F = 2, C_W = 3, C_YAW = 4, C_PARTS = 5;
	private static final int B_LEN = 0, B_GLOW = 1, B_PUSH = 2;
	private static final int T_SHAKE = 0, T_VEINS = 1, T_LIFT = 2, T_PARTS = 3;
	private static final int CAM_FOV = 6, CAM_ROLL = 7, CAM_W = 8;
	/** Pièces animées, dans l'ordre des canaux. */
	private static final String[] PART_NAMES = {"head", "body", "right_arm", "left_arm", "right_leg", "left_leg"};

	/** Fumée : les 4 bouffées de smoke.png (512 x 128). */
	private static final OpeBatch.Reg[] PUFFS = new OpeBatch.Reg[4];

	static {
		for (int i = 0; i < 4; i++) {
			PUFFS[i] = new OpeBatch.Reg((i * 128 + 2) / 512.0F, 2.0F / 128.0F, ((i + 1) * 128 - 2) / 512.0F, 126.0F / 128.0F);
		}
	}

	static final OpeBatch SMOKE = new OpeBatch(SMOKE_TEX);

	private static final List<Ult> ULTS = new CopyOnWriteArrayList<>();
	private static Anim anim;
	private static Mesh mesh;
	private static boolean loadFailed;

	private OpeGamma() {}

	// ================================================================== données

	/** Animation exportée de Blender. */
	static final class Anim {
		int ticks;
		float ref;
		boolean[] cut;
		int stab, bolts, pull, vanish;
		/** Décharges dans la cible pendant le coup, puis de la lance restée plantée (après la fin). */
		int[] internal, plant;
		float[][] c, b, t, cam;
	}

	/** Lance : sommets (x y z nx ny nz s ; repère de la lance, px : x épaisseur, y le long, z largeur ; s -1..1) et triangles. */
	record Mesh(float[] v, int[] tri) {}

	static Anim anim() {
		if (anim == null && !loadFailed) {
			load();
		}
		return anim;
	}

	static Mesh mesh() {
		if (mesh == null && !loadFailed) {
			load();
		}
		return mesh;
	}

	private static void load() {
		var rm = Minecraft.getInstance().getResourceManager();
		try {
			Optional<Resource> ra = rm.getResource(ANIM_ID), rmesh = rm.getResource(MESH_ID);
			if (ra.isEmpty() || rmesh.isEmpty()) {
				throw new IllegalStateException("ressource absente");
			}
			JsonObject root;
			try (BufferedReader r = ra.get().openAsReader()) {
				root = JsonParser.parseReader(r).getAsJsonObject();
			}
			Anim a = new Anim();
			a.ticks = root.get("ticks").getAsInt();
			a.ref = root.get("ref").getAsFloat();
			a.cut = new boolean[a.ticks + 2];
			for (var e : root.getAsJsonArray("cuts")) {
				int k = e.getAsInt();
				if (k >= 0 && k < a.cut.length) {
					a.cut[k] = true;
				}
			}
			JsonObject ev = root.getAsJsonObject("events");
			a.stab = ev.get("stab").getAsInt();
			a.bolts = ev.get("bolts").getAsInt();
			a.pull = ev.get("pull").getAsInt();
			a.internal = ints(ev.getAsJsonArray("internal"));
			a.plant = ev.has("plant") ? ints(ev.getAsJsonArray("plant")) : new int[0];
			a.vanish = ev.has("vanish") ? ev.get("vanish").getAsInt() : a.ticks;
			JsonArray frames = root.getAsJsonArray("frames");
			int n = frames.size();
			a.c = new float[n][];
			a.b = new float[n][];
			a.t = new float[n][];
			a.cam = new float[n][];
			for (int i = 0; i < n; i++) {
				JsonObject f = frames.get(i).getAsJsonObject();
				a.c[i] = floats(f.getAsJsonArray("c"));
				a.b[i] = floats(f.getAsJsonArray("b"));
				a.t[i] = floats(f.getAsJsonArray("t"));
				a.cam[i] = floats(f.getAsJsonArray("cam"));
			}
			a.ticks = Math.min(a.ticks, n - 1);
			List<Float> vs = new ArrayList<>();
			List<Integer> ts = new ArrayList<>();
			try (BufferedReader r = rmesh.get().openAsReader()) {
				String line;
				int mode = 0;
				while ((line = r.readLine()) != null) {
					line = line.trim();
					if (line.isEmpty() || line.startsWith("#")) {
						continue;
					}
					String[] p = line.split("\\s+");
					if (p[0].equals("v")) {
						mode = 1;
					} else if (p[0].equals("t")) {
						mode = 2;
					} else if (mode == 1) {
						for (String s : p) {
							vs.add(Float.parseFloat(s));
						}
					} else if (mode == 2) {
						for (String s : p) {
							ts.add(Integer.parseInt(s));
						}
					}
				}
			}
			float[] v = new float[vs.size()];
			for (int i = 0; i < v.length; i++) {
				v[i] = vs.get(i);
			}
			int[] tri = ts.stream().mapToInt(Integer::intValue).toArray();
			anim = a;
			mesh = new Mesh(v, tri);
		} catch (Exception e) {
			loadFailed = true;
			MinePiece.LOGGER.error("Gamma Knife : cinématique illisible ({}, {})", ANIM_ID, MESH_ID, e);
		}
	}

	private static int[] ints(JsonArray a) {
		int[] r = new int[a.size()];
		for (int i = 0; i < r.length; i++) {
			r[i] = a.get(i).getAsInt();
		}
		return r;
	}

	private static float[] floats(JsonArray a) {
		float[] f = new float[a.size()];
		for (int i = 0; i < f.length; i++) {
			f[i] = a.get(i).getAsFloat();
		}
		return f;
	}

	/** Valeurs à l'instant t (entre deux images : mélange linéaire). */
	static float[] row(float[][] ch, float t) {
		int last = ch.length - 1;
		if (t <= 0) {
			return ch[0];
		}
		if (t >= last) {
			return ch[last];
		}
		int k = (int) t;
		float u = t - k;
		float[] a = ch[k], b = ch[k + 1], out = new float[a.length];
		for (int i = 0; i < a.length; i++) {
			out[i] = a[i] + (b[i] - a[i]) * u;
		}
		return out;
	}

	/** Caméra à l'instant t : comme row, mais sans glisser à travers une coupe (l'image d'avant tient jusqu'à la coupe). */
	private static float[] camRow(Anim a, float t) {
		int k = Mth.clamp((int) Math.floor(t), 0, a.ticks);
		if (k >= a.ticks || a.cut[k + 1]) {
			return a.cam[k];
		}
		return row(a.cam, t);
	}

	/** Part de l'animation dans la pose (fondu de 2 ticks au début, de 5 ticks après la fin). */
	private static float weight(Anim a, float t) {
		return Mth.clamp((t + 0.5F) / 2.0F, 0.0F, 1.0F) * Mth.clamp((a.ticks + 5.0F - t) / 5.0F, 0.0F, 1.0F);
	}

	// ================================================================== coups en cours

	/** Un Gamma Knife : lanceur, cible, départ, cap ; t0 = temps du monde client au début. */
	public static final class Ult {
		final int caster, target;
		final Vec3 start, tgt, fwd, right;
		final float yaw;
		final long t0;
		volatile boolean stopped;
		boolean cinematic;
		int lastK = -1;
		/** Lance lâchée : sa place dans le repère de la cible (poitrine, cap du corps), prise au moment où Law la lâche. */
		Vec3 plantGrip, plantA;
		boolean planted;

		Ult(int caster, int target, Vec3 start, Vec3 tgt, float yaw, long t0) {
			this.caster = caster;
			this.target = target;
			this.start = start;
			this.tgt = tgt;
			this.yaw = yaw;
			this.t0 = t0;
			float r = yaw * Mth.DEG_TO_RAD;
			this.fwd = new Vec3(-Mth.sin(r), 0, Mth.cos(r));
			this.right = new Vec3(-fwd.z, 0, fwd.x);
		}

		/** Point de la scène de Blender dans le monde. */
		Vec3 scene(float r, float u, float f, float w) {
			Anim a = anim();
			float ref = a == null ? 3.0F : a.ref;
			Vec3 p = start.add(right.scale(r)).add(fwd.scale(f)).add(0, u, 0);
			Vec3 refTarget = start.add(fwd.scale(ref));
			return p.add(tgt.subtract(refTarget).scale(w));
		}
	}

	/** Début du coup (OpeFxPayload.GAMMA_ULT) : renvoie l'effet qui le dessine. */
	static OpeFx.Fx start(OpeFxPayload p, long born) {
		Anim a = anim();
		Minecraft mc = Minecraft.getInstance();
		if (a == null || mc.level == null) {
			return null;
		}
		// un coup encore en cinématique du même lanceur, ou une lance déjà plantée dans la même cible, est remplacé
		for (Ult o : ULTS) {
			if ((o.caster == p.owner() && born - o.t0 <= a.ticks) || o.target == p.other()) {
				end(o);
			}
		}
		Ult u = new Ult(p.owner(), p.other(), new Vec3(p.x(), p.y(), p.z()), new Vec3(p.vx(), p.vy(), p.vz()), p.a(), born);
		ULTS.add(u);
		if (mc.player != null && mc.player.getId() == u.caster) {
			mc.player.setYRot(u.yaw);
			mc.player.yRotO = u.yaw;
			mc.player.setXRot(8.0F);
			cinematic(u, a);
		}
		return new UltFx(u, a.vanish + VEIN_FADE);
	}

	/** Coup interrompu (OpeFxPayload.GAMMA_ULT_END) : la cinématique de ce lanceur s'arrête (une lance déjà plantée reste). */
	static void stop(int caster) {
		Anim a = anim();
		Minecraft mc = Minecraft.getInstance();
		for (Ult u : ULTS) {
			if (u.caster == caster && (a == null || mc.level == null || mc.level.getGameTime() - u.t0 <= a.ticks)) {
				end(u);
			}
		}
	}

	private static void end(Ult u) {
		u.stopped = true;
		ULTS.remove(u);
		if (u.cinematic) {
			CinematicCamera.stop();
		}
	}

	static void clear() {
		ULTS.clear();
	}

	/** Coup en cours vu par cette entité (lanceur en priorité), sinon null. */
	public static View view(Entity e, float partial) {
		if (ULTS.isEmpty()) {
			return null;
		}
		int id = e.getId();
		View best = null;
		for (Ult u : ULTS) {
			if (u.caster == id || (u.target == id && best == null)) {
				best = new View(u, (float) (e.level().getGameTime() + partial - u.t0), u.caster == id);
			}
		}
		return best;
	}

	/** Cible vivante pendant le coup et tant que la lance est plantée : pas de teinte rouge (elle cachait les veines vertes). */
	public static boolean hideHurtTint(View v, LivingEntity e) {
		Anim a = anim();
		return !v.caster() && a != null && e.isAlive() && v.t() < a.vanish + 2;
	}

	// ================================================================== caméra

	private static void cinematic(Ult u, Anim a) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null || !ComfortConfig.get().cinematics) {
			return;
		}
		boolean firstPerson = mc.options.getCameraType() == CameraType.FIRST_PERSON;
		// toutes les clés partagent les mêmes points : la courbe de la cinématique redonne exactement la caméra de Blender
		CinematicPoint pos = t -> camPoint(u, a, t, 0), look = t -> camPoint(u, a, t, 3);
		CinematicTimeline.Builder b = CinematicTimeline.builder(a.ticks + HANDOVER);
		for (int k = 0; k <= a.ticks; k++) {
			float[] cam = a.cam[k];
			if (k > 0 && a.cut[k]) {
				float[] prev = a.cam[k - 1];
				b.key(k - 0.05F, pos, look, prev[CAM_FOV], prev[CAM_ROLL], Ease.LINEAR);
			}
			b.key(k, pos, look, cam[CAM_FOV], cam[CAM_ROLL], Ease.LINEAR);
		}
		b.key(a.ticks + HANDOVER, handOver(p, firstPerson), lookAhead(p), mc.options.fov().get(), Ease.IN_OUT)
				.lockControls(true)
				.hideHud(true)
				.collisionRadius(0.15);
		Vec3 pivot = u.start.lerp(u.tgt, 0.5).add(0, 1.2, 0);
		u.cinematic = CinematicCamera.play(b.build(), u.t0, CinematicPoint.fixed(pivot), () -> u.cinematic = false);
	}

	private static Vec3 camPoint(Ult u, Anim a, float t, int off) {
		float[] c = camRow(a, t);
		return u.scene(c[off], c[off + 1], c[off + 2], c[CAM_W]);
	}

	private static float frac(float t) {
		return t - Mth.floor(t);
	}

	/** Dernière image : là où sera la caméra du joueur (devant le visage en 1re personne, derrière lui sinon). */
	private static CinematicPoint handOver(Entity p, boolean firstPerson) {
		return t -> p.getEyePosition(frac(t)).add(p.getViewVector(frac(t)).scale(firstPerson ? 0.3 : -4.0));
	}

	private static CinematicPoint lookAhead(Entity p) {
		return t -> p.getEyePosition(frac(t)).add(p.getViewVector(frac(t)).scale(10.0));
	}

	// ================================================================== poses

	/** Lanceur : pose de Blender (appelé à la fin de PlayerModel.setupAnim, via OpePose). */
	static boolean poseCaster(HumanoidModel<?> m, AvatarRenderState state) {
		View v = state.getData(KEY);
		Anim a = anim();
		if (v == null || !v.caster() || a == null) {
			return false;
		}
		float w = weight(a, v.t());
		if (w <= 0.0F) {
			return false;
		}
		float[] c = row(a.c, v.t());
		ModelPart[] parts = {m.head, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg};
		set(parts, c, C_PARTS, w);
		lean(parts, c[C_PARTS + 3] * w);
		return true;
	}

	/** Cible : cambrée, bras écartés, convulsions (appelé après model.setupAnim, pour tous les modèles). */
	public static void poseTarget(ModelPart root, View v) {
		Anim a = anim();
		if (v == null || v.caster() || a == null) {
			return;
		}
		float t = v.t();
		float w = weight(a, t);
		if (w <= 0.0F) {
			return;
		}
		Map<String, ModelPart> parts = ((ModelPartChildrenAccessor) (Object) root).minepiece$children();
		for (int depth = 0; parts.size() == 1 && depth < 3; depth++) {
			parts = ((ModelPartChildrenAccessor) (Object) parts.values().iterator().next()).minepiece$children();
		}
		float[] r = row(a.t, t);
		ModelPart[] hp = new ModelPart[PART_NAMES.length];
		for (int i = 0; i < hp.length; i++) {
			hp[i] = parts.get(PART_NAMES[i]);
		}
		if (hp[0] != null && hp[1] != null && hp[2] != null && hp[3] != null) {
			set(hp, r, T_PARTS, w);
			lean(hp, r[T_PARTS + 3] * w);
		}
		float shake = r[T_SHAKE] * w, lift = r[T_LIFT] * 16.0F * w;
		int seed = v.ult().target * 0x9E3779B1;
		for (Map.Entry<String, ModelPart> en : parts.entrySet()) {
			ModelPart p = en.getValue();
			p.y -= lift;
			if (shake > 0.01F) {
				int h = en.getKey().hashCode() * 0x85EBCA6B + seed;
				p.x += shake * 0.55F * jitter(t, h);
				p.z += shake * 0.55F * jitter(t, h + 1);
				p.xRot += shake * 0.17F * jitter(t, h + 2);
				p.yRot += shake * 0.09F * jitter(t, h + 3);
				p.zRot += shake * 0.17F * jitter(t, h + 4);
			}
		}
	}

	private static void set(ModelPart[] parts, float[] row, int off, float w) {
		for (int i = 0; i < 6; i++) {
			ModelPart p = parts[i];
			if (p != null) {
				p.xRot = Mth.lerp(w, p.xRot, row[off + i * 3]);
				p.yRot = Mth.lerp(w, p.yRot, row[off + i * 3 + 1]);
				p.zRot = Mth.lerp(w, p.zRot, row[off + i * 3 + 2]);
			}
		}
	}

	/**
	 * Le corps penche autour de la hanche, comme l'accroupissement du jeu : les jambes restent sous le bassin (elles
	 * reculent) et le haut du corps descend, au lieu que le bassin se détache des jambes.
	 */
	private static void lean(ModelPart[] parts, float b) {
		float dy = 12.0F * (1.0F - Mth.cos(b)), dz = 12.0F * Mth.sin(b);
		for (int i = 0; i < 4; i++) {
			if (parts[i] != null) {
				parts[i].y += dy;
			}
		}
		for (int i = 4; i < 6; i++) {
			if (parts[i] != null) {
				parts[i].z += dz;
			}
		}
	}

	/** Secousse -1..1 : convulsions (2 à 3 par seconde) et tremblement rapide. */
	private static float jitter(float t, int h) {
		return 0.6F * Mth.sin(t * (2.2F + 1.4F * rnd(h)) + rnd(h + 7) * Mth.TWO_PI)
				+ 0.4F * Mth.sin(t * (6.5F + 2.0F * rnd(h + 3)) + rnd(h + 11) * Mth.TWO_PI);
	}

	private static float rnd(int h) {
		h ^= h >>> 16;
		h *= 0x7FEB352D;
		h ^= h >>> 15;
		h *= 0x846CA68B;
		h ^= h >>> 16;
		return (h & 0xFFFFFF) / (float) 0x1000000;
	}

	/**
	 * Point du bras droit du lanceur (px du bras) dans le monde, d'après la pose de l'animation et le rendu du joueur
	 * (pivot de l'épaule, échelle 0,9375, rotation du corps).
	 */
	static Vec3 armPoint(Ult u, Entity e, float t, float partial, float lx, float ly, float lz) {
		Anim a = anim();
		float[] c = row(a.c, t);
		float w = weight(a, t);
		float b = c[C_PARTS + 3] * w;
		Vector3f q = new Vector3f(lx, ly, lz).rotate(new Quaternionf().rotationZYX(c[C_PARTS + 8] * w, c[C_PARTS + 7] * w, c[C_PARTS + 6] * w));
		q.add(-5.0F, 2.0F + 12.0F * (1.0F - Mth.cos(b)), 0.0F);
		Vector3f m = q.mul(1.0F / 16.0F).add(0.0F, -1.501F, 0.0F).mul(PLAYER_SCALE).mul(-1.0F, -1.0F, 1.0F);
		float bodyYaw = e instanceof LivingEntity le ? Mth.rotLerp(partial, le.yBodyRotO, le.yBodyRot) : u.yaw - c[C_YAW] * Mth.RAD_TO_DEG;
		m.rotateY((180.0F - bodyYaw) * Mth.DEG_TO_RAD);
		Vec3 base = e != null ? e.getPosition(partial) : u.scene(c[C_R], c[C_U], c[C_F], c[C_W]);
		return base.add(m.x, m.y, m.z);
	}

	// ================================================================== la lance-éclair

	/**
	 * Repère de la lance à un instant : origine (sous le poing, plus loin devant une fois enfoncée), axe vers la pointe,
	 * largeur (gardée verticale : le zigzag se voit de côté), épaisseur ; longueur (0..1 : elle pousse depuis le poing
	 * vers ses deux bouts) et éclat.
	 */
	record Spear(Vec3 grip, Vec3 a, Vec3 z, Vec3 x, float len, float glow) {
		/** Point de l'axe en zigzag, à y px du poing (queue -, pointe +). */
		Vec3 axis(float y) {
			float ws = 0.35F + 0.65F * len;
			return grip.add(a.scale(y * len * PXW)).add(z.scale(zig(y) * ws * PXW));
		}

		/** Point du repère de la lance (px, déjà mis à l'échelle de la longueur). */
		Vec3 local(float lx, float ly, float lz) {
			return grip.add(x.scale(lx * PXW)).add(a.scale(ly * PXW)).add(z.scale(lz * PXW));
		}
	}

	private static Spear frame(Vec3 grip, Vec3 a, Vec3 side, float len, float glow) {
		Vec3 up = new Vec3(0.0, 1.0, 0.0);
		Vec3 z = up.subtract(a.scale(a.dot(up)));
		z = z.lengthSqr() < 1.0E-6 ? side : z.normalize();
		return new Spear(grip, a, z, a.cross(z), len, glow);
	}

	/** Cap du corps de la cible (degrés). */
	private static float bodyYaw(Ult u, Entity te, float partial) {
		if (te instanceof LivingEntity le) {
			return Mth.rotLerp(partial, le.yBodyRotO, le.yBodyRot);
		}
		return te != null ? te.getYRot() : u.yaw + 180.0F;
	}

	/**
	 * La lance à l'instant t : dans la main de Law (sous le poing, la pointe visant la poitrine de la cible), puis, une
	 * fois lâchée (« pull »), plantée dans la cible : elle suit sa poitrine et la rotation de son corps, s'embrase à
	 * chaque décharge (« plant ») et se dissout à « vanish ». Null s'il n'y a rien à dessiner.
	 */
	static Spear spear(Ult u, Anim a, float t, float partial, Entity ce, Entity te, Vec3 chest) {
		float[] b = row(a.b, t);
		float len = b[B_LEN], glow = b[B_GLOW];
		if (t < a.pull) {
			if (ce == null || len < 0.01F) {
				return null;
			}
			Vec3 grip = armPoint(u, ce, t, partial, GRIP_X, GRIP_Y, GRIP_Z);
			Vec3 d = chest.subtract(grip);
			d = new Vec3(d.x, d.y * 0.35, d.z);   // presque à l'horizontale : elle traverse la poitrine sans plonger
			Vec3 ax = d.lengthSqr() < 0.04 ? u.fwd : d.normalize();
			// au coup, elle glisse dans la main jusqu'à ce que la poitrine tombe en son milieu : elle ressort autant dans
			// le dos qu'elle dépasse devant (la main reste sur la queue)
			float push = b.length > B_PUSH ? b[B_PUSH] : 0.0F;
			if (push > 0.0F) {
				double mid = (SPEAR_FRONT - SPEAR_BACK) * 0.5F * len * PXW;
				double sh = Mth.clamp(chest.subtract(grip).dot(ax) - mid, 0.0, (SPEAR_BACK - 3.0F) * len * PXW);
				grip = grip.add(ax.scale(sh * push));
			}
			return frame(grip, ax, u.right, len, glow);
		}
		if (te == null) {
			return null;
		}
		float yawRad = bodyYaw(u, te, partial) * Mth.DEG_TO_RAD;
		if (!u.planted) {
			// prise là où Law la lâche (même place que dans sa main), dans le repère de la cible
			Spear held = spear(u, a, a.pull - 0.01F, partial, ce, te, chest);
			Vec3 grip = held != null ? held.grip() : chest.subtract(u.fwd.scale(0.55));
			Vec3 ax = held != null ? held.a() : u.fwd;
			u.plantGrip = grip.subtract(chest).yRot(yawRad);
			u.plantA = ax.yRot(yawRad);
			u.planted = true;
		}
		for (int k : a.plant) {
			float d = t - k;
			if (d >= 0.0F && d < 4.0F) {
				glow = Math.max(glow, 1.7F - 0.7F * d / 4.0F);
			}
		}
		if (t > a.vanish) {
			len *= Mth.clamp(1.0F - (t - a.vanish) / 4.0F, 0.0F, 1.0F);
			if (len < 0.01F) {
				return null;
			}
		}
		return frame(chest.add(u.plantGrip.yRot(-yawRad)), u.plantA.yRot(-yawRad), u.right, len, glow);
	}

	/**
	 * Le maillage de Blender : halo (coque gonflée le long des normales) puis cœur facetté, vert vers blanc ; plus blanc
	 * quand la lance entre. Électrique : l'éclat saute d'une image à l'autre, le halo palpite. Faces de dos non dessinées.
	 */
	private static void drawSpear(Ctx c, OpeBatch B, Spear s, float time) {
		Mesh me = mesh();
		if (me == null) {
			return;
		}
		float len = s.len(), glow = s.glow();
		float ws = 0.35F + 0.65F * len;
		float hot = Mth.clamp(glow - 1.0F, 0.0F, 1.0F);
		int fi = (int) (time * 2.0F);
		float flick = 0.72F + 0.28F * rnd(fi * 7 + 3);
		float pulse = (0.8F + 0.2F * Mth.sin(time * 1.9F)) * (0.8F + 0.35F * rnd(fi * 13 + 5));
		float[] v = me.v();
		int[] tri = me.tri();
		Vector3f[] p = new Vector3f[3];
		int[] col = new int[3];
		for (int pass = 0; pass < 2; pass++) {
			float inflate = pass == 0 ? (0.7F + 0.5F * hot) * pulse : 0.0F;
			for (int i = 0; i + 2 < tri.length; i += 3) {
				for (int k = 0; k < 3; k++) {
					int o = tri[i + k] * 7;
					float nx = v[o + 3], ny = v[o + 4], nz = v[o + 5], sv = Math.abs(v[o + 6]);
					p[k] = c.rel(s.local(v[o] * ws + nx * inflate, v[o + 1] * len + ny * inflate, v[o + 2] * ws + nz * inflate));
					if (pass == 0) {
						col[k] = GuraMesh.argb(Mth.clamp(0.22F * glow * pulse, 0.0F, 0.6F), OpeFx.GAMMA_GLOW);
					} else {
						float light = 0.5F + 0.5F * Math.abs(nx);
						int rgb = OpeFx.lerpRgb(OpeFx.GAMMA_GLOW, OpeFx.GAMMA_CORE, Mth.clamp(0.2F + light * 0.7F + sv * 0.2F + hot * 0.6F, 0.0F, 1.0F));
						col[k] = GuraMesh.argb(Mth.clamp(0.9F * Math.min(1.0F, glow + 0.2F) * flick, 0.0F, 0.95F), rgb);
					}
				}
				// face de dos (la caméra est à l'origine) : cachée derrière l'autre côté
				Vector3f n = new Vector3f(p[1]).sub(p[0]).cross(new Vector3f(p[2]).sub(p[0]));
				if (n.dot(p[0]) > 0.0F) {
					continue;
				}
				B.quadUv(p[0], p[1], p[2], p[2], OpeBatch.SOLID, 0.5F, 0.5F, 0.5F, 0.5F, col[0], col[1], col[2], col[2]);
			}
		}
	}

	// ================================================================== calque de la cible

	/**
	 * La cible électrocutée de l'intérieur : veines vertes (révélées du cœur vers les membres), éclairs qui courent sous
	 * la peau (une autre image à chaque tick) et corps qui s'illumine de vert, plus fort à chaque décharge.
	 */
	@SuppressWarnings({"rawtypes", "unchecked"})
	public static final class VeinsLayer extends RenderLayer {
		private final RenderLayerParent parent;

		public VeinsLayer(RenderLayerParent parent) {
			super(parent);
			this.parent = parent;
		}

		@Override
		public void submit(PoseStack ps, SubmitNodeCollector collector, int light, EntityRenderState state0, float yRot, float xRot) {
			if (!(state0 instanceof LivingEntityRenderState state) || state.isInvisible) {
				return;
			}
			View v = state.getData(KEY);
			Anim a = anim();
			if (v == null || v.caster() || a == null) {
				return;
			}
			float t = v.t();
			int fi = (int) t;
			int sd = (int) (v.ult().t0 * 31L + v.ult().target);
			// décharge : 1 au coup, à chaque décharge interne et à chaque décharge de la lance plantée, retombe en 5 ticks
			float surge = 0.0F;
			for (int i = -1; i < a.internal.length + a.plant.length; i++) {
				float d = t - (i < 0 ? a.stab : i < a.internal.length ? a.internal[i] : a.plant[i - a.internal.length]);
				if (d >= 0.0F && d < 5.0F) {
					surge = Math.max(surge, 1.0F - d / 5.0F);
				}
			}
			if (t >= a.stab && t < a.vanish + 8.0F) {
				float on = Mth.clamp((t - a.stab) / 1.0F, 0.0F, 1.0F) * Mth.clamp(1.0F - (t - a.vanish) / 8.0F, 0.0F, 1.0F);
				// lance plantée (après que Law l'a lâchée) : un courant plus faible entre les décharges
				float base = t < a.pull ? 1.0F : 0.45F;
				submitShock(state, ps, collector, t, fi, sd, surge, on, base);
			}
			float amount = row(a.t, t)[T_VEINS];
			if (amount <= 0.001F) {
				return;
			}
			// éclat : vacille avec les éclairs (saut à chaque tick), s'embrase à chaque décharge, s'éteint après le coup
			float alpha = 0.62F + 0.3F * rnd(fi * 61 + sd) + 0.08F * Mth.sin(t * 7.7F);
			if (surge > 0.0F) {
				alpha = Math.max(alpha, 1.0F - (1.0F - surge) * 0.2F);
			}
			if (t > a.vanish) {
				alpha *= Mth.clamp(1.0F - (t - a.vanish) / VEIN_FADE, 0.0F, 1.0F);   // la lance partie, les veines s'éteignent
			}
			if (alpha <= 0.01F) {
				return;
			}
			float f = Mth.clamp(amount, 0.0F, 1.0F) * (VEINS.length - 1);
			int i0 = (int) f;
			float fr = f - i0;
			submitVeins(this.getParentModel(), state, ps, collector, i0, alpha);
			if (fr > 0.02F && i0 + 1 < VEINS.length) {
				submitVeins(this.getParentModel(), state, ps, collector, i0 + 1, alpha * fr);
			}
		}

		/**
		 * Le courant dans le corps : la peau s'allume de vert de l'intérieur (sa propre texture, pleine lumière) et des
		 * éclairs la parcourent, une autre image à chaque tick ; à chaque décharge, tout s'embrase et deux images se superposent.
		 */
		private void submitShock(LivingEntityRenderState state, PoseStack ps, SubmitNodeCollector collector, float t, int fi, int sd, float surge, float on,
				float base) {
			net.minecraft.client.model.EntityModel model = this.getParentModel();
			if (parent instanceof net.minecraft.client.renderer.entity.LivingEntityRenderer r) {
				Identifier skin = r.getTextureLocation(state);
				// vert franc (une teinte claire blanchit la peau) ; léger, sinon on ne voit plus les veines
				float glow = on * ((0.1F + 0.08F * rnd(fi * 17 + sd)) * base + 0.32F * surge);
				if (skin != null && glow > 0.01F) {
					collector.order(1).submitModel(model, state, ps, RenderTypes.eyes(skin), FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
							GuraMesh.argb(Mth.clamp(glow, 0.0F, 1.0F), BODY_GLOW), null, state.outlineColor);
				}
			}
			// stroboscope : la plupart des images franches, de temps en temps une presque éteinte
			float r0 = rnd(fi * 97 + sd);
			float strobe = r0 < 0.18F ? 0.25F : 0.6F + 0.4F * rnd(fi * 53 + sd + 1);
			float alpha = on * Math.max(strobe * base, surge);
			if (alpha <= 0.01F) {
				return;
			}
			int f0 = (int) (rnd(fi * 31 + sd) * SHOCK.length) % SHOCK.length;
			submitTex(model, state, ps, collector, SHOCK[f0], alpha);
			if (surge > 0.3F) {
				submitTex(model, state, ps, collector, SHOCK[(f0 + 1 + fi % (SHOCK.length - 1)) % SHOCK.length], alpha * surge * 0.8F);
			}
		}

		private static void submitTex(net.minecraft.client.model.EntityModel model, LivingEntityRenderState state, PoseStack ps,
				SubmitNodeCollector collector, Identifier tex, float alpha) {
			collector.order(3).submitModel(model, state, ps, RenderTypes.eyes(tex), FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
					GuraMesh.argb(Mth.clamp(alpha, 0.0F, 1.0F), 0xFFFFFF), null, state.outlineColor);
		}

		private static void submitVeins(net.minecraft.client.model.EntityModel model, LivingEntityRenderState state, PoseStack ps,
				SubmitNodeCollector collector, int index, float alpha) {
			collector.order(2).submitModel(model, state, ps, RenderTypes.eyes(VEINS[index]), FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
					GuraMesh.argb(Mth.clamp(alpha, 0.0F, 1.0F), 0xFFFFFF), null, state.outlineColor);
		}
	}

	// ================================================================== effet : déroulé du coup

	/** Le coup entier vu dans le monde : déplacement du lanceur, événements, puis le dessin de chaque image. */
	static final class UltFx extends OpeFx.Fx {
		final Ult u;
		final long seed;

		UltFx(Ult u, int life) {
			super(life);
			this.u = u;
			this.seed = u.t0 * 31L + u.target;
		}

		@Override
		void tick(ClientLevel level, float age) {
			Anim a = anim();
			if (u.stopped || a == null) {
				life = 0;
				return;
			}
			int k = (int) age;
			Minecraft mc = Minecraft.getInstance();
			Entity ce = level.getEntity(u.caster), te = level.getEntity(u.target);
			if (k <= a.ticks) {
				// cap du corps (le léger pivot de l'animation) ; le joueur local suit la trajectoire de Blender
				float[] c = row(a.c, Math.min(k + 1, a.ticks));
				float bodyYaw = u.yaw - c[C_YAW] * Mth.RAD_TO_DEG;
				if (ce instanceof LivingEntity le) {
					le.setYBodyRot(bodyYaw);
					le.setYHeadRot(bodyYaw);
				}
				if (ce == mc.player && mc.player != null) {
					drive(mc.player, u, c);
				}
				if (te instanceof LivingEntity lt) {
					lt.setYBodyRot(u.yaw + 180.0F);
					lt.setYHeadRot(u.yaw + 180.0F);
				}
			}
			for (int e = u.lastK + 1; e <= k; e++) {
				event(level, mc, a, e, ce, te);
			}
			u.lastK = k;
			particles(level, a, k, ce, te);
			if (k >= life) {
				ULTS.remove(u);
			}
		}

		/** Joueur local : déplacé (avec collisions) sur la position de la trajectoire au tick suivant. */
		private static void drive(LocalPlayer p, Ult u, float[] c) {
			if (p.isPassenger()) {
				return;
			}
			p.setYRot(u.yaw);
			Vec3 want = u.scene(c[C_R], c[C_U], c[C_F], c[C_W]);
			Vec3 d = want.subtract(p.position());
			p.setDeltaMovement(Vec3.ZERO);
			if (d.lengthSqr() > 1.0E-6) {
				p.move(MoverType.SELF, d);
			}
			p.resetFallDistance();
		}

		private void event(ClientLevel level, Minecraft mc, Anim a, int k, Entity ce, Entity te) {
			boolean near = mc.player != null && mc.player.position().distanceToSqr(u.tgt) < 30.0 * 30.0;
			Vec3 chest = chest(te, 1.0F);
			RandomSource rng = level.getRandom();
			if (k == a.stab) {
				if (near) {
					CameraShake.shake(2.6F, 12);
				}
				for (int i = 0; i < 40; i++) {
					Vec3 d = new Vec3(rng.nextGaussian(), rng.nextGaussian() * 0.6, rng.nextGaussian()).normalize().scale(0.25 + rng.nextDouble() * 0.5);
					level.addParticle(GREEN, chest.x, chest.y, chest.z, d.x, d.y, d.z);
				}
			}
			if (k == a.bolts && near) {
				CameraShake.shake(1.3F, 8);
			}
			for (int i : a.internal) {
				if (k == i) {
					if (near) {
						CameraShake.shake(1.7F, 7);
					}
					for (int j = 0; j < 18; j++) {
						level.addParticle(GREEN, chest.x, chest.y, chest.z, rng.nextGaussian() * 0.4, rng.nextGaussian() * 0.4, rng.nextGaussian() * 0.4);
					}
				}
			}
			if (k == a.pull && near) {
				CameraShake.shake(0.9F, 5);
			}
			// la lance restée plantée : décharges, puis elle se dissout dans une gerbe verte
			boolean alive = te != null && te.isAlive();
			boolean close = mc.player != null && mc.player.position().distanceToSqr(chest) < 16.0 * 16.0;
			for (int i : a.plant) {
				if (k == i && alive) {
					if (close) {
						CameraShake.shake(1.0F, 5);
					}
					for (int j = 0; j < 14; j++) {
						level.addParticle(GREEN, chest.x, chest.y, chest.z, rng.nextGaussian() * 0.35, rng.nextGaussian() * 0.35, rng.nextGaussian() * 0.35);
					}
				}
			}
			if (k == a.vanish && alive) {
				for (int j = 0; j < 24; j++) {
					level.addParticle(GREEN, chest.x, chest.y, chest.z, rng.nextGaussian() * 0.25, rng.nextGaussian() * 0.25 + 0.05, rng.nextGaussian() * 0.25);
				}
			}
		}

		private void particles(ClientLevel level, Anim a, int k, Entity ce, Entity te) {
			RandomSource rng = level.getRandom();
			if (k < 14 && ce != null) {
				Vec3 h = armPoint(u, ce, k, 1.0F, GRIP_X, GRIP_Y, 0.0F);
				for (int i = 0; i < 2; i++) {
					Vec3 o = new Vec3(rng.nextGaussian(), rng.nextGaussian(), rng.nextGaussian()).normalize().scale(0.6);
					level.addParticle(GREEN, h.x + o.x, h.y + o.y, h.z + o.z, -o.x * 0.12, -o.y * 0.12, -o.z * 0.12);
				}
			}
			if (k >= a.bolts && k < a.pull && te != null) {
				double w = te.getBbWidth() * 0.6, hgt = te.getBbHeight();
				for (int i = 0; i < 2; i++) {
					level.addParticle(GREEN, te.getX() + (rng.nextDouble() - 0.5) * w * 2, te.getY() + rng.nextDouble() * hgt,
							te.getZ() + (rng.nextDouble() - 0.5) * w * 2, rng.nextGaussian() * 0.1, rng.nextDouble() * 0.1, rng.nextGaussian() * 0.1);
				}
				if (k % 2 == 0) {
					level.addParticle(GREEN, te.getX(), te.getY() + hgt * 0.6, te.getZ(), rng.nextGaussian() * 0.1, 0.05, rng.nextGaussian() * 0.1);
				}
			}
			// lance plantée : quelques étincelles qui s'échappent de la plaie
			if (k >= a.pull && k < a.vanish && te != null && te.isAlive() && k % 3 == 0) {
				Vec3 ch = chest(te, 1.0F);
				level.addParticle(GREEN, ch.x, ch.y, ch.z, rng.nextGaussian() * 0.08, 0.04 + rng.nextDouble() * 0.06, rng.nextGaussian() * 0.08);
			}
		}

		/** Poitrine de la cible (soulevée avec elle). */
		private Vec3 chest(Entity te, float partial) {
			Anim a = anim();
			if (te == null) {
				return u.tgt.add(0, 1.15, 0);
			}
			float t = (float) (te.level().getGameTime() + partial - u.t0);
			float lift = a == null ? 0.0F : row(a.t, t)[T_LIFT] * weight(a, t);
			return te.getPosition(partial).add(0, te.getBbHeight() * 0.64 + lift, 0);
		}

		@Override
		void render(Ctx c, float t) {
			Anim a = anim();
			Minecraft mc = Minecraft.getInstance();
			if (a == null || mc.level == null || u.stopped) {
				return;
			}
			Entity ce = mc.level.getEntity(u.caster), te = mc.level.getEntity(u.target);
			Vec3 chest = chest(te, c.partial());
			Vec3 entry = chest.subtract(u.fwd.scale(te != null ? te.getBbWidth() * 0.45 : 0.3));
			OpeBatch B = OpeFx.BATCH;
			if (ce != null) {
				charge(c, B, a, t, ce);
				dash(c, B, a, t, ce);
			}
			Spear sp = spear(u, a, t, c.partial(), ce, te, chest);
			if (sp != null) {
				spearFx(c, B, t, sp);
			}
			stab(c, B, a, t, chest, entry);
			flash(c, B, mc, a, t);
			bolts(c, B, a, t, chest, te);
			smoke(c, a, t, chest, te != null && te.isAlive());
			pull(c, B, a, t, entry);
		}

		/** La lame se forme : lueur dans la main, étincelles vertes aspirées en spirale. */
		private void charge(Ctx c, OpeBatch B, Anim a, float t, Entity ce) {
			if (t > 16.0F) {
				return;
			}
			float g = Mth.clamp(t / 4.0F, 0.0F, 1.0F) * Mth.clamp((16.0F - t) / 2.5F, 0.0F, 1.0F);
			float grow = Mth.clamp((t - 4.0F) / 9.0F, 0.0F, 1.0F);
			Vec3 hand = armPoint(u, ce, t, c.partial(), GRIP_X, GRIP_Y, GRIP_Z);
			Vector3f h = c.rel(hand);
			B.billboard(h, 0.2F + 0.14F * grow + 0.03F * Mth.sin(t * 1.7F), 0.0F, OpeBatch.DISC, GuraMesh.argb(0.75F * g, OpeFx.GAMMA_GLOW));
			B.billboard(h, 0.09F + 0.05F * grow, t * 0.2F, OpeBatch.SPARK, GuraMesh.argb(0.9F * g, OpeFx.GAMMA_CORE));
			if (t < 13.0F) {
				for (int i = 0; i < 12; i++) {
					float ph = frac(t * 0.075F + i / 12.0F);
					float rad = 1.15F * (float) Math.pow(1.0F - ph, 1.3F);
					float ang = i * 2.4F + t * 0.28F;
					Vec3 p = hand.add(Mth.cos(ang) * rad, Mth.sin(ang * 1.3F) * rad * 0.6F, Mth.sin(ang) * rad);
					B.billboard(c.rel(p), 0.04F + 0.04F * ph, 0.0F, OpeBatch.SPARK, GuraMesh.argb(0.85F * ph * g, OpeFx.GAMMA_GLOW));
				}
				// l'électricité de l'air converge dans la main : petits éclairs, nouveaux deux fois par tick
				if (t >= 2.5F) {
					int fi = (int) (t * 2.0F);
					for (int i = 0; i < 3; i++) {
						int hh = (int) (seed * 271L + fi * 7919L + i * 613L);
						Vec3 dir = new Vec3(rnd(hh) - 0.5, rnd(hh + 1) - 0.35, rnd(hh + 2) - 0.5).normalize();
						Vec3 p0 = hand.add(dir.scale(0.45 + 0.6 * rnd(hh + 3)));
						OpeFx.bolt(c.rel(p0), h, hh, 1.25F, 0.009F, Mth.clamp(0.85F * g, 0.0F, 1.0F), 5, false, OpeFx.GAMMA_GLOW, OpeFx.GAMMA_CORE);
					}
				}
			}
		}

		/**
		 * La lance-éclair (dans la main ou plantée) : son maillage, un halo doux, des éclairs qui grésillent le long de ses
		 * coudes (nouveaux deux fois par tick), des arcs qui en sautent, une étincelle à chaque bout.
		 */
		private void spearFx(Ctx c, OpeBatch B, float t, Spear s) {
			drawSpear(c, B, s, t);
			float len = s.len(), glow = s.glow();
			Vec3 back = s.axis(-SPEAR_BACK), tip = s.axis(SPEAR_FRONT);
			float a = Mth.clamp(0.2F * glow, 0.0F, 0.5F);
			B.streak(c.rel(back), c.rel(tip), 0.13F, 0.13F, GuraMesh.argb(a * 0.8F, OpeFx.GAMMA_GLOW), GuraMesh.argb(a * 0.8F, OpeFx.GAMMA_GLOW), OpeBatch.DISC);
			int fi = (int) (t * 2.0F);
			float power = Mth.clamp(glow, 0.0F, 1.4F) * Mth.clamp(len * 1.5F, 0.0F, 1.0F);
			// le courant suit les coudes de la lance
			for (int j = 0; j < 2; j++) {
				for (int i = 0; i + 1 < ZIGZAG.length; i++) {
					long h = seed * 977L + fi * 7919L + j * 131L + i * 17L;
					OpeFx.bolt(c.rel(s.axis(ZIGZAG[i][0])), c.rel(s.axis(ZIGZAG[i + 1][0])), h, 1.6F, 0.008F + 0.004F * j,
							Mth.clamp(0.75F * power, 0.0F, 1.0F), 3, false, OpeFx.GAMMA_GLOW, OpeFx.GAMMA_CORE);
				}
			}
			// arcs qui sautent de la lance
			for (int i = 0; i < 4; i++) {
				int h = (int) (seed * 613L + fi * 104729L + i * 389L);
				if (rnd(h) > 0.7F) {
					continue;
				}
				Vec3 p0 = s.axis(-SPEAR_BACK + (SPEAR_BACK + SPEAR_FRONT) * (0.08F + 0.84F * rnd(h + 1)));
				Vec3 dir = new Vec3(rnd(h + 2) - 0.5, rnd(h + 3) - 0.5, rnd(h + 4) - 0.5).normalize();
				float l = (0.15F + 0.3F * rnd(h + 5)) * Mth.clamp(len * 1.5F, 0.3F, 1.0F);
				OpeFx.bolt(c.rel(p0), c.rel(p0.add(dir.scale(l))), h, 1.3F, 0.007F, Mth.clamp(0.9F * power, 0.0F, 1.0F), 4, false,
						OpeFx.GAMMA_GLOW, OpeFx.GAMMA_CORE);
			}
			for (int e = 0; e < 2; e++) {
				float fl = 0.55F + 0.45F * rnd(fi * 31 + 7 + e * 101);
				B.billboard(c.rel(e == 0 ? tip : back), (0.07F + 0.07F * fl) * (e == 0 ? 1.0F : 0.8F), t * 0.5F, OpeBatch.SPARK,
						GuraMesh.argb(Mth.clamp(0.85F * fl * power, 0.0F, 1.0F), OpeFx.GAMMA_CORE));
			}
			if (glow > 1.05F) {
				B.billboard(c.rel(tip), 0.35F * (glow - 1.0F), t * 0.3F, OpeBatch.SPARK, GuraMesh.argb(0.9F, OpeFx.GAMMA_CORE));
			}
		}

		/** Élan : traits de vitesse derrière Law. */
		private void dash(Ctx c, OpeBatch B, Anim a, float t, Entity ce) {
			if (t < 15.0F || t > a.stab) {
				return;
			}
			float fade = 1.0F - (t - 15.0F) / (a.stab - 15.0F);
			Vec3 base = ce.getPosition(c.partial());
			for (int i = 0; i < 7; i++) {
				float side = ((i * 37) % 7 - 3) * 0.13F;
				Vec3 p0 = base.add(0, 0.25 + i * 0.24, 0).add(u.right.scale(side)).subtract(u.fwd.scale(0.25));
				Vec3 p1 = p0.subtract(u.fwd.scale(1.1 + 0.6 * rnd(i * 91 + 5)));
				B.streak(c.rel(p0), c.rel(p1), 0.022F, 0.004F, GuraMesh.argb(0.6F * fade, 0xE8FFF0), GuraMesh.argb(0.0F, 0xE8FFF0), OpeBatch.SOLID);
			}
		}

		/** Le coup : grands anneaux verts autour de la lame, gerbe de rayons, traits blancs et cyan (surexposition). */
		private void stab(Ctx c, OpeBatch B, Anim a, float t, Vec3 chest, Vec3 entry) {
			float d = t - a.stab;
			if (d < 0.0F || d > 10.0F) {
				return;
			}
			Vector3f ax = new Vector3f((float) u.right.x, 0.0F, (float) u.right.z), ay = new Vector3f(0.0F, 1.0F, 0.0F);
			Vector3f e = c.rel(entry);
			for (int i = 0; i < 2; i++) {
				float di = d - i * 1.5F;
				if (di < 0.0F || di > 7.0F) {
					continue;
				}
				float s = di / 7.0F;
				float size = 0.3F + 2.4F * (float) OpeFx.ease(s);
				float al = (float) Math.pow(1.0F - s, 1.5F);
				B.flat(e, ax, ay, size, i * 0.7F, OpeBatch.RING, GuraMesh.argb(0.95F * al, i == 0 ? OpeFx.GAMMA_GLOW : OpeFx.GAMMA_CORE));
			}
			float s = d / 10.0F;
			B.billboard(c.rel(chest), 0.8F + 1.7F * (float) OpeFx.ease(s), d * 0.05F, OpeBatch.RAYS, GuraMesh.argb(0.85F * (1.0F - s), OpeFx.GAMMA_GLOW));
			if (d < 3.0F) {
				B.billboard(e, 1.0F, 0.0F, OpeBatch.DISC, GuraMesh.argb(0.9F * (1.0F - d / 3.0F), OpeFx.GAMMA_CORE));
			}
			if (d < 5.0F) {
				float al = 1.0F - d / 5.0F;
				for (int i = 0; i < 14; i++) {
					long h = seed * 131 + i;
					Vec3 dir = new Vec3(rnd((int) h) - 0.5, (rnd((int) h + 1) - 0.5) * 0.9, rnd((int) h + 2) - 0.5).normalize();
					float len = 2.5F + 2.5F * rnd((int) h + 3);
					Vec3 p0 = chest.add(dir.scale(0.3)), p1 = chest.add(dir.scale(0.3 + len * (0.6 + 0.4 * (float) OpeFx.ease(d / 5.0F))));
					int col = i % 3 == 0 ? STREAK_CYAN : 0xFFFFFF;
					B.streak(c.rel(p0), c.rel(p1), 0.06F, 0.008F, GuraMesh.argb(al, col), GuraMesh.argb(0.0F, col), OpeBatch.SOLID);
				}
			}
		}

		/** Flash blanc plein écran au moment où la lame entre (devant la caméra). */
		private void flash(Ctx c, OpeBatch B, Minecraft mc, Anim a, float t) {
			float d = t - a.stab;
			if (d < 0.0F || d > 3.5F) {
				return;
			}
			float strength;
			if (mc.player != null && mc.player.getId() == u.caster) {
				strength = 1.0F;
			} else {
				double dist = c.cam().distanceTo(u.tgt);
				strength = (float) Mth.clamp(1.0 - dist / 24.0, 0.0, 1.0) * 0.6F;
			}
			float al = strength * (d < 0.6F ? 1.0F : 1.0F - (d - 0.6F) / 2.9F);
			if (al <= 0.01F) {
				return;
			}
			Vector3fc f = mc.gameRenderer.mainCamera().forwardVector();
			B.billboard(new Vector3f(f).mul(0.25F), 2.0F, 0.0F, OpeBatch.SOLID, GuraMesh.argb(0.92F * al, 0xF4FFF6));
		}

		/**
		 * Éclairs verts qui jaillissent du corps (chaque tick de nouveaux), plus longs à chaque décharge interne ; après la
		 * cinématique, une gerbe à chaque décharge de la lance restée plantée.
		 */
		private void bolts(Ctx c, OpeBatch B, Anim a, float t, Vec3 chest, Entity te) {
			boolean main = t >= a.bolts && t <= a.pull + 1;
			float pf = 0.0F;
			if (te != null && te.isAlive()) {
				for (int k : a.plant) {
					float d = t - k;
					if (d >= 0.0F && d < 5.0F) {
						pf = Math.max(pf, 1.0F - d / 5.0F);
					}
				}
			}
			if (!main && pf <= 0.0F) {
				return;
			}
			float wdt = te != null ? te.getBbWidth() : 0.6F, hgt = te != null ? te.getBbHeight() : 1.8F;
			float flare = pf;
			for (int k : a.internal) {
				float d = t - k;
				if (d >= 0.0F && d < 4.0F) {
					flare = Math.max(flare, 1.0F - d / 4.0F);
				}
			}
			float start = main ? Mth.clamp((t - a.bolts) / 2.0F, 0.0F, 1.0F) + Mth.clamp(1.0F - (t - a.bolts) / 4.0F, 0.0F, 1.0F) * 0.8F : pf;
			int fi = (int) t;
			int n = main ? 5 + Math.round(6 * flare) + (t - a.bolts < 3.0F ? 5 : 0) : Math.round(10 * pf);
			for (int i = 0; i < n; i++) {
				int h = (int) (seed * 7919 + fi * 104729L + i * 31L);
				Vec3 o = chest.add((rnd(h) - 0.5) * wdt * 0.7, (rnd(h + 1) - 0.5) * hgt * 0.45, (rnd(h + 2) - 0.5) * wdt * 0.7);
				Vec3 dir = new Vec3(rnd(h + 3) - 0.5, rnd(h + 4) * 0.9 - 0.25, rnd(h + 5) - 0.5).normalize();
				float len = 0.8F + 1.5F * rnd(h + 6) + flare * (1.2F + 1.5F * rnd(h + 7)) + (start > 1.0F ? 1.0F : 0.0F);
				float al = Mth.clamp((0.55F + 0.45F * rnd(h + 8)) * Math.min(1.0F, start), 0.0F, 1.0F);
				OpeFx.bolt(c.rel(o), c.rel(o.add(dir.scale(len))), h, 1.15F, 0.03F + 0.015F * flare, al, 7, true, OpeFx.GAMMA_GLOW, OpeFx.GAMMA_CORE);
			}
			// éclairs qui rampent sur la peau, du côté de la caméra (nouveaux deux fois par tick) : le courant est DANS le corps
			Vec3 toCam = c.cam().subtract(chest);
			toCam = new Vec3(toCam.x, 0.0, toCam.z);
			toCam = toCam.lengthSqr() < 1.0E-4 ? u.fwd.scale(-1.0) : toCam.normalize();
			Vec3 side = new Vec3(-toCam.z, 0.0, toCam.x);
			int fc = (int) (t * 2.0F);
			int nc = main ? 6 + Math.round(5 * flare) : Math.round(8 * pf);
			for (int i = 0; i < nc; i++) {
				int h = (int) (seed * 31 + fc * 7L + i * 977L);
				Vec3 o = chest.add(toCam.scale(wdt * 0.5)).add(side.scale((rnd(h) - 0.5) * wdt * 0.95)).add(0.0, (rnd(h + 1) - 0.6) * hgt * 0.85, 0.0);
				float ang = rnd(h + 2) * Mth.TWO_PI, l = (0.25F + 0.45F * rnd(h + 3)) * Math.min(1.0F, start);
				Vec3 d = side.scale(Mth.cos(ang) * l).add(0.0, Mth.sin(ang) * l, 0.0);
				OpeFx.bolt(c.rel(o), c.rel(o.add(d)), h, 1.2F, 0.011F + 0.007F * flare, Mth.clamp(0.7F + 0.3F * flare, 0.0F, 1.0F), 5, rnd(h + 4) < 0.4F,
						OpeFx.GAMMA_GLOW, OpeFx.GAMMA_CORE);
			}
			float pulse = (0.7F + 0.3F * Mth.sin(t * 2.3F)) * (main ? 1.0F : pf);
			Vector3f m = c.rel(chest);
			B.billboard(m, 0.45F + 0.15F * pulse + 0.9F * flare, t * 0.03F, OpeBatch.DISC, GuraMesh.argb(Mth.clamp(0.45F * pulse + 0.4F * flare, 0.0F, 1.0F), OpeFx.GAMMA_GLOW));
			if (flare > 0.0F) {
				Vector3f ax = new Vector3f((float) u.right.x, 0.0F, (float) u.right.z), ay = new Vector3f(0.0F, 1.0F, 0.0F);
				B.flat(m, ax, ay, 0.4F + 1.4F * (1.0F - flare), 0.0F, OpeBatch.RING, GuraMesh.argb(0.8F * flare, OpeFx.GAMMA_GLOW));
				B.billboard(m, 0.6F + 0.8F * (1.0F - flare), t * 0.1F, OpeBatch.RAYS, GuraMesh.argb(0.6F * flare, OpeFx.GAMMA_CORE));
			}
		}

		/**
		 * Fumée blanche style anime : une vague au coup, une plus petite à chaque décharge interne, deux bouffées à chaque
		 * décharge de la lance plantée (si la cible vit encore).
		 */
		private void smoke(Ctx c, Anim a, float t, Vec3 chest, boolean alive) {
			int waves = 1 + a.internal.length + (alive ? a.plant.length : 0);
			for (int wv = 0; wv < waves; wv++) {
				float t0 = wv == 0 ? a.stab : wv <= a.internal.length ? a.internal[wv - 1] : a.plant[wv - 1 - a.internal.length];
				int count = wv == 0 ? 12 : wv <= a.internal.length ? 3 : 2;
				for (int j = 0; j < count; j++) {
					int h = (int) (seed * 17 + wv * 1009L + j * 131L);
					float sj = t0 + (wv == 0 ? j * 0.35F : j * 0.6F);
					float life = (wv == 0 ? 22.0F : 15.0F) + 8.0F * rnd(h);
					float pa = t - sj;
					if (pa < 0.0F || pa > life) {
						continue;
					}
					float s = pa / life;
					// la fumée s'écarte du corps (la cible reste visible au milieu, comme dans l'anime)
					float ang = (j + rnd(h + 1) * 0.8F) / count * Mth.TWO_PI;
					float reach = (wv == 0 ? 0.6F + 1.7F * rnd(h + 2) : 1.0F + 0.9F * rnd(h + 2)) * (float) OpeFx.ease(Math.min(1.0F, (wv == 0 ? 0.25F : 0.6F) + s * 1.5F));
					float rise = (rnd(h + 3) - 0.35F) * 1.1F * s + (rnd(h + 4) - 0.6F) * 0.9F;
					Vec3 p = chest.add(Mth.cos(ang) * reach, rise, Mth.sin(ang) * reach);
					float size = (0.28F + 0.35F * rnd(h + 5)) * (0.5F + 0.8F * (float) OpeFx.ease(Math.min(1.0F, s * 1.4F)));
					float al = Math.min(1.0F, pa / 1.5F) * (1.0F - s * s) * 0.72F;
					SMOKE.billboard(c.rel(p), size, rnd(h + 6) * Mth.TWO_PI + pa * 0.02F * (rnd(h + 7) - 0.5F), PUFFS[j & 3], GuraMesh.argb(al, SMOKE_WHITE));
				}
			}
		}

		/** Law lâche la lance : gerbe d'étincelles vertes qui sort de la plaie. */
		private void pull(Ctx c, OpeBatch B, Anim a, float t, Vec3 entry) {
			float d = t - a.pull;
			if (d < 0.0F || d > 7.0F) {
				return;
			}
			float s = d / 7.0F;
			for (int i = 0; i < 12; i++) {
				int h = (int) (seed * 53 + i * 211L);
				Vec3 dir = u.fwd.scale(-1.0).add((rnd(h) - 0.5) * 1.2, (rnd(h + 1) - 0.3) * 1.0, (rnd(h + 2) - 0.5) * 1.2).normalize();
				Vec3 p = entry.add(dir.scale((0.2 + 1.8 * rnd(h + 3)) * OpeFx.ease(s)));
				B.billboard(c.rel(p), 0.08F * (1.0F - s) + 0.03F, d * 0.3F, OpeBatch.SPARK, GuraMesh.argb(1.0F - s, OpeFx.GAMMA_CORE));
			}
			B.billboard(c.rel(entry), 0.6F * (1.0F - s), 0.0F, OpeBatch.DISC, GuraMesh.argb(0.8F * (1.0F - s), OpeFx.GAMMA_GLOW));
		}
	}
}
