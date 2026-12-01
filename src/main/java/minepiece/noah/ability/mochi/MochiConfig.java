package minepiece.noah.ability.mochi;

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
 * Réglages du Mochi Mochi no Mi : config/minepiece-mochi.json (créé au premier lancement, complété à chaque mise à jour).
 * Pour l'instant : Buzz Cut Mochi (dégâts de base, avant le bonus de niveau et le Haki de l'Armement ; zone de l'onde
 * de choc ; cratère et blocs détruits pendant la rotation).
 */
public final class MochiConfig {
	/** Dégâts quand la masse percute et saisit l'ennemi. */
	public double buzzGrabDamage = 3.0;
	/** Dégâts aux ennemis que la masse (ou la cible qui tournoie) percute pendant la rotation. */
	public double buzzSpinHitDamage = 3.0;
	/** Dégâts de l'écrasement à la cible. */
	public double buzzSlamDamage = 16.0;
	/** Dégâts de l'onde de choc au centre (diminuent jusqu'au bord), autour du point d'impact. */
	public double buzzShockDamage = 6.0;
	/** Rayon de l'onde de choc (blocs). */
	public double buzzShockRadius = 4.0;
	/** Dégâts quand la cible tournoyante heurte un bloc qu'elle ne peut pas détruire (la rotation s'arrête là). */
	public double buzzWallDamage = 10.0;
	/** Vrai cratère là où la masse frappe à la fin (blocs retirés sans objets ; jamais les coffres ni les zones protégées). */
	public boolean buzzCrater = true;
	/** Rayon du cratère (blocs), un peu plus grand avec le Haki de l'Armement. */
	public double buzzCraterRadius = 3.2;
	/**
	 * Pendant la rotation et la montée, la masse et l'ennemi détruisent les blocs qu'ils touchent au lieu de s'arrêter ;
	 * un bloc trop dur ou protégé arrête toujours la rotation.
	 */
	public boolean buzzSpinBreaksBlocks = true;
	/** Dureté maximale des blocs détruits (terre 0.5, pierre 1.5, minerais 3, obsidienne 50). */
	public double buzzMaxBlockHardness = 10.0;
	/** Légère secousse de la caméra des joueurs proches de l'impact. */
	public boolean buzzCameraShake = true;

	public int configVersion = 2;

	private static MochiConfig instance;

	public static MochiConfig get() {
		if (instance == null) {
			load();
		}
		return instance;
	}

	public static void load() {
		Path path = FabricLoader.getInstance().getConfigDir().resolve("minepiece-mochi.json");
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		instance = new MochiConfig();
		try {
			if (Files.exists(path)) {
				try (Reader reader = Files.newBufferedReader(path)) {
					MochiConfig loaded = gson.fromJson(reader, MochiConfig.class);
					if (loaded != null) {
						instance = loaded;
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Config Mochi Mochi illisible, valeurs par défaut utilisées.", e);
			instance = new MochiConfig();
		}
		instance.sanitize();
		try (Writer writer = Files.newBufferedWriter(path)) {
			gson.toJson(instance, writer);
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Impossible d'écrire la config Mochi Mochi.", e);
		}
	}

	private void sanitize() {
		buzzGrabDamage = clamp(buzzGrabDamage, 0, 200);
		buzzSpinHitDamage = clamp(buzzSpinHitDamage, 0, 200);
		buzzSlamDamage = clamp(buzzSlamDamage, 0, 500);
		buzzShockDamage = clamp(buzzShockDamage, 0, 200);
		buzzShockRadius = clamp(buzzShockRadius, 0, 16);
		buzzWallDamage = clamp(buzzWallDamage, 0, 500);
		buzzCraterRadius = clamp(buzzCraterRadius, 0, 8);
		buzzMaxBlockHardness = clamp(buzzMaxBlockHardness, 0, 1000);
	}

	private static double clamp(double v, double lo, double hi) {
		return Math.max(lo, Math.min(hi, v));
	}
}
