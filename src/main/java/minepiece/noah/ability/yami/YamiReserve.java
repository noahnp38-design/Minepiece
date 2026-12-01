package minepiece.noah.ability.yami;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import minepiece.noah.MinePiece;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * Réserve des ténèbres du Yami Yami no Mi : ce que Black Hole a réellement retiré du monde, propre à chaque joueur.
 * Ce n'est PAS l'inventaire : un attachement du joueur, enregistré avec lui (persistant, conservé à la mort) et synchronisé
 * avec son seul client (jauge « TÉNÈBRES ABSORBÉES »).
 *  - blocks   : type de bloc (identifiant) -> quantité ; stockage compact ;
 *  - items    : objets ramassés qui ne sont pas des blocs (gardés tels quels, composants compris) ;
 *  - entities : créatures englouties (compteur à part, hors capacité).
 * Chaque bloc retiré du monde ajoute exactement 1 ici ; chaque bloc projeté par la Tornade des Ténèbres retire exactement 1 :
 * aucune duplication possible. La capacité (blocs + objets) vient de la config (reserveCapacity).
 * Les modifications d'un tick passent par un {@link Edit} validé une seule fois (une seule synchronisation réseau par tick).
 */
public record YamiReserve(Map<String, Integer> blocks, List<ItemStack> items, int entities) {
	public static final YamiReserve EMPTY = new YamiReserve(Map.of(), List.of(), 0);

	public static final Codec<YamiReserve> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("blocks", Map.of()).forGetter(YamiReserve::blocks),
			ItemStack.CODEC.listOf().optionalFieldOf("items", List.of()).forGetter(YamiReserve::items),
			Codec.INT.optionalFieldOf("entities", 0).forGetter(YamiReserve::entities)).apply(i, YamiReserve::new));

	public static final StreamCodec<RegistryFriendlyByteBuf, YamiReserve> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.<RegistryFriendlyByteBuf, String, Integer, Map<String, Integer>>map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT),
			YamiReserve::blocks,
			ItemStack.STREAM_CODEC.apply(ByteBufCodecs.list()), YamiReserve::items,
			ByteBufCodecs.VAR_INT, YamiReserve::entities,
			YamiReserve::new);

	public static final AttachmentType<YamiReserve> TYPE = AttachmentRegistry.<YamiReserve>create(MinePiece.id("yami_reserve"),
			builder -> builder.persistent(CODEC).copyOnDeath().syncWith(STREAM_CODEC, AttachmentSyncPredicate.targetOnly()));

	/** Charge la classe (enregistre l'attachement) : appelé à l'initialisation du fruit, côté serveur comme client. */
	public static void init() {
	}

	public static YamiReserve of(Player p) {
		YamiReserve r = p.getAttached(TYPE);
		return r == null ? EMPTY : r;
	}

	/** Blocs + objets stockés (ce qui compte pour la capacité). */
	public int total() {
		int n = 0;
		for (int c : blocks.values()) {
			n += c;
		}
		for (ItemStack s : items) {
			n += s.getCount();
		}
		return n;
	}

	public int blockCount() {
		int n = 0;
		for (int c : blocks.values()) {
			n += c;
		}
		return n;
	}

	public static int capacity() {
		return YamiConfig.get().reserveCapacity;
	}

	/** Les types de blocs stockés, du plus abondant au moins abondant (au plus max). */
	public List<Block> topBlocks(int max) {
		List<Map.Entry<String, Integer>> e = new ArrayList<>(blocks.entrySet());
		e.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
		List<Block> out = new ArrayList<>();
		for (Map.Entry<String, Integer> x : e) {
			if (out.size() >= max) {
				break;
			}
			Block b = block(x.getKey());
			if (b != Blocks.AIR) {
				out.add(b);
			}
		}
		return out;
	}

	static Block block(String id) {
		Identifier rl = Identifier.tryParse(id);
		return rl == null ? Blocks.AIR : BuiltInRegistries.BLOCK.getValue(rl);
	}

	static String id(Block b) {
		return BuiltInRegistries.BLOCK.getKey(b).toString();
	}

	public static Edit edit(ServerPlayer p) {
		return new Edit(p);
	}

	/** Modifications groupées de la réserve d'un joueur ; commit() les enregistre (une seule synchronisation). */
	public static final class Edit {
		private final ServerPlayer player;
		private final Map<String, Integer> blocks;
		private final List<ItemStack> items;
		private int entities;
		private int total;
		private boolean dirty;

		private Edit(ServerPlayer p) {
			this.player = p;
			YamiReserve r = of(p);
			this.blocks = new LinkedHashMap<>(r.blocks());
			this.items = new ArrayList<>(r.items());
			this.entities = r.entities();
			this.total = r.total();
		}

		public int total() {
			return total;
		}

		public int entities() {
			return entities;
		}

		public boolean full() {
			return total >= capacity();
		}

		public boolean isEmpty() {
			return total <= 0;
		}

		/** Ajoute un bloc ; faux si la réserve est pleine (rien n'est ajouté). */
		public boolean addBlock(Block b) {
			if (full() || b == Blocks.AIR) {
				return false;
			}
			blocks.merge(id(b), 1, Integer::sum);
			total++;
			dirty = true;
			return true;
		}

		/**
		 * Ajoute un objet ramassé : un bloc (BlockItem sans données) compte comme ses blocs, le reste est gardé tel quel.
		 * Ne prend que ce qui tient dans la réserve ; renvoie la quantité prise (le reste doit rester dans le monde).
		 */
		public int addItem(ItemStack stack) {
			int room = capacity() - total;
			int n = Math.min(room, stack.getCount());
			if (n <= 0) {
				return 0;
			}
			if (stack.getItem() instanceof BlockItem bi && stack.getComponentsPatch().isEmpty()) {
				blocks.merge(id(bi.getBlock()), n, Integer::sum);
			} else {
				items.add(stack.copyWithCount(n));
			}
			total += n;
			dirty = true;
			return n;
		}

		public void addEntity() {
			entities++;
			dirty = true;
		}

		/** Retire un bloc au hasard (pondéré par les quantités) ; null si plus aucun bloc. */
		public Block pollBlock(RandomSource rnd) {
			int n = 0;
			for (int c : blocks.values()) {
				n += c;
			}
			if (n <= 0) {
				return null;
			}
			int pick = rnd.nextInt(n);
			for (Map.Entry<String, Integer> e : blocks.entrySet()) {
				pick -= e.getValue();
				if (pick < 0) {
					String key = e.getKey();
					if (e.getValue() <= 1) {
						blocks.remove(key);
					} else {
						e.setValue(e.getValue() - 1);
					}
					total--;
					dirty = true;
					Block b = block(key);
					// type disparu (mod retiré) : compté comme de la terre plutôt que perdu en silence
					return b == Blocks.AIR ? Blocks.DIRT : b;
				}
			}
			return null;
		}

		/** Retire le premier objet (non-bloc) stocké ; vide si aucun. */
		public ItemStack pollItem() {
			if (items.isEmpty()) {
				return ItemStack.EMPTY;
			}
			ItemStack s = items.remove(items.size() - 1);
			total -= s.getCount();
			dirty = true;
			return s;
		}

		/** Remet le compteur de créatures englouties à zéro ; renvoie l'ancienne valeur. */
		public int takeEntities() {
			int e = entities;
			if (e != 0) {
				entities = 0;
				dirty = true;
			}
			return e;
		}

		public void commit() {
			if (!dirty) {
				return;
			}
			dirty = false;
			YamiReserve r = new YamiReserve(Map.copyOf(blocks), List.copyOf(items), entities);
			if (r.total() == 0 && r.entities() == 0) {
				player.removeAttached(TYPE);
			} else {
				player.setAttached(TYPE, r);
			}
		}
	}
}
