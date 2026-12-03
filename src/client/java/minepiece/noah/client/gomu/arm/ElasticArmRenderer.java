package minepiece.noah.client.gomu.arm;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import minepiece.noah.ability.gomu.GomuAbilities;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Dessin des bras élastiques de tous les joueurs proches, dans le monde (un seul passage, pas d'entité par bras).
 *  - 3e personne (et les autres joueurs) : les bras partent des épaules, qui suivent l'orientation et l'inclinaison du
 *    corps, l'accroupissement et la position interpolée du joueur ; le haut de l'épaule reste collé au corps. Le bras
 *    vanilla concerné est caché par GomuPose (et seulement lui).
 *  - 1re personne : les bras partent du bas droit / bas gauche de l'écran (repère de la caméra, converti en coordonnées du
 *    monde une seule fois : rien n'est transformé deux fois) et rejoignent les VRAIS points d'impact dans le monde ; le bras
 *    vanilla concerné est caché par FirstPersonGomuMixin.
 * Les deux vues lisent le même ElasticArmState : mêmes instants, mêmes impacts ; seuls les points de départ changent.
 */
public final class ElasticArmRenderer {
	private ElasticArmRenderer() {}

	/** Orientation du corps pendant une technique : face au regard, ou face au point d'accroche du Rocket. */
	public static float bodyYaw(Player p, ElasticArmState s, float partial) {
		if (s != null && s.action == GomuAbilities.ACT_ROCKET) {
			Vec3 d = s.target.subtract(p.getPosition(partial));
			if (d.x * d.x + d.z * d.z > 0.04) {
				return (float) Math.toDegrees(Math.atan2(-d.x, d.z));
			}
		}
		return Mth.rotLerp(partial, p.yRotO, p.getYRot());
	}

	/**
	 * Inclinaison de tout le corps (degrés, positif = vers l'avant) : le Rocket couche le corps vers le point d'accroche
	 * pendant la propulsion ; le Bazooka et le Pistol penchent le torse vers le coup.
	 */
	public static float lean(Player p, ElasticArmState s, float t, double now, float partial) {
		if (s == null) {
			return 0;
		}
		float endFade = s.endAt >= 0 ? ElasticArmAnimation.smooth((float) (now - s.endAt) / 6.0F) : 0;
		switch (s.action) {
			case GomuAbilities.ACT_ROCKET -> {
				int grab = s.phase(0), tension = s.phase(1);
				float back = -10.0F * ElasticArmAnimation.smooth((t - grab) / 2.0F);
				float fly = ElasticArmAnimation.smooth((t - grab - tension) / 3.0F);
				Vec3 d = s.target.subtract(p.getPosition(partial).add(0, 0.9, 0));
				double len = d.length();
				double elev = len < 1.0E-3 ? 0 : Math.toDegrees(Math.asin(Mth.clamp(d.y / len, -1, 1)));
				float flyLean = (float) Mth.clamp(90.0 - elev, 0, 75) * 0.9F;
				return (back * (1 - fly) + flyLean * fly) * (1 - endFade);
			}
			case GomuAbilities.ACT_BAZOOKA -> {
				int prep = s.phase(0), proj = s.phase(1), ret = s.phase(2);
				float hit = ElasticArmAnimation.hitTime(s);
				boolean jet = s.gear == GomuAbilities.SECOND;
				// Jet : tension courte (le buste se ramasse), puis tout le corps se jette derrière les deux paumes
				float a = (jet ? 5.0F : 8.0F) * ElasticArmAnimation.smooth(t / Math.max(1, prep));
				float b = (jet ? 14.0F : 10.0F) * ElasticArmAnimation.smooth((t - prep) / Math.max(1, proj));
				float relax = ElasticArmAnimation.smooth((t - hit - GomuAbilities.BAZOOKA_HOLD) / Math.max(1, ret));
				return (a + b) * (1 - relax);
			}
			case GomuAbilities.ACT_PISTOL, GomuAbilities.ACT_RED_HAWK -> {
				int prep = s.phase(0), ext = s.phase(1), ret = s.phase(2);
				float hit = ElasticArmAnimation.hitTime(s);
				float relax = ElasticArmAnimation.smooth((t - hit - GomuAbilities.hold(s.action)) / Math.max(1, ret));
				float strike = ElasticArmAnimation.smooth((t - prep) / Math.max(1, ext));
				if (s.action == GomuAbilities.ACT_RED_HAWK) {
					// le buste recule un peu avec le bras armé, puis se jette vers la cible
					float cock = -3.0F * ElasticArmAnimation.smooth(t / Math.max(1, prep * 0.5F));
					return (cock * (1 - strike) + 13.0F * strike) * (1 - relax);
				}
				if (s.gear == GomuAbilities.SECOND) {
					// Jet Pistol : posture compacte, torse déjà vers l'avant, le corps accompagne le coup
					float guard = 4.0F * ElasticArmAnimation.smooth(t / Math.max(1, prep));
					return (guard + 8.0F * strike) * (1 - relax);
				}
				return 6.0F * strike * (1 - relax);
			}
			case GomuAbilities.ACT_GATLING -> {
				float base = (s.gear == GomuAbilities.SECOND ? 9.0F : 7.0F) * ElasticArmAnimation.smooth(t / 3.0F) * (1 - endFade);
				if (s.gear == GomuAbilities.SECOND && s.endAt < 0) {
					// Jet Rafale : le corps vibre sous la cadence des coups
					base += (Mth.sin(t * 5.3F) * 1.1F + Mth.sin(t * 8.9F) * 0.6F) * ElasticArmAnimation.smooth(t / 3.0F);
				}
				return base;
			}
			default -> {
				return 0;
			}
		}
	}

	public static void render(LevelRenderContext ctx, Map<Integer, ElasticArmState> states, java.util.function.IntUnaryOperator gearTint, double now) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null || states.isEmpty()) {
			return;
		}
		var ls = ctx.levelState();
		float partial = ls.worldPartialTicks;
		Vec3 cam = ls.cameraRenderState.pos;
		boolean fpCam = mc.options.getCameraType().isFirstPerson();
		Map<Long, Integer> lightCache = new HashMap<>();
		ElasticArmMesh.Light light = pos -> lightCache.computeIfAbsent(BlockPos.asLong(Mth.floor(pos.x), Mth.floor(pos.y), Mth.floor(pos.z)),
				k -> {
					BlockPos bp = BlockPos.of(k);
					return level.getBrightness(LightLayer.BLOCK, bp) << 4 | level.getBrightness(LightLayer.SKY, bp) << 20;
				});
		for (Player p : level.players()) {
			ElasticArmState s = states.get(p.getId());
			if (s == null || p.isInvisible() || !(p instanceof AbstractClientPlayer cp)) {
				continue;
			}
			float t = (float) (now - s.start);
			boolean fp = fpCam && p == mc.getCameraEntity();
			if (fp && t < minepiece.noah.client.gomu.GomuFx.VANILLA_DROP) {
				continue;   // la main normale descend d abord hors de l écran (FirstPersonGomuMixin)
			}
			ElasticArmAnimation.Rig rig = fp ? firstPersonRig(p, s, t, now, partial, ls.cameraRenderState.pos, ls.cameraRenderState.orientation)
					: thirdPersonRig(p, s, t, now, partial);
			List<ElasticArm> arms = new ArrayList<>(ElasticArmAnimation.arms(rig));
			if (fp) {
				// 1re personne : un côté où la main normale est dessinée (elle remonte) n a plus de bras élastique
				arms.removeIf(a -> minepiece.noah.client.gomu.GomuFx.firstPersonDrop(p, a.right, partial) >= 0);
			}
			if (arms.isEmpty()) {
				continue;
			}
			boolean slim = cp.getSkin().model() == PlayerModelType.SLIM;
			boolean sleeveR = cp.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE), sleeveL = cp.isModelPartShown(PlayerModelPart.LEFT_SLEEVE);
			Identifier skin = minepiece.noah.client.haki.buso.BusoVisual.texture(cp, cp.getSkin(), partial);
			if (skin == null) {
				skin = cp.getSkin().body().texturePath();
			}
			int armTint = gearTint.applyAsInt(s.gear);
			List<ElasticArm> solid = new ArrayList<>(), ghosts = new ArrayList<>();
			for (ElasticArm a : arms) {
				(a.alpha >= 0.999F ? solid : ghosts).add(a);
			}
			if (!solid.isEmpty()) {
				ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), RenderTypes.entityCutout(skin), (pose, vc) -> {
					for (ElasticArm a : solid) {
						ElasticArmMesh.emit(pose, vc, cam, a, slim, a.right ? sleeveR : sleeveL, light, armTint);
					}
				});
			}
			if (!ghosts.isEmpty()) {
				ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), RenderTypes.entityTranslucent(skin), (pose, vc) -> {
					for (ElasticArm a : ghosts) {
						ElasticArmMesh.emit(pose, vc, cam, a, slim, false, light, armTint);
					}
				});
			}
		}
	}

	/** 3e personne : épaules du modèle (orientation et inclinaison du corps comprises). */
	public static ElasticArmAnimation.Rig thirdPersonRig(Player p, ElasticArmState s, float t, double now, float partial) {
		Vec3 pos = p.getPosition(partial);
		float yaw = bodyYaw(p, s, partial) * Mth.DEG_TO_RAD;
		Vec3 fwd = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
		Vec3 right = new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw));
		Vec3 up = new Vec3(0, 1, 0);
		double sy = p.isCrouching() ? GomuAbilities.SHOULDER_Y - 0.3 : GomuAbilities.SHOULDER_Y;
		float lean = lean(p, s, t, now, partial) * Mth.DEG_TO_RAD;
		Vec3 pivot = pos.add(0, 0.9, 0);
		Vec3 oR = pivot.add(tilt(right.scale(GomuAbilities.SHOULDER_SIDE).add(0, sy - 0.9, 0), right, up, fwd, lean));
		Vec3 oL = pivot.add(tilt(right.scale(-GomuAbilities.SHOULDER_SIDE).add(0, sy - 0.9, 0), right, up, fwd, lean));
		Vec3 bodyDown = tilt(up.scale(-1), right, up, fwd, lean);
		Vec3 bodyFront = tilt(fwd, right, up, fwd, lean);
		double hang = 8 * ElasticArmMesh.PX;   // centre de la main : 8 pixels sous le point d'attache
		Vec3 restR = oR.add(bodyDown.scale(hang)), restL = oL.add(bodyDown.scale(hang));
		Vec3 frontR = oR.add(bodyFront.scale(0.42)).add(bodyDown.scale(0.12));
		Vec3 frontL = oL.add(bodyFront.scale(0.42)).add(bodyDown.scale(0.12));
		Vec3 look = Vec3.directionFromRotation(Mth.lerp(partial, p.xRotO, p.getXRot()), Mth.rotLerp(partial, p.yHeadRotO, p.getYHeadRot()));
		return new ElasticArmAnimation.Rig(p, s, t, now, false, fwd, right, up, look, oR, oL, restR, restL, frontR, frontL, bodyDown, bodyFront);
	}

	/**
	 * 1re personne : repère de la caméra (avec son éventuel tremblement : les bras restent collés à l'écran) ; départs en
	 * bas à droite / à gauche, juste sous le bord de l écran ; mains au repos sous le bord de l écran, en garde là où le jeu
	 * dessine les vraies.
	 */
	public static ElasticArmAnimation.Rig firstPersonRig(Player p, ElasticArmState s, float t, double now, float partial, Vec3 eye,
			Quaternionf orientation) {
		Vector3f f = orientation.transform(new Vector3f(0, 0, -1));
		Vector3f u = orientation.transform(new Vector3f(0, 1, 0));
		Vector3f r = orientation.transform(new Vector3f(1, 0, 0));
		Vec3 fwd = new Vec3(f.x, f.y, f.z), up = new Vec3(u.x, u.y, u.z), right = new Vec3(r.x, r.y, r.z);
		Vec3 oR = eye.add(right.scale(0.30)).add(up.scale(-0.58)).add(fwd.scale(0.20));
		Vec3 oL = eye.add(right.scale(-0.30)).add(up.scale(-0.58)).add(fwd.scale(0.20));
		// au repos, les mains sont sous le bord de l écran : le bras élastique en sort et y rentre (la main normale prend le relais)
		Vec3 restR = eye.add(right.scale(0.42)).add(up.scale(-0.95)).add(fwd.scale(0.45));
		Vec3 restL = eye.add(right.scale(-0.42)).add(up.scale(-0.95)).add(fwd.scale(0.45));
		Vec3 frontR = eye.add(right.scale(0.34)).add(up.scale(-0.30)).add(fwd.scale(0.72));
		Vec3 frontL = eye.add(right.scale(-0.34)).add(up.scale(-0.30)).add(fwd.scale(0.72));
		Vec3 look = p.getViewVector(partial);
		return new ElasticArmAnimation.Rig(p, s, t, now, true, fwd, right, up, look, oR, oL, restR, restL, frontR, frontL, up.scale(-1), fwd);
	}

	/** Un vecteur unitaire perpendiculaire à n (de préférence horizontal). */
	public static Vec3 perpOf(Vec3 n) {
		Vec3 r = n.cross(new Vec3(0, 1, 0));
		if (r.lengthSqr() < 1.0E-6) {
			r = n.cross(new Vec3(1, 0, 0));
		}
		return r.normalize();
	}

	/** v normalisé, ou fallback (normalisé) si v est presque nul. */
	public static Vec3 norm(Vec3 v, Vec3 fallback) {
		return ElasticArmMesh.norm(v, fallback);
	}

	/** Vecteur v du corps penché de angle (radians, positif vers l'avant) autour de l'axe droite-gauche. */
	static Vec3 tilt(Vec3 v, Vec3 right, Vec3 up, Vec3 fwd, float angle) {
		if (angle == 0) {
			return v;
		}
		double cr = v.dot(right), cu = v.dot(up), cf = v.dot(fwd);
		double c = Math.cos(angle), sn = Math.sin(angle);
		return right.scale(cr).add(up.scale(cu * c - cf * sn)).add(fwd.scale(cf * c + cu * sn));
	}
}
