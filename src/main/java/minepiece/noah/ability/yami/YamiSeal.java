package minepiece.noah.ability.yami;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.data.ModAttachments;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

/**
 * Sceau des ténèbres du Yami Yami no Mi : les ténèbres de Barbe Noire annulent les pouvoirs des autres fruits.
 * Un joueur scellé est traité exactement comme sous la Malédiction du Démon (voir DemonCurse.isSuppressed) : techniques
 * impossibles, passifs coupés, et surtout plus d'intangibilité Logia — son vrai corps peut être touché.
 * Le sceau ne retire jamais le fruit ; il s'efface seul après sa durée. Non sauvegardé (mort, déconnexion : effacé).
 */
public final class YamiSeal {
	private static final class Seal {
		long until;
		long lastTouch = Long.MIN_VALUE / 2;

		Seal(long until) {
			this.until = until;
		}
	}

	private static final Map<UUID, Seal> SEALS = new HashMap<>();

	private YamiSeal() {}

	/** Vrai si le fruit de ce joueur est actuellement scellé par les ténèbres. */
	public static boolean isSealed(UUID id) {
		Seal s = SEALS.get(id);
		return s != null && s.until > 0;
	}

	/** Secondes restantes du sceau (arrondi au-dessus), 0 si aucun. */
	public static int secondsLeft(ServerPlayer p) {
		Seal s = SEALS.get(p.getUUID());
		if (s == null || s.until <= 0) {
			return 0;
		}
		return (int) Math.max(1, (s.until - p.level().getGameTime() + 19) / 20);
	}

	/**
	 * Scelle le fruit de "target" pendant "ticks" ticks (prolonge un sceau en cours si celui-ci est plus court).
	 * Sans effet sur un joueur sans fruit, en créatif ou spectateur. Renvoie vrai si le sceau a été posé ou prolongé.
	 */
	public static boolean seal(ServerPlayer target, int ticks, ServerPlayer by) {
		if (ticks <= 0 || target == by || target.getAttached(ModAttachments.FRUIT) == null || target.isCreative()
				|| target.isSpectator() || !target.isAlive() || !(target.level() instanceof ServerLevel level)) {
			return false;
		}
		long now = level.getGameTime();
		Seal s = SEALS.get(target.getUUID());
		boolean fresh = s == null || s.until <= 0;
		if (s == null) {
			s = new Seal(0);
			SEALS.put(target.getUUID(), s);
		}
		long until = now + ticks;
		if (!fresh && s.until >= until) {
			return false;
		}
		if (fresh) {
			// les techniques en cours s'arrêtent net (les ténèbres avalent le pouvoir) ; le sceau est posé AVANT pour
			// que les techniques qui vérifient l'état pendant leur nettoyage le voient déjà
			s.until = until;
			FruitAbilities.cancelActive(target);
			target.sendSystemMessage(Component.literal("§5Les ténèbres de " + by.getName().getString()
					+ " scellent ton fruit !"), true);
			YamiFx.sealBurst(level, target);
			YamiFx.sound(level, target.position(), SoundEvents.SCULK_SHRIEKER_SHRIEK, 0.5F, 1.6F);
		}
		s.until = until;
		return true;
	}

	/**
	 * Sceau par simple contact (coup au corps à corps) : limité par touchSealRetrigger pour qu'une rafale de coups ne
	 * garde pas la cible scellée en permanence.
	 */
	static void touch(ServerPlayer target, ServerPlayer by) {
		YamiConfig c = YamiConfig.get();
		if (c.touchSealTicks <= 0) {
			return;
		}
		long now = target.level().getGameTime();
		Seal s = SEALS.get(target.getUUID());
		if (s != null && now - s.lastTouch < c.touchSealRetrigger) {
			return;
		}
		if (seal(target, c.touchSealTicks, by)) {
			SEALS.get(target.getUUID()).lastTouch = now;
		}
	}

	static void tick(MinecraftServer server) {
		if (SEALS.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Seal>> it = SEALS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Seal> e = it.next();
			Seal s = e.getValue();
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			if (p == null || !p.isAlive()) {
				it.remove();
				continue;
			}
			if (s.until <= 0) {
				// plus de sceau : on garde l'entrée tant que le délai entre deux contacts court
				if (p.level().getGameTime() - s.lastTouch > YamiConfig.get().touchSealRetrigger) {
					it.remove();
				}
				continue;
			}
			long now = p.level().getGameTime();
			if (now >= s.until) {
				s.until = 0;
				p.sendSystemMessage(Component.literal("§7Les ténèbres se dissipent : ton fruit est libéré."), true);
				if (p.level() instanceof ServerLevel level) {
					YamiFx.sound(level, p.position(), SoundEvents.AMETHYST_BLOCK_RESONATE, 0.6F, 1.4F);
				}
				continue;
			}
			if (p.level() instanceof ServerLevel level && p.tickCount % 3 == 0) {
				// chaînes de ténèbres qui s'enroulent autour du corps scellé
				YamiFx.sealAura(level, p, (int) (now % 40));
			}
			if (p.tickCount % 20 == 0) {
				p.sendSystemMessage(Component.literal("§5Fruit scellé par les ténèbres : " + secondsLeft(p) + " s"), true);
			}
		}
	}

	static void forget(UUID id) {
		SEALS.remove(id);
	}

	static void cleanupAll() {
		SEALS.clear();
	}

	/** Position du torse (effets). */
	static Vec3 chest(ServerPlayer p) {
		return p.position().add(0, p.getBbHeight() * 0.55, 0);
	}
}
