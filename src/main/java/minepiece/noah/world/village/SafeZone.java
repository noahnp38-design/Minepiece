package minepiece.noah.world.village;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.MinePiece;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.entity.NpcEntity;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorStandItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.EndCrystalItem;
import net.minecraft.world.item.FireChargeItem;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.item.HangingEntityItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.MinecartItem;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Zone sûre du village de départ : un cylindre de {@link #RADIUS} blocs (toute la hauteur du monde) autour du centre
 * du village (place + quai).
 * Dedans :
 * - casse et pose de blocs interdites aux joueurs qui ne sont ni opérateurs ni en Créatif (portes, coffres, lits,
 *   cloche, établis... restent utilisables) ; seaux, briquet, boules de feu, œufs, supports d'armure, cadres et
 *   wagonnets refusés ;
 * - aucun dégât subi par les joueurs, les villageois, les golems de fer et Makino (sauf /kill et le vide) ; pas de PvP
 *   (un joueur dans la zone ne peut pas non plus blesser un joueur qui est dehors) ;
 * - aucune apparition naturelle de monstre hostile ; les monstres non persistants qui entrent sont chassés (fumée) ;
 * - aucune explosion (TNT, creeper, fruits) : celles qui partent de la zone sont annulées, celles d'à côté épargnent
 *   ses blocs ;
 * - un bloc du village ne peut être détruit ou remplacé par rien d'autre (feu, fruits du démon, piétinement...), sauf
 *   les changements naturels inoffensifs (cultures, feuilles, herbe, neige, glace, chaudrons, gâteaux, sable) et la
 *   dissipation des nuages des Dials.
 * Les commandes (/fill, /setblock...) et les joueurs opérateurs / en Créatif ne sont pas bloqués.
 *
 * Branchements : mixin/SafeZone*Mixin (Level, ServerLevel, ServerExplosion, NaturalSpawner, BlockItem, Commands),
 * ZushiTerrain.allowed (fruits du démon), et les événements Fabric enregistrés ici.
 */
public final class SafeZone {
	/** Rayon de la zone protégée, en blocs, autour du centre du village. */
	public static final int RADIUS = 80;
	/** Période (ticks) de la surveillance : monstres chassés, messages d'entrée et de sortie. */
	private static final int CHECK_INTERVAL = 10;

	/** Monde : centre de la zone protégée (milieu du village et de son quai). */
	public static final AttachmentType<BlockPos> CENTER = AttachmentRegistry.<BlockPos>create(
			MinePiece.id("village_center"), builder -> builder.persistent(BlockPos.CODEC)
	);

	private static volatile ServerLevel zoneLevel;
	private static volatile int zoneX;
	private static volatile int zoneZ;

	/** Profondeur de contournement (commande, joueur autorisé, construction du village) sur ce fil. */
	private static final ThreadLocal<int[]> BYPASS = ThreadLocal.withInitial(() -> new int[1]);
	private static final Map<UUID, Boolean> INSIDE = new HashMap<>();
	private static final Map<UUID, Long> LAST_WARNING = new HashMap<>();

	private SafeZone() {}

	public static void init() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			zoneLevel = null;
			INSIDE.clear();
			LAST_WARNING.clear();
		});
		ServerTickEvents.END_LEVEL_TICK.register(SafeZone::tick);

		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> {
			if (!isProtected(level, pos)) {
				return true;
			}
			if (mayBuild(player)) {
				beginBypass();
				return true;
			}
			warn(player);
			return false;
		});
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> endBypassIfAllowed(level, player, pos));
		PlayerBlockBreakEvents.CANCELED.register((level, player, pos, state, blockEntity) -> endBypassIfAllowed(level, player, pos));

		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level.isClientSide() || mayBuild(player) || !isProtected(level, hit.getBlockPos())) {
				return InteractionResult.PASS;
			}
			if (forbiddenTool(player.getItemInHand(hand).getItem())) {
				warn(player);
				return InteractionResult.FAIL;
			}
			return InteractionResult.PASS;
		});
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (level.isClientSide() || mayBuild(player) || !isProtected(level, player.blockPosition())) {
				return InteractionResult.PASS;
			}
			if (player.getItemInHand(hand).getItem() instanceof BucketItem) {
				warn(player);
				return InteractionResult.FAIL;
			}
			return InteractionResult.PASS;
		});

		ServerLivingEntityEvents.ALLOW_DAMAGE.register(SafeZone::allowDamage);
	}

	// ------------------------------------------------------------------ zone

	/** Recharge la zone depuis le monde (après la construction du village, ou au démarrage d'un monde existant). */
	public static void reload(MinecraftServer server) {
		ServerLevel level = server.overworld();
		BlockPos c = level.getAttached(CENTER);
		if (c == null) {
			c = level.getAttached(ModAttachments.VILLAGE_SPAWN);   // village construit avant la zone sûre
		}
		if (c == null) {
			zoneLevel = null;
			return;
		}
		zoneX = c.getX();
		zoneZ = c.getZ();
		zoneLevel = level;
		MinePiece.LOGGER.info("Zone sûre du village : centre {} {}, rayon {}", zoneX, zoneZ, RADIUS);
	}

	/** Centre de la zone (null s'il n'y a pas de village dans ce monde). */
	public static BlockPos center() {
		ServerLevel level = zoneLevel;
		return level == null ? null : new BlockPos(zoneX, level.getSeaLevel(), zoneZ);
	}

	public static boolean isProtected(Level level, BlockPos pos) {
		return isProtected(level, pos.getX() + 0.5, pos.getZ() + 0.5);
	}

	public static boolean isProtected(Level level, double x, double z) {
		if (level == null || level != zoneLevel) {
			return false;
		}
		double dx = x - (zoneX + 0.5);
		double dz = z - (zoneZ + 0.5);
		return dx * dx + dz * dz <= (double) RADIUS * RADIUS;
	}

	/** Joueur autorisé à modifier le village : opérateur (niveau 2+) ou en Créatif. */
	public static boolean mayBuild(Player player) {
		return player != null && (player.isCreative() || player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER));
	}

	public static void beginBypass() {
		BYPASS.get()[0]++;
	}

	public static void endBypass() {
		int[] depth = BYPASS.get();
		depth[0] = Math.max(0, depth[0] - 1);
	}

	private static void endBypassIfAllowed(Level level, Player player, BlockPos pos) {
		if (isProtected(level, pos) && mayBuild(player)) {
			endBypass();
		}
	}

	/** Exécute une action sans la protection (construction du village). */
	static void bypass(Runnable action) {
		beginBypass();
		try {
			action.run();
		} finally {
			endBypass();
		}
	}

	// ------------------------------------------------------------------ blocs

	/**
	 * Ce changement de bloc doit-il être refusé ? Appelé avant chaque setBlock / destroyBlock du monde, et par les
	 * explosions. Un bloc « du village » (ni air, ni plante, ni liquide...) ne peut être ni détruit ni remplacé par un
	 * AUTRE bloc ; changer d'état (porte ouverte, culture qui pousse, coffre...) reste permis.
	 */
	public static boolean blocks(Level level, BlockPos pos, BlockState next) {
		if (level != zoneLevel || level == null || !isProtected(level, pos)) {
			return false;
		}
		BlockState old = level.getBlockState(pos);
		if (old.is(next.getBlock()) || harmless(old, next)) {
			return false;
		}
		return BYPASS.get()[0] == 0;
	}

	/** Changements naturels laissés libres. */
	private static boolean harmless(BlockState old, BlockState next) {
		if (old.isAir() || old.canBeReplaced()) {
			return true;   // air, herbes, neige fine, eau, feu...
		}
		if (old.getBlock() instanceof minepiece.noah.dial.DialCloudBlock) {
			return true;   // nuages des Milky et Eisen Dials : temporaires, ils doivent pouvoir se dissiper
		}
		if (old.is(BlockTags.LEAVES) || old.is(BlockTags.CROPS) || old.is(BlockTags.SAPLINGS) || old.is(BlockTags.CAULDRONS)
				|| old.is(BlockTags.ICE) || old.is(BlockTags.FIRE) || old.is(BlockTags.CANDLE_CAKES) || old.is(Blocks.CAKE)
				|| old.is(Blocks.SNOW) || old.is(Blocks.POWDER_SNOW) || old.getBlock() instanceof FallingBlock) {
			return true;
		}
		// herbe qui pousse sur la terre ou qui meurt dessous
		return old.is(BlockTags.DIRT) && next.is(BlockTags.DIRT);
	}

	/** Explosion qui part de la zone : annulée entièrement. */
	public static boolean cancelsExplosion(Level level, double x, double z) {
		return isProtected(level, x, z);
	}

	/** Objets qui posent quelque chose ou mettent le feu (les blocs eux-mêmes passent par BlockItem.place). */
	private static boolean forbiddenTool(Item item) {
		return item instanceof FlintAndSteelItem || item instanceof FireChargeItem || item instanceof BucketItem
				|| item instanceof SpawnEggItem || item instanceof HangingEntityItem || item instanceof ArmorStandItem
				|| item instanceof EndCrystalItem || item instanceof MinecartItem;
	}

	/** Pose d'un bloc par un objet (BlockItem.place) : refusée aux joueurs non autorisés (et aux distributeurs). */
	public static boolean deniesPlacement(Level level, BlockPos pos, Player player) {
		if (level.isClientSide() || !isProtected(level, pos) || mayBuild(player)) {
			return false;
		}
		if (player != null) {
			warn(player);
		}
		return true;
	}

	static void warn(Player player) {
		if (!(player instanceof ServerPlayer sp)) {
			return;
		}
		long now = sp.level().getGameTime();
		Long last = LAST_WARNING.get(sp.getUUID());
		if (last != null && now - last < 20) {
			return;
		}
		LAST_WARNING.put(sp.getUUID(), now);
		sp.sendSystemMessage(Component.literal("§6Village de départ §7: §czone protégée§7, impossible de modifier les blocs ici."), true);
	}

	// ------------------------------------------------------------------ créatures

	/** Créatures protégées dans la zone. */
	private static boolean sheltered(LivingEntity e) {
		return e instanceof Player || e instanceof AbstractVillager || e instanceof IronGolem || e instanceof NpcEntity.Makino;
	}

	private static boolean allowDamage(LivingEntity victim, DamageSource source, float amount) {
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return true;
		}
		Level level = victim.level();
		if (sheltered(victim) && isProtected(level, victim.getX(), victim.getZ())) {
			return false;
		}
		// pas de PvP depuis la zone vers l'extérieur
		Entity attacker = source.getEntity();
		return !(victim instanceof Player && attacker instanceof Player && attacker != victim
				&& isProtected(attacker.level(), attacker.getX(), attacker.getZ()));
	}

	/** Apparition naturelle d'un monstre (NaturalSpawner) : refusée dans la zone. */
	public static boolean deniesSpawn(Level level, Mob mob) {
		return mob instanceof Enemy && isProtected(level, mob.getX(), mob.getZ());
	}

	private static void tick(ServerLevel level) {
		if (level != zoneLevel || level.getGameTime() % CHECK_INTERVAL != 0) {
			return;
		}
		// monstres entrés dans la zone (non persistants, sans nom) : chassés
		AABB box = new AABB(zoneX - RADIUS, level.getMinY(), zoneZ - RADIUS, zoneX + RADIUS + 1, level.getMaxY(), zoneZ + RADIUS + 1);
		for (Mob mob : level.getEntitiesOfClass(Mob.class, box, m -> m instanceof Enemy && !m.isPersistenceRequired()
				&& !m.hasCustomName() && isProtected(level, m.getX(), m.getZ()))) {
			level.sendParticles(ParticleTypes.POOF, mob.getX(), mob.getY() + mob.getBbHeight() * 0.5, mob.getZ(), 14, 0.3, 0.4, 0.3, 0.02);
			mob.discard();
		}
		// messages d'entrée / de sortie
		for (ServerPlayer p : level.players()) {
			boolean in = isProtected(level, p.getX(), p.getZ());
			Boolean was = INSIDE.put(p.getUUID(), in);
			if (was != null && was != in) {
				p.sendSystemMessage(Component.literal(in
						? "§aVillage de départ §7— §azone sûre §7: pas de combat, pas de monstres, rien ne peut être détruit."
						: "§7Vous quittez la zone sûre du village."), true);
			}
		}
	}
}
