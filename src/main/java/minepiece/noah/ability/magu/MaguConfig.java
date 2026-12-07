package minepiece.noah.ability.magu;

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
 * Réglages du Magu Magu no Mi (config/minepiece-magu.json), relus au démarrage du serveur. Toutes les statistiques des
 * quatre techniques (dégâts, portées, recharges, vitesses, nombre de météores, plafond de dégâts), des flaques de magma
 * et du passif Logia sont ici. Les flaques de lave et le feu du Ryusei Kazan sont des effets visuels temporaires (ils
 * brûlent quand même qui marche dedans) qui refroidissent et disparaissent : jamais de vraie lave ni de feu posé.
 * Version 2 (choix du joueur) : W et X portent plus loin, la pluie du Ryusei Kazan couvre une plus grande zone, tombe plus
 * dense et laisse une lave qui reste en feu ~20 s.
 * Version 3 (choix du joueur) : les attaques détruisent le terrain (terrainDamage = true) et le Ryusei Kazan creuse de
 * vrais cratères ; les zones protégées restent intactes (voir MaguTerrain).
 * Version 4 (choix du joueur) : cratères du Ryusei Kazan plus gros (rayon 7,5, profondeur 5,5 pour les plus gros météores).
 */
public final class MaguConfig {
	public static final int VERSION = 4;
	public int configVersion = VERSION;

	// ------------------------------------------------------------ W Dai Funka
	public double daiFunkaDamage = 28.0;
	public double daiFunkaRange = 55.0;
	public int daiFunkaCooldownTicks = 120;
	/** Vitesse du poing (blocs / tick). */
	public double daiFunkaSpeed = 2.0;
	/** Rayon de collision du poing (blocs) : il fait ~3 blocs de large. */
	public double daiFunkaHitRadius = 1.2;
	/** Rayon de l'explosion volcanique à l'impact. */
	public double daiFunkaBlastRadius = 3.5;
	public double daiFunkaKnockback = 1.6;

	// ------------------------------------------------------------ X Inugami Guren
	public double inugamiDamage = 36.0;
	public double inugamiRange = 45.0;
	public int inugamiCooldownTicks = 200;
	public double inugamiSpeed = 1.6;
	public double inugamiHitRadius = 1.3;
	public double inugamiBlastRadius = 3.0;
	public double inugamiKnockback = 1.3;
	/** Délai entre le contact (la mâchoire se referme) et l'explosion de magma, en ticks. */
	public int inugamiBiteTicks = 3;

	// ------------------------------------------------------------ C Meigo
	public double meigoDamage = 45.0;
	public double meigoRange = 5.0;
	public int meigoCooldownTicks = 240;
	/** Élan de l'avancée explosive (blocs / tick, une fois). */
	public double meigoDash = 0.75;
	public double meigoKnockback = 2.2;
	/** Rayon de l'explosion concentrée au point de contact (dégâts réduits autour de la cible principale). */
	public double meigoSplashRadius = 1.8;
	public double meigoSplashFactor = 0.35;

	// ------------------------------------------------------------ V Ryusei Kazan
	public double ryuseiRadius = 26.0;
	public int ryuseiCooldownTicks = 800;
	public int ryuseiMinMeteors = 12;
	public int ryuseiMaxMeteors = 18;
	/** Météores lancés à chaque coup de poing : la pluie est d'autant plus dense. */
	public int ryuseiMeteorsPerStrike = 2;
	/** Durée totale approximative de la pluie (ticks), du premier coup au dernier impact. */
	public int ryuseiDurationTicks = 160;
	public double ryuseiDamagePerImpact = 14.0;
	/** Plafond des dégâts cumulés de la pluie sur une même cible. */
	public double ryuseiMaxDamagePerTarget = 60.0;
	public double ryuseiImpactRadius = 3.0;
	/** Portée de la visée du centre de la zone. */
	public double ryuseiAimRange = 50.0;
	/** Hauteur de culmination des poings au-dessus du lanceur. */
	public double ryuseiApex = 26.0;
	/** Part des météores annoncés au sol (cercle rouge) avant l'impact. */
	public double ryuseiIndicatorChance = 0.6;
	public int ryuseiIndicatorTicks = 24;
	/** Durée de la lave laissée par la pluie (ticks) : elle reste en feu, brûle qui marche dedans, puis refroidit. */
	public int ryuseiLavaTicks = 400;
	/** Rayon de la flaque de lave en feu de chaque impact du Ryusei Kazan. */
	public double ryuseiLavaRadius = 2.4;

	// ------------------------------------------------------------ flaques de magma
	public boolean puddles = true;
	public int puddleMinTicks = 60;
	public int puddleMaxTicks = 100;
	/** Dégâts infligés toutes les puddleDamageInterval ticks à qui se tient dedans (pas le lanceur). */
	public double puddleDamage = 2.0;
	public int puddleDamageInterval = 10;
	public int puddleBurnSeconds = 2;
	public int maxPuddles = 140;

	// ------------------------------------------------------------ passif Logia
	/** Coups de poing / d'arme reçus sans Haki : l'attaquant au corps à corps se brûle au contact du magma. */
	public boolean logiaBurnsAttacker = true;
	public int logiaBurnSeconds = 3;
	public double logiaBurnDamage = 2.0;
	/** Dans l'eau ou sous la pluie : le magma se fige, l'intangibilité Logia ne fonctionne plus. */
	public boolean waterWeakness = true;
	/** Tag d'objet (granit marin) : un coup porté avec un tel objet touche le vrai corps. */
	public String seaStoneTag = "minepiece:seastone";

	// ------------------------------------------------------------ général
	/** Dégâts de toutes les techniques multipliés par ce facteur. */
	public double damageMultiplier = 1.0;
	/** Bonus par niveau du joueur (comme les autres fruits) : 1 + min(levelBonusMax, niveau * levelBonusPerLevel). */
	public double levelBonusPerLevel = 0.02;
	public double levelBonusMax = 1.0;
	/** Haki de l'Armement actif : magma plus dense. */
	public double hakiMultiplier = 1.25;
	/** Destruction du terrain par les impacts (cavités orientées, cratères du Ryusei Kazan). Les zones protégées restent intactes. */
	public boolean terrainDamage = true;
	/** Dureté maximale d'un bloc détruit (pierre 1,5, ardoise des abîmes 3 ; obsidienne 50 : jamais). */
	public double terrainMaxHardness = 10.0;
	/** Blocs creusés par tick, tous impacts confondus (étale le travail : pas de pic de lag). */
	public int terrainBlocksPerTick = 400;
	/** Plafond de blocs détruits par impact. */
	public int terrainMaxBlocksPerImpact = 1200;
	/** Paroi des cavités calcinée (magma, basalte, pierre noire, un peu d'obsidienne) et bourrelet autour des cratères. */
	public boolean terrainScorch = true;
	/** Cavité du Dai Funka : rayon, profondeur dans le sens du coup. */
	public double daiFunkaCraterRadius = 4.0;
	public double daiFunkaCraterDepth = 4.5;
	/** Cavité de l'Inugami Guren (la morsure arrache le terrain). */
	public double inugamiCraterRadius = 3.2;
	public double inugamiCraterDepth = 3.8;
	/** Trouée du Meigo : étroite mais profonde, dans l'axe du coup (derrière la cible). */
	public double meigoCraterRadius = 1.9;
	public double meigoCraterDepth = 5.5;
	/** Cratère du plus gros météore du Ryusei Kazan (les plus petits creusent ~50 % de ce rayon, ~60 % de cette profondeur). */
	public double ryuseiCraterRadius = 7.5;
	public double ryuseiCraterDepth = 5.5;
	/** Distance d'envoi des effets aux joueurs (blocs). */
	public double fxRange = 96.0;
	public double exhaustion = 2.0;

	private static MaguConfig instance = new MaguConfig();

	public static MaguConfig get() {
		return instance;
	}

	private static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve("minepiece-magu.json");
	}

	public static void load() {
		Path path = path();
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		instance = new MaguConfig();
		try {
			if (Files.exists(path)) {
				try (Reader reader = Files.newBufferedReader(path)) {
					MaguConfig loaded = gson.fromJson(reader, MaguConfig.class);
					if (loaded != null) {
						instance = loaded;
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Config Magu Magu illisible, valeurs par défaut utilisées.", e);
			instance = new MaguConfig();
		}
		instance.migrate();
		instance.configVersion = VERSION;
		instance.sanitize();
		save();
	}

	public static void save() {
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		try (Writer writer = Files.newBufferedWriter(path())) {
			gson.toJson(get(), writer);
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Impossible d'écrire la config Magu Magu.", e);
		}
	}

	/** Fichier d'une version plus ancienne : les anciennes valeurs par défaut prennent les nouvelles (le reste est gardé). */
	private void migrate() {
		if (configVersion < 2) {
			if (daiFunkaRange == 30.0) daiFunkaRange = 55.0;
			if (daiFunkaSpeed == 1.6) daiFunkaSpeed = 2.0;
			if (inugamiRange == 22.0) inugamiRange = 45.0;
			if (inugamiSpeed == 1.25) inugamiSpeed = 1.6;
			if (ryuseiRadius == 18.0) ryuseiRadius = 26.0;
			if (ryuseiAimRange == 40.0) ryuseiAimRange = 50.0;
			if (maxPuddles == 40) maxPuddles = 140;
		}
		if (configVersion < 3) {
			terrainDamage = true;   // le joueur a demandé que les attaques détruisent le terrain
		}
		if (configVersion < 4) {
			if (ryuseiCraterRadius == 5.0) ryuseiCraterRadius = 7.5;   // cratères plus gros (choix du joueur)
			if (ryuseiCraterDepth == 3.8) ryuseiCraterDepth = 5.5;
		}
	}

	private void sanitize() {
		daiFunkaRange = clamp(daiFunkaRange, 4, 80);
		inugamiRange = clamp(inugamiRange, 4, 80);
		meigoRange = clamp(meigoRange, 1.5, 12);
		ryuseiRadius = clamp(ryuseiRadius, 4, 48);
		ryuseiMeteorsPerStrike = (int) clamp(ryuseiMeteorsPerStrike, 1, 3);
		ryuseiLavaTicks = (int) clamp(ryuseiLavaTicks, 40, 1200);
		ryuseiLavaRadius = clamp(ryuseiLavaRadius, 0.8, 5);
		daiFunkaSpeed = clamp(daiFunkaSpeed, 0.3, 4);
		inugamiSpeed = clamp(inugamiSpeed, 0.3, 4);
		ryuseiMinMeteors = (int) clamp(ryuseiMinMeteors, 1, 31);
		ryuseiMaxMeteors = (int) clamp(ryuseiMaxMeteors, ryuseiMinMeteors, 31);
		ryuseiDurationTicks = (int) clamp(ryuseiDurationTicks, 60, 400);
		ryuseiApex = clamp(ryuseiApex, 8, 60);
		puddleMinTicks = (int) clamp(puddleMinTicks, 20, 400);
		puddleMaxTicks = (int) clamp(puddleMaxTicks, puddleMinTicks, 600);
		puddleDamageInterval = (int) clamp(puddleDamageInterval, 2, 100);
		maxPuddles = (int) clamp(maxPuddles, 0, 240);
		inugamiBiteTicks = (int) clamp(inugamiBiteTicks, 0, 10);
		daiFunkaCooldownTicks = Math.max(0, daiFunkaCooldownTicks);
		inugamiCooldownTicks = Math.max(0, inugamiCooldownTicks);
		meigoCooldownTicks = Math.max(0, meigoCooldownTicks);
		ryuseiCooldownTicks = Math.max(0, ryuseiCooldownTicks);
		fxRange = clamp(fxRange, 16, 512);
		terrainMaxHardness = clamp(terrainMaxHardness, 0, 1000);
		terrainBlocksPerTick = (int) clamp(terrainBlocksPerTick, 10, 5000);
		terrainMaxBlocksPerImpact = (int) clamp(terrainMaxBlocksPerImpact, 0, 20000);
		daiFunkaCraterRadius = clamp(daiFunkaCraterRadius, 0, 10);
		daiFunkaCraterDepth = clamp(daiFunkaCraterDepth, 0.5, 12);
		inugamiCraterRadius = clamp(inugamiCraterRadius, 0, 10);
		inugamiCraterDepth = clamp(inugamiCraterDepth, 0.5, 12);
		meigoCraterRadius = clamp(meigoCraterRadius, 0, 6);
		meigoCraterDepth = clamp(meigoCraterDepth, 0.5, 12);
		ryuseiCraterRadius = clamp(ryuseiCraterRadius, 0, 12);
		ryuseiCraterDepth = clamp(ryuseiCraterDepth, 0.5, 10);
		if (seaStoneTag == null || seaStoneTag.isBlank()) {
			seaStoneTag = "minepiece:seastone";
		}
	}

	private static double clamp(double v, double lo, double hi) {
		return Double.isNaN(v) ? lo : Math.max(lo, Math.min(hi, v));
	}

	/** Recharge réelle (ticks) d'une technique. */
	public int cooldown(int slot) {
		return switch (slot) {
			case 0 -> daiFunkaCooldownTicks;
			case 1 -> inugamiCooldownTicks;
			case 2 -> meigoCooldownTicks;
			default -> ryuseiCooldownTicks;
		};
	}
}
