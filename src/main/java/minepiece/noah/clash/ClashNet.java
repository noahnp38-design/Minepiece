package minepiece.noah.clash;

import minepiece.noah.network.ClashInputPayload;
import minepiece.noah.network.ClashSyncPayload;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

/** Réseau des clashs : enregistrement des paquets (des deux côtés) et construction de l'état envoyé aux clients. */
public final class ClashNet {
	private ClashNet() {}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(ClashSyncPayload.TYPE, ClashSyncPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ClashInputPayload.TYPE, ClashInputPayload.CODEC);
		// le client n'envoie que "j'ai appuyé" ; tout est revérifié et daté côté serveur
		ServerPlayNetworking.registerGlobalReceiver(ClashInputPayload.TYPE,
				(payload, context) -> ClashManager.handleInput(context.player(), payload.session()));
	}

	public static ClashSyncPayload payload(ClashSession s, int event) {
		ClashQTEHandler q = s.qte;
		int[] beats;
		if (q == null) {
			beats = new int[0];
		} else {
			beats = new int[q.beats.length];
			for (int i = 0; i < beats.length; i++) {
				beats[i] = (int) (q.beats[i] - q.start);
			}
		}
		s.sentBalance = s.balance();
		return new ClashSyncPayload(s.id, s.state.ordinal(), event, s.ownerNetIds[0], s.ownerNetIds[1],
				s.attacks[0].profile().id, s.attacks[1].profile().id,
				q == null ? 0L : q.start, q == null ? 0L : q.end, beats, (float) s.balance(),
				s.contact.x, s.contact.y, s.contact.z,
				q == null ? 0 : q.lastJudge(0), q == null ? 0L : q.lastJudgeTick(0), q == null ? 0 : q.combo(0),
				q == null ? 0 : q.lastJudge(1), q == null ? 0L : q.lastJudgeTick(1), q == null ? 0 : q.combo(1),
				s.result, (float) (s.radii[0] * s.scales[0]), (float) (s.radii[1] * s.scales[1]),
				(float) (ClashConfig.get().perfectWindowTicks / ClashConfig.get().difficulty),
				(float) (ClashConfig.get().goodWindowTicks / ClashConfig.get().difficulty));
	}
}
