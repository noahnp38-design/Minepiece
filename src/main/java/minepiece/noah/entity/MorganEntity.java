package minepiece.noah.entity;

import java.util.EnumSet;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Boss : le Capitaine Morgan « Main-Hache » (taille d'un joueur, cape et hache en plus). Mêmes ennemis que les Marines (Pirates, Révolutionnaires,
 * monstres, et quiconque le frappe), barre de boss, ne disparaît jamais tout seul.
 *
 * Attaques (synchronisées avec l'animation du client par DATA_ACTION) :
 *  - Coup de hache : bras levé puis abattu devant lui (arc de 4 blocs), {@link #SWING_HIT} ticks après le début.
 *  - Frappe sismique : hache levée très haut puis abattue au sol : onde de choc de
 *    {@link #SLAM_RADIUS} blocs qui projette tout le monde, {@link #SLAM_HIT} ticks après le début.
 *  - Sous 50 % de vie : rugissement, il devient plus rapide et frappe plus souvent.
 */
public class MorganEntity extends MarineEntity {
	/** Action en cours : type (0 aucune, 1 coup de hache, 2 frappe sismique) + 4 * numéro (pour relancer la même). */
	private static final EntityDataAccessor<Integer> DATA_ACTION = SynchedEntityData.defineId(MorganEntity.class, EntityDataSerializers.INT);

	public static final int ACTION_SWING = 1;
	public static final int ACTION_SLAM = 2;
	public static final int SWING_HIT = 10;
	public static final int SWING_LENGTH = 18;
	public static final int SLAM_HIT = 20;
	public static final int SLAM_LENGTH = 34;
	private static final double SWING_RANGE = 4.2;
	private static final double SLAM_RADIUS = 5.5;

	private final ServerBossEvent bossBar = new ServerBossEvent(java.util.UUID.randomUUID(),
			Component.literal("Capitaine Morgan, la Main-Hache"), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.NOTCHED_10);
	private boolean enraged;

	// Côté client : dernière action reçue et tick de son début.
	private int clientActionType;
	private int clientActionTick = -1000;

	public MorganEntity(EntityType<? extends PathfinderMob> type, Level level) {
		super(type, level);
		// Pas de sabre : sa hache fait partie de son bras (modèle).
		this.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, net.minecraft.world.item.ItemStack.EMPTY);
		this.setPersistenceRequired();
		this.xpReward = 50;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Mob.createMobAttributes()
				.add(Attributes.MAX_HEALTH, 300.0)
				.add(Attributes.MOVEMENT_SPEED, 0.27)
				.add(Attributes.ATTACK_DAMAGE, 14.0)
				.add(Attributes.ARMOR, 10.0)
				.add(Attributes.ARMOR_TOUGHNESS, 4.0)
				.add(Attributes.KNOCKBACK_RESISTANCE, 0.85)
				.add(Attributes.FOLLOW_RANGE, 32.0)
				.add(Attributes.STEP_HEIGHT, 1.1);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(DATA_ACTION, 0);
	}

	@Override
	protected void addAttackGoal() {
		this.goalSelector.addGoal(1, new BossAttackGoal(this));
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	// ------------------------------------------------------------------ barre de boss

	@Override
	public void startSeenByPlayer(ServerPlayer player) {
		super.startSeenByPlayer(player);
		// barre de vie illustrée côté client (BossBars) : la barre vanilla n'est plus envoyée
	}

	@Override
	public void stopSeenByPlayer(ServerPlayer player) {
		super.stopSeenByPlayer(player);
		this.bossBar.removePlayer(player);
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		this.bossBar.setProgress(this.getHealth() / this.getMaxHealth());
		if (!this.enraged && this.getHealth() < this.getMaxHealth() * 0.5F) {
			this.enraged = true;
			this.playSound(SoundEvents.RAVAGER_ROAR, 3.0F, 0.8F);
			var speed = this.getAttribute(Attributes.MOVEMENT_SPEED);
			if (speed != null) {
				speed.setBaseValue(0.32);
			}
			this.bossBar.setColor(BossEvent.BossBarColor.PURPLE);
		}
	}

	// ------------------------------------------------------------------ animation (client)

	private void startAction(int type) {
		int seq = (this.entityData.get(DATA_ACTION) >> 2) + 1;
		this.entityData.set(DATA_ACTION, (seq << 2) | type);
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
		super.onSyncedDataUpdated(key);
		if (DATA_ACTION.equals(key) && this.level().isClientSide()) {
			this.clientActionType = this.entityData.get(DATA_ACTION) & 3;
			this.clientActionTick = this.tickCount;
		}
	}

	/** Type de l'action affichée (0 = aucune, ou terminée). */
	public int actionType(float partialTick) {
		float t = actionTime(partialTick);
		int length = this.clientActionType == ACTION_SLAM ? SLAM_LENGTH : SWING_LENGTH;
		return t >= 0 && t < length ? this.clientActionType : 0;
	}

	/** Ticks écoulés depuis le début de l'action affichée. */
	public float actionTime(float partialTick) {
		return this.tickCount - this.clientActionTick + partialTick;
	}

	// ------------------------------------------------------------------ attaques (serveur)

	private boolean isEnemy(LivingEntity e) {
		if (e == this || !e.isAlive() || e instanceof MarineEntity) {
			return false;
		}
		if (e instanceof Player p) {
			if (p.isCreative() || p.isSpectator()) {
				return false;
			}
			return factionOf(p) != minepiece.noah.data.Faction.MARINE || e == this.getTarget();
		}
		return true;
	}

	private void swingHit(ServerLevel level) {
		Vec3 look = Vec3.directionFromRotation(0.0F, this.getYRot());
		Vec3 center = this.position().add(look.scale(2.0)).add(0.0, 1.0, 0.0);
		float damage = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE);
		List<LivingEntity> hit = level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(2.4, 1.8, 2.4), this::isEnemy);
		for (LivingEntity e : hit) {
			Vec3 to = e.position().subtract(this.position());
			if (to.horizontalDistance() > SWING_RANGE || to.normalize().dot(look) < 0.2) {
				continue; // derrière lui ou trop loin
			}
			if (e.hurtServer(level, this.damageSources().mobAttack(this), damage)) {
				e.push(look.x * 1.1, 0.35, look.z * 1.1);
				e.needsSync = true;
			}
		}
		level.sendParticles(ParticleTypes.SWEEP_ATTACK, center.x, center.y, center.z, 3, 0.8, 0.2, 0.8, 0.0);
		this.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.6F, 0.6F);
		this.playSound(SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, 0.8F, 0.7F);
	}

	private void slamHit(ServerLevel level) {
		Vec3 look = Vec3.directionFromRotation(0.0F, this.getYRot());
		Vec3 impact = this.position().add(look.scale(2.2));
		float damage = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE) * 0.8F;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(impact, impact).inflate(SLAM_RADIUS, 2.5, SLAM_RADIUS), this::isEnemy)) {
			double dist = e.position().distanceTo(impact);
			if (dist > SLAM_RADIUS || !e.onGround() && e.getY() > impact.y + 2.0) {
				continue; // trop loin, ou en l'air au-dessus de l'onde (on peut l'esquiver en sautant)
			}
			float falloff = (float) (1.0 - 0.5 * dist / SLAM_RADIUS);
			if (e.hurtServer(level, this.damageSources().mobAttack(this), damage * falloff)) {
				Vec3 push = e.position().subtract(impact).normalize();
				e.push(push.x * 1.1 * falloff, 0.55 * falloff, push.z * 1.1 * falloff);
				e.needsSync = true;
			}
		}
		// Onde de choc : anneaux de débris et de poussière
		BlockPos below = BlockPos.containing(impact.x, this.getY() - 0.5, impact.z);
		BlockState ground = level.getBlockState(below);
		if (ground.isAir()) {
			ground = net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState();
		}
		BlockParticleOption debris = new BlockParticleOption(ParticleTypes.BLOCK, ground);
		for (int ring = 1; ring <= 5; ring++) {
			double r = ring * SLAM_RADIUS / 5.0;
			int n = 10 + ring * 6;
			for (int i = 0; i < n; i++) {
				double a = i * Mth.TWO_PI / n;
				double x = impact.x + Math.cos(a) * r;
				double z = impact.z + Math.sin(a) * r;
				level.sendParticles(debris, x, this.getY() + 0.1, z, 3, 0.15, 0.1, 0.15, 0.15);
				if (i % 3 == 0) {
					level.sendParticles(ParticleTypes.CLOUD, x, this.getY() + 0.2, z, 1, 0.1, 0.05, 0.1, 0.02);
				}
			}
		}
		level.sendParticles(ParticleTypes.EXPLOSION, impact.x, this.getY() + 0.3, impact.z, 2, 0.4, 0.1, 0.4, 0.0);
		level.playSound(null, impact.x, impact.y, impact.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 1.4F, 0.6F);
		this.playSound(SoundEvents.ANVIL_LAND, 1.2F, 0.5F);
	}

	/** IA de combat : poursuit la cible, alterne coups de hache et frappes sismiques. */
	private static final class BossAttackGoal extends Goal {
		private final MorganEntity boss;
		private int action;      // action en cours (0 = aucune)
		private int actionTick;
		private int swingCooldown;
		private int slamCooldown = 80;
		private int repath;

		BossAttackGoal(MorganEntity boss) {
			this.boss = boss;
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			LivingEntity t = this.boss.getTarget();
			return t != null && t.isAlive();
		}

		@Override
		public boolean canContinueToUse() {
			return this.action != 0 || canUse();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void stop() {
			this.action = 0;
			this.boss.getNavigation().stop();
		}

		@Override
		public void tick() {
			if (!(this.boss.level() instanceof ServerLevel level)) {
				return;
			}
			float rate = this.boss.enraged ? 1.6F : 1.0F;
			if (this.swingCooldown > 0) this.swingCooldown--;
			if (this.slamCooldown > 0) this.slamCooldown--;
			LivingEntity target = this.boss.getTarget();

			// Action en cours : le boss reste planté et frappe au bon moment de l'animation.
			if (this.action != 0) {
				this.actionTick++;
				if (target != null && this.actionTick < (this.action == ACTION_SLAM ? SLAM_HIT : SWING_HIT) - 3) {
					this.boss.getLookControl().setLookAt(target, 20.0F, 20.0F);
				}
				if (this.action == ACTION_SWING && this.actionTick == SWING_HIT) {
					this.boss.swingHit(level);
				} else if (this.action == ACTION_SLAM && this.actionTick == SLAM_HIT) {
					this.boss.slamHit(level);
				}
				if (this.actionTick >= (this.action == ACTION_SLAM ? SLAM_LENGTH : SWING_LENGTH)) {
					this.action = 0;
				}
				return;
			}
			if (target == null) {
				return;
			}

			this.boss.getLookControl().setLookAt(target, 30.0F, 30.0F);
			double dist = this.boss.distanceTo(target);
			if (--this.repath <= 0) {
				this.repath = 8;
				this.boss.getNavigation().moveTo(target, 1.0);
			}

			if (this.slamCooldown <= 0 && dist < SLAM_RADIUS + 1.0 && this.boss.onGround()) {
				begin(ACTION_SLAM);
				this.slamCooldown = Math.round(160 / rate);
				this.boss.playSound(SoundEvents.RAVAGER_ROAR, 1.5F, 1.1F);
			} else if (this.swingCooldown <= 0 && dist < SWING_RANGE) {
				begin(ACTION_SWING);
				this.swingCooldown = Math.round(28 / rate);
			}
		}

		private void begin(int type) {
			this.action = type;
			this.actionTick = 0;
			this.boss.getNavigation().stop();
			this.boss.startAction(type);
		}
	}
}
