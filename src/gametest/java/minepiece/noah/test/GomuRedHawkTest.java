package minepiece.noah.test;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

/**
 * Red Hawk seul (Gear Second, touche V) : les prises de GomuRefonteTest pour cette technique (côté, dos, 1re personne)
 * plus un plan large (bras tiré loin derrière) et un gros plan sur le bras armé (étincelles).
 * Images : build/run/clientGameTest/gomu_refonte/9_red_hawk_*.
 */
public class GomuRedHawkTest extends GomuRefonteTest {
	@Override
	public void runTest(ClientGameTestContext ctx) {
		only = "9_red_hawk";
		super.runTest(ctx);
	}
}
