package minepiece.noah.ability.mera;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.network.MeraFxPayload;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Mera Mera no Mi (fruit du Feu, Portgas D. Ace) — refonte complète. Quatre techniques :
 *  - W Higan : salve de balles de feu tirées de l'index (rapide, précise, dégâts modérés, petites explosions) ;
 *  - X Hibashira : immense colonne de flammes qui jaillit du sol au point visé (contrôle de zone, projection en l'air) ;
 *  - C Hiken : énorme coup de poing, un poing de feu géant traverse les ennemis puis explose sur un obstacle ;
 *  - V Dai Enkai : Entei (maintenir) : un soleil se forme au-dessus du lanceur, grossit, est lancé puis explose
 *    (cratère, incendies) ; compatible avec les clashs (ex. Raigo du Goro Goro no Mi).
 * Le serveur calcule tout (positions, collisions, dégâts, terrain) ; les flammes 3D sont rendues côté client
 * (client/mera) à partir de MeraFxPayload et de la pose synchronisée (MeraPose). Passif : corps de flammes.
 */
public final class MeraAbilities {
	/** Technique en cours de préparation pour un joueur (une seule à la fois). */
	private static final class Cast {
		final int slot;
		final long start;
		boolean held = true;
		int shots;
		Vec3 target;

		Cast(int slot, long start) {
			this.slot = slot;
			this.start = start;
		}
	}

	private static final Map<UUID, Cast> CASTS = new HashMap<>();
	/** Effets d origine de l Entei (projectile, boule 3D qui éclate, onde, brasier, blocs détruits) : vivent plusieurs ticks. */
	private static final java.util.List<ActiveEffect> EFFECTS = new java.util.ArrayList<>();
	private static final java.util.List<ActiveEffect> PENDING = new java.util.ArrayList<>();

	private MeraAbilities() {}

	public static void init() {
		MeraConfig.load();
		PayloadTypeRegistry.clientboundPlay().register(MeraFxPayload.TYPE, MeraFxPayload.CODEC);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			FireballVisual.cleanupAll();
			cleanupAll();
		});
		// anciens visuels du Mera (entités d'affichage, versions précédentes du mod) restés après un crash : nettoyés
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			try {
				server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
						"kill @e[tag=minepiece_fx]");
			} catch (Exception ignored) {
				// rien à nettoyer
			}
		});
		// corps de flammes : le feu, la lave et le sol brûlant ne lui font rien (sans l'effet Résistance au feu de Minecraft)
		net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
				!(entity instanceof ServerPlayer p && p.getAttached(ModAttachments.FRUIT) == DevilFruit.MERA_MERA_NO_MI
						&& !minepiece.noah.ability.DemonCurse.isSuppressed(p)
						&& source.is(net.minecraft.tags.DamageTypeTags.IS_FIRE)
						&& !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)));
	}

	public static void cleanupAll() {
		CASTS.clear();
		EFFECTS.clear();
		PENDING.clear();
		Higan.cleanupAll();
		Hibashira.cleanupAll();
		Hiken.cleanupAll();
		Entei.cleanupAll();
		MeraTerrain.cleanupAll();
	}

	/** Déconnexion / annulation : la technique en préparation s'arrête (ce qui est déjà lancé va au bout). */
	public static void forget(UUID player) {
		CASTS.remove(player);
		Entei.cancelCharge(player);
	}

	// ------------------------------------------------------------------ passif

	/** Corps de flammes : ne reste jamais en feu (l'immunité au feu et à la lave est dans init, sans effet de potion). */
	public static void tickPassive(ServerPlayer player) {
		if (player.isOnFire()) {
			player.clearFire();
		}
	}

	// ------------------------------------------------------------------ touches

	/** Touche pressée (slot 0..3 : W X C V). @return true si la technique démarre (elle lance elle-même sa recharge). */
	public static boolean start(ServerPlayer player, ServerLevel level, int slot) {
		if (CASTS.containsKey(player.getUUID()) || Entei.charging(player.getUUID())) {
			return false;   // une technique à la fois
		}
		MeraConfig cfg = MeraConfig.get();
		long now = level.getGameTime();
		switch (slot) {
			case 0 -> {
				MeraPose.set(player, MeraPose.HIGAN);
				player.causeFoodExhaustion(cfg.higanExhaustion);
			}
			case 1 -> {
				MeraPose.set(player, MeraPose.HIBASHIRA);
				player.causeFoodExhaustion(cfg.hibashiraExhaustion);
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLAZE_AMBIENT, SoundSource.PLAYERS, 1.5F, 0.5F);
			}
			case 2 -> {
				MeraPose.set(player, MeraPose.HIKEN);
				player.causeFoodExhaustion(cfg.hikenExhaustion);
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 1.6F, 0.55F);
			}
			case 3 -> {
				// Dai Enkai : Entei d origine (main droite levée, boule de feu 3D : voir Entei)
				if (!Entei.start(player, level)) {
					return false;
				}
				player.causeFoodExhaustion(cfg.enteiExhaustion);
				return true;
			}
			default -> {
				return false;
			}
		}
		CASTS.put(player.getUUID(), new Cast(slot, now));
		return true;
	}

	/** Touche relâchée : seul l'Entei (maintenu) s'en sert. */
	public static void release(ServerPlayer player, int slot) {
		if (slot == 3) {
			Entei.release(player);
		}
	}

	// ------------------------------------------------------------------ tick serveur

	public static void tick(MinecraftServer server) {
		MeraConfig cfg = MeraConfig.get();
		for (Iterator<Map.Entry<UUID, Cast>> it = CASTS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Cast> e = it.next();
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			Cast c = e.getValue();
			if (p == null || !p.isAlive() || p.isSpectator() || p.getAttached(ModAttachments.FRUIT) != DevilFruit.MERA_MERA_NO_MI
					|| !(p.level() instanceof ServerLevel level)) {
				if (p != null) {
					MeraPose.clear(p);
				}
				it.remove();
				continue;
			}
			int age = (int) (level.getGameTime() - c.start);
			boolean keep = switch (c.slot) {
				case 0 -> tickHigan(p, level, c, age, cfg);
				case 1 -> tickHibashira(p, level, c, age, cfg);
				case 2 -> tickHiken(p, level, c, age, cfg);
				default -> false;
			};
			if (!keep) {
				it.remove();
			}
		}
		Higan.tick(server);
		Hibashira.tick(server);
		Hiken.tick(server);
		Entei.tick(server);
		EFFECTS.addAll(PENDING);
		PENDING.clear();
		EFFECTS.removeIf(effect -> !effect.tick(server));
		MeraTerrain.tick();
	}

	private static boolean tickHigan(ServerPlayer p, ServerLevel level, Cast c, int age, MeraConfig cfg) {
		int k = age - MeraPose.HIGAN_FIRST;
		if (k >= 0 && k % MeraPose.HIGAN_INTERVAL == 0 && c.shots < cfg.higanShots) {
			Higan.fire(p, level, c.shots);
			c.shots++;
			if (c.shots == cfg.higanShots) {
				FruitAbilities.startCooldown(p, 0, cfg.higanCooldownTicks);
			}
		}
		if (c.shots >= cfg.higanShots && k >= cfg.higanShots * MeraPose.HIGAN_INTERVAL + 4) {
			MeraPose.clear(p);
			return false;
		}
		return true;
	}

	private static boolean tickHibashira(ServerPlayer p, ServerLevel level, Cast c, int age, MeraConfig cfg) {
		if (age < MeraPose.PILLAR_RELEASE) {
			Hibashira.windup(p, level, age);
			if (age % 5 == 0) {
				p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 8, 2, false, false));
			}
		}
		if (age == MeraPose.PILLAR_RELEASE) {
			Hibashira.erupt(p, level);
			FruitAbilities.startCooldown(p, 1, cfg.hibashiraCooldownTicks);
			p.sendSystemMessage(Component.literal("§6Hibashira !"), true);
		}
		if (age >= MeraPose.PILLAR_LENGTH) {
			MeraPose.clear(p);
			return false;
		}
		return true;
	}

	private static boolean tickHiken(ServerPlayer p, ServerLevel level, Cast c, int age, MeraConfig cfg) {
		if (age < MeraPose.HIKEN_PUNCH) {
			if (age % 5 == 0) {
				p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 8, 2, false, false));
			}
			if (age % 4 == 0) {
				level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BLAZE_BURN, SoundSource.PLAYERS, 1.2F, 0.6F + age * 0.04F);
			}
		}
		if (age == MeraPose.HIKEN_PUNCH) {
			Hiken.punch(p, level);
			FruitAbilities.startCooldown(p, 2, cfg.hikenCooldownTicks);
			p.sendSystemMessage(Component.literal("§6Hiken !"), true);
		}
		if (age >= MeraPose.HIKEN_LENGTH) {
			MeraPose.clear(p);
			return false;
		}
		return true;
	}

	// ------------------------------------------------------------------ boss / mobs / tests

	/**
	 * Lance directement un Dai Enkai : Entei déjà chargé pour n'importe quel lanceur (boss / mob qui maîtrise le feu,
	 * tests en jeu). Même soleil, mêmes dégâts, même explosion et même compatibilité de clash que celui du joueur.
	 * @param charge 0 (charge minimale) à 1 (charge maximale)
	 */
	public static boolean launchEntei(ServerLevel level, LivingEntity owner, Vec3 from, Vec3 direction, double charge) {
		if (direction.lengthSqr() < 1.0E-6) {
			return false;
		}
		return Entei.launchFor(level, owner, from, direction.normalize(), Math.max(0.0, Math.min(1.0, charge)));
	}

	// ------------------------------------------------------------------ utilitaires partagés

	static boolean canSchedule() {
		return EFFECTS.size() + PENDING.size() < MeraConfig.get().maxActiveEffects;
	}

	static void schedule(ActiveEffect effect) {
		PENDING.add(effect);
	}

	/** Inflige des dégâts de feu au nom du lanceur (joueur, mob, ou "feu" s'il est parti). Une seule source par coup. */
	static void hurt(ServerLevel level, UUID owner, LivingEntity target, double amount, int burnSeconds) {
		Entity src = level.getEntity(owner);
		DamageSource source = src instanceof ServerPlayer sp ? level.damageSources().playerAttack(sp)
				: src instanceof LivingEntity le ? level.damageSources().mobAttack(le) : level.damageSources().inFire();
		double mult = MeraConfig.get().damageMultiplier;
		// Haki de l'Armement actif : le feu frappe plus fort (sans changer de couleur : pas de feu noir)
		if (src != null && minepiece.noah.haki.HakiData.has(src, minepiece.noah.haki.HakiData.F_ARM)) {
			mult *= MeraConfig.get().hakiMultiplier;
		}
		target.hurtServer(level, source, (float) (amount * mult));
		if (burnSeconds > 0) {
			target.igniteForSeconds(burnSeconds);
		}
	}

	/** Vraie cible possible (pas le lanceur, vivante, pas spectatrice). */
	static boolean target(LivingEntity e, UUID owner) {
		return e.isAlive() && !e.isSpectator() && !e.getUUID().equals(owner);
	}

	/** Bout de l'index / poing du joueur (side = 1 : main droite, -1 : gauche), dans la direction du regard. */
	static Vec3 handPos(LivingEntity player, int side, double forward) {
		Vec3 look = player.getLookAngle();
		Vec3 flat = new Vec3(look.x, 0, look.z);
		flat = flat.lengthSqr() < 1.0E-4 ? new Vec3(0, 0, 1) : flat.normalize();
		Vec3 right = flat.cross(new Vec3(0, 1, 0));
		return player.getEyePosition().add(look.scale(forward)).add(right.scale(0.36 * side)).add(0, -0.3, 0);
	}

	/** Point visé (bloc touché par le regard, ou à range blocs devant). */
	static Vec3 aim(LivingEntity player, double range) {
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getLookAngle().scale(range));
		BlockHitResult hit = player.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		return hit.getType() == HitResult.Type.MISS ? end : hit.getLocation();
	}

	/** Identifiant réseau du lanceur (animations des mains côté client). */
	static int netId(ServerLevel level, UUID owner) {
		Entity e = level.getEntity(owner);
		return e == null ? -1 : e.getId();
	}
}
