package minepiece.noah.client.haki.buso;

import java.util.Map;
import java.util.WeakHashMap;

import com.mojang.serialization.MapCodec;
import minepiece.noah.MinePiece;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.BusoTimeline;
import minepiece.noah.haki.Busoshoku;
import minepiece.noah.haki.HakiData;
import minepiece.noah.sword.SwordData;
import minepiece.noah.sword.SwordGear;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperties;
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperty;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Propriété d'objet « minepiece:buso_coat » (items/<arme>.json) : recouvrement de Haki de l'arme tenue, calculé à chaque
 * rendu côté client à partir de l'état synchronisé du porteur (HAKI_FLAGS, HAKI_ARM_TIME). L'objet n'est jamais modifié
 * (plus de changement de composant à chaque tick : animation fluide, aucun effet de bord dans l'inventaire).
 *   -1 : rien ; 0..1 : propagation de l'Armement (vague de la garde vers la pointe, puis tout recouvert) ; 2 : imprégnation
 *   des Rois. Seule l'arme tenue en main principale est recouverte. Quand l'Armement est relâché, la vague repart en sens
 *   inverse.
 * Sabres sortis (Nitoryu, Santoryu : seconde main et bouche) : recouverts eux aussi, en même temps que la main principale.
 */
public record BusoCoatProperty() implements RangeSelectItemModelProperty {
	public static final MapCodec<BusoCoatProperty> MAP_CODEC = MapCodec.unit(new BusoCoatProperty());

	/** Début de la prise en main de l'arme actuelle, par porteur (changer d'arme relance la vague). */
	private static final Map<LivingEntity, Object[]> HELD = new WeakHashMap<>();

	public static void register() {
		RangeSelectItemModelProperties.ID_MAPPER.put(MinePiece.id("buso_coat"), MAP_CODEC);
	}

	@Override
	public float get(ItemStack stack, @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
		LivingEntity e = owner == null ? null : owner.asLivingEntity();
		// le rendu travaille souvent sur une COPIE de l objet tenu : on compare le contenu, pas l identité
		if (e == null || level == null) return -1.0F;
		if (ItemStack.isSameItemSameComponents(e.getMainHandItem(), stack)) return value(e, stack, level);
		return drawnSword(e, stack) ? drawnValue(e, level) : -1.0F;
	}

	/** Un des sabres sortis du porteur (dessinés par SwordGearLayer pendant les techniques, à la bouche en Santoryu). */
	private static boolean drawnSword(LivingEntity e, ItemStack stack) {
		if (!(e instanceof Player p) || !SwordGear.state(p).inHands()) return false;
		for (ItemStack s : SwordGear.slots(p).held(SwordData.SLOT_COUNT)) {
			if (ItemStack.isSameItemSameComponents(s, stack)) return true;
		}
		return false;
	}

	/** Comme value, sans relancer la vague de la main principale (un seul suivi d'arme par porteur). */
	private static float drawnValue(LivingEntity e, ClientLevel level) {
		if (HakiData.has(e, HakiData.F_INFUSE)) return 2.0F;
		float now = level.getGameTime() + Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Long armT = e.getAttached(ModAttachments.HAKI_ARM_TIME);
		float wave = Busoshoku.SWORD_WAVE;
		if (HakiData.has(e, HakiData.F_ARM)) {
			if (armT == null) return 1.0F;
			return Math.max(0.0F, Math.min(1.0F, (now - (armT + BusoTimeline.FULL - BusoTimeline.SETTLE)) / wave));
		}
		if (armT != null && now - armT < wave && now >= armT) return 1.0F - (now - armT) / wave;
		return -1.0F;
	}

	/** Valeur pour l arme que tient ce porteur (bisento dessiné à part en 3e personne : HeldWeapons). */
	public static float valueFor(LivingEntity e, ItemStack stack) {
		ClientLevel level = Minecraft.getInstance().level;
		return e == null || level == null || !ItemStack.isSameItemSameComponents(e.getMainHandItem(), stack) ? -1.0F : value(e, stack, level);
	}

	private static float value(LivingEntity e, ItemStack stack, ClientLevel level) {
		if (HakiData.has(e, HakiData.F_INFUSE)) {
			return 2.0F;
		}
		float now = level.getGameTime() + Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Item item = stack.getItem();
		Object[] h = HELD.get(e);
		if (h == null || h[0] != item) {
			h = new Object[] {item, now};
			HELD.put(e, h);
		}
		Long armT = e.getAttached(ModAttachments.HAKI_ARM_TIME);
		float wave = Busoshoku.SWORD_WAVE;
		if (HakiData.has(e, HakiData.F_ARM)) {
			// la vague part de la garde une fois les poings durcis, ou dès la prise en main d'une autre arme
			float begin = (float) h[1];
			if (armT != null) begin = Math.max(begin, armT + BusoTimeline.FULL - BusoTimeline.SETTLE);
			return Math.max(0.0F, Math.min(1.0F, (now - begin) / wave));
		}
		// Armement relâché : la lame se découvre en sens inverse
		if (armT != null && now - armT < wave && now >= armT) {
			return 1.0F - (now - armT) / wave;
		}
		return -1.0F;
	}

	@Override
	public MapCodec<BusoCoatProperty> type() {
		return MAP_CODEC;
	}
}
