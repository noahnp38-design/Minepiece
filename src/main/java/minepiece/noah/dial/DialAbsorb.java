package minepiece.noah.dial;

import minepiece.noah.MinePiece;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Absorption des coups par un Dial en posture (appelé par PlayerDialMixin, dans Player.actuallyHurt, APRÈS le temps
 * d'invulnérabilité et AVANT l'armure : un coup n'est donc compté qu'une fois, même en rafale).
 *  - Impact, Reject : coups physiques (corps à corps, projectiles, explosions) reçus DE FACE ;
 *  - Axe : coups tranchants (épées, haches, sabres du mod) reçus de face ;
 *  - Flame : dégâts de feu (même sans direction : on boit les flammes qui brûlent).
 * Le Dial absorbe une part du coup (40 %, 60 % pour le feu) dans la limite de la place qui lui reste : jamais
 * d'invulnérabilité. Les dégâts venus d'un Dial (tag minepiece:dial_attacks) ne s'absorbent jamais : pas de boucle
 * Impact / Reject entre deux joueurs.
 */
public final class DialAbsorb {
	private DialAbsorb() {}

	/** Sabres du mod (tag des sabres équipables) : comptent comme coups tranchants. */
	private static final TagKey<Item> MOD_SWORDS = TagKey.create(Registries.ITEM, MinePiece.id("equipable_swords"));

	public static float absorb(Player player, DamageSource src, float amount) {
		if (!(player instanceof ServerPlayer p) || amount <= 0.0F) {
			return amount;
		}
		DialRuntime.Active a = DialRuntime.active(p);
		if (a == null || a.start.act() != DialData.ACT_ABSORB || src.is(DialCombat.DIAL_ATTACKS)
				|| src.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return amount;
		}
		ItemStack stack = a.source.stack(p);
		DialType t = Dials.type(stack);
		if (t != a.type) {
			return amount;
		}
		float share;
		float gain;
		switch (t) {
			case IMPACT, REJECT -> {
				if (!physical(src) || !frontal(p, src, false)) {
					return amount;
				}
				share = DialRules.ABSORB_SHARE;
				gain = 1.0F;
			}
			case AXE -> {
				if (!slash(src) || !frontal(p, src, false)) {
					return amount;
				}
				share = DialRules.ABSORB_SHARE;
				gain = 2.5F;
			}
			case FLAME -> {
				if (!src.is(DamageTypeTags.IS_FIRE) || !frontal(p, src, true)) {
					return amount;
				}
				share = DialRules.FLAME_ABSORB_SHARE;
				gain = 2.0F;
			}
			default -> {
				return amount;
			}
		}
		DialData d = Dials.data(stack);
		float room = t.capacity - d.energy();
		if (room <= 1.0E-3F) {
			return amount;
		}
		float absorbed = Math.min(amount * share, room / gain);
		Dials.set(stack, d.withEnergy(Math.min(t.capacity, d.energy() + absorbed * gain)));
		Dials.changed(p, a.source);
		ServerLevel level = (ServerLevel) p.level();
		Vec3 at = DialCombat.emission(p, a.source);
		level.playSound(null, at.x, at.y, at.z, t == DialType.FLAME ? DialSounds.FLAME_ABSORB : DialSounds.ABSORB,
				net.minecraft.sounds.SoundSource.PLAYERS, 0.9F, 0.9F + level.getRandom().nextFloat() * 0.2F);
		DialNet.fx(level, DialNet.FX_ABSORB, p, t, at, p.getLookAngle(), Math.min(1.0F, absorbed / 6.0F));
		if (Dials.isFull(stack)) {
			p.sendSystemMessage(net.minecraft.network.chat.Component.translatable("message.minepiece.dial.full"), true);
		}
		return amount - absorbed;
	}

	/** Coup physique : porté par une créature ou un projectile, ou une explosion ; ni feu, ni magie, ni chute. */
	static boolean physical(DamageSource src) {
		if (src.is(DamageTypeTags.IS_FIRE) || src.is(DamageTypeTags.IS_FALL) || src.is(DamageTypeTags.IS_DROWNING)
				|| src.is(DamageTypeTags.IS_FREEZING) || src.is(DamageTypeTags.BYPASSES_ARMOR) && !src.is(DamageTypeTags.IS_EXPLOSION)) {
			return false;
		}
		return src.getDirectEntity() != null || src.is(DamageTypeTags.IS_EXPLOSION);
	}

	/** Coup tranchant : épée, hache ou sabre du mod tenu par l'attaquant. */
	static boolean slash(DamageSource src) {
		if (!(src.getDirectEntity() instanceof LivingEntity)) {
			return false;
		}
		ItemStack w = src.getWeaponItem();
		return w != null && !w.isEmpty() && (w.is(ItemTags.SWORDS) || w.is(ItemTags.AXES) || w.is(MOD_SWORDS));
	}

	/** Le coup vient de devant (demi-angle DialRules.ABSORB_HALF_ANGLE) ; sans direction : orNoSource. */
	static boolean frontal(Player p, DamageSource src, boolean orNoSource) {
		Vec3 from = src.getSourcePosition();
		if (from == null) {
			return orNoSource;
		}
		Vec3 to = from.subtract(p.position()).multiply(1, 0, 1);
		Vec3 look = p.getLookAngle().multiply(1, 0, 1);
		if (to.lengthSqr() < 1.0E-4 || look.lengthSqr() < 1.0E-4) {
			return true;
		}
		double cos = to.normalize().dot(look.normalize());
		return cos >= Math.cos(Math.toRadians(DialRules.ABSORB_HALF_ANGLE));
	}
}
