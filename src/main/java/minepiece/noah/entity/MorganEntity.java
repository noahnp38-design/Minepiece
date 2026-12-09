package minepiece.noah.entity;

import java.util.EnumSet;
import java.util.List;

import minepiece.noah.network.WadoShakePayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Boss : le Capitaine Morgan « Main-Hache », deuxième boss d'East Blue (après Alvida, bien avant Kuro) : lent et
 * lourd, il frappe fort mais chaque attaque s'annonce longtemps à l'avance et il souffle entre deux. Mêmes ennemis que
 * les Marines (Pirates, Révolutionnaires, monstres, et quiconque le frappe), barre de boss, ne disparaît jamais tout seul.
 *
 * Trois attaques (synchronisées avec l'animation du client par DATA_ACTION), chacune avec son temps de recharge, et
 * {@link #REST} ticks de pause obligatoire après chaque attaque (il ne peut pas les enchaîner) :
 *  - Coup de hache : hache levée de l'épaule puis abattue devant lui (arc de 4 blocs), {@link #SWING_HIT} ticks après
 *    le début.
 *  - Frappe sismique : hache levée très haut puis abattue au sol : onde de choc de {@link #SLAM_RADIUS} blocs (on
 *    l'esquive en sautant), {@link #SLAM_HIT} ticks après le début ; il reste ensuite courbé un moment.
 *  - Ruée : contre une cible à distance, il se ramasse ({@link #CHARGE_RUN} ticks, bras-hache tendu sur le côté), puis
 *    fonce tout droit et fauche le premier ennemi touché. S'il percute un mur, il reste sonné {@link #DAZED_LENGTH}
 *    ticks et encaisse alors 50 % de dégâts en plus.
 *  - Sous 50 % de vie : rugissement, un peu plus rapide, temps de recharge 20 % plus courts (il souffle de la vapeur
 *    par le nez).
 *
 * Effets : calculés par chaque client à partir de l'action synchronisée ({@link #clientFx}) ; les secousses de caméra
 * et les sons viennent du serveur. Coup de hache : éclat sur la lame levée, traînée d'acier en arc, impact au sol.
 * Frappe au sol : cercle rouge d'alerte (portée de l'onde) et sol qui tremble pendant l'armé, puis fissures, onde de
 * poussière qui s'étend, éclats de roche et forte secousse. Ruée : pieds qui frappent le sol, vapeur par le nez, ligne
 * rouge de visée, puis lignes de vitesse et air fendu ; dérapage ; contre un mur, débris et étoiles autour de la tête.
 */
public class MorganEntity extends MarineEntity {
	/** Action en cours : type (0 aucune, sinon ACTION_…) + 8 * numéro (pour relancer la même). */
	private static final EntityDataAccessor<Integer> DATA_ACTION = SynchedEntityData.defineId(MorganEntity.class, EntityDataSerializers.INT);

	public static final int ACTION_SWING = 1;
	public static final int ACTION_SLAM = 2;
	/** Ruée : préparation puis course (interrompue dès qu'il touche quelqu'un ou un mur). */
	public static final int ACTION_CHARGE = 3;
	/** Fin de ruée : il dérape, puis repose la hache sur l'épaule. */
	public static final int ACTION_CHARGE_END = 4;
	/** Sonné après avoir percuté un mur. */
	public static final int ACTION_DAZED = 5;
	public static final int SWING_HIT = 10;
	public static final int SWING_LENGTH = 18;
	public static final int SLAM_HIT = 20;
	public static final int SLAM_LENGTH = 34;
	public static final int CHARGE_RUN = 14;
	public static final int CHARGE_LENGTH = CHARGE_RUN + 18;
	public static final int CHARGE_END_LENGTH = 16;
	public static final int DAZED_LENGTH = 50;
	private static final double SWING_RANGE = 4.2;
	private static final double SLAM_RADIUS = 4.5;
	/** Vitesse de la ruée (blocs par tick) et distances de la cible où il la tente. */
	private static final double CHARGE_SPEED = 0.6, CHARGE_MIN = 5.0, CHARGE_MAX = 14.0;
	/** Pause obligatoire après chaque attaque, temps de recharge (ticks ; x 0,8 quand il est enragé). */
	private static final int REST = 30, SWING_COOLDOWN = 50, SLAM_COOLDOWN = 240, CHARGE_COOLDOWN = 180;
	/** Dégâts (multiples de ATTACK_DAMAGE) : frappe au sol (au centre de l'onde) et ruée. */
	private static final float SLAM_DAMAGE = 0.85F, CHARGE_DAMAGE = 1.2F;
	/** Dégâts reçus quand il est sonné. */
	private static final float DAZED_DAMAGE_TAKEN = 1.5F;

	private final ServerBossEvent bossBar = new ServerBossEvent(java.util.UUID.randomUUID(),
			Component.literal("Capitaine Morgan, la Main-Hache"), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.NOTCHED_10);
	private boolean enraged;
	/** Ticks restants pendant lesquels il est sonné (serveur). */
	private int dazedTicks;

	// Côté client : dernière action reçue et tick de son début.
	private int clientActionType;
	private int clientActionTick = -1000;
	// Côté client : action dont on joue les effets et dernier instant traité (pour ne déclencher chaque effet qu'une fois).
	private int fxActionTick = Integer.MIN_VALUE;
	private int fxLastT = -1;

	private static final DustParticleOptions STEEL = new DustParticleOptions(0x2B2F38, 1.7F);
	private static final DustParticleOptions SILVER = new DustParticleOptions(0xE8ECF8, 1.1F);
	private static final DustParticleOptions WARNING = new DustParticleOptions(0xD8202A, 1.3F);
	private static final DustParticleOptions STAR = new DustParticleOptions(0xFFE04A, 0.9F);
	private static final DustParticleOptions WIND = new DustParticleOptions(0xF4F6FF, 0.7F);

	public MorganEntity(EntityType<? extends PathfinderMob> type, Level level) {
		super(type, level);
		// Pas de sabre : sa hache fait partie de son bras (modèle).
		this.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, net.minecraft.world.item.ItemStack.EMPTY);
		this.setPersistenceRequired();
		this.xpReward = 30;
	}

	/**
	 * Entre Alvida (160 PV, armure 6) et Kuro (180 PV, armure 4, mais rapide, esquives et seconde phase) : un peu plus
	 * de vie qu'Alvida, plus lent que tout le monde, des coups lourds mais rares.
	 */
	public static AttributeSupplier.Builder createAttributes() {
		return Mob.createMobAttributes()
				.add(Attributes.MAX_HEALTH, 190.0)
				.add(Attributes.MOVEMENT_SPEED, 0.25)
				.add(Attributes.ATTACK_DAMAGE, 8.0)
				.add(Attributes.ARMOR, 6.0)
				.add(Attributes.KNOCKBACK_RESISTANCE, 0.7)
				.add(Attributes.FOLLOW_RANGE, 32.0)
				.add(Attributes.STEP_HEIGHT, 1.1);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return super.hurtServer(level, source, this.dazedTicks > 0 ? amount * DAZED_DAMAGE_TAKEN : amount);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(DATA_ACTION, 0);
	}

	@Override
	protected void addAttackGoal() {
		this.goalSelector.addGoal(1, new BossAttackGoal(this));
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	// ------------------------------------------------------------------ barre de boss

	@Override
	public void startSeenByPlayer(ServerPlayer player) {
		super.startSeenByPlayer(player);
		// barre de vie illustrée côté client (BossBars) : la barre vanilla n'est plus envoyée
	}

	@Override
	public void stopSeenByPlayer(ServerPlayer player) {
		super.stopSeenByPlayer(player);
		this.bossBar.removePlayer(player);
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		this.bossBar.setProgress(this.getHealth() / this.getMaxHealth());
		if (this.dazedTicks > 0) {
			this.dazedTicks--;
		}
		if (!this.enraged && this.getHealth() < this.getMaxHealth() * 0.5F) {
			this.enraged = true;
			this.playSound(SoundEvents.RAVAGER_ROAR, 3.0F, 0.8F);
			var speed = this.getAttribute(Attributes.MOVEMENT_SPEED);
			if (speed != null) {
				speed.setBaseValue(0.29);
			}
			this.bossBar.setColor(BossEvent.BossBarColor.PURPLE);
		}
	}

	// ------------------------------------------------------------------ animation (client)

	private void startAction(int type) {
		int seq = (this.entityData.get(DATA_ACTION) >> 3) + 1;
		this.entityData.set(DATA_ACTION, (seq << 3) | type);
	}

	/** Durée de chaque action (ticks). */
	public static int actionLength(int type) {
		return switch (type) {
			case ACTION_SWING -> SWING_LENGTH;
			case ACTION_SLAM -> SLAM_LENGTH;
			case ACTION_CHARGE -> CHARGE_LENGTH;
			case ACTION_CHARGE_END -> CHARGE_END_LENGTH;
			case ACTION_DAZED -> DAZED_LENGTH;
			default -> 0;
		};
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
		super.onSyncedDataUpdated(key);
		if (DATA_ACTION.equals(key) && this.level().isClientSide()) {
			this.clientActionType = this.entityData.get(DATA_ACTION) & 7;
			this.clientActionTick = this.tickCount;
		}
	}

	/** Type de l'action affichée (0 = aucune, ou terminée). */
	public int actionType(float partialTick) {
		float t = actionTime(partialTick);
		return t >= 0 && t < actionLength(this.clientActionType) ? this.clientActionType : 0;
	}

	/** Ticks écoulés depuis le début de l'action affichée. */
	public float actionTime(float partialTick) {
		return this.tickCount - this.clientActionTick + partialTick;
	}

	// ------------------------------------------------------------------ effets (client)

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide()) {
			clientFx();
		}
	}

	/**
	 * Effets des attaques, joués par chaque client d'après l'action synchronisée : chaque effet est déclenché une fois,
	 * quand l'animation passe l'instant voulu.
	 */
	private void clientFx() {
		if (this.fxActionTick != this.clientActionTick) {
			this.fxActionTick = this.clientActionTick;
			this.fxLastT = -1;
		}
		int t = this.tickCount - this.clientActionTick;
		int type = t >= 0 && t < actionLength(this.clientActionType) ? this.clientActionType : 0;
		Level level = this.level();
		var rnd = this.getRandom();
		Vec3 pos = this.position();
		Vec3 fwd = Vec3.directionFromRotation(0.0F, this.yBodyRot);
		Vec3 right = new Vec3(-fwd.z, 0.0, fwd.x);
		Vec3 up = new Vec3(0.0, 1.0, 0.0);
		Vec3 shoulder = pos.add(up.scale(1.5)).add(right.scale(0.4));
		Vec3 face = pos.add(up.scale(1.9)).add(fwd.scale(0.35));

		switch (type) {
			case ACTION_SWING -> {
				int hit = SWING_HIT;
				if (at(t, hit - 4)) glint(shoulder.add(up.scale(1.7)).add(fwd.scale(-0.3)));
				// traînée d'acier : l'arc se dessine en trois temps, de derrière la tête jusqu'au sol devant lui
				if (at(t, hit - 2)) arc(shoulder, fwd, 2.0, 115, 55);
				if (at(t, hit - 1)) arc(shoulder, fwd, 2.0, 55, -5);
				if (at(t, hit)) {
					arc(shoulder, fwd, 2.0, -5, -45);
					groundBurst(pos.add(fwd.scale(2.1)), 22, 0.25);
				}
			}
			case ACTION_SLAM -> {
				int hit = SLAM_HIT;
				Vec3 impact = pos.add(fwd.scale(2.2));
				if (t < hit && t % 2 == 0) {
					// alerte : la portée de l'onde au sol, et le sol qui tremble (de plus en plus)
					ring(impact.add(0.0, 0.1, 0.0), SLAM_RADIUS, 30 + t, WARNING, 0.0, 0.01);
					int pebbles = 1 + t / 5;
					for (int i = 0; i < pebbles; i++) {
						double a = rnd.nextDouble() * Mth.TWO_PI, r = rnd.nextDouble() * SLAM_RADIUS;
						Vec3 q = impact.add(Math.cos(a) * r, 0.05, Math.sin(a) * r);
						level.addParticle(groundAt(q), q.x, q.y, q.z, 0.0, 0.12 + rnd.nextDouble() * 0.1, 0.0);
					}
				}
				if (at(t, hit - 5)) glint(pos.add(up.scale(3.4)).add(right.scale(0.3)).add(fwd.scale(-0.3)));
				if (at(t, hit - 3)) arc(shoulder, fwd, 2.6, 125, 70);
				if (at(t, hit - 2)) arc(shoulder, fwd, 2.6, 70, 15);
				if (at(t, hit - 1)) arc(shoulder, fwd, 2.6, 15, -40);
				if (at(t, hit)) slamImpact(impact);
				// l'onde de poussière s'étend jusqu'au bord du cercle
				for (int k = 1; k <= 6; k++) {
					if (at(t, hit + k)) ring(impact.add(0.0, 0.15, 0.0), SLAM_RADIUS * k / 6.0, 24 + 6 * k, ParticleTypes.POOF, 0.04, 0.02);
				}
				if (t > hit && t < hit + 14 && t % 2 == 0) {
					for (int i = 0; i < 3; i++) {
						level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, impact.x + rnd.nextGaussian() * 0.8, impact.y + 0.2,
								impact.z + rnd.nextGaussian() * 0.8, 0.0, 0.02, 0.0);
					}
				}
			}
			case ACTION_CHARGE -> {
				if (t < CHARGE_RUN) {
					if (at(t, 3) || at(t, 8)) {
						// il frappe le sol du pied
						Vec3 foot = pos.add(right.scale(at(t, 3) ? 0.25 : -0.25));
						ring(foot.add(0.0, 0.1, 0.0), 0.5, 14, ParticleTypes.CLOUD, 0.08, 0.02);
						groundBurst(foot, 10, 0.18);
					}
					if (t % 3 == 0) {
						// vapeur par le nez
						for (int side = -1; side <= 1; side += 2) {
							Vec3 n = face.add(right.scale(0.06 * side)).add(0.0, -0.1, 0.0);
							level.addParticle(ParticleTypes.CLOUD, n.x, n.y, n.z, fwd.x * 0.08 + right.x * 0.03 * side, -0.02, fwd.z * 0.08 + right.z * 0.03 * side);
						}
					}
					if (t % 2 == 0 && t >= 2) {
						// ligne rouge de visée au sol
						for (double d = 1.5; d < CHARGE_SPEED * (CHARGE_LENGTH - CHARGE_RUN); d += 0.8) {
							Vec3 q = pos.add(fwd.scale(d));
							level.addParticle(WARNING, q.x, q.y + 0.1, q.z, 0.0, 0.0, 0.0);
						}
					}
				} else {
					// lignes de vitesse derrière lui, poussière aux pieds, air fendu devant
					for (int i = 0; i < 4; i++) {
						Vec3 base = pos.add(fwd.scale(-0.4 - rnd.nextDouble() * 1.2)).add(right.scale(rnd.nextGaussian() * 0.5))
								.add(0.0, 0.3 + rnd.nextDouble() * 1.8, 0.0);
						for (int k = 0; k < 4; k++) {
							Vec3 q = base.add(fwd.scale(-0.22 * k));
							level.addParticle(WIND, q.x, q.y, q.z, 0.0, 0.0, 0.0);
						}
					}
					for (int i = 0; i < 2; i++) {
						level.addParticle(ParticleTypes.CLOUD, pos.x + rnd.nextGaussian() * 0.25, pos.y + 0.1, pos.z + rnd.nextGaussian() * 0.25,
								-fwd.x * 0.05, 0.03, -fwd.z * 0.05);
					}
					if ((t - CHARGE_RUN) % 3 == 0) {
						Vec3 c = pos.add(fwd.scale(1.0)).add(0.0, 1.1, 0.0);
						for (int i = 0; i < 14; i++) {
							double a = i * Mth.TWO_PI / 14;
							Vec3 radial = right.scale(Math.cos(a)).add(0.0, Math.sin(a), 0.0);
							Vec3 q = c.add(radial.scale(0.9));
							level.addParticle(ParticleTypes.CLOUD, q.x, q.y, q.z, fwd.x * 0.06 + radial.x * 0.07, radial.y * 0.07, fwd.z * 0.06 + radial.z * 0.07);
						}
					}
				}
			}
			case ACTION_CHARGE_END -> {
				if (t < 7) {
					// dérapage : les pieds labourent le sol
					for (int side = -1; side <= 1; side += 2) {
						Vec3 foot = pos.add(right.scale(0.25 * side));
						level.addParticle(groundAt(foot), foot.x, foot.y + 0.1, foot.z, fwd.x * 0.2, 0.12, fwd.z * 0.2);
						level.addParticle(ParticleTypes.CLOUD, foot.x, foot.y + 0.1, foot.z, fwd.x * 0.06, 0.02, fwd.z * 0.06);
					}
				}
			}
			case ACTION_DAZED -> {
				if (at(t, 1)) {
					// débris du mur percuté
					Vec3 wall = pos.add(fwd.scale(0.8)).add(0.0, 1.2, 0.0);
					BlockState hitBlock = level.getBlockState(BlockPos.containing(wall.add(fwd.scale(0.5))));
					ParticleOptions debris = new BlockParticleOption(ParticleTypes.BLOCK,
							hitBlock.isAir() ? net.minecraft.world.level.block.Blocks.STONE.defaultBlockState() : hitBlock);
					for (int i = 0; i < 36; i++) {
						level.addParticle(debris, wall.x + rnd.nextGaussian() * 0.4, wall.y + rnd.nextGaussian() * 0.5, wall.z + rnd.nextGaussian() * 0.4,
								-fwd.x * 0.2 + rnd.nextGaussian() * 0.1, 0.15 + rnd.nextDouble() * 0.2, -fwd.z * 0.2 + rnd.nextGaussian() * 0.1);
					}
					for (int i = 0; i < 10; i++) {
						level.addParticle(ParticleTypes.CLOUD, wall.x, wall.y, wall.z, rnd.nextGaussian() * 0.08, rnd.nextGaussian() * 0.05, rnd.nextGaussian() * 0.08);
					}
				}
				if (t < DAZED_LENGTH - 10) {
					// étoiles qui tournent autour de la tête
					Vec3 top = pos.add(0.0, 2.35, 0.0);
					for (int k = 0; k < 3; k++) {
						double a = t * 0.4 + k * Mth.TWO_PI / 3;
						level.addParticle(STAR, top.x + Math.cos(a) * 0.45, top.y + Math.sin(t * 0.3 + k) * 0.05, top.z + Math.sin(a) * 0.45, 0.0, 0.0, 0.0);
					}
					if (t % 5 == 0) {
						level.addParticle(ParticleTypes.ELECTRIC_SPARK, top.x + rnd.nextGaussian() * 0.3, top.y, top.z + rnd.nextGaussian() * 0.3, 0.0, 0.05, 0.0);
					}
				}
			}
			default -> {
				// enragé (moins de la moitié de sa vie) : il souffle de la vapeur par le nez
				if (this.getHealth() < this.getMaxHealth() * 0.5F && this.isAlive() && this.tickCount % 30 == 0) {
					for (int side = -1; side <= 1; side += 2) {
						Vec3 n = face.add(right.scale(0.06 * side)).add(0.0, -0.1, 0.0);
						level.addParticle(ParticleTypes.CLOUD, n.x, n.y, n.z, fwd.x * 0.07 + right.x * 0.03 * side, -0.03, fwd.z * 0.07 + right.z * 0.03 * side);
					}
				}
			}
		}
		this.fxLastT = t;
	}

	/** Vrai la première fois que l'animation atteint l'instant n. */
	private boolean at(int t, int n) {
		return this.fxLastT < n && t >= n;
	}

	/** Éclat de lumière sur la lame levée. */
	private void glint(Vec3 p) {
		Level level = this.level();
		var rnd = this.getRandom();
		for (int i = 0; i < 8; i++) {
			level.addParticle(ParticleTypes.END_ROD, p.x, p.y, p.z, rnd.nextGaussian() * 0.06, rnd.nextGaussian() * 0.06, rnd.nextGaussian() * 0.06);
		}
		level.addParticle(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 0.0, 0.0, 0.0);
	}

	/**
	 * Traînée de la hache : un arc vertical devant lui, autour de l'épaule (angles en degrés : 90 = au-dessus, 0 = droit
	 * devant, négatif = vers le sol), acier sombre à l'intérieur, liseré argenté au tranchant.
	 */
	private void arc(Vec3 center, Vec3 fwd, double radius, double fromDeg, double toDeg) {
		Level level = this.level();
		double step = (toDeg - fromDeg) / Math.max(1, (int) Math.abs(toDeg - fromDeg) / 5);
		for (double d = fromDeg; step < 0 ? d >= toDeg : d <= toDeg; d += step) {
			double a = Math.toRadians(d);
			Vec3 dir = fwd.scale(Math.cos(a)).add(0.0, Math.sin(a), 0.0);
			Vec3 motion = fwd.scale(Math.sin(a)).add(0.0, -Math.cos(a), 0.0).scale(0.03);
			for (double r = radius * 0.65; r <= radius; r += radius * 0.12) {
				Vec3 q = center.add(dir.scale(r));
				level.addParticle(STEEL, q.x, q.y, q.z, motion.x, motion.y, motion.z);
			}
			Vec3 edge = center.add(dir.scale(radius + 0.12));
			level.addParticle(SILVER, edge.x, edge.y, edge.z, motion.x, motion.y, motion.z);
			if (((int) d) % 15 == 0) level.addParticle(ParticleTypes.END_ROD, edge.x, edge.y, edge.z, motion.x, motion.y, motion.z);
		}
	}

	/** Cercle de particules au sol (vitesse vers l'extérieur « out », vers le haut « rise »). */
	private void ring(Vec3 c, double radius, int n, ParticleOptions particle, double out, double rise) {
		Level level = this.level();
		double phase = this.getRandom().nextDouble() * Mth.TWO_PI;
		for (int i = 0; i < n; i++) {
			double a = phase + i * Mth.TWO_PI / n;
			double x = Math.cos(a), z = Math.sin(a);
			level.addParticle(particle, c.x + x * radius, c.y, c.z + z * radius, x * out, rise, z * out);
		}
	}

	/** Gerbe de terre (particules du bloc sous le point). */
	private void groundBurst(Vec3 p, int n, double speed) {
		Level level = this.level();
		var rnd = this.getRandom();
		ParticleOptions ground = groundAt(p);
		for (int i = 0; i < n; i++) {
			level.addParticle(ground, p.x + rnd.nextGaussian() * 0.3, p.y + 0.1, p.z + rnd.nextGaussian() * 0.3,
					rnd.nextGaussian() * speed * 0.6, speed + rnd.nextDouble() * speed, rnd.nextGaussian() * speed * 0.6);
		}
		for (int i = 0; i < 4; i++) level.addParticle(ParticleTypes.CRIT, p.x, p.y + 0.3, p.z, rnd.nextGaussian() * 0.3, 0.2, rnd.nextGaussian() * 0.3);
	}

	/** Impact de la frappe au sol : fissures en étoile, éclats de roche projetés, poussière, colonne de fumée. */
	private void slamImpact(Vec3 c) {
		Level level = this.level();
		var rnd = this.getRandom();
		ParticleOptions ground = groundAt(c);
		int cracks = 8;
		for (int i = 0; i < cracks; i++) {
			double a = i * Mth.TWO_PI / cracks + rnd.nextGaussian() * 0.15;
			double x = Math.cos(a), z = Math.sin(a);
			double bend = rnd.nextGaussian() * 0.12;
			for (double r = 0.4; r < SLAM_RADIUS; r += 0.3) {
				double w = a + bend * r;
				Vec3 q = c.add(Math.cos(w) * r, 0.08, Math.sin(w) * r);
				level.addParticle(ground, q.x, q.y, q.z, 0.0, 0.05 + rnd.nextDouble() * 0.08, 0.0);
				if (rnd.nextFloat() < 0.3F) level.addParticle(ParticleTypes.POOF, q.x, q.y, q.z, x * 0.02, 0.02, z * 0.02);
			}
		}
		for (int i = 0; i < 40; i++) {
			double a = rnd.nextDouble() * Mth.TWO_PI, sp = 0.1 + rnd.nextDouble() * 0.25;
			level.addParticle(ground, c.x + rnd.nextGaussian() * 0.4, c.y + 0.2, c.z + rnd.nextGaussian() * 0.4,
					Math.cos(a) * sp, 0.4 + rnd.nextDouble() * 0.45, Math.sin(a) * sp);
		}
		for (int i = 0; i < 20; i++) {
			double a = rnd.nextDouble() * Mth.TWO_PI;
			level.addParticle(minepiece.noah.particle.ModParticles.STONE_DUST, c.x + Math.cos(a) * 0.6, c.y + 0.3, c.z + Math.sin(a) * 0.6,
					Math.cos(a) * 0.12, 0.04 + rnd.nextDouble() * 0.08, Math.sin(a) * 0.12);
		}
		ring(c.add(0.0, 0.2, 0.0), 0.6, 40, ParticleTypes.CLOUD, 0.35, 0.02);
		for (int i = 0; i < 4; i++) {
			level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, c.x + rnd.nextGaussian() * 0.5, c.y + 0.3, c.z + rnd.nextGaussian() * 0.5, 0.0, 0.06, 0.0);
		}
		level.addParticle(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y + 0.3, c.z, 0.0, 0.0, 0.0);
	}

	/** Particules du bloc sur lequel repose le point (de la pierre si c'est du vide). */
	private ParticleOptions groundAt(Vec3 p) {
		BlockState state = this.level().getBlockState(BlockPos.containing(p.x, p.y - 0.5, p.z));
		return new BlockParticleOption(ParticleTypes.BLOCK,
				state.isAir() ? net.minecraft.world.level.block.Blocks.STONE.defaultBlockState() : state);
	}

	// ------------------------------------------------------------------ attaques (serveur)

	private boolean isEnemy(LivingEntity e) {
		if (e == this || !e.isAlive() || e instanceof MarineEntity) {
			return false;
		}
		if (e instanceof Player p) {
			if (p.isCreative() || p.isSpectator()) {
				return false;
			}
			return factionOf(p) != minepiece.noah.data.Faction.MARINE || e == this.getTarget();
		}
		return true;
	}

	/** Secousse de caméra pour les joueurs proches (plus faible avec la distance). */
	private void shake(ServerLevel level, Vec3 center, double radius, int ticks, int intensity) {
		for (ServerPlayer p : level.getPlayers(pl -> pl.position().distanceTo(center) < radius)) {
			double k = 1.0 - p.position().distanceTo(center) / radius * 0.6;
			ServerPlayNetworking.send(p, new WadoShakePayload(Math.max(3, (int) (ticks * k)), Math.max(1, (int) Math.round(intensity * k))));
		}
	}

	private void swingHit(ServerLevel level) {
		Vec3 look = Vec3.directionFromRotation(0.0F, this.getYRot());
		Vec3 center = this.position().add(look.scale(2.0)).add(0.0, 1.0, 0.0);
		float damage = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE);
		List<LivingEntity> hit = level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(2.4, 1.8, 2.4), this::isEnemy);
		for (LivingEntity e : hit) {
			Vec3 to = e.position().subtract(this.position());
			if (to.horizontalDistance() > SWING_RANGE || to.normalize().dot(look) < 0.2) {
				continue; // derrière lui ou trop loin
			}
			if (e.hurtServer(level, this.damageSources().mobAttack(this), damage)) {
				e.push(look.x * 1.1, 0.35, look.z * 1.1);
				e.needsSync = true;
			}
		}
		level.sendParticles(ParticleTypes.SWEEP_ATTACK, center.x, center.y, center.z, 3, 0.8, 0.2, 0.8, 0.0);
		this.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.6F, 0.6F);
		this.playSound(SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, 0.8F, 0.7F);
		shake(level, this.position(), 7.0, 6, 2);
	}

	private void slamHit(ServerLevel level) {
		Vec3 look = Vec3.directionFromRotation(0.0F, this.getYRot());
		Vec3 impact = this.position().add(look.scale(2.2));
		float damage = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE) * SLAM_DAMAGE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(impact, impact).inflate(SLAM_RADIUS, 2.5, SLAM_RADIUS), this::isEnemy)) {
			double dist = e.position().distanceTo(impact);
			if (dist > SLAM_RADIUS || !e.onGround() && e.getY() > impact.y + 2.0) {
				continue; // trop loin, ou en l'air au-dessus de l'onde (on peut l'esquiver en sautant)
			}
			float falloff = (float) (1.0 - 0.5 * dist / SLAM_RADIUS);
			if (e.hurtServer(level, this.damageSources().mobAttack(this), damage * falloff)) {
				Vec3 push = e.position().subtract(impact).normalize();
				e.push(push.x * 1.1 * falloff, 0.55 * falloff, push.z * 1.1 * falloff);
				e.needsSync = true;
			}
		}
		// Onde de choc : anneaux de débris et de poussière
		BlockPos below = BlockPos.containing(impact.x, this.getY() - 0.5, impact.z);
		BlockState ground = level.getBlockState(below);
		if (ground.isAir()) {
			ground = net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState();
		}
		BlockParticleOption debris = new BlockParticleOption(ParticleTypes.BLOCK, ground);
		for (int ring = 1; ring <= 5; ring++) {
			double r = ring * SLAM_RADIUS / 5.0;
			int n = 10 + ring * 6;
			for (int i = 0; i < n; i++) {
				double a = i * Mth.TWO_PI / n;
				double x = impact.x + Math.cos(a) * r;
				double z = impact.z + Math.sin(a) * r;
				level.sendParticles(debris, x, this.getY() + 0.1, z, 3, 0.15, 0.1, 0.15, 0.15);
				if (i % 3 == 0) {
					level.sendParticles(ParticleTypes.CLOUD, x, this.getY() + 0.2, z, 1, 0.1, 0.05, 0.1, 0.02);
				}
			}
		}
		level.sendParticles(ParticleTypes.EXPLOSION, impact.x, this.getY() + 0.3, impact.z, 2, 0.4, 0.1, 0.4, 0.0);
		level.playSound(null, impact.x, impact.y, impact.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 1.4F, 0.6F);
		this.playSound(SoundEvents.ANVIL_LAND, 1.2F, 0.5F);
		this.playSound(SoundEvents.DRAGON_FIREBALL_EXPLODE, 0.8F, 0.6F);
		shake(level, impact, 14.0, 16, 5);
	}

	/** Ruée : fauche le premier ennemi au contact. Renvoie vrai s'il a touché quelqu'un. */
	private boolean chargeHit(ServerLevel level, Vec3 dir) {
		AABB box = this.getBoundingBox().expandTowards(dir.scale(0.8)).inflate(0.5, 0.2, 0.5);
		boolean any = false;
		float damage = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE) * CHARGE_DAMAGE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, this::isEnemy)) {
			if (e.hurtServer(level, this.damageSources().mobAttack(this), damage)) {
				e.push(dir.x * 1.5, 0.5, dir.z * 1.5);
				e.needsSync = true;
			}
			any = true;
		}
		if (any) {
			Vec3 at = this.position().add(dir.scale(1.2)).add(0.0, 1.1, 0.0);
			level.sendParticles(ParticleTypes.SWEEP_ATTACK, at.x, at.y, at.z, 2, 0.4, 0.2, 0.4, 0.0);
			level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
			level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 16, 0.3, 0.3, 0.3, 0.5);
			shake(level, at, 6.0, 10, 4);
			this.playSound(SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.6F, 0.6F);
			this.playSound(SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, 0.9F, 0.8F);
		}
		return any;
	}

	/** Il a percuté un mur : choc, puis sonné (et vulnérable) un moment. */
	private void hitWall(ServerLevel level) {
		this.dazedTicks = DAZED_LENGTH;
		this.setDeltaMovement(this.getDeltaMovement().multiply(-0.3, 1.0, -0.3));
		Vec3 look = Vec3.directionFromRotation(0.0F, this.getYRot());
		level.sendParticles(ParticleTypes.EXPLOSION, this.getX() + look.x, this.getY() + 1.0, this.getZ() + look.z, 1, 0.1, 0.1, 0.1, 0.0);
		level.sendParticles(ParticleTypes.CLOUD, this.getX() + look.x, this.getY() + 1.0, this.getZ() + look.z, 12, 0.4, 0.5, 0.4, 0.05);
		this.playSound(SoundEvents.ANVIL_LAND, 1.4F, 0.6F);
		this.playSound(SoundEvents.RAVAGER_STUNNED, 1.2F, 0.9F);
		shake(level, this.position(), 10.0, 10, 3);
	}

	/**
	 * IA de combat : poursuit la cible (lentement, hache sur l'épaule) et choisit une attaque quand elle est prête :
	 * frappe sismique si on est près, ruée si on est loin, coup de hache sinon. Après chaque attaque, il souffle
	 * {@link #REST} ticks sans attaquer.
	 */
	private static final class BossAttackGoal extends Goal {
		private final MorganEntity boss;
		private int action;      // action en cours (0 = aucune)
		private int actionTick;
		private int rest;
		private int swingCooldown;
		private int slamCooldown = 100;
		private int chargeCooldown = 60;
		private int repath;
		private Vec3 chargeDir;

		BossAttackGoal(MorganEntity boss) {
			this.boss = boss;
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			LivingEntity t = this.boss.getTarget();
			return t != null && t.isAlive();
		}

		@Override
		public boolean canContinueToUse() {
			return this.action != 0 || canUse();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void stop() {
			this.action = 0;
			this.boss.getNavigation().stop();
		}

		private int cooldown(int ticks) {
			return this.boss.enraged ? Math.round(ticks * 0.8F) : ticks;
		}

		@Override
		public void tick() {
			if (!(this.boss.level() instanceof ServerLevel level)) {
				return;
			}
			if (this.rest > 0) this.rest--;
			if (this.swingCooldown > 0) this.swingCooldown--;
			if (this.slamCooldown > 0) this.slamCooldown--;
			if (this.chargeCooldown > 0) this.chargeCooldown--;
			LivingEntity target = this.boss.getTarget();

			// Action en cours : le boss reste planté (sauf pendant la ruée) et frappe au bon moment de l'animation.
			if (this.action != 0) {
				this.actionTick++;
				if (this.action == ACTION_CHARGE) {
					tickCharge(level, target);
				} else {
					if (target != null && (this.action == ACTION_SWING && this.actionTick < SWING_HIT - 3
							|| this.action == ACTION_SLAM && this.actionTick < SLAM_HIT - 3)) {
						this.boss.getLookControl().setLookAt(target, 20.0F, 20.0F);
					}
					if (this.action == ACTION_SWING && this.actionTick == SWING_HIT - 4) {
						// la lame levée accroche la lumière
						this.boss.playSound(SoundEvents.ANVIL_PLACE, 0.35F, 1.9F);
					} else if (this.action == ACTION_SWING && this.actionTick == SWING_HIT - 2) {
						this.boss.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.2F, 0.5F);
					} else if (this.action == ACTION_SWING && this.actionTick == SWING_HIT) {
						this.boss.swingHit(level);
					} else if (this.action == ACTION_SLAM && this.actionTick == SLAM_HIT - 10) {
						// le sol se met à trembler sous lui
						this.boss.playSound(SoundEvents.RAVAGER_STEP, 1.6F, 0.4F);
						this.boss.shake(level, this.boss.position(), 9.0, 10, 1);
					} else if (this.action == ACTION_SLAM && this.actionTick == SLAM_HIT - 5) {
						this.boss.playSound(SoundEvents.ANVIL_PLACE, 0.4F, 1.6F);
					} else if (this.action == ACTION_SLAM && this.actionTick == SLAM_HIT) {
						this.boss.slamHit(level);
					} else if (this.action == ACTION_CHARGE_END && this.actionTick == 1) {
						this.boss.playSound(SoundEvents.GRAVEL_BREAK, 1.4F, 0.6F);
					}
				}
				if (this.action != 0 && this.actionTick >= actionLength(this.action)) {
					this.action = 0;
					this.rest = cooldown(REST);
				}
				return;
			}
			if (target == null) {
				return;
			}

			this.boss.getLookControl().setLookAt(target, 30.0F, 30.0F);
			double dist = this.boss.distanceTo(target);
			if (--this.repath <= 0) {
				this.repath = 8;
				this.boss.getNavigation().moveTo(target, 1.0);
			}
			if (this.rest > 0 || !this.boss.onGround()) {
				return;
			}
			if (this.slamCooldown <= 0 && dist < SLAM_RADIUS) {
				begin(ACTION_SLAM);
				this.slamCooldown = cooldown(SLAM_COOLDOWN);
				this.boss.playSound(SoundEvents.RAVAGER_ROAR, 1.5F, 1.1F);
			} else if (this.chargeCooldown <= 0 && dist > CHARGE_MIN && dist < CHARGE_MAX && this.boss.hasLineOfSight(target)) {
				begin(ACTION_CHARGE);
				this.chargeCooldown = cooldown(CHARGE_COOLDOWN);
				this.chargeDir = null;
				this.boss.playSound(SoundEvents.RAVAGER_ROAR, 1.5F, 0.9F);
			} else if (this.swingCooldown <= 0 && dist < SWING_RANGE) {
				begin(ACTION_SWING);
				this.swingCooldown = cooldown(SWING_COOLDOWN);
			}
		}

		/** Ruée : il se ramasse en visant la cible, puis fonce tout droit dans la direction choisie. */
		private void tickCharge(ServerLevel level, LivingEntity target) {
			if (this.actionTick == 3 || this.actionTick == 8) {
				// il frappe le sol du pied, comme un taureau
				this.boss.playSound(SoundEvents.RAVAGER_STEP, 1.5F, 0.6F);
				this.boss.shake(level, this.boss.position(), 7.0, 4, 1);
			}
			if (this.actionTick < CHARGE_RUN) {
				if (target != null && this.actionTick < CHARGE_RUN - 2) {
					this.boss.getLookControl().setLookAt(target, 30.0F, 30.0F);
					Vec3 to = target.position().subtract(this.boss.position()).multiply(1.0, 0.0, 1.0);
					if (to.lengthSqr() > 1.0E-4) this.chargeDir = to.normalize();
				}
				return;
			}
			if (this.chargeDir == null) {
				this.chargeDir = Vec3.directionFromRotation(0.0F, this.boss.getYRot());
			}
			Vec3 dir = this.chargeDir;
			float yaw = (float) (Mth.atan2(dir.z, dir.x) * Mth.RAD_TO_DEG) - 90.0F;
			this.boss.setYRot(yaw);
			this.boss.yBodyRot = yaw;
			this.boss.yHeadRot = yaw;
			if (this.actionTick > CHARGE_RUN + 1 && this.boss.horizontalCollision) {
				this.boss.hitWall(level);
				begin(ACTION_DAZED);
				return;
			}
			if (this.boss.chargeHit(level, dir)) {
				begin(ACTION_CHARGE_END);
				return;
			}
			this.boss.setDeltaMovement(dir.x * CHARGE_SPEED, this.boss.getDeltaMovement().y, dir.z * CHARGE_SPEED);
			if (this.actionTick % 2 == 0) {
				BlockState ground = level.getBlockState(this.boss.blockPosition().below());
				if (!ground.isAir()) {
					level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), this.boss.getX(), this.boss.getY() + 0.1,
							this.boss.getZ(), 6, 0.3, 0.05, 0.3, 0.1);
				}
			}
			if (this.actionTick % 6 == 0) {
				this.boss.playSound(SoundEvents.RAVAGER_STEP, 1.2F, 0.8F);
			}
			if (this.actionTick >= CHARGE_LENGTH - 1) {
				begin(ACTION_CHARGE_END);
			}
		}

		private void begin(int type) {
			this.action = type;
			this.actionTick = 0;
			this.boss.getNavigation().stop();
			this.boss.startAction(type);
		}
	}
}
