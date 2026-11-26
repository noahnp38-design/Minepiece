package minepiece.noah.client.fishman;

import minepiece.noah.MinePiece;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;

/**
 * Espèces d'Hommes-Poissons (apparence uniquement). Chaque espèce a SA géométrie (couches de modèle, bras larges / fins) et
 * SA texture : ce ne sont pas des recolorations. Le rendu (FishmanRenderer) et l'intégration au joueur (tête cachée,
 * 1re personne, Haki, Phénix...) sont communs à toutes les espèces.
 *
 * Ajouter une espèce : une entrée ici + sa géométrie dans un XxxModels (mêmes noms de parties racines : head, body,
 * right_arm, left_arm, right_leg, left_leg ; mêmes parties attendues par FishmanModel, ou un FishmanModel dédié) + sa
 * texture (générateur dans tools/). Pistes déjà prévues :
 * - SAW_SHARK (requin-scie, type Arlong) : long rostre en dents de scie attaché à la tête ; il dépasse vers l'avant mais
 *   la tête n'est jamais dessinée à la 1re personne, donc il ne gêne pas la caméra (ne rien attacher aux bras qui
 *   passerait devant l'écran) ;
 * - WHALE_SHARK (requin-baleine, type Jinbe) : visage plus large (museau large et plat, bouche très large), taches
 *   claires sur le dos et la tête, peau bleu sombre ;
 * - OCTOPUS (pieuvre, type Hatchan) : squelette humanoïde conservé (aucun bras rigide en plus) ; tête bulbeuse, ventouses
 *   peintes sur l'intérieur des avant-bras, « bras » supplémentaires seulement sous forme de petits tentacules souples
 *   animés sur le torse si besoin.
 *
 * Aujourd'hui l'espèce n'est pas stockée côté serveur : tous les Hommes-Poissons sont des requins. Le jour où un choix
 * d'espèce existe (donnée synchronisée), seul {@link #of(Entity)} change.
 */
public enum FishmanSpecies {
	SHARK("shark", FishmanModels.SHARK_WIDE, FishmanModels.SHARK_SLIM);

	private final Identifier texture;
	private final ModelLayerLocation wide;
	private final ModelLayerLocation slim;

	FishmanSpecies(String name, ModelLayerLocation wide, ModelLayerLocation slim) {
		this.texture = MinePiece.id("textures/entity/fishman/" + name + ".png");
		this.wide = wide;
		this.slim = slim;
	}

	public Identifier texture() {
		return texture;
	}

	public ModelLayerLocation layer(boolean slimArms) {
		return slimArms ? slim : wide;
	}

	/** Espèce d'un Homme-Poisson (entité dont la race est FISHMAN). */
	public static FishmanSpecies of(Entity entity) {
		return SHARK;
	}
}
