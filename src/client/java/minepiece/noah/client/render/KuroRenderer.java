package minepiece.noah.client.render;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import minepiece.noah.MinePiece;
import minepiece.noah.boss.kuro.KuroActions;
import minepiece.noah.boss.kuro.KuroEntity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

/**
 * Rendu du Capitaine Kuro : modèle animé (KuroModel), trois expressions (neutre, sourire menaçant, colère) selon la
 * situation, et images rémanentes translucides (Nuki Ashi, Shakushi, Embuscade) dessinées avec le même modèle et la
 * pose figée au moment du passage. Quand il est « caché » (Shakushi), seul son sillage est visible.
 * La mort n'utilise pas la bascule vanilla : le modèle joue sa propre chute (à genoux puis effondré).
 */
public class KuroRenderer extends MobRenderer<KuroEntity, KuroRenderer.State, KuroModel> {
	private static final Identifier NEUTRAL = MinePiece.id("textures/entity/kuro.png");
	private static final Identifier SMILE = MinePiece.id("textures/entity/kuro_smile.png");
	private static final Identifier ANGRY = MinePiece.id("textures/entity/kuro_angry.png");
	private static final Identifier EXTRAS = MinePiece.id("textures/entity/kuro_extras.png");
	private final KuroModel extrasModel;
	/** Un peu plus grand qu'un joueur, comme sa boîte de collision (1,95 bloc). */
	private static final float SCALE = 1.08F;

	public KuroRenderer(EntityRendererProvider.Context context) {
		super(context, new KuroModel(context.bakeLayer(KuroModels.KURO)), 0.5F);
		this.extrasModel = new KuroModel(context.bakeLayer(KuroModels.KURO_EXTRAS));
		this.addLayer(new SkinExtrasLayer<>(this, this.extrasModel, EXTRAS));
	}

	public static class State extends LivingEntityRenderState {
		public int action;
		public float actionTime;
		public int strikes;
		public int actionSeed;
		public boolean phase2;
		public boolean hidden;
		public boolean exhausted;
		public float hurt;
		public float death;
		/** Images rémanentes à dessiner (positions relatives à Kuro). */
		public final List<GhostDraw> ghosts = new ArrayList<>();
	}

	public record GhostDraw(double dx, double dy, double dz, float bodyRot, float alpha, State pose) {}

	@Override
	protected void scale(State state, PoseStack poseStack) {
		poseStack.scale(SCALE, SCALE, SCALE);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(KuroEntity kuro, State s, float partialTick) {
		super.extractRenderState(kuro, s, partialTick);
		s.action = kuro.clientAction(partialTick);
		s.actionTime = kuro.clientActionTime(partialTick);
		s.strikes = kuro.clientStrikes();
		s.actionSeed = (int) (kuro.clientActionTime(0) - s.actionTime) + kuro.getId();
		s.phase2 = kuro.isPhase2();
		s.hidden = kuro.isHidden() && kuro.deathTime <= 0;
		s.exhausted = kuro.isExhausted();
		s.hurt = kuro.hurtTime > 0 ? kuro.hurtTime - partialTick : 0.0F;
		s.death = kuro.deathTime > 0 ? kuro.deathTime + partialTick : 0.0F;
		s.ghosts.clear();
		float now = kuro.tickCount + partialTick;
		for (KuroEntity.Ghost g : kuro.ghosts) {
			float age = now - g.bornTick;
			if (age < 0 || age > g.life) continue;
			State p = new State();
			p.action = g.action;
			p.actionTime = g.actionTime;
			p.strikes = s.strikes;
			p.phase2 = s.phase2;
			p.walkAnimationPos = g.walkPos;
			p.walkAnimationSpeed = g.action == KuroActions.NONE ? 1.0F : 0.0F;   // en mouvement : pose de course
			p.ageInTicks = g.bornTick;
			float alpha = 0.55F * (1.0F - age / g.life);
			s.ghosts.add(new GhostDraw(g.x - s.x, g.y - s.y, g.z - s.z, g.bodyRot, alpha, p));
		}
	}

	@Override
	public Identifier getTextureLocation(State s) {
		if (s.death > 0) return ANGRY;
		if (s.action == KuroActions.PHASE && s.actionTime > 30) return SMILE;
		if (s.hurt > 4 || s.exhausted) return ANGRY;
		if (s.phase2) return SMILE;
		if (s.action == KuroActions.SHAKUSHI || s.action == KuroActions.AMBUSH || s.action == KuroActions.INTRO && s.actionTime > 32) return SMILE;
		return NEUTRAL;
	}

	/** Pas de bascule vanilla à la mort : l'animation de chute est dans le modèle. */
	@Override
	protected float getFlipDegrees() {
		return 0.0F;
	}

	@Override
	public void submit(State s, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		if (!s.hidden) {
			super.submit(s, poseStack, collector, camera);
		}
		for (GhostDraw g : s.ghosts) {
			poseStack.pushPose();
			poseStack.translate(g.dx(), g.dy(), g.dz());
			poseStack.rotateDegrees(Axis.YP, 180.0F - g.bodyRot());
			poseStack.scale(-1.0F, -1.0F, 1.0F);
			poseStack.scale(SCALE, SCALE, SCALE);
			poseStack.translate(0.0F, -1.501F, 0.0F);
			int a = Math.max(0, Math.min(255, (int) (g.alpha() * 255)));
			int color = (a << 24) | 0x2A2A38;
			collector.submitModel(this.model, g.pose(), poseStack, RenderTypes.entityTranslucent(s.phase2 ? SMILE : NEUTRAL),
					s.lightCoords, OverlayTexture.NO_OVERLAY, color);
			collector.submitModel(this.extrasModel, g.pose(), poseStack, RenderTypes.entityTranslucent(EXTRAS),
					s.lightCoords, OverlayTexture.NO_OVERLAY, color);
			poseStack.popPose();
		}
	}
}
