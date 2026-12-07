package minepiece.noah.client.galaxy;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.ability.galaxy.GalaxyTimeline;
import minepiece.noah.client.gura.GuraMesh;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Galaxy Impact à la 1re personne : pose du bras principal (repère de la vue : épaule s, direction épaule -> main d, comme
 * les autres fruits) et énergie autour du poing.
 */
public final class GalaxyFirstPerson {
	public record Arm(Vector3f s, Vector3f d) {}

	private static final Arm REST = arm(0.50F, -0.82F, -0.66F, 0.26F, 0.38F, -0.44F);
	/** Poing levé, armé au-dessus de l'épaule (on le voit en haut à droite, crépitant). */
	private static final Arm RAISE = arm(0.48F, -0.66F, -0.62F, 0.12F, 1.0F, -0.55F);
	private static final Arm COCKED = arm(0.46F, -0.60F, -0.58F, 0.05F, 1.0F, -0.28F);
	/**
	 * Coup vers le sol devant soi. Le bras part du coin bas droit vers le centre (et non droit devant, sinon on ne voit que
	 * la manche : le poing est caché derrière, dans l'axe du regard).
	 */
	private static final Arm STRIKE = arm(0.40F, -0.70F, -0.55F, -0.28F, 0.45F, -0.60F);
	/** Poing planté : bien visible sous le viseur, bras venant du coin bas droit. */
	private static final Arm PLANTED = arm(0.42F, -0.78F, -0.50F, -0.34F, 0.38F, -0.45F);

	private record Key(float t, Arm a) {}

	/** Clés sur GalaxyTimeline : levé à la propulsion, armé pendant la concentration, frappe, tendu vers le sol, repos. */
	private static final Key[] KEYS = {
			new Key(0, REST), new Key(GalaxyTimeline.LAUNCH, RAISE), new Key(GalaxyTimeline.APEX, RAISE),
			new Key(GalaxyTimeline.CONCENTRATE, COCKED), new Key(GalaxyTimeline.STRIKE, COCKED),
			new Key(GalaxyTimeline.RELEASE, STRIKE), new Key(GalaxyTimeline.IMPACT, PLANTED),
			new Key(GalaxyTimeline.DESCENT, PLANTED), new Key(GalaxyTimeline.DESCENT + 6, REST),
			new Key(GalaxyTimeline.LENGTH, REST)};

	private GalaxyFirstPerson() {}

	private static Arm arm(float sx, float sy, float sz, float dx, float dy, float dz) {
		return new Arm(new Vector3f(sx, sy, sz), new Vector3f(dx, dy, dz).normalize());
	}

	public static Arm pose(float t) {
		Arm res = KEYS[KEYS.length - 1].a();
		for (int i = 0; i + 1 < KEYS.length; i++) {
			if (t <= KEYS[i + 1].t()) {
				float f = (t - KEYS[i].t()) / Math.max(0.001F, KEYS[i + 1].t() - KEYS[i].t());
				f = Mth.clamp(f, 0.0F, 1.0F);
				f = f * f * (3.0F - 2.0F * f);
				Arm a = KEYS[i].a(), b = KEYS[i + 1].a();
				res = new Arm(new Vector3f(a.s()).lerp(b.s(), f), new Vector3f(a.d()).lerp(b.d(), f).normalize());
				break;
			}
		}
		// tremblement de la charge (le Haki des Rois déborde)
		float tr = t < GalaxyTimeline.STRIKE
				? 0.025F * GalaxyTimeline.progress(t, GalaxyTimeline.APEX, GalaxyTimeline.PEAK) + (t >= GalaxyTimeline.PEAK ? 0.02F : 0.0F)
				: 0.0F;
		Vector3f d = new Vector3f(res.d()).add(Mth.sin(t * 2.9F) * tr, Mth.cos(t * 3.3F) * tr, 0.0F);
		return new Arm(res.s(), d.normalize());
	}

	/** Énergie autour du poing (repère du bras, déjà posé : le poing est au bout du bras, en (-6, 12, 0) / 16). */
	public static void fistGlow(PoseStack poseStack, SubmitNodeCollector collector, float t, boolean right) {
		if (t >= GalaxyTimeline.IMPACT + 3) {
			return;
		}
		float charge = GalaxyTimeline.progress(t, GalaxyTimeline.APEX, GalaxyTimeline.PEAK);
		float pulse = 1.0F + 0.2F * Mth.sin(t * 2.3F);
		float size = (0.06F + 0.1F * charge) * pulse;
		Vector3f c = new Vector3f((right ? -6.0F : 6.0F) / 16.0F, 12.5F / 16.0F, 0.0F);
		Quaternionf view = new Quaternionf();
		collector.submitCustomGeometry(poseStack, GuraMesh.glowType(GalaxyFx.ORB), (pose, vc) -> {
			GuraMesh.billboard(vc, pose, c, size * 2.0F, GuraMesh.argb(0.55F * charge, 0x080508), view, 0.0F);
			GuraMesh.billboard(vc, pose, c, size * 1.2F, GuraMesh.argb(0.8F, 0xFF142D), view, 0.0F);
			GuraMesh.billboard(vc, pose, c, size * 0.5F, GuraMesh.argb(0.9F, 0xFF5151), view, 0.0F);
		});
	}
}
