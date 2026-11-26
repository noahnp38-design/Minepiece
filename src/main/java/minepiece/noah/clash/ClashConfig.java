package minepiece.noah.clash;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import minepiece.noah.MinePiece;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Réglages des clashs entre fruits du démon : config/minepiece-clash.json (créé au premier lancement, complété à chaque
 * mise à jour, valeurs absurdes corrigées). Les durées sont en ticks (20 ticks = 1 seconde).
 */
public final class ClashConfig {
	// ------------------------------------------------------------------ général
	/** false = aucun clash : les attaques se croisent comme avant. */
	public boolean enabled = true;
	/** true = deux alliés (même équipage, même équipe sans tir allié) peuvent aussi entrer en clash. */
	public boolean friendlyFire = false;
	/** Autoriser les clashs miroir (Raigo contre Raigo, Entei contre Entei). */
	public boolean allowMirrorClash = true;
	/** Paires de types compatibles ("SPHERE+ULTIMATE" = une sphère peut affronter une ultime ; symétrique). */
	public List<String> compatibility = new ArrayList<>(List.of(
			"SPHERE+SPHERE", "SPHERE+ULTIMATE", "ULTIMATE+ULTIMATE", "GIANT_PROJECTILE+GIANT_PROJECTILE",
			"GIANT_PROJECTILE+ULTIMATE", "BEAM+BEAM", "BEAM+ULTIMATE"));
	/** Réglages par compétence (clé = identifiant du profil, ex. "goro:raigo"). */
	public Map<String, Skill> skills = new LinkedHashMap<>();
	/** Marge (blocs) ajoutée à la somme des rayons pour détecter le contact. */
	public double contactMargin = 0.5;

	// ------------------------------------------------------------------ déroulé
	/** Durée de l'impact (flash, onde de choc) avant le QTE. */
	public int impactTicks = 14;
	/** Durée du QTE (4 s par défaut). */
	public int qteDurationTicks = 80;
	/** Délai avant le premier temps du QTE (le joueur voit la barre apparaître). */
	public int qteLeadInTicks = 12;
	/** Intervalle entre deux temps (fenêtres d'appui). */
	public int beatIntervalTicks = 11;
	/** Variation aléatoire de l'intervalle (+/-) : impossible de jouer « à l'aveugle ». */
	public int beatJitterTicks = 2;

	// ------------------------------------------------------------------ QTE
	/** 1 = normal ; 2 = fenêtres deux fois plus étroites ; 0,5 = deux fois plus larges. */
	public double difficulty = 1.0;
	/** Demi-largeur de la fenêtre PARFAIT (ticks). */
	public double perfectWindowTicks = 1.5;
	/** Demi-largeur de la fenêtre BIEN (ticks). */
	public double goodWindowTicks = 3.5;
	/** Poussée de la barre pour un PARFAIT / un BIEN (1 = toute la barre d'un côté). */
	public double perfectPush = 0.16;
	public double goodPush = 0.09;
	/** Pénalité d'un appui raté (hors fenêtre, ou deuxième appui dans la même fenêtre) : la barre recule. */
	public double missPenalty = 0.07;
	/** Pénalité d'un temps laissé passer sans appuyer. */
	public double skippedBeatPenalty = 0.02;
	/** Bonus de régularité : +X par réussite consécutive (série), plafonné à comboMax. */
	public double comboBonus = 0.12;
	public int comboMax = 4;
	/** Vitesse de progression globale de la barre (multiplie toutes les poussées). */
	public double progressSpeed = 1.0;
	/** Influence de la puissance des attaques (charge) : dérive par tick de la barre vers la plus puissante. */
	public double powerInfluence = 0.0015;
	/** Bonus de maîtrise : +X par niveau de joueur au-delà du 1er, plafonné. */
	public double masteryBonusPerLevel = 0.002;
	public double masteryBonusMax = 0.10;
	/** Écart (|barre|) sous lequel la fin du QTE donne une égalité. */
	public double drawThreshold = 0.10;
	/** La barre atteint un bord (domination totale) : fin immédiate. */
	public boolean earlyFinish = true;
	/** Compensation de latence maximale (ticks) : le serveur retire le ping du joueur, jamais plus que ça. */
	public double maxLatencyCompensationTicks = 6.0;
	/** Retard fixe de la chaîne d entrée (touche lue au tick client suivant, paquet traité au tick serveur suivant). */
	public double inputDelayTicks = 1.0;
	/** Précision des mobs / boss (0 à 1) dans la confrontation automatique. */
	public double mobAccuracy = 0.45;
	public double bossAccuracy = 0.78;
	/** PV max à partir desquels un mob est traité comme un boss. */
	public double bossHealth = 150.0;

	// ------------------------------------------------------------------ victoire
	public int victoryTicks = 24;
	public double winSizeBonus = 1.35;
	public double winDamageBonus = 1.30;
	public double winBlastRadiusBonus = 1.25;
	public double winCraterBonus = 1.20;
	public double winParticleBonus = 1.5;
	public double winSoundBonus = 1.5;
	/** Onde de choc 3D quand le vainqueur repart. */
	public boolean winShockwave = true;
	/** Le bonus du vainqueur agrandit aussi son cratère (sinon : cratère normal de l'attaque). */
	public boolean winTerrainDestruction = true;

	// ------------------------------------------------------------------ égalité
	public int drawTicks = 34;
	/** Explosion d'égalité : rayon = plus grand rayon d'explosion des deux attaques x ce facteur. */
	public double drawRadiusMultiplier = 1.25;
	/** Dégâts = moyenne des dégâts des deux attaques x ce facteur. */
	public double drawDamageMultiplier = 1.0;
	/** L'explosion d'égalité touche aussi les deux lanceurs. */
	public boolean drawHurtsCasters = true;

	// ------------------------------------------------------------------ destruction du terrain (clash)
	/** false = les explosions de clash ne cassent aucun bloc. */
	public boolean destroyTerrain = true;
	/** true = destruction purement visuelle (débris projetés, aucun bloc réellement retiré). */
	public boolean visualOnlyDestruction = false;
	/** Rayon maximal de destruction (blocs). */
	public double maxDestructionRadius = 14.0;
	/** Nombre maximal de blocs retirés par explosion de clash. */
	public int maxBlocks = 2500;
	/** Blocs retirés par tick (destruction étalée : pas de pic de lag). */
	public int blocksPerTick = 220;
	/** Dureté maximale d'un bloc cassable (obsidienne = 50 ; -1 = indestructible, toujours respecté). */
	public double maxBlockHardness = 30.0;
	/** Distance au spawn du monde en dessous de laquelle rien n'est détruit (0 = désactivé). */
	public int protectedSpawnRadius = 0;

	// ------------------------------------------------------------------ performances
	/** Multiplicateur global des particules des clashs. */
	public double particleDensity = 1.0;
	/** Au-delà de cette distance (blocs) d'un spectateur, les effets sont allégés. */
	public double lodDistance = 48.0;
	/** Distance d'envoi des données du clash (HUD des participants exclu, toujours envoyé). */
	public double syncRange = 160.0;
	/** Nombre maximal de clashs simultanés sur le serveur. */
	public int maxSessions = 8;
	/** Secousse de caméra et flash blanc (côté client). */
	public boolean cameraShake = true;
	public boolean screenFlash = true;

	public int configVersion = 1;

	/** Réglage par compétence. */
	public static final class Skill {
		public boolean enabled = true;
		/** Multiplicateur de la puissance de cette compétence dans le clash. */
		public double power = 1.0;
		/** Si non vide : seules ces compétences peuvent l'affronter (ex. ["mera:entei"]). */
		public List<String> only = new ArrayList<>();
	}

	private static final Skill DEFAULT_SKILL = new Skill();
	private static ClashConfig instance = new ClashConfig();

	public static ClashConfig get() {
		return instance;
	}

	public Skill skill(String id) {
		Skill s = skills.get(id);
		return s == null ? DEFAULT_SKILL : s;
	}

	public boolean typesCompatible(ClashType a, ClashType b) {
		for (String pair : compatibility) {
			String[] p = pair.split("\\+");
			if (p.length != 2) {
				continue;
			}
			ClashType x = ClashType.byName(p[0].trim());
			ClashType y = ClashType.byName(p[1].trim());
			if ((x == a && y == b) || (x == b && y == a)) {
				return true;
			}
		}
		return false;
	}

	public static void load() {
		Path path = FabricLoader.getInstance().getConfigDir().resolve("minepiece-clash.json");
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		try {
			if (Files.exists(path)) {
				try (Reader reader = Files.newBufferedReader(path)) {
					ClashConfig loaded = gson.fromJson(reader, ClashConfig.class);
					if (loaded != null) {
						instance = loaded;
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Config des clashs illisible, valeurs par défaut utilisées.", e);
			instance = new ClashConfig();
		}
		instance.sanitize();
		try (Writer writer = Files.newBufferedWriter(path)) {
			gson.toJson(instance, writer);
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Impossible d'écrire la config des clashs.", e);
		}
	}

	private void sanitize() {
		if (compatibility == null) {
			compatibility = new ArrayList<>();
		}
		if (skills == null) {
			skills = new LinkedHashMap<>();
		}
		// chaque compétence enregistrée apparaît dans le fichier (réglable sans connaître les identifiants)
		for (ClashProfile p : ClashRegistry.all()) {
			skills.computeIfAbsent(p.id, k -> new Skill());
		}
		for (Skill s : skills.values()) {
			if (s != null) {
				s.power = clamp(s.power, 0.1, 10.0);
				if (s.only == null) {
					s.only = new ArrayList<>();
				}
			}
		}
		skills.values().removeIf(s -> s == null);
		contactMargin = clamp(contactMargin, 0.0, 4.0);
		impactTicks = clampI(impactTicks, 4, 60);
		qteDurationTicks = clampI(qteDurationTicks, 30, 400);
		qteLeadInTicks = clampI(qteLeadInTicks, 4, qteDurationTicks / 2);
		beatIntervalTicks = clampI(beatIntervalTicks, 5, 60);
		beatJitterTicks = clampI(beatJitterTicks, 0, beatIntervalTicks / 3);
		difficulty = clamp(difficulty, 0.25, 4.0);
		perfectWindowTicks = clamp(perfectWindowTicks, 0.5, 10.0);
		goodWindowTicks = clamp(goodWindowTicks, perfectWindowTicks, 15.0);
		perfectPush = clamp(perfectPush, 0.0, 1.0);
		goodPush = clamp(goodPush, 0.0, perfectPush);
		missPenalty = clamp(missPenalty, 0.0, 1.0);
		skippedBeatPenalty = clamp(skippedBeatPenalty, 0.0, 1.0);
		comboBonus = clamp(comboBonus, 0.0, 1.0);
		comboMax = clampI(comboMax, 0, 20);
		progressSpeed = clamp(progressSpeed, 0.1, 5.0);
		powerInfluence = clamp(powerInfluence, 0.0, 0.05);
		masteryBonusPerLevel = clamp(masteryBonusPerLevel, 0.0, 0.1);
		masteryBonusMax = clamp(masteryBonusMax, 0.0, 0.5);
		drawThreshold = clamp(drawThreshold, 0.0, 0.9);
		maxLatencyCompensationTicks = clamp(maxLatencyCompensationTicks, 0.0, 20.0);
		inputDelayTicks = clamp(inputDelayTicks, 0.0, 4.0);
		mobAccuracy = clamp(mobAccuracy, 0.0, 1.0);
		bossAccuracy = clamp(bossAccuracy, 0.0, 1.0);
		victoryTicks = clampI(victoryTicks, 6, 80);
		drawTicks = clampI(drawTicks, 10, 100);
		winSizeBonus = clamp(winSizeBonus, 1.0, 3.0);
		winDamageBonus = clamp(winDamageBonus, 1.0, 5.0);
		winBlastRadiusBonus = clamp(winBlastRadiusBonus, 1.0, 3.0);
		winCraterBonus = clamp(winCraterBonus, 1.0, 3.0);
		winParticleBonus = clamp(winParticleBonus, 1.0, 4.0);
		winSoundBonus = clamp(winSoundBonus, 1.0, 4.0);
		drawRadiusMultiplier = clamp(drawRadiusMultiplier, 0.2, 4.0);
		drawDamageMultiplier = clamp(drawDamageMultiplier, 0.0, 5.0);
		maxDestructionRadius = clamp(maxDestructionRadius, 0.0, 32.0);
		maxBlocks = clampI(maxBlocks, 0, 20000);
		blocksPerTick = clampI(blocksPerTick, 10, 2000);
		maxBlockHardness = clamp(maxBlockHardness, 0.0, 1000.0);
		protectedSpawnRadius = clampI(protectedSpawnRadius, 0, 10000);
		particleDensity = clamp(particleDensity, 0.0, 3.0);
		lodDistance = clamp(lodDistance, 8.0, 512.0);
		syncRange = clamp(syncRange, 32.0, 512.0);
		maxSessions = clampI(maxSessions, 1, 64);
	}

	private static double clamp(double v, double lo, double hi) {
		return Double.isNaN(v) ? lo : Math.max(lo, Math.min(hi, v));
	}

	private static int clampI(int v, int lo, int hi) {
		return Math.max(lo, Math.min(hi, v));
	}
}
