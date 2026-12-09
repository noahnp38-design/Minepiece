package minepiece.noah.dial;

import net.minecraft.world.inventory.tooltip.TooltipComponent;

/**
 * Ligne graphique de l'infobulle d'un Dial, juste sous son nom : une petite barre d'énergie de la couleur du Dial,
 * la quantité stockée, puis une pastille d'état (et le temps de recharge restant s'il y en a un).
 * Dessinée côté client par DialGaugeClientTooltip.
 *
 * @param color    couleur de la lueur du Dial (RGB)
 * @param fill     remplissage, de 0 à 1
 * @param amount   quantité déjà mise en forme (« 4.8 / 12 », « 300 / 300 s »...)
 * @param stateKey clé de traduction de l'état
 * @param stateRgb couleur de la pastille d'état (RGB)
 * @param cooldown temps de recharge restant, en ticks (0 = prêt)
 */
public record DialGaugeTooltip(int color, float fill, String amount, String stateKey, int stateRgb, long cooldown)
		implements TooltipComponent {
}
