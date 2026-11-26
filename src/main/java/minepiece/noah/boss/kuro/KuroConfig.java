package minepiece.noah.boss.kuro;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import minepiece.noah.MinePiece;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Réglages du boss Capitaine Kuro : config/minepiece-kuro.json (créé au premier lancement, complété à chaque mise à jour,
 * rechargeable en jeu avec /kuro reload). Durées en ticks (20 ticks = 1 seconde).
 */
public final class KuroConfig {
	// ---- caractéristiques
	public double maxHealth = 180.0;
	public double armor = 4.0;
	public double speed = 0.34;
	public double speedPhase2 = 0.41;
	/** Passage en phase 2 sous cette fraction de vie. */
	public double phase2Threshold = 0.40;

	// ---- dégâts
	public double clawDamage = 7.0;
	public double doubleSlashDamage = 5.0;
	public double doubleCrossDamage = 10.0;
	public double nukiAshiDamage = 9.0;
	public double shakushiDamage = 6.0;
	public double shakushiDamagePhase2 = 8.0;
	public double ambushDamage = 16.0;
	/** Dégâts reçus x ce multiplicateur pendant ses temps de récupération (fenêtres de contre-attaque). */
	public double exhaustedDamageTaken = 1.35;

	// ---- temps de recharge
	public int globalCooldown = 14;
	public int doubleCooldown = 80;
	public int nukiAshiCooldown = 70;
	public int nukiAshiCooldownPhase2 = 45;
	public int shakushiCooldown = 420;
	public int ambushCooldown = 360;
	public int dodgeCooldown = 60;
	/** Réduction des temps de recharge en phase 2 (0.8 = 20 % plus courts). */
	public double phase2CooldownFactor = 0.8;
	public double dodgeChance = 0.30;
	public double dodgeChancePhase2 = 0.45;

	// ---- Shakushi
	public double shakushiRadius = 6.0;
	public int shakushiStrikes = 7;
	public int shakushiStrikesPhase2 = 11;

	// ---- arène (valeurs par défaut quand Kuro est invoqué sans arène)
	public double arenaRadius = 24.0;
	public double triggerRadius = 14.0;
	/** Ticks sans combat avant que Kuro ne revienne à son poste et se soigne entièrement. */
	public int resetTicks = 300;

	// ---- récompenses (partagées entre tous les joueurs qui l'ont combattu)
	public long rewardXp = 400L;
	public long rewardBounty = 30L;
	public long rewardBerries = 150L;

	// ---- musique facultative : identifiant d'un son déclaré par un pack de ressources (ex. "minepiece:kuro_theme"), "" = aucune
	public String music = "";
	public int musicSeconds = 120;

	/** Arènes (Syrup Village...) : Kuro y apparaît quand un joueur approche. Gérables avec /kuro arena. */
	public List<Arena> arenas = new ArrayList<>();

	public int configVersion = 1;

	public static final class Arena {
		public String name = "syrup_village";
		public String dimension = "minecraft:overworld";
		public int x;
		public int y;
		public int z;
		public double radius = 24.0;
		public double trigger = 14.0;
		/** Minutes avant qu'il ne revienne après sa défaite ; -1 = ne revient jamais (une fois vaincu, c'est définitif). */
		public int respawnMinutes = -1;
	}

	private static KuroConfig instance = new KuroConfig();

	public static KuroConfig get() {
		return instance;
	}

	private static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve("minepiece-kuro.json");
	}

	public static void load() {
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		try {
			if (Files.exists(path())) {
				try (Reader reader = Files.newBufferedReader(path())) {
					KuroConfig loaded = gson.fromJson(reader, KuroConfig.class);
					if (loaded != null) {
						instance = loaded;
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Config Kuro illisible, valeurs par défaut utilisées.", e);
			instance = new KuroConfig();
		}
		instance.sanitize();
		save();
	}

	public static void save() {
		try (Writer writer = Files.newBufferedWriter(path())) {
			new GsonBuilder().setPrettyPrinting().create().toJson(instance, writer);
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Impossible d'écrire la config Kuro.", e);
		}
	}

	private void sanitize() {
		maxHealth = clamp(maxHealth, 10, 5000);
		speed = clamp(speed, 0.1, 1.0);
		speedPhase2 = clamp(speedPhase2, 0.1, 1.0);
		phase2Threshold = clamp(phase2Threshold, 0.0, 1.0);
		shakushiRadius = clamp(shakushiRadius, 2, 16);
		shakushiStrikes = (int) clamp(shakushiStrikes, 1, 30);
		shakushiStrikesPhase2 = (int) clamp(shakushiStrikesPhase2, 1, 30);
		arenaRadius = clamp(arenaRadius, 6, 128);
		triggerRadius = clamp(triggerRadius, 2, 64);
		globalCooldown = (int) clamp(globalCooldown, 0, 200);
		phase2CooldownFactor = clamp(phase2CooldownFactor, 0.2, 1.0);
		if (arenas == null) {
			arenas = new ArrayList<>();
		}
		if (music == null) {
			music = "";
		}
	}

	private static double clamp(double v, double lo, double hi) {
		return Math.max(lo, Math.min(hi, v));
	}
}
