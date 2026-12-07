package minepiece.noah.client.sword.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Position de la fenêtre d'un écran à cases (bouton « Sabres » collé à l'inventaire, même livre de recettes ouvert). */
@Mixin(AbstractContainerScreen.class)
public interface ContainerScreenAccess {
	@Accessor("leftPos")
	int minepiece$leftPos();

	@Accessor("topPos")
	int minepiece$topPos();
}
