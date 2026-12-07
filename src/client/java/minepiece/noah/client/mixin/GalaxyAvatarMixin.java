package minepiece.noah.client.mixin;

import minepiece.noah.client.galaxy.GalaxyCasterFx;
import minepiece.noah.client.galaxy.GalaxyClient;
import minepiece.noah.client.galaxy.GalaxyVisual;
import minepiece.noah.client.haki.HakiRenderData;
import net.minecraft.client.entity.ClientAvatarEntity;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Galaxy Style : pendant le Galaxy Impact, le corps fait face à la cible, le bras se couvre de Haki de l'Armement (noir) et
 * les arcs du Haki des Rois l'entourent (après AvatarRendererMixin, d'où la priorité) ; en 1re personne, le bras affiché
 * est lui aussi durci.
 */
@Mixin(value = AvatarRenderer.class, priority = 1500)
public abstract class GalaxyAvatarMixin<AvatarlikeEntity extends Avatar & ClientAvatarEntity> {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
			at = @At("RETURN"))
	private void minepiece$galaxyExtract(AvatarlikeEntity entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
		float t = GalaxyClient.animTime(entity, partialTicks);
		state.setData(GalaxyClient.KEY, t >= 0.0F ? t : null);
		if (t < 0.0F) {
			return;
		}
		// le corps fait face à la cible pendant toute l'attaque (cap du lancer), la tête suit le corps
		float yaw = GalaxyClient.bodyYaw(entity);
		state.bodyRot = Float.isNaN(yaw) ? Mth.rotLerp(partialTicks, entity.yRotO, entity.getYRot()) : yaw;
		state.yRot = 0.0F;
		if (GalaxyCasterFx.silhouette(entity, t)) {
			// image d'impact : silhouette toute noire sur fond de lumière
			state.setData(HakiRenderData.BUSO_SKIN, GalaxyCasterFx.SILHOUETTE);
			return;
		}
		Identifier buso = GalaxyVisual.skin(entity, state.skin, t);
		if (buso != null && state.getData(minepiece.noah.client.render.RaceRenderData.YAMI_SKIN) == null) {
			state.setData(HakiRenderData.BUSO_SKIN, buso);
		}
		int frame = GalaxyVisual.kingFrame(entity, t);
		if (frame >= 0) {
			state.setData(HakiRenderData.KING_FRAME, frame);
		}
	}

	/** 1re personne : le bras du joueur local est dessiné avec son skin durci pendant l'attaque. */
	@ModifyVariable(method = "renderHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;Lnet/minecraft/client/model/geom/ModelPart;Z)V",
			at = @At("HEAD"), argsOnly = true)
	private Identifier minepiece$galaxyHandSkin(Identifier skin) {
		return GalaxyVisual.firstPersonSkin(skin);
	}
}
