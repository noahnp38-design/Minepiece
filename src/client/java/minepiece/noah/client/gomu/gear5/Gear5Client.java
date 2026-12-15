package minepiece.noah.client.gomu.gear5;

import java.util.ArrayList;
import java.util.List;

import minepiece.noah.ability.gomu.gear5.Gear5;
import minepiece.noah.ability.gomu.gear5.Gear5Config;
import minepiece.noah.ability.gomu.gear5.Gear5EventPayload;
import minepiece.noah.ability.gomu.gear5.Gear5State;
import minepiece.noah.ability.gomu.gear5.Gear5Timeline;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Gear 5, côté client : reçoit les événements du serveur (ondes, impacts, réactions, mouvements des autres joueurs, tests),
 * met à jour chaque tick les corps (Gear5Body), la mise en scène (Gear5Stage), la locomotion (Gear5Steps), le terrain
 * élastique (ElasticTerrain), les effets (Gear5Fx), la caméra et l'interface ; dessine le terrain et les effets dans le
 * monde. Tout est effacé à la déconnexion, au changement de monde ou de dimension, et à la mort du joueur local.
 */
public final class Gear5Client {
	private Gear5Client() {}

	private static ClientLevel lastLevel;
	private static float lastMuffle = 1.0F;
	private static boolean wasDead;

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(Gear5EventPayload.TYPE, (payload, context) -> receive(payload));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (!mc.isPaused()) {
				tick(mc);
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(ctx -> {
			ElasticTerrain.render(ctx);
			Gear5Fx.render(ctx);
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clearAll());
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, entityRenderer, helper, context) -> {
			if (entityRenderer instanceof AvatarRenderer avatarRenderer) {
				helper.register(new Gear5Layer(avatarRenderer));
			}
		});
		Gear5Hud.init();
	}

	static void clearAll() {
		ElasticTerrain.clear();
		Gear5Body.clear();
		Gear5Fx.clear();
		Gear5Stage.clear();
		Gear5Steps.clear();
		Gear5Camera.clear();
		Gear5Hud.clear();
		Gear5FirstPerson.clear();
		if (lastMuffle != 1.0F) {
			lastMuffle = 1.0F;
			refreshVolumes();
		}
	}

	private static void tick(Minecraft mc) {
		if (mc.level != lastLevel) {
			// nouveau monde ou nouvelle dimension : plus rien de l'ancien
			clearAll();
			lastLevel = mc.level;
		}
		if (mc.level == null || mc.player == null) {
			return;
		}
		boolean dead = mc.player.isDeadOrDying();
		if (dead && !wasDead) {
			clearAll();
		}
		wasDead = dead;
		if (mc.isPaused() || !mc.level.tickRateManager().runsNormally()) {
			// jeu en pause ou monde figé (/tick freeze) : ressorts, vapeur et ondes s'arrêtent avec les entités
			return;
		}
		long now = mc.level.getGameTime();
		List<Vec3[]> anchors = new ArrayList<>();
		double range = 160.0;
		for (Player p : mc.level.players()) {
			Gear5State s = Gear5Stage.stateOf(p);
			if (s.phase() == Gear5Timeline.NONE || p.distanceToSqr(mc.player) > range * range || p.isRemoved()) {
				continue;
			}
			Gear5Body.tick(p, s, now);
			Gear5Stage.tick(p, s, now);
			Gear5Fx.tickPlayer(p, s, now);
			if (s.phase() != Gear5Timeline.EXHAUSTED) {
				anchors.add(new Vec3[] {p.position(), new Vec3(p.getX() - p.xo, 0.0, p.getZ() - p.zo)});
			}
		}
		Gear5Steps.tickLocal(mc.player, Gear5.state(mc.player), now);
		ElasticTerrain.tick(anchors);
		Gear5Fx.tick(mc, now);
		Gear5Camera.tick(mc);
		Gear5Hud.tick();
		Gear5Stage.tickTests(mc, now);
		Gear5Body.prune(now);
		float m = Gear5Stage.muffle();
		if (Math.abs(m - lastMuffle) > 0.03F || (m == 1.0F && lastMuffle != 1.0F)) {
			lastMuffle = m;
			refreshVolumes();
		}
	}

	/** Volume des autres sons pendant l'éveil (sons étouffés) ; nos propres sons (joueurs) restent nets. */
	public static float muffle(SoundSource source) {
		if (lastMuffle >= 1.0F || source == SoundSource.MASTER || source == SoundSource.PLAYERS || source == SoundSource.UI) {
			return 1.0F;
		}
		return lastMuffle;
	}

	private static void refreshVolumes() {
		Minecraft mc = Minecraft.getInstance();
		for (SoundSource s : SoundSource.values()) {
			if (s != SoundSource.MASTER && s != SoundSource.PLAYERS) {
				mc.getSoundManager().refreshCategoryVolume(s);
			}
		}
	}

	/** Les pas lointains ne creusent pas le sol (niveau de détail). */
	static boolean detailed(Entity e) {
		Minecraft mc = Minecraft.getInstance();
		double d = Gear5Config.get().detailDistance;
		return mc.player != null && (e == mc.player || mc.player.distanceToSqr(e) <= d * d);
	}

	private static void receive(Gear5EventPayload e) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) {
			return;
		}
		Entity ent = mc.level.getEntity(e.entity());
		Player p = ent instanceof Player pl ? pl : null;
		long now = mc.level.getGameTime();
		switch (e.kind()) {
			case Gear5EventPayload.WAVE -> {
				double delay = Math.max(0, e.start() - now);
				int sub = (int) e.c();
				if (sub == Gear5EventPayload.WAVE_BOWL) {
					ElasticTerrain.bowl(e.x(), e.y(), e.z(), e.a(), Math.abs(e.b()), delay);
				} else if (sub == Gear5EventPayload.WAVE_RING) {
					ElasticTerrain.ring(e.x(), e.y(), e.z(), e.a(), e.b(), 12.0F, 14.0F, 2.8F, delay);
				} else {
					ElasticTerrain.press(e.x(), e.y(), e.z(), e.a(), Math.abs(e.b()), 0.1F, 0.2F, 0.6F);
				}
			}
			case Gear5EventPayload.IMPACT -> {
				if (p != null) {
					Gear5Fx.impact(p, e);
				} else {
					ElasticTerrain.bowl(e.x(), e.y(), e.z(), Math.min(25.0F, e.a()), 0.6F, 0.0);
				}
			}
			case Gear5EventPayload.HIT_REACT -> {
				if (p != null) {
					Gear5Body.hit(p, new Vec3(e.x(), e.y(), e.z()), e.b(), (int) e.a());
					if (p == mc.player) {
						Gear5Camera.hit(e.b());
					}
				}
			}
			case Gear5EventPayload.COMBO -> {
				if (p != null) {
					Gear5Body.combo(p, (int) e.a(), now);
					Gear5Fx.combo(p, (int) e.a(), new Vec3(e.x(), e.y(), e.z()));
				}
			}
			case Gear5EventPayload.SHIELD -> {
				if (p != null) {
					Gear5Fx.shield(p, e);
				}
			}
			case Gear5EventPayload.SHIELD_CATCH -> {
				if (p != null) {
					Gear5Fx.shieldCatch(p, e);
				}
			}
			case Gear5EventPayload.TARGET -> {
				if (p != null) {
					Gear5Fx.target(p, e);
				}
			}
			case Gear5EventPayload.MOVE -> {
				if (p != null && p != mc.player) {
					Gear5Steps.move(p, e);
				}
			}
			case Gear5EventPayload.TEST_ANIM -> {
				if (p != null) {
					Gear5Stage.testEvent(e, p);
				}
			}
			default -> {
			}
		}
	}
}
