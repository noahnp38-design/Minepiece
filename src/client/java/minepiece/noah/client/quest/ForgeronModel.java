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
 * Tetsu, le forgeron du village de départ (personnage original du mod) : skin à bras larges (textures/entity/forgeron.png,
 * barbe noire, maillot sans manches, bras nus et brassards de cuir) et ses accessoires (forgeron_extras.png) : bandeau
 * rouge noué derrière la tête, grand tablier de cuir jusqu'aux genoux, marteau de forge dans la main droite.
 * Textures : tools/MakeForgeron.java.
 */
final class ForgeronModel {
	static final NpcModels.Look LOOK = new NpcModels.Look("forgeron", 1.02F, 0.55F, NpcModels.Style.NONE, 0.35F, 0.0F, false,
			ForgeronModel::extras, false, 0.0F);

	private ForgeronModel() {}

	static void register() {
		ModelLayerRegistry.registerModelLayer(LOOK.main(), () -> LayerDefinition.create(SkinMesh.create(), 64, 64));
		ModelLayerRegistry.registerModelLayer(LOOK.extrasLayer(), ForgeronModel::extras);
		EntityRenderers.register(StoryNpcs.FORGERON_TYPE, context -> new NpcRenderer(context, LOOK));
	}

	static LayerDefinition extras() {
		MeshDefinition mesh = SkinMesh.skeleton();
		PartDefinition root = mesh.getRoot();
		PartDefinition head = root.getChild("head");
		// bandeau rouge autour du front, nœud et deux pans dans la nuque
		head.addOrReplaceChild("band", CubeListBuilder.create()
				.texOffs(0, 60).addBox(-4.0F, -7.0F, -4.0F, 8.0F, 2.0F, 8.0F, new CubeDeformation(0.35F))
				.texOffs(34, 60).addBox(-1.0F, -7.2F, 4.2F, 2.0F, 2.0F, 1.0F), PartPose.ZERO);
		head.addOrReplaceChild("band_tail_right", CubeListBuilder.create()
				.texOffs(42, 60).addBox(-0.5F, 0.0F, -0.5F, 1.0F, 4.0F, 1.0F),
				PartPose.offsetAndRotation(-0.6F, -5.6F, 4.8F, 0.35F, 0.0F, 0.2F));
		head.addOrReplaceChild("band_tail_left", CubeListBuilder.create()
				.mirror().texOffs(42, 60).addBox(-0.5F, 0.0F, -0.5F, 1.0F, 4.0F, 1.0F),
				PartPose.offsetAndRotation(0.6F, -5.6F, 4.8F, 0.25F, 0.0F, -0.25F));
		// tablier de cuir : de la poitrine aux genoux, à peine décollé du corps
		root.getChild("body").addOrReplaceChild("apron", CubeListBuilder.create()
				.texOffs(0, 72).addBox(-3.5F, 0.0F, -0.5F, 7.0F, 16.0F, 1.0F),
				PartPose.offsetAndRotation(0.0F, -10.0F, -2.6F, -0.04F, 0.0F, 0.0F));
		// marteau de forge tenu dans la main droite, manche vers l'avant, tête en travers
		root.getChild("right_arm").addOrReplaceChild("hammer", CubeListBuilder.create()
				.texOffs(20, 72).addBox(-1.5F, 9.0F, -7.0F, 1.0F, 1.0F, 7.0F)
				.texOffs(40, 72).addBox(-2.0F, 7.0F, -9.0F, 2.0F, 5.0F, 2.0F), PartPose.ZERO);
		return LayerDefinition.create(mesh, SkinMesh.EXTRAS_SIZE, SkinMesh.EXTRAS_SIZE);
	}
}
