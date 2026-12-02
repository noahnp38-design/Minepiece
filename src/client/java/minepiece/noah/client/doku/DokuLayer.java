package minepiece.noah.client.doku;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * Corps du joueur au Doku Doku no Mi, redessiné par-dessus sa peau :
 *  - Venom Demon : il devient du poison (pris dans le bas du démon), de la même couleur que le démon en plus brillant :
 *    rouge corail clair, presque opaque, en pleine lumière (il luit). Il apparaît avec le démon et disparaît quand il fond.
 *  - pendant les attaques en forme normale (Chloro Ball, Souffle, Hydra) : une teinte violette PARTIELLE (la peau et les
 *    habits transparaissent), éclairée comme le reste du monde ; elle s'efface après l'attaque.
 * Visible par tous, et sur les bras vus à la 1re personne (submitFirstPerson).
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public class DokuLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	/** Teintes du corps, copiées dans l'état de rendu (AvatarRendererMixin). */
	public record Tint(float demon, float violet) {}

	public static final RenderStateDataKey<Tint> KEY = RenderStateDataKey.create(() -> "minepiece doku poison body");
	private static final int FULL_BRIGHT = 0xF000F0;
	/** Venom Demon : poison du démon (rouge corail), plus clair : le corps luit. */
	private static final int TINT = 0xFF6A88;
	/** Part du poison par-dessus la peau (un peu de la peau transparaît). */
	private static final float COVER = 0.82F;
	/** Attaques : violet du poison, seulement à moitié par-dessus la peau. */
	private static final int VIOLET = 0x9A4CE6;
	private static final float VIOLET_COVER = 0.45F;

	public DokuLayer(AvatarRenderer renderer) {
		super(renderer);
	}

	public static Tint extract(Entity entity, float partial) {
		if (!(entity instanceof Player p) || !DokuFx.hasDoku(p)) {
			return null;
		}
		float g = DokuFx.poisonBody(p, partial), v = DokuFx.violetBody(p, partial);
		return g <= 0.01F && v <= 0.01F ? null : new Tint(g, v);
	}

	private static int color(float g) {
		return Math.min(255, (int) (g * COVER * 255.0F)) << 24 | TINT;
	}

	private static int violet(float v) {
		return Math.min(255, (int) (v * VIOLET_COVER * 255.0F)) << 24 | VIOLET;
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
		Tint t = state.getData(KEY);
		if (t == null || state.isInvisible) {
			return;
		}
		if (t.demon() > 0.01F) {
			collector.order(2).submitModel(this.getParentModel(), state, poseStack, RenderTypes.entityTranslucentEmissive(DokuMesh.WHITE), FULL_BRIGHT,
					OverlayTexture.NO_OVERLAY, color(t.demon()), null, state.outlineColor);
		} else {
			collector.order(2).submitModel(this.getParentModel(), state, poseStack, RenderTypes.entityTranslucent(DokuMesh.WHITE), light,
					OverlayTexture.NO_OVERLAY, violet(t.violet()), null, state.outlineColor);
		}
	}

	/** 1re personne : le bras affiché prend la même teinte (appelé à la fin du rendu d'une main). */
	public static void submitFirstPerson(PoseStack poseStack, SubmitNodeCollector collector, ModelPart arm, Identifier skin) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || !DokuFx.hasDoku(mc.player)) {
			return;
		}
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float g = DokuFx.poisonBody(mc.player, partial);
		if (g > 0.01F) {
			collector.order(2).submitModelPart(arm, poseStack, RenderTypes.entityTranslucentEmissive(DokuMesh.WHITE), FULL_BRIGHT, OverlayTexture.NO_OVERLAY, null,
					color(g));
			return;
		}
		float v = DokuFx.violetBody(mc.player, partial);
		if (v > 0.01F) {
			int light = mc.getEntityRenderDispatcher().getPackedLightCoords(mc.player, partial);
			collector.order(2).submitModelPart(arm, poseStack, RenderTypes.entityTranslucent(DokuMesh.WHITE), light, OverlayTexture.NO_OVERLAY, null, violet(v));
		}
	}
}
