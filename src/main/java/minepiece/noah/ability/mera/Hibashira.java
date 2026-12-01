package minepiece.noah.ability.mera;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.ability.zushi.ZushiFx;
import minepiece.noah.network.MeraFxPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * X — Hibashira : Ace concentre ses flammes autour de ses bras puis libère une gigantesque colonne de feu qui jaillit du
 * sol au point visé. Trois temps : APPARITION (explosion de flammes au sol), DÉPLOIEMENT (le pilier monte violemment à sa
 * hauteur maximale), DISSIPATION (les flammes se fragmentent et s'élèvent). Zone de contrôle : dégâts réguliers,
 * projection vers le haut au premier contact, cibles enflammées. La zone de collision suit la forme du modèle : un
 * cylindre plus large à la base, qui monte avec le pilier.
 */
final class Hibashira {
	/** Durées partagées avec le rendu client (MeraFx.Pillar). */
	static final int BURST = 5;
	static final int RISE = 12;
	static final int FADE = 22;

	private static final List<Pillar> PILLARS = new ArrayList<>();

	private Hibashira() {}

	private static final class Pillar {
		final ServerLevel level;
		final UUID owner;
		final ServerPlayer ownerPlayer;
		final Vec3 base;
		final double radius;
		final double height;
		final int duration;
		final Set<UUID> launched = new HashSet<>();
		int age;

		Pillar(ServerLevel level, ServerPlayer owner, Vec3 base, double radius, double height, int duration) {
			this.level = level;
			this.owner = owner.getUUID();
			this.ownerPlayer = owner;
			this.base = base;
			this.radius = radius;
			this.height = height;
			this.duration = duration;
		}

		/** Hauteur actuelle de la colonne. */
		double h() {
			if (age < BURST) {
				return height * 0.08 * age / BURST;
			}
			double k = Math.min(1.0, (age - BURST) / (double) RISE);
			return height * (0.08 + 0.92 * (1 - (1 - k) * (1 - k)));
		}

		/** Rayon de la tornade à la hauteur y (entonnoir : étroit au sol, large en haut ; jamais moins de 0,8 rayon pour toucher au sol). */
		double r(double y) {
			double u = Math.min(1.0, Math.max(0.0, y / height));
			return radius * Math.max(0.8, 0.5 + 0.95 * Math.pow(u, 1.25));
		}
	}

	/** Pendant la concentration : chaleur au sol et petites flammes autour du lanceur (le reste est rendu côté client). */
	static void windup(ServerPlayer p, ServerLevel level, int age) {
		if (age == MeraPose.PILLAR_RELEASE - 6) {
			level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1.4F, 0.5F);
		}
	}

	/** Le pilier jaillit au sol, là où le joueur regarde (ou devant lui). */
	static void erupt(ServerPlayer p, ServerLevel level) {
		MeraConfig cfg = MeraConfig.get();
		Vec3 aim = MeraAbilities.aim(p, cfg.hibashiraRange);
		BlockPos ap = BlockPos.containing(aim);
		double gy = aim.y;
		if (level.isLoaded(ap)) {
			int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, ap.getX(), ap.getZ());
			// le sol sous le point visé (pas le sommet d'une falaise lointaine)
			if (Math.abs(top - aim.y) < 6) {
				gy = top;
			}
		}
		Vec3 base = new Vec3(aim.x, gy, aim.z);
		Pillar pl = new Pillar(level, p, base, cfg.hibashiraRadius, cfg.hibashiraHeight, cfg.hibashiraDuration);
		PILLARS.add(pl);
		MeraNet.send(level, 1.3, MeraFxPayload.PILLAR, MeraNet.newId(), base, Vec3.ZERO, pl.radius, pl.height, p.getId(), pl.duration);
		level.playSound(null, base.x, base.y, base.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 3.0F, 0.6F);
		level.playSound(null, base.x, base.y, base.z, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 4.0F, 0.4F);
		ZushiFx.shake(level, base, 30, 3, 14);
		MeraTerrain.ignite(level, base, pl.radius * 1.6, (int) (pl.radius * 4), p);
	}

	static void tick(MinecraftServer server) {
		MeraConfig cfg = MeraConfig.get();
		for (Iterator<Pillar> it = PILLARS.iterator(); it.hasNext();) {
			Pillar pl = it.next();
			pl.age++;
			if (pl.age >= pl.duration) {
				it.remove();
				continue;
			}
			boolean damaging = pl.age >= BURST - 1 && pl.age < pl.duration - FADE / 2;
			double h = pl.h();
			if (damaging && cfg.hibashiraPull > 0) {
				pull(pl, h, cfg.hibashiraPull);
			}
			if (damaging) {
				AABB box = new AABB(pl.base.x - pl.radius * 1.3, pl.base.y - 1, pl.base.z - pl.radius * 1.3,
						pl.base.x + pl.radius * 1.3, pl.base.y + h, pl.base.z + pl.radius * 1.3);
				for (LivingEntity e : pl.level.getEntitiesOfClass(LivingEntity.class, box, e -> MeraAbilities.target(e, pl.owner))) {
					double y = e.getY() - pl.base.y;
					double dx = e.getX() - pl.base.x, dz = e.getZ() - pl.base.z;
					if (y < -1 || y > h || dx * dx + dz * dz > pl.r(Math.max(0, y)) * pl.r(Math.max(0, y))) {
						continue;
					}
					if (pl.launched.add(e.getUUID())) {
						// premier contact : projeté vers le ciel par le souffle
						e.setDeltaMovement(e.getDeltaMovement().multiply(0.3, 0, 0.3).add(0, cfg.hibashiraLaunch, 0));
						e.needsSync = true;
						MeraAbilities.hurt(pl.level, pl.owner, e, cfg.hibashiraDamage * 1.5, MeraConfig.get().burnSeconds);
					} else if (pl.age % 5 == 0) {
						MeraAbilities.hurt(pl.level, pl.owner, e, cfg.hibashiraDamage, MeraConfig.get().burnSeconds);
						// les flammes ascendantes portent encore un peu
						e.setDeltaMovement(e.getDeltaMovement().add(0, 0.18, 0));
						e.needsSync = true;
					}
				}
			}
			if (pl.age % 6 == 0) {
				pl.level.playSound(null, pl.base.x, pl.base.y + h * 0.3, pl.base.z, SoundEvents.BLAZE_BURN, SoundSource.PLAYERS, 3.0F, 0.45F);
			}
			if (pl.age == pl.duration - FADE) {
				pl.level.playSound(null, pl.base.x, pl.base.y, pl.base.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 2.0F, 0.5F);
			}
		}
	}

	/**
	 * La tornade aspire l'air : les créatures autour (jusqu'à 4,5 rayons) sont tirées vers la colonne et entraînées dans sa
	 * rotation (plus fort près d'elle) ; une fois dedans, la colonne les projette (tick).
	 */
	private static void pull(Pillar pl, double h, double strength) {
		double reach = pl.radius * 4.5;
		AABB box = new AABB(pl.base.x - reach, pl.base.y - 1, pl.base.z - reach, pl.base.x + reach, pl.base.y + Math.max(3.0, h), pl.base.z + reach);
		for (LivingEntity e : pl.level.getEntitiesOfClass(LivingEntity.class, box, e -> MeraAbilities.target(e, pl.owner))) {
			if (e instanceof net.minecraft.world.entity.player.Player pp && (pp.isCreative() || pp.isSpectator())) {
				continue;
			}
			double dx = pl.base.x - e.getX(), dz = pl.base.z - e.getZ();
			double d = Math.sqrt(dx * dx + dz * dz);
			double inner = pl.r(Math.max(0.0, e.getY() - pl.base.y));
			if (d < inner * 0.9 || d > reach || d < 1.0E-3) {
				continue;
			}
			double k = strength * (1.0 - (d - inner) / Math.max(0.5, reach - inner));
			Vec3 in = new Vec3(dx / d, 0, dz / d);
			Vec3 tan = new Vec3(-in.z, 0, in.x);
			e.setDeltaMovement(e.getDeltaMovement().add(in.scale(k)).add(tan.scale(-k * 0.6)).add(0, k * 0.15, 0));
			e.needsSync = true;
		}
	}

	static void cleanupAll() {
		PILLARS.clear();
	}
}
