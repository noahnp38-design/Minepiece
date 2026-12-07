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
 * Pagaya, l'artisan de Dials de Skypiea : skin à bras larges (textures/entity/pagaya.png : cheveux et moustache
 * blancs, lunettes d'artisan sur le front, chemise bleu ciel à vagues, pantalon blanc, sandales) et ses accessoires
 * (pagaya_extras.png) : les deux petites antennes des Skypiéens, de petites ailes blanches dans le dos, un Impact Dial
 * dans la main droite. Textures : tools/MakePagaya.java.
 */
final class PagayaModel {
	static final NpcModels.Look LOOK = new NpcModels.Look("pagaya", 0.98F, 0.5F, NpcModels.Style.NONE, 0.3F, 0.0F, false,
			PagayaModel::extras, false, 0.0F);

	private PagayaModel() {}

	static void register() {
		ModelLayerRegistry.registerModelLayer(LOOK.main(), () -> LayerDefinition.create(SkinMesh.create(), 64, 64));
		ModelLayerRegistry.registerModelLayer(LOOK.extrasLayer(), PagayaModel::extras);
		EntityRenderers.register(StoryNpcs.PAGAYA_TYPE, context -> new NpcRenderer(context, LOOK));
	}

	static LayerDefinition extras() {
		MeshDefinition mesh = SkinMesh.skeleton();
		PartDefinition root = mesh.getRoot();
		PartDefinition head = root.getChild("head");
		// antennes : deux tiges courtes sur le crâne, légèrement écartées, une petite boule au bout
		for (int side = -1; side <= 1; side += 2) {
			PartDefinition stalk = head.addOrReplaceChild(side < 0 ? "antenna_r" : "antenna_l", CubeListBuilder.create()
					.texOffs(0, 60).addBox(-0.5F, -3.0F, -0.5F, 1.0F, 3.0F, 1.0F),
					PartPose.offsetAndRotation(side * 1.6F, -8.0F, -1.0F, -0.2F, 0.0F, side * 0.25F));
			stalk.addOrReplaceChild("bulb", CubeListBuilder.create()
					.texOffs(8, 60).addBox(-1.0F, -2.0F, -1.0F, 2.0F, 2.0F, 2.0F), PartPose.offset(0.0F, -2.6F, 0.0F));
		}
		// petites ailes blanches dans le dos, repliées en V
		PartDefinition body = root.getChild("body");
		body.addOrReplaceChild("wing_l", CubeListBuilder.create()
				.texOffs(0, 70).addBox(0.0F, 0.0F, 0.0F, 1.0F, 7.0F, 6.0F),
				PartPose.offsetAndRotation(1.0F, 1.5F, 2.0F, 0.15F, 0.55F, -0.25F));
		body.addOrReplaceChild("wing_r", CubeListBuilder.create()
				.mirror().texOffs(0, 70).addBox(-1.0F, 0.0F, 0.0F, 1.0F, 7.0F, 6.0F),
				PartPose.offsetAndRotation(-1.0F, 1.5F, 2.0F, 0.15F, -0.55F, 0.25F));
		// un Impact Dial dans la main droite
		root.getChild("right_arm").addOrReplaceChild("dial", CubeListBuilder.create()
				.texOffs(30, 60).addBox(-2.0F, 9.0F, -3.5F, 2.0F, 2.0F, 3.0F), PartPose.ZERO);
		return LayerDefinition.create(mesh, SkinMesh.EXTRAS_SIZE, SkinMesh.EXTRAS_SIZE);
	}
}
