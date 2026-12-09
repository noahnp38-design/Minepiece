package minepiece.noah.client.quest;

import minepiece.noah.client.render.NpcModels;
import minepiece.noah.client.render.NpcRenderer;
import minepiece.noah.client.render.SkinMesh;
import minepiece.noah.quest.StoryNpcs;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.EntityRenderers;

/**
 * Kenji, le maître d'armes du dojo du village de départ (personnage original du mod) : skin à bras larges
 * (textures/entity/maitre_armes.png : la soixantaine, cheveux gris tirés en arrière, barbe courte grise, cicatrice à
 * l'œil gauche ; kimono d'entraînement indigo à col blanc croisé, ceinture noire, hakama gris anthracite, chaussettes
 * blanches et sandales de paille) et ses accessoires (maitre_armes_extras.png) : chignon noué de blanc, larges manches du
 * kimono, jambes plissées du hakama, sabre au fourreau laqué noir tenu de la main gauche (poignée tressée, garde de fer).
 * Textures : tools/MakeMaitreArmes.java.
 */
final class MaitreArmesModel {
	static final NpcModels.Look LOOK = new NpcModels.Look("maitre_armes", 1.0F, 0.5F, NpcModels.Style.NONE, 0.3F, 0.0F, false,
			MaitreArmesModel::extras, false, 0.15F);

	private MaitreArmesModel() {}

	static void register() {
		ModelLayerRegistry.registerModelLayer(LOOK.main(), () -> LayerDefinition.create(SkinMesh.create(), 64, 64));
		ModelLayerRegistry.registerModelLayer(LOOK.extrasLayer(), MaitreArmesModel::extras);
		EntityRenderers.register(StoryNpcs.MAITRE_ARMES_TYPE, context -> new NpcRenderer(context, LOOK));
	}

	static LayerDefinition extras() {
		MeshDefinition mesh = SkinMesh.skeleton();
		PartDefinition root = mesh.getRoot();
		PartDefinition head = root.getChild("head");
		// chignon sur le haut de l'arrière du crâne, et son lien blanc
		head.addOrReplaceChild("topknot", CubeListBuilder.create()
				.texOffs(48, 60).addBox(-1.5F, -10.0F, 0.5F, 3.0F, 2.0F, 3.0F)
				.texOffs(64, 60).addBox(-1.5F, -8.6F, 0.5F, 3.0F, 1.0F, 3.0F, new CubeDeformation(0.15F)), PartPose.ZERO);

		// manches du kimono : de l'épaule au milieu de l'avant-bras, un peu plus larges que le bras
		root.getChild("right_arm").addOrReplaceChild("sleeve", CubeListBuilder.create()
				.texOffs(24, 60).addBox(-3.5F, -2.5F, -2.5F, 5.0F, 8.0F, 5.0F), PartPose.ZERO);
		root.getChild("left_arm").addOrReplaceChild("sleeve", CubeListBuilder.create().mirror()
				.texOffs(24, 60).addBox(-1.5F, -2.5F, -2.5F, 5.0F, 8.0F, 5.0F), PartPose.ZERO);

		// hakama : chaque jambe dans un large fourreau plissé, de la hanche à la cheville
		root.getChild("right_leg").addOrReplaceChild("hakama", CubeListBuilder.create()
				.texOffs(0, 60).addBox(-2.5F, -0.2F, -2.5F, 5.0F, 10.0F, 5.0F), PartPose.ZERO);
		root.getChild("left_leg").addOrReplaceChild("hakama", CubeListBuilder.create().mirror()
				.texOffs(0, 60).addBox(-2.5F, -0.2F, -2.5F, 5.0F, 10.0F, 5.0F), PartPose.ZERO);

		// sabre au fourreau tenu de la main gauche, comme au repos : poignée et garde devant le poing, pointe un peu
		// relevée ; fourreau qui passe dans la main et repart vers l'arrière
		root.getChild("left_arm").addOrReplaceChild("katana", CubeListBuilder.create()
				.texOffs(80, 60).addBox(-0.5F, -0.5F, -8.0F, 1.0F, 1.0F, 5.0F)
				.texOffs(96, 60).addBox(-1.5F, -1.5F, -3.0F, 3.0F, 3.0F, 1.0F)
				.texOffs(0, 80).addBox(-0.5F, -0.5F, -2.0F, 1.0F, 1.0F, 12.0F),
				PartPose.offsetAndRotation(1.0F, 9.0F, 0.0F, -0.35F, 0.0F, 0.0F));
		return LayerDefinition.create(mesh, SkinMesh.EXTRAS_SIZE, SkinMesh.EXTRAS_SIZE);
	}
}
