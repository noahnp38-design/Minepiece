package minepiece.noah.client.sword.mixin;

import minepiece.noah.client.sword.SwordView;
import net.minecraft.client.entity.ClientAvatarEntity;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Épéiste : sabres équipés, état du dégainage et balancement copiés dans l'état de rendu (SwordView) ; sabres sortis
 * mis dans les mains (main droite, et main gauche en Nitoryu / Santoryu) pour que Minecraft les dessine comme des
 * objets tenus.
 */
@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererSwordMixin<AvatarlikeEntity extends Avatar & ClientAvatarEntity> {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
			at = @At("RETURN"))
	private void minepiece$extractSwordGear(AvatarlikeEntity entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
		state.setData(SwordView.KEY, SwordView.extract(entity, state, partialTicks));
	}
}
