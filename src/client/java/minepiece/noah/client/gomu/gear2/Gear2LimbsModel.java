package minepiece.noah.client.gomu.gear2;

import minepiece.noah.client.gomu.GomuFx;
import minepiece.noah.client.gomu.anim.Skeleton;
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
 * Bras et jambes ARTICULÉS du joueur (passage en Gear Second, techniques du Gomu Gomu no Mi : genoux fléchis, coudes
 * pliés), placés selon le squelette animé (anim/Skeleton, rotations complètes) : chaque membre en deux segments (épaule -> coude ->
 * poing, hanche -> genou -> pied), avec la vraie peau du joueur (zones de la peau 64 x 64 : moitié haute et moitié basse de
 * chaque membre), manches et pantalon compris (couche extérieure, comme le modèle vanilla), bras larges ou fins.
 * Le segment bas déborde d'un pixel dans le haut (pas de trou au pli du coude ou du genou).
 * Les membres vanilla sont cachés pendant ce temps (GomuPose) ; la pose vient de Gear2Rig (même temps pour tous).
 */
public class Gear2LimbsModel extends Model<AvatarRenderState> {
	private static Gear2LimbsModel wide, slim;

	private final boolean slimArms;
	private final ModelPart[] limbs = new ModelPart[4], lowers = new ModelPart[4], overlays = new ModelPart[4], lowerOverlays = new ModelPart[4];

	private Gear2LimbsModel(ModelPart root, boolean slimArms) {
		super(root, RenderTypes::entityTranslucent);
		this.slimArms = slimArms;
		String[] names = {"right_arm", "left_arm", "right_leg", "left_leg"};
		for (int i = 0; i < 4; i++) {
			this.limbs[i] = root.getChild(names[i]);
			this.overlays[i] = this.limbs[i].getChild("overlay");
			this.lowers[i] = this.limbs[i].getChild("lower");
			this.lowerOverlays[i] = this.lowers[i].getChild("overlay");
		}
	}

	public static Gear2LimbsModel get(boolean slimArms) {
		if (slimArms) {
			if (slim == null) {
				slim = new Gear2LimbsModel(create(true).bakeRoot(), true);
			}
			return slim;
		}
		if (wide == null) {
			wide = new Gear2LimbsModel(create(false).bakeRoot(), false);
		}
		return wide;
	}

	static LayerDefinition create(boolean slimArms) {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		int aw = slimArms ? 3 : 4;
		// bras : pivot 2 pixels sous le haut ; haut de -2 à 4 (coude), bas de 4 à 10
		limb(root, "right_arm", 40, 16, 40, 32, slimArms ? -2 : -3, aw, -2, 6, 4);
		limb(root, "left_arm", 32, 48, 48, 48, -1, aw, -2, 6, 4);
		// jambes : pivot à la hanche ; haut de 0 à 6 (genou), bas de 6 à 12
		limb(root, "right_leg", 0, 16, 0, 32, -2, 4, 0, 6, 6);
		limb(root, "left_leg", 16, 48, 0, 48, -2, 4, 0, 6, 6);
		return LayerDefinition.create(mesh, 64, 64);
	}

	/**
	 * Un membre en deux segments : haut (y0 .. y0 + 6 depuis le pivot), articulation à jointY, bas de jointY - 1 à
	 * jointY + 6 (zones de la peau : 6 premières lignes du membre, puis les 7 dernières).
	 */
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
		GomuFx.View v = state.getData(GomuFx.KEY);
		Skeleton r = v == null ? null : v.skel();
		if (r == null) {
			r = Skeleton.fromGear2(Gear2Rig.compute(Gear2Rig.END, this.slimArms), this.slimArms);
		}
		Skeleton.Limb[] rl = {r.rightArm, r.leftArm, r.rightLeg, r.leftLeg};
		boolean[] outer = {state.showRightSleeve, state.showLeftSleeve, state.showRightPants, state.showLeftPants};
		for (int i = 0; i < 4; i++) {
			Skeleton.Limb l = rl[i];
			ModelPart up = this.limbs[i];
			up.x = l.pivot.x;
			up.y = l.pivot.y;
			up.z = l.pivot.z;
			up.xRot = l.upperRot.x;
			up.yRot = l.upperRot.y;
			up.zRot = l.upperRot.z;
			this.lowers[i].xRot = l.lowerRot.x;
			this.lowers[i].yRot = l.lowerRot.y;
			this.lowers[i].zRot = l.lowerRot.z;
			// bras étiré : dessiné dans le monde (bras élastique), pas ici
			up.visible = l.visible;
			this.overlays[i].visible = outer[i];
			this.lowerOverlays[i].visible = outer[i];
		}
	}
}
