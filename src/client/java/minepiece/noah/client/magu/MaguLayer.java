package minepiece.noah.client.magu;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import minepiece.noah.MinePiece;
import minepiece.noah.ability.LogiaBody;
import minepiece.noah.ability.magu.MaguFxPayload;
import minepiece.noah.ability.magu.MaguState;
import minepiece.noah.client.gura.GuraMesh;
import minepiece.noah.client.mera.FlameMesh;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Magu Magu no Mi sur le corps du joueur (3e personne, et vue des autres joueurs) :
 *  - les bras transformés (MagmaLimb : chair pliée au coude, fissures, bras de magma qui grandit) ;
 *  - les modèles tenus : poing géant du Dai Funka, tête de chien de l'Inugami Guren, main du Meigo, poings du Ryusei ;
 *  - le passif Logia, d'après l'image d'Akainu envoyée par le joueur (tools/magu/reference/logia_akainu_joueur.png) :
 *    quand un coup traverse le corps, le haut du corps devient du magma rouge-orangé lumineux, le trou est un creux
 *    sombre cerclé de jaune vif, de grandes flammes jaune-orangé montent des épaules et des flancs, une lueur rouge
 *    chaude l'entoure ; de la lave coule depuis le trou et goutte, puis tout refroidit en croûte et s'efface
 *    (MaguFx.lava garde l'ouverture après sa fermeture).
 * En 1re personne, submitFirstPerson dessine la même chose sur le bras affiché.
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public class MaguLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	/** Lave du passif Logia (MaguFx.lava, sans les bras transformés) : par entrée [partie, x, y, rayon, âge, sens, ouverture]. */
	public static final RenderStateDataKey<float[]> LAVA = RenderStateDataKey.create(() -> "minepiece magu lava");
	private final AvatarRenderer renderer;

	public MaguLayer(AvatarRenderer renderer) {
		super(renderer);
		this.renderer = renderer;
	}

	@Override
	public void submit(PoseStack ps, SubmitNodeCollector col, int light, AvatarRenderState state, float yRot, float xRot) {
		if (state.isInvisible) {
			return;
		}
		MaguAnim.View v = state.getData(MaguAnim.KEY);
		float time = state.ageInTicks / 20.0F;
		PlayerModel model = this.getParentModel();
		boolean slim = state.skin != null && state.skin.model() == PlayerModelType.SLIM;
		if (v != null) {
			Identifier skin = renderer.getTextureLocation(state);
			if (v.rigR) {
				MagmaLimb.arm(ps, col, model.rightArm, true, slim, skin, state.showRightSleeve, light, v.armR, v.lowerOnly, v.swellR, v.heatR, v.elbowR,
						time, hand(v, true, false, light, time), elbow(v, true, light, time));
				anchor(ps, model.rightArm, v.id, true, slim);
			}
			if (v.rigL) {
				MagmaLimb.arm(ps, col, model.leftArm, false, slim, skin, state.showLeftSleeve, light, v.armL, false, v.swellL, v.heatL, v.elbowL,
						time, hand(v, false, false, light, time), elbow(v, false, light, time));
				anchor(ps, model.leftArm, v.id, false, slim);
			}
		}
		float[] lava = state.getData(LAVA);
		if (lava != null) {
			logiaLava(ps, col, model, lava, slim, light, time);
		}
	}

	/** Relève la position monde de la main (particules attachées au bras), pour le joueur id. */
	private static void anchor(PoseStack ps, ModelPart arm, int id, boolean right, boolean slim) {
		ps.pushPose();
		arm.translateAndRotate(ps);
		MagmaLimb.ArmBox b = MagmaLimb.box(right, slim);
		Vector3f p = ps.last().pose().transformPosition(new Vector3f(b.cx() / 16.0F, MagmaLimb.HAND_Y / 16.0F, 0));
		ps.popPose();
		Vec3 cam = Minecraft.getInstance().gameRenderer.mainCamera().position();
		MaguFx.anchor(id, right, cam.add(p.x, p.y, p.z));
	}

	// ------------------------------------------------------------------ modèles tenus

	/**
	 * Ce qui est tenu au bout de la main. Repère : Blockbench (Y haut, -Z avant) orienté le long de l'avant-bras, à la
	 * main. firstPerson : réduit pour ne pas masquer la vue.
	 */
	static MagmaLimb.HandAttachment hand(MaguAnim.View v, boolean right, boolean firstPerson, int light, float time) {
		float fist = right ? v.fistR : v.fistL;
		float form = right ? v.fistFormR : v.fistFormL;
		float k = firstPerson ? 0.34F : 1.0F;
		if (fist > 0.01F && !(v.kind == MaguState.DAI_FUNKA && MaguFx.launched(v.id, MaguFxPayload.OBJ_FIST))) {
			boolean ryusei = v.kind == MaguState.RYUSEI;
			return (ps, c) -> {
				// poing géant : il enveloppe la main, le poignet de magma remonte sur l'avant-bras
				// ≈ 3,4 blocs de large armé (le poing en vol part de cette taille et grandit jusqu'à ≈ 6 blocs)
				float s = (ryusei ? 0.42F : 0.85F) * fist * k;
				float tr = v.tremble * 6.0F;
				ps.rotate(Axis.ZP.rotationDegrees(Mth.sin(v.t * 2.3F) * tr));
				// le poignet du modèle (vers +Z) recouvre la main et remonte jusqu'au coude : le magma sort du bras
				ps.translate(0, 0, -(38.0F * s + v.fistPush) / 16.0F);
				ps.scale(s, s, s);
				MaguModel m = MaguModel.get(MaguModel.FIST);
				MaguModel.Pose pose = m.pose().anim("form", Math.max(0, form), 1.0F).anim("idle", time, 1.0F);
				if (firstPerson) pose.hide("drips");
				m.draw(ps, c, pose, light, 0xFFFFFFFF, (right ? v.heatR : v.heatL) * 0.9F, time);
			};
		}
		if (right && v.hound > 0.01F && !MaguFx.launched(v.id, MaguFxPayload.OBJ_HOUND)) {
			return (ps, c) -> {
				float s = 0.8F * v.hound * k;   // la tête émerge du magma du bras et grossit jusqu'à sa taille de départ
				float tr = v.tremble * 8.0F;
				ps.rotate(Axis.YP.rotationDegrees(Mth.sin(v.t * 1.9F) * tr));
				ps.translate(0, 0, -(24.0F * s) / 16.0F);
				ps.scale(s, s, s);
				MaguModel m = MaguModel.get(MaguModel.HOUND);
				MaguModel.Pose pose = m.pose().hide("magma_neck").anim("form", v.hound * 0.3F, 1.0F).anim("jaw_open", v.jaw * 0.4F, 1.0F);
				m.draw(ps, c, pose, light, 0xFFFFFFFF, 1.5F + 0.4F * v.hound, time);
			};
		}
		return null;
	}

	/** Meigo : la main et l'avant-bras de magma partent du coude (repère de la partie : Y vers la main). */
	static MagmaLimb.HandAttachment elbow(MaguAnim.View v, boolean right, int light, float time) {
		if (!right || v.meigo <= 0.01F) {
			return null;
		}
		return (ps, c) -> {
			float s = (0.55F + 0.55F * v.meigo) * 1.05F;
			float tr = v.tremble * 0.6F;
			ps.translate(Mth.sin(v.t * 9.1F) * tr / 16.0F, 0, Mth.cos(v.t * 8.3F) * tr / 16.0F);
			ps.scale(-1, -1, 1);   // repère Blockbench : -Y vers la main
			ps.scale(s, s, s);
			MaguModel m = MaguModel.get(MaguModel.MEIGO);
			MaguModel.Pose pose = m.pose().anim("clench", v.clench * 0.15F, 1.0F).anim("pulse", time, 1.0F);
			m.draw(ps, c, pose, light, 0xFFFFFFFF, v.heatR * (0.6F + 0.4F * v.meigo) + v.flash, time);
		};
	}

	// ------------------------------------------------------------------ 1re personne

	/** Appelé à la fin du rendu d'une main (AvatarRenderer.renderRightHand / renderLeftHand), repère de la vue. */
	public static void submitFirstPerson(PoseStack ps, SubmitNodeCollector collector, ModelPart arm, boolean right, int light) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		MaguAnim.View v = MaguAnim.of(mc.player, partial);
		if (v == null || (right ? !v.rigR : !v.rigL)) {
			return;
		}
		boolean slim = mc.player.getSkin().model() == PlayerModelType.SLIM;
		float time = (mc.player.tickCount + partial) / 20.0F;
		MagmaLimb.firstPerson(ps, collector, arm, right, slim, light, right ? v.armR : v.armL, v.lowerOnly, right ? v.swellR : v.swellL,
				right ? v.heatR : v.heatL, time, hand(v, right, true, light, time), elbow(v, right, light, time));
	}


	// ------------------------------------------------------------------ passif Logia : le corps traversé redevient lave

	/**
	 * Ouvertures de l'élément magma. Pendant l'ouverture (LogiaBodyLayer découpe le trou dans la peau), le trou est un
	 * creux sombre cerclé de jaune vif des deux côtés (holeCore, holeRim) ; tout le haut du corps passe en magma, avec ses
	 * flammes et sa lueur (magmaBody) ; des coulées descendent depuis le trou et gouttent au bord ; une fois le trou
	 * refermé, le magma s'assombrit en croûte, les flammes s'éteignent, puis tout s'efface. Côté sortie du coup, les
	 * coulées sont plus abondantes.
	 */
	private void logiaLava(PoseStack ps, SubmitNodeCollector col, PlayerModel model, float[] hs, boolean slim, int light, float time) {
		float[] hang = new float[hs.length / 7 * 3 * 8];
		int[] nh = {0};
		float vDown = 0.5F - LavaMesh.scroll(time, 0.18F);   // repère de la partie : Y vers le bas
		List<Lava> all = new ArrayList<>();
		float skin = 0.0F, flame = 0.0F, warm = 0.0F;
		for (int i = 0; i + 6 < hs.length; i += 7) {
			int part = (int) hs[i];
			ModelPart mp = switch (part) {
				case LogiaBody.PART_HEAD -> model.head;
				case LogiaBody.PART_BODY -> model.body;
				case LogiaBody.PART_RIGHT_ARM -> model.rightArm;
				case LogiaBody.PART_LEFT_ARM -> model.leftArm;
				case LogiaBody.PART_RIGHT_LEG -> model.rightLeg;
				default -> model.leftLeg;
			};
			float[] box = partBox(part, slim);
			float w = box[3], h = box[4];
			float dx = Mth.clamp(hs[i + 1], -(w * 0.5F - 0.95F), w * 0.5F - 0.95F);
			Lava l = new Lava();
			l.fx0 = box[0];
			l.fx1 = box[0] + w;
			l.fy0 = box[1];
			l.fy1 = box[1] + h;
			l.z0 = box[2];
			l.z1 = box[2] + box[5];
			l.hx = box[0] + w * 0.5F + dx;
			l.hy = box[1] + h * 0.5F + hs[i + 2];
			l.r = Math.max(0.7F, Math.min(hs[i + 3], Math.min(w * 0.5F - Math.abs(dx) - 0.45F, h * 0.5F - Math.abs(hs[i + 2]) - 0.45F)));
			l.age = hs[i + 4];
			l.back = hs[i + 5] > 0.5F;
			l.open = hs[i + 6];
			l.seed = Math.abs(Math.round(hs[i + 1] * 37 + hs[i + 2] * 91) + part * 313);
			l.leg = part >= LogiaBody.PART_RIGHT_LEG;
			l.hot = l.age < LogiaBody.TICKS - 3 ? 1.0F : 1.0F - MaguAnim.sm((l.age - (LogiaBody.TICKS - 3)) / (MaguFx.COOL * 0.7F));
			l.fade = 1.0F - MaguAnim.sm((l.age - (LogiaBody.TICKS + MaguFx.COOL - 18)) / 18.0F);
			if (l.fade <= 0.01F) continue;
			l.part = part;
			all.add(l);
			// le haut du corps devient magma (image d'Akainu envoyée par le joueur) : il s'embrase en 4 ticks, reste rouge
			// tant que le trou est ouvert, puis refroidit (s'assombrit) et s'efface ; les flammes meurent avec la chaleur
			float ramp = MaguAnim.sm(l.age / 4.0F);
			skin = Math.max(skin, ramp * l.fade);
			flame = Math.max(flame, ramp * l.fade * l.hot);
			warm = Math.max(warm, l.hot);
			ps.pushPose();
			mp.translateAndRotate(ps);
			// trou de magma : creux sombre cerclé de jaune vif, des deux côtés
			if (l.open > 0.03F) {
				col.submitCustomGeometry(ps, RenderTypes.entityTranslucent(WHITE), (p, vc) -> holeCore(vc, p, l));
				col.submitCustomGeometry(ps, RenderTypes.eyes(WHITE), (p, vc) -> holeRim(vc, p, l));
			}
			// coulées de lave qui descendent depuis le trou (relief)
			int tint = GuraMesh.argb(l.fade, MagmaParticles.lerpColor(0xFFFFFF, 0x46302A, 1.0F - l.hot));
			int lit = mixLight(light, l.hot);
			col.submitCustomGeometry(ps, RenderTypes.entityTranslucent(LavaMesh.FLOW), (p, vc) -> relief(vc, p, l, time, vDown, tint, lit));
			if (l.hot * l.fade > 0.02F) {
				int g = MaguModel.grey(Math.min(1.0F, l.hot * l.fade * (0.6F + 0.4F * l.open)));
				col.submitCustomGeometry(ps, RenderTypes.eyes(LavaMesh.HOT), (p, vc) -> relief(vc, p, l, time, vDown * 1.3F, g, LavaMesh.FULL));
			}
			// les coulées arrivées au bord de la partie gouttent (gouttes alignées sur la gravité, dessinées ensuite)
			if (!l.leg && l.hot > 0.2F) {
				for (int face = 0; face < 2; face++) {
					boolean exit = (face == 1) == l.back;
					int ns = exit ? 3 : 2;
					for (int s = 0; s < ns; s++) {
						float[] st = stream(l, face, s, ns, exit);
						if (st == null || st[4] < 0.97F) continue;
						Vector3f a = ps.last().pose().transformPosition(new Vector3f(st[0] / 16.0F, l.fy1 / 16.0F, st[2] / 16.0F));
						int k = nh[0];
						if (k + 8 > hang.length) break;
						float ph = time / (1.1F + 0.25F * s) + l.seed * 0.17F + s * 0.31F + face * 0.5F;
						hang[k] = a.x;
						hang[k + 1] = a.y;
						hang[k + 2] = a.z;
						hang[k + 3] = 0.055F;
						hang[k + 4] = 0.2F + 0.05F * s;
						hang[k + 5] = ph - (float) Math.floor(ph);
						hang[k + 6] = Math.min(l.hot * 1.5F, 1.0F) * l.fade;
						hang[k + 7] = s * 0.21F;
						nh[0] = k + 8;
					}
				}
			}
			ps.popPose();
		}
		if (nh[0] > 0) {
			int count = nh[0];
			float v0 = LavaMesh.scroll(time, 0.55F);
			ps.pushPose();
			ps.setIdentity();
			col.submitCustomGeometry(ps, RenderTypes.entityTranslucent(LavaMesh.FLOW), (p, vc) -> {
				for (int k = 0; k < count; k += 8) {
					LavaMesh.drip(vc, p, hang[k], hang[k + 1], hang[k + 2], hang[k + 3], hang[k + 4], hang[k + 5], hang[k + 6], hang[k + 7], v0, 0xFFFFFFFF);
				}
			});
			col.submitCustomGeometry(ps, RenderTypes.eyes(LavaMesh.HOT), (p, vc) -> {
				for (int k = 0; k < count; k += 8) {
					LavaMesh.drip(vc, p, hang[k], hang[k + 1], hang[k + 2], hang[k + 3], hang[k + 4], hang[k + 5], hang[k + 6], hang[k + 7], v0 * 0.7F,
							MaguModel.grey(0.8F * hang[k + 6]));
				}
			});
			ps.popPose();
		}
		if (skin > 0.01F) {
			magmaBody(ps, col, model, slim, all, skin, flame, warm, light, time, vDown);
		}
	}

	// ------------------------------------------------------------------ corps de magma (référence : Akainu, image du joueur)

	private static final Identifier WHITE = MinePiece.id("textures/fx/magu/white.png");
	private static final int[] UPPER = {LogiaBody.PART_BODY, LogiaBody.PART_RIGHT_ARM, LogiaBody.PART_LEFT_ARM};

	/**
	 * Le haut du corps en magma : torse et bras recouverts de lave rouge-orangé lumineuse (lava_flow qui coule, filets
	 * jaunes en passe additive), percée là où les trous sont ouverts ; grandes flammes jaune-orangé qui montent des épaules
	 * et des flancs ; lueur rouge chaude tout autour. skin : présence du magma, flame : force du feu, warm : chaleur (1 en
	 * fusion, 0 refroidi : la lave s'assombrit en croûte).
	 */
	private void magmaBody(PoseStack ps, SubmitNodeCollector col, PlayerModel model, boolean slim, List<Lava> holes, float skin, float flame,
			float warm, int light, float time, float vDown) {
		int tint = GuraMesh.argb(0.95F * skin, MagmaParticles.lerpColor(0xFFE6DC, 0x3A2420, 1.0F - warm));
		int lit = mixLight(light, warm);
		int hot = MaguModel.grey(Math.min(1.0F, skin * warm * 0.9F));
		for (int id : UPPER) {
			ModelPart mp = id == LogiaBody.PART_BODY ? model.body : id == LogiaBody.PART_RIGHT_ARM ? model.rightArm : model.leftArm;
			if (!mp.visible) continue;
			float[] box = partBox(id, slim);
			List<Lava> mine = new ArrayList<>();
			for (Lava l : holes) {
				if (l.part == id) mine.add(l);
			}
			ps.pushPose();
			mp.translateAndRotate(ps);
			col.submitCustomGeometry(ps, RenderTypes.entityTranslucent(LavaMesh.FLOW), (p, vc) -> skinBox(vc, p, box, mine, vDown, tint, lit));
			if (skin * warm > 0.03F) {
				col.submitCustomGeometry(ps, RenderTypes.eyes(LavaMesh.HOT), (p, vc) -> skinBox(vc, p, box, mine, vDown * 1.4F, hot, LavaMesh.FULL));
			}
			ps.popPose();
		}
		// flammes et lueur : positions dans le repère du torse, dessinées ensuite dans le repère caméra (flammes vers le haut)
		if (flame < 0.03F || !model.body.visible) {
			return;
		}
		// x de la droite du joueur (-) vers sa gauche (+), y vers le bas depuis le haut du torse, en pixels
		float[][] spots = {
				{-6.0F, -0.4F, 0, 1.0F}, {6.0F, -0.4F, 0, 1.0F}, {-4.2F, -0.6F, 0.6F, 0.85F}, {4.2F, -0.6F, -0.6F, 0.85F},   // épaules
				{-8.4F, 3.5F, 0, 0.7F}, {8.4F, 3.5F, 0, 0.7F}, {-8.4F, 7.5F, 0.4F, 0.55F}, {8.4F, 7.5F, -0.4F, 0.55F},       // flancs
				{-4.6F, 9.0F, 0, 0.45F}, {4.6F, 9.0F, 0, 0.45F}};
		float[][] at = new float[spots.length][3];
		ps.pushPose();
		model.body.translateAndRotate(ps);
		Matrix4f m = new Matrix4f(ps.last().pose());
		Vector3f c = m.transformPosition(new Vector3f(0, 6.0F / 16.0F, 0));
		for (int i = 0; i < spots.length; i++) {
			Vector3f q = m.transformPosition(new Vector3f(spots[i][0] / 16.0F, spots[i][1] / 16.0F, spots[i][2] / 16.0F));
			at[i][0] = q.x;
			at[i][1] = q.y;
			at[i][2] = q.z;
		}
		ps.popPose();
		float scale = Math.max(0.3F, (float) Math.sqrt(m.m00() * m.m00() + m.m01() * m.m01() + m.m02() * m.m02()));
		ps.pushPose();
		ps.setIdentity();
		Vector3f up = new Vector3f(0, 1, 0);
		col.submitCustomGeometry(ps, FlameMesh.type(FlameMesh.SHEET), (p, vc) -> {
			for (int i = 0; i < spots.length; i++) {
				float h = FlameMesh.hash(i * 37 + 11);
				float flick = 0.8F + 0.2F * Mth.sin(time * (8.0F + h * 6.0F) + i * 2.1F);
				float len = (0.8F + 0.6F * h) * spots[i][3] * flame * flick * scale;
				if (len < 0.05F) continue;
				int frame = (int) (time * 12.0F + i * 3);
				FlameMesh.sprite(vc, p, new Vector3f(at[i][0], at[i][1] - len * 0.15F, at[i][2]), up, len, len * 0.6F,
						FlameMesh.argb(Math.min(1.0F, flame * 1.3F), 0xFFFFFF), frame, (i & 1) == 0);
			}
		});
		// lueur rouge chaude autour du haut du corps
		Quaternionf cam = Minecraft.getInstance().gameRenderer.mainCamera().rotation();
		Vector3f right = cam.transform(new Vector3f(1, 0, 0)), upv = cam.transform(new Vector3f(0, 1, 0));
		col.submitCustomGeometry(ps, RenderTypes.eyes(MagmaParticles.GLOW_TEX), (p, vc) -> {
			MagmaParticles.quadAt(vc, p, right, upv, c.x, c.y, c.z, 0.95F * scale, 0, MagmaParticles.tint(0.5F * skin * (0.4F + 0.6F * warm), 0xFF3A12),
					0xF000F0, 0, 0, 1, 1);
			MagmaParticles.quadAt(vc, p, right, upv, c.x, c.y, c.z, 1.7F * scale, 0, MagmaParticles.tint(0.28F * skin * warm, 0xD01E08), 0xF000F0, 0, 0, 1, 1);
		});
		ps.popPose();
	}

	/**
	 * Couche de magma sur une partie (pixels du modèle, repère de la partie, Y vers le bas) : pavé gonflé juste au-dessus de
	 * la seconde couche de peau, texture de lave qui coule ; faces avant et arrière percées là où un trou est ouvert.
	 */
	private static void skinBox(VertexConsumer vc, PoseStack.Pose p, float[] box, List<Lava> holes, float v0, int color, int light) {
		final float g = 0.34F, px = 1.0F / 16.0F;
		float x0 = box[0] - g, y0 = box[1] - g, z0 = box[2] - g, x1 = box[0] + box[3] + g, y1 = box[1] + box[4] + g, z1 = box[2] + box[5] + g;
		// côtés, dessus, dessous : 1 texel de lave par pixel du modèle
		LavaMesh.quad(vc, p, color, light, -1, 0, 0, x0 * px, y0 * px, z1 * px, 0.1F, v0, x0 * px, y0 * px, z0 * px, 0.1F + (z1 - z0) / 32F, v0,
				x0 * px, y1 * px, z0 * px, 0.1F + (z1 - z0) / 32F, v0 + (y1 - y0) / 128F, x0 * px, y1 * px, z1 * px, 0.1F, v0 + (y1 - y0) / 128F);
		LavaMesh.quad(vc, p, color, light, 1, 0, 0, x1 * px, y0 * px, z0 * px, 0.6F, v0, x1 * px, y0 * px, z1 * px, 0.6F + (z1 - z0) / 32F, v0,
				x1 * px, y1 * px, z1 * px, 0.6F + (z1 - z0) / 32F, v0 + (y1 - y0) / 128F, x1 * px, y1 * px, z0 * px, 0.6F, v0 + (y1 - y0) / 128F);
		LavaMesh.quad(vc, p, color, light, 0, -1, 0, x0 * px, y0 * px, z0 * px, 0.0F, v0, x1 * px, y0 * px, z0 * px, (x1 - x0) / 32F, v0,
				x1 * px, y0 * px, z1 * px, (x1 - x0) / 32F, v0 + (z1 - z0) / 128F, x0 * px, y0 * px, z1 * px, 0.0F, v0 + (z1 - z0) / 128F);
		LavaMesh.quad(vc, p, color, light, 0, 1, 0, x0 * px, y1 * px, z1 * px, 0.3F, v0, x1 * px, y1 * px, z1 * px, 0.3F + (x1 - x0) / 32F, v0,
				x1 * px, y1 * px, z0 * px, 0.3F + (x1 - x0) / 32F, v0 + (z1 - z0) / 128F, x0 * px, y1 * px, z0 * px, 0.3F, v0 + (z1 - z0) / 128F);
		// avant / arrière : grille d'un demi-pixel, trouée par les ouvertures
		int gx = Math.round((x1 - x0) * 2), gy = Math.round((y1 - y0) * 2);
		for (int face = 0; face < 2; face++) {
			float z = face == 0 ? z0 : z1;
			float nz = face == 0 ? -1 : 1;
			float uo = face == 0 ? 0.0F : 0.45F;
			for (int j = 0; j < gy; j++) {
				float ya = y0 + (y1 - y0) * j / gy, yb = y0 + (y1 - y0) * (j + 1) / gy, yc = (ya + yb) * 0.5F;
				int start = -1;
				for (int i = 0; i <= gx; i++) {
					boolean keep = false;
					if (i < gx) {
						float xc = x0 + (x1 - x0) * (i + 0.5F) / gx;
						keep = !inHole(holes, xc, yc);
					}
					if (keep && start < 0) {
						start = i;
					} else if (!keep && start >= 0) {
						float xa = x0 + (x1 - x0) * start / gx, xb = x0 + (x1 - x0) * i / gx;
						float ua = uo + (xa - x0) / 32F, ub = uo + (xb - x0) / 32F, va = v0 + (ya - y0) / 128F, vb = v0 + (yb - y0) / 128F;
						if (face == 0) {
							LavaMesh.quad(vc, p, color, light, 0, 0, nz, xb * px, ya * px, z * px, ub, va, xa * px, ya * px, z * px, ua, va, xa * px, yb * px,
									z * px, ua, vb, xb * px, yb * px, z * px, ub, vb);
						} else {
							LavaMesh.quad(vc, p, color, light, 0, 0, nz, xa * px, ya * px, z * px, ua, va, xb * px, ya * px, z * px, ub, va, xb * px, yb * px,
									z * px, ub, vb, xa * px, yb * px, z * px, ua, vb);
						}
						start = -1;
					}
				}
			}
		}
	}

	private static boolean inHole(List<Lava> holes, float x, float y) {
		for (Lava l : holes) {
			float r = l.r * l.open;
			if (r <= 0.1F) continue;
			float dx = x - l.hx, dy = y - l.hy, rr = r + 0.35F;
			if (dx * dx + dy * dy < rr * rr) return true;
		}
		return false;
	}

	/** Creux du trou : disque sombre presque noir de chaque côté, juste en retrait de la surface (on ne voit plus au travers). */
	private static void holeCore(VertexConsumer vc, PoseStack.Pose p, Lava l) {
		float r = l.r * l.open;
		int c = GuraMesh.argb(0.93F * l.fade, MagmaParticles.lerpColor(0x1C0704, 0x2A0E08, l.hot));
		for (int face = 0; face < 2; face++) {
			float z = face == 0 ? l.z0 + 0.15F : l.z1 - 0.15F;
			disc(vc, p, l.hx, l.hy, z, 0.0F, r + 0.1F, c, face == 0 ? -1 : 1, 0x000000);
		}
	}

	/** Cercle jaune vif autour du trou (passe additive) : liseré presque blanc, puis halo orange qui s'étale sur le magma. */
	private static void holeRim(VertexConsumer vc, PoseStack.Pose p, Lava l) {
		float r = l.r * l.open;
		float k = l.fade * Math.min(1.0F, l.open * 2.0F) * (0.45F + 0.55F * l.hot);
		for (int face = 0; face < 2; face++) {
			float z = face == 0 ? l.z0 - 0.4F : l.z1 + 0.4F;
			int nz = face == 0 ? -1 : 1;
			disc(vc, p, l.hx, l.hy, z, r, r + 0.75F, MagmaParticles.tint(k, MagmaParticles.WHITE_HOT), nz, LavaMesh.FULL);
			disc(vc, p, l.hx, l.hy, z + nz * 0.02F, r + 0.6F, r + 1.6F, MagmaParticles.tint(0.85F * k, MagmaParticles.GOLD), nz, LavaMesh.FULL);
			disc(vc, p, l.hx, l.hy, z + nz * 0.04F, r + 1.4F, r + 2.6F, MagmaParticles.tint(0.45F * k, MagmaParticles.ORANGE), nz, LavaMesh.FULL);
		}
	}

	/** Anneau plat (r0 = 0 : disque) dans le plan z de la partie, en pixels. */
	private static void disc(VertexConsumer vc, PoseStack.Pose p, float cx, float cy, float z, float r0, float r1, int color, float nz, int light) {
		final int seg = 20;
		final float px = 1.0F / 16.0F;
		for (int i = 0; i < seg; i++) {
			float a0 = i * Mth.TWO_PI / seg, a1 = (i + 1) * Mth.TWO_PI / seg;
			float c0 = Mth.cos(a0), s0 = Mth.sin(a0), c1 = Mth.cos(a1), s1 = Mth.sin(a1);
			LavaMesh.quad(vc, p, color, light == 0 ? 0 : light, 0, 0, nz,
					(cx + c0 * r0) * px, (cy + s0 * r0) * px, z * px, 0.5F, 0.5F,
					(cx + c1 * r0) * px, (cy + s1 * r0) * px, z * px, 0.5F, 0.5F,
					(cx + c1 * r1) * px, (cy + s1 * r1) * px, z * px, 0.5F, 0.5F,
					(cx + c0 * r1) * px, (cy + s0 * r1) * px, z * px, 0.5F, 0.5F);
		}
	}

	/** Une ouverture de magma dans le repère de sa partie (pixels, Y vers le bas, avant vers -Z). */
	private static final class Lava {
		float fx0, fx1, fy0, fy1, z0, z1, hx, hy, r, age, open, hot, fade;
		boolean back, leg;
		int seed, part;

		/** Face avant (0) ou arrière (1) : plan juste au-dessus de la seconde couche de peau, et sens vers l'extérieur. */
		float faceZ(int face) {
			return face == 0 ? z0 - 0.3F : z1 + 0.3F;
		}

		float out(int face) {
			return face == 0 ? -1.0F : 1.0F;
		}
	}

	/** Lumière qui va de celle du monde (lave refroidie) à la pleine lumière (lave en fusion). */
	private static int mixLight(int light, float hot) {
		int block = light & 0xFFFF, sky = light >>> 16 & 0xFFFF;
		block = Math.round(block + (240 - block) * hot);
		sky = Math.round(sky + (240 - sky) * hot);
		return sky << 16 | block;
	}

	private static float hash(int seed, int i) {
		int x = seed * 0x27D4EB2D + i * 0x165667B1;
		x ^= x >>> 15;
		x *= 0x2C1B3C6D;
		x ^= x >>> 12;
		return (x & 0xFFFF) / 65535.0F;
	}

	/**
	 * Coulée s de la face : x, haut, z de la face, longueur actuelle, avancement (1 : arrivée au bord), largeur. null si
	 * elle n'a pas encore commencé.
	 */
	private static float[] stream(Lava l, int face, int s, int ns, boolean exit) {
		float off = (s - (ns - 1) * 0.5F) * l.r * 0.8F + (hash(l.seed + face * 7, s) - 0.5F) * 0.6F;
		float sx = Mth.clamp(l.hx + off, l.fx0 + 0.7F, l.fx1 - 0.7F);
		float sy = l.hy + l.r * 0.35F;
		float maxL = l.fy1 - 0.25F - sy;
		if (maxL < 0.4F) return null;
		// la coulée du milieu va jusqu'au bord, les autres s'arrêtent avant (côté entrée : plus courtes)
		float reach = s == ns / 2 ? 1.0F : 0.45F + 0.4F * hash(l.seed + face * 13, s + 3);
		if (!exit) reach *= 0.75F;
		float t = Math.min(1.0F, Math.max(0.0F, l.age - 1.5F - s * 1.5F) / 26.0F);
		float flow = 1.0F - (1.0F - t) * (1.0F - t);
		float len = maxL * reach * flow;
		if (len < 0.25F) return null;
		return new float[] {sx, sy, l.faceZ(face), len, reach * flow, 0.8F + 0.5F * hash(l.seed + face * 3, s + 9)};
	}

	/** Lave en relief (repère de la partie, pixels -> blocs) : coulées qui descendent depuis le trou. */
	private static void relief(VertexConsumer vc, PoseStack.Pose p, Lava l, float time, float v0, int color, int light) {
		final float px = 1.0F / 16.0F;
		final float tex = 2.2F;   // texels de lave par pixel du modèle / 1,5
		// (le trou lui-même est un creux sombre cerclé de jaune : holeCore / holeRim ; plus de lave qui bout dedans)
		// coulées : un filet qui descend le long de la face, plus épais au bout (le front de la coulée)
		for (int face = 0; face < 2; face++) {
			boolean exit = (face == 1) == l.back;
			int ns = exit ? 3 : 2;
			float o = l.out(face);
			for (int s = 0; s < ns; s++) {
				float[] st = stream(l, face, s, ns, exit);
				if (st == null) continue;
				float sx = st[0], sy = st[1], zf = st[2], len = st[3], ww = st[5];
				float th = 0.5F;
				float za = o < 0 ? zf - th : zf - 0.15F, zb = o < 0 ? zf + 0.15F : zf + th;
				// deux tronçons légèrement décalés : le filet serpente
				float wig = (hash(l.seed + face, s + 21) - 0.5F) * 0.5F;
				float mid = sy + len * 0.5F;
				LavaMesh.box(vc, p, (sx - ww * 0.5F) * px, sy * px, za * px, (sx + ww * 0.5F) * px, mid * px, zb * px, s * 0.23F, v0, tex, color, light);
				LavaMesh.box(vc, p, (sx + wig - ww * 0.42F) * px, (mid - 0.1F) * px, za * px, (sx + wig + ww * 0.42F) * px, (sy + len) * px, zb * px,
						s * 0.23F + 0.11F, v0, tex, color, light);
				// front de la coulée : une boule de lave qui gonfle en avançant
				float hw = ww * 0.75F, hy = sy + len;
				float zha = o < 0 ? zf - th * 1.7F : zf - 0.15F, zhb = o < 0 ? zf + 0.15F : zf + th * 1.7F;
				LavaMesh.box(vc, p, (sx + wig - hw) * px, (hy - 0.5F) * px, zha * px, (sx + wig + hw) * px, (hy + 0.8F) * px, zhb * px, 0.6F + s * 0.1F, v0,
						tex, color, light);
			}
		}
	}

	/** Pavé d'une partie (x0, y0, z0, w, h, d) en pixels du modèle, comme LogiaBodyLayer. */
	private static float[] partBox(int id, boolean slim) {
		float aw = slim ? 3 : 4;
		return switch (id) {
			case LogiaBody.PART_HEAD -> new float[] {-4, -8, -4, 8, 8, 8};
			case LogiaBody.PART_BODY -> new float[] {-4, 0, -2, 8, 12, 4};
			case LogiaBody.PART_RIGHT_ARM -> new float[] {slim ? -2 : -3, -2, -2, aw, 12, 4};
			case LogiaBody.PART_LEFT_ARM -> new float[] {-1, -2, -2, aw, 12, 4};
			default -> new float[] {-2, 0, -2, 4, 12, 4};
		};
	}
}
