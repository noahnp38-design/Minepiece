package minepiece.noah.ability.mera;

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
 * Réglages du Mera Mera no Mi (refonte : Higan, Hibashira, Hiken, Dai Enkai : Entei) : config/minepiece-mera.json.
 * Créé au premier lancement, complété à chaque mise à jour, valeurs absurdes corrigées. Durées en ticks (20 = 1 s).
 * Les temps de recharge se règlent ici (ils remplacent ceux de DevilFruit pour ce fruit).
 * (Le Bomu Bomu no Mi a ses propres réglages de blocs : config/minepiece-bomu.json.)
 */
public final class MeraConfig {
	// ------------------------------------------------------------------ général
	/** false = aucune attaque du Mera ne casse de bloc (effets visuels, feu et dégâts conservés). */
	public boolean destroyBlocks = true;
	/** Les blocs plus durs que ça résistent (pierre 1,5 ; obsidienne 50). */
	public float maxBlockHardness = 10.0F;
	/** Coffres, fourneaux... sont épargnés tant que c'est false. */
	public boolean destroyBlockEntities = false;
	/** Plafond de blocs détruits par explosion (protège contre les lags). */
	public int maxBlocksPerExplosion = 6000;
	/** Blocs détruits par tick : la destruction s'étale sur plusieurs ticks. */
	public int blocksPerTick = 400;
	/** true = de vrais blocs de feu restent au sol (pilier, explosions). Faux par défaut depuis la refonte toon : le brasier est
	 * dessiné par le client (sans la fumée noire des blocs de feu) ; les créatures touchées brûlent toujours. */
	public boolean setFires = false;
	/** Durée pendant laquelle les créatures touchées brûlent (secondes). */
	public int burnSeconds = 8;
	/** Multiplicateur global de tous les dégâts du fruit. */
	public double damageMultiplier = 1.0;
	/** Haki de l'Armement actif chez le lanceur : dégâts x hakiMultiplier (le feu garde sa couleur). */
	public double hakiMultiplier = 1.25;
	/** Distance d'envoi des effets 3D aux joueurs (blocs) ; l'Entei est envoyé deux fois plus loin. */
	public double fxRange = 160.0;
	/** Énergie : fatigue (comme courir / sauter, consomme la faim) ajoutée à chaque technique. 0 = gratuit. */
	public float higanExhaustion = 1.0F;
	public float hibashiraExhaustion = 3.0F;
	public float hikenExhaustion = 3.0F;
	public float enteiExhaustion = 8.0F;

	// ------------------------------------------------------------------ W : Higan (balles de feu)
	public int higanCooldownTicks = 70;
	/** Nombre de balles par salve (une toutes les 3 ticks). */
	public int higanShots = 10;
	public double higanDamage = 3.5;
	public double higanSpeed = 2.6;
	/** Portée (blocs). */
	public double higanRange = 70.0;
	/** Rayon de la balle (collision). */
	public double higanRadius = 0.3;
	/** Rayon de la petite explosion à l'impact (dégâts de zone réduits). */
	public double higanBlastRadius = 1.6;
	public int higanBurnSeconds = 3;
	/** Dispersion des tirs (0 = parfaitement précis). */
	public double higanSpread = 0.012;

	// ------------------------------------------------------------------ X : Hibashira (pilier de feu)
	public int hibashiraCooldownTicks = 260;
	/** Distance max du point visé (le pilier jaillit au sol, là où le joueur regarde). */
	public double hibashiraRange = 18.0;
	public double hibashiraRadius = 3.6;
	public double hibashiraHeight = 30.0;
	/** Durée du pilier une fois sorti (ticks), dissipation comprise. */
	public int hibashiraDuration = 70;
	/** Dégâts infligés toutes les 5 ticks aux créatures dans le pilier. */
	public double hibashiraDamage = 6.0;
	/** Projection vers le haut au premier contact. */
	public double hibashiraLaunch = 1.15;
	/** Aspiration de la tornade : force qui tire les créatures proches vers la colonne et les fait tourner (0 = aucune). */
	public double hibashiraPull = 0.14;

	// ------------------------------------------------------------------ C : Hiken (poing de feu)
	public int hikenCooldownTicks = 200;
	public double hikenSpeed = 1.9;
	public double hikenRange = 60.0;
	/** Rayon du poing (collision : il traverse les ennemis). */
	public double hikenRadius = 5.0;
	/** Dégâts à chaque ennemi traversé. */
	public double hikenDamage = 30.0;
	public double hikenKnockback = 3.2;
	/** Explosion au contact d'un obstacle (ou en fin de course). */
	public double hikenBlastRadius = 11.0;
	public double hikenBlastDamage = 24.0;
	/** Rayon du cratère (blocs détruits). */
	public double hikenCraterRadius = 6.0;

	// ------------------------------------------------------------------ V : Dai Enkai : Entei (version d origine)
	public int enteiCooldownTicks = 900;
	/** Relâcher avant cette charge = annulé sans recharge. */
	public int enteiMinChargeTicks = 10;
	public int enteiMaxChargeTicks = 120;
	public double enteiSpeed = 0.9;
	public double enteiMinRadius = 1.2;
	public double enteiMaxRadius = 6.5;
	public double enteiMinBlastRadius = 6.0;
	public double enteiMaxBlastRadius = 16.0;
	public double enteiMinDamage = 30.0;
	public double enteiMaxDamage = 120.0;

	// ---- explosion de feu de l Entei (FireExplosion d origine)
	/** Probabilité qu un bloc du bord du cratère prenne feu. */
	public double fireChance = 0.30;
	/** Flammes posées autour de l explosion (nombre d essais par bloc² de rayon). */
	public double fireDensity = 1.5;
	/** Durée du brasier qui reste sur la zone après l explosion (ticks) : il enflamme tout ce qui y entre. */
	public int blazeTicks = 100;
	/** Nombre max d effets actifs en même temps (projectiles, ondes, destructions...). */
	public int maxActiveEffects = 400;

	public int configVersion = 8;

	private static MeraConfig instance = new MeraConfig();

	public static MeraConfig get() {
		return instance;
	}

	public static void load() {
		Path path = FabricLoader.getInstance().getConfigDir().resolve("minepiece-mera.json");
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		try {
			if (Files.exists(path)) {
				try (Reader reader = Files.newBufferedReader(path)) {
					MeraConfig loaded = gson.fromJson(reader, MeraConfig.class);
					// fichier de l'ancien Mera (Fire Gun / Hiken / Entei) : on repart des nouvelles valeurs par défaut,
					// en gardant les réglages généraux
					if (loaded != null && loaded.configVersion < 2) {
						MeraConfig fresh = new MeraConfig();
						fresh.destroyBlocks = loaded.destroyBlocks;
						fresh.maxBlockHardness = loaded.maxBlockHardness;
						fresh.destroyBlockEntities = loaded.destroyBlockEntities;
						fresh.setFires = loaded.setFires;
						fresh.damageMultiplier = loaded.damageMultiplier;
						loaded = fresh;
					}
					// v3 : Hiken plus massif et plus puissant (seulement si les anciennes valeurs par défaut n ont pas été changées)
					if (loaded != null && loaded.configVersion < 3) {
						MeraConfig d = new MeraConfig();
						if (loaded.hikenRadius == 2.2) loaded.hikenRadius = d.hikenRadius;
						if (loaded.hikenDamage == 22.0) loaded.hikenDamage = d.hikenDamage;
						if (loaded.hikenKnockback == 2.4) loaded.hikenKnockback = d.hikenKnockback;
						if (loaded.hikenBlastRadius == 6.5) loaded.hikenBlastRadius = d.hikenBlastRadius;
						if (loaded.hikenBlastDamage == 16.0) loaded.hikenBlastDamage = d.hikenBlastDamage;
						if (loaded.hikenCraterRadius == 3.5) loaded.hikenCraterRadius = d.hikenCraterRadius;
						if (loaded.hikenSpeed == 1.7) loaded.hikenSpeed = d.hikenSpeed;
						loaded.configVersion = 3;
					}
					// v4 : retour au Dai Enkai : Entei d origine (ses réglages reprennent les valeurs d origine)
					if (loaded != null && loaded.configVersion < 4) {
						MeraConfig d = new MeraConfig();
						loaded.enteiMinChargeTicks = d.enteiMinChargeTicks;
						loaded.enteiMaxChargeTicks = d.enteiMaxChargeTicks;
						loaded.enteiSpeed = d.enteiSpeed;
						loaded.enteiMinRadius = d.enteiMinRadius;
						loaded.enteiMaxRadius = d.enteiMaxRadius;
						loaded.enteiMinBlastRadius = d.enteiMinBlastRadius;
						loaded.enteiMaxBlastRadius = d.enteiMaxBlastRadius;
						loaded.enteiMinDamage = d.enteiMinDamage;
						loaded.enteiMaxDamage = d.enteiMaxDamage;
						if (loaded.maxActiveEffects <= 0) loaded.maxActiveEffects = d.maxActiveEffects;
						if (loaded.blazeTicks == 0 && loaded.fireChance == 0) {
							loaded.fireChance = d.fireChance;
							loaded.fireDensity = d.fireDensity;
							loaded.blazeTicks = d.blazeTicks;
						}
						loaded.configVersion = 4;
					}
					// v5 : refonte toon, les blocs de feu vanilla (et leur fumée noire) sont remplacés par le brasier dessiné
					if (loaded != null && loaded.configVersion < 5) {
						loaded.setFires = false;
						loaded.configVersion = 5;
					}
					// v6 : Hibashira en tornade de feu, plus haute (seulement si l'ancienne hauteur par défaut n'a pas été changée)
					if (loaded != null && loaded.configVersion < 6) {
						if (loaded.hibashiraHeight == 24.0) loaded.hibashiraHeight = 30.0;
						if (loaded.hibashiraPull == 0.0) loaded.hibashiraPull = 0.08;
						loaded.configVersion = 6;
					}
					// v7 : aspiration de la tornade renforcée (si l'ancienne valeur par défaut n'a pas été changée)
					if (loaded != null && loaded.configVersion < 7) {
						if (loaded.hibashiraPull == 0.08) loaded.hibashiraPull = 0.14;
						loaded.configVersion = 7;
					}
					// v8 : Hiken plus gros (poing, explosion et cratère ; seulement si les anciennes valeurs par défaut n'ont pas été changées)
					if (loaded != null && loaded.configVersion < 8) {
						if (loaded.hikenRadius == 3.0) loaded.hikenRadius = 5.0;
						if (loaded.hikenBlastRadius == 8.5) loaded.hikenBlastRadius = 11.0;
						if (loaded.hikenCraterRadius == 4.5) loaded.hikenCraterRadius = 6.0;
						loaded.configVersion = 8;
					}
					if (loaded != null) {
						instance = loaded;
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Config Mera Mera illisible, valeurs par défaut utilisées.", e);
			instance = new MeraConfig();
		}
		instance.sanitize();
		try (Writer writer = Files.newBufferedWriter(path)) {
			gson.toJson(instance, writer);
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Impossible d'écrire la config Mera Mera.", e);
		}
	}

	private void sanitize() {
		maxBlockHardness = (float) clamp(maxBlockHardness, 0.0, 1000.0);
		maxBlocksPerExplosion = clampI(maxBlocksPerExplosion, 0, 50000);
		blocksPerTick = clampI(blocksPerTick, 10, 5000);
		burnSeconds = clampI(burnSeconds, 0, 120);
		damageMultiplier = clamp(damageMultiplier, 0.0, 20.0);
		hakiMultiplier = clamp(hakiMultiplier == 0.0 ? 1.25 : hakiMultiplier, 1.0, 5.0);
		fxRange = clamp(fxRange, 32.0, 512.0);
		higanCooldownTicks = clampI(higanCooldownTicks, 0, 6000);
		higanShots = clampI(higanShots, 1, 60);
		higanDamage = clamp(higanDamage, 0.0, 200.0);
		higanSpeed = clamp(higanSpeed, 0.5, 6.0);
		higanRange = clamp(higanRange, 4.0, 200.0);
		higanRadius = clamp(higanRadius, 0.1, 2.0);
		higanBlastRadius = clamp(higanBlastRadius, 0.0, 6.0);
		higanSpread = clamp(higanSpread, 0.0, 0.3);
		hibashiraCooldownTicks = clampI(hibashiraCooldownTicks, 0, 6000);
		hibashiraRange = clamp(hibashiraRange, 2.0, 64.0);
		hibashiraRadius = clamp(hibashiraRadius, 1.0, 12.0);
		hibashiraHeight = clamp(hibashiraHeight, 4.0, 80.0);
		hibashiraDuration = clampI(hibashiraDuration, 20, 400);
		hibashiraDamage = clamp(hibashiraDamage, 0.0, 200.0);
		hibashiraLaunch = clamp(hibashiraLaunch, 0.0, 4.0);
		hibashiraPull = clamp(hibashiraPull, 0.0, 0.5);
		hikenCooldownTicks = clampI(hikenCooldownTicks, 0, 6000);
		hikenSpeed = clamp(hikenSpeed, 0.3, 5.0);
		hikenRange = clamp(hikenRange, 4.0, 200.0);
		hikenRadius = clamp(hikenRadius, 0.5, 10.0);
		hikenDamage = clamp(hikenDamage, 0.0, 500.0);
		hikenKnockback = clamp(hikenKnockback, 0.0, 8.0);
		hikenBlastRadius = clamp(hikenBlastRadius, 0.0, 20.0);
		hikenBlastDamage = clamp(hikenBlastDamage, 0.0, 500.0);
		hikenCraterRadius = clamp(hikenCraterRadius, 0.0, 12.0);
		enteiCooldownTicks = clampI(enteiCooldownTicks, 0, 12000);
		enteiMinChargeTicks = clampI(enteiMinChargeTicks, 1, 400);
		enteiMaxChargeTicks = clampI(enteiMaxChargeTicks, enteiMinChargeTicks + 1, 1200);
		enteiSpeed = clamp(enteiSpeed, 0.2, 4.0);
		enteiMinRadius = clamp(enteiMinRadius, 0.5, 20.0);
		enteiMaxRadius = clamp(enteiMaxRadius, enteiMinRadius, 24.0);
		enteiMinBlastRadius = clamp(enteiMinBlastRadius, 1.0, 48.0);
		enteiMaxBlastRadius = clamp(enteiMaxBlastRadius, enteiMinBlastRadius, 48.0);
		enteiMinDamage = clamp(enteiMinDamage, 0.0, 1000.0);
		enteiMaxDamage = clamp(enteiMaxDamage, enteiMinDamage, 1000.0);
		fireChance = clamp(fireChance, 0.0, 1.0);
		fireDensity = clamp(fireDensity, 0.0, 10.0);
		blazeTicks = clampI(blazeTicks, 0, 600);
		maxActiveEffects = clampI(maxActiveEffects, 20, 5000);
	}

	private static double clamp(double v, double lo, double hi) {
		return Double.isNaN(v) ? lo : Math.max(lo, Math.min(hi, v));
	}

	private static int clampI(int v, int lo, int hi) {
		return Math.max(lo, Math.min(hi, v));
	}
}
