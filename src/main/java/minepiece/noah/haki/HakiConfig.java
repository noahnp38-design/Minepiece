package minepiece.noah.haki;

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
 * Réglages du Haki (config/minepiece-haki.json). Les tableaux [3] sont indexés par la maîtrise (niveau 1, 2, 3).
 * Énergie : 0..energyMax, coûts et consommations en points ; durées en ticks (20 = 1 s).
 */
public final class HakiConfig {
	/** Créatif : toutes les maîtrises au maximum (y compris le Haki des Rois) pour tout tester. */
	public boolean creativeAllMastery = true;

	// ---- énergie
	public double energyMax = 100.0;
	public double energyRegenPerSecond = 7.0;
	/** Délai avant que l'énergie remonte après la dernière dépense. */
	public int energyRegenDelay = 30;

	// ---- progression (XP nécessaire pour la maîtrise 2 puis 3 ; Armement / Observation commencent à 0 = non éveillés,
	//      sans XP tant qu'ils ne sont pas éveillés avec /haki set)
	/** XP pour passer aux maîtrises 2, 3, 4 et 5 de l'Armement. */
	public int[] armXp = {250, 600, 1100, 1800};
	public int[] obsXp = {200, 900};
	public int[] kingXp = {150, 600};
	/** Chance (unique, au premier passage) qu'un joueur naisse avec le Haki des Rois. Sinon : /haki eveil (opérateurs). */
	public double kingAwakenChance = 0.03;

	// ---- Armement
	// Durcissement des poings et des avant-bras (Busoshoku de base). Tableaux [5] indexés par la maîtrise 1..5.
	/** Énergie consommée chaque seconde tant que le Haki est actif (réduite de 15 % par niveau de maîtrise au-delà du 1er). */
	public double armDrainPerSecond = 1.6;
	/** Coût fixe de l'activation, et énergie minimale requise pour activer. */
	public double armActivationCost = 6.0;
	public double armMinEnergy = 10.0;
	/** Énergie consommée par coup de poing porté avec le Haki. */
	public double armHitCost = 0.8;
	/** Après épuisement de la réserve : délai (ticks) avant de pouvoir réactiver l'Armement. */
	public int armExhaustLock = 80;
	/** Délai minimal (ticks) entre deux bascules de la touche (évite les clignotements). */
	public int armToggleCooldown = 10;
	/** Coups de poing (main vide) : multiplicateur et bonus fixe (multiplié par la charge de la barre d'attaque). */
	public double[] armFistDamageMultiplier = {0.30, 0.40, 0.50, 0.65, 0.80};
	public double[] armFistFlatBonus = {1.0, 1.5, 2.0, 2.5, 3.0};
	/** Réduction des dégâts physiques reçus (coups, morsures, projectiles), plafonnée par armResistanceCap. */
	public double[] armPhysicalResistance = {0.10, 0.13, 0.16, 0.20, 0.24};
	public double armResistanceCap = 0.40;
	/** Coup critique : recul supplémentaire de la cible, secousse de caméra de l'attaquant (0 = aucune, 1 = très légère, max 3). */
	public double armCritKnockback = 0.55;
	public int armCritCameraShake = 1;
	/** Le Haki permet de toucher le corps réel des Logia (coups portés avec les poings recouverts). */
	public boolean armPiercesLogia = true;
	/**
	 * Sabres du mod (Shisui, Wado Ichimonji, Sandai Kitetsu, Enma) : la lame noircit (vague depuis la garde), et les coups portés
	 * avec eux profitent du bonus de dégâts et touchent les Logia. Les autres armes ne sont pas recouvertes.
	 */
	public boolean armCoatWeapons = true;

	// ---- Observation
	public double obsDrainPerSecond = 1.2;
	public double[] obsRadius = {16.0, 28.0, 40.0};
	public double[] dodgeChance = {0.30, 0.50, 0.70};
	public double futureDodgeChance = 0.90;
	public double futureDrainPerSecond = 3.5;
	public double autoDodgeCost = 12.0;
	public int autoDodgeCooldown = 30;
	public int futureDodgeCooldown = 14;
	public double dashCost = 10.0;
	public int dashCooldown = 16;
	public double dashStrength = 1.05;

	// ---- Rois
	/** Haki des Rois (1 niveau) : touche L MAINTENUE -> éclairs noirs et rouges qui assomment les ennemis. */
	public double kingStartCost = 15.0;
	public double kingHoldDrainPerSecond = 10.0;
	/** Intervalle (ticks) entre deux salves d'éclairs, et nombre de cibles par salve. */
	public int kingBoltInterval = 6;
	public int kingBoltTargets = 3;
	public double kingHoldRadius = 18.0;
	/** Intervalle (ticks) entre deux grands éclairs qui tombent du ciel autour du lanceur (effet seul, sans dégâts). */
	public int kingSkyBoltInterval = 8;
	/** Le sol se fissure sous le lanceur à l'ouverture (effet seul : aucun bloc n'est cassé, tout se referme ensuite). */
	public boolean kingGroundCracks = true;
	/** PV max au-dessous desquels un ennemi frappé par un éclair du Roi s'évanouit (au-dessus : il résiste). */
	public double kingHoldKoHealth = 100.0;
	/** Recharge après avoir relâché la touche. */
	public int kingCooldown = 200;
	public double kingCost = 45.0;
	public double[] kingRadius = {16.0, 26.0, 38.0};
	/** PV max au-dessous desquels un ennemi s'effondre (ennemis plus forts : ils résistent, simple pression). */
	public double[] kingKoHealth = {20.0, 60.0, 120.0};
	public int kingKoTicks = 140;
	/** Les joueurs sans aucune maîtrise avancée (Armement + Observation <= 2) et avec peu de PV peuvent s'évanouir. */
	public boolean kingKoPlayers = true;
	public double infuseDrainPerSecond = 4.0;
	public double infuseDamageBonus = 0.25;
	public int clashWindow = 30;

	/** 3 : refonte du Haki de l'Armement (poings et avant-bras, bonus de coups de poing, résistance physique). */
	// 4 : recouvrement des sabres du mod activé par défaut.
	public int configVersion = 4;

	private static HakiConfig instance = new HakiConfig();

	public static HakiConfig get() {
		return instance;
	}

	static double at(double[] a, int mastery) {
		return a[Math.max(0, Math.min(a.length - 1, mastery - 1))];
	}

	public static void load() {
		Path path = FabricLoader.getInstance().getConfigDir().resolve("minepiece-haki.json");
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		try {
			if (Files.exists(path)) {
				try (Reader reader = Files.newBufferedReader(path)) {
					HakiConfig loaded = gson.fromJson(reader, HakiConfig.class);
					if (loaded != null) {
						instance = loaded;
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Config du Haki illisible, valeurs par défaut utilisées.", e);
			instance = new HakiConfig();
		}
		instance.sanitize();
		try (Writer writer = Files.newBufferedWriter(path)) {
			gson.toJson(instance, writer);
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Impossible d'écrire la config du Haki.", e);
		}
	}

	private static double[] fix(double[] a, double[] def) {
		return a == null || a.length < 3 ? def : a;
	}

	private static double[] fix5(double[] a, double[] def) {
		return a == null || a.length < 5 ? def : a;
	}

	private void sanitize() {
		HakiConfig d = new HakiConfig();
		energyMax = Math.max(10.0, energyMax);
		armXp = armXp == null || armXp.length < 2 ? d.armXp : armXp;
		obsXp = obsXp == null || obsXp.length < 2 ? d.obsXp : obsXp;
		kingXp = kingXp == null || kingXp.length < 2 ? d.kingXp : kingXp;
		armXp = armXp.length < 4 ? d.armXp : armXp;
		armFistDamageMultiplier = fix5(armFistDamageMultiplier, d.armFistDamageMultiplier);
		armFistFlatBonus = fix5(armFistFlatBonus, d.armFistFlatBonus);
		armPhysicalResistance = fix5(armPhysicalResistance, d.armPhysicalResistance);
		armResistanceCap = Math.max(0.0, Math.min(0.9, armResistanceCap));
		armCritCameraShake = Math.max(0, Math.min(3, armCritCameraShake));
		armExhaustLock = Math.max(0, armExhaustLock);
		armToggleCooldown = Math.max(0, armToggleCooldown);
		armDrainPerSecond = Math.max(0.0, armDrainPerSecond);
		armHitCost = Math.max(0.0, armHitCost);
		armActivationCost = Math.max(0.0, armActivationCost);
		if (configVersion < 4) {
			armCoatWeapons = true;   // 4 : le Haki de l'Armement recouvre aussi les sabres du mod
		}
		configVersion = 4;
		kingBoltInterval = Math.max(2, kingBoltInterval);
		kingBoltTargets = Math.max(1, Math.min(10, kingBoltTargets));
		kingSkyBoltInterval = Math.max(4, kingSkyBoltInterval);
		obsRadius = fix(obsRadius, d.obsRadius);
		dodgeChance = fix(dodgeChance, d.dodgeChance);
		kingRadius = fix(kingRadius, d.kingRadius);
		kingKoHealth = fix(kingKoHealth, d.kingKoHealth);
		kingAwakenChance = Math.max(0.0, Math.min(1.0, kingAwakenChance));
		futureDodgeChance = Math.max(0.0, Math.min(0.98, futureDodgeChance));
		kingKoTicks = Math.max(20, kingKoTicks);
	}
}
