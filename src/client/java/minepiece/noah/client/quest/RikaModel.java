package minepiece.noah.client.quest;

import minepiece.noah.client.render.NpcModels;
import minepiece.noah.client.render.NpcRenderer;
import minepiece.noah.client.render.SkinMesh;
import minepiece.noah.quest.StoryNpcs;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.EntityRenderers;

/**
 * Rika (Shells Town) : skin à bras fins (textures/entity/rika.png) rendu à l'échelle d'une enfant, et ses accessoires
 * (rika_extras.png) : deux petites couettes basses, capuche blanche rabattue sur les épaules, jupe rayée jusqu'aux
 * genoux, boulette de riz sur un tissu rose dans la main droite (portée en avant). Textures : tools/MakeRika.java.
 */
final class RikaModel {
	static final NpcModels.Look LOOK = new NpcModels.Look("rika", 0.7F, 0.35F, NpcModels.Style.NONE, 0.5F, 0.55F, false,
			RikaModel::extras, true, 0.0F);

	private RikaModel() {}

	static void register() {
		ModelLayerRegistry.registerModelLayer(LOOK.main(), () -> LayerDefinition.create(SkinMesh.createSlim(), 64, 64));
		ModelLayerRegistry.registerModelLayer(LOOK.extrasLayer(), RikaModel::extras);
		EntityRenderers.register(StoryNpcs.RIKA_TYPE, context -> new NpcRenderer(context, LOOK));
	}

	static LayerDefinition extras() {
		MeshDefinition mesh = SkinMesh.skeleton();
		PartDefinition root = mesh.getRoot();
		PartDefinition head = root.getChild("head");
		// couettes basses derrière les oreilles, un peu écartées vers le bas
		head.addOrReplaceChild("tail_right", CubeListBuilder.create()
				.texOffs(0, 60).addBox(-1.0F, 0.0F, -1.0F, 2.0F, 3.0F, 2.0F),
				PartPose.offsetAndRotation(-3.6F, -3.0F, 2.4F, 0.25F, 0.0F, 0.55F));
		head.addOrReplaceChild("tail_left", CubeListBuilder.create()
				.mirror().texOffs(0, 60).addBox(-1.0F, 0.0F, -1.0F, 2.0F, 3.0F, 2.0F),
				PartPose.offsetAndRotation(3.6F, -3.0F, 2.4F, 0.25F, 0.0F, -0.55F));
		PartDefinition body = root.getChild("body");
		// capuche rabattue dans le dos
		body.addOrReplaceChild("hood", CubeListBuilder.create()
				.texOffs(12, 60).addBox(-3.0F, 0.0F, 0.0F, 6.0F, 3.0F, 2.0F),
				PartPose.offsetAndRotation(0.0F, -12.0F, 1.6F, 0.2F, 0.0F, 0.0F));
		// jupe rayée évasée, jusqu'aux genoux
		body.addOrReplaceChild("skirt_front", CubeListBuilder.create()
				.texOffs(0, 70).addBox(-4.5F, 0.0F, -0.5F, 9.0F, 6.0F, 1.0F),
				PartPose.offsetAndRotation(0.0F, -1.0F, -2.5F, -0.2F, 0.0F, 0.0F));
		body.addOrReplaceChild("skirt_back", CubeListBuilder.create()
				.texOffs(22, 70).addBox(-4.5F, 0.0F, -0.5F, 9.0F, 6.0F, 1.0F),
				PartPose.offsetAndRotation(0.0F, -1.0F, 2.5F, 0.2F, 0.0F, 0.0F));
		body.addOrReplaceChild("skirt_right", CubeListBuilder.create()
				.texOffs(44, 70).addBox(-0.5F, 0.0F, -2.5F, 1.0F, 6.0F, 5.0F),
				PartPose.offsetAndRotation(-4.5F, -1.0F, 0.0F, 0.0F, 0.0F, 0.2F));
		body.addOrReplaceChild("skirt_left", CubeListBuilder.create()
				.texOffs(58, 70).addBox(-0.5F, 0.0F, -2.5F, 1.0F, 6.0F, 5.0F),
				PartPose.offsetAndRotation(4.5F, -1.0F, 0.0F, 0.0F, 0.0F, -0.2F));
		// boulette de riz sur son tissu, au creux de la main droite
		root.getChild("right_arm").addOrReplaceChild("onigiri", CubeListBuilder.create()
				.texOffs(14, 84).addBox(-2.5F, 10.0F, -4.0F, 4.0F, 1.0F, 4.0F)
				.texOffs(0, 84).addBox(-2.0F, 7.5F, -3.5F, 3.0F, 3.0F, 3.0F), PartPose.ZERO);
		return LayerDefinition.create(mesh, SkinMesh.EXTRAS_SIZE, SkinMesh.EXTRAS_SIZE);
	}
}
