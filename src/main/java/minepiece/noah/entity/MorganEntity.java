package minepiece.noah.entity;

import java.util.EnumSet;
import java.util.List;

import minepiece.noah.network.WadoShakePayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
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
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Boss : le Capitaine Morgan « Main-Hache », deuxième boss d'East Blue (après Alvida, bien avant Kuro) : lent et
 * lourd, il frappe fort mais chaque attaque s'annonce longtemps à l'avance et il souffle entre deux. Mêmes ennemis que
 * les Marines (Pirates, Révolutionnaires, monstres, et quiconque le frappe), barre de boss, ne disparaît jamais tout seul.
 *
 * Trois attaques (synchronisées avec l'animation du client par DATA_ACTION), chacune avec son temps de recharge, et
 * {@link #REST} ticks de pause obligatoire après chaque attaque (il ne peut pas les enchaîner) :
 *  - Coup de hache : hache levée de l'épaule puis abattue devant lui (arc de 4 blocs), {@link #SWING_HIT} ticks après
 *    le début.
 *  - Frappe sismique : hache levée très haut puis abattue au sol : onde de choc de {@link #SLAM_RADIUS} blocs (on
 *    l'esquive en sautant), {@link #SLAM_HIT} ticks après le début ; il reste ensuite courbé un moment.
 *  - Ruée : contre une cible à distance, il se ramasse ({@link #CHARGE_RUN} ticks, bras-hache tendu sur le côté), puis
 *    fonce tout droit et fauche le premier ennemi touché. S'il percute un mur, il reste sonné {@link #DAZED_LENGTH}
 *    ticks et encaisse alors 50 % de dégâts en plus.
 *  - Sous 50 % de vie : il s'arrête pour rugir ({@link #ROAR_LENGTH} ticks, bras écartés, tête renversée), puis il est
 *    un peu plus rapide et ses temps de recharge sont 20 % plus courts (il souffle de la vapeur par le nez).
 *
 * Effets : en géométrie 3D, dessinés par chaque client à partir de l'action synchronisée (MorganFx, côté client) :
 * traînée de hache en volume, disque d'alerte, fissures, dalles et rochers, mur de poussière, flèches de la ruée,
 * images rémanentes ({@link #ghosts}), cône d'air, étoiles quand il est sonné. Le serveur n'envoie que les sons et les
 * secousses de caméra.
 */
public class MorganEntity extends MarineEntity {
	/** Action en cours : type (0 aucune, sinon ACTION_…) + 8 * numéro (pour relancer la même). */
	private static final EntityDataAccessor<Integer> DATA_ACTION = SynchedEntityData.defineId(MorganEntity.class, EntityDataSerializers.INT);

	public static final int ACTION_SWING = 1;
	public static final int ACTION_SLAM = 2;
	/** Ruée : préparation puis course (interrompue dès qu'il touche quelqu'un ou un mur). */
	public static final int ACTION_CHARGE = 3;
	/** Fin de ruée : il dérape, puis repose la hache sur l'épaule. */
	public static final int ACTION_CHARGE_END = 4;
	/** Sonné après avoir percuté un mur. */
	public static final int ACTION_DAZED = 5;
	/** Rugissement quand il s'enrage (aucun dégât) : il se ramasse puis se déploie à {@link #ROAR_BURST}. */
	public static final int ACTION_ROAR = 6;
	public static final int SWING_HIT = 10;
	public static final int SWING_LENGTH = 18;
	public static final int SLAM_HIT = 20;
	public static final int SLAM_LENGTH = 34;
	public static final int CHARGE_RUN = 14;
	public static final int CHARGE_LENGTH = CHARGE_RUN + 18;
	public static final int CHARGE_END_LENGTH = 16;
	public static final int DAZED_LENGTH = 50;
	public static final int ROAR_BURST = 8;
	public static final int ROAR_LENGTH = 30;
	private static final double SWING_RANGE = 4.2;
	private static final double SLAM_RADIUS = 4.5;
	/** Vitesse de la ruée (blocs par tick) et distances de la cible où il la tente. */
	public static final double CHARGE_SPEED = 0.6;
	private static final double CHARGE_MIN = 5.0, CHARGE_MAX = 14.0;
	/** Pause obligatoire après chaque attaque, temps de recharge (ticks ; x 0,8 quand il est enragé). */
	private static final int REST = 30, SWING_COOLDOWN = 50, SLAM_COOLDOWN = 240, CHARGE_COOLDOWN = 180;
	/** Dégâts (multiples de ATTACK_DAMAGE) : frappe au sol (au centre de l'onde) et ruée. */
	private static final float SLAM_DAMAGE = 0.85F, CHARGE_DAMAGE = 1.2F;
	/** Dégâts reçus quand il est sonné. */
	private static final float DAZED_DAMAGE_TAKEN = 1.5F;

	private final ServerBossEvent bossBar = new ServerBossEvent(java.util.UUID.randomUUID(),
			Component.literal("Capitaine Morgan, la Main-Hache"), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.NOTCHED_10);
	private boolean enraged;
	/** Il vient de passer sous 50 % de vie : il rugira dès qu'il aura fini son action en cours. */
	private boolean roarPending;
	/** Ticks restants pendant lesquels il est sonné (serveur). */
	private int dazedTicks;

	// Côté client : dernière action reçue et tick de son début ; durée qu'avait atteinte l'action précédente.
	private int clientActionType;
	private int clientActionTick = -1000;
	private int clientPrevTime;

	public MorganEntity(EntityType<? extends PathfinderMob> type, Level level) {
		super(type, level);
		// Pas de sabre : sa hache fait partie de son bras (modèle).
		this.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, net.minecraft.world.item.ItemStack.EMPTY);
		this.setPersistenceRequired();
		this.xpReward = 30;
	}

	/**
	 * Entre Alvida (160 PV, armure 6) et Kuro (180 PV, armure 4, mais rapide, esquives et seconde phase) : un peu plus
	 * de vie qu'Alvida, plus lent que tout le monde, des coups lourds mais rares.
	 */
	public static AttributeSupplier.Builder createAttributes() {
		return Mob.createMobAttributes()
				.add(Attributes.MAX_HEALTH, 190.0)
				.add(Attributes.MOVEMENT_SPEED, 0.25)
				.add(Attributes.ATTACK_DAMAGE, 8.0)
				.add(Attributes.ARMOR, 6.0)
				.add(Attributes.KNOCKBACK_RESISTANCE, 0.7)
				.add(Attributes.FOLLOW_RANGE, 32.0)
				.add(Attributes.STEP_HEIGHT, 1.1);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return super.hurtServer(level, source, this.dazedTicks > 0 ? amount * DAZED_DAMAGE_TAKEN : amount);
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
		if (this.dazedTicks > 0) {
			this.dazedTicks--;
		}
		if (!this.enraged && this.getHealth() < this.getMaxHealth() * 0.5F) {
			this.enraged = true;
			this.roarPending = true;
			var speed = this.getAttribute(Attributes.MOVEMENT_SPEED);
			if (speed != null) {
				speed.setBaseValue(0.29);
			}
			this.bossBar.setColor(BossEvent.BossBarColor.PURPLE);
		}
	}

	// ------------------------------------------------------------------ animation (client)

	private void startAction(int type) {
		int seq = (this.entityData.get(DATA_ACTION) >> 3) + 1;
		this.entityData.set(DATA_ACTION, (seq << 3) | type);
	}

	/** Durée de chaque action (ticks). */
	public static int actionLength(int type) {
		return switch (type) {
			case ACTION_SWING -> SWING_LENGTH;
			case ACTION_SLAM -> SLAM_LENGTH;
			case ACTION_CHARGE -> CHARGE_LENGTH;
			case ACTION_CHARGE_END -> CHARGE_END_LENGTH;
			case ACTION_DAZED -> DAZED_LENGTH;
			case ACTION_ROAR -> ROAR_LENGTH;
			default -> 0;
		};
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
		super.onSyncedDataUpdated(key);
		if (DATA_ACTION.equals(key) && this.level().isClientSide()) {
			this.clientPrevTime = this.tickCount - this.clientActionTick;
			this.clientActionType = this.entityData.get(DATA_ACTION) & 7;
			this.clientActionTick = this.tickCount;
		}
	}

	/** Type de l'action affichée (0 = aucune, ou terminée). */
	public int actionType(float partialTick) {
		float t = actionTime(partialTick);
		return t >= 0 && t < actionLength(this.clientActionType) ? this.clientActionType : 0;
	}

	/** Ticks écoulés depuis le début de l'action affichée. */
	public float actionTime(float partialTick) {
		return this.tickCount - this.clientActionTick + partialTick;
	}

	/** Dernière action lancée, même terminée (le rendu fond sa pose dans la pose normale pendant quelques ticks). */
	public int lastAction() {
		return this.clientActionType;
	}

	/** Durée (ticks) qu'avait atteinte l'action précédente quand la dernière a commencé (foulée de la ruée au moment du dérapage). */
	public int previousActionTime() {
		return this.clientPrevTime;
	}

	// ------------------------------------------------------------------ images rémanentes (client)

	/** Image rémanente de la ruée (client) : position, orientation et pose figées à l'instant born (tickCount). */
	public record Ghost(double x, double y, double z, float bodyRot, float headYaw, float headPitch, float walkPos, float walkSpeed,
			float actionTime, int born) {}

	/** Images rémanentes en cours (client seulement : remplies par les effets, dessinées par le rendu). */
	public final List<Ghost> ghosts = new java.util.ArrayList<>();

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

	/** Secousse de caméra pour les joueurs proches (plus faible avec la distance). */
	private void shake(ServerLevel level, Vec3 center, double radius, int ticks, int intensity) {
		for (ServerPlayer p : level.getPlayers(pl -> pl.position().distanceTo(center) < radius)) {
			double k = 1.0 - p.position().distanceTo(center) / radius * 0.6;
			ServerPlayNetworking.send(p, new WadoShakePayload(Math.max(3, (int) (ticks * k)), Math.max(1, (int) Math.round(intensity * k))));
		}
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
		this.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.6F, 0.6F);
		this.playSound(SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, 0.8F, 0.7F);
		shake(level, this.position(), 7.0, 6, 2);
	}

	private void slamHit(ServerLevel level) {
		Vec3 look = Vec3.directionFromRotation(0.0F, this.getYRot());
		Vec3 impact = this.position().add(look.scale(2.2));
		float damage = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE) * SLAM_DAMAGE;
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
		level.playSound(null, impact.x, impact.y, impact.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 1.4F, 0.6F);
		this.playSound(SoundEvents.ANVIL_LAND, 1.2F, 0.5F);
		this.playSound(SoundEvents.DRAGON_FIREBALL_EXPLODE, 0.8F, 0.6F);
		shake(level, impact, 14.0, 16, 5);
	}

	/** Ruée : fauche le premier ennemi au contact. Renvoie vrai s'il a touché quelqu'un. */
	private boolean chargeHit(ServerLevel level, Vec3 dir) {
		AABB box = this.getBoundingBox().expandTowards(dir.scale(0.8)).inflate(0.5, 0.2, 0.5);
		boolean any = false;
		float damage = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE) * CHARGE_DAMAGE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, this::isEnemy)) {
			if (e.hurtServer(level, this.damageSources().mobAttack(this), damage)) {
				e.push(dir.x * 1.5, 0.5, dir.z * 1.5);
				e.needsSync = true;
			}
			any = true;
		}
		if (any) {
			Vec3 at = this.position().add(dir.scale(1.2)).add(0.0, 1.1, 0.0);
			shake(level, at, 6.0, 10, 4);
			this.playSound(SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.6F, 0.6F);
			this.playSound(SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, 0.9F, 0.8F);
		}
		return any;
	}

	/** Il a percuté un mur : choc, puis sonné (et vulnérable) un moment. */
	private void hitWall(ServerLevel level) {
		this.dazedTicks = DAZED_LENGTH;
		this.setDeltaMovement(this.getDeltaMovement().multiply(-0.3, 1.0, -0.3));
		this.playSound(SoundEvents.ANVIL_LAND, 1.4F, 0.6F);
		this.playSound(SoundEvents.RAVAGER_STUNNED, 1.2F, 0.9F);
		shake(level, this.position(), 10.0, 10, 3);
	}

	/**
	 * IA de combat : poursuit la cible (lentement, hache sur l'épaule) et choisit une attaque quand elle est prête :
	 * frappe sismique si on est près, ruée si on est loin, coup de hache sinon. Après chaque attaque, il souffle
	 * {@link #REST} ticks sans attaquer.
	 */
	private static final class BossAttackGoal extends Goal {
		private final MorganEntity boss;
		private int action;      // action en cours (0 = aucune)
		private int actionTick;
		private int rest;
		private int swingCooldown;
		private int slamCooldown = 100;
		private int chargeCooldown = 60;
		private int repath;
		private Vec3 chargeDir;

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

		private int cooldown(int ticks) {
			return this.boss.enraged ? Math.round(ticks * 0.8F) : ticks;
		}

		@Override
		public void tick() {
			if (!(this.boss.level() instanceof ServerLevel level)) {
				return;
			}
			if (this.rest > 0) this.rest--;
			if (this.swingCooldown > 0) this.swingCooldown--;
			if (this.slamCooldown > 0) this.slamCooldown--;
			if (this.chargeCooldown > 0) this.chargeCooldown--;
			LivingEntity target = this.boss.getTarget();

			// Action en cours : le boss reste planté (sauf pendant la ruée) et frappe au bon moment de l'animation.
			if (this.action != 0) {
				this.actionTick++;
				if (this.action == ACTION_CHARGE) {
					tickCharge(level, target);
				} else if (this.action == ACTION_ROAR) {
					if (this.actionTick == ROAR_BURST - 2) {
						this.boss.playSound(SoundEvents.RAVAGER_ROAR, 3.0F, 0.8F);
					} else if (this.actionTick == ROAR_BURST) {
						this.boss.shake(level, this.boss.position(), 16.0, 20, 3);
					}
				} else {
					if (target != null && (this.action == ACTION_SWING && this.actionTick < SWING_HIT - 3
							|| this.action == ACTION_SLAM && this.actionTick < SLAM_HIT - 3)) {
						this.boss.getLookControl().setLookAt(target, 20.0F, 20.0F);
					}
					if (this.action == ACTION_SWING && this.actionTick == SWING_HIT - 4) {
						// la lame levée accroche la lumière
						this.boss.playSound(SoundEvents.ANVIL_PLACE, 0.35F, 1.9F);
					} else if (this.action == ACTION_SWING && this.actionTick == SWING_HIT - 2) {
						this.boss.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.2F, 0.5F);
					} else if (this.action == ACTION_SWING && this.actionTick == SWING_HIT) {
						this.boss.swingHit(level);
					} else if (this.action == ACTION_SLAM && this.actionTick == SLAM_HIT - 10) {
						// le sol se met à trembler sous lui
						this.boss.playSound(SoundEvents.RAVAGER_STEP, 1.6F, 0.4F);
						this.boss.shake(level, this.boss.position(), 9.0, 10, 1);
					} else if (this.action == ACTION_SLAM && this.actionTick == SLAM_HIT - 5) {
						this.boss.playSound(SoundEvents.ANVIL_PLACE, 0.4F, 1.6F);
					} else if (this.action == ACTION_SLAM && this.actionTick == SLAM_HIT) {
						this.boss.slamHit(level);
					} else if (this.action == ACTION_CHARGE_END && this.actionTick == 1) {
						this.boss.playSound(SoundEvents.GRAVEL_BREAK, 1.4F, 0.6F);
					}
				}
				if (this.action != 0 && this.actionTick >= actionLength(this.action)) {
					this.action = 0;
					this.rest = cooldown(REST);
				}
				return;
			}
			// Il vient de s'enrager : il s'arrête pour rugir avant de reprendre le combat.
			if (this.boss.roarPending && this.boss.onGround()) {
				this.boss.roarPending = false;
				begin(ACTION_ROAR);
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
			if (this.rest > 0 || !this.boss.onGround()) {
				return;
			}
			if (this.slamCooldown <= 0 && dist < SLAM_RADIUS) {
				begin(ACTION_SLAM);
				this.slamCooldown = cooldown(SLAM_COOLDOWN);
				this.boss.playSound(SoundEvents.RAVAGER_ROAR, 1.5F, 1.1F);
			} else if (this.chargeCooldown <= 0 && dist > CHARGE_MIN && dist < CHARGE_MAX && this.boss.hasLineOfSight(target)) {
				begin(ACTION_CHARGE);
				this.chargeCooldown = cooldown(CHARGE_COOLDOWN);
				this.chargeDir = null;
				this.boss.playSound(SoundEvents.RAVAGER_ROAR, 1.5F, 0.9F);
			} else if (this.swingCooldown <= 0 && dist < SWING_RANGE) {
				begin(ACTION_SWING);
				this.swingCooldown = cooldown(SWING_COOLDOWN);
			}
		}

		/** Ruée : il se ramasse en visant la cible, puis fonce tout droit dans la direction choisie. */
		private void tickCharge(ServerLevel level, LivingEntity target) {
			if (this.actionTick == 3 || this.actionTick == 8) {
				// il frappe le sol du pied, comme un taureau
				this.boss.playSound(SoundEvents.RAVAGER_STEP, 1.5F, 0.6F);
				this.boss.shake(level, this.boss.position(), 7.0, 4, 1);
			}
			if (this.actionTick < CHARGE_RUN) {
				if (target != null && this.actionTick < CHARGE_RUN - 2) {
					this.boss.getLookControl().setLookAt(target, 30.0F, 30.0F);
					Vec3 to = target.position().subtract(this.boss.position()).multiply(1.0, 0.0, 1.0);
					if (to.lengthSqr() > 1.0E-4) this.chargeDir = to.normalize();
				}
				return;
			}
			if (this.chargeDir == null) {
				this.chargeDir = Vec3.directionFromRotation(0.0F, this.boss.getYRot());
			}
			Vec3 dir = this.chargeDir;
			float yaw = (float) (Mth.atan2(dir.z, dir.x) * Mth.RAD_TO_DEG) - 90.0F;
			this.boss.setYRot(yaw);
			this.boss.yBodyRot = yaw;
			this.boss.yHeadRot = yaw;
			if (this.actionTick > CHARGE_RUN + 1 && this.boss.horizontalCollision) {
				this.boss.hitWall(level);
				begin(ACTION_DAZED);
				return;
			}
			if (this.boss.chargeHit(level, dir)) {
				begin(ACTION_CHARGE_END);
				return;
			}
			this.boss.setDeltaMovement(dir.x * CHARGE_SPEED, this.boss.getDeltaMovement().y, dir.z * CHARGE_SPEED);
			if (this.actionTick % 6 == 0) {
				this.boss.playSound(SoundEvents.RAVAGER_STEP, 1.2F, 0.8F);
			}
			if (this.actionTick >= CHARGE_LENGTH - 1) {
				begin(ACTION_CHARGE_END);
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
