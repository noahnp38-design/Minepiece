package minepiece.noah.ability;

import minepiece.noah.ability.buki.BukiAbilities;
import minepiece.noah.ability.doku.DokuAbilities;
import minepiece.noah.ability.gomu.GomuAbilities;
import minepiece.noah.ability.hie.IceAgeConfig;
import minepiece.noah.ability.magu.MaguConfig;
import minepiece.noah.ability.mera.MeraConfig;
import minepiece.noah.ability.moku.MokuConfig;
import minepiece.noah.ability.phoenix.PhoenixAbilities;
import minepiece.noah.ability.soru.SoruAbilities;
import minepiece.noah.ability.yami.YamiConfig;
import minepiece.noah.data.DevilFruit;

/**
 * Recharge de base (ticks) réellement appliquée à chaque technique, pour l'affichage (fiche du profil, onglet Fruit).
 *
 * Les techniques ne lisent pas toutes leur recharge au même endroit : celles qui lancent elles-mêmes leur recharge
 * (delayedCooldown) lisent la config ou les constantes de leur fruit, les autres prennent DevilFruit.cooldownTicks
 * (FruitAbilities.use). Cette classe relit exactement la même source que le code de chaque technique ; quand une
 * technique change de source, la changer ici aussi.
 *
 * « De base » : sans effet temporaire (Gear du Gomu, maîtrise et forme Phénix, Venom Demon du Doku) ; ces variantes ont
 * leurs propres méthodes (GomuAbilities.cooldownTicks, PhoenixAbilities.cooldownTicks, DokuAbilities.DEMON_COOLDOWN).
 * Lu côté client, les configs sont celles du jeu local : en solo ce sont celles du serveur intégré.
 */
public final class FruitCooldowns {
	private FruitCooldowns() {}

	public static int ticks(DevilFruit fruit, int slot) {
		return switch (fruit) {
			case MERA_MERA_NO_MI -> {
				MeraConfig c = MeraConfig.get();
				yield switch (slot) {
					case 0 -> c.higanCooldownTicks;
					case 1 -> c.hibashiraCooldownTicks;
					case 2 -> c.hikenCooldownTicks;
					default -> c.enteiCooldownTicks;
				};
			}
			case MAGU_MAGU_NO_MI -> {
				MaguConfig c = MaguConfig.get();
				yield switch (slot) {
					case 0 -> c.daiFunkaCooldownTicks;
					case 1 -> c.inugamiCooldownTicks;
					case 2 -> c.meigoCooldownTicks;
					default -> c.ryuseiCooldownTicks;
				};
			}
			case MOKU_MOKU_NO_MI -> MokuConfig.get().cooldowns[slot];
			case YAMI_YAMI_NO_MI -> YamiConfig.get().cooldowns[slot];
			// Ice Age (V) : config/minepiece-ice-age.json ; le Pheasant Beak (C) et les autres : DevilFruit
			case HIE_HIE_NO_MI -> slot == 3 ? IceAgeConfig.get().cooldownTicks : fruit.cooldownTicks(slot);
			case GOMU_GOMU_NO_MI -> GomuAbilities.cooldownTicks(GomuAbilities.BASE, slot);
			case TORI_TORI_NO_MI_PHOENIX -> PhoenixAbilities.cooldownTicks(slot, false, 0.0);
			case DOKU_DOKU_NO_MI -> DokuAbilities.COOLDOWN[slot];
			// Gatling Girl (X) et Missile Girl (V) lancent leur recharge ; Revolver Arm et Espada Girl : DevilFruit
			case BUKI_BUKI_NO_MI -> slot == 1 || slot == 3 ? BukiAbilities.COOLDOWN[slot] : fruit.cooldownTicks(slot);
			// Nuage de Zeus (kit Zeus, W) : après la descente
			case SORU_SORU_NO_MI -> slot == 4 ? SoruAbilities.RIDE_COOLDOWN : fruit.cooldownTicks(slot);
			default -> fruit.cooldownTicks(slot);
		};
	}
}
