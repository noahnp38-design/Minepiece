package minepiece.noah.client.render;

import minepiece.noah.MinePiece;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

/**
 * Modèles 3D du Ushi Ushi no Mi, dans le style de Kaku (girafe « carrée »). Coordonnées du modèle du joueur : Y vers le bas,
 * pieds à y = 24, l'avant est du côté -Z. Texture : textures/entity/giraffe.png (128x128, tools/giraffe/MakeGiraffe.java ;
 * les rectangles de texture y sont recopiés à l'identique).
 *  - HYBRID : coques qui copient la pose du joueur : torse musclé aux épaules carrées, ventre clair, bras et jambes tachetés,
 *    mains et pieds en sabots carrés, queue. Le cou et la tête sont dessinés à part (GiraffeFx), le long de la courbe partagée.
 *  - GIRAFFE : corps de la girafe complète (garrot, quatre longues pattes à sabots, queue) qui REMPLACE le corps du joueur.
 *  - HEAD : tête de girafe de Kaku (crâne, long museau carré, ossicônes, oreilles, casquette noire de CP9).
 */
public final class GiraffeModels {
	public static final int TEX_W = 128;
	public static final int TEX_H = 128;

	public static final ModelLayerLocation HYBRID = loc("giraffe_hybrid");
	public static final ModelLayerLocation GIRAFFE = loc("giraffe_full");
	public static final ModelLayerLocation HEAD = loc("giraffe_head");

	/** Point d'attache des pattes de la girafe complète (pixels). */
	public static final float LEG_TOP = 5.0F;

	private GiraffeModels() {}

	private static ModelLayerLocation loc(String name) {
		return new ModelLayerLocation(MinePiece.id(name), "main");
	}

	public static void register() {
		ModelLayerRegistry.registerModelLayer(HYBRID, GiraffeModels::hybrid);
		ModelLayerRegistry.registerModelLayer(GIRAFFE, GiraffeModels::giraffe);
		ModelLayerRegistry.registerModelLayer(HEAD, GiraffeModels::head);
	}

	// ------------------------------------------------------------------ hybride

	public static LayerDefinition hybrid() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		root.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.ZERO);

		PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.ZERO);
		body.addOrReplaceChild("torso", CubeListBuilder.create().texOffs(0, 0)
				.addBox(-5.0F, 0.0F, -3.0F, 10.0F, 8.0F, 6.0F, new CubeDeformation(0.45F)), PartPose.ZERO);
		body.addOrReplaceChild("abs", CubeListBuilder.create().texOffs(32, 0)
				.addBox(-4.0F, 8.0F, -2.0F, 8.0F, 4.0F, 4.0F, new CubeDeformation(0.35F)), PartPose.ZERO);
		body.addOrReplaceChild("socket", CubeListBuilder.create().texOffs(56, 0)
				.addBox(-3.0F, -2.0F, -3.0F, 6.0F, 2.0F, 6.0F, new CubeDeformation(0.1F)), PartPose.ZERO);
		PartDefinition tail = body.addOrReplaceChild("tail_pivot", CubeListBuilder.create(),
				PartPose.offsetAndRotation(0.0F, 10.5F, 2.6F, 0.5F, 0.0F, 0.0F));
		tail.addOrReplaceChild("tail", CubeListBuilder.create().texOffs(104, 36).addBox(-0.5F, 0.0F, -0.5F, 1.0F, 8.0F, 1.0F), PartPose.ZERO);
		tail.addOrReplaceChild("tuft", CubeListBuilder.create().texOffs(108, 36).addBox(-1.0F, 8.0F, -1.0F, 2.0F, 3.0F, 2.0F), PartPose.ZERO);

		PartDefinition ra = root.addOrReplaceChild("right_arm", CubeListBuilder.create(), PartPose.offset(-5.0F, 2.0F, 0.0F));
		ra.addOrReplaceChild("shell", CubeListBuilder.create().texOffs(0, 14)
				.addBox(-3.0F, -2.0F, -2.0F, 4.0F, 10.0F, 4.0F, new CubeDeformation(0.75F)), PartPose.ZERO);
		ra.addOrReplaceChild("hoof", CubeListBuilder.create().texOffs(16, 14)
				.addBox(-3.0F, 8.0F, -2.0F, 4.0F, 3.0F, 4.0F, new CubeDeformation(0.95F)), PartPose.ZERO);
		PartDefinition la = root.addOrReplaceChild("left_arm", CubeListBuilder.create(), PartPose.offset(5.0F, 2.0F, 0.0F));
		la.addOrReplaceChild("shell", CubeListBuilder.create().texOffs(0, 14).mirror()
				.addBox(-1.0F, -2.0F, -2.0F, 4.0F, 10.0F, 4.0F, new CubeDeformation(0.75F)), PartPose.ZERO);
		la.addOrReplaceChild("hoof", CubeListBuilder.create().texOffs(16, 14).mirror()
				.addBox(-1.0F, 8.0F, -2.0F, 4.0F, 3.0F, 4.0F, new CubeDeformation(0.95F)), PartPose.ZERO);

		PartDefinition rl = root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12.0F, 0.0F));
		rl.addOrReplaceChild("shell", CubeListBuilder.create().texOffs(32, 14)
				.addBox(-2.0F, 0.0F, -2.0F, 4.0F, 10.0F, 4.0F, new CubeDeformation(0.55F)), PartPose.ZERO);
		rl.addOrReplaceChild("hoof", CubeListBuilder.create().texOffs(48, 14)
				.addBox(-2.0F, 10.0F, -2.0F, 4.0F, 2.0F, 4.0F, new CubeDeformation(0.8F)), PartPose.ZERO);
		PartDefinition ll = root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12.0F, 0.0F));
		ll.addOrReplaceChild("shell", CubeListBuilder.create().texOffs(32, 14).mirror()
				.addBox(-2.0F, 0.0F, -2.0F, 4.0F, 10.0F, 4.0F, new CubeDeformation(0.55F)), PartPose.ZERO);
		ll.addOrReplaceChild("hoof", CubeListBuilder.create().texOffs(48, 14).mirror()
				.addBox(-2.0F, 10.0F, -2.0F, 4.0F, 2.0F, 4.0F, new CubeDeformation(0.8F)), PartPose.ZERO);
		return LayerDefinition.create(mesh, TEX_W, TEX_H);
	}

	// ------------------------------------------------------------------ girafe complète

	static LayerDefinition giraffe() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		PartDefinition torso = root.addOrReplaceChild("torso", CubeListBuilder.create().texOffs(0, 30)
				.addBox(-5.0F, -5.0F, -10.0F, 10.0F, 10.0F, 20.0F), PartPose.offset(0.0F, 1.0F, 0.0F));
		torso.addOrReplaceChild("hump", CubeListBuilder.create().texOffs(60, 30)
				.addBox(-4.5F, -7.0F, -10.0F, 9.0F, 3.0F, 8.0F), PartPose.ZERO);
		PartDefinition tail = torso.addOrReplaceChild("tail_pivot", CubeListBuilder.create(),
				PartPose.offsetAndRotation(0.0F, -3.5F, 10.0F, 0.6F, 0.0F, 0.0F));
		tail.addOrReplaceChild("tail", CubeListBuilder.create().texOffs(104, 36).addBox(-0.5F, 0.0F, -0.5F, 1.0F, 8.0F, 1.0F), PartPose.ZERO);
		tail.addOrReplaceChild("tuft", CubeListBuilder.create().texOffs(108, 36).addBox(-1.0F, 8.0F, -1.0F, 2.0F, 3.0F, 2.0F), PartPose.ZERO);
		leg(root, "leg_fr", -3.0F, -7.0F, false);
		leg(root, "leg_fl", 3.0F, -7.0F, true);
		leg(root, "leg_br", -3.0F, 7.0F, false);
		leg(root, "leg_bl", 3.0F, 7.0F, true);
		return LayerDefinition.create(mesh, TEX_W, TEX_H);
	}

	private static void leg(PartDefinition root, String name, float x, float z, boolean mirror) {
		CubeListBuilder thighCubes = CubeListBuilder.create().texOffs(0, 60);
		CubeListBuilder shinCubes = CubeListBuilder.create().texOffs(16, 60);
		CubeListBuilder hoofCubes = CubeListBuilder.create().texOffs(28, 60);
		if (mirror) {
			thighCubes.mirror();
			shinCubes.mirror();
			hoofCubes.mirror();
		}
		PartDefinition thigh = root.addOrReplaceChild(name, thighCubes
				.addBox(-2.0F, 0.0F, -2.0F, 4.0F, 9.0F, 4.0F, new CubeDeformation(-0.1F)), PartPose.offset(x, LEG_TOP, z));
		PartDefinition shin = thigh.addOrReplaceChild("shin", shinCubes
				.addBox(-1.5F, 0.0F, -1.5F, 3.0F, 8.0F, 3.0F), PartPose.offset(0.0F, 9.0F, 0.0F));
		shin.addOrReplaceChild("hoof", hoofCubes
				.addBox(-1.5F, 8.0F, -1.5F, 3.0F, 2.0F, 3.0F, new CubeDeformation(0.2F)), PartPose.ZERO);
	}

	// ------------------------------------------------------------------ tête de Kaku

	public static LayerDefinition head() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.ZERO);
		head.addOrReplaceChild("skull", CubeListBuilder.create().texOffs(80, 0).addBox(-3.0F, -5.0F, -4.0F, 6.0F, 5.0F, 7.0F), PartPose.ZERO);
		head.addOrReplaceChild("muzzle", CubeListBuilder.create().texOffs(64, 14).addBox(-2.5F, -4.0F, -11.0F, 5.0F, 4.0F, 7.0F), PartPose.ZERO);
		head.addOrReplaceChild("horn_r", CubeListBuilder.create().texOffs(112, 30).addBox(-2.5F, -9.0F, -0.5F, 1.0F, 4.0F, 1.0F), PartPose.ZERO);
		head.addOrReplaceChild("horn_l", CubeListBuilder.create().texOffs(112, 30).mirror().addBox(1.5F, -9.0F, -0.5F, 1.0F, 4.0F, 1.0F), PartPose.ZERO);
		head.addOrReplaceChild("knob_r", CubeListBuilder.create().texOffs(116, 30).addBox(-3.0F, -10.0F, -1.0F, 2.0F, 1.0F, 2.0F), PartPose.ZERO);
		head.addOrReplaceChild("knob_l", CubeListBuilder.create().texOffs(116, 30).mirror().addBox(1.0F, -10.0F, -1.0F, 2.0F, 1.0F, 2.0F), PartPose.ZERO);
		head.addOrReplaceChild("ear_r", CubeListBuilder.create().texOffs(94, 36).addBox(-3.0F, -0.5F, -1.0F, 3.0F, 1.0F, 2.0F),
				PartPose.offsetAndRotation(-3.0F, -3.5F, 0.5F, 0.0F, 0.0F, 0.35F));
		head.addOrReplaceChild("ear_l", CubeListBuilder.create().texOffs(94, 36).mirror().addBox(0.0F, -0.5F, -1.0F, 3.0F, 1.0F, 2.0F),
				PartPose.offsetAndRotation(3.0F, -3.5F, 0.5F, 0.0F, 0.0F, -0.35F));
		head.addOrReplaceChild("cap", CubeListBuilder.create().texOffs(88, 14).addBox(-3.5F, -7.0F, -4.0F, 7.0F, 2.0F, 7.0F,
				new CubeDeformation(0.05F)), PartPose.ZERO);
		head.addOrReplaceChild("visor", CubeListBuilder.create().texOffs(94, 30).addBox(-3.0F, -5.5F, -7.0F, 6.0F, 1.0F, 3.0F), PartPose.ZERO);
		return LayerDefinition.create(mesh, TEX_W, TEX_H);
	}
}
