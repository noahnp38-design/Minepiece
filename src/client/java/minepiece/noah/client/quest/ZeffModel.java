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
 * Zeff, chef du Baratie et maître de Sanji, d'après les images officielles du wiki One Piece : skin à bras larges
 * (textures/entity/zeff.png : peau hâlée, cheveux blond clair, sourcils froncés, moustache blonde ; veste de chef blanche
 * croisée, manches retroussées ; pantalon bordeaux ; botte à gauche, rien sous le genou droit) et ses accessoires
 * (zeff_extras.png) : toque immense et plissée au bandeau lacé, tresses de la moustache nouées de bleu, barbiche,
 * foulard bleu, tablier blanc, jambe de bois (emboîture cerclée, pilon) à droite.
 * Textures : tools/MakeZeff.java.
 */
final class ZeffModel {
	static final NpcModels.Look LOOK = new NpcModels.Look("zeff", 1.04F, 0.55F, NpcModels.Style.NONE, 0.2F, 0.0F, false,
			ZeffModel::extras, false, 0.15F);

	private ZeffModel() {}

	static void register() {
		ModelLayerRegistry.registerModelLayer(LOOK.main(), () -> LayerDefinition.create(SkinMesh.create(), 64, 64));
		ModelLayerRegistry.registerModelLayer(LOOK.extrasLayer(), ZeffModel::extras);
		EntityRenderers.register(StoryNpcs.ZEFF_TYPE, context -> new NpcRenderer(context, LOOK));
	}

	static LayerDefinition extras() {
		MeshDefinition mesh = SkinMesh.skeleton();
		PartDefinition root = mesh.getRoot();
		PartDefinition head = root.getChild("head");
		// toque : bandeau lacé autour du front, fût plissé très haut, sommet bombé
		head.addOrReplaceChild("toque", CubeListBuilder.create()
				.texOffs(0, 60).addBox(-4.0F, -9.0F, -4.0F, 8.0F, 2.0F, 8.0F, new CubeDeformation(0.6F))
				.texOffs(34, 60).addBox(-3.0F, -25.0F, -3.0F, 6.0F, 16.0F, 6.0F, new CubeDeformation(0.2F))
				.texOffs(60, 60).addBox(-3.5F, -27.0F, -3.5F, 7.0F, 2.0F, 7.0F, new CubeDeformation(0.35F)), PartPose.ZERO);
		// barbiche sous la lèvre
		head.addOrReplaceChild("goatee", CubeListBuilder.create()
				.texOffs(110, 66).addBox(-1.0F, -1.0F, -4.6F, 2.0F, 3.0F, 1.0F), PartPose.ZERO);
		// tresses de la moustache : partent des coins de la bouche, tombent sur la poitrine en s'écartant un peu
		braid(head, "braid_right", -3.4F, 0.12F, false);
		braid(head, "braid_left", 3.4F, -0.12F, true);

		PartDefinition body = root.getChild("body");
		// foulard bleu : tour de cou, nœud et pans sur le haut de la veste
		body.addOrReplaceChild("ascot", CubeListBuilder.create()
				.texOffs(0, 72).addBox(-4.0F, -12.0F, -2.0F, 8.0F, 1.0F, 4.0F, new CubeDeformation(0.3F))
				.texOffs(0, 78).addBox(-1.5F, -11.5F, -2.9F, 3.0F, 2.0F, 1.0F)
				.texOffs(10, 78).addBox(-1.5F, -9.6F, -2.75F, 3.0F, 3.0F, 1.0F, new CubeDeformation(-0.1F)), PartPose.ZERO);
		// tablier blanc : de la taille aux genoux, à peine décollé de la veste
		body.addOrReplaceChild("apron", CubeListBuilder.create()
				.texOffs(60, 72).addBox(-4.0F, 0.0F, -0.5F, 8.0F, 11.0F, 1.0F),
				PartPose.offsetAndRotation(0.0F, -5.0F, -2.55F, -0.03F, 0.0F, 0.0F));
		// jambe de bois (droite) : pantalon noué au genou, emboîture cerclée de fer, pilon jusqu'au sol
		root.getChild("right_leg").addOrReplaceChild("peg", CubeListBuilder.create()
				.texOffs(80, 72).addBox(-2.0F, 5.0F, -2.0F, 4.0F, 1.0F, 4.0F, new CubeDeformation(0.25F))
				.texOffs(98, 72).addBox(-1.5F, 6.0F, -1.5F, 3.0F, 2.0F, 3.0F)
				.texOffs(112, 72).addBox(-1.0F, 8.0F, -1.0F, 2.0F, 4.0F, 2.0F), PartPose.ZERO);
		return LayerDefinition.create(mesh, SkinMesh.EXTRAS_SIZE, SkinMesh.EXTRAS_SIZE);
	}

	/** Une tresse : petit nœud au coin de la bouche, natte, ruban bleu, houppe. */
	private static void braid(PartDefinition head, String name, float x, float splay, boolean mirror) {
		CubeListBuilder b = CubeListBuilder.create();
		if (mirror) {
			b.mirror();
		}
		head.addOrReplaceChild(name, b
				.texOffs(100, 66).addBox(-1.0F, -1.0F, -1.0F, 2.0F, 2.0F, 2.0F, new CubeDeformation(-0.25F))
				.texOffs(90, 60).addBox(-1.0F, 0.5F, -1.0F, 2.0F, 9.0F, 2.0F, new CubeDeformation(-0.3F))
				.texOffs(100, 60).addBox(-1.0F, 9.5F, -1.0F, 2.0F, 1.0F, 2.0F, new CubeDeformation(-0.2F))
				.texOffs(110, 60).addBox(-1.5F, 10.3F, -1.5F, 3.0F, 2.0F, 3.0F, new CubeDeformation(-0.45F)),
				PartPose.offsetAndRotation(x, -2.2F, -4.3F, 0.3F, 0.0F, splay));
	}
}
