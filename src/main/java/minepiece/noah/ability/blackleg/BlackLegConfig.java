package minepiece.noah.ability.blackleg;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import minepiece.noah.MinePiece;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Réglages de la Jambe Noire (config/minepiece-blackleg.json), relus au démarrage du serveur. Dégâts en points de vie
 * (2 = 1 cœur) : valeur normale / valeur en mode Diable Jambe. Le terrain n'est jamais détruit et aucun feu n'est posé au
 * sol : fissures, débris et cercles de feu sont des effets visuels ; la brûlure des cibles se règle (diableBurnSeconds).
 */
public final class BlackLegConfig {
	public static final int VERSION = 1;
	public int configVersion = VERSION;

	// ------------------------------------------------------------ W Premier Hachis
	public double premierDamage = 12.0;
	public double premierDamageDiable = 20.0;
	/** Portée de l'élan : une cible jusqu'à cette distance est rejointe (blocs). */
	public double premierRange = 10.0;
	public int premierCooldownTicks = 80;
	public double premierKnockback = 1.5;

	// ------------------------------------------------------------ X Extra Hachis
	/** Dégâts CUMULÉS sur une cible (rafale + coup final). */
	public double extraDamage = 24.0;
	public double extraDamageDiable = 40.0;
	public double extraRange = 5.0;
	public int extraCooldownTicks = 180;
	/** Coups comptés par le serveur pendant la rafale (indépendants des coups visibles : 16 / 30). */
	public int extraHits = 8;
	public int extraHitsDiable = 10;
	/** Part des dégâts réservée au coup final (0..1). */
	public double extraFinalShare = 0.35;
	public double extraFinalKnockback = 1.3;

	// ------------------------------------------------------------ C Flambage Shot
	public double flambageDamage = 28.0;
	public double flambageDamageDiable = 50.0;
	public double flambageRange = 8.0;
	public int flambageCooldownTicks = 320;
	/** Vitesse vers le bas donnée à la cible (blocs / tick) : elle est projetée au sol. */
	public double flambageSlamSpeed = 2.2;
	/** Dégâts de la seconde explosion (au sol) aux autres créatures proches de la cible. */
	public double flambageSlamSplash = 6.0;
	public double flambageSlamRadius = 3.5;

	// ------------------------------------------------------------ V Diable Jambe
	/** Délai entre deux changements de mode (ticks). */
	public int diableToggleCooldownTicks = 200;
	/** Endurance : fatigue ajoutée chaque tick en mode Diable (4 = un point de faim). */
	public double diableExhaustionPerTick = 0.02;
	/** Sous ce niveau de faim, le mode Diable s'éteint tout seul. */
	public int diableMinFood = 3;
	/** Brûlure des cibles touchées en mode Diable (secondes, 0 = aucune). */
	public int diableBurnSeconds = 3;

	// ------------------------------------------------------------ général
	public double damageMultiplier = 1.0;
	/** Bonus par niveau du joueur : 1 + min(levelBonusMax, niveau * levelBonusPerLevel). */
	public double levelBonusPerLevel = 0.02;
	public double levelBonusMax = 1.0;
	/** Bonus par point de Force (statistique de mêlée). */
	public double meleeBonusPerPoint = 0.02;
	/** Distance à laquelle les autres joueurs reçoivent les effets (blocs). */
	public double fxRange = 128.0;

	private static BlackLegConfig instance = new BlackLegConfig();

	public static BlackLegConfig get() {
		return instance;
	}

	private static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve("minepiece-blackleg.json");
	}

	public static void load() {
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		instance = new BlackLegConfig();
		try {
			Path path = path();
			if (Files.exists(path)) {
				try (Reader reader = Files.newBufferedReader(path)) {
					BlackLegConfig loaded = gson.fromJson(reader, BlackLegConfig.class);
					if (loaded != null) {
						instance = loaded;
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Config Jambe Noire illisible, valeurs par défaut utilisées.", e);
			instance = new BlackLegConfig();
		}
		instance.configVersion = VERSION;
		instance.sanitize();
		save();
	}

	public static void save() {
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		try (Writer writer = Files.newBufferedWriter(path())) {
			gson.toJson(get(), writer);
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Impossible d'écrire la config Jambe Noire.", e);
		}
	}

	/** Recharge d'une attaque (0 Premier, 1 Extra, 2 Flambage, 3 changement de mode). */
	public int cooldown(int attack) {
		return switch (attack) {
			case 0 -> premierCooldownTicks;
			case 1 -> extraCooldownTicks;
			case 2 -> flambageCooldownTicks;
			default -> diableToggleCooldownTicks;
		};
	}

	private void sanitize() {
		premierRange = clamp(premierRange, 2, 16);
		extraRange = clamp(extraRange, 2, 10);
		flambageRange = clamp(flambageRange, 2, 12);
		extraHits = (int) clamp(extraHits, 1, 20);
		extraHitsDiable = (int) clamp(extraHitsDiable, 1, 30);
		extraFinalShare = clamp(extraFinalShare, 0, 1);
		premierCooldownTicks = (int) clamp(premierCooldownTicks, 0, 6000);
		extraCooldownTicks = (int) clamp(extraCooldownTicks, 0, 6000);
		flambageCooldownTicks = (int) clamp(flambageCooldownTicks, 0, 6000);
		diableToggleCooldownTicks = (int) clamp(diableToggleCooldownTicks, 0, 6000);
		diableExhaustionPerTick = clamp(diableExhaustionPerTick, 0, 1);
		diableMinFood = (int) clamp(diableMinFood, 0, 20);
		diableBurnSeconds = (int) clamp(diableBurnSeconds, 0, 30);
		fxRange = clamp(fxRange, 16, 512);
	}

	private static double clamp(double v, double lo, double hi) {
		return Math.max(lo, Math.min(hi, v));
	}
}
