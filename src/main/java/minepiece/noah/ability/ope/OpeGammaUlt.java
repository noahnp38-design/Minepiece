package minepiece.noah.ability.ope;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import minepiece.noah.MinePiece;
import minepiece.noah.network.OpeFxPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.phys.Vec3;

/**
 * Gamma Knife (V), coup ultime de l'Ope Ope no Mi, côté serveur. La cinématique (caméra, poses, lame, éclairs, veines) a
 * été construite et animée dans Blender (tools/blender/ope/make_gamma_ult.py) ; le client la joue (client/ope/OpeGamma).
 * Ici, la même chronologie (data/minepiece/ope/gamma_ult.json, tirée de la même animation) : la cible est figée face à
 * Law, la lame entre au tick « stab » (gros dégâts magiques : ils ignorent l'armure), puis les décharges internes
 * (« internal ») la frappent de l'intérieur ; au tick « pull », Law LÂCHE la lance-éclair : elle reste plantée dans la
 * cible après la cinématique et la frappe encore 3 fois (« plant », une décharge par seconde), puis se dissout (« vanish »).
 * <p>
 * La cible ne meurt pas avant que Law lâche la lance : un coup qui la tuerait la laisse à 1 PV et le reste tombe à ce
 * moment-là (sinon le corps disparaîtrait au milieu de la cinématique).
 */
final class OpeGammaUlt {
	static final float STAB_DAMAGE = 14.0F;
	static final float INTERNAL_DAMAGE = 3.0F;
	/** Chaque décharge de la lance restée plantée. */
	static final float PLANT_DAMAGE = 3.0F;

	/** Chronologie (ticks depuis le début), lue une fois. */
	private record Timeline(int ticks, int stab, int bolts, int[] internal, int pull, int[] plant, int vanish) {}

	/** Lance restée plantée dans la cible après le coup : décharges aux ticks « plant » (comptés depuis le début du coup). */
	private static final class Plant {
		final ServerPlayer owner;
		final LivingEntity target;
		final long t0;
		int next;

		Plant(ServerPlayer owner, LivingEntity target, long t0) {
			this.owner = owner;
			this.target = target;
			this.t0 = t0;
		}
	}

	private static final class Ult {
		final ServerPlayer owner;
		final LivingEntity target;
		final Vec3 start, held;
		final float yaw;
		final long t0;
		final boolean wasNoAi;
		float deferred;

		Ult(ServerPlayer owner, LivingEntity target, Vec3 start, Vec3 held, float yaw, long t0) {
			this.owner = owner;
			this.target = target;
			this.start = start;
			this.held = held;
			this.yaw = yaw;
			this.t0 = t0;
			this.wasNoAi = target instanceof Mob m && m.isNoAi();
		}
	}

	private static final List<Ult> ULTS = new ArrayList<>();
	private static final List<Plant> PLANTS = new ArrayList<>();
	private static Timeline timeline;

	private OpeGammaUlt() {}

	private static Timeline timeline() {
		if (timeline != null) {
			return timeline;
		}
		String path = "/data/" + MinePiece.MOD_ID + "/ope/gamma_ult.json";
		try (InputStream in = OpeGammaUlt.class.getResourceAsStream(path)) {
			JsonObject ev = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("events");
			timeline = new Timeline(ev.get("end").getAsInt(), ev.get("stab").getAsInt(), ev.get("bolts").getAsInt(), ints(ev.getAsJsonArray("internal")),
					ev.get("pull").getAsInt(), ints(ev.getAsJsonArray("plant")), ev.get("vanish").getAsInt());
		} catch (Exception e) {
			MinePiece.LOGGER.error("Chronologie du Gamma Knife illisible : {}", path, e);
			timeline = new Timeline(72, 24, 25, new int[] {30, 38, 46, 54}, 59, new int[] {92, 112, 132}, 136);
		}
		return timeline;
	}

	private static int[] ints(JsonArray a) {
		int[] r = new int[a.size()];
		for (int i = 0; i < r.length; i++) {
			r[i] = a.get(i).getAsInt();
		}
		return r;
	}

	/** Durée du coup (ticks). */
	static int ticks() {
		return timeline().ticks;
	}

	/** Lance le coup sur la cible (déjà vérifiée : vivante, dans la ROOM, à portée). */
	static void start(ServerPlayer p, LivingEntity t, ServerLevel level) {
		forget(p);
		ULTS.removeIf(u -> u.target == t);
		PLANTS.removeIf(pl -> pl.target == t);
		Vec3 from = p.position();
		Vec3 d = t.position().subtract(from);
		float yaw = (float) (Mth.atan2(-d.x, d.z) * Mth.RAD_TO_DEG);
		Ult u = new Ult(p, t, from, t.position(), yaw, level.getGameTime());
		ULTS.add(u);
		if (t instanceof Mob m) {
			m.setNoAi(true);   // figée : ni marche, ni attaque, ni recul (aiStep n'applique plus sa vitesse)
			m.getNavigation().stop();
		}
		face(p, yaw);
		hold(u);
		OpeAbilities.fx(level, OpeFxPayload.GAMMA_ULT, from, t.position(), yaw, 0, p.getId(), t.getId());
		OpeAbilities.sound(level, from, OpeSounds.GAMMA_CHARGE, 1.0F, 0.8F);
	}

	/** Le joueur est en plein Gamma Knife. */
	static boolean busy(ServerPlayer p) {
		for (Ult u : ULTS) {
			if (u.owner == p) {
				return true;
			}
		}
		return false;
	}

	static void tick(long now) {
		Timeline tl = timeline();
		for (Iterator<Ult> it = ULTS.iterator(); it.hasNext();) {
			Ult u = it.next();
			long k = now - u.t0;
			ServerPlayer p = u.owner;
			if (!p.isAlive() || p.isRemoved() || p.level() != u.target.level() || !(p.level() instanceof ServerLevel level)) {
				it.remove();
				release(u, true);
				continue;
			}
			p.resetFallDistance();
			LivingEntity t = u.target;
			boolean alive = t.isAlive() && !t.isRemoved();
			if (alive) {
				hold(u);
			}
			Vec3 chest = t.position().add(0, t.getBbHeight() * 0.62, 0);
			if (k == 4) {
				OpeAbilities.sound(level, p.position(), OpeSounds.GAMMA_CHARGE, 1.0F, 1.0F);
			} else if (k == 8 || k == 11) {
				OpeAbilities.sound(level, p.position(), OpeSounds.COUNTER_SHOCK, 0.5F, 1.8F);   // la lame-éclair grésille
			} else if (k == 15) {
				OpeAbilities.sound(level, p.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 0.9F, 0.7F);
			}
			if (k > tl.bolts && k < tl.pull && (k - tl.bolts) % 4 == 2) {
				OpeAbilities.sound(level, chest, OpeSounds.COUNTER_SHOCK, 0.4F, 1.7F + 0.1F * (k % 3));   // le courant crépite dans le corps
			}
			if (k == tl.stab) {
				OpeAbilities.sound(level, chest, OpeSounds.GAMMA_PIERCE, 1.5F, 0.9F);
				if (alive) {
					hit(u, level, STAB_DAMAGE, true);
				}
			}
			if (k == tl.bolts) {
				OpeAbilities.sound(level, chest, SoundEvents.LIGHTNING_BOLT_IMPACT, 1.0F, 1.4F);
				OpeAbilities.sound(level, chest, OpeSounds.COUNTER_SHOCK, 1.2F, 0.8F);
			}
			for (int i : tl.internal) {
				if (k == i) {
					OpeAbilities.sound(level, chest, OpeSounds.COUNTER_SHOCK, 1.0F, 1.1F + 0.1F * (i % 3));
					if (alive) {
						hit(u, level, INTERNAL_DAMAGE, true);
					}
				}
			}
			if (k == tl.pull) {
				OpeAbilities.sound(level, chest, OpeSounds.COUNTER_SHOCK, 0.9F, 1.3F);   // Law lâche la lance : elle reste plantée
				if (alive && u.deferred > 0.0F) {
					hit(u, level, u.deferred, false);   // ce qui l'aurait tuée plus tôt tombe quand Law la lâche
					u.deferred = 0.0F;
				}
			}
			if (k >= tl.ticks) {
				it.remove();
				release(u, false);
				if (t.isAlive() && !t.isRemoved()) {
					PLANTS.add(new Plant(p, t, u.t0));
				}
			}
		}
		tickPlants(now, tl);
	}

	/** La lance plantée : une décharge à chaque tick « plant », puis elle se dissout ; finie si la cible meurt ou s'en va. */
	private static void tickPlants(long now, Timeline tl) {
		for (Iterator<Plant> it = PLANTS.iterator(); it.hasNext();) {
			Plant pl = it.next();
			LivingEntity t = pl.target;
			long k = now - pl.t0;
			if (!t.isAlive() || t.isRemoved() || !(t.level() instanceof ServerLevel level) || k >= tl.vanish) {
				it.remove();
				continue;
			}
			while (pl.next < tl.plant.length && k >= tl.plant[pl.next]) {
				pl.next++;
				Vec3 chest = t.position().add(0, t.getBbHeight() * 0.62, 0);
				OpeAbilities.sound(level, chest, OpeSounds.COUNTER_SHOCK, 1.0F, 1.0F + 0.1F * pl.next);
				OpeAbilities.sound(level, chest, SoundEvents.LIGHTNING_BOLT_IMPACT, 0.5F, 1.8F);
				boolean owned = pl.owner.isAlive() && !pl.owner.isRemoved() && pl.owner.level() == level;
				t.setInvulnerableTime(0);
				t.damageCooldownTime = 0;
				t.hurtServer(level, owned ? level.damageSources().indirectMagic(pl.owner, pl.owner) : level.damageSources().magic(), PLANT_DAMAGE);
			}
		}
	}

	/** Dégâts magiques (ignorent l'armure). Avant le retrait de la lame, la cible garde au moins 1 PV. */
	private static void hit(Ult u, ServerLevel level, float amount, boolean spare) {
		LivingEntity t = u.target;
		float dmg = amount;
		if (spare) {
			dmg = Math.min(amount, Math.max(0.0F, t.getHealth() - 1.0F));
			u.deferred += amount - dmg;
		}
		if (dmg <= 0.0F) {
			return;
		}
		t.setInvulnerableTime(0);
		t.damageCooldownTime = 0;
		t.hurtServer(level, level.damageSources().indirectMagic(u.owner, u.owner), dmg);
		hold(u);   // pas de recul : elle reste empalée
	}

	/** Cible figée à sa place, tournée vers Law. */
	private static void hold(Ult u) {
		LivingEntity t = u.target;
		float yaw = u.yaw + 180.0F;
		if (t instanceof ServerPlayer sp) {
			if (sp.position().distanceToSqr(u.held) > 0.09) {
				sp.teleportTo((ServerLevel) sp.level(), u.held.x, u.held.y, u.held.z, Relative.ROTATION, 0.0F, 0.0F, false);
			}
		} else {
			if (t.position().distanceToSqr(u.held) > 1.0E-4) {
				t.teleportTo(u.held.x, u.held.y, u.held.z);
			}
			t.setYRot(yaw);
			t.setYHeadRot(yaw);
			t.setYBodyRot(yaw);
		}
		t.setDeltaMovement(Vec3.ZERO);
		t.resetFallDistance();
		t.needsSync = true;
	}

	private static void face(ServerPlayer p, float yaw) {
		p.setYRot(yaw);
		p.setYHeadRot(yaw);
		p.setYBodyRot(yaw);
	}

	/** Fin du coup : la cible retrouve son IA, sonnée ; si le coup a été interrompu, les clients arrêtent la cinématique. */
	private static void release(Ult u, boolean interrupted) {
		LivingEntity t = u.target;
		if (t instanceof Mob m && !u.wasNoAi) {
			m.setNoAi(false);
		}
		if (t.isAlive()) {
			t.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 3, false, true, true));
			t.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60, 1, false, true, true));
		}
		if (interrupted && u.owner.level() instanceof ServerLevel level) {
			OpeAbilities.fx(level, OpeFxPayload.GAMMA_ULT_END, u.start, Vec3.ZERO, 0, 0, u.owner.getId(), t.getId());
		}
	}

	/** Coupe le coup du joueur (mort, déconnexion, changement de dimension, fruit retiré). */
	static void forget(ServerPlayer p) {
		for (Iterator<Ult> it = ULTS.iterator(); it.hasNext();) {
			Ult u = it.next();
			if (u.owner == p) {
				it.remove();
				release(u, true);
			}
		}
	}

	static void clear() {
		for (Ult u : ULTS) {
			if (u.target instanceof Mob m && !u.wasNoAi) {
				m.setNoAi(false);
			}
		}
		ULTS.clear();
		PLANTS.clear();
	}
}
