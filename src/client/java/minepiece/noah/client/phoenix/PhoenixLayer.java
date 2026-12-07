package minepiece.noah.client.phoenix;

import java.util.HashMap;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.ability.phoenix.PhoenixAnim;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Rendu du phénix V2 sur le joueur (maillages lisses modelés dans Blender, feu simulé dans Blender) :
 *  - forme hybride : ailes de pure flamme rattachées au torse, épaulières de feu, serres sous les genoux, chaînes dorées ;
 *    les bras du joueur sont cachés (PlayerModelMixin), son skin est conservé ;
 *  - phénix complet : l'oiseau remplace entièrement le joueur (rendu « invisible » pour le jeu de base) ;
 *  - chaque maillage : passe de base (couleurs des sommets, pleine lumière) + feu qui défile par-dessus (scroll.png) +
 *    flammes simulées posées sur ses points de flamme (PhoenixFire) + lueurs ;
 *  - transformations (flammes aux bras, onde, aura, cocon, explosion) et régénération : flammes et explosion simulées.
 * Ordre : maillages opaques (ordre 1), feu translucide (ordre 2), lueurs additives (ordre 3).
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public class PhoenixLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	private static final float LOD_NEAR = 36.0F, LOD_FAR = 80.0F;

	public PhoenixLayer(AvatarRenderer renderer) {
		super(renderer);
	}

	/** Repère Blockbench (pixels, Y vers le haut, pieds en 0) -> repère du modèle du joueur (blocs, Y vers le bas). */
	/** Épaisseur du trait d'encre autour des plumes (pixels du modèle). */
	static final float INK = 0.22F;
	/** Amplitude de l'ondulation du feu au bout des plumes (pixels du modèle). */
	static final float FLUTTER = 0.55F;

	static Matrix4f bb2mc(float scale) {
		return new Matrix4f().translate(0.0F, 1.5F, 0.0F).scale(-scale / 16.0F, -scale / 16.0F, scale / 16.0F);
	}

	/** Matrice d'une partie du joueur (pose animée) ramenée au repère Blockbench, pour y rattacher un os. */
	static Matrix4f partMatrix(ModelPart part) {
		PoseStack ps = new PoseStack();
		part.translateAndRotate(ps);
		PartPose init = part.getInitialPose();
		return new Matrix4f(ps.last().pose()).translate(-init.x() / 16.0F, -init.y() / 16.0F, -init.z() / 16.0F).mul(bb2mc(1.0F));
	}

	/** Comme partMatrix, sans l échelle de la partie (la jambe humaine est raccourcie, pas les serres). */
	static Matrix4f partMatrixNoScale(ModelPart part) {
		PartPose init = part.getInitialPose();
		return new Matrix4f().translate(part.x / 16.0F, part.y / 16.0F, part.z / 16.0F)
				.rotate(new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot))
				.translate(-init.x() / 16.0F, -init.y() / 16.0F, -init.z() / 16.0F).mul(bb2mc(1.0F));
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
		PhoenixView v = state.getData(PhoenixView.KEY);
		if (v == null || v.realInvisible) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		float time = v.age;
		double dist = Math.sqrt(state.distanceToCameraSq);
		int lod = dist < LOD_NEAR ? 0 : dist < LOD_FAR ? 1 : 2;
		Quaternionf cam = mc.gameRenderer.mainCamera().rotation();
		PlayerModel parent = this.getParentModel();
		OrderedSubmitNodeCollector solid = collector.order(1), flames = collector.order(2), glows = collector.order(3);
		Matrix4f bodyM = partMatrix(parent.body);
		PhoenixFire.Batch fire = new PhoenixFire.Batch(poseStack.last().pose(), cam, time);
		float night = glowAlpha(light);
		boolean lying = v.flight != PhoenixAnim.FLY_NONE && v.flight != PhoenixAnim.FLY_HOVER && v.flight != PhoenixAnim.FLY_BRAKE;

		// ---------------------------------------------------------------- forme hybride
		if (v.hybrid != null) {
			BbModel model = PhoenixModels.hybrid();
			PhxMesh mesh = PhoenixModels.hybridMesh();
			Map<Integer, Matrix4f> attach = new HashMap<>();
			attach.put(model.index.getOrDefault("body", -1), bodyM);
			attach.put(model.index.getOrDefault("leg_r", -1), partMatrixNoScale(parent.rightLeg));
			attach.put(model.index.getOrDefault("leg_l", -1), partMatrixNoScale(parent.leftLeg));
			attach.put(model.index.getOrDefault("head", -1), partMatrix(parent.head));
			attach.put(model.index.getOrDefault("arm_r", -1), partMatrix(parent.rightArm));
			attach.put(model.index.getOrDefault("arm_l", -1), partMatrix(parent.leftArm));
			Matrix4f[] mats = model.matrices(v.hybrid, bb2mc(1.0F), attach);
			Matrix4f[] S = mesh.skinMats(model, mats);
			// le feu des plumes ondule (le haut de ce repère est -Y : le modèle est retourné)
			mesh.flutter(time, lod < 2 ? FLUTTER / 16.0F : 0.0F, 0.0F, -1.0F, 0.0F);
			boolean[] wing = wingMask(model);
			float solidA = v.wingSolid, heat = v.wingHeat;
			boolean[] hide = solidA >= 0.999F ? null : wing;
			solid.submitCustomGeometry(poseStack, RenderTypes.entityCutoutCull(PhoenixFire.BODY), (pose, vc) -> {
				mesh.emitBase(vc, pose, S, light, hide);
				// trait d'encre autour de chaque plume (dessin animé) ; de loin, inutile
				if (lod < 2) mesh.emitOutline(vc, pose, S, INK / 16.0F, hide);
			});
			if (hide != null && solidA > 0.01F) {
				// transformation : les ailes naissent du feu (ou s'y dissolvent), translucides
				flames.submitCustomGeometry(poseStack, RenderTypes.entityTranslucentEmissive(PhoenixFire.BODY),
						(pose, vc) -> mesh.emitFade(vc, pose, S, solidA, wing));
			}
			// feu qui coule sur les ailes vers le bord de fuite : discret sur des ailes pleines, intense quand elles naissent
			float fireA = Mth.clamp(0.7F * solidA + heat, 0.0F, 1.0F);
			if (lod < 2 && fireA > 0.01F) {
				flames.submitCustomGeometry(poseStack, RenderTypes.entityTranslucentEmissive(PhoenixFire.SCROLL),
						(pose, vc) -> mesh.emitScroll(vc, pose, S, time * 0.004F, time * 0.035F, fireA, null));
			}
			// flammes simulées : langues du bord de fuite, rémiges, bord d'attaque, épaulières, manchettes des serres ; debout
			// elles montent le long des plumes, en vol elles filent vers l'arrière
			float tongueA = Math.max(solidA, Math.min(1.0F, heat * 1.2F));
			locFlames(fire, mesh, S, lod, tongueA, v.flameBoost, lying ? 0.25F : 1.2F, 2.1F);
			// lueur : halo du corps et des deux ailes (discrète de jour, forte la nuit et pendant la transformation)
			fire.glow(bodyM.transformPosition(new Vector3f(0, 20, 2)), 2.2F, PhoenixFire.RGB_CYAN, night * 0.45F);
			float wingHalo = night * 0.3F * tongueA + 0.15F * heat;
			for (String b : new String[] {"wing_r_fore", "wing_l_fore", "wing_r_hand", "wing_l_hand"}) {
				Integer id = model.index.get(b);
				if (id == null || BbModel.tiny(mats[id])) continue;
				BbModel.Bone bone = model.bones.get(id);
				Vector3f c = mats[id].transformPosition(new Vector3f(bone.ox, bone.oy - 5.0F, bone.oz));
				fire.glow(c, 1.4F + 0.4F * heat, PhoenixFire.RGB_CYAN, wingHalo * (0.85F + 0.15F * Mth.sin(time * 0.35F + id)));
			}
		}

		// ---------------------------------------------------------------- phénix complet
		if (v.full != null) {
			BbModel model = PhoenixModels.full();
			PhxMesh mesh = PhoenixModels.fullMesh();
			Matrix4f[] mats = model.matrices(v.full, bb2mc(PhoenixModels.FULL_SCALE), null);
			Matrix4f[] S = mesh.skinMats(model, mats);
			float scale = v.full.scaleOf("phoenix");
			mesh.flutter(time, lod < 2 ? FLUTTER / 16.0F * PhoenixModels.FULL_SCALE * Math.max(scale, 0.05F) : 0.0F, 0.0F, -1.0F, 0.0F);
			solid.submitCustomGeometry(poseStack, RenderTypes.entityCutoutCull(PhoenixFire.BODY), (pose, vc) -> {
				mesh.emitBase(vc, pose, S, light, null);
				if (lod < 2) mesh.emitOutline(vc, pose, S, INK / 16.0F * PhoenixModels.FULL_SCALE * Math.max(scale, 0.05F), null);
			});
			if (lod < 2) {
				// le feu coule sur tout le corps, plus vite en vol rapide
				float speed = 0.035F + 0.03F * v.flameBoost;
				flames.submitCustomGeometry(poseStack, RenderTypes.entityTranslucentEmissive(PhoenixFire.SCROLL),
						(pose, vc) -> mesh.emitScroll(vc, pose, S, time * 0.004F, time * speed, 0.9F, null));
			}
			locFlames(fire, mesh, S, lod, 1.0F, v.flameBoost, lying ? 0.2F : 0.5F, 1.9F);
			Integer bodyId = model.index.get("body");
			if (bodyId != null) {
				Vector3f c = mats[bodyId].transformPosition(new Vector3f(0, 21, 0));
				fire.glow(c, 3.4F * PhoenixModels.FULL_K * scale, PhoenixFire.RGB_CYAN, night * 0.6F + 0.05F * Mth.sin(time * 0.2F));
				for (String b : new String[] {"wing_r_fore", "wing_l_fore", "wing_r_hand", "wing_l_hand", "tail_1"}) {
					Integer id = model.index.get(b);
					if (id == null || BbModel.tiny(mats[id])) continue;
					BbModel.Bone bone = model.bones.get(id);
					Vector3f g = mats[id].transformPosition(new Vector3f(bone.ox, bone.oy, bone.oz + 4.0F));
					fire.glow(g, 1.8F * PhoenixModels.FULL_K * scale, PhoenixFire.RGB_CYAN, night * 0.3F * (0.85F + 0.15F * Mth.sin(time * 0.35F + id)));
				}
			}
		}

		// ---------------------------------------------------------------- transformation, régénération
		transformFx(fire, v, parent, bodyM, time);
		if (v.regen > 0.01F && lod < 2) {
			Vector3f c = zone(v, parent, bodyM);
			float a = v.regen;
			fire.corona(c, 0.22F, 12, 0.55F * a, -1, 77, 0.95F * a, 1.4F);
			fire.glow(c, 1.2F * a, PhoenixFire.RGB_CYAN, 0.55F * a);
		}
		fire.flush(poseStack, flames, glows);
	}

	/**
	 * Flammes simulées posées sur les points de flamme du maillage : direction de repos de chaque langue de feu, penchée
	 * vers le haut du monde (lift), allongée par le vol rapide (boost).
	 */
	static void locFlames(PhoenixFire.Batch fire, PhxMesh mesh, Matrix4f[] S, int lod, float a, float boost, float lift, float scaleH) {
		if (a <= 0.02F) return;
		Vector3f p = new Vector3f(), d = new Vector3f();
		int step = lod == 0 ? 1 : lod == 1 ? 2 : 4;
		for (int i = 0; i < mesh.locs.length; i += step) {
			if (!mesh.loc(i, S, p, d)) continue;
			PhxMesh.Loc l = mesh.locs[i];
			float h = d.length() * scaleH * (1.0F + 0.35F * boost) * (lod > 0 ? 1.3F : 1.0F);
			Vector3f axis = new Vector3f(d).normalize().add(new Vector3f(fire.up).mul(lift));
			fire.flame(p, axis, h, l.type(), l.seed(), a);
		}
	}

	private static BbModel maskModel;
	private static boolean[] maskWings;

	/** Os des deux ailes hybrides (et leurs descendants), calculé une fois par modèle chargé. */
	static boolean[] wingMask(BbModel model) {
		if (model != maskModel) {
			maskWings = model.hide("wing_r", "wing_l");
			maskModel = model;
		}
		return maskWings;
	}

	/** Intensité des lueurs : 0,15 en plein jour, jusqu'à 0,7 dans le noir complet (lumière du bloc / du ciel et heure). */
	static float glowAlpha(int light) {
		Minecraft mc = Minecraft.getInstance();
		int block = (light & 0xFFFF) >> 4, sky = (light >> 20) & 15;
		// assombrissement du ciel (0 en plein jour, 11 la nuit) : la lumière du ciel ne compte plus la nuit
		float day = mc.level == null ? 1.0F : 1.0F - Math.min(11, mc.level.getSkyDarken()) / 11.0F;
		float b = Math.max(block, sky * day) / 15.0F;
		return 0.15F + 0.55F * (1.0F - b);
	}

	/** Centre de la zone qui se régénère (repère du joueur). */
	private static Vector3f zone(PhoenixView v, PlayerModel parent, Matrix4f bodyM) {
		if (v.full != null && v.hybrid == null) {
			return new Vector3f(0.0F, 1.5F - 0.95F * PhoenixModels.FULL_K, 0.0F);   // milieu du corps du grand oiseau
		}
		return switch (v.regenZone) {
			case PhoenixAnim.ZONE_HEAD -> partMatrix(parent.head).transformPosition(new Vector3f(0, 28, 0));
			case PhoenixAnim.ZONE_LEGS -> new Vector3f(bodyM.transformPosition(new Vector3f(0, 6, 0)));
			case PhoenixAnim.ZONE_LEFT -> bodyM.transformPosition(new Vector3f(-5, 20, 0));
			case PhoenixAnim.ZONE_RIGHT -> bodyM.transformPosition(new Vector3f(5, 20, 0));
			default -> bodyM.transformPosition(new Vector3f(0, 18, -1));
		};
	}

	private static float sm(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}

	private static float pulse(float t, float a, float b) {
		if (t < a || t > b) return 0.0F;
		return (float) Math.sin((t - a) / (b - a) * Math.PI);
	}

	/** Effets de transformation (repère du joueur), en feu simulé. */
	private static void transformFx(PhoenixFire.Batch fire, PhoenixView v, PlayerModel parent, Matrix4f bodyM, float time) {
		if (v.progress >= 1.0F) {
			return;
		}
		Vector3f up = fire.up;
		Vector3f center = bodyM.transformPosition(new Vector3f(0, 18, 0));
		if (v.prev == PhoenixAnim.HUMAN && v.form == PhoenixAnim.HYBRID || v.prev == PhoenixAnim.HYBRID && v.form == PhoenixAnim.HUMAN) {
			boolean grow = v.form == PhoenixAnim.HYBRID;
			float t = grow ? v.progress * 2.0F : v.progress * 1.5F;
			// flammes qui prennent les bras, puis s'enroulent en spirale des mains vers les épaules (là où les ailes naissent)
			float a = grow ? sm(t / 0.25F) * (1.0F - sm((t - 1.35F) / 0.4F)) : pulse(t, 0.5F, 1.5F);
			if (a > 0.01F) {
				for (int side = 0; side < 2; side++) {
					Matrix4f am = partMatrix(side == 0 ? parent.rightArm : parent.leftArm);
					float sx = side == 0 ? 6.0F : -6.0F;
					Vector3f out = bodyM.transformDirection(new Vector3f(side == 0 ? 1 : -1, 0.6F, 0.3F)).normalize();
					for (int i = 0; i < 5; i++) {
						Vector3f p = am.transformPosition(new Vector3f(sx, 22.0F - i * 2.4F, 0.0F));
						fire.flame(p, new Vector3f(out).add(new Vector3f(up).mul(0.9F)), (0.55F + 0.12F * i) * a, i % 2 == 0 ? PhoenixFire.CYAN : PhoenixFire.MIXED,
								i + side * 9, 0.95F * a);
					}
					// spirale de feu : 10 flammes qui montent autour du bras, de la main vers l'épaule
					float climb = grow ? Mth.clamp(t / 1.2F, 0.0F, 1.0F) : 1.0F - Mth.clamp((t - 0.5F) / 1.0F, 0.0F, 1.0F);
					for (int k = 0; k < 10; k++) {
						float s = k / 9.0F;
						if (s > climb + 0.1F) break;
						float ang = s * 4.0F * Mth.PI + time * 0.3F + side * Mth.PI;
						Vector3f p = am.transformPosition(new Vector3f(sx + Mth.cos(ang) * 2.6F, 12.5F + s * 10.0F, Mth.sin(ang) * 2.6F));
						Vector3f tan = am.transformDirection(new Vector3f(-Mth.sin(ang), 0.5F, Mth.cos(ang))).normalize();
						fire.flame(p, tan.add(new Vector3f(up).mul(0.6F)), 0.4F * a, k % 3 == 0 ? PhoenixFire.GOLD : PhoenixFire.CYAN, 40 + k + side * 13, a);
					}
					fire.glow(am.transformPosition(new Vector3f(sx, 17.0F, 0.0F)), 0.9F * a, PhoenixFire.RGB_CYAN, 0.35F * a);
				}
			}
			// éclair de lumière quand les ailes se déploient d'un coup
			float flash = grow ? pulse(t, 1.3F, 1.85F) : pulse(t, 0.9F, 1.4F);
			if (flash > 0.01F) {
				fire.glow(bodyM.transformPosition(new Vector3f(0, 18, 3)), 3.2F * flash, PhoenixFire.RGB_WHITE, 0.45F * flash);
			}
			// onde de flammes au déploiement violent : cercle de flammes qui s'élargit au sol, gerbe autour du corps
			float wave = grow ? (t - 1.45F) / 0.5F : -1.0F;
			if (wave > 0.0F && wave < 1.0F) {
				Vector3f feet = new Vector3f(0, 1.45F, 0);
				float r = 0.5F + 3.0F * sm(wave);
				float al = 1.0F - wave;
				fire.ring(feet, up, r, 22, 0.9F * al + 0.2F, -1, 31, al, 0.5F, time * 0.01F);
				fire.corona(center, 0.4F + 0.5F * wave, 12, 0.9F * al, -1, 7, 0.9F * al, 0.8F);
			}
			return;
		}
		// vers / depuis le phénix complet : aura, cocon de flammes, explosion
		boolean toFull = v.form == PhoenixAnim.PHOENIX;
		float t = toFull ? v.progress * 3.0F : v.progress * 2.0F;
		float aura = toFull ? sm(t / 0.9F) * (1.0F - sm((t - 2.4F) / 0.4F)) : pulse(t, 0.0F, 1.8F);
		float cocoon = toFull ? pulse(t, 0.8F, 1.9F) : pulse(t, 0.6F, 1.7F);
		float blast = toFull ? (t - 2.15F) / 0.6F : -1.0F;
		// le cocon enveloppe le grand oiseau : il part du corps du joueur et grandit jusqu'à la taille de l'oiseau (ou l'inverse)
		float grow = toFull ? sm((t - 0.3F) / 1.2F) : 1.0F - sm((t - 0.6F) / 1.1F);
		float k = Mth.lerp(grow, 1.0F, PhoenixModels.FULL_K);
		Vector3f c = new Vector3f(center).lerp(new Vector3f(0, 1.5F - 1.1F * PhoenixModels.FULL_K, 0), grow);
		if (aura > 0.01F) {
			fire.corona(c, (0.45F + 0.3F * aura) * k, 14, 0.85F * aura * k, -1, 5, 0.85F * aura, 1.0F);
			fire.glow(c, 2.4F * aura * k, PhoenixFire.RGB_CYAN, 0.35F * aura);
		}
		if (cocoon > 0.01F) {
			// cocon : boule de feu qui tourne (explosion figée sur ses images les plus pleines) et couronne dense de flammes
			int fr = 3 + (int) Math.abs(((time * 0.45F) % 10.0F) - 5.0F);
			fire.explosion(c, 1.25F * cocoon * k, 0.85F * cocoon, time * 0.03F, fr);
			fire.corona(c, 0.55F * k, 30, 1.2F * cocoon * k, -1, 13, cocoon, 0.5F);
			fire.glow(c, 3.6F * cocoon * k, PhoenixFire.RGB_CYAN, 0.7F * cocoon);
		}
		if (blast > 0.0F && blast < 1.0F) {
			float al = 1.0F - sm((blast - 0.5F) / 0.5F);
			float r = (0.8F + 5.0F * sm(blast)) * k;
			fire.explosion(c, (1.2F + 2.4F * sm(blast)) * k, al, 0.3F, (int) (blast * 31.0F));
			fire.ring(new Vector3f(0, 1.45F, 0), up, r, 28, 1.3F * al * k, -1, 41, al, 0.6F, time * 0.01F);
			fire.glow(c, 5.0F * al * k, PhoenixFire.RGB_GOLD, 0.55F * al);
		}
	}
}
