package minepiece.noah.quest;

import java.util.List;

import minepiece.noah.MinePiece;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Messages réseau des quêtes (enregistrés ici, à part du reste du mod). */
public final class QuestNet {
	private QuestNet() {}

	/**
	 * Serveur -> client : ouvre un dialogue. entityId = PNJ qui parle (-1 = narrateur, sans personnage) ; npc = son
	 * identifiant (nom affiché : story.minepiece.npc.&lt;npc&gt;) ; segments = racines des textes à dire dans l'ordre (le
	 * client lit .1, .2... de chacune) ; offer = quête proposée à la fin (boutons Accepter / Plus tard), "" sinon.
	 */
	public record Dialogue(int entityId, String npc, List<String> segments, String offer) implements CustomPacketPayload {
		public static final Type<Dialogue> TYPE = new Type<>(MinePiece.id("quest_dialogue"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Dialogue> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, Dialogue::entityId,
				ByteBufCodecs.STRING_UTF8, Dialogue::npc,
				ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(32)), Dialogue::segments,
				ByteBufCodecs.STRING_UTF8, Dialogue::offer,
				Dialogue::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Client -> serveur : le joueur accepte la quête proposée par ce PNJ (le serveur revérifie tout). */
	public record Accept(String quest, int entityId) implements CustomPacketPayload {
		public static final Type<Accept> TYPE = new Type<>(MinePiece.id("quest_accept"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Accept> CODEC = StreamCodec.composite(
				ByteBufCodecs.STRING_UTF8, Accept::quest,
				ByteBufCodecs.VAR_INT, Accept::entityId,
				Accept::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Serveur -> client : évènement à annoncer (bandeau + son). */
	public record Notice(int kind, String quest, int goal) implements CustomPacketPayload {
		public static final int STARTED = 0, GOAL_DONE = 1, COMPLETED = 2, ARC_END = 3, READY = 4;
		public static final Type<Notice> TYPE = new Type<>(MinePiece.id("quest_notice"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Notice> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, Notice::kind,
				ByteBufCodecs.STRING_UTF8, Notice::quest,
				ByteBufCodecs.VAR_INT, Notice::goal,
				Notice::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Serveur -> client : ouvre la boutique du PNJ (shop = son identifiant), avec le solde du joueur. */
	public record ShopOpen(int entityId, String shop, long balance) implements CustomPacketPayload {
		public static final Type<ShopOpen> TYPE = new Type<>(MinePiece.id("shop_open"));
		public static final StreamCodec<RegistryFriendlyByteBuf, ShopOpen> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, ShopOpen::entityId,
				ByteBufCodecs.STRING_UTF8, ShopOpen::shop,
				ByteBufCodecs.VAR_LONG, ShopOpen::balance,
				ShopOpen::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Client -> serveur : achat d'un article de la boutique de ce PNJ (le serveur revérifie portée, article et solde). */
	public record Buy(int entityId, String offer) implements CustomPacketPayload {
		public static final Type<Buy> TYPE = new Type<>(MinePiece.id("shop_buy"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Buy> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, Buy::entityId,
				ByteBufCodecs.STRING_UTF8, Buy::offer,
				Buy::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Serveur -> client : résultat d'un achat (ok = objet donné et berries débitées) et nouveau solde. */
	public record ShopResult(boolean ok, long balance, String offer) implements CustomPacketPayload {
		public static final Type<ShopResult> TYPE = new Type<>(MinePiece.id("shop_result"));
		public static final StreamCodec<RegistryFriendlyByteBuf, ShopResult> CODEC = StreamCodec.composite(
				ByteBufCodecs.BOOL, ShopResult::ok,
				ByteBufCodecs.VAR_LONG, ShopResult::balance,
				ByteBufCodecs.STRING_UTF8, ShopResult::offer,
				ShopResult::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Dialogue.TYPE, Dialogue.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Notice.TYPE, Notice.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ShopOpen.TYPE, ShopOpen.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ShopResult.TYPE, ShopResult.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Accept.TYPE, Accept.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Buy.TYPE, Buy.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Buy.TYPE,
				(payload, context) -> Shop.buy(context.player(), payload.entityId(), payload.offer()));
		ServerPlayNetworking.registerGlobalReceiver(Accept.TYPE,
				(payload, context) -> QuestManager.accept(context.player(), payload.quest(), payload.entityId()));
	}
}
