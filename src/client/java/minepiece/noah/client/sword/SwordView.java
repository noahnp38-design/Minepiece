package minepiece.noah.client.sword;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import minepiece.noah.client.sword.tech.TechAnim;
import minepiece.noah.client.sword.tech.TechClient;
import minepiece.noah.sword.DrawState;
import minepiece.noah.sword.SwordData;
import minepiece.noah.sword.SwordGear;
import minepiece.noah.sword.SwordMoves;
import minepiece.noah.sword.SwordProfiles;
import minepiece.noah.sword.SwordProfiles.Profile;
import minepiece.noah.sword.SwordStyle;
import minepiece.noah.sword.SwordTimings;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Ce que le rendu doit savoir des sabres d'un joueur, copié dans son état de rendu (AvatarRendererSwordMixin) :
 * sabres équipés (dans l'ordre : le k-ième équipé est tenu par la main droite, la main gauche puis la bouche), leur
 * fiche, leur modèle d'objet, l'état du dégainage et l'instant de l'animation, le balancement des fourreaux.
 * La pose du bassin (corps vanilla, avant l'animation du torse) est notée par SwordPose pendant setupAnim : la
 * ceinture et les fourreaux y sont accrochés.
 */
public final class SwordView {
	public static final RenderStateDataKey<SwordView> KEY = RenderStateDataKey.create(() -> "minepiece sword gear");

	/** Sabres équipés (non vides), dans l'ordre des emplacements. */
	public final ItemStack[] swords;
	public final Profile[] profiles;
	/** Modèles d'objet (contexte NONE : transformation faite ici, voir SwordGearMath). */
	public final ItemStackRenderState[] items;
	/** Place sur la ceinture (rang parmi les sabres portés à la hanche), -1 pour une arme portée dans le dos. */
	public final int[] hipSlot;
	/** Rang parmi les armes portées dans le dos (décalage si plusieurs). */
	public final int[] backRank;
	public final DrawState state;
	public final SwordStyle style;
	/** Sabres hors du fourreau dans l'état DRAWN / ATTACKING (0 sinon). */
	public final int held;
	/** Animation de dégainage ou de rangement en cours, et instant dans ses ticks (null si aucune). */
	public final SwordMoves.Anim anim;
	public final float tick;
	/** Poids de la pose animée du corps (entrée et sortie en douceur). */
	public final float weight;
	/** Balancement des fourreaux (degrés). */
	public final float swayPitch, swayYaw;
	public final boolean chestArmor;
	public final boolean slim;
	/** Pose du bassin (corps vanilla) en px, notée pendant setupAnim. */
	public final Matrix4f pelvis = new Matrix4f();
	public boolean pelvisSet;

	/** Technique d'épéiste en cours (null sinon) : animation du corps, instant, poids du mélange, sabres qu'elle fait bouger. */
	public TechAnim techAnim;
	public float techTick, techWeight;
	public int techSwords;
	/** Entité (traînées des lames, images fantômes). */
	public int entityId;
	/** Membres articulés (TechLimbsModel) : 4 x (pivot x y z, angles x y z, pli), notés par SwordPose pour le modèle du joueur. */
	public float[] limbs;
	/** Repères des mains pendant une technique (bras, coude, poignet ; décalage des bras fins compris), notés par SwordPose. */
	public final Matrix4f rHand = new Matrix4f(), lHand = new Matrix4f();
	public boolean handsSet;

	private SwordView(ItemStack[] swords, Profile[] profiles, ItemStackRenderState[] items, int[] hipSlot, int[] backRank,
			DrawState state, SwordStyle style, int held, SwordMoves.Anim anim, float tick, float weight, float swayPitch,
			float swayYaw, boolean chestArmor, boolean slim) {
		this.swords = swords;
		this.profiles = profiles;
		this.items = items;
		this.hipSlot = hipSlot;
		this.backRank = backRank;
		this.state = state;
		this.style = style;
		this.held = held;
		this.anim = anim;
		this.tick = tick;
		this.weight = weight;
		this.swayPitch = swayPitch;
		this.swayYaw = swayYaw;
		this.chestArmor = chestArmor;
		this.slim = slim;
	}

	/** Nombre de sabres que l'animation en cours fait bouger. */
	public int animated() {
		if (this.anim == null || this.style == null) return 0;
		return Math.min(this.swords.length, this.style.swords);
	}

	// ------------------------------------------------------------------ extraction

	/** Appelé à la fin de AvatarRenderer.extractRenderState. null si le joueur ne porte aucun sabre. */
	public static SwordView extract(Avatar entity, AvatarRenderState state, float partial) {
		if (!(entity instanceof Player p)) return null;
		SwordData.Slots slots = SwordGear.slots(p);
		if (slots.count() == 0) return null;
		List<ItemStack> list = slots.held(SwordData.SLOT_COUNT);
		int n = list.size();
		ItemStack[] swords = list.toArray(new ItemStack[0]);
		Profile[] profiles = new Profile[n];
		ItemStackRenderState[] items = new ItemStackRenderState[n];
		int[] hip = new int[n], back = new int[n];
		int hipCount = 0, backCount = 0;
		Minecraft mc = Minecraft.getInstance();
		for (int i = 0; i < n; i++) {
			profiles[i] = SwordProfiles.of(swords[i]);
			items[i] = new ItemStackRenderState();
			mc.getItemModelResolver().updateForLiving(items[i], swords[i], ItemDisplayContext.NONE, p);
			if (profiles[i].mount() == SwordProfiles.Mount.BACK) {
				hip[i] = -1;
				back[i] = backCount++;
			} else {
				hip[i] = Math.min(hipCount++, SwordData.SLOT_COUNT - 1);
				back[i] = -1;
			}
		}

		SwordData.Draw d = SwordGear.draw(p);
		DrawState st = d.drawState();
		SwordStyle style = d.swordStyle();
		SwordMoves.Anim anim = null;
		float tick = 0.0F, weight = 0.0F;
		int held = 0;
		if (style != null && n >= style.swords) {
			float age = (float) (p.level().getGameTime() - d.since()) + partial;
			boolean backAnim = style == SwordStyle.ITTORYU && "back".equals(profiles[0].drawAnimation());
			if (st == DrawState.DRAWING) {
				anim = drawAnim(style, backAnim);
				float dur = SwordTimings.draw(style, d.iai());
				float u = Mth.clamp(age / dur, 0.0F, 1.0F);
				tick = u * anim.ticks();
				weight = smooth(Math.min(1.0F, age / 2.0F));
			} else if (st == DrawState.SHEATHING) {
				anim = sheatheAnim(style, backAnim);
				float dur = SwordTimings.sheathe(style);
				float u = Mth.clamp(age / dur, 0.0F, 1.0F);
				tick = u * anim.ticks();
				weight = smooth(Math.min(1.0F, Math.min(age / 2.0F, (dur - age) / 2.0F)));
			} else if (st.inHands()) {
				held = style.swords;
			}
		}

		// technique en cours : le corps suit son animation, les sabres sont dessinés ici (pas d'objet en main vanilla)
		TechClient.Active tech = TechClient.active(p.getId());
		TechAnim techAnim = null;
		float techTick = 0.0F, techWeight = 0.0F;
		if (tech != null && tech.anim().ticks > 1) {
			float age = tech.age(partial);
			float in = (age - tech.entry()) / TechClient.BLEND_IN;
			float out = (tech.anim().ticks - age) / TechClient.BLEND_OUT;
			techWeight = smooth(Math.min(in, out));
			if (techWeight > 0.0F) {
				techAnim = tech.anim();
				techTick = Mth.clamp(age, 0.0F, techAnim.ticks);
				held = 0;
				anim = null;
				weight = 0.0F;
				state.rightHandItemStack = ItemStack.EMPTY;
				state.leftHandItemStack = ItemStack.EMPTY;
				state.rightHandItemState.clear();
				state.leftHandItemState.clear();
				state.rightArmPose = HumanoidModel.ArmPose.EMPTY;
				state.leftArmPose = HumanoidModel.ArmPose.EMPTY;
				// le corps se tourne vers la direction de la technique (celle des coups et des effets), le regard reste libre
				float headYaw = state.bodyRot + state.yRot;
				state.bodyRot = Mth.rotLerp(techWeight, state.bodyRot, tech.yaw());
				state.yRot = Mth.clamp(Mth.wrapDegrees(headYaw - state.bodyRot), -85.0F, 85.0F);
			}
		}

		// Nitoryu / Santoryu sortis : la main gauche tient le 2e sabre (dessiné par Minecraft comme un objet en main)
		if (held >= 1) {
			state.rightHandItemStack = swords[0];
			mc.getItemModelResolver().updateForLiving(state.rightHandItemState, swords[0], ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, p);
			if (state.rightArmPose == HumanoidModel.ArmPose.EMPTY) state.rightArmPose = HumanoidModel.ArmPose.ITEM;
		}
		if (held >= 2) {
			state.leftHandItemStack = swords[1];
			mc.getItemModelResolver().updateForLiving(state.leftHandItemState, swords[1], ItemDisplayContext.THIRD_PERSON_LEFT_HAND, p);
			if (state.leftArmPose == HumanoidModel.ArmPose.EMPTY) state.leftArmPose = HumanoidModel.ArmPose.ITEM;
		}

		float[] sway = Sway.of(p, state, partial);
		SwordView view = new SwordView(swords, profiles, items, hip, back, st, style, held, anim, tick, weight, sway[0], sway[1],
				!state.chestEquipment.isEmpty(), state.skin.model() == net.minecraft.world.entity.player.PlayerModelType.SLIM);
		view.entityId = p.getId();
		if (techAnim != null) {
			view.techAnim = techAnim;
			view.techTick = techTick;
			view.techWeight = techWeight;
			view.techSwords = Math.min(n, tech.def().swords());
		}
		return view;
	}

	/** Technique en cours et visible (poids du mélange non nul). */
	public boolean inTechnique() {
		return this.techAnim != null && this.techWeight > 0.0F;
	}

	static SwordMoves.Anim drawAnim(SwordStyle style, boolean back) {
		if (back) return SwordMoves.BACK_DRAW;
		return switch (style) {
			case ITTORYU -> SwordMoves.ITTORYU_DRAW;
			case NITORYU -> SwordMoves.NITORYU_DRAW;
			case SANTORYU -> SwordMoves.SANTORYU_DRAW;
		};
	}

	static SwordMoves.Anim sheatheAnim(SwordStyle style, boolean back) {
		if (back) return SwordMoves.BACK_SHEATHE;
		return switch (style) {
			case ITTORYU -> SwordMoves.ITTORYU_SHEATHE;
			case NITORYU -> SwordMoves.NITORYU_SHEATHE;
			case SANTORYU -> SwordMoves.SANTORYU_SHEATHE;
		};
	}

	static float smooth(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}

	/** Valeur de l'animation à l'instant tick (interpolée entre deux ticks). */
	public float sample(int index) {
		int i = (int) Math.floor(this.tick);
		float f = this.tick - i;
		float a = this.anim.get(i, index), b = this.anim.get(i + 1, index);
		return a + (b - a) * f;
	}

	/**
	 * Pose (a, b, w, f, p) du sabre k à l'instant tick. a et b sont des numéros de pose : interpolés seulement si les deux
	 * ticks parlent des mêmes poses (sinon la pose du tick le plus proche ; le passage est continu par construction).
	 */
	public float[] swordKeys(int k) {
		return keys(this.anim::get, this.tick, 11 + 5 * k);
	}

	/** Même chose pendant une technique (colonnes des sabres de TechAnim). */
	public float[] techKeys(int k) {
		return keys(this.techAnim::row, this.techTick * this.techAnim.rate, TechAnim.SWORDS + 5 * k);
	}

	private interface Table {
		float get(int tick, int index);
	}

	private static float[] keys(Table table, float tick, int base) {
		int i = (int) Math.floor(tick);
		float f = tick - i;
		float a0 = table.get(i, base), b0 = table.get(i, base + 1);
		float a1 = table.get(i + 1, base), b1 = table.get(i + 1, base + 1);
		float[] out = new float[5];
		if (a0 == a1 && b0 == b1) {
			out[0] = a0;
			out[1] = b0;
			for (int j = 2; j < 5; j++) out[j] = table.get(i, base + j) + (table.get(i + 1, base + j) - table.get(i, base + j)) * f;
		} else {
			int t = f < 0.5F ? i : i + 1;
			for (int j = 0; j < 5; j++) out[j] = table.get(t, base + j);
		}
		return out;
	}

	// ------------------------------------------------------------------ balancement des fourreaux

	/**
	 * Ressort amorti par joueur : les fourreaux traînent derrière les accélérations (avancer : la pointe recule et
	 * remonte ; tourner : elle part de l'autre côté) et rebondissent au pas.
	 */
	static final class Sway {
		private static final Map<Integer, Sway> ALL = new HashMap<>();
		float pitch, yaw, vPitch, vYaw;
		double lastTime = Double.NaN;
		float lastBodyRot;

		static float[] of(Player p, AvatarRenderState state, float partial) {
			Sway s = ALL.computeIfAbsent(p.getId(), k -> new Sway());
			double now = p.level().getGameTime() + (double) partial;
			if (ALL.size() > 256) ALL.keySet().removeIf(id -> p.level().getEntity(id) == null);
			if (Double.isNaN(s.lastTime) || now - s.lastTime > 10.0 || now < s.lastTime) {
				s.lastTime = now;
				s.lastBodyRot = state.bodyRot;
				return new float[] {s.pitch, s.yaw};
			}
			float dt = (float) (now - s.lastTime);
			if (dt <= 0.0F) return new float[] {s.pitch, s.yaw};
			s.lastTime = now;
			// vitesse dans le repère du corps (blocs par tick)
			Vec3 v = p.getDeltaMovement();
			float yawRad = state.bodyRot * Mth.DEG_TO_RAD;
			float forward = (float) (-v.x * Mth.sin(yawRad) + v.z * Mth.cos(yawRad));
			float turn = Mth.wrapDegrees(state.bodyRot - s.lastBodyRot) / Math.max(dt, 1e-3F);
			s.lastBodyRot = state.bodyRot;
			float step = Mth.sin(state.walkAnimationPos * 0.6662F * 2.0F) * Math.min(1.0F, state.walkAnimationSpeed);
			float targetPitch = Mth.clamp(forward * 34.0F, -9.0F, 9.0F) + step * 2.2F + (p.onGround() ? 0.0F : (float) -v.y * 10.0F);
			float targetYaw = Mth.clamp(-turn * 0.35F, -10.0F, 10.0F);
			// ressort critique amorti, intégré par petits pas
			float t = dt;
			while (t > 0.0F) {
				float h = Math.min(0.25F, t);
				t -= h;
				s.vPitch += ((targetPitch - s.pitch) * 0.55F - s.vPitch * 0.9F) * h;
				s.vYaw += ((targetYaw - s.yaw) * 0.55F - s.vYaw * 0.9F) * h;
				s.pitch += s.vPitch * h;
				s.yaw += s.vYaw * h;
			}
			s.pitch = Mth.clamp(s.pitch, -12.0F, 12.0F);
			s.yaw = Mth.clamp(s.yaw, -12.0F, 12.0F);
			return new float[] {s.pitch, s.yaw};
		}

		static void clear() {
			ALL.clear();
		}
	}
}
