package minepiece.noah.client.clash;

import minepiece.noah.clash.ClashState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;

/**
 * Animation des lanceurs pendant un clash (vue à la 3e personne, et pour les autres joueurs) : les deux bras tendus
 * vers l'attaque, mains légèrement écartées, tremblement d'effort dont l'amplitude suit l'intensité du QTE, corps penché
 * en avant quand on domine, en arrière (recul) quand on perd. À la fin : poussée du vainqueur, bras rejetés du perdant.
 * En 1re personne, le corps n'est pas dessiné : la caméra vibre (ClashClientFx) et les mains crépitent (particules
 * serveur placées devant la caméra), rien n'est déformé.
 */
public final class ClashPose {
	public static final RenderStateDataKey<View> KEY = RenderStateDataKey.create(() -> "minepiece clash pose");

	/**
	 * @param advantage -1 (on perd) .. +1 (on domine)
	 * @param intensity 0..1,5
	 * @param phase     0 impact, 1 QTE, 2 victoire, 3 défaite, 4 égalité
	 */
	public record View(float advantage, float intensity, float time, int phase) {}

	private ClashPose() {}

	/** Pose de l'entité (null si elle n'est pas en clash). */
	public static View of(int entityId, float partial) {
		ClashClient.View v = ClashClient.forEntity(entityId);
		if (v == null) {
			return null;
		}
		var mc = net.minecraft.client.Minecraft.getInstance();
		if (mc.level == null) {
			return null;
		}
		int side = v.p.ownerA() == entityId ? 0 : 1;
		float adv = side == 0 ? v.shown : -v.shown;
		ClashState st = v.state();
		int phase = switch (st) {
			case COLLISION -> 0;
			case CLASH_QTE -> 1;
			default -> v.p.result() == 2 ? 4 : v.p.result() == side ? 2 : 3;
		};
		float t = mc.level.getGameTime() + partial;
		float inten = 0.6F + 0.5F * Math.abs(adv) + (phase == 1 ? 0.3F : 0.0F);
		return new View(adv, inten, t, phase);
	}

	public static void apply(HumanoidModel<?> m, View v) {
		if (v == null) {
			return;
		}
		ModelPart r = m.rightArm, l = m.leftArm;
		float tremble = (float) Math.sin(v.time() * 2.7F) * 0.045F * v.intensity();
		float tremble2 = (float) Math.cos(v.time() * 3.1F) * 0.04F * v.intensity();
		float aim = m.head.xRot - 1.45F;   // bras dans la direction du regard (vers le clash)
		float push = 0.0F;
		float spread = 0.28F;
		float lean = 0.12F * v.advantage();
		switch (v.phase()) {
			case 0 -> push = -0.15F;          // choc de l'impact : recul
			case 2 -> { push = 0.25F; spread = 0.12F; lean = 0.25F; }
			case 3 -> { push = -0.5F; spread = 0.55F; lean = -0.3F; }
			case 4 -> { push = -0.3F; spread = 0.45F; lean = -0.2F; }
			default -> {}
		}
		r.xRot = aim + tremble - push * 0.4F;
		l.xRot = aim - tremble - push * 0.4F;
		r.yRot = m.head.yRot - spread + tremble2;
		l.yRot = m.head.yRot + spread - tremble2;
		r.zRot = 0.0F;
		l.zRot = 0.0F;
		m.body.xRot = Math.max(-0.2F, Math.min(0.25F, lean));
		// effort : jambes en appui (une en avant, une en arrière)
		m.rightLeg.xRot = -0.35F - lean * 0.4F;
		m.leftLeg.xRot = 0.3F - lean * 0.4F;
	}
}
