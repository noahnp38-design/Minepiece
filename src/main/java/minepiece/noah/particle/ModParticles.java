package minepiece.noah.particle;

import minepiece.noah.MinePiece;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;

/**
 * Particules du mod (Hie Hie no Mi, Zushi Zushi no Mi). Les textures sont dans assets/minepiece/textures/particle,
 * la liste des images dans assets/minepiece/particles/*.json, le comportement est enregistré côté client (MinePieceClient).
 */
public final class ModParticles {
	private ModParticles() {}

	/** Éclat de glace qui retombe (comportement d'un flocon). */
	public static final SimpleParticleType ICE_SHARD = register("ice_shard");
	/** Étincelle de givre lumineuse qui flotte puis s'éteint. */
	public static final SimpleParticleType ICE_SPARKLE = register("ice_sparkle");
	/** Bouffée de brume glaciale. */
	public static final SimpleParticleType FROST_MIST = register("frost_mist");

	// ---- Zushi Zushi no Mi (violet, mauve, blanc lumineux)
	/** Étincelle gravitationnelle violette (flotte puis s'éteint). */
	public static final SimpleParticleType GRAVITY_SPARK = register("gravity_spark");
	/** Énergie aspirée vers un point (part d'un décalage et revient vers le centre). */
	public static final SimpleParticleType GRAVITY_PULL = register("gravity_pull");
	/** Poussière gris-mauve soulevée par la gravité. */
	public static final SimpleParticleType GRAVITY_DUST = register("gravity_dust");
	/** Éclat de roche qui retombe. */
	public static final SimpleParticleType ROCK_CHIP = register("rock_chip");
	/** Point lumineux blanc-violet (éclairs gravitationnels, lignes de vitesse). */
	public static final SimpleParticleType GRAVITY_FLASH = register("gravity_flash");
	/**
	 * Petite particule de gravité qui descend lentement (Écrasement gravitationnel). Créée côté client dans les zones
	 * actives (GravityZonePayload), elle disparaît dès que la zone se termine.
	 */
	public static final SimpleParticleType GRAVITY_MOTE = register("gravity_mote");

	// ---- Ishi Ishi no Mi (roche grise naturelle)
	/** Poussière de pierre grise (nuage qui s'étale). */
	public static final SimpleParticleType STONE_DUST = register("stone_dust");
	/** Petit fragment de pierre anguleux qui retombe. */
	public static final SimpleParticleType STONE_FRAGMENT = register("stone_fragment");
	/** Éclat de roche projeté (allongé). */
	public static final SimpleParticleType STONE_SHARD = register("stone_shard");
	/** Fragment ASPIRÉ vers un point (envoyé avec une vitesse, count 0) : la pierre qui s'assemble autour du bras. */
	public static final SimpleParticleType STONE_PULL = register("stone_pull");

	// ---- Goro Goro no Mi (foudre bleue d'Enel : bleu électrique, cyan, blanc bleuté)
	/** Petite étincelle cyan (scintille, toujours lumineuse). */
	public static final SimpleParticleType ELECTRIC_SPARK = register("electric_spark");
	/** Électricité bleue. */
	public static final SimpleParticleType ELECTRIC_BLUE = register("electric_blue");
	/** Petit arc électrique bleu en zigzag (orientation aléatoire, grésille). */
	public static final SimpleParticleType ELECTRIC_ARC = register("electric_arc");
	/** Grand éclair ramifié (très bref). */
	public static final SimpleParticleType ELECTRIC_BRANCH = register("electric_branch");
	/**
	 * Particule de charge : envoyée avec une vitesse (count 0), elle part de position + vitesse et est ASPIRÉE vers la
	 * position (main, sphère, nuage).
	 */
	public static final SimpleParticleType ELECTRIC_CHARGE = register("electric_charge");
	// ---- Haki (éclairs noirs et rouges du Haki des Rois, pression, matière sombre de l'Armement, silhouettes)
	/** Texture 1 : éclair noir et rouge (centre presque noir, contours rouge intense). */
	public static final SimpleParticleType HAKI_BOLT = register("haki_bolt");
	/** Texture 2 : arc électrique ramifié noir et rouge. */
	public static final SimpleParticleType HAKI_ARC = register("haki_arc");
	/** Texture 3 : décharge de Haki (impulsion, lignes qui se dispersent). */
	public static final SimpleParticleType HAKI_DISCHARGE = register("haki_discharge");
	/** Texture 4 : aura d'imprégnation (petits arcs autour des membres et des armes). */
	public static final SimpleParticleType HAKI_AURA = register("haki_aura");
	/** Texture 5 : clash de Haki des Rois (décharges massives). */
	public static final SimpleParticleType HAKI_CLASH = register("haki_clash");
	/** Pression / distorsion de l'air (Haki des Rois, émission). */
	public static final SimpleParticleType HAKI_PRESSURE = register("haki_pressure");
	/** Énergie sombre (activation de l'Armement, destruction interne). */
	public static final SimpleParticleType HAKI_DARK = register("haki_dark");
	/** Silhouette fantôme (traînée d'esquive, Vision du futur). */
	public static final SimpleParticleType HAKI_GHOST = register("haki_ghost");
	/** Flamme sombre de l'aura du Haki des Rois (cœur noir, liseré rouge) qui monte le long du corps. */
	public static final SimpleParticleType HAKI_FLAME = register("haki_flame");
	/**
	 * Tronçon d'éclair du Haki des Rois (noir bordé de rouge), orienté le long de l'éclair. Créé côté client par
	 * HakiLightning à la réception d'un HakiBoltPayload ; envoyé seul, il trace un petit trait le long de sa vitesse.
	 */
	public static final SimpleParticleType HAKI_STREAK = register("haki_streak");
	/** Fumée sombre des cumulonimbus. */
	public static final SimpleParticleType STORM_SMOKE = register("storm_smoke");
	/** Poussière des explosions (brun-gris). */
	public static final SimpleParticleType STORM_DUST = register("storm_dust");

	// ---- Moku Moku no Mi (fumée blanche)
	/** Grosse bouffée de fumée qui gonfle, dérive lentement et s'estompe (traînées, nuage du White Out). */
	public static final SimpleParticleType MOKU_SMOKE = register("moku_smoke");
	/** Grosse fumée roulante du White Out (lobes de dessin animé) : énorme, lente, persistante. */
	public static final SimpleParticleType MOKU_BILLOW = register("moku_billow");
	/** Bouffée d'impact : jaillit, gonfle très vite et disparaît. */
	public static final SimpleParticleType MOKU_PUFF = register("moku_puff");
	/** Petite fumée de traînée (bras, serpents, jambes). */
	public static final SimpleParticleType MOKU_TRAIL = register("moku_trail");
	/** Volute qui tourne sur elle-même. */
	public static final SimpleParticleType MOKU_WISP = register("moku_wisp");
	/** Fumée aspirée : part de position + vitesse et rejoint la position (charge des techniques). */
	public static final SimpleParticleType MOKU_CHARGE = register("moku_charge");

	// ---- Yami Yami no Mi (ténèbres noires aux reflets violets)
	/** Masse de ténèbres : gonfle lentement, dérive, puis se résorbe. */
	public static final SimpleParticleType YAMI_DARK = register("yami_dark");
	/** Ténèbres aspirées : part de position + vitesse et rejoint la position (charge des techniques). */
	public static final SimpleParticleType YAMI_CHARGE = register("yami_charge");
	/** Grains gris qui s'éparpillent (trame des ténèbres de l'animé). */
	public static final SimpleParticleType YAMI_SPARK = register("yami_spark");
	/** Flamme noire déchiquetée qui monte, ondule et se disloque en grain (ténèbres qui s'échappent du corps). */
	public static final SimpleParticleType YAMI_FLAME = register("yami_flame");
	/** Grosse fumée noire en lobes qui gonfle et monte lentement (aura de ténèbres autour du corps et au-dessus). */
	public static final SimpleParticleType YAMI_SMOKE = register("yami_smoke");

	// ---- Gomu Gomu no Mi, Gear Second
	/** Vapeur blanche qui sort du corps, monte en volutes, gonfle et se dissipe (vitesse = élan de départ). */
	public static final SimpleParticleType GEAR2_STEAM = register("gear2_steam");
	/** Grosse bouffée de la libération de pression (part vite, gonfle beaucoup, vit plus longtemps). */
	public static final SimpleParticleType GEAR2_BURST = register("gear2_burst");
	/** Petite volute légère (avant-bras, vue à la 1re personne, chaleur de la peau). */
	public static final SimpleParticleType GEAR2_WISP = register("gear2_wisp");

	// ---- Tori Tori no Mi, modèle Phénix
	/** Plume lumineuse bleue qui flotte (régénération, envol). */
	public static final SimpleParticleType PHOENIX_FEATHER = register("phoenix_feather");
	/** Étincelle de flamme bleue. */
	public static final SimpleParticleType PHOENIX_SPARK = register("phoenix_spark");

	// ---- Haki de l'Armement (impacts des poings durcis : sobres, sans aura)
	/** Petit flash blanc très bref au point d'impact. */
	public static final SimpleParticleType BUSO_FLASH = register("buso_flash");
	/** Onde de choc très courte (anneau d'air qui s'élargit en 4 ticks). */
	public static final SimpleParticleType BUSO_WAVE = register("buso_wave");
	/** Éclat sombre projeté par l'impact. */
	public static final SimpleParticleType BUSO_SHARD = register("buso_shard");
	/** Anneau de pression du coup critique. */
	public static final SimpleParticleType BUSO_RING = register("buso_ring");

	// ---- Haki de l'Observation : yeux lumineux
	/** Éclat rouge lumineux sur l'œil (2 ticks, renouvelé chaque tick). */
	public static final SimpleParticleType OBS_GLOW = register("obs_glow");
	/** Traînée de lumière laissée par l'œil quand la tête bouge. */
	public static final SimpleParticleType OBS_TRAIL = register("obs_trail");

	private static SimpleParticleType register(String name) {
		return Registry.register(BuiltInRegistries.PARTICLE_TYPE, MinePiece.id(name), FabricParticleTypes.simple());
	}

	public static void init() {}
}
