package minepiece.noah.client.render;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;

/**
 * Géométrie commune des PNJ / boss « façon skin Minecraft » (Roger, Barbe Blanche, Morgan, Kuro) : exactement les
 * cubes et la disposition UV d'un skin joueur 64 x 64 (bras larges), avec la seconde couche (chapeau, veste, manches,
 * pantalon). Seule différence avec le joueur vanilla : le corps pivote aux hanches (y = 12) pour que le buste puisse
 * s'incliner ; la tête et les bras suivent avec {@link Model#lean}.
 *
 * Les accessoires en 3D (cape articulée, col évasé, épaulettes, muscles, chapeau, armes…) sont un second modèle au
 * même squelette ({@link #skeleton()}), texture « _extras » 128 x 128, dessiné par SkinExtrasLayer : il est animé par
 * le même code, donc il suit exactement le skin. La cape est en trois parties animées : body > cape (pan haut) >
 * cape_lower (pan bas + ourlet) et cape > wing_right / wing_left (rabats qui enveloppent les épaules) ; ces parties
 * existent (vides) sur le skin aussi. Les textures sont générées par tools/MakeSkins.java, qui reprend les UV ci-dessous.
 */
public final class SkinMesh {
	public static final float HIPS_Y = 12.0F;
	/** Point d'attache de la cape : haut du dos (repère du corps, qui pivote aux hanches). */
	public static final PartPose CAPE_POSE = PartPose.offset(0.0F, -12.0F, 2.6F);
	/** Taille de la texture des accessoires. */
	public static final int EXTRAS_SIZE = 128;

	private SkinMesh() {}

	/** Le maillage du skin. Les parties sont : head, body (> cape > …), right_arm, left_arm, right_leg, left_leg. */
	public static MeshDefinition create() {
		return build(true);
	}

	/** Le même maillage avec des bras fins (3 pixels de large, UV du skin « slim » vanilla), même point d'attache. */
	public static MeshDefinition createSlim() {
		MeshDefinition mesh = build(true);
		PartDefinition root = mesh.getRoot();
		CubeDeformation outer = new CubeDeformation(0.25F);
		root.addOrReplaceChild("right_arm", CubeListBuilder.create()
				.texOffs(40, 16).addBox(-2.0F, -2.0F, -2.0F, 3.0F, 12.0F, 4.0F)
				.texOffs(40, 32).addBox(-2.0F, -2.0F, -2.0F, 3.0F, 12.0F, 4.0F, outer), PartPose.offset(-5.0F, 2.0F, 0.0F));
		root.addOrReplaceChild("left_arm", CubeListBuilder.create()
				.texOffs(32, 48).addBox(-1.0F, -2.0F, -2.0F, 3.0F, 12.0F, 4.0F)
				.texOffs(48, 48).addBox(-1.0F, -2.0F, -2.0F, 3.0F, 12.0F, 4.0F, outer), PartPose.offset(5.0F, 2.0F, 0.0F));
		return mesh;
	}

	/** Le même squelette sans aucun cube : base des modèles d'accessoires. */
	public static MeshDefinition skeleton() {
		return build(false);
	}

	private static MeshDefinition build(boolean skin) {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		CubeDeformation hat = new CubeDeformation(0.5F);
		CubeDeformation outer = new CubeDeformation(0.25F);
		root.addOrReplaceChild("head", !skin ? CubeListBuilder.create() : CubeListBuilder.create()
				.texOffs(0, 0).addBox(-4.0F, -8.0F, -4.0F, 8.0F, 8.0F, 8.0F)
				.texOffs(32, 0).addBox(-4.0F, -8.0F, -4.0F, 8.0F, 8.0F, 8.0F, hat), PartPose.ZERO);
		PartDefinition body = root.addOrReplaceChild("body", !skin ? CubeListBuilder.create() : CubeListBuilder.create()
				.texOffs(16, 16).addBox(-4.0F, -12.0F, -2.0F, 8.0F, 12.0F, 4.0F)
				.texOffs(16, 32).addBox(-4.0F, -12.0F, -2.0F, 8.0F, 12.0F, 4.0F, outer), PartPose.offset(0.0F, HIPS_Y, 0.0F));
		PartDefinition cape = body.addOrReplaceChild("cape", CubeListBuilder.create(), CAPE_POSE);
		cape.addOrReplaceChild("cape_lower", CubeListBuilder.create(), PartPose.ZERO);
		cape.addOrReplaceChild("wing_right", CubeListBuilder.create(), PartPose.ZERO);
		cape.addOrReplaceChild("wing_left", CubeListBuilder.create(), PartPose.ZERO);
		root.addOrReplaceChild("right_arm", !skin ? CubeListBuilder.create() : CubeListBuilder.create()
				.texOffs(40, 16).addBox(-3.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F)
				.texOffs(40, 32).addBox(-3.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F, outer), PartPose.offset(-5.0F, 2.0F, 0.0F));
		root.addOrReplaceChild("left_arm", !skin ? CubeListBuilder.create() : CubeListBuilder.create()
				.texOffs(32, 48).addBox(-1.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F)
				.texOffs(48, 48).addBox(-1.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F, outer), PartPose.offset(5.0F, 2.0F, 0.0F));
		root.addOrReplaceChild("right_leg", !skin ? CubeListBuilder.create() : CubeListBuilder.create()
				.texOffs(0, 16).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F)
				.texOffs(0, 32).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F, outer), PartPose.offset(-1.9F, 12.0F, 0.0F));
		root.addOrReplaceChild("left_leg", !skin ? CubeListBuilder.create() : CubeListBuilder.create()
				.texOffs(16, 48).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F)
				.texOffs(0, 48).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F, outer), PartPose.offset(1.9F, 12.0F, 0.0F));
		return mesh;
	}

	// ------------------------------------------------------------------ cape commune

	/**
	 * Une cape / un manteau porté sur les épaules.
	 * @param w largeur (≤ 20), upper / lower : longueur des pans haut (≤ 22) et bas (≤ 14, ourlet compris),
	 * wing : longueur des rabats d'épaule (≤ 10), collarW / collarH : col (≤ 14 x 8), collarTilt : col renversé en arrière.
	 */
	public record Coat(int w, int upper, int lower, int wing, int collarW, int collarH, float collarTilt) {}

	/*
	 * UV de la cape (texture 128 x 128), repris par tools/MakeSkins.java :
	 *   pan haut (0, 0) ; pan bas (0, 24) ; ourlet (0, 40) ; rabats (0, 44) et (12, 44) ;
	 *   col : dos (24, 44), côtés (56, 44) et (68, 44) ; épaulette : plaque (80, 44), franges (80, 51).
	 * Tout ce qui est propre au personnage commence en v = 60 (ou en u ≥ 48 pour v < 44).
	 */
	public static void coat(MeshDefinition mesh, Coat c) {
		PartDefinition root = mesh.getRoot();
		PartDefinition body = root.getChild("body");
		float hw = c.w / 2.0F;
		PartDefinition cape = body.addOrReplaceChild("cape", CubeListBuilder.create()
				.texOffs(0, 0).addBox(-hw, 0.0F, 0.0F, c.w, c.upper, 1.0F), CAPE_POSE);
		cape.addOrReplaceChild("cape_lower", CubeListBuilder.create()
				.texOffs(0, 24).addBox(-hw, 0.0F, 0.0F, c.w, c.lower, 1.0F)
				.texOffs(0, 40).addBox(-hw, c.lower - 1.0F, -0.5F, c.w, 1.0F, 2.0F, new CubeDeformation(0.15F)),
				PartPose.offset(0.0F, c.upper, 0.0F));
		// rabats : pans latéraux qui partent vers l'avant et enveloppent l'extérieur des épaules
		cape.addOrReplaceChild("wing_right", CubeListBuilder.create()
				.texOffs(0, 44).addBox(-1.0F, 0.0F, -4.0F, 1.0F, c.wing, 4.0F), PartPose.offset(-hw, 0.0F, 0.6F));
		cape.addOrReplaceChild("wing_left", CubeListBuilder.create()
				.texOffs(12, 44).addBox(0.0F, 0.0F, -4.0F, 1.0F, c.wing, 4.0F), PartPose.offset(hw, 0.0F, 0.6F));
		// col évasé : dos renversé en arrière et deux côtés qui reviennent vers l'avant autour de la nuque
		float cw = c.collarW / 2.0F;
		PartDefinition collar = body.addOrReplaceChild("collar", CubeListBuilder.create()
				.texOffs(24, 44).addBox(-cw, -c.collarH, 0.0F, c.collarW, c.collarH, 1.0F),
				PartPose.offsetAndRotation(0.0F, -11.6F, 2.5F, -c.collarTilt, 0.0F, 0.0F));
		collar.addOrReplaceChild("collar_right", CubeListBuilder.create()
				.texOffs(56, 44).addBox(-4.0F, -c.collarH, 0.0F, 4.0F, c.collarH, 1.0F),
				PartPose.offsetAndRotation(-cw, 0.0F, 0.0F, 0.0F, -0.95F, 0.12F));
		collar.addOrReplaceChild("collar_left", CubeListBuilder.create()
				.texOffs(68, 44).addBox(0.0F, -c.collarH, 0.0F, 4.0F, c.collarH, 1.0F),
				PartPose.offsetAndRotation(cw, 0.0F, 0.0F, 0.0F, 0.95F, -0.12F));
		// épaulettes à franges
		root.getChild("right_arm").addOrReplaceChild("epaulette", CubeListBuilder.create()
				.texOffs(80, 44).addBox(-3.5F, -2.8F, -2.5F, 5.0F, 1.0F, 5.0F)
				.texOffs(80, 51).addBox(-3.5F, -1.8F, -2.5F, 5.0F, 2.0F, 5.0F, new CubeDeformation(0.1F)), PartPose.ZERO);
		root.getChild("left_arm").addOrReplaceChild("epaulette", CubeListBuilder.create()
				.texOffs(80, 44).addBox(-1.5F, -2.8F, -2.5F, 5.0F, 1.0F, 5.0F)
				.texOffs(80, 51).addBox(-1.5F, -1.8F, -2.5F, 5.0F, 2.0F, 5.0F, new CubeDeformation(0.1F)), PartPose.ZERO);
	}

	/**
	 * Muscles en relief : deltoïdes et biceps sur les deux bras (UV deltoïde (u, v) 4 x 4 x 4, biceps (u + 16, v) 3 x 3 x 1),
	 * et pectoraux (UV (pu, pv) 4 x 3 x 1) si pu ≥ 0.
	 */
	public static void muscles(MeshDefinition mesh, int u, int v, int pu, int pv) {
		PartDefinition root = mesh.getRoot();
		CubeDeformation bulge = new CubeDeformation(0.45F);
		root.getChild("right_arm").addOrReplaceChild("muscle", CubeListBuilder.create()
				.texOffs(u, v).addBox(-3.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F, bulge)
				.texOffs(u + 16, v).addBox(-2.5F, 1.5F, -2.9F, 3.0F, 3.0F, 1.0F), PartPose.ZERO);
		root.getChild("left_arm").addOrReplaceChild("muscle", CubeListBuilder.create()
				.texOffs(u, v).addBox(-1.0F, -2.0F, -2.0F, 4.0F, 4.0F, 4.0F, bulge)
				.texOffs(u + 16, v).addBox(-0.5F, 1.5F, -2.9F, 3.0F, 3.0F, 1.0F), PartPose.ZERO);
		if (pu >= 0) {
			// pectoraux : un plastron plat et large (moitié gauche en miroir), à peine en relief sur le torse
			CubeDeformation flat = new CubeDeformation(0.0F, 0.0F, -0.3F);
			root.getChild("body").addOrReplaceChild("pecs", CubeListBuilder.create()
					.texOffs(pu, pv).addBox(-4.0F, -11.6F, -2.95F, 4.0F, 3.0F, 1.0F, flat)
					.mirror().texOffs(pu, pv).addBox(0.0F, -11.6F, -2.95F, 4.0F, 3.0F, 1.0F, flat), PartPose.ZERO);
		}
	}

	/** Modèle de base : accès aux six membres, cape et inclinaison du buste aux hanches. */
	public abstract static class Model<S extends LivingEntityRenderState> extends EntityModel<S> {
		protected final ModelPart head;
		protected final ModelPart body;
		protected final ModelPart cape;
		protected final ModelPart capeLower;
		protected final ModelPart wingRight;
		protected final ModelPart wingLeft;
		protected final ModelPart rightArm;
		protected final ModelPart leftArm;
		protected final ModelPart rightLeg;
		protected final ModelPart leftLeg;
		/** Angles de la cape, calculés par {@link #swingCape}, appliqués par {@link #lean}. */
		private float capeSwing, lowerSwing, wingSplay;

		protected Model(ModelPart root) {
			super(root);
			this.head = root.getChild("head");
			this.body = root.getChild("body");
			this.cape = this.body.getChild("cape");
			this.capeLower = this.cape.getChild("cape_lower");
			this.wingRight = this.cape.getChild("wing_right");
			this.wingLeft = this.cape.getChild("wing_left");
			this.rightArm = root.getChild("right_arm");
			this.leftArm = root.getChild("left_arm");
			this.rightLeg = root.getChild("right_leg");
			this.leftLeg = root.getChild("left_leg");
		}

		public ModelPart rightArm() {
			return this.rightArm;
		}

		/** Tête et bras suivent le regard et la marche « classiques » d'un joueur. */
		protected void lookAndWalk(S s, float stride, float legAmp, float armAmp) {
			this.head.yRot = s.yRot * Mth.DEG_TO_RAD;
			this.head.xRot = s.xRot * Mth.DEG_TO_RAD;
			float pos = s.walkAnimationPos * stride;
			float amp = Math.min(1.0F, s.walkAnimationSpeed);
			float swing = Mth.cos(pos);
			this.rightLeg.xRot = swing * legAmp * amp;
			this.leftLeg.xRot = -swing * legAmp * amp;
			this.rightArm.xRot = -swing * armAmp * amp;
			this.leftArm.xRot = swing * armAmp * amp;
		}

		/**
		 * La cape se soulève avec la vitesse : le pan haut un peu, le pan bas davantage et avec un temps de retard
		 * (ondulation), les rabats s'écartent. « extra » soulève le tout (course, chute…).
		 */
		protected void swingCape(S s, float extra) {
			float amp = Math.min(1.0F, s.walkAnimationSpeed);
			float t = s.ageInTicks;
			float step = Math.abs(Mth.sin(s.walkAnimationPos * 0.6F)) * amp;
			this.capeSwing = 0.05F + amp * 0.35F + step * 0.06F + Mth.sin(t * 0.08F) * 0.02F + extra * 0.6F;
			this.lowerSwing = 0.04F + amp * 0.4F + Math.abs(Mth.sin(s.walkAnimationPos * 0.6F - 0.8F)) * 0.12F * amp
					+ Mth.sin(t * 0.11F + 1.3F) * 0.035F + extra * 0.5F;
			this.wingSplay = 0.04F + amp * 0.12F + Mth.sin(t * 0.07F) * 0.015F;
		}

		/** Tourne le buste de « t » radians autour de la verticale : les épaules suivent (comme le joueur vanilla). */
		protected void twist(float t) {
			this.body.yRot += t;
			float c = Mth.cos(t), sn = Mth.sin(t);
			for (ModelPart arm : new ModelPart[] {this.rightArm, this.leftArm}) {
				float x = arm.x, z = arm.z;
				arm.x = x * c + z * sn;
				arm.z = -x * sn + z * c;
				arm.yRot += t;
			}
		}

		/**
		 * Incline le buste de « lean » (radians, > 0 vers l'avant) autour des hanches et abaisse le haut du corps de
		 * « drop » : la tête et les épaules suivent (rotation des bras comprise), la cape reste pendante.
		 * À appeler en dernier.
		 */
		protected void lean(float lean, float drop) {
			this.body.xRot += lean;
			this.body.y += drop;
			follow(this.head, lean, drop);
			follow(this.rightArm, lean, drop);
			follow(this.leftArm, lean, drop);
			this.rightArm.xRot += lean;
			this.leftArm.xRot += lean;
			this.cape.xRot = Math.max(0.03F, this.capeSwing - this.body.xRot);
			this.capeLower.xRot = Math.max(-0.05F, this.lowerSwing);
			this.wingRight.yRot = this.wingSplay;
			this.wingRight.zRot = this.wingSplay * 0.5F;
			this.wingLeft.yRot = -this.wingSplay;
			this.wingLeft.zRot = -this.wingSplay * 0.5F;
		}

		private static void follow(ModelPart part, float lean, float drop) {
			float dy = part.y - HIPS_Y;
			float dz = part.z;
			part.y = HIPS_Y + drop + dy * Mth.cos(lean) - dz * Mth.sin(lean);
			part.z = dy * Mth.sin(lean) + dz * Mth.cos(lean);
		}
	}
}
