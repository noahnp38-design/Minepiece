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
 */
public final class BaraConfig {
	// ---- passif
	/** Part des dégâts tranchants (épées, haches, sabres) ignorée : 0.9 = 90 % ignorés. Le Haki de l'Armement l'annule. */
	public double slashReduction = 0.9;

	// ---- dégâts
	public double rocketDamage = 8.0;
	public double barrageDamage = 3.0;
	public double festivalDamage = 3.5;
	public double carDamage = 9.0;
	public double tornadoDamage = 4.0;

	// ---- portées et durées
	/** Portée maximale du Poing fusée (blocs). */
	public double rocketRange = 12.0;
	/** Rayon de rotation des bras de la Rafale (blocs). */
	public double barrageRadius = 2.4;
	/** Durée maximale du Corps morcelé (ticks) et distance maximale entre le haut du corps et les pieds (blocs). */
	public int scatterTicks = 200;
	public double scatterRadius = 7.0;
	public double festivalRadius = 3.8;
	public double carSpeed = 0.9;
	public double tornadoRadius = 6.5;

	/** Niveau du joueur requis pour chaque technique (page 1 : W, X, V ; page 2 : W, X, V). */
	public int[] unlockLevels = {1, 3, 6, 10, 15, 22};

	public int configVersion = 1;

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
		slashReduction = Math.max(0.0, Math.min(1.0, slashReduction));
		rocketRange = Math.max(2.0, Math.min(32.0, rocketRange));
		barrageRadius = Math.max(1.0, Math.min(5.0, barrageRadius));
		scatterTicks = Math.max(40, Math.min(1200, scatterTicks));
		scatterRadius = Math.max(2.0, Math.min(16.0, scatterRadius));
		festivalRadius = Math.max(1.5, Math.min(8.0, festivalRadius));
		carSpeed = Math.max(0.2, Math.min(2.0, carSpeed));
		tornadoRadius = Math.max(2.0, Math.min(14.0, tornadoRadius));
		if (unlockLevels == null || unlockLevels.length != 6) {
			unlockLevels = new int[] {1, 3, 6, 10, 15, 22};
		}
	}
}
