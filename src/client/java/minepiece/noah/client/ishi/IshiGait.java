package minepiece.noah.client.ishi;

import minepiece.noah.MinePiece;
import minepiece.noah.ability.ishi.IshiAnim;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * Ishi Ishi no Mi, Titan de pierre : marche lourde du joueur local. Le mouvement d'un joueur est calculé par son propre
 * client, c'est donc ici que la vitesse suit les foulées du titan (IshiAnim.titanGait) : presque à l'arrêt quand un pied
 * se pose, poussée en avant au milieu du pas. Pas de sprint (un géant de pierre ne court pas) ; le saut est retiré par
 * le serveur. Les autres joueurs voient la même chose (position synchronisée, même animation).
 */
public final class IshiGait {
	private static final Identifier GAIT = MinePiece.id("ishi_titan_gait");

	private IshiGait() {}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> tick(client));
	}

	private static void tick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null) {
			return;
		}
		AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed == null) {
			return;
		}
		IshiView v = IshiView.of(p, 0.0F, false);
		if (v == null || !v.titanActive()) {
			if (speed.getModifier(GAIT) != null) {
				speed.removeModifier(GAIT);
			}
			return;
		}
		// le sprint vanilla (+30 %) est annulé : la touche reste sans effet sur le titan
		float k = IshiAnim.titanGait(p.walkAnimation.position()) / (p.isSprinting() ? 1.3F : 1.0F);
		if (p.isSprinting()) {
			p.setSprinting(false);
		}
		speed.addOrUpdateTransientModifier(new AttributeModifier(GAIT, k - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
	}
}
