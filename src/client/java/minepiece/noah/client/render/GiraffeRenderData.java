package minepiece.noah.client.render;

import minepiece.noah.client.giraffe.GiraffeVis;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;

/** Donnée du Ushi Ushi no Mi attachée à l'état de rendu d'un joueur (calculée à chaque image par AvatarRendererMixin). */
public final class GiraffeRenderData {
	/**
	 * @param vis           mélange visuel des formes et attaque en cours (voir GiraffeVis)
	 * @param scale         taille actuelle du joueur (attribut SCALE)
	 * @param realInvisible vrai si le joueur est réellement invisible (Suke Suke) : alors on ne dessine rien
	 * @param haki          couverture du Haki de l'Armement (0..1) : museau, cou et sabots noircissent
	 * @param spin          Amane Dachi : rotation du corps ajoutée (degrés)
	 */
	public record View(GiraffeVis vis, float scale, boolean realInvisible, float haki, float spin) {
		public static final View NONE = new View(GiraffeVis.NONE, 1.0F, false, 0.0F, 0.0F);

		public boolean active() {
			return vis.active();
		}

		/** Poids visuel de la forme hybride (tête de girafe à la place de celle du joueur au-delà de 0,4). */
		public float wHybrid() {
			return vis.playerHead() < 0.05F && vis.showPlayer() ? Math.max(0.5F, vis.growH()) : Math.min(0.3F, vis.growH());
		}

		public float wGiraffe() {
			return vis.growG();
		}
	}

	public static final RenderStateDataKey<View> VIEW = RenderStateDataKey.create(() -> "minepiece giraffe");

	private GiraffeRenderData() {}
}
