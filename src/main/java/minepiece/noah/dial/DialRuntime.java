package minepiece.noah.dial;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Moteur des Dials, côté serveur. Un joueur n'a qu'UNE action de Dial à la fois ({@link Active}) :
 *  - appui (clic droit ou touche d'emplacement) : {@link #press} vérifie la recharge, l'énergie, la durabilité, puis
 *    lance l'action du Dial ({@link DialBehaviors}) ;
 *  - actions maintenues (posture d'absorption, jet de flammes) : durent tant que le clic / la touche est tenu, au plus
 *    leur durée maximale ; les autres ont une durée fixe (celle de l'animation) ;
 *  - chaque tick : l'action avance (instants clés : contact, tir...) ; si le Dial a quitté sa place (objet déplacé, mort,
 *    déconnexion), l'action est annulée proprement ;
 *  - l'action est visible de tous (DialGear.ACTION : animation du corps, Dial dans la main, effets).
 * Les données du Dial (énergie, recharge, usure) sont écrites dans l'objet lui-même (DialData).
 */
public final class DialRuntime {
	private DialRuntime() {}

	public enum Result { HOLD, DONE, FAIL }

	/** Ce que lance un appui : animation, durée (maximale si maintenue), maintenue ?, variante, puissance, état visuel. */
	public record Start(DialAnim anim, int duration, boolean hold, int variant, float power, int act) {
		/** Action immédiate, déjà faite (aucune animation longue). */
		public static final Start INSTANT = new Start(DialAnim.ACTIVATE, 0, false, 0, 0.0F, DialData.ACT_NONE);
	}

	/** Une action en cours. */
	public static final class Active {
		public final DialType type;
		public final DialSource source;
		public final Start start;
		public final long begin;
		/** Dernier tick traité (-1 : aucun). */
		int done = -1;
		/** Direction figée au lancement (Jet) ou autre vecteur utile. */
		public Vec3 dir = Vec3.ZERO;
		/** Valeurs de travail des comportements (énergie relâchée, contrecoup dû...). */
		public float a, b;
		/** Le coup est parti : l'action ne peut plus être annulée sans ses conséquences (contrecoup du Reject). */
		public boolean committed;
		/** Dégâts déjà infligés par cible (Flame : maximum cumulé) et dernière touche. */
		public final Map<Integer, float[]> dealt = new HashMap<>();
		/** Données libres (Tone : enregistrement en cours ; Milky : chemin). */
		public Object extra;

		Active(DialType type, DialSource source, Start start, long begin) {
			this.type = type;
			this.source = source;
			this.start = start;
			this.begin = begin;
		}

		public int elapsed(long now) {
			return (int) (now - begin);
		}
	}

	/** Contexte d'un appel : joueur, monde, la pile du Dial (l'objet réel), son type, d'où il vient, temps de jeu. */
	public record Ctx(ServerPlayer p, ServerLevel level, ItemStack stack, DialType type, DialSource src, long now) {
		public DialData data() {
			return Dials.data(stack);
		}

		public void set(DialData d) {
			Dials.set(stack, d);
			Dials.changed(p, src);
		}

		public Vec3 emission() {
			return DialCombat.emission(p, src);
		}

		public void message(String key, Object... args) {
			p.sendSystemMessage(Component.translatable(key, args), true);
		}

		public void sound(net.minecraft.sounds.SoundEvent s, Vec3 at, float volume, float pitch) {
			level.playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, volume, pitch);
		}

		/** Démarre la recharge du Dial (aussi le voile de recharge de Minecraft sur l'icône). */
		public void cooldown(int ticks) {
			if (ticks <= 0) {
				return;
			}
			set(data().withCooldown(now + ticks));
			p.getCooldowns().addCooldown(stack, ticks);
		}

		public void wear(int n) {
			Dials.wear(p, stack, src, n);
		}

		public void fx(int kind, Vec3 at, Vec3 dir, float power) {
			DialNet.fx(level, kind, p, type, at, dir, power);
		}
	}

	private static final Map<UUID, Active> ACTIVE = new HashMap<>();

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(DialRuntime::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> cancel(handler.getPlayer()));
	}

	public static Active active(Player p) {
		return ACTIVE.get(p.getUUID());
	}

	/** Un Tone Dial enregistre quelque part (pour ne rien faire de plus quand personne n'enregistre). */
	public static boolean anyRecording() {
		for (Active a : ACTIVE.values()) {
			if (a.type == DialType.TONE && a.start.variant() == 1) {
				return true;
			}
		}
		return false;
	}

	/** Parcourt les actions en cours (Tone Dial : enregistrements à portée d'un son). */
	public static void forEachActive(java.util.function.BiConsumer<UUID, Active> f) {
		ACTIVE.forEach(f);
	}

	public static boolean busy(Player p) {
		return ACTIVE.containsKey(p.getUUID());
	}

	public static boolean busyWith(Player p, DialSource src) {
		Active a = ACTIVE.get(p.getUUID());
		return a != null && a.source == src;
	}

	// ------------------------------------------------------------------ prédiction côté client

	/** L'appui lance-t-il une action maintenue (le client « utilise » alors l'objet tout de suite) ? */
	public static boolean holdsOnPress(DialType t, boolean shift) {
		if (t == DialType.FLAME) {
			return true;   // posture (boire les flammes) ou jet de flammes : les deux se maintiennent
		}
		return t.absorbs() && !shift;
	}

	/** Mêmes conditions que le serveur pour commencer une action maintenue (recharge, énergie). */
	public static boolean clientMayStart(Player p, ItemStack s, DialType t, boolean shift) {
		long now = p.level().getGameTime();
		if (Dials.cooldownLeft(s, now) > 0) {
			return false;
		}
		return !(t == DialType.FLAME && shift && Dials.energy(s) < 0.5F);
	}

	// ------------------------------------------------------------------ appui / relâche

	public static Result press(ServerPlayer p, DialSource src, boolean shift) {
		ItemStack stack = src.stack(p);
		DialType type = Dials.type(stack);
		if (type == null || p.isSpectator() || !p.isAlive()) {
			return Result.FAIL;
		}
		ServerLevel level = (ServerLevel) p.level();
		long now = level.getGameTime();
		Active cur = ACTIVE.get(p.getUUID());
		if (cur != null) {
			// le Tone Dial s'arrête en appuyant à nouveau (fin d'enregistrement ou de lecture)
			if (cur.source == src && cur.type == DialType.TONE && cur.type == type) {
				finish(p, cur, false);
				return Result.DONE;
			}
			return Result.FAIL;
		}
		Ctx c = new Ctx(p, level, stack, type, src, now);
		long cd = Dials.cooldownLeft(stack, now);
		if (cd > 0 && !(type == DialType.LAMP || type == DialType.VISION && shift)) {
			c.message("message.minepiece.dial.cooldown", String.format(java.util.Locale.ROOT, "%.1f", cd / 20.0F));
			return Result.FAIL;
		}
		Start st = DialBehaviors.of(type).press(c, shift);
		if (st == null) {
			return Result.FAIL;
		}
		if (st == Start.INSTANT || st.duration() <= 0) {
			return Result.DONE;
		}
		Active a = new Active(type, src, st, now);
		a.dir = p.getLookAngle();
		ACTIVE.put(p.getUUID(), a);
		p.setAttached(DialGear.ACTION, new DialGear.Action(type.ordinal(), st.anim().ordinal(), src.ordinal(), now, st.duration(), st.hold(), st.power()));
		if (st.act() != DialData.ACT_NONE) {
			c.set(c.data().withAction(st.act(), now + st.duration()));
		}
		step(c, a, 0);
		return st.hold() ? Result.HOLD : Result.DONE;
	}

	/** Fin d'une action maintenue (clic droit ou touche relâchés). */
	public static void releaseHold(ServerPlayer p, DialSource src) {
		Active a = ACTIVE.get(p.getUUID());
		if (a != null && a.source == src && a.start.hold()) {
			finish(p, a, false);
		}
	}

	/** Annule toute action (mort, déconnexion). */
	public static void cancel(ServerPlayer p) {
		Active a = ACTIVE.get(p.getUUID());
		if (a != null) {
			finish(p, a, true);
		}
	}

	// ------------------------------------------------------------------ tick

	private static void tick(MinecraftServer server) {
		if (ACTIVE.isEmpty()) {
			return;
		}
		Iterator<Map.Entry<UUID, Active>> it = new HashMap<>(ACTIVE).entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, Active> e = it.next();
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			Active a = e.getValue();
			if (p == null) {
				ACTIVE.remove(e.getKey());
				continue;
			}
			if (ACTIVE.get(p.getUUID()) != a) {
				continue;
			}
			ItemStack stack = a.source.stack(p);
			if (!p.isAlive() || Dials.type(stack) != a.type) {
				finish(p, a, true);
				continue;
			}
			// une posture tenue en main s'arrête quand le joueur cesse d'utiliser l'objet (objet changé, clic relâché)
			if (a.start.hold() && !a.source.isSlot() && (!p.isUsingItem() || p.getUseItem() != stack)) {
				finish(p, a, false);
				continue;
			}
			ServerLevel level = (ServerLevel) p.level();
			long now = level.getGameTime();
			Ctx c = new Ctx(p, level, stack, a.type, a.source, now);
			int t = a.elapsed(now);
			int last = Math.min(t, a.start.duration() - 1);
			for (int k = a.done + 1; k <= last; k++) {
				step(c, a, k);
				if (ACTIVE.get(p.getUUID()) != a) {
					break;
				}
			}
			if (ACTIVE.get(p.getUUID()) == a && t >= a.start.duration()) {
				finish(p, a, false);
			}
		}
	}

	private static void step(Ctx c, Active a, int k) {
		a.done = k;
		DialBehaviors.of(a.type).tick(c, a, k);
	}

	/** Met fin à l'action : le comportement conclut (énergie, recharge, contrecoup dû...), l'état visuel s'efface. */
	public static void finish(ServerPlayer p, Active a, boolean cancelled) {
		if (ACTIVE.get(p.getUUID()) != a) {
			return;
		}
		ACTIVE.remove(p.getUUID());
		p.removeAttached(DialGear.ACTION);
		ServerLevel level = (ServerLevel) p.level();
		long now = level.getGameTime();
		ItemStack stack = a.source.stack(p);
		boolean present = Dials.type(stack) == a.type;
		Ctx c = new Ctx(p, level, present ? stack : ItemStack.EMPTY, a.type, a.source, now);
		DialBehaviors.of(a.type).end(c, a, a.elapsed(now), cancelled, present);
		if (present && Dials.data(stack).action() != DialData.ACT_NONE) {
			c.set(Dials.data(stack).withAction(DialData.ACT_NONE, 0L));
		}
		if (!a.source.isSlot() && p.isUsingItem() && p.getUseItem() == stack && a.start.hold()) {
			p.stopUsingItem();
		}
	}
}
