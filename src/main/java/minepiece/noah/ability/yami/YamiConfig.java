package minepiece.noah.ability.yami;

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
 * Réglages du Yami Yami no Mi : config/minepiece-yami.json (créé au premier lancement, complété à chaque mise à jour).
 * Dégâts de base (avant le bonus de niveau et le Haki de l'Armement), portées, durées, recharges et sceau des fruits.
 * La densité des particules et la secousse de caméra sont celles de config/minepiece-zushi.json (réglages communs).
 */
public final class YamiConfig {
	/** Multiplicateur global des dégâts du fruit. */
	public double damageMultiplier = 1.0;
	/** Recharges réelles (ticks, 20 = 1 s) : W, X, C, V. */
	public int[] cooldowns = {140, 300, 400, 1200};

	// ---- progression
	/** Niveau du joueur requis pour chaque technique : W, X, C, V (V, le Soleil Noir, est l'ultime : il se débloque tard ; la Tornade des Ténèbres (C) est une technique normale). */
	public int[] unlockLevels = {1, 6, 12, 25};
	/** Bonus de puissance par niveau du joueur (0.012 = +1,2 % par niveau), plafonné à maxPowerBonus. */
	public double powerPerLevel = 0.012;
	public double maxPowerBonus = 0.6;
	/** Multiplicateur des dégâts quand le Haki de l'Armement est actif. */
	public double hakiMultiplier = 1.2;

	// ---- passif : corps des ténèbres
	/**
	 * Dégâts reçus x painMultiplier : les ténèbres attirent tout, même la douleur (Barbe Noire ne peut pas devenir
	 * intangible comme les autres Logia). 1.0 = aucun malus.
	 */
	public double painMultiplier = 1.1;
	/** Un coup au corps à corps du joueur scelle le fruit de la cible pendant ce nombre de ticks (0 = désactivé). */
	public int touchSealTicks = 60;
	/** Délai minimal entre deux sceaux par contact sur la même cible (ticks) : pas de sceau permanent en frappant vite. */
	public int touchSealRetrigger = 100;
	/** Volutes de ténèbres autour des pieds du joueur. */
	public boolean darkAura = true;
	/** Aura de fumée noire autour du corps et au-dessus quand le joueur utilise une technique. */
	public boolean attackAura = true;
	/** L'aura reste ce nombre de ticks après le lancement (et tant que la technique est en cours). */
	public int attackAuraTicks = 40;

	// ---- W : Kurouzu (main gauche : tourbillon noir qui aspire la cible jusqu'au bras, puis coup de poing du droit)
	public double kurouzuRange = 20.0;
	/** Tolérance de visée (rayon autour de la ligne de visée, blocs). */
	public double kurouzuAimRadius = 1.6;
	/** Vitesse maximale d'aspiration de la cible (blocs par tick). */
	public double kurouzuPullSpeed = 1.2;
	/** Durée maximale de l'aspiration (ticks) : au-delà, la cible est collée au bras là où elle est arrivée. */
	public int kurouzuPullTicks = 30;
	/** Temps pendant lequel la cible reste collée au bras gauche avant le coup de poing (ticks). */
	public int kurouzuHoldTicks = 10;
	/** Sans cible, le tourbillon tourne dans la main ce nombre de ticks puis se referme. */
	public int kurouzuEmptyTicks = 16;
	/** Taille du tourbillon (1 = environ 2,4 blocs de diamètre pour le grand disque ; 1,25 = 3 blocs). */
	public double kurouzuVortexScale = 1.25;
	/** Dégâts du coup de poing. */
	public double kurouzuPunchDamage = 14.0;
	/** Projection de la cible par le coup de poing (blocs par tick). */
	public double kurouzuPunchKnockback = 2.0;
	/** Le fruit de la cible collée au bras est scellé pendant ce nombre de ticks. */
	public int kurouzuSealTicks = 100;
	/** Attaques de fruit en vol (Hiken, Pheasant Beak...) happées par le tourbillon : distance maximale (blocs). */
	public double kurouzuCatchRange = 14.0;
	/** ... et demi-angle du cône devant le tourbillon (degrés). */
	public double kurouzuCatchAngle = 40.0;
	/** Durée d'engloutissement d'une attaque moyenne (ticks) ; une grosse attaque met plus longtemps (jusqu'à x2,5). */
	public int kurouzuEngulfTicks = 40;

	// ---- X : Black Hole (touche MAINTENUE : la main droite au sol, une marée de ténèbres recouvre le terrain et l'engloutit)
	/** Rayon maximal de la marée de ténèbres (blocs) : elle grandit tant que la touche est maintenue, jusqu'ici. */
	public double blackHoleMaxRadius = 32.0;
	/** Vitesse d'expansion du rayon (blocs par tick tant que la touche est maintenue). */
	public double blackHoleGrowth = 0.22;
	/** Durée maximale de maintien (ticks) : au-delà, les ténèbres se retirent d'elles-mêmes. */
	public int blackHoleMaxHoldTicks = 400;
	/** Durée du retrait des ténèbres vers le joueur après le relâchement (ticks). */
	public int blackHoleRetractTicks = 30;
	/** Dénivelé maximal que les ténèbres franchissent d'une colonne à la voisine (montée, blocs). */
	public int blackHoleMaxStepUp = 3;
	/** ... et descente maximale (blocs). */
	public int blackHoleMaxStepDown = 8;
	/** Colonnes de terrain recouvertes au plus par tick (propagation progressive). */
	public int blackHoleCellsPerTick = 220;
	/** Un endroit recouvert depuis ce nombre de ticks commence à être englouti. */
	public int blackHoleAbsorbDelay = 8;
	/** Budget d'aspiration par tick (1 = un bloc ordinaire ; feuilles et plantes coûtent moins, la pierre plus). */
	public double blackHoleBudgetPerTick = 5.0;
	/** Hauteur maximale au-dessus des ténèbres où les blocs sont aspirés (arbres, blocs posés). */
	public int blackHoleScanHeight = 24;
	/** Les ténèbres rongent aussi la couche de terrain naturel sous elles (herbe, terre, sable, pierre...). */
	public boolean blackHoleEatGround = true;
	/** ... sur au plus ce nombre de couches. */
	public int blackHoleGroundLayers = 1;
	/** Rayon autour du joueur où le sol n'est jamais rongé (il reste debout sur son sol). */
	public double blackHoleSafeRadius = 2.5;
	/** Dureté maximale d'un bloc aspiré (pierre 1,5 ; minerais 3 ; obsidienne 50 : jamais). */
	public double blackHoleMaxHardness = 3.0;
	/** Blocs jamais aspirés (identifiants). Les blocs à contenu (coffres, fours...) ne le sont jamais. */
	public String[] blackHoleBlacklist = {"minecraft:spawner", "minecraft:budding_amethyst", "minecraft:reinforced_deepslate"};
	/** Capacité de la réserve des ténèbres (blocs et objets absorbés). Pleine : plus rien n'est absorbé. */
	public int reserveCapacity = 1000;
	/** Dégâts toutes les demi-secondes aux créatures prises dans les ténèbres. */
	public double blackHoleTickDamage = 1.5;
	/** Attraction des créatures vers le joueur (blocs par tick). */
	public double blackHolePull = 0.12;
	/** Durée pour qu'une créature s'enfonce entièrement et soit engloutie (ticks). */
	public int blackHoleSwallowTicks = 70;
	/** Les créatures entièrement enfoncées sont englouties (tuées par les ténèbres, comptées dans la réserve). */
	public boolean blackHoleSwallowMobs = true;
	/** Les créatures nommées et les animaux apprivoisés ne sont jamais engloutis (seulement retenus). */
	public boolean blackHoleSpareNamed = true;
	/** Joueurs pris dans les ténèbres : "sink" (enfoncés jusqu'à la taille, retenus, rongés), "slow" (ralentis), "ignore". */
	public String blackHolePlayers = "sink";
	/** Créatures à plus de bossHealth points de vie (et boss : dragon, Wither, Warden) : seulement ralenties. */
	public double bossHealth = 150.0;
	/** Effet Darkness pour les joueurs pris dans les ténèbres. */
	public boolean blackHoleDarkness = true;

	// ---- V : Soleil Noir (ULTIME, touche MAINTENUE : la sphère grossit au-dessus de la main, relâcher la lance)
	/** Durée de charge jusqu'à 100 % (ticks, 20 = 1 s). */
	public int sunChargeTicks = 100;
	/** Durée maximale de maintien une fois chargé à 100 % (ticks) : au-delà, le Soleil Noir part tout seul. */
	public int sunMaxHoldTicks = 200;
	/** Diamètre de la sphère (blocs) à 0 %, 25 %, 50 %, 75 % et 100 % de charge (interpolé en douceur). */
	public double[] sunDiameters = {0.7, 2.0, 4.5, 8.0, 12.0};
	/** Ralentissement du joueur pendant la charge (0 = aucun, 1 = immobile). */
	public double sunChargeSlow = 0.85;
	/** Rayon d'attraction légère autour de la sphère à 100 % (blocs) ; proportionnel à la charge. */
	public double sunPullRadius = 16.0;
	/** Force d'attraction légère (blocs par tick, à 100 %) : bien plus faible que Black Hole. */
	public double sunPull = 0.035;
	/** Vitesse du projectile (blocs par tick) ; un Soleil Noir chargé à fond est un peu plus lent. */
	public double sunSpeed = 1.2;
	/** Portée maximale (blocs) : au-delà, la sphère explose d'elle-même. */
	public double sunRange = 72.0;
	/** Dégâts au centre de l'explosion à 0 % et à 100 % de charge (moins au bord). */
	public double sunMinDamage = 10.0;
	public double sunMaxDamage = 42.0;
	/** Rayon de l'explosion à 0 % et à 100 % de charge (blocs). */
	public double sunMinBlastRadius = 4.0;
	public double sunMaxBlastRadius = 18.0;
	/** Projection vers l'extérieur à l'explosion (blocs par tick, à 100 %). */
	public double sunKnockback = 2.2;
	/** Bonus de dégâts par point de ténèbres accumulées (créatures et attaques englouties) ; la réserve est vidée. */
	public double sunStockBonus = 0.01;
	/**
	 * L'impact creuse un cratère dans le terrain (zones protégées, coffres et blocs trop durs épargnés, aucun objet lâché).
	 * Mettre false sur un serveur où le terrain ne doit pas être touché.
	 */
	public boolean sunBreakBlocks = true;
	/** ... jusqu'à cette dureté (pierre 1,5 ; minerais 3 ; obsidienne 50 : jamais). */
	public double sunBreakMaxHardness = 3.0;
	/** Rayon du cratère (blocs) à 0 % et à 100 % de charge. */
	public double sunMinCraterRadius = 2.5;
	public double sunMaxCraterRadius = 8.0;
	/** Profondeur du cratère, en fraction de son rayon (0,6 = cuvette ; 1 = demi-sphère). */
	public double sunCraterDepth = 0.6;
	/** Secousse de caméra à la charge maximale et à l'impact. */
	public boolean sunCameraShake = true;
	/** Stock maximal de choses englouties (créatures, attaques de fruit) : bonus du Soleil Noir. */
	public int maxStock = 40;

	// ---- C : Tornade des Ténèbres (libère la réserve : les blocs absorbés sont projetés par une tornade noire qui jaillit du dos du joueur, son corps changé en ténèbres)
	/** Réserve à partir de laquelle la tornade atteint sa taille maximale (blocs). */
	public int tornadoFullAt = 500;
	/** Durée de la préparation (le joueur lève les bras, le vortex se forme, ticks). */
	public int tornadoWindTicks = 22;
	/** Durée visée de la libération (ticks) : le débit s'adapte à la réserve, borné par tornadoMaxPerTick. */
	public int tornadoReleaseTicks = 100;
	/** Projectiles lancés au plus par tick. */
	public int tornadoMaxPerTick = 8;
	/** Vitesse des blocs projetés (blocs par tick). */
	public double tornadoProjectileSpeed = 1.5;
	/** Portée de recherche des cibles (blocs). */
	public double tornadoTargetRange = 32.0;
	/** Dégâts de chaque bloc projeté (bloc ordinaire ; un bloc dur frappe plus fort, une feuille moins). */
	public double tornadoBlockDamage = 5.0;
	/** Bonus de dégâts par créature engloutie (0.02 = +2 % chacune) ; le compteur est remis à zéro par la tornade. */
	public double tornadoBonusPerEntity = 0.02;
	/** Attraction et soulèvement des créatures proches de la tornade (blocs par tick). */
	public double tornadoPull = 0.09;
	/** Les blocs projetés cassent les blocs du décor qu'ils percutent (désactivable sur les serveurs). */
	public boolean tornadoBreakBlocks = true;
	/** ... seulement jusqu'à cette dureté. */
	public double tornadoBreakMaxHardness = 1.0;
	/** Ce que devient un bloc projeté à l'impact : "break" (il se brise) ou "place" (il se pose là où il tombe, si possible). */
	public String tornadoLanding = "break";


	public int configVersion = 9;

	private static YamiConfig instance = new YamiConfig();

	public static YamiConfig get() {
		return instance;
	}

	public static void load() {
		Path path = FabricLoader.getInstance().getConfigDir().resolve("minepiece-yami.json");
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		try {
			if (Files.exists(path)) {
				try (Reader reader = Files.newBufferedReader(path)) {
					YamiConfig loaded = gson.fromJson(reader, YamiConfig.class);
					if (loaded != null) {
						instance = loaded;
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Config Yami Yami illisible, valeurs par défaut utilisées.", e);
			instance = new YamiConfig();
		}
		instance.sanitize();
		try (Writer writer = Files.newBufferedWriter(path)) {
			gson.toJson(instance, writer);
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Impossible d'écrire la config Yami Yami.", e);
		}
	}

	private void sanitize() {
		YamiConfig d = new YamiConfig();
		damageMultiplier = Math.max(0.0, damageMultiplier);
		if (cooldowns == null || cooldowns.length != 4) {
			cooldowns = d.cooldowns;
		}
		if (configVersion < 3) {
			// v3 : X a de nouveau une technique (Black Hole) ; les anciennes configs avaient une recharge vide
			cooldowns[1] = d.cooldowns[1];
			configVersion = 3;
		}
		if (configVersion < 4) {
			// v4 : X = Black Hole maintenu (recharge au relâchement), V = Tornade des Ténèbres (remplace Black World)
			cooldowns[1] = d.cooldowns[1];
			cooldowns[3] = d.cooldowns[3];
			configVersion = 4;
		}
		for (int i = 0; i < 4; i++) {
			cooldowns[i] = (int) clamp(cooldowns[i], 0, 72000);
		}
		if (unlockLevels == null || unlockLevels.length != 4) {
			unlockLevels = d.unlockLevels;
		}
		if (configVersion < 5) {
			// v5 : V (Tornade des Ténèbres) n'est plus l'ultime verrouillée au niveau 25 de Black World
			if (unlockLevels[3] == 25) {
				unlockLevels[3] = d.unlockLevels[3];
			}
			configVersion = 5;
		}
		if (configVersion < 6) {
			// v6 : C et V échangées (C = Tornade des Ténèbres, V = Liberation) : leurs recharges et niveaux suivent
			int cd = cooldowns[2];
			cooldowns[2] = cooldowns[3];
			cooldowns[3] = cd;
			int lv = unlockLevels[2];
			unlockLevels[2] = unlockLevels[3];
			unlockLevels[3] = lv;
			configVersion = 6;
		}
		if (configVersion < 7) {
			// v7 : V = Soleil Noir (ultime maintenue, remplace la Liberation) : recharge et niveau d'une ultime
			cooldowns[3] = d.cooldowns[3];
			unlockLevels[3] = d.unlockLevels[3];
			configVersion = 7;
		}
		if (configVersion < 8) {
			// v8 : Soleil Noir plus gros (12 blocs à 100 %, explosion 18 blocs) si les anciennes valeurs par défaut sont encore là
			if (java.util.Arrays.equals(sunDiameters, new double[] {0.7, 1.5, 3.0, 5.0, 8.0})) {
				sunDiameters = d.sunDiameters.clone();
			}
			if (sunMaxBlastRadius == 13.0) {
				sunMaxBlastRadius = d.sunMaxBlastRadius;
			}
			if (sunPullRadius == 12.0) {
				sunPullRadius = d.sunPullRadius;
			}
			configVersion = 8;
		}
		if (configVersion < 9) {
			// v9 : le Soleil Noir creuse un cratère par défaut
			sunBreakBlocks = true;
			if (sunBreakMaxHardness == 2.0) {
				sunBreakMaxHardness = d.sunBreakMaxHardness;
			}
			configVersion = 9;
		}
		powerPerLevel = clamp(powerPerLevel, 0.0, 0.1);
		maxPowerBonus = clamp(maxPowerBonus, 0.0, 3.0);
		hakiMultiplier = clamp(hakiMultiplier, 1.0, 3.0);
		painMultiplier = clamp(painMultiplier, 1.0, 2.0);
		touchSealTicks = (int) clamp(touchSealTicks, 0, 400);
		attackAuraTicks = (int) clamp(attackAuraTicks, 0, 600);
		touchSealRetrigger = (int) clamp(touchSealRetrigger, 0, 1200);
		kurouzuRange = clamp(kurouzuRange, 3, 40);
		kurouzuAimRadius = clamp(kurouzuAimRadius, 0.3, 4);
		kurouzuPullSpeed = clamp(kurouzuPullSpeed, 0.2, 3);
		kurouzuPullTicks = (int) clamp(kurouzuPullTicks, 4, 80);
		kurouzuHoldTicks = (int) clamp(kurouzuHoldTicks, 0, 60);
		kurouzuEmptyTicks = (int) clamp(kurouzuEmptyTicks, 2, 80);
		kurouzuVortexScale = clamp(kurouzuVortexScale, 0.3, 3);
		kurouzuPunchKnockback = clamp(kurouzuPunchKnockback, 0, 5);
		kurouzuSealTicks = (int) clamp(kurouzuSealTicks, 0, 600);
		kurouzuCatchRange = clamp(kurouzuCatchRange, 0, 40);
		kurouzuCatchAngle = clamp(kurouzuCatchAngle, 5, 90);
		kurouzuEngulfTicks = (int) clamp(kurouzuEngulfTicks, 5, 400);
		blackHoleMaxRadius = clamp(blackHoleMaxRadius, 3, 96);
		blackHoleGrowth = clamp(blackHoleGrowth, 0.02, 2);
		blackHoleMaxHoldTicks = (int) clamp(blackHoleMaxHoldTicks, 20, 6000);
		blackHoleRetractTicks = (int) clamp(blackHoleRetractTicks, 1, 200);
		blackHoleMaxStepUp = (int) clamp(blackHoleMaxStepUp, 0, 16);
		blackHoleMaxStepDown = (int) clamp(blackHoleMaxStepDown, 0, 32);
		blackHoleCellsPerTick = (int) clamp(blackHoleCellsPerTick, 8, 5000);
		blackHoleAbsorbDelay = (int) clamp(blackHoleAbsorbDelay, 0, 200);
		blackHoleBudgetPerTick = clamp(blackHoleBudgetPerTick, 0, 100);
		blackHoleScanHeight = (int) clamp(blackHoleScanHeight, 1, 64);
		blackHoleGroundLayers = (int) clamp(blackHoleGroundLayers, 0, 8);
		blackHoleMaxHardness = clamp(blackHoleMaxHardness, 0, 50);
		if (blackHoleBlacklist == null) {
			blackHoleBlacklist = new String[0];
		}
		reserveCapacity = (int) clamp(reserveCapacity, 1, 100000);
		blackHolePull = clamp(blackHolePull, 0, 1);
		blackHoleSwallowTicks = (int) clamp(blackHoleSwallowTicks, 5, 1200);
		if (!"sink".equals(blackHolePlayers) && !"slow".equals(blackHolePlayers) && !"ignore".equals(blackHolePlayers)) {
			blackHolePlayers = "sink";
		}
		tornadoFullAt = (int) clamp(tornadoFullAt, 1, 100000);
		tornadoWindTicks = (int) clamp(tornadoWindTicks, 1, 100);
		tornadoReleaseTicks = (int) clamp(tornadoReleaseTicks, 10, 1200);
		tornadoMaxPerTick = (int) clamp(tornadoMaxPerTick, 1, 64);
		tornadoProjectileSpeed = clamp(tornadoProjectileSpeed, 0.3, 5);
		tornadoTargetRange = clamp(tornadoTargetRange, 4, 96);
		tornadoPull = clamp(tornadoPull, 0, 1);
		tornadoBreakMaxHardness = clamp(tornadoBreakMaxHardness, 0, 50);
		if (!"break".equals(tornadoLanding) && !"place".equals(tornadoLanding)) {
			tornadoLanding = "break";
		}
		sunChargeTicks = (int) clamp(sunChargeTicks, 10, 1200);
		sunMaxHoldTicks = (int) clamp(sunMaxHoldTicks, 0, 6000);
		if (sunDiameters == null || sunDiameters.length != 5) {
			sunDiameters = d.sunDiameters;
		}
		for (int i = 0; i < 5; i++) {
			sunDiameters[i] = clamp(sunDiameters[i], 0.2, 24.0);
		}
		sunChargeSlow = clamp(sunChargeSlow, 0, 1);
		sunPullRadius = clamp(sunPullRadius, 0, 48);
		sunPull = clamp(sunPull, 0, 0.5);
		sunSpeed = clamp(sunSpeed, 0.2, 4);
		sunRange = clamp(sunRange, 8, 200);
		sunMinBlastRadius = clamp(sunMinBlastRadius, 1, 40);
		sunMaxBlastRadius = clamp(sunMaxBlastRadius, sunMinBlastRadius, 48);
		sunKnockback = clamp(sunKnockback, 0, 6);
		sunStockBonus = clamp(sunStockBonus, 0, 0.1);
		sunBreakMaxHardness = clamp(sunBreakMaxHardness, 0, 50);
		sunMinCraterRadius = clamp(sunMinCraterRadius, 0, 24);
		sunMaxCraterRadius = clamp(sunMaxCraterRadius, sunMinCraterRadius, 24);
		sunCraterDepth = clamp(sunCraterDepth, 0.1, 1.5);
		maxStock = (int) clamp(maxStock, 0, 200);
	}

	private static double clamp(double v, double lo, double hi) {
		return Math.max(lo, Math.min(hi, v));
	}
}
