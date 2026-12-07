package minepiece.noah.stats;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import minepiece.noah.MinePiece;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerStats;
import minepiece.noah.economy.BerryBank;
import minepiece.noah.entity.MarineEntity;
import minepiece.noah.item.ModItems;
import minepiece.noah.level.LevelEvents;
import minepiece.noah.level.LevelSystem;
import minepiece.noah.network.StatAllocatePayload;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;

/**
 * Stats du joueur et récompenses des Marines.
 *
 *  - Chaque niveau gagné donne {@link #POINTS_PER_LEVEL} points, à placer dans l'onglet Stats du profil (touche O).
 *  - HP : +1 PV max par point.   Épée : +2 % de dégâts au sabre par point.   Pistolet : +2 % de dégâts aux tirs (arc,
 *    arbalète, trident) par point.   Fruit : +2 % de dégâts des attaques de fruit par point.   Mêlée : +0,2 de dégâts à
 *    mains nues (ou sans sabre) par point.   Chaque stat est plafonnée à {@link #MAX_PER_STAT}.
 *  - Tuer un Marine donne de l'XP, de la prime (1 ou 2 max) et des berries (5 à 9), d'autant plus que le Marine est fort.
 */
public final class StatSystem {
	public static final int POINTS_PER_LEVEL = 2;
	public static final int MAX_PER_STAT = 50;

	public static final double HP_PER_POINT = 1.0;
	public static final double SWORD_PER_POINT = 0.02;
	public static final double GUN_PER_POINT = 0.02;
	public static final double FRUIT_PER_POINT = 0.02;
	public static final double MELEE_PER_POINT = 0.2;

	/** XP d'un Marine de base (30 PV, 4 de dégâts). */
	private static final double MARINE_BASE_XP = 40.0;

	private static final Identifier HP_MODIFIER = MinePiece.id("stat_hp");

	/** Dernier tick où chaque joueur a donné un coup de mêlée (pour distinguer mêlée / attaque de fruit). */
	private static final Map<UUID, Long> MELEE_TICK = new ConcurrentHashMap<>();

	private StatSystem() {}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(StatAllocatePayload.TYPE, StatAllocatePayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(StatAllocatePayload.TYPE,
				(payload, context) -> allocate(context.player(), payload.stat(), payload.amount()));

		LevelEvents.LEVEL_UP.register((player, oldLevel, newLevel) -> {
			int gained = (newLevel - oldLevel) * POINTS_PER_LEVEL;
			PlayerStats stats = ModAttachments.stats(player);
			player.setAttached(ModAttachments.STATS, stats.withPoints(stats.points() + gained));
			player.sendSystemMessage(Component.literal("+" + gained + " points de stats (profil, onglet Stats)."));
		});

		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			ServerPlayer player = handler.getPlayer();
			if (!player.hasAttached(ModAttachments.STATS)) {
				// Joueur d'avant ce système : il reçoit les points de ses niveaux déjà gagnés.
				int level = ModAttachments.level(player).level();
				player.setAttached(ModAttachments.STATS, PlayerStats.EMPTY.withPoints((level - 1) * POINTS_PER_LEVEL));
			}
			applyHealth(player);
		});
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> applyHealth(newPlayer));

		AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (!world.isClientSide()) {
				MELEE_TICK.put(player.getUUID(), world.getGameTime());
			}
			return InteractionResult.PASS;
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> MELEE_TICK.remove(handler.getPlayer().getUUID()));

		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof minepiece.noah.entity.MorganEntity && source.getEntity() instanceof ServerPlayer killer) {
				rewardBoss(killer, BOSS_XP, BOSS_BOUNTY, BOSS_BERRIES, "Capitaine Morgan");
			} else if (entity instanceof MarineEntity marine && source.getEntity() instanceof ServerPlayer killer) {
				rewardMarine(killer, marine);
			}
		});
	}

	// ------------------------------------------------------------------ points

	private static void allocate(ServerPlayer player, int stat, int amount) {
		if (stat < 0 || stat >= PlayerStats.COUNT) {
			return;
		}
		PlayerStats stats = ModAttachments.stats(player);
		int n = Math.min(Math.max(1, amount), Math.min(stats.points(), MAX_PER_STAT - stats.get(stat)));
		if (n <= 0) {
			return;
		}
		player.setAttached(ModAttachments.STATS, stats.spend(stat, n));
		if (stat == PlayerStats.HP) {
			applyHealth(player);
			player.heal((float) (n * HP_PER_POINT));
		}
	}

	/** Met à jour le bonus de PV max selon les points en HP. */
	public static void applyHealth(ServerPlayer player) {
		AttributeInstance health = player.getAttribute(Attributes.MAX_HEALTH);
		if (health == null) {
			return;
		}
		double bonus = ModAttachments.stats(player).hp() * HP_PER_POINT;
		health.removeModifier(HP_MODIFIER);
		if (bonus > 0) {
			health.addOrReplacePermanentModifier(new AttributeModifier(HP_MODIFIER, bonus, AttributeModifier.Operation.ADD_VALUE));
		}
		if (player.getHealth() > player.getMaxHealth()) {
			player.setHealth(player.getMaxHealth());
		}
	}

	// ------------------------------------------------------------------ dégâts

	/** Sabres vanilla (tag) et sabres du mod. */
	public static boolean isSword(ItemStack stack) {
		return stack.is(ItemTags.SWORDS) || stack.is(ModItems.MARINE_SABER) || stack.is(ModItems.WADO_ICHIMONJI)
				|| stack.is(ModItems.SHISUI) || stack.is(ModItems.SANDAI_KITETSU) || stack.is(ModItems.YORU)
				|| stack.is(ModItems.YUBASHIRI) || stack.is(ModItems.ENMA) || stack.is(ModItems.AME_NO_HABAKIRI)
				|| stack.is(ModItems.YAKUZA_KASEN) || stack.is(ModItems.SHIGURE) || stack.is(ModItems.KIRIBACHI)
				|| stack.is(ModItems.KIKOKU) || stack.is(ModItems.FUNKFREED) || stack.is(ModItems.GRYPHON) || stack.is(ModItems.MOGURA) || stack.is(ModItems.CLOUD_SWORD) || stack.is(ModItems.SABRE_FORGE);
	}

	/** Appelé par LivingEntityMixin pour chaque coup reçu : applique les stats de l'attaquant. */
	public static float modifyDamage(LivingEntity target, ServerLevel level, DamageSource source, float amount) {
		if (amount <= 0.0F || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
				|| !(source.getEntity() instanceof ServerPlayer attacker) || attacker == target) {
			return amount;
		}
		PlayerStats stats = ModAttachments.stats(attacker);

		// Tir (arc, arbalète, trident)
		if (source.getDirectEntity() instanceof AbstractArrow) {
			return (float) (amount * (1.0 + stats.gun() * GUN_PER_POINT));
		}

		boolean sword = isSword(attacker.getWeaponItem());   // sabre équipé dégainé compris (minepiece.noah.sword)
		Long meleeTick = MELEE_TICK.get(attacker.getUUID());
		boolean melee = source.getDirectEntity() == attacker && meleeTick != null && meleeTick == level.getGameTime();
		boolean hasFruit = attacker.hasAttached(ModAttachments.FRUIT);

		if (melee || (source.getDirectEntity() == attacker && !hasFruit)) {
			return sword
					? (float) (amount * (1.0 + stats.sword() * SWORD_PER_POINT))
					: (float) (amount + stats.melee() * MELEE_PER_POINT);
		}
		if (hasFruit) {
			return (float) (amount * (1.0 + stats.fruit() * FRUIT_PER_POINT));
		}
		return amount;
	}

	// ------------------------------------------------------------------ récompenses

	/** Récompenses du boss Capitaine Morgan (à régler ici). */
	private static final long BOSS_XP = 600L;
	private static final long BOSS_BOUNTY = 50L;
	private static final long BOSS_BERRIES = 250L;

	public static void rewardBoss(ServerPlayer killer, long xp, long bounty, long money, String name) {
		killer.setAttached(ModAttachments.BOUNTY, ModAttachments.bounty(killer) + bounty);
		BerryBank.add(killer, money);
		LevelSystem.addXp(killer, xp);
		killer.sendSystemMessage(Component.literal("§6" + name + " vaincu ! §f+" + xp + " XP   +" + bounty + " prime   +" + money + " berries"));
	}

	private static void rewardMarine(ServerPlayer killer, MarineEntity marine) {
		// Force : 1.0 pour un Marine de base (30 PV, 4 de dégâts), plus pour un Marine renforcé.
		double hp = marine.getMaxHealth() / 30.0;
		AttributeInstance atk = marine.getAttribute(Attributes.ATTACK_DAMAGE);
		double damage = atk == null ? 1.0 : atk.getValue() / 4.0;
		double strength = Math.max(0.5, (hp + damage) / 2.0);
		boolean strong = strength >= 1.5;

		long xp = Math.max(1L, Math.round(MARINE_BASE_XP * strength));
		long bounty = strong ? 2L : 1L;                                            // jamais plus de 2
		long money = Math.min(9L, 5L + killer.getRandom().nextInt(3) + (strong ? 2L : 0L)); // 5 à 9

		killer.setAttached(ModAttachments.BOUNTY, ModAttachments.bounty(killer) + bounty);
		BerryBank.add(killer, money);
		LevelSystem.addXp(killer, xp);
		killer.sendSystemMessage(Component.literal("Marine vaincu : +" + xp + " XP   +" + bounty + " prime   +" + money + " berries"), true);
	}
}
