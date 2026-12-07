package minepiece.noah.sword;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

import minepiece.noah.ability.sword.WadoAbilities;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.item.ModItems;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;

/**
 * Techniques d'épéiste. RÈGLE : elles n'utilisent QUE les sabres placés dans les trois emplacements d'équipement
 * (SwordGear) ; un sabre dans l'inventaire ou la barre rapide ne permet aucune technique.
 *
 * Chaque technique déclare : sa touche (W X C V = 0, 1, 2, 3), le style minimal (Ittoryu, Nitoryu, Santoryu : il faut
 * le maîtriser ET avoir assez de sabres équipés), si c'est une technique Iai (dégainage éclair intégré), une condition
 * sur les sabres tenus (ex. « la Wado Ichimonji en main droite ») et son action. Les dégâts viennent des vrais sabres
 * tenus ({@link #damage}) multipliés par le coefficient de la technique ; en Nitoryu / Santoryu les sabres
 * supplémentaires ne comptent qu'en partie (pas de cumul complet des trois armes).
 *
 * Touches : sabres SORTIS, W X C V vont aux techniques d'épéiste (si une technique existe pour cette touche) ; sabres
 * RANGÉS, elles restent au fruit du démon ; sans fruit, la technique dégaine d'abord automatiquement (dégainage normal,
 * ou éclair pour une technique Iai), puis part dès que les sabres sont en main.
 *
 * Les techniques propres à l'Ittoryu, au Nitoryu et au Santoryu viendront plus tard : il suffira de les déclarer ici
 * avec {@link #register}. Pour l'instant : les deux techniques de la Wado Ichimonji (WadoAbilities).
 */
public final class SwordTechniques {
	private SwordTechniques() {}

	/** Part des dégâts du 2e et du 3e sabre tenus (Nitoryu, Santoryu). */
	public static final float SECOND_SWORD_SHARE = 0.5F, THIRD_SWORD_SHARE = 0.35F;

	public record Technique(String name, int key, SwordStyle style, boolean iai, Predicate<List<ItemStack>> swords,
			BiConsumer<ServerPlayer, List<ItemStack>> action) {}

	private static final List<Technique> ALL = new ArrayList<>();

	public static void register(Technique t) {
		ALL.add(t);
	}

	static void init() {
		WadoAbilities.init();
		// Wado Ichimonji en main droite (sabre principal tenu)
		Predicate<List<ItemStack>> wado = l -> !l.isEmpty() && l.get(0).is(ModItems.WADO_ICHIMONJI);
		register(new Technique("Shishi Sonson", 0, SwordStyle.ITTORYU, true, wado,
				(p, swords) -> WadoAbilities.use(p, WadoAbilities.SLOT_SHISHI)));
		register(new Technique("90 Cleasher Slash", 2, SwordStyle.ITTORYU, false, wado,
				(p, swords) -> WadoAbilities.use(p, WadoAbilities.SLOT_CLEASHER)));
	}

	/** Technique de cette touche utilisable avec l'équipement du joueur (style maîtrisé, sabres équipés), sinon null. */
	public static Technique find(ServerPlayer p, int key) {
		SwordData.Slots slots = SwordGear.slots(p);
		for (Technique t : ALL) {
			if (t.key() != key || !SwordGear.usable(p, t.style())) continue;
			if (t.swords().test(slots.held(t.style().swords))) return t;
		}
		return null;
	}

	/**
	 * Touche W X C V reçue (avant le fruit). @return true si la touche est prise par l'épéiste.
	 */
	public static boolean key(ServerPlayer p, int key, boolean pressed) {
		if (key < 0 || key > 3) return false;
		// techniques des styles (maîtrise, 4 techniques équipées par style) d'abord ; sinon les techniques propres à un sabre
		Boolean tech = minepiece.noah.sword.tech.TechRunner.key(p, key, pressed);
		if (tech != null) return tech;
		Technique t = find(p, key);
		if (t == null) return false;
		DrawState st = SwordGear.state(p);
		if (!pressed) {
			return st != DrawState.SHEATHED;   // relâchement : suit l'appui
		}
		switch (st) {
			case DRAWN -> {
				SwordStyle held = SwordGear.draw(p).swordStyle();
				if (held == null || held.swords < t.style().swords) {
					p.sendOverlayMessage(Component.literal("§7" + t.name() + " : rengaine puis dégaine en " + t.style().displayName));
					return true;
				}
				t.action().accept(p, SwordGear.drawnSwords(p));
				return true;
			}
			case SHEATHED -> {
				if (p.getAttached(ModAttachments.FRUIT) != null) {
					return false;   // sabres rangés : la touche reste au fruit
				}
				SwordStyle style = SwordGear.activeStyle(p);
				if (style == null || style.swords < t.style().swords) style = t.style();
				if (SwordGear.startDraw(p, style, t.iai())) {
					SwordGear.queue(p, pl -> {
						Technique again = find(pl, key);
						if (again != null) again.action().accept(pl, SwordGear.drawnSwords(pl));
					});
				}
				return true;
			}
			default -> {
				return true;   // dégainage, rangement ou attaque en cours
			}
		}
	}

	// ------------------------------------------------------------------ dégâts

	/** Dégâts réels d'un sabre au corps à corps (1 de base + bonus d'attaque de l'objet en main principale). */
	public static float swordDamage(ItemStack sword) {
		if (sword.isEmpty()) return 1.0F;
		double[] dmg = {1.0};
		sword.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY).forEach(EquipmentSlot.MAINHAND, (attr, mod) -> {
			if (attr.equals(Attributes.ATTACK_DAMAGE) && mod.operation() == AttributeModifier.Operation.ADD_VALUE) dmg[0] += mod.amount();
		});
		return (float) dmg[0];
	}

	/**
	 * Dégâts d'une technique : coefficient × (sabre principal + part réduite du 2e et du 3e sabre tenus). Ainsi le
	 * Santoryu frappe plus fort que l'Ittoryu sans additionner les dégâts complets de trois armes.
	 */
	public static float damage(List<ItemStack> held, float coefficient) {
		if (held.isEmpty()) return 0.0F;
		float d = swordDamage(held.get(0));
		if (held.size() > 1) d += SECOND_SWORD_SHARE * swordDamage(held.get(1));
		if (held.size() > 2) d += THIRD_SWORD_SHARE * swordDamage(held.get(2));
		return coefficient * d;
	}
}
