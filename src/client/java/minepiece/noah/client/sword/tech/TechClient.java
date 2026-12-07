package minepiece.noah.client.sword.tech;

import java.util.HashMap;
import java.util.Map;

import minepiece.noah.sword.tech.SwordTechs;
import minepiece.noah.sword.tech.TechDef;
import minepiece.noah.sword.tech.TechNet;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/**
 * Côté client des techniques : techniques en cours sur chaque joueur visible (PlayPayload : animation et effets rejoués
 * avec les ticks du serveur), recharges du joueur local, réglages du serveur.
 */
public final class TechClient {
	private TechClient() {}

	/** Technique jouée par une entité : début (temps de jeu), graine des effets, drapeaux de Haki, direction du corps. */
	public record Active(int entity, TechDef def, TechAnim anim, long start, int entry, int seed, int flags, float yaw) {
		public float age(float partial) {
			Minecraft mc = Minecraft.getInstance();
			return mc.level == null ? 0 : (float) (mc.level.getGameTime() - this.start) + partial;
		}
	}

	/** Ticks de mélange à l'entrée de l'animation (depuis la pose précédente) et à sa sortie (vers la pose normale). */
	public static final float BLEND_IN = 3.0F, BLEND_OUT = 4.0F;

	private static final Map<Integer, Active> ACTIVE = new HashMap<>();
	/** Recharges du joueur local : fin (System.nanoTime) et durée totale (ticks). */
	private static final Map<String, long[]> COOLDOWNS = new HashMap<>();

	public static Active active(int entity) {
		Active a = ACTIVE.get(entity);
		if (a == null) return null;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.level.getGameTime() - a.start > a.def.duration() + 1) return null;
		return a;
	}

	/** Fraction de recharge restante (0 = prête) et secondes restantes. */
	public static float cooldown(String id) {
		long[] c = COOLDOWNS.get(id);
		if (c == null) return 0.0F;
		long left = c[0] - System.nanoTime();
		if (left <= 0) return 0.0F;
		return Math.min(1.0F, left / (c[1] * 50_000_000.0F));
	}

	public static float cooldownSeconds(String id) {
		long[] c = COOLDOWNS.get(id);
		return c == null ? 0.0F : Math.max(0.0F, (c[0] - System.nanoTime()) / 1.0e9F);
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(TechNet.PlayPayload.TYPE, (payload, context) -> {
			if (payload.tech().isEmpty()) {
				ACTIVE.remove(payload.entity());
				SwordFx.stop(payload.entity());
				return;
			}
			TechDef def = SwordTechs.get(payload.tech());
			if (def == null) return;
			Minecraft mc = context.client();
				// premier tick montré : 0 au lancement, le tick Iai si lancée sabres rangés, le tick de la riposte après un saut
				int entry = mc.level == null ? 0 : (int) Math.max(0L, mc.level.getGameTime() - payload.start());
				Active a = new Active(payload.entity(), def, TechAnim.get(def.anim()), payload.start(), entry, payload.seed(), payload.flags(), payload.yaw());
			ACTIVE.put(payload.entity(), a);
			SwordFx.play(a);
			TechCinematics.play(a);
		});
		ClientPlayNetworking.registerGlobalReceiver(TechNet.BladePayload.TYPE, (payload, context) -> SwordFx.blade(payload));
		ClientPlayNetworking.registerGlobalReceiver(TechNet.BladeEndPayload.TYPE, (payload, context) -> SwordFx.bladeEnd(payload));
		ClientPlayNetworking.registerGlobalReceiver(TechNet.FxPayload.TYPE, (payload, context) -> SwordFx.event(payload));
		ClientPlayNetworking.registerGlobalReceiver(TechNet.CooldownPayload.TYPE, (payload, context) ->
				COOLDOWNS.put(payload.tech(), new long[] {System.nanoTime() + payload.remaining() * 50_000_000L, Math.max(1, payload.total())}));
		ClientPlayNetworking.registerGlobalReceiver(TechNet.TuningPayload.TYPE, (payload, context) -> SwordTechs.applyTunings(payload.list()));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			ACTIVE.clear();
			COOLDOWNS.clear();
			SwordFx.clear();
		});
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.level == null) return;
			ACTIVE.values().removeIf(a -> {
				Entity e = mc.level.getEntity(a.entity());
				return e == null || mc.level.getGameTime() - a.start() > a.def().duration() + 2;
			});
		});
		SwordFx.init();
		TechHud.init();
		TechCinematics.init();
	}
}
