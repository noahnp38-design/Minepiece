package minepiece.noah.dial;

import minepiece.noah.MinePiece;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Lame d'air de l'Axe Dial : un croissant d'air comprimé qui file droit (1,6 bloc par tick, 14 blocs au plus). Les
 * collisions sont calculées par le serveur : elle touche la PREMIÈRE créature sur sa route (10 dégâts tranchants) ou
 * s'arrête net contre un bloc (jamais à travers un mur ; le terrain n'est pas abîmé). Elle ne se sauvegarde pas.
 */
public class AirBladeEntity extends Projectile {
	public static final double SPEED = 1.6;

	public static EntityType<AirBladeEntity> TYPE;

	public static void init() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, MinePiece.id("axe_dial_blade"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<AirBladeEntity>of(AirBladeEntity::new, MobCategory.MISC)
				.sized(1.3F, 0.45F).clientTrackingRange(8).updateInterval(1).noSave().fireImmune().build(key));
	}

	private Vec3 origin;

	public AirBladeEntity(EntityType<? extends AirBladeEntity> type, Level level) {
		super(type, level);
	}

	public AirBladeEntity(ServerLevel level, Player owner, Vec3 from, Vec3 dir) {
		this(TYPE, level);
		setOwner(owner);
		Vec3 d = dir.normalize();
		setPos(from.x, from.y - 0.2, from.z);
		setDeltaMovement(d.scale(SPEED));
		setYRot((float) (Mth.atan2(d.x, d.z) * Mth.RAD_TO_DEG));
		setXRot((float) (Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG));
		yRotO = getYRot();
		xRotO = getXRot();
		origin = position();
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
	}

	@Override
	public void tick() {
		super.tick();
		Vec3 v = getDeltaMovement();
		if (!level().isClientSide()) {
			if (origin == null) {
				origin = position();
			}
			HitResult hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
			if (hit.getType() != HitResult.Type.MISS) {
				onHit(hit);
				if (isRemoved()) {
					return;
				}
			}
			if (position().distanceTo(origin) > DialRules.AXE_RANGE || tickCount > 40) {
				discard();
				return;
			}
		}
		setPos(getX() + v.x, getY() + v.y, getZ() + v.z);
	}

	@Override
	protected boolean canHitEntity(Entity e) {
		return super.canHitEntity(e) && e instanceof LivingEntity && e != getOwner() && !e.isSpectator();
	}

	@Override
	protected void onHitEntity(EntityHitResult r) {
		if (!(level() instanceof ServerLevel level) || !(r.getEntity() instanceof LivingEntity target)) {
			return;
		}
		Player owner = getOwner() instanceof Player p ? p : null;
		DamageSource src = DialCombat.source(level, DialCombat.SLASH, this, getOwner());
		boolean dodged = owner != null && DialCombat.logiaDodges(target, owner);
		if (owner != null) {
			DialCombat.hurt(level, target, src, DialRules.AXE_DAMAGE, owner, true, false);
		} else {
			target.hurtServer(level, src, DialRules.AXE_DAMAGE);
		}
		if (!dodged) {
			DialCombat.push(target, getDeltaMovement().normalize().scale(0.45).add(0, 0.15, 0));
		}
		impact(level, r.getLocation());
	}

	@Override
	protected void onHitBlock(BlockHitResult r) {
		if (level() instanceof ServerLevel level) {
			impact(level, r.getLocation());
		}
	}

	private void impact(ServerLevel level, Vec3 at) {
		level.playSound(null, at.x, at.y, at.z, DialSounds.AXE_HIT, SoundSource.PLAYERS, 1.0F, 0.95F + random.nextFloat() * 0.1F);
		DialNet.fx(level, DialNet.FX_AXE_HIT, getOwner() instanceof ServerPlayer sp ? sp : null, DialType.AXE, at, getDeltaMovement().normalize(), 1.0F);
		discard();
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		super.readAdditionalSaveData(in);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		super.addAdditionalSaveData(out);
	}
}
