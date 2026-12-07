package minepiece.noah.data;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.MinePiece;
import minepiece.noah.ability.RacePowers;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * Équilibrage des races : TOUS les nombres sont ici.
 *
 * | Bonus                     | Humain | Mink  | Lunarien    | Skypiéen | Homme-poisson |
 * |---------------------------|--------|-------|-------------|----------|---------------|
 * | Récupération d'endurance  | +10 %  |       |             |          |               |
 * | Expérience de maîtrise    | +5 %   |       |             |          |               |
 * | Vitesse terrestre         |        | +8 %  | +8 % (1)    |          |               |
 * | Résistance aux dégâts     |        |       | +8 % (2)    |          |               |
 * | Hauteur de saut           |        | +10 % |             |          |               |
 * | Résistance aux chutes     |        |       |             | +50 %    |               |
 * | Mobilité aérienne         |        |       |             | +15 %    |               |
 * | Vitesse de nage           |        |       |             |          | +25 %         |
 * | Respiration aquatique     |        |       |             |          | illimitée     |
 * (1) flamme éteinte, (2) flamme allumée : jamais les deux à la fois.
 *
 * Où chaque bonus agit :
 *  - attributs (vitesse, saut, chute) : mods() ci-dessous, posés / retirés par apply() et updateConditionalBonuses() ;
 *  - dégâts du Lunarien : LivingEntityMixin (LUNARIAN_DAMAGE_FACTOR) ;
 *  - mobilité aérienne du Skypiéen : RaceAirMixin (Player.getFlyingSpeed, SKYPIEAN_AIR_CONTROL) ;
 *  - nage de l'Homme-Poisson : RaceSwimMixin (LivingEntity.travelInWater, FISHMAN_SWIM) ; souffle : RacePowers ;
 *  - endurance de l'Humain : staminaRegen(), appelée par chaque jauge (énergie de Haki, vol du Phénix) ;
 *  - maîtrise de l'Humain : masteryXp(), appelée là où l'expérience de maîtrise est gagnée (HakiData.addXp).
 */
public final class RaceEffects {
	/** Lunarien, flamme allumée : dégâts reçus x0.92 (-8 %). Appliqué par LivingEntityMixin. */
	public static final float LUNARIAN_DAMAGE_FACTOR = 0.92F;
	/** Humain : la récupération de chaque jauge d'endurance est multipliée par 1.10 (+10 %). */
	public static final double HUMAN_STAMINA_REGEN = 1.10;
	/** Humain : +5 % d'expérience de maîtrise (Haki, styles de combat). */
	public static final double HUMAN_MASTERY_XP = 0.05;
	/** Skypiéen : accélération en plein air x1.15 (+15 % de contrôle). Appliqué par RaceAirMixin. */
	public static final float SKYPIEAN_AIR_CONTROL = 1.15F;
	/** Homme-Poisson : poussée de nage x1.25, donc vitesse de nage +25 %. Appliqué par RaceSwimMixin. */
	public static final float FISHMAN_SWIM = 1.25F;

	private static final double DEFAULT_SCALE = 1.0;
	private static final double DEFAULT_BLOCK_REACH = 4.5;
	private static final double DEFAULT_ENTITY_REACH = 3.0;

	/** Quand un bonus d'attribut est actif. */
	private enum When {
		/** toujours */
		ALWAYS,
		/** hors de l'eau seulement (vitesse terrestre) */
		LAND,
		/** hors de l'eau ET flamme du Lunarien éteinte */
		LAND_FLAME_OUT;

		boolean test(ServerPlayer player) {
			return switch (this) {
				case ALWAYS -> true;
				case LAND -> !player.isInWater();
				case LAND_FLAME_OUT -> !player.isInWater() && !lunarianFlameLit(player);
			};
		}
	}

	/**
	 * Un bonus de race = un modificateur d'attribut permanent.
	 * L'identifiant est fixe : le réappliquer REMPLACE l'ancien, donc rien ne se cumule jamais.
	 *
	 * @param amount ADD_VALUE : +amount ; ADD_MULTIPLIED_BASE : +amount*100 % de la valeur de base ;
	 *               ADD_MULTIPLIED_TOTAL : valeur finale x(1 + amount)
	 */
	private record Mod(String name, Holder<Attribute> attribute, double amount, Operation op, When when) {
		Identifier id() {
			return MinePiece.id("race_" + name);
		}
	}

	/**
	 * ===== Tous les bonus d'attributs de chaque race. Pour équilibrer, change les nombres. =====
	 */
	private static List<Mod> mods(Race race) {
		return switch (race) {
			case MINK -> List.of(
					// +8 % de vitesse de déplacement, sur terre.
					new Mod("mink_speed", Attributes.MOVEMENT_SPEED, 0.08, Operation.ADD_MULTIPLIED_BASE, When.LAND),
					// +10 % de hauteur de saut : la hauteur suit le carré de l'impulsion, +5,3 % d'impulsion = +10 % de hauteur
					// (1,25 bloc -> 1,38 bloc ; vérifié par RaceBalanceTest).
					new Mod("mink_jump", Attributes.JUMP_STRENGTH, 0.053, Operation.ADD_MULTIPLIED_BASE, When.ALWAYS));

			// Skypiéen : dégâts de chute divisés par deux.
			case SKYPIEAN -> List.of(
					new Mod("skypiean_fall", Attributes.FALL_DAMAGE_MULTIPLIER, -0.5, Operation.ADD_MULTIPLIED_TOTAL, When.ALWAYS));

			// Lunarien : +8 % de vitesse sur terre, seulement flamme éteinte.
			case LUNARIAN -> List.of(
					new Mod("lunarian_speed", Attributes.MOVEMENT_SPEED, 0.08, Operation.ADD_MULTIPLIED_BASE, When.LAND_FLAME_OUT));

			// Pas d'attribut : Humain (endurance / maîtrise = multiplicateurs ci-dessous), Homme-Poisson (nage = RaceSwimMixin,
			// souffle = RacePowers).
			case HUMAN, FISHMAN -> List.of();
		};
	}

	/**
	 * Anciens bonus qui n'existent plus : on les retire à chaque apply(), pour qu'un joueur qui les avait
	 * encore dans sa sauvegarde ne les garde pas. (Ex. : les 2 barres de vie du Lunarien, l'ancienne nage du poisson.)
	 */
	private static final List<Mod> REMOVED_BONUSES = List.of(
			new Mod("lunarian_health", Attributes.MAX_HEALTH, 0.0, Operation.ADD_VALUE, When.ALWAYS),
			new Mod("fishman_swim", Attributes.WATER_MOVEMENT_EFFICIENCY, 0.0, Operation.ADD_VALUE, When.ALWAYS));

	/** Reste d'expérience de maîtrise bonus pas encore versé (fractions de point), par joueur et par jauge. */
	private static final Map<UUID, Map<Integer, Double>> MASTERY_CARRY = new HashMap<>();

	private RaceEffects() {}

	public static void init() {
		// Par sécurité, on réapplique tout après un respawn.
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> apply(newPlayer));
	}

	// ------------------------------------------------------------------ lecture (serveur ET client)

	/** Race d'une entité (null : pas un joueur, ou pas encore de profil). */
	public static Race race(Entity entity) {
		PlayerProfile profile = entity.getAttached(ModAttachments.PROFILE);
		return profile == null ? null : profile.race();
	}

	/** Lunarien dont la flamme dorsale est allumée (état par défaut). */
	public static boolean lunarianFlameLit(Entity entity) {
		return race(entity) == Race.LUNARIAN && !Boolean.TRUE.equals(entity.getAttached(ModAttachments.LUNARIAN_FLAME_OUT));
	}

	/** Multiplicateur de récupération d'endurance (1.10 pour un Humain, 1 sinon). À appliquer à chaque recharge de jauge. */
	public static double staminaRegen(Entity entity) {
		return race(entity) == Race.HUMAN ? HUMAN_STAMINA_REGEN : 1.0;
	}

	/**
	 * Expérience de maîtrise réellement gagnée : +5 % pour un Humain. Les fractions sont gardées de côté et versées
	 * dès qu'elles font un point entier (sinon +5 % d'un gain de 1 point serait toujours arrondi à 0).
	 *
	 * @param channel une jauge de maîtrise différente par valeur (ex. type de Haki), pour ne pas mélanger les restes
	 */
	public static int masteryXp(ServerPlayer player, int channel, int amount) {
		if (amount <= 0 || race(player) != Race.HUMAN) {
			return amount;
		}
		Map<Integer, Double> carry = MASTERY_CARRY.computeIfAbsent(player.getUUID(), id -> new HashMap<>());
		double bonus = carry.getOrDefault(channel, 0.0) + amount * HUMAN_MASTERY_XP;
		int whole = (int) Math.floor(bonus);
		carry.put(channel, bonus - whole);
		return amount + whole;
	}

	/** Oublie les restes d'un joueur déconnecté. */
	public static void forget(UUID player) {
		MASTERY_CARRY.remove(player);
	}

	// ------------------------------------------------------------------ application des attributs (serveur)

	/**
	 * (Ré)applique les effets de la race du joueur. Sans profil : valeurs par défaut.
	 * Peut être appelée autant de fois qu'on veut : le résultat est toujours le même.
	 */
	public static void apply(ServerPlayer player) {
		Race race = race(player);
		float healthBefore = player.getMaxHealth();

		// 1) On enlève tout ce que l'ancienne race avait donné (modificateurs, ancien vol).
		RacePowers.reset(player);
		for (Race r : Race.values()) {
			for (Mod mod : mods(r)) {
				removeModifier(player, mod);
			}
		}
		for (Mod mod : REMOVED_BONUSES) {
			removeModifier(player, mod);
		}

		// 2) Taille et portée normales pour toutes les races (remet aussi à la normale les anciens Géants)
		double scale = DEFAULT_SCALE;
		set(player.getAttribute(Attributes.SCALE), scale);
		set(player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE), DEFAULT_BLOCK_REACH * scale);
		set(player.getAttribute(Attributes.ENTITY_INTERACTION_RANGE), DEFAULT_ENTITY_REACH * scale);

		// 3) Bonus de la nouvelle race (ceux qui dépendent de l'eau ou de la flamme : selon l'état actuel)
		if (race != null) {
			updateConditionalBonuses(player, race);
		}

		// 4) Vie : si le maximum monte, on soigne de la différence ; s'il baisse, on ramène la vie actuelle sous le maximum.
		float healthAfter = player.getMaxHealth();
		if (healthAfter > healthBefore) {
			player.heal(healthAfter - healthBefore);
		} else if (player.getHealth() > healthAfter) {
			player.setHealth(healthAfter);
		}
	}

	/**
	 * Appelée à chaque tick par RacePowers (et par apply) : ajoute ou retire chaque bonus de la race selon sa condition
	 * (dans l'eau ou non, flamme du Lunarien). Ne touche aux attributs que quand l'état change.
	 */
	public static void updateConditionalBonuses(ServerPlayer player, Race race) {
		for (Mod mod : mods(race)) {
			AttributeInstance instance = player.getAttribute(mod.attribute());
			if (instance == null) {
				continue;
			}
			boolean active = mod.when().test(player);
			AttributeModifier current = instance.getModifier(mod.id());
			if (active && (current == null || current.amount() != mod.amount() || current.operation() != mod.op())) {
				instance.addOrReplacePermanentModifier(new AttributeModifier(mod.id(), mod.amount(), mod.op()));
			} else if (!active && current != null) {
				instance.removeModifier(mod.id());
			}
		}
	}

	private static void removeModifier(ServerPlayer player, Mod mod) {
		AttributeInstance instance = player.getAttribute(mod.attribute());
		if (instance != null) {
			instance.removeModifier(mod.id());
		}
	}

	private static void set(AttributeInstance attribute, double value) {
		if (attribute != null) {
			attribute.setBaseValue(value);
		}
	}
}
