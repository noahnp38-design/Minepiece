package minepiece.noah.sword.tech;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import minepiece.noah.MinePiece;
import minepiece.noah.sword.SwordStyle;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Registre des techniques d'épéiste : fiches assets/minepiece/sword_tech/&lt;id&gt;.json listées (dans l'ordre d'affichage)
 * par assets/minepiece/sword_tech/index.json. Lues dans le jar du mod : serveur et client voient les mêmes fiches.
 *
 * Réglages du serveur : config/minepiece/sword_techniques.json (créé au premier lancement avec les valeurs par défaut)
 * permet de changer niveau requis, dégâts, recharge et endurance de chaque technique ; le serveur envoie ces valeurs aux
 * joueurs à la connexion (TechNet.TuningPayload) pour que l'interface affiche les vrais chiffres.
 */
public final class SwordTechs {
	private SwordTechs() {}

	private static final String DIR = "assets/minepiece/sword_tech/";
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static volatile Map<String, TechDef> defs;
	private static volatile Map<SwordStyle, List<TechDef>> byStyle;

	public static TechDef get(String id) {
		return id == null || id.isEmpty() ? null : all().get(id);
	}

	public static Map<String, TechDef> all() {
		Map<String, TechDef> d = defs;
		if (d == null) {
			synchronized (SwordTechs.class) {
				if (defs == null) load();
				d = defs;
			}
		}
		return d;
	}

	/** Techniques d'un style, dans l'ordre de l'index (= ordre de déblocage). */
	public static List<TechDef> of(SwordStyle style) {
		all();
		return byStyle.getOrDefault(style, List.of());
	}

	private static void load() {
		Map<String, TechDef> map = new LinkedHashMap<>();
		Optional<JsonObject> index = read("index.json");
		if (index.isPresent()) {
			for (JsonElement e : index.get().getAsJsonArray("techniques")) {
				String id = e.getAsString();
				read(id + ".json").ifPresentOrElse(o -> {
					try {
						map.put(id, TechDef.parse(id, o));
					} catch (RuntimeException ex) {
						MinePiece.LOGGER.error("Technique d'épéiste {} illisible", id, ex);
					}
				}, () -> MinePiece.LOGGER.warn("Technique d'épéiste {} : fiche absente", id));
			}
		}
		install(map);
	}

	private static void install(Map<String, TechDef> map) {
		Map<SwordStyle, List<TechDef>> bs = new LinkedHashMap<>();
		for (SwordStyle s : SwordStyle.values()) bs.put(s, new ArrayList<>());
		for (TechDef t : map.values()) bs.get(t.style()).add(t);
		bs.replaceAll((k, v) -> Collections.unmodifiableList(v));
		byStyle = bs;
		defs = Collections.unmodifiableMap(map);
	}

	/** Valeurs réglables envoyées aux clients. */
	public record Tuning(String id, int level, float damage, int cooldown, float stamina) {}

	public static List<Tuning> tunings() {
		List<Tuning> l = new ArrayList<>();
		for (TechDef t : all().values()) l.add(new Tuning(t.id(), t.level(), t.damage(), t.cooldown(), t.stamina()));
		return l;
	}

	/** Côté client : applique les réglages reçus du serveur. */
	public static void applyTunings(List<Tuning> list) {
		Map<String, TechDef> map = new LinkedHashMap<>(all());
		for (Tuning t : list) {
			TechDef d = map.get(t.id());
			if (d != null) map.put(t.id(), d.tuned(t.level(), t.damage(), t.cooldown(), t.stamina()));
		}
		install(map);
	}

	/** Côté serveur : lit (ou crée) config/minepiece/sword_techniques.json et applique ses valeurs. */
	public static void loadServerConfig() {
		Path file = FabricLoader.getInstance().getConfigDir().resolve("minepiece").resolve("sword_techniques.json");
		Map<String, TechDef> map = new LinkedHashMap<>(all());
		try {
			if (Files.exists(file)) {
				JsonObject root;
				try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
					root = JsonParser.parseReader(r).getAsJsonObject();
				}
				for (Map.Entry<String, JsonElement> e : root.entrySet()) {
					TechDef d = map.get(e.getKey());
					if (d == null || !e.getValue().isJsonObject()) continue;
					JsonObject o = e.getValue().getAsJsonObject();
					map.put(d.id(), d.tuned(TechDef.i(o, "level", d.level()), TechDef.f(o, "damage", d.damage()),
							TechDef.i(o, "cooldown", d.cooldown()), TechDef.f(o, "stamina", d.stamina())));
				}
				install(map);
			}
			// réécrit le fichier complet (nouvelles techniques ajoutées avec leurs valeurs)
			JsonObject out = new JsonObject();
			out.addProperty("_doc", "Réglages des techniques d'épéiste : niveau de maîtrise requis (1-100), dégâts (coefficient appliqué "
					+ "aux sabres tenus), recharge (ticks, 20 = 1 s), endurance (sur 100). Relu au démarrage du serveur.");
			for (TechDef d : defs.values()) {
				JsonObject o = new JsonObject();
				o.addProperty("level", d.level());
				o.addProperty("damage", d.damage());
				o.addProperty("cooldown", d.cooldown());
				o.addProperty("stamina", d.stamina());
				out.add(d.id(), o);
			}
			Files.createDirectories(file.getParent());
			Files.writeString(file, GSON.toJson(out), StandardCharsets.UTF_8);
		} catch (Exception ex) {
			MinePiece.LOGGER.error("Réglages des techniques d'épéiste illisibles ({}) : valeurs par défaut", file, ex);
		}
	}

	/** Profil d'avance (tableau "profile" de assets/minepiece/sword_tech/&lt;name&gt;.json, root motion exporté de Blender). */
	static float[] profile(String name) {
		return read(name + ".json").filter(o -> o.has("profile")).map(o -> {
			JsonArray a = o.getAsJsonArray("profile");
			float[] out = new float[a.size()];
			for (int i = 0; i < out.length; i++) out[i] = a.get(i).getAsFloat();
			return out;
		}).orElseGet(() -> {
			MinePiece.LOGGER.warn("Profil de déplacement {} absent : vitesse constante", name);
			return null;
		});
	}

	private static Optional<JsonObject> read(String file) {
		Optional<Path> p = FabricLoader.getInstance().getModContainer(MinePiece.MOD_ID).flatMap(c -> c.findPath(DIR + file));
		if (p.isEmpty()) return Optional.empty();
		try (Reader r = Files.newBufferedReader(p.get(), StandardCharsets.UTF_8)) {
			return Optional.of(JsonParser.parseReader(r).getAsJsonObject());
		} catch (Exception ex) {
			MinePiece.LOGGER.error("Lecture de {} impossible", DIR + file, ex);
			return Optional.empty();
		}
	}
}
