package minepiece.noah.ability.moku;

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
 * Réglages du Moku Moku no Mi : config/minepiece-moku.json (créé au premier lancement, complété à chaque mise à jour).
 * Dégâts de base (avant le bonus de niveau et le Haki de l'Armement), portées, durées et recharges.
 * La densité des particules est celle de config/minepiece-zushi.json (réglage commun aux fruits).
 */
public final class MokuConfig {
	/** Multiplicateur global des dégâts du fruit. */
	public double damageMultiplier = 1.0;
	/** Recharges réelles (ticks, 20 = 1 s) : W, X, C, V. */
	public int[] cooldowns = {120, 160, 280, 900};

	// ---- progression
	/** Niveau du joueur requis pour chaque technique : W, X, C, V (l'ultime se débloque tard). */
	public int[] unlockLevels = {1, 5, 12, 25};
	/** Bonus de puissance par niveau du joueur (0.012 = +1,2 % par niveau), plafonné à maxPowerBonus. */
	public double powerPerLevel = 0.012;
	public double maxPowerBonus = 0.6;
	/** Multiplicateur des dégâts quand le Haki de l'Armement est actif. */
	public double hakiMultiplier = 1.2;

	// ---- passif : corps de fumée
	/** Traînée de fumée blanche derrière le joueur quand il bouge. */
	public boolean smokeTrail = true;
	/** Le corps se disperse en fumée à l'impact : aucun dégât de chute. */
	public boolean noFallDamage = true;

	// ---- W : White Blow (poing de fumée qui s'étire, frappe et ramène la cible)
	public double blowRange = 12.0;
	/** Vitesse d'allongement du bras (blocs par tick). */
	public double blowSpeed = 1.6;
	public double blowDamage = 10.0;
	/** Rayon du poing de fumée (tolérance de visée). */
	public double blowHitRadius = 0.9;
	/** Durée maximale de la traction de la cible vers le joueur (ticks). */
	public int blowPullTicks = 16;
	/** Vitesse maximale de traction (blocs par tick). */
	public double blowPullSpeed = 1.1;

	// ---- X : White Launcher (le bas du corps devient fumée et propulse le joueur)
	/** Durée de la propulsion (ticks). */
	public int launcherTicks = 10;
	/** Vitesse de propulsion (blocs par tick). */
	public double launcherSpeed = 1.5;
	public double launcherDamage = 9.0;
	public double launcherHitRadius = 1.4;
	public double launcherKnockback = 1.3;

	// ---- C : White Snake (serpents de fumée qui ligotent les ennemis)
	public int snakeCount = 3;
	public double snakeRange = 14.0;
	/** Vitesse des serpents (blocs par tick). */
	public double snakeSpeed = 0.85;
	/** Durée de l'immobilisation (ticks). */
	public int snakeBindTicks = 60;
	/** Dégâts à la capture. */
	public double snakeDamage = 6.0;
	/** Dégâts d'étouffement, une fois par seconde pendant l'immobilisation. */
	public double snakeTickDamage = 1.5;

	// ---- V : White Out (nuage de fumée géant qui engloutit la zone)
	public double whiteOutRadius = 10.0;
	public double whiteOutHeight = 6.0;
	/** Durée de l'engloutissement (ticks), entre l'expansion du nuage et le soulèvement final. */
	public int whiteOutTicks = 100;
	/** Dégâts d'étouffement, toutes les demi-secondes, dans le nuage. */
	public double whiteOutTickDamage = 1.5;
	/** Dégâts du soulèvement final. */
	public double whiteOutLiftDamage = 12.0;
	/** Vitesse verticale donnée aux ennemis soulevés à la fin (blocs par tick). */
	public double whiteOutLift = 1.1;

	public int configVersion = 1;

	private static MokuConfig instance = new MokuConfig();

	public static MokuConfig get() {
		return instance;
	}

	public static void load() {
		Path path = FabricLoader.getInstance().getConfigDir().resolve("minepiece-moku.json");
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		try {
			if (Files.exists(path)) {
				try (Reader reader = Files.newBufferedReader(path)) {
					MokuConfig loaded = gson.fromJson(reader, MokuConfig.class);
					if (loaded != null) {
						instance = loaded;
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Config Moku Moku illisible, valeurs par défaut utilisées.", e);
			instance = new MokuConfig();
		}
		instance.sanitize();
		try (Writer writer = Files.newBufferedWriter(path)) {
			gson.toJson(instance, writer);
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Impossible d'écrire la config Moku Moku.", e);
		}
	}

	private void sanitize() {
		MokuConfig d = new MokuConfig();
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
		blowRange = clamp(blowRange, 3, 32);
		blowSpeed = clamp(blowSpeed, 0.3, 4);
		blowHitRadius = clamp(blowHitRadius, 0.2, 3);
		blowPullTicks = (int) clamp(blowPullTicks, 0, 60);
		blowPullSpeed = clamp(blowPullSpeed, 0.1, 3);
		launcherTicks = (int) clamp(launcherTicks, 2, 40);
		launcherSpeed = clamp(launcherSpeed, 0.3, 3);
		launcherHitRadius = clamp(launcherHitRadius, 0.3, 4);
		launcherKnockback = clamp(launcherKnockback, 0, 4);
		snakeCount = (int) clamp(snakeCount, 1, 8);
		snakeRange = clamp(snakeRange, 3, 40);
		snakeSpeed = clamp(snakeSpeed, 0.2, 3);
		snakeBindTicks = (int) clamp(snakeBindTicks, 10, 400);
		whiteOutRadius = clamp(whiteOutRadius, 3, 32);
		whiteOutHeight = clamp(whiteOutHeight, 2, 24);
		whiteOutTicks = (int) clamp(whiteOutTicks, 20, 600);
		whiteOutLift = clamp(whiteOutLift, 0, 3);
	}

	private static double clamp(double v, double lo, double hi) {
		return Math.max(lo, Math.min(hi, v));
	}
}
