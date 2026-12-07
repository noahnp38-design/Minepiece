package minepiece.noah.sword;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import minepiece.noah.MinePiece;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

/**
 * Données de l'épéiste attachées au joueur :
 *  - {@link #SLOTS} : les trois emplacements de sabre (les VRAIS ItemStacks, jamais des copies) ; sauvegardés,
 *    synchronisés à tous les joueurs (fourreaux visibles en multijoueur). PAS de copie à la mort : sans keepInventory
 *    les sabres tombent au sol avec l'inventaire (SwordGear.dropOnDeath), avec keepInventory SwordGear les transmet
 *    au nouveau corps ;
 *  - {@link #MASTERY} : styles appris et style choisi ; sauvegardé, conservé à la mort ;
 *  - {@link #DRAW} : état du dégainage ; jamais sauvegardé (une déconnexion pendant une animation = sabres rangés).
 */
public final class SwordData {
	private SwordData() {}

	public static final int SLOT_COUNT = 3;

	/** Sabre principal (main droite), secondaire (main gauche), troisième (bouche). Toujours 3 entrées. */
	public record Slots(List<ItemStack> stacks) {
		public static final Slots EMPTY = new Slots(List.of(ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY));

		public static final Codec<Slots> CODEC = ItemStack.OPTIONAL_CODEC.listOf().xmap(Slots::of, Slots::stacks);
		public static final StreamCodec<RegistryFriendlyByteBuf, Slots> STREAM_CODEC =
				ItemStack.OPTIONAL_LIST_STREAM_CODEC.map(Slots::of, Slots::stacks);

		public Slots {
			stacks = Collections.unmodifiableList(new ArrayList<>(stacks));
		}

		/**
		 * Égalité par identité : une nouvelle valeur (même avec les mêmes objets, dont la durabilité a changé) doit
		 * toujours être renvoyée aux clients.
		 */
		@Override
		public boolean equals(Object o) {
			return this == o;
		}

		@Override
		public int hashCode() {
			return System.identityHashCode(this);
		}

		/** Liste ramenée à 3 entrées (une sauvegarde abîmée ne fait jamais disparaître ni dupliquer un sabre). */
		public static Slots of(List<ItemStack> list) {
			List<ItemStack> l = new ArrayList<>(SLOT_COUNT);
			for (int i = 0; i < SLOT_COUNT; i++) {
				l.add(i < list.size() && list.get(i) != null ? list.get(i) : ItemStack.EMPTY);
			}
			return new Slots(l);
		}

		public ItemStack get(int i) {
			ItemStack s = i >= 0 && i < stacks.size() ? stacks.get(i) : ItemStack.EMPTY;
			return s.isEmpty() ? ItemStack.EMPTY : s;
		}

		/** Même liste avec une case remplacée (la nouvelle pile est prise telle quelle, sans copie). */
		public Slots with(int i, ItemStack stack) {
			List<ItemStack> l = new ArrayList<>(stacks);
			l.set(i, stack == null ? ItemStack.EMPTY : stack);
			return new Slots(l);
		}

		/** Nombre de sabres équipés. */
		public int count() {
			int n = 0;
			for (ItemStack s : stacks) if (!s.isEmpty()) n++;
			return n;
		}

		/**
		 * Les n premiers sabres équipés dans l'ordre des emplacements (principal, secondaire, troisième) : main droite,
		 * main gauche, bouche. Une case vide est sautée (un sabre secondaire seul sert de sabre principal).
		 */
		public List<ItemStack> held(int n) {
			List<ItemStack> l = new ArrayList<>(n);
			for (ItemStack s : stacks) {
				if (l.size() >= n) break;
				if (!s.isEmpty()) l.add(s);
			}
			return l;
		}

		/** Numéro d'emplacement du k-ième sabre équipé (voir {@link #held}), -1 s'il n'existe pas. */
		public int slotOfHeld(int k) {
			int n = 0;
			for (int i = 0; i < stacks.size(); i++) {
				if (!stacks.get(i).isEmpty()) {
					if (n == k) return i;
					n++;
				}
			}
			return -1;
		}
	}

	/** Styles appris (masque de SwordStyle.bit) et style choisi (-1 : le plus grand possible). */
	public record Mastery(int learned, int selected) {
		public static final Mastery NONE = new Mastery(0, -1);

		public static final Codec<Mastery> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.optionalFieldOf("learned", 0).forGetter(Mastery::learned),
				Codec.INT.optionalFieldOf("selected", -1).forGetter(Mastery::selected)
		).apply(i, Mastery::new));
		public static final StreamCodec<RegistryFriendlyByteBuf, Mastery> STREAM_CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, Mastery::learned,
				ByteBufCodecs.VAR_INT, Mastery::selected,
				Mastery::new);

		public boolean knows(SwordStyle style) {
			return style != null && (learned & style.bit()) != 0;
		}

		public Mastery learn(SwordStyle style) {
			return new Mastery(learned | style.bit(), selected);
		}

		public Mastery forget(SwordStyle style) {
			return new Mastery(learned & ~style.bit(), selected == style.ordinal() ? -1 : selected);
		}

		public Mastery select(SwordStyle style) {
			return new Mastery(learned, style == null ? -1 : style.ordinal());
		}
	}

	/**
	 * État du dégainage : état (DrawState), style tenu (SwordStyle, -1 si rangé), début de l'état (temps de jeu) et
	 * dégainage éclair (technique Iai). Les poses et la position des sabres se calculent côté client à partir de ça.
	 */
	public record Draw(int state, int style, long since, boolean iai) {
		public static final Draw SHEATHED = new Draw(DrawState.SHEATHED.ordinal(), -1, 0L, false);

		public static final StreamCodec<RegistryFriendlyByteBuf, Draw> STREAM_CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, Draw::state,
				ByteBufCodecs.VAR_INT, Draw::style,
				ByteBufCodecs.VAR_LONG, Draw::since,
				ByteBufCodecs.BOOL, Draw::iai,
				Draw::new);

		public DrawState drawState() {
			return DrawState.byId(state);
		}

		public SwordStyle swordStyle() {
			return SwordStyle.byId(style);
		}
	}

	public static final AttachmentType<Slots> SLOTS = AttachmentRegistry.<Slots>create(MinePiece.id("sword_slots"),
			builder -> builder.persistent(Slots.CODEC).syncWith(Slots.STREAM_CODEC, AttachmentSyncPredicate.all()));

	public static final AttachmentType<Mastery> MASTERY = AttachmentRegistry.<Mastery>create(MinePiece.id("sword_mastery"),
			builder -> builder.persistent(Mastery.CODEC).copyOnDeath().syncWith(Mastery.STREAM_CODEC, AttachmentSyncPredicate.targetOnly()));

	public static final AttachmentType<Draw> DRAW = AttachmentRegistry.<Draw>create(MinePiece.id("sword_draw"),
			builder -> builder.syncWith(Draw.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/** Charge les types (appelé à l'initialisation du mod). */
	public static void init() {}
}
