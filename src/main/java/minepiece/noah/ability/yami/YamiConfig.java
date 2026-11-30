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
	public int[] cooldowns = {140, 320, 240, 1200};

	// ---- progression
	/** Niveau du joueur requis pour chaque technique : W, X, C, V (l'ultime se débloque tard). */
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

	// ---- X : Black Hole (les ténèbres s'étendent au sol et engloutissent tout)
	public double blackHoleRadius = 8.0;
	/** Durée d'expansion des ténèbres au sol (ticks). */
	public int blackHoleGrowTicks = 20;
	/** Durée totale (expansion comprise, ticks). */
	public int blackHoleTicks = 120;
	/** Dégâts toutes les demi-secondes aux créatures englouties. */
	public double blackHoleTickDamage = 2.0;
	/** Force d'attraction vers le centre (blocs par tick, au bord). */
	public double blackHolePull = 0.12;
	/** Les projectiles qui entrent dans les ténèbres sont avalés (et rendus par Liberation). */
	public boolean blackHoleSwallowProjectiles = true;

	// ---- C : Liberation (relâche tout ce que les ténèbres ont englouti)
	/** Débris relâchés même sans rien avoir englouti. */
	public int liberationBaseDebris = 10;
	/** Débris en plus par unité engloutie (créature avalée, projectile, coup reçu dans les ténèbres...). */
	public double liberationDebrisPerStock = 1.0;
	public int liberationMaxDebris = 40;
	/** Durée de la rafale (ticks). */
	public int liberationTicks = 24;
	/** Vitesse des débris (blocs par tick). */
	public double liberationSpeed = 1.3;
	/** Demi-angle du cône de tir (degrés). */
	public double liberationSpread = 16.0;
	public double liberationRange = 26.0;
	/** Dégâts de chaque débris. */
	public double liberationDamage = 4.0;
	/** Stock maximal de choses englouties. */
	public int maxStock = 40;

	// ---- V : Black World (ténèbres géantes : tout est aspiré vers une singularité qui implose)
	public double blackWorldRadius = 14.0;
	/** Charge (ticks) : les ténèbres se rassemblent entre les mains du joueur. */
	public int blackWorldChargeTicks = 24;
	/** Durée de l'aspiration (ticks), avant l'implosion finale. */
	public int blackWorldTicks = 80;
	/** Dégâts toutes les demi-secondes dans les ténèbres. */
	public double blackWorldTickDamage = 2.0;
	/** Force d'aspiration vers la singularité (blocs par tick). */
	public double blackWorldPull = 0.2;
	/** Dégâts de l'implosion finale (au centre, moins au bord). */
	public double blackWorldBlastDamage = 20.0;
	/** Projection vers l'extérieur à l'implosion (blocs par tick). */
	public double blackWorldKnockback = 1.6;
	/** Le fruit des ennemis proches de la singularité est scellé pendant ce nombre de ticks. */
	public int blackWorldSealTicks = 120;
	/** Rayon autour de la singularité dans lequel les fruits sont scellés. */
	public double blackWorldSealRadius = 5.0;

	public int configVersion = 2;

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
		for (int i = 0; i < 4; i++) {
			cooldowns[i] = (int) clamp(cooldowns[i], 0, 72000);
		}
		if (unlockLevels == null || unlockLevels.length != 4) {
			unlockLevels = d.unlockLevels;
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
		blackHoleRadius = clamp(blackHoleRadius, 2, 24);
		blackHoleGrowTicks = (int) clamp(blackHoleGrowTicks, 1, 100);
		blackHoleTicks = (int) clamp(blackHoleTicks, blackHoleGrowTicks + 10, 600);
		blackHolePull = clamp(blackHolePull, 0, 1);
		liberationBaseDebris = (int) clamp(liberationBaseDebris, 0, 100);
		liberationDebrisPerStock = clamp(liberationDebrisPerStock, 0, 10);
		liberationMaxDebris = (int) clamp(liberationMaxDebris, 1, 120);
		liberationTicks = (int) clamp(liberationTicks, 1, 200);
		liberationSpeed = clamp(liberationSpeed, 0.3, 4);
		liberationSpread = clamp(liberationSpread, 0, 60);
		liberationRange = clamp(liberationRange, 4, 64);
		maxStock = (int) clamp(maxStock, 0, 200);
		blackWorldRadius = clamp(blackWorldRadius, 4, 32);
		blackWorldChargeTicks = (int) clamp(blackWorldChargeTicks, 0, 100);
		blackWorldTicks = (int) clamp(blackWorldTicks, 20, 600);
		blackWorldPull = clamp(blackWorldPull, 0, 1.5);
		blackWorldKnockback = clamp(blackWorldKnockback, 0, 4);
		blackWorldSealTicks = (int) clamp(blackWorldSealTicks, 0, 600);
		blackWorldSealRadius = clamp(blackWorldSealRadius, 0, 16);
	}

	private static double clamp(double v, double lo, double hi) {
		return Math.max(lo, Math.min(hi, v));
	}
}
