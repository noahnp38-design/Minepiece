package minepiece.noah.dial;

import java.util.Locale;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/**
 * Un Dial (un objet par type). Toute la logique passe par le serveur (DialRuntime) : le client ne fait que commencer ou
 * arrêter « d'utiliser » l'objet pour les postures maintenues, afin que l'animation de la main soit immédiate.
 *  - clic droit : action principale (maintenir = posture d'absorption pour Impact, Reject, Axe, Flame) ;
 *  - Maj + clic droit : action secondaire (relâcher l'énergie, propulsion, enregistrer, album...) ;
 *  - clic droit sur un bloc : actions sur un bloc (meule pour l'Axe, feu pour le Flame, fourneau pour le Heat, poser le
 *    Lamp), sinon comme dans le vide.
 * Infobulle courte (jauge graphique, état, rareté) ; Maj : recharge, commandes, durabilité. Cadre « ciel » (tooltip_style).
 * Barre sous l'icône : énergie stockée, de la couleur de la lueur du Dial.
 */
public class DialItem extends Item {
	public final DialType type;

	public DialItem(DialType type, Properties props) {
		super(props);
		this.type = type;
	}

	// ------------------------------------------------------------------ utilisation

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		boolean shift = player.isShiftKeyDown();
		DialSource src = DialSource.of(hand);
		if (!(player instanceof ServerPlayer sp)) {
			// client : on « utilise » tout de suite les Dials maintenus (pose de la main) ; le serveur décide du reste
			if (DialRuntime.holdsOnPress(type, shift) && DialRuntime.clientMayStart(player, stack, type, shift)) {
				player.startUsingItem(hand);
				return InteractionResult.CONSUME;
			}
			return InteractionResult.SUCCESS;
		}
		DialRuntime.Result r = DialRuntime.press(sp, src, shift);
		if (r == DialRuntime.Result.HOLD) {
			player.startUsingItem(hand);
			return InteractionResult.CONSUME;
		}
		return r == DialRuntime.Result.FAIL ? InteractionResult.FAIL : InteractionResult.SUCCESS;
	}

	@Override
	public InteractionResult useOn(UseOnContext ctx) {
		Player player = ctx.getPlayer();
		if (player == null) {
			return InteractionResult.PASS;
		}
		if (!(player instanceof ServerPlayer sp)) {
			return DialBlockUses.clientHandles(type, ctx) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		}
		return DialBlockUses.useOn(sp, type, ctx);
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity entity) {
		return type == DialType.FLAME ? DialRules.FLAME_CHANNEL + 2 : DialRules.ABSORB_MAX + 2;
	}

	@Override
	public ItemUseAnimation getUseAnimation(ItemStack stack) {
		return ItemUseAnimation.NONE;
	}

	@Override
	public boolean releaseUsing(ItemStack stack, Level level, LivingEntity entity, int remaining) {
		if (entity instanceof ServerPlayer sp) {
			DialRuntime.releaseHold(sp, sp.getUsedItemHand() == InteractionHand.OFF_HAND ? DialSource.OFF_HAND : DialSource.MAIN_HAND);
		}
		return true;
	}

	@Override
	public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
		if (entity instanceof ServerPlayer sp) {
			DialRuntime.releaseHold(sp, sp.getUsedItemHand() == InteractionHand.OFF_HAND ? DialSource.OFF_HAND : DialSource.MAIN_HAND);
		}
		return stack;
	}

	@Override
	public void inventoryTick(ItemStack stack, ServerLevel level, Entity entity, EquipmentSlot slot) {
		if (entity instanceof ServerPlayer p) {
			DialRecharge.tick(p, stack, slot == EquipmentSlot.MAINHAND || slot == EquipmentSlot.OFFHAND, null);
		}
	}

	// ------------------------------------------------------------------ apparence

	@Override
	public Component getName(ItemStack stack) {
		MutableComponent name = Component.translatable(getDescriptionId());
		return type.tier == DialType.Tier.LEGENDARY ? name.withStyle(ChatFormatting.GOLD) : name;
	}

	@Override
	public boolean isBarVisible(ItemStack stack) {
		return type.hasEnergy() || Dials.fill(stack) > 0.0F;
	}

	@Override
	public int getBarWidth(ItemStack stack) {
		return Math.round(13.0F * Mth.clamp(Dials.fill(stack), 0.0F, 1.0F));
	}

	@Override
	public int getBarColor(ItemStack stack) {
		return type.glow;
	}

	/** Vrai quand le joueur maintient Maj : l'infobulle montre alors tout le détail (branché par le client). */
	public static BooleanSupplier details = () -> false;

	/** Couleurs douces, lisibles sur le fond bleu nuit de l'infobulle des Dials. */
	private static final int SOFT = 0x9DB4CC;
	private static final int DESC = 0x9FDCEB;
	private static final int USE = 0x9CC2FF;
	private static final int WRAP = 34;

	@Override
	public Optional<TooltipComponent> getTooltipImage(ItemStack stack) {
		long now = Dials.clock.getAsLong();
		Dials.State st = Dials.state(stack, now);
		long cd = now > 0L ? Dials.cooldownLeft(stack, now) : 0L;
		return Optional.of(new DialGaugeTooltip(type.glow, Mth.clamp(Dials.fill(stack), 0.0F, 1.0F),
				amount(stack, Dials.data(stack)), st.key(), stateColor(st), cd));
	}

	/**
	 * Infobulle courte par défaut : nom, jauge graphique (getTooltipImage), rareté et catégorie, puis « Maj : détails ».
	 * Avec Maj : description, mode de recharge, commandes, temps de recharge et coquille.
	 */
	@Override
	public void appendHoverText(ItemStack stack, TooltipContext ctx, TooltipDisplay display, Consumer<Component> out, TooltipFlag flag) {
		DialData d = Dials.data(stack);
		long now = Dials.clock.getAsLong();
		boolean known = now > 0L;
		out.accept(Component.translatable(type.tier.key()).withStyle(type.tier.color)
				.append(Component.literal(" · ").withColor(SOFT))
				.append(Component.translatable(type.category.key()).withColor(SOFT)));
		if (type == DialType.LAMP) {
			out.accept(Component.translatable("dial.minepiece.lamp.mode").withColor(SOFT).append(" ")
					.append(Component.translatable("dial.minepiece.lamp.mode." + Math.max(0, Math.min(2, d.mode()))).withStyle(ChatFormatting.YELLOW)));
		}
		int left = Math.max(0, type.durability - d.wear());
		boolean worn = left < type.durability / 5;
		if (!details.getAsBoolean()) {
			if (worn) {
				out.accept(Component.translatable("dial.minepiece.durability", left, type.durability).withColor(0xFF7A6A));
			}
			out.accept(Component.translatable("dial.minepiece.tooltip.more").withColor(0x6F8CA8));
			return;
		}
		wrap(Component.translatable("dial.minepiece." + type.id + ".desc"), DESC, true, out);
		wrap(Component.translatable("dial.minepiece.recharge").append(" ").append(Component.translatable(type.recharge.key())),
				0xD6E4F2, false, out);
		if (type == DialType.JET) {
			long next = d.timer() > now ? d.timer() - now : 0L;
			if (d.energy() < type.capacity && next > 0 && known) {
				out.accept(Component.translatable("dial.minepiece.jet.next", seconds(next)).withColor(SOFT));
			}
		}
		wrap(Component.translatable("dial.minepiece." + type.id + ".use"), USE, false, out);
		wrap(Component.translatable("dial.minepiece." + type.id + ".use2"), USE, false, out);
		out.accept(Component.translatable("dial.minepiece.cooldown.base", seconds(type.cooldown)).withColor(SOFT)
				.append(Component.literal(" · ").withColor(SOFT))
				.append(Component.translatable("dial.minepiece.durability", left, type.durability).withColor(worn ? 0xFF7A6A : SOFT)));
		if (!type.offensive()) {
			out.accept(Component.translatable("dial.minepiece.skypiean").withColor(SOFT));
		}
		if (type == DialType.TONE) {
			DialRecords.Tone tone = stack.getOrDefault(DialComponents.TONE, DialRecords.Tone.EMPTY);
			out.accept(Component.translatable("dial.minepiece.tone.notes", tone.notes().size()).withColor(0xC9A8FF));
		}
		if (type == DialType.VISION) {
			DialRecords.Vision v = stack.getOrDefault(DialComponents.VISION, DialRecords.Vision.EMPTY);
			if (!v.shots().isEmpty()) {
				DialRecords.Shot last = v.shots().get(v.shots().size() - 1);
				out.accept(Component.translatable("dial.minepiece.vision.last", last.x(), last.y(), last.z()).withColor(DESC));
			}
		}
	}

	/** Coupe un texte traduit en lignes courtes (au mot près) pour garder une infobulle étroite. */
	private static void wrap(Component text, int color, boolean italic, Consumer<Component> out) {
		String s = text.getString();
		StringBuilder line = new StringBuilder();
		for (String word : s.split(" ")) {
			if (line.length() > 0 && line.length() + 1 + word.length() > WRAP) {
				out.accept(styled(line.toString(), color, italic));
				line.setLength(0);
			}
			if (line.length() > 0) {
				line.append(' ');
			}
			line.append(word);
		}
		if (line.length() > 0) {
			out.accept(styled(line.toString(), color, italic));
		}
	}

	private static Component styled(String s, int color, boolean italic) {
		MutableComponent c = Component.literal(s).withColor(color);
		return italic ? c.withStyle(ChatFormatting.ITALIC) : c;
	}

	private String amount(ItemStack stack, DialData d) {
		return switch (type) {
			case TONE -> String.format(Locale.ROOT, "%.1f / %d s",
					stack.getOrDefault(DialComponents.TONE, DialRecords.Tone.EMPTY).length() / 20.0F, DialRules.TONE_MAX_TICKS / 20);
			case VISION -> stack.getOrDefault(DialComponents.VISION, DialRecords.Vision.EMPTY).shots().size() + " / " + type.capacity;
			case JET, MILKY -> (int) Math.floor(d.energy() + 1.0E-3F) + " / " + type.capacity;
			case LAMP -> Math.round(d.energy() / 2.0F) + " / " + type.capacity / 2 + " s";
			default -> String.format(Locale.ROOT, "%.1f / %d", d.energy(), type.capacity);
		};
	}

	private static int stateColor(Dials.State st) {
		return switch (st) {
			case EMPTY -> 0x8A96A6;
			case CHARGING -> 0x6FD6FF;
			case CHARGED -> 0x7FEA92;
			case RELEASING -> 0xFFB65C;
		};
	}

	private static String seconds(long ticks) {
		return String.format(Locale.ROOT, "%.1f", ticks / 20.0F);
	}
}
