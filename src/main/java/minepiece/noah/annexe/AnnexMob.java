package minepiece.noah.annexe;

import java.util.EnumSet;
import java.util.UUID;

import minepiece.noah.entity.MarineEntity;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Gardiens des structures secondaires (camp de pirates, épave, grotte au trésor, ruines, repaire de chasseurs de primes).
 * Une seule classe, cinq types d'entité ({@link Kind}) : pirate au sabre, pirate tireur (pistolet à silex pirate),
 * capitaine pirate (mini-boss : barre de boss, coup de sabre circulaire), chasseur de primes au sabre et tireur.
 *
 * - Ennemis ({@link Enemy}) : les Marines les chassent comme des monstres ; les pirates rendent les coups aux Marines.
 * - Pirates : attaquent tous les joueurs à vue (pas en créatif / spectateur). Chasseurs de primes : d'abord les joueurs
 *   qui ont une prime, puis tous les autres. Un coup reçu alerte les compagnons proches (pas de tir ami entre eux).
 * - Gardiens d'un lieu : un poste (home) et un rayon ; ils y reviennent quand la cible fuit trop loin (sauvegardé).
 * - Tireurs : même tir instantané que le Marine tireur (visée, détonation, fumée, traînée), balle qui traverse les Logia
 *   et rebondit sur le caoutchouc (Gomu Gomu no Mi).
 * Récompenses (XP, berries, prime) : Annexes.onDeath. Butin : loot_table/entities/&lt;id&gt;.json.
 */
public class AnnexMob extends PathfinderMob implements Enemy {
	/** Les gardiens : id, PV, dégâts de base (le sabre tenu en ajoute), armure, vitesse, tireur, variantes de skin. */
	public enum Kind {
		PIRATE("pirate", 28, 3, 2, 0.27, false, 3, 1.0F),
		PIRATE_GUNNER("pirate_tireur", 24, 5, 1, 0.26, false, 3, 1.0F),
		CAPTAIN("capitaine_pirate", 150, 6, 8, 0.29, true, 1, 1.15F),
		HUNTER("chasseur_primes", 40, 3, 5, 0.3, false, 2, 1.0F),
		HUNTER_GUNNER("chasseur_primes_tireur", 34, 7, 4, 0.28, false, 2, 1.0F);

		public final String id;
		public final double health, damage, armor, speed;
		public final boolean boss;
		public final int variants;
		public final float scale;

		Kind(String id, double health, double damage, double armor, double speed, boolean boss, int variants, float scale) {
			this.id = id;
			this.health = health;
			this.damage = damage;
			this.armor = armor;
			this.speed = speed;
			this.boss = boss;
			this.variants = variants;
			this.scale = scale;
		}

		public boolean ranged() {
			return this == PIRATE_GUNNER || this == HUNTER_GUNNER;
		}

		public boolean hunter() {
			return this == HUNTER || this == HUNTER_GUNNER;
		}

		public AttributeSupplier.Builder attributes() {
			return Mob.createMobAttributes()
					.add(Attributes.MAX_HEALTH, health)
					.add(Attributes.ATTACK_DAMAGE, damage)
					.add(Attributes.ARMOR, armor)
					.add(Attributes.MOVEMENT_SPEED, speed)
					.add(Attributes.KNOCKBACK_RESISTANCE, boss ? 0.6 : 0.0)
					.add(Attributes.FOLLOW_RANGE, ranged() ? 28.0 : 24.0);
		}
	}

	private static final EntityDataAccessor<Integer> DATA_VARIANT = SynchedEntityData.defineId(AnnexMob.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Boolean> DATA_AIMING = SynchedEntityData.defineId(AnnexMob.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Integer> DATA_SHOTS = SynchedEntityData.defineId(AnnexMob.class, EntityDataSerializers.INT);

	public static final double RANGE = 18.0;
	private static final double KEEP_DISTANCE = 7.0;
	private static final int AIM_TICKS = 16;
	private static final int RELOAD_TICKS = 44;
	private static final double SPREAD = 0.12;
	/** Rayon de garde autour du poste (blocs). */
	public static final int GUARD_RADIUS = 22;

	private final Kind kind;
	private final ServerBossEvent bossBar;
	private int spinCooldown = 80;

	// client : bras qui vise, recul
	private float aim;
	private float aimO;
	private int lastShotTick = -100;

	public AnnexMob(EntityType<? extends PathfinderMob> type, Level level) {
		super(type, level);
		this.kind = Annexes.kindOf(type);
		this.xpReward = kind.boss ? 80 : 12;
		this.bossBar = kind.boss ? new ServerBossEvent(UUID.randomUUID(), Component.translatable("entity.minepiece." + kind.id),
				BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.NOTCHED_10) : null;
		ItemStack weapon = switch (kind) {
			case PIRATE_GUNNER, HUNTER_GUNNER -> new ItemStack(minepiece.noah.item.ModItems.PISTOLET_SILEX_PIRATE);
			case HUNTER -> new ItemStack(Items.IRON_SWORD);
			default -> new ItemStack(minepiece.noah.item.ModItems.MARINE_SABER);
		};
		this.setItemSlot(EquipmentSlot.MAINHAND, weapon);
		this.setDropChance(EquipmentSlot.MAINHAND, kind.boss ? 0.25F : 0.05F);
	}

	public Kind kind() {
		return kind;
	}

	public int variant() {
		return this.entityData.get(DATA_VARIANT);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(DATA_VARIANT, 0);
		builder.define(DATA_AIMING, false);
		builder.define(DATA_SHOTS, 0);
	}

	@Override
	public boolean isLeftHanded() {
		return false;
	}

	// ------------------------------------------------------------------ IA

	@Override
	protected void registerGoals() {
		Kind k = Annexes.kindOf(this.getType());
		this.goalSelector.addGoal(0, new FloatGoal(this));
		if (k.ranged()) {
			this.goalSelector.addGoal(1, new ShootGoal(this));
		} else {
			this.goalSelector.addGoal(1, new MeleeAttackGoal(this, k.boss ? 1.1 : 1.2, true));
		}
		this.goalSelector.addGoal(4, new MoveTowardsRestrictionGoal(this, 0.9));
		this.goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.7));
		this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 10.0F));
		this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));

		this.targetSelector.addGoal(1, new HurtByTargetGoal(this, AnnexMob.class).setAlertOthers());
		if (k.hunter()) {
			this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
					(target, level) -> minepiece.noah.data.ModAttachments.bounty(target) > 0));
		}
		this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Player.class, true));
		if (!k.hunter()) {
			this.targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this, MarineEntity.class, true));
		}
	}

	/** Poste de garde : le gardien y revient quand plus rien ne l'occupe. */
	public void guard(BlockPos home) {
		this.setHomeTo(home, GUARD_RADIUS);
	}

	@Override
	public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, SpawnGroupData groupData) {
		SpawnGroupData data = super.finalizeSpawn(level, difficulty, reason, groupData);
		this.entityData.set(DATA_VARIANT, kind.variants <= 1 ? 0 : this.random.nextInt(kind.variants));
		this.setPersistenceRequired();
		return data;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		super.addAdditionalSaveData(out);
		out.putInt("Variant", variant());
		if (this.hasHome()) {
			BlockPos h = this.getHomePosition();
			out.putInt("PostX", h.getX());
			out.putInt("PostY", h.getY());
			out.putInt("PostZ", h.getZ());
		}
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		super.readAdditionalSaveData(in);
		this.entityData.set(DATA_VARIANT, Mth.clamp(in.getIntOr("Variant", 0), 0, Math.max(0, kind.variants - 1)));
		if (in.getInt("PostY").isPresent()) {
			guard(new BlockPos(in.getIntOr("PostX", 0), in.getIntOr("PostY", 0), in.getIntOr("PostZ", 0)));
		}
	}

	/** Pas de tir ami : les coups entre gardiens ne comptent pas. */
	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (source.getEntity() instanceof AnnexMob && source.getEntity() != this) {
			return false;
		}
		return super.hurtServer(level, source, amount);
	}

	// ------------------------------------------------------------------ capitaine : barre de boss, coup circulaire

	@Override
	public void startSeenByPlayer(ServerPlayer player) {
		super.startSeenByPlayer(player);
		if (bossBar != null) {
			bossBar.addPlayer(player);
		}
	}

	@Override
	public void stopSeenByPlayer(ServerPlayer player) {
		super.stopSeenByPlayer(player);
		if (bossBar != null) {
			bossBar.removePlayer(player);
		}
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (bossBar == null) {
			return;
		}
		bossBar.setProgress(this.getHealth() / this.getMaxHealth());
		LivingEntity target = this.getTarget();
		// visible seulement quand il se bat contre un joueur ou qu'on s'approche (pas quand il se bat contre un mob : la
		// barre s'afficherait alors pour tous les joueurs qui le suivent, à plus de 100 blocs)
		bossBar.setVisible(target instanceof Player || level.getNearestPlayer(this, 24.0) != null);
		if (spinCooldown > 0) {
			spinCooldown--;
		}
		if (target != null && spinCooldown <= 0 && this.distanceToSqr(target) < 9.0) {
			spin(level);
			spinCooldown = 100 + this.random.nextInt(60);
		}
	}

	/** Coup de sabre circulaire : touche et repousse tout ce qui l'entoure (sauf ses hommes). */
	private void spin(ServerLevel level) {
		this.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 1.2F, 0.7F);
		for (int i = 0; i < 12; i++) {
			double a = i * Math.PI / 6.0;
			level.sendParticles(ParticleTypes.SWEEP_ATTACK, this.getX() + Math.cos(a) * 2.0, this.getY() + 1.0, this.getZ() + Math.sin(a) * 2.0,
					1, 0.0, 0.0, 0.0, 0.0);
		}
		float damage = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE) * 0.9F;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(3.2, 1.0, 3.2),
				e -> e != this && !(e instanceof AnnexMob) && e.isAlive() && !(e instanceof Player p && (p.isCreative() || p.isSpectator())))) {
			if (e.hurtServer(level, this.damageSources().mobAttack(this), damage)) {
				Vec3 push = e.position().subtract(this.position()).multiply(1.0, 0.0, 1.0).normalize().scale(1.1);
				e.push(push.x, 0.35, push.z);
				e.needsSync = true;
			}
		}
	}

	@Override
	public void die(DamageSource source) {
		super.die(source);
		if (bossBar != null) {
			bossBar.removeAllPlayers();
		}
	}

	@Override
	public void remove(RemovalReason reason) {
		super.remove(reason);
		if (bossBar != null) {
			bossBar.removeAllPlayers();
		}
	}

	// ------------------------------------------------------------------ tireurs : animation (client)

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
		super.onSyncedDataUpdated(key);
		if (DATA_SHOTS.equals(key) && this.level().isClientSide()) {
			this.lastShotTick = this.tickCount;
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide()) {
			this.aimO = this.aim;
			float goal = this.entityData.get(DATA_AIMING) ? 1.0F : 0.0F;
			this.aim += Mth.clamp(goal - this.aim, -0.12F, 0.18F);
		}
	}

	public float aimProgress(float partialTick) {
		float t = Mth.lerp(partialTick, this.aimO, this.aim);
		return t * t * (3.0F - 2.0F * t);
	}

	public float recoil(float partialTick) {
		float age = this.tickCount - this.lastShotTick + partialTick;
		return age < 0 || age > 7 ? 0.0F : 1.0F - age / 7.0F;
	}

	// ------------------------------------------------------------------ tireurs : tir (serveur)

	private void setAiming(boolean aiming) {
		if (this.entityData.get(DATA_AIMING) != aiming) {
			this.entityData.set(DATA_AIMING, aiming);
			if (aiming) {
				this.playSound(SoundEvents.FLINTANDSTEEL_USE, 0.6F, 1.5F);
			}
		}
	}

	private Vec3 muzzle() {
		float yaw = this.yBodyRot * Mth.DEG_TO_RAD;
		Vec3 right = new Vec3(-Mth.cos(yaw), 0.0, -Mth.sin(yaw));
		return this.getEyePosition().add(this.getLookAngle().scale(0.9)).add(right.scale(0.35)).add(0.0, -0.25, 0.0);
	}

	private void shoot(ServerLevel level, LivingEntity target) {
		Vec3 from = muzzle();
		Vec3 aimAt = target.getBoundingBox().getCenter().add(0.0, target.getBbHeight() * 0.15, 0.0);
		Vec3 dir = aimAt.subtract(from).normalize().add(
				this.random.triangle(0.0, SPREAD), this.random.triangle(0.0, SPREAD), this.random.triangle(0.0, SPREAD)).normalize();
		Vec3 to = from.add(dir.scale(RANGE + 4.0));
		BlockHitResult block = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
		if (block.getType() != HitResult.Type.MISS) {
			to = block.getLocation();
		}
		DamageSource source = this.damageSources().mobAttack(this);
		java.util.List<Object[]> along = new java.util.ArrayList<>();
		for (Entity e : level.getEntities(this, new AABB(from, to).inflate(1.0), this::canHit)) {
			e.getBoundingBox().inflate(e.getPickRadius() + 0.1).clip(from, to).ifPresent(at -> along.add(new Object[] {e, at}));
		}
		along.sort(java.util.Comparator.comparingDouble(o -> ((Vec3) o[1]).distanceToSqr(from)));
		Entity victim = null;
		for (Object[] o : along) {
			Entity e = (Entity) o[0];
			Vec3 at = (Vec3) o[1];
			if (e instanceof ServerPlayer sp && minepiece.noah.ability.LogiaProtection.blocks(sp, source)) {
				minepiece.noah.ability.LogiaProtection.passThrough(sp, at, dir);
				continue;
			}
			if (e instanceof ServerPlayer sp && minepiece.noah.ability.gomu.GomuRubber.bullet(level, sp, at, dir, this,
					(float) this.getAttributeValue(Attributes.ATTACK_DAMAGE), RANGE)) {
				to = at;
				break;
			}
			victim = e;
			to = at;
			break;
		}
		if (victim != null) {
			victim.hurtServer(level, source, (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE));
			level.sendParticles(ParticleTypes.CRIT, to.x, to.y, to.z, 6, 0.1, 0.1, 0.1, 0.2);
		} else {
			level.sendParticles(ParticleTypes.SMOKE, to.x, to.y, to.z, 4, 0.05, 0.05, 0.05, 0.02);
		}
		level.playSound(null, from.x, from.y, from.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 0.7F, 1.8F);
		level.sendParticles(ParticleTypes.POOF, from.x, from.y, from.z, 4, 0.05, 0.05, 0.05, 0.02);
		level.sendParticles(ParticleTypes.SMOKE, from.x, from.y, from.z, 8, 0.08, 0.08, 0.08, 0.03);
		level.sendParticles(ParticleTypes.FLAME, from.x, from.y, from.z, 2, 0.02, 0.02, 0.02, 0.01);
		double length = from.distanceTo(to);
		for (double d = 0.8; d < length; d += 0.6) {
			Vec3 p = from.add(dir.scale(d));
			level.sendParticles(ParticleTypes.SMOKE, p.x, p.y, p.z, 1, 0.0, 0.0, 0.0, 0.0);
		}
		this.entityData.set(DATA_SHOTS, this.entityData.get(DATA_SHOTS) + 1);
	}

	/** La balle traverse les compagnons (gardiens des lieux). */
	private boolean canHit(Entity e) {
		if (e == this || !e.isAlive() || !e.isPickable() || e instanceof AnnexMob) {
			return false;
		}
		if (e instanceof Player p) {
			return !p.isSpectator() && !p.isCreative();
		}
		return e instanceof LivingEntity;
	}

	/** IA du tireur : s'approche à portée, garde ses distances, vise puis tire tant que la cible est visible. */
	private static final class ShootGoal extends Goal {
		private final AnnexMob mob;
		private int aimTime;
		private int reload;
		private int repath;

		ShootGoal(AnnexMob mob) {
			this.mob = mob;
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			LivingEntity target = this.mob.getTarget();
			return target != null && target.isAlive();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void stop() {
			this.mob.setAiming(false);
			this.aimTime = 0;
			this.mob.getNavigation().stop();
		}

		@Override
		public void tick() {
			LivingEntity target = this.mob.getTarget();
			if (target == null) {
				return;
			}
			if (this.reload > 0) {
				this.reload--;
			}
			this.mob.getLookControl().setLookAt(target, 30.0F, 30.0F);
			double dist = this.mob.distanceTo(target);
			boolean visible = this.mob.getSensing().hasLineOfSight(target);
			if (--this.repath <= 0) {
				this.repath = 10;
				if (!visible || dist > RANGE - 2.0) {
					this.mob.getNavigation().moveTo(target, 1.0);
				} else if (dist < KEEP_DISTANCE - 3.0) {
					Vec3 away = this.mob.position().subtract(target.position()).normalize().scale(4.0).add(this.mob.position());
					this.mob.getNavigation().moveTo(away.x, away.y, away.z, 1.1);
				} else {
					this.mob.getNavigation().stop();
				}
			}
			if (!visible || dist > RANGE) {
				this.mob.setAiming(false);
				this.aimTime = 0;
				return;
			}
			this.mob.setAiming(true);
			this.aimTime++;
			if (this.aimTime >= AIM_TICKS && this.reload <= 0 && this.mob.level() instanceof ServerLevel level) {
				this.mob.shoot(level, target);
				this.reload = RELOAD_TICKS;
			}
		}
	}
}
