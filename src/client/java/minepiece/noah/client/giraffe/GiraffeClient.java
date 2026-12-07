package minepiece.noah.client.giraffe;

import minepiece.noah.ability.giraffe.GiraffeAnim;
import minepiece.noah.ability.giraffe.GiraffeState;
import minepiece.noah.client.cinematic.CinematicCamera;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.network.GiraffeFxPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * Ushi Ushi no Mi, côté client : réception des effets, cou et tête des joueurs, effets 3D (GiraffeFx) ; cinématique
 * d'Amane Dachi (GiraffeCinematic) quand le joueur local lance la technique.
 */
public final class GiraffeClient {
	/** Lancement (temps de jeu) dont la cinématique a déjà été jouée, et vrai tant qu'elle est la nôtre. */
	private static long cinematicFor = Long.MIN_VALUE;
	private static boolean ours;

	private GiraffeClient() {}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(GiraffeFxPayload.TYPE, (payload, context) -> GiraffeFx.receive(payload));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (!mc.isPaused()) {
				GiraffeFx.tick(mc);
				watchCinematic(mc);
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(GiraffeFx::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			GiraffeFx.clear();
			cinematicFor = Long.MIN_VALUE;
			ours = false;
		});
	}

	/** Lance la cinématique au début d'Amane Dachi (état synchronisé du joueur local), l'arrête si la technique est annulée. */
	private static void watchCinematic(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null) {
			ours = false;
			return;
		}
		GiraffeState gs = p.getAttached(ModAttachments.GIRAFFE);
		long now = mc.level.getGameTime();
		boolean amane = gs != null && gs.anim() == GiraffeAnim.ANIM_AMANE && gs.form() != GiraffeAnim.HUMAN;
		if (amane && gs.animStart() != cinematicFor && now - gs.animStart() >= 0 && now - gs.animStart() < 4) {
			cinematicFor = gs.animStart();
			ours = GiraffeCinematic.play(p, gs);
			return;
		}
		if (ours && !CinematicCamera.active()) {
			ours = false;
		}
		// technique annulée (changement de forme, mort...) avant son terme : on rend la caméra
		boolean same = amane && gs.animStart() == cinematicFor;
		if (ours && !same && now - cinematicFor < GiraffeAnim.AMANE_TICKS - 2) {
			GiraffeCinematic.stop();
			ours = false;
		}
	}
}
