package minepiece.noah.client.ope;

import java.util.Map;

import minepiece.noah.ability.ope.OpeCut;
import minepiece.noah.client.mixin.ModelPartChildrenAccessor;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/**
 * Amputate (Ope Ope no Mi) : une créature coupée flotte en morceaux. Chaque grande pièce du modèle (tête, corps, bras,
 * jambes ; pattes, ailes...) s'écarte un peu du centre, monte, flotte doucement et penche, puis tout se recolle à la fin.
 * Marche avec tous les modèles : on déplace les pièces racines du modèle juste après son animation (mixin/OpeCutModelMixin),
 * avec un décalage tiré du nom de la pièce : l'armure, qui a les mêmes noms de pièces, suit les morceaux.
 */
public final class OpeCutPose {
	/** Âge de la découpe (ticks), temps restant (ticks), graine ; absent (NONE) si l'entité n'est pas coupée. */
	public static final RenderStateDataKey<float[]> CUT = RenderStateDataKey.create(() -> "minepiece ope cut");
	public static final float[] NONE = new float[0];

	private OpeCutPose() {}

	/** Données de rendu d'une entité (extractRenderState). */
	public static float[] data(LivingEntity e, float partial) {
		Long v = e.getAttached(OpeCut.TYPE);
		if (v == null) {
			return NONE;
		}
		double now = e.level().getGameTime() + partial;
		return new float[] {(float) (now - OpeCut.start(v)), (float) (OpeCut.end(v) - now), e.getId() & 0xFFFF};
	}

	/** Écarte les morceaux (appelé après model.setupAnim). */
	public static void apply(ModelPart root, float[] d) {
		if (d == null || d.length < 3) {
			return;
		}
		float age = d[0], remain = d[1];
		int seed = (int) d[2];
		float split = (float) (OpeFx.ease(Mth.clamp(age / OpeCut.SPLIT, 0.0F, 1.0F)) * OpeFx.ease(Mth.clamp(remain / OpeCut.REJOIN, 0.0F, 1.0F)));
		if (split <= 0.001F) {
			return;
		}
		Map<String, ModelPart> parts = ((ModelPartChildrenAccessor) (Object) root).minepiece$children();
		// modèles enveloppés dans une seule pièce (« body » qui porte tout) : on descend jusqu'aux vraies pièces
		for (int depth = 0; parts.size() == 1 && depth < 3; depth++) {
			ModelPart only = parts.values().iterator().next();
			parts = ((ModelPartChildrenAccessor) (Object) only).minepiece$children();
		}
		if (parts.size() < 2) {
			return;
		}
		float cx = 0, cy = 0, cz = 0;
		for (ModelPart p : parts.values()) {
			cx += p.x;
			cy += p.y;
			cz += p.z;
		}
		cx /= parts.size();
		cy /= parts.size();
		cz /= parts.size();
		for (Map.Entry<String, ModelPart> en : parts.entrySet()) {
			ModelPart p = en.getValue();
			int h = en.getKey().hashCode() * 0x9E3779B1 + seed * 0x85EBCA6B;
			float r1 = rnd(h), r2 = rnd(h + 1), r3 = rnd(h + 2), r4 = rnd(h + 3), r5 = rnd(h + 4);
			// direction : loin du centre du modèle (un peu au hasard), jamais vers le sol (y du modèle vers le bas)
			float dx = p.x - cx + (r1 - 0.5F) * 6.0F, dy = Math.min(p.y - cy, 1.0F) + (r2 - 0.5F) * 4.0F, dz = p.z - cz + (r3 - 0.5F) * 6.0F;
			float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
			if (len < 1.0E-3F) {
				dx = r1 - 0.5F;
				dz = r3 - 0.5F;
				len = Mth.sqrt(dx * dx + dz * dz) + 1.0E-3F;
			}
			float mag = split * (2.5F + 3.0F * r4);
			float bob = split * Mth.sin(age * 0.16F + r5 * Mth.TWO_PI) * 0.9F;
			p.x += dx / len * mag;
			p.y += dy / len * mag - split * 2.0F + bob;
			p.z += dz / len * mag;
			p.xRot += split * ((r2 - 0.5F) * 0.7F + 0.08F * Mth.sin(age * 0.11F + r1 * 6.0F));
			p.yRot += split * (r5 - 0.5F) * 0.5F;
			p.zRot += split * ((r3 - 0.5F) * 0.7F + 0.08F * Mth.cos(age * 0.13F + r4 * 6.0F));
		}
	}

	/** Nombre pseudo-aléatoire 0..1 tiré d'un entier (stable d'une image à l'autre). */
	private static float rnd(int h) {
		h ^= h >>> 16;
		h *= 0x7FEB352D;
		h ^= h >>> 15;
		h *= 0x846CA68B;
		h ^= h >>> 16;
		return (h & 0xFFFFFF) / (float) 0x1000000;
	}
}
