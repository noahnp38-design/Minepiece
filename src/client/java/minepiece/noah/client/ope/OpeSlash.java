package minepiece.noah.client.ope;

import java.util.ArrayList;
import java.util.List;

import minepiece.noah.ability.ope.OpeAbilities;
import minepiece.noah.ability.ope.OpeSlice;
import minepiece.noah.ability.ope.OpeState;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.network.OpeSlicePayload;
import minepiece.noah.stats.StatSystem;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Découpe de l'Ope Ope no Mi, côté client (passif, aucune touche) : avec une épée en main, dans sa ROOM, on maintient le clic
 * gauche et on déplace le regard pour tracer la coupe (une direction notée par tick, aperçu en bleu par OpeFx) ; au
 * relâchement, le tracé part au serveur (OpeAbilities.slice), qui coupe tout ce qui est dessus. Un simple clic (regard
 * presque immobile) ne coupe rien : c'est un coup d'épée normal. Pendant le tracé, le jeu ne casse pas de bloc.
 */
final class OpeSlash {
	/** Pas de l'aperçu le long du tracé (radians). */
	private static final double PREVIEW_STEP = Math.toRadians(1.2);
	/** Écart de regard minimal pour noter une nouvelle direction. */
	private static final double SAMPLE_MIN = Math.toRadians(0.4);

	private static boolean tracing;
	private static long start;
	private static long lastCut = -1000L;
	private static final List<Vec3> DIRS = new ArrayList<>();
	/** Bout de la coupe pour chaque rayon du tracé déjà noté (recalculé à chaque tick). */
	private static List<Vec3> preview = List.of();

	private OpeSlash() {}

	/** Épée en main, Ope Ope no Mi, dans sa ROOM ouverte, aucun écran ouvert. */
	private static boolean ready(Minecraft mc, LocalPlayer p) {
		if (mc.level == null || mc.gui.screen() != null || p.isSpectator() || !p.isAlive()
				|| p.getAttached(ModAttachments.FRUIT) != DevilFruit.OPE_OPE_NO_MI || !StatSystem.isSword(p.getMainHandItem())) {
			return false;
		}
		OpeState s = OpeAbilities.state(p);
		return s.open() && s.contains(p.position(), mc.level.getGameTime());
	}

	/** ClientPreAttackCallback : true = le jeu ne frappe pas et ne casse pas de bloc (le tracé est en cours). */
	static boolean onAttack(Minecraft mc, LocalPlayer p, int clicks) {
		if (!ready(mc, p)) {
			stop();
			return false;
		}
		long now = mc.level.getGameTime();
		if (now < lastCut) {
			lastCut = -1000L;   // autre monde, temps remis à zéro
		}
		if (tracing) {
			return true;
		}
		if (now - lastCut < OpeSlice.COOLDOWN) {
			return false;   // recharge : coup d'épée normal
		}
		tracing = true;
		start = now;
		DIRS.clear();
		DIRS.add(p.getLookAngle());
		update(mc, p);
		// sur une créature à portée, le coup d'épée normal part aussi au moment du clic
		return !(clicks > 0 && mc.hitResult instanceof EntityHitResult);
	}

	/** Chaque tick : note le regard ; au relâchement (ou au bout de OpeSlice.MAX_TRACE_TICKS), la coupe part. */
	static void tick(Minecraft mc) {
		if (!tracing) {
			return;
		}
		LocalPlayer p = mc.player;
		if (p == null || !ready(mc, p)) {
			stop();
			return;
		}
		Vec3 look = p.getLookAngle();
		if (OpeSlice.angle(DIRS.getLast(), look) > SAMPLE_MIN && DIRS.size() < OpeSlice.MAX_SAMPLES) {
			DIRS.add(look);
		}
		update(mc, p);
		long now = mc.level.getGameTime();
		if (!mc.options.keyAttack.isDown() || DIRS.size() >= OpeSlice.MAX_SAMPLES || now - start >= OpeSlice.MAX_TRACE_TICKS) {
			fire(p, now);
		}
	}

	private static void fire(LocalPlayer p, long now) {
		List<Vec3> dirs = List.copyOf(DIRS);
		stop();
		if (dirs.size() >= 2 && OpeSlice.sweep(dirs) >= OpeSlice.MIN_SWEEP) {
			ClientPlayNetworking.send(new OpeSlicePayload(dirs));
			lastCut = now;
			p.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);   // le serveur le montre aux autres joueurs
		}
	}

	private static void stop() {
		tracing = false;
		DIRS.clear();
		preview = List.of();
	}

	static void clear() {
		stop();
		lastCut = -1000L;
	}

	static boolean tracing() {
		return tracing;
	}

	/** Bouts de la coupe le long du tracé noté (mêmes règles que le serveur : OpeSlice.march). */
	private static void update(Minecraft mc, LocalPlayer p) {
		preview = ends(mc, p, p.getEyePosition(), OpeSlice.densify(DIRS, PREVIEW_STEP, 600));
	}

	private static List<Vec3> ends(Minecraft mc, LocalPlayer p, Vec3 eye, List<Vec3> rays) {
		OpeState s = OpeAbilities.state(p);
		long now = mc.level.getGameTime();
		List<Vec3> out = new ArrayList<>(rays.size());
		for (Vec3 d : rays) {
			double max = OpeSlice.exit(s, eye, d, now);
			double t = max < 0.3 ? 0.0 : OpeSlice.march(mc.level, eye, d, max, pos -> {});
			out.add(eye.add(d.scale(t)));
		}
		return out;
	}

	/** Aperçu à dessiner : le tracé noté, prolongé jusqu'au regard de cette image (pour suivre la souris sans retard). */
	static List<Vec3> preview(Minecraft mc, float partial) {
		LocalPlayer p = mc.player;
		if (!tracing || p == null || mc.level == null || DIRS.isEmpty()) {
			return List.of();
		}
		List<Vec3> out = new ArrayList<>(preview);
		Vec3 live = p.getViewVector(partial);
		if (OpeSlice.angle(DIRS.getLast(), live) > 1.0E-3) {
			List<Vec3> tail = OpeSlice.densify(List.of(DIRS.getLast(), live), PREVIEW_STEP, 120);
			out.addAll(ends(mc, p, p.getEyePosition(partial), tail.subList(1, tail.size())));
		}
		return out;
	}
}
