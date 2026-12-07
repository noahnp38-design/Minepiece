package minepiece.noah.client.mixin;

import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.environment.LavaFogEnvironment;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mera Mera no Mi et Magu Magu no Mi : dans la lave, on voit aussi loin qu'avec l'effet Résistance au feu de Minecraft
 * (brouillard de 0 à 5 blocs au lieu de 0,25 à 1), sans que le joueur ait cet effet.
 */
@Mixin(LavaFogEnvironment.class)
public class LavaFogLogiaMixin {
	@Inject(method = "setupFog", at = @At("TAIL"))
	private void minepiece$fireBodySeesInLava(FogData fog, Camera camera, ClientLevel level, float renderDistance,
			DeltaTracker delta, CallbackInfo ci) {
		if (camera.entity() instanceof Player p && !p.isSpectator()) {
			DevilFruit fruit = p.getAttached(ModAttachments.FRUIT);
			if (fruit == DevilFruit.MERA_MERA_NO_MI || fruit == DevilFruit.MAGU_MAGU_NO_MI) {
				fog.environmentalStart = 0.0F;
				fog.environmentalEnd = 5.0F;
				fog.skyEnd = 5.0F;
				fog.cloudEnd = 5.0F;
			}
		}
	}
}
