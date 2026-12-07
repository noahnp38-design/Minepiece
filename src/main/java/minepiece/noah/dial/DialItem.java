package minepiece.noah.dial;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/**
 * Un Dial. Accroupi + clic droit maintenu : il absorbe son élément (DialCharge). Clic droit : il le relâche
 * (DialEffects : d'un coup pour les Dials BURST, tant que le clic est maintenu pour les Dials HOLD).
 * La charge s'affiche en barre de la couleur du Dial ; plein, il brille.
 */
public class DialItem extends Item {
	/** Joueurs (serveur) dont l'utilisation en cours est une absorption, décidée au début du clic. */
	static final Set<UUID> ABSORBING = ConcurrentHashMap.newKeySet();

	public final DialType type;

	public DialItem(DialType type, Properties properties) {
		super(properties);
		this.type = type;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		boolean server = !level.isClientSide();
		if (player.isShiftKeyDown()) {
			if (Dials.charge(stack) >= this.type.capacity) {
				if (server) {
					hint((ServerPlayer) player, Component.translatable("dial.minepiece.full", stack.getHoverName()), ChatFormatting.AQUA);
				}
				return InteractionResult.FAIL;
			}
			if (server) {
				ABSORBING.add(player.getUUID());
				DialCharge.start(this.type, (ServerPlayer) player, stack);
			}
			player.startUsingItem(hand);
			return InteractionResult.CONSUME;
		}
		if (server) {
			ABSORBING.remove(player.getUUID());
		}
		if (Dials.charge(stack) < DialEffects.minimum(this.type)) {
			if (server) {
				ServerPlayer sp = (ServerPlayer) player;
				hint(sp, Component.translatable(Dials.charge(stack) == 0 ? "dial.minepiece.empty" : "dial.minepiece.weak",
						stack.getHoverName()), ChatFormatting.GRAY);
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.UI_BUTTON_CLICK, SoundSource.PLAYERS, 0.25F, 1.8F);
			}
			return InteractionResult.FAIL;
		}
		if (this.type.release == DialType.Release.HOLD) {
			if (server) {
				DialEffects.startHold(this.type, (ServerPlayer) player, stack);
			}
			player.startUsingItem(hand);
			return InteractionResult.CONSUME;
		}
		if (server && DialEffects.burst(this.type, (ServerPlayer) player, stack)) {
			player.getCooldowns().addCooldown(stack, this.type.cooldown());
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remaining) {
		if (level.isClientSide() || !(entity instanceof ServerPlayer sp)) {
			return;
		}
		// monde figé (/tick freeze) : le Dial ne charge ni ne crache rien (les joueurs, eux, ne sont jamais figés)
		if (!level.tickRateManager().runsNormally()) {
			return;
		}
		int used = getUseDuration(stack, entity) - remaining;
		if (ABSORBING.contains(sp.getUUID())) {
			DialCharge.absorbTick(this.type, sp, stack, used);
		} else if (this.type.release == DialType.Release.HOLD) {
			DialEffects.holdTick(this.type, sp, stack, used);
		}
	}

	@Override
	public boolean releaseUsing(ItemStack stack, Level level, LivingEntity entity, int remaining) {
		if (!level.isClientSide() && entity instanceof ServerPlayer sp) {
			stop(sp);
		}
		return true;
	}

	/** Fin d'une utilisation (relâché, Dial plein ou vide, changement d'objet). */
	static void stop(ServerPlayer sp) {
		if (ABSORBING.remove(sp.getUUID())) {
			DialCharge.stop(sp);
		}
		DialEffects.stopHold(sp);
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity entity) {
		return 72000;
	}

	@Override
	public ItemUseAnimation getUseAnimation(ItemStack stack) {
		return this.type.animation;
	}

	@Override
	public boolean isBarVisible(ItemStack stack) {
		return Dials.charge(stack) > 0;
	}

	@Override
	public int getBarWidth(ItemStack stack) {
		return Math.max(1, Math.round(13.0F * Dials.charge(stack) / this.type.capacity));
	}

	@Override
	public int getBarColor(ItemStack stack) {
		return this.type.color;
	}

	@Override
	public boolean isFoil(ItemStack stack) {
		return Dials.charge(stack) >= this.type.capacity || super.isFoil(stack);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> out, TooltipFlag flag) {
		int c = Dials.charge(stack);
		Component level = switch (this.type) {
			case TONE -> Component.translatable("dial.minepiece.recorded", c, this.type.capacity);
			case IMPACT, REJECT -> Component.translatable("dial.minepiece.stored", String.format(java.util.Locale.ROOT, "%.1f", c / 10.0F),
					String.format(java.util.Locale.ROOT, "%.1f", this.type.capacity / 10.0F));
			default -> Component.translatable("dial.minepiece.charge", Math.round(100.0F * c / this.type.capacity));
		};
		out.accept(level.copy().withColor(c > 0 ? this.type.color : 0x8A8A8A));
		out.accept(Component.translatable("dial.minepiece.absorb." + this.type.source.name().toLowerCase(java.util.Locale.ROOT))
				.withStyle(ChatFormatting.DARK_GRAY));
		out.accept(Component.translatable("dial.minepiece.release." + this.type.id).withStyle(ChatFormatting.DARK_GRAY));
	}

	/** Message court au-dessus de la barre d'action. */
	static void hint(ServerPlayer sp, Component text, ChatFormatting color) {
		sp.sendOverlayMessage(text.copy().withStyle(color));
	}
}
