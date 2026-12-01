package minepiece.noah.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.client.suke.SukeClient;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suke Suke no Mi : le joueur invisible se voit lui-même UN PEU transparent en 3e personne (corps fantôme à 45 %),
 * alors que pour les autres il reste totalement invisible. Le jeu dessine un corps fantôme quand
 * isInvisibleToPlayer est faux : on ne le met à faux QUE pour le joueur local (jamais pour cacher une forme, voir la
 * règle « isInvisibleToPlayer = true » des Zoan).
 */
@Mixin(LivingEntityRenderer.class)
public abstract class SukeGhostMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
			at = @At("RETURN"))
	private void minepiece$sukeSelfGhost(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
		boolean ghost = SukeClient.isSelfGhost(entity);
		state.setData(SukeClient.SELF_GHOST, ghost);
		if (ghost) {
			state.isInvisibleToPlayer = false;
		}
	}

	@Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
			at = @At("HEAD"))
	private void minepiece$sukeGhostBegin(LivingEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector,
			CameraRenderState camera, CallbackInfo ci) {
		SukeClient.ghostBody = Boolean.TRUE.equals(state.getData(SukeClient.SELF_GHOST));
	}

	/** Opacité du corps fantôme (vanilla : 0x26FFFFFF, à peine visible). */
	@ModifyConstant(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
			constant = @Constant(intValue = 654311423))
	private int minepiece$sukeGhostAlpha(int color) {
		return SukeClient.ghostBody ? SukeClient.SELF_GHOST_COLOR : color;
	}
}
