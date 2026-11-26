package minepiece.noah.network;

import minepiece.noah.MinePiece;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Serveur -> clients proches : effet ponctuel du Gura Gura no Mi (fissures dans l'air, onde de choc, fissures du sol,
 * explosion de la sphère...). Le client fabrique tout l'effet (motif identique pour tous grâce à seed) : aucune entité.
 *
 *  kind : voir minepiece.noah.client.gura.GuraFx ; x, y, z : position ; dx, dy, dz : direction (normale du plan des
 *  fissures, axe de l'onde) ; scale : taille ; seed : graine du motif.
 */
public record GuraFxPayload(int kind, double x, double y, double z, float dx, float dy, float dz, float scale, int seed)
		implements CustomPacketPayload {
	public static final Type<GuraFxPayload> TYPE = new Type<>(MinePiece.id("gura_fx"));

	// Types d'effets
	public static final int SPHERE_BURST = 1;   // la sphère de vibrations éclate
	public static final int SHOCK_RING = 2;     // anneaux d'onde de choc (axe = direction)
	public static final int AIR_CRACK = 3;      // l'air se brise comme une vitre (plan perpendiculaire à la direction)
	public static final int GROUND_CRACK = 4;   // fissures ramifiées à la surface du terrain, débris soulevés
	public static final int SHOCK_TRAVEL = 5;   // onde qui file droit devant (Fracture de l'air)
	public static final int SHOCK_DOME = 6;     // onde à 360° (anneaux et coque translucides)
	public static final int SPLASH = 7;         // éclaboussures et écume (impact d'une vague)
	public static final int SKY_CRACK = 8;      // immense fracture dans le ciel (Cataclysme)
	public static final int SHAKE = 9;          // secousse de caméra seulement (scale = intensité, seed = durée)
	public static final int MINI_SHOCK = 10;    // petite onde du passif
	public static final int GROUND_LINE = 11;   // fissures droit devant (direction = sens de l'onde, scale = longueur)

	public static final StreamCodec<RegistryFriendlyByteBuf, GuraFxPayload> CODEC = new StreamCodec<>() {
		@Override
		public GuraFxPayload decode(RegistryFriendlyByteBuf buf) {
			return new GuraFxPayload(buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
					buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readInt());
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, GuraFxPayload p) {
			buf.writeVarInt(p.kind());
			buf.writeDouble(p.x());
			buf.writeDouble(p.y());
			buf.writeDouble(p.z());
			buf.writeFloat(p.dx());
			buf.writeFloat(p.dy());
			buf.writeFloat(p.dz());
			buf.writeFloat(p.scale());
			buf.writeInt(p.seed());
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
