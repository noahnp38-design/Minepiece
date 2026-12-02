package minepiece.noah.ability.bara;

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
 * Réglages du Bara Bara no Mi : config/minepiece-bara.json (créé au premier lancement, complété à chaque mise à jour).
 * Les temps de recharge sont dans DevilFruit (comme pour les autres fruits).
 * Version 2 : quatre techniques (W Poing fusée, X Bara Bara Festival, C Corps morcelé, V Tornade Bara Bara) ; les
 * réglages de la Rafale de membres et de la Bara Bara Car ont disparu (la Rafale fait partie du Festival, la charge de la
 * Car est devenue la percussion du Corps morcelé).
 */
public final class BaraConfig {
	public static final int VERSION = 2;
	private static final int[] UNLOCK = {1, 4, 8, 18};

	// ---- passif
	/** Part des dégâts tranchants (épées, haches, sabres) ignorée : 0.9 = 90 % ignorés. Le Haki de l'Armement l'annule. */
	public double slashReduction = 0.9;

	// ---- dégâts
	public double rocketDamage = 9.0;
	/**
	 * Poing fusée avec une arme en main (épée, hache, sabre...) : l'arme part avec le bras ; part de ses dégâts propres
	 * ajoutée au coup (1.0 = tous), plus ses enchantements (Tranchant...).
	 */
	public double rocketWeaponFactor = 1.0;
	/** Festival : dégâts de la rafale des bras (début), puis de tout le corps (fin). */
	public double festivalArmsDamage = 3.0;
	public double festivalDamage = 4.0;
	/** Corps morcelé : percussion du haut du corps lancé à pleine vitesse sur une créature. */
	public double ramDamage = 7.0;
	public double tornadoDamage = 4.0;

	// ---- portées et durées
	/** Portée maximale du Poing fusée (blocs). */
	public double rocketRange = 14.0;
	/** Rayon du Festival (blocs) ; la rafale des bras tourne à 60 % de ce rayon. */
	public double festivalRadius = 4.0;
	/** Durée maximale du Corps morcelé (ticks) et distance maximale entre le haut du corps et les pieds (blocs). */
	public int scatterTicks = 200;
	public double scatterRadius = 7.0;
	/** Vitesse minimale (blocs par tick) du haut du corps pour percuter. */
	public double ramSpeed = 0.45;
	public double tornadoRadius = 6.5;

	/** Niveau du joueur requis pour chaque technique (W, X, C, V). */
	public int[] unlockLevels = UNLOCK.clone();

	public int configVersion = VERSION;

	private static BaraConfig instance = new BaraConfig();

	public static BaraConfig get() {
		return instance;
	}

	public static void load() {
		Path path = FabricLoader.getInstance().getConfigDir().resolve("minepiece-bara.json");
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		try {
			if (Files.exists(path)) {
				try (Reader reader = Files.newBufferedReader(path)) {
					BaraConfig loaded = gson.fromJson(reader, BaraConfig.class);
					if (loaded != null) {
						instance = loaded;
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Config Bara Bara illisible, valeurs par défaut utilisées.", e);
			instance = new BaraConfig();
		}
		instance.sanitize();
		try (Writer writer = Files.newBufferedWriter(path)) {
			gson.toJson(instance, writer);
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Impossible d'écrire la config Bara Bara.", e);
		}
	}

	private void sanitize() {
		if (configVersion < 2) {
			// six techniques -> quatre : les anciens niveaux de déblocage ne correspondent plus
			unlockLevels = UNLOCK.clone();
			rocketDamage = Math.max(rocketDamage, 9.0);
			rocketRange = Math.max(rocketRange, 14.0);
			festivalRadius = Math.max(festivalRadius, 4.0);
			festivalDamage = Math.max(festivalDamage, 4.0);
		}
		configVersion = VERSION;
		slashReduction = Math.max(0.0, Math.min(1.0, slashReduction));
		rocketRange = Math.max(2.0, Math.min(32.0, rocketRange));
		scatterTicks = Math.max(40, Math.min(1200, scatterTicks));
		scatterRadius = Math.max(2.0, Math.min(16.0, scatterRadius));
		festivalRadius = Math.max(1.5, Math.min(8.0, festivalRadius));
		ramSpeed = Math.max(0.1, Math.min(2.0, ramSpeed));
		tornadoRadius = Math.max(2.0, Math.min(14.0, tornadoRadius));
		if (unlockLevels == null || unlockLevels.length != 4) {
			unlockLevels = UNLOCK.clone();
		}
	}
}
