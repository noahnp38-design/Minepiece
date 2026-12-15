package minepiece.noah.mixin;

import minepiece.noah.data.RaceEffects;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Réduit de 8 % les dégâts reçus par les Lunariens dont la flamme est allumée (RaceEffects.LUNARIAN_DAMAGE_FACTOR). */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
	@ModifyVariable(
			method = "hurtServer(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)Z",
			at = @At("HEAD"),
			argsOnly = true)
	private float minepiece$lunarianResistance(float amount, ServerLevel level, DamageSource source) {
		// Les dégâts qui ignorent tout (vide, /kill) ne sont pas réduits.
		if (amount <= 0.0F || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return amount;
		}
		if ((Object) this instanceof ServerPlayer player) {
			if (RaceEffects.lunarianFlameLit(player)) {
				level.sendParticles(ParticleTypes.SMALL_FLAME, player.getX(), player.getY() + 1.0, player.getZ(),
						4, 0.25, 0.4, 0.25, 0.02);
				return amount * RaceEffects.LUNARIAN_DAMAGE_FACTOR;
			}
		}
		return amount;
	}

	/** Spider (Supa Supa no Mi) : pendant la garde, -85 % de dégâts physiques et l'attaquant se coupe. Une seule fois par coup. */
	@ModifyVariable(
			method = "hurtServer(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)Z",
			at = @At("HEAD"),
			argsOnly = true)
	private float minepiece$supaSpider(float amount, ServerLevel level, DamageSource source) {
		return minepiece.noah.ability.supa.SupaAbilities.modifyDamage((LivingEntity) (Object) this, level, source, amount);
	}

	/** Ushi Ushi no Mi : -20 % de dégâts reçus en forme hybride, -25 % en forme girafe. */
	@ModifyVariable(
			method = "hurtServer(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)Z",
			at = @At("HEAD"),
			argsOnly = true)
	private float minepiece$giraffeResistance(float amount, ServerLevel level, DamageSource source) {
		return minepiece.noah.ability.giraffe.GiraffeAbilities.modifyDamage((LivingEntity) (Object) this, level, source, amount);
	}

	/** Yami Yami no Mi : les ténèbres attirent tout, même la douleur (dégâts reçus x painMultiplier, config). */
	@ModifyVariable(
			method = "hurtServer(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)Z",
			at = @At("HEAD"),
			argsOnly = true)
	private float minepiece$yamiPain(float amount, ServerLevel level, DamageSource source) {
		return minepiece.noah.ability.yami.YamiAbilities.modifyDamage((LivingEntity) (Object) this, source, amount);
	}

	/** Stats du joueur attaquant (Épée, Pistolet, Fruit, Mêlée), voir stats/StatSystem. */
	@ModifyVariable(
			method = "hurtServer(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)Z",
			at = @At("HEAD"),
			argsOnly = true)
	private float minepiece$attackerStats(float amount, ServerLevel level, DamageSource source) {
		return minepiece.noah.stats.StatSystem.modifyDamage((LivingEntity) (Object) this, level, source, amount);
	}

	/** Haki de l'Armement : coups de poing durcis (bonus), résistance physique du porteur. */
	@ModifyVariable(
			method = "hurtServer(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)Z",
			at = @At("HEAD"),
			argsOnly = true)
	private float minepiece$busoshoku(float amount, ServerLevel level, DamageSource source) {
		return minepiece.noah.haki.Busoshoku.modifyDamage((LivingEntity) (Object) this, level, source, amount);
	}

	/** Gear 5 : -30 % de dégâts reçus transformé, +60 % de dégâts physiques infligés (Gear5Config). */
	@ModifyVariable(
			method = "hurtServer(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)Z",
			at = @At("HEAD"),
			argsOnly = true)
	private float minepiece$gear5(float amount, ServerLevel level, DamageSource source) {
		return minepiece.noah.ability.gomu.gear5.Gear5Abilities.modifyDamage((LivingEntity) (Object) this, level, source, amount);
	}

	/** Bara Bara no Mi : les lames passent entre les morceaux du corps (sauf Haki de l'Armement). */
	@ModifyVariable(
			method = "hurtServer(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)Z",
			at = @At("HEAD"),
			argsOnly = true)
	private float minepiece$baraSlash(float amount, ServerLevel level, DamageSource source) {
		return minepiece.noah.ability.bara.BaraAbilities.modifyDamage((LivingEntity) (Object) this, level, source, amount);
	}
}
