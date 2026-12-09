package minepiece.noah.entity;

import minepiece.noah.data.Faction;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;

/**
 * Marine de base. IA 100 % native (GoalSelector / TargetGoal), factions lues dans le profil du joueur (PlayerProfile).
 *
 * Priorité des cibles (numéro de goal de ciblage : plus petit = plus prioritaire, et un goal plus prioritaire reprend la main) :
 *  1. joueurs Pirates                                       4. joueur neutre qui l'a frappé (poursuite 30 s)
 *  2. joueurs Révolutionnaires                              -  joueurs Marines : jamais ciblés (ni par riposte)
 *  3. créatures hostiles (tout ce qui est "Enemy")
 * Les recherches de cible se font toutes les ~10 ticks (comportement vanille de NearestAttackableTargetGoal), jamais à chaque tick,
 * et une cible conservée ne change pas tant qu'elle est valide.
 */
public class MarineEntity extends PathfinderMob {
	/** Durée de poursuite d'un joueur neutre qui l'a attaqué (ticks) : 30 s, renouvelée à chaque coup reçu. */
	private static final int ANGER_TICKS = 600;
	private static final double ANGER_MAX_DISTANCE = 40.0;

	private LivingEntity angryAt;
	private long angryUntil;

	public MarineEntity(EntityType<? extends PathfinderMob> type, Level level) {
		super(type, level);
		// Équipement de base. (Un Marine chargé depuis la sauvegarde retrouve ses vrais objets : la sauvegarde écrase ceci.)
		this.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(minepiece.noah.item.ModItems.MARINE_SABER));
		this.setDropChance(EquipmentSlot.MAINHAND, 0.04F);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Mob.createMobAttributes()
				.add(Attributes.MAX_HEALTH, 30.0)
				.add(Attributes.MOVEMENT_SPEED, 0.27)
				.add(Attributes.ATTACK_DAMAGE, 4.0)
				.add(Attributes.ARMOR, 2.0)
				.add(Attributes.FOLLOW_RANGE, 24.0);          // champ de détection
	}

	// ------------------------------------------------------------------ factions

	/** Faction d'un joueur (null = pas de profil / pas un joueur). Utilise le système de factions déjà présent dans le mod. */
	public static Faction factionOf(LivingEntity entity) {
		if (entity instanceof Player player) {
			PlayerProfile profile = player.getAttached(ModAttachments.PROFILE);
			return profile == null ? null : profile.faction();
		}
		return null;
	}

	private static boolean isFaction(LivingEntity entity, Faction faction) {
		return factionOf(entity) == faction;
	}

	/**
	 * Oublie sa cible et sa colère (joueur devenu Marine, /faction). Les buts de ciblage en cours sont arrêtés : sinon
	 * TargetGoal remettrait aussitôt la cible qu'il retient, sans relire la faction.
	 */
	public void forgetTarget() {
		this.targetSelector.getAvailableGoals().stream()
				.filter(net.minecraft.world.entity.ai.goal.WrappedGoal::isRunning)
				.forEach(net.minecraft.world.entity.ai.goal.WrappedGoal::stop);
		this.setTarget(null);
		this.angryAt = null;
	}

	// ------------------------------------------------------------------ IA

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		addAttackGoal();
		this.goalSelector.addGoal(2, new WaterAvoidingRandomStrollGoal(this, 0.9));
		this.goalSelector.addGoal(3, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(4, new RandomLookAroundGoal(this));

		// 1 et 2 : Pirates puis Révolutionnaires, dès qu'ils entrent dans le champ de détection (et sont visibles).
		this.targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
				(target, level) -> isFaction(target, Faction.PIRATE)));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
				(target, level) -> isFaction(target, Faction.REVOLUTIONARY)));
		// 3 : toutes les créatures hostiles (zombies, squelettes, creepers, araignées...).
		this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Mob.class, 10, true, false,
				(target, level) -> target instanceof Enemy));
		// 4 : riposte contre un joueur neutre qui l'a frappé.
		this.targetSelector.addGoal(4, new RetaliateGoal(this));
	}

	/** Attaque du Marine (au sabre). Les Marines spécialisés (ex. tireurs) remplacent ce goal. */
	protected void addAttackGoal() {
		this.goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.15, false));
	}

	/** Riposte : cible le joueur neutre qui a frappé le Marine, et le poursuit tant que la colère dure. */
	private static final class RetaliateGoal extends TargetGoal {
		private final MarineEntity marine;
		private LivingEntity victim;

		RetaliateGoal(MarineEntity marine) {
			super(marine, false);
			this.marine = marine;
		}

		@Override
		public boolean canUse() {
			this.victim = marine.angerTarget();
			return this.victim != null;
		}

		@Override
		public void start() {
			this.mob.setTarget(this.victim);
			super.start();
		}

		@Override
		public boolean canContinueToUse() {
			LivingEntity current = marine.angerTarget();
			return current != null && current == this.mob.getTarget();
		}
	}

	/** Le joueur neutre à poursuivre, ou null (colère terminée, cible morte / trop loin / devenue alliée). */
	private LivingEntity angerTarget() {
		LivingEntity target = this.angryAt;
		if (target == null) {
			return null;
		}
		boolean expired = this.level().getGameTime() >= this.angryUntil;
		boolean invalid = !target.isAlive() || target.isRemoved() || target.level() != this.level()
				|| this.distanceToSqr(target) > ANGER_MAX_DISTANCE * ANGER_MAX_DISTANCE
				|| isFaction(target, Faction.MARINE)
				|| (target instanceof Player p && (p.isCreative() || p.isSpectator()));
		if (expired || invalid) {
			this.angryAt = null;
			return null;
		}
		return target;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		boolean hurt = super.hurtServer(level, source, amount);
		// Seuls les joueurs non-Marine déclenchent la riposte (Pirates / Révolutionnaires sont déjà des cibles prioritaires).
		if (hurt && source.getEntity() instanceof Player attacker && !isFaction(attacker, Faction.MARINE)
				&& !attacker.isCreative() && !attacker.isSpectator()) {
			this.angryAt = attacker;
			this.angryUntil = level.getGameTime() + ANGER_TICKS;
		}
		return hurt;
	}

	// ------------------------------------------------------------------ apparition

	/** Taille d'une patrouille naturelle (le Marine qui apparaît compris). */
	public static final int PATROL_SIZE = 5;
	/** Une patrouille sur LIEUTENANT_CHANCE est menée par un lieutenant. */
	public static final int LIEUTENANT_CHANCE = 3;

	/**
	 * Patrouille mixte : quand un Marine au sabre apparaît naturellement, il fait apparaître ses compagnons autour de lui.
	 * Au total 5 Marines : 3 sabres + 2 tireurs, ou 2 sabres + 3 tireurs (une chance sur deux). Une patrouille sur trois
	 * est menée par un lieutenant (MarineOfficerEntity), qui prend la place d'un des sabres.
	 */
	@Override
	public net.minecraft.world.entity.SpawnGroupData finalizeSpawn(ServerLevelAccessor level, net.minecraft.world.DifficultyInstance difficulty,
			EntitySpawnReason reason, net.minecraft.world.entity.SpawnGroupData groupData) {
		net.minecraft.world.entity.SpawnGroupData data = super.finalizeSpawn(level, difficulty, reason, groupData);
		boolean natural = reason == EntitySpawnReason.NATURAL || reason == EntitySpawnReason.CHUNK_GENERATION;
		if (natural && this.getClass() == MarineEntity.class && !(groupData instanceof PatrolMember)) {
			spawnPatrol(level, difficulty, reason);
		}
		return data;
	}

	/** Marqueur : ce Marine fait partie d'une patrouille (il ne fait pas apparaître la sienne). */
	private static final class PatrolMember implements net.minecraft.world.entity.SpawnGroupData {}

	private void spawnPatrol(ServerLevelAccessor level, net.minecraft.world.DifficultyInstance difficulty, EntitySpawnReason reason) {
		RandomSource random = this.getRandom();
		int gunners = random.nextBoolean() ? 2 : 3;
		int swords = PATROL_SIZE - gunners - 1; // le Marine actuel compte comme un sabre
		boolean led = random.nextInt(LIEUTENANT_CHANCE) == 0;
		for (int i = 0; i < PATROL_SIZE - 1; i++) {
			EntityType<? extends MarineEntity> type = i < swords ? (led && i == 0 ? ModEntities.MARINE_LIEUTENANT : ModEntities.MARINE)
					: ModEntities.MARINE_GUNNER;
			BlockPos pos = companionSpot(level, random);
			if (pos == null) {
				continue;
			}
			MarineEntity mate = type.create(level.getLevel(), reason);
			if (mate == null) {
				continue;
			}
			mate.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
			mate.finalizeSpawn(level, difficulty, reason, new PatrolMember());
			level.addFreshEntityWithPassengers(mate);
		}
	}

	/**
	 * Une place sur la terre ferme à 3 blocs au plus du Marine (dans un chunk chargé), ou null.
	 * <p>
	 * Pendant la création du monde (le niveau est alors une {@link net.minecraft.server.level.WorldGenRegion}), la place
	 * reste dans le chunk en cours de création, comme pour les apparitions de Minecraft. Un compagnon posé dans un chunk
	 * voisin était rangé dans la liste d'entités de ce voisin, alors que le fil principal pouvait être en train de la
	 * parcourir pour le charger : ConcurrentModificationException dans addWorldGenChunkEntities (crash du 2026-12-05).
	 */
	private BlockPos companionSpot(ServerLevelAccessor level, RandomSource random) {
		int minX = this.getBlockX() - 3, maxX = this.getBlockX() + 3;
		int minZ = this.getBlockZ() - 3, maxZ = this.getBlockZ() + 3;
		if (level instanceof net.minecraft.server.level.WorldGenRegion region) {
			net.minecraft.world.level.ChunkPos center = region.getCenter();
			minX = Math.max(minX, center.getMinBlockX());
			maxX = Math.min(maxX, center.getMaxBlockX());
			minZ = Math.max(minZ, center.getMinBlockZ());
			maxZ = Math.min(maxZ, center.getMaxBlockZ());
			if (minX > maxX || minZ > maxZ) {
				return null; // le Marine lui-même n'est pas dans ce chunk : pas de compagnon
			}
		}
		for (int tries = 0; tries < 8; tries++) {
			int x = minX + random.nextInt(maxX - minX + 1);
			int z = minZ + random.nextInt(maxZ - minZ + 1);
			if (!level.hasChunk(x >> 4, z >> 4)) {
				continue;
			}
			int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			if (Math.abs(y - this.getBlockY()) > 4) {
				continue;
			}
			BlockPos pos = new BlockPos(x, y, z);
			if (level.getBlockState(pos.below()).getFluidState().isEmpty() && level.getBlockState(pos).isAir()) {
				return pos;
			}
		}
		return null;
	}

	/**
	 * Apparition naturelle : en plein jour (luminosité > 8), sur un sol où les mobs peuvent apparaître. Les spawners et
	 * les oeufs ne sont pas limités par la lumière.
	 */
	public static <T extends Mob> boolean checkSpawnRules(EntityType<T> type, ServerLevelAccessor level, EntitySpawnReason reason,
			BlockPos pos, RandomSource random) {
		if (reason == EntitySpawnReason.SPAWNER || reason == EntitySpawnReason.TRIAL_SPAWNER) {
			return Mob.checkMobSpawnRules(type, level, reason, pos, random);
		}
		return level.getRawBrightness(pos, 0) > 8 && Mob.checkMobSpawnRules(type, level, reason, pos, random);
	}

	// ------------------------------------------------------------------ sons

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.PLAYER_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.PLAYER_DEATH;
	}
}
