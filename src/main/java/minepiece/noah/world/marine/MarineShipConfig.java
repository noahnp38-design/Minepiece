package minepiece.noah.world.marine;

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
 * Réglages du grand navire de la Marine (config/minepiece-navire-marine.json), lus au démarrage.
 * La grille de tentatives est dans data/minepiece/worldgen/structure_set/marine_ship.json (une tentative par zone de
 * spacing x spacing chunks) ; ici, la part de ces tentatives qui est vraiment essayée et la profondeur d'eau exigée.
 */
public final class MarineShipConfig {
	/** Active l'apparition naturelle dans les nouveaux chunks (la commande /navire_marine marche toujours). */
	public boolean enabled = true;
	/** Probabilité (0..1) qu'une tentative soit essayée ; elle n'aboutit que si toute l'emprise est en haute mer. */
	public double chance = 0.85;
	/** Profondeur minimale : le fond doit être au moins N blocs sous la surface sous toute l'emprise (coque : 7 blocs). */
	public int minDepth = 10;
	/** Distance minimale (blocs) entre le navire et le centre du village de départ. */
	public int villageDistance = 200;

	private static MarineShipConfig instance = new MarineShipConfig();

	public static MarineShipConfig get() {
		return instance;
	}

	public static void load() {
		Path path = FabricLoader.getInstance().getConfigDir().resolve("minepiece-navire-marine.json");
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		try {
			if (Files.exists(path)) {
				try (Reader reader = Files.newBufferedReader(path)) {
					MarineShipConfig loaded = gson.fromJson(reader, MarineShipConfig.class);
					if (loaded != null) {
						instance = loaded;
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Config du navire de la Marine illisible, valeurs par défaut utilisées.", e);
			instance = new MarineShipConfig();
		}
		instance.sanitize();
		try (Writer writer = Files.newBufferedWriter(path)) {
			gson.toJson(instance, writer);
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Impossible d'écrire la config du navire de la Marine.", e);
		}
	}

	private void sanitize() {
		chance = Math.max(0.0, Math.min(1.0, chance));
		minDepth = Math.max(8, Math.min(40, minDepth));
		villageDistance = Math.max(0, villageDistance);
	}
}
