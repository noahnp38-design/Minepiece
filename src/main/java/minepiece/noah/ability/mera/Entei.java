package minepiece.noah.ability.mera;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.clash.ClashBonus;
import minepiece.noah.clash.ClashConfig;
import minepiece.noah.clash.ClashManager;
import minepiece.noah.clash.ClashProfile;
import minepiece.noah.clash.ClashProfiles;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * V — Dai Enkai : Entei : maintenir = charger, relâcher = tirer. Le soleil (FireballVisual, dessiné côté client par
 * client/mera/EnteiSun : plasma, cœur blanc, couronne de flammes ; spirale de feu au sol et flammes qui montent jusqu'à
 * la main pendant la charge) grossit au-dessus du joueur, main droite levée ; relâchée trop tôt,
 * elle est annulée sans recharge. Le projectile et l'explosion (FireExplosion : dégâts de zone, onde, brasier, blocs
 * détruits étalés sur plusieurs ticks) sont ceux d'origine.
 *
 * Seul ajout : la compatibilité avec les clashs (ClashAttack), pour affronter un Raigo du Goro Goro no Mi.
 */
final class Entei {
	/** Charge en cours par joueur. */
	private static final class Charge {
		final long start;
		boolean held = true;
		FireballVisual visual;

		Charge(long start) {
			this.start = start;
		}
	}

	private static final Map<UUID, Charge> CHARGES = new HashMap<>();

	private Entei() {}

	static boolean charging(UUID player) {
		return CHARGES.containsKey(player);
	}

	static boolean start(ServerPlayer p, ServerLevel level) {
		if (CHARGES.containsKey(p.getUUID())) {
			return false;
		}
		CHARGES.put(p.getUUID(), new Charge(level.getGameTime()));
		return true;
	}

	static void release(ServerPlayer p) {
		Charge c = CHARGES.get(p.getUUID());
		if (c != null) {
			c.held = false;
		}
	}

	static void cancelCharge(UUID player) {
		Charge c = CHARGES.remove(player);
		if (c != null && c.visual != null) {
			c.visual.remove();
		}
	}

	/** Main droite levée pendant la charge (synchronisé aux clients ; ne change rien si l'état est déjà bon). */
	private static void setRaisedHand(ServerPlayer player, boolean raised) {
		if (Boolean.TRUE.equals(player.getAttached(ModAttachments.RAISE_HAND)) != raised) {
			player.setAttached(ModAttachments.RAISE_HAND, raised);
		}
	}

	static void tick(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Charge>> it = CHARGES.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Charge> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Charge c = e.getValue();
			if (player == null || !player.isAlive() || player.isSpectator()
					|| player.getAttached(ModAttachments.FRUIT) != DevilFruit.MERA_MERA_NO_MI
					|| !(player.level() instanceof ServerLevel level)) {
				if (c.visual != null) {
					c.visual.remove();
				}
				if (player != null) {
					setRaisedHand(player, false);
				}
				it.remove();
				continue;
			}
			boolean keep = tickCharge(player, level, c);
			setRaisedHand(player, keep && c.held);
			if (!keep) {
				if (c.visual != null) {
					c.visual.remove();
				}
				it.remove();
			}
		}
	}

	/** Logique d'origine (MeraAbilities.tickEntei du commit « 1.0 »). */
	private static boolean tickCharge(ServerPlayer player, ServerLevel level, Charge cast) {
		MeraConfig cfg = MeraConfig.get();
		int age = (int) (level.getGameTime() - cast.start);
		int charge = Math.min(age, cfg.enteiMaxChargeTicks);
		double t = charge / (double) cfg.enteiMaxChargeTicks;
		double radius = Mth.lerp(t, cfg.enteiMinRadius, cfg.enteiMaxRadius);

		// La sphère 3D fait ~2,4 x le rayon de large (rayon visuel ~1,2 x) : on la monte pour qu'elle ne rentre pas dans la tête.
		Vec3 ball = player.position().add(0, player.getBbHeight() + 1.0 + radius * 1.35, 0);
		BlockPos ballPos = BlockPos.containing(ball);
		if (!level.getBlockState(ballPos).getCollisionShape(level, ballPos).isEmpty()) {
			ball = player.getEyePosition().add(0, 0.5, 0); // plafond au-dessus de la tête : la boule reste près du joueur
		}

		if (cast.held) {
			if (age > cfg.enteiMaxChargeTicks + 200) {
				return false; // sécurité : charge abandonnée (touche jamais relâchée)
			}
			// Le soleil (dessiné côté client : EnteiSun) grossit et s'intensifie ; spirale de feu aux pieds du lanceur.
			if (cast.visual == null) {
				cast.visual = FireballVisual.create(level, ball, radius, player);
			}
			cast.visual.update(ball, radius, t);
			if (age % 5 == 0) {
				player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 8, 1, false, false));
			}
			if (age % 8 == 0) {
				level.playSound(null, ball.x, ball.y, ball.z, SoundEvents.BLAZE_BURN, SoundSource.PLAYERS,
						(float) (1.0 + t * 2.0), (float) (0.5 + t));
			}
			if (age % 4 == 0) {
				player.sendSystemMessage(Component.literal("Dai Enkai : Entei - charge " + (int) (t * 100) + " %"), true);
			}
			return true;
		}

		// Relâché trop tôt : annulé, sans recharge.
		if (charge < cfg.enteiMinChargeTicks) {
			return false;
		}

		// Tir : plus c'est chargé, plus c'est gros, puissant et destructeur.
		if (MeraAbilities.canSchedule()) {
			Vec3 aim = player.getEyePosition().add(player.getLookAngle().scale(80.0));
			Vec3 dir = aim.subtract(ball).normalize();
			double blast = Mth.lerp(t, cfg.enteiMinBlastRadius, cfg.enteiMaxBlastRadius);
			float damage = (float) Mth.lerp(t, cfg.enteiMinDamage, cfg.enteiMaxDamage);
			// La boule 3D devient le visuel du projectile (qui garde exactement les mêmes dégâts, hitbox et vitesse).
			FireballVisual visual = cast.visual;
			cast.visual = null;
			if (visual != null) {
				visual.launchFlash(dir);
			}
			Ball b = new Ball(level, player.getUUID(), ball, dir.scale(cfg.enteiSpeed), radius, blast, damage, 120, visual, t);
			MeraAbilities.schedule(b);
			ClashManager.register(b);
		}
		level.playSound(null, ball.x, ball.y, ball.z, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 3.0F, 0.4F);
		level.sendParticles(ParticleTypes.FLAME, ball.x, ball.y, ball.z, 80, radius * 0.5, radius * 0.5, radius * 0.5, 0.2);
		FruitAbilities.startCooldown(player, 3, cfg.enteiCooldownTicks);
		return false;
	}

	/** Boss / mob / test : boule déjà chargée, lancée tout de suite (même visuel, mêmes dégâts, même clash). */
	static boolean launchFor(ServerLevel level, LivingEntity owner, Vec3 from, Vec3 dir, double charge) {
		if (!MeraAbilities.canSchedule()) {
			return false;
		}
		MeraConfig cfg = MeraConfig.get();
		double t = Math.max(0.0, Math.min(1.0, charge));
		double radius = Mth.lerp(t, cfg.enteiMinRadius, cfg.enteiMaxRadius);
		FireballVisual visual = FireballVisual.create(level, from, radius);
		visual.update(from, radius, t);
		visual.launchFlash(dir);
		Ball b = new Ball(level, owner.getUUID(), from, dir.scale(cfg.enteiSpeed), radius, Mth.lerp(t, cfg.enteiMinBlastRadius, cfg.enteiMaxBlastRadius),
				(float) Mth.lerp(t, cfg.enteiMinDamage, cfg.enteiMaxDamage), 120, visual, t);
		MeraAbilities.schedule(b);
		ClashManager.register(b);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE, 3.0F, 0.4F);
		return true;
	}

	static void cleanupAll() {
		for (Charge c : CHARGES.values()) {
			if (c.visual != null) {
				c.visual.remove();
			}
		}
		CHARGES.clear();
	}

	// ------------------------------------------------------------------ projectile (FireProjectile d'origine, version Entei)

	/**
	 * La boule lancée : projectile simulé côté serveur (pas d'entité), déplacement par petits pas de 0,5 bloc, explosion
	 * au premier bloc ou ennemi touché ou en fin de vie (FireExplosion + éclatement de la boule 3D). Compatible clash.
	 */
	static final class Ball implements ActiveEffect, minepiece.noah.clash.ClashAttack {
		private final ServerLevel level;
		private final UUID owner;
		private Vec3 velocity;
		private double radius;
		private double blastRadius;
		private float blastDamage;
		private final FireballVisual visual;
		private final double charge;
		private Vec3 pos;
		private int life;
		private boolean clashing;
		private boolean clashDead;
		private boolean done;

		Ball(ServerLevel level, UUID owner, Vec3 pos, Vec3 velocity, double radius, double blastRadius, float blastDamage, int life,
				FireballVisual visual, double charge) {
			this.level = level;
			this.owner = owner;
			this.pos = pos;
			this.velocity = velocity;
			this.radius = radius;
			this.blastRadius = blastRadius;
			this.blastDamage = blastDamage;
			this.life = life;
			this.visual = visual;
			this.charge = charge;
		}

		@Override
		public boolean tick(MinecraftServer server) {
			if (done) {
				return false;
			}
			boolean keep = tickInner();
			if (!keep) {
				done = true;
			}
			return keep;
		}

		private boolean tickInner() {
			if (clashDead) {
				return false;   // perdue / absorbée dans un clash : rien n'explose
			}
			if (clashing) {
				return true;    // suspendue : le ClashManager la place, la durée de vie ne s'écoule pas
			}
			if (life-- <= 0) {
				FireExplosion.explode(level, owner, pos, blastRadius, blastDamage, true);
				if (visual != null) {
					visual.burst(pos, blastRadius);
				}
				return false;
			}
			// Déplacement par petits pas (max 0,5 bloc) pour ne jamais traverser un mur ou un ennemi.
			int steps = Math.max(1, (int) Math.ceil(velocity.length() / 0.5));
			Vec3 step = velocity.scale(1.0 / steps);
			for (int i = 0; i < steps; i++) {
				Vec3 next = pos.add(step);
				BlockPos blockPos = BlockPos.containing(next);
				if (!level.isLoaded(blockPos)) {
					if (visual != null) {
						visual.remove();
					}
					return false;
				}
				BlockState state = level.getBlockState(blockPos);
				boolean blocked = !state.getCollisionShape(level, blockPos).isEmpty();
				LivingEntity target = blocked ? null : findTarget(next);
				if (blocked || target != null) {
					Vec3 at = blocked ? pos : next;
					FireExplosion.explode(level, owner, at, blastRadius, blastDamage, true);
					if (visual != null) {
						visual.burst(at, blastRadius);
					}
					return false;
				}
				pos = next;
			}
			// traînée (rendu d'origine)
			if (visual != null) {
				visual.update(pos, radius, 1.0);
				FireFx.trail(level, pos, velocity, radius);
			}
			if (life % 4 == 0) {
				level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.BLAZE_BURN, SoundSource.PLAYERS,
						(float) Math.min(4.0, 1.0 + radius * 0.4), 0.6F);
			}
			return true;
		}

		private LivingEntity findTarget(Vec3 at) {
			AABB box = new AABB(at, at).inflate(radius);
			List<LivingEntity> found = level.getEntitiesOfClass(LivingEntity.class, box,
					e -> e.isAlive() && !e.isSpectator() && !e.getUUID().equals(owner));
			return found.isEmpty() ? null : found.get(0);
		}

		// ------------------------------------------------------------------ ClashAttack

		@Override
		public ClashProfile profile() {
			return ClashProfiles.ENTEI;
		}

		@Override
		public ServerLevel level() {
			return level;
		}

		@Override
		public UUID ownerId() {
			return owner;
		}

		@Override
		public Vec3 position() {
			return pos;
		}

		@Override
		public Vec3 direction() {
			return velocity.lengthSqr() < 1.0E-8 ? new Vec3(0, 0, 1) : velocity.normalize();
		}

		@Override
		public double radius() {
			return radius;
		}

		/** La boule 3D est dessinée ~1,2 x plus grande que sa hitbox. */
		@Override
		public double visualRadius() {
			return radius * 1.2;
		}

		@Override
		public double charge() {
			return charge;
		}

		@Override
		public double blastRadius() {
			return blastRadius;
		}

		@Override
		public double blastDamage() {
			return blastDamage * MeraConfig.get().damageMultiplier;
		}

		@Override
		public boolean isClashable() {
			return !clashing && !clashDead && !done && life > 0;
		}

		@Override
		public boolean isRemoved() {
			return done || clashDead;
		}

		@Override
		public void clashBegin() {
			clashing = true;
		}

		@Override
		public void clashHold(Vec3 center, double scale, double intensity, int tick) {
			pos = center;
			if (visual != null) {
				visual.update(center, radius * scale, Math.min(1.0, intensity));
			}
		}

		@Override
		public void clashRedirect(Vec3 d) {
			if (d.lengthSqr() > 1.0E-6) {
				velocity = d.normalize().scale(velocity.length());
			}
		}

		@Override
		public void clashVictory(ClashBonus bonus) {
			clashing = false;
			radius *= bonus.size();
			blastRadius *= bonus.blastRadius();
			blastDamage *= (float) bonus.damage();
			if (bonus.crater() > 1.0) {
				blastRadius = Math.max(blastRadius, Math.min(blastRadius * bonus.crater(),
						Math.max(blastRadius, ClashConfig.get().maxDestructionRadius)));
			}
			life = Math.max(life, 60);
		}

		@Override
		public void clashDefeat() {
			if (clashDead) {
				return;
			}
			clashDead = true;
			clashing = false;
			if (visual != null) {
				visual.remove();
			}
		}

		@Override
		public void clashAbsorbed() {
			clashDefeat();
		}
	}
}
