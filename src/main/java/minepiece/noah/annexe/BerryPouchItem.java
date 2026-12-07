package minepiece.noah.annexe;

import minepiece.noah.economy.BerryBank;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Bourse de berries : butin des structures secondaires. Chaque bourse vaut {@link #VALUE} berries ; un clic droit ouvre
 * toute la pile d'un coup et crédite le solde du joueur (BerryBank). Accroupi : une seule bourse.
 */
public class BerryPouchItem extends Item {
	public static final int VALUE = 10;

	public BerryPouchItem(Item.Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		int count = player.isShiftKeyDown() ? 1 : stack.getCount();
		if (player instanceof ServerPlayer sp) {
			long total = (long) count * VALUE;
			long balance = BerryBank.add(sp, total);
			sp.sendSystemMessage(Component.translatable("annexe.minepiece.bourse", total, balance), true);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_GOLD.value(), SoundSource.PLAYERS, 0.9F, 1.3F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.5F, 1.6F);
		if (!player.getAbilities().instabuild) {
			stack.shrink(count);
		}
		return InteractionResult.SUCCESS;
	}
}
