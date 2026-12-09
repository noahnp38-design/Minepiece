package minepiece.noah.sword.tech;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.HakiData;
import minepiece.noah.sword.DrawState;
import minepiece.noah.sword.SwordGear;
import minepiece.noah.sword.SwordStyle;
import minepiece.noah.sword.SwordTechniques;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Déroulement des techniques d'épéiste, entièrement côté serveur :
 *  1. validation (TechRunner.start) : technique débloquée, style et sabres équipés, recharge, endurance, Haki ;
 *  2. lancement : état ATTACKING (SwordGear), recharge, endurance, expérience, paquet PlayPayload à tous ceux qui voient
 *     le joueur (animation et effets rejoués avec les mêmes ticks) ;
 *  3. chaque tick : déplacements (dash, saut, course...), coups (formes TechDef.Shape, dégâts éventuellement retardés,
 *     ondes qui avancent au sol), lames d'air (TechBlades), sons, comportement spécial (TechBehaviors) ;
 *  4. fin : sabres de nouveau en main (ou rengainés pour une technique Iai qui finit au fourreau).
 *
 * Dégâts d'un coup = SwordTechniques.damage(sabres tenus, coefficient de la technique × coefficient du coup)
 * × (1 + 0,4 % par niveau de maîtrise) × Haki (Armement, Rois) × combo (Nitoryu enchaîné).
 */
public final class TechRunner {
	private TechRunner() {}

	/** Bonus d'enchaînement du Nitoryu : technique lancée moins de COMBO_WINDOW ticks après la fin d'une autre. */
	public static final int COMBO_WINDOW = 40;
	public static final float COMBO_BONUS = 1.15F;

	private static final Map<UUID, Run> RUNS = new HashMap<>();
	private static final Map<UUID, Map<String, Long>> COOLDOWNS = new HashMap<>();
	private static final Map<UUID, Long> NITORYU_END = new HashMap<>();
	private static final List<Delayed> DELAYED = new ArrayList<>();
	private static int seeds = 0x5EED;

	/** Coup retardé (coupe qui n'apparaît qu'au claquement du rengainage). */
	private record Delayed(Run run, long due, LivingEntity target, float amount, TechDef.Hit hit, Vec3 dir) {}

	/** Onde qui avance au sol (Daishinkan, Samon...). */
	private static final class Front {
		final TechDef.Hit hit;
		final Vec3 origin, dir;
		double dist;
		final Set<Integer> done = new HashSet<>();

		Front(TechDef.Hit hit, Vec3 origin, Vec3 dir) {
			this.hit = hit;
			this.origin = origin;
			this.dir = dir;
		}
	}

	/** Une technique en cours. */
	public static final class Run {
		public final ServerPlayer player;
		public final TechDef def;
		final TechBehaviors.TechBehavior behavior;
		long start;
		final int seed;
		public final int flags;
		final float comboK, rangeK;
		/** Dimension du lancer : la technique s'arrête si le joueur en change (portail, téléportation). */
		final net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension;
		/** Direction horizontale de la technique (regard au lancement, mise à jour aux dashs). */
		public Vec3 look;
		Vec3 pathFrom, pathTo;
		private final int[] hitDone;
		/** Dernier tick traité : monde figé (/tick freeze), le même tick ne rejoue pas ses coups, tirs et sons. */
		private int lastT = Integer.MIN_VALUE;
		private final List<Front> fronts = new ArrayList<>();
		private final Set<String> marks = new HashSet<>();
		private int xpHits;
		private boolean finish;
		Vec3 dashDir;
		boolean hovering;

		Run(ServerPlayer player, TechDef def, int seed, int flags, float comboK) {
			this.player = player;
			this.def = def;
			this.behavior = TechBehaviors.get(def.behavior());
			this.start = player.level().getGameTime();
			this.seed = seed;
			this.flags = flags;
			this.comboK = comboK;
			this.rangeK = (flags & TechNet.F_KING) != 0 ? 1.2F : 1.0F;
			this.dimension = player.level().dimension();
			this.look = TechHits.flat(player.getYRot());
			this.pathFrom = player.position();
			this.pathTo = player.position();
			this.hitDone = new int[def.hits().size()];
		}

		public int age() {
			return (int) (this.player.level().getGameTime() - this.start);
		}

		public boolean flag(String name) {
			return this.marks.contains(name);
		}

		public void setFlag(String name) {
			this.marks.add(name);
		}

		/** Saute à ce tick de la chronologie (animation comprise : les clients sont prévenus). */
		public void jumpTo(int tick) {
			this.start = this.player.level().getGameTime() - tick;
			broadcast(this);
		}

		public void finishNow() {
			this.finish = true;
		}

		/** Dégâts d'un coup de coefficient coef (avant le multiplicateur propre à la cible). */
		public float damage(float coef) {
			List<ItemStack> held = SwordGear.slots(this.player).held(this.def.swords());
			float d = SwordTechniques.damage(held, this.def.damage() * coef);
			d *= 1.0F + SwordSkills.DAMAGE_PER_LEVEL * (SwordSkills.level(this.player, this.def.style()) - 1);
			if ((this.flags & TechNet.F_ARMAMENT) != 0) d *= this.def.haki().armament();
			if ((this.flags & TechNet.F_KING) != 0) d *= this.def.haki().king();
			return d * this.comboK;
		}

		/** Cible touchée : expérience de maîtrise (3 cibles au plus par technique). */
		void registerHit(LivingEntity e) {
			if (this.xpHits < SwordSkills.XP_MAX_HITS) {
				this.xpHits++;
				SwordSkills.addXp(this.player, this.def.style(), SwordSkills.XP_HIT);
			}
		}
	}

	public static void init() {
		TechData.init();
		TechBehaviors.init();
		TechNet.init();
		SwordSkills.init();
		TechBlades.init();
		TechCommands.init();
		ServerTickEvents.END_SERVER_TICK.register(TechRunner::tick);
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTING.register(s -> SwordTechs.loadServerConfig());
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (entity instanceof ServerPlayer p) {
				Run run = RUNS.get(p.getUUID());
				if (run != null) return run.behavior.hurt(run, source, amount);
			}
			return true;
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			ServerPlayer p = handler.getPlayer();
			Run run = RUNS.remove(p.getUUID());
			if (run != null && run.hovering) p.setNoGravity(false);
			TechBlades.clear(p);
		});
	}

	public static boolean running(Player p) {
		return RUNS.containsKey(p.getUUID());
	}

	/** Multiplicateur d'enchaînement de la technique en cours (Nitoryu enchaîné à temps : COMBO_BONUS), 1 sinon. */
	public static float comboBonus(Player p) {
		Run run = RUNS.get(p.getUUID());
		return run == null ? 1.0F : run.comboK;
	}

	// ------------------------------------------------------------------ touches

	/**
	 * Touche W X C V (key 0..3). @return null si aucune technique n'est équipée à cette touche pour le style concerné
	 * (l'ancien système décide), sinon true si la touche est prise par l'épéiste, false si elle revient au fruit.
	 */
	public static Boolean key(ServerPlayer p, int key, boolean pressed) {
		DrawState st = SwordGear.state(p);
		SwordStyle style = st == DrawState.SHEATHED ? SwordGear.activeStyle(p) : SwordGear.draw(p).swordStyle();
		TechDef t = SwordSkills.equipped(p, style, key);
		if (t == null || !SwordSkills.styleOpen(p, t.style())) return null;
		if (!pressed) return st != DrawState.SHEATHED;
		switch (st) {
			case DRAWN -> {
				start(p, t);
				return true;
			}
			case SHEATHED -> {
				if (p.getAttached(ModAttachments.FRUIT) != null) return false;   // sabres rangés : la touche reste au fruit
				if (t.iai()) {
					// technique Iai : elle part du fourreau (son animation dégaine)
					if (SwordGear.canDraw(p, t.style())) start(p, t);
				} else if (SwordGear.startDraw(p, t.style(), false)) {
					SwordGear.queueTechnique(p, pl -> {
						TechDef again = SwordSkills.equipped(pl, t.style(), key);
						if (again != null) start(pl, again);
					});
				}
				return true;
			}
			default -> {
				return true;   // dégainage, rangement ou technique en cours
			}
		}
	}

	// ------------------------------------------------------------------ lancement

	/** Lance la technique si tout est permis ; explique sinon. */
	public static boolean start(ServerPlayer p, TechDef t) {
		if (RUNS.containsKey(p.getUUID()) || !p.isAlive() || p.isSpectator()) return false;
		if (!SwordSkills.unlocked(p, t)) {
			p.sendOverlayMessage(Component.literal("§7" + t.name() + " : maîtrise " + t.style().displayName + " niveau " + t.level() + " requise"));
			return false;
		}
		if (!SwordGear.usable(p, t.style()) || SwordGear.slots(p).count() < t.swords()) {
			p.sendOverlayMessage(Component.literal("§7" + t.name() + " : il faut " + t.swords() + " sabre(s) équipé(s) en " + t.style().displayName));
			return false;
		}
		DrawState st = SwordGear.state(p);
		SwordStyle held = SwordGear.draw(p).swordStyle();
		if (st == DrawState.DRAWN && held != t.style()) {
			p.sendOverlayMessage(Component.literal("§7" + t.name() + " : rengaine puis dégaine en " + t.style().displayName));
			return false;
		}
		if (st != DrawState.DRAWN && !(st == DrawState.SHEATHED && t.iai())) return false;
		long left = remaining(p, t.id());
		if (left > 0) {
			p.sendOverlayMessage(Component.literal("§7" + t.name() + " : encore " + String.format("%.1f", left / 20.0) + " s"));
			return false;
		}
		switch (t.haki().require()) {
			case ARMAMENT -> {
				if (!HakiData.has(p, HakiData.F_ARM)) {
					p.sendOverlayMessage(Component.literal("§7" + t.name() + " : active le Haki de l'Armement (J)"));
					return false;
				}
			}
			case KING -> {
				if (!HakiData.unlocked(p, HakiData.KING)) {
					p.sendOverlayMessage(Component.literal("§7" + t.name() + " : demande le Haki des Rois"));
					return false;
				}
			}
			default -> {
			}
		}
		if (!SwordSkills.spend(p, t.stamina())) {
			p.sendOverlayMessage(Component.literal("§7Pas assez d'endurance pour " + t.name()));
			return false;
		}
		int flags = 0;
		if (HakiData.has(p, HakiData.F_ARM)) flags |= TechNet.F_ARMAMENT;
		if (HakiData.has(p, HakiData.F_INFUSE) || HakiData.has(p, HakiData.F_KING_HOLD)) flags |= TechNet.F_KING;
		float combo = 1.0F;
		Long last = NITORYU_END.get(p.getUUID());
		if (t.style() == SwordStyle.NITORYU && last != null && p.level().getGameTime() - last <= COMBO_WINDOW) {
			combo = COMBO_BONUS;
			flags |= TechNet.F_COMBO;
		}
		SwordGear.beginTechnique(p, t.style());
		Run run = new Run(p, t, seeds = seeds * 1103515245 + 12345, flags, combo);
		// technique Iai lancée sabres rangés : l'animation commence au tick où les sabres sont au fourreau
		if (st == DrawState.SHEATHED) run.start -= t.iaiFrom();
		RUNS.put(p.getUUID(), run);
		setCooldown(p, t);
		SwordSkills.addXp(p, t.style(), SwordSkills.XP_USE);
		// usure : chaque technique use les vrais sabres tenus
		for (ItemStack s : SwordGear.slots(p).held(t.swords())) {
			if (s.isDamageableItem()) s.hurtAndBreak(1, (ServerLevel) p.level(), p, item -> {});
		}
		broadcast(run);
		run.behavior.start(run);
		process(run, run.age());
		return true;
	}

	static void broadcast(Run run) {
		TechNet.around(run.player, new TechNet.PlayPayload(run.player.getId(), run.def.id(), run.start, run.seed, run.flags, run.player.getYRot()));
	}

	// ------------------------------------------------------------------ déroulement

	private static void tick(MinecraftServer server) {
		if (!server.tickRateManager().runsNormally()) return;   // monde figé (/tick freeze) : tout attend, comme les autres attaques
		Iterator<Run> it = RUNS.values().iterator();
		while (it.hasNext()) {
			Run run = it.next();
			ServerPlayer p = run.player;
			boolean valid = p.isAlive() && !p.isRemoved() && SwordGear.state(p) == DrawState.ATTACKING
					&& p.level().dimension() == run.dimension;
			if (!valid) {
				cleanup(run);
				TechNet.around(p, new TechNet.PlayPayload(p.getId(), "", 0L, 0, 0, 0F));
				it.remove();
				continue;
			}
			int t = run.age();
			if (t > 0) process(run, t);
			if (run.finish || t >= run.def.duration()) {
				run.behavior.end(run);
				cleanup(run);
				SwordGear.endTechnique(p, run.def.endsSheathed());
				if (run.def.style() == SwordStyle.NITORYU) NITORYU_END.put(p.getUUID(), p.level().getGameTime());
				if (run.finish) TechNet.around(p, new TechNet.PlayPayload(p.getId(), "", 0L, 0, 0, 0F));
				it.remove();
			}
		}
		long now = server.overworld().getGameTime();
		Iterator<Delayed> di = DELAYED.iterator();
		while (di.hasNext()) {
			Delayed d = di.next();
			if (d.target.level().getGameTime() < d.due) continue;
			di.remove();
			if (d.target.isAlive() && !d.run.player.isRemoved()) apply(d.run, d.target, d.amount, d.hit, d.dir, true);
		}
		if (now % 20 == 0) {
			COOLDOWNS.values().forEach(m -> m.values().removeIf(end -> end < now - 200));
		}
	}

	private static void cleanup(Run run) {
		if (run.hovering) {
			run.player.setNoGravity(false);
			run.hovering = false;
		}
	}

	private static void process(Run run, int t) {
		if (t == run.lastT) return;
		run.lastT = t;
		ServerPlayer p = run.player;
		ServerLevel level = (ServerLevel) p.level();
		p.resetFallDistance();
		// déplacements
		for (TechDef.Move m : run.def.moves()) {
			if (t < m.tick() || t >= m.tick() + Math.max(1, m.ticks())) continue;
			boolean first = t == m.tick();
			switch (m.type()) {
				case DASH -> {
					if (first) {
						run.dashDir = TechHits.flat(p.getYRot());
						run.look = run.dashDir;
						run.pathFrom = p.position();
					}
					Vec3 v = run.dashDir.scale(m.distance() * m.step(t));
					move(p, new Vec3(v.x, Math.min(0.0, p.getDeltaMovement().y), v.z));
					run.pathTo = p.position().add(v);
					if (t == m.tick() + m.ticks() - 1) run.dashDir = null;
				}
				case CHARGE -> {
					if (first) {
						run.look = TechHits.flat(p.getYRot());
						run.pathFrom = p.position();
					}
					Vec3 v = TechHits.flat(p.getYRot()).scale(m.forward());
					move(p, new Vec3(v.x, p.getDeltaMovement().y, v.z));
					run.pathTo = p.position().add(v);
				}
				case LEAP -> {
					if (first) {
						Vec3 f = TechHits.flat(p.getYRot()).scale(m.forward());
						move(p, new Vec3(f.x, m.up(), f.z));
					}
				}
				case SLAM -> {
					if (first) move(p, new Vec3(p.getDeltaMovement().x * 0.3, m.up(), p.getDeltaMovement().z * 0.3));
				}
				case STOP -> {
					if (first) move(p, Vec3.ZERO);
				}
				case HOVER -> {
					if (first) {
						p.setNoGravity(true);
						run.hovering = true;
						move(p, new Vec3(0, 0.02, 0));
					}
					if (t == m.tick() + m.ticks() - 1) {
						p.setNoGravity(false);
						run.hovering = false;
					}
				}
			}
		}
		// coups
		List<TechDef.Hit> hits = run.def.hits();
		for (int i = 0; i < hits.size(); i++) {
			TechDef.Hit h = hits.get(i);
			if (t < h.tick() || run.hitDone[i] >= h.repeat() || (t - h.tick()) % Math.max(1, h.every()) != 0) continue;
			run.hitDone[i]++;
			hit(run, h, t);
		}
		// ondes au sol
		Iterator<Front> fi = run.fronts.iterator();
		while (fi.hasNext()) {
			Front f = fi.next();
			double from = f.dist;
			f.dist = Math.min(f.hit.range() * run.rangeK, f.dist + f.hit.travel());
			Vec3 a = f.origin.add(f.dir.scale(from)), b = f.origin.add(f.dir.scale(f.dist));
			for (LivingEntity e : TechHits.segment(level, p, a, b, f.hit.width())) {
				if (f.done.add(e.getId())) apply(run, e, run.damage(f.hit.coef()) * run.behavior.multiplier(run, e), f.hit, f.dir, false);
			}
			if (f.dist >= f.hit.range() * run.rangeK) fi.remove();
		}
		// lames d'air
		List<TechDef.Shot> shots = run.def.shots();
		for (int i = 0; i < shots.size(); i++) {
			if (shots.get(i).tick() == t) TechBlades.spawn(run, shots.get(i), i);
		}
		// sons
		for (TechDef.Sound s : run.def.sounds()) {
			if (s.tick() != t) continue;
			SoundEvent ev = net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.getValue(s.id());
			if (ev == null) ev = SoundEvent.createVariableRangeEvent(s.id());
			level.playSound(null, p.getX(), p.getY(), p.getZ(), ev, SoundSource.PLAYERS, s.volume(), s.pitch());
		}
		run.behavior.tick(run, t);
	}

	private static void move(ServerPlayer p, Vec3 v) {
		p.setDeltaMovement(v);
		p.needsSync = true;
		p.connection.send(new ClientboundSetEntityMotionPacket(p));
	}

	private static void hit(Run run, TechDef.Hit h, int t) {
		ServerPlayer p = run.player;
		ServerLevel level = (ServerLevel) p.level();
		Vec3 look = p.getLookAngle();
		if (h.shape() == TechDef.Shape.PATH || h.shape() == TechDef.Shape.LINE) look = run.look;
		if (h.shape() == TechDef.Shape.LINE && h.travel() > 0) {
			run.fronts.add(new Front(h, p.position().add(0, 0.6, 0), new Vec3(look.x, 0, look.z).normalize()));
			return;
		}
		Vec3 dir = new Vec3(look.x, 0, look.z).normalize();
		for (LivingEntity e : TechHits.select(level, p, h, look, run.pathFrom, run.pathTo, run.rangeK)) {
			float amount = run.damage(h.coef()) * run.behavior.multiplier(run, e);
			if (h.delay() > 0) {
				DELAYED.add(new Delayed(run, level.getGameTime() + h.delay(), e, amount, h, dir));
				TechNet.fx(level, "mark", TechHits.center(e), dir, e.getBbHeight(), run.flags);
			} else {
				apply(run, e, amount, h, dir, false);
			}
		}
	}

	private static void apply(Run run, LivingEntity e, float amount, TechDef.Hit h, Vec3 dir, boolean delayed) {
		ServerLevel level = (ServerLevel) e.level();
		TechHits.hurt(level, run.player, e, amount);
		Vec3 center = run.player.position().add(0, 1.0, 0).add(run.look.scale(Math.max(1.0, h.offset())));
		TechHits.effects(e, dir, center, h.knock(), h.up(), h.pull(), h.fire(), h.slow());
		run.registerHit(e);
		TechNet.fx(level, delayed ? "delayed_cut" : "hit", TechHits.center(e), dir, e.getBbHeight(), run.flags);
	}

	// ------------------------------------------------------------------ recharges

	public static long remaining(Player p, String id) {
		Map<String, Long> m = COOLDOWNS.get(p.getUUID());
		Long end = m == null ? null : m.get(id);
		return end == null ? 0 : Math.max(0, end - p.level().getGameTime());
	}

	private static void setCooldown(ServerPlayer p, TechDef t) {
		COOLDOWNS.computeIfAbsent(p.getUUID(), k -> new HashMap<>()).put(t.id(), p.level().getGameTime() + t.cooldown());
		ServerPlayNetworking.send(p, new TechNet.CooldownPayload(t.id(), t.cooldown(), t.cooldown()));
	}

	/** Remet toutes les recharges à zéro (commande, tests). */
	public static void resetCooldowns(ServerPlayer p) {
		Map<String, Long> m = COOLDOWNS.remove(p.getUUID());
		if (m != null) for (String id : m.keySet()) ServerPlayNetworking.send(p, new TechNet.CooldownPayload(id, 0, 1));
	}

	static void sendAllCooldowns(ServerPlayer p) {
		Map<String, Long> m = COOLDOWNS.get(p.getUUID());
		if (m == null) return;
		for (Map.Entry<String, Long> e : m.entrySet()) {
			TechDef t = SwordTechs.get(e.getKey());
			long left = remaining(p, e.getKey());
			if (t != null && left > 0) ServerPlayNetworking.send(p, new TechNet.CooldownPayload(t.id(), (int) left, t.cooldown()));
		}
	}
}
