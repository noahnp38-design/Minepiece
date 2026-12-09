package minepiece.noah.ability.blackleg;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.MinePiece;
import minepiece.noah.ability.mochi.MochiAbilities;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * Déroulé serveur des mouvements de la Jambe Noire. Chaque mouvement suit sa chronologie posée dans Blender
 * (BlackLegMoves) : le serveur impose au joueur le déplacement de l'animation tick par tick (rien n'est téléporté,
 * les collisions comptent) et cherche les contacts entre les pieds (segment talon -> pointe, balayé entre deux ticks)
 * et les cibles. Un coup ne blesse que si le pied atteint vraiment la cible.
 * <ul>
 *   <li>Premier Hachis : l'élan est allongé (ou raccourci) pour que la pointe du pied arrive sur la cible visée ;</li>
 *   <li>Extra Hachis : approche pendant le saut, rafale (dégâts répartis sur quelques coups), coup final ;</li>
 *   <li>Flambage Shot : le saut est corrigé pour que le talon tombe sur le haut de la cible, qui est plaquée au sol ;
 *       quand elle touche le sol, une seconde déflagration blesse ce qui l'entoure.</li>
 * </ul>
 * Jamais de destruction du terrain ni de feu posé : en mode Diable, seules les cibles touchées brûlent.
 */
public final class BlackLegAttacks {
	/** Ticks sans dégâts de chute après une fin de mouvement en l'air. */
	private static final int SAFE_FALL_TICKS = 100;
	/** Marge autour de la boîte des cibles pour le contact du pied (épaisseur de la jambe). */
	private static final double FOOT_RADIUS = 0.3;
	private static final Identifier ANCHOR_JUMP = MinePiece.id("blackleg_anchor_jump");
	private static final Identifier FLOAT_ID = MinePiece.id("blackleg_float");

	private static final class Cast {
		final UUID id;
		final String name;
		final BlackLegMoves.Move move;
		final boolean enhanced;
		final long start;
		final ResourceKey<Level> dimension;
		final Vec3 origin;
		final float yaw;
		final Vec3 forward, left;
		/** Décalage d'approche (repère perso, blocs) atteint en fin de rampe, et sa rampe [rampFrom, rampTo] en ticks. */
		Vec3 approach = Vec3.ZERO;
		float rampFrom, rampTo;
		/** Hauteur d'approche, rendue entre dropFrom et dropTo (Flambage Shot : retour au sol). */
		double lift;
		float dropFrom = Float.MAX_VALUE, dropTo = Float.MAX_VALUE;
		/** Avancée maximale (repère perso, blocs) à partir du tick capFrom : on ne rentre pas dans la cible. */
		double maxForward = Double.MAX_VALUE;
		float capFrom;
		final boolean airborneMove;
		UUID target;
		/** Coups de la rafale qui blessent (indices dans les événements kick_*). */
		final Set<Integer> damagingKicks = new HashSet<>();
		/** Cibles déjà touchées par le coup en cours (clé : numéro du coup). */
		final Map<Integer, Set<UUID>> struck = new HashMap<>();
		int kickCount;
		UUID slamTarget;
		int slamTick;
		Vec3 lastPos;

		Cast(ServerPlayer p, String name, BlackLegMoves.Move move, boolean enhanced, float yaw) {
			this.id = p.getUUID();
			this.name = name;
			this.move = move;
			this.enhanced = enhanced;
			this.start = p.level().getGameTime();
			this.dimension = p.level().dimension();
			this.origin = p.position();
			this.yaw = yaw;
			float r = yaw * Mth.DEG_TO_RAD;
			this.forward = new Vec3(-Mth.sin(r), 0, Mth.cos(r));
			this.left = new Vec3(Mth.cos(r), 0, Mth.sin(r));
			boolean air = false;
			for (int t = 0; t <= move.ticks(); t++) {
				if (Math.abs(move.motion(t).y) > 0.01 || Math.abs(move.motion(t).z) > 0.01) {
					air = true;
					break;
				}
			}
			this.airborneMove = air;
			this.lastPos = this.origin;
		}

		/** Vecteur du repère perso (x gauche, y haut, z avant) vers le monde. */
		Vec3 world(Vec3 ch) {
			return this.left.scale(ch.x).add(0, ch.y, 0).add(this.forward.scale(ch.z));
		}

		/** Position voulue du joueur au tick (fractionnaire) t. */
		Vec3 desired(float t) {
			Vec3 m = this.move.motion(t);
			double k = ramp(t, this.rampFrom, this.rampTo);
			double drop = 1.0 - ramp(t, this.dropFrom, this.dropTo);
			Vec3 off = new Vec3(this.approach.x * k, this.lift * k * drop, this.approach.z * k);
			double z = m.z + off.z;
			if (t >= this.capFrom && z > this.maxForward) {
				z = this.maxForward;
			}
			return this.origin.add(world(new Vec3(m.x + off.x, m.y + off.y, z)));
		}
	}

	private static final Map<UUID, Cast> CASTS = new HashMap<>();
	private static final Map<UUID, int[]> SAFE_FALL = new HashMap<>();

	private BlackLegAttacks() {}

	public static boolean active(ServerPlayer p) {
		return CASTS.containsKey(p.getUUID());
	}

	public static boolean noFallDamage(ServerPlayer p) {
		return active(p) || SAFE_FALL.containsKey(p.getUUID());
	}

	public static void cleanupAll() {
		CASTS.clear();
		SAFE_FALL.clear();
		LAST_KICK.clear();
	}

	/** Dernier coup de pied simple de chaque joueur (tick de jeu). */
	private static final Map<UUID, Long> LAST_KICK = new HashMap<>();

	/** Un coup de pied simple a-t-il été donné il y a au plus « ticks » ticks ? (épreuve de Zeff : le coup qui tue en est-il un ?) */
	public static boolean kickedWithin(ServerPlayer p, int ticks) {
		Long last = LAST_KICK.get(p.getUUID());
		return last != null && p.level().getGameTime() - last <= ticks;
	}

	/**
	 * Coup de pied simple du clic gauche (le client du joueur l'a déjà joué) : montré aux autres joueurs proches, avec un
	 * souffle. Rien d'autre : le coup lui-même reste le coup normal de Minecraft (dégâts, recharge, recul).
	 */
	public static void basicKick(ServerPlayer p, boolean right) {
		if (!BlackLegStyle.kicks(p) || !Boolean.TRUE.equals(p.getAttached(BlackLegStyle.GUARD)) || !p.getMainHandItem().isEmpty()
				|| p.isSpectator() || active(p) || !(p.level() instanceof ServerLevel level)) {
			return;
		}
		long now = level.getGameTime();
		Long last = LAST_KICK.get(p.getUUID());
		if (last != null && now - last < 3) {
			return;
		}
		LAST_KICK.put(p.getUUID(), now);
		String anim = right ? "kick_basic_r" : "kick_basic_l";
		BlackLegFxPayload show = new BlackLegFxPayload(BlackLegFxPayload.ANIM, p.getId(), p.getX(), p.getY(), p.getZ(), p.getYRot(),
				0.0F, BlackLegFxPayload.animIndex(anim));
		double range = BlackLegConfig.get().fxRange;
		for (ServerPlayer viewer : level.players()) {
			if (viewer != p && viewer.position().distanceToSqr(p.position()) <= range * range) {
				ServerPlayNetworking.send(viewer, show);
			}
		}
		sound(level, p.position().add(0, 0.8, 0), BlackLegSounds.WHOOSH, 0.45F, 1.25F + level.getRandom().nextFloat() * 0.2F);
	}

	/**
	 * Dégâts reçus (AFTER_DAMAGE) : un coup de pied simple (vrai coup au corps à corps, mains vides, page du style affichée)
	 * porté en Diable Jambe embrase la cible quelques secondes (diableBurnSeconds), avec un éclat de flammes au point
	 * d'impact. Le terrain ne brûle jamais.
	 */
	public static void basicKickLanded(LivingEntity e, net.minecraft.world.damagesource.DamageSource source, boolean blocked) {
		if (blocked || !(source.getDirectEntity() instanceof ServerPlayer p) || !source.is(net.minecraft.world.damagesource.DamageTypes.PLAYER_ATTACK)
				|| !minepiece.noah.haki.Busoshoku.isMeleeInProgress(p) || !BlackLegStyle.diable(p)
				|| !Boolean.TRUE.equals(p.getAttached(BlackLegStyle.GUARD)) || !p.getMainHandItem().isEmpty() || active(p)
				|| !(p.level() instanceof ServerLevel level)) {
			return;
		}
		BlackLegConfig cfg = BlackLegConfig.get();
		if (cfg.diableBurnSeconds > 0 && e.isAlive()) {
			e.igniteForSeconds(cfg.diableBurnSeconds);
		}
		Vec3 eye = p.getEyePosition();
		Vec3 at = e.getBoundingBox().inflate(0.05).clip(eye, eye.add(p.getLookAngle().scale(6.0)))
				.orElse(e.position().add(0, e.getBbHeight() * 0.5, 0));
		broadcast(level, at, new BlackLegFxPayload(BlackLegFxPayload.IMPACT, p.getId(), at.x, at.y, at.z, 2.0F, p.getYRot(),
				BlackLegFxPayload.HIT_EXTRA));
		sound(level, at, BlackLegSounds.FIRE_HIT, 0.6F, 1.15F + level.getRandom().nextFloat() * 0.2F);
	}

	/** Mort, déconnexion, changement de dimension : contrôles et gravité rendus, l'animation s'arrête chez tous. */
	public static void cancel(ServerPlayer p) {
		Cast c = CASTS.remove(p.getUUID());
		if (c == null) {
			return;
		}
		release(p);
		BlackLegFxPayload stop = new BlackLegFxPayload(BlackLegFxPayload.CANCEL, p.getId(), p.getX(), p.getY(), p.getZ(), 0, 0, 0);
		if (p.level() instanceof ServerLevel level) {
			broadcast(level, p.position(), stop);
		}
		ServerPlayNetworking.send(p, stop);
	}

	/**
	 * Lance un mouvement (nom BlackLegMoves.*, version Diable si enhanced). Renvoie false (pas de recharge) si le joueur ne
	 * peut pas bouger (spectateur, monté).
	 */
	public static boolean start(ServerPlayer p, String name, boolean enhanced) {
		if (!(p.level() instanceof ServerLevel level) || p.isSpectator() || p.isPassenger() || active(p)) {
			return false;
		}
		BlackLegConfig cfg = BlackLegConfig.get();
		BlackLegMoves.Move move = BlackLegMoves.get(name, enhanced);
		double range = switch (name) {
			case BlackLegMoves.PREMIER -> cfg.premierRange;
			case BlackLegMoves.EXTRA -> cfg.extraRange;
			case BlackLegMoves.FLAMBAGE -> cfg.flambageRange;
			default -> 0;
		};
		LivingEntity target = range > 0 ? findTarget(level, p, range) : null;
		float yaw = p.getYRot();
		if (target != null) {
			Vec3 to = target.position().subtract(p.position());
			if (to.horizontalDistanceSqr() > 1.0E-4) {
				yaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
			}
		}
		Cast c = new Cast(p, name, move, enhanced, yaw);
		if (target != null) {
			c.target = target.getUUID();
		}
		plan(c, target);
		CASTS.put(p.getUUID(), c);
		SAFE_FALL.remove(p.getUUID());
		anchor(p, true);
		if (c.airborneMove) {
			floating(p, true);
			push(p, Vec3.ZERO, true);
		}
		String anim = enhanced && !name.equals(BlackLegMoves.ACTIVATION) && !name.equals(BlackLegMoves.DEACTIVATION)
				? name + "_enhanced" : name;
		float seed = level.getRandom().nextFloat() * 100000.0F;
		broadcast(level, c.origin, new BlackLegFxPayload(BlackLegFxPayload.ANIM, p.getId(), c.origin.x, c.origin.y, c.origin.z,
				yaw, seed, BlackLegFxPayload.animIndex(anim)));
		return true;
	}

	/** Approche vers la cible : décalage du repère perso appliqué progressivement pendant l'élan / le saut. */
	private static void plan(Cast c, LivingEntity target) {
		BlackLegConfig cfg = BlackLegConfig.get();
		BlackLegMoves.Move m = c.move;
		switch (c.name) {
			case BlackLegMoves.PREMIER -> {
				int hit = Math.max(1, m.event("impact"));
				c.rampFrom = Math.max(0, m.event("dash"));
				c.rampTo = hit;
				if (target == null) {
					return;
				}
				double dist = horizontal(c, target);
				double reach = m.motion(hit).z + m.foot(true, false, hit).z;
				double dz = dist - target.getBbWidth() * 0.5 - reach + 0.15;
				double maxDz = cfg.premierRange - reach;
				c.approach = new Vec3(0, 0, Mth.clamp(dz, -m.motion(hit).z * 0.8, maxDz));
				// après l'impact, la glissade s'arrête devant la cible (si elle n'a pas été projetée, on ne la traverse pas)
				c.maxForward = Math.max(dist - target.getBbWidth() * 0.5 - 0.45, c.approach.z + m.motion(hit).z);
				c.capFrom = hit;
				// hauteur : la pointe vise le milieu du tronc de la cible
				double footY = m.motion(hit).y + m.foot(true, false, hit).y;
				double want = target.getY() + target.getBbHeight() * 0.55 - c.origin.y;
				c.lift = Mth.clamp(want - footY, -0.8, 2.0);
				c.dropFrom = Math.max(hit + 1, m.event("land") - 3);
				c.dropTo = Math.max(c.dropFrom + 1, m.event("land"));
			}
			case BlackLegMoves.EXTRA -> {
				c.rampFrom = Math.max(0, m.event("crouch"));
				c.rampTo = Math.max(c.rampFrom + 1, m.event("jump") + 2);
				// coups qui blessent : extraHits(Diable) répartis régulièrement sur la rafale
				int kicks = 0;
				for (String ev : m.eventNames()) {
					if (ev.startsWith("kick_")) {
						kicks++;
					}
				}
				c.kickCount = kicks;
				int hits = Math.min(kicks, c.enhanced ? cfg.extraHitsDiable : cfg.extraHits);
				for (int h = 0; h < hits; h++) {
					// coups qui blessent répartis sur la rafale, en préférant ceux qui partent droit devant (pas les coups de côté)
					int base = (int) Math.floor((h + 0.5) * kicks / (double) hits);
					int pick = base;
					for (int d : new int[] {0, 1, -1, 2, -2}) {
						int i = base + d;
						if (i >= 0 && i < kicks && !c.damagingKicks.contains(i) && frontKick(m, i)) {
							pick = i;
							break;
						}
					}
					c.damagingKicks.add(pick);
				}
				if (target == null || kicks == 0) {
					return;
				}
				// la rafale se donne à ~0,85 bloc de la cible (pieds au contact, corps qui ne la touche pas) ; l'élan vers
				// l'avant de l'animation est bloqué à cette distance jusqu'à la réception
				double first = Float.MAX_VALUE;
				for (int i = 0; i < m.eventNames().length; i++) {
					if (m.eventNames()[i].startsWith("kick_")) {
						first = Math.min(first, m.eventTicks()[i]);
					}
				}
				double stand = Math.max(0.0, horizontal(c, target) - target.getBbWidth() * 0.5 - 0.55);
				double dz = stand - m.motion((float) first).z;
				c.approach = new Vec3(0, 0, Mth.clamp(dz, -0.8, cfg.extraRange));
				c.maxForward = stand;
				c.capFrom = 0;
			}
			case BlackLegMoves.FLAMBAGE -> {
				int hit = Math.max(1, m.event("impact"));
				c.rampFrom = Math.max(0, m.event("jump"));
				c.rampTo = hit;
				c.dropFrom = hit + 3;
				c.dropTo = Math.max(c.dropFrom + 1, m.event("land") - 2);
				if (target == null) {
					return;
				}
				// la pointe / le talon du pied droit doit tomber sur le haut de la cible
				Vec3 heel = m.foot(true, true, hit), toe = m.foot(true, false, hit);
				Vec3 foot = heel.add(toe).scale(0.5);
				double reach = m.motion(hit).z + foot.z;
				double dz = horizontal(c, target) - reach;
				c.approach = new Vec3(0, 0, Mth.clamp(dz, -m.motion(hit).z * 0.8, cfg.flambageRange - reach));
				double top = target.getY() + target.getBbHeight() - c.origin.y;
				c.lift = Mth.clamp(top + 0.1 - (m.motion(hit).y + foot.y), -2.0, 3.0);
			}
			default -> {
			}
		}
	}

	/** Coup de la rafale (n-ième événement kick_*) qui part droit devant : pointe du pied devant le corps, peu sur le côté. */
	private static boolean frontKick(BlackLegMoves.Move m, int n) {
		int k = 0;
		for (int i = 0; i < m.eventNames().length; i++) {
			if (m.eventNames()[i].startsWith("kick_")) {
				if (k == n) {
					Vec3 toe = m.foot(m.eventNames()[i].endsWith("R"), false, m.eventTicks()[i]);
					return Math.abs(toe.x) <= 0.45 && toe.z >= 0.3;
				}
				k++;
			}
		}
		return false;
	}

	private static double horizontal(Cast c, LivingEntity e) {
		Vec3 to = e.position().subtract(c.origin);
		return Math.sqrt(to.x * to.x + to.z * to.z);
	}

	/** Tick serveur : fait avancer chaque mouvement en cours. */
	public static void tick(MinecraftServer server) {
		if (!SAFE_FALL.isEmpty()) {
			SAFE_FALL.entrySet().removeIf(e -> {
				ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
				if (p == null || p.onGround() || p.isInWater() || --e.getValue()[0] <= 0) {
					return true;
				}
				p.resetFallDistance();
				return false;
			});
		}
		if (CASTS.isEmpty() || !server.tickRateManager().runsNormally()) {
			return;
		}
		for (Cast c : new ArrayList<>(CASTS.values())) {
			ServerPlayer p = server.getPlayerList().getPlayer(c.id);
			if (p == null || !p.isAlive() || p.isSpectator() || !(p.level() instanceof ServerLevel level)) {
				if (p != null) {
					cancel(p);
				} else {
					CASTS.remove(c.id);
				}
				continue;
			}
			if (!level.dimension().equals(c.dimension)) {
				cancel(p);
				continue;
			}
			step(level, p, c, (int) (level.getGameTime() - c.start));
		}
	}

	private static void step(ServerLevel level, ServerPlayer p, Cast c, int t) {
		BlackLegMoves.Move m = c.move;
		p.resetFallDistance();
		// ---- trajectoire : vitesse imposée (anticipation de l'animation + petite correction de dérive)
		if (c.airborneMove && t < m.ticks()) {
			Vec3 now = c.desired(t), next = c.desired(t + 1);
			Vec3 drift = now.subtract(p.position()).scale(0.35);
			if (drift.length() > 0.6) {
				drift = drift.normalize().scale(0.6);
			}
			push(p, next.subtract(now).add(drift), true);
		}

		// ---- événements de la chronologie
		for (int i = 0; i < m.eventNames().length; i++) {
			if ((int) Math.floor(m.eventTicks()[i]) == t) {
				event(level, p, c, m.eventNames()[i], i, t);
			}
		}

		// ---- contacts des pieds
		switch (c.name) {
			case BlackLegMoves.PREMIER -> {
				int hit = m.event("impact");
				if (t >= hit - 1 && t <= hit + 3) {
					strike(level, p, c, 0, true, t, BlackLegFxPayload.HIT_PREMIER);
				}
			}
			case BlackLegMoves.EXTRA -> {
				int k = 0;
				for (int i = 0; i < m.eventNames().length; i++) {
					String n = m.eventNames()[i];
					if (n.startsWith("kick_")) {
						float et = m.eventTicks()[i];
						if (c.damagingKicks.contains(k) && t >= Math.floor(et) - 1 && t <= Math.floor(et) + 1) {
							strike(level, p, c, 100 + k, n.endsWith("R"), t, BlackLegFxPayload.HIT_EXTRA);
						}
						k++;
					} else if (n.equals("final_impact")) {
						int ft = (int) Math.floor(m.eventTicks()[i]);
						if (t >= ft - 1 && t <= ft + 2) {
							strike(level, p, c, 1, true, t, BlackLegFxPayload.HIT_EXTRA_FINAL);
							strike(level, p, c, 1, false, t, BlackLegFxPayload.HIT_EXTRA_FINAL);
						}
					}
				}
			}
			case BlackLegMoves.FLAMBAGE -> {
				int hit = m.event("impact");
				if (t >= hit - 2 && t <= hit + 2) {
					strike(level, p, c, 0, true, t, BlackLegFxPayload.HIT_FLAMBAGE);
				}
				if (t == hit + 3 && c.struck.getOrDefault(0, Set.of()).isEmpty()) {
					groundSlam(level, p, c);   // aucune cible : le talon frappe le sol devant
				}
				slamFollow(level, p, c, t);
			}
			default -> {
			}
		}
		c.lastPos = p.position();

		if (t >= m.ticks()) {
			if (c.slamTarget != null) {
				Entity e = level.getEntity(c.slamTarget);
				slam(level, p, c, e instanceof LivingEntity le ? le.position() : p.position(), e);
			}
			CASTS.remove(c.id);
			release(p);
		}
	}

	// ------------------------------------------------------------------ événements (sons, effets)

	private static void event(ServerLevel level, ServerPlayer p, Cast c, String name, int index, int t) {
		boolean fire = c.enhanced || BlackLegStyle.diable(p);
		Vec3 here = p.position();
		switch (name) {
			case "spin_start" -> follow(level, p, BlackLegSounds.SPIN, 1.4F, 1.0F);
			case "sparks", "flare" -> follow(level, p, BlackLegSounds.CRACKLE, 1.0F, 1.0F);
			case "brake", "land" -> {
				sound(level, here, BlackLegSounds.LAND, 1.0F, 1.0F);
				broadcast(level, here, new BlackLegFxPayload(BlackLegFxPayload.LAND, p.getId(), here.x, here.y, here.z, 0, 0, fire ? 1 : 0));
			}
			case "heat_start" -> follow(level, p, BlackLegSounds.HEAT, 1.2F, 1.0F);
			case "ignite" -> follow(level, p, BlackLegSounds.IGNITE, 2.0F, 1.0F);
			case "stomp" -> sound(level, here, BlackLegSounds.LAND, 1.2F, 0.8F);
			case "smoke_puff" -> sound(level, here, BlackLegSounds.EXTINGUISH, 1.2F, 1.0F);
			case "dash" -> follow(level, p, BlackLegSounds.DASH, 1.5F, c.enhanced ? 0.9F : 1.05F);
			case "spin", "flip" -> follow(level, p, BlackLegSounds.SPIN, 1.2F, 1.1F);
			case "crouch" -> {
			}
			case "jump" -> {
				follow(level, p, BlackLegSounds.WHOOSH, 1.0F, 0.8F);
				if (c.name.equals(BlackLegMoves.EXTRA)) {
					follow(level, p, BlackLegSounds.BARRAGE, 2.0F, c.enhanced ? 1.15F : 1.0F);
				}
			}
			default -> {
				if (name.startsWith("kick_") && index % 3 == 0) {
					follow(level, p, BlackLegSounds.WHOOSH, 0.5F, 1.2F + level.getRandom().nextFloat() * 0.3F);
				}
			}
		}
	}

	// ------------------------------------------------------------------ contacts

	/**
	 * Contact du pied (droit ou gauche) entre le tick précédent et ce tick : segment talon -> pointe balayé sur quatre
	 * sous-pas. Chaque cible n'est touchée qu'une fois par coup (clé blow).
	 */
	private static void strike(ServerLevel level, ServerPlayer p, Cast c, int blow, boolean right, int t, int hitKind) {
		Set<UUID> done = c.struck.computeIfAbsent(blow, k -> new HashSet<>());
		BlackLegMoves.Move m = c.move;
		Vec3 pos = p.position();
		List<Vec3> pts = new ArrayList<>();
		for (int s = 0; s <= 3; s++) {
			float f = s / 3.0F;
			float tt = t - 1 + f;
			Vec3 base = c.lastPos.lerp(pos, f);
			Vec3 heel = base.add(c.world(m.foot(right, true, tt)));
			Vec3 toe = base.add(c.world(m.foot(right, false, tt)));
			for (int k = 0; k <= 4; k++) {
				pts.add(heel.lerp(toe, k / 4.0));
			}
		}
		AABB zone = bounds(pts).inflate(1.5);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, zone, e -> canTarget(p, e))) {
			if (done.contains(e.getUUID())) {
				continue;
			}
			AABB box = e.getBoundingBox().inflate(FOOT_RADIUS);
			Vec3 contact = null;
			for (Vec3 q : pts) {
				if (box.contains(q)) {
					contact = q;
					break;
				}
			}
			if (contact == null) {
				continue;
			}
			done.add(e.getUUID());
			hit(level, p, c, e, contact, hitKind);
		}
	}

	private static void hit(ServerLevel level, ServerPlayer p, Cast c, LivingEntity e, Vec3 at, int hitKind) {
		BlackLegConfig cfg = BlackLegConfig.get();
		boolean fire = c.enhanced;
		float amount;
		switch (hitKind) {
			case BlackLegFxPayload.HIT_PREMIER -> amount = damage(p, fire ? cfg.premierDamageDiable : cfg.premierDamage);
			case BlackLegFxPayload.HIT_EXTRA -> {
				double total = fire ? cfg.extraDamageDiable : cfg.extraDamage;
				int hits = Math.max(1, c.damagingKicks.size());
				amount = damage(p, total * (1.0 - cfg.extraFinalShare) / hits);
			}
			case BlackLegFxPayload.HIT_EXTRA_FINAL -> amount = damage(p, (fire ? cfg.extraDamageDiable : cfg.extraDamage) * cfg.extraFinalShare);
			default -> amount = damage(p, fire ? cfg.flambageDamageDiable : cfg.flambageDamage);
		}
		e.setInvulnerableTime(0);
		e.damageCooldownTime = 0;   // 26.3 : second délai entre deux dégâts (sans lui, la rafale ne compte qu'un coup sur cinq)
		e.hurtServer(level, level.damageSources().playerAttack(p), amount);
		if (fire && cfg.diableBurnSeconds > 0 && e.isAlive()) {
			e.igniteForSeconds(cfg.diableBurnSeconds);   // la cible brûle quelques secondes, le terrain jamais
		}
		switch (hitKind) {
			case BlackLegFxPayload.HIT_PREMIER -> push(e, c.forward.scale(cfg.premierKnockback).add(0, 0.35, 0), false);
			case BlackLegFxPayload.HIT_EXTRA -> {
				// la rafale garde la cible devant le lanceur, un peu soulevée
				e.setDeltaMovement(e.getDeltaMovement().multiply(0.2, 0, 0.2).add(0, 0.12, 0));
				e.needsSync = true;
				if (e instanceof ServerPlayer sp) {
					sp.connection.send(new ClientboundSetEntityMotionPacket(sp));
				}
			}
			case BlackLegFxPayload.HIT_EXTRA_FINAL -> push(e, c.forward.scale(cfg.extraFinalKnockback).add(0, 0.45, 0), false);
			default -> {
				// Flambage Shot : la cible est plaquée au sol ; la déflagration part quand elle le touche
				push(e, new Vec3(c.forward.x * 0.2, -cfg.flambageSlamSpeed, c.forward.z * 0.2), true);
				c.slamTarget = e.getUUID();
				c.slamTick = (int) (level.getGameTime() - c.start);
			}
		}
		float strength = fire ? 2 : 1;
		broadcast(level, at, new BlackLegFxPayload(BlackLegFxPayload.IMPACT, p.getId(), at.x, at.y, at.z, strength, c.yaw, hitKind));
		if (hitKind == BlackLegFxPayload.HIT_EXTRA) {
			sound(level, at, fire ? BlackLegSounds.FIRE_HIT : BlackLegSounds.HIT, 0.7F, 1.1F + level.getRandom().nextFloat() * 0.25F);
		} else {
			sound(level, at, fire ? BlackLegSounds.FIRE_HIT : BlackLegSounds.HIT, 1.6F, hitKind == BlackLegFxPayload.HIT_FLAMBAGE ? 0.8F : 1.0F);
		}
	}

	/** Suivi de la cible plaquée : tant qu'elle tombe, elle est poussée vers le bas ; au contact du sol, déflagration. */
	private static void slamFollow(ServerLevel level, ServerPlayer p, Cast c, int t) {
		if (c.slamTarget == null || t <= c.slamTick) {
			return;
		}
		Entity e = level.getEntity(c.slamTarget);
		if (!(e instanceof LivingEntity le) || !le.isAlive()) {
			slam(level, p, c, e != null ? e.position() : p.position(), e);
			return;
		}
		// au sol : drapeau onGround, ou un bloc juste sous les pieds (une cible immobile, sans IA, ne met jamais à jour onGround)
		boolean grounded = le.onGround() || !level.noCollision(le, le.getBoundingBox().move(0, -0.15, 0));
		if (grounded || le.isInWater() || t - c.slamTick > 20) {
			slam(level, p, c, le.position(), le);
			return;
		}
		push(le, new Vec3(0, -BlackLegConfig.get().flambageSlamSpeed, 0), true);
	}

	/** Aucune cible touchée : si le sol est sous le pied, la déflagration part de là. */
	private static void groundSlam(ServerLevel level, ServerPlayer p, Cast c) {
		int hit = c.move.event("impact");
		Vec3 toe = p.position().add(c.world(c.move.foot(true, false, hit)));
		BlockHitResult down = level.clip(new ClipContext(toe.add(0, 0.5, 0), toe.add(0, -3.5, 0), ClipContext.Block.COLLIDER,
				ClipContext.Fluid.ANY, CollisionContext.empty()));
		if (down.getType() == HitResult.Type.BLOCK) {
			slam(level, p, c, down.getLocation(), null);
		}
	}

	/** Seconde déflagration (sans toucher au terrain) : blesse et repousse ce qui entoure le point de chute. */
	private static void slam(ServerLevel level, ServerPlayer p, Cast c, Vec3 at, Entity slammed) {
		c.slamTarget = null;
		BlackLegConfig cfg = BlackLegConfig.get();
		boolean fire = c.enhanced;
		double radius = cfg.flambageSlamRadius * (fire ? 1.25 : 1.0);
		float base = damage(p, cfg.flambageSlamSplash * (fire ? 1.5 : 1.0));
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius, radius * 0.6, radius),
				e -> canTarget(p, e))) {
			Vec3 to = e.position().subtract(at);
			double d = to.length();
			if (d > radius) {
				continue;
			}
			double f = 1.0 - d / radius;
			e.setInvulnerableTime(0);
			e.damageCooldownTime = 0;
			if (e != slammed) {
				e.hurtServer(level, level.damageSources().playerAttack(p), (float) (base * (0.4 + 0.6 * f)));
				if (fire && cfg.diableBurnSeconds > 0 && e.isAlive()) {
					e.igniteForSeconds(cfg.diableBurnSeconds * 0.5F);
				}
			}
			Vec3 flat = new Vec3(to.x, 0, to.z);
			Vec3 dir = flat.lengthSqr() < 1.0E-4 ? c.forward : flat.normalize();
			push(e, dir.scale(0.5 + 0.7 * f).add(0, e == slammed ? 0.35 : 0.3 + 0.3 * f, 0), false);
		}
		broadcast(level, at, new BlackLegFxPayload(BlackLegFxPayload.SLAM, p.getId(), at.x, at.y, at.z, (float) radius, c.yaw, fire ? 1 : 0));
		sound(level, at, fire ? BlackLegSounds.EXPLOSION : BlackLegSounds.SLAM, fire ? 3.0F : 2.0F, 1.0F);
	}

	// ------------------------------------------------------------------ cible

	/**
	 * Cible visée au lancement : la créature la plus proche du regard (cône de 35°, jusqu'à range blocs), visible. Le coup
	 * part vers elle ; sans cible, droit devant.
	 */
	private static LivingEntity findTarget(ServerLevel level, ServerPlayer p, double range) {
		Vec3 eye = p.getEyePosition();
		Vec3 look = p.getLookAngle();
		LivingEntity best = null;
		double bestScore = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(range + 1.0), e -> canTarget(p, e))) {
			Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
			double flat = Math.sqrt(to.x * to.x + to.z * to.z) - e.getBbWidth() * 0.5;
			if (flat > range || flat < -0.5) {
				continue;
			}
			double len = to.length();
			if (len < 1.0E-3) {
				continue;
			}
			double angle = Math.acos(Mth.clamp(to.dot(look) / len, -1.0, 1.0)) * Mth.RAD_TO_DEG;
			if (angle > 35.0 || !p.hasLineOfSight(e)) {
				continue;
			}
			double score = angle + len * 1.5;
			if (score < bestScore) {
				bestScore = score;
				best = e;
			}
		}
		return best;
	}

	static boolean canTarget(ServerPlayer owner, LivingEntity e) {
		if (!e.isAlive() || e.isRemoved() || e.isSpectator() || e == owner) {
			return false;
		}
		if (e instanceof Player pl && pl.isCreative()) {
			return false;
		}
		return !owner.isAlliedTo(e);
	}

	// ------------------------------------------------------------------ utilitaires

	private static double ramp(float t, float from, float to) {
		if (t <= from) {
			return 0.0;
		}
		if (t >= to) {
			return 1.0;
		}
		double u = (t - from) / (to - from);
		return u * u * (3.0 - 2.0 * u);
	}

	private static AABB bounds(List<Vec3> pts) {
		double x0 = Double.MAX_VALUE, y0 = Double.MAX_VALUE, z0 = Double.MAX_VALUE;
		double x1 = -Double.MAX_VALUE, y1 = -Double.MAX_VALUE, z1 = -Double.MAX_VALUE;
		for (Vec3 q : pts) {
			x0 = Math.min(x0, q.x);
			y0 = Math.min(y0, q.y);
			z0 = Math.min(z0, q.z);
			x1 = Math.max(x1, q.x);
			y1 = Math.max(y1, q.y);
			z1 = Math.max(z1, q.z);
		}
		return new AABB(x0, y0, z0, x1, y1, z1);
	}

	private static float damage(ServerPlayer p, double base) {
		BlackLegConfig cfg = BlackLegConfig.get();
		double d = base * cfg.damageMultiplier;
		d *= 1.0 + Math.min(cfg.levelBonusMax, ModAttachments.level(p).level() * cfg.levelBonusPerLevel);
		d *= 1.0 + ModAttachments.stats(p).melee() * cfg.meleeBonusPerPoint;
		return (float) d;
	}

	private static void release(ServerPlayer p) {
		anchor(p, false);
		floating(p, false);
		if (!p.onGround()) {
			SAFE_FALL.put(p.getUUID(), new int[] {SAFE_FALL_TICKS});
		}
	}

	/** Lanceur planté pendant le mouvement : la trajectoire vient de l'animation (même identifiant que l'ancrage du Mochi). */
	private static void anchor(ServerPlayer p, boolean on) {
		AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
		AttributeInstance jump = p.getAttribute(Attributes.JUMP_STRENGTH);
		if (on) {
			if (speed != null) {
				speed.addOrUpdateTransientModifier(new AttributeModifier(MochiAbilities.ANCHOR_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			}
			if (jump != null) {
				jump.addOrUpdateTransientModifier(new AttributeModifier(ANCHOR_JUMP, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			}
		} else {
			if (speed != null) {
				speed.removeModifier(MochiAbilities.ANCHOR_ID);
			}
			if (jump != null) {
				jump.removeModifier(ANCHOR_JUMP);
			}
		}
	}

	private static void floating(ServerPlayer p, boolean on) {
		AttributeInstance gravity = p.getAttribute(Attributes.GRAVITY);
		if (gravity == null) {
			return;
		}
		if (on) {
			gravity.addOrUpdateTransientModifier(new AttributeModifier(FLOAT_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		} else {
			gravity.removeModifier(FLOAT_ID);
		}
	}

	private static void push(LivingEntity e, Vec3 v, boolean replace) {
		double k = replace ? 1.0 : 1.0 - Math.min(1.0, e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)) * 0.7;
		e.setDeltaMovement(replace ? v : e.getDeltaMovement().add(v.scale(k)));
		e.needsSync = true;
		if (e instanceof ServerPlayer sp) {
			sp.connection.send(new ClientboundSetEntityMotionPacket(sp));
		}
	}

	private static void sound(ServerLevel level, Vec3 at, SoundEvent s, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, volume, pitch);
	}

	private static void follow(ServerLevel level, ServerPlayer p, SoundEvent s, float volume, float pitch) {
		level.playSound(null, p, s, SoundSource.PLAYERS, volume, pitch);
	}

	static void broadcast(ServerLevel level, Vec3 at, BlackLegFxPayload payload) {
		double range = BlackLegConfig.get().fxRange;
		for (ServerPlayer viewer : level.players()) {
			if (viewer.position().distanceToSqr(at) <= range * range) {
				ServerPlayNetworking.send(viewer, payload);
			}
		}
	}
}
