package minepiece.noah.dial;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

/**
 * Point d'entrée des Dials de Skypiea (déclaré dans fabric.mod.json après MinePiece et l'épéiste) : 12 Dials, deux
 * emplacements dédiés avec deux touches, absorption / libération validées par le serveur, sanctuaires célestes.
 * Moteur : DialRuntime ; comportements : DialBehaviors ; données dans l'objet : DialData / DialRecords.
 */
public final class DialMod implements ModInitializer {
	@Override
	public void onInitialize() {
		DialConfig.load();
		DialComponents.init();
		DialSounds.init();
		DialBlocks.init();
		AirBladeEntity.init();
		DialItems.init();
		DialGear.init();
		DialNet.init();
		DialRuntime.init();
		DialCommands.init();
		DialLoot.init();
		// dès le chargement de la classe : type de la fenêtre d'équipement
		DialGearMenu.TYPE.getClass();
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			DialLights.tick(server);
			DialBehaviors.tickAuras(server);
			// recharge passive des Dials équipés (ceux de l'inventaire passent par DialItem.inventoryTick)
			for (var p : server.getPlayerList().getPlayers()) {
				DialGear.Slots s = DialGear.slots(p);
				for (int i = 0; i < DialGear.SLOT_COUNT; i++) {
					if (!s.get(i).isEmpty()) {
						DialRecharge.tick(p, s.get(i), false, DialSource.ofSlot(i));
					}
				}
			}
		});
	}
}
