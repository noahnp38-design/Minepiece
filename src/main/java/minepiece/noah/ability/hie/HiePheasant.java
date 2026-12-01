package minepiece.noah.ability.hie;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.data.DevilFruit;
import minepiece.noah.network.HieFxPayload;
import minepiece.noah.particle.ModParticles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * C — Pheasant Beak, attaque MAINTENUE :
 * - touche maintenue : le bras droit gèle (ICE_ARM) et un faisan de glace géant se forme au bout de la main (ailes
 *   déployées, longue queue), puis GROSSIT tant que la touche est maintenue ;
 * - touche relâchée (ou charge maximale) : le faisan fonce dans la direction du regard et suit la cible visée en battant
 *   des ailes ;
 * - impact (créature, terrain ou portée) : le faisan explose en glace — dégâts, la créature touchée de plein fouet est prise
 *   dans la glace, les autres sont gelées et repoussées — puis une vague de gel au sol hérissée de pics (voir
 *   {@link HieIceAge#freezeArea}) dont la taille dépend de la charge. La recharge démarre à l'envol.
 * Le serveur envoie l'état de l'oiseau à chaque tick (HieFxPayload.PHEASANT) ; le client dessine le faisan 3D (client/hie).
 */
final class HiePheasant {
	// ---- charge
	private static final int MIN_CHARGE = 12;   // l'oiseau doit au moins être formé (0,6 s)
	private static final int MAX_CHARGE = 64;   // 3,2 s : l'oiseau part tout seul
	private static final int FORM_START = 2;
	// ---- taille (1 = 3 blocs d'envergure, HieTimes.C_SPAN)
	private static final double MIN_SCALE = 1.3, MAX_SCALE = 3.8;
	// ---- vol
	private static final double SPEED_SMALL = 1.7, SPEED_BIG = 1.25;
	private static final double RANGE = 58.0;
	private static final double HOMING = 0.16;
	// ---- impact (petite charge -> charge max)
	private static final double DAMAGE_MIN = 14.0, DAMAGE_MAX = 26.0;
	private static final double SPLASH_MIN = 6.0, SPLASH_MAX = 12.0;
	private static final double SPLASH_R_MIN = 4.0, SPLASH_R_MAX = 8.0;
	private static final int FREEZE_R_MIN = 7, FREEZE_R_MAX = 18;
	private static final float ZONE_DAMAGE = 3.0F;
	private static final int ENCASE_TICKS = 60, SLOW_TICKS = 200;

	private static final List<Cast> CASTS = new ArrayList<>();

	private HiePheasant() {}

	private static final class Cast {
		final ServerLevel level;
		final ServerPlayer owner;
		final int id;
		final Set<UUID> hit = new HashSet<>();
		Vec3 pos;
		Vec3 dir;
		UUID target;
		double travelled = 0.0;
		int age = 0;
		boolean released = false;
		int launchAge = -1;
		boolean exploded = false;
		double charge = 0.0;
		double scale = 0.05;

		Cast(ServerLevel level, ServerPlayer player) {
			this.level = level;
			this.owner = player;
			this.id = HieAbilities.nextId();
			this.dir = player.getLookAngle();
			this.pos = HieAbilities.hand(player);
		}

		boolean charging() {
			return launchAge < 0;
		}

		double hitRadius() {
			return 0.9 * scale;
		}
	}

	// ------------------------------------------------------------------ touche

	static boolean start(ServerPlayer player, ServerLevel level) {
		for (Cast c : CASTS) {
			if (c.owner == player && c.charging()) {
				return false;
			}
		}
		CASTS.add(new Cast(level, player));
		HieArm.freeze(player);
		HieAbilities.sound(level, player.position(), SoundEvents.POWDER_SNOW_PLACE, 1.2F, 0.6F);
		HieAbilities.sound(level, player.position(), SoundEvents.AMETHYST_BLOCK_RESONATE, 1.0F, 1.4F);
		return true;
	}

	/** Touche relâchée : l'oiseau part (dès qu'il a fini de se former si on relâche très tôt). */
	static void release(ServerPlayer player) {
		for (Cast c : CASTS) {
			if (c.owner == player && c.charging()) {
				c.released = true;
			}
		}
	}

	/** Annule la charge d'un joueur (mort, déconnexion). Un oiseau déjà lancé termine son vol. */
	static void forget(ServerPlayer player) {
		for (Iterator<Cast> it = CASTS.iterator(); it.hasNext();) {
			Cast c = it.next();
			if (c.owner == player && c.charging()) {
				// l'oiseau qui se formait se brise
				HieAbilities.send(c.level, HieFxPayload.SHARDS, c.id, c.pos, c.dir, c.scale, 0, player.getId(), -1, 20);
				HieAbilities.send(c.level, HieFxPayload.PHEASANT, c.id, c.pos, c.dir, 0, 0, player.getId(), -1, -1);
				it.remove();
			}
		}
	}

	static void cleanupAll() {
		CASTS.clear();
	}

	// ------------------------------------------------------------------ tick

	static void tick(MinecraftServer server) {
		for (Iterator<Cast> it = CASTS.iterator(); it.hasNext();) {
			Cast c = it.next();
			c.age++;
			boolean keep;
			if (c.charging()) {
				if (!HieAbilities.active(c.owner, c.level)) {
					HieArm.thaw(c.owner, 0);
					HieAbilities.send(c.level, HieFxPayload.SHARDS, c.id, c.pos, c.dir, c.scale, 0, c.owner.getId(), -1, 20);
					HieAbilities.send(c.level, HieFxPayload.PHEASANT, c.id, c.pos, c.dir, 0, 0, c.owner.getId(), -1, -1);
					keep = false;
				} else {
					charge(c);
					if ((c.released && c.age >= MIN_CHARGE) || c.age >= MAX_CHARGE) {
						launch(c);
					}
					keep = true;
				}
			} else {
				keep = fly(c);
			}
			if (!keep) {
				it.remove();
			}
		}
	}

	private static void state(Cast c, int flying) {
		HieAbilities.send(c.level, HieFxPayload.PHEASANT, c.id, c.pos, c.dir, c.scale, c.charge, c.owner.getId(), -1, flying);
	}

	/** Charge : le bras gèle, l'oiseau se forme puis grossit au bout de la main. */
	private static void charge(Cast c) {
		ServerLevel level = c.level;
		ServerPlayer player = c.owner;
		RandomSource rnd = level.getRandom();
		c.dir = player.getLookAngle();
		Vec3 hand = HieAbilities.hand(player);
		c.charge = Math.max(0.0, Math.min(1.0, (c.age - MIN_CHARGE) / (double) (MAX_CHARGE - MIN_CHARGE)));
		double form = Math.min(1.0, Math.max(0.0, (c.age - FORM_START) / (double) (MIN_CHARGE - FORM_START)));
		c.scale = Math.max(0.05, form < 1.0 ? MIN_SCALE * form : MIN_SCALE + (MAX_SCALE - MIN_SCALE) * c.charge);
		// plus il est grand, plus il se tient loin devant (il ne doit pas traverser le joueur)
		c.pos = hand.add(c.dir.scale(0.7 + c.scale * 1.35)).add(0, c.scale * 0.3, 0);
		state(c, 0);

		HieParticles.mistAt(level, hand, 0.25, 1);
		level.sendParticles(ModParticles.ICE_SPARKLE, hand.x, hand.y, hand.z, 2, 0.25, 0.25, 0.25, 0.01);
		// le froid est aspiré vers l'oiseau
		int pull = 3 + (int) (c.charge * 5);
		double spread = 3.0 + c.scale * 2.0;
		for (int i = 0; i < pull; i++) {
			Vec3 from = c.pos.add((rnd.nextDouble() - 0.5) * spread, (rnd.nextDouble() - 0.5) * spread * 0.6, (rnd.nextDouble() - 0.5) * spread);
			Vec3 v = c.pos.subtract(from);
			level.sendParticles(ParticleTypes.SNOWFLAKE, from.x, from.y, from.z, 0, v.x, v.y, v.z, 0.12);
		}
		if (c.age % 2 == 0) {
			level.sendParticles(ModParticles.FROST_MIST, c.pos.x, c.pos.y, c.pos.z, 2, 0.6 * c.scale, 0.3 * c.scale, 0.6 * c.scale, 0.01);
		}
		if (c.age % 5 == 0) {
			HieAbilities.sound(level, player.position(), SoundEvents.GLASS_PLACE, 0.8F, 0.6F + (float) c.charge);
		}
		if (c.age % 10 == 0 && c.age >= MIN_CHARGE) {
			player.sendSystemMessage(Component.literal("Pheasant Beak : " + (int) Math.round(c.charge * 100) + " %"), true);
			HieAbilities.sound(level, player.position(), SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 0.6F + (float) c.charge);
		}
	}

	private static void launch(Cast c) {
		ServerLevel level = c.level;
		ServerPlayer player = c.owner;
		c.launchAge = c.age;
		HieArm.thaw(player, 14);
		c.dir = player.getLookAngle();
		LivingEntity target = HieAbilities.aimTarget(player, level, 44.0, 0.95);
		c.target = target == null ? null : target.getUUID();
		c.scale = MIN_SCALE + (MAX_SCALE - MIN_SCALE) * c.charge;
		state(c, 1);
		float vol = 1.5F + (float) c.charge * 1.5F;
		HieAbilities.sound(level, player.position(), SoundEvents.BREEZE_SHOOT, vol, 0.7F - (float) c.charge * 0.2F);
		HieAbilities.sound(level, player.position(), SoundEvents.PLAYER_HURT_FREEZE, vol, 0.7F);
		HieAbilities.sound(level, player.position(), SoundEvents.PHANTOM_SWOOP, vol * 0.7F, 0.6F);
		Vec3 h = HieAbilities.hand(player);
		level.sendParticles(ModParticles.ICE_SHARD, h.x, h.y, h.z, 24, 0.4, 0.4, 0.4, 0.3);
		level.sendParticles(ParticleTypes.SNOWFLAKE, h.x, h.y, h.z, 20, 0.3, 0.3, 0.3, 0.2);
		player.sendSystemMessage(Component.literal("Pheasant Beak ! (" + (int) Math.round(c.charge * 100) + " %)"), true);
		minepiece.noah.ability.FruitAbilities.startCooldown(player, 2, DevilFruit.HIE_HIE_NO_MI.cooldownTicks(2));
	}

	/** Vol : avance, suit la cible ; @return false quand tout est terminé. */
	private static boolean fly(Cast c) {
		if (c.exploded) {
			return false;
		}
		ServerLevel level = c.level;
		if (c.target != null && level.getEntity(c.target) instanceof LivingEntity t && t.isAlive()) {
			Vec3 to = t.position().add(0, t.getBbHeight() * 0.5, 0).subtract(c.pos).normalize();
			c.dir = c.dir.scale(1.0 - HOMING).add(to.scale(HOMING)).normalize();
		}
		double speed = SPEED_SMALL + (SPEED_BIG - SPEED_SMALL) * c.charge;
		int steps = 4;
		for (int i = 0; i < steps; i++) {
			Vec3 next = c.pos.add(c.dir.scale(speed / steps));
			BlockPos bp = BlockPos.containing(next.add(c.dir.scale(c.scale * 0.6)));
			if (!level.isLoaded(bp) || !level.getBlockState(bp).getCollisionShape(level, bp).isEmpty()) {
				impact(c);
				return true;
			}
			c.pos = next;
			c.travelled += speed / steps;
			AABB box = new AABB(c.pos, c.pos).inflate(c.hitRadius());
			if (!HieAbilities.targets(c.owner, level, box).isEmpty()) {
				impact(c);
				return true;
			}
		}
		if (c.travelled >= RANGE) {
			impact(c);
			return true;
		}
		state(c, 1);
		trail(c);
		if (c.age % 6 == 0) {
			HieAbilities.sound(level, c.pos, SoundEvents.BREEZE_SHOOT, 0.8F + (float) c.charge, 1.3F);
		}
		if (c.age % 9 == 0) {
			HieAbilities.sound(level, c.pos, SoundEvents.PHANTOM_FLAP, 1.2F + (float) c.charge, 0.5F);
		}
		return true;
	}

	/** Traînée : givre et brume derrière la queue. */
	private static void trail(Cast c) {
		ServerLevel level = c.level;
		double s = c.scale;
		Vec3 back = c.pos.subtract(c.dir.scale(1.6 * s));
		level.sendParticles(ModParticles.ICE_SHARD, back.x, back.y, back.z, 2 + (int) (2 * s), 0.3 * s, 0.2 * s, 0.3 * s, 0.02);
		HieParticles.mistAt(level, back, 0.35 * s, 1 + (int) s);
		level.sendParticles(ParticleTypes.SNOWFLAKE, c.pos.x, c.pos.y, c.pos.z, 3 + (int) (2 * s), 0.8 * s, 0.3 * s, 0.8 * s, 0.02);
	}

	// ------------------------------------------------------------------ impact

	private static void impact(Cast c) {
		ServerLevel level = c.level;
		c.exploded = true;
		Vec3 p = c.pos;
		double f = c.charge;
		ServerPlayer owner = HieAbilities.active(c.owner, level) || c.owner.isAlive() ? c.owner : null;
		HieAbilities.send(level, HieFxPayload.PHEASANT_IMPACT, c.id, p, c.dir, c.scale, f, c.owner.getId(), -1, 40);

		double damage = DAMAGE_MIN + (DAMAGE_MAX - DAMAGE_MIN) * f;
		double splash = SPLASH_MIN + (SPLASH_MAX - SPLASH_MIN) * f;
		double splashR = SPLASH_R_MIN + (SPLASH_R_MAX - SPLASH_R_MIN) * f;
		for (LivingEntity e : HieAbilities.targets(owner, level, new AABB(p, p).inflate(splashR))) {
			double d = HieAbilities.center(e).distanceTo(p);
			if (d > splashR || !c.hit.add(e.getUUID())) {
				continue;
			}
			boolean direct = d <= c.hitRadius() + e.getBbWidth();
			HieAbilities.hurt(level, owner, e, owner == null ? (float) (direct ? damage : splash) : HieAbilities.damage(owner, direct ? damage : splash));
			if (!e.isAlive()) {
				continue;
			}
			if (direct) {
				HieFreeze.freeze(level, owner, e, HieAbilities.center(e).subtract(c.dir.scale(e.getBbWidth() * 0.5)), 6, ENCASE_TICKS,
						owner == null ? 6.0F : HieAbilities.damage(owner, 6.0));
			} else {
				HieAbilities.chill(e, SLOW_TICKS / 2, 2);
				HieAbilities.push(e, new Vec3(c.dir.x * (0.5 + f), 0.2, c.dir.z * (0.5 + f)));
			}
			HieParticles.entityHit(level, e, 1.0);
		}

		// grande zone gelée autour de l'impact : sol, eau, créatures, pics (même système que l'Ice Age, dégel compris)
		int freezeRadius = (int) Math.round(FREEZE_R_MIN + (FREEZE_R_MAX - FREEZE_R_MIN) * f);
		HieIceAge.freezeArea(level, owner, p, freezeRadius, ZONE_DAMAGE);

		HieParticles.mistBurst(level, p, freezeRadius, 1.5);
		int n = (int) (1.0 + f);
		double s = 1.0 + f;
		level.sendParticles(ModParticles.ICE_SHARD, p.x, p.y, p.z, 70 * n, 1.2 * s, 1.0 * s, 1.2 * s, 0.45);
		level.sendParticles(ModParticles.ICE_SPARKLE, p.x, p.y, p.z, 30 * n, 1.5 * s, 1.2 * s, 1.5 * s, 0.15);
		level.sendParticles(ParticleTypes.SNOWFLAKE, p.x, p.y, p.z, 50 * n, 1.5 * s, 1.0 * s, 1.5 * s, 0.3);
		level.sendParticles(ModParticles.FROST_MIST, p.x, p.y, p.z, 18 * n, 1.8 * s, 0.8 * s, 1.8 * s, 0.04);
		HieAbilities.sound(level, p, SoundEvents.GLASS_BREAK, 3.0F + (float) f * 2.0F, 0.5F);
		HieAbilities.sound(level, p, SoundEvents.AMETHYST_CLUSTER_BREAK, 2.5F, 0.6F);
		HieAbilities.sound(level, p, SoundEvents.PLAYER_HURT_FREEZE, 2.0F, 0.6F);
		HieAbilities.sound(level, p, SoundEvents.GENERIC_EXPLODE.value(), 1.2F + (float) f, 1.4F);
	}
}
