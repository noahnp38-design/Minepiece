package minepiece.noah.client.clash;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import com.mojang.blaze3d.platform.InputConstants;
import minepiece.noah.MinePiece;
import minepiece.noah.clash.ClashState;
import minepiece.noah.network.ClashInputPayload;
import minepiece.noah.network.ClashSyncPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/**
 * Côté client des clashs : reçoit l'état calculé par le serveur, gère la touche de clash (F par défaut : libre dans le
 * mod ; modifiable dans les contrôles) et n'envoie que les appuis. Fournit l'état au HUD (ClashHudRenderer), aux effets
 * d'écran (ClashClientFx) et aux animations des bras (ClashPose).
 */
public final class ClashClient {
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(MinePiece.id("clash"));
	private static KeyMapping key;

	/** Vue locale d'une session. */
	public static final class View {
		public ClashSyncPayload p;
		/** Balance lissée pour l'affichage (la barre glisse au lieu de sauter). */
		public float shown;
		/** Ticks restants d'affichage après la fin (bandeau de résultat). */
		public int endTicks = -1;
		/** Retour visuel immédiat de l'appui (aucun résultat prédit : le serveur juge). */
		public int pressFlash;
		public boolean ended;
		/** Ticks depuis le dernier paquet (une vue sans nouvelles est oubliée : joueur sorti de la zone...). */
		public int silent;

		public ClashState state() {
			return ClashState.byId(p.state());
		}

		/** Côté du joueur local (0 = A, 1 = B), -1 s'il ne participe pas. */
		public int localSide() {
			Minecraft mc = Minecraft.getInstance();
			if (mc.player == null) {
				return -1;
			}
			int id = mc.player.getId();
			return p.ownerA() == id ? 0 : p.ownerB() == id ? 1 : -1;
		}
	}

	private static final Map<Integer, View> VIEWS = new HashMap<>();

	private ClashClient() {}

	public static void init() {
		key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.minepiece.clash", InputConstants.KEY_F, CATEGORY));
		ClientPlayNetworking.registerGlobalReceiver(ClashSyncPayload.TYPE, (payload, context) -> receive(payload));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> VIEWS.clear());
		ClientTickEvents.END_CLIENT_TICK.register(ClashClient::tick);
		ClashHudRenderer.init();
		ClashClientFx.init();
	}

	private static void receive(ClashSyncPayload p) {
		View v = VIEWS.get(p.id());
		if (v == null) {
			v = new View();
			v.p = p;
			v.shown = p.balance();
			VIEWS.put(p.id(), v);
		}
		v.silent = 0;
		v.p = p;
		if (p.event() == ClashSyncPayload.EVENT_END || p.event() == ClashSyncPayload.EVENT_CANCEL) {
			v.ended = true;
			if (v.endTicks < 0) {
				v.endTicks = 50;
			}
		}
		ClashClientFx.onEvent(v, p.event());
	}

	private static void tick(Minecraft mc) {
		if (mc.player == null || mc.level == null) {
			VIEWS.clear();
			return;
		}
		View mine = mine();
		boolean qte = mine != null && mine.state() == ClashState.CLASH_QTE;
		while (key.consumeClick()) {
			if (qte) {
				ClientPlayNetworking.send(new ClashInputPayload(mine.p.id()));
				mine.pressFlash = 4;
			}
		}
		if (mine != null && !mine.ended && key.same(mc.options.keySwapOffhand)) {
			// F est aussi « échanger les mains » en vanilla : pendant le clash, la touche ne sert qu'au QTE
			while (mc.options.keySwapOffhand.consumeClick()) {
				// rien
			}
		}
		for (Iterator<View> it = VIEWS.values().iterator(); it.hasNext();) {
			View v = it.next();
			v.shown += (v.p.balance() - v.shown) * 0.35F;
			if (v.pressFlash > 0) {
				v.pressFlash--;
			}
			if (v.endTicks >= 0 && --v.endTicks < 0) {
				it.remove();
			} else if (!v.ended && ++v.silent > 200) {
				it.remove();
			}
		}
		ClashClientFx.tick(mc, mine);
	}

	/** Session du joueur local (en cours ou qui vient de finir), ou null. */
	public static View mine() {
		View best = null;
		for (View v : VIEWS.values()) {
			if (v.localSide() >= 0 && (best == null || !v.ended)) {
				best = v;
			}
		}
		return best;
	}

	/** Session active la plus proche dont le joueur n'est que spectateur (barre réduite), ou null. */
	public static View nearestWatched() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return null;
		}
		View best = null;
		double bestD = 64 * 64;
		for (View v : VIEWS.values()) {
			if (v.ended || v.localSide() >= 0 || v.state() != ClashState.CLASH_QTE) {
				continue;
			}
			double d = mc.player.distanceToSqr(v.p.cx(), v.p.cy(), v.p.cz());
			if (d < bestD) {
				bestD = d;
				best = v;
			}
		}
		return best;
	}

	/** Session active dans laquelle cette entité est un lanceur (animations), ou null. */
	public static View forEntity(int entityId) {
		for (View v : VIEWS.values()) {
			if (!v.ended && (v.p.ownerA() == entityId || v.p.ownerB() == entityId)) {
				return v;
			}
		}
		return null;
	}

	/** Touche de clash (tests en jeu). */
	public static KeyMapping key() {
		return key;
	}

	public static String keyLabel() {
		return key == null ? "F" : key.getTranslatedKeyMessage().getString();
	}
}
