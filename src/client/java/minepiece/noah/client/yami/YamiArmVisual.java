package minepiece.noah.client.yami;

import minepiece.noah.ability.yami.YamiPose;
import minepiece.noah.data.ModAttachments;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

/**
 * Quand le bras droit est en ténèbres (Kurouzu) et à quel point, d'après la pose synchronisée (YamiPose) :
 *  - KUROUZU_HOLD : les ténèbres montent du poing à l'épaule en YamiPose.DARK_GROW ticks ;
 *  - KUROUZU_PUNCH : bras entier en ténèbres, le grain scintille.
 * Fournit le skin modifié (YamiArmSkin) au rendu du joueur (3e personne) et des bras (1re personne).
 */
public final class YamiArmVisual {
	private YamiArmVisual() {}

	/** Recouvrement du bras droit (0..1) pour cette entité. */
	public static float cover(Entity e, float partial) {
		Long v = e.getAttached(ModAttachments.YAMI_POSE);
		if (v == null) {
			return 0.0F;
		}
		int pose = (int) (v & 7L);
		float t = (float) (e.level().getGameTime() - (v >> 3)) + partial;
		if (t < 0.0F) {
			return 0.0F;
		}
		return switch (pose) {
			case YamiPose.KUROUZU_HOLD -> Math.min(1.0F, t / YamiPose.DARK_GROW);
			case YamiPose.KUROUZU_PUNCH -> 1.0F;
			default -> 0.0F;
		};
	}

	/** Skin à utiliser pour cette entité (null : pas de ténèbres, skin normal). */
	public static Identifier texture(Entity e, PlayerSkin skin, float partial) {
		if (skin == null) {
			return null;
		}
		float c = cover(e, partial);
		if (c <= 0.0F) {
			return null;
		}
		int flick = (int) ((e.level().getGameTime() + partial) / 2.0F);
		Identifier id = YamiArmSkin.texture(skin.body().texturePath(), skin.model() == PlayerModelType.SLIM, c, flick);
		return id == skin.body().texturePath() ? null : id;
	}

	/** Vue à la 1re personne : le bras du joueur local est dessiné en ténèbres. */
	public static Identifier firstPersonSkin(Identifier skin) {
		Minecraft mc = Minecraft.getInstance();
		AbstractClientPlayer p = mc.player;
		if (p == null || skin == null) {
			return skin;
		}
		Identifier id = texture(p, p.getSkin(), mc.getDeltaTracker().getGameTimeDeltaPartialTick(false));
		return id == null ? skin : id;
	}
}
