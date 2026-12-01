package minepiece.noah.client.render;

import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/**
 * Tête de girafe de Kaku (dessinée au bout du cou par GiraffeFx). Deux passes : 0 = tête sans le museau, 1 = museau carré
 * seul (le Haki de l'Armement le noircit, comme Kaku qui durcit son nez).
 */
public class GiraffeHeadModel extends Model<GiraffeHeadModel.State> {
	/** @param pass 0 = tête, 1 = museau ; ears : battement des oreilles (radians) */
	public record State(int pass, float ears) {}

	private final ModelPart muzzle;
	private final ModelPart earR;
	private final ModelPart earL;
	private final ModelPart[] rest;

	public GiraffeHeadModel(ModelPart root) {
		super(root, RenderTypes::entityCutout);
		ModelPart head = root.getChild("head");
		this.muzzle = head.getChild("muzzle");
		this.earR = head.getChild("ear_r");
		this.earL = head.getChild("ear_l");
		this.rest = new ModelPart[] {head.getChild("skull"), head.getChild("horn_r"), head.getChild("horn_l"), head.getChild("knob_r"),
				head.getChild("knob_l"), earR, earL, head.getChild("cap"), head.getChild("visor")};
	}

	@Override
	public void setupAnim(State s) {
		resetPose();
		muzzle.visible = s.pass() == 1;
		for (ModelPart p : rest) {
			p.visible = s.pass() == 0;
		}
		earR.zRot += s.ears();
		earL.zRot -= s.ears();
	}
}
