package minepiece.noah.data;

import com.mojang.serialization.Codec;
import minepiece.noah.MinePiece;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;

public final class ModAttachments {
	/**
	 * Profil du joueur (race / faction / style).
	 * Sauvegardé avec le joueur, conservé à la mort, et synchronisé à tous les clients
	 * qui voient le joueur (pour afficher ailes, nageoires, etc.).
	 */
	public static final AttachmentType<PlayerProfile> PROFILE = AttachmentRegistry.<PlayerProfile>create(
			MinePiece.id("profile"),
			builder -> builder
					.persistent(PlayerProfile.CODEC)
					.copyOnDeath()
					.syncWith(PlayerProfile.STREAM_CODEC, AttachmentSyncPredicate.all())
	);

	/**
	 * Fruit du démon mangé par le joueur (absent = aucun). Sauvegardé et conservé à la mort.
	 * Synchronisé vers TOUS les joueurs : l'onglet Fruit de l'interface K, et le rendu des autres joueurs en multijoueur
	 * (transformation et Hydre du Doku, Prometheus et Zeus du Soru... ne se dessinent que si le client connaît leur fruit).
	 */
	public static final AttachmentType<DevilFruit> FRUIT = AttachmentRegistry.<DevilFruit>create(
			MinePiece.id("devil_fruit"),
			builder -> builder
					.persistent(DevilFruit.CODEC)
					.copyOnDeath()
					.syncWith(DevilFruit.STREAM_CODEC, AttachmentSyncPredicate.all())
	);

	/**
	 * Niveau et XP du joueur. Sauvegardé, conservé à la mort, synchronisé seulement vers le joueur concerné.
	 * Le client ne peut jamais l'écrire : seul le serveur modifie cette donnée (voir LevelSystem).
	 */
	public static final AttachmentType<PlayerLevel> LEVEL = AttachmentRegistry.<PlayerLevel>create(
			MinePiece.id("level"),
			builder -> builder
					.persistent(PlayerLevel.CODEC)
					.copyOnDeath()
					.syncWith(PlayerLevel.STREAM_CODEC, AttachmentSyncPredicate.targetOnly())
	);

	/**
	 * Points de statistiques (libres + placés dans HP / Épée / Pistolet / Fruit / Mêlée). Sauvegardés, gardés à la mort,
	 * envoyés au joueur seul. Seul le serveur les modifie (voir stats/StatSystem).
	 */
	public static final AttachmentType<PlayerStats> STATS = AttachmentRegistry.<PlayerStats>create(
			MinePiece.id("stats"),
			builder -> builder
					.persistent(PlayerStats.CODEC)
					.copyOnDeath()
					.syncWith(PlayerStats.STREAM_CODEC, AttachmentSyncPredicate.targetOnly())
	);

	/**
	 * Prime du joueur (en berries). Absente = 0.
	 * Sauvegardée, conservée à la mort et synchronisée (le client en a besoin pour l'interface du profil).
	 */
	public static final AttachmentType<Long> BOUNTY = AttachmentRegistry.<Long>create(
			MinePiece.id("bounty"),
			builder -> builder
					.persistent(Codec.LONG)
					.copyOnDeath()
					.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all())
	);

	/**
	 * Argent du joueur (berries), pour les shops. Absent = 0. Sauvegardé, conservé à la mort, synchronisé seulement vers le
	 * joueur concerné ; seul le serveur le modifie (voir economy/BerryBank).
	 */
	public static final AttachmentType<Long> BERRIES = AttachmentRegistry.<Long>create(
			MinePiece.id("berries"),
			builder -> builder
					.persistent(Codec.LONG)
					.copyOnDeath()
					.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.targetOnly())
	);

	/**
	 * Lunarien : vrai quand sa flamme dorsale est ÉTEINTE (+8 % de vitesse), absent ou faux quand elle est allumée
	 * (-8 % de dégâts reçus). Basculée par la touche de la flamme (RacePowers.toggleFlame). Sauvegardée, gardée à la mort,
	 * synchronisée à tous les clients (la flamme des autres Lunariens s'allume / s'éteint aussi à l'écran).
	 */
	public static final AttachmentType<Boolean> LUNARIAN_FLAME_OUT = AttachmentRegistry.<Boolean>create(
			MinePiece.id("lunarian_flame_out"),
			builder -> builder.persistent(Codec.BOOL).copyOnDeath()
					.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all())
	);

	/**
	 * Vrai pendant que le joueur charge le Dai Enkai : Entei (main droite levée). Synchronisé à tous les joueurs proches ;
	 * le client lève le bras droit dans le modèle du joueur. Non sauvegardé.
	 */
	public static final AttachmentType<Boolean> RAISE_HAND = AttachmentRegistry.<Boolean>create(
			MinePiece.id("raise_hand"),
			builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all())
	);

	/**
	 * Pheasant Beak (Hie Hie no Mi) : game time du début de l'attaque tant que le bras du joueur est couvert de glace.
	 * Non sauvegardé, synchronisé à tous les clients (chacun calcule la progression du gel et lève le bras).
	 */
	public static final AttachmentType<Long> ICE_ARM = AttachmentRegistry.<Long>create(
			MinePiece.id("ice_arm"),
			builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all())
	);

	/**
	 * Hie Hie no Mi : pose animée du joueur pendant une technique (temps de jeu du début * 8 + pose, voir
	 * ability/hie/HiePose, client/hie/HieAnim). Non sauvegardé, synchronisé à tous les clients.
	 */
	public static final AttachmentType<Long> HIE_POSE = AttachmentRegistry.<Long>create(
			MinePiece.id("hie_pose"),
			builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all())
	);

	/**
	 * Hie Hie no Mi (Logia) : parties du corps changées en glace qui viennent de se briser sous un coup sans Haki (temps,
	 * partie, point touché, sens du coup, codés par ability/hie/HieAbilities.packShatter ; rendu : client/hie/HieLayer).
	 * Non sauvegardé, synchronisé à tous.
	 */
	public static final AttachmentType<java.util.List<Long>> HIE_SHATTER = AttachmentRegistry.<java.util.List<Long>>create(
			MinePiece.id("hie_shatter"),
			builder -> builder.syncWith(ByteBufCodecs.VAR_LONG.apply(ByteBufCodecs.list(8)), AttachmentSyncPredicate.all())
	);

	/**
	 * Zushi Zushi no Mi : vrai pendant que le joueur se tient sur sa Plateforme gravitationnelle. Non sauvegardé,
	 * synchronisé à tous les clients : le joueur est alors dessiné DEBOUT sur la roche (et non assis comme sur une monture).
	 */
	public static final AttachmentType<Boolean> GRAVITY_RIDE = AttachmentRegistry.<Boolean>create(
			MinePiece.id("gravity_ride"),
			builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all())
	);

	/**
	 * Goro Goro no Mi : pose animée du joueur (temps de jeu du début * 16 + pose, voir ability/goro/GoroPose). Non sauvegardée,
	 * synchronisée à tous les clients (bras tendu, corps en foudre du Sango, bras levé, deux mains levées, lancer, KO sur le dos, relevé).
	 */
	public static final AttachmentType<Long> GORO_POSE = AttachmentRegistry.<Long>create(
			MinePiece.id("goro_pose"),
			builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all())
	);

	/**
	 * Moku Moku no Mi : pose animée du joueur (temps de jeu du début * 8 + pose, voir ability/moku/MokuPose). Non
	 * sauvegardée, synchronisée à tous les clients (coup de poing de fumée, propulsion, serpents, White Out).
	 */
	public static final AttachmentType<Long> MOKU_POSE = AttachmentRegistry.<Long>create(
			MinePiece.id("moku_pose"),
			builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all())
	);

	/**
	 * Yami Yami no Mi : pose animée du joueur (temps de jeu du début * 8 + pose, voir ability/yami/YamiPose). Non
	 * sauvegardée, synchronisée à tous les clients (main gauche du Kurouzu, coup de poing du bras droit).
	 */
	public static final AttachmentType<Long> YAMI_POSE = AttachmentRegistry.<Long>create(
			MinePiece.id("yami_pose"),
			builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all())
	);

	/**
	 * Yami Yami no Mi : aura de ténèbres (fumée noire autour du corps et au-dessus) visible jusqu'à ce temps de jeu
	 * (voir ability/yami/YamiAura). Non sauvegardée, synchronisée à tous les clients, qui dessinent la fumée eux-mêmes.
	 */
	public static final AttachmentType<Long> YAMI_AURA = AttachmentRegistry.<Long>create(
			MinePiece.id("yami_aura"),
			builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all())
	);

	/**
	 * Moku Moku no Mi, effet Logia : dernier coup qui a traversé le corps de fumée (temps de jeu * 4 + partie touchée, voir
	 * ability/moku/MokuLogia). Non sauvegardé, synchronisé à tous les clients (la partie se dissout puis se reforme).
	 */
	public static final AttachmentType<Long> MOKU_LOGIA = AttachmentRegistry.<Long>create(
			MinePiece.id("moku_logia"),
			builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all())
	);

	/**
	 * Mochi Mochi no Mi : trous ouverts dans le torse par les coups qui traversent le corps (temps de jeu, position et
	 * taille de chaque trou, codés par ability/mochi/MochiAbilities.packHole ; rendu : client/mochi/MochiLayer). Non
	 * sauvegardé, synchronisé à tous.
	 */
	public static final AttachmentType<java.util.List<Long>> MOCHI_HOLE = AttachmentRegistry.<java.util.List<Long>>create(
			MinePiece.id("mochi_hole"),
			builder -> builder.syncWith(ByteBufCodecs.VAR_LONG.apply(ByteBufCodecs.list(8)), AttachmentSyncPredicate.all())
	);

	/**
	 * Mera Mera no Mi et Goro Goro no Mi (Logia) : parties du corps devenues flammes ou éclairs là où un coup traverse le
	 * corps (temps, partie, point touché, sens du coup, élément, codés par ability/LogiaBody.pack ; rendu :
	 * client/logia/LogiaBodyLayer). Non sauvegardé, synchronisé à tous.
	 */
	public static final AttachmentType<java.util.List<Long>> LOGIA_BODY = AttachmentRegistry.<java.util.List<Long>>create(
			MinePiece.id("logia_body"),
			builder -> builder.syncWith(ByteBufCodecs.VAR_LONG.apply(ByteBufCodecs.list(8)), AttachmentSyncPredicate.all())
	);

	/**
	 * Soru Soru no Mi : le joueur est monté sur Zeus devenu géant et vole en le dirigeant (W du kit Zeus, voir
	 * ability/soru/SoruAbilities ; pilotage : client/soru/SoruRideClient). Non sauvegardé, synchronisé à tous.
	 */
	public static final AttachmentType<Boolean> SORU_RIDE = AttachmentRegistry.<Boolean>create(
			MinePiece.id("soru_ride"),
			builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all())
	);

	/**
	 * Soru Soru no Mi : kit actif (0 = Prometheus, 1 = Zeus ; touche R, voir ability/soru/SoruAbilities). Sauvegardé,
	 * synchronisé à tous (HUD, homies : client/soru/SoruFx).
	 */
	public static final AttachmentType<Integer> SORU_KIT = AttachmentRegistry.<Integer>create(
			MinePiece.id("soru_kit"),
			builder -> builder.persistent(com.mojang.serialization.Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all())
	);

	/**
	 * Mochi Mochi no Mi : pose animée du joueur pendant une technique (temps de jeu du début * 8 + pose, voir
	 * ability/mochi/MochiPose, client/mochi/MochiAnim). Non sauvegardé, synchronisé à tous les clients.
	 */
	public static final AttachmentType<Long> MOCHI_POSE = AttachmentRegistry.<Long>create(
			MinePiece.id("mochi_pose"),
			builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all())
	);

	/**
	 * Bomu Bomu no Mi : pose animée du joueur pendant une technique ((temps de jeu du début << 12) | (durée << 4) | pose, voir
	 * ability/bomu/BomuPose, client/bomu/BomuAnim). Non sauvegardé, synchronisé à tous les clients.
	 */
	public static final AttachmentType<Long> BOMU_POSE = AttachmentRegistry.<Long>create(
			MinePiece.id("bomu_pose"),
			builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all())
	);

	/**
	 * Supa Supa no Mi : pose animée du joueur et bras-lames pendant une technique ((temps de jeu du début << 12) | (durée << 4)
	 * | pose, voir ability/supa/SupaPose, client/supa/SupaAnim). Non sauvegardé, synchronisé à tous les clients.
	 */
	public static final AttachmentType<Long> SUPA_POSE = AttachmentRegistry.<Long>create(
			MinePiece.id("supa_pose"),
			builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all())
	);

	/**
	 * Goro Goro no Mi : vrai quand le Défibrillateur a servi. Sauvegardé (une déconnexion ne le recharge pas) mais PAS
	 * conservé à la mort : il redevient disponible après une vraie mort et la réapparition.
	 */
	// ------------------------------------------------------------------ Haki (voir minepiece.noah.haki)

	/** Maîtrises (4 bits chacune) : Armement | Observation << 4 | Rois << 8. Sauvegardé, gardé à la mort, envoyé au joueur seul. */
	public static final AttachmentType<Integer> HAKI_MASTERY = AttachmentRegistry.<Integer>create(
			MinePiece.id("haki_mastery"),
			builder -> builder.persistent(Codec.INT).copyOnDeath().syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly())
	);

	/** Expérience de Haki (20 bits chacune : Armement | Observation << 20 | Rois << 40). Serveur seulement. */
	public static final AttachmentType<Long> HAKI_XP = AttachmentRegistry.<Long>create(
			MinePiece.id("haki_xp"), builder -> builder.persistent(Codec.LONG).copyOnDeath()
	);

	/**
	 * Ishi Ishi no Mi : animation en cours (Éruption, Poing colossal, versions Titan), visible par tous :
	 * temps de jeu du début * 256 + matière * 32 + type (voir IshiAnim).
	 */
	public static final AttachmentType<Long> ISHI_ACTION = AttachmentRegistry.<Long>create(
			MinePiece.id("ishi_action"), builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all())
	);

	/** Ishi Ishi no Mi : Titan de pierre (début de la phase * 64 + matière * 4 + phase), visible par tous. */
	public static final AttachmentType<Long> ISHI_TITAN = AttachmentRegistry.<Long>create(
			MinePiece.id("ishi_titan"), builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all())
	);

	/** Ishi Ishi no Mi : taille du titan (échelle * 10 * 2048 + hauteur visuelle * 10), réglée côté serveur. */
	public static final AttachmentType<Integer> ISHI_TITAN_SIZE = AttachmentRegistry.<Integer>create(
			MinePiece.id("ishi_titan_size"), builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all())
	);

	/** Ishi Ishi no Mi : structure restante du titan (0..1), pour la jauge du joueur concerné. */
	public static final AttachmentType<Float> ISHI_INTEGRITY = AttachmentRegistry.<Float>create(
			MinePiece.id("ishi_integrity"), builder -> builder.syncWith(ByteBufCodecs.FLOAT, AttachmentSyncPredicate.targetOnly())
	);

	/** Joueur : a déjà vaincu le Capitaine Kuro (condition « boss vaincu » pour la suite de l'aventure). */
	public static final AttachmentType<Boolean> KURO_DEFEATED = AttachmentRegistry.<Boolean>create(
			MinePiece.id("kuro_defeated"), builder -> builder.persistent(Codec.BOOL).copyOnDeath()
	);

	/** Monde : date (temps de jeu) de la dernière défaite de Kuro, par arène. */
	public static final AttachmentType<java.util.Map<String, Long>> KURO_ARENAS = AttachmentRegistry.<java.util.Map<String, Long>>create(
			MinePiece.id("kuro_arenas"), builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG))
	);

	/**
	 * Bara Bara no Mi : technique en cours (corps morcelé), visible par tous. Non sauvegardée : une déconnexion, la mort
	 * ou un changement de dimension rendent toujours au joueur son corps normal.
	 */
	public static final AttachmentType<minepiece.noah.ability.bara.BaraState> BARA = AttachmentRegistry.<minepiece.noah.ability.bara.BaraState>create(
			MinePiece.id("bara"), builder -> builder.syncWith(minepiece.noah.ability.bara.BaraState.STREAM_CODEC, AttachmentSyncPredicate.all())
	);

	/** Gura Gura no Mi : technique en cours (animations, sphères, vagues), visible par tous. Non sauvegardée. */
	public static final AttachmentType<minepiece.noah.ability.gura.GuraState> GURA = AttachmentRegistry.<minepiece.noah.ability.gura.GuraState>create(
			MinePiece.id("gura"), builder -> builder.syncWith(minepiece.noah.ability.gura.GuraState.STREAM_CODEC, AttachmentSyncPredicate.all())
	);

	/** Monde : le village de départ a été traité (construit, ou monde déjà existant ignoré). */
	public static final AttachmentType<Boolean> VILLAGE_DONE = AttachmentRegistry.<Boolean>create(
			MinePiece.id("village_done"), builder -> builder.persistent(Codec.BOOL)
	);

	/** Monde : point d'apparition sur la place du village de départ (absent si aucun village). */
	public static final AttachmentType<net.minecraft.core.BlockPos> VILLAGE_SPAWN = AttachmentRegistry.<net.minecraft.core.BlockPos>create(
			MinePiece.id("village_spawn"), builder -> builder.persistent(net.minecraft.core.BlockPos.CODEC)
	);

	/** Joueur : déjà placé une première fois sur la place du village. */
	public static final AttachmentType<Boolean> VILLAGE_ARRIVED = AttachmentRegistry.<Boolean>create(
			MinePiece.id("village_arrived"), builder -> builder.persistent(Codec.BOOL).copyOnDeath()
	);

	/** Le tirage (rare) de l'éveil du Haki des Rois a déjà été fait pour ce joueur. */
	public static final AttachmentType<Boolean> HAKI_KING_ROLLED = AttachmentRegistry.<Boolean>create(
			MinePiece.id("haki_king_rolled"), builder -> builder.persistent(Codec.BOOL).copyOnDeath()
	);

	/**
	 * Hakis actifs (bits : 1 Armement, 2 Observation, 4 Vision du futur, 8 imprégnation des Rois) + maîtrise de
	 * l'Armement (bits 4-5, pour l'étendue du recouvrement). Visible par tous (rendu). Remis à zéro à la reconnexion.
	 */
	public static final AttachmentType<Integer> HAKI_FLAGS = AttachmentRegistry.<Integer>create(
			MinePiece.id("haki_flags"), builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all())
	);

	/** Temps de jeu de la dernière activation / désactivation de l'Armement (animation de recouvrement). */
	public static final AttachmentType<Long> HAKI_ARM_TIME = AttachmentRegistry.<Long>create(
			MinePiece.id("haki_arm_time"), builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all())
	);

	/** Énergie de Haki (jauge), envoyée au joueur seul. */
	public static final AttachmentType<Float> HAKI_ENERGY = AttachmentRegistry.<Float>create(
			MinePiece.id("haki_energy"), builder -> builder.syncWith(ByteBufCodecs.FLOAT, AttachmentSyncPredicate.targetOnly())
	);

	/** Pose animée de Haki : temps de jeu * 32 + pose (voir HakiPose). Visible par tous. */
	public static final AttachmentType<Long> HAKI_POSE = AttachmentRegistry.<Long>create(
			MinePiece.id("haki_pose"), builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all())
	);

	/** Entité assommée par le Haki des Rois : temps de jeu * 16 + variante de chute (+ 8 = se relève). Visible par tous. */
	public static final AttachmentType<Long> HAKI_KO = AttachmentRegistry.<Long>create(
			MinePiece.id("haki_ko"), builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all())
	);

	/** Repère sauvegardé : l'IA de ce monstre a été coupée par un KO (rétablie au chargement si le serveur s'est arrêté). */
	public static final AttachmentType<Boolean> HAKI_KO_NOAI = AttachmentRegistry.<Boolean>create(
			MinePiece.id("haki_ko_noai"), builder -> builder.persistent(Codec.BOOL)
	);

	public static final AttachmentType<Boolean> GORO_REVIVE_USED = AttachmentRegistry.<Boolean>create(
			MinePiece.id("goro_revive_used"),
			builder -> builder.persistent(Codec.BOOL)
	);

	/**
	 * Ushi Ushi no Mi : forme (humain / hybride / girafe), transition et attaque en cours. Non sauvegardé (une
	 * déconnexion ramène à la forme humaine), synchronisé à TOUS les clients pour voir la transformation des autres joueurs.
	 */
	public static final AttachmentType<minepiece.noah.ability.giraffe.GiraffeState> GIRAFFE = AttachmentRegistry.<minepiece.noah.ability.giraffe.GiraffeState>create(
			MinePiece.id("giraffe"),
			builder -> builder.syncWith(minepiece.noah.ability.giraffe.GiraffeState.STREAM_CODEC, AttachmentSyncPredicate.all())
	);

	/**
	 * Tori Tori no Mi, modèle Phénix : forme, transition, technique, mode de vol et régénération. Non sauvegardé (une
	 * déconnexion ramène à la forme humaine), synchronisé à TOUS les clients (transformations, vol et flammes des autres).
	 */
	public static final AttachmentType<minepiece.noah.ability.phoenix.PhoenixState> PHOENIX = AttachmentRegistry.<minepiece.noah.ability.phoenix.PhoenixState>create(
			MinePiece.id("phoenix"),
			builder -> builder.syncWith(minepiece.noah.ability.phoenix.PhoenixState.STREAM_CODEC, AttachmentSyncPredicate.all())
	);

	/** Endurance de vol du phénix (pour mille, +2000 si épuisé), pour la HUD du joueur seulement. */
	public static final AttachmentType<Integer> PHOENIX_STAMINA = AttachmentRegistry.<Integer>create(
			MinePiece.id("phoenix_stamina"), builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly())
	);

	private ModAttachments() {}

	/** Prime du joueur, 0 si elle n'a jamais été définie. */
	public static long bounty(AttachmentTarget target) {
		Long value = target.getAttached(BOUNTY);
		return value == null ? 0L : value;
	}

	/** Argent du joueur en berries, 0 s'il n'en a jamais eu. */
	public static long berries(AttachmentTarget target) {
		Long value = target.getAttached(BERRIES);
		return value == null ? 0L : value;
	}

	/** Niveau du joueur, niveau 1 sans XP s'il n'a jamais rien gagné. */
	public static PlayerLevel level(AttachmentTarget target) {
		PlayerLevel value = target.getAttached(LEVEL);
		return value == null ? PlayerLevel.START : value;
	}

	/** Stats du joueur, vides si jamais définies. */
	public static PlayerStats stats(AttachmentTarget target) {
		PlayerStats value = target.getAttached(STATS);
		return value == null ? PlayerStats.EMPTY : value;
	}

	/** Appelé au démarrage pour forcer le chargement de la classe. */
	/**
	 * Mera Mera no Mi : pose animée du joueur (temps de jeu du début * 8 + action, voir ability/mera/MeraPose). Non sauvegardée,
	 * synchronisée à tous les clients (Higan, Hibashira, Hiken, charge et lancer de l Entei).
	 */
	public static final AttachmentType<Long> MERA_POSE = AttachmentRegistry.<Long>create(
			MinePiece.id("mera_pose"),
			builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all())
	);

	/**
	 * Gear 5 (Gomu Gomu no Mi éveillé) : progression sauvegardée et gardée à la mort (éveil, résurrection unique consommée,
	 * fins de recharge et d'épuisement). Envoyée au joueur seul (HUD, onglet Fruit de l'interface K).
	 */
	public static final AttachmentType<minepiece.noah.ability.gomu.gear5.Gear5Save> GEAR5_SAVE = AttachmentRegistry.<minepiece.noah.ability.gomu.gear5.Gear5Save>create(
			MinePiece.id("gear5_save"),
			builder -> builder.persistent(minepiece.noah.ability.gomu.gear5.Gear5Save.CODEC).copyOnDeath()
					.syncWith(minepiece.noah.ability.gomu.gear5.Gear5Save.STREAM_CODEC, AttachmentSyncPredicate.targetOnly())
	);

	/**
	 * Gear 5 : phase en cours (éveil, transition, transformation, sortie, épuisement) et technique, avec leurs ticks de départ.
	 * Non sauvegardé, perdu à la mort ; envoyé à tous les clients qui voient le joueur (un témoin qui arrive en cours
	 * d'animation voit la bonne phase).
	 */
	public static final AttachmentType<minepiece.noah.ability.gomu.gear5.Gear5State> GEAR5_STATE = AttachmentRegistry.<minepiece.noah.ability.gomu.gear5.Gear5State>create(
			MinePiece.id("gear5_state"),
			builder -> builder.syncWith(minepiece.noah.ability.gomu.gear5.Gear5State.STREAM_CODEC, AttachmentSyncPredicate.all())
	);

	public static void init() {}
}
