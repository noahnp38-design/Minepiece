package minepiece.noah.client.buki;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import minepiece.noah.ability.buki.BukiAbilities;
import minepiece.noah.ability.buki.BukiFxPayload;
import minepiece.noah.client.WadoShake;
import minepiece.noah.client.haki.buso.BusoVisual;
import minepiece.noah.haki.BusoTimeline;
import minepiece.noah.haki.HakiData;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Buki Buki no Mi, côté client : état synchronisé de chaque joueur (action reçue du serveur), armes dessinées dans le
 * monde (épée géante d'Espada Girl, missile, armes de jambe vues à la 1re personne), tirs (balles traçantes, éclairs de
 * bouche, douilles, étincelles), onde tranchante, explosion, éclats du corps qui se reforme. Les armes de jambe vues de
 * l'extérieur sont dessinées par BukiLayer, accrochées à la vraie jambe animée (BukiPose).
 */
public final class BukiFx {
	/** Ce que devient le joueur à cette image (pour la pose, la couche des armes de jambe et le corps caché). */
	public record View(int action, float t, float form, float spin, float chop, float blade, boolean hide, float white, float ribbon,
			float haki, boolean king) {}

	public static final RenderStateDataKey<View> KEY = RenderStateDataKey.create(() -> "minepiece buki");

	static final Identifier GLOW = tex("glow"), FLASH = tex("flash"), SMOKE = tex("smoke"), RING = tex("ring");

	private static Identifier tex(String name) {
		return MinePiece.id("textures/fx/buki/" + name + ".png");
	}

	static final class State {
		int action;
		double start;
		int dur;
		float spinBase;
		double lastShot = -1.0E9;
	}

	private static final Map<Integer, State> STATES = new HashMap<>();
	private static final List<Fx> EFFECTS = new ArrayList<>();
	private static final List<Spr> SPRITES = new ArrayList<>();
	private static final Random RNG = new Random();
	/** Bouche de l'arme du joueur local vue à la 1re personne (monde), pour faire partir ses balles de là. */
	private static Vec3 fpMuzzle;
	/** Vrai si la caméra a été passée en vue de dos par Espada Girl / Missile Girl (remise à la 1re personne à la fin). */
	private static boolean autoCamera;
	private static double fpMuzzleTime = -1.0E9;

	private BukiFx() {}

	static double now(float partial) {
		Minecraft mc = Minecraft.getInstance();
		return mc.level == null ? 0 : mc.level.getGameTime() + partial;
	}

	public static void clear() {
		STATES.clear();
		EFFECTS.clear();
		SPRITES.clear();
	}

	// ================================================================== réception

	public static void receive(BukiFxPayload p) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		double now = level.getGameTime();
		Vec3 a = new Vec3(p.x(), p.y(), p.z()), b = new Vec3(p.x2(), p.y2(), p.z2());
		switch (p.kind()) {
			case BukiFxPayload.ACTION -> {
				int act = (int) p.a();
				State old = STATES.get(p.owner());
				if (act == BukiAbilities.ACT_NONE) {
					STATES.remove(p.owner());
					return;
				}
				State s = new State();
				s.action = act;
				s.start = now;
				s.dur = p.ticks();
				if (act == BukiAbilities.ACT_GATLING_STOP && old != null && old.action == BukiAbilities.ACT_GATLING) {
					s.spinBase = gatlingSpin((float) (now - old.start));
					s.lastShot = old.lastShot;
				}
				STATES.put(p.owner(), s);
				// transformé en épée ou en missile : la caméra passe derrière le joueur (à la 1re personne on ne verrait rien)
				if (mc.player != null && p.owner() == mc.player.getId() && (act == BukiAbilities.ACT_ESPADA || act == BukiAbilities.ACT_MISSILE)
						&& mc.options.getCameraType().isFirstPerson()) {
					mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
					autoCamera = true;
				}
				Entity e = level.getEntity(p.owner());
				if (e != null) {
					started(level, e, act);
				}
			}
			case BukiFxPayload.SHOT -> {
				State s = STATES.get(p.owner());
				if (s != null) {
					s.lastShot = now;
				}
				boolean own = mc.player != null && p.owner() == mc.player.getId();
				boolean gat = p.b() > 0.5F;
				int hk = hakiKind(level.getEntity(p.owner()));
				EFFECTS.add(new Tracer(a, b, now, gat ? 2.0F : 3.0F, gat, own, hk));
				Vec3 dir = b.subtract(a);
				dir = dir.lengthSqr() < 1.0E-6 ? new Vec3(0, 0, 1) : dir.normalize();
				EFFECTS.add(new Flash(a, dir, now, gat ? 0.55F : 1.0F, own));
				int smoke = gat ? 1 : 4;
				for (int i = 0; i < smoke; i++) {
					spr(SMOKE, false, a.add(dir.scale(0.2)), dir.scale(0.04).add(rv(0.02)), gat ? 0.18F : 0.3F, gat ? 0.5F : 0.9F,
							0xD8D8D8, 0x9A9A9A, gat ? 14 : 26, 0.45F, -0.002F);
				}
				if (gat) {
					// douille éjectée sur le côté de la Gatling
					Entity e = level.getEntity(p.owner());
					Vec3 side = e == null ? new Vec3(1, 0, 0) : rightOf(e.getYRot());
					Vec3 at = a.subtract(dir.scale(0.9)).add(0, 0.1, 0);
					EFFECTS.add(new Casing(level, at, side.scale(0.12 + RNG.nextFloat() * 0.06).add(0, 0.18 + RNG.nextFloat() * 0.08, 0).add(rv(0.03)),
							now));
				}
				if (p.a() > 0.5F) {
					int n = gat ? 3 : 10;
					for (int i = 0; i < n; i++) {
						spr(GLOW, true, b, dir.scale(-0.08).add(rv(0.18)), 0.09F, 0.02F, 0xFFE9A0, 0xFF7A20, 6 + RNG.nextInt(5), 1.0F, 0.02F);
					}
					spr(FLASH, true, b, Vec3.ZERO, gat ? 0.35F : 0.8F, gat ? 0.2F : 0.5F, 0xFFF4C8, 0xFFA040, 3, 1.0F, 0);
				}
				if (p.a() > 0.5F && hk > 0) {
					// impact de Haki : éclats noirs et éclair violet (rouge pour les Rois)
					int halo = hk == 2 ? 0xE0203A : 0x9A6CFF;
					for (int i = 0; i < (gat ? 2 : 7); i++) {
						spr(SMOKE, false, b, dir.scale(-0.06).add(rv(0.12)), 0.12F, 0.35F, 0x140A1E, 0x0A0610, 8 + RNG.nextInt(5), 0.9F, 0);
					}
					spr(FLASH, true, b, Vec3.ZERO, gat ? 0.4F : 0.9F, gat ? 0.25F : 0.6F, halo, 0x2A1040, 4, 0.9F, 0);
				}
			}
			case BukiFxPayload.SLAM -> {
				EFFECTS.add(new Slam(a, b, now, p.a(), hakiKind(level.getEntity(p.owner()))));
				if (mc.player != null && mc.player.position().distanceTo(a) < 18) {
					WadoShake.start(8, 3);
				}
			}
			case BukiFxPayload.WAVE -> EFFECTS.add(new Wave(a, b, now, p.a(), Math.max(1, p.ticks()), hakiKind(level.getEntity(p.owner()))));
			case BukiFxPayload.BOOM -> {
				EFFECTS.add(new Boom(a, now, p.a(), hakiKind(level.getEntity(p.owner()))));
				if (mc.player != null) {
					double d = mc.player.position().distanceTo(a);
					if (d < 40) {
						WadoShake.start(14, d < 12 ? 6 : 3);
					}
				}
			}
			default -> {}
		}
	}

	/** Début d'une action : éclat métallique de la transformation, éclats qui reviennent (corps qui se reforme). */
	private static void started(ClientLevel level, Entity e, int act) {
		double now = level.getGameTime();
		Vec3 c = e.position().add(0, 0.9, 0);
		switch (act) {
			case BukiAbilities.ACT_ESPADA, BukiAbilities.ACT_MISSILE -> {
				spr(FLASH, true, c, Vec3.ZERO, 0.6F, 2.6F, 0xFFFFFF, 0xB8D4FF, 6, 1.0F, 0);
				for (int i = 0; i < 14; i++) {
					spr(GLOW, true, c.add(rv(0.5)), rv(0.18), 0.12F, 0.02F, 0xFFFFFF, 0x9CC4FF, 8 + RNG.nextInt(8), 1.0F, 0);
				}
			}
			case BukiAbilities.ACT_REVOLVER, BukiAbilities.ACT_GATLING -> {
				if (!(e instanceof Player pl)) {
					return;
				}
				// petites étincelles blanches autour de la partie qui se transforme (bras ou jambe)
				Vec3 at = act == BukiAbilities.ACT_REVOLVER ? BukiAbilities.shoulder(pl).add(e.getLookAngle().scale(0.6))
						: BukiAbilities.hip(pl).add(e.getLookAngle().scale(0.6));
				for (int i = 0; i < 8; i++) {
					spr(GLOW, true, at.add(rv(0.3)), rv(0.06), 0.1F, 0.02F, 0xFFFFFF, 0xB8D4FF, 6 + RNG.nextInt(6), 1.0F, 0);
				}
			}
			case BukiAbilities.ACT_REFORM -> EFFECTS.add(new Reform(e.getId(), c, now));
			default -> {}
		}
	}

	// ================================================================== état -> vue

	/** Vue du joueur e à l'instant partial (null : aucune technique du Buki Buki no Mi). */
	public static View view(Entity e, float partial) {
		State s = STATES.get(e.getId());
		if (s == null) {
			return null;
		}
		float t = (float) (now(partial) - s.start);
		View v = baseView(s, t);
		if (v == null) {
			return null;
		}
		// Haki de l'Armement : les armes se recouvrent de noir (Haki des Rois : liseré rouge)
		return new View(v.action(), v.t(), v.form(), v.spin(), v.chop(), v.blade(), v.hide(), v.white(), v.ribbon(), hakiCoat(e, partial),
				HakiData.has(e, HakiData.F_INFUSE));
	}

	/**
	 * Recouvrement de Haki de l'Armement des armes du joueur (0..1) : suit le durcissement de ses poings (BusoVisual), puis
	 * la vague noire part de la base de l'arme vers sa pointe ; elle repart en sens inverse quand l'Armement est relâché.
	 */
	public static float hakiCoat(Entity e, float partial) {
		float c = BusoVisual.coverage(e, partial);
		return sm((c - 4.0F) / (BusoTimeline.FULL - BusoTimeline.SETTLE - 4.0F));
	}

	/** Haki du joueur pour les effets (balles, onde, impacts) : 0 aucun, 1 Armement, 2 Haki des Rois. */
	static int hakiKind(Entity e) {
		if (e == null || !HakiData.has(e, HakiData.F_ARM)) {
			return 0;
		}
		return HakiData.has(e, HakiData.F_INFUSE) ? 2 : 1;
	}

	private static View baseView(State s, float t) {
		return switch (s.action) {
			case BukiAbilities.ACT_REVOLVER -> {
				float back = BukiAbilities.REVOLVER_TICKS - 6;
				yield new View(s.action, t, revolverForm(t), 0, 0, 0, false, Math.max(morphIn(t, 5), morphOut(t, back)),
						Math.max(ribbonIn(t, 5), ribbonOut(t, back)), 0, false);
			}
			case BukiAbilities.ACT_GATLING -> new View(s.action, t, sm(t / BukiAbilities.GATLING_FORM), gatlingSpin(t), 0, 0, false,
					morphIn(t, BukiAbilities.GATLING_FORM - 1), ribbonIn(t, BukiAbilities.GATLING_FORM - 1), 0, false);
			case BukiAbilities.ACT_GATLING_STOP -> {
				float k = Mth.clamp(t / BukiAbilities.GATLING_STOP, 0, 1);
				float spin = s.spinBase + SPIN * BukiAbilities.GATLING_STOP * (k - k * k * 0.5F);
				yield new View(s.action, t, 1.0F - sm(k), spin, 0, 0, false, morphOut(t, 0), ribbonOut(t, 0), 0, false);
			}
			case BukiAbilities.ACT_ESPADA -> {
				float back = BukiAbilities.ESPADA_HOLD + 1;
				yield new View(s.action, t, 0, 0, chopAngle(t), bladeGrow(t), false,
						Math.max(morphIn(t, BukiAbilities.ESPADA_GROW), morphOut(t, back)),
						Math.max(ribbonIn(t, BukiAbilities.ESPADA_GROW), ribbonOut(t, back)), 0, false);
			}
			case BukiAbilities.ACT_MISSILE -> new View(s.action, t, sm(t / BukiAbilities.MISSILE_FORM), 0, 0, 0, true,
					morphIn(t, BukiAbilities.MISSILE_FORM), ribbonIn(t, BukiAbilities.MISSILE_FORM), 0, false);
			case BukiAbilities.ACT_REFORM -> new View(s.action, t, 0, 0, 0, 0, t < BukiAbilities.REFORM_TICKS - 1, 0, 0, 0, false);
			default -> null;
		};
	}

	/** Buki-morphose : la partie devient blanche dès le début, et le reste jusqu'à ce que l'arme soit formée (formEnd). */
	static float morphIn(float t, float formEnd) {
		return sm(t / 1.5F) * (1.0F - sm((t - formEnd) / 4.0F));
	}

	/** Rubans : apparaissent tout de suite, tournent pendant la transformation, s'effacent un peu après la blancheur. */
	static float ribbonIn(float t, float formEnd) {
		return sm(t / 1.5F) * (1.0F - sm((t - formEnd - 1.0F) / 5.0F));
	}

	/** Retour au corps : l'arme blanchit de nouveau à partir de start. */
	static float morphOut(float t, float start) {
		return sm((t - start) / 2.5F);
	}

	static float ribbonOut(float t, float start) {
		return sm((t - start) / 2.0F);
	}

	/** Copie la vue dans l'état de rendu ; pendant les techniques le corps fait face au regard ; missile : corps caché. */
	public static void extract(Avatar entity, AvatarRenderState state, float partial) {
		View v = view(entity, partial);
		state.setData(KEY, v);
		if (v == null) {
			return;
		}
		state.bodyRot = Mth.rotLerp(partial, entity.yRotO, entity.getYRot());
		state.yRot = 0.0F;
		if (v.hide() && !state.isInvisible) {
			state.isInvisible = true;
			state.isInvisibleToPlayer = true;    // vrai = aucun fantôme translucide du corps humain
		}
	}

	static final float SPIN = 0.95F;

	/** Angle des canons de la Gatling (radians) : ils se mettent à tourner puis tournent à pleine vitesse. */
	static float gatlingSpin(float t) {
		float t0 = 4, t1 = BukiAbilities.GATLING_FIRE;
		if (t < t0) {
			return 0;
		}
		if (t < t1) {
			return SPIN * (t - t0) * (t - t0) / (2 * (t1 - t0));
		}
		return SPIN * (t1 - t0) * 0.5F + SPIN * (t - t1);
	}

	static float revolverForm(float t) {
		return sm(t / 4.0F) * (1.0F - sm((t - (BukiAbilities.REVOLVER_TICKS - 5)) / 4.0F));
	}

	/** Espada Girl : taille de la lame (0..1) : elle pousse, puis rentre dans le corps à la fin. */
	static float bladeGrow(float t) {
		return sm(t / BukiAbilities.ESPADA_GROW) * (1.0F - sm((t - BukiAbilities.ESPADA_HOLD - 2) / (BukiAbilities.ESPADA_TICKS - BukiAbilities.ESPADA_HOLD - 2)));
	}

	/** Espada Girl : inclinaison de la lame vers l'avant (radians) : élan en arrière, chute, rebond, retour. */
	static float chopAngle(float t) {
		float down = (float) Math.toRadians(BukiAbilities.BLADE_DOWN), back = -0.5F;
		if (t < BukiAbilities.ESPADA_GROW) {
			return 0;
		}
		if (t < BukiAbilities.ESPADA_WIND) {
			return back * sm((t - BukiAbilities.ESPADA_GROW) / (BukiAbilities.ESPADA_WIND - BukiAbilities.ESPADA_GROW));
		}
		if (t < BukiAbilities.ESPADA_HIT) {
			float k = (t - BukiAbilities.ESPADA_WIND) / (BukiAbilities.ESPADA_HIT - BukiAbilities.ESPADA_WIND);
			return Mth.lerp(k * k * k, back, down);
		}
		if (t < BukiAbilities.ESPADA_HOLD) {
			float d = t - BukiAbilities.ESPADA_HIT;
			return down - 0.07F * Mth.sin(d * 1.6F) * (float) Math.exp(-d * 0.45F);
		}
		return down * (1.0F - sm((t - BukiAbilities.ESPADA_HOLD) / (BukiAbilities.ESPADA_TICKS - BukiAbilities.ESPADA_HOLD - 1)));
	}

	static float sm(float x) {
		x = Mth.clamp(x, 0, 1);
		return x * x * (3 - 2 * x);
	}

	static Vec3 rightOf(float yawDeg) {
		float yaw = yawDeg * Mth.DEG_TO_RAD;
		return new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw));
	}

	static Vec3 rv(double s) {
		return new Vec3((RNG.nextDouble() * 2 - 1) * s, (RNG.nextDouble() * 2 - 1) * s, (RNG.nextDouble() * 2 - 1) * s);
	}

	// ================================================================== tick

	public static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		double now = level.getGameTime();
		if (autoCamera && (mc.player == null || !STATES.containsKey(mc.player.getId()))) {
			autoCamera = false;   // fin de la transformation : retour à la 1re personne (si la caméra n'a pas été changée)
			if (mc.options.getCameraType() == CameraType.THIRD_PERSON_BACK) {
				mc.options.setCameraType(CameraType.FIRST_PERSON);
			}
		}
		Iterator<Map.Entry<Integer, State>> it = STATES.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Integer, State> en = it.next();
			State s = en.getValue();
			double t = now - s.start;
			Entity e = level.getEntity(en.getKey());
			if (e == null || (s.dur > 0 && t > s.dur) || t > 400) {
				it.remove();
				continue;
			}
			if (s.action == BukiAbilities.ACT_MISSILE && e instanceof Player p && !p.isInvisible()) {
				missileTrail(p, (float) t);
			}
		}
		EFFECTS.removeIf(fx -> {
			fx.tick(level, now);
			return fx.dead || now - fx.born > fx.life + 1;
		});
		SPRITES.removeIf(s -> {
			s.px = s.x;
			s.py = s.y;
			s.pz = s.z;
			s.x += s.vx;
			s.y += s.vy;
			s.z += s.vz;
			s.vy += s.grav;
			s.vx *= 0.92;
			s.vy *= 0.92;
			s.vz *= 0.92;
			return ++s.age >= s.life;
		});
	}

	/** Missile : flammes et fumée derrière la tuyère. */
	private static void missileTrail(Player p, float t) {
		Vec3 look = p.getLookAngle();
		Vec3 c = p.position().add(0, 0.9, 0);
		float k = sm(t / BukiAbilities.MISSILE_FORM);
		Vec3 tail = c.subtract(look.scale(1.85 * k));
		if (t > BukiAbilities.MISSILE_FORM - 2) {
			for (int i = 0; i < 3; i++) {
				spr(GLOW, true, tail.add(rv(0.12)), look.scale(-0.25).add(rv(0.04)), 0.55F, 0.15F, 0xFFE4A0, 0xFF4A10, 5 + RNG.nextInt(3), 1.0F, 0);
			}
			spr(SMOKE, false, tail.subtract(look.scale(0.6)).add(rv(0.15)), look.scale(-0.05).add(rv(0.02)), 0.5F, 1.6F, 0x9A9A9A, 0x4A4A4E,
					30 + RNG.nextInt(10), 0.6F, 0.004F);
		} else {
			spr(GLOW, true, c.add(rv(0.6)), rv(0.05), 0.15F, 0.02F, 0xFFFFFF, 0x9CC4FF, 6, 1.0F, 0);
		}
	}

	// ================================================================== rendu

	public static void render(LevelRenderContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		var ls = ctx.levelState();
		float partial = ls.worldPartialTicks;
		Vec3 cam = ls.cameraRenderState.pos;
		SubmitNodeCollector col = ctx.submitNodeCollector();
		double now = ls.gameTime + partial;
		List<MeshDraw> draws = new ArrayList<>();
		List<RibbonDraw> ribbons = new ArrayList<>();
		boolean fpCam = mc.options.getCameraType().isFirstPerson();
		for (Player p : level.players()) {
			State s = STATES.get(p.getId());
			if (s == null || p.isInvisible()) {
				continue;
			}
			View v = view(p, partial);
			if (v == null) {
				continue;
			}
			boolean fp = fpCam && p == mc.getCameraEntity();
			Vec3 pos = p.getPosition(partial);
			float yaw = Mth.rotLerp(partial, p.yRotO, p.getYRot()) * Mth.DEG_TO_RAD;
			float pitch = Mth.lerp(partial, p.xRotO, p.getXRot()) * Mth.DEG_TO_RAD;
			int light = light(level, pos.add(0, 1.0, 0));
			float time = (float) (now % 10000.0);
			switch (v.action()) {
				case BukiAbilities.ACT_ESPADA -> {
					if (v.blade() > 0.01F) {
						Matrix4f base = new Matrix4f().translate((float) (pos.x - cam.x), (float) (pos.y + BukiAbilities.WAIST_Y - cam.y),
								(float) (pos.z - cam.z)).rotateY(-yaw);
						Matrix4f blade = new Matrix4f(base).rotateX(v.chop()).scale(0.35F + 0.65F * v.blade(), v.blade(), 0.35F + 0.65F * v.blade());
						BukiMesh.Clip clip = fp ? (x, y, z) -> x * x + y * y + z * z < 1.7F : null;
						draws.add(new MeshDraw(BukiModels.BLADE, blade, 0.03F, light, clip, v.white(), v.haki(), v.king()));
						if (!fp) {
							float g = Math.min(1.0F, v.blade() * 1.6F);
							draws.add(new MeshDraw(BukiModels.GUARD, new Matrix4f(base).scale(g, 1, g), 0.02F, light, null, 0, 0, false));
						}
						// Buki-morphose : le haut du corps devient une masse blanche enroulée de rubans, qui s'allonge en lame
						Matrix4f rib = new Matrix4f(base).rotateX(v.chop()).scale(0.5F + 0.5F * v.blade(), 0.3F + 0.7F * v.blade(), 0.5F + 0.5F * v.blade());
						ribbons.add(new RibbonDraw(rib, 0.1F, (float) BukiAbilities.BLADE_LEN, 0.85F, 0.3F, v.ribbon(), time, 5,
								(float) BukiAbilities.BLADE_LEN * 0.45F, 2.2F * v.blade()));
					}
				}
				case BukiAbilities.ACT_MISSILE -> {
					if (!fp) {
						float k = 0.3F + 0.7F * v.form();
						Matrix4f m = new Matrix4f().translate((float) (pos.x - cam.x), (float) (pos.y + 0.9 - cam.y), (float) (pos.z - cam.z))
								.rotateY(-yaw).rotateX(Mth.HALF_PI * v.form() + pitch * v.form()).rotateY(v.t() * 0.25F).scale(k);
						draws.add(new MeshDraw(BukiModels.MISSILE, m, 0.035F, light(level, pos.add(0, 0.9, 0)), null, v.white(), v.haki(), v.king()));
						// le corps entier se change en missile dans un tourbillon de rubans blancs
						ribbons.add(new RibbonDraw(m, -1.8F, 1.7F, 0.8F, 0.26F, v.ribbon(), time, 5, 0.0F, 2.4F * k));
					}
				}
				case BukiAbilities.ACT_REVOLVER, BukiAbilities.ACT_GATLING, BukiAbilities.ACT_GATLING_STOP -> {
					if (fp && (v.form() > 0.01F || v.ribbon() > 0.01F)) {
						Matrix4f m = fpWeapon(yaw, pitch, v);
						boolean gat = v.action() != BukiAbilities.ACT_REVOLVER;
						if (v.form() <= 0.01F) {
							// tout début de la Buki-morphose : seulement les rubans
						} else if (gat) {
							draws.add(new MeshDraw(BukiModels.GATLING_BODY, m, 0.012F, light, null, v.white(), v.haki(), v.king()));
							draws.add(new MeshDraw(BukiModels.GATLING_BARRELS, new Matrix4f(m).rotateY(v.spin()), 0.012F, light, null, v.white(), v.haki(), v.king()));
						} else {
							draws.add(new MeshDraw(BukiModels.REVOLVER, m, 0.012F, light, null, v.white(), v.haki(), v.king()));
						}
						ribbons.add(new RibbonDraw(m, 0.25F, gat ? 1.45F : 1.25F, 0.26F, 0.09F, v.ribbon(), time, 3, 0.8F, 0.0F));
						Vector3f mz = m.transformPosition(new Vector3f(0, gat ? 1.44F : 1.25F, 0));
						fpMuzzle = new Vec3(mz.x + cam.x, mz.y + cam.y, mz.z + cam.z);
						fpMuzzleTime = now;
						if (now - s.lastShot < (gat ? 1.2 : 2.0)) {
							float f = (float) (1.0 - (now - s.lastShot) / (gat ? 1.2 : 2.0));
							Vector3f dir = m.transformDirection(new Vector3f(0, 1, 0)).normalize();
							flashes.add(new float[] {mz.x + dir.x * 0.12F, mz.y + dir.y * 0.12F, mz.z + dir.z * 0.12F, (gat ? 0.35F : 0.6F) * f,
									RNG.nextFloat() * 6.0F});
						}
					}
				}
				default -> {}
			}
		}
		if (!draws.isEmpty()) {
			col.submitCustomGeometry(ctx.poseStack(), RenderTypes.entityCutoutCull(BukiMesh.WHITE), (pose, vc) -> {
				for (MeshDraw d : draws) {
					d.mesh.emit(vc, d.m, d.outline, 0xFFFFFF, d.light, d.clip, d.white, d.haki, d.king);
				}
			});
		}
		if (ribbons.stream().anyMatch(r -> r.k() > 0.01F)) {
			col.submitCustomGeometry(ctx.poseStack(), RenderTypes.eyes(BukiMesh.WHITE), (pose, vc) -> {
				for (RibbonDraw r : ribbons) {
					BukiMorph.ribbons(vc, r.m(), r.y0(), r.y1(), r.r(), r.w(), r.k(), r.time(), r.strands());
				}
			});
			col.submitCustomGeometry(ctx.poseStack(), RenderTypes.eyes(GLOW), (pose, vc) -> {
				for (RibbonDraw r : ribbons) {
					if (r.glowSize() > 0) {
						BukiMorph.glow(vc, r.m(), r.glowY(), r.glowSize(), r.k());
					}
				}
			});
		}
		// effets : maillages (douilles, éclats), lueurs (additif), fumées (translucide)
		List<Fx> fxs = new ArrayList<>();
		for (Fx fx : EFFECTS) {
			float age = (float) (now - fx.born);
			if (!fx.dead && age >= 0 && age <= fx.life + 1) {
				fxs.add(fx);
			}
		}
		// fumées et étincelles d'abord : le feu de l'explosion, les éclairs et l'onde passent par-dessus
		renderSprites(col, ctx, cam, partial);
		if (!fxs.isEmpty()) {
			col.submitCustomGeometry(ctx.poseStack(), RenderTypes.entityCutoutCull(BukiMesh.WHITE), (pose, vc) -> {
				for (Fx fx : fxs) {
					fx.mesh(vc, cam, (float) (now - fx.born), partial, level);
				}
			});
			for (Identifier t : new Identifier[] {GLOW, FLASH, RING}) {
				col.submitCustomGeometry(ctx.poseStack(), RenderTypes.eyes(t), (pose, vc) -> {
					for (Fx fx : fxs) {
						fx.glow(vc, t, cam, (float) (now - fx.born), partial);
					}
				});
			}
		}
		if (!flashes.isEmpty()) {
			List<float[]> fl = new ArrayList<>(flashes);
			flashes.clear();
			col.submitCustomGeometry(ctx.poseStack(), RenderTypes.eyes(FLASH), (pose, vc) -> {
				for (float[] f : fl) {
					Vector3f c = new Vector3f(f[0], f[1], f[2]);
					Vector3f[] ax = axes(c, f[4]);
					sprite(vc, c, ax[0].mul(f[3]), ax[1].mul(f[3]), argb(1.0F, 0xFFE8A8));
				}
			});
		}
	}

	private static final List<float[]> flashes = new ArrayList<>();

	record MeshDraw(BukiMesh mesh, Matrix4f m, float outline, int light, BukiMesh.Clip clip, float white, float haki, boolean king) {}

	/** Rubans de la Buki-morphose autour d'une partie (repère m, axe +Y), et lueur blanche (taille glowSize, 0 : aucune). */
	record RibbonDraw(Matrix4f m, float y0, float y1, float r, float w, float k, float time, int strands, float glowY, float glowSize) {}

	/** Arme de jambe vue à la 1re personne : en bas à droite de l'écran, pointée vers le viseur (elle monte en se formant). */
	static Matrix4f fpWeapon(float yaw, float pitch, View v) {
		float f = v.form();
		float kick = v.action() == BukiAbilities.ACT_REVOLVER ? recoil(v.t()) : 0.0F;
		float shake = v.action() == BukiAbilities.ACT_GATLING && v.t() > BukiAbilities.GATLING_FIRE ? Mth.sin(v.t() * 3.1F) * 0.006F : 0.0F;
		if (v.action() == BukiAbilities.ACT_REVOLVER) {
			// le bras droit a disparu (FirstPersonBukiMixin) : le revolver prend sa place, il sort du coin en bas à droite de
			// l'écran comme le bras, pointé vers le viseur
			return new Matrix4f().rotateY(-yaw).rotateX(pitch)
					.translate(-0.33F, -0.34F - (1.0F - f) * 0.35F, -0.12F + kick * -0.06F)
					.rotateY(0.12F).rotateX(Mth.HALF_PI - 0.06F - kick * 0.35F).rotateZ(0.05F).scale(0.78F);
		}
		return new Matrix4f().rotateY(-yaw).rotateX(pitch)
				.translate(-0.34F, -0.36F - (1.0F - f) * 0.45F + shake, 0.12F)
				.rotateY(0.1F).rotateX(Mth.HALF_PI).rotateZ(0.04F).scale(0.62F);
	}

	/** 1re personne : pendant Revolver Arm, le bras droit (et l'objet tenu) n'est pas dessiné : il est devenu le revolver. */
	public static boolean hidesFirstPersonArm(Entity p, float partial) {
		View v = view(p, partial);
		return v != null && v.action() == BukiAbilities.ACT_REVOLVER && v.t() < BukiAbilities.REVOLVER_TICKS - 1;
	}

	/** Recul du revolver après le tir. */
	static float recoil(float t) {
		float d = t - BukiAbilities.REVOLVER_FIRE;
		return d < 0 ? 0 : (float) Math.exp(-d * 0.55F) * Math.min(1, d * 3.0F);
	}

	static int light(ClientLevel level, Vec3 at) {
		BlockPos p = BlockPos.containing(at);
		int block = level.getBrightness(LightLayer.BLOCK, p), sky = level.getBrightness(LightLayer.SKY, p);
		return block << 4 | sky << 20;
	}

	// ================================================================== lueurs et fumées

	static final class Spr {
		final Identifier tex;
		final boolean add;
		double x, y, z, px, py, pz, vx, vy, vz;
		final float s0, s1, alpha, grav, roll;
		final int c0, c1, life;
		int age;

		Spr(Identifier tex, boolean add, Vec3 p, Vec3 v, float s0, float s1, int c0, int c1, int life, float alpha, float grav) {
			this.tex = tex;
			this.add = add;
			this.x = this.px = p.x;
			this.y = this.py = p.y;
			this.z = this.pz = p.z;
			this.vx = v.x;
			this.vy = v.y;
			this.vz = v.z;
			this.s0 = s0;
			this.s1 = s1;
			this.c0 = c0;
			this.c1 = c1;
			this.life = Math.max(1, life);
			this.alpha = alpha;
			this.grav = grav;
			this.roll = RNG.nextFloat() * Mth.TWO_PI;
		}
	}

	static void spr(Identifier tex, boolean add, Vec3 p, Vec3 v, float s0, float s1, int c0, int c1, int life, float alpha, float grav) {
		if (SPRITES.size() < 2500) {
			SPRITES.add(new Spr(tex, add, p, v, s0, s1, c0, c1, life, alpha, grav));
		}
	}

	private static void renderSprites(SubmitNodeCollector col, LevelRenderContext ctx, Vec3 cam, float partial) {
		if (SPRITES.isEmpty()) {
			return;
		}
		List<Spr> snap = new ArrayList<>(SPRITES);
		for (Identifier t : new Identifier[] {SMOKE, GLOW, FLASH}) {
			for (boolean add : new boolean[] {true, false}) {
				boolean any = false;
				for (Spr s : snap) {
					if (s.tex == t && s.add == add) {
						any = true;
						break;
					}
				}
				if (!any) {
					continue;
				}
				RenderType rt = add ? RenderTypes.eyes(t) : RenderTypes.entityTranslucentEmissive(t);
				col.submitCustomGeometry(ctx.poseStack(), rt, (pose, vc) -> {
					for (Spr s : snap) {
						if (s.tex != t || s.add != add) {
							continue;
						}
						float k = Mth.clamp((s.age + partial) / s.life, 0, 1);
						float a = Math.min(1, k / 0.12F) * Math.min(1, (1 - k) / 0.45F) * s.alpha;
						if (a <= 0.01F) {
							continue;
						}
						float size = Mth.lerp(k, s.s0, s.s1);
						Vector3f c = new Vector3f((float) (Mth.lerp(partial, s.px, s.x) - cam.x), (float) (Mth.lerp(partial, s.py, s.y) - cam.y),
								(float) (Mth.lerp(partial, s.pz, s.z) - cam.z));
						Vector3f[] ax = axes(c, s.roll + k * 0.6F);
						int color = argb(a, BukiMesh.mix(s.c0, s.c1, k));
						sprite(vc, c, ax[0].mul(size), ax[1].mul(size), color);
					}
				});
			}
		}
	}

	static int argb(float a, int rgb) {
		return Mth.clamp((int) (a * 255.0F), 0, 255) << 24 | (rgb & 0xFFFFFF);
	}

	/** Axes d'un quadrilatère tourné vers la caméra (c relatif à la caméra). */
	static Vector3f[] axes(Vector3f c, float roll) {
		Vector3f f = new Vector3f(c).negate();
		if (f.lengthSquared() < 1.0E-6F) {
			f.set(0, 0, 1);
		}
		f.normalize();
		Vector3f right = new Vector3f(0, 1, 0).cross(f);
		if (right.lengthSquared() < 1.0E-6F) {
			right.set(1, 0, 0);
		}
		right.normalize();
		Vector3f up = new Vector3f(f).cross(right).normalize();
		float cs = Mth.cos(roll), sn = Mth.sin(roll);
		Vector3f r2 = new Vector3f(right).mul(cs).add(new Vector3f(up).mul(sn));
		Vector3f u2 = new Vector3f(up).mul(cs).sub(new Vector3f(right).mul(sn));
		return new Vector3f[] {r2, u2};
	}

	/** Quadrilatère double face (positions relatives à la caméra, déjà dans le repère du monde). */
	static void sprite(VertexConsumer vc, Vector3f c, Vector3f right, Vector3f up, int color) {
		Vector3f a = new Vector3f(c).sub(right).sub(up), b = new Vector3f(c).add(right).sub(up), d = new Vector3f(c).sub(right).add(up),
				e = new Vector3f(c).add(right).add(up);
		quad(vc, a, b, e, d, color, color, color, color, 0, 1, 1, 1, 1, 0, 0, 0);
	}

	/** Quadrilatère double face, couleurs et coordonnées de texture par sommet. */
	static void quad(VertexConsumer vc, Vector3f a, Vector3f b, Vector3f c, Vector3f d, int ca, int cb, int cc, int cd, float ua, float va,
			float ub, float vb, float uc, float vcc, float ud, float vd) {
		v(vc, a, ca, ua, va);
		v(vc, b, cb, ub, vb);
		v(vc, c, cc, uc, vcc);
		v(vc, d, cd, ud, vd);
		v(vc, d, cd, ud, vd);
		v(vc, c, cc, uc, vcc);
		v(vc, b, cb, ub, vb);
		v(vc, a, ca, ua, va);
	}

	static void v(VertexConsumer vc, Vector3f p, int color, float u, float w) {
		vc.addVertex(p.x, p.y, p.z).setColor(color).setUv(u, w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(0, 1, 0);
	}

	static Vector3f rel(Vec3 w, Vec3 cam) {
		return new Vector3f((float) (w.x - cam.x), (float) (w.y - cam.y), (float) (w.z - cam.z));
	}

	// ================================================================== effets

	abstract static class Fx {
		final double born;
		final float life;
		boolean dead;

		Fx(double born, float life) {
			this.born = born;
			this.life = life;
		}

		void tick(ClientLevel level, double now) {}

		/** Maillages éclairés (douilles, éclats). */
		void mesh(VertexConsumer vc, Vec3 cam, float age, float partial, ClientLevel level) {}

		/** Lueurs additives : appelé une fois par texture (GLOW, FLASH, RING). */
		void glow(VertexConsumer vc, Identifier tex, Vec3 cam, float age, float partial) {}
	}

	/** Balle traçante : un trait lumineux qui file de la bouche du canon au point d'impact. */
	static final class Tracer extends Fx {
		final Vec3 from, to;
		final boolean gat, own;
		/** 0 balle normale, 1 recouverte de Haki de l'Armement (noire, halo violet), 2 Haki des Rois (noire, halo rouge). */
		final int haki;

		Tracer(Vec3 from, Vec3 to, double born, float life, boolean gat, boolean own, int haki) {
			super(born, life);
			this.from = from;
			this.to = to;
			this.gat = gat;
			this.own = own;
			this.haki = haki;
		}

		@Override
		void glow(VertexConsumer vc, Identifier tex, Vec3 cam, float age, float partial) {
			if (tex != GLOW) {
				return;
			}
			Vec3 start = from;
			if (own && fpMuzzle != null && now(partial) - fpMuzzleTime < 2.0) {
				start = fpMuzzle;   // 1re personne : la balle part de l'arme dessinée à l'écran
			}
			Vec3 d = to.subtract(start);
			double len = d.length();
			if (len < 1.0E-3) {
				return;
			}
			float k = Mth.clamp(age / life, 0, 1);
			double head = len * Math.min(1.0, k * 1.15);
			double tail = Math.max(0, head - (gat ? 2.2 : 4.5));
			Vec3 dir = d.scale(1.0 / len);
			Vector3f a = rel(start.add(dir.scale(tail)), cam), b = rel(start.add(dir.scale(head)), cam);
			Vector3f mid = new Vector3f(a).add(b).mul(0.5F);
			Vector3f along = new Vector3f(b).sub(a);
			Vector3f side = new Vector3f(along).cross(mid);
			if (side.lengthSquared() < 1.0E-8F) {
				return;
			}
			float w = gat ? 0.05F : 0.09F;
			side.normalize().mul(w);
			float fade = 1.0F - k * 0.5F;
			if (haki > 0) {
				// balle recouverte de Haki : halo violet (rouge pour les Rois) autour d'un trait noir
				int halo = haki == 2 ? 0xE0203A : 0x9A6CFF;
				Vector3f wide = new Vector3f(side).mul(2.2F);
				int hc = argb(fade * 0.8F, halo), ht = argb(0.0F, halo);
				quad(vc, new Vector3f(a).sub(wide), new Vector3f(b).sub(wide), new Vector3f(b).add(wide), new Vector3f(a).add(wide), ht, hc, hc,
						ht, 0.5F, 0.0F, 0.5F, 0.0F, 0.5F, 1.0F, 0.5F, 1.0F);
				int dark = argb(fade, 0x0A0610), dt = argb(0.0F, 0x0A0610);
				quad(vc, new Vector3f(a).sub(side), new Vector3f(b).sub(side), new Vector3f(b).add(side), new Vector3f(a).add(side), dt, dark, dark,
						dt, 0.5F, 0.0F, 0.5F, 0.0F, 0.5F, 1.0F, 0.5F, 1.0F);
				return;
			}
			int core = argb(fade, 0xFFF2C0), tailC = argb(0.0F, 0xFFD890);
			quad(vc, new Vector3f(a).sub(side), new Vector3f(b).sub(side), new Vector3f(b).add(side), new Vector3f(a).add(side), tailC, core, core,
					tailC, 0.5F, 0.0F, 0.5F, 0.0F, 0.5F, 1.0F, 0.5F, 1.0F);
		}
	}

	/** Éclair de bouche : étoile de feu à la sortie du canon et jet de flamme vers l'avant. */
	static final class Flash extends Fx {
		final Vec3 at, dir;
		final float size;
		final boolean own;
		final float roll = RNG.nextFloat() * 6.0F;

		Flash(Vec3 at, Vec3 dir, double born, float size, boolean own) {
			super(born, 2.5F);
			this.at = at;
			this.dir = dir;
			this.size = size;
			this.own = own;
		}

		@Override
		void glow(VertexConsumer vc, Identifier tex, Vec3 cam, float age, float partial) {
			if (own && Minecraft.getInstance().options.getCameraType().isFirstPerson()) {
				return;   // 1re personne : l'éclair est dessiné sur l'arme vue à l'écran
			}
			float k = Mth.clamp(age / life, 0, 1);
			float a = 1.0F - k;
			if (tex == FLASH) {
				Vector3f c = rel(at.add(dir.scale(0.15)), cam);
				Vector3f[] ax = axes(c, roll);
				float s = size * (0.6F + 0.6F * k);
				sprite(vc, c, ax[0].mul(s), ax[1].mul(s), argb(a, 0xFFE6A0));
			} else if (tex == GLOW) {
				for (int i = 1; i <= 3; i++) {
					Vector3f c = rel(at.add(dir.scale(0.18 * i * size * 2.2)), cam);
					Vector3f[] ax = axes(c, roll + i);
					float s = size * (0.55F - i * 0.12F);
					sprite(vc, c, ax[0].mul(s), ax[1].mul(s), argb(a * 0.8F, 0xFF9A30));
				}
			}
		}
	}

	/** Douille de la Gatling : tombe, rebondit sur le sol et reste un instant. */
	static final class Casing extends Fx {
		double x, y, z, px, py, pz, vx, vy, vz;
		float rot, prot, spin;
		final double floor;

		Casing(ClientLevel level, Vec3 p, Vec3 v, double born) {
			super(born, 40);
			x = px = p.x;
			y = py = p.y;
			z = pz = p.z;
			vx = v.x;
			vy = v.y;
			vz = v.z;
			spin = 0.6F + RNG.nextFloat() * 0.6F;
			double f = p.y - 3;
			BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
			for (int dy = 0; dy < 4; dy++) {
				m.set(Mth.floor(p.x), Mth.floor(p.y) - dy, Mth.floor(p.z));
				if (!level.getBlockState(m).getCollisionShape(level, m).isEmpty()) {
					f = m.getY() + level.getBlockState(m).getCollisionShape(level, m).max(net.minecraft.core.Direction.Axis.Y);
					break;
				}
			}
			floor = f;
		}

		@Override
		void tick(ClientLevel level, double now) {
			px = x;
			py = y;
			pz = z;
			prot = rot;
			x += vx;
			y += vy;
			z += vz;
			vy -= 0.045;
			if (y < floor + 0.02) {
				y = floor + 0.02;
				vy = Math.abs(vy) * 0.35;
				vx *= 0.5;
				vz *= 0.5;
				spin *= 0.5F;
			}
			rot += spin;
		}

		@Override
		void mesh(VertexConsumer vc, Vec3 cam, float age, float partial, ClientLevel level) {
			Matrix4f m = new Matrix4f().translate((float) (Mth.lerp(partial, px, x) - cam.x), (float) (Mth.lerp(partial, py, y) - cam.y),
					(float) (Mth.lerp(partial, pz, z) - cam.z)).rotateZ(Mth.lerp(partial, prot, rot)).rotateX(rot * 0.7F).scale(1.4F);
			BukiModels.CASING.emit(vc, m, 0.0F, 0xFFFFFF, light(level, new Vec3(x, y + 0.2, z)), null);
		}
	}

	/** Espada Girl : impact de la lame : éclair, poussière en anneau, sol fendu le long de la lame. */
	static final class Slam extends Fx {
		final Vec3 at, dir;
		final float len;
		final int haki;

		Slam(Vec3 at, Vec3 dir, double born, float len, int haki) {
			super(born, 40);
			this.haki = haki;
			this.at = at;
			this.dir = dir;
			this.len = len;
			for (int i = 0; i < 26; i++) {
				double a = i * Mth.TWO_PI / 26;
				Vec3 out = new Vec3(Math.cos(a), 0, Math.sin(a));
				spr(SMOKE, false, at.add(out.scale(0.6)).add(0, 0.2, 0), out.scale(0.32 + RNG.nextFloat() * 0.1).add(0, 0.03, 0), 0.6F, 1.8F,
						0xD8CFC0, 0x8E8476, 26 + RNG.nextInt(10), 0.7F, 0.0F);
			}
			for (int i = 0; i < 16; i++) {
				spr(GLOW, true, at.add(0, 0.3, 0), rv(0.4).add(0, 0.25, 0), 0.12F, 0.03F, 0xFFFFFF, 0x9CC4FF, 8 + RNG.nextInt(6), 1.0F, -0.03F);
			}
		}

		@Override
		void glow(VertexConsumer vc, Identifier tex, Vec3 cam, float age, float partial) {
			float k = Mth.clamp(age / 6.0F, 0, 1);
			if (tex == FLASH && k < 1) {
				Vector3f c = rel(at.add(0, 0.4, 0), cam);
				Vector3f[] ax = axes(c, 0.3F);
				float s = 1.2F + 2.4F * k;
				sprite(vc, c, ax[0].mul(s), ax[1].mul(s), argb(1 - k, 0xFFFFFF));
			}
			if (tex == RING) {
				float kr = Mth.clamp(age / 10.0F, 0, 1);
				float r = 0.8F + 4.5F * (1 - (1 - kr) * (1 - kr));
				int c = argb((1 - kr) * 0.9F, haki == 2 ? 0xE0203A : haki == 1 ? 0x9A6CFF : 0xBFD8FF);
				Vector3f p = rel(at.add(0, 0.08, 0), cam);
				quad(vc, new Vector3f(p).add(-r, 0, -r), new Vector3f(p).add(r, 0, -r), new Vector3f(p).add(r, 0, r), new Vector3f(p).add(-r, 0, r),
						c, c, c, c, 0, 0, 1, 0, 1, 1, 0, 1);
			}
		}

		@Override
		void mesh(VertexConsumer vc, Vec3 cam, float age, float partial, ClientLevel level) {
			// fente sombre au sol, le long de la lame (de la taille à la pointe), qui s'efface
			float a = 1.0F - Mth.clamp((age - 20) / 20.0F, 0, 1);
			if (a <= 0.02F) {
				return;
			}
			Vec3 side = new Vec3(-dir.z, 0, dir.x);
			Vec3 start = at.subtract(dir.scale(len - 1.0));
			int n = 10;
			for (int i = 0; i < n; i++) {
				double s0 = i / (double) n, s1 = (i + 1) / (double) n;
				double w0 = 0.07 + 0.16 * Math.sin(s0 * Math.PI), w1 = 0.07 + 0.16 * Math.sin(s1 * Math.PI);
				double j0 = Math.sin(i * 2.3) * 0.12, j1 = Math.sin((i + 1) * 2.3) * 0.12;
				Vec3 c0 = start.add(dir.scale(s0 * len)).add(side.scale(j0)), c1 = start.add(dir.scale(s1 * len)).add(side.scale(j1));
				Vector3f p0 = rel(c0.add(side.scale(-w0 * a)).add(0, 0.03, 0), cam), p1 = rel(c1.add(side.scale(-w1 * a)).add(0, 0.03, 0), cam),
						p2 = rel(c1.add(side.scale(w1 * a)).add(0, 0.03, 0), cam), p3 = rel(c0.add(side.scale(w0 * a)).add(0, 0.03, 0), cam);
				int dark = 0xFF000000 | 0x141012;
				for (Vector3f[] q : new Vector3f[][] {{p0, p1, p2, p3}, {p3, p2, p1, p0}}) {
					for (Vector3f v : new Vector3f[] {q[0], q[1], q[2], q[3]}) {
						vc.addVertex(v.x, v.y, v.z).setColor(dark).setUv(0.5F, 0.5F).setOverlay(OverlayTexture.NO_OVERLAY)
								.setLight(light(level, c0)).setNormal(0, 1, 0);
					}
				}
			}
		}
	}

	/** Espada Girl : onde tranchante en croissant qui file au ras du sol, avec deux images rémanentes. */
	static final class Wave extends Fx {
		final Vec3 from, dir;
		final float dist;
		final int travel;
		final int haki;

		Wave(Vec3 from, Vec3 dir, double born, float dist, int travel, int haki) {
			super(born, travel + 6);
			this.haki = haki;
			this.from = from;
			this.dir = dir.lengthSqr() < 1.0E-6 ? new Vec3(0, 0, 1) : dir.normalize();
			this.dist = dist;
			this.travel = travel;
		}

		@Override
		void tick(ClientLevel level, double now) {
			float age = (float) (now - born);
			if (age <= travel) {
				Vec3 f = from.add(dir.scale(dist * age / travel));
				for (int i = 0; i < 4; i++) {
					spr(SMOKE, false, f.add(new Vec3(-dir.z, 0, dir.x).scale((RNG.nextDouble() * 2 - 1) * 1.8)).add(0, 0.15, 0),
							rv(0.04).add(0, 0.05, 0), 0.4F, 1.1F, 0xD8CFC0, 0x8E8476, 18, 0.55F, 0);
				}
			}
		}

		@Override
		void glow(VertexConsumer vc, Identifier tex, Vec3 cam, float age, float partial) {
			if (tex != GLOW) {
				return;
			}
			for (int ghost = 0; ghost < 3; ghost++) {
				float ag = age - ghost * 1.1F;
				if (ag < 0) {
					continue;
				}
				float k = Math.min(1.0F, ag / travel);
				float fade = (1.0F - Mth.clamp((ag - travel) / 6.0F, 0, 1)) * (ghost == 0 ? 1.0F : 0.45F / ghost);
				if (fade <= 0.02F) {
					continue;
				}
				Vec3 front = from.add(dir.scale(dist * k));
				Vec3 side = new Vec3(-dir.z, 0, dir.x);
				int n = 14;
				for (int i = 0; i < n; i++) {
					float u0 = -1 + 2.0F * i / n, u1 = -1 + 2.0F * (i + 1) / n;
					Vector3f[] o = new Vector3f[2], in = new Vector3f[2];
					float[] us = {u0, u1};
					for (int j = 0; j < 2; j++) {
						float u = us[j];
						double h = 2.1 * (1 - u * u), back = 0.9 * u * u;
						double th = 0.42 * (1 - u * u) + 0.04;
						Vec3 p = front.add(side.scale(u * 2.0)).add(0, h + 0.05, 0).subtract(dir.scale(back));
						o[j] = rel(p, cam);
						in[j] = rel(p.subtract(dir.scale(th)).add(0, -th * 0.6, 0), cam);
					}
					// Haki : onde noire (et images rémanentes violettes, ou rouges pour les Rois)
					int col = haki == 0 ? 0xD8ECFF : ghost == 0 ? 0x120A1E : haki == 2 ? 0xE0203A : 0x9A6CFF;
					int c = argb(fade, col), ce = argb(0.0F, col);
					quad(vc, in[0], in[1], o[1], o[0], ce, ce, c, c, 0.5F, 1.0F, 0.5F, 1.0F, 0.5F, 0.5F, 0.5F, 0.5F);
				}
			}
		}
	}

	/** Missile Girl : explosion : éclair, boule de feu, fumée noire, onde de choc au sol. */
	static final class Boom extends Fx {
		final Vec3 at;
		final float r;
		final int haki;

		Boom(Vec3 at, double born, float r, int haki) {
			super(born, 50);
			this.haki = haki;
			this.at = at;
			this.r = r;
			// boule de feu : grosses flammes orange au cœur jaune, qui gonflent puis rougissent
			for (int i = 0; i < 44; i++) {
				Vec3 d = rv(1.0).normalize();
				spr(GLOW, true, at.add(d.scale(0.4)), d.scale(0.18 + RNG.nextFloat() * 0.3), 1.6F + RNG.nextFloat() * 0.8F, 0.8F, 0xFFF0B0,
						RNG.nextBoolean() ? 0xFF5A10 : 0xD83010, 12 + RNG.nextInt(12), 1.0F, 0.008F);
			}
			// fumée grise qui monte autour, plus discrète que le feu
			for (int i = 0; i < 18; i++) {
				Vec3 d = rv(1.0).normalize();
				spr(SMOKE, false, at.add(d.scale(r * 0.4)), d.scale(0.08 + RNG.nextFloat() * 0.08).add(0, 0.06, 0), 1.0F, 2.8F, 0x8A807A,
						0x46403C, 26 + RNG.nextInt(16), 0.6F, 0.003F);
			}
			for (int i = 0; i < 30; i++) {
				spr(GLOW, true, at, rv(0.9).add(0, 0.3, 0), 0.12F, 0.04F, 0xFFF2B0, 0xFF6A20, 14 + RNG.nextInt(10), 1.0F, -0.04F);
			}
		}

		@Override
		void glow(VertexConsumer vc, Identifier tex, Vec3 cam, float age, float partial) {
			if (tex == FLASH) {
				float k = Mth.clamp(age / 7.0F, 0, 1);
				if (k < 1) {
					Vector3f c = rel(at, cam);
					Vector3f[] ax = axes(c, 0.2F);
					float s = r * (0.6F + 1.0F * k);
					sprite(vc, c, ax[0].mul(s), ax[1].mul(s), argb(1 - k, 0xFFF6D8));
				}
			} else if (tex == GLOW) {
				float k = Mth.clamp(age / 18.0F, 0, 1);
				if (k < 1) {
					Vector3f c = rel(at, cam);
					Vector3f[] ax = axes(c, 0);
					float s = r * (0.75F + 0.5F * k);
					sprite(vc, c, new Vector3f(ax[0]).mul(s), new Vector3f(ax[1]).mul(s), argb((float) Math.pow(1 - k, 0.7) * 0.95F,
							BukiMesh.mix(0xFF9A30, 0xD83A10, k)));
					float s2 = r * 0.45F * (1 - k * 0.5F);
					sprite(vc, c, ax[0].mul(s2), ax[1].mul(s2), argb((1 - k) * (1 - k), 0xFFF4C0));
				}
			} else if (tex == RING) {
				float k = Mth.clamp(age / 12.0F, 0, 1);
				if (k < 1) {
					float rr = r * 0.4F + r * 1.8F * (1 - (1 - k) * (1 - k));
					int c = argb(1 - k, haki == 2 ? 0xE0203A : haki == 1 ? 0x9A6CFF : 0xFFD8A0);
					Vector3f p = rel(at.subtract(0, 0.85, 0), cam);
					quad(vc, new Vector3f(p).add(-rr, 0, -rr), new Vector3f(p).add(rr, 0, -rr), new Vector3f(p).add(rr, 0, rr),
							new Vector3f(p).add(-rr, 0, rr), c, c, c, c, 0, 0, 1, 0, 1, 1, 0, 1);
				}
			}
		}
	}

	/** Missile Girl : le corps éclaté en morceaux d'acier et de tissu, qui s'écartent puis reviennent se rassembler. */
	static final class Reform extends Fx {
		final int owner;
		final Vec3[] out;
		final Vec3[] spin;
		final int[] kind;
		final Vec3 origin;

		Reform(int owner, Vec3 origin, double born) {
			super(born, BukiAbilities.REFORM_TICKS);
			this.owner = owner;
			this.origin = origin;
			int n = 22;
			out = new Vec3[n];
			spin = new Vec3[n];
			kind = new int[n];
			for (int i = 0; i < n; i++) {
				Vec3 d = rv(1.0);
				d = new Vec3(d.x, d.y * 0.6 + 0.2, d.z).normalize();
				out[i] = d.scale(2.2 + RNG.nextDouble() * 2.8);
				spin[i] = rv(1.0);
				kind[i] = i % BukiModels.SHARDS.length;
			}
		}

		@Override
		void tick(ClientLevel level, double now) {
			float age = (float) (now - born);
			if (age >= life - 2 && age < life - 1) {
				Entity e = level.getEntity(owner);
				Vec3 c = e == null ? origin : e.position().add(0, 0.9, 0);
				spr(FLASH, true, c, Vec3.ZERO, 0.4F, 2.2F, 0xFFFFFF, 0xB8D4FF, 6, 1.0F, 0);
				for (int i = 0; i < 12; i++) {
					spr(GLOW, true, c.add(rv(0.4)), rv(0.15), 0.12F, 0.02F, 0xFFFFFF, 0x9CC4FF, 8, 1.0F, 0);
				}
			}
		}

		@Override
		void mesh(VertexConsumer vc, Vec3 cam, float age, float partial, ClientLevel level) {
			Entity e = level.getEntity(owner);
			Vec3 c = e == null ? origin : e.getPosition(partial).add(0, 0.9, 0);
			float spread = 8.0F;
			for (int i = 0; i < out.length; i++) {
				Vec3 p;
				float scale;
				if (age < spread) {
					float k = age / spread;
					p = c.add(out[i].scale(1 - (1 - k) * (1 - k)));   // projetés puis freinés
					scale = 1.0F;
				} else {
					float k = Mth.clamp((age - spread) / (life - spread - 1), 0, 1);
					float e2 = k * k * k;
					Vec3 curl = new Vec3(-out[i].z, 0.4, out[i].x).scale(0.35 * Math.sin(k * Math.PI));
					p = c.add(out[i].scale(1 - e2)).add(curl);
					scale = 1.0F - 0.6F * e2;
				}
				float rot = age * 0.35F;
				Matrix4f m = new Matrix4f().translate((float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z))
						.rotateXYZ((float) spin[i].x * rot, (float) spin[i].y * rot, (float) spin[i].z * rot).scale(scale * 1.3F);
				// les morceaux blanchissent en se rassemblant (Buki-morphose à l'envers : l'arme redevient le corps)
				BukiModels.SHARDS[kind[i]].emit(vc, m, 0.02F, 0xFFFFFF, light(level, p), null, sm((age - (life - 12)) / 7.0F),
						e == null ? 0 : hakiCoat(e, partial), e != null && HakiData.has(e, HakiData.F_INFUSE));
			}
		}

		@Override
		void glow(VertexConsumer vc, Identifier tex, Vec3 cam, float age, float partial) {
			if (tex != GLOW || age < 8) {
				return;
			}
			// fins traits lumineux : les morceaux sont aspirés vers le corps
			Entity e = Minecraft.getInstance().level == null ? null : Minecraft.getInstance().level.getEntity(owner);
			Vec3 c = e == null ? origin : e.getPosition(partial).add(0, 0.9, 0);
			Vector3f cc = rel(c, cam);
			Vector3f[] ax = axes(cc, age * 0.2F);
			float k = Mth.clamp((age - 8) / (life - 9), 0, 1);
			float s = 0.5F + 0.9F * k;
			sprite(vc, cc, ax[0].mul(s), ax[1].mul(s), argb(0.5F * k, 0x9CC4FF));
		}
	}
}
