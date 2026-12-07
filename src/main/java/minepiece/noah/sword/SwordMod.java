package minepiece.noah.sword;

import net.fabricmc.api.ModInitializer;

/** Point d'entrée de l'épéiste (déclaré dans fabric.mod.json après MinePiece) : équipement des sabres, dégainage, techniques. */
public final class SwordMod implements ModInitializer {
	@Override
	public void onInitialize() {
		SwordGear.init();
	}
}
