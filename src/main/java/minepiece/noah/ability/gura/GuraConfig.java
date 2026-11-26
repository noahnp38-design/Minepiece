package minepiece.noah.ability.gura;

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
 * Réglages du Gura Gura no Mi : config/minepiece-gura.json (créé au premier lancement, complété à chaque mise à jour).
 * Les temps de recharge sont dans DevilFruit (comme pour les autres fruits).
 */
public final class GuraConfig {
	// ---- destruction du terrain
	/**
	 * true (par défaut) = destruction réelle : cratères, sol arraché, murs éventrés, bâtiments démolis par le Tsunami.
	 * Jamais dans les zones protégées : protections du monde et des mods de protection, Shells Town, village de départ.
	 * false = mode visuel : fissures, débris et ondes sans aucune modification du terrain.
	 */
	public boolean destroyTerrain = true;
	/** Rayon (blocs) autour du village de départ où rien n'est détruit : 0 par défaut (tout est destructible) ; 90 pour le protéger. */
	public double protectVillageRadius = 0.0;
	/** Dureté maximale d'un bloc arrachable (pierre 1,5 ; briques 2 ; fer 5 ; obsidienne 50 : jamais). */
	public float maxBlockHardness = 6.0F;
	/** Tsunami : blocs démolis au maximum par tick et par vague (limite les ralentissements). */
	public int tsunamiBlocksPerTick = 260;
	/** Blocs projetés (gravats qui retombent) au maximum par technique. */
	public int maxDebrisPerCast = 240;
	/** Rayon maximal d'un cratère (blocs) en mode destruction : limite les ralentissements. */
	public double maxCraterRadius = 7.0;

	// ---- dégâts (avant le bonus de maîtrise et de Haki)
	/** W Shima Yurashi : chaque ennemi sur la ligne de l'onde. */
	public double airCrackDamage = 15.0;
	/** X Kabutowari : la cible saisie, puis les ennemis tout proches de l'impact. */
	public double grabDamage = 22.0;
	public double grabAreaDamage = 12.0;
	/** C Gekishin : 1re pulsation (les suivantes : -25 % chacune). */
	public double ringDamage = 15.0;
	/** V Kaishin : chaque vague (une fois par ennemi et par vague). */
	public double tsunamiDamage = 18.0;
	public double passiveDamage = 2.5;

	// ---- portées (blocs)
	/** W : longueur du couloir de destruction. */
	public double airCrackRange = 20.0;
	/** X : portée de la saisie (élan compris), rayon de l'onde à l'impact, durée de l'étourdissement (ticks). */
	public double grabRange = 6.0;
	public double grabAreaRadius = 5.0;
	public int grabStunTicks = 40;
	/** C : rayon de la 3e pulsation (la plus large). */
	public double ringRadius = 11.0;
	/** V : le Tsunami demande au moins ce nombre de blocs d'eau près du joueur (échantillonnés sur 24 blocs autour). */
	public int tsunamiMinWater = 60;

	// ---- force des projections
	public double airCrackKnockback = 2.2;
	public double ringKnockback = 2.6;

	// ---- passif : petite onde de choc sur un coup puissant (attaque chargée) au corps à corps
	public boolean passiveEnabled = true;
	/** Recharge du passif (ticks). */
	public int passiveCooldown = 80;

	// ---- progression
	/** Niveau du joueur requis pour chaque technique : W, X, C, V (l'ultime se débloque tard). */
	public int[] unlockLevels = {1, 5, 12, 25};
	/** Bonus de puissance par niveau du joueur (0.012 = +1,2 % par niveau), plafonné à maxPowerBonus. */
	public double powerPerLevel = 0.012;
	public double maxPowerBonus = 0.6;
	/** Multiplicateur des dégâts quand le Haki de l'Armement est actif. */
	public double hakiMultiplier = 1.2;

	public int configVersion = 6;

	private static GuraConfig instance = new GuraConfig();

	public static GuraConfig get() {
		return instance;
	}

	public static void load() {
		Path path = FabricLoader.getInstance().getConfigDir().resolve("minepiece-gura.json");
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		try {
			if (Files.exists(path)) {
				try (Reader reader = Files.newBufferedReader(path)) {
					GuraConfig loaded = gson.fromJson(reader, GuraConfig.class);
					if (loaded != null) {
						instance = loaded;
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Config Gura Gura illisible, valeurs par défaut utilisées.", e);
			instance = new GuraConfig();
		}
		if (instance.configVersion < 2) {
			// version 2 (rework) : destruction réelle activée par défaut, zones protégées conservées
			instance.destroyTerrain = true;
			instance.configVersion = 2;
		}
		if (instance.configVersion < 3) {
			// version 3 : 4 techniques (W, X, C, V) au lieu de 6 ; nouveaux dégâts et portées
			GuraConfig d = new GuraConfig();
			instance.unlockLevels = d.unlockLevels;
			instance.airCrackDamage = d.airCrackDamage;
			instance.airCrackRange = d.airCrackRange;
			instance.grabDamage = d.grabDamage;
			instance.ringDamage = d.ringDamage;
			instance.ringRadius = d.ringRadius;
			instance.tsunamiDamage = d.tsunamiDamage;
			instance.configVersion = 3;
		}
		if (instance.configVersion < 4) {
			// version 4 : attaques plus destructrices (gravats, cratères, démolition du Tsunami)
			GuraConfig d = new GuraConfig();
			instance.maxCraterRadius = d.maxCraterRadius;
			instance.tsunamiBlocksPerTick = d.tsunamiBlocksPerTick;
			instance.maxDebrisPerCast = d.maxDebrisPerCast;
			instance.configVersion = 4;
		}
		if (instance.configVersion < 5) {
			// version 5 : plus de dégâts autour des impacts (onde de la saisie, pulsations du Gekishin)
			GuraConfig d = new GuraConfig();
			instance.grabAreaDamage = d.grabAreaDamage;
			instance.grabAreaRadius = d.grabAreaRadius;
			instance.ringDamage = d.ringDamage;
			instance.configVersion = 5;
		}
		if (instance.configVersion < 6) {
			// version 6 : le village de départ n'est plus protégé par défaut (les attaques détruisent partout, sauf Shells Town)
			instance.protectVillageRadius = 0.0;
			instance.maxDebrisPerCast = new GuraConfig().maxDebrisPerCast;
			instance.destroyTerrain = true;
			instance.configVersion = 6;
		}
		instance.sanitize();
		try (Writer writer = Files.newBufferedWriter(path)) {
			gson.toJson(instance, writer);
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Impossible d'écrire la config Gura Gura.", e);
		}
	}

	private void sanitize() {
		maxCraterRadius = clamp(maxCraterRadius, 0.0, 8.0);
		grabRange = clamp(grabRange, 2.0, 10.0);
		grabAreaRadius = clamp(grabAreaRadius, 0.0, 8.0);
		grabStunTicks = Math.max(0, Math.min(200, grabStunTicks));
		protectVillageRadius = clamp(protectVillageRadius, 0.0, 512.0);
		maxBlockHardness = Math.max(0.0F, Math.min(50.0F, maxBlockHardness));
		tsunamiBlocksPerTick = Math.max(0, Math.min(2000, tsunamiBlocksPerTick));
		maxDebrisPerCast = Math.max(0, Math.min(400, maxDebrisPerCast));
		airCrackRange = clamp(airCrackRange, 4.0, 32.0);
		ringRadius = clamp(ringRadius, 3.0, 20.0);
		tsunamiMinWater = Math.max(0, Math.min(2000, tsunamiMinWater));
		passiveCooldown = Math.max(10, Math.min(1200, passiveCooldown));
		powerPerLevel = clamp(powerPerLevel, 0.0, 0.1);
		maxPowerBonus = clamp(maxPowerBonus, 0.0, 3.0);
		hakiMultiplier = clamp(hakiMultiplier, 1.0, 3.0);
		if (unlockLevels == null || unlockLevels.length != 4) {
			unlockLevels = new int[] {1, 5, 12, 25};
		}
	}

	private static double clamp(double v, double lo, double hi) {
		return Math.max(lo, Math.min(hi, v));
	}
}
