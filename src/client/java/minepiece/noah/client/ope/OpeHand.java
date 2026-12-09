package minepiece.noah.client.ope;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import minepiece.noah.ability.ope.OpeAbilities;
import minepiece.noah.ability.ope.OpeState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Ope Ope no Mi, 1re personne : pendant la charge de la ROOM, la main vide se lève devant soi, bras tendu, paume vers le
 * bas (comme OpePose en 3e personne), et l'anneau tourbillon tourne juste sous la paume. L'anneau est dessiné ici, dans la
 * passe de la main (même repère que le bras : il reste collé à la main quoi que fasse la caméra).
 * Le passage entre la pose normale du jeu et le bras tendu est progressif (OpePose.weight).
 * Appelé par mixin/OpeHandMixin au début de FirstPersonHandsAndItemsRenderer.submitArmWithItem (main principale vide).
 */
public final class OpeHand {
	private OpeHand() {}

	/** Repère de la vue (caméra à l'origine) : pas de rotation de caméra pour les quads face à la caméra. */
	private static final OpeBatch BATCH = new OpeBatch();
	/** Longueur du bras (modèle) : de l'épaule au bout des doigts, en blocs. */
	private static final float ARM = 10.0F / 16.0F;

	/**
	 * Dessine le bras (drawArm : rendu du jeu, épaule à l'origine du repère donné) et l'anneau, et renvoie true ; ou ne fait
	 * rien et renvoie false (pas de charge en cours : rendu normal du jeu).
	 */
	public static boolean submit(PoseStack ps, SubmitNodeCollector collector, float partial, HumanoidArm arm, Runnable drawArm) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			return false;
		}
		OpeState s = OpeAbilities.state(mc.player);
		double now = mc.level.getGameTime() + partial;
		float w = OpePose.weight(s, now);
		if (w <= 0.0F) {
			return false;
		}
		float f = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
		float wt = (float) (w * w * (3.0 - 2.0 * w));

		// pose normale du jeu (FirstPersonHandsAndItemsRenderer.renderPlayerArm, sans balancement)
		PoseStack v = new PoseStack();
		v.translate(f * 0.64F, -0.6F, -0.72F);
		v.rotateDegrees(Axis.YP, f * 45.0F);
		v.translate(-f, 3.6F, 3.5F);
		v.rotateDegrees(Axis.ZP, f * 120.0F);
		v.rotateDegrees(Axis.XP, 200.0F);
		v.rotateDegrees(Axis.YP, f * -135.0F);
		v.translate(f * 5.6F, 0.0F, 0.0F);
		Matrix4f mv = v.last().pose();
		Quaternionf qv = mv.getUnnormalizedRotation(new Quaternionf()).normalize();
		Vector3f tv = mv.getTranslation(new Vector3f());

		// bras tendu : le long de d (vers l'avant, un peu vers le centre), paume (côté intérieur du bras) vers le bas
		float tremble = OpePose.tremble(s, now, mc.player.tickCount + partial);
		// l'épaule reste sous le bord bas de l'écran (sinon on verrait le bout coupé du bras) : le bras part d'en bas à droite
		// et file vers l'avant, presque à l'horizontale, assez loin pour ne pas boucher la vue
		Vector3f d = new Vector3f(-0.32F * f, 0.3F + tremble, -1.0F).normalize();
		Vector3f shoulder = new Vector3f(0.41F * f, -0.44F, -0.56F);
		Vector3f down = new Vector3f(0.0F, -1.0F, 0.0F);
		Vector3f palm = new Vector3f(down).sub(new Vector3f(d).mul(down.dot(d))).normalize();
		Vector3f x = new Vector3f(palm).mul(f);   // +X du modèle = intérieur du bras droit (vers le corps)
		Vector3f z = new Vector3f(x).cross(d);
		Quaternionf qo = new Quaternionf().setFromNormalized(new Matrix3f(x, d, z));
		Vector3f pivot = new Vector3f(-5.0F * f / 16.0F, 2.0F / 16.0F, 0.0F);   // épaule dans le modèle (ModelPart du bras)
		Vector3f to = new Vector3f(shoulder).sub(pivot.rotate(new Quaternionf(qo)));

		ps.pushPose();
		Vector3f t = new Vector3f(tv).lerp(to, wt);
		ps.translate(t.x, t.y, t.z);
		ps.rotate(new Quaternionf(qv).slerp(qo, wt));
		drawArm.run();
		ps.popPose();

		float[] look = OpeFx.chargeLook(s, now);
		if (look != null) {
			// sous la paume, parallèle à elle (comme dans le GIF) : vers le bout du bras, un peu plus bas que la main ; il suit
			// l'inclinaison du bras, donc on le voit un peu plus de face qu'un anneau à plat
			Vector3f c = new Vector3f(shoulder).add(new Vector3f(d).mul(ARM * 0.86F)).add(new Vector3f(palm).mul(0.15F));
			Vector3f side = new Vector3f(d).cross(palm).normalize();
			OpeFx.vortexRing(BATCH, c, side, d, look[0] * 0.85F, OpeFx.chargeSpin(now), look[1]);
			BATCH.submit(ps, collector);
		}
		return true;
	}
}
