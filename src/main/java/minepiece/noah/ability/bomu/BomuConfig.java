package minepiece.noah.ability.bomu;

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
 * Réglages du Bomu Bomu no Mi : config/minepiece-bomu.json (créé au premier lancement, réécrit à chaque lancement avec les
 * nouveaux champs). Dégâts de base, avant le bonus de niveau et le Haki de l'Armement (x hakiMultiplier).
 */
public final class BomuConfig {
	/** W : Nose Fancy Cannon, la boulette qui explose à l'impact. */
	public double noseDamage = 14.0;
	public double noseRadius = 3.6;
	/** X : Breeze Breath Bomb, chaque ennemi n'est touché qu'une fois par souffle. */
	public double breathDamage = 14.0;
	public double breathRange = 9.0;
	/** C : Bomu Kick, coup de pied explosif au bout de la ruée. */
	public double kickDamage = 16.0;
	public double kickRadius = 2.8;
	/** V : Kibaku, explosion du corps entier après la charge. */
	public double kibakuDamage = 30.0;
	public double kibakuRadius = 7.5;
	/** Durée de la charge de Kibaku (ticks, 20 = 1 s). */
	public int kibakuChargeTicks = 50;
	/** Petite explosion des coups de poing (passif Corps explosif). */
	public double punchDamage = 3.0;
	/** Haki de l'Armement actif : bombes noires, dégâts x hakiMultiplier. */
	public double hakiMultiplier = 1.25;

	/** Les explosions détruisent les blocs (sans objets ; jamais dans une zone protégée). */
	public boolean destroyBlocks = true;
	/** Dureté maximale des blocs détruits (terre 0.5, pierre 1.5, minerais 3, obsidienne 50). */
	public double maxBlockHardness = 10.0;
	/** Les blocs avec un contenu (coffres, fours...) peuvent être détruits. */
	public boolean destroyBlockEntities = false;
	/** Rayon du cratère du Kibaku (les autres attaques creusent moins). */
	public double kibakuCraterRadius = 5.0;

	public int configVersion = 1;

	private static BomuConfig instance;

	public static BomuConfig get() {
		if (instance == null) {
			load();
		}
		return instance;
	}

	public static void load() {
		Path path = FabricLoader.getInstance().getConfigDir().resolve("minepiece-bomu.json");
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		instance = new BomuConfig();
		try {
			if (Files.exists(path)) {
				try (Reader reader = Files.newBufferedReader(path)) {
					BomuConfig loaded = gson.fromJson(reader, BomuConfig.class);
					if (loaded != null) {
						instance = loaded;
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Config Bomu Bomu illisible, valeurs par défaut utilisées.", e);
			instance = new BomuConfig();
		}
		instance.sanitize();
		try (Writer writer = Files.newBufferedWriter(path)) {
			gson.toJson(instance, writer);
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Impossible d'écrire la config Bomu Bomu.", e);
		}
	}

	private void sanitize() {
		noseDamage = clamp(noseDamage, 0, 500);
		noseRadius = clamp(noseRadius, 0.5, 12);
		breathDamage = clamp(breathDamage, 0, 500);
		breathRange = clamp(breathRange, 2, 20);
		kickDamage = clamp(kickDamage, 0, 500);
		kickRadius = clamp(kickRadius, 0.5, 12);
		kibakuDamage = clamp(kibakuDamage, 0, 1000);
		kibakuRadius = clamp(kibakuRadius, 1, 16);
		kibakuChargeTicks = (int) clamp(kibakuChargeTicks, 0, 200);
		punchDamage = clamp(punchDamage, 0, 100);
		hakiMultiplier = clamp(hakiMultiplier, 1, 5);
		maxBlockHardness = clamp(maxBlockHardness, 0, 1000);
		kibakuCraterRadius = clamp(kibakuCraterRadius, 0, 10);
	}

	private static double clamp(double v, double lo, double hi) {
		return Math.max(lo, Math.min(hi, v));
	}
}
