package minepiece.noah.network;

import minepiece.noah.MinePiece;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Serveur -> clients proches : effet visuel du boss Kuro (traînées, images rémanentes, entailles, croix, onde de choc,
 * zone du Shakushi, secousse de caméra). Tout est décoratif : les dégâts sont calculés par le serveur.
 *  kind : voir les constantes ; a, b : deux points (ou un point + des paramètres, selon le type).
 */
public record KuroFxPayload(int entityId, int kind, double ax, double ay, double az, double bx, double by, double bz)
		implements CustomPacketPayload {
	public static final int TRAIL = 0;      // a -> b : déplacement éclair (images rémanentes + traînée sombre + poussière)
	public static final int SLASH = 1;      // a : centre, b : direction (balayage argenté horizontal)
	public static final int CROSS = 2;      // a : centre, b : direction (grande croix lumineuse)
	public static final int SHOCKWAVE = 3;  // a : centre, bx : rayon (onde de choc argentée)
	public static final int ZONE = 4;       // a : centre, bx : rayon (cercle d'alerte du Shakushi)
	public static final int MARK = 5;       // a : point qui va être frappé (indice)
	public static final int SHAKE = 6;      // bx : intensité, by : durée (secousse de caméra, joueurs proches)
	public static final int GHOST = 7;      // a : position, bx : orientation (silhouette immobile du Shakushi)

	public static final Type<KuroFxPayload> TYPE = new Type<>(MinePiece.id("kuro_fx"));
	public static final StreamCodec<FriendlyByteBuf, KuroFxPayload> CODEC = CustomPacketPayload.codec(KuroFxPayload::write, KuroFxPayload::read);

	private static KuroFxPayload read(FriendlyByteBuf buf) {
		return new KuroFxPayload(buf.readVarInt(), buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
				buf.readDouble(), buf.readDouble(), buf.readDouble());
	}

	private void write(FriendlyByteBuf buf) {
		buf.writeVarInt(entityId);
		buf.writeVarInt(kind);
		buf.writeDouble(ax);
		buf.writeDouble(ay);
		buf.writeDouble(az);
		buf.writeDouble(bx);
		buf.writeDouble(by);
		buf.writeDouble(bz);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
