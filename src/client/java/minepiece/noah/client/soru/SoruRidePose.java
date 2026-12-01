package minepiece.noah.client.soru;

import minepiece.noah.ability.soru.SoruAbilities;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * Soru Soru no Mi, W du kit Zeus (Nuage de Zeus) : pose du joueur monté sur Zeus — accroupi sur le nuage, penché en avant,
 * genoux écartés, les deux mains agrippées au nuage devant lui ; le corps se tasse un peu dans le nuage et oscille avec
 * le vent. Appelé à la fin de PlayerModel.setupAnim (mixin/PlayerModelMixin), pour tous les joueurs.
 */
public final class SoruRidePose {
	/** Descente de tout le corps dans le nuage (pixels du modèle). */
	static final float SINK = 4.0F;

	private SoruRidePose() {}

	public static void apply(HumanoidModel<?> m, AvatarRenderState state) {
		var level = Minecraft.getInstance().level;
		if (level == null) {
			return;
		}
		Entity e = level.getEntity(state.id);
		if (!(e instanceof Player p) || !SoruAbilities.riding(p)) {
			return;
		}
		float t = state.ageInTicks;
		float sway = Mth.sin(t * 0.16F), sway2 = Mth.sin(t * 0.23F + 1.3F);
		// buste penché en avant, tassé dans le nuage
		m.body.xRot = 0.62F + 0.04F * sway;
		m.body.yRot = 0.0F;
		m.body.zRot = 0.03F * sway2;
		m.body.y = 3.4F + SINK;
		m.body.z = 0.0F;
		m.head.y = 4.4F + SINK;
		m.head.z = -1.6F;
		// bras tendus vers le bas et l'avant : les mains tiennent le nuage, un peu écartées
		m.rightArm.y = 5.4F + SINK;
		m.leftArm.y = 5.4F + SINK;
		m.rightArm.z = -1.2F;
		m.leftArm.z = -1.2F;
		m.rightArm.xRot = -0.42F + 0.06F * sway;
		m.leftArm.xRot = -0.42F - 0.06F * sway;
		m.rightArm.yRot = 0.18F;
		m.leftArm.yRot = -0.18F;
		m.rightArm.zRot = 0.32F + 0.03F * sway2;
		m.leftArm.zRot = -0.32F + 0.03F * sway2;
		// accroupi : cuisses vers l'avant, genoux écartés (les pieds disparaissent dans le nuage)
		m.rightLeg.y = 11.6F + SINK;
		m.leftLeg.y = 11.6F + SINK;
		m.rightLeg.z = 3.6F;
		m.leftLeg.z = 3.6F;
		m.rightLeg.xRot = -1.35F;
		m.leftLeg.xRot = -1.35F;
		m.rightLeg.yRot = 0.3F;
		m.leftLeg.yRot = -0.3F;
		m.rightLeg.zRot = 0.08F;
		m.leftLeg.zRot = -0.08F;
	}
}
