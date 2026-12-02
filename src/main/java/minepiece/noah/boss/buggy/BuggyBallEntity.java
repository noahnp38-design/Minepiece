package minepiece.noah.boss.buggy;

import minepiece.noah.entity.ModEntities;
import minepiece.noah.item.ModItems;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;

/**
 * Boulet Baggy : boulet à mèche allumée, lancé par Baggy le Clown (ou par un joueur, objet boulet_baggy). Il explose à
 * l'impact sans casser de blocs (dégâts et recul seulement).
 */
public class BuggyBallEntity extends ThrowableItemProjectile {
	/** Puissance de l'explosion (creeper : 3). */
	public static final float POWER = 1.5F;

	public BuggyBallEntity(EntityType<? extends BuggyBallEntity> type, Level level) {
		super(type, level);
	}

	public BuggyBallEntity(Level level, LivingEntity owner) {
		super(ModEntities.BUGGY_BALL, owner, level, new ItemStack(ModItems.BOULET_BAGGY));
	}

	@Override
	protected Item getDefaultItem() {
		return ModItems.BOULET_BAGGY;
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide()) {
			// mèche allumée : fumée et petite flamme
			this.level().addParticle(ParticleTypes.SMOKE, this.getX(), this.getY() + 0.2, this.getZ(), 0.0, 0.02, 0.0);
			if (this.random.nextInt(2) == 0) {
				this.level().addParticle(ParticleTypes.SMALL_FLAME, this.getX(), this.getY() + 0.25, this.getZ(), 0.0, 0.01, 0.0);
			}
		}
	}

	@Override
	protected void onHit(HitResult result) {
		super.onHit(result);
		if (this.level() instanceof ServerLevel level && !this.isRemoved()) {
			level.explode(this, this.getX(), this.getY(), this.getZ(), POWER, Level.ExplosionInteraction.NONE);
			this.discard();
		}
	}
}
