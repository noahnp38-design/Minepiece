package minepiece.noah.boss.kuro;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.data.ModAttachments;
import minepiece.noah.network.KuroFxPayload;
import minepiece.noah.network.WadoShakePayload;
import minepiece.noah.stats.StatSystem;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Boss : Capitaine Kuro (« Klahadore »), capitaine des Pirates du Chat Noir. Taille d'un joueur (2 blocs), très rapide, moins résistant que Morgan.
 *
 * Tout se décide côté serveur (IA, dégâts, déplacements éclair avec vérification des collisions) ; les clients reçoivent
 * l'action en cours (DATA_ACTION, pour les animations) et les effets (KuroFxPayload : images rémanentes, entailles...).
 *
 * Attaques : Coup de griffes (bras gauche ou droit), Double entaille (croix), Nuki Ashi (déplacement éclair), Shakushi
 * (zone : on l'évite en sortant du cercle), Embuscade du Chat Noir (tourne autour de la cible puis frappe des dix griffes).
 * Phase 2 sous 40 % : transition (lunettes, sourire), plus rapide, plus de Nuki Ashi, combos, Shakushi plus long.
 * Fenêtres de contre-attaque : après Shakushi, Embuscade et Double entaille il reste « essoufflé » (dégâts reçus x1,35).
 *
 * Arène : position de départ + rayon. Il ne quitte pas son arène, revient à son poste et se soigne s'il n'a plus
 * d'adversaire (voir KuroArenas pour l'apparition automatique dans Syrup Village et /kuro pour les tests).
 */
public class KuroEntity extends PathfinderMob implements Enemy {
	private static final EntityDataAccessor<Integer> DATA_ACTION = SynchedEntityData.defineId(KuroEntity.class, EntityDataSerializers.INT);
	/** 1 phase 2, 2 caché (Shakushi), 4 endormi (attend un joueur), 8 essoufflé. */
	private static final EntityDataAccessor<Integer> DATA_FLAGS = SynchedEntityData.defineId(KuroEntity.class, EntityDataSerializers.INT);
	public static final int FLAG_PHASE2 = 1, FLAG_HIDDEN = 2, FLAG_DORMANT = 4, FLAG_EXHAUSTED = 8;

	private final ServerBossEvent bossBar = new ServerBossEvent(UUID.randomUUID(), Component.literal("Capitaine Kuro"),
			BossEvent.BossBarColor.WHITE, BossEvent.BossBarOverlay.NOTCHED_10);

	// ---- arène
	private BlockPos home;
	private double arenaRadius = -1;
	private double triggerRadius = -1;
	private String arenaName = "";
	private boolean introDone;
	private int idleTicks;

	// ---- combat (serveur)
	private int action = KuroActions.NONE;
	private int actionTick;
	private int actionLength;
	private int globalCooldown = 20;
	private int doubleCd, nukiCd = 40, shakushiCd = 160, ambushCd = 200, dodgeCd;
	private int lastAttack = -1;
	private int strafeDir = 1;
	private int strafeTimer;
	private int musicTimer;
	private int exhaustedTicks;
	// Shakushi
	private Vec3 zoneCenter;
	private Vec3 pendingStrike;
	private int strikesLeft;
	// Embuscade
	private double ambushAngle;
	private LivingEntity ambushTarget;
	private final Set<UUID> fighters = new HashSet<>();

	// ---- client
	private int clientAction;
	private int clientActionTick = -1000;
	private int clientStrikes;
	/** Images rémanentes (client seulement) : voir KuroRenderer. */
	public final List<Ghost> ghosts = new ArrayList<>();
	private Vec3 lastClientPos;

	/** Image rémanente : position, orientation et pose figées, durée de vie. */
	public static final class Ghost {
		public final double x, y, z;
		public final float bodyRot;
		public final int action;
		public final float actionTime;
		public final float walkPos;
		public final int bornTick;
		public final int life;

		public Ghost(double x, double y, double z, float bodyRot, int action, float actionTime, float walkPos, int bornTick, int life) {
			this.x = x; this.y = y; this.z = z; this.bodyRot = bodyRot; this.action = action;
			this.actionTime = actionTime; this.walkPos = walkPos; this.bornTick = bornTick; this.life = life;
		}
	}

	public KuroEntity(EntityType<? extends PathfinderMob> type, Level level) {
		super(type, level);
		this.setPersistenceRequired();
		this.xpReward = 40;
		applyConfig();
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Mob.createMobAttributes()
				.add(Attributes.MAX_HEALTH, 180.0)
				.add(Attributes.MOVEMENT_SPEED, 0.34)
				.add(Attributes.ATTACK_DAMAGE, 7.0)
				.add(Attributes.ARMOR, 4.0)
				.add(Attributes.KNOCKBACK_RESISTANCE, 0.6)
				.add(Attributes.FOLLOW_RANGE, 40.0)
				.add(Attributes.STEP_HEIGHT, 1.1);
	}

	/** Applique la config (vie, armure, vitesse). */
	private void applyConfig() {
		KuroConfig c = KuroConfig.get();
		var hp = this.getAttribute(Attributes.MAX_HEALTH);
		if (hp != null && hp.getBaseValue() != c.maxHealth) {
			hp.setBaseValue(c.maxHealth);
			this.setHealth((float) c.maxHealth);
		}
		var armor = this.getAttribute(Attributes.ARMOR);
		if (armor != null) armor.setBaseValue(c.armor);
		updateSpeed();
	}

	private void updateSpeed() {
		var speed = this.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) speed.setBaseValue(isPhase2() ? KuroConfig.get().speedPhase2 : KuroConfig.get().speed);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(DATA_ACTION, 0);
		builder.define(DATA_FLAGS, 0);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new BrainGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
				(target, level) -> this.inArena(target.position(), 4.0) && !this.isDormant()));
	}

	// ------------------------------------------------------------------ état synchronisé

	public boolean isPhase2() { return (this.entityData.get(DATA_FLAGS) & FLAG_PHASE2) != 0; }
	public boolean isHidden() { return (this.entityData.get(DATA_FLAGS) & FLAG_HIDDEN) != 0; }
	public boolean isDormant() { return (this.entityData.get(DATA_FLAGS) & FLAG_DORMANT) != 0; }
	public boolean isExhausted() { return (this.entityData.get(DATA_FLAGS) & FLAG_EXHAUSTED) != 0; }

	private void setFlag(int flag, boolean on) {
		int f = this.entityData.get(DATA_FLAGS);
		int n = on ? f | flag : f & ~flag;
		if (n != f) this.entityData.set(DATA_FLAGS, n);
	}

	private void startAction(int type) {
		KuroConfig c = KuroConfig.get();
		int strikes = isPhase2() ? c.shakushiStrikesPhase2 : c.shakushiStrikes;
		this.action = type;
		this.actionTick = 0;
		this.actionLength = KuroActions.length(type, isPhase2(), strikes);
		int seq = (this.entityData.get(DATA_ACTION) >> 10) + 1;
		this.entityData.set(DATA_ACTION, (seq << 10) | (Math.min(31, strikes) << 5) | type);
		this.getNavigation().stop();
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
		super.onSyncedDataUpdated(key);
		if (DATA_ACTION.equals(key) && this.level().isClientSide()) {
			int v = this.entityData.get(DATA_ACTION);
			this.clientAction = v & 31;
			this.clientStrikes = (v >> 5) & 31;
			this.clientActionTick = this.tickCount;
		}
	}

	/** Client : action affichée (0 si terminée). */
	public int clientAction(float partialTick) {
		float t = clientActionTime(partialTick);
		int len = KuroActions.length(this.clientAction, isPhase2(), this.clientStrikes);
		return t >= 0 && t < len ? this.clientAction : KuroActions.NONE;
	}

	public float clientActionTime(float partialTick) {
		return this.tickCount - this.clientActionTick + partialTick;
	}

	public int clientStrikes() {
		return this.clientStrikes;
	}

	// ------------------------------------------------------------------ arène

	/** Place Kuro dans une arène (appelé par KuroArenas et /kuro). */
	public void setArena(String name, BlockPos home, double radius, double trigger, boolean dormant) {
		this.arenaName = name == null ? "" : name;
		this.home = home;
		this.arenaRadius = radius;
		this.triggerRadius = trigger;
		setFlag(FLAG_DORMANT, dormant);
	}

	public String arenaName() {
		return this.arenaName;
	}

	private double radius() {
		return this.arenaRadius > 0 ? this.arenaRadius : KuroConfig.get().arenaRadius;
	}

	private double trigger() {
		return this.triggerRadius > 0 ? this.triggerRadius : KuroConfig.get().triggerRadius;
	}

	private boolean inArena(Vec3 pos, double margin) {
		return this.home == null || pos.distanceTo(Vec3.atBottomCenterOf(this.home)) <= radius() + margin;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		super.addAdditionalSaveData(out);
		if (this.home != null) {
			out.putInt("HomeX", this.home.getX());
			out.putInt("HomeY", this.home.getY());
			out.putInt("HomeZ", this.home.getZ());
		}
		out.putDouble("ArenaRadius", this.arenaRadius);
		out.putDouble("Trigger", this.triggerRadius);
		out.putString("Arena", this.arenaName);
		out.putBoolean("Phase2", isPhase2());
		out.putBoolean("Dormant", isDormant());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		super.readAdditionalSaveData(in);
		if (in.getInt("HomeY").isPresent()) {
			this.home = new BlockPos(in.getIntOr("HomeX", 0), in.getIntOr("HomeY", 0), in.getIntOr("HomeZ", 0));
		}
		this.arenaRadius = in.getDoubleOr("ArenaRadius", -1);
		this.triggerRadius = in.getDoubleOr("Trigger", -1);
		this.arenaName = in.getStringOr("Arena", "");
		setFlag(FLAG_PHASE2, in.getBooleanOr("Phase2", false));
		setFlag(FLAG_DORMANT, in.getBooleanOr("Dormant", false));
		updateSpeed();
	}

	// ------------------------------------------------------------------ barre de boss, musique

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

	// ------------------------------------------------------------------ dégâts reçus, mort

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (!source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			// Invulnérable pendant l'apparition, la transition et quand il est « caché » dans le Shakushi.
			if (this.action == KuroActions.INTRO || this.action == KuroActions.PHASE || isHidden() || isDormant()) {
				if (isDormant() && source.getEntity() instanceof Player) {
					wakeUp();
				}
				return false;
			}
			if (isExhausted()) {
				amount *= (float) KuroConfig.get().exhaustedDamageTaken;
			}
		}
		boolean hurt = super.hurtServer(level, source, amount);
		if (hurt && source.getEntity() instanceof Player p) {
			this.fighters.add(p.getUUID());
			// Esquive latérale (pas pendant une attaque)
			KuroConfig c = KuroConfig.get();
			double chance = isPhase2() ? c.dodgeChancePhase2 : c.dodgeChance;
			if (this.action == KuroActions.NONE && this.dodgeCd <= 0 && this.random.nextDouble() < chance && this.introDone) {
				dodge(level, p);
			}
		}
		return hurt;
	}

	@Override
	protected void tickDeath() {
		this.deathTime++;
		if (this.deathTime >= KuroActions.DEATH_LENGTH && !this.level().isClientSide() && !this.isRemoved()) {
			this.level().broadcastEntityEvent(this, (byte) 60);
			this.remove(Entity.RemovalReason.KILLED);
		}
	}

	@Override
	public void die(DamageSource source) {
		super.die(source);
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		this.bossBar.removeAllPlayers();
		setFlag(FLAG_HIDDEN, false);
		KuroConfig c = KuroConfig.get();
		Set<UUID> winners = new HashSet<>(this.fighters);
		if (source.getEntity() instanceof Player p) winners.add(p.getUUID());
		for (UUID id : winners) {
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
			if (p != null && p.level() == level && p.distanceTo(this) < radius() + 48) {
				StatSystem.rewardBoss(p, c.rewardXp, c.rewardBounty, c.rewardBerries, "Capitaine Kuro");
				p.setAttached(ModAttachments.KURO_DEFEATED, true);
			}
		}
		KuroArenas.onDefeated(level, this.arenaName);
		this.playSound(SoundEvents.WITHER_DEATH, 0.6F, 1.6F);
	}

	// ------------------------------------------------------------------ tick

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide()) {
			clientTick();
		}
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (this.home == null) {
			this.home = this.blockPosition();
		}
		this.bossBar.setProgress(this.getHealth() / this.getMaxHealth());
		this.bossBar.setVisible(!isDormant());
		if (this.globalCooldown > 0) this.globalCooldown--;
		if (this.doubleCd > 0) this.doubleCd--;
		if (this.nukiCd > 0) this.nukiCd--;
		if (this.shakushiCd > 0) this.shakushiCd--;
		if (this.ambushCd > 0) this.ambushCd--;
		if (this.dodgeCd > 0) this.dodgeCd--;
		if (this.exhaustedTicks > 0 && --this.exhaustedTicks == 0) setFlag(FLAG_EXHAUSTED, false);

		if (isDormant()) {
			Player p = level.getNearestPlayer(this, trigger());
			if (p != null && !p.isSpectator() && !p.isCreative()) {
				wakeUp();
			}
			return;
		}
		// passage en phase 2
		if (!isPhase2() && this.introDone && this.getHealth() <= this.getMaxHealth() * KuroConfig.get().phase2Threshold
				&& (this.action == KuroActions.NONE || this.action == KuroActions.CLAW_LEFT || this.action == KuroActions.CLAW_RIGHT)) {
			setFlag(FLAG_PHASE2, true);
			setFlag(FLAG_HIDDEN, false);
			updateSpeed();
			startAction(KuroActions.PHASE);
			this.bossBar.setColor(BossEvent.BossBarColor.PURPLE);
			this.bossBar.setName(Component.literal("Capitaine Kuro - « Je vais tous vous tuer. »"));
			this.playSound(SoundEvents.ENDERMAN_STARE, 1.6F, 0.6F);
		}
		// musique facultative
		String music = KuroConfig.get().music;
		if (!music.isEmpty() && this.getTarget() != null && --this.musicTimer <= 0) {
			this.musicTimer = Math.max(20, KuroConfig.get().musicSeconds * 20);
			Identifier id = Identifier.tryParse(music);
			if (id != null) {
				SoundEvent ev = SoundEvent.createVariableRangeEvent(id);
				for (ServerPlayer p : level.getPlayers(pl -> pl.distanceTo(this) < radius() + 16)) {
					level.playSound(null, p.getX(), p.getY(), p.getZ(), ev, SoundSource.RECORDS, 1.0F, 1.0F);
				}
			}
		}
	}

	/** Réveille Kuro : animation d'apparition puis combat. */
	public void wakeUp() {
		setFlag(FLAG_DORMANT, false);
		if (!this.introDone) {
			this.introDone = true;
			startAction(KuroActions.INTRO);
			this.playSound(SoundEvents.ENDERMAN_AMBIENT, 1.2F, 0.5F);
			if (this.level() instanceof ServerLevel level) {
				for (ServerPlayer p : level.getPlayers(pl -> pl.distanceTo(this) < radius() + 16)) {
					p.sendSystemMessage(Component.literal("§8Capitaine Kuro §7: §f« Vous êtes venus troubler mon plan... »"));
				}
			}
		}
	}

	// ------------------------------------------------------------------ outils

	/** Cibles valables d'une attaque : joueurs (hors créatif/spectateur) et toute créature qui le combat. */
	private boolean isFoe(LivingEntity e) {
		if (e == this || !e.isAlive() || e instanceof KuroEntity) return false;
		if (e instanceof Player p) return !p.isCreative() && !p.isSpectator();
		return e == this.getTarget() || e instanceof Mob m && m.getTarget() == this;
	}

	private Vec3 flatLook() {
		return Vec3.directionFromRotation(0.0F, this.getYRot());
	}

	/** Frappe en arc devant lui. @return nombre de cibles touchées */
	private int hitArc(ServerLevel level, double range, double minDot, float damage, double knock) {
		Vec3 look = flatLook();
		int n = 0;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(range, 1.5, range), this::isFoe)) {
			Vec3 to = e.position().subtract(this.position());
			double dist = to.horizontalDistance();
			if (dist > range + e.getBbWidth() * 0.5 || dist > 0.3 && to.normalize().dot(look) < minDot) continue;
			if (!this.hasLineOfSight(e)) continue;
			if (e.hurtServer(level, this.damageSources().mobAttack(this), damage)) {
				Vec3 push = to.horizontalDistanceSqr() > 1e-4 ? new Vec3(to.x, 0, to.z).normalize() : look;
				e.push(push.x * knock, 0.15 + knock * 0.15, push.z * knock);
				e.needsSync = true;
				level.sendParticles(ParticleTypes.CRIT, e.getX(), e.getY() + e.getBbHeight() * 0.6, e.getZ(), 10, 0.25, 0.3, 0.25, 0.3);
				level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, e.getX(), e.getY() + e.getBbHeight() * 0.6, e.getZ(), 3, 0.2, 0.2, 0.2, 0.1);
				n++;
			}
		}
		return n;
	}

	/** Frappe autour d'un point. */
	private int hitAround(ServerLevel level, Vec3 c, double radius, float damage, double knock) {
		int n = 0;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(radius, 2.0, radius), this::isFoe)) {
			Vec3 to = e.position().subtract(c);
			if (to.horizontalDistance() > radius + e.getBbWidth() * 0.5 || Math.abs(e.getY() - c.y) > 2.5) continue;
			if (e.hurtServer(level, this.damageSources().mobAttack(this), damage)) {
				Vec3 push = to.horizontalDistanceSqr() > 1e-4 ? new Vec3(to.x, 0, to.z).normalize() : Vec3.ZERO;
				e.push(push.x * knock, 0.2 + knock * 0.2, push.z * knock);
				e.needsSync = true;
				level.sendParticles(ParticleTypes.CRIT, e.getX(), e.getY() + 1.0, e.getZ(), 12, 0.3, 0.4, 0.3, 0.35);
				n++;
			}
		}
		return n;
	}

	/**
	 * Place sûre près de « want » : jamais dans un bloc, toujours sur un sol (cherché 2 blocs au-dessus et 4 en dessous),
	 * dans l'arène. null s'il n'y en a pas.
	 */
	private Vec3 safeSpot(ServerLevel level, Vec3 want) {
		if (!inArena(want, 0.0)) return null;
		for (int dy = 2; dy >= -4; dy--) {
			Vec3 p = new Vec3(want.x, Math.floor(want.y) + dy, want.z);
			AABB box = this.getDimensions(this.getPose()).makeBoundingBox(p);
			if (!level.noCollision(this, box)) continue;
			BlockPos below = BlockPos.containing(p.x, p.y - 0.5, p.z);
			if (level.getBlockState(below).isFaceSturdy(level, below, net.minecraft.core.Direction.UP)
					&& level.getFluidState(BlockPos.containing(p)).isEmpty()) {
				return p;
			}
		}
		return null;
	}

	/** Le trajet direct (au niveau du torse) n'est pas coupé par un mur. */
	private boolean clearPath(ServerLevel level, Vec3 from, Vec3 to) {
		Vec3 a = from.add(0, 1.2, 0), b = to.add(0, 1.2, 0);
		return level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() == HitResult.Type.MISS;
	}

	/** Déplacement éclair avec traînée et images rémanentes. @return vrai si le déplacement a eu lieu */
	private boolean blink(ServerLevel level, Vec3 to) {
		Vec3 from = this.position();
		if (!clearPath(level, from, to)) return false;
		fx(level, KuroFxPayload.TRAIL, from, to);
		this.teleportTo(to.x, to.y, to.z);
		this.getNavigation().stop();
		level.sendParticles(ParticleTypes.CLOUD, from.x, from.y + 0.1, from.z, 6, 0.3, 0.05, 0.3, 0.02);
		level.sendParticles(ParticleTypes.CLOUD, to.x, to.y + 0.1, to.z, 6, 0.3, 0.05, 0.3, 0.02);
		this.playSound(SoundEvents.PHANTOM_FLAP, 1.0F, 1.8F);
		return true;
	}

	private void fx(ServerLevel level, int kind, Vec3 a, Vec3 b) {
		KuroFxPayload payload = new KuroFxPayload(this.getId(), kind, a.x, a.y, a.z, b.x, b.y, b.z);
		for (ServerPlayer p : level.getPlayers(pl -> pl.distanceToSqr(this) < 96 * 96)) {
			ServerPlayNetworking.send(p, payload);
		}
	}

	private void shake(ServerLevel level, Vec3 c, double radius, int ticks, int intensity) {
		for (ServerPlayer p : level.getPlayers(pl -> pl.position().distanceTo(c) < radius)) {
			ServerPlayNetworking.send(p, new WadoShakePayload(ticks, intensity));
		}
	}

	private void bladeSound(float pitch) {
		this.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.2F, pitch);
		this.playSound(SoundEvents.TRIDENT_HIT, 0.7F, 1.6F + this.random.nextFloat() * 0.3F);
	}

	private int cd(int base) {
		return isPhase2() ? (int) Math.round(base * KuroConfig.get().phase2CooldownFactor) : base;
	}

	private void exhaust(int ticks) {
		this.exhaustedTicks = ticks;
		setFlag(FLAG_EXHAUSTED, true);
	}

	// ------------------------------------------------------------------ esquive

	private void dodge(ServerLevel level, LivingEntity attacker) {
		Vec3 away = this.position().subtract(attacker.position());
		Vec3 side = new Vec3(-away.z, 0, away.x).normalize().scale(this.random.nextBoolean() ? 3.5 : -3.5);
		Vec3 spot = safeSpot(level, this.position().add(side).add(away.normalize().scale(1.0)));
		if (spot != null && blink(level, spot)) {
			startAction(KuroActions.DODGE);
			this.dodgeCd = KuroConfig.get().dodgeCooldown;
		}
	}

	// ------------------------------------------------------------------ IA

	private void think(ServerLevel level) {
		KuroConfig c = KuroConfig.get();
		LivingEntity target = this.getTarget();
		if (this.home == null) {
			this.home = this.blockPosition();
		}

		// ---- action en cours
		if (this.action != KuroActions.NONE) {
			this.actionTick++;
			runAction(level, target);
			if (this.action != KuroActions.NONE && this.actionTick >= this.actionLength) {
				finishAction(level, target);
			}
			return;
		}

		// ---- hors de l'arène / sans cible : retour au poste, soin
		if (target == null || !target.isAlive() || !inArena(target.position(), 6.0)) {
			if (target != null) this.setTarget(null);
			this.idleTicks++;
			Vec3 h = Vec3.atBottomCenterOf(this.home);
			if (this.position().distanceTo(h) > 3.0) {
				if (this.position().distanceTo(h) > radius() * 0.6) {
					Vec3 spot = safeSpot(level, this.position().add(h.subtract(this.position()).normalize().scale(8.0)));
					if (spot != null && this.tickCount % 30 == 0) blink(level, spot);
				}
				this.getNavigation().moveTo(h.x, h.y, h.z, 0.9);
			}
			if (this.idleTicks > c.resetTicks && this.getHealth() < this.getMaxHealth()) {
				this.setHealth(this.getMaxHealth());
				this.fighters.clear();
			}
			if (this.idleTicks % 220 == 120 && this.introDone) startAction(KuroActions.GLASSES);
			return;
		}
		this.idleTicks = 0;
		if (!this.introDone) {   // premier adversaire : animation d'apparition
			wakeUp();
			return;
		}
		if (target instanceof Player p) this.fighters.add(p.getUUID());

		this.getLookControl().setLookAt(target, 40.0F, 40.0F);
		double dist = this.distanceTo(target);

		// ---- choix d'une attaque
		if (this.globalCooldown <= 0 && this.hasLineOfSight(target)) {
			int choice = chooseAttack(dist);
			if (choice != KuroActions.NONE) {
				beginAttack(level, choice, target);
				return;
			}
		}

		// ---- déplacements : tourne autour de la cible à bonne distance, pas latéraux, change de sens
		if (--this.strafeTimer <= 0 || this.horizontalCollision) {
			this.strafeTimer = 25 + this.random.nextInt(40);
			this.strafeDir = -this.strafeDir;
		}
		double want = this.globalCooldown < 8 ? 2.6 : 4.5;
		if (dist > 9.0 || !this.hasLineOfSight(target)) {
			this.getNavigation().moveTo(target, 1.15);
		} else {
			this.getNavigation().stop();
			float forward = dist > want + 0.8 ? 0.8F : dist < want - 0.8 ? -0.6F : 0.0F;
			this.getMoveControl().strafe(forward, 0.7F * this.strafeDir);
			this.setYRot(this.getYHeadRot());
		}
	}

	/** Choisit une attaque selon la distance, les recharges, en évitant de répéter la précédente. */
	private int chooseAttack(double dist) {
		boolean p2 = isPhase2();
		List<int[]> options = new ArrayList<>(); // {attaque, poids}
		if (dist < 3.4) {
			options.add(new int[] {this.random.nextBoolean() ? KuroActions.CLAW_RIGHT : KuroActions.CLAW_LEFT, 6});
			if (this.doubleCd <= 0) options.add(new int[] {KuroActions.DOUBLE, p2 ? 6 : 4});
		}
		if (this.nukiCd <= 0 && dist > 3.0 && dist < 16.0) options.add(new int[] {KuroActions.NUKI_ASHI, p2 ? 9 : 5});
		if (this.shakushiCd <= 0 && dist < KuroConfig.get().shakushiRadius) options.add(new int[] {KuroActions.SHAKUSHI, p2 ? 6 : 4});
		if (this.ambushCd <= 0 && dist < 11.0) options.add(new int[] {KuroActions.AMBUSH, p2 ? 5 : 3});
		int total = 0;
		for (int[] o : options) {
			if (o[0] == this.lastAttack && options.size() > 1) o[1] = 1;
			total += o[1];
		}
		if (total == 0) return KuroActions.NONE;
		int r = this.random.nextInt(total);
		for (int[] o : options) {
			r -= o[1];
			if (r < 0) return o[0];
		}
		return KuroActions.NONE;
	}

	private void beginAttack(ServerLevel level, int type, LivingEntity target) {
		KuroConfig c = KuroConfig.get();
		this.lastAttack = type;
		startAction(type);
		switch (type) {
			case KuroActions.DOUBLE -> this.doubleCd = cd(c.doubleCooldown);
			case KuroActions.NUKI_ASHI -> {
				this.nukiCd = isPhase2() ? c.nukiAshiCooldownPhase2 : c.nukiAshiCooldown;
				this.playSound(SoundEvents.CAT_HISS_BABY.value(), 0.9F, 0.7F);
			}
			case KuroActions.SHAKUSHI -> {
				this.shakushiCd = cd(c.shakushiCooldown);
				this.zoneCenter = this.position();
				this.strikesLeft = isPhase2() ? c.shakushiStrikesPhase2 : c.shakushiStrikes;
				this.pendingStrike = null;
				this.playSound(SoundEvents.CAT_HISS_BABY.value(), 1.4F, 0.5F);
				for (ServerPlayer p : level.getPlayers(pl -> pl.position().distanceTo(this.zoneCenter) < c.shakushiRadius + 8)) {
					p.sendSystemMessage(Component.literal("§c§lShakushi ! §7Sors du cercle !"), true);
				}
			}
			case KuroActions.AMBUSH -> {
				this.ambushCd = cd(c.ambushCooldown);
				this.ambushTarget = target;
				Vec3 off = this.position().subtract(target.position());
				this.ambushAngle = Math.atan2(off.z, off.x);
				this.playSound(SoundEvents.CAT_HISS_BABY.value(), 1.2F, 0.9F);
			}
			default -> {}
		}
	}

	private void runAction(ServerLevel level, LivingEntity target) {
		KuroConfig c = KuroConfig.get();
		int t = this.actionTick;
		if (target != null && this.action != KuroActions.SHAKUSHI && this.action != KuroActions.AMBUSH
				&& (this.action != KuroActions.CLAW_LEFT && this.action != KuroActions.CLAW_RIGHT || t < KuroActions.CLAW_HIT - 2)) {
			this.getLookControl().setLookAt(target, 30.0F, 30.0F);
			faceTowards(target.position());
		}
		Vec3 look = flatLook();
		Vec3 chest = this.position().add(0, 1.4, 0);
		switch (this.action) {
			case KuroActions.CLAW_RIGHT, KuroActions.CLAW_LEFT -> {
				if (t == 4) this.playSound(SoundEvents.ARMOR_EQUIP_IRON.value(), 0.8F, 1.6F);
				if (t == KuroActions.CLAW_HIT) {
					fx(level, KuroFxPayload.SLASH, chest.add(look.scale(1.6)), look.scale(this.action == KuroActions.CLAW_RIGHT ? 1 : -1));
					bladeSound(1.3F);
					hitArc(level, 3.6, -0.2, (float) c.clawDamage, 0.5);
				}
			}
			case KuroActions.DOUBLE -> {
				if (t == KuroActions.DOUBLE_HIT1 || t == KuroActions.DOUBLE_HIT2) {
					fx(level, KuroFxPayload.SLASH, chest.add(look.scale(1.6)), look.scale(t == KuroActions.DOUBLE_HIT1 ? 1 : -1));
					bladeSound(t == KuroActions.DOUBLE_HIT1 ? 1.2F : 1.4F);
					hitArc(level, 3.6, -0.1, (float) c.doubleSlashDamage, 0.2);
				}
				if (t == KuroActions.DOUBLE_HIT2 + 3) this.playSound(SoundEvents.ANVIL_PLACE, 0.4F, 2.0F); // croisement des lames
				if (t == KuroActions.DOUBLE_CROSS) {
					fx(level, KuroFxPayload.CROSS, chest.add(look.scale(1.8)), look);
					bladeSound(0.9F);
					this.playSound(SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, 0.6F, 1.8F);
					hitArc(level, 4.0, 0.0, (float) c.doubleCrossDamage, 1.1);
					exhaust(16);
				}
			}
			case KuroActions.NUKI_ASHI -> {
				if (t < KuroActions.NUKI_DASH) {
					level.sendParticles(ParticleTypes.POOF, this.getX(), this.getY() + 0.1, this.getZ(), 2, 0.3, 0.02, 0.3, 0.01); // indice
				}
				if (t == KuroActions.NUKI_DASH && target != null) {
					Vec3 tp = target.position();
					Vec3 dir = tp.subtract(this.position());
					dir = new Vec3(dir.x, 0, dir.z).normalize();
					double side = (this.random.nextBoolean() ? 1 : -1) * (0.8 + this.random.nextDouble() * 0.8);
					Vec3 sideV = new Vec3(-dir.z, 0, dir.x);
					Vec3 want = tp.subtract(dir.scale(1.3)).add(sideV.scale(side));
					Vec3 spot = safeSpot(level, want);
					if (spot == null) spot = safeSpot(level, tp.subtract(dir.scale(1.6)));
					if (spot == null || !blink(level, spot)) {
						this.actionTick = this.actionLength; // impossible : il annule
						return;
					}
					faceTowards(tp);
				}
				if (t == KuroActions.NUKI_HIT) {
					fx(level, KuroFxPayload.SLASH, chest.add(look.scale(1.4)), look);
					bladeSound(1.5F);
					hitArc(level, 3.2, -0.3, (float) c.nukiAshiDamage, 0.6);
				}
			}
			case KuroActions.SHAKUSHI -> runShakushi(level, target, t);
			case KuroActions.AMBUSH -> runAmbush(level, t);
			case KuroActions.INTRO, KuroActions.PHASE -> {
				if (t == 18) this.playSound(SoundEvents.SPYGLASS_USE, 1.0F, 0.8F);                 // il ajuste ses lunettes
				if (this.action == KuroActions.PHASE && t == 34) {
					this.playSound(SoundEvents.CAT_HISS_BABY.value(), 1.6F, 0.6F);
					for (ServerPlayer p : level.getPlayers(pl -> pl.distanceTo(this) < radius() + 16)) {
						p.sendSystemMessage(Component.literal("§8Capitaine Kuro §7: §f« Ce plan m'a coûté trois ans. Personne ne le ruinera. »"));
					}
					fx(level, KuroFxPayload.SHAKE, this.position(), new Vec3(3, 12, 0));
				}
			}
			case KuroActions.GLASSES -> {
				if (t == 14) this.playSound(SoundEvents.SPYGLASS_USE, 0.6F, 0.9F);
			}
			default -> {}
		}
	}

	private void runShakushi(ServerLevel level, LivingEntity target, int t) {
		KuroConfig c = KuroConfig.get();
		double radius = c.shakushiRadius + (isPhase2() ? 1.0 : 0.0);
		int step = isPhase2() ? KuroActions.SHAKUSHI_STEP_PHASE2 : KuroActions.SHAKUSHI_STEP;
		if (t < KuroActions.SHAKUSHI_TELL) {
			if (t % 6 == 0) fx(level, KuroFxPayload.ZONE, this.zoneCenter, new Vec3(radius, 0, 0));
			if (t % 4 == 0) level.sendParticles(ParticleTypes.SMOKE, this.getX(), this.getY() + 0.2, this.getZ(), 6, 0.4, 0.05, 0.4, 0.01);
			return;
		}
		if (t == KuroActions.SHAKUSHI_TELL) {
			setFlag(FLAG_HIDDEN, true);
			fx(level, KuroFxPayload.GHOST, this.position(), new Vec3(this.yBodyRot, 0, 0));
			this.playSound(SoundEvents.PHANTOM_SWOOP, 1.4F, 1.6F);
		}
		int k = t - KuroActions.SHAKUSHI_TELL;
		if (this.strikesLeft > 0 && k % step == 0) {
			// 1) le coup marqué au pas précédent tombe
			if (this.pendingStrike != null) {
				Vec3 p = this.pendingStrike;
				fx(level, KuroFxPayload.TRAIL, this.position(), p);
				this.teleportTo(p.x, p.y, p.z);
				fx(level, KuroFxPayload.SLASH, p.add(0, 1.2, 0), new Vec3(this.random.nextDouble() - 0.5, 0, this.random.nextDouble() - 0.5));
				fx(level, KuroFxPayload.GHOST, p, new Vec3(this.random.nextFloat() * 360.0F, 0, 0));
				bladeSound(1.2F + this.random.nextFloat() * 0.5F);
				hitAround(level, p, 1.9, (float) (isPhase2() ? c.shakushiDamagePhase2 : c.shakushiDamage), 0.5);
				shake(level, this.zoneCenter, radius + 2, 4, 2);
				level.sendParticles(ParticleTypes.CLOUD, p.x, p.y + 0.1, p.z, 5, 0.4, 0.05, 0.4, 0.03);
				this.strikesLeft--;
			}
			// 2) le coup suivant est choisi et marqué au sol (indice : on a un instant pour bouger)
			if (this.strikesLeft > 0) {
				Vec3 want;
				List<ServerPlayer> inside = level.getPlayers(pl -> !pl.isCreative() && !pl.isSpectator()
						&& pl.position().distanceTo(this.zoneCenter) < radius);
				if (!inside.isEmpty() && this.random.nextFloat() < 0.65F) {
					ServerPlayer victim = inside.get(this.random.nextInt(inside.size()));
					want = victim.position().add(this.random.nextGaussian() * 0.9, 0, this.random.nextGaussian() * 0.9);
				} else {
					double a = this.random.nextDouble() * Mth.TWO_PI, r = Math.sqrt(this.random.nextDouble()) * radius;
					want = this.zoneCenter.add(Math.cos(a) * r, 0, Math.sin(a) * r);
				}
				Vec3 spot = safeSpot(level, want);
				this.pendingStrike = spot != null && spot.distanceTo(this.zoneCenter) <= radius + 0.5 ? spot : this.zoneCenter;
				fx(level, KuroFxPayload.MARK, this.pendingStrike, Vec3.ZERO);
			} else {
				this.pendingStrike = null;
			}
		}
		if (this.strikesLeft <= 0 && isHidden()) {
			// il réapparaît au centre, essoufflé : fenêtre de contre-attaque
			Vec3 back = safeSpot(level, this.zoneCenter);
			if (back != null) {
				fx(level, KuroFxPayload.TRAIL, this.position(), back);
				this.teleportTo(back.x, back.y, back.z);
			}
			setFlag(FLAG_HIDDEN, false);
			level.sendParticles(ParticleTypes.CLOUD, this.getX(), this.getY() + 0.2, this.getZ(), 12, 0.5, 0.1, 0.5, 0.04);
			this.playSound(SoundEvents.PHANTOM_FLAP, 1.2F, 0.8F);
			exhaust(40);
			// la séquence de récupération démarre maintenant
			this.actionTick = this.actionLength - KuroActions.SHAKUSHI_RECOVER;
		}
	}

	private void runAmbush(ServerLevel level, int t) {
		LivingEntity target = this.ambushTarget;
		if (target == null || !target.isAlive()) {
			this.actionTick = this.actionLength;
			return;
		}
		Vec3 tp = target.position();
		if (t < KuroActions.AMBUSH_CIRCLE) {
			// course circulaire très rapide, changement de sens à mi-parcours
			double speed = (isPhase2() ? 0.42 : 0.33) * (t < KuroActions.AMBUSH_CIRCLE / 2 ? 1 : -1);
			this.ambushAngle += speed;
			Vec3 want = tp.add(Math.cos(this.ambushAngle) * 5.0, 0, Math.sin(this.ambushAngle) * 5.0);
			Vec3 spot = safeSpot(level, want);
			if (spot != null && clearPath(level, this.position(), spot)) {
				this.teleportTo(spot.x, spot.y, spot.z);
				if (t % 2 == 0) fx(level, KuroFxPayload.GHOST, spot, new Vec3(this.yBodyRot, 0, 0));
				level.sendParticles(ParticleTypes.CLOUD, spot.x, spot.y + 0.05, spot.z, 1, 0.2, 0.0, 0.2, 0.01);
			}
			faceTowards(tp.add(Math.cos(this.ambushAngle + Math.PI / 2 * Math.signum(speed)) * 5.0, 0,
					Math.sin(this.ambushAngle + Math.PI / 2 * Math.signum(speed)) * 5.0));
			if (t % 8 == 0) this.playSound(SoundEvents.PHANTOM_FLAP, 0.8F, 2.0F);
			return;
		}
		if (t == KuroActions.AMBUSH_CIRCLE) {
			// il se place derrière sa cible (ou sur le côté), bras levés : l'indice pour réagir
			Vec3 behind = tp.subtract(Vec3.directionFromRotation(0, target.getYRot()).scale(3.2));
			Vec3 spot = safeSpot(level, behind);
			if (spot != null) blink(level, spot);
			this.playSound(SoundEvents.CAT_HISS_BABY.value(), 1.6F, 0.6F);
		}
		if (t <= KuroActions.AMBUSH_RAISE) faceTowards(tp);
		if (t == KuroActions.AMBUSH_RAISE) {
			Vec3 dir = tp.subtract(this.position());
			Vec3 spot = safeSpot(level, tp.subtract(new Vec3(dir.x, 0, dir.z).normalize().scale(1.4)));
			if (spot != null) blink(level, spot);
			faceTowards(tp);
		}
		if (t == KuroActions.AMBUSH_HIT) {
			Vec3 c = this.position().add(flatLook().scale(1.4));
			hitAround(level, c, 3.2, (float) KuroConfig.get().ambushDamage, 1.3);
			fx(level, KuroFxPayload.CROSS, c.add(0, 1.3, 0), flatLook());
			fx(level, KuroFxPayload.SHOCKWAVE, c, new Vec3(5.5, 0, 0));
			shake(level, c, 10, 10, 4);
			bladeSound(0.7F);
			this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 0.8F, 1.6F);
			exhaust(36);
		}
	}

	private void finishAction(ServerLevel level, LivingEntity target) {
		int done = this.action;
		this.action = KuroActions.NONE;
		setFlag(FLAG_HIDDEN, false);
		this.globalCooldown = cd(KuroConfig.get().globalCooldown) + (done == KuroActions.SHAKUSHI || done == KuroActions.AMBUSH ? 20 : 0);
		// combos de la phase 2
		if (isPhase2() && target != null && target.isAlive()) {
			if ((done == KuroActions.CLAW_LEFT || done == KuroActions.CLAW_RIGHT) && this.random.nextFloat() < 0.45F) {
				if (this.distanceTo(target) < 3.5) {
					beginAttack(level, done == KuroActions.CLAW_LEFT ? KuroActions.CLAW_RIGHT : KuroActions.CLAW_LEFT, target);
				} else if (this.nukiCd <= 0) {
					beginAttack(level, KuroActions.NUKI_ASHI, target);
				}
			} else if (done == KuroActions.NUKI_ASHI && this.random.nextFloat() < 0.4F && this.distanceTo(target) < 3.5) {
				beginAttack(level, KuroActions.CLAW_RIGHT, target);
			}
		}
	}

	private void faceTowards(Vec3 p) {
		double dx = p.x - this.getX(), dz = p.z - this.getZ();
		float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
		this.setYRot(yaw);
		this.setYHeadRot(yaw);
		this.yBodyRot = yaw;
	}

	/** Le cerveau : tourne à chaque tick, gère attaques et déplacements. */
	private static final class BrainGoal extends Goal {
		private final KuroEntity kuro;

		BrainGoal(KuroEntity kuro) {
			this.kuro = kuro;
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			return !this.kuro.isDormant() && this.kuro.isAlive();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			if (this.kuro.level() instanceof ServerLevel level) {
				this.kuro.think(level);
			}
		}
	}

	// ------------------------------------------------------------------ client : images rémanentes

	private void clientTick() {
		Vec3 now = this.position();
		if (this.lastClientPos != null) {
			double d = now.distanceTo(this.lastClientPos);
			if (d > 0.7 && d < 24) {
				addGhostLine(this.lastClientPos, now, 9);
			}
		}
		this.lastClientPos = now;
		this.ghosts.removeIf(g -> this.tickCount - g.bornTick > g.life);
	}

	/** Ajoute des images rémanentes le long d'un trajet (client). */
	public void addGhostLine(Vec3 from, Vec3 to, int life) {
		double d = from.distanceTo(to);
		int n = Math.min(10, Math.max(1, (int) (d / 1.1)));
		for (int i = 0; i < n; i++) {
			Vec3 p = from.lerp(to, (i + 0.5) / n);
			addGhost(p, this.yBodyRot, life - (n - i) / 2);
		}
	}

	public void addGhost(Vec3 p, float bodyRot, int life) {
		if (this.ghosts.size() > 48) this.ghosts.remove(0);
		this.ghosts.add(new Ghost(p.x, p.y, p.z, bodyRot, this.clientAction(0), this.clientActionTime(0),
				this.walkAnimation.position(), this.tickCount, Math.max(3, life)));
	}
}
