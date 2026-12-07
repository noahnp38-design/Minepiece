package minepiece.noah.client.mixin;

import minepiece.noah.ability.neko.NekoState;
import minepiece.noah.client.neko.NekoView;
import net.minecraft.client.entity.ClientAvatarEntity;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Neko Neko no Mi : modèle et pose de la forme hybride ou léopard (NekoView) pour l'image ; le modèle Blockbench
 * (NekoLayer) remplace le corps du joueur, marqué invisible pour le rendu de base (corps, armure, objets, cape), sans
 * fantôme translucide. La vraie
 * invisibilité (potion) est respectée : rien n'est dessiné. Le pseudo passe au-dessus du modèle (hybride 3 blocs, léopard 2,1).
 */
@Mixin(value = AvatarRenderer.class, priority = 1500)
public abstract class NekoAvatarMixin<AvatarlikeEntity extends Avatar & ClientAvatarEntity> {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
			at = @At("RETURN"))
	private void minepiece$nekoExtract(AvatarlikeEntity entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
		NekoState s = entity.getAttached(NekoState.TYPE);
		if (s == null || !(entity instanceof Player player)) {
			state.setData(NekoView.KEY, null);
			return;
		}
		NekoView v = NekoView.of(player, s, partialTicks, state.yRot, state.xRot, entity.isInvisible());
		state.setData(NekoView.KEY, v);
		if (v != null && !v.realInvisible) {
			state.isInvisible = true;
			state.isInvisibleToPlayer = true;    // vrai = aucun fantôme translucide du corps humain
			if (state.nameTagAttachment != null) {
				state.nameTagAttachment = state.nameTagAttachment.add(0.0, Math.max(0.0, v.top - entity.getBbHeight()), 0.0);
			}
		}
	}
}
