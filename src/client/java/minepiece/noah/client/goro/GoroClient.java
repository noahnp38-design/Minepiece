package minepiece.noah.client.goro;

import minepiece.noah.ability.goro.GoroPose;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import org.joml.Vector3f;

/** Goro Goro no Mi, côté client : le corps qui devient foudre pendant le Sango (GoroBodyLayer) et le bras vu à la 1re personne. */
public final class GoroClient {
	private GoroClient() {}

	@SuppressWarnings({"rawtypes", "unchecked"})
	public static void init() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, entityRenderer, helper, context) -> {
			if (entityRenderer instanceof AvatarRenderer avatarRenderer) {
				helper.register(new GoroBodyLayer(avatarRenderer));
			}
		});
	}

	/** Part de chaque partie du joueur devenue foudre (voir GoroBodyLayer.conversion) ; null si rien. */
	public static float[] conversion(Player player, float partial) {
		Long v = player.getAttached(ModAttachments.GORO_POSE);
		if (v == null) {
			return null;
		}
		return GoroBodyLayer.conversion(GoroPose.poseOf(v), (float) (player.level().getGameTime() - GoroPose.startOf(v)) + partial);
	}

	// ------------------------------------------------------------------ 1re personne : bras droit tendu (repère de la vue)

	/** Pose d'un bras en 1re personne : épaule S et direction D (vers la main), repère de la vue, bras DROIT. */
	public record Arm(Vector3f s, Vector3f d) {}

	/** Pose vanilla au repos (même raccord que les autres animations en 1re personne du mod). */
	private static final Arm REST = arm(0.50F, -0.82F, -0.66F, 0.26F, 0.38F, -0.44F);
	/** Bras tendu vers la cible, poing devant la caméra un peu à droite du viseur. */
	private static final Arm FORWARD = arm(0.30F, -0.60F, -0.80F, -0.16F, 0.32F, -1.0F);

	private static Arm arm(float sx, float sy, float sz, float dx, float dy, float dz) {
		return new Arm(new Vector3f(sx, sy, sz), new Vector3f(dx, dy, dz).normalize());
	}

	/** Bras droit pendant le Sango (se tend, reste tendu, retombe) ; null = bras vanilla. */
	public static Arm firstPerson(Player player, float partial) {
		Long v = player.getAttached(ModAttachments.GORO_POSE);
		if (v == null) {
			return null;
		}
		int pose = GoroPose.poseOf(v);
		float t = (float) (player.level().getGameTime() - GoroPose.startOf(v)) + partial;
		float k = switch (pose) {
			case GoroPose.ARM_FORWARD -> Math.min(1.0F, t / 4.0F);
			case GoroPose.SANGO_BODY -> 1.0F;
			case GoroPose.SANGO_FADE_ARM, GoroPose.SANGO_FADE_BODY -> 1.0F - Math.min(1.0F, t / 4.0F);
			default -> -1.0F;
		};
		if (k <= 0.0F) {
			return null;
		}
		float f = k * k * (3.0F - 2.0F * k);
		// le bras chargé tremble légèrement
		float tr = 0.012F * f;
		Vector3f d = new Vector3f(REST.d()).lerp(FORWARD.d(), f).add(Mth.sin(t * 3.1F) * tr, Mth.cos(t * 2.7F) * tr, 0.0F).normalize();
		return new Arm(new Vector3f(REST.s()).lerp(FORWARD.s(), f), d);
	}
}
