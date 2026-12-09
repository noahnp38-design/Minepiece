package minepiece.noah.client.dial;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.dial.DialBlocks;
import minepiece.noah.dial.DialType;
import minepiece.noah.dial.Dials;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/**
 * Lamp Dial posé : le vrai modèle du Dial, l'ouverture vers le haut, avec sa lueur jaune chaude selon l'intensité
 * (éteint, faible, forte, vide). La lumière elle-même vient du bloc (niveau de lumière du LampBlock).
 */
public class LampRenderer implements BlockEntityRenderer<DialBlocks.LampBlockEntity, LampRenderer.State> {
	public static class State extends BlockEntityRenderState {
		public ItemStack stack = ItemStack.EMPTY;
		public DialSpecialRenderer.Arg arg;
	}

	public LampRenderer(BlockEntityRendererProvider.Context ctx) {
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(DialBlocks.LampBlockEntity be, State s, float partial, Vec3 cam, ModelFeatureRenderer.CrumblingOverlay crumbling) {
		BlockEntityRenderer.super.extractRenderState(be, s, partial, cam, crumbling);
		s.stack = be.stack();
		s.arg = DialSpecialRenderer.argument(s.stack);
	}

	@Override
	public void submit(State s, PoseStack ps, SubmitNodeCollector col, CameraRenderState cam) {
		if (s.stack.isEmpty() || Dials.type(s.stack) != DialType.LAMP) {
			return;
		}
		ps.pushPose();
		ps.translate(0.5F, 0.0F, 0.5F);
		ps.scale(0.62F, 0.62F, 0.62F);
		ps.translate(0.0F, 0.2F, 0.0F);
		ps.rotate(new Quaternionf().rotationX((float) Math.PI / 2.0F));
		ps.translate(-0.5F, -0.5F, -0.5F);
		DialSpecialRenderer.submitDial(DialType.LAMP, s.arg, ps, col, s.lightCoords, OverlayTexture.NO_OVERLAY);
		ps.popPose();
	}
}
