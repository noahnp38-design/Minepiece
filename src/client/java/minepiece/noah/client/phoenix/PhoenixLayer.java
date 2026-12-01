package minepiece.noah.client.phoenix;

import java.util.HashMap;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.ability.phoenix.PhoenixAnim;
import minepiece.noah.client.mera.FlameMesh;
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
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Rendu du phénix sur le joueur :
 *  - forme hybride : ailes (rattachées au torse, pivot aux épaules), plumes de dos, serres (rattachées aux jambes) ; les
 *    bras du joueur sont cachés (PlayerModelMixin), son skin est conservé ;
 *  - phénix complet : l'oiseau remplace entièrement le joueur (rendu « invisible » pour le jeu de base) ;
 *  - flammes bleues / dorées aux pointes des plumes (PhoenixFlames), lueur, flammes de régénération ;
 *  - effets de transformation : flammes aux bras, poussée des plumes, onde de flammes au déploiement, aura, cocon de
 *    flammes (le changement de modèle se fait DANS le cocon : jamais de double modèle visible), explosion de flammes.
 * Ordre de rendu : modèle opaque (ordre 1) puis flammes translucides (ordre 2) puis lueurs (ordre 3).
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public class PhoenixLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	private static final float LOD_NEAR = 36.0F, LOD_FAR = 80.0F;

	public PhoenixLayer(AvatarRenderer renderer) {
		super(renderer);
	}

	/** Repère Blockbench (pixels, Y vers le haut, pieds en 0) -> repère du modèle du joueur (blocs, Y vers le bas). */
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

		// ---------------------------------------------------------------- forme hybride
		if (v.hybrid != null) {
			BbModel model = PhoenixModels.hybrid();
			Map<Integer, Matrix4f> attach = new HashMap<>();
			attach.put(model.index.getOrDefault("body", -1), bodyM);
			attach.put(model.index.getOrDefault("leg_r", -1), partMatrixNoScale(parent.rightLeg));
			attach.put(model.index.getOrDefault("leg_l", -1), partMatrixNoScale(parent.leftLeg));
			attach.put(model.index.getOrDefault("head", -1), partMatrix(parent.head));
			attach.put(model.index.getOrDefault("arm_r", -1), partMatrix(parent.rightArm));
			attach.put(model.index.getOrDefault("arm_l", -1), partMatrix(parent.leftArm));
			Matrix4f[] mats = model.matrices(v.hybrid, bb2mc(1.0F), attach);
			boolean[] wing = wingMask(model);
			float solidA = v.wingSolid, heat = v.wingHeat;
			if (solidA >= 0.999F) {
				solid.submitCustomGeometry(poseStack, RenderTypes.entityCutoutCull(PhoenixModels.HYBRID_ATLAS),
						(pose, vc) -> model.emit(vc, pose, mats, 0xFFFFFFFF, light, OverlayTexture.NO_OVERLAY, null));
			} else {
				// transformation : corps et serres pleins ; les ailes sont encore (ou de nouveau) du feu translucide
				solid.submitCustomGeometry(poseStack, RenderTypes.entityCutoutCull(PhoenixModels.HYBRID_ATLAS),
						(pose, vc) -> model.emit(vc, pose, mats, 0xFFFFFFFF, light, OverlayTexture.NO_OVERLAY, wing));
				if (solidA > 0.01F) {
					flames.submitCustomGeometry(poseStack, PhoenixFlames.type(PhoenixModels.HYBRID_ATLAS),
							(pose, vc) -> model.emitGlow(vc, pose, mats, FlameMesh.argb(solidA, 0xFFFFFF), wing));
				}
			}
			// miroitement de flamme sur les plumes : surcouche animée (8 images en fondu enchaîné, mêmes UV que l'atlas),
			// discret sur des ailes pleines, intense quand elles naissent du feu ou s'y dissolvent
			float fireA = Mth.clamp(0.32F * solidA + 1.0F * heat, 0.0F, 1.0F);
			if (lod < 2 && fireA > 0.01F) {
				float fr = time * 0.4F;
				int f0 = Math.floorMod((int) Math.floor(fr), PhoenixModels.FIRE.length), f1 = (f0 + 1) % PhoenixModels.FIRE.length;
				float w1 = lod == 0 ? fr - (float) Math.floor(fr) : 0.0F;
				flames.submitCustomGeometry(poseStack, PhoenixFlames.type(PhoenixModels.FIRE[f0]),
						(pose, vc) -> model.emitGlow(vc, pose, mats, FlameMesh.argb(fireA * (1.0F - w1), 0xFFFFFF), null));
				if (w1 > 0.01F) {
					flames.submitCustomGeometry(poseStack, PhoenixFlames.type(PhoenixModels.FIRE[f1]),
							(pose, vc) -> model.emitGlow(vc, pose, mats, FlameMesh.argb(fireA * w1, 0xFFFFFF), null));
				}
			}
			// grandes langues de feu qui montent et filent vers l'arrière, sur tout le bord des ailes
			float boost = v.flameBoost;
			float tongueA = Math.max(solidA, Math.min(1.0F, heat * 1.2F));
			boolean lying = v.flight != PhoenixAnim.FLY_NONE && v.flight != PhoenixAnim.FLY_HOVER && v.flight != PhoenixAnim.FLY_BRAKE;
			PhoenixFlames.Style style = lying ? PhoenixFlames.Style.HYBRID_FLIGHT : PhoenixFlames.Style.HYBRID;
			flames.submitCustomGeometry(poseStack, PhoenixFlames.type(PhoenixFlames.FLAME_BRIGHT), (pose, vc) ->
					PhoenixFlames.feathers(vc, pose, model, mats, null, time, false, lod, boost, tongueA, style));
			flames.submitCustomGeometry(poseStack, PhoenixFlames.type(PhoenixFlames.FLAME_GOLD), (pose, vc) ->
					PhoenixFlames.feathers(vc, pose, model, mats, null, time, true, lod, boost, tongueA, style));
			// chaînes d'anneaux dorés qui pendent du bas du dos
			if (lod < 2) {
				flames.submitCustomGeometry(poseStack, PhoenixFlames.type(PhoenixFlames.TAIL_RING), (pose, vc) ->
						PhoenixFlames.rings(vc, pose, model, mats, PhoenixFlames.camera(pose), 0.95F));
			}
			// étincelles qui s'échappent des ailes et montent
			if (lod == 0) {
				int sparks = 16 + (int) (30 * heat);
				flames.submitCustomGeometry(poseStack, PhoenixFlames.type(PhoenixFlames.EMBER), (pose, vc) ->
						PhoenixFlames.sparks(vc, pose, model, mats, time, sparks, 0.95F * tongueA, 0.1F + 0.05F * heat, rel(pose, cam)));
			}
			// lueur : halo du corps et des masses de feu des ailes (discrète de jour, forte la nuit et pendant la transformation)
			Vector3f hc = bodyM.transformPosition(new Vector3f(0, 20, 2));
			float halo = glowAlpha(light) * 0.45F;
			float wingHalo = glowAlpha(light) * 0.3F * tongueA + 0.12F * heat;
			glows.submitCustomGeometry(poseStack, PhoenixFlames.type(PhoenixFlames.GLOW), (pose, vc) -> {
				Quaternionf rc = rel(pose, cam);
				PhoenixFlames.glow(vc, pose, hc, 2.2F, halo, 0xFFFFFF, rc, time * 0.01F);
				if (wingHalo > 0.01F) {
					Vector3f a = new Vector3f(), b = new Vector3f();
					int i = 0;
					int n = 0;
					for (BbModel.Feather f : model.feathers) {
						if (f.kind() != 'e' || BbModel.tiny(mats[f.bone()])) continue;   // une lueur par section d'aile
						n++;
						mats[f.bone()].transformPosition(a.set(f.bx(), f.by(), f.bz()));
						mats[f.bone()].transformPosition(b.set(f.tx(), f.ty(), f.tz()));
						Vector3f c = a.add(b).mul(0.5F);
						float flick = 0.85F + 0.15F * Mth.sin(time * 0.35F + i * 1.7F);
						PhoenixFlames.glow(vc, pose, c, 1.2F + 0.3F * heat, wingHalo * flick, 0xFFFFFF, rc, time * 0.01F + i);
						i++;
					}
				}
			});
		}

		// ---------------------------------------------------------------- phénix complet
		if (v.full != null) {
			BbModel model = PhoenixModels.full();
			Matrix4f[] mats = model.matrices(v.full, bb2mc(PhoenixModels.FULL_SCALE), null);
			float scale = v.full.scaleOf("phoenix");
			// l'oiseau entier est du feu : surfaces de flammes (texture propre), émissives
			solid.submitCustomGeometry(poseStack, RenderTypes.entityCutoutCull(PhoenixModels.FULL_ATLAS),
					(pose, vc) -> model.emit(vc, pose, mats, 0xFFFFFFFF, light, OverlayTexture.NO_OVERLAY, null));
			// feu qui coule sur tout le corps et les ailes : surcouche animée (8 images en fondu enchaîné)
			if (lod < 2) {
				float fr = time * 0.4F;
				int f0 = Math.floorMod((int) Math.floor(fr), PhoenixModels.FULL_FIRE.length), f1 = (f0 + 1) % PhoenixModels.FULL_FIRE.length;
				float w1 = lod == 0 ? fr - (float) Math.floor(fr) : 0.0F;
				float fa = 0.7F;
				flames.submitCustomGeometry(poseStack, PhoenixFlames.type(PhoenixModels.FULL_FIRE[f0]),
						(pose, vc) -> model.emitGlow(vc, pose, mats, FlameMesh.argb(fa * (1.0F - w1), 0xFFFFFF), null));
				if (w1 > 0.01F) {
					flames.submitCustomGeometry(poseStack, PhoenixFlames.type(PhoenixModels.FULL_FIRE[f1]),
							(pose, vc) -> model.emitGlow(vc, pose, mats, FlameMesh.argb(fa * w1, 0xFFFFFF), null));
				}
			}
			// langues de feu vivantes : bord de fuite des ailes, pointes divisées, traînées de la queue, huppe, cou, poitrail
			float boost = v.flameBoost;
			PhoenixFlames.Style style = v.flameBoost > 0.5F ? PhoenixFlames.Style.FULL_FAST : PhoenixFlames.Style.FULL;
			// (normale « ciel » : une langue de feu qui descend ou file vers l'arrière reste aussi lumineuse que les autres)
			flames.submitCustomGeometry(poseStack, RenderTypes.entityTranslucentCull(PhoenixFlames.FLAME_BRIGHT), (pose, vc) -> {
				FlameMesh.flat(true);
				PhoenixFlames.feathers(vc, pose, model, mats, null, time, false, lod, boost, 1.0F, style);
				FlameMesh.flat(false);
			});
			flames.submitCustomGeometry(poseStack, RenderTypes.entityTranslucentCull(PhoenixFlames.FLAME_GOLD), (pose, vc) -> {
				FlameMesh.flat(true);
				PhoenixFlames.feathers(vc, pose, model, mats, null, time, true, Math.min(lod, 1), boost, 1.0F, style);
				FlameMesh.flat(false);
			});
			// queue : trois longues chaînes d'anneaux dorés (visibles de loin)
			flames.submitCustomGeometry(poseStack, PhoenixFlames.type(PhoenixFlames.TAIL_RING), (pose, vc) ->
					PhoenixFlames.rings(vc, pose, model, mats, PhoenixFlames.camera(pose), 1.0F));
			if (lod == 0) {
				flames.submitCustomGeometry(poseStack, PhoenixFlames.type(PhoenixFlames.EMBER), (pose, vc) ->
						PhoenixFlames.sparks(vc, pose, model, mats, time, 34, 0.9F, 0.12F * PhoenixModels.FULL_K * Math.max(0.3F, scale), rel(pose, cam)));
			}
			// lueur douce autour du corps et sur chaque masse de feu des ailes : visible de nuit, à distance
			float halo = glowAlpha(light) * 0.6F;
			float wingHalo = glowAlpha(light) * 0.3F;
			Integer bodyId = model.index.get("body");
			if (bodyId != null) {
				Vector3f c = mats[bodyId].transformPosition(new Vector3f(0, 21, 0));
				glows.submitCustomGeometry(poseStack, PhoenixFlames.type(PhoenixFlames.GLOW), (pose, vc) -> {
					Quaternionf rc = rel(pose, cam);
					PhoenixFlames.glow(vc, pose, c, 3.4F * PhoenixModels.FULL_K * scale, halo + 0.05F * Mth.sin(time * 0.2F), 0xFFFFFF, rc, time * 0.01F);
					Vector3f a = new Vector3f(), b = new Vector3f();
					int i = 0;
					for (BbModel.Feather f : model.feathers) {
						if (f.kind() != 'm' || BbModel.tiny(mats[f.bone()])) continue;
						mats[f.bone()].transformPosition(a.set(f.bx(), f.by(), f.bz()));
						mats[f.bone()].transformPosition(b.set(f.tx(), f.ty(), f.tz()));
						float flick = 0.85F + 0.15F * Mth.sin(time * 0.35F + i * 1.7F);
						PhoenixFlames.glow(vc, pose, a.add(b).mul(0.5F), 1.6F * PhoenixModels.FULL_K * scale, wingHalo * flick, 0xFFFFFF, rc, time * 0.01F + i);
						i++;
					}
				});
			}
		}

		// ---------------------------------------------------------------- transformation, régénération
		transformFx(poseStack, flames, glows, v, parent, bodyM, time, cam);
		if (v.regen > 0.01F && lod < 2) {
			Vector3f c = zone(v, parent, bodyM);
			Vector3f up = new Vector3f(0, -1, 0);
			float a = v.regen;
			flames.submitCustomGeometry(poseStack, PhoenixFlames.type(PhoenixFlames.FLAME), (pose, vc) ->
					PhoenixFlames.burst(vc, pose, c, 0.28F, 14, 0.6F * a, 0.3F * a, time, 0.95F * a, 77, up));
			glows.submitCustomGeometry(poseStack, PhoenixFlames.type(PhoenixFlames.GLOW), (pose, vc) ->
					PhoenixFlames.glow(vc, pose, c, 1.1F * a, 0.5F * a, 0xFFFFFF, rel(pose, cam), time * 0.03F));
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

	/** Passe émissive : 0,15 en plein jour, jusqu à 0,7 dans le noir complet (lumière du bloc / du ciel et heure). */
	/** Couleur de la couche émissive additive (comme les yeux des araignées) : gris d intensité a. */
	static int gray(float a) {
		int v = Math.max(0, Math.min(255, (int) (a * 200.0F)));
		return 0xFF000000 | v << 16 | v << 8 | v;
	}

	static float glowAlpha(int light) {
		Minecraft mc = Minecraft.getInstance();
		int block = (light & 0xFFFF) >> 4, sky = (light >> 20) & 15;
		// assombrissement du ciel (0 en plein jour, 11 la nuit) : la lumière du ciel ne compte plus la nuit
		float day = mc.level == null ? 1.0F : 1.0F - Math.min(11, mc.level.getSkyDarken()) / 11.0F;
		float b = Math.max(block, sky * day) / 15.0F;
		return 0.15F + 0.55F * (1.0F - b);
	}

	/** Rotation « face caméra » exprimée dans le repère du joueur (pour les lueurs). */
	static Quaternionf rel(PoseStack.Pose pose, Quaternionf cam) {
		Quaternionf r = pose.pose().getNormalizedRotation(new Quaternionf());
		return r.conjugate().mul(cam);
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

	/** Effets de transformation (repère du joueur). */
	private static void transformFx(PoseStack ps, OrderedSubmitNodeCollector flames, OrderedSubmitNodeCollector glows, PhoenixView v,
			PlayerModel parent, Matrix4f bodyM, float time, Quaternionf cam) {
		if (v.progress >= 1.0F) {
			return;
		}
		Vector3f up = new Vector3f(0, -1, 0);
		Vector3f center = bodyM.transformPosition(new Vector3f(0, 18, 0));
		if (v.prev == PhoenixAnim.HUMAN && v.form == PhoenixAnim.HYBRID || v.prev == PhoenixAnim.HYBRID && v.form == PhoenixAnim.HUMAN) {
			boolean grow = v.form == PhoenixAnim.HYBRID;
			float t = grow ? v.progress * 2.0F : v.progress * 1.5F;
			// flammes qui s'enroulent autour des bras, puis des épaules (là où les ailes poussent)
			float a = grow ? sm(t / 0.25F) * (1.0F - sm((t - 1.35F) / 0.4F)) : pulse(t, 0.5F, 1.5F);
			if (a > 0.01F) {
				Matrix4f rArm = partMatrix(parent.rightArm), lArm = partMatrix(parent.leftArm);
				flames.submitCustomGeometry(ps, PhoenixFlames.type(PhoenixFlames.FLAME), (pose, vc) -> {
					for (int side = 0; side < 2; side++) {
						Matrix4f am = side == 0 ? rArm : lArm;
						float sx = side == 0 ? 6.0F : -6.0F;
						for (int i = 0; i < 5; i++) {
							Vector3f p = am.transformPosition(new Vector3f(sx, 22.0F - i * 2.4F, 0.0F));
							Vector3f out = bodyM.transformDirection(new Vector3f(side == 0 ? 1 : -1, 0.6F, 0.3F)).normalize();
							FlameMesh.tongue(vc, pose, p, out, (0.45F + 0.1F * i) * a, 0.28F * a, time * 2.6F, i + side * 9, 0.28F,
									FlameMesh.argb(0.95F * a, 0x9CEEFF), 4);
						}
					}
				});
				// le feu s'enroule en spirale le long des bras, des mains vers les épaules (là où les ailes vont naître)
				flames.submitCustomGeometry(ps, PhoenixFlames.type(PhoenixFlames.TRAIL), (pose, vc) -> {
					for (int side = 0; side < 2; side++) {
						Matrix4f am = side == 0 ? rArm : lArm;
						float sx = side == 0 ? 6.0F : -6.0F;
						Vector3f hand = am.transformPosition(new Vector3f(sx, 12.5F, 0.0F));
						for (int k = 0; k < 2; k++) {
							FlameMesh.spiral(vc, pose, hand, -0.8F * a, 0.2F, 0.3F, 2.2F, k * Mth.PI + side, 0.24F * a, time,
									FlameMesh.argb(a, 0x9CEEFF), 24);
						}
					}
				});
				glows.submitCustomGeometry(ps, PhoenixFlames.type(PhoenixFlames.GLOW), (pose, vc) -> {
					Quaternionf rc = rel(pose, cam);
					for (int side = 0; side < 2; side++) {
						Matrix4f am = side == 0 ? rArm : lArm;
						Vector3f c = am.transformPosition(new Vector3f(side == 0 ? 6.0F : -6.0F, 17.0F, 0.0F));
						PhoenixFlames.glow(vc, pose, c, 0.9F * a, 0.3F * a, 0xFFFFFF, rc, time * 0.03F + side);
					}
				});
			}
			// éclair de lumière quand les ailes se déploient d'un coup
			float flash = grow ? pulse(t, 1.3F, 1.85F) : pulse(t, 0.9F, 1.4F);
			if (flash > 0.01F) {
				Vector3f fc = bodyM.transformPosition(new Vector3f(0, 18, 3));
				glows.submitCustomGeometry(ps, PhoenixFlames.type(PhoenixFlames.GLOW), (pose, vc) ->
						PhoenixFlames.glow(vc, pose, fc, 3.2F * flash, 0.4F * flash, 0xFFFFFF, rel(pose, cam), time * 0.02F));
			}
			// onde de flammes au déploiement violent
			float wave = grow ? (t - 1.45F) / 0.5F : -1.0F;
			if (wave > 0.0F && wave < 1.0F) {
				Vector3f feet = new Vector3f(0, 1.45F, 0);
				float r = 0.5F + 3.2F * sm(wave);
				float al = 1.0F - wave;
				flames.submitCustomGeometry(ps, PhoenixFlames.type(PhoenixFlames.RING), (pose, vc) ->
						FlameMesh.ring(vc, pose, feet, up, r * 0.55F, r, FlameMesh.argb(0.85F * al, 0xFFFFFF), 40, time * 0.05F, 0.12F, time));
				flames.submitCustomGeometry(ps, PhoenixFlames.type(PhoenixFlames.FLAME), (pose, vc) ->
						PhoenixFlames.burst(vc, pose, center, 0.4F + 0.6F * wave, 14, 0.9F * al, 0.4F * al, time, 0.9F * al, 31, up));
			}
			return;
		}
		// vers / depuis le phénix complet : aura, cocon de flammes, explosion
		boolean toFull = v.form == PhoenixAnim.PHOENIX;
		float t = toFull ? v.progress * 3.0F : v.progress * 2.0F;
		float aura = toFull ? sm(t / 0.9F) * (1.0F - sm((t - 2.4F) / 0.4F)) : pulse(t, 0.0F, 1.8F);
		float cocoon = toFull ? pulse(t, 0.8F, 1.9F) : pulse(t, 0.6F, 1.7F);
		float blast = toFull ? (t - 2.15F) / 0.6F : -1.0F;
		// le cocon enveloppe le grand oiseau : il part du corps du joueur et grandit jusqu'à la taille de l'oiseau (ou
		// l'inverse au retour) ; K = rapport à l'ancien oiseau de 0,85
		float grow = toFull ? sm((t - 0.3F) / 1.2F) : 1.0F - sm((t - 0.6F) / 1.1F);
		float k = Mth.lerp(grow, 1.0F, PhoenixModels.FULL_K);
		Vector3f c = new Vector3f(center).lerp(new Vector3f(0, 1.5F - 1.1F * PhoenixModels.FULL_K, 0), grow);
		if (aura > 0.01F) {
			flames.submitCustomGeometry(ps, PhoenixFlames.type(PhoenixFlames.FLAME), (pose, vc) ->
					PhoenixFlames.burst(vc, pose, c, (0.45F + 0.3F * aura) * k, 16, 0.7F * aura * k, 0.32F * aura * k, time, 0.8F * aura, 5, up));
		}
		if (cocoon > 0.01F) {
			flames.submitCustomGeometry(ps, PhoenixFlames.type(PhoenixFlames.FLAME), (pose, vc) ->
					PhoenixFlames.burst(vc, pose, c, 0.35F * k, 28, 1.1F * cocoon * k, 0.6F * cocoon * k, time, cocoon, 13, up));
			flames.submitCustomGeometry(ps, PhoenixFlames.type(PhoenixFlames.CORE), (pose, vc) ->
					FlameMesh.shell(vc, pose, c, 0.95F * cocoon * k, FlameMesh.argb(0.75F * cocoon, 0xFFFFFF), 12, 8, time * 2.0F, 0.04F, 0.14F));
			glows.submitCustomGeometry(ps, PhoenixFlames.type(PhoenixFlames.GLOW), (pose, vc) ->
					PhoenixFlames.glow(vc, pose, c, 3.6F * cocoon * k, 0.7F * cocoon, 0xFFFFFF, rel(pose, cam), time * 0.02F));
		}
		if (blast > 0.0F && blast < 1.0F) {
			float al = 1.0F - blast;
			float r = (0.8F + 5.0F * sm(blast)) * k;
			Vector3f ground = new Vector3f(0, 1.45F, 0);
			flames.submitCustomGeometry(ps, PhoenixFlames.type(PhoenixFlames.RING), (pose, vc) ->
					FlameMesh.ring(vc, pose, ground, up, r * 0.6F, r, FlameMesh.argb(0.9F * al, 0xFFFFFF), 48, time * 0.04F, 0.15F, time));
			flames.submitCustomGeometry(ps, PhoenixFlames.type(PhoenixFlames.FLAME), (pose, vc) ->
					PhoenixFlames.burst(vc, pose, c, (0.6F + 1.4F * blast) * k, 22, 1.6F * al * k, 0.6F * al * k, time, 0.95F * al, 41, up));
			glows.submitCustomGeometry(ps, PhoenixFlames.type(PhoenixFlames.GLOW_GOLD), (pose, vc) ->
					PhoenixFlames.glow(vc, pose, c, 5.0F * al * k, 0.55F * al, 0xFFFFFF, rel(pose, cam), time * 0.02F));
		}
	}
}
