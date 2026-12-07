package minepiece.noah.client.gomu;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import minepiece.noah.ability.gomu.GomuAbilities;
import minepiece.noah.ability.gomu.GomuConfig;
import minepiece.noah.ability.gomu.GomuFxPayload;
import minepiece.noah.ability.gomu.GomuTiming;
import minepiece.noah.client.gomu.anim.GomuMoves;
import minepiece.noah.client.gomu.anim.Skeleton;
import minepiece.noah.client.gomu.arm.ElasticArm;
import minepiece.noah.client.gomu.arm.ElasticArmMesh;
import minepiece.noah.client.gomu.arm.ElasticArmState;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Mode debug du Gomu Gomu no Mi (commande client /gomudebug, ou "debug": true dans config/minepiece-gomu.json) :
 *  - dans le monde : ligne centrale de chaque bras élastique, points d'attache (épaule verte, coude cyan, poignet bleu, main
 *    rouge), sphère de collision du poing (rayon du test serveur), trajectoire des poings (derniers instants), point et
 *    instant de l'impact réel, boîtes de collision des créatures proches (rouge : celle qui a été frappée), squelette du
 *    corps animé (bassin, torse, épaules, genoux, pieds) ;
 *  - à l'écran : technique, Gear, temps, phase en cours, chronologie, instant de l'impact, nombre de bras dessinés.
 */
public final class GomuDebug {
	private static boolean on;
	private static boolean inited;
	/** Trajectoire des mains (par joueur et bras) : positions et instants. */
	private static final Map<Long, Deque<double[]>> TRAILS = new HashMap<>();
	private static final Map<Integer, List<ElasticArm>> ARMS = new HashMap<>();
	private static final Map<Integer, Double> SEEN = new HashMap<>();

	private GomuDebug() {}

	public static void init() {
		on = GomuConfig.get().debug;
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) -> dispatcher.register(ClientCommands.literal("gomudebug").executes(c -> {
			on = !on;
			c.getSource().sendFeedback(Component.literal("Gomu Gomu no Mi : mode debug " + (on ? "activé" : "désactivé")));
			return 1;
		})));
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, MinePiece.id("gomu_debug"), GomuDebug::hud);
		inited = true;
	}

	public static boolean enabled() {
		return on;
	}

	public static void set(boolean value) {
		on = value;
	}

	/** Bras dessinés à cette image (appelé par le rendu des bras). */
	public static void record(Player p, ElasticArmState s, List<ElasticArm> arms, double now) {
		ARMS.put(p.getId(), new ArrayList<>(arms));
		SEEN.put(p.getId(), now);
		for (ElasticArm a : arms) {
			if (a.alpha < 0.999F) {
				continue;
			}
			long key = (long) p.getId() << 1 | (a.right ? 1 : 0);
			Deque<double[]> d = TRAILS.computeIfAbsent(key, k -> new ArrayDeque<>());
			double[] last = d.peekLast();
			if (last == null || now - last[3] > 0.2) {
				d.addLast(new double[] {a.hand.x, a.hand.y, a.hand.z, now});
			}
			while (d.size() > 60 || (!d.isEmpty() && now - d.peekFirst()[3] > 30)) {
				d.removeFirst();
			}
		}
	}

	// ================================================================== monde

	public static void render(LevelRenderContext ctx, Map<Integer, ElasticArmState> states, double now) {
		Minecraft mc = Minecraft.getInstance();
		if (!on || mc.level == null) {
			return;
		}
		Vec3 cam = ctx.levelState().cameraRenderState.pos;
		float partial = ctx.levelState().worldPartialTicks;
		SEEN.entrySet().removeIf(e -> now - e.getValue() > 40);
		ARMS.keySet().retainAll(SEEN.keySet());
		ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), RenderTypes.entityTranslucentEmissive(GomuFx.WHITE), (pose, vc) -> {
			for (Map.Entry<Integer, List<ElasticArm>> en : ARMS.entrySet()) {
				ElasticArmState s = states.get(en.getKey());
				boolean fresh = now - SEEN.getOrDefault(en.getKey(), -1e9) < 1.5;
				if (fresh) {
					for (ElasticArm a : en.getValue()) {
						arm(pose, vc, cam, a, s);
					}
				}
			}
			for (Map.Entry<Long, Deque<double[]>> en : TRAILS.entrySet()) {
				double[] prev = null;
				for (double[] q : en.getValue()) {
					if (prev != null) {
						float age = (float) Mth.clamp((now - q[3]) / 30.0, 0, 1);
						line(pose, vc, cam, new Vec3(prev[0], prev[1], prev[2]), new Vec3(q[0], q[1], q[2]), 0.012F, argb(0.9F * (1 - age), 0xFF7030));
					}
					prev = q;
				}
			}
			for (Map.Entry<Integer, ElasticArmState> en : states.entrySet()) {
				ElasticArmState s = en.getValue();
				if (!(mc.level.getEntity(en.getKey()) instanceof Player p)) {
					continue;
				}
				// impact réel : croix magenta et sphère du test de collision
				if (s.impact != null) {
					cross(pose, vc, cam, s.impact, 0.25F, 0xFF40FF);
					circle(pose, vc, cam, s.impact, radius(s), 0xFF40FF);
				}
				if (s.action == GomuAbilities.ACT_ROCKET) {
					cross(pose, vc, cam, s.target, 0.3F, 0x40FFFF);
				}
				// créatures proches : boîtes de collision
				for (LivingEntity e : mc.level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(18), e -> e != p && e.isAlive())) {
					AABB bb = e.getBoundingBox().move(e.getPosition(partial).subtract(e.position()));
					boolean struck = s.impact != null && bb.inflate(0.6).contains(s.impact);
					box(pose, vc, cam, bb, struck ? 0xFF3030 : 0xFFFFFF);
				}
				skeleton(pose, vc, cam, p, partial);
			}
		});
	}

	private static double radius(ElasticArmState s) {
		return s.action == GomuAbilities.ACT_BAZOOKA ? GomuAbilities.BAZOOKA_SWEEP_RADIUS : GomuAbilities.PISTOL_RADIUS;
	}

	private static void arm(PoseStack.Pose pose, VertexConsumer vc, Vec3 cam, ElasticArm a, ElasticArmState s) {
		float alpha = a.alpha >= 0.999F ? 1.0F : 0.35F;
		Vec3[] c = ElasticArmMesh.centerline(a);
		for (int i = 0; i + 1 < c.length; i++) {
			line(pose, vc, cam, c[i], c[i + 1], 0.01F, argb(alpha, 0xFFE040));
		}
		if (a.alpha < 0.999F) {
			return;
		}
		dot(pose, vc, cam, a.shoulder, 0.035F, 0x40FF60);
		dot(pose, vc, cam, a.elbow, 0.03F, 0x40E0FF);
		dot(pose, vc, cam, a.wrist, 0.028F, 0x4060FF);
		dot(pose, vc, cam, a.hand, 0.03F, 0xFF4040);
		if (s != null) {
			circle(pose, vc, cam, a.hand, radius(s), 0xFF9020);
		}
	}

	/** Squelette du corps animé : bassin, torse, épaules, membres articulés. */
	private static void skeleton(PoseStack.Pose pose, VertexConsumer vc, Vec3 cam, Player p, float partial) {
		GomuFx.Posed ps = GomuFx.posed(p, partial);
		if (ps == null || ps.skel() == null) {
			return;
		}
		Skeleton k = ps.skel();
		java.util.function.Function<Vector3f, Vec3> w = v -> Skeleton.world(ps.model(), ps.pos(), v);
		int col = 0xA0FFA0;
		line(pose, vc, cam, w.apply(k.hip), w.apply(k.neck), 0.012F, argb(0.9F, col));
		line(pose, vc, cam, w.apply(k.rightArm.pivot), w.apply(k.leftArm.pivot), 0.01F, argb(0.9F, col));
		line(pose, vc, cam, w.apply(k.rightLeg.pivot), w.apply(k.leftLeg.pivot), 0.01F, argb(0.9F, col));
		for (Skeleton.Limb l : new Skeleton.Limb[] {k.rightArm, k.leftArm, k.rightLeg, k.leftLeg}) {
			if (!l.visible) {
				continue;
			}
			line(pose, vc, cam, w.apply(l.pivot), w.apply(l.joint), 0.01F, argb(0.9F, col));
			line(pose, vc, cam, w.apply(l.joint), w.apply(l.end), 0.01F, argb(0.9F, col));
			dot(pose, vc, cam, w.apply(l.joint), 0.025F, 0x40E0FF);
		}
	}

	// ================================================================== écran

	private static void hud(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (!on || mc.player == null) {
			return;
		}
		Font font = mc.font;
		List<String> lines = new ArrayList<>();
		lines.add("§eGomu debug§r  (/gomudebug pour couper)");
		int gear = GomuFx.gear(mc.player);
		lines.add("Gear : " + (gear == GomuAbilities.SECOND ? "Second" : gear == GomuAbilities.BASE ? "base" : String.valueOf(gear))
				+ (GomuFx.secondTime(mc.player, 0) >= 0 ? String.format(Locale.ROOT, "  (passage t=%.1f)", GomuFx.secondTime(mc.player, 0)) : ""));
		ElasticArmState s = GomuFx.state(mc.player);
		float partial = delta.getGameTimeDeltaPartialTick(false);
		if (s != null) {
			float t = (float) (GomuFx.now(partial) - s.start);
			GomuFx.Posed ps = GomuFx.posed(mc.player, partial);
			GomuMoves.Frame f = ps == null ? null : ps.frame();
			lines.add(String.format(Locale.ROOT, "Technique : %s  t = %.2f / %d ticks", name(s), t, s.duration));
			lines.add("Phase : " + (f == null ? "?" : f.phase));
			if (s.action == GomuAbilities.ACT_GATLING) {
				GomuMoves.Gat gt = GomuMoves.gat(s);
				lines.add(String.format(Locale.ROOT, "Préparation %d · rafale %d · final %d · récup. %d · %d coups visuels (%.2f t / poing) · dégâts toutes les %d t",
						gt.prep(), gt.barrage(), gt.fin(), gt.recover(), gt.punches(), gt.period(), s.phase(4)));
				lines.add(String.format(Locale.ROOT, "Coup final à t = %.1f%s", gt.finalAt(), s.finalAt >= 0 ? " (serveur)" : " (prévu)"));
			} else if (s.action == GomuAbilities.ACT_ROCKET) {
				lines.add(String.format(Locale.ROOT, "Accroche %d · tension %d · vol max %d", s.phase(0), s.phase(1), s.phase(2)));
			} else {
				GomuTiming tm = s.tm();
				lines.add(String.format(Locale.ROOT, "Posture %d · armement %d · tension %d · extension %d · impact %d · rétraction %d · récup. %d",
						tm.pose(), tm.cock(), tm.tension(), tm.extend(), tm.impact(), tm.retract(), tm.recover()));
			}
			if (s.impactT >= 0) {
				String what = s.impactKind == GomuFxPayload.IMPACT_ENTITY ? "créature" : s.impactKind == GomuFxPayload.IMPACT_BLOCK ? "bloc" : "air";
				lines.add(String.format(Locale.ROOT, "§dImpact§r à t = %.0f (%s)%s", s.impactT, what,
						s.impact != null ? String.format(Locale.ROOT, ", %.1f blocs", s.impact.distanceTo(mc.player.getEyePosition())) : ""));
			}
			List<ElasticArm> arms = ARMS.get(mc.player.getId());
			if (arms != null) {
				int main = 0;
				for (ElasticArm a : arms) {
					main += a.alpha >= 0.999F ? 1 : 0;
				}
				lines.add("Bras dessinés : " + main + " + " + (arms.size() - main) + " rémanences");
			}
			if (s.endAt >= 0) {
				lines.add(String.format(Locale.ROOT, "Fin annoncée à t = %.1f", s.endT()));
			}
		}
		int y = 4;
		for (String ln : lines) {
			g.fill(2, y - 1, 6 + font.width(ln), y + 9, 0x90000000);
			g.text(font, ln, 4, y, 0xFFFFFFFF, true);
			y += 11;
		}
	}

	private static String name(ElasticArmState s) {
		boolean jet = s.jet();
		return switch (s.action) {
			case GomuAbilities.ACT_PISTOL -> jet ? "Jet Pistol" : "Pistol";
			case GomuAbilities.ACT_GATLING -> jet ? "Jet Gatling" : "Gatling";
			case GomuAbilities.ACT_BAZOOKA -> jet ? "Jet Bazooka" : "Bazooka";
			case GomuAbilities.ACT_ROCKET -> "Rocket";
			case GomuAbilities.ACT_RED_HAWK -> "Red Hawk";
			default -> "?";
		};
	}

	// ================================================================== tracé

	static int argb(float a, int rgb) {
		return Mth.clamp((int) (a * 255), 0, 255) << 24 | (rgb & 0xFFFFFF);
	}

	static void line(PoseStack.Pose pose, VertexConsumer vc, Vec3 cam, Vec3 a, Vec3 b, float width, int color) {
		Vec3 axis = b.subtract(a);
		if (axis.lengthSqr() < 1.0E-10) {
			return;
		}
		Vec3 mid = a.add(b).scale(0.5).subtract(cam);
		Vec3 side = axis.cross(mid);
		if (side.lengthSqr() < 1.0E-12) {
			return;
		}
		side = side.normalize().scale(width);
		quad(pose, vc, cam, a.subtract(side), a.add(side), b.add(side), b.subtract(side), color);
	}

	static void dot(PoseStack.Pose pose, VertexConsumer vc, Vec3 cam, Vec3 c, float size, int color) {
		Vec3 to = cam.subtract(c);
		if (to.lengthSqr() < 1.0E-6) {
			return;
		}
		to = to.normalize();
		Vec3 r = ElasticArmMesh.perp(new Vec3(0, 1, 0).cross(to), to).scale(size);
		Vec3 u = to.cross(r).normalize().scale(size);
		quad(pose, vc, cam, c.subtract(r).subtract(u), c.add(r).subtract(u), c.add(r).add(u), c.subtract(r).add(u), argb(1, color));
	}

	static void circle(PoseStack.Pose pose, VertexConsumer vc, Vec3 cam, Vec3 c, double radius, int color) {
		Vec3 to = cam.subtract(c);
		if (to.lengthSqr() < 1.0E-6) {
			return;
		}
		to = to.normalize();
		Vec3 r = ElasticArmMesh.perp(new Vec3(0, 1, 0).cross(to), to);
		Vec3 u = to.cross(r).normalize();
		int n = 24;
		for (int i = 0; i < n; i++) {
			double a0 = i * Mth.TWO_PI / n, a1 = (i + 1) * Mth.TWO_PI / n;
			Vec3 p0 = c.add(r.scale(Math.cos(a0) * radius)).add(u.scale(Math.sin(a0) * radius));
			Vec3 p1 = c.add(r.scale(Math.cos(a1) * radius)).add(u.scale(Math.sin(a1) * radius));
			line(pose, vc, cam, p0, p1, 0.008F, argb(0.85F, color));
		}
	}

	static void cross(PoseStack.Pose pose, VertexConsumer vc, Vec3 cam, Vec3 c, float s, int color) {
		line(pose, vc, cam, c.add(-s, 0, 0), c.add(s, 0, 0), 0.015F, argb(1, color));
		line(pose, vc, cam, c.add(0, -s, 0), c.add(0, s, 0), 0.015F, argb(1, color));
		line(pose, vc, cam, c.add(0, 0, -s), c.add(0, 0, s), 0.015F, argb(1, color));
	}

	static void box(PoseStack.Pose pose, VertexConsumer vc, Vec3 cam, AABB b, int color) {
		Vec3[] p = new Vec3[8];
		for (int i = 0; i < 8; i++) {
			p[i] = new Vec3((i & 1) == 0 ? b.minX : b.maxX, (i & 2) == 0 ? b.minY : b.maxY, (i & 4) == 0 ? b.minZ : b.maxZ);
		}
		int[][] edges = {{0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3}, {4, 6}, {5, 7}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};
		for (int[] e : edges) {
			line(pose, vc, cam, p[e[0]], p[e[1]], 0.008F, argb(0.8F, color));
		}
	}

	private static void quad(PoseStack.Pose pose, VertexConsumer vc, Vec3 cam, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color) {
		for (Vec3 q : new Vec3[] {a, b, c, d}) {
			vc.addVertex(pose, (float) (q.x - cam.x), (float) (q.y - cam.y), (float) (q.z - cam.z)).setColor(color).setUv(0.5F, 0.5F)
					.setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(pose, 0, 1, 0);
		}
	}
}
