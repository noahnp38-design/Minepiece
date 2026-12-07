package minepiece.noah.test;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

/**
 * Gomu Gomu no Rafale et Jet Rafale seuls : les prises de GomuRefonteTest (côté, dos, 1re personne) plus une vue de face
 * et une vue de dos en hauteur, pour voir la nuée de poings tout autour de Luffy (et, en Jet, les poings flous : bouffées
 * blanches au cœur lavande et arcs de vitesse). Images : build/run/clientGameTest/gomu_refonte/2_gatling_* et 7_jet_gatling_*.
 */
public class GomuRafaleNueeTest extends GomuRefonteTest {
	@Override
	public void runTest(ClientGameTestContext ctx) {
		only = "2_gatling,7_jet_gatling";
		super.runTest(ctx);
	}
}
