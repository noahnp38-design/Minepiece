package minepiece.noah.client.mixin;

import minepiece.noah.ability.giraffe.GiraffeAnim;
import minepiece.noah.ability.giraffe.GiraffeState;
import minepiece.noah.client.render.GiraffeRenderData;
import minepiece.noah.client.render.RaceRenderData;
import minepiece.noah.client.render.WingAnimator;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerProfile;
import minepiece.noah.data.Race;
import net.minecraft.client.entity.ClientAvatarEntity;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Copie la race du joueur (synchronisée par le serveur) dans son état de rendu. */
@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererMixin<AvatarlikeEntity extends Avatar & ClientAvatarEntity> {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At("RETURN"))
	private void minepiece$extractRace(AvatarlikeEntity entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
		PlayerProfile profile = entity.getAttached(ModAttachments.PROFILE);
		// menu de création de personnage : la race choisie à l'écran remplace celle du profil le temps de l'aperçu
		Race race = minepiece.noah.client.RacePreview.raceFor(entity, profile == null ? Race.HUMAN : profile.race());
		state.setData(RaceRenderData.RACE, race);
		state.setData(RaceRenderData.RAISE_HAND, Boolean.TRUE.equals(entity.getAttached(ModAttachments.RAISE_HAND)));
		// Clash entre fruits : bras tendus vers l attaque, effort, recul (état reçu du serveur)
		state.setData(minepiece.noah.client.clash.ClashPose.KEY, minepiece.noah.client.clash.ClashPose.of(entity.getId(), partialTicks));
		boolean ishiRealInvisible = state.isInvisible;

		state.setData(RaceRenderData.ICE_ARM, minepiece.noah.client.render.IceArmLayer.progress(entity, partialTicks));

		// Zushi Zushi no Mi : sur la Plateforme gravitationnelle, le joueur est techniquement "monté" sur la roche (mouvement
		// parfaitement synchronisé) mais il est dessiné DEBOUT, pas assis.
		if (Boolean.TRUE.equals(entity.getAttached(ModAttachments.GRAVITY_RIDE))) {
			state.isPassenger = false;
		}

		extractGiraffe(entity, state, partialTicks);
		// Tori Tori no Mi, modèle Phénix : poses des modèles .bbmodel, orientation en vol, phénix complet qui remplace le corps
		minepiece.noah.client.phoenix.PhoenixView phoenix = minepiece.noah.client.phoenix.PhoenixView.of(entity, partialTicks, state.isInvisible,
				state.walkAnimationPos, state.walkAnimationSpeed, entity.isSprinting());
		state.setData(minepiece.noah.client.phoenix.PhoenixView.KEY, phoenix);
		if (phoenix != null && phoenix.hidePlayer && !phoenix.realInvisible) {
			state.isInvisible = true;
			state.isInvisibleToPlayer = true;    // vrai = aucun fantôme translucide du corps humain
		}
		// en vol, le corps s aligne sur la direction du regard (un oiseau ne vole pas de travers)
		if (phoenix != null && phoenix.flight != 0) {
			float yaw = net.minecraft.util.Mth.rotLerp(partialTicks, entity.yRotO, entity.getYRot());
			state.bodyRot = yaw;
			state.yRot = 0.0F;
		}

		// Haki : skin durci de l'Armement (poings et avant-bras), arcs des Rois, yeux de l'Observation, pose animée
		state.setData(minepiece.noah.client.haki.HakiRenderData.BUSO_SKIN,
				minepiece.noah.client.haki.buso.BusoVisual.texture(entity, state.skin, partialTicks));
		// Yami Yami no Mi : bras droit changé en ténèbres (coup de poing du Kurouzu), prioritaire sur le Haki
		state.setData(RaceRenderData.YAMI_SKIN, minepiece.noah.client.yami.YamiArmVisual.texture(entity, state.skin, partialTicks));
		Integer hakiFlags = entity.getAttached(ModAttachments.HAKI_FLAGS);
		int hf = hakiFlags == null ? 0 : hakiFlags;
		state.setData(minepiece.noah.client.haki.HakiRenderData.KING_FRAME, minepiece.noah.client.haki.HakiLayer.kingFrame(entity));
		Long hakiPose = entity.getAttached(ModAttachments.HAKI_POSE);
		int pose = 0;
		float poseTime = 0.0F;
		if (hakiPose != null) {
			pose = (int) (hakiPose & 31L);
			poseTime = (float) (entity.level().getGameTime() - (hakiPose >> 5)) + partialTicks;
		}
		state.setData(minepiece.noah.client.haki.HakiRenderData.POSE, pose);
		state.setData(minepiece.noah.client.haki.HakiRenderData.POSE_TIME, poseTime);
		boolean obsFocus = (pose & 15) == minepiece.noah.haki.HakiPose.OBS_FOCUS && poseTime > 6.0F && poseTime < 36.0F;
		state.setData(minepiece.noah.client.haki.HakiRenderData.EYES, (hf & 2) != 0 || obsFocus);   // yeux rouges tant que l'Observation est active (+ ObsEyesFx)

		// Goro Goro no Mi : pose animée (synchronisée par le serveur, avancement calculé depuis le temps de jeu)
		Long goro = entity.getAttached(ModAttachments.GORO_POSE);
		if (goro == null) {
			state.setData(RaceRenderData.GORO_POSE, 0);
		} else {
			state.setData(RaceRenderData.GORO_POSE, minepiece.noah.ability.goro.GoroPose.poseOf(goro));
			state.setData(RaceRenderData.GORO_TIME, (float) (entity.level().getGameTime() - minepiece.noah.ability.goro.GoroPose.startOf(goro)) + partialTicks);
		}

		// Moku Moku no Mi : pose animée (synchronisée par le serveur, avancement calculé depuis le temps de jeu)
		Long moku = entity.getAttached(ModAttachments.MOKU_POSE);
		int mokuPose = moku == null ? 0 : (int) (moku & 7L);
		float mokuTime = moku == null ? -1.0F : (float) (entity.level().getGameTime() - (moku >> 3)) + partialTicks;
		state.setData(RaceRenderData.MOKU_POSE, mokuPose);
		if (moku != null) {
			state.setData(RaceRenderData.MOKU_TIME, mokuTime);
		}
		// Yami Yami no Mi : pose animée (main gauche du Kurouzu, coup de poing)
		Long yami = entity.getAttached(ModAttachments.YAMI_POSE);
		state.setData(RaceRenderData.YAMI_POSE, yami == null ? 0 : minepiece.noah.ability.yami.YamiPose.poseOf(yami));
		if (yami != null) {
			float yamiT = (float) (entity.level().getGameTime() - minepiece.noah.ability.yami.YamiPose.startOf(yami)) + partialTicks;
			state.setData(RaceRenderData.YAMI_TIME, yamiT);
			if (minepiece.noah.client.yami.YamiAnim.blackHoleCrouch(minepiece.noah.ability.yami.YamiPose.poseOf(yami), yamiT)) {
				state.isCrouching = true;   // Black Hole : accroupi, la paume au sol
			}
		}
		// effet Logia : parties du corps changées en fumée (coup traversé, bras ou jambes devenus fumée)
		Long logia = entity.getAttached(ModAttachments.MOKU_LOGIA);
		state.setData(RaceRenderData.MOKU_HIDE, minepiece.noah.client.moku.MokuAnim.hideMask(mokuPose, mokuTime,
				logia == null ? 0 : (int) (logia & 3L),
				logia == null ? -1.0F : (float) (entity.level().getGameTime() - (logia >> 2)) + partialTicks));
		// Mochi Mochi no Mi : un coup traverse le corps -> la partie touchée (tête, torse, bras, jambe) est redessinée avec sa
		// peau, percée là où le coup passe, le bord du trou en mochi (MochiLayer)
		float[] mochiHoles = minepiece.noah.client.mochi.MochiLayer.active(entity.getAttached(ModAttachments.MOCHI_HOLE), entity.level().getGameTime(),
				partialTicks, minepiece.noah.client.mochi.MochiFx.hidesArm(entity.getId(), partialTicks));
		state.setData(minepiece.noah.client.mochi.MochiLayer.HOLES, mochiHoles);
		if (mochiHoles != null) {
			Integer hide = state.getData(RaceRenderData.MOKU_HIDE);
			state.setData(RaceRenderData.MOKU_HIDE, (hide == null ? 0 : hide) | minepiece.noah.client.mochi.MochiLayer.hideMask(mochiHoles));
		}
		// Mochi Mochi no Mi : pose des techniques (coup de poing, bras vers le sol, rotation de Buzz Cut, fusillade)
		state.setData(minepiece.noah.client.mochi.MochiAnim.KEY, minepiece.noah.client.mochi.MochiAnim.extract(entity, state, partialTicks));
		// Hie Hie no Mi : un coup traverse le corps de glace -> la partie touchée éclate en morceaux qui se ressoudent
		// (HieLayer) ; pose des techniques (lances, Ice Time, accroupi main au sol pour l'Ice Age)
		float[] hieShatter = minepiece.noah.client.hie.HieLayer.active(entity.getAttached(ModAttachments.HIE_SHATTER), entity.level().getGameTime(),
				partialTicks);
		state.setData(minepiece.noah.client.hie.HieLayer.SHATTER, hieShatter);
		if (hieShatter != null) {
			Integer hide = state.getData(RaceRenderData.MOKU_HIDE);
			state.setData(RaceRenderData.MOKU_HIDE, (hide == null ? 0 : hide) | minepiece.noah.client.hie.HieLayer.hideMask(hieShatter));
		}
		// Mera Mera no Mi / Goro Goro no Mi / Moku Moku no Mi : un coup traverse le corps -> la partie touchée devient
		// flammes, éclairs bleu-blanc ou fumée, puis se reforme (LogiaBodyLayer) ; pas sur une partie déjà cachée par une
		// technique (bras de fumée du White Blow...)
		// Goro Goro no Mi : pendant le Sango, le bras puis tout le corps deviennent foudre (GoroBodyLayer)
		float[] goroBody = minepiece.noah.client.goro.GoroBodyLayer.conversion(state.getData(RaceRenderData.GORO_POSE), state.getData(RaceRenderData.GORO_TIME));
		state.setData(minepiece.noah.client.goro.GoroBodyLayer.KEY, goroBody);
		if (goroBody != null) {
			Integer hide = state.getData(RaceRenderData.MOKU_HIDE);
			state.setData(RaceRenderData.MOKU_HIDE, (hide == null ? 0 : hide) | minepiece.noah.client.goro.GoroBodyLayer.hideMask(goroBody));
		}
		Integer hiddenBefore = state.getData(RaceRenderData.MOKU_HIDE);
		float[] logiaBody = minepiece.noah.client.logia.LogiaBodyLayer.without(minepiece.noah.client.logia.LogiaBodyLayer.active(
				entity.getAttached(ModAttachments.LOGIA_BODY), entity.level().getGameTime(), partialTicks), hiddenBefore == null ? 0 : hiddenBefore);
		state.setData(minepiece.noah.client.logia.LogiaBodyLayer.OPEN, logiaBody);
		if (logiaBody != null) {
			Integer hide = state.getData(RaceRenderData.MOKU_HIDE);
			state.setData(RaceRenderData.MOKU_HIDE, (hide == null ? 0 : hide) | minepiece.noah.client.logia.LogiaBodyLayer.hideMask(logiaBody));
		}
		state.setData(minepiece.noah.client.hie.HieAnim.KEY,minepiece.noah.client.hie.HieAnim.extract(entity, state, partialTicks));
		// Bomu Bomu no Mi : pose des techniques (poses, penché, tremblement, fissures incandescentes : BomuLayer)
		state.setData(minepiece.noah.client.bomu.BomuAnim.KEY, minepiece.noah.client.bomu.BomuAnim.extract(entity, state, partialTicks));
		// Supa Supa no Mi : pose des techniques et bras-lames (SupaLayer)
		state.setData(minepiece.noah.client.supa.SupaAnim.KEY, minepiece.noah.client.supa.SupaAnim.extract(entity, state, partialTicks));

		// Ishi Ishi no Mi : bras de pierre, Titan de pierre (le titan remplace le corps du joueur, comme la girafe)
		minepiece.noah.client.ishi.IshiView ishi = minepiece.noah.client.ishi.IshiView.of(entity, partialTicks, ishiRealInvisible);
		state.setData(minepiece.noah.client.ishi.IshiView.KEY, ishi);
		if (ishi != null && ishi.titanVisible() && !ishiRealInvisible) {
			state.isInvisible = true;
			state.isInvisibleToPlayer = true;    // vrai = aucun fantôme translucide du corps humain
		}

		// Bara Bara no Mi : corps morcelé (technique synchronisée par le serveur)
		minepiece.noah.ability.bara.BaraState bara = entity.getAttached(ModAttachments.BARA);
		state.setData(minepiece.noah.client.bara.BaraAnim.KEY, bara == null ? null
				: minepiece.noah.client.bara.BaraAnim.view(entity, bara, partialTicks, state.bodyRot));

		// Gura Gura no Mi : animation de la technique en cours (pose, sphères de vibrations)
		state.setData(minepiece.noah.client.gura.GuraAnim.KEY, minepiece.noah.client.gura.GuraAnim.of(entity, partialTicks));
		// Mera Mera no Mi : pose et flammes des techniques (Higan, Hibashira, Hiken, Entei)
		state.setData(minepiece.noah.client.mera.MeraAnim.KEY, minepiece.noah.client.mera.MeraAnim.of(entity, partialTicks));
		// Doku Doku no Mi : pendant le Venom Demon, le corps du joueur devient du poison brillant (DokuLayer)
		state.setData(minepiece.noah.client.doku.DokuLayer.KEY, minepiece.noah.client.doku.DokuLayer.extract(entity, partialTicks));
		// Buki Buki no Mi : armes (jambe-revolver, Gatling, épée, missile) ; corps face au regard ; missile = corps caché
		minepiece.noah.client.buki.BukiFx.extract(entity, state, partialTicks);
		// Gomu Gomu no Mi : technique (bras étirés cachés, corps face au regard) et Gear (pose, peau rougie, Boundman)
		minepiece.noah.client.gomu.GomuFx.extract(entity, state, partialTicks);
		// Gear 5 : corps élastique (ressorts, sol déformé sous les pieds, éveil, techniques)
		state.setData(minepiece.noah.client.gomu.gear5.Gear5Body.KEY, minepiece.noah.client.gomu.gear5.Gear5Body.view(entity, state, partialTicks));

		// Hommes-Poissons : tête de l espèce à la place de celle du joueur, branchies (après les transformations des fruits)
		minepiece.noah.client.fishman.FishmanRenderer.extract(entity, state, race, partialTicks);

		// Races à ailes (Skypiéen, Lunarien) : battement calculé depuis le mouvement visible (en l'air, à la course, au repos),
		// donc identique pour tous les joueurs. Les ailes ne permettent pas de voler.
		if (race.hasWings()) {
			boolean airborne = !entity.onGround() && !entity.isInWater() && !entity.isPassenger();
			double dx = entity.getX() - entity.xo;
			double dy = entity.getY() - entity.yo;
			double dz = entity.getZ() - entity.zo;
			float speed = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
			state.setData(RaceRenderData.WING,
					WingAnimator.update(entity, race, state.ageInTicks, airborne, speed));
		}
		// Lunarien : flamme dorsale allumée ou éteinte (état synchronisé par le serveur ; allumée dans l'aperçu du menu)
		boolean previewing = minepiece.noah.client.RacePreview.raceFor(entity, null) != null;
		boolean flameOut = !previewing && Boolean.TRUE.equals(entity.getAttached(ModAttachments.LUNARIAN_FLAME_OUT));
		state.setData(RaceRenderData.FLAME_LIT, race == Race.LUNARIAN && !flameOut);
	}

	/**
	 * Ushi Ushi no Mi : poids visuels des formes, avancement de la transformation et de l'attaque en cours, calculés depuis le
	 * temps de jeu (donc identiques pour tous les joueurs). La girafe complète remplace le corps : on marque alors le joueur
	 * "invisible" pour le rendu vanille (corps, armure, objets, cape disparaissent) ; la vraie invisibilité est conservée à part.
	 */
	/** Pheasant Beak : glace sur le bras droit en vue à la première personne (gel puis dégel). */
	@Inject(method = "renderRightHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;Z)V",
			at = @At("TAIL"))
	private void minepiece$iceFirstPerson(com.mojang.blaze3d.vertex.PoseStack poseStack,
			net.minecraft.client.renderer.SubmitNodeCollector collector, int light, net.minecraft.resources.Identifier skin,
			boolean sleeve, CallbackInfo ci) {
		net.minecraft.client.player.LocalPlayer player = net.minecraft.client.Minecraft.getInstance().player;
		if (player == null) {
			return;
		}
		float progress = minepiece.noah.client.render.IceArmLayer.progress(player,
				net.minecraft.client.Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false));
		if (progress < 0.0F) {
			return;
		}
		net.minecraft.client.model.player.PlayerModel model =
				(net.minecraft.client.model.player.PlayerModel) ((AvatarRenderer<?>) (Object) this).getModel();
		minepiece.noah.client.render.IceArmLayer.submitFirstPerson(poseStack, collector, model.rightArm, progress);
	}

	/**
	 * Haki de l'Armement : le corps est dessiné avec le skin durci (mêmes cubes, mêmes UV : les poings et avant-bras noirs
	 * suivent exactement les animations, pour tous les joueurs).
	 */
	@Inject(method = "getTextureLocation(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)Lnet/minecraft/resources/Identifier;",
			at = @At("RETURN"), cancellable = true)
	private void minepiece$busoSkin(AvatarRenderState state, org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<net.minecraft.resources.Identifier> cir) {
		net.minecraft.resources.Identifier yami = state.getData(RaceRenderData.YAMI_SKIN);
		if (yami != null) {
			cir.setReturnValue(yami);
			return;
		}
		net.minecraft.resources.Identifier buso = state.getData(minepiece.noah.client.haki.HakiRenderData.BUSO_SKIN);
		if (buso != null) {
			cir.setReturnValue(buso);
		}
	}

	/** Haki de l'Armement, 1re personne : les bras du joueur local sont dessinés avec son skin durci. */
	@org.spongepowered.asm.mixin.injection.ModifyVariable(method = "renderHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;Lnet/minecraft/client/model/geom/ModelPart;Z)V",
			at = @At("HEAD"), argsOnly = true)
	private net.minecraft.resources.Identifier minepiece$busoHandSkin(net.minecraft.resources.Identifier skin) {
		// Yami Yami no Mi : bras droit en ténèbres (prioritaire sur le Haki de l'Armement)
		net.minecraft.resources.Identifier yami = minepiece.noah.client.yami.YamiArmVisual.firstPersonSkin(skin);
		if (yami != skin) {
			return yami;
		}
		return minepiece.noah.client.haki.buso.BusoVisual.firstPersonSkin(skin);
	}

	/** Haki : Koka et arcs des Rois sur les bras vus à la 1re personne. */
	@Inject(method = "renderRightHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;Z)V",
			at = @At("TAIL"))
	private void minepiece$hakiRightHand(com.mojang.blaze3d.vertex.PoseStack poseStack,
			net.minecraft.client.renderer.SubmitNodeCollector collector, int light, net.minecraft.resources.Identifier skin,
			boolean sleeve, CallbackInfo ci) {
		minepiece$hakiHand(poseStack, collector, light, true);
	}

	/** Gura Gura no Mi : sphère de vibrations autour du poing vu à la 1re personne. */
	@Inject(method = "renderRightHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;Z)V",
			at = @At("TAIL"))
	private void minepiece$guraRightHand(com.mojang.blaze3d.vertex.PoseStack poseStack,
			net.minecraft.client.renderer.SubmitNodeCollector collector, int light, net.minecraft.resources.Identifier skin,
			boolean sleeve, CallbackInfo ci) {
		net.minecraft.client.model.player.PlayerModel model =
				(net.minecraft.client.model.player.PlayerModel) ((AvatarRenderer<?>) (Object) this).getModel();
		minepiece.noah.client.gura.GuraLayer.submitFirstPerson(poseStack, collector, model.rightArm, true);
		minepiece.noah.client.mera.MeraLayer.submitFirstPerson(poseStack, collector, model.rightArm, true);
		minepiece.noah.client.supa.SupaLayer.submitFirstPerson(poseStack, collector, light, model.rightArm, true);
		minepiece.noah.client.doku.DokuLayer.submitFirstPerson(poseStack, collector, model.rightArm, skin);
		minepiece.noah.client.gomu.GomuLayer.submitFirstPerson(poseStack, collector, model.rightArm);
		minepiece.noah.client.gomu.gear5.Gear5Layer.submitFirstPerson(poseStack, collector, model.rightArm);
	}

	/** Hommes-Poissons : main palmée, avant-bras et nageoire sur les bras vus à la 1re personne. */
	@Inject(method = "renderRightHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;Z)V",
			at = @At("TAIL"))
	private void minepiece$fishmanRightHand(com.mojang.blaze3d.vertex.PoseStack poseStack,
			net.minecraft.client.renderer.SubmitNodeCollector collector, int light, net.minecraft.resources.Identifier skin,
			boolean sleeve, CallbackInfo ci) {
		net.minecraft.client.model.player.PlayerModel model =
				(net.minecraft.client.model.player.PlayerModel) ((AvatarRenderer<?>) (Object) this).getModel();
		minepiece.noah.client.fishman.FishmanRenderer.submitFirstPerson(poseStack, collector, light, model.rightArm, true, skin);
	}

	@Inject(method = "renderLeftHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;Z)V",
			at = @At("TAIL"))
	private void minepiece$fishmanLeftHand(com.mojang.blaze3d.vertex.PoseStack poseStack,
			net.minecraft.client.renderer.SubmitNodeCollector collector, int light, net.minecraft.resources.Identifier skin,
			boolean sleeve, CallbackInfo ci) {
		net.minecraft.client.model.player.PlayerModel model =
				(net.minecraft.client.model.player.PlayerModel) ((AvatarRenderer<?>) (Object) this).getModel();
		minepiece.noah.client.fishman.FishmanRenderer.submitFirstPerson(poseStack, collector, light, model.leftArm, false, skin);
	}

	@Inject(method = "renderLeftHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;Z)V",
			at = @At("TAIL"))
	private void minepiece$guraLeftHand(com.mojang.blaze3d.vertex.PoseStack poseStack,
			net.minecraft.client.renderer.SubmitNodeCollector collector, int light, net.minecraft.resources.Identifier skin,
			boolean sleeve, CallbackInfo ci) {
		net.minecraft.client.model.player.PlayerModel model =
				(net.minecraft.client.model.player.PlayerModel) ((AvatarRenderer<?>) (Object) this).getModel();
		minepiece.noah.client.gura.GuraLayer.submitFirstPerson(poseStack, collector, model.leftArm, false);
		minepiece.noah.client.mera.MeraLayer.submitFirstPerson(poseStack, collector, model.leftArm, false);
		minepiece.noah.client.supa.SupaLayer.submitFirstPerson(poseStack, collector, light, model.leftArm, false);
		minepiece.noah.client.doku.DokuLayer.submitFirstPerson(poseStack, collector, model.leftArm, skin);
		minepiece.noah.client.gomu.GomuLayer.submitFirstPerson(poseStack, collector, model.leftArm);
		minepiece.noah.client.gomu.gear5.Gear5Layer.submitFirstPerson(poseStack, collector, model.leftArm);
	}

	@Inject(method = "renderLeftHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;Z)V",
			at = @At("TAIL"))
	private void minepiece$hakiLeftHand(com.mojang.blaze3d.vertex.PoseStack poseStack,
			net.minecraft.client.renderer.SubmitNodeCollector collector, int light, net.minecraft.resources.Identifier skin,
			boolean sleeve, CallbackInfo ci) {
		minepiece$hakiHand(poseStack, collector, light, false);
	}

	@org.spongepowered.asm.mixin.Unique
	private void minepiece$hakiHand(com.mojang.blaze3d.vertex.PoseStack poseStack, net.minecraft.client.renderer.SubmitNodeCollector collector,
			int light, boolean right) {
		net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		net.minecraft.client.model.player.PlayerModel model =
				(net.minecraft.client.model.player.PlayerModel) ((AvatarRenderer<?>) (Object) this).getModel();
		boolean slim = mc.player.getSkin().model() == net.minecraft.world.entity.player.PlayerModelType.SLIM;
		minepiece.noah.client.haki.HakiLayer.submitFirstPerson(poseStack, collector, light, right ? model.rightArm : model.leftArm, right,
				mc.player, slim, mc.getDeltaTracker().getGameTimeDeltaPartialTick(false));
	}

	/** Buzz Cut Mochi : le corps reste face à l'avant de l'attaque (seul le mochi tourne), même si la caméra bouge. */
	@Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V",
			at = @At("TAIL"))
	private void minepiece$mochiTurn(AvatarRenderState state, com.mojang.blaze3d.vertex.PoseStack poseStack, float bodyRot, float scale,
			CallbackInfo ci) {
		float turn = minepiece.noah.client.mochi.MochiAnim.turn(state.getData(minepiece.noah.client.mochi.MochiAnim.KEY));
		if (turn != 0.0F) {
			poseStack.rotateDegrees(com.mojang.math.Axis.YP, -turn);
		}
		// Buzz Cut : le corps se penche en arrière pendant la rotation, se plie en avant en abattant le bras (autour des hanches)
		float lean = minepiece.noah.client.mochi.MochiAnim.lean(state.getData(minepiece.noah.client.mochi.MochiAnim.KEY));
		if (lean != 0.0F) {
			poseStack.translate(0.0F, 0.9F, 0.0F);
			poseStack.rotateDegrees(com.mojang.math.Axis.XP, -lean);
			poseStack.translate(0.0F, -0.9F, 0.0F);
		}
	}

	/** Bomu Bomu no Mi : le corps se cambre / se penche (souffle, course, coup de pied) et tremble pendant la charge du Kibaku. */
	@Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V",
			at = @At("TAIL"))
	private void minepiece$bomuBody(AvatarRenderState state, com.mojang.blaze3d.vertex.PoseStack poseStack, float bodyRot, float scale,
			CallbackInfo ci) {
		minepiece.noah.client.bomu.BomuAnim.body(state.getData(minepiece.noah.client.bomu.BomuAnim.KEY), poseStack);
		minepiece.noah.client.supa.SupaAnim.body(state.getData(minepiece.noah.client.supa.SupaAnim.KEY), poseStack);
		// Gomu Gomu no Mi : le corps se penche vers le coup, ou se couche vers le point d'accroche du Rocket
		minepiece.noah.client.gomu.GomuFx.body(state.getData(minepiece.noah.client.gomu.GomuFx.KEY), poseStack);
		// Gear 5 : enfoncement dans le sol élastique, écrasement / étirement, inclinaisons, chute et lévitation de l'éveil
		minepiece.noah.client.gomu.gear5.Gear5Body.body(state.getData(minepiece.noah.client.gomu.gear5.Gear5Body.KEY), poseStack);
	}

	/** Haki : le corps entier se décale pendant les esquives (pas de côté, recul, se baisser). */
	@Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V",
			at = @At("TAIL"))
	private void minepiece$hakiDodge(AvatarRenderState state, com.mojang.blaze3d.vertex.PoseStack poseStack, float bodyRot, float scale,
			CallbackInfo ci) {
		Integer pose = state.getData(minepiece.noah.client.haki.HakiRenderData.POSE);
		Float time = state.getData(minepiece.noah.client.haki.HakiRenderData.POSE_TIME);
		if (pose != null && pose != 0 && time != null) {
			minepiece.noah.client.haki.HakiPoseAnim.bodyOffset(poseStack, pose, time);
		}
	}

	/** Phénix : en vol, le corps se couche (tangage selon la vitesse et le mode) et s incline dans les virages (roulis). */
	@Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V",
			at = @At("TAIL"))
	private void minepiece$phoenixFlight(AvatarRenderState state, com.mojang.blaze3d.vertex.PoseStack poseStack, float bodyRot, float scale,
			CallbackInfo ci) {
		minepiece.noah.client.phoenix.PhoenixView v = state.getData(minepiece.noah.client.phoenix.PhoenixView.KEY);
		if (v != null && (Math.abs(v.pitch) > 0.05F || Math.abs(v.roll) > 0.05F)) {
			float pivot = v.pivot / Math.max(0.05F, scale);
			poseStack.translate(0.0F, pivot, 0.0F);
			poseStack.rotateDegrees(com.mojang.math.Axis.ZP, -v.roll);
			poseStack.rotateDegrees(com.mojang.math.Axis.XP, v.pitch);
			poseStack.translate(0.0F, -pivot, 0.0F);
		}
	}

	/** Ishi Ishi no Mi : le joueur s'enfonce dans la roche (fusion avec le terrain) puis en ressort après l'effondrement. */
	@Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V",
			at = @At("TAIL"))
	private void minepiece$ishiSink(AvatarRenderState state, com.mojang.blaze3d.vertex.PoseStack poseStack, float bodyRot, float scale,
			CallbackInfo ci) {
		minepiece.noah.client.ishi.IshiView v = state.getData(minepiece.noah.client.ishi.IshiView.KEY);
		if (v != null) {
			float d = v.sinkDepth();
			if (d > 0.0F) {
				poseStack.translate(0.0F, -d / Math.max(0.05F, scale), 0.0F);
			}
		}
	}

	/**
	 * Défibrillateur (Goro Goro no Mi) : le joueur KO tombe en arrière et reste allongé sur le dos, puis se relève.
	 * Rotation de tout le corps autour des pieds (après l'orientation du corps), visible par tous les joueurs.
	 */
	@Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V",
			at = @At("TAIL"))
	private void minepiece$goroKo(AvatarRenderState state, com.mojang.blaze3d.vertex.PoseStack poseStack, float bodyRot, float scale,
			CallbackInfo ci) {
		Integer pose = state.getData(RaceRenderData.GORO_POSE);
		Float time = state.getData(RaceRenderData.GORO_TIME);
		if (pose == null || time == null) {
			return;
		}
		float lie;
		float jolt = 0.0F;
		if (pose == minepiece.noah.ability.goro.GoroPose.KO) {
			float k = Math.min(1.0F, time / minepiece.noah.ability.goro.GoroPose.KO_FALL_TICKS);
			lie = k * k * (3 - 2 * k);
			// le corps réagit aux impulsions électriques (petits soubresauts de la poitrine)
			for (int p : new int[] {24, 32, 40, 52, 62}) {
				float d = time - p;
				if (d >= 0 && d < 4) {
					jolt = Math.max(jolt, (p >= 52 ? 0.22F : 0.1F) * (float) Math.sin(d / 4.0F * Math.PI));
				}
			}
		} else if (pose == minepiece.noah.ability.goro.GoroPose.GET_UP) {
			float k = Math.min(1.0F, time / minepiece.noah.ability.goro.GoroPose.GET_UP_TICKS);
			lie = 1.0F - k * k * (3 - 2 * k);
		} else {
			return;
		}
		poseStack.translate(0.0F, (0.14F + jolt) * lie, 0.0F);
		poseStack.rotateDegrees(com.mojang.math.Axis.XP, 90.0F * lie);
	}

	/**
	 * White Launcher (Moku Moku no Mi) : pendant la propulsion, tout le corps se penche vers l'avant dans la direction du
	 * vol (rotation autour du milieu du corps), visible par tous les joueurs.
	 */
	@Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V",
			at = @At("TAIL"))
	private void minepiece$mokuTilt(AvatarRenderState state, com.mojang.blaze3d.vertex.PoseStack poseStack, float bodyRot, float scale,
			CallbackInfo ci) {
		Integer pose = state.getData(RaceRenderData.MOKU_POSE);
		Float time = state.getData(RaceRenderData.MOKU_TIME);
		if (pose == null || time == null || pose == 0) {
			return;
		}
		float tilt = minepiece.noah.client.moku.MokuAnim.tilt(pose, time);
		if (tilt != 0.0F) {
			poseStack.translate(0.0F, 0.9F, 0.0F);
			poseStack.rotateDegrees(com.mojang.math.Axis.XP, -tilt);
			poseStack.translate(0.0F, -0.9F, 0.0F);
		}
	}

	@org.spongepowered.asm.mixin.Unique
	private void extractGiraffe(AvatarlikeEntity entity, AvatarRenderState state, float partialTicks) {
		GiraffeState gs = entity.getAttached(ModAttachments.GIRAFFE);
		if (gs == null || (gs.form() == GiraffeAnim.HUMAN && gs.prev() == GiraffeAnim.HUMAN && gs.anim() == GiraffeAnim.ANIM_NONE)) {
			state.setData(GiraffeRenderData.VIEW, GiraffeRenderData.View.NONE);
			return;
		}
		float now = entity.level().getGameTime() + partialTicks;
		minepiece.noah.client.giraffe.GiraffeVis vis = minepiece.noah.client.giraffe.GiraffeVis.of(gs, now);
		boolean realInvisible = state.isInvisible;
		float spin = vis.anim() == GiraffeAnim.ANIM_AMANE ? GiraffeAnim.amaneSpin(vis.animTime()) : 0.0F;
		state.setData(GiraffeRenderData.VIEW, new GiraffeRenderData.View(vis, entity.getScale(), realInvisible,
				minepiece.noah.client.giraffe.GiraffeFx.hakiOf(entity, partialTicks), spin));
		if (!vis.showPlayer() && !realInvisible) {
			state.isInvisible = true;
			state.isInvisibleToPlayer = true;    // vrai = pas de fantôme translucide du joueur (faux le dessine en transparence)
		}
		// Pendant une attaque, le corps reste tourné vers la visée (et tourne sur lui-même pour Amane Dachi) : le cou dessiné
		// par GiraffeFx et les coups du serveur utilisent le même lacet.
		if (vis.animTime() >= 0.0F) {
			float old = state.bodyRot;
			float body = gs.yaw() + spin;
			state.bodyRot = body;
			state.yRot = net.minecraft.util.Mth.wrapDegrees(state.yRot + old - body);
		}
	}

	/**
	 * Ushi Ushi no Mi : poses du corps entier. Pendant une technique, la transformation vient des tables posées dans Blender
	 * (GiraffeMoves : le joueur, humain ou hybride, et la girafe complète) : roue sur la main droite d'Amane Dachi, Kirin
	 * Hōdai à quatre pattes, élan et frappe du Rankyaku « Sen »... Le cou (GiraffeFx) part du torse ainsi posé. Hors
	 * techniques : à quatre pattes au début de la transformation en girafe (pivot autour des hanches).
	 */
	@Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V",
			at = @At("TAIL"))
	private void minepiece$giraffeBody(AvatarRenderState state, com.mojang.blaze3d.vertex.PoseStack poseStack, float bodyRot, float scale,
			CallbackInfo ci) {
		GiraffeRenderData.View v = state.getData(GiraffeRenderData.VIEW);
		if (v == null || v.realInvisible()) {
			return;
		}
		float t = v.vis().animTime();
		float[][] table = t >= 0.0F ? GiraffeAnim.moves(v.vis().showPlayer() ? GiraffeAnim.HYBRID : GiraffeAnim.GIRAFFE, v.vis().anim()) : null;
		if (table != null) {
			// repère : x à droite, y en haut, z vers l'arrière, déjà à la taille du joueur (comme les tables)
			float[] r = GiraffeAnim.sample(table, t, null);
			poseStack.translate(r[0], r[1], r[2]);
			poseStack.rotate(new org.joml.Quaternionf(r[3], r[4], r[5], r[6]).normalize());
			return;
		}
		if (!v.vis().showPlayer()) {
			return;
		}
		float k4 = v.vis().k4();
		if (k4 > 0.0F) {
			float hip = (float) (12.0 * GiraffeAnim.PX);
			poseStack.translate(0.0F, hip, 0.0F);
			poseStack.rotateDegrees(com.mojang.math.Axis.XP, -90.0F * k4);
			poseStack.translate(0.0F, -hip, 0.0F);
		}
	}

	/** Ushi Ushi no Mi, première personne : bras droit tacheté et sabot carré de l'hybride. */
	@Inject(method = "renderRightHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;Z)V",
			at = @At("TAIL"))
	private void minepiece$giraffeRightHand(com.mojang.blaze3d.vertex.PoseStack poseStack,
			net.minecraft.client.renderer.SubmitNodeCollector collector, int light, net.minecraft.resources.Identifier skin,
			boolean sleeve, CallbackInfo ci) {
		minepiece$giraffeHand(poseStack, collector, light, true);
	}

	/** Ushi Ushi no Mi, première personne : bras gauche tacheté et sabot carré de l'hybride. */
	@Inject(method = "renderLeftHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;Z)V",
			at = @At("TAIL"))
	private void minepiece$giraffeLeftHand(com.mojang.blaze3d.vertex.PoseStack poseStack,
			net.minecraft.client.renderer.SubmitNodeCollector collector, int light, net.minecraft.resources.Identifier skin,
			boolean sleeve, CallbackInfo ci) {
		minepiece$giraffeHand(poseStack, collector, light, false);
	}

	@org.spongepowered.asm.mixin.Unique
	private void minepiece$giraffeHand(com.mojang.blaze3d.vertex.PoseStack poseStack, net.minecraft.client.renderer.SubmitNodeCollector collector,
			int light, boolean right) {
		net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		GiraffeState gs = mc.player.getAttached(ModAttachments.GIRAFFE);
		if (gs == null || (gs.form() == GiraffeAnim.HUMAN && gs.prev() == GiraffeAnim.HUMAN)) {
			return;
		}
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		minepiece.noah.client.giraffe.GiraffeVis vis = minepiece.noah.client.giraffe.GiraffeVis.of(gs, mc.player.level().getGameTime() + partial);
		if (!vis.showPlayer()) {
			return;
		}
		net.minecraft.client.model.player.PlayerModel model =
				(net.minecraft.client.model.player.PlayerModel) ((AvatarRenderer<?>) (Object) this).getModel();
		minepiece.noah.client.render.GiraffeLayer.submitFirstPerson(poseStack, collector, light, right ? model.rightArm : model.leftArm, right,
				vis.growH(), minepiece.noah.client.giraffe.GiraffeFx.hakiOf(mc.player, partial));
	}
}
