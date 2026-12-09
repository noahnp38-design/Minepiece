package minepiece.noah.ability.blackleg;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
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
 * Parchemin de la Jambe Noire : clic droit pour apprendre le style tout de suite (le parchemin est consommé).
 * Raccourci pour les essais, en attendant l'épreuve de Zeff au Baratie. Compatible avec un fruit.
 */
public class BlackLegScrollItem extends Item {
	public BlackLegScrollItem(Item.Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (!(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel server)) {
			return InteractionResult.SUCCESS;
		}
		if (BlackLegStyle.learned(sp)) {
			sp.sendSystemMessage(Component.translatable("message.minepiece.blackleg.already"), true);
			return InteractionResult.FAIL;
		}
		// un seul style de combat : s'il en a déjà un autre, avertissement et second clic droit pour confirmer
		if (!minepiece.noah.style.CombatStyles.confirmScroll(sp, minepiece.noah.data.CombatStyle.BLACK_LEG)) {
			return InteractionResult.FAIL;
		}
		minepiece.noah.style.CombatStyles.learn(sp, minepiece.noah.data.CombatStyle.BLACK_LEG);
		stack.consume(1, player);
		server.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0F, 0.8F);
		server.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8F, 0.6F);
		sp.sendSystemMessage(Component.translatable("message.minepiece.blackleg.learned").withStyle(ChatFormatting.GOLD));
		sp.sendSystemMessage(Component.translatable("message.minepiece.blackleg.how").withStyle(ChatFormatting.GRAY));
		return InteractionResult.CONSUME;
	}
}
