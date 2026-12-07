package minepiece.noah.ability.gomu;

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
 * Réglages du Gomu Gomu no Mi : config/minepiece-gomu.json (créé au premier lancement, complété à chaque mise à jour).
 * Durées en ticks (20 par seconde, 1 tick = 50 ms), distances en blocs, dégâts en points de vie (avant le bonus de niveau
 * et le Haki de l'Armement).
 *
 * Chaque coup suit cinq phases : anticipation (pose du corps, armement du bras, tension), accélération (extension),
 * impact, rétraction, récupération. Les durées de toutes les phases sont envoyées aux clients avec chaque technique :
 * les animations restent calées sur le serveur même si la config d'un client est différente.
 * Partie visuelle (caméra, images rémanentes, forme des bras, mode debug) : lue par chaque client, pour lui seul.
 *
 * Version 2 (refonte) : nouvelles chronologies et statistiques ; un ancien fichier est remis aux nouvelles valeurs (les
 * réglages visuels sont gardés). Version 3 : Red Hawk armé plus loin en arrière (redHawkPullBack 1,5 -> 4 blocs, si
 * l'ancienne valeur par défaut n'avait pas été changée).
 */
public final class GomuConfig {
	public static final int VERSION = 3;

	// ------------------------------------------------------------------ W : Gomu Gomu no Pistol (0,95 s)
	public double pistolRange = 16.0;
	/** 0-200 ms rotation du torse, 200-350 ms bras étiré en arrière, 350-500 ms projection, 500-550 ms impact, 550-800 ms rétraction, 800-950 ms retour. */
	public int pistolPoseTicks = 4;
	public int pistolCockTicks = 3;
	public int pistolTensionTicks = 0;
	public int pistolExtendTicks = 3;
	public int pistolImpactTicks = 1;
	public int pistolRetractTicks = 5;
	public int pistolRecoverTicks = 3;
	public double pistolDamage = 12.0;
	public double pistolKnockback = 0.9;
	public int pistolCooldown = 60;
	/** Distance du poing armé derrière l'épaule (blocs). */
	public double pistolPullBack = 1.9;

	// ------------------------------------------------------------------ X : Gomu Gomu no Gatling (2,7 s)
	public double gatlingRange = 10.0;
	/** 0-300 ms préparation, 300-2300 ms rafale continue, 2300-2450 ms dernier coup, 2450-2700 ms récupération. */
	public int gatlingPrepTicks = 6;
	public int gatlingBarrageTicks = 40;
	public int gatlingFinalTicks = 3;
	public int gatlingRecoverTicks = 5;
	/** Frappes dessinées pendant la rafale (indépendantes des dégâts du serveur). */
	public int gatlingVisualPunches = 18;
	/** Dégâts serveur : un coup tous les N ticks pendant la rafale. */
	public int gatlingHitEveryTicks = 2;
	public double gatlingConeDegrees = 22.0;
	/** Dégâts totaux sur une cible qui reste dans la rafale du début à la fin (part du dernier coup : gatlingFinalShare). */
	public double gatlingTotalDamage = 24.0;
	public double gatlingFinalShare = 0.25;
	public double gatlingKnockback = 0.04;
	public double gatlingFinalKnockback = 1.2;
	/** Relâcher X passe au dernier coup (après au moins 10 ticks de rafale). */
	public boolean gatlingStopOnRelease = true;
	public int gatlingCooldown = 160;

	// ------------------------------------------------------------------ C : Gomu Gomu no Bazooka (1,3 s)
	public double bazookaRange = 12.0;
	/** 0-250 ms préparation du corps, 250-550 ms bras étirés loin derrière, 550-650 ms tension, 650-850 ms projection, 850-900 ms impact, 900-1300 ms retour. */
	public int bazookaPoseTicks = 5;
	public int bazookaCockTicks = 6;
	public int bazookaTensionTicks = 2;
	public int bazookaExtendTicks = 4;
	public int bazookaImpactTicks = 1;
	public int bazookaRetractTicks = 5;
	public int bazookaRecoverTicks = 3;
	public double bazookaDamage = 22.0;
	public double bazookaRadius = 1.8;
	public double bazookaKnockback = 2.8;
	public int bazookaCooldown = 120;
	/** Jusqu'où les deux bras reculent derrière le joueur (blocs). */
	public double bazookaPullBack = 4.2;

	// ------------------------------------------------------------------ V : Gomu Gomu no Rocket
	public double rocketRange = 35.0;
	/** Les mains filent vers la surface et s'y accrochent, puis tension (posture de fronde), puis propulsion. */
	public int rocketGrabTicks = 5;
	public int rocketTensionTicks = 5;
	public int rocketMaxFlyTicks = 40;
	/** Vitesse de départ, accélération par tick, vitesse maximale (blocs par tick). */
	public double rocketStartSpeed = 0.35;
	public double rocketAcceleration = 0.32;
	public double rocketMaxSpeed = 2.4;
	public double rocketKeepMomentum = 0.6;
	public double rocketDamage = 8.0;
	public int rocketCooldown = 100;

	// ------------------------------------------------------------------ Gear Second : W / X / C / V
	/** W : Jet Pistol (0,45 s) : 0-100 ms préparation, 100-200 ms extension, impact à 200 ms, 200-350 ms rétraction, 350-450 ms retour. */
	public double jetPistolRange = 18.0;
	public int jetPistolPoseTicks = 1;
	public int jetPistolCockTicks = 1;
	public int jetPistolTensionTicks = 0;
	public int jetPistolExtendTicks = 2;
	public int jetPistolImpactTicks = 1;
	public int jetPistolRetractTicks = 2;
	public int jetPistolRecoverTicks = 2;
	public double jetPistolDamage = 18.0;
	public double jetPistolKnockback = 1.4;
	public int jetPistolCooldown = 40;
	public double jetPistolPullBack = 0.35;

	/** X : Jet Gatling (2,65 s) : 0-200 ms préparation, 200-2200 ms rafale, 2200-2350 ms coup final, 2350-2650 ms récupération. */
	public double jetGatlingRange = 12.0;
	public int jetGatlingPrepTicks = 4;
	public int jetGatlingBarrageTicks = 40;
	public int jetGatlingFinalTicks = 3;
	public int jetGatlingRecoverTicks = 6;
	public int jetGatlingVisualPunches = 44;
	public int jetGatlingHitEveryTicks = 2;
	public double jetGatlingConeDegrees = 24.0;
	public double jetGatlingTotalDamage = 42.0;
	public double jetGatlingFinalShare = 0.25;
	public double jetGatlingKnockback = 0.03;
	public double jetGatlingFinalKnockback = 1.8;
	public int jetGatlingCooldown = 200;

	/** C : Jet Bazooka (0,65 s) : 0-150 ms armement, 150-300 ms projection, double impact à 300 ms, 300-500 ms rétraction, 500-650 ms retour. */
	public double jetBazookaRange = 15.0;
	public int jetBazookaPoseTicks = 1;
	public int jetBazookaCockTicks = 2;
	public int jetBazookaTensionTicks = 0;
	public int jetBazookaExtendTicks = 3;
	public int jetBazookaImpactTicks = 1;
	public int jetBazookaRetractTicks = 3;
	public int jetBazookaRecoverTicks = 3;
	public double jetBazookaDamage = 32.0;
	public double jetBazookaRadius = 2.4;
	public double jetBazookaKnockback = 3.4;
	/** Souffle d'air autour de l'impact : repousse (sans dégâts) jusqu'à ce rayon. */
	public double jetBazookaBlastRadius = 4.5;
	public int jetBazookaCooldown = 100;
	public double jetBazookaPullBack = 2.4;

	/**
	 * V : Red Hawk (1,4 s) : 0-250 ms posture et rotation du torse, 250-550 ms armement et Haki, 550-700 ms tension,
	 * 700-850 ms projection et embrasement, impact à 850 ms, 850-1050 ms dissipation des flammes, 1050-1400 ms retour.
	 */
	public double redHawkRange = 14.0;
	public int redHawkPoseTicks = 5;
	public int redHawkCockTicks = 6;
	public int redHawkTensionTicks = 3;
	public int redHawkExtendTicks = 3;
	public int redHawkImpactTicks = 3;
	public int redHawkRetractTicks = 4;
	public int redHawkRecoverTicks = 4;
	public double redHawkDamage = 45.0;
	public double redHawkKnockback = 2.2;
	public double redHawkBurnSeconds = 6.0;
	public double redHawkRadius = 2.2;
	public double redHawkAreaDamage = 10.0;
	public boolean redHawkFireBlocks = false;
	public int redHawkCooldown = 300;
	/** Recul du poing armé derrière le joueur (blocs) : le bras s'étire loin en arrière avant de partir. */
	public double redHawkPullBack = 4.0;

	/**
	 * B : Gear Second. Il dure gear2DurationSeconds (après le passage animé de 2 s), puis le corps relâche la pression tout
	 * seul ; ensuite il faut gear2CooldownSeconds avant de pouvoir le réactiver (compté dès qu'il s'arrête : temps écoulé,
	 * retour volontaire avec B, faim, mort).
	 */
	public int gear2DurationSeconds = 45;
	public int gear2CooldownSeconds = 60;

	// ------------------------------------------------------------------ visuel (chaque client)
	public boolean cameraShake = true;
	public double cameraShakeStrength = 1.0;
	public boolean impactRecoil = true;
	/** La vue suit un peu la rotation du torse pendant les coups (1re personne ; image seulement, la visée ne bouge pas). */
	public boolean cameraSway = true;
	public boolean rocketFovBoost = true;
	public double rocketFovAmount = 0.12;
	/** Images rémanentes des bras (Gatling) : positions précédentes des vrais bras, purement visuelles. */
	public boolean afterimages = true;
	public int maxAfterimages = 6;
	public boolean speedLines = true;
	public double armWidth = 1.0;
	public double fistScale = 1.0;
	public double curvature = 1.0;
	public double bounceIntensity = 1.0;
	public double armThinning = 0.3;
	public double gear2CameraTilt = 10.0;
	public double gear2CameraDip = 0.3;
	public boolean gear2CameraShake = true;
	public double gear2Steam = 1.0;
	public double gear2SteamFirstPerson = 0.6;
	/**
	 * Mode debug (commande /gomudebug) : trajectoires des poings, épaules / coudes / poignets, sphères de collision des
	 * poings, instant d'impact, nom et temps de la phase en cours.
	 */
	public boolean debug = false;

	public int configVersion = VERSION;

	private static GomuConfig instance;

	public static GomuConfig get() {
		if (instance == null) {
			load();
		}
		return instance;
	}

	private static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve("minepiece-gomu.json");
	}

	public static void load() {
		Path path = path();
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		instance = new GomuConfig();
		try {
			if (Files.exists(path)) {
				try (Reader reader = Files.newBufferedReader(path)) {
					GomuConfig loaded = gson.fromJson(reader, GomuConfig.class);
					if (loaded != null) {
						if (loaded.configVersion < 2) {
							// refonte : nouvelles chronologies et statistiques ; on garde les préférences visuelles du joueur
							MinePiece.LOGGER.info("Config Gomu Gomu : passage en version {} (nouvelles animations et statistiques).", VERSION);
							instance.copyVisual(loaded);
						} else {
							instance = loaded;
							if (loaded.configVersion < 3 && loaded.redHawkPullBack == 1.5) {
								// version 3 : Red Hawk armé bien plus loin en arrière (l'ancienne valeur par défaut seulement)
								instance.redHawkPullBack = new GomuConfig().redHawkPullBack;
							}
						}
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Config Gomu Gomu illisible, valeurs par défaut utilisées.", e);
			instance = new GomuConfig();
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
			MinePiece.LOGGER.warn("Impossible d'écrire la config Gomu Gomu.", e);
		}
	}

	private void copyVisual(GomuConfig o) {
		cameraShake = o.cameraShake;
		cameraShakeStrength = o.cameraShakeStrength;
		impactRecoil = o.impactRecoil;
		rocketFovBoost = o.rocketFovBoost;
		rocketFovAmount = o.rocketFovAmount;
		afterimages = o.afterimages;
		speedLines = o.speedLines;
		gear2CameraTilt = o.gear2CameraTilt;
		gear2CameraDip = o.gear2CameraDip;
		gear2CameraShake = o.gear2CameraShake;
		gear2Steam = o.gear2Steam;
		gear2SteamFirstPerson = o.gear2SteamFirstPerson;
	}

	private void sanitize() {
		pistolRange = clamp(pistolRange, 2, 64);
		pistolPoseTicks = clamp(pistolPoseTicks, 0, 40);
		pistolCockTicks = clamp(pistolCockTicks, 0, 40);
		pistolTensionTicks = clamp(pistolTensionTicks, 0, 40);
		pistolExtendTicks = clamp(pistolExtendTicks, 1, 40);
		pistolImpactTicks = clamp(pistolImpactTicks, 1, 20);
		pistolRetractTicks = clamp(pistolRetractTicks, 1, 40);
		pistolRecoverTicks = clamp(pistolRecoverTicks, 0, 40);
		pistolDamage = clamp(pistolDamage, 0, 500);
		pistolKnockback = clamp(pistolKnockback, 0, 10);
		pistolCooldown = clamp(pistolCooldown, 0, 72000);
		pistolPullBack = clamp(pistolPullBack, 0.2, 6);
		gatlingRange = clamp(gatlingRange, 2, 48);
		gatlingPrepTicks = clamp(gatlingPrepTicks, 1, 40);
		gatlingBarrageTicks = clamp(gatlingBarrageTicks, 10, 200);
		gatlingFinalTicks = clamp(gatlingFinalTicks, 1, 20);
		gatlingRecoverTicks = clamp(gatlingRecoverTicks, 1, 40);
		gatlingVisualPunches = clamp(gatlingVisualPunches, 4, 120);
		gatlingHitEveryTicks = clamp(gatlingHitEveryTicks, 1, 20);
		gatlingConeDegrees = clamp(gatlingConeDegrees, 2, 80);
		gatlingTotalDamage = clamp(gatlingTotalDamage, 0, 1000);
		gatlingFinalShare = clamp(gatlingFinalShare, 0, 0.9);
		gatlingKnockback = clamp(gatlingKnockback, 0, 5);
		gatlingFinalKnockback = clamp(gatlingFinalKnockback, 0, 10);
		gatlingCooldown = clamp(gatlingCooldown, 0, 72000);
		bazookaRange = clamp(bazookaRange, 2, 64);
		bazookaPoseTicks = clamp(bazookaPoseTicks, 0, 40);
		bazookaCockTicks = clamp(bazookaCockTicks, 1, 40);
		bazookaTensionTicks = clamp(bazookaTensionTicks, 0, 40);
		bazookaExtendTicks = clamp(bazookaExtendTicks, 1, 40);
		bazookaImpactTicks = clamp(bazookaImpactTicks, 1, 20);
		bazookaRetractTicks = clamp(bazookaRetractTicks, 1, 40);
		bazookaRecoverTicks = clamp(bazookaRecoverTicks, 0, 40);
		bazookaDamage = clamp(bazookaDamage, 0, 1000);
		bazookaRadius = clamp(bazookaRadius, 0.5, 8);
		bazookaKnockback = clamp(bazookaKnockback, 0, 10);
		bazookaCooldown = clamp(bazookaCooldown, 0, 72000);
		bazookaPullBack = clamp(bazookaPullBack, 0.5, 10);
		rocketRange = clamp(rocketRange, 4, 96);
		rocketGrabTicks = clamp(rocketGrabTicks, 1, 40);
		rocketTensionTicks = clamp(rocketTensionTicks, 0, 40);
		rocketMaxFlyTicks = clamp(rocketMaxFlyTicks, 5, 200);
		rocketStartSpeed = clamp(rocketStartSpeed, 0.05, 4);
		rocketAcceleration = clamp(rocketAcceleration, 0, 2);
		rocketMaxSpeed = clamp(rocketMaxSpeed, 0.2, 4);
		rocketKeepMomentum = clamp(rocketKeepMomentum, 0, 1);
		rocketDamage = clamp(rocketDamage, 0, 500);
		rocketCooldown = clamp(rocketCooldown, 0, 72000);
		jetPistolRange = clamp(jetPistolRange, 2, 64);
		jetPistolPoseTicks = clamp(jetPistolPoseTicks, 0, 40);
		jetPistolCockTicks = clamp(jetPistolCockTicks, 0, 40);
		jetPistolTensionTicks = clamp(jetPistolTensionTicks, 0, 40);
		jetPistolExtendTicks = clamp(jetPistolExtendTicks, 1, 40);
		jetPistolImpactTicks = clamp(jetPistolImpactTicks, 1, 20);
		jetPistolRetractTicks = clamp(jetPistolRetractTicks, 1, 40);
		jetPistolRecoverTicks = clamp(jetPistolRecoverTicks, 0, 40);
		jetPistolDamage = clamp(jetPistolDamage, 0, 500);
		jetPistolKnockback = clamp(jetPistolKnockback, 0, 10);
		jetPistolCooldown = clamp(jetPistolCooldown, 0, 72000);
		jetPistolPullBack = clamp(jetPistolPullBack, 0.05, 6);
		jetGatlingRange = clamp(jetGatlingRange, 2, 48);
		jetGatlingPrepTicks = clamp(jetGatlingPrepTicks, 1, 40);
		jetGatlingBarrageTicks = clamp(jetGatlingBarrageTicks, 10, 200);
		jetGatlingFinalTicks = clamp(jetGatlingFinalTicks, 1, 20);
		jetGatlingRecoverTicks = clamp(jetGatlingRecoverTicks, 1, 40);
		jetGatlingVisualPunches = clamp(jetGatlingVisualPunches, 4, 160);
		jetGatlingHitEveryTicks = clamp(jetGatlingHitEveryTicks, 1, 20);
		jetGatlingConeDegrees = clamp(jetGatlingConeDegrees, 2, 80);
		jetGatlingTotalDamage = clamp(jetGatlingTotalDamage, 0, 1000);
		jetGatlingFinalShare = clamp(jetGatlingFinalShare, 0, 0.9);
		jetGatlingKnockback = clamp(jetGatlingKnockback, 0, 5);
		jetGatlingFinalKnockback = clamp(jetGatlingFinalKnockback, 0, 10);
		jetGatlingCooldown = clamp(jetGatlingCooldown, 0, 72000);
		jetBazookaRange = clamp(jetBazookaRange, 2, 64);
		jetBazookaPoseTicks = clamp(jetBazookaPoseTicks, 0, 40);
		jetBazookaCockTicks = clamp(jetBazookaCockTicks, 1, 40);
		jetBazookaTensionTicks = clamp(jetBazookaTensionTicks, 0, 40);
		jetBazookaExtendTicks = clamp(jetBazookaExtendTicks, 1, 40);
		jetBazookaImpactTicks = clamp(jetBazookaImpactTicks, 1, 20);
		jetBazookaRetractTicks = clamp(jetBazookaRetractTicks, 1, 40);
		jetBazookaRecoverTicks = clamp(jetBazookaRecoverTicks, 0, 40);
		jetBazookaDamage = clamp(jetBazookaDamage, 0, 1000);
		jetBazookaRadius = clamp(jetBazookaRadius, 0.5, 8);
		jetBazookaKnockback = clamp(jetBazookaKnockback, 0, 10);
		jetBazookaBlastRadius = clamp(jetBazookaBlastRadius, 0, 12);
		jetBazookaCooldown = clamp(jetBazookaCooldown, 0, 72000);
		jetBazookaPullBack = clamp(jetBazookaPullBack, 0.5, 10);
		redHawkRange = clamp(redHawkRange, 2, 64);
		redHawkPoseTicks = clamp(redHawkPoseTicks, 0, 40);
		redHawkCockTicks = clamp(redHawkCockTicks, 1, 40);
		redHawkTensionTicks = clamp(redHawkTensionTicks, 0, 40);
		redHawkExtendTicks = clamp(redHawkExtendTicks, 1, 40);
		redHawkImpactTicks = clamp(redHawkImpactTicks, 1, 20);
		redHawkRetractTicks = clamp(redHawkRetractTicks, 1, 40);
		redHawkRecoverTicks = clamp(redHawkRecoverTicks, 0, 40);
		redHawkDamage = clamp(redHawkDamage, 0, 1000);
		redHawkKnockback = clamp(redHawkKnockback, 0, 10);
		redHawkBurnSeconds = clamp(redHawkBurnSeconds, 0, 60);
		redHawkRadius = clamp(redHawkRadius, 0, 8);
		redHawkAreaDamage = clamp(redHawkAreaDamage, 0, 1000);
		redHawkCooldown = clamp(redHawkCooldown, 0, 72000);
		redHawkPullBack = clamp(redHawkPullBack, 0.2, 6);
		gear2DurationSeconds = clamp(gear2DurationSeconds, 5, 3600);
		gear2CooldownSeconds = clamp(gear2CooldownSeconds, 0, 3600);
		cameraShakeStrength = clamp(cameraShakeStrength, 0, 3);
		rocketFovAmount = clamp(rocketFovAmount, 0, 0.5);
		maxAfterimages = clamp(maxAfterimages, 0, 12);
		armWidth = clamp(armWidth, 0.4, 3);
		fistScale = clamp(fistScale, 0.5, 3);
		curvature = clamp(curvature, 0, 2);
		bounceIntensity = clamp(bounceIntensity, 0, 2);
		armThinning = clamp(armThinning, 0, 0.6);
		gear2CameraTilt = clamp(gear2CameraTilt, 0, 30);
		gear2CameraDip = clamp(gear2CameraDip, 0, 1);
		gear2Steam = clamp(gear2Steam, 0, 3);
		gear2SteamFirstPerson = clamp(gear2SteamFirstPerson, 0, 1);
	}

	// ------------------------------------------------------------------ chronologies (envoyées aux clients)

	/** Chronologie d'un coup à un ou deux bras (Pistol, Bazooka, Red Hawk et versions Jet), selon le Gear. */
	public GomuTiming strike(int action, boolean jet) {
		return switch (action) {
			case GomuAbilities.ACT_RED_HAWK -> new GomuTiming(redHawkPoseTicks, redHawkCockTicks, redHawkTensionTicks, redHawkExtendTicks, redHawkImpactTicks,
					redHawkRetractTicks, redHawkRecoverTicks);
			case GomuAbilities.ACT_BAZOOKA -> jet
					? new GomuTiming(jetBazookaPoseTicks, jetBazookaCockTicks, jetBazookaTensionTicks, jetBazookaExtendTicks, jetBazookaImpactTicks,
							jetBazookaRetractTicks, jetBazookaRecoverTicks)
					: new GomuTiming(bazookaPoseTicks, bazookaCockTicks, bazookaTensionTicks, bazookaExtendTicks, bazookaImpactTicks, bazookaRetractTicks,
							bazookaRecoverTicks);
			default -> jet
					? new GomuTiming(jetPistolPoseTicks, jetPistolCockTicks, jetPistolTensionTicks, jetPistolExtendTicks, jetPistolImpactTicks,
							jetPistolRetractTicks, jetPistolRecoverTicks)
					: new GomuTiming(pistolPoseTicks, pistolCockTicks, pistolTensionTicks, pistolExtendTicks, pistolImpactTicks, pistolRetractTicks,
							pistolRecoverTicks);
		};
	}

	/** Les durées d'une technique, rangées dans un long (un octet chacune, 8 au plus) pour le paquet envoyé aux clients. */
	public static long pack(int... v) {
		long out = 0;
		for (int i = 0; i < Math.min(8, v.length); i++) {
			out |= (long) (v[i] & 255) << (i * 8);
		}
		return out;
	}

	public static int unpack(long packed, int index) {
		return (int) (packed >>> (index * 8) & 255);
	}

	private static double clamp(double v, double lo, double hi) {
		return Math.max(lo, Math.min(hi, v));
	}

	private static int clamp(int v, int lo, int hi) {
		return Math.max(lo, Math.min(hi, v));
	}
}
