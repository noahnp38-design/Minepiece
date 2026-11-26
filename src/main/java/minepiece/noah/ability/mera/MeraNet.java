package minepiece.noah.ability.mera;

import minepiece.noah.network.MeraFxPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Envoi des effets 3D du Mera aux joueurs proches (rendus côté client par client/mera/MeraFx). */
final class MeraNet {
	private static int nextId = 1;

	private MeraNet() {}

	static int newId() {
		int id = nextId++;
		if (nextId > 1_000_000_000) {
			nextId = 1;
		}
		return id;
	}

	/** Envoie l'effet aux joueurs du monde à moins de range * fxRange blocs. */
	static void send(ServerLevel level, double rangeMul, int kind, int id, Vec3 pos, Vec3 v, double a, double b, int owner, int ticks) {
		MeraFxPayload p = new MeraFxPayload(kind, id, pos.x, pos.y, pos.z, (float) v.x, (float) v.y, (float) v.z, (float) a, (float) b,
				owner, ticks);
		double r = MeraConfig.get().fxRange * rangeMul;
		for (ServerPlayer pl : level.players()) {
			if (pl.distanceToSqr(pos) <= r * r) {
				ServerPlayNetworking.send(pl, p);
			}
		}
	}
}
