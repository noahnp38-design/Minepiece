package minepiece.noah.ability.moku;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.MinePiece;
import minepiece.noah.ability.DemonCurse;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.LogiaProtection;
import minepiece.noah.ability.zushi.ZushiFx;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.HakiData;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import minepiece.noah.particle.ModParticles;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Moku Moku no Mi (fruit de la Fumée, Smoker) — Logia : point d'entrée.
 *  W  White Blow     : le poing s'étire en fumée, frappe la première cible et la ramène vers le joueur ;
 *  X  White Launcher : le bas du corps devient fumée et propulse le joueur ; les ennemis sur la route sont projetés ;
 *  C  White Snake    : serpents de fumée qui filent vers les ennemis proches, les ligotent et les étouffent ;
 *  V  White Out      : nuage de fumée géant qui engloutit la zone, aveugle, étouffe puis soulève les ennemis (ultime).
 * Passif : corps de fumée (invulnérabilité Logia aux attaques physiques : voir LogiaProtection), traînée de fumée,
 * aucun dégât de chute ; les coups physiques qui traversent le corps le dispersent en fumée.
 * Tout est décidé côté serveur (dégâts, mouvements, particules) : identique pour tous les joueurs.
 * Réglages, recharges et niveaux de déblocage : config/minepiece-moku.json.
 */
public final class MokuAbilities {
	/** Position au tick précédent (détection du mouvement pour la traînée de fumée). */
	private static final Map<UUID, Vec3> LAST_POS = new HashMap<>();
	/** Dernière dispersion en fumée sous un coup (limite les particules quand on encaisse une rafale). */
	private static final Map<UUID, Long> LAST_DODGE = new HashMap<>();

	/**
	 * Vrai : le lanceur reçoit aussi les particules nées près de ses yeux, comme un spectateur. Réservé aux tests vidéo
	 * (filmés depuis le client du lanceur avec une caméra placée ailleurs) ; en jeu, toujours faux.
	 */
	public static volatile boolean spectatorView = false;

	private MokuAbilities() {}

	public static void init() {
		ServerLifecycleEvents.SERVER_STARTING.register(server -> MokuConfig.load());
		MokuConfig.load();
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!server.tickRateManager().runsNormally()) {
				return;   // /tick freeze : les techniques en cours se figent avec le monde (/tick step les fait avancer)
			}
			WhiteBlow.tick();
			WhiteLauncher.tick();
			WhiteSnake.tick();
			WhiteOut.tick();
			MokuFx.tick();
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> cleanupAll());
		// Phase précoce : LogiaProtection annule les coups physiques avant les écouteurs normaux ; ici on doit les voir
		// passer pour disperser le corps en fumée (visuel seulement, on ne laisse passer aucun dégât en plus).
		Identifier early = MinePiece.id("moku_early");
		ServerLivingEntityEvents.ALLOW_DAMAGE.addPhaseOrdering(early, Event.DEFAULT_PHASE);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(early, MokuAbilities::allowDamage);
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> forget(newPlayer));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer p) {
				forget(p);
			}
		});
	}

	// ------------------------------------------------------------------ touches

	/** Touche pressée (slot 0..3 : W X C V). La recharge (config) démarre ici si la technique part. */
	public static boolean cast(ServerPlayer player, ServerLevel level, int slot) {
		MokuConfig c = MokuConfig.get();
		if (slot < 0 || slot > 3) {
			return false;
		}
		int need = c.unlockLevels[slot];
		if (ModAttachments.level(player).level() < need) {
			player.sendSystemMessage(Component.literal("§7" + DevilFruit.MOKU_MOKU_NO_MI.abilityName(slot)
					+ " : maîtrise du fruit insuffisante (niveau " + need + " requis)."), true);
			return false;
		}
		MokuFx.caster(player);
		boolean ok;
		try {
			ok = switch (slot) {
				case 0 -> WhiteBlow.cast(player, level);
				case 1 -> WhiteLauncher.cast(player, level);
				case 2 -> WhiteSnake.cast(player, level);
				case 3 -> WhiteOut.cast(player, level);
				default -> false;
			};
		} finally {
			MokuFx.caster(null);
		}
		if (ok) {
			FruitAbilities.startCooldown(player, slot, c.cooldowns[slot]);
		}
		return ok;
	}

	/** Les recharges viennent de config/minepiece-moku.json : elles sont lancées par cast(), pas par FruitAbilities. */
	public static boolean delayedCooldown(int slot) {
		return true;
	}

	// ------------------------------------------------------------------ passif

	/** Appelé à chaque tick pour un joueur qui a mangé le fruit (pas pendant la Malédiction du Démon). */
	public static void tickPassive(ServerPlayer p) {
		if (!(p.level() instanceof ServerLevel level) || !level.tickRateManager().runsNormally()) {
			return;
		}
		Vec3 now = p.position();
		Vec3 last = LAST_POS.put(p.getUUID(), now);
		if (!MokuConfig.get().smokeTrail || p.isInvisible() || p.isSpectator()) {
			return;
		}
		boolean moving = last != null && now.distanceToSqr(last) > 0.0064;   // plus de 0,08 bloc par tick
		if (moving && p.tickCount % 2 == 0) {
			// les jambes se changent en fumée en courant
			MokuFx.trail(level, p.position().add(0, 0.35, 0), 2, 0.22);
			if ((p.isSprinting() || !p.onGround()) && p.tickCount % 4 == 0) {
				MokuFx.smoke(level, p.position().add(0, 0.3, 0), 1, 0.2, 0.005);
			}
		} else if (!moving && p.tickCount % 12 == 0) {
			// au repos : une volute s'échappe de temps en temps
			RandomSource r = level.getRandom();
			MokuFx.caster(p);   // volute près du visage : pas pour le joueur lui-même (vue dégagée)
			MokuFx.velocity(level, ModParticles.MOKU_WISP, new Vec3(p.getX() + (r.nextDouble() - 0.5) * 0.5,
					p.getY() + 0.9 + r.nextDouble() * 0.6, p.getZ() + (r.nextDouble() - 0.5) * 0.5), new Vec3(0, 0.03, 0), false);
			MokuFx.caster(null);
		}
	}

	/** Aucun dégât de chute ; un coup physique qui traverse le corps (Logia) le disperse en fumée. */
	private static boolean allowDamage(LivingEntity entity, DamageSource source, float amount) {
		if (!(entity instanceof ServerPlayer p) || p.getAttached(ModAttachments.FRUIT) != DevilFruit.MOKU_MOKU_NO_MI
				|| DemonCurse.isSuppressed(p) || !(p.level() instanceof ServerLevel level)) {
			return true;
		}
		if (source.is(DamageTypeTags.IS_FALL)) {
			if (!MokuConfig.get().noFallDamage) {
				return true;
			}
			// le corps se disperse en fumée à l'impact, puis se reforme
			MokuFx.burst(level, p.position().add(0, 0.3, 0), 8 + (int) Math.min(20.0F, amount * 2.0F), 0.3, false);
			MokuFx.circle(level, ModParticles.MOKU_PUFF, p.position().add(0, 0.15, 0), 0.6, 14, 0.01, 0.22, false);
			MokuFx.sound(level, p.position(), SoundEvents.FIRE_EXTINGUISH, 0.6F, 1.4F);
			return false;
		}
		if (LogiaProtection.blocks(p, source)) {
			long t = level.getGameTime();
			Long prev = LAST_DODGE.get(p.getUUID());
			if (prev == null || t - prev >= 4) {
				LAST_DODGE.put(p.getUUID(), t);
				// le coup traverse le corps : il se disperse en fumée à l'endroit touché
				Vec3 at = p.position().add(0, p.getBbHeight() * 0.6, 0);
				MokuFx.caster(p);   // seuls les autres voient le corps se disperser (le joueur garde la vue dégagée)
				MokuFx.burst(level, at, 10, 0.22, false);
				MokuFx.spread(level, ModParticles.MOKU_WISP, at, 4, 0.35, 0.03, false);
				MokuFx.caster(null);
				MokuFx.sound(level, at, SoundEvents.FIRE_EXTINGUISH, 0.5F, 1.6F);
			}
		}
		return true;
	}

	// ------------------------------------------------------------------ outils communs aux techniques

	/** Le lanceur peut encore agir : vivant, dans ce monde, toujours le fruit, pas scellé par la Malédiction du Démon. */
	static boolean active(ServerPlayer owner, ServerLevel level) {
		return owner.isAlive() && !owner.isRemoved() && owner.level() == level && !DemonCurse.isSuppressed(owner)
				&& owner.getAttached(ModAttachments.FRUIT) == DevilFruit.MOKU_MOKU_NO_MI;
	}

	/** Puissance : niveau du joueur (plafonné). */
	static float power(ServerPlayer p) {
		MokuConfig c = MokuConfig.get();
		return (float) (1.0 + Math.min(c.maxPowerBonus, ModAttachments.level(p).level() * c.powerPerLevel));
	}

	/** Dégâts réels d'une technique : base x niveau x multiplicateur de la config x Haki de l'Armement. */
	static float damage(ServerPlayer p, double base) {
		MokuConfig c = MokuConfig.get();
		double d = base * power(p) * c.damageMultiplier;
		if (HakiData.has(p, HakiData.F_ARM)) {
			d *= c.hakiMultiplier;
		}
		return (float) d;
	}

	/** Cible valable : vivante, pas le lanceur, pas un joueur en créatif, pas un allié (équipe). */
	static boolean canTarget(ServerPlayer owner, LivingEntity e) {
		return e != owner && e.isAlive() && !e.isSpectator() && !(e instanceof Player pl && pl.isCreative()) && !owner.isAlliedTo(e);
	}

	static List<LivingEntity> targets(ServerPlayer owner, ServerLevel level, AABB box) {
		return level.getEntitiesOfClass(LivingEntity.class, box, e -> canTarget(owner, e));
	}

	/** Dégâts "attaque du joueur" hors corps à corps : comptent comme une attaque de fruit (touchent les Logia). */
	static void hurt(ServerLevel level, ServerPlayer owner, LivingEntity e, float amount) {
		e.hurtServer(level, level.damageSources().playerAttack(owner), amount);
	}

	/**
	 * Envoie la nouvelle vitesse d'une entité : aux joueurs qui la voient (needsSync) et, si c'est un joueur, à son
	 * propre client — sinon il ne bouge pas (c'est son client qui décide de sa position).
	 */
	static void sync(LivingEntity e) {
		e.needsSync = true;
		if (e instanceof ServerPlayer sp) {
			sp.connection.send(new ClientboundSetEntityMotionPacket(sp));
		}
	}

	/** 1 = projection normale ; les créatures lourdes (résistance au recul) bougent moins. */
	static double resist(LivingEntity e) {
		return 1.0 - Math.min(1.0, e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)) * 0.7;
	}

	// ------------------------------------------------------------------ nettoyage

	/** Coupe toutes les techniques en cours du joueur (déconnexion, mort, fruit retiré, Malédiction du Démon). */
	public static void forget(ServerPlayer p) {
		if (p == null) {
			return;
		}
		// toujours sur le fil du serveur : retirer les modèles 3D depuis un autre fil (déconnexion pendant l'arrêt d'un
		// monde solo...) modifierait la liste des entités pendant que le serveur la parcourt
		net.minecraft.server.MinecraftServer server = p.level().getServer();
		if (server != null && !server.isSameThread()) {
			server.execute(() -> forget(p));
			return;
		}
		UUID id = p.getUUID();
		WhiteBlow.forget(id);
		WhiteLauncher.forget(id);
		WhiteSnake.forget(id);
		WhiteOut.forget(id);
		LAST_POS.remove(id);
		LAST_DODGE.remove(id);
		MokuPose.clear(p);
	}

	public static void cleanupAll() {
		WhiteBlow.cleanupAll();
		WhiteLauncher.cleanupAll();
		WhiteSnake.cleanupAll();
		WhiteOut.cleanupAll();
		MokuFx.cleanupAll();
		LAST_POS.clear();
		LAST_DODGE.clear();
	}
}
