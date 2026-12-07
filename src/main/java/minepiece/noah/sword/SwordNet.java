package minepiece.noah.sword;

import minepiece.noah.MinePiece;
import minepiece.noah.network.WadoCooldownPayload;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;

/** Paquets de l'épéiste : le client n'envoie que des demandes, le serveur vérifie tout (SwordGear). */
public final class SwordNet {
	private SwordNet() {}

	public static final int TOGGLE_DRAW = 0;
	public static final int OPEN_MENU = 1;

	/** Client -> serveur : touche G (dégainer / rengainer) ou ouverture de la fenêtre d'équipement. */
	public record ActionPayload(int action) implements CustomPacketPayload {
		public static final Type<ActionPayload> TYPE = new Type<>(MinePiece.id("sword_action"));
		public static final StreamCodec<RegistryFriendlyByteBuf, ActionPayload> CODEC =
				ByteBufCodecs.VAR_INT.map(ActionPayload::new, ActionPayload::action).cast();

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	static void init() {
		PayloadTypeRegistry.serverboundPlay().register(ActionPayload.TYPE, ActionPayload.CODEC);
		// recharges des techniques de la Wado Ichimonji (WadoHud)
		PayloadTypeRegistry.clientboundPlay().register(WadoCooldownPayload.TYPE, WadoCooldownPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(ActionPayload.TYPE, (payload, context) -> {
			ServerPlayer p = context.player();
			switch (payload.action()) {
				case TOGGLE_DRAW -> SwordGear.toggle(p);
				case OPEN_MENU -> openMenu(p);
				default -> {
				}
			}
		});
	}

	public static void openMenu(ServerPlayer p) {
		p.openMenu(new SimpleMenuProvider((id, inv, player) -> new SwordGearMenu(id, inv, player),
				Component.literal("Sabres")));
	}
}
