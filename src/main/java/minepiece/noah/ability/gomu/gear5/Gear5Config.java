package minepiece.noah.ability.gomu.gear5;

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
 * Toutes les valeurs du Gear 5 (Hito Hito no Mi, modèle Nika) au même endroit : config/minepiece-gear5.json, créé au
 * premier lancement et complété à chaque mise à jour. Durées en secondes, distances en blocs, dégâts en points de vie.
 * Le serveur est seul juge (conditions, durées, recharges, dégâts, impulsions) ; la partie « visuel » est lue par chaque
 * client pour lui seul (niveau graphique, subdivisions du terrain).
 */
public final class Gear5Config {
	public static final int VERSION = 1;
	public int version = VERSION;

	// ------------------------------------------------------------------ transformation
	public int activeSeconds = 120;
	public int cooldownSeconds = 300;
	public int exhaustionSeconds = 20;
	/** Sortie : percussions lentes, vapeur qui retombe, corps qui se dégonfle. */
	public double exitSeconds = 3.0;
	/** Activations manuelles (après le premier éveil) : transition courte, sans résurrection ni soin. */
	public double transitionSeconds = 2.5;

	// ------------------------------------------------------------------ bonus (retirés à la sortie, jamais cumulés)
	public double physicalDamageBonus = 0.60;
	public double speedBonus = 0.35;
	public double damageResistance = 0.30;
	public double jumpHeightFactor = 3.0;
	public boolean fallDamageImmunity = true;

	// ------------------------------------------------------------------ terrain et déplacements
	public double walkFootRadius = 1.5;
	public double walkFootDepth = 0.18;
	public double sprintFootRadius = 2.5;
	public double sprintFootDepth = 0.35;
	public double jumpCompressDepth = 0.5;
	/** Rebond à l'atterrissage si saut maintenu : part de la vitesse verticale rendue, et plafond (blocs / tick). */
	public double landingReboundShare = 0.55;
	public double landingReboundCap = 1.6;
	/** Super saut (accroupi + saut maintenus) : hauteur visée à 0,5 / 1 / 2 / 3 s de charge. */
	public double[] superJumpHeights = {5.0, 10.0, 20.0, 35.0};
	public double wallRunSeconds = 3.0;
	/**
	 * Vitesse horizontale (blocs / tick, élan au moment du déplacement) au-dessus de laquelle on court sur l'eau : le sprint
	 * du Gear 5 donne ~0,38 au sol et ~0,23 au premier pas en l'air au bord de l'eau ; relâcher l'élan la fait tomber sous le
	 * seuil en un tick (on coule).
	 */
	public double waterRunSpeed = 0.2;
	public double wallBounceSpeed = 0.42;
	/** Bouclier de terrain : largeur, hauteur, durée max. */
	public double shieldWidth = 6.0;
	public double shieldHeight = 4.0;
	public double shieldSeconds = 5.0;
	public double shieldDistance = 2.6;

	// ------------------------------------------------------------------ combo clic gauche
	public double comboWindowSeconds = 1.2;
	public double comboFinisherRadius = 4.0;
	public double comboFinisherKnockback = 1.6;

	// ------------------------------------------------------------------ W : Gigant
	public double gigantSeconds = 15.0;
	public int gigantCooldownSeconds = 45;
	public double gigantHeight = 10.0;
	public double gigantGrowSeconds = 1.5;
	public double gigantStepRadius = 6.0;
	public double gigantStepPush = 0.9;

	// ------------------------------------------------------------------ X : Kaminari
	public int kaminariCooldownSeconds = 12;
	public double kaminariRange = 64.0;
	public double kaminariMaxHoldSeconds = 4.0;
	public double kaminariDamage = 18.0;
	public double kaminariChargedDamage = 32.0;
	public double kaminariRadius = 4.5;

	// ------------------------------------------------------------------ C : Dawn Gatling
	public double gatlingMaxSeconds = 4.0;
	public int gatlingCooldownSeconds = 18;
	public double gatlingRange = 9.0;
	public double gatlingConeDegrees = 28.0;
	/** Dégâts serveur : un coup tous les N ticks (indépendant du nombre de poings dessinés). */
	public int gatlingHitEveryTicks = 3;
	public double gatlingHitDamage = 2.5;
	public double gatlingFinalDamage = 14.0;
	public double gatlingFinalKnockback = 2.4;

	// ------------------------------------------------------------------ V : Bajrang Gun
	public double bajrangMaxSeconds = 6.0;
	public int bajrangCooldownSeconds = 90;
	/** Diamètre du poing visé à chaque seconde de charge (interpolé). */
	public double[] bajrangDiameters = {3.0, 6.0, 10.0, 15.0, 20.0, 25.0};
	public double bajrangRange = 72.0;
	public double bajrangDamage = 60.0;
	public double bajrangKnockback = 4.0;
	/** Dégâts permanents au terrain : désactivés par défaut (le paysage revient toujours). */
	public boolean bajrangPermanentTerrain = false;

	// ------------------------------------------------------------------ visuel (chaque client)
	/** 0 : bas, 1 : moyen, 2 : haut. Réduit subdivisions, détails et effets lointains. */
	public int graphicsLevel = 2;
	/** Distance au-delà de laquelle les effets d'un autre joueur se simplifient. */
	public double detailDistance = 48.0;

	private static Gear5Config instance;

	public static Gear5Config get() {
		if (instance == null) {
			instance = load();
		}
		return instance;
	}

	public static int ticks(double seconds) {
		return (int) Math.round(seconds * 20.0);
	}

	private static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve("minepiece-gear5.json");
	}

	private static Gear5Config load() {
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		Path file = path();
		Gear5Config config = null;
		if (Files.exists(file)) {
			try (Reader reader = Files.newBufferedReader(file)) {
				config = gson.fromJson(reader, Gear5Config.class);
			} catch (Exception e) {
				MinePiece.LOGGER.warn("minepiece-gear5.json illisible, valeurs par défaut utilisées : {}", e.toString());
			}
		}
		if (config == null) {
			config = new Gear5Config();
		}
		config.sanitize();
		try (Writer writer = Files.newBufferedWriter(file)) {
			gson.toJson(config, writer);
		} catch (IOException e) {
			MinePiece.LOGGER.warn("Impossible d'écrire minepiece-gear5.json : {}", e.toString());
		}
		return config;
	}

	public void save() {
		sanitize();
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		try (Writer writer = Files.newBufferedWriter(path())) {
			gson.toJson(this, writer);
		} catch (IOException e) {
			MinePiece.LOGGER.warn("Impossible d'écrire minepiece-gear5.json : {}", e.toString());
		}
	}

	private void sanitize() {
		Gear5Config d = new Gear5Config();
		version = VERSION;
		activeSeconds = clamp(activeSeconds, 10, 3600);
		cooldownSeconds = clamp(cooldownSeconds, 0, 36000);
		exhaustionSeconds = clamp(exhaustionSeconds, 0, 600);
		exitSeconds = clamp(exitSeconds, 0.5, 10.0);
		transitionSeconds = clamp(transitionSeconds, 0.5, 10.0);
		physicalDamageBonus = clamp(physicalDamageBonus, 0.0, 5.0);
		speedBonus = clamp(speedBonus, 0.0, 3.0);
		damageResistance = clamp(damageResistance, 0.0, 0.95);
		jumpHeightFactor = clamp(jumpHeightFactor, 1.0, 10.0);
		if (superJumpHeights == null || superJumpHeights.length != 4) {
			superJumpHeights = d.superJumpHeights;
		}
		if (bajrangDiameters == null || bajrangDiameters.length != 6) {
			bajrangDiameters = d.bajrangDiameters;
		}
		for (int i = 0; i < superJumpHeights.length; i++) {
			superJumpHeights[i] = clamp(superJumpHeights[i], 1.0, 120.0);
		}
		for (int i = 0; i < bajrangDiameters.length; i++) {
			bajrangDiameters[i] = clamp(bajrangDiameters[i], 1.0, 50.0);
		}
		gigantHeight = clamp(gigantHeight, 3.0, 30.0);
		gigantSeconds = clamp(gigantSeconds, 2.0, 120.0);
		gatlingHitEveryTicks = clamp(gatlingHitEveryTicks, 1, 20);
		graphicsLevel = clamp(graphicsLevel, 0, 2);
		shieldWidth = clamp(shieldWidth, 2.0, 12.0);
		shieldHeight = clamp(shieldHeight, 1.0, 8.0);
		shieldSeconds = clamp(shieldSeconds, 0.5, 20.0);
	}

	private static int clamp(int v, int lo, int hi) {
		return Math.max(lo, Math.min(hi, v));
	}

	private static double clamp(double v, double lo, double hi) {
		return Double.isNaN(v) ? lo : Math.max(lo, Math.min(hi, v));
	}
}
