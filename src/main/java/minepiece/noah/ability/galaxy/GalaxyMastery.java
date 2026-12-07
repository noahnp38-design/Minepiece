package minepiece.noah.ability.galaxy;

import minepiece.noah.haki.HakiConfig;
import minepiece.noah.haki.HakiData;
import minepiece.noah.haki.HakiKo;
import minepiece.noah.network.HakiEventPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Galaxy Impact : réservé aux maîtres du Haki. Il faut le Haki des Rois éveillé et une maîtrise avancée du Haki de
 * l'Armement (GalaxyConfig : galaxyImpactRequireKing, galaxyImpactMinArmament) ; refus propre, avant toute recharge.
 * À l'impact, le Haki des Rois met hors combat les êtres faibles de la zone (mêmes règles que le Haki des Rois du joueur :
 * Haoshoku), les puissants y résistent.
 */
public final class GalaxyMastery {
	private GalaxyMastery() {}

	/** Le joueur maîtrise-t-il assez le Haki ? Sinon, message en barre d'action et false. */
	public static boolean check(ServerPlayer p) {
		GalaxyConfig cfg = GalaxyConfig.get();
		if (cfg.galaxyImpactRequireKing && HakiData.mastery(p, HakiData.KING) < 1) {
			p.sendSystemMessage(Component.translatable("message.minepiece.galaxy.need_king"), true);
			return false;
		}
		int arm = HakiData.mastery(p, HakiData.ARM);
		if (arm < cfg.galaxyImpactMinArmament) {
			p.sendSystemMessage(Component.translatable("message.minepiece.galaxy.need_armament", cfg.galaxyImpactMinArmament, arm), true);
			return false;
		}
		return true;
	}

	/** Le Haki des Rois libéré à l'impact : KO des faibles dans le rayon, simple pression sur les autres. */
	static void knockOut(ServerLevel level, ServerPlayer owner, Vec3 center, double radius) {
		HakiConfig cfg = HakiConfig.get();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius, radius * 0.75, radius),
				e -> GalaxyImpact.canTarget(owner, e) && e.distanceToSqr(center) <= radius * radius)) {
			if (!e.isAlive() || HakiKo.isKo(e)) {
				continue;
			}
			if (e instanceof ServerPlayer tp) {
				ServerPlayNetworking.send(tp, new HakiEventPayload(HakiEventPayload.PRESSURE, 1));
				int other = HakiData.mastery(tp, HakiData.ARM) + HakiData.mastery(tp, HakiData.OBS);
				if (HakiData.mastery(tp, HakiData.KING) < 1 && !tp.isCreative() && cfg.kingKoPlayers && other < 5) {
					HakiKo.knockOut(tp, cfg.kingKoTicks / 2);
				}
				continue;
			}
			if (isBoss(e) || e.getMaxHealth() > cfg.kingHoldKoHealth) {
				e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 60, 1), owner);
				continue;
			}
			HakiKo.knockOut(e, cfg.kingKoTicks);
		}
	}

	private static boolean isBoss(LivingEntity e) {
		EntityType<?> t = e.getType();
		return t == EntityTypes.ENDER_DRAGON || t == EntityTypes.WITHER || t == EntityTypes.WARDEN || t == EntityTypes.ELDER_GUARDIAN;
	}
}
