package minepiece.noah.client.dial;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.client.gura.GuraMesh;
import minepiece.noah.dial.AirBladeEntity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Lame d'air de l'Axe Dial : un croissant d'air tranchant en 3D (vraie entité, collisions côté serveur), incliné et
 * bombé vers l'avant et le haut ; cœur blanc, bords bleutés, sillage d'air qui s'efface derrière.
 */
public class AirBladeRenderer extends EntityRenderer<AirBladeEntity, AirBladeRenderer.State> {
	public static class State extends EntityRenderState {
		public Vec3 dir = new Vec3(0, 0, 1);
		public float age;
	}

	public AirBladeRenderer(EntityRendererProvider.Context ctx) {
		super(ctx);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(AirBladeEntity e, State s, float partial) {
		super.extractRenderState(e, s, partial);
		Vec3 v = e.getDeltaMovement();
		s.dir = v.lengthSqr() > 1.0E-6 ? v.normalize() : e.getLookAngle();
		s.age = e.tickCount + partial;
	}

	@Override
	public void submit(State s, PoseStack ps, SubmitNodeCollector col, CameraRenderState cam) {
		Vector3f d = new Vector3f((float) s.dir.x, (float) s.dir.y, (float) s.dir.z);
		Vector3f side = new Vector3f(d).cross(0, 1, 0);
		if (side.lengthSquared() < 1.0E-4F) {
			side.set(1, 0, 0);
		}
		side.normalize();
		Vector3f up = new Vector3f(side).cross(d).normalize();
		// coupe en biais (environ 28°) : le croissant se lit aussi bien de face que de côté
		float tilt = 0.49F, ct = Mth.cos(tilt), st = Mth.sin(tilt);
		Vector3f side0 = new Vector3f(side);
		side.mul(ct).add(new Vector3f(up).mul(st)).normalize();
		up.mul(ct).sub(side0.mul(st)).normalize();
		// le croissant se bombe vers l'avant ET vers le haut : courbe lisible de dos comme de côté
		Vector3f bulge = new Vector3f(d).mul(0.55F).add(new Vector3f(up).mul(0.85F)).normalize();
		float grow = Mth.clamp(s.age / 3.0F, 0.3F, 1.0F);
		float span = 1.25F * grow;
		int seg = 16;
		ps.pushPose();
		ps.translate(0.0F, 0.25F, 0.0F);
		// croissant : arc (côté, bombé vers l'avant et le haut), plus épais au centre. Tubes à section carrée (GuraMesh.beam),
		// visibles sous tous les angles ; un seul type translucide, cœur d'abord : il écrit la profondeur, les gaines plus
		// larges dessinées ensuite passent devant et le voilent sans le cacher. Pleine lumière : lisible de jour comme de nuit.
		col.submitCustomGeometry(ps, RenderTypes.entityTranslucent(GuraMesh.GLOW), (pose, vc) -> {
			for (int layer = 0; layer < 3; layer++) {
				float w = layer == 0 ? 0.16F : layer == 1 ? 0.3F : 0.52F;
				int color = layer == 0 ? GuraMesh.argb(0.9F, 0xF6FCFF) : layer == 1 ? GuraMesh.argb(0.45F, 0xD6F0FF) : GuraMesh.argb(0.2F, 0xB8E0FF);
				for (int i = 0; i < seg; i++) {
					float a0 = -1.0F + 2.0F * i / seg, a1 = -1.0F + 2.0F * (i + 1) / seg;
					Vector3f p0 = arc(a0, span, side, bulge), p1 = arc(a1, span, side, bulge);
					float t0 = 1.0F - a0 * a0, t1 = 1.0F - a1 * a1;
					GuraMesh.beam(vc, pose, p0, p1, w * (0.2F + 0.8F * t0), w * (0.2F + 0.8F * t1), color, color);
				}
			}
			// sillage : traits fins qui traînent derrière
			for (int i = 0; i < 6; i++) {
				float a = -0.8F + 1.6F * i / 5.0F;
				Vector3f p0 = arc(a, span, side, bulge);
				Vector3f p1 = new Vector3f(p0).sub(new Vector3f(d).mul(1.2F + 0.4F * (1 - a * a)));
				GuraMesh.beam(vc, pose, p0, p1, 0.04F, 0.0F, GuraMesh.argb(0.6F, 0xE6F8FF), GuraMesh.argb(0.0F, 0xE6F8FF));
			}
		});
		ps.popPose();
		super.submit(s, ps, col, cam);
	}

	private static Vector3f arc(float a, float span, Vector3f side, Vector3f bulge) {
		return new Vector3f(side).mul(a * span).add(new Vector3f(bulge).mul(0.6F * (1.0F - a * a)));
	}
}
