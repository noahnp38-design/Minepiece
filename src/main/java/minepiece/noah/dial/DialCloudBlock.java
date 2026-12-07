package minepiece.noah.dial;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Nuage temporaire d'un Dial : route du Milky Dial (douce : on n'y prend pas de dégâts de chute) ou mur de l'Eisen
 * Dial (nuage de fer, dur comme l'acier). Il se dissipe tout seul : un tick est programmé à la pose et retire le bloc
 * (les ticks programmés sont sauvegardés avec le chunk, rien ne reste après un redémarrage).
 */
public class DialCloudBlock extends Block {
	private final int life;
	private final boolean iron;

	public DialCloudBlock(Properties props, int life, boolean iron) {
		super(props);
		this.life = life;
		this.iron = iron;
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
		if (!level.isClientSide() && !old.is(this)) {
			level.scheduleTick(pos, this, this.life + level.getRandom().nextInt(40));
		}
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		level.removeBlock(pos, false);
		level.sendParticles(this.iron ? ParticleTypes.WHITE_SMOKE : ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 0.5,
				pos.getZ() + 0.5, 4, 0.3, 0.3, 0.3, 0.01);
		if (random.nextInt(4) == 0) {
			level.playSound(null, pos, this.iron ? SoundEvents.CHAIN_BREAK : SoundEvents.WOOL_BREAK, SoundSource.BLOCKS, 0.25F,
					1.4F + random.nextFloat() * 0.3F);
		}
	}

	@Override
	public void fallOn(Level level, BlockState state, BlockPos pos, Entity entity, double fallDistance) {
		// nuage de route : on s'y enfonce doucement, pas de dégâts de chute
		entity.causeFallDamage(fallDistance, this.iron ? 1.0F : 0.0F, level.damageSources().fall());
	}
}
