package minepiece.noah.ability.galaxy;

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
 * Réglages du Galaxy Style (config/minepiece-galaxy.json), relus au démarrage du serveur. Le terrain n'est pas détruit
 * par défaut (terrainDamage = false) : fissures, débris et poussière sont des effets visuels.
 */
public final class GalaxyConfig {
	public static final int VERSION = 3;
	public int configVersion = VERSION;

	// ------------------------------------------------------------ V Galaxy Impact
	/**
	 * Dégâts au centre de l'impact (100 = 50 cœurs) ; ils baissent jusqu'à galaxyImpactEdgeFactor au bord du dôme. Une
	 * seule application par cible.
	 */
	public double galaxyImpactDamage = 100.0;
	public double galaxyImpactEdgeFactor = 0.3;
	/** Rayon du dôme de pression (blocs) : tout ce qui est dedans est touché, même derrière un mur. */
	public double galaxyImpactRadius = 30.0;
	public double galaxyImpactKnockback = 3.0;
	/** Recharge : 2 400 ticks = 120 secondes. */
	public int galaxyImpactCooldownTicks = 2400;
	/** Hauteur de la propulsion (blocs au-dessus du départ) ; sous un plafond elle est raccourcie (refus sous 8 blocs). */
	public double galaxyImpactHeight = 22.0;
	/** Zone visée par défaut (si le joueur ne regarde aucun bloc) : à cette distance devant le point de départ. */
	public double galaxyImpactDistance = 12.0;
	/** Au lancement, le joueur vise : l'onde frappe le bloc qu'il regarde, jusqu'à cette distance. */
	public double galaxyImpactReach = 40.0;
	/** Étourdissement des cibles touchées (ticks, au centre ; moitié au bord) : grosse lenteur et faiblesse. 0 = aucun. */
	public int galaxyImpactStunTicks = 60;
	/** Le Haki des Rois de l'impact met hors combat les êtres faibles de la zone (règles du Haki des Rois). */
	public boolean galaxyImpactKnockOut = true;
	/** Il faut le Haki des Rois éveillé pour lancer le Galaxy Impact. */
	public boolean galaxyImpactRequireKing = true;
	/** Maîtrise minimale du Haki de l'Armement (0..5) pour lancer le Galaxy Impact. */
	public int galaxyImpactMinArmament = 3;

	// ------------------------------------------------------------ W X C (à venir)
	public int galaxyDivideCooldownTicks = 240;
	public int blueHoleCooldownTicks = 300;
	public int infinitumCooldownTicks = 360;

	// ------------------------------------------------------------ général
	/** Dégâts multipliés par ce facteur. */
	public double damageMultiplier = 1.0;
	/** Bonus par niveau du joueur : 1 + min(levelBonusMax, niveau * levelBonusPerLevel). */
	public double levelBonusPerLevel = 0.02;
	public double levelBonusMax = 1.0;
	/** Bonus par point de Mêlée (stats) : style de combat à mains nues. */
	public double meleeBonusPerPoint = 0.02;
	/**
	 * Destruction réelle (désactivée par défaut : fissures, débris et poussière ne sont que des effets) : cratère
	 * irrégulier, creusé du centre vers le bord, sans roche du fond ni coffres, en respectant les zones protégées et le
	 * spawn, au plus craterMaxBlocks blocs.
	 */
	public boolean terrainDamage = false;
	public int craterRadius = 7;
	public int craterDepth = 3;
	public int craterMaxBlocks = 900;
	/** Distance d'envoi des effets aux joueurs (blocs). */
	public double fxRange = 160.0;
	public double exhaustion = 4.0;

	private static GalaxyConfig instance = new GalaxyConfig();

	public static GalaxyConfig get() {
		return instance;
	}

	private static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve("minepiece-galaxy.json");
	}

	public static void load() {
		Path path = path();
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		instance = new GalaxyConfig();
		try {
			if (Files.exists(path)) {
				try (Reader reader = Files.newBufferedReader(path)) {
					GalaxyConfig loaded = gson.fromJson(reader, GalaxyConfig.class);
					if (loaded != null) {
						instance = loaded;
					}
				}
			}
			if (instance.configVersion < 2 && instance.galaxyImpactRadius == 16.0) {
				instance.galaxyImpactRadius = 30.0;   // v2 : dôme géant comme sur l'image du manga
			}
			if (instance.configVersion < 3) {
				// v3 : attaque ultime avec cinématique (frappe depuis les airs) ; anciennes valeurs par défaut remplacées
				GalaxyConfig d = new GalaxyConfig();
				if (instance.galaxyImpactDamage == 40.0) instance.galaxyImpactDamage = d.galaxyImpactDamage;
				if (instance.galaxyImpactEdgeFactor == 0.4) instance.galaxyImpactEdgeFactor = d.galaxyImpactEdgeFactor;
				if (instance.galaxyImpactKnockback == 2.4) instance.galaxyImpactKnockback = d.galaxyImpactKnockback;
				if (instance.galaxyImpactCooldownTicks == 600) instance.galaxyImpactCooldownTicks = d.galaxyImpactCooldownTicks;
				if (instance.galaxyImpactHeight == 20.0) instance.galaxyImpactHeight = d.galaxyImpactHeight;
				if (instance.galaxyImpactDistance == 7.0) instance.galaxyImpactDistance = d.galaxyImpactDistance;
				if (instance.craterRadius == 5) instance.craterRadius = d.craterRadius;
				if (instance.craterDepth == 0) instance.craterDepth = d.craterDepth;
				if (instance.craterMaxBlocks == 0) instance.craterMaxBlocks = d.craterMaxBlocks;
				if (instance.galaxyImpactStunTicks == 0) instance.galaxyImpactStunTicks = d.galaxyImpactStunTicks;
				if (instance.galaxyImpactMinArmament == 0) instance.galaxyImpactMinArmament = d.galaxyImpactMinArmament;
				instance.galaxyImpactKnockOut = true;
				instance.galaxyImpactRequireKing = true;
			}
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Config Galaxy Style illisible, valeurs par défaut utilisées.", e);
			instance = new GalaxyConfig();
		}
		instance.configVersion = VERSION;
		instance.sanitize();
		save();
	}

	public static void save() {
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		try (Writer writer = Files.newBufferedWriter(path())) {
			gson.toJson(get(), writer);
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Impossible d'écrire la config Galaxy Style.", e);
		}
	}

	private void sanitize() {
		galaxyImpactRadius = clamp(galaxyImpactRadius, 4, 40);
		galaxyImpactEdgeFactor = clamp(galaxyImpactEdgeFactor, 0, 1);
		galaxyImpactHeight = clamp(galaxyImpactHeight, 3, 40);
		galaxyImpactDistance = clamp(galaxyImpactDistance, 0, 20);
		galaxyImpactReach = clamp(galaxyImpactReach, 0, 80);
		galaxyImpactStunTicks = (int) clamp(galaxyImpactStunTicks, 0, 400);
		galaxyImpactMinArmament = (int) clamp(galaxyImpactMinArmament, 0, 5);
		craterRadius = (int) clamp(craterRadius, 1, 16);
		craterDepth = (int) clamp(craterDepth, 1, 8);
		craterMaxBlocks = (int) clamp(craterMaxBlocks, 0, 4000);
		fxRange = clamp(fxRange, 32, 512);
		galaxyImpactCooldownTicks = Math.max(0, galaxyImpactCooldownTicks);
		galaxyDivideCooldownTicks = Math.max(0, galaxyDivideCooldownTicks);
		blueHoleCooldownTicks = Math.max(0, blueHoleCooldownTicks);
		infinitumCooldownTicks = Math.max(0, infinitumCooldownTicks);
	}

	private static double clamp(double v, double lo, double hi) {
		return Double.isNaN(v) ? lo : Math.max(lo, Math.min(hi, v));
	}

	/** Recharge (ticks) d'une attaque : 0 W Galaxy Divide, 1 X Blue Hole, 2 C Infinitum Explosion, 3 V Galaxy Impact. */
	public int cooldown(int slot) {
		return switch (slot) {
			case 0 -> galaxyDivideCooldownTicks;
			case 1 -> blueHoleCooldownTicks;
			case 2 -> infinitumCooldownTicks;
			default -> galaxyImpactCooldownTicks;
		};
	}
}
