package minepiece.noah.ability.yami;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.ability.zushi.ZushiDisplay;
import minepiece.noah.data.ModAttachments;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Aura de ténèbres du Yami Yami no Mi : quand le joueur utilise une technique, une fumée noire s'élève autour de son corps
 * et en colonne au-dessus de lui (comme Barbe Noire dans l'animé). Le serveur ne fait que dire JUSQU'À QUAND l'aura est
 * visible (attachement YAMI_AURA, synchronisé) ; chaque client dessine la fumée lui-même (client/yami/YamiAuraClient),
 * ce qui permet de garder la vue dégagée du lanceur à la 1re personne.
 * Les ténèbres coulent aussi du corps et s'étalent au sol : une flaque d'encre noire (modèle 3D plat animé
 * « yami_puddle ») suit le joueur sous ses pieds tant que l'aura est visible, puis se résorbe.
 */
public final class YamiAura {
	/** Le modèle « yami_puddle » fait 3 blocs de diamètre à l'échelle 1 : environ 3,3 blocs ici. */
	private static final double PUDDLE_SCALE = 1.1;
	private static final int OPEN = 8;
	private static final int CLOSE = 8;

	private static final class Puddle {
		final ServerPlayer owner;
		final ServerLevel level;
		final ZushiDisplay display;
		int age;
		int closing = -1;
		float spin;

		Puddle(ServerPlayer owner, ServerLevel level, ZushiDisplay display) {
			this.owner = owner;
			this.level = level;
			this.display = display;
		}
	}

	private static final Map<UUID, Puddle> PUDDLES = new HashMap<>();

	private YamiAura() {}

	/** Une technique part : l'aura s'allume (ou se prolonge) pour attackAuraTicks ticks. */
	static void start(ServerPlayer p) {
		YamiConfig c = YamiConfig.get();
		if (c.attackAura) {
			extend(p, c.attackAuraTicks);
		}
	}

	/** Technique en cours : l'aura reste visible au moins "ticks" ticks de plus. */
	static void keep(ServerPlayer p, int ticks) {
		if (YamiConfig.get().attackAura) {
			extend(p, ticks);
		}
	}

	private static void extend(ServerPlayer p, int ticks) {
		long now = p.level().getGameTime();
		Long end = p.getAttached(ModAttachments.YAMI_AURA);
		long want = now + ticks;
		// on ne renvoie l'état que s'il change vraiment (pas un paquet à chaque tick)
		if (end == null || end < now || want > end + 8) {
			p.setAttached(ModAttachments.YAMI_AURA, want + 8);
		}
	}

	static void clear(ServerPlayer p) {
		p.removeAttached(ModAttachments.YAMI_AURA);
		Puddle pd = PUDDLES.remove(p.getUUID());
		if (pd != null) {
			pd.display.remove();
		}
	}

	/** Chaque tick : la flaque de ténèbres apparaît sous les joueurs dont l'aura est visible, les suit, puis se résorbe. */
	static void tick(MinecraftServer server) {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			Long end = p.getAttached(ModAttachments.YAMI_AURA);
			if (end != null && end > p.level().getGameTime() && !PUDDLES.containsKey(p.getUUID())
					&& p.level() instanceof ServerLevel level && !p.isSpectator()) {
				Vec3 g = ground(level, p.position());
				ZushiDisplay d = ZushiDisplay.create(level, "yami_puddle", g.add(0, 0.025, 0), 0.0F, 0.0F, 0.02, 0.0, 1, 1.5F, false);
				PUDDLES.put(p.getUUID(), new Puddle(p, level, d));
			}
		}
		if (PUDDLES.isEmpty()) {
			return;
		}
		for (Iterator<Puddle> it = PUDDLES.values().iterator(); it.hasNext();) {
			Puddle pd = it.next();
			pd.age++;
			ServerPlayer p = pd.owner;
			Long end = p.getAttached(ModAttachments.YAMI_AURA);
			boolean alive = p.isAlive() && !p.isRemoved() && p.level() == pd.level && server.getPlayerList().getPlayer(p.getUUID()) == p;
			if (pd.closing < 0 && (!alive || end == null || end <= pd.level.getGameTime())) {
				pd.closing = 0;
				pd.display.setTransform(0, 1, 0, pd.spin, 0.02, 0.0, CLOSE);
			}
			if (pd.closing >= 0) {
				if (++pd.closing >= CLOSE || !alive) {
					pd.display.remove();
					it.remove();
				}
				continue;
			}
			// elle suit le joueur au sol et tourne lentement sur elle-même
			pd.display.move(ground(pd.level, p.position()).add(0, 0.025, 0), 0.0F, 0.0F);
			if (pd.age <= OPEN || pd.age % 10 == 0) {
				pd.spin = (pd.spin + 9.0F) % 360.0F;
				double grow = Math.min(1.0, (pd.age + 1) / (double) OPEN);
				pd.display.setTransform(0, 1, 0, pd.spin, Math.max(0.02, PUDDLE_SCALE * (1.0 - (1.0 - grow) * (1.0 - grow))), 0.0,
						pd.age <= OPEN ? 1 : 10);
			}
		}
	}

	/** Sol sous le joueur (jusqu'à 6 blocs plus bas). */
	private static Vec3 ground(ServerLevel level, Vec3 pos) {
		BlockPos bp = BlockPos.containing(pos.x, pos.y + 0.2, pos.z);
		for (int i = 0; i < 7; i++) {
			BlockPos below = bp.below(i + 1);
			var shape = level.getBlockState(below).getCollisionShape(level, below);
			if (!shape.isEmpty()) {
				return new Vec3(pos.x, below.getY() + shape.max(Direction.Axis.Y), pos.z);
			}
		}
		return pos;
	}

	static void cleanupAll() {
		for (Puddle pd : PUDDLES.values()) {
			pd.display.remove();
		}
		PUDDLES.clear();
	}
}
