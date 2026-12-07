package minepiece.noah.client.neko;

import minepiece.noah.ability.neko.NekoForms;
import minepiece.noah.ability.neko.NekoState;
import minepiece.noah.network.NekoFxPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Neko Neko no Mi, modèle Léopard, côté client : couche de rendu (hybride ou léopard), mémoire de mouvement de chaque
 * joueur transformé (foulée, saut, chute, atterrissage, virages), bouffées de fumée aux métamorphoses (début de l'hybride,
 * passage de l'hybride au léopard, retour humain) et poussière sobre sous les pattes du léopard au galop. Tout se déduit
 * de l'état synchronisé (NekoState) : chacun voit les métamorphoses des autres.
 */
public final class NekoClient {
	private static final DustParticleOptions FUR = new DustParticleOptions(0xD48A2E, 1.1F);
	private static final DustParticleOptions SPOT = new DustParticleOptions(0x2A1C12, 0.9F);

	private NekoClient() {}

	@SuppressWarnings({"rawtypes", "unchecked"})
	public static void init() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, entityRenderer, helper, context) -> {
			if (entityRenderer instanceof AvatarRenderer avatarRenderer) {
				helper.register(new NekoLayer(avatarRenderer));
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (!mc.isPaused()) {
				tick(mc);
				NekoFx.tick(mc);
				NekoTail.tick(mc.level);
				NekoCinematic.watch(mc);
			}
		});
		// techniques : effets envoyés par le serveur (balles, lames, coups, onde), rendus après les entités
		ClientPlayNetworking.registerGlobalReceiver(NekoFxPayload.TYPE, (payload, context) -> NekoFx.receive(payload));
		// Rokuōgan : longue queue enroulée autour de la cible (dessinée dans le monde : visible même si le joueur est hors champ)
		LevelRenderEvents.COLLECT_SUBMITS.register(NekoTail::render);
		LevelRenderEvents.COLLECT_SUBMITS.register(NekoFx::render);
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			NekoModels.reload();
			NekoTail.reload();
			NekoCinematic.clear();
			NekoView.clear();
			NekoFx.clear();
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			NekoView.clear();
			NekoFx.clear();
			NekoTail.clear();
			NekoCinematic.clear();
		});
	}

	private static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null) {
			NekoView.clear();
			return;
		}
		long now = level.getGameTime();
		for (var m : NekoView.MOTION.values()) m.seen = false;
		for (Player p : level.players()) {
			NekoState s = p.getAttached(NekoState.TYPE);
			NekoView.Motion m = NekoView.MOTION.get(p.getId());
			if (s == null) {
				// retour humain terminé (l'état a disparu) : « pouf », le joueur réapparaît
				if (m != null && m.lastForm != NekoForms.HUMAN) puff(level, p, 0.9F);
				NekoView.MOTION.remove(p.getId());
				continue;
			}
			boolean transforming = NekoForms.transforming(s, now);
			boolean leopard = s.form() == NekoForms.LEOPARD && !transforming;
			NekoView.tick(p, now, leopard);
			m = NekoView.MOTION.get(p.getId());
			long elapsed = now - s.formStart();
			if (m.lastStart != s.formStart()) {
				// nouvelle métamorphose (ou état reçu en arrivant près du joueur : pas de fumée pour une forme déjà prise)
				boolean fresh = elapsed < 10;
				if (fresh && s.form() == NekoForms.HYBRID) puff(level, p, 1.3F);
				m.lastStart = s.formStart();
				m.swapped = false;
			}
			// hybride -> léopard : le modèle change sous une bouffée de fumée et de poils
			if (s.form() == NekoForms.LEOPARD && s.prev() != NekoForms.LEOPARD && !m.swapped && elapsed >= NekoForms.LEOPARD_SWAP_TICKS) {
				m.swapped = true;
				if (elapsed < NekoForms.LEOPARD_SWAP_TICKS + 6) swapPuff(level, p);
			}
			if (leopard) gallopDust(level, p, m);
			m.lastForm = s.form() == NekoForms.HUMAN && !transforming ? NekoForms.HUMAN : s.form() == NekoForms.HUMAN ? s.prev() : s.form();
		}
		// joueurs partis (hors de portée, déconnectés) : leur mémoire est oubliée
		NekoView.MOTION.int2ObjectEntrySet().removeIf(e -> !e.getValue().seen);
	}

	/** Bouffée de fumée et de poils autour du corps (métamorphose). */
	private static void puff(ClientLevel level, Player p, float size) {
		RandomSource r = p.getRandom();
		double h = p.getBbHeight();
		for (int i = 0; i < 26; i++) {
			double a = r.nextDouble() * Math.PI * 2, rad = 0.35 + r.nextDouble() * 0.45 * size;
			double x = p.getX() + Math.cos(a) * rad, z = p.getZ() + Math.sin(a) * rad, y = p.getY() + r.nextDouble() * h * 1.1;
			level.addParticle(ParticleTypes.POOF, x, y, z, Math.cos(a) * 0.06, 0.02 + r.nextDouble() * 0.04, Math.sin(a) * 0.06);
		}
		for (int i = 0; i < 10; i++) {
			level.addParticle(ParticleTypes.CLOUD, p.getX() + (r.nextDouble() - 0.5) * 0.8, p.getY() + r.nextDouble() * h, p.getZ() + (r.nextDouble() - 0.5) * 0.8,
					0, 0.03, 0);
		}
	}

	/** Passage de l'hybride au léopard : fumée le long du corps du grand félin, et des poils dorés et noirs qui volent. */
	private static void swapPuff(ClientLevel level, Player p) {
		RandomSource r = p.getRandom();
		float yaw = p.yBodyRot * Mth.DEG_TO_RAD;
		double fx = -Mth.sin(yaw), fz = Mth.cos(yaw);   // vers l'avant du corps
		for (int i = 0; i < 34; i++) {
			double along = -1.3 + r.nextDouble() * 2.7, side = (r.nextDouble() - 0.5) * 1.1;
			double x = p.getX() + fx * along - fz * side, z = p.getZ() + fz * along + fx * side, y = p.getY() + 0.15 + r.nextDouble() * 1.3;
			level.addParticle(ParticleTypes.POOF, x, y, z, -fz * side * 0.12, 0.02 + r.nextDouble() * 0.05, fx * side * 0.12);
		}
		for (int i = 0; i < 22; i++) {
			double along = -1.0 + r.nextDouble() * 2.2, side = (r.nextDouble() - 0.5) * 0.9;
			double x = p.getX() + fx * along - fz * side, z = p.getZ() + fz * along + fx * side, y = p.getY() + 0.3 + r.nextDouble() * 1.1;
			level.addParticle(i % 4 == 0 ? SPOT : FUR, x, y, z, (r.nextDouble() - 0.5) * 0.2, 0.05 + r.nextDouble() * 0.1, (r.nextDouble() - 0.5) * 0.2);
		}
	}

	/** Galop : à chaque poussée des pattes arrière (et plus légèrement des pattes avant), un peu de terre soulevée. */
	private static void gallopDust(ClientLevel level, Player p, NekoView.Motion m) {
		if (!p.onGround() || m.sprint < 0.6F || m.speed < 0.22F || p.isInWater()) return;
		if (Math.floor(m.phaseO - 0.32F) != Math.floor(m.phase - 0.32F)) dust(level, p, -0.75, 3);
		if (Math.floor(m.phaseO - 0.70F) != Math.floor(m.phase - 0.70F)) dust(level, p, 0.8, 2);
	}

	private static void dust(ClientLevel level, Player p, double along, int n) {
		RandomSource r = p.getRandom();
		float yaw = p.yBodyRot * Mth.DEG_TO_RAD;
		double fx = -Mth.sin(yaw), fz = Mth.cos(yaw);
		double cx = p.getX() + fx * along, cz = p.getZ() + fz * along;
		BlockState below = level.getBlockState(BlockPos.containing(cx, p.getY() - 0.2, cz));
		if (below.isAir() || below.getRenderShape() == RenderShape.INVISIBLE) return;
		BlockParticleOption opt = new BlockParticleOption(ParticleTypes.BLOCK, below);
		for (int i = 0; i < n; i++) {
			double side = (r.nextDouble() - 0.5) * 0.8;
			level.addParticle(opt, cx - fz * side, p.getY() + 0.1, cz + fx * side, -fx * 0.15 + (r.nextDouble() - 0.5) * 0.06, 0.12 + r.nextDouble() * 0.08,
					-fz * 0.15 + (r.nextDouble() - 0.5) * 0.06);
		}
	}
}
