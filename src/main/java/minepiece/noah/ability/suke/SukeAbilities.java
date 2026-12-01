package minepiece.noah.ability.suke;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.Faction;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerProfile;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Pouvoirs du Suke Suke no Mi (fruit de la Transparence, Paramécia). Tout est décidé par le serveur, AUCUNE particule.
 *  W  Disparition       : invisible (corps ET équipement) jusqu'à 60 s ; réappuyer = réapparaître. La recharge part à
 *                         la réapparition.
 *  X  Coup fantôme      : téléportation dans le dos de l'ennemi visé (20 blocs) et coup de poing violent.
 *  C  Lame transparente : grand coup tranchant invisible devant soi (tous les ennemis dans un arc de 5 blocs), ralentit.
 *  V  Massacre invisible: le joueur disparaît et frappe tour à tour les ennemis autour de lui (8 coups, téléporté dans
 *                         le dos de chacun), le dernier coup est le plus fort.
 * Attaque surprise : les coups portés pendant la Disparition font +40 % de dégâts (et ne font pas réapparaître).
 * Pour les autres joueurs l'utilisateur est totalement invisible ; pour lui-même il est un peu transparent (rendu client,
 * voir client/suke) ; le Haki de l'Observation le révèle seulement en silhouette.
 */
public final class SukeAbilities {
	public static final int VANISH = 0, PHANTOM = 1, BLADE = 2, MASSACRE = 3;

	// ---- W Disparition
	private static final int VANISH_MAX_TICKS = 1200;          // 60 s
	// ---- X Coup fantôme
	private static final double PHANTOM_RANGE = 20.0;
	private static final double PHANTOM_CONE = 0.94;           // ~20° autour du regard
	private static final float PHANTOM_DAMAGE = 10.0F;
	private static final double PHANTOM_KNOCKBACK = 1.3;
	// ---- C Lame transparente
	private static final double BLADE_RANGE = 5.0;
	private static final double BLADE_CONE = Math.cos(Math.toRadians(60));   // arc de 120°
	private static final float BLADE_DAMAGE = 8.0F;
	private static final double BLADE_KNOCKBACK = 0.8;
	// ---- V Massacre invisible
	private static final double MASSACRE_RADIUS = 14.0;
	private static final int MASSACRE_HITS = 8;
	private static final int MASSACRE_INTERVAL = 5;            // un coup tous les 5 ticks (0,25 s)
	private static final float MASSACRE_DAMAGE = 6.0F;
	private static final float MASSACRE_FINAL_DAMAGE = 12.0F;
	// ---- Attaque surprise
	private static final float SURPRISE_BONUS = 1.4F;

	/** Disparition active (W) : jusqu'à quand (game time). */
	private static final Map<UUID, Long> VANISHED = new HashMap<>();
	/** Massacres en cours. */
	private static final Map<UUID, Massacre> MASSACRES = new HashMap<>();

	private static final class Massacre {
		final Vec3 center;
		final boolean grantedInvisibility;
		int hits;
		int wait;
		int next;

		Massacre(Vec3 center, boolean grantedInvisibility) {
			this.center = center;
			this.grantedInvisibility = grantedInvisibility;
		}
	}

	private SukeAbilities() {}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(SukeAbilities::tick);
		// Déconnexion : on retire l'invisibilité (sinon elle serait rendue à la reconnexion) et on oublie le joueur.
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> cancel(handler.getPlayer()));
	}

	/** La recharge de la Disparition part à la réapparition (pas au lancement). */
	public static boolean delayedCooldown(int slot) {
		return slot == VANISH;
	}

	/** Vrai si le joueur est en Disparition (W). */
	public static boolean isVanished(ServerPlayer player) {
		return VANISHED.containsKey(player.getUUID());
	}

	// ------------------------------------------------------------------ lancement

	/** @return true si l'attaque démarre (la recharge est alors lancée par FruitAbilities). */
	public static boolean cast(ServerPlayer player, ServerLevel level, int slot) {
		return switch (slot) {
			case VANISH -> vanish(player, level);
			case PHANTOM -> phantomStrike(player, level);
			case BLADE -> blade(player, level);
			case MASSACRE -> massacre(player, level);
			default -> false;
		};
	}

	/** Coupe proprement tout (Malédiction du Démon, déconnexion...). Le fruit n'est pas touché. */
	public static void cancel(ServerPlayer player) {
		UUID id = player.getUUID();
		Massacre m = MASSACRES.remove(id);
		boolean vanished = VANISHED.remove(id) != null;
		if ((vanished || (m != null && m.grantedInvisibility)) && player.hasEffect(MobEffects.INVISIBILITY)) {
			player.removeEffect(MobEffects.INVISIBILITY);
		}
		if (vanished) {
			FruitAbilities.startCooldown(player, VANISH, DevilFruit.SUKE_SUKE_NO_MI.cooldownTicks(VANISH));
		}
	}

	private static void invisibility(ServerPlayer player, int ticks) {
		// Sans particules (ambient=false, visible=false) ; l'icône reste dans la liste des effets du joueur.
		player.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, ticks, 0, false, false, true));
	}

	// ------------------------------------------------------------------ W Disparition

	private static boolean vanish(ServerPlayer player, ServerLevel level) {
		if (VANISHED.containsKey(player.getUUID())) {
			reappear(player);
			player.sendSystemMessage(Component.literal("Tu réapparais."), true);
			return false;
		}
		invisibility(player, VANISH_MAX_TICKS);
		VANISHED.put(player.getUUID(), level.getGameTime() + VANISH_MAX_TICKS);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ILLUSIONER_MIRROR_MOVE,
				SoundSource.PLAYERS, 0.5F, 1.6F);
		return true;
	}

	/** Fin de la Disparition : visible de nouveau (sauf pendant un Massacre), et la recharge démarre. */
	private static void reappear(ServerPlayer player) {
		VANISHED.remove(player.getUUID());
		if (!MASSACRES.containsKey(player.getUUID()) && player.hasEffect(MobEffects.INVISIBILITY)) {
			player.removeEffect(MobEffects.INVISIBILITY);
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ILLUSIONER_MIRROR_MOVE,
				SoundSource.PLAYERS, 0.4F, 0.9F);
		FruitAbilities.startCooldown(player, VANISH, DevilFruit.SUKE_SUKE_NO_MI.cooldownTicks(VANISH));
	}

	// ------------------------------------------------------------------ X Coup fantôme

	private static boolean phantomStrike(ServerPlayer player, ServerLevel level) {
		LivingEntity target = aimedEnemy(player, level);
		if (target == null) {
			player.sendSystemMessage(Component.literal("Coup fantôme : aucun ennemi visé."), true);
			return false;
		}
		blinkBehind(player, level, target, 0);
		Vec3 push = horizontal(target.position().subtract(player.position()));
		hit(player, level, target, PHANTOM_DAMAGE, push, PHANTOM_KNOCKBACK, 0.35);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_STRONG,
				SoundSource.PLAYERS, 1.0F, 0.8F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK,
				SoundSource.PLAYERS, 0.9F, 1.0F);
		return true;
	}

	/** Ennemi visé : le plus proche dans un cône étroit autour du regard, à portée et en vue. */
	private static LivingEntity aimedEnemy(ServerPlayer player, ServerLevel level) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		LivingEntity best = null;
		double bestScore = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(PHANTOM_RANGE),
				x -> isEnemy(player, x))) {
			Vec3 to = e.position().add(0, e.getBbHeight() * 0.5, 0).subtract(eye);
			double dist = to.length();
			if (dist > PHANTOM_RANGE || dist < 1.0E-3) {
				continue;
			}
			double cos = to.scale(1.0 / dist).dot(look);
			if (cos < PHANTOM_CONE || !player.hasLineOfSight(e)) {
				continue;
			}
			double score = dist * (2.0 - cos);
			if (score < bestScore) {
				bestScore = score;
				best = e;
			}
		}
		return best;
	}

	// ------------------------------------------------------------------ C Lame transparente

	private static boolean blade(ServerPlayer player, ServerLevel level) {
		Vec3 look = horizontal(player.getLookAngle());
		Vec3 origin = player.position();
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		int count = 0;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(BLADE_RANGE, 1.5, BLADE_RANGE),
				x -> isEnemy(player, x))) {
			Vec3 to = horizontal(e.position().subtract(origin));
			double dist = e.position().subtract(origin).horizontalDistance();
			if (dist > BLADE_RANGE + e.getBbWidth() * 0.5 || (dist > 0.8 && to.dot(look) < BLADE_CONE)) {
				continue;
			}
			hit(player, level, e, BLADE_DAMAGE, dist > 0.05 ? to : look, BLADE_KNOCKBACK, 0.25);
			e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 1, false, false, true));
			count++;
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP,
				SoundSource.PLAYERS, 1.0F, 1.3F);
		if (count > 0) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_CRIT,
					SoundSource.PLAYERS, 0.8F, 1.1F);
		}
		return true;
	}

	// ------------------------------------------------------------------ V Massacre invisible

	private static boolean massacre(ServerPlayer player, ServerLevel level) {
		if (MASSACRES.containsKey(player.getUUID())) {
			return false;
		}
		if (enemiesAround(player, level, player.position()).isEmpty()) {
			player.sendSystemMessage(Component.literal("Massacre invisible : aucun ennemi autour de toi."), true);
			return false;
		}
		boolean already = player.hasEffect(MobEffects.INVISIBILITY);
		int duration = MASSACRE_HITS * MASSACRE_INTERVAL + 10;
		if (!already) {
			invisibility(player, duration);
		}
		MASSACRES.put(player.getUUID(), new Massacre(player.position(), !already));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ILLUSIONER_MIRROR_MOVE,
				SoundSource.PLAYERS, 0.6F, 1.3F);
		return true;
	}

	private static List<LivingEntity> enemiesAround(ServerPlayer player, ServerLevel level, Vec3 center) {
		List<LivingEntity> out = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class,
				new AABB(center, center).inflate(MASSACRE_RADIUS, 6.0, MASSACRE_RADIUS),
				x -> isEnemy(player, x) && x.position().distanceToSqr(center) <= MASSACRE_RADIUS * MASSACRE_RADIUS));
		out.sort((a, b) -> Integer.compare(a.getId(), b.getId()));
		return out;
	}

	/** Un tick de Massacre. @return false quand il est terminé. */
	private static boolean tickMassacre(ServerPlayer player, ServerLevel level, Massacre m) {
		if (m.wait > 0) {
			m.wait--;
			return true;
		}
		List<LivingEntity> enemies = enemiesAround(player, level, m.center);
		if (enemies.isEmpty() || m.hits >= MASSACRE_HITS) {
			return false;
		}
		LivingEntity target = enemies.get(m.next % enemies.size());
		m.next++;
		m.hits++;
		boolean last = m.hits == MASSACRE_HITS;
		blinkBehind(player, level, target, m.hits);
		Vec3 push = horizontal(target.position().subtract(player.position()));
		hit(player, level, target, last ? MASSACRE_FINAL_DAMAGE : MASSACRE_DAMAGE, push, last ? 1.4 : 0.35, last ? 0.45 : 0.12);
		player.swing(m.hits % 2 == 0 ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, player.getX(), player.getY(), player.getZ(),
				last ? SoundEvents.PLAYER_ATTACK_STRONG : SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.9F,
				last ? 0.7F : 1.0F + 0.08F * m.hits);
		m.wait = MASSACRE_INTERVAL - 1;
		return !last;
	}

	private static void endMassacre(ServerPlayer player, Massacre m) {
		if (m.grantedInvisibility && !VANISHED.containsKey(player.getUUID()) && player.hasEffect(MobEffects.INVISIBILITY)) {
			player.removeEffect(MobEffects.INVISIBILITY);
		}
	}

	// ------------------------------------------------------------------ coups

	/** Dégâts d'une attaque du Suke (attaque de joueur : Haki de l'Armement et protections Logia s'appliquent). */
	private static void hit(ServerPlayer player, ServerLevel level, LivingEntity target, float damage, Vec3 dir, double knock, double up) {
		if (VANISHED.containsKey(player.getUUID())) {
			damage *= SURPRISE_BONUS;    // attaque surprise : l'ennemi ne voit pas le coup venir
		}
		target.setInvulnerableTime(0);
		target.damageCooldownTime = 0;
		DamageSource source = level.damageSources().playerAttack(player);
		target.hurtServer(level, source, damage);
		Vec3 d = dir.lengthSqr() < 1.0E-4 ? horizontal(player.getLookAngle()) : dir.normalize();
		target.setDeltaMovement(target.getDeltaMovement().add(d.x * knock, up, d.z * knock));
		target.needsSync = true;
	}

	/**
	 * Téléporte le joueur juste derrière la cible (côté opposé à son regard), tourné vers elle. Variante n : derrière,
	 * puis à gauche, à droite, devant... (le Massacre tourne autour de la cible). Si aucune place n'est libre, le joueur
	 * reste où il est.
	 */
	private static void blinkBehind(ServerPlayer player, ServerLevel level, LivingEntity target, int variant) {
		Vec3 facing = horizontal(target.getLookAngle());
		if (facing.lengthSqr() < 1.0E-4) {
			facing = horizontal(player.position().subtract(target.position())).scale(-1);
		}
		if (facing.lengthSqr() < 1.0E-4) {
			facing = new Vec3(0, 0, 1);
		}
		facing = facing.normalize();
		double gap = target.getBbWidth() * 0.5 + 0.75;
		double[] angles = {180, 120, 240, 60, 300, 0};
		for (int i = 0; i < angles.length; i++) {
			double a = Math.toRadians(angles[(i + variant) % angles.length]);
			Vec3 off = new Vec3(facing.x * Math.cos(a) - facing.z * Math.sin(a), 0, facing.x * Math.sin(a) + facing.z * Math.cos(a));
			Vec3 spot = target.position().add(off.scale(gap));
			if (!level.noCollision(player, player.getBoundingBox().move(spot.subtract(player.position())))) {
				continue;
			}
			Vec3 to = target.position().add(0, target.getBbHeight() * 0.6, 0).subtract(spot.add(0, player.getEyeHeight(), 0));
			float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
			float pitch = (float) -Math.toDegrees(Math.atan2(to.y, to.horizontalDistance()));
			player.teleportTo(level, spot.x, spot.y, spot.z, Set.of(), yaw, pitch, false);
			player.setDeltaMovement(Vec3.ZERO);
			player.resetFallDistance();
			level.playSound(null, spot.x, spot.y, spot.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.35F, 1.8F);
			return;
		}
	}

	private static Vec3 horizontal(Vec3 v) {
		Vec3 h = new Vec3(v.x, 0.0, v.z);
		return h.lengthSqr() < 1.0E-6 ? Vec3.ZERO : h.normalize();
	}

	private static boolean isEnemy(ServerPlayer player, LivingEntity e) {
		return e != player && e.isAlive() && !e.isSpectator() && !(e instanceof ArmorStand) && !isAlly(player, e)
				&& !(e instanceof ServerPlayer p && p.isCreative());
	}

	/** Alliés : même équipe (scoreboard) ou même faction (sauf les civils, qui n'ont pas de camp). */
	private static boolean isAlly(ServerPlayer caster, LivingEntity other) {
		if (!(other instanceof ServerPlayer p)) {
			return false;
		}
		if (caster.isAlliedTo(p)) {
			return true;
		}
		PlayerProfile a = caster.getAttached(ModAttachments.PROFILE);
		PlayerProfile b = p.getAttached(ModAttachments.PROFILE);
		return a != null && b != null && a.faction() == b.faction() && a.faction() != Faction.CIVILIAN;
	}

	// ------------------------------------------------------------------ tick

	/**
	 * Vraie invisibilité : l'effet vanilla ne fait que RÉDUIRE la portée de détection des monstres (ils voient encore un
	 * joueur tout proche et gardent la cible qu'ils avaient déjà). Tant qu'un joueur est invisible grâce au fruit,
	 * aucun monstre ne peut le prendre pour cible : chaque tick, les monstres qui le ciblent dans 48 blocs l'oublient.
	 */
	private static void blindMobs(MinecraftServer server) {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (!p.hasEffect(MobEffects.INVISIBILITY) || !(VANISHED.containsKey(p.getUUID()) || MASSACRES.containsKey(p.getUUID()))) {
				continue;
			}
			for (Mob mob : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(48.0),
					m -> m.getTarget() == p || brainTargets(m, p))) {
				mob.setTarget(null);
				if (brainTargets(mob, p)) {
					mob.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
				}
				mob.getNavigation().stop();
			}
		}
	}

	/** Vrai si le cerveau du monstre gère la mémoire d'attaque ET vise ce joueur (les monstres simples ne l'ont pas). */
	private static boolean brainTargets(Mob mob, ServerPlayer player) {
		var type = MemoryModuleType.ATTACK_TARGET;
		return mob.getBrain().hasMemoryValue(type) && mob.getBrain().getMemory(type).orElse(null) == player;
	}

	private static void tick(MinecraftServer server) {
		if (VANISHED.isEmpty() && MASSACRES.isEmpty()) {
			return;
		}
		blindMobs(server);

		Iterator<Map.Entry<UUID, Massacre>> massacres = MASSACRES.entrySet().iterator();
		while (massacres.hasNext()) {
			Map.Entry<UUID, Massacre> entry = massacres.next();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null || !player.isAlive() || !(player.level() instanceof ServerLevel level)) {
				massacres.remove();
				continue;
			}
			if (!tickMassacre(player, level, entry.getValue())) {
				massacres.remove();
				endMassacre(player, entry.getValue());
			}
		}

		// Disparition : fin au bout de 60 s, à la mort, ou si l'effet a été retiré (lait...) ; la recharge démarre alors.
		List<UUID> ended = new ArrayList<>();
		for (Map.Entry<UUID, Long> entry : VANISHED.entrySet()) {
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null || !player.isAlive() || player.level().getGameTime() >= entry.getValue()
					|| !player.hasEffect(MobEffects.INVISIBILITY)
					|| player.getAttached(ModAttachments.FRUIT) != DevilFruit.SUKE_SUKE_NO_MI) {
				ended.add(entry.getKey());
			}
		}
		for (UUID id : ended) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player != null) {
				reappear(player);
			} else {
				VANISHED.remove(id);
			}
		}
	}
}
