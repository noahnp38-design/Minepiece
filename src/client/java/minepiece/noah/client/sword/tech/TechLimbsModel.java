package minepiece.noah.client.sword.tech;

import minepiece.noah.client.sword.SwordView;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/**
 * Bras et jambes ARTICULÉS pendant les techniques d'épéiste (coudes et genoux pliés), avec la vraie peau du joueur
 * (moitié haute et moitié basse de chaque membre, manches et pantalon compris), bras larges ou fins. Même découpe que
 * les membres du Gear Second (gomu/gear2/Gear2LimbsModel) : le segment bas déborde d'un pixel vers le haut (pas de trou
 * au pli). La pose vient de SwordPose (SwordView.limbs : pivot, angles du segment haut, pli).
 */
public class TechLimbsModel extends Model<AvatarRenderState> {
	private static TechLimbsModel wide, slim;

	private final ModelPart[] limbs = new ModelPart[4], lowers = new ModelPart[4], overlays = new ModelPart[4], lowerOverlays = new ModelPart[4];

	private TechLimbsModel(ModelPart root) {
		super(root, RenderTypes::entityTranslucent);
		String[] names = {"right_arm", "left_arm", "right_leg", "left_leg"};
		for (int i = 0; i < 4; i++) {
			this.limbs[i] = root.getChild(names[i]);
			this.overlays[i] = this.limbs[i].getChild("overlay");
			this.lowers[i] = this.limbs[i].getChild("lower");
			this.lowerOverlays[i] = this.lowers[i].getChild("overlay");
		}
	}

	public static TechLimbsModel get(boolean slimArms) {
		if (slimArms) {
			if (slim == null) slim = new TechLimbsModel(create(true).bakeRoot());
			return slim;
		}
		if (wide == null) wide = new TechLimbsModel(create(false).bakeRoot());
		return wide;
	}

	static LayerDefinition create(boolean slimArms) {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		int aw = slimArms ? 3 : 4;
		// bras : pivot à l'épaule ; haut de -2 à 4 (coude), bas de 4 à 10
		limb(root, "right_arm", 40, 16, 40, 32, slimArms ? -2 : -3, aw, -2, 6, 4);
		limb(root, "left_arm", 32, 48, 48, 48, -1, aw, -2, 6, 4);
		// jambes : pivot à la hanche ; haut de 0 à 6 (genou), bas de 6 à 12
		limb(root, "right_leg", 0, 16, 0, 32, -2, 4, 0, 6, 6);
		limb(root, "left_leg", 16, 48, 0, 48, -2, 4, 0, 6, 6);
		return LayerDefinition.create(mesh, 64, 64);
	}

	private static void limb(PartDefinition root, String name, int u, int v, int ou, int ov, float x0, int w, float y0, int h, float jointY) {
		CubeDeformation outer = new CubeDeformation(0.25F);
		PartDefinition upper = root.addOrReplaceChild(name, CubeListBuilder.create().texOffs(u, v).addBox(x0, y0, -2.0F, w, h, 4.0F), PartPose.ZERO);
		upper.addOrReplaceChild("overlay", CubeListBuilder.create().texOffs(ou, ov).addBox(x0, y0, -2.0F, w, h, 4.0F, outer), PartPose.ZERO);
		PartDefinition lower = upper.addOrReplaceChild("lower", CubeListBuilder.create().texOffs(u, v + 5).addBox(x0, -1.0F, -2.0F, w, 7.0F, 4.0F),
				PartPose.offset(0.0F, jointY, 0.0F));
		lower.addOrReplaceChild("overlay", CubeListBuilder.create().texOffs(ou, ov + 5).addBox(x0, -1.0F, -2.0F, w, 7.0F, 4.0F, outer), PartPose.ZERO);
	}

	@Override
	public void setupAnim(AvatarRenderState state) {
		this.resetPose();
		SwordView v = state.getData(SwordView.KEY);
		boolean[] outer = {state.showRightSleeve, state.showLeftSleeve, state.showRightPants, state.showLeftPants};
		for (int i = 0; i < 4; i++) {
			ModelPart up = this.limbs[i];
			if (v == null || v.limbs == null) {
				up.visible = false;
				continue;
			}
			int b = i * 7;
			up.visible = true;
			up.x = v.limbs[b];
			up.y = v.limbs[b + 1];
			up.z = v.limbs[b + 2];
			up.xRot = v.limbs[b + 3];
			up.yRot = v.limbs[b + 4];
			up.zRot = v.limbs[b + 5];
			// coude : l'avant-bras se plie vers l'avant ; genou : le bas de la jambe vers l'arrière
			this.lowers[i].xRot = i < 2 ? -v.limbs[b + 6] : v.limbs[b + 6];
			this.overlays[i].visible = outer[i];
			this.lowerOverlays[i].visible = outer[i];
		}
	}
}
