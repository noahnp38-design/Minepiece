package minepiece.noah.client.mixin;

import minepiece.noah.ability.giraffe.GiraffeAnim;
import minepiece.noah.client.render.GiraffeRenderData;
import minepiece.noah.client.render.RaceRenderData;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Dai Enkai : Entei - pendant la charge, le joueur lève la main droite au-dessus de sa tête (la boule est au-dessus). */
@Mixin(PlayerModel.class)
public abstract class PlayerModelMixin extends HumanoidModel<AvatarRenderState> {
	protected PlayerModelMixin(ModelPart root) {
		super(root);
	}

	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("RETURN"))
	private void minepiece$raiseHand(AvatarRenderState state, CallbackInfo ci) {
		if (Boolean.TRUE.equals(state.getData(RaceRenderData.RAISE_HAND))) {
			this.rightArm.xRot = -3.0F;
			this.rightArm.yRot = 0.0F;
			this.rightArm.zRot = 0.0F;
		}
		minepiece$bisentoPose(state);
		minepiece$giraffePose(state);
		minepiece$fishman(state);
		minepiece$phoenixPose(state);
		minepiece$iceArmPose(state);
		minepiece$goroPose(state);
		// Moku Moku no Mi : coup de poing de fumée, vol penché, serpents guidés, White Out (charge, libération, soulèvement)
		Integer mokuPose = state.getData(RaceRenderData.MOKU_POSE);
		Float mokuTime = state.getData(RaceRenderData.MOKU_TIME);
		if (mokuPose != null && mokuPose != 0 && mokuTime != null) {
			minepiece.noah.client.moku.MokuAnim.pose(this, mokuPose, mokuTime);
		}
		Integer mokuHide = state.getData(RaceRenderData.MOKU_HIDE);
		minepiece.noah.client.moku.MokuAnim.applyHide(this, mokuHide == null ? 0 : mokuHide);
		// Yami Yami no Mi : main gauche tendue du Kurouzu (tourbillon), coup de poing du bras droit
		Integer yamiPose = state.getData(RaceRenderData.YAMI_POSE);
		Float yamiTime = state.getData(RaceRenderData.YAMI_TIME);
		if (yamiPose != null && yamiPose != 0 && yamiTime != null) {
			minepiece.noah.client.yami.YamiAnim.pose(this, yamiPose, yamiTime);
		}
		minepiece$ishiPose(state);
		// Gura Gura no Mi : recul, coup de poing, frappe au sol, bras écartés, saisie de l'air
		minepiece.noah.client.gura.GuraAnim.View gura = state.getData(minepiece.noah.client.gura.GuraAnim.KEY);
		if (gura != null) {
			minepiece.noah.client.gura.GuraAnim.pose(this, gura);
		}
		// Mera Mera no Mi : index pointé, bras croisés puis levés, coup de poing, bras levés et lancer du soleil
		minepiece.noah.client.mera.MeraAnim.pose(this, state.getData(minepiece.noah.client.mera.MeraAnim.KEY));
		// Bara Bara no Mi : membres détachés, en vol ou en rotation (après les autres poses : c'est elle qui décide)
		minepiece.noah.client.bara.BaraAnim.View bara = state.getData(minepiece.noah.client.bara.BaraAnim.KEY);
		if (bara != null) {
			minepiece.noah.client.bara.BaraPose.apply(this, minepiece.noah.client.bara.BaraAnim.compute(bara));
		}
		// Haki : concentration, esquives, libération, imprégnation ; membres relâchés si évanoui
		Integer hakiPose = state.getData(minepiece.noah.client.haki.HakiRenderData.POSE);
		Float hakiTime = state.getData(minepiece.noah.client.haki.HakiRenderData.POSE_TIME);
		if (hakiPose != null && hakiPose != 0 && hakiTime != null) {
			minepiece.noah.client.haki.HakiPoseAnim.apply(this, hakiPose, hakiTime, state.mainArm == net.minecraft.world.entity.HumanoidArm.LEFT);
		}
		Integer ko = state.getData(minepiece.noah.client.haki.HakiRenderData.KO);
		Float koTime = state.getData(minepiece.noah.client.haki.HakiRenderData.KO_TIME);
		if (ko != null && ko != 0 && koTime != null) {
			minepiece.noah.client.haki.HakiPoseAnim.koLimbs(this, ko, koTime);
		}
		// Clash entre fruits du démon : bras tendus vers l attaque, tremblement lié au QTE (en dernier : prioritaire)
		minepiece.noah.client.clash.ClashPose.apply(this, state.getData(minepiece.noah.client.clash.ClashPose.KEY));
	}

	/**
	 * Bisento en main : même tenue que Barbe Blanche (bras en avant et écarté, la hampe reste verticale : HeldWeapons) et
	 * même grand coup (bras levé derrière la tête puis abattu en diagonale).
	 */
	@Unique
	private void minepiece$bisentoPose(AvatarRenderState state) {
		for (boolean right : new boolean[] {true, false}) {
			net.minecraft.world.item.ItemStack stack = right ? state.rightHandItemStack : state.leftHandItemStack;
			if (stack == null || !stack.is(minepiece.noah.item.ModItems.BISENTO)) continue;
			ModelPart arm = right ? this.rightArm : this.leftArm;
			float m = right ? 1.0F : -1.0F;
			boolean main = (state.mainArm == net.minecraft.world.entity.HumanoidArm.RIGHT) == right;
			float a = main ? state.swingAnimation : 0.0F;
			if (a > 0.0F) {
				float up = a < 0.35F ? a / 0.35F : 1.0F - (a - 0.35F) / 0.65F;
				float cut = net.minecraft.util.Mth.sin(net.minecraft.util.Mth.clamp((a - 0.3F) / 0.4F, 0.0F, 1.0F) * net.minecraft.util.Mth.PI);
				arm.xRot = -2.6F * up - 0.6F * cut;
				arm.yRot = 0.5F * cut * m;
				arm.zRot = 0.2F * up * m;
				this.body.yRot += 0.35F * cut * m;
			} else {
				arm.xRot = arm.xRot * 0.5F - 0.4F;
				arm.yRot = 0.0F;
				arm.zRot = 0.25F * m;
			}
		}
	}

	/**
	 * Hommes-Poissons : en nage rapide sous l eau, les jambes restent jointes et battent ensemble comme une queue de poisson (visuel).
	 */
	@Unique
	private void minepiece$fishman(AvatarRenderState state) {
		if (state.getData(minepiece.noah.client.fishman.FishmanRenderData.SPECIES) == null || !state.isVisuallySwimming) {
			return;
		}
		float k = Math.min(1.0F, state.swimAmount);
		float kick = (float) Math.sin(state.ageInTicks * 0.42F) * 0.42F;
		this.rightLeg.xRot += (kick - this.rightLeg.xRot) * k;
		this.leftLeg.xRot += (kick * 0.92F - this.leftLeg.xRot) * k;
		this.rightLeg.zRot += (0.04F - this.rightLeg.zRot) * k;
		this.leftLeg.zRot += (-0.04F - this.leftLeg.zRot) * k;
		this.rightLeg.yRot *= 1.0F - k;
		this.leftLeg.yRot *= 1.0F - k;
	}

	/**
	 * Tori Tori no Mi, modèle Phénix : bras cachés (remplacés par les ailes, pas de bras humains visibles à travers), jambes
	 * et torse animés par les animations du .bbmodel (os leg_r / leg_l / body : coup de pied du Hoo-in, décollage...) ; en vol
	 * les jambes ne « marchent » plus.
	 */
	@Unique
	private void minepiece$phoenixPose(AvatarRenderState state) {
		minepiece.noah.client.phoenix.PhoenixView v = state.getData(minepiece.noah.client.phoenix.PhoenixView.KEY);
		boolean hide = v != null && !v.realInvisible && v.hideArms;
		this.rightArm.visible = !hide;
		this.leftArm.visible = !hide;
		// les jambes s arrêtent au genou : en dessous, tarses d oiseau et serres (modèle hybride)
		float talon = v == null || v.hybrid == null || v.realInvisible ? 0.0F : Math.min(1.0F, v.hybrid.scaleOf("talon_r"));
		this.rightLeg.yScale = 1.0F - 0.55F * talon;
		this.leftLeg.yScale = 1.0F - 0.55F * talon;
		if (v == null || v.hybrid == null) {
			return;
		}
		if (v.flight != 0) {
			// en vol, les bras se plaquent le long du corps (profilé)
			this.rightArm.xRot = 0.25F;
			this.leftArm.xRot = 0.25F;
			this.rightArm.zRot = 0.12F;
			this.leftArm.zRot = -0.12F;
			this.rightArm.yRot = 0.0F;
			this.leftArm.yRot = 0.0F;
			this.rightLeg.xRot = 0.0F;
			this.leftLeg.xRot = 0.0F;
			this.rightLeg.zRot = 0.0F;
			this.leftLeg.zRot = 0.0F;
		}
		else {
			// au sol : les jambes légèrement écartées (les serres ne se touchent pas)
			this.rightLeg.zRot += 0.05F * talon;
			this.leftLeg.zRot -= 0.05F * talon;
		}
		// Blockbench -> modèle du joueur : rotation de 180 degrés autour de Z (x et y opposés, z inchangé)
		float d = (float) (Math.PI / 180.0);
		this.rightLeg.xRot -= v.legR[0] * d;
		this.rightLeg.yRot -= v.legR[1] * d;
		this.rightLeg.zRot += v.legR[2] * d;
		this.leftLeg.xRot -= v.legL[0] * d;
		this.leftLeg.yRot -= v.legL[1] * d;
		this.leftLeg.zRot += v.legL[2] * d;
		this.body.xRot -= v.body[0] * d;
		this.body.yRot -= v.body[1] * d;
		this.body.zRot += v.body[2] * d;
	}

	/**
	 * Goro Goro no Mi : bras tendu (Sango), bras levé au ciel (El Thor), deux mains levées puis lancer (Raigo),
	 * membres relâchés quand le joueur est KO (Défibrillateur), poussée sur les bras pour se relever.
	 */
	@Unique
	private void minepiece$goroPose(AvatarRenderState state) {
		Integer pose = state.getData(RaceRenderData.GORO_POSE);
		Float time = state.getData(RaceRenderData.GORO_TIME);
		if (pose == null || pose == 0 || time == null) {
			return;
		}
		float t = time;
		switch (pose) {
			case minepiece.noah.ability.goro.GoroPose.ARM_FORWARD -> {
				float k = Math.min(1.0F, t / 4.0F);
				this.rightArm.xRot += (this.head.xRot - 1.57F - this.rightArm.xRot) * k;
				this.rightArm.yRot += (this.head.yRot - this.rightArm.yRot) * k;
				this.rightArm.zRot *= 1.0F - k;
			}
			case minepiece.noah.ability.goro.GoroPose.ARM_UP -> {
				float k = Math.min(1.0F, t / 6.0F);
				this.rightArm.xRot += (-3.05F - this.rightArm.xRot) * k;
				this.rightArm.yRot *= 1.0F - k;
				this.rightArm.zRot += (0.12F - this.rightArm.zRot) * k;
			}
			case minepiece.noah.ability.goro.GoroPose.BOTH_UP -> {
				float k = Math.min(1.0F, t / 8.0F);
				float tremble = (float) Math.sin(t * 2.3F) * 0.03F;
				this.rightArm.xRot += (-2.95F + tremble - this.rightArm.xRot) * k;
				this.leftArm.xRot += (-2.95F - tremble - this.leftArm.xRot) * k;
				this.rightArm.zRot += (0.22F - this.rightArm.zRot) * k;
				this.leftArm.zRot += (-0.22F - this.leftArm.zRot) * k;
				this.rightArm.yRot *= 1.0F - k;
				this.leftArm.yRot *= 1.0F - k;
			}
			case minepiece.noah.ability.goro.GoroPose.THROW -> {
				float k = Math.min(1.0F, t / minepiece.noah.ability.goro.GoroPose.THROW_TICKS);
				float e = 1.0F - (1.0F - k) * (1.0F - k);
				float x = -2.95F + 1.6F * e;
				this.rightArm.xRot = x;
				this.leftArm.xRot = x;
				this.rightArm.zRot = 0.22F * (1.0F - e);
				this.leftArm.zRot = -0.22F * (1.0F - e);
				this.rightArm.yRot = 0.0F;
				this.leftArm.yRot = 0.0F;
			}
			case minepiece.noah.ability.goro.GoroPose.KO -> {
				this.rightArm.xRot = 0.0F;
				this.leftArm.xRot = 0.0F;
				this.rightArm.yRot = 0.0F;
				this.leftArm.yRot = 0.0F;
				this.rightArm.zRot = 0.55F;
				this.leftArm.zRot = -0.55F;
				this.rightLeg.xRot = 0.0F;
				this.leftLeg.xRot = 0.0F;
				this.rightLeg.zRot = 0.12F;
				this.leftLeg.zRot = -0.12F;
				this.head.xRot = -0.2F;
				this.head.yRot = 0.0F;
			}
			case minepiece.noah.ability.goro.GoroPose.GET_UP -> {
				float k = Math.min(1.0F, t / minepiece.noah.ability.goro.GoroPose.GET_UP_TICKS);
				this.rightArm.xRot = 0.9F * (1.0F - k);
				this.leftArm.xRot = 0.9F * (1.0F - k);
				this.rightLeg.xRot = -0.9F * (float) Math.sin(k * Math.PI) * 0.6F;
			}
			default -> {
			}
		}
	}

	/**
	 * Ishi Ishi no Mi : bras levé puis main tendue vers le sol (Éruption rocheuse), bras qui se forme, s'arme, frappe et
	 * revient (Poing colossal), concentration puis bras levés pendant que le joueur s'enfonce dans la roche (Titan), et
	 * sortie du sol après l'effondrement.
	 */
	@Unique
	private void minepiece$ishiPose(AvatarRenderState state) {
		minepiece.noah.client.ishi.IshiView v = state.getData(minepiece.noah.client.ishi.IshiView.KEY);
		if (v == null) {
			return;
		}
		float t = v.actionTime();
		if (v.action() == minepiece.noah.ability.ishi.IshiAnim.ERUPT) {
			float up = sm(t / minepiece.noah.ability.ishi.IshiAnim.ERUPT_RAISE);
			float point = sm((t - minepiece.noah.ability.ishi.IshiAnim.ERUPT_RAISE) / 6.0F);
			float back = sm((t - minepiece.noah.ability.ishi.IshiAnim.ERUPT_AT - 8) / 12.0F);
			float tremble = t > minepiece.noah.ability.ishi.IshiAnim.ERUPT_RAISE && t < minepiece.noah.ability.ishi.IshiAnim.ERUPT_AT
					? (float) Math.sin(t * 2.6F) * 0.05F : 0.0F;
			float x = -2.5F * up * (1 - point) + (-1.1F + tremble) * point;
			mix(this.rightArm, x, -0.1F, 0.05F, 1.0F - back);
			mix(this.leftArm, -0.4F * up, 0.0F, -0.15F, 1.0F - back);
		} else if (v.action() == minepiece.noah.ability.ishi.IshiAnim.FIST) {
			float form = sm(t / 8.0F);
			float wind = sm((t - minepiece.noah.ability.ishi.IshiAnim.FIST_FORM) / 8.0F);
			float strike = sm((t - minepiece.noah.ability.ishi.IshiAnim.FIST_WIND) / 3.0F);
			float back = sm((t - minepiece.noah.ability.ishi.IshiAnim.FIST_HOLD) / 14.0F);
			float x = -0.9F * form * (1 - wind) + 0.75F * wind * (1 - strike) + (this.head.xRot - 1.57F) * strike;
			mix(this.rightArm, x, (-0.25F * wind * (1 - strike)) + this.head.yRot * strike, 0.1F * (1 - strike), 1.0F - back);
			mix(this.leftArm, -0.7F * wind * (1 - strike) + 0.5F * strike, 0.0F, -0.1F, (1.0F - back) * Math.max(wind, strike));
			this.body.yRot += (0.35F * wind * (1 - strike) - 0.3F * strike) * (1.0F - back);
			this.rightLeg.xRot += -0.35F * strike * (1.0F - back);
			this.leftLeg.xRot += 0.35F * strike * (1.0F - back);
		}
		float tt = v.titanTime();
		if (v.titanPhase() == minepiece.noah.ability.ishi.IshiAnim.PHASE_FORM && tt < minepiece.noah.ability.ishi.IshiAnim.SINK_END) {
			// concentration (poings serrés devant soi, tête baissée) puis bras levés en s'enfonçant
			float focus = sm(tt / 6.0F);
			float sink = sm((tt - minepiece.noah.ability.ishi.IshiAnim.SINK_START) / 20.0F);
			mix(this.rightArm, -1.0F * (1 - sink) - 2.8F * sink, -0.5F * (1 - sink), 0.25F * sink, focus);
			mix(this.leftArm, -1.0F * (1 - sink) - 2.8F * sink, 0.5F * (1 - sink), -0.25F * sink, focus);
			this.head.xRot += (0.45F * (1 - sink) - 0.3F * sink) * focus;
			this.rightLeg.xRot += 0.2F * focus * (1 - sink);
			this.leftLeg.xRot -= 0.2F * focus * (1 - sink);
		} else if (v.titanPhase() == minepiece.noah.ability.ishi.IshiAnim.PHASE_COLLAPSE && tt >= minepiece.noah.ability.ishi.IshiAnim.COLLAPSE_END) {
			// le joueur ressort de la roche, bras tendus vers le haut puis retombant
			float k = sm((tt - minepiece.noah.ability.ishi.IshiAnim.COLLAPSE_END) / 16.0F);
			mix(this.rightArm, -2.6F, 0.0F, 0.2F, 1.0F - k);
			mix(this.leftArm, -2.6F, 0.0F, -0.2F, 1.0F - k);
		}
	}

	@Unique
	private static float sm(float x) {
		x = Math.max(0.0F, Math.min(1.0F, x));
		return x * x * (3.0F - 2.0F * x);
	}

	@Unique
	private static void mix(ModelPart part, float x, float y, float z, float k) {
		if (k <= 0.0F) {
			return;
		}
		part.xRot += (x - part.xRot) * k;
		part.yRot += (y - part.yRot) * k;
		part.zRot += (z - part.zRot) * k;
	}

	/** Pheasant Beak : bras droit tendu vers l'avant, légèrement vers le haut, dans la direction du regard. */
	@Unique
	private void minepiece$iceArmPose(AvatarRenderState state) {
		Float ice = state.getData(RaceRenderData.ICE_ARM);
		if (ice == null || ice < 0.0F) {
			return;
		}
		float k = Math.min(1.0F, ice * 3.0F);
		float targetX = this.head.xRot - 1.75F;
		float targetY = this.head.yRot - 0.12F;
		this.rightArm.xRot += (targetX - this.rightArm.xRot) * k;
		this.rightArm.yRot += (targetY - this.rightArm.yRot) * k;
		this.rightArm.zRot *= 1.0F - k;
	}

	/**
	 * Ushi Ushi no Mi : la tête du joueur est remplacée par celle de la girafe (cachée ici, dessinée par GiraffeLayer) ;
	 * poses des attaques : coup de pied du Rankyaku, bras écartés du Kirin Roundabout.
	 */
	@Unique
	private void minepiece$giraffePose(AvatarRenderState state) {
		GiraffeRenderData.View view = state.getData(GiraffeRenderData.VIEW);
		// La visibilité de la tête n'est jamais remise à zéro par le jeu : on la rétablit toujours explicitement.
		this.head.visible = true;
		if (view == null || !view.active() || view.realInvisible()) {
			return;
		}
		if (view.wHybrid() > 0.4F) {
			this.head.visible = false;
			this.hat.visible = false;
		}
		float t = view.animTime();
		if (t < 0.0F) {
			return;
		}
		if (view.anim() == GiraffeAnim.ANIM_RANKYAKU) {
			// Jambe droite levée violemment vers l'avant, bras opposé en arrière.
			float k = (float) Math.sin(Math.min(1.0F, t / GiraffeAnim.RANKYAKU_TICKS) * Math.PI);
			this.rightLeg.xRot = -2.1F * k;
			this.leftArm.xRot = 0.9F * k;
			this.rightArm.xRot = -0.6F * k;
		} else if (view.anim() == GiraffeAnim.ANIM_KIRIN) {
			float k = Math.min(1.0F, t / GiraffeAnim.KIRIN_PREP);
			this.rightArm.zRot = 1.45F * k;
			this.leftArm.zRot = -1.45F * k;
			this.rightArm.xRot = 0.0F;
			this.leftArm.xRot = 0.0F;
			this.rightLeg.zRot = 0.35F * k;
			this.leftLeg.zRot = -0.35F * k;
		} else if (view.anim() == GiraffeAnim.ANIM_BIGAN) {
			this.rightArm.xRot = 0.5F;
			this.leftArm.xRot = 0.5F;
		}
	}
}
