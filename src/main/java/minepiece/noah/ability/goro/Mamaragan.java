package minepiece.noah.ability.goro;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

import minepiece.noah.ability.zushi.ZushiFx;
import minepiece.noah.ability.zushi.ZushiTerrain;
import minepiece.noah.particle.ModParticles;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Goro Goro no Mi, technique 3 (touche C) : Mamaragan.
 * Le bras levé, Ener appelle un immense nuage d'orage au-dessus de lui ; l'électricité s'y accumule, puis une véritable
 * pluie d'éclairs s'abat sur TOUTE la zone sous le nuage pendant quelques secondes : les impacts sont répartis
 * régulièrement sur tout le disque (aucun coin épargné), certains visent les ennemis présents, et de fins éclairs
 * tombent entre les impacts. Chaque impact fait des dégâts, un souffle et un petit cratère.
 * L'orage reste là où il a été appelé : le lanceur peut bouger pendant qu'il frappe. Il ne frappe jamais son lanceur.
 * Réglages : config/minepiece-goro.json (mamaragan*).
 */
final class Mamaragan {
	private static final List<Storm> ACTIVE = new ArrayList<>();

	private Mamaragan() {}

	private static final class Storm {
		final ServerLevel level;
		final UUID owner;
		final Vec3 center;
		final GoroFx.Storm cloud;
		/** Points d'impact répartis sur toute la zone (dans un ordre mélangé). */
		final List<double[]> spots = new ArrayList<>();
		int done;
		int age;

		Storm(ServerLevel level, ServerPlayer p, GoroConfig cfg) {
			this.level = level;
			this.owner = p.getUUID();
			this.center = p.position();
			double maxY = level.getMaxY() - 8.0;
			this.cloud = GoroFx.storm(level, new Vec3(center.x, Math.min(maxY, center.y + 34), center.z), cfg.mamaraganCloudWidth,
					14, cfg.mamaraganPrepareTicks);
			// spirale de Vogel légèrement bousculée : des points espacés régulièrement sur tout le disque
			RandomSource r = level.getRandom();
			int n = cfg.mamaraganStrikes;
			double golden = Math.PI * (3.0 - Math.sqrt(5.0));
			for (int i = 0; i < n; i++) {
				double d = Math.sqrt((i + 0.5) / n) * cfg.mamaraganRadius;
				double a = i * golden + (r.nextDouble() - 0.5) * 0.5;
				d = Math.max(0.0, Math.min(cfg.mamaraganRadius, d + (r.nextDouble() - 0.5) * cfg.mamaraganRadius / Math.sqrt(n)));
				spots.add(new double[] {center.x + Math.cos(a) * d, center.z + Math.sin(a) * d});
			}
			Collections.shuffle(spots, new java.util.Random(r.nextLong()));
		}
	}

	static boolean cast(ServerPlayer p, ServerLevel level) {
		GoroConfig cfg = GoroConfig.get();
		ACTIVE.add(new Storm(level, p, cfg));
		GoroPose.set(p, GoroPose.ARM_UP);
		level.playSound(null, p.blockPosition(), SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 3.0F, 0.5F);
		level.playSound(null, p.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.5F, 0.6F);
		return true;
	}

	static void tick(MinecraftServer server) {
		GoroConfig cfg = GoroConfig.get();
		for (Iterator<Storm> it = ACTIVE.iterator(); it.hasNext();) {
			Storm s = it.next();
			s.age++;
			ServerPlayer p = server.getPlayerList().getPlayer(s.owner);
			if (p != null && (p.level() != s.level || !p.isAlive())) {
				p = null;
			}
			RandomSource r = s.level.getRandom();
			int prep = cfg.mamaraganPrepareTicks;
			if (s.age <= prep) {
				prepare(s, p, r, s.age / (double) prep);
				continue;
			}
			if (p != null && s.age == prep + 12 && GoroPose.pose(p) == GoroPose.ARM_UP) {
				GoroPose.clear(p);
			}
			int t = s.age - prep;
			int total = s.spots.size();
			// impacts répartis sur la durée (souvent deux ou trois dans le même tick)
			int due = Math.min(total, (int) Math.ceil(t * total / (double) Math.max(1, cfg.mamaraganDurationTicks)));
			while (s.done < due) {
				strike(s, p, cfg, r, s.done);
				s.done++;
			}
			// fins éclairs sans dégâts entre les impacts : la pluie paraît continue
			for (int i = 0; t <= cfg.mamaraganDurationTicks && i < cfg.mamaraganRainPerTick; i++) {
				double a = r.nextDouble() * Math.PI * 2, d = Math.sqrt(r.nextDouble()) * cfg.mamaraganRadius;
				Vec3 g = ground(s.level, s.center.x + Math.cos(a) * d, s.center.z + Math.sin(a) * d, s.center.y);
				GoroFx.bolt(s.level, top(s, g, r), g, 0.1, 4, 1, true);
				ZushiFx.far(s.level, ModParticles.ELECTRIC_SPARK, g.x, g.y + 0.3, g.z, 6, 0.5, 0.2, 0.5, 0.2);
			}
			if (s.done >= total && t > cfg.mamaraganDurationTicks + 10) {
				s.cloud.dissipate();
				it.remove();
			}
		}
	}

	/** L'électricité s'accumule : éclairs dans le nuage, arcs entre la main levée et le nuage, grondements. */
	private static void prepare(Storm s, ServerPlayer p, RandomSource r, double k) {
		ServerLevel level = s.level;
		if (p != null) {
			Vec3 hand = GoroFx.handUp(p, true);
			GoroFx.armArcs(level, p, hand, true, 0.5 + 0.5 * k, s.age, 0.25);   // le lanceur garde la vue dégagée
			if (s.age % 5 == 0) {
				GoroFx.bolt(level, hand, s.cloud.underside(r, 0.3), 0.08, 3, 1, true);
			}
		}
		for (int i = 0; i < 2; i++) {
			if ((s.age + i) % Math.max(2, 5 - (int) (3 * k)) == 0) {
				GoroFx.bolt(level, s.cloud.underside(r, 1.0), s.cloud.underside(r, 1.0), 0.12 + 0.18 * k, 3, 2, true);
			}
		}
		if (s.age % 8 == 0) {
			Vec3 c = s.cloud.center();
			level.playSound(null, c.x, c.y, c.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, (float) (3.0 + 6.0 * k), 0.4F);
		}
	}

	private static void strike(Storm s, ServerPlayer p, GoroConfig cfg, RandomSource r, int index) {
		ServerLevel level = s.level;
		boolean aimed = false;
		Vec3 g = null;
		if (r.nextDouble() < cfg.mamaraganTargetChance) {
			LivingEntity foe = foe(s, cfg, r);
			if (foe != null) {
				g = ground(level, foe.getX(), foe.getZ(), foe.getY());
				aimed = true;
			}
		}
		if (g == null) {
			double[] spot = s.spots.get(index);
			g = ground(level, spot[0], spot[1], s.center.y);
		}
		Vec3 top = top(s, g, r);
		// éclair principal épais, puis une ou deux ramifications qui frappent à côté
		GoroFx.bolt(level, top, g, aimed ? 0.35 : 0.28, 7, 2, true);
		if (r.nextBoolean()) {
			Vec3 side = g.add((r.nextDouble() - 0.5) * 4.0, 0, (r.nextDouble() - 0.5) * 4.0);
			GoroFx.bolt(level, top.add(0, -6, 0), side, 0.08, 3, 1, true);
		}
		if (aimed || index % 4 == 0) {
			// grand impact : flash, onde de choc, blocs projetés
			GoroFx.explode(level, p, g, cfg.mamaraganBoltRadius, cfg.mamaraganDamage, cfg.mamaraganCrater, 0.3);
		} else {
			// impact léger (le reste de la pluie) : dégâts, souffle, petit cratère, étincelles
			hurt(level, p, s.owner, g, cfg);
			ZushiTerrain.crater(level, g, cfg.mamaraganCrater, p, cfg.destroyTerrain);
			ZushiFx.far(level, ModParticles.ELECTRIC_BRANCH, g.x, g.y + 0.5, g.z, 4, 0.8, 0.4, 0.8, 0.0);
		}
		ZushiFx.far(level, ModParticles.ELECTRIC_SPARK, g.x, g.y + 0.5, g.z, 18, 1.2, 0.6, 1.2, 0.35);
		if (index % 3 == 0) {
			ZushiFx.shake(level, g, 20.0, 1, 5);
		}
		level.playSound(null, g.x, g.y, g.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, 5.0F, 0.7F + r.nextFloat() * 0.4F);
		level.playSound(null, g.x, g.y, g.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.WEATHER, 2.5F, 0.9F);
	}

	/** Dégâts et souffle d'un impact léger (même règle que GoroFx.explode : moins de dégâts au bord). */
	private static void hurt(ServerLevel level, ServerPlayer p, UUID owner, Vec3 c, GoroConfig cfg) {
		double radius = cfg.mamaraganBoltRadius;
		DamageSource src = p != null ? level.damageSources().playerAttack(p) : level.damageSources().lightningBolt();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(radius, radius, radius),
				e -> e.isAlive() && !e.isSpectator() && !e.getUUID().equals(owner))) {
			double d = e.position().distanceTo(c);
			if (d > radius) {
				continue;
			}
			e.hurtServer(level, src, (float) (cfg.mamaraganDamage * (1.0 - 0.45 * d / radius) * cfg.damageMultiplier));
			Vec3 push = new Vec3(e.getX() - c.x, 0, e.getZ() - c.z);
			push = push.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : push.normalize();
			e.setDeltaMovement(e.getDeltaMovement().add(push.x * 0.5, 0.45, push.z * 0.5));
			e.needsSync = true;
			ZushiFx.send(level, ModParticles.ELECTRIC_SPARK, e.getX(), e.getY() + e.getBbHeight() * 0.5, e.getZ(), 8, 0.3, 0.5, 0.3, 0.1);
		}
	}

	/** Un ennemi au hasard dans la zone (jamais le lanceur), ou null. */
	private static LivingEntity foe(Storm s, GoroConfig cfg, RandomSource r) {
		double R = cfg.mamaraganRadius;
		AABB box = new AABB(s.center, s.center).inflate(R, 24, R);
		List<LivingEntity> foes = s.level.getEntitiesOfClass(LivingEntity.class, box,
				e -> e.isAlive() && !e.isSpectator() && !e.getUUID().equals(s.owner)
						&& Math.hypot(e.getX() - s.center.x, e.getZ() - s.center.z) <= R);
		return foes.isEmpty() ? null : foes.get(r.nextInt(foes.size()));
	}

	/** Départ d'un éclair : sous le nuage, à la verticale du point frappé (la pluie tombe droit). */
	private static Vec3 top(Storm s, Vec3 g, RandomSource r) {
		double y = s.cloud.center().y - s.cloud.width() * 0.05 + (r.nextDouble() - 0.5) * 2.0;
		return new Vec3(g.x + (r.nextDouble() - 0.5) * 3.0, y, g.z + (r.nextDouble() - 0.5) * 3.0);
	}

	private static Vec3 ground(ServerLevel level, double x, double z, double near) {
		int h = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
		// sous un toit ou dans une grotte : l'éclair frappe à hauteur de la cible
		double y = h > near + 12 ? near : h;
		return new Vec3(x, y, z);
	}

	static void cleanupAll() {
		for (Storm s : ACTIVE) {
			s.cloud.dissipate();
		}
		ACTIVE.clear();
	}
}
