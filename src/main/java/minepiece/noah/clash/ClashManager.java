package minepiece.noah.clash;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.network.ClashSyncPayload;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Chef d'orchestre des clashs (serveur uniquement). Les attaques compatibles s'enregistrent au lancement
 * ({@link #register}) ; chaque tick, APRÈS le déplacement de toutes les attaques :
 *  1. les attaques terminées sont oubliées ;
 *  2. chaque session avance (COLLISION → CLASH_QTE → RESOLUTION → FINISHED), avec ses vérifications (déconnexion, mort,
 *     changement de dimension, spectateur, attaque disparue) ;
 *  3. une attaque tierce qui entre dans une confrontation est absorbée (pas de deuxième clash, pas de double explosion) ;
 *  4. les nouvelles collisions sont détectées (balayage continu) et ouvrent une session.
 * Le client n'envoie que ses appuis ({@link #handleInput}) : tout le reste est décidé ici.
 */
public final class ClashManager {
	private static final List<ClashAttack> ATTACKS = new ArrayList<>();
	private static final Map<ClashAttack, Vec3> PREVIOUS = new IdentityHashMap<>();
	private static final Map<ClashAttack, ClashSession> IN_SESSION = new IdentityHashMap<>();
	private static final List<ClashSession> SESSIONS = new ArrayList<>();

	private ClashManager() {}

	public static void init() {
		ClashProfiles.init();
		ClashConfig.load();
		ClashCommands.init();
		// enregistré APRÈS les ticks des fruits (FruitAbilities.init est appelé avant) : les attaques ont déjà bougé
		ServerTickEvents.END_SERVER_TICK.register(ClashManager::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> cleanupAll());
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> onLeave(handler.getPlayer().getUUID()));
	}

	/** À appeler quand une attaque compatible est LANCÉE (elle vole). Sans effet si les clashs sont désactivés. */
	public static void register(ClashAttack attack) {
		if (attack == null || !ClashConfig.get().enabled || ATTACKS.contains(attack)) {
			return;
		}
		ATTACKS.add(attack);
	}

	/** Le lanceur est-il en plein clash ? (les fruits peuvent s'en servir pour bloquer une autre attaque) */
	public static boolean isInClash(UUID owner) {
		for (ClashSession s : SESSIONS) {
			if (s.active() && s.involves(owner)) {
				return true;
			}
		}
		return false;
	}

	/** Appui sur la touche de clash reçu d'un client. Le serveur date l'appui lui-même. */
	public static void handleInput(ServerPlayer player, int sessionId) {
		for (ClashSession s : SESSIONS) {
			if (s.id != sessionId || s.state != ClashState.CLASH_QTE || s.qte == null) {
				continue;
			}
			int side = s.sideOf(player.getUUID());
			if (side < 0 || player.isSpectator() || !player.isAlive()) {
				return;   // un spectateur ou un tiers ne peut pas jouer
			}
			double latencyTicks = player.connection.latency() / 50.0;
			s.qte.press(side, player.level().getGameTime(), latencyTicks);
			sync(s, ClashSyncPayload.EVENT_PRESS);
			return;
		}
	}

	// ------------------------------------------------------------------ tick

	private static void tick(MinecraftServer server) {
		ClashTerrain.tick();
		if (ATTACKS.isEmpty() && SESSIONS.isEmpty()) {
			return;
		}
		ClashConfig cfg = ClashConfig.get();
		ATTACKS.removeIf(a -> {
			if (a.isRemoved()) {
				PREVIOUS.remove(a);
				return !IN_SESSION.containsKey(a);
			}
			return false;
		});

		for (Iterator<ClashSession> it = SESSIONS.iterator(); it.hasNext();) {
			ClashSession s = it.next();
			ClashResultHandler.tick(s);
			if (!s.active()) {
				ClashVFXController.end(s);
				sync(s, s.state == ClashState.CANCELLED ? ClashSyncPayload.EVENT_CANCEL : ClashSyncPayload.EVENT_END);
				for (ClashAttack a : s.attacks) {
					IN_SESSION.remove(a);
				}
				it.remove();
			}
		}

		// attaques libres
		List<ClashAttack> free = new ArrayList<>();
		for (ClashAttack a : ATTACKS) {
			if (!IN_SESSION.containsKey(a) && !a.isRemoved() && a.isClashable()) {
				free.add(a);
			}
		}

		// attaque tierce qui entre dans une confrontation : absorbée par l'instabilité
		for (ClashSession s : SESSIONS) {
			if (s.state != ClashState.COLLISION && s.state != ClashState.CLASH_QTE) {
				continue;
			}
			for (Iterator<ClashAttack> it = free.iterator(); it.hasNext();) {
				ClashAttack a = it.next();
				if (a.level() != s.level) {
					continue;
				}
				double reach = a.radius() + s.fusedR * 1.4;
				if (a.position().distanceToSqr(s.contact) <= reach * reach) {
					s.extraEnergy += a.power();
					ClashVFXController.thirdAbsorbed(s, a);
					a.clashBegin();
					a.clashAbsorbed();
					it.remove();
				}
			}
		}

		// nouvelles collisions
		if (free.size() >= 2 && SESSIONS.size() < cfg.maxSessions) {
			Set<UUID> busy = new HashSet<>();
			for (ClashSession s : SESSIONS) {
				busy.add(s.owners[0]);
				busy.add(s.owners[1]);
			}
			for (ClashCollisionDetector.Hit hit : ClashCollisionDetector.detect(free, PREVIOUS, busy)) {
				if (SESSIONS.size() >= cfg.maxSessions) {
					break;
				}
				start(hit);
			}
		}

		for (ClashAttack a : ATTACKS) {
			if (!a.isRemoved()) {
				PREVIOUS.put(a, a.position());
			}
		}
	}

	private static void start(ClashCollisionDetector.Hit hit) {
		long now = hit.a().level().getGameTime();
		ClashSession s = new ClashSession(hit, now);
		hit.a().clashBegin();
		hit.b().clashBegin();
		IN_SESSION.put(hit.a(), s);
		IN_SESSION.put(hit.b(), s);
		SESSIONS.add(s);
		s.layout(now, 0.0);
		s.hold(now);
		ClashVFXController.impact(s);
		sync(s, ClashSyncPayload.EVENT_IMPACT);
	}

	/** Déconnexion : la session du joueur est réglée tout de suite (forfait). */
	private static void onLeave(UUID player) {
		for (ClashSession s : SESSIONS) {
			if (s.active() && s.involves(player)) {
				ClashResultHandler.forfeit(s, s.sideOf(player));
			}
		}
	}

	/** Annule tous les clashs (commande /clash annuler) : les attaques se dispersent sans exploser. */
	public static int cancelAll() {
		int n = 0;
		for (ClashSession s : SESSIONS) {
			if (s.active()) {
				ClashResultHandler.cancel(s);
				n++;
			}
		}
		return n;
	}

	public static int sessionCount() {
		return SESSIONS.size();
	}

	public static void cleanupAll() {
		for (ClashSession s : SESSIONS) {
			if (s.active()) {
				ClashResultHandler.cancel(s);
			}
		}
		for (ClashSession s : SESSIONS) {
			ClashVFXController.end(s);
		}
		SESSIONS.clear();
		ATTACKS.clear();
		PREVIOUS.clear();
		IN_SESSION.clear();
		ClashTerrain.cleanupAll();
	}

	// ------------------------------------------------------------------ réseau

	/** Envoie l'état du clash : toujours aux deux participants (HUD), et aux joueurs proches (effets, animations). */
	static void sync(ClashSession s, int event) {
		ClashSyncPayload payload = ClashSyncPayload.of(s, event);
		double range = ClashConfig.get().syncRange;
		for (ServerPlayer p : s.level.players()) {
			boolean participant = s.involves(p.getUUID());
			if (participant || p.position().distanceToSqr(s.contact) <= range * range) {
				ServerPlayNetworking.send(p, payload);
			}
		}
		// un participant dans un autre monde (changement de dimension en cours) reçoit quand même la fin
		if (event == ClashSyncPayload.EVENT_END || event == ClashSyncPayload.EVENT_CANCEL) {
			for (int i = 0; i < 2; i++) {
				ServerPlayer p = s.level.getServer().getPlayerList().getPlayer(s.owners[i]);
				if (p != null && p.level() != s.level) {
					ServerPlayNetworking.send(p, payload);
				}
			}
		}
	}

	/** Lanceur côté i (peut être null). */
	static LivingEntity owner(ClashSession s, int i) {
		return s.attacks[i].owner();
	}
}
