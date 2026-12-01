package minepiece.noah.client.suke;

import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/**
 * Suke Suke no Mi, côté rendu :
 *  - les AUTRES joueurs ne voient rien du tout (corps, armure, objets, cape, flèches plantées, perroquet, ombre, nom :
 *    voir les mixins Hide*) et aucune particule (pas même celles de la course) ;
 *  - le joueur lui-même se voit un peu transparent (3e personne : corps fantôme ; 1re personne : bras transparent) ;
 *  - le Haki de l'Observation (contour des présences, MinecraftGlowMixin) ne montre de lui qu'une silhouette : un joueur
 *    invisible en surbrillance est dessiné par le jeu en contour seul.
 */
public final class SukeClient {
	/** Opacité du corps du joueur pour lui-même (0x73 = 45 % ; l'invisibilité vanilla est à 15 %). */
	public static final int SELF_GHOST_COLOR = 0x73FFFFFF;
	/** Etat de rendu : corps fantôme de l'utilisateur, vu par lui-même. */
	public static final RenderStateDataKey<Boolean> SELF_GHOST = RenderStateDataKey.create(() -> "minepiece suke self ghost");

	/** Vrai pendant le dessin du bras transparent à la 1re personne (lu par SukeHandMixin). */
	public static boolean ghostHand;
	/** Vrai pendant le dessin du corps fantôme (lu par SukeGhostMixin). */
	public static boolean ghostBody;

	private SukeClient() {}

	/** Vrai si cette entité est le joueur local, invisible grâce au Suke Suke no Mi. */
	public static boolean isSelfGhost(Entity entity) {
		Minecraft mc = Minecraft.getInstance();
		return mc.player != null && entity == mc.player && mc.player.isInvisible()
				&& mc.player.getAttached(ModAttachments.FRUIT) == DevilFruit.SUKE_SUKE_NO_MI;
	}
}
