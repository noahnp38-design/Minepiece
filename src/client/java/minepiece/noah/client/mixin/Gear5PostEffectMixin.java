package minepiece.noah.client.mixin;

import java.util.List;

import minepiece.noah.MinePiece;
import minepiece.noah.client.gomu.gear5.Gear5Stage;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Gear 5 : pendant l'éveil, l'image du joueur concerné se désature (jusqu'à 85 %) : un effet de post-traitement du mod
 * (post_effect/gear5_desat_1 à 6, matrice de couleur vanilla) est ajouté aux effets demandés de l'image. Rien n'est changé
 * dans les réglages : la liste est reconstruite à chaque image, l'effet disparaît dès que la désaturation retombe à 0.
 */
@Mixin(GameRenderer.class)
public abstract class Gear5PostEffectMixin {
	@Unique
	private static final Identifier[] MINEPIECE$DESAT = {MinePiece.id("gear5_desat_1"), MinePiece.id("gear5_desat_2"),
			MinePiece.id("gear5_desat_3"), MinePiece.id("gear5_desat_4"), MinePiece.id("gear5_desat_5"), MinePiece.id("gear5_desat_6")};

	@Shadow
	@Final
	private List<Identifier> requestedPostEffects;

	@Inject(method = "update", at = @At("TAIL"))
	private void minepiece$gear5Desaturate(DeltaTracker delta, CallbackInfo ci) {
		float d = Gear5Stage.desaturation(delta.getGameTimeDeltaPartialTick(false));
		if (d < 0.07F) {
			return;
		}
		// paliers : 0,15 / 0,3 / 0,45 / 0,6 / 0,75 / 0,85
		int level = d >= 0.8F ? 5 : Math.min(4, Math.max(0, Math.round(d / 0.15F) - 1));
		this.requestedPostEffects.add(MINEPIECE$DESAT[level]);
	}
}
