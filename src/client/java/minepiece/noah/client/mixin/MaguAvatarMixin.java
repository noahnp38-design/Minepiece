package minepiece.noah.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.client.logia.LogiaBodyLayer;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.client.magu.MaguAnim;
import minepiece.noah.client.magu.MaguFx;
import minepiece.noah.client.magu.MaguLayer;
import minepiece.noah.client.moku.MokuAnim;
import minepiece.noah.client.render.RaceRenderData;
import net.minecraft.client.entity.ClientAvatarEntity;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Magu Magu no Mi : état de rendu des techniques (après AvatarRendererMixin, d'où la priorité) — les bras transformés
 * remplacent les bras du modèle (MaguLayer), le corps fait face à la cible, le centre de gravité s'abaisse ; en 1re
 * personne, le magma est ajouté sur la main affichée.
 */
@Mixin(value = AvatarRenderer.class, priority = 1500)
public abstract class MaguAvatarMixin<AvatarlikeEntity extends Avatar & ClientAvatarEntity> {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
			at = @At("RETURN"))
	private void minepiece$maguExtract(AvatarlikeEntity entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
		MaguAnim.View v = MaguAnim.of(entity, partialTicks);
		state.setData(MaguAnim.KEY, v);
		// passif Logia : la lave des ouvertures (ouvertes, puis qui coule et refroidit), sauf sur un bras transformé
		int rig = v == null ? 0 : (v.rigR ? MokuAnim.HIDE_RIGHT_ARM : 0) | (v.rigL ? MokuAnim.HIDE_LEFT_ARM : 0);
		state.setData(MaguLayer.LAVA, LogiaBodyLayer.without(MaguFx.lava(entity.getId(), entity.getAttached(ModAttachments.LOGIA_BODY),
				entity.level().getGameTime(), partialTicks), rig));
		if (v == null) {
			return;
		}
		// le bras articulé (chair + magma) est dessiné par MaguLayer à la place du bras du modèle
		int hide = rig;
		Integer before = state.getData(RaceRenderData.MOKU_HIDE);
		state.setData(RaceRenderData.MOKU_HIDE, (before == null ? 0 : before) | hide);
		float[] open = state.getData(LogiaBodyLayer.OPEN);
		if (open != null) {
			state.setData(LogiaBodyLayer.OPEN, LogiaBodyLayer.without(open, hide));
		}
		// pendant la technique le corps fait face au regard (la pose tourne le torse elle-même)
		if (v.fade > 0.5F) {
			state.bodyRot = Mth.rotLerp(partialTicks, entity.yRotO, entity.getYRot());
			state.yRot = 0.0F;
		}
	}

	/** Centre de gravité abaissé (genoux fléchis, appuis écartés). */
	@Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V",
			at = @At("TAIL"))
	private void minepiece$maguDrop(AvatarRenderState state, PoseStack poseStack, float bodyRot, float scale, CallbackInfo ci) {
		MaguAnim.View v = state.getData(MaguAnim.KEY);
		if (v != null && scale > 0.01F) {
			poseStack.translate(0.0F, -MaguAnim.drop(v) / scale, 0.0F);
		}
	}

	@Inject(method = "renderRightHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;Z)V",
			at = @At("TAIL"))
	private void minepiece$maguRightHand(PoseStack poseStack, SubmitNodeCollector collector, int light, Identifier skin, boolean sleeve,
			CallbackInfo ci) {
		PlayerModel model = (PlayerModel) ((AvatarRenderer<?>) (Object) this).getModel();
		MaguLayer.submitFirstPerson(poseStack, collector, model.rightArm, true, light);
	}

	@Inject(method = "renderLeftHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;Z)V",
			at = @At("TAIL"))
	private void minepiece$maguLeftHand(PoseStack poseStack, SubmitNodeCollector collector, int light, Identifier skin, boolean sleeve,
			CallbackInfo ci) {
		PlayerModel model = (PlayerModel) ((AvatarRenderer<?>) (Object) this).getModel();
		MaguLayer.submitFirstPerson(poseStack, collector, model.leftArm, false, light);
	}
}
