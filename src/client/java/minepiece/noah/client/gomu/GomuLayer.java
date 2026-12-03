package minepiece.noah.client.gomu;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.MinePiece;
import minepiece.noah.ability.gomu.GomuAbilities;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * Peau du joueur au Gomu Gomu no Mi, redessinée par-dessus selon le Gear :
 *  - Gear Second : pendant le passage, les jambes rougissent d'abord (elles pompent le sang, plus vives à chaque pompe),
 *    puis tout le corps ; ensuite voile rose translucide qui pulse doucement (le sang pompé à toute vitesse) ;
 *  - Gear Fourth (Boundman) : bras et jambes rouge sombre presque noirs aux reflets rouges (Haki de l'Armement), motifs
 *    de flammes sur le torse (texture-masque textures/fx/gomu/boundman.png, transparente ailleurs : la peau reste visible).
 * Visible par tous, et sur les bras vus à la 1re personne (submitFirstPerson).
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public class GomuLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	static final Identifier BOUNDMAN = MinePiece.id("textures/fx/gomu/boundman.png");
	/** Masque des jambes (zones des jambes et du pantalon de la peau 64 x 64), le reste transparent. */
	static final Identifier LEGS = MinePiece.id("textures/fx/gomu/gear2_legs.png");
	private static final int FLUSH = 0xFF5A7A;

	public GomuLayer(AvatarRenderer renderer) {
		super(renderer);
	}

	private static int flush(float k) {
		return Math.min(255, (int) (k * 0.38F * 255.0F)) << 24 | FLUSH;
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
		GomuFx.View v = state.getData(GomuFx.KEY);
		if (v == null || state.isInvisible) {
			return;
		}
		float k = GomuFx.sm(v.gearT() / 8.0F);
		if (v.gear() == GomuAbilities.SECOND) {
			float t = v.gearT();
			if (t < GomuAbilities.G2_TRANSFORM) {
				// les jambes pompent : elles rougissent les premières, plus vives à chaque pompe
				float pump = GomuFx.secondPump(t);
				float legs = Math.min(1.0F, GomuFx.sm((t - GomuAbilities.G2_CROUCH) / 12.0F) * (0.8F + 0.5F * pump));
				int a = Math.min(255, (int) (legs * 0.55F * 255.0F));
				collector.order(2).submitModel(this.getParentModel(), state, poseStack, RenderTypes.entityTranslucent(LEGS), light,
						OverlayTexture.NO_OVERLAY, a << 24 | FLUSH, null, state.outlineColor);
				k = GomuFx.sm((t - 17.0F) / 12.0F);   // puis le reste du corps
			} else {
				k = 0.92F + 0.08F * Mth.sin(t * 0.25F);   // le sang bat dans tout le corps
			}
			collector.order(2).submitModel(this.getParentModel(), state, poseStack, RenderTypes.entityTranslucent(GomuFx.WHITE), light,
					OverlayTexture.NO_OVERLAY, flush(k), null, state.outlineColor);
		} else if (v.gear() == GomuAbilities.FOURTH) {
			int a = Math.min(255, (int) (k * 255.0F));
			collector.order(2).submitModel(this.getParentModel(), state, poseStack, RenderTypes.entityTranslucent(BOUNDMAN), light,
					OverlayTexture.NO_OVERLAY, a << 24 | 0xFFFFFF, null, state.outlineColor);
		}
	}

	/** 1re personne : le bras affiché prend la teinte du Gear (appelé à la fin du rendu d'une main). */
	public static void submitFirstPerson(PoseStack poseStack, SubmitNodeCollector collector, ModelPart arm) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		int gear = GomuFx.gear(mc.player);
		if (gear != GomuAbilities.SECOND && gear != GomuAbilities.FOURTH) {
			return;
		}
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float gt = GomuFx.gearTime(mc.player, partial);
		float k = gear == GomuAbilities.SECOND ? GomuFx.sm((gt - 17.0F) / 12.0F) : GomuFx.sm(gt / 8.0F);
		int light = mc.getEntityRenderDispatcher().getPackedLightCoords(mc.player, partial);
		if (gear == GomuAbilities.SECOND) {
			collector.order(2).submitModelPart(arm, poseStack, RenderTypes.entityTranslucent(GomuFx.WHITE), light, OverlayTexture.NO_OVERLAY, null, flush(k));
		} else {
			int a = Math.min(255, (int) (k * 255.0F));
			collector.order(2).submitModelPart(arm, poseStack, RenderTypes.entityTranslucent(BOUNDMAN), light, OverlayTexture.NO_OVERLAY, null,
					a << 24 | 0xFFFFFF);
		}
	}
}
