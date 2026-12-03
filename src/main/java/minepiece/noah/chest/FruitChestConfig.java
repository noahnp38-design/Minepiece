package minepiece.noah.chest;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import minepiece.noah.MinePiece;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.item.ModItems;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Probabilités du Coffre à Fruits.
 *
 * Par défaut, le poids d'un fruit dépend de sa rareté (ModItems.tierOf) : Commun 100, Rare 50, Épique 25,
 * Légendaire 10, Mythique 4. Pour changer les chances : édite <code>config/minepiece_fruit_chest.json</code>
 * (poids relatifs, 0 = le fruit ne sort jamais). Un ancien fichier (sans "version" 2, où tous les fruits avaient
 * le même poids) est remplacé automatiquement par les poids selon la rareté.
 * Un nouveau fruit ajouté à l'enum DevilFruit est pris en compte automatiquement (poids de sa rareté).
 */
public final class FruitChestConfig {
	private static final int VERSION = 2;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** Poids dans l'ordre de DevilFruit.values(). */
	private static volatile int[] weights = defaults();

	private FruitChestConfig() {}

	/** Poids par défaut d'une rareté. */
	public static int tierWeight(String tier) {
		return switch (tier) {
			case "COMMON" -> 100;
			case "RARE" -> 50;
			case "EPIC" -> 25;
			case "LEGENDARY" -> 10;
			case "MYTHIC" -> 4;
			default -> 50;
		};
	}

	private static int[] defaults() {
		DevilFruit[] all = DevilFruit.values();
		int[] w = new int[all.length];
		for (int i = 0; i < all.length; i++) {
			w[i] = tierWeight(ModItems.tierOf(all[i]));
		}
		return w;
	}

	public static String fruitId(DevilFruit fruit) {
		return fruit.name().toLowerCase(Locale.ROOT);
	}

	/** Poids actuels (ne pas modifier le tableau). */
	public static int[] weights() {
		return weights;
	}

	public static void load() {
		DevilFruit[] all = DevilFruit.values();
		int[] w = defaults();
		Path file = FabricLoader.getInstance().getConfigDir().resolve("minepiece_fruit_chest.json");
		try {
			JsonObject root = null;
			if (Files.exists(file)) {
				try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
					root = JsonParser.parseReader(reader).getAsJsonObject();
				}
				if (!root.has("version") || root.get("version").getAsInt() < VERSION) {
					root = null; // ancien fichier (même poids pour tous) : remplacé par les poids selon la rareté
				}
			}
			if (root != null) {
				JsonObject map = root.has("weights") ? root.getAsJsonObject("weights") : new JsonObject();
				for (int i = 0; i < all.length; i++) {
					JsonElement e = map.get(fruitId(all[i]));
					if (e != null && e.isJsonPrimitive()) {
						w[i] = Math.max(0, e.getAsInt());
					}
				}
			} else {
				root = new JsonObject();
				root.addProperty("version", VERSION);
				root.addProperty("_comment", "Poids relatifs de chaque fruit dans le Coffre a Fruits (0 = jamais). "
						+ "Par defaut selon la rarete : Commun 100, Rare 50, Epique 25, Legendaire 10, Mythique 4.");
				JsonObject map = new JsonObject();
				for (int i = 0; i < all.length; i++) {
					map.addProperty(fruitId(all[i]), w[i]);
				}
				root.add("weights", map);
				Files.createDirectories(file.getParent());
				try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
					GSON.toJson(root, writer);
				}
			}
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Config du Coffre à Fruits illisible, poids par défaut utilisés", e);
			w = defaults();
		}
		weights = w;
	}
}
