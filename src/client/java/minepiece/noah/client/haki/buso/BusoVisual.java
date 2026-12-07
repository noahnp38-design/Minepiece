package minepiece.noah.client.haki.buso;

import java.util.HashMap;
import java.util.Map;

import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.BusoTimeline;
import minepiece.noah.haki.HakiPose;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.level.Level;

/**
 * État visuel du Haki de l'Armement de chaque joueur, côté client, à partir des données synchronisées par le serveur
 * (drapeau actif + temps de jeu de la dernière bascule) : les autres joueurs voient donc exactement la même chose.
 *
 * La couverture c (0..FULL) avance de 1 par tick quand le Haki est actif et recule de FULL / RETREAT par tick quand il
 * est coupé ; elle repart toujours de sa valeur courante (activation interrompue, désactivation pendant la propagation :
 * aucun saut). Un joueur qui entre dans le champ de vision est initialisé depuis le temps de la bascule.
 * Sans temps de bascule (mort, coupure nette), le skin redevient normal immédiatement.
 */
public final class BusoVisual {
	private static final Map<Integer, State> STATES = new HashMap<>();
	private static Level lastLevel;

	private static final class State {
		float c;
		float last;
	}

	private BusoVisual() {}

	/** Couverture du Haki (0 = skin normal, FULL = poings et avant-bras durcis). */
	public static float coverage(Entity e, float partial) {
		Integer f = e.getAttached(ModAttachments.HAKI_FLAGS);
		boolean on = f != null && (f & 1) != 0;
		Long t0 = e.getAttached(ModAttachments.HAKI_ARM_TIME);
		Level level = e.level();
		if (level != lastLevel) {
			STATES.clear();
			lastLevel = level;
		}
		if (!on && t0 == null) {
			STATES.remove(e.getId());
			return 0.0F;
		}
		float now = level.getGameTime() + partial;
		State s = STATES.get(e.getId());
		if (s == null || now - s.last > 40.0F || now < s.last - 2.0F) {
			float age = t0 == null ? 1.0E6F : now - t0;
			float c = on ? Math.min(BusoTimeline.FULL, Math.max(0.0F, age))
					: Math.max(0.0F, BusoTimeline.FULL - Math.max(0.0F, age) * BusoTimeline.FULL / BusoTimeline.RETREAT);
			if (c <= 0.0F) {
				STATES.remove(e.getId());
				return 0.0F;
			}
			s = new State();
			s.c = c;
			s.last = now;
			STATES.put(e.getId(), s);
			return c;
		}
		float dt = Math.max(0.0F, now - s.last);
		s.c = on ? Math.min(BusoTimeline.FULL, s.c + dt) : Math.max(0.0F, s.c - dt * BusoTimeline.FULL / BusoTimeline.RETREAT);
		s.last = now;
		if (s.c <= 0.0F) {
			STATES.remove(e.getId());
			return 0.0F;
		}
		return s.c;
	}

	/** Skin durci à dessiner pour ce joueur (null = skin normal). */
	public static Identifier texture(LivingEntity e, PlayerSkin skin, float partial) {
		if (skin == null) {
			return null;
		}
		float c = coverage(e, partial);
		if (c <= 0.0F) {
			return null;
		}
		Identifier id = BusoSkin.texture(skin.body().texturePath(), skin.model() == PlayerModelType.SLIM, e.getMainArm() == HumanoidArm.LEFT, c,
				onLegs(e));
		return id == skin.body().texturePath() ? null : id;
	}

	/** Style Jambe Noire affiché (page du style, donnée envoyée à tous) : le Haki recouvre les jambes au lieu des poings. */
	public static boolean onLegs(Entity e) {
		return Boolean.TRUE.equals(e.getAttached(minepiece.noah.ability.blackleg.BlackLegStyle.GUARD));
	}

	/** Vue à la 1re personne : remplace le skin des bras du joueur local par sa version durcie. */
	public static Identifier firstPersonSkin(Identifier skin) {
		Minecraft mc = Minecraft.getInstance();
		AbstractClientPlayer p = mc.player;
		if (p == null || skin == null) {
			return skin;
		}
		PlayerSkin ps = p.getSkin();
		if (!skin.equals(ps.body().texturePath())) {
			return skin;
		}
		Identifier id = texture(p, ps, mc.getDeltaTracker().getGameTimeDeltaPartialTick(false));
		return id == null ? skin : id;
	}

	/** Temps écoulé dans la pose d'activation (ticks), -1 si elle n'est pas en cours ou si le Haki a été coupé. */
	public static float activationTime(Entity e, float partial) {
		Integer f = e.getAttached(ModAttachments.HAKI_FLAGS);
		Long pose = e.getAttached(ModAttachments.HAKI_POSE);
		if (f == null || (f & 1) == 0 || pose == null || (pose & 15L) != HakiPose.ARM_FOCUS) {
			return -1.0F;
		}
		float t = e.level().getGameTime() - (pose >> 5) + partial;
		return t >= 0.0F && t < BusoTimeline.POSE ? t : -1.0F;
	}

	/** Ménage (toutes les 10 s) : états des entités disparues, textures inutilisées. */
	static void cleanup(Level level) {
		if (level == null) {
			STATES.clear();
			BusoSkin.cleanup(true);
			return;
		}
		float now = level.getGameTime();
		STATES.values().removeIf(s -> now - s.last > 200.0F);
		BusoSkin.cleanup(false);
	}
}
