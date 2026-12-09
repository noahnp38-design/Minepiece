package minepiece.noah.dial;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import minepiece.noah.MinePiece;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Réglages des Dials (config/minepiece-dials.json, créé au premier lancement).
 */
public final class DialConfig {
	/** Le Milky Dial marche partout (sinon seulement dans le ciel : îles célestes, Y ≥ 95). */
	public boolean milkyAnywhere = false;
	/** Tone Dial : un nouvel enregistrement efface l'ancien (sinon il faut d'abord l'effacer d'un appui). */
	public boolean toneEraseOnRecord = true;
	/** Sanctuaires célestes (coffres à Dials) sur les îles volantes : 1 chance sur N par chunk de l'île. */
	public int shrineRarity = 28;

	private static DialConfig instance = new DialConfig();

	public static DialConfig get() {
		return instance;
	}

	public static void load() {
		Path path = FabricLoader.getInstance().getConfigDir().resolve("minepiece-dials.json");
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		try {
			if (Files.exists(path)) {
				try (Reader r = Files.newBufferedReader(path)) {
					DialConfig c = gson.fromJson(r, DialConfig.class);
					if (c != null) {
						instance = c;
					}
				}
			}
			try (Writer w = Files.newBufferedWriter(path)) {
				gson.toJson(instance, w);
			}
		} catch (Exception e) {
			MinePiece.LOGGER.warn("Réglages des Dials illisibles ({}), valeurs par défaut", e.toString());
		}
	}
}
