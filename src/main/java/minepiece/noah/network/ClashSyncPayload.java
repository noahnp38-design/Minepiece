package minepiece.noah.network;

import minepiece.noah.MinePiece;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Serveur -> client : état d'un clash (HUD du QTE pour les deux participants, effets d'écran et animations des bras pour
 * tous les joueurs proches). Le client n'en déduit QUE l'affichage : rien de ce qu'il calcule n'est renvoyé au serveur.
 *
 * @param id         identifiant de la session
 * @param state      ClashState (ordinal)
 * @param event      EVENT_* (impact, début du QTE, appui jugé, résolution, fin, annulation)
 * @param ownerA     identifiant réseau de l'entité du lanceur A (-1 si inconnu), idem B
 * @param profileA   identifiant du profil d'attaque A ("goro:raigo"), idem B
 * @param qteStart   début / fin du QTE (game time), 0 avant le QTE
 * @param beats      instants des temps, en ticks depuis qteStart
 * @param balance    -1 (B domine) .. +1 (A domine)
 * @param judgeA     dernier jugement de A (ClashQTEHandler.JUDGE_*), judgeTickA = quand, comboA = série
 * @param result     -1 en cours, 0 victoire de A, 1 victoire de B, 2 égalité
 */
public record ClashSyncPayload(int id, int state, int event, int ownerA, int ownerB, String profileA, String profileB,
		long qteStart, long qteEnd, int[] beats, float balance, double cx, double cy, double cz,
		int judgeA, long judgeTickA, int comboA, int judgeB, long judgeTickB, int comboB, int result,
		float radiusA, float radiusB, float perfectWindow, float goodWindow) implements CustomPacketPayload {
	public static final int EVENT_NONE = 0;
	public static final int EVENT_IMPACT = 1;
	public static final int EVENT_QTE = 2;
	public static final int EVENT_PRESS = 3;
	public static final int EVENT_RESOLVE = 4;
	public static final int EVENT_END = 5;
	public static final int EVENT_CANCEL = 6;
	/** Explosion d égalité (flash et secousse côté client). */
	public static final int EVENT_EXPLODE = 7;
	/** Le vainqueur repart avec ses bonus. */
	public static final int EVENT_RELEASE = 8;

	private static final int MAX_BEATS = 64;

	public static final Type<ClashSyncPayload> TYPE = new Type<>(MinePiece.id("clash_sync"));
	public static final StreamCodec<FriendlyByteBuf, ClashSyncPayload> CODEC =
			CustomPacketPayload.codec(ClashSyncPayload::write, ClashSyncPayload::read);

	/** Construit le paquet depuis une session (serveur). */
	public static ClashSyncPayload of(minepiece.noah.clash.ClashSession s, int event) {
		return minepiece.noah.clash.ClashNet.payload(s, event);
	}

	private static ClashSyncPayload read(FriendlyByteBuf buf) {
		int id = buf.readVarInt();
		int state = buf.readByte();
		int event = buf.readByte();
		int oa = buf.readVarInt();
		int ob = buf.readVarInt();
		String pa = buf.readUtf(64);
		String pb = buf.readUtf(64);
		long qs = buf.readVarLong();
		long qe = buf.readVarLong();
		int n = Math.min(MAX_BEATS, buf.readVarInt());
		int[] beats = new int[n];
		for (int i = 0; i < n; i++) {
			beats[i] = buf.readVarInt();
		}
		float balance = buf.readFloat();
		double cx = buf.readDouble(), cy = buf.readDouble(), cz = buf.readDouble();
		int ja = buf.readByte();
		long jta = buf.readVarLong();
		int ca = buf.readVarInt();
		int jb = buf.readByte();
		long jtb = buf.readVarLong();
		int cb = buf.readVarInt();
		int result = buf.readByte();
		float ra = buf.readFloat(), rb = buf.readFloat();
		float pw = buf.readFloat(), gw = buf.readFloat();
		return new ClashSyncPayload(id, state, event, oa, ob, pa, pb, qs, qe, beats, balance, cx, cy, cz, ja, jta, ca, jb, jtb, cb,
				result, ra, rb, pw, gw);
	}

	private void write(FriendlyByteBuf buf) {
		buf.writeVarInt(id);
		buf.writeByte(state);
		buf.writeByte(event);
		buf.writeVarInt(ownerA);
		buf.writeVarInt(ownerB);
		buf.writeUtf(profileA == null ? "" : profileA, 64);
		buf.writeUtf(profileB == null ? "" : profileB, 64);
		buf.writeVarLong(qteStart);
		buf.writeVarLong(qteEnd);
		int n = beats == null ? 0 : Math.min(MAX_BEATS, beats.length);
		buf.writeVarInt(n);
		for (int i = 0; i < n; i++) {
			buf.writeVarInt(beats[i]);
		}
		buf.writeFloat(balance);
		buf.writeDouble(cx);
		buf.writeDouble(cy);
		buf.writeDouble(cz);
		buf.writeByte(judgeA);
		buf.writeVarLong(Math.max(0L, judgeTickA));
		buf.writeVarInt(comboA);
		buf.writeByte(judgeB);
		buf.writeVarLong(Math.max(0L, judgeTickB));
		buf.writeVarInt(comboB);
		buf.writeByte(result);
		buf.writeFloat(radiusA);
		buf.writeFloat(radiusB);
		buf.writeFloat(perfectWindow);
		buf.writeFloat(goodWindow);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
