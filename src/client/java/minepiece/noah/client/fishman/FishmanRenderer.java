package minepiece.noah.client.fishman;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import minepiece.noah.client.render.GiraffeRenderData;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerProfile;
import minepiece.noah.data.Race;
import net.fabricmc.fabric.api.client.rendering.v1.ArmorRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.level.Level;

/**
 * Rendu des Hommes-Poissons (toutes espèces), appelé par RaceLayer pour la 3e personne et par AvatarRendererMixin pour
 * les bras à la 1re personne.
 *
 * Compatibilité avec les skins : un skin est une simple image, on ne devine JAMAIS ce qui est peau ou vêtement. La race
 * s'applique par zones fixes :
 * - tout le skin (tête, torse, bras, jambes, vêtements compris) est teinté de bleu : il est redessiné multiplié par
 *   SKIN_TINT (on ne peut pas isoler la peau, donc cheveux et vêtements prennent aussi la teinte) ;
 * - tête : visage du skin conservé ; branchies translucides posées sur les côtés (le relief s adapte à la
 *   couleur de peau en dessous) ;
 * - mains + avant-bras : couche raciale posée sur la couche de base du skin, SOUS la seconde couche (manches, gants
 *   dessinés dans la couche externe restent visibles par-dessus) ;
 * - torse, haut des bras, jambes : motifs et vêtements du skin conservés (bleutés) ; seuls les ailerons s y ajoutent.
 * Limites : les vêtements et cheveux sont bleutés comme la peau ; des cheveux longs ou une capuche sur les côtés de la tête portent aussi les branchies ;
 * des manches longues dessinées dans la couche de base sont recouvertes sur l avant-bras ; un casque cache les branchies.
 */
public final class FishmanRenderer {
	private final Map<FishmanSpecies, FishmanModel> wide = new EnumMap<>(FishmanSpecies.class);
	private final Map<FishmanSpecies, FishmanModel> slim = new EnumMap<>(FishmanSpecies.class);
	/** Teinte multipliée avec TOUT le skin du joueur : peau claire -> bleu-gris, peau foncée -> ardoise (comme les mains). */
	public static final int SKIN_TINT = 0xFF70B0FF;
	/** Modèles des bras à la 1re personne (rebâtis à chaque rechargement des ressources). */
	private static Map<FishmanSpecies, FishmanModel> firstWide = new EnumMap<>(FishmanSpecies.class);
	private static Map<FishmanSpecies, FishmanModel> firstSlim = new EnumMap<>(FishmanSpecies.class);

	public FishmanRenderer(EntityRendererProvider.Context context) {
		Map<FishmanSpecies, FishmanModel> fw = new EnumMap<>(FishmanSpecies.class);
		Map<FishmanSpecies, FishmanModel> fs = new EnumMap<>(FishmanSpecies.class);
		for (FishmanSpecies sp : FishmanSpecies.values()) {
			wide.put(sp, new FishmanModel(context.bakeLayer(sp.layer(false))));
			slim.put(sp, new FishmanModel(context.bakeLayer(sp.layer(true))));
			fw.put(sp, new FishmanModel(context.bakeLayer(sp.layer(false))));
			fs.put(sp, new FishmanModel(context.bakeLayer(sp.layer(true))));
		}
		firstWide = fw;
		firstSlim = fs;
	}

	public static void register() {
		FishmanModels.register();
	}

	// ------------------------------------------------------------------ état de rendu

	/**
	 * Remplit les données de rendu (après les transformations des fruits, qui peuvent cacher le corps ou la tête).
	 * Appelé pour tous les avatars (joueurs, mannequins).
	 */
	public static void extract(Avatar entity, AvatarRenderState state, Race race, float partial) {
		if (race != Race.FISHMAN) {
			state.setData(FishmanRenderData.SPECIES, null);
			state.setData(FishmanRenderData.GILLS, false);
			return;
		}
		state.setData(FishmanRenderData.SPECIES, FishmanSpecies.of(entity));
		GiraffeRenderData.View g = state.getData(GiraffeRenderData.VIEW);
		boolean giraffeHead = g != null && g.active() && !g.realInvisible() && g.wHybrid() > 0.4F;
		state.setData(FishmanRenderData.GILLS, !state.isInvisible && !giraffeHead);
		state.setData(FishmanRenderData.WATER, water(entity, partial));
	}

	private static final Map<Integer, float[]> WATER = new HashMap<>();
	private static Level waterLevel;

	/** Immersion lissée sur ~1/2 s (les branchies ne claquent pas en entrant / sortant de l'eau). */
	private static float water(Avatar e, float partial) {
		if (e.level() != waterLevel) {
			WATER.clear();
			waterLevel = e.level();
		}
		float now = e.level().getGameTime() + partial;
		float target = e.isInWater() ? 1.0F : 0.0F;
		float[] s = WATER.computeIfAbsent(e.getId(), k -> new float[] {target, now});
		float dt = Math.max(0.0F, Math.min(20.0F, now - s[1]));
		s[1] = now;
		float step = dt / 10.0F;
		s[0] = s[0] < target ? Math.min(target, s[0] + step) : Math.max(target, s[0] - step);
		if (WATER.size() > 256) {
			WATER.clear();
		}
		return s[0];
	}

	// ------------------------------------------------------------------ 3e personne

	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, PlayerModel parent) {
		FishmanSpecies sp = state.getData(FishmanRenderData.SPECIES);
		if (sp == null || state.isInvisible) {
			return;
		}
		boolean slimArms = state.skin != null && state.skin.model() == PlayerModelType.SLIM;
		FishmanModel model = (slimArms ? slim : wide).get(sp);
		boolean gills = Boolean.TRUE.equals(state.getData(FishmanRenderData.GILLS));
		minepiece.noah.client.phoenix.PhoenixView ph = state.getData(minepiece.noah.client.phoenix.PhoenixView.KEY);
		boolean arms = ph == null || ph.realInvisible || !ph.hideArms;
		boolean hands = state.getData(minepiece.noah.client.haki.HakiRenderData.BUSO_SKIN) == null;
		Float w = state.getData(FishmanRenderData.WATER);
		float water = w == null ? 0.0F : w;
		float swim = state.isVisuallySwimming ? state.swimAmount : 0.0F;

		ArmorRenderer.submitTransformCopyingModel(parent, state, model,
				new FishmanModel.State(state.ageInTicks, water, swim, gills, arms, hands, FishmanModel.Pass.BODY),
				true, collector.order(1), poseStack, RenderTypes.entityCutout(sp.texture()), light,
				LivingEntityRenderer.getOverlayCoords(state, 0.0F), state.outlineColor);

		// peau bleutée : tout le joueur (tête, torse, bras, jambes, couche externe comprise) redessiné par-dessus avec son
		// propre skin multiplié par SKIN_TINT ; les parties cachées par une transformation (bras du Phénix, tête de girafe)
		// restent cachées, et le skin durci du Haki de l Armement est utilisé s il est actif.
		if (state.skin != null) {
			Identifier buso = state.getData(minepiece.noah.client.haki.HakiRenderData.BUSO_SKIN);
			collector.order(0).submitModel(parent, state, poseStack,
					RenderTypes.armorCutoutNoCull(buso != null ? buso : state.skin.body().texturePath()), light,
					LivingEntityRenderer.getOverlayCoords(state, 0.0F), SKIN_TINT, null, state.outlineColor);
		}
		// branchies : translucides, par-dessus la tête du skin
		if (gills) {
			ArmorRenderer.submitTransformCopyingModel(parent, state, model,
					new FishmanModel.State(state.ageInTicks, water, swim, true, arms, hands, FishmanModel.Pass.GILLS),
					true, collector.order(2), poseStack, RenderTypes.entityTranslucent(sp.texture()), light,
					LivingEntityRenderer.getOverlayCoords(state, 0.0F), state.outlineColor);
		}
	}

	// ------------------------------------------------------------------ 1re personne

	/**
	 * Bras affiché à l écran : le bras vanilla (et sa manche) redessiné bleuté, puis la main et l avant-bras raciaux par-dessus
	 * (même pose que le bras vanilla). skin : skin passé au rendu vanilla de la main.
	 */
	public static void submitFirstPerson(PoseStack poseStack, SubmitNodeCollector collector, int light, ModelPart arm, boolean right,
			Identifier skin) {
		Minecraft mc = Minecraft.getInstance();
		AbstractClientPlayer player = mc.player;
		if (player == null || !arm.visible) {
			return;
		}
		PlayerProfile profile = player.getAttached(ModAttachments.PROFILE);
		if (profile == null || profile.race() != Race.FISHMAN) {
			return;
		}
		FishmanSpecies sp = FishmanSpecies.of(player);
		boolean slimArms = player.getSkin().model() == PlayerModelType.SLIM;
		FishmanModel model = (slimArms ? firstSlim : firstWide).get(sp);
		if (model == null) {
			return;
		}
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		if (skin != null) {
			collector.order(1).submitModelPart(arm, poseStack,
					RenderTypes.armorCutoutNoCull(minepiece.noah.client.haki.buso.BusoVisual.firstPersonSkin(skin)), light,
					OverlayTexture.NO_OVERLAY, null, SKIN_TINT, 0);
		}
		boolean hands = minepiece.noah.client.haki.buso.BusoVisual.coverage(player, partial) <= 0.0F;
		float age = player.tickCount + partial;
		model.setupAnim(new FishmanModel.State(age, player.isInWater() ? 1.0F : 0.0F, 0.0F, false, true, hands,
				FishmanModel.Pass.BODY));
		ModelPart part = right ? model.rightArm() : model.leftArm();
		part.loadPose(arm.storePose());
		collector.order(2).submitModelPart(part, poseStack, RenderTypes.entityCutout(sp.texture()), light,
				OverlayTexture.NO_OVERLAY, null);
	}
}
