package minepiece.noah.sword.tech;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.phys.Vec3;

/**
 * Comportements spéciaux des techniques, choisis par la fiche ("behavior": "nom"). Une technique qui n'a besoin que de
 * déplacements, coups et lames d'air n'en a pas. Pour une nouvelle mécanique : écrire un TechBehavior et l'enregistrer
 * ici avec {@link #register}.
 */
public final class TechBehaviors {
	private TechBehaviors() {}

	public interface TechBehavior {
		default void start(TechRunner.Run run) {}

		default void tick(TechRunner.Run run, int t) {}

		/** Le lanceur va prendre des dégâts pendant la technique : false = coup annulé. */
		default boolean hurt(TechRunner.Run run, DamageSource source, float amount) {
			return true;
		}

		/** Multiplicateur de dégâts contre cette cible. */
		default float multiplier(TechRunner.Run run, LivingEntity target) {
			return 1.0F;
		}

		default void end(TechRunner.Run run) {}
	}

	private static final Map<String, TechBehavior> ALL = new HashMap<>();
	private static final TechBehavior NONE = new TechBehavior() {};

	public static void register(String name, TechBehavior b) {
		ALL.put(name, b);
	}

	static TechBehavior get(String name) {
		return name == null || name.isEmpty() ? NONE : ALL.getOrDefault(name, NONE);
	}

	static void init() {
		register("counter", new Counter());
		register("foxfire", new Foxfire());
		register("self_burn", new TechBehavior() {
			@Override
			public void end(TechRunner.Run run) {
				// Yaki Oni Giri : les flammes des sabres brûlent aussi le lanceur (défaut connu de la technique)
				if (!run.player.fireImmune()) run.player.igniteForSeconds(2.0F);
			}
		});
	}

	/**
	 * Contre du samouraï : garde (extra.window ticks) ; le premier coup reçu est annulé, le lanceur glisse derrière
	 * l'agresseur et la riposte Iai part tout de suite (le reste de la chronologie de la technique est sauté jusqu'au
	 * tick extra.riposte). Sans coup reçu, la garde retombe.
	 */
	static final class Counter implements TechBehavior {
		@Override
		public boolean hurt(TechRunner.Run run, DamageSource source, float amount) {
			int window = run.def.extra().has("window") ? run.def.extra().get("window").getAsInt() : 24;
			int riposte = run.def.extra().has("riposte") ? run.def.extra().get("riposte").getAsInt() : 26;
			int t = run.age();
			if (run.flag("countered") || t > window) return true;
			run.setFlag("countered");
			ServerPlayer p = run.player;
			ServerLevel level = (ServerLevel) p.level();
			Vec3 from = source.getEntity() != null ? source.getEntity().position() : p.position().add(run.look.scale(2));
			// glisse derrière l'agresseur et le regarde
			if (source.getEntity() instanceof LivingEntity attacker && attacker.distanceTo(p) < 8) {
				Vec3 behind = attacker.position().add(attacker.position().subtract(p.position()).multiply(1, 0, 1).normalize().scale(1.6));
				if (level.noCollision(p, p.getBoundingBox().move(behind.subtract(p.position())))) {
					p.teleportTo(behind.x, behind.y, behind.z);
				}
				Vec3 d = attacker.position().subtract(p.position());
				float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
				p.setYRot(yaw);
				p.setYHeadRot(yaw);
				run.look = TechHits.flat(yaw);
			}
			TechNet.fx(level, "parry", p.getEyePosition().add(run.look.scale(0.6)), from.subtract(p.position()).normalize(), 1.0F, run.flags);
			level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvent.createVariableRangeEvent(minepiece.noah.MinePiece.id("sword_tech.clang")), SoundSource.PLAYERS, 0.9F, 1.0F);
			run.jumpTo(riposte);
			return false;
		}

		@Override
		public void tick(TechRunner.Run run, int t) {
			int window = run.def.extra().has("window") ? run.def.extra().get("window").getAsInt() : 24;
			// pas de coup reçu pendant la garde : la technique s'arrête (pas de riposte dans le vide)
			if (t == window + 1 && !run.flag("countered")) run.finishNow();
		}
	}

	/** Homura Saki : tranche les flammes devant (feu éteint), dégâts accrus contre les cibles en feu ou ignifugées. */
	static final class Foxfire implements TechBehavior {
		@Override
		public void tick(TechRunner.Run run, int t) {
			if (run.def.impacts().length == 0 || t != run.def.impacts()[0]) return;
			ServerLevel level = (ServerLevel) run.player.level();
			BlockPos c = run.player.blockPosition();
			int r = (int) Math.ceil(run.def.range());
			for (BlockPos bp : BlockPos.betweenClosed(c.offset(-r, -1, -r), c.offset(r, 2, r))) {
				Vec3 d = Vec3.atCenterOf(bp).subtract(run.player.position());
				if (d.length() > run.def.range() || d.normalize().dot(run.look) < 0.3) continue;
				if (level.getBlockState(bp).getBlock() instanceof BaseFireBlock) {
					level.removeBlock(bp, false);
					TechNet.fx(level, "flame_cut", Vec3.atCenterOf(bp), run.look, 0.8F, run.flags);
				}
			}
		}

		@Override
		public float multiplier(TechRunner.Run run, LivingEntity target) {
			if (target.isOnFire() || target.fireImmune()) {
				target.clearFire();
				return 1.5F;
			}
			return 1.0F;
		}
	}
}
