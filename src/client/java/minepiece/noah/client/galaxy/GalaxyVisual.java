package minepiece.noah.client.galaxy;

import minepiece.noah.client.haki.buso.BusoSkin;
import minepiece.noah.client.haki.buso.BusoVisual;
import minepiece.noah.ability.galaxy.GalaxyTimeline;
import minepiece.noah.haki.BusoTimeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

/**
 * Galaxy Impact : le poing se couvre de Haki de l'Armement pendant la charge (le noir gagne le poing puis l'avant-bras,
 * même skin durci que le Haki du joueur, BusoSkin) et les arcs noirs et rouges du Haki des Rois l'entourent jusqu'après
 * l'impact ; tout se retire pendant que le joueur se relève.
 */
public final class GalaxyVisual {
	private GalaxyVisual() {}

	/**
	 * Couverture du Haki (0..BusoTimeline.FULL) au temps t : le noir gagne le poing puis l'avant-bras pendant la
	 * concentration (CONCENTRATE -> PEAK), tient jusqu'à la descente, puis se retire pendant qu'il redescend.
	 */
	static float coverage(float t) {
		float up = GalaxyTimeline.progress(t, GalaxyTimeline.CONCENTRATE, GalaxyTimeline.PEAK);
		float out = 1.0F - GalaxyTimeline.progress(t, GalaxyTimeline.DESCENT, GalaxyTimeline.LAND);
		return BusoTimeline.FULL * Math.min(up, out);
	}

	/** Skin durci à dessiner (null = rien à changer). Le Haki du joueur, s'il est déjà plus avancé, est gardé. */
	public static Identifier skin(Entity e, PlayerSkin skin, float t) {
		if (skin == null) {
			return null;
		}
		float c = Math.max(coverage(t), BusoVisual.coverage(e, 1.0F));
		if (c <= 0.0F) {
			return null;
		}
		boolean leftFirst = e instanceof LivingEntity le && le.getMainArm() == HumanoidArm.LEFT;
		Identifier id = BusoSkin.texture(skin.body().texturePath(), skin.model() == PlayerModelType.SLIM, leftFirst, c);
		return id == skin.body().texturePath() ? null : id;
	}

	/** Image des arcs du Haki des Rois sur le corps (-1 = aucun) : de la suspension jusqu'au début de la descente. */
	public static int kingFrame(Entity e, float t) {
		if (t < GalaxyTimeline.APEX || t > GalaxyTimeline.DESCENT + 4) {
			return -1;
		}
		return (int) ((e.level().getGameTime() / 2 + e.getId()) % 6);
	}

	/** 1re personne : le skin du bras du joueur local, durci pendant son Galaxy Impact. */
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
		float t = GalaxyClient.animTime(p, mc.getDeltaTracker().getGameTimeDeltaPartialTick(false));
		if (t < 0.0F) {
			return skin;
		}
		Identifier id = skin(p, ps, t);
		return id == null ? skin : id;
	}
}
