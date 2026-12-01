package minepiece.noah.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.client.suke.SukeClient;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.UvMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Suke Suke no Mi, 1re personne : le bras (dessiné par SukeHandMixin) est transparent. */
@Mixin(AvatarRenderer.class)
public abstract class SukeArmAlphaMixin {
	@Redirect(method = "renderHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;Lnet/minecraft/client/model/geom/ModelPart;Z)V",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModelPart(Lnet/minecraft/client/model/geom/ModelPart;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IILnet/minecraft/client/renderer/texture/UvMapping;)V"))
	private void minepiece$sukeGhostArm(SubmitNodeCollector collector, ModelPart part, PoseStack poseStack, RenderType type, int light,
			int overlay, UvMapping uv) {
		if (SukeClient.ghostHand) {
			collector.submitModelPart(part, poseStack, type, light, overlay, uv, SukeClient.SELF_GHOST_COLOR, 0);
		} else {
			collector.submitModelPart(part, poseStack, type, light, overlay, uv);
		}
	}
}
