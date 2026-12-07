package minepiece.noah.entity;

import java.util.EnumSet;

import minepiece.noah.data.Faction;
import minepiece.noah.item.ModItems;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Marine tireur : même peau et mêmes cibles que le Marine de base, mais armé d'un pistolet à silex.
 * Il garde ses distances, lève et tend le bras pour viser (animation synchronisée), puis tire une balle :
 * détonation, fumée au canon et traînée jusqu'au point d'impact. La balle est instantanée (tir calculé côté serveur) ;
 * elle traverse les joueurs Logia (voir LogiaProtection) et continue vers la cible suivante.
 */
public class MarineGunnerEntity extends MarineEntity {
	/** Le Marine vise (bras levé). */
	private static final EntityDataAccessor<Boolean> DATA_AIMING = SynchedEntityData.defineId(MarineGunnerEntity.class, EntityDataSerializers.BOOLEAN);
	/** Compteur de tirs : chaque changement déclenche le recul du bras chez les clients. */
	private static final EntityDataAccessor<Integer> DATA_SHOTS = SynchedEntityData.defineId(MarineGunnerEntity.class, EntityDataSerializers.INT);

	public static final double RANGE = 18.0;          // portée de tir
	private static final double KEEP_DISTANCE = 7.0;  // distance idéale avec la cible
	private static final int AIM_TICKS = 14;          // temps de visée avant le premier tir (bras qui se lève)
	private static final int RELOAD_TICKS = 40;       // 2 s entre deux tirs
	private static final double SPREAD = 0.11;        // imprécision (jusqu'à ~6° d'écart : un joueur est touché ~3 fois sur 4 à 7 blocs, ~1 sur 2 à 12, ~1 sur 4 à 18)

	// Côté client : animation du bras (0 = baissé, 1 = tendu) et tick du dernier tir.
	private float aim;
	private float aimO;
	private int lastShotTick = -100;

	public MarineGunnerEntity(EntityType<? extends PathfinderMob> type, Level level) {
		super(type, level);
		this.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(ModItems.PISTOLET_SILEX_MARINE));
		this.setDropChance(EquipmentSlot.MAINHAND, 0.05F);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Mob.createMobAttributes()
				.add(Attributes.MAX_HEALTH, 26.0)
				.add(Attributes.MOVEMENT_SPEED, 0.26)
				.add(Attributes.ATTACK_DAMAGE, 5.0)          // dégâts d'une balle
				.add(Attributes.ARMOR, 2.0)
				.add(Attributes.FOLLOW_RANGE, 28.0);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(DATA_AIMING, false);
		builder.define(DATA_SHOTS, 0);
	}

	/** Toujours droitier : le pistolet est dans la main droite, celle qui se lève. */
	@Override
	public boolean isLeftHanded() {
		return false;
	}

	@Override
	protected void addAttackGoal() {
		this.goalSelector.addGoal(1, new ShootGoal(this));
	}

	// ------------------------------------------------------------------ animation (client)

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

	/** Bras levé, de 0 à 1 (lissé entre deux ticks). */
	public float aimProgress(float partialTick) {
		float t = Mth.lerp(partialTick, this.aimO, this.aim);
		return t * t * (3.0F - 2.0F * t); // départ et arrivée en douceur
	}

	/** Recul juste après un tir : 1 au moment du coup, 0 après 7 ticks. */
	public float recoil(float partialTick) {
		float age = this.tickCount - this.lastShotTick + partialTick;
		return age < 0 || age > 7 ? 0.0F : 1.0F - age / 7.0F;
	}

	// ------------------------------------------------------------------ tir (serveur)

	private void setAiming(boolean aiming) {
		if (this.entityData.get(DATA_AIMING) != aiming) {
			this.entityData.set(DATA_AIMING, aiming);
			if (aiming) {
				this.playSound(SoundEvents.FLINTANDSTEEL_USE, 0.6F, 1.6F); // chien du pistolet armé
			}
		}
	}

	/** Bout du canon, à peu près devant la main droite tendue. */
	private Vec3 muzzle() {
		float yaw = this.yBodyRot * Mth.DEG_TO_RAD;
		Vec3 right = new Vec3(-Mth.cos(yaw), 0.0, -Mth.sin(yaw));
		Vec3 look = this.getLookAngle();
		return this.getEyePosition().add(look.scale(0.9)).add(right.scale(0.35)).add(0.0, -0.25, 0.0);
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
		// entités sur la trajectoire, de la plus proche à la plus lointaine : la balle traverse les Logia (corps de fumée,
		// de feu, de foudre ou de glace) et continue vers la cible suivante
		net.minecraft.world.damagesource.DamageSource source = this.damageSources().mobAttack(this);
		java.util.List<Object[]> along = new java.util.ArrayList<>();
		for (Entity e : level.getEntities(this, new AABB(from, to).inflate(1.0), this::canHit)) {
			e.getBoundingBox().inflate(e.getPickRadius() + 0.1).clip(from, to).ifPresent(at -> along.add(new Object[] {e, at}));
		}
		along.sort(java.util.Comparator.comparingDouble(o -> ((Vec3) o[1]).distanceToSqr(from)));
		Entity victim = null;
		for (Object[] o : along) {
			Entity e = (Entity) o[0];
			Vec3 at = (Vec3) o[1];
			if (e instanceof net.minecraft.server.level.ServerPlayer sp && minepiece.noah.ability.LogiaProtection.blocks(sp, source)) {
				minepiece.noah.ability.LogiaProtection.passThrough(sp, at, dir);
				continue;
			}
			// Gomu Gomu no Mi : la balle s'enfonce dans le corps en caoutchouc et repart vers le tireur
			if (e instanceof net.minecraft.server.level.ServerPlayer sp && minepiece.noah.ability.gomu.GomuRubber.bullet(level, sp, at, dir, this,
					(float) this.getAttributeValue(Attributes.ATTACK_DAMAGE), RANGE)) {
				to = at;
				break;
			}
			victim = e;
			to = at;
			break;
		}
		if (victim != null) {
			float damage = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE);
			victim.hurtServer(level, source, damage);
			level.sendParticles(ParticleTypes.CRIT, to.x, to.y, to.z, 6, 0.1, 0.1, 0.1, 0.2);
		} else {
			level.sendParticles(ParticleTypes.SMOKE, to.x, to.y, to.z, 4, 0.05, 0.05, 0.05, 0.02);
		}

		// Détonation, fumée au canon, traînée de la balle
		level.playSound(null, from.x, from.y, from.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 0.7F, 1.9F);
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

	/** La balle traverse les autres Marines et les joueurs de la Marine (pas de tir ami). */
	private boolean canHit(Entity e) {
		if (e == this || !e.isAlive() || !e.isPickable() || e instanceof MarineEntity) {
			return false;
		}
		if (e instanceof Player p) {
			return !p.isSpectator() && factionOf(p) != Faction.MARINE;
		}
		return e instanceof LivingEntity;
	}

	/** IA du tireur : s'approche à portée, garde ses distances, vise puis tire en boucle tant que la cible est visible. */
	private static final class ShootGoal extends Goal {
		private final MarineGunnerEntity mob;
		private int aimTime;
		private int reload;
		private int repath;

		ShootGoal(MarineGunnerEntity mob) {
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

			// Déplacement : s'approcher si trop loin / caché, reculer si trop près, sinon rester sur place.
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
