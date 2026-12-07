package minepiece.noah.client.sword;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import minepiece.noah.MinePiece;
import minepiece.noah.sword.SwordMoves;
import minepiece.noah.sword.SwordProfiles;
import minepiece.noah.sword.SwordProfiles.Profile;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import minepiece.noah.client.sword.tech.SwordFx;
import minepiece.noah.client.sword.tech.TechLimbsModel;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Équipement visible de l'épéiste : ceinture discrète, fourreaux sur la hanche gauche (1, 2 ou 3, empilés, inclinés
 * vers l'arrière, chacun suspendu à son anneau par une attache), armes portées dans le dos (Yoru, Kiribachi...) tenues
 * par deux boucles et un baudrier, et les sabres eux-mêmes :
 *  - rangés : le vrai modèle d'objet DANS son fourreau (la lame est cachée par le fourreau qui l'enveloppe) ;
 *  - dégainage / rangement : chaque sabre suit l'animation (glisse hors du fourreau, passe dans la main, dans la bouche) ;
 *  - sortis : main droite et main gauche dessinées par Minecraft (objets en main), le 3e sabre serré dans la bouche
 *    dessiné ici ; les fourreaux vides restent à la ceinture.
 * Tout est accroché au bassin (pose vanilla du corps) : la ceinture suit la marche et l'accroupissement ; les fourreaux
 * se balancent un peu (ressort de SwordView.Sway). Rien n'est dessiné pour un joueur invisible ou spectateur.
 */
public class SwordGearLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	public static final ModelLayerLocation BELT_LAYER = new ModelLayerLocation(MinePiece.id("sword_belt"), "main");
	private static final Identifier BELT_TEXTURE = MinePiece.id("textures/entity/sword/sword_belt.png");
	/** Morceau de cuir de la ceinture (face avant de la sangle) : baudrier et boucles des armes portées dans le dos. */
	private static final float BELT_U0 = 30.5F / 64.0F, BELT_U1 = 38.5F / 64.0F, BELT_V0 = 0.4F / 16.0F, BELT_V1 = 1.8F / 16.0F;
	/** Petit carré « cordon » de la texture d'un fourreau (make_sword_gear.py : patch 2). */
	private static final float CORD_U = (2 * 16 + 8) / 1024.0F, CORD_V = (96 + 8) / 128.0F, CORD_DU = 3.0F / 1024.0F, CORD_DV = 3.0F / 128.0F;
	private static final Map<Identifier, float[]> QUADS = new ConcurrentHashMap<>();

	private final ModelPart belt;

	public SwordGearLayer(AvatarRenderer<?> renderer, EntityRendererProvider.Context context) {
		super(renderer);
		this.belt = SwordBeltModel.belt(context.bakeLayer(BELT_LAYER));
	}

	/** Maillage d'un fourreau (.quads, unités du modèle d'objet), lu une fois. */
	static float[] quads(Identifier id) {
		return QUADS.computeIfAbsent(id, k -> {
			String path = "/assets/" + k.getNamespace() + "/" + k.getPath();
			try (InputStream in = SwordGearLayer.class.getResourceAsStream(path)) {
				if (in == null) throw new IOException("introuvable : " + path);
				DataInputStream data = new DataInputStream(new java.io.BufferedInputStream(in));
				int n = data.readInt();
				float[] q = new float[n * 23];
				for (int i = 0; i < q.length; i++) q[i] = data.readFloat();
				return q;
			} catch (IOException e) {
				MinePiece.LOGGER.error("Fourreau : impossible de charger " + path, e);
				return new float[0];
			}
		});
	}

	/** Matrice en pixels de modèle appliquée à une pile en blocs. */
	private static void mulPx(PoseStack ps, Matrix4f px) {
		ps.mulPose(new Matrix4f().scaling(1.0F / 16.0F).mul(px).scale(16.0F));
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
		SwordView v = state.getData(SwordView.KEY);
		if (v == null || state.isInvisible || state.isSpectator) return;
		PlayerModel model = this.getParentModel();
		Matrix4f pelvis = v.pelvisSet ? v.pelvis : SwordPose.partMatrix(model.body);
		// armure : la ceinture passe par-dessus le plastron (gonflé de 1 px) ou les jambières (0,5 px)
		boolean chest = v.chestArmor, legs = !state.legsEquipment.isEmpty();
		float growX = chest ? 1.17F : legs ? 1.06F : 1.0F, growZ = chest ? 1.3F : legs ? 1.1F : 1.0F;
		float out = chest ? 0.75F : legs ? 0.25F : 0.0F;
		boolean tech = v.inTechnique();
		if (tech && v.limbs != null) {
			// technique : bras et jambes pliés (coudes, genoux) avec la peau du joueur, à la place des membres vanilla
			collector.submitModel(TechLimbsModel.get(v.slim), state, poseStack, RenderTypes.entityTranslucent(state.skin.body().texturePath()), light,
					LivingEntityRenderer.getOverlayCoords(state, 0.0F), -1, null, state.outlineColor);
		}
		submitGhosts(poseStack, collector, light, state, v, tech);
		// traînées : repère monde de la pose (rendu du monde seulement, pas l'aperçu de l'inventaire)
		Minecraft mc = Minecraft.getInstance();
		Vec3 cam = mc.gameRenderer.mainCamera().position();
		Vector3f origin = poseStack.last().pose().transformPosition(new Vector3f());
		boolean world = tech && mc.level != null
				&& origin.distanceSquared((float) (state.x - cam.x), (float) (state.y - cam.y), (float) (state.z - cam.z)) < 9.0F;
		double time = mc.level == null ? 0 : mc.level.getGameTime() + mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);

		poseStack.pushPose();
		model.root().translateAndRotate(poseStack);

		// ceinture
		poseStack.pushPose();
		mulPx(poseStack, new Matrix4f(pelvis).translate(0, 11.1F, 0).scale(growX, 1.0F, growZ).translate(0, -11.1F, 0));
		collector.submitModelPart(this.belt, poseStack, RenderTypes.entityCutout(BELT_TEXTURE), light, OverlayTexture.NO_OVERLAY, null);
		poseStack.popPose();

		poseStack.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
		SwordProfiles.Belt beltDef = SwordProfiles.belt();
		Matrix4f head = SwordPose.partMatrix(model.head);
		float slim = v.slim ? 0.5F : 0.0F;   // PlayerModel.translateToHand (bras fins)
		Matrix4f rArm = SwordGearMath.part(model.rightArm.x + slim, model.rightArm.y, model.rightArm.z,
				model.rightArm.xRot, model.rightArm.yRot, model.rightArm.zRot);
		Matrix4f lArm = SwordGearMath.part(model.leftArm.x - slim, model.leftArm.y, model.leftArm.z,
				model.leftArm.xRot, model.leftArm.yRot, model.leftArm.zRot);
		if (tech && v.handsSet) {
			rArm = v.rHand;
			lArm = v.lHand;
		}
		float swayK = 1.0F - (tech ? v.techWeight : v.weight);
		int animated = tech ? v.techSwords : v.animated();

		for (int r = 0; r < v.swords.length; r++) {
			Profile p = v.profiles[r];
			boolean back = v.hipSlot[r] < 0;
			Matrix4f holder;   // fourreau (hanche) ou position de l'arme dans le dos, repère du modèle
			SwordProfiles.HipSlot slot = null;
			if (back) {
				Vector3f shift = new Vector3f(v.backRank[r] * -2.5F, 0, out > 0 ? 1.0F : 0.0F);
				holder = new Matrix4f(pelvis).translate(shift).mul(SwordGearMath.back(p));
			} else {
				slot = beltDef.slots().get(Math.min(v.hipSlot[r], beltDef.slots().size() - 1));
				holder = new Matrix4f(pelvis).mul(SwordGearMath.sheath(p, slot, out, v.swayPitch * swayK, v.swayYaw * swayK));
			}

			Matrix4f sword;
			if (r < animated) {
				float[] k = tech ? v.techKeys(r) : v.swordKeys(r);
				holder = SwordGearMath.pulled(holder, p, k[4]);
				Matrix4f a = carrier((int) k[0], p, holder, k[3], rArm, lArm, head, beltDef);
				Matrix4f b = carrier((int) k[1], p, holder, k[3], rArm, lArm, head, beltDef);
				Vector3f pivot = SwordGearMath.v((int) k[1] == SwordMoves.MOUTH ? p.mouthGrip() : p.handGrip());
				sword = SwordGearMath.blend(a, b, k[2], pivot);
				if (world) {
					Matrix4f m = new Matrix4f(poseStack.last().pose()).mul(sword);
					Vector3f ko = SwordGearMath.v(p.koiguchi());
					Vector3f g = m.transformPosition(new Vector3f(ko));
					Vector3f t = m.transformPosition(SwordGearMath.v(p.axis()).normalize().mul(p.bladeLength()).add(ko));
					SwordFx.record(v.entityId, r, new Vec3(g.x + cam.x, g.y + cam.y, g.z + cam.z), new Vec3(t.x + cam.x, t.y + cam.y, t.z + cam.z), time);
				}
			} else if (r < v.held) {
				// sorti : mains dessinées par Minecraft ; le 3e (Santoryu) dans la bouche
				sword = r == 2 ? new Matrix4f(head).mul(SwordGearMath.mouth(p, beltDef.mouth())) : null;
			} else {
				sword = holder;
			}

			if (!back && p.hasScabbard()) {
				submitScabbard(poseStack, collector, light, p, holder);
				Vector3f ring = pelvis.transformPosition(SwordGearMath.v(slot.ring()).add(out, 0, 0));
				Vector3f attach = holder.transformPosition(SwordGearMath.v(p.attach()));
				Vector3f outward = pelvis.transformDirection(new Vector3f(1, 0, 0));
				strap(poseStack, collector, light, RenderTypes.entityCutout(p.scabbardTexture()), ring, attach, outward, 0.55F,
						CORD_U - CORD_DU, CORD_V - CORD_DV, CORD_U + CORD_DU, CORD_V + CORD_DV);
			} else if (back) {
				submitBackHarness(poseStack, collector, light, p, holder, pelvis, out);
			}

			if (sword != null && r < v.items.length) {
				poseStack.pushPose();
				poseStack.mulPose(sword);
				poseStack.translate(8.0F, 8.0F, 8.0F);
				poseStack.scale(16.0F, 16.0F, 16.0F);
				v.items[r].submit(poseStack, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
				poseStack.popPose();
			}
		}
		poseStack.popPose();
	}

	/**
	 * Images fantômes (techniques rapides) : le corps redessiné, translucide et teinté, aux positions qu'il occupait un
	 * instant plus tôt (décalage dans le monde appliqué avant la pose du modèle).
	 */
	private void submitGhosts(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, SwordView v, boolean tech) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		double now = mc.level.getGameTime() + mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		java.util.List<float[]> ghosts = SwordFx.ghosts(v.entityId, state.x, state.y, state.z, now);
		if (ghosts.isEmpty()) return;
		var type = RenderTypes.entityTranslucent(state.skin.body().texturePath());
		for (float[] g : ghosts) {
			poseStack.pushPose();
			Matrix4f m = poseStack.last().pose();
			m.set(new Matrix4f().translation(g[0], g[1], g[2]).mul(m));
			int color = Math.min(255, (int) (g[3] * 255)) << 24 | ((int) g[4] & 0xFFFFFF);
			collector.submitModel(this.getParentModel(), state, poseStack, type, light, OverlayTexture.NO_OVERLAY, color, null, 0);
			if (tech && v.limbs != null) {
				collector.submitModel(TechLimbsModel.get(v.slim), state, poseStack, type, light, OverlayTexture.NO_OVERLAY, color, null, 0);
			}
			poseStack.popPose();
		}
	}

	/** Pose d'un sabre portée par : son fourreau, une main, la bouche. */
	private static Matrix4f carrier(int c, Profile p, Matrix4f holder, float f, Matrix4f rArm, Matrix4f lArm, Matrix4f head,
			SwordProfiles.Belt belt) {
		return switch (c) {
			case SwordMoves.RHAND -> new Matrix4f(rArm).mul(SwordGearMath.hand(p, false));
			case SwordMoves.LHAND -> new Matrix4f(lArm).mul(SwordGearMath.hand(p, true));
			case SwordMoves.LHAND2 -> new Matrix4f(lArm).translate(SwordMoves.LHAND2_X, SwordMoves.LHAND2_Y, SwordMoves.LHAND2_Z)
					.rotateY(SwordMoves.LHAND2_ROT_Y).mul(SwordGearMath.hand(p, true));
			case SwordMoves.MOUTH -> new Matrix4f(head).mul(SwordGearMath.mouth(p, belt.mouth()));
			default -> SwordGearMath.slide(holder, p, f);
		};
	}

	private static void submitScabbard(PoseStack poseStack, SubmitNodeCollector collector, int light, Profile p, Matrix4f m) {
		float[] q = quads(p.scabbardModel());
		if (q.length == 0 || p.scabbardTexture() == null) return;
		poseStack.pushPose();
		poseStack.mulPose(m);
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(p.scabbardTexture()), (pose, vc) -> {
			for (int i = 0; i < q.length; i += 23) {
				for (int k = 0; k < 4; k++) {
					int b = i + 3 + k * 5;
					vc.addVertex(pose, q[b], q[b + 1], q[b + 2])
							.setColor(-1)
							.setUv(q[b + 3], q[b + 4])
							.setOverlay(OverlayTexture.NO_OVERLAY)
							.setLight(light)
							.setNormal(pose, q[i], q[i + 1], q[i + 2]);
				}
			}
		});
		poseStack.popPose();
	}

	/** Bande plate de a à b (px), large de w, posée à plat contre la direction n (vers l'extérieur du corps). */
	private static void strap(PoseStack poseStack, SubmitNodeCollector collector, int light,
			net.minecraft.client.renderer.rendertype.RenderType type, Vector3f a, Vector3f b, Vector3f n, float w,
			float u0, float v0, float u1, float v1) {
		Vector3f d = new Vector3f(b).sub(a);
		if (d.lengthSquared() < 1e-6F) return;
		Vector3f side = new Vector3f(d).cross(n);
		if (side.lengthSquared() < 1e-6F) return;
		side.normalize().mul(w * 0.5F);
		Vector3f nn = new Vector3f(n).normalize();
		collector.submitCustomGeometry(poseStack, type, (pose, vc) -> {
			vertex(vc, pose, a.x - side.x, a.y - side.y, a.z - side.z, u0, v0, light, nn);
			vertex(vc, pose, a.x + side.x, a.y + side.y, a.z + side.z, u0, v1, light, nn);
			vertex(vc, pose, b.x + side.x, b.y + side.y, b.z + side.z, u1, v1, light, nn);
			vertex(vc, pose, b.x - side.x, b.y - side.y, b.z - side.z, u1, v0, light, nn);
		});
	}

	private static void vertex(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z, float u, float v, int light, Vector3f n) {
		vc.addVertex(pose, x, y, z).setColor(-1).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, n.x, n.y, n.z);
	}

	/**
	 * Arme portée dans le dos : deux boucles de cuir autour de la lame (fractions « loops » de la fiche) et un baudrier
	 * qui part de la boucle du haut, passe sur l'épaule droite et descend en travers du torse jusqu'à la hanche gauche.
	 */
	private static void submitBackHarness(PoseStack poseStack, SubmitNodeCollector collector, int light, Profile p, Matrix4f holder,
			Matrix4f pelvis, float out) {
		SwordProfiles.Back b = p.back();
		if (b == null) return;
		var type = RenderTypes.entityCutout(BELT_TEXTURE);
		Vector3f axis = SwordGearMath.v(p.axis()).normalize();
		Vector3f edge = SwordGearMath.v(p.edge()).normalize();
		Vector3f ko = SwordGearMath.v(p.koiguchi());
		Vector3f top = null;
		for (float f : b.loops()) {
			Vector3f c = holder.transformPosition(new Vector3f(axis).mul(f * p.bladeLength()).add(ko));
			Vector3f along = holder.transformDirection(new Vector3f(axis)).normalize();
			Vector3f e = holder.transformDirection(new Vector3f(edge)).normalize();
			Vector3f w = new Vector3f(along).cross(e).normalize();
			float he = 1.15F, hw = 0.75F, t = 0.9F;
			Vector3f[] corners = {
					new Vector3f(c).fma(he, e).fma(hw, w), new Vector3f(c).fma(-he, e).fma(hw, w),
					new Vector3f(c).fma(-he, e).fma(-hw, w), new Vector3f(c).fma(he, e).fma(-hw, w)};
			for (int i = 0; i < 4; i++) {
				Vector3f c0 = corners[i], c1 = corners[(i + 1) % 4];
				Vector3f mid = new Vector3f(c0).add(c1).mul(0.5F).sub(c);
				strap(poseStack, collector, light, type, new Vector3f(c0).fma(-t * 0.5F, along), new Vector3f(c1).fma(-t * 0.5F, along),
						mid, t, BELT_U0, BELT_V0, BELT_U1, BELT_V1);
			}
			if (top == null || c.y < top.y) top = c;
		}
		if (top == null) return;
		// baudrier : boucle du haut -> épaule droite (dos, dessus, devant) -> hanche gauche (devant)
		float z = 2.25F + out, x = 4.25F + out * 0.5F;
		Vector3f[] path = {top, pelvis.transformPosition(new Vector3f(-2.6F, -0.15F, z)),
				pelvis.transformPosition(new Vector3f(-2.6F, -0.15F, -z)), pelvis.transformPosition(new Vector3f(x, 10.1F, -z))};
		Vector3f[] normals = {pelvis.transformDirection(new Vector3f(0, 0, 1)), pelvis.transformDirection(new Vector3f(0, -1, 0)),
				pelvis.transformDirection(new Vector3f(0, 0, -1))};
		for (int i = 0; i < 3; i++) {
			strap(poseStack, collector, light, type, path[i], path[i + 1], normals[i], 1.3F, BELT_U0, BELT_V0, BELT_U1, BELT_V1);
		}
	}
}
