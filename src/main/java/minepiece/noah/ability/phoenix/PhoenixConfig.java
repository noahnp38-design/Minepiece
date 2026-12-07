package minepiece.noah.ability.phoenix;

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
 * Réglages du Tori Tori no Mi, modèle Phénix : config/minepiece-phoenix.json (créé au premier lancement, complété aux mises
 * à jour). Dégâts en points de vie (2 = 1 cœur), durées en ticks (20 = 1 s), distances en blocs, vitesses en blocs / tick.
 * Les recharges réelles sont celles d'ici (les valeurs de DevilFruit ne servent qu'à l'affichage par défaut).
 * Maîtrise = niveau du joueur (système de progression du mod) : 0 au niveau 1, maximale au niveau masteryMaxLevel.
 */
public final class PhoenixConfig {
	/** 2 : phénix complet agrandi (PhoenixAnim.FULL_SCALE) : caméra plus éloignée par défaut. */
	public int configVersion = 2;

	// ---- transformations (durées des animations transform_*)
	public int transformHybridTicks = 40;
	public int transformFullTicks = 60;
	public int transformHybridToHumanTicks = 30;
	public int transformFullToHumanTicks = 40;

	// ---- maîtrise
	public int masteryMaxLevel = 50;

	// ---- statistiques des formes
	public double hybridSpeedBonus = 0.08;
	public double fullMaxHealthBonus = 8.0;
	public double fullArmor = 4.0;
	public double hybridCameraDistance = 1.0;
	public double fullCameraDistance = 7.0;

	// ---- vol (endurance : 1 point = 1 tick de vol normal)
	public double staminaBase = 400.0;
	public double staminaMasteryBonus = 0.8;
	public double staminaRegenGround = 3.0;
	public double staminaRegenGlide = 0.15;
	public double staminaToTakeOff = 40.0;
	public double costHover = 1.3;
	public double costCruise = 1.0;
	public double costClimb = 1.6;
	public double costFast = 1.8;
	public double costGlide = 0.0;
	public double costDive = 0.0;
	public double costBrake = 0.8;
	/** Réduction des coûts à maîtrise maximale (0,3 = -30 %). */
	public double costMasteryReduction = 0.3;
	/** Vitesse maximale tolérée par le serveur (au-delà, avec une marge, le vol est coupé). */
	public double maxFlightSpeed = 2.6;

	// ---- Blue Bird : on pointe une cible, une grosse boule de feu (bleue et jaune) se forme, file jusqu'à elle et explose
	public float blueBirdDamageHybrid = 6.0F;
	public float blueBirdDamageFull = 8.0F;
	public double blueBirdSpeedHybrid = 1.9;
	public double blueBirdSpeedFull = 2.3;
	public double blueBirdRangeHybrid = 36.0;
	public double blueBirdRangeFull = 44.0;
	public double blueBirdKnockback = 0.7;
	public int blueBirdCooldown = 50;
	/** Rayon de l'explosion de la boule de feu (dégâts pleins au centre, 55 % au bord). */
	public double blueBirdExplosionRadiusHybrid = 2.6;
	public double blueBirdExplosionRadiusFull = 3.4;
	/** Guidage vers la cible pointée (0 = tout droit, 1 = suit parfaitement). */
	public double blueBirdHoming = 0.25;

	// ---- Hoo-in : toujours une chute en météore bleu jusqu'à l'impact. Du sol : bond puis chute (valeurs « Ground ») ;
	//      en vol : piqué depuis le ciel (valeurs « Air »).
	public float hooinGroundDamageHybrid = 13.0F;
	public float hooinGroundDamageFull = 17.0F;
	public float hooinAirDamageHybrid = 18.0F;
	public float hooinAirDamageFull = 24.0F;
	public double hooinGroundRadius = 3.0;
	public double hooinAirRadius = 3.8;
	public double hooinFullRadiusBonus = 1.0;
	public double hooinKnockback = 1.6;
	public double hooinAirRange = 34.0;
	public double hooinDiveSpeed = 2.2;
	/** Bond du Hoo-in lancé du sol : vitesse verticale de départ (1,0 = environ 5,5 blocs de haut). */
	public double hooinLeapPower = 1.0;
	/** Hoo-in lancé du sol : distance maximale du point d'impact visé. */
	public double hooinLeapRange = 14.0;
	public boolean hooinCrater = true;
	public double hooinCraterRadius = 1.6;
	public float hooinCraterMaxHardness = 3.0F;
	public int hooinCooldown = 240;
	/** Bonus de dégâts du Hoo-in si le Haki de l'Armement est actif (serre imprégnée). */
	public double hooinHakiBonus = 0.2;

	// ---- Tempête du Phénix
	public float stormWaveDamageHybrid = 4.0F;
	public float stormWaveDamageFull = 5.5F;
	public int stormWaves = 3;
	public double stormRadiusHybrid = 3.5;
	public double stormRadiusFull = 5.0;
	public double stormRangeHybrid = 28.0;
	public double stormRangeFull = 36.0;
	public int stormFeathersHybrid = 36;
	public int stormFeathersFull = 64;
	public int stormCooldown = 400;

	// ---- Ultime (touche V) : combo en cinématique, différent en forme hybride et en phénix complet (PhoenixUlt)
	/** Chaque coup du combo (griffures, coups de pied, vague de plumes ; la boule de feu du phénix vaut 1,6 coup). */
	public float ultHitDamageHybrid = 4.5F;
	public float ultHitDamageFull = 6.0F;
	/** Impact final (piqué en météore). */
	public float ultFinisherDamageHybrid = 18.0F;
	public float ultFinisherDamageFull = 26.0F;
	public double ultRangeHybrid = 20.0;
	public double ultRangeFull = 26.0;
	/** Rayon des coups autour de la cible, et de l'impact final. */
	public double ultHitRadius = 2.2;
	public double ultImpactRadiusHybrid = 4.5;
	public double ultImpactRadiusFull = 6.5;
	public double ultKnockback = 1.6;
	/** La cible visée (créature, jamais un joueur) est tenue sur la trajectoire du combo jusqu'à l'impact. */
	public boolean ultHoldTarget = true;
	public int ultCooldown = 900;

	// ---- bonus de maîtrise (à maîtrise maximale)
	public double masteryDamageBonus = 0.35;
	public double masteryRangeBonus = 0.25;
	public double masteryCooldownReduction = 0.25;

	// ---- régénération (passif, toutes formes)
	public boolean regenEnabled = true;
	/** Part des dégâts reçus qui se régénère (0,55 = 55 %), +regenMasteryBonus à maîtrise maximale. */
	public double regenRatio = 0.55;
	public double regenMasteryBonus = 0.3;
	public int regenDelay = 12;
	public double regenPerTick = 0.25;
	public double regenPerTickMastery = 0.15;
	public double regenMaxPerHit = 12.0;
	/** Réserve de flammes : PV régénérables au maximum avant de devoir se recharger. */
	public double regenReserveMax = 40.0;
	public double regenReserveRefillPerSecond = 0.6;
	/** Coups portés avec le Haki de l'Armement : seule cette part des dégâts se régénère. */
	public double regenHakiFactor = 0.35;

	private static PhoenixConfig instance = new PhoenixConfig();

	public static PhoenixConfig get() {
		return instance;
	}

	public static void load() {
		Path path = FabricLoader.getInstance().getConfigDir().resolve("minepiece-phoenix.json");
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		try {
			if (Files.exists(path)) {
				try (Reader reader = Files.newBufferedReader(path)) {
					PhoenixConfig loaded = gson.fromJson(reader, PhoenixConfig.class);
					if (loaded != null) {
						instance = loaded;
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Config Phénix illisible, valeurs par défaut utilisées.", e);
			instance = new PhoenixConfig();
		}
		instance.migrate();
		instance.sanitize();
		try (Writer writer = Files.newBufferedWriter(path)) {
			gson.toJson(instance, writer);
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Impossible d'écrire la config Phénix.", e);
		}
	}

	private static int clamp(int v, int a, int b) {
		return Math.max(a, Math.min(b, v));
	}

	private static double clamp(double v, double a, double b) {
		return Math.max(a, Math.min(b, v));
	}

	/** Mise à jour d'un ancien fichier : une valeur restée sur l'ancien défaut prend le nouveau (une valeur modifiée à la main est gardée). */
	private void migrate() {
		if (configVersion < 2) {
			if (fullCameraDistance == 3.5) fullCameraDistance = 7.0;    // le phénix complet est près de deux fois plus grand
			configVersion = 2;
		}
	}

	private void sanitize() {
		transformHybridTicks = clamp(transformHybridTicks, 20, 80);
		transformFullTicks = clamp(transformFullTicks, 40, 100);
		transformHybridToHumanTicks = clamp(transformHybridToHumanTicks, 10, 60);
		transformFullToHumanTicks = clamp(transformFullToHumanTicks, 20, 80);
		masteryMaxLevel = clamp(masteryMaxLevel, 2, 100);
		staminaBase = clamp(staminaBase, 40.0, 20000.0);
		maxFlightSpeed = clamp(maxFlightSpeed, 1.0, 6.0);
		hooinCraterRadius = clamp(hooinCraterRadius, 0.0, 4.0);
		hooinDiveSpeed = clamp(hooinDiveSpeed, 0.8, 3.0);
		hooinLeapPower = clamp(hooinLeapPower, 0.4, 1.6);
		hooinLeapRange = clamp(hooinLeapRange, 3.0, 40.0);
		stormWaves = clamp(stormWaves, 1, 6);
		stormFeathersHybrid = clamp(stormFeathersHybrid, 8, 160);
		stormFeathersFull = clamp(stormFeathersFull, 8, 200);
		regenRatio = clamp(regenRatio, 0.0, 1.0);
		regenHakiFactor = clamp(regenHakiFactor, 0.0, 1.0);
		blueBirdCooldown = clamp(blueBirdCooldown, 0, 2000);
		blueBirdExplosionRadiusHybrid = clamp(blueBirdExplosionRadiusHybrid, 0.5, 8.0);
		blueBirdExplosionRadiusFull = clamp(blueBirdExplosionRadiusFull, 0.5, 8.0);
		blueBirdHoming = clamp(blueBirdHoming, 0.0, 1.0);
		blueBirdSpeedHybrid = clamp(blueBirdSpeedHybrid, 0.4, 3.0);
		blueBirdSpeedFull = clamp(blueBirdSpeedFull, 0.4, 3.0);
		hooinCooldown = clamp(hooinCooldown, 0, 4000);
		stormCooldown = clamp(stormCooldown, 0, 6000);
		ultCooldown = clamp(ultCooldown, 0, 12000);
		ultRangeHybrid = clamp(ultRangeHybrid, 4.0, 40.0);
		ultRangeFull = clamp(ultRangeFull, 4.0, 48.0);
		ultHitRadius = clamp(ultHitRadius, 0.8, 6.0);
		ultImpactRadiusHybrid = clamp(ultImpactRadiusHybrid, 1.0, 10.0);
		ultImpactRadiusFull = clamp(ultImpactRadiusFull, 1.0, 14.0);
	}
}
