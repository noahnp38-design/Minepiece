package minepiece.noah.ability.galaxy;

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

/** Parchemin du Galaxy Style : clic droit pour apprendre le style (le parchemin est consommé). Compatible avec un fruit. */
public class GalaxyScrollItem extends Item {
	public GalaxyScrollItem(Item.Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (!(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel server)) {
			return InteractionResult.SUCCESS;
		}
		if (GalaxyStyle.learned(sp)) {
			sp.sendSystemMessage(Component.translatable("message.minepiece.galaxy.already"), true);
			return InteractionResult.FAIL;
		}
		// un seul style de combat : s'il en a déjà un autre, avertissement et second clic droit pour confirmer
		if (!minepiece.noah.style.CombatStyles.confirmScroll(sp, minepiece.noah.data.CombatStyle.GALAXY)) {
			return InteractionResult.FAIL;
		}
		minepiece.noah.style.CombatStyles.learn(sp, minepiece.noah.data.CombatStyle.GALAXY);
		stack.consume(1, player);
		server.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0F, 0.8F);
		server.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8F, 0.6F);
		sp.sendSystemMessage(Component.translatable("message.minepiece.galaxy.learned").withStyle(ChatFormatting.GOLD));
		sp.sendSystemMessage(Component.translatable("message.minepiece.galaxy.how").withStyle(ChatFormatting.GRAY));
		return InteractionResult.CONSUME;
	}
}
