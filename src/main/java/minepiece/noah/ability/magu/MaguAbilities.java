package minepiece.noah.ability.magu;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.ability.DemonCurse;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.HakiData;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Magu Magu no Mi (fruit du Magma, Akainu), Logia. Quatre techniques, et seulement quatre :
 *  - W Dai Funka     : le bras droit se change en poing de magma géant (~4 x 3 x 3 blocs) projeté comme une éruption ;
 *  - X Inugami Guren : le bras se transforme et projette une tête de chien volcanique dont la mâchoire mord à l'impact ;
 *  - C Meigo         : frappe très violente à courte portée, main et avant-bras de magma, explosion concentrée au contact ;
 *  - V Ryusei Kazan  : coups vers le ciel en alternance, chaque coup lance un poing de magma qui retombe en météore.
 * Le serveur décide de tout (chronologie en ticks, trajectoires, collisions continues, dégâts, recharges) ; l'état de la
 * technique est synchronisé à tous (MaguState) et les objets / impacts sont envoyés aux joueurs proches (MaguFxPayload).
 * Passif Logia : MaguLogia. Flaques temporaires : MaguPuddles. Projectiles et météores : MaguShots.
 */
public final class MaguAbilities {
	private static final class Cast {
		final int slot;
		final long start;
		/** Ryusei Kazan : nombre de coups / météores et pluie associée. */
		int strikes;
		MaguShots.Barrage barrage;
		Cast(int slot, long start) {
			this.slot = slot;
			this.start = start;
		}
	}

	private static final Map<UUID, Cast> CASTS = new HashMap<>();

	private MaguAbilities() {}

	public static void init() {
		MaguConfig.load();
		MaguState.init();
		PayloadTypeRegistry.clientboundPlay().register(MaguFxPayload.TYPE, MaguFxPayload.CODEC);
		MaguLogia.init();
		ServerTickEvents.END_SERVER_TICK.register(MaguAbilities::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.getPlayer()));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer p) {
				forget(p);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> cleanupAll());
		ServerLifecycleEvents.SERVER_STARTED.register(server -> MaguConfig.load());
	}

	public static void cleanupAll() {
		CASTS.clear();
		MaguShots.cleanupAll();
		MaguTerrain.cleanupAll();
		MaguPuddles.cleanupAll();
	}

	/** Les quatre techniques lancent elles-mêmes leur recharge, au moment où l'attaque part réellement. */
	public static boolean delayedCooldown(int slot) {
		return true;
	}

	/** Mort, déconnexion, changement de fruit, annulation : la technique en préparation s'arrête et le corps redevient normal. */
	public static void forget(ServerPlayer p) {
		CASTS.remove(p.getUUID());
		MaguState.clear(p);
	}

	public static boolean casting(UUID id) {
		return CASTS.containsKey(id);
	}

	// ------------------------------------------------------------------ touches

	public static boolean cast(ServerPlayer p, ServerLevel level, int slot) {
		if (CASTS.containsKey(p.getUUID())) {
			return false;   // une technique à la fois
		}
		MaguConfig cfg = MaguConfig.get();
		Cast c = new Cast(slot, level.getGameTime());
		Vec3 at = p.position().add(0, 1.2, 0);
		switch (slot) {
			case 0 -> MaguState.set(p, MaguState.DAI_FUNKA);
			case 1 -> MaguState.set(p, MaguState.INUGAMI);
			case 2 -> MaguState.set(p, MaguState.MEIGO);
			case 3 -> {
				int min = cfg.ryuseiMinMeteors, max = Math.max(min, cfg.ryuseiMaxMeteors);
				c.strikes = min + level.getRandom().nextInt(max - min + 1);
				Vec3 center = aimGround(p, level, cfg.ryuseiAimRange);
				c.barrage = MaguShots.planBarrage(p, level, center, c.strikes * Math.max(1, cfg.ryuseiMeteorsPerStrike));
				MaguState.set(p, MaguState.RYUSEI, c.strikes);
			}
			default -> {
				return false;
			}
		}
		MaguSounds.transform(level, at);
		p.causeFoodExhaustion((float) cfg.exhaustion);
		CASTS.put(p.getUUID(), c);
		return true;
	}

	// ------------------------------------------------------------------ tick serveur

	private static void tick(MinecraftServer server) {
		// monde figé (/tick freeze) : rien n'avance, sauf pendant un pas (/tick step)
		if (!server.tickRateManager().runsNormally()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Cast>> it = CASTS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Cast> e = it.next();
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			Cast c = e.getValue();
			if (p == null || !p.isAlive() || p.isSpectator() || p.getAttached(ModAttachments.FRUIT) != DevilFruit.MAGU_MAGU_NO_MI
					|| DemonCurse.isSuppressed(p) || !(p.level() instanceof ServerLevel level)) {
				if (p != null) {
					MaguState.clear(p);
				}
				it.remove();
				continue;
			}
			int age = (int) (level.getGameTime() - c.start);
			boolean keep = switch (c.slot) {
				case 0 -> tickDaiFunka(p, level, age);
				case 1 -> tickInugami(p, level, age);
				case 2 -> tickMeigo(p, level, age);
				default -> tickRyusei(p, level, c, age);
			};
			if (!keep) {
				MaguState.clear(p);
				it.remove();
			}
		}
		MaguShots.tick(server);
		MaguTerrain.tick();
		MaguPuddles.tick(server);
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (p.getAttached(ModAttachments.FRUIT) == DevilFruit.MAGU_MAGU_NO_MI && !DemonCurse.isSuppressed(p)) {
				MaguLogia.tickPassive(p);
			}
		}
	}

	private static void slow(ServerPlayer p, int age, int amp) {
		if (age % 5 == 0) {
			p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 8, amp, false, false));
		}
	}

	private static boolean tickDaiFunka(ServerPlayer p, ServerLevel level, int age) {
		MaguConfig cfg = MaguConfig.get();
		Vec3 hand = hand(p, true, 0.6);
		if (age < MaguState.DF_LAUNCH) {
			slow(p, age, 3);
		}
		if (age == MaguState.DF_PREP) {
			MaguSounds.daiFunkaRumble(level, hand);
		}
		if (age == MaguState.DF_FORM) {
			MaguSounds.heatBuild(level, hand);
		}
		if (age > MaguState.DF_PREP && age < MaguState.DF_LAUNCH && age % 3 == 0) {
			MaguSounds.bubble(level, hand, 0.5F + age * 0.03F);
		}
		if (age == MaguState.DF_LAUNCH) {
			Vec3 dir = p.getLookAngle();
			Vec3 start = hand(p, true, 1.9);
			MaguShots.fist(p, level, start, dir, cfg.daiFunkaSpeed, cfg.daiFunkaRange);
			MaguSounds.daiFunkaLaunch(level, start);
			FruitAbilities.startCooldown(p, 0, cfg.daiFunkaCooldownTicks);
			// léger recul du lanceur (la poussée de la jambe arrière le maintient en place)
			push(p, dir.multiply(-0.25, 0, -0.25));
		}
		return age < MaguState.DF_END;
	}

	private static boolean tickInugami(ServerPlayer p, ServerLevel level, int age) {
		MaguConfig cfg = MaguConfig.get();
		Vec3 hand = hand(p, true, 0.8);
		if (age < MaguState.IG_LAUNCH) {
			slow(p, age, 2);
		}
		if (age == MaguState.IG_PREP) {
			MaguSounds.bubble(level, hand, 0.6F);
		}
		if (age == MaguState.IG_ARM) {
			MaguSounds.houndForm(level, hand);
		}
		if (age == MaguState.IG_ARM + 3) {
			MaguSounds.houndGrowl(level, hand);
		}
		if (age == MaguState.IG_LAUNCH) {
			Vec3 dir = p.getLookAngle();
			Vec3 start = hand(p, true, 1.8);
			MaguShots.hound(p, level, start, dir, cfg.inugamiSpeed, cfg.inugamiRange);
			MaguSounds.houndLaunch(level, start);
			FruitAbilities.startCooldown(p, 1, cfg.inugamiCooldownTicks);
		}
		return age < MaguState.IG_END;
	}

	private static boolean tickMeigo(ServerPlayer p, ServerLevel level, int age) {
		MaguConfig cfg = MaguConfig.get();
		Vec3 hand = hand(p, true, 0.5);
		if (age < MaguState.ME_TRANSFORM) {
			slow(p, age, 2);
		}
		if (age == MaguState.ME_POSTURE) {
			MaguSounds.meigoHeat(level, hand);
		}
		if (age == MaguState.ME_TRANSFORM) {
			// avancée explosive : un seul élan horizontal vers la visée
			Vec3 look = p.getLookAngle();
			Vec3 flat = new Vec3(look.x, 0, look.z);
			if (flat.lengthSqr() > 1.0E-4) {
				push(p, flat.normalize().scale(cfg.meigoDash).add(0, 0.05, 0));
			}
			MaguSounds.meigoSnap(level, hand);
		}
		if (age == MaguState.ME_IMPACT) {
			MaguShots.meigoStrike(p, level);
			FruitAbilities.startCooldown(p, 2, cfg.meigoCooldownTicks);
		}
		return age < MaguState.ME_END;
	}

	private static boolean tickRyusei(ServerPlayer p, ServerLevel level, Cast c, int age) {
		MaguConfig cfg = MaguConfig.get();
		int strikeEnd = MaguState.RK_GROW + c.strikes * MaguState.RK_STRIKE_EVERY;
		if (age < strikeEnd) {
			slow(p, age, 4);
		}
		if (age == 4 || age == 12) {
			MaguSounds.bubble(level, p.position().add(0, 1, 0), 0.5F);
		}
		if (age == MaguState.RK_TRANSFORM) {
			MaguSounds.distantRumble(level, p.position());
			MaguShots.skySmoke(level, c.barrage);
		}
		if (age >= MaguState.RK_GROW && age < strikeEnd && (age - MaguState.RK_GROW) % MaguState.RK_STRIKE_EVERY == 0) {
			int i = (age - MaguState.RK_GROW) / MaguState.RK_STRIKE_EVERY;
			boolean right = i % 2 == 0;
			Vec3 hand = hand(p, right, 0.3).add(0, 0.9, 0);
			int per = Math.max(1, cfg.ryuseiMeteorsPerStrike);
			for (int j = 0; j < per; j++) {
				MaguShots.launchMeteor(p, level, c.barrage, i * per + j, hand);
			}
			MaguSounds.eruption(level, hand, 0.9F + level.getRandom().nextFloat() * 0.3F);
			if (i == 0) {
				FruitAbilities.startCooldown(p, 3, cfg.ryuseiCooldownTicks);
			}
		}
		return age < MaguState.ryuseiLength(c.strikes);
	}

	// ------------------------------------------------------------------ utilitaires partagés

	/**
	 * Main du lanceur dans le monde (side : main droite ou gauche), avancée de forward blocs dans l'axe du regard. Pendant
	 * les techniques le corps est dessiné face au regard (MaguAnim), cette position suit donc la main affichée.
	 */
	static Vec3 hand(Player p, boolean right, double forward) {
		Vec3 look = p.getLookAngle();
		float yaw = p.getYRot() * Mth.DEG_TO_RAD;
		Vec3 r = new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw));
		double s = p.getScale();
		return p.getEyePosition().add(look.scale(forward * s)).add(r.scale((right ? 0.36 : -0.36) * s)).add(0, -0.32 * s, 0);
	}

	/** Point au sol visé (bloc touché par le regard, sinon au bout de la portée puis jusqu'au sol). */
	static Vec3 aimGround(ServerPlayer p, ServerLevel level, double range) {
		Vec3 eye = p.getEyePosition();
		Vec3 end = eye.add(p.getLookAngle().scale(range));
		BlockHitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, p));
		Vec3 at = hit.getType() == HitResult.Type.MISS ? end : hit.getLocation();
		return ground(level, p, at, 40);
	}

	/** Sol sous un point (jusqu'à depth blocs plus bas, sans charger de tronçon), ou le point lui-même. */
	static Vec3 ground(ServerLevel level, Entity p, Vec3 at, int depth) {
		Vec3 top = at.add(0, 1.0, 0);
		if (!level.hasChunkAt(net.minecraft.core.BlockPos.containing(at))) {
			return at;
		}
		HitResult g = level.clip(new ClipContext(top, top.add(0, -depth, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, p));
		return g.getType() == HitResult.Type.MISS ? at : g.getLocation();
	}

	/** Dégâts d'une technique (niveau du joueur, Haki de l'Armement, multiplicateur de la config). */
	static float damage(ServerPlayer p, double base) {
		MaguConfig cfg = MaguConfig.get();
		double d = base * cfg.damageMultiplier;
		if (p != null) {
			d *= 1.0 + Math.min(cfg.levelBonusMax, ModAttachments.level(p).level() * cfg.levelBonusPerLevel);
			if (HakiData.has(p, HakiData.F_ARM)) {
				d *= cfg.hakiMultiplier;
			}
		}
		return (float) d;
	}

	static boolean canTarget(ServerPlayer owner, UUID ownerId, LivingEntity e) {
		if (!e.isAlive() || e.isRemoved() || e.isSpectator() || e.getUUID().equals(ownerId)) {
			return false;
		}
		if (e instanceof Player pl && pl.isCreative()) {
			return false;
		}
		return owner == null || !owner.isAlliedTo(e);
	}

	/** Dégâts de technique : chaque coup prévu par le serveur compte (invulnérabilité temporaire ignorée). */
	static void hurt(ServerLevel level, ServerPlayer owner, LivingEntity e, float amount, int burnSeconds) {
		e.setInvulnerableTime(0);
		e.damageCooldownTime = 0;
		var src = owner != null ? level.damageSources().playerAttack(owner) : level.damageSources().lava();
		e.hurtServer(level, src, amount);
		if (burnSeconds > 0 && e.isAlive()) {
			e.igniteForSeconds(burnSeconds);   // le corps brûle quelques secondes, le terrain jamais
		}
	}

	static void push(LivingEntity e, Vec3 v) {
		double k = 1.0 - Math.min(1.0, e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)) * 0.7;
		e.setDeltaMovement(e.getDeltaMovement().add(v.scale(k)));
		e.needsSync = true;
		if (e instanceof ServerPlayer sp) {
			sp.connection.send(new ClientboundSetEntityMotionPacket(sp));
		}
	}

	/** Ligne de vue entre deux points (aucun bloc plein entre eux) : pas de dégâts à travers les murs. */
	static boolean sees(ServerLevel level, Vec3 from, Vec3 to, Entity ignore) {
		HitResult h = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ignore));
		return h.getType() == HitResult.Type.MISS || h.getLocation().distanceToSqr(to) < 0.04;
	}

	/** Envoie l'effet aux joueurs du monde proches de pos. */
	static void send(ServerLevel level, MaguFxPayload payload, Vec3 pos, double rangeMul) {
		double r = MaguConfig.get().fxRange * rangeMul;
		for (ServerPlayer pl : level.players()) {
			if (pl.distanceToSqr(pos) <= r * r) {
				ServerPlayNetworking.send(pl, payload);
			}
		}
	}

	static void send(ServerLevel level, int kind, int id, Vec3 pos, Vec3 v, double a, double b, int owner, int ticks) {
		send(level, new MaguFxPayload(kind, id, pos.x, pos.y, pos.z, (float) v.x, (float) v.y, (float) v.z, (float) a, (float) b, owner, ticks),
				pos, 1.0);
	}

	private static int nextId = 1;

	static int newId() {
		int id = nextId++;
		if (nextId > 1_000_000_000) {
			nextId = 1;
		}
		return id;
	}

	/** Entités vivantes dans une boîte (sans le lanceur). */
	static List<LivingEntity> living(ServerLevel level, AABB box, UUID ownerId, ServerPlayer owner) {
		List<LivingEntity> out = new ArrayList<>();
		for (Entity e : level.getEntities((Entity) null, box, x -> x instanceof LivingEntity)) {
			if (canTarget(owner, ownerId, (LivingEntity) e)) {
				out.add((LivingEntity) e);
			}
		}
		return out;
	}
}
