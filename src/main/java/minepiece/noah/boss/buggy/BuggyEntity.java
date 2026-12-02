package minepiece.noah.boss.buggy;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.ability.bara.BaraState;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.entity.NpcEntity;
import minepiece.noah.item.ModItems;
import minepiece.noah.stats.StatSystem;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Baggy le Clown : capitaine pirate d'East Blue, mangeur du Bara Bara no Mi (le corps se sépare en morceaux).
 * Hostile, il se bat aux couteaux (trois entre les doigts) et utilise les mêmes techniques que le joueur qui a ce fruit
 * (mêmes animations : client/bara, appliquées à son modèle par NpcRenderer) :
 *  - les lames (épées, sabres, haches) passent entre les morceaux de son corps : presque aucun dégât (90 % de moins),
 *    sauf avec le Haki de l'Armement ; les coups contondants, les flèches, les explosions... le touchent normalement ;
 *  - Bara Bara Hô (poing fusée) : à distance, il lance sa main armée de couteaux sur sa cible ;
 *  - Bara Bara Festival : de près, sa tête et ses bras tournoient autour de lui et frappent tout ce qui est proche ;
 *  - Boulet Baggy : de loin, il lance un boulet qui explose (sans casser de blocs).
 * Pendant une technique, il ne bouge plus et n'attaque pas au corps à corps. Il lâche des boulets Baggy en mourant.
 */
public class BuggyEntity extends NpcEntity {
	/** Échelle du rendu (NpcModels.BUGGY). */
	public static final float SCALE = 1.02F;

	private static final DustParticleOptions RED = new DustParticleOptions(0xD8301E, 1.2F);
	private static final DustParticleOptions ORANGE = new DustParticleOptions(0xFF8A2A, 1.0F);

	/** Portée du poing fusée et du lancer de boulet (blocs). */
	static final double ROCKET_MIN = 4.0, ROCKET_MAX = 13.0, BALL_MIN = 6.0, BALL_MAX = 20.0;
	/** Rayon du Festival (blocs) : les morceaux tournent à cette distance, les coups portent un peu au-delà. */
	static final float FESTIVAL_RADIUS = 2.2F;
	static final double FESTIVAL_REACH = 3.2;
	static final float ROCKET_DAMAGE = 8.0F, FESTIVAL_DAMAGE = 4.0F;
	/** Part des dégâts tranchants qui passent (le reste traverse les morceaux). */
	static final float SLASH_FACTOR = 0.1F;

	private int rocketCooldown = 40, festivalCooldown = 80, ballCooldown = 100, laughCooldown;
	private LivingEntity rocketTarget;
	private final Set<UUID> hit = new HashSet<>();

	public BuggyEntity(EntityType<? extends PathfinderMob> type, Level level) {
		super(type, level);
	}

	@Override
	protected Behavior behavior() {
		return Behavior.HOSTILE;
	}

	@Override
	protected double chaseSpeed() {
		return 1.15;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return stats(240.0, 9.0, 6.0, 0.28, 0.4);
	}

	/** Technique en cours (ou null). */
	public BaraState bara() {
		return this.getAttached(ModAttachments.BARA);
	}

	private boolean busy() {
		BaraState s = this.bara();
		return s != null && s.action() != BaraState.SPLIT;
	}

	// ------------------------------------------------------------------ passif : insensible aux lames

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (amount > 0 && isSlash(source)) {
			// la lame passe entre les morceaux : le corps se sépare un instant, puis se rassemble
			level.sendParticles(RED, this.getX(), this.getY() + 1.1, this.getZ(), 8, 0.3, 0.35, 0.3, 0.0);
			level.sendParticles(ORANGE, this.getX(), this.getY() + 1.1, this.getZ(), 6, 0.3, 0.35, 0.3, 0.0);
			this.playSound(SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.8F, 1.6F);
			if (this.bara() == null) this.setAttached(ModAttachments.BARA, new BaraState(BaraState.SPLIT, level.getGameTime(), 0, 0, 0, 0, 0, 0));
			if (this.laughCooldown <= 0 && source.getEntity() instanceof Player p) {
				this.laughCooldown = 200;
				this.playSound(SoundEvents.WITCH_CELEBRATE, 1.2F, 0.75F);
				p.sendSystemMessage(Component.literal("§cBaggy §7: §f« Gyahahaha ! Les sabres ne me font rien, je suis un homme-découpable ! »"));
			}
			amount *= SLASH_FACTOR;
		}
		return super.hurtServer(level, source, amount);
	}

	/** Coup porté avec une lame (épée, sabre, hache) sans Haki de l'Armement. */
	static boolean isSlash(DamageSource source) {
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || source.is(DamageTypeTags.IS_EXPLOSION) || source.is(DamageTypeTags.IS_PROJECTILE)) {
			return false;
		}
		if (!(source.getDirectEntity() instanceof LivingEntity attacker) || source.getDirectEntity() != source.getEntity()) return false;
		ItemStack weapon = attacker.getMainHandItem();
		if (!StatSystem.isSword(weapon) && !weapon.is(ItemTags.AXES)) return false;
		if (attacker instanceof Player p) {
			Integer flags = p.getAttached(ModAttachments.HAKI_FLAGS);
			if (flags != null && (flags & 1) != 0) return false;   // Haki de l'Armement : touche le vrai corps
		}
		return true;
	}

	// ------------------------------------------------------------------ techniques

	@Override
	public boolean doHurtTarget(ServerLevel level, Entity target) {
		return !this.busy() && super.doHurtTarget(level, target);
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (this.rocketCooldown > 0) this.rocketCooldown--;
		if (this.festivalCooldown > 0) this.festivalCooldown--;
		if (this.ballCooldown > 0) this.ballCooldown--;
		if (this.laughCooldown > 0) this.laughCooldown--;
		BaraState s = this.bara();
		if (s != null) {
			int t = (int) (level.getGameTime() - s.start());
			if (s.action() != BaraState.SPLIT) {
				this.getNavigation().stop();
				LivingEntity target = this.getTarget();
				if (target != null) this.getLookControl().setLookAt(target, 30.0F, 30.0F);
			}
			switch (s.action()) {
				case BaraState.ROCKET -> this.tickRocket(level, s, t);
				case BaraState.FESTIVAL -> this.tickFestival(level, t);
				default -> {}
			}
			if (t >= BaraState.length(s.action(), 0)) {
				if (s.action() != BaraState.SPLIT) {
					this.burst(level, this.position().add(0, 1.2, 0), 10);   // les morceaux se rassemblent
					this.playSound(SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1.0F, 1.3F);
				}
				this.removeAttached(ModAttachments.BARA);
				this.rocketTarget = null;
			}
			if (s.action() != BaraState.SPLIT) return;
		}
		LivingEntity target = this.getTarget();
		if (target == null || !target.isAlive() || !this.getSensing().hasLineOfSight(target)) return;
		double d = this.distanceTo(target);
		if (d < FESTIVAL_REACH - 0.4 && this.festivalCooldown <= 0) {
			this.start(level, BaraState.FESTIVAL, this.getYRot(), 0.0F, FESTIVAL_RADIUS);
			this.festivalCooldown = 200 + this.random.nextInt(80);
			this.hit.clear();
			this.playSound(SoundEvents.WITCH_CELEBRATE, 1.3F, 0.7F);
			this.say(level, "Bara Bara Festival !");
		} else if (d >= BALL_MIN && d <= BALL_MAX && this.ballCooldown <= 0 && (d > ROCKET_MAX || this.random.nextBoolean())) {
			this.throwBall(level, target);
			this.ballCooldown = 140 + this.random.nextInt(80);
			this.rocketCooldown = Math.max(this.rocketCooldown, 30);
		} else if (d >= ROCKET_MIN && d <= ROCKET_MAX && this.rocketCooldown <= 0) {
			this.startRocket(level, target);
			this.rocketCooldown = 70 + this.random.nextInt(40);
		}
	}

	private void start(ServerLevel level, int action, float yaw, float pitch, float dist) {
		this.setAttached(ModAttachments.BARA, new BaraState(action, level.getGameTime(), yaw, pitch, dist, 0, 0, 0));
	}

	/** Épaule droite (départ du poing) : même hauteur que pour le joueur, à l'échelle de Baggy. */
	private Vec3 shoulder() {
		return this.position().add(0, 1.38 * SCALE, 0);
	}

	private void startRocket(ServerLevel level, LivingEntity target) {
		Vec3 from = this.shoulder();
		Vec3 to = target.position().add(0, target.getBbHeight() * 0.55, 0);
		Vec3 dir = to.subtract(from);
		float yaw = (float) (Mth.atan2(dir.z, dir.x) * Mth.RAD_TO_DEG) - 90.0F;
		float pitch = (float) -(Mth.atan2(dir.y, dir.horizontalDistance()) * Mth.RAD_TO_DEG);
		float dist = (float) Math.min(ROCKET_MAX, from.distanceTo(to));
		this.setYRot(yaw);
		this.setYBodyRot(yaw);
		this.setYHeadRot(yaw);
		this.rocketTarget = target;
		this.start(level, BaraState.ROCKET, yaw, pitch, dist);
		this.say(level, "Bara Bara Hô !");
	}

	private void tickRocket(ServerLevel level, BaraState s, int t) {
		if (t == BaraState.ROCKET_LAUNCH) {
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.HOSTILE, 0.9F, 1.3F);
			this.burst(level, this.shoulder(), 6);
		}
		if (t != BaraState.ROCKET_REACH) return;
		Vec3 dir = Vec3.directionFromRotation(s.pitch(), s.yaw());
		Vec3 fist = this.shoulder().add(dir.scale(s.dist()));
		boolean any = false;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(fist, fist).inflate(1.6),
				e -> e != this && e.isAlive() && !(e instanceof BuggyEntity))) {
			if (e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
			if (e != this.rocketTarget && e.getBoundingBox().inflate(0.4).distanceToSqr(fist) > 0.6) continue;
			if (e.hurtServer(level, this.damageSources().mobAttack(this), ROCKET_DAMAGE)) {
				e.push(dir.x * 0.8, 0.25, dir.z * 0.8);
				e.needsSync = true;
				any = true;
			}
		}
		if (any) {
			level.sendParticles(ParticleTypes.CRIT, fist.x, fist.y, fist.z, 14, 0.3, 0.3, 0.3, 0.4);
			level.playSound(null, fist.x, fist.y, fist.z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.HOSTILE, 1.2F, 0.9F);
		} else {
			level.sendParticles(ParticleTypes.POOF, fist.x, fist.y, fist.z, 4, 0.1, 0.1, 0.1, 0.02);
			level.playSound(null, fist.x, fist.y, fist.z, SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.HOSTILE, 1.0F, 1.2F);
		}
		level.sendParticles(ORANGE, fist.x, fist.y, fist.z, 10, 0.25, 0.25, 0.25, 0.0);
	}

	private void tickFestival(ServerLevel level, int t) {
		if (t % 10 == 0 && t >= 10 && t <= 60) {
			this.hit.clear();
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 1.0F, 1.4F);
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(FESTIVAL_REACH, 2.0, FESTIVAL_REACH),
					e -> e != this && e.isAlive() && !(e instanceof BuggyEntity))) {
				if (e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
				Vec3 to = e.position().subtract(this.position());
				double d = to.horizontalDistance();
				if (d > FESTIVAL_REACH || !this.hit.add(e.getUUID())) continue;
				if (e.hurtServer(level, this.damageSources().mobAttack(this), FESTIVAL_DAMAGE)) {
					Vec3 n = d > 0.01 ? new Vec3(to.x / d, 0, to.z / d) : Vec3.ZERO;
					e.push(n.x * 0.45, 0.15, n.z * 0.45);
					e.needsSync = true;
					level.sendParticles(ParticleTypes.CRIT, e.getX(), e.getY() + e.getBbHeight() * 0.6, e.getZ(), 6, 0.2, 0.2, 0.2, 0.3);
				}
			}
		}
	}

	private void throwBall(ServerLevel level, LivingEntity target) {
		this.getLookControl().setLookAt(target, 30.0F, 30.0F);
		this.swing(InteractionHand.MAIN_HAND, this.getMainHandItem().getOrDefault(DataComponents.ATTACK_ANIMATION, SwingAnimation.DEFAULT), true);
		BuggyBallEntity ball = new BuggyBallEntity(level, this);
		Vec3 from = this.shoulder();
		ball.setPos(from.x, from.y, from.z);
		Vec3 to = target.position().add(0, target.getBbHeight() * 0.4, 0);
		double dx = to.x - from.x, dz = to.z - from.z, h = Math.sqrt(dx * dx + dz * dz);
		// tir en cloche : on vise un peu au-dessus de la cible selon la distance
		ball.shoot(dx, to.y - from.y + h * 0.18, dz, 1.05F + (float) h * 0.02F, 2.0F);
		level.addFreshEntity(ball);
		level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.TNT_PRIMED, SoundSource.HOSTILE, 0.8F, 1.2F);
		level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.SNOWBALL_THROW, SoundSource.HOSTILE, 1.0F, 0.5F);
		this.say(level, "Boulet Baggy !");
	}

	/** Le nom de la technique, en gros sur l'écran des joueurs proches (comme quand le joueur l'utilise). */
	private void say(ServerLevel level, String text) {
		for (ServerPlayer p : level.players()) {
			if (p.distanceToSqr(this) < 24 * 24) p.sendSystemMessage(Component.literal("§c§l" + text), true);
		}
	}

	private void burst(ServerLevel level, Vec3 c, int n) {
		for (int i = 0; i < n; i++) {
			double ang = i * Mth.TWO_PI / n;
			level.sendParticles(i % 2 == 0 ? RED : ORANGE, c.x + Math.cos(ang) * 0.6, c.y + (i % 5) * 0.15 - 0.3, c.z + Math.sin(ang) * 0.6, 1, 0, 0, 0, 0);
		}
		level.sendParticles(ParticleTypes.POOF, c.x, c.y, c.z, 4, 0.3, 0.4, 0.3, 0.02);
	}

	@Override
	public void die(DamageSource source) {
		this.removeAttached(ModAttachments.BARA);
		super.die(source);
	}

	@Override
	protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean killedByPlayer) {
		super.dropCustomDeathLoot(level, source, killedByPlayer);
		this.spawnAtLocation(level, new ItemStack(ModItems.BOULET_BAGGY, 2 + this.random.nextInt(3)));
	}
}
