package minepiece.noah.client.dial.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Position de la fenêtre de l'inventaire (bouton « Dials » collé à l'inventaire, même livre de recettes ouvert). */
@Mixin(AbstractContainerScreen.class)
public interface DialScreenAccess {
	@Accessor("leftPos")
	int minepiece$dialLeftPos();

	@Accessor("topPos")
	int minepiece$dialTopPos();
}
