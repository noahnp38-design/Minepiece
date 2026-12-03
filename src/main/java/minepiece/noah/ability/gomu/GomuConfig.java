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
 * Durées en ticks (20 par seconde), distances en blocs. Les dégâts sont les dégâts de base, avant le bonus de niveau et
 * le Haki de l'Armement.
 *
 * Partie serveur (portées, durées, dégâts, recharges) : c'est le serveur qui décide ; les durées sont envoyées aux clients
 * avec chaque technique, les animations restent donc calées même si la config du client est différente.
 * Partie visuelle (caméra, images rémanentes, forme des bras) : lue par chaque client, pour lui seul.
 */
public final class GomuConfig {
	// ------------------------------------------------------------------ W : Gomu Gomu no Pistol
	/** Portée du poing. */
	public double pistolRange = 18.0;
	/** Préparation (le bras recule), extension (le poing part), rétractation, rebond élastique final. */
	public int pistolPrepTicks = 4;
	public int pistolExtendTicks = 5;
	public int pistolRetractTicks = 7;
	public int pistolBounceTicks = 4;
	public double pistolDamage = 9.0;
	/** Recul de la cible touchée. */
	public double pistolKnockback = 0.9;
	public int pistolCooldown = 100;

	// ------------------------------------------------------------------ X : Gomu Gomu no Gatling
	public double gatlingRange = 12.0;
	/** Durée de la rafale (relâcher X l'arrête plus tôt, voir gatlingStopOnRelease). */
	public int gatlingDurationTicks = 50;
	/** Un coup tous les N ticks (2 : 10 coups par seconde, en alternant gauche et droite). */
	public int gatlingHitEveryTicks = 2;
	/** Demi-angle du cône devant le joueur (degrés). */
	public double gatlingConeDegrees = 22.0;
	/** Dégâts de TOUTE la rafale sur une cible qui reste dedans du début à la fin (répartis sur chaque coup). */
	public double gatlingTotalDamage = 32.0;
	/** Très petit recul à chaque coup : la cible reste dans la rafale. */
	public double gatlingKnockback = 0.04;
	public boolean gatlingStopOnRelease = true;
	public int gatlingCooldown = 240;

	// ------------------------------------------------------------------ C : Gomu Gomu no Bazooka
	public double bazookaRange = 15.0;
	/** Préparation (bras étirés derrière le joueur, sous tension), projection, rétractation, rebond. */
	public int bazookaPrepTicks = 12;
	public int bazookaProjectTicks = 4;
	public int bazookaRetractTicks = 8;
	public int bazookaBounceTicks = 4;
	public double bazookaDamage = 18.0;
	/** Rayon de l'impact des deux paumes. */
	public double bazookaRadius = 1.8;
	/** Très forte projection de la cible. */
	public double bazookaKnockback = 2.6;
	public int bazookaCooldown = 240;

	// ------------------------------------------------------------------ V : Gomu Gomu no Rocket
	/** Distance maximale d'accroche (un bloc solide visé). */
	public double rocketRange = 35.0;
	/** Les mains filent vers le bloc, puis les bras se tendent avant la propulsion. */
	public int rocketGrabTicks = 5;
	public int rocketTensionTicks = 3;
	/** Durée maximale de la propulsion. */
	public int rocketMaxFlyTicks = 40;
	/** Vitesse de départ, accélération par tick, vitesse maximale (blocs par tick). */
	public double rocketStartSpeed = 0.4;
	public double rocketAcceleration = 0.3;
	public double rocketMaxSpeed = 2.4;
	/** Part de la vitesse gardée quand les mains lâchent (0 : arrêt net, 1 : tout l'élan). */
	public double rocketKeepMomentum = 0.6;
	/** Créatures percutées pendant le vol. */
	public double rocketDamage = 8.0;
	public int rocketCooldown = 300;

	// ------------------------------------------------------------------ visuel (chaque client)
	/** Petit tremblement de la caméra aux impacts (n'agit que sur l'image : la visée ne bouge pas). */
	public boolean cameraShake = true;
	public double cameraShakeStrength = 1.0;
	/** Léger recul de la vue sur les coups puissants (Pistol, Bazooka) ; image seulement. */
	public boolean impactRecoil = true;
	/** Champ de vision un peu plus large pendant la propulsion du Rocket. */
	public boolean rocketFovBoost = true;
	public double rocketFovAmount = 0.12;
	/** Bras et poings rémanents du Gatling (purement visuels). */
	public boolean afterimages = true;
	public int maxAfterimages = 6;
	/** Traînées de vitesse blanches et anneaux d'air. */
	public boolean speedLines = true;
	/** Largeur des bras (1 : bras normal), taille des poings (1 : poing normal). */
	public double armWidth = 1.0;
	public double fistScale = 1.0;
	/** Courbure des bras (0 : bras droits, 1 : normal, 2 : très souples). */
	public double curvature = 1.0;
	/** Intensité du rebond élastique et des ondulations. */
	public double bounceIntensity = 1.0;
	/** Affinement maximal d'un bras très long (0.3 : 30 % plus fin au milieu). */
	public double armThinning = 0.3;
	/**
	 * Gear Second (chaque client) : inclinaison de la vue vers le sol pendant le passage (degrés ; 0 : aucune), descente de
	 * la vue (blocs), tremblement à la libération de pression. Image seulement : la visée ne bouge jamais.
	 */
	public double gear2CameraTilt = 10.0;
	public double gear2CameraDip = 0.3;
	public boolean gear2CameraShake = true;
	/** Quantité de vapeur du Gear Second (1 : normale ; 0 : aucune), et part vue à la 1re personne (autour des avant-bras). */
	public double gear2Steam = 1.0;
	public double gear2SteamFirstPerson = 0.6;

	public int configVersion = 1;

	private static GomuConfig instance;

	public static GomuConfig get() {
		if (instance == null) {
			load();
		}
		return instance;
	}

	public static void load() {
		Path path = FabricLoader.getInstance().getConfigDir().resolve("minepiece-gomu.json");
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		instance = new GomuConfig();
		try {
			if (Files.exists(path)) {
				try (Reader reader = Files.newBufferedReader(path)) {
					GomuConfig loaded = gson.fromJson(reader, GomuConfig.class);
					if (loaded != null) {
						instance = loaded;
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Config Gomu Gomu illisible, valeurs par défaut utilisées.", e);
			instance = new GomuConfig();
		}
		instance.sanitize();
		try (Writer writer = Files.newBufferedWriter(path)) {
			gson.toJson(instance, writer);
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Impossible d'écrire la config Gomu Gomu.", e);
		}
	}

	private void sanitize() {
		pistolRange = clamp(pistolRange, 2, 64);
		pistolPrepTicks = clamp(pistolPrepTicks, 0, 60);
		pistolExtendTicks = clamp(pistolExtendTicks, 1, 60);
		pistolRetractTicks = clamp(pistolRetractTicks, 1, 60);
		pistolBounceTicks = clamp(pistolBounceTicks, 0, 40);
		pistolDamage = clamp(pistolDamage, 0, 500);
		pistolKnockback = clamp(pistolKnockback, 0, 10);
		pistolCooldown = clamp(pistolCooldown, 0, 72000);
		gatlingRange = clamp(gatlingRange, 2, 48);
		gatlingDurationTicks = clamp(gatlingDurationTicks, 4, 200);
		gatlingHitEveryTicks = clamp(gatlingHitEveryTicks, 1, 20);
		gatlingConeDegrees = clamp(gatlingConeDegrees, 2, 80);
		gatlingTotalDamage = clamp(gatlingTotalDamage, 0, 1000);
		gatlingKnockback = clamp(gatlingKnockback, 0, 5);
		gatlingCooldown = clamp(gatlingCooldown, 0, 72000);
		bazookaRange = clamp(bazookaRange, 2, 64);
		bazookaPrepTicks = clamp(bazookaPrepTicks, 2, 80);
		bazookaProjectTicks = clamp(bazookaProjectTicks, 1, 40);
		bazookaRetractTicks = clamp(bazookaRetractTicks, 1, 60);
		bazookaBounceTicks = clamp(bazookaBounceTicks, 0, 40);
		bazookaDamage = clamp(bazookaDamage, 0, 1000);
		bazookaRadius = clamp(bazookaRadius, 0.5, 8);
		bazookaKnockback = clamp(bazookaKnockback, 0, 10);
		bazookaCooldown = clamp(bazookaCooldown, 0, 72000);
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
		cameraShakeStrength = clamp(cameraShakeStrength, 0, 3);
		rocketFovAmount = clamp(rocketFovAmount, 0, 0.5);
		maxAfterimages = clamp(maxAfterimages, 0, 16);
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

	/** Les 4 durées d'une technique, rangées dans un entier (un octet chacune) pour le paquet envoyé aux clients. */
	public static int pack(int a, int b, int c, int d) {
		return (a & 255) | (b & 255) << 8 | (c & 255) << 16 | (d & 255) << 24;
	}

	public static int unpack(int packed, int index) {
		return packed >>> (index * 8) & 255;
	}

	private static double clamp(double v, double lo, double hi) {
		return Math.max(lo, Math.min(hi, v));
	}

	private static int clamp(int v, int lo, int hi) {
		return Math.max(lo, Math.min(hi, v));
	}
}
