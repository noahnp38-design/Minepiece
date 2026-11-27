package minepiece.noah.test.mixin;

import minepiece.noah.test.TestCamera;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tournage : masque la barre d'objets, le viseur, les effets et les messages, mais garde l'interface « visible » pour le
 * jeu, qui ne dessine les mains à la 1re personne que dans ce cas.
 */
@Mixin(Hud.class)
public abstract class TestHudMixin {
	@Inject(method = {"extractHotbarAndDecorations", "extractCrosshair", "extractEffects", "extractOverlayMessage", "extractSelectedItemName", "extractVignette", "extractCameraOverlays",
			"extractChat"}, at = @At("HEAD"), cancellable = true, require = 0)
	private void minepieceTest$hideHudParts(CallbackInfo ci) {
		if (TestCamera.hideHud) {
			ci.cancel();
		}
	}
}
