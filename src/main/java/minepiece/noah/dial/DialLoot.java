package minepiece.noah.dial;

import java.util.Set;

import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.EmptyLootItem;
import net.minecraft.world.level.storage.loot.entries.LootItem;

/**
 * Dials dans les coffres : une tirée de plus dans les coffres de capitaine, de trésor et de cale (navires de la
 * Marine, galion, annexes) et dans les trésors enfouis / d'épave de Minecraft. Les coffres « riches » (capitaine,
 * trésor) en donnent souvent, les autres plus rarement. Impact, Reject et Eisen restent rares partout.
 */
final class DialLoot {
	/** Coffres riches : un Dial environ une fois sur deux. */
	private static final Set<String> RICH = Set.of(
			"minepiece:chests/galion/capitaine", "minepiece:chests/navire/navire_capitaine", "minepiece:chests/navire/navire_saisies",
			"minepiece:chests/annexe/epave_capitaine", "minepiece:chests/annexe/grotte_tresor", "minepiece:chests/annexe/repaire_butin",
			"minepiece:chests/annexe/camp_capitaine", "minepiece:chests/annexe/avant_poste_saisies", "minepiece:chests/annexe/ruines_offrandes",
			"minecraft:chests/buried_treasure", "minecraft:chests/shipwreck_treasure");
	/** Coffres ordinaires : un Dial de temps en temps. */
	private static final Set<String> COMMON = Set.of(
			"minepiece:chests/galion/officier", "minepiece:chests/galion/cale", "minepiece:chests/galion/armurerie",
			"minepiece:chests/navire/navire_officier", "minepiece:chests/navire/navire_soute", "minepiece:chests/navire/navire_armurerie",
			"minepiece:chests/annexe/epave_cale", "minepiece:chests/annexe/grotte_reserve", "minepiece:chests/annexe/ruines_crypte",
			"minepiece:chests/annexe/ruines_fouille", "minepiece:chests/annexe/repaire_bar",
			"minecraft:chests/shipwreck_supply", "minecraft:chests/underwater_ruin_big");

	private DialLoot() {}

	static void init() {
		LootTableEvents.MODIFY.register((key, table, source, registries) -> {
			if (!source.isBuiltin()) {
				return;
			}
			Identifier id = key.identifier();
			String s = id.toString();
			if (RICH.contains(s)) {
				table.withPool(pool(22));
			} else if (COMMON.contains(s)) {
				table.withPool(pool(90));
			}
		});
	}

	/** Une tirée : Dials pondérés par rareté, plus « rien » (poids donné). */
	private static LootPool.Builder pool(int nothing) {
		LootPool.Builder p = LootPool.lootPool();
		p.add(LootItem.lootTableItem(Dials.DIAL_VIDE).setWeight(6));
		p.add(LootItem.lootTableItem(Dials.item(DialType.BREATH)).setWeight(5));
		p.add(LootItem.lootTableItem(Dials.item(DialType.LAMP)).setWeight(5));
		p.add(LootItem.lootTableItem(Dials.item(DialType.HEAT)).setWeight(4));
		p.add(LootItem.lootTableItem(Dials.item(DialType.FLAME)).setWeight(3));
		p.add(LootItem.lootTableItem(Dials.item(DialType.TONE)).setWeight(3));
		p.add(LootItem.lootTableItem(Dials.item(DialType.MILKY)).setWeight(3));
		p.add(LootItem.lootTableItem(Dials.item(DialType.JET)).setWeight(2));
		p.add(LootItem.lootTableItem(Dials.item(DialType.AXE)).setWeight(2));
		p.add(LootItem.lootTableItem(Dials.item(DialType.IMPACT)).setWeight(2));
		p.add(LootItem.lootTableItem(Dials.item(DialType.EISEN)).setWeight(1));
		p.add(LootItem.lootTableItem(Dials.item(DialType.REJECT)).setWeight(1));
		p.add(EmptyLootItem.emptyItem().setWeight(nothing));
		return p;
	}
}
