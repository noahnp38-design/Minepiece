package minepiece.noah.ability.yami;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.ability.DemonCurse;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.goro.GoroPose;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.HakiData;
import minepiece.noah.particle.ModParticles;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Yami Yami no Mi (fruit des Ténèbres, Marshall D. Teach / Barbe Noire) — Logia singulier : point d'entrée.
 *  W  Kurouzu     : vortex de ténèbres qui attire la cible visée jusqu'à la main du joueur, l'étrangle et scelle son fruit ;
 *  X  Black Hole  : touche MAINTENUE ; la main au sol, une marée de ténèbres recouvre le terrain en suivant le relief et
 *                 engloutit pour de vrai végétation, arbres, blocs, objets et créatures ; tout va dans la réserve des
 *                 ténèbres (YamiReserve, jauge « TÉNÈBRES ABSORBÉES ») ;
 *  V  Soleil Noir : ULTIME maintenue ; une sphère de ténèbres grossit au-dessus de la main levée, relâcher la projette
 *                 (explosion gravitationnelle selon la charge)
 *  C  Tornade des Ténèbres : libère la réserve ; une tornade noire projette les blocs réellement absorbés (DarkTornado).
 * Passif (fidèle au manga) : pas d'intangibilité Logia — les ténèbres attirent tout, même la douleur (painMultiplier) —
 * mais un coup au corps à corps du joueur touche le VRAI corps d'un Logia et scelle le fruit de la cible (YamiSeal).
 * Ce que les ténèbres engloutissent (créatures, attaques de fruit) remplit une réserve qui renforce le Soleil Noir.
 * Tout est décidé côté serveur (dégâts, mouvements, particules) : identique pour tous les joueurs.
 * Réglages, recharges et niveaux de déblocage : config/minepiece-yami.json.
 */
public final class YamiAbilities {
	/** Réserve de choses englouties par les ténèbres, par joueur (relâchée par Liberation). Non sauvegardée. */
	private static final Map<UUID, Double> STOCK = new HashMap<>();
	/** Position au tick précédent (détection du mouvement pour l'aura). */
	private static final Map<UUID, Vec3> LAST_POS = new HashMap<>();

	/**
	 * Vrai : le lanceur reçoit aussi les particules nées près de ses yeux, comme un spectateur. Réservé aux tests vidéo
	 * (filmés depuis le client du lanceur avec une caméra placée ailleurs) ; en jeu, toujours faux.
	 */
	public static volatile boolean spectatorView = false;

	private YamiAbilities() {}

	public static void init() {
		ServerLifecycleEvents.SERVER_STARTING.register(server -> YamiConfig.load());
		YamiConfig.load();
		YamiReserve.init();
		net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(YamiDarkPayload.TYPE, YamiDarkPayload.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!server.tickRateManager().runsNormally()) {
				return;   // /tick freeze : les techniques en cours se figent avec le monde
			}
			Kurouzu.tick();
			BlackHole.tick();
			BlackSun.tick();
			DarkTornado.tick();
			YamiSeal.tick(server);
			YamiAura.tick(server);
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> cleanupAll());
		// Contact des ténèbres : un vrai coup au corps à corps scelle le fruit de la cible (après les dégâts, pour qu'un
		// coup annulé — zone protégée, invulnérabilité — ne scelle rien).
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (!blocked && damageTaken > 0.0F && entity instanceof ServerPlayer target && touches(source)
					&& source.getEntity() instanceof ServerPlayer attacker
					&& minepiece.noah.haki.Busoshoku.isMeleeInProgress(attacker)) {
				YamiSeal.touch(target, attacker);
			}
		});
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> forget(newPlayer));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer p) {
				disconnect(p);   // mort : techniques coupées, réserve vidée, sceau effacé
				YamiAura.clear(p);
			}
		});
	}

	// ------------------------------------------------------------------ touches

	/** Touche pressée (slot 0..3 : W X C V). La recharge (config) démarre ici si la technique part. */
	public static boolean cast(ServerPlayer player, ServerLevel level, int slot) {
		YamiConfig c = YamiConfig.get();
		if (slot < 0 || slot > 3) {
			return false;
		}
		int need = c.unlockLevels[slot];
		if (ModAttachments.level(player).level() < need) {
			player.sendSystemMessage(Component.literal("§7" + DevilFruit.YAMI_YAMI_NO_MI.abilityName(slot)
					+ " : maîtrise du fruit insuffisante (niveau " + need + " requis)."), true);
			return false;
		}
		YamiFx.caster(player);
		boolean ok;
		try {
			ok = switch (slot) {
				case 0 -> Kurouzu.cast(player, level);
				case 1 -> !DarkTornado.active(player.getUUID()) && BlackHole.cast(player, level);
				case 2 -> !BlackHole.active(player.getUUID()) && DarkTornado.cast(player, level);
				case 3 -> BlackSun.cast(player, level);
				default -> false;
			};
		} finally {
			YamiFx.caster(null);
		}
		if (ok) {
			if (slot != 1 && slot != 3) {
				// Black Hole et le Soleil Noir (maintenus) lancent leur recharge quand ils se terminent / partent
				FruitAbilities.startCooldown(player, slot, c.cooldowns[slot]);
			}
			if (slot != 1 && slot != 3) {
				YamiAura.start(player);   // fumée noire autour du corps et au-dessus (pas pour Black Hole : la main reste visible)
			}
		}
		return ok;
	}

	/** Touche relâchée : X (Black Hole) se retire. */
	public static void release(ServerPlayer player, int slot) {
		if (slot == 1) {
			BlackHole.release(player);
		} else if (slot == 3) {
			BlackSun.release(player);
		}
	}

	/** Les recharges viennent de config/minepiece-yami.json : elles sont lancées par cast(), pas par FruitAbilities. */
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
		if (!YamiConfig.get().darkAura || p.isInvisible() || p.isSpectator() || !attacking(p)) {
			return;   // pas de ténèbres qui suintent quand aucune technique n'est en cours
		}
		boolean moving = last != null && now.distanceToSqr(last) > 0.0064;
		RandomSource r = level.getRandom();
		if (moving && p.tickCount % 3 == 0) {
			// les ténèbres suintent sous les pas
			YamiFx.darkFlat(level, now.add(0, 0.08, 0), 1, 0.25, 0.02, 0.003, false);
		} else if (!moving && p.tickCount % 10 == 0) {
			double a = r.nextDouble() * Math.PI * 2.0;
			Vec3 at = now.add(Math.cos(a) * 0.45, 0.05 + r.nextDouble() * 0.3, Math.sin(a) * 0.45);
			YamiFx.velocity(level, ModParticles.YAMI_DARK, at, new Vec3(0, 0.012, 0), false);
		}
	}

	/** Une technique du Yami est en cours (aura d'attaque visible, Kurouzu, Black Hole ou Tornade). */
	static boolean attacking(ServerPlayer p) {
		Long aura = p.getAttached(ModAttachments.YAMI_AURA);
		if (aura != null && aura > p.level().getGameTime()) {
			return true;
		}
		int pose = YamiPose.pose(p);
		return pose == YamiPose.KUROUZU || pose == YamiPose.KUROUZU_HOLD || pose == YamiPose.KUROUZU_PUNCH
				|| BlackHole.active(p.getUUID()) || DarkTornado.active(p.getUUID());
	}

	/**
	 * Vrai si ces dégâts viennent du contact direct d'un utilisateur du Yami Yami no Mi (coup ou technique portés par lui,
	 * pas un projectile) dont le fruit n'est pas scellé : les ténèbres touchent le vrai corps des Logia.
	 */
	public static boolean touches(DamageSource source) {
		Entity attacker = source.getEntity();
		return attacker instanceof ServerPlayer p && source.getDirectEntity() == p
				&& p.getAttached(ModAttachments.FRUIT) == DevilFruit.YAMI_YAMI_NO_MI && !DemonCurse.isSuppressed(p);
	}

	/** Les ténèbres attirent la douleur : dégâts reçus x painMultiplier (appelé par LivingEntityMixin). */
	public static float modifyDamage(LivingEntity entity, DamageSource source, float amount) {
		if (amount <= 0.0F || !(entity instanceof ServerPlayer p) || p.getAttached(ModAttachments.FRUIT) != DevilFruit.YAMI_YAMI_NO_MI
				|| source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || DemonCurse.isSuppressed(p)) {
			return amount;
		}
		return (float) (amount * YamiConfig.get().painMultiplier);
	}

	// ------------------------------------------------------------------ réserve des ténèbres

	static void addStock(ServerPlayer p, double amount) {
		double max = YamiConfig.get().maxStock;
		STOCK.merge(p.getUUID(), amount, (a, b) -> Math.min(max, a + b));
	}

	/** Vide la réserve et renvoie ce qu'elle contenait. */
	static double takeStock(ServerPlayer p) {
		Double v = STOCK.remove(p.getUUID());
		return v == null ? 0.0 : v;
	}

	public static double stock(ServerPlayer p) {
		Double v = STOCK.get(p.getUUID());
		return v == null ? 0.0 : v;
	}

	// ------------------------------------------------------------------ outils communs aux techniques

	/** Le lanceur peut encore agir : vivant, dans ce monde, toujours le fruit, pas scellé. */
	static boolean active(ServerPlayer owner, ServerLevel level) {
		return owner.isAlive() && !owner.isRemoved() && owner.level() == level && !DemonCurse.isSuppressed(owner)
				&& owner.getAttached(ModAttachments.FRUIT) == DevilFruit.YAMI_YAMI_NO_MI;
	}

	/** Puissance : niveau du joueur (plafonné). */
	static float power(ServerPlayer p) {
		YamiConfig c = YamiConfig.get();
		return (float) (1.0 + Math.min(c.maxPowerBonus, ModAttachments.level(p).level() * c.powerPerLevel));
	}

	/** Dégâts réels d'une technique : base x niveau x multiplicateur de la config x Haki de l'Armement. */
	static float damage(ServerPlayer p, double base) {
		YamiConfig c = YamiConfig.get();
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

	/** Scelle le fruit d'une cible si c'est un joueur. */
	static void seal(LivingEntity e, int ticks, ServerPlayer by) {
		if (e instanceof ServerPlayer sp) {
			YamiSeal.seal(sp, ticks, by);
		}
	}

	/**
	 * Avale les projectiles (flèches, boules de feu, tridents...) qui ne sont pas au joueur dans la boîte, si "inside"
	 * les accepte. Renvoie le nombre de projectiles avalés.
	 */
	static int swallowProjectiles(ServerPlayer owner, ServerLevel level, AABB box, java.util.function.Predicate<Vec3> inside) {
		int n = 0;
		for (Projectile pr : level.getEntitiesOfClass(Projectile.class, box, pr -> pr.getOwner() != owner && inside.test(pr.position()))) {
			Vec3 at = pr.position();
			YamiFx.dark(level, at, 4, 0.15, 0.01, false);
			YamiFx.spark(level, at, 3, 0.1, 0.03, false);
			pr.discard();
			n++;
		}
		return n;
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

	/** 1 = traction normale ; les créatures lourdes (résistance au recul) bougent moins. */
	static double resist(LivingEntity e) {
		return 1.0 - Math.min(1.0, e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)) * 0.7;
	}

	/** Centre du corps d'une entité. */
	static Vec3 center(Entity e) {
		return e.position().add(0, e.getBbHeight() * 0.5, 0);
	}

	// ------------------------------------------------------------------ nettoyage

	/** Coupe toutes les techniques en cours du joueur (déconnexion, mort, fruit retiré, sceau, Malédiction du Démon). */
	public static void forget(ServerPlayer p) {
		if (p == null) {
			return;
		}
		// toujours sur le fil du serveur : retirer les modèles 3D depuis un autre fil modifierait la liste des entités
		// pendant que le serveur la parcourt
		net.minecraft.server.MinecraftServer server = p.level().getServer();
		if (server != null && !server.isSameThread()) {
			server.execute(() -> forget(p));
			return;
		}
		UUID id = p.getUUID();
		BlackHole.forget(id);
		DarkTornado.forget(id);
		BlackSun.forget(id);
		boolean posed = Kurouzu.forget(id);
		LAST_POS.remove(id);
		if (posed && p.getAttached(ModAttachments.FRUIT) == DevilFruit.YAMI_YAMI_NO_MI) {
			GoroPose.clear(p);
		}
	}

	/** Déconnexion : en plus, la réserve et le sceau sont oubliés. */
	public static void disconnect(ServerPlayer p) {
		forget(p);
		STOCK.remove(p.getUUID());
		YamiSeal.forget(p.getUUID());
	}

	public static void cleanupAll() {
		Kurouzu.cleanupAll();
		BlackHole.cleanupAll();
		BlackSun.cleanupAll();
		DarkTornado.cleanupAll();
		YamiSeal.cleanupAll();
		YamiAura.cleanupAll();
		STOCK.clear();
		LAST_POS.clear();
	}
}
