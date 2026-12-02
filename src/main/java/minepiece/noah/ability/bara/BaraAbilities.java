package minepiece.noah.ability.bara;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.ability.DemonCurse;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.Busoshoku;
import minepiece.noah.haki.HakiConfig;
import minepiece.noah.haki.HakiData;
import minepiece.noah.network.BusoImpactPayload;
import minepiece.noah.stats.StatSystem;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Bara Bara no Mi (Baggy) : le corps se sépare en morceaux. Tout est décidé ici, côté serveur ; les clients reçoivent la
 * technique en cours (attachement BARA) et animent le vrai modèle du joueur (avec son skin) : voir client/bara.
 *
 * Quatre techniques (W X C V, une seule page) :
 *  - W Poing fusée (Bara Bara Hō) : le bras recule, se détache et file vers la cible (visée aidée), puis revient ;
 *  - X Bara Bara Festival : les bras tournent d'abord en rafale autour du joueur, puis tout le corps se sépare et
 *    tourbillonne (tête, bras, jambes) sur une zone plus large ;
 *  - C Corps morcelé : le haut du corps vole librement autour des pieds restés au sol ; lancé à pleine vitesse, il percute
 *    les créatures (appuyer de nouveau sur C pour se rassembler) ;
 *  - V Tornade Bara Bara (ultime) : tous les morceaux tourbillonnent en tornade, aspirent et soulèvent les créatures.
 * Passif : les lames (épées, haches, sabres) ne font presque rien (90 %), sauf avec le Haki de l'Armement ; les coups
 * contondants, les explosions, la chute... restent normaux. Les limites des fruits (eau, granit marin) s'appliquent.
 * Chaque technique se débloque à un niveau (config/minepiece-bara.json). Une seule technique à la fois.
 */
public final class BaraAbilities {
	public static final int SLOT_ROCKET = 0, SLOT_FESTIVAL = 1, SLOT_SCATTER = 2, SLOT_TORNADO = 3;

	/** Technique en cours, par joueur (serveur). */
	private static final class Active {
		BaraState state;
		Level level;
		/** Créatures déjà percutées par le Corps morcelé (uuid -> temps du coup). */
		final Map<UUID, Long> rammed = new HashMap<>();
		LivingEntity rocketTarget;
		Vec3 last;
		boolean hadFlight;
		boolean wasFlying;
		/** Corps morcelé mis en attente pendant un Poing fusée ou un Festival lancé en vol (null sinon). */
		BaraState scatter;

		/** Vrai tant que le corps est morcelé (Corps morcelé, ou W / X lancés pendant). */
		boolean scattering() {
			return state.action() == BaraState.SCATTER || scatter != null;
		}
	}

	private static final Map<UUID, Active> ACTIVE = new HashMap<>();
	private static final DustParticleOptions RED = new DustParticleOptions(0xD8301E, 0.55F);
	private static final DustParticleOptions ORANGE = new DustParticleOptions(0xFF8A2A, 0.5F);

	private BaraAbilities() {}

	public static void init() {
		ServerLifecycleEvents.SERVER_STARTING.register(server -> BaraConfig.load());
		BaraConfig.load();
		ServerTickEvents.END_SERVER_TICK.register(BaraAbilities::tick);
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
			ACTIVE.remove(newPlayer.getUUID());
			newPlayer.removeAttached(ModAttachments.BARA);
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer p) forget(p);
		});
	}

	/** La recharge du Corps morcelé démarre quand il se termine. */
	public static boolean delayedCooldown(int slot) {
		return slot == SLOT_SCATTER;
	}

	public static boolean isScattered(Player p) {
		BaraState s = p.getAttached(ModAttachments.BARA);
		return s != null && s.legsAnchored();
	}

	// ------------------------------------------------------------------ lancement

	public static boolean cast(ServerPlayer player, ServerLevel level, int slot) {
		if (slot < 0 || slot > 3) return false;
		BaraConfig c = BaraConfig.get();
		Active cur = ACTIVE.get(player.getUUID());
		// Corps morcelé en cours : C le termine (les morceaux se rassemblent) ; W et X se lancent depuis le haut du corps en
		// vol (les jambes restent au sol) ; la Tornade demande d'abord de se rassembler.
		if (cur != null && cur.scattering()) {
			if (slot == SLOT_SCATTER) {
				endScatter(player, cur);
				return false;
			}
			if (cur.scatter != null) {
				return false;   // une technique à la fois (W ou X déjà en cours pendant le Corps morcelé)
			}
			if (slot == SLOT_TORNADO) {
				player.sendSystemMessage(Component.literal("Rassemble d'abord ton corps (touche du Corps morcelé)."), true);
				return false;
			}
			if (!unlocked(player, slot, c)) return false;
			startWhileScattered(player, level, cur, slot == SLOT_ROCKET ? BaraState.ROCKET : BaraState.FESTIVAL, c);
			return true;
		}
		if (cur != null && cur.state.action() != BaraState.SPLIT) {
			return false;   // une technique à la fois
		}
		if (!unlocked(player, slot, c)) return false;
		int action = switch (slot) {
			case SLOT_ROCKET -> BaraState.ROCKET;
			case SLOT_FESTIVAL -> BaraState.FESTIVAL;
			case SLOT_SCATTER -> BaraState.SCATTER;
			default -> BaraState.TORNADO;
		};
		Active a = new Active();
		a.level = level;
		a.last = player.position();
		// dist : portée du poing, ou rayon de rotation des morceaux (pour l'animation côté client)
		double radius = switch (action) {
			case BaraState.FESTIVAL -> c.festivalRadius * 0.75;
			case BaraState.TORNADO -> c.tornadoRadius * 0.7;
			default -> c.rocketRange;
		};
		a.state = new BaraState(action, level.getGameTime(), player.getYRot(), player.getXRot(), (float) radius,
				player.getX(), player.getY(), player.getZ());
		ACTIVE.put(player.getUUID(), a);
		player.setAttached(ModAttachments.BARA, a.state);
		// séparation : « pop » sec et souffle
		burst(level, player.position().add(0, 1.2, 0), 14);
		sound(level, player.position(), SoundEvents.ITEM_PICKUP, 0.9F, 0.55F);
		sound(level, player.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 0.5F, 1.6F);
		switch (action) {
			case BaraState.SCATTER -> {
				a.hadFlight = player.getAbilities().mayfly;
				a.wasFlying = player.getAbilities().flying;
				player.getAbilities().mayfly = true;
				player.getAbilities().flying = true;
				player.onUpdateAbilities();
				player.sendSystemMessage(Component.literal("§cCorps morcelé §7: vole autour de tes pieds, fonce sur tes ennemis pour les percuter. "
						+ "Appuie de nouveau pour te rassembler."), true);
				sound(level, player.position(), SoundEvents.SLIME_SQUISH_SMALL, 1.0F, 0.8F);
			}
			case BaraState.TORNADO -> {
				sound(level, player.position(), SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 1.6F, 0.6F);
				sound(level, player.position(), SoundEvents.ELYTRA_FLYING, 0.8F, 0.7F);
			}
			case BaraState.ROCKET -> sound(level, player.position(), SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), 0.8F, 0.8F);
			default -> {}
		}
		return true;
	}

	private static boolean unlocked(ServerPlayer player, int slot, BaraConfig c) {
		int need = c.unlockLevels[slot];
		if (ModAttachments.level(player).level() < need) {
			player.sendSystemMessage(Component.literal("§7" + DevilFruit.BARA_BARA_NO_MI.abilityName(slot)
					+ " : maîtrise du fruit insuffisante (niveau " + need + " requis)."), true);
			return false;
		}
		return true;
	}

	/**
	 * Poing fusée ou Festival lancé pendant le Corps morcelé : le Corps morcelé est mis en attente (le haut du corps vole
	 * toujours, les jambes restent à l'ancre), puis reprend à la fin de la technique.
	 */
	private static void startWhileScattered(ServerPlayer player, ServerLevel level, Active a, int action, BaraConfig c) {
		BaraState sc = a.state;
		double radius = action == BaraState.FESTIVAL ? c.festivalRadius * 0.75 : c.rocketRange;
		a.scatter = sc;
		a.rocketTarget = null;
		a.state = new BaraState(action, level.getGameTime(), player.getYRot(), player.getXRot(), (float) radius, sc.ax(), sc.ay(), sc.az(), true);
		player.setAttached(ModAttachments.BARA, a.state);
		sound(level, player.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 0.5F, 1.6F);
		if (action == BaraState.ROCKET) sound(level, player.position(), SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), 0.8F, 0.8F);
	}

	// ------------------------------------------------------------------ boucle serveur

	private static void tick(MinecraftServer server) {
		if (ACTIVE.isEmpty()) return;
		BaraConfig c = BaraConfig.get();
		Iterator<Map.Entry<UUID, Active>> it = ACTIVE.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, Active> e = it.next();
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			Active a = e.getValue();
			if (p == null || !p.isAlive() || p.level() != a.level || p.getAttached(ModAttachments.FRUIT) != DevilFruit.BARA_BARA_NO_MI
					|| DemonCurse.isSuppressed(p)) {
				if (p != null) restore(p, a);
				it.remove();
				continue;
			}
			ServerLevel level = (ServerLevel) p.level();
			int t = (int) (level.getGameTime() - a.state.start());
			int length = BaraState.length(a.state.action(), c.scatterTicks);
			switch (a.state.action()) {
				case BaraState.ROCKET -> tickRocket(p, level, a, t, c);
				case BaraState.FESTIVAL -> tickFestival(p, level, a, t, c);
				case BaraState.SCATTER -> {
					if (tickScatter(p, level, a, t, length, c)) continue;
				}
				case BaraState.TORNADO -> tickTornado(p, level, a, t, c);
				default -> {}
			}
			if (a.scatter != null) tether(p, a, c);   // W / X en vol : le haut du corps reste lié aux pieds
			a.last = p.position();
			if (a.state.action() != BaraState.SCATTER && t >= length && a.scatter != null) {
				resumeScatter(p, level, a, c);          // fin de W / X lancés en vol : le Corps morcelé reprend
				continue;
			}
			if (a.state.action() != BaraState.SCATTER && t >= length) {
				if (a.state.action() != BaraState.SPLIT && a.state.action() != BaraState.REASSEMBLE) {
					burst(level, p.position().add(0, 1.2, 0), 10);                         // réassemblage
					sound(level, p.position(), SoundEvents.ITEM_PICKUP, 0.9F, 1.3F);
					sound(level, p.position(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1.0F, 1.3F);
				}
				p.removeAttached(ModAttachments.BARA);
				it.remove();
			}
		}
	}

	private static void tickRocket(ServerPlayer p, ServerLevel level, Active a, int t, BaraConfig c) {
		Vec3 dir = Vec3.directionFromRotation(a.state.pitch(), a.state.yaw());
		if (t == BaraState.ROCKET_LAUNCH) {
			Vec3 from = p.getEyePosition().add(0, -0.35, 0);
			Vec3 to = from.add(dir.scale(c.rocketRange));
			BlockHitResult block = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
			if (block.getType() != HitResult.Type.MISS) to = block.getLocation();
			// visée aidée : le poing est gros, une créature proche de la trajectoire est touchée
			LivingEntity best = null;
			double bestD = Double.MAX_VALUE;
			Vec3 hitAt = null;
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, to).inflate(1.2),
					e -> e != p && e.isAlive() && !e.isSpectator() && e.isPickable())) {
				var clip = e.getBoundingBox().inflate(0.55).clip(from, to);
				if (clip.isPresent() && from.distanceToSqr(clip.get()) < bestD) {
					bestD = from.distanceToSqr(clip.get());
					best = e;
					hitAt = clip.get();
				}
			}
			float dist = (float) from.distanceTo(hitAt != null ? hitAt : to);
			a.rocketTarget = best;
			a.state = a.state.withDist(Math.max(1.0F, dist));
			p.setAttached(ModAttachments.BARA, a.state);
			sound(level, p.position(), SoundEvents.FIREWORK_ROCKET_LAUNCH, 1.0F, 1.2F);
			sound(level, p.position(), SoundEvents.WIND_CHARGE_THROW, 0.9F, 0.8F);
		}
		if (t == BaraState.ROCKET_REACH) {
			Vec3 fist = p.getEyePosition().add(0, -0.35, 0).add(dir.scale(a.state.dist()));
			LivingEntity target = a.rocketTarget;
			if (target != null && target.isAlive() && target.position().distanceTo(fist) < 3.5) {
				// l'arme tenue part avec le bras : ses dégâts (et ses enchantements) s'ajoutent ; Haki de l'Armement : poing
				// (ou sabre recouvert) durci, bonus selon la maîtrise, et le coup touche le vrai corps des Logia
				ItemStack weapon = p.getMainHandItem();
				boolean armed = Busoshoku.isWeapon(weapon);
				boolean haki = HakiData.has(p, HakiData.F_ARM) && Busoshoku.coatsMainHand(p);
				DamageSource src = p.damageSources().playerAttack(p);
				float dmg = (float) c.rocketDamage;
				if (armed) {
					dmg += (float) (Math.max(0.0, p.getAttributeValue(Attributes.ATTACK_DAMAGE) - 1.0) * c.rocketWeaponFactor);
					dmg = EnchantmentHelper.modifyDamage(level, weapon, target, src, dmg);
				}
				if (haki) {
					double[] mult = HakiConfig.get().armFistDamageMultiplier;
					int m = HakiData.mastery(p, HakiData.ARM);
					dmg *= (float) (1.0 + mult[Math.max(0, Math.min(mult.length - 1, m - 1))]);
				}
				if (target.hurtServer(level, src, dmg)) {
					double kb = armed ? 1.3 : 1.1;
					target.push(dir.x * kb, 0.38, dir.z * kb);
					target.needsSync = true;
					if (armed) weapon.hurtAndBreak(1, p, EquipmentSlot.MAINHAND);
					if (haki) HakiData.addXp(p, HakiData.ARM, 1);
				}
				level.sendParticles(ParticleTypes.CRIT, fist.x, fist.y, fist.z, 18, 0.3, 0.3, 0.3, 0.5);
				sound(level, fist, SoundEvents.PLAYER_ATTACK_STRONG, 1.2F, 0.85F);
				sound(level, fist, SoundEvents.MACE_SMASH_AIR, 1.0F, 1.25F);
				if (armed) {
					level.sendParticles(ParticleTypes.SWEEP_ATTACK, fist.x, fist.y, fist.z, 1, 0, 0, 0, 0);
					sound(level, fist, SoundEvents.PLAYER_ATTACK_SWEEP, 1.1F, 0.8F);
					sound(level, fist, SoundEvents.PLAYER_ATTACK_CRIT, 1.0F, 0.9F);
				}
				if (haki) {
					sound(level, fist, SoundEvents.HEAVY_CORE_HIT, 1.0F, 0.6F);
					sound(level, fist, SoundEvents.IRON_GOLEM_ATTACK, 0.8F, 0.75F);
					// impact durci (onde noire, éclats) : le même effet que les coups de poing en Haki, chez tous les joueurs proches
					java.util.Set<ServerPlayer> to = new java.util.HashSet<>(PlayerLookup.tracking(target));
					to.add(p);
					for (ServerPlayer r : to) {
						ServerPlayNetworking.send(r, new BusoImpactPayload((float) fist.x, (float) fist.y, (float) fist.z, (float) dir.x, (float) dir.y,
								(float) dir.z, BusoImpactPayload.STRONG | BusoImpactPayload.CRIT, r == p ? 1 : 0));
					}
				}
			} else {
				level.sendParticles(ParticleTypes.SMOKE, fist.x, fist.y, fist.z, 3, 0.08, 0.08, 0.08, 0.01);
				sound(level, fist, SoundEvents.PLAYER_ATTACK_WEAK, 0.9F, 0.8F);
			}
			level.sendParticles(ORANGE, fist.x, fist.y, fist.z, 6, 0.2, 0.2, 0.2, 0.0);
		}
		if (t == BaraState.ROCKET_LENGTH - 2) sound(level, p.position(), SoundEvents.ITEM_PICKUP, 0.8F, 1.3F);   // le bras se rattache
	}

	private static void tickFestival(ServerPlayer p, ServerLevel level, Active a, int t, BaraConfig c) {
		boolean all = t >= BaraState.FESTIVAL_ALL;
		if (t >= 10 && t <= BaraState.FESTIVAL_END && t % 4 == 0) {
			double r = all ? c.festivalRadius : c.festivalRadius * 0.6;
			ring(p, level, 0.0, r + 0.6, (float) (all ? c.festivalDamage : c.festivalArmsDamage), all ? 0.55 : 0.35, false);
		}
		if (t == 8) {
			sound(level, p.position(), SoundEvents.FIREWORK_ROCKET_BLAST, 1.0F, 1.1F);
			sound(level, p.position(), SoundEvents.FIREWORK_ROCKET_TWINKLE, 0.8F, 1.0F);
		}
		if (t == BaraState.FESTIVAL_ALL) {
			sound(level, p.position(), SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, 1.0F, 1.0F);
			sound(level, p.position(), SoundEvents.TRIDENT_RIPTIDE_1.value(), 0.9F, 1.2F);
			burst(level, p.position().add(0, 1.0, 0), 18);
		}
		if (t > 8 && t < BaraState.FESTIVAL_END && t % 5 == 0) {
			sound(level, p.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 0.6F, (all ? 1.0F : 1.35F) + (t % 15) * 0.02F);
		}
	}

	/** Le haut du corps reste lié aux pieds : au-delà du rayon du Corps morcelé, il est ramené vers l'ancre. */
	private static void tether(ServerPlayer p, Active a, BaraConfig c) {
		Vec3 anchor = new Vec3(a.state.ax(), a.state.ay(), a.state.az());
		double d = p.position().distanceTo(anchor);
		if (d > c.scatterRadius) {
			Vec3 pull = anchor.subtract(p.position()).normalize().scale(0.25 + (d - c.scatterRadius) * 0.2);
			p.setDeltaMovement(p.getDeltaMovement().scale(0.5).add(pull));
			p.needsSync = true;
			if (d > c.scatterRadius + 3) p.teleportTo(anchor.x, anchor.y + 1.0, anchor.z);
		}
		p.resetFallDistance();
	}

	/** Fin d'un Poing fusée ou d'un Festival lancé en vol : le Corps morcelé reprend (ou se termine si son temps est écoulé). */
	private static void resumeScatter(ServerPlayer p, ServerLevel level, Active a, BaraConfig c) {
		if (level.getGameTime() - a.scatter.start() >= c.scatterTicks) {
			endScatter(p, a);
			return;
		}
		a.state = a.scatter;
		a.scatter = null;
		p.setAttached(ModAttachments.BARA, a.state);
		sound(level, p.position(), SoundEvents.ITEM_PICKUP, 0.6F, 1.1F);
	}

	/** Retourne vrai si le Corps morcelé vient de se terminer (l'entrée a été remplacée). */
	private static boolean tickScatter(ServerPlayer p, ServerLevel level, Active a, int t, int length, BaraConfig c) {
		tether(p, a, c);
		// percussion : le haut du corps lancé à pleine vitesse percute les créatures sur son passage
		Vec3 move = a.last == null ? Vec3.ZERO : p.position().subtract(a.last);
		double speed = move.length();
		if (speed >= c.ramSpeed && t > 4) {
			Vec3 n = move.scale(1.0 / speed);
			long now = level.getGameTime();
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().expandTowards(move).inflate(0.45),
					e -> e != p && e.isAlive() && !e.isSpectator())) {
				if (e instanceof Player pl && (pl.isCreative() || pl.isSpectator())) continue;
				Long lastHit = a.rammed.get(e.getUUID());
				if (lastHit != null && now - lastHit < 15) continue;
				a.rammed.put(e.getUUID(), now);
				float dmg = (float) (c.ramDamage * Mth.clamp(speed / c.ramSpeed, 1.0, 1.6));
				if (e.hurtServer(level, p.damageSources().playerAttack(p), dmg)) {
					e.push(n.x * 1.2, 0.4 + Math.max(0, n.y) * 0.5, n.z * 1.2);
					e.needsSync = true;
				}
				Vec3 at = e.position().add(0, e.getBbHeight() * 0.6, 0);
				level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 16, 0.3, 0.3, 0.3, 0.45);
				level.sendParticles(ORANGE, at.x, at.y, at.z, 8, 0.3, 0.3, 0.3, 0.0);
				sound(level, at, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.1F, 0.8F);
				sound(level, at, SoundEvents.MACE_SMASH_AIR, 0.8F, 1.4F);
			}
		}
		if (t >= length) {
			endScatter(p, a);
			return true;
		}
		return false;
	}

	private static void tickTornado(ServerPlayer p, ServerLevel level, Active a, int t, BaraConfig c) {
		if (t >= 15 && t <= 105 && t % 5 == 0) {
			ring(p, level, 0.0, c.tornadoRadius, (float) c.tornadoDamage, 0.0, true);   // l'entonnoir est dessiné côté client
		}
		if (t % 10 == 0 && t < 105) sound(level, p.position(), SoundEvents.BREEZE_IDLE_GROUND, 1.2F, 0.8F);
		if (t == 60) sound(level, p.position(), SoundEvents.TRIDENT_RIPTIDE_3.value(), 1.0F, 0.9F);
		if (t == 105) {
			burst(level, p.position().add(0, 1.2, 0), 30);
			sound(level, p.position(), SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, 1.2F, 0.8F);
			sound(level, p.position(), SoundEvents.WIND_CHARGE_BURST.value(), 1.2F, 0.8F);
		}
	}

	/** Dégâts autour du joueur (anneau entre rMin et rMax). */
	private static void ring(ServerPlayer p, ServerLevel level, double rMin, double rMax, float damage, double knock, boolean pull) {
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(rMax, 2.5, rMax), e -> e != p && e.isAlive())) {
			if (e instanceof Player pl && (pl.isCreative() || pl.isSpectator())) continue;
			Vec3 to = e.position().subtract(p.position());
			double d = to.horizontalDistance();
			if (d > rMax || d < rMin) continue;
			if (e.hurtServer(level, p.damageSources().playerAttack(p), damage)) {
				Vec3 n = d > 0.01 ? new Vec3(to.x / d, 0, to.z / d) : Vec3.ZERO;
				if (pull) {
					e.push(-n.x * 0.35 - n.z * 0.25, 0.32, -n.z * 0.35 + n.x * 0.25);   // aspiré et soulevé par la tornade
				} else {
					e.push(n.x * knock, 0.15, n.z * knock);
				}
				e.needsSync = true;
				level.sendParticles(ParticleTypes.CRIT, e.getX(), e.getY() + e.getBbHeight() * 0.6, e.getZ(), 6, 0.2, 0.2, 0.2, 0.3);
			}
		}
	}

	private static void burst(ServerLevel level, Vec3 c, int n) {
		for (int i = 0; i < n; i++) {
			double ang = i * Mth.TWO_PI / n;
			level.sendParticles(i % 2 == 0 ? RED : ORANGE, c.x + Math.cos(ang) * 0.6, c.y + (i % 5) * 0.15 - 0.3, c.z + Math.sin(ang) * 0.6, 1, 0, 0, 0, 0);
		}
	}

	private static void sound(ServerLevel level, Vec3 at, SoundEvent s, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, volume, pitch);
	}

	// ------------------------------------------------------------------ fin, nettoyage

	private static void endScatter(ServerPlayer p, Active a) {
		ServerLevel level = (ServerLevel) p.level();
		Vec3 anchor = new Vec3(a.state.ax(), a.state.ay(), a.state.az());
		restoreFlight(p, a);
		a.scatter = null;
		// le haut du corps rejoint les pieds : tout se rassemble
		p.teleportTo(anchor.x, anchor.y, anchor.z);
		p.resetFallDistance();
		a.state = new BaraState(BaraState.REASSEMBLE, level.getGameTime(), 0, 0, 0, anchor.x, anchor.y, anchor.z);
		p.setAttached(ModAttachments.BARA, a.state);
		burst(level, anchor.add(0, 1.0, 0), 20);
		sound(level, anchor, SoundEvents.ITEM_PICKUP, 1.0F, 1.2F);
		sound(level, anchor, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1.0F, 1.3F);
		FruitAbilities.startCooldown(p, SLOT_SCATTER, DevilFruit.BARA_BARA_NO_MI.cooldownTicks(SLOT_SCATTER));
	}

	private static void restoreFlight(ServerPlayer p, Active a) {
		if (!a.scattering()) return;
		if (!p.isCreative() && !p.isSpectator()) {
			p.getAbilities().mayfly = a.hadFlight;
			p.getAbilities().flying = a.hadFlight && a.wasFlying;
			p.onUpdateAbilities();
		}
	}

	private static void restore(ServerPlayer p, Active a) {
		if (a.scattering()) {
			restoreFlight(p, a);
			FruitAbilities.startCooldown(p, SLOT_SCATTER, DevilFruit.BARA_BARA_NO_MI.cooldownTicks(SLOT_SCATTER));
		}
		p.removeAttached(ModAttachments.BARA);
	}

	/** Déconnexion, mort, changement de fruit... : le joueur retrouve toujours son corps normal. */
	public static void forget(ServerPlayer p) {
		Active a = ACTIVE.remove(p.getUUID());
		if (a != null) restore(p, a);
		else p.removeAttached(ModAttachments.BARA);
	}

	// ------------------------------------------------------------------ passif : insensible aux lames

	/** Appelé par LivingEntityMixin : réduit les dégâts tranchants subis par un utilisateur du Bara Bara no Mi. */
	public static float modifyDamage(LivingEntity target, ServerLevel level, DamageSource source, float amount) {
		if (!(target instanceof ServerPlayer p) || amount <= 0 || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
				|| p.getAttached(ModAttachments.FRUIT) != DevilFruit.BARA_BARA_NO_MI || DemonCurse.isSuppressed(p)) {
			return amount;
		}
		if (source.is(DamageTypeTags.IS_EXPLOSION) || source.is(DamageTypeTags.IS_PROJECTILE)) return amount;
		if (!(source.getDirectEntity() instanceof LivingEntity attacker) || source.getDirectEntity() != source.getEntity()) return amount;
		ItemStack weapon = attacker.getMainHandItem();
		boolean blade = StatSystem.isSword(weapon) || weapon.is(ItemTags.AXES);
		if (!blade) return amount;                                               // coups contondants : normaux
		if (attacker instanceof Player ap) {
			Integer flags = ap.getAttached(ModAttachments.HAKI_FLAGS);
			if (flags != null && (flags & 1) != 0) return amount;                // Haki de l'Armement : touche le vrai corps
		}
		if (minepiece.noah.ability.yami.YamiAbilities.touches(source)) return amount;   // ténèbres du Yami Yami no Mi : vrai corps
		// la lame passe entre les morceaux : le corps se sépare un instant
		sound(level, p.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 0.7F, 1.7F);
		sound(level, p.position(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.8F, 1.6F);
		if (!ACTIVE.containsKey(p.getUUID())) {
			Active a = new Active();
			a.level = level;
			a.state = new BaraState(BaraState.SPLIT, level.getGameTime(), 0, 0, 0, 0, 0, 0);
			ACTIVE.put(p.getUUID(), a);
			p.setAttached(ModAttachments.BARA, a.state);
		}
		return (float) (amount * (1.0 - BaraConfig.get().slashReduction));
	}

	/** Pour le client et les autres systèmes : technique en cours (ou null). */
	public static BaraState state(Entity e) {
		return e.getAttached(ModAttachments.BARA);
	}
}
