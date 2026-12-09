package minepiece.noah.dial;

import minepiece.noah.MinePiece;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Réseau des Dials :
 *  - client vers serveur : touche d'un emplacement de Dial (appui / relâche), ouvrir la fenêtre d'équipement, supprimer
 *    une image de l'album du Vision Dial ;
 *  - serveur vers client : effet visuel (envoyé aux joueurs proches), éblouissement (Flash Dial, joueur visé),
 *    prise de vue locale (Vision Dial), ouverture de l'album.
 * Le serveur valide tout : le client ne choisit jamais l'énergie, les dégâts ni la recharge.
 */
public final class DialNet {
	private DialNet() {}

	/** Distance d'envoi des effets (blocs). */
	public static final double FX_RANGE = 96.0;

	// ---- effets (DialFxPayload.kind)
	public static final int FX_ABSORB = 0, FX_IMPACT = 1, FX_REJECT_CHARGE = 2, FX_REJECT_BLAST = 3, FX_REJECT_RECOIL = 4,
			FX_AXE = 5, FX_FLAME_START = 6, FX_FLAME_DRAW = 7, FX_FLASH = 8, FX_BREATH_GUST = 9, FX_BREATH_PROPEL = 10,
			FX_JET_START = 11, FX_JET_END = 12, FX_MILKY = 13, FX_HEAT_COOK = 14, FX_HEAT_AURA = 15, FX_TONE_NOTE = 16,
			FX_VISION = 17, FX_EMPTY = 18, FX_CHARGE = 19, FX_LAMP = 20, FX_AXE_HIT = 21, FX_GRIND = 22;

	public record KeyPayload(int slot, boolean down) implements CustomPacketPayload {
		public static final Type<KeyPayload> TYPE = new Type<>(MinePiece.id("dial_key"));
		public static final StreamCodec<FriendlyByteBuf, KeyPayload> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, KeyPayload::slot, ByteBufCodecs.BOOL, KeyPayload::down, KeyPayload::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public record OpenMenuPayload() implements CustomPacketPayload {
		public static final Type<OpenMenuPayload> TYPE = new Type<>(MinePiece.id("dial_open_menu"));
		public static final StreamCodec<FriendlyByteBuf, OpenMenuPayload> CODEC = StreamCodec.unit(new OpenMenuPayload());

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Supprimer l'image « index » de l'album du Vision Dial à cet endroit (DialSource). */
	public record AlbumDeletePayload(int source, int index) implements CustomPacketPayload {
		public static final Type<AlbumDeletePayload> TYPE = new Type<>(MinePiece.id("dial_album_delete"));
		public static final StreamCodec<FriendlyByteBuf, AlbumDeletePayload> CODEC = StreamCodec.composite(
				ByteBufCodecs.VAR_INT, AlbumDeletePayload::source, ByteBufCodecs.VAR_INT, AlbumDeletePayload::index, AlbumDeletePayload::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Effet visuel : sorte, joueur concerné (-1 si aucun), Dial, position, direction, puissance 0..1. */
	public record FxPayload(int kind, int entity, int dial, double x, double y, double z, float dx, float dy, float dz, float power)
			implements CustomPacketPayload {
		public static final Type<FxPayload> TYPE = new Type<>(MinePiece.id("dial_fx"));
		public static final StreamCodec<FriendlyByteBuf, FxPayload> CODEC = StreamCodec.of((buf, p) -> {
			buf.writeVarInt(p.kind);
			buf.writeVarInt(p.entity);
			buf.writeVarInt(p.dial);
			buf.writeDouble(p.x);
			buf.writeDouble(p.y);
			buf.writeDouble(p.z);
			buf.writeFloat(p.dx);
			buf.writeFloat(p.dy);
			buf.writeFloat(p.dz);
			buf.writeFloat(p.power);
		}, buf -> new FxPayload(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
				buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat()));

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Éblouissement du joueur qui reçoit (Flash Dial) : force 0..1 (le client l'atténue avec /confort flashs). */
	public record DazzlePayload(float strength, double x, double y, double z) implements CustomPacketPayload {
		public static final Type<DazzlePayload> TYPE = new Type<>(MinePiece.id("dial_dazzle"));
		public static final StreamCodec<FriendlyByteBuf, DazzlePayload> CODEC = StreamCodec.composite(
				ByteBufCodecs.FLOAT, DazzlePayload::strength, ByteBufCodecs.DOUBLE, DazzlePayload::x, ByteBufCodecs.DOUBLE, DazzlePayload::y,
				ByteBufCodecs.DOUBLE, DazzlePayload::z, DazzlePayload::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Vision Dial : le client prend l'image (fichier local « id ».png, sans interface ni discussion). */
	public record VisionPayload(String id) implements CustomPacketPayload {
		public static final Type<VisionPayload> TYPE = new Type<>(MinePiece.id("dial_vision"));
		public static final StreamCodec<FriendlyByteBuf, VisionPayload> CODEC = ByteBufCodecs.STRING_UTF8.map(VisionPayload::new, VisionPayload::id).cast();

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Ouvrir l'album du Vision Dial qui se trouve à cet endroit (DialSource). */
	public record AlbumPayload(int source) implements CustomPacketPayload {
		public static final Type<AlbumPayload> TYPE = new Type<>(MinePiece.id("dial_album"));
		public static final StreamCodec<FriendlyByteBuf, AlbumPayload> CODEC = ByteBufCodecs.VAR_INT.map(AlbumPayload::new, AlbumPayload::source).cast();

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(KeyPayload.TYPE, KeyPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(OpenMenuPayload.TYPE, OpenMenuPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(AlbumDeletePayload.TYPE, AlbumDeletePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(FxPayload.TYPE, FxPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(DazzlePayload.TYPE, DazzlePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(VisionPayload.TYPE, VisionPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(AlbumPayload.TYPE, AlbumPayload.CODEC);

		ServerPlayNetworking.registerGlobalReceiver(KeyPayload.TYPE, (payload, ctx) -> {
			ServerPlayer p = ctx.player();
			int slot = payload.slot();
			if (slot < 0 || slot >= DialGear.SLOT_COUNT || p.isSpectator()) {
				return;
			}
			DialSource src = DialSource.ofSlot(slot);
			if (payload.down()) {
				if (DialGear.slots(p).get(slot).isEmpty()) {
					p.sendSystemMessage(Component.translatable("message.minepiece.dial.slot_empty", slot + 1), true);
					return;
				}
				DialRuntime.press(p, src, p.isShiftKeyDown());
			} else {
				DialRuntime.releaseHold(p, src);
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(OpenMenuPayload.TYPE, (payload, ctx) -> openMenu(ctx.player()));
		ServerPlayNetworking.registerGlobalReceiver(AlbumDeletePayload.TYPE, (payload, ctx) -> {
			ServerPlayer p = ctx.player();
			ItemStack s = DialSource.byId(payload.source()).stack(p);
			if (Dials.type(s) != DialType.VISION) {
				return;
			}
			DialRecords.Vision v = s.getOrDefault(DialComponents.VISION, DialRecords.Vision.EMPTY);
			s.set(DialComponents.VISION, v.without(payload.index()));
			Dials.changed(p, DialSource.byId(payload.source()));
		});
	}

	public static void openMenu(ServerPlayer p) {
		p.openMenu(new SimpleMenuProvider((id, inv, player) -> new DialGearMenu(id, inv, player), Component.translatable("gui.minepiece.dial.title")));
	}

	/** Envoie un effet à tous les joueurs proches (le lanceur compris). */
	public static void fx(ServerLevel level, int kind, ServerPlayer who, DialType dial, Vec3 at, Vec3 dir, float power) {
		FxPayload payload = new FxPayload(kind, who == null ? -1 : who.getId(), dial == null ? -1 : dial.ordinal(), at.x, at.y, at.z,
				(float) dir.x, (float) dir.y, (float) dir.z, power);
		for (ServerPlayer p : level.players()) {
			if (p.position().distanceToSqr(at) <= FX_RANGE * FX_RANGE) {
				ServerPlayNetworking.send(p, payload);
			}
		}
	}
}
