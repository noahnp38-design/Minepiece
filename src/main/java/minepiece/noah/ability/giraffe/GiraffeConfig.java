package minepiece.noah.ability.giraffe;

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
 * Réglages du Ushi Ushi no Mi, modèle Girafe : config/minepiece-ushi.json (créé au premier lancement, complété à chaque
 * mise à jour). Dégâts de base, avant le bonus de niveau et le Haki de l'Armement.
 */
public final class GiraffeConfig {
	/** W Rankyaku « Sen » : dégâts de la lame en forme humaine, hybride et girafe. */
	public double senDamageHuman = 7.0;
	public double senDamageHybrid = 10.0;
	public double senDamageGiraffe = 12.0;
	/** X Kyoku Bigan « Kirimanjaro » : dégâts du museau (chaque ennemi traversé). */
	public double kirimanjaroDamage = 16.0;
	/** X : le museau carré perce un trou carré dans le mur qu'il frappe (jamais les coffres ni les zones protégées). */
	public boolean kirimanjaroHole = true;
	/** Dureté maximale des blocs percés (terre 0.5, pierre 1.5, minerais 3, obsidienne 50). */
	public double holeMaxBlockHardness = 10.0;
	/** C Henchikirin : dégâts de chaque coup de tête (5 coups). */
	public double henchikirinDamage = 4.0;
	/** C : dégâts du coup final, Mōchikirin. */
	public double mochikirinDamage = 10.0;
	/** V Rankyaku « Amane Dachi » : dégâts du cercle de Rankyaku. */
	public double amaneDamage = 18.0;
	/** V : dégâts de la grande lame envoyée droit devant après la rotation (chaque ennemi traversé). */
	public double amaneBladeDamage = 28.0;
	/** V : la grande lame tranche les blocs tendres sur son passage (une fine bande : troncs, feuilles, terre, bois, plantes),
	 * jamais dans le village de départ ni les zones protégées, jamais les coffres. */
	public boolean amaneCutBlocks = true;
	/** V : dureté maximale des blocs tranchés (feuilles 0.2, terre 0.5, bûche 2, planches 2). */
	public double amaneCutMaxHardness = 3.0;
	/** V : nombre maximal de blocs tranchés par lame. */
	public int amaneCutMaxBlocks = 600;
	/** Multiplicateur des dégâts avec le Haki de l'Armement actif. */
	public double hakiMultiplier = 1.25;

	public int configVersion = 2;

	private static GiraffeConfig instance;

	public static GiraffeConfig get() {
		if (instance == null) {
			load();
		}
		return instance;
	}

	public static void load() {
		Path path = FabricLoader.getInstance().getConfigDir().resolve("minepiece-ushi.json");
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		instance = new GiraffeConfig();
		try {
			if (Files.exists(path)) {
				try (Reader reader = Files.newBufferedReader(path)) {
					GiraffeConfig loaded = gson.fromJson(reader, GiraffeConfig.class);
					if (loaded != null) {
						instance = loaded;
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Config Ushi Ushi illisible, valeurs par défaut utilisées.", e);
			instance = new GiraffeConfig();
		}
		instance.sanitize();
		try (Writer writer = Files.newBufferedWriter(path)) {
			gson.toJson(instance, writer);
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Impossible d'écrire la config Ushi Ushi.", e);
		}
	}

	private void sanitize() {
		senDamageHuman = clamp(senDamageHuman, 0, 200);
		senDamageHybrid = clamp(senDamageHybrid, 0, 200);
		senDamageGiraffe = clamp(senDamageGiraffe, 0, 200);
		kirimanjaroDamage = clamp(kirimanjaroDamage, 0, 500);
		holeMaxBlockHardness = clamp(holeMaxBlockHardness, 0, 1000);
		henchikirinDamage = clamp(henchikirinDamage, 0, 200);
		mochikirinDamage = clamp(mochikirinDamage, 0, 500);
		amaneDamage = clamp(amaneDamage, 0, 500);
		amaneBladeDamage = clamp(amaneBladeDamage, 0, 500);
		amaneCutMaxHardness = clamp(amaneCutMaxHardness, 0, 50);
		amaneCutMaxBlocks = (int) clamp(amaneCutMaxBlocks, 0, 5000);
		configVersion = 2;
		hakiMultiplier = clamp(hakiMultiplier, 1, 5);
	}

	private static double clamp(double v, double lo, double hi) {
		return Math.max(lo, Math.min(hi, v));
	}
}
