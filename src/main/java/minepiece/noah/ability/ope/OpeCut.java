package minepiece.noah.ability.ope;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import com.mojang.serialization.Codec;
import minepiece.noah.MinePiece;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

/**
 * Amputate (Ope Ope no Mi) : une créature coupée par Law flotte en morceaux, sans pouvoir bouger (3 s pour un monstre,
 * 2 s pour un joueur), puis les morceaux se recollent et elle prend de petits dégâts (plus si elle a été coupée plusieurs
 * fois). L'état est synchronisé pour tous (TYPE) : le client dessine les morceaux (client/ope/OpeCutPose).
 */
public final class OpeCut {
	/** Entité découpée : début * 1024 + durée (ticks). Visible par tous. */
	public static final AttachmentType<Long> TYPE = AttachmentRegistry.<Long>create(
			MinePiece.id("ope_cut"), builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	/** Repère sauvegardé : l'IA de ce monstre a été coupée par la découpe (rétablie au chargement si le serveur s'est arrêté). */
	public static final AttachmentType<Boolean> NOAI = AttachmentRegistry.<Boolean>create(
			MinePiece.id("ope_cut_noai"), builder -> builder.persistent(Codec.BOOL));

	public static final int MOB_TICKS = 60;
	public static final int PLAYER_TICKS = 40;
	/** Les morceaux s'écartent en SPLIT ticks et se recollent pendant les REJOIN derniers ticks. */
	public static final int SPLIT = 3;
	public static final int REJOIN = 8;
	private static final float DAMAGE = 3.0F;
	private static final float EXTRA_DAMAGE = 1.5F;
	private static final float MAX_DAMAGE = 7.5F;
	private static final Identifier FREEZE = MinePiece.id("ope_cut");

	private static final class Entry {
		final LivingEntity e;
		final long start;
		final boolean frozeAi;
		ServerPlayer owner;
		long end;
		int cuts = 1;

		Entry(LivingEntity e, ServerPlayer owner, long start, long end, boolean frozeAi) {
			this.e = e;
			this.owner = owner;
			this.start = start;
			this.end = end;
			this.frozeAi = frozeAi;
		}
	}

	private static final Map<UUID, Entry> ACTIVE = new HashMap<>();

	private OpeCut() {}

	public static long encode(long start, long end) {
		return start * 1024L + Math.max(0L, Math.min(1023L, end - start));
	}

	public static long start(long v) {
		return Math.floorDiv(v, 1024L);
	}

	public static long end(long v) {
		return start(v) + Math.floorMod(v, 1024L);
	}

	static void init() {
		TYPE.identifier();
		NOAI.identifier();
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> onLoad(entity));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> releaseAll());
	}

	public static boolean isCut(Entity e) {
		return ACTIVE.containsKey(e.getUUID());
	}

	/** Coupe e : morceaux qui flottent, immobile ; déjà coupée, la découpe dure plus longtemps et fera plus mal. */
	static void cut(ServerPlayer owner, LivingEntity e, long now) {
		int ticks = e instanceof Player ? PLAYER_TICKS : MOB_TICKS;
		Entry en = ACTIVE.get(e.getUUID());
		if (en != null) {
			en.end = Math.max(en.end, now + ticks);
			en.cuts++;
			en.owner = owner;
			e.setAttached(TYPE, encode(en.start, en.end));
			return;
		}
		boolean frozeAi = false;
		if (e instanceof Mob mob) {
			mob.setTarget(null);
			mob.getNavigation().stop();
			if (!mob.isNoAi()) {
				// sans IA : il ne marche plus, n'attaque plus et reste en l'air s'il y était (ses morceaux flottent)
				mob.setNoAi(true);
				mob.setAttached(NOAI, Boolean.TRUE);
				frozeAi = true;
			}
		}
		if (e instanceof ServerPlayer p) {
			freeze(p, true);
		}
		e.setAttached(TYPE, encode(now, now + ticks));
		ACTIVE.put(e.getUUID(), new Entry(e, owner, now, now + ticks, frozeAi));
	}

	static void tick(MinecraftServer server) {
		for (Iterator<Entry> it = ACTIVE.values().iterator(); it.hasNext();) {
			Entry en = it.next();
			LivingEntity e = en.e;
			if (e.isRemoved() || !e.isAlive()) {
				restore(en);
				e.removeAttached(TYPE);
				it.remove();
				continue;
			}
			long now = e.level().getGameTime();
			if (now < en.end) {
				if (e instanceof ServerPlayer p) {
					p.setDeltaMovement(0, Math.min(0, p.getDeltaMovement().y), 0);
				}
				continue;
			}
			// les morceaux se sont recollés
			restore(en);
			e.removeAttached(TYPE);
			it.remove();
			if (e.level() instanceof ServerLevel level) {
				float damage = Math.min(MAX_DAMAGE, DAMAGE + EXTRA_DAMAGE * (en.cuts - 1));
				ServerPlayer owner = en.owner;
				DamageSource src = owner != null && owner.isAlive() && owner.level() == level
						? level.damageSources().playerAttack(owner) : level.damageSources().magic();
				e.setInvulnerableTime(0);
				e.damageCooldownTime = 0;
				e.hurtServer(level, src, damage);
			}
		}
	}

	private static void freeze(ServerPlayer p, boolean on) {
		for (AttributeInstance inst : new AttributeInstance[] {p.getAttribute(Attributes.MOVEMENT_SPEED), p.getAttribute(Attributes.JUMP_STRENGTH)}) {
			if (inst == null) {
				continue;
			}
			if (on) {
				inst.addOrUpdateTransientModifier(new AttributeModifier(FREEZE, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			} else {
				inst.removeModifier(FREEZE);
			}
		}
	}

	private static void restore(Entry en) {
		LivingEntity e = en.e;
		if (e instanceof Mob mob && en.frozeAi && mob.hasAttached(NOAI)) {
			mob.setNoAi(false);
			mob.removeAttached(NOAI);
		}
		if (e instanceof ServerPlayer p) {
			freeze(p, false);
		}
	}

	/** Chargement d'une entité : un monstre resté « sans IA » après un arrêt du serveur pendant sa découpe la retrouve. */
	private static void onLoad(Entity e) {
		if (e instanceof Mob mob && mob.hasAttached(NOAI) && !ACTIVE.containsKey(mob.getUUID())) {
			mob.setNoAi(false);
			mob.removeAttached(NOAI);
		}
		if (e.hasAttached(TYPE) && !ACTIVE.containsKey(e.getUUID())) {
			e.removeAttached(TYPE);
		}
	}

	/** Déconnexion d'un joueur coupé : il repart entier, sans gel. */
	static void forget(ServerPlayer p) {
		Entry en = ACTIVE.remove(p.getUUID());
		if (en != null) {
			restore(en);
			p.removeAttached(TYPE);
		}
	}

	private static void releaseAll() {
		for (Entry en : ACTIVE.values()) {
			restore(en);
			en.e.removeAttached(TYPE);
		}
		ACTIVE.clear();
	}
}
