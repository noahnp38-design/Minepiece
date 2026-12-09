package minepiece.noah.dial.mixin;

import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Heat Dial : chauffer un fourneau (temps de combustion restant / total). */
@Mixin(AbstractFurnaceBlockEntity.class)
public interface FurnaceAccess {
	@Accessor("litTimeRemaining")
	int minepiece$litTimeRemaining();

	@Accessor("litTimeRemaining")
	void minepiece$setLitTimeRemaining(int value);

	@Accessor("litTotalTime")
	int minepiece$litTotalTime();

	@Accessor("litTotalTime")
	void minepiece$setLitTotalTime(int value);
}
