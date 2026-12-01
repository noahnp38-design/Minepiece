package minepiece.noah.ability.supa;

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
 * Réglages du Supa Supa no Mi : config/minepiece-supa.json (créé au premier lancement, réécrit à chaque lancement avec les
 * nouveaux champs). Dégâts de base, avant le bonus de niveau et le Haki de l'Armement (x hakiMultiplier).
 */
public final class SupaConfig {
	/** W : Spider, part des dégâts PHYSIQUES encore reçus pendant la garde (0.15 = -85 %). */
	public double spiderDamageTaken = 0.15;
	/** W : Spider, dégâts rendus à qui te frappe au corps-à-corps (il se coupe sur ton corps d'acier). */
	public double spiderThorns = 4.0;
	/** X : Sparkling Daisy, coup de la ruée, puis chaque ennemi touché par les coupes en éventail. */
	public double daisyLungeDamage = 8.0;
	public double daisyDamage = 16.0;
	public double daisyRange = 16.0;
	/** C : Atomic Spar, tout ce qui est dans la zone devant toi. */
	public double sparDamage = 26.0;
	public double sparDepth = 9.0;
	public double sparWidth = 8.0;
	/** V : Spiral Hollow, chaque coup des scies (un toutes les 3 ticks, 10 au plus par cible). */
	public double spiralDamage = 3.0;
	/** Haki de l'Armement actif : lames noires, dégâts x hakiMultiplier. */
	public double hakiMultiplier = 1.3;

	/** Les coupes tranchent les blocs (sans objets ; jamais dans une zone protégée). */
	public boolean cutBlocks = true;
	/** Dureté maximale des blocs tranchés (terre 0.5, pierre 1.5, bois 2, minerais 3, obsidienne 50). */
	public double maxBlockHardness = 2.0;
	/** Les blocs avec un contenu (coffres, fours...) peuvent être tranchés. */
	public boolean cutBlockEntities = false;

	public int configVersion = 2;

	private static SupaConfig instance;

	public static SupaConfig get() {
		if (instance == null) {
			load();
		}
		return instance;
	}

	public static void load() {
		Path path = FabricLoader.getInstance().getConfigDir().resolve("minepiece-supa.json");
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		instance = new SupaConfig();
		try {
			if (Files.exists(path)) {
				try (Reader reader = Files.newBufferedReader(path)) {
					SupaConfig loaded = gson.fromJson(reader, SupaConfig.class);
					if (loaded != null) {
						instance = loaded;
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Config Supa Supa illisible, valeurs par défaut utilisées.", e);
			instance = new SupaConfig();
		}
		instance.sanitize();
		try (Writer writer = Files.newBufferedWriter(path)) {
			gson.toJson(instance, writer);
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Impossible d'écrire la config Supa Supa.", e);
		}
	}

	private void sanitize() {
		spiderDamageTaken = clamp(spiderDamageTaken, 0, 1);
		spiderThorns = clamp(spiderThorns, 0, 100);
		daisyLungeDamage = clamp(daisyLungeDamage, 0, 500);
		daisyDamage = clamp(daisyDamage, 0, 500);
		daisyRange = clamp(daisyRange, 2, 40);
		sparDamage = clamp(sparDamage, 0, 1000);
		sparDepth = clamp(sparDepth, 2, 16);
		sparWidth = clamp(sparWidth, 1, 16);
		spiralDamage = clamp(spiralDamage, 0, 200);
		hakiMultiplier = clamp(hakiMultiplier, 1, 5);
		maxBlockHardness = clamp(maxBlockHardness, 0, 1000);
	}

	private static double clamp(double v, double lo, double hi) {
		return Math.max(lo, Math.min(hi, v));
	}
}
